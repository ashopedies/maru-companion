package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.CraftSelfUseVerdict
import com.example.domain.DealScore
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.HearthItemCatalogIndex
import com.example.ui.components.resolveCraftRecipeEffectText
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.formatCompactCraftMathLines
import com.example.ui.screens.formatCompactDemandBadgeLabel
import com.example.ui.screens.formatCraftFooterNote
import com.example.ui.screens.formatCraftSourceAndAgeLine
import com.example.ui.theme.MaruTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class CraftSelfUseAndEffectDetailsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        ItemDisplayResolver.clearDynamicCachesForTest()
        File(context.filesDir, "forever-upgrade-items.db").delete()
    }

    @After
    fun tearDown() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        File(context.filesDir, "forever-upgrade-items.db").delete()
    }

    private fun testHero(): ForeverCharacter = ForeverCharacter(
        id = "craft-selfuse-hero",
        name = "Vaelith",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Holy",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT
    )

    private fun sampleCraftOpp(
        itemId: Int,
        name: String,
        profession: String = "Alchemy",
        requiredSkill: Int = 295,
        outputQty: Int? = 1,
        finishedUnitBuyoutCopper: Long?,
        fullMaterialCostCopper: Long?,
        cashOutlayNowCopper: Long? = fullMaterialCostCopper,
        estimatedEconomicMarginCopper: Long? = null,
        reagents: List<CraftReagentBreakdown> = listOf(
            CraftReagentBreakdown(
                itemId = 13463,
                itemName = "Dreamfoil",
                requiredQty = 3,
                ownedQty = 0,
                toBuyQty = 3,
                unitBuyoutCopper = 3_000L,
                fullOpportunityCostCopper = 9_000L,
                cashOutlayCopper = 9_000L
            )
        )
    ): CraftGoldOpportunity {
        val gross = if (finishedUnitBuyoutCopper != null && outputQty != null) finishedUnitBuyoutCopper * outputQty else null
        val ahFee = gross?.let { (it * 5L) / 100L }
        val net = if (gross != null && ahFee != null) gross - ahFee else null
        val margin = estimatedEconomicMarginCopper ?: if (net != null && fullMaterialCostCopper != null) {
            net - fullMaterialCostCopper
        } else null
        return CraftGoldOpportunity(
            spec = GoldCraftSpec(
                finishedItemId = itemId,
                name = name,
                profession = profession,
                requiredSkill = requiredSkill,
                requiresLearnedRecipe = true,
                reagents = reagents.map { it.itemId to it.requiredQty },
                confirmedOutputQuantity = outputQty
            ),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Learned recipe & skill $requiredSkill+",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "14 AH listings observed"),
            outputPerBatch = outputQty,
            finishedUnitBuyoutCopper = finishedUnitBuyoutCopper,
            grossProceedsCopper = gross,
            ahFeeCopper = ahFee,
            estimatedNetProceedsCopper = net,
            fullMaterialCostCopper = fullMaterialCostCopper,
            cashOutlayNowCopper = cashOutlayNowCopper,
            estimatedEconomicMarginCopper = margin,
            priceBasisLabel = "Current AH asking price",
            pricingStatusNote = null,
            reagents = reagents,
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            isStale = false,
            listingCount = 14,
            calculationSummary = "Batch math",
            isRecipeConfirmedKnown = true
        )
    }

    @Test
    fun summarizeSelfUse_distinguishesAhCutSavings_fromBuyingFinishedAndMissingQuotes() {
        // Selling loses 1s after 5% AH cut (95s net - 96s mats = -1s),
        // yet keeping for self-use saves 4s vs buying on AH (100s - 96s = +4s)!
        val saveByKeeping = sampleCraftOpp(
            itemId = 13444,
            name = "Major Mana Potion",
            outputQty = 1,
            finishedUnitBuyoutCopper = 10_000L,
            fullMaterialCostCopper = 9_600L,
            cashOutlayNowCopper = 4_000L,
            estimatedEconomicMarginCopper = -100L
        )
        val selfUseSave = MakeGoldEngine.summarizeSelfUse(saveByKeeping)
        assertEquals(CraftSelfUseVerdict.CRAFT_CHEAPER, selfUseSave.verdict)
        assertEquals(400L, selfUseSave.savingsPerBatchCopper)
        assertTrue(selfUseSave.headline.contains("4s"))
        assertTrue(selfUseSave.detail.contains("5% AH cut"))
        assertTrue(selfUseSave.cashOutlayLine?.contains("40s") == true)

        // Multi-yield craft where buying on AH is cheaper than reagent value
        val buyFinished = sampleCraftOpp(
            itemId = 18641,
            name = "Dense Dynamite",
            profession = "Engineering",
            requiredSkill = 250,
            outputQty = 2,
            finishedUnitBuyoutCopper = 3_500L,
            fullMaterialCostCopper = 8_000L
        )
        val selfUseBuy = MakeGoldEngine.summarizeSelfUse(buyFinished)
        assertEquals(CraftSelfUseVerdict.BUY_AH_CHEAPER, selfUseBuy.verdict)
        assertEquals(-1_000L, selfUseBuy.savingsPerBatchCopper)
        assertEquals(4_000L, selfUseBuy.craftCostPerUnitCopper)
        assertEquals(3_500L, selfUseBuy.ahBuyPerUnitCopper)
        assertNull(selfUseBuy.cashOutlayLine)

        // Missing AH quote on finished product still surfaces per-unit reagent cost honestly
        val missingOutputQuote = sampleCraftOpp(
            itemId = 7068,
            name = "Transmute: Elemental Fire",
            outputQty = 3,
            finishedUnitBuyoutCopper = null,
            fullMaterialCostCopper = 6_000L
        )
        val selfUseMissing = MakeGoldEngine.summarizeSelfUse(missingOutputQuote)
        assertEquals(CraftSelfUseVerdict.MISSING_QUOTE, selfUseMissing.verdict)
        assertEquals(2_000L, selfUseMissing.craftCostPerUnitCopper)
        assertNull(selfUseMissing.ahBuyPerUnitCopper)
    }

    @Test
    fun warmFromUpgradeDb_readsConsumableEffectsAndRequirementsWithoutInventingMechanics() {
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY,
                    name TEXT,
                    quality INTEGER,
                    item_level INTEGER,
                    required_level INTEGER,
                    item_class TEXT,
                    subclass TEXT,
                    bonding TEXT,
                    effects TEXT,
                    other_stats TEXT,
                    item_set TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, bonding, effects)
                VALUES (13444, 'Major Mana Potion', 1, 55, 49, 'Consumable', 'Potion', 'Does not bind', 'Use: Restores 1350 to 2250 mana.')
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, effects)
                VALUES (13454, 'Greater Arcane Elixir', 1, 57, 47, 'Consumable', 'Elixir', '')
                """.trimIndent()
            )
        }

        ItemDisplayResolver.warmFromUpgradeDb(context)

        val potionFacts = HearthItemCatalogIndex.resolveBaseItemFacts(itemId = 13444, fallbackName = "Major Mana Potion")
        assertEquals(49, potionFacts.requiredLevel)
        assertEquals(listOf("Use: Restores 1350 to 2250 mana."), potionFacts.effectLines)
        assertEquals("Does not bind", potionFacts.bondingLabel)

        val elixirFacts = HearthItemCatalogIndex.resolveBaseItemFacts(itemId = 13454, fallbackName = "Greater Arcane Elixir")
        assertEquals(47, elixirFacts.requiredLevel)
        assertTrue(
            "Must never invent effect lines when DB effects are blank",
            elixirFacts.effectLines.isEmpty()
        )
    }

    @Test
    fun craftCard_expandAndItemSheet_showDbEffectsAndSelfUseSummary() {
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY,
                    name TEXT,
                    quality INTEGER,
                    item_level INTEGER,
                    required_level INTEGER,
                    item_class TEXT,
                    subclass TEXT,
                    effects TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, effects)
                VALUES (13444, 'Major Mana Potion', 1, 55, 49, 'Consumable', 'Potion', 'Use: Restores 1350 to 2250 mana.')
                """.trimIndent()
            )
        }
        ItemDisplayResolver.warmFromUpgradeDb(context)

        val hero = testHero()
        val opp = sampleCraftOpp(
            itemId = 13444,
            name = "Major Mana Potion",
            outputQty = 1,
            finishedUnitBuyoutCopper = 26_500L,
            fullMaterialCostCopper = 18_000L,
            cashOutlayNowCopper = 9_000L
        )
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        activeProfessionProfile = CharacterProfessionProfile(
                            characterId = hero.id,
                            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                            knownRecipeIds = setOf(13444)
                        ),
                        marketItems = mapOf(
                            13444 to MarketItemSnapshot(
                                itemId = 13444,
                                name = "Major Mana Potion",
                                category = "Consumables",
                                rarity = ItemRarity.COMMON,
                                minBuyoutCopper = 26_500L,
                                marketAvg7dCopper = 26_500L,
                                quantity = 14,
                                volatilityPct = 8.0,
                                pctVsAvg = 0.0,
                                dealScore = DealScore.FAIR,
                                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                                observedRegion = WowRegion.EU,
                                observedRuleset = WowRuleset.Normal,
                                observedAtEpochMs = 1_796_560_000_000L,
                                sourceLabel = "AHledger"
                            )
                        ),
                        marketLastSyncedMs = 1_796_560_000_000L,
                        makeGoldFilter = filterState,
                        craftGoldOpportunities = listOf(opp)
                    ),
                    listState = LazyListState(),
                    onUpdateFilter = { transform -> filterState = transform(filterState) },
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

        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(13444)
        composeRule.waitForIdle()

        // Collapsed craft rows remain compact without inline self-use detail
        composeRule.onAllNodesWithTag("craft_self_use_panel_13444", useUnmergedTree = true).let {
            assertEquals(0, it.fetchSemanticsNodes().size)
        }

        // Tapping the craft card expands to show DB effect text, level requirement, and self-use savings
        composeRule.onNodeWithTag("craft_card_13444").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("craft_self_use_panel_13444", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("craft_effect_lines_13444", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("Restores 1350 to 2250 mana", substring = true) and
                hasAnyAncestor(hasTestTag("craft_self_use_panel_13444")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Requires Lv 49", substring = true) and
                hasAnyAncestor(hasTestTag("craft_self_use_panel_13444")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("craft_self_use_verdict_13444", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Crafting saves", substring = true)

        // Opening the Item sheet also surfaces DB effects in Base item facts and self-use in Recipe context
        composeRule.onNodeWithTag("craft_open_sheet_btn_13444").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("maru_offline_item_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_effect_lines", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_self_use_13444", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Crafting saves", substring = true)
        composeRule.onNodeWithTag("item_sheet_recipe_math_13444", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun craftCard_andItemSheet_showHonestFallbackWhenOfflineDbHasNoEffectText() {
        val hero = testHero()
        val opp = sampleCraftOpp(
            itemId = 13458,
            name = "Greater Nature Protection Potion",
            requiredSkill = 290,
            outputQty = 1,
            finishedUnitBuyoutCopper = 15_000L,
            fullMaterialCostCopper = 22_000L
        )
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        activeProfessionProfile = CharacterProfessionProfile(
                            characterId = hero.id,
                            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                            knownRecipeIds = setOf(13458)
                        ),
                        marketItems = mapOf(
                            13458 to MarketItemSnapshot(
                                itemId = 13458,
                                name = "Greater Nature Protection Potion",
                                category = "Consumables",
                                rarity = ItemRarity.COMMON,
                                minBuyoutCopper = 15_000L,
                                marketAvg7dCopper = 15_000L,
                                quantity = 14,
                                volatilityPct = 8.0,
                                pctVsAvg = 0.0,
                                dealScore = DealScore.FAIR,
                                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                                observedRegion = WowRegion.EU,
                                observedRuleset = WowRuleset.Normal,
                                observedAtEpochMs = 1_796_560_000_000L,
                                sourceLabel = "AHledger"
                            )
                        ),
                        marketLastSyncedMs = 1_796_560_000_000L,
                        makeGoldFilter = filterState,
                        craftGoldOpportunities = listOf(opp)
                    ),
                    listState = LazyListState(),
                    onUpdateFilter = { transform -> filterState = transform(filterState) },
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

        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(13458)
        composeRule.onNodeWithTag("craft_card_13458").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("craft_effect_fallback_13458", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("offline catalog", substring = true)
        composeRule.onNodeWithTag("craft_self_use_verdict_13458", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Buying on AH is", substring = true)

        composeRule.onNodeWithTag("craft_item_sheet_13458").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_sheet_effect_fallback", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("no stats or mechanics guessed", substring = true)
        composeRule.onNodeWithTag("item_sheet_self_use_13458", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Buying on AH is", substring = true)
    }

    @Test
    fun compactCraftingFormatters_mergeDemandCollapseMathAndDeduplicateSourceAndFooter() {
        val nowMs = 1_796_563_600_000L
        val oneHourAgo = nowMs - 3_600_000L
        val arcaniteBar = sampleCraftOpp(
            itemId = 12360,
            name = "Arcanite Bar",
            requiredSkill = 300,
            outputQty = 1,
            finishedUnitBuyoutCopper = 237_000L,
            fullMaterialCostCopper = 115_800L,
            cashOutlayNowCopper = 115_800L
        ).copy(
            demand = DemandAssessment(
                DemandStatus.DEMAND_UNKNOWN,
                "Demand unknown (450 listed; listings alone do not prove sales)."
            ),
            listingCount = 450,
            priceBasisLabel = "Asking-price estimate (5% AH fee)",
            depositCautionNote = "AH listing deposit not included (unsold relists add cost).",
            sourceLabel = "AHledger · EU Normal · Horde · scanned 17.12.2026 19:38:29",
            observedAtEpochMs = oneHourAgo
        )

        assertEquals(
            "Demand unknown · 450 listed",
            formatCompactDemandBadgeLabel(arcaniteBar.demand, arcaniteBar.listingCount)
        )

        val equalOutlayLines = formatCompactCraftMathLines(arcaniteBar)
        assertEquals(2, equalOutlayLines.size)
        assertTrue(equalOutlayLines[0].contains("23g 70s"))
        assertTrue(equalOutlayLines[0].contains("5% fee"))
        assertTrue(equalOutlayLines[0].contains("22g 51s net"))
        assertTrue(equalOutlayLines[1].contains("Material value 11g 58s"))
        assertTrue(equalOutlayLines[1].contains("Margin +"))
        assertFalse("Must omit cash-needed outlay when equal to full material value", equalOutlayLines[1].contains("(cash needed "))

        val partialOwnedLines = formatCompactCraftMathLines(arcaniteBar.copy(cashOutlayNowCopper = 50_000L))
        assertEquals(2, partialOwnedLines.size)
        assertTrue(partialOwnedLines[1].contains("(cash needed 5g)"))

        assertEquals(
            "Asking-price estimate (5% AH fee) · AH deposit not included.",
            formatCraftFooterNote(arcaniteBar.priceBasisLabel, arcaniteBar.depositCautionNote)
        )

        assertEquals(
            "AHledger · EU Normal · Horde · 1h ago",
            formatCraftSourceAndAgeLine(arcaniteBar, nowMs)
        )
    }

    @Test
    fun expandedCraftCard_eliminatesDuplicateDisclaimersAndPreservesActions() {
        val hero = testHero()
        val opp = sampleCraftOpp(
            itemId = 12360,
            name = "Arcanite Bar",
            requiredSkill = 300,
            outputQty = 1,
            finishedUnitBuyoutCopper = 237_000L,
            fullMaterialCostCopper = 115_800L,
            cashOutlayNowCopper = 115_800L,
            reagents = listOf(
                CraftReagentBreakdown(
                    itemId = 12359,
                    itemName = "Thorium Bar",
                    requiredQty = 1,
                    ownedQty = 0,
                    toBuyQty = 1,
                    unitBuyoutCopper = 2_055L,
                    fullOpportunityCostCopper = 2_055L,
                    cashOutlayCopper = 2_055L
                ),
                CraftReagentBreakdown(
                    itemId = 12363,
                    itemName = "Arcane Crystal",
                    requiredQty = 1,
                    ownedQty = 0,
                    toBuyQty = 1,
                    unitBuyoutCopper = 113_745L,
                    fullOpportunityCostCopper = 113_745L,
                    cashOutlayCopper = 113_745L
                )
            )
        ).copy(
            demand = DemandAssessment(
                DemandStatus.DEMAND_UNKNOWN,
                "Demand unknown (450 listed; listings alone do not prove sales)."
            ),
            listingCount = 450,
            priceBasisLabel = "Asking-price estimate (5% AH fee)",
            depositCautionNote = "AH listing deposit not included (unsold relists add cost).",
            sourceLabel = "AHledger · EU Normal · Horde · scanned 17.12.2026 19:38:29",
            observedAtEpochMs = System.currentTimeMillis() - 3_900_000L
        )
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))
        var inspectedReagentId: Int? = null
        var undoCalled = false

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        activeProfessionProfile = CharacterProfessionProfile(
                            characterId = hero.id,
                            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                            knownRecipeIds = setOf(12360)
                        ),
                        makeGoldFilter = filterState,
                        craftGoldOpportunities = listOf(opp)
                    ),
                    listState = LazyListState(),
                    onUpdateFilter = { transform -> filterState = transform(filterState) },
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {},
                    onInspectMarketItem = { inspectedReagentId = it },
                    onToggleKnownRecipe = { _, _, known -> if (!known) undoCalled = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(12360)
        composeRule.onNodeWithTag("craft_card_12360").performClick()
        composeRule.waitForIdle()

        // Demand merged into badge; verbose Demand: line removed
        composeRule.onNodeWithTag("craft_demand_badge_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("Demand unknown · 450 listed") and
                hasAnyAncestor(hasTestTag("craft_demand_badge_12360")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText("listings alone do not prove sales", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

        // Self-use panel intact
        composeRule.onNodeWithTag("craft_self_use_panel_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Reagent tap-to-inspect intact
        composeRule.onNodeWithTag("craft_reagent_tap_12359", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        assertEquals(12359, inspectedReagentId)

        // Secondary calculation details start collapsed, then expand on tap
        composeRule.onAllNodesWithTag("craft_batch_math_12360", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("craft_calc_details_toggle_12360", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Compact batch math omits Buy unmarked inputs
        composeRule.onNodeWithTag("craft_batch_math_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onAllNodesWithText("Buy unmarked inputs", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

        // Single footer disclaimer only (no duplicates)
        composeRule.onAllNodesWithText("Asking-price estimate (5% AH fee)", substring = true, useUnmergedTree = true)
            .assertCountEquals(1)
        composeRule.onNodeWithTag("craft_deposit_caution_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("AH deposit not included", substring = true)

        // Deduplicated source/age line
        composeRule.onNodeWithTag("craft_source_age_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("AHledger · EU Normal · Horde · 1h ago", substring = true)
        composeRule.onAllNodesWithText("scanned 17.12.2026", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

        // Known by / Undo intact
        composeRule.onNodeWithTag("known_by_label_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("undo_known_recipe_btn_12360", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        assertTrue(undoCalled)
    }

    @Test
    fun craftAndMaterialDetailSheet_shareDbEffectTextForWildvinePotion() {
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        val wildvineEffect = "Use: Restores 1 to 1500 health and 1 to 1500 mana."
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY,
                    name TEXT,
                    quality INTEGER,
                    item_level INTEGER,
                    required_level INTEGER,
                    item_class TEXT,
                    subclass TEXT,
                    effects TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, effects)
                VALUES (9144, 'Wildvine Potion', 1, 45, 35, 'Consumable', 'Potion', '$wildvineEffect')
                """.trimIndent()
            )
        }
        ItemDisplayResolver.warmFromUpgradeDb(context)

        val hero = testHero()
        val wildvineOpp = sampleCraftOpp(
            itemId = 9144,
            name = "Wildvine Potion",
            profession = "Alchemy",
            requiredSkill = 225,
            outputQty = 1,
            finishedUnitBuyoutCopper = 12_000L,
            fullMaterialCostCopper = 9_500L,
            cashOutlayNowCopper = 2_500L,
            reagents = listOf(
                CraftReagentBreakdown(
                    itemId = 8153,
                    itemName = "Wildvine",
                    requiredQty = 1,
                    ownedQty = 4,
                    toBuyQty = 0,
                    unitBuyoutCopper = 7_000L,
                    fullOpportunityCostCopper = 7_000L,
                    cashOutlayCopper = 0L
                ),
                CraftReagentBreakdown(
                    itemId = 8831,
                    itemName = "Purple Lotus",
                    requiredQty = 1,
                    ownedQty = 0,
                    toBuyQty = 1,
                    unitBuyoutCopper = 2_000L,
                    fullOpportunityCostCopper = 2_000L,
                    cashOutlayCopper = 2_000L
                ),
                CraftReagentBreakdown(
                    itemId = 8925,
                    itemName = "Crystal Vial",
                    requiredQty = 1,
                    ownedQty = 0,
                    toBuyQty = 1,
                    unitBuyoutCopper = 500L,
                    fullOpportunityCostCopper = 500L,
                    cashOutlayCopper = 500L
                )
            )
        ).copy(markedGain = 1_900L)

        // Wildvine Potion is not in static ConsumableEffectCatalog, so parity comes from the shared DB lookup
        assertNull(wildvineOpp.effectSummary)
        assertEquals(wildvineEffect, resolveCraftRecipeEffectText(wildvineOpp))

        fun quote(id: Int, name: String, category: String, buyout: Long) = MarketItemSnapshot(
            itemId = id,
            name = name,
            category = category,
            rarity = ItemRarity.COMMON,
            minBuyoutCopper = buyout,
            marketAvg7dCopper = buyout,
            quantity = 12,
            volatilityPct = 5.0,
            pctVsAvg = 0.0,
            dealScore = DealScore.FAIR,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            sourceLabel = "AHledger"
        )

        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        activeProfessionProfile = CharacterProfessionProfile(
                            characterId = hero.id,
                            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                            knownRecipeIds = setOf(9144),
                            ownedMaterials = mapOf(8153 to 4)
                        ),
                        marketItems = mapOf(
                            8153 to quote(8153, "Wildvine", "Trade Goods", 7_000L),
                            8831 to quote(8831, "Purple Lotus", "Trade Goods", 2_000L),
                            8925 to quote(8925, "Crystal Vial", "Trade Goods", 500L),
                            9144 to quote(9144, "Wildvine Potion", "Consumables", 12_000L)
                        ),
                        marketLastSyncedMs = 1_796_560_000_000L,
                        makeGoldFilter = filterState,
                        craftGoldOpportunities = listOf(wildvineOpp)
                    ),
                    listState = LazyListState(),
                    onUpdateFilter = { transform -> filterState = transform(filterState) },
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

        // 1. Craft tab displays the offline DB effect text for Wildvine Potion
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(9144)
        composeRule.onNodeWithTag("craft_card_9144").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("craft_effect_lines_9144", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText(wildvineEffect, substring = true) and
                hasAnyAncestor(hasTestTag("craft_effect_lines_9144")),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // 2. Materials detail sheet displays the exact same effect text under Wildvine Potion / Alchemy 225
        composeRule.runOnIdle {
            filterState = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("material_row_8153"))
        composeRule.onNodeWithTag("material_row_8153").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("maru_offline_item_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_recipe_effect_9144", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains(wildvineEffect, substring = true)

        val skillLineBottom = composeRule.onNode(
            hasText("Alchemy 225 · Yields 1x/batch", substring = true) and
                hasAnyAncestor(hasTestTag("item_sheet_recipe_context")),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot.bottom
        val effectBounds = composeRule.onNodeWithTag("item_sheet_recipe_effect_9144", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val profitTop = composeRule.onNode(
            hasText("Craft vs selling marked inputs:", substring = true) and
                hasAnyAncestor(hasTestTag("item_sheet_recipe_context")),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot.top

        assertTrue(
            "Expected effect text (top=${effectBounds.top}) directly below skill line (bottom=$skillLineBottom)",
            effectBounds.top >= skillLineBottom
        )
        assertTrue(
            "Expected effect text (bottom=${effectBounds.bottom}) above crafting math (top=$profitTop)",
            effectBounds.bottom <= profitTop
        )

        composeRule.onNodeWithTag("item_sheet_open_craft_9144", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_find_farm_button", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
