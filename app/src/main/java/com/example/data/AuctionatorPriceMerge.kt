package com.example.data

import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import java.util.concurrent.TimeUnit

/** Display metadata used when Auctionator supplies a price for an item AHLedger never listed. */
data class AuctionatorItemMeta(
    val name: String,
    val category: String,
    val rarity: ItemRarity
)

/**
 * Non-destructive market merge: **AHLedger > Auctionator**.
 *
 * Auctionator only fills gaps. An item that already carries a valid observed quote
 * ([MarketItemSnapshot.hasObservedQuote]) is returned untouched, even if that quote is stale or
 * carried forward. Items whose quote is missing/invalid (unobserved, bid-only, or AHLedger rolling
 * average only) get an Auctionator buyout while keeping their existing average/bid fields.
 *
 * Only plain base-item entries feed [MarketItemSnapshot]s (keyed by item id). Random-suffix
 * (`gr:<id>:<suffix>`) and item-level (`g:<id>:<ilvl>`) variants are never collapsed into the base
 * item; they stay available through [AuctionatorPriceBook.suffixEntries] / [AuctionatorPriceBook.suffixEntry].
 */
object AuctionatorPriceMerge {

    const val SOURCE_LABEL_PREFIX = AuctionatorPriceEntry.SOURCE_NAME

    fun fillMarketGaps(
        ahLedgerItems: Map<Int, MarketItemSnapshot>,
        book: AuctionatorPriceBook?,
        region: WowRegion,
        ruleset: WowRuleset,
        nowMs: Long,
        metaFor: (Int) -> AuctionatorItemMeta? = { null }
    ): Map<Int, MarketItemSnapshot> {
        if (book == null || book.isEmpty) return ahLedgerItems
        var result: MutableMap<Int, MarketItemSnapshot>? = null
        for (entry in book.entries.values) {
            if (!entry.isBaseItem || entry.unitCopper <= 0L) continue
            val existing = ahLedgerItems[entry.itemId]
            if (existing != null && existing.hasObservedQuote) continue
            val meta = metaFor(entry.itemId)
            if (existing == null && meta == null) continue
            val filled = buildFilledSnapshot(entry, existing, meta, region, ruleset, nowMs)
            val target = result ?: LinkedHashMap(ahLedgerItems).also { result = it }
            target[entry.itemId] = filled
        }
        return result ?: ahLedgerItems
    }

    private fun buildFilledSnapshot(
        entry: AuctionatorPriceEntry,
        existing: MarketItemSnapshot?,
        meta: AuctionatorItemMeta?,
        region: WowRegion,
        ruleset: WowRuleset,
        nowMs: Long
    ): MarketItemSnapshot {
        val base = existing ?: ProactiveSynthesizer.unobservedMarketItem(
            entry.itemId,
            meta?.name ?: "Item #${entry.itemId}",
            meta?.category ?: "Trade Goods",
            meta?.rarity ?: ItemRarity.COMMON,
            region,
            ruleset
        )
        val observedAt = entry.observedAtEpochMs
        val isOlderThanDay = observedAt == null || (nowMs - observedAt) > TimeUnit.DAYS.toMillis(1)
        val ageLabel = MakeGoldEngine.formatLastSeenAge(observedAt, nowMs)
        val origin = if (entry.origin == AuctionatorPriceEntry.ORIGIN_POSTING_HISTORY) {
            "$SOURCE_LABEL_PREFIX posting"
        } else {
            SOURCE_LABEL_PREFIX
        }
        return base.copy(
            minBuyoutCopper = entry.unitCopper,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = region,
            observedRuleset = ruleset,
            observedAtEpochMs = observedAt,
            isStale = isOlderThanDay,
            isCarriedForward = true,
            sourceLabel = "$origin · $ageLabel"
        )
    }
}
