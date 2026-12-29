package com.example.data

import com.example.domain.MarketPriceSourceId
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset

/**
 * A single auction house listing entry for a specific house (region + ruleset + faction).
 * Plain items have blank [bonusKey] and [suffixName]; random-suffix variants carry the provider's
 * [bonusKey] and exact English [suffixName] alongside the variant's own lowest buyout price.
 */
data class HouseListingRow(
    val itemId: Int,
    val bonusKey: String = "",
    val suffixName: String = "",
    val name: String = "",
    val minBuyoutCopper: Long? = null,
    val bidCopper: Long? = null,
    val marketValueCopper: Long? = null,
    val medianCopper: Long? = null,
    val avg7dCopper: Long? = null,
    val quantity: Int = 0,
    val auctionCount: Int? = null,
    val isBidOnly: Boolean = false,
    val itemLevel: Int? = null,
    val requiredLevel: Int? = null,
    val quality: Int? = null,
    val inventoryType: Int? = null,
    val iconName: String? = null,
    val soldPerDay: Double? = null,
    val saleRate: Double? = null,
    val avgSaleCopper: Long? = null
) {
    val isSuffixVariant: Boolean
        get() = bonusKey.isNotBlank() || suffixName.isNotBlank()
}

/**
 * Full house-level auction snapshot returned by a [MarketPriceSource] for Gear upgrade scanning.
 * Contains every listed row (plain items and, when supported by the source, live suffix variants)
 * from a single provider and a single auction house — never mixed across sources or factions.
 */
data class HouseListingsSnapshot(
    val sourceId: MarketPriceSourceId,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val faction: WowFaction,
    val observedAtEpochMs: Long,
    val scannedAtEpochMs: Long = observedAtEpochMs,
    val listings: List<HouseListingRow>,
    val refreshFailed: Boolean = false,
    val failureReason: String? = null,
    /** True after a failed refresh or once the scan is over a day old, matching item snapshots. */
    val isStale: Boolean = refreshFailed,
    /** True when a requested refresh made no request because the source's cooldown is still running. */
    val refreshSkipped: Boolean = false
) {
    val hasListings: Boolean get() = listings.isNotEmpty()
    val plainRowsByItemId: Map<Int, HouseListingRow> by lazy {
        listings.asSequence()
            .filter { !it.isSuffixVariant }
            .associateBy { it.itemId }
    }
    val listingsByItemId: Map<Int, List<HouseListingRow>> by lazy {
        listings.groupBy { it.itemId }
    }
}

/**
 * Single market price source interface shared by Gear, Gold, Watchlist, Item view, and Campfire.
 * Switching the injected implementation switches every screen together without mixing sources.
 */
interface MarketPriceSource {
    val sourceId: MarketPriceSourceId
    val displayName: String get() = sourceId.displayName
    val attributionLabel: String get() = sourceId.attributionLabel

    /** When this house accepts its next request, or null when a refresh is possible now. */
    fun nextRefreshAllowedAtMs(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Long? = null
    val attributionUrl: String get() = sourceId.attributionUrl

    fun itemUrl(itemId: Int, itemName: String = ""): String = sourceId.itemUrl(itemId, itemName)

    /** True if this provider has a saved local scan on disk for the requested auction house. */
    fun hasSavedScan(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Boolean

    /** When the saved local scan file was last written, or 0 if there is none. Changes with every new save. */
    fun savedScanModifiedMs(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Long = 0L

    /**
     * Loads tracked/market prices for Gold, Watchlist, Item view, and Campfire.
     * When [refresh] is false, reads strictly from this source's local saved scan with zero network I/O.
     * When [refresh] is true and the provider is unavailable or rate-limited, returns this source's
     * last saved scan with its age and never falls back to another provider.
     */
    suspend fun load(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        refresh: Boolean
    ): MarketFetchBundle

    /**
     * Loads the full house listing snapshot (including live suffix variants when supported)
     * for Gear upgrade scanning. Returns `null` when [refresh] is false and no saved scan exists.
     */
    suspend fun loadHouseListings(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        refresh: Boolean
    ): HouseListingsSnapshot?
}
