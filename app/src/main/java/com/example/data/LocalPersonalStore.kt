package com.example.data

import android.content.Context
import android.content.SharedPreferences
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DropRateBasis
import com.example.domain.EquippedSlotItem
import com.example.domain.FarmDropObservation
import com.example.domain.FarmRunLog
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldPlanKind
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketPriceSourceId
import com.example.domain.MarketRadarPreferences
import com.example.domain.MaruFontChoice
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PinnedGoldPlan
import com.example.domain.CharacterPoiseSelection
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseScalingRules
import com.example.domain.PoiseSchoolHitRule
import com.example.domain.PoiseTalentWeightRule
import com.example.domain.PoiseWeightPackage
import com.example.domain.ScannedProfessionRecipes
import com.example.domain.ScannedRecipeReagent
import com.example.domain.ScannedTradeSkillRecipe
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemRecord
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowIconResolver
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.WowheadReagentLookupCacheEntry
import com.example.domain.WowheadReagentRecipeRef
import com.example.domain.isAllowedDropReferenceUrl
import com.example.domain.professionKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

data class CloudBackupMetadata(
    val lastBackupEpochMs: Long? = null,
    val lastMigrationEpochMs: Long? = null,
    val lastMigratedUid: String? = null,
    val pendingMigrationUid: String? = null
)

internal fun SavedArmoryProfileRecord.profileStorageKey(): String? {
    characterId?.takeIf { it.isNotBlank() }?.let { return it }
    cachedCharacter?.id?.takeIf { it.isNotBlank() }?.let { return it }
    return parseOfficialForeverArmoryUrl(armoryUrl)?.let { "link|${it.region.name}|${it.characterSlug}" }
}

private fun SavedArmoryProfileRecord.isOlderThan(existing: SavedArmoryProfileRecord?): Boolean {
    val existingTime = existing?.lastSuccessfulImportMs ?: return false
    val incomingTime = this.lastSuccessfulImportMs ?: return false
    return incomingTime < existingTime
}

data class MaterialVerdictObservation(
    val verdictName: String,
    val bestRecipeId: Int? = null,
    val bestRecipeName: String? = null,
    val markedGainCopper: Long? = null,
    val observedAtEpochMs: Long,
    val previousVerdictName: String? = null,
    val previousRecipeName: String? = null,
    val previousObservedAtEpochMs: Long? = null,
    /** Price source behind this verdict; null on records saved before Umbral, which used AHledger. */
    val sourceId: MarketPriceSourceId? = null
) {
    fun isFrom(source: MarketPriceSourceId): Boolean = (sourceId ?: MarketPriceSourceId.AHLEDGER) == source

    companion object {
        fun key(
            characterId: String,
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            itemId: Int
        ): String = "$characterId|${region.code}|${ruleset.apiName}|${faction.name}|$itemId"
    }
}

/**
 * Tracks which scalar preference fields were explicitly present in a decoded transfer file so older
 * backups that omit newer fields (e.g., fontChoice or marketRadar) preserve the receiving phone's
 * local settings instead of resetting them to defaults.
 */
data class TransferPersonalPresence(
    val enchantReminders: Boolean = true,
    val ignoreRareTrinketsRingsRelics: Boolean = true,
    val appearanceUseClassColor: Boolean = true,
    val appearanceMatchMaruClassLook: Boolean = true,
    val appearanceDarkTheme: Boolean = true,
    val appearanceShowResetTimers: Boolean = true,
    val appearanceFontChoice: Boolean = true,
    val marketRadarSensitivity: Boolean = true
)

/**
 * Non-secret reminder that a SavedVariables file was linked on the phone a backup came from.
 * Storage Access Framework grants cannot move between devices, so a restored phone keeps the
 * parsed snapshots plus these hints and asks the player to relink the file. Never holds a URI.
 */
data class LinkedLuaRelinkHint(
    val displayName: String,
    val detectedKind: String? = null,
    val lastSyncedAtMs: Long? = null
)

data class PersonalLocalState(
    val enchantReminders: Boolean = true,
    val ignoreRareTrinketsRingsRelicsForUpgradePrompts: Boolean = true,
    val levelingSelections: Map<String, Set<String>> = emptyMap(),
    val playIntents: Map<String, CharacterPlayIntent> = emptyMap(),
    val appearance: AppearanceSettings = AppearanceSettings(),
    val professionProfiles: Map<String, CharacterProfessionProfile> = emptyMap(),
    val farmRunLogs: List<FarmRunLog> = emptyList(),
    val cachedFarmDrops: Map<String, FarmDropObservation> = emptyMap(),
    val pinnedPlans: List<PinnedGoldPlan> = emptyList(),
    val savedArmoryProfile: SavedArmoryProfileRecord? = null,
    val savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
    val mainCharacterId: String? = null,
    val characterOrder: List<String> = emptyList(),
    val syncs: Map<String, CampfireSync> = emptyMap(),
    val campfire: Map<String, CampfireMemory> = emptyMap(),
    val ignoredFindItemIds: Map<String, Set<Int>> = emptyMap(),
    val followedGuilds: Map<String, FollowedGuildRecord> = emptyMap(),
    val guildChronicle: GuildChronicleState = GuildChronicleState(),
    val guildMemberPlanningNotes: Map<String, GuildMemberPlanningNote> = emptyMap(),
    val guildPairings: Map<String, GuildCharacterPairing> = emptyMap(),
    val cachedGuildMemberProfiles: Map<String, CachedGuildMemberProfile> = emptyMap(),
    val verifiedEnglishItemNames: Map<Int, String> = emptyMap(),
    val wowheadReagentLookups: Map<Int, WowheadReagentLookupCacheEntry> = emptyMap(),
    val materialVerdictMemory: Map<String, MaterialVerdictObservation> = emptyMap(),
    val characterHearthBaselines: Map<String, CharacterHearthBaseline> = emptyMap(),
    val sketchbookMemories: List<SketchbookMemoryRecord> = emptyList(),
    val hearthKeepsakes: Map<String, HearthKeepsakeRecord> = emptyMap(),
    val equipmentTenure: Map<String, EquipmentTenureRecord> = emptyMap(),
    val acknowledgedArrivalKeys: Set<String> = emptySet(),
    val lastSeenGuildEventKey: String? = null,
    val lastAppOpenEpochMs: Long? = null,
    val hearthVisitDays: Set<String> = emptySet(),
    val maruGreetingHistory: MaruGreetingMemory = MaruGreetingMemory(),
    val cloudBackup: CloudBackupMetadata = CloudBackupMetadata(),
    val linkedLuaFiles: List<LinkedLuaFile> = emptyList(),
    val syndicatorSnapshots: Map<String, SyndicatorCharacterSnapshot> = emptyMap(),
    val journalatorStatsSnapshot: JournalatorStatsSnapshot? = null,
    val attuneSnapshot: AttuneSnapshot? = null,
    val attunePackage: AttuneDefinitionPackage? = null,
    val skippedAttuneChainIds: Map<String, Set<String>> = emptyMap(),
    val marketRadar: MarketRadarPreferences = MarketRadarPreferences(),
    val watchedItems: List<WatchedItemRecord> = emptyList(),
    val poisePackage: PoiseWeightPackage? = null,
    val poiseSelectionsByCharId: Map<String, CharacterPoiseSelection> = emptyMap(),
    val linkedLuaRelinkHints: List<LinkedLuaRelinkHint> = emptyList(),
    val sourceFreshness: Map<String, PersistedSourceFreshness> = emptyMap()
) {
    /**
     * Hints (from a restored backup) for addon files that are not currently linked on this phone.
     * A hint counts as resolved once a linked file has the same name or the same detected kind.
     */
    fun unresolvedLuaRelinkHints(): List<LinkedLuaRelinkHint> =
        linkedLuaRelinkHints.filter { hint ->
            linkedLuaFiles.none { file ->
                file.displayName.equals(hint.displayName, ignoreCase = true) ||
                    (hint.detectedKind != null && file.detectedKind == hint.detectedKind)
            }
        }

    /**
     * Hints to carry in a backup: every currently linked file (by name/kind only, never its URI)
     * plus any still-unresolved hints inherited from an earlier restore.
     */
    fun luaRelinkHintsForExport(): List<LinkedLuaRelinkHint> {
        val fromLinked = linkedLuaFiles.map {
            LinkedLuaRelinkHint(it.displayName, it.detectedKind, it.lastSyncedAtMs)
        }
        return (fromLinked + unresolvedLuaRelinkHints())
            .filter { it.displayName.isNotBlank() }
            .groupBy { it.displayName.lowercase() }
            .values
            .map { group -> group.maxByOrNull { it.lastSyncedAtMs ?: 0L }!! }
            .sortedBy { it.displayName.lowercase() }
    }

    /**
     * Resolves the Armory profile belonging specifically to [character], never returning
     * another character's profile. Falls back to a link-only record only when [character] is null.
     */
    fun armoryProfileFor(character: ForeverCharacter?): SavedArmoryProfileRecord? {
        if (character == null) {
            return savedArmoryProfiles.values.firstOrNull { it.characterId == null }
                ?: savedArmoryProfile?.takeIf { it.characterId == null }
                ?: savedArmoryProfile
        }
        savedArmoryProfiles[character.id]?.let { return it }
        val charKey = CampfireMemory.key(character)
        savedArmoryProfiles.values.firstOrNull { rec ->
            rec.characterId == character.id ||
                rec.cachedCharacter?.let { CampfireMemory.key(it) == charKey } == true
        }?.let { return it }
        return savedArmoryProfile?.takeIf { rec ->
            rec.characterId == character.id ||
                rec.cachedCharacter?.let { CampfireMemory.key(it) == charKey } == true
        }
    }

    fun playIntentFor(characterId: String?): CharacterPlayIntent =
        characterId?.let { playIntents[it] } ?: CharacterPlayIntent.AUTO

    fun poiseSelectionFor(characterId: String?): CharacterPoiseSelection =
        characterId?.let { poiseSelectionsByCharId[it] } ?: CharacterPoiseSelection()

    fun ignoredFindsFor(characterId: String?): Set<Int> =
        characterId?.let { ignoredFindItemIds[it] }.orEmpty()

    fun skippedAttuneChainsFor(characterId: String?): Set<String> =
        characterId?.let { skippedAttuneChainIds[it] }.orEmpty()

    /**
     * Orders roster characters with the Main character first (far left), existing characters in
     * their stable recorded order, and newly added alts appended to the right.
     */
    fun orderCharacters(characters: List<ForeverCharacter>): List<ForeverCharacter> =
        orderRosterCharacters(characters, mainCharacterId, characterOrder)

    fun effectiveMainId(characters: List<ForeverCharacter>): String? =
        effectiveRosterMainId(characters, mainCharacterId, characterOrder)
}

internal fun orderRosterCharacters(
    characters: List<ForeverCharacter>,
    mainCharacterId: String?,
    characterOrder: List<String>
): List<ForeverCharacter> {
    if (characters.size <= 1) return characters
    val byId = characters.associateBy { it.id }
    val knownIds = characterOrder.filter { it in byId }
    val knownSet = knownIds.toSet()
    val extras = characters
        .filter { it.id !in knownSet }
        .sortedWith(
            compareBy<ForeverCharacter> { if (it.updatedAtEpochMs > 0L) it.updatedAtEpochMs else Long.MAX_VALUE }
                .thenBy { it.name.lowercase() }
        )
    val combined = knownIds.mapNotNull { byId[it] } + extras
    val pinnedMain = mainCharacterId?.takeIf { it in byId } ?: return combined
    val mainChar = byId[pinnedMain] ?: return combined
    return listOf(mainChar) + combined.filterNot { it.id == pinnedMain }
}

internal fun effectiveRosterMainId(
    characters: List<ForeverCharacter>,
    mainCharacterId: String?,
    characterOrder: List<String>
): String? {
    val ordered = orderRosterCharacters(characters, mainCharacterId, characterOrder)
    val pinned = mainCharacterId?.takeIf { id -> ordered.any { it.id == id } }
    return pinned ?: ordered.firstOrNull()?.id
}

interface PersonalStore {
    val state: StateFlow<PersonalLocalState>

    fun setEnchantReminders(enabled: Boolean)
    fun setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled: Boolean) {}
    fun setLevelingSelection(characterId: String, names: Set<String>)
    fun setPlayIntent(characterId: String, intent: CharacterPlayIntent) {}
    fun ignoreCampfireFind(characterId: String, itemId: Int) {}
    fun clearIgnoredCampfireFinds(characterId: String) {}
    fun setMainCharacter(characterId: String, existingOrder: List<String> = emptyList()) {}
    fun appendCharacterOrder(characterId: String, existingOrder: List<String> = emptyList()) {}
    fun removeCharacterFromOrder(characterId: String) {}
    fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings)
    fun saveProfessionProfile(profile: CharacterProfessionProfile)
    fun addFarmRunLog(log: FarmRunLog)
    fun saveFarmDropObservations(observations: List<FarmDropObservation>)
    fun pinGoldPlan(plan: PinnedGoldPlan)
    fun unpinGoldPlan(planId: String)
    fun saveCampfireSync(key: String, sync: CampfireSync)
    fun saveArmoryProfile(record: SavedArmoryProfileRecord?)
    fun removeArmoryProfile(characterId: String) {}
    fun saveFollowedGuild(record: FollowedGuildRecord) {}
    fun removeFollowedGuild(guildKey: String) {}
    fun recordGuildRosterObservation(
        snapshot: GuildSnapshot,
        source: GuildChronicleObservationSource = GuildChronicleObservationSource.GUILD_ROSTER
    ) {}
    fun recordGuildMemberObservation(
        guild: FollowedGuildRecord,
        characterSlug: String,
        characterName: String,
        wowClass: WowClass? = null,
        verifiedLevel: Int? = null,
        professions: List<ArmoryProfessionSnapshot> = emptyList(),
        observedAtEpochMs: Long,
        source: GuildChronicleObservationSource = GuildChronicleObservationSource.ARMORY_PROFILE
    ) {}
    fun saveGuildMemberPlanningNote(note: GuildMemberPlanningNote) {}
    fun removeGuildMemberPlanningNote(memberKey: String) {}
    fun saveGuildCharacterPairing(pairing: GuildCharacterPairing) {}
    fun removeGuildCharacterPairing(pairingKey: String) {}
    fun saveCachedGuildMemberProfile(profile: CachedGuildMemberProfile) {}
    fun saveVerifiedEnglishItemNames(namesById: Map<Int, String>) {}
    fun saveWowheadReagentLookups(entries: Map<Int, WowheadReagentLookupCacheEntry>) {}
    fun recordMaterialVerdictObservations(observations: Map<String, MaterialVerdictObservation>) {}
    fun saveCharacterHearthBaseline(baseline: CharacterHearthBaseline) {}
    fun recordSketchbookMemories(memories: List<SketchbookMemoryRecord>) {}
    fun recordHearthKeepsakes(keepsakes: List<HearthKeepsakeRecord>) {}
    fun saveEquipmentTenureRecords(records: Map<String, EquipmentTenureRecord>) {}
    fun acknowledgeHearthArrival(arrivalKey: String) {}
    fun markGuildEventSeen(eventKey: String) {}
    fun markAppOpened(epochMs: Long) {}
    fun recordMaruGreeting(
        lineId: String?,
        ideaGroup: String?,
        isSilence: Boolean,
        epochMs: Long,
        countsTowardAmbientSilence: Boolean = true
    ) {}
    /** Continues Maru's current visit, or begins a new one after a real absence. */
    fun resumeMaruVisit(nowMs: Long) {}
    /** Marks the end of the time spent here, so the next absence is measured from now. */
    fun pauseMaruVisit(nowMs: Long) {}
    /** Remembers a line Maru has actually shown. Acknowledging goes through [acknowledgeHearthArrival]. */
    fun recordMaruPresentation(shown: MaruPresentationRecord) {}
    fun mergeTransferPersonalState(
        incoming: PersonalLocalState,
        presence: TransferPersonalPresence = TransferPersonalPresence(),
        nowMs: Long = 0L
    ) {}
    fun updateCloudBackupMetadata(transform: (CloudBackupMetadata) -> CloudBackupMetadata)
    fun saveLinkedLuaFiles(files: List<LinkedLuaFile>) {}
    fun upsertLinkedLuaFiles(incoming: List<LinkedLuaFile>) {}
    fun updateLinkedLuaFile(uriString: String, transform: (LinkedLuaFile) -> LinkedLuaFile) {}
    fun removeLinkedLuaFile(uriString: String) {}
    fun saveSyndicatorSnapshot(snapshot: SyndicatorCharacterSnapshot) {}
    fun saveJournalatorStatsSnapshot(snapshot: JournalatorStatsSnapshot?) {}
    fun saveAttuneSnapshot(snapshot: AttuneSnapshot?) {}
    fun saveAttunePackage(pkg: AttuneDefinitionPackage?) {}
    fun skipAttuneChain(characterId: String, chainId: String) {}
    fun unskipAttuneChain(characterId: String, chainId: String) {}
    fun clearSkippedAttuneChains(characterId: String) {}
    fun updateMarketRadar(transform: (MarketRadarPreferences) -> MarketRadarPreferences) {}
    fun saveWatchedItem(record: WatchedItemRecord) {}
    fun removeWatchedItem(itemId: Int) {}
    fun updateWatchedItems(transform: (List<WatchedItemRecord>) -> List<WatchedItemRecord>) {}
    fun savePoisePackage(pkg: PoiseWeightPackage?) {}
    fun setCharacterPoiseSelection(characterId: String, selection: CharacterPoiseSelection) {}
    fun recordSourceFreshness(entry: PersistedSourceFreshness) {}
}

internal fun migrateLegacyPinsToWatchedItems(
    existingWatched: List<WatchedItemRecord>,
    legacyPinnedPlans: List<PinnedGoldPlan>,
    legacyRadarPinnedIds: Set<Int>,
    fallbackEpochMs: Long = 0L
): List<WatchedItemRecord> {
    val byId = LinkedHashMap<Int, WatchedItemRecord>()
    existingWatched.forEach { record ->
        if (record.itemId > 0 && record.itemId !in byId) {
            byId[record.itemId] = record
        }
    }
    legacyPinnedPlans.forEach { plan ->
        val id = plan.targetItemId
        if (id > 0 && id !in byId) {
            val sourceKind = when (plan.kind) {
                GoldPlanKind.CRAFT -> WatchSourceKind.CRAFT
                GoldPlanKind.FARM -> WatchSourceKind.FARM
                else -> WatchSourceKind.MIGRATED
            }
            val resolvedName = plan.title.trim().takeIf { it.isNotBlank() }
                ?: ItemDisplayResolver.verifiedEnglishBaseName(id)
                ?: "Item #$id"
            byId[id] = WatchedItemRecord(
                itemId = id,
                itemName = resolvedName,
                baselineBuyoutCopper = null,
                watchedAtEpochMs = plan.pinnedAtEpochMs.takeIf { it > 0L } ?: fallbackEpochMs,
                sourceKind = sourceKind,
                sourceNote = plan.subtitle.trim().takeIf { it.isNotBlank() }
            )
        }
    }
    legacyRadarPinnedIds.sorted().forEach { id ->
        if (id > 0 && id !in byId) {
            byId[id] = WatchedItemRecord(
                itemId = id,
                itemName = ItemDisplayResolver.verifiedEnglishBaseName(id) ?: "Item #$id",
                baselineBuyoutCopper = null,
                watchedAtEpochMs = fallbackEpochMs,
                sourceKind = WatchSourceKind.MIGRATED
            )
        }
    }
    return byId.values
        .sortedWith(compareByDescending<WatchedItemRecord> { it.watchedAtEpochMs }.thenBy { it.itemId })
        .take(80)
}

private fun migrateInitialState(initial: PersonalLocalState): PersonalLocalState {
    var state = initial
    val legacy = state.savedArmoryProfile
    val key = legacy?.profileStorageKey()
    if (legacy != null && key != null && key !in state.savedArmoryProfiles) {
        state = state.copy(savedArmoryProfiles = state.savedArmoryProfiles + (key to legacy))
    }
    if (state.watchedItems.isEmpty() && (state.pinnedPlans.isNotEmpty() || state.marketRadar.pinnedItemIds.isNotEmpty())) {
        val migrated = migrateLegacyPinsToWatchedItems(
            existingWatched = emptyList(),
            legacyPinnedPlans = state.pinnedPlans,
            legacyRadarPinnedIds = state.marketRadar.pinnedItemIds
        )
        state = state.copy(
            watchedItems = migrated,
            marketRadar = state.marketRadar.copy(pinnedItemIds = migrated.map { it.itemId }.toSet())
        )
    }
    return state
}

private fun syncWatchedItemsForRadarPins(
    currentWatched: List<WatchedItemRecord>,
    targetPinnedIds: Set<Int>
): List<WatchedItemRecord> {
    val existingById = currentWatched.associateBy { it.itemId }
    val retained = currentWatched.filter { it.itemId in targetPinnedIds }
    val added = targetPinnedIds
        .asSequence()
        .filter { it > 0 && it !in existingById }
        .sorted()
        .map { id ->
            WatchedItemRecord(
                itemId = id,
                itemName = ItemDisplayResolver.verifiedEnglishBaseName(id) ?: "Item #$id",
                baselineBuyoutCopper = null,
                watchedAtEpochMs = 0L,
                sourceKind = WatchSourceKind.MARKET
            )
        }
        .toList()
    return (retained + added).distinctBy { it.itemId }.take(80)
}

