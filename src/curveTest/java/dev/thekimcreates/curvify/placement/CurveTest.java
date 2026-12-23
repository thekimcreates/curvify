package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.client.CurvifyClientNetworking;
import dev.thekimcreates.curvify.state.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Hand;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.Direction;
import net.minecraft.registry.Registries;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import static dev.thekimcreates.curvify.util.BlockStateUtil.value;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.RailModifierScreen;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShapes;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.world.*;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.level.LevelInfo;
import org.mtr.core.data.*;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.operation.UpdateDataResponse;
import org.mtr.core.servlet.OperationProcessor;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.mod.Init;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Development-only end-to-end test in a disposable, newly generated flat world. */
public final class CurveTest implements ClientModInitializer {
    private final boolean straight = Boolean.getBoolean("curvify.straightTest");
    private final Rail rail = Rail.newPlatformRail(new Position(0, 74, 0), Angle.E,
            straight ? new Position(25, 74, 0) : new Position(16, 74, 16), straight ? Angle.W : Angle.N,
            Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(List.of("default")), TransportMode.TRAIN);
    private final String id = rail.getHexId();
    private final PlacementConfig config = new PlacementConfig(PlacementConfig.DEFAULT.pattern(),
            PlacementConfig.DEFAULT.platformBlockItemId(), false, false,
            List.of(PsdType.GLASS_END_1, PsdType.GLASS_1, PsdType.GLASS_2),
            List.of(PsdType.GLASS_2, PsdType.GLASS_1, PsdType.GLASS_END_2));
    private final RailPlacementPlanner.Plan plan = RailPlacementPlanner.create(rail, config);
    private final PlacementConfig flipped = new PlacementConfig(List.of(PsdType.DOOR_2, PsdType.GLASS_2),
            new net.minecraft.util.Identifier("minecraft:smooth_stone_slab"), true, true,
            List.of(PsdType.GLASS_END_2, PsdType.GLASS_2), List.of(PsdType.GLASS_1, PsdType.GLASS_END_1),
            new PlatformOffset(-1.25, 1, 0.5));
    private final RailPlacementPlanner.Plan other = RailPlacementPlanner.create(rail, flipped);
    private final PlacementConfig bare = new PlacementConfig(List.of(), config.platformBlockItemId(), false, false);
    private final List<Panel> edge = RailPlacementPlanner.create(rail, bare).panels();
    private final String worldName = "CurveTest-" + UUID.randomUUID();
    private boolean started;
    private boolean rejoining;
    private int tick;
    private int age;
    private TestTrain train;
    private int trainTick;
    private int opened;
    private boolean partial;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient client) {
        if (!started && client.currentScreen instanceof net.minecraft.client.gui.screen.AccessibilityOnboardingScreen &&
                client.getOverlay() == null) {
            client.options.onboardAccessibility = false;
            client.setScreen(new TitleScreen());
            return;
        }
        if (++age > 2200) {
            throw new AssertionError("CurveTest timeout at " + tick + " in " + client.currentScreen);
        }
        if (!started && client.currentScreen instanceof TitleScreen && client.getOverlay() == null) {
            started = true;
            client.options.pauseOnLostFocus = false;
            client.options.hudHidden = true;
            client.options.getViewDistance().setValue(5);
            client.createIntegratedServerLoader().createAndStart(worldName,
                    new LevelInfo("CurveTest", GameMode.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), DataConfiguration.SAFE_MODE), new GeneratorOptions(123, false, false),
                    r -> r.get(RegistryKeys.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createDimensionsRegistryHolder(),
                    client.currentScreen);
            return;
        }
        if (rejoining && client.currentScreen instanceof TitleScreen && client.getOverlay() == null) {
            rejoining = false;
            client.createIntegratedServerLoader().start(worldName, () -> { throw new AssertionError("Could not reload"); });
            return;
        }
        var server = client.getServer();
        if (client.player == null || client.world == null || server == null || ((tick == 0 || tick == 285) && client.currentScreen != null)) return;
        tick++;
        if (tick == 10) {
            server.execute(() -> {
                var world = server.getOverworld();
                var player = world.getPlayers().get(0);
                world.setTimeOfDay(6000);
                player.changeGameMode(GameMode.SPECTATOR);
                player.teleport(world, 16, 85, 1, 45, 46);
                for (int x = -16; x <= 32; x++) {
                    for (int z = -16; z <= 32; z++) {
                        double radius = Math.hypot(x, z - 16);
                        world.setBlockState(new BlockPos(x, 73, z), Blocks.POLISHED_DEEPSLATE.getDefaultState());
                        if ((straight ? z >= 3 && z < 16 : radius <= 14) && !plan.platformPositions().contains(new BlockPos(x, 74, z))) {
                            world.setBlockState(new BlockPos(x, 74, z), (radius > 11 && radius < 12 ? Blocks.YELLOW_CONCRETE : Blocks.SMOOTH_STONE).getDefaultState());
                        }
                    }
                }
                Init.sendMessageC2S(OperationProcessor.UPDATE_DATA, new org.mtr.mapping.holder.MinecraftServer(server),
                        new org.mtr.mapping.holder.World(world), new UpdateDataRequest((Data) null).addRail(rail),
                        null, UpdateDataResponse.class);
                Curvify.LOGGER.info("CurveTest rail {} length {}", id, rail.railMath.getLength());
            });
        }
        if (tick == 40) {
            var data = MinecraftClientData.getInstance();
            if (!data.railIdMap.containsKey(id)) {
                data.rails.add(rail);
                data.sync();
            }
            client.setScreen(new RailModifierScreen(id));
        }
        if (tick == 45) click(client, "PSD Properties");
        if (tick == 54) {
            var screen = client.currentScreen;
            int left = (screen.width - 320) / 2, top = (screen.height - 240) / 2;
            checkResults(client, "", 6);
            checkResults(client, "Platform Screen Doors", 6);
            checkResults(client, "mtr psd", 6);
            checkResults(client, "Door Section", 2);
            checkResults(client, "Glass", 4);
            checkResults(client, "glass end section 2", 1);
            checkResults(client, "Stone", 0);
            checkResults(client, "mtr:psd_glass", 0);
            checkResults(client, "Glass End", 2);
            Curvify.LOGGER.info("CurveTest PSD-only item name, section and style search PASS");
            var fields = offsets(client);
            fields.get(2).setText("-2");
            if (screen.children().stream().anyMatch(c -> c instanceof ButtonWidget b && b.active && b.getMessage().getString().equals("Save")))
                throw new AssertionError("Invalid Z allowed");
            click(client, "Reset");
            if (fields.stream().anyMatch(f -> !f.getText().equals("0"))) throw new AssertionError("Reset failed");
            drag(client, 150, 99, 15);
            screen.mouseClicked(left + 15, top + 144, 1);
            drag(client, 170, 99, 15);
            drag(client, 150, 99, 305);
            drag(client, 15, 144, 305);
            search(client, "");
            drag(client, 150, 99, 35);
            drag(client, 170, 99, 55);
            drag(client, 170, 99, 265);
            drag(client, 150, 99, 285);
            // The material picker is separate and must not change the PSD palette.
            click(client, "Platform Block");
            search(client, "Smooth Stone Slab");
            click(client, "Cancel");
            search(client, "");
            // A PSD dragged onto the platform preview must leave both intact.
            screen.mouseClicked(left + 35, top + 144, 0);
            screen.mouseReleased(left + 120, top + 161, 0);
        }
        if (tick == 60) {
            try (var picture = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                picture.writeTo(Path.of("end-slots.png"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            click(client, "Save");
            client.setScreen(null);
        }
        if (tick == 125 || tick == 165 || (tick == 185 && trainTick == 115) || tick == 235 || tick == 280) {
            check(client, tick >= 235 ? other : plan);
            if (tick == 235) {
                for (Panel panel : other.panels()) {
                    var pos = panel.base().down();
                    if (client.world.getBlockState(pos).getCollisionShape(client.world, pos).getBoundingBox().maxY != 0.5)
                        throw new AssertionError("Slab collision height changed at " + pos);
                }
            }
            try (var picture = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                picture.writeTo(Path.of("curve-" + tick + ".png"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            if (tick == 125) server.submit(() -> {
                var world = server.getOverworld();
                var record = CurvifyPlacementState.get(world).get(id).orElseThrow();
                var restored = PlacementRecord.fromNbt(record.toNbt());
                if (!config.equals(restored.config()) || restored.panels().size() != plan.panels().size()) {
                    throw new AssertionError("Persistence failure");
                }
                var legacy = record.toNbt();
                for (var axis : List.of("X", "Y", "Z")) legacy.getCompound("Config").remove("Offset" + axis);
                legacy.getCompound("Config").remove("StartCaps");
                legacy.getCompound("Config").remove("EndCaps");
                if (!PlacementRecord.fromNbt(legacy).config().equals(PlacementConfig.DEFAULT))
                    throw new AssertionError("Old save changed");
                legacy.getCompound("Config").putString("StartCap", PsdType.GLASS_END_2.itemId().toString());
                legacy.getCompound("Config").putString("EndCap", PsdType.GLASS_END_1.itemId().toString());
                var migrated = PlacementRecord.fromNbt(legacy).config();
                if (!migrated.startCaps().equals(List.of(PsdType.GLASS_END_2)) ||
                        !migrated.endCaps().equals(List.of(PsdType.GLASS_END_1)))
                    throw new AssertionError("Lost legacy single-slot end sections");
                Curvify.LOGGER.info("CurveTest end slots PASS: {}", restored.config());
                world.getPlayers().get(0).teleport(world, 1, 76.3, 8, straight ? -125 : -104, 9);
            }).join();
        }
        if (tick == 166) train = new TestTrain(rail, Path.of(worldName), straight);
        if (tick == 185) {
            boolean departed = train.step();
            int count = 0;
            Set<BlockPos> fullyOpen = new HashSet<>();
            for (Panel panel : plan.panels()) {
                if (client.world.getBlockEntity(panel.base()) instanceof BlockPSDAPGDoorBase.BlockEntityBase door) {
                    double value = door.getDoorValue();
                    if (value >= 1) {
                        count++;
                        fullyOpen.add(panel.base());
                    }
                    if (train.isMoving() && value > 0) throw new AssertionError("Moving train opened a PSD");
                    if (value > 0.35 && value < 0.65) {
                        var state = client.world.getBlockState(panel.base());
                        var closed = state.getOutlineShape(client.world, panel.base()).getBoundingBox();
                        var moving = state.getCollisionShape(client.world, panel.base()).getBoundingBox();
                        if (!(moving.getAverageSideLength() < closed.getAverageSideLength())) throw new AssertionError("Door didn't retract");
                        partial = true;
                    }
                }
            }
            if (trainTick == 1 || trainTick == 115 || departed) {
                if (trainTick == 115 && count == 0) throw new AssertionError("No fully open doors at dwell");
                checkPhysics(client.world, fullyOpen);
                server.submit(() -> checkPhysics(server.getOverworld(), fullyOpen)).join();
                Curvify.LOGGER.info("CurveTest collision PASS on client and server: open halves {}", fullyOpen);
            }
            opened = Math.max(opened, count);
            if (++trainTick % 20 == 1) Curvify.LOGGER.info("CurveTest {} {} PSDs={}", TestTrain.CAR, train.status(), count);
            if (trainTick > 380) throw new AssertionError("No departure: " + train.status());
            if (!departed) tick--;
            else if (opened == 0 || !partial || count > 0) throw new AssertionError("Doors did not cycle, max=" + opened);
        }
        if (tick == 190) {
            client.setScreen(new RailModifierScreen(id));
        }
        if (tick == 193) click(client, "PSD Properties");
        if (tick == 204) {
            var screen = client.currentScreen;
            int left = (screen.width - 320) / 2, top = (screen.height - 240) / 2;
            click(client, "Front/Back Flip");
            click(client, "Left/Right Flip");
            drag(client, 15, 144, 305);
            for (int x : new int[]{35, 100, 120, 265}) screen.mouseClicked(left + x, top + 144, 1);
            drag(client, 130, 99, 80);
            drag(client, 170, 99, 140);
            var fields = offsets(client);
            fields.get(0).setText("-1.25");
            fields.get(1).setText("1");
            fields.get(2).setText("0.5");
        }
        if (tick == 207) {
            try (var picture = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                picture.writeTo(Path.of("offset-menu.png"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            click(client, "Platform Block");
            search(client, "Smooth Stone Slab");
        }
        if (tick == 208) {
            var picker = client.currentScreen;
            picker.mouseClicked((picker.width - 280) / 2 + 10, (picker.height - 230) / 2 + 62, 0);
            click(client, "Save");
            client.setScreen(null);
            server.execute(() -> server.getOverworld().getPlayers().get(0).teleport(server.getOverworld(), 1, 93, 16, -135, 55));
        }
        if (tick == 234 && !flipped.equals(server.submit(() -> CurvifyPlacementService.getConfig(server.getOverworld(), id)).join()))
            throw new AssertionError("Picker selection, compacted slots or flip lost");
        if (tick == 240) {
            server.execute(() -> server.getOverworld().getPlayers().get(0).teleport(server.getOverworld(), 4, 96, 11, -135, 70));
        }
        if (tick == 285) {
            rejoining = true;
            client.world.disconnect();
            client.disconnect(new TitleScreen());
            client.setScreen(new TitleScreen());
            return;
        }
        if (tick == 350) {
            check(client, other);
            if (!flipped.equals(server.submit(() -> CurvifyPlacementService.getConfig(server.getOverworld(), id)).join()))
                throw new AssertionError("Lost offsets or end slots on reload");
            for (Panel panel : other.panels()) {
                var state = client.world.getBlockState(panel.base());
                if (state.getCollisionShape(client.world, panel.base()).isEmpty()) {
                    throw new AssertionError("Closed panel has no collision");
                }
            }
            Curvify.LOGGER.info("CurveTest reloaded saved panels and offsets {}", flipped.offset());
            client.setScreen(new RailModifierScreen(id));
        }
        if (tick == 353) click(client, "PSD Properties");
        if (tick == 362) {
            if (!offsets(client).stream().map(TextFieldWidget::getText).toList().equals(List.of("-1.25", "1", "0.5")))
                throw new AssertionError("Reloaded offset fields mismatch");
            click(client, "Reset");
            click(client, "Cancel");
            client.setScreen(null);
        }
        if (tick == 368) {
            if (!flipped.equals(server.submit(() -> CurvifyPlacementService.getConfig(server.getOverworld(), id)).join()))
                throw new AssertionError("Cancel changed offsets");
            CurvifyClientNetworking.delete(id);
        }
        if (tick == 390) {
            var positions = plan.allPositions();
            positions.addAll(other.allPositions());
            for (BlockPos pos : positions) {
                var state = client.world.getBlockState(pos);
                if (!state.isAir()) {
                    throw new AssertionError("Delete failed at " + pos);
                }
            }
            server.submit(() -> server.getOverworld().setBlockState(edge.get(0).base().down(), Blocks.STONE.getDefaultState())).join();
            CurvifyClientNetworking.save(id, bare);
        }
        if (tick == 405) {
            if (!(client.currentScreen instanceof net.minecraft.client.gui.screen.ConfirmScreen))
                throw new AssertionError("Missing confirmation: " + client.currentScreen);
            try (var picture = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                picture.writeTo(Path.of("confirm.png"));
            } catch (Exception e) { throw new AssertionError(e); }
            click(client, "Cancel");
        }
        if (tick == 415) {
            if (!client.world.getBlockState(edge.get(0).base().down()).isOf(Blocks.STONE) ||
                    server.submit(() -> CurvifyPlacementState.get(server.getOverworld()).get(id).isPresent()).join())
                throw new AssertionError("Cancel changed world");
            CurvifyClientNetworking.save(id, bare);
        }
        if (tick == 430) click(client, "Continue");
        if (tick == 450) server.submit(() -> checkManual(server.getOverworld())).join();
        if (tick == 470) {
            checkManualState(client.world);
            server.submit(() -> checkRemoval(server.getOverworld())).join();
            CurvifyClientNetworking.delete(id);
        }
        if (tick == 490) {
            if (!client.world.getBlockState(edge.get(0).base().down()).isOf(Blocks.STONE))
                throw new AssertionError("Missing original block");
            Curvify.LOGGER.info("CurveTest PASS: train, movement, reload, confirmation, manual placement, glass merge, header sync and restore");
            client.scheduleStop();
        }
    }

    private static void use(ServerWorld world, BlockPos pos, String item, boolean sneak) {
        var player = world.getPlayers().get(0);
        player.setStackInHand(Hand.MAIN_HAND, Registries.ITEM.get(new Identifier("mtr", item)).getDefaultStack());
        player.setSneaking(sneak);
        var result = UseBlockCallback.EVENT.invoker().interact(player, world, Hand.MAIN_HAND,
                new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false));
        player.setSneaking(false);
        if (result != ActionResult.SUCCESS) throw new AssertionError(item + " at " + pos + " returned " + result);
    }

    private void checkManual(ServerWorld world) {
        var player = world.getPlayers().get(0);
        player.changeGameMode(GameMode.CREATIVE);
        var index = CurvifyPlacementState.get(world).index;
        boolean testedCorner = false;
        for (var p : edge) {
            if (!index.isEdge(p.base().down(), world.getBlockState(p.base().down())) || !world.isAir(p.base()))
                throw new AssertionError("Expected a bare edge " + p);
            for (double u : new double[]{.2, .8}) {
                Vec3d start = Vec3d.of(p.base()).add(p.x(u, -.6), 1, p.z(u, -.6));
                var end = start.add(0, -2, 0);
                if (BlockPos.ofFloored(start).down(2).equals(p.base().down())) continue;
                var hit = index.target(world, start, end, BlockHitResult.createMissed(end, Direction.UP, BlockPos.ofFloored(end)));
                if (hit == null || !hit.getBlockPos().equals(p.base().down())) throw new AssertionError("Missed curved edge " + p);
                testedCorner = true;
            }
        }
        if (!straight && !testedCorner) throw new AssertionError("No overhanging edge checked");
        for (int i = 7; i <= 9; i++) use(world, edge.get(i).base().down(), "psd_glass", false);
        var center = edge.get(8).base();
        use(world, center.up(), "brush", false);
        assertSide(world, center, "middle");
        use(world, center, "brush", true);
        for (int i = 7; i <= 9; i++) assertSide(world, edge.get(i).base(), "single");
        use(world, center, "brush", false);
        String original = value(world.getBlockState(center.up(2)), "propagate_property");
        use(world, center.up(2), "brush", false);
        if (original.equals(value(world.getBlockState(center.up(2)), "propagate_property")))
            throw new AssertionError("Brush did not change header");
        use(world, edge.get(10).base().down(), "psd_door", false);
        use(world, edge.get(16).base().down(), "psd_glass_2", false);
        checkManualState(world);
        use(world, edge.get(16).base().up(2), "brush", false);
        use(world, edge.get(16).base(), "brush", false);
        assertSide(world, edge.get(16).base(), "single");
        checkManualState(world);
        var record = CurvifyPlacementState.get(world).get(id).orElseThrow();
        var restored = PlacementRecord.fromNbt(record.toNbt());
        if (!restored.config().equals(bare) || !restored.panels().equals(record.panels()))
            throw new AssertionError("Manual placement not persistent");
        Curvify.LOGGER.info("CurveTest manual edits and NBT PASS");
    }

    private void checkRemoval(ServerWorld world) {
        var player = world.getPlayers().get(0);
        player.setStackInHand(Hand.MAIN_HAND, net.minecraft.item.ItemStack.EMPTY);
        for (int i : new int[]{8, 10}) {
            var pos = edge.get(i).base();
            if (!player.interactionManager.tryBreakBlock(pos)) throw new AssertionError("Break failed " + pos);
        }
        for (int i : new int[]{8, 10, 11}) {
            var pos = edge.get(i).base();
            if (!world.isAir(pos) || !world.isAir(pos.up()) || !world.isAir(pos.up(2))) throw new AssertionError("Orphan " + pos);
            use(world, pos.down(), "psd_glass_2", false);
        }
        assertSide(world, edge.get(7).base(), "single");
        assertSide(world, edge.get(9).base(), "single");
    }

    private static void assertSide(World world, BlockPos pos, String expected) {
        for (int h = 0; h < 3; h++) {
            var state = world.getBlockState(pos.up(h));
            if (!value(state, "side").equals(expected)) throw new AssertionError("Expected " + expected + " at " + pos + ": " + state);
        }
    }

    private void checkManualState(World world) {
        var index = PanelIndex.forView(world);
        assertSide(world, edge.get(8).base(), "middle");
        String direction = value(world.getBlockState(edge.get(8).base().up(2)), "propagate_property");
        for (int i : new int[]{7, 8, 9, 10, 11, 16}) {
            var base = edge.get(i).base();
            var entry = index.find(base, world.getBlockState(base));
            if (entry == null || entry.panel.door() != (i == 10 || i == 11) || Math.abs(entry.panel.yaw() - edge.get(i).yaw()) > 1e-5)
                throw new AssertionError("Wrong manual orientation " + base);
            if (!value(world.getBlockState(base.up(2)), "propagate_property").equals(direction) || direction.isEmpty())
                throw new AssertionError("Header mismatch " + base);
        }
    }

    private void checkPhysics(World world, Set<BlockPos> open) {
        for (int i = 2; i < plan.panels().size() - 2; i++) {
            Panel p = plan.panels().get(i);
            for (int step = 0; step < 8; step++) {
                if (!move(world, p, step / 8d, -.63, (step + 1) / 8d, -.63, -.08) ||
                        !move(world, p, (step + 1) / 8d, -.63, step / 8d, -.63, -.08))
                    throw new AssertionError("Movement snag along edge " + p + " at step " + step);
            }
            if (!p.door()) continue;
            var entry = PanelIndex.forView(world).find(p.base(), world.getBlockState(p.base()));
            if (!entry.pair().equals(p.base())) continue;
            boolean passed = true;
            for (int step = 0; step < 12 && passed; step++)
                passed = move(world, p, 1, -.72 + step * .12, 1, -.60 + step * .12, 0);
            if (passed != open.contains(p.base())) throw new AssertionError("Door crossing " + p + " passed=" + passed);
        }
        for (Panel panel : plan.panels()) {
            BlockPos base = panel.base();
            String label = (world.isClient ? "client " : "server ") + base;
            for (int i = -1; i <= 2; i++) {
                var pos = base.up(i);
                var shape = world.getBlockState(pos).getCollisionShape(world, pos);
                boolean expectEmpty = (i == 0 || i == 1) && open.contains(base);
                if (shape.isEmpty() != expectEmpty) throw new AssertionError("Wrong collision " + label + " layer=" + i + " expected empty=" + expectEmpty);
                if (i >= 0 && panel.type().kind() == PsdType.Kind.GLASS_END) checkWing(plan, panel, shape);
                if (i == -1) {
                    if (shape == VoxelShapes.fullCube()) throw new AssertionError("Unbent edge " + label);
                    boolean lip = false, solidUnderLip = false;
                    for (var b : shape.getBoundingBoxes()) {
                        lip |= b.contains(panel.x(0.5, 0.04), 0.92, panel.z(0.5, 0.04));
                        solidUnderLip |= b.contains(panel.x(0.5, 0.04), 0.4, panel.z(0.5, 0.04));
                    }
                    if (!lip || solidUnderLip) throw new AssertionError("Wrong recess " + label);
                    for (double u : new double[]{0.2, 0.5, 0.8}) {
                        for (var box : shape.getBoundingBoxes()) {
                            if (box.contains(panel.x(u, -0.985), 0.92, panel.z(u, -0.985)))
                                throw new AssertionError("Platform collision extends too far at " + label);
                        }
                    }
                }
            }
            for (double u : new double[]{0.08, 0.5, 0.92}) {
                Vec3d point = new Vec3d(base.getX() + panel.x(u, -0.35), base.getY(), base.getZ() + panel.z(u, -0.35));
                if (world.isSpaceEmpty(null, Box.of(point, 0.3, 0.05, 0.3))) throw new AssertionError("Floor gap " + label);
            }
            Vec3d centre = new Vec3d(base.getX() + panel.x(0.5, 0), base.getY() + 0.91, base.getZ() + panel.z(0.5, 0));
            if (world.isSpaceEmpty(null, Box.of(centre, 0.6, 1.8, 0.6)) != open.contains(base)) {
                throw new AssertionError("Player passage mismatch " + label);
            }
        }
    }

    private static boolean move(World world, Panel panel, double u, double depth, double endU, double endDepth, double dy) {
        var base = panel.base();
        double x = panel.x(u, depth), z = panel.z(u, depth);
        var box = Box.of(new Vec3d(base.getX() + x, base.getY() + .9, base.getZ() + z), .6, 1.8, .6);
        var desired = new Vec3d(panel.x(endU, endDepth) - x, dy, panel.z(endU, endDepth) - z);
        var actual = Entity.adjustMovementForCollisions(world.getPlayers().get(0), desired, box, world, List.of());
        return actual.squaredDistanceTo(desired.x, 0, desired.z) < 1e-12;
    }

    private static void checkResults(MinecraftClient client, String query, int expected) {
        search(client, query);
        var screen = client.currentScreen;
        int left = (screen.width - 320) / 2, y = (screen.height - 240) / 2 + 99;
        // Probe the actual clickable row, dropping back outside editable slots.
        int count = 0;
        for (int x = left + 5; x < left + 320; x += 20) {
            if (screen.mouseClicked(x, y, 0)) count++;
            screen.mouseReleased(x, y, 0);
        }
        if (count != expected) throw new AssertionError(query + ": expected " + expected + " PSDs, found " + count);
    }

    private static List<TextFieldWidget> offsets(MinecraftClient client) {
        return client.currentScreen.children().stream().filter(TextFieldWidget.class::isInstance)
                .map(TextFieldWidget.class::cast).skip(1).toList();
    }

    private static void search(MinecraftClient client, String query) {
        client.currentScreen.children().stream().filter(TextFieldWidget.class::isInstance)
                .map(TextFieldWidget.class::cast).findFirst().orElseThrow().setText(query);
    }

    private static void drag(MinecraftClient client, int fromX, int fromY, int toX) {
        var screen = client.currentScreen;
        int left = (screen.width - 320) / 2, top = (screen.height - 240) / 2;
        screen.mouseClicked(left + fromX, top + fromY, 0);
        screen.mouseReleased(left + toX, top + 144, 0);
    }

    private static void click(MinecraftClient client, String label) {
        var screen = client.currentScreen;
        if (label.equals("PSD Properties")) {
            screen.mouseClicked(screen.width - 50, screen.height - 10, 0);
        } else {
            screen.children().stream().filter(c -> c instanceof ButtonWidget b && b.active && b.getMessage().getString().equals(label))
                    .map(ButtonWidget.class::cast).findFirst().orElseThrow().onPress();
        }
    }

    private static void checkWing(RailPlacementPlanner.Plan plan, Panel panel, net.minecraft.util.shape.VoxelShape shape) {
        boolean start = panel == plan.panels().get(0);
        var section = plan.sections().get(start ? 0 : plan.sections().size() - 1);
        boolean left = start == (section.travelDirection() == panel.facing().rotateYClockwise());
        double u = left ? 0.15625 : 0.84375;
        double x = panel.x(u, -0.71875), z = panel.z(u, -0.71875);
        if (shape.getBoundingBoxes().stream().noneMatch(box -> box.contains(x, 0.5, z)))
            throw new AssertionError("Missing angled glass at " + panel.base());
        if (shape.getBoundingBoxes().stream().anyMatch(box -> box.contains(panel.x(1 - u, -0.71875), 0.5, panel.z(1 - u, -0.71875))))
            throw new AssertionError("Invisible wall at " + panel.base());
    }

    private static void check(MinecraftClient client, RailPlacementPlanner.Plan plan) {
        for (Panel panel : plan.panels()) {
            for (int i = -1; i < 3; i++) {
                var pos = panel.base().up(i);
                var state = client.world.getBlockState(pos);
                Panel actual = PanelIndex.CLIENT.panel(pos, state);
                if (actual == null || actual.type() != panel.type()) throw new AssertionError("Wrong PSD " + state + " at " + pos);
                if (panel.type().kind() == PsdType.Kind.GLASS_END && i >= 0)
                    checkWing(plan, panel, state.getCollisionShape(client.world, pos));
                if (state.getOutlineShape(client.world, pos) != PanelIndex.CLIENT.shape(pos, state)) {
                    throw new AssertionError("Missing shape " + pos);
                }
            }
        }
    }
}
