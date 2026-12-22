package dev.thekimcreates.curvify.placement;

import net.minecraft.util.math.BlockPos;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Vector;

import java.util.ArrayList;
import java.util.List;

/** Samples horizontal arc length on the platform side, including the inner/outer bend difference. */
final class OffsetCurve {
    private final List<Point> points = new ArrayList<>();
    private final boolean rightSide;
    private final double startOffset;

    OffsetCurve(Rail rail, PlacementConfig config) {
        final double length = rail.railMath.getLength();
        if (!(length > 0 && length <= RailPlacementPlanner.MAX_CHANGED_BLOCKS / 4)) {
            throw new IllegalArgumentException("Rail length is invalid or too large");
        }
        rightSide = RailPlacementPlanner.rightSideOfTraversal(config.leftSide(), config.startFar());
        startOffset = config.offset().x();
        double lateral = RailPlacementPlanner.LATERAL_OFFSET + config.offset().z();
        final int steps = Math.max(1, (int) Math.ceil(length * 16));
        for (int i = 0; i <= steps; i++) {
            double s = length * i / steps;
            Vector p = rail.railMath.getPosition(s, config.startFar());
            Vector a = rail.railMath.getPosition(Math.max(0, s - 0.001), config.startFar());
            Vector b = rail.railMath.getPosition(Math.min(length, s + 0.001), config.startFar());
            double dx = b.x - a.x, dz = b.z - a.z;
            double norm = Math.hypot(dx, dz);
            if (norm < 1e-9) continue;
            double nx = dz / norm * (rightSide ? 1 : -1);
            double nz = -dx / norm * (rightSide ? 1 : -1);
            // Offset every rail sample along its own normal, then measure arc
            // length on the resulting parallel path, not on the centreline.
            double x = p.x - nx * lateral;
            double z = p.z - nz * lateral;
            double distance = 0;
            if (!points.isEmpty()) {
                Point last = points.get(points.size() - 1);
                double step = Math.hypot(x - last.x, z - last.z);
                if (step < 1e-9) continue;
                distance = last.distance + step;
            }
            if (!Double.isFinite(x + p.y + z + distance)) throw new IllegalArgumentException("Invalid rail coordinates");
            points.add(new Point(distance, x, p.y + config.offset().y(), z, nx, nz));
        }
        if (points.size() < 2) throw new IllegalArgumentException("No usable horizontal rail length");
    }

    double length() {
        return points.get(points.size() - 1).distance;
    }

    Point at(double distance) {
        // Move the entire run (including caps) along this path, without
        // changing repeat count or translating a bend along a world axis.
        double s = distance + startOffset;
        int lo = 0, hi = points.size() - 1;
        Point end = points.get(s < 0 ? 0 : hi);
        // Both extensions follow the endpoint tangent. A start cap occupies
        // negative distances so the first train door never shifts along the rail.
        if (s < 0 || s >= end.distance) {
            double extra = (s - end.distance) * (rightSide ? 1 : -1);
            return new Point(s, end.x - end.nz * extra, end.y, end.z + end.nx * extra, end.nx, end.nz);
        }
        while (lo + 1 < hi) {
            int mid = (lo + hi) >>> 1;
            if (points.get(mid).distance <= s) lo = mid;
            else hi = mid;
        }
        Point a = points.get(lo), b = points.get(hi);
        double t = (s - a.distance) / (b.distance - a.distance);
        double nx = a.nx + t * (b.nx - a.nx), nz = a.nz + t * (b.nz - a.nz);
        double scale = Math.hypot(nx, nz);
        return new Point(s, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t,
                a.z + (b.z - a.z) * t, nx / scale, nz / scale);
    }

    record Point(double distance, double x, double y, double z, double nx, double nz) {
        Panel.Edge relativeTo(BlockPos pos) {
            return new Panel.Edge(x - pos.getX() - 0.5, z - pos.getZ() - 0.5, nx, nz);
        }
    }
}