class InMemoryPersonalStore(
    initial: PersonalLocalState = PersonalLocalState()
) : PersonalStore {
    private val _state = MutableStateFlow(migrateInitialState(initial))
    override val state: StateFlow<PersonalLocalState> = _state.asStateFlow()

    override fun setEnchantReminders(enabled: Boolean) {
        _state.update { cur -> cur.copy(enchantReminders = enabled) }
    }

    override fun setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled: Boolean) {
        _state.update { cur -> cur.copy(ignoreRareTrinketsRingsRelicsForUpgradePrompts = enabled) }
    }

    override fun setLevelingSelection(characterId: String, names: Set<String>) {
        _state.update { cur -> cur.copy(levelingSelections = cur.levelingSelections + (characterId to names)) }
    }

    override fun setPlayIntent(characterId: String, intent: CharacterPlayIntent) {
        _state.update { cur -> cur.copy(playIntents = cur.playIntents + (characterId to intent)) }
    }

    override fun ignoreCampfireFind(characterId: String, itemId: Int) {
        if (characterId.isBlank() || itemId <= 0) return
        val existing = _state.value.ignoredFindItemIds[characterId].orEmpty()
        _state.update { cur -> cur.copy(
            ignoredFindItemIds = cur.ignoredFindItemIds + (characterId to (existing + itemId))
        ) }
    }

    override fun clearIgnoredCampfireFinds(characterId: String) {
        if (characterId.isBlank()) return
        _state.update { cur -> cur.copy(
            ignoredFindItemIds = cur.ignoredFindItemIds - characterId
        ) }
    }

    override fun setMainCharacter(characterId: String, existingOrder: List<String>) {
        if (characterId.isBlank()) return
        val base = (_state.value.characterOrder + existingOrder).filter { it.isNotBlank() }.distinct()
        val nextOrder = listOf(characterId) + base.filterNot { it == characterId }
        _state.update { cur -> cur.copy(mainCharacterId = characterId, characterOrder = nextOrder) }
    }

    override fun appendCharacterOrder(characterId: String, existingOrder: List<String>) {
        if (characterId.isBlank()) return
        val base = (_state.value.characterOrder + existingOrder).filter { it.isNotBlank() }.distinct()
        val nextOrder = if (characterId in base) base else base + characterId
        val nextMain = _state.value.mainCharacterId?.takeIf { it.isNotBlank() } ?: nextOrder.firstOrNull()
        _state.update { cur -> cur.copy(mainCharacterId = nextMain, characterOrder = nextOrder) }
    }

    override fun removeCharacterFromOrder(characterId: String) {
        val nextOrder = _state.value.characterOrder.filterNot { it == characterId }
        val nextMain = if (_state.value.mainCharacterId == characterId) nextOrder.firstOrNull() else _state.value.mainCharacterId
        val nextKeepsakes = _state.value.hearthKeepsakes.filterValues { it.characterId != characterId }
        _state.update { cur ->
            cur.copy(
                mainCharacterId = nextMain,
                characterOrder = nextOrder,
                hearthKeepsakes = nextKeepsakes
            )
        }
    }

    override fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        _state.update { cur -> cur.copy(appearance = transform(cur.appearance)) }
    }

    override fun saveProfessionProfile(profile: CharacterProfessionProfile) {
        _state.update { cur -> cur.copy(
            professionProfiles = cur.professionProfiles + (profile.characterId to profile)
        ) }
    }

    override fun addFarmRunLog(log: FarmRunLog) {
        _state.update { cur -> cur.copy(farmRunLogs = listOf(log) + cur.farmRunLogs) }
    }

    override fun saveFarmDropObservations(observations: List<FarmDropObservation>) {
        if (observations.isEmpty()) return
        val merged = _state.value.cachedFarmDrops.toMutableMap()
        observations.forEach { obs ->
            if (obs.farmId.isNotBlank() && isAllowedDropReferenceUrl(obs.sourceReferenceUrl)) {
                merged[obs.farmId] = obs
            }
        }
        _state.update { cur -> cur.copy(cachedFarmDrops = merged) }
    }

    override fun pinGoldPlan(plan: PinnedGoldPlan) {
        val next = listOf(plan) + _state.value.pinnedPlans.filterNot { it.id == plan.id }
        _state.update { cur -> cur.copy(pinnedPlans = next) }
    }

    override fun unpinGoldPlan(planId: String) {
        _state.update { cur -> cur.copy(
            pinnedPlans = cur.pinnedPlans.filterNot { it.id == planId }
        ) }
    }

    override fun saveCampfireSync(key: String, sync: CampfireSync) {
        val existing = _state.value.syncs[key]
        if (existing != null && (
                (sync.gearObserved > 0L && existing.gearObserved > 0L && sync.gearObserved < existing.gearObserved) ||
                    (sync.checked > 0L && existing.checked > 0L && sync.checked < existing.checked)
            )
        ) {
            return
        }
        _state.update { cur -> cur.copy(syncs = cur.syncs + (key to sync)) }
    }

    override fun saveArmoryProfile(record: SavedArmoryProfileRecord?) {
        if (record == null) {
            _state.update { cur -> cur.copy(savedArmoryProfile = null) }
            return
        }
        val key = record.profileStorageKey()
        val existing = key?.let { _state.value.savedArmoryProfiles[it] }
        if (record.isOlderThan(existing)) return
        val cleaned = if (record.characterId != null) {
            _state.value.savedArmoryProfiles.filterNot { (k, v) ->
                k.startsWith("link|") && v.armoryUrl.equals(record.armoryUrl, ignoreCase = true)
            }
        } else {
            _state.value.savedArmoryProfiles
        }
        val nextProfiles = if (key != null) cleaned + (key to record) else cleaned
        val memories = _state.value.campfire.observe(record)
        _state.update { cur -> cur.copy(
            savedArmoryProfile = record,
            savedArmoryProfiles = nextProfiles,
            campfire = memories
        ) }
    }

    override fun removeArmoryProfile(characterId: String) {
        val nextProfiles = _state.value.savedArmoryProfiles.filterNot { (k, v) ->
            k == characterId || v.characterId == characterId
        }
        val nextLegacy = _state.value.savedArmoryProfile?.takeUnless { it.characterId == characterId }
        _state.update { cur -> cur.copy(
            savedArmoryProfile = nextLegacy,
            savedArmoryProfiles = nextProfiles
        ) }
    }

    override fun saveFollowedGuild(record: FollowedGuildRecord) {
        if (record.guildKey.isBlank()) return
        _state.update { cur -> cur.copy(
            followedGuilds = cur.followedGuilds + (record.guildKey to record)
        ) }
    }

    override fun removeFollowedGuild(guildKey: String) {
        if (guildKey.isBlank()) return
        _state.update { cur -> cur.copy(
            followedGuilds = cur.followedGuilds - guildKey
        ) }
    }

    override fun recordGuildRosterObservation(
        snapshot: GuildSnapshot,
        source: GuildChronicleObservationSource
    ) {
        if (snapshot.guildKey.isBlank()) return
        _state.update { cur ->
            val next = GuildChronicle.observeRosterSnapshot(cur.guildChronicle, snapshot, source)
            if (next === cur.guildChronicle || next == cur.guildChronicle) cur
            else cur.copy(guildChronicle = next)
        }
    }

    override fun recordGuildMemberObservation(
        guild: FollowedGuildRecord,
        characterSlug: String,
        characterName: String,
        wowClass: WowClass?,
        verifiedLevel: Int?,
        professions: List<ArmoryProfessionSnapshot>,
        observedAtEpochMs: Long,
        source: GuildChronicleObservationSource
    ) {
        if (guild.guildKey.isBlank() || characterSlug.isBlank()) return
        _state.update { cur ->
            var chronicle = cur.guildChronicle
            if (guild.guildKey !in chronicle.guilds) {
                val seed = guild.baseline ?: guild.latest
                if (seed != null) {
                    val seededSnap = if (seed.observedAtEpochMs <= 0L && guild.followedAtEpochMs > 0L) {
                        seed.copy(observedAtEpochMs = guild.followedAtEpochMs)
                    } else seed
                    chronicle = GuildChronicle.observeRosterSnapshot(
                        chronicle,
                        seededSnap,
                        GuildChronicleObservationSource.LEGACY_MIGRATION
                    )
                }
            }
            val next = GuildChronicle.observeMemberProfile(
                state = chronicle,
                guildKey = guild.guildKey,
                guildName = guild.name,
                region = guild.region,
                ruleset = guild.ruleset,
                faction = guild.faction,
                characterSlug = characterSlug,
                characterName = characterName,
                wowClass = wowClass,
                verifiedLevel = verifiedLevel,
                professions = professions,
                observedAtEpochMs = observedAtEpochMs,
                source = source
            )
            if (next == cur.guildChronicle) cur else cur.copy(guildChronicle = next)
        }
    }

    override fun saveGuildMemberPlanningNote(note: GuildMemberPlanningNote) {
        if (note.memberKey.isBlank()) return
        if (note.isEmpty) {
            removeGuildMemberPlanningNote(note.memberKey)
            return
        }
        _state.update { cur -> cur.copy(
            guildMemberPlanningNotes = cur.guildMemberPlanningNotes + (note.memberKey to note)
        ) }
    }

    override fun removeGuildMemberPlanningNote(memberKey: String) {
        if (memberKey.isBlank()) return
        _state.update { cur -> cur.copy(
            guildMemberPlanningNotes = cur.guildMemberPlanningNotes - memberKey
        ) }
    }

    override fun saveGuildCharacterPairing(pairing: GuildCharacterPairing) {
        if (pairing.guildKey.isBlank() || pairing.activeCharacterId.isBlank()) return
        val key = GuildPlanning.pairingKey(pairing.guildKey, pairing.activeCharacterId)
        if (pairing.isEmpty) {
            removeGuildCharacterPairing(key)
            return
        }
        _state.update { cur -> cur.copy(
            guildPairings = cur.guildPairings + (key to pairing)
        ) }
    }

    override fun removeGuildCharacterPairing(pairingKey: String) {
        if (pairingKey.isBlank()) return
        _state.update { cur -> cur.copy(
            guildPairings = cur.guildPairings - pairingKey
        ) }
    }

    override fun saveCachedGuildMemberProfile(profile: CachedGuildMemberProfile) {
        if (profile.memberKey.isBlank()) return
        val merged = GuildPlanning.mergeCachedProfile(_state.value.cachedGuildMemberProfiles[profile.memberKey], profile)
        _state.update { cur -> cur.copy(
            cachedGuildMemberProfiles = cur.cachedGuildMemberProfiles + (merged.memberKey to merged)
        ) }
    }

    override fun saveVerifiedEnglishItemNames(namesById: Map<Int, String>) {
        if (namesById.isEmpty()) return
        val clean = namesById.filter { (id, name) -> id > 0 && name.isNotBlank() }
        if (clean.isEmpty()) return
        ItemDisplayResolver.registerEnglishNames(clean)
        _state.update { cur -> cur.copy(
            verifiedEnglishItemNames = cur.verifiedEnglishItemNames + clean
        ) }
    }

    override fun saveWowheadReagentLookups(entries: Map<Int, WowheadReagentLookupCacheEntry>) {
        if (entries.isEmpty()) return
        val clean = entries.filterKeys { it > 0 }
        if (clean.isEmpty()) return
        _state.update { cur ->
            cur.copy(wowheadReagentLookups = cur.wowheadReagentLookups + clean)
        }
    }

    override fun recordMaterialVerdictObservations(observations: Map<String, MaterialVerdictObservation>) {
        if (observations.isEmpty()) return
        val next = mergeMaterialVerdictObservations(_state.value.materialVerdictMemory, observations)
        if (next != _state.value.materialVerdictMemory) {
            _state.update { cur -> cur.copy(materialVerdictMemory = next) }
        }
    }

    override fun saveCharacterHearthBaseline(baseline: CharacterHearthBaseline) {
        if (baseline.characterKey.isBlank()) return
        _state.update { cur -> cur.copy(
            characterHearthBaselines = cur.characterHearthBaselines + (baseline.characterKey to baseline)
        ) }
    }

    override fun recordSketchbookMemories(memories: List<SketchbookMemoryRecord>) {
        if (memories.isEmpty()) return
        val merged = mergeSketchbookMemories(_state.value.sketchbookMemories, memories)
        if (merged != _state.value.sketchbookMemories) {
            _state.update { cur -> cur.copy(sketchbookMemories = merged) }
        }
    }

    override fun recordHearthKeepsakes(keepsakes: List<HearthKeepsakeRecord>) {
        if (keepsakes.isEmpty()) return
        val merged = mergeHearthKeepsakes(_state.value.hearthKeepsakes, keepsakes.associateBy { it.id })
        if (merged != _state.value.hearthKeepsakes) {
            _state.update { cur -> cur.copy(hearthKeepsakes = merged) }
        }
    }

    override fun saveEquipmentTenureRecords(records: Map<String, EquipmentTenureRecord>) {
        if (records == _state.value.equipmentTenure) return
        _state.update { cur -> cur.copy(equipmentTenure = records) }
    }

    override fun acknowledgeHearthArrival(arrivalKey: String) {
        if (arrivalKey.isBlank() || arrivalKey in _state.value.acknowledgedArrivalKeys) return
        _state.update { cur -> cur.copy(
            acknowledgedArrivalKeys = mergeAcknowledgedArrivalKeys(cur.acknowledgedArrivalKeys, listOf(arrivalKey)),
            maruGreetingHistory = cur.maruGreetingHistory.acknowledgePresentation(arrivalKey, System.currentTimeMillis())
        ) }
    }

    override fun resumeMaruVisit(nowMs: Long) {
        _state.update { cur -> cur.copy(maruGreetingHistory = cur.resumedMaruHistory(nowMs)) }
    }

    override fun pauseMaruVisit(nowMs: Long) {
        _state.update { cur ->
            cur.copy(maruGreetingHistory = cur.maruGreetingHistory.let { it.copy(visit = it.visit?.paused(nowMs)) })
        }
    }

    override fun recordMaruPresentation(shown: MaruPresentationRecord) {
        _state.update { cur -> cur.copy(maruGreetingHistory = cur.maruGreetingHistory.recordPresentation(shown)) }
    }

    override fun markGuildEventSeen(eventKey: String) {
        if (eventKey.isBlank() || eventKey == _state.value.lastSeenGuildEventKey) return
        _state.update { cur -> cur.copy(lastSeenGuildEventKey = eventKey) }
    }

    override fun markAppOpened(epochMs: Long) {
        if (epochMs <= 0L) return
        val dayStamp = HearthCompanion.formatUtcDayStamp(epochMs)
        _state.update { cur ->
            val prev = cur.lastAppOpenEpochMs ?: 0L
            val nextLastOpen = if (epochMs > prev) epochMs else cur.lastAppOpenEpochMs
            val nextDays = if (dayStamp.isNotBlank() && dayStamp !in cur.hearthVisitDays) {
                (cur.hearthVisitDays + dayStamp).sorted().toSet()
            } else {
                cur.hearthVisitDays
            }
            cur.copy(lastAppOpenEpochMs = nextLastOpen, hearthVisitDays = nextDays)
        }
    }

    override fun recordMaruGreeting(
        lineId: String?,
        ideaGroup: String?,
        isSilence: Boolean,
        epochMs: Long,
        countsTowardAmbientSilence: Boolean
    ) {
        _state.update { cur ->
            val next = cur.maruGreetingHistory.recordShown(
                lineId = lineId,
                ideaGroup = ideaGroup,
                isSilence = isSilence,
                epochMs = epochMs,
                countsTowardAmbientSilence = countsTowardAmbientSilence
            )
            if (next == cur.maruGreetingHistory) cur else cur.copy(maruGreetingHistory = next)
        }
    }

    override fun mergeTransferPersonalState(
        incoming: PersonalLocalState,
        presence: TransferPersonalPresence,
        nowMs: Long
    ) {
        _state.value = mergePersonalStateIdempotent(_state.value, incoming, presence, referenceNowMs = nowMs)
    }

    override fun updateCloudBackupMetadata(transform: (CloudBackupMetadata) -> CloudBackupMetadata) {
        _state.update { cur -> cur.copy(cloudBackup = transform(cur.cloudBackup)) }
    }

    override fun saveLinkedLuaFiles(files: List<LinkedLuaFile>) {
        val cleaned = normalizeLinkedLuaFiles(files)
        _state.update { cur -> cur.copy(linkedLuaFiles = cleaned) }
    }

    override fun upsertLinkedLuaFiles(incoming: List<LinkedLuaFile>) {
        _state.update { cur ->
            cur.copy(linkedLuaFiles = upsertLinkedLuaFilesList(cur.linkedLuaFiles, incoming))
        }
    }

    override fun updateLinkedLuaFile(uriString: String, transform: (LinkedLuaFile) -> LinkedLuaFile) {
        if (uriString.isBlank()) return
        _state.update { cur ->
            val updated = cur.linkedLuaFiles.map { entry ->
                if (entry.uriString == uriString) transform(entry) else entry
            }
            cur.copy(linkedLuaFiles = normalizeLinkedLuaFiles(updated))
        }
    }

    override fun removeLinkedLuaFile(uriString: String) {
        if (uriString.isBlank()) return
        _state.update { cur ->
            cur.copy(linkedLuaFiles = cur.linkedLuaFiles.filterNot { it.uriString == uriString })
        }
    }

    override fun saveSyndicatorSnapshot(snapshot: SyndicatorCharacterSnapshot) {
        if (snapshot.characterId.isBlank()) return
        _state.update { cur ->
            cur.copy(syndicatorSnapshots = cur.syndicatorSnapshots + (snapshot.characterId to snapshot))
        }
    }

    override fun saveJournalatorStatsSnapshot(snapshot: JournalatorStatsSnapshot?) {
        _state.update { cur -> cur.copy(journalatorStatsSnapshot = snapshot) }
    }

    override fun saveAttuneSnapshot(snapshot: AttuneSnapshot?) {
        _state.update { cur -> cur.copy(attuneSnapshot = snapshot) }
    }

    override fun saveAttunePackage(pkg: AttuneDefinitionPackage?) {
        _state.update { cur -> cur.copy(attunePackage = pkg) }
    }

    override fun skipAttuneChain(characterId: String, chainId: String) {
        val cleanChain = chainId.trim()
        if (characterId.isBlank() || cleanChain.isEmpty()) return
        val existing = _state.value.skippedAttuneChainIds[characterId].orEmpty()
        _state.update { cur ->
            cur.copy(skippedAttuneChainIds = cur.skippedAttuneChainIds + (characterId to (existing + cleanChain)))
        }
    }

    override fun unskipAttuneChain(characterId: String, chainId: String) {
        val cleanChain = chainId.trim()
        if (characterId.isBlank() || cleanChain.isEmpty()) return
        val next = _state.value.skippedAttuneChainIds[characterId].orEmpty() - cleanChain
        _state.update { cur ->
            val updated = if (next.isEmpty()) {
                cur.skippedAttuneChainIds - characterId
            } else {
                cur.skippedAttuneChainIds + (characterId to next)
            }
            cur.copy(skippedAttuneChainIds = updated)
        }
    }

    override fun clearSkippedAttuneChains(characterId: String) {
        if (characterId.isBlank()) return
        _state.update { cur ->
            cur.copy(skippedAttuneChainIds = cur.skippedAttuneChainIds - characterId)
        }
    }

    override fun updateMarketRadar(transform: (MarketRadarPreferences) -> MarketRadarPreferences) {
        _state.update { cur ->
            val updated = transform(cur.marketRadar)
            if (updated.pinnedItemIds != cur.marketRadar.pinnedItemIds) {
                val syncedWatched = syncWatchedItemsForRadarPins(cur.watchedItems, updated.pinnedItemIds)
                cur.copy(
                    watchedItems = syncedWatched,
                    marketRadar = updated.copy(pinnedItemIds = syncedWatched.map { it.itemId }.toSet())
                )
            } else {
                cur.copy(marketRadar = updated)
            }
        }
    }

    override fun saveWatchedItem(record: WatchedItemRecord) {
        if (record.itemId <= 0) return
        updateWatchedItems { cur ->
            (listOf(record) + cur.filterNot { it.itemId == record.itemId }).take(80)
        }
    }

    override fun removeWatchedItem(itemId: Int) {
        updateWatchedItems { cur -> cur.filterNot { it.itemId == itemId } }
    }

    override fun updateWatchedItems(transform: (List<WatchedItemRecord>) -> List<WatchedItemRecord>) {
        _state.update { cur ->
            val updated = transform(cur.watchedItems).distinctBy { it.itemId }.take(80)
            cur.copy(
                watchedItems = updated,
                marketRadar = cur.marketRadar.copy(pinnedItemIds = updated.map { it.itemId }.toSet())
            )
        }
    }

    override fun savePoisePackage(pkg: PoiseWeightPackage?) {
        _state.update { cur -> cur.copy(poisePackage = pkg) }
    }

    override fun setCharacterPoiseSelection(characterId: String, selection: CharacterPoiseSelection) {
        if (characterId.isBlank()) return
        _state.update { cur ->
            cur.copy(poiseSelectionsByCharId = cur.poiseSelectionsByCharId + (characterId to selection))
        }
    }

    override fun recordSourceFreshness(entry: PersistedSourceFreshness) {
        if (entry.scopeKey.isBlank() || entry.sourceId.isBlank()) return
        _state.update { cur ->
            val merged = mergePersistedSourceFreshness(cur.sourceFreshness[entry.scopeKey], entry)
            cur.copy(sourceFreshness = cur.sourceFreshness + (entry.scopeKey to merged))
        }
    }
}

/**
 * Private, device-local SharedPreferences store for Appearance settings, character professions,
 * recipes, owned reagents, per-character remembered official Armory profiles, cached drop-rate
 * observations, optional Google backup metadata, preserved legacy farm run logs, Campfire memory,
 * and offline pinned plans.
 */
