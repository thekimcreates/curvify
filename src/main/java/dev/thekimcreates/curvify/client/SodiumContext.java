package dev.thekimcreates.curvify.client;

import net.minecraft.block.BlockState;
import net.minecraft.util.math.BlockPos;

public interface SodiumContext {
    BlockPos pos();
    BlockState state();
}
