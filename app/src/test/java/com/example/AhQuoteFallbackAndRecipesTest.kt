package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.data.AuctionUpgradeScan
import com.example.data.BlizzardApiClient
import com.example.data.InMemoryPersonalStore
import com.example.data.LedgerScanStore
import com.example.data.LedgerTable
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.MarketPriceObservationInput
import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.materialStatusLabel
import com.example.ui.screens.parseBankPage
import com.example.ui.screens.rankMaterials
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class AhQuoteFallbackAndRecipesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testCharacter(
        id: String = "char_alch",
        name: String = "Drug"
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun freshQuote(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long,
        sourceLabel: String = "AHledger"
    ) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = copper,
        marketAvg7dCopper = null,
        quantity = 12,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        isStale = false,
        isCarriedForward = false,
        sourceLabel = sourceLabel
    )

    @Test
    fun marubank_acceptsCleanMb2_andRejectsMb3Payloads() {
        val validMb2 = "MB2|EU|Drug|Horde|1/1|9u.1c"
        val parsed = parseBankPage(validMb2)
        assertNotNull(parsed)
        assertEquals("EU", parsed!!.region)
        assertEquals("Drug", parsed.name)
        assertEquals("Horde", parsed.faction)
        assertEquals(setOf(354, 402), parsed.ids)

        // Reverted MB3 format with embedded prices must be rejected
        val mb3 = "MB3|EU|Drug|Horde|1/1|13422:5,10286:2|P:13422:19000,10286:85000"
        assertNull(parseBankPage(mb3))
    }

    @Test
    fun ledgerTableAndAhLedgerMarket_acceptBidOnlyListingsAndAllEuNormalHordeItems() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()

        val observedSec = 1_796_570_085L
        val observedMs = observedSec * 1000L
        val nowMs = observedMs + 10_000L

        // 13422 Stonescale Eel (buyout), 10286 Heart of the Wild (bid-only: buyout=0, minBid=72000),
        // 6291 Raw Brilliant Smallfish (bid-only: empty buyout, minBid=150),
        // 13423 Stonescale Oil (buyout), 6290 Brilliant Smallfish (buyout), 279981 Basic Campfire Kit (buyout)
        val ahlPayload = buildString {
            append("AHL1|forever/normal/horde/eu|$observedSec|6\n")
            append("13422:18000:19200:25:::::\n")
            append("10286:72000:0:4:::::\n")
            append("6291:150::11:::::\n")
            append("13423:12000:14000:18:::::\n")
            append("6290:240:260:9:::::\n")
            append("279981:950:1000:5:::::")
        }
        val parsed = LedgerTable.parse(ahlPayload, "forever.normal.horde.eu")
        assertEquals(19_200L, parsed.rows.getValue(13422).minimum)
        assertFalse(parsed.rows.getValue(13422).isBidOnly)
        assertNull(parsed.rows.getValue(13422).bidCopper)
        assertNull(parsed.rows.getValue(10286).minimum)
        assertTrue(parsed.rows.getValue(10286).isBidOnly)
        assertEquals(72_000L, parsed.rows.getValue(10286).bidCopper)
        assertNull(parsed.rows.getValue(6291).minimum)
        assertTrue(parsed.rows.getValue(6291).isBidOnly)
        assertEquals(150L, parsed.rows.getValue(6291).bidCopper)

        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else ahlPayload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val ledger = AhLedgerMarket(context, http, dispatcher) { nowMs }
        val bundle = ledger.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)

        assertEquals(19_200L, bundle.items.getValue(13422).minBuyoutCopper)
        assertTrue(bundle.items.getValue(13422).hasObservedQuote)
        assertEquals(QuoteProvenance.VERIFIED_UNIT_BUYOUT, bundle.items.getValue(13422).provenance)

        val heartQuote = bundle.items.getValue(10286)
        assertNull(heartQuote.minBuyoutCopper)
        assertFalse(heartQuote.hasObservedQuote)
        assertTrue(heartQuote.isBidOnlyListing)
        assertEquals(72_000L, heartQuote.bidCopper)
        assertEquals(QuoteProvenance.UNOBSERVED, heartQuote.provenance)
        assertTrue(heartQuote.sourceLabel.contains("bid only", ignoreCase = true))
        assertTrue(heartQuote.sourceLabel.contains("no buyout", ignoreCase = true))

        val smallfishQuote = bundle.items.getValue(6291)
        assertNull(smallfishQuote.minBuyoutCopper)
        assertFalse(smallfishQuote.hasObservedQuote)
        assertTrue(smallfishQuote.isBidOnlyListing)
        assertEquals(150L, smallfishQuote.bidCopper)
        assertEquals(14_000L, bundle.items.getValue(13423).minBuyoutCopper)
        assertTrue(bundle.items.getValue(13422).sourceLabel.startsWith("AHledger"))

        // Real-buyout items (Stonescale Eel 13422, Campfire Kit 279981 + vendor Simple Wood 4470) price cleanly;
        // bid-only Raw Brilliant Smallfish (6291) must NOT produce a crafting recommendation.
        val profile = CharacterProfessionProfile(
            characterId = "char_alch",
            professions = listOf(
                CharacterProfessionEntry("Alchemy", 300),
                CharacterProfessionEntry("Cooking", 300)
            ),
            ownedMaterials = mapOf(13422 to 5, 6291 to 3, 4470 to 2)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = testCharacter(),
            profile = profile,
            marketMap = bundle.items,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = nowMs
        )
        val stonescaleOil = crafts.first { it.spec.finishedItemId == 13423 }
        assertNotNull(stonescaleOil.estimatedEconomicMarginCopper)
        assertNotNull(stonescaleOil.markedGain)
        assertEquals("Vendor", stonescaleOil.reagents.first { it.itemId == 3372 }.buySource)

        val brilliantSmallfish = crafts.first { it.spec.finishedItemId == 6290 }
        assertNull(brilliantSmallfish.estimatedEconomicMarginCopper)
        assertNull(brilliantSmallfish.markedGain)

        val campfireKit = crafts.first { it.spec.finishedItemId == 279981 }
        assertNotNull(campfireKit.estimatedEconomicMarginCopper)
        assertNotNull(campfireKit.markedGain)
        assertEquals("Vendor", campfireKit.reagents.first { it.itemId == 4470 }.buySource)
    }

    @Test
    fun vendorPricesComplete_heartOfTheWildAndStranglevineRecipesPriceCleanly() {
        // Verify full Classic/Forever vendor crafting supply coverage
        val expectedVendorItems = listOf(
            3371, 3372, 8925, 18256, // Empty/Leaded/Crystal/Imbued Vials
            4470, 11291,             // Simple/Star Wood
            2880, 3466, 18567, 3857, // Weak/Strong/Elemental Flux, Coal
            2678, 3713, 2692,        // Mild/Soothing/Hot Spices
            159, 1179, 1205, 1645,   // Water, Milk, Melon/Moonberry Juice
            10284, 4289, 2324,       // Simple Flour, Salt, Bleach
            2320, 2321, 4291, 8343, 14341, // Coarse/Fine/Silken/Heavy/Rune Thread
            2325, 2604, 2605, 4340, 4341, 4342, 6260, 6261, 10290 // Common Dyes
        )
        expectedVendorItems.forEach { itemId ->
            assertNotNull("Expected vendor price for item $itemId", MakeGoldEngine.vendorPriceFor(itemId))
        }

        val nowMs = 1_800_000_000_000L
        // Verify Stranglevine (249274) resolves Forever Alchemy recipe Viridian Dye (249431)
        val stranglevineSpecs = MakeGoldEngine.craftSpecs().filter { spec ->
            spec.reagents.any { it.first == 249274 }
        }
        assertTrue(stranglevineSpecs.any { it.finishedItemId == 249431 && it.name == "Viridian Dye" })
        assertTrue(MakeGoldEngine.craftSpecs().any { it.finishedItemId == 13423 && it.name == "Stonescale Oil" })
        assertTrue(MakeGoldEngine.craftSpecs().any { it.finishedItemId == 12190 && it.name == "Dreamless Sleep Potion" })

        val market = mapOf(
            // Stranglevine -> Viridian Dye (Crystal Vial 8925 comes from vendorPrices!)
            249274 to freshQuote(249274, "Stranglevine", 4_000L, nowMs),
            249431 to freshQuote(249431, "Viridian Dye", 18_000L, nowMs),
            // Heart of the Wild -> Living Action Potion (Crystal Vial 8925 comes from vendorPrices!)
            10286 to freshQuote(10286, "Heart of the Wild", 25_000L, nowMs),
            13465 to freshQuote(13465, "Mountain Silversage", 12_000L, nowMs),
            13467 to freshQuote(13467, "Icecap", 9_000L, nowMs),
            20008 to freshQuote(20008, "Living Action Potion", 140_000L, nowMs),
            // Heart of the Wild -> Tailoring Dreamweave Vest (Heavy Silken Thread 8343 comes from vendorPrices!)
            4339 to freshQuote(4339, "Bolt of Mageweave", 5_000L, nowMs),
            8153 to freshQuote(8153, "Wildvine", 10_000L, nowMs),
            10021 to freshQuote(10021, "Dreamweave Vest", 220_000L, nowMs)
        )
        val tailoringDreamweaveVest = GoldCraftSpec(
            finishedItemId = 10021,
            name = "Dreamweave Vest",
            profession = "Tailoring",
            requiredSkill = 225,
            reagents = listOf(4339 to 6, 8153 to 6, 10286 to 2, 8343 to 2),
            confirmedOutputQuantity = 1
        )
        val profile = CharacterProfessionProfile(
            characterId = "char_alch",
            professions = listOf(
                CharacterProfessionEntry("Alchemy", 300),
                CharacterProfessionEntry("Tailoring", 250)
            ),
            ownedMaterials = mapOf(249274 to 4, 10286 to 4)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = testCharacter(),
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = MakeGoldEngine.craftSpecs() + tailoringDreamweaveVest,
            nowMs = nowMs
        )

        val viridianDye = crafts.first { it.spec.finishedItemId == 249431 }
        assertNotNull(viridianDye.estimatedEconomicMarginCopper)
        assertNotNull(viridianDye.markedGain)
        assertEquals("Vendor", viridianDye.reagents.first { it.itemId == 8925 }.buySource)

        val livingAction = crafts.first { it.spec.finishedItemId == 20008 }
        assertNotNull(livingAction.estimatedEconomicMarginCopper)
        assertNotNull(livingAction.markedGain)

        val dreamweave = crafts.first { it.spec.finishedItemId == 10021 }
        assertNotNull(dreamweave.estimatedEconomicMarginCopper)
        assertNotNull(dreamweave.markedGain)
        assertEquals("Vendor", dreamweave.reagents.first { it.itemId == 8343 }.buySource)
    }

    @Test
    fun zeroSecretAhledgerRollingAverage_pricesZeroListingItemsWithoutPollutingHistory() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()

        // Confirm zero secrets are required: direct Blizzard OAuth stays disabled
        assertFalse(BlizzardApiClient().hasConfiguredCredentials())

        val observedSec = 1_796_570_085L
        val observedMs = observedSec * 1000L
        val nowMs = observedMs + 10_000L

        // 249274 Stranglevine has a live buyout (4000c, qty 14),
        // 249431 Viridian Dye currently has 0 listed (empty buyout, qty 0) but AHL1 carries marketValue=19000 & avg7d=18500
        val ahlPayload = buildString {
            append("AHL1|forever/normal/horde/eu|$observedSec|2\n")
            append("249274:4200:4000:14:4100:4050:3800:4600:90\n")
            append("249431:19000::0:18500:18000:15000:22000:35")
        }
        val parsed = LedgerTable.parse(ahlPayload, "forever.normal.horde.eu")
        assertEquals(4_000L, parsed.rows.getValue(249274).minimum)
        assertNull(parsed.rows.getValue(249431).minimum)
        assertEquals(19_000L, parsed.rows.getValue(249431).marketValue)
        assertEquals(18_500L, parsed.rows.getValue(249431).avg7d)
        assertEquals(19_000L, parsed.rows.getValue(249431).rollingReference())

        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else ahlPayload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val ledger = AhLedgerMarket(context, http, dispatcher) { nowMs }
        val bundle = ledger.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)

        val viridianQuote = bundle.items.getValue(249431)
        assertNull(viridianQuote.minBuyoutCopper)
        assertFalse(viridianQuote.hasObservedQuote)
        assertEquals(QuoteProvenance.UNOBSERVED, viridianQuote.provenance)
        assertEquals(18_500L, viridianQuote.marketAvg7dCopper)
        assertEquals(0, viridianQuote.quantity)
        assertTrue(viridianQuote.isStale)
        assertEquals(AhLedgerMarket.AHLEDGER_AVG_SOURCE_LABEL, viridianQuote.sourceLabel)

        // Rolling reference with 0 buyouts must NOT create a crafting recommendation
        val profile = CharacterProfessionProfile(
            characterId = "char_alch",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = mapOf(249274 to 4)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = testCharacter(),
            profile = profile,
            marketMap = bundle.items,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = nowMs
        )
        val viridianCraft = crafts.first { it.spec.finishedItemId == 249431 }
        assertNull(viridianCraft.estimatedEconomicMarginCopper)
        assertNull(viridianCraft.markedGain)

        val decisions = rankMaterials(
            ids = setOf(249274),
            eligible = crafts.filter { it.spec.profession == "Alchemy" },
            book = emptyList(),
            profile = profile
        )
        assertEquals(MaterialVerdict.UNKNOWN, decisions.single().verdict)
    }

    @Test
    fun partialSyncMergesQuotes_andPrioritizesSevenDayHistoryOverRollingAverage() = runTest {
        val dispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val baseNow = 1_800_000_000_000L
            var nowMs = baseNow
            val threeDaysAgo = baseNow - TimeUnit.DAYS.toMillis(3)

            val historyStore = InMemoryMarketHistoryStore()
            // Pre-seed 3-day-old verified local observation for Heart of the Wild (10286), Viridian Dye (249431), Stranglevine (249274)
            historyStore.recordSnapshotAndPrune(
                marketKey = com.example.domain.marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE),
                marketLabel = "EU Normal · Horde",
                snapshotKey = "older_snap",
                observations = listOf(
                    MarketPriceObservationInput(10286, threeDaysAgo, 50_000L, 6),
                    MarketPriceObservationInput(249431, threeDaysAgo, 22_000L, 4),
                    MarketPriceObservationInput(249274, threeDaysAgo, 5_000L, 10)
                ),
                retentionNowMs = baseNow,
                priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT
            )

            val hero = testCharacter()
            val repo = AhTestRepo(listOf(hero), hero.id)
            val personal = InMemoryPersonalStore()
            personal.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                    ownedMaterials = mapOf(13422 to 5, 249274 to 4)
                )
            )

            var syncCall = 0
            val vm = MaruViewModel(
                repository = repo,
                marketClient = com.example.data.SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = personal,
                blizzardApiClient = BlizzardApiClient(),
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                marketHistoryStore = historyStore,
                marketLoader = { region, ruleset, faction, _ ->
                    syncCall += 1
                    val items = if (syncCall == 1) {
                        // Sync 1: AHledger has live quotes for 13422 & 13465, plus rolling-avg-only (no buyout) for 13423 & 10286
                        mapOf(
                            13422 to freshQuote(13422, "Stonescale Eel", 18_000L, nowMs, "AHledger"),
                            13465 to freshQuote(13465, "Mountain Silversage", 11_000L, nowMs, "AHledger"),
                            13423 to freshQuote(13423, "Stonescale Oil", 16_000L, nowMs, AhLedgerMarket.AHLEDGER_AVG_SOURCE_LABEL)
                                .copy(
                                    minBuyoutCopper = null,
                                    marketAvg7dCopper = 16_000L,
                                    provenance = QuoteProvenance.UNOBSERVED,
                                    isStale = true,
                                    quantity = 0
                                ),
                            10286 to freshQuote(10286, "Heart of the Wild", 62_000L, nowMs, AhLedgerMarket.AHLEDGER_AVG_SOURCE_LABEL)
                                .copy(
                                    minBuyoutCopper = null,
                                    marketAvg7dCopper = 62_000L,
                                    provenance = QuoteProvenance.UNOBSERVED,
                                    isStale = true,
                                    quantity = 0
                                )
                        )
                    } else {
                        // Sync 2 (partial sync): AHledger ONLY returns 13465; omits 13422!
                        mapOf(
                            13465 to freshQuote(13465, "Mountain Silversage", 12_000L, nowMs, "AHledger")
                        )
                    }
                    MarketFetchBundle(
                        region = region,
                        ruleset = ruleset,
                        items = items,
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
                            usableQuoteCount = items.size,
                            attemptedAtEpochMs = nowMs
                        ),
                        faction = faction,
                        isFreshFeedObservation = true
                    )
                }
            )

            val collector = backgroundScope.launch { vm.uiState.collect {} }
            testScheduler.runCurrent()

            vm.syncAndCompare()
            testScheduler.runCurrent()

            val afterFirst = vm.uiState.value.marketItems
            assertEquals(18_000L, afterFirst.getValue(13422).minBuyoutCopper)
            assertEquals("AHledger", afterFirst.getValue(13422).sourceLabel)
            // 13423 had no local buyout history -> does NOT promote rolling avg into minBuyoutCopper
            assertNull(afterFirst.getValue(13423).minBuyoutCopper)
            assertEquals(16_000L, afterFirst.getValue(13423).marketAvg7dCopper)
            assertEquals(AhLedgerMarket.AHLEDGER_AVG_SOURCE_LABEL, afterFirst.getValue(13423).sourceLabel)
            // 10286 had a 3-day-old verified local buyout (50_000c) -> preserves original 3d-ago buyout timestamp
            assertEquals(50_000L, afterFirst.getValue(10286).minBuyoutCopper)
            assertEquals(threeDaysAgo, afterFirst.getValue(10286).observedAtEpochMs)
            assertTrue(afterFirst.getValue(10286).sourceLabel.startsWith("Cached"))
            assertTrue(afterFirst.getValue(10286).sourceLabel.contains("Last seen 3d ago"))

            // Verify Stranglevine (249274) -> Viridian Dye (249431) prices via 3-day-old genuine buyout cache
            val viridian = vm.uiState.value.craftGoldOpportunities.first { it.spec.finishedItemId == 249431 }
            assertNotNull(viridian.estimatedEconomicMarginCopper)
            assertNotNull(viridian.markedGain)
            assertEquals("Last seen 3d ago", viridian.cachedFallbackAgeLabel)

            val decisions = rankMaterials(
                ids = setOf(249274),
                eligible = vm.uiState.value.craftGoldOpportunities.filter { it.spec.profession == "Alchemy" },
                book = emptyList(),
                profile = personal.state.value.professionProfiles[hero.id]
            )
            val stranglevineRow = decisions.single()
            assertTrue(stranglevineRow.verdict != MaterialVerdict.UNKNOWN)
            assertTrue(materialStatusLabel(stranglevineRow, showVerdict = false).contains("Last seen 3d ago"))

            // Second partial sync omits 13422 -> must MERGE and preserve 13422 at 18_000L while updating 13465 to 12_000L
            nowMs += 60_000L
            vm.syncAndCompare()
            testScheduler.runCurrent()

            val afterPartial = vm.uiState.value.marketItems
            assertEquals(18_000L, afterPartial.getValue(13422).minBuyoutCopper)
            assertEquals(12_000L, afterPartial.getValue(13465).minBuyoutCopper)
            assertNull(afterPartial.getValue(13423).minBuyoutCopper)

            collector.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun heartOfTheWildBidOnly_recordsZeroHistoryPointsAndNoBuyNowGearOrCraftRecommendations() = runTest {
        val dispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "auction-scans").deleteRecursively()
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        dbFile.delete()
        try {
            val t1Sec = 1_796_547_600L
            val t1Ms = t1Sec * 1000L
            val nowMs = t1Ms + 1_000L

            // 10286 Heart of the Wild: bid-only 72000c, NO buyout
            // 15062 Devilsaur Leggings (BoE Legs): bid-only 72000c, NO buyout
            // 15063 Devilsaur Gauntlets (BoE Hands): real buyout 180000c
            // 13422 Stonescale Eel -> 13423 Stonescale Oil: real buyouts (19200c, 14000c)
            // 13465 Mountain Silversage, 13467 Icecap, 20008 Living Action Potion: real buyouts (craft needs 10286)
            val ahlPayload = buildString {
                appendLine("AHL1|forever/normal/horde/eu|$t1Sec|8")
                appendLine("10286:72000:0:4:::::")
                appendLine("15062:72000:0:1:::::")
                appendLine("15063:175000:180000:2:::::")
                appendLine("13422:18000:19200:25:::::")
                appendLine("13423:13000:14000:18:::::")
                appendLine("13465:11000:11000:15:::::")
                appendLine("13467:9000:9000:20:::::")
                appendLine("20008:135000:140000:5:::::")
            }
            val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val body = if (req.url.encodedPath.endsWith("/markets")) directory else ahlPayload
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toResponseBody()).build()
            }.build()

            val historyStore = InMemoryMarketHistoryStore()
            val hero = testCharacter()
            val repo = AhTestRepo(listOf(hero), hero.id)
            val personal = InMemoryPersonalStore()
            personal.saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = hero.id,
                    professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                    ownedMaterials = mapOf(10286 to 4, 13422 to 5)
                )
            )
            val vmStore = androidx.lifecycle.ViewModelStore()
            val ledger = AhLedgerMarket(context, http, ioDispatcher = dispatcher) { nowMs }
            val vm = MaruViewModel(
                repository = repo,
                marketClient = com.example.data.SaddlebagAndNewsClient(httpClient = http, ioDispatcher = dispatcher),
                personalStore = personal,
                blizzardApiClient = BlizzardApiClient(),
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                ledger = ledger,
                marketHistoryStore = historyStore
            )
            vmStore.put("vm", vm)

            val collector = backgroundScope.launch { vm.uiState.collect {} }
            testScheduler.runCurrent()
            assertNotNull(vm.uiState.value.activeCharacter)

            val prevRev = vm.uiState.value.marketHistoryRevision
            vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
            advanceUntilIdle()
            assertTrue(vm.uiState.value.marketHistoryRevision > prevRev)

            // 1. Heart of the Wild (10286) & bid-only Devilsaur Leggings (15062) record ZERO buyout chart points
            val heartHistory = vm.loadItemPriceHistory(10286)
            assertTrue(heartHistory == null || heartHistory.observations.isEmpty())
            assertNull(heartHistory?.latestQuote)
            val leggingsHistory = vm.loadItemPriceHistory(15062)
            assertTrue(leggingsHistory == null || leggingsHistory.observations.isEmpty())

            // Paired real-buyout items DO record buyout chart points
            val eelHistory = vm.loadItemPriceHistory(13422)
            assertNotNull(eelHistory)
            assertEquals(1, eelHistory!!.observations.size)
            assertEquals(19_200L, eelHistory.observations.single().unitPriceCopper)
            val gauntletsHistory = vm.loadItemPriceHistory(15063)
            assertNotNull(gauntletsHistory)
            assertEquals(1, gauntletsHistory!!.observations.size)
            assertEquals(180_000L, gauntletsHistory.observations.single().unitPriceCopper)

            // 2. No crafting recommendation based on 72000 bid-only Heart of the Wild; Stonescale Oil works normally
            val crafts = vm.uiState.value.craftGoldOpportunities
            val livingAction = crafts.first { it.spec.finishedItemId == 20008 }
            assertNull(livingAction.estimatedEconomicMarginCopper)
            assertNull(livingAction.markedGain)
            val stonescaleOil = crafts.first { it.spec.finishedItemId == 13423 }
            assertNotNull(stonescaleOil.estimatedEconomicMarginCopper)
            assertNotNull(stonescaleOil.markedGain)

            val heartDecision = rankMaterials(
                ids = setOf(10286),
                eligible = crafts.filter { it.spec.profession == "Alchemy" },
                book = emptyList(),
                profile = personal.state.value.professionProfiles[hero.id]
            ).single()
            assertEquals(MaterialVerdict.UNKNOWN, heartDecision.verdict)

            val eelDecision = rankMaterials(
                ids = setOf(13422),
                eligible = crafts.filter { it.spec.profession == "Alchemy" },
                book = emptyList(),
                profile = personal.state.value.professionProfiles[hero.id]
            ).single()
            assertTrue(eelDecision.verdict != MaterialVerdict.UNKNOWN)

            // 3. No buy-now gear recommendation from bid-only 15062 (both scoreCatalogAhGearOffers and AuctionUpgradeScan.run)
            val catalogScan = scoreCatalogAhGearOffers(
                character = hero,
                config = SimConfig(leveling = false, bossLevelDelta = 0),
                saved = null,
                intent = CharacterPlayIntent.AUTO,
                marketItems = vm.uiState.value.marketItems,
                observedFallbackMs = nowMs
            )
            assertNotNull(catalogScan)
            assertFalse(catalogScan!!.offers.any { it.item.itemId == 15062 })
            assertFalse(catalogScan.unverifiedOffers.any { it.item.itemId == 15062 })
            assertTrue(catalogScan.offers.any { it.item.itemId == 15063 && it.ahPriceCopper == 180_000L })

            // Direct SQLite AuctionUpgradeScan.run() path (reads LedgerTable directly)
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
                db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
                db.execSQL(
                    """
                    CREATE TABLE items (
                        id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Rare',
                        item_level INTEGER, required_level INTEGER,
                        item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                        slot TEXT DEFAULT '', is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
                        strength REAL DEFAULT 0, agility REAL DEFAULT 0, stamina REAL DEFAULT 0,
                        intellect REAL DEFAULT 0, spirit REAL DEFAULT 0, attack_power REAL DEFAULT 0,
                        ranged_attack_power REAL DEFAULT 0, spell_damage REAL DEFAULT 0, spell_power REAL DEFAULT 0,
                        healing REAL DEFAULT 0, mp5 REAL DEFAULT 0, armor REAL DEFAULT 0, bonus_armor REAL DEFAULT 0,
                        hit REAL DEFAULT 0, crit REAL DEFAULT 0, haste REAL DEFAULT 0, dps REAL DEFAULT 0,
                        dps_approx REAL DEFAULT 0, speed REAL DEFAULT 0, estimated REAL DEFAULT 0,
                        hidden REAL DEFAULT 0, junk REAL DEFAULT 0, effects TEXT DEFAULT '',
                        other_stats TEXT DEFAULT '', item_set TEXT DEFAULT '',
                        defense REAL DEFAULT 0, dodge REAL DEFAULT 0, parry REAL DEFAULT 0,
                        block REAL DEFAULT 0, block_value REAL DEFAULT 0, expertise REAL DEFAULT 0,
                        fire_res REAL DEFAULT 0, frost_res REAL DEFAULT 0, nature_res REAL DEFAULT 0,
                        shadow_res REAL DEFAULT 0, arcane_res REAL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Leather', 1)")
                db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, attack_power, hit, crit) VALUES (15062, 'Devilsaur Leggings', 3, 'Rare', 60, 55, 'Armor', 'Leather', 7, 'LEGS', 12, 46, 10, 14)")
                db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, attack_power, hit, crit) VALUES (15063, 'Devilsaur Gauntlets', 3, 'Rare', 58, 53, 'Armor', 'Leather', 10, 'HANDS', 9, 28, 10, 14)")
            }
            val directScan = AuctionUpgradeScan(context, ledger).run(
                character = hero,
                config = SimConfig(leveling = false, bossLevelDelta = 0),
                refresh = false
            )
            assertNotNull(directScan)
            assertFalse(directScan!!.offers.any { it.item.itemId == 15062 })
            assertTrue(directScan.offers.any { it.item.itemId == 15063 && it.ahPriceCopper == 180_000L })

            collector.cancel()
            vmStore.clear()
        } finally {
            dbFile.delete()
            context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
            File(context.filesDir, "auction-scans").deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun earlierGenuineBuyout_preservesOriginalTimestampWhenSubsequentScanIsBidOnly() = runTest {
        val dispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        File(context.filesDir, "auction-scans").deleteRecursively()
        try {
            val t1Sec = 1_796_547_600L // 09:00Z
            val t1Ms = t1Sec * 1000L
            val t2Sec = t1Sec + 3L * 3600L // 12:00Z
            val t2Ms = t2Sec * 1000L
            var nowMs = t1Ms + 1_000L
            var payload = """
                |AHL1|forever/normal/horde/eu|$t1Sec|3
                |10286:52000:50000:6:::::
                |15062:195000:200000:2:::::
                |13465:11000:11000:15:::::
            """.trimMargin()
            val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val req = chain.request()
                val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toResponseBody()).build()
            }.build()

            val historyStore = InMemoryMarketHistoryStore()
            val hero = testCharacter()
            val repo = AhTestRepo(listOf(hero), hero.id)
            val personal = InMemoryPersonalStore()
            val vmStore = androidx.lifecycle.ViewModelStore()
            val ledger = AhLedgerMarket(context, http, ioDispatcher = dispatcher) { nowMs }
            val vm = MaruViewModel(
                repository = repo,
                marketClient = com.example.data.SaddlebagAndNewsClient(httpClient = http, ioDispatcher = dispatcher),
                personalStore = personal,
                blizzardApiClient = BlizzardApiClient(),
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                ledger = ledger,
                marketHistoryStore = historyStore
            )
            vmStore.put("vm", vm)

            val collector = backgroundScope.launch { vm.uiState.collect {} }
            testScheduler.runCurrent()
            assertNotNull(vm.uiState.value.activeCharacter)

            fun runSync() {
                val prevRev = vm.uiState.value.marketHistoryRevision
                vm.refreshMarketAndNews(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
                advanceUntilIdle()
                assertTrue(vm.uiState.value.marketHistoryRevision > prevRev)
            }

            // Scan 1: genuine buyout 50_000c for 10286 and 200_000c for 15062
            runSync()
            val heartHist1 = vm.loadItemPriceHistory(10286)!!
            assertEquals(1, heartHist1.observations.size)
            assertEquals(50_000L, heartHist1.observations.single().unitPriceCopper)
            assertEquals(t1Ms, heartHist1.observations.single().observedAtEpochMs)

            // Scan 2 (+3h): 10286 is now bid-only 72000c (no buyout), 15062 is bid-only 72000c (no buyout), 13465 updated to 12500c
            nowMs = t2Ms + 1_000L
            payload = """
                |AHL1|forever/normal/horde/eu|$t2Sec|3
                |10286:72000:0:4:::::
                |15062:72000:0:1:::::
                |13465:12500:12500:18:::::
            """.trimMargin()
            runSync()

            // History for 10286 MUST still have 1 observation at original timestamp t1Ms (50_000L), zero new points for 72_000L
            val heartHist2 = vm.loadItemPriceHistory(10286)!!
            assertEquals(1, heartHist2.observations.size)
            assertEquals(50_000L, heartHist2.observations.single().unitPriceCopper)
            assertEquals(t1Ms, heartHist2.observations.single().observedAtEpochMs)

            // Paired 13465 receives the genuine t2 observation
            val sageHist2 = vm.loadItemPriceHistory(13465)!!
            assertEquals(2, sageHist2.observations.size)
            assertEquals(listOf(t1Ms, t2Ms), sageHist2.observations.map { it.observedAtEpochMs })

            // Market state preserves 50_000L & original t1Ms while marking stale and tracking current bid 72_000L
            val heartSnap = vm.uiState.value.marketItems.getValue(10286)
            assertEquals(50_000L, heartSnap.minBuyoutCopper)
            assertEquals(t1Ms, heartSnap.observedAtEpochMs)
            assertEquals(72_000L, heartSnap.bidCopper)
            assertTrue(heartSnap.isStale)
            assertTrue(heartSnap.isCarriedForward)
            assertFalse(heartSnap.isFreshVerifiedUnitBuyoutFor(WowRegion.EU, WowRuleset.Normal))

            // Carried-forward stale quote for 15062 must NOT count as a buy-now gear offer
            val catalogScan = scoreCatalogAhGearOffers(
                character = hero,
                config = SimConfig(leveling = false, bossLevelDelta = 0),
                saved = null,
                intent = CharacterPlayIntent.AUTO,
                marketItems = vm.uiState.value.marketItems,
                observedFallbackMs = nowMs
            )
            assertTrue(catalogScan == null || catalogScan.offers.none { it.item.itemId == 15062 })

            collector.cancel()
            vmStore.clear()
        } finally {
            context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
            File(context.filesDir, "auction-scans").deleteRecursively()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun marketScreenAndPriceHistoryChart_displayBidOnlyLabelAndKeepOneWeekDefault() {
        val nowMs = 1_800_000_000_000L
        val bidOnlyHeart = MarketItemSnapshot(
            itemId = 10286,
            name = "Heart of the Wild",
            category = "Trade Goods",
            rarity = ItemRarity.COMMON,
            minBuyoutCopper = null,
            marketAvg7dCopper = null,
            quantity = 4,
            volatilityPct = null,
            pctVsAvg = null,
            dealScore = null,
            provenance = QuoteProvenance.UNOBSERVED,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = nowMs,
            isStale = false,
            isCarriedForward = false,
            sourceLabel = "AHledger (bid only · no buyout)",
            bidCopper = 72_000L
        )
        val realBuyoutEel = freshQuote(13422, "Stonescale Eel", 19_200L, nowMs)
        val uiState = com.example.ui.MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItems = mapOf(10286 to bidOnlyHeart, 13422 to realBuyoutEel),
            marketLastSyncedMs = nowMs
        )

        val sheetData = buildUnifiedItemSheetData(
            itemId = 10286,
            uiState = uiState,
            priceHistory = null,
            showPriceHistory = true,
            nowMs = nowMs
        )
        var showSheet by mutableStateOf(false)
        composeRule.setContent {
            MaruTheme {
                if (!showSheet) {
                    AuctionsScreen(
                        uiState = uiState,
                        onRefreshMarket = {},
                        onInspectMarketItem = {}
                    )
                } else {
                    MaruItemDetailSheetContent(
                        data = sheetData,
                        showCompare = false,
                        onToggleCompare = {},
                        onClose = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(10286)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_item_card_10286").assertTextContains("BID ONLY · NO BUYOUT", substring = true)
        composeRule.onNodeWithTag("market_item_card_10286").assertTextContains("Bid only · no buyout", substring = true)
        composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(13422)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_item_card_13422").assertTextContains("Stonescale Eel", substring = true)

        showSheet = true
        composeRule.waitForIdle()
        // One-week (1W) remains the default period
        composeRule.onNodeWithTag("price_history_period_1w").performScrollTo().assertIsSelected()
        // Bid-only 72000c must never render as the buyout chart's latest observed buyout price
        composeRule.onNodeWithTag("item_price_history_latest_price").performScrollTo().assertTextContains("No observed price yet", substring = true)
        composeRule.onNodeWithTag("item_price_history_empty_message").performScrollTo().assertTextContains("No price observations saved yet.", substring = true)
        composeRule.onNodeWithText("Bid only · no buyout", substring = true).performScrollTo().assertIsDisplayed()
    }
}

private class AhTestRepo(
    characters: List<ForeverCharacter>,
    activeId: String?
) : com.example.data.MaruRepository {
    private val prefs = kotlinx.coroutines.flow.MutableStateFlow<com.example.domain.UserPreferences?>(
        com.example.domain.UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
    )
    private val chars = kotlinx.coroutines.flow.MutableStateFlow(characters)
    private val sims = kotlinx.coroutines.flow.MutableStateFlow<List<com.example.domain.SimProfileDoc>>(emptyList())

    override fun observePreferences(userId: String) = prefs
    override fun observeCharacters(userId: String) = chars
    override fun observeSimProfiles(userId: String) = sims
    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        prefs.value = com.example.domain.UserPreferences(
            "local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId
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
        fightStyle: com.example.domain.FightStyle,
        fightDurationSec: Int,
        buffFlags: List<String>,
        simulatedDps: Double,
        overrideSlot: String?,
        overrideItemId: Int?
    ): Result<Unit> = Result.success(Unit)
}