class SharedPreferencesPersonalStore(
    private val prefs: SharedPreferences,
    private val sketchbookArchiveFile: File? = null,
    private val guildChronicleArchiveFile: File? = null
) : PersonalStore {

    constructor(context: Context, prefsName: String = DEFAULT_PREFS_NAME) : this(
        prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE),
        sketchbookArchiveFile = sketchbookArchiveFileFor(context, prefsName),
        guildChronicleArchiveFile = guildChronicleArchiveFileFor(context, prefsName)
    )

    private val sketchbookIoLock = Any()
    private val guildChronicleIoLock = Any()

    private val _state = MutableStateFlow(loadFromPrefs())
    override val state: StateFlow<PersonalLocalState> = _state.asStateFlow()

    override fun setEnchantReminders(enabled: Boolean) {
        _state.update { cur -> cur.copy(enchantReminders = enabled) }
        prefs.edit().putBoolean("reminders.enchants", enabled).apply()
    }

    override fun setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled: Boolean) {
        _state.update { cur -> cur.copy(ignoreRareTrinketsRingsRelicsForUpgradePrompts = enabled) }
        prefs.edit().putBoolean(KEY_IGNORE_RARE_TRINKETS_RINGS_RELICS, enabled).apply()
    }

    override fun setLevelingSelection(characterId: String, names: Set<String>) {
        _state.update { cur -> cur.copy(levelingSelections = cur.levelingSelections + (characterId to names)) }
        prefs.edit().putStringSet("leveling.selection.$characterId", names).apply()
    }

    override fun setPlayIntent(characterId: String, intent: CharacterPlayIntent) {
        _state.update { cur -> cur.copy(playIntents = cur.playIntents + (characterId to intent)) }
        prefs.edit().putString("$PREFIX_PLAY_INTENT$characterId", intent.name).apply()
    }

    override fun ignoreCampfireFind(characterId: String, itemId: Int) {
        if (characterId.isBlank() || itemId <= 0) return
        val next = _state.value.ignoredFindItemIds[characterId].orEmpty() + itemId
        _state.update { cur -> cur.copy(
            ignoredFindItemIds = cur.ignoredFindItemIds + (characterId to next)
        ) }
        prefs.edit()
            .putString("$PREFIX_IGNORED_FINDS$characterId", JSONArray(next.sorted()).toString())
            .apply()
    }

    override fun clearIgnoredCampfireFinds(characterId: String) {
        if (characterId.isBlank()) return
        _state.update { cur -> cur.copy(
            ignoredFindItemIds = cur.ignoredFindItemIds - characterId
        ) }
        prefs.edit().remove("$PREFIX_IGNORED_FINDS$characterId").apply()
    }

    override fun setMainCharacter(characterId: String, existingOrder: List<String>) {
        if (characterId.isBlank()) return
        val base = (_state.value.characterOrder + existingOrder).filter { it.isNotBlank() }.distinct()
        val nextOrder = listOf(characterId) + base.filterNot { it == characterId }
        _state.update { cur -> cur.copy(mainCharacterId = characterId, characterOrder = nextOrder) }
        prefs.edit()
            .putString(KEY_MAIN_CHARACTER_ID, characterId)
            .putString(KEY_CHARACTER_ORDER, JSONArray(nextOrder).toString())
            .apply()
    }

    override fun appendCharacterOrder(characterId: String, existingOrder: List<String>) {
        if (characterId.isBlank()) return
        val base = (_state.value.characterOrder + existingOrder).filter { it.isNotBlank() }.distinct()
        val nextOrder = if (characterId in base) base else base + characterId
        val nextMain = _state.value.mainCharacterId?.takeIf { it.isNotBlank() } ?: nextOrder.firstOrNull()
        _state.update { cur -> cur.copy(mainCharacterId = nextMain, characterOrder = nextOrder) }
        val editor = prefs.edit().putString(KEY_CHARACTER_ORDER, JSONArray(nextOrder).toString())
        if (nextMain != null) editor.putString(KEY_MAIN_CHARACTER_ID, nextMain)
        editor.apply()
    }

    override fun removeCharacterFromOrder(characterId: String) {
        val nextOrder = _state.value.characterOrder.filterNot { it == characterId }
        val nextMain = if (_state.value.mainCharacterId == characterId) nextOrder.firstOrNull() else _state.value.mainCharacterId
        val nextKeepsakes = _state.value.hearthKeepsakes.filterValues { it.characterId != characterId }
        val keepsakesChanged = nextKeepsakes.size != _state.value.hearthKeepsakes.size
        _state.update { cur ->
            cur.copy(
                mainCharacterId = nextMain,
                characterOrder = nextOrder,
                hearthKeepsakes = nextKeepsakes
            )
        }
        val editor = prefs.edit().putString(KEY_CHARACTER_ORDER, JSONArray(nextOrder).toString())
        if (nextMain == null) editor.remove(KEY_MAIN_CHARACTER_ID) else editor.putString(KEY_MAIN_CHARACTER_ID, nextMain)
        if (keepsakesChanged) {
            editor.putString(KEY_HEARTH_KEEPSAKES, encodeHearthKeepsakes(nextKeepsakes))
        }
        editor.apply()
    }

    override fun saveVerifiedEnglishItemNames(namesById: Map<Int, String>) {
        if (namesById.isEmpty()) return
        val clean = namesById.filter { (id, name) -> id > 0 && name.isNotBlank() }
        if (clean.isEmpty()) return
        ItemDisplayResolver.registerEnglishNames(clean)
        val merged = _state.value.verifiedEnglishItemNames + clean
        _state.update { cur -> cur.copy(verifiedEnglishItemNames = merged) }
        val obj = JSONObject()
        merged.forEach { (id, name) -> obj.put(id.toString(), name) }
        prefs.edit().putString(KEY_ENGLISH_ITEM_NAMES, obj.toString()).apply()
    }

    override fun saveWowheadReagentLookups(entries: Map<Int, WowheadReagentLookupCacheEntry>) {
        if (entries.isEmpty()) return
        val clean = entries.filterKeys { it > 0 }
        if (clean.isEmpty()) return
        val merged = _state.value.wowheadReagentLookups + clean
        _state.update { cur -> cur.copy(wowheadReagentLookups = merged) }
        prefs.edit().putString(KEY_WOWHEAD_REAGENT_LOOKUPS, encodeWowheadReagentLookups(merged)).apply()
    }

    override fun updateAppearance(transform: (AppearanceSettings) -> AppearanceSettings) {
        val updated = transform(_state.value.appearance)
        _state.update { cur -> cur.copy(appearance = updated) }
        prefs.edit()
            .putBoolean(KEY_USE_CLASS_COLOR, updated.useClassColor)
            .putBoolean(KEY_MATCH_MARU_LOOK, updated.matchMaruClassLook)
            .putBoolean(KEY_DARK_THEME, updated.darkTheme)
            .putBoolean(KEY_SHOW_RESET_TIMERS, updated.showResetTimers)
            .putString(KEY_FONT_CHOICE, updated.fontChoice.storageKey)
            .apply()
    }

    override fun saveProfessionProfile(profile: CharacterProfessionProfile) {
        val updated = _state.value.professionProfiles + (profile.characterId to profile)
        _state.update { cur -> cur.copy(professionProfiles = updated) }
        prefs.edit()
            .putString(KEY_PROFESSION_PROFILES, encodeProfessionProfiles(updated))
            .apply()
    }

    override fun addFarmRunLog(log: FarmRunLog) {
        val updated = (listOf(log) + _state.value.farmRunLogs).take(120)
        _state.update { cur -> cur.copy(farmRunLogs = updated) }
        prefs.edit()
            .putString(KEY_FARM_RUN_LOGS, encodeFarmRunLogs(updated))
            .apply()
    }

    override fun saveFarmDropObservations(observations: List<FarmDropObservation>) {
        if (observations.isEmpty()) return
        val updated = _state.value.cachedFarmDrops.toMutableMap()
        observations.forEach { obs ->
            if (obs.farmId.isNotBlank() && isAllowedDropReferenceUrl(obs.sourceReferenceUrl)) {
                updated[obs.farmId] = obs
            }
        }
        _state.update { cur -> cur.copy(cachedFarmDrops = updated) }
        prefs.edit()
            .putString(KEY_CACHED_FARM_DROPS, encodeFarmDropObservations(updated))
            .apply()
    }

    override fun pinGoldPlan(plan: PinnedGoldPlan) {
        val updated = (listOf(plan) + _state.value.pinnedPlans.filterNot { it.id == plan.id }).take(40)
        _state.update { cur -> cur.copy(pinnedPlans = updated) }
        prefs.edit()
            .putString(KEY_PINNED_PLANS, encodePinnedPlans(updated))
            .apply()
    }

    override fun unpinGoldPlan(planId: String) {
        val updated = _state.value.pinnedPlans.filterNot { it.id == planId }
        _state.update { cur -> cur.copy(pinnedPlans = updated) }
        prefs.edit()
            .putString(KEY_PINNED_PLANS, encodePinnedPlans(updated))
            .apply()
    }

    override fun saveCampfireSync(key: String, sync: CampfireSync) {
        val existing = _state.value.syncs[key]
        if (existing != null && (
                (sync.gearObserved > 0L && existing.gearObserved > 0L && sync.gearObserved < existing.gearObserved) ||
                    (sync.checked > 0L && existing.checked > 0L && sync.checked < existing.checked)
            )
        ) {
            return
        }
        val json = encodeCampfireSyncJson(sync, ::encodeCharacter)
        prefs.edit().putString("session.v1.$key", json.toString()).apply()
        _state.update { it.copy(syncs = it.syncs + (key to sync)) }
    }

    override fun saveArmoryProfile(record: SavedArmoryProfileRecord?) {
        if (record == null) {
            _state.update { cur -> cur.copy(savedArmoryProfile = null) }
            prefs.edit().remove(KEY_SAVED_ARMORY_PROFILE).apply()
            return
        }
        val key = record.profileStorageKey()
        val existing = key?.let { _state.value.savedArmoryProfiles[it] }
        if (record.isOlderThan(existing)) return

        val editor = prefs.edit()
        val staleLinkKeys = if (record.characterId != null) {
            _state.value.savedArmoryProfiles.filter { (k, v) ->
                k.startsWith("link|") && v.armoryUrl.equals(record.armoryUrl, ignoreCase = true)
            }.keys
        } else {
            emptySet()
        }
        staleLinkKeys.forEach { editor.remove("$PREFIX_ARMORY_PROFILE_V2$it") }

        val cleaned = _state.value.savedArmoryProfiles - staleLinkKeys
        val nextProfiles = if (key != null) cleaned + (key to record) else cleaned
        val memories = _state.value.campfire.observe(record)
        _state.update { cur -> cur.copy(
            savedArmoryProfile = record,
            savedArmoryProfiles = nextProfiles,
            campfire = memories
        ) }
        record.cachedCharacter?.let { hero ->
            val memKey = CampfireMemory.key(hero)
            memories[memKey]?.let { memory ->
                editor.putString(
                    "campfire.v1.$memKey",
                    JSONObject()
                        .put("latest", encodeCharacter(memory.latest))
                        .put("previous", memory.previous?.let(::encodeCharacter) ?: JSONObject.NULL)
                        .put("url", memory.armoryUrl ?: JSONObject.NULL)
                        .put("observed", memory.observed)
                        .put("spec", EquipmentTenureRules.normalizeSpec(memory.spec))
                        .put("previousSpec", EquipmentTenureRules.normalizeSpec(memory.previousSpec))
                        .toString()
                )
            }
        }
        val encoded = encodeSavedArmoryProfile(record)
        if (key != null) {
            editor.putString("$PREFIX_ARMORY_PROFILE_V2$key", encoded)
        }
        editor.putString(KEY_SAVED_ARMORY_PROFILE, encoded)
        editor.apply()
    }

    override fun removeArmoryProfile(characterId: String) {
        val removedKeys = _state.value.savedArmoryProfiles.filter { (k, v) ->
            k == characterId || v.characterId == characterId
        }.keys
        val nextProfiles = _state.value.savedArmoryProfiles - removedKeys
        val clearLegacy = _state.value.savedArmoryProfile?.characterId == characterId
        val nextLegacy = if (clearLegacy) nextProfiles.values.firstOrNull() else _state.value.savedArmoryProfile
        _state.update { cur -> cur.copy(
            savedArmoryProfile = nextLegacy,
            savedArmoryProfiles = nextProfiles
        ) }
        val editor = prefs.edit()
        removedKeys.forEach { editor.remove("$PREFIX_ARMORY_PROFILE_V2$it") }
        if (clearLegacy) {
            if (nextLegacy == null) editor.remove(KEY_SAVED_ARMORY_PROFILE)
            else editor.putString(KEY_SAVED_ARMORY_PROFILE, encodeSavedArmoryProfile(nextLegacy))
        }
        editor.apply()
    }

    override fun saveFollowedGuild(record: FollowedGuildRecord) {
        if (record.guildKey.isBlank()) return
        _state.update { cur -> cur.copy(
            followedGuilds = cur.followedGuilds + (record.guildKey to record)
        ) }
        prefs.edit()
            .putString("$PREFIX_FOLLOWED_GUILD${record.guildKey}", encodeFollowedGuildRecord(record).toString())
            .apply()
    }

    override fun removeFollowedGuild(guildKey: String) {
        if (guildKey.isBlank()) return
        _state.update { cur -> cur.copy(
            followedGuilds = cur.followedGuilds - guildKey
        ) }
        prefs.edit().remove("$PREFIX_FOLLOWED_GUILD$guildKey").apply()
    }

    override fun recordGuildRosterObservation(
        snapshot: GuildSnapshot,
        source: GuildChronicleObservationSource
    ) {
        if (snapshot.guildKey.isBlank()) return
        val current = _state.value.guildChronicle
        val next = GuildChronicle.observeRosterSnapshot(current, snapshot, source)
        if (next == current) return
        _state.update { cur -> cur.copy(guildChronicle = next) }
        persistGuildChronicle(next)
    }

    override fun recordGuildMemberObservation(
        guild: FollowedGuildRecord,
        characterSlug: String,
        characterName: String,
        wowClass: WowClass?,
        verifiedLevel: Int?,
        professions: List<ArmoryProfessionSnapshot>,
        observedAtEpochMs: Long,
        source: GuildChronicleObservationSource
    ) {
        if (guild.guildKey.isBlank() || characterSlug.isBlank()) return
        val current = _state.value.guildChronicle
        var chronicle = current
        if (guild.guildKey !in chronicle.guilds) {
            val seed = guild.baseline ?: guild.latest
            if (seed != null) {
                val seededSnap = if (seed.observedAtEpochMs <= 0L && guild.followedAtEpochMs > 0L) {
                    seed.copy(observedAtEpochMs = guild.followedAtEpochMs)
                } else seed
                chronicle = GuildChronicle.observeRosterSnapshot(
                    chronicle,
                    seededSnap,
                    GuildChronicleObservationSource.LEGACY_MIGRATION
                )
            }
        }
        val next = GuildChronicle.observeMemberProfile(
            state = chronicle,
            guildKey = guild.guildKey,
            guildName = guild.name,
            region = guild.region,
            ruleset = guild.ruleset,
            faction = guild.faction,
            characterSlug = characterSlug,
            characterName = characterName,
            wowClass = wowClass,
            verifiedLevel = verifiedLevel,
            professions = professions,
            observedAtEpochMs = observedAtEpochMs,
            source = source
        )
        if (next == current) return
        _state.update { cur -> cur.copy(guildChronicle = next) }
        persistGuildChronicle(next)
    }

    override fun saveGuildMemberPlanningNote(note: GuildMemberPlanningNote) {
        if (note.memberKey.isBlank()) return
        if (note.isEmpty) {
            removeGuildMemberPlanningNote(note.memberKey)
            return
        }
        _state.update { cur -> cur.copy(
            guildMemberPlanningNotes = cur.guildMemberPlanningNotes + (note.memberKey to note)
        ) }
        prefs.edit()
            .putString("$PREFIX_GUILD_MEMBER_NOTE${note.memberKey}", encodeGuildMemberPlanningNoteJson(note).toString())
            .apply()
    }

    override fun removeGuildMemberPlanningNote(memberKey: String) {
        if (memberKey.isBlank()) return
        _state.update { cur -> cur.copy(
            guildMemberPlanningNotes = cur.guildMemberPlanningNotes - memberKey
        ) }
        prefs.edit().remove("$PREFIX_GUILD_MEMBER_NOTE$memberKey").apply()
    }

    override fun saveGuildCharacterPairing(pairing: GuildCharacterPairing) {
        if (pairing.guildKey.isBlank() || pairing.activeCharacterId.isBlank()) return
        val key = GuildPlanning.pairingKey(pairing.guildKey, pairing.activeCharacterId)
        if (pairing.isEmpty) {
            removeGuildCharacterPairing(key)
            return
        }
        _state.update { cur -> cur.copy(
            guildPairings = cur.guildPairings + (key to pairing)
        ) }
        prefs.edit()
            .putString("$PREFIX_GUILD_PAIRING$key", encodeGuildCharacterPairingJson(pairing).toString())
            .apply()
    }

    override fun removeGuildCharacterPairing(pairingKey: String) {
        if (pairingKey.isBlank()) return
        _state.update { cur -> cur.copy(
            guildPairings = cur.guildPairings - pairingKey
        ) }
        prefs.edit().remove("$PREFIX_GUILD_PAIRING$pairingKey").apply()
    }

    override fun saveCachedGuildMemberProfile(profile: CachedGuildMemberProfile) {
        if (profile.memberKey.isBlank()) return
        val merged = GuildPlanning.mergeCachedProfile(_state.value.cachedGuildMemberProfiles[profile.memberKey], profile)
        _state.update { cur -> cur.copy(
            cachedGuildMemberProfiles = cur.cachedGuildMemberProfiles + (merged.memberKey to merged)
        ) }
        prefs.edit()
            .putString("$PREFIX_GUILD_MEMBER_PROFILE${merged.memberKey}", encodeCachedGuildMemberProfileJson(merged).toString())
            .apply()
    }

    override fun recordMaterialVerdictObservations(observations: Map<String, MaterialVerdictObservation>) {
        if (observations.isEmpty()) return
        val next = mergeMaterialVerdictObservations(_state.value.materialVerdictMemory, observations)
        if (next == _state.value.materialVerdictMemory) return
        _state.update { cur -> cur.copy(materialVerdictMemory = next) }
        prefs.edit().putString(KEY_MATERIAL_VERDICT_MEMORY, encodeMaterialVerdictMemory(next)).apply()
    }

    override fun saveCharacterHearthBaseline(baseline: CharacterHearthBaseline) {
        if (baseline.characterKey.isBlank()) return
        val next = _state.value.characterHearthBaselines + (baseline.characterKey to baseline)
        _state.update { cur -> cur.copy(characterHearthBaselines = next) }
        prefs.edit().putString("$PREFIX_HEARTH_BASELINE${baseline.characterKey}", encodeCharacterHearthBaselineJson(baseline).toString()).apply()
    }

    override fun recordSketchbookMemories(memories: List<SketchbookMemoryRecord>) {
        if (memories.isEmpty()) return
        val merged = mergeSketchbookMemories(_state.value.sketchbookMemories, memories)
        if (merged == _state.value.sketchbookMemories) return
        _state.update { cur -> cur.copy(sketchbookMemories = merged) }
        persistSketchbookMemories(merged)
    }

    override fun recordHearthKeepsakes(keepsakes: List<HearthKeepsakeRecord>) {
        if (keepsakes.isEmpty()) return
        val merged = mergeHearthKeepsakes(_state.value.hearthKeepsakes, keepsakes.associateBy { it.id })
        if (merged == _state.value.hearthKeepsakes) return
        _state.update { cur -> cur.copy(hearthKeepsakes = merged) }
        prefs.edit().putString(KEY_HEARTH_KEEPSAKES, encodeHearthKeepsakes(merged)).apply()
    }

    override fun saveEquipmentTenureRecords(records: Map<String, EquipmentTenureRecord>) {
        if (records == _state.value.equipmentTenure) return
        _state.update { cur -> cur.copy(equipmentTenure = records) }
        prefs.edit().putString(KEY_EQUIPMENT_TENURE, encodeEquipmentTenureMapJson(records)).apply()
    }

    override fun acknowledgeHearthArrival(arrivalKey: String) {
        if (arrivalKey.isBlank() || arrivalKey in _state.value.acknowledgedArrivalKeys) return
        val next = mergeAcknowledgedArrivalKeys(_state.value.acknowledgedArrivalKeys, listOf(arrivalKey))
        _state.update { cur -> cur.copy(acknowledgedArrivalKeys = next) }
        // Kept in the order they were acknowledged, because the oldest are the ones dropped later.
        prefs.edit().putString(KEY_ACK_ARRIVALS, JSONArray(next.toList()).toString()).apply()
        updateMaruHistory { it.maruGreetingHistory.acknowledgePresentation(arrivalKey, System.currentTimeMillis()) }
    }

    override fun resumeMaruVisit(nowMs: Long) = updateMaruHistory { it.resumedMaruHistory(nowMs) }

    override fun pauseMaruVisit(nowMs: Long) =
        updateMaruHistory { state -> state.maruGreetingHistory.let { it.copy(visit = it.visit?.paused(nowMs)) } }

    override fun recordMaruPresentation(shown: MaruPresentationRecord) =
        updateMaruHistory { it.maruGreetingHistory.recordPresentation(shown) }

    private fun updateMaruHistory(change: (PersonalLocalState) -> MaruGreetingMemory) {
        val before = _state.value.maruGreetingHistory
        _state.update { cur -> cur.copy(maruGreetingHistory = change(cur)) }
        val after = _state.value.maruGreetingHistory
        if (after != before) {
            prefs.edit().putString(KEY_MARU_GREETING_HISTORY, encodeMaruGreetingMemoryJson(after).toString()).apply()
        }
    }

    override fun markGuildEventSeen(eventKey: String) {
        if (eventKey.isBlank() || eventKey == _state.value.lastSeenGuildEventKey) return
        _state.update { cur -> cur.copy(lastSeenGuildEventKey = eventKey) }
        prefs.edit().putString(KEY_LAST_SEEN_GUILD_EVENT_KEY, eventKey).apply()
    }

    override fun markAppOpened(epochMs: Long) {
        if (epochMs <= 0L) return
        val dayStamp = HearthCompanion.formatUtcDayStamp(epochMs)
        val cur = _state.value
        val prev = cur.lastAppOpenEpochMs ?: 0L
        val lastOpenChanged = epochMs > prev
        val daysChanged = dayStamp.isNotBlank() && dayStamp !in cur.hearthVisitDays
        if (!lastOpenChanged && !daysChanged) return
        val nextDays = if (daysChanged) {
            (cur.hearthVisitDays + dayStamp).sorted().toSet()
        } else {
            cur.hearthVisitDays
        }
        val nextLastOpen = if (lastOpenChanged) epochMs else cur.lastAppOpenEpochMs
        _state.update { it.copy(lastAppOpenEpochMs = nextLastOpen, hearthVisitDays = nextDays) }
        val editor = prefs.edit()
        if (lastOpenChanged) editor.putLong(KEY_LAST_APP_OPEN_MS, epochMs)
        if (daysChanged) editor.putString(KEY_HEARTH_VISIT_DAYS, JSONArray(nextDays.sorted()).toString())
        editor.apply()
    }

    override fun recordMaruGreeting(
        lineId: String?,
        ideaGroup: String?,
        isSilence: Boolean,
        epochMs: Long,
        countsTowardAmbientSilence: Boolean
    ) {
        val current = _state.value.maruGreetingHistory
        val next = current.recordShown(
            lineId = lineId,
            ideaGroup = ideaGroup,
            isSilence = isSilence,
            epochMs = epochMs,
            countsTowardAmbientSilence = countsTowardAmbientSilence
        )
        if (next == current) return
        _state.update { cur -> cur.copy(maruGreetingHistory = next) }
        prefs.edit().putString(KEY_MARU_GREETING_HISTORY, encodeMaruGreetingMemoryJson(next).toString()).apply()
    }

    override fun mergeTransferPersonalState(
        incoming: PersonalLocalState,
        presence: TransferPersonalPresence,
        nowMs: Long
    ) {
        val merged = mergePersonalStateIdempotent(_state.value, incoming, presence, referenceNowMs = nowMs)
        _state.value = merged
        persistFullState(merged)
    }

    private fun persistFullState(state: PersonalLocalState) {
        val editor = prefs.edit()
        editor.putBoolean("reminders.enchants", state.enchantReminders)
        editor.putBoolean(
            KEY_IGNORE_RARE_TRINKETS_RINGS_RELICS,
            state.ignoreRareTrinketsRingsRelicsForUpgradePrompts
        )
        editor.putBoolean(KEY_USE_CLASS_COLOR, state.appearance.useClassColor)
        editor.putBoolean(KEY_MATCH_MARU_LOOK, state.appearance.matchMaruClassLook)
        editor.putBoolean(KEY_DARK_THEME, state.appearance.darkTheme)
        editor.putBoolean(KEY_SHOW_RESET_TIMERS, state.appearance.showResetTimers)
        editor.putString(KEY_FONT_CHOICE, state.appearance.fontChoice.storageKey)
        if (state.mainCharacterId.isNullOrBlank()) editor.remove(KEY_MAIN_CHARACTER_ID)
        else editor.putString(KEY_MAIN_CHARACTER_ID, state.mainCharacterId)
        editor.putString(KEY_CHARACTER_ORDER, JSONArray(state.characterOrder).toString())

        state.levelingSelections.forEach { (charId, set) ->
            editor.putStringSet("leveling.selection.$charId", set)
        }
        state.playIntents.forEach { (charId, intent) ->
            editor.putString("$PREFIX_PLAY_INTENT$charId", intent.name)
        }
        state.ignoredFindItemIds.forEach { (charId, ids) ->
            if (ids.isNotEmpty()) {
                editor.putString("$PREFIX_IGNORED_FINDS$charId", JSONArray(ids.sorted()).toString())
            }
        }
        state.skippedAttuneChainIds.forEach { (charId, ids) ->
            if (ids.isNotEmpty()) {
                editor.putString("$PREFIX_SKIPPED_ATTUNE_CHAINS$charId", JSONArray(ids.sorted()).toString())
            }
        }
        state.followedGuilds.forEach { (key, record) ->
            editor.putString("$PREFIX_FOLLOWED_GUILD$key", encodeFollowedGuildRecord(record).toString())
        }
        state.guildMemberPlanningNotes.forEach { (key, note) ->
            editor.putString("$PREFIX_GUILD_MEMBER_NOTE$key", encodeGuildMemberPlanningNoteJson(note).toString())
        }
        state.guildPairings.forEach { (key, pairing) ->
            editor.putString("$PREFIX_GUILD_PAIRING$key", encodeGuildCharacterPairingJson(pairing).toString())
        }
        state.cachedGuildMemberProfiles.forEach { (key, profile) ->
            editor.putString("$PREFIX_GUILD_MEMBER_PROFILE$key", encodeCachedGuildMemberProfileJson(profile).toString())
        }
        state.campfire.forEach { (memKey, memory) ->
            editor.putString(
                "campfire.v1.$memKey",
                JSONObject()
                    .put("latest", encodeCharacter(memory.latest))
                    .put("previous", memory.previous?.let(::encodeCharacter) ?: JSONObject.NULL)
                    .put("url", memory.armoryUrl ?: JSONObject.NULL)
                    .put("observed", memory.observed)
                    .put("spec", EquipmentTenureRules.normalizeSpec(memory.spec))
                    .put("previousSpec", EquipmentTenureRules.normalizeSpec(memory.previousSpec))
                    .toString()
            )
        }
        state.syncs.forEach { (syncKey, sync) ->
            editor.putString("session.v1.$syncKey", encodeCampfireSync(sync).toString())
        }
        state.savedArmoryProfiles.forEach { (key, record) ->
            editor.putString("$PREFIX_ARMORY_PROFILE_V2$key", encodeSavedArmoryProfile(record))
        }
        state.savedArmoryProfile?.let {
            editor.putString(KEY_SAVED_ARMORY_PROFILE, encodeSavedArmoryProfile(it))
        }
        editor.putString(KEY_PROFESSION_PROFILES, encodeProfessionProfiles(state.professionProfiles))
        editor.putString(KEY_FARM_RUN_LOGS, encodeFarmRunLogs(state.farmRunLogs))
        editor.putString(KEY_PINNED_PLANS, encodePinnedPlans(state.pinnedPlans))
        editor.putString(KEY_MATERIAL_VERDICT_MEMORY, encodeMaterialVerdictMemory(state.materialVerdictMemory))
        state.characterHearthBaselines.forEach { (key, base) ->
            editor.putString("$PREFIX_HEARTH_BASELINE$key", encodeCharacterHearthBaselineJson(base).toString())
        }
        persistSketchbookMemories(state.sketchbookMemories, editor)
        persistGuildChronicle(state.guildChronicle, editor)
        editor.putString(KEY_HEARTH_KEEPSAKES, encodeHearthKeepsakes(state.hearthKeepsakes))
        if (state.equipmentTenure.isNotEmpty()) {
            editor.putString(KEY_EQUIPMENT_TENURE, encodeEquipmentTenureMapJson(state.equipmentTenure))
        }
        editor.putString(KEY_ACK_ARRIVALS, JSONArray(state.acknowledgedArrivalKeys.toList()).toString())
        if (state.lastSeenGuildEventKey.isNullOrBlank()) editor.remove(KEY_LAST_SEEN_GUILD_EVENT_KEY)
        else editor.putString(KEY_LAST_SEEN_GUILD_EVENT_KEY, state.lastSeenGuildEventKey)
        state.lastAppOpenEpochMs?.let { editor.putLong(KEY_LAST_APP_OPEN_MS, it) }
        editor.putString(KEY_HEARTH_VISIT_DAYS, JSONArray(state.hearthVisitDays.sorted()).toString())
        editor.putString(KEY_MARU_GREETING_HISTORY, encodeMaruGreetingMemoryJson(state.maruGreetingHistory).toString())
        editor.putString(KEY_MARKET_RADAR_PREFS, encodeMarketRadarPreferences(state.marketRadar))
        editor.putString(KEY_WATCHED_ITEMS, encodeWatchedItemsJson(state.watchedItems))
        editor.putBoolean(KEY_WATCH_MIGRATION_DONE, true)
        if (state.sourceFreshness.isNotEmpty()) {
            editor.putString(KEY_SOURCE_FRESHNESS, encodeSourceFreshnessJson(state.sourceFreshness))
        }
        persistTransferredAddonState(editor, state)
        editor.apply()
    }

    /**
     * Persists addon-derived snapshots and Poise/Attune data restored from a phone transfer using the
     * same serializers as the live save paths. Absent values are left untouched (never wiped).
     */
    private fun persistTransferredAddonState(editor: SharedPreferences.Editor, state: PersonalLocalState) {
        if (state.syndicatorSnapshots.isNotEmpty()) {
            editor.putString(KEY_SYNDICATOR_SNAPSHOTS, encodeSyndicatorSnapshotsJson(state.syndicatorSnapshots))
        }
        state.journalatorStatsSnapshot?.let {
            editor.putString(KEY_JOURNALATOR_STATS_SNAPSHOT, encodeJournalatorStatsSnapshotJson(it))
        }
        state.attuneSnapshot?.let { editor.putString(KEY_ATTUNE_SNAPSHOT, encodeAttuneSnapshotJson(it)) }
        state.attunePackage?.let { editor.putString(KEY_ATTUNE_PACKAGE, encodeAttunePackageJson(it)) }
        state.poisePackage?.let { editor.putString(KEY_POISE_PACKAGE, encodePoisePackageJson(it)) }
        if (state.poiseSelectionsByCharId.isNotEmpty()) {
            editor.putString(KEY_POISE_SELECTIONS, encodePoiseSelectionsJson(state.poiseSelectionsByCharId))
        }
        if (state.linkedLuaRelinkHints.isEmpty()) {
            editor.remove(KEY_LUA_RELINK_HINTS)
        } else {
            editor.putString(KEY_LUA_RELINK_HINTS, encodeLuaRelinkHintsJson(state.linkedLuaRelinkHints))
        }
    }

    override fun updateCloudBackupMetadata(transform: (CloudBackupMetadata) -> CloudBackupMetadata) {
        val updated = transform(_state.value.cloudBackup)
        _state.update { cur -> cur.copy(cloudBackup = updated) }
        prefs.edit()
            .putString(KEY_CLOUD_BACKUP_META, encodeCloudBackupMetadata(updated))
            .apply()
    }

    override fun saveLinkedLuaFiles(files: List<LinkedLuaFile>) {
        val cleaned = normalizeLinkedLuaFiles(files)
        _state.update { cur -> cur.copy(linkedLuaFiles = cleaned) }
        persistLinkedLuaFiles(cleaned)
    }

    override fun upsertLinkedLuaFiles(incoming: List<LinkedLuaFile>) {
        val merged = upsertLinkedLuaFilesList(_state.value.linkedLuaFiles, incoming)
        _state.update { cur -> cur.copy(linkedLuaFiles = merged) }
        persistLinkedLuaFiles(merged)
    }

    override fun updateLinkedLuaFile(uriString: String, transform: (LinkedLuaFile) -> LinkedLuaFile) {
        if (uriString.isBlank()) return
        val updated = normalizeLinkedLuaFiles(
            _state.value.linkedLuaFiles.map { entry ->
                if (entry.uriString == uriString) transform(entry) else entry
            }
        )
        _state.update { cur -> cur.copy(linkedLuaFiles = updated) }
        persistLinkedLuaFiles(updated)
    }

    override fun removeLinkedLuaFile(uriString: String) {
        if (uriString.isBlank()) return
        val filtered = _state.value.linkedLuaFiles.filterNot { it.uriString == uriString }
        _state.update { cur -> cur.copy(linkedLuaFiles = filtered) }
        persistLinkedLuaFiles(filtered)
    }

    private fun persistLinkedLuaFiles(files: List<LinkedLuaFile>) {
        val editor = prefs.edit()
        if (files.isEmpty()) {
            editor.remove(KEY_LINKED_LUA_FILES)
        } else {
            editor.putString(KEY_LINKED_LUA_FILES, encodeLinkedLuaFilesJson(files))
        }
        editor.apply()
    }

    override fun saveSyndicatorSnapshot(snapshot: SyndicatorCharacterSnapshot) {
        if (snapshot.characterId.isBlank()) return
        val updated = _state.value.syndicatorSnapshots + (snapshot.characterId to snapshot)
        _state.update { cur -> cur.copy(syndicatorSnapshots = updated) }
        prefs.edit()
            .putString(KEY_SYNDICATOR_SNAPSHOTS, encodeSyndicatorSnapshotsJson(updated))
            .apply()
    }

    override fun saveJournalatorStatsSnapshot(snapshot: JournalatorStatsSnapshot?) {
        _state.update { cur -> cur.copy(journalatorStatsSnapshot = snapshot) }
        val editor = prefs.edit()
        if (snapshot == null) {
            editor.remove(KEY_JOURNALATOR_STATS_SNAPSHOT)
        } else {
            editor.putString(KEY_JOURNALATOR_STATS_SNAPSHOT, encodeJournalatorStatsSnapshotJson(snapshot))
        }
        editor.apply()
    }

    override fun saveAttuneSnapshot(snapshot: AttuneSnapshot?) {
        _state.update { cur -> cur.copy(attuneSnapshot = snapshot) }
        val editor = prefs.edit()
        if (snapshot == null) {
            editor.remove(KEY_ATTUNE_SNAPSHOT)
        } else {
            editor.putString(KEY_ATTUNE_SNAPSHOT, encodeAttuneSnapshotJson(snapshot))
        }
        editor.apply()
    }

    override fun saveAttunePackage(pkg: AttuneDefinitionPackage?) {
        _state.update { cur -> cur.copy(attunePackage = pkg) }
        val editor = prefs.edit()
        if (pkg == null) {
            editor.remove(KEY_ATTUNE_PACKAGE)
        } else {
            editor.putString(KEY_ATTUNE_PACKAGE, encodeAttunePackageJson(pkg))
        }
        editor.apply()
    }

    override fun skipAttuneChain(characterId: String, chainId: String) {
        val cleanChain = chainId.trim()
        if (characterId.isBlank() || cleanChain.isEmpty()) return
        val next = _state.value.skippedAttuneChainIds[characterId].orEmpty() + cleanChain
        _state.update { cur ->
            cur.copy(skippedAttuneChainIds = cur.skippedAttuneChainIds + (characterId to next))
        }
        prefs.edit()
            .putString("$PREFIX_SKIPPED_ATTUNE_CHAINS$characterId", JSONArray(next.sorted()).toString())
            .apply()
    }

    override fun unskipAttuneChain(characterId: String, chainId: String) {
        val cleanChain = chainId.trim()
        if (characterId.isBlank() || cleanChain.isEmpty()) return
        val next = _state.value.skippedAttuneChainIds[characterId].orEmpty() - cleanChain
        _state.update { cur ->
            val updated = if (next.isEmpty()) {
                cur.skippedAttuneChainIds - characterId
            } else {
                cur.skippedAttuneChainIds + (characterId to next)
            }
            cur.copy(skippedAttuneChainIds = updated)
        }
        val editor = prefs.edit()
        if (next.isEmpty()) {
            editor.remove("$PREFIX_SKIPPED_ATTUNE_CHAINS$characterId")
        } else {
            editor.putString("$PREFIX_SKIPPED_ATTUNE_CHAINS$characterId", JSONArray(next.sorted()).toString())
        }
        editor.apply()
    }

    override fun clearSkippedAttuneChains(characterId: String) {
        if (characterId.isBlank()) return
        _state.update { cur ->
            cur.copy(skippedAttuneChainIds = cur.skippedAttuneChainIds - characterId)
        }
        prefs.edit().remove("$PREFIX_SKIPPED_ATTUNE_CHAINS$characterId").apply()
    }

    override fun updateMarketRadar(transform: (MarketRadarPreferences) -> MarketRadarPreferences) {
        val current = _state.value
        val updated = transform(current.marketRadar)
        val pinsChanged = updated.pinnedItemIds != current.marketRadar.pinnedItemIds
        val syncedWatched = if (pinsChanged) {
            syncWatchedItemsForRadarPins(current.watchedItems, updated.pinnedItemIds)
        } else {
            current.watchedItems
        }
        val finalRadar = if (pinsChanged) {
            updated.copy(pinnedItemIds = syncedWatched.map { it.itemId }.toSet())
        } else {
            updated
        }
        _state.update { cur ->
            cur.copy(
                watchedItems = syncedWatched,
                marketRadar = finalRadar
            )
        }
        val editor = prefs.edit()
            .putString(KEY_MARKET_RADAR_PREFS, encodeMarketRadarPreferences(finalRadar))
        if (pinsChanged) {
            editor
                .putString(KEY_WATCHED_ITEMS, encodeWatchedItemsJson(syncedWatched))
                .putBoolean(KEY_WATCH_MIGRATION_DONE, true)
        }
        editor.apply()
    }

    override fun saveWatchedItem(record: WatchedItemRecord) {
        if (record.itemId <= 0) return
        updateWatchedItems { cur ->
            (listOf(record) + cur.filterNot { it.itemId == record.itemId }).take(80)
        }
    }

    override fun removeWatchedItem(itemId: Int) {
        updateWatchedItems { cur -> cur.filterNot { it.itemId == itemId } }
    }

    override fun updateWatchedItems(transform: (List<WatchedItemRecord>) -> List<WatchedItemRecord>) {
        val current = _state.value
        val updated = transform(current.watchedItems).distinctBy { it.itemId }.take(80)
        val syncedRadar = current.marketRadar.copy(pinnedItemIds = updated.map { it.itemId }.toSet())
        _state.update { cur ->
            cur.copy(
                watchedItems = updated,
                marketRadar = syncedRadar
            )
        }
        prefs.edit()
            .putString(KEY_WATCHED_ITEMS, encodeWatchedItemsJson(updated))
            .putString(KEY_MARKET_RADAR_PREFS, encodeMarketRadarPreferences(syncedRadar))
            .putBoolean(KEY_WATCH_MIGRATION_DONE, true)
            .apply()
    }

    override fun savePoisePackage(pkg: PoiseWeightPackage?) {
        _state.update { cur -> cur.copy(poisePackage = pkg) }
        val editor = prefs.edit()
        if (pkg == null) {
            editor.remove(KEY_POISE_PACKAGE)
        } else {
            editor.putString(KEY_POISE_PACKAGE, encodePoisePackageJson(pkg))
        }
        editor.apply()
    }

    override fun setCharacterPoiseSelection(characterId: String, selection: CharacterPoiseSelection) {
        if (characterId.isBlank()) return
        val updated = _state.value.poiseSelectionsByCharId + (characterId to selection)
        _state.update { cur -> cur.copy(poiseSelectionsByCharId = updated) }
        prefs.edit()
            .putString(KEY_POISE_SELECTIONS, encodePoiseSelectionsJson(updated))
            .apply()
    }

    override fun recordSourceFreshness(entry: PersistedSourceFreshness) {
        if (entry.scopeKey.isBlank() || entry.sourceId.isBlank()) return
        val existing = _state.value.sourceFreshness[entry.scopeKey]
        val merged = mergePersistedSourceFreshness(existing, entry)
        if (merged == existing) return
        val updated = _state.value.sourceFreshness + (entry.scopeKey to merged)
        _state.update { cur -> cur.copy(sourceFreshness = updated) }
        prefs.edit()
            .putString(KEY_SOURCE_FRESHNESS, encodeSourceFreshnessJson(updated))
            .apply()
    }

    private fun loadFromPrefs(): PersonalLocalState {
        val appearance = AppearanceSettings(
            useClassColor = prefs.getBoolean(KEY_USE_CLASS_COLOR, false),
            matchMaruClassLook = prefs.getBoolean(KEY_MATCH_MARU_LOOK, false),
            darkTheme = prefs.getBoolean(KEY_DARK_THEME, true),
            showResetTimers = prefs.getBoolean(KEY_SHOW_RESET_TIMERS, true),
            fontChoice = MaruFontChoice.fromStorageKey(prefs.getString(KEY_FONT_CHOICE, null))
        )
        val existingCampfire = prefs.all.entries
            .filter { it.key.startsWith("campfire.v1.") }
            .mapNotNull { entry ->
                runCatching {
                    val json = JSONObject(entry.value as String)
                    val latest = decodeCharacter(json.getJSONObject("latest"))
                    val previous = json.optJSONObject("previous")?.let(::decodeCharacter)
                    val spec = if (json.has("spec") && !json.isNull("spec")) {
                        EquipmentTenureRules.normalizeSpec(json.optString("spec"))
                    } else {
                        EquipmentTenureRules.normalizeSpec(latest.spec)
                    }
                    val previousSpec = if (json.has("previousSpec") && !json.isNull("previousSpec")) {
                        EquipmentTenureRules.normalizeSpec(json.optString("previousSpec"))
                    } else {
                        EquipmentTenureRules.normalizeSpec(previous?.spec)
                    }
                    CampfireMemory.key(latest) to CampfireMemory(
                        latest = latest,
                        previous = previous,
                        observed = json.getLong("observed"),
                        armoryUrl = json.optString("url").takeIf { it.isNotBlank() && it != "null" },
                        spec = spec,
                        previousSpec = previousSpec
                    )
                }.getOrNull()
            }.toMap()

        val v2Profiles = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_ARMORY_PROFILE_V2) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = decodeSavedArmoryProfile(raw) ?: return@mapNotNull null
                entry.key.removePrefix(PREFIX_ARMORY_PROFILE_V2) to decoded
            }.toMap().toMutableMap()

        // Non-destructive migration of legacy single saved Armory profile to per-character storage.
        // Preserves all existing Campfire history and never manufactures a false "new gear" event.
        val legacyProfile = decodeSavedArmoryProfile(prefs.getString(KEY_SAVED_ARMORY_PROFILE, null))
        var migratedCampfire = existingCampfire
        if (legacyProfile != null) {
            val migratedKey = legacyProfile.profileStorageKey()
            if (migratedKey != null && migratedKey !in v2Profiles) {
                v2Profiles[migratedKey] = legacyProfile
                prefs.edit().putString("$PREFIX_ARMORY_PROFILE_V2$migratedKey", encodeSavedArmoryProfile(legacyProfile)).apply()
            }
            val legacyHero = legacyProfile.cachedCharacter
            val legacyTime = legacyProfile.lastSuccessfulImportMs
            if (legacyHero != null && legacyTime != null && legacyHero.id.isNotBlank() &&
                legacyHero.equippedItems.any { it.itemId > 0 }
            ) {
                val memKey = CampfireMemory.key(legacyHero)
                if (memKey !in migratedCampfire) {
                    migratedCampfire = migratedCampfire + (
                        memKey to CampfireMemory(
                            latest = legacyHero,
                            previous = null,
                            observed = legacyTime,
                            armoryUrl = legacyProfile.armoryUrl
                        )
                    )
                }
            }
        }

        val playIntents = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_PLAY_INTENT) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val intent = runCatching { CharacterPlayIntent.valueOf(raw) }.getOrNull() ?: return@mapNotNull null
                entry.key.removePrefix(PREFIX_PLAY_INTENT) to intent
            }.toMap()

        val syncs = prefs.all.entries
            .filter { it.key.startsWith("session.v1.") }
            .mapNotNull { entry ->
                runCatching {
                    val json = JSONObject(entry.value as String)
                    entry.key.removePrefix("session.v1.") to decodeCampfireSyncJson(json, ::decodeCharacter)
                }.getOrNull()
            }.toMap()

        val savedOrder = runCatching {
            val raw = prefs.getString(KEY_CHARACTER_ORDER, null)
            if (raw.isNullOrBlank()) emptyList()
            else {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }.distinct()
            }
        }.getOrDefault(emptyList())
        val savedMainId = prefs.getString(KEY_MAIN_CHARACTER_ID, null)?.takeIf { it.isNotBlank() }

        val ignoredFinds = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_IGNORED_FINDS) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val charId = entry.key.removePrefix(PREFIX_IGNORED_FINDS)
                if (charId.isBlank()) return@mapNotNull null
                val ids = runCatching {
                    val arr = JSONArray(raw)
                    (0 until arr.length()).mapNotNull { idx -> arr.optInt(idx, 0).takeIf { it > 0 } }.toSet()
                }.getOrDefault(emptySet())
                if (ids.isEmpty()) null else charId to ids
            }.toMap()

        val skippedAttuneChains = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_SKIPPED_ATTUNE_CHAINS) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val charId = entry.key.removePrefix(PREFIX_SKIPPED_ATTUNE_CHAINS)
                if (charId.isBlank()) return@mapNotNull null
                val ids = runCatching {
                    val arr = JSONArray(raw)
                    (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).trim().takeIf { it.isNotEmpty() } }.toSet()
                }.getOrDefault(emptySet())
                if (ids.isEmpty()) null else charId to ids
            }.toMap()

        val followedGuilds = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_FOLLOWED_GUILD) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = decodeFollowedGuildRecord(raw) ?: return@mapNotNull null
                decoded.guildKey to decoded
            }.toMap()

        val guildMemberNotes = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_GUILD_MEMBER_NOTE) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = runCatching { decodeGuildMemberPlanningNoteJson(JSONObject(raw)) }.getOrNull() ?: return@mapNotNull null
                decoded.memberKey to decoded
            }.toMap()

        val guildPairings = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_GUILD_PAIRING) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = runCatching { decodeGuildCharacterPairingJson(JSONObject(raw)) }.getOrNull() ?: return@mapNotNull null
                GuildPlanning.pairingKey(decoded.guildKey, decoded.activeCharacterId) to decoded
            }.toMap()

        val cachedGuildProfiles = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_GUILD_MEMBER_PROFILE) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = runCatching { decodeCachedGuildMemberProfileJson(JSONObject(raw)) }.getOrNull() ?: return@mapNotNull null
                decoded.memberKey to decoded
            }.toMap()

        val englishNames = runCatching {
            val raw = prefs.getString(KEY_ENGLISH_ITEM_NAMES, null)
            if (raw.isNullOrBlank()) emptyMap()
            else {
                val obj = JSONObject(raw)
                buildMap {
                    obj.keys().forEach { k ->
                        val id = k.toIntOrNull()
                        val v = obj.optString(k).trim()
                        if (id != null && id > 0 && v.isNotBlank()) put(id, v)
                    }
                }
            }
        }.getOrDefault(emptyMap())
        if (englishNames.isNotEmpty()) {
            ItemDisplayResolver.registerEnglishNames(englishNames)
        }

        val baselines = prefs.all.entries
            .filter { it.key.startsWith(PREFIX_HEARTH_BASELINE) }
            .mapNotNull { entry ->
                val raw = entry.value as? String ?: return@mapNotNull null
                val decoded = runCatching { decodeCharacterHearthBaselineJson(JSONObject(raw)) }.getOrNull() ?: return@mapNotNull null
                decoded.characterKey to decoded
            }.toMap()
        val sketchbook = loadSketchbookMemoriesWithMigration()
        val guildChronicle = loadGuildChronicleWithMigration(
            followedGuilds = followedGuilds,
            cachedGuildProfiles = cachedGuildProfiles,
            savedArmoryProfiles = v2Profiles
        )
        val keepsakes = decodeHearthKeepsakes(prefs.getString(KEY_HEARTH_KEEPSAKES, null))
        val ackArrivals = runCatching {
            val raw = prefs.getString(KEY_ACK_ARRIVALS, null)
            if (raw.isNullOrBlank()) emptySet()
            else {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            }
        }.getOrDefault(emptySet())
        val lastSeenGuildEvent = prefs.getString(KEY_LAST_SEEN_GUILD_EVENT_KEY, null)?.takeIf { it.isNotBlank() }
        val lastOpen = prefs.getLong(KEY_LAST_APP_OPEN_MS, 0L).takeIf { it > 0L }
        val visitDays = runCatching {
            val raw = prefs.getString(KEY_HEARTH_VISIT_DAYS, null)
            if (raw.isNullOrBlank()) emptySet()
            else {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
            }
        }.getOrDefault(emptySet())
        val greetingHistory = runCatching {
            prefs.getString(KEY_MARU_GREETING_HISTORY, null)?.takeIf { it.isNotBlank() }?.let { raw ->
                decodeMaruGreetingMemoryJson(JSONObject(raw))
            }
        }.getOrNull() ?: MaruGreetingMemory()

        val decodedPinnedPlans = decodePinnedPlans(prefs.getString(KEY_PINNED_PLANS, null))
        val decodedRadar = decodeMarketRadarPreferences(prefs.getString(KEY_MARKET_RADAR_PREFS, null))
        val decodedWatched = decodeWatchedItemsJson(prefs.getString(KEY_WATCHED_ITEMS, null))
        val watchMigrationDone = prefs.getBoolean(KEY_WATCH_MIGRATION_DONE, false)
        val resolvedWatched = if (!watchMigrationDone) {
            val migrated = migrateLegacyPinsToWatchedItems(
                existingWatched = decodedWatched,
                legacyPinnedPlans = decodedPinnedPlans,
                legacyRadarPinnedIds = decodedRadar.pinnedItemIds
            )
            prefs.edit()
                .putString(KEY_WATCHED_ITEMS, encodeWatchedItemsJson(migrated))
                .putBoolean(KEY_WATCH_MIGRATION_DONE, true)
                .apply()
            migrated
        } else {
            decodedWatched
        }
        val resolvedRadar = decodedRadar.copy(pinnedItemIds = resolvedWatched.map { it.itemId }.toSet())

        return PersonalLocalState(
            enchantReminders = prefs.getBoolean("reminders.enchants", true),
            ignoreRareTrinketsRingsRelicsForUpgradePrompts = prefs.getBoolean(
                KEY_IGNORE_RARE_TRINKETS_RINGS_RELICS,
                true
            ),
            levelingSelections = prefs.all.keys.filter { it.startsWith("leveling.selection.") }.associate {
                it.removePrefix("leveling.selection.") to prefs.getStringSet(it, emptySet()).orEmpty().toSet()
            },
            playIntents = playIntents,
            syncs = syncs,
            campfire = migratedCampfire,
            ignoredFindItemIds = ignoredFinds,
            followedGuilds = followedGuilds,
            guildChronicle = guildChronicle,
            guildMemberPlanningNotes = guildMemberNotes,
            guildPairings = guildPairings,
            cachedGuildMemberProfiles = cachedGuildProfiles,
            verifiedEnglishItemNames = englishNames,
            wowheadReagentLookups = decodeWowheadReagentLookups(prefs.getString(KEY_WOWHEAD_REAGENT_LOOKUPS, null)),
            materialVerdictMemory = decodeMaterialVerdictMemory(prefs.getString(KEY_MATERIAL_VERDICT_MEMORY, null)),
            characterHearthBaselines = baselines,
            sketchbookMemories = sketchbook,
            hearthKeepsakes = keepsakes,
            equipmentTenure = decodeEquipmentTenureMapJson(prefs.getString(KEY_EQUIPMENT_TENURE, null)),
            acknowledgedArrivalKeys = ackArrivals,
            lastSeenGuildEventKey = lastSeenGuildEvent,
            lastAppOpenEpochMs = lastOpen,
            hearthVisitDays = visitDays,
            maruGreetingHistory = greetingHistory,
            appearance = appearance,
            professionProfiles = decodeProfessionProfiles(prefs.getString(KEY_PROFESSION_PROFILES, null)),
            farmRunLogs = decodeFarmRunLogs(prefs.getString(KEY_FARM_RUN_LOGS, null)),
            cachedFarmDrops = decodeFarmDropObservations(prefs.getString(KEY_CACHED_FARM_DROPS, null)),
            pinnedPlans = decodedPinnedPlans,
            savedArmoryProfile = legacyProfile,
            savedArmoryProfiles = v2Profiles,
            mainCharacterId = savedMainId,
            characterOrder = savedOrder,
            cloudBackup = decodeCloudBackupMetadata(prefs.getString(KEY_CLOUD_BACKUP_META, null)),
            linkedLuaFiles = decodeLinkedLuaFilesJson(prefs.getString(KEY_LINKED_LUA_FILES, null)),
            syndicatorSnapshots = decodeSyndicatorSnapshotsJson(prefs.getString(KEY_SYNDICATOR_SNAPSHOTS, null)),
            journalatorStatsSnapshot = decodeJournalatorStatsSnapshotJson(
                prefs.getString(KEY_JOURNALATOR_STATS_SNAPSHOT, null)
            ),
            attuneSnapshot = decodeAttuneSnapshotJson(
                prefs.getString(KEY_ATTUNE_SNAPSHOT, null)
            ),
            attunePackage = decodeAttunePackageJson(
                prefs.getString(KEY_ATTUNE_PACKAGE, null)
            ),
            skippedAttuneChainIds = skippedAttuneChains,
            marketRadar = resolvedRadar,
            watchedItems = resolvedWatched,
            poisePackage = decodePoisePackageJson(prefs.getString(KEY_POISE_PACKAGE, null)),
            poiseSelectionsByCharId = decodePoiseSelectionsJson(prefs.getString(KEY_POISE_SELECTIONS, null)),
            linkedLuaRelinkHints = decodeLuaRelinkHintsJson(prefs.getString(KEY_LUA_RELINK_HINTS, null)),
            sourceFreshness = decodeSourceFreshnessJson(prefs.getString(KEY_SOURCE_FRESHNESS, null))
        )
    }

    /**
     * Loads Sketchbook memories from both the durable JSON archive file (when available) and any
     * legacy SharedPreferences payload, merging deterministically without discarding older pages.
     * When legacy SharedPreferences data is present and the archive file is writable, migrates it
     * atomically and clears the legacy prefs key so SharedPreferences XML stays compact.
     */
    private fun loadSketchbookMemoriesWithMigration(): List<SketchbookMemoryRecord> {
        val fileMemories = sketchbookArchiveFile?.let { file ->
            synchronized(sketchbookIoLock) {
                runCatching {
                    if (file.isFile) decodeSketchbookMemories(file.readText(Charsets.UTF_8)) else emptyList()
                }.getOrDefault(emptyList())
            }
        }.orEmpty()
        val legacyRaw = prefs.getString(KEY_SKETCHBOOK_MEMORIES, null)
        val legacyMemories = decodeSketchbookMemories(legacyRaw)
        val merged = mergeSketchbookMemories(fileMemories, legacyMemories)
        if (sketchbookArchiveFile != null && !legacyRaw.isNullOrBlank()) {
            val wroteArchive = writeSketchbookArchiveAtomically(sketchbookArchiveFile, encodeSketchbookMemories(merged))
            if (wroteArchive) {
                prefs.edit().remove(KEY_SKETCHBOOK_MEMORIES).apply()
            }
        }
        return merged
    }

    private fun persistSketchbookMemories(
        memories: List<SketchbookMemoryRecord>,
        editor: SharedPreferences.Editor? = null
    ) {
        val encoded = encodeSketchbookMemories(memories)
        val archiveFile = sketchbookArchiveFile
        if (archiveFile != null && writeSketchbookArchiveAtomically(archiveFile, encoded)) {
            if (editor != null) {
                editor.remove(KEY_SKETCHBOOK_MEMORIES)
            } else if (prefs.contains(KEY_SKETCHBOOK_MEMORIES)) {
                prefs.edit().remove(KEY_SKETCHBOOK_MEMORIES).apply()
            }
            return
        }
        if (editor != null) {
            editor.putString(KEY_SKETCHBOOK_MEMORIES, encoded)
        } else {
            prefs.edit().putString(KEY_SKETCHBOOK_MEMORIES, encoded).apply()
        }
    }

    private fun loadGuildChronicleWithMigration(
        followedGuilds: Map<String, FollowedGuildRecord>,
        cachedGuildProfiles: Map<String, CachedGuildMemberProfile>,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>
    ): GuildChronicleState {
        val fileState = guildChronicleArchiveFile?.let { file ->
            synchronized(guildChronicleIoLock) {
                runCatching {
                    if (file.isFile) decodeGuildChronicleState(file.readText(Charsets.UTF_8)) else GuildChronicleState()
                }.getOrDefault(GuildChronicleState())
            }
        } ?: GuildChronicleState()
        val legacyRaw = prefs.getString(KEY_GUILD_CHRONICLE, null)
        val legacyPrefsState = decodeGuildChronicleState(legacyRaw)
        val mergedStored = GuildChronicle.mergeStates(fileState, legacyPrefsState)
        val recovered = GuildChronicle.recoverFromLegacyState(
            currentChronicle = mergedStored,
            followedGuilds = followedGuilds,
            cachedMemberProfiles = cachedGuildProfiles,
            savedArmoryProfiles = savedArmoryProfiles
        )
        val recoveryAddedGuilds = recovered.guilds.size > mergedStored.guilds.size
        if (guildChronicleArchiveFile != null && (!legacyRaw.isNullOrBlank() || recoveryAddedGuilds)) {
            val wroteArchive = writeArchiveFileAtomically(
                lock = guildChronicleIoLock,
                target = guildChronicleArchiveFile,
                encoded = encodeGuildChronicleState(recovered)
            )
            if (wroteArchive && !legacyRaw.isNullOrBlank()) {
                prefs.edit().remove(KEY_GUILD_CHRONICLE).apply()
            }
        } else if (guildChronicleArchiveFile == null && recoveryAddedGuilds) {
            prefs.edit().putString(KEY_GUILD_CHRONICLE, encodeGuildChronicleState(recovered)).apply()
        }
        return recovered
    }

    private fun persistGuildChronicle(
        chronicle: GuildChronicleState,
        editor: SharedPreferences.Editor? = null
    ) {
        val encoded = encodeGuildChronicleState(chronicle)
        val archiveFile = guildChronicleArchiveFile
        if (archiveFile != null && writeArchiveFileAtomically(guildChronicleIoLock, archiveFile, encoded)) {
            if (editor != null) {
                editor.remove(KEY_GUILD_CHRONICLE)
            } else if (prefs.contains(KEY_GUILD_CHRONICLE)) {
                prefs.edit().remove(KEY_GUILD_CHRONICLE).apply()
            }
            return
        }
        if (editor != null) {
            editor.putString(KEY_GUILD_CHRONICLE, encoded)
        } else {
            prefs.edit().putString(KEY_GUILD_CHRONICLE, encoded).apply()
        }
    }

    private fun writeSketchbookArchiveAtomically(target: File, encoded: String): Boolean =
        writeArchiveFileAtomically(sketchbookIoLock, target, encoded)

    private fun writeArchiveFileAtomically(lock: Any, target: File, encoded: String): Boolean =
        synchronized(lock) {
            runCatching {
                val parent = target.parentFile
                if (parent != null && !parent.exists()) {
                    parent.mkdirs()
                }
                val tmp = File(parent ?: target.absoluteFile.parentFile, "${target.name}.tmp")
                tmp.writeText(encoded, Charsets.UTF_8)
                if (tmp.renameTo(target)) {
                    true
                } else {
                    // Fallback for filesystems where renameTo does not overwrite an existing target.
                    target.writeText(encoded, Charsets.UTF_8)
                    tmp.delete()
                    true
                }
            }.getOrDefault(false)
        }

    private fun encodeProfessionProfiles(map: Map<String, CharacterProfessionProfile>): String {
        val arr = JSONArray()
        map.values.forEach { profile ->
            val profs = JSONArray()
            profile.professions.forEach { p ->
                profs.put(JSONObject().put("name", p.name).put("skill", p.skillLevel))
            }
            val recipes = JSONArray()
            profile.knownRecipeIds.forEach { recipes.put(it) }
            val owned = JSONObject()
            profile.ownedMaterials.forEach { (itemId, qty) ->
                if (qty > 0) owned.put(itemId.toString(), qty)
            }
            val presentArr = JSONArray()
            profile.presentMaterialIds
                .filter { it > 0 && (profile.ownedMaterials[it] ?: 0) <= 0 }
                .sorted()
                .forEach { presentArr.put(it) }
            arr.put(
                JSONObject()
                    .put("characterId", profile.characterId)
                    .put("professions", profs)
                    .put("knownRecipeIds", recipes)
                    .put("ownedMaterials", owned)
                    .apply {
                        if (presentArr.length() > 0) put("presentMaterialIds", presentArr)
                    }
                    .put("scannedRecipes", encodeScannedRecipesJson(profile.scannedRecipes))
            )
        }
        return arr.toString()
    }

    private fun decodeProfessionProfiles(raw: String?): Map<String, CharacterProfessionProfile> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableMapOf<String, CharacterProfessionProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val charId = obj.optString("characterId").takeIf { it.isNotBlank() } ?: continue
                val profsArr = obj.optJSONArray("professions")
                val profs = mutableListOf<CharacterProfessionEntry>()
                if (profsArr != null) {
                    for (j in 0 until profsArr.length()) {
                        val pObj = profsArr.optJSONObject(j) ?: continue
                        val name = pObj.optString("name").takeIf { it.isNotBlank() } ?: continue
                        profs += CharacterProfessionEntry(name, pObj.optInt("skill", 1).coerceIn(1, 300))
                    }
                }
                val recArr = obj.optJSONArray("knownRecipeIds")
                val recipes = mutableSetOf<Int>()
                if (recArr != null) {
                    for (j in 0 until recArr.length()) {
                        val id = recArr.optInt(j, 0)
                        if (id > 0) recipes += id
                    }
                }
                val owned = mutableMapOf<Int, Int>()
                val present = mutableSetOf<Int>()
                val ownedObj = obj.optJSONObject("ownedMaterials")
                if (ownedObj != null) {
                    val keys = ownedObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val id = k.toIntOrNull()?.takeIf { it > 0 } ?: continue
                        val rawVal = ownedObj.opt(k)
                        if (rawVal is Boolean) {
                            if (rawVal) present += id
                        } else {
                            val qty = ownedObj.optInt(k, 0)
                            if (qty > 0) owned[id] = qty
                        }
                    }
                } else {
                    obj.optJSONArray("ownedMaterials")?.let { legacyArr ->
                        for (j in 0 until legacyArr.length()) {
                            val id = legacyArr.optInt(j, 0)
                            if (id > 0) present += id
                        }
                    }
                }
                listOf("presentMaterialIds", "markedMaterialIds", "markedMaterials").forEach { key ->
                    obj.optJSONArray(key)?.let { pArr ->
                        for (j in 0 until pArr.length()) {
                            val id = pArr.optInt(j, 0)
                            if (id > 0 && id !in owned) present += id
                        }
                    }
                }
                val scanned = decodeScannedRecipesJson(obj.optJSONObject("scannedRecipes"))
                result[charId] = CharacterProfessionProfile(charId, profs, recipes, owned, scanned, present - owned.keys)
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeFarmRunLogs(logs: List<FarmRunLog>): String {
        val arr = JSONArray()
        logs.forEach { log ->
            val dropsObj = JSONObject()
            log.drops.forEach { (itemId, count) ->
                if (count > 0) dropsObj.put(itemId.toString(), count)
            }
            arr.put(
                JSONObject()
                    .put("id", log.id)
                    .put("farmId", log.farmId)
                    .put("characterId", log.characterId)
                    .put("durationMinutes", log.durationMinutes)
                    .put("drops", dropsObj)
                    .put("recordedAtEpochMs", log.recordedAtEpochMs)
            )
        }
        return arr.toString()
    }

    private fun decodeFarmRunLogs(raw: String?): List<FarmRunLog> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<FarmRunLog>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val dropsObj = obj.optJSONObject("drops")
                val drops = mutableMapOf<Int, Int>()
                if (dropsObj != null) {
                    val keys = dropsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val id = k.toIntOrNull() ?: continue
                        val qty = dropsObj.optInt(k, 0)
                        if (qty > 0) drops[id] = qty
                    }
                }
                result += FarmRunLog(
                    id = obj.optString("id"),
                    farmId = obj.optString("farmId"),
                    characterId = obj.optString("characterId"),
                    durationMinutes = obj.optInt("durationMinutes", 30).coerceAtLeast(1),
                    drops = drops,
                    recordedAtEpochMs = obj.optLong("recordedAtEpochMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun encodePinnedPlans(plans: List<PinnedGoldPlan>): String {
        val arr = JSONArray()
        plans.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("characterId", p.characterId ?: JSONObject.NULL)
                    .put("characterName", p.characterName)
                    .put("kind", p.kind.name)
                    .put("title", p.title)
                    .put("subtitle", p.subtitle)
                    .put("targetItemId", p.targetItemId)
                    .put("region", p.region.code)
                    .put("ruleset", p.ruleset.apiName)
                    .put("summaryLine", p.summaryLine)
                    .put("calculationBreakdown", p.calculationBreakdown)
                    .put("sourceLabel", p.sourceLabel)
                    .put("observedAtEpochMs", p.observedAtEpochMs ?: JSONObject.NULL)
                    .put("pinnedAtEpochMs", p.pinnedAtEpochMs)
            )
        }
        return arr.toString()
    }

    private fun decodePinnedPlans(raw: String?): List<PinnedGoldPlan> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableListOf<PinnedGoldPlan>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val observed = if (obj.isNull("observedAtEpochMs")) null else obj.optLong("observedAtEpochMs")
                val charId = if (obj.isNull("characterId")) null else obj.optString("characterId").takeIf { it.isNotBlank() }
                result += PinnedGoldPlan(
                    id = obj.optString("id"),
                    characterId = charId,
                    characterName = obj.optString("characterName", "Any Hero"),
                    kind = runCatching { GoldPlanKind.valueOf(obj.optString("kind")) }.getOrDefault(GoldPlanKind.FARM),
                    title = obj.optString("title"),
                    subtitle = obj.optString("subtitle"),
                    targetItemId = obj.optInt("targetItemId", 0),
                    region = WowRegion.fromCode(obj.optString("region")),
                    ruleset = WowRuleset.fromApiName(obj.optString("ruleset")),
                    summaryLine = obj.optString("summaryLine"),
                    calculationBreakdown = obj.optString("calculationBreakdown"),
                    sourceLabel = obj.optString("sourceLabel"),
                    observedAtEpochMs = observed,
                    pinnedAtEpochMs = obj.optLong("pinnedAtEpochMs", 0L)
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun encodeFarmDropObservations(map: Map<String, FarmDropObservation>): String {
        val arr = JSONArray()
        map.values.forEach { obs ->
            arr.put(
                JSONObject()
                    .put("farmId", obs.farmId)
                    .put("itemId", obs.itemId)
                    .put("sourceName", obs.sourceName)
                    .put("zone", obs.zone)
                    .put("basis", obs.basis.name)
                    .put("dropChancePct", obs.dropChancePct ?: JSONObject.NULL)
                    .put("sampleSize", obs.sampleSize ?: JSONObject.NULL)
                    .put("gameVersionLabel", obs.gameVersionLabel)
                    .put("sourceReferenceName", obs.sourceReferenceName)
                    .put("sourceReferenceUrl", obs.sourceReferenceUrl)
                    .put("cachedAtEpochMs", obs.cachedAtEpochMs ?: JSONObject.NULL)
            )
        }
        return arr.toString()
    }

    private fun decodeFarmDropObservations(raw: String?): Map<String, FarmDropObservation> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val result = mutableMapOf<String, FarmDropObservation>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val farmId = obj.optString("farmId").takeIf { it.isNotBlank() } ?: continue
                val url = obj.optString("sourceReferenceUrl").takeIf { isAllowedDropReferenceUrl(it) } ?: continue
                val basis = runCatching { DropRateBasis.valueOf(obj.optString("basis")) }
                    .getOrDefault(DropRateBasis.FOREVER_UNKNOWN)
                val pct = if (obj.isNull("dropChancePct")) null else obj.optDouble("dropChancePct").takeIf { !it.isNaN() && it in 0.0..100.0 }
                val sample = if (obj.isNull("sampleSize")) null else obj.optInt("sampleSize", -1).takeIf { it > 0 }
                val cachedAt = if (obj.isNull("cachedAtEpochMs")) null else obj.optLong("cachedAtEpochMs", 0L).takeIf { it > 0L }
                result[farmId] = FarmDropObservation(
                    farmId = farmId,
                    itemId = obj.optInt("itemId", 0),
                    sourceName = obj.optString("sourceName"),
                    zone = obj.optString("zone"),
                    basis = if (pct == null) DropRateBasis.FOREVER_UNKNOWN else basis,
                    dropChancePct = pct,
                    sampleSize = sample,
                    gameVersionLabel = obj.optString("gameVersionLabel", "WoW: Forever"),
                    sourceReferenceName = obj.optString("sourceReferenceName", "Wowhead Forever"),
                    sourceReferenceUrl = url,
                    cachedAtEpochMs = cachedAt
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun encodeSavedArmoryProfile(record: SavedArmoryProfileRecord): String {
        val profsArr = JSONArray()
        record.professions.forEach { p ->
            profsArr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("skillPoints", p.skillPoints)
                    .put("maxSkillPoints", p.maxSkillPoints)
                    .put("isPrimary", p.isPrimary)
            )
        }
        val missingArr = JSONArray()
        record.missingFields.forEach { missingArr.put(it) }

        val stats = record.reportedStats
        val reportedStatsObj = JSONObject()
            .put("health", stats.health ?: JSONObject.NULL)
            .put("mana", stats.mana ?: JSONObject.NULL)
            .put("itemLevel", stats.itemLevel ?: JSONObject.NULL)
            .put("strength", stats.strength ?: JSONObject.NULL)
            .put("agility", stats.agility ?: JSONObject.NULL)
            .put("intellect", stats.intellect ?: JSONObject.NULL)
            .put("stamina", stats.stamina ?: JSONObject.NULL)
            .put("spirit", stats.spirit ?: JSONObject.NULL)
            .put("critPct", stats.critPct ?: JSONObject.NULL)
            .put("hastePct", stats.hastePct ?: JSONObject.NULL)
            .put("hitPct", stats.hitPct ?: JSONObject.NULL)
            .put("attackPower", stats.attackPower ?: JSONObject.NULL)
            .put("attackDps", stats.attackDps ?: JSONObject.NULL)
            .put("spellPower", stats.spellPower ?: JSONObject.NULL)
            .put("healingPower", stats.healingPower ?: JSONObject.NULL)
            .put("manaRegen", stats.manaRegen ?: JSONObject.NULL)
            .put("armor", stats.armor ?: JSONObject.NULL)
            .put("dodgePct", stats.dodgePct ?: JSONObject.NULL)
            .put("parryPct", stats.parryPct ?: JSONObject.NULL)
            .put("blockPct", stats.blockPct ?: JSONObject.NULL)

        return JSONObject()
            .put("talentTrees", JSONArray().apply {
                record.talentTrees.forEach { tree ->
                    put(
                        JSONObject().put("id", tree.id).put("name", tree.name).put("spentPoints", tree.spent)
                            .put("talents", JSONArray().apply {
                                tree.talents.forEach { t ->
                                    put(JSONObject().put("id", t.id).put("name", t.name).put("rank", t.rank))
                                }
                            })
                    )
                }
            })
            .put("armoryUrl", record.armoryUrl)
            .put("locale", record.locale)
            .put("characterId", record.characterId ?: JSONObject.NULL)
            .put("cachedCharacter", record.cachedCharacter?.let(::encodeCharacter) ?: JSONObject.NULL)
            .put("localizedClassName", record.localizedClassName ?: JSONObject.NULL)
            .put("raceName", record.raceName ?: JSONObject.NULL)
            .put("guildName", record.guildName ?: JSONObject.NULL)
            .put("professions", profsArr)
            .put("reportedStats", reportedStatsObj)
            .put("missingFields", missingArr)
            .put("blizzardLastUpdatedIso", record.blizzardLastUpdatedIso ?: JSONObject.NULL)
            .put("lastSuccessfulImportMs", record.lastSuccessfulImportMs ?: JSONObject.NULL)
            .toString()
    }

    private fun decodeSavedArmoryProfile(raw: String?): SavedArmoryProfileRecord? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val url = obj.optString("armoryUrl").takeIf { it.isNotBlank() } ?: return null
            val profs = mutableListOf<ArmoryProfessionSnapshot>()
            obj.optJSONArray("professions")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optJSONObject(i) ?: continue
                    val name = p.optString("name").takeIf { it.isNotBlank() } ?: continue
                    profs += ArmoryProfessionSnapshot(
                        name = name,
                        skillPoints = p.optInt("skillPoints", 0),
                        maxSkillPoints = p.optInt("maxSkillPoints", 300),
                        isPrimary = p.optBoolean("isPrimary", true)
                    )
                }
            }
            val missing = mutableListOf<String>()
            obj.optJSONArray("missingFields")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { missing += it }
                }
            }
            val statsObj = obj.optJSONObject("reportedStats")
            fun optNullableInt(o: JSONObject?, k: String): Int? =
                if (o == null || !o.has(k) || o.isNull(k)) null else o.optInt(k)
            fun optNullableDouble(o: JSONObject?, k: String): Double? =
                if (o == null || !o.has(k) || o.isNull(k)) null else o.optDouble(k).takeIf { !it.isNaN() }

            val reportedStats = ArmoryReportedStats(
                health = optNullableInt(statsObj, "health"),
                mana = optNullableInt(statsObj, "mana"),
                itemLevel = optNullableInt(statsObj, "itemLevel"),
                strength = optNullableInt(statsObj, "strength"),
                agility = optNullableInt(statsObj, "agility"),
                intellect = optNullableInt(statsObj, "intellect"),
                stamina = optNullableInt(statsObj, "stamina"),
                spirit = optNullableInt(statsObj, "spirit"),
                critPct = optNullableDouble(statsObj, "critPct"),
                hastePct = optNullableDouble(statsObj, "hastePct"),
                hitPct = optNullableDouble(statsObj, "hitPct"),
                attackPower = optNullableInt(statsObj, "attackPower"),
                attackDps = optNullableDouble(statsObj, "attackDps"),
                spellPower = optNullableInt(statsObj, "spellPower"),
                healingPower = optNullableInt(statsObj, "healingPower"),
                manaRegen = optNullableInt(statsObj, "manaRegen"),
                armor = optNullableInt(statsObj, "armor"),
                dodgePct = optNullableDouble(statsObj, "dodgePct"),
                parryPct = optNullableDouble(statsObj, "parryPct"),
                blockPct = optNullableDouble(statsObj, "blockPct")
            )

            SavedArmoryProfileRecord(
                armoryUrl = url,
                locale = obj.optString("locale", "en-us"),
                characterId = if (obj.isNull("characterId")) null else obj.optString("characterId").takeIf { it.isNotBlank() },
                cachedCharacter = obj.optJSONObject("cachedCharacter")?.let(::decodeCharacter),
                localizedClassName = if (obj.isNull("localizedClassName")) null else obj.optString("localizedClassName").takeIf { it.isNotBlank() },
                raceName = if (obj.isNull("raceName")) null else obj.optString("raceName").takeIf { it.isNotBlank() },
                guildName = if (obj.isNull("guildName")) null else obj.optString("guildName").takeIf { it.isNotBlank() },
                professions = profs,
                reportedStats = reportedStats,
                talentTrees = readArmoryTalents(obj.optJSONArray("talentTrees")),
                missingFields = missing,
                blizzardLastUpdatedIso = if (obj.isNull("blizzardLastUpdatedIso")) null else obj.optString("blizzardLastUpdatedIso").takeIf { it.isNotBlank() },
                lastSuccessfulImportMs = if (obj.isNull("lastSuccessfulImportMs")) null else obj.optLong("lastSuccessfulImportMs", 0L).takeIf { it > 0L }
            )
        }.getOrNull()
    }

    private fun encodeCharacter(c: ForeverCharacter): JSONObject {
        val gearArr = JSONArray()
        c.equippedItems.forEach { item ->
            gearArr.put(
                JSONObject()
                    .put("slot", item.slot.name)
                    .put("itemId", item.itemId)
                    .put("name", item.name)
                    .put("itemLevel", item.itemLevel)
                    .put("rarity", item.rarity.name)
                    .put("enchantName", item.enchantName ?: JSONObject.NULL)
                    .put("stats", encodeStats(item.stats))
                    .put("weaponSpeedSec", item.weaponSpeedSec?.takeIf { it > 0.0 } ?: JSONObject.NULL)
                    .put("iconName", item.iconName ?: JSONObject.NULL)
            )
        }
        return JSONObject()
            .put("id", c.id)
            .put("name", c.name)
            .put("region", c.region.code)
            .put("ruleset", c.ruleset.apiName)
            .put("faction", c.faction.name)
            .put("wowClass", c.wowClass.name)
            .put("spec", c.spec)
            .put("level", c.level)
            .put("averageItemLevel", c.averageItemLevel)
            .put("sourceType", c.sourceType.name)
            .put("renderUrl", c.renderUrl ?: JSONObject.NULL)
            .put("talentsSummary", c.talentsSummary ?: JSONObject.NULL)
            .put("equippedItems", gearArr)
            .put("baseStats", encodeStats(c.baseStats))
            .put("updatedAtEpochMs", c.updatedAtEpochMs)
    }

    private fun decodeCharacter(obj: JSONObject): ForeverCharacter {
        val gear = mutableListOf<EquippedSlotItem>()
        obj.optJSONArray("equippedItems")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val iconName = if (!g.has("iconName") || g.isNull("iconName")) null
                else WowIconResolver.normalizeIconName(g.optString("iconName"))
                gear += EquippedSlotItem(
                    slot = GearSlot.fromRaw(g.optString("slot")),
                    itemId = g.optInt("itemId", 0),
                    name = g.optString("name"),
                    itemLevel = g.optInt("itemLevel", 0),
                    rarity = ItemRarity.fromRaw(g.optString("rarity")),
                    enchantName = if (g.isNull("enchantName")) null else g.optString("enchantName").takeIf { it.isNotBlank() },
                    stats = decodeStats(g.optJSONObject("stats")),
                    weaponSpeedSec = if (!g.has("weaponSpeedSec") || g.isNull("weaponSpeedSec")) {
                        null
                    } else {
                        g.optDouble("weaponSpeedSec", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                    },
                    iconName = iconName
                )
            }
        }
        return ForeverCharacter(
            id = obj.optString("id"),
            name = obj.optString("name"),
            region = WowRegion.fromCode(obj.optString("region")),
            ruleset = WowRuleset.fromApiName(obj.optString("ruleset")),
            faction = WowFaction.fromRaw(obj.optString("faction")),
            wowClass = WowClass.fromRaw(obj.optString("wowClass")),
            spec = obj.optString("spec"),
            level = obj.optInt("level", 60).coerceIn(1, 60),
            averageItemLevel = obj.optInt("averageItemLevel", 0).coerceAtLeast(0),
            sourceType = CharacterSourceType.fromRaw(obj.optString("sourceType")),
            renderUrl = if (obj.isNull("renderUrl")) null else obj.optString("renderUrl").takeIf { it.isNotBlank() },
            talentsSummary = if (obj.isNull("talentsSummary")) null else obj.optString("talentsSummary").takeIf { it.isNotBlank() },
            equippedItems = gear,
            baseStats = decodeStats(obj.optJSONObject("baseStats")),
            updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
        )
    }

    private fun encodeStats(s: CharacterStats): JSONObject = JSONObject()
        .put("strength", s.strength)
        .put("agility", s.agility)
        .put("stamina", s.stamina)
        .put("intellect", s.intellect)
        .put("spirit", s.spirit)
        .put("attackPower", s.attackPower)
        .put("spellPower", s.spellPower)
        .put("healingPower", s.healingPower)
        .put("hitPct", s.hitPct)
        .put("critPct", s.critPct)
        .put("hastePct", s.hastePct)
        .put("mp5", s.mp5)
        .put("armor", s.armor)
        .put("weaponDps", s.weaponDps)
        .put("defense", s.defense)
        .put("dodgePct", s.dodgePct)
        .put("parryPct", s.parryPct)
        .put("blockPct", s.blockPct)
        .put("blockValue", s.blockValue)

    private fun decodeStats(obj: JSONObject?): CharacterStats {
        if (obj == null) return CharacterStats()
        return CharacterStats(
            strength = obj.optDouble("strength", 0.0),
            agility = obj.optDouble("agility", 0.0),
            stamina = obj.optDouble("stamina", 0.0),
            intellect = obj.optDouble("intellect", 0.0),
            spirit = obj.optDouble("spirit", 0.0),
            attackPower = obj.optDouble("attackPower", 0.0),
            spellPower = obj.optDouble("spellPower", 0.0),
            healingPower = obj.optDouble("healingPower", 0.0),
            hitPct = obj.optDouble("hitPct", 0.0),
            critPct = obj.optDouble("critPct", 0.0),
            hastePct = obj.optDouble("hastePct", 0.0),
            mp5 = obj.optDouble("mp5", 0.0),
            armor = obj.optDouble("armor", 0.0),
            weaponDps = obj.optDouble("weaponDps", 0.0),
            defense = obj.optDouble("defense", 0.0),
            dodgePct = obj.optDouble("dodgePct", 0.0),
            parryPct = obj.optDouble("parryPct", 0.0),
            blockPct = obj.optDouble("blockPct", 0.0),
            blockValue = obj.optDouble("blockValue", 0.0)
        )
    }

    private fun encodeCloudBackupMetadata(meta: CloudBackupMetadata): String = JSONObject()
        .put("lastBackupEpochMs", meta.lastBackupEpochMs ?: JSONObject.NULL)
        .put("lastMigrationEpochMs", meta.lastMigrationEpochMs ?: JSONObject.NULL)
        .put("lastMigratedUid", meta.lastMigratedUid ?: JSONObject.NULL)
        .put("pendingMigrationUid", meta.pendingMigrationUid ?: JSONObject.NULL)
        .toString()

    private fun decodeCloudBackupMetadata(raw: String?): CloudBackupMetadata {
        if (raw.isNullOrBlank()) return CloudBackupMetadata()
        return runCatching {
            val obj = JSONObject(raw)
            CloudBackupMetadata(
                lastBackupEpochMs = if (obj.isNull("lastBackupEpochMs")) null else obj.optLong("lastBackupEpochMs", 0L).takeIf { it > 0L },
                lastMigrationEpochMs = if (obj.isNull("lastMigrationEpochMs")) null else obj.optLong("lastMigrationEpochMs", 0L).takeIf { it > 0L },
                lastMigratedUid = if (obj.isNull("lastMigratedUid")) null else obj.optString("lastMigratedUid").takeIf { it.isNotBlank() },
                pendingMigrationUid = if (obj.isNull("pendingMigrationUid")) null else obj.optString("pendingMigrationUid").takeIf { it.isNotBlank() }
            )
        }.getOrDefault(CloudBackupMetadata())
    }

    private fun encodeMarketRadarPreferences(prefsModel: MarketRadarPreferences): String {
        val pinnedArr = JSONArray()
        prefsModel.pinnedItemIds.filter { it > 0 }.sorted().forEach { pinnedArr.put(it) }
        val snoozedObj = JSONObject()
        prefsModel.snoozedUntilByItemId.forEach { (itemId, untilMs) ->
            if (itemId > 0 && untilMs > 0L) snoozedObj.put(itemId.toString(), untilMs)
        }
        return JSONObject()
            .put("sensitivity", prefsModel.sensitivity.storageKey)
            .put("pinnedItemIds", pinnedArr)
            .put("snoozedUntilByItemId", snoozedObj)
            .toString()
    }

    private fun decodeMarketRadarPreferences(raw: String?): MarketRadarPreferences {
        if (raw.isNullOrBlank()) return MarketRadarPreferences()
        return runCatching {
            val obj = JSONObject(raw)
            val sensitivity = MarketAlertSensitivity.fromStorageKey(obj.optString("sensitivity"))
            val pinned = mutableSetOf<Int>()
            obj.optJSONArray("pinnedItemIds")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val id = arr.optInt(i, 0)
                    if (id > 0) pinned += id
                }
            }
            val snoozed = mutableMapOf<Int, Long>()
            obj.optJSONObject("snoozedUntilByItemId")?.let { mapObj ->
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val id = k.toIntOrNull()?.takeIf { it > 0 } ?: continue
                    val until = mapObj.optLong(k, 0L)
                    if (until > 0L) snoozed[id] = until
                }
            }
            MarketRadarPreferences(
                sensitivity = sensitivity,
                pinnedItemIds = pinned,
                snoozedUntilByItemId = snoozed
            )
        }.getOrDefault(MarketRadarPreferences())
    }

    private fun encodeCampfireSync(sync: CampfireSync): JSONObject =
        encodeCampfireSyncJson(sync, ::encodeCharacter)

    private fun encodeWowheadReagentLookups(map: Map<Int, WowheadReagentLookupCacheEntry>): String {
        val obj = JSONObject()
        map.forEach { (itemId, entry) ->
            val recipesArr = JSONArray()
            entry.recipes.forEach { ref ->
                recipesArr.put(
                    JSONObject()
                        .put("id", ref.craftedItemId)
                        .put("name", ref.craftedName)
                )
            }
            obj.put(
                itemId.toString(),
                JSONObject()
                    .put("itemId", entry.itemId)
                    .put("itemName", entry.itemName ?: JSONObject.NULL)
                    .put("iconName", entry.iconName ?: JSONObject.NULL)
                    .put("checkedAtEpochMs", entry.checkedAtEpochMs)
                    .put("recipes", recipesArr)
            )
        }
        return obj.toString()
    }

    private fun decodeWowheadReagentLookups(raw: String?): Map<Int, WowheadReagentLookupCacheEntry> {
        if (raw.isNullOrBlank()) return emptyMap()
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
        val out = LinkedHashMap<Int, WowheadReagentLookupCacheEntry>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val itemId = key.toIntOrNull()?.takeIf { it > 0 } ?: continue
            val entryObj = obj.optJSONObject(key) ?: continue
            val itemName = if (entryObj.isNull("itemName")) null else entryObj.optString("itemName").takeIf { it.isNotBlank() }
            val iconName = if (!entryObj.has("iconName") || entryObj.isNull("iconName")) null
            else WowIconResolver.normalizeIconName(entryObj.optString("iconName"))
            val checkedAt = entryObj.optLong("checkedAtEpochMs", 0L)
            val recipesArr = entryObj.optJSONArray("recipes")
            val recipes = buildList {
                if (recipesArr != null) {
                    for (i in 0 until recipesArr.length()) {
                        val rObj = recipesArr.optJSONObject(i) ?: continue
                        val craftedId = rObj.optInt("id", 0)
                        val craftedName = rObj.optString("name").trim()
                        if (craftedId > 0 && craftedName.isNotBlank()) {
                            add(WowheadReagentRecipeRef(craftedItemId = craftedId, craftedName = craftedName))
                        }
                    }
                }
            }
            out[itemId] = WowheadReagentLookupCacheEntry(
                itemId = itemId,
                itemName = itemName,
                iconName = iconName,
                recipes = recipes,
                checkedAtEpochMs = checkedAt
            )
        }
        return out
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "maru_personal_local_store"
        private const val KEY_USE_CLASS_COLOR = "appearance_use_class_color"
        private const val KEY_MATCH_MARU_LOOK = "appearance_match_maru_look"
        private const val KEY_DARK_THEME = "appearance_dark_theme"
        private const val KEY_SHOW_RESET_TIMERS = "appearance_show_reset_timers"
        private const val KEY_FONT_CHOICE = "appearance_font_choice"
        private const val KEY_IGNORE_RARE_TRINKETS_RINGS_RELICS = "gear.ignore_rare_trinkets_rings_relics"
        private const val KEY_PROFESSION_PROFILES = "character_profession_profiles_json"
        private const val KEY_FARM_RUN_LOGS = "farm_run_logs_json"
        private const val KEY_CACHED_FARM_DROPS = "cached_farm_drop_observations_json"
        private const val KEY_PINNED_PLANS = "pinned_gold_plans_json"
        private const val KEY_WATCHED_ITEMS = "watched_items_json"
        private const val KEY_WATCH_MIGRATION_DONE = "watched_items_migrated_v1"
        private const val KEY_SAVED_ARMORY_PROFILE = "saved_armory_profile_json"
        private const val KEY_CLOUD_BACKUP_META = "cloud_backup_metadata_json"
        private const val KEY_LINKED_LUA_FILES = "linked_lua_files_json"
    private const val KEY_LUA_RELINK_HINTS = "linked_lua_relink_hints_v1_json"
        private const val KEY_SYNDICATOR_SNAPSHOTS = "syndicator_snapshots_json"
        private const val KEY_JOURNALATOR_STATS_SNAPSHOT = "journalator_stats_snapshot_json"
        private const val KEY_ATTUNE_SNAPSHOT = "attune_snapshot_v1_json"
        private const val KEY_ATTUNE_PACKAGE = "attune_definition_package_v1_json"
        private const val KEY_MARKET_RADAR_PREFS = "market_radar_prefs_json"
        private const val KEY_MAIN_CHARACTER_ID = "roster_main_character_id"
        private const val KEY_CHARACTER_ORDER = "roster_character_order_json"
        private const val PREFIX_ARMORY_PROFILE_V2 = "armory.profile.v2."
        private const val PREFIX_PLAY_INTENT = "play.intent."
        private const val PREFIX_IGNORED_FINDS = "campfire.ignored.finds."
        private const val PREFIX_SKIPPED_ATTUNE_CHAINS = "campfire.skipped.attune."
        private const val PREFIX_FOLLOWED_GUILD = "guild.followed.v1."
        private const val KEY_GUILD_CHRONICLE = "guild_chronicle_v1_json"
        private const val PREFIX_GUILD_MEMBER_NOTE = "guild.member.note.v1."
        private const val PREFIX_GUILD_PAIRING = "guild.pairing.v1."
        private const val PREFIX_GUILD_MEMBER_PROFILE = "guild.member.profile.v1."
        private const val KEY_ENGLISH_ITEM_NAMES = "verified_english_item_names_json"
        private const val KEY_WOWHEAD_REAGENT_LOOKUPS = "wowhead_reagent_lookups_json"
        private const val KEY_MATERIAL_VERDICT_MEMORY = "material_verdict_memory_json"
        private const val PREFIX_HEARTH_BASELINE = "hearth.baseline.v1."
        private const val KEY_SKETCHBOOK_MEMORIES = "hearth_sketchbook_memories_json"
        private const val KEY_HEARTH_KEEPSAKES = "hearth_keepsakes_json"
        private const val KEY_EQUIPMENT_TENURE = "hearth_equipment_tenure_v1_json"
        private const val KEY_ACK_ARRIVALS = "hearth_ack_arrivals_json"
        private const val KEY_LAST_SEEN_GUILD_EVENT_KEY = "last_seen_guild_event_key"
        private const val KEY_LAST_APP_OPEN_MS = "hearth_last_app_open_epoch_ms"
        private const val KEY_HEARTH_VISIT_DAYS = "hearth_visit_days_json"
        private const val KEY_MARU_GREETING_HISTORY = "hearth_maru_greeting_history_json"
        private const val KEY_POISE_PACKAGE = "poise_weight_package_v1_json"
        private const val KEY_POISE_SELECTIONS = "poise_character_selections_v1_json"
        private const val KEY_SOURCE_FRESHNESS = "source_freshness_v1_json"
    }
}

