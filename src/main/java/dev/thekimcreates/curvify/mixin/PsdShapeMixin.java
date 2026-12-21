package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.CurvifyPlacementState;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockSettings;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.BlockView;
import org.mtr.mapping.holder.ShapeContext;
import org.mtr.mapping.holder.VoxelShape;
import org.mtr.mod.block.BlockPSDAPGBase;
import org.mtr.mod.block.BlockPSDTop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = {BlockPSDAPGBase.class, BlockPSDTop.class}, remap = false)
public abstract class PsdShapeMixin {
    // Avoid the per-block-state shape cache. Adjacent identical glass blocks can have different angles.
    @Redirect(method = "<init>", at = @At(value = "INVOKE",
            target = "Lorg/mtr/mapping/holder/BlockSettings;nonOpaque()Lorg/mtr/mapping/holder/BlockSettings;"))
    private static BlockSettings curvify$dynamic(BlockSettings settings) {
        return settings.nonOpaque().dynamicBounds();
    }

    @Inject(method = "getOutlineShape2", at = @At("HEAD"), cancellable = true)
    private void curvify$shape(BlockState state, BlockView view, BlockPos pos, ShapeContext context,
                               CallbackInfoReturnable<VoxelShape> result) {
        if (!(view.data instanceof World world)) return;
        PanelIndex index;
        if (world.isClient) index = PanelIndex.CLIENT;
        else if (world instanceof ServerWorld server && server.getServer().isOnThread()) {
            index = CurvifyPlacementState.get(server).index;
        } else return;
        var shape = index.shape(pos.data, state.data);
        if (shape != null) result.setReturnValue(new VoxelShape(shape));
    }
}
