package com.example

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.domain.CatalogCraftRecipe
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MaruPatchOneTest {

    private fun verifiedQuote(
        itemId: Int,
        name: String,
        unitBuyoutCopper: Long,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.PvP,
        observedAtMs: Long = 1_700_000_000_000L,
        isStale: Boolean = false
    ): MarketItemSnapshot = ProactiveSynthesizer.buildMarketAnalytics(
        itemId = itemId,
        name = name,
        category = "Consumables",
        rarity = ItemRarity.COMMON,
        currentCopper = unitBuyoutCopper,
        avg7dCopper = unitBuyoutCopper,
        quantity = 20,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        region = region,
        ruleset = ruleset,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        sourceLabel = "Test Fixture"
    )

    private fun testCharacter(): ForeverCharacter = ForeverCharacter(
        id = "char_maru",
        name = "Marublade",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.WARRIOR,
        spec = "Fury",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.SIMC_IMPORT,
        baseStats = CharacterStats(strength = 120.0, hitPct = 6.0, critPct = 18.0)
    )

    // --- Fix 2: Provenance, staleness, batch yield craft math, and pool isolation ---

    @Test
    fun noProviderQuotesProducesNoCraftRecommendations() {
        val recipe = CatalogCraftRecipe(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            reagents = listOf(13465 to 2, 13466 to 2),
            confirmedOutputQuantity = 1
        )
        val results = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            recipes = listOf(recipe)
        )
        assertTrue(results.isEmpty())
    }

    @Test
    fun finishedItemQuotedWithOneMissingReagentExcludesRecipe() {
        val recipe = CatalogCraftRecipe(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            reagents = listOf(13465 to 2, 13466 to 2),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            13452 to verifiedQuote(13452, "Elixir of the Mongoose", 500L),
            13465 to verifiedQuote(13465, "Mountain Silversage", 100L)
            // 13466 (Plaguebloom) intentionally missing
        )
        val results = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            recipes = listOf(recipe)
        )
        assertTrue(results.isEmpty())
    }

    @Test
    fun mixedVerifiedAndPartialRecipesReturnsOnlyFullySupportedComparison() {
        val supported = CatalogCraftRecipe(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            reagents = listOf(13465 to 2, 13466 to 2),
            confirmedOutputQuantity = 1
        )
        val partial = CatalogCraftRecipe(
            finishedItemId = 13454,
            name = "Greater Arcane Elixir",
            profession = "Alchemy",
            reagents = listOf(13463 to 3, 13465 to 1),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            13452 to verifiedQuote(13452, "Elixir of the Mongoose", 500L),
            13465 to verifiedQuote(13465, "Mountain Silversage", 100L),
            13466 to verifiedQuote(13466, "Plaguebloom", 80L),
            13454 to verifiedQuote(13454, "Greater Arcane Elixir", 400L)
            // 13463 missing -> partial must be excluded
        )
        val results = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            recipes = listOf(supported, partial)
        )
        assertEquals(1, results.size)
        assertEquals(13452, results.first().itemId)
        assertEquals(140L, results.first().savingsCopper)
    }

    @Test
    fun multiUnitYieldBatchSavingsMathAndUnconfirmedYieldSuppression() {
        // Crafting costs 150c (3 x 50c), finished unit buyout is 100c, recipe yields 2 -> buy 200c vs craft 150c = 50c savings/batch
        val verifiedYieldTwo = CatalogCraftRecipe(
            finishedItemId = 99001,
            name = "Verified Batch Elixir",
            profession = "Alchemy",
            reagents = listOf(99002 to 3),
            confirmedOutputQuantity = 2
        )
        val unconfirmedYield = verifiedYieldTwo.copy(
            finishedItemId = 99003,
            name = "Unconfirmed Yield Elixir",
            confirmedOutputQuantity = null
        )
        val market = mapOf(
            99001 to verifiedQuote(99001, "Verified Batch Elixir", 100L),
            99003 to verifiedQuote(99003, "Unconfirmed Yield Elixir", 100L),
            99002 to verifiedQuote(99002, "Batch Herb", 50L)
        )
        val results = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            recipes = listOf(verifiedYieldTwo, unconfirmedYield)
        )
        assertEquals(1, results.size)
        val r = results.single()
        assertEquals(2, r.confirmedOutputQuantity)
        assertEquals(100L, r.finishedUnitBuyoutCopper)
        assertEquals(200L, r.batchBuyCostCopper)
        assertEquals(150L, r.batchCraftCostCopper)
        assertEquals(50L, r.savingsCopper)
        assertTrue(r.recommendCraft)
    }

    @Test
    fun currentMarketValueOnlyAndRefreshFailureNeverProduceObservedQuote() = runTest {
        val currentMarketValueOnly = """{"data":[{"itemID":13452,"currentMarketValue":68000}]}"""
        val cmvClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.success(currentMarketValueOnly) }
        )
        val cmvBundle = cmvClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.PvP)
        val cmvItem = cmvBundle.items.getValue(13452)
        assertEquals(QuoteProvenance.UNOBSERVED, cmvItem.provenance)
        assertNull(cmvItem.minBuyoutCopper)
        assertNull(cmvItem.dealScore)

        val failingClient = SaddlebagAndNewsClient(
            saddlebagFetcher = { _, _, _ -> Result.failure(IOException("offline")) }
        )
        val failBundle = failingClient.fetchMarketSnapshot(WowRegion.EU, WowRuleset.PvP)
        assertTrue(failBundle.refreshFailed)
        assertTrue(failBundle.items.values.all { it.provenance == QuoteProvenance.UNOBSERVED && it.minBuyoutCopper == null && it.dealScore == null })
    }

    @Test
    fun refreshFailureAfterVerifiedObservationRetainsOriginalTimestampMarksStaleAndSuppressesCraftAdvice() = runTest {
        var now = 1_700_000_000_000L
        var shouldFail = false
        val payload = """
            {"data":[
              {"itemID":13452,"minPrice":500,"historicPrice":520,"quantity":10},
              {"itemID":13465,"minPrice":100,"historicPrice":100,"quantity":50},
              {"itemID":13466,"minPrice":80,"historicPrice":90,"quantity":40}
            ]}
        """.trimIndent()
        val recipe = CatalogCraftRecipe(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            reagents = listOf(13465 to 2, 13466 to 2),
            confirmedOutputQuantity = 1
        )

        val client = SaddlebagAndNewsClient(
            clockMillis = { now },
            providerQuoteProvenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            saddlebagFetcher = { _, _, _ ->
                if (shouldFail) Result.failure(IOException("timeout")) else Result.success(payload)
            }
        )

        // 1) Initial verified observation succeeds
        val freshBundle = client.fetchMarketSnapshot(WowRegion.EU, WowRuleset.PvP)
        val freshItem = freshBundle.items.getValue(13452)
        assertFalse(freshItem.isStale)
        assertEquals(500L, freshItem.minBuyoutCopper)
        assertEquals(1_700_000_000_000L, freshItem.observedAtEpochMs)
        assertEquals(
            1,
            ProactiveSynthesizer.computeCraftVsBuyMargins(
                freshBundle.items, WowRegion.EU, WowRuleset.PvP, listOf(recipe)
            ).size
        )

        // 2) Subsequent refresh fails at a later timestamp -> prior quote retained with ORIGINAL timestamp, marked stale, craft advice suppressed
        now = 1_700_000_060_000L
        shouldFail = true
        val staleBundle = client.fetchMarketSnapshot(WowRegion.EU, WowRuleset.PvP)
        val staleItem = staleBundle.items.getValue(13452)
        assertTrue(staleBundle.refreshFailed)
        assertTrue(staleItem.isStale)
        assertEquals(500L, staleItem.minBuyoutCopper)
        assertEquals(1_700_000_000_000L, staleItem.observedAtEpochMs)
        assertNull(staleItem.dealScore)
        assertTrue(
            ProactiveSynthesizer.computeCraftVsBuyMargins(
                staleBundle.items, WowRegion.EU, WowRuleset.PvP, listOf(recipe)
            ).isEmpty()
        )
    }

    @Test
    fun switchingRulesetsWhileOldRequestInFlightNeverQualifiesOldQuoteForNewSelection() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val repo = FakeMaruRepository(
                initialPrefs = UserPreferences(
                    id = "u1", userId = "u1", defaultRegion = "EU", defaultRuleset = "PvP", defaultFaction = "HORDE"
                ),
                initialCharacters = listOf(testCharacter())
            )
            val pvpDeferred = CompletableDeferred<Result<String>>()
            val pvpPayload = """
                {"data":[
                  {"itemID":13452,"minPrice":500,"quantity":10},
                  {"itemID":13465,"minPrice":100,"quantity":50},
                  {"itemID":13466,"minPrice":80,"quantity":40}
                ]}
            """.trimIndent()
            val recipe = CatalogCraftRecipe(
                finishedItemId = 13452,
                name = "Elixir of the Mongoose",
                profession = "Alchemy",
                reagents = listOf(13465 to 2, 13466 to 2),
                confirmedOutputQuantity = 1
            )

            var pvpFetchResumed = false
            val marketClient = SaddlebagAndNewsClient(
                providerQuoteProvenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                ioDispatcher = dispatcher,
                saddlebagFetcher = { _, ruleset, _ ->
                    if (ruleset == WowRuleset.PvP) {
                        val res = pvpDeferred.await()
                        pvpFetchResumed = true
                        res
                    } else {
                        Result.failure(IOException("hardcore offline"))
                    }
                },
            )
            val vmStore = ViewModelStore()
            val vm = ViewModelProvider(
                vmStore,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                        repository = repo,
                        marketClient = marketClient,
                        currentUserId = "u1",
                        clockMillis = { 1_700_000_000_000L + testScheduler.currentTime },
                        autoFetchOnInit = false
                    ) as T
                }
            )[MaruViewModel::class.java]

            try {
                val collector = backgroundScope.launch { vm.uiState.collect() }
                runCurrent()

                // Start an EU/PvP fetch that remains in-flight
                vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.PvP)
                runCurrent()

                // Switch to EU/Hardcore while EU/PvP is still in-flight
                vm.updateRegionRulesetFaction(WowRegion.EU, WowRuleset.Hardcore, WowFaction.HORDE)
                runCurrent()

                // Complete the delayed EU/PvP response after switching to Hardcore
                pvpDeferred.complete(Result.success(pvpPayload))
                runCurrent()

                // 1) Delayed PvP response completed, yet must not overwrite Hardcore state or qualify for Hardcore
                assertTrue("Delayed PvP coroutine should have resumed", pvpFetchResumed)
                assertEquals(WowRuleset.Hardcore, vm.uiState.value.ruleset)
                assertTrue(vm.uiState.value.craftVsBuyMargins.isEmpty())
                val itemInState = vm.uiState.value.marketItems[13452]
                assertTrue(itemInState == null || (itemInState.observedRuleset != WowRuleset.PvP && itemInState.minBuyoutCopper == null))

                // 2) Direct synthesizer pool-mismatch guard also rejects PvP quotes for Hardcore
                val pvpOnlyMap = mapOf(
                    13452 to verifiedQuote(13452, "Elixir of the Mongoose", 500L, WowRegion.EU, WowRuleset.PvP),
                    13465 to verifiedQuote(13465, "Mountain Silversage", 100L, WowRegion.EU, WowRuleset.PvP),
                    13466 to verifiedQuote(13466, "Plaguebloom", 80L, WowRegion.EU, WowRuleset.PvP)
                )
                assertTrue(
                    ProactiveSynthesizer.computeCraftVsBuyMargins(
                        pvpOnlyMap, WowRegion.EU, WowRuleset.Hardcore, listOf(recipe)
                    ).isEmpty()
                )
                collector.cancel()
            } finally {
                vmStore.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    // --- Fix 3: Reset timer ticks do not rerun simulator; genuine sim input change does ---

    @Test
    fun resetTicksUpdateCountdownWithoutRerunningSimulatorUntilSimInputChanges() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val baseEpochMs = 1_700_000_000_000L
            val simInvocations = AtomicInteger(0)
            val repo = FakeMaruRepository(
                initialPrefs = UserPreferences(
                    id = "u1",
                    userId = "u1",
                    defaultRegion = "EU",
                    defaultRuleset = "PvP",
                    defaultFaction = "HORDE",
                    activeCharacterId = "char_maru"
                ),
                initialCharacters = listOf(testCharacter())
            )
            val marketClient = SaddlebagAndNewsClient(
                clockMillis = { baseEpochMs + testScheduler.currentTime },
                saddlebagFetcher = { _, _, _ -> Result.failure(IOException("unused")) }
            )
            val vmStore = ViewModelStore()
            val vm = ViewModelProvider(
                vmStore,
                object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                        repository = repo,
                        marketClient = marketClient,
                        currentUserId = "u1",
                        simulateFn = { char, cfg, market, slot, item ->
                            simInvocations.incrementAndGet()
                            SimEngine.simulate(char, cfg, market, slot, item)
                        },
                        clockMillis = { baseEpochMs + testScheduler.currentTime },
                        tickIntervalMs = 1000L,
                        autoFetchOnInit = false
                    ) as T
                }
            )[MaruViewModel::class.java]

            try {
                // Actively collect uiState so SharingStarted.WhileSubscribed(5000) is subscribed
                val collectJob = backgroundScope.launch { vm.uiState.collect() }
                runCurrent()

                assertEquals("char_maru", vm.uiState.value.activeCharacter?.id)
                assertTrue("Initial sim should run at least once", simInvocations.get() >= 1)
                val baselineSimCount = simInvocations.get()
                val initialWeeklyRemaining = vm.resetTimers.value.first().remainingMillis

                // Advance 5 one-second reset ticks with unchanged sim inputs
                repeat(5) {
                    advanceTimeBy(1000L)
                    runCurrent()
                }

                val afterTicksWeeklyRemaining = vm.resetTimers.value.first().remainingMillis
                assertEquals(
                    "Countdown should advance by 5 seconds across 5 one-second ticks",
                    initialWeeklyRemaining - 5000L,
                    afterTicksWeeklyRemaining
                )
                assertEquals(
                    "Reset ticks must not rerun SimEngine.simulate",
                    baselineSimCount,
                    simInvocations.get()
                )

                // Change a genuine simulation input -> simulator MUST rerun
                vm.updateSimConfig(fightStyle = FightStyle.CLEAVE)
                runCurrent()

                assertEquals(
                    "Changing fightStyle must invoke the simulator once more",
                    baselineSimCount + 1,
                    simInvocations.get()
                )

                collectJob.cancel()
            } finally {
                vmStore.clear()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class FakeMaruRepository(
    initialPrefs: UserPreferences?,
    initialCharacters: List<ForeverCharacter> = emptyList(),
    initialSimProfiles: List<SimProfileDoc> = emptyList()
) : MaruRepository {
    val prefsFlow = MutableStateFlow(initialPrefs)
    val charsFlow = MutableStateFlow(initialCharacters)
    val simsFlow = MutableStateFlow(initialSimProfiles)

    override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
    override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
    override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = simsFlow

    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        prefsFlow.value = UserPreferences(
            id = "u1",
            userId = "u1",
            defaultRegion = region.code,
            defaultRuleset = ruleset.apiName,
            defaultFaction = faction.name,
            activeCharacterId = activeCharacterId
        )
        return Result.success(Unit)
    }

    override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
        charsFlow.value = charsFlow.value.filterNot { it.id == character.id } + character
        return Result.success(character.id)
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        charsFlow.value = charsFlow.value.filterNot { it.id == characterId }
        return Result.success(Unit)
    }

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
