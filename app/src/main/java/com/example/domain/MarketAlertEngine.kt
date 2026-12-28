package com.example.domain

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Pure Kotlin market anomaly detection engine for the Price Spike & Snipe Radar.
 * Evaluates live verified Auction House buyout quotes against rolling historical
 * baseline medians from [ItemPriceHistoryRecord], with zero Android or network dependencies.
 */

enum class MarketAlertKind(
    val label: String,
    val actionHint: String
) {
    SNIPE("Snipe", "Buy low"),
    SPIKE("Spike", "Sell high")
}

enum class MarketAlertSensitivity(
    val label: String,
    val storageKey: String,
    val snipeMaxRatio: Double,
    val spikeMinRatio: Double,
    val minSampleCount: Int,
    val minGoldDeltaCopper: Long
) {
    CONSERVATIVE(
        label = "Conservative",
        storageKey = "conservative",
        snipeMaxRatio = 0.72,
        spikeMinRatio = 1.40,
        minSampleCount = 6,
        minGoldDeltaCopper = 50_000L // 5g
    ),
    BALANCED(
        label = "Balanced",
        storageKey = "balanced",
        snipeMaxRatio = 0.82,
        spikeMinRatio = 1.25,
        minSampleCount = 4,
        minGoldDeltaCopper = 20_000L // 2g
    ),
    AGGRESSIVE(
        label = "Aggressive",
        storageKey = "aggressive",
        snipeMaxRatio = 0.85,
        spikeMinRatio = 1.15,
        minSampleCount = 3,
        minGoldDeltaCopper = 5_000L // 50s
    );

    companion object {
        fun fromStorageKey(raw: String?): MarketAlertSensitivity {
            if (raw.isNullOrBlank()) return BALANCED
            return entries.firstOrNull {
                it.storageKey.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true)
            } ?: BALANCED
        }
    }
}

data class MarketAlertConfig(
    val sensitivity: MarketAlertSensitivity = MarketAlertSensitivity.BALANCED,
    val snipeMaxRatio: Double = sensitivity.snipeMaxRatio,
    val spikeMinRatio: Double = sensitivity.spikeMinRatio,
    val minSampleCount: Int = sensitivity.minSampleCount,
    val minGoldDeltaCopper: Long = sensitivity.minGoldDeltaCopper,
    val historyWindowMs: Long = PriceHistoryPeriod.ONE_WEEK.windowMs,
    val maxAlerts: Int = 8
)

data class MarketAlertCraftContext(
    val recipeName: String,
    val profession: String,
    val craftMarginCopper: Long? = null,
    val isReagentForRecipe: Boolean = false
)

enum class WatchBaselineSource(val shortLabel: String) {
    CAPTURED("vs baseline"),
    SEVEN_DAY_MEDIAN("vs 7d"),
    SEVEN_DAY_AVG("vs 7d avg"),
    NONE("no baseline yet")
}

data class MarketAlert(
    val itemId: Int,
    val itemName: String,
    val kind: MarketAlertKind,
    val currentBuyoutCopper: Long,
    val baselineCopper: Long,
    val ratioVsBaseline: Double,
    val deltaCopper: Long,
    val sampleCount: Int,
    val listedQuantity: Int? = null,
    val isPinned: Boolean = false,
    val craftContext: MarketAlertCraftContext? = null,
    val observedAtEpochMs: Long? = null,
    val baselineSource: WatchBaselineSource = WatchBaselineSource.SEVEN_DAY_MEDIAN
) {
    val pctVsBaseline: Double
        get() = (ratioVsBaseline - 1.0) * 100.0

    val absDeltaCopper: Long
        get() = abs(deltaCopper)
}

data class WatchedItemStatus(
    val record: WatchedItemRecord,
    val currentBuyoutCopper: Long?,
    val listedQuantity: Int?,
    val observedAtEpochMs: Long?,
    val isStale: Boolean,
    val baselineCopper: Long?,
    val baselineSource: WatchBaselineSource,
    val deltaCopper: Long?,
    val pctVsBaseline: Double?,
    val activeAlert: MarketAlert?,
    val isSnoozed: Boolean
)

