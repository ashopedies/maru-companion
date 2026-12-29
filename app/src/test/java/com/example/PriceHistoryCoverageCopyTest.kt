package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.domain.ForeverCatalog
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.MarketPriceSourceId
import com.example.domain.PriceHistoryCoverage
import com.example.domain.priceHistoryCoverage
import com.example.ui.components.ItemPriceHistorySection
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class PriceHistoryCoverageCopyTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun record(vararg agesDays: Long, itemId: Int = 765): ItemPriceHistoryRecord {
        val pts = agesDays.sortedDescending().mapIndexed { i, d ->
            HistoricalPricePoint(nowMs - d * day, "s$i", 12_500L + i)
        }
        val last = pts.maxByOrNull { it.observedAtEpochMs }
        return ItemPriceHistoryRecord(
            marketKey = "k", marketLabel = "US Normal · Alliance", itemId = itemId,
            latestQuote = last?.let {
                MarketLatestQuoteRecord("k", "US Normal · Alliance", itemId, observedAtEpochMs = it.observedAtEpochMs,
                    snapshotKey = it.snapshotKey, unitPriceCopper = it.unitPriceCopper)
            },
            observations = pts
        )
    }

    private fun show(history: ItemPriceHistoryRecord?, coverage: PriceHistoryCoverage, fallback: Long? = null) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                ItemPriceHistorySection(
                    history = history,
                    fallbackPriceCopper = fallback,
                    fallbackObservedAtEpochMs = fallback?.let { nowMs - day },
                    fallbackMarketLabel = "US Normal · Alliance",
                    referenceNowMs = nowMs,
                    coverage = coverage
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun coverageRuleMatchesProviderCatalog() {
        val tracked = ForeverCatalog.trackedMarketItems.first().itemId
        assertEquals(PriceHistoryCoverage.TRACKED, priceHistoryCoverage(tracked, MarketPriceSourceId.AHLEDGER))
        assertEquals(PriceHistoryCoverage.UNTRACKED, priceHistoryCoverage(987_654_321, MarketPriceSourceId.AHLEDGER))
        assertEquals(PriceHistoryCoverage.UNKNOWN, priceHistoryCoverage(null, MarketPriceSourceId.AHLEDGER))
        // Umbral returns the whole house, so every verified buyout is recorded.
        assertEquals(PriceHistoryCoverage.TRACKED, priceHistoryCoverage(987_654_321, MarketPriceSourceId.UMBRAL))
        assertEquals(PriceHistoryCoverage.UNKNOWN, priceHistoryCoverage(null, MarketPriceSourceId.UMBRAL))
    }

    @Test
    fun savedObservationOutsideWeek_showsPeriodEmpty_thenOneMonthRevealsIt() {
        // Even when coverage says untracked, previously saved history stays accessible.
        show(record(10), PriceHistoryCoverage.UNTRACKED)
        composeRule.onNodeWithTag("item_price_history_empty_message")
            .assertTextEquals("No prices recorded in this period.")
        composeRule.onNodeWithTag("item_price_history_latest_price").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_latest_meta").assertIsDisplayed()
        composeRule.onNodeWithTag("price_history_period_1m").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_empty_message").assertDoesNotExist()
        composeRule.onNodeWithTag("item_price_history_delta")
            .assertTextContains("One observation in this period.", substring = true)
    }

    @Test
    fun trackedWithoutObservations_showsNeutralNoObservationsCopy() {
        show(null, PriceHistoryCoverage.TRACKED)
        composeRule.onNodeWithTag("item_price_history_empty_message")
            .assertTextEquals("No price observations saved yet.")
        composeRule.onNodeWithTag("item_price_history_empty_hint")
            .assertTextEquals("Maru records a price when a market sync finds a buyout.")
        composeRule.onNodeWithTag("price_history_period_1w").assertIsDisplayed()
    }

    @Test
    fun unknownCoverage_usesNeutralCopy() {
        show(null, PriceHistoryCoverage.UNKNOWN)
        composeRule.onNodeWithTag("item_price_history_empty_message")
            .assertTextEquals("No price observations saved yet.")
        composeRule.onNodeWithTag("item_price_history_not_collected").assertDoesNotExist()
    }

    @Test
    fun untrackedWithoutHistory_showsCompactLine_keepsQuote_hidesChartAndRanges() {
        show(null, PriceHistoryCoverage.UNTRACKED, fallback = 54_300L)
        composeRule.onNodeWithTag("item_price_history_not_collected")
            .assertTextEquals("Price history isn’t collected for this item.")
        composeRule.onNodeWithTag("item_price_history_latest_price").assertTextContains("5g 43s", substring = true)
        composeRule.onNodeWithTag("item_price_history_latest_meta").assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_chart").assertDoesNotExist()
        composeRule.onNodeWithTag("price_history_period_1w").assertDoesNotExist()
        composeRule.onNodeWithTag("price_history_period_1m").assertDoesNotExist()
    }
}
