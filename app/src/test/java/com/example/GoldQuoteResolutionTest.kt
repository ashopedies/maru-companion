package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.domain.AlchemyCatalog
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CookingCatalog
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.materialStatusLabel
import com.example.ui.screens.missingQuoteDetailLabel
import com.example.ui.screens.rankMaterials
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.example.ui.MaruUiState
import com.example.ui.components.ItemRecipeContext
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoldQuoteResolutionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fixedNowMs = 1_796_570_085_000L

    private fun testHero() = ForeverCharacter(
        id = "char_alch_cook",
        name = "Drug",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun freshQuote(itemId: Int, name: String, copper: Long, qty: Int = 20): MarketItemSnapshot =
        ProactiveSynthesizer.unobservedMarketItem(
            itemId = itemId,
            name = name,
            category = "Trade Goods",
            rarity = ItemRarity.COMMON,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            refreshFailed = false
        ).copy(
            minBuyoutCopper = copper,
            quantity = qty,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedAtEpochMs = fixedNowMs - 60_000L,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            isStale = false,
            sourceLabel = "AHledger · EU Normal · Horde"
        )

    @Test
    fun recipeCatalogsAndTsv_useValidCraftedItemIdsAndSyncedSkills() {
        // 1. Raw Redgill (13758) -> Filet of Redgill (13930), NOT scroll 13945 or spell 18243
        val filetSpec = CookingCatalog.recipes.firstOrNull { it.name == "Filet of Redgill" }
        assertNotNull(filetSpec)
        assertEquals(13930, filetSpec!!.finishedItemId)
        assertEquals(225, filetSpec.requiredSkill)
        assertEquals(listOf(13758 to 1), filetSpec.reagents)

        // 2. Heart of the Wild (10286) -> Major Rejuvenation Potion (18253) & Living Action Potion (20008)
        val majorRejuv = AlchemyCatalog.recipes.firstOrNull { it.name == "Major Rejuvenation Potion" }
        assertNotNull(majorRejuv)
        assertEquals(18253, majorRejuv!!.finishedItemId)
        assertEquals(300, majorRejuv.requiredSkill)
        val rejuvReagentIds = majorRejuv.reagents.map { it.first }.toSet()
        assertTrue(10286 in rejuvReagentIds) // Heart of the Wild
        assertTrue(13463 in rejuvReagentIds) // Dreamfoil
        assertTrue(13464 in rejuvReagentIds) // Golden Sansam
        assertTrue(rejuvReagentIds.any { it == 18256 || it == 8925 }) // Imbued/Crystal Vial (vendor priced)
        assertNotNull(MakeGoldEngine.vendorPriceFor(18256))
        assertNotNull(MakeGoldEngine.vendorPriceFor(8925))

        val elixirSages = AlchemyCatalog.recipes.firstOrNull { it.name == "Elixir of the Sages" }
        assertNotNull(elixirSages)
        assertEquals(13447, elixirSages!!.finishedItemId)

        val livingAction = AlchemyCatalog.recipes.firstOrNull { it.name == "Living Action Potion" }
        assertNotNull(livingAction)
        assertEquals(20008, livingAction!!.finishedItemId)
        assertTrue(livingAction.reagents.any { it.first == 10286 })

        val transmuteFire = MakeGoldEngine.defaultCraftSpecs.firstOrNull { it.name == "Transmute: Elemental Fire" }
        assertNotNull(transmuteFire)
        assertEquals(7068, transmuteFire!!.finishedItemId)

        // 3. Validation sweep across AlchemyCatalog, CookingCatalog, and bundled profession_recipes.tsv
        val knownRecipeScrollIds = setOf(13945, 13499, 18257)
        (AlchemyCatalog.recipes + CookingCatalog.recipes).forEach { spec ->
            assertTrue("Crafted item ID must be > 0 for ${spec.name}", spec.finishedItemId > 0)
            assertFalse("Crafted item ID must not be recipe scroll for ${spec.name}", spec.finishedItemId in knownRecipeScrollIds)
            assertTrue("Reagents must not be empty for ${spec.name}", spec.reagents.isNotEmpty())
            spec.reagents.forEach { (matId, qty) ->
                assertTrue("Reagent ID must be > 0 for ${spec.name}", matId > 0)
                assertTrue("Reagent qty must be > 0 for ${spec.name}", qty > 0)
                assertFalse("Reagent ID must not be recipe scroll for ${spec.name}", matId in knownRecipeScrollIds)
            }
        }

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val tsvSpecs = ctx.assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.parseProfessionRecipesTsv(lines)
        }
        val tsvFilet = tsvSpecs.firstOrNull { it.name == "Filet of Redgill" }
        assertNotNull(tsvFilet)
        assertEquals(13930, tsvFilet!!.finishedItemId)
        assertEquals(225, tsvFilet.requiredSkill)

        val tsvSmoked = tsvSpecs.firstOrNull { it.name == "Smoked Redgill" }
        assertNotNull(tsvSmoked)
        assertEquals(232438, tsvSmoked!!.finishedItemId)
        assertEquals(325, tsvSmoked.requiredSkill)

        val tsvMajorRejuv = tsvSpecs.firstOrNull { it.name == "Major Rejuvenation Potion" }
        assertNotNull(tsvMajorRejuv)
        assertEquals(18253, tsvMajorRejuv!!.finishedItemId)
        assertEquals(300, tsvMajorRejuv.requiredSkill)

        val tsvSages = tsvSpecs.firstOrNull { it.name == "Elixir of the Sages" }
        assertNotNull(tsvSages)
        assertEquals(13447, tsvSages!!.finishedItemId)
        assertEquals(270, tsvSages.requiredSkill)
    }

    @Test
    fun ahLedgerMarket_indexesEveryValidItemIdIncludingNonTrackedSecondaryItemsAndPricesStuckItems() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        val observedSec = (fixedNowMs - 60_000L) / 1000L
        val nonTrackedCraftId = 10041 // Dreamweave Circlet (not in trackedMarketItems)
        assertFalse(ForeverCatalog.trackedMarketItems.any { it.itemId == nonTrackedCraftId })

        val marketsJson = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val ahl1Payload = buildString {
            appendLine("AHL1|forever/normal/horde/eu|$observedSec|7")
            appendLine("10286:12000:12000:15:11800::::")   // Heart of the Wild
            appendLine("13463:11000:11000:80:11200::::")   // Dreamfoil
            appendLine("13464:4000:4000:120:4100::::")     // Golden Sansam
            appendLine("18253:95000:95000:10:92000::::")   // Major Rejuvenation Potion
            appendLine("13758:1500:1500:40:1400::::")      // Raw Redgill
            appendLine("13930:4500:4500:25:4200::::")      // Filet of Redgill
            appendLine("$nonTrackedCraftId:85000:85000:3:80000::::") // Non-tracked output
        }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = when {
                    url.endsWith("/markets") -> marketsJson
                    url.contains("/pricetable/forever.normal.horde.eu") -> ahl1Payload
                    else -> ""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()

        val ledger = AhLedgerMarket(ctx, client = fakeClient, clockMillis = { fixedNowMs })
        val bundle = ledger.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)

        // All 7 snapshot items — including non-tracked secondary items — are indexed
        assertEquals(12000L, bundle.items[10286]?.minBuyoutCopper)
        assertEquals(95000L, bundle.items[18253]?.minBuyoutCopper)
        assertEquals(1500L, bundle.items[13758]?.minBuyoutCopper)
        assertEquals(4500L, bundle.items[13930]?.minBuyoutCopper)
        assertEquals(85000L, bundle.items[nonTrackedCraftId]?.minBuyoutCopper)

        // Both Heart of the Wild -> Major Rejuvenation Potion and Raw Redgill -> Filet of Redgill price cleanly
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(
                CharacterProfessionEntry("Alchemy", 300),
                CharacterProfessionEntry("Cooking", 300)
            ),
            ownedMaterials = mapOf(10286 to 5, 13758 to 10)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = bundle.items,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = fixedNowMs
        )
        val rejuvOpp = crafts.first { it.spec.finishedItemId == 18253 }
        val filetOpp = crafts.first { it.spec.finishedItemId == 13930 }
        assertNotNull("Major Rejuvenation Potion must compute markedGain", rejuvOpp.markedGain)
        assertNotNull("Filet of Redgill must compute markedGain", filetOpp.markedGain)

        val decisions = rankMaterials(
            ids = setOf(10286, 13758),
            eligible = crafts.filter { it.readiness == com.example.domain.OpportunityReadiness.READY_NOW },
            book = emptyList(),
            profile = profile
        )
        val heartDecision = decisions.first { it.id == 10286 }
        val redgillDecision = decisions.first { it.id == 13758 }
        assertNotEquals("Heart of the Wild must not be stuck in Needs AH quote", MaterialVerdict.UNKNOWN, heartDecision.verdict)
        assertNotEquals("Raw Redgill must not be stuck in Needs AH quote", MaterialVerdict.UNKNOWN, redgillDecision.verdict)
        assertEquals(MaterialVerdict.KEEP, redgillDecision.verdict)
    }

    @Test
    fun partialRecipePromotion_promotesMaterialWithOnePricedRecipeOutOfNeedsAhQuote() {
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(
                CharacterProfessionEntry("Alchemy", 300),
                CharacterProfessionEntry("Cooking", 325)
            ),
            ownedMaterials = mapOf(10286 to 4, 13758 to 6)
        )
        // Heart of the Wild: Living Action Potion (20008) IS fully priced (SELL beats craft),
        // while Major Rejuvenation Potion (18253) has NO AH quote.
        // Raw Redgill: Filet of Redgill (13930) IS fully priced (SELL beats craft),
        // while Smoked Redgill (232438) has NO AH quote.
        val market = mapOf(
            10286 to freshQuote(10286, "Heart of the Wild", 25_000L),
            13465 to freshQuote(13465, "Mountain Silversage", 15_000L),
            13467 to freshQuote(13467, "Icecap", 10_000L),
            20008 to freshQuote(20008, "Living Action Potion", 40_000L), // losing craft -> SELL verdict
            13758 to freshQuote(13758, "Raw Redgill", 8_000L),
            13930 to freshQuote(13930, "Filet of Redgill", 4_000L) // losing craft -> SELL verdict
            // 18253 (Major Rejuvenation Potion) and 232438 (Smoked Redgill) deliberately absent!
        )
        val specs = MakeGoldEngine.defaultCraftSpecs.filter {
            it.finishedItemId in setOf(20008, 18253, 13930, 232438)
        }
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = specs,
            nowMs = fixedNowMs
        )
        val decisions = rankMaterials(
            ids = setOf(10286, 13758),
            eligible = crafts,
            book = listOf(
                listOf("Cooking", "Smoked Redgill", "325", "1× Raw Redgill"),
                listOf("Alchemy", "Major Rejuvenation Potion", "300", "1× Heart of the Wild, 4× Golden Sansam, 4× Dreamfoil, 1× Imbued Vial")
            ),
            profile = profile
        )

        val heart = decisions.first { it.id == 10286 }
        assertEquals("One priced recipe must promote Heart of the Wild out of Needs AH quote", MaterialVerdict.SELL, heart.verdict)
        assertEquals(20008, heart.best?.spec?.finishedItemId)

        val redgill = decisions.first { it.id == 13758 }
        assertEquals("One priced recipe must promote Raw Redgill out of Needs AH quote", MaterialVerdict.SELL, redgill.verdict)
        assertEquals(13930, redgill.best?.spec?.finishedItemId)
    }

    @Test
    fun missingQuoteDetail_surfacesExactMissingOutputOrReagentNameAndItemId() {
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(
                CharacterProfessionEntry("Cooking", 300),
                CharacterProfessionEntry("Alchemy", 300)
            ),
            ownedMaterials = mapOf(13758 to 2, 10286 to 2)
        )
        // Case A: Raw Redgill quoted, Filet of Redgill (#13930) missing
        val filetSpec = CookingCatalog.recipes.first { it.finishedItemId == 13930 }
        val redgillMarket = mapOf(13758 to freshQuote(13758, "Raw Redgill", 1_500L))
        val filetCrafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = redgillMarket,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(filetSpec),
            nowMs = fixedNowMs
        )
        val redgillDecision = rankMaterials(setOf(13758), filetCrafts, emptyList(), profile).single()
        assertEquals(MaterialVerdict.UNKNOWN, redgillDecision.verdict)
        assertEquals("Filet of Redgill · Needs AH quote", materialStatusLabel(redgillDecision, showVerdict = false))
        assertEquals("Missing quote: Filet of Redgill (#13930)", missingQuoteDetailLabel(redgillDecision))
        assertEquals("Missing quote: Filet of Redgill (#13930)", filetCrafts.single().pricingStatusNote)

        // Case B: Major Rejuvenation Potion (#18253) + Heart of the Wild + Dreamfoil quoted, Golden Sansam (#13464) missing
        val rejuvSpec = AlchemyCatalog.recipes.first { it.finishedItemId == 18253 }
        val rejuvMarket = mapOf(
            18253 to freshQuote(18253, "Major Rejuvenation Potion", 95_000L),
            10286 to freshQuote(10286, "Heart of the Wild", 12_000L),
            13463 to freshQuote(13463, "Dreamfoil", 11_000L)
            // 13464 Golden Sansam missing; 18256 Imbued Vial is vendor-priced
        )
        val rejuvCrafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = rejuvMarket,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(rejuvSpec),
            nowMs = fixedNowMs
        )
        val heartDecision = rankMaterials(setOf(10286), rejuvCrafts, emptyList(), profile).single()
        assertEquals(MaterialVerdict.UNKNOWN, heartDecision.verdict)
        assertEquals("Missing quote: Golden Sansam (#13464)", missingQuoteDetailLabel(heartDecision))
        assertEquals("Missing quote: Golden Sansam (#13464)", rejuvCrafts.single().pricingStatusNote)
    }

    @Test
    fun fullTsvValidationSweep_hasValidPositiveItemIdsAndZeroScrollIds() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val tsvSpecs = ctx.assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.parseProfessionRecipesTsv(lines)
        }
        assertTrue("Expected >1000 parsed TSV recipes", tsvSpecs.size > 1000)
        val knownRecipeScrollIds = setOf(13945, 13499, 18257, 13496, 13497, 13501, 13518, 13520, 13521)
        tsvSpecs.forEach { spec ->
            if (!spec.profession.equals("Enchanting", ignoreCase = true)) {
                assertTrue("Non-Enchanting TSV recipe must have positive itemId: ${spec.name}", spec.finishedItemId > 0)
            } else {
                assertTrue("Enchanting TSV recipe must have non-zero id: ${spec.name}", spec.finishedItemId != 0)
            }
            assertFalse("TSV craftedItemId must not be a recipe scroll: ${spec.name}", spec.finishedItemId in knownRecipeScrollIds)
            assertTrue("TSV recipe must have reagents: ${spec.name}", spec.reagents.isNotEmpty())
            spec.reagents.forEach { (matId, qty) ->
                assertTrue("TSV reagent id must be > 0 for ${spec.name}", matId > 0)
                assertTrue("TSV reagent qty must be > 0 for ${spec.name}", qty > 0)
                assertFalse("TSV reagent id must not be a recipe scroll for ${spec.name}", matId in knownRecipeScrollIds)
            }
        }
    }

    @Test
    fun expiredCarriedForwardOutputQuote_reportsExactMissingOutputItemAndId() {
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Cooking", 300)),
            ownedMaterials = mapOf(13758 to 3)
        )
        val filetSpec = CookingCatalog.recipes.first { it.finishedItemId == 13930 }
        val eightDaysAgo = fixedNowMs - java.util.concurrent.TimeUnit.DAYS.toMillis(8)
        val expiredOutput = freshQuote(13930, "Filet of Redgill", 4_500L).copy(
            observedAtEpochMs = eightDaysAgo,
            isCarriedForward = true,
            isStale = false
        )
        val market = mapOf(
            13758 to freshQuote(13758, "Raw Redgill", 1_500L),
            13930 to expiredOutput
        )
        val opp = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(filetSpec),
            nowMs = fixedNowMs
        ).single()
        assertTrue(opp.isStale)
        assertEquals(listOf(13930 to "Filet of Redgill"), MakeGoldEngine.missingQuoteItemsFor(opp))
        assertEquals("Missing quote: Filet of Redgill (#13930)", MakeGoldEngine.formatMissingQuoteHint(opp))
    }

    @Test
    fun hearthItemSheet_recipeContext_displaysMissingQuoteDetailAndPreservesVendorPriceWhenMarkedInBank() {
        val hero = testHero()
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(
                CharacterProfessionEntry("Cooking", 300),
                CharacterProfessionEntry("Alchemy", 300)
            ),
            ownedMaterials = mapOf(13758 to 2, 10286 to 2, 18256 to 1)
        )
        val filetSpec = CookingCatalog.recipes.first { it.finishedItemId == 13930 }
        val rejuvSpec = AlchemyCatalog.recipes.first { it.finishedItemId == 18253 }
        val market = mapOf(
            13758 to freshQuote(13758, "Raw Redgill", 1_500L),
            18253 to freshQuote(18253, "Major Rejuvenation Potion", 95_000L),
            10286 to freshQuote(10286, "Heart of the Wild", 12_000L),
            13463 to freshQuote(13463, "Dreamfoil", 11_000L)
            // 13930 (Filet of Redgill) and 13464 (Golden Sansam) deliberately missing
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(filetSpec, rejuvSpec),
            nowMs = fixedNowMs
        )
        val redgillDecision = rankMaterials(
            ids = setOf(13758),
            eligible = crafts,
            book = emptyList(),
            profile = profile
        ).single()

        val uiState = MaruUiState(
            activeCharacter = hero,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItems = market,
            craftGoldOpportunities = crafts,
            activeProfessionProfile = profile,
            marketLastSyncedMs = fixedNowMs
        )
        val rejuvOpp = crafts.first { it.spec.finishedItemId == 18253 }
        val sheetData = buildUnifiedItemSheetData(
            itemId = 13758,
            uiState = uiState,
            fallbackName = redgillDecision.name,
            focusCraft = redgillDecision.best,
            recipeContextOverride = ItemRecipeContext(
                heading = "Material crafting verdict",
                verdictLabel = redgillDecision.verdict.label,
                coverageLabel = redgillDecision.coverage,
                recipes = listOfNotNull(redgillDecision.best, rejuvOpp)
            ),
            nowMs = fixedNowMs
        )

        composeRule.setContent {
            MaruTheme {
                MaruItemDetailSheetContent(
                    data = sheetData,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("material_missing_quote_detail")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Missing quote: Filet of Redgill (#13930)", substring = true)
        // Unquoted Golden Sansam shows exact missing ID rather than generic "No quote"
        composeRule.onNodeWithText("Missing (#13464)", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        // Vendor reagent Imbued Vial (18256, marked in bank) retains its vendor price (60s 0c = 6000c)
        composeRule.onNodeWithText("60s 0c ea", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
    }
}
