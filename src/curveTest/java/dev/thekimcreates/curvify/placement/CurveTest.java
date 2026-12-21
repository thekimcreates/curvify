package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.client.CurvifyClientNetworking;
import dev.thekimcreates.curvify.state.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.RailModifierScreen;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.resource.DataConfiguration;
import net.minecraft.util.math.BlockPos;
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
    private final Rail rail = Rail.newPlatformRail(new Position(0, 74, 0), Angle.E,
            new Position(16, 74, 16), Angle.N, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(List.of("default")), TransportMode.TRAIN);
    private final String id = rail.getHexId();
    private final PlacementConfig config = PlacementConfig.DEFAULT;
    private final RailPlacementPlanner.Plan plan = RailPlacementPlanner.create(rail, config);
    private final PlacementConfig flipped = new PlacementConfig(List.of(PsdType.DOOR_2, PsdType.GLASS_2, PsdType.GLASS_END_2),
            config.platformBlockItemId(), true, true);
    private final RailPlacementPlanner.Plan other = RailPlacementPlanner.create(rail, flipped);
    private final String worldName = "CurveTest-" + UUID.randomUUID();
    private boolean started;
    private boolean rejoining;
    private int tick;
    private int age;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(MinecraftClient client) {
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
                        if (radius <= 14 && !plan.platformPositions().contains(new BlockPos(x, 74, z))) {
                            world.setBlockState(new BlockPos(x, 74, z), (radius > 11 && radius < 12 ? Blocks.YELLOW_CONCRETE : Blocks.SMOOTH_STONE).getDefaultState());
                        }
                    }
                }
                plan.platformPositions().forEach(pos -> world.setBlockState(pos, Blocks.SMOOTH_STONE.getDefaultState()));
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
        if (tick == 60) {
            click(client, "Save");
            client.setScreen(null);
        }
        if (tick == 125 || tick == 165 || tick == 185 || tick == 235 || tick == 280) {
            check(client, tick == 235 ? other : plan);
            try (var picture = ScreenshotRecorder.takeScreenshot(client.getFramebuffer())) {
                picture.writeTo(Path.of("curve-" + tick + ".png"));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            if (tick == 125) server.execute(() -> {
                var world = server.getOverworld();
                var record = CurvifyPlacementState.get(world).get(id).orElseThrow();
                if (PlacementRecord.fromNbt(record.toNbt()).panels().size() != plan.panels().size()) {
                    throw new AssertionError("Persistence failure");
                }
                world.getPlayers().get(0).teleport(world, 1, 76.3, 8, -104, 9);
            });
        }
        if (tick >= 166 && tick < 185) {
            for (Panel panel : plan.panels()) {
                if (client.world.getBlockEntity(panel.base()) instanceof BlockPSDAPGDoorBase.BlockEntityBase door) {
                    door.setDoorValue(0.7);
                    if (!client.world.getBlockState(panel.base()).getCollisionShape(client.world, panel.base()).isEmpty())
                        throw new AssertionError("Open door has collision");
                }
            }
        }
        if (tick == 190) {
            CurvifyClientNetworking.save(id, flipped);
            server.execute(() -> server.getOverworld().getPlayers().get(0).teleport(server.getOverworld(), 1, 93, 16, -135, 55));
        }
        if (tick == 240) {
            CurvifyClientNetworking.save(id, config);
            server.execute(() -> server.getOverworld().getPlayers().get(0).teleport(server.getOverworld(), 19, 82, 15, 137, 26));
        }
        if (tick == 285) {
            rejoining = true;
            client.world.disconnect();
            client.disconnect(new TitleScreen());
            client.setScreen(new TitleScreen());
            return;
        }
        if (tick == 350) {
            check(client, plan);
            for (Panel panel : plan.panels()) {
                var state = client.world.getBlockState(panel.base());
                if (state.getCollisionShape(client.world, panel.base()).isEmpty()) {
                    throw new AssertionError("Closed panel has no collision");
                }
            }
            Curvify.LOGGER.info("CurveTest reloaded saved panels");
            CurvifyClientNetworking.delete(id);
        }
        if (tick == 390) {
            var positions = plan.allPositions();
            positions.addAll(other.allPositions());
            for (BlockPos pos : positions) {
                var state = client.world.getBlockState(pos);
                if (plan.platformPositions().contains(pos) ? !state.isOf(Blocks.SMOOTH_STONE) : !state.isAir()) {
                    throw new AssertionError("Delete failed at " + pos);
                }
            }
            Curvify.LOGGER.info("CurveTest PASS: MTR rail, menu, sync, flipped layout, open/closed collision, reload and delete");
            client.scheduleStop();
        }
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

    private static void check(MinecraftClient client, RailPlacementPlanner.Plan plan) {
        for (Panel panel : plan.panels()) {
            for (int i = 0; i < 3; i++) {
                var pos = panel.base().up(i);
                var state = client.world.getBlockState(pos);
                if (PanelIndex.CLIENT.panel(pos, state) == null) throw new AssertionError("Missing PSD " + state + " at " + pos);
                if (panel.type().kind() != PsdType.Kind.GLASS_END && state.getOutlineShape(client.world, pos) != PanelIndex.CLIENT.shape(pos, state)) {
                    throw new AssertionError("Missing shape " + pos);
                }
            }
        }
    }
}
