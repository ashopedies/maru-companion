package com.example

import com.example.data.InMemoryPersonalStore
import com.example.data.MaterialVerdictObservation
import com.example.data.mergeMaterialVerdictObservations
import com.example.domain.CatalogCraftRecipe
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CookingCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.countDistinctMaterialCrafts
import com.example.ui.components.resolveGoldMaterialsObservation
import com.example.ui.screens.MaterialDecision
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.materialDecisionSummary
import com.example.ui.screens.rankMaterials
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VendorMaterialExclusionAndPricingTest {

    private val nowMs = 1_800_000_000_000L

    private fun testHero(id: String = "char_cook_alch") = ForeverCharacter(
        id = id,
        name = "MaruChef",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun freshAhQuote(
        itemId: Int,
        name: String,
        buyoutCopper: Long,
        qty: Int = 20,
        observedAtMs: Long = nowMs - 60_000L
    ): MarketItemSnapshot = ProactiveSynthesizer.unobservedMarketItem(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        refreshFailed = false
    ).copy(
        minBuyoutCopper = buyoutCopper,
        marketAvg7dCopper = buyoutCopper,
        quantity = qty,
        sourceLabel = "AHledger · EU Normal",
        observedAtEpochMs = observedAtMs,
        isStale = false,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT
    )

    @Test
    fun vendorSourcedItems_areExcludedFromMyMaterialsAndNeverGenerateSwitchCallouts() {
        val hero = testHero()
        val sunnyTeaSpec = CookingCatalog.recipes.first { it.finishedItemId == 249869 }
        // Player owns Moonberry Juice (1645), Crystal Vial (8925), Heavy Silken Thread (8343),
        // Salt (4289), Mild Spices (2678), Soothing Spices (3713), AND farmable Sungrass (8838).
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(
                CharacterProfessionEntry("Cooking", 300),
                CharacterProfessionEntry("Alchemy", 300),
                CharacterProfessionEntry("Tailoring", 300)
            ),
            knownRecipeIds = setOf(249869),
            ownedMaterials = mapOf(
                1645 to 10, // Moonberry Juice (vendor 5s)
                8925 to 5,  // Crystal Vial (vendor 5s)
                8343 to 4,  // Heavy Silken Thread (vendor 20s)
                4289 to 3,  // Salt (vendor 50c)
                2678 to 8,  // Mild Spices (vendor 2c)
                3713 to 6,  // Soothing Spices (vendor 1s 60c)
                8838 to 4   // Sungrass (farmable herb)
            ),
            presentMaterialIds = setOf(2692) // Hot Spices (vendor 40c)
        )
        val market = mapOf(
            249869 to freshAhQuote(249869, "Sunny Tea", 25_000L),
            8838 to freshAhQuote(8838, "Sungrass", 8_000L),
            1645 to freshAhQuote(1645, "Moonberry Juice", 50_000L) // inflated reseller AH price
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(sunnyTeaSpec),
            nowMs = nowMs
        ).filter { it.readiness == OpportunityReadiness.READY_NOW }

        val decisions = rankMaterials(
            ids = profile.allMarkedMaterialIds(),
            eligible = crafts,
            book = emptyList(),
            profile = profile
        )

        // Only farmable Sungrass remains in My materials; all NPC vendor reagents are excluded
        assertEquals(listOf(8838), decisions.map { it.id })
        assertTrue(decisions.none { MakeGoldEngine.isVendorSourcedItem(it.id) })
        assertEquals(MaterialVerdict.KEEP, decisions.single().verdict)
        assertTrue(
            "Sungrass decision should recommend crafting Sunny Tea",
            materialDecisionSummary(decisions.single()).contains("Craft Sunny Tea for")
        )

        // Even if historical verdictMemory already has a SELL -> KEEP flip for Moonberry Juice (1645),
        // resolveGoldMaterialsObservation must NEVER generate a switch callout/banner for it.
        val moonberryKey = MaterialVerdictObservation.key(
            characterId = hero.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            itemId = 1645
        )
        val scan1Memory = mergeMaterialVerdictObservations(
            emptyMap(),
            mapOf(
                moonberryKey to MaterialVerdictObservation(
                    verdictName = MaterialVerdict.SELL.name,
                    bestRecipeId = 249869,
                    bestRecipeName = "Sunny Tea",
                    markedGainCopper = -1_200L,
                    observedAtEpochMs = nowMs - 3_600_000L
                )
            )
        )
        val scan2Memory = mergeMaterialVerdictObservations(
            scan1Memory,
            mapOf(
                moonberryKey to MaterialVerdictObservation(
                    verdictName = MaterialVerdict.KEEP.name,
                    bestRecipeId = 249869,
                    bestRecipeName = "Sunny Tea",
                    markedGainCopper = 3_218L,
                    observedAtEpochMs = nowMs
                )
            )
        )

        val observationFromRanked = resolveGoldMaterialsObservation(
            decisions = decisions,
            verdictMemory = scan2Memory,
            characterId = hero.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE
        )
        assertNull("Ranked My materials must not emit a Moonberry Juice flip callout", observationFromRanked)

        // Defensive check: even if a MaterialDecision for Moonberry Juice is passed directly
        // into resolveGoldMaterialsObservation (or alongside Sungrass), it must still be ignored.
        val syntheticMoonberryDecision = MaterialDecision(
            id = 1645,
            name = "Moonberry Juice",
            recipes = crafts,
            best = crafts.single(),
            verdict = MaterialVerdict.KEEP,
            unpriced = emptyList(),
            isVendorReagent = true
        )
        val observationWithSyntheticVendor = resolveGoldMaterialsObservation(
            decisions = listOf(syntheticMoonberryDecision, decisions.single()),
            verdictMemory = scan2Memory,
            characterId = hero.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE
        )
        assertNull(
            "Vendor item must never trigger flip or shared-recipe callouts even if passed directly",
            observationWithSyntheticVendor
        )
        assertEquals(
            1,
            countDistinctMaterialCrafts(listOf(syntheticMoonberryDecision))
                .let { vendorOnlyCount ->
                    assertEquals(0, vendorOnlyCount)
                    countDistinctMaterialCrafts(listOf(syntheticMoonberryDecision, decisions.single()))
                }
        )
    }

    @Test
    fun craftingCostAndProfit_alwaysUseNpcVendorPrice_ignoringInflatedAndDiscountedAhListings() {
        val hero = testHero()
        val sunnyTeaSpec = CookingCatalog.recipes.first { it.finishedItemId == 249869 }
        // Sunny Tea = 1x Moonberry Juice (1645, vendor 500c) + 2x Sungrass (8838)
        assertEquals(500L, MakeGoldEngine.vendorPriceFor(1645))

        val marketWithInflatedVendorAh = mapOf(
            249869 to freshAhQuote(249869, "Sunny Tea", 30_000L),
            8838 to freshAhQuote(8838, "Sungrass", 10_000L),
            // Reseller listed Moonberry Juice on AH at 5g (100x vendor price!) with thin supply (1 listed)
            1645 to freshAhQuote(1645, "Moonberry Juice", 50_000L, qty = 1)
        )

        // Case 1: Player owns Sungrass, buys Moonberry Juice from vendor
        val unownedJuiceProfile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Cooking", 300)),
            knownRecipeIds = setOf(249869),
            ownedMaterials = mapOf(8838 to 2)
        )
        val oppUnownedJuice = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = unownedJuiceProfile,
            marketMap = marketWithInflatedVendorAh,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(sunnyTeaSpec),
            nowMs = nowMs
        ).single()

        val juiceUnowned = oppUnownedJuice.reagents.first { it.itemId == 1645 }
        assertEquals("Vendor", juiceUnowned.buySource)
        assertEquals(500L, juiceUnowned.unitBuyoutCopper)
        assertNull("Vendor item must not carry AH auctionUnit", juiceUnowned.auctionUnit)
        assertNull("Vendor item must not carry AH listingCount", juiceUnowned.listingCount)
        assertNull("Thin AH supply on vendor item must not trigger warning", oppUnownedJuice.thinSupplyWarning)

        // Net proceeds: 30,000 - 1,500 (5% AH fee) = 28,500c
        // Full material cost: 2x Sungrass (20,000) + 1x Moonberry Juice vendor (500) = 20,500c
        // Economic margin: 28,500 - 20,500 = +8,000c
        // Cash outlay: 1x Moonberry Juice vendor = 500c
        // Marked resale: 2x Sungrass (20,000 * 0.95 = 19,000c) -> markedGain = 28,500 - 500 - 19,000 = +9,000c
        assertEquals(20_500L, oppUnownedJuice.fullMaterialCostCopper)
        assertEquals(500L, oppUnownedJuice.cashOutlayNowCopper)
        assertEquals(8_000L, oppUnownedJuice.estimatedEconomicMarginCopper)
        assertEquals(9_000L, oppUnownedJuice.markedGain)

        // Case 2: Player ALSO has Moonberry Juice in bags while AH has the 5g inflated listing.
        // markedGain must still value Moonberry Juice at its 5s vendor price (NOT 5g AH price!).
        val ownedJuiceProfile = unownedJuiceProfile.copy(
            ownedMaterials = mapOf(8838 to 2, 1645 to 5)
        )
        val oppOwnedJuice = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = ownedJuiceProfile,
            marketMap = marketWithInflatedVendorAh,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(sunnyTeaSpec),
            nowMs = nowMs
        ).single()

        val juiceOwned = oppOwnedJuice.reagents.first { it.itemId == 1645 }
        assertEquals("Vendor", juiceOwned.buySource)
        assertEquals(500L, juiceOwned.unitBuyoutCopper)
        assertNull(juiceOwned.auctionUnit)
        assertEquals(20_500L, oppOwnedJuice.fullMaterialCostCopper)
        assertEquals(0L, oppOwnedJuice.cashOutlayNowCopper)
        assertEquals(8_000L, oppOwnedJuice.estimatedEconomicMarginCopper)
        // Net resale: Sungrass (20,000 * 0.95 = 19,000) + Moonberry Juice vendor (500 * 0.95 = 475) = 19,475
        // markedGain = 28,500 - 0 - 19,475 = +9,025c (NOT negative from 5g AH listing!)
        assertEquals(9_025L, oppOwnedJuice.markedGain)

        // Case 3: Even if someone posts Crystal Vial (8925, vendor 500c) BELOW vendor price on AH (300c),
        // crafting math still uses the canonical NPC vendor price (500c) and buySource = "Vendor".
        val mongooseSpec = GoldCraftSpec(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            requiredSkill = 280,
            reagents = listOf(13465 to 2, 13466 to 2, 8925 to 1),
            confirmedOutputQuantity = 1
        )
        val marketWithLowVendorAh = mapOf(
            13452 to freshAhQuote(13452, "Elixir of the Mongoose", 70_000L),
            13465 to freshAhQuote(13465, "Mountain Silversage", 10_000L),
            13466 to freshAhQuote(13466, "Plaguebloom", 10_000L),
            8925 to freshAhQuote(8925, "Crystal Vial", 300L)
        )
        val oppLowAh = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = CharacterProfessionProfile(
                characterId = hero.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                knownRecipeIds = setOf(13452)
            ),
            marketMap = marketWithLowVendorAh,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(mongooseSpec),
            nowMs = nowMs
        ).single()

        val vial = oppLowAh.reagents.first { it.itemId == 8925 }
        assertEquals("Vendor", vial.buySource)
        assertEquals(500L, vial.unitBuyoutCopper)
        assertNull(vial.auctionUnit)
        assertEquals(40_500L, oppLowAh.fullMaterialCostCopper)
    }

    @Test
    fun proactiveSynthesizer_alwaysPricesVendorReagentsAtVendorCost() {
        val recipe = CatalogCraftRecipe(
            finishedItemId = 249869,
            name = "Sunny Tea",
            profession = "Cooking",
            reagents = listOf(1645 to 1, 8838 to 2),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            249869 to freshAhQuote(249869, "Sunny Tea", 30_000L),
            8838 to freshAhQuote(8838, "Sungrass", 10_000L),
            1645 to freshAhQuote(1645, "Moonberry Juice", 45_000L) // inflated AH listing
        )

        val margins = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            recipes = listOf(recipe)
        )
        val sunnyTeaMargin = margins.single()
        // Batch craft cost = 1x Moonberry Juice (500c vendor) + 2x Sungrass (20,000c) = 20,500c
        assertEquals(20_500L, sunnyTeaMargin.batchCraftCostCopper)
        assertEquals(9_500L, sunnyTeaMargin.savingsCopper)
        assertTrue(sunnyTeaMargin.recommendCraft)
        assertTrue(sunnyTeaMargin.reagentSummary.contains("Moonberry Juice (Vendor)"))

        // Also check even with an unusually low AH listing (200c < 500c vendor), vendor price still wins
        val lowMarket = market + (1645 to freshAhQuote(1645, "Moonberry Juice", 200L))
        val lowMargin = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = lowMarket,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            recipes = listOf(recipe)
        ).single()
        assertEquals(20_500L, lowMargin.batchCraftCostCopper)
        assertTrue(lowMargin.reagentSummary.contains("Moonberry Juice (Vendor)"))

        // Verify vendor check helper works across expected vendor staples
        assertTrue(MakeGoldEngine.isVendorSourcedItem(1645)) // Moonberry Juice
        assertTrue(MakeGoldEngine.isVendorSourcedItem(8925)) // Crystal Vial
        assertTrue(MakeGoldEngine.isVendorSourcedItem(8343)) // Heavy Silken Thread
        assertTrue(MakeGoldEngine.isVendorSourcedItem(4289)) // Salt
        assertTrue(MakeGoldEngine.isVendorSourcedItem(2678)) // Mild Spices
        assertFalse(MakeGoldEngine.isVendorSourcedItem(8838)) // Sungrass (farmable)
        assertFalse(MakeGoldEngine.isVendorSourcedItem(13465)) // Mountain Silversage (farmable)
    }

    @Test
    fun goldController_recordMaterialVerdicts_dropsVendorItemObservations() {
        val personal = InMemoryPersonalStore()
        val hero = testHero()
        val moonberryKey = MaterialVerdictObservation.key(
            characterId = hero.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            itemId = 1645
        )
        val sungrassKey = MaterialVerdictObservation.key(
            characterId = hero.id,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            itemId = 8838
        )
        val observations = mapOf(
            moonberryKey to MaterialVerdictObservation(
                verdictName = MaterialVerdict.KEEP.name,
                bestRecipeId = 249869,
                bestRecipeName = "Sunny Tea",
                markedGainCopper = 3_218L,
                observedAtEpochMs = nowMs
            ),
            sungrassKey to MaterialVerdictObservation(
                verdictName = MaterialVerdict.KEEP.name,
                bestRecipeId = 249869,
                bestRecipeName = "Sunny Tea",
                markedGainCopper = 9_000L,
                observedAtEpochMs = nowMs
            )
        )

        val filtered = com.example.ui.controllers.filterNonVendorMaterialVerdicts(observations)
        personal.recordMaterialVerdictObservations(filtered)

        val stored = personal.state.value.materialVerdictMemory
        assertFalse("Vendor item Moonberry Juice must not be stored in verdict memory", moonberryKey in stored)
        assertTrue("Non-vendor Sungrass must be stored in verdict memory", sungrassKey in stored)
        assertNotNull(stored[sungrassKey])
    }
}
