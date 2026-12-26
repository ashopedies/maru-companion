package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MarketHistoryStore
import com.example.data.local.MarketPriceObservationInput
import com.example.data.local.MaruLocalDatabase
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PriceHistoryPeriod
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemRecord
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.domain.marketHistoryLabel
import com.example.ui.MaruViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuctionPriceHistoryRaceTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private class PendingLoad(
        val marketKey: String,
        val itemId: Int,
        val capturedResult: CompletableDeferred<ItemPriceHistoryRecord?> = CompletableDeferred(),
        val gate: CompletableDeferred<Unit> = CompletableDeferred(),
        val returned: CompletableDeferred<Unit> = CompletableDeferred()
    )

    private class PendingMarketWindowLoad(
        val marketKey: String,
        val minObservedAtEpochMs: Long,
        @Volatile var failOnRelease: Throwable? = null,
        val gate: CompletableDeferred<Unit> = CompletableDeferred(),
        val returned: CompletableDeferred<Unit> = CompletableDeferred()
    )

    /**
     * Wraps [InMemoryMarketHistoryStore] so tests can deterministically hold and release
     * [loadItemHistory] and [loadMarketHistories] calls out of order. Captures the delegate
     * record before gating delivery so slow pre-sync reads return old data even when delivered
     * after a newer sync.
     */
    private class GatedMarketHistoryStore(
        private val delegate: InMemoryMarketHistoryStore = InMemoryMarketHistoryStore()
    ) : MarketHistoryStore by delegate {
        val pendingLoads = CopyOnWriteArrayList<PendingLoad>()
        val pendingWindowLoads = CopyOnWriteArrayList<PendingMarketWindowLoad>()
        @Volatile
        var gateItemLoads: Boolean = true
        @Volatile
        var gateMarketWindowLoads: Boolean = false

        override suspend fun loadItemHistory(
            marketKey: String,
            itemId: Int,
            priceMeasure: PriceMeasure
        ): ItemPriceHistoryRecord? {
            if (!gateItemLoads) {
                return delegate.loadItemHistory(marketKey, itemId, priceMeasure)
            }
            val preRead = delegate.loadItemHistory(marketKey, itemId, priceMeasure)
            val pending = PendingLoad(marketKey = marketKey, itemId = itemId)
            pending.capturedResult.complete(preRead)
            pendingLoads.add(pending)
            return withContext(NonCancellable) {
                pending.gate.await()
                pending.returned.complete(Unit)
                preRead
            }
        }

        override suspend fun loadMarketHistories(
            marketKey: String,
            minObservedAtEpochMs: Long,
            priceMeasure: PriceMeasure
        ): Map<Int, ItemPriceHistoryRecord> {
            if (!gateMarketWindowLoads) {
                return delegate.loadMarketHistories(marketKey, minObservedAtEpochMs, priceMeasure)
            }
            val preRead = delegate.loadMarketHistories(marketKey, minObservedAtEpochMs, priceMeasure)
            val pending = PendingMarketWindowLoad(
                marketKey = marketKey,
                minObservedAtEpochMs = minObservedAtEpochMs
            )
            pendingWindowLoads.add(pending)
            return withContext(NonCancellable) {
                pending.gate.await()
                val failure = pending.failOnRelease
                pending.returned.complete(Unit)
                if (failure != null) throw failure
                preRead
            }
        }

        fun awaitPendingLoad(
            scheduler: TestCoroutineScheduler,
            marketKey: String,
            itemId: Int,
            occurrence: Int = 1
        ): PendingLoad {
            repeat(50) {
                scheduler.runCurrent()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val matches = pendingLoads.filter { it.marketKey == marketKey && it.itemId == itemId }
                if (matches.size >= occurrence) {
                    return matches[occurrence - 1]
                }
                scheduler.advanceTimeBy(10)
            }
            error("Expected pending load for $marketKey item=$itemId occurrence=$occurrence")
        }

        fun awaitPendingWindowLoad(
            scheduler: TestCoroutineScheduler,
            marketKey: String,
            occurrence: Int = 1
        ): PendingMarketWindowLoad {
            repeat(50) {
                scheduler.runCurrent()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val matches = pendingWindowLoads.filter { it.marketKey == marketKey }
                if (matches.size >= occurrence) {
                    return matches[occurrence - 1]
                }
                scheduler.advanceTimeBy(10)
            }
            error("Expected pending window load for $marketKey occurrence=$occurrence")
        }
    }

    private fun runRaceTest(block: suspend TestScope.(TestDispatcher) -> Unit) = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            block(dispatcher)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.awaitCondition(predicate: () -> Boolean) {
        repeat(100) {
            testScheduler.runCurrent()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (predicate()) return
            testScheduler.advanceTimeBy(10)
        }
        testScheduler.runCurrent()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Condition was not satisfied within test scheduler steps", predicate())
    }

    private fun TestScope.settleMainLooper() {
        advanceUntilIdle()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private data class Harness(
        val db: MaruLocalDatabase,
        val dbName: String,
        val prefsName: String,
        val personalStore: SharedPreferencesPersonalStore,
        val store: GatedMarketHistoryStore,
        val vmStore: androidx.lifecycle.ViewModelStore,
        val vm: MaruViewModel,
        val bundles: ArrayDeque<MarketFetchBundle>
    ) {
        fun close(context: Context) {
            vmStore.clear()
            db.close()
            context.deleteDatabase(dbName)
            context.deleteSharedPreferences(prefsName)
        }
    }

    private fun createHarness(
        tag: String,
        dispatcher: TestDispatcher,
        nowMs: Long = 1_750_000_000_000L
    ): Harness {
        val dbName = "maru_history_race_${tag}_${System.nanoTime()}.db"
        val prefsName = "maru_history_race_${tag}_${System.nanoTime()}"
        context.deleteDatabase(dbName)
        context.deleteSharedPreferences(prefsName)

        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        val repo = LocalWorkspaceRepository(db.maruLocalDao())
        val personalStore = SharedPreferencesPersonalStore(context, prefsName)
        val historyStore = GatedMarketHistoryStore()
        val bundles = ArrayDeque<MarketFetchBundle>()
        val offlineHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Offline")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val vmStore = androidx.lifecycle.ViewModelStore()
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(httpClient = offlineHttp, ioDispatcher = dispatcher),
            currentUserId = "local",
            personalStore = personalStore,
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            marketLoader = { region, ruleset, faction, _ ->
                if (bundles.isNotEmpty()) {
                    bundles.removeFirst()
                } else {
                    MarketFetchBundle(
                        region = region,
                        ruleset = ruleset,
                        items = emptyMap(),
                        sourceSummary = "Offline",
                        lastSyncedEpochMs = nowMs,
                        isLiveApi = false,
                        refreshFailed = true,
                        diagnostics = MarketRefreshDiagnostics(
                            outcome = MarketRefreshOutcome.NETWORK_FAILURE,
                            region = region,
                            ruleset = ruleset,
                            playerSummary = "Offline",
                            technicalDetails = "Offline",
                            endpointLabel = "AHledger",
                            httpStatus = 0,
                            usableQuoteCount = 0,
                            attemptedAtEpochMs = nowMs
                        ),
                        faction = faction,
                        isFreshFeedObservation = false,
                        snapshotKey = ""
                    )
                }
            },
            marketHistoryStore = historyStore
        )
        vmStore.put("vm", vm)

        return Harness(db, dbName, prefsName, personalStore, historyStore, vmStore, vm, bundles)
    }

    private suspend fun seedItemPrice(
        store: MarketHistoryStore,
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        itemId: Int,
        priceCopper: Long,
        observedAtMs: Long,
        snapshotKey: String
    ) {
        store.recordSnapshotAndPrune(
            marketKey = marketHistoryKey(region, ruleset, faction),
            marketLabel = marketHistoryLabel(region, ruleset, faction),
            snapshotKey = snapshotKey,
            observations = listOf(
                MarketPriceObservationInput(
                    itemId = itemId,
                    observedAtEpochMs = observedAtMs,
                    unitPriceCopper = priceCopper,
                    listedQuantity = 4
                )
            ),
            retentionNowMs = observedAtMs
        )
    }

    @Test
    fun switchingItemsRapidly_slowFirstItemCompletingAfterSecond_keepsSecondItemHistory() = runRaceTest { dispatcher ->
        val nowMs = 1_750_000_000_000L
        val harness = createHarness("item_switch", dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val euNormalHorde = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 7067, 20_000L, nowMs - 60_000L, "s1")
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13468, 400_000L, nowMs - 60_000L, "s2")

            // Open Item A (7067), hold its load open
            harness.vm.inspectMarketItem(7067)
            val loadA = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067)

            // Quickly switch to Item B (13468) before Item A completes
            harness.vm.inspectMarketItem(13468)
            val loadB = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 13468)

            // Finish Item B FIRST
            loadB.gate.complete(Unit)
            loadB.returned.await()
            awaitCondition { harness.vm.uiState.value.inspectedItemHistory?.itemId == 13468 }
            assertEquals(13468, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(400_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)

            // Finish Item A SECOND (out of order)
            loadA.gate.complete(Unit)
            loadA.returned.await()
            settleMainLooper()

            // User must still see Item B's history, never Item A's stale result
            assertEquals(13468, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(13468, harness.vm.uiState.value.inspectedItemHistory?.itemId)
            assertEquals(euNormalHorde, harness.vm.uiState.value.inspectedItemHistory?.marketKey)
            assertEquals(400_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    @Test
    fun switchingMarketsRapidlyForSameItem_slowFirstMarketCompletingAfterSecond_keepsSecondMarketHistory() = runRaceTest { dispatcher ->
        val nowMs = 1_750_000_000_000L
        val harness = createHarness("market_switch", dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val market1 = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            val market2 = marketHistoryKey(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 7067, 20_000L, nowMs - 60_000L, "m1")
            seedItemPrice(harness.store, WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE, 7067, 55_000L, nowMs - 60_000L, "m2")

            // Open Item 7067 in Market 1, hold Market 1 load pending
            harness.vm.inspectMarketItem(7067)
            val loadMarket1 = harness.store.awaitPendingLoad(testScheduler, market1, 7067)

            // Switch to Market 2 while the same item sheet stays open
            harness.vm.updateRegionRulesetFaction(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
            val loadMarket2 = harness.store.awaitPendingLoad(testScheduler, market2, 7067)

            // Complete Market 2 FIRST
            loadMarket2.gate.complete(Unit)
            loadMarket2.returned.await()
            awaitCondition { harness.vm.uiState.value.inspectedItemHistory?.marketKey == market2 }
            assertEquals(7067, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(market2, harness.vm.uiState.value.inspectedItemHistory?.marketKey)
            assertEquals(55_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)

            // Complete Market 1 SECOND (out of order)
            loadMarket1.gate.complete(Unit)
            loadMarket1.returned.await()
            settleMainLooper()

            // Displayed history must stay locked to Market 2
            assertEquals(7067, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(market2, harness.vm.uiState.value.inspectedItemHistory?.marketKey)
            assertEquals(55_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    @Test
    fun closingSheetWhileHistoryLoadPending_loadCompletingAfterDismiss_keepsSheetDismissedAndHistoryNull() = runRaceTest { dispatcher ->
        val nowMs = 1_750_000_000_000L
        val harness = createHarness("dismiss_race", dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val euNormalHorde = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 7067, 20_000L, nowMs - 60_000L, "d1")

            // Open Item 7067 and hold load pending
            harness.vm.inspectMarketItem(7067)
            val pending = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067)

            // Dismiss the sheet while load is still in flight
            harness.vm.inspectMarketItem(null)
            awaitCondition { harness.vm.uiState.value.inspectingMarketItemId == null }
            assertNull(harness.vm.uiState.value.inspectedItemHistory)

            // Complete the pending load AFTER dismissal
            pending.gate.complete(Unit)
            pending.returned.await()
            settleMainLooper()

            // Sheet stays dismissed and history remains null
            assertNull(harness.vm.uiState.value.inspectingMarketItemId)
            assertNull(harness.vm.uiState.value.inspectedItemHistory)
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    @Test
    fun marketRefreshReloadCompletingAfterItemSwitch_neverOverwritesNewerItemHistory() = runRaceTest { dispatcher ->
        val nowMs = 1_750_000_000_000L
        val harness = createHarness("refresh_reload_race", dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val euNormalHorde = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 7067, 20_000L, nowMs - 120_000L, "r0")
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13468, 400_000L, nowMs - 120_000L, "r1")

            // Inspect 7067 and let initial load finish
            harness.vm.inspectMarketItem(7067)
            val initial7067 = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067, occurrence = 1)
            initial7067.gate.complete(Unit)
            initial7067.returned.await()
            awaitCondition { harness.vm.uiState.value.inspectedItemHistory?.itemId == 7067 }

            // Trigger a fresh verified market sync that records new price for 7067 and reloads open item history
            harness.bundles.addLast(
                MarketFetchBundle(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    items = mapOf(
                        7067 to MarketItemSnapshot(
                            itemId = 7067,
                            name = "Elemental Earth",
                            category = "Trade Goods",
                            rarity = ItemRarity.COMMON,
                            minBuyoutCopper = 30_000L,
                            marketAvg7dCopper = 24_000L,
                            quantity = 8,
                            volatilityPct = 10.0,
                            pctVsAvg = 25.0,
                            dealScore = null,
                            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                            observedAtEpochMs = nowMs,
                            observedRegion = WowRegion.EU,
                            observedRuleset = WowRuleset.Normal,
                            isStale = false,
                            isCarriedForward = false,
                            sourceLabel = "AHledger"
                        )
                    ),
                    sourceSummary = "AHledger · EU Normal",
                    lastSyncedEpochMs = nowMs,
                    isLiveApi = true,
                    refreshFailed = false,
                    diagnostics = MarketRefreshDiagnostics(
                        outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        playerSummary = "Verified",
                        technicalDetails = "HTTP 200",
                        endpointLabel = "AHledger",
                        httpStatus = 200,
                        usableQuoteCount = 1,
                        attemptedAtEpochMs = nowMs
                    ),
                    faction = WowFaction.HORDE,
                    isFreshFeedObservation = true,
                    snapshotKey = "fresh-sync-1"
                )
            )
            harness.vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            val refreshReload7067 = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067, occurrence = 2)

            // Switch to item 13468 while the background sync reload for 7067 is still pending
            harness.vm.inspectMarketItem(13468)
            val load13468 = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 13468)
            load13468.gate.complete(Unit)
            load13468.returned.await()
            awaitCondition { harness.vm.uiState.value.inspectedItemHistory?.itemId == 13468 }

            // Now release the stale refresh reload for 7067
            refreshReload7067.gate.complete(Unit)
            refreshReload7067.returned.await()
            settleMainLooper()

            assertEquals(13468, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(13468, harness.vm.uiState.value.inspectedItemHistory?.itemId)
            assertEquals(400_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    @Test
    fun syncReloadWhileSameItemOpen_slowInitialReadDeliveredAfterSync_keepsNewestPriceHistory() = runRaceTest { dispatcher ->
        val nowMs = 1_750_000_000_000L
        val harness = createHarness("sync_reload_same_item", dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val euNormalHorde = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            // 1. Seed initial observation (20,000c)
            seedItemPrice(harness.store, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 7067, 20_000L, nowMs - 60_000L, "initial-sync")

            // 2. Open item 7067; its initial read captures the old 20,000c data before the sync
            harness.vm.inspectMarketItem(7067)
            val initialLoad = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067, occurrence = 1)
            val oldCaptured = initialLoad.capturedResult.await()
            assertEquals("Initial load must capture old price before the sync", 20_000L, oldCaptured?.latestQuote?.unitPriceCopper)

            // 3. Keep initialLoad delivery gated/delayed. Sync a newer price (30,000c) for the same item in the same market
            harness.bundles.addLast(
                MarketFetchBundle(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    items = mapOf(
                        7067 to MarketItemSnapshot(
                            itemId = 7067,
                            name = "Elemental Earth",
                            category = "Trade Goods",
                            rarity = ItemRarity.COMMON,
                            minBuyoutCopper = 30_000L,
                            marketAvg7dCopper = 24_000L,
                            quantity = 8,
                            volatilityPct = 10.0,
                            pctVsAvg = 25.0,
                            dealScore = null,
                            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                            observedAtEpochMs = nowMs,
                            observedRegion = WowRegion.EU,
                            observedRuleset = WowRuleset.Normal,
                            isStale = false,
                            isCarriedForward = false,
                            sourceLabel = "AHledger"
                        )
                    ),
                    sourceSummary = "AHledger · EU Normal",
                    lastSyncedEpochMs = nowMs,
                    isLiveApi = true,
                    refreshFailed = false,
                    diagnostics = MarketRefreshDiagnostics(
                        outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        playerSummary = "Verified",
                        technicalDetails = "HTTP 200",
                        endpointLabel = "AHledger",
                        httpStatus = 200,
                        usableQuoteCount = 1,
                        attemptedAtEpochMs = nowMs
                    ),
                    faction = WowFaction.HORDE,
                    isFreshFeedObservation = true,
                    snapshotKey = "fresh-sync-same-item"
                )
            )
            harness.vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            val syncReload = harness.store.awaitPendingLoad(testScheduler, euNormalHorde, 7067, occurrence = 2)

            // 4. Let the fresh sync reload finish and display first
            syncReload.gate.complete(Unit)
            syncReload.returned.await()
            awaitCondition {
                harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper == 30_000L
            }
            assertEquals(7067, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(30_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)

            // 5. Deliver the captured old result (20,000c) now
            initialLoad.gate.complete(Unit)
            initialLoad.returned.await()
            settleMainLooper()

            // 6. Assert that the newest price (30,000c) and chart history are still displayed
            assertEquals(7067, harness.vm.uiState.value.inspectingMarketItemId)
            assertEquals(euNormalHorde, harness.vm.uiState.value.inspectedItemHistory?.marketKey)
            assertEquals(30_000L, harness.vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    private fun verifiedBundle(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        itemId: Int,
        itemName: String,
        priceCopper: Long,
        nowMs: Long,
        snapshotKey: String
    ): MarketFetchBundle = MarketFetchBundle(
        region = region,
        ruleset = ruleset,
        items = mapOf(
            itemId to MarketItemSnapshot(
                itemId = itemId,
                name = itemName,
                category = "Trade Goods",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = priceCopper,
                marketAvg7dCopper = null,
                quantity = 6,
                volatilityPct = 10.0,
                pctVsAvg = null,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedAtEpochMs = nowMs,
                observedRegion = region,
                observedRuleset = ruleset,
                isStale = false,
                isCarriedForward = false,
                sourceLabel = "AHledger"
            )
        ),
        sourceSummary = "AHledger · ${region.code} ${ruleset.apiName}",
        lastSyncedEpochMs = nowMs,
        isLiveApi = true,
        refreshFailed = false,
        diagnostics = MarketRefreshDiagnostics(
            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
            region = region,
            ruleset = ruleset,
            playerSummary = "Verified",
            technicalDetails = "HTTP 200",
            endpointLabel = "AHledger",
            httpStatus = 200,
            usableQuoteCount = 1,
            attemptedAtEpochMs = nowMs
        ),
        faction = faction,
        isFreshFeedObservation = true,
        snapshotKey = snapshotKey
    )

    private suspend fun TestScope.runSlowMarketAReleaseRace(
        dispatcher: TestDispatcher,
        tag: String,
        lateFailure: Throwable?
    ) {
        val nowMs = 1_750_000_000_000L
        val hourMs = 60L * 60_000L
        val harness = createHarness(tag, dispatcher, nowMs)
        val uiJob = backgroundScope.launch(dispatcher) { harness.vm.uiState.collect() }
        try {
            val marketA = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            val marketB = marketHistoryKey(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)

            // Watch both items without a captured baseline so Watch radar evaluates against 1-week history
            harness.personalStore.saveWatchedItem(
                WatchedItemRecord(
                    itemId = 7067,
                    itemName = "Elemental Earth",
                    baselineBuyoutCopper = null,
                    watchedAtEpochMs = nowMs - 7 * 24 * hourMs,
                    sourceKind = WatchSourceKind.MARKET
                )
            )
            harness.personalStore.saveWatchedItem(
                WatchedItemRecord(
                    itemId = 12811,
                    itemName = "Righteous Orb",
                    baselineBuyoutCopper = null,
                    watchedAtEpochMs = nowMs - 7 * 24 * hourMs,
                    sourceKind = WatchSourceKind.MARKET
                )
            )

            // Seed 4 historical quotes within the default 1-week window for both Market A and Market B
            for (i in 1..4) {
                seedItemPrice(
                    harness.store,
                    WowRegion.EU,
                    WowRuleset.Normal,
                    WowFaction.HORDE,
                    itemId = 7067,
                    priceCopper = 100_000L,
                    observedAtMs = nowMs - (6 - i) * 6 * hourMs,
                    snapshotKey = "a_seed_$i"
                )
                seedItemPrice(
                    harness.store,
                    WowRegion.US,
                    WowRuleset.PvP,
                    WowFaction.ALLIANCE,
                    itemId = 12811,
                    priceCopper = 400_000L,
                    observedAtMs = nowMs - (6 - i) * 6 * hourMs,
                    snapshotKey = "b_seed_$i"
                )
            }

            harness.store.gateMarketWindowLoads = true

            // 1. Trigger Market A sync and hold A's weekly history load open
            harness.bundles.addLast(
                verifiedBundle(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    itemId = 7067,
                    itemName = "Elemental Earth",
                    priceCopper = 60_000L,
                    nowMs = nowMs,
                    snapshotKey = "a_live"
                )
            )
            harness.vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            val loadA = harness.store.awaitPendingWindowLoad(testScheduler, marketA)
            assertEquals(nowMs - PriceHistoryPeriod.ONE_WEEK.windowMs, loadA.minObservedAtEpochMs)

            // 2. Switch to Market B while A's history request is still pending
            harness.bundles.addLast(
                verifiedBundle(
                    region = WowRegion.US,
                    ruleset = WowRuleset.PvP,
                    faction = WowFaction.ALLIANCE,
                    itemId = 12811,
                    itemName = "Righteous Orb",
                    priceCopper = 580_000L,
                    nowMs = nowMs,
                    snapshotKey = "b_live"
                )
            )
            harness.vm.updateRegionRulesetFaction(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
            awaitCondition {
                harness.vm.uiState.value.region == WowRegion.US &&
                    harness.vm.uiState.value.ruleset == WowRuleset.PvP &&
                    harness.vm.uiState.value.faction == WowFaction.ALLIANCE
            }
            // Release any offline cache-hydration window load for Market B before explicit manual refresh
            harness.store.pendingWindowLoads.filter { it.marketKey == marketB }.forEach {
                it.gate.complete(Unit)
                harness.store.pendingWindowLoads.remove(it)
            }
            harness.vm.refreshMarketAndNews(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
            val loadB = harness.store.awaitPendingWindowLoad(testScheduler, marketB)
            assertEquals(nowMs - PriceHistoryPeriod.ONE_WEEK.windowMs, loadB.minObservedAtEpochMs)

            // 3. Complete Market B first and verify B's weekly radar alert appears
            loadB.gate.complete(Unit)
            loadB.returned.await()
            awaitCondition {
                harness.vm.uiState.value.marketRadarSummary.alerts.any { it.itemId == 12811 }
            }
            val beforeRelease = harness.vm.uiState.value.marketRadarSummary
            assertEquals(1, beforeRelease.totalCount)
            assertEquals(12811, beforeRelease.alerts.first().itemId)
            assertEquals(MarketAlertKind.SPIKE, beforeRelease.alerts.first().kind)

            // 4. Release slow Market A second (either late success or late failure)
            loadA.failOnRelease = lateFailure
            loadA.gate.complete(Unit)
            loadA.returned.await()
            settleMainLooper()

            // 5. Market B remains active and B's history stays available to the weekly radar
            assertEquals(WowRegion.US, harness.vm.uiState.value.region)
            assertEquals(WowRuleset.PvP, harness.vm.uiState.value.ruleset)
            assertEquals(WowFaction.ALLIANCE, harness.vm.uiState.value.faction)
            val afterRelease = harness.vm.uiState.value.marketRadarSummary
            assertEquals(1, afterRelease.totalCount)
            assertEquals(12811, afterRelease.alerts.first().itemId)
            assertEquals(MarketAlertKind.SPIKE, afterRelease.alerts.first().kind)

            // Re-evaluating the radar via preference update still sees B's 1-week history
            harness.vm.setMarketAlertSensitivity(MarketAlertSensitivity.CONSERVATIVE)
            awaitCondition {
                harness.vm.uiState.value.marketRadarSummary.sensitivity == MarketAlertSensitivity.CONSERVATIVE
            }
            assertEquals(1, harness.vm.uiState.value.marketRadarSummary.pinnedCount)
            assertTrue(
                harness.vm.uiState.value.marketRadarSummary.alerts.any {
                    it.itemId == 12811 && it.kind == MarketAlertKind.SPIKE && it.isPinned
                }
            )
        } finally {
            uiJob.cancel()
            harness.close(context)
        }
    }

    @Test
    fun switchingMarketsWhileWeeklyRadarHistoryPending_slowFirstMarketSucceedingLate_keepsSecondMarketHistoryForRadar() = runRaceTest { dispatcher ->
        runSlowMarketAReleaseRace(
            dispatcher = dispatcher,
            tag = "radar_window_late_success",
            lateFailure = null
        )
    }

    @Test
    fun switchingMarketsWhileWeeklyRadarHistoryPending_slowFirstMarketFailingLate_keepsSecondMarketHistoryForRadar() = runRaceTest { dispatcher ->
        runSlowMarketAReleaseRace(
            dispatcher = dispatcher,
            tag = "radar_window_late_failure",
            lateFailure = IllegalStateException("Simulated slow history failure for Market A")
        )
    }
}