data class MarketAlertSummary(
    val alerts: List<MarketAlert> = emptyList(),
    val snipeCount: Int = 0,
    val spikeCount: Int = 0,
    val pinnedCount: Int = 0,
    val snoozedCount: Int = 0,
    val sensitivity: MarketAlertSensitivity = MarketAlertSensitivity.BALANCED
) {
    val totalCount: Int
        get() = alerts.size

    val isEmpty: Boolean
        get() = alerts.isEmpty()

    fun compactCountLabel(): String = when {
        snipeCount > 0 && spikeCount > 0 ->
            "$snipeCount ${if (snipeCount == 1) "snipe" else "snipes"} · $spikeCount ${if (spikeCount == 1) "spike" else "spikes"}"
        snipeCount > 0 ->
            "$snipeCount ${if (snipeCount == 1) "snipe" else "snipes"}"
        spikeCount > 0 ->
            "$spikeCount ${if (spikeCount == 1) "spike" else "spikes"}"
        else -> "All quiet"
    }
}

/**
 * Local user preferences for the Market Radar: sensitivity preset, pinned watched item IDs,
 * and temporary per-item snooze expiry timestamps (epoch millis).
 */
data class MarketRadarPreferences(
    val sensitivity: MarketAlertSensitivity = MarketAlertSensitivity.BALANCED,
    val pinnedItemIds: Set<Int> = emptySet(),
    val snoozedUntilByItemId: Map<Int, Long> = emptyMap()
) {
    fun isPinned(itemId: Int): Boolean = itemId in pinnedItemIds

    fun isSnoozed(itemId: Int, nowMs: Long): Boolean =
        (snoozedUntilByItemId[itemId] ?: 0L) > nowMs

    fun activeSnoozeCount(nowMs: Long): Int =
        snoozedUntilByItemId.count { (_, untilMs) -> untilMs > nowMs }

    fun pruneExpiredSnoozes(nowMs: Long): MarketRadarPreferences {
        val active = snoozedUntilByItemId.filterValues { it > nowMs }
        return if (active.size == snoozedUntilByItemId.size) this else copy(snoozedUntilByItemId = active)
    }
}

object MarketAlertEngine {
    const val DEFAULT_SNOOZE_DURATION_MS: Long = 12L * 60L * 60L * 1000L // 12 hours

    fun evaluate(
        marketItems: Map<Int, MarketItemSnapshot>,
        historyByItemId: Map<Int, ItemPriceHistoryRecord>,
        craftOpportunities: List<CraftGoldOpportunity> = emptyList(),
        craftMargins: List<CraftVsBuyMargin> = emptyList(),
        preferences: MarketRadarPreferences = MarketRadarPreferences(),
        config: MarketAlertConfig = MarketAlertConfig(sensitivity = preferences.sensitivity),
        nowMs: Long = System.currentTimeMillis()
    ): MarketAlertSummary {
        if (marketItems.isEmpty() || historyByItemId.isEmpty()) {
            return MarketAlertSummary(sensitivity = config.sensitivity)
        }

        val windowEndMs = maxOf(nowMs, 0L)
        val windowStartMs = (windowEndMs - config.historyWindowMs).coerceAtLeast(0L)
        val craftIndex = buildCraftContextIndex(craftOpportunities, craftMargins)

        var snoozedMatches = 0
        val candidates = mutableListOf<MarketAlert>()

        for ((itemId, item) in marketItems) {
            if (itemId <= 0) continue
            // Only live, verified unit buyouts can trigger snipe/spike alerts.
            if (!item.hasObservedQuote || item.isStale || item.isCarriedForward || item.isBidOnlyListing) {
                continue
            }
            val currentBuyout = item.minBuyoutCopper?.takeIf { it > 0L } ?: continue
            val history = historyByItemId[itemId] ?: continue

            val sortedSamples = history.observations
                .asSequence()
                .filter { it.observedAtEpochMs in windowStartMs..windowEndMs && it.unitPriceCopper > 0L }
                .map { it.unitPriceCopper }
                .sorted()
                .toList()

            if (sortedSamples.size < config.minSampleCount) continue
            val baseline = medianCopper(sortedSamples)
            if (baseline <= 0L) continue

            val deltaCopper = currentBuyout - baseline
            if (abs(deltaCopper) < config.minGoldDeltaCopper) continue

            val ratio = currentBuyout.toDouble() / baseline.toDouble()
            val kind = when {
                ratio <= config.snipeMaxRatio -> MarketAlertKind.SNIPE
                ratio >= config.spikeMinRatio -> MarketAlertKind.SPIKE
                else -> continue
            }

            if (preferences.isSnoozed(itemId, nowMs)) {
                snoozedMatches += 1
                continue
            }

            val resolvedName = item.name.takeIf { it.isNotBlank() }
                ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId)
                ?: "Item #$itemId"

            candidates += MarketAlert(
                itemId = itemId,
                itemName = resolvedName,
                kind = kind,
                currentBuyoutCopper = currentBuyout,
                baselineCopper = baseline,
                ratioVsBaseline = ratio,
                deltaCopper = deltaCopper,
                sampleCount = sortedSamples.size,
                listedQuantity = item.quantity?.takeIf { it > 0 },
                isPinned = preferences.isPinned(itemId),
                craftContext = craftIndex[itemId],
                observedAtEpochMs = item.observedAtEpochMs
            )
        }

