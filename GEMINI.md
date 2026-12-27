# Workspace Rules — Maru Forever

## Fast Fail-Fast Verification Workflow

1. **Compile Kotlin first:**
   Always run `.\gradlew.bat :app:compileCompanionDebugKotlin` before running unit tests or assembling an APK so syntax, type, and Compose compiler errors fail fast. (On Windows PowerShell, always use `.\gradlew.bat` instead of `./gradlew`.)

2. **Run targeted unit tests by default:**
   Run `--tests` for the specific test class(es) matching your modified files instead of the full suite or `:app:assembleCompanionDebug`:
   ```bash
   .\gradlew.bat :app:compileCompanionDebugKotlin :app:testCompanionDebugUnitTest --tests "com.example.YourTestClass"
   ```
   Only run the full `:app:testCompanionDebugUnitTest` suite for broad/cross-cutting changes, and only run `:app:assembleCompanionDebug` when APK packaging is explicitly requested.

   Maru has two editions (product flavors): `companion`, the installed personal app and the default for everyday work, and `journey`. When a change could affect both, also run `:app:compileJourneyDebugKotlin`. Never change the Companion application ID or signing configuration.

3. **Keep `.aistudio/` PNG renders gated:**
   Robolectric UI tests run all Compose assertions on every run, but only write `.png` render artifacts to disk when `-PcaptureRenders=true` is passed:
   ```bash
   .\gradlew.bat :app:testCompanionDebugUnitTest -PcaptureRenders=true --tests "com.example.YourRenderTest"
   ```
   Never commit untracked or modified `.aistudio/` render PNGs unless `-PcaptureRenders=true` was explicitly requested.

## Standing Android Workflow

1. **Existing Android codebase:**
   Maru is an existing native Kotlin and Jetpack Compose Android app imported from GitHub. Treat requests as edits to the existing Android codebase; changes are verified in Android Studio or GitHub Actions.

2. **Leave the preview alone:**
   Do not modify Gradle, `AndroidManifest.xml`, or repository structure solely to satisfy the web preview. If the preview launches automatically or reports an error, ignore it and continue the requested Android code work without investigating or fixing the preview.

