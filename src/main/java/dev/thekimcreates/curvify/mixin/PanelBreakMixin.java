package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.placement.PlatformInteractions;
import net.minecraft.block.BlockState;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.network.ServerPlayerInteractionManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayerInteractionManager.class)
public abstract class PanelBreakMixin {
    @Shadow protected ServerWorld world;
    @Shadow @Final protected ServerPlayerEntity player;
    @Unique private BlockState curvify$before;

    // Creative MTR doors can remove themselves inside onBreak, before the
    // vanilla removeBlock call. Fabric's AFTER event is skipped in that case.
    @Inject(method = "tryBreakBlock", at = @At("HEAD"))
    private void curvify$beforeBreak(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        curvify$before = world.getBlockState(pos);
    }

    @Inject(method = "tryBreakBlock", at = @At("RETURN"))
    private void curvify$afterBreak(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ() && curvify$before != null)
            PlatformInteractions.afterBreak(world, player, pos, curvify$before);
        curvify$before = null;
    }
}
