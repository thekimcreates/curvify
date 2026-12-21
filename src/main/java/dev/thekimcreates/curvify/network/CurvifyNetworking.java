package dev.thekimcreates.curvify.network;

import dev.thekimcreates.curvify.Curvify;
import dev.thekimcreates.curvify.placement.CurvifyPlacementService;
import dev.thekimcreates.curvify.placement.PlacementConfig;
import dev.thekimcreates.curvify.state.CurvifyPlacementState;
import dev.thekimcreates.curvify.state.PanelCodec;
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
    public static final Identifier REQUEST_CONFIG = id("request_config");
    public static final Identifier CONFIG_SYNC = id("config_sync");
    public static final Identifier SAVE = id("save");
    public static final Identifier DELETE = id("delete");
    public static final Identifier PANELS = id("panels_v1");
    private static final int MAX_RAIL_ID_LENGTH = 128;

    private CurvifyNetworking() {
    }

    public static void registerServerReceivers() {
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

    private static void syncWorld(ServerPlayerEntity player) {
        sendPanels(player, "", new byte[0]);
        CurvifyPlacementState.get(player.getServerWorld()).forEach((id, record) -> {
            if (!record.panels().isEmpty()) sendPanels(player, id, PanelCodec.encode(record.panels()));
        });
    }

    public static void broadcast(ServerWorld world, String railId) {
        byte[] data = CurvifyPlacementState.get(world).get(railId)
                .map(record -> PanelCodec.encode(record.panels())).orElseGet(() -> new byte[0]);
        world.getPlayers().forEach(player -> sendPanels(player, railId, data));
    }

    private static void sendPanels(ServerPlayerEntity player, String railId, byte[] panels) {
        PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeIdentifier(player.getServerWorld().getRegistryKey().getValue());
        buffer.writeString(railId);
        buffer.writeByteArray(panels);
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
