package com.example

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DealScore
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.OpportunityReadiness
import com.example.domain.WatchSourceKind
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.BaseItemFacts
import com.example.ui.components.EquippedInstanceFacts
import com.example.ui.components.ItemMarketQuoteFacts
import com.example.ui.components.ItemRecipeContext
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.components.filterNonRedundantAcquisitionSource
import com.example.ui.components.formatMarketQuoteSubtitle
import com.example.ui.components.normalizeTooltipDurationGrammar
import com.example.ui.components.partitionSourceSummary
import com.example.ui.components.shouldShowMissingUseEffectWarning
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.formatCostVsProceedsSummary
import com.example.ui.screens.formatCraftStockSummary
import com.example.ui.screens.formatVendorReagentsNote
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h900dp-xxhdpi")
class GoldSheetAndCraftPolishTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testHero() = ForeverCharacter(
        id = "gold-polish-hero",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Holy",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        baseStats = CharacterStats(),
        equippedItems = emptyList()
    )

    private fun elixirOpp(
        ownedKhadgar: Int = 1,
        ownedBlindweed: Int = 1,
        ownedVial: Int = 1,
        presenceOnlyBlindweed: Boolean = false,
        thinSupply: String? = null,
        isStale: Boolean = false,
        usesCachedFallback: Boolean = false,
        cachedLabel: String? = null,
        missingPrice: Boolean = false
    ): CraftGoldOpportunity {
        val khadgarToBuy = (1 - ownedKhadgar).coerceAtLeast(0)
        val blindweedToBuy = (1 - ownedBlindweed).coerceAtLeast(0)
        val vialToBuy = (1 - ownedVial).coerceAtLeast(0)
        val khadgarPrice = 1_500L
        val blindweedPrice = 1_200L
        val vialPrice = 236L
        val fullMat = if (missingPrice) null else khadgarPrice + blindweedPrice + vialPrice
        val cashNeeded = if (missingPrice) null else {
            (khadgarToBuy * khadgarPrice) + (blindweedToBuy * blindweedPrice) + (vialToBuy * vialPrice)
        }
        val gross = if (missingPrice) null else 4_800L
        val fee = gross?.let { 240L }
        val net = if (gross != null && fee != null) gross - fee else null
        val margin = if (net != null && fullMat != null) net - fullMat else null
        val markedGain = if (!missingPrice && (ownedKhadgar > 0 || ownedBlindweed > 0)) 1_769L else null
        return CraftGoldOpportunity(
            spec = GoldCraftSpec(
                finishedItemId = 9179,
                name = "Elixir of Greater Intellect",
                profession = "Alchemy",
                requiredSkill = 235,
                reagents = listOf(3358 to 1, 8839 to 1, 8925 to 1),
                confirmedOutputQuantity = 1
            ),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Alchemy 300 meets requirement.",
            crossProfessionNote = "Herbalism on Wita supplies Blindweed.",
            demand = DemandAssessment(DemandStatus.DEMAND_UNKNOWN, "18 listed on EU Normal."),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = gross,
            grossProceedsCopper = gross,
            ahFeeCopper = fee,
            estimatedNetProceedsCopper = net,
            fullMaterialCostCopper = fullMat,
            cashOutlayNowCopper = cashNeeded,
            estimatedEconomicMarginCopper = margin,
            priceBasisLabel = if (usesCachedFallback) {
                "Cached AH estimate (${cachedLabel ?: "2h ago"} · 5% AH fee)"
            } else {
                "Asking-price estimate (5% AH fee)"
            },
            pricingStatusNote = if (missingPrice) "Missing quote: Elixir of Greater Intellect (#9179)" else null,
            reagents = listOf(
                CraftReagentBreakdown(
                    itemId = 3358,
                    itemName = "Khadgar's Whisker",
                    requiredQty = 1,
                    ownedQty = ownedKhadgar,
                    toBuyQty = khadgarToBuy,
                    unitBuyoutCopper = khadgarPrice,
                    fullOpportunityCostCopper = khadgarPrice,
                    cashOutlayCopper = khadgarToBuy * khadgarPrice,
                    buySource = "AH",
                    auctionUnit = khadgarPrice,
                    suppliedByProfession = "Herbalism"
                ),
                CraftReagentBreakdown(
                    itemId = 8839,
                    itemName = "Blindweed",
                    requiredQty = 1,
                    ownedQty = ownedBlindweed,
                    toBuyQty = blindweedToBuy,
                    unitBuyoutCopper = blindweedPrice,
                    fullOpportunityCostCopper = blindweedPrice,
                    cashOutlayCopper = blindweedToBuy * blindweedPrice,
                    buySource = "AH",
                    auctionUnit = blindweedPrice,
                    suppliedByProfession = "Herbalism",
                    isPresenceOnly = presenceOnlyBlindweed
                ),
                CraftReagentBreakdown(
                    itemId = 8925,
                    itemName = "Crystal Vial",
                    requiredQty = 1,
                    ownedQty = ownedVial,
                    toBuyQty = vialToBuy,
                    unitBuyoutCopper = vialPrice,
                    fullOpportunityCostCopper = vialPrice,
                    cashOutlayCopper = vialToBuy * vialPrice,
                    buySource = "Vendor"
                )
            ),
            sourceLabel = "AHledger · EU Normal · Horde · scanned 26.12.2026 11:00:00",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            isStale = isStale,
            listingCount = 18,
            calculationSummary = "",
            markedGain = markedGain,
            thinSupplyWarning = thinSupply,
            depositCautionNote = "AH listing deposit not included (unsold relists add cost).",
            cachedFallbackAgeLabel = cachedLabel,
            isRecipeConfirmedKnown = true,
            usesCachedFallbackPrice = usesCachedFallback,
            effectSummary = "Use: Increases Intellect by 25 for 1 hrs."
        )
    }

    @Test
    fun pureFormatters_deduplicateMarketLabels_fixGrammarAndSingularPlural() {
        assertEquals(
            "EU Normal · Horde · AHledger",
            formatMarketQuoteSubtitle(
                marketPoolLabel = "EU Normal · Horde",
                sourceLabel = "AHledger · EU Normal · Horde · scanned 26.12.2026 11:00:00",
                includePoolLabel = true,
                hideRedundantTimestamp = true
            )
        )
        assertEquals(
            "AHledger",
            formatMarketQuoteSubtitle(
                marketPoolLabel = "EU Normal · Horde",
                sourceLabel = "AHledger · EU Normal · Horde · scanned 26.12.2026 11:00:00",
                includePoolLabel = false,
                hideRedundantTimestamp = true
            )
        )
        assertEquals(
            "Cached buyout (2h ago) · bid only now",
            formatMarketQuoteSubtitle(
                marketPoolLabel = "EU Normal · Horde",
                sourceLabel = "Cached buyout (2h ago) · bid only now",
                includePoolLabel = false,
                hideRedundantTimestamp = true
            )
        )

        assertEquals(
            "Use: Increases Intellect by 25 for 1 hour.",
            normalizeTooltipDurationGrammar("Use: Increases Intellect by 25 for 1 hrs.")
        )
        assertEquals(
            "Lasts 1 min and 1 sec.",
            normalizeTooltipDurationGrammar("Lasts 1 mins and 1 secs.")
        )
        assertEquals(
            "Includes 1 vendor-priced reagent · 5% AH cut applied to net proceeds.",
            formatVendorReagentsNote(1, 5)
        )
        assertEquals(
            "Includes 2 vendor-priced reagents · 5% AH cut applied to net proceeds.",
            formatVendorReagentsNote(2, 5)
        )

        val fullyOwned = elixirOpp(ownedKhadgar = 1, ownedBlindweed = 1, ownedVial = 1)
        val summary = formatCostVsProceedsSummary(fullyOwned)!!
        assertTrue(summary.contains("Material value 29s 36c"))
        assertFalse(summary.contains("Buy "))
        assertEquals(
            "All mats owned · Cash needed 0c",
            formatCraftStockSummary(
                totalOwned = 3,
                totalToBuy = 0,
                cashOutlayCopper = 0L,
                hasPresenceOnly = false,
                isMaterialsReady = true
            )
        )
        assertEquals(
            "1 owned · 2 to buy · Cash needed 14s 36c · +present (qty unknown)",
            formatCraftStockSummary(
                totalOwned = 1,
                totalToBuy = 2,
                cashOutlayCopper = 1_436L,
                hasPresenceOnly = true,
                isMaterialsReady = false
            )
        )
        assertEquals(
            "Present in bank (qty unknown) · 3 to buy · Cash needed 29s 36c",
            formatCraftStockSummary(
                totalOwned = 0,
                totalToBuy = 3,
                cashOutlayCopper = 2_936L,
                hasPresenceOnly = true,
                isMaterialsReady = false
            )
        )
    }

    @Test
    fun partitionSourceSummary_groupsStructuredSourcesAndPreservesUnstructuredText() {
        val structured = partitionSourceSummary(
            "Herbalism: Un'Goro Crater | Drop: Bloodpetal Thresher (3.13%) | Container: Heavy Supply Crate (2.0%) | Vendor: Sample NPC | World drop: Zone"
        )
        assertTrue(structured.hasStructuredGroups)
        assertEquals(1, structured.gathering.size)
        assertEquals(1, structured.drops.size)
        assertEquals(1, structured.containers.size)
        assertEquals(1, structured.questsAndVendors.size)
        assertEquals(1, structured.other.size)
        assertNull(structured.rawFallback)

        val longParagraph = "Gathered from Blindweed herbs in Swamp of Sorrows. Also dropped by Bloodpetal Thresher (3.13%), Bloodpetal Flayer (1.56%), Tar Lord (1.27%), and found in world containers."
        val unstructured = partitionSourceSummary(longParagraph)
        assertFalse(unstructured.hasStructuredGroups)
        assertEquals(longParagraph, unstructured.rawFallback)
    }

    @Test
    fun blindweedMaterialSheet_reordersPrioritySections_collapsesSources_andAvoidsDuplicates() {
        val longAcquisition = "Gathered from Blindweed in Swamp of Sorrows. Drop: Bloodpetal Thresher (3.13%), Bloodpetal Flayer (1.56%), Tar Lord (1.27%). Container: Various world chests."
        val elixir = elixirOpp()
        val data = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 8839,
                name = "Blindweed",
                slot = null,
                rarity = ItemRarity.COMMON,
                itemLevel = 0,
                requiredLevel = 0,
                categoryLabel = "Trade Goods",
                sourceLabel = longAcquisition,
                stats = CharacterStats()
            ),
            equippedInstance = null,
            marketQuote = ItemMarketQuoteFacts(
                minBuyoutCopper = 1_200L,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = 1_796_560_000_000L,
                quoteAgeLabel = "2h ago",
                quantity = 42,
                sourceLabel = "AHledger · EU Normal · Horde · scanned 26.12.2026 11:00:00",
                marketAvg7dCopper = 1_100L,
                hasObservedBuyout = true
            ),
            swapComparison = null,
            recipeContext = ItemRecipeContext(
                heading = "Material crafting verdict",
                verdictLabel = "Keep for crafting",
                coverageLabel = "1 of 1 recipes priced",
                recipes = listOf(elixir)
            ),
            priceHistory = null,
            showPriceHistory = true,
            referenceNowMs = 1_796_567_200_000L
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = data,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Priority order: Market value appears before Material crafting verdict, which precedes Where to find & subtle Item ID footer
        val marketBounds = composeRule.onNodeWithTag("item_sheet_market_quote").fetchSemanticsNode().boundsInRoot
        val recipeBounds = composeRule.onNodeWithTag("item_sheet_recipe_context").fetchSemanticsNode().boundsInRoot
        val whereBounds = composeRule.onNodeWithTag("item_sheet_where_to_find").fetchSemanticsNode().boundsInRoot
        val idFooterBounds = composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(marketBounds.top < recipeBounds.top)
        assertTrue(recipeBounds.top < whereBounds.top)
        assertTrue(whereBounds.top < idFooterBounds.top)

        // Acquisition paragraph starts collapsed (not dumped twice before market value)
        composeRule.onAllNodesWithText("Bloodpetal Thresher", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        // Duplicate market pool string must not appear in market quote card
        composeRule.onAllNodesWithText("EU Normal · Horde · AHledger · EU Normal", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        // Boilerplate "Additional item info" card & header-repeat copy are removed
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Additional item info", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Rarity, category, and level details", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Common · Trade Goods", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)

        // Expanding "Where to find" reveals full acquisition text preserving drop rates
        composeRule.onNodeWithTag("item_sheet_where_to_find_toggle").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_where_to_find_body", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Bloodpetal Thresher (3.13%)", substring = true)
    }

    @Test
    fun elixirCraftingCard_narrowFontScale_showsMaterialValue_cleanBreakdown_andSecondaryWatch() {
        val hero = testHero()
        var inspectedReagent: Int? = null
        var watchedToggled = false
        val opp = elixirOpp(
            ownedKhadgar = 1,
            ownedBlindweed = 1,
            ownedVial = 1,
            thinSupply = "Thin AH supply: Elixir of Greater Intellect (1 listed)"
        )
        val transmuteOpp = opp.copy(
            spec = GoldCraftSpec(
                finishedItemId = 12803,
                name = "Transmute: Undeath to Water",
                profession = "Alchemy",
                requiredSkill = 275,
                reagents = listOf(12808 to 1),
                cooldownMinutes = 1440,
                confirmedOutputQuantity = 1
            ),
            reagents = listOf(
                CraftReagentBreakdown(12808, "Essence of Undeath", 1, 0, 1, 5_000L, 5_000L, 5_000L)
            ),
            crossProfessionNote = null
        )

        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))

        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.4f)) {
                MaruTheme(darkTheme = true) {
                    Box(modifier = Modifier.width(320.dp)) {
                        MakeGoldScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
                                activeProfessionProfile = CharacterProfessionProfile(
                                    characterId = hero.id,
                                    professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                                    knownRecipeIds = setOf(9179, 12803),
                                    ownedMaterials = mapOf(3358 to 1, 8839 to 1, 8925 to 1)
                                ),
                                makeGoldFilter = filterState,
                                craftGoldOpportunities = listOf(opp, transmuteOpp)
                            ),
                            listState = LazyListState(),
                            onUpdateFilter = { transform -> filterState = transform(filterState) },
                            onRefreshMarket = {},
                            onSaveProfessions = { _, _, _, _ -> },
                            onPinFarm = {},
                            onPinCraft = { watchedToggled = true },
                            onToggleWatchItem = { itemId, _, sourceKind, _ ->
                                if (itemId == 9179 && sourceKind == WatchSourceKind.CRAFT) {
                                    watchedToggled = true
                                }
                            },
                            onUnpinPlan = {},
                            onOpenArmory = {},
                            onInspectMarketItem = { inspectedReagent = it }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Collapsed card shows Material value (not misleading Buy) and Thin supply warning
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(9179)
        composeRule.onNode(
            hasText("Material value 29s 36c", substring = true) and hasAnyAncestor(hasTestTag("craft_card_9179")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText("Buy 29s 36c", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("craft_thin_supply_badge_9179", useUnmergedTree = true)
            .assertIsDisplayed()

        // Expand card
        composeRule.onNodeWithTag("craft_card_9179").performClick()
        composeRule.waitForIdle()

        // Warnings stay visible outside Calculation details
        composeRule.onNodeWithTag("craft_thin_supply_note_9179", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        // Breakdown rows visible
        composeRule.onNodeWithTag("craft_breakdown_rows_9179", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        // Cross-profession note shown once (no redundant badge)
        composeRule.onAllNodesWithText("Cross-profession supply", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("craft_cross_prof_note_9179", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        // Proper singular wording for 1 vendor-priced reagent
        composeRule.onNodeWithTag("craft_cost_line_9179", useUnmergedTree = true)
            .performScrollTo()
            .assertTextContains("Includes 1 vendor-priced reagent", substring = true)
        // Calculation details collapsed by default, opens on tap
        composeRule.onAllNodesWithTag("craft_calc_details_body_9179", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("craft_calc_details_toggle_9179", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("craft_calc_details_body_9179", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        // Reagent tap-to-inspect works
        composeRule.onNodeWithTag("craft_reagent_tap_8839", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        assertEquals(8839, inspectedReagent)
        // Watch remains interactive
        composeRule.onNodeWithTag("pin_craft_button_9179", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        assertTrue(watchedToggled)
        // Long transmute name renders cleanly in list
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(12803)
        composeRule.onNode(
            hasText("Transmute: Undeath to Water", substring = false) and hasAnyAncestor(hasTestTag("craft_card_12803")),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun gearItemSheet_preservesExistingBaseFactsBeforeEquippedAndMarketOrder() {
        val gearData = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 19019,
                name = "Test Staff",
                slot = GearSlot.MAIN_HAND,
                rarity = ItemRarity.RARE,
                itemLevel = 60,
                requiredLevel = 55,
                categoryLabel = "Weapon · Main Hand",
                sourceLabel = "Dungeon drop",
                stats = CharacterStats(intellect = 14.0, stamina = 10.0)
            ),
            equippedInstance = EquippedInstanceFacts(
                slot = GearSlot.MAIN_HAND,
                equippedItem = EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 19001,
                    name = "Old Staff",
                    itemLevel = 50,
                    rarity = ItemRarity.UNCOMMON
                )
            ),
            marketQuote = ItemMarketQuoteFacts(
                minBuyoutCopper = null,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = null,
                quoteAgeLabel = "No saved quote",
                hasObservedBuyout = false
            ),
            swapComparison = null
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = gearData,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        val baseTop = composeRule.onNodeWithTag("item_sheet_base_facts").fetchSemanticsNode().boundsInRoot.top
        val equippedTop = composeRule.onNodeWithTag("item_sheet_equipped_instance").fetchSemanticsNode().boundsInRoot.top
        val marketTop = composeRule.onNodeWithTag("item_sheet_market_quote").fetchSemanticsNode().boundsInRoot.top
        assertTrue(baseTop < equippedTop)
        assertTrue(equippedTop < marketTop)
        composeRule.onAllNodesWithTag("item_sheet_where_to_find", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun craftingCard_interactions_separateExpansionFromArtworkAndItemSheet_andPreserveState() {
        val hero = testHero()
        val opp = elixirOpp()
        val inspectedItems = mutableListOf<Int>()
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
                            knownRecipeIds = setOf(9179),
                            ownedMaterials = mapOf(3358 to 1, 8839 to 1, 8925 to 1)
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
                    onInspectMarketItem = {
                        inspectedItems += it
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("make_gold_list").performScrollToKey(9179)
        composeRule.onNodeWithTag("craft_card_9179", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))

        // Tapping recipe name expands the card instead of opening the item sheet
        composeRule.onNode(
            hasText("Elixir of Greater Intellect", substring = false) and hasAnyAncestor(hasTestTag("craft_card_9179")),
            useUnmergedTree = true
        ).performClick()
        composeRule.waitForIdle()
        assertTrue(inspectedItems.isEmpty())
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        assertEquals("craft_9179", filterState.expandedOpportunityId)
        composeRule.onNodeWithTag("craft_card_9179", useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Expanded"))

        // Tapping non-interactive content inside the expanded body does NOT collapse the card
        composeRule.onNodeWithTag("craft_breakdown_rows_9179", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals("craft_9179", filterState.expandedOpportunityId)

        // Tapping output artwork opens the built-in unified item sheet without toggling expansion
        composeRule.onNodeWithTag("craft_card_header_9179", useUnmergedTree = true).performScrollTo()
        composeRule.onNodeWithTag("craft_item_sheet_9179", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals("craft_9179", filterState.expandedOpportunityId)

        // Dismissing the unified sheet preserves expanded state
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        assertEquals("craft_9179", filterState.expandedOpportunityId)

        // Explicit Item sheet button also opens the unified sheet without collapsing the parent card
        composeRule.onNodeWithTag("craft_open_sheet_btn_9179", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        assertEquals("craft_9179", filterState.expandedOpportunityId)
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        // Header toggles collapse and re-expand cleanly
        composeRule.onNodeWithTag("craft_card_header_9179", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertNull(filterState.expandedOpportunityId)
    }

    @Test
    fun shouldShowMissingUseEffectWarning_andArcaniteBarSheet_skipOrdinaryTradeGoods() {
        val arcaniteBar = BaseItemFacts(
            itemId = 12360,
            name = "Arcanite Bar",
            slot = null,
            rarity = ItemRarity.UNCOMMON,
            itemLevel = 0,
            requiredLevel = 0,
            categoryLabel = "Trade Goods",
            sourceLabel = "Transmute: Arcanite",
            stats = CharacterStats()
        )
        val blindweed = BaseItemFacts(
            itemId = 8839,
            name = "Blindweed",
            slot = null,
            rarity = ItemRarity.COMMON,
            itemLevel = 0,
            requiredLevel = 0,
            categoryLabel = "Trade Goods",
            sourceLabel = "Herbalism",
            stats = CharacterStats()
        )
        val protectionPotion = BaseItemFacts(
            itemId = 13458,
            name = "Greater Nature Protection Potion",
            slot = null,
            rarity = ItemRarity.COMMON,
            itemLevel = 0,
            requiredLevel = 0,
            categoryLabel = "Consumables",
            sourceLabel = "Alchemy",
            stats = CharacterStats()
        )
        val equippedWeapon = BaseItemFacts(
            itemId = 19019,
            name = "Test Oil Blade",
            slot = GearSlot.MAIN_HAND,
            rarity = ItemRarity.RARE,
            itemLevel = 60,
            requiredLevel = 55,
            categoryLabel = "Weapon · Main Hand",
            sourceLabel = "",
            stats = CharacterStats()
        )

        assertFalse(shouldShowMissingUseEffectWarning(arcaniteBar))
        assertFalse(shouldShowMissingUseEffectWarning(blindweed))
        assertFalse(shouldShowMissingUseEffectWarning(equippedWeapon))
        assertTrue(shouldShowMissingUseEffectWarning(protectionPotion))

        val transmuteOpp = elixirOpp().copy(
            spec = GoldCraftSpec(
                finishedItemId = 12360,
                name = "Transmute: Arcanite",
                profession = "Alchemy",
                requiredSkill = 275,
                reagents = listOf(12359 to 1, 12363 to 1),
                cooldownMinutes = 2880,
                confirmedOutputQuantity = 1
            )
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = MaruItemSheetData(
                        baseItem = arcaniteBar,
                        equippedInstance = null,
                        marketQuote = ItemMarketQuoteFacts(
                            minBuyoutCopper = 237_000L,
                            marketPoolLabel = "EU Normal · Horde",
                            observedAtEpochMs = 1_796_560_000_000L,
                            quoteAgeLabel = "1h ago",
                            quantity = 45,
                            hasObservedBuyout = true
                        ),
                        swapComparison = null,
                        recipeContext = ItemRecipeContext(
                            heading = "Crafting & recipes",
                            recipes = listOf(transmuteOpp)
                        ),
                        showPriceHistory = false
                    ),
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("item_sheet_effect_fallback", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("item_sheet_where_to_find", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Additional item info", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Rarity, category, and level details", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Item ID #12360", substring = false)
    }

    @Test
    fun filterNonRedundantAcquisitionSource_omitsCraftingRepeats_andKeepsDropVendorQuestSources() {
        val transmuteOpp = elixirOpp().copy(
            spec = GoldCraftSpec(
                finishedItemId = 12360,
                name = "Transmute: Arcanite",
                profession = "Alchemy",
                requiredSkill = 275,
                reagents = listOf(12359 to 1, 12363 to 1),
                cooldownMinutes = 2880,
                confirmedOutputQuantity = 1
            )
        )
        val recipeCtx = ItemRecipeContext(
            heading = "Crafting recipe",
            recipes = listOf(transmuteOpp)
        )

        assertNull(filterNonRedundantAcquisitionSource("Crafted · Alchemy 275", recipeCtx))
        assertNull(filterNonRedundantAcquisitionSource("Crafted: Alchemy", recipeCtx))
        assertNull(filterNonRedundantAcquisitionSource("Recipe: Transmute: Arcanite", recipeCtx))
        assertNull(filterNonRedundantAcquisitionSource("Transmute: Arcanite", recipeCtx))
        assertNull(filterNonRedundantAcquisitionSource("Trade Goods · Forever catalog", recipeCtx))
        assertNull(filterNonRedundantAcquisitionSource("Offline catalog", recipeCtx))

        assertEquals(
            "Drop: Darkmaster Gandling (4.2%)",
            filterNonRedundantAcquisitionSource(
                "Crafted · Alchemy 275 | Drop: Darkmaster Gandling (4.2%)",
                recipeCtx
            )
        )
        assertEquals(
            "Vendor: Qia (Winterspring)",
            filterNonRedundantAcquisitionSource(
                "Crafted: Alchemy\nVendor: Qia (Winterspring)",
                recipeCtx
            )
        )
        assertEquals(
            "Quest: Arcanite Transmutation",
            filterNonRedundantAcquisitionSource(
                "Quest: Arcanite Transmutation",
                recipeCtx
            )
        )
    }

    @Test
    fun transmuteArcaniteBuiltSheet_hidesRedundantWhereToFind_additionalInfo_andDeadFindFarm_whilePreservingActions() {
        val hero = testHero()
        val transmuteOpp = elixirOpp().copy(
            spec = GoldCraftSpec(
                finishedItemId = 12360,
                name = "Transmute: Arcanite",
                profession = "Alchemy",
                requiredSkill = 275,
                reagents = listOf(12359 to 1, 12363 to 1),
                cooldownMinutes = 2880,
                confirmedOutputQuantity = 1
            ),
            reagents = listOf(
                CraftReagentBreakdown(12359, "Thorium Bar", 1, 0, 1, 5_000L, 5_000L, 5_000L),
                CraftReagentBreakdown(12363, "Arcane Crystal", 1, 0, 1, 180_000L, 180_000L, 180_000L)
            ),
            crossProfessionNote = null
        )
        val sheetData = buildUnifiedItemSheetData(
            itemId = 12360,
            uiState = MaruUiState(
                activeCharacter = hero,
                characters = listOf(hero),
                activeProfessionProfile = CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                    knownRecipeIds = setOf(12360)
                ),
                craftGoldOpportunities = listOf(transmuteOpp)
            ),
            fallbackName = "Arcanite Bar",
            focusCraft = transmuteOpp,
            onTogglePinCraft = {},
            onOpenCraft = {},
            onFindFarm = {},
            onToggleKnownRecipe = { _, _ -> }
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = sheetData,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Core crafting section, Known/Undo, and Watch actions stay intact
        composeRule.onNodeWithTag("item_sheet_recipe_context", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("known_by_label_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("undo_known_recipe_btn_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_pin_craft_12360", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()

        // Redundant bottom cards and dead "Find a farm" action are omitted
        composeRule.onAllNodesWithTag("item_sheet_where_to_find", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Where to find", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Additional item info", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Rarity, category, and level details", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("item_sheet_find_farm_button", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Find a farm", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)

        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Item ID #12360", substring = false)
    }

    @Test
    fun craftedItemWithVendorAndDropSources_retainsNonRedundantWhereToFind_withoutBoilerplate() {
        val transmuteOpp = elixirOpp().copy(
            spec = GoldCraftSpec(
                finishedItemId = 12360,
                name = "Transmute: Arcanite",
                profession = "Alchemy",
                requiredSkill = 275,
                reagents = listOf(12359 to 1, 12363 to 1),
                cooldownMinutes = 2880,
                confirmedOutputQuantity = 1
            )
        )
        val data = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 12360,
                name = "Arcanite Bar",
                slot = null,
                rarity = ItemRarity.UNCOMMON,
                itemLevel = 0,
                requiredLevel = 0,
                categoryLabel = "Trade Goods",
                sourceLabel = "Crafted · Alchemy 275 | Vendor: Argent Quartermaster Hasana (15g) | Drop: Darkmaster Gandling (4.2%)",
                stats = CharacterStats()
            ),
            equippedInstance = null,
            marketQuote = null,
            swapComparison = null,
            recipeContext = ItemRecipeContext(
                heading = "Crafting recipe",
                recipes = listOf(transmuteOpp)
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = data,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_sheet_where_to_find", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_where_to_find_toggle", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNode(
            hasText("Vendor: Argent Quartermaster Hasana", substring = true) and
                hasAnyAncestor(hasTestTag("item_sheet_where_to_find")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Drop: Darkmaster Gandling", substring = true) and
                hasAnyAncestor(hasTestTag("item_sheet_where_to_find")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onAllNodesWithText("Crafted · Alchemy 275", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Additional item info", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)
    }
}
