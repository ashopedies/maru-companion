package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import com.example.data.AhLedgerMarket
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearMarketComparison
import com.example.domain.GearPriceComparisonVerdict
import com.example.domain.GearSlot
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemAcquireType
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.ui.MaruUiState
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearMarketComparisonTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nowMs = 1_766_188_800_000L
    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs
    private val euNormalHordeKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)

    private fun verifiedMarketSnapshot(
        itemId: Int,
        name: String,
        priceCopper: Long,
        observedAtMs: Long = nowMs - 15L * 60_000L,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.Normal,
        provenance: QuoteProvenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        isStale: Boolean = false,
        isCarriedForward: Boolean = false,
        isBidOnly: Boolean = false,
        sourceLabel: String = "AHledger"
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Armor",
        rarity = ItemRarity.RARE,
        minBuyoutCopper = if (isBidOnly) null else priceCopper,
        marketAvg7dCopper = null,
        quantity = 2,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = provenance,
        observedRegion = region,
        observedRuleset = ruleset,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        isCarriedForward = isCarriedForward,
        sourceLabel = sourceLabel,
        bidCopper = if (isBidOnly) priceCopper else null
    )

    private fun multiDayHistory(
        itemId: Int,
        pricesByDaysAgo: List<Pair<Int, Long>>,
        marketKey: String = euNormalHordeKey
    ): ItemPriceHistoryRecord = ItemPriceHistoryRecord(
        marketKey = marketKey,
        marketLabel = "EU Normal · Horde",
        itemId = itemId,
        priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
        observations = pricesByDaysAgo.mapIndexed { idx, (daysAgo, copper) ->
            HistoricalPricePoint(
                observedAtEpochMs = nowMs - daysAgo * dayMs,
                snapshotKey = "snap_${itemId}_${daysAgo}_$idx",
                unitPriceCopper = copper,
                listedQuantity = 2
            )
        }
    )

    @Test
    fun belowAboveAndNearMedian_formatsPercentagesAndCompactVisibilityAccurately() {
        val itemId = 13001
        val itemName = "Devilsaur Gauntlets"
        // Multi-day prior observations across 4 days: median = 4g 20s (42_000c)
        val history = multiDayHistory(
            itemId = itemId,
            pricesByDaysAgo = listOf(
                5 to 40_000L,
                4 to 42_000L,
                3 to 42_000L,
                1 to 44_000L
            )
        )

        // 24% below median: 3g 20s vs 4g 20s -> -23.8% -> "24% below 7-day median"
        val below = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L),
            history = history,
            nowMs = nowMs
        )
        assertNotNull(below)
        assertEquals(GearPriceComparisonVerdict.BELOW_MEDIAN, below!!.verdict)
        assertEquals("24% below 7-day median", below.compactCardLabel)
        assertEquals("24% below 7-day median", below.expandedHeadline)
        assertEquals("-24%", below.formattedPercentDifference())
        assertEquals(4, below.comparableObservationCount)
        assertEquals(4, below.distinctDayCount)

        // 18% above median: 4g 95s 60c vs 4g 20s -> +18% -> "18% above 7-day median"
        val above = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 49_560L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 49_560L),
            history = history,
            nowMs = nowMs
        )
        assertNotNull(above)
        assertEquals(GearPriceComparisonVerdict.ABOVE_MEDIAN, above!!.verdict)
        assertEquals("18% above 7-day median", above.compactCardLabel)
        assertEquals("+18%", above.formattedPercentDifference())

        // Near usual price: 4g 30s vs 4g 20s -> +2.4% -> omitted from compact card, shown in expanded details
        val near = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 43_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 43_000L),
            history = history,
            nowMs = nowMs
        )
        assertNotNull(near)
        assertEquals(GearPriceComparisonVerdict.NEAR_MEDIAN, near!!.verdict)
        assertNull("Ordinary prices stay quiet on compact cards", near.compactCardLabel)
        assertEquals("Near usual price", near.expandedHeadline)
    }

    @Test
    fun sparseObservations_andInsufficientHistory_handledHonestly() {
        val itemId = 13002
        val itemName = "Krol Blade"

        // 0 observations -> omit quietly
        val empty = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 300_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 300_000L),
            history = multiDayHistory(itemId, emptyList()),
            nowMs = nowMs
        )
        assertNull(empty)

        // 1 observation -> honest sparse comparison ("Previously observed at 4g 20s")
        val oneObs = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L),
            history = multiDayHistory(itemId, listOf(2 to 42_000L)),
            nowMs = nowMs
        )
        assertNotNull(oneObs)
        assertEquals(GearPriceComparisonVerdict.SPARSE_HISTORY, oneObs!!.verdict)
        assertEquals("Previously observed at 4g 20s", oneObs.compactCardLabel)
        assertEquals("Previously observed at 4g 20s", oneObs.expandedHeadline)
        assertEquals(1, oneObs.comparableObservationCount)

        // 2 observations across 2 days -> still sparse (below 3-sample median minimum)
        val twoObs = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L),
            history = multiDayHistory(itemId, listOf(4 to 40_000L, 2 to 44_000L)),
            nowMs = nowMs
        )
        assertNotNull(twoObs)
        assertEquals(GearPriceComparisonVerdict.SPARSE_HISTORY, twoObs!!.verdict)
        assertEquals("Previously observed at 4g 20s", twoObs.compactCardLabel)

        // 3 observations across 3 distinct days -> sufficient for 7-day median
        val threeObsAcrossDays = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L),
            history = multiDayHistory(itemId, listOf(5 to 40_000L, 3 to 42_000L, 1 to 44_000L)),
            nowMs = nowMs
        )
        assertNotNull(threeObsAcrossDays)
        assertEquals(GearPriceComparisonVerdict.BELOW_MEDIAN, threeObsAcrossDays!!.verdict)
        assertEquals("24% below 7-day median", threeObsAcrossDays.compactCardLabel)
    }

    @Test
    fun excludesCurrentObservationFromOwnBaseline_andDeduplicatesRepeatedSyncs() {
        val itemId = 13003
        val itemName = "Freezing Band"
        val currentTs = nowMs - 10L * 60_000L

        // History includes the current 32_000c observation PLUS 3 prior observations at 50_000c
        val historyWithCurrentIncluded = ItemPriceHistoryRecord(
            marketKey = euNormalHordeKey,
            marketLabel = "EU Normal · Horde",
            itemId = itemId,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            observations = listOf(
                HistoricalPricePoint(nowMs - 5L * dayMs, "s1", 50_000L),
                HistoricalPricePoint(nowMs - 3L * dayMs, "s2", 50_000L),
                HistoricalPricePoint(nowMs - 1L * dayMs, "s3", 50_000L),
                // Current observation already written during the latest sync!
                HistoricalPricePoint(currentTs, "s_current", 32_000L)
            )
        )
        val cmp = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L, observedAtMs = currentTs),
            history = historyWithCurrentIncluded,
            currentObservedAtMs = currentTs,
            currentSnapshotKey = "s_current",
            nowMs = nowMs
        )
        assertNotNull(cmp)
        assertEquals("Current observation must be excluded from its own baseline", 3, cmp!!.comparableObservationCount)
        assertEquals(50_000L, cmp.baselineCopper)
        assertEquals("36% below 7-day median", cmp.compactCardLabel)

        // Repeated rapid syncs on a single day must deduplicate and NOT qualify as a 7-day median
        val singleSessionDuplicates = ItemPriceHistoryRecord(
            marketKey = euNormalHordeKey,
            marketLabel = "EU Normal · Horde",
            itemId = itemId,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            observations = listOf(
                HistoricalPricePoint(nowMs - 2L * dayMs, "dup_1", 50_000L),
                HistoricalPricePoint(nowMs - 2L * dayMs + 5L * 60_000L, "dup_2", 50_000L),
                HistoricalPricePoint(nowMs - 2L * dayMs + 10L * 60_000L, "dup_3", 50_000L),
                HistoricalPricePoint(nowMs - 2L * dayMs + 10L * 60_000L, "dup_3", 50_000L)
            )
        )
        val deduped = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = itemName,
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, itemName, 32_000L, observedAtMs = currentTs),
            history = singleSessionDuplicates,
            nowMs = nowMs
        )
        assertNotNull(deduped)
        assertEquals(1, deduped!!.comparableObservationCount)
        assertEquals(GearPriceComparisonVerdict.SPARSE_HISTORY, deduped.verdict)
        assertEquals("Previously observed at 5g", deduped.compactCardLabel)
    }

    @Test
    fun rejectsStaleInvalidBidOnlyCarriedForwardZeroDifferentMarketAndMismatchedSuffix() {
        val itemId = 13004
        val validHistory = multiDayHistory(itemId, listOf(5 to 50_000L, 3 to 50_000L, 1 to 50_000L))

        // Zero / missing price
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 0L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                history = validHistory,
                nowMs = nowMs
            )
        )

        // Bid-only quote
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Ironfeather Shoulders", 30_000L, isBidOnly = true),
                history = validHistory,
                nowMs = nowMs
            )
        )

        // Stale quote flag & stale timestamp (> 24h old)
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Ironfeather Shoulders", 30_000L, isStale = true),
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Ironfeather Shoulders", 30_000L, observedAtMs = nowMs - 26L * hourMs),
                history = validHistory,
                nowMs = nowMs
            )
        )

        // Carried-forward & unverified & avg-reference sources
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Ironfeather Shoulders", 30_000L, isCarriedForward = true),
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Ironfeather Shoulders", 30_000L, provenance = QuoteProvenance.PROVIDER_UNVERIFIED),
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(
                    itemId,
                    "Ironfeather Shoulders",
                    30_000L,
                    sourceLabel = "${AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX} 7d"
                ),
                history = validHistory,
                nowMs = nowMs
            )
        )

        // Different market identities (US vs EU, Alliance vs Horde, Hardcore vs Normal)
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.US,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.ALLIANCE,
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Ironfeather Shoulders",
                currentPriceCopper = 30_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Hardcore,
                faction = WowFaction.HORDE,
                history = validHistory,
                nowMs = nowMs
            )
        )

        // Random suffix safety: never compare "Gloves of the Wolf" against unsuffixed "Gloves" or "Gloves of the Bear"
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Gloves of the Wolf",
                currentPriceCopper = 32_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Gloves", 32_000L),
                history = validHistory,
                nowMs = nowMs
            )
        )
        assertNull(
            GearMarketComparison.evaluate(
                itemId = itemId,
                itemName = "Gloves of the Wolf",
                currentPriceCopper = 32_000L,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = verifiedMarketSnapshot(itemId, "Gloves of the Bear", 32_000L),
                history = validHistory,
                nowMs = nowMs
            )
        )
        // Exact suffix match IS comparable
        val exactSuffix = GearMarketComparison.evaluate(
            itemId = itemId,
            itemName = "Gloves of the Wolf",
            currentPriceCopper = 32_000L,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = verifiedMarketSnapshot(itemId, "Gloves of the Wolf", 32_000L),
            history = validHistory,
            nowMs = nowMs
        )
        assertNotNull(exactSuffix)
        assertEquals("36% below 7-day median", exactSuffix!!.compactCardLabel)
    }

    @Test
    fun simScreenAndItemSheet_renderCompactBargainCueAndExpandedBreakdown() {
        val hero = ForeverCharacter(
            id = "hero_drug",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 57,
            averageItemLevel = 50,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HANDS,
                    itemId = 10001,
                    name = "Worn Mail Gloves",
                    itemLevel = 44,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(strength = 4.0, stamina = 4.0, armor = 120.0)
                )
            )
        )
        val bargainItem = CatalogItem(
            itemId = 15063,
            name = "Devilsaur Gauntlets",
            slot = GearSlot.HANDS,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(stamina = 9.0, attackPower = 28.0, critPct = 1.0, armor = 103.0)
        )
        val offer = UpgradeCandidateResult(
            item = bargainItem,
            currentItemName = "Worn Mail Gloves",
            metricDelta = 24.0,
            pctGain = 14.5,
            metricUnit = "pts",
            longevityLabel = "Attack Power +28.0 pts",
            ahPriceCopper = 32_000L,
            copperPerDps = null,
            equippedScore = 100.0,
            candidateScore = 124.0
        )
        val snap = verifiedMarketSnapshot(15063, "Devilsaur Gauntlets", 32_000L)
        val history = multiDayHistory(15063, listOf(5 to 40_000L, 3 to 42_000L, 1 to 44_000L))
        val scan = UpgradeScanResult(
            observed = nowMs - 15L * 60_000L,
            scored = 1,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(offer),
            refreshFailed = false,
            profileLabel = "Enhancement Shaman",
            allRankedOffers = listOf(offer)
        )

        val state = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            simResult = com.example.domain.SimEngine.simulate(hero, com.example.domain.SimConfig()),
            marketItems = mapOf(15063 to snap),
            marketHistoriesByItemId = mapOf(15063 to history),
            isLiveMarketApi = true,
            ahUpgradeScan = scan,
            isAhUpgradeScanFromFullIndex = true
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SimScreen(
                    uiState = state,
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    onToggleWatchItem = {},
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToKey("ah_15063")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_price_comparison_15063", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("24% below 7-day median", substring = true)

        // Tap the card -> Compare sheet shows full breakdown
        composeRule.onNodeWithTag("gear_upgrade_card_15063", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compare_market_comparison", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_market_comparison_samples", useUnmergedTree = true)
            .assertTextContains("3 comparable observations", substring = true)

        // Also verify expanded Item Sheet (both Item Facts and Swap Comparison) explains all fields
        val sheetData = buildUpgradeOfferSheetData(
            offer = offer,
            character = hero,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = nowMs - 15L * 60_000L,
            profileLabel = "Enhancement Shaman",
            marketItem = snap,
            priceHistory = history,
            showPriceHistory = true,
            nowMs = nowMs
        )
        assertNotNull(sheetData.marketQuote?.marketComparison)
        assertNotNull(sheetData.swapComparison?.marketComparison)
        assertTrue(sheetData.marketQuote!!.marketComparison!!.observationsSummary().contains("3 comparable observations"))
    }
}
