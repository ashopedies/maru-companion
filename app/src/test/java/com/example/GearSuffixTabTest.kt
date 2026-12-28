package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearCategoryFilter
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.QuoteProvenance
import com.example.domain.RandomSuffixRollConfidence
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearSuffixTabTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun testShaman(level: Int = 53): ForeverCharacter = ForeverCharacter(
        id = "suffix_test_shaman",
        name = "Drug",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 46,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.FINGER1,
                itemId = 1902,
                name = "Band of Dust",
                itemLevel = 40,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(stamina = 3.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.HANDS,
                itemId = 1903,
                name = "Worn Mail Gloves",
                itemLevel = 38,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(armor = 95.0, strength = 2.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 1904,
                name = "Worn Mail Helm",
                itemLevel = 38,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(armor = 110.0, stamina = 2.0)
            )
        )
    )

    @Test
    fun ahLedgerMarket_surfacesMarketValueCopper_withoutAlteringBuyoutOrAvg7d() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
        val observedSec = 1_796_570_085L
        val nowMs = observedSec * 1000L + 1_000L
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val payload = "AHL1|forever/normal/horde/eu|$observedSec|1\n" +
            "10255:4375:3900:4:6000:5200:2500:12000:40"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val market = AhLedgerMarket(context, http) { nowMs }
        val bundle = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        val snap = bundle.items.getValue(10255)
        assertEquals(3_900L, snap.minBuyoutCopper)
        assertEquals(4_375L, snap.marketValueCopper)
        assertEquals(6_000L, snap.marketAvg7dCopper)
    }

    @Test
    fun gearUpgradeBrowser_separatesSuffixFromAh_omitsPtsPerGold_andDefaultsSuffixSortToScore() {
        val shaman = testShaman()
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val scorer = gearScoreFor(shaman, config, saved = null)
        val equippedBySlot = shaman.equippedItems.associateBy { it.slot }

        val fixedRing = CatalogItem(
            itemId = 1447,
            name = "Ring of Saviors",
            slot = GearSlot.FINGER1,
            itemLevel = 56,
            requiredLevel = 51,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val suffixGloves = CatalogItem(
            itemId = 10255,
            name = "Blackforge Gauntlets",
            slot = GearSlot.HANDS,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Random suffix roll · check AH",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.MAIL,
            stats = CharacterStats(armor = 180.0, strength = 10.0, intellect = 10.0)
        )
        val namedSuffixCirclet = CatalogItem(
            itemId = 10258,
            name = "Elegant Circlet of the Gorilla",
            slot = GearSlot.HEAD,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.CLOTH,
            stats = CharacterStats(armor = 80.0, strength = 15.0, intellect = 15.0)
        )

        val fixedEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(fixedRing, "Band of Dust", 14.0, 20.0, "pts", "", 40_000L, null),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        val cheapLowerGainSuffix = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(
                item = suffixGloves,
                currentItemName = "Worn Mail Gloves",
                metricDelta = 12.0,
                pctGain = 18.0,
                metricUnit = "pts",
                longevityLabel = "Unverified roll · suffix not yet observed on Forever AH\nPossible roll: of the Gorilla · +10 Str, +10 Int",
                ahPriceCopper = 4_375L,
                copperPerDps = null,
                isRandomSuffixRollEstimate = true,
                randomSuffixConfidence = RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL,
                evaluatedSuffixLabel = "of the Gorilla",
                baseMarketCopper = 4_375L,
                baseMedianCopper = 6_000L
            ),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        val pricierHigherGainSuffix = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(
                item = namedSuffixCirclet,
                currentItemName = "Worn Mail Helm",
                metricDelta = 26.0,
                pctGain = 35.0,
                metricUnit = "pts",
                longevityLabel = "Strength +15, Intellect +15",
                ahPriceCopper = 200_000L,
                copperPerDps = null,
                baseMarketCopper = 8_500L,
                baseAvg7dCopper = 11_000L
            ),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )

        assertNotNull(fixedEntry.ptsPerGold)
        assertNull(cheapLowerGainSuffix.ptsPerGold)
        assertNull(pricierHigherGainSuffix.ptsPerGold)
        assertFalse(GearUpgradeBrowser.isSuffixEntry(fixedEntry))
        assertTrue(GearUpgradeBrowser.isSuffixEntry(cheapLowerGainSuffix))
        assertTrue(GearUpgradeBrowser.isSuffixEntry(pricierHigherGainSuffix))

        val pool = listOf(fixedEntry, cheapLowerGainSuffix, pricierHigherGainSuffix)

        val ahEntries = GearUpgradeBrowser.filterAndSortEntries(
            entries = pool,
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(listOf(1447), ahEntries.map { it.offer.item.itemId })

        val suffixEntries = GearUpgradeBrowser.filterAndSortEntries(
            entries = pool,
            sourceFilter = GearUpgradeSourceFilter.SUFFIX,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(
            "Suffix tab must exclude fixed AH items and sort by upgrade score (LARGEST_GAIN) rather than pts/g",
            listOf(10258, 10255),
            suffixEntries.map { it.offer.item.itemId }
        )

        assertEquals(
            listOf(GearUpgradeSortOrder.LARGEST_GAIN),
            GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.SUFFIX)
        )
        assertEquals(
            listOf(GearUpgradeSortOrder.LARGEST_GAIN),
            GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.DUNGEONS)
        )
        assertEquals(
            listOf(GearUpgradeSortOrder.LARGEST_GAIN),
            GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.ALL)
        )
        assertEquals(
            listOf(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeSortOrder.LARGEST_GAIN),
            GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.AH)
        )
        assertFalse(GearUpgradeSortOrder.entries.any { it.name == "LOWEST_GOLD" || it.label.equals("Lowest gold", ignoreCase = true) })
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.AH))
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.SUFFIX))
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.DUNGEONS))
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.ALL))
        assertFalse(GearUpgradeBrowser.showsSecondaryFilterBar(GearUpgradeSourceFilter.ALL))
        assertTrue(GearUpgradeBrowser.showsSecondaryFilterBar(GearUpgradeSourceFilter.AH))
        assertTrue(GearUpgradeBrowser.showsSecondaryFilterBar(GearUpgradeSourceFilter.SUFFIX))
        assertTrue(GearUpgradeBrowser.showsSecondaryFilterBar(GearUpgradeSourceFilter.DUNGEONS))
        assertEquals(
            GearUpgradeSortOrder.LARGEST_GAIN,
            GearUpgradeBrowser.effectiveSortOrder(GearUpgradeSourceFilter.SUFFIX, GearUpgradeSortOrder.BEST_VALUE)
        )
        assertEquals(
            GearUpgradeSortOrder.LARGEST_GAIN,
            GearUpgradeBrowser.effectiveSortOrder(GearUpgradeSourceFilter.ALL, GearUpgradeSortOrder.BEST_VALUE)
        )
        val decoded = GearUpgradeBrowser.decodeSortOrdersBySource(
            "AH=LOWEST_GOLD,SUFFIX=BEST_VALUE,DUNGEONS=LOWEST_GOLD,ALL=BEST_VALUE"
        )
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, decoded[GearUpgradeSourceFilter.AH])
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, decoded[GearUpgradeSourceFilter.SUFFIX])
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, decoded[GearUpgradeSourceFilter.DUNGEONS])
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, decoded[GearUpgradeSourceFilter.ALL])
    }

    @Test
    fun formatSuffixReferencePriceLine_formatsBaseMarketMedianAndAvg7dHonestly() {
        val withMarketAndMedian = GearUpgradeBrowser.formatSuffixReferencePriceLine(
            prices = GearUpgradeBrowser.SuffixReferencePrices(
                marketCopper = 4_375L,
                medianCopper = 6_000L,
                avg7dCopper = 5_800L,
                minBuyoutCopper = 3_900L
            )
        )
        assertEquals("Base market: 43s 75c · Median: 60s 0c", withMarketAndMedian)

        val withMarketAndAvg7d = GearUpgradeBrowser.formatSuffixReferencePriceLine(
            prices = GearUpgradeBrowser.SuffixReferencePrices(
                marketCopper = 8_500L,
                medianCopper = null,
                avg7dCopper = 11_000L,
                minBuyoutCopper = 7_500L
            ),
            quoteAgeLabel = "15m ago"
        )
        assertEquals("Base market: 85s 0c · 7d avg: 1g 10s · 15m ago", withMarketAndAvg7d)

        val fallbackBuyoutOnly = GearUpgradeBrowser.formatSuffixReferencePriceLine(
            prices = GearUpgradeBrowser.SuffixReferencePrices(
                marketCopper = null,
                medianCopper = null,
                avg7dCopper = null,
                minBuyoutCopper = 4_375L
            )
        )
        assertEquals("Base min buyout: 43s 75c", fallbackBuyoutOnly)
    }

    @Test
    fun simScreen_suffixTab_separatesFromAh_hidesPtsPerGold_andShowsMarketMedian() {
        val shaman = testShaman()
        val nowMs = 1_796_560_000_000L

        val fixedRing = CatalogItem(
            itemId = 1447,
            name = "Ring of Saviors",
            slot = GearSlot.FINGER1,
            itemLevel = 56,
            requiredLevel = 51,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val blackforgeGloves = CatalogItem(
            itemId = 10255,
            name = "Blackforge Gauntlets",
            slot = GearSlot.HANDS,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Unverified roll · suffix not confirmed on Forever AH",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.MAIL,
            stats = CharacterStats(armor = 180.0, strength = 10.0, intellect = 10.0)
        )
        val elegantCirclet = CatalogItem(
            itemId = 10258,
            name = "Elegant Circlet",
            slot = GearSlot.HEAD,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Unverified roll · suffix not confirmed on Forever AH",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.CLOTH,
            stats = CharacterStats(armor = 80.0, strength = 15.0, intellect = 15.0)
        )

        val fixedOffer = UpgradeCandidateResult(
            item = fixedRing,
            currentItemName = "Band of Dust",
            metricDelta = 14.6,
            pctGain = 22.0,
            metricUnit = "pts",
            longevityLabel = "Strength +8, Agility +8",
            ahPriceCopper = 40_000L,
            copperPerDps = null
        )
        val blackforgeOffer = UpgradeCandidateResult(
            item = blackforgeGloves,
            currentItemName = "Worn Mail Gloves",
            metricDelta = 14.0,
            pctGain = 18.0,
            metricUnit = "pts",
            longevityLabel = "Unverified roll · suffix not yet observed on Forever AH\nPossible roll: of the Gorilla · +10 Str, +10 Int\nAlso good: of the Tiger (+10 Str/+10 Agi)",
            ahPriceCopper = 4_375L,
            copperPerDps = null,
            isRandomSuffixRollEstimate = true,
            randomSuffixConfidence = RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL,
            evaluatedSuffixLabel = "of the Gorilla",
            baseMarketCopper = 4_375L,
            baseMedianCopper = 6_000L
        )
        val elegantOffer = UpgradeCandidateResult(
            item = elegantCirclet,
            currentItemName = "Worn Mail Helm",
            metricDelta = 26.0,
            pctGain = 35.0,
            metricUnit = "pts",
            longevityLabel = "Unverified roll · suffix not yet observed on Forever AH\nPossible roll: of the Gorilla · +15 Str, +15 Int",
            ahPriceCopper = 8_500L,
            copperPerDps = null,
            isRandomSuffixRollEstimate = true,
            randomSuffixConfidence = RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL,
            evaluatedSuffixLabel = "of the Gorilla",
            baseMarketCopper = 8_500L,
            baseAvg7dCopper = 11_000L
        )

        val market = mapOf(
            1447 to MarketItemSnapshot(
                itemId = 1447,
                name = "Ring of Saviors",
                category = "Armor",
                rarity = ItemRarity.RARE,
                minBuyoutCopper = 40_000L,
                marketAvg7dCopper = 45_000L,
                quantity = 2,
                volatilityPct = 5.0,
                pctVsAvg = -11.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs,
                sourceLabel = "AHledger"
            ),
            10255 to MarketItemSnapshot(
                itemId = 10255,
                name = "Blackforge Gauntlets",
                category = "Armor",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 3_900L,
                marketAvg7dCopper = 5_800L,
                quantity = 4,
                volatilityPct = null,
                pctVsAvg = null,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs,
                sourceLabel = "AHledger",
                marketValueCopper = 4_375L,
                marketMedianCopper = 6_000L
            )
        )
        val scan = UpgradeScanResult(
            observed = nowMs,
            scored = 12,
            positive = 1,
            skipReasons = mapOf("Random suffix / unfixed stats" to 2),
            offers = listOf(fixedOffer),
            refreshFailed = false,
            allRankedOffers = listOf(fixedOffer),
            unverifiedOffers = listOf(blackforgeOffer, elegantOffer),
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(shaman, config, market)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = shaman,
                                characters = listOf(shaman),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            currentEpochDay = 20_500L
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Tap AH tab -> defaults to pts / gold, omits Lowest gold, and retains its own chosen sort across tab switches
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("pts / gold"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_sort_toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(
            "Lowest gold must not appear in sort menu on AH",
            composeRule.onAllNodes(hasTestTag("gear_sort_option_LOWEST_GOLD"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Lowest gold text must not appear in sort menu on AH",
            composeRule.onAllNodes(hasText("Lowest gold"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("gear_sort_option_LARGEST_GAIN").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("Largest +pts"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Switch to All -> hides secondary filter/sort bar (unfiltered +pts view) and merges AH + Suffix items
        composeRule.onNodeWithTag("gear_source_all").performClick()
        composeRule.waitForIdle()
        assertTrue(
            "All tab must hide the secondary category filter bar",
            composeRule.onAllNodes(hasTestTag("gear_category_filters"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "All tab must hide the secondary sort toggle",
            composeRule.onAllNodes(hasTestTag("gear_sort_toggle"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasTestTag("gear_active_tab_summary") and hasText("All · +pts"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10258"))
        composeRule.onNodeWithTag("gear_upgrade_card_10258", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))

        // Switch back to AH -> restores AH's chosen Largest +pts, then set AH back to pts / gold
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("Largest +pts"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_sort_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_sort_option_BEST_VALUE").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("pts / gold"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_1447"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_1447")) and hasText("pts / gold", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_upgrade_card_10255"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_upgrade_card_10258"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // 2. Tap Suffix tab -> defaults sort to Largest +pts, hides pts / gold and Lowest gold, excludes fixed AH items
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_suffix").performClick()
        composeRule.waitForIdle()

        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("Largest +pts"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_sort_toggle").performClick()
        composeRule.waitForIdle()
        assertTrue(
            "pts / gold must not appear in sort menu on the Suffix tab",
            composeRule.onAllNodes(hasTestTag("gear_sort_option_BEST_VALUE"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            "Lowest gold must not appear in sort menu on the Suffix tab",
            composeRule.onAllNodes(hasTestTag("gear_sort_option_LOWEST_GOLD"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("gear_sort_option_LARGEST_GAIN").performClick()
        composeRule.waitForIdle()

        // Changing/confirming sort on Suffix must NOT overwrite AH's pts / gold selection
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("pts / gold"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_source_suffix").performClick()
        composeRule.waitForIdle()

        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_upgrade_card_1447"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // 3. Suffix cards drop "Unverified roll", mark "Possible roll" as not confirmed on AH, omit pts / gold, and show reference prices
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10255"))
        assertTrue(
            "Suffix cards must not display the redundant 'Unverified roll' badge",
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_10255")) and hasText("Unverified roll", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_offer_verdict_10255"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasTestTag("gear_random_suffix_best_roll_10255") and
                hasText("Possible roll (not confirmed on AH): +10 Str, +10 Int"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_random_suffix_runners_up_10255") and hasText("Also good: of the Tiger (+10 Str/+10 Agi)"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_suffix_reference_price_10255") and hasText("Base market: 43s 75c · Median: 60s 0c", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            "Suffix cards must omit pts / gold",
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_10255")) and hasText("pts / gold", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10258"))
        composeRule.onNode(
            hasTestTag("gear_suffix_reference_price_10258") and hasText("Base market: 85s 0c · 7d avg: 1g 10s", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            "Suffix cards must omit pts / gold",
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_10258")) and hasText("pts / gold", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun allTab_mergesAhSuffixAndDungeons_sortsByPointsGain_andFormatsAccurateCounts() {
        val shaman = testShaman()
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val scorer = gearScoreFor(shaman, config, saved = null)
        val equippedBySlot = shaman.equippedItems.associateBy { it.slot }

        val cheapAhRing = CatalogItem(
            itemId = 2001,
            name = "Simple Band",
            slot = GearSlot.FINGER1,
            itemLevel = 46,
            requiredLevel = 44,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 54,
            stats = CharacterStats(strength = 4.0, stamina = 4.0)
        )
        val suffixGloves = CatalogItem(
            itemId = 2002,
            name = "Brigade Gauntlets",
            slot = GearSlot.HANDS,
            itemLevel = 52,
            requiredLevel = 48,
            rarity = ItemRarity.UNCOMMON,
            armorType = ArmorType.MAIL,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 58,
            stats = CharacterStats(armor = 150.0, strength = 12.0, agility = 12.0)
        )
        val dungeonHelm = CatalogItem(
            itemId = 2003,
            name = "Helm of the Mountain",
            slot = GearSlot.HEAD,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.RARE,
            armorType = ArmorType.MAIL,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Blackrock Depths",
            bossOrQuestName = "Lord Roccor",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(armor = 220.0, strength = 16.0, agility = 10.0, stamina = 12.0)
        )

        val ahEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(
                item = cheapAhRing,
                currentItemName = "Band of Dust",
                metricDelta = 12.0,
                pctGain = 0.0, // Intentionally zero despite positive baseline to verify real % calculation
                metricUnit = "pts",
                longevityLabel = "",
                ahPriceCopper = 2_000L, // Very high pts/gold
                copperPerDps = 167L,
                equippedScore = 24.0,
                candidateScore = 36.0
            ),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        val suffixEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(
                item = suffixGloves,
                currentItemName = "Worn Mail Gloves",
                metricDelta = 48.0,
                pctGain = 0.0, // Intentionally zero to verify real % calculation
                metricUnit = "pts",
                longevityLabel = "Best roll: of the Tiger (+12 Str, +12 Agi) · Also good: of the Bear",
                ahPriceCopper = 50_000L,
                copperPerDps = null,
                equippedScore = 30.0,
                candidateScore = 78.0,
                isRandomSuffixRollEstimate = true,
                randomSuffixConfidence = RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL,
                baseMarketCopper = 50_000L
            ),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        val dungeonEntry = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = shaman,
            scorer = scorer,
            currentHit = null,
            catalog = listOf(dungeonHelm)
        ).single()

        // Verify evaluateOffer / wrap* computes real positive percentage gain when equippedScore > 0 and pctGain == 0.0
        assertTrue("Fixed AH entry must compute positive gainPercent", ahEntry.gainPercent > 0.0)
        assertTrue("Suffix entry must compute positive gainPercent", suffixEntry.gainPercent > 0.0)
        assertTrue("Dungeon entry must compute positive gainPercent", dungeonEntry.gainPercent > 0.0)

        val pool = listOf(ahEntry, suffixEntry, dungeonEntry)

        // All tab ignores categoryFilter/sortOrder, merges AH + Suffix + Dungeons, and sorts strictly by +pts descending
        val allMerged = GearUpgradeBrowser.filterAndSortEntries(
            entries = pool,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.WEAPONS,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        val expectedOrderByPoints = pool
            .sortedByDescending { it.displayedDelta }
            .map { it.offer.item.itemId }
        assertEquals(
            "All tab must include Dungeon, Suffix, and AH items sorted by raw +pts descending",
            expectedOrderByPoints,
            allMerged.map { it.offer.item.itemId }
        )
        assertTrue(allMerged[0].displayedDelta >= allMerged[1].displayedDelta)
        assertTrue(allMerged[1].displayedDelta >= allMerged[2].displayedDelta)

        // Count helpers accurately reflect active pool and capping
        assertEquals(
            3,
            GearUpgradeBrowser.countPositiveMatches(
                entries = pool,
                sourceFilter = GearUpgradeSourceFilter.ALL,
                categoryFilter = GearCategoryFilter.WEAPONS
            )
        )
        assertEquals(
            1,
            GearUpgradeBrowser.countPositiveMatches(
                entries = pool,
                sourceFilter = GearUpgradeSourceFilter.SUFFIX,
                categoryFilter = GearCategoryFilter.ALL
            )
        )
        assertEquals("0 upgrades", GearUpgradeBrowser.formatUpgradeCountSummary(0, 0))
        assertEquals("Top 1 upgrade", GearUpgradeBrowser.formatUpgradeCountSummary(1, 1))
        assertEquals("Top 3 upgrades", GearUpgradeBrowser.formatUpgradeCountSummary(3, 3))
        assertEquals("Top 18 of 24 upgrades", GearUpgradeBrowser.formatUpgradeCountSummary(18, 24))
    }

    @Test
    fun simScreen_allTabHeaderCountsAndGainBadges_stayConsistentAcrossTabsAndPoiseToggle() {
        val priest = ForeverCharacter(
            id = "wita_pargur_test_priest",
            name = "Wita Pargur",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.PRIEST,
            spec = "Shadow",
            level = 20,
            averageItemLevel = 16,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.LEGS,
                    itemId = 19101,
                    name = "Spellbinder Pants",
                    itemLevel = 12,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(intellect = 2.0, spirit = 1.0)
                ),
                EquippedSlotItem(
                    slot = GearSlot.CHEST,
                    itemId = 19102,
                    name = "Robe of Evocation",
                    itemLevel = 13,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(intellect = 2.0, stamina = 2.0)
                ),
                EquippedSlotItem(
                    slot = GearSlot.HANDS,
                    itemId = 19103,
                    name = "Frayed Cloth Gloves",
                    itemLevel = 11,
                    rarity = ItemRarity.COMMON,
                    stats = CharacterStats(stamina = 1.0)
                ),
                EquippedSlotItem(
                    slot = GearSlot.RANGED,
                    itemId = 19104,
                    name = "Greater Magic Wand",
                    itemLevel = 13,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(weaponDps = 17.5)
                ),
                EquippedSlotItem(
                    slot = GearSlot.FINGER1,
                    itemId = 19105,
                    name = "Depleted Ritual Band",
                    itemLevel = 12,
                    rarity = ItemRarity.COMMON,
                    stats = CharacterStats(spirit = 1.0)
                )
            )
        )
        val nowMs = 1_796_560_000_000L

        val simpleKilt = CatalogItem(
            itemId = 21001,
            name = "Simple Kilt",
            slot = GearSlot.LEGS,
            itemLevel = 15,
            requiredLevel = 14,
            rarity = ItemRarity.UNCOMMON,
            armorType = ArmorType.CLOTH,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Crafted",
            suitableClasses = setOf(WowClass.PRIEST),
            expectedOutscaleLevel = 24,
            stats = CharacterStats(intellect = 4.0, spirit = 5.0, armor = 28.0)
        )
        val greenWoolenVest = CatalogItem(
            itemId = 21002,
            name = "Green Woolen Vest",
            slot = GearSlot.CHEST,
            itemLevel = 17,
            requiredLevel = 15,
            rarity = ItemRarity.UNCOMMON,
            armorType = ArmorType.CLOTH,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Crafted",
            suitableClasses = setOf(WowClass.PRIEST),
            expectedOutscaleLevel = 25,
            stats = CharacterStats(intellect = 5.0, stamina = 4.0, spirit = 3.0, armor = 36.0)
        )
        val suffixGloves = CatalogItem(
            itemId = 21003,
            name = "Abjurer's Gloves",
            slot = GearSlot.HANDS,
            itemLevel = 20,
            requiredLevel = 18,
            rarity = ItemRarity.UNCOMMON,
            armorType = ArmorType.CLOTH,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.PRIEST),
            expectedOutscaleLevel = 28,
            stats = CharacterStats(intellect = 6.0, spirit = 6.0, spellPower = 12.0, armor = 24.0)
        )

        val fixedOffer1 = UpgradeCandidateResult(
            item = simpleKilt,
            currentItemName = "Spellbinder Pants",
            metricDelta = 15.0,
            pctGain = 0.0,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = 189L,
            copperPerDps = 13L
        )
        val fixedOffer2 = UpgradeCandidateResult(
            item = greenWoolenVest,
            currentItemName = "Robe of Evocation",
            metricDelta = 18.0,
            pctGain = 0.0,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = 530L,
            copperPerDps = 29L
        )
        val suffixOffer = UpgradeCandidateResult(
            item = suffixGloves,
            currentItemName = "Frayed Cloth Gloves",
            metricDelta = 42.0,
            pctGain = 0.0,
            metricUnit = "pts",
            longevityLabel = "Best roll: of the Owl (+6 Int, +6 Spi) · Also good: of Shadow Wrath (+12 SP)",
            ahPriceCopper = 12_500L,
            copperPerDps = null,
            isRandomSuffixRollEstimate = true,
            randomSuffixConfidence = RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL,
            baseMarketCopper = 12_500L,
            baseMedianCopper = 14_000L
        )
        val scan = UpgradeScanResult(
            observed = nowMs - 4 * 60 * 60 * 1000L,
            scored = 12,
            positive = 3,
            skipReasons = emptyMap(),
            offers = listOf(fixedOffer1, fixedOffer2),
            unverifiedOffers = listOf(suffixOffer),
            refreshFailed = false,
            profileLabel = "Priest · Leveling",
            totalListedEligible = 12
        )
        val market = mapOf(
            21001 to MarketItemSnapshot(
                itemId = 21001,
                name = "Simple Kilt",
                category = "Armor",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 189L,
                marketAvg7dCopper = 220L,
                quantity = 3,
                volatilityPct = 5.0,
                pctVsAvg = -14.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs - 4 * 60 * 60 * 1000L,
                sourceLabel = "AHledger"
            ),
            21002 to MarketItemSnapshot(
                itemId = 21002,
                name = "Green Woolen Vest",
                category = "Armor",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 530L,
                marketAvg7dCopper = 600L,
                quantity = 2,
                volatilityPct = 6.0,
                pctVsAvg = -12.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs - 4 * 60 * 60 * 1000L,
                sourceLabel = "AHledger"
            ),
            21003 to MarketItemSnapshot(
                itemId = 21003,
                name = "Abjurer's Gloves",
                category = "Armor",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 12_500L,
                marketAvg7dCopper = 13_500L,
                quantity = 4,
                volatilityPct = null,
                pctVsAvg = null,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs - 4 * 60 * 60 * 1000L,
                sourceLabel = "AHledger",
                marketValueCopper = 12_500L,
                marketMedianCopper = 14_000L
            )
        )
        val poisePkg = PoiseWeightPackage(
            addonVersion = "1.12.1",
            defaultsRevision = 4,
            scalesByClass = mapOf(
                WowClass.PRIEST to listOf(
                    PoiseScaleDefinition(
                        wowClass = WowClass.PRIEST,
                        key = "SHADOW",
                        name = "Shadow",
                        tab = 3,
                        leveling = true,
                        spell = true,
                        weights = mapOf(
                            "SPELL_POWER" to 1.0,
                            "INTELLECT" to 0.75,
                            "SPIRIT" to 0.6,
                            "STAMINA" to 0.4,
                            "WAND_DPS" to 2.2
                        )
                    )
                )
            )
        )

        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(priest, config, market)

        fun expectedSummary(
            usePoise: Boolean,
            source: GearUpgradeSourceFilter
        ): String {
            val selection = CharacterPoiseSelection(usePoiseWeights = usePoise, selectedScaleKey = null)
            val scorer = gearScoreFor(
                character = priest,
                config = config,
                saved = null,
                poisePackage = poisePkg,
                poiseSelection = selection
            )
            val equippedMap = priest.equippedItems.associateBy { it.slot }
            val ahEntries = listOf(fixedOffer1, fixedOffer2, suffixOffer).map { offer ->
                val eval = GearUpgradeBrowser.evaluateOffer(offer, scorer, equippedMap[offer.item.slot], null)
                val synced = offer.copy(
                    metricDelta = eval.deltaPoints,
                    pctGain = eval.gainPercent,
                    equippedScore = eval.equippedScore,
                    candidateScore = eval.candidateScore
                )
                GearUpgradeBrowser.wrapAhOffer(synced, scorer, equippedMap, null)
            }.filter { GearUpgradeBrowser.isPositiveUpgrade(it.displayedDelta, it.gainPercent) }
            val dungeonEntries = GearUpgradeBrowser.buildDungeonCatalogEntries(
                character = priest,
                scorer = scorer,
                currentHit = null,
                maxSoonLevels = 3,
                excludeItemIds = ahEntries.map { it.offer.item.itemId }.toSet()
            )
            val combined = ahEntries + dungeonEntries
            val displayed = GearUpgradeBrowser.filterAndSortEntries(
                entries = combined,
                sourceFilter = source,
                categoryFilter = GearCategoryFilter.ALL,
                sortOrder = GearUpgradeBrowser.defaultSortOrder(source)
            )
            val total = GearUpgradeBrowser.countPositiveMatches(
                entries = combined,
                sourceFilter = source,
                categoryFilter = GearCategoryFilter.ALL
            )
            return GearUpgradeBrowser.formatUpgradeCountSummary(displayed.size, total)
        }

        composeRule.setContent {
            var usePoise by remember { mutableStateOf(false) }
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = priest,
                                characters = listOf(priest),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market,
                                poisePackage = poisePkg,
                                activePoiseSelection = CharacterPoiseSelection(usePoiseWeights = usePoise)
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            onSetUsePoiseWeights = { usePoise = it },
                            currentEpochDay = 20_500L,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Default All tab: metadata row intact, exact Top N count, secondary filters hidden, AH + Suffix merged with +% badges
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_meta_header"))
        composeRule.onNode(
            hasTestTag("gear_upgrade_meta_row") and hasText("EU Normal · Horde · Leveling"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(expectedSummary(false, GearUpgradeSourceFilter.ALL), substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_category_filters"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_21003"))
        assertTrue(
            "Relative percentage should be moved out of collapsed Gear cards into expanded details",
            composeRule.onAllNodes(hasTestTag("gear_gain_pct_21003"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_delta_pts_21003")) and hasText("pts", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // 2. Switch to AH -> count updates accurately to AH count, secondary filters visible, +% badge shown
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasTestTag("gear_upgrade_meta_row") and hasText("EU Normal · Horde · Leveling"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(expectedSummary(false, GearUpgradeSourceFilter.AH), substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_category_filters", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_21001"))
        assertTrue(
            "Relative percentage should be moved out of collapsed AH Gear cards",
            composeRule.onAllNodes(hasTestTag("gear_gain_pct_21001"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_delta_pts_21001")) and hasText("pts", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // 3. Switch to Suffix -> count updates to Suffix count, metadata row stays visible, pts delta shown
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_suffix").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(expectedSummary(false, GearUpgradeSourceFilter.SUFFIX), substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_21003"))
        assertTrue(
            "Relative percentage should be moved out of collapsed Suffix Gear cards",
            composeRule.onAllNodes(hasTestTag("gear_gain_pct_21003"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_delta_pts_21003")) and hasText("pts", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // 4. Switch to Dungeons -> count updates to Dungeons count and metadata row remains consistent
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_dungeons").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasTestTag("gear_upgrade_meta_row") and hasText("EU Normal · Horde · Leveling"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(expectedSummary(false, GearUpgradeSourceFilter.DUNGEONS), substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // 5. Switch back to All, toggle Poise weights ON -> scorer badge & Top N count update cleanly
        composeRule.onNodeWithTag("gear_source_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_switch_poise_weights"))
        composeRule.onNodeWithTag("gear_switch_poise_weights").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_scoring_source_badge"))
        composeRule.onNode(
            hasTestTag("gear_scoring_source_badge") and hasText("Poise v1.12.1", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_meta_header"))
        composeRule.onNode(
            hasTestTag("gear_upgrade_meta_row") and hasText("EU Normal · Horde · Leveling"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(expectedSummary(true, GearUpgradeSourceFilter.ALL), substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }
}
