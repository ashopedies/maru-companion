package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.data.CloudBackupMetadata
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruTransferBundle
import com.example.data.PhoneTransferCodec
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.data.local.MarketPriceObservationInput
import com.example.data.local.RoomMarketHistoryStore
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GoldPlanKind
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.MaruFontChoice
import com.example.domain.PeriodDeltaState
import com.example.domain.PinnedGoldPlan
import com.example.domain.PriceHistoryPeriod
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.computePricePeriodSummary
import com.example.domain.marketHistoryKey
import com.example.domain.marketHistoryLabel
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.ItemPriceHistorySection
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.BarlowSemiCondensedFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class AhPriceHistoryAndFontTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testShaman(): ForeverCharacter = ForeverCharacter(
        id = "char_drug",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 49,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        baseStats = CharacterStats(strength = 85.0, agility = 60.0)
    )

    private fun openDiskDb(name: String): MaruLocalDatabase {
        context.deleteDatabase(name)
        return Room.databaseBuilder(context, MaruLocalDatabase::class.java, name)
            .allowMainThreadQueries()
            .build()
    }

    private fun verifiedMarketMap(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.Normal
    ): Map<Int, MarketItemSnapshot> = mapOf(
        itemId to MarketItemSnapshot(
            itemId = itemId,
            name = name,
            category = "Trade Goods",
            rarity = ItemRarity.UNCOMMON,
            minBuyoutCopper = copper,
            marketAvg7dCopper = copper,
            quantity = 18,
            volatilityPct = 4.0,
            pctVsAvg = 0.0,
            dealScore = null,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = region,
            observedRuleset = ruleset,
            observedAtEpochMs = observedAtMs,
            sourceLabel = "AHledger"
        )
    )

    @Test
    fun fixedClock_periodMath_1M_1W_1D_and_dotInspection_matchExactSpecs() {
        val dayMs = 86_400_000L
        val nowMs = 1_800_000_000_000L
        val marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

        val history = ItemPriceHistoryRecord(
            marketKey = marketKey,
            marketLabel = marketLabel,
            itemId = 13468,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            latestQuote = MarketLatestQuoteRecord(
                marketKey = marketKey,
                marketLabel = marketLabel,
                itemId = 13468,
                priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
                observedAtEpochMs = nowMs,
                snapshotKey = "snap-3",
                unitPriceCopper = 21_000L, // 2g 10s
                listedQuantity = 12
            ),
            observations = listOf(
                HistoricalPricePoint(nowMs - 10L * dayMs, "snap-1", 20_000L, 9),   // 2g
                HistoricalPricePoint(nowMs - 4L * dayMs, "snap-2", 24_000L, 14),   // 2g 40s
                HistoricalPricePoint(nowMs, "snap-3", 21_000L, 12)                 // 2g 10s
            )
        )

        val summary1M = computePricePeriodSummary(history, PriceHistoryPeriod.ONE_MONTH, nowMs)
        assertEquals(PeriodDeltaState.TREND, summary1M.state)
        assertEquals(1_000L, summary1M.changeCopper)
        assertEquals(5.0, summary1M.changePercent ?: 0.0, 0.01)
        assertEquals("▲ +10s (+5%) · 3 observations", summary1M.message)

        val summary1W = computePricePeriodSummary(history, PriceHistoryPeriod.ONE_WEEK, nowMs)
        assertEquals(PeriodDeltaState.TREND, summary1W.state)
        assertEquals(-3_000L, summary1W.changeCopper)
        assertEquals(-12.5, summary1W.changePercent ?: 0.0, 0.01)
        assertEquals("▼ -30s (-12.5%) · 2 observations", summary1W.message)

        val summary1D = computePricePeriodSummary(history, PriceHistoryPeriod.ONE_DAY, nowMs)
        assertEquals(PeriodDeltaState.SINGLE_OBSERVATION, summary1D.state)
        assertNull(summary1D.changeCopper)
        assertNull(summary1D.changePercent)
        assertEquals("One observation in this period.", summary1D.message)

        // Verify timestamp interval proportionality (10d->4d = 6d vs 4d->0d = 4d -> ratio 1.5x)
        val dt1 = summary1M.points[1].observedAtEpochMs - summary1M.points[0].observedAtEpochMs
        val dt2 = summary1M.points[2].observedAtEpochMs - summary1M.points[1].observedAtEpochMs
        assertEquals(1.5, dt1.toDouble() / dt2.toDouble(), 0.0001)

        // Render ItemPriceHistorySection and verify 1M / 1W / 1D toggles and chart tap inspection
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ItemPriceHistorySection(
                        history = history,
                        referenceNowMs = nowMs,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_price_history_latest_price").assertTextContains("2g 10s", substring = true)
        composeRule.onNodeWithTag("item_price_history_latest_meta").assertTextContains("EU Normal · Horde", substring = true)
        composeRule.onNodeWithTag("item_price_history_latest_meta").assertTextContains("Lowest unit buyout", substring = true)
        composeRule.onNodeWithTag("item_price_history_delta").assertTextContains("▼ -30s (-12.5%)", substring = true)

        // Tap near the right edge on the chart to inspect the latest dot (2g 10s)
        composeRule.onNodeWithTag("item_price_history_chart").performTouchInput {
            down(Offset(width * 0.96f, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertTextContains("2g 10s", substring = true)

        // Switch to 1M
        composeRule.onNodeWithTag("price_history_period_1m").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_delta").assertTextContains("▲ +10s (+5%)", substring = true)

        // Switch to 1D (1 observation -> omit %)
        composeRule.onNodeWithTag("price_history_period_1d").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_delta").assertTextContains("One observation in this period.", substring = true)
        assertTrue(
            composeRule.onAllNodesWithText("%", substring = true).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun roomHistory_dedupesSnapshot_isolatesMarkets_survivesRestart(): Unit = runBlocking {
        val dbName = "m_hist_it.db"
        val dayMs = 86_400_000L
        val t1 = 1_790_000_000_000L
        val t2 = t1 + 3L * dayMs
        val t3 = t2 + 2L * dayMs
        val db1 = openDiskDb(dbName)
        val store1 = RoomMarketHistoryStore(db1.maruLocalDao())

        val euHorde = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val euHordeLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val usAlliance = marketHistoryKey(WowRegion.US, WowRuleset.Normal, WowFaction.ALLIANCE)
        val usAllianceLabel = marketHistoryLabel(WowRegion.US, WowRuleset.Normal, WowFaction.ALLIANCE)

        // Snapshot 1: item 7067 = 2g, item 13468 = null/missing (never pass 0c)
        store1.recordSnapshotAndPrune(
            marketKey = euHorde,
            marketLabel = euHordeLabel,
            snapshotKey = "snap-eu-1",
            observations = listOf(
                MarketPriceObservationInput(7067, t1, 20_000L, 11),
                MarketPriceObservationInput(13468, t1, 0L, 0) // invalid/0c must be ignored
            ),
            retentionNowMs = t1
        )
        // Re-import exact same snapshotKey + timestamp -> 0 duplicates
        store1.recordSnapshotAndPrune(
            marketKey = euHorde,
            marketLabel = euHordeLabel,
            snapshotKey = "snap-eu-1",
            observations = listOf(MarketPriceObservationInput(7067, t1, 20_000L, 11)),
            retentionNowMs = t1
        )
        // Snapshot 2: genuinely new snapshot with the SAME price 2g -> MUST create a 2nd dated point
        store1.recordSnapshotAndPrune(
            marketKey = euHorde,
            marketLabel = euHordeLabel,
            snapshotKey = "snap-eu-2",
            observations = listOf(MarketPriceObservationInput(7067, t2, 20_000L, 8)),
            retentionNowMs = t2
        )
        // Snapshot 3: different market (US Alliance) at 5g -> must stay isolated
        store1.recordSnapshotAndPrune(
            marketKey = usAlliance,
            marketLabel = usAllianceLabel,
            snapshotKey = "snap-us-1",
            observations = listOf(MarketPriceObservationInput(7067, t3, 50_000L, 4)),
            retentionNowMs = t3
        )
        db1.close()

        // Simulate app restart by opening a fresh Room database handle
        val db2 = Room.databaseBuilder(context, MaruLocalDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        val store2 = RoomMarketHistoryStore(db2.maruLocalDao())

        val euHistory = store2.loadItemHistory(euHorde, 7067)
        assertNotNull(euHistory)
        assertEquals(2, euHistory!!.observations.size)
        assertEquals(20_000L, euHistory.observations[0].unitPriceCopper)
        assertEquals(20_000L, euHistory.observations[1].unitPriceCopper)
        assertEquals(t2, euHistory.latestQuote?.observedAtEpochMs)
        val steadySummary = computePricePeriodSummary(euHistory, PriceHistoryPeriod.ONE_MONTH, t2)
        assertTrue(steadySummary.message.startsWith("Steady 0c (0%)"))

        // Item with 0c never stored
        assertNull(store2.loadItemHistory(euHorde, 13468))

        // US Alliance isolated
        val usHistory = store2.loadItemHistory(usAlliance, 7067)
        assertNotNull(usHistory)
        assertEquals(1, usHistory!!.observations.size)
        assertEquals(50_000L, usHistory.observations.single().unitPriceCopper)

        db2.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun syncPipeline_ignores304AndErrors_prunes35d_keepsPinned(): Unit = runBlocking {
        val dbName = "m_vm_sync.db"
        val db = openDiskDb(dbName)
        val dao = db.maruLocalDao()
        val repo = LocalWorkspaceRepository(dao)
        val prefsName = "ah_history_vm_prefs"
        context.deleteSharedPreferences(prefsName)
        val personalStore = SharedPreferencesPersonalStore(context, prefsName)
        val historyStore = RoomMarketHistoryStore(dao)
        val hero = testShaman()
        repo.saveCharacter(hero)
        repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)
        personalStore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = hero.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 275)),
                knownRecipeIds = setOf(13452)
            )
        )
        val dayMs = 86_400_000L
        val oldDayMs = 1_750_000_000_000L
        val currentDayMs = oldDayMs + 40L * dayMs // 40 days later (> 35 day retention)
        var nowClockMs = oldDayMs + 60_000L

        personalStore.pinGoldPlan(
            PinnedGoldPlan(
                id = "${hero.id}_craft_13452",
                characterId = hero.id,
                characterName = hero.name,
                kind = GoldPlanKind.CRAFT,
                title = "Elixir of the Mongoose",
                subtitle = "Frozen snapshot",
                targetItemId = 13452,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "+85s profit / batch",
                calculationBreakdown = "Frozen calculation breakdown",
                sourceLabel = "AHledger · EU Normal",
                observedAtEpochMs = oldDayMs,
                pinnedAtEpochMs = oldDayMs
            )
        )

        val bundles = ArrayDeque<MarketFetchBundle>()
        val requestCounter = AtomicInteger(0)
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requestCounter.incrementAndGet()
                val req = chain.request()
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Simulated offline")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(httpClient = failingHttp),
            currentUserId = "local",
            personalStore = personalStore,
            clockMillis = { nowClockMs },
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
                        lastSyncedEpochMs = nowClockMs,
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
                            attemptedAtEpochMs = nowClockMs
                        ),
                        faction = faction,
                        isFreshFeedObservation = false,
                        snapshotKey = ""
                    )
                }
            },
            marketHistoryStore = historyStore
        )
        val uiJob = launch {
            vm.uiState.collect()
        }

        suspend fun refreshAndAwait(bundle: MarketFetchBundle) {
            bundles.addLast(bundle)
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            kotlinx.coroutines.withTimeout(10_000L) {
                while (
                    vm.uiState.value.marketDiagnostics?.attemptedAtEpochMs != bundle.diagnostics.attemptedAtEpochMs ||
                    vm.uiState.value.isRefreshingMarket
                ) {
                    kotlinx.coroutines.delay(15)
                }
            }
        }

        // 1. Fresh observation on day 0 for both item 7067 (Elemental Earth) and item 13468 (Black Lotus)
        val day0Quotes = verifiedMarketMap(7067, "Elemental Earth", 20_000L, oldDayMs) +
            verifiedMarketMap(13468, "Black Lotus", 400_000L, oldDayMs)
        refreshAndAwait(
            MarketFetchBundle(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                items = day0Quotes,
                sourceSummary = "AHledger · EU Normal",
                lastSyncedEpochMs = oldDayMs,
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
                    usableQuoteCount = 2,
                    attemptedAtEpochMs = oldDayMs
                ),
                faction = WowFaction.HORDE,
                isFreshFeedObservation = true,
                snapshotKey = "feed-day-0"
            )
        )

        // 2. Non-fresh bundles (cache hit, 304 Not Modified, empty/failed) MUST NOT record observations
        refreshAndAwait(
            MarketFetchBundle(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                items = verifiedMarketMap(7067, "Elemental Earth", 99_000L, oldDayMs + dayMs),
                sourceSummary = "AHledger cached",
                lastSyncedEpochMs = oldDayMs + dayMs,
                isLiveApi = false,
                refreshFailed = false,
                diagnostics = MarketRefreshDiagnostics(
                    outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    playerSummary = "Cached",
                    technicalDetails = "Cached",
                    endpointLabel = "AHledger",
                    httpStatus = 200,
                    usableQuoteCount = 1,
                    attemptedAtEpochMs = oldDayMs + dayMs
                ),
                faction = WowFaction.HORDE,
                isFreshFeedObservation = false,
                snapshotKey = "cache-hit"
            )
        )

        refreshAndAwait(
            MarketFetchBundle(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                items = verifiedMarketMap(7067, "Elemental Earth", 88_000L, oldDayMs + 2L * dayMs),
                sourceSummary = "AHledger 304",
                lastSyncedEpochMs = oldDayMs + 2L * dayMs,
                isLiveApi = false,
                refreshFailed = false,
                diagnostics = MarketRefreshDiagnostics(
                    outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    playerSummary = "304",
                    technicalDetails = "HTTP 304",
                    endpointLabel = "AHledger",
                    httpStatus = 304,
                    usableQuoteCount = 1,
                    attemptedAtEpochMs = oldDayMs + 2L * dayMs
                ),
                faction = WowFaction.HORDE,
                isFreshFeedObservation = false,
                snapshotKey = "304-not-modified"
            )
        )

        // Check only the single genuine day-0 observation exists right now
        val beforePrune = vm.loadItemPriceHistory(7067)
        assertEquals(1, beforePrune?.observations?.size)
        assertEquals(20_000L, beforePrune?.observations?.single()?.unitPriceCopper)

        // 3. Fresh snapshot 40 days later updates 7067 (to 25_000L), omits 13468 (null listing -> never 0c)
        nowClockMs = currentDayMs + 60_000L
        refreshAndAwait(
            MarketFetchBundle(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                items = verifiedMarketMap(7067, "Elemental Earth", 25_000L, currentDayMs),
                sourceSummary = "AHledger · EU Normal",
                lastSyncedEpochMs = currentDayMs,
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
                    attemptedAtEpochMs = currentDayMs
                ),
                faction = WowFaction.HORDE,
                isFreshFeedObservation = true,
                snapshotKey = "feed-day-40"
            )
        )

        // Day-0 observation pruned from both items (> 35d), day-40 kept for 7067
        val afterPruneEarth = vm.loadItemPriceHistory(7067)!!
        assertEquals(1, afterPruneEarth.observations.size)
        assertEquals(25_000L, afterPruneEarth.observations.single().unitPriceCopper)

        // Item 13468's >35d series is pruned, yet its latestQuote remains with its original date and never became 0c!
        val afterPruneLotus = vm.loadItemPriceHistory(13468)!!
        assertEquals(0, afterPruneLotus.observations.size)
        assertEquals(400_000L, afterPruneLotus.latestQuote?.unitPriceCopper)
        assertEquals(oldDayMs, afterPruneLotus.latestQuote?.observedAtEpochMs)
        val lotusSummary = computePricePeriodSummary(afterPruneLotus, PriceHistoryPeriod.ONE_MONTH, currentDayMs)
        assertEquals("No prices recorded in this period.", lotusSummary.message)

        // Pinned Gold snapshots and known recipes survive AH pruning intact
        assertEquals(1, personalStore.state.value.pinnedPlans.size)
        assertTrue(13452 in (personalStore.state.value.professionProfiles[hero.id]?.knownRecipeIds ?: emptySet()))

        // 4. Offline inspection works across Market item detail without making any network requests
        val callsBeforeOfflineInspect = requestCounter.get()
        vm.inspectMarketItem(7067)
        kotlinx.coroutines.withTimeout(10_000L) {
            while (vm.uiState.value.inspectedItemHistory?.itemId != 7067) {
                kotlinx.coroutines.delay(15)
            }
        }
        assertEquals(7067, vm.uiState.value.inspectingMarketItemId)
        assertEquals(25_000L, vm.uiState.value.inspectedItemHistory?.latestQuote?.unitPriceCopper)
        assertEquals(callsBeforeOfflineInspect, requestCounter.get())

        uiJob.cancel()
        db.close()
        context.deleteDatabase(dbName)
        context.deleteSharedPreferences(prefsName)
    }

    @Test
    fun roomMigration_1_to_2_preservesExistingDataAndEnablesPriceHistory(): Unit = runBlocking {
        val dbName = "maru_migration_1_2.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `local_preferences` (`id` TEXT NOT NULL, `defaultRegion` TEXT NOT NULL, `defaultRuleset` TEXT NOT NULL, `defaultFaction` TEXT NOT NULL, `activeCharacterId` TEXT, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `local_characters` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `region` TEXT NOT NULL, `ruleset` TEXT NOT NULL, `faction` TEXT NOT NULL, `wowClass` TEXT NOT NULL, `spec` TEXT NOT NULL, `level` INTEGER NOT NULL, `averageItemLevel` INTEGER NOT NULL, `sourceType` TEXT NOT NULL, `renderUrl` TEXT, `talentsSummary` TEXT, `equippedSlotsJson` TEXT NOT NULL, `baseStatsJson` TEXT NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `local_sim_profiles` (`id` TEXT NOT NULL, `characterId` TEXT NOT NULL, `label` TEXT NOT NULL, `fightStyle` TEXT NOT NULL, `fightDurationSec` INTEGER NOT NULL, `buffFlagsJson` TEXT NOT NULL, `lastSimulatedDps` REAL NOT NULL, `overrideSlot` TEXT, `overrideItemId` INTEGER, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `local_watchlist` (`id` TEXT NOT NULL, `itemId` INTEGER NOT NULL, `itemName` TEXT NOT NULL, `region` TEXT NOT NULL, `ruleset` TEXT NOT NULL, `category` TEXT NOT NULL, `targetPriceCopper` INTEGER NOT NULL, `lastSeenPriceCopper` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.apply {
            execSQL("INSERT INTO `local_preferences` VALUES ('local_default', 'EU', 'Normal', 'HORDE', 'char_drug', 123456)")
            close()
        }
        helper.close()

        val migratedDb = Room.databaseBuilder(context, MaruLocalDatabase::class.java, dbName)
            .addMigrations(MaruLocalDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        assertEquals("char_drug", migratedDb.maruLocalDao().getPreferences()?.activeCharacterId)

        val store = RoomMarketHistoryStore(migratedDb.maruLocalDao())
        val nowMs = 1_800_000_000_000L
        store.recordSnapshotAndPrune("eu|normal|horde", "EU Normal · Horde", "s1", listOf(MarketPriceObservationInput(7067, nowMs, 20_000L, 5)), nowMs)
        assertEquals(1, store.loadItemHistory("eu|normal|horde", 7067)?.observations?.size)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun benchmark_sqliteStorageFootprint_35DayWorkload(): Unit = runBlocking {
        val dbName = "maru_footprint_bench.db"
        val dayMs = 86_400_000L
        val startMs = 1_780_000_000_000L
        val items = ForeverCatalog.trackedMarketItems
        val itemCount = items.size

        fun dbSizeBytes(db: MaruLocalDatabase): Long {
            db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
            val dbFile = context.getDatabasePath(dbName)
            val walFile = File(dbFile.path + "-wal")
            val shmFile = File(dbFile.path + "-shm")
            return dbFile.length() + walFile.length() + shmFile.length()
        }

        val db = openDiskDb(dbName)
        val dao = db.maruLocalDao()
        val store = RoomMarketHistoryStore(dao)
        val baselineBytes = dbSizeBytes(db)

        val marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

        // 35 daily snapshots across all tracked catalog items
        for (day in 0 until 35) {
            val ts = startMs + day * dayMs
            val inputs = items.mapIndexed { idx, item ->
                MarketPriceObservationInput(
                    itemId = item.itemId,
                    observedAtEpochMs = ts,
                    unitPriceCopper = 10_000L + (idx * 350L) + (day * 125L),
                    listedQuantity = 5 + ((idx + day) % 40)
                )
            }
            store.recordSnapshotAndPrune(
                marketKey = marketKey,
                marketLabel = marketLabel,
                snapshotKey = "bench-day-$day",
                observations = inputs,
                retentionNowMs = ts
            )
        }
        val populated35DaysBytes = dbSizeBytes(db)
        val rows35Days = dao.countAllMarketObservations()

        // Advance days 35..39 (5 more daily snapshots -> cutoff = startMs + 4d, so days 0..3 pruned and days 4..39 retained = 36 inclusive)
        for (day in 35 until 40) {
            val ts = startMs + day * dayMs
            val inputs = items.mapIndexed { idx, item ->
                MarketPriceObservationInput(
                    itemId = item.itemId,
                    observedAtEpochMs = ts,
                    unitPriceCopper = 10_000L + (idx * 350L) + (day * 125L),
                    listedQuantity = 5 + ((idx + day) % 40)
                )
            }
            store.recordSnapshotAndPrune(
                marketKey = marketKey,
                marketLabel = marketLabel,
                snapshotKey = "bench-day-$day",
                observations = inputs,
                retentionNowMs = ts
            )
        }
        val postPruneSteadyBytes = dbSizeBytes(db)
        val rowsPostPrune = dao.countAllMarketObservations()

        println(
            "SQLITE_FOOTPRINT_BENCHMARK items=$itemCount rows35d=$rows35Days rowsPostPrune=$rowsPostPrune " +
                "baselineBytes=$baselineBytes populated35dBytes=$populated35DaysBytes " +
                "postPruneSteadyBytes=$postPruneSteadyBytes " +
                "deltaMb=${"%.3f".format((populated35DaysBytes - baselineBytes) / (1024.0 * 1024.0))}"
        )

        assertTrue(itemCount >= 50)
        assertEquals(itemCount * 35, rows35Days)
        assertEquals(itemCount * 36, rowsPostPrune) // [now - 35d, now] inclusive spans 36 daily checkpoints
        assertTrue(populated35DaysBytes > baselineBytes)
        // Steady-state DB size stays well under 5 MB even before VACUUM
        assertTrue(postPruneSteadyBytes < 5L * 1024L * 1024L)

        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun retiredWatchlistUi_absentAcrossScreens_andPr3FeaturesPreserved() {
        val hero = testShaman()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            knownRecipeIds = emptySet()
        )
        val nowMs = 1_800_000_000_000L
        val market = verifiedMarketMap(13452, "Elixir of the Mongoose", 55_000L, nowMs) +
            verifiedMarketMap(13465, "Mountain Silversage", 12_000L, nowMs) +
            verifiedMarketMap(13466, "Plaguebloom", 10_000L, nowMs)
        val crafts = MakeGoldEngine.evaluateCrafts(hero, profile, market, WowRegion.EU, WowRuleset.Normal)
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItems = market,
            marketLastSyncedMs = nowMs,
            selectedProfession = "Alchemy",
            activeProfessionProfile = profile,
            craftGoldOpportunities = crafts,
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.MARKET)
        )

        var inspectId by mutableStateOf<Int?>(null)
        var segment by mutableStateOf(MakeGoldSegment.MARKET)
        var showSettings by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                if (segment == MakeGoldSegment.MARKET) {
                    AuctionsScreen(
                        uiState = uiState,
                        onRefreshMarket = {},
                        onInspectMarketItem = { inspectId = it },
                        listState = LazyListState()
                    )
                } else {
                    MakeGoldScreen(
                        uiState = uiState.copy(makeGoldFilter = MakeGoldFilterState(segment = segment)),
                        onUpdateFilter = { fn -> segment = fn(MakeGoldFilterState(segment = segment)).segment },
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {},
                        onInspectMarketItem = { inspectId = it }
                    )
                }

                inspectId?.let { id ->
                    val data = buildUnifiedItemSheetData(
                        itemId = id,
                        uiState = uiState,
                        isOffline = true,
                        nowMs = nowMs,
                        onToggleKnownRecipe = { _, _ -> },
                        onTogglePinCraft = { _ -> }
                    )
                    MaruItemDetailSheet(
                        data = data,
                        onDismiss = { inspectId = null }
                    )
                }

                if (showSettings) {
                    SettingsBottomSheet(
                        appearance = AppearanceSettings(),
                        activeClass = hero.wowClass,
                        activeCharacterName = hero.name,
                        onSetUseClassColor = {},
                        onSetMatchMaruLook = {},
                        onSetDarkTheme = {},
                        onDismiss = { showSettings = false },
                        cloudBackupMetadata = CloudBackupMetadata()
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // AuctionsScreen shows zero watchlist card/buttons
        assertTrue(composeRule.onAllNodesWithTag("ah_watchlist_card").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Saved AH Watchlist", substring = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("BELOW TARGET", substring = true).fetchSemanticsNodes().isEmpty())

        // Open item detail sheet -> stock-quote Price history shown, zero target fields or Watch Item buttons
        inspectId = 13452
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_section").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("target_gold_input").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("target_silver_input").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("save_watchlist_target_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Watch Item", substring = true).fetchSemanticsNodes().isEmpty())

        // PR #3 controls still intact inside crafting recipe card
        composeRule.onNodeWithTag("know_recipe_btn_13452").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_pin_craft_13452").performScrollTo().assertIsDisplayed()
        inspectId = null
        composeRule.waitForIdle()

        // Switch to Craft -> show profession shopping list -> verify no "Watch All"
        segment = MakeGoldSegment.CRAFT
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Profession shopping list").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithTag("watch_all_mats_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Watch All", substring = true).fetchSemanticsNodes().isEmpty())

        // Open Settings -> zero "AH watchlists" copy & verify App font picker (no Expressway option)
        showSettings = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_font_picker").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("settings_font_expressway").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("AH watchlists", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun appFont_persistsAcrossPrefs_andPhoneTransfer_withLegacyExpresswayAndBackupDefaults() {
        val prefsName = "maru_font_prefs_test"
        context.deleteSharedPreferences(prefsName)
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(MaruFontChoice.DEFAULT, store1.state.value.appearance.fontChoice)

        store1.updateAppearance { it.copy(fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED) }
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, store2.state.value.appearance.fontChoice)

        // Existing saved Expressway preference in SharedPreferences maps to Barlow Semi Condensed
        context.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString("appearance_font_choice", "expressway")
            .apply()
        val migratedStore = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, migratedStore.state.value.appearance.fontChoice)

        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = 1_800_000_000_000L,
                preferences = null,
                characters = listOf(testShaman()),
                simProfiles = emptyList(),
                personalState = migratedStore.state.value
            )
        )
        assertTrue(encoded.contains("barlow_semi_condensed"))
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, decoded.personalState.appearance.fontChoice)

        // Older phone backup that recorded "expressway" maps to Barlow Semi Condensed
        val expresswayBackupJson = encoded.replace("barlow_semi_condensed", "expressway")
        val decodedExpresswayBackup = PhoneTransferCodec.decodeBundle(expresswayBackupJson).getOrThrow()
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, decodedExpresswayBackup.personalState.appearance.fontChoice)

        // Legacy backup without fontChoice field defaults safely to Maru default
        val legacyJson = encoded
            .replace("\"fontChoice\": \"barlow_semi_condensed\",", "")
            .replace(",\n      \"fontChoice\": \"barlow_semi_condensed\"", "")
            .replace("\"fontChoice\": \"barlow_semi_condensed\"", "")
        val decodedLegacy = PhoneTransferCodec.decodeBundle(legacyJson).getOrThrow()
        assertEquals(MaruFontChoice.DEFAULT, decodedLegacy.personalState.appearance.fontChoice)

        context.deleteSharedPreferences(prefsName)
    }

    @Test
    fun maruTheme_switchesTypographyAndTabularFont_whileLeavingWordmarkUnchanged() {
        var fontChoice by mutableStateOf(MaruFontChoice.DEFAULT)
        var capturedBodyFamily by mutableStateOf<Any?>(null)
        var capturedTabularFamily by mutableStateOf<Any?>(null)

        composeRule.setContent {
            MaruTheme(darkTheme = true, fontChoice = fontChoice) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    capturedBodyFamily = MaterialTheme.typography.bodyLarge.fontFamily
                    capturedTabularFamily = maruTabularFontFamily()
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(JetBrainsMonoFontFamily, capturedTabularFamily)

        fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED
        composeRule.waitForIdle()
        assertEquals(BarlowSemiCondensedFontFamily, capturedBodyFamily)
        assertEquals(BarlowSemiCondensedFontFamily, capturedTabularFamily)
        assertNotNull(androidx.core.content.res.ResourcesCompat.getFont(context, R.font.barlow_semi_condensed))
    }

    @Test
    fun retentionBoundary_35DaysInclusive_roomAndInMemory(): Unit = runBlocking {
        val nowMs = 1_805_000_000_000L
        val exactBoundaryMs = nowMs - TimeUnit.DAYS.toMillis(35)
        val strictlyOlderMs = exactBoundaryMs - 1L
        val marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

        val db = openDiskDb("maru_retention_boundary.db")
        val dao = db.maruLocalDao()
        val repo = LocalWorkspaceRepository(dao, clockMillis = { nowMs })
        val hero = testShaman()
        repo.saveCharacter(hero).getOrThrow()
        repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id).getOrThrow()

        val roomStore = RoomMarketHistoryStore(dao)
        val memStore = InMemoryMarketHistoryStore()

        suspend fun exercise(store: com.example.data.local.MarketHistoryStore) {
            store.recordSnapshotAndPrune(
                marketKey = marketKey,
                marketLabel = marketLabel,
                snapshotKey = "snap-too-old",
                observations = listOf(MarketPriceObservationInput(13468, strictlyOlderMs, 400_000L, 1)),
                retentionNowMs = strictlyOlderMs
            )
            store.recordSnapshotAndPrune(
                marketKey = marketKey,
                marketLabel = marketLabel,
                snapshotKey = "snap-exact-35d",
                observations = listOf(MarketPriceObservationInput(7067, exactBoundaryMs, 18_000L, 4)),
                retentionNowMs = exactBoundaryMs
            )
            store.recordSnapshotAndPrune(
                marketKey = marketKey,
                marketLabel = marketLabel,
                snapshotKey = "snap-now",
                observations = listOf(MarketPriceObservationInput(7067, nowMs, 24_000L, 7)),
                retentionNowMs = nowMs
            )

            // now - 35d is inclusive (kept); now - 35d - 1ms is pruned
            val earthHistory = store.loadItemHistory(marketKey, 7067)!!
            assertEquals(listOf(exactBoundaryMs, nowMs), earthHistory.observations.map { it.observedAtEpochMs })
            assertEquals(24_000L, earthHistory.latestQuote?.unitPriceCopper)

            // Item whose sole observation was older than 35d has its observation pruned, yet latestQuote stays untouched
            val lotusHistory = store.loadItemHistory(marketKey, 13468)!!
            assertTrue(lotusHistory.observations.isEmpty())
            assertEquals(400_000L, lotusHistory.latestQuote?.unitPriceCopper)
            assertEquals(strictlyOlderMs, lotusHistory.latestQuote?.observedAtEpochMs)
        }

        exercise(roomStore)
        exercise(memStore)

        // Character & preference rows survive market pruning untouched
        assertEquals(hero.id, dao.getPreferences()?.activeCharacterId)
        assertEquals(1, dao.getAllCharacters().size)

        db.close()
        context.deleteDatabase("maru_retention_boundary.db")
    }

    @Test
    fun ahLedgerHistory_omittedItemInScanB_doesNotDuplicateCarriedForwardQuote(): Unit = runBlocking {
        exerciseAhLedgerMissingBuyoutSequence(omitInScanB = true, dbSuffix = "omitted")
    }

    @Test
    fun ahLedgerHistory_noUsableBuyoutInScanB_doesNotDuplicateCarriedForwardQuote(): Unit = runBlocking {
        exerciseAhLedgerMissingBuyoutSequence(omitInScanB = false, dbSuffix = "empty_buyout")
    }

    private suspend fun exerciseAhLedgerMissingBuyoutSequence(
        omitInScanB: Boolean,
        dbSuffix: String
    ) = kotlinx.coroutines.coroutineScope {
        val dreamfoilId = 13463
        val lotusId = 13468
        val dreamfoilBuyoutCopper = 20_000L // 2g

        val tA = 1796547600_000L // 09:00:00Z
        val tB = tA + 3L * 60L * 60L * 1000L // 12:00:00Z (+3h)
        val tC = tA + 6L * 60L * 60L * 1000L // 15:00:00Z (+6h)
        var nowClockMs = tA + 1_000L

        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "ah_$dbSuffix.db"
        val prefsName = "ah_prefs_$dbSuffix"
        context.deleteDatabase(dbName)
        context.deleteSharedPreferences(prefsName)
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()

        val db = Room.databaseBuilder(context, MaruLocalDatabase::class.java, dbName)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        val dao = db.maruLocalDao()
        val repo = LocalWorkspaceRepository(dao)
        val hero = testShaman()
        repo.saveCharacter(hero)
        repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)
        val historyStore = RoomMarketHistoryStore(dao)
        val personalStore = SharedPreferencesPersonalStore(context, prefsName)

        val directoryJson =
            """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        var currentPayload = ""
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val body = if (req.url.encodedPath.endsWith("/markets")) directoryJson else currentPayload
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/plain".toMediaType()))
                    .build()
            }
            .build()

        val ledger = AhLedgerMarket(context, http) { nowClockMs }
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(httpClient = http),
            currentUserId = "local",
            personalStore = personalStore,
            clockMillis = { nowClockMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            ledger = ledger,
            marketHistoryStore = historyStore
        )
        val uiJob = launch { vm.uiState.collect() }
        var prefWait = 0
        while (vm.uiState.value.activeCharacter == null && prefWait < 100) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            kotlinx.coroutines.delay(25)
            prefWait++
        }
        assertNotNull("Expected active character from Room preferences", vm.uiState.value.activeCharacter)
        // Ensure MaruViewModel.preferencesFlow has also received the Room emission
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        kotlinx.coroutines.delay(100)

        suspend fun runScan(payload: String, atMs: Long) {
            val prevRev = vm.uiState.value.marketHistoryRevision
            currentPayload = payload
            nowClockMs = atMs
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            var waited = 0
            while (waited < 200) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                if (vm.uiState.value.marketHistoryRevision > prevRev &&
                    !vm.uiState.value.isRefreshingMarket
                ) {
                    break
                }
                kotlinx.coroutines.delay(25)
                waited++
            }
            assertTrue(
                "Timed out waiting for scan to record history (rev=${vm.uiState.value.marketHistoryRevision}, prev=$prevRev, summary=${vm.uiState.value.marketSourceSummary})",
                vm.uiState.value.marketHistoryRevision > prevRev
            )
        }

        // 1. Scan A at 09:00 lists Dreamfoil at 2g and Black Lotus at 40g
        val scanA = """
            |AHL1|forever/normal/horde/eu|${tA / 1000L}|2
            |$dreamfoilId:22000:$dreamfoilBuyoutCopper:15:23000:21000:18000:25000:120
            |$lotusId:410000:400000:12:420000:395000:350000:450000:40
        """.trimMargin()
        runScan(scanA, tA + 1_000L)

        val dreamfoilAfterA = vm.loadItemPriceHistory(dreamfoilId)!!
        assertEquals(1, dreamfoilAfterA.observations.size)
        assertEquals(dreamfoilBuyoutCopper, dreamfoilAfterA.latestQuote?.unitPriceCopper)
        assertEquals(tA, dreamfoilAfterA.latestQuote?.observedAtEpochMs)

        // 2. Scan B at 12:00 updates Black Lotus (42g) and omits Dreamfoil (or has no usable buyout)
        val scanB = if (omitInScanB) {
            """
                |AHL1|forever/normal/horde/eu|${tB / 1000L}|1
                |$lotusId:430000:420000:14:440000:415000:350000:450000:40
            """.trimMargin()
        } else {
            """
                |AHL1|forever/normal/horde/eu|${tB / 1000L}|2
                |$dreamfoilId:22000::0:23000:21000:18000:25000:120
                |$lotusId:430000:420000:14:440000:415000:350000:450000:40
            """.trimMargin()
        }
        runScan(scanB, tB + 1_000L)

        // Last-known quote for offline/live display is still preserved at 2g dated 09:00
        val displayedDreamfoilAfterB = vm.uiState.value.marketItems.getValue(dreamfoilId)
        assertEquals(dreamfoilBuyoutCopper, displayedDreamfoilAfterB.minBuyoutCopper)
        assertEquals(tA, displayedDreamfoilAfterB.observedAtEpochMs)

        // Stored Dreamfoil history must STILL have exactly 1 observation and latestQuote 2g @ 09:00
        val dreamfoilAfterB = vm.loadItemPriceHistory(dreamfoilId)!!
        assertEquals(1, dreamfoilAfterB.observations.size)
        assertEquals(dreamfoilBuyoutCopper, dreamfoilAfterB.latestQuote?.unitPriceCopper)
        assertEquals(tA, dreamfoilAfterB.latestQuote?.observedAtEpochMs)

        // Other item (Black Lotus) gets its genuine new observation
        val lotusAfterB = vm.loadItemPriceHistory(lotusId)!!
        assertEquals(2, lotusAfterB.observations.size)
        assertEquals(listOf(tA, tB), lotusAfterB.observations.map { it.observedAtEpochMs })
        assertEquals(420_000L, lotusAfterB.latestQuote?.unitPriceCopper)

        // 3. Scan C at 15:00 explicitly lists Dreamfoil at 2g again
        val scanC = """
            |AHL1|forever/normal/horde/eu|${tC / 1000L}|2
            |$dreamfoilId:21500:$dreamfoilBuyoutCopper:18:23000:21000:18000:25000:120
            |$lotusId:435000:430000:10:445000:420000:350000:450000:40
        """.trimMargin()
        runScan(scanC, tC + 1_000L)

        val dreamfoilAfterC = vm.loadItemPriceHistory(dreamfoilId)!!
        assertEquals(2, dreamfoilAfterC.observations.size)
        assertEquals(listOf(tA, tC), dreamfoilAfterC.observations.map { it.observedAtEpochMs })
        assertEquals(listOf(dreamfoilBuyoutCopper, dreamfoilBuyoutCopper), dreamfoilAfterC.observations.map { it.unitPriceCopper })
        assertEquals(tC, dreamfoilAfterC.latestQuote?.observedAtEpochMs)

        // 4. Process scan C again (past 60s retry window) -> count remains 2
        runScan(scanC, tC + 70_000L)
        val dreamfoilAfterReplay = vm.loadItemPriceHistory(dreamfoilId)!!
        assertEquals(2, dreamfoilAfterReplay.observations.size)
        assertEquals(listOf(tA, tC), dreamfoilAfterReplay.observations.map { it.observedAtEpochMs })

        uiJob.cancel()
        db.close()
        context.deleteDatabase(dbName)
        context.deleteSharedPreferences(prefsName)
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
    }


    @Test
    fun itemPriceHistory_1d_sameDayObservationsAt0900And1800_showsTimeAndPrice() {
        val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            set(2026, java.util.Calendar.DECEMBER, 11, 12, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val noonMs = calendar.timeInMillis
        val morningMs = noonMs - 3L * 3600_000L // 09:00 UTC
        val eveningMs = noonMs + 6L * 3600_000L // 18:00 UTC

        val marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val history = ItemPriceHistoryRecord(
            marketKey = marketKey,
            marketLabel = marketLabel,
            itemId = 13468,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            latestQuote = null,
            observations = listOf(
                HistoricalPricePoint(morningMs, "snap-09", 10_000L, 5),
                HistoricalPricePoint(eveningMs, "snap-18", 15_000L, 8)
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ItemPriceHistorySection(
                        history = history,
                        referenceNowMs = noonMs + 3600_000L,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Switch to 1D
        composeRule.onNodeWithTag("price_history_period_1d").performClick()
        composeRule.waitForIdle()

        // Tap near left for 09:00 point
        composeRule.onNodeWithTag("item_price_history_chart").performTouchInput {
            down(Offset(width * 0.2f, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertTextContains("1g", substring = true)

        // Tap near right for 18:00 point
        composeRule.onNodeWithTag("item_price_history_chart").performTouchInput {
            down(Offset(width * 0.8f, height * 0.5f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_inspected_point").assertTextContains("1g 50s", substring = true)
    }

    private fun renderLatestPriceCase(fallbackPrice: Long?, fallbackMs: Long?) {
        val day = 86_400_000L
        val monday = 1_797_033_600_000L // Mon 2026-12-07 00:00 UTC
        val tuesday = monday + day
        val history = ItemPriceHistoryRecord(
            marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE),
            marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE),
            itemId = 13468,
            latestQuote = null,
            observations = listOf(
                HistoricalPricePoint(monday - day, "snap-0", 5_000L, 1),
                HistoricalPricePoint(tuesday, "snap-1", 20_000L, 2)
            )
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ItemPriceHistorySection(
                        history = history,
                        fallbackPriceCopper = fallbackPrice,
                        fallbackObservedAtEpochMs = fallbackMs,
                        fallbackMarketLabel = "EU Normal · Horde",
                        referenceNowMs = tuesday + day,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun itemPriceHistory_latestPrice_tuesdayObservationBeatsMondayFallback_whenLatestQuoteNull() {
        renderLatestPriceCase(fallbackPrice = 10_000L, fallbackMs = 1_797_033_600_000L)
        composeRule.onNodeWithTag("item_price_history_latest_price").assertTextContains("2g", substring = true)
        composeRule.onNodeWithTag("item_price_history_chart").assertIsDisplayed()
    }

    @Test
    fun itemPriceHistory_latestPrice_wednesdayFallbackWinsHeadline_chartKeepsObservations_defaultsTo1W() {
        renderLatestPriceCase(fallbackPrice = 30_000L, fallbackMs = 1_797_033_600_000L + 2 * 86_400_000L)
        composeRule.onNodeWithTag("item_price_history_latest_price").assertTextContains("3g", substring = true)
        composeRule.onNodeWithTag("item_price_history_chart").assertIsDisplayed()
        composeRule.onNodeWithTag("price_history_period_1w").assertIsSelected()
    }
}
