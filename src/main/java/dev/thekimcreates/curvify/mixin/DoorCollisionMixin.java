package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import dev.thekimcreates.curvify.state.TrainStops;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.BlockView;
import org.mtr.mapping.holder.ShapeContext;
import org.mtr.mapping.holder.VoxelShape;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = BlockPSDAPGDoorBase.class, remap = false)
public abstract class DoorCollisionMixin {
    @Redirect(method = "onBreak2", at = @At(value = "INVOKE",
            target = "Lorg/mtr/mapping/holder/BlockPos;offset(Lorg/mtr/mapping/holder/Direction;)Lorg/mtr/mapping/holder/BlockPos;"))
    private BlockPos curvify$breakMate(BlockPos pos, org.mtr.mapping.holder.Direction direction,
            org.mtr.mapping.holder.World world, BlockPos broken, BlockState state, org.mtr.mapping.holder.PlayerEntity player) {
        PanelIndex index = PanelIndex.forView(world.data);
        var entry = index == null ? null : index.find(broken.data, state.data);
        return entry == null ? pos.offset(direction) :
                new BlockPos(entry.other().up(pos.data.getY() - entry.panel.base().getY()));
    }

    @Inject(method = "getCollisionShape2", at = @At("HEAD"), cancellable = true)
    private void curvify$opening(BlockState state, BlockView view, BlockPos pos, ShapeContext context,
                                 CallbackInfoReturnable<VoxelShape> result) {
        if (!(view.data instanceof World world)) return;
        PanelIndex index = PanelIndex.forView(world);
        var entry = index == null ? null : index.find(pos.data, state.data);
        if (entry == null) return;
        double opening = 0;
        if (world instanceof ServerWorld server) opening = TrainStops.opening(server, entry);
        else if (world.getBlockEntity(entry.panel.base()) instanceof BlockPSDAPGDoorBase.BlockEntityBase door) {
            opening = door.getDoorValue();
        }
        result.setReturnValue(new VoxelShape(entry.moving(opening)));
    }
}
