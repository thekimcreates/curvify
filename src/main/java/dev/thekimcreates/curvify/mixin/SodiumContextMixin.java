package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.client.SodiumContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderContext", remap = false)
public abstract class SodiumContextMixin implements SodiumContext {}