        val ranked = candidates
            .sortedWith(
                compareByDescending<MarketAlert> { it.isPinned }
                    .thenByDescending { abs(it.ratioVsBaseline - 1.0) }
                    .thenByDescending { it.absDeltaCopper }
                    .thenBy { it.itemId }
            )
            .take(config.maxAlerts.coerceAtLeast(1))

        val snipes = ranked.count { it.kind == MarketAlertKind.SNIPE }
        val spikes = ranked.count { it.kind == MarketAlertKind.SPIKE }
        val pinned = ranked.count { it.isPinned }

        return MarketAlertSummary(
            alerts = ranked,
            snipeCount = snipes,
            spikeCount = spikes,
            pinnedCount = pinned,
            snoozedCount = snoozedMatches,
            sensitivity = config.sensitivity
        )
    }

    /**
     * Evaluates ONLY explicitly watched items for meaningful price swings against each item's
     * auto-captured Watch baseline (falling back to 7-day rolling median or 7-day average when
     * no baseline buyout was available at the moment the item was watched).
     *
     * Baselines captured from a price source other than [activeSourceId] are ignored, never compared.
     *
     * Requires BOTH a meaningful percentage swing (at least 15% on Aggressive, tighter on
     * Balanced/Conservative) AND a minimum copper floor (50s / 2g / 5g) so minor copper noise
     * never creates false alerts.
     */
    fun evaluateWatched(
        watchedItems: List<WatchedItemRecord>,
        marketItems: Map<Int, MarketItemSnapshot>,
        historyByItemId: Map<Int, ItemPriceHistoryRecord> = emptyMap(),
        craftOpportunities: List<CraftGoldOpportunity> = emptyList(),
        craftMargins: List<CraftVsBuyMargin> = emptyList(),
        preferences: MarketRadarPreferences = MarketRadarPreferences(),
        config: MarketAlertConfig = MarketAlertConfig(sensitivity = preferences.sensitivity),
        nowMs: Long = System.currentTimeMillis(),
        activeSourceId: MarketPriceSourceId = MarketPriceSourceId.AHLEDGER
    ): Pair<MarketAlertSummary, List<WatchedItemStatus>> {
        if (watchedItems.isEmpty()) {
            return MarketAlertSummary(sensitivity = config.sensitivity) to emptyList()
        }

        val windowEndMs = maxOf(nowMs, 0L)
        val windowStartMs = (windowEndMs - config.historyWindowMs).coerceAtLeast(0L)
        val craftIndex = buildCraftContextIndex(craftOpportunities, craftMargins)

        var snoozedMatches = 0
        val alerts = mutableListOf<MarketAlert>()
        val statuses = mutableListOf<WatchedItemStatus>()

        watchedItems.distinctBy { it.itemId }.forEach { record ->
            val itemId = record.itemId
            if (itemId <= 0) return@forEach
            val item = marketItems[itemId]
            val history = historyByItemId[itemId]
            val sortedSamples = history?.observations
                ?.asSequence()
                ?.filter { it.observedAtEpochMs in windowStartMs..windowEndMs && it.unitPriceCopper > 0L }
                ?.map { it.unitPriceCopper }
                ?.sorted()
                ?.toList()
                .orEmpty()

            val capturedBaseline = record.baselineFrom(activeSourceId)
            val (baselineCopper, baselineSource, sampleCount) = when {
                capturedBaseline != null ->
                    Triple(capturedBaseline, WatchBaselineSource.CAPTURED, sortedSamples.size.coerceAtLeast(1))
                sortedSamples.isNotEmpty() ->
                    Triple(medianCopper(sortedSamples), WatchBaselineSource.SEVEN_DAY_MEDIAN, sortedSamples.size)
                item?.marketAvg7dCopper != null && item.marketAvg7dCopper > 0L ->
                    Triple(item.marketAvg7dCopper, WatchBaselineSource.SEVEN_DAY_AVG, 1)
                else ->
                    Triple(null, WatchBaselineSource.NONE, 0)
            }

            val currentBuyout = item?.minBuyoutCopper?.takeIf { it > 0L }
            val hasFreshVerifiedQuote = item != null &&
                item.hasObservedQuote &&
                !item.isStale &&
                !item.isCarriedForward &&
                !item.isBidOnlyListing &&
                currentBuyout != null

            val deltaCopper = if (currentBuyout != null && baselineCopper != null && baselineCopper > 0L) {
                currentBuyout - baselineCopper
            } else {
                null
            }
            val ratio = if (currentBuyout != null && baselineCopper != null && baselineCopper > 0L) {
                currentBuyout.toDouble() / baselineCopper.toDouble()
            } else {
                null
            }
            val pctVsBaseline = ratio?.let { (it - 1.0) * 100.0 }
            val isSnoozed = preferences.isSnoozed(itemId, nowMs)

            var activeAlert: MarketAlert? = null
            if (hasFreshVerifiedQuote && currentBuyout != null && baselineCopper != null && baselineCopper > 0L && deltaCopper != null && ratio != null) {
                val meetsCopperFloor = abs(deltaCopper) >= config.minGoldDeltaCopper
                val kind = when {
                    !meetsCopperFloor -> null
                    ratio <= config.snipeMaxRatio -> MarketAlertKind.SNIPE
                    ratio >= config.spikeMinRatio -> MarketAlertKind.SPIKE
                    else -> null
                }
                if (kind != null) {
                    if (isSnoozed) {
                        snoozedMatches += 1
                    } else {
                        val resolvedName = record.itemName.takeIf { it.isNotBlank() }
                            ?: item?.name?.takeIf { it.isNotBlank() }
                            ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId)
                            ?: "Item #$itemId"
                        activeAlert = MarketAlert(
                            itemId = itemId,
                            itemName = resolvedName,
                            kind = kind,
                            currentBuyoutCopper = currentBuyout,
                            baselineCopper = baselineCopper,
                            ratioVsBaseline = ratio,
                            deltaCopper = deltaCopper,
                            sampleCount = sampleCount,
                            listedQuantity = item?.quantity?.takeIf { it > 0 },
                            isPinned = true,
                            craftContext = craftIndex[itemId],
                            observedAtEpochMs = item?.observedAtEpochMs,
                            baselineSource = baselineSource
                        )
                        alerts += activeAlert
                    }
                }
            }

            statuses += WatchedItemStatus(
                record = record,
                currentBuyoutCopper = currentBuyout,
                listedQuantity = item?.quantity?.takeIf { it > 0 },
                observedAtEpochMs = item?.observedAtEpochMs,
                isStale = item?.isStale == true || item?.isCarriedForward == true,
                baselineCopper = baselineCopper,
                baselineSource = baselineSource,
                deltaCopper = deltaCopper,
                pctVsBaseline = pctVsBaseline,
                activeAlert = activeAlert,
                isSnoozed = isSnoozed
            )
        }

        val rankedAlerts = alerts
            .sortedWith(
                compareByDescending<MarketAlert> { abs(it.ratioVsBaseline - 1.0) }
                    .thenByDescending { it.absDeltaCopper }
                    .thenBy { it.itemId }
            )
            .take(config.maxAlerts.coerceAtLeast(1))

        val rankedStatuses = statuses.sortedWith(
            compareByDescending<WatchedItemStatus> { it.activeAlert != null }
                .thenByDescending { it.activeAlert?.let { a -> abs(a.ratioVsBaseline - 1.0) } ?: -1.0 }
                .thenByDescending { it.record.watchedAtEpochMs }
                .thenBy { it.record.itemName.lowercase() }
        )

        val summary = MarketAlertSummary(
            alerts = rankedAlerts,
            snipeCount = rankedAlerts.count { it.kind == MarketAlertKind.SNIPE },
            spikeCount = rankedAlerts.count { it.kind == MarketAlertKind.SPIKE },
            pinnedCount = rankedAlerts.size,
            snoozedCount = snoozedMatches,
            sensitivity = config.sensitivity
        )
        return summary to rankedStatuses
    }

    /**
     * Lightweight summary phrase suitable for appending to MaruBridge sync messages
     * or rendering in compact headers. Returns null when no actionable alerts exist.
     */
    fun formatSyncAlertSummary(summary: MarketAlertSummary): String? {
        if (summary.isEmpty) return null
        return "Watch: ${summary.compactCountLabel()}"
    }

    internal fun medianCopper(sortedAscending: List<Long>): Long {
        if (sortedAscending.isEmpty()) return 0L
        val n = sortedAscending.size
        val mid = n / 2
        return if (n % 2 == 1) {
            sortedAscending[mid]
        } else {
            ((sortedAscending[mid - 1].toDouble() + sortedAscending[mid].toDouble()) / 2.0).roundToLong()
        }
    }

    private fun buildCraftContextIndex(
        craftOpportunities: List<CraftGoldOpportunity>,
        craftMargins: List<CraftVsBuyMargin>
    ): Map<Int, MarketAlertCraftContext> {
        val index = LinkedHashMap<Int, MarketAlertCraftContext>()

        // Prefer active-character craft opportunities where finished item matches directly.
        craftOpportunities
            .sortedByDescending { it.estimatedEconomicMarginCopper ?: Long.MIN_VALUE }
            .forEach { opp ->
                val finishedId = opp.spec.finishedItemId
                if (finishedId > 0 && finishedId !in index) {
                    index[finishedId] = MarketAlertCraftContext(
                        recipeName = opp.spec.name,
                        profession = opp.spec.profession,
                        craftMarginCopper = opp.estimatedEconomicMarginCopper,
                        isReagentForRecipe = false
                    )
                }
            }

        // Next, link reagents to the most profitable recipe that consumes them.
        craftOpportunities
            .sortedByDescending { it.estimatedEconomicMarginCopper ?: Long.MIN_VALUE }
            .forEach { opp ->
                opp.reagents.forEach { reagent ->
                    if (reagent.itemId > 0 && reagent.itemId !in index) {
                        index[reagent.itemId] = MarketAlertCraftContext(
                            recipeName = opp.spec.name,
                            profession = opp.spec.profession,
                            craftMarginCopper = opp.estimatedEconomicMarginCopper,
                            isReagentForRecipe = true
                        )
                    }
                }
            }

        // Fallback to general catalog craft-vs-buy margins when character has no matching prof.
        craftMargins
            .sortedByDescending { it.savingsCopper }
            .forEach { margin ->
                val finishedId = margin.itemId
                if (finishedId > 0 && finishedId !in index) {
                    index[finishedId] = MarketAlertCraftContext(
                        recipeName = margin.itemName,
                        profession = margin.profession,
                        craftMarginCopper = margin.savingsCopper,
                        isReagentForRecipe = false
                    )
                }
            }

        return index
    }
}
