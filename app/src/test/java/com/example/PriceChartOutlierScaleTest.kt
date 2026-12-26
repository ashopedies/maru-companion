package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.PriceHistoryCoverage
import com.example.domain.PriceHistoryPeriod
import com.example.domain.computePricePeriodSummary
import com.example.ui.components.ItemPriceHistorySection
import com.example.ui.components.computeChartDisplayScale
import com.example.ui.components.formatOutlierRangeHint
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp-xxhdpi")
class PriceChartOutlierScaleTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val refNowMs = 1_796_600_000_000L

    private fun transmuteArcaniteSpikePrices(): List<Long> =
        List(36) { idx -> 200_000L + (idx % 6) * 10_000L } + listOf(2_500_000L)

    private fun buildHistory(itemId: Int, prices: List<Long>): ItemPriceHistoryRecord {
        val spacingMs = 3_600_000L * 3L // 3h spacing: 37 points fit within ~4.5 days (inside 1W & 1M)
        val startMs = refNowMs - (prices.size - 1) * spacingMs
        val obs = prices.mapIndexed { idx, price ->
            HistoricalPricePoint(
                observedAtEpochMs = startMs + idx * spacingMs,
                snapshotKey = "snap-$itemId-$idx",
                unitPriceCopper = price,
                listedQuantity = 10
            )
        }
        val latest = obs.last()
        return ItemPriceHistoryRecord(
            marketKey = "eu|normal|horde",
            marketLabel = "EU Normal · Horde",
            itemId = itemId,
            latestQuote = MarketLatestQuoteRecord(
                marketKey = "eu|normal|horde",
                marketLabel = "EU Normal · Horde",
                itemId = itemId,
                observedAtEpochMs = latest.observedAtEpochMs,
                snapshotKey = latest.snapshotKey,
                unitPriceCopper = latest.unitPriceCopper,
                listedQuantity = latest.listedQuantity
            ),
            observations = obs
        )
    }

    @Test
    fun computeChartDisplayScale_transmuteArcanite37ObsWithSpike_adjustsWithoutMutatingStats() {
        val prices = transmuteArcaniteSpikePrices()
        val scale = computeChartDisplayScale(prices)

        assertTrue(scale.isAdjusted)
        assertEquals(1, scale.aboveOutlierCount)
        assertEquals(0, scale.belowOutlierCount)
        assertEquals(2_500_000L, scale.maxOutlierCopper)
        assertEquals(2_500_000L, scale.fullMaxCopper)
        assertTrue(scale.maxCopper < 500_000L)
        assertEquals("1 spike up to 250g", formatOutlierRangeHint(scale))

        // Underlying period summary keeps all 37 observations and exact unadjusted delta
        val history = buildHistory(itemId = 12360, prices = prices)
        val summary = computePricePeriodSummary(history, PriceHistoryPeriod.ONE_WEEK, refNowMs)
        assertEquals(37, summary.points.size)
        assertEquals(2_500_000L - 200_000L, summary.changeCopper)
        assertTrue(summary.message.contains("37 observations"))
    }

    @Test
    fun computeChartDisplayScale_isolatedDip_adjustsScale() {
        val prices = List(12) { idx -> 100_000L + (idx % 3) * 5_000L } + listOf(5_000L)
        val scale = computeChartDisplayScale(prices)

        assertTrue(scale.isAdjusted)
        assertEquals(0, scale.aboveOutlierCount)
        assertEquals(1, scale.belowOutlierCount)
        assertEquals(5_000L, scale.minOutlierCopper)
        assertEquals("1 dip down to 50s", formatOutlierRangeHint(scale))
    }

    @Test
    fun computeChartDisplayScale_normalSustainedSparseAndFlatSeries_doNotAdjust() {
        // Normal fluctuation
        val normal = listOf(10_000L, 11_200L, 10_800L, 12_100L, 11_500L, 13_000L, 12_400L, 11_900L, 12_800L, 13_500L)
        assertFalse(computeChartDisplayScale(normal).isAdjusted)

        // Sustained regime shift (not isolated outliers)
        val sustainedShift = List(10) { 100_000L + it * 1_000L } + List(10) { 800_000L + it * 1_000L }
        assertFalse(computeChartDisplayScale(sustainedShift).isAdjusted)

        // Sparse dataset (< 8 points) even with huge spike
        val sparse = listOf(100_000L, 101_000L, 102_000L, 100_500L, 101_500L, 100_000L, 2_000_000L)
        assertFalse(computeChartDisplayScale(sparse).isAdjusted)

        // Completely flat prices
        val flat = List(12) { 50_000L }
        assertFalse(computeChartDisplayScale(flat).isAdjusted)

        // Flat baseline with a single genuine extreme spike
        val flatWithSpike = List(11) { 200_000L } + listOf(2_000_000L)
        val flatSpikeScale = computeChartDisplayScale(flatWithSpike)
        assertTrue(flatSpikeScale.isAdjusted)
        assertEquals(1, flatSpikeScale.aboveOutlierCount)
    }

    @Test
    fun itemPriceHistorySection_outlierToggleAndResetOnPeriodAndItemChange() {
        val spikePrices = transmuteArcaniteSpikePrices()
        var currentHistory by mutableStateOf(buildHistory(itemId = 12360, prices = spikePrices))

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                ItemPriceHistorySection(
                    history = currentHistory,
                    referenceNowMs = refNowMs,
                    coverage = PriceHistoryCoverage.TRACKED
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_price_history_outlier_row").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_outlier_hint")
            .assertTextContains("Scaled view · 1 spike up to 250g", substring = true)
        composeRule.onNodeWithTag("price_history_range_toggle")
            .assertTextContains("Full range", substring = true)

        // Toggle to Full range
        composeRule.onNodeWithTag("price_history_range_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_outlier_hint")
            .assertTextContains("Full range · 1 spike up to 250g", substring = true)
        composeRule.onNodeWithTag("price_history_range_toggle")
            .assertTextContains("Auto scale", substring = true)

        // Switching period resets back to Auto scale
        composeRule.onNodeWithTag("price_history_period_1m").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_outlier_hint")
            .assertTextContains("Scaled view", substring = true)
        composeRule.onNodeWithTag("price_history_range_toggle")
            .assertTextContains("Full range", substring = true)

        // Toggle to Full range again, then switch item -> resets back to Auto scale
        composeRule.onNodeWithTag("price_history_range_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("price_history_range_toggle")
            .assertTextContains("Auto scale", substring = true)

        currentHistory = buildHistory(itemId = 12361, prices = spikePrices)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_outlier_hint")
            .assertTextContains("Scaled view", substring = true)
        composeRule.onNodeWithTag("price_history_range_toggle")
            .assertTextContains("Full range", substring = true)
    }

    @Test
    fun itemPriceHistorySection_normalSeries_hidesOutlierNoticeAndToggle() {
        val normalHistory = buildHistory(
            itemId = 8839,
            prices = listOf(10_000L, 10_500L, 11_000L, 10_800L, 11_200L, 10_900L, 11_400L, 11_100L, 10_700L)
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                ItemPriceHistorySection(
                    history = normalHistory,
                    referenceNowMs = refNowMs,
                    coverage = PriceHistoryCoverage.TRACKED
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("item_price_history_outlier_row").assertCountEquals(0)
        composeRule.onAllNodesWithTag("price_history_range_toggle").assertCountEquals(0)
    }
}
