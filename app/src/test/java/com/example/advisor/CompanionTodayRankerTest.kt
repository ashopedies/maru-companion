package com.example.advisor

import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneStepDefinition
import com.example.data.CompanionSuggestionAction
import com.example.data.CompanionTodaySuggestion
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.domain.CatalogItem
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DropRateBasis
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WatchBaselineSource
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "What shall we do today?" ranks on evidence. Crafts and farms go through the real gold engine. */
class CompanionTodayRankerTest {

    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val now = 1_796_560_000_000L

    private fun hero(level: Int = 60) = ForeverCharacter(
        "h1", "Toren", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, WowClass.SHAMAN, "Enhancement",
        level, 50, CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun quote(id: Int, copper: Long?, at: Long = now - 10 * minute, stale: Boolean = false) = MarketItemSnapshot(
        id, "Item $id", "Test", ItemRarity.COMMON, copper, null, 20, null, null, null,
        provenance = if (copper == null) QuoteProvenance.UNOBSERVED else QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal, observedAtEpochMs = at, isStale = stale, sourceLabel = "test"
    )

    // Representative recipes on made-up ids, so catalog vendor prices don't interfere.
    private val small = GoldCraftSpec(910_001, "Small Elixir", "Alchemy", 200, reagents = listOf(910_101 to 2), confirmedOutputQuantity = 1)
    private val big = GoldCraftSpec(910_002, "Grand Elixir", "Alchemy", 250, reagents = listOf(910_102 to 3), confirmedOutputQuantity = 1)
    private val tooHard = GoldCraftSpec(910_003, "Master Elixir", "Alchemy", 300, reagents = listOf(910_102 to 1), confirmedOutputQuantity = 1)

    private fun prices(at: Long = now - 10 * minute) = listOf(
        quote(910_001, 20_000, at), quote(910_101, 1_000, at),
        quote(910_002, 400_000, at), quote(910_102, 10_000, at),
        quote(910_003, 9_000_000, at)
    ).associateBy { it.itemId }

    private fun crafts(
        known: Set<Int>,
        owned: Map<Int, Int> = emptyMap(),
        market: Map<Int, MarketItemSnapshot> = prices(),
        skill: Int = 275,
        specs: List<GoldCraftSpec> = listOf(small, big, tooHard)
    ): List<CraftGoldOpportunity> = MakeGoldEngine.evaluateCrafts(
        character = hero(),
        profile = CharacterProfessionProfile("h1", listOf(CharacterProfessionEntry("Alchemy", skill)), known, owned),
        marketMap = market, region = WowRegion.EU, ruleset = WowRuleset.Normal, specs = specs, nowMs = now
    )

    private fun farms(level: Int, market: Map<Int, MarketItemSnapshot> = emptyMap()): List<FarmGoldOpportunity> =
        MakeGoldEngine.evaluateFarms(
            character = hero(level), profile = CharacterProfessionProfile("h1"), marketMap = market,
            region = WowRegion.EU, ruleset = WowRuleset.Normal
        )

    private fun gear(id: Int, name: String, pct: Double, price: Long? = 50_000, requiredLevel: Int = 50) = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = id, name = name, slot = GearSlot.CHEST, itemLevel = 60, requiredLevel = requiredLevel, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House", bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60, stats = CharacterStats(strength = 10.0)
        ),
        currentItemName = "Old Tunic", metricDelta = pct * 2, pctGain = pct, metricUnit = "pts",
        longevityLabel = "Lasts to 60", ahPriceCopper = price, copperPerDps = null
    )

    private fun watch(pct: Double, at: Long? = now - 10 * minute) = MarketAlertSummary(
        alerts = listOf(
            MarketAlert(
                itemId = 13444, itemName = "Major Mana Potion", kind = MarketAlertKind.SNIPE, currentBuyoutCopper = 21_000,
                baselineCopper = 30_000, ratioVsBaseline = 1 - pct / 100, deltaCopper = -9_000, sampleCount = 14,
                baselineSource = WatchBaselineSource.SEVEN_DAY_MEDIAN, observedAtEpochMs = at
            )
        )
    )

    private fun attune(done: Int, total: Int, minLevel: Int = 55): AttuneCampfireEvaluation {
        val step = AttuneStepDefinition("mc_1", "Attunement to the Core", "Loot the fragment", minLevel)
        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = AttuneChainDefinition(chainId = "mc", chainName = "Molten Core", minLevel = 55, verifiedSource = "test", steps = listOf(step)), nextStep = step, steps = emptyList(),
            completedCount = done, totalCount = total, surveyAgeLabel = "2h ago", surveyEpochMs = now - 2 * hour, isStale = false
        )
    }

    private fun today(input: LivingCompanionInput): List<CompanionTodaySuggestion> =
        LivingCompanionEngine.evaluate(input.copy(nowMs = now)).todaySuggestions

    private fun List<CompanionTodaySuggestion>.craft() = singleOrNull { it.id.startsWith("today_craft") }
    private fun List<CompanionTodaySuggestion>.farm() = singleOrNull { it.id.startsWith("today_farm") }

    // --- Crafting -------------------------------------------------------------------------------------

    @Test
    fun crafts_pickTheBestKnownRecipe_notTheFirstInTheCatalog() {
        val options = crafts(known = setOf(910_001, 910_002))
        assertEquals("Small Elixir", options.first().spec.name)
        val pick = today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = options)).craft()!!
        assertEquals("today_craft_910002", pick.id)
        assertEquals(910_002, (pick.action as CompanionSuggestionAction.OpenCraft).recipeId)
    }

    @Test
    fun crafts_preferKnownRecipes_overBiggerMarginsOnUnknownOnes() {
        val pick = today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(known = setOf(910_001), owned = mapOf(910_101 to 2)))).craft()!!
        assertEquals("Craft Small Elixir", pick.title)
    }

    @Test
    fun crafts_separateReadyFromNeedingMaterialsFromNeedingTheRecipe() {
        val specs = listOf(big)
        fun pick(known: Set<Int>, owned: Map<Int, Int>) = today(
            LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(known, owned, specs = specs))
        ).craft()!!

        pick(setOf(910_002), mapOf(910_102 to 3)).let {
            assertEquals("Craft Grand Elixir", it.title)
            assertTrue(it.whyRelevant.contains("have the materials"))
        }
        pick(setOf(910_002), mapOf(910_102 to 1)).let {
            assertEquals("Gather materials for Grand Elixir", it.title)
            assertTrue(it.whyRelevant, it.whyRelevant.contains("still need 2x"))
        }
        pick(emptySet(), mapOf(910_102 to 3)).let {
            assertEquals("Check if you know Grand Elixir", it.title)
            assertFalse(it.whyRelevant.contains("You know the recipe"))
        }
    }

    @Test
    fun crafts_beyondTheHerosSkillOrProfession_areNeverSuggested() {
        assertNull(today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(known = setOf(910_003), specs = listOf(tooHard)))).craft())
        val noAlchemy = MakeGoldEngine.evaluateCrafts(
            hero(), CharacterProfessionProfile("h1", listOf(CharacterProfessionEntry("Tailoring", 300))), prices(),
            WowRegion.EU, WowRuleset.Normal, listOf(big), now
        )
        assertNull(today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = noAlchemy)).craft())
    }

    @Test
    fun crafts_withAMissingPriceOrNoMargin_areNotSuggested() {
        val missing = prices() - 910_102
        assertNull(today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(setOf(910_002), market = missing, specs = listOf(big)))).craft())
        val loss = prices() + (910_002 to quote(910_002, 20_000))
        assertNull(today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(setOf(910_002), market = loss, specs = listOf(big)))).craft())
    }

    @Test
    fun crafts_describeTheMarginAsAnEstimate() {
        val pick = today(LivingCompanionInput(activeHero = hero(), craftGoldOpportunities = crafts(setOf(910_002)))).craft()!!
        assertTrue(pick.whyRelevant.contains("est. margin"))
        assertTrue(pick.whyRelevant.contains("asking prices"))
        listOf("guarantee", "per hour", "g/hr", "minutes", "profit").forEach { assertFalse(it, pick.whyRelevant.contains(it, ignoreCase = true)) }
    }

    // --- Farming --------------------------------------------------------------------------------------

    @Test
    fun farms_aboveTheHerosLevel_areNeverSuggested() {
        val market = listOf(7067, 14256, 7080, 12811).associateWith { quote(it, 200_000) }
        assertNull(today(LivingCompanionInput(activeHero = hero(20), farmGoldOpportunities = farms(20, market))).farm())
        // Readiness worked out for a higher-level character must not leak to this one.
        assertNull(today(LivingCompanionInput(activeHero = hero(20), farmGoldOpportunities = farms(60, market))).farm())

        val at42 = today(LivingCompanionInput(activeHero = hero(42), farmGoldOpportunities = farms(42, market))).farm()!!
        assertEquals("today_farm_7067", at42.id)
        assertEquals(CompanionSuggestionAction.OpenItemSheet(7067, "Elemental Earth"), at42.action)
    }

    @Test
    fun farms_withoutMarketData_neverClaimAMarketPrice() {
        val unpriced = farms(60)
        assertTrue(today(LivingCompanionInput(activeHero = hero(), farmGoldOpportunities = unpriced)).none { it.whyRelevant.contains("verified against", true) })
        assertNull(today(LivingCompanionInput(activeHero = hero(), farmGoldOpportunities = unpriced.map { it.copy(crossProfessionNote = null) })).farm())

        val useful = unpriced.filter { it.spec.primaryItemId == 7067 }.map { it.copy(crossProfessionNote = "Used by your Alchemy") }
        assertNull("No price and no confirmed drop rate is too weak", today(LivingCompanionInput(activeHero = hero(), farmGoldOpportunities = useful)).farm())

        val verified = useful.map {
            it.copy(dropObservation = it.dropObservation.copy(basis = DropRateBasis.FOREVER_OBSERVED, dropChancePct = 12.0, sampleSize = 400))
        }
        val pick = today(LivingCompanionInput(activeHero = hero(), farmGoldOpportunities = verified)).farm()!!
        assertTrue(pick.whyRelevant.contains("no current price"))
        assertTrue(pick.whyRelevant.contains("Used by your Alchemy"))
    }

    // --- Freshness ------------------------------------------------------------------------------------

    @Test
    fun oldPrices_areFlaggedOnline_andExpiredOnesAreDropped() {
        fun craftSeen(ago: Long) = today(
            LivingCompanionInput(
                activeHero = hero(), isOffline = false, marketItems = prices(now - ago),
                craftGoldOpportunities = crafts(setOf(910_002), market = prices(now - ago), specs = listOf(big))
            )
        ).craft()

        assertNull(craftSeen(10 * minute)!!.caveat)
        assertTrue(craftSeen(2 * day)!!.caveat.orEmpty().contains("prices are old"))
        assertNull(craftSeen(9 * day))

        fun farmSeen(ago: Long) = today(
            LivingCompanionInput(activeHero = hero(42), isOffline = false, farmGoldOpportunities = farms(42, mapOf(7067 to quote(7067, 200_000, now - ago))))
        ).farm()
        assertFalse(farmSeen(10 * minute)!!.caveat.orEmpty().contains("prices are old"))
        assertTrue(farmSeen(2 * day)!!.caveat.orEmpty().contains("prices are old"))

        assertTrue(today(LivingCompanionInput(activeHero = hero(), marketRadarSummary = watch(60.0, now - 9 * day))).none { it.id.startsWith("today_watch") })
        assertTrue(
            today(LivingCompanionInput(activeHero = hero(), campfireGearFinds = listOf(gear(1, "Plate", 8.0)), gearScanObservedAtMs = now - 2 * day))
                .first().caveat.orEmpty().contains("prices are old")
        )
    }

    @Test
    fun aMargin_isOnlyAsFreshAsItsOldestQuote() {
        val mixed = prices() + (910_102 to quote(910_102, 10_000, now - 2 * day))
        val pick = today(
            LivingCompanionInput(activeHero = hero(), marketItems = mixed, craftGoldOpportunities = crafts(setOf(910_002), market = mixed, specs = listOf(big)))
        ).craft()!!
        assertTrue(pick.caveat.orEmpty().contains("prices are old"))
    }

    @Test
    fun anotherAuctionHouse_isNotUsedForThisHero() {
        val input = LivingCompanionInput(
            activeHero = hero(), campfireGearFinds = listOf(gear(1, "Plate", 20.0)), marketRadarSummary = watch(50.0),
            craftGoldOpportunities = crafts(setOf(910_002)), attuneEvaluation = attune(3, 4), isMarketForHero = false
        )
        assertEquals(listOf("today_attune_mc"), today(input).map { it.id })
    }

    // --- Across categories ----------------------------------------------------------------------------

    @Test
    fun aTinyUpgrade_doesNotOutrankAStrongCraftOrNearlyFinishedAttunement() {
        val picks = today(
            LivingCompanionInput(
                activeHero = hero(), campfireGearFinds = listOf(gear(1, "Slightly Better Tunic", 1.2)),
                craftGoldOpportunities = crafts(setOf(910_002), owned = mapOf(910_102 to 3)), attuneEvaluation = attune(3, 4)
            )
        )
        assertEquals("today_gear_1", picks.last().id)
        assertEquals(setOf("today_craft_910002", "today_attune_mc"), picks.take(2).map { it.id }.toSet())
        // A big upgrade does lead.
        val big = today(LivingCompanionInput(activeHero = hero(), campfireGearFinds = listOf(gear(1, "Huge Tunic", 40.0)), attuneEvaluation = attune(0, 4)))
        assertEquals("today_gear_1", big.first().id)
    }

    @Test
    fun negligibleOrUnwearableUpgrades_areLeftOut() {
        val finds = listOf(gear(1, "Barely Better", 0.4), gear(2, "Not Yet", 30.0, requiredLevel = 60))
        assertTrue(today(LivingCompanionInput(activeHero = hero(55), campfireGearFinds = finds)).none { it.id.startsWith("today_gear_") && it.id != "today_gear_review" })
    }

    @Test
    fun anAffordableUpgrade_isPreferredOverOneFarOutOfReach() {
        val finds = listOf(gear(1, "Dream Plate", 14.0, price = 9_000_000), gear(2, "Sensible Plate", 9.0, price = 40_000))
        fun top(money: Long?) = today(LivingCompanionInput(activeHero = hero(), campfireGearFinds = finds, characterMoneyCopper = money)).first().id
        assertEquals("today_gear_2", top(100_000))
        assertEquals("Without a known purse the app's own ranking stands", "today_gear_1", top(null))
    }

    @Test
    fun atMostThree_onePerCategory_andTheOrderNeverDependsOnInputOrder() {
        val input = LivingCompanionInput(
            activeHero = hero(), campfireGearFinds = listOf(gear(1, "Plate", 8.0)), craftGoldOpportunities = crafts(setOf(910_001, 910_002)),
            farmGoldOpportunities = farms(60, mapOf(12811 to quote(12811, 300_000), 7080 to quote(7080, 80_000))),
            marketRadarSummary = watch(40.0), attuneEvaluation = attune(1, 4), activeProfessions = listOf(CharacterProfessionEntry("Alchemy", 275))
        )
        val picks = today(input)
        assertEquals(3, picks.size)
        assertEquals(3, picks.map { it.id.split('_')[1] }.distinct().size)
        assertTrue(picks.all { it.whyRelevant.isNotBlank() })
        val shuffled = input.copy(
            craftGoldOpportunities = input.craftGoldOpportunities.reversed(),
            farmGoldOpportunities = input.farmGoldOpportunities.reversed()
        )
        assertEquals(picks, today(shuffled))
        assertEquals(picks, today(input))
    }

    @Test
    fun weakEvidence_givesFewerSuggestionsAndSaysSo() {
        val snapshot = LivingCompanionEngine.evaluate(LivingCompanionInput(activeHero = hero(), nowMs = now))
        assertEquals(listOf("today_gear_review"), snapshot.todaySuggestions.map { it.id })
        assertTrue(snapshot.todayIntroLine.contains("Nothing in my notes stands out"))

        val one = today(LivingCompanionInput(activeHero = hero(), attuneEvaluation = attune(2, 4)))
        assertEquals(listOf("today_attune_mc"), one.map { it.id })
        assertTrue(today(LivingCompanionInput(activeHero = hero(50), attuneEvaluation = attune(2, 4))).none { it.id == "today_attune_mc" })
    }
}
