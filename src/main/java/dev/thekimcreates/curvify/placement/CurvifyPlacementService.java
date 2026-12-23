package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.network.CurvifyNetworking;
import dev.thekimcreates.curvify.state.CurvifyPlacementState;
import dev.thekimcreates.curvify.state.PlacementRecord;
import dev.thekimcreates.curvify.util.BlockStateUtil;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.mtr.core.data.Rail;
import org.mtr.core.operation.RailsRequest;
import org.mtr.core.operation.RailsResponse;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.mod.Init;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.HashMap;

/** Server-authoritative, transactional placement and removal of Curvify structures. */
public final class CurvifyPlacementService {
    private static final Identifier PSD_TOP_ID = new Identifier("mtr", "psd_top");
    private static final int UPDATE_FLAGS = Block.NOTIFY_LISTENERS | Block.FORCE_STATE;
    private record Pending(UUID token, ServerWorld world, String railId, PlacementConfig config,
                           Map<BlockPos, BlockState> conflicts, int deadline) {}
    private static final Map<UUID, Pending> pending = new HashMap<>();

    public static void clearPending() { pending.clear(); }
    public static void expire(int now) { pending.values().removeIf(p -> now - p.deadline >= 0); }
    public static void cancel(ServerPlayerEntity player) { pending.remove(player.getUuid()); }

    public static void confirm(ServerPlayerEntity player, UUID token, boolean proceed) {
        Pending request = pending.get(player.getUuid());
        if (request == null || !request.token.equals(token)) {
            if (proceed) player.sendMessage(Text.translatable("curvify.expired"), true);
            return;
        }
        cancel(player);
        if (!proceed) return;
        if (request.world != player.getServerWorld() || request.world.getServer().getTicks() - request.deadline >= 0) {
            player.sendMessage(Text.translatable("curvify.expired"), true);
            return;
        }
        save(player, request.railId, request.config, request.conflicts);
    }

    private CurvifyPlacementService() {
    }

    public static PlacementConfig getConfig(ServerWorld world, String railId) {
        return CurvifyPlacementState.get(world).get(railId)
                .map(PlacementRecord::config)
                .orElse(PlacementConfig.DEFAULT);
    }

    public static void save(ServerPlayerEntity player, String railId, PlacementConfig config) {
        cancel(player);
        save(player, railId, config, null);
    }

    private static void save(ServerPlayerEntity player, String railId, PlacementConfig config,
                             Map<BlockPos, BlockState> confirmed) {
        if (!canEdit(player)) {
            player.sendMessage(Text.translatable("curvify.permission_denied"), true);
            return;
        }

        final ServerWorld world = player.getServerWorld();
        final Block platformBlock;
        try {
            platformBlock = validatePlatform(config.platformBlockItemId());
        } catch (IllegalArgumentException exception) {
            player.sendMessage(Text.literal(exception.getMessage()), true);
            return;
        }

        findRail(world, railId, rail -> {
            if (player.isDisconnected() || player.getServerWorld() != world || !canEdit(player)) return;
            try {
                if (!apply(world, player, railId, rail, config, platformBlock, confirmed)) return;
                CurvifyNetworking.broadcast(world, railId);
                player.sendMessage(Text.translatable("curvify.saved"), true);
            } catch (PlacementException | RailPlacementPlanner.FoldedPlatformException exception) {
                player.sendMessage(Text.literal(exception.getMessage()), true);
            } catch (RuntimeException exception) {
                reportFailure(player, "place PSDs on rail " + railId, exception);
            }
        }, () -> player.sendMessage(Text.translatable("curvify.rail_not_found"), true));
    }

