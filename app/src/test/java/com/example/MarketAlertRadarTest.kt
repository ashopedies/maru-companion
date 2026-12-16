package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruBridgeDocumentReader
import com.example.data.MaruBridgeDocumentSnapshot
import com.example.data.MaruBridgeLinkMetadata
import com.example.data.MaruBridgeReadResult
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.MarketPriceObservationInput
import com.example.data.sha256Hex
import com.example.domain.CharacterSourceType
import com.example.domain.CraftVsBuyMargin
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MarketAlertEngine
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketRadarPreferences
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemRecord
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.ui.MaruViewModel
import com.example.ui.components.MarketRadarCard
import com.example.ui.components.MaruBridgeSyncStatusCard
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class MarketAlertRadarTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val baseNowMs = 1_796_600_000_000L

    private fun liveQuote(
        itemId: Int,
        name: String,
        buyoutCopper: Long,
        quantity: Int = 8,
        observedAtMs: Long = baseNowMs,
        isStale: Boolean = false,
        isCarriedForward: Boolean = false,
        bidOnly: Boolean = false
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.UNCOMMON,
        minBuyoutCopper = if (bidOnly) null else buyoutCopper,
        marketAvg7dCopper = null,
        quantity = quantity,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = if (bidOnly) QuoteProvenance.UNOBSERVED else QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        isCarriedForward = isCarriedForward,
        sourceLabel = if (bidOnly) "AHledger · Bid only" else "AHledger · Live",
        bidCopper = if (bidOnly) buyoutCopper else null
    )

    private fun historyRecord(
        itemId: Int,
        pricesCopper: List<Long>,
        nowMs: Long = baseNowMs
    ): ItemPriceHistoryRecord {
        val hourMs = TimeUnit.HOURS.toMillis(1)
        val observations = pricesCopper.mapIndexed { idx, price ->
            HistoricalPricePoint(
                observedAtEpochMs = nowMs - (pricesCopper.size - idx).toLong() * hourMs * 6L,
                snapshotKey = "snap_${itemId}_$idx",
                unitPriceCopper = price,
                listedQuantity = 5
            )
        }
        return ItemPriceHistoryRecord(
            marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE),
            marketLabel = "EU Normal · Horde",
            itemId = itemId,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            latestQuote = null,
            observations = observations
        )
    }

    @Test
    fun detectsSnipeAndSpikeWithMetricsAndCraftContext() {
        // Black Lotus (13468): baseline median 100g, live buyout 70g -> -30% SNIPE (-30g)
        // Righteous Orb (12811): baseline median 40g, live buyout 58g -> +45% SPIKE (+18g)
        // Peacebloom (2447): baseline median 100g, live buyout 98g -> within normal band, ignored
        val items = mapOf(
            13468 to liveQuote(13468, "Black Lotus", 700_000L),
            12811 to liveQuote(12811, "Righteous Orb", 580_000L),
            2447 to liveQuote(2447, "Peacebloom", 980_000L)
        )
        val histories = mapOf(
            13468 to historyRecord(13468, listOf(980_000L, 1_000_000L, 1_020_000L, 1_000_000L, 990_000L)),
            12811 to historyRecord(12811, listOf(390_000L, 400_000L, 410_000L, 400_000L, 405_000L)),
            2447 to historyRecord(2447, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L))
        )
        val margins = listOf(
            CraftVsBuyMargin(
                itemId = 13510,
                itemName = "Flask of the Titans",
                profession = "Alchemy",
                confirmedOutputQuantity = 1,
                finishedUnitBuyoutCopper = 1_450_000L,
                batchBuyCostCopper = 1_450_000L,
                batchCraftCostCopper = 1_100_000L,
                savingsCopper = 350_000L,
                savingsPct = 24.1,
                recommendCraft = true,
                reagentSummary = "1x Black Lotus"
            ),
            CraftVsBuyMargin(
                itemId = 12811,
                itemName = "Enchant Weapon - Crusader",
                profession = "Enchanting",
                confirmedOutputQuantity = 1,
                finishedUnitBuyoutCopper = 580_000L,
                batchBuyCostCopper = 580_000L,
                batchCraftCostCopper = 449_000L,
                savingsCopper = 131_000L,
                savingsPct = 22.6,
                recommendCraft = true,
                reagentSummary = "2x Righteous Orb"
            )
        )

        val summary = MarketAlertEngine.evaluate(
            marketItems = items,
            historyByItemId = histories,
            craftMargins = margins,
            preferences = MarketRadarPreferences(sensitivity = MarketAlertSensitivity.BALANCED),
            nowMs = baseNowMs
        )

        assertEquals(2, summary.totalCount)
        assertEquals(1, summary.snipeCount)
        assertEquals(1, summary.spikeCount)
        assertEquals("1 snipe · 1 spike", summary.compactCountLabel())
        assertEquals("Watch: 1 snipe · 1 spike", MarketAlertEngine.formatSyncAlertSummary(summary))

        val spike = summary.alerts.first { it.itemId == 12811 }
        assertEquals(MarketAlertKind.SPIKE, spike.kind)
        assertEquals(400_000L, spike.baselineCopper)
        assertEquals(180_000L, spike.deltaCopper)
        assertEquals(1.45, spike.ratioVsBaseline, 0.001)
        assertEquals(5, spike.sampleCount)
        assertEquals("Enchant Weapon - Crusader", spike.craftContext?.recipeName)
        assertEquals(131_000L, spike.craftContext?.craftMarginCopper)

        val snipe = summary.alerts.first { it.itemId == 13468 }
        assertEquals(MarketAlertKind.SNIPE, snipe.kind)
        assertEquals(1_000_000L, snipe.baselineCopper)
        assertEquals(-300_000L, snipe.deltaCopper)
        assertEquals(0.70, snipe.ratioVsBaseline, 0.001)
        assertEquals(5, snipe.sampleCount)
    }

    @Test
    fun filtersLowSamplesSmallDeltaAndNonLiveQuotes() {
        val items = mapOf(
            // Low sample count (only 2 observations, Balanced requires 4)
            1001 to liveQuote(1001, "Sparse Herb", 500_000L),
            // Tiny gold delta (50s -> 35s = 15s delta, below 2g Balanced threshold)
            1002 to liveQuote(1002, "Cheap Dust", 3_500L),
            // Bid-only listing with no buyout
            1003 to liveQuote(1003, "Bid Only Heart", 200_000L, bidOnly = true),
            // Stale carried-forward quote
            1004 to liveQuote(1004, "Stale Flask", 200_000L, isStale = true, isCarriedForward = true)
        )
        val histories = mapOf(
            1001 to historyRecord(1001, listOf(1_000_000L, 1_000_000L)),
            1002 to historyRecord(1002, listOf(5_000L, 5_000L, 5_000L, 5_000L, 5_000L)),
            1003 to historyRecord(1003, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L)),
            1004 to historyRecord(1004, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L))
        )

        val summary = MarketAlertEngine.evaluate(
            marketItems = items,
            historyByItemId = histories,
            preferences = MarketRadarPreferences(sensitivity = MarketAlertSensitivity.BALANCED),
            nowMs = baseNowMs
        )

        assertTrue(summary.isEmpty)
        assertNull(MarketAlertEngine.formatSyncAlertSummary(summary))
    }

    @Test
    fun sensitivityPresetsAdjustThresholdsAndSampleRequirements() {
        // 15% drop (ratio 0.85, delta 1.5g) with 3 samples:
        // - AGGRESSIVE (<= 0.90, >= 3 samples, >= 50s): triggers SNIPE
        // - BALANCED (<= 0.82, >= 4 samples, >= 2g): filtered out
        // - CONSERVATIVE (<= 0.72, >= 6 samples, >= 5g): filtered out
        val items = mapOf(
            13464 to liveQuote(13464, "Golden Sansam", 85_000L)
        )
        val histories = mapOf(
            13464 to historyRecord(13464, listOf(100_000L, 100_000L, 100_000L))
        )

        val aggressive = MarketAlertEngine.evaluate(
            marketItems = items,
            historyByItemId = histories,
            preferences = MarketRadarPreferences(sensitivity = MarketAlertSensitivity.AGGRESSIVE),
            nowMs = baseNowMs
        )
        val balanced = MarketAlertEngine.evaluate(
            marketItems = items,
            historyByItemId = histories,
            preferences = MarketRadarPreferences(sensitivity = MarketAlertSensitivity.BALANCED),
            nowMs = baseNowMs
        )
        val conservative = MarketAlertEngine.evaluate(
            marketItems = items,
            historyByItemId = histories,
            preferences = MarketRadarPreferences(sensitivity = MarketAlertSensitivity.CONSERVATIVE),
            nowMs = baseNowMs
        )

        assertEquals(1, aggressive.snipeCount)
        assertTrue(balanced.isEmpty)
        assertTrue(conservative.isEmpty)
    }

    @Test
    fun pinnedItemsRankFirstAndSnoozeExpiresCleanly() {
        // Item 2001 has a bigger move (-40%), item 2002 has a smaller move (-25%) but is pinned.
        val items = mapOf(
            2001 to liveQuote(2001, "Arcane Crystal", 600_000L),
            2002 to liveQuote(2002, "Dreamfoil", 750_000L)
        )
        val histories = mapOf(
            2001 to historyRecord(2001, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L)),
            2002 to historyRecord(2002, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L))
        )

        val pinnedPrefs = MarketRadarPreferences(
            sensitivity = MarketAlertSensitivity.BALANCED,
            pinnedItemIds = setOf(2002)
        )
        val ranked = MarketAlertEngine.evaluate(items, histories, preferences = pinnedPrefs, nowMs = baseNowMs)
        assertEquals(listOf(2002, 2001), ranked.alerts.map { it.itemId })
        assertTrue(ranked.alerts.first().isPinned)
        assertEquals(1, ranked.pinnedCount)

        // Snooze item 2002 for 12h
        val snoozedPrefs = pinnedPrefs.copy(
            snoozedUntilByItemId = mapOf(2002 to baseNowMs + MarketAlertEngine.DEFAULT_SNOOZE_DURATION_MS)
        )
        val whileSnoozed = MarketAlertEngine.evaluate(items, histories, preferences = snoozedPrefs, nowMs = baseNowMs + 60_000L)
        assertEquals(listOf(2001), whileSnoozed.alerts.map { it.itemId })
        assertEquals(1, whileSnoozed.snoozedCount)

        // After snooze expires, item 2002 reappears at top
        val afterExpiry = MarketAlertEngine.evaluate(
            items,
            histories,
            preferences = snoozedPrefs,
            nowMs = baseNowMs + MarketAlertEngine.DEFAULT_SNOOZE_DURATION_MS + 1_000L
        )
        assertEquals(listOf(2002, 2001), afterExpiry.alerts.map { it.itemId })
        assertEquals(0, afterExpiry.snoozedCount)
    }

    @Test
    fun sharedPreferencesPersistsMarketRadarAndMaruBridgeRadarSummary() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_market_radar_prefs_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)

        store1.updateMarketRadar {
            MarketRadarPreferences(
                sensitivity = MarketAlertSensitivity.CONSERVATIVE,
                pinnedItemIds = setOf(13468, 12811),
                snoozedUntilByItemId = mapOf(13468 to baseNowMs + 3_600_000L)
            )
        }
        store1.saveMaruBridgeLink(
            MaruBridgeLinkMetadata(
                uriString = "content://drive/doc/marubridge",
                displayName = "MaruBridge.lua",
                lastSyncedAtEpochMs = baseNowMs,
                lastRadarAlertCount = 2,
                lastRadarSummary = "Radar: 1 snipe · 1 spike"
            )
        )

        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val restoredRadar = store2.state.value.marketRadar
        assertEquals(MarketAlertSensitivity.CONSERVATIVE, restoredRadar.sensitivity)
        assertEquals(setOf(13468, 12811), restoredRadar.pinnedItemIds)
        assertEquals(baseNowMs + 3_600_000L, restoredRadar.snoozedUntilByItemId[13468])

        val restoredLink = store2.state.value.maruBridgeLink
        assertNotNull(restoredLink)
        assertEquals(2, restoredLink!!.lastRadarAlertCount)
        assertEquals("Radar: 1 snipe · 1 spike", restoredLink.lastRadarSummary)
    }

    @Test
    fun viewModelComputesRadarFromHistoryAndSurfacesInMaruBridgeSync() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
        val hero = ForeverCharacter(
            id = "char_radar",
            name = "Vaelis",
            wowClass = WowClass.MAGE,
            spec = "Frost",
            level = 60,
            averageItemLevel = 60,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val repo = object : MaruRepository {
            private val prefs = MutableStateFlow<UserPreferences?>(
                UserPreferences("local", "local", "EU", "Normal", "HORDE", hero.id)
            )
            private val chars = MutableStateFlow(listOf(hero))
            private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())
            override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
            override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
            override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims
            override suspend fun ensureOrUpdatePreferences(
                region: WowRegion,
                ruleset: WowRuleset,
                faction: WowFaction,
                activeCharacterId: String?
            ): Result<Unit> = Result.success(Unit)
            override suspend fun saveCharacter(character: ForeverCharacter): Result<String> = Result.success(character.id)
            override suspend fun deleteCharacter(characterId: String): Result<Unit> = Result.success(Unit)
            override suspend fun saveSimProfile(
                characterId: String,
                label: String,
                fightStyle: FightStyle,
                fightDurationSec: Int,
                buffFlags: List<String>,
                simulatedDps: Double,
                overrideSlot: String?,
                overrideItemId: Int?
            ): Result<Unit> = Result.success(Unit)
        }

        val historyStore = InMemoryMarketHistoryStore()
        val key = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val hourMs = TimeUnit.HOURS.toMillis(1)
        // Seed 4 prior snapshots for Black Lotus (13468) at 100g
        for (i in 1..4) {
            historyStore.recordSnapshotAndPrune(
                marketKey = key,
                marketLabel = "EU Normal · Horde",
                snapshotKey = "seed_$i",
                observations = listOf(
                    MarketPriceObservationInput(
                        itemId = 13468,
                        observedAtEpochMs = baseNowMs - (5 - i) * 6 * hourMs,
                        unitPriceCopper = 1_000_000L,
                        listedQuantity = 4
                    )
                ),
                retentionNowMs = baseNowMs
            )
        }

        val luaText = """
            MaruBridgeDB = {
                ["Vaelis-Everlook"] = {
                    ["name"] = "Vaelis",
                    ["realm"] = "Everlook",
                    ["region"] = "EU",
                    ["faction"] = "Horde",
                    ["updatedAt"] = 1796570000,
                    ["items"] = { [13468] = 2 },
                    ["recipes"] = {
                        ["Alchemy"] = {
                            ["skill"] = 300,
                            ["maxSkill"] = 300,
                            ["scannedAt"] = 1796569950,
                            ["learnedCount"] = 1,
                            ["unlearnedCount"] = 0,
                            ["entries"] = {
                                {
                                    ["name"] = "Flask of the Titans",
                                    ["learned"] = true,
                                    ["difficulty"] = "trivial",
                                    ["craftedItemId"] = 13510,
                                    ["minMade"] = 1,
                                    ["maxMade"] = 1,
                                    ["reagents"] = {
                                        { ["id"] = 13468, ["name"] = "Black Lotus", ["count"] = 1 }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        """.trimIndent()

        val reader = object : MaruBridgeDocumentReader {
            override fun takePersistableReadPermission(uriString: String): Boolean = true
            override suspend fun readDocument(uriString: String): MaruBridgeReadResult =
                MaruBridgeReadResult.Success(
                    MaruBridgeDocumentSnapshot(
                        displayName = "MaruBridge.lua",
                        lastModifiedEpochMs = baseNowMs,
                        content = luaText,
                        contentSha256 = sha256Hex(luaText)
                    )
                )
        }

        val personalStore = InMemoryPersonalStore()
        val vmStore = androidx.lifecycle.ViewModelStore()
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
            personalStore = personalStore,
            clockMillis = { baseNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            marketHistoryStore = historyStore,
            maruBridgeReader = reader,
            marketLoader = { region, ruleset, faction, _ ->
                MarketFetchBundle(
                    items = mapOf(13468 to liveQuote(13468, "Black Lotus", 650_000L)),
                    sourceSummary = "AHledger · Live",
                    lastSyncedEpochMs = baseNowMs,
                    isLiveApi = true,
                    region = region,
                    ruleset = ruleset,
                    faction = faction,
                    diagnostics = MarketRefreshDiagnostics(
                        outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                        region = region,
                        ruleset = ruleset,
                        playerSummary = "Prices from AHledger",
                        technicalDetails = "ok",
                        endpointLabel = "test",
                        httpStatus = 200,
                        responseFormatSummary = "json",
                        usableQuoteCount = 1,
                        attemptedAtEpochMs = baseNowMs,
                        retainedVerifiedAtEpochMs = baseNowMs
                    )
                )
            }
        )
        vmStore.put("vm", vm)

            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            fun awaitCondition(predicate: () -> Boolean) {
                repeat(60) {
                    advanceUntilIdle()
                    Shadows.shadowOf(Looper.getMainLooper()).idle()
                    if (predicate()) return
                    testScheduler.advanceTimeBy(15)
                }
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertTrue("Condition was not satisfied within test scheduler steps", predicate())
            }

            awaitCondition { vm.uiState.value.activeCharacter != null }
            // Unwatched items do NOT trigger alerts on market refresh
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            awaitCondition { vm.uiState.value.marketItems.containsKey(13468) }
            assertTrue(vm.uiState.value.marketRadarSummary.isEmpty)

            // Watching Black Lotus (with 100g baseline) surfaces the 65g drop as a Watch snipe alert
            personalStore.saveWatchedItem(
                WatchedItemRecord(
                    itemId = 13468,
                    itemName = "Black Lotus",
                    baselineBuyoutCopper = 1_000_000L,
                    watchedAtEpochMs = baseNowMs - 86_400_000L,
                    sourceKind = WatchSourceKind.MARKET
                )
            )
            awaitCondition { vm.uiState.value.marketRadarSummary.totalCount > 0 }

            val initialRadar = vm.uiState.value.marketRadarSummary
            assertEquals(1, initialRadar.snipeCount)
            assertEquals(13468, initialRadar.alerts.first().itemId)

            // Link & import MaruBridge.lua and verify Watch summary is surfaced
            val syncResult = vm.linkAndImportMaruBridgeUriSuspend("content://drive/marubridge")
            advanceUntilIdle()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(syncResult.isSuccess)
            assertTrue(syncResult.getOrThrow().contains("Watch: 1 snipe"))
            assertEquals(1, personalStore.state.value.maruBridgeLink?.lastRadarAlertCount)
            assertEquals("Watch: 1 snipe", personalStore.state.value.maruBridgeLink?.lastRadarSummary)

            // Snooze, then restore via ViewModel actions
            assertTrue(vm.uiState.value.marketRadarPrefs.isPinned(13468))

            vm.snoozeMarketAlertItem(13468)
            awaitCondition { vm.uiState.value.marketRadarSummary.snoozedCount == 1 }
            assertTrue(vm.uiState.value.marketRadarSummary.isEmpty)
            assertEquals(1, vm.uiState.value.marketRadarSummary.snoozedCount)

            vm.clearMarketAlertSnoozes()
            awaitCondition { vm.uiState.value.marketRadarSummary.totalCount == 1 }
            assertEquals(1, vm.uiState.value.marketRadarSummary.totalCount)

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun marketRadarCardAndSyncCardRenderAndInvokeActions() {
        val items = mapOf(
            13468 to liveQuote(13468, "Black Lotus", 700_000L),
            12811 to liveQuote(12811, "Righteous Orb", 580_000L)
        )
        val histories = mapOf(
            13468 to historyRecord(13468, listOf(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L)),
            12811 to historyRecord(12811, listOf(400_000L, 400_000L, 400_000L, 400_000L))
        )
        val prefs = MarketRadarPreferences(
            sensitivity = MarketAlertSensitivity.BALANCED,
            pinnedItemIds = setOf(13468)
        )
        val summary = MarketAlertEngine.evaluate(items, histories, preferences = prefs, nowMs = baseNowMs)
            .copy(snoozedCount = 1)

        var inspectedId: Int? = null
        var pinnedId: Int? = null
        var snoozedId: Int? = null
        var selectedSensitivity: MarketAlertSensitivity? = null
        var clearedSnoozes = false

        composeRule.setContent {
            MaruTheme {
                androidx.compose.foundation.layout.Column {
                    MarketRadarCard(
                        summary = summary,
                        preferences = prefs,
                        onInspectItem = { inspectedId = it },
                        onSelectSensitivity = { selectedSensitivity = it },
                        onTogglePin = { pinnedId = it },
                        onSnoozeItem = { snoozedId = it },
                        onClearSnoozes = { clearedSnoozes = true }
                    )
                    MaruBridgeSyncStatusCard(
                        link = MaruBridgeLinkMetadata(
                            uriString = "content://drive/doc/1",
                            displayName = "MaruBridge.lua",
                            lastSyncedAtEpochMs = baseNowMs,
                            lastRadarAlertCount = 2,
                            lastRadarSummary = "Radar: 1 snipe · 1 spike"
                        ),
                        isSyncing = false,
                        onSyncNow = {},
                        onChangeFile = {},
                        nowMs = baseNowMs + 60_000L
                    )
                }
            }
        }

        composeRule.onNodeWithTag("market_radar_card").assertIsDisplayed()
        composeRule.onNodeWithText("Black Lotus").assertIsDisplayed()
        composeRule.onNodeWithText("Righteous Orb").assertIsDisplayed()
        composeRule.onNodeWithTag("marubridge_radar_summary_text").assertIsDisplayed()

        composeRule.onNodeWithTag("radar_alert_row_13468").performClick()
        assertEquals(13468, inspectedId)

        composeRule.onNodeWithTag("radar_pin_12811").performClick()
        assertEquals(12811, pinnedId)

        composeRule.onNodeWithTag("radar_snooze_13468").performClick()
        assertEquals(13468, snoozedId)

        composeRule.onNodeWithTag("radar_sensitivity_aggressive").performClick()
        assertEquals(MarketAlertSensitivity.AGGRESSIVE, selectedSensitivity)

        composeRule.onNodeWithTag("radar_clear_snoozes_button").performClick()
        assertTrue(clearedSnoozes)
        assertFalse(summary.isEmpty)
    }
}
