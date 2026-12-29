package com.example.ui

import com.example.data.ArmoryCharacterSearchCandidate
import com.example.data.ArmoryGuildSearchCandidate
import com.example.data.ArmoryProfilePreview
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttunePackageDiff
import com.example.data.CampfireSync
import com.example.data.CloudBackupMetadata
import com.example.data.FollowedGuildRecord
import com.example.data.GuildChronicleState
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.JournalatorStatsSnapshot
import com.example.data.LinkedLuaFile
import com.example.data.MarketRefreshDiagnostics
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SyndicatorCharacterSnapshot
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftVsBuyMargin
import com.example.domain.DownrankSpellRow
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MakeGoldFilterState
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.MarketRadarPreferences
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PinnedGoldPlan
import com.example.domain.CharacterPoiseSelection
import com.example.domain.PoisePackageDiff
import com.example.domain.PoiseWeightPackage
import com.example.domain.ProfessionCostSummary
import com.example.domain.ResetTimerInfo
import com.example.domain.SimConfig
import com.example.domain.SimProfileDoc
import com.example.domain.SimResult
import com.example.domain.WatchedItemRecord
import com.example.domain.WatchedItemStatus
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.advisor.AskMaruUiState
import com.example.domain.WowheadReagentLookupCacheEntry

enum class MaruTab(val route: String, val label: String) {
    CAMPFIRE("campfire", "Campfire"),
    MAKE_GOLD("make_gold", "Gold"),
    ARMORY("armory", "Armory"),
    SIM("sim", "Gear"),
    GUILD("guild", "Guild");

    companion object {
        fun fromRouteOrDefault(raw: String?): MaruTab {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty() ||
                cleaned.equals("ask_maru", ignoreCase = true) ||
                cleaned.equals("ASK_MARU", ignoreCase = true)
            ) {
                return CAMPFIRE
            }
            return entries.firstOrNull {
                it.route.equals(cleaned, ignoreCase = true) || it.name.equals(cleaned, ignoreCase = true)
            } ?: CAMPFIRE
        }
    }
}

data class CraftJumpTarget(
    val recipeId: Int,
    val recipeName: String,
    val isTransmute: Boolean,
    val nonce: Long
)

data class PendingPoiseImport(
    val incomingPackage: PoiseWeightPackage,
    val diff: PoisePackageDiff,
    val sourceFileName: String
)

sealed class PoiseImportState {
    data object Idle : PoiseImportState()
    data class Importing(val message: String = "Importing Poise ZIP…") : PoiseImportState()
    data class Success(val summary: String) : PoiseImportState()
    data class Error(val message: String) : PoiseImportState()
}

data class PendingAttuneImport(
    val incomingPackage: AttuneDefinitionPackage,
    val diff: AttunePackageDiff,
    val sourceFileName: String
)

sealed class AttuneImportState {
    data object Idle : AttuneImportState()
    data class Importing(val message: String = "Importing Attune ZIP…") : AttuneImportState()
    data class Success(val summary: String) : AttuneImportState()
    data class Error(val message: String) : AttuneImportState()
}

internal const val LOADING_SAVED_AUCTIONS_TEXT = "Loading saved auctions…"
internal const val KNOWN_AH_ITEMS_ONLY_TEXT = "Only a few known items. Refresh to load all auctions."

