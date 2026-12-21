package dev.thekimcreates.curvify.client;

import dev.thekimcreates.curvify.placement.Panel;
import dev.thekimcreates.curvify.state.PanelIndex;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.util.ModelIdentifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;

import java.util.Set;
import java.util.function.Supplier;

/** Warp the actual resource-pack model in the chunk mesh, including multipart glass ends and headers. */
public final class CurvedPsdModel extends ForwardingBakedModel {
    private static final Set<String> MODELS = Set.of("psd_top", "psd_glass", "psd_glass_2",
            "psd_glass_end", "psd_glass_end_2");

    public static void register() {
        ModelLoadingPlugin.register(context -> context.modifyModelAfterBake().register((model, bake) -> {
            if (model != null && bake.id() instanceof ModelIdentifier id && id.getNamespace().equals("mtr")
                    && MODELS.contains(id.getPath()) && !id.getVariant().equals("inventory")) {
                return new CurvedPsdModel(model);
            }
            return model;
        }));
    }

    private CurvedPsdModel(BakedModel model) {
        wrapped = model;
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockRenderView view, BlockState state, BlockPos pos,
                               Supplier<Random> random, RenderContext context) {
        Panel panel = PanelIndex.CLIENT.panel(pos, state);
        if (panel == null) {
            super.emitBlockQuads(view, state, pos, random, context);
            return;
        }
        context.pushTransform(quad -> bend(quad, panel));
        try {
            super.emitBlockQuads(view, state, pos, random, context);
        } finally {
            context.popTransform();
        }
    }

    static boolean bend(MutableQuadView quad, Panel panel) {
        quad.cullFace(null).nominalFace(null);
        for (int i = 0; i < 4; i++) {
            double u = panel.across(quad.x(i), quad.z(i));
            double depth = panel.depth(quad.x(i), quad.z(i));
            quad.pos(i, (float) panel.x(u, depth), quad.y(i), (float) panel.z(u, depth));
        }
        var normal = quad.faceNormal();
        for (int i = 0; i < 4; i++) quad.normal(i, normal.x(), normal.y(), normal.z());
        return true;
    }
}