internal fun mergePersistedSourceFreshness(
    existing: PersistedSourceFreshness?,
    incoming: PersistedSourceFreshness
): PersistedSourceFreshness {
    if (existing == null) return incoming
    val mergedSynced = listOfNotNull(
        existing.lastSyncedAtMs?.takeIf { it > 0L },
        incoming.lastSyncedAtMs?.takeIf { it > 0L }
    ).maxOrNull()
    val mergedObserved = listOfNotNull(
        existing.dataObservedAtMs?.takeIf { it > 0L },
        incoming.dataObservedAtMs?.takeIf { it > 0L }
    ).maxOrNull()
    val mergedMarketObserved = listOfNotNull(
        existing.marketObservedAtMs?.takeIf { it > 0L },
        incoming.marketObservedAtMs?.takeIf { it > 0L }
    ).maxOrNull()
    val mergedSourceMod = listOfNotNull(
        existing.sourceModifiedAtMs?.takeIf { it > 0L },
        incoming.sourceModifiedAtMs?.takeIf { it > 0L }
    ).maxOrNull()
    val mergedDbMod = listOfNotNull(
        existing.itemDbModifiedAtMs?.takeIf { it > 0L },
        incoming.itemDbModifiedAtMs?.takeIf { it > 0L }
    ).maxOrNull()
    val incomingIsAtLeastAsNew = (incoming.lastSyncedAtMs ?: 0L) >= (existing.lastSyncedAtMs ?: 0L) &&
        (incoming.dataObservedAtMs ?: 0L) >= (existing.dataObservedAtMs ?: 0L)
    val mergedScoringKey = if (incomingIsAtLeastAsNew && incoming.scoringProfileKey != null) {
        incoming.scoringProfileKey
    } else {
        existing.scoringProfileKey ?: incoming.scoringProfileKey
    }
    return PersistedSourceFreshness(
        scopeKey = incoming.scopeKey,
        sourceId = incoming.sourceId,
        lastSyncedAtMs = mergedSynced,
        dataObservedAtMs = mergedObserved,
        scoringProfileKey = mergedScoringKey,
        sourceModifiedAtMs = mergedSourceMod,
        marketObservedAtMs = mergedMarketObserved,
        itemDbModifiedAtMs = mergedDbMod
    )
}

