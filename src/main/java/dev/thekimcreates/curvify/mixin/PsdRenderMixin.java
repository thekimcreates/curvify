package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import org.mtr.mod.render.RenderPSDAPGDoor;
import org.mtr.mod.render.RenderRouteBase;
import org.mtr.mod.render.StoredMatrixTransformations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** MTR queues its own matrices for later. Set the frame before MTR copies it for each animated part. */
@Mixin(value = {RenderPSDAPGDoor.class, RenderRouteBase.class}, remap = false)
public abstract class PsdRenderMixin {
    @Redirect(method = "render", at = @At(value = "NEW", target = "(DDD)Lorg/mtr/mod/render/StoredMatrixTransformations;"))
    private StoredMatrixTransformations curvify$frame(double x, double y, double z) {
        var world = MinecraftClient.getInstance().world;
        BlockPos pos = BlockPos.ofFloored(x, y, z);
        Panel panel = world == null ? null : PanelIndex.CLIENT.panel(pos, world.getBlockState(pos));
        if (panel == null) return new StoredMatrixTransformations(x, y, z);
        StoredMatrixTransformations frame = new StoredMatrixTransformations(x + panel.modelX(), y, z + panel.modelZ());
        float yaw = (float) panel.yaw();
        float span = (float) panel.width();
        boolean alongX = panel.facing().getOffsetZ() != 0;
        frame.add(graphics -> {
            graphics.rotateYRadians(yaw);
            graphics.scale(alongX ? span : 1, 1, alongX ? 1 : span);
        });
        return frame;
    }
}
