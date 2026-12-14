package com.example

import com.example.data.CampfireDestinationKind
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SketchbookMemoryKind
import com.example.data.comparisonKey
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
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
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CraftFreshnessGatingTest {

    private val baseNowMs = 1_796_570_085_000L
    private val threeDaysMs = 3L * 24L * 60L * 60L * 1000L

    private class FakeRepository(hero: ForeverCharacter) : MaruRepository {
        private val chars = MutableStateFlow(listOf(hero))
        private val prefs = MutableStateFlow(
            UserPreferences(
                defaultRegion = hero.region.code,
                defaultRuleset = hero.ruleset.apiName,
                defaultFaction = hero.faction.name,
                activeCharacterId = hero.id
            )
        )

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())

        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefs.value = UserPreferences(
                defaultRegion = region.code,
                defaultRuleset = ruleset.apiName,
                defaultFaction = faction.name,
                activeCharacterId = activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            chars.value = chars.value.filterNot { it.id == character.id } + character
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            chars.value = chars.value.filterNot { it.id == characterId }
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

    private fun testShaman(): ForeverCharacter = ForeverCharacter(
        id = "shaman_fix2",
        name = "Thrallix",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 60,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun freshSnap(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long = baseNowMs - 60_000L
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = copper,
        marketAvg7dCopper = copper,
        quantity = 18,
        volatilityPct = 4.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        isStale = false,
        isCarriedForward = false,
        sourceLabel = "AHledger · EU Normal · Horde"
    )

    private fun cachedSnap(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long = baseNowMs - threeDaysMs,
        isStale: Boolean = true,
        isCarriedForward: Boolean = true,
        sourceLabel: String = "Cached · Last seen 3d ago"
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = copper,
        marketAvg7dCopper = copper,
        quantity = 4,
        volatilityPct = 9.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        isCarriedForward = isCarriedForward,
        sourceLabel = sourceLabel
    )

    private fun rollingAvgSnap(
        itemId: Int,
        name: String,
        avgCopper: Long,
        minBuyoutCopper: Long? = null
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = minBuyoutCopper,
        marketAvg7dCopper = avgCopper,
        quantity = 0,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = if (minBuyoutCopper != null) QuoteProvenance.VERIFIED_UNIT_BUYOUT else QuoteProvenance.UNOBSERVED,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = baseNowMs - 60_000L,
        isStale = false,
        isCarriedForward = false,
        sourceLabel = "AHledger avg · No active listings"
    )

    // Elixir of the Mongoose (13452): 2x Mountain Silversage (13465) + 2x Plaguebloom (13466) + 1x Crystal Vial (8925 vendor 500c)
    private val mongooseSpec = GoldCraftSpec(
        finishedItemId = 13452,
        name = "Elixir of the Mongoose",
        profession = "Alchemy",
        requiredSkill = 280,
        reagents = listOf(13465 to 2, 13466 to 2, 8925 to 1),
        confirmedOutputQuantity = 1
    )

    // Lesser Agility Elixir placeholder / cheap fresh craft for Gain sort comparison
    private val freshSmallCraftSpec = GoldCraftSpec(
        finishedItemId = 9187,
        name = "Elixir of Greater Agility",
        profession = "Alchemy",
        requiredSkill = 240,
        reagents = listOf(8838 to 1, 8846 to 1, 8925 to 1),
        confirmedOutputQuantity = 1
    )

    @Test
    fun knownRecipe_withFreshFinishedAndThreeDayCachedReagent_keepsEstimateInDetails_butExcludesFromPersonalRanking() {
        val hero = testShaman()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452, 9187)
        )
        // Mongoose has huge +25,000c estimated margin, but Plaguebloom (13466) is a 3d cached AH quote.
        // Greater Agility has smaller +5,000c margin, but ALL quotes are current.
        val market = mapOf(
            13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshSnap(13465, "Mountain Silversage", 10_000L),
            13466 to cachedSnap(13466, "Plaguebloom", 10_000L),
            9187 to freshSnap(9187, "Elixir of Greater Agility", 20_000L),
            8838 to freshSnap(8838, "Sungrass", 7_000L),
            8846 to freshSnap(8846, "Gromsblood", 6_500L)
        )

        val evals = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec, freshSmallCraftSpec),
            nowMs = baseNowMs
        )
        val mongoose = evals.first { it.spec.finishedItemId == 13452 }
        val agility = evals.first { it.spec.finishedItemId == 9187 }

        // Historical estimate remains intact for recipe details with explicit age & basis
        assertFalse(mongoose.isStale)
        assertTrue(mongoose.usesCachedFallbackPrice)
        assertEquals("Last seen 3d ago", mongoose.cachedFallbackAgeLabel)
        assertTrue(mongoose.priceBasisLabel.contains("Cached AH estimate"))
        assertTrue(mongoose.priceBasisLabel.contains("Last seen 3d ago"))
        assertTrue((mongoose.estimatedEconomicMarginCopper ?: 0L) > (agility.estimatedEconomicMarginCopper ?: 0L))

        // Excluded from current personal suggestions and Gold Gain primary ranking
        assertFalse(mongoose.isEligibleForPersonalSuggestion)
        assertTrue(agility.isEligibleForPersonalSuggestion)

        val sorted = MakeGoldEngine.sortCraftOpportunitiesForGain(evals)
        assertEquals(9187, sorted.first().spec.finishedItemId)
        assertEquals(13452, sorted.last().spec.finishedItemId)
    }

    @Test
    fun sameKnownRecipe_withCurrentVerifiedPrices_qualifiesAgain() {
        val hero = testShaman()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452)
        )
        val market = mapOf(
            13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshSnap(13465, "Mountain Silversage", 10_000L),
            13466 to freshSnap(13466, "Plaguebloom", 10_000L)
        )

        val mongoose = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec),
            nowMs = baseNowMs
        ).single()

        assertFalse(mongoose.isStale)
        assertFalse(mongoose.usesCachedFallbackPrice)
        assertNull(mongoose.cachedFallbackAgeLabel)
        assertEquals("Asking-price estimate (5% AH fee)", mongoose.priceBasisLabel)
        assertTrue(mongoose.isRecipeConfirmedKnown)
        assertTrue((mongoose.estimatedEconomicMarginCopper ?: 0L) > 0L)
        assertTrue(mongoose.isEligibleForPersonalSuggestion)
    }

    @Test
    fun unusedHistoricalAhQuote_whenVendorPriceIsUsed_doesNotBlockEligibilityOrPolluteBasis() {
        val hero = testShaman()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452),
            // Even when Crystal Vial is owned in bank, markedGain must use vendor price instead of unused cached AH quote
            ownedMaterials = mapOf(8925 to 1, 13465 to 2)
        )
        // Crystal Vial (8925) vendor price is 500c; AH has an unused 3-day-old historical quote at 4,500c
        val market = mapOf(
            13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshSnap(13465, "Mountain Silversage", 10_000L),
            13466 to freshSnap(13466, "Plaguebloom", 10_000L),
            8925 to cachedSnap(8925, "Crystal Vial", 4_500L)
        )

        val mongoose = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec),
            nowMs = baseNowMs
        ).single()

        val vial = mongoose.reagents.first { it.itemId == 8925 }
        assertEquals("Vendor", vial.buySource)
        assertEquals(500L, vial.unitBuyoutCopper)
        assertNull(vial.auctionUnit)

        assertFalse(mongoose.usesCachedFallbackPrice)
        assertNull(mongoose.cachedFallbackAgeLabel)
        assertEquals("Asking-price estimate (5% AH fee)", mongoose.priceBasisLabel)
        assertTrue(mongoose.isEligibleForPersonalSuggestion)

        // Check markedGain matches vendor-only valuation (no 4,500c cached AH leakage):
        // Net proceeds: 70,000 - 3,500 = 66,500; cash outlay (buy 2x Plaguebloom): 20,000;
        // net resale of owned (2x Silversage 20,000 + 1x Vendor Vial 500 = 20,500; minus 5% = 19,475):
        // markedGain = 66,500 - 20,000 - 19,475 = 27,025c
        assertEquals(27_025L, mongoose.markedGain)
    }

    @Test
    fun unknownRecipe_andRollingAverageQuote_stayExcludedFromPersonalSuggestions() {
        val hero = testShaman()
        val unlearnedProfile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = emptySet()
        )
        val freshMarket = mapOf(
            13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshSnap(13465, "Mountain Silversage", 10_000L),
            13466 to freshSnap(13466, "Plaguebloom", 10_000L)
        )
        val unknownEval = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = unlearnedProfile,
            marketMap = freshMarket,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec),
            nowMs = baseNowMs
        ).single()
        assertFalse(unknownEval.isRecipeConfirmedKnown)
        assertFalse(unknownEval.isEligibleForPersonalSuggestion)

        // Known recipe with a rolling average quote on a reagent (even if non-null buyout) is also excluded
        val knownProfile = unlearnedProfile.copy(knownRecipeIds = setOf(13452))
        val rollingAvgMarket = mapOf(
            13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshSnap(13465, "Mountain Silversage", 10_000L),
            13466 to rollingAvgSnap(13466, "Plaguebloom", 10_000L, minBuyoutCopper = 10_000L)
        )
        val avgEval = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = knownProfile,
            marketMap = rollingAvgMarket,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec),
            nowMs = baseNowMs
        ).single()
        assertFalse(avgEval.isEligibleForPersonalSuggestion)
    }

    @Test
    fun campfireController_bothCraftObservationPaths_excludeCachedQuotesAndPromoteCurrentQuotes() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var nowMs = baseNowMs
            val hero = testShaman()
            val repo = FakeRepository(hero)
            val personal = InMemoryPersonalStore()
            var marketItems: Map<Int, MarketItemSnapshot> = mapOf(
                13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L, nowMs - 60_000L),
                13465 to freshSnap(13465, "Mountain Silversage", 10_000L, nowMs - 60_000L),
                // Cached 3-day-old Plaguebloom -> Mongoose MUST be excluded from Campfire craft observations
                13466 to cachedSnap(13466, "Plaguebloom", 10_000L, nowMs - threeDaysMs)
            )

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(),
                personalStore = personal,
                clockMillis = { nowMs },
                tickIntervalMs = Long.MAX_VALUE,
                autoFetchOnInit = false,
                marketHistoryStore = InMemoryMarketHistoryStore(),
                marketLoader = { region, ruleset, faction, _ ->
                    MarketFetchBundle(
                        region = region,
                        ruleset = ruleset,
                        items = marketItems,
                        sourceSummary = "AHledger · EU Normal · Horde",
                        lastSyncedEpochMs = nowMs,
                        isLiveApi = true,
                        refreshFailed = false,
                        diagnostics = MarketRefreshDiagnostics(
                            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                            region = region,
                            ruleset = ruleset,
                            playerSummary = "OK",
                            technicalDetails = "OK",
                            endpointLabel = "AHledger",
                            httpStatus = 200,
                            responseFormatSummary = "AHL1",
                            usableQuoteCount = marketItems.size,
                            attemptedAtEpochMs = nowMs
                        ),
                        faction = faction,
                        isFreshFeedObservation = true
                    )
                }
            )
            val store = androidx.lifecycle.ViewModelStore()
            store.put("vm", vm)
            val collector = backgroundScope.launch { vm.uiState.collect {} }
            advanceUntilIdle()

            // Path 1 (observeHeroProfessionsAndBank): seed market, then save professions + bank with cached Plaguebloom
            vm.syncAndCompare()
            advanceUntilIdle()

            vm.saveCharacterProfessions(
                characterId = hero.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                knownRecipeIds = setOf(13452),
                ownedMaterials = mapOf(13465 to 2)
            )
            advanceUntilIdle()

            val cachedBankMemory = personal.state.value.sketchbookMemories
                .firstOrNull { it.kind == SketchbookMemoryKind.BANK_INSIGHT }
            assertNotNull(cachedBankMemory)
            assertNull(
                "Cached-reagent craft must NOT be promoted in observeHeroProfessionsAndBank",
                cachedBankMemory!!.recipeId
            )

            // Path 1 recovers when Plaguebloom becomes current verified (with a fresh reagent bank change)
            nowMs += 60_000L
            marketItems = mapOf(
                13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L, nowMs - 30_000L),
                13465 to freshSnap(13465, "Mountain Silversage", 10_000L, nowMs - 30_000L),
                13466 to freshSnap(13466, "Plaguebloom", 10_000L, nowMs - 30_000L),
                // Unused historical AH quote on vendor Crystal Vial must NOT block promotion
                8925 to cachedSnap(8925, "Crystal Vial", 4_500L, nowMs - threeDaysMs)
            )
            vm.syncAndCompare()
            advanceUntilIdle()

            vm.saveCharacterProfessions(
                characterId = hero.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                knownRecipeIds = setOf(13452),
                ownedMaterials = mapOf(13465 to 4)
            )
            advanceUntilIdle()

            val currentBankMemory = personal.state.value.sketchbookMemories
                .firstOrNull { it.kind == SketchbookMemoryKind.BANK_INSIGHT }
            assertEquals(13452, currentBankMemory?.recipeId)
            assertEquals("Elixir of the Mongoose", currentBankMemory?.recipeName)

            // Path 2 (syncAndCompare margin flip): establish current profitable baseline, then flip via CACHED Plaguebloom
            val syncKey = com.example.data.CampfireMemory.key(hero)
            val baselineSync = personal.state.value.syncs.getValue(syncKey)
            val mongooseKey = vm.uiState.value.craftGoldOpportunities
                .first { it.spec.finishedItemId == 13452 }
                .comparisonKey(hero.faction)
            assertTrue(
                "Current verified Mongoose margin must be stored in sync baseline",
                baselineSync.margins.containsKey(mongooseKey)
            )

            nowMs += threeDaysMs
            // Finished price drops so margin flips negative, while Plaguebloom has no active listings
            // and falls back to its 3-day-old cached quote -> must NOT trigger VIEW_CRAFT!
            marketItems = mapOf(
                13452 to freshSnap(13452, "Elixir of the Mongoose", 20_000L, nowMs - 10_000L),
                13465 to freshSnap(13465, "Mountain Silversage", 10_000L, nowMs - 10_000L),
                13466 to rollingAvgSnap(13466, "Plaguebloom", 50_000L, minBuyoutCopper = null)
            )
            vm.syncAndCompare()
            advanceUntilIdle()

            val syncWithCachedFlip = personal.state.value.syncs.getValue(syncKey)
            assertFalse(
                "Cached-quote flip must NOT promote Campfire VIEW_CRAFT observation",
                syncWithCachedFlip.destinationKind == CampfireDestinationKind.VIEW_CRAFT
            )

            // Now flip via CURRENT verified price (after restoring baseline with current positive sync)
            nowMs += 60_000L
            marketItems = mapOf(
                13452 to freshSnap(13452, "Elixir of the Mongoose", 70_000L, nowMs - 10_000L),
                13465 to freshSnap(13465, "Mountain Silversage", 10_000L, nowMs - 10_000L),
                13466 to freshSnap(13466, "Plaguebloom", 10_000L, nowMs - 10_000L)
            )
            vm.syncAndCompare()
            advanceUntilIdle()

            nowMs += 60_000L
            marketItems = mapOf(
                13452 to freshSnap(13452, "Elixir of the Mongoose", 20_000L, nowMs - 10_000L),
                13465 to freshSnap(13465, "Mountain Silversage", 10_000L, nowMs - 10_000L),
                13466 to freshSnap(13466, "Plaguebloom", 50_000L, nowMs - 10_000L)
            )
            vm.syncAndCompare()
            advanceUntilIdle()

            val syncWithFreshFlip = personal.state.value.syncs.getValue(syncKey)
            assertEquals(CampfireDestinationKind.VIEW_CRAFT, syncWithFreshFlip.destinationKind)
            assertEquals(13452, syncWithFreshFlip.destinationRecipeId)

            collector.cancel()
            store.clear()
            advanceUntilIdle()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