internal fun encodeCampfireSyncJson(
    sync: CampfireSync,
    encodeChar: (ForeverCharacter) -> JSONObject
): JSONObject = JSONObject()
    .put("gear", sync.gear?.let(encodeChar) ?: JSONObject.NULL)
    .put("previousGear", sync.previousGear?.let(encodeChar) ?: JSONObject.NULL)
    .put("market", sync.marketTime)
    .put("margins", JSONObject(sync.margins))
    .put("lines", JSONArray(sync.lines))
    .put("checked", sync.checked)
    .put("gearObserved", sync.gearObserved)
    .put("marketPool", sync.marketPool ?: JSONObject.NULL)
    .put("scoringProfileKey", sync.scoringProfileKey ?: JSONObject.NULL)
    .put("hasNewResult", sync.hasNewResult)
    .put("destinationKind", sync.destinationKind.name)
    .put("destinationSlot", sync.destinationSlot?.name ?: JSONObject.NULL)
    .put("destinationRecipeId", sync.destinationRecipeId ?: JSONObject.NULL)
    .put("destinationRecipeName", sync.destinationRecipeName ?: JSONObject.NULL)
    .put("destinationIsTransmute", sync.destinationIsTransmute)
    .put("destinationRecipeGain", sync.destinationRecipeGain ?: JSONObject.NULL)
    .put("reactionLine", sync.reactionLine ?: JSONObject.NULL)
    .put("armoryOutcome", sync.armoryOutcome.name)
    .put("guildOutcome", sync.guildOutcome.name)
    .put("marketOutcome", sync.marketOutcome.name)
    .put("luaOutcome", sync.luaOutcome.name)
    .put("spec", EquipmentTenureRules.normalizeSpec(sync.spec))
    .put("startedAt", sync.startedAt)

internal fun decodeCampfireSyncJson(
    json: JSONObject,
    decodeChar: (JSONObject) -> ForeverCharacter
): CampfireSync {
    val margins = json.optJSONObject("margins") ?: JSONObject()
    val lines = json.optJSONArray("lines") ?: JSONArray()
    val destKind = runCatching {
        CampfireDestinationKind.valueOf(json.optString("destinationKind", CampfireDestinationKind.NONE.name))
    }.getOrDefault(CampfireDestinationKind.NONE)
    val destSlot = json.optString("destinationSlot").takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { GearSlot.valueOf(it) }.getOrNull() }
    val destRecipeId = if (!json.has("destinationRecipeId") || json.isNull("destinationRecipeId")) {
        null
    } else {
        json.optInt("destinationRecipeId", 0).takeIf { it > 0 }
    }
    fun decodeOutcome(field: String): SyncSourceOutcome = runCatching {
        SyncSourceOutcome.valueOf(json.optString(field, SyncSourceOutcome.NOT_ATTEMPTED.name))
    }.getOrDefault(SyncSourceOutcome.NOT_ATTEMPTED)
    val gear = json.optJSONObject("gear")?.let(decodeChar)
    val spec = if (json.has("spec") && !json.isNull("spec")) {
        EquipmentTenureRules.normalizeSpec(json.optString("spec"))
    } else {
        EquipmentTenureRules.normalizeSpec(gear?.spec)
    }
    return CampfireSync(
        gear = gear,
        marketTime = json.optLong("market", 0L),
        margins = margins.keys().asSequence().associateWith { margins.getLong(it) },
        lines = (0 until lines.length()).map { lines.getString(it) },
        checked = json.optLong("checked", 0L),
        gearObserved = json.optLong("gearObserved", 0L),
        marketPool = json.optString("marketPool").takeIf { it.isNotBlank() && it != "null" },
        scoringProfileKey = json.optString("scoringProfileKey").takeIf { it.isNotBlank() && it != "null" },
        hasNewResult = json.optBoolean("hasNewResult", false),
        destinationKind = destKind,
        destinationSlot = destSlot,
        destinationRecipeId = destRecipeId,
        destinationRecipeName = json.optString("destinationRecipeName").takeIf { it.isNotBlank() && it != "null" },
        destinationIsTransmute = json.optBoolean("destinationIsTransmute", false),
        destinationRecipeGain = if (!json.has("destinationRecipeGain") || json.isNull("destinationRecipeGain")) null else json.optLong("destinationRecipeGain"),
        reactionLine = json.optString("reactionLine").takeIf { it.isNotBlank() && it != "null" },
        previousGear = json.optJSONObject("previousGear")?.let(decodeChar),
        armoryOutcome = decodeOutcome("armoryOutcome"),
        guildOutcome = decodeOutcome("guildOutcome"),
        marketOutcome = decodeOutcome("marketOutcome"),
        luaOutcome = decodeOutcome("luaOutcome"),
        spec = spec,
        startedAt = json.optLong("startedAt", 0L)
    )
}

internal fun normalizeLinkedLuaFiles(files: List<LinkedLuaFile>): List<LinkedLuaFile> {
    val byUri = LinkedHashMap<String, LinkedLuaFile>()
    files.forEach { entry ->
        val uri = entry.uriString.trim()
        if (uri.isBlank()) return@forEach
        val name = entry.displayName.trim().ifBlank { "SavedVariables.lua" }
        byUri[uri] = entry.copy(
            uriString = uri,
            displayName = name,
            detectedKind = entry.detectedKind?.trim()?.takeIf { it.isNotBlank() },
            lastSyncedAtMs = entry.lastSyncedAtMs?.takeIf { it > 0L },
            lastError = entry.lastError?.trim()?.takeIf { it.isNotBlank() },
            syncNote = entry.syncNote?.trim()?.takeIf { it.isNotBlank() }
        )
    }
    return byUri.values.toList()
}

internal fun upsertLinkedLuaFilesList(
    existing: List<LinkedLuaFile>,
    incoming: List<LinkedLuaFile>
): List<LinkedLuaFile> {
    val byUri = LinkedHashMap<String, LinkedLuaFile>()
    normalizeLinkedLuaFiles(existing).forEach { byUri[it.uriString] = it }
    normalizeLinkedLuaFiles(incoming).forEach { inc ->
        val prev = byUri[inc.uriString]
        byUri[inc.uriString] = if (prev == null) {
            inc
        } else {
            prev.copy(
                displayName = inc.displayName.ifBlank { prev.displayName },
                detectedKind = inc.detectedKind ?: prev.detectedKind,
                lastSyncedAtMs = inc.lastSyncedAtMs ?: prev.lastSyncedAtMs,
                lastError = inc.lastError,
                syncNote = inc.syncNote ?: prev.syncNote
            )
        }
    }
    return byUri.values.toList()
}

/**
 * Strictly idempotent merge of transferred [incoming] personal state into [current]:
 * - Preserves transferred roster order & main character without creating duplicates.
 * - Unions per-character ignores and restores roles (`playIntents`).
 * - Restores `campfire`, `syncs`, `savedArmoryProfiles`, and `followedGuilds` directly
 *   without manufacturing false accomplishments or guild milestones (even if imported twice).
 */
