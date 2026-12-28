package com.example.domain

import com.example.data.AhLedgerMarket
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class GearPriceComparisonVerdict {
    BELOW_MEDIAN,
    ABOVE_MEDIAN,
    NEAR_MEDIAN,
    SPARSE_HISTORY
}

data class GearMarketPriceComparison(
    val verdict: GearPriceComparisonVerdict,
    val currentPriceCopper: Long,
    val baselineCopper: Long,
    val deltaCopper: Long,
    val pctDifference: Double,
    val comparableObservationCount: Int,
    val distinctDayCount: Int,
    val coveredWindowLabel: String,
    val lastHistoricalObservedAtMs: Long,
    val compactCardLabel: String?,
    val expandedHeadline: String,
    val baselineLabel: String
) {
    val roundedAbsPercent: Int
        get() = abs(pctDifference).roundToInt()

    fun formattedPercentDifference(): String {
        val rounded = pctDifference.roundToInt()
        return when {
            rounded > 0 -> "+$rounded%"
            rounded < 0 -> "$rounded%"
            else -> "0%"
        }
    }

    fun observationsSummary(): String {
        val obsWord = if (comparableObservationCount == 1) "observation" else "observations"
        val dayWord = if (distinctDayCount == 1) "day" else "days"
        return "$comparableObservationCount comparable $obsWord across $distinctDayCount $dayWord · $coveredWindowLabel"
    }
}

/**
 * Pure domain evaluator comparing a verified live AH gear buyout against the player's own
 * recorded historical market observations ([ItemPriceHistoryRecord]) for the exact same
 * item, suffix (where relevant), and market identity (region, ruleset, faction).
 *
 * Reuses [MarketAlertEngine.medianCopper] and [PriceHistoryPeriod.ONE_WEEK] without creating
 * a parallel price database or modifying gear scoring/ranking.
 */
object GearMarketComparison {

    private const val ONE_DAY_MS: Long = 86_400_000L
    private const val SESSION_DEDUPE_WINDOW_MS: Long = 30L * 60L * 1000L // 30 minutes
    private const val SAME_SYNC_EXCLUSION_WINDOW_MS: Long = 5L * 60L * 1000L // 5 minutes
    const val MAX_CURRENT_QUOTE_AGE_MS: Long = 24L * 60L * 60L * 1000L // 24 hours
    const val MIN_MEDIAN_SAMPLES: Int = 3
    const val MIN_MEDIAN_DISTINCT_DAYS: Int = 2
    const val SIGNIFICANT_BELOW_PCT: Double = -10.0
    const val SIGNIFICANT_ABOVE_PCT: Double = 10.0
    const val MIN_MEANINGFUL_DELTA_COPPER: Long = 500L // 5s floor to ignore trivial copper noise

    fun evaluateForOffer(
        offer: UpgradeCandidateResult,
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        marketItem: MarketItemSnapshot? = null,
        history: ItemPriceHistoryRecord? = null,
        currentObservedAtMs: Long? = null,
        currentSnapshotKey: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        sourceId: MarketPriceSourceId? = null
    ): GearMarketPriceComparison? {
        val currentPrice = offer.ahPriceCopper?.takeIf { it > 0L } ?: return null
        if (offer.item.acquireType != ItemAcquireType.AH_BOE && marketItem == null) return null
        // Never compare an unconfirmed random-suffix roll estimate against base-item history.
        if (offer.isRandomSuffixRollEstimate) return null

        val expectedSuffix = resolveOfferSuffix(offer)
        return evaluate(
            itemId = offer.item.itemId,
            itemName = offer.item.name,
            expectedSuffix = expectedSuffix,
            currentPriceCopper = currentPrice,
            region = region,
            ruleset = ruleset,
            faction = faction,
            marketItem = marketItem,
            history = history,
            historyItemName = marketItem?.name,
            currentObservedAtMs = currentObservedAtMs ?: marketItem?.observedAtEpochMs,
            currentSnapshotKey = currentSnapshotKey,
            nowMs = nowMs,
            sourceId = sourceId
        )
    }

