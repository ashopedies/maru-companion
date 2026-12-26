package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.LinkedLuaFile
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesReadResult
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.UpgradeScanResult
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MarketPriceObservationInput
import com.example.data.local.MaruLocalDatabase
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.DealScore
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.FreshnessButtonSemantics
import com.example.ui.components.MaruFreshnessScanButton
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
import java.util.TimeZone
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ManualScanFreshnessAndPerformanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = StandardTestDispatcher()
    private val baseNowMs = 1_798_000_000_000L // deterministic anchor

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildHero(
        id: String,
        name: String,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.Normal,
        faction: WowFaction = WowFaction.HORDE,
        wowClass: WowClass = WowClass.SHAMAN,
        level: Int = 60,
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.CHEST,
                itemId = 14637,
                name = "Cadaverous Armor",
                rarity = ItemRarity.RARE,
                itemLevel = 61,
                stats = CharacterStats(agility = 8.0, stamina = 8.0, attackPower = 60.0)
            )
        )
    ): ForeverCharacter = ForeverCharacter(
        id = id,
        name = name,
        region = region,
        ruleset = ruleset,
        faction = faction,
        wowClass = wowClass,
        spec = wowClass.specs.first(),
        level = level,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private fun verifiedMarketBundle(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        itemId: Int,
        itemName: String,
        copper: Long,
        observedMs: Long
    ): MarketFetchBundle = MarketFetchBundle(
        region = region,
        ruleset = ruleset,
        faction = faction,
        items = mapOf(
            itemId to MarketItemSnapshot(
                itemId = itemId,
                name = itemName,
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = copper,
                marketAvg7dCopper = copper,
                quantity = 8,
                volatilityPct = 2.0,
                pctVsAvg = 0.0,
                dealScore = DealScore.FAIR,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = region,
                observedRuleset = ruleset,
                observedAtEpochMs = observedMs,
                sourceLabel = "AHledger"
            )
        ),
        sourceSummary = "${region.code} ${ruleset.apiName} · ${faction.label} · scanned",
        lastSyncedEpochMs = observedMs,
        isLiveApi = true,
        refreshFailed = false,
        diagnostics = MarketRefreshDiagnostics(
            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
            region = region,
            ruleset = ruleset,
            playerSummary = "Live quotes loaded",
            technicalDetails = "HTTP 200",
            endpointLabel = "AHledger",
            httpStatus = 200,
            usableQuoteCount = 1,
            attemptedAtEpochMs = observedMs
        )
    )

    private fun failedMarketBundle(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        attemptedAtMs: Long,
        retainedAtMs: Long?
    ): MarketFetchBundle = MarketFetchBundle(
        region = region,
        ruleset = ruleset,
        faction = faction,
        items = emptyMap(),
        sourceSummary = "Refresh failed",
        lastSyncedEpochMs = 0L,
        isLiveApi = false,
        refreshFailed = true,
        diagnostics = MarketRefreshDiagnostics(
            outcome = MarketRefreshOutcome.NETWORK_FAILURE,
            region = region,
            ruleset = ruleset,
            playerSummary = "Network unreachable",
            technicalDetails = "Offline",
            endpointLabel = "AHledger",
            attemptedAtEpochMs = attemptedAtMs,
            retainedVerifiedAtEpochMs = retainedAtMs
        )
    )

    private fun sampleUpgradeScan(observedMs: Long, itemId: Int = 12632): UpgradeScanResult = UpgradeScanResult(
        observed = observedMs,
        scored = 12,
        positive = 1,
        skipReasons = emptyMap(),
        offers = listOf(
            UpgradeCandidateResult(
                item = CatalogItem(
                    itemId = itemId,
                    name = "Storm Gauntlets",
                    slot = GearSlot.HANDS,
                    itemLevel = 59,
                    requiredLevel = 54,
                    rarity = ItemRarity.RARE,
                    acquireType = ItemAcquireType.AH_BOE,
                    sourceLocation = "Auction House",
                    bossOrQuestName = "BoE",
                    suitableClasses = setOf(WowClass.SHAMAN),
                    expectedOutscaleLevel = 60,
                    stats = CharacterStats(intellect = 7.0, spellPower = 21.0)
                ),
                currentItemName = "Empty",
                metricDelta = 18.5,
                pctGain = 5.4,
                metricUnit = "pts",
                longevityLabel = "Pre-raid",
                ahPriceCopper = 450_000L,
                copperPerDps = 24_324L
            )
        ),
        refreshFailed = false,
        profileLabel = "Enhancement"
    )

    // -------------------------------------------------------------------------
    // 1. Cold startup, background resume, and tab switching trigger ZERO scans
    // -------------------------------------------------------------------------

    @Test
    fun coldStartup_connectivityRegained_andTabSwitching_doNotTriggerUnsolicitedScans_orDomainRecompute() =
        runTest(testDispatcher) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .build()
            try {
                val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })
                val hero = buildHero("hero_eu", "Torka")
                repo.saveCharacter(hero)
                repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)

                val store = InMemoryPersonalStore()
                store.saveArmoryProfile(
                    SavedArmoryProfileRecord(
                        armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/torka",
                        locale = "en-us",
                        characterId = hero.id,
                        cachedCharacter = hero,
                        lastSuccessfulImportMs = baseNowMs - TimeUnit.HOURS.toMillis(3)
                    )
                )

                var marketFetches = 0
                var upgradeScans = 0
                var guildFetches = 0
                var luaReads = 0

                val fakeLuaReader = object : SavedVariablesDocumentReader {
                    override fun takePersistableReadPermission(uriString: String) = true
                    override suspend fun readDocument(uriString: String): SavedVariablesReadResult {
                        luaReads += 1
                        return SavedVariablesReadResult.Unavailable("should not be read automatically")
                    }
                }
                store.saveLinkedLuaFiles(
                    listOf(LinkedLuaFile(uriString = "content://test/Syndicator.lua", displayName = "Syndicator.lua"))
                )

                // Default MaruViewModel (autoFetchOnInit defaults to false)
                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = store,
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L,
                    marketLoader = { region, ruleset, faction, _ ->
                        marketFetches += 1
                        verifiedMarketBundle(region, ruleset, faction, 13423, "Stonescale Oil", 12_000L, baseNowMs)
                    },
                    upgradeScanRunner = { _, _, _, _, _ ->
                        upgradeScans += 1
                        sampleUpgradeScan(baseNowMs)
                    },
                    guildFetcher = { _, _, _ ->
                        guildFetches += 1
                        GuildFetchResult.Failure("Should not auto-fetch", "")
                    },
                    savedVariablesReader = fakeLuaReader
                )

                val collector = launch { vm.uiState.collect() }
                advanceUntilIdle()

                // Cold startup: zero unsolicited external scans
                assertEquals(0, marketFetches)
                assertEquals(0, upgradeScans)
                assertEquals(0, guildFetches)
                assertEquals(0, luaReads)
                assertFalse(vm.uiState.value.isRefreshingMarket)
                assertFalse(vm.uiState.value.isScanningAhUpgrades)
                assertNotNull(vm.uiState.value.activeCharacter)
                assertEquals("Torka", vm.uiState.value.activeCharacter?.name)

                val evalsAfterColdStart = vm.personalDomainEvalCount

                // Connectivity regained & tab switching: zero scans AND zero redundant domain recomputes
                vm.onConnectivityRegained()
                vm.selectTab(MaruTab.MAKE_GOLD)
                vm.selectTab(MaruTab.SIM)
                vm.selectTab(MaruTab.GUILD)
                vm.selectTab(MaruTab.ARMORY)
                vm.selectTab(MaruTab.CAMPFIRE)
                advanceUntilIdle()

                assertEquals(0, marketFetches)
                assertEquals(0, upgradeScans)
                assertEquals(0, guildFetches)
                assertEquals(0, luaReads)
                assertEquals(
                    "Tab switches must not re-run SimEngine/MakeGoldEngine domain pipelines",
                    evalsAfterColdStart,
                    vm.personalDomainEvalCount
                )

                // Switching market pool via settings/Armory must also NOT trigger unsolicited network fetch
                vm.updateRegionRulesetFaction(WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
                advanceUntilIdle()
                assertEquals(0, marketFetches)

                collector.cancel()
            } finally {
                db.close()
            }
        }

    // -------------------------------------------------------------------------
    // 2. Manual scan actions still initiate the intended operations & record freshness
    // -------------------------------------------------------------------------

    @Test
    fun manualScanActions_initiateIntendedOperations_andPersistFreshness() = runTest(testDispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        try {
            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })
            val hero = buildHero("hero_eu", "Torka")
            repo.saveCharacter(hero)
            repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)
            val store = InMemoryPersonalStore()

            var marketCalls = 0
            var gearRefreshCalls = 0
            var guildCalls = 0

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(),
                personalStore = store,
                clockMillis = { baseNowMs },
                tickIntervalMs = 0L,
                marketLoader = { region, ruleset, faction, _ ->
                    marketCalls += 1
                    verifiedMarketBundle(region, ruleset, faction, 13423, "Stonescale Oil", 15_000L, baseNowMs)
                },
                upgradeScanRunner = { _, _, refresh, _, _ ->
                    if (refresh) gearRefreshCalls += 1
                    sampleUpgradeScan(baseNowMs)
                },
                guildFetcher = { region, slug, name ->
                    guildCalls += 1
                    GuildFetchResult.Success(
                        GuildSnapshot(
                            guildKey = GuildLedger.guildKey(region, slug),
                            slug = slug,
                            name = name ?: "Test Guild",
                            region = region,
                            faction = WowFaction.HORDE,
                            ruleset = WowRuleset.Normal,
                            memberCount = 1,
                            members = listOf(GuildRosterMemberSnapshot("torka", "Torka", 60, WowClass.SHAMAN, 0, "Leader")),
                            observedAtEpochMs = baseNowMs,
                            guildUrl = GuildLedger.canonicalGuildUrl(region, slug),
                            isComplete = true
                        )
                    )
                }
            )
            val collector = launch { vm.uiState.collect() }
            advanceUntilIdle()

            // Manual market scan
            vm.refreshMarketAndNews()
            advanceUntilIdle()
            assertEquals(1, marketCalls)
            val ahKey = DataFreshnessPolicy.ahMarketScopeKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            assertEquals(baseNowMs, store.state.value.sourceFreshness[ahKey]?.lastSyncedAtMs)
            assertEquals(baseNowMs, store.state.value.sourceFreshness[ahKey]?.dataObservedAtMs)

            // Manual Gear AH upgrade scan
            vm.scanAhUpgrades(refresh = true)
            advanceUntilIdle()
            assertEquals(1, gearRefreshCalls)
            val gearKey = DataFreshnessPolicy.gearScanScopeKey(hero.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            assertNotNull(store.state.value.sourceFreshness[gearKey]?.scoringProfileKey)
            assertTrue(vm.uiState.value.hasExactGearScanForCurrentScoring)

            // Manual Guild sync
            vm.followAndSyncGuild(WowRegion.EU, "hearth-crew", "Hearth Crew")
            advanceUntilIdle()
            assertEquals(1, guildCalls)
            val guildKey = GuildLedger.guildKey(WowRegion.EU, "hearth-crew")
            val guildFreshKey = DataFreshnessPolicy.guildScopeKey(guildKey)
            assertEquals(baseNowMs, store.state.value.sourceFreshness[guildFreshKey]?.dataObservedAtMs)

            collector.cancel()
        } finally {
            db.close()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Controllable-clock freshness thresholds, relative labels, sync vs observation time
    // -------------------------------------------------------------------------

    @Test
    fun freshnessPolicy_thresholds_relativeLabels_andSyncVsObservationDistinction() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = 1_798_040_000_000L

        // Relative age labels
        assertEquals("just now", DataFreshnessPolicy.formatFreshnessAge(now - 20_000L, now, utc))
        assertEquals("12m ago", DataFreshnessPolicy.formatFreshnessAge(now - TimeUnit.MINUTES.toMillis(12), now, utc))
        assertEquals("2h ago", DataFreshnessPolicy.formatFreshnessAge(now - TimeUnit.HOURS.toMillis(2), now, utc))
        assertEquals("Yesterday", DataFreshnessPolicy.formatFreshnessAge(now - TimeUnit.HOURS.toMillis(26), now, utc))
        assertEquals("3d ago", DataFreshnessPolicy.formatFreshnessAge(now - TimeUnit.DAYS.toMillis(3), now, utc))

        // Never scanned
        val never = DataFreshnessPolicy.evaluate(FreshnessSource.AH_MARKET, nowMs = now)
        assertEquals(DataFreshnessTier.NEVER_SCANNED, never.tier)
        assertEquals("Scan now", never.primaryButtonLabel)

        // AH market: 30m fresh threshold
        val ahFresh = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(12),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(12),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.FRESH, ahFresh.tier)
        assertEquals("✓ Scanned 12m ago", ahFresh.primaryButtonLabel)

        val ahUseful = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(35),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(35),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, ahUseful.tier)
        assertEquals("Refresh · 35m ago", ahUseful.primaryButtonLabel)

        // Critical rule: newly downloaded OLD snapshot must NOT appear newly observed!
        val downloadedOldSnapshot = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(1), // synced 1m ago
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(3), // provider snapshot is 3h old!
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, downloadedOldSnapshot.tier)
        assertEquals("Refresh · 3h ago", downloadedOldSnapshot.primaryButtonLabel)
        assertTrue(downloadedOldSnapshot.detailHint.orEmpty().contains("Checked 1m ago"))

        // Character Armory: 2h fresh threshold
        val armoryFresh = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.CHARACTER_ARMORY,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(90),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(90),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.FRESH, armoryFresh.tier)

        val armoryOutdated = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.CHARACTER_ARMORY,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(3),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(3),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, armoryOutdated.tier)

        // Guild roster: 4h fresh threshold
        val guildFresh = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.GUILD_ROSTER,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(3),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(3),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.FRESH, guildFresh.tier)

        val guildOutdated = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.GUILD_ROSTER,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(5),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(5),
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, guildOutdated.tier)

        // Linked SavedVariables: source file modification overrides recent sync
        val luaModified = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.LINKED_SAVED_VARIABLES,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(10),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(10),
            isSourceFileModified = true,
            scanNoun = "sync",
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, luaModified.tier)
        assertTrue(luaModified.isSourceFileModified)
        assertEquals("File updated · Sync", luaModified.primaryButtonLabel)

        // Failed scan preserves last successful scan age
        val failed = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(2),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(2),
            lastAttemptFailed = true,
            timeZone = utc
        )
        assertEquals(DataFreshnessTier.FAILED, failed.tier)
        assertEquals("Retry scan", failed.primaryButtonLabel)
        assertEquals("Last successful scan 2h ago", failed.secondaryLabel)
    }

    // -------------------------------------------------------------------------
    // 4. Failed & partial scans preserve previous successful data and timestamps
    // -------------------------------------------------------------------------

    @Test
    fun failedAndPartialScans_preservePreviousSuccessfulDataAndFreshnessTimestamps() =
        runTest(testDispatcher) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .build()
            try {
                var currentClock = baseNowMs
                val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { currentClock })
                val hero = buildHero("hero_eu", "Torka")
                repo.saveCharacter(hero)
                repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)
                val store = InMemoryPersonalStore()

                var failNextMarket = false
                var failNextGear = false

                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = store,
                    clockMillis = { currentClock },
                    tickIntervalMs = 0L,
                    marketLoader = { region, ruleset, faction, _ ->
                        if (failNextMarket) {
                            failedMarketBundle(region, ruleset, faction, currentClock, baseNowMs)
                        } else {
                            verifiedMarketBundle(region, ruleset, faction, 13423, "Stonescale Oil", 14_000L, currentClock)
                        }
                    },
                    upgradeScanRunner = { _, _, _, _, _ ->
                        if (failNextGear) {
                            UpgradeScanResult(
                                observed = 0L,
                                scored = 0,
                                positive = 0,
                                skipReasons = emptyMap(),
                                offers = emptyList(),
                                refreshFailed = true
                            )
                        } else {
                            sampleUpgradeScan(currentClock)
                        }
                    }
                )
                val collector = launch { vm.uiState.collect() }
                advanceUntilIdle()

                // Initial successful scans at baseNowMs
                vm.refreshMarketAndNews()
                vm.scanAhUpgrades(refresh = true)
                advanceUntilIdle()

                val ahKey = DataFreshnessPolicy.ahMarketScopeKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                val gearKey = DataFreshnessPolicy.gearScanScopeKey(hero.id, WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                assertEquals(baseNowMs, store.state.value.sourceFreshness[ahKey]?.dataObservedAtMs)
                assertEquals(14_000L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)
                assertEquals(1, vm.uiState.value.ahUpgradeScan?.offers?.size)

                // Advance clock 2 hours and fail both scans
                currentClock = baseNowMs + TimeUnit.HOURS.toMillis(2)
                failNextMarket = true
                failNextGear = true
                vm.refreshMarketAndNews()
                vm.scanAhUpgrades(refresh = true)
                advanceUntilIdle()

                // Previous successful timestamps and cached results MUST be preserved
                assertEquals(baseNowMs, store.state.value.sourceFreshness[ahKey]?.lastSyncedAtMs)
                assertEquals(baseNowMs, store.state.value.sourceFreshness[ahKey]?.dataObservedAtMs)
                assertEquals(baseNowMs, store.state.value.sourceFreshness[gearKey]?.lastSyncedAtMs)
                assertEquals(14_000L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)
                assertEquals(1, vm.uiState.value.ahUpgradeScan?.offers?.size)
                assertEquals(MarketRefreshOutcome.NETWORK_FAILURE, vm.uiState.value.marketDiagnostics?.outcome)

                collector.cancel()
            } finally {
                db.close()
            }
        }

    // -------------------------------------------------------------------------
    // 5. Freshness survives application restart (SharedPreferencesPersonalStore)
    // -------------------------------------------------------------------------

    @Test
    fun persistedFreshness_andLinkedLuaModificationTime_surviveAppRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_freshness_restart_${System.nanoTime()}"
        val ahKey = DataFreshnessPolicy.ahMarketScopeKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val gearKey = DataFreshnessPolicy.gearScanScopeKey("hero_1", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        store1.recordSourceFreshness(
            PersistedSourceFreshness(
                scopeKey = ahKey,
                sourceId = FreshnessSource.AH_MARKET.id,
                lastSyncedAtMs = baseNowMs,
                dataObservedAtMs = baseNowMs - TimeUnit.MINUTES.toMillis(5)
            )
        )
        store1.recordSourceFreshness(
            PersistedSourceFreshness(
                scopeKey = gearKey,
                sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
                lastSyncedAtMs = baseNowMs,
                dataObservedAtMs = baseNowMs - TimeUnit.MINUTES.toMillis(5),
                scoringProfileKey = "60|shaman_enh|chest:14637",
                marketObservedAtMs = baseNowMs - TimeUnit.MINUTES.toMillis(5)
            )
        )
        store1.saveLinkedLuaFiles(
            listOf(
                LinkedLuaFile(
                    uriString = "content://drive/Syndicator.lua",
                    displayName = "Syndicator.lua",
                    detectedKind = "Syndicator",
                    lastSyncedAtMs = baseNowMs,
                    lastSyncedSourceModifiedMs = baseNowMs - 60_000L,
                    lastSyncedContentSha256 = "abc123"
                )
            )
        )

        // Simulate full cold restart with a fresh SharedPreferencesPersonalStore instance
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val restoredAh = store2.state.value.sourceFreshness[ahKey]
        val restoredGear = store2.state.value.sourceFreshness[gearKey]
        val restoredLua = store2.state.value.linkedLuaFiles.single()

        assertNotNull(restoredAh)
        assertEquals(baseNowMs, restoredAh?.lastSyncedAtMs)
        assertEquals(baseNowMs - TimeUnit.MINUTES.toMillis(5), restoredAh?.dataObservedAtMs)
        assertEquals("60|shaman_enh|chest:14637", restoredGear?.scoringProfileKey)
        assertEquals(baseNowMs - 60_000L, restoredLua.lastSyncedSourceModifiedMs)
        assertEquals("abc123", restoredLua.lastSyncedContentSha256)
    }

    // -------------------------------------------------------------------------
    // 6. Shared market data reused only when compatible & character switching restores cache
    // -------------------------------------------------------------------------

    @Test
    fun characterSwitching_restoresCompatibleCachedMarket_andIsolatesIncompatiblePools() =
        runTest(testDispatcher) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .build()
            try {
                val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })
                val euHorde1 = buildHero("eu_1", "Torka", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                val euHorde2 = buildHero("eu_2", "Wita", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, WowClass.PRIEST)
                val usAlliance = buildHero("us_1", "Alden", WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE, WowClass.PALADIN)
                repo.saveCharacter(euHorde1)
                repo.saveCharacter(euHorde2)
                repo.saveCharacter(usAlliance)
                repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, euHorde1.id)

                val store = InMemoryPersonalStore()
                var networkCalls = 0

                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = store,
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L,
                    marketLoader = { region, ruleset, faction, _ ->
                        networkCalls += 1
                        val price = if (region == WowRegion.EU) 11_111L else 99_999L
                        verifiedMarketBundle(region, ruleset, faction, 13423, "Stonescale Oil", price, baseNowMs)
                    }
                )
                val collector = launch { vm.uiState.collect() }
                advanceUntilIdle()

                // Manual refresh on EU Normal Horde
                vm.refreshMarketAndNews()
                advanceUntilIdle()
                assertEquals(1, networkCalls)
                assertEquals(11_111L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                // Switch to second EU Normal Horde character -> compatible market data is reused with 0 network calls!
                vm.selectCharacter(euHorde2.id)
                advanceUntilIdle()
                assertEquals(1, networkCalls)
                assertEquals(euHorde2.id, vm.uiState.value.activeCharacter?.id)
                assertEquals(11_111L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                // Switch to US PvP Alliance character -> incompatible EU Normal Horde quotes MUST NOT leak!
                vm.selectCharacter(usAlliance.id)
                advanceUntilIdle()
                assertEquals(1, networkCalls) // still zero automatic network calls!
                assertEquals(usAlliance.id, vm.uiState.value.activeCharacter?.id)
                assertNull(vm.uiState.value.marketItems[13423])

                // Switch back to EU Normal Horde -> cached EU quotes immediately restored offline!
                vm.selectCharacter(euHorde1.id)
                advanceUntilIdle()
                assertEquals(1, networkCalls)
                assertEquals(11_111L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                collector.cancel()
            } finally {
                db.close()
            }
        }

    // -------------------------------------------------------------------------
    // 7. Fresh market data with outdated character-specific Gear scoring
    // -------------------------------------------------------------------------

    @Test
    fun freshMarketData_withOutdatedCharacterScoring_reportsRecalculateInsteadOfFresh() {
        val now = baseNowMs
        val ahScope = DataFreshnessPolicy.ahMarketScopeKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
        val gearScope = DataFreshnessPolicy.gearScanScopeKey("hero_1", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

        // Underlying AH market was refreshed 5 minutes ago (FRESH!)
        val freshMarket = PersistedSourceFreshness(
            scopeKey = ahScope,
            sourceId = FreshnessSource.AH_MARKET.id,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(5),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(5)
        )
        // Gear scoring was computed for an OLD equipment/Poise profile
        val oldGearScoring = PersistedSourceFreshness(
            scopeKey = gearScope,
            sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(20),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(20),
            scoringProfileKey = "60|shaman_enh|old_poise_v1|chest:14637",
            marketObservedAtMs = now - TimeUnit.MINUTES.toMillis(20)
        )

        val eval = DataFreshnessPolicy.evaluateGearRecommendations(
            nowMs = now,
            marketFreshness = freshMarket,
            gearFreshness = oldGearScoring,
            currentScoringProfileKey = "60|shaman_ele|new_poise_v2|chest:16841",
            hasExactCurrentScanInMemory = false
        )

        assertTrue(eval.isDerivedScoringOutdated)
        assertEquals(DataFreshnessTier.REFRESH_USEFUL, eval.tier)
        assertEquals("Recalculate", eval.primaryButtonLabel)
        assertTrue(eval.secondaryLabel.orEmpty().contains("scoring outdated", ignoreCase = true))
    }

    // -------------------------------------------------------------------------
    // 8. Duplicate scans coalesce & late async results do not overwrite newer pool
    // -------------------------------------------------------------------------

    @Test
    fun duplicateConcurrentScans_coalesce_andLateResultDoesNotOverwriteSwitchedCharacterPool() =
        runTest(testDispatcher) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .build()
            try {
                val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })
                val euChar = buildHero("eu_1", "Torka", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                val usChar = buildHero("us_1", "Alden", WowRegion.US, WowRuleset.PvP, WowFaction.ALLIANCE)
                repo.saveCharacter(euChar)
                repo.saveCharacter(usChar)
                repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, euChar.id)
                val store = InMemoryPersonalStore()

                val euDeferred = CompletableDeferred<MarketFetchBundle>()
                var euFetchCount = 0
                var usFetchCount = 0

                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = store,
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L,
                    marketLoader = { region, ruleset, faction, _ ->
                        if (region == WowRegion.EU) {
                            euFetchCount += 1
                            euDeferred.await()
                        } else {
                            usFetchCount += 1
                            verifiedMarketBundle(region, ruleset, faction, 13423, "Stonescale Oil", 55_000L, baseNowMs + 5_000L)
                        }
                    }
                )
                val collector = launch { vm.uiState.collect() }
                advanceUntilIdle()

                // Fire duplicate concurrent refreshes on EU -> must coalesce to 1 call
                vm.refreshMarketAndNews()
                vm.refreshMarketAndNews()
                vm.refreshMarketAndNews()
                advanceUntilIdle()
                assertEquals(1, euFetchCount)
                assertTrue(vm.uiState.value.isRefreshingMarket)

                // Switch to US character and refresh US while EU is still in flight
                vm.selectCharacter(usChar.id)
                advanceUntilIdle()
                vm.refreshMarketAndNews()
                advanceUntilIdle()
                assertEquals(1, usFetchCount)
                assertEquals(55_000L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                // Now late EU response arrives -> MUST NOT overwrite US active UI state!
                euDeferred.complete(
                    verifiedMarketBundle(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, 13423, "Stonescale Oil", 12_345L, baseNowMs)
                )
                advanceUntilIdle()

                assertEquals(usChar.id, vm.uiState.value.activeCharacter?.id)
                assertEquals(WowRegion.US, vm.uiState.value.region)
                assertEquals(55_000L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                // Switching back to EU finds the cached EU result cleanly
                vm.selectCharacter(euChar.id)
                advanceUntilIdle()
                assertEquals(12_345L, vm.uiState.value.marketItems[13423]?.minBuyoutCopper)

                collector.cancel()
            } finally {
                db.close()
            }
        }

    // -------------------------------------------------------------------------
    // 9. Offline startup with existing data vs first startup without cached data
    // -------------------------------------------------------------------------

    @Test
    fun offlineStartup_restoresCachedDataImmediately_andFirstStartupShowsCleanAwaitingScan() =
        runTest(testDispatcher) {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor(Runnable::run)
                .setTransactionExecutor(Runnable::run)
                .build()
            try {
                val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })

                // Case A: First startup with zero cached data
                val emptyStore = InMemoryPersonalStore()
                val firstVm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = emptyStore,
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L
                )
                assertEquals("Awaiting scan", firstVm.uiState.value.marketSourceSummary)
                assertFalse(firstVm.uiState.value.isRefreshingMarket)
                assertNull(firstVm.uiState.value.activeCharacter)

                // Case B: Offline startup with existing saved character + cached Room market history
                val hero = buildHero("hero_offline", "Torka")
                repo.saveCharacter(hero)
                repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, hero.id)
                val historyStore = InMemoryMarketHistoryStore()
                val histKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                historyStore.recordSnapshotAndPrune(
                    marketKey = histKey,
                    marketLabel = "EU Normal · Horde",
                    snapshotKey = "snap_1",
                    observations = listOf(
                        MarketPriceObservationInput(
                            itemId = 13423,
                            observedAtEpochMs = baseNowMs - TimeUnit.MINUTES.toMillis(45),
                            unitPriceCopper = 19_500L,
                            listedQuantity = 6
                        )
                    ),
                    retentionNowMs = baseNowMs,
                    priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
                )
                val populatedStore = InMemoryPersonalStore()
                populatedStore.saveArmoryProfile(
                    SavedArmoryProfileRecord(
                        armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/torka",
                        locale = "en-us",
                        characterId = hero.id,
                        cachedCharacter = hero,
                        lastSuccessfulImportMs = baseNowMs - TimeUnit.HOURS.toMillis(1)
                    )
                )

                val offlineVm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = populatedStore,
                    marketHistoryStore = historyStore,
                    clockMillis = { baseNowMs },
                    tickIntervalMs = 0L
                )
                // Even before Room emits, initialValue immediately has the cached character (no zero/empty flash!)
                assertEquals("Torka", offlineVm.uiState.value.activeCharacter?.name)

                val collector = launch { offlineVm.uiState.collect() }
                advanceUntilIdle()

                // Local Room history hydrated offline without any network call
                assertEquals(19_500L, offlineVm.uiState.value.marketItems[13423]?.minBuyoutCopper)
                assertFalse(offlineVm.uiState.value.isRefreshingMarket)
                collector.cancel()
            } finally {
                db.close()
            }
        }

    // -------------------------------------------------------------------------
    // 10. Narrow-phone (320dp) + large font (1.5x) rendering for freshness scan buttons
    // -------------------------------------------------------------------------

    @Test
    fun freshnessScanButtons_renderReadablyOnNarrowPhoneWithLargeFont_andAllowManualRefreshWhenFresh() {
        val now = baseNowMs
        var freshClicks = 0
        var failedClicks = 0
        var scanningClicks = 0

        val neverEval = DataFreshnessPolicy.evaluate(FreshnessSource.AH_MARKET, nowMs = now)
        val freshEval = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.MINUTES.toMillis(12),
            dataObservedAtMs = now - TimeUnit.MINUTES.toMillis(12)
        )
        val usefulEval = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(2),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(2)
        )
        val scanningEval = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            isScanning = true
        )
        val failedEval = DataFreshnessPolicy.evaluate(
            source = FreshnessSource.AH_MARKET,
            nowMs = now,
            lastSyncedAtMs = now - TimeUnit.HOURS.toMillis(2),
            dataObservedAtMs = now - TimeUnit.HOURS.toMillis(2),
            lastAttemptFailed = true
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                MaruTheme(darkTheme = true) {
                    Box(modifier = Modifier.width(320.dp)) {
                        Column {
                            MaruFreshnessScanButton(
                                evaluation = neverEval,
                                onClick = {},
                                modifier = Modifier.testTag("btn_never")
                            )
                            MaruFreshnessScanButton(
                                evaluation = freshEval,
                                onClick = { freshClicks += 1 },
                                modifier = Modifier.testTag("btn_fresh")
                            )
                            MaruFreshnessScanButton(
                                evaluation = usefulEval,
                                onClick = {},
                                modifier = Modifier.testTag("btn_useful")
                            )
                            MaruFreshnessScanButton(
                                evaluation = scanningEval,
                                onClick = { scanningClicks += 1 },
                                modifier = Modifier.testTag("btn_scanning")
                            )
                            MaruFreshnessScanButton(
                                evaluation = failedEval,
                                onClick = { failedClicks += 1 },
                                modifier = Modifier.testTag("btn_failed")
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("btn_never")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertTextContains("Scan now", substring = true)
            .assert(SemanticsMatcher.expectValue(FreshnessButtonSemantics.tier, DataFreshnessTier.NEVER_SCANNED.name))

        // Fresh button is still clickable for deliberate manual refresh
        composeRule.onNodeWithTag("btn_fresh")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertTextContains("✓ Scanned 12m ago", substring = true)
            .assert(SemanticsMatcher.expectValue(FreshnessButtonSemantics.tier, DataFreshnessTier.FRESH.name))
            .performClick()
        assertEquals(1, freshClicks)

        composeRule.onNodeWithTag("btn_useful")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextContains("Refresh · 2h ago", substring = true)

        // Scanning button is disabled to prevent duplicate concurrent scans
        composeRule.onNodeWithTag("btn_scanning")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertTextContains("Scanning…", substring = true)
        assertEquals(0, scanningClicks)

        composeRule.onNodeWithTag("btn_failed")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextContains("Retry scan", substring = true)
            .assertTextContains("Last successful scan 2h ago", substring = true)
            .performClick()
        assertEquals(1, failedClicks)
    }

    @Test
    fun openingSimScreen_doesNotTriggerAutomaticUpgradeScan_andManualTapTriggersScan() {
        val hero = buildHero("hero_ui", "Torka")
        val simResult = SimEngine.simulate(hero, SimConfig(), emptyMap(), null, null)
        var gearScanCalls = 0
        var lastRefreshArg: Boolean? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simResult = simResult,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = { refresh ->
                        gearScanCalls += 1
                        lastRefreshArg = refresh
                    },
                    nowMs = baseNowMs
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("Opening Gear tab must not auto-trigger AH upgrade scan", 0, gearScanCalls)

        composeRule.onNodeWithTag("ah_upgrade_scan_button")
            .assertIsDisplayed()
            .assertTextContains("Scan now", substring = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, gearScanCalls)
        assertEquals(true, lastRefreshArg)
    }

    @Test
    fun openingCampfireScreen_doesNotTriggerAutomaticUpgradeScan_andManualGatherLatestWorks() {
        val hero = buildHero("hero_camp", "Torka")
        var campfireUpgradeScanCalls = 0
        var gatherLatestCalls = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onScanAhUpgrades = { campfireUpgradeScanCalls += 1 },
                    onSync = { gatherLatestCalls += 1 },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = baseNowMs
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("Opening Campfire must not auto-trigger AH upgrade scan", 0, campfireUpgradeScanCalls)

        composeRule.onNodeWithTag("campfire_header_sync_all")
            .assertIsDisplayed()
            .assertTextContains("Gather Latest", substring = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, gatherLatestCalls)
    }
}
