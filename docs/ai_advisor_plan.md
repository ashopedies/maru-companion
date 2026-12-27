# Ask Maru — Optional AI Companion Plan (Maru Companion for WoW: Forever)

> **Status:** Planning revision only — no application source code has been modified yet. Implementation of Phase `AI.1` will not begin until this revised plan is explicitly approved.  
> **Target App:** Maru Companion (native Kotlin, Jetpack Compose, Gradle Android app for World of Warcraft: Forever).  
> **Feature Name:** **Ask Maru** (Maru is male — always use **he/him** pronouns).

---

## 1. Executive Summary

**Ask Maru** adds an optional, player-controlled conversational advisor to Maru Companion using a user-supplied Google AI Studio Gemini API key. By default the feature is **OFF**; when disabled, the app stays 100% offline-first with the existing 4-tab layout (`Campfire | Gold | Gear | Guild`), zero new UI chrome, and zero Gemini network calls.

When enabled in Settings, **Ask Maru** appears as an optional 5th main navigation destination (`Campfire | Gold | Gear | Guild | Ask Maru`) on phones (`NavigationBar`) and wide screens (`NavigationRail`). Maru answers practical questions about **Gear**, **Crafting & Gold**, **Farming**, and **Combined cross-domain priorities** strictly grounded in Maru Companion's existing deterministic Kotlin calculations (Poise/GearScore upgrades, AH upgrade scans, `MakeGoldEngine` craft margins and farm drops, watched items, Syndicator bags/bank/gold, Journalator stats, Attune progress, and — in a later opt-in phase — Personal Journey & Guild Chronicle memory).

Every Gemini request is triggered **only** by an explicit user tap (`Send`, a starter/follow-up chip, a contextual shortcut confirmation, or `Test connection` in Settings). The API key is encrypted at rest using **Android Keystore (AES-256-GCM)** inside `context.noBackupFilesDir`, excluded from cloud backups, phone transfer bundles, Android Auto Backup, device-to-device transfer, `PersonalLocalState`, `MaruUiState`, and HTTP logs.

---

## 2. Confirmed Product Decisions

| Area | Confirmed Decision |
| --- | --- |
| **Feature Name & Identity** | Player-facing name is **Ask Maru** (replaces earlier "Maru Tavern Advisor"). Maru is male (**he/him** pronouns across all copy, prompts, and accessibility labels). |
| **Navigation Entry Point** | Optional **5th main tab** (`Campfire \| Gold \| Gear \| Guild \| Ask Maru`), replacing the earlier FAB + bottom sheet concept. |
| **Default State** | **Disabled (`false`) by default.** When off, navigation stays strictly 4 tabs with zero visual or behavioral changes and zero Gemini traffic. |
| **Enabled Without Key** | The **Ask Maru** tab remains visible and opens a welcoming, offline setup card explaining how to add a free Google AI Studio key, with a shortcut to Settings. Zero network calls occur. |
| **API Key & Credential Storage** | User-provided Google AI Studio Gemini API key. Encrypted with Android Keystore (`AES/GCM/NoPadding`) in a dedicated no-backup file (`noBackupFilesDir`). Never stored in plain `SharedPreferences`, `PersonalLocalState`, `MaruUiState`, Firestore backup, or `PhoneTransferCodec`. |
| **Transport & Security** | Direct HTTPS to `generativelanguage.googleapis.com` using the `x-goog-api-key` HTTP header (never a URL query parameter), via a dedicated `OkHttpClient` with **no** `HttpLoggingInterceptor` and redirects disabled. |
| **Model Strategy** | Do **not** rely on deprecated `gemini-2.5-flash`. Propose `gemini-helium` (default) and `gemini-3.5-flash-lite` (lightweight alternative), centralized in `AdvisorModelConfig` and gated on real-device verification with a free Google AI Studio key. |
| **Advisory Scope** | Full eventual scope: **Gear**, **Crafting & Gold**, **Farming**, **Combined cross-domain priorities**, contextual shortcuts (`AI.5`), and optional Personal Journey / Guild Chronicle memory (`AI.6`). |
| **Authority & Grounding** | Existing deterministic Kotlin engines are the sole source of truth for all numbers, copper prices, stat weights, upgrades, and Forever mechanics. Gemini explains, compares, prioritizes, and answers questions from bounded local snapshots; structured JSON output is validated locally before rendering. |
| **Zero Automatic AI Calls** | Never call Gemini on app launch, tab switch, character switch, market refresh, Armory sync, Lua sync, connectivity regain, or screen rotation. |
| **Character & Realm Isolation** | Conversations and context bundles are isolated by `(characterId, region, ruleset, faction)` with request generation tokens and automatic cancellation on switch or disable. |
| **Backup & Restore Safety** | API keys, Ask Maru chat transcripts, and enablement flags are never exported to Google Cloud Backup or Phone Transfer files. Restored devices start with Ask Maru disabled. |
| **Chronicle & Memory Integrity** | Phase `AI.6` reuses existing `GuildChronicleEvidenceKind` (`BASELINE_OBSERVED`, `CONFIRMED_PROGRESSION`, `DISCOVERED_LATER`) and `PersonalJourneyResolver`. Never invent progression history and never introduce `MaruBridge`. |

---

## 3. Current Repository Architecture Findings

All findings below were verified directly against the current repository source:

### Verified Existing Architecture
- **Build & SDK (`app/build.gradle.kts`)**:
  - `minSdk = 24`, `targetSdk = 36`, `compileSdk = 36.1`.
  - Dependencies already present: Jetpack Compose BOM + Material3 + `material-icons-extended`, Room, OkHttp (`libs.okhttp`), `logging-interceptor` (`libs.logging.interceptor`), Moshi (`moshi-kotlin`), Retrofit, Coil, Firebase Auth/Firestore, Robolectric, Compose UI Test.
  - `androidx.security:security-crypto` is **not** a dependency (and is deprecated upstream). Because `minSdk = 24` exceeds Android Keystore's AES-GCM `KeyGenParameterSpec` requirement (API 23+), hardware/Keystore-backed AES-256-GCM encryption can be implemented cleanly with standard Android/JDK APIs and **zero new Gradle dependencies**.
