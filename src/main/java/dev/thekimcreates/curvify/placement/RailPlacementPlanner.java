package dev.thekimcreates.curvify.placement;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.mtr.core.data.Rail;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Visual geometry comes from the continuous curve. Only MTR storage and supports use grid cells. */
public final class RailPlacementPlanner {
    public static final double LATERAL_OFFSET = 2;
    public static final int MAX_CHANGED_BLOCKS = 20_000;

    private RailPlacementPlanner() {}

    public static final class FoldedPlatformException extends IllegalArgumentException {
        private FoldedPlatformException() {
            super("Platform folds across this bend. Reduce Z or flip sides.");
        }
    }

    public static Plan create(Rail rail, PlacementConfig config) {
        OffsetCurve curve = new OffsetCurve(rail, config);
        boolean right = rightSideOfTraversal(config.leftSide(), config.startFar());
        double length = curve.length();
        if (Math.abs(length - Math.rint(length)) < 1e-7 && length > 0.5) length = Math.rint(length);
        PatternMath.Coverage coverage = PatternMath.coverage(length, config.patternWidth());
        if (coverage.placedColumns() + config.capWidth() > MAX_CHANGED_BLOCKS / 4) {
            throw new IllegalArgumentException("Placement too large");
        }

        List<SectionPlacement> sections = new ArrayList<>();
        List<Panel> panels = new ArrayList<>();
        Set<BlockPos> platform = new LinkedHashSet<>();
        Set<Long> used = new HashSet<>();
        // Reserve the repeating layout first: adding a cap must not move a
        // door's grid anchor, which MTR uses to detect a train at the stop.
        for (int repeat = 0; repeat < coverage.repeats(); repeat++) {
            if (config.pattern().isEmpty()) {
                section(curve, panels.size(), null, right, used, panels, platform);
                continue;
            }
            for (PsdType type : config.pattern()) {
                sections.add(section(curve, panels.size(), type, right, used, panels, platform));
            }
        }
        for (PsdType type : config.endCaps()) {
            sections.add(section(curve, panels.size(), type, right, used, panels, platform));
        }
        if (!config.startCaps().isEmpty()) {
            List<Panel> prefix = new ArrayList<>();
            List<SectionPlacement> startSections = new ArrayList<>();
            int start = -config.startWidth();
            for (PsdType type : config.startCaps()) {
                startSections.add(section(curve, start + prefix.size(), type, right, used, prefix, platform));
            }
            sections.addAll(0, startSections);
            panels.addAll(0, prefix);
        }
        return new Plan(List.copyOf(sections), Set.copyOf(platform), coverage, List.copyOf(panels));
    }

    private static SectionPlacement section(OffsetCurve curve, int start, PsdType type, boolean right,
                                            Set<Long> used, List<Panel> panels, Set<BlockPos> platform) {
        int width = type == null ? 1 : type.width();
        Anchor anchor = anchor(curve, start, width, used);
        Direction facing = right ? anchor.travel.rotateYCounterclockwise() : anchor.travel.rotateYClockwise();
        List<BlockPos> bases = new ArrayList<>();
        for (int i = 0; i < width; i++) {
            BlockPos base = anchor.first.offset(anchor.travel, i);
            used.add(key(base));
            bases.add(base);
            platform.add(base.down());
            OffsetCurve.Point a = curve.at(start + i), b = curve.at(start + i + 1);
            Panel panel = new Panel(base, type, facing, (right ? a : b).relativeTo(base),
                    (right ? b : a).relativeTo(base));
            if (panel.width() < 0.05) throw new IllegalArgumentException("Bend too tight for MTR screen doors");
            // Test the actual rendered back edge, not sub-block rail samples:
            // short MTR transitions can contain abrupt tangent changes.
            double rearX = panel.x(1, -0.875) - panel.x(0, -0.875);
            double rearZ = panel.z(1, -0.875) - panel.z(0, -0.875);
            double advance = rearZ * (panel.left().nx() + panel.right().nx())
                    - rearX * (panel.left().nz() + panel.right().nz());
            if (advance <= 0) throw new FoldedPlatformException();
            panels.add(panel);
        }
        return new SectionPlacement(type, List.copyOf(bases), facing, anchor.travel);
    }

    // Both halves of an MTR door must be adjacent on one axis, even on a 45-degree bend.
    private static Anchor anchor(OffsetCurve curve, int start, int width, Set<Long> used) {
        OffsetCurve.Point a = curve.at(start + 0.5);
        OffsetCurve.Point b = curve.at(start + width - 0.5);
        OffsetCurve.Point mid = curve.at(start + width * 0.5);
        OffsetCurve.Point first = curve.at(start), last = curve.at(start + width);
        double dx = last.x() - first.x(), dz = last.z() - first.z();
        BlockPos centre = BlockPos.ofFloored(a.x(), mid.y() + 1, a.z());
        double best = Double.POSITIVE_INFINITY;
        Anchor result = null;
        for (Direction travel : Direction.Type.HORIZONTAL) {
            double alignment = (dx * travel.getOffsetX() + dz * travel.getOffsetZ()) / width;
            if (alignment < -0.00001) continue;
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    BlockPos pos = centre.add(x, 0, z);
                    BlockPos other = pos.offset(travel, width - 1);
                    if (used.contains(key(pos)) || used.contains(key(other))) continue;
                    // On an exact cell boundary, prefer the cell toward the starting node.
                    double bias = (pos.getX() + 0.5 - a.x()) * dx + (pos.getZ() + 0.5 - a.z()) * dz;
                    double cost = error(pos, a) + error(other, b) + 0.25 * (1 - alignment) + 1e-7 * bias;
                    if (cost < best) {
                        best = cost;
                        result = new Anchor(pos, travel);
                    }
                }
            }
        }
        if (result == null) throw new IllegalArgumentException("Offset curve crosses itself at " + centre.toShortString());
        return result;
    }

    private static double error(BlockPos pos, OffsetCurve.Point p) {
        double x = pos.getX() + 0.5 - p.x(), z = pos.getZ() + 0.5 - p.z();
        return x * x + z * z;
    }

    private static long key(BlockPos pos) {
        return ((long) pos.getX() << 32) ^ (pos.getZ() & 0xffffffffL);
    }

    static boolean rightSideOfTraversal(boolean leftSide, boolean reverseTraversal) {
        return !leftSide ^ reverseTraversal;
    }

    private record Anchor(BlockPos first, Direction travel) {}

    public record Plan(List<SectionPlacement> sections, Set<BlockPos> platformPositions,
                       PatternMath.Coverage coverage, List<Panel> panels) {
        public Set<BlockPos> allPositions() {
            Set<BlockPos> positions = new LinkedHashSet<>(platformPositions);
            for (Panel panel : panels) {
                if (panel.type() == null) continue;
                for (int layer = 0; layer < 3; layer++) positions.add(panel.base().up(layer));
            }
            return positions;
        }
    }

    public record SectionPlacement(PsdType type, List<BlockPos> bases, Direction facing, Direction travelDirection) {
        public String sideValue(int column) {
            if (type.width() == 1) return "single";
            return (facing.rotateYClockwise() == travelDirection) == (column == 0) ? "left" : "right";
        }
    }
}
