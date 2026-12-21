package dev.thekimcreates.curvify.placement;

import dev.thekimcreates.curvify.state.PanelCodec;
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
    void straightTrackAndSinglePane() {
        var plan = RailPlacementPlanner.create(rail(100, 0, Angle.W), PlacementConfig.DEFAULT);
        assertEquals(102, plan.panels().size());
        assertEquals(102, plan.platformPositions().size());
        var flipped = new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, false);
        var back = RailPlacementPlanner.create(rail(100, 0, Angle.W), flipped);
        assertEquals(102, back.platformPositions().size());
        assertEquals(100, back.panels().get(0).base().getX());
        assertEquals(0, plan.panels().get(0).base().getX());
        assertSeams(plan, PlacementConfig.DEFAULT);
        var glass = new PlacementConfig(List.of(PsdType.GLASS_1), PlacementConfig.DEFAULT.platformBlockItemId(), false, false);
        assertEquals(1, RailPlacementPlanner.create(rail(1, 0, Angle.W), glass).panels().size());
    }

    static void assertSeams(RailPlacementPlanner.Plan plan, PlacementConfig config) {
        var panels = PanelCodec.decode(PanelCodec.encode(plan.panels()));
        assertEquals(plan.coverage().placedColumns(), panels.size());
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
            for (double depth : new double[]{-0.25, 0, 0.125}) {
                assertEquals(a.base().getX() + a.x(right ? 1 : 0, depth),
                        b.base().getX() + b.x(right ? 0 : 1, depth), 1e-6);
                assertEquals(a.base().getZ() + a.z(right ? 1 : 0, depth),
                        b.base().getZ() + b.z(right ? 0 : 1, depth), 1e-6);
            }
        }
    }
}
