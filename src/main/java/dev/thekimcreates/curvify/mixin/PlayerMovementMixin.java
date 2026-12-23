package dev.thekimcreates.curvify.mixin;

import dev.thekimcreates.curvify.state.PanelIndex;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(Entity.class)
public abstract class PlayerMovementMixin {
    // Vanilla resolves the larger horizontal component first. A diagonal wall can
    // clip that component even when the player is moving parallel to it. Once the
    // second axis has cleared the corner, sweep just the missing part again.
    @Inject(method = "adjustMovementForCollisions(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/math/Vec3d;Lnet/minecraft/util/math/Box;Lnet/minecraft/world/World;Ljava/util/List;)Lnet/minecraft/util/math/Vec3d;",
            at = @At("RETURN"), cancellable = true)
    private static void curvify$slide(Entity entity, Vec3d motion, Box box, World world, List<VoxelShape> others,
                                        CallbackInfoReturnable<Vec3d> result) {
        if (!(entity instanceof PlayerEntity) || motion.x == 0 || motion.z == 0 || motion.horizontalLengthSquared() > 1) return;
        Vec3d moved = result.getReturnValue();
        boolean xFirst = Math.abs(motion.x) >= Math.abs(motion.z);
        Direction.Axis axis = xFirst ? Direction.Axis.X : Direction.Axis.Z;
        double first = motion.getComponentAlongAxis(axis);
        double clipped = moved.getComponentAlongAxis(axis);
        if (Math.abs(first - clipped) < 1e-7 || (xFirst ? moved.z : moved.x) == 0) return;
        var index = PanelIndex.forView(world);
        if (index == null) return;
        Box raised = box.offset(0, moved.y, 0);
        Box scan = raised.stretch(xFirst ? first : 0, 0, xFirst ? 0 : first).expand(1, 0, 1);
        for (BlockPos pos : BlockPos.iterate(BlockPos.ofFloored(scan.minX, scan.minY, scan.minZ),
                BlockPos.ofFloored(scan.maxX, scan.maxY, scan.maxZ))) {
            if (!index.hasAnchor(pos)) continue;
            var state = world.getBlockState(pos);
            var entry = index.find(pos, state);
            if (entry == null || Math.abs(entry.panel.yaw()) < 1e-6) continue;
            var shape = state.getCollisionShape(world, pos).offset(pos.getX(), pos.getY(), pos.getZ());
            if (Math.abs(shape.calculateMaxDistance(axis, raised, first) - clipped) > 1e-7) continue;
            Vec3d rest = xFirst ? new Vec3d(first - clipped, 0, 0) : new Vec3d(0, 0, first - clipped);
            // A single-axis retry cannot re-enter this path. Keep entity,
            // block and border collisions, and never change Y or step height.
            var retry = Entity.adjustMovementForCollisions(entity, rest, box.offset(moved), world, others);
            // Only recover the first axis. The second may have hit a different wall.
            if (retry.equals(rest)) result.setReturnValue(xFirst ? new Vec3d(first, moved.y, moved.z)
                    : new Vec3d(moved.x, moved.y, first));
            else if (retry.dotProduct(rest) > 0) result.setReturnValue(moved.add(retry));
            return;
        }
    }
}
