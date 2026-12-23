package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockCollisionSpliterator;
import net.minecraft.world.CollisionView;
import org.mtr.mod.block.BlockPSDAPGBase;
import org.mtr.mod.block.BlockPSDTop;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Vanilla skips diagonal neighbours except moving pistons. A warped block
 * can extend into that corner too. Never change the block's actual identity. */
@Mixin(BlockCollisionSpliterator.class)
public abstract class CollisionScanMixin {
    @Shadow @Final private BlockPos.Mutable pos;
    @Shadow @Final private CollisionView world;

    // Client push-out tests probe a whole grid cell, not the player's box.
    // A warped platform is not a solid cube even if its source material is.
    @Redirect(method = "computeNext", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;shouldSuffocate(Lnet/minecraft/world/BlockView;Lnet/minecraft/util/math/BlockPos;)Z"))
    private boolean curvify$gridPush(BlockState state, net.minecraft.world.BlockView view, BlockPos position) {
        return state.shouldSuffocate(view, position) && !curvify$managed(state);
    }

    @Redirect(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;exceedsCube()Z"))
    private boolean curvify$side(BlockState state) {
        return state.exceedsCube() || (PanelIndex.candidate(state.getBlock()) && curvify$managed(state));
    }

    @Redirect(method = "computeNext", at = @At(value = "INVOKE", target = "Lnet/minecraft/block/BlockState;isOf(Lnet/minecraft/block/Block;)Z"))
    private boolean curvify$corner(BlockState state, Block piston) {
        Block block = state.getBlock();
        return state.isOf(piston) || ((block instanceof BlockPSDAPGBase || block instanceof BlockPSDTop
                || PanelIndex.candidate(block)) && curvify$managed(state));
    }

    private boolean curvify$managed(BlockState state) {
        PanelIndex index = PanelIndex.forView(world);
        return index != null && index.find(pos, state) != null;
    }
}
