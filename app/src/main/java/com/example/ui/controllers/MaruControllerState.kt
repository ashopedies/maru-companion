package com.example.ui.controllers

import com.example.data.ArmoryCharacterSearchCandidate
import com.example.data.ArmoryGuildSearchCandidate
import com.example.data.ArmoryProfilePreview
import com.example.data.MarketRefreshDiagnostics
import com.example.data.SavedArmoryProfileRecord
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DownrankSpellRow
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.MarketItemSnapshot
import com.example.domain.ProfessionCostSummary
import com.example.domain.SimConfig
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.AttuneImportState
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.CraftJumpTarget
import com.example.ui.GuildRosterRefreshProgress
import com.example.ui.GuildmateInspectionState
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.PendingAttuneImport
import com.example.ui.PendingPoiseImport
import com.example.ui.PoiseImportState

internal data class LocalWorkspaceState(
    val syncingKeys: Set<String> = emptySet(),
    val syncStepByKey: Map<String, String> = emptyMap(),
    val selectedTab: MaruTab = MaruTab.CAMPFIRE,
    val characterConfigs: Map<String, SimConfig> = emptyMap(),
    val selectedProfession: String = "Engineering",
    val profFromSkill: Int = 1,
    val profToSkill: Int = 300,
    val quickPriceSheetOpen: Boolean = false,
    val inspectingMarketItemId: Int? = null,
    val pendingCraftJump: CraftJumpTarget? = null,
    val armoryPreview: ArmoryProfilePreview? = null,
    val isPreviewingArmoryUrl: Boolean = false,
    val armoryPreviewError: String? = null,
    val armoryPreviewErrorUrl: String? = null,
    val isRefreshingSavedArmory: Boolean = false,
    val armoryRefreshError: String? = null,
    val isSyncingLinkedLuaFiles: Boolean = false,
    val linkedLuaSyncSummary: String? = null,
    val pendingAttuneImport: PendingAttuneImport? = null,
    val attuneImportState: AttuneImportState = AttuneImportState.Idle,
    val attuneImportError: String? = null,
    val isImportingAttuneZip: Boolean = false,
    val statusMessage: String? = null,
    val errorBanner: String? = null
)

internal data class MarketAndNewsState(
    val pool: Triple<WowRegion, WowRuleset, WowFaction>? = null,
    val items: Map<Int, MarketItemSnapshot> = emptyMap(),
    val sourceSummary: String = "Awaiting scan",
    val lastSyncedMs: Long = 0L,
    val lastCheckedAtMs: Long = 0L,
    val isLiveApi: Boolean = false,
    val isRefreshing: Boolean = false,
    val diagnostics: MarketRefreshDiagnostics? = null
)

internal data class CloudBackupUiState(
    val signedInGoogleUid: String? = null,
    val isBusy: Boolean = false,
    val status: String? = null,
    val error: String? = null,
    val isTransferBusy: Boolean = false,
    val transferStatus: String? = null,
    val transferError: String? = null
)

internal data class AhUpgradeScanState(
    val scansByKey: Map<String, com.example.data.UpgradeScanResult> = emptyMap(),
    val lastScanByCharId: Map<String, Pair<String, com.example.data.UpgradeScanResult>> = emptyMap(),
    val scanningKey: String? = null,
    /** Scan key whose list is being rebuilt from saved listings. Never a network scan. */
    val restoringKey: String? = null,
    /** Attempt keys (scan key plus saved listings version) whose offline rebuild failed. */
    val failedRestoreKeys: Set<String> = emptySet(),
    /** Which saved listings version each entry of [scansByKey] was built from. */
    val listingsStampByKey: Map<String, Long> = emptyMap(),
    val errorByKey: Map<String, String?> = emptyMap(),
    val findIndexByCharId: Map<String, Int> = emptyMap(),
    val lastUpgradeItemIdsByCharId: Map<String, Set<Int>> = emptyMap(),
    val latestNewUpgradeMsByCharId: Map<String, Long> = emptyMap(),
    val pendingPoiseImport: PendingPoiseImport? = null,
    val poiseImportState: PoiseImportState = PoiseImportState.Idle,
    val pendingAppliedPoiseSuccessMessage: String? = null,
    val poiseImportError: String? = null,
    val isImportingPoiseZip: Boolean = false
)

internal data class ArmorySearchAndGuildUiState(
    val armorySearchRegion: WowRegion = WowRegion.EU,
    val armorySearchQuery: String = "",
    val armorySearchResults: List<ArmoryCharacterSearchCandidate> = emptyList(),
    val isSearchingArmoryCharacters: Boolean = false,
    val armorySearchError: String? = null,
    val armorySearchHasRun: Boolean = false,
    val guildSearchRegion: WowRegion = WowRegion.EU,
    val guildSearchQuery: String = "",
    val guildSearchResults: List<ArmoryGuildSearchCandidate> = emptyList(),
    val isSearchingGuilds: Boolean = false,
    val guildSearchError: String? = null,
    val guildSearchHasRun: Boolean = false,
    val syncingGuildKeys: Set<String> = emptySet(),
    val fallbackGuildSyncError: String? = null,
    val guildRefreshByKey: Map<String, GuildRosterRefreshProgress> = emptyMap(),
    val inspectedGuildmate: GuildmateInspectionState? = null,
    val manualGuildSelectionByCharacterId: Map<String, String> = emptyMap()
)

internal data class CampfireGreetingSessionState(
    val deliberateQuietSyncTokenByKey: Map<String, String> = emptyMap(),
    val pinnedByKey: Map<String, CampfirePinnedGreeting> = emptyMap(),
    val recordedKeys: Set<String> = emptySet()
)

internal data class SyncedWorkspaceBundle(
    val prefs: UserPreferences?,
    val characters: List<ForeverCharacter>,
    val simProfiles: List<SimProfileDoc>,
    val activeOverride: String?
)

internal data class PersonalGoldAndSimInputs(
    val professionProfiles: Map<String, CharacterProfessionProfile>,
    val cachedFarmDrops: Map<String, com.example.domain.FarmDropObservation>,
    val wowheadReagentLookups: Map<Int, com.example.domain.WowheadReagentLookupCacheEntry>,
    val levelingSelections: Map<String, Set<String>>,
    val savedArmoryProfile: SavedArmoryProfileRecord?,
    val savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>,
    val playIntents: Map<String, CharacterPlayIntent>
)

internal data class PersonalComputedBundle(
    val workspace: MaruUiState,
    val selectedProfession: String,
    val professionCost: ProfessionCostSummary?,
    val activePlayIntent: CharacterPlayIntent,
    val simResultOverride: com.example.domain.SimResult? = null,
    val downrankRows: List<DownrankSpellRow>,
    val activeSavedArmory: SavedArmoryProfileRecord?,
    val activeProfile: CharacterProfessionProfile?,
    val levelingSelection: Set<String>?,
    val farmOpps: List<FarmGoldOpportunity>,
    val eligibleCrafts: List<CraftGoldOpportunity>
)

internal fun defaultSimPreset(leveling: Boolean): SimConfig = if (leveling) {
    SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0, buffFlags = emptySet())
} else {
    SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3, buffFlags = setOf("FOOD", "ELIXIR"))
}
