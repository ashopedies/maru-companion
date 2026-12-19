package com.example.data

import java.util.Locale

/**
 * One Auctionator unit price, always in **copper**.
 *
 * [key] preserves the raw Auctionator item key so random-suffix gear is never collapsed into its
 * base item: `"12345"` (base), `"gr:12345:of the Bear"` / `"gr:12345:51"` (random-suffix gear), and
 * `"g:12345:61"` (item-level variant) all stay distinct entries.
 */
data class AuctionatorPriceEntry(
    val key: String,
    val itemId: Int,
    val unitCopper: Long,
    val suffix: String? = null,
    val itemLevel: Int? = null,
    val observedAtEpochMs: Long? = null,
    val origin: String = ORIGIN_PRICE_DATABASE
) {
    val isSuffixVariant: Boolean get() = suffix != null
    val isBaseItem: Boolean get() = suffix == null && itemLevel == null

    companion object {
        const val SOURCE_NAME = "Auctionator"
        const val ORIGIN_PRICE_DATABASE = "price_database"
        const val ORIGIN_POSTING_HISTORY = "posting_history"
    }
}

/** Persisted set of Auctionator prices, keyed by the raw Auctionator key (suffix identity preserved). */
data class AuctionatorPriceBook(
    val entries: Map<String, AuctionatorPriceEntry> = emptyMap(),
    val syncedAtMs: Long = 0L,
    val serializedPriceDatabaseDetected: Boolean = false
) {
    val isEmpty: Boolean get() = entries.isEmpty()

    /** Price for the plain base item (never a suffix or item-level variant). */
    fun baseEntry(itemId: Int): AuctionatorPriceEntry? =
        entries[itemId.toString()]?.takeIf { it.isBaseItem }

    /** Every random-suffix variant recorded for [itemId], cheapest first. */
    fun suffixEntries(itemId: Int): List<AuctionatorPriceEntry> =
        entries.values.filter { it.itemId == itemId && it.isSuffixVariant }.sortedBy { it.unitCopper }

    /** Exact (case-insensitive) suffix lookup, e.g. `suffixEntry(15243, "of the Channeler")`. */
    fun suffixEntry(itemId: Int, suffix: String): AuctionatorPriceEntry? {
        val wanted = suffix.trim().lowercase(Locale.ROOT)
        if (wanted.isEmpty()) return null
        return entries.values.firstOrNull {
            it.itemId == itemId && it.suffix?.trim()?.lowercase(Locale.ROOT) == wanted
        }
    }
}

data class AuctionatorParseResult(
    val prices: Map<String, AuctionatorPriceEntry> = emptyMap(),
    val dbVersion: Int? = null,
    val serializedPriceDatabaseDetected: Boolean = false,
    val skippedRows: Int = 0,
    val lastScanEpochMs: Long? = null
) {
    val suffixVariantCount: Int get() = prices.values.count { it.isSuffixVariant }
    val itemLevelVariantCount: Int get() = prices.values.count { it.itemLevel != null && !it.isSuffixVariant }
    val baseItemCount: Int get() = prices.values.count { it.isBaseItem }

    fun toPriceBook(syncedAtMs: Long): AuctionatorPriceBook = AuctionatorPriceBook(
        entries = prices,
        syncedAtMs = syncedAtMs,
        serializedPriceDatabaseDetected = serializedPriceDatabaseDetected
    )

    fun diagnosticSummary(): String = buildString {
        append("Auctionator: ")
        append(prices.size)
        append(" price(s) (")
        append(suffixVariantCount)
        append(" random-suffix variant(s)")
        if (skippedRows > 0) append(", ").append(skippedRows).append(" skipped row(s)")
        append(").")
        if (serializedPriceDatabaseDetected) {
            append(" The compressed AUCTIONATOR_PRICE_DATABASE is not readable on-device; ")
            append("used AUCTIONATOR_POSTING_HISTORY instead.")
        }
    }
}

/**
 * Parses `Auctionator.lua` SavedVariables.
 *
 * - `AUCTIONATOR_PRICE_DATABASE` (plain Lua only; the newer serialized/compressed blob flagged with
 *   `["serialized"] = true` is detected and skipped, never decoded).
 * - `AUCTIONATOR_POSTING_HISTORY` (plain Lua: item key -> list of `{ price, quantity, time }`).
 * - `AUCTIONATOR_SAVEDVARS` scan timestamps as a fallback observation time.
 *
 * Prices are copper. Timestamps are epoch seconds in Auctionator and are converted to epoch
 * milliseconds. Malformed rows, `__dbversion`, and non-numeric values are skipped without throwing.
 */
object AuctionatorLuaParser {

    const val PRICE_DATABASE_KEY = "AUCTIONATOR_PRICE_DATABASE"
    const val POSTING_HISTORY_KEY = "AUCTIONATOR_POSTING_HISTORY"
    const val SAVEDVARS_KEY = "AUCTIONATOR_SAVEDVARS"

