# Workspace Rules — Maru Forever

## Fast Fail-Fast Verification Workflow

1. **Compile Kotlin first:**
   Always run `./gradlew :app:compileDebugKotlin` before running unit tests or assembling an APK so syntax, type, and Compose compiler errors fail fast.

2. **Run targeted unit tests by default:**
   Run `--tests` for the specific test class(es) matching your modified files instead of the full suite or `:app:assembleDebug`:
   ```bash
   ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --tests "com.example.YourTestClass"
   ```
   Only run the full `:app:testDebugUnitTest` suite for broad/cross-cutting changes, and only run `:app:assembleDebug` when APK packaging is explicitly requested.

3. **Keep `.aistudio/` PNG renders gated:**
   Robolectric UI tests run all Compose assertions on every run, but only write `.png` render artifacts to disk when `-PcaptureRenders=true` is passed:
   ```bash
   ./gradlew :app:testDebugUnitTest -PcaptureRenders=true --tests "com.example.YourRenderTest"
   ```
   Never commit untracked or modified `.aistudio/` render PNGs unless `-PcaptureRenders=true` was explicitly requested.
