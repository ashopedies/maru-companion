package com.example.domain

import kotlin.math.abs
import kotlin.math.roundToLong

enum class PriceHistoryPeriod(val label: String, val windowMs: Long) {
    ONE_DAY("1D", 1L * 86_400_000L),
    ONE_WEEK("1W", 7L * 86_400_000L),
    ONE_MONTH("1M", 30L * 86_400_000L)
}

/**
 * Whether automatic history is collected for an item. AhLedgerMarket / Saddlebag only fetch and record
 * [ForeverCatalog.trackedMarketItems]. Umbral returns the whole house, and every verified buyout is recorded.
 */
enum class PriceHistoryCoverage { TRACKED, UNTRACKED, UNKNOWN }

fun priceHistoryCoverage(itemId: Int?, sourceId: MarketPriceSourceId): PriceHistoryCoverage = when {
    itemId == null || itemId <= 0 -> PriceHistoryCoverage.UNKNOWN
    sourceId == MarketPriceSourceId.UMBRAL -> PriceHistoryCoverage.TRACKED
    ForeverCatalog.trackedMarketItems.any { it.itemId == itemId } -> PriceHistoryCoverage.TRACKED
    else -> PriceHistoryCoverage.UNTRACKED
}

enum class PriceMeasure(val id: String, val displayLabel: String) {
    LOWEST_UNIT_BUYOUT("lowest_unit_buyout", "Lowest unit buyout")
}

