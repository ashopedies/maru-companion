package com.example.ui.controllers

import com.example.data.AhLedgerMarket
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryProfilePreview
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.EquipmentTenureRules
import com.example.data.EquipmentTenureTracker
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GearChangeEvaluation
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildLedger
import com.example.data.GuildPlanning
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.JournalatorMilestoneScope
import com.example.data.MarketFetchBundle
import com.example.data.MarketPriceSource
import com.example.data.MaruGreetingTrigger
import com.example.data.MaruPresentationRecord
import com.example.data.MaruRepository
import com.example.data.PersonalLocalState
import com.example.data.PersonalStore
import com.example.data.SavedArmoryProfileRecord
import com.example.data.characterHasWandEquipped
import com.example.data.characterIsDualWielding
import com.example.data.talentFingerprintOf
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyncSourceOutcome
import com.example.data.isPartialEquipmentSnapshot
import com.example.data.marketPoolKey
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.DataFreshnessPolicy
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.PersistedSourceFreshness
import com.example.domain.SimConfig
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.math.abs

internal class CampfireController(
    private val scope: CoroutineScope,
    private val repository: MaruRepository,
    private val personalStore: PersonalStore,
    private val armoryLinkClient: ForeverArmoryLinkClient,
    private val priceSource: MarketPriceSource?,
    private val marketLoader: (suspend (WowRegion, WowRuleset, WowFaction, Boolean) -> MarketFetchBundle)?,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val uiStateProvider: () -> MaruUiState,
    private val goldController: GoldController,
    private val gearSimController: GearSimController,
    private val guildController: GuildController,
    private val computationContext: CoroutineContext = EmptyCoroutineContext,
    private val ioContext: CoroutineContext = EmptyCoroutineContext
) {
    val campfireGreetingSessionFlow = MutableStateFlow(CampfireGreetingSessionState())

    private var quietSyncTokenSeq: Long = 0L
    private var requestNumber: Long = 0L

    // What Maru knew about each character right before the running import or recipe change.
    private var contextsBeforeChange: Map<String, HearthKeepsakeEvalContext> = emptyMap()
    private var openChanges = 0

    /** Call right before an import or recipe change, and always pair it with [endProgressChange]. */
    fun beginProgressChange() {
        if (openChanges++ > 0) return
        val personal = personalStore.state.value
        val ui = uiStateProvider()
        contextsBeforeChange = ui.characters.associate { it.id to buildKeepsakeEvalContext(it, personal, ui) }
    }

    /** Saves what Maru just watched happen. Totals that were already reached wait for the next sync. */
    fun endProgressChange() {
        if (openChanges == 0 || --openChanges > 0) return
        val before = contextsBeforeChange
        contextsBeforeChange = emptyMap()
        val ui = uiStateProvider()
        ui.characters.forEach { hero ->
            val previous = before[hero.id] ?: return@forEach
            val personal = personalStore.state.value
            val current = buildKeepsakeEvalContext(hero, personal, ui)
            if (current == previous) return@forEach
            val witnessed = HearthCompanion.evaluateCharacterKeepsakes(
                hero = hero,
                existingKeepsakes = personal.hearthKeepsakes,
                nowMs = clockMillis(),
                context = current,
                allowGearMilestones = false,
                previousContext = previous
            ).filter { it.kind in IMPORT_KEEPSAKES && !it.isBaselineSighting }
            if (witnessed.isNotEmpty()) personalStore.recordHearthKeepsakes(witnessed)
        }
    }
    private val syncJobs = mutableMapOf<String, Job>()

    fun pinCampfireGreeting(pin: CampfirePinnedGreeting) {
        campfireGreetingSessionFlow.update { current ->
            val existing = current.pinnedByKey[pin.characterKey]
            if (existing == pin) current
            else current.copy(pinnedByKey = current.pinnedByKey + (pin.characterKey to pin))
        }
    }

    fun recordMaruGreetingVisible(pin: CampfirePinnedGreeting, epochMs: Long = clockMillis()) {
        var shouldPersist = false
        campfireGreetingSessionFlow.update { current ->
            if (pin.recordKey in current.recordedKeys) {
                current
            } else {
                shouldPersist = true
                current.copy(
                    pinnedByKey = current.pinnedByKey + (pin.characterKey to pin),
                    recordedKeys = (current.recordedKeys + pin.recordKey).toList().takeLast(64).toSet()
                )
            }
        }
        if (!shouldPersist) return
        if (pin.presentation != null) {
            personalStore.recordMaruPresentation(pin.presentation)
        } else {
            personalStore.recordMaruGreeting(
                lineId = pin.selection.lineId,
                ideaGroup = pin.selection.ideaGroup,
                isSilence = pin.selection.isSilence,
                epochMs = epochMs,
                countsTowardAmbientSilence = pin.selection.trigger == MaruGreetingTrigger.QUIET_AMBIENT ||
                    pin.selection.trigger == MaruGreetingTrigger.QUIET_MEMORY
            )
        }
    }

    fun recordMaruPresentation(shown: MaruPresentationRecord) {
        personalStore.recordMaruPresentation(shown)
    }

    /** Called when the app comes back. A new visit starts with a clean page; the same visit keeps its line. */
    fun resumeMaruVisit(nowMs: Long = clockMillis()) {
        val before = personalStore.state.value.maruGreetingHistory.visit?.startedAtEpochMs
        personalStore.resumeMaruVisit(nowMs)
        if (personalStore.state.value.maruGreetingHistory.visit?.startedAtEpochMs != before) {
            campfireGreetingSessionFlow.value = CampfireGreetingSessionState()
        }
    }

    fun pauseMaruVisit(nowMs: Long = clockMillis()) {
        personalStore.pauseMaruVisit(nowMs)
    }

    fun acknowledgeHearthArrival(arrivalKey: String) {
        personalStore.acknowledgeHearthArrival(arrivalKey)
    }

    fun syncRetrievedArmoryProfessions(characterId: String, preview: ArmoryProfilePreview) {
        val existing = personalStore.state.value.professionProfiles[characterId]
        val entries = preview.professions.map {
            CharacterProfessionEntry(name = it.name, skillLevel = it.skillPoints)
        }
        if (entries.isNotEmpty()) {
            personalStore.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = characterId,
                    professions = entries,
                    knownRecipeIds = existing?.knownRecipeIds.orEmpty(),
                    ownedMaterials = existing?.ownedMaterials.orEmpty(),
                    scannedRecipes = existing?.scannedRecipes.orEmpty(),
                    presentMaterialIds = existing?.presentMaterialIds.orEmpty()
                )
            )
        }
        val hero = preview.character.copy(id = characterId)
        observeHeroProfessionsAndBank(
            hero = hero,
            entries = entries,
            ownedMaterials = existing?.ownedMaterials.orEmpty(),
            nowMs = preview.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
        )
    }

    fun observeHeroProfessionsAndBank(
        hero: ForeverCharacter,
        entries: List<CharacterProfessionEntry>,
        ownedMaterials: Map<Int, Int>,
        nowMs: Long
    ) {
        val personal = personalStore.state.value
        val charKey = CampfireMemory.key(hero)
        val outcome = HearthCompanion.observeProfessions(
            hero = hero,
            entries = entries,
            existingBaseline = personal.characterHearthBaselines[charKey],
            existingKeepsakes = personal.hearthKeepsakes,
            nowMs = nowMs
        )
        var nextBaseline = outcome.updatedBaseline
        val allMemories = outcome.newMemories.toMutableList()

        val existingProfile = personal.professionProfiles[hero.id]
        val existingPresent = existingProfile?.presentMaterialIds.orEmpty() -
            ownedMaterials.filterValues { it > 0 }.keys
        val bankHash = HearthCompanion.computeBankInventoryHash(ownedMaterials, existingPresent)
        if (bankHash != null && bankHash != nextBaseline.lastBankImportHash) {
            nextBaseline = nextBaseline.copy(
                lastBankImportHash = bankHash,
                lastBankObservedEpochMs = nowMs
            )
        }

        personalStore.saveCharacterHearthBaseline(nextBaseline)
        personalStore.recordSketchbookMemories(allMemories)
        personalStore.recordHearthKeepsakes(outcome.newKeepsakes)
        evaluateAndPersistCharacterKeepsakes(
            hero = hero,
            professions = entries,
            previousProfessionSkills = personal.characterHearthBaselines[charKey]?.lastObservedProfessionSkills,
            nowMs = nowMs
        )
    }

    private fun buildKeepsakeEvalContext(
        hero: ForeverCharacter,
        personal: PersonalLocalState,
        ui: MaruUiState
    ): HearthKeepsakeEvalContext {
        val charKey = CampfireMemory.key(hero)
        val profProfile = personal.professionProfiles[hero.id]
        val knownRecipeCount = profProfile?.let { profile ->
            maxOf(
                profile.knownRecipeIds.size,
                profile.scannedRecipes.values.sumOf { it.learnedCount }
            )
        } ?: 0
        val syncRecord = personal.syncs[charKey]
        val hasProfitableCraftVerdict = HearthCompanion.hasEligibleProfitableCraftVerdict(
            hero = hero,
            activeCharacterId = ui.activeCharacter?.id,
            opportunities = ui.craftGoldOpportunities,
            marketRegion = ui.region,
            marketRuleset = ui.ruleset,
            marketFaction = ui.faction
        )

        val verifiedAhDealCount = if (ui.activeCharacter?.id == hero.id) {
            ui.campfireGearFinds.size
        } else {
            0
        }
        val characterGoldCopper = personal.syndicatorSnapshots[hero.id]?.moneyCopper ?: 0L
        val hasSuccessfulLuaImport = personal.linkedLuaFiles.any {
            it.lastSyncedAtMs != null && it.lastError.isNullOrBlank()
        } || personal.syndicatorSnapshots[hero.id] != null ||
            personal.journalatorStatsSnapshot != null

        val savedArmory = personal.armoryProfileFor(hero)
        val characterSyncMs = maxOf(
            savedArmory?.lastSuccessfulImportMs ?: 0L,
            syncRecord?.gearObserved ?: 0L,
            personal.campfire[charKey]?.observed ?: 0L
        ).takeIf { it > 0L }

        val guildSelection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = hero,
            savedArmoryProfile = savedArmory,
            followedGuilds = personal.followedGuilds.values.toList(),
            fallbackRegion = hero.region,
            manualSelectedGuildKey = ui.selectedManualGuildKey
        )
        val guildSyncMs = guildSelection.resolvedGuild?.lastCheckedAtEpochMs?.takeIf { it > 0L }
        val luaSyncMs = personal.linkedLuaFiles
            .mapNotNull { it.lastSyncedAtMs }
            .maxOrNull()
            ?.takeIf { it > 0L }
        val ahSyncMs = maxOf(
            if (ui.activeCharacter?.id == hero.id) (ui.ahUpgradeScan?.observed ?: 0L) else 0L,
            if (ui.activeCharacter?.id == hero.id) ui.marketLastSyncedMs else 0L,
            syncRecord?.marketTime ?: 0L
        ).takeIf { it > 0L }

        return HearthKeepsakeEvalContext(
            knownRecipeCount = knownRecipeCount,
            hasProfitableCraftVerdict = hasProfitableCraftVerdict,
            verifiedAhDealCount = verifiedAhDealCount,
            characterGoldCopper = characterGoldCopper,
            hasSuccessfulLuaImport = hasSuccessfulLuaImport,
            lastCharacterSyncMs = characterSyncMs,
            lastGuildSyncMs = guildSyncMs,
            lastLuaSyncMs = luaSyncMs,
            lastAhSyncMs = ahSyncMs,
            hearthVisitDays = personal.hearthVisitDays,
            scannedProfessions = profProfile?.scannedRecipes?.keys.orEmpty(),
            hasLuaHistory = personal.linkedLuaFiles.any { it.lastSyncedAtMs != null } ||
                personal.syndicatorSnapshots.isNotEmpty() ||
                personal.journalatorStatsSnapshot != null ||
                personal.attuneSnapshot != null ||
                personal.professionProfiles.values.any { it.scannedRecipes.isNotEmpty() }
        )
    }

    private fun evaluateAndPersistCharacterKeepsakes(
        hero: ForeverCharacter,
        professions: List<CharacterProfessionEntry>,
        previousLevel: Int? = null,
        previousEquippedItems: List<EquippedSlotItem>? = null,
        previousProfessionSkills: Map<String, Int>? = null,
        nowMs: Long = clockMillis(),
        allowGearMilestones: Boolean = true,
        previousContext: HearthKeepsakeEvalContext? = contextsBeforeChange[hero.id]
    ) {
        val personal = personalStore.state.value
        val evalContext = buildKeepsakeEvalContext(hero, personal, uiStateProvider())
        val evaluated = HearthCompanion.evaluateCharacterKeepsakes(
            hero = hero,
            professions = professions,
            existingKeepsakes = personal.hearthKeepsakes,
            previousLevel = previousLevel,
            previousEquippedItems = previousEquippedItems,
            previousProfessionSkills = previousProfessionSkills,
            nowMs = nowMs,
            context = evalContext,
            allowGearMilestones = allowGearMilestones,
            previousContext = previousContext
        )
        if (evaluated.isNotEmpty()) {
            personalStore.recordHearthKeepsakes(evaluated)
        }
    }

    fun syncAndCompare() {
        val currentUi = uiStateProvider()
        val hero = currentUi.activeCharacter ?: return
        val key = CampfireMemory.key(hero)
        if (syncJobs[key]?.isActive == true) return
        val config = currentUi.simConfig
        val personal = personalStore.state.value
        val intent = personal.playIntentFor(hero.id)
        val saved = personal.armoryProfileFor(hero)
        val poisePackage = personal.poisePackage
        val poiseSelection = personal.poiseSelectionFor(hero.id)
        val profileKey = GearScore.scoringProfileKey(
            hero = hero,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(saved),
            poisePackage = poisePackage,
            poiseSelection = poiseSelection,
            hasWandEquipped = characterHasWandEquipped(hero),
            dualWielding = characterIsDualWielding(hero)
        )
        val url = saved?.armoryUrl ?: personal.campfire[key]?.armoryUrl
        val pool = Triple(hero.region, hero.ruleset, hero.faction)
        val poolStr = marketPoolKey(hero.region, hero.ruleset, hero.faction)
        val ticket = ++requestNumber
        localState.update {
            it.copy(
                syncingKeys = it.syncingKeys + key,
                syncStepByKey = it.syncStepByKey + (key to if (url != null) "Syncing Character…" else "Syncing AH…")
            )
        }
        val job = scope.launch {
            try {
                val startedAtMs = clockMillis()
                val startPersonal = personalStore.state.value
                val contextBeforeSync = buildKeepsakeEvalContext(hero, startPersonal, uiStateProvider())
                val previous = startPersonal.syncs[key] ?: CampfireSync()
                val preSyndicator = startPersonal.syndicatorSnapshots[hero.id]
                val preProf = startPersonal.professionProfiles[hero.id]
                val preJournalator = startPersonal.journalatorStatsSnapshot
                val preHadSyncedLuaBefore = startPersonal.linkedLuaFiles.any { it.lastSyncedAtMs != null } ||
                    preSyndicator != null ||
                    preJournalator != null
                val priorGearBaseline = previous.gear ?: startPersonal.campfire[key]?.latest
                val priorGearObserved = maxOf(
                    previous.gearObserved,
                    startPersonal.campfire[key]?.observed ?: 0L,
                    saved?.lastSuccessfulImportMs ?: 0L
                )
                // When priorGearBaseline itself was seen, which can be earlier than the newest import.
                val priorBaselineObserved = previous.gearObserved.takeIf { previous.gear != null && it > 0L }
                    ?: priorGearObserved

                var nextGear = priorGearBaseline
                var nextGearObserved = priorGearObserved
                var nextPrevGear: ForeverCharacter? = null
                var arrivals: List<EquippedSlotItem> = emptyList()
                var levelGain: Pair<Int, Int>? = null
                var gearEval: GearChangeEvaluation? = null
                var armoryChecked = false
                var armoryFailed = false
                var armoryBaselineSaved = false
                var armoryIncomplete = false
                var armoryStaleIgnored = false
                var armorySpecSwap = false

                if (url != null) {
                    localState.update { it.copy(syncStepByKey = it.syncStepByKey + (key to "Syncing Character…")) }
                    armoryChecked = true
                    try {
                        when (val result = armoryLinkClient.fetchCharacterPreview(url, priorGearBaseline ?: hero)) {
                            is ArmoryFetchResult.Failure -> {
                                armoryFailed = true
                            }
                            is ArmoryFetchResult.Success -> {
                                val p = result.preview
                                val fresh = p.character.copy(id = hero.id)
                                val hasEquipment = fresh.equippedItems.any { it.itemId > 0 } &&
                                    p.missingFields.none { it.contains("Equipment", ignoreCase = true) }
                                val isPartialGear = priorGearBaseline != null &&
                                    isPartialEquipmentSnapshot(priorGearBaseline, fresh)
                                val levelRegressed = priorGearBaseline != null && fresh.level < priorGearBaseline.level
                                val latestObservedNow = maxOf(
                                    priorGearObserved,
                                    personalStore.state.value.syncs[key]?.gearObserved ?: 0L,
                                    personalStore.state.value.campfire[key]?.observed ?: 0L,
                                    personalStore.state.value.armoryProfileFor(hero)?.lastSuccessfulImportMs ?: 0L
                                )
                                when {
                                    CampfireMemory.key(fresh) != key || !hasEquipment || isPartialGear || levelRegressed -> {
                                        armoryIncomplete = true
                                    }
                                    latestObservedNow > 0L && p.fetchedAtEpochMs < latestObservedNow -> {
                                        armoryStaleIgnored = true
                                    }
                                    else -> {
                                        personalStore.saveVerifiedEnglishItemNames(p.canonicalEnglishItemNames)
                                        repository.saveCharacter(fresh).getOrThrow()
                                        currentCoroutineContext().ensureActive()
                                        val record = SavedArmoryProfileRecord(
                                            armoryUrl = p.armoryUrl,
                                            locale = p.locale,
                                            characterId = hero.id,
                                            cachedCharacter = fresh,
                                            localizedClassName = p.localizedClassName,
                                            raceName = p.raceName,
                                            guildName = p.guildName,
                                            professions = p.professions,
                                            reportedStats = p.reportedStats,
                                            missingFields = p.missingFields,
                                            blizzardLastUpdatedIso = p.blizzardLastUpdatedIso,
                                            lastSuccessfulImportMs = p.fetchedAtEpochMs,
                                            talentTrees = p.talentTrees
                                        )
                                        personalStore.saveArmoryProfile(record)
                                        val armorySyncedNow = clockMillis()
                                        personalStore.recordSourceFreshness(
                                            PersistedSourceFreshness(
                                                scopeKey = DataFreshnessPolicy.armoryScopeKey(hero.id),
                                                sourceId = FreshnessSource.CHARACTER_ARMORY.id,
                                                lastSyncedAtMs = armorySyncedNow,
                                                dataObservedAtMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: armorySyncedNow
                                            )
                                        )
                                        syncRetrievedArmoryProfessions(hero.id, p)
                                        val syncedSlug = GuildLedger.extractCharacterSlug(
                                            rawUrl = p.armoryUrl,
                                            fallbackName = fresh.name,
                                            region = fresh.region
                                        )
                                        guildController.propagateGuildMemberArmoryLevel(
                                            region = fresh.region,
                                            characterSlug = syncedSlug,
                                            preview = p,
                                            observedAtEpochMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis(),
                                            source = GuildChronicleObservationSource.CAMPFIRE_SYNC
                                        )
                                        nextGear = fresh
                                        nextGearObserved = p.fetchedAtEpochMs
                                        val observedTenureMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
                                        val tenureResult = EquipmentTenureTracker.observeSnapshot(
                                            existing = personalStore.state.value.equipmentTenure,
                                            hero = fresh,
                                            previousHero = priorGearBaseline,
                                            observedAtEpochMs = observedTenureMs,
                                            marketItems = goldController.marketAndNews.value.items,
                                            isPartialSnapshot = isPartialGear,
                                            missingFields = p.missingFields,
                                            isInitialBaseline = priorGearBaseline == null,
                                            previousObservedAtEpochMs = priorBaselineObserved,
                                            sketchbookMemories = personalStore.state.value.sketchbookMemories,
                                            sourceUpdatedAtEpochMs = DataFreshnessPolicy.parseIsoTimestampMillis(p.blizzardLastUpdatedIso)
                                        )
                                        personalStore.saveEquipmentTenureRecords(tenureResult.updatedRecords)
                                        val nowBaseline = personalStore.state.value.characterHearthBaselines[key]
                                        if (priorGearBaseline == null) {
                                            armoryBaselineSaved = true
                                            if (nowBaseline == null) {
                                                personalStore.saveCharacterHearthBaseline(
                                                    CharacterHearthBaseline(
                                                        characterKey = key,
                                                        characterId = hero.id,
                                                        firstSeenEpochMs = observedTenureMs,
                                                        firstSeenLevel = fresh.level,
                                                        lastObservedLevel = fresh.level
                                                    )
                                                )
                                            }
                                            evaluateAndPersistCharacterKeepsakes(
                                                hero = fresh,
                                                professions = p.professions.map { CharacterProfessionEntry(it.name, it.skillPoints) }
                                                    .ifEmpty { personalStore.state.value.professionProfiles[hero.id]?.professions.orEmpty() },
                                                nowMs = observedTenureMs,
                                                previousContext = contextBeforeSync
                                            )
                                        } else {
                                            val memory = CampfireMemory(fresh, priorGearBaseline, p.fetchedAtEpochMs, p.armoryUrl)
                                            armorySpecSwap = memory.isSpecSwap
                                            val resolved = memory.mentionWorthyGearChanges()
                                            arrivals = resolved.map { it.incoming }
                                            levelGain = memory.levelGain
                                            if (resolved.isNotEmpty()) {
                                                nextPrevGear = priorGearBaseline
                                                // Evaluate the primary shown item independently so a single-item line
                                                // never attributes combined multi-slot points to one piece.
                                                gearEval = memory.evaluateSingleChange(
                                                    change = resolved.first(),
                                                    config = config,
                                                    intent = intent,
                                                    savedProfile = record,
                                                    poisePackage = poisePackage,
                                                    poiseSelection = poiseSelection
                                                )
                                            }
                                            if (resolved.isNotEmpty() || memory.levelGain != null || tenureResult.unpairedArrivals.isNotEmpty()) {
                                                val retiredByItemId = tenureResult.newlyRetiredLongServing.associateBy { it.itemId }
                                                withContext(computationContext) {
                                                    val (gearMems, gearKeepsakes) = HearthCompanion.recordMemoryFromGearDelta(
                                                        gearMemory = memory,
                                                        config = config,
                                                        intent = intent,
                                                        savedProfile = record,
                                                        marketItems = goldController.marketAndNews.value.items,
                                                        poisePackage = poisePackage,
                                                        poiseSelection = poiseSelection,
                                                        retiredLongServingByItemId = retiredByItemId,
                                                        unpairedArrivals = tenureResult.unpairedArrivals
                                                    )
                                                    personalStore.recordSketchbookMemories(gearMems)
                                                    personalStore.recordHearthKeepsakes(gearKeepsakes)
                                                }
                                            }
                                            evaluateAndPersistCharacterKeepsakes(
                                                hero = fresh,
                                                professions = p.professions.map { CharacterProfessionEntry(it.name, it.skillPoints) }
                                                    .ifEmpty { personalStore.state.value.professionProfiles[hero.id]?.professions.orEmpty() },
                                                previousLevel = priorGearBaseline.level,
                                                previousEquippedItems = if (armorySpecSwap) null else priorGearBaseline.equippedItems,
                                                nowMs = observedTenureMs,
                                                allowGearMilestones = !armorySpecSwap,
                                                previousContext = contextBeforeSync
                                            )
                                            val baseRecord = nowBaseline ?: CharacterHearthBaseline(
                                                characterKey = key,
                                                characterId = hero.id,
                                                firstSeenEpochMs = priorGearObserved.takeIf { it > 0L } ?: clockMillis(),
                                                firstSeenLevel = priorGearBaseline.level,
                                                lastObservedLevel = priorGearBaseline.level
                                            )
                                            personalStore.saveCharacterHearthBaseline(
                                                baseRecord.copy(lastObservedLevel = maxOf(baseRecord.lastObservedLevel, fresh.level))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        armoryFailed = true
                    }
                }

                // Refresh active followed guild roster as part of unified Character, Guild & AH sync
                val guildSync = guildController.syncActiveGuildForCampfire(
                    hero = hero,
                    effectiveHero = nextGear ?: hero,
                    onStepStart = {
                        localState.update { it.copy(syncStepByKey = it.syncStepByKey + (key to "Syncing Guild…")) }
                    }
                )
                val guildAttempted = guildSync.attempted
                val guildFailed = guildSync.failed
                val guildChanged = guildSync.changed

                var nextMarketTime = previous.marketTime
                var nextMarketPool = previous.marketPool
                var nextMargins = previous.margins
                var marketChecked = false
                var marketFailed = false
                var marketBaselineSaved = false
                var marketSkipped = false

                if (marketLoader != null || priceSource != null) {
                    localState.update { it.copy(syncStepByKey = it.syncStepByKey + (key to "Syncing AH…")) }
                    marketChecked = true
                    try {
                        val market = marketLoader?.invoke(hero.region, hero.ruleset, hero.faction, true)
                            ?: priceSource?.load(hero.region, hero.ruleset, hero.faction, true)
                        if (market != null) {
                            withContext(ioContext) { goldController.recordMarketHistory(market, hero.faction) }
                        }
                        val activeNow = uiStateProvider().activeCharacter
                        val activePoolMatches = activeNow == null ||
                            Triple(activeNow.region, activeNow.ruleset, activeNow.faction) == pool
                        val mergedMarketItems: Map<Int, MarketItemSnapshot> = if (market != null) {
                            val priorForPool = goldController.existingMarketItemsForPool(pool, goldController.marketAndNews.value)
                            val mergedRaw = withContext(computationContext) {
                                goldController.mergeMarketItems(
                                    priorForPool,
                                    market.items,
                                    markRetainedStale = market.refreshFailed
                                )
                            }
                            withContext(ioContext) {
                                goldController.hydrateMissingQuotesWithFallbacks(
                                    region = hero.region,
                                    ruleset = hero.ruleset,
                                    faction = hero.faction,
                                    baseItems = mergedRaw
                                )
                            }.also {
                                goldController.cacheMarketItemsForPool(pool, it)
                            }
                        } else {
                            emptyMap()
                        }
                        if (market != null && ticket == requestNumber && activePoolMatches) {
                            goldController.publishSyncedMarketForPool(pool, market, mergedMarketItems)
                        } else if (market != null &&
                            !market.refreshFailed &&
                            !market.refreshSkipped &&
                            market.isLiveApi &&
                            market.lastSyncedEpochMs > 0L
                        ) {
                            goldController.recordAhMarketFreshnessSuccess(
                                region = hero.region,
                                ruleset = hero.ruleset,
                                faction = hero.faction,
                                observedAtEpochMs = market.lastSyncedEpochMs,
                                syncedAtEpochMs = clockMillis()
                            )
                        }
                        marketSkipped = market?.refreshSkipped == true
                        if (market == null || market.refreshFailed || !market.isLiveApi || market.lastSyncedEpochMs <= 0L) {
                            marketFailed = true
                        } else if (market.lastSyncedEpochMs >= previous.marketTime) {
                            if (previous.marketTime == 0L) {
                                marketBaselineSaved = true
                            }
                            nextMarketTime = market.lastSyncedEpochMs
                            nextMarketPool = poolStr
                            withContext(computationContext) {
                                gearSimController.recordPostSyncAhUpgradeOffers(
                                    syncHero = nextGear ?: hero,
                                    config = config,
                                    intent = intent,
                                    marketItems = mergedMarketItems,
                                    lastSyncedEpochMs = market.lastSyncedEpochMs
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        marketFailed = true
                    }
                }

                var luaChecked = false
                var luaFailed = false
                var luaPartialErrorFile: String? = null
                var luaBaselineSaved = false
                var luaHeadline: String? = null
                var luaDetail: String? = null
                var luaReaction: String? = null
                var luaDestKind: CampfireDestinationKind? = null

                val canSyncLuaFiles = personalStore.state.value.linkedLuaFiles.isNotEmpty() &&
                    goldController.hasSavedVariablesReader
                if (canSyncLuaFiles) {
                    localState.update { it.copy(syncStepByKey = it.syncStepByKey + (key to "Syncing Lua files…")) }
                    luaChecked = true
                    val luaSyncResult = try {
                        goldController.syncAllLinkedLuaFilesSuspend(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        Result.failure(IllegalStateException("Could not sync Lua files."))
                    }
                    val postPersonal = personalStore.state.value
                    val postLinked = postPersonal.linkedLuaFiles
                    val failedFiles = postLinked.filter { !it.lastError.isNullOrBlank() }
                    val anyLuaSucceeded = postLinked.any { it.lastSyncedAtMs != null && it.lastError.isNullOrBlank() }
                    luaFailed = luaSyncResult.isFailure && !anyLuaSucceeded
                    if (!luaFailed && failedFiles.isNotEmpty()) {
                        luaPartialErrorFile = failedFiles.first().displayName
                    }

                    val postSyndicator = postPersonal.syndicatorSnapshots[hero.id]
                    val postProf = postPersonal.professionProfiles[hero.id]
                    val postJournalator = postPersonal.journalatorStatsSnapshot
                    val marketMap = goldController.marketAndNews.value.items

                    // Grounded Lua deltas strictly against pre-sync baselines
                    val profGain: Triple<String, Int, Int>? = if (preProf != null && postProf != null) {
                        val preByProf = preProf.professions.associate {
                            GuildPlanning.canonicalProfessionName(it.name) to it.skillLevel
                        }
                        postProf.professions.mapNotNull { entry ->
                            val canonical = GuildPlanning.canonicalProfessionName(entry.name)
                            val oldSkill = preByProf[canonical] ?: return@mapNotNull null
                            val gain = entry.skillLevel - oldSkill
                            if (gain > 0) Triple(canonical, oldSkill, entry.skillLevel) else null
                        }.maxByOrNull { it.third - it.second }
                    } else null

                    val newRecipeIds = if (preProf != null && postProf != null && preProf.knownRecipeIds.isNotEmpty()) {
                        postProf.knownRecipeIds - preProf.knownRecipeIds
                    } else {
                        emptySet()
                    }
                    val firstNewRecipeName = if (newRecipeIds.isNotEmpty()) {
                        val targetId = newRecipeIds.first()
                        postProf?.scannedRecipes?.values
                            ?.asSequence()
                            ?.flatMap { it.entries.asSequence() }
                            ?.firstOrNull { it.craftedItemId == targetId }
                            ?.name
                            ?: MakeGoldEngine.craftSpecs().firstOrNull { it.finishedItemId == targetId }?.name
                            ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId = targetId, marketItems = marketMap)
                    } else null

                    val mailAdditions: Map<Int, Int> = if (preSyndicator != null && postSyndicator != null) {
                        postSyndicator.mailByItemId.mapNotNull { (itemId, postCount) ->
                            val delta = postCount - (preSyndicator.mailByItemId[itemId] ?: 0)
                            if (delta > 0) itemId to delta else null
                        }.toMap()
                    } else {
                        emptyMap()
                    }
                    val totalNewMailQty = mailAdditions.values.sum()
                    val topMailItemName: String? = if (mailAdditions.isNotEmpty() && postSyndicator != null) {
                        val topId: Int? = mailAdditions.maxByOrNull { it.value }?.key
                        topId?.let { id ->
                            postPersonal.verifiedEnglishItemNames[id]?.takeIf { it.isNotBlank() }
                                ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId = id, marketItems = marketMap)
                        }
                    } else null

                    val goldDeltaCopper = if (preSyndicator != null && postSyndicator != null) {
                        postSyndicator.moneyCopper - preSyndicator.moneyCopper
                    } else 0L
                    val notableGoldChange = abs(goldDeltaCopper) >= 10_000L // >= 1g

                    val preJournalatorView = preJournalator?.resolveForCharacter(hero, JournalatorMilestoneScope.CHARACTER)
                    val postJournalatorView = postJournalator?.resolveForCharacter(hero, JournalatorMilestoneScope.CHARACTER)
                    val comparableJournalatorScope = preJournalatorView != null &&
                        postJournalatorView != null &&
                        preJournalatorView.scope == postJournalatorView.scope
                    val journalatorNewRecord = comparableJournalatorScope &&
                        postJournalatorView!!.biggestSingleSale != null &&
                        postJournalatorView.biggestSingleSale.copperValue > (preJournalatorView!!.biggestSingleSale?.copperValue ?: 0L)
                    val journalatorSoldDeltaCopper = if (comparableJournalatorScope) {
                        (postJournalatorView!!.totalGrossSoldCopper - preJournalatorView!!.totalGrossSoldCopper).coerceAtLeast(0L)
                    } else 0L
                    val journalatorUnitsDelta = if (comparableJournalatorScope) {
                        (postJournalatorView!!.totalUnitsSold - preJournalatorView!!.totalUnitsSold).coerceAtLeast(0L)
                    } else 0L

                    when {
                        profGain != null -> {
                            luaHeadline = "${profGain.first} ${profGain.second} → ${profGain.third}"
                            if (newRecipeIds.isNotEmpty()) {
                                luaDetail = "+${newRecipeIds.size} new recipe${if (newRecipeIds.size == 1) "" else "s"}"
                            }
                            luaReaction = "Steady hands at the workbench."
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                        newRecipeIds.isNotEmpty() -> {
                            luaHeadline = if (newRecipeIds.size == 1 && !firstNewRecipeName.isNullOrBlank()) {
                                "Learned $firstNewRecipeName"
                            } else {
                                "Learned ${newRecipeIds.size} new recipe${if (newRecipeIds.size == 1) "" else "s"}"
                            }
                            luaReaction = "New ink in the recipe book."
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                        totalNewMailQty > 0 -> {
                            luaHeadline = if (mailAdditions.size == 1 && !topMailItemName.isNullOrBlank()) {
                                "Mailbox: +$totalNewMailQty $topMailItemName"
                            } else {
                                "Mailbox: +$totalNewMailQty item${if (totalNewMailQty == 1) "" else "s"} waiting"
                            }
                            luaReaction = "Something landed in your mailbox."
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                        notableGoldChange && postSyndicator != null -> {
                            val totalGold = formatGoldCompact(postSyndicator.moneyCopper)
                            if (goldDeltaCopper > 0L) {
                                luaHeadline = "Purse +${formatGoldCompact(goldDeltaCopper)} ($totalGold total)"
                                luaReaction = "Purse sounds heavier from here."
                            } else {
                                luaHeadline = "Purse -${formatGoldCompact(-goldDeltaCopper)} ($totalGold total)"
                                luaReaction = "Spent a bit since last check."
                            }
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                        journalatorNewRecord && postJournalatorView?.biggestSingleSale != null -> {
                            val topSale = postJournalatorView.biggestSingleSale
                            luaHeadline = "New top sale: ${topSale.itemName} (${formatGoldCompact(topSale.copperValue)})"
                            luaReaction = "A new high-water mark in the ledger."
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                        journalatorSoldDeltaCopper >= 10_000L || journalatorUnitsDelta > 0L -> {
                            luaHeadline = if (journalatorSoldDeltaCopper > 0L && journalatorUnitsDelta > 0L) {
                                "Ledger +${formatGoldCompact(journalatorSoldDeltaCopper)} (+$journalatorUnitsDelta sold)"
                            } else if (journalatorSoldDeltaCopper > 0L) {
                                "Ledger +${formatGoldCompact(journalatorSoldDeltaCopper)} gross sold"
                            } else {
                                "Ledger +$journalatorUnitsDelta unit${if (journalatorUnitsDelta == 1L) "" else "s"} sold"
                            }
                            luaReaction = "The auction ledger keeps climbing."
                            luaDestKind = CampfireDestinationKind.VIEW_GOLD
                        }
                    }

                    luaBaselineSaved = luaHeadline == null && !luaFailed && (
                        (preSyndicator == null && postSyndicator != null) ||
                            (preJournalator == null && postJournalator != null) ||
                            (preProf == null && postProf != null && !preHadSyncedLuaBefore)
                        )
                }

                val nowMs = clockMillis()
                fun ageText(ts: Long): String = if (ts > 0L) formatRelativeAge(ts, nowMs) else "none saved"

                val lines = mutableListOf<String>()
                var reactionLine: String? = null
                var hasNewResult = false
                var destKind = CampfireDestinationKind.NONE
                var destSlot: GearSlot? = null
                var destRecipeId: Int? = null
                var destRecipeName: String? = null
                var destIsTransmute = false
                var destRecipeGain: Long? = null

                when {
                    arrivals.isNotEmpty() -> {
                        val first = arrivals.first()
                        val extra = if (arrivals.size > 1) " (+${arrivals.size - 1} more)" else ""
                        val scorePart = when {
                            gearEval != null && gearEval.unknownRole && gearEval.rolesDisagree ->
                                listOfNotNull(
                                    gearEval.primaryVerdict.roleLabel,
                                    gearEval.alternateVerdict?.roleLabel
                                ).joinToString(" vs ") + " differ"
                            gearEval?.primaryVerdict?.deltaPoints != null -> {
                                val pts = gearEval.primaryVerdict.deltaPoints
                                "%+.1f gear pts (%s)".format(pts, gearEval.primaryVerdict.roleLabel)
                            }
                            else -> "score unavailable"
                        }
                        val firstName = ItemDisplayResolver.displayName(
                            first,
                            goldController.marketAndNews.value.items
                        )
                        lines += "${first.slot.shortLabel} · $firstName$extra · $scorePart"
                        when {
                            levelGain != null -> lines += "Level ${levelGain.first} → ${levelGain.second}"
                            gearEval != null && (gearEval.unknownRole || gearEval.rolesDisagree) &&
                                gearEval.primaryVerdict.deltaPoints != null &&
                                gearEval.alternateVerdict?.deltaPoints != null -> {
                                lines += "%s %+.1f · %s %+.1f pts".format(
                                    gearEval.primaryVerdict.roleLabel,
                                    gearEval.primaryVerdict.deltaPoints,
                                    gearEval.alternateVerdict.roleLabel,
                                    gearEval.alternateVerdict.deltaPoints
                                )
                            }
                            luaHeadline != null -> lines += luaHeadline
                            marketFailed -> lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                        }
                        reactionLine = when (first.slot) {
                            GearSlot.FINGER1, GearSlot.FINGER2 -> "That ring is new. I notice things."
                            GearSlot.MAIN_HAND, GearSlot.OFF_HAND -> "New weight in your hand."
                            else -> "Different piece than last time."
                        }
                        hasNewResult = true
                        destKind = CampfireDestinationKind.VIEW_GEAR
                        destSlot = first.slot
                    }

                    levelGain != null -> {
                        lines += "Level ${levelGain.first} → ${levelGain.second}"
                        if (luaHeadline != null) {
                            lines += luaHeadline
                        } else if (marketFailed) {
                            lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                        }
                        reactionLine = levelGainReaction(levelGain.second - levelGain.first)
                        hasNewResult = true
                    }

                    luaHeadline != null -> {
                        lines += luaHeadline
                        if (luaDetail != null) {
                            lines += luaDetail
                        } else if (marketFailed) {
                            lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                        } else if (armoryFailed) {
                            lines += "Armory failed · saved gear ${ageText(priorGearObserved)}"
                        }
                        reactionLine = luaReaction
                        hasNewResult = true
                        destKind = luaDestKind ?: CampfireDestinationKind.VIEW_GOLD
                    }

                    armoryFailed || armoryIncomplete || marketFailed || luaFailed -> {
                        val checkedParts = buildList {
                            if (armoryChecked) add("Armory")
                            if (marketChecked) add("AH")
                            if (luaChecked) add("Lua")
                        }.joinToString(" & ")
                        when {
                            (armoryFailed || armoryIncomplete) && marketFailed -> {
                                lines += if (armoryIncomplete) {
                                    "Incomplete Armory data · AH refresh failed"
                                } else {
                                    "Refresh failed ($checkedParts)"
                                }
                                lines += "Saved gear ${ageText(priorGearObserved)} · prices ${ageText(previous.marketTime)}"
                            }
                            armoryFailed || armoryIncomplete -> {
                                lines += if (armoryIncomplete) {
                                    "Incomplete Armory response · saved gear kept (${ageText(priorGearObserved)})"
                                } else {
                                    "Armory failed · saved gear ${ageText(priorGearObserved)}"
                                }
                                if (marketChecked) {
                                    lines += when {
                                        marketSkipped -> "AH not checked again yet · prices ${ageText(nextMarketTime)}"
                                        marketBaselineSaved -> "AH checked · first price snapshot saved"
                                        else -> "AH checked · prices updated"
                                    }
                                }
                            }
                            marketFailed -> {
                                lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                                if (armoryChecked) {
                                    lines += if (armoryBaselineSaved) "Armory checked · gear baseline saved"
                                    else "Armory checked · no gear or level changes"
                                } else if (luaChecked && !luaFailed) {
                                    lines += "Lua files checked"
                                }
                            }
                            else -> {
                                lines += "Lua sync failed · saved addon data kept"
                                val note = personalStore.state.value.linkedLuaFiles
                                    .firstOrNull { !it.lastError.isNullOrBlank() }
                                    ?.let { "${it.displayName}: ${it.lastError}" }
                                if (note != null) lines += note
                            }
                        }
                    }

                    armoryBaselineSaved || marketBaselineSaved || luaBaselineSaved -> {
                        val heroNow = nextGear ?: hero
                        lines += when {
                            armoryBaselineSaved -> "Baseline saved · Lv ${heroNow.level} ${heroNow.name}"
                            luaBaselineSaved -> "Addon data baseline saved for ${heroNow.name}"
                            else -> "First price snapshot saved"
                        }
                        if (url == null && !luaBaselineSaved) {
                            lines += "Link official Armory to compare gear"
                        } else if (luaPartialErrorFile != null) {
                            lines += "$luaPartialErrorFile needs attention"
                        }
                    }

                    armoryStaleIgnored -> {
                        lines += "No changes since last sync"
                        lines += "Ignored older Armory response · newer snapshot kept"
                    }

                    url == null -> {
                        lines += "No changes since last sync"
                        if (luaPartialErrorFile != null) {
                            lines += "$luaPartialErrorFile needs attention"
                        } else if (!luaChecked) {
                            lines += "Link official Armory to compare gear"
                        }
                    }

                    else -> {
                        lines += "No changes since last sync"
                        if (luaPartialErrorFile != null) {
                            lines += "$luaPartialErrorFile needs attention"
                        }
                    }
                }

                val shownLines = lines.take(2) +
                    listOfNotNull("Guild check failed · saved roster kept".takeIf { guildFailed })

                val latestSyncNow = personalStore.state.value.syncs[key]
                if (latestSyncNow != null && nextGearObserved > 0L && latestSyncNow.gearObserved > nextGearObserved) {
                    // A newer Armory observation completed while this sync was in flight; preserve it.
                    nextGear = latestSyncNow.gear
                    nextGearObserved = latestSyncNow.gearObserved
                }

                val armoryOutcome = when {
                    !armoryChecked -> SyncSourceOutcome.NOT_ATTEMPTED
                    armoryFailed -> SyncSourceOutcome.FAILED
                    armoryIncomplete -> SyncSourceOutcome.INCOMPLETE
                    armoryStaleIgnored -> SyncSourceOutcome.STALE_IGNORED
                    armoryBaselineSaved -> SyncSourceOutcome.BASELINE_SAVED
                    arrivals.isNotEmpty() || levelGain != null -> SyncSourceOutcome.SUCCEEDED_CHANGED
                    else -> SyncSourceOutcome.SUCCEEDED_UNCHANGED
                }
                val guildOutcome = when {
                    !guildAttempted -> SyncSourceOutcome.NOT_ATTEMPTED
                    guildFailed -> SyncSourceOutcome.FAILED
                    guildChanged -> SyncSourceOutcome.SUCCEEDED_CHANGED
                    else -> SyncSourceOutcome.SUCCEEDED_UNCHANGED
                }
                val marketOutcome = when {
                    !marketChecked -> SyncSourceOutcome.NOT_ATTEMPTED
                    marketFailed -> SyncSourceOutcome.FAILED
                    marketBaselineSaved -> SyncSourceOutcome.BASELINE_SAVED
                    else -> SyncSourceOutcome.SUCCEEDED_UNCHANGED
                }
                val luaOutcome = when {
                    !luaChecked -> SyncSourceOutcome.NOT_ATTEMPTED
                    luaFailed -> SyncSourceOutcome.FAILED
                    luaBaselineSaved -> SyncSourceOutcome.BASELINE_SAVED
                    luaHeadline != null -> SyncSourceOutcome.SUCCEEDED_CHANGED
                    luaPartialErrorFile != null -> SyncSourceOutcome.INCOMPLETE
                    else -> SyncSourceOutcome.SUCCEEDED_UNCHANGED
                }

                personalStore.saveCampfireSync(
                    key,
                    CampfireSync(
                        gear = nextGear,
                        previousGear = nextPrevGear,
                        marketTime = nextMarketTime,
                        margins = nextMargins,
                        lines = shownLines,
                        checked = nowMs,
                        gearObserved = nextGearObserved,
                        marketPool = nextMarketPool,
                        scoringProfileKey = profileKey,
                        hasNewResult = hasNewResult,
                        destinationKind = destKind,
                        destinationSlot = destSlot,
                        destinationRecipeId = destRecipeId,
                        destinationRecipeName = destRecipeName,
                        destinationIsTransmute = destIsTransmute,
                        destinationRecipeGain = destRecipeGain,
                        reactionLine = reactionLine,
                        armoryOutcome = armoryOutcome,
                        guildOutcome = guildOutcome,
                        marketOutcome = marketOutcome,
                        luaOutcome = luaOutcome,
                        spec = EquipmentTenureRules.normalizeSpec(nextGear?.spec),
                        startedAt = startedAtMs
                    )
                )
                val syncedHero = nextGear ?: hero
                val syncedProfessions = personalStore.state.value.professionProfiles[syncedHero.id]?.professions
                    ?: personalStore.state.value.armoryProfileFor(syncedHero)?.professions
                        ?.map { CharacterProfessionEntry(it.name, it.skillPoints) }
                        .orEmpty()
                evaluateAndPersistCharacterKeepsakes(
                    hero = syncedHero,
                    professions = syncedProfessions,
                    previousLevel = priorGearBaseline?.level,
                    previousEquippedItems = if (armorySpecSwap) null else priorGearBaseline?.equippedItems,
                    nowMs = nowMs,
                    allowGearMilestones = !armorySpecSwap,
                    previousContext = contextBeforeSync
                )
                val canEmitQuietSyncToken = !hasNewResult &&
                    armoryOutcome != SyncSourceOutcome.FAILED &&
                    armoryOutcome != SyncSourceOutcome.INCOMPLETE &&
                    luaOutcome != SyncSourceOutcome.FAILED &&
                    (armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED || luaOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED)
                if (canEmitQuietSyncToken) {
                    val token = "$key|$nowMs|${++quietSyncTokenSeq}"
                    campfireGreetingSessionFlow.update { current ->
                        current.copy(
                            deliberateQuietSyncTokenByKey = current.deliberateQuietSyncTokenByKey + (key to token)
                        )
                    }
                }
            } finally {
                syncJobs.remove(key)
                localState.update {
                    it.copy(
                        syncingKeys = it.syncingKeys - key,
                        syncStepByKey = it.syncStepByKey - key
                    )
                }
            }
        }
        syncJobs[key] = job
    }
}

/** Milestones an import or a marked recipe can reach outside a Campfire sync. */
private val IMPORT_KEEPSAKES = setOf(HearthKeepsakeKind.FIRST_LUA_IMPORT, HearthKeepsakeKind.RECIPE_COLLECTOR_10)

internal fun levelGainReaction(levels: Int): String =
    if (levels == 1) "One level higher than last visit." else "$levels levels higher than last visit."