    private const val MAX_COPPER = 9_999_999_999L
    private const val MAX_REALM_DEPTH = 3
    private const val LATEST_WINDOW_MS = 24L * 60L * 60L * 1000L
    private const val EPOCH_MS_THRESHOLD = 100_000_000_000.0

    private val PRICE_FIELDS = listOf(
        "price", "minPrice", "mr", "lowest", "minBuyout", "buyout", "unitPrice", "l", "m", "min"
    )
    private val TIME_FIELDS = listOf("time", "ts", "timestamp", "lastSeen", "scanTime")

    private val BASE_KEY_REGEX = Regex("""^(\d+)$""")
    private val GEAR_SUFFIX_KEY_REGEX = Regex("""^gr:(\d+):(.+)$""")
    private val GEAR_ITEM_LEVEL_KEY_REGEX = Regex("""^g:(\d+):(\d+)$""")
    private val GEAR_BARE_KEY_REGEX = Regex("""^(?:gr|g):(\d+)$""")

    internal data class ParsedKey(
        val key: String,
        val itemId: Int,
        val suffix: String? = null,
        val itemLevel: Int? = null
    )

    private class PricePoint(val copper: Long, val observedAtMs: Long?)

    fun parse(luaSource: String): AuctionatorParseResult {
        if (luaSource.isBlank()) return AuctionatorParseResult()
        val assignments = runCatching { LuaTableReader(luaSource).parseTopLevelAssignments() }
            .getOrElse { return AuctionatorParseResult() }
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): AuctionatorParseResult {
        val priceDb = assignments[PRICE_DATABASE_KEY] as? LuaValue.Table
        val history = assignments[POSTING_HISTORY_KEY] as? LuaValue.Table
        val savedVars = assignments[SAVEDVARS_KEY] as? LuaValue.Table

        val lastScanMs = listOfNotNull(
            savedVars?.get("TimeOfLastBrowseScan")?.asDoubleOrNull()?.let(::normalizeEpochMs),
            savedVars?.get("TimeOfLastReplicateScan")?.asDoubleOrNull()?.let(::normalizeEpochMs)
        ).maxOrNull()

        val serialized = priceDb?.bool("serialized") == true
        val dbVersion = priceDb?.int("__dbversion")

        val out = linkedMapOf<String, AuctionatorPriceEntry>()
        var skipped = 0

        if (priceDb != null && !serialized) {
            skipped += collect(
                container = priceDb,
                depth = 0,
                fallbackMs = lastScanMs,
                origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                out = out
            )
        }
        if (history != null) {
            val fromHistory = linkedMapOf<String, AuctionatorPriceEntry>()
            skipped += collect(
                container = history,
                depth = 0,
                fallbackMs = lastScanMs,
                origin = AuctionatorPriceEntry.ORIGIN_POSTING_HISTORY,
                out = fromHistory
            )
            // The price database wins unless the posting-history observation is strictly newer.
            fromHistory.forEach { (key, candidate) ->
                val existing = out[key]
                if (existing == null) {
                    out[key] = candidate
                } else {
                    val existingTs = existing.observedAtEpochMs ?: 0L
                    val candidateTs = candidate.observedAtEpochMs ?: 0L
                    if (candidateTs > existingTs) out[key] = candidate
                }
            }
        }

        return AuctionatorParseResult(
            prices = out,
            dbVersion = dbVersion,
            serializedPriceDatabaseDetected = serialized,
            skippedRows = skipped,
            lastScanEpochMs = lastScanMs
        )
    }

    /** Returns the number of skipped (malformed) rows. */
    private fun collect(
        container: LuaValue.Table,
        depth: Int,
        fallbackMs: Long?,
        origin: String,
        out: MutableMap<String, AuctionatorPriceEntry>
    ): Int {
        var skipped = 0
        val positionalCount = container.arrayValues().size
        for ((luaKey, value) in container.entries()) {
            if (luaKey is LuaKey.NumKey && luaKey.value <= positionalCount) continue
            val keyText = luaKey.toString().trim()
            if (keyText.isEmpty() || keyText.startsWith("__") || keyText == "serialized") continue

            val parsedKey = parseItemKey(keyText)
            if (parsedKey != null) {
                val point = extractPrice(value, fallbackMs)
                if (point == null) {
                    skipped++
                    continue
                }
                store(out, parsedKey, point, origin)
                continue
            }

            val table = value as? LuaValue.Table
            if (table == null) {
                skipped++
                continue
            }
            // Legacy layout: ["Copper Ore"] = { mr = 150, id = "2770:0:0" }
            val idKey = table.get("id")?.asStringOrNull()?.let(::parseLegacyIdKey)
            if (idKey != null) {
                val point = extractPrice(table, fallbackMs)
                if (point == null) skipped++ else store(out, idKey, point, origin)
                continue
            }
            // Realm / faction sub-table.
            if (depth < MAX_REALM_DEPTH) {
                skipped += collect(table, depth + 1, fallbackMs, origin, out)
            }
        }
        return skipped
    }