internal fun mergePersonalStateIdempotent(
    current: PersonalLocalState,
    incoming: PersonalLocalState,
    presence: TransferPersonalPresence = TransferPersonalPresence(),
    referenceNowMs: Long = 0L
): PersonalLocalState {
    // Roster order: incoming order takes precedence when present, preserving any extra local IDs after it
    val mergedOrder = (incoming.characterOrder + current.characterOrder)
        .filter { it.isNotBlank() }
        .distinct()
    val mergedMain = incoming.mainCharacterId?.takeIf { it.isNotBlank() }
        ?: current.mainCharacterId?.takeIf { it.isNotBlank() }
        ?: mergedOrder.firstOrNull()

    // Per-character ignores: set union (strictly idempotent)
    val mergedIgnores = (current.ignoredFindItemIds.keys + incoming.ignoredFindItemIds.keys)
        .associateWith { id ->
            (current.ignoredFindItemIds[id].orEmpty() + incoming.ignoredFindItemIds[id].orEmpty())
                .filter { it > 0 }
                .toSet()
        }
        .filterValues { it.isNotEmpty() }

    val mergedSkippedAttuneChains = (current.skippedAttuneChainIds.keys + incoming.skippedAttuneChainIds.keys)
        .associateWith { id ->
            (current.skippedAttuneChainIds[id].orEmpty() + incoming.skippedAttuneChainIds[id].orEmpty())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        .filterValues { it.isNotEmpty() }

    // Per-character roles: incoming wins when present, keeping local-only characters intact
    val mergedPlayIntents = current.playIntents + incoming.playIntents

    // Followed guilds: keep record with newer check or higher syncCount while preserving per-event timestamps
    val mergedGuilds = current.followedGuilds.toMutableMap()
    incoming.followedGuilds.forEach { (key, inc) ->
        val cur = mergedGuilds[key]
        if (cur == null) {
            mergedGuilds[key] = inc
        } else {
            val incTime = inc.lastCheckedAtEpochMs ?: inc.followedAtEpochMs
            val curTime = cur.lastCheckedAtEpochMs ?: cur.followedAtEpochMs
            val primary = if (incTime > curTime || (incTime == curTime && inc.syncCount > cur.syncCount)) inc else cur
            val secondary = if (primary === inc) cur else inc
            val mergedMilestones = GuildLedger.mergeMilestones(
                guildKey = primary.guildKey,
                existing = secondary.lastMilestones,
                existingFallbackObservedAt = secondary.lastMilestonesObservedAtEpochMs ?: secondary.lastCheckedAtEpochMs,
                incoming = primary.lastMilestones,
                incomingFallbackObservedAt = primary.lastMilestonesObservedAtEpochMs ?: primary.lastCheckedAtEpochMs,
                nowMs = maxOf(incTime, curTime)
            )
            val mergedObservedAt = mergedMilestones.mapNotNull { it.detectedAtMillis?.takeIf { ts -> ts > 0L } }.maxOrNull()
                ?: primary.lastMilestonesObservedAtEpochMs
            mergedGuilds[key] = primary.copy(
                lastMilestones = mergedMilestones,
                lastMilestonesObservedAtEpochMs = if (mergedMilestones.isEmpty()) null else mergedObservedAt
            )
        }
    }

    // Permanent Guild Chronicle: recover legacy incoming guilds if absent on both sides, then idempotently merge
    val incomingChronicle = GuildChronicle.recoverFromLegacyState(
        currentChronicle = incoming.guildChronicle,
        followedGuilds = incoming.followedGuilds.filterKeys {
            it !in current.guildChronicle.guilds && it !in incoming.guildChronicle.guilds
        },
        cachedMemberProfiles = incoming.cachedGuildMemberProfiles,
        savedArmoryProfiles = incoming.savedArmoryProfiles
    )
    val mergedGuildChronicle = GuildChronicle.mergeStates(current.guildChronicle, incomingChronicle)

    // Campfire memory: direct restore (never calls observe() -> zero false gear arrivals!)
    val mergedCampfire = current.campfire.toMutableMap()
    incoming.campfire.forEach { (key, inc) ->
        val cur = mergedCampfire[key]
        val curSpecUnknown = cur != null && EquipmentTenureRules.normalizeSpec(cur.spec) == EquipmentTenureRules.UNKNOWN_SPEC
        val incSpecKnown = EquipmentTenureRules.normalizeSpec(inc.spec) != EquipmentTenureRules.UNKNOWN_SPEC
        if (cur == null || inc.observed > cur.observed ||
            (inc.observed == cur.observed && (
                (cur.previous == null && inc.previous != null) ||
                    (curSpecUnknown && incSpecKnown)
                ))
        ) {
            mergedCampfire[key] = inc
        }
    }

    // Campfire syncs: direct restore (keeps newer checked/gearObserved -> zero false accomplishments!)
    val mergedSyncs = current.syncs.toMutableMap()
    incoming.syncs.forEach { (key, inc) ->
        val cur = mergedSyncs[key]
        val curSpecUnknown = cur != null && EquipmentTenureRules.normalizeSpec(cur.spec) == EquipmentTenureRules.UNKNOWN_SPEC
        val incSpecKnown = EquipmentTenureRules.normalizeSpec(inc.spec) != EquipmentTenureRules.UNKNOWN_SPEC
        if (cur == null || inc.checked > cur.checked || inc.gearObserved > cur.gearObserved ||
            (inc.checked == cur.checked && inc.gearObserved == cur.gearObserved && curSpecUnknown && incSpecKnown)
        ) {
            mergedSyncs[key] = inc
        }
    }

    // Saved Armory profiles: keep newer import per key
    val mergedArmory = current.savedArmoryProfiles.toMutableMap()
    incoming.savedArmoryProfiles.forEach { (key, inc) ->
        val cur = mergedArmory[key]
        val incTs = inc.lastSuccessfulImportMs ?: 0L
        val curTs = cur?.lastSuccessfulImportMs ?: 0L
        if (cur == null || incTs > curTs) {
            mergedArmory[key] = inc
        }
    }

    // Professions: merge per character (incoming wins if local absent or incoming has more professions/recipes)
    val mergedProfs = current.professionProfiles.toMutableMap()
    incoming.professionProfiles.forEach { (charId, inc) ->
        val cur = mergedProfs[charId]
        if (cur == null) {
            mergedProfs[charId] = inc
        } else {
            // Skill levels only ever go up: never let an older backup lower a trained skill.
            val profMap = (cur.professions + inc.professions)
                .groupBy { it.name.lowercase() }
                .values
                .map { group -> group.maxByOrNull { it.skillLevel }!! }
            // Exact quantities: whichever side observed the bank/inventory more recently wins conflicts;
            // ids known to only one side are always kept. Ties keep the local value (idempotent).
            val incomingNewer = transferBankObservedAt(incoming, charId) > transferBankObservedAt(current, charId)
            val mergedOwned = if (incomingNewer) cur.ownedMaterials + inc.ownedMaterials
            else inc.ownedMaterials + cur.ownedMaterials
            mergedProfs[charId] = CharacterProfessionProfile(
                characterId = charId,
                professions = profMap,
                knownRecipeIds = cur.knownRecipeIds + inc.knownRecipeIds,
                ownedMaterials = mergedOwned,
                scannedRecipes = mergeScannedRecipes(cur.scannedRecipes, inc.scannedRecipes),
                presentMaterialIds = (cur.presentMaterialIds + inc.presentMaterialIds) - mergedOwned.keys
            )
        }
    }

    // Pinned gold plans: deduplicate by id, newest first
    val mergedPins = (incoming.pinnedPlans + current.pinnedPlans)
        .distinctBy { it.id }
        .sortedByDescending { it.pinnedAtEpochMs }
        .take(40)

    // Unified Watch items: merge incoming + current by itemId, migrating legacy incoming pins if needed
    val normalizedIncomingWatched = if (incoming.watchedItems.isNotEmpty()) {
        incoming.watchedItems
    } else if (incoming.pinnedPlans.isNotEmpty() || incoming.marketRadar.pinnedItemIds.isNotEmpty()) {
        migrateLegacyPinsToWatchedItems(
            existingWatched = emptyList(),
            legacyPinnedPlans = incoming.pinnedPlans,
            legacyRadarPinnedIds = incoming.marketRadar.pinnedItemIds
        )
    } else {
        emptyList()
    }
    val mergedWatchedMap = LinkedHashMap<Int, WatchedItemRecord>()
    current.watchedItems.forEach { rec ->
        if (rec.itemId > 0) mergedWatchedMap[rec.itemId] = rec
    }
    normalizedIncomingWatched.forEach { inc ->
        if (inc.itemId <= 0) return@forEach
        val cur = mergedWatchedMap[inc.itemId]
        if (cur == null) {
            mergedWatchedMap[inc.itemId] = inc
        } else {
            val useIncoming = inc.watchedAtEpochMs > cur.watchedAtEpochMs
            val (preferred, other) = if (useIncoming) inc to cur else cur to inc
            val baselineRecord = if (preferred.baselineBuyoutCopper != null) preferred else other
            mergedWatchedMap[inc.itemId] = WatchedItemRecord(
                itemId = inc.itemId,
                itemName = (if (useIncoming) inc.itemName else cur.itemName).ifBlank { cur.itemName.ifBlank { inc.itemName } },
                baselineBuyoutCopper = baselineRecord.baselineBuyoutCopper,
                watchedAtEpochMs = maxOf(cur.watchedAtEpochMs, inc.watchedAtEpochMs),
                sourceKind = if (useIncoming) inc.sourceKind else cur.sourceKind,
                sourceNote = (if (useIncoming) inc.sourceNote else cur.sourceNote) ?: cur.sourceNote ?: inc.sourceNote,
                baselineSourceId = baselineRecord.baselineSourceId
            )
        }
    }
    val mergedWatched = mergedWatchedMap.values
        .sortedWith(compareByDescending<WatchedItemRecord> { it.watchedAtEpochMs }.thenBy { it.itemId })
        .take(80)

    val mergedSnoozes = (current.marketRadar.snoozedUntilByItemId.keys + incoming.marketRadar.snoozedUntilByItemId.keys)
        .associateWith { id ->
            maxOf(
                current.marketRadar.snoozedUntilByItemId[id] ?: 0L,
                incoming.marketRadar.snoozedUntilByItemId[id] ?: 0L
            )
        }
        .filterValues { it > 0L }
    val mergedRadar = MarketRadarPreferences(
        sensitivity = if (presence.marketRadarSensitivity) {
            incoming.marketRadar.sensitivity
        } else {
            current.marketRadar.sensitivity
        },
        pinnedItemIds = mergedWatched.map { it.itemId }.toSet(),
        snoozedUntilByItemId = mergedSnoozes
    )

    // Farm run logs: deduplicate by id, newest first
    val mergedLogs = (incoming.farmRunLogs + current.farmRunLogs)
        .distinctBy { it.id }
        .sortedByDescending { it.recordedAtEpochMs }
        .take(120)

    // Leveling selections: merge by characterId
    val mergedLeveling = current.levelingSelections + incoming.levelingSelections

    // Material verdict history: keep newer observation per key without manufacturing flips
    val mergedVerdicts = current.materialVerdictMemory.toMutableMap()
    incoming.materialVerdictMemory.forEach { (key, inc) ->
        val cur = mergedVerdicts[key]
        if (cur == null || inc.observedAtEpochMs > cur.observedAtEpochMs) {
            mergedVerdicts[key] = inc
        }
    }

    // Addon snapshots restored from a transfer: keep whichever side is newer; ties keep local.
    val mergedSyndicator = current.syndicatorSnapshots.toMutableMap()
    incoming.syndicatorSnapshots.forEach { (key, inc) ->
        val cur = mergedSyndicator[key]
        if (cur == null || inc.syncedAtMs > cur.syncedAtMs) mergedSyndicator[key] = inc
    }
    val mergedJournalator = newerBy(current.journalatorStatsSnapshot, incoming.journalatorStatsSnapshot) { it.syncedAtMs }
    val mergedAttuneSnapshot = mergeAttuneSnapshotsIdempotent(
        current = current.attuneSnapshot,
        incoming = incoming.attuneSnapshot,
        referenceNowMs = referenceNowMs
    )
    val mergedAttunePackage = newerBy(current.attunePackage, incoming.attunePackage) { it.importedAtMs }
    val mergedPoisePackage = newerBy(current.poisePackage, incoming.poisePackage) { it.importedAtMs }
    val mergedRelinkHints = (current.linkedLuaRelinkHints + incoming.linkedLuaRelinkHints)
        .groupBy { it.displayName.lowercase() }
        .values
        .map { group -> group.maxByOrNull { it.lastSyncedAtMs ?: 0L }!! }
        .sortedBy { it.displayName.lowercase() }

    // Guild planning notes: keep newer update per member key
    val mergedGuildNotes = current.guildMemberPlanningNotes.toMutableMap()
    incoming.guildMemberPlanningNotes.forEach { (key, inc) ->
        val cur = mergedGuildNotes[key]
        if (cur == null || inc.updatedAtEpochMs > cur.updatedAtEpochMs) {
            mergedGuildNotes[key] = inc
        }
    }

    // Per-character guild pairings & "Next time we play" notes: keep newer update per pairing key
    val mergedGuildPairings = current.guildPairings.toMutableMap()
    incoming.guildPairings.forEach { (key, inc) ->
        val cur = mergedGuildPairings[key]
        if (cur == null || inc.updatedAtEpochMs > cur.updatedAtEpochMs) {
            mergedGuildPairings[key] = inc
        }
    }

    // Cached guildmate profiles: merge per member key preserving newer checks & prior verified data
    val mergedCachedGuildProfiles = current.cachedGuildMemberProfiles.toMutableMap()
    incoming.cachedGuildMemberProfiles.forEach { (key, inc) ->
        mergedCachedGuildProfiles[key] = GuildPlanning.mergeCachedProfile(mergedCachedGuildProfiles[key], inc)
    }

    // Hearth baselines, sketchbook memories, and keepsakes: idempotent union preserving original snapshots
    val mergedBaselines = current.characterHearthBaselines.toMutableMap()
    incoming.characterHearthBaselines.forEach { (key, inc) ->
        val cur = mergedBaselines[key]
        if (cur == null) {
            mergedBaselines[key] = inc
        } else {
            val incomingBankNewer = (inc.lastBankObservedEpochMs ?: 0L) > (cur.lastBankObservedEpochMs ?: 0L)
            mergedBaselines[key] = cur.copy(
                firstSeenEpochMs = minOf(cur.firstSeenEpochMs, inc.firstSeenEpochMs),
                firstSeenLevel = minOf(cur.firstSeenLevel, inc.firstSeenLevel),
                lastObservedLevel = maxOf(cur.lastObservedLevel, inc.lastObservedLevel),
                firstSeenProfessionSkills = cur.firstSeenProfessionSkills + inc.firstSeenProfessionSkills.filterKeys { it !in cur.firstSeenProfessionSkills },
                lastObservedProfessionSkills = (cur.lastObservedProfessionSkills.keys + inc.lastObservedProfessionSkills.keys).associateWith { p ->
                    maxOf(cur.lastObservedProfessionSkills[p] ?: 0, inc.lastObservedProfessionSkills[p] ?: 0)
                },
                lastBankImportHash = if (incomingBankNewer || cur.lastBankImportHash == null) {
                    inc.lastBankImportHash ?: cur.lastBankImportHash
                } else {
                    cur.lastBankImportHash
                },
                lastBankObservedEpochMs = maxOfNotNull(cur.lastBankObservedEpochMs, inc.lastBankObservedEpochMs)
            )
        }
    }
    val mergedSketchbook = mergeSketchbookMemories(current.sketchbookMemories, incoming.sketchbookMemories)
    val mergedKeepsakes = mergeHearthKeepsakes(current.hearthKeepsakes, incoming.hearthKeepsakes)
    val mergedEquipmentTenure = EquipmentTenureTracker.mergeRecords(current.equipmentTenure, incoming.equipmentTenure)
    val mergedAcks = mergeAcknowledgedArrivalKeys(current.acknowledgedArrivalKeys, incoming.acknowledgedArrivalKeys)
    val mergedLastOpen = maxOfNotNull(current.lastAppOpenEpochMs, incoming.lastAppOpenEpochMs)
    val mergedVisitDays = (current.hearthVisitDays + incoming.hearthVisitDays).sorted().toSet()
    val mergedGreetingHistory = mergeMaruGreetingMemory(current.maruGreetingHistory, incoming.maruGreetingHistory)

    val mergedAppearance = AppearanceSettings(
        useClassColor = if (presence.appearanceUseClassColor) incoming.appearance.useClassColor else current.appearance.useClassColor,
        matchMaruClassLook = if (presence.appearanceMatchMaruClassLook) incoming.appearance.matchMaruClassLook else current.appearance.matchMaruClassLook,
        darkTheme = if (presence.appearanceDarkTheme) incoming.appearance.darkTheme else current.appearance.darkTheme,
        showResetTimers = if (presence.appearanceShowResetTimers) incoming.appearance.showResetTimers else current.appearance.showResetTimers,
        fontChoice = if (presence.appearanceFontChoice) incoming.appearance.fontChoice else current.appearance.fontChoice
    )

    return current.copy(
        enchantReminders = if (presence.enchantReminders) incoming.enchantReminders else current.enchantReminders,
        ignoreRareTrinketsRingsRelicsForUpgradePrompts = if (presence.ignoreRareTrinketsRingsRelics) {
            incoming.ignoreRareTrinketsRingsRelicsForUpgradePrompts
        } else {
            current.ignoreRareTrinketsRingsRelicsForUpgradePrompts
        },
        appearance = mergedAppearance,
        mainCharacterId = mergedMain,
        characterOrder = mergedOrder,
        playIntents = mergedPlayIntents,
        ignoredFindItemIds = mergedIgnores,
        skippedAttuneChainIds = mergedSkippedAttuneChains,
        followedGuilds = mergedGuilds,
        guildChronicle = mergedGuildChronicle,
        guildMemberPlanningNotes = mergedGuildNotes,
        guildPairings = mergedGuildPairings,
        cachedGuildMemberProfiles = mergedCachedGuildProfiles,
        verifiedEnglishItemNames = current.verifiedEnglishItemNames + incoming.verifiedEnglishItemNames,
        wowheadReagentLookups = current.wowheadReagentLookups + incoming.wowheadReagentLookups,
        materialVerdictMemory = mergedVerdicts,
        characterHearthBaselines = mergedBaselines,
        sketchbookMemories = mergedSketchbook,
        hearthKeepsakes = mergedKeepsakes,
        equipmentTenure = mergedEquipmentTenure,
        acknowledgedArrivalKeys = mergedAcks,
        lastSeenGuildEventKey = newerGuildEventKey(current.lastSeenGuildEventKey, incoming.lastSeenGuildEventKey),
        lastAppOpenEpochMs = mergedLastOpen,
        hearthVisitDays = mergedVisitDays,
        maruGreetingHistory = mergedGreetingHistory,
        campfire = mergedCampfire,
        syncs = mergedSyncs,
        savedArmoryProfiles = mergedArmory,
        savedArmoryProfile = mergedArmory.values.maxByOrNull { it.lastSuccessfulImportMs ?: 0L }
            ?: current.savedArmoryProfile
            ?: incoming.savedArmoryProfile,
        professionProfiles = mergedProfs,
        pinnedPlans = mergedPins,
        farmRunLogs = mergedLogs,
        levelingSelections = mergedLeveling,
        marketRadar = mergedRadar,
        watchedItems = mergedWatched,
        syndicatorSnapshots = mergedSyndicator,
        journalatorStatsSnapshot = mergedJournalator,
        attuneSnapshot = mergedAttuneSnapshot,
        attunePackage = mergedAttunePackage,
        poisePackage = mergedPoisePackage,
        poiseSelectionsByCharId = incoming.poiseSelectionsByCharId + current.poiseSelectionsByCharId,
        linkedLuaRelinkHints = mergedRelinkHints
    )
}

/** Most recent bank/inventory observation recorded for [characterId] across its Hearth baselines. */
internal fun transferBankObservedAt(state: PersonalLocalState, characterId: String): Long =
    state.characterHearthBaselines
        .filter { (key, base) -> key == characterId || key.startsWith("$characterId|") || base.characterKey.startsWith("$characterId|") }
        .values
        .maxOfOrNull { it.lastBankObservedEpochMs ?: 0L }
        ?: 0L

/**
 * Guild event keys look like `guildKey|newestObservedAtMs|signature`. The key with the newer
 * timestamp is the later acknowledgement; restoring an older key must never make an already
 * acknowledged event look new again. Unparseable keys keep the local value.
 */
internal fun newerGuildEventKey(current: String?, incoming: String?): String? {
    if (incoming.isNullOrBlank()) return current
    if (current.isNullOrBlank()) return incoming
    if (current == incoming) return current
    val curTs = guildEventKeyTimestamp(current)
    val incTs = guildEventKeyTimestamp(incoming)
    return if (curTs != null && incTs != null && incTs > curTs) incoming else current
}

private fun guildEventKeyTimestamp(key: String): Long? {
    val parts = key.split('|')
    // GuildLedger.latestGuildEventKey produces "${guildKey}|$newestObservedAt|$signature" where
    // guildKey itself may contain '|' (e.g. "eu|slug"). Timestamp is always the second-to-last part.
    parts.getOrNull(parts.size - 2)?.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
    return parts.firstNotNullOfOrNull { seg -> seg.toLongOrNull()?.takeIf { it >= 1_000_000_000_000L } }
}

private fun <T> newerBy(current: T?, incoming: T?, stamp: (T) -> Long): T? = when {
    incoming == null -> current
    current == null -> incoming
    stamp(incoming) > stamp(current) -> incoming
    else -> current
}

private enum class AttuneSurveyReliability {
    RELIABLE,
    FUTURE_UNRELIABLE,
    MISSING_OR_INVALID
}

private fun attuneFutureSkewLimitMs(referenceNowMs: Long): Long =
    if (referenceNowMs <= Long.MAX_VALUE - AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS) {
        referenceNowMs + AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS
    } else {
        Long.MAX_VALUE
    }

private fun classifyAttuneSurveyTimestamp(
    surveyEpochSec: Long,
    referenceNowMs: Long
): AttuneSurveyReliability {
    if (surveyEpochSec <= 0L) return AttuneSurveyReliability.MISSING_OR_INVALID
    val surveyMs = try {
        Math.multiplyExact(surveyEpochSec, 1000L)
    } catch (_: ArithmeticException) {
        return AttuneSurveyReliability.MISSING_OR_INVALID
    }
    if (referenceNowMs > 0L && surveyMs > attuneFutureSkewLimitMs(referenceNowMs)) {
        return AttuneSurveyReliability.FUTURE_UNRELIABLE
    }
    return AttuneSurveyReliability.RELIABLE
}

private fun isReliableAttuneSnapshotSyncMs(syncedAtMs: Long, referenceNowMs: Long): Boolean {
    if (syncedAtMs <= 0L) return false
    if (referenceNowMs > 0L && syncedAtMs > attuneFutureSkewLimitMs(referenceNowMs)) {
        return false
    }
    return true
}

private fun attuneBaseName(record: AttuneToonRecord): String {
    val fromName = SavedVariablesIdentity.normalizeCharacterName(
        SavedVariablesIdentity.splitCharacterRealmKey(record.name).first
    )
    if (fromName.isNotEmpty()) return fromName
    val fromKey = SavedVariablesIdentity.normalizeCharacterName(
        SavedVariablesIdentity.splitCharacterRealmKey(record.tableKey).first
    )
    if (fromKey.isNotEmpty()) return fromKey
    return SavedVariablesIdentity.normalizeCharacterName(record.tableKey)
}

private fun attuneRealmNorm(record: AttuneToonRecord): String {
    val explicit = SavedVariablesIdentity.normalizeRealmKey(record.realm)
    if (explicit.isNotEmpty()) return explicit
    val fromKey = SavedVariablesIdentity.splitCharacterRealmKey(record.tableKey).second
    val keyRealm = SavedVariablesIdentity.normalizeRealmKey(fromKey)
    if (keyRealm.isNotEmpty()) return keyRealm
    val fromName = SavedVariablesIdentity.splitCharacterRealmKey(record.name).second
    return SavedVariablesIdentity.normalizeRealmKey(fromName)
}

private fun attuneClassToken(record: AttuneToonRecord): String? =
    record.wowClass?.name ?: SavedVariablesIdentity.normalizeClassToken(record.rawClass)

private fun attuneFactionToken(record: AttuneToonRecord): String? =
    record.faction?.name ?: record.rawFaction?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

private fun attuneRecordsCompatible(a: AttuneToonRecord, b: AttuneToonRecord): Boolean {
    val nameA = attuneBaseName(a)
    val nameB = attuneBaseName(b)
    if (nameA.isEmpty() || nameA != nameB) return false
    // Never conflate owned characters (1), surveyed guildmates (0), and unknown ownership (null).
    if (a.ownerRaw != b.ownerRaw) return false
    val realmA = attuneRealmNorm(a)
    val realmB = attuneRealmNorm(b)
    if (realmA.isNotEmpty() && realmB.isNotEmpty() && realmA != realmB) return false
    if (a.region != null && b.region != null && a.region != b.region) return false
    val classA = attuneClassToken(a)
    val classB = attuneClassToken(b)
    if (classA != null && classB != null && classA != classB) return false
    val factionA = attuneFactionToken(a)
    val factionB = attuneFactionToken(b)
    if (factionA != null && factionB != null && factionA != factionB) return false
    return true
}

private fun pickPreferredAttuneRecord(
    current: AttuneToonRecord,
    incoming: AttuneToonRecord,
    referenceNowMs: Long
): AttuneToonRecord {
    val curRel = classifyAttuneSurveyTimestamp(current.surveyEpochSec, referenceNowMs)
    val incRel = classifyAttuneSurveyTimestamp(incoming.surveyEpochSec, referenceNowMs)
    return when {
        incRel == AttuneSurveyReliability.RELIABLE && curRel != AttuneSurveyReliability.RELIABLE -> incoming
        curRel == AttuneSurveyReliability.RELIABLE && incRel != AttuneSurveyReliability.RELIABLE -> current
        incRel == AttuneSurveyReliability.RELIABLE && curRel == AttuneSurveyReliability.RELIABLE ->
            if (incoming.surveyEpochSec > current.surveyEpochSec) incoming else current
        else -> current
    }
}

/**
 * Character-level, strictly idempotent merge for [AttuneSnapshot].
 *
 * - Preserves characters present in only one snapshot.
 * - For uniquely matched compatible characters (same normalized name, ownership flag, and
 *   non-conflicting realm/region/class/faction), selects the whole winning record using its
 *   reliable `surveyEpochSec` rather than the file's `syncedAtMs` and never unions step lists.
 * - Leaves ambiguous or conflicting same-name entries separate without overwriting either side.
 */
internal fun mergeAttuneSnapshotsIdempotent(
    current: AttuneSnapshot?,
    incoming: AttuneSnapshot?,
    referenceNowMs: Long = 0L
): AttuneSnapshot? {
    if (incoming == null) return current
    if (current == null) return incoming
    if (incoming.toons.isEmpty()) {
        return if (current.toons.isNotEmpty()) {
            current
        } else {
            val preferInc = shouldPreferIncomingAttuneMeta(current, incoming, referenceNowMs)
            AttuneSnapshot(
                addonVersion = if (preferInc) {
                    incoming.addonVersion?.takeIf { it.isNotBlank() } ?: current.addonVersion
                } else {
                    current.addonVersion?.takeIf { it.isNotBlank() } ?: incoming.addonVersion
                },
                websiteUrl = if (preferInc) {
                    incoming.websiteUrl?.takeIf { it.isNotBlank() } ?: current.websiteUrl
                } else {
                    current.websiteUrl?.takeIf { it.isNotBlank() } ?: incoming.websiteUrl
                },
                toons = emptyList(),
                syncedAtMs = if (preferInc) incoming.syncedAtMs else current.syncedAtMs
            )
        }
    }

    val resultToons = current.toons.toMutableList()
    val uniqueIncoming = incoming.toons.distinct()

    // Count how many distinct incoming records are compatible with each original local index
    // so multiple compatible incoming entries for one local character are treated as ambiguous.
    val incomingMatchesPerCurrent = IntArray(current.toons.size)
    val currentMatchesByIncoming = uniqueIncoming.map { inc ->
        val matches = current.toons.indices.filter { idx -> attuneRecordsCompatible(current.toons[idx], inc) }
        matches.forEach { idx -> incomingMatchesPerCurrent[idx]++ }
        matches
    }

    uniqueIncoming.forEachIndexed { incIdx, inc ->
        // Exact duplicate already present — skip for strict idempotency (even among ambiguous entries).
        if (resultToons.any { it == inc }) return@forEachIndexed
        val matches = currentMatchesByIncoming[incIdx]
        if (matches.size == 1) {
            val curIdx = matches[0]
            if (incomingMatchesPerCurrent[curIdx] == 1) {
                resultToons[curIdx] = pickPreferredAttuneRecord(current.toons[curIdx], inc, referenceNowMs)
                return@forEachIndexed
            }
        }
        resultToons.add(inc)
    }

    val preferInc = shouldPreferIncomingAttuneMeta(current, incoming, referenceNowMs)
    return AttuneSnapshot(
        addonVersion = if (preferInc) {
            incoming.addonVersion?.takeIf { it.isNotBlank() } ?: current.addonVersion
        } else {
            current.addonVersion?.takeIf { it.isNotBlank() } ?: incoming.addonVersion
        },
        websiteUrl = if (preferInc) {
            incoming.websiteUrl?.takeIf { it.isNotBlank() } ?: current.websiteUrl
        } else {
            current.websiteUrl?.takeIf { it.isNotBlank() } ?: incoming.websiteUrl
        },
        toons = resultToons,
        syncedAtMs = if (preferInc) incoming.syncedAtMs else current.syncedAtMs
    )
}

private fun shouldPreferIncomingAttuneMeta(
    current: AttuneSnapshot,
    incoming: AttuneSnapshot,
    referenceNowMs: Long
): Boolean {
    val curReliable = isReliableAttuneSnapshotSyncMs(current.syncedAtMs, referenceNowMs)
    val incReliable = isReliableAttuneSnapshotSyncMs(incoming.syncedAtMs, referenceNowMs)
    return when {
        incReliable && !curReliable -> true
        !incReliable && curReliable -> false
        incReliable && curReliable -> incoming.syncedAtMs > current.syncedAtMs
        else -> false
    }
}

/**
 * Rewrites character ID references across [state] when an incoming transfer matched an existing
 * local character by natural key (region, ruleset, faction, name) under a different canonical ID.
 * Prevents personal history, professions, baselines, and addon snapshots from being orphaned.
 */
internal fun remapPersonalStateCharacterIds(
    state: PersonalLocalState,
    idMap: Map<String, String>
): PersonalLocalState {
    val active = idMap.filter { (from, to) -> from.isNotBlank() && to.isNotBlank() && from != to }
    if (active.isEmpty()) return state

    fun remapId(id: String): String = active[id] ?: id
    fun remapChar(c: ForeverCharacter): ForeverCharacter {
        val nextId = remapId(c.id)
        return if (nextId == c.id) c else c.copy(id = nextId)
    }
    fun remapPipeKey(key: String): String {
        val parts = key.split('|')
        if (parts.isEmpty()) return key
        var changed = false
        val remapped = parts.map { seg ->
            val hit = active[seg]
            if (hit != null) {
                changed = true
                hit
            } else {
                seg
            }
        }
        return if (changed) remapped.joinToString("|") else key
    }

    val remappedIgnores = linkedMapOf<String, Set<Int>>()
    state.ignoredFindItemIds.forEach { (id, set) ->
        val k = remapId(id)
        remappedIgnores[k] = remappedIgnores[k].orEmpty() + set
    }
    val remappedSkipped = linkedMapOf<String, Set<String>>()
    state.skippedAttuneChainIds.forEach { (id, set) ->
        val k = remapId(id)
        remappedSkipped[k] = remappedSkipped[k].orEmpty() + set
    }
    val remappedLeveling = linkedMapOf<String, Set<String>>()
    state.levelingSelections.forEach { (id, set) ->
        val k = remapId(id)
        remappedLeveling[k] = remappedLeveling[k].orEmpty() + set
    }
    val remappedPairings = linkedMapOf<String, GuildCharacterPairing>()
    state.guildPairings.values.forEach { pairing ->
        val nextId = remapId(pairing.activeCharacterId)
        val updated = if (nextId == pairing.activeCharacterId) pairing else pairing.copy(activeCharacterId = nextId)
        remappedPairings[GuildPlanning.pairingKey(updated.guildKey, updated.activeCharacterId)] = updated
    }
    val remappedCampfire = linkedMapOf<String, CampfireMemory>()
    state.campfire.forEach { (key, mem) ->
        remappedCampfire[remapPipeKey(key)] = mem.copy(
            latest = remapChar(mem.latest),
            previous = mem.previous?.let(::remapChar)
        )
    }
    val remappedSyncs = linkedMapOf<String, CampfireSync>()
    state.syncs.forEach { (key, sync) ->
        remappedSyncs[remapPipeKey(key)] = sync.copy(
            gear = sync.gear?.let(::remapChar),
            previousGear = sync.previousGear?.let(::remapChar)
        )
    }
    val remappedArmory = linkedMapOf<String, SavedArmoryProfileRecord>()
    state.savedArmoryProfiles.forEach { (key, rec) ->
        val nextRec = rec.copy(
            characterId = rec.characterId?.let(::remapId),
            cachedCharacter = rec.cachedCharacter?.let(::remapChar)
        )
        remappedArmory[remapId(key)] = nextRec
    }
    val remappedProfs = linkedMapOf<String, CharacterProfessionProfile>()
    state.professionProfiles.forEach { (key, prof) ->
        val nextId = remapId(prof.characterId.ifBlank { key })
        remappedProfs[nextId] = prof.copy(characterId = nextId)
    }
    val remappedBaselines = linkedMapOf<String, CharacterHearthBaseline>()
    state.characterHearthBaselines.forEach { (key, base) ->
        val nextKey = remapPipeKey(base.characterKey.ifBlank { key })
        remappedBaselines[nextKey] = base.copy(
            characterKey = nextKey,
            characterId = remapId(base.characterId)
        )
    }
    val remappedKeepsakes = linkedMapOf<String, HearthKeepsakeRecord>()
    state.hearthKeepsakes.forEach { (key, ks) ->
        val nextId = remapPipeKey(ks.id.ifBlank { key })
        remappedKeepsakes[nextId] = ks.copy(
            id = nextId,
            characterId = remapId(ks.characterId)
        )
    }
    val remappedEquipmentTenure = linkedMapOf<String, EquipmentTenureRecord>()
    state.equipmentTenure.forEach { (key, rec) ->
        val nextCharKey = remapPipeKey(rec.characterKey)
        val nextRecKey = "$nextCharKey|${rec.slotGroup}|${rec.itemId}"
        remappedEquipmentTenure[nextRecKey] = rec.copy(
            key = nextRecKey,
            characterKey = nextCharKey,
            characterId = remapId(rec.characterId)
        )
    }
    val remappedSyndicator = linkedMapOf<String, SyndicatorCharacterSnapshot>()
    state.syndicatorSnapshots.forEach { (key, snap) ->
        val nextId = remapId(snap.characterId.ifBlank { key })
        remappedSyndicator[nextId] = snap.copy(characterId = nextId)
    }

    return state.copy(
        mainCharacterId = state.mainCharacterId?.let(::remapId),
        characterOrder = state.characterOrder.map(::remapId).distinct(),
        playIntents = state.playIntents.mapKeys { (id, _) -> remapId(id) },
        ignoredFindItemIds = remappedIgnores,
        skippedAttuneChainIds = remappedSkipped,
        levelingSelections = remappedLeveling,
        guildPairings = remappedPairings,
        campfire = remappedCampfire,
        syncs = remappedSyncs,
        savedArmoryProfiles = remappedArmory,
        savedArmoryProfile = state.savedArmoryProfile?.let { rec ->
            rec.copy(
                characterId = rec.characterId?.let(::remapId),
                cachedCharacter = rec.cachedCharacter?.let(::remapChar)
            )
        },
        professionProfiles = remappedProfs,
        pinnedPlans = state.pinnedPlans.map { plan -> plan.copy(characterId = plan.characterId?.let(::remapId)) },
        farmRunLogs = state.farmRunLogs.map { log -> log.copy(characterId = remapId(log.characterId)) },
        materialVerdictMemory = state.materialVerdictMemory.mapKeys { (key, _) -> remapPipeKey(key) },
        characterHearthBaselines = remappedBaselines,
        sketchbookMemories = state.sketchbookMemories.map { mem ->
            mem.copy(
                characterId = remapId(mem.characterId),
                characterKey = remapPipeKey(mem.characterKey)
            )
        },
        hearthKeepsakes = remappedKeepsakes,
        equipmentTenure = remappedEquipmentTenure,
        acknowledgedArrivalKeys = state.acknowledgedArrivalKeys.mapTo(linkedSetOf(), ::remapPipeKey),
        maruGreetingHistory = state.maruGreetingHistory.let { history ->
            history.copy(presentations = MaruPresentations.remap(history.presentations, ::remapPipeKey))
        },
        syndicatorSnapshots = remappedSyndicator,
        poiseSelectionsByCharId = state.poiseSelectionsByCharId.mapKeys { (id, _) -> remapId(id) }
    )
}

internal fun encodeWatchedItemJson(record: WatchedItemRecord): JSONObject = JSONObject()
    .put("itemId", record.itemId)
    .put("itemName", record.itemName)
    .put("baselineBuyoutCopper", record.baselineBuyoutCopper ?: JSONObject.NULL)
    .put("watchedAtEpochMs", record.watchedAtEpochMs)
    .put("sourceKind", record.sourceKind.name)
    .put("sourceNote", record.sourceNote ?: JSONObject.NULL)
    .put("baselineSourceId", record.baselineSourceId?.name ?: JSONObject.NULL)

private fun JSONObject.optPriceSourceId(key: String): MarketPriceSourceId? =
    MarketPriceSourceId.entries.firstOrNull { it.name == optString(key) }

internal fun decodeWatchedItemJson(obj: JSONObject): WatchedItemRecord? {
    val itemId = obj.optInt("itemId", 0)
    if (itemId <= 0) return null
    val rawName = obj.optString("itemName").trim()
    val resolvedName = rawName.ifBlank {
        ItemDisplayResolver.verifiedEnglishBaseName(itemId) ?: "Item #$itemId"
    }
    val baseline = if (!obj.has("baselineBuyoutCopper") || obj.isNull("baselineBuyoutCopper")) {
        null
    } else {
        obj.optLong("baselineBuyoutCopper", 0L).takeIf { it > 0L }
    }
    val sourceKind = runCatching {
        WatchSourceKind.valueOf(obj.optString("sourceKind", WatchSourceKind.MARKET.name))
    }.getOrDefault(WatchSourceKind.MARKET)
    val sourceNote = if (!obj.has("sourceNote") || obj.isNull("sourceNote")) {
        null
    } else {
        obj.optString("sourceNote").trim().takeIf { it.isNotBlank() }
    }
    return WatchedItemRecord(
        itemId = itemId,
        itemName = resolvedName,
        baselineBuyoutCopper = baseline,
        watchedAtEpochMs = obj.optLong("watchedAtEpochMs", 0L).coerceAtLeast(0L),
        sourceKind = sourceKind,
        sourceNote = sourceNote,
        baselineSourceId = obj.optPriceSourceId("baselineSourceId")
    )
}

internal fun encodeWatchedItemsJson(items: List<WatchedItemRecord>): String {
    val arr = JSONArray()
    items.distinctBy { it.itemId }.take(80).forEach { arr.put(encodeWatchedItemJson(it)) }
    return arr.toString()
}

internal fun decodeWatchedItemsJson(raw: String?): List<WatchedItemRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                decodeWatchedItemJson(obj)?.let(::add)
            }
        }.distinctBy { it.itemId }.take(80)
    }.getOrDefault(emptyList())
}

