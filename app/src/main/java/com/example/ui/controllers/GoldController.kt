package com.example.ui.controllers

import com.example.data.AhLedgerMarket
import com.example.data.DEFAULT_MARUBRIDGE_AUTO_SYNC_THROTTLE_MS
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruBridgeAutoSyncOutcome
import com.example.data.MaruBridgeDocumentReader
import com.example.data.MaruBridgeLinkMetadata
import com.example.data.MaruBridgeLuaParser
import com.example.data.MaruBridgeParseResult
import com.example.data.MaruBridgeReadResult
import com.example.data.MaterialVerdictObservation
import com.example.data.PersonalStore
import com.example.data.SaddlebagAndNewsClient
import com.example.data.hasMaruBridgeDocumentChanged
import com.example.data.WowheadReagentLookupClient
import com.example.data.local.MarketHistoryStore
import com.example.data.local.MarketPriceObservationInput
import com.example.data.mergeScannedRecipes
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GoldPlanKind
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.PinnedGoldPlan
import com.example.domain.PriceMeasure
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.UserPreferences
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatGoldCompact
import com.example.domain.marketHistoryKey
import com.example.domain.marketHistoryLabel
import com.example.domain.professionKey
import com.example.ui.CraftJumpTarget
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.TimeUnit

internal class GoldController(
    private val scope: CoroutineScope,
    private val personalStore: PersonalStore,
    private val marketClient: SaddlebagAndNewsClient,
    private val ledger: AhLedgerMarket?,
    private val marketLoader: (suspend (WowRegion, WowRuleset, WowFaction, Boolean) -> MarketFetchBundle)?,
    private val marketHistoryStore: MarketHistoryStore,
    private val wowheadReagentLookupClient: WowheadReagentLookupClient,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val preferencesFlow: StateFlow<UserPreferences?>,
    private val uiStateProvider: () -> MaruUiState,
    private val onObserveHeroProfessionsAndBank: (ForeverCharacter, List<CharacterProfessionEntry>, Map<Int, Int>, Long) -> Unit,
    private val maruBridgeReader: MaruBridgeDocumentReader? = null,
    private val maruBridgeLuaParser: (String) -> MaruBridgeParseResult = MaruBridgeLuaParser::parse,
    private val maruBridgeAutoSyncThrottleMs: Long = DEFAULT_MARUBRIDGE_AUTO_SYNC_THROTTLE_MS
) {
    val marketAndNews = MutableStateFlow(MarketAndNewsState())
    val makeGoldFilterFlow = MutableStateFlow<Pair<Pair<String?, Set<String>>, MakeGoldFilterState>?>(null)
    val marketHistoryRevisionFlow = MutableStateFlow(0L)
    val inspectedItemHistoryFlow = MutableStateFlow<ItemPriceHistoryRecord?>(null)

    private val cachedMarketItemsByPool =
        mutableMapOf<Triple<WowRegion, WowRuleset, WowFaction>, Map<Int, MarketItemSnapshot>>()
    private val inFlightWowheadLookups = Collections.synchronizedSet(mutableSetOf<Int>())
    private var marketRequestId = 0L
    private var lastMaruBridgeSyncCheckMs: Long = 0L

    fun openQuickPriceSheet(open: Boolean) {
        localState.update { it.copy(quickPriceSheetOpen = open) }
    }

    fun inspectMarketItem(itemId: Int?) {
        localState.update { it.copy(inspectingMarketItemId = itemId) }
        if (itemId == null) {
            inspectedItemHistoryFlow.value = null
        } else {
            scope.launch {
                inspectedItemHistoryFlow.value = loadItemPriceHistory(itemId)
            }
        }
    }

    suspend fun loadItemPriceHistory(
        itemId: Int,
        region: WowRegion = uiStateProvider().region,
        ruleset: WowRuleset = uiStateProvider().ruleset,
        faction: WowFaction = uiStateProvider().faction
    ): ItemPriceHistoryRecord? {
        if (itemId <= 0) return null
        val key = marketHistoryKey(region, ruleset, faction)
        return marketHistoryStore.loadItemHistory(key, itemId, PriceMeasure.LOWEST_UNIT_BUYOUT)
    }

    suspend fun refreshInspectedItemHistoryIfOpen(
        region: WowRegion = uiStateProvider().region,
        ruleset: WowRuleset = uiStateProvider().ruleset,
        faction: WowFaction = uiStateProvider().faction
    ) {
        val openItemId = localState.value.inspectingMarketItemId ?: return
        inspectedItemHistoryFlow.value = loadItemPriceHistory(openItemId, region, ruleset, faction)
    }

    suspend fun recordMarketHistory(
        bundle: MarketFetchBundle,
        fallbackFaction: WowFaction
    ) {
        val isFresh = bundle.isFreshFeedObservation ?: bundle.isLiveApi
        if (!isFresh || bundle.refreshFailed) return
        if (bundle.diagnostics.outcome != MarketRefreshOutcome.VERIFIED_QUOTES) return
        if (bundle.diagnostics.httpStatus == 304) return

        val resolvedFaction = bundle.faction ?: fallbackFaction
        val key = marketHistoryKey(bundle.region, bundle.ruleset, resolvedFaction)
        val label = marketHistoryLabel(bundle.region, bundle.ruleset, resolvedFaction)
        val observations = bundle.items.values.mapNotNull { item ->
            if (item.provenance != QuoteProvenance.VERIFIED_UNIT_BUYOUT) return@mapNotNull null
            if (item.isStale) return@mapNotNull null
            if (item.isCarriedForward) return@mapNotNull null
            if (item.isBidOnlyListing) return@mapNotNull null
            if (item.sourceLabel.startsWith(AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX, ignoreCase = true)) {
                return@mapNotNull null
            }
            val unitCopper = item.minBuyoutCopper?.takeIf { it > 0L } ?: return@mapNotNull null
            val obsTs = item.observedAtEpochMs?.takeIf { it > 0L }
                ?: bundle.lastSyncedEpochMs.takeIf { it > 0L }
                ?: return@mapNotNull null
            if (item.observedRegion != null && item.observedRegion != bundle.region) return@mapNotNull null
            if (item.observedRuleset != null && item.observedRuleset != bundle.ruleset) return@mapNotNull null
            MarketPriceObservationInput(
                itemId = item.itemId,
                observedAtEpochMs = obsTs,
                unitPriceCopper = unitCopper,
                listedQuantity = item.quantity?.takeIf { it > 0 }
            )
        }
        if (observations.isEmpty()) return

        val snapshotKey = bundle.snapshotKey?.takeIf { it.isNotBlank() } ?: buildString {
            append("sync_")
            append(bundle.lastSyncedEpochMs)
            append('_')
            append(observations.size)
            append('_')
            append(
                observations.sortedBy { it.itemId }
                    .take(8)
                    .joinToString(",") { "${it.itemId}:${it.unitPriceCopper}" }
                    .hashCode()
            )
        }
        val retentionNowMs = maxOf(clockMillis(), observations.maxOf { it.observedAtEpochMs })
        marketHistoryStore.recordSnapshotAndPrune(
            marketKey = key,
            marketLabel = label,
            snapshotKey = snapshotKey,
            observations = observations,
            retentionNowMs = retentionNowMs,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
        )
        marketHistoryRevisionFlow.update { it + 1L }
        val openItemId = localState.value.inspectingMarketItemId
        if (openItemId != null) {
            val activeState = uiStateProvider()
            if (bundle.region == activeState.region &&
                bundle.ruleset == activeState.ruleset &&
                resolvedFaction == activeState.faction
            ) {
                inspectedItemHistoryFlow.value = marketHistoryStore.loadItemHistory(
                    marketKey = key,
                    itemId = openItemId,
                    priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
                )
            }
        }
    }

    fun goldScope(id: String?, profile: CharacterProfessionProfile?) =
        id to profile?.professions.orEmpty().map { professionKey(it.name) }.toSet()

    fun updateMakeGoldFilter(transform: (MakeGoldFilterState) -> MakeGoldFilterState) {
        val state = uiStateProvider()
        val scope = goldScope(state.activeCharacter?.id, state.activeProfessionProfile)
        makeGoldFilterFlow.update { prior ->
            scope to transform(prior?.takeIf { it.first == scope }?.second ?: MakeGoldFilterState())
        }
    }

    fun saveCharacterProfessions(
        characterId: String,
        professions: List<CharacterProfessionEntry>,
        knownRecipeIds: Set<Int>,
        ownedMaterials: Map<Int, Int>
    ) {
        val existing = personalStore.state.value.professionProfiles[characterId]
        personalStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = characterId,
                professions = professions,
                knownRecipeIds = knownRecipeIds,
                ownedMaterials = ownedMaterials,
                scannedRecipes = existing?.scannedRecipes.orEmpty()
            )
        )
        val personalNow = personalStore.state.value
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId }
            ?: personalNow.savedArmoryProfiles[characterId]?.cachedCharacter
        if (hero != null) {
            onObserveHeroProfessionsAndBank(hero, professions, ownedMaterials, clockMillis())
        }
        resolveUnknownScannedMaterials(ownedMaterials)
        localState.update { it.copy(statusMessage = "Saved professions privately on device.") }
    }

    fun importMaruBridgeLua(rawLua: String, silent: Boolean = false): Result<String> {
        val parsed = maruBridgeLuaParser(rawLua)
        if (parsed.characters.isEmpty()) {
            val msg = "No MaruBridge character data found in that .lua file."
            if (!silent) {
                localState.update { it.copy(errorBanner = msg) }
            }
            return Result.failure(IllegalArgumentException(msg))
        }
        val state = uiStateProvider()
        val cachedFallbackChars = (personalStore.state.value.savedArmoryProfiles.values +
            listOfNotNull(personalStore.state.value.savedArmoryProfile))
            .mapNotNull { it.cachedCharacter }
            .distinctBy { it.id }
        val knownCharacters = if (state.characters.isNotEmpty()) state.characters else cachedFallbackChars
        val activeHero = state.activeCharacter ?: knownCharacters.firstOrNull()
        val scan = parsed.bestMatchFor(activeHero) ?: parsed.characters.first()
        val targetHero = activeHero ?: knownCharacters.firstOrNull {
            it.name.substringBefore('-').equals(scan.name, ignoreCase = true)
        }
        if (targetHero == null) {
            val msg = "Choose or add a character in Armory before importing MaruBridge.lua."
            if (!silent) {
                localState.update { it.copy(errorBanner = msg) }
            }
            return Result.failure(IllegalStateException(msg))
        }

        val existing = personalStore.state.value.professionProfiles[targetHero.id]
        val existingProfByKey = existing?.professions.orEmpty()
            .associateBy { professionKey(it.name) }
            .toMutableMap()
        scan.professions.forEach { scannedProf ->
            val pKey = professionKey(scannedProf.name)
            val prev = existingProfByKey[pKey]
            val skill = if (scannedProf.skillLevel > 1 || prev == null) scannedProf.skillLevel else prev.skillLevel
            existingProfByKey[pKey] = CharacterProfessionEntry(scannedProf.name, skill.coerceIn(1, 300))
        }
        val mergedProfs = existingProfByKey.values.toList()
        val mergedScans = mergeScannedRecipes(existing?.scannedRecipes.orEmpty(), scan.recipesByProfession)

        val scannedUnlearnedIds = scan.recipesByProfession.values
            .flatMap { it.entries }
            .filter { !it.learned && it.craftedItemId > 0 }
            .map { it.craftedItemId }
            .toSet()
        val scannedLearnedIds = scan.knownRecipeIds
        val nextKnownIds = (existing?.knownRecipeIds.orEmpty() - scannedUnlearnedIds) + scannedLearnedIds
        val nextMaterials = if (scan.ownedMaterials.isEmpty()) {
            existing?.ownedMaterials.orEmpty()
        } else {
            existing?.ownedMaterials.orEmpty() + scan.ownedMaterials
        }

        val scannedNames = buildMap<Int, String> {
            scan.recipesByProfession.values.forEach { prof ->
                prof.entries.forEach { entry ->
                    if (entry.craftedItemId > 0 && entry.name.isNotBlank()) {
                        putIfAbsent(entry.craftedItemId, entry.name)
                    }
                    entry.reagents.forEach { reagent ->
                        if (reagent.id > 0 && reagent.name.isNotBlank()) {
                            putIfAbsent(reagent.id, reagent.name)
                        }
                    }
                }
            }
        }
        if (scannedNames.isNotEmpty()) {
            personalStore.saveVerifiedEnglishItemNames(scannedNames)
        }

        personalStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = targetHero.id,
                professions = mergedProfs,
                knownRecipeIds = nextKnownIds,
                ownedMaterials = nextMaterials,
                scannedRecipes = mergedScans
            )
        )
        onObserveHeroProfessionsAndBank(targetHero, mergedProfs, nextMaterials, clockMillis())
        resolveUnknownScannedMaterials(nextMaterials)

        val totalEntries = scan.totalRecipes
        val summary = if (scan.recipesByProfession.isEmpty()) {
            "Read MaruBridge.lua for ${scan.name} (no trade-skill recipes recorded yet)."
        } else {
            val learnedTotal = scan.recipesByProfession.values.sumOf { it.learnedCount }
            val unlearnedTotal = scan.recipesByProfession.values.sumOf { it.unlearnedCount }
            val profLabels = scan.recipesByProfession.keys.joinToString(", ")
            "Imported $totalEntries $profLabels recipes ($learnedTotal learned, $unlearnedTotal unlearned) for ${targetHero.name}."
        }
        if (!silent) {
            localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        }
        return Result.success(summary)
    }

    fun linkAndImportMaruBridgeUri(uriString: String) {
        scope.launch {
            linkAndImportMaruBridgeUriSuspend(uriString)
        }
    }

    suspend fun linkAndImportMaruBridgeUriSuspend(uriString: String): Result<String> {
        val reader = maruBridgeReader
            ?: return Result.failure(IllegalStateException("File sync reader is unavailable."))
        if (uriString.isBlank()) {
            return Result.failure(IllegalArgumentException("No file selected."))
        }
        localState.update { it.copy(isSyncingMaruBridge = true) }
        return try {
            val grantHeld = reader.takePersistableReadPermission(uriString)
            when (val read = reader.readDocument(uriString)) {
                is MaruBridgeReadResult.Success -> {
                    val snap = read.snapshot
                    val imported = importMaruBridgeLua(snap.content, silent = false)
                    if (imported.isSuccess) {
                        val nowMs = clockMillis()
                        lastMaruBridgeSyncCheckMs = nowMs
                        personalStore.saveMaruBridgeLink(
                            MaruBridgeLinkMetadata(
                                uriString = uriString,
                                displayName = snap.displayName,
                                lastModifiedEpochMs = snap.lastModifiedEpochMs,
                                lastContentSha256 = snap.contentSha256,
                                lastSyncedAtEpochMs = nowMs,
                                persistableGrantHeld = grantHeld,
                                consecutiveFailures = 0,
                                needsReselection = false
                            )
                        )
                    }
                    imported
                }
                is MaruBridgeReadResult.PermissionRevoked -> {
                    localState.update { it.copy(errorBanner = read.reason) }
                    Result.failure(SecurityException(read.reason))
                }
                is MaruBridgeReadResult.Unavailable -> {
                    localState.update { it.copy(errorBanner = read.reason) }
                    Result.failure(IllegalStateException(read.reason))
                }
            }
        } finally {
            localState.update { it.copy(isSyncingMaruBridge = false) }
        }
    }

    fun checkLinkedMaruBridgeAutoSync(force: Boolean = false) {
        scope.launch {
            checkLinkedMaruBridgeAutoSyncSuspend(force = force, silent = !force)
        }
    }

    suspend fun checkLinkedMaruBridgeAutoSyncSuspend(
        force: Boolean = false,
        silent: Boolean = !force
    ): MaruBridgeAutoSyncOutcome {
        val link = personalStore.state.value.maruBridgeLink ?: return MaruBridgeAutoSyncOutcome.NOT_LINKED
        val reader = maruBridgeReader ?: return MaruBridgeAutoSyncOutcome.NOT_LINKED
        if (localState.value.isSyncingMaruBridge) return MaruBridgeAutoSyncOutcome.IN_FLIGHT

        val nowMs = clockMillis()
        if (!force && lastMaruBridgeSyncCheckMs > 0L &&
            (nowMs - lastMaruBridgeSyncCheckMs) < maruBridgeAutoSyncThrottleMs
        ) {
            return MaruBridgeAutoSyncOutcome.THROTTLED
        }
        lastMaruBridgeSyncCheckMs = nowMs
        localState.update { it.copy(isSyncingMaruBridge = true) }

        return try {
            when (val read = reader.readDocument(link.uriString)) {
                is MaruBridgeReadResult.Success -> {
                    val snap = read.snapshot
                    if (!hasMaruBridgeDocumentChanged(link, snap)) {
                        if (link.consecutiveFailures > 0 ||
                            link.needsReselection ||
                            link.displayName != snap.displayName ||
                            (link.lastModifiedEpochMs == null && snap.lastModifiedEpochMs != null)
                        ) {
                            personalStore.saveMaruBridgeLink(
                                link.copy(
                                    displayName = snap.displayName,
                                    lastModifiedEpochMs = snap.lastModifiedEpochMs ?: link.lastModifiedEpochMs,
                                    consecutiveFailures = 0,
                                    needsReselection = false
                                )
                            )
                        }
                        if (!silent) {
                            localState.update {
                                it.copy(
                                    statusMessage = "${snap.displayName} is already up to date.",
                                    errorBanner = null
                                )
                            }
                        }
                        MaruBridgeAutoSyncOutcome.UNCHANGED
                    } else {
                        val imported = importMaruBridgeLua(snap.content, silent = silent)
                        if (imported.isSuccess) {
                            personalStore.saveMaruBridgeLink(
                                link.copy(
                                    displayName = snap.displayName,
                                    lastModifiedEpochMs = snap.lastModifiedEpochMs,
                                    lastContentSha256 = snap.contentSha256,
                                    lastSyncedAtEpochMs = clockMillis(),
                                    consecutiveFailures = 0,
                                    needsReselection = false
                                )
                            )
                            MaruBridgeAutoSyncOutcome.UPDATED
                        } else {
                            MaruBridgeAutoSyncOutcome.FAILED
                        }
                    }
                }
                is MaruBridgeReadResult.PermissionRevoked -> {
                    personalStore.saveMaruBridgeLink(
                        link.copy(
                            consecutiveFailures = link.consecutiveFailures + 1,
                            needsReselection = true
                        )
                    )
                    if (!silent) {
                        localState.update {
                            it.copy(errorBanner = "Reconnect ${link.displayName} to resume auto-sync.")
                        }
                    }
                    MaruBridgeAutoSyncOutcome.FAILED
                }
                is MaruBridgeReadResult.Unavailable -> {
                    val nextFailures = link.consecutiveFailures + 1
                    val shouldReselect = link.needsReselection ||
                        nextFailures >= MaruBridgeLinkMetadata.FAILURE_THRESHOLD_FOR_RESELECTION
                    personalStore.saveMaruBridgeLink(
                        link.copy(
                            consecutiveFailures = nextFailures,
                            needsReselection = shouldReselect
                        )
                    )
                    if (!silent) {
                        localState.update { it.copy(errorBanner = read.reason) }
                    }
                    MaruBridgeAutoSyncOutcome.FAILED
                }
            }
        } finally {
            localState.update { it.copy(isSyncingMaruBridge = false) }
        }
    }

    fun resolveUnknownScannedMaterials(ownedMaterials: Map<Int, Int>) {
        val knownLookups = personalStore.state.value.wowheadReagentLookups
        val unknownIds = ownedMaterials
            .asSequence()
            .filter { (itemId, qty) ->
                itemId > 0 &&
                    qty > 0 &&
                    MakeGoldEngine.recipesForReagent(itemId).isEmpty() &&
                    itemId !in knownLookups
            }
            .map { it.key }
            .toList()
        if (unknownIds.isEmpty()) return

        unknownIds.forEach { itemId ->
            if (!inFlightWowheadLookups.add(itemId)) return@forEach
            scope.launch(Dispatchers.IO) {
                try {
                    val entry = wowheadReagentLookupClient.fetchTooltip(itemId)
                    if (entry != null) {
                        personalStore.saveWowheadReagentLookups(mapOf(itemId to entry))
                        val itemName = entry.itemName
                        if (!itemName.isNullOrBlank()) {
                            personalStore.saveVerifiedEnglishItemNames(mapOf(itemId to itemName))
                        }
                    }
                } finally {
                    inFlightWowheadLookups.remove(itemId)
                }
            }
        }
    }

    fun setRecipeKnown(
        characterId: String,
        recipeFinishedItemId: Int,
        known: Boolean
    ) {
        if (characterId.isBlank() || recipeFinishedItemId <= 0) return
        val existing = personalStore.state.value.professionProfiles[characterId]
        val nextKnown = if (known) {
            existing?.knownRecipeIds.orEmpty() + recipeFinishedItemId
        } else {
            existing?.knownRecipeIds.orEmpty() - recipeFinishedItemId
        }
        personalStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = characterId,
                professions = existing?.professions.orEmpty(),
                knownRecipeIds = nextKnown,
                ownedMaterials = existing?.ownedMaterials.orEmpty(),
                scannedRecipes = existing?.scannedRecipes.orEmpty()
            )
        )
    }

    fun recordMaterialVerdicts(observations: Map<String, MaterialVerdictObservation>) {
        if (observations.isEmpty()) return
        personalStore.recordMaterialVerdictObservations(observations)
    }

    fun pinFarmOpportunity(opp: FarmGoldOpportunity) {
        val char = uiStateProvider().activeCharacter
        val planId = "${char?.id.orEmpty()}_farm_${opp.spec.farmId}_${opp.region.code}_${opp.ruleset.apiName}"
        val dropText = MakeGoldEngine.formatDropChanceSummary(opp.dropObservation)
        val summary = "${opp.dropObservation.sourceName} · $dropText · ${opp.priceStatusLabel}"
        personalStore.pinGoldPlan(
            PinnedGoldPlan(
                id = planId,
                characterId = char?.id,
                characterName = char?.name ?: "Any Hero",
                kind = GoldPlanKind.FARM,
                title = opp.spec.primaryItemName,
                subtitle = "${opp.dropObservation.sourceName} · ${opp.dropObservation.zone}",
                targetItemId = opp.spec.primaryItemId,
                region = opp.region,
                ruleset = opp.ruleset,
                summaryLine = summary,
                calculationBreakdown = opp.calculationSummary,
                sourceLabel = "${opp.dropObservation.sourceReferenceName} · ${opp.sourceLabel}",
                observedAtEpochMs = opp.observedAtEpochMs,
                pinnedAtEpochMs = clockMillis()
            )
        )
        localState.update { it.copy(statusMessage = "Pinned ${opp.spec.primaryItemName} for offline use.") }
    }

    fun pinCraftOpportunity(opp: CraftGoldOpportunity) {
        val char = uiStateProvider().activeCharacter
        val planId = "${char?.id.orEmpty()}_craft_${opp.spec.finishedItemId}_${opp.region.code}_${opp.ruleset.apiName}"
        val summary = if (opp.estimatedEconomicMarginCopper != null && opp.cashOutlayNowCopper != null) {
            "Margin ${if (opp.estimatedEconomicMarginCopper >= 0) "+" else ""}${formatGoldCompact(opp.estimatedEconomicMarginCopper)} · Cash ${formatGoldCompact(opp.cashOutlayNowCopper)}"
        } else {
            opp.pricingStatusNote ?: opp.readinessReason
        }
        personalStore.pinGoldPlan(
            PinnedGoldPlan(
                id = planId,
                characterId = char?.id,
                characterName = char?.name ?: "Any Hero",
                kind = GoldPlanKind.CRAFT,
                title = opp.spec.name,
                subtitle = opp.spec.profession,
                targetItemId = opp.spec.finishedItemId,
                region = opp.region,
                ruleset = opp.ruleset,
                summaryLine = summary,
                calculationBreakdown = opp.calculationSummary,
                sourceLabel = opp.sourceLabel,
                observedAtEpochMs = opp.observedAtEpochMs,
                pinnedAtEpochMs = clockMillis()
            )
        )
        localState.update { it.copy(statusMessage = "Pinned ${opp.spec.name} for offline use.") }
    }

    fun unpinGoldPlan(planId: String) {
        personalStore.unpinGoldPlan(planId)
        localState.update { it.copy(statusMessage = "Removed pinned plan.") }
    }

    fun openCraftFromCampfire(recipeId: Int, recipeName: String, isTransmute: Boolean) {
        updateMakeGoldFilter {
            it.copy(
                segment = MakeGoldSegment.CRAFT,
                searchQuery = recipeName,
                expandedOpportunityId = "craft_$recipeId"
            )
        }
        localState.update {
            it.copy(
                selectedTab = MaruTab.MAKE_GOLD,
                pendingCraftJump = CraftJumpTarget(
                    recipeId = recipeId,
                    recipeName = recipeName,
                    isTransmute = isTransmute,
                    nonce = clockMillis()
                )
            )
        }
    }

    fun setLevelingProfession(characterId: String, name: String, enabled: Boolean) {
        val personal = personalStore.state.value
        val current = personal.levelingSelections[characterId] ?: personal.professionProfiles[characterId]?.professions
            .orEmpty().map { professionKey(it.name) }.toSet()
        val key = professionKey(name)
        personalStore.setLevelingSelection(characterId, if (enabled) current + key else current - key)
    }

    fun selectProfessionAndRange(profession: String, fromSkill: Int, toSkill: Int) {
        val safeFrom = fromSkill.coerceIn(1, 290)
        val safeTo = toSkill.coerceIn(safeFrom + 10, 300)
        localState.update {
            it.copy(
                selectedProfession = profession,
                profFromSkill = safeFrom,
                profToSkill = safeTo
            )
        }
    }

    fun existingMarketItemsForPool(
        pool: Triple<WowRegion, WowRuleset, WowFaction>,
        current: MarketAndNewsState
    ): Map<Int, MarketItemSnapshot> {
        val fromPoolCache = cachedMarketItemsByPool[pool].orEmpty()
        return if (current.pool == pool) mergeMarketItems(fromPoolCache, current.items) else fromPoolCache
    }

    fun cacheMarketItemsForPool(
        pool: Triple<WowRegion, WowRuleset, WowFaction>,
        items: Map<Int, MarketItemSnapshot>
    ) {
        cachedMarketItemsByPool[pool] = items
    }

    fun publishSyncedMarketForPool(
        pool: Triple<WowRegion, WowRuleset, WowFaction>,
        market: MarketFetchBundle,
        mergedMarketItems: Map<Int, MarketItemSnapshot>
    ) {
        marketAndNews.update { old ->
            val samePool = old.pool == pool
            val mergedItems = mergeMarketItems(
                existingMarketItemsForPool(pool, old),
                mergedMarketItems,
                markRetainedStale = market.refreshFailed
            ).also { cachedMarketItemsByPool[pool] = it }
            val mergedSyncedMs = when {
                !samePool -> market.lastSyncedEpochMs
                market.lastSyncedEpochMs > 0L -> maxOf(old.lastSyncedMs, market.lastSyncedEpochMs)
                else -> old.lastSyncedMs
            }
            val mergedIsLive = if (samePool) {
                market.isLiveApi || (old.isLiveApi && mergedItems.values.any { it.hasObservedQuote && !it.isStale && !it.isCarriedForward })
            } else {
                market.isLiveApi
            }
            old.copy(
                pool = pool,
                items = mergedItems,
                sourceSummary = market.sourceSummary,
                lastSyncedMs = mergedSyncedMs,
                isLiveApi = mergedIsLive,
                isRefreshing = false,
                diagnostics = market.diagnostics
            )
        }
    }

    fun onCharacterMarketChanged(selected: ForeverCharacter) {
        ++marketRequestId
        val newPool = Triple(selected.region, selected.ruleset, selected.faction)
        val cachedItems = cachedMarketItemsByPool[newPool]
        marketAndNews.update { old ->
            if (cachedItems != null) {
                MarketAndNewsState(
                    pool = newPool,
                    items = cachedItems,
                    sourceSummary = "${selected.region.code} ${selected.ruleset.apiName} · ${selected.faction.label} · cached",
                    lastSyncedMs = cachedItems.values.mapNotNull { it.observedAtEpochMs }.maxOrNull() ?: 0L,
                    isLiveApi = cachedItems.values.any { it.hasObservedQuote && !it.isStale && !it.isCarriedForward },
                    isRefreshing = false
                )
            } else if (old.isRefreshing) {
                old.copy(isRefreshing = false)
            } else {
                old
            }
        }
    }

    fun mergeMarketItems(
        existing: Map<Int, MarketItemSnapshot>,
        incoming: Map<Int, MarketItemSnapshot>,
        markRetainedStale: Boolean = false
    ): Map<Int, MarketItemSnapshot> {
        if (existing.isEmpty()) return incoming
        if (incoming.isEmpty()) {
            return if (markRetainedStale) {
                existing.mapValues { (_, snap) -> if (snap.hasObservedQuote) snap.copy(isStale = true) else snap }
            } else {
                existing
            }
        }
        val merged = if (markRetainedStale) {
            existing.mapValuesTo(LinkedHashMap(existing.size)) { (_, snap) ->
                if (snap.hasObservedQuote) snap.copy(isStale = true) else snap
            }
        } else {
            existing.toMutableMap()
        }
        for ((id, fresh) in incoming) {
            val prior = existing[id]
            val incomingExplicitlyNoBuyout = !fresh.hasObservedQuote && (
                fresh.isBidOnlyListing ||
                    fresh.sourceLabel.startsWith(AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX, ignoreCase = true) ||
                    ((fresh.observedAtEpochMs ?: 0L) > (prior?.observedAtEpochMs ?: 0L))
                )
            merged[id] = when {
                markRetainedStale -> when {
                    fresh.hasObservedQuote -> fresh
                    prior != null && prior.hasObservedQuote -> prior.copy(
                        isStale = true,
                        isCarriedForward = true,
                        bidCopper = fresh.bidCopper ?: prior.bidCopper
                    )
                    else -> fresh
                }
                !fresh.hasObservedQuote && prior != null && prior.hasObservedQuote -> {
                    if (incomingExplicitlyNoBuyout) {
                        val ageLabel = MakeGoldEngine.formatLastSeenAge(prior.observedAtEpochMs, clockMillis())
                        prior.copy(
                            isStale = true,
                            isCarriedForward = true,
                            bidCopper = fresh.bidCopper ?: prior.bidCopper,
                            sourceLabel = if (fresh.isBidOnlyListing) {
                                "Cached buyout ($ageLabel) · bid only now"
                            } else {
                                "Cached · $ageLabel"
                            }
                        )
                    } else {
                        prior
                    }
                }
                prior != null &&
                    prior.hasObservedQuote &&
                    !prior.isStale &&
                    !prior.isCarriedForward &&
                    (fresh.isStale || fresh.isCarriedForward) &&
                    fresh.bidCopper == null &&
                    !fresh.isBidOnlyListing &&
                    (prior.observedAtEpochMs ?: 0L) > (fresh.observedAtEpochMs ?: 0L) -> prior
                fresh.hasObservedQuote -> fresh
                else -> fresh
            }
        }
        return merged
    }

    suspend fun hydrateMissingQuotesWithFallbacks(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        baseItems: Map<Int, MarketItemSnapshot>
    ): Map<Int, MarketItemSnapshot> {
        val working = baseItems.toMutableMap()
        val nowMs = clockMillis()

        // Zero-secret fallback: prefer the most recent verified local observation in
        // MarketHistoryStore (up to 7 days old) whenever an item is missing a live spot buyout
        // or only has an AHledger rolling average (0 active listings).
        val minCachedTs = (nowMs - MakeGoldEngine.CACHED_FALLBACK_MAX_AGE_MS).coerceAtLeast(1L)
        val recentCached = runCatching {
            marketHistoryStore.loadRecentLatestQuotes(
                marketKey = marketHistoryKey(region, ruleset, faction),
                minObservedAtEpochMs = minCachedTs,
                priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
            )
        }.getOrDefault(emptyMap())

        if (recentCached.isNotEmpty()) {
            val trackedById = ForeverCatalog.trackedMarketItems.associateBy { it.itemId }
            val craftOutputNames = MakeGoldEngine.craftSpecs().associate { it.finishedItemId to it.name }
            for ((itemId, cached) in recentCached) {
                val current = working[itemId]
                val hasFreshCurrent = current != null && current.hasObservedQuote && !current.isStale && !current.isCarriedForward
                if (hasFreshCurrent) continue
                val isRollingAverage = current?.sourceLabel?.startsWith(
                    AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX
                ) == true
                if (!isRollingAverage &&
                    current != null &&
                    current.hasObservedQuote &&
                    (current.observedAtEpochMs ?: 0L) >= cached.observedAtEpochMs
                ) {
                    continue
                }
                val catalog = trackedById[itemId]
                val name = current?.name
                    ?: catalog?.name
                    ?: craftOutputNames[itemId]
                    ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId)
                    ?: "Item #$itemId"
                val category = current?.category ?: catalog?.category ?: "Trade Goods"
                val rarity = current?.rarity ?: catalog?.rarity ?: ItemRarity.COMMON
                val isOlderThanDay = (nowMs - cached.observedAtEpochMs) > TimeUnit.DAYS.toMillis(1)
                val currentIsBidOnly = current?.isBidOnlyListing == true
                val ageLabel = MakeGoldEngine.formatLastSeenAge(cached.observedAtEpochMs, nowMs)
                val empty = ProactiveSynthesizer.unobservedMarketItem(
                    itemId,
                    name,
                    category,
                    rarity,
                    region,
                    ruleset,
                    isOlderThanDay || currentIsBidOnly || isRollingAverage
                )
                working[itemId] = empty.copy(
                    minBuyoutCopper = cached.unitPriceCopper,
                    marketAvg7dCopper = current?.marketAvg7dCopper,
                    quantity = cached.listedQuantity ?: current?.quantity,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedAtEpochMs = cached.observedAtEpochMs,
                    observedRegion = region,
                    observedRuleset = ruleset,
                    isStale = isOlderThanDay || currentIsBidOnly || isRollingAverage,
                    isCarriedForward = true,
                    sourceLabel = if (currentIsBidOnly) {
                        "Cached buyout ($ageLabel) · bid only now"
                    } else {
                        "Cached · $ageLabel"
                    },
                    bidCopper = current?.bidCopper
                )
            }
        }
        return working
    }

    fun refreshMarketAndNews(
        region: WowRegion = uiStateProvider().region,
        ruleset: WowRuleset = uiStateProvider().ruleset,
        faction: WowFaction = uiStateProvider().faction
    ) {
        val pool = Triple(region, ruleset, faction)
        val currentMarket = marketAndNews.value
        if (currentMarket.isRefreshing && currentMarket.pool == pool) return
        val hasAnySavedArmory = personalStore.state.value.savedArmoryProfiles.values.any { it.cachedCharacter != null } ||
            personalStore.state.value.savedArmoryProfile?.cachedCharacter != null
        if (ledger != null && preferencesFlow.value == null && !hasAnySavedArmory) {
            localState.update { it.copy(statusMessage = "Choose your character or save your market in Armory first.") }
            return
        }
        val ticket = ++marketRequestId
        fun publish(
            bundle: MarketFetchBundle,
            itemsOverride: Map<Int, MarketItemSnapshot> = bundle.items,
            refreshing: Boolean
        ) {
            if (ticket != marketRequestId) return
            marketAndNews.update { old ->
                val samePool = old.pool == pool
                val mergedItems = mergeMarketItems(
                    existingMarketItemsForPool(pool, old),
                    itemsOverride,
                    markRetainedStale = bundle.refreshFailed
                ).also { cachedMarketItemsByPool[pool] = it }
                val mergedSyncedMs = when {
                    !samePool -> bundle.lastSyncedEpochMs
                    bundle.lastSyncedEpochMs > 0L -> maxOf(old.lastSyncedMs, bundle.lastSyncedEpochMs)
                    else -> old.lastSyncedMs
                }
                val hasLiveNonCachedQuote = mergedItems.values.any {
                    it.hasObservedQuote && !it.isStale && !it.isCarriedForward
                }
                val mergedIsLive = if (samePool) {
                    bundle.isLiveApi || (old.isLiveApi && hasLiveNonCachedQuote)
                } else {
                    bundle.isLiveApi || hasLiveNonCachedQuote
                }
                old.copy(
                    pool = pool,
                    items = mergedItems,
                    sourceSummary = bundle.sourceSummary,
                    lastSyncedMs = mergedSyncedMs,
                    isLiveApi = mergedIsLive,
                    isRefreshing = refreshing,
                    diagnostics = bundle.diagnostics
                )
            }
        }
        scope.launch {
            marketAndNews.update { old ->
                if (old.pool == pool) old.copy(isRefreshing = true)
                else MarketAndNewsState(pool = pool, isRefreshing = true)
            }
            try {
                if (marketLoader != null) {
                    val bundle = marketLoader.invoke(region, ruleset, faction, true)
                    recordMarketHistory(bundle, faction)
                    val merged = mergeMarketItems(existingMarketItemsForPool(pool, marketAndNews.value), bundle.items, markRetainedStale = bundle.refreshFailed)
                    val hydrated = hydrateMissingQuotesWithFallbacks(region, ruleset, faction, merged)
                    publish(bundle, hydrated, false)
                } else if (ledger != null) {
                    val cachedBundle = ledger.load(region, ruleset, faction, false)
                    publish(cachedBundle, cachedBundle.items, true)
                    if (ticket == marketRequestId) {
                        val fresh = ledger.load(region, ruleset, faction, true)
                        recordMarketHistory(fresh, faction)
                        val merged = mergeMarketItems(existingMarketItemsForPool(pool, marketAndNews.value), fresh.items, markRetainedStale = fresh.refreshFailed)
                        val hydrated = hydrateMissingQuotesWithFallbacks(region, ruleset, faction, merged)
                        publish(fresh, hydrated, false)
                    }
                } else {
                    val bundle = marketClient.fetchMarketSnapshot(region, ruleset)
                    recordMarketHistory(bundle, faction)
                    val merged = mergeMarketItems(existingMarketItemsForPool(pool, marketAndNews.value), bundle.items, markRetainedStale = bundle.refreshFailed)
                    val hydrated = hydrateMissingQuotesWithFallbacks(region, ruleset, faction, merged)
                    publish(bundle, hydrated, false)
                }
            } finally {
                if (ticket == marketRequestId && marketAndNews.value.isRefreshing) {
                    marketAndNews.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }
}