    fun evaluate(
        itemId: Int,
        itemName: String,
        expectedSuffix: String? = RandomSuffixResolver.splitBaseNameAndSuffix(itemName)?.second,
        currentPriceCopper: Long,
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        marketItem: MarketItemSnapshot? = null,
        history: ItemPriceHistoryRecord? = null,
        historyItemName: String? = marketItem?.name,
        currentObservedAtMs: Long? = marketItem?.observedAtEpochMs,
        currentSnapshotKey: String? = null,
        nowMs: Long = System.currentTimeMillis(),
        sourceId: MarketPriceSourceId? = null
    ): GearMarketPriceComparison? {
        if (itemId <= 0 || currentPriceCopper <= 0L) return null
        val hist = history ?: return null
        if (hist.itemId != itemId) return null
        if (hist.priceMeasure != PriceMeasure.LOWEST_UNIT_BUYOUT) return null

        // Strict market identity + source match (region + ruleset + faction + price source)
        val resolvedSourceId = marketItem?.sourceId
            ?: MarketPriceSourceId.fromSourceLabel(marketItem?.sourceLabel)
            ?: sourceId
            ?: MarketPriceSourceId.AHLEDGER
        val expectedMarketKey = marketHistoryKey(region, ruleset, faction, resolvedSourceId)
        if (!hist.marketKey.equals(expectedMarketKey, ignoreCase = true)) return null

        // Validate current quote provenance, freshness, and market match when snapshot is present
        if (marketItem != null) {
            if (marketItem.itemId != itemId) return null
            if (!marketItem.hasObservedQuote) return null
            if (marketItem.isBidOnlyListing || marketItem.isStale || marketItem.isCarriedForward) return null
            if (marketItem.provenance != QuoteProvenance.VERIFIED_UNIT_BUYOUT) return null
            if (marketItem.sourceLabel.startsWith(AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX, ignoreCase = true)) {
                return null
            }
            if (marketItem.observedRegion != null && marketItem.observedRegion != region) return null
            if (marketItem.observedRuleset != null && marketItem.observedRuleset != ruleset) return null
        }

        // Reject stale current quote timestamps
        val effectiveObsMs = currentObservedAtMs?.takeIf { it > 0L }
        if (effectiveObsMs != null && nowMs > 0L) {
            if (effectiveObsMs > nowMs + 60_000L) return null
            if (nowMs - effectiveObsMs > MAX_CURRENT_QUOTE_AGE_MS) return null
        }

        // Strict suffix comparability: never compare a suffixed item against an unsuffixed base item
        // or a different random suffix variant.
        val normalizedExpectedSuffix = expectedSuffix?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { RandomSuffixResolver.matchSuffixLabel(it) ?: it }
        val resolvedHistorySuffix = historyItemName?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { RandomSuffixResolver.splitBaseNameAndSuffix(it)?.second }
        if (normalizedExpectedSuffix != null) {
            if (resolvedHistorySuffix == null || !resolvedHistorySuffix.equals(normalizedExpectedSuffix, ignoreCase = true)) {
                return null
            }
        } else if (resolvedHistorySuffix != null) {
            // Current item is unsuffixed, but history belongs to a specific random suffix variant
            return null
        }

        val referenceEndMs = maxOf(nowMs, effectiveObsMs ?: 0L)
        if (referenceEndMs <= 0L) return null
        val windowStartMs = (referenceEndMs - PriceHistoryPeriod.ONE_WEEK.windowMs).coerceAtLeast(0L)
        val normalizedCurrentSnapKey = currentSnapshotKey?.trim()?.takeIf { it.isNotEmpty() }

        // Filter historical observations:
        // 1) Valid positive price within the 7-day rolling window and not in the future
        // 2) Exclude the current observation being evaluated so it never contaminates its own baseline
        val priorRaw = hist.observations
            .asSequence()
            .filter { pt ->
                pt.unitPriceCopper > 0L &&
                    pt.observedAtEpochMs in windowStartMs..referenceEndMs &&
                    (normalizedCurrentSnapKey == null || pt.snapshotKey != normalizedCurrentSnapKey) &&
                    !isSameCurrentObservation(pt, effectiveObsMs, currentPriceCopper)
            }
            .sortedBy { it.observedAtEpochMs }
            .toList()

        if (priorRaw.isEmpty()) return null

        // Deduplicate repeated syncs: collapse duplicate snapshot keys, duplicate timestamps, and
        // rapid back-to-back syncs within the same 30-minute session window.
        val deduplicated = deduplicateSessionObservations(priorRaw)
        if (deduplicated.isEmpty()) return null

        val distinctDays = deduplicated
            .map { it.observedAtEpochMs / ONE_DAY_MS }
            .distinct()
            .size
        val lastPriorMs = deduplicated.maxOf { it.observedAtEpochMs }
        val oldestPriorMs = deduplicated.minOf { it.observedAtEpochMs }
        val spanDays = (((referenceEndMs - oldestPriorMs).coerceAtLeast(0L) / ONE_DAY_MS).toInt() + 1)
            .coerceIn(1, 7)

        // Sparse history (< 3 comparable observations OR all observations from a single calendar day)
        if (deduplicated.size < MIN_MEDIAN_SAMPLES || distinctDays < MIN_MEDIAN_DISTINCT_DAYS) {
            val referenceCopper = if (deduplicated.size == 1) {
                deduplicated.first().unitPriceCopper
            } else {
                MarketAlertEngine.medianCopper(deduplicated.map { it.unitPriceCopper }.sorted())
            }
            if (referenceCopper <= 0L) return null
            val deltaCopper = currentPriceCopper - referenceCopper
            val pctDiff = (deltaCopper.toDouble() / referenceCopper.toDouble()) * 100.0
            val label = "Previously observed at ${formatExactCurrency(referenceCopper)}"
            return GearMarketPriceComparison(
                verdict = GearPriceComparisonVerdict.SPARSE_HISTORY,
                currentPriceCopper = currentPriceCopper,
                baselineCopper = referenceCopper,
                deltaCopper = deltaCopper,
                pctDifference = pctDiff,
                comparableObservationCount = deduplicated.size,
                distinctDayCount = distinctDays,
                coveredWindowLabel = if (spanDays == 1) "last 24h" else "last $spanDays days",
                lastHistoricalObservedAtMs = lastPriorMs,
                compactCardLabel = label,
                expandedHeadline = label,
                baselineLabel = "Previous observed"
            )
        }

        // Sufficient multi-day history: compute 7-day rolling median using existing median helper.
        // Weight days fairly by taking per-day medians when multiple observations fall on one day.
        val dailyRepresentativePrices = deduplicated
            .groupBy { it.observedAtEpochMs / ONE_DAY_MS }
            .values
            .map { dayPoints ->
                if (dayPoints.size == 1) {
                    dayPoints.first().unitPriceCopper
                } else {
                    MarketAlertEngine.medianCopper(dayPoints.map { it.unitPriceCopper }.sorted())
                }
            }
            .sorted()

        val baselineCopper = MarketAlertEngine.medianCopper(dailyRepresentativePrices)
        if (baselineCopper <= 0L) return null

        val deltaCopper = currentPriceCopper - baselineCopper
        val pctDiff = (deltaCopper.toDouble() / baselineCopper.toDouble()) * 100.0
        val absRoundedPct = abs(pctDiff).roundToInt()
        val meetsNoiseFloor = abs(deltaCopper) >= MIN_MEANINGFUL_DELTA_COPPER

        val verdict = when {
            meetsNoiseFloor && pctDiff <= SIGNIFICANT_BELOW_PCT -> GearPriceComparisonVerdict.BELOW_MEDIAN
            meetsNoiseFloor && pctDiff >= SIGNIFICANT_ABOVE_PCT -> GearPriceComparisonVerdict.ABOVE_MEDIAN
            else -> GearPriceComparisonVerdict.NEAR_MEDIAN
        }

        val expandedHeadline = when (verdict) {
            GearPriceComparisonVerdict.BELOW_MEDIAN -> "$absRoundedPct% below 7-day median"
            GearPriceComparisonVerdict.ABOVE_MEDIAN -> "$absRoundedPct% above 7-day median"
            GearPriceComparisonVerdict.NEAR_MEDIAN -> "Near usual price"
            GearPriceComparisonVerdict.SPARSE_HISTORY -> "Previously observed at ${formatExactCurrency(baselineCopper)}"
        }

        // Keep ordinary market prices quiet on compact cards and explain them in expanded item details.
        val compactLabel = when (verdict) {
            GearPriceComparisonVerdict.BELOW_MEDIAN,
            GearPriceComparisonVerdict.ABOVE_MEDIAN -> expandedHeadline
            GearPriceComparisonVerdict.NEAR_MEDIAN -> null
            GearPriceComparisonVerdict.SPARSE_HISTORY -> expandedHeadline
        }

        return GearMarketPriceComparison(
            verdict = verdict,
            currentPriceCopper = currentPriceCopper,
            baselineCopper = baselineCopper,
            deltaCopper = deltaCopper,
            pctDifference = pctDiff,
            comparableObservationCount = deduplicated.size,
            distinctDayCount = distinctDays,
            coveredWindowLabel = "7-day window",
            lastHistoricalObservedAtMs = lastPriorMs,
            compactCardLabel = compactLabel,
            expandedHeadline = expandedHeadline,
            baselineLabel = "7-day median"
        )
    }