    private fun store(
        out: MutableMap<String, AuctionatorPriceEntry>,
        parsedKey: ParsedKey,
        point: PricePoint,
        origin: String
    ) {
        val candidate = AuctionatorPriceEntry(
            key = parsedKey.key,
            itemId = parsedKey.itemId,
            unitCopper = point.copper,
            suffix = parsedKey.suffix,
            itemLevel = parsedKey.itemLevel,
            observedAtEpochMs = point.observedAtMs,
            origin = origin
        )
        val existing = out[parsedKey.key]
        // Across realm/faction tables keep the most recent observation, then the lowest price.
        if (existing == null) {
            out[parsedKey.key] = candidate
            return
        }
        val existingTs = existing.observedAtEpochMs ?: 0L
        val candidateTs = candidate.observedAtEpochMs ?: 0L
        if (candidateTs > existingTs || (candidateTs == existingTs && candidate.unitCopper < existing.unitCopper)) {
            out[parsedKey.key] = candidate
        }
    }

    internal fun parseItemKey(rawKey: String): ParsedKey? {
        val key = rawKey.trim()
        BASE_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return ParsedKey(key = id.toString(), itemId = id)
        }
        GEAR_SUFFIX_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val suffix = m.groupValues[2].trim().takeIf { it.isNotEmpty() } ?: return null
            return ParsedKey(key = "gr:$id:$suffix", itemId = id, suffix = suffix)
        }
        GEAR_ITEM_LEVEL_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val level = m.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return ParsedKey(key = "g:$id:$level", itemId = id, itemLevel = level)
        }
        GEAR_BARE_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return ParsedKey(key = id.toString(), itemId = id)
        }
        return null
    }

    /** Legacy `id = "itemId:suffixId:enchantId"` payloads; a non-zero suffix id keeps suffix identity. */
    private fun parseLegacyIdKey(raw: String): ParsedKey? {
        val parts = raw.trim().split(':')
        val id = parts.firstOrNull()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val suffixId = parts.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it != 0 }
        return if (suffixId != null) {
            ParsedKey(key = "gr:$id:$suffixId", itemId = id, suffix = suffixId.toString())
        } else {
            ParsedKey(key = id.toString(), itemId = id)
        }
    }

    private fun extractPrice(value: LuaValue, fallbackMs: Long?): PricePoint? = when (value) {
        is LuaValue.Num -> toCopper(value.value)?.let { PricePoint(it, fallbackMs) }
        is LuaValue.Str -> value.value.trim().toDoubleOrNull()?.let(::toCopper)?.let { PricePoint(it, fallbackMs) }
        is LuaValue.Table -> extractTablePrice(value, fallbackMs)
        else -> null
    }

    private fun extractTablePrice(table: LuaValue.Table, fallbackMs: Long?): PricePoint? {
        // Posting-history style: a list of { price, quantity, time } rows.
        val rows = table.arrayValues().mapNotNull { it as? LuaValue.Table }
        if (rows.isNotEmpty()) {
            val points = rows.mapNotNull { row -> directPrice(row, fallbackMs) }
            if (points.isEmpty()) return null
            val latest = points.mapNotNull { it.observedAtMs }.maxOrNull()
            val window = if (latest != null) {
                points.filter { (it.observedAtMs ?: 0L) >= latest - LATEST_WINDOW_MS }
            } else {
                points
            }
            return window.minWithOrNull(
                compareBy<PricePoint> { it.copper }.thenByDescending { it.observedAtMs ?: 0L }
            )
        }
        return directPrice(table, fallbackMs)
    }

    private fun directPrice(table: LuaValue.Table, fallbackMs: Long?): PricePoint? {
        val copper = PRICE_FIELDS.firstNotNullOfOrNull { field ->
            table.get(field)?.asDoubleOrNull()?.let(::toCopper)
        } ?: return null
        val observed = TIME_FIELDS.firstNotNullOfOrNull { field ->
            table.get(field)?.asDoubleOrNull()?.let(::normalizeEpochMs)
        } ?: fallbackMs
        return PricePoint(copper, observed)
    }

    private fun toCopper(raw: Double): Long? {
        if (raw.isNaN() || raw.isInfinite() || raw <= 0.0) return null
        val copper = Math.round(raw)
        return copper.takeIf { it in 1..MAX_COPPER }
    }

    private fun normalizeEpochMs(raw: Double): Long? {
        if (raw.isNaN() || raw.isInfinite() || raw <= 0.0) return null
        return if (raw < EPOCH_MS_THRESHOLD) (raw * 1000.0).toLong() else raw.toLong()
    }
}
