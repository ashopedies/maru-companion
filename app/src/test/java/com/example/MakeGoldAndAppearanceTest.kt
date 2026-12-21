package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.core.app.ApplicationProvider
import com.example.data.FollowedGuildRecord
import com.example.data.InMemoryPersonalStore
import com.example.data.LinkedLuaFile
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.PoiseProfileSnapshot
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SyndicatorCharacterSnapshot
import com.example.data.SyndicatorItemStock
import com.example.data.SyndicatorLuaParser
import com.example.data.TransferPreferences
import com.example.data.gearScoreFor
import com.example.ui.controllers.GearSimController
import com.example.ui.controllers.LocalWorkspaceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.isCraftRecipeMaterialsReady
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.DropRateBasis
import com.example.domain.FarmDropObservation
import com.example.domain.FarmRunLog
import com.example.domain.FarmSourceKind
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.GoldPlanKind
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MakeGoldSort
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.PinnedGoldPlan
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SalesEvidence
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.buildMaruColorScheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MakeGoldAndAppearanceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun verifiedQuote(
        itemId: Int,
        name: String,
        unitBuyoutCopper: Long,
        quantity: Int = 40,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.PvP,
        observedAtMs: Long = 1_700_000_000_000L,
        isStale: Boolean = false,
        salesEvidence: SalesEvidence? = null,
        category: String = "Consumables",
        rarity: ItemRarity = ItemRarity.COMMON
    ): MarketItemSnapshot = ProactiveSynthesizer.buildMarketAnalytics(
        itemId = itemId,
        name = name,
        category = category,
        rarity = rarity,
        currentCopper = unitBuyoutCopper,
        avg7dCopper = unitBuyoutCopper,
        quantity = quantity,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        region = region,
        ruleset = ruleset,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        sourceLabel = "Test Fixture"
    ).copy(salesEvidence = salesEvidence)

    private fun warriorHero() = ForeverCharacter(
        id = "char_war",
        name = "Marublade",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.WARRIOR,
        spec = "Fury",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.SIMC_IMPORT,
        baseStats = CharacterStats(strength = 120.0)
    )

    private fun mageHero() = ForeverCharacter(
        id = "char_mage",
        name = "Marufrost",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 60,
        averageItemLevel = 56,
        sourceType = CharacterSourceType.SIMC_IMPORT,
        baseStats = CharacterStats(intellect = 140.0)
    )

    // Acceptance 1: Switching characters changes eligible farms and crafts based on saved professions/skills/recipes
    @Test
    fun switchingCharactersUpdatesEligibleFarmsAndCraftsAndCrossProfessionSynergy() {
        val war = warriorHero()
        val mage = mageHero()
        val warProfile = CharacterProfessionProfile(
            characterId = war.id,
            professions = listOf(CharacterProfessionEntry("Mining", 300), CharacterProfessionEntry("Blacksmithing", 300)),
            knownRecipeIds = setOf(18262) // Elemental Sharpening Stone
        )
        val mageProfile = CharacterProfessionProfile(
            characterId = mage.id,
            professions = listOf(CharacterProfessionEntry("Herbalism", 300), CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452) // Elixir of the Mongoose
        )

        val warFarms = MakeGoldEngine.evaluateFarms(war, warProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)
        val mageFarms = MakeGoldEngine.evaluateFarms(mage, mageProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)

        assertEquals(OpportunityReadiness.READY_NOW, warFarms.first { it.spec.farmId == "farm_epl_mining" }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, warFarms.first { it.spec.farmId == "farm_winterspring_herbs" }.readiness)

        assertEquals(OpportunityReadiness.READY_NOW, mageFarms.first { it.spec.farmId == "farm_winterspring_herbs" }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, mageFarms.first { it.spec.farmId == "farm_epl_mining" }.readiness)

        val warCrafts = MakeGoldEngine.evaluateCrafts(war, warProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)
        val mageCrafts = MakeGoldEngine.evaluateCrafts(mage, mageProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)

        assertEquals(OpportunityReadiness.READY_NOW, warCrafts.first { it.spec.finishedItemId == 18262 }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, warCrafts.first { it.spec.finishedItemId == 13452 }.readiness)

        val mageMongoose = mageCrafts.first { it.spec.finishedItemId == 13452 }
        assertEquals(OpportunityReadiness.READY_NOW, mageMongoose.readiness)
        assertNotNull("Mage Herbalism should be detected as supplying Alchemy reagents", mageMongoose.crossProfessionNote)
        assertTrue(mageMongoose.crossProfessionNote!!.contains("Herbalism"))
    }

    // Acceptance 2: Expensive item with many listings and NO sales evidence never receives "High demand"
    @Test
    fun expensiveHighListingItemWithoutSalesEvidenceShowsDemandUnknown() {
        val expensiveListedOnly = verifiedQuote(
            itemId = 13512,
            name = "Flask of Supreme Power",
            unitBuyoutCopper = 1_900_000L,
            quantity = 450,
            salesEvidence = null
        )
        val unknown = MakeGoldEngine.assessDemand(expensiveListedOnly, WowRegion.EU, WowRuleset.PvP)
        assertEquals(DemandStatus.DEMAND_UNKNOWN, unknown.status)
        assertTrue(unknown.evidenceSummary.contains("Demand unknown"))

        val withSales = expensiveListedOnly.copy(
            salesEvidence = SalesEvidence(soldUnitsObserved = 60, observationWindowHours = 24, sourceLabel = "Observed Sales Fixture")
        )
        val high = MakeGoldEngine.assessDemand(withSales, WowRegion.EU, WowRuleset.PvP)
        assertEquals(DemandStatus.HIGH_DEMAND, high.status)
        assertTrue(high.evidenceSummary.contains("60 sold / 24h"))
    }

    // Acceptance 3: Batch yield=2 compares both outputs against 1 batch of materials;
    // owned materials reduce cash outlay without inflating economic margin, accounting for AH fee.
    @Test
    fun craftBatchYieldTwoAndOwnedMaterialsReduceCashOutlayWithoutInflatingMargin() {
        val spec = GoldCraftSpec(
            finishedItemId = 99010,
            name = "Batch Elixir",
            profession = "Alchemy",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            reagents = listOf(99011 to 3), // 3 x 50c = 150c total material value
            confirmedOutputQuantity = 2,   // yields 2 x 100c = 200c gross -> 5% AH fee (10c) -> 190c net proceeds
            ahFeeRate = 0.05
        )
        val market = mapOf(
            99010 to verifiedQuote(99010, "Batch Elixir", 100L),
            99011 to verifiedQuote(99011, "Batch Herb", 50L)
        )
        val noOwnedProfile = CharacterProfessionProfile(
            characterId = "char_mage",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = emptyMap()
        )
        val ownedTwoProfile = noOwnedProfile.copy(ownedMaterials = mapOf(99011 to 2))
        val ownedThreeProfile = noOwnedProfile.copy(ownedMaterials = mapOf(99011 to 3))
        val ownedFiveProfile = noOwnedProfile.copy(ownedMaterials = mapOf(99011 to 5))

        val withoutOwned = MakeGoldEngine.evaluateCrafts(mageHero(), noOwnedProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        val withTwoOwned = MakeGoldEngine.evaluateCrafts(mageHero(), ownedTwoProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        val withThreeOwned = MakeGoldEngine.evaluateCrafts(mageHero(), ownedThreeProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        val withFiveOwned = MakeGoldEngine.evaluateCrafts(mageHero(), ownedFiveProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()

        // Gross = 200c, 5% AH fee = 10c, net proceeds = 190c, full material cost = 150c -> economic margin = +40c in ALL cases
        assertEquals(200L, withoutOwned.grossProceedsCopper)
        assertEquals(10L, withoutOwned.ahFeeCopper)
        assertEquals(190L, withoutOwned.estimatedNetProceedsCopper)
        assertEquals(150L, withoutOwned.fullMaterialCostCopper)
        assertEquals(150L, withoutOwned.cashOutlayNowCopper)
        assertEquals(40L, withoutOwned.estimatedEconomicMarginCopper)
        assertFalse(isCraftRecipeMaterialsReady(withoutOwned, noOwnedProfile))

        // Partial scanned stock (2 of 3 herbs @ 50c each): 2 owned, 1 to buy, 50c cash outlay, not ready.
        // Resale of 2 owned herbs nets 100c - 5c AH fee = 95c -> markedGain = 190c - 50c - 95c = 45c.
        val twoHerbReagent = withTwoOwned.reagents.single()
        assertEquals(2, twoHerbReagent.ownedQty)
        assertEquals(1, twoHerbReagent.toBuyQty)
        assertFalse(twoHerbReagent.isPresenceOnly)
        assertEquals(50L, withTwoOwned.cashOutlayNowCopper)
        assertEquals(45L, withTwoOwned.markedGain)
        assertEquals(150L, withTwoOwned.fullMaterialCostCopper)
        assertEquals(40L, withTwoOwned.estimatedEconomicMarginCopper)
        assertFalse(isCraftRecipeMaterialsReady(withTwoOwned, ownedTwoProfile))

        // Full or excess scanned stock (3+ of 3 herbs): 3 owned for the batch, 0 to buy, 0c outlay, ready.
        // Selling the 3 herbs nets 150c - 8c AH fee = 142c -> markedGain = 190c - 0c - 142c = 48c.
        listOf(withThreeOwned to ownedThreeProfile, withFiveOwned to ownedFiveProfile).forEach { (craft, prof) ->
            val reagent = craft.reagents.single()
            assertEquals(3, reagent.ownedQty)
            assertEquals(0, reagent.toBuyQty)
            assertFalse(reagent.isPresenceOnly)
            assertEquals(0L, craft.cashOutlayNowCopper)
            assertEquals(48L, craft.markedGain)
            assertEquals(150L, craft.fullMaterialCostCopper)
            assertEquals(40L, craft.estimatedEconomicMarginCopper)
            assertTrue(isCraftRecipeMaterialsReady(craft, prof))
        }

        val staleMarket = market + (99011 to market.getValue(99011).copy(isStale = true))
        val stale = MakeGoldEngine.evaluateCrafts(mageHero(), ownedTwoProfile, staleMarket,
            WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        assertEquals(null, stale.markedGain)
    }

    @Test
    fun markedHerbComparisonIncludesPurchasedVialAndBothAuctionFees() {
        val spec = GoldCraftSpec(99010, "Test elixir", "Alchemy", 50, true,
            reagents = listOf(99011 to 2, 3371 to 1), confirmedOutputQuantity = 1)
        val market = mapOf(99010 to verifiedQuote(99010, "Elixir", 100),
            99011 to verifiedQuote(99011, "Herb", 40))
        val profile = CharacterProfessionProfile("char_mage",
            listOf(CharacterProfessionEntry("Alchemy", 50)), ownedMaterials = mapOf(99011 to 1))
        val craft = MakeGoldEngine.evaluateCrafts(mageHero(), profile, market, WowRegion.EU,
            WowRuleset.PvP, listOf(spec)).single()
        assertEquals(OpportunityReadiness.READY_NOW, craft.readiness)
        assertEquals(11L, craft.estimatedEconomicMarginCopper)
        // Owns 1 of 2 herbs (40c) and buys 1 herb (40c) + 1 vendor vial (4c) = 44c cash outlay.
        // Net craft proceeds = 95c; net resale of 1 owned herb after 5% AH fee = 38c -> 95 - 44 - 38 = 13c.
        assertEquals(13L, craft.markedGain)
        assertEquals(1, craft.reagents.first().ownedQty)
        assertEquals(1, craft.reagents.first().toBuyQty)
        assertEquals(44L, craft.cashOutlayNowCopper)
        assertFalse(isCraftRecipeMaterialsReady(craft, profile))
        assertEquals("Vendor", craft.reagents.last().buySource)
    }

    @Test
    fun legacyPresenceOnlyMarkerPreservesPresenceWithoutFakingFullBatchAndSurvivesStorageAndTransfer() {
        val threeHerbSpec = GoldCraftSpec(
            finishedItemId = 99010,
            name = "Batch Elixir",
            profession = "Alchemy",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            reagents = listOf(99011 to 3),
            confirmedOutputQuantity = 2,
            ahFeeRate = 0.05
        )
        val singleHerbSpec = threeHerbSpec.copy(
            finishedItemId = 99019,
            name = "Single Herb Draft",
            reagents = listOf(99011 to 1),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            99010 to verifiedQuote(99010, "Batch Elixir", 100L),
            99019 to verifiedQuote(99019, "Single Herb Draft", 100L),
            99011 to verifiedQuote(99011, "Batch Herb", 50L)
        )
        val presenceProfile = CharacterProfessionProfile(
            characterId = "char_mage",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = emptyMap(),
            presentMaterialIds = setOf(99011)
        )

        val threeHerbCraft = MakeGoldEngine.evaluateCrafts(
            mageHero(), presenceProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(threeHerbSpec)
        ).single()
        val threeHerbReagent = threeHerbCraft.reagents.single()
        assertEquals(0, threeHerbReagent.ownedQty)
        assertEquals(3, threeHerbReagent.toBuyQty)
        assertTrue(threeHerbReagent.isPresenceOnly)
        assertEquals(150L, threeHerbCraft.cashOutlayNowCopper)
        assertNull(threeHerbCraft.markedGain)
        assertEquals(150L, threeHerbCraft.fullMaterialCostCopper)
        assertEquals(40L, threeHerbCraft.estimatedEconomicMarginCopper)
        assertFalse(isCraftRecipeMaterialsReady(threeHerbCraft, presenceProfile))
        assertTrue(threeHerbCraft.calculationSummary.contains("Marked present (qty unknown)"))

        // Even for a 1-herb recipe, presence-only cannot prove quantity >= 1 or mark mats ready.
        val singleHerbCraft = MakeGoldEngine.evaluateCrafts(
            mageHero(), presenceProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(singleHerbSpec)
        ).single()
        assertEquals(0, singleHerbCraft.reagents.single().ownedQty)
        assertEquals(1, singleHerbCraft.reagents.single().toBuyQty)
        assertTrue(singleHerbCraft.reagents.single().isPresenceOnly)
        assertFalse(isCraftRecipeMaterialsReady(singleHerbCraft, presenceProfile))

        // Legacy SharedPreferences payloads (boolean map + ID array alongside exact counts) decode losslessly.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_legacy_presence_${System.nanoTime()}"
        val rawPrefs = ctx.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
        rawPrefs.edit()
            .putString(
                "character_profession_profiles_json",
                """
                [
                  {
                    "characterId": "char_mage",
                    "professions": [{"name": "Alchemy", "skill": 300}],
                    "knownRecipeIds": [99010],
                    "ownedMaterials": {"99011": true, "12359": 14}
                  },
                  {
                    "characterId": "char_war",
                    "professions": [{"name": "Mining", "skill": 300}],
                    "knownRecipeIds": [],
                    "ownedMaterials": [7067]
                  }
                ]
                """.trimIndent()
            )
            .commit()

        val loadedStore = SharedPreferencesPersonalStore(rawPrefs)
        val mageLoaded = loadedStore.state.value.professionProfiles["char_mage"]
        val warLoaded = loadedStore.state.value.professionProfiles["char_war"]
        assertNotNull(mageLoaded)
        assertNotNull(warLoaded)
        assertEquals(mapOf(12359 to 14), mageLoaded!!.ownedMaterials)
        assertEquals(setOf(99011), mageLoaded.presentMaterialIds)
        assertEquals(emptyMap<Int, Int>(), warLoaded!!.ownedMaterials)
        assertEquals(setOf(7067), warLoaded.presentMaterialIds)

        // Round-trip through SharedPreferencesPersonalStore and PhoneTransferCodec preserves both maps.
        val reopenedStore = SharedPreferencesPersonalStore(
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)
        )
        reopenedStore.saveProfessionProfile(mageLoaded)
        val bundleJson = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = 1_700_000_000_000L,
                preferences = TransferPreferences("EU", "PvP", "HORDE", "char_mage", 1_700_000_000_000L),
                characters = listOf(mageHero()),
                simProfiles = emptyList(),
                personalState = reopenedStore.state.value
            )
        )
        val decodedBundle = PhoneTransferCodec.decodeBundle(bundleJson).getOrThrow()
        val transferredMage = decodedBundle.personalState.professionProfiles["char_mage"]
        val transferredWar = decodedBundle.personalState.professionProfiles["char_war"]
        assertEquals(mapOf(12359 to 14), transferredMage?.ownedMaterials)
        assertEquals(setOf(99011), transferredMage?.presentMaterialIds)
        assertEquals(setOf(7067), transferredWar?.presentMaterialIds)

        // Syndicator parser computes exact active-character bags + bank + mail stock totals cleanly.
        val syndicatorScan = SyndicatorLuaParser.parse(
            """
            SYNDICATOR_DATA = {
              ["Characters"] = {
                ["Marufrost-Nighthaven"] = {
                  details = { character = "Marufrost", realm = "Nighthaven", className = "MAGE", faction = "Horde" },
                  money = 45000,
                  bags = { { { itemID = 99011, itemCount = 2 } } },
                  characterBank = { { { itemID = 99011, itemCount = 3 } } },
                  mail = { { { itemID = 99011, itemCount = 1 } } }
                }
              }
            }
            """.trimIndent()
        ).characters.single()
        assertEquals(mapOf(99011 to 6), syndicatorScan.ownedMaterialCounts)
        assertEquals(2, syndicatorScan.bagCounts[99011])
        assertEquals(3, syndicatorScan.bankCounts[99011])
        assertEquals(1, syndicatorScan.mailCounts[99011])
    }

    @Test
    fun craftCardUiShowsExactPartialOwnedToBuyOutlayReadyBadgeAndLegacyPresence() {
        val spec = GoldCraftSpec(
            finishedItemId = 99010,
            name = "Batch Elixir",
            profession = "Alchemy",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            reagents = listOf(99011 to 3),
            confirmedOutputQuantity = 2,
            ahFeeRate = 0.05
        )
        val market = mapOf(
            99010 to verifiedQuote(99010, "Batch Elixir", 100L),
            99011 to verifiedQuote(99011, "Batch Herb", 50L)
        )
        val baseProfile = CharacterProfessionProfile(
            characterId = "char_mage",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300))
        )
        fun stateFor(profile: CharacterProfessionProfile, expandedId: String? = null): MaruUiState {
            val crafts = MakeGoldEngine.evaluateCrafts(
                mageHero(), profile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)
            )
            return MaruUiState(
                region = WowRegion.EU,
                ruleset = WowRuleset.PvP,
                activeCharacter = mageHero(),
                activeProfessionProfile = profile,
                makeGoldFilter = MakeGoldFilterState(
                    segment = MakeGoldSegment.CRAFT,
                    expandedOpportunityId = expandedId
                ),
                craftGoldOpportunities = crafts
            )
        }

        var currentState by mutableStateOf(
            stateFor(baseProfile.copy(ownedMaterials = mapOf(99011 to 2)), expandedId = "craft_99010")
        )
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = currentState,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1) Two scanned out of three: 2 owned, 1 to buy, 50c cash outlay, no Mats ready badge, +40c full margin.
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(99010)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("craft_stock_summary_99010", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("2 owned · 1 to buy · Cash outlay 50c", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("craft_ready_cue_99010", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Craft for 40c more per batch", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("• 3x Batch Herb @ 50c · AH · 2 owned · 1 to buy", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // 2) Three or more scanned (e.g. 4): 3 owned for the batch, 0 to buy, 0c outlay, Mats ready shown, +40c full margin.
        currentState = stateFor(baseProfile.copy(ownedMaterials = mapOf(99011 to 4)))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(99010)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("3 owned · 0 to buy · Cash outlay 0c", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("craft_ready_cue_99010", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Craft for 40c more per batch", useUnmergedTree = true).assertIsDisplayed()

        // 3) Legacy presence-only marker: preserved clearly without zeroing out cash outlay or showing Mats ready.
        currentState = stateFor(baseProfile.copy(presentMaterialIds = setOf(99011)), expandedId = "craft_99010")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(99010)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Present in bank (qty unknown) · 3 to buy · Cash outlay 1s 50c", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithTag("craft_ready_cue_99010", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("Craft for 40c more per batch", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("• 3x Batch Herb @ 50c · AH · Present (qty unknown) · 3 to buy", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    // Acceptance 4: End-to-end sourced farm card for Elemental Earth (7067), ruleset isolation,
    // separation of drop chance / EU Normal price / demand, and offline pinned plan + cached drop persistence.
    @Test
    fun elementalEarthEndToEndSourcedFarmRulesetIsolationAndOfflineCaching() {
        MakeGoldEngine.clearForeverDropRatesForTest()
        // 1) When AH provider is down (emptyMap) and drop-rate TSV is absent, Elemental Earth still provides actionable location & link
        val offlineFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val earthOffline = offlineFarms.first { it.spec.primaryItemId == 7067 }
        assertEquals("Elemental Earth", earthOffline.spec.primaryItemName)
        assertEquals("Rock Elemental / Rumbling Exile", earthOffline.dropObservation.sourceName)
        assertEquals(FarmSourceKind.CREATURE_DROP, earthOffline.spec.sourceKind)
        assertEquals("Badlands / Arathi Highlands", earthOffline.dropObservation.zone)
        assertEquals("WoW: Forever", earthOffline.dropObservation.gameVersionLabel)
        assertEquals(DropRateBasis.FOREVER_UNKNOWN, earthOffline.dropObservation.basis)
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropChanceSummary(earthOffline.dropObservation))
        assertEquals("https://www.wowhead.com/forever/item=7067#dropped-by", earthOffline.dropObservation.sourceReferenceUrl)
        assertNull(earthOffline.verifiedUnitBuyoutCopper)
        assertEquals("EU Normal price unavailable", earthOffline.priceStatusLabel)
        assertEquals(DemandStatus.DEMAND_UNKNOWN, earthOffline.demand.status)

        // 2) Verified EU Normal quote populates ONLY Auction Price (never substitutes another ruleset or gold/hr)
        val euNormalQuote = verifiedQuote(
            itemId = 7067,
            name = "Elemental Earth",
            unitBuyoutCopper = 42_000L,
            quantity = 18,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val euNormalFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = mapOf(7067 to euNormalQuote),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val earthEuNormal = euNormalFarms.first { it.spec.primaryItemId == 7067 }
        assertEquals(42_000L, earthEuNormal.verifiedUnitBuyoutCopper)
        assertTrue(earthEuNormal.priceStatusLabel.contains("Current EU Normal:"))
        assertEquals(DropRateBasis.FOREVER_UNKNOWN, earthEuNormal.dropObservation.basis)

        // Switching to EU PvP -> EU Normal quote MUST NOT leak into EU PvP
        val euPvpFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = mapOf(7067 to euNormalQuote),
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP
        )
        val earthEuPvp = euPvpFarms.first { it.spec.primaryItemId == 7067 }
        assertNull(earthEuPvp.verifiedUnitBuyoutCopper)
        assertEquals("EU PvP price unavailable", earthEuPvp.priceStatusLabel)

        // 3) Classic Era fallback rows are explicitly labeled and excluded from Forever-based drop-rate rankings
        val classicEraFallback = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_felwood_satyrs",
            itemId = 14256,
            sourceName = "Jadefire Satyr",
            zone = "Felwood",
            rawVersionOrRowLabel = "Jadefire Satyr (Classic Era)",
            rawDropChancePct = 14.2,
            rawSampleSize = 4820,
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=14256#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        val classicEarthFallback = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_badlands_earth",
            itemId = 7067,
            sourceName = "Rock Elemental",
            zone = "Badlands",
            rawVersionOrRowLabel = "Rock Elemental (Classic Era)",
            rawDropChancePct = 18.0,
            rawSampleSize = 9000,
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        val foreverObserved = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_badlands_earth",
            itemId = 7067,
            sourceName = "Rock Elemental",
            zone = "Badlands",
            rawVersionOrRowLabel = "WoW: Forever",
            rawDropChancePct = 9.5,
            rawSampleSize = 640,
            sourceReferenceName = "Verified Forever Dataset",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        assertEquals(DropRateBasis.CLASSIC_ERA_FALLBACK, classicEraFallback.basis)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, foreverObserved.basis)
        assertEquals("~14.2% Classic est.", MakeGoldEngine.formatDropChanceSummary(classicEraFallback))
        assertEquals("~9.5% drop (640 kills)", MakeGoldEngine.formatDropChanceSummary(foreverObserved))
        assertEquals("~9.5% Forever drop", MakeGoldEngine.formatDropRateBadge(foreverObserved))

        val preferred = MakeGoldEngine.selectPreferredDropObservation(
            spec = earthOffline.spec,
            candidates = listOf(classicEarthFallback, foreverObserved)
        )
        assertEquals(DropRateBasis.FOREVER_OBSERVED, preferred.basis)

        val evaluatedMixed = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            cachedDropObservations = mapOf(
                "farm_felwood_satyrs" to classicEraFallback,
                "farm_badlands_earth" to foreverObserved
            )
        )
        val rankedByForever = MakeGoldEngine.sortFarmOpportunities(evaluatedMixed, MakeGoldSort.FOREVER_DROP_RATE)
        // Even though Classic Era fallback has 14.2% > 9.5%, Forever-observed (9.5%) MUST rank first!
        assertEquals("farm_badlands_earth", rankedByForever.first().spec.farmId)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, rankedByForever.first().dropObservation.basis)

        // 4) Verified drop observation cache & pinned plan persist offline across simulated restart
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_pin_and_drop_cache_${System.nanoTime()}"
        val storeBefore = SharedPreferencesPersonalStore(ctx, prefsName)
        storeBefore.saveFarmDropObservations(listOf(foreverObserved))
        storeBefore.pinGoldPlan(
            PinnedGoldPlan(
                id = "farm_badlands_earth_EU_Normal",
                characterId = "char_war",
                characterName = "Marublade",
                kind = GoldPlanKind.FARM,
                title = "Elemental Earth",
                subtitle = "Rock Elemental / Rumbling Exile · Badlands / Arathi Highlands",
                targetItemId = 7067,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "Rock Elemental · 9.5% (n=640) · EU Normal price unavailable",
                calculationBreakdown = earthOffline.calculationSummary,
                sourceLabel = "Wowhead Forever",
                observedAtEpochMs = 1_700_000_000_000L,
                pinnedAtEpochMs = 1_700_000_001_000L
            )
        )
        val storeAfterRestart = SharedPreferencesPersonalStore(ctx, prefsName)
        assertEquals(1, storeAfterRestart.state.value.pinnedPlans.size)
        val restoredDrop = storeAfterRestart.state.value.cachedFarmDrops["farm_badlands_earth"]
        assertNotNull(restoredDrop)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, restoredDrop?.basis)
        assertEquals(9.5, restoredDrop?.dropChancePct ?: 0.0, 0.001)
        assertEquals(640, restoredDrop?.sampleSize)
    }

    @Test
    fun makeGoldFarmingUiRemovesManualLogRunAndDisplaysSourcedElementalEarthCardWhenAhDown() {
        val farms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = warriorHero(),
            makeGoldFilter = MakeGoldFilterState(
                segment = MakeGoldSegment.MARKET,
                marketCategory = "Farmable"
            ),
            farmGoldOpportunities = farms
        )

        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Manual "Log run" and duration chips (15m/30m/60m) must be gone
        assertTrue(composeRule.onAllNodesWithText("Log run", ignoreCase = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("session_chip_30").fetchSemanticsNodes().isEmpty())

        // Sourced Elemental Earth card is immediately usable inside Market -> Farmable even when AH provider is down
        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(7067)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_item_card_7067").assertIsDisplayed()
        composeRule.onNodeWithText("Elemental Earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("market_farm_meta_7067", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("farm_drop_badge_farm_badlands_earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("view_drop_table_farm_badlands_earth", useUnmergedTree = true).assertExists()
    }

    // Acceptance 5: Upgrading from a version with legacy Discord SharedPreferences keys preserves
    // appearance settings, character professions, farm logs, and pinned plans with zero data loss.
    @Test
    fun legacyDiscordPrefsIgnoredWithoutLosingUserDataOnUpgrade() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_upgrade_no_discord_${System.nanoTime()}"
        val rawPrefs = ctx.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)

        // Seed store with real user data + legacy Discord shortcut keys from an earlier build
        val storeBefore = SharedPreferencesPersonalStore(rawPrefs)
        storeBefore.updateAppearance {
            it.copy(useClassColor = true, matchMaruClassLook = true, darkTheme = false)
        }
        storeBefore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = "char_war",
                professions = listOf(CharacterProfessionEntry("Mining", 300), CharacterProfessionEntry("Blacksmithing", 285)),
                knownRecipeIds = setOf(18262),
                ownedMaterials = mapOf(12359 to 14)
            )
        )
        storeBefore.addFarmRunLog(
            FarmRunLog("run_1", "farm_epl_mining", "char_war", 30, mapOf(12359 to 8), 1_700_000_000_000L)
        )
        storeBefore.pinGoldPlan(
            PinnedGoldPlan(
                id = "plan_upgrade_1",
                characterId = "char_war",
                characterName = "Marublade",
                kind = GoldPlanKind.FARM,
                title = "Rich Thorium Route",
                subtitle = "Eastern Plaguelands",
                targetItemId = 12359,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "Asking 2g",
                calculationBreakdown = "Observed",
                sourceLabel = "Test",
                observedAtEpochMs = 1_700_000_000_000L,
                pinnedAtEpochMs = 1_700_000_001_000L
            )
        )
        rawPrefs.edit()
            .putBoolean("discord_chat_enabled", true)
            .putString("discord_channel_url", "https://discord.com/channels/123456789012345678/987654321098765432")
            .putString("discord_channel_label", "#raiding")
            .putString("discord_server_id", "123456789012345678")
            .putString("discord_channel_id", "987654321098765432")
            .commit()

        // Reopen store after upgrade (Discord removed) -> all user data survives intact
        val storeAfterUpgrade = SharedPreferencesPersonalStore(rawPrefs)
        val loaded = storeAfterUpgrade.state.value
        assertTrue(loaded.appearance.useClassColor)
        assertTrue(loaded.appearance.matchMaruClassLook)
        assertFalse(loaded.appearance.darkTheme)
        assertEquals(300, loaded.professionProfiles["char_war"]?.skillFor("Mining"))
        assertEquals(setOf(18262), loaded.professionProfiles["char_war"]?.knownRecipeIds)
        assertEquals(14, loaded.professionProfiles["char_war"]?.ownedMaterials?.get(12359))
        assertEquals(1, loaded.farmRunLogs.size)
        assertEquals(1, loaded.pinnedPlans.size)
        assertEquals("plan_upgrade_1", loaded.pinnedPlans.first().id)
    }

    // Acceptance 6 & 7: Independent Appearance toggles, Warrior -> Mage artwork swap, Merchant scene preservation,
    // Light & Dark mode class colors, fallback when class lacks art or no character, and persistence after restart.
    @Test
    fun appearanceSwitchesAreIndependentPersistAcrossRestartSupportLightDarkAndFallback() {
        val defaultDark = buildMaruColorScheme(darkTheme = true, useClassColor = false, activeClass = WowClass.WARRIOR)
        val defaultLight = buildMaruColorScheme(darkTheme = false, useClassColor = false, activeClass = WowClass.WARRIOR)

        // 1) Only class artwork enabled -> Warrior to Mage changes actual drawable (both Portrait & Merchant), UI accent unchanged
        val warArt = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.WARRIOR, matchClassLook = true)
        val mageArt = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.MAGE, matchClassLook = true)
        val warMerchant = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.WARRIOR, matchClassLook = true)
        val mageMerchant = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.MAGE, matchClassLook = true)
        val origAvatar = MaruMascotResolver.originalDrawableRes(MaruMascotScene.AVATAR)
        val origMerchant = MaruMascotResolver.originalDrawableRes(MaruMascotScene.MERCHANT)

        assertNotEquals(origAvatar, warArt)
        assertNotEquals(origAvatar, mageArt)
        assertNotEquals(warArt, mageArt)
        assertNotEquals(origMerchant, warMerchant)
        assertNotEquals(origMerchant, mageMerchant)
        assertNotEquals(warMerchant, mageMerchant)
        assertEquals(defaultDark.primary, buildMaruColorScheme(true, useClassColor = false, activeClass = WowClass.MAGE).primary)

        // 2) Only class colors enabled -> UI accent changes for Warrior vs Mage in BOTH dark & light mode, Maru stays original
        val warDark = buildMaruColorScheme(darkTheme = true, useClassColor = true, activeClass = WowClass.WARRIOR)
        val mageDark = buildMaruColorScheme(darkTheme = true, useClassColor = true, activeClass = WowClass.MAGE)
        val warLight = buildMaruColorScheme(darkTheme = false, useClassColor = true, activeClass = WowClass.WARRIOR)
        val mageLight = buildMaruColorScheme(darkTheme = false, useClassColor = true, activeClass = WowClass.MAGE)

        assertNotEquals(defaultDark.primary, mageDark.primary)
        assertNotEquals(warDark.primary, mageDark.primary)
        assertNotEquals(defaultLight.primary, mageLight.primary)
        assertNotEquals(warLight.primary, mageLight.primary)
        // Semantic error color is preserved untouched!
        assertEquals(defaultDark.error, mageDark.error)
        assertEquals(defaultLight.error, mageLight.error)
        // Original Maru stays unchanged when matchClassLook = false
        assertEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.MAGE, matchClassLook = false))

        // 3) Fallback when no active character OR class lacks finished artwork (e.g. Priest, Druid)
        assertEquals(defaultDark.primary, buildMaruColorScheme(true, useClassColor = true, activeClass = null).primary)
        assertEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, null, matchClassLook = true))
        assertNotEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.PRIEST, matchClassLook = true))
        assertNotEquals(origMerchant, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.ROGUE, matchClassLook = true))

        // 4) Persistence after restart via SharedPreferencesPersonalStore
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_appearance_restart_${System.nanoTime()}"
        val before = SharedPreferencesPersonalStore(ctx, prefsName)
        assertFalse(before.state.value.appearance.useClassColor)
        assertFalse(before.state.value.appearance.matchMaruClassLook)
        assertTrue(before.state.value.appearance.darkTheme)

        before.updateAppearance { it.copy(useClassColor = true, matchMaruClassLook = true, darkTheme = false) }
        val after = SharedPreferencesPersonalStore(ctx, prefsName)
        assertTrue(after.state.value.appearance.useClassColor)
        assertTrue(after.state.value.appearance.matchMaruClassLook)
        assertFalse(after.state.value.appearance.darkTheme)
    }

    @Test
    fun `multi-profession TSV catalog resolves standard Classic reagents and merges with Alchemy and Cooking`() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.loadTsvRecipesFromLines(lines)
        }
        assertTrue(MakeGoldEngine.isTsvCatalogLoaded())

        // Runecloth (14047) -> Tailoring / Engineering / First Aid
        val runeclothRecipes = MakeGoldEngine.recipesForReagent(14047)
        assertTrue("Expected Runecloth recipes", runeclothRecipes.isNotEmpty())
        assertTrue(runeclothRecipes.any { it.profession == "Tailoring" })

        // Thorium Bar (12359) -> Blacksmithing / Engineering / Alchemy
        val thoriumRecipes = MakeGoldEngine.recipesForReagent(12359)
        assertTrue("Expected Thorium Bar recipes", thoriumRecipes.isNotEmpty())
        assertTrue(thoriumRecipes.any { it.profession == "Blacksmithing" })

        // Illusion Dust (16204) -> Enchanting
        val illusionDustRecipes = MakeGoldEngine.recipesForReagent(16204)
        assertTrue("Expected Illusion Dust recipes", illusionDustRecipes.isNotEmpty())
        assertTrue(illusionDustRecipes.any { it.profession == "Enchanting" })

        // Rugged Leather (8170) -> Leatherworking
        val ruggedLeatherRecipes = MakeGoldEngine.recipesForReagent(8170)
        assertTrue("Expected Rugged Leather recipes", ruggedLeatherRecipes.isNotEmpty())
        assertTrue(ruggedLeatherRecipes.any { it.profession == "Leatherworking" })

        // Stonescale Eel (13422) -> Alchemy (Stonescale Oil)
        val stonescaleRecipes = MakeGoldEngine.recipesForReagent(13422)
        assertTrue("Expected Stonescale Eel recipes", stonescaleRecipes.any { it.finishedItemId == 13423 })
    }

    @Test
    fun `wowhead tooltip fallback parses Reagent for links and persists negative cache`() {
        val positiveJson = """
            {
              "name": "Mystery Reagent",
              "tooltip": "<table><tr><td>Reagent for: <a href=\"/classic/item=12360/arcanite-bar\">Arcanite Bar</a></td></tr></table>"
            }
        """.trimIndent()
        val parsed = com.example.data.WowheadReagentLookupClient.parseTooltipResponse(99901, positiveJson, nowMs = 1000L)
        assertNotNull(parsed)
        assertEquals("Mystery Reagent", parsed!!.itemName)
        assertEquals(1, parsed.recipes.size)
        assertEquals(12360, parsed.recipes.first().craftedItemId)
        assertEquals("Arcanite Bar", parsed.recipes.first().craftedName)

        val negativeJson = """{"name": "Hearthstone", "tooltip": "<table><tr><td>Binds when picked up</td></tr></table>"}"""
        val negativeParsed = com.example.data.WowheadReagentLookupClient.parseTooltipResponse(6948, negativeJson, nowMs = 2000L)
        assertNotNull(negativeParsed)
        assertTrue(negativeParsed!!.recipes.isEmpty())

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_wowhead_cache_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(ctx, prefsName)
        store.saveWowheadReagentLookups(mapOf(99901 to parsed, 6948 to negativeParsed))

        val reloaded = SharedPreferencesPersonalStore(ctx, prefsName)
        assertEquals(1, reloaded.state.value.wowheadReagentLookups[99901]?.recipes?.size)
        assertTrue(reloaded.state.value.wowheadReagentLookups[6948]?.recipes?.isEmpty() == true)
        assertEquals(2000L, reloaded.state.value.wowheadReagentLookups[6948]?.checkedAtEpochMs)
    }

    @Test
    fun `materialStatusLabel distinguishes Needs AH quote from No crafting recipe`() {
        val stonescaleSpec = GoldCraftSpec(
            finishedItemId = 13423,
            name = "Stonescale Oil",
            profession = "Alchemy",
            requiredSkill = 250,
            reagents = listOf(13422 to 1, 3372 to 1),
            confirmedOutputQuantity = 2
        )
        val unpricedOpp = MakeGoldEngine.evaluateCrafts(
            character = warriorHero(),
            profile = CharacterProfessionProfile("char_war", listOf(CharacterProfessionEntry("Alchemy", 300)), ownedMaterials = mapOf(13422 to 1)),
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            specs = listOf(stonescaleSpec)
        ).first()

        val needsQuote = com.example.ui.screens.MaterialDecision(
            id = 13422,
            name = "Stonescale Eel",
            recipes = listOf(unpricedOpp),
            best = unpricedOpp,
            verdict = com.example.ui.screens.MaterialVerdict.UNKNOWN,
            unpriced = emptyList()
        )
        assertEquals(
            "Stonescale Oil · Needs AH quote",
            com.example.ui.screens.materialStatusLabel(needsQuote, showVerdict = false)
        )

        val noRecipe = com.example.ui.screens.MaterialDecision(
            id = 6948,
            name = "Hearthstone",
            recipes = emptyList(),
            best = null,
            verdict = com.example.ui.screens.MaterialVerdict.UNKNOWN,
            unpriced = emptyList()
        )
        assertEquals(
            "No crafting recipe",
            com.example.ui.screens.materialStatusLabel(noRecipe, showVerdict = false)
        )
    }

    @Test
    fun foreverDropRatesTsvLoadsRealDropDataAndFormatsAllThreeStates() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.assets.open("forever_drop_rates.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.loadForeverDropRatesFromLines(lines)
        }
        assertTrue(MakeGoldEngine.isForeverDropRatesLoaded())

        val farms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val orb = farms.first { it.spec.primaryItemId == 12811 }
        assertTrue("Expected Righteous Orb to resolve crowdsourced Forever drop data", orb.isForeverVerified)
        assertNotNull(orb.dropChancePct)
        assertTrue((orb.dropChancePct ?: 0.0) > 0.0)
        assertTrue((orb.sampleKills ?: 0) > 0)
        assertTrue(MakeGoldEngine.formatDropChanceSummary(orb.dropObservation).contains("kills)"))
        assertTrue(MakeGoldEngine.formatDropRateBadge(orb.dropObservation).endsWith("Forever drop"))

        val earth = farms.first { it.spec.primaryItemId == 7067 }
        assertTrue("Expected Elemental Earth to resolve crowdsourced Forever drop data", earth.isForeverVerified)
        assertTrue((earth.sampleKills ?: 0) > 0)

        val arcaneCrystal = farms.first { it.spec.primaryItemId == 12363 }
        assertEquals(DropRateBasis.CLASSIC_ERA_FALLBACK, arcaneCrystal.dropObservation.basis)
        assertFalse(arcaneCrystal.isForeverVerified)
        assertTrue(MakeGoldEngine.formatDropChanceSummary(arcaneCrystal.dropObservation).endsWith("Classic est."))

        // Verify exact copy for all three formatting states
        val foreverSample = FarmDropObservation(
            farmId = "farm_sample_forever",
            itemId = 12811,
            sourceName = "Crimson Conjuror",
            zone = "Stratholme Live",
            basis = DropRateBasis.FOREVER_OBSERVED,
            dropChancePct = 4.2,
            sampleSize = 1420,
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=12811#dropped-by"
        )
        assertEquals("~4.2% drop (1,420 kills)", MakeGoldEngine.formatDropChanceSummary(foreverSample))
        assertEquals("~4.2% Forever drop", MakeGoldEngine.formatDropRateBadge(foreverSample))

        val classicSample = foreverSample.copy(
            basis = DropRateBasis.CLASSIC_ERA_FALLBACK,
            dropChancePct = 3.5,
            sampleSize = null
        )
        assertEquals("~3.5% Classic est.", MakeGoldEngine.formatDropChanceSummary(classicSample))
        assertEquals("~3.5% Classic est.", MakeGoldEngine.formatDropRateBadge(classicSample))

        val unknownSample = foreverSample.copy(
            basis = DropRateBasis.FOREVER_UNKNOWN,
            dropChancePct = null,
            sampleSize = null
        )
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropChanceSummary(unknownSample))
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropRateBadge(unknownSample))

        // Render Market -> Farmable UI and verify Forever drop badge + attribution footer
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = warriorHero(),
            makeGoldFilter = MakeGoldFilterState(
                segment = MakeGoldSegment.MARKET,
                marketCategory = "Farmable"
            ),
            farmGoldOpportunities = listOf(orb, arcaneCrystal)
        )
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(12811)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("farm_drop_badge_farm_strat_orbs", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey("farm_drop_attribution")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(MakeGoldEngine.DROP_DATA_ATTRIBUTION, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun myMaterials_activeHeroInventoryCard_showsSyndicatorGoldStockAndLinkActions() {
        val hero = warriorHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = mapOf(13463 to 20)
        )
        val snap = SyndicatorCharacterSnapshot(
            characterId = hero.id,
            bagsByItemId = mapOf(13463 to 12),
            bankByItemId = mapOf(13463 to 3),
            mailByItemId = mapOf(13463 to 5),
            moneyCopper = 245_678L,
            syncedAtMs = System.currentTimeMillis() - 60_000L
        )
        val dreamfoilCraft = CraftGoldOpportunity(
            spec = GoldCraftSpec(
                finishedItemId = 13444,
                name = "Major Mana Potion",
                profession = "Alchemy",
                requiredSkill = 275,
                requiresLearnedRecipe = false,
                reagents = listOf(13463 to 2)
            ),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Ready to craft",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "Moderate"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 50_000L,
            grossProceedsCopper = 50_000L,
            ahFeeCopper = 2_500L,
            estimatedNetProceedsCopper = 47_500L,
            fullMaterialCostCopper = 10_000L,
            cashOutlayNowCopper = 0L,
            estimatedEconomicMarginCopper = 37_500L,
            priceBasisLabel = "Current buyout",
            pricingStatusNote = null,
            reagents = listOf(
                CraftReagentBreakdown(13463, "Dreamfoil", 2, 20, 0, 5_000L, 10_000L, 0L, null, "AH", auctionUnit = 5_000L)
            ),
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = System.currentTimeMillis(),
            isStale = false,
            listingCount = 10,
            calculationSummary = "",
            markedGain = 37_500L,
            isRecipeConfirmedKnown = true,
            isScannedUnlearned = false
        )
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = hero,
            activeProfessionProfile = profile,
            activeSyndicatorSnapshot = snap,
            craftGoldOpportunities = listOf(dreamfoilCraft),
            linkedLuaFiles = listOf(
                LinkedLuaFile(uriString = "content://doc/syn", displayName = "Syndicator.lua", detectedKind = "Syndicator")
            ),
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS)
        )
        var pickClicks = 0
        var syncClicks = 0
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {},
                    onPickLinkedLuaFiles = { pickClicks += 1 },
                    onSyncAllLinkedLuaFiles = { syncClicks += 1 }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("active_hero_inventory_card").assertIsDisplayed()
        composeRule.onNodeWithTag("active_hero_syndicator_gold").assertIsDisplayed()
        composeRule.onNodeWithTag("import_recipes_lua_button").performClick()
        composeRule.onNodeWithTag("gold_sync_all_lua_button").performClick()
        assertEquals(1, pickClicks)
        assertEquals(1, syncClicks)

        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_13463")
        composeRule.onNodeWithTag("material_stock_13463", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("20 owned · 12 bags · 3 bank · 5 mail", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun simScreen_displaysPoiseScaleBadgeAndComparisonOrEmptyWeightsNote() {
        val hero = warriorHero()
        val simResult = com.example.domain.SimEngine.simulate(hero, com.example.domain.SimConfig(), emptyMap())
        var useEmptyWeights by mutableStateOf(false)

        val populatedPoise = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = "Fury",
            second = "Protection",
            weightsByScale = mapOf(
                "Fury" to mapOf("Strength" to 2.2, "Agility" to 1.4)
            )
        )
        val emptyWeightsPoise = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = "Fury",
            second = "Protection",
            weightsByScale = emptyMap()
        )

        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        simResult = simResult,
                        activePoiseSnapshot = if (useEmptyWeights) emptyWeightsPoise else populatedPoise
                    ),
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithTag("gear_poise_scale_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_poise_compare_toggle", useUnmergedTree = true).performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gear_poise_comparison_panel", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("gear_poise_weight_row_Strength", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

        // Switch to empty Poise weights table and confirm explicit informational note
        useEmptyWeights = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_poise_empty_weights_note", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settings_manageGuilds_displaysFollowedGuildsAndAddAnotherGuild() {
        val followed = FollowedGuildRecord(
            guildKey = "eu_ironbound-vanguard",
            slug = "ironbound-vanguard",
            name = "Ironbound Vanguard",
            region = WowRegion.EU,
            guildUrl = "https://armory.turtle-wow.org/guild/ironbound-vanguard",
            followedAtEpochMs = 1700000000000L
        )
        var searchedQuery: String? = null
        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = com.example.domain.AppearanceSettings(),
                    activeClass = null,
                    activeCharacterName = "Krom",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    followedGuilds = listOf(followed),
                    activeGuildKey = followed.guildKey,
                    onSearchGuilds = { _, query -> searchedQuery = query }
                )
            }
        }
        composeRule.waitForIdle()

        // Verify Manage Guilds header and followed guild item with active badge
        composeRule.onNodeWithTag("settings_manage_guilds_header", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings_guild_item_ironbound-vanguard", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings_active_guild_badge", useUnmergedTree = true).assertExists()

        // Verify "Add another guild" action
        composeRule.onNodeWithTag("settings_add_another_guild_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_add_another_guild_btn").performClick()
        composeRule.waitForIdle()

        // Verify search input and search button are now revealed
        composeRule.onNodeWithTag("settings_guild_search_input", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_guild_search_btn", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun simScreen_showsWeightsOnlyPoiseBadge_andUnmatchedNoteWhenSyncedWithoutHeroMatch() {
        val hero = warriorHero()
        val simResult = com.example.domain.SimEngine.simulate(hero, com.example.domain.SimConfig(), emptyMap())
        var useUnmatched by mutableStateOf(false)

        val weightsOnlyPoise = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = null,
            second = null,
            weightsByScale = mapOf("Fury" to mapOf("Strength" to 2.2))
        )

        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        simResult = simResult,
                        activePoiseSnapshot = if (useUnmatched) null else weightsOnlyPoise,
                        linkedLuaFiles = listOf(
                            LinkedLuaFile(
                                uriString = "content://doc/poise",
                                displayName = "Poise.lua",
                                detectedKind = "Poise",
                                lastSyncedAtMs = 1_796_600_500_000L
                            )
                        )
                    ),
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithTag("gear_poise_scale_badge", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        useUnmatched = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithTag("gear_poise_unmatched_note", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun poiseWeights_driveGearScore_invalidateUpgradeScanKey_andSurfaceClearlyOnGearTab() {
        val hero = warriorHero()
        val config = com.example.domain.SimConfig(leveling = false, bossLevelDelta = 3)

        // 1. Scale resolution handles normalized/token matches and multi-scale weights-only snapshots,
        // while refusing to cross-apply an unrelated alt scale.
        val tokenScalePoise = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = "Fury Warrior",
            weightsByScale = mapOf(
                "Fury" to mapOf("Strength" to 2.5, "Spirit" to 3.0),
                "Holy" to mapOf("Healing" to 2.0)
            )
        )
        assertEquals("Fury", tokenScalePoise.resolvedPrimaryScaleAndWeights("Fury")?.first)

        val multiScaleNoPrimary = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = null,
            weightsByScale = mapOf(
                "Holy" to mapOf("Healing" to 2.0),
                "Fury" to mapOf("Strength" to 2.4, "Agility" to 1.5)
            )
        )
        assertEquals("Fury", multiScaleNoPrimary.resolvedPrimaryScaleAndWeights("Fury")?.first)

        val mismatchedScalePoise = PoiseProfileSnapshot(
            characterId = hero.id,
            scale = "Fury",
            weightsByScale = mapOf("Holy" to mapOf("Healing" to 2.0))
        )
        assertNull(mismatchedScalePoise.resolvedPrimaryScaleAndWeights("Fury"))

        // 2. Populated Poise weights actually drive GearScore (changing scores & upgrade ranking)
        val defaultScorer = gearScoreFor(hero, config, saved = null, poiseSnapshot = null)
        val poiseScorer = gearScoreFor(hero, config, saved = null, poiseSnapshot = tokenScalePoise)
        val emptyWeightsScorer = gearScoreFor(
            hero,
            config,
            saved = null,
            poiseSnapshot = PoiseProfileSnapshot(characterId = hero.id, scale = "Fury", weightsByScale = emptyMap())
        )
        assertFalse(defaultScorer.isPoiseActive)
        assertTrue(poiseScorer.isPoiseActive)
        assertEquals("Fury", poiseScorer.poiseScaleName)
        assertFalse(emptyWeightsScorer.isPoiseActive)

        val strDeltaDefault = defaultScorer.explainSwap(
            old = CharacterStats(),
            new = CharacterStats(strength = 10.0),
            currentHit = 0.0
        )!!.totalDeltaPoints
        val strDeltaPoise = poiseScorer.explainSwap(
            old = CharacterStats(),
            new = CharacterStats(strength = 10.0),
            currentHit = 0.0
        )!!.totalDeltaPoints
        assertEquals(25.0, strDeltaPoise, 0.001)
        assertTrue("Poise custom Strength weight (2.5) must differ from Maru default ($strDeltaDefault)", kotlin.math.abs(strDeltaPoise - strDeltaDefault) > 0.5)

        // 3. GearSimController.upgradeScanKey invalidates cached scans when Poise weights change
        val controller = GearSimController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            personalStore = InMemoryPersonalStore(),
            upgradeScanner = null,
            upgradeScanRunner = null,
            clockMillis = { 1_796_600_000_000L },
            localState = MutableStateFlow(LocalWorkspaceState()),
            uiStateProvider = { MaruUiState() }
        )
        val keyDefault = controller.upgradeScanKey(hero, config, com.example.domain.CharacterPlayIntent.AUTO, poiseSnapshot = null)
        val keyPoise = controller.upgradeScanKey(hero, config, com.example.domain.CharacterPlayIntent.AUTO, poiseSnapshot = tokenScalePoise)
        assertTrue("Poise weights must invalidate upgradeScanKey", keyDefault != keyPoise)

        // 4. Gear tab surfaces active Poise weights vs Maru default clearly at the top AND in "How gear is scored"
        val simResult = com.example.domain.SimEngine.simulate(hero, config, emptyMap())
        var activeSnapshot by mutableStateOf<PoiseProfileSnapshot?>(tokenScalePoise)
        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        simConfig = config,
                        simResult = simResult,
                        activePoiseSnapshot = activeSnapshot
                    ),
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Active Poise weights visible immediately in the top profile card
        composeRule.onNodeWithTag("gear_scoring_source_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Active weights: Poise (Fury)", substring = true, useUnmergedTree = true).assertIsDisplayed()

        // Scroll to "How gear is scored" and verify subtitle + active footer + comparison panel
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithText("Endgame · Lv 60 · Poise: Fury (Warrior)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Poise active: Fury (Warrior)", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("gear_active_scorer_footer", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Active scorer: Poise weights (Fury)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Switch to scale-tag-only Poise -> clearly tells the user Maru Forever is scoring
        activeSnapshot = PoiseProfileSnapshot(characterId = hero.id, scale = "Fury", weightsByScale = emptyMap())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithText("Active scorer: Maru Forever stat weight model", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_summary_and_caps")
        composeRule.onNodeWithText("Active weights: Maru Forever · Poise tag only (Fury)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Switch to no Poise synced -> shows Maru Forever default
        activeSnapshot = null
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_summary_and_caps")
        composeRule.onNodeWithText("Active weights: Maru Forever default", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun poiseWeightsToggle_switchesBetweenMaruAndPoiseScoring_changesItemScoreAndListsUnmappedKeys() {
        val nowMs = 1_796_620_000_000L
        val hunter = ForeverCharacter(
            id = "char_samsara",
            name = "Samsara Codependent",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.HUNTER,
            spec = "Marksmanship",
            level = 60,
            averageItemLevel = 58,
            sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(agility = 180.0, intellect = 90.0),
            equippedItems = listOf(
                com.example.domain.EquippedSlotItem(
                    slot = com.example.domain.GearSlot.FINGER1,
                    itemId = 11815,
                    name = "Starter Hunter Band",
                    itemLevel = 45,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(agility = 2.0)
                )
            )
        )
        val config = com.example.domain.SimConfig(leveling = false, bossLevelDelta = 3)

        // 1. Repro of 4038.png: PoiseDB.weights is empty and PoiseDB.export only contains
        // a report line ("Hit chance from gear and talents now: 5.00%").
        // Parser keeps it, inspectPoiseWeights marks it unmapped, and scorer stays on Maru default.
        val unmappedOnlyLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Player-1-0001"] = {
                        ["name"] = "Samsara",
                        ["class"] = "HUNTER",
                        ["scale"] = "auto",
                    },
                },
                ["weights"] = {},
                ["export"] = "Hit chance from gear and talents now: 5.00%",
            }
        """.trimIndent()
        val parsedUnmappedOnly = com.example.data.PoiseLuaParser.parse(unmappedOnlyLua)
        val unmappedRec = parsedUnmappedOnly.characterFor(hunter)
        assertNotNull(unmappedRec)
        val unmappedSnapshot = PoiseProfileSnapshot(
            characterId = hunter.id,
            scale = unmappedRec!!.scale,
            second = unmappedRec.second,
            weightsByScale = parsedUnmappedOnly.resolvedWeightsFor(unmappedRec),
            weightsFromExportFallback = parsedUnmappedOnly.weightsFromExportFallback,
            syncedAtMs = nowMs
        )
        val unmappedWeights = unmappedSnapshot.resolvedPrimaryScaleAndWeights("Marksmanship")?.second
        assertNotNull(unmappedWeights)
        val unmappedInspection = com.example.domain.GearScore.inspectPoiseWeights(unmappedWeights!!)
        assertFalse(unmappedInspection.hasUsableWeights)
        assertEquals(listOf("Hit chance from gear and talents now"), unmappedInspection.unmappedKeys)
        val fallbackScorer = gearScoreFor(hunter, config, saved = null, poiseSnapshot = unmappedSnapshot)
        assertFalse(fallbackScorer.isPoiseActive)
        assertEquals(listOf("Hit chance from gear and talents now"), fallbackScorer.poiseUnmappedKeys)

        // 2. Mixed Poise export with both mappable stat weights (including % key) and an unmapped key
        val mixedExportLua = """
            PoiseDB = {
                ["chars"] = {
                    ["Player-1-0001"] = {
                        ["name"] = "Samsara",
                        ["class"] = "HUNTER",
                        ["scale"] = "auto",
                    },
                },
                ["weights"] = {},
                ["export"] = "Agility: 4.00\nCrit%: 25.00\nRanged DPS: 5.00\nHit chance from gear and talents now: 5.00%",
            }
        """.trimIndent()
        val parsedMixed = com.example.data.PoiseLuaParser.parse(mixedExportLua)
        val mixedRec = parsedMixed.characterFor(hunter)
        assertNotNull(mixedRec)
        val hunterPoise = PoiseProfileSnapshot(
            characterId = hunter.id,
            scale = mixedRec!!.scale,
            second = mixedRec.second,
            weightsByScale = parsedMixed.resolvedWeightsFor(mixedRec),
            weightsFromExportFallback = parsedMixed.weightsFromExportFallback,
            syncedAtMs = nowMs
        )
        assertTrue(hunterPoise.weightsFromExportFallback)
        val mixedWeights = hunterPoise.resolvedPrimaryScaleAndWeights("Marksmanship")?.second
        assertNotNull(mixedWeights)
        val mixedInspection = com.example.domain.GearScore.inspectPoiseWeights(mixedWeights!!)
        assertTrue(mixedInspection.hasUsableWeights)
        val mappedStats = mixedInspection.mapped!!.stats
        assertEquals(4.0, mappedStats.agility, 0.001)
        assertEquals(25.0, mappedStats.critPct, 0.001)
        assertEquals(5.0, mappedStats.weaponDps, 0.001)
        assertEquals(listOf("Hit chance from gear and talents now"), mixedInspection.unmappedKeys)

        // 3. Domain item score output changes materially between Maru default and Poise weights
        val candidateRing = com.example.domain.CatalogItem(
            itemId = 17713,
            name = "Blackstone Ring",
            slot = com.example.domain.GearSlot.FINGER1,
            itemLevel = 54,
            requiredLevel = 49,
            rarity = ItemRarity.RARE,
            acquireType = com.example.domain.ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.HUNTER),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(agility = 12.0)
        )
        val defaultScorer = gearScoreFor(hunter, config, saved = null, poiseSnapshot = null)
        val poiseScorer = gearScoreFor(hunter, config, saved = null, poiseSnapshot = hunterPoise)
        assertFalse(defaultScorer.isPoiseActive)
        assertTrue(poiseScorer.isPoiseActive)
        assertEquals("auto", poiseScorer.poiseScaleName)
        assertEquals(listOf("Hit chance from gear and talents now"), poiseScorer.poiseUnmappedKeys)

        val equippedStats = hunter.equippedItems.first().stats
        val maruDelta = defaultScorer.explainSwap(
            old = equippedStats,
            new = candidateRing.stats,
            currentHit = 0.0,
            slot = candidateRing.slot
        )!!.totalDeltaPoints
        val poiseDelta = poiseScorer.explainSwap(
            old = equippedStats,
            new = candidateRing.stats,
            currentHit = 0.0,
            slot = candidateRing.slot
        )!!.totalDeltaPoints
        assertEquals(40.0, poiseDelta, 0.001)
        assertNotEquals(maruDelta, poiseDelta, 0.5)

        val priceCopper = 20_000L // 2g
        val maruPtsPerGoldLabel = "${"%.2f".format(maruDelta / 2.0)} pts / gold"
        val poisePtsPerGoldLabel = "${"%.2f".format(poiseDelta / 2.0)} pts / gold"
        assertEquals("20.00 pts / gold", poisePtsPerGoldLabel)
        assertNotEquals(maruPtsPerGoldLabel, poisePtsPerGoldLabel)

        // 4. Persisted preference & MaruUiState.effectivePoiseSnapshot respect the toggle
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "poise_toggle_pref_test_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        assertTrue(store1.state.value.usePoiseWeights)
        store1.setUsePoiseWeights(false)
        assertFalse(SharedPreferencesPersonalStore(context, prefsName).state.value.usePoiseWeights)

        val stateDisabled = MaruUiState(
            activeCharacter = hunter,
            activePoiseSnapshot = hunterPoise,
            usePoiseWeights = false
        )
        assertNull(stateDisabled.effectivePoiseSnapshot)
        val stateEnabled = stateDisabled.copy(usePoiseWeights = true)
        assertEquals(hunterPoise, stateEnabled.effectivePoiseSnapshot)

        // 5. SimScreen toggle switches active scorer label, updates item card score, and lists unmapped keys
        val ringOffer = com.example.domain.UpgradeCandidateResult(
            item = candidateRing,
            currentItemName = "Starter Hunter Band",
            metricDelta = maruDelta,
            pctGain = 500.0,
            metricUnit = "pts",
            longevityLabel = "Agility +10",
            ahPriceCopper = priceCopper,
            copperPerDps = null
        )
        val ringMarket = mapOf(
            candidateRing.itemId to verifiedQuote(
                itemId = candidateRing.itemId,
                name = candidateRing.name,
                unitBuyoutCopper = priceCopper,
                quantity = 3,
                region = hunter.region,
                ruleset = hunter.ruleset,
                observedAtMs = nowMs,
                category = "Armor",
                rarity = candidateRing.rarity
            )
        )
        val scan = com.example.data.UpgradeScanResult(
            observed = nowMs,
            scored = 1,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(ringOffer),
            refreshFailed = false,
            allRankedOffers = listOf(ringOffer),
            unverifiedOffers = emptyList(),
            profileLabel = "Marksmanship · Ranged"
        )
        val simResult = com.example.domain.SimEngine.simulate(hunter, config, ringMarket)
        var usePoiseWeights by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hunter,
                        simConfig = config,
                        simResult = simResult,
                        activePoiseSnapshot = hunterPoise,
                        usePoiseWeights = usePoiseWeights,
                        ahUpgradeScan = scan,
                        marketItems = ringMarket
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    onSetUsePoiseWeights = { enabled -> usePoiseWeights = enabled }
                )
            }
        }
        composeRule.waitForIdle()

        // Initially OFF -> Maru default scoring + Maru pts / gold on the AH upgrade card
        composeRule.onNodeWithText("Active weights: Maru Forever · Poise off (auto)", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("ah_${candidateRing.itemId}")
        composeRule.onNodeWithText(maruPtsPerGoldLabel, useUnmergedTree = true).assertIsDisplayed()

        // Scroll to HOW GEAR IS SCORED -> shows Maru active scorer, switch, and unmapped Poise key
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithText("Active scorer: Maru Forever stat weight model", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("gear_poise_unmapped_keys_note", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "Unmapped Poise keys: Hit chance from gear and talents now",
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Toggle "Use Poise weights" ON -> Poise drives active scorer label AND item score
        composeRule.onNodeWithTag("gear_use_poise_weights_switch", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertTrue(usePoiseWeights)
        composeRule.onNodeWithText("Active scorer: Poise weights (auto)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Poise active: auto (Hunter)", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText(
            "Unmapped Poise keys: Hit chance from gear and talents now",
            useUnmergedTree = true
        ).performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_summary_and_caps")
        composeRule.onNodeWithText("Active weights: Poise (auto)", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("ah_${candidateRing.itemId}")
        composeRule.onNodeWithText(poisePtsPerGoldLabel, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Toggle back OFF -> reverts cleanly to Maru default scorer and item score
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithTag("gear_use_poise_weights_switch", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertFalse(usePoiseWeights)
        composeRule.onNodeWithText("Active scorer: Maru Forever stat weight model", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("ah_${candidateRing.itemId}")
        composeRule.onNodeWithText(maruPtsPerGoldLabel, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun poiseExportStatWeightsFallback_populatesScaleWeights_enablesToggle_andRecordsUnmappedKeys() {
        val nowMs = 1_796_630_000_000L
        val drugShaman = ForeverCharacter(
            id = "char_drug",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 60,
            averageItemLevel = 58,
            sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(strength = 140.0, agility = 95.0, intellect = 110.0)
        )
        val samsaraHunter = ForeverCharacter(
            id = "char_samsara_export",
            name = "Samsara Codependent",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.HUNTER,
            spec = "Marksmanship",
            level = 60,
            averageItemLevel = 58,
            sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(agility = 180.0)
        )
        val enhancementExportLine = "Enhancement stat weights: Strength 1, Agility 0.6, Stamina 0.15, " +
            "Intellect 0.85, Spirit 0.1, Attack power 0.5, Hit % 10, Crit % 9.2, Expertise % 9.2, " +
            "Weapon skill 2.3, Haste % 6.1, Main-hand DPS 4.6, Main-hand hit damage 0.55, " +
            "Spell damage 0.35, Mana per 5 sec 0.3, Armor 0.01"

        // 1. PoiseDB with empty weights = {} and real space-separated export line
        val luaEmptyWeights = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "auto",
                    },
                    ["Samsara"] = {
                        ["name"] = "Samsara",
                        ["class"] = "HUNTER",
                        ["scale"] = "auto",
                    },
                },
                ["weights"] = {},
                ["export"] = "Hit chance from gear and talents now: 5.00%\n$enhancementExportLine",
            }
        """.trimIndent()
        val parsed = com.example.data.PoiseLuaParser.parse(luaEmptyWeights)
        assertTrue(parsed.weightsByScale.isEmpty())
        assertTrue(parsed.weightsFromExportFallback)

        val drugRec = parsed.characterFor(drugShaman, totalKnownCharacters = 2)
        assertNotNull(drugRec)
        assertTrue(parsed.isExportFallbackFor(drugRec))

        val drugSnapshot = PoiseProfileSnapshot(
            characterId = drugShaman.id,
            scale = drugRec!!.scale,
            second = drugRec.second,
            weightsByScale = parsed.resolvedWeightsFor(drugRec),
            weightsFromExportFallback = parsed.isExportFallbackFor(drugRec),
            syncedAtMs = nowMs
        )
        val resolved = drugSnapshot.resolvedPrimaryScaleAndWeights("Enhancement")
        assertNotNull("scale='auto' must resolve Enhancement weights parsed from PoiseDB.export", resolved)
        assertEquals("Enhancement", resolved!!.first)
        assertEquals(16, resolved.second.size)
        assertEquals(1.0, resolved.second["Strength"] ?: 0.0, 0.001)
        assertEquals(4.6, resolved.second["Main-hand DPS"] ?: 0.0, 0.001)
        assertEquals(0.3, resolved.second["Mana per 5 sec"] ?: 0.0, 0.001)
        assertEquals(9.2, resolved.second["Expertise %"] ?: 0.0, 0.001)
        assertEquals(2.3, resolved.second["Weapon skill"] ?: 0.0, 0.001)
        assertEquals(0.55, resolved.second["Main-hand hit damage"] ?: 0.0, 0.001)

        // All 13 supported stats map cleanly; remaining 3 are surfaced as unmapped keys
        val inspection = com.example.domain.GearScore.inspectPoiseWeights(resolved.second)
        assertTrue(inspection.hasUsableWeights)
        val mapped = inspection.mapped!!.stats
        assertEquals(1.0, mapped.strength, 0.001)
        assertEquals(0.6, mapped.agility, 0.001)
        assertEquals(0.15, mapped.stamina, 0.001)
        assertEquals(0.85, mapped.intellect, 0.001)
        assertEquals(0.1, mapped.spirit, 0.001)
        assertEquals(0.5, mapped.attackPower, 0.001)
        assertEquals(10.0, mapped.hitPct, 0.001)
        assertEquals(9.2, mapped.critPct, 0.001)
        assertEquals(6.1, mapped.hastePct, 0.001)
        assertEquals(4.6, mapped.weaponDps, 0.001)
        assertEquals(0.35, mapped.spellPower, 0.001)
        assertEquals(0.3, mapped.mp5, 0.001)
        assertEquals(0.01, mapped.armor, 0.001)
        assertEquals(
            listOf("Expertise %", "Weapon skill", "Main-hand hit damage"),
            inspection.unmappedKeys
        )

        // Cross-class isolation: Hunter does not receive Shaman Enhancement weights
        val samsaraRec = parsed.characterFor(samsaraHunter, totalKnownCharacters = 2)
        assertNotNull(samsaraRec)
        assertTrue(parsed.resolvedWeightsFor(samsaraRec).isEmpty())

        // 2. Fallback also fills missing active scale when PoiseDB.weights only has another scale
        val luaMissingScale = """
            PoiseDB = {
                ["chars"] = {
                    ["Drug"] = {
                        ["name"] = "Drug",
                        ["class"] = "SHAMAN",
                        ["scale"] = "Enhancement",
                    },
                },
                ["weights"] = {
                    ["Holy"] = { ["Healing"] = 2.0 },
                },
                ["export"] = "$enhancementExportLine",
            }
        """.trimIndent()
        val parsedPartial = com.example.data.PoiseLuaParser.parse(luaMissingScale)
        assertEquals(2.0, parsedPartial.resolvedWeightsByScale()["Holy"]?.get("Healing") ?: 0.0, 0.001)
        assertEquals(4.6, parsedPartial.resolvedWeightsByScale()["Enhancement"]?.get("Main-hand DPS") ?: 0.0, 0.001)
        assertTrue(parsedPartial.isExportFallbackFor(parsedPartial.characterFor(drugShaman)))

        // 3. SimScreen enables "Use Poise weights", populates weights, and lists unmapped keys
        val config = com.example.domain.SimConfig(leveling = false, bossLevelDelta = 3)
        val simResult = com.example.domain.SimEngine.simulate(drugShaman, config, emptyMap())
        var usePoiseWeights by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = drugShaman,
                        simConfig = config,
                        simResult = simResult,
                        activePoiseSnapshot = drugSnapshot,
                        usePoiseWeights = usePoiseWeights
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    onSetUsePoiseWeights = { enabled -> usePoiseWeights = enabled }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("gear_score_weights")
        composeRule.onNodeWithTag("gear_use_poise_weights_switch", useUnmergedTree = true)
            .performScrollTo()
            .assertIsEnabled()
        composeRule.onNodeWithText(
            "Unmapped Poise keys: Expertise %, Weapon skill, Main-hand hit damage",
            useUnmergedTree = true
        ).performScrollTo().assertIsDisplayed()

        // Enable Poise weights -> active scorer switches to Enhancement and comparison panel populates
        composeRule.onNodeWithTag("gear_use_poise_weights_switch", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        assertTrue(usePoiseWeights)
        composeRule.onNodeWithText("Active scorer: Poise weights (Enhancement)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Poise active: Enhancement (Shaman)", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        composeRule.onNodeWithTag("gear_poise_compare_toggle", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Main-hand DPS", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Expertise % (unmapped)", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}