    private fun resolveOfferSuffix(offer: UpgradeCandidateResult): String? {
        offer.evaluatedSuffixLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return RandomSuffixResolver.splitBaseNameAndSuffix(offer.item.name)?.second
    }

    private fun isSameCurrentObservation(
        point: HistoricalPricePoint,
        currentObservedAtMs: Long?,
        currentPriceCopper: Long
    ): Boolean {
        if (currentObservedAtMs == null || currentObservedAtMs <= 0L) return false
        if (point.observedAtEpochMs == currentObservedAtMs) return true
        val diff = abs(point.observedAtEpochMs - currentObservedAtMs)
        return diff <= SAME_SYNC_EXCLUSION_WINDOW_MS && point.unitPriceCopper == currentPriceCopper
    }

    private fun deduplicateSessionObservations(
        sortedAscending: List<HistoricalPricePoint>
    ): List<HistoricalPricePoint> {
        val seenSnapshotKeys = HashSet<String>()
        val result = mutableListOf<HistoricalPricePoint>()
        for (pt in sortedAscending) {
            val snap = pt.snapshotKey.trim()
            if (snap.isNotEmpty() && !seenSnapshotKeys.add(snap)) continue
            val prev = result.lastOrNull()
            if (prev != null) {
                val gapMs = pt.observedAtEpochMs - prev.observedAtEpochMs
                if (gapMs == 0L && prev.unitPriceCopper == pt.unitPriceCopper) continue
                if (gapMs in 0L..SESSION_DEDUPE_WINDOW_MS) {
                    // Replace with latest observation in the same 30-minute session so rapid resyncs
                    // never inflate the comparable sample count.
                    result[result.lastIndex] = pt
                    continue
                }
            }
            result += pt
        }
        return result
    }
}