    public static void delete(ServerPlayerEntity player, String railId) {
        cancel(player);
        if (!canEdit(player)) {
            player.sendMessage(Text.translatable("curvify.permission_denied"), true);
            return;
        }

        final ServerWorld world = player.getServerWorld();
        final CurvifyPlacementState state = CurvifyPlacementState.get(world);
        final Optional<PlacementRecord> recordOptional = state.get(railId);
        if (recordOptional.isEmpty()) {
            player.sendMessage(Text.translatable("curvify.no_existing"), true);
            return;
        }

        final PlacementRecord record = recordOptional.get();
        if (record.originalStates().keySet().stream().anyMatch(pos -> !world.canPlayerModifyAt(player, pos))) {
            player.sendMessage(Text.translatable("curvify.protected"), true);
            return;
        }
        final Map<BlockPos, BlockState> rollback = snapshot(world, record.originalStates().keySet());
        try {
            for (Map.Entry<BlockPos, BlockState> entry : record.originalStates().entrySet()) {
                final Identifier expected = record.expectedBlocks().get(entry.getKey());
                if (expected != null && expected.equals(blockId(world.getBlockState(entry.getKey())))) {
                    world.setBlockState(entry.getKey(), entry.getValue(), UPDATE_FLAGS);
                }
            }
            notifyNeighbors(world, record.originalStates().keySet());
            state.remove(railId);
        } catch (RuntimeException exception) {
            restoreSnapshot(world, rollback);
            reportFailure(player, "delete PSDs from rail " + railId, exception);
            return;
        }
        CurvifyNetworking.broadcast(world, railId);
        player.sendMessage(Text.translatable("curvify.deleted"), true);
    }

    private static boolean apply(
            ServerWorld world,
            ServerPlayerEntity player,
            String railId,
            Rail rail,
            PlacementConfig config,
            Block platformBlock,
            Map<BlockPos, BlockState> confirmed
    ) {
        final RailPlacementPlanner.Plan plan = RailPlacementPlanner.create(rail, config);
        final CurvifyPlacementState storage = CurvifyPlacementState.get(world);
        final PlacementRecord oldRecord = storage.get(railId).orElse(null);
        final Set<BlockPos> newPositions = plan.allPositions();
        final Set<BlockPos> affectedPositions = new LinkedHashSet<>(newPositions);
        if (oldRecord != null) {
            affectedPositions.addAll(oldRecord.originalStates().keySet());
        }

        var conflicts = preflight(world, player, newPositions, oldRecord, plan.platformPositions(), platformBlock);
        if (confirmed != null && !confirmed.equals(conflicts))
            throw new PlacementException(Text.translatable("curvify.expired").getString());
        if (!conflicts.isEmpty() && confirmed == null) {
            var request = new Pending(UUID.randomUUID(), world, railId, config, Map.copyOf(conflicts),
                    world.getServer().getTicks() + 1200);
            pending.put(player.getUuid(), request);
            CurvifyNetworking.askReplace(player, request.token, conflicts.size());
            return false;
        }
        final Map<BlockPos, BlockState> rollback = snapshot(world, affectedPositions);
        final Map<BlockPos, BlockState> originals = new LinkedHashMap<>();
        for (BlockPos position : newPositions) {
            final BlockState original = oldRecord == null || conflicts.containsKey(position)
                    ? rollback.get(position)
                    : oldRecord.originalStates().getOrDefault(position, rollback.get(position));
            originals.put(position, original);
        }

        try {
            if (oldRecord != null) {
                restoreExpected(world, oldRecord);
            }

            final Map<BlockPos, Identifier> expected = new LinkedHashMap<>();
            final BlockState platformState = platformBlock.getDefaultState();
            for (Panel panel : plan.panels()) {
                BlockPos position = panel.base().down();
                BlockState edge = platformState;
                if (platformBlock instanceof org.mtr.mod.block.BlockPlatform) {
                    edge = BlockStateUtil.with(edge, "facing", panel.facing().asString());
                    edge = BlockStateUtil.with(edge, "door_type", "psd");
                }
                setChecked(world, position, edge);
                expected.put(position, blockId(edge));
            }

            int cursor = 0;
            for (var section : plan.sections()) {
                for (int column = 0; column < section.bases().size(); column++) {
                    placeColumn(world, plan.panels(), cursor++, section.sideValue(column), expected, null);
                }
            }

            notifyNeighbors(world, affectedPositions);
            storage.put(railId, new PlacementRecord(config, originals, expected, plan.panels()));
            return true;
        } catch (RuntimeException exception) {
            restoreSnapshot(world, rollback);
            throw exception;
        }
    }

