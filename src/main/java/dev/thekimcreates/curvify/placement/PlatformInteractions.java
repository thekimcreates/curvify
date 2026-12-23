package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.network.CurvifyNetworking;
import dev.thekimcreates.curvify.state.CurvifyPlacementState;
import dev.thekimcreates.curvify.state.PanelIndex;
import dev.thekimcreates.curvify.state.PlacementRecord;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.thekimcreates.curvify.util.BlockStateUtil.value;
import static dev.thekimcreates.curvify.util.BlockStateUtil.with;

/** MTR interactions follow the stored seams instead of cardinal neighbours. */
public final class PlatformInteractions {
    private static final Identifier BRUSH = new Identifier("mtr", "brush");
    private PlatformInteractions() {}

    public static void register() {
        UseBlockCallback.EVENT.register(PlatformInteractions::use);
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            if (!(world instanceof ServerWorld server)) return true;
            var index = CurvifyPlacementState.get(server).index;
            var entry = index.find(pos, state);
            if (entry == null || pos.getY() < entry.panel.base().getY()) return true;
            for (var base : List.of(entry.panel.base(), entry.other())) {
                for (int h = 0; h < 3; h++) if (!world.canPlayerModifyAt(player, base.up(h))) return false;
            }
            return true;
        });
    }

    public static ActionResult use(PlayerEntity player, World view, Hand hand, BlockHitResult hit) {
        if (player.isSpectator()) return ActionResult.PASS;
        ItemStack stack = player.getStackInHand(hand);
        Identifier item = Registries.ITEM.getId(stack.getItem());
        boolean brush = item.equals(BRUSH);
        boolean shears = stack.isOf(Items.SHEARS);
        if (!brush && !shears && !PsdType.isPsdItem(item)) return ActionResult.PASS;
        BlockPos pos = hit.getBlockPos();
        PanelIndex index = PanelIndex.forView(view);
        if (index == null) return ActionResult.PASS;
        var entry = index.find(pos, view.getBlockState(pos));
        if (entry == null) return ActionResult.PASS;
        int layer = pos.getY() - entry.panel.base().getY();
        boolean manual = layer == -1 && PsdType.isPsdItem(item);
        boolean header = layer == 2 && (brush || shears);
        boolean body = (layer == 0 || layer == 1) && brush;
        if (!manual && !header && !body) return ActionResult.PASS;
        if (!player.getAbilities().allowModifyWorld) return ActionResult.FAIL;
        if (view.isClient) return ActionResult.SUCCESS;
        if (!(player instanceof ServerPlayerEntity user)) return ActionResult.FAIL;
        ServerWorld world = user.getServerWorld();
        if (!world.canPlayerModifyAt(player, pos)) return ActionResult.FAIL;
        if (manual) {
            if (!place(world, user, entry, PsdType.fromItemId(item).orElseThrow())) {
                player.sendMessage(Text.translatable("curvify.need_space"), true);
                return ActionResult.FAIL;
            }
            if (!player.isCreative()) stack.decrement(1);
        } else {
            Map<BlockPos, BlockState> edits = new LinkedHashMap<>();
            if (header) syncHeaders(world, entry, shears, edits);
            else if (entry.panel.door()) toggleLock(world, entry, edits);
            else merge(world, entry, player.isSneaking(), edits);
            if (!commit(world, player, edits)) return ActionResult.FAIL;
        }
        return ActionResult.SUCCESS;
    }

    private static boolean empty(ServerWorld world, PlayerEntity player, PanelIndex.Entry e) {
        if (e == null) return false;
        var base = e.panel.base();
        var index = CurvifyPlacementState.get(world).index;
        if (!index.isEdge(base.down(), world.getBlockState(base.down()))) return false;
        for (int i = 0; i < 3; i++) {
            var pos = base.up(i);
            if (!world.isInBuildLimit(pos) || !world.canPlayerModifyAt(player, pos) ||
                    !world.getBlockState(pos).isAir() || world.getBlockEntity(pos) != null) return false;
        }
        return true;
    }

    private static boolean place(ServerWorld world, ServerPlayerEntity player, PanelIndex.Entry entry, PsdType type) {
        if (!empty(world, player, entry)) return false;
        var storage = CurvifyPlacementState.get(world);
        var record = storage.get(entry.railId).orElseThrow();
        var panels = new ArrayList<>(record.panels());
        int first = panels.indexOf(entry.panel);
        if (first < 0) return false;
        int last = first;
        if (type.width() == 2) {
            var mate = entry.neighbor(false);
            if (!level(world, player, entry, mate)) mate = entry.neighbor(true);
            if (!level(world, player, entry, mate)) return false;
            int adjacent = panels.indexOf(mate.panel);
            if (Math.abs(adjacent - first) != 1 || adjacent < 0) return false;
            last = Math.max(first, adjacent);
            first = Math.min(first, adjacent);
        }
        Map<BlockPos, BlockState> originals = new LinkedHashMap<>(record.originalStates());
        var expected = new LinkedHashMap<>(record.expectedBlocks());
        Map<BlockPos, BlockState> rollback = new LinkedHashMap<>();
        for (int i = first; i <= last; i++) {
            Panel p = panels.get(i);
            panels.set(i, p.withType(type));
            for (int h = 0; h < 3; h++) {
                var pos = p.base().up(h);
                originals.putIfAbsent(pos, world.getBlockState(pos));
                rollback.put(pos, world.getBlockState(pos));
            }
        }
        BlockState template = null;
        for (Panel panel : record.panels()) {
            var top = panel.base().up(2);
            if (panel.type() != null && world.isChunkLoaded(top) && storage.index.find(top, world.getBlockState(top)) != null) {
                template = world.getBlockState(top);
                break;
            }
        }
        Map<BlockPos, BlockState> adjacent = new LinkedHashMap<>();
        for (int i = first; i <= last; i++) {
            BlockPos at = panels.get(i).base().down();
            updateNeighbors(world, storage.index.find(at, world.getBlockState(at)), type, adjacent);
        }
        for (BlockPos pos : adjacent.keySet()) {
            if (!world.canPlayerModifyAt(player, pos)) return false;
            rollback.put(pos, world.getBlockState(pos));
        }
        try {
            for (int i = first; i <= last; i++) {
                String side = first == last ? "single" :
                        (panels.get(first).rightOf(panels.get(last)) == (i == first) ? "left" : "right");
                CurvifyPlacementService.placeColumn(world, panels, i, side, expected, template);
            }
            adjacent.forEach((pos, state) -> CurvifyPlacementService.setChecked(world, pos, state));
            CurvifyPlacementService.notifyNeighbors(world, rollback.keySet());
            storage.put(entry.railId, new PlacementRecord(record.config(), originals, expected, panels));
        } catch (RuntimeException ex) {
            CurvifyPlacementService.restoreSnapshot(world, rollback);
            Curvify.LOGGER.warn("Failed to place manual PSD", ex);
            return false;
        }
        CurvifyNetworking.broadcast(world, entry.railId);
        return true;
    }

    private static boolean level(ServerWorld world, PlayerEntity player, PanelIndex.Entry entry, PanelIndex.Entry mate) {
        return mate != null && mate.panel.base().getY() == entry.panel.base().getY() && empty(world, player, mate);
    }

    public static void afterBreak(ServerWorld world, PlayerEntity player, BlockPos broken, BlockState original) {
        var storage = CurvifyPlacementState.get(world);
        var entry = storage.index.find(broken, original);
        if (entry == null || broken.getY() < entry.panel.base().getY() || !world.isAir(broken)) return;
        var record = storage.get(entry.railId).orElseThrow();
        var panels = new ArrayList<>(record.panels());
        var expected = new LinkedHashMap<>(record.expectedBlocks());
        Map<BlockPos, BlockState> edits = new LinkedHashMap<>();
        for (int i = 0; i < panels.size(); i++) {
            var p = panels.get(i);
            if (!p.base().equals(entry.panel.base()) && !p.base().equals(entry.other())) continue;
            var at = p.base().down();
            var current = storage.index.find(at, world.getBlockState(at));
            if (current != null) updateNeighbors(world, current, null, edits);
            panels.set(i, p.withType(null));
            for (int h = 0; h < 3; h++) {
                BlockPos pos = p.base().up(h);
                BlockState state = world.getBlockState(pos);
                if (storage.index.find(pos, state) != null) edits.put(pos, Blocks.AIR.getDefaultState());
                expected.put(pos, new Identifier("minecraft", "air"));
            }
        }
        if (!commit(world, player, edits)) return;
        storage.put(entry.railId, new PlacementRecord(record.config(), record.originalStates(), expected, panels));
        CurvifyNetworking.broadcast(world, entry.railId);
    }

    // Grid notifications do not reach a diagonal neighbour. Change only the
    // seam facing the edited column; leave the far seam and door lock alone.
    private static void updateNeighbors(ServerWorld world, PanelIndex.Entry changed, PsdType replacement,
                                        Map<BlockPos, BlockState> edits) {
        var index = CurvifyPlacementState.get(world).index;
        for (boolean left : new boolean[]{true, false}) {
            var neighbor = changed.neighbor(left);
            if (neighbor == null || neighbor.panel.type() == null ||
                    (changed.panel.door() && neighbor.panel.base().equals(changed.other()))) continue;
            String seam = left ? "right" : "left";
            for (int h = 0; h < 3; h++) {
                var pos = neighbor.panel.base().up(h);
                var state = world.getBlockState(pos);
                if (index.find(pos, state) != neighbor) continue;
                var updated = state;
                if (neighbor.panel.type().kind() == PsdType.Kind.GLASS_END) {
                    updated = h == 2 ? with(state, "air_" + seam, Boolean.toString(replacement == null))
                            : with(state, "touching_" + seam, CurvifyPlacementService.touching(replacement));
                } else if (neighbor.panel.door()) {
                    if (h != 2 && value(state, "side").equals(seam))
                        updated = with(state, "end", Boolean.toString(replacement != null &&
                                replacement.kind() == PsdType.Kind.GLASS_END));
                }
                if (replacement == null && neighbor.panel.type() == changed.panel.type() && !neighbor.panel.door()) {
                    String side = value(state, "side");
                    boolean outer = side.equals("middle") || side.equals(seam);
                    updated = with(updated, "side", outer ? seam : "single");
                }
                if (updated != state) edits.put(pos, updated);
            }
        }
    }

    private static void syncHeaders(ServerWorld world, PanelIndex.Entry entry, boolean shears,
                                    Map<BlockPos, BlockState> edits) {
        var storage = CurvifyPlacementState.get(world);
        BlockState clicked = world.getBlockState(entry.panel.base().up(2));
        boolean persistent = value(clicked, "persistent").equals("none");
        int direction = (Integer.parseInt(value(clicked, "propagate_property")) + 1) % 4;
        for (Panel p : storage.get(entry.railId).orElseThrow().panels()) {
            if (p.type() == null) continue;
            BlockPos pos = p.base().up(2);
            BlockState state = world.getBlockState(pos);
            if (storage.index.find(pos, state) == null) continue;
            String mode = !persistent ? "none" : p.door() ? "arrow" :
                    p.type().kind() == PsdType.Kind.GLASS ? "route" : "blank";
            edits.put(pos, shears ? with(state, "persistent", mode) :
                    with(state, "propagate_property", Integer.toString(direction)));
        }
    }

    private static void toggleLock(ServerWorld world, PanelIndex.Entry entry, Map<BlockPos, BlockState> edits) {
        String unlocked = Boolean.toString(!Boolean.parseBoolean(value(world.getBlockState(entry.panel.base()), "unlocked")));
        for (var pos : List.of(entry.panel.base(), entry.other())) {
            for (int i = 0; i < 2; i++) {
                BlockState state = world.getBlockState(pos.up(i));
                if (state.isOf(world.getBlockState(entry.panel.base()).getBlock()))
                    edits.put(pos.up(i), with(state, "unlocked", unlocked));
            }
        }
    }

    private static void merge(ServerWorld world, PanelIndex.Entry entry, boolean split, Map<BlockPos, BlockState> edits) {
        boolean left = false, right = false;
        for (boolean toLeft : new boolean[]{true, false}) {
            var neighbor = entry.neighbor(toLeft);
            if (neighbor == null || neighbor.panel.type() != entry.panel.type()) continue;
            BlockPos base = neighbor.panel.base();
            var state = world.getBlockState(base);
            if (CurvifyPlacementState.get(world).index.find(base, state) != neighbor) continue;
            String side = value(state, "side");
            boolean outer = side.equals("middle") || side.equals(toLeft ? "right" : "left");
            setSide(world, neighbor, toLeft ? outer : !split, toLeft ? !split : outer, edits);
            if (toLeft) left = !split;
            else right = !split;
        }
        setSide(world, entry, left, right, edits);
    }

    private static void setSide(ServerWorld world, PanelIndex.Entry entry, boolean left, boolean right,
                                Map<BlockPos, BlockState> edits) {
        String side = left ? (right ? "middle" : "right") : (right ? "left" : "single");
        for (int i = 0; i < 3; i++) {
            BlockPos pos = entry.panel.base().up(i);
            var state = world.getBlockState(pos);
            if (CurvifyPlacementState.get(world).index.find(pos, state) == entry)
                edits.put(pos, with(state, "side", side));
        }
    }

    private static boolean commit(ServerWorld world, PlayerEntity player, Map<BlockPos, BlockState> edits) {
        Map<BlockPos, BlockState> old = new LinkedHashMap<>();
        for (var pos : edits.keySet()) {
            if (!world.canPlayerModifyAt(player, pos)) {
                player.sendMessage(Text.translatable("curvify.manual_blocked"), true);
                return false;
            }
            old.put(pos, world.getBlockState(pos));
        }
        try {
            edits.forEach((pos, state) -> CurvifyPlacementService.setChecked(world, pos, state));
            CurvifyPlacementService.notifyNeighbors(world, edits.keySet());
            return true;
        } catch (RuntimeException ex) {
            CurvifyPlacementService.restoreSnapshot(world, old);
            Curvify.LOGGER.warn("Failed to update curved PSDs", ex);
            return false;
        }
    }
}
