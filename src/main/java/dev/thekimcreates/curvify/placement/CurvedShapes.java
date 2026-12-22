package dev.thekimcreates.curvify.placement;

import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.block.BlockState;
import net.minecraft.state.property.Property;

/** Approximate the same ruled surface used by the mesh with narrow axis-aligned strips. */
public final class CurvedShapes {
    private CurvedShapes() {}

    public static VoxelShape panel(Panel panel, boolean header, double opening, boolean right) {
        if (opening >= 1) return VoxelShapes.empty();
        double back = header ? -0.25 : panel.type().kind() == PsdType.Kind.DOOR ? 0 : -0.125;
        double front = header || panel.type().kind() == PsdType.Kind.DOOR ? 0.125 : 0;
        return band(panel, right ? opening : 0, right ? 1 : 1 - opening, back, front, 0, 1);
    }

    /** MTR draws a diagonal pane at each exposed end, with a square return above it. */
    public static VoxelShape glassEnd(Panel panel, BlockState state, boolean header) {
        VoxelShape shape = header ? panel(panel, true, 0, false) : VoxelShapes.empty();
        for (boolean left : new boolean[]{true, false}) {
            String side = left ? "left" : "right";
            Property<?> property = state.getBlock().getStateManager().getProperty((header ? "air_" : "touching_") + side);
            String value = property == null ? "" : propertyValue(state, property);
            if (header) {
                if ("true".equals(value)) {
                    shape = VoxelShapes.union(shape, band(panel, left ? 0 : 0.625, left ? 0.375 : 1,
                            -0.875, -0.25, 0, 1));
                }
            } else if ("air".equals(value)) {
                // The ten-pixel pane runs at 45 degrees from the rear corner
                // to the fixed frame. Keep the strips within the platform.
                for (int pixel = 0; pixel < 10; pixel++) {
                    double a = pixel / 16.0, b = (pixel + 1) / 16.0;
                    shape = VoxelShapes.union(shape, band(panel, left ? a : 1 - b, left ? b : 1 - a,
                            Math.max(-0.875, -0.90625 + a), -0.84375 + b, 0, 1));
                }
            } else {
                shape = VoxelShapes.union(shape, band(panel, left ? 0 : 0.5, left ? 0.5 : 1,
                        "door".equals(value) ? -0.3125 : -0.25, -0.125, 0, 1));
            }
        }
        return shape;
    }

    private static <T extends Comparable<T>> String propertyValue(BlockState state, Property<T> property) {
        return property.name(state.get(property));
    }

    public static VoxelShape edge(Panel panel, VoxelShape original) {
        VoxelShape result = VoxelShapes.empty();
        for (var box : original.getBoundingBoxes()) {
            double u1 = panel.across(box.minX, box.minZ), u2 = panel.across(box.maxX, box.maxZ);
            double d1 = panel.depth(box.minX, box.minZ), d2 = panel.depth(box.maxX, box.maxZ);
            result = VoxelShapes.union(result, band(panel, Math.min(u1, u2), Math.max(u1, u2),
                    Math.min(d1, d2), Math.max(d1, d2), box.minY, box.maxY));
        }
        return result;
    }

    private static VoxelShape band(Panel panel, double start, double end, double back, double front,
                                   double bottom, double top) {
        // Subdivide in both directions. A single deep box on a diagonal would
        // leave a large triangular invisible ledge at each outside corner.
        int rows = Math.max(1, (int) Math.ceil((front - back) * 8));
        int steps = Math.max(1, (int) Math.ceil((end - start) * 12));
        VoxelShape shape = VoxelShapes.empty();
        for (int i = 0; i < steps; i++) {
            for (int k = 0; k < rows; k++) {
                double minX = 10, maxX = -10, minZ = 10, maxZ = -10;
                for (int j = 0; j < 4; j++) {
                    double u = start + (end - start) * (i + (j & 1)) / steps;
                    double d = back + (front - back) * (k + (j >> 1)) / rows;
                    double x = panel.x(u, d), z = panel.z(u, d);
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minZ = Math.min(minZ, z);
                    maxZ = Math.max(maxZ, z);
                }
                shape = VoxelShapes.union(shape, VoxelShapes.cuboid(minX, bottom, minZ, maxX, top, maxZ));
            }
        }
        return shape;
    }
}
