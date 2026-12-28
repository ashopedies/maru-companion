package com.example

import android.content.Context
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.TransferPreferences
import com.example.data.mergePersonalStateIdempotent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.DropRateBasis
import com.example.domain.FarmDropObservation
import com.example.domain.FarmSourceKind
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GoldFarmSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertConfig
import com.example.domain.MarketAlertEngine
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketRadarPreferences
import com.example.domain.MarketSortOrder
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WatchBaselineSource
import com.example.domain.WatchSourceKind
import com.example.domain.WatchedItemRecord
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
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
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GoldWatchAndCampfireConsolidationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val baseNowMs = 1_796_600_000_000L

    private fun testHero(id: String = "hero-vaelis"): ForeverCharacter = ForeverCharacter(
        id = id,
        name = "Vaelis",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 60,
        averageItemLevel = 60,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun liveQuote(
        itemId: Int,
        name: String,
        buyoutCopper: Long,
        category: String = "Trade Goods",
        avg7dCopper: Long? = null,
        quantity: Int = 8
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = category,
        rarity = ItemRarity.UNCOMMON,
        minBuyoutCopper = buyoutCopper,
        marketAvg7dCopper = avg7dCopper,
        quantity = quantity,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = baseNowMs,
        sourceLabel = "AHledger · Live"
    )

    private fun fakeRepo(hero: ForeverCharacter): MaruRepository = object : MaruRepository {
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

    @Test
    fun legacyPinnedPlansAndRadarPins_migrateOnceIntoWatch_andRoundTripThroughPhoneTransfer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_watch_migration_${System.nanoTime()}"
        val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val legacyPinnedPlansJson = JSONArray()
            .put(
                JSONObject()
                    .put("id", "farm_earth_badlands")
                    .put("characterId", "hero-vaelis")
                    .put("characterName", "Vaelis")
                    .put("kind", "FARM")
                    .put("title", "Elemental Earth")
                    .put("subtitle", "Rock Elemental · Badlands")
                    .put("targetItemId", 7067)
                    .put("region", "EU")
                    .put("ruleset", "Normal")
                    .put("summaryLine", "4g 50s")
                    .put("calculationBreakdown", "Farm")
                    .put("sourceLabel", "AHledger")
                    .put("observedAtEpochMs", baseNowMs - 10_000L)
                    .put("pinnedAtEpochMs", baseNowMs - 5_000L)
            )
            .put(
                JSONObject()
                    .put("id", "craft_5634")
                    .put("characterId", "hero-vaelis")
                    .put("characterName", "Vaelis")
                    .put("kind", "CRAFT")
                    .put("title", "Free Action Potion")
                    .put("subtitle", "Alchemy")
                    .put("targetItemId", 5634)
                    .put("region", "EU")
                    .put("ruleset", "Normal")
                    .put("summaryLine", "+1g 20s")
                    .put("calculationBreakdown", "Craft")
                    .put("sourceLabel", "AHledger")
                    .put("observedAtEpochMs", baseNowMs - 20_000L)
                    .put("pinnedAtEpochMs", baseNowMs - 15_000L)
            )
            .toString()

        val legacyRadarJson = JSONObject()
            .put("sensitivity", "balanced")
            .put("pinnedItemIds", JSONArray().put(13468).put(7067))
            .toString()

        prefs.edit()
            .putString("pinned_gold_plans_json", legacyPinnedPlansJson)
            .putString("market_radar_prefs_json", legacyRadarJson)
            .commit()

        // First load runs one-time migration from pinned plans + radar pins into watchedItems.
        val store = SharedPreferencesPersonalStore(prefs)
        val migrated = store.state.value.watchedItems
        assertEquals(setOf(7067, 5634, 13468), migrated.map { it.itemId }.toSet())
        assertEquals(WatchSourceKind.FARM, migrated.first { it.itemId == 7067 }.sourceKind)
        assertEquals(WatchSourceKind.CRAFT, migrated.first { it.itemId == 5634 }.sourceKind)
        assertEquals(WatchSourceKind.MIGRATED, migrated.first { it.itemId == 13468 }.sourceKind)
        assertTrue(prefs.getBoolean("watched_items_migrated_v1", false))

        // Unwatching a migrated item persists cleanly and does NOT resurrect on reload.
        store.removeWatchedItem(13468)
        assertEquals(setOf(7067, 5634), store.state.value.watchedItems.map { it.itemId }.toSet())

        val reloadedStore = SharedPreferencesPersonalStore(prefs)
        assertEquals(setOf(7067, 5634), reloadedStore.state.value.watchedItems.map { it.itemId }.toSet())

        // Save an item with a captured baseline, export via PhoneTransferCodec, decode, and merge.
        reloadedStore.saveWatchedItem(
            WatchedItemRecord(
                itemId = 13468,
                itemName = "Black Lotus",
                baselineBuyoutCopper = 950_000L,
                watchedAtEpochMs = baseNowMs,
                sourceKind = WatchSourceKind.MARKET,
                sourceNote = "Raid flask reagent"
            )
        )

        val bundle = MaruTransferBundle(
            exportedAtEpochMs = baseNowMs,
            preferences = TransferPreferences("EU", "Normal", "HORDE", "hero-vaelis", baseNowMs),
            characters = listOf(testHero()),
            simProfiles = emptyList(),
            personalState = reloadedStore.state.value
        )
        val encoded = PhoneTransferCodec.encodeBundle(bundle)
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()

        val targetStore = InMemoryPersonalStore(
            PersonalLocalState(
                watchedItems = listOf(
                    WatchedItemRecord(
                        itemId = 7067,
                        itemName = "Elemental Earth",
                        baselineBuyoutCopper = 42_000L,
                        watchedAtEpochMs = baseNowMs - 50_000L,
                        sourceKind = WatchSourceKind.FARM
                    )
                )
            )
        )
        val mergedOnce = mergePersonalStateIdempotent(targetStore.state.value, decoded.personalState)
        val mergedTwice = mergePersonalStateIdempotent(mergedOnce, decoded.personalState)

        assertEquals(setOf(7067, 5634, 13468), mergedOnce.watchedItems.map { it.itemId }.toSet())
        val lotus = mergedOnce.watchedItems.first { it.itemId == 13468 }
        assertEquals(950_000L, lotus.baselineBuyoutCopper)
        assertEquals("Raid flask reagent", lotus.sourceNote)
        // Existing baseline on local Elemental Earth is preserved when incoming record had null baseline.
        assertEquals(42_000L, mergedOnce.watchedItems.first { it.itemId == 7067 }.baselineBuyoutCopper)
        assertEquals(mergedOnce.watchedItems, mergedTwice.watchedItems)
    }

    @Test
    fun marketFarmableFilter_joinsCuratedFarmMetadata_sortsByForeverDropRate_andShowsFourGoldTabs() {
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300))
        )
        val foreverSpec = GoldFarmSpec(
            farmId = "farm_earth_forever",
            title = "Elemental Earth",
            primaryItemId = 7067,
            primaryItemName = "Elemental Earth",
            sourceName = "Rock Elemental",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Badlands",
            minLevel = 38,
            trackedDropIds = listOf(7067),
            notes = "Feeds Nature Protection Potion crafts."
        )
        val classicSpec = GoldFarmSpec(
            farmId = "farm_fire_classic",
            title = "Elemental Fire",
            primaryItemId = 7068,
            primaryItemName = "Elemental Fire",
            sourceName = "Blazing Elemental",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Arathi Highlands",
            minLevel = 38,
            trackedDropIds = listOf(7068),
            notes = "Classic fallback drop estimate."
        )
        val unknownSpec = GoldFarmSpec(
            farmId = "farm_water_unknown",
            title = "Elemental Water",
            primaryItemId = 7070,
            primaryItemName = "Elemental Water",
            sourceName = "Water Elemental",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Stranglethorn Vale",
            minLevel = 36,
            trackedDropIds = listOf(7070),
            notes = "Unrecorded Forever rate."
        )

        val marketMap = mapOf(
            7067 to liveQuote(7067, "Elemental Earth", 45_000L),
            7068 to liveQuote(7068, "Elemental Fire", 52_000L),
            7070 to liveQuote(7070, "Elemental Water", 20_000L),
            13452 to liveQuote(13452, "Elixir of the Mongoose", 68_000L, category = "Consumables")
        )
        val cachedDrops = mapOf(
            foreverSpec.farmId to FarmDropObservation(
                farmId = foreverSpec.farmId,
                itemId = 7067,
                sourceName = "Rock Elemental",
                zone = "Badlands",
                basis = DropRateBasis.FOREVER_OBSERVED,
                dropChancePct = 27.4,
                sampleSize = 620,
                sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by"
            ),
            classicSpec.farmId to FarmDropObservation(
                farmId = classicSpec.farmId,
                itemId = 7068,
                sourceName = "Blazing Elemental",
                zone = "Arathi Highlands",
                basis = DropRateBasis.CLASSIC_ERA_FALLBACK,
                dropChancePct = 42.0,
                sampleSize = 200,
                sourceReferenceUrl = "https://www.wowhead.com/forever/item=7068#dropped-by"
            ),
            unknownSpec.farmId to FarmDropObservation(
                farmId = unknownSpec.farmId,
                itemId = 7070,
                sourceName = "Water Elemental",
                zone = "Stranglethorn Vale",
                basis = DropRateBasis.FOREVER_UNKNOWN,
                dropChancePct = null,
                sampleSize = null,
                sourceReferenceUrl = "https://www.wowhead.com/forever/item=7070#dropped-by"
            )
        )
        val farms = MakeGoldEngine.evaluateFarms(
            character = hero,
            profile = profile,
            marketMap = marketMap,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            cachedDropObservations = cachedDrops,
            specs = listOf(unknownSpec, classicSpec, foreverSpec)
        )

        var filter by mutableStateOf(
            MakeGoldFilterState(
                segment = MakeGoldSegment.MARKET,
                marketCategory = "All",
                marketSort = MarketSortOrder.PCT_VS_AVG
            )
        )

        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        activeProfessionProfile = profile,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        marketItems = marketMap,
                        farmGoldOpportunities = farms,
                        makeGoldFilter = filter,
                        marketLastSyncedMs = baseNowMs
                    ),
                    onUpdateFilter = { transform -> filter = transform(filter) },
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }

        // Exactly 4 Gold sub-tabs exist (no Farm or Saved/Pinned tab).
        composeRule.onNodeWithTag("make_gold_segment_professions").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_segment_craft").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_segment_market").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_segment_watch").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_segment_farm").assertDoesNotExist()
        composeRule.onNodeWithTag("make_gold_segment_pinned").assertDoesNotExist()

        // Tap Farmable filter -> switches to Farmable + Forever drop % sort and hides non-farmable craftable.
        composeRule.onNodeWithTag("market_filter_farmable").performClick()
        composeRule.waitForIdle()
        assertEquals("Farmable", filter.marketCategory)
        assertEquals(MarketSortOrder.FOREVER_DROP_RATE, filter.marketSort)
        composeRule.onNodeWithTag("market_item_card_13452").assertDoesNotExist()

        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(7067)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_item_card_7067").assertIsDisplayed()
        composeRule.onNodeWithTag("market_farm_meta_7067", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("farm_drop_badge_farm_earth_forever", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("view_drop_table_farm_earth_forever", useUnmergedTree = true).assertExists()
        val earthFarm = farms.first { it.spec.primaryItemId == 7067 }
        earthFarm.crossProfessionNote?.takeIf { it.isNotBlank() }?.let { note ->
            composeRule.onAllNodesWithText(note, substring = true, useUnmergedTree = true).onFirst().assertExists()
        }

        // Forever-observed drop rate ranks ahead of higher Classic Era estimate under FOREVER_DROP_RATE sort.
        val earthTop = composeRule.onNodeWithTag("market_item_card_7067").getUnclippedBoundsInRoot().top
        val fireTop = composeRule.onNodeWithTag("market_item_card_7068").getUnclippedBoundsInRoot().top
        assertTrue(
            "Expected Forever-observed Elemental Earth ($earthTop) to rank ahead of Classic-fallback Elemental Fire ($fireTop)",
            earthTop < fireTop
        )
    }

    @Test
    fun priceSourceOfBaselinesAndVerdicts_survivesReloadAndPhoneTransfer_withoutMixing() {
        val umbral = com.example.domain.MarketPriceSourceId.UMBRAL
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("test_price_source_${System.nanoTime()}", Context.MODE_PRIVATE)
        val store = SharedPreferencesPersonalStore(prefs)
        store.saveWatchedItem(
            WatchedItemRecord(
                itemId = 13468,
                itemName = "Black Lotus",
                baselineBuyoutCopper = 650_000L,
                watchedAtEpochMs = baseNowMs - 1_000L,
                baselineSourceId = umbral
            )
        )
        val verdictKey = com.example.data.MaterialVerdictObservation.key(
            "hero", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13463
        )
        store.recordMaterialVerdictObservations(
            mapOf(
                verdictKey to com.example.data.MaterialVerdictObservation(
                    verdictName = "SELL",
                    observedAtEpochMs = baseNowMs,
                    sourceId = umbral
                )
            )
        )

        val reloaded = SharedPreferencesPersonalStore(prefs).state.value
        assertEquals(650_000L, reloaded.watchedItems.single().baselineFrom(umbral))
        assertEquals(umbral, reloaded.materialVerdictMemory[verdictKey]?.sourceId)

        val decoded = PhoneTransferCodec.decodeBundle(
            PhoneTransferCodec.encodeBundle(
                MaruTransferBundle(
                    exportedAtEpochMs = baseNowMs,
                    preferences = TransferPreferences("EU", "Normal", "HORDE", "hero-vaelis", baseNowMs),
                    characters = listOf(testHero()),
                    simProfiles = emptyList(),
                    personalState = reloaded
                )
            )
        ).getOrThrow().personalState
        assertEquals(umbral, decoded.materialVerdictMemory[verdictKey]?.sourceId)

        // This phone watched the item later but still holds an old AHledger baseline: price and source stay paired.
        val merged = mergePersonalStateIdempotent(
            PersonalLocalState(
                watchedItems = listOf(
                    WatchedItemRecord(13468, "Black Lotus", 1_000_000L, watchedAtEpochMs = baseNowMs)
                )
            ),
            decoded
        ).watchedItems.single()
        assertEquals(1_000_000L, merged.baselineBuyoutCopper)
        assertNull(merged.baselineFrom(umbral))

        // Without a local baseline the transferred one arrives with its source.
        val filled = mergePersonalStateIdempotent(
            PersonalLocalState(
                watchedItems = listOf(WatchedItemRecord(13468, "Black Lotus", watchedAtEpochMs = baseNowMs))
            ),
            decoded
        ).watchedItems.single()
        assertEquals(650_000L, filled.baselineFrom(umbral))
    }

    @Test
    fun watchBaseline_fromAhledger_isResetQuietlyAndNeverComparedWithUmbral() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            // Saved before price sources were recorded, so the baseline came from AHledger.
            val personalStore = InMemoryPersonalStore(
                PersonalLocalState(
                    watchedItems = listOf(
                        WatchedItemRecord(
                            itemId = 13468,
                            itemName = "Black Lotus",
                            baselineBuyoutCopper = 1_000_000L,
                            watchedAtEpochMs = baseNowMs - 86_400_000L
                        )
                    )
                )
            )
            val vm = MaruViewModel(
                repository = fakeRepo(testHero()),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = personalStore,
                clockMillis = { baseNowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                marketHistoryStore = InMemoryMarketHistoryStore(),
                priceSource = com.example.data.UmbralMarketClient(context, ioDispatcher = dispatcher),
                marketLoader = { region, ruleset, faction, _ ->
                    MarketFetchBundle(
                        items = mapOf(
                            13468 to liveQuote(13468, "Black Lotus", 650_000L)
                                .copy(sourceId = com.example.domain.MarketPriceSourceId.UMBRAL)
                        ),
                        sourceSummary = "Umbral",
                        lastSyncedEpochMs = baseNowMs,
                        isLiveApi = true,
                        region = region,
                        ruleset = ruleset,
                        faction = faction,
                        diagnostics = MarketRefreshDiagnostics(
                            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                            region = region,
                            ruleset = ruleset,
                            playerSummary = "Umbral",
                            technicalDetails = "ok",
                            endpointLabel = "Umbral Market",
                            httpStatus = 200,
                            responseFormatSummary = "json",
                            usableQuoteCount = 1,
                            attemptedAtEpochMs = baseNowMs,
                            retainedVerifiedAtEpochMs = baseNowMs
                        ),
                        sourceId = com.example.domain.MarketPriceSourceId.UMBRAL
                    )
                }
            )
            vmStore.put("vm", vm)
            val everAlerted = mutableListOf<MarketAlert>()
            val collectJob = backgroundScope.launch(dispatcher) {
                vm.uiState.collect { everAlerted += it.marketRadarSummary.alerts }
            }
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            repeat(60) {
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
            assertEquals(650_000L, vm.uiState.value.watchStatuses.single().currentBuyoutCopper)
            assertTrue("An AHledger baseline must not trigger an Umbral alert", everAlerted.isEmpty())
            assertFalse(vm.uiState.value.watchStatuses.single().baselineCopper == 1_000_000L)
            val saved = personalStore.state.value.watchedItems.single()
            assertEquals("Black Lotus", saved.itemName)
            assertFalse("The old baseline must be reset in storage", saved.baselineBuyoutCopper == 1_000_000L)
            collectJob.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun watchBaselineCapture_andSwingThresholds_filterSmallCopperNoiseAndSmallPctMoves() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
        val hero = testHero()
        val personalStore = InMemoryPersonalStore()
        val historyStore = InMemoryMarketHistoryStore()
        val unobservedEarthWith7dAvg = ProactiveSynthesizer.unobservedMarketItem(
            itemId = 7067,
            name = "Elemental Earth",
            category = "Trade Goods",
            rarity = ItemRarity.COMMON,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        ).copy(marketAvg7dCopper = 55_000L)

        val vmStore = androidx.lifecycle.ViewModelStore()
        val vm = MaruViewModel(
            repository = fakeRepo(hero),
            marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
            personalStore = personalStore,
            clockMillis = { baseNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            marketHistoryStore = historyStore,
            marketLoader = { region, ruleset, faction, _ ->
                MarketFetchBundle(
                    items = mapOf(
                        13468 to liveQuote(13468, "Black Lotus", 1_000_000L),
                        7067 to unobservedEarthWith7dAvg
                    ),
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
                        responseFormatSummary = "AHL1",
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

        vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        awaitCondition { vm.uiState.value.marketItems.containsKey(13468) }

        // Watching a live item auto-captures its current buyout as the baseline.
        vm.toggleWatchItem(itemId = 13468, itemName = "Black Lotus", sourceKind = WatchSourceKind.MARKET)
        val lotusWatch = personalStore.state.value.watchedItems.firstOrNull { it.itemId == 13468 }
        assertNotNull(lotusWatch)
        assertEquals(1_000_000L, lotusWatch?.baselineBuyoutCopper)
        // With AHledger as the active source, its own captured baseline stays in use.
        awaitCondition { vm.uiState.value.watchStatuses.any { it.record.itemId == 13468 } }
        assertEquals(WatchBaselineSource.CAPTURED, vm.uiState.value.watchStatuses.first { it.record.itemId == 13468 }.baselineSource)

        // Watching an item without a live quote falls back to its 7d average baseline.
        vm.toggleWatchItem(itemId = 7067, itemName = "Elemental Earth", sourceKind = WatchSourceKind.FARM)
        val earthWatch = personalStore.state.value.watchedItems.firstOrNull { it.itemId == 7067 }
        assertNotNull(earthWatch)
        assertEquals(55_000L, earthWatch?.baselineBuyoutCopper)

        // Toggling again stops watching the item.
        vm.toggleWatchItem(itemId = 7067)
        assertNull(personalStore.state.value.watchedItems.firstOrNull { it.itemId == 7067 })
        collectJob.cancel()
        vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }

        // Pure MarketAlertEngine.evaluateWatched noise filtering vs meaningful swings:
        val watched = listOf(
            WatchedItemRecord(itemId = 2447, itemName = "Peacebloom", baselineBuyoutCopper = 500L, watchedAtEpochMs = baseNowMs),
            WatchedItemRecord(itemId = 13468, itemName = "Black Lotus", baselineBuyoutCopper = 1_000_000L, watchedAtEpochMs = baseNowMs),
            WatchedItemRecord(itemId = 13464, itemName = "Golden Sansam", baselineBuyoutCopper = 100_000L, watchedAtEpochMs = baseNowMs)
        )

        // 1) Small copper noise (-40% on Peacebloom, 2s delta < 50s Aggressive floor) AND small % move (-10% on Lotus < 15% floor) -> 0 alerts.
        val quietMarket = mapOf(
            2447 to liveQuote(2447, "Peacebloom", 300L),
            13468 to liveQuote(13468, "Black Lotus", 900_000L),
            13464 to liveQuote(13464, "Golden Sansam", 108_000L)
        )
        val (quietSummary, _) = MarketAlertEngine.evaluateWatched(
            watchedItems = watched,
            marketItems = quietMarket,
            config = MarketAlertConfig(sensitivity = MarketAlertSensitivity.AGGRESSIVE),
            nowMs = baseNowMs
        )
        assertTrue("Expected noise and sub-15% moves to be filtered out", quietSummary.isEmpty)

        // 2) Meaningful drop (-22% and -22g on Lotus) + meaningful spike (+35% and +3.5g on Sansam) -> both fire on Balanced.
        val swingMarket = mapOf(
            2447 to liveQuote(2447, "Peacebloom", 200L), // still below copper floor -> stays quiet
            13468 to liveQuote(13468, "Black Lotus", 780_000L),
            13464 to liveQuote(13464, "Golden Sansam", 135_000L)
        )
        val (swingSummary, statuses) = MarketAlertEngine.evaluateWatched(
            watchedItems = watched,
            marketItems = swingMarket,
            config = MarketAlertConfig(sensitivity = MarketAlertSensitivity.BALANCED),
            nowMs = baseNowMs
        )
        assertEquals(2, swingSummary.totalCount)
        assertEquals(1, swingSummary.snipeCount)
        assertEquals(1, swingSummary.spikeCount)
        val lotusAlert = swingSummary.alerts.first { it.itemId == 13468 }
        assertEquals(MarketAlertKind.SNIPE, lotusAlert.kind)
        assertEquals(WatchBaselineSource.CAPTURED, lotusAlert.baselineSource)
        assertEquals(MarketAlertKind.SPIKE, swingSummary.alerts.first { it.itemId == 13464 }.kind)
        assertNull(statuses.first { it.record.itemId == 2447 }.activeAlert)
    }

    @Test
    fun campfire_staysQuietForUnwatchedOrLegacyCraftActivity_andAlertsOnlyOnWatchedPriceSwing() {
        val hero = testHero()
        val charKey = CampfireMemory.key(hero)
        val baseline = CharacterHearthBaseline(
            characterKey = charKey,
            characterId = hero.id,
            firstSeenEpochMs = baseNowMs - TimeUnit.DAYS.toMillis(3),
            firstSeenLevel = 60,
            lastObservedLevel = 60
        )
        val legacyCraftSync = CampfireSync(
            gear = hero,
            previousGear = hero,
            checked = baseNowMs - TimeUnit.MINUTES.toMillis(5),
            gearObserved = baseNowMs - TimeUnit.MINUTES.toMillis(5),
            hasNewResult = true,
            destinationKind = CampfireDestinationKind.VIEW_CRAFT,
            destinationRecipeId = 9144,
            destinationRecipeName = "Wildvine Potion",
            destinationRecipeGain = 1883L,
            lines = listOf("Wildvine Potion — Crafting earns 18s 83c more per batch")
        )
        val legacyBankInsight = SketchbookMemoryRecord(
            id = "bank_legacy_1",
            characterId = hero.id,
            characterKey = charKey,
            characterName = hero.name,
            wowClass = hero.wowClass,
            observedAtEpochMs = baseNowMs - TimeUnit.MINUTES.toMillis(5),
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Wildvine Potion",
            caption = "Legacy unprompted bank craft verdict",
            recipeId = 9144,
            recipeName = "Wildvine Potion",
            recipeGainCopper = 1883L
        )

        // Without watched price swings, Campfire stays calmly quiet even when legacy VIEW_CRAFT / BANK_INSIGHT exist.
        val quietVerdict = HearthCompanion.evaluateArrival(
            activeHero = hero,
            gearMemory = null,
            summary = legacyCraftSync,
            baseline = baseline,
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = listOf(legacyBankInsight),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = baseNowMs - TimeUnit.HOURS.toMillis(2),
            nowMs = baseNowMs,
            watchAlertSummary = MarketAlertSummary()
        )
        assertEquals(HearthArrivalKind.QUIET_SLEEP, quietVerdict.kind)

        // When a watched item swings past threshold, Campfire surfaces WATCH_PRICE_SWING and opens Gold -> Watch.
        val lotusAlert = MarketAlert(
            itemId = 13468,
            itemName = "Black Lotus",
            kind = MarketAlertKind.SNIPE,
            currentBuyoutCopper = 720_000L,
            baselineCopper = 1_000_000L,
            ratioVsBaseline = 0.72,
            deltaCopper = -280_000L,
            sampleCount = 4,
            listedQuantity = 3,
            isPinned = true,
            observedAtEpochMs = baseNowMs,
            baselineSource = WatchBaselineSource.CAPTURED
        )
        val alertSummary = MarketAlertSummary(
            alerts = listOf(lotusAlert),
            snipeCount = 1,
            spikeCount = 0,
            pinnedCount = 1,
            sensitivity = MarketAlertSensitivity.BALANCED
        )

        val watchVerdict = HearthCompanion.evaluateArrival(
            activeHero = hero,
            gearMemory = null,
            summary = legacyCraftSync,
            baseline = baseline,
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = listOf(legacyBankInsight),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = mapOf(13468 to liveQuote(13468, "Black Lotus", 720_000L)),
            lastAppOpenEpochMs = baseNowMs - TimeUnit.HOURS.toMillis(2),
            nowMs = baseNowMs,
            watchAlertSummary = alertSummary
        )
        assertEquals(HearthArrivalKind.WATCH_PRICE_SWING, watchVerdict.kind)
        assertEquals(13468, watchVerdict.watchAlert?.itemId)

        var openedWatchItemId: Int? = null
        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        sessionSummary = legacyCraftSync,
                        characterHearthBaselines = mapOf(charKey to baseline),
                        sketchbookMemories = listOf(legacyBankInsight),
                        marketItems = mapOf(13468 to liveQuote(13468, "Black Lotus", 720_000L)),
                        marketRadarSummary = alertSummary,
                        lastAppOpenEpochMs = baseNowMs - TimeUnit.HOURS.toMillis(2)
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onOpenWatchItem = { openedWatchItemId = it },
                    reducedMotionOverride = true,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.onNodeWithTag("campfire_arrival_greeting").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_watch_swing_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_craft_observation_row").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_arrival_action").performScrollTo().performClick()
        assertEquals(13468, openedWatchItemId)

        // End-to-end ViewModel routing from Campfire opens Gold -> Watch focused on the watched item.
        runTest {
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            val vmStore = androidx.lifecycle.ViewModelStore()
            try {
                val vm = MaruViewModel(
                    repository = fakeRepo(hero),
                    marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                    personalStore = InMemoryPersonalStore(),
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L,
                    autoFetchOnInit = false
                )
                vmStore.put("vm", vm)
                val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                vm.openWatchFromCampfire(13468)
                advanceUntilIdle()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertEquals(MaruTab.MAKE_GOLD, vm.uiState.value.selectedTab)
                assertEquals(MakeGoldSegment.WATCH, vm.uiState.value.makeGoldFilter.segment)
                assertEquals(13468, vm.uiState.value.makeGoldFilter.focusedWatchItemId)
                collectJob.cancel()
            } finally {
                vmStore.clear()
                Dispatchers.resetMain()
            }
        }
    }

    @Test
    fun buildUnifiedItemSheetData_wiresWatchStateAcrossFarmAndSheetRoot() {
        val baseState = MaruUiState(
            activeCharacter = testHero(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItems = mapOf(7067 to liveQuote(7067, "Elemental Earth", 55_000L))
        )

        val unwatchedSheet = buildUnifiedItemSheetData(
            itemId = 7067,
            uiState = baseState,
            nowMs = baseNowMs
        )
        assertNotNull(unwatchedSheet.farmContext)
        assertFalse(unwatchedSheet.farmContext!!.isPinned)
        assertFalse(unwatchedSheet.isWatched)

        val watchedViaList = buildUnifiedItemSheetData(
            itemId = 7067,
            uiState = baseState.copy(
                watchedItems = listOf(
                    WatchedItemRecord(
                        itemId = 7067,
                        itemName = "Elemental Earth",
                        baselineBuyoutCopper = 55_000L,
                        watchedAtEpochMs = baseNowMs,
                        sourceKind = WatchSourceKind.FARM
                    )
                )
            ),
            nowMs = baseNowMs
        )
        assertNotNull(watchedViaList.farmContext)
        assertTrue(watchedViaList.farmContext!!.isPinned)
        assertTrue(watchedViaList.isWatched)

        val watchedViaPinnedRadar = buildUnifiedItemSheetData(
            itemId = 7067,
            uiState = baseState.copy(
                marketRadarPrefs = MarketRadarPreferences(pinnedItemIds = setOf(7067))
            ),
            nowMs = baseNowMs
        )
        assertNotNull(watchedViaPinnedRadar.farmContext)
        assertTrue(watchedViaPinnedRadar.farmContext!!.isPinned)
        assertTrue(watchedViaPinnedRadar.isWatched)
    }
}
