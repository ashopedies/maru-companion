package com.example.ui.controllers

import com.example.data.AhLedgerMarket
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryProfilePreview
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GearChangeEvaluation
import com.example.data.GuildLedger
import com.example.data.HearthCompanion
import com.example.data.MarketFetchBundle
import com.example.data.MaruGreetingTrigger
import com.example.data.MaruRepository
import com.example.data.PersonalStore
import com.example.data.SavedArmoryProfileRecord
import com.example.data.talentFingerprintOf
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyncSourceOutcome
import com.example.data.comparisonKey
import com.example.data.formatCraftVerdictComparison
import com.example.data.isPartialEquipmentSnapshot
import com.example.data.marketPoolKey
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.SimConfig
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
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
import kotlin.math.abs

internal class CampfireController(
    private val scope: CoroutineScope,
    private val repository: MaruRepository,
    private val personalStore: PersonalStore,
    private val armoryLinkClient: ForeverArmoryLinkClient,
    private val ledger: AhLedgerMarket?,
    private val marketLoader: (suspend (WowRegion, WowRuleset, WowFaction, Boolean) -> MarketFetchBundle)?,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val uiStateProvider: () -> MaruUiState,
    private val goldController: GoldController,
    private val gearSimController: GearSimController,
    private val guildController: GuildController
) {
    val campfireGreetingSessionFlow = MutableStateFlow(CampfireGreetingSessionState())

    private var quietSyncTokenSeq: Long = 0L
    private var requestNumber: Long = 0L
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
        if (shouldPersist) {
            personalStore.recordMaruGreeting(
                lineId = pin.selection.lineId,
                ideaGroup = pin.selection.ideaGroup,
                isSilence = pin.selection.isSilence,
                epochMs = epochMs,
                countsTowardAmbientSilence = pin.selection.trigger == MaruGreetingTrigger.QUIET_AMBIENT
            )
        }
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
            val totalCount = ownedMaterials.entries.filter { it.key > 0 && it.value > 0 }.sumOf { it.value }
            val distinctCount = (ownedMaterials.filterValues { it > 0 }.keys + existingPresent).count { it > 0 }
            val existingKnown = existingProfile?.knownRecipeIds.orEmpty()
            val profProfile = CharacterProfessionProfile(
                hero.id,
                entries,
                existingKnown,
                ownedMaterials,
                existingProfile?.scannedRecipes.orEmpty(),
                existingPresent
            )
            val currentMarketItems = goldController.marketAndNews.value.items
            val bestCraft = if (currentMarketItems.isNotEmpty() && (existingKnown.isNotEmpty() || profProfile.scannedRecipes.isNotEmpty())) {
                MakeGoldEngine.evaluateCrafts(
                    hero,
                    profProfile,
                    currentMarketItems,
                    hero.region,
                    hero.ruleset,
                    nowMs = clockMillis()
                ).filter {
                    !it.isStale &&
                        !it.usesCachedFallbackPrice &&
                        it.cachedFallbackAgeLabel == null &&
                        it.isRecipeConfirmedKnown &&
                        it.markedGain != null &&
                        it.reagents.any { r -> r.ownedQty > 0 && !MakeGoldEngine.isVendorSourcedItem(r.itemId) } &&
                        profProfile.hasProfession(it.spec.profession)
                }.maxByOrNull { abs(it.markedGain ?: 0L) }
            } else null
            val gainVal = bestCraft?.markedGain
            val caption = buildString {
                if (totalCount > 0) {
                    append("$distinctCount reagent types ($totalCount items) scanned")
                } else {
                    append("$distinctCount reagent types marked present")
                }
                if (bestCraft != null && gainVal != null) {
                    append(" · ${bestCraft.spec.name}: ${formatCraftVerdictComparison(gainVal)}")
                }
            }
            allMemories += SketchbookMemoryRecord(
                id = "sketch|bank|$charKey|$bankHash",
                characterId = hero.id,
                characterKey = charKey,
                characterName = hero.name,
                wowClass = hero.wowClass,
                observedAtEpochMs = nowMs,
                kind = SketchbookMemoryKind.BANK_INSIGHT,
                headline = "${hero.name.substringBefore(' ')} updated personal vault reagents",
                caption = caption,
                recipeId = bestCraft?.spec?.finishedItemId,
                recipeName = bestCraft?.spec?.name,
                recipeGainCopper = gainVal
            )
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

    private fun evaluateAndPersistCharacterKeepsakes(
        hero: ForeverCharacter,
        professions: List<CharacterProfessionEntry>,
        previousLevel: Int? = null,
        previousEquippedItems: List<EquippedSlotItem>? = null,
        previousProfessionSkills: Map<String, Int>? = null,
        nowMs: Long = clockMillis()
    ) {
        val personal = personalStore.state.value
        val evaluated = HearthCompanion.evaluateCharacterKeepsakes(
            hero = hero,
            professions = professions,
            existingKeepsakes = personal.hearthKeepsakes,
            previousLevel = previousLevel,
            previousEquippedItems = previousEquippedItems,
            previousProfessionSkills = previousProfessionSkills,
            nowMs = nowMs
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
        val profileKey = GearScore.scoringProfileKey(
            hero = hero,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(saved)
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
                val startPersonal = personalStore.state.value
                val previous = startPersonal.syncs[key] ?: CampfireSync()
                val priorGearBaseline = previous.gear ?: startPersonal.campfire[key]?.latest
                val priorGearObserved = maxOf(
                    previous.gearObserved,
                    startPersonal.campfire[key]?.observed ?: 0L,
                    saved?.lastSuccessfulImportMs ?: 0L
                )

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
                                            observedAtEpochMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
                                        )
                                        nextGear = fresh
                                        nextGearObserved = p.fetchedAtEpochMs
                                        val nowBaseline = personalStore.state.value.characterHearthBaselines[key]
                                        if (priorGearBaseline == null) {
                                            armoryBaselineSaved = true
                                            if (nowBaseline == null) {
                                                personalStore.saveCharacterHearthBaseline(
                                                    CharacterHearthBaseline(
                                                        characterKey = key,
                                                        characterId = hero.id,
                                                        firstSeenEpochMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis(),
                                                        firstSeenLevel = fresh.level,
                                                        lastObservedLevel = fresh.level
                                                    )
                                                )
                                            }
                                            evaluateAndPersistCharacterKeepsakes(
                                                hero = fresh,
                                                professions = p.professions.map { CharacterProfessionEntry(it.name, it.skillPoints) }
                                                    .ifEmpty { personalStore.state.value.professionProfiles[hero.id]?.professions.orEmpty() },
                                                nowMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
                                            )
                                        } else {
                                            val memory = CampfireMemory(fresh, priorGearBaseline, p.fetchedAtEpochMs, p.armoryUrl)
                                            val resolved = memory.resolvedChanges()
                                            arrivals = resolved.map { it.incoming }
                                            levelGain = memory.levelGain
                                            if (resolved.isNotEmpty()) {
                                                nextPrevGear = priorGearBaseline
                                                // Evaluate the primary shown item independently so a single-item line
                                                // never attributes combined multi-slot points to one piece.
                                                gearEval = memory.evaluateSingleChange(resolved.first(), config, intent, record)
                                            }
                                            if (resolved.isNotEmpty() || memory.levelGain != null) {
                                                val (gearMems, gearKeepsakes) = HearthCompanion.recordMemoryFromGearDelta(
                                                    gearMemory = memory,
                                                    config = config,
                                                    intent = intent,
                                                    savedProfile = record,
                                                    marketItems = goldController.marketAndNews.value.items
                                                )
                                                personalStore.recordSketchbookMemories(gearMems)
                                                personalStore.recordHearthKeepsakes(gearKeepsakes)
                                            }
                                            evaluateAndPersistCharacterKeepsakes(
                                                hero = fresh,
                                                professions = p.professions.map { CharacterProfessionEntry(it.name, it.skillPoints) }
                                                    .ifEmpty { personalStore.state.value.professionProfiles[hero.id]?.professions.orEmpty() },
                                                previousLevel = priorGearBaseline.level,
                                                previousEquippedItems = priorGearBaseline.equippedItems,
                                                nowMs = p.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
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
                var flipOpp: CraftGoldOpportunity? = null

                if (marketLoader != null || ledger != null) {
                    localState.update { it.copy(syncStepByKey = it.syncStepByKey + (key to "Syncing AH…")) }
                    marketChecked = true
                    try {
                        val market = marketLoader?.invoke(hero.region, hero.ruleset, hero.faction, true)
                            ?: ledger?.load(hero.region, hero.ruleset, hero.faction, true)
                        if (market != null) {
                            goldController.recordMarketHistory(market, hero.faction)
                        }
                        val activeNow = uiStateProvider().activeCharacter
                        val activePoolMatches = activeNow == null ||
                            Triple(activeNow.region, activeNow.ruleset, activeNow.faction) == pool
                        val mergedMarketItems: Map<Int, MarketItemSnapshot> = if (market != null) {
                            val priorForPool = goldController.existingMarketItemsForPool(pool, goldController.marketAndNews.value)
                            val mergedRaw = goldController.mergeMarketItems(
                                priorForPool,
                                market.items,
                                markRetainedStale = market.refreshFailed
                            )
                            goldController.hydrateMissingQuotesWithFallbacks(
                                region = hero.region,
                                ruleset = hero.ruleset,
                                faction = hero.faction,
                                baseItems = mergedRaw
                            ).also {
                                goldController.cacheMarketItemsForPool(pool, it)
                            }
                        } else {
                            emptyMap()
                        }
                        if (market != null && ticket == requestNumber && activePoolMatches) {
                            goldController.publishSyncedMarketForPool(pool, market, mergedMarketItems)
                        }
                        if (market == null || market.refreshFailed || !market.isLiveApi || market.lastSyncedEpochMs <= 0L) {
                            marketFailed = true
                        } else if (market.lastSyncedEpochMs >= previous.marketTime) {
                            val profile = personalStore.state.value.professionProfiles[hero.id]
                            val crafts = MakeGoldEngine.evaluateCrafts(
                                nextGear ?: hero,
                                profile,
                                mergedMarketItems,
                                hero.region,
                                hero.ruleset,
                                nowMs = clockMillis()
                            ).filter {
                                profile?.hasProfession(it.spec.profession) == true &&
                                    it.isRecipeConfirmedKnown &&
                                    !it.isStale &&
                                    !it.usesCachedFallbackPrice &&
                                    it.cachedFallbackAgeLabel == null &&
                                    it.markedGain != null &&
                                    it.reagents.any { r -> r.ownedQty > 0 && !MakeGoldEngine.isVendorSourcedItem(r.itemId) }
                            }
                            val margins = crafts.associate {
                                it.comparisonKey(hero.faction) to requireNotNull(it.markedGain)
                            }
                            if (previous.marketTime == 0L) {
                                marketBaselineSaved = true
                            } else if (market.lastSyncedEpochMs > previous.marketTime && previous.marketPool == poolStr) {
                                flipOpp = crafts.filter { opp ->
                                    val old = previous.margins[opp.comparisonKey(hero.faction)] ?: return@filter false
                                    val now = requireNotNull(opp.markedGain)
                                    (old < 0L && now > 0L) || (old > 0L && now < 0L)
                                }.maxByOrNull { abs(requireNotNull(it.markedGain)) }
                            }
                            nextMarketTime = market.lastSyncedEpochMs
                            nextMarketPool = poolStr
                            nextMargins = margins
                            gearSimController.recordPostSyncAhUpgradeOffers(
                                syncHero = nextGear ?: hero,
                                config = config,
                                intent = intent,
                                marketItems = mergedMarketItems,
                                lastSyncedEpochMs = market.lastSyncedEpochMs
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        marketFailed = true
                    }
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
                                "Healing vs Solo damage differ"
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
                        if (flipOpp != null) {
                            val gain = requireNotNull(flipOpp.markedGain)
                            val verdict = formatCraftVerdictComparison(gain)
                            lines += verdict
                            destKind = CampfireDestinationKind.VIEW_CRAFT
                            destRecipeId = flipOpp.spec.finishedItemId
                            destRecipeName = flipOpp.spec.name
                            destIsTransmute = flipOpp.spec.cooldownMinutes != null
                            destRecipeGain = gain
                        } else if (marketFailed) {
                            lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                        }
                        reactionLine = "One level higher than last visit."
                        hasNewResult = true
                    }

                    flipOpp != null -> {
                        val gain = requireNotNull(flipOpp.markedGain)
                        val verdict = formatCraftVerdictComparison(gain)
                        lines += verdict
                        if (armoryFailed) {
                            lines += "Armory failed · saved gear ${ageText(priorGearObserved)}"
                        } else if (armoryIncomplete) {
                            lines += "Incomplete Armory response · previous gear kept"
                        }
                        reactionLine = "Checked the numbers twice."
                        hasNewResult = true
                        destKind = CampfireDestinationKind.VIEW_CRAFT
                        destRecipeId = flipOpp.spec.finishedItemId
                        destRecipeName = flipOpp.spec.name
                        destIsTransmute = flipOpp.spec.cooldownMinutes != null
                        destRecipeGain = gain
                    }

                    armoryFailed || armoryIncomplete || marketFailed -> {
                        val checkedParts = buildList {
                            if (armoryChecked) add("Armory")
                            if (marketChecked) add("AH")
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
                                    lines += if (marketBaselineSaved) "AH checked · first price snapshot saved"
                                    else "AH checked · no craft flips"
                                }
                            }
                            else -> {
                                lines += "AH failed · saved prices ${ageText(previous.marketTime)}"
                                if (armoryChecked) {
                                    lines += if (armoryBaselineSaved) "Armory checked · gear baseline saved"
                                    else "Armory checked · no gear or level changes"
                                }
                            }
                        }
                    }

                    armoryBaselineSaved || marketBaselineSaved -> {
                        val heroNow = nextGear ?: hero
                        lines += if (armoryBaselineSaved) {
                            "Baseline saved · Lv ${heroNow.level} ${heroNow.name}"
                        } else {
                            "First price snapshot saved"
                        }
                        if (url == null) {
                            lines += "Link official Armory to compare gear"
                        }
                    }

                    armoryStaleIgnored -> {
                        lines += "No changes since last sync"
                        lines += "Ignored older Armory response · newer snapshot kept"
                    }

                    url == null -> {
                        lines += "No changes since last sync"
                        lines += "Link official Armory to compare gear"
                    }

                    else -> {
                        lines += "No changes since last sync"
                    }
                }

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
                    flipOpp != null -> SyncSourceOutcome.SUCCEEDED_CHANGED
                    else -> SyncSourceOutcome.SUCCEEDED_UNCHANGED
                }

                personalStore.saveCampfireSync(
                    key,
                    CampfireSync(
                        gear = nextGear,
                        previousGear = nextPrevGear,
                        marketTime = nextMarketTime,
                        margins = nextMargins,
                        lines = lines.take(2),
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
                        marketOutcome = marketOutcome
                    )
                )
                if (armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED && !hasNewResult) {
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
