package com.example

import android.content.Context
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.data.BlizzardApiClient
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.domain.AlchemyCatalog
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.domain.WowheadReagentLookupCacheEntry
import com.example.domain.WowheadReagentRecipeRef
import com.example.ui.MaruViewModel
import com.example.ui.screens.MaterialDecision
import com.example.ui.screens.MaterialOrder
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.materialRows
import com.example.ui.screens.materialStatusLabel
import com.example.ui.screens.rankMaterials
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MyMaterialsAndQuoteFixesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val fixedNowMs = 1_800_000_000_000L

    private fun hero(
        id: String,
        name: String,
        wowClass: WowClass = WowClass.SHAMAN
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun quote(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long = fixedNowMs - 60_000L,
        isStale: Boolean = false,
        isCarriedForward: Boolean = false,
        sourceLabel: String = "AHledger · EU Normal · Horde"
    ): MarketItemSnapshot = ProactiveSynthesizer.unobservedMarketItem(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        refreshFailed = isStale
    ).copy(
        minBuyoutCopper = copper,
        quantity = 15,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedAtEpochMs = observedAtMs,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        isStale = isStale,
        isCarriedForward = isCarriedForward,
        sourceLabel = sourceLabel
    )

    @Test
    fun heartOfTheWildAndStonescaleOil_resolveValidAhQuotesEvenFromSavedAhledgerScans() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        File(ctx.filesDir, "auction-scans").deleteRecursively()

        // Catalog and TSV agree on 13445 -> Elixir of Superior Defense
        val superiorDef = AlchemyCatalog.recipes.firstOrNull { it.finishedItemId == 13445 }
        assertNotNull(superiorDef)
        assertEquals("Elixir of Superior Defense", superiorDef!!.name)
        val tsvSpecs = ctx.assets.open("profession_recipes.tsv").bufferedReader().useLines {
            MakeGoldEngine.parseProfessionRecipesTsv(it)
        }
        val tsvSuperiorDef = tsvSpecs.firstOrNull { it.finishedItemId == 13445 }
        assertNotNull(tsvSuperiorDef)
        assertEquals("Elixir of Superior Defense", tsvSuperiorDef!!.name)

        // Two-day-old saved AHledger scan (outside 24h fresh window, inside 7d fallback window)
        // for forever.normal.horde.eu with active buyouts for Heart of the Wild (10286) & Stonescale Oil (13423)
        val twoDaysAgoMs = fixedNowMs - TimeUnit.DAYS.toMillis(2)
        val observedSec = twoDaysAgoMs / 1000L
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val ahlPayload = buildString {
            appendLine("AHL1|forever/normal/horde/eu|$observedSec|8")
            appendLine("10286:24000:25000:12:24500::::")   // Heart of the Wild
            appendLine("13423:14000:14500:20:14200::::")   // Stonescale Oil
            appendLine("13422:18000:19000:18:18500::::")   // Stonescale Eel
            appendLine("8838:5000:5500:30:5200::::")       // Sungrass (for Elixir of Superior Defense)
            appendLine("13465:11000:11500:35:11200::::")   // Mountain Silversage
            appendLine("13467:9000:9500:40:9200::::")      // Icecap
            appendLine("20008:135000:140000:6:138000::::") // Living Action Potion (uses 10286)
            appendLine("13445:39000:42000:14:40000::::")   // Elixir of Superior Defense (uses 13423)
        }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else ahlPayload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val ledger = AhLedgerMarket(ctx, http) { fixedNowMs }
        val bundle = ledger.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertTrue(bundle.items.getValue(10286).isStale)
        assertEquals(25_000L, bundle.items.getValue(10286).minBuyoutCopper)
        assertEquals(14_500L, bundle.items.getValue(13423).minBuyoutCopper)

        val alchemist = hero("char_alch", "Drug")
        val profile = CharacterProfessionProfile(
            characterId = alchemist.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = mapOf(10286 to 3, 13423 to 4)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = alchemist,
            profile = profile,
            marketMap = bundle.items,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = fixedNowMs
        )

        val livingAction = crafts.first { it.spec.finishedItemId == 20008 }
        val elixirSupDef = crafts.first { it.spec.finishedItemId == 13445 }
        assertNotNull("Living Action Potion (10286) must resolve cached AH quote", livingAction.markedGain)
        assertNotNull("Elixir of Superior Defense (13423) must resolve cached AH quote", elixirSupDef.markedGain)

        val decisions = rankMaterials(
            ids = setOf(10286, 13423),
            eligible = crafts.filter { it.readiness == OpportunityReadiness.READY_NOW },
            book = listOf(
                listOf("Alchemy", "Elixir of Superior Defense", "265", "2× Stonescale Oil, 1× Sungrass, 1× Crystal Vial")
            ),
            profile = profile
        )
        val heartDecision = decisions.first { it.id == 10286 }
        val oilDecision = decisions.first { it.id == 13423 }
        assertNotEquals(MaterialVerdict.UNKNOWN, heartDecision.verdict)
        assertNotEquals(MaterialVerdict.UNKNOWN, oilDecision.verdict)
        assertFalse(materialStatusLabel(heartDecision, showVerdict = false).contains("Needs AH quote"))
        assertFalse(materialStatusLabel(oilDecision, showVerdict = false).contains("Needs AH quote"))
    }

    @Test
    fun mergeMarketItems_preservesFreshQuoteOverOlderStaleSnapshot_andSkillGatedDoesNotShowNeedsAhQuote() {
        val repo = InMemoryTestRepo(listOf(hero("char_alch", "Drug")), "char_alch")
        val vm = MaruViewModel(
            repository = repo,
            marketClient = com.example.data.SaddlebagAndNewsClient(),
            personalStore = InMemoryPersonalStore(),
            blizzardApiClient = BlizzardApiClient(),
            clockMillis = { fixedNowMs },
            tickIntervalMs = Long.MAX_VALUE,
            autoFetchOnInit = false,
            marketHistoryStore = InMemoryMarketHistoryStore()
        )

        val freshHeart = quote(10286, "Heart of the Wild", 26_000L, observedAtMs = fixedNowMs - 10_000L, isStale = false)
        val olderStaleHeart = quote(
            10286,
            "Heart of the Wild",
            19_000L,
            observedAtMs = fixedNowMs - TimeUnit.DAYS.toMillis(2),
            isStale = true,
            isCarriedForward = false
        )
        val merged = vm.mergeMarketItems(
            existing = mapOf(10286 to freshHeart),
            incoming = mapOf(10286 to olderStaleHeart)
        )
        assertEquals(26_000L, merged.getValue(10286).minBuyoutCopper)
        assertFalse(merged.getValue(10286).isStale)

        // When Stonescale Oil (13423) has only higher-skill Alchemy recipes for an Alchemy 250 character,
        // rankMaterials must show the skill requirement rather than "Needs AH quote".
        val lowAlchProfile = CharacterProfessionProfile(
            characterId = "char_alch",
            professions = listOf(CharacterProfessionEntry("Alchemy", 250)),
            ownedMaterials = mapOf(13423 to 2)
        )
        val skillGatedDecision = rankMaterials(
            ids = setOf(13423),
            eligible = emptyList(),
            book = listOf(
                listOf("Alchemy", "Elixir of Superior Defense", "265", "2× Stonescale Oil, 1× Sungrass, 1× Crystal Vial")
            ),
            profile = lowAlchProfile
        ).single()
        assertTrue(skillGatedDecision.isSkillGatedOnly)
        val status = materialStatusLabel(skillGatedDecision, showVerdict = false)
        assertFalse("Skill-gated material must not claim Needs AH quote", status.contains("Needs AH quote"))
        assertTrue(status.contains("Requires Alchemy 265"))
    }

    @Test
    fun coalIsExcludedAsVendorReagent_otherProfessionItemGroupsSeparately_andHearthstoneRetainsNoCraftingRecipe() {
        assertTrue(ForeverCatalog.trackedMarketItems.any { it.itemId == 3857 && it.name == "Coal" })
        assertTrue(MakeGoldEngine.isVendorSourcedItem(3857))
        assertTrue(MakeGoldEngine.recipesForReagent(3857).any { it.profession == "Mining" && it.name == "Smelt Steel" })

        val alchemistProfile = CharacterProfessionProfile(
            characterId = "char_alch",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = mapOf(3857 to 5, 3575 to 4, 6948 to 1)
        )
        val decisions = rankMaterials(
            ids = setOf(3857, 3575, 6948),
            eligible = emptyList(),
            book = emptyList(),
            profile = alchemistProfile
        )
        // Coal (3857) is an NPC vendor reagent and must be excluded from My materials
        assertTrue("Coal (3857) must be excluded from My materials", decisions.none { it.id == 3857 })
        val ironBarDecision = decisions.first { it.id == 3575 }
        val hearthstoneDecision = decisions.first { it.id == 6948 }

        val ironLabel = materialStatusLabel(ironBarDecision, showVerdict = false)
        assertTrue(ironBarDecision.isOtherProfessionOrVendorOnly)
        assertTrue(ironLabel.contains("Mining"))
        assertFalse(ironLabel.contains("no crafting recipe", ignoreCase = true))

        // Hearthstone (6948) still keeps "No crafting recipe"
        assertEquals("No crafting recipe", materialStatusLabel(hearthstoneDecision, showVerdict = false))

        // With Mining, Smelt Steel still prices Coal (3857) at its 5s NPC vendor cost,
        // while Coal itself stays excluded from My materials.
        val minerProfile = CharacterProfessionProfile(
            characterId = "char_miner",
            professions = listOf(CharacterProfessionEntry("Mining", 300)),
            ownedMaterials = mapOf(3857 to 5, 3575 to 4)
        )
        val minerCrafts = MakeGoldEngine.evaluateCrafts(
            character = hero("char_miner", "Smelter", WowClass.WARRIOR),
            profile = minerProfile,
            marketMap = mapOf(
                3575 to quote(3575, "Iron Bar", 3_000L),
                3859 to quote(3859, "Steel Bar", 12_000L)
            ),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = fixedNowMs
        )
        val smeltSteel = minerCrafts.first { it.spec.finishedItemId == 3859 }
        val coalReagent = smeltSteel.reagents.first { it.itemId == 3857 }
        assertEquals("Vendor", coalReagent.buySource)
        assertEquals(500L, coalReagent.unitBuyoutCopper)

        val minerDecisions = rankMaterials(
            ids = setOf(3857, 3575),
            eligible = minerCrafts.filter { it.readiness == OpportunityReadiness.READY_NOW },
            book = emptyList(),
            profile = minerProfile
        )
        assertTrue("Coal (3857) stays excluded from My materials even for Miners", minerDecisions.none { it.id == 3857 })
        val ironMinerDecision = minerDecisions.single { it.id == 3575 }
        assertEquals(MaterialVerdict.KEEP, ironMinerDecision.verdict)
        assertTrue(materialStatusLabel(ironMinerDecision, showVerdict = false).contains("Smelt Steel"))

        // Verify UI grouping puts non-vendor other-profession item outside "No crafting recipe"
        // and defensively hides Coal even if passed directly in rows.
        val syntheticCoalDecision = MaterialDecision(
            id = 3857,
            name = "Coal",
            recipes = emptyList(),
            best = null,
            verdict = MaterialVerdict.UNKNOWN,
            unpriced = emptyList(),
            otherProfessions = listOf("Mining"),
            isVendorReagent = true
        )
        composeRule.setContent {
            MaruTheme {
                LazyColumn {
                    materialRows(
                        rows = listOf(syntheticCoalDecision, ironBarDecision, hearthstoneDecision),
                        order = MaterialOrder.RECOMMENDED,
                        onOrder = {},
                        onFarm = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("material_row_3857").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Other professions (1)", substring = true).assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("material_row_3575").assertIsDisplayed()
        composeRule.onNodeWithText("No crafting recipe (1)", substring = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("material_row_6948").fetchSemanticsNodes().size)
    }

    @Test
    fun myMaterials_excludesUnrelatedProfessionsSuchAsTailoring_andUpdatesImmediatelyOnCharacterSwitch() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            MakeGoldEngine.ensureTsvRecipesLoaded(ApplicationProvider.getApplicationContext<Context>().assets)
            val alchemistChar = hero("char_alch", "AlchHero", WowClass.SHAMAN)
            val tailorChar = hero("char_tailor", "TailorHero", WowClass.MAGE)
            val repo = InMemoryTestRepo(listOf(alchemistChar, tailorChar), alchemistChar.id)
            val personal = InMemoryPersonalStore()

            // Alchemist knows ONLY Alchemy + Herbalism (no Tailoring!)
            personal.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = alchemistChar.id,
                    professions = listOf(
                        CharacterProfessionEntry("Alchemy", 300),
                        CharacterProfessionEntry("Herbalism", 300)
                    ),
                    ownedMaterials = mapOf(10286 to 4, 14047 to 20)
                )
            )
            // Tailor knows ONLY Tailoring (no Alchemy!)
            personal.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = tailorChar.id,
                    professions = listOf(
                        CharacterProfessionEntry("Tailoring", 300)
                    ),
                    ownedMaterials = mapOf(10286 to 4, 14047 to 20)
                )
            )
            // Cached Wowhead reagent lookup that previously leaked unrelated crafts under active hero's profession
            personal.saveWowheadReagentLookups(
                mapOf(
                    10286 to WowheadReagentLookupCacheEntry(
                        itemId = 10286,
                        itemName = "Heart of the Wild",
                        recipes = listOf(
                            WowheadReagentRecipeRef(99910021, "Synthetic Cross-Prof Craft")
                        ),
                        checkedAtEpochMs = fixedNowMs - 1_000L
                    )
                )
            )

            val marketQuotes = mapOf(
                10286 to quote(10286, "Heart of the Wild", 20_000L),
                13465 to quote(13465, "Mountain Silversage", 10_000L),
                13467 to quote(13467, "Icecap", 8_000L),
                20008 to quote(20008, "Living Action Potion", 120_000L),
                4339 to quote(4339, "Bolt of Mageweave", 5_000L),
                8153 to quote(8153, "Wildvine", 8_000L),
                10021 to quote(10021, "Dreamweave Vest", 250_000L)
            )

            val vm = MaruViewModel(
                repository = repo,
                marketClient = com.example.data.SaddlebagAndNewsClient(),
                personalStore = personal,
                blizzardApiClient = BlizzardApiClient(),
                clockMillis = { fixedNowMs },
                tickIntervalMs = Long.MAX_VALUE,
                autoFetchOnInit = false,
                marketHistoryStore = InMemoryMarketHistoryStore(),
                marketLoader = { region, ruleset, faction, _ ->
                    com.example.data.MarketFetchBundle(
                        region = region,
                        ruleset = ruleset,
                        items = marketQuotes,
                        sourceSummary = "AHledger · EU Normal · Horde",
                        lastSyncedEpochMs = fixedNowMs,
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
                            usableQuoteCount = marketQuotes.size,
                            attemptedAtEpochMs = fixedNowMs
                        ),
                        faction = faction,
                        isFreshFeedObservation = true
                    )
                }
            )

            val collector = backgroundScope.launch { vm.uiState.collect {} }
            testScheduler.runCurrent()

            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            testScheduler.runCurrent()

            val alchState = vm.uiState.value
            assertEquals(alchemistChar.id, alchState.activeCharacter?.id)
            assertTrue(
                "Alchemist must not receive Tailoring crafts or leaked Wowhead synthetic recipes",
                alchState.craftGoldOpportunities.none {
                    it.spec.profession.equals("Tailoring", ignoreCase = true) ||
                        it.spec.finishedItemId == 10021 ||
                        it.spec.finishedItemId == 99910021
                }
            )
            assertTrue(alchState.craftGoldOpportunities.all { it.spec.profession.equals("Alchemy", ignoreCase = true) })

            val mixedBookRows = listOf(
                listOf("Tailoring", "Dreamweave Vest", "225", "6× Bolt of Mageweave, 6× Wildvine, 2× Heart of the Wild"),
                listOf("Alchemy", "Living Action Potion", "285", "2× Icecap, 2× Mountain Silversage, 2× Heart of the Wild, 1× Crystal Vial")
            )
            val alchDecisions = rankMaterials(
                ids = setOf(10286),
                eligible = alchState.craftGoldOpportunities.filter { it.readiness == OpportunityReadiness.READY_NOW },
                book = mixedBookRows,
                profile = alchState.activeProfessionProfile
            )
            val alchHeart = alchDecisions.single()
            assertEquals(20008, alchHeart.best?.spec?.finishedItemId)
            assertTrue(alchHeart.recipes.none { it.spec.profession.equals("Tailoring", ignoreCase = true) })
            assertTrue(alchHeart.unpriced.none { it[0].equals("Tailoring", ignoreCase = true) })

            // Switch immediately to the Tailoring character: My materials recipes & profit math update immediately
            vm.selectCharacter(tailorChar.id)
            testScheduler.runCurrent()

            val tailorState = vm.uiState.value
            assertEquals(tailorChar.id, tailorState.activeCharacter?.id)
            assertTrue(
                "Tailor must exclude Alchemy crafts immediately after character switch",
                tailorState.craftGoldOpportunities.none { it.spec.profession.equals("Alchemy", ignoreCase = true) }
            )
            assertTrue(
                "Tailor crafts must belong exclusively to Tailoring",
                tailorState.craftGoldOpportunities.all { it.spec.profession.equals("Tailoring", ignoreCase = true) }
            )

            val tailorDecisions = rankMaterials(
                ids = setOf(10286),
                eligible = tailorState.craftGoldOpportunities.filter { it.readiness == OpportunityReadiness.READY_NOW },
                book = mixedBookRows,
                profile = tailorState.activeProfessionProfile
            )
            val tailorHeart = tailorDecisions.single()
            assertTrue(tailorHeart.recipes.none { it.spec.profession.equals("Alchemy", ignoreCase = true) })
            assertTrue(tailorHeart.unpriced.none { it[0].equals("Alchemy", ignoreCase = true) })
            assertEquals(10021, tailorHeart.best?.spec?.finishedItemId)
            assertNotNull("Dreamweave Vest must compute markedGain for Tailor immediately on switch", tailorHeart.best?.markedGain)
            assertEquals(MaterialVerdict.KEEP, tailorHeart.verdict)

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class InMemoryTestRepo(
    characters: List<ForeverCharacter>,
    activeId: String?
) : MaruRepository {
    private val prefs = MutableStateFlow<UserPreferences?>(
        UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
    )
    private val chars = MutableStateFlow(characters)
    private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

    override fun observePreferences(userId: String) = prefs
    override fun observeCharacters(userId: String) = chars
    override fun observeSimProfiles(userId: String) = sims
    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        prefs.value = UserPreferences("local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId)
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
