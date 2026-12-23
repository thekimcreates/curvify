package dev.thekimcreates.curvify.client;

import dev.thekimcreates.curvify.network.CurvifyNetworking;
import dev.thekimcreates.curvify.placement.PlacementConfig;
import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.state.PanelCodec;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.text.Text;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ChunkSectionPos;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class CurvifyClientNetworking {
    private static final Map<String, List<Panel>> rails = new HashMap<>();
    private CurvifyClientNetworking() {
    }

    public static void registerReceivers() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(CurvifyClientNetworking::clear));
        ClientPlayNetworking.registerGlobalReceiver(CurvifyNetworking.CONFIRM, (client, handler, buffer, sender) -> {
            var token = buffer.readUuid();
            int count = buffer.readVarInt();
            client.execute(() -> {
                if (client.getNetworkHandler() != handler || client.world == null) return;
                var previous = client.currentScreen;
                client.setScreen(new ConfirmScreen(proceed -> {
                    var reply = PacketByteBufs.create();
                    reply.writeUuid(token);
                    reply.writeBoolean(proceed);
                    ClientPlayNetworking.send(CurvifyNetworking.CONFIRM, reply);
                    client.setScreen(previous);
                }, Text.translatable("curvify.replace_title"), Text.translatable(
                        count == 1 ? "curvify.replace_one" : "curvify.replace_body", count),
                        Text.translatable("curvify.continue"), Text.translatable("curvify.cancel")));
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(CurvifyNetworking.PANELS, (client, handler, buffer, sender) -> {
            Identifier dimension = buffer.readIdentifier();
            String railId = buffer.readString(128);
            List<Panel> panels = PanelCodec.decode(buffer.readByteArray(PanelCodec.MAX_BYTES));
            Identifier edge = buffer.readIdentifier();
            client.execute(() -> {
                if (client.world == null || !dimension.equals(client.world.getRegistryKey().getValue())) return;
                if (railId.isEmpty()) {
                    clear();
                    return;
                }
                List<Panel> old = rails.getOrDefault(railId, List.of());
                PanelIndex.CLIENT.remove(old);
                if (panels.isEmpty()) rails.remove(railId);
                else rails.put(railId, panels);
                PanelIndex.CLIENT.add(railId, panels, edge);
                // Remesh even when a rail is reshaped with unchanged MTR block states.
                Set<ChunkSectionPos> sections = new HashSet<>();
                for (List<Panel> group : List.of(old, panels)) {
                    for (Panel panel : group) {
                        sections.add(ChunkSectionPos.from(panel.base().down()));
                        sections.add(ChunkSectionPos.from(panel.base()));
                        sections.add(ChunkSectionPos.from(panel.base().up(2)));
                    }
                }
                sections.forEach(s -> client.worldRenderer.scheduleBlockRender(s.getX(), s.getY(), s.getZ()));
            });
        });
        ClientPlayNetworking.registerGlobalReceiver(CurvifyNetworking.CONFIG_SYNC, (client, handler, buffer, sender) -> {
            final String railId = buffer.readString(128);
            final PlacementConfig config = PlacementConfig.read(buffer);
            client.execute(() -> {
                if (client.currentScreen instanceof PsdPropertiesScreen screen) {
                    screen.acceptServerConfig(railId, config);
                }
            });
        });
    }

    private static void clear() {
        rails.clear();
        PanelIndex.CLIENT.clear();
    }

    public static void requestConfig(String railId) {
        final PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeString(railId);
        ClientPlayNetworking.send(CurvifyNetworking.REQUEST_CONFIG, buffer);
    }

    public static void save(String railId, PlacementConfig config) {
        final PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeString(railId);
        config.write(buffer);
        ClientPlayNetworking.send(CurvifyNetworking.SAVE, buffer);
    }

    public static void delete(String railId) {
        final PacketByteBuf buffer = PacketByteBufs.create();
        buffer.writeString(railId);
        ClientPlayNetworking.send(CurvifyNetworking.DELETE, buffer);
    }

    public static void returnTo(net.minecraft.client.gui.screen.Screen previous) {
        MinecraftClient.getInstance().setScreen(previous);
    }
}