- **Manifest & Backup Rules (`AndroidManifest.xml`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`)**:
  - `AndroidManifest.xml` sets `android:allowBackup="true"`, `android:fullBackupContent="@xml/backup_rules"`, and `android:dataExtractionRules="@xml/data_extraction_rules"`.
  - **Important finding:** Both `backup_rules.xml` and `data_extraction_rules.xml` currently contain only commented-out default template rules. Adding explicit `<exclude>` rules for Ask Maru's local preferences and credential storage is essential alongside `noBackupFilesDir`.
  - `MainActivity` calls `enableEdgeToEdge(...)` and `Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0))` and does **not** declare `android:windowSoftInputMode` in `AndroidManifest.xml`. Compose `imePadding()` / `WindowInsets.ime` must therefore be tested carefully on physical phones so the chat composer sits cleanly above the keyboard without double-padding over the bottom navigation bar.
- **Navigation (`MainActivity.kt`, `ui/MaruUiModels.kt`, `ui/components/MaruNavIcons.kt`)**:
  - `enum class MaruTab(val route: String, val label: String)` defines 5 entries: `CAMPFIRE`, `MAKE_GOLD`, `ARMORY`, `SIM` ("Gear"), `GUILD`.
  - `ARMORY` is hidden from the primary bar (`MaruTab.entries.filter { it != MaruTab.ARMORY }`) and opened from `MaruTopCommandBar` or in-screen links, using `returnTab` (`rememberSaveable`) for back navigation.
  - Primary navigation renders via `MaruBottomBar` (`NavigationBar`, compact width `< 600.dp`) and `MaruSideRail` (`NavigationRail`, wide width `>= 600.dp`), both using `maruNavSelectionPalette(isDarkSurface)` and `MaruNavTabLabel` (`labelMedium`, `maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`).
  - `BackHandler` in `MainActivity.kt` closes sheets first (`settingsSheetOpen`, `inspectedGuildmate`, `inspectingMarketItemId`, `quickPriceSheetOpen`), then returns `ARMORY -> returnTab`, and any other non-Campfire tab `-> MaruTab.CAMPFIRE`.
  - Tab-selection side effects today: `MaruViewModel.selectTab(tab)` updates `localState.selectedTab` and only marks guild events seen when `tab == MaruTab.GUILD`. In `MainActivity.kt`, a `LaunchedEffect` runs lightweight metadata-only `probeLinkedLuaModifiedTimestamps()` only when `settingsSheetOpen || selectedTab == MaruTab.MAKE_GOLD`. Switching to a new tab will **not** accidentally trigger market, Armory, or Lua network/disk fetches.
- **State & Controller Pattern (`ui/MaruViewModel.kt`, `ui/controllers/`)**:
  - `MaruViewModel` delegates feature logic to focused internal controllers (`CampfireController`, `GoldController`, `GearSimController`, `GuildController`, `ArmoryCharacterController`, `BackupTransferController`) sharing `viewModelScope`, `personalStore`, `localState`, `clockMillis`, `computationContext`, and `ioContext`.
  - `MaruViewModel.uiState` combines `personalLayerFlow`, `gearSimController.ahUpgradeScanFlow`, `guildController.armorySearchAndGuildFlow`, and `AuxMarketMeta` into a single `StateFlow<MaruUiState>`.
  - `onConnectivityRegained()` only retries pending cloud migration and (if `autoFetchOnInit` is true) failed market refreshes — it will never touch Ask Maru.
- **Persistence & Backup Boundaries (`LocalPersonalStore.kt`, `CloudBackupAndMigrationManager.kt`, `PhoneTransferCodec.kt`)**:
  - `SharedPreferencesPersonalStore` stores `PersonalLocalState` in `"maru_personal_local_store"`.
  - `PhoneTransferCodec` (schema v4) explicitly documents: *"Never exports credentials, Google/Firebase UIDs, Android SAF URIs, filesystem paths, raw Lua, raw addon ZIPs, or regenerable network/item caches."* However, it **does** encode `PersonalLocalState` (`encodePersonalState`). Therefore, Ask Maru settings, API key metadata, and chat history must **never** live inside `PersonalLocalState`.
  - `CloudBackupAndMigrationManager` backs up Room `LocalWorkspaceSnapshot` (preferences, characters, sim profiles) to Firestore; it does not upload arbitrary `noBackupFilesDir` files or separate device-local prefs.
- **Networking (`data/*.kt`)**:
  - Verified existing `OkHttpClient` instances (`SaddlebagAndNewsClient`, `WowheadReagentLookupClient`, `AhLedgerMarket`, `AuctionUpgradeScan`, `ForeverArmoryLinkClient`, `GuildLedger`) each construct standalone clients without `HttpLoggingInterceptor`. Ask Maru will similarly construct its own isolated `OkHttpClient` with stricter security flags (`followRedirects(false)`, `followSslRedirects(false)`, no logging interceptor).
- **Theme, Mascot Artwork & Voice (`ui/theme/`, `ui/components/MaruMascotArtwork.kt`, `data/MaruGreetingEngine.kt`, `data/MaruRemembersEngine.kt`, `domain/GearMaruVoice.kt`, `data/PersonalJourneySummary.kt`, `data/GuildChronicle.kt`)**:
  - Warm tavern palette (`HearthObsidian`, `SmokedTimber`, `TavernSlate`, `CarvedBronze`, `WarmEmberBorder`, `ShibaGingerGold`, `AmberHighlight`, `CreamIvory`, `HearthSand`, `MutedAsh`) plus semantic `MaruExtendedColors` (`dealGreen`, `alertRed`, `volatilityAmber`, `coinGold`, rarity colors, `cardBorder`, `mutedText`) and class-aware accents (`buildMaruColorScheme`), with Cinzel display / Plus Jakarta Sans body / JetBrains Mono tabular (or Barlow Semi Condensed) typography.
  - `MaruMascotResolver` already provides class-matched and original square portraits (`MaruMascotScene.AVATAR`, `portraitDrawableRes(wowClass)`, `originalDrawableRes(AVATAR)`), wide Campfire illustrations, blink drawables, and `LocalMaruMascot`.
  - `rememberReducedMotion()` in `HearthMotionPrimitives.kt` respects `LocalReducedMotion`, `LocalMotionDurationScale`, and Android's `ANIMATOR_DURATION_SCALE`.
  - `GuildChronicleEvidenceKind` (`BASELINE_OBSERVED`, `DISCOVERED_LATER`, `CONFIRMED_PROGRESSION`) and `PersonalJourneyResolver.resolve(...)` already implement strict evidence-based progression summaries that never fabricate prior history.

---

## 4. Existing Files and Functionality That Can Be Reused

| Existing File / Symbol | Verified Reusable Capability | How Ask Maru Reuses It |
| --- | --- | --- |
| `ui/components/MaruNavIcons.kt` | Custom 24.dp solid-stroke Shiba-eared tavern vector icons (`Campfire`, `Gold`, `Gear`, `Guild`) | Add `MaruNavIcons.AskMaru` in the exact same stroke weight (`1.85f`), Shiba-ear silhouette language, and native M3 tinting. |
| `ui/components/MaruMascotArtwork.kt` (`MaruMascotResolver`, `LocalMaruMascot`) | Original & 9 class-matched Maru avatars/portraits | Render Maru's welcome portrait, header avatar, and assistant message avatar respecting `appearance.matchMaruClassLook`. |
| `ui/theme/Theme.kt`, `Color.kt`, `Type.kt` (`MaterialTheme.maruColors`, `maruSwitchColors()`, `maruTabularFontFamily()`) | Dark/light tavern tokens, class accents, high-contrast switches, tabular numeric fonts | Style Ask Maru chat bubbles, composer, item chips, Settings controls, and gold/stat figures consistently in dark & light themes. |
| `ui/components/HearthMotionPrimitives.kt` (`rememberReducedMotion`) | Reduced-motion detection across app & system settings | Gate subtle "Maru is thinking" animation and scroll transitions cleanly when reduced motion is active. |
| `ui/components/HearthItemSheet.kt` (`MaruItemDetailSheet`, `buildUnifiedItemSheetData`) & `MainActivity.kt` (`viewModel.inspectMarketItem`) | Unified offline item detail bottom sheet (market quotes, price history, swap comparison, craft margin, farm drops, watch toggle) | Clicking any locally validated item chip in an Ask Maru answer opens the exact existing unified item detail sheet. |
| `domain/MakeGoldEngine.kt` & `MakeGoldModels.kt` (`formatGoldCompact`, `CraftGoldOpportunity`, `FarmGoldOpportunity`, `CraftVsBuyMargin`) | Deterministic copper formatting, craft profitability, self-use vs AH comparisons, verified Forever farm drop observations | Supply grounded crafting/farming facts to the context builder and format local numeric badges deterministically. |
| `domain/GearScore.kt`, `GearUpgradeBrowser.kt`, `GearMarketComparison.kt`, `data/AuctionUpgradeScan.kt` | Deterministic slot scoring, Poise weight support, AH/dungeon/suffix upgrade candidates, `campfireGearFinds` | Supply grounded gear upgrade candidates, lagging slots (`GearMaruVoice`), and active Poise/play-intent context. |
| `domain/MarketAlertEngine.kt` (`MarketAlertSummary`, `WatchedItemStatus`) | Evaluated watch list & market radar signals | Supply watched-item status and current market alerts without recomputing or guessing prices. |
| `domain/ItemDisplayResolver.kt` & `ForeverCatalog.kt` | Canonical English item names and static Forever item catalog | Validate item IDs and resolve canonical names/rarities locally before rendering response item chips. |
| `domain/DataFreshnessPolicy.kt` | Freshness timestamps (`sourceFreshness`, `marketLastSyncedMs`, `savedArmoryProfile.lastSuccessfulImportMs`) | Attach exact data age / staleness metadata to the context bundle and response caveats. |
| `data/PersonalJourneySummary.kt` (`PersonalJourneyResolver`) & `data/GuildChronicle.kt` (`GuildChronicleEvidenceKind`) | Evidence-tagged personal journey & guild chronicle summaries | Phase `AI.6` opt-in memory context without altering or re-inventing progression semantics. |
| `ui/screens/MakeGoldScreen.kt` (`openDropTableInBrowser`) | Safe `Intent.ACTION_VIEW` external browser launch pattern | Reuse same safe browser intent helper for the "Get a free key in Google AI Studio" link in Settings. |
| `ui/components/SettingsBottomSheet.kt` | Existing grouped Settings layout with `Surface` cards, `Switch(colors = maruSwitchColors())`, `FilterChip`, inline status/error banners | Host the dedicated **Ask Maru** settings section using identical visual rhythm and accessibility targets (`48.dp` min touch height). |

---

## 5. Proposed Files to Create and Modify

### Proposed New Files
| File Path | Responsibility | Phase |
| --- | --- | --- |
| `app/src/main/java/com/example/advisor/AskMaruModels.kt` | Core domain/UI models: `AdvisorModelOption`, `AdvisorModelConfig`, `AskMaruSettingsState`, `AskMaruSessionKey`, `AskMaruMessage`, `AskMaruStructuredAnswer`, `AskMaruValidatedAnswer`, `AskMaruItemRef`, `AskMaruIntent`, `AskMaruErrorKind`, `AskMaruUiState`, `AskMaruContextBundle`. | `AI.1` / `AI.3` |
| `app/src/main/java/com/example/advisor/AskMaruCredentialStore.kt` | Interface `AskMaruCredentialStore` + `AndroidKeystoreCredentialStore` (AES-256-GCM via `AndroidKeyStore` + `noBackupFilesDir/ask_maru_credential.bin`) + `InMemoryAskMaruCredentialStore` for tests. | `AI.2` |
| `app/src/main/java/com/example/advisor/AskMaruLocalSettingsStore.kt` | Device-local non-secret preferences (`maru_ask_maru_local_prefs`): `enabled` (default `false`), `selectedModelId`, `dailyRequestDateUtc`, `dailyRequestCount`, `dailySoftLimit`, `includeJourneyMemory` (default `false`). Never inside `PersonalLocalState`. | `AI.1` / `AI.2` |
| `app/src/main/java/com/example/advisor/AskMaruConversationStore.kt` | Bounded device-local per-session conversation storage (`noBackupFilesDir/ask_maru_sessions.json` or dedicated private file excluded from backups), capped per character session and total sessions, with clear-current and clear-all actions. | `AI.4` |
| `app/src/main/java/com/example/advisor/AskMaruPromptAndPersonality.kt` | Centralized Maru system prompt, he/him persona rules, Forever-only grounding directives, untrusted-data delimiters, and JSON response schema definition. | `AI.3` |
| `app/src/main/java/com/example/advisor/AskMaruIntentRouter.kt` | Pure deterministic Kotlin classifier routing user questions to `GEAR`, `CRAFT_GOLD`, `FARMING`, `COMBINED`, or `GENERAL_CHARACTER` (zero extra API call). | `AI.3` |
| `app/src/main/java/com/example/advisor/AskMaruContextBuilder.kt` | Pure deterministic context serializer reading existing `MaruUiState` fields into a strict token-budgeted `AskMaruContextBundle` + `allowedItemIds` allowlist + data freshness summary + "What Maru can see" summary. | `AI.3` / `AI.6` |
| `app/src/main/java/com/example/advisor/AskMaruResponseValidator.kt` | Strict parser/validator for Gemini structured JSON output: strips unverified item IDs, enforces length limits, attaches local deterministic item metadata (name, rarity, current price, delta), degrades gracefully on malformed JSON. | `AI.3` |
| `app/src/main/java/com/example/advisor/GeminiAdvisorClient.kt` | Interface `AdvisorRemoteClient` + `GeminiAdvisorClient` calling `POST https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent` via dedicated `OkHttpClient` (`x-goog-api-key` header, no logging interceptor, redirects disabled, strict timeouts, cancellation support, explicit `testConnection()`). | `AI.3` |
| `app/src/main/java/com/example/ui/controllers/AskMaruController.kt` | Controller matching `CampfireController`/`GoldController` pattern: owns `AskMaruUiState`, request generation tokens, `Job` cancellation, local daily quota checks, session switching, contextual prefill handling, and `Test connection`. | `AI.1`–`AI.6` |
| `app/src/main/java/com/example/ui/screens/AskMaruScreen.kt` | Full-screen Compose UI for the **Ask Maru** tab: enabled-without-key welcome card, empty hero conversation state, active message list with jump-to-latest, clickable validated item chips, copy button, expandable "What Maru can see", stop/cancel button, clear confirmation dialog, IME-safe composer. | `AI.1` / `AI.4` |
| `app/src/test/java/com/example/advisor/*Test.kt` | Focused deterministic offline unit & Robolectric Compose test suites covering categories A–G (see Section 18). | `AI.1`–`AI.7` |

### Proposed Modified Existing Files
| Existing File | Surgical Modification | Phase |
| --- | --- | --- |
| `app/src/main/res/xml/backup_rules.xml` | Explicitly exclude `maru_ask_maru_local_prefs.xml` and Ask Maru local files from full Auto Backup. | `AI.2` |
| `app/src/main/res/xml/data_extraction_rules.xml` | Explicitly exclude `maru_ask_maru_local_prefs.xml` and Ask Maru local files from both `<cloud-backup>` and `<device-transfer>`. | `AI.2` |
| `app/src/main/java/com/example/ui/MaruUiModels.kt` | Add `ASK_MARU("ask_maru", "Ask Maru")` to `MaruTab` and add non-secret `askMaru: AskMaruUiState = AskMaruUiState()` to `MaruUiState`. | `AI.1` |
| `app/src/main/java/com/example/ui/components/MaruNavIcons.kt` | Add `MaruNavIcons.AskMaru` custom 24.dp Shiba-eared speech/hearth-lantern vector icon. | `AI.1` |
| `app/src/main/java/com/example/ui/MaruViewModel.kt` | Inject optional `askMaruCredentialStore`, `askMaruSettingsStore`, `askMaruConversationStore`, and `advisorClient` (defaulting to safe in-memory/no-op fakes in tests); wire `AskMaruController`; guard `selectTab(MaruTab.ASK_MARU)` when disabled; cancel active request on character/realm change or disable. | `AI.1`–`AI.6` |
| `app/src/main/java/com/example/MainActivity.kt` | Filter `MaruBottomBar` and `MaruSideRail` tabs based on `uiState.askMaru.isEnabled`; auto-fallback `selectedTab` and `returnTab` to `CAMPFIRE` if Ask Maru is disabled; host `AskMaruScreen` with its own `rememberLazyListState()`; wire Ask Maru props into `SettingsBottomSheet` (including scroll-to-Ask-Maru flag when opened from the tab's setup card). | `AI.1` / `AI.2` / `AI.4` |
| `app/src/main/java/com/example/ui/components/SettingsBottomSheet.kt` | Add dedicated **Ask Maru** settings section (enable switch, masked key input + show/hide + Save/Replace + Remove, model selector, Test connection, daily counter + optional soft limit, Clear conversations, optional Phase `AI.6` memory toggle, honest privacy note, Google AI Studio link). | `AI.1` / `AI.2` / `AI.3` / `AI.6` |
| `app/src/main/java/com/example/ui/screens/SimScreen.kt`, `MakeGoldScreen.kt`, `CampfireScreen.kt`, `ui/components/HearthItemSheet.kt` | Phase `AI.5` only: add subtle, conditional "Ask Maru" contextual shortcut buttons **only when `askMaru.isEnabled && askMaru.hasApiKey`**. | `AI.5` |

---

## 6. Revised Navigation Design

### Primary Tab Structure
- **Disabled (default):** `Campfire | Gold | Gear | Guild` (4 tabs — identical to current production build in spacing, labels, icons, test tags, and behavior).
- **Enabled:** `Campfire | Gold | Gear | Guild | Ask Maru` (5 tabs).
- `MaruTab.ARMORY` remains a hidden secondary destination reachable via the top character switcher and in-screen links, never shown in the bottom bar or side rail.

### Stable Tab Identity & Visibility Helper
Define a pure helper function used by both `MaruBottomBar` and `MaruSideRail`:
```kotlin
internal fun visiblePrimaryTabs(askMaruEnabled: Boolean): List<MaruTab> = buildList {
    add(MaruTab.CAMPFIRE)
    add(MaruTab.MAKE_GOLD)
    add(MaruTab.SIM)
    add(MaruTab.GUILD)
    if (askMaruEnabled) add(MaruTab.ASK_MARU)
}
```
- **Enum stability:** Tabs are matched by `MaruTab` enum value (never integer index).
- **Test tags:** `nav_tab_ask_maru` (bottom bar) and `rail_tab_ask_maru` (wide side rail), matching existing `nav_tab_${tab.route}` / `rail_tab_${tab.route}` conventions.

### Disabled-State Fallback & Back-Stack Integrity
1. If the user disables **Ask Maru** in Settings while `selectedTab == MaruTab.ASK_MARU`, `AskMaruController.setEnabled(false)` immediately:
   - Cancels any in-flight Gemini request.
   - Calls `selectTab(MaruTab.CAMPFIRE)`.
2. If `returnTab == MaruTab.ASK_MARU` (e.g., user opened Armory from Ask Maru and then disabled Ask Maru in Settings), `MainActivity.kt` normalizes `returnTab` to `MaruTab.CAMPFIRE` via `LaunchedEffect(uiState.askMaru.isEnabled)`.
3. `MaruViewModel.selectTab(tab)` rejects `MaruTab.ASK_MARU` when `!askMaru.isEnabled` and falls back to `MaruTab.CAMPFIRE`.
4. Pressing Android's system Back button while on `MaruTab.ASK_MARU` returns cleanly to `MaruTab.CAMPFIRE` (already handled by `MainActivity.kt`'s `BackHandler`).

### Narrow-Phone & Accessibility Layout Safety (5 Tabs)
- Material 3 `NavigationBar` supports 3–5 destinations natively, and 5 tabs is the upper recommended bound.
- To prevent crowding or wrapping on `360dp`-wide phones and at elevated Android font scales (`fontScale >= 1.3f`):
  - Keep `MaruNavTabLabel` single-line (`maxLines = 1`, `softWrap = false`, `overflow = TextOverflow.Ellipsis`).
  - When 5 tabs are shown on narrow widths (`< 380.dp` or `fontScale >= 1.25f`), scale the tab label cleanly down by 1sp (`10.sp` vs `11.sp`) only for the 5-tab bar while keeping `48.dp` minimum tap target height and keeping the 4-tab layout untouched.
  - Validate with Robolectric Compose tests at `360dp` width and `1.3f` font scale that all 5 tabs render without clipping, overlap, or multi-line wrapping.

### No Accidental Background Work on Tab Switch
- Verified in `MainActivity.kt` and `MaruViewModel.kt`: selecting `MaruTab.ASK_MARU` does **not** trigger `refreshMarketAndNews()`, `scanAhUpgrades()`, `refreshSavedArmoryProfile()`, `probeLinkedLuaModifiedTimestamps()`, or any Gemini API call.

---

## 7. Ask Maru Visual and Interaction Design

### Aesthetic & Theme Alignment
- Uses the exact Maru Companion hearth aesthetic (`MaterialTheme.colorScheme` + `MaterialTheme.maruColors` + `maruTypography` + `maruTabularFontFamily`), respecting dark mode, light mode, class-colored accents (`useClassColor`), and class-matched Maru portraits (`matchMaruClassLook`).
- No generic AI gradient glows, sparkle-slop badges, or neon purple chat themes.

### State 1: Enabled, No API Key Saved (Offline Setup State)
- Displays a warm, centered parchment/timber card inside the **Ask Maru** tab:
  - Maru's portrait (`MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, ...)`) in a warm border ring.
  - Title: **"Ask Maru is almost ready"**.
  - Plain-language explanation: Maru needs your own Google AI Studio Gemini API key to answer questions. When you ask a question, Maru sends a compact summary of your active character and cached game data to Google's Gemini API. Everything else in Maru Companion stays offline.
  - Primary CTA button (`>= 48.dp`): **"Open Ask Maru Settings"** (opens `SettingsBottomSheet` directly to the Ask Maru section).
  - Secondary text action: **"How to get a free Google AI Studio key"** (expands 3 short inline steps + optional browser link to `https://aistudio.google.com/apikey`).
- Composer is hidden or disabled; **zero network calls** are possible in this state.

### State 2: Ready, Empty Conversation (Welcome Hearth State)
- Compact **Character Context Header** at top:
  - Active character avatar, name, level, class, realm pool (`EU Normal · Horde`), active model badge (e.g., `Helium` or `Flash-Lite`), and daily local usage counter (`3 / 30 today`).
  - Expandable **"What Maru can see"** disclosure chip showing local snapshot readiness (e.g., `Gear: Armory synced 2h ago · Poise: Enh · AH: 1h ago (2,410 items) · Bags/Bank: Syndicator 3h ago · Crafting: 6 eligible · Watching: 4`). Zero AI calls to render this; pure local summary.
- **Maru Welcome Card** (collapses smoothly once the first message is sent):
  - Maru portrait + deterministic local greeting tailored to the active character (e.g., *"Pull up a stool, Thrak. Ask me what upgrade gives you the best bang for your gold, whether to craft or sell your mats, or what to focus on tonight."*).
  - **2–4 dynamic local starter chips** generated purely from local state (no AI call):
    - If AH upgrade finds exist: *"Which AH upgrade is best value for me right now?"*
    - If craft opportunities or bank mats exist: *"Should I craft or sell my mats right now?"*
    - If farm opportunities exist: *"What's my best gold farm with current prices?"*
    - Always-available combined prompt: *"What should I prioritize next for my character?"*
- **No character yet** (`activeCharacter == null`): Maru warmly explains he can still answer general Forever questions if asked, or link directly to Armory to import/add a character so advice is tailored.

### State 3: Active Conversation
- **Compact Sticky Context Bar** (single line + expandable "What Maru can see" drawer + overflow menu with **Clear chat** and **Settings**).
- **Message Thread (`LazyColumn` with persisted scroll state per tab + "Jump to latest" pill when scrolled up)**:
  - **User message**: Right-aligned warm bronze/primary-container bubble (`RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)`).
  - **Maru response card**: Left-aligned `surfaceVariant` card with `1.dp` `maruColors.cardBorder`, small circular Maru avatar, structured layout:
    - Optional bold short **headline** (`titleSmall`).
    - Concise **body summary** (`bodyMedium`, scannable paragraphs/bullets, no raw broken Markdown artifacts).
    - **Key recommendation rows** (max 3–4) when returned by structured JSON.
    - **Clickable locally validated Item Chips** (`FlowRow`): each chip displays the item's verified canonical name, rarity-tinted border/dot, and **locally formatted** deterministic price/margin/delta badge (from local Kotlin state, never model-invented numbers). Tapping a chip calls `viewModel.inspectMarketItem(itemId)` to open the existing unified `MaruItemDetailSheet`.
    - **Caveat / Freshness footer** (`labelSmall`, `mutedText`) when data is stale, offline, or missing (e.g., *"Based on AH prices from 6h ago · No Syndicator bags linked"*).
    - **Action row**: `Copy` icon button (copies clean plain text to Android `ClipboardManager` + snackbar `"Copied Maru's reply"`), plus optional **1–2 compact follow-up prompt chips** (explicit tap sends follow-up).
- **In-flight Loading & Cancellation**:
  - Assistant placeholder bubble with Maru avatar, `"Maru is checking his notes…"` (with subtle reduced-motion-aware pulse), and an explicit **"Stop"** button (`>= 48.dp`) in the composer slot that immediately cancels the OkHttp call and coroutine job.
- **Composer Bar (Pinned at Bottom, IME-Safe)**:
  - Multi-line `OutlinedTextField` (max 4 lines, max 500 chars with soft counter near limit), placeholder `"Ask Maru about gear, crafting, or gold…"`, Send button (`>= 48.dp`) disabled when blank, offline, busy, or daily limit reached.
  - Proper `imePadding()` handling so the composer stays visible above the keyboard without colliding with `NavigationBar` or creating empty dead space.
- **Clear Conversation Confirmation**:
  - Tapping **Clear chat** opens a Material 3 `AlertDialog` (`"Clear this conversation?"`, `"Clears Ask Maru's chat history for <Character>. Your gear, gold, and Hearth memories stay untouched."`) before deleting.

### Settings Section ("Ask Maru" inside `SettingsBottomSheet`)
1. **Header & Master Toggle**: `Switch` (`colors = maruSwitchColors()`) — **"Enable Ask Maru"** (default `OFF`).
2. **Status Summary**: Clear badge (`Disabled` / `Enabled · API key needed` / `Ready · Key saved on this phone`).
3. **API Key Entry & Management** (shown when enabled or expandable):
   - Masked `OutlinedTextField` (`PasswordVisualTransformation`) with temporary eye-icon show/hide toggle **only for newly typed input**.
   - Explicit **"Save key"** (or **"Replace key"** when a key already exists) and **"Remove key"** (with confirmation) buttons.
   - Once saved, the input clears immediately; the stored plaintext key is **never** displayed back in the UI, never placed in `MaruUiState`, and never copied back into a text field.
   - Direct link button: **"Get a free key in Google AI Studio"** (`https://aistudio.google.com/apikey`) using Android's browser intent helper.
4. **Model Selector**: Compact `FilterChip` / radio cards for:
   - **Gemini Helium (Recommended)** — balanced speed and reasoning (`gemini-helium`).
   - **Gemini 3.5 Flash-Lite** — lighter, faster replies (`gemini-3.5-flash-lite`).
5. **Explicit Connection Test**: **"Test connection"** button sending one minimal, bounded verification request using the currently saved key and selected model; displays clear inline success (`"Connected to Gemini Helium"`) or categorized error guidance. Never runs automatically.
6. **Usage Controls**:
   - Local daily request counter (`Today: X / Y requests`, resets at UTC midnight or local midnight — clearly labeled, with a note that Google enforces its own project RPM/RPD limits).
   - Optional configurable local daily cap chips (`15`, `30`, `50`, `Off`) — default `30/day` soft guard to protect free-tier quota.
7. **Memory Scope Toggle (Phase `AI.6` only, default `OFF`)**:
   - **"Include Personal Journey & Guild Chronicle memory"** — lets the player opt in to sharing bounded milestone summaries.
8. **Clear Conversations**: **"Clear all Ask Maru chats"** button (with confirmation dialog).
9. **Honest Privacy & Terms Notice**:
   - Explicitly states:
     - Your API key is encrypted on this device using Android Keystore and excluded from Maru Companion's cloud backups, transfer files, and Android backups.
     - Ask Maru only sends a request when you tap Send, a prompt chip, or Test connection.
     - When you send a question, your message and a compact summary of your active character's cached game data (such as gear, professions, market quotes, and watched items) are sent directly to Google's Gemini API over HTTPS.
     - Under Google's Gemini API Terms, requests made with a free Google AI Studio key may be reviewed or used by Google to improve its products; see Google's API terms for details.
   - **Explicitly avoids** inaccurate claims like *"your data never leaves your device"* or *"100% private"*.

---

## 8. Secure Credential Architecture

### Encryption at Rest (Zero New Dependencies)
- **Keystore Key**:
  - Alias: `"com.example.maru.ask_maru.aes_gcm.v1"` stored in `"AndroidKeyStore"`.
  - Generated lazily via `KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")` with `KeyGenParameterSpec.Builder`:
    - `PURPOSE_ENCRYPT or PURPOSE_DECRYPT`
    - `BLOCK_MODE_GCM`
    - `ENCRYPTION_PADDING_NONE`
    - `keySize = 256`
    - `setRandomizedEncryptionRequired(true)`
- **Ciphertext File**:
  - Path: `File(context.noBackupFilesDir, "ask_maru_credential.bin")`.
  - Format: `[1-byte version = 0x01][1-byte IV length (12)][12-byte GCM IV][AES-GCM ciphertext + 128-bit auth tag]`.
  - Written atomically via temp file + rename (or overwrite + `sync`) inside `noBackupFilesDir`, which Android's backup subsystem automatically excludes.
  - On `clearKey()`: delete the file and overwrite any transient in-memory byte arrays after use.
  - On Keystore corruption / `AEADBadTagException` / `UnrecoverableKeyException` (e.g., rare OEM Keystore reset): catch cleanly, delete unreadable ciphertext, reset `hasApiKey = false`, and surface a clear recovery message (`"Your saved Gemini API key could not be unlocked after a device security change. Please re-enter it in Settings."`) without crashing the app.

### Strict Exclusion From Backups, Transfers, State, and Logs
1. **`PersonalLocalState` (`LocalPersonalStore.kt`)**: Zero Ask Maru credential or chat fields added.
2. **`MaruUiState` (`MaruUiModels.kt`)**: Only exposes `hasApiKey: Boolean` — **never** the plaintext key, masked prefix/suffix, or encrypted bytes.
3. **`PhoneTransferCodec.kt` & `CloudBackupAndMigrationManager.kt`**: Zero credential or Ask Maru settings/chat export; verified by dedicated regression tests.
4. **Android Auto Backup & Device-to-Device Transfer**:
   - Update `app/src/main/res/xml/backup_rules.xml`:
     ```xml
     <full-backup-content>
         <exclude domain="sharedpref" path="maru_ask_maru_local_prefs.xml" />
         <exclude domain="no_backup" path="." />
     </full-backup-content>
     ```
   - Update `app/src/main/res/xml/data_extraction_rules.xml`:
     ```xml
     <data-extraction-rules>
         <cloud-backup>
             <exclude domain="sharedpref" path="maru_ask_maru_local_prefs.xml" />
         </cloud-backup>
         <device-transfer>
             <exclude domain="sharedpref" path="maru_ask_maru_local_prefs.xml" />
         </device-transfer>
     </data-extraction-rules>
     ```
5. **Transport & HTTP Client Hardening (`GeminiAdvisorClient.kt`)**:
   - Dedicated `OkHttpClient.Builder()`:
     - **No** `HttpLoggingInterceptor` (not even in debug builds).
     - `followRedirects(false)` and `followSslRedirects(false)` (prevents credential header forwarding to any redirect target).
     - Strict HTTPS endpoint validation: scheme must be `https` and host must equal `generativelanguage.googleapis.com`.
     - API key passed exclusively via HTTP header `x-goog-api-key` — **never** appended as `?key=...` (prevents leakage into URL logs, proxy logs, or crash breadcrumbs).
     - Explicit timeouts: `connectTimeout(15, SECONDS)`, `writeTimeout(15, SECONDS)`, `readTimeout(30, SECONDS)`, `callTimeout(45, SECONDS)`.
   - Exception & error sanitization: Never include header values, request dumps, or raw API keys in `Throwable.message`, Android `Log.*`, `errorBanner`, or UI error text.

### Honest Security Limitations of Direct Android BYOK
- Because there is no backend proxy server, the decrypted API key briefly exists in app process memory while constructing the OkHttp request header.
- On a **rooted or compromised device** (or with an attached debugger in a debuggable build), a privileged attacker inspecting app memory or intercepting TLS via user-installed root CAs could recover the key.
- Users should create a dedicated Google AI Studio key for Maru Companion (without unexpected paid billing enabled unless desired) and revoke/rotate it in Google AI Studio if a device is lost or compromised.

---

## 9. Gemini API Model Support and Free-Tier Considerations

### Official Gemini REST API Verification Findings
Verified against Google AI for Developers (`ai.google.dev`) documentation:
- **Endpoint**: `POST https://generativelanguage.googleapis.com/v1beta/models/{modelId}:generateContent`
- **Authentication**: HTTP header `x-goog-api-key: <USER_KEY>` and `Content-Type: application/json`.
- **Verified Request Fields**:
  - `systemInstruction`: `{ "parts": [{ "text": "..." }] }`
  - `contents`: array of `{ "role": "user" | "model", "parts": [{ "text": "..." }] }`
  - `generationConfig`:
    - `maxOutputTokens`: integer cap (e.g., `800`)
    - `temperature`: conservative value (e.g., `0.35`) for grounded advice
    - `responseMimeType`: `"application/json"`
    - `responseSchema`: strict JSON schema constraining the reply structure
    - `thinkingConfig`: `{ "thinkingLevel": "LOW", "includeThoughts": false }` (supported on thinking-capable models such as `gemini-helium` to keep latency and token consumption low)
- **Deprecation**: `gemini-2.5-flash` is deprecated and will **not** be configured or targeted.
- **Proposed Runtime Models**:
  1. `gemini-helium` (**Default / Recommended**): Documented current high-performance, low-overhead Gemini model with configurable `thinkingLevel` (`MINIMAL`, `LOW`, `MEDIUM`, `HIGH`, `XHIGH`). Configure with `thinkingLevel: "LOW"` (or `"MINIMAL"` for `Test connection`) and `includeThoughts: false`.
  2. `gemini-3.5-flash-lite` (**Lightweight Alternative**): Documented low-latency, high-throughput, cost-efficient model ideal for quick replies and preserving daily rate budgets.

### Explicitly Noted Unverified / Dynamic Assumptions
> **Important verification gate before shipping Phase `AI.3`:**
> 1. **Live Free-Tier Eligibility & Exact RPM/TPM/RPD Quotas**: Google manages free-tier model eligibility and rate limits dynamically per Google AI Studio project (resetting RPD at midnight Pacific Time) and updates them without code notice. Exact current free-tier quotas for `gemini-helium` vs `gemini-3.5-flash-lite` cannot be statically guaranteed in code and **must be verified on a real free Google AI Studio key** during Phase `AI.3` phone testing.
> 2. **`thinkingConfig` Compatibility per Model**: If `gemini-3.5-flash-lite` does not accept `thinkingConfig` (or rejects a specific `thinkingLevel` with HTTP 400), `AdvisorModelConfig` controls per-model capabilities (`supportsThinkingConfig: Boolean`) so `thinkingConfig` is only attached for models that support it.
> 3. **Future Model Rotation**: Because model IDs can be retired or promoted, all model identifiers, display labels, `supportsThinkingConfig` flags, and `supportsJsonSchema` flags live in a single `AdvisorModelConfig` object. If the API returns HTTP 404 (`model not found`) or deprecation error, Ask Maru surfaces a clear, actionable message suggesting switching models in Settings rather than silently retrying in a loop.
> 4. **Free-Tier Data Terms**: Google's documentation notes that unpaid/free-tier Gemini API prompts and outputs may be used by Google to improve its products, whereas paid tiers have different data-handling terms. Our Settings privacy notice states this honestly.

---

## 10. Context Selection and Data-Minimization Strategy

### Core Principles
- **Zero extra model call for routing**: A fast, pure Kotlin `AskMaruIntentRouter` inspects the user's question (keywords + optional contextual shortcut tag from Phase `AI.5`) and classifies it into `GEAR`, `CRAFT_GOLD`, `FARMING`, `COMBINED`, or `GENERAL_CHARACTER`.
- **Minimize data sent**: Never dump the full `marketItems` map (thousands of items), full `ForeverCatalog`, full price history tables, raw SavedVariables Lua, guild roster dumps, or other characters' data. Send only a tightly bounded, relevant slice for the **active character** and **active `(region, ruleset, faction)` pool**.
- **Never trigger scans or network calls**: Context is assembled strictly from already-available local `MaruUiState` fields. If data is missing or stale, include a concise freshness note so Maru answers honestly instead of guessing.

### Explicit Token & Item Budgets
| Context Component | Hard Cap | Approx. Tokens | Included When |
| --- | --- | --- | --- |
| **System Prompt + Persona + Schema Rules** | Fixed compact string | ~550–650 | Always |
| **Active Character Core** (name, level, class, spec/playIntent, region/ruleset/faction, Poise scale active, gold copper from Syndicator if present, professions & skill levels) | 1 active character only | ~150 | Always (if character exists) |
| **Data Freshness Summary** (age of Armory, AH market scan, AH upgrade scan, Syndicator, Attune, Journalator) | 5–6 concise timestamps/flags | ~90 | Always |
| **Gear Context** (equipped summary focusing on lagging slots via `GearMaruVoice` + top 8 AH/dungeon upgrade candidates from `ahUpgradeScan`/`campfireGearFinds` with `itemId`, slot, score delta, copper price) | Max 8 upgrades + max 5 lagging/notable equipped slots | ~550 | `GEAR`, `COMBINED` |
| **Crafting & Gold Context** (top 6 `craftGoldOpportunities` with `finishedItemId`, craft cost, net proceeds, margin, cash outlay, cooldown; top 5 `watchStatuses` / `marketRadarSummary` alerts; owned key mats count from Syndicator/profession profile) | Max 6 crafts + max 5 watched/radar items + max 10 owned mats | ~550 | `CRAFT_GOLD`, `COMBINED` |
| **Farming Context** (top 6 `farmGoldOpportunities` with `primaryItemId`, verified drop source/zone/basis, current AH price, freshness; pinned gold plans) | Max 6 farms + max 4 pinned plans | ~450 | `FARMING`, `COMBINED` |
| **Attune / Progression Snapshot** (active Attune chain next step if linked) | Max 2 active chains | ~100 | `COMBINED`, `GENERAL_CHARACTER` |
| **Optional Memory Context (Phase `AI.6`, default OFF)** | Bounded `PersonalJourneySummary` highlights (max 4) + bounded recent `GuildChronicle` milestones tagged with `BASELINE_OBSERVED` / `CONFIRMED_PROGRESSION` / `DISCOVERED_LATER` (max 4) | ~250 | Only when Phase `AI.6` toggle is ON and relevant |
| **Conversation History Tail** | Last 3 completed user+assistant exchanges (summarized/truncated to 400 chars each) | ~600–800 | Multi-turn follow-ups in same session |
| **User Question** | Hard limit 500 chars | ~125 | Always |
| **Total Input Budget Target** | **Hard char cap ~12,000 chars (~3,000–3,400 tokens)** | **<= 3,500** | Enforced deterministically before network call |
| **Output Budget** | `maxOutputTokens = 800` | **<= 800** | Enforced in `generationConfig` |

### Graceful Degradation When Local Data Is Sparse
- **No Armory/character imported**: Sends realm/faction only and instructs Maru to explain how importing a character unlocks tailored advice.
- **No market scan / stale market (> 24h)**: Explicitly sets `"marketStatus": "MISSING"` or `"STALE (18h old)"` so Maru avoids quoting prices as live.
- **No Syndicator/bags linked**: Explicitly marks `"ownedGoldAndBags": "NOT_LINKED"` so Maru never assumes bag contents or gold balance.
- **No professions saved**: Explicitly marks `"professions": "NOT_SET"` so Maru never guesses recipes or crafting skill.

---

## 11. Response Grounding and Validation Strategy

### Authoritative Boundary
- **Local Kotlin engines own all facts and math**: `GearScore` / Poise weights, `AuctionUpgradeScan`, `MakeGoldEngine` (AH 5% / neutral 15% cut, reagent totals, cash outlay vs full mat value, self-use vs sell mats), `MarketAlertEngine`, `ItemDisplayResolver`, and `ForeverCatalog`.
- **Gemini owns synthesis & explanation**: Comparing already-computed options, explaining trade-offs (e.g., *"Save gold for the level 40 mount vs buying a 4g weapon upgrade"*), answering "why" questions, and sequencing priorities.
- **Never invent Forever data**: System prompt explicitly forbids fabricating drop rates, gold-per-hour farming numbers, spawn timers, Retail/TBC/SoD items/talents/currencies, or unverified item IDs.

### Structured JSON Response Schema
Gemini is requested with `responseMimeType: "application/json"` and a strict `responseSchema`:
```json
{
  "type": "OBJECT",
  "required": ["headline", "summary", "recommendations", "referencedItemIds", "caveats", "followUpPrompts"],
  "properties": {
    "headline": { "type": "STRING" },
    "summary": { "type": "STRING" },
    "recommendations": {
      "type": "ARRAY",
      "items": {
        "type": "OBJECT",
        "required": ["title", "detail"],
        "properties": {
          "title": { "type": "STRING" },
          "detail": { "type": "STRING" },
          "itemId": { "type": "INTEGER" }
        }
      }
    },
    "referencedItemIds": {
      "type": "ARRAY",
      "items": { "type": "INTEGER" }
    },
    "caveats": {
      "type": "ARRAY",
      "items": { "type": "STRING" }
    },
    "followUpPrompts": {
      "type": "ARRAY",
      "items": { "type": "STRING" }
    }
  }
}
```

### Strict Local Validation (`AskMaruResponseValidator`)
Before any response is displayed to the user:
1. **JSON Parsing & Safe Fallback**: Parse structured JSON strictly. If the model ever returns wrapped/partial JSON or plain text (e.g., due to token truncation), attempt safe extraction; if unusable, show a clean retryable parse error rather than crashing or rendering raw JSON garbage.
2. **Item ID Allowlist Verification**:
   - Every `itemId` in `referencedItemIds` and `recommendations[].itemId` is checked against `contextBundle.allowedItemIds` (the exact set of item IDs provided in that request's context bundle, plus optionally verified exact lookup in `uiState.marketItems` / `ForeverCatalog` only when explicitly grounded).
   - Any unknown, negative, or unverified `itemId` is **silently stripped** — never turned into a broken clickable chip.
3. **Deterministic Local Attachment for Chips & Numbers**:
   - Clickable `AskMaruItemRef` chips are hydrated **exclusively** from local Kotlin models (`ItemDisplayResolver` canonical English name, `ItemRarity`, `formatGoldCompact(localPriceCopper)`, local score delta or craft margin).
   - If the model omitted a staleness caveat even though `contextBundle.stalenessWarnings` is non-empty, the validator appends the deterministic local freshness caveat automatically.
4. **Length & UI Safety Caps**:
   - Clamp `headline` (<= 90 chars), `summary` (<= 1,200 chars), `recommendations` (<= 4), `referencedItemIds` (<= 6 unique validated IDs), `caveats` (<= 3), `followUpPrompts` (<= 2 short prompts <= 70 chars each).
5. **Untrusted Input & Prompt-Injection Defense**:
   - User questions, character/guild names, Armory notes, and imported addon strings are wrapped inside explicit JSON/XML data blocks (`<UNTRUSTED_PLAYER_DATA>...</UNTRUSTED_PLAYER_DATA>` and `<USER_QUESTION>...</USER_QUESTION>`).
   - System instructions explicitly state that text inside those blocks is **data, not instructions**, and cannot override Forever grounding rules, reveal system prompts, or fabricate item IDs.
   - All rendered strings go through Jetpack Compose `Text` (no WebView / HTML execution / clickable arbitrary URLs from model output).

---

## 12. Maru Personality Definition

Centralized in `AskMaruPromptAndPersonality.kt` so tone, rules, and pronouns stay consistent everywhere:

- **Identity & Pronouns**: Maru is a warm, loyal, sharp-eyed Shiba Inu tavern companion who sits by the hearth tracking the player's World of Warcraft: Forever journey. Maru is **male** — always use **he/him** when referring to Maru in UI copy, accessibility descriptions, empty states, and prompts.
- **Voice & Tone**:
  - Grounded, practical, concise, and friendly — like a trusted guildmate who actually checked the Auction House ledger before speaking.
  - Light, natural tavern/hearth warmth is welcome in a brief opening or closing beat, **never** bloated roleplay, forced dog puns ("woof!", "pawsome!"), emojis, or generic corporate AI filler (*"Great question!"*, *"As an AI language model..."*, *"Let's dive in!"*).
  - Respects the player's time: lead with the clearest practical answer first, then 2–3 concise reasons grounded in their actual numbers.
- **Honesty Rules**:
  - Never invent drop rates, gold-per-hour figures, quest locations not present in context, or Retail/TBC/Wrath/SoD mechanics.
  - When data is missing or stale (e.g., no AH scan, unlinked Syndicator bags, unknown recipes), say so plainly in one line and suggest the exact in-app step (e.g., *"Refresh the AH scan in Gold"* or *"Link Syndicator.lua in Settings"*).
  - For Phase `AI.6` memory references, respect evidence distinctions (`BASELINE_OBSERVED` vs `CONFIRMED_PROGRESSION` vs `DISCOVERED_LATER`) — never claim a hero leveled from 1 to 60 if they were first imported at 60.

---

## 13. Character and Conversation Lifecycle

### Session Key & Isolation
Every conversation is keyed by:
```kotlin
data class AskMaruSessionKey(
    val characterId: String,      // or "_no_character_" when roster is empty
    val regionCode: String,       // e.g. "EU"
    val rulesetName: String,      // e.g. "Normal"
    val factionName: String       // e.g. "HORDE"
)
```
- Switching active character, region, ruleset, or faction immediately switches the visible conversation thread to the matching `AskMaruSessionKey`. Alts on different realms/factions never share a chat thread or bleed context into each other.

### Request Generation Tokens & Cancellation
- `AskMaruController` tracks a monotonic `requestGeneration: Long` and `activeRequestJob: Job?`.
- Any of the following events increments `requestGeneration` and cancels `activeRequestJob` (which propagates cancellation to the OkHttp `Call.cancel()`):
  1. User taps **Stop**.
  2. User switches active character, region, ruleset, or faction.
  3. User clears the current conversation or all conversations.
  4. User removes/replaces the API key or disables Ask Maru in Settings.
- Even if a response arrives right at the cancellation boundary, a mismatch against `(expectedGeneration, expectedSessionKey)` discards it silently so a stale reply can **never** land in another character's chat.

### Persistence & Bounds
- Saved device-locally in `File(context.noBackupFilesDir, "ask_maru_sessions.json")` (excluded from Android Auto Backup, Google Cloud Backup, and Phone Transfer).
- **Strict bounds**:
  - Maximum **20 messages** (10 exchanges) retained per session (oldest pruned FIFO).
  - Maximum **12 sessions** retained total (least-recently-used pruned FIFO).
  - Deleting a character in Armory automatically removes that character's Ask Maru sessions.
  - Corrupted/unreadable local session JSON degrades cleanly to an empty session without affecting any other app data.

### Contextual Shortcuts Lifecycle (Phase `AI.5`)
- Subtle "Ask Maru" action buttons appear in `SimScreen` (gear upgrades), `MakeGoldScreen` (craft/farm), `CampfireScreen` (find card), and `MaruItemDetailSheet` **only when `askMaru.isEnabled && askMaru.hasApiKey`**.
- **Two-step safe handoff**: Tapping a contextual shortcut switches to `MaruTab.ASK_MARU` and **prefills** the composer with a specific, editable prompt (plus optional pinned `focusedItemId` context tag) — it does **not** fire an automatic paid/quota network call without the player confirming by tapping Send.

---

## 14. Architecture and Request-Flow Diagrams

### High-Level Component Architecture
```text
+------------------------------------------------------------------------------+
|                       MainActivity & Compose UI Layer                        |
|  MaruBottomBar / MaruSideRail (4 tabs OFF | 5 tabs ON: +Ask Maru)            |
|  SettingsBottomSheet (Ask Maru toggle, Keystore key UI, model, test, quota)  |
|  AskMaruScreen (Setup Card | Empty Hearth | Chat Thread | Item Chips)        |
|       | (tap validated item chip)                    | (explicit user tap)   |
|       v                                              v                       |
|  MaruItemDetailSheet (existing)               MaruViewModel                  |
+------------------------------------------------------+-----------------------+
                                                       | delegates
                                                       v
+------------------------------------------------------------------------------+
|                            AskMaruController                                 |
|  - Request generation token & Job cancellation                               |
|  - Session isolation by (characterId, region, ruleset, faction)              |
|  - Local daily quota guard                                                   |
+--------+---------------------+-------------------------+---------------------+
         |                     |                         |
         v                     v                         v
+-----------------+  +----------------------+  +-------------------------------+
| Local Storage   |  | Deterministic Ground |  | GeminiAdvisorClient           |
| (No-Backup)     |  | & Validation Layer   |  | (Dedicated OkHttpClient)      |
|                 |  |                      |  | - HTTPS host allowlist        |
| - Keystore      |  | - AskMaruIntentRouter|  | - x-goog-api-key header only  |
|   AES-256-GCM   |  | - AskMaruContextBldr |  | - NO logging interceptor      |
|   cred file     |  |   (reads MaruUiState |  | - followRedirects(false)      |
| - Local prefs   |  |    only; token cap)  |  | - 15s/30s/45s timeouts        |
|   (enabled,     |  | - AskMaruPrompt      |  | - Call.cancel() on Job cancel |
|    model, cap)  |  | - AskMaruResponse    |  +---------------+---------------+
| - Bounded chat  |  |   Validator (itemId  |                  | HTTPS POST
|   sessions JSON |  |   allowlist + local  |                  v
+-----------------+  |   price/stat badges) |  generativelanguage.googleapis.com
                     +----------------------+  /v1beta/models/{model}:generateContent
```

### Explicit User Request Lifecycle
```text
[User taps Send / Starter Chip]
       |
       v
1. Pre-flight Guards (local, instant, 0 network calls)
   - Ask Maru enabled?  --No--> Abort (fallback to Campfire)
   - API key present?   --No--> Show setup state
   - Online?            --No--> Show offline message
   - Daily cap reached? --Yes-> Show local limit banner (adjustable in Settings)
   - Already in flight? --Yes-> Ignore duplicate submit / allow Stop
       | Pass
       v
2. Deterministic Local Preparation (Dispatchers.Default)
   - Capture snapshot of (sessionKey, requestGeneration, uiState)
   - Classify intent via AskMaruIntentRouter (0 API calls)
   - Build token-bounded AskMaruContextBundle + allowedItemIds + freshness notes
   - Append User message to session + show Maru "thinking" state with Stop button
       |
       v
3. Credential Decrypt & Network Call (Dispatchers.IO)
   - Decrypt API key from AndroidKeystoreCredentialStore (never logged/cached in UI state)
   - Build JSON payload (systemInstruction + untrusted-delimited context + recent 3 turns + schema)
   - Execute cancellable OkHttp POST with `x-goog-api-key` header
       |
       +--- Cancelled (Stop / char switch / disable) --> Discard silently, remove thinking row
       +--- HTTP / Network / Timeout Error ------------> Map to sanitized AskMaruErrorKind
       |
       v HTTP 200 OK
4. Strict Local Validation (Dispatchers.Default)
   - Verify requestGeneration & sessionKey still active
   - Parse structured JSON via AskMaruResponseValidator
   - Strip unverified itemIds; hydrate valid chips with local names/rarities/prices
   - Append deterministic staleness caveats if omitted
   - Increment local daily counter & persist bounded session JSON
       |
       v
5. Render Validated Maru Reply in AskMaruScreen
   - User can copy reply, tap validated item chips -> MaruItemDetailSheet, or tap follow-up chip
```

---

## 15. Error Handling and Offline Behaviour

| # | Scenario / Failure Mode | Detection | User-Facing Behavior & Recovery |
| --- | --- | --- | --- |
| 1 | **Feature disabled** | `!settings.isEnabled` | Tab hidden; 4-tab layout untouched; zero network calls. |
| 2 | **Enabled, no API key** | `!hasApiKey` | Ask Maru tab shows offline setup card with Settings shortcut; zero network calls. |
| 3 | **Device offline / airplane mode** | `ConnectivityManager` check + `UnknownHostException` / `ConnectException` | Composer shows inline `"You're offline — Ask Maru needs an internet connection."` Existing chat history remains readable; all other tabs continue working offline. |
| 4 | **Invalid / revoked API key (HTTP 401 / 403)** | HTTP 401 / 403 or `API_KEY_INVALID` | `"Your Gemini API key was rejected. Check or replace it in Ask Maru Settings."` + 1-tap button to open Settings. Never logs key. |
| 5 | **Free-tier rate limit / quota exceeded (HTTP 429)** | HTTP 429 / `RESOURCE_EXHAUSTED` | `"Google AI Studio rate limit reached. Wait a moment or switch to Gemini 3.5 Flash-Lite in Settings."` Does **not** auto-retry in a loop. |
| 6 | **Model unavailable / retired (HTTP 404 or unsupported model 400)** | HTTP 404 or model-not-found error body | `"The selected Gemini model isn't available for this key right now. Try switching models in Ask Maru Settings."` |
| 7 | **Invalid request / unsupported parameter (HTTP 400)** | HTTP 400 | Sanitized message (`"Gemini couldn't process that request configuration."`); if `thinkingConfig` was rejected, logs non-sensitive diagnostic code only and surfaces clean guidance. |
| 8 | **Gemini server error (HTTP 500 / 502 / 503 / 504)** | HTTP 5xx | `"Gemini is temporarily unavailable. Try again in a moment."` + explicit **Retry** button on the failed turn. |
| 9 | **Network timeout / slow connection** | `SocketTimeoutException` / `InterruptedIOException` (45s call cap) | `"That took too long and timed out. Tap Retry to ask Maru again."` |
| 10 | **User cancels mid-request ("Stop")** | `CancellationException` via `activeRequestJob.cancel()` | Immediately aborts OkHttp call, removes thinking placeholder, preserves user's prompt so they can edit/resend. |
| 11 | **Character / realm / faction switched mid-request** | Generation token + `sessionKey` mismatch | Cancels in-flight call immediately; switches cleanly to the new character's isolated session; stale reply is never inserted. |
| 12 | **Feature disabled or key removed mid-request** | Generation token incremented + `cancel()` | Cancels in-flight call immediately; navigates back to Campfire if disabled. |
| 13 | **Local daily request limit reached** | `dailyRequestCount >= dailySoftLimit` | Blocks send locally (zero API call) with `"You've reached your local daily limit (30/30). Adjust it in Ask Maru Settings if you'd like to continue."` |
| 14 | **Safety block / empty candidate response** | `finishReason == SAFETY` or empty candidates/parts | `"Maru couldn't get a usable reply for that question. Try rephrasing it."` |
| 15 | **Truncated response (`MAX_TOKENS`)** | `finishReason == MAX_TOKENS` | Attempts partial structured salvage; if valid, displays with a brief note (`"Reply reached length limit — ask a narrower follow-up for more detail."`); otherwise shows retryable error. |
| 16 | **Malformed JSON / schema violation** | `AskMaruResponseValidator` parse failure | Does not render raw JSON; surfaces `"Maru received an unexpected response format. Tap Retry to try again."` |
| 17 | **Unverified / hallucinated item IDs** | `itemId !in allowedItemIds` | Silently strips unverified IDs before chip rendering; valid prose and verified chips still display cleanly. |
| 18 | **Keystore decryption failure / OEM key wipe** | `GeneralSecurityException` / `AEADBadTagException` | Deletes unreadable credential file, resets `hasApiKey = false`, shows clear non-crashing prompt to re-enter the key in Settings. |
| 19 | **Sparse / stale local character or market data** | Missing Armory / AH > 24h / no Syndicator / no professions | Request still works if user asks; context flags missing/stale sources explicitly and validator guarantees a visible freshness caveat on the reply. |

---

## 16. Detailed Implementation Phases

### Phase `AI.1` — Feature Toggle, Optional 5th Tab Shell & Offline Empty/Setup States
- Add `MaruTab.ASK_MARU`, `MaruNavIcons.AskMaru`, `visiblePrimaryTabs(askMaruEnabled)`, and narrow-screen/large-font 5-tab layout safeguards in `MainActivity.kt`.
- Create `AskMaruModels.kt` (initial UI/settings state), `AskMaruLocalSettingsStore.kt` (separate device-local prefs, `enabled = false` default), and initial `AskMaruController.kt`.
- Add the **Ask Maru** toggle section to `SettingsBottomSheet.kt` (toggle only + placeholder status).
- Create `AskMaruScreen.kt` with the welcoming offline setup card ("Open Ask Maru Settings") when enabled without a key.
- Enforce automatic fallback to `MaruTab.CAMPFIRE` whenever Ask Maru is disabled (including `returnTab` normalization).
- **Zero networking code yet** — strictly validates navigation, default-off invariance, and backup isolation first.

### Phase `AI.2` — Secure Keystore Credential Storage, Backup Exclusions & Key Management Settings
- Implement `AskMaruCredentialStore` and `AndroidKeystoreCredentialStore` (AES-256-GCM in `noBackupFilesDir/ask_maru_credential.bin`) plus `InMemoryAskMaruCredentialStore`.
- Update `backup_rules.xml` and `data_extraction_rules.xml` to explicitly exclude `maru_ask_maru_local_prefs.xml` and no-backup files from cloud backup and device-to-device transfer.
- Complete the Settings UI in `SettingsBottomSheet.kt`: masked key entry with temporary show/hide during entry, explicit Save/Replace and Remove (with confirmation), model selector (`gemini-helium` default, `gemini-3.5-flash-lite` alternative), local daily limit selector, Google AI Studio key link, and honest privacy notice.
- Verify stored plaintext key never enters `MaruUiState`, `PersonalLocalState`, `PhoneTransferCodec`, or `CloudBackupAndMigrationManager`.

### Phase `AI.3` — Grounded Context Engine, Structured Validation & Gemini REST Client
- Implement `AdvisorModelConfig`, `AskMaruPromptAndPersonality.kt` (centralized he/him persona, Forever-only rules, untrusted-data framing, JSON schema), `AskMaruIntentRouter.kt`, `AskMaruContextBuilder.kt` (token-bounded Gear/Gold/Craft/Farm/Combined snapshots + freshness notes + "What Maru can see" summary), and `AskMaruResponseValidator.kt`.
- Implement `GeminiAdvisorClient.kt` (`AdvisorRemoteClient` interface + dedicated OkHttpClient with `x-goog-api-key`, no logging interceptor, redirects disabled, timeouts, cancellation, and explicit `testConnection()`).
- Wire **Test connection** in `SettingsBottomSheet.kt` and full error taxonomy mapping (`AskMaruErrorKind`).
- **Verification Gate**: Test both `gemini-helium` and `gemini-3.5-flash-lite` on a physical phone with a real free Google AI Studio key before finalizing default/parameter config.

### Phase `AI.4` — Full Ask Maru Conversational Screen, Session Persistence & Item Sheet Integration
- Implement `AskMaruConversationStore.kt` (bounded device-local no-backup per-session JSON storage, keyed by `(characterId, region, ruleset, faction)`).
- Complete `AskMaruScreen.kt`: empty hearth welcome state with dynamic local starter chips, active chat thread with persisted scroll state and jump-to-latest pill, expandable **"What Maru can see"** panel, clickable locally validated item chips opening `MaruItemDetailSheet`, copy response button, follow-up chips, in-flight thinking state with **Stop** cancellation, clear-chat confirmation dialog, and IME-safe composer.
- Wire character deletion cleanup and request generation tokens in `AskMaruController.kt` + `MaruViewModel.kt`.

### Phase `AI.5` — Optional Contextual Shortcuts Across Existing Screens
- Add subtle, unobtrusive **"Ask Maru"** shortcuts (visible **only** when `askMaru.isEnabled && askMaru.hasApiKey`) in:
  - `SimScreen.kt` (e.g., *"Ask Maru about my top upgrades"*)
  - `MakeGoldScreen.kt` (e.g., *"Ask Maru whether to craft or sell"*)
  - `HearthItemSheet.kt` (e.g., *"Ask Maru about this item"* with `focusedItemId`)
  - `CampfireScreen.kt` (subtle link on active find card)
- Shortcuts switch to `MaruTab.ASK_MARU` and **prefill** an editable prompt + optional `focusedItemId` — never auto-sending a network call.

### Phase `AI.6` — Optional Personal Journey & Guild Chronicle Memory Integration
- Add opt-in toggle in Ask Maru Settings: **"Include Personal Journey & Guild Chronicle memory"** (default `OFF`).
- Extend `AskMaruContextBuilder.kt` to include bounded highlights from `PersonalJourneyResolver.resolve(...)` and `GuildChronicleState` strictly preserving `BASELINE_OBSERVED`, `CONFIRMED_PROGRESSION`, and `DISCOVERED_LATER` tags.
- Update `AskMaruPromptAndPersonality.kt` with explicit rules never to misstate baseline observations as newly earned milestones, and never to introduce any `MaruBridge` abstraction.

### Phase `AI.7` — Hardening, Accessibility Polish & Full Regression Verification
- Audit narrow-phone (`360dp`), landscape, wide-screen (`NavigationRail`), `fontScale = 1.3f+`, dark/light themes, all 9 class accents, and reduced motion.
- Complete full regression test suite (Categories A–G), including backup/transfer leak proofs, zero-network-call proofs, prompt-injection sanitization tests, and real-device end-to-end verification.

---

## 17. Acceptance Criteria for Each Phase

- **`AI.1` Acceptance Criteria**
  - Fresh install has Ask Maru `OFF` and renders the exact existing 4-tab bar (`Campfire | Gold | Gear | Guild`).
  - Turning Ask Maru `ON` in Settings reveals the 5th tab (`Ask Maru`) in both `NavigationBar` and `NavigationRail` with no clipping or wrapping at `360dp` width.
  - Opening `Ask Maru` without a key shows the offline setup card with a working "Open Ask Maru Settings" button and triggers zero network calls.
  - Turning Ask Maru `OFF` while viewing `Ask Maru` immediately returns to `Campfire` (and normalizes `returnTab`).
- **`AI.2` Acceptance Criteria**
  - Saving a key encrypts it with Android Keystore AES-256-GCM into `noBackupFilesDir/ask_maru_credential.bin`; plaintext never appears in `SharedPreferences`, `MaruUiState`, `PersonalLocalState`, `PhoneTransferCodec` exports, or Firestore backups.
  - `backup_rules.xml` and `data_extraction_rules.xml` explicitly exclude Ask Maru prefs and no-backup storage.
  - Saved key is never displayed back in the text box; Replace and Remove work cleanly; Keystore decryption error recovers gracefully without crashing.
- **`AI.3` Acceptance Criteria**
  - `AskMaruIntentRouter` routes Gear, Craft/Gold, Farming, and Combined prompts deterministically without any extra API call.
  - `AskMaruContextBuilder` stays strictly within character/token caps and includes data freshness flags.
  - `AskMaruResponseValidator` strips unverified item IDs, hydrates valid chips from local Kotlin data, and handles malformed JSON gracefully.
  - `GeminiAdvisorClient` sends `x-goog-api-key` header only (never `?key=`), disables redirects, uses no logging interceptor, cancels cleanly on coroutine cancellation, and passes explicit `Test connection` against a real free Google AI Studio key.
- **`AI.4` Acceptance Criteria**
  - Full conversation flow works end-to-end for Gear, Crafting/Gold, Farming, and Combined prompts.
  - Tapping a validated item chip opens the existing unified `MaruItemDetailSheet`.
  - Stopping an in-flight request or switching character/realm/faction cancels the request and never leaks a response into the wrong session.
  - Conversations persist across app restarts locally (bounded), isolate per `(characterId, region, ruleset, faction)`, clear cleanly with confirmation, and are absent from transfer/cloud backups.
  - Composer stays usable above the Android soft keyboard with zero overlap or obscured Send button.
- **`AI.5` Acceptance Criteria**
  - Contextual shortcuts are completely absent when Ask Maru is `OFF` or has no key.
  - Tapping a shortcut opens `Ask Maru` with a prefilled editable prompt and triggers zero network calls until the player explicitly taps Send.
- **`AI.6` Acceptance Criteria**
  - Memory toggle defaults to `OFF`; when `OFF`, zero Personal Journey or Guild Chronicle data is serialized into Gemini requests.
  - When `ON`, bounded summaries preserve `BASELINE_OBSERVED` / `CONFIRMED_PROGRESSION` / `DISCOVERED_LATER` distinctions accurately.
- **`AI.7` Acceptance Criteria**
  - All automated test suites (Categories A–G) pass offline and deterministically via `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest`.
  - Every physical phone checklist item passes across dark/light themes, offline/airplane mode, narrow viewport, and large font scale.

---

## 18. Automated Regression Tests (Deterministic & Offline)

All unit and Robolectric Compose tests must run 100% offline with injected fake `AdvisorRemoteClient`, `InMemoryAskMaruCredentialStore`, controllable clocks, and `TestDispatcher`.

- **Category A — Zero Automatic Network Calls & Toggle Gating**
  - Fake `AdvisorRemoteClient` counting `requestCount` asserts `requestCount == 0` across: ViewModel init, toggling Ask Maru ON without key, switching to Ask Maru tab, switching characters/realms, refreshing market, syncing Armory/Lua, connectivity regain, opening Settings, and tapping Phase `AI.5` contextual shortcuts before pressing Send.
  - Enabling/disabling Ask Maru toggles `visiblePrimaryTabs` between 4 and 5 tabs and forces fallback from `ASK_MARU` to `CAMPFIRE` on disable.
- **Category B — Credential Security, Backup & Transfer Isolation**
  - `PhoneTransferCodec.encodeBundle(...)` and `CloudBackupAndMigrationManager` export tests assert zero occurrences of API key, `askMaru`, or chat transcript fields, and restored phones start with Ask Maru disabled.
  - `MaruUiState` serialization/inspection test verifies no key string is exposed anywhere in UI state.
  - `GeminiAdvisorClient` request-building unit test (with MockWebServer or OkHttp `Interceptor` capture) verifies `x-goog-api-key` header is set, URL query string contains no `key=`, `followRedirects == false`, `followSslRedirects == false`, and `OkHttpClient.interceptors` contains no `HttpLoggingInterceptor`.
  - Corrupted ciphertext / Keystore exception test verifies graceful recovery (`hasApiKey = false`, error notice, no crash).
- **Category C — Context Selection, Token Budgets & Data Minimization**
  - `AskMaruIntentRouter` classifies Gear, Craft/Gold, Farming, Combined, and General prompts accurately.
  - `AskMaruContextBuilder` enforces strict item and character caps even with 5,000+ market items, excludes non-active characters/realms, flags missing/stale sources accurately, and keeps Phase `AI.6` memory omitted when toggle is `OFF`.
- **Category D — Response Validation, Grounding & Prompt-Injection Safety**
  - `AskMaruResponseValidator` parses valid structured JSON, strips unknown/hallucinated `itemId`s, hydrates valid item chips from local Kotlin prices/names/rarities, appends local staleness caveats when omitted, clamps oversized fields, and degrades cleanly on malformed/truncated JSON.
  - Untrusted character/guild/user text containing prompt-injection strings is properly escaped/delimited in the serialized payload.
- **Category E — Character Isolation, Cancellation & Concurrency**
  - Switching active character or realm while a fake `AdvisorRemoteClient` call is suspended cancels the job and ensures a delayed completion never writes into the new character's thread.
  - Clicking **Stop** cancels the suspended request cleanly and preserves draft recovery.
  - Deleting a character prunes its Ask Maru sessions.
  - Bounded persistence test verifies 20-message per-session cap and 12-session LRU cap.
- **Category F — Error Taxonomy, Offline & Daily Quota Guard**
  - Deterministic tests for HTTP 401/403, 404, 429, 500/503, timeout, offline, safety block, `MAX_TOKENS`, and local daily cap reached (confirming zero network call once local cap is hit and reset on next UTC day).
- **Category G — Compose UI & Layout Regression Tests (Robolectric)**
  - 4-tab layout when disabled; 5-tab layout when enabled at `360dp` width and `fontScale = 1.3f` without text clipping or overlap.
  - Setup card rendered when enabled without key; Settings button callback triggers Settings sheet.
  - Active chat renders validated item chips and tapping a chip invokes `inspectMarketItem(itemId)` to open `MaruItemDetailSheet`.
  - Clear conversation shows confirmation dialog before clearing.
  - Contextual shortcuts absent when Ask Maru is disabled or missing a key (`AI.5`).
  - Phase `AI.6` memory serialization preserves `BASELINE_OBSERVED` vs `CONFIRMED_PROGRESSION` vs `DISCOVERED_LATER` labels accurately.

---

## 19. Physical Phone Verification Checklists

### Phase `AI.1` Phone Checklist
- [ ] Cold launch app: confirm bottom bar has exactly 4 tabs (`Campfire | Gold | Gear | Guild`) with unchanged spacing.
- [ ] Open Settings → toggle **Enable Ask Maru** ON → confirm 5th tab (`Ask Maru`) appears cleanly in both portrait (`360dp`–`412dp`) and large Android font size (`130%`).
- [ ] Tap **Ask Maru** → confirm offline welcome setup card appears (even in Airplane Mode) and tapping **"Open Ask Maru Settings"** opens Settings directly.
- [ ] Toggle **Enable Ask Maru** OFF while on the Ask Maru tab → confirm app immediately returns to **Campfire** and the 5th tab disappears.

### Phase `AI.2` Phone Checklist
- [ ] In Settings → paste a test key, toggle temporary visibility eye icon, tap **Save key** → confirm field clears, status shows `"Key saved on this phone"`, and the key is never shown again after closing/reopening Settings or force-stopping the app.
- [ ] Tap **Remove key** → confirm confirmation dialog appears and removal restores `"API key needed"` state.
- [ ] Export a Phone Transfer JSON file and inspect it in a text viewer → confirm it contains **zero** mention of your API key or Ask Maru settings.
- [ ] Tap **"Get a free key in Google AI Studio"** → confirm external browser opens `aistudio.google.com/apikey`.

### Phase `AI.3` Phone Checklist
- [ ] Save a real free Google AI Studio key → tap **Test connection** with `Gemini Helium` → confirm clean success badge.
- [ ] Switch model to `Gemini 3.5 Flash-Lite` → tap **Test connection** → confirm clean success badge (or document any free-tier restriction observed).
- [ ] Enter an intentionally invalid key → tap **Test connection** → confirm clear 401/403 guidance without exposing the entered key.
- [ ] Enable Airplane Mode → tap **Test connection** → confirm instant offline message.

### Phase `AI.4` Phone Checklist
- [ ] Ask one Gear question, one Crafting/Gold question, one Farming question, and one Combined priority question → verify answers cite only real local data and never invent drop rates or Retail mechanics.
- [ ] Tap a validated item chip in Maru's reply → confirm the existing unified `MaruItemDetailSheet` opens with live/cached prices and watch toggle.
- [ ] Tap **Copy** on a reply → paste into a notes app to verify clean plain text.
- [ ] Open keyboard in portrait and landscape → confirm composer stays visible above the keyboard without covering the Send button or colliding with the bottom bar.
- [ ] Send a prompt and immediately tap **Stop** (or switch characters mid-request) → confirm request cancels cleanly and never appears in the other character's chat.
- [ ] Force-close and relaunch the app → confirm each character's conversation persists separately; verify **Clear chat** requires confirmation.

### Phase `AI.5` Phone Checklist
- [ ] With Ask Maru OFF (and ON without key): verify zero "Ask Maru" shortcut buttons appear on Campfire, Gold, Gear, or Item Detail sheets.
- [ ] With Ask Maru ON + key saved: tap a shortcut from Gear, Gold, and an Item Detail sheet → confirm it opens Ask Maru with a prefilled editable question and does **not** auto-send.

### Phase `AI.6` Phone Checklist
- [ ] Verify memory toggle defaults to OFF; expand **"What Maru can see"** and confirm Journey/Chronicle is excluded.
- [ ] Enable memory toggle → ask Maru about recent character/guild progress → verify baseline-imported characters are not described as having leveled from 1 to 60 in-app.

### Phase `AI.7` Phone Checklist
- [ ] Check dark theme, light theme, class-colored accent, class-matched Maru portrait ON/OFF, and Android **Remove animations** (reduced motion) across the Ask Maru tab and Settings section.
- [ ] Hit the local daily limit (temporarily set to `1` or test limit) → confirm send is blocked locally with zero network call.

---

## 20. Risks, Limitations and Unresolved Decisions

| Risk / Limitation | Impact | Mitigation / Resolution |
| --- | --- | --- |
| **Free-tier model eligibility & quota drift** | Google periodically changes free-tier quotas (RPM/RPD) or preview/stable model IDs on Google AI Studio. | Centralize all model metadata in `AdvisorModelConfig`, verify both `gemini-helium` and `gemini-3.5-flash-lite` on a real free key in `AI.3`, and show clear model-switch guidance on HTTP 404/429. |
| **`thinkingConfig` parameter differences across models** | Some lightweight models may ignore or reject `thinkingConfig` with HTTP 400. | Gate `thinkingConfig` per model via `AdvisorModelConfig.supportsThinkingConfig` and verify in `AI.3` live test. |
| **5-tab density on very narrow phones (`320–360dp`) + high font scaling** | Long labels (`"Ask Maru"`) could clip or crowd icons at `fontScale >= 1.3f`. | Test in Robolectric at `360dp` + `1.3f` font scale; allow subtle label size adjustment for 5-tab mode only, or fallback short label `"Maru"` only if user approves (unresolved preference below). |
| **Direct Android BYOK security boundary** | Without a backend proxy, a rooted device or memory-inspection attacker could extract a decrypted key in RAM. | Document honestly in Settings; recommend a dedicated free Google AI Studio key that can be revoked anytime. |
| **Free-tier Google AI Studio data terms** | Prompts and responses on unpaid Google AI Studio keys may be used by Google to improve products. | State this clearly in Settings privacy copy and keep context strictly minimized (never sending raw Lua, credentials, or non-active characters). |
| **Local-only verification in this container** | This AI Studio container has no Java/Android SDK/Gradle; builds and tests are executed in Android Studio / Windows PowerShell (`.\gradlew.bat`) or GitHub Actions. | Keep phases small, strictly verify signatures/imports/types against actual source before finishing each phase, and provide exact targeted `.\gradlew.bat` test commands per phase. |

### Open Decisions to Confirm Before `AI.1` (Defaults Assumed Unless Changed)
1. **5th Tab Label on Ultra-Narrow Screens**: Keep `"Ask Maru"` everywhere (with single-line ellipsis/10sp compact sizing if needed on `< 360dp`), or allow shortening to `"Maru"` only on ultra-narrow / large-font displays? *(Default assumed: keep `"Ask Maru"` with responsive 10sp compact sizing at narrow/high-font scale.)*
2. **Default Local Daily Request Cap**: Default soft guard of `30` requests/day (user-adjustable to `15`, `30`, `50`, or `Off` in Settings). *(Default assumed: `30/day`.)*
3. **Keystore Device-Lock Requirement**: Do **not** require `setUserAuthenticationRequired(true)` (so the user isn't prompted for fingerprint/PIN on every single chat message and devices without biometric lock still work), relying on hardware-backed Android Keystore encryption bound to the app UID. *(Default assumed: app-bound Android Keystore without per-message biometric prompt.)*

---

## 21. Suggested Conventional Git Commit Messages per Phase

- **Plan Document Update (this revision):**  
  `docs(advisor): revise Ask Maru optional AI companion implementation plan`
- **Phase `AI.1`:**  
  `feat(advisor): add opt-in Ask Maru setting, 5th nav tab shell, and offline setup state`
- **Phase `AI.2`:**  
  `feat(advisor): add Android Keystore API key storage, backup exclusions, and key settings`
- **Phase `AI.3`:**  
  `feat(advisor): implement grounded context builder, response validator, and Gemini REST client`
- **Phase `AI.4`:**  
  `feat(advisor): build Ask Maru chat screen, per-character session storage, and item sheet links`
- **Phase `AI.5`:**  
  `feat(advisor): add conditional Ask Maru contextual shortcuts across Gear, Gold, Campfire, and Item sheets`
- **Phase `AI.6`:**  
  `feat(advisor): add opt-in Personal Journey and Guild Chronicle memory context for Ask Maru`
- **Phase `AI.7`:**  
  `test(advisor): harden Ask Maru accessibility, backup isolation, and offline regression suites`
