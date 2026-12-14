package com.example.domain

/**
 * Unified recipe readiness status shared across My materials, Farm, and Crafting screens.
 */
sealed interface RecipeStatus {
    data object Learned : RecipeStatus
    data object Unlearned : RecipeStatus
    data class SkillRequired(val requiredSkill: Int) : RecipeStatus
}

/**
 * Pure derivation of a recipe's status from live/saved known state and profession skill.
 */
fun deriveRecipeStatus(
    isKnown: Boolean,
    requiredSkill: Int?,
    currentSkill: Int?,
    hasProfession: Boolean = true
): RecipeStatus {
    if (isKnown) return RecipeStatus.Learned
    val req = requiredSkill?.takeIf { it > 0 }
    if (!hasProfession) {
        return if (req != null) RecipeStatus.SkillRequired(req) else RecipeStatus.Unlearned
    }
    if (req != null && (currentSkill == null || currentSkill < req)) {
        return RecipeStatus.SkillRequired(req)
    }
    return RecipeStatus.Unlearned
}

fun deriveCraftRecipeStatus(
    opp: CraftGoldOpportunity,
    profile: CharacterProfessionProfile?
): RecipeStatus {
    if (opp.isRecipeConfirmedKnown) return RecipeStatus.Learned
    val hasProfession = profile?.hasProfession(opp.spec.profession) == true
    val currentSkill = profile?.skillFor(opp.spec.profession)
    if (opp.isScannedUnlearned) {
        return deriveRecipeStatus(
            isKnown = false,
            requiredSkill = opp.spec.requiredSkill,
            currentSkill = currentSkill,
            hasProfession = hasProfession
        )
    }
    if (opp.readiness == OpportunityReadiness.READY_NOW && !opp.shouldShowUnlearnedBadge) {
        return RecipeStatus.Learned
    }
    return deriveRecipeStatus(
        isKnown = false,
        requiredSkill = opp.spec.requiredSkill,
        currentSkill = currentSkill,
        hasProfession = hasProfession
    )
}

fun deriveFarmRecipeStatus(
    opp: FarmGoldOpportunity,
    profile: CharacterProfessionProfile?
): RecipeStatus {
    if (opp.readiness == OpportunityReadiness.READY_NOW) return RecipeStatus.Learned
    val prof = opp.spec.requiredProfession
    return if (prof != null) {
        deriveRecipeStatus(
            isKnown = false,
            requiredSkill = opp.spec.requiredSkill,
            currentSkill = profile?.skillFor(prof),
            hasProfession = profile?.hasProfession(prof) == true
        )
    } else {
        val req = opp.spec.requiredSkill?.takeIf { it > 0 }
        if (req != null) RecipeStatus.SkillRequired(req) else RecipeStatus.Unlearned
    }
}

data class MarketMover(
    val itemId: Int,
    val name: String,
    val buyoutCopper: Long,
    val avg7dCopper: Long,
    val pctVsAvg: Double,
    val listedCount: Int
)

data class MarketMoversSummary(
    val winners: List<MarketMover> = emptyList(),
    val losers: List<MarketMover> = emptyList()
) {
    val isEmpty: Boolean get() = winners.isEmpty() && losers.isEmpty()
}

/**
 * Computes the Top N Market Winners (above 7d average) and Losers (below 7d average),
 * filtering out single-listing noise ([minListings] >= 2) and dust-value items ([minAvgCopper] >= 50c).
 */
fun computeMarketMovers(
    items: Collection<MarketItemSnapshot>,
    minListings: Int = 2,
    minAvgCopper: Long = 50L,
    limit: Int = 3
): MarketMoversSummary {
    val eligible = items.mapNotNull { item ->
        if (!item.hasObservedQuote || item.isStale || item.isBidOnlyListing) return@mapNotNull null
        val buyout = item.minBuyoutCopper?.takeIf { it > 0L } ?: return@mapNotNull null
        val avg7d = item.marketAvg7dCopper?.takeIf { it >= minAvgCopper } ?: return@mapNotNull null
        val qty = item.quantity ?: 0
        if (qty < minListings) return@mapNotNull null
        val pct = ((buyout - avg7d).toDouble() / avg7d.toDouble()) * 100.0
        MarketMover(
            itemId = item.itemId,
            name = item.name,
            buyoutCopper = buyout,
            avg7dCopper = avg7d,
            pctVsAvg = pct,
            listedCount = qty
        )
    }
    val winners = eligible
        .filter { it.pctVsAvg > 0.0 }
        .sortedWith(
            compareByDescending<MarketMover> { it.pctVsAvg }
                .thenByDescending { it.listedCount }
                .thenBy { it.itemId }
        )
        .take(limit)

    val losers = eligible
        .filter { it.pctVsAvg < 0.0 }
        .sortedWith(
            compareBy<MarketMover> { it.pctVsAvg }
                .thenByDescending { it.listedCount }
                .thenBy { it.itemId }
        )
        .take(limit)

    return MarketMoversSummary(winners = winners, losers = losers)
}

/**
 * Formats an epoch timestamp into a compact relative age string ("now", "24m", "3h", "2d").
 */
fun formatCompactAge(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    return when {
        mins < 1L -> "now"
        mins < 60L -> "${mins}m"
        mins < 24L * 60L -> "${mins / 60L}h"
        else -> "${mins / (24L * 60L)}d"
    }
}

/**
 * Separates true device network reachability from cached/stale market quotes and historical
 * sync failures so Campfire never falsely displays an "Offline" badge when internet is active.
 */
data class CampfireConnectivityStatus(
    val isDeviceOffline: Boolean,
    val isMarketCachedOrStale: Boolean,
    val ahSupersededAfterSyncFailure: Boolean
)

fun deriveCampfireConnectivityStatus(
    deviceOffline: Boolean,
    isOfflineOverride: Boolean?,
    isLiveMarketApi: Boolean,
    marketLastSyncedMs: Long,
    ahUpgradeScanRefreshFailed: Boolean,
    lastSyncCheckedMs: Long,
    lastSyncHadMarketFailure: Boolean,
    lastSyncHadArmoryFailure: Boolean
): CampfireConnectivityStatus {
    val effectiveDeviceOffline = isOfflineOverride ?: deviceOffline
    val marketCachedOrStale = effectiveDeviceOffline ||
        (!isLiveMarketApi && marketLastSyncedMs > 0L) ||
        (ahUpgradeScanRefreshFailed && !isLiveMarketApi)
    val ahSuperseded = !effectiveDeviceOffline &&
        lastSyncHadMarketFailure &&
        !lastSyncHadArmoryFailure &&
        isLiveMarketApi &&
        marketLastSyncedMs > lastSyncCheckedMs
    return CampfireConnectivityStatus(
        isDeviceOffline = effectiveDeviceOffline,
        isMarketCachedOrStale = marketCachedOrStale,
        ahSupersededAfterSyncFailure = ahSuperseded
    )
}

