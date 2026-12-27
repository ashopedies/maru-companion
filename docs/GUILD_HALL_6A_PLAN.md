# Living Guild Hall — Batch 6A Plan

**Constraints:** Planning only · Fully offline (no Gemini) · No new tab, no extra dashboard cards, keep existing artwork · Never invent friendships, dungeon runs, conversations, intentions, or reasons for absence.

---

## 1. Current State: Working vs. Built-but-Hidden

### Already Working
- **Guild sync & diffing (`GuildLedger`, `GuildController`):** Fetches Blizzard Forever Armory GraphQL (`GetEssentialGuildData`, `GetGuildRoster`) with paginated HTML fallback. Protects complete baselines from partial reads, preserves per-event `detectedAtMillis`, and diffs verified level-ups, Lv 60 hits, rank changes, and joins/departures (complete snapshots only). Individual Armory refreshes propagate level/professions back via `GuildChronicle.isEligibleForGuildAttribution`.
- **Permanent Guild Chronicle (`GuildChronicle`):** Tracks per-member `GuildChronicleMemberState` (first/last seen, first/highest level & professions, join/leave counts & timestamps, `isCurrentlyInRoster`) and 10 event kinds across 3 evidence tiers (`BASELINE_OBSERVED`, `DISCOVERED_LATER`, `CONFIRMED_PROGRESSION`) with conservative `firstRecordedLevel60` reconciliation.
- **Hall scene & Ledger sheet (`GuildHallSceneModel`, `GuildHallSceneCard`):** Crossfades `guild_hall_idle.webp` ↔ `guild_hall_event_awake.webp` with `HearthAmbientOverlay` (lifecycle & reduced-motion aware). Renders status badge (`Active`/`Quiet` + time of day), Lv 60 tier badge, `X/12` Ledger pill (`GuildLedgerSheet`: Snapshot, 12 Achievements, 7d Recent Entries, Permanent History), and 3 oak anchor plaques (`Name Lv X · Class Prop`). Fresh (<24h) level-ups celebrate once per Hall visit via `guild_hall_levelup|…` in `acknowledgedArrivalKeys`.
- **Two-player hub (`GuildScreen`, `GuildPlanning`, `GuildmateReadOnlySheet`, `GuildPartnerPickerBottomSheet`):** Partner chip, latest level-up strip, "Our professions" (EN/DE normalized, primary + secondary, missing profiles), role filter ("Recorded by you" vs. "Likely from Armory spec"), ±5 level filter, search, and read-only inspection with local `Mine`/`Friend's` and usual/secondary role notes.
- **Storage (`LocalPersonalStore`, `PhoneTransferCodec`):** `SharedPreferences` holds `followedGuilds`, `guildMemberPlanningNotes`, `guildPairings`, `cachedGuildMemberProfiles`, `acknowledgedArrivalKeys`, and `lastSeenGuildEventKey`; `GuildChronicleState` lives in atomic `filesDir/maru_guild_chronicle_<prefs>.json`. All transfer via Phone Transfer; **none** upload to Firestore.

### Built in Code, Not Shown (or Inert)
- **Per-member Chronicle history:** `GuildChronicleMemberState` and per-member events persist permanently, yet `GuildmateReadOnlySheet` never receives `GuildChronicle` — tapping a guildmate shows zero Maru-recorded history.
- **Plaque tap feedback:** Tapping an oak plaque updates `reactionState.lastReactionSummary` and flashes a 380ms border, but only TalkBack `stateDescription` exposes the text.
- **Partner & ownership ignored in scene:** `GuildHallSceneResolver` ranks the 3 oak anchors by level/delta/activity/ilvl/rank without considering `activePairing` or `GuildMemberOwner.FRIEND`.
- **Unrendered scene/asset scaffolding:** `ambientWarmth`, `twilightCoolness`, `syncFreshness`, `backgroundShibas`, `GuildShibaCoat`, and `GuildShibaPosture` are computed but not drawn; `GuildHallDiegeticPropsLayer` / `keep.xml` wire 12 `guild_prop_*` overlays, but zero `guild_prop_*` drawables exist; `HEALTHY_COFFERS` stays locked; `guild_hall_ledger_bookmark` is semantics-only; `guild_shiba_lantern_scribe_peak.webp` is unused.
- **Unpopulated/unwired fields:** `isOnline`, `zoneName`, `lastSeenEpochMs` have UI hooks, but Armory never returns presence (always `null`). `GuildCharacterPairing.nextPlayNote` is persisted with no UI. `CachedGuildMemberProfile.lastObservedBuildOrSkillChangeMs` only toggles `ACTIVE`.

