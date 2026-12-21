# Curvify 2.0.0-beta.3

Curvify adds an inventory-style **PSD Properties** panel to Minecraft Transit Railway's existing brushed-rail configuration screen. It places only MTR's built-in platform screen door blocks and ordinary platform blocks; Curvify registers no blocks, items, tools, or creative inventory tab.

## Target

- Minecraft 1.20.4
- Fabric Loader 0.17.2+
- Fabric API 0.97.2+1.20.4
- Minecraft Transit Railway 4.0.5+ (compiled against 4.0.5)
- Java 17

## Install or upgrade

Close Minecraft and back up your world. Replace the old Curvify JAR in the profile's `mods` folder. Keep only one version. For multiplayer, update both the server and all clients. For Sodium 0.5.8, use Indium 1.0.31 for Fabric's model rendering API. The standard Fabric renderer also works.

Existing beta.2 placements keep their previous layout until you reopen **PSD Properties** on the same rail and press **Save**. Do the same after editing a rail's path. Hand-placed PSDs are left alone. Use **Delete** in this menu to remove a layout and restore the original blocks.

## Build

```bash
./gradlew clean test build
```

The distributable JAR is written to `build/libs/curvify-<version>.jar`.
The official MTR 4.0.5 dependency is resolved from Modrinth; the dependency is not bundled into Curvify.

## Use

1. Right-click an MTR rail node with the MTR brush.
2. Click **PSD Properties** in the bottom-right corner.
3. Drag MTR PSD items into the nine-slot pattern bar.
4. Choose one non-PSD block for the platform.
5. Adjust the two flip controls and click **Save**.

Curvify measures the path two blocks from the rail centreline. It repeats the complete pattern, continuing along the end tangent when needed. The outside of a bend is longer than the inside, so switching sides can change the repeat count. On a straight 100-block rail, a two-wide door and one glass pane repeat 34 times for a total of 102 columns.

The glass and header vertices follow shared edges. MTR's sliding door parts turn with each panel. Minecraft still stores the MTR blocks and platform on its block grid. Hitboxes approximate the horizontal curve with narrow boxes, and vertical slopes step at block heights. Each door pair stays level. Very tight bends may show panel seams or be rejected if there is no space for the paired blocks.

The platform sits at track Y and the PSD starts at Y + 1. Leave room for three blocks above the platform. Existing matching default platform blocks are reused and restored on Delete. Conflicting solid blocks or protected positions stop the operation. Use Creative mode or permission level 2.

## Verification

Run `./gradlew test` for geometry, seam, and pattern tests. Set `CURVIFY_RAIL_DIRECTORY` to an MTR dimension's rails directory to include a read-only scan of stored rails.

`./gradlew -PcurveTest runClient` runs the optional Minecraft integration test. It creates a fresh flat world under `build/curveTest`, exercises the PSD menu and MTR door animation, switches sides and styles, reloads the world, verifies collision and deletes the test placement. It takes screenshots in the same folder. This test uses MTR's door controls directly and does not simulate an arriving train. The test entry point is excluded from normal builds.
