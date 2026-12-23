package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import dev.thekimcreates.curvify.util.BlockStateUtil;
import net.minecraft.client.MinecraftClient;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.World;
import org.mtr.mod.render.RenderRouteBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** MTR crops the shared route texture using the two ends of a merged span. */
@Mixin(value = RenderRouteBase.class, remap = false)
public abstract class RouteSeamMixin {
    @Unique
    private static boolean curvify$joined(net.minecraft.block.BlockState state, boolean left) {
        String side = BlockStateUtil.value(state, "side");
        return side.equals("middle") || side.equals(left ? "right" : "left");
    }

    @Inject(method = "getTextureNumber", at = @At("HEAD"), cancellable = true)
    private void curvify$span(World world, BlockPos pos, Direction facing, boolean left,
                              CallbackInfoReturnable<Integer> result) {
        var state = world.data.getBlockState(pos.data);
        var entry = PanelIndex.CLIENT.find(pos.data, state);
        if (entry == null || !pos.data.equals(entry.panel.base().up(2))) return;
        int count = 0;
        while (curvify$joined(state, left)) {
            entry = entry.neighbor(left);
            if (entry == null || entry.panel.type() == null) break;
            var next = entry.panel.base().up(2);
            state = world.data.getBlockState(next);
            if (PanelIndex.CLIENT.find(next, state) != entry || !curvify$joined(state, !left)) break;
            count++;
        }
        result.setReturnValue(count);
    }

    @Redirect(method = "lambda$render$3", at = @At(value = "INVOKE",
            target = "Lorg/mtr/mapping/holder/BlockPos;offset(Lorg/mtr/mapping/holder/Direction;I)Lorg/mtr/mapping/holder/BlockPos;"))
    private BlockPos curvify$origin(BlockPos pos, Direction direction, int distance) {
        var world = MinecraftClient.getInstance().world;
        var entry = world == null ? null : PanelIndex.CLIENT.find(pos.data, world.getBlockState(pos.data));
        if (entry == null || !pos.data.equals(entry.panel.base().up(2))) return pos.offset(direction, distance);
        for (int i = 0; i < distance && entry != null; i++) entry = entry.neighbor(true);
        return entry == null ? pos : new BlockPos(entry.panel.base().up(2));
    }
}