    static void placeColumn(ServerWorld world, java.util.List<Panel> panels, int i, String side,
                            Map<BlockPos, Identifier> expected, BlockState template) {
        Panel panel = panels.get(i);
        BlockPos base = panel.base();
        String facing = panel.facing().asString();
        int step = panels.size() == 1 || panels.get(0).rightOf(panels.get(1)) ? 1 : -1;
        PsdType left = neighbor(world, panels, i - step, template != null);
        PsdType right = neighbor(world, panels, i + step, template != null);
        BlockState model = requireBlock(panel.type().blockId()).getDefaultState();
        boolean end = panel.type().kind() == PsdType.Kind.GLASS_END;
        if (end) {
            model = BlockStateUtil.with(model, "touching_left", touching(left));
            model = BlockStateUtil.with(model, "touching_right", touching(right));
        } else if (panel.door()) {
            PsdType outer = side.equals("left") ? left : right;
            model = BlockStateUtil.with(model, "end", Boolean.toString(outer != null && outer.kind() == PsdType.Kind.GLASS_END));
            model = BlockStateUtil.with(model, "unlocked", "true");
        }
        BlockState header = requireBlock(PSD_TOP_ID).getDefaultState();
        if (template != null) {
            header = BlockStateUtil.with(header, "propagate_property", BlockStateUtil.value(template, "propagate_property"));
            if (!BlockStateUtil.value(template, "persistent").equals("none"))
                header = BlockStateUtil.with(header, "persistent", panel.door() ? "arrow" : end ? "blank" : "route");
        }
        header = BlockStateUtil.with(header, "air_left", Boolean.toString(end && left == null));
        header = BlockStateUtil.with(header, "air_right", Boolean.toString(end && right == null));
        header = BlockStateUtil.with(BlockStateUtil.with(header, "facing", facing), "side", side);
        setChecked(world, base, configure(model, facing, "lower", side));
        setChecked(world, base.up(), configure(model, facing, "upper", side));
        setChecked(world, base.up(2), header);
        expected.put(base, blockId(model));
        expected.put(base.up(), blockId(model));
        expected.put(base.up(2), blockId(header));
    }

    private static PsdType neighbor(ServerWorld world, java.util.List<Panel> panels, int i, boolean manual) {
        if (i < 0 || i >= panels.size()) return null;
        Panel p = panels.get(i);
        return manual && world.getBlockState(p.base()).isAir() ? null : p.type();
    }

    static String touching(PsdType neighbor) {
        return neighbor == null ? "air" : neighbor.kind() == PsdType.Kind.DOOR ? "door" : "none";
    }

    private static Map<BlockPos, BlockState> preflight(
            ServerWorld world,
            ServerPlayerEntity player,
            Set<BlockPos> newPositions,
            PlacementRecord oldRecord,
            Set<BlockPos> platformPositions,
            Block platform
    ) {
        Map<BlockPos, BlockState> conflicts = new LinkedHashMap<>();

        if (oldRecord != null) {
            for (Map.Entry<BlockPos, Identifier> entry : oldRecord.expectedBlocks().entrySet()) {
                if (!world.canPlayerModifyAt(player, entry.getKey()))
                    throw new PlacementException(Text.translatable("curvify.protected").getString());
            }
        }

        for (BlockPos position : newPositions) {
            if (!world.isInBuildLimit(position) || !world.canPlayerModifyAt(player, position)) {
                throw new PlacementException(Text.translatable("curvify.protected").getString());
            }
            final BlockState existing = world.getBlockState(position);
            if (oldRecord != null && blockId(existing).equals(oldRecord.expectedBlocks().get(position))) {
                continue;
            }
            if ((CurvifyPlacementState.get(world).index.hasAnchor(position) &&
                    (oldRecord == null || !oldRecord.expectedBlocks().containsKey(position))) ||
                    existing.hasBlockEntity() || world.getBlockEntity(position) != null ||
                    existing.getHardness(world, position) < 0) {
                throw new PlacementException(Text.translatable("curvify.collision").getString());
            }
            if (platformPositions.contains(position) && existing.isOf(platform) && !existing.hasBlockEntity()) continue;
            if (!existing.isAir() && !existing.isReplaceable()) conflicts.put(position, existing);
        }
        return conflicts;
    }

