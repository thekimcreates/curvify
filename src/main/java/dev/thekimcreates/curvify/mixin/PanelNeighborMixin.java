package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import org.mtr.mapping.holder.*;
import org.mtr.mod.block.BlockPSDAPGDoorBase;
import org.mtr.mod.block.BlockPSDAPGGlassEndBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Curved doors and end returns may be diagonally adjacent in the block grid. */
@Mixin(value = {BlockPSDAPGDoorBase.class, BlockPSDAPGGlassEndBase.class}, remap = false)
public abstract class PanelNeighborMixin {
    @Inject(method = "getStateForNeighborUpdate2", at = @At("HEAD"), cancellable = true)
    private void curvify$neighbor(BlockState state, Direction direction, BlockState neighbor, WorldAccess view,
                                  BlockPos pos, BlockPos neighborPos, CallbackInfoReturnable<BlockState> result) {
        if (direction == Direction.UP || direction == Direction.DOWN) return;
        PanelIndex index = PanelIndex.forView(view.data);
        if (index != null && index.find(pos.data, state.data) != null) result.setReturnValue(state);
    }
}
