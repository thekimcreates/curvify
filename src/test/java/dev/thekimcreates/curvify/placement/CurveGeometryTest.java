package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.state.PanelCodec;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.Identifier;
import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class CurveGeometryTest {
    private static Rail rail(int x, int z, Angle end) {
        return Rail.newPlatformRail(new Position(0, 64, 0), Angle.E, new Position(x, 64, z), end,
                Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
    }

    @Test
    void bothSidesAndDirectionsFollowTheOffsetArc() {
        Rail rail = rail(16, 16, Angle.N);
        for (boolean far : List.of(false, true)) {
            for (boolean left : List.of(false, true)) {
                var config = new PlacementConfig(PlacementConfig.DEFAULT.pattern(),
                        PlacementConfig.DEFAULT.platformBlockItemId(), far, left);
                var plan = RailPlacementPlanner.create(rail, config);
                double radius = left ? 18 : 14;
                assertEquals(radius * Math.PI / 2, plan.coverage().placedColumns() - plan.coverage().overflow(), 0.001);
                assertSeams(plan, config);
                int diagonal = 0;
                for (int i = 0; i < Math.floor(radius * Math.PI / 2); i++) {
                    Panel p = plan.panels().get(i);
                    for (double u : List.of(0.0, 1.0)) {
                        double x = p.base().getX() + p.x(u, 0) - 0.5;
                        double z = p.base().getZ() + p.z(u, 0) - 16.5;
                        assertEquals(radius, Math.hypot(x, z), 0.001);
                    }
                    if (Math.min(Math.abs(p.dx()), Math.abs(p.dz())) > 0.1) diagonal++;
                    assertEquals(65, p.base().getY());
                }
                assertTrue(diagonal > 15);
            }
        }
    }

    @Test
    void railLocalOffsetsMoveTheWholeRun() {
        var d = PlacementConfig.DEFAULT;
        for (boolean far : List.of(false, true)) {
            for (boolean left : List.of(false, true)) {
                for (double x : List.of(-2.25, 3.5)) {
                    var cfg = new PlacementConfig(d.pattern(), d.platformBlockItemId(), far, left,
                            List.of(PsdType.GLASS_END_1), List.of(PsdType.GLASS_END_2), new PlatformOffset(x, -3, -0.625));
                    var plan = RailPlacementPlanner.create(rail(100, 0, Angle.W), cfg);
                    assertEquals(102, plan.panels().size());
                    for (int i = 0; i < plan.panels().size(); i++) {
                        Panel p = plan.panels().get(i);
                        double along = x + i - 0.5;
                        assertEquals(far ? 100.5 - along : 0.5 + along, p.base().getX() + p.x(0.5, 0), 1e-6);
                        assertEquals(0.5 + (left ? -1 : 1) * 1.375, p.base().getZ() + p.z(0.5, 0), 1e-6);
                        assertEquals(62, p.base().getY());
                        assertTrue(plan.platformPositions().contains(p.base().down()));
                    }
                    assertSeams(plan, cfg);
                }
            }
        }
    }

    @Test
    void constantOffsetAndOneBlockWidthOnBothSidesOfBend() {
        var d = PlacementConfig.DEFAULT;
        for (boolean far : List.of(false, true)) {
            for (boolean left : List.of(false, true)) {
                var cfg = new PlacementConfig(d.pattern(), d.platformBlockItemId(), far, left,
                        List.of(), List.of(), new PlatformOffset(0.75, 2, 1.5));
                var plan = RailPlacementPlanner.create(rail(16, 16, Angle.N), cfg);
                double radius = 16 + (left ? 3.5 : -3.5);
                double length = radius * Math.PI / 2;
                assertEquals(length, plan.coverage().placedColumns() - plan.coverage().overflow(), 0.001);
                for (int i = 0; i < plan.panels().size(); i++) {
                    Panel p = plan.panels().get(i);
                    assertEquals(67, p.base().getY());
                    for (int j = 0; j <= 16; j++) {
                        double u = j / 16.0;
                        double distance = 0.75 + i + (RailPlacementPlanner.rightSideOfTraversal(left, far) ? u : 1 - u);
                        double dx = p.x(u, 0.125) - p.x(u, -0.875);
                        double dz = p.z(u, 0.125) - p.z(u, -0.875);
                        assertEquals(1, Math.hypot(dx, dz), 1e-9);
                        if (distance <= length) {
                            double angle = far ? Math.PI / 2 - distance / radius : distance / radius;
                            assertEquals(radius * Math.sin(angle), p.base().getX() + p.x(u, 0) - 0.5, 0.011);
                            assertEquals(-radius * Math.cos(angle), p.base().getZ() + p.z(u, 0) - 16.5, 0.011);
                        }
                    }
                }
                assertSeams(plan, cfg);
            }
        }
    }

    @Test
    void invalidOffsetsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PlatformOffset(Double.NaN, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new PlatformOffset(0, 0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new PlatformOffset(0, Integer.MIN_VALUE, 0));
        assertThrows(IllegalArgumentException.class, () -> new PlatformOffset(0, 0, -2));
        var d = PlacementConfig.DEFAULT;
        var fold = new PlacementConfig(d.pattern(), d.platformBlockItemId(), false, false, List.of(), List.of(),
                new PlatformOffset(0, 0, 13.5));
        assertThrows(RailPlacementPlanner.FoldedPlatformException.class, () -> RailPlacementPlanner.create(rail(16, 16, Angle.N), fold));
    }

    @Test
    void straightTrackAndSinglePane() {
        var plan = RailPlacementPlanner.create(rail(100, 0, Angle.W), PlacementConfig.DEFAULT);
        assertEquals("mtr:platform_na_1_indented", PlacementConfig.DEFAULT.platformBlockItemId().toString());
        assertEquals(20, plan.coverage().repeats());
        assertEquals(100, plan.panels().size());
        assertEquals(100, plan.platformPositions().size());
        for (int i = 0; i < 100; i++) {
            assertEquals(i % 5 < 2 ? PsdType.DOOR_1 : PsdType.GLASS_1, plan.panels().get(i).type());
        }
        var flipped = new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, false);
        var back = RailPlacementPlanner.create(rail(100, 0, Angle.W), flipped);
        assertEquals(100, back.platformPositions().size());
        assertEquals(100, back.panels().get(0).base().getX());
        assertEquals(0, plan.panels().get(0).base().getX());
        assertSeams(plan, PlacementConfig.DEFAULT);
        var glass = new PlacementConfig(List.of(PsdType.GLASS_1), PlacementConfig.DEFAULT.platformBlockItemId(), false, false);
        assertEquals(1, RailPlacementPlanner.create(rail(1, 0, Angle.W), glass).panels().size());
    }

    @Test
    void capsDoNotShiftOrRepeatWithDoors() {
        for (Rail rail : List.of(rail(100, 0, Angle.W), rail(16, 16, Angle.N), rail(1, 0, Angle.W))) {
            for (boolean far : List.of(false, true)) {
                for (boolean left : List.of(false, true)) {
                    var d = PlacementConfig.DEFAULT;
                    var plain = RailPlacementPlanner.create(rail, new PlacementConfig(d.pattern(), d.platformBlockItemId(), far, left));
                    List<List<PsdType>> options = List.of(List.of(), List.of(PsdType.GLASS_END_1),
                            List.of(PsdType.DOOR_2, PsdType.GLASS_1),
                            List.of(PsdType.GLASS_END_2, PsdType.GLASS_2, PsdType.DOOR_1));
                    for (var start : options) {
                        for (var end : options) {
                            var config = new PlacementConfig(d.pattern(), d.platformBlockItemId(), far, left, start, end);
                            var capped = RailPlacementPlanner.create(rail, config);
                            assertEquals(plain.coverage(), capped.coverage());
                            int offset = start.stream().mapToInt(PsdType::width).sum();
                            assertEquals(plain.panels(), capped.panels().subList(offset, offset + plain.panels().size()));
                            var sections = capped.sections().stream().map(RailPlacementPlanner.SectionPlacement::type).toList();
                            assertEquals(plain.sections().size() + start.size() + end.size(), sections.size());
                            assertEquals(start, sections.subList(0, start.size()));
                            assertEquals(end, sections.subList(sections.size() - end.size(), sections.size()));
                            assertSeams(capped, config);
                        }
                    }
                }
            }
        }
    }

    @Test
    void capsCountTowardWorldEditLimit() {
        var d = PlacementConfig.DEFAULT;
        var capped = new PlacementConfig(d.pattern(), d.platformBlockItemId(), false, false, List.of(), List.of(PsdType.GLASS_END_1));
        assertThrows(IllegalArgumentException.class, () -> RailPlacementPlanner.create(rail(5000, 0, Angle.W), capped));
    }

    @Test
    void barePlatformAndManualSeamsSurviveSync() {
        var material = PlacementConfig.DEFAULT.platformBlockItemId();
        for (boolean far : List.of(true, false)) {
            for (boolean left : List.of(true, false)) {
                var config = new PlacementConfig(List.of(), material, far, left);
                var plan = RailPlacementPlanner.create(rail(16, 16, Angle.N), config);
                assertEquals(plan.platformPositions(), plan.allPositions());
                assertTrue(plan.sections().isEmpty());
                var list = new java.util.ArrayList<>(plan.panels());
                assertTrue(list.stream().allMatch(p -> p.type() == null));
                list.set(4, list.get(4).withType(PsdType.GLASS_1));
                list.set(5, list.get(5).withType(PsdType.DOOR_2));
                list.set(6, list.get(6).withType(PsdType.DOOR_2));
                var synced = PanelCodec.decode(PanelCodec.encode(list));
                for (int i = 0; i < list.size(); i++) {
                    assertEquals(list.get(i).type(), synced.get(i).type());
                    assertEquals(list.get(i).yaw(), synced.get(i).yaw(), 1e-5);
                    if (i > 0) {
                        assertEquals(!left ^ far, synced.get(i - 1).rightOf(synced.get(i)));
                        assertEquals(left ^ far, synced.get(i).rightOf(synced.get(i - 1)));
                    }
                }
            }
        }
        assertThrows(IllegalArgumentException.class, () -> new PlacementConfig(List.of(), material, false, false,
                List.of(PsdType.GLASS_END_1), List.of()));
    }

    @Test
    void configRoundTripAndSlotLimits() {
        var d = PlacementConfig.DEFAULT;
        var start = List.of(PsdType.GLASS_END_1, PsdType.GLASS_2, PsdType.DOOR_1);
        var end = List.of(PsdType.DOOR_2, PsdType.GLASS_1, PsdType.GLASS_END_2);
        var config = new PlacementConfig(d.pattern(), d.platformBlockItemId(), true, false, start, end,
                new PlatformOffset(-1.625, 3, 0.125));
        var buffer = new PacketByteBuf(Unpooled.buffer());
        try {
            config.write(buffer);
            assertEquals(config, PlacementConfig.read(buffer));
            assertEquals(0, buffer.readableBytes());
            for (int group = 0; group < 3; group++) {
                for (boolean oversized : List.of(true, false)) {
                    buffer.clear();
                    if (group > 0) {
                        buffer.writeVarInt(1);
                        buffer.writeIdentifier(PsdType.DOOR_1.itemId());
                        buffer.writeIdentifier(d.platformBlockItemId());
                        buffer.writeBoolean(false);
                        buffer.writeBoolean(false);
                        if (group == 2) buffer.writeVarInt(0);
                    }
                    buffer.writeVarInt(oversized ? (group == 0 ? 10 : 4) : 1);
                    buffer.writeIdentifier(new Identifier("minecraft:stone"));
                    assertThrows(IllegalArgumentException.class, () -> PlacementConfig.read(buffer));
                }
            }
        } finally {
            buffer.release();
        }
        var tooMany = java.util.Collections.nCopies(4, PsdType.GLASS_2);
        assertThrows(IllegalArgumentException.class, () -> new PlacementConfig(d.pattern(), d.platformBlockItemId(), false, false, tooMany, end));
        assertThrows(IllegalArgumentException.class, () -> new PlacementConfig(d.pattern(), d.platformBlockItemId(), false, false, start, tooMany));
    }

    static void assertSeams(RailPlacementPlanner.Plan plan, PlacementConfig config) {
        var panels = PanelCodec.decode(PanelCodec.encode(plan.panels()));
        assertEquals(plan.coverage().placedColumns() + config.capWidth(), panels.size());
        assertEquals(plan.platformPositions().size() + 3 * panels.size(), plan.allPositions().size());
        boolean right = RailPlacementPlanner.rightSideOfTraversal(config.leftSide(), config.startFar());
        for (var section : plan.sections()) {
            if (section.type().width() == 2) {
                assertEquals(section.bases().get(1), section.bases().get(0).offset(section.travelDirection()));
                assertNotEquals(section.sideValue(0), section.sideValue(1));
            }
        }
        for (int i = 1; i < panels.size(); i++) {
            Panel a = panels.get(i - 1), b = panels.get(i);
            for (double depth : new double[]{-0.875, -0.25, 0, 0.125}) {
                assertEquals(a.base().getX() + a.x(right ? 1 : 0, depth),
                        b.base().getX() + b.x(right ? 0 : 1, depth), 1e-6);
                assertEquals(a.base().getZ() + a.z(right ? 1 : 0, depth),
                        b.base().getZ() + b.z(right ? 0 : 1, depth), 1e-6);
            }
        }
    }
}
