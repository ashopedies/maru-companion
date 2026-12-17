# Maru Companion

Offline-first Android companion for **World of Warcraft: Forever**, built with Kotlin and Jetpack Compose.

**[Browse Releases & APK Downloads](https://github.com/ashopedies/maru-companion/releases)**

## Builds & CI

### Installing or Updating on Your Phone (Debug APK)

1. On GitHub, open **Actions → Android CI & Release APK → Run workflow**, choose your branch, keep **`debug`** selected (the default), and click **Run workflow**.
2. Wait for **Build APK** to finish (if **Unit Tests** from a push to `main` already passed for that commit SHA, it proceeds straight to **Build APK**; if still running, it waits for the result), then open the completed run's **Summary** tab or **[Releases](https://github.com/ashopedies/maru-companion/releases)**.
3. Tap the **Direct APK** link:
   - `maru-debug-b<build>.apk` on the rolling **`latest-debug`** pre-release (updated in place with the latest version/build number and commit SHA so versioned `v*` releases stay uncluttered).
4. Open the downloaded `.apk` on Android and choose **Update** (do not uninstall first). Before uploading any downloadable debug APK, CI signs it directly with `MARU_DEBUG_KEYSTORE_BASE64` and verifies its signer with `apksigner` (comparing against `MARU_EXPECTED_SIGNING_CERT_SHA256` if configured), listing both **APK File SHA-256** and **Signing Certificate SHA-256** in the run summary and release notes.

### CI Triggers

- **Pull requests to `main`**: Runs **Unit Tests** (`:app:testDebugUnitTest`) and **Debug APK Check** (`:app:assembleDebug` using a disposable CI-only test key; never publishes an APK and never uses `MARU_DEBUG_KEYSTORE_BASE64`).
- **Pushes to `main`**: Runs **Unit Tests** only.
- **Manual `Run workflow` (default: `debug`)**: Checks the `push`-to-`main` **Unit Tests** result for the exact commit SHA first (reusing a passing result, waiting if still running, stopping on failure, or running **Unit Tests** first if no matching result exists), then signs directly with persistent key `MARU_DEBUG_KEYSTORE_BASE64`, verifies the built `app-debug.apk` with `apksigner`, and updates the rolling **`latest-debug`** pre-release on **GitHub Releases**.
- **`v*` tags**: Builds and publishes the tagged release APK as the latest GitHub Release.

## Highlights

- **Local-First Workspace**: Opens directly offline with durable on-device storage for characters, professions, pinned plans, and appearance, plus optional Google Backup & Restore in Settings.
- **Armory & Sim**: Official WoW: Forever Armory link preview, offline snapshot caching, and 1-tap refresh as the primary character source, with `/simc` and WoWSims JSON as optional alternatives.
- **Make Gold**: Sourced Farm cards (item, creature/gathering source, zone, drop-rate basis, and exact drop-table link kept separate from auction price and demand), Craft margins with owned materials, and offline pinned plans.
- **Auctions & Price History**: Observed quote tracking with explicit EU Normal status diagnostics, staleness preservation, and quick price checks. Observed auction prices are recorded automatically on each sync on a rolling 35-day window (1W default, plus 1D and 1M views). **Save snapshot** on a craft or farm plan pins that calculation with its date and prices separately so it persists after live history rolls off.
- **Appearance**: Independent class-colored UI accents, class-specific Maru artwork, and dark/light mode.

## AH Gear Scoring

In **Sim → AH upgrades**, scan the selected character's market and compare the top five positive swaps with the highest Maru score gain per gold. Tap **Why this upgrade?** for stat contributions, or check **Sim → Sim & Weights** for the active scale.

Maru uses local class and role preferences, character level, and supported talent ranks from a matching Armory snapshot—producing relative points independent of estimated DPS without requiring a native runtime.

- Compares fixed, unenchanted item stats from the Forever KB on both sides of a swap.
- Scales percentage-stat weights with character level and uses Maru's selected encounter cap and reported current hit.
- Counts unsupported effects, unidentified bonuses, and uncertain comparisons in scan details.
- Linked `SavedVariables` `.lua` sync (`Syndicator.lua`, `TrainerSpells.lua`, `Poise.lua`) and the lightweight scenario guide remain available offline.
