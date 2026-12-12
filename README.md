# Maru — WoW: Forever Companion

Offline-first Android companion for World of Warcraft: Forever built with Kotlin and Jetpack Compose.

**[Download latest APK](https://github.com/ashopedies/maru-wow-forever/releases/latest/download/maru.apk)**

On Android, sign in to GitHub with access to this repository, tap the link, then open the APK.

Each branch push runs Android unit tests and builds an APK. A passing build on the default branch updates the link when it uses the persistent signing key. If publishing fails, open the workflow run under **Actions → Build Android APK**, download **maru-debug-apk** under **Artifacts**, and extract the APK. GitHub keeps the artifact for 14 days. To retry publication, choose **Re-run failed jobs**.

## Highlights
- **Local-First Workspace**: Opens directly offline with durable on-device storage for characters, professions, pinned plans, and appearance, plus optional Google Backup & Restore in Settings.
- **Armory & Sim**: Official WoW: Forever Armory link preview, offline snapshot caching, and 1-tap refresh as the primary character source, with `/simc` and WoWSims JSON as optional alternatives.
- **Make Gold**: Sourced Farm cards (item, creature/gathering source, zone, drop-rate basis, and exact drop-table link kept separate from auction price and demand), Craft margins with owned materials, and offline pinned plans.
- **Auctions**: Observed quote tracking with explicit EU Normal status diagnostics, staleness preservation, automatic price history, and quick price checks.
- **Price history**: Maru automatically records observed auction prices for supported items each time you sync; there is nothing to set up. Item charts default to the 1W view (1D and 1M are also available) and draw on a rolling 35-day observation window; older observations are pruned. **Save snapshot** on a craft or farm plan is separate: it pins that calculation with its date and prices so you can keep it after the live history rolls off.
- **Appearance**: Independent class-colored UI accents, class-specific Maru artwork, and dark/light mode.

## AH gear scoring

In Sim → AH upgrades, scan the selected character’s market and compare the five positive swaps with the highest Maru score gain per gold. Tap **Why this upgrade?** for the stat contributions. Sim → Sim & Weights shows the active scale. Maru uses local class and role preferences, character level, and supported talent ranks from a matching Armory snapshot. These relative points are independent of estimated DPS and do not require a native runtime.

The scan compares fixed, unenchanted item stats from the Forever KB on both sides of a swap. Percentage-stat weights scale with level. Hit uses Maru’s selected encounter cap and reported current hit. Unsupported effects, unidentified bonuses and uncertain comparisons are counted in scan details. The bank QR import and lightweight scenario guide remain available offline.
