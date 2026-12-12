# Maru Companion

Offline-first Android companion for **World of Warcraft: Forever**, built with Kotlin and Jetpack Compose.

**[Download latest APK](https://github.com/ashopedies/maru-companion/releases/latest/download/maru.apk)**

> On Android, sign in to GitHub with access to this repository, tap the link above, and open the downloaded APK.

## Builds & CI

- Every branch push runs Android unit tests and builds an APK via **Actions → Build Android APK**.
- Passing builds on the default branch update the latest release link above when signed with the persistent signing key.
- If publication fails, open the workflow run, download **maru-debug-apk** under **Artifacts** (retained for 14 days), and extract the APK, or choose **Re-run failed jobs** to retry publication.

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
- Bank QR import and the lightweight scenario guide remain available offline.