data class MaruUiState(
    val selectedTab: MaruTab = MaruTab.CAMPFIRE,
    val region: WowRegion = WowRegion.EU,
    val ruleset: WowRuleset = WowRuleset.Normal,
    val faction: WowFaction = WowFaction.HORDE,
    val characters: List<ForeverCharacter> = emptyList(),
    val activeCharacter: ForeverCharacter? = null,
    val mainCharacterId: String? = null,
    val simProfiles: List<SimProfileDoc> = emptyList(),
    val simConfig: SimConfig = SimConfig(),
    val activePlayIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
    val simResult: SimResult? = null,
    val downrankRows: List<DownrankSpellRow> = emptyList(),
    val marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    val marketSourceSummary: String = "Awaiting scan",
    val marketLastSyncedMs: Long = 0L,
    val marketLastCheckedAtMs: Long = 0L,
    /** When the market source accepts its next request, or null when a refresh is possible now. */
    val marketNextUpdateAtMs: Long? = null,
    val isLiveMarketApi: Boolean = false,
    val isRefreshingMarket: Boolean = false,
    val marketDiagnostics: MarketRefreshDiagnostics? = null,
    val craftVsBuyMargins: List<CraftVsBuyMargin> = emptyList(),
    val selectedProfession: String = "Engineering",
    val profFromSkill: Int = 1,
    val profToSkill: Int = 300,
    val professionCost: ProfessionCostSummary? = null,
    val resetTimers: List<ResetTimerInfo> = emptyList(),
    val sessionSummary: CampfireSync? = null,
    val syncKey: String? = null,
    val syncingKeys: Set<String> = emptySet(),
    val activeSyncStep: String? = null,
    val campfireMemory: com.example.data.CampfireMemory? = null,
    val campfireMemoriesByKey: Map<String, com.example.data.CampfireMemory> = emptyMap(),
    val savedArmoryProfile: SavedArmoryProfileRecord? = null,
    val armoryPreview: ArmoryProfilePreview? = null,
    val isPreviewingArmoryUrl: Boolean = false,
    val armoryPreviewError: String? = null,
    val armoryPreviewErrorUrl: String? = null,
    val isRefreshingSavedArmory: Boolean = false,
    val armoryRefreshError: String? = null,
    val quickPriceSheetOpen: Boolean = false,
    val inspectingMarketItemId: Int? = null,
    val inspectedItemHistory: ItemPriceHistoryRecord? = null,
    val marketHistoriesByItemId: Map<Int, ItemPriceHistoryRecord> = emptyMap(),
    val marketHistoryRevision: Long = 0L,
    val marketRadarSummary: MarketAlertSummary = MarketAlertSummary(),
    val marketRadarPrefs: MarketRadarPreferences = MarketRadarPreferences(),
    val settingsSheetOpen: Boolean = false,
    val enchantReminders: Boolean = true,
    val ignoreRareTrinketsRingsRelicsForUpgradePrompts: Boolean = true,
    val levelingSelection: Set<String>? = null,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val activeProfessionProfile: CharacterProfessionProfile? = null,
    val makeGoldFilter: MakeGoldFilterState = MakeGoldFilterState(),
    val pendingCraftJump: CraftJumpTarget? = null,
    val farmGoldOpportunities: List<FarmGoldOpportunity> = emptyList(),
    val craftGoldOpportunities: List<CraftGoldOpportunity> = emptyList(),
    val wowheadReagentLookups: Map<Int, WowheadReagentLookupCacheEntry> = emptyMap(),
    val pinnedGoldPlans: List<PinnedGoldPlan> = emptyList(),
    val watchedItems: List<WatchedItemRecord> = emptyList(),
    val watchStatuses: List<WatchedItemStatus> = emptyList(),
    val marketSourceId: MarketPriceSourceId = MarketPriceSourceId.UMBRAL,
    val signedInGoogleUid: String? = null,
    val cloudBackupMetadata: CloudBackupMetadata = CloudBackupMetadata(),
    val isCloudBackupBusy: Boolean = false,
    val cloudBackupStatus: String? = null,
    val cloudBackupError: String? = null,
    val isPhoneTransferBusy: Boolean = false,
    val phoneTransferStatus: String? = null,
    val phoneTransferError: String? = null,
    val linkedLuaFiles: List<LinkedLuaFile> = emptyList(),
    val unresolvedLuaRelinkHints: List<com.example.data.LinkedLuaRelinkHint> = emptyList(),
    val isSyncingLinkedLuaFiles: Boolean = false,
    val linkedLuaSyncSummary: String? = null,
    val activeSyndicatorSnapshot: SyndicatorCharacterSnapshot? = null,
    val journalatorStatsSnapshot: JournalatorStatsSnapshot? = null,
    val attuneSnapshot: com.example.data.AttuneSnapshot? = null,
    val attunePackage: AttuneDefinitionPackage? = null,
    val skippedAttuneChainIds: Set<String> = emptySet(),
    val pendingAttuneImport: PendingAttuneImport? = null,
    val attuneImportState: AttuneImportState = AttuneImportState.Idle,
    val attuneImportStatus: String? = null,
    val attuneImportError: String? = null,
    val isImportingAttuneZip: Boolean = false,
    val ahUpgradeScan: com.example.data.UpgradeScanResult? = null,
    val isAhUpgradeScanFromFullIndex: Boolean = false,
    /** [ahUpgradeScan] only covers the few AH items Maru knows by heart, not the whole auction house. */
    val isAhUpgradeKnownItemsOnly: Boolean = false,
    /** The full list is being rebuilt from saved listings and there is nothing to show yet. */
    val isRestoringAhUpgrades: Boolean = false,
    val hasSavedAhRestoreFailed: Boolean = false,
    /** Set while the full list can and should be rebuilt from data already on the phone. */
    val savedAhRestoreKey: String? = null,
    val hasExactGearScanForCurrentScoring: Boolean = false,
    val currentGearScoringProfileKey: String? = null,
    val isScanningAhUpgrades: Boolean = false,
    val ahUpgradeScanError: String? = null,
    val poisePackage: PoiseWeightPackage? = null,
    val activePoiseSelection: CharacterPoiseSelection = CharacterPoiseSelection(),
    val pendingPoiseImport: PendingPoiseImport? = null,
    val poiseImportState: PoiseImportState = PoiseImportState.Idle,
    val poiseImportStatus: String? = null,
    val poiseImportError: String? = null,
    val isImportingPoiseZip: Boolean = false,
    val ignoredFindItemIds: Set<Int> = emptySet(),
    val campfireGearFinds: List<com.example.domain.UpgradeCandidateResult> = emptyList(),
    val activeCampfireFindIndex: Int = 0,
    val latestNewAhUpgradeMs: Long? = null,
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
    val followedGuilds: List<FollowedGuildRecord> = emptyList(),
    val guildChronicle: GuildChronicleState = GuildChronicleState(),
    val savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
    val allProfessionProfiles: Map<String, CharacterProfessionProfile> = emptyMap(),
    val guildMemberPlanningNotes: Map<String, com.example.data.GuildMemberPlanningNote> = emptyMap(),
    val guildPairings: Map<String, com.example.data.GuildCharacterPairing> = emptyMap(),
    val cachedGuildMemberProfiles: Map<String, com.example.data.CachedGuildMemberProfile> = emptyMap(),
    val selectedManualGuildKey: String? = null,
    val syncingGuildKey: String? = null,
    val guildSyncError: String? = null,
    val isRefreshingGuildProfiles: Boolean = false,
    val guildProfileRefreshStatus: String? = null,
    val guildRefreshByKey: Map<String, GuildRosterRefreshProgress> = emptyMap(),
    val inspectedGuildmate: GuildmateInspectionState? = null,
    val materialVerdictMemory: Map<String, com.example.data.MaterialVerdictObservation> = emptyMap(),
    val characterHearthBaselines: Map<String, com.example.data.CharacterHearthBaseline> = emptyMap(),
    val sketchbookMemories: List<com.example.data.SketchbookMemoryRecord> = emptyList(),
    val hearthKeepsakes: Map<String, com.example.data.HearthKeepsakeRecord> = emptyMap(),
    val equipmentTenure: Map<String, com.example.data.EquipmentTenureRecord> = emptyMap(),
    val acknowledgedArrivalKeys: Set<String> = emptySet(),
    val lastSeenGuildEventKey: String? = null,
    val lastAppOpenEpochMs: Long? = null,
    val previousSessionOpenEpochMs: Long? = null,
    val hearthVisitDays: Set<String> = emptySet(),
    val maruGreetingHistory: com.example.data.MaruGreetingMemory = com.example.data.MaruGreetingMemory(),
    val deliberateQuietSyncToken: String? = null,
    val pinnedCampfireGreeting: CampfirePinnedGreeting? = null,
    val sourceFreshness: Map<String, PersistedSourceFreshness> = emptyMap(),
    val linkedLuaSourceModifiedMsByUri: Map<String, Long> = emptyMap(),
    val askMaru: AskMaruUiState = AskMaruUiState(),
    val statusMessage: String? = null,
    val errorBanner: String? = null
) {
    val watchedItemIds: Set<Int>
        get() = watchedItems.mapTo(mutableSetOf()) { it.itemId }
}

