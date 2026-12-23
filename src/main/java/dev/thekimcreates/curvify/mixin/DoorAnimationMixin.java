package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.network.CurvifyNetworking;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** MTR identifies car doors from client resources. Report the paired opening
 * only for nearby managed doors and only while the animation is active. */
@Mixin(value = BlockPSDAPGDoorBase.BlockEntityBase.class, remap = false)
public abstract class DoorAnimationMixin {
    @Unique private int curvify$sent;
    @Unique private long curvify$last;

    @Redirect(method = "getDoorValue", at = @At(value = "INVOKE",
            target = "Lorg/mtr/mapping/holder/BlockPos;offset(Lorg/mtr/mapping/holder/Direction;)Lorg/mtr/mapping/holder/BlockPos;"))
    private BlockPos curvify$mate(BlockPos pos, Direction direction) {
        var door = (BlockPSDAPGDoorBase.BlockEntityBase) (Object) this;
        if (door.getWorld() != null && door.getWorld().isClient) {
            var entry = PanelIndex.CLIENT.find(pos.data, door.getCachedState());
            if (entry != null) return new BlockPos(entry.other().up(pos.data.getY() - entry.panel.base().getY()));
        }
        return pos.offset(direction);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void curvify$animate(float elapsed, CallbackInfo ci) {
        var door = (BlockPSDAPGDoorBase.BlockEntityBase) (Object) this;
        var client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null || door.getWorld() != client.world) return;
        var pos = door.getPos();
        var entry = PanelIndex.CLIENT.find(pos, door.getCachedState());
        if (entry == null || !pos.equals(entry.pair()) || !pos.isWithinDistance(client.player.getPos(), 48)) return;
        long now = client.world.getTime();
        int step = (int) Math.floor(door.getDoorValue() * 32);
        if (step == curvify$sent && (step == 0 || now - curvify$last < 4)) return;
        if (!ClientPlayNetworking.canSend(CurvifyNetworking.DOOR)) return;
        curvify$sent = step;
        curvify$last = now;
        var buffer = PacketByteBufs.create();
        buffer.writeBlockPos(pos);
        buffer.writeByte(step);
        ClientPlayNetworking.send(CurvifyNetworking.DOOR, buffer);
    }
}
