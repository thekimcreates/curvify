package dev.thekimcreates.curvify.placement;

import net.minecraft.util.shape.ArrayVoxelShape;
import net.minecraft.util.shape.BitSetVoxelSet;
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
        // Use the same four vertices as the rendered quad. Scan horizontal
        // strips instead of stacking oversized boxes around rotated tiles.
        double[] x = { panel.x(start, back), panel.x(end, back), panel.x(end, front), panel.x(start, front) };
        double[] z = { panel.z(start, back), panel.z(end, back), panel.z(end, front), panel.z(start, front) };
        double minX = Math.min(Math.min(x[0], x[1]), Math.min(x[2], x[3]));
        double minZ = Math.min(Math.min(z[0], z[1]), Math.min(z[2], z[3]));
        double maxX = Math.max(Math.max(x[0], x[1]), Math.max(x[2], x[3]));
        double maxZ = Math.max(Math.max(z[0], z[1]), Math.max(z[2], z[3]));
        if (maxX <= minX || maxZ <= minZ) return VoxelShapes.empty();
        boolean rectangle = true;
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            if (Math.abs(x[i] - x[j]) > 1e-7 && Math.abs(z[i] - z[j]) > 1e-7) rectangle = false;
        }
        if (rectangle) return VoxelShapes.cuboid(minX, bottom, minZ, maxX, top, maxZ);
        int width = (int) Math.ceil((maxX - minX) * 32);
        int rows = (int) Math.ceil((maxZ - minZ) * 32);
        double dx = (maxX - minX) / width;
        var cells = new BitSetVoxelSet(width, 1, rows);
        double[] xs = points(minX, maxX, width), zs = points(minZ, maxZ, rows);
        for (int row = 0; row < rows; row++) {
            double lo = maxX, hi = minX;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                int a = z[i] < z[j] ? i : j, b = a == i ? j : i;
                if (z[b] < zs[row] || z[a] > zs[row + 1]) continue;
                double dz = z[b] - z[a];
                double slope = dz == 0 ? 0 : (x[b] - x[a]) / dz;
                double from = x[a] + Math.max(0, zs[row] - z[a]) * slope;
                double to = x[b] - Math.max(0, z[b] - zs[row + 1]) * slope;
                lo = Math.min(lo, Math.min(from, to));
                hi = Math.max(hi, Math.max(from, to));
            }
            int first = Math.max(0, (int) Math.floor((lo - minX) / dx));
            int limit = Math.min(width, (int) Math.ceil((hi - minX) / dx));
            for (int col = first; col < limit; col++) cells.set(col, 0, row);
        }
        return new BandShape(cells, xs, new double[]{bottom, top}, zs);
    }

    private static double[] points(double start, double end, int count) {
        double[] result = new double[count + 1];
        for (int i = 0; i < count; i++) result[i] = start + (end - start) * i / count;
        result[count] = end;
        return result;
    }

    private static final class BandShape extends ArrayVoxelShape {
        private BandShape(BitSetVoxelSet cells, double[] x, double[] y, double[] z) {
            super(cells, x, y, z);
        }
    }
}