    private static BlockState configure(BlockState state, String facing, String half, String side) {
        return BlockStateUtil.with(
                BlockStateUtil.with(BlockStateUtil.with(state, "facing", facing), "half", half),
                "side",
                side
        );
    }

    private static void restoreExpected(ServerWorld world, PlacementRecord record) {
        for (Map.Entry<BlockPos, BlockState> entry : record.originalStates().entrySet()) {
            final Identifier expected = record.expectedBlocks().get(entry.getKey());
            if (expected != null && expected.equals(blockId(world.getBlockState(entry.getKey())))) {
                world.setBlockState(entry.getKey(), entry.getValue(), UPDATE_FLAGS);
            }
        }
    }

    private static Map<BlockPos, BlockState> snapshot(ServerWorld world, Set<BlockPos> positions) {
        final Map<BlockPos, BlockState> states = new LinkedHashMap<>();
        positions.forEach(position -> states.put(position.toImmutable(), world.getBlockState(position)));
        return states;
    }

    static void restoreSnapshot(ServerWorld world, Map<BlockPos, BlockState> snapshot) {
        snapshot.forEach((position, blockState) -> world.setBlockState(position, blockState, UPDATE_FLAGS));
        notifyNeighbors(world, snapshot.keySet());
    }

    static void notifyNeighbors(ServerWorld world, Set<BlockPos> positions) {
        positions.forEach(position -> world.updateNeighbors(position, world.getBlockState(position).getBlock()));
    }

    static void setChecked(ServerWorld world, BlockPos position, BlockState state) {
        world.setBlockState(position, state, UPDATE_FLAGS);
        if (!world.getBlockState(position).isOf(state.getBlock())) {
            throw new IllegalStateException("Could not place block at " + position.toShortString());
        }
    }

    private static Block validatePlatform(Identifier itemId) {
        if (PsdType.isPsdItem(itemId)) {
            throw new IllegalArgumentException("Platform block cannot be a PSD");
        }
        final Item item = Registries.ITEM.get(itemId);
        if (!(item instanceof BlockItem blockItem)) {
            throw new IllegalArgumentException("Platform selection must be a placeable block");
        }
        final Block block = blockItem.getBlock();
        if (block.getDefaultState().isAir() || block.getDefaultState().hasBlockEntity()) {
            throw new IllegalArgumentException("That block cannot be used as a platform");
        }
        return block;
    }

    private static Block requireBlock(Identifier id) {
        final Block block = Registries.BLOCK.get(id);
        if (block.getDefaultState().isAir()) {
            throw new IllegalArgumentException("Required MTR block is missing: " + id);
        }
        return block;
    }

    private static Identifier blockId(BlockState state) {
        return Registries.BLOCK.getId(state.getBlock());
    }

    private static boolean canEdit(ServerPlayerEntity player) {
        return player.isCreative() || player.hasPermissionLevel(2);
    }

    private static void reportFailure(ServerPlayerEntity player, String action, RuntimeException exception) {
        Curvify.LOGGER.error("Failed to {}", action, exception);
        final String reason = exception.getMessage() == null || exception.getMessage().isBlank()
                ? exception.getClass().getSimpleName()
                : exception.getMessage();
        player.sendMessage(Text.translatable("curvify.placement_failed", reason), true);
    }

    private static void findRail(ServerWorld world, String railId, java.util.function.Consumer<Rail> found, Runnable missing) {
        Init.sendMessageC2S(
                OperationProcessor.RAILS,
                new org.mtr.mapping.holder.MinecraftServer(world.getServer()),
                new org.mtr.mapping.holder.World(world),
                new RailsRequest().addRailId(railId),
                response -> {
                    final RailsResponse railsResponse = (RailsResponse) response;
                    if (railsResponse.getRails().isEmpty()) {
                        missing.run();
                    } else {
                        found.accept(railsResponse.getRails().get(0));
                    }
                },
                RailsResponse.class
        );
    }

    private static final class PlacementException extends RuntimeException {
        private PlacementException(String message) {
            super(message);
        }
    }
}