data class CampfirePinnedGreeting(
    val characterKey: String,
    val selection: com.example.data.MaruGreetingSelection,
    val recordKey: String,
    val appliedSyncToken: String? = null,
    /** The shared-history entry for this line. */
    val presentation: com.example.data.MaruPresentationRecord? = null
)

data class GuildRosterRefreshProgress(
    val isRefreshing: Boolean = false,
    val isRosterPhase: Boolean = false,
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    val statusSummary: String? = null,
    val syncError: String? = null,
    val unavailableMemberKeys: Set<String> = emptySet()
) {
    val actionLabel: String?
        get() = when {
            !isRefreshing -> null
            isRosterPhase -> "Refreshing roster…"
            totalCount > 0 -> {
                val step = (checkedCount + 1).coerceAtMost(totalCount)
                "Checking $step of $totalCount…"
            }
            else -> "Refreshing specs & professions…"
        }
}

data class GuildmateInspectionState(
    val member: GuildRosterMemberSnapshot,
    val guildName: String,
    val region: WowRegion,
    val isLoading: Boolean = false,
    val preview: ArmoryProfilePreview? = null,
    val cachedProfile: com.example.data.CachedGuildMemberProfile? = null,
    val errorMessage: String? = null,
    val profileUnavailableNote: String? = null,
    val rosterObservedAtMs: Long = 0L
)
