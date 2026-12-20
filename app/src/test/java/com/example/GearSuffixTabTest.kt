package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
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
            listOf(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeSortOrder.LARGEST_GAIN),
            GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.AH)
        )
        assertFalse(GearUpgradeSortOrder.entries.any { it.name == "LOWEST_GOLD" || it.label.equals("Lowest gold", ignoreCase = true) })
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.AH))
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.SUFFIX))
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.DUNGEONS))
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeBrowser.defaultSortOrder(GearUpgradeSourceFilter.ALL))
        assertEquals(
            GearUpgradeSortOrder.LARGEST_GAIN,
            GearUpgradeBrowser.effectiveSortOrder(GearUpgradeSourceFilter.SUFFIX, GearUpgradeSortOrder.BEST_VALUE)
        )
        val decoded = GearUpgradeBrowser.decodeSortOrdersBySource(
            "AH=LOWEST_GOLD,SUFFIX=BEST_VALUE,DUNGEONS=LOWEST_GOLD,ALL=LARGEST_GAIN"
        )
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, decoded[GearUpgradeSourceFilter.AH])
        assertEquals(GearUpgradeSortOrder.LARGEST_GAIN, decoded[GearUpgradeSourceFilter.SUFFIX])
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, decoded[GearUpgradeSourceFilter.DUNGEONS])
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

        // Switch to All -> keeps its own default (pts / gold) without being overwritten by AH
        composeRule.onNodeWithTag("gear_source_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_sort_toggle")) and hasText("pts / gold"),
            useUnmergedTree = true
        ).assertIsDisplayed()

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

        // 3. Suffix cards keep roll info, omit pts / gold, and show Base market / Median / 7d avg reference prices
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10255"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_offer_verdict_10255")) and hasText("Unverified roll"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_random_suffix_best_roll_10255") and hasText("Possible roll: +10 Str, +10 Int"),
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
}
