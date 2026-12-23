# Curvify v2.0.1 — GitHub update

The ZIP contains only files changed since **v2.0.0 Final + Offsets**. It needs
the existing project, including Gradle, the logo, and the unchanged Java files.
Do not clear the repository. Start with a clean checkout of the Offsets build.
Back up any local edits first.

```bash
git status --short
git switch -c release/curvify-v2.0.1-interactions
unzip -o /path/to/Curvify-v2.0.0-Offsets-to-v2.0.1-Interaction-changes.zip
./gradlew test build
git status --short
```

Review the changed paths (including new files). If only the patch is present:

```bash
git add -- src build.gradle gradle.properties README.md GITHUB_REPLACEMENT.md
git diff --cached --check
git diff --cached --stat
git commit -m "Curvify v2.0.1: smoother collision, placement confirmation and manual PSD editing"
git push -u origin release/curvify-v2.0.1-interactions
```

Open a pull request into main. Use `build/libs/Curvify-v2.0.1+1.20.4-Interaction.jar`
as the release download, not a development or sources JAR.
