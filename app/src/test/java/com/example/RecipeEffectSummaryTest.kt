package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.domain.CharacterStats
import com.example.domain.ConsumableEffectCatalog
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemRarity
import com.example.domain.OpportunityReadiness
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.BaseItemFacts
import com.example.ui.components.ItemRecipeContext
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.MaruItemSheetData
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class RecipeEffectSummaryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleOpportunity(
        finishedItemId: Int,
        name: String,
        requiredSkill: Int = 280,
        markedGain: Long = 443L,
        requiresLearnedRecipe: Boolean = true,
        isConfirmedKnown: Boolean = false
    ): CraftGoldOpportunity = CraftGoldOpportunity(
        spec = GoldCraftSpec(
            finishedItemId = finishedItemId,
            name = name,
            profession = "Alchemy",
            requiredSkill = requiredSkill,
            requiresLearnedRecipe = requiresLearnedRecipe,
            reagents = listOf(13423 to 3, 8925 to 1),
            confirmedOutputQuantity = 1
        ),
        readiness = OpportunityReadiness.READY_NOW,
        readinessReason = "Alchemy 300/300",
        crossProfessionNote = null,
        demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "Active listings"),
        outputPerBatch = 1,
        finishedUnitBuyoutCopper = 188_900L,
        grossProceedsCopper = 188_900L,
        ahFeeCopper = 9_445L,
        estimatedNetProceedsCopper = 179_455L,
        fullMaterialCostCopper = 179_012L,
        cashOutlayNowCopper = 79_400L,
        estimatedEconomicMarginCopper = markedGain,
        priceBasisLabel = "Current AH buyout",
        pricingStatusNote = null,
        reagents = listOf(
            CraftReagentBreakdown(
                itemId = 13423,
                itemName = "Stonescale Oil",
                requiredQty = 3,
                ownedQty = 3,
                toBuyQty = 0,
                unitBuyoutCopper = 432L,
                fullOpportunityCostCopper = 1_296L,
                cashOutlayCopper = 0L
            )
        ),
        sourceLabel = "AHledger",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        observedAtEpochMs = 1_796_560_000_000L,
        isStale = false,
        listingCount = 12,
        calculationSummary = "Net after 5% AH fee minus full reagent cost.",
        markedGain = markedGain,
        isRecipeConfirmedKnown = isConfirmedKnown
    )

    @Test
    fun `catalog resolves known Classic consumables and returns null for unknown items`() {
        assertEquals(
            "+1,200 HP for 2h · persists on death",
            ConsumableEffectCatalog.summaryFor(13510, "Flask of the Titans")
        )
        assertEquals(
            "+2,000 armor for 2m · tank/panic consume",
            ConsumableEffectCatalog.summaryFor(13455, "Greater Stoneshield Potion")
        )
        assertEquals(
            "+450 armor for 1h · defensive elixir",
            ConsumableEffectCatalog.summaryFor(13445, "Elixir of Superior Defense")
        )
        // Name fallback when item ID is not in map
        assertEquals(
            "+1,200 HP for 2h · persists on death",
            ConsumableEffectCatalog.summaryFor(999999, "Flask of the Titans")
        )
        // Unknown / custom items remain null
        assertNull(ConsumableEffectCatalog.summaryFor(999998, "Mysterious Test Widget"))
    }

    @Test
    fun `verdict card renders effect summary for known items and omits it for unknown items`() {
        val titans = sampleOpportunity(
            finishedItemId = 13510,
            name = "Flask of the Titans",
            requiredSkill = 300,
            markedGain = 443L,
            requiresLearnedRecipe = true,
            isConfirmedKnown = false
        )
        val stoneshield = sampleOpportunity(
            finishedItemId = 13455,
            name = "Greater Stoneshield Potion",
            requiredSkill = 280,
            markedGain = -1_248L,
            requiresLearnedRecipe = true,
            isConfirmedKnown = false
        )
        val superiorDefense = sampleOpportunity(
            finishedItemId = 13445,
            name = "Elixir of Superior Defense",
            requiredSkill = 265,
            markedGain = 310L,
            requiresLearnedRecipe = false,
            isConfirmedKnown = true
        )
        val unknownRecipe = sampleOpportunity(
            finishedItemId = 999998,
            name = "Uncharted Forever Concoction",
            requiredSkill = 250,
            markedGain = 500L,
            requiresLearnedRecipe = false,
            isConfirmedKnown = true
        )

        val sheetData = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 13423,
                name = "Stonescale Oil",
                slot = null,
                rarity = ItemRarity.COMMON,
                itemLevel = 50,
                requiredLevel = 0,
                categoryLabel = "Trade Goods",
                sourceLabel = "Alchemy",
                stats = CharacterStats()
            ),
            equippedInstance = null,
            marketQuote = null,
            swapComparison = null,
            recipeContext = ItemRecipeContext(
                heading = "Material crafting verdict",
                verdictLabel = "Too close to call",
                coverageLabel = "4 of 4 recipes priced",
                recipes = listOf(titans, stoneshield, superiorDefense, unknownRecipe),
                activeCharacterName = "Maru",
                knownRecipeIds = setOf(13445, 999998),
                onToggleKnownRecipe = { _, _ -> },
                onTogglePinCraft = {},
                onOpenCraft = {}
            )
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

        // Known items render their compact effect summaries
        composeRule.onNodeWithTag("item_sheet_recipe_effect_13510")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("+1,200 HP for 2h · persists on death")

        // Effect summary sits above "Craft vs selling marked inputs"
        val effectBottom = composeRule.onNodeWithTag("item_sheet_recipe_effect_13510")
            .fetchSemanticsNode().boundsInRoot.bottom
        val profitTop = composeRule.onNodeWithText("Craft vs selling marked inputs: +4s 43c per craft")
            .fetchSemanticsNode().boundsInRoot.top
        assertTrue(
            "Expected effect summary (bottom=$effectBottom) to render above profit line (top=$profitTop)",
            effectBottom <= profitTop
        )

        // Existing badges, buttons, and testTags remain intact
        composeRule.onNodeWithTag("item_sheet_unlearned_badge_13510").assertIsDisplayed()
        composeRule.onNodeWithTag("know_recipe_btn_13510").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_pin_craft_13510").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_open_craft_13510").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("item_sheet_recipe_effect_13455")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("+2,000 armor for 2m · tank/panic consume")

        composeRule.onNodeWithTag("item_sheet_recipe_effect_13445")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("+450 armor for 1h · defensive elixir")

        // Unknown item omits the effect summary node completely
        composeRule.onNodeWithText("Uncharted Forever Concoction").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("item_sheet_recipe_effect_999998").assertCountEquals(0)
    }
}
