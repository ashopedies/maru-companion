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

- **Pull requests to `main`**: Runs **Unit Tests** (`:app:testCompanionDebugUnitTest`) and **Debug APK Check** (`:app:assembleCompanionDebug` using a disposable CI-only test key, plus a Maru Journey compile check; never publishes an APK and never uses `MARU_DEBUG_KEYSTORE_BASE64`).
- **Pushes to `main`**: Runs **Unit Tests** only.
- **Manual `Run workflow` (default: `debug`)**: Checks the `push`-to-`main` **Unit Tests** result for the exact commit SHA first (reusing a passing result, waiting if still running, stopping on failure, or running **Unit Tests** first if no matching result exists), then signs directly with persistent key `MARU_DEBUG_KEYSTORE_BASE64`, verifies the built `app-companion-debug.apk` (signer with `apksigner`, application ID with `aapt2`), and updates the rolling **`latest-debug`** pre-release on **GitHub Releases**.
- **`v*` tags**: Builds and publishes the tagged release APK as the latest GitHub Release.

### Editions

One codebase builds two apps, defined as product flavors in `app/build.gradle.kts`:

| | Maru Companion | Maru Journey |
| --- | --- | --- |
| Flavor | `companion` (default) | `journey` |
| App name | Maru | Maru Journey |
| Application ID | `com.aistudio.maruforever.kxrvqp` | `com.ashopedies.marujourney` |
| Compile | `:app:compileCompanionDebugKotlin` | `:app:compileJourneyDebugKotlin` |
| Unit tests | `:app:testCompanionDebugUnitTest` | `:app:testJourneyDebugUnitTest` |
| Debug APK | `:app:assembleCompanionDebug` | `:app:assembleJourneyDebug` |

- **Maru Journey is not for distribution yet.** For now it is a renamed copy of Companion. CI only compiles it and never packages or publishes it.
- **The Companion application ID is permanent.** `EditionIdentityTest` pins it, and CI refuses to publish an APK with any other ID.
- **Name the edition in Gradle commands, and build one edition per command.** `:app:testDebugUnitTest` no longer exists. `:app:assembleDebug` compiles both apps at once, which can exceed the 3 GB Gradle heap set in `gradle.properties`.
- **Google Services is optional and Companion-only.** Put the untracked file at `app/src/companion/google-services.json`. If it is left at `app/google-services.json`, Journey builds fail because the file has no entry for Journey's application ID.

## Highlights

- **Local-First Workspace**: Opens directly offline with durable on-device storage for characters, professions, pinned plans, and appearance, plus optional Google Backup & Restore in Settings. Four primary tabs — **Campfire**, **Gold**, **Gear**, and **Guild** — with **Armory** accessible from the top character switcher.
- **Armory & Character Roster**: Official WoW: Forever Armory link preview, offline snapshot caching, and 1-tap refresh as the primary character source, with `/simc` and WoWSims JSON as optional alternatives.
- **Gold (Craft & Farm)**: Sourced Farm cards (item, creature/gathering source, zone, drop-rate basis, and exact drop-table link kept separate from auction price and demand), Craft margins with owned materials, and offline pinned plans.
- **Auctions & Price History**: Observed quote tracking with explicit EU Normal status diagnostics, staleness preservation, and quick price checks. Observed auction prices are recorded automatically on each sync on a rolling 35-day window (1W default, plus 1D and 1M views). **Save snapshot** on a craft or farm plan pins that calculation with its date and prices separately so it persists after live history rolls off.
- **Appearance**: Independent class-colored UI accents, class-specific Maru artwork, and dark/light mode.

## Gear Upgrades & Scoring

In **Gear → Gear upgrades**, scan the selected character's Forever market to browse ranked upgrades across fixed Auction House listings, random-suffix AH rolls, and dungeon drops, with source (`AH`, `Suffix`, `Dungeons`, `All`), category (`All`, `Armor`, `Weapons`), slot, and sort filters. Tap any item to open the comparison sheet with stat-by-stat contributions against your equipped piece, or scroll to **Gear → How gear is scored**, **Stat caps**, and **Downrank helper** (for mana classes).

By default, Maru scores gear with its built-in **Maru Forever stat weight model** using local class and role preferences, character level, and supported talent ranks from a matching Armory snapshot—producing relative points without requiring a native sim runtime.

- Compares fixed, unenchanted item stats from the downloaded Forever KB database on both sides of a swap.
- Scales percentage-stat weights with character level and uses Maru's selected encounter hit cap and reported current hit.
- Counts unsupported effects, unidentified bonuses, and uncertain comparisons in the expandable **Details** scan breakdown.

### Poise ZIP Import

To use Poise's stat weights and pick up Forever balance updates, download an official Poise release `.zip` from CurseForge and tap **Import Poise ZIP** (or **Update Poise ZIP**) under **Settings → Gear scoring → Poise weights** or **Gear → How gear is scored**.

- Maru locates `Poise.toc`, `Defaults.lua`, and `Scales.lua` inside the archive and parses supported Lua tables as pure data (no Lua execution).
- Imported weights are stored locally on your phone, preview changed scales before replacing an existing package, and can be toggled on/off or assigned a class scale per character (falling back cleanly to Maru weights when off or unavailable for a class).

### Linked SavedVariables `.lua` Sync

Link your WoW: Forever `SavedVariables` `.lua` files once (locally or via Google Drive → My Computer), then tap **Sync all now** whenever you want fresh offline data:

- **`Syndicator.lua`** (`SYNDICATOR_DATA` / `SYNDICATOR_SUMMARIES`): bags, bank, mail material stock, and character gold.
- **`TrainerSpells.lua`** (`TrainerSpells_Global` / `TrainerSpells_Data` / `TrainerSpells_ProfessionData`): known spells and profession recipes.
- **`Journalator_Statistics.lua`** (`JOURNALATOR_STATISTICS`): lifetime auction volume, biggest sale, top staple, and clean-sheet reliability on **Campfire → Hearth & Ledger Milestones**. *(Compressed `Journalator.lua` archives and legacy `MaruBridge.lua` files are ignored.)*
