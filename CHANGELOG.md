# Curvify v2.1 — Fabric compatibility update

## Added
- Separate Fabric builds for Minecraft 1.20.1 and 1.20.4. Install only the matching JAR with that Minecraft version's Fabric API and MTR 4.0.5.
- Native Sodium 0.5 block geometry support for managed glass, headers and platform edges.

## Changed
- Sodium bends copies of baked quads using the Fabric renderer's curve coordinates and preserves faces along rotated seams.
- Minecraft compatibility is pinned per JAR. Build with ./gradlew build for 1.20.4 or ./gradlew -Pmc1201 build for 1.20.1.

## Removed
- The need for Indium solely to render Curvify's curves on supported Sodium builds. Other mods may still need it.
- No items, saved layouts or editing features were removed.
