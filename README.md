# Curvify v2.0.0 — Final Release

Curvify adds an inventory-style **PSD Properties** panel to Minecraft Transit Railway's existing brushed-rail configuration screen. It places only MTR's built-in platform screen door blocks and ordinary platform blocks; Curvify registers no blocks, items, tools, or creative inventory tab.

## Target

- Minecraft 1.20.4
- Fabric Loader 0.17.2+
- Fabric API 0.97.2+1.20.4
- Minecraft Transit Railway 4.0.5+ (compiled against 4.0.5)
- Java 17

## Install or upgrade

Close Minecraft and back up your world. Replace the old Curvify JAR in the profile's `mods` folder. Keep only one version. For multiplayer, update both the server and all clients. For Sodium 0.5.8, use Indium 1.0.31 for Fabric's model rendering API. The standard Fabric renderer also works.

Existing placements keep their saved pattern and platform material. Reopen **PSD Properties** and press **Save** to rebuild an older placement or after editing the rail. To adopt the new defaults, change the slots first or use **Delete** to restore the original blocks and then open the menu again. Hand-placed PSDs are not converted.

## Build

```bash
./gradlew clean test build
```

The distributable JAR is written to `build/libs/Curvify-v2.0.0-Final+1.20.4-Offsets.jar`.
Use this Offsets JAR on both the client and the server. Older releases may show the same version number but use a different configuration protocol.
The official MTR 4.0.5 dependency is resolved from Modrinth; the dependency is not bundled into Curvify.

## Use

1. Right-click an MTR rail node with the MTR brush.
2. Click **PSD Properties** in the bottom-right corner.
3. The main search shows only MTR's six built-in PSD items. Filter by localized item name, section (e.g. **Glass End**) or style number. Clear the search to see all six. Drag at least one into the nine central **Repeating PSD Pattern** slots.
4. Optionally fill up to three **Start** slots and three **End** slots. All 15 slots accept only MTR PSDs. Each group reads left to right, skipping empty slots. Drag to swap or right-click to clear. Saved end pieces from the earlier single-slot build carry over.
5. Click **Platform Block** or its preview to open a separate picker for non-PSD materials. Search by name and click a block to select it, or cancel to keep the current one.
6. Adjust the flip controls and offsets. **Save** applies the layout. **Cancel** discards edits.

### Platform offsets

The edge, its screen doors and both sets of end sections move together. Existing saves default to **0, 0, 0**. **Reset** clears only the three offsets; it does not change the world until you save.

- **X** moves the run along the curved path from the selected start. Positive moves forward and negative moves backward. The repeat count is unchanged; extensions past either end follow that end's tangent. Range: −512 to 512.
- **Y** raises or lowers the whole assembly in whole blocks, relative to rail height. Range: −384 to 384, within world build limits.
- **Z** adds to the normal two-block rail-center-to-PSD spacing. For example, 0.5 gives 2.5 blocks and −0.25 gives 1.75. Positive always means farther from the rail, even on the other side. Range: −1.875 to 64. If a narrow inner bend would fold the platform over itself, reduce Z or flip sides.

X and Z accept up to four decimal places. A large offset can put doors beyond the train's detection range.

New rails default to one double door and three individual glass panes on `mtr:platform_na_1_indented`. The five-block pattern repeats exactly 20 times on a straight 100-block rail. Curvify measures the path two blocks from the rail centreline and finishes a partial repeat along the end tangent. The outside of a bend is longer than the inside, so flipping sides can change the repeat count.

**Start** is placed once before the first repeat. **End** is placed once after the last complete repeat. A door uses one slot but spans two blocks. For angled returns, put **Glass End** first in Start and last in End. Leave space past the rail: three single-block sections at each end of a 100-block straight default layout make 106 columns. The repeating doors stay in place. **Front/Back Flip** swaps which physical end is the start. **Left/Right Flip** moves the layout to the opposite side.

Only the edge row bends with the PSDs. Its top stays one block wide without stretching into the rear corners of grid cells. Adjacent ordinary floor blocks stay square, so small triangular gaps can remain at their junction with a curve. For a walkable surface use a full block or MTR platform. The indented MTR edge has a recessed base and solid lip. Minecraft stores the blocks on its grid, with narrow collision boxes approximating the curve and the angled glass returns. Slopes step at block heights. Each door pair stays level.

MTR detects nearby car doors and opens the corresponding unlocked PSDs. Collision retracts with the sliding leaves, while the glass and header stay solid. The server checks the simulated stop on the rail and uses nearby clients' MTR door animation reports for the individual openings. Not every train has five-block door spacing. Check alignment with your rolling stock, especially on tight curves where long cars can cut across the platform.

The platform sits at track height plus the Y offset and the PSD starts one block above it. Leave room for three blocks above the platform. Existing matching default platform blocks are reused and restored on Delete. Conflicting solid blocks or protected positions stop the operation. Use Creative mode or permission level 2.

## Verification

Run `./gradlew test` for geometry, seam, and pattern tests. Set `CURVIFY_RAIL_DIRECTORY` to an MTR dimension's rails directory to include a read-only scan of stored rails.

`./gradlew -PcurveTest runClient` creates a fresh flat world under `build/curveTest`. An MTR SP1900 brakes, dwells and departs using the MTR simulator. The test supplies vehicle updates to MTR's client directly without a depot or timetable. It checks client and integrated-server collision with a player-sized box, tests partial opening, switches sides and styles, reloads, and deletes the placement. Add `-PmTrain` for the M-Train or `-PstraightTest` for a straight platform. Screenshots are saved in the test directory. The test code is excluded from normal builds.