internal fun mergeScannedRecipes(
    current: Map<String, ScannedProfessionRecipes>,
    incoming: Map<String, ScannedProfessionRecipes>
): Map<String, ScannedProfessionRecipes> {
    if (incoming.isEmpty()) return current
    if (current.isEmpty()) return incoming
    val merged = LinkedHashMap<String, ScannedProfessionRecipes>()
    val allProfs = (current.values + incoming.values)
    allProfs.forEach { candidate ->
        val pKey = professionKey(candidate.profession)
        val existingEntry = merged.entries.firstOrNull { professionKey(it.key) == pKey }
        if (existingEntry == null) {
            merged[candidate.profession] = candidate
        } else if (candidate.scannedAtEpochSec >= existingEntry.value.scannedAtEpochSec) {
            merged.remove(existingEntry.key)
            merged[candidate.profession] = candidate
        }
    }
    return merged
}

internal fun encodeScannedRecipesJson(map: Map<String, ScannedProfessionRecipes>): JSONObject {
    val root = JSONObject()
    map.forEach { (profName, profScan) ->
        val entriesArr = JSONArray()
        profScan.entries.forEach { entry ->
            val reagentsArr = JSONArray()
            entry.reagents.forEach { r ->
                reagentsArr.put(
                    JSONObject()
                        .put("id", r.id)
                        .put("name", r.name)
                        .put("count", r.count)
                )
            }
            entriesArr.put(
                JSONObject()
                    .put("name", entry.name)
                    .put("learned", entry.learned)
                    .put("difficulty", entry.difficulty)
                    .put("craftedItemId", entry.craftedItemId)
                    .put("minMade", entry.minMade)
                    .put("maxMade", entry.maxMade)
                    .put("reagents", reagentsArr)
            )
        }
        root.put(
            profName,
            JSONObject()
                .put("profession", profScan.profession)
                .put("skill", profScan.skill)
                .put("maxSkill", profScan.maxSkill)
                .put("scannedAtEpochSec", profScan.scannedAtEpochSec)
                .put("learnedCount", profScan.learnedCount)
                .put("unlearnedCount", profScan.unlearnedCount)
                .put("entries", entriesArr)
        )
    }
    return root
}

internal fun decodeScannedRecipesJson(obj: JSONObject?): Map<String, ScannedProfessionRecipes> {
    if (obj == null) return emptyMap()
    val result = linkedMapOf<String, ScannedProfessionRecipes>()
    val keys = obj.keys()
    while (keys.hasNext()) {
        val profKey = keys.next()
        val pObj = obj.optJSONObject(profKey) ?: continue
        val profName = pObj.optString("profession", profKey).takeIf { it.isNotBlank() } ?: continue
        val entriesArr = pObj.optJSONArray("entries")
        val entries = mutableListOf<ScannedTradeSkillRecipe>()
        if (entriesArr != null) {
            for (j in 0 until entriesArr.length()) {
                val eObj = entriesArr.optJSONObject(j) ?: continue
                val rName = eObj.optString("name").takeIf { it.isNotBlank() } ?: continue
                val reagentsArr = eObj.optJSONArray("reagents")
                val reagents = mutableListOf<ScannedRecipeReagent>()
                if (reagentsArr != null) {
                    for (k in 0 until reagentsArr.length()) {
                        val rObj = reagentsArr.optJSONObject(k) ?: continue
                        val rId = rObj.optInt("id", 0).coerceAtLeast(0)
                        val matName = rObj.optString("name", "")
                        val count = rObj.optInt("count", 1).coerceAtLeast(1)
                        if (rId > 0 || matName.isNotBlank()) {
                            reagents += ScannedRecipeReagent(id = rId, name = matName, count = count)
                        }
                    }
                }
                val minMade = eObj.optInt("minMade", 1).coerceAtLeast(1)
                val maxMade = eObj.optInt("maxMade", minMade).coerceAtLeast(minMade)
                entries += ScannedTradeSkillRecipe(
                    name = rName,
                    learned = eObj.optBoolean("learned", false),
                    difficulty = eObj.optString("difficulty", "unknown"),
                    craftedItemId = eObj.optInt("craftedItemId", 0).coerceAtLeast(0),
                    minMade = minMade,
                    maxMade = maxMade,
                    reagents = reagents
                )
            }
        }
        result[profName] = ScannedProfessionRecipes(
            profession = profName,
            skill = pObj.optInt("skill", 0),
            maxSkill = pObj.optInt("maxSkill", 0),
            scannedAtEpochSec = pObj.optLong("scannedAtEpochSec", 0L),
            learnedCount = pObj.optInt("learnedCount", entries.count { it.learned }),
            unlearnedCount = pObj.optInt("unlearnedCount", entries.count { !it.learned }),
            entries = entries
        )
    }
    return result
}

internal fun mergeMaterialVerdictObservations(
    current: Map<String, MaterialVerdictObservation>,
    incoming: Map<String, MaterialVerdictObservation>
): Map<String, MaterialVerdictObservation> {
    val definitive = setOf("KEEP", "SELL")
    val next = current.toMutableMap()
    incoming.forEach { (key, obs) ->
        if (obs.observedAtEpochMs <= 0L || obs.verdictName !in definitive) return@forEach
        val existing = next[key]
        when {
            // Verdicts from different price sources are not comparable: start over without a flip.
            existing == null || !existing.isFrom(obs.sourceId ?: MarketPriceSourceId.AHLEDGER) -> {
                next[key] = obs.copy(
                    previousVerdictName = null,
                    previousRecipeName = null,
                    previousObservedAtEpochMs = null
                )
            }
            obs.observedAtEpochMs > existing.observedAtEpochMs -> {
                next[key] = obs.copy(
                    previousVerdictName = existing.verdictName,
                    previousRecipeName = existing.bestRecipeName,
                    previousObservedAtEpochMs = existing.observedAtEpochMs
                )
            }
        }
    }
    return next
}

internal fun encodeMaterialVerdictMemory(map: Map<String, MaterialVerdictObservation>): String {
    val root = JSONObject()
    map.forEach { (key, obs) ->
        root.put(
            key,
            JSONObject()
                .put("verdictName", obs.verdictName)
                .put("bestRecipeId", obs.bestRecipeId ?: JSONObject.NULL)
                .put("bestRecipeName", obs.bestRecipeName ?: JSONObject.NULL)
                .put("markedGainCopper", obs.markedGainCopper ?: JSONObject.NULL)
                .put("observedAtEpochMs", obs.observedAtEpochMs)
                .put("previousVerdictName", obs.previousVerdictName ?: JSONObject.NULL)
                .put("previousRecipeName", obs.previousRecipeName ?: JSONObject.NULL)
                .put("previousObservedAtEpochMs", obs.previousObservedAtEpochMs ?: JSONObject.NULL)
                .put("sourceId", obs.sourceId?.name ?: JSONObject.NULL)
        )
    }
    return root.toString()
}

internal fun decodeMaterialVerdictMemory(raw: String?): Map<String, MaterialVerdictObservation> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = JSONObject(raw)
        buildMap {
            root.keys().forEach { key ->
                val obj = root.optJSONObject(key) ?: return@forEach
                val verdictName = obj.optString("verdictName").takeIf { it.isNotBlank() } ?: return@forEach
                val observed = obj.optLong("observedAtEpochMs", 0L)
                if (observed <= 0L) return@forEach
                put(
                    key,
                    MaterialVerdictObservation(
                        verdictName = verdictName,
                        bestRecipeId = if (obj.isNull("bestRecipeId")) null else obj.optInt("bestRecipeId", 0).takeIf { it > 0 },
                        bestRecipeName = if (obj.isNull("bestRecipeName")) null else obj.optString("bestRecipeName").takeIf { it.isNotBlank() && it != "null" },
                        markedGainCopper = if (obj.isNull("markedGainCopper")) null else obj.optLong("markedGainCopper"),
                        observedAtEpochMs = observed,
                        previousVerdictName = if (obj.isNull("previousVerdictName")) null else obj.optString("previousVerdictName").takeIf { it.isNotBlank() && it != "null" },
                        previousRecipeName = if (obj.isNull("previousRecipeName")) null else obj.optString("previousRecipeName").takeIf { it.isNotBlank() && it != "null" },
                        previousObservedAtEpochMs = if (obj.isNull("previousObservedAtEpochMs")) null else obj.optLong("previousObservedAtEpochMs", 0L).takeIf { it > 0L },
                        sourceId = obj.optPriceSourceId("sourceId")
                    )
                )
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun encodeGuildSnapshotJson(snap: GuildSnapshot): JSONObject {
    val membersArr = JSONArray()
    snap.members.forEach { m ->
        membersArr.put(
            JSONObject()
                .put("characterSlug", m.characterSlug)
                .put("name", m.name)
                .put("level", m.level)
                .put("wowClass", m.wowClass?.name ?: JSONObject.NULL)
                .put("rankId", m.rankId)
                .put("rankName", m.rankName ?: JSONObject.NULL)
                .put("raceName", m.raceName ?: JSONObject.NULL)
                .put("armoryUrl", m.armoryUrl ?: JSONObject.NULL)
                .put("isOutdated", m.isOutdated)
                .put("rosterSpecName", m.rosterSpecName ?: JSONObject.NULL)
                .put("rosterRoleRaw", m.rosterRoleRaw ?: JSONObject.NULL)
        )
    }
    return JSONObject()
        .put("guildKey", snap.guildKey)
        .put("slug", snap.slug)
        .put("name", snap.name)
        .put("region", snap.region.code)
        .put("faction", snap.faction?.name ?: JSONObject.NULL)
        .put("ruleset", snap.ruleset?.apiName ?: JSONObject.NULL)
        .put("memberCount", snap.memberCount)
        .put("members", membersArr)
        .put("observedAtEpochMs", snap.observedAtEpochMs)
        .put("guildUrl", snap.guildUrl)
        .put("isComplete", snap.isComplete)
        .put("checkedMemberCount", snap.checkedMemberCount)
}

internal fun decodeGuildSnapshotJson(obj: JSONObject?): GuildSnapshot? {
    if (obj == null) return null
    val guildKey = obj.optString("guildKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val slug = obj.optString("slug").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val region = WowRegion.fromCode(obj.optString("region"))
    val faction = if (obj.isNull("faction")) null else obj.optString("faction")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { WowFaction.valueOf(it) }.getOrNull() }
    val ruleset = if (obj.isNull("ruleset")) null else obj.optString("ruleset")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { WowRuleset.fromApiName(it) }
    val members = mutableListOf<GuildRosterMemberSnapshot>()
    obj.optJSONArray("members")?.let { arr ->
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val mSlug = m.optString("characterSlug").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val mName = m.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val wowClass = if (m.isNull("wowClass")) null else m.optString("wowClass")
                .takeIf { it.isNotBlank() && it != "null" }
                ?.let { runCatching { WowClass.valueOf(it) }.getOrNull() }
            members += GuildRosterMemberSnapshot(
                characterSlug = mSlug,
                name = mName,
                level = if (m.has("level") && !m.isNull("level")) m.optInt("level", 0).coerceIn(0, 60) else 0,
                wowClass = wowClass,
                rankId = if (m.has("rankId") && !m.isNull("rankId")) m.optInt("rankId", -1) else -1,
                rankName = if (m.isNull("rankName")) null else m.optString("rankName").takeIf { it.isNotBlank() && it != "null" },
                raceName = if (m.isNull("raceName")) null else m.optString("raceName").takeIf { it.isNotBlank() && it != "null" },
                armoryUrl = if (m.isNull("armoryUrl")) null else m.optString("armoryUrl").takeIf { it.isNotBlank() && it != "null" },
                isOutdated = m.optBoolean("isOutdated", false),
                rosterSpecName = if (m.isNull("rosterSpecName")) null else m.optString("rosterSpecName").takeIf { it.isNotBlank() && it != "null" },
                rosterRoleRaw = if (m.isNull("rosterRoleRaw")) null else m.optString("rosterRoleRaw").takeIf { it.isNotBlank() && it != "null" }
            )
        }
    }
    val memberCount = obj.optInt("memberCount", members.size).coerceAtLeast(members.size)
    val defaultComplete = members.isNotEmpty() && members.size >= memberCount
    val isComplete = if (obj.has("isComplete") && !obj.isNull("isComplete")) obj.optBoolean("isComplete", defaultComplete) else defaultComplete
    val checkedMemberCount = if (obj.has("checkedMemberCount") && !obj.isNull("checkedMemberCount")) {
        obj.optInt("checkedMemberCount", members.size).coerceIn(0, memberCount.coerceAtLeast(members.size))
    } else {
        members.size
    }
    return GuildSnapshot(
        guildKey = guildKey,
        slug = slug,
        name = name,
        region = region,
        faction = faction,
        ruleset = ruleset,
        memberCount = memberCount,
        members = members,
        observedAtEpochMs = obj.optLong("observedAtEpochMs", 0L),
        guildUrl = obj.optString("guildUrl").takeIf { it.isNotBlank() && it != "null" }
            ?: GuildLedger.canonicalGuildUrl(region, slug),
        isComplete = isComplete,
        checkedMemberCount = checkedMemberCount
    )
}

internal fun encodeFollowedGuildRecord(record: FollowedGuildRecord): JSONObject {
    val milestonesArr = JSONArray()
    record.lastMilestones.forEach { m ->
        milestonesArr.put(
            JSONObject()
                .put("kind", m.kind.name)
                .put("headline", m.headline)
                .put("detail", m.detail)
                .put("characterSlug", m.characterSlug ?: JSONObject.NULL)
                .put("memberName", m.memberName ?: JSONObject.NULL)
                .put("fromLevel", m.fromLevel ?: JSONObject.NULL)
                .put("toLevel", m.toLevel ?: JSONObject.NULL)
                .put("detectedAtMillis", m.detectedAtMillis ?: JSONObject.NULL)
        )
    }
    return JSONObject()
        .put("guildKey", record.guildKey)
        .put("slug", record.slug)
        .put("name", record.name)
        .put("region", record.region.code)
        .put("faction", record.faction?.name ?: JSONObject.NULL)
        .put("ruleset", record.ruleset?.apiName ?: JSONObject.NULL)
        .put("guildUrl", record.guildUrl)
        .put("followedAtEpochMs", record.followedAtEpochMs)
        .put("baseline", record.baseline?.let(::encodeGuildSnapshotJson) ?: JSONObject.NULL)
        .put("latest", record.latest?.let(::encodeGuildSnapshotJson) ?: JSONObject.NULL)
        .put("previous", record.previous?.let(::encodeGuildSnapshotJson) ?: JSONObject.NULL)
        .put("lastCompleteSnapshot", record.lastCompleteSnapshot?.let(::encodeGuildSnapshotJson) ?: JSONObject.NULL)
        .put("lastCheckedAtEpochMs", record.lastCheckedAtEpochMs ?: JSONObject.NULL)
        .put("syncCount", record.syncCount)
        .put("lastMilestones", milestonesArr)
        .put("lastMilestonesObservedAtEpochMs", record.lastMilestonesObservedAtEpochMs ?: JSONObject.NULL)
}

internal fun decodeFollowedGuildRecord(raw: String?): FollowedGuildRecord? {
    if (raw.isNullOrBlank()) return null
    return runCatching { decodeFollowedGuildRecordJson(JSONObject(raw)) }.getOrNull()
}

internal fun decodeFollowedGuildRecordJson(obj: JSONObject?): FollowedGuildRecord? {
    if (obj == null) return null
    val guildKey = obj.optString("guildKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val slug = obj.optString("slug").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val region = WowRegion.fromCode(obj.optString("region"))
    val faction = if (obj.isNull("faction")) null else obj.optString("faction")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { WowFaction.valueOf(it) }.getOrNull() }
    val ruleset = if (obj.isNull("ruleset")) null else obj.optString("ruleset")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { WowRuleset.fromApiName(it) }
    val milestones = mutableListOf<GuildMilestone>()
    obj.optJSONArray("lastMilestones")?.let { arr ->
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val kind = runCatching { GuildMilestoneKind.valueOf(m.optString("kind")) }
                .getOrDefault(GuildMilestoneKind.ROSTER_COUNT)
            val headline = m.optString("headline").takeIf { it.isNotBlank() && it != "null" } ?: continue
            milestones += GuildMilestone(
                kind = kind,
                headline = headline,
                detail = m.optString("detail", ""),
                characterSlug = if (m.isNull("characterSlug")) null else m.optString("characterSlug").takeIf { it.isNotBlank() && it != "null" },
                memberName = if (m.isNull("memberName")) null else m.optString("memberName").takeIf { it.isNotBlank() && it != "null" },
                fromLevel = if (m.isNull("fromLevel") || !m.has("fromLevel")) null else m.optInt("fromLevel", 0).takeIf { it > 0 },
                toLevel = if (m.isNull("toLevel") || !m.has("toLevel")) null else m.optInt("toLevel", 0).takeIf { it > 0 },
                detectedAtMillis = if (m.isNull("detectedAtMillis") || !m.has("detectedAtMillis")) null
                else m.optLong("detectedAtMillis", 0L).takeIf { it > 0L }
            )
        }
    }
    val decodedBaseline = decodeGuildSnapshotJson(obj.optJSONObject("baseline"))
    val decodedLatest = decodeGuildSnapshotJson(obj.optJSONObject("latest"))
    val decodedLastComplete = decodeGuildSnapshotJson(obj.optJSONObject("lastCompleteSnapshot"))
        ?: decodedLatest?.takeIf { it.isComplete }
        ?: decodedBaseline?.takeIf { it.isComplete }
    val decodedLastCheckedAt = if (obj.isNull("lastCheckedAtEpochMs")) null
        else obj.optLong("lastCheckedAtEpochMs", 0L).takeIf { it > 0L }
    val rawMilestonesObservedAt = if (obj.isNull("lastMilestonesObservedAtEpochMs")) null
        else obj.optLong("lastMilestonesObservedAtEpochMs", 0L).takeIf { it > 0L }
    val newestPerEventTs = milestones.mapNotNull { it.detectedAtMillis?.takeIf { ts -> ts > 0L } }.maxOrNull()
    val decodedMilestonesObservedAt = when {
        milestones.isEmpty() -> null
        newestPerEventTs != null -> newestPerEventTs
        rawMilestonesObservedAt != null -> rawMilestonesObservedAt
        else -> decodedLastCheckedAt ?: decodedLatest?.observedAtEpochMs?.takeIf { it > 0L }
    }
    return FollowedGuildRecord(
        guildKey = guildKey,
        slug = slug,
        name = name,
        region = region,
        faction = faction,
        ruleset = ruleset,
        guildUrl = obj.optString("guildUrl").takeIf { it.isNotBlank() && it != "null" }
            ?: GuildLedger.canonicalGuildUrl(region, slug),
        followedAtEpochMs = obj.optLong("followedAtEpochMs", 0L),
        baseline = decodedBaseline,
        latest = decodedLatest,
        previous = decodeGuildSnapshotJson(obj.optJSONObject("previous")),
        lastCompleteSnapshot = decodedLastComplete,
        lastCheckedAtEpochMs = decodedLastCheckedAt,
        syncCount = obj.optInt("syncCount", 0).coerceAtLeast(0),
        lastMilestones = milestones,
        lastMilestonesObservedAtEpochMs = decodedMilestonesObservedAt
    )
}

internal fun maxOfNotNull(a: Long?, b: Long?): Long? = when {
    a == null -> b
    b == null -> a
    else -> maxOf(a, b)
}

private const val KEEPSAKE_SEEN_ACK_PREFIX = "keepsake_seen|"
private const val MAX_TRANSIENT_ARRIVAL_ACKS = 200

private fun sketchbookArchiveFileFor(context: Context, prefsName: String): File {
    val safeToken = prefsName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        .ifBlank { SharedPreferencesPersonalStore.DEFAULT_PREFS_NAME }
    return File(context.applicationContext.filesDir, "maru_sketchbook_$safeToken.json")
}

private fun guildChronicleArchiveFileFor(context: Context, prefsName: String): File {
    val safeToken = prefsName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        .ifBlank { SharedPreferencesPersonalStore.DEFAULT_PREFS_NAME }
    return File(context.applicationContext.filesDir, "maru_guild_chronicle_$safeToken.json")
}

internal fun PersonalLocalState.resumedMaruHistory(nowMs: Long): MaruGreetingMemory =
    maruGreetingHistory.resumed(nowMs, fallbackPreviousMs = lastAppOpenEpochMs)

/**
 * Merges acknowledged arrival keys while preserving every `"keepsake_seen|..."` key permanently
 * so keepsake "New" badges never re-trigger after long-term play, bounding only transient arrival keys.
 */
internal fun mergeAcknowledgedArrivalKeys(
    current: Set<String>,
    incoming: Iterable<String>
): Set<String> {
    val combined = LinkedHashSet<String>(current.size + 16)
    current.forEach { if (it.isNotBlank()) combined += it }
    incoming.forEach { if (it.isNotBlank()) combined += it }
    val keepsakeSeen = combined.filter { it.startsWith(KEEPSAKE_SEEN_ACK_PREFIX) }
    val transient = combined.filterNot { it.startsWith(KEEPSAKE_SEEN_ACK_PREFIX) }
        .takeLast(MAX_TRANSIENT_ARRIVAL_ACKS)
    return (keepsakeSeen + transient).toSet()
}

private fun semanticSketchbookMemoryKey(record: SketchbookMemoryRecord): String? {
    GearSlotHistoryResolver.semanticGearMemoryKey(record)?.let { return it }
    val charScope = record.characterKey.trim().lowercase(Locale.ROOT)
        .ifBlank { record.characterId.trim().lowercase(Locale.ROOT) }
    return when (record.kind) {
        SketchbookMemoryKind.LEVEL_UP -> {
            val oldLvl = record.oldLevel ?: return null
            val newLvl = record.newLevel ?: return null
            "level|$charScope|$oldLvl->$newLvl"
        }
        SketchbookMemoryKind.PROFESSION_MILESTONE -> {
            val prof = record.professionName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
            val oldSkill = record.oldSkill ?: return null
            val newSkill = record.newSkill ?: return null
            "prof_milestone|$charScope|$prof|$oldSkill->$newSkill"
        }
        SketchbookMemoryKind.PROFESSION_GAIN -> {
            val prof = record.professionName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
            val oldSkill = record.oldSkill ?: return null
            val newSkill = record.newSkill ?: return null
            "prof_gain|$charScope|$prof|$oldSkill->$newSkill|${record.observedAtEpochMs}"
        }
        else -> null
    }
}

private fun preferEarlierMemoryRecord(
    existing: SketchbookMemoryRecord,
    incoming: SketchbookMemoryRecord
): SketchbookMemoryRecord {
    val chosen = when {
        existing.observedAtEpochMs <= 0L && incoming.observedAtEpochMs > 0L -> incoming
        incoming.observedAtEpochMs > 0L && incoming.observedAtEpochMs < existing.observedAtEpochMs -> incoming
        else -> existing
    }
    val fallback = if (chosen === existing) incoming else existing
    return if (chosen.scoringContextLabel.isNullOrBlank() && !fallback.scoringContextLabel.isNullOrBlank()) {
        chosen.copy(scoringContextLabel = fallback.scoringContextLabel)
    } else {
        chosen
    }
}

internal fun mergeSketchbookMemories(
    current: List<SketchbookMemoryRecord>,
    incoming: List<SketchbookMemoryRecord>
): List<SketchbookMemoryRecord> {
    val byId = LinkedHashMap<String, SketchbookMemoryRecord>()
    (current + incoming)
        .filter { it.id.isNotBlank() }
        .forEach { record ->
            val existing = byId[record.id]
            byId[record.id] = if (existing == null) record else preferEarlierMemoryRecord(existing, record)
        }

    val seenSemanticKeys = mutableSetOf<String>()
    val deduped = mutableListOf<SketchbookMemoryRecord>()
    // Process oldest-first so semantic duplicates keep the earliest observation ("First observed")
    // without discarding older historical pages across characters.
    byId.values
        .sortedWith(compareBy<SketchbookMemoryRecord> { it.observedAtEpochMs }.thenBy { it.id })
        .forEach { record ->
            val semanticKey = semanticSketchbookMemoryKey(record)
            if (semanticKey == null) {
                deduped += record
            } else if (seenSemanticKeys.add(semanticKey)) {
                deduped += record
            }
        }
    return deduped.sortedWith(
        compareByDescending<SketchbookMemoryRecord> { it.observedAtEpochMs }
            .thenBy { it.id }
    )
}

internal fun mergeHearthKeepsakes(
    current: Map<String, HearthKeepsakeRecord>,
    incoming: Map<String, HearthKeepsakeRecord>
): Map<String, HearthKeepsakeRecord> {
    if (incoming.isEmpty()) return current
    val merged = current.toMutableMap()
    incoming.forEach { (id, inc) ->
        if (id.isBlank()) return@forEach
        val cur = merged[id]
        when {
            cur == null -> merged[id] = inc
            cur.isBaselineSighting && !inc.isBaselineSighting -> merged[id] = inc
            cur.isBaselineSighting == inc.isBaselineSighting && inc.earnedAtEpochMs > 0L &&
                (cur.earnedAtEpochMs <= 0L || inc.earnedAtEpochMs < cur.earnedAtEpochMs) -> merged[id] = inc
        }
    }
    return merged
}

