# Curvify v2.0.0 — Platform offsets update

This changed-files ZIP overlays the previous **v2.0.0 Final** source with
three slots at each end. Do not delete the existing source tree. Back up any
local edits before extracting the ZIP.

From a clean checkout of the previous Final source:

```bash
git status --short
git switch -c release/curvify-v2.0.0-offsets
unzip -o /path/to/Curvify-v2.0.0-Final-Offsets-changes.zip
git diff --check
./gradlew test build
git diff --stat
```

After reviewing the changes, include the new PlatformOffset file when staging:

```bash
git add -u
git add src/main/java/dev/thekimcreates/curvify/placement/PlatformOffset.java
git diff --cached --stat
git commit -m "Add rail-relative offsets and constant-width platform edges to Curvify v2.0.0"
git push -u origin release/curvify-v2.0.0-offsets
```

Open a pull request into `main`. For the release, attach
`build/libs/Curvify-v2.0.0-Final+1.20.4-Offsets.jar`. The Fabric version
remains 2.0.0. Update all clients and the server together.
