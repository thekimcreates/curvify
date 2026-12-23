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

    /** A bare edge retains its curve even when there is no PSD above it. */
    public Panel withType(PsdType replacement) {
        return new Panel(base, replacement, facing, left, right);
    }

    public boolean door() {
        return type != null && type.kind() == PsdType.Kind.DOOR;
    }

    /** True if the adjacent column starts at this panel's right seam. */
    public boolean rightOf(Panel adjacent) {
        return Math.abs(base.getX() - adjacent.base.getX() + right.x - adjacent.left.x) < 0.001 &&
                Math.abs(base.getZ() - adjacent.base.getZ() + right.z - adjacent.left.z) < 0.001;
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
        double nx = left.nx + (right.nx - left.nx) * along;
        double nz = left.nz + (right.nz - left.nz) * along;
        return 0.5 + left.x + dx() * along + nx * depth / normalLength(nx, nz);
    }

    public double z(double along, double depth) {
        double nx = left.nx + (right.nx - left.nx) * along;
        double nz = left.nz + (right.nz - left.nz) * along;
        return 0.5 + left.z + dz() * along + nz * depth / normalLength(nx, nz);
    }

    // A linear blend of two normals shortens on a bend. Use a unit normal
    // so the lip and back stay one block apart, regardless of the grid anchor.
    private static double normalLength(double nx, double nz) {
        return Math.max(1e-9, Math.sqrt(nx * nx + nz * nz));
    }

    public record Edge(double x, double z, double nx, double nz) {
        public Edge {
            if (!(Math.abs(x) <= 4 && Math.abs(z) <= 4 && Math.abs(Math.hypot(nx, nz) - 1) < 0.01)) {
                throw new IllegalArgumentException("Invalid panel edge");
            }
        }
    }
}
