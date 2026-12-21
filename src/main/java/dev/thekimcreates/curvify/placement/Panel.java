package dev.thekimcreates.curvify.placement;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

/**
 * A metre of PSD, ordered from left to right when looking at the rail.
 * Edge positions are relative to the anchor centre, never absolute world floats.
 * Adjacent panels share both the edge and its inward normal to seal the frame.
 */
public record Panel(BlockPos base, PsdType type, Direction facing, Edge left, Edge right) {
    // MTR glass spans 2..4 pixels from the track-facing edge, doors span 0..2.
    public static final double MID_PLANE = 6.0 / 16;

    public Panel {
        if (!facing.getAxis().isHorizontal()) throw new IllegalArgumentException("Invalid panel direction");
    }

    public double dx() { return right.x - left.x; }
    public double dz() { return right.z - left.z; }
    public double width() { return Math.hypot(dx(), dz()); }

    public double yaw() {
        final Direction axis = facing.rotateYClockwise();
        return Math.atan2(axis.getOffsetZ(), axis.getOffsetX()) - Math.atan2(dz(), dx());
    }

    public double modelX() { return (left.x + right.x) / 2 - MID_PLANE * dz() / width(); }
    public double modelZ() { return (left.z + right.z) / 2 + MID_PLANE * dx() / width(); }

    public double across(double x, double z) {
        return 0.5 + (z - 0.5) * facing.getOffsetX() - (x - 0.5) * facing.getOffsetZ();
    }

    public double depth(double x, double z) {
        return (x - 0.5) * facing.getOffsetX() + (z - 0.5) * facing.getOffsetZ() - MID_PLANE;
    }

    public double x(double along, double depth) {
        return 0.5 + left.x + dx() * along + (left.nx + (right.nx - left.nx) * along) * depth;
    }

    public double z(double along, double depth) {
        return 0.5 + left.z + dz() * along + (left.nz + (right.nz - left.nz) * along) * depth;
    }

    public record Edge(double x, double z, double nx, double nz) {
        public Edge {
            if (!(Math.abs(x) <= 4 && Math.abs(z) <= 4 && Math.abs(Math.hypot(nx, nz) - 1) < 0.01)) {
                throw new IllegalArgumentException("Invalid panel edge");
            }
        }
    }
}
