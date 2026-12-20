package com.example.data

import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.RandomSuffixResolver
import com.example.domain.UpgradeCandidateResult
import java.util.Locale

enum class GearPriceSource(val label: String) {
    AHLEDGER("AHLedger"),
    AUCTIONATOR("Auctionator")
}

enum class GearPriceMatchPrecision(val label: String) {
    BASE("base"),
    SUFFIX("suffix")
}

data class ResolvedGearPrice(
    val copper: Long,
    val source: GearPriceSource,
    val precision: GearPriceMatchPrecision,
    val observedAtEpochMs: Long?,
    val isSuffixItem: Boolean
) {
    fun formatAge(nowMs: Long): String = formatGearPriceAge(observedAtEpochMs, nowMs)

    fun formatPriceColumnAge(nowMs: Long, isCachedAhLedger: Boolean = false): String {
        val age = formatAge(nowMs)
        return if (source == GearPriceSource.AHLEDGER && isCachedAhLedger) {
            "Cached · $age"
        } else {
            age
        }
    }

    fun formatMetaLabel(nowMs: Long, isCachedAhLedger: Boolean = false): String = buildString {
        if (source == GearPriceSource.AHLEDGER && isCachedAhLedger) {
            append("Cached · ")
        }
        append(source.label)
        if (isSuffixItem) {
            append(" · ")
            append(precision.label)
        }
        append(" · ")
        append(formatAge(nowMs))
    }
}

/**
 * Formats an individual quote timestamp cleanly for Gear rows without falling back to global AH
 * sync time when the specific entry has no recorded timestamp.
 */
fun formatGearPriceAge(observedAtEpochMs: Long?, nowMs: Long): String {
    if (observedAtEpochMs == null || observedAtEpochMs <= 0L) return "age unknown"
    val diffMs = (nowMs - observedAtEpochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days < 14L -> "${days}d ago"
        else -> "${days / 7L}w ago"
    }
}

/**
 * Gear-tab-only non-destructive price resolver.
 *
 * Precedence rules:
 * - **Base (non-suffix) items:** `AHLedger > Auctionator`.
 * - **Random-suffix items:** exact-suffix `AHLedger` > exact-suffix `Auctionator` >
 *   base-item `AHLedger` > base-item `Auctionator`.
 *
 * Auctionator entries always keep their own [AuctionatorPriceEntry.observedAtEpochMs] (never
 * falling back to `scanObservedMs` or [AuctionatorPriceBook.syncedAtMs]).
 */
object GearPriceResolver {

    fun resolveOfferSuffix(
        offer: UpgradeCandidateResult,
        displayItemName: String? = null
    ): String? {
        offer.evaluatedSuffixLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        displayItemName?.let { RandomSuffixResolver.splitBaseNameAndSuffix(it)?.second }?.let { return it }
        RandomSuffixResolver.splitBaseNameAndSuffix(offer.item.name)?.second?.let { return it }
        return null
    }

    fun isSuffixOffer(
        offer: UpgradeCandidateResult,
        displayItemName: String? = null
    ): Boolean = offer.isRandomSuffixRollEstimate || resolveOfferSuffix(offer, displayItemName) != null

    /**
     * Finds an exact suffix match in [book] for [itemId] and [suffix]. Matches trimmed
     * case-insensitive raw strings or canonical suffix labels (e.g. `"of the Gorilla"` vs
     * `"Gorilla"`), and never collapses to a base entry or a different suffix.
     */
    fun resolveExactSuffixEntry(
        book: AuctionatorPriceBook?,
        itemId: Int,
        suffix: String?
    ): AuctionatorPriceEntry? {
        if (book == null || book.isEmpty) return null
        val rawWanted = suffix?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        book.suffixEntry(itemId, rawWanted)?.takeIf { it.unitCopper > 0L }?.let { return it }

        val canonicalWanted = RandomSuffixResolver.matchSuffixLabel(rawWanted)
            ?.lowercase(Locale.ROOT)
            ?: rawWanted.lowercase(Locale.ROOT)
        return book.entries.values
            .filter { entry ->
                if (entry.itemId != itemId || !entry.isSuffixVariant || entry.unitCopper <= 0L) {
                    return@filter false
                }
                val entrySuffix = entry.suffix?.trim()?.takeIf { it.isNotEmpty() } ?: return@filter false
                val entryCanonical = RandomSuffixResolver.matchSuffixLabel(entrySuffix)
                    ?.lowercase(Locale.ROOT)
                    ?: entrySuffix.lowercase(Locale.ROOT)
                entryCanonical == canonicalWanted
            }
            .minWithOrNull(
                compareByDescending<AuctionatorPriceEntry> { it.observedAtEpochMs ?: 0L }
                    .thenBy { it.unitCopper }
            )
    }

