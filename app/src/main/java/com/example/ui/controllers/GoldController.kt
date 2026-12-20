package com.example.ui.controllers

import android.net.Uri
import com.example.data.AhLedgerMarket
import com.example.data.AuctionatorItemMeta
import com.example.data.AuctionatorParseResult
import com.example.data.AuctionatorPriceMerge
import com.example.data.JournalatorStatisticsParseResult
import com.example.data.LinkedLuaFile
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshOutcome
import com.example.data.MaterialVerdictObservation
import com.example.data.PersonalStore
import com.example.data.PoiseLuaParser
import com.example.data.PoiseParseResult
import com.example.data.PoiseProfileSnapshot
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesFormat
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.SavedVariablesReadResult
import com.example.data.SyndicatorCharacterSnapshot
import com.example.data.SyndicatorLuaParser
import com.example.data.SyndicatorParseResult
import com.example.data.TrainerSpellsLuaParser
import com.example.data.TrainerSpellsParseResult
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
import com.example.domain.MarketAlertEngine
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.PinnedGoldPlan
import com.example.domain.PriceHistoryPeriod
import com.example.domain.PriceMeasure
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.UserPreferences
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemRecord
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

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
    private val savedVariablesReader: SavedVariablesDocumentReader? = null
) {
    val marketAndNews = MutableStateFlow(MarketAndNewsState())
    val hasSavedVariablesReader: Boolean
        get() = savedVariablesReader != null
    val makeGoldFilterFlow = MutableStateFlow<Pair<Pair<String?, Set<String>>, MakeGoldFilterState>?>(null)
    val marketHistoryRevisionFlow = MutableStateFlow(0L)
    val inspectedItemHistoryFlow = MutableStateFlow<ItemPriceHistoryRecord?>(null)
    val marketHistoryWindowFlow =
        MutableStateFlow<Pair<String, Map<Int, ItemPriceHistoryRecord>>>("" to emptyMap())

    private val cachedMarketItemsByPool =
        mutableMapOf<Triple<WowRegion, WowRuleset, WowFaction>, Map<Int, MarketItemSnapshot>>()
    private val inFlightWowheadLookups = Collections.synchronizedSet(mutableSetOf<Int>())
    private var marketRequestId = 0L
    private val inspectedHistoryRequestId = AtomicLong(0L)
    @Volatile
    private var inspectedHistoryJob: Job? = null
    @Volatile
    private var activeInspectedMarketKey: String? = null
    private val marketHistoryWindowRequestId = AtomicLong(0L)
    @Volatile
    private var marketHistoryWindowJob: Job? = null
    @Volatile
    private var activeMarketHistoryWindowKey: String? = null

    fun openQuickPriceSheet(open: Boolean) {
        localState.update { it.copy(quickPriceSheetOpen = open) }
    }

    private fun publishInspectedItemHistoryIfCurrent(
        ticket: Long,
        itemId: Int,
        expectedMarketKey: String,
        record: ItemPriceHistoryRecord?
    ) {
        if (ticket != inspectedHistoryRequestId.get()) return
        if (localState.value.inspectingMarketItemId != itemId) return
        val currentMarketKey = activeInspectedMarketKey
            ?: uiStateProvider().let { marketHistoryKey(it.region, it.ruleset, it.faction) }
        if (currentMarketKey != expectedMarketKey) return
        if (record != null && (record.itemId != itemId || record.marketKey != expectedMarketKey)) return
        inspectedItemHistoryFlow.value = record
    }

    fun inspectMarketItem(itemId: Int?) {
        val ticket = inspectedHistoryRequestId.incrementAndGet()
        inspectedHistoryJob?.cancel()
        inspectedHistoryJob = null
        localState.update { it.copy(inspectingMarketItemId = itemId) }
        if (itemId == null) {
            activeInspectedMarketKey = null
            inspectedItemHistoryFlow.value = null
            return
        }
        val state = uiStateProvider()
        val targetMarketKey = marketHistoryKey(state.region, state.ruleset, state.faction)
        activeInspectedMarketKey = targetMarketKey
        val existing = inspectedItemHistoryFlow.value
        if (existing != null && (existing.itemId != itemId || existing.marketKey != targetMarketKey)) {
            inspectedItemHistoryFlow.value = null
        }
        inspectedHistoryJob = scope.launch {
            val loaded = loadItemPriceHistory(itemId, state.region, state.ruleset, state.faction)
            publishInspectedItemHistoryIfCurrent(
                ticket = ticket,
                itemId = itemId,
                expectedMarketKey = targetMarketKey,
                record = loaded
            )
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
        val ticket = inspectedHistoryRequestId.incrementAndGet()
        inspectedHistoryJob?.cancel()
        inspectedHistoryJob = null
        val openItemId = localState.value.inspectingMarketItemId
        if (openItemId == null) {
            activeInspectedMarketKey = null
            inspectedItemHistoryFlow.value = null
            return
        }
        val targetMarketKey = marketHistoryKey(region, ruleset, faction)
        activeInspectedMarketKey = targetMarketKey
        val existing = inspectedItemHistoryFlow.value
        if (existing != null && (existing.itemId != openItemId || existing.marketKey != targetMarketKey)) {
            inspectedItemHistoryFlow.value = null
        }
        val loaded = loadItemPriceHistory(openItemId, region, ruleset, faction)
        publishInspectedItemHistoryIfCurrent(
            ticket = ticket,
            itemId = openItemId,
            expectedMarketKey = targetMarketKey,
            record = loaded
        )
    }

    private fun publishMarketHistoryWindowIfCurrent(
        ticket: Long,
        expectedMarketKey: String,
        histories: Map<Int, ItemPriceHistoryRecord>
    ) {
        if (ticket != marketHistoryWindowRequestId.get()) return
        val currentMarketKey = activeMarketHistoryWindowKey
            ?: uiStateProvider().let { marketHistoryKey(it.region, it.ruleset, it.faction) }
        if (currentMarketKey != expectedMarketKey) return
        marketHistoryWindowFlow.value = expectedMarketKey to histories
    }

    fun onMarketPoolChanged(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction
    ) {
        val newMarketKey = marketHistoryKey(region, ruleset, faction)
        marketHistoryWindowRequestId.incrementAndGet()
        marketHistoryWindowJob?.cancel()
        marketHistoryWindowJob = null
        activeMarketHistoryWindowKey = newMarketKey
        if (marketHistoryWindowFlow.value.first != newMarketKey) {
            marketHistoryWindowFlow.value = "" to emptyMap()
        }
    }

    suspend fun refreshMarketHistoryWindow(
        region: WowRegion = uiStateProvider().region,
        ruleset: WowRuleset = uiStateProvider().ruleset,
        faction: WowFaction = uiStateProvider().faction
    ) {
        val key = marketHistoryKey(region, ruleset, faction)
        val ticket = marketHistoryWindowRequestId.incrementAndGet()
        marketHistoryWindowJob?.cancel()
        marketHistoryWindowJob = null
        activeMarketHistoryWindowKey = key
        loadAndPublishMarketHistoryWindow(ticket = ticket, key = key)
    }

    private suspend fun loadAndPublishMarketHistoryWindow(
        ticket: Long,
        key: String
    ) {
        val minObservedMs = (clockMillis() - PriceHistoryPeriod.ONE_WEEK.windowMs).coerceAtLeast(1L)
        val loaded = try {
            marketHistoryStore.loadMarketHistories(
                marketKey = key,
                minObservedAtEpochMs = minObservedMs,
                priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }
        if (loaded == null) {
            if (ticket == marketHistoryWindowRequestId.get()) {
                val currentMarketKey = activeMarketHistoryWindowKey
                    ?: uiStateProvider().let { marketHistoryKey(it.region, it.ruleset, it.faction) }
                if (currentMarketKey == key && marketHistoryWindowFlow.value.first != key) {
                    publishMarketHistoryWindowIfCurrent(ticket, key, emptyMap())
                }
            }
            return
        }
        publishMarketHistoryWindowIfCurrent(ticket, key, loaded)
        val pool = marketAndNews.value.pool
        if (pool != null &&
            ticket == marketHistoryWindowRequestId.get() &&
            marketHistoryKey(pool.first, pool.second, pool.third) == key
        ) {
            backfillMissingWatchBaselines(marketAndNews.value.items, loaded)
        }
    }

    fun setMarketAlertSensitivity(sensitivity: MarketAlertSensitivity) {
        personalStore.updateMarketRadar { current ->
            current.copy(sensitivity = sensitivity)
        }
    }

    fun toggleWatchItem(
        itemId: Int,
        itemName: String? = null,
        sourceKind: WatchSourceKind = WatchSourceKind.MARKET,
        sourceNote: String? = null
    ) {
        if (itemId <= 0) return
        val existing = personalStore.state.value.watchedItems.firstOrNull { it.itemId == itemId }
        if (existing != null) {
            personalStore.removeWatchedItem(itemId)
            localState.update { it.copy(statusMessage = "Stopped watching ${existing.itemName}.") }
            return
        }
        val state = uiStateProvider()
        val marketItem = state.marketItems[itemId] ?: marketAndNews.value.items[itemId]
        val resolvedName = itemName?.trim()?.takeIf { it.isNotBlank() }
            ?: marketItem?.name?.takeIf { it.isNotBlank() }
            ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId)
            ?: "Item #$itemId"
        val baselineCopper = resolveWatchBaselineCopper(itemId, marketItem)
        val record = WatchedItemRecord(
            itemId = itemId,
            itemName = resolvedName,
            baselineBuyoutCopper = baselineCopper,
            watchedAtEpochMs = clockMillis(),
            sourceKind = sourceKind,
            sourceNote = sourceNote?.trim()?.takeIf { it.isNotBlank() }
        )
        personalStore.saveWatchedItem(record)
        val baselineMsg = baselineCopper?.let { " (baseline ${formatGoldCompact(it)})" }.orEmpty()
        localState.update { it.copy(statusMessage = "Watching $resolvedName$baselineMsg.") }
    }

    private fun resolveWatchBaselineCopper(
        itemId: Int,
        marketItem: MarketItemSnapshot?
    ): Long? {
        // 1. Live or observed unit buyout at the moment of watching
        marketItem?.takeIf { it.hasObservedQuote && !it.isBidOnlyListing }
            ?.minBuyoutCopper
            ?.takeIf { it > 0L }
            ?.let { return it }
        // 2. 7-day rolling median from local history store if loaded
        val state = uiStateProvider()
        val key = marketHistoryKey(state.region, state.ruleset, state.faction)
        val (loadedKey, loadedHistory) = marketHistoryWindowFlow.value
        if (loadedKey == key) {
            val nowMs = clockMillis()
            val minMs = (nowMs - PriceHistoryPeriod.ONE_WEEK.windowMs).coerceAtLeast(0L)
            val samples = loadedHistory[itemId]?.observations
                ?.asSequence()
                ?.filter { it.observedAtEpochMs in minMs..nowMs && it.unitPriceCopper > 0L }
                ?.map { it.unitPriceCopper }
                ?.sorted()
                ?.toList()
                .orEmpty()
            if (samples.isNotEmpty()) {
                return MarketAlertEngine.medianCopper(samples).takeIf { it > 0L }
            }
        }
        // 3. 7-day market average fallback if present on snapshot
        return marketItem?.marketAvg7dCopper?.takeIf { it > 0L }
    }

    fun backfillMissingWatchBaselines(
        marketItems: Map<Int, MarketItemSnapshot>,
        historyByItemId: Map<Int, ItemPriceHistoryRecord> = emptyMap()
    ) {
        if (marketItems.isEmpty()) return
        val watched = personalStore.state.value.watchedItems
        if (watched.none { it.baselineBuyoutCopper == null || it.baselineBuyoutCopper <= 0L }) return
        val nowMs = clockMillis()
        var anyUpdated = false
        val updated = watched.map { rec ->
            if (rec.baselineBuyoutCopper != null && rec.baselineBuyoutCopper > 0L) {
                rec
            } else {
                val hasPriorHistory = historyByItemId[rec.itemId]?.observations?.any {
                    it.unitPriceCopper > 0L && it.observedAtEpochMs < nowMs
                } == true
                if (hasPriorHistory) {
                    rec
                } else {
                    val snap = marketItems[rec.itemId]
                    val resolved = snap?.takeIf { it.hasObservedQuote && !it.isBidOnlyListing }
                        ?.minBuyoutCopper
                        ?.takeIf { it > 0L }
                        ?: snap?.marketAvg7dCopper?.takeIf { it > 0L }
                    if (resolved != null) {
                        anyUpdated = true
                        rec.copy(baselineBuyoutCopper = resolved)
                    } else {
                        rec
                    }
                }
            }
        }
        if (anyUpdated) {
            personalStore.updateWatchedItems { updated }
        }
    }

    fun togglePinnedMarketAlertItem(itemId: Int) {
        toggleWatchItem(itemId = itemId, sourceKind = WatchSourceKind.MARKET)
    }

    fun snoozeMarketAlertItem(
        itemId: Int,
        durationMs: Long = MarketAlertEngine.DEFAULT_SNOOZE_DURATION_MS
    ) {
        if (itemId <= 0 || durationMs <= 0L) return
        val nowMs = clockMillis()
        val untilMs = nowMs + durationMs
        personalStore.updateMarketRadar { current ->
            val pruned = current.pruneExpiredSnoozes(nowMs)
            pruned.copy(snoozedUntilByItemId = pruned.snoozedUntilByItemId + (itemId to untilMs))
        }
    }

    fun clearMarketAlertSnoozes() {
        personalStore.updateMarketRadar { current ->
            if (current.snoozedUntilByItemId.isEmpty()) current
            else current.copy(snoozedUntilByItemId = emptyMap())
        }
    }

    fun currentMarketRadarSummary(): MarketAlertSummary {
        val state = uiStateProvider()
        val key = marketHistoryKey(state.region, state.ruleset, state.faction)
        val (loadedKey, loadedHistory) = marketHistoryWindowFlow.value
        val historyByItem = if (loadedKey == key) loadedHistory else emptyMap()
        val items = state.marketItems.ifEmpty {
            marketAndNews.value.takeIf {
                it.pool == Triple(state.region, state.ruleset, state.faction)
            }?.items.orEmpty()
        }
        return MarketAlertEngine.evaluateWatched(
            watchedItems = personalStore.state.value.watchedItems,
            marketItems = items,
            historyByItemId = historyByItem,
            craftOpportunities = state.craftGoldOpportunities,
            craftMargins = state.craftVsBuyMargins,
            preferences = personalStore.state.value.marketRadar,
            nowMs = clockMillis()
        ).first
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
            val expectedActiveKey = activeInspectedMarketKey
                ?: marketHistoryKey(activeState.region, activeState.ruleset, activeState.faction)
            if (key == expectedActiveKey) {
                val ticket = inspectedHistoryRequestId.incrementAndGet()
                inspectedHistoryJob?.cancel()
                inspectedHistoryJob = null
                val loaded = marketHistoryStore.loadItemHistory(
                    marketKey = key,
                    itemId = openItemId,
                    priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
                )
                publishInspectedItemHistoryIfCurrent(
                    ticket = ticket,
                    itemId = openItemId,
                    expectedMarketKey = key,
                    record = loaded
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

    fun saveCharacterMaterials(
        characterId: String,
        ownedMaterials: Map<Int, Int>,
        presentMaterialIds: Set<Int>
    ) {
        val existing = personalStore.state.value.professionProfiles[characterId]
        saveCharacterProfessions(
            characterId = characterId,
            professions = existing?.professions.orEmpty(),
            knownRecipeIds = existing?.knownRecipeIds.orEmpty(),
            ownedMaterials = ownedMaterials,
            presentMaterialIds = presentMaterialIds
        )
    }

    fun saveCharacterProfessions(
        characterId: String,
        professions: List<CharacterProfessionEntry>,
        knownRecipeIds: Set<Int>,
        ownedMaterials: Map<Int, Int>,
        presentMaterialIds: Set<Int>? = null
    ) {
        val existing = personalStore.state.value.professionProfiles[characterId]
        val normalizedOwned = ownedMaterials.filter { (id, qty) -> id > 0 && qty > 0 }
        val resolvedPresent = (presentMaterialIds ?: existing?.presentMaterialIds.orEmpty())
            .filterTo(LinkedHashSet()) { it > 0 && it !in normalizedOwned }
        personalStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = characterId,
                professions = professions,
                knownRecipeIds = knownRecipeIds,
                ownedMaterials = normalizedOwned,
                scannedRecipes = existing?.scannedRecipes.orEmpty(),
                presentMaterialIds = resolvedPresent
            )
        )
        val personalNow = personalStore.state.value
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId }
            ?: personalNow.savedArmoryProfiles[characterId]?.cachedCharacter
        if (hero != null) {
            onObserveHeroProfessionsAndBank(hero, professions, normalizedOwned, clockMillis())
        }
        resolveUnknownScannedMaterials(normalizedOwned, resolvedPresent)
        localState.update { it.copy(statusMessage = "Saved professions privately on device.") }
    }

    fun importSavedVariablesLua(rawLua: String, silent: Boolean = false): Result<String> =
        importSavedVariablesLuaWithNote(rawLua, silent).first

    private fun importSavedVariablesLuaWithNote(rawLua: String, silent: Boolean = false): Pair<Result<String>, String?> {
        return when (val routed = SavedVariablesImportRouter.parse(rawLua)) {
            is SavedVariablesImportResult.Syndicator -> importSyndicatorLua(routed.data, silent) to null
            is SavedVariablesImportResult.TrainerSpells -> importTrainerSpellsLua(routed.data, silent) to null
            is SavedVariablesImportResult.Poise -> importPoiseLuaWithNote(routed.data, silent)
            is SavedVariablesImportResult.JournalatorStatistics -> importJournalatorStatisticsLua(routed.data, silent) to null
            is SavedVariablesImportResult.Auctionator -> importAuctionatorLua(routed.data, silent) to null
            is SavedVariablesImportResult.Unsupported -> {
                val msg = when {
                    routed.isLegacyMaruBridge ->
                        "MaruBridge.lua is retired. Please link Syndicator.lua, TrainerSpells.lua, Poise.lua, or Journalator_Statistics.lua instead."
                    routed.isIgnoredJournalatorArchive ->
                        "Journalator.lua archive data is ignored. Link Journalator_Statistics.lua instead."
                    else ->
                        "No supported SavedVariables data (Syndicator, TrainerSpells, Poise, Auctionator, or Journalator_Statistics) found in that .lua file."
                }
                if (!silent) {
                    localState.update { it.copy(errorBanner = msg) }
                }
                Result.failure<String>(IllegalArgumentException(msg)) to null
            }
        }
    }

    private fun resolveKnownImportCharacters(): List<ForeverCharacter> {
        val state = uiStateProvider()
        val cachedFallbackChars = (personalStore.state.value.savedArmoryProfiles.values +
            listOfNotNull(personalStore.state.value.savedArmoryProfile))
            .mapNotNull { it.cachedCharacter }
            .distinctBy { it.id }
        return if (state.characters.isNotEmpty()) state.characters else cachedFallbackChars
    }

    private fun importSyndicatorLua(parsed: SyndicatorParseResult, silent: Boolean): Result<String> {
        if (parsed.characters.isEmpty()) {
            val msg = "No Syndicator character inventory found in that .lua file."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val knownCharacters = resolveKnownImportCharacters()
        if (knownCharacters.isEmpty()) {
            val msg = "Choose or add a character in Armory before importing Syndicator.lua."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val matched = knownCharacters.mapNotNull { hero ->
            parsed.characterFor(hero)?.let { hero to it }
        }
        if (matched.isEmpty()) {
            val msg = "Syndicator data parsed (${parsed.characters.size} character(s)), but none matched your characters by exact name."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val observedNames = linkedMapOf<Int, String>()
        parsed.characters.forEach { inv ->
            inv.observedItemNames.forEach { (id, name) -> observedNames.putIfAbsent(id, name) }
        }
        if (observedNames.isNotEmpty()) {
            personalStore.saveVerifiedEnglishItemNames(observedNames)
        }
        val syncedAtMs = clockMillis()
        matched.forEach { (hero, inv) ->
            val existing = personalStore.state.value.professionProfiles[hero.id]
            val existingProfs = existing?.professions.orEmpty()
            val bags = inv.bagCounts
            val bank = inv.bankCounts
            val mail = inv.mailCounts
            val nextMaterials = if (inv.ownedMaterialCounts.isEmpty()) {
                existing?.ownedMaterials.orEmpty()
            } else {
                inv.ownedMaterialCounts
            }
            val nextPresent = existing?.presentMaterialIds.orEmpty() - nextMaterials.keys
            val charObservedNames = (inv.bags + inv.bank + inv.mail + inv.equipped)
                .mapNotNull { slot -> slot.itemName?.trim()?.takeIf { it.isNotEmpty() } }
                .distinct()
            personalStore.saveSyndicatorSnapshot(
                SyndicatorCharacterSnapshot(
                    characterId = hero.id,
                    bagsByItemId = bags,
                    bankByItemId = bank,
                    mailByItemId = mail,
                    moneyCopper = inv.moneyCopper,
                    syncedAtMs = syncedAtMs,
                    observedItemNames = charObservedNames
                )
            )
            personalStore.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = existingProfs,
                    knownRecipeIds = existing?.knownRecipeIds.orEmpty(),
                    ownedMaterials = nextMaterials,
                    scannedRecipes = existing?.scannedRecipes.orEmpty(),
                    presentMaterialIds = nextPresent
                )
            )
            onObserveHeroProfessionsAndBank(hero, existingProfs, nextMaterials, syncedAtMs)
            resolveUnknownScannedMaterials(nextMaterials, nextPresent)
        }
        val activeHero = uiStateProvider().activeCharacter
        val focusPair = matched.firstOrNull { it.first.id == activeHero?.id } ?: matched.first()
        val (focusHero, focusInv) = focusPair
        val totalOwned = focusInv.ownedMaterialCounts.values.sum()
        val goldText = formatGoldCompact(focusInv.moneyCopper)
        val summary = if (matched.size == 1) {
            "Imported Syndicator inventory for ${focusHero.name} ($totalOwned items across bags/bank/mail, $goldText)."
        } else {
            "Imported Syndicator inventory for ${matched.size} characters (${focusHero.name}: $totalOwned items, $goldText)."
        }
        if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        return Result.success(summary)
    }

    private fun importTrainerSpellsLua(parsed: TrainerSpellsParseResult, silent: Boolean): Result<String> {
        if (parsed.characters.isEmpty()) {
            val msg = "No TrainerSpells character data found in that .lua file."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val knownCharacters = resolveKnownImportCharacters()
        if (knownCharacters.isEmpty()) {
            val msg = "Choose or add a character in Armory before importing TrainerSpells.lua."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val matched = knownCharacters.mapNotNull { hero ->
            parsed.characterFor(hero)?.let { hero to it }
        }
        if (matched.isEmpty()) {
            val msg = "TrainerSpells data parsed (${parsed.characters.size} character(s)), but none matched your characters by exact name."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        val scannedNames = buildMap<Int, String> {
            parsed.spellMetadataById.values.forEach { meta ->
                val itemId = meta.craftedItemId
                val name = meta.name
                if (itemId != null && itemId > 0 && !name.isNullOrBlank()) {
                    putIfAbsent(itemId, name)
                }
            }
        }
        if (scannedNames.isNotEmpty()) {
            personalStore.saveVerifiedEnglishItemNames(scannedNames)
        }
        matched.forEach { (hero, rec) ->
            if (rec.professions.isEmpty()) return@forEach
            val existing = personalStore.state.value.professionProfiles[hero.id]
            val existingProfByKey = existing?.professions.orEmpty()
                .associateBy { professionKey(it.name) }
                .toMutableMap()
            rec.toProfessionEntries().forEach { incomingProf ->
                val pKey = professionKey(incomingProf.name)
                val prev = existingProfByKey[pKey]
                val skill = if (prev != null) maxOf(prev.skillLevel, incomingProf.skillLevel) else incomingProf.skillLevel
                existingProfByKey[pKey] = CharacterProfessionEntry(incomingProf.name, skill.coerceIn(1, 300))
            }
            val mergedProfs = existingProfByKey.values.toList()
            val incomingScans = rec.toScannedProfessionRecipes(parsed.spellMetadataById)
            val mergedScans = mergeScannedRecipes(existing?.scannedRecipes.orEmpty(), incomingScans)
            val nextKnownIds = existing?.knownRecipeIds.orEmpty() + rec.knownCraftedItemIds(parsed.spellMetadataById)
            val nextMaterials = existing?.ownedMaterials.orEmpty()
            personalStore.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = mergedProfs,
                    knownRecipeIds = nextKnownIds,
                    ownedMaterials = nextMaterials,
                    scannedRecipes = mergedScans,
                    presentMaterialIds = existing?.presentMaterialIds.orEmpty()
                )
            )
            onObserveHeroProfessionsAndBank(hero, mergedProfs, nextMaterials, clockMillis())
        }
        val activeHero = uiStateProvider().activeCharacter
        val (focusHero, focusRec) = matched.firstOrNull { it.first.id == activeHero?.id } ?: matched.first()
        val summary = if (focusRec.professions.isEmpty()) {
            "Read TrainerSpells data for ${focusHero.name} (kept existing professions; no new recipes recorded)."
        } else {
            val profLabels = focusRec.professions.keys.joinToString(", ")
            "Imported ${focusRec.totalLearnedRecipes} learned $profLabels recipes for ${focusHero.name}."
        }
        if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        return Result.success(summary)
    }

    private fun importAuctionatorLua(parsed: AuctionatorParseResult, silent: Boolean): Result<String> {
        if (parsed.prices.isEmpty()) {
            val msg = if (parsed.serializedPriceDatabaseDetected) {
                "Auctionator's price database is compressed and its posting history is empty, so no prices could be read."
            } else {
                "No Auctionator prices found in that .lua file."
            }
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        personalStore.saveAuctionatorPriceBook(parsed.toPriceBook(clockMillis()))
        applyAuctionatorGapFillToLiveMarket()
        val summary = parsed.diagnosticSummary()
        if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        return Result.success(summary)
    }

    /** Fills only market gaps (never overwrites an AHLedger quote) from the stored Auctionator prices. */
    private fun fillMarketGapsFromAuctionator(
        region: WowRegion,
        ruleset: WowRuleset,
        items: Map<Int, MarketItemSnapshot>
    ): Map<Int, MarketItemSnapshot> {
        val book = personalStore.state.value.auctionatorPriceBook ?: return items
        return AuctionatorPriceMerge.fillMarketGaps(
            ahLedgerItems = items,
            book = book,
            region = region,
            ruleset = ruleset,
            nowMs = clockMillis(),
            metaFor = ::auctionatorItemMeta
        )
    }

    private val auctionatorMetaById: Map<Int, AuctionatorItemMeta> by lazy {
        val out = HashMap<Int, AuctionatorItemMeta>()
        ForeverCatalog.gearCatalog.forEach { gear ->
            out[gear.itemId] = AuctionatorItemMeta(gear.name, "Gear", gear.rarity)
        }
        ForeverCatalog.trackedMarketItems.forEach { tracked ->
            out[tracked.itemId] = AuctionatorItemMeta(tracked.name, tracked.category, tracked.rarity)
        }
        out
    }

    private fun auctionatorItemMeta(itemId: Int): AuctionatorItemMeta? = auctionatorMetaById[itemId]

    private fun applyAuctionatorGapFillToLiveMarket() {
        marketAndNews.update { old ->
            val pool = old.pool ?: return@update old
            val filled = fillMarketGapsFromAuctionator(pool.first, pool.second, old.items)
            if (filled === old.items) {
                old
            } else {
                cachedMarketItemsByPool[pool] = filled
                old.copy(items = filled)
            }
        }
    }

    private fun importPoiseLuaWithNote(parsed: PoiseParseResult, silent: Boolean): Pair<Result<String>, String?> {
        val resolvedWeights = parsed.resolvedWeightsByScale()
        if (parsed.characters.isEmpty() && resolvedWeights.isEmpty() && parsed.exportText == null) {
            val msg = "No Poise data found in that .lua file."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure<String>(IllegalArgumentException(msg)) to null
        }
        val knownCharacters = resolveKnownImportCharacters()
        val matched = knownCharacters.mapNotNull { hero ->
            parsed.characterFor(hero, totalKnownCharacters = knownCharacters.size)?.let { hero to it }
        }
        val syncedAtMs = clockMillis()
        val activeHero = uiStateProvider().activeCharacter
        if (matched.isEmpty() && parsed.characters.isEmpty() && resolvedWeights.isNotEmpty()) {
            if (knownCharacters.size == 1) {
                val onlyHero = knownCharacters.first()
                personalStore.savePoiseProfileSnapshot(
                    PoiseProfileSnapshot(
                        characterId = onlyHero.id,
                        scale = resolvedWeights.keys.firstOrNull(),
                        second = resolvedWeights.keys.drop(1).firstOrNull(),
                        weightsByScale = resolvedWeights,
                        weightsFromExportFallback = parsed.weightsFromExportFallback,
                        syncedAtMs = syncedAtMs
                    )
                )
                val summary = "Imported Poise weights for ${onlyHero.name} (${resolvedWeights.keys.joinToString(", ")})."
                if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
                return Result.success(summary) to null
            }
            // Multi-character weights-only import: match only when a scale's class hint uniquely identifies one hero
            val classMatchedScales = linkedMapOf<ForeverCharacter, MutableMap<String, Map<String, Double>>>()
            resolvedWeights.forEach { (scaleName, stats) ->
                val hintedClass = PoiseLuaParser.inferClassHintFromScale(scaleName) ?: return@forEach
                val uniqueHero = knownCharacters.singleOrNull { it.wowClass == hintedClass } ?: return@forEach
                classMatchedScales.getOrPut(uniqueHero) { linkedMapOf() }[scaleName] = stats
            }
            if (classMatchedScales.isNotEmpty()) {
                classMatchedScales.forEach { (hero, heroWeights) ->
                    personalStore.savePoiseProfileSnapshot(
                        PoiseProfileSnapshot(
                            characterId = hero.id,
                            scale = heroWeights.keys.firstOrNull(),
                            second = heroWeights.keys.drop(1).firstOrNull(),
                            weightsByScale = heroWeights,
                            weightsFromExportFallback = parsed.weightsFromExportFallback,
                            syncedAtMs = syncedAtMs
                        )
                    )
                }
                val activeMatched = activeHero?.let { h -> classMatchedScales.entries.firstOrNull { it.key.id == h.id } }
                val note = if (activeHero != null && activeMatched == null) {
                    parsed.diagnosticSummaryFor(activeHero, totalKnownCharacters = knownCharacters.size)
                } else {
                    null
                }
                val summary = classMatchedScales.entries.joinToString("; ") { (hero, heroWeights) ->
                    "Imported Poise weights for ${hero.name} (${heroWeights.keys.joinToString(", ")})"
                } + "."
                if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
                return Result.success(summary) to note
            }
        }
        val savedByHeroId = linkedMapOf<String, PoiseProfileSnapshot>()
        matched.forEach { (hero, rec) ->
            val heroWeights = parsed.resolvedWeightsFor(rec)
            val snap = PoiseProfileSnapshot(
                characterId = hero.id,
                scale = rec.scale,
                second = rec.second,
                weightsByScale = heroWeights,
                weightsFromExportFallback = parsed.weightsFromExportFallback,
                syncedAtMs = syncedAtMs
            )
            personalStore.savePoiseProfileSnapshot(snap)
            savedByHeroId[hero.id] = snap
            if (rec.bankItems.isEmpty()) return@forEach
            val existing = personalStore.state.value.professionProfiles[hero.id]
            val nextMaterials = existing?.ownedMaterials.orEmpty() + rec.bankItems
            val nextPresent = existing?.presentMaterialIds.orEmpty() - nextMaterials.keys
            personalStore.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = existing?.professions.orEmpty(),
                    knownRecipeIds = existing?.knownRecipeIds.orEmpty(),
                    ownedMaterials = nextMaterials,
                    scannedRecipes = existing?.scannedRecipes.orEmpty(),
                    presentMaterialIds = nextPresent
                )
            )
            onObserveHeroProfessionsAndBank(hero, existing?.professions.orEmpty(), nextMaterials, syncedAtMs)
        }
        val focusPair = matched.firstOrNull { it.first.id == activeHero?.id } ?: matched.firstOrNull()
        val activeSnapshot = activeHero?.let { savedByHeroId[it.id] }
        val activeHasScaleOrWeights = activeSnapshot != null && (
            !activeSnapshot.scale.isNullOrBlank() ||
                !activeSnapshot.second.isNullOrBlank() ||
                activeSnapshot.weightsByScale.isNotEmpty()
            )
        val syncNote = when {
            activeHero != null && !activeHasScaleOrWeights ->
                parsed.diagnosticSummaryFor(activeHero, totalKnownCharacters = knownCharacters.size)
            focusPair == null ->
                parsed.diagnosticSummaryFor(null, totalKnownCharacters = knownCharacters.size)
            else -> null
        }
        val summary = if (focusPair != null) {
            val (hero, rec) = focusPair
            val scaleDesc = listOfNotNull(
                rec.scale?.let { "scale: $it" },
                rec.second?.let { "secondary: $it" }
            ).joinToString(", ").ifBlank { "no spec scale set" }
            "Imported Poise profile for ${hero.name} ($scaleDesc)."
        } else {
            val diag = syncNote?.let { " · $it" }.orEmpty()
            "Read PoiseDB (${parsed.characters.size} character(s), ${resolvedWeights.size} weight scale(s))$diag."
        }
        if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        return Result.success(summary) to syncNote
    }

    private fun importJournalatorStatisticsLua(
        parsed: JournalatorStatisticsParseResult,
        silent: Boolean
    ): Result<String> {
        val syncedAtMs = clockMillis()
        val snapshot = parsed.toSnapshot(
            syncedAtMs = syncedAtMs,
            verifiedNamesById = personalStore.state.value.verifiedEnglishItemNames,
            marketItems = marketAndNews.value.items
        )
        personalStore.saveJournalatorStatsSnapshot(snapshot)
        val summary = if (snapshot.hasAnyActivity) {
            "Imported Journalator stats (${formatGoldCompact(snapshot.totalGrossSoldCopper)} sold across ${snapshot.distinctTrackedItems} item${if (snapshot.distinctTrackedItems == 1) "" else "s"})."
        } else {
            "Read Journalator_Statistics.lua (no cumulative auction stats yet)."
        }
        if (!silent) localState.update { it.copy(statusMessage = summary, errorBanner = null) }
        return Result.success(summary)
    }

    fun linkAndSyncLuaUris(uriStrings: List<String>) {
        scope.launch {
            linkAndSyncLuaUrisSuspend(uriStrings)
        }
    }

    suspend fun linkAndSyncLuaUrisSuspend(uriStrings: List<String>): Result<String> {
        val reader = savedVariablesReader
            ?: return Result.failure(IllegalStateException("File sync reader is unavailable."))
        val distinctUris = uriStrings.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (distinctUris.isEmpty()) {
            return Result.failure(IllegalArgumentException("No .lua files selected."))
        }
        val entries = distinctUris.map { uriString ->
            reader.takePersistableReadPermission(uriString)
            val fallbackName = runCatching {
                Uri.parse(uriString).lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            }.getOrNull()
                ?: uriString.substringAfterLast('/').takeIf { it.isNotBlank() && !it.contains(':') }
                ?: "SavedVariables.lua"
            val resolvedName = reader.resolveDisplayName(uriString)?.takeIf { it.isNotBlank() }
                ?: fallbackName
            LinkedLuaFile(
                uriString = uriString,
                displayName = resolvedName,
                lastError = null
            )
        }
        personalStore.upsertLinkedLuaFiles(entries)
        return syncLinkedLuaFilesSuspend(targetUris = distinctUris.toSet(), silent = false)
    }

    fun syncAllLinkedLuaFiles(silent: Boolean = false) {
        scope.launch {
            syncAllLinkedLuaFilesSuspend(silent = silent)
        }
    }

    suspend fun syncAllLinkedLuaFilesSuspend(silent: Boolean = false): Result<String> =
        syncLinkedLuaFilesSuspend(targetUris = null, silent = silent)

    private suspend fun syncLinkedLuaFilesSuspend(
        targetUris: Set<String>?,
        silent: Boolean
    ): Result<String> {
        val reader = savedVariablesReader
            ?: return Result.failure(IllegalStateException("File sync reader is unavailable."))
        val linked = personalStore.state.value.linkedLuaFiles
        val targets = if (targetUris == null) {
            linked
        } else {
            linked.filter { it.uriString in targetUris }
        }
        if (targets.isEmpty()) {
            val msg = "No linked .lua files to sync."
            if (!silent) localState.update { it.copy(errorBanner = msg) }
            return Result.failure(IllegalStateException(msg))
        }
        localState.update { it.copy(isSyncingLinkedLuaFiles = true) }
        return try {
            val state = uiStateProvider()
            if (marketHistoryWindowFlow.value.first != marketHistoryKey(state.region, state.ruleset, state.faction)) {
                refreshMarketHistoryWindow(state.region, state.ruleset, state.faction)
            }
            var successCount = 0
            val detectedKinds = mutableListOf<String>()
            val failureMessages = mutableListOf<String>()
            var journalatorSummaryPart: String? = null

            targets.forEach { file ->
                val readOutcome = runCatching { reader.readDocument(file.uriString) }
                val read = readOutcome.getOrElse { err ->
                    if (err is SecurityException) {
                        SavedVariablesReadResult.PermissionRevoked("Access expired — re-select file")
                    } else {
                        SavedVariablesReadResult.Unavailable(
                            err.localizedMessage ?: "Access expired — re-select file"
                        )
                    }
                }
                when (read) {
                    is SavedVariablesReadResult.Success -> {
                        val snap = read.snapshot
                        val name = snap.displayName.takeIf { it.isNotBlank() } ?: file.displayName
                        val preParsedAuctionator = snap.preParsedAuctionator
                        val detectedFormat = if (preParsedAuctionator != null) {
                            SavedVariablesFormat.AUCTIONATOR
                        } else {
                            SavedVariablesImportRouter.detectFormat(snap.content)
                        }
                        val (imported, syncNote) = if (preParsedAuctionator != null) {
                            val note = preParsedAuctionator.diagnosticSummary().takeIf {
                                preParsedAuctionator.serializedPriceDatabaseDetected ||
                                    preParsedAuctionator.unmappedNumericSuffixCount > 0
                            }
                            importAuctionatorLua(preParsedAuctionator, silent = true) to note
                        } else {
                            importSavedVariablesLuaWithNote(snap.content, silent = true)
                        }
                        val resolvedKind = if (detectedFormat != SavedVariablesFormat.UNKNOWN) {
                            detectedFormat.displayName
                        } else {
                            null
                        }
                        if (imported.isSuccess) {
                            val syncedAt = clockMillis()
                            personalStore.updateLinkedLuaFile(file.uriString) { cur ->
                                cur.copy(
                                    displayName = name,
                                    detectedKind = resolvedKind,
                                    lastSyncedAtMs = syncedAt,
                                    lastError = null,
                                    syncNote = syncNote
                                )
                            }
                            successCount += 1
                            if (!resolvedKind.isNullOrBlank()) {
                                detectedKinds += resolvedKind
                            }
                            if (detectedFormat == SavedVariablesFormat.JOURNALATOR_STATISTICS) {
                                val jSnap = personalStore.state.value.journalatorStatsSnapshot
                                journalatorSummaryPart = if (jSnap != null && jSnap.hasAnyActivity) {
                                    "Journalator: ${formatGoldCompact(jSnap.totalGrossSoldCopper)} sold (${jSnap.totalUnitsSold} units)"
                                } else {
                                    "Journalator synced"
                                }
                            }
                        } else {
                            val errMsg = imported.exceptionOrNull()?.message
                                ?.takeIf { it.isNotBlank() }
                                ?: "Could not import Lua file."
                            personalStore.updateLinkedLuaFile(file.uriString) { cur ->
                                cur.copy(
                                    displayName = name,
                                    detectedKind = resolvedKind,
                                    lastError = errMsg
                                )
                            }
                            failureMessages += "$name: $errMsg"
                        }
                    }
                    is SavedVariablesReadResult.PermissionRevoked -> {
                        val errMsg = "Access expired — re-select file"
                        personalStore.updateLinkedLuaFile(file.uriString) { cur ->
                            cur.copy(lastError = errMsg)
                        }
                        failureMessages += "${file.displayName}: $errMsg"
                    }
                    is SavedVariablesReadResult.Unavailable -> {
                        val normalizedErr = if (
                            read.reason.contains("could not be opened", ignoreCase = true) ||
                            read.reason.contains("revoked", ignoreCase = true) ||
                            read.reason.contains("permission", ignoreCase = true)
                        ) {
                            "Access expired — re-select file"
                        } else {
                            read.reason.ifBlank { "Access expired — re-select file" }
                        }
                        personalStore.updateLinkedLuaFile(file.uriString) { cur ->
                            cur.copy(lastError = normalizedErr)
                        }
                        failureMessages += "${file.displayName}: $normalizedErr"
                    }
                }
            }

            val total = targets.size
            val noun = if (total == 1) "Lua file" else "Lua files"
            val radarSuffix = if (successCount > 0) {
                MarketAlertEngine.formatSyncAlertSummary(currentMarketRadarSummary())
            } else {
                null
            }
            val baseSummary = if (failureMessages.isEmpty()) {
                "Synced $successCount/$total $noun"
            } else {
                val failCount = failureMessages.size
                "Synced $successCount/$total $noun · $failCount need${if (failCount == 1) "s" else ""} attention"
            }
            val extraParts = buildList {
                if (journalatorSummaryPart != null) add(journalatorSummaryPart!!)
                if (radarSuffix != null && failureMessages.isEmpty()) add(radarSuffix)
            }
            val summary = if (extraParts.isNotEmpty()) {
                "$baseSummary · ${extraParts.joinToString(" · ")}"
            } else {
                baseSummary
            }

            localState.update { cur ->
                cur.copy(
                    linkedLuaSyncSummary = summary,
                    statusMessage = if (!silent && successCount > 0) summary else cur.statusMessage,
                    errorBanner = if (!silent && successCount == 0) failureMessages.firstOrNull() ?: summary else if (!silent) null else cur.errorBanner
                )
            }

            if (successCount > 0 || failureMessages.isEmpty()) {
                Result.success(summary)
            } else {
                Result.failure(IllegalStateException(failureMessages.first()))
            }
        } finally {
            localState.update { it.copy(isSyncingLinkedLuaFiles = false) }
        }
    }

    fun removeLinkedLuaFile(uriString: String) {
        if (uriString.isBlank()) return
        savedVariablesReader?.releasePersistableReadPermission(uriString)
        personalStore.removeLinkedLuaFile(uriString)
        val remaining = personalStore.state.value.linkedLuaFiles
        val updatedSummary = recomputeLinkedLuaSummary(remaining)
        localState.update { cur ->
            cur.copy(
                linkedLuaSyncSummary = updatedSummary,
                errorBanner = if (remaining.none { !it.lastError.isNullOrBlank() }) null else cur.errorBanner
            )
        }
    }

    private fun recomputeLinkedLuaSummary(files: List<LinkedLuaFile>): String? {
        if (files.isEmpty()) return null
        val failCount = files.count { !it.lastError.isNullOrBlank() }
        if (failCount > 0) {
            return "$failCount Lua file${if (failCount == 1) "" else "s"} need${if (failCount == 1) "s" else ""} attention"
        }
        val syncedFiles = files.filter { it.lastSyncedAtMs != null }
        if (syncedFiles.isEmpty()) return null
        val noun = if (files.size == 1) "Lua file" else "Lua files"
        return "Synced ${syncedFiles.size}/${files.size} $noun"
    }

    fun resolveUnknownScannedMaterials(
        ownedMaterials: Map<Int, Int>,
        presentMaterialIds: Set<Int> = emptySet()
    ) {
        val knownLookups = personalStore.state.value.wowheadReagentLookups
        val candidateIds = ownedMaterials
            .asSequence()
            .filter { (itemId, qty) -> itemId > 0 && qty > 0 }
            .map { it.key } +
            presentMaterialIds.asSequence().filter { it > 0 }
        val unknownIds = candidateIds
            .distinct()
            .filter { itemId ->
                !MakeGoldEngine.isVendorSourcedItem(itemId) &&
                    MakeGoldEngine.recipesForReagent(itemId).isEmpty() &&
                    itemId !in knownLookups
            }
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
                scannedRecipes = existing?.scannedRecipes.orEmpty(),
                presentMaterialIds = existing?.presentMaterialIds.orEmpty()
            )
        )
    }

    fun recordMaterialVerdicts(observations: Map<String, MaterialVerdictObservation>) {
        val filtered = filterNonVendorMaterialVerdicts(observations)
        if (filtered.isEmpty()) return
        personalStore.recordMaterialVerdictObservations(filtered)
    }

    fun pinFarmOpportunity(opp: FarmGoldOpportunity) {
        toggleWatchItem(
            itemId = opp.spec.primaryItemId,
            itemName = opp.spec.primaryItemName,
            sourceKind = WatchSourceKind.FARM,
            sourceNote = "${opp.dropObservation.sourceName} · ${opp.dropObservation.zone}"
        )
    }

    fun pinCraftOpportunity(opp: CraftGoldOpportunity) {
        toggleWatchItem(
            itemId = opp.spec.finishedItemId,
            itemName = opp.spec.name,
            sourceKind = WatchSourceKind.CRAFT,
            sourceNote = opp.spec.profession
        )
    }

    fun unpinGoldPlan(planId: String) {
        val matchingPlan = personalStore.state.value.pinnedPlans.firstOrNull { it.id == planId }
        if (matchingPlan != null && matchingPlan.targetItemId > 0) {
            personalStore.removeWatchedItem(matchingPlan.targetItemId)
        }
        personalStore.unpinGoldPlan(planId)
        localState.update { it.copy(statusMessage = "Removed from Watch.") }
    }

    fun openWatchFromCampfire(itemId: Int? = null) {
        updateMakeGoldFilter {
            it.copy(
                segment = MakeGoldSegment.WATCH,
                searchQuery = "",
                focusedWatchItemId = itemId
            )
        }
        localState.update { it.copy(selectedTab = MaruTab.MAKE_GOLD) }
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
            val targetKey = marketHistoryKey(pool.first, pool.second, pool.third)
            val currentExpectedKey = activeMarketHistoryWindowKey
                ?: uiStateProvider().let { marketHistoryKey(it.region, it.ruleset, it.faction) }
            if (targetKey == currentExpectedKey) {
                val windowTicket = marketHistoryWindowRequestId.incrementAndGet()
                marketHistoryWindowJob?.cancel()
                activeMarketHistoryWindowKey = targetKey
                marketHistoryWindowJob = scope.launch {
                    loadAndPublishMarketHistoryWindow(ticket = windowTicket, key = targetKey)
                }
            }
        }

    fun onCharacterMarketChanged(selected: ForeverCharacter) {
        ++marketRequestId
        val newPool = Triple(selected.region, selected.ruleset, selected.faction)
        val newMarketKey = marketHistoryKey(selected.region, selected.ruleset, selected.faction)
        val windowTicket = marketHistoryWindowRequestId.incrementAndGet()
        marketHistoryWindowJob?.cancel()
        marketHistoryWindowJob = null
        activeMarketHistoryWindowKey = newMarketKey
        if (marketHistoryWindowFlow.value.first != newMarketKey) {
            marketHistoryWindowFlow.value = "" to emptyMap()
        }
        inspectedHistoryRequestId.incrementAndGet()
        inspectedHistoryJob?.cancel()
        inspectedHistoryJob = null
        activeInspectedMarketKey = if (localState.value.inspectingMarketItemId != null) newMarketKey else null
        val existingInspected = inspectedItemHistoryFlow.value
        if (existingInspected != null && existingInspected.marketKey != newMarketKey) {
            inspectedItemHistoryFlow.value = null
        }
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
        marketHistoryWindowJob = scope.launch {
            loadAndPublishMarketHistoryWindow(ticket = windowTicket, key = newMarketKey)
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
        return fillMarketGapsFromAuctionator(region, ruleset, working)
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
        val targetMarketKey = marketHistoryKey(region, ruleset, faction)
        marketHistoryWindowRequestId.incrementAndGet()
        marketHistoryWindowJob?.cancel()
        marketHistoryWindowJob = null
        activeMarketHistoryWindowKey = targetMarketKey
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
                    if (ticket == marketRequestId) {
                        refreshMarketHistoryWindow(region, ruleset, faction)
                    }
                } else if (ledger != null) {
                    val cachedBundle = ledger.load(region, ruleset, faction, false)
                    publish(cachedBundle, cachedBundle.items, true)
                    if (ticket == marketRequestId) {
                        val fresh = ledger.load(region, ruleset, faction, true)
                        recordMarketHistory(fresh, faction)
                        val merged = mergeMarketItems(existingMarketItemsForPool(pool, marketAndNews.value), fresh.items, markRetainedStale = fresh.refreshFailed)
                        val hydrated = hydrateMissingQuotesWithFallbacks(region, ruleset, faction, merged)
                        publish(fresh, hydrated, false)
                        if (ticket == marketRequestId) {
                            refreshMarketHistoryWindow(region, ruleset, faction)
                        }
                    }
                } else {
                    val bundle = marketClient.fetchMarketSnapshot(region, ruleset)
                    recordMarketHistory(bundle, faction)
                    val merged = mergeMarketItems(existingMarketItemsForPool(pool, marketAndNews.value), bundle.items, markRetainedStale = bundle.refreshFailed)
                    val hydrated = hydrateMissingQuotesWithFallbacks(region, ruleset, faction, merged)
                    publish(bundle, hydrated, false)
                    if (ticket == marketRequestId) {
                        refreshMarketHistoryWindow(region, ruleset, faction)
                    }
                }
            } finally {
                if (ticket == marketRequestId && marketAndNews.value.isRefreshing) {
                    marketAndNews.update { it.copy(isRefreshing = false) }
                }
            }
        }
    }
}

internal fun filterNonVendorMaterialVerdicts(
    observations: Map<String, MaterialVerdictObservation>
): Map<String, MaterialVerdictObservation> = observations.filterKeys { key ->
    val itemId = key.substringAfterLast('|').toIntOrNull()
    itemId == null || !MakeGoldEngine.isVendorSourcedItem(itemId)
}