internal fun encodeSketchbookMemories(list: List<SketchbookMemoryRecord>): String {
    val arr = JSONArray()
    list.forEach { arr.put(encodeSketchbookMemoryJson(it)) }
    return arr.toString()
}

internal fun decodeSketchbookMemories(raw: String?): List<SketchbookMemoryRecord> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mem = decodeSketchbookMemoryJson(obj)
                if (mem.id.isNotBlank()) add(mem)
            }
        }
    }.getOrDefault(emptyList())
}

internal fun encodeHearthKeepsakes(map: Map<String, HearthKeepsakeRecord>): String {
    val obj = JSONObject()
    map.forEach { (id, ks) -> obj.put(id, encodeHearthKeepsakeJson(ks)) }
    return obj.toString()
}

internal fun decodeHearthKeepsakes(raw: String?): Map<String, HearthKeepsakeRecord> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { key ->
                val ksObj = obj.optJSONObject(key) ?: return@forEach
                val ks = decodeHearthKeepsakeJson(ksObj) ?: return@forEach
                if (ks.id.isNotBlank()) put(ks.id, ks)
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun encodePoisePackageJson(pkg: PoiseWeightPackage): String {
    val scalesObj = JSONObject()
    pkg.scalesByClass.forEach { (wowClass, list) ->
        val arr = JSONArray()
        list.forEach { s ->
            val wObj = JSONObject()
            s.weights.forEach { (k, v) -> wObj.put(k, v) }
            arr.put(
                JSONObject()
                    .put("key", s.key)
                    .put("name", s.name)
                    .put("tab", s.tab ?: JSONObject.NULL)
                    .put("match", s.match ?: JSONObject.NULL)
                    .put("leveling", s.leveling)
                    .put("tank", s.tank)
                    .put("swing", s.swing ?: JSONObject.NULL)
                    .put("spell", s.spell)
                    .put("note", s.note)
                    .put("weights", wObj)
            )
        }
        scalesObj.put(wowClass.name, arr)
    }

    val talentsObj = JSONObject()
    pkg.talentWeightsByClass.forEach { (wowClass, rules) ->
        val arr = JSONArray()
        rules.forEach { rule ->
            val addObj = JSONObject()
            rule.addByScaleKey.forEach { (scaleKey, stats) ->
                val sObj = JSONObject()
                stats.forEach { (stat, amt) -> sObj.put(stat, amt) }
                addObj.put(scaleKey, sObj)
            }
            arr.put(
                JSONObject()
                    .put("talent", rule.talent)
                    .put("ranks", rule.ranks)
                    .put("add", addObj)
            )
        }
        talentsObj.put(wowClass.name, arr)
    }

    val schoolHitArr = JSONArray()
    pkg.scalingRules.schoolHitRules.forEach { r ->
        schoolHitArr.put(
            JSONObject()
                .put("wowClass", r.wowClass.name)
                .put("scaleKey", r.scaleKey)
                .put("talent", r.talent)
                .put("perRank", r.perRank)
                .put("share", r.share)
        )
    }
    val rulesObj = JSONObject()
        .put("levelScaledStats", JSONArray(pkg.scalingRules.levelScaledStats.sorted()))
        .put("meleeUntilLevel", pkg.scalingRules.meleeUntilLevel)
        .put("wandLevelingMultiplier", pkg.scalingRules.wandLevelingMultiplier)
        .put("spellHitCap60", pkg.scalingRules.spellHitCap60)
        .put("spellHitCapLeveling", pkg.scalingRules.spellHitCapLeveling)
        .put("physicalHitCap60", pkg.scalingRules.physicalHitCap60)
        .put("physicalHitCapLeveling", pkg.scalingRules.physicalHitCapLeveling)
        .put("dualWieldBeyond", pkg.scalingRules.dualWieldBeyond)
        .put("tankHealthRef", pkg.scalingRules.tankHealthRef)
        .put("tankArmorRef", pkg.scalingRules.tankArmorRef)
        .put("tankHealthMaxMult", pkg.scalingRules.tankHealthMaxMult)
        .put("healthPerStamina", pkg.scalingRules.healthPerStamina)
        .put("schoolHitRules", schoolHitArr)

    return JSONObject()
        .put("addonVersion", pkg.addonVersion)
        .put("interfaceVersion", pkg.interfaceVersion)
        .put("author", pkg.author)
        .put("defaultsRevision", pkg.defaultsRevision)
        .put("importedAtMs", pkg.importedAtMs)
        .put("sourceFileName", pkg.sourceFileName)
        .put("tocFileOrder", JSONArray(pkg.tocFileOrder))
        .put("scalesByClass", scalesObj)
        .put("talentWeightsByClass", talentsObj)
        .put("scalingRules", rulesObj)
        .put("contentHash", pkg.contentHash)
        .toString()
}

internal fun decodePoisePackageJson(raw: String?): PoiseWeightPackage? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val root = JSONObject(raw)
        val version = root.optString("addonVersion").trim()
        val revision = root.optInt("defaultsRevision", 0)
        if (version.isBlank() || revision <= 0) return null

        val scalesByClass = linkedMapOf<WowClass, List<PoiseScaleDefinition>>()
        root.optJSONObject("scalesByClass")?.let { sObj ->
            sObj.keys().forEach { clsName ->
                val wowClass = runCatching { WowClass.valueOf(clsName) }.getOrNull() ?: return@forEach
                val arr = sObj.optJSONArray(clsName) ?: return@forEach
                val list = mutableListOf<PoiseScaleDefinition>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val key = o.optString("key").trim()
                    val name = o.optString("name").trim()
                    if (key.isEmpty() || name.isEmpty()) continue
                    val wMap = linkedMapOf<String, Double>()
                    o.optJSONObject("weights")?.let { wObj ->
                        wObj.keys().forEach { stat ->
                            val v = wObj.optDouble(stat, Double.NaN)
                            if (v.isFinite()) wMap[stat] = v
                        }
                    }
                    list += PoiseScaleDefinition(
                        wowClass = wowClass,
                        key = key,
                        name = name,
                        tab = if (o.isNull("tab") || !o.has("tab")) null else o.optInt("tab"),
                        match = if (o.isNull("match")) null else o.optString("match").takeIf { it.isNotBlank() && it != "null" },
                        leveling = o.optBoolean("leveling", false),
                        tank = o.optBoolean("tank", false),
                        swing = if (o.isNull("swing") || !o.has("swing")) null else o.optDouble("swing").takeIf { it.isFinite() },
                        spell = o.optBoolean("spell", false),
                        note = o.optString("note", ""),
                        weights = wMap
                    )
                }
                if (list.isNotEmpty()) scalesByClass[wowClass] = list
            }
        }
        if (scalesByClass.isEmpty()) return null

        val talentWeightsByClass = linkedMapOf<WowClass, List<PoiseTalentWeightRule>>()
        root.optJSONObject("talentWeightsByClass")?.let { tObj ->
            tObj.keys().forEach { clsName ->
                val wowClass = runCatching { WowClass.valueOf(clsName) }.getOrNull() ?: return@forEach
                val arr = tObj.optJSONArray(clsName) ?: return@forEach
                val list = mutableListOf<PoiseTalentWeightRule>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val talent = o.optString("talent").trim()
                    val ranks = o.optInt("ranks", 0)
                    val addObj = o.optJSONObject("add") ?: continue
                    if (talent.isEmpty() || ranks <= 0) continue
                    val addMap = linkedMapOf<String, Map<String, Double>>()
                    addObj.keys().forEach { scaleKey ->
                        val stObj = addObj.optJSONObject(scaleKey) ?: return@forEach
                        val stMap = linkedMapOf<String, Double>()
                        stObj.keys().forEach { stat ->
                            val v = stObj.optDouble(stat, Double.NaN)
                            if (v.isFinite()) stMap[stat] = v
                        }
                        addMap[scaleKey] = stMap
                    }
                    list += PoiseTalentWeightRule(wowClass, talent, ranks, addMap)
                }
                if (list.isNotEmpty()) talentWeightsByClass[wowClass] = list
            }
        }

        val rObj = root.optJSONObject("scalingRules")
        val scalingRules = if (rObj != null) {
            val levelScaled = buildSet {
                rObj.optJSONArray("levelScaledStats")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }.ifEmpty { PoiseScalingRules.DEFAULT_LEVEL_SCALED_STATS }
            val schoolHit = buildList {
                rObj.optJSONArray("schoolHitRules")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val wc = runCatching { WowClass.valueOf(o.optString("wowClass")) }.getOrNull() ?: continue
                        val sk = o.optString("scaleKey").trim()
                        val tal = o.optString("talent").trim()
                        val perRank = o.optDouble("perRank", Double.NaN)
                        val share = o.optDouble("share", Double.NaN)
                        if (sk.isNotEmpty() && tal.isNotEmpty() && perRank.isFinite() && share.isFinite()) {
                            add(PoiseSchoolHitRule(wc, sk, tal, perRank, share))
                        }
                    }
                }
            }
            PoiseScalingRules(
                levelScaledStats = levelScaled,
                meleeUntilLevel = rObj.optInt("meleeUntilLevel", 20),
                wandLevelingMultiplier = rObj.optDouble("wandLevelingMultiplier", 2.5),
                spellHitCap60 = rObj.optDouble("spellHitCap60", 17.0),
                spellHitCapLeveling = rObj.optDouble("spellHitCapLeveling", 4.0),
                physicalHitCap60 = rObj.optDouble("physicalHitCap60", 8.0),
                physicalHitCapLeveling = rObj.optDouble("physicalHitCapLeveling", 6.0),
                dualWieldBeyond = rObj.optDouble("dualWieldBeyond", 0.4),
                tankHealthRef = rObj.optDouble("tankHealthRef", 6000.0),
                tankArmorRef = rObj.optDouble("tankArmorRef", 6000.0),
                tankHealthMaxMult = rObj.optDouble("tankHealthMaxMult", 2.0),
                healthPerStamina = rObj.optDouble("healthPerStamina", 15.0),
                schoolHitRules = schoolHit
            )
        } else {
            PoiseScalingRules()
        }

        val tocOrder = buildList {
            root.optJSONArray("tocFileOrder")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }

        PoiseWeightPackage(
            addonVersion = version,
            interfaceVersion = root.optString("interfaceVersion", ""),
            author = root.optString("author", ""),
            defaultsRevision = revision,
            importedAtMs = root.optLong("importedAtMs", 0L),
            sourceFileName = root.optString("sourceFileName", ""),
            tocFileOrder = tocOrder,
            scalesByClass = scalesByClass,
            talentWeightsByClass = talentWeightsByClass,
            scalingRules = scalingRules,
            contentHash = root.optString("contentHash", "")
        )
    }.getOrNull()
}

internal fun encodePoiseSelectionsJson(map: Map<String, CharacterPoiseSelection>): String {
    val obj = JSONObject()
    map.forEach { (charId, sel) ->
        if (charId.isNotBlank()) {
            obj.put(
                charId,
                JSONObject()
                    .put("usePoiseWeights", sel.usePoiseWeights)
                    .put("selectedScaleKey", sel.selectedScaleKey ?: JSONObject.NULL)
            )
        }
    }
    return obj.toString()
}

internal fun decodePoiseSelectionsJson(raw: String?): Map<String, CharacterPoiseSelection> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val obj = JSONObject(raw)
        buildMap {
            obj.keys().forEach { charId ->
                val sObj = obj.optJSONObject(charId) ?: return@forEach
                val usePoise = sObj.optBoolean("usePoiseWeights", false)
                val scaleKey = if (sObj.isNull("selectedScaleKey")) null
                else sObj.optString("selectedScaleKey").takeIf { it.isNotBlank() && it != "null" }
                put(charId, CharacterPoiseSelection(usePoiseWeights = usePoise, selectedScaleKey = scaleKey))
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun encodeAttuneSnapshotJson(snapshot: AttuneSnapshot): String {
    val root = JSONObject()
        .put("addonVersion", snapshot.addonVersion ?: JSONObject.NULL)
        .put("websiteUrl", snapshot.websiteUrl ?: JSONObject.NULL)
        .put("syncedAtMs", snapshot.syncedAtMs)
    val toonsArr = JSONArray()
    snapshot.toons.forEach { toon ->
        val attunedObj = JSONObject()
        toon.attunedPercentages.forEach { (chainId, pct) ->
            attunedObj.put(chainId, pct)
        }
        toonsArr.put(
            JSONObject()
                .put("tableKey", toon.tableKey)
                .put("name", toon.name)
                .put("guild", toon.guild)
                .put("wowClass", toon.wowClass?.name ?: JSONObject.NULL)
                .put("rawClass", toon.rawClass ?: JSONObject.NULL)
                .put("level", toon.level)
                .put("faction", toon.faction?.name ?: JSONObject.NULL)
                .put("rawFaction", toon.rawFaction ?: JSONObject.NULL)
                .put("race", toon.race)
                .put("realm", toon.realm ?: JSONObject.NULL)
                .put("region", toon.region?.name ?: JSONObject.NULL)
                .put("ownerRaw", toon.ownerRaw ?: JSONObject.NULL)
                .put("surveyEpochSec", toon.surveyEpochSec)
                .put("addonVersion", toon.addonVersion)
                .put("attunedPercentages", attunedObj)
                .put("doneSteps", JSONArray(toon.doneSteps.toList()))
                .put("nextSteps", JSONArray(toon.nextSteps.toList()))
                .put("skippedChains", JSONArray(toon.skippedChains.toList()))
        )
    }
    root.put("toons", toonsArr)
    return root.toString()
}

internal fun decodeAttuneSnapshotJson(raw: String?): AttuneSnapshot? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val root = JSONObject(raw)
        val addonVersion = if (root.isNull("addonVersion")) null
        else root.optString("addonVersion").trim().takeIf { it.isNotEmpty() && it != "null" }
        val websiteUrl = if (root.isNull("websiteUrl")) null
        else root.optString("websiteUrl").trim().takeIf { it.isNotEmpty() && it != "null" }
        val syncedAtMs = root.optLong("syncedAtMs", 0L)
        val toonsArr = root.optJSONArray("toons") ?: JSONArray()
        val toons = buildList {
            for (i in 0 until toonsArr.length()) {
                val obj = toonsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val tableKey = obj.optString("tableKey").trim().ifBlank { name }
                if (name.isBlank()) continue
                val rawClass = if (obj.isNull("rawClass")) null
                else obj.optString("rawClass").trim().takeIf { it.isNotEmpty() && it != "null" }
                val wowClass = if (obj.isNull("wowClass")) {
                    SavedVariablesIdentity.parseClassOrNull(rawClass)
                } else {
                    runCatching { WowClass.valueOf(obj.optString("wowClass")) }.getOrNull()
                        ?: SavedVariablesIdentity.parseClassOrNull(rawClass)
                }
                val rawFaction = if (obj.isNull("rawFaction")) null
                else obj.optString("rawFaction").trim().takeIf { it.isNotEmpty() && it != "null" }
                val faction = if (obj.isNull("faction")) {
                    SavedVariablesIdentity.parseFactionOrNull(rawFaction)
                } else {
                    runCatching { WowFaction.valueOf(obj.optString("faction")) }.getOrNull()
                        ?: SavedVariablesIdentity.parseFactionOrNull(rawFaction)
                }
                val ownerRaw = if (obj.isNull("ownerRaw")) null else obj.optInt("ownerRaw")
                val attunedMap = linkedMapOf<String, Int>()
                obj.optJSONObject("attunedPercentages")?.let { aObj ->
                    aObj.keys().forEach { chainId ->
                        attunedMap[chainId] = aObj.optInt(chainId, 0).coerceIn(0, 100)
                    }
                }
                val doneSteps = linkedSetOf<String>()
                obj.optJSONArray("doneSteps")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val s = arr.optString(j).trim()
                        if (s.isNotEmpty()) doneSteps += s
                    }
                }
                val nextSteps = linkedSetOf<String>()
                obj.optJSONArray("nextSteps")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val s = arr.optString(j).trim()
                        if (s.isNotEmpty()) nextSteps += s
                    }
                }
                val skippedChains = linkedSetOf<String>()
                obj.optJSONArray("skippedChains")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val s = arr.optString(j).trim()
                        if (s.isNotEmpty()) skippedChains += s
                    }
                }
                val realm = if (obj.isNull("realm")) null
                else obj.optString("realm").trim().takeIf { it.isNotEmpty() && it != "null" }
                val region = if (obj.isNull("region")) null
                else SavedVariablesIdentity.parseRegionOrNull(obj.optString("region"))
                add(
                    AttuneToonRecord(
                        tableKey = tableKey,
                        name = name,
                        guild = obj.optString("guild", "").trim(),
                        wowClass = wowClass,
                        rawClass = rawClass,
                        level = obj.optInt("level", 0).coerceAtLeast(0),
                        faction = faction,
                        rawFaction = rawFaction,
                        race = obj.optString("race", "").trim(),
                        realm = realm,
                        region = region,
                        ownerRaw = ownerRaw,
                        surveyEpochSec = obj.optLong("surveyEpochSec", 0L).coerceAtLeast(0L),
                        addonVersion = obj.optString("addonVersion", "").trim(),
                        attunedPercentages = attunedMap,
                        doneSteps = doneSteps,
                        nextSteps = nextSteps,
                        skippedChains = skippedChains
                    )
                )
            }
        }
        AttuneSnapshot(
            addonVersion = addonVersion,
            websiteUrl = websiteUrl,
            toons = toons,
            syncedAtMs = syncedAtMs
        )
    }.getOrNull()
}

private fun encodeAttuneChainJson(chain: AttuneChainDefinition): JSONObject {
    val stepsArr = JSONArray()
    chain.steps.forEach { step ->
        stepsArr.put(
            JSONObject()
                .put("stepKey", step.stepKey)
                .put("questTitle", step.questTitle)
                .put("actionSummary", step.actionSummary)
                .put("minLevel", step.minLevel)
                .put("questId", step.questId ?: JSONObject.NULL)
                .put("giverHint", step.giverHint ?: JSONObject.NULL)
                .put("factionGate", step.factionGate?.name ?: JSONObject.NULL)
                .put("classGate", step.classGate?.name ?: JSONObject.NULL)
                .put("allowedClasses", JSONArray(step.allowedClasses.map { it.name }))
                .put("prerequisiteStepKeys", JSONArray(step.prerequisiteStepKeys))
                .put("prerequisiteMode", step.prerequisiteMode.name)
                .put("isOrChoice", step.isOrChoice)
                .put("stage", step.stage ?: JSONObject.NULL)
                .put("stepKind", step.stepKind?.name ?: JSONObject.NULL)
                .put("refType", step.refType?.name ?: JSONObject.NULL)
                .put("refId", step.refId ?: JSONObject.NULL)
                .put("zoneName", step.zoneName ?: JSONObject.NULL)
                .put("directions", step.directions ?: JSONObject.NULL)
                .put("iconName", step.iconName ?: JSONObject.NULL)
        )
    }
    return JSONObject()
        .put("chainId", chain.chainId)
        .put("chainName", chain.chainName)
        .put("minLevel", chain.minLevel)
        .put("maxLevel", chain.maxLevel ?: JSONObject.NULL)
        .put("recommendedMinLevel", chain.recommendedMinLevel ?: JSONObject.NULL)
        .put("recommendedMaxLevel", chain.recommendedMaxLevel ?: JSONObject.NULL)
        .put("groupName", chain.groupName ?: JSONObject.NULL)
        .put("factionGate", chain.factionGate?.name ?: JSONObject.NULL)
        .put("classGate", chain.classGate?.name ?: JSONObject.NULL)
        .put("allowedClasses", JSONArray(chain.allowedClasses.map { it.name }))
        .put("verifiedSource", chain.verifiedSource)
        .put("iconName", chain.iconName ?: JSONObject.NULL)
        .put("steps", stepsArr)
}

private fun decodeWowClassSet(arr: JSONArray?): Set<WowClass> {
    if (arr == null) return emptySet()
    val out = linkedSetOf<WowClass>()
    for (i in 0 until arr.length()) {
        val token = arr.optString(i).trim()
        if (token.isNotEmpty()) {
            runCatching { WowClass.valueOf(token) }.getOrNull()?.let { out += it }
        }
    }
    return out
}

private fun decodeAttuneChainJson(chainObj: JSONObject, addonVersion: String): AttuneChainDefinition? {
    val chainId = chainObj.optString("chainId").trim()
    val chainName = chainObj.optString("chainName").trim()
    if (chainId.isBlank() || chainName.isBlank()) return null
    val chainFaction = if (chainObj.isNull("factionGate")) null
    else runCatching { WowFaction.valueOf(chainObj.optString("factionGate")) }.getOrNull()
    val chainClass = if (chainObj.isNull("classGate")) null
    else runCatching { WowClass.valueOf(chainObj.optString("classGate")) }.getOrNull()
    val chainAllowedClasses = decodeWowClassSet(chainObj.optJSONArray("allowedClasses"))
    val stepsArr = chainObj.optJSONArray("steps") ?: JSONArray()
    val steps = buildList {
        for (i in 0 until stepsArr.length()) {
            val sObj = stepsArr.optJSONObject(i) ?: continue
            val stepKey = sObj.optString("stepKey").trim()
            val questTitle = sObj.optString("questTitle").trim()
            val actionSummary = sObj.optString("actionSummary").trim()
            if (stepKey.isBlank() || actionSummary.isBlank()) continue
            val prereqs = buildList {
                val pArr = sObj.optJSONArray("prerequisiteStepKeys") ?: JSONArray()
                for (j in 0 until pArr.length()) {
                    val p = pArr.optString(j).trim()
                    if (p.isNotEmpty()) add(p)
                }
            }
            val stepFaction = if (sObj.isNull("factionGate")) null
            else runCatching { WowFaction.valueOf(sObj.optString("factionGate")) }.getOrNull()
            val stepClass = if (sObj.isNull("classGate")) null
            else runCatching { WowClass.valueOf(sObj.optString("classGate")) }.getOrNull()
            val stepAllowedClasses = decodeWowClassSet(sObj.optJSONArray("allowedClasses"))
            val stepKind = if (sObj.isNull("stepKind")) null
            else runCatching { AttuneStepKind.valueOf(sObj.optString("stepKind")) }.getOrNull()
            val refType = if (sObj.isNull("refType")) null
            else runCatching { AttuneStepRefType.valueOf(sObj.optString("refType")) }.getOrNull()
            val questId = if (sObj.isNull("questId")) null else sObj.optInt("questId").takeIf { it > 0 }
            val refId = if (sObj.isNull("refId")) null else sObj.optInt("refId").takeIf { it > 0 }
            val giverHint = if (sObj.isNull("giverHint")) null
            else sObj.optString("giverHint").trim().takeIf { it.isNotEmpty() && it != "null" }
            val zoneName = if (sObj.isNull("zoneName")) null
            else sObj.optString("zoneName").trim().takeIf { it.isNotEmpty() && it != "null" }
            val prerequisiteMode = if (!sObj.has("prerequisiteMode") || sObj.isNull("prerequisiteMode")) {
                AttunePrerequisiteMode.ALL
            } else {
                runCatching { AttunePrerequisiteMode.valueOf(sObj.optString("prerequisiteMode").trim()) }
                    .getOrDefault(AttunePrerequisiteMode.ALL)
            }
            val isOrChoice = sObj.optBoolean("isOrChoice", false)
            val stage = if (!sObj.has("stage") || sObj.isNull("stage")) null
            else sObj.optInt("stage").takeIf { it >= 0 }
            val directions = if (sObj.isNull("directions")) null
            else sObj.optString("directions").trim().takeIf { it.isNotEmpty() && it != "null" }
            val stepIconName = if (!sObj.has("iconName") || sObj.isNull("iconName")) null
            else WowIconResolver.normalizeIconName(sObj.optString("iconName"))
            add(
                AttuneStepDefinition(
                    stepKey = stepKey,
                    questTitle = questTitle.ifBlank { actionSummary },
                    actionSummary = actionSummary,
                    minLevel = sObj.optInt("minLevel", 1).coerceAtLeast(1),
                    questId = questId,
                    giverHint = giverHint,
                    factionGate = stepFaction,
                    prerequisiteStepKeys = prereqs,
                    stepKind = stepKind,
                    refType = refType,
                    refId = refId,
                    zoneName = zoneName,
                    classGate = stepClass,
                    allowedClasses = stepAllowedClasses,
                    directions = directions,
                    prerequisiteMode = prerequisiteMode,
                    isOrChoice = isOrChoice,
                    stage = stage,
                    iconName = stepIconName
                )
            )
        }
    }
    if (steps.isEmpty()) return null
    val chainMaxLevel = if (chainObj.isNull("maxLevel")) null else chainObj.optInt("maxLevel").takeIf { it > 0 }
    val recommendedMinLevel = if (!chainObj.has("recommendedMinLevel") || chainObj.isNull("recommendedMinLevel")) null
    else chainObj.optInt("recommendedMinLevel").takeIf { it > 0 }
    val recommendedMaxLevel = if (!chainObj.has("recommendedMaxLevel") || chainObj.isNull("recommendedMaxLevel")) null
    else chainObj.optInt("recommendedMaxLevel").takeIf { it > 0 }
    val chainGroupName = if (chainObj.isNull("groupName")) null
    else chainObj.optString("groupName").trim().takeIf { it.isNotEmpty() && it != "null" }
    val chainIconName = if (!chainObj.has("iconName") || chainObj.isNull("iconName")) null
    else WowIconResolver.normalizeIconName(chainObj.optString("iconName"))
    return AttuneChainDefinition(
        chainId = chainId,
        chainName = chainName,
        minLevel = chainObj.optInt("minLevel", 1).coerceAtLeast(1),
        factionGate = chainFaction,
        verifiedSource = chainObj.optString("verifiedSource", "Attune Forever v$addonVersion").trim(),
        steps = steps,
        classGate = chainClass,
        allowedClasses = chainAllowedClasses,
        maxLevel = chainMaxLevel,
        groupName = chainGroupName,
        recommendedMinLevel = recommendedMinLevel,
        recommendedMaxLevel = recommendedMaxLevel,
        iconName = chainIconName
    )
}

internal fun encodeAttunePackageJson(pkg: AttuneDefinitionPackage): String {
    val allChains = pkg.allChains
    val chainsArr = JSONArray()
    allChains.forEach { chainsArr.put(encodeAttuneChainJson(it)) }
    val skippedArr = JSONArray()
    pkg.skippedChainBreakdown.forEach { bucket ->
        skippedArr.put(
            JSONObject()
                .put("reasonLabel", bucket.reasonLabel)
                .put("count", bucket.count)
                .put("sampleChains", JSONArray(bucket.sampleChains))
        )
    }
    return JSONObject()
        .put("addonVersion", pkg.addonVersion)
        .put("interfaceVersions", JSONArray(pkg.interfaceVersions))
        .put("author", pkg.author)
        .put("sourceFileName", pkg.sourceFileName)
        .put("importedAtMs", pkg.importedAtMs)
        .put("contentHash", pkg.contentHash)
        .put("chain", encodeAttuneChainJson(pkg.chain))
        .put("chains", chainsArr)
        .put("warnings", JSONArray(pkg.warnings))
        .put("skippedChainBreakdown", skippedArr)
        .toString()
}

internal fun decodeAttunePackageJson(raw: String?): AttuneDefinitionPackage? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val root = JSONObject(raw)
        val addonVersion = root.optString("addonVersion").trim()
        if (addonVersion.isBlank()) return@runCatching null
        val interfaces = buildList {
            val arr = root.optJSONArray("interfaceVersions") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val token = arr.optString(i).trim()
                if (token.isNotEmpty()) add(token)
            }
        }
        val decodedChains = buildList {
            val chainsArr = root.optJSONArray("chains")
            if (chainsArr != null) {
                for (i in 0 until chainsArr.length()) {
                    val obj = chainsArr.optJSONObject(i) ?: continue
                    decodeAttuneChainJson(obj, addonVersion)?.let { add(it) }
                }
            }
            if (isEmpty()) {
                val legacyChainObj = root.optJSONObject("chain")
                if (legacyChainObj != null) {
                    decodeAttuneChainJson(legacyChainObj, addonVersion)?.let { add(it) }
                }
            }
        }
        if (decodedChains.isEmpty()) return@runCatching null
        val primaryChain = decodedChains.firstOrNull { it.chainId == AttuneZipImporter.SUPPORTED_CHAIN_ID }
            ?: decodedChains.first()
        val warnings = buildList {
            val wArr = root.optJSONArray("warnings") ?: JSONArray()
            for (i in 0 until wArr.length()) {
                val msg = wArr.optString(i).trim()
                if (msg.isNotEmpty()) add(msg)
            }
        }
        val skippedBreakdown = buildList {
            val sArr = root.optJSONArray("skippedChainBreakdown") ?: JSONArray()
            for (i in 0 until sArr.length()) {
                val obj = sArr.optJSONObject(i) ?: continue
                val label = obj.optString("reasonLabel").trim()
                val count = obj.optInt("count", 0)
                if (label.isEmpty() || count <= 0) continue
                val samples = buildList {
                    val sampleArr = obj.optJSONArray("sampleChains") ?: JSONArray()
                    for (j in 0 until sampleArr.length()) {
                        val s = sampleArr.optString(j).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
                add(AttuneSkipReasonBucket(reasonLabel = label, count = count, sampleChains = samples))
            }
        }
        AttuneDefinitionPackage(
            addonVersion = addonVersion,
            interfaceVersions = interfaces,
            author = root.optString("author", "").trim(),
            sourceFileName = root.optString("sourceFileName", "").trim(),
            importedAtMs = root.optLong("importedAtMs", 0L).coerceAtLeast(0L),
            contentHash = root.optString("contentHash", "").trim(),
            chain = primaryChain,
            chains = decodedChains,
            warnings = warnings,
            skippedChainBreakdown = skippedBreakdown
        )
    }.getOrNull()
}
