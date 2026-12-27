# Workspace Rules — Maru Forever

`CLAUDE.md` holds the main development rules and takes precedence over this file. This file adds the commands and a few extra rules.

## Verification Commands

Run Gradle with `sh gradlew` from Git Bash.

1. **Run targeted unit tests only:**
   Use `--tests` for the specific test class(es) matching your modified files. The test task compiles first, so don't run a separate compile before it:
   ```bash
   sh gradlew :app:testCompanionDebugUnitTest --tests "com.example.YourTestClass"
   ```
   When no tests are relevant to a code change, compile instead:
   ```bash
   sh gradlew :app:compileCompanionDebugKotlin
   ```
   For broad changes, run the few most relevant test classes and report what is left to GitHub Actions. Run the full suite or `:app:assembleCompanionDebug` only when explicitly requested.

2. **Leave Journey to the pull request check:**
   Maru has two editions (product flavors): `companion`, the installed personal app and the default for everyday work, and `journey`. GitHub Actions compiles Journey on pull requests, but not on direct pushes to `main`. Run `:app:compileJourneyDebugKotlin` locally, on its own, only when a change touches Journey-specific code, flavor setup or behavior that differs between the editions, or when shared changes will be pushed straight to `main`. Never change the Companion application ID or signing configuration.

3. **Keep `.aistudio/` PNG renders gated:**
   Robolectric UI tests run all Compose assertions on every run, but only write `.png` render artifacts to disk when `-PcaptureRenders=true` is passed:
   ```bash
   sh gradlew :app:testCompanionDebugUnitTest -PcaptureRenders=true --tests "com.example.YourRenderTest"
   ```
   Never commit untracked or modified `.aistudio/` render PNGs unless `-PcaptureRenders=true` was explicitly requested.

## Standing Android Workflow

1. **Existing Android codebase:**
   Maru is an existing native Kotlin and Jetpack Compose Android app imported from GitHub. Treat requests as edits to the existing Android codebase; changes are verified in Android Studio or GitHub Actions.

2. **Leave the preview alone:**
   Do not modify Gradle, `AndroidManifest.xml`, or repository structure solely to satisfy the web preview. If the preview launches automatically or reports an error, ignore it and continue the requested Android code work without investigating or fixing the preview.

