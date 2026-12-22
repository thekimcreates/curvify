package dev.thekimcreates.curvify.placement;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Rail;
import org.mtr.core.serializer.MessagePackReader;
import org.mtr.libraries.org.msgpack.core.MessagePack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class RailPlannerDiagnosticsTest {
    @Test
    void scansExistingRailsWhenRequested() throws Exception {
        final String railDirectory = System.getenv("CURVIFY_RAIL_DIRECTORY");
        assumeTrue(railDirectory != null);
        final List<String> failures = new ArrayList<>();
        final List<PlacementConfig> configurations = List.of(
                PlacementConfig.DEFAULT,
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), false, true,
                        List.of(), List.of(), new PlatformOffset(-1.5, 1, 0.5)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, false,
                        List.of(PsdType.GLASS_END_1), List.of(PsdType.GLASS_END_2), new PlatformOffset(0.25, -2, -0.125)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), false, false,
                        List.of(PsdType.GLASS_END_1), List.of(PsdType.GLASS_END_2)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, true,
                        List.of(PsdType.GLASS_END_2), List.of(PsdType.GLASS_END_1)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), false, false,
                        List.of(PsdType.GLASS_END_1, PsdType.GLASS_1, PsdType.GLASS_2),
                        List.of(PsdType.GLASS_2, PsdType.GLASS_1, PsdType.GLASS_END_2)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, true,
                        List.of(PsdType.GLASS_END_2, PsdType.DOOR_2, PsdType.GLASS_2),
                        List.of(PsdType.GLASS_1, PsdType.DOOR_1, PsdType.GLASS_END_1)),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), false, true),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, false),
                new PlacementConfig(PlacementConfig.DEFAULT.pattern(), PlacementConfig.DEFAULT.platformBlockItemId(), true, true),
                new PlacementConfig(List.of(PsdType.values()), PlacementConfig.DEFAULT.platformBlockItemId(), false, false)
        );
        int total = 0, tightBends = 0;
        try (var paths = Files.walk(Path.of(railDirectory))) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                total++;
                try (var inputStream = Files.newInputStream(path);
                     var unpacker = MessagePack.newDefaultUnpacker(inputStream)) {
                    final Rail rail = new Rail(new MessagePackReader(unpacker));
                    for (int configIndex = 0; configIndex < configurations.size(); configIndex++) {
                        var config = configurations.get(configIndex);
                        try {
                            CurveGeometryTest.assertSeams(RailPlacementPlanner.create(rail, config), config);
                        } catch (RailPlacementPlanner.FoldedPlatformException fold) {
                            // Tight non-platform corners can have a smaller radius than the
                            // full strip. Never accept this on a platform rail. Verify the
                            // alternative through the same seam, door and codec checks.
                            assertTrue(!rail.isPlatform(), "Platform rail unexpectedly rejected: " + path.getFileName());
                            var opposite = new PlacementConfig(config.pattern(), config.platformBlockItemId(), config.startFar(),
                                    !config.leftSide(), config.startCaps(), config.endCaps(), config.offset());
                            CurveGeometryTest.assertSeams(RailPlacementPlanner.create(rail, opposite), opposite);
                            tightBends++;
                        } catch (RuntimeException exception) {
                            failures.add(path.getFileName() + " config " + configIndex + ": " + exception.getMessage());
                        }
                    }
                } catch (RuntimeException exception) {
                    failures.add(path.getFileName() + " read: " + exception.getMessage());
                }
            }
        }
        assertTrue(total > 0, "Empty rail directory");
        System.out.printf("Scanned %d rails, %d plans, %d tight non-platform bends checked on opposite side, %d failures%n",
                total, total * configurations.size(), tightBends, failures.size());
        failures.stream().limit(40).forEach(System.out::println);
        assertTrue(failures.isEmpty(), "Planner failed for " + failures.size() + " rails");
    }
}
