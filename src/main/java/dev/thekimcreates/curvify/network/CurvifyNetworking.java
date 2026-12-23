package dev.thekimcreates.curvify.network;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.placement.CurvifyPlacementService;
import dev.thekimcreates.curvify.placement.PlacementConfig;
import dev.thekimcreates.curvify.state.CurvifyPlacementState;
import dev.thekimcreates.curvify.state.PanelCodec;
import dev.thekimcreates.curvify.state.TrainStops;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;

public final class CurvifyNetworking {
    public static final Identifier REQUEST_CONFIG = id("request_config_v5");
    public static final Identifier CONFIG_SYNC = id("config_sync_v5");
    public static final Identifier SAVE = id("save_v5");
    public static final Identifier CONFIRM = id("confirm_replace");
    public static final Identifier DELETE = id("delete");
    public static final Identifier PANELS = id("panels_v3");
    public static final Identifier DOOR = id("door_v1");
    private static final int MAX_RAIL_ID_LENGTH = 128;

    private CurvifyNetworking() {
    }

    public static void registerServerReceivers() {
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TrainStops.clear();
            CurvifyPlacementService.clearPending();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CurvifyPlacementService.cancel(handler.player));
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 40 == 0) {
                TrainStops.expire();
                CurvifyPlacementService.expire(server.getTicks());
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(DOOR, (server, player, handler, buffer, sender) -> {
            var pos = buffer.readBlockPos();
            int step = buffer.readUnsignedByte();
            server.execute(() -> TrainStops.receive(player, pos, step));
        });
        ServerPlayNetworking.registerGlobalReceiver(CONFIRM, (server, player, handler, buffer, sender) -> {
            var token = buffer.readUuid();
            boolean proceed = buffer.readBoolean();
            server.execute(() -> CurvifyPlacementService.confirm(player, token, proceed));
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> syncWorld(handler.player));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> syncWorld(player));
        ServerPlayerEvents.AFTER_RESPAWN.register((previous, player, alive) -> syncWorld(player));
        ServerPlayNetworking.registerGlobalReceiver(REQUEST_CONFIG, (server, player, handler, buffer, sender) -> {
            final String railId = buffer.readString(MAX_RAIL_ID_LENGTH);
            server.execute(() -> sendConfig(player, railId));
        });

        ServerPlayNetworking.registerGlobalReceiver(SAVE, (server, player, handler, buffer, sender) -> {
            final String railId = buffer.readString(MAX_RAIL_ID_LENGTH);
            final PlacementConfig config;
            try {
                config = PlacementConfig.read(buffer);
            } catch (RuntimeException exception) {
                Curvify.LOGGER.warn("Rejected invalid PSD configuration from {}", player.getName().getString());
                return;
            }
            server.execute(() -> CurvifyPlacementService.save(player, railId, config));
        });

        ServerPlayNetworking.registerGlobalReceiver(DELETE, (server, player, handler, buffer, sender) -> {
            final String railId = buffer.readString(MAX_RAIL_ID_LENGTH);
            server.execute(() -> CurvifyPlacementService.delete(player, railId));
        });
    }

    public static void askReplace(ServerPlayerEntity player, java.util.UUID token, int count) {
        var buffer = PacketByteBufs.create();
        buffer.writeUuid(token);
        buffer.writeVarInt(count);
        ServerPlayNetworking.send(player, CONFIRM, buffer);
    }

    private static void syncWorld(ServerPlayerEntity player) {
        CurvifyPlacementService.cancel(player);
        sendPanels(player, "", new byte[0], PlacementConfig.DEFAULT.platformBlockItemId());
        CurvifyPlacementState.get(player.getServerWorld()).forEach((id, record) -> {
            if (!record.panels().isEmpty()) sendPanels(player, id, PanelCodec.encode(record.panels()), record.config().platformBlockItemId());
        });
    }

    public static void broadcast(ServerWorld world, String railId) {
        var record = CurvifyPlacementState.get(world).get(railId);
        byte[] data = record.map(value -> PanelCodec.encode(value.panels())).orElseGet(() -> new byte[0]);
        Identifier edge = record.map(value -> value.config().platformBlockItemId()).orElse(PlacementConfig.DEFAULT.platformBlockItemId());
        world.getPlayers().forEach(player -> sendPanels(player, railId, data, edge));
    }

    private static void sendPanels(ServerPlayerEntity player, String railId, byte[] panels, Identifier edge) {
        PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeIdentifier(player.getServerWorld().getRegistryKey().getValue());
        buffer.writeString(railId);
        buffer.writeByteArray(panels);
        buffer.writeIdentifier(edge);
        ServerPlayNetworking.send(player, PANELS, buffer);
    }

    private static void sendConfig(ServerPlayerEntity player, String railId) {
        final PlacementConfig config = CurvifyPlacementService.getConfig(player.getServerWorld(), railId);
        final PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeString(railId);
        config.write(buffer);
        ServerPlayNetworking.send(player, CONFIG_SYNC, buffer);
    }

    private static Identifier id(String path) {
        return new Identifier(Curvify.MOD_ID, path);
    }
}
