package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.client.SodiumContext;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import java.util.ArrayList;
import java.util.List;

/** Sodium 0.5's native chunk builder reads baked quads instead of invoking emitBlockQuads. */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer", remap = false)
public abstract class SodiumGeometryMixin {
    @Inject(method = "getGeometry", at = @At("RETURN"), cancellable = true, require = 0)
    private void curvify$bend(@Coerce Object context, Direction face, CallbackInfoReturnable<List<BakedQuad>> result) {
        if (result.getReturnValue().isEmpty() || !(context instanceof SodiumContext ctx)) return;
        var panel = PanelIndex.CLIENT.panel(ctx.pos(), ctx.state());
        if (panel == null) return;
        boolean edge = ctx.pos().getY() < panel.base().getY();
        List<BakedQuad> transformed = new ArrayList<>(result.getReturnValue().size());
        for (var quad : result.getReturnValue()) {
            int[] data = quad.getVertexData().clone();
            for (int i = 0; i < 4; i++) {
                int offset = i * (data.length / 4);
                float x = Float.intBitsToFloat(data[offset]), z = Float.intBitsToFloat(data[offset + 2]);
                double u = panel.across(x, z), d = panel.depth(x, z);
                data[offset] = Float.floatToRawIntBits((float) panel.x(u, d));
                data[offset + 2] = Float.floatToRawIntBits((float) panel.z(u, d));
                float y = Float.intBitsToFloat(data[offset + 1]);
                if (edge && y >= 1) data[offset + 1] = Float.floatToRawIntBits(y + .0008f);
                data[offset + 7] = 0;
            }
            transformed.add(new BakedQuad(data, quad.getColorIndex(), quad.getFace(), quad.getSprite(), quad.hasShade()));
        }
        result.setReturnValue(transformed);
    }

    @Inject(method = "isFaceVisible", at = @At("HEAD"), cancellable = true, require = 0)
    private void curvify$visible(@Coerce Object context, Direction face, CallbackInfoReturnable<Boolean> result) {
        if (context instanceof SodiumContext ctx && PanelIndex.CLIENT.find(ctx.pos(), ctx.state()) != null)
            result.setReturnValue(true);
    }
}