    fun resolve(
        offer: UpgradeCandidateResult,
        displayItemName: String? = null,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        scanObservedMs: Long? = null,
        auctionatorBook: AuctionatorPriceBook? = null,
        ahLedgerHasExactSuffixPrice: Boolean = false
    ): ResolvedGearPrice? {
        val itemId = offer.item.itemId
        val resolvedName = displayItemName ?: ItemDisplayResolver.displayOfferName(offer, marketItems)
        val suffix = resolveOfferSuffix(offer, resolvedName)
        val isSuffixItem = offer.isRandomSuffixRollEstimate || suffix != null
        val snap = marketItems[itemId]
        val snapIsFromAuctionator = snap != null &&
            snap.sourceLabel.startsWith(AuctionatorPriceEntry.SOURCE_NAME, ignoreCase = true)

        val ahLedgerCopper = if (!snapIsFromAuctionator) {
            offer.ahPriceCopper?.takeIf { it > 0L }
                ?: snap?.takeIf { it.hasObservedQuote }?.minBuyoutCopper?.takeIf { it > 0L }
        } else {
            null
        }
        val ahLedgerObservedMs = if (!snapIsFromAuctionator) {
            snap?.observedAtEpochMs?.takeIf { it > 0L }
                ?: scanObservedMs?.takeIf { it > 0L }
        } else {
            null
        }

        val auctionatorBase = auctionatorBook?.baseEntry(itemId)?.takeIf { it.unitCopper > 0L }
        val snapAuctionatorCopper = if (snapIsFromAuctionator) {
            offer.ahPriceCopper?.takeIf { it > 0L }
                ?: snap?.takeIf { it.hasObservedQuote }?.minBuyoutCopper?.takeIf { it > 0L }
        } else {
            null
        }
        val snapAuctionatorObservedMs = if (snapIsFromAuctionator) {
            snap?.observedAtEpochMs?.takeIf { it > 0L }
        } else {
            null
        }

        if (isSuffixItem) {
            // 1. Exact-suffix AHLedger quote (none in current AHL1 snapshots; guarded for future support).
            if (ahLedgerHasExactSuffixPrice && ahLedgerCopper != null) {
                return ResolvedGearPrice(
                    copper = ahLedgerCopper,
                    source = GearPriceSource.AHLEDGER,
                    precision = GearPriceMatchPrecision.SUFFIX,
                    observedAtEpochMs = ahLedgerObservedMs,
                    isSuffixItem = true
                )
            }
            // 2. Exact-suffix Auctionator entry (beats base-item-only AHLedger fallback).
            val auctionatorSuffix = resolveExactSuffixEntry(auctionatorBook, itemId, suffix)
            if (auctionatorSuffix != null) {
                return ResolvedGearPrice(
                    copper = auctionatorSuffix.unitCopper,
                    source = GearPriceSource.AUCTIONATOR,
                    precision = GearPriceMatchPrecision.SUFFIX,
                    observedAtEpochMs = auctionatorSuffix.observedAtEpochMs?.takeIf { it > 0L },
                    isSuffixItem = true
                )
            }
            // 3. Base-item AHLedger fallback.
            if (ahLedgerCopper != null) {
                return ResolvedGearPrice(
                    copper = ahLedgerCopper,
                    source = GearPriceSource.AHLEDGER,
                    precision = GearPriceMatchPrecision.BASE,
                    observedAtEpochMs = ahLedgerObservedMs,
                    isSuffixItem = true
                )
            }
            // 4. Base-item Auctionator fallback.
            if (auctionatorBase != null) {
                return ResolvedGearPrice(
                    copper = auctionatorBase.unitCopper,
                    source = GearPriceSource.AUCTIONATOR,
                    precision = GearPriceMatchPrecision.BASE,
                    observedAtEpochMs = auctionatorBase.observedAtEpochMs?.takeIf { it > 0L },
                    isSuffixItem = true
                )
            }
            if (snapAuctionatorCopper != null) {
                return ResolvedGearPrice(
                    copper = snapAuctionatorCopper,
                    source = GearPriceSource.AUCTIONATOR,
                    precision = GearPriceMatchPrecision.BASE,
                    observedAtEpochMs = snapAuctionatorObservedMs,
                    isSuffixItem = true
                )
            }
            return null
        }

        // Base (non-suffix) items keep AHLedger > Auctionator.
        if (ahLedgerCopper != null) {
            return ResolvedGearPrice(
                copper = ahLedgerCopper,
                source = GearPriceSource.AHLEDGER,
                precision = GearPriceMatchPrecision.BASE,
                observedAtEpochMs = ahLedgerObservedMs,
                isSuffixItem = false
            )
        }
        if (snapAuctionatorCopper != null) {
            return ResolvedGearPrice(
                copper = snapAuctionatorCopper,
                source = GearPriceSource.AUCTIONATOR,
                precision = GearPriceMatchPrecision.BASE,
                observedAtEpochMs = snapAuctionatorObservedMs,
                isSuffixItem = false
            )
        }
        if (auctionatorBase != null) {
            return ResolvedGearPrice(
                copper = auctionatorBase.unitCopper,
                source = GearPriceSource.AUCTIONATOR,
                precision = GearPriceMatchPrecision.BASE,
                observedAtEpochMs = auctionatorBase.observedAtEpochMs?.takeIf { it > 0L },
                isSuffixItem = false
            )
        }
        return null
    }
}