---

## 2. Guildmate Facts: Verified vs. Inferred

| Facts | Status | Source & Honesty Boundary |
|---|---|---|
| Name, slug, class, race, level (`1..60`), rank, public Armory URL, optional roster spec/role/ilvl | **Verified** | Blizzard Guild GraphQL/HTML (`GuildLedger`). Missing level stays `0` ("Level unknown"). |
| Talent split, unambiguous spec, profession skill/max, equipped items, `blizzardLastUpdatedIso` | **Verified** | Individual Armory profile (`CachedGuildMemberProfile`). Skill level only — never implies recipes. |
| Level gains, Lv 60, sole `FIRST_RECORDED_LEVEL_60`, rank changes, skill gains/300, joins/leaves | **Verified** | `GuildChronicle`/`GuildLedger` diffs. Joins/leaves need complete snapshots; `BASELINE_OBSERVED` & `DISCOVERED_LATER` never claim witnessed dates. |
| `Mine`/`Friend's`, usual/secondary role, paired partner | **Verified (local note)** | User-entered `GuildPlanning` notes; always presented as the user's own local note. |
| Spec-suggested role (Healer/Tank/Damage) | **Inferred** | `GuildPlanning.inferUnambiguousRole` — labeled `"Likely from Armory spec"`; `null` for Disc, Feral, close hybrids, or class-only. |
| Top-3 oak plaque selection | **Heuristic** | 5-tier ranker in `GuildHallSceneResolver`, not an official roster hierarchy. |
| Online status, zone, last login, absence length/reason, friendships, dungeon runs, chats, intentions | **Unavailable / Forbidden** | Armory never provides these. Unchanged level ≠ inactive; never invent motives or shared runs. |

---

## 3. Small 6A Scope (Familiar Hall, Zero New Cards)

Two compact, fully offline additions using already-stored `GuildChronicle` data inside existing UI:

1. **Quiet Familiar Line in `GuildHallSceneCard`'s Existing Oak Footer:**
   - One single-line ellipsized caption inside `GuildHallWoodFooter` (no new card, existing artwork unchanged).
   - **Default Hall line** (deterministic, evidence-checked): recent non-baseline progression (<7d, e.g. *"Mina reached Alchemy 225"*); else guild tenure/milestone (*"In Maru's ledger since Mar 12 · 6 level-ups recorded"* or *"First Lv 60 recorded: Thorin"* only if `firstRecordedLevel60Event != null`); else baseline-only (*"First ledger page saved · 8 members observed"*).
   - **Plaque-tap fact:** Tapping any of the 3 oak plaques swaps that line for ~4s (instant under reduced motion) to one verified Chronicle/profile fact for that seated member (e.g. *"Thorin · In ledger since Mar 12 · Lv 52 → 60"* or *"Lyra · First observed at Lv 41 · Herbalism 300/300"*).
2. **"In Maru's Ledger" Section in `GuildmateReadOnlySheet`:**
   - Compact block inside the existing sheet showing that member's `GuildChronicleMemberState` + up to 5 recent `GuildChronicleDisplayEntry` lines:
     - First-observed date/level (and `→ Lv Y` only from confirmed non-baseline progression, never across a leave/rejoin gap), observed profession gains (`180 → 265`), neutral rejoin date if `leaveCount > 0 && joinCount > 0`, and preserved evidence captions (`Observed at first record` / `Exact date unknown`).

*(Out of scope for 6A: `guild_prop_*` art, `HEALTHY_COFFERS`, `nextPlayNote` UI, Campfire/Sketchbook changes.)*

---

## 4. Files Touched & Concurrent-Work Flags