data class HistoricalPricePoint(
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

data class MarketLatestQuoteRecord(
    val marketKey: String,
    val marketLabel: String,
    val itemId: Int,
    val priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

data class ItemPriceHistoryRecord(
    val marketKey: String,
    val marketLabel: String,
    val itemId: Int,
    val priceMeasure: PriceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
    val latestQuote: MarketLatestQuoteRecord? = null,
    val observations: List<HistoricalPricePoint> = emptyList()
)

enum class PeriodDeltaState {
    EMPTY,
    SINGLE_OBSERVATION,
    TREND
}

data class PricePeriodSummary(
    val period: PriceHistoryPeriod,
    val points: List<HistoricalPricePoint>,
    val state: PeriodDeltaState,
    val changeCopper: Long?,
    val changePercent: Double?,
    val message: String
)

enum class MarketPriceSourceId(
    val storagePrefix: String,
    val displayName: String,
    val attributionLabel: String,
    val attributionUrl: String,
    /** Whether the source reports a 7-day average. Without one, nothing based on it is shown. */
    val hasSevenDayAverage: Boolean
) {
    UMBRAL(
        storagePrefix = "umbral",
        displayName = "Umbral Market",
        attributionLabel = "Data by Umbral Market",
        attributionUrl = "https://umbralmarket.com/forever",
        hasSevenDayAverage = false
    ),
    AHLEDGER(
        storagePrefix = "ahledger",
        displayName = "AHledger",
        attributionLabel = "Prices from AHledger",
        attributionUrl = "https://ahledger.com/developers",
        hasSevenDayAverage = true
    );

    fun itemUrl(itemId: Int, itemName: String = ""): String = when (this) {
        UMBRAL -> "https://umbralmarket.com/forever/item/$itemId"
        AHLEDGER -> {
            val slug = itemName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            if (slug.isNotEmpty()) "https://ahledger.com/items/$itemId-$slug"
            else "https://ahledger.com/items/$itemId"
        }
    }

    companion object {
        fun fromSourceLabel(sourceLabel: String?): MarketPriceSourceId? {
            val clean = sourceLabel?.trim().orEmpty()
            if (clean.isEmpty()) return null
            return when {
                clean.contains("umbral", ignoreCase = true) -> UMBRAL
                clean.contains("ahledger", ignoreCase = true) -> AHLEDGER
                else -> null
            }
        }

        fun fromHistoryKey(marketKey: String?): MarketPriceSourceId =
            if (isUmbralHistoryKey(marketKey)) UMBRAL else AHLEDGER
    }
}

fun isUmbralHistoryKey(marketKey: String?): Boolean =
    marketKey?.trim()?.startsWith("${MarketPriceSourceId.UMBRAL.storagePrefix}|", ignoreCase = true) == true

fun marketHistoryKey(
    region: WowRegion,
    ruleset: WowRuleset,
    faction: WowFaction,
    sourceId: MarketPriceSourceId = MarketPriceSourceId.AHLEDGER
): String {
    val base = "${region.code.lowercase()}|${ruleset.apiName.lowercase()}|${faction.name.lowercase()}"
    return when (sourceId) {
        MarketPriceSourceId.AHLEDGER -> base
        MarketPriceSourceId.UMBRAL -> "${sourceId.storagePrefix}|$base"
    }
}

fun marketHistoryLabel(
    region: WowRegion,
    ruleset: WowRuleset,
    faction: WowFaction,
    sourceId: MarketPriceSourceId = MarketPriceSourceId.AHLEDGER
): String = when (sourceId) {
    MarketPriceSourceId.AHLEDGER -> "${region.code} ${ruleset.apiName} · ${faction.label}"
    MarketPriceSourceId.UMBRAL -> "${region.code} ${ruleset.apiName} · ${faction.label} · ${sourceId.displayName}"
}

/**
 * Formats copper values cleanly without trailing zero silver/copper clutter for stock-quote views
 * (e.g. 20000 -> "2g", 24000 -> "2g 40s", 1000 -> "10s", 0 -> "0c", 50 -> "50c").
 */
fun formatExactCurrency(copper: Long): String {
    val absVal = abs(copper)
    val sign = if (copper < 0L) "-" else ""
    val g = absVal / 10_000L
    val s = (absVal % 10_000L) / 100L
    val c = absVal % 100L
    val parts = buildList {
        if (g > 0L) add("${g}g")
        if (s > 0L && g < 500L) add("${s}s")
        if ((g == 0L && s == 0L) || (c > 0L && g < 100L)) add("${c}c")
    }
    return sign + parts.joinToString(" ")
}

fun formatSignedCurrencyChange(deltaCopper: Long): String = when {
    deltaCopper > 0L -> "+${formatExactCurrency(deltaCopper)}"
    deltaCopper < 0L -> "-${formatExactCurrency(abs(deltaCopper))}"
    else -> "0c"
}

fun formatSignedPercentChange(pct: Double): String {
    val roundedTenths = (pct * 10.0).roundToLong() / 10.0
    val sign = when {
        roundedTenths > 0.0 -> "+"
        roundedTenths < 0.0 -> "-"
        else -> ""
    }
    val absTenths = abs(roundedTenths)
    val body = if (absTenths % 1.0 == 0.0) {
        absTenths.toLong().toString()
    } else {
        "%.1f".format(java.util.Locale.US, absTenths)
    }
    return "$sign$body%"
}

fun computePricePeriodSummary(
    history: ItemPriceHistoryRecord?,
    period: PriceHistoryPeriod,
    referenceNowMs: Long
): PricePeriodSummary {
    val windowEndMs = maxOf(referenceNowMs, 0L)
    val windowStartMs = windowEndMs - period.windowMs
    val inWindow = history?.observations.orEmpty()
        .filter { it.observedAtEpochMs in windowStartMs..windowEndMs }
        .sortedBy { it.observedAtEpochMs }

    return when {
        inWindow.isEmpty() -> PricePeriodSummary(
            period = period,
            points = emptyList(),
            state = PeriodDeltaState.EMPTY,
            changeCopper = null,
            changePercent = null,
            message = "No prices recorded in this period."
        )
        inWindow.size == 1 -> PricePeriodSummary(
            period = period,
            points = inWindow,
            state = PeriodDeltaState.SINGLE_OBSERVATION,
            changeCopper = null,
            changePercent = null,
            message = "One observation in this period."
        )
        else -> {
            val first = inWindow.first().unitPriceCopper
            val last = inWindow.last().unitPriceCopper
            val delta = last - first
            val pct = if (first > 0L) (delta.toDouble() / first.toDouble()) * 100.0 else null
            val arrow = when {
                delta > 0L -> "▲ "
                delta < 0L -> "▼ "
                else -> "Steady "
            }
            val pctText = pct?.let { " (${formatSignedPercentChange(it)})" }.orEmpty()
            val message = "$arrow${formatSignedCurrencyChange(delta)}$pctText · ${inWindow.size} observations"
            PricePeriodSummary(
                period = period,
                points = inWindow,
                state = PeriodDeltaState.TREND,
                changeCopper = delta,
                changePercent = pct,
                message = message
            )
        }
    }
}
