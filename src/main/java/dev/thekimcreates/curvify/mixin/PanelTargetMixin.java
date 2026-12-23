package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class PanelTargetMixin {
    @Inject(method = "raycast", at = @At("RETURN"), cancellable = true)
    private void curvify$target(double reach, float tickDelta, boolean fluids, CallbackInfoReturnable<HitResult> result) {
        if (!((Object) this instanceof PlayerEntity player) || !player.getWorld().isClient ||
                reach > 10 || fluids || PanelIndex.CLIENT.isEmpty()) return;
        Vec3d start = player.getCameraPosVec(tickDelta);
        Vec3d end = start.add(player.getRotationVec(tickDelta).multiply(reach));
        var target = PanelIndex.CLIENT.target(player.getWorld(), start, end, result.getReturnValue());
        if (target != null) result.setReturnValue(target);
    }
}