- **Guild-only (safe from Campfire / Sketchbook / equipment-history work):**
  - `app/src/main/java/com/example/data/GuildChronicle.kt` — pure read-only `memberHistoryFor(record, slug)` helper (no schema, enum, or ID changes; safe for `LivingCompanionEngine` / `AskMaruContextBuilder`).
  - `app/src/main/java/com/example/data/GuildHallSceneModel.kt` — `GuildHallFamiliarNote` + `anchor.familiarFact` with defaulted `resolve(...)` params.
  - `app/src/main/java/com/example/ui/components/GuildHallSceneCard.kt` — 1-line oak-footer note + plaque-tap state.
  - `app/src/main/java/com/example/ui/screens/GuildScreen.kt` — pass `activePairing` to `GuildHallSceneResolver.resolve(...)`.
  - `app/src/main/java/com/example/ui/components/GuildmateReadOnlySheet.kt` — optional `chronicleMember` / `chronicleEntries` params + "In Maru's ledger" block.
- **Shared file (flag for merge coordination):**
  - `app/src/main/java/com/example/MainActivity.kt` — **SHARED** (hosts Campfire/Sketchbook sheets too); restrict edit to ~6 lines inside `uiState.inspectedGuildmate?.let` (lines 855–908).
- **Untouched:** `LocalPersonalStore.kt`, `PhoneTransferCodec.kt`, `MaruViewModel.kt`, `HearthSketchbookComponents.kt`, `Campfire*.kt`, `LivingCompanionEngine.kt`, `MaruFamiliarity.kt`, `EquipmentTenure*.kt` (zero storage changes).

---

## 5. Risks, Privacy, Targeted Tests & Phone Checklist

- **Risks:** (1) *False witnessing* — never format `X → Y` deltas from baseline-only or across leave/rejoin windows; preserve `DISCOVERED_LATER` captions. (2) *Cross-guild bleed* — scope strictly by `resolvedGuildKey` + `normalizedSlug` and check `isCurrentlyInRoster`. (3) *360dp header bloat* — keep oak line single-line ellipsized so `isHeaderVisible` level-up gating stays intact.
- **Privacy:** 100% offline, zero Gemini calls, zero Firestore uploads; local notes & Chronicle stay on-device (plus user-initiated Phone Transfer). Never imply surveillance or inactivity (say *"last checked \<age\>"* / *"no changes since \<date\>"*, never *"inactive X days"*).
- **Targeted tests (Companion flavor):**
  ```bash
  sh gradlew :app:testCompanionDebugUnitTest \
    --tests "com.example.GuildHallSceneTest" --tests "com.example.GuildHallReactionStateTest" \
    --tests "com.example.GuildChroniclePhase4ATest" --tests "com.example.GuildChroniclePhase4A1CorrectnessTest" \
    --tests "com.example.GuildTwoPlayerHubTest"
  ```
  Add cases for baseline/confirmed/discovered-later oak notes, plaque-tap swap + reduced motion, and `GuildmateReadOnlySheet` member history (baseline, progression, rejoin neutrality). Leave full suite & Journey compile to PR CI.
- **Phone checklist (360dp+, offline & online):**
  - [ ] Airplane-mode cold open renders cached Hall, oak familiar line, and guildmate "In Maru's ledger" with no errors.
  - [ ] Tap all 3 oak plaques → verified fact swaps cleanly without shifting artwork; rapid taps replace without queuing.
  - [ ] Android "Remove animations" → plaque tap updates text immediately with no glow/crossfade.
  - [ ] Baseline-only vs. progressed guildmate shows honest wording and evidence captions (zero invented dates/motives).
  - [ ] 360dp portrait + large font: no clipping; scrolling away/back preserves one-time level-up acknowledgement.
  - [ ] Switching to an unguilded alt clears Hall cleanly with no Chronicle bleed.

---

## 6. Open Questions

1. **Partner at the oak table:** Should an explicitly paired partner (`GuildCharacterPairing`) be prioritized into one of the 3 oak plaques (e.g., Slot 2), or keep the current strictly level/activity Top-3 ranking?
2. **Oak-footer tone:** Crisp ledger phrasing (*"In ledger since Mar 12 · 4 level-ups recorded"*) or subtle Maru voice (*"Thorin's up from Lv 52 since Mar 12. Quiet work."*)?
3. **Scope split:** Ship both items together in 6A, or split (1) oak-footer line + plaque-tap fact into 6A and (2) `GuildmateReadOnlySheet` ledger block into 6B?
4. **Deferred items:** Confirm keeping `nextPlayNote` UI, `guild_prop_*` art, and `HEALTHY_COFFERS` deferred past 6A.
