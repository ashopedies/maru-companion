package com.example.data

import com.example.domain.RandomSuffixResolver
import java.io.IOException
import java.io.Reader
import java.io.StringReader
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
    val serializedPriceDatabaseDetected: Boolean = false,
    val suffixIdLabels: Map<String, String> = emptyMap()
) {
    val isEmpty: Boolean get() = entries.isEmpty()

    /** Price for the plain base item (never a suffix or item-level variant). */
    fun baseEntry(itemId: Int): AuctionatorPriceEntry? =
        entries[itemId.toString()]?.takeIf { it.isBaseItem }

    /** Every random-suffix variant recorded for [itemId], cheapest first. */
    fun suffixEntries(itemId: Int): List<AuctionatorPriceEntry> =
        entries.values.filter { it.itemId == itemId && it.isSuffixVariant }.sortedBy { it.unitCopper }

    /** Resolves an observed canonical suffix label for a numeric `suffixId` string, if known. */
    fun resolveSuffixLabel(rawSuffix: String?): String? {
        val token = rawSuffix?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return suffixIdLabels[token]
    }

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
    val lastScanEpochMs: Long? = null,
    val suffixIdLabels: Map<String, String> = emptyMap()
) {
    val suffixVariantCount: Int get() = prices.values.count { it.isSuffixVariant }
    val itemLevelVariantCount: Int get() = prices.values.count { it.itemLevel != null && !it.isSuffixVariant }
    val baseItemCount: Int get() = prices.values.count { it.isBaseItem }

    fun toPriceBook(syncedAtMs: Long): AuctionatorPriceBook = AuctionatorPriceBook(
        entries = prices,
        syncedAtMs = syncedAtMs,
        serializedPriceDatabaseDetected = serializedPriceDatabaseDetected,
        suffixIdLabels = suffixIdLabels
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
 *
 * Streaming via [parse] over a [Reader] skips unrelated top-level tables and huge compressed
 * string literals without allocating them on the heap, keeping 10–30 MB `Auctionator.lua` files
 * fast and low-memory on Android.
 */
object AuctionatorLuaParser {

    const val PRICE_DATABASE_KEY = "AUCTIONATOR_PRICE_DATABASE"
    const val POSTING_HISTORY_KEY = "AUCTIONATOR_POSTING_HISTORY"
    const val SAVEDVARS_KEY = "AUCTIONATOR_SAVEDVARS"

    private const val MAX_COPPER = 9_999_999_999L
    private const val MAX_REALM_DEPTH = 3
    private const val LATEST_WINDOW_MS = 24L * 60L * 60L * 1000L
    private const val EPOCH_MS_THRESHOLD = 100_000_000_000.0
    private const val STREAM_BUFFER_CHARS = 16 * 1024
    private const val MAX_SCALAR_STRING_CHARS = 512
    private const val MAX_ITEM_TABLE_DEPTH = 4
    private val POSITIONAL_CONSUMED = String(charArrayOf('\u0000'))

    private val PRICE_FIELDS = listOf(
        "price", "minPrice", "mr", "lowest", "minBuyout", "buyout", "unitPrice", "l", "m", "min"
    )
    private val TIME_FIELDS = listOf("time", "ts", "timestamp", "lastSeen", "scanTime")

    private val BASE_KEY_REGEX = Regex("""^(\d+)$""")
    private val GEAR_SUFFIX_KEY_REGEX = Regex("""^gr:(\d+):(.+)$""")
    private val GEAR_ITEM_LEVEL_KEY_REGEX = Regex("""^g:(\d+):(\d+)$""")
    private val GEAR_ALT_SUFFIX_KEY_REGEX = Regex("""^g:(\d+):(.+)$""")
    private val GEAR_BARE_KEY_REGEX = Regex("""^(?:gr|g):(\d+)$""")
    private val ITEM_ID_SUFFIX_PAIR_REGEX = Regex("""^(\d+):(-?\d+)$""")
    private val ITEM_STRING_PREFIX_REGEX = Regex("""^item:(.+)$""", RegexOption.IGNORE_CASE)
    private val SIGNED_INT_REGEX = Regex("""^-?\d+$""")
    private val TRAILING_ILVL_REGEX = Regex("""^(.+?):(\d{1,3})$""")

    internal data class ParsedKey(
        val key: String,
        val itemId: Int,
        val suffix: String? = null,
        val itemLevel: Int? = null,
        val observedSuffixId: String? = null,
        val observedSuffixLabel: String? = null
    )

    internal data class StreamParseOutcome(
        val result: AuctionatorParseResult,
        val recognizedAuctionatorKey: Boolean
    )

    private class PricePoint(val copper: Long, val observedAtMs: Long?)

    fun parse(luaSource: String): AuctionatorParseResult {
        if (luaSource.isBlank()) return AuctionatorParseResult()
        return parse(StringReader(luaSource))
    }

    fun parse(reader: Reader): AuctionatorParseResult =
        runCatching { parseStreamWithMeta(reader).result }
            .getOrElse { AuctionatorParseResult() }

    @Throws(IOException::class)
    internal fun parseStreamWithMeta(reader: Reader): StreamParseOutcome =
        try {
            StreamLuaParser(reader).parse()
        } catch (io: IOException) {
            throw io
        } catch (_: Throwable) {
            StreamParseOutcome(AuctionatorParseResult(), recognizedAuctionatorKey = false)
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
        val suffixIdLabels = linkedMapOf<String, String>()
        var skipped = 0

        if (priceDb != null && !serialized) {
            skipped += collect(
                container = priceDb,
                depth = 0,
                fallbackMs = lastScanMs,
                origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                out = out,
                suffixIdLabels = suffixIdLabels,
                parentKey = null
            )
        }
        if (history != null) {
            val fromHistory = linkedMapOf<String, AuctionatorPriceEntry>()
            skipped += collect(
                container = history,
                depth = 0,
                fallbackMs = lastScanMs,
                origin = AuctionatorPriceEntry.ORIGIN_POSTING_HISTORY,
                out = fromHistory,
                suffixIdLabels = suffixIdLabels,
                parentKey = null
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
            lastScanEpochMs = lastScanMs,
            suffixIdLabels = suffixIdLabels
        )
    }

    /** Returns the number of skipped (malformed) rows. */
    private fun collect(
        container: LuaValue.Table,
        depth: Int,
        fallbackMs: Long?,
        origin: String,
        out: MutableMap<String, AuctionatorPriceEntry>,
        suffixIdLabels: MutableMap<String, String>,
        parentKey: String?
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
                store(out, parsedKey, point, origin, suffixIdLabels)
                continue
            }

            val table = value as? LuaValue.Table
            if (table == null) {
                skipped++
                continue
            }
            // Legacy layout: ["Blackforge Gauntlets of the Gorilla"] = { mr = 150, id = "4083:1195:0" }
            val idKey = table.get("id")?.asStringOrNull()?.let { rawId ->
                parseLegacyIdKey(rawId, parentItemName = keyText)
            }
            if (idKey != null) {
                val point = extractPrice(table, fallbackMs)
                if (point == null) skipped++ else store(out, idKey, point, origin, suffixIdLabels)
                continue
            }
            // Realm / faction sub-table.
            if (depth < MAX_REALM_DEPTH) {
                skipped += collect(table, depth + 1, fallbackMs, origin, out, suffixIdLabels, parentKey = keyText)
            }
        }
        return skipped
    }

    private fun store(
        out: MutableMap<String, AuctionatorPriceEntry>,
        parsedKey: ParsedKey,
        point: PricePoint,
        origin: String,
        suffixIdLabels: MutableMap<String, String>
    ) {
        if (parsedKey.observedSuffixId != null && parsedKey.observedSuffixLabel != null) {
            suffixIdLabels.putIfAbsent(parsedKey.observedSuffixId, parsedKey.observedSuffixLabel)
        }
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
            val rawSuffix = m.groupValues[2].trim().takeIf { it.isNotEmpty() } ?: return null
            val trailingIlvl = TRAILING_ILVL_REGEX.matchEntire(rawSuffix)
            val cleanSuffix = trailingIlvl?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: rawSuffix
            val itemLevel = trailingIlvl?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it > 0 }
            val observedId = cleanSuffix.takeIf { SIGNED_INT_REGEX.matches(it) && it != "0" }
            return ParsedKey(
                key = "gr:$id:$rawSuffix",
                itemId = id,
                suffix = cleanSuffix,
                itemLevel = itemLevel,
                observedSuffixId = observedId
            )
        }
        GEAR_ITEM_LEVEL_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val level = m.groupValues[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return ParsedKey(key = "g:$id:$level", itemId = id, itemLevel = level)
        }
        GEAR_ALT_SUFFIX_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val rawSuffix = m.groupValues[2].trim().takeIf { it.isNotEmpty() } ?: return null
            val trailingIlvl = TRAILING_ILVL_REGEX.matchEntire(rawSuffix)
            val cleanSuffix = trailingIlvl?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: rawSuffix
            val itemLevel = trailingIlvl?.groupValues?.get(2)?.toIntOrNull()?.takeIf { it > 0 }
            val observedId = cleanSuffix.takeIf { SIGNED_INT_REGEX.matches(it) && it != "0" }
            return ParsedKey(
                key = "g:$id:$rawSuffix",
                itemId = id,
                suffix = cleanSuffix,
                itemLevel = itemLevel,
                observedSuffixId = observedId
            )
        }
        GEAR_BARE_KEY_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return ParsedKey(key = id.toString(), itemId = id)
        }
        ITEM_ID_SUFFIX_PAIR_REGEX.matchEntire(key)?.let { m ->
            val id = m.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val suffixId = m.groupValues[2].toIntOrNull()?.takeIf { it != 0 }
            return if (suffixId != null) {
                ParsedKey(
                    key = "gr:$id:$suffixId",
                    itemId = id,
                    suffix = suffixId.toString(),
                    observedSuffixId = suffixId.toString()
                )
            } else {
                ParsedKey(key = id.toString(), itemId = id)
            }
        }
        ITEM_STRING_PREFIX_REGEX.matchEntire(key)?.let { m ->
            return parseWowItemStringPayload(m.groupValues[1], parentItemName = null)
        }
        if (key.contains("|Hitem:", ignoreCase = true)) {
            SavedVariablesIdentity.parseWowItemLink(key)?.let { link ->
                val suffixId = link.suffixId?.takeIf { it != 0 }
                val suffixLabel = link.itemName?.let { RandomSuffixResolver.splitBaseNameAndSuffix(it)?.second }
                return if (suffixId != null) {
                    ParsedKey(
                        key = "gr:${link.itemId}:$suffixId",
                        itemId = link.itemId,
                        suffix = suffixId.toString(),
                        observedSuffixId = suffixId.toString(),
                        observedSuffixLabel = suffixLabel
                    )
                } else if (suffixLabel != null) {
                    ParsedKey(
                        key = "gr:${link.itemId}:$suffixLabel",
                        itemId = link.itemId,
                        suffix = suffixLabel
                    )
                } else {
                    ParsedKey(key = link.itemId.toString(), itemId = link.itemId)
                }
            }
        }
        if (key.count { it == ':' } >= 6) {
            parseWowItemStringPayload(key, parentItemName = null)?.let { return it }
        }
        return null
    }

    /** Standard WoW multi-colon payload: `itemId:enchant:gem1:gem2:gem3:gem4:suffixId[:...]`. */
    private fun parseWowItemStringPayload(payload: String, parentItemName: String?): ParsedKey? {
        val parts = payload.trim().split(':')
        if (parts.size < 7) return null
        val id = parts[0].trim().toIntOrNull()?.takeIf { it > 0 } ?: return null
        val suffixId = parts[6].trim().toIntOrNull()?.takeIf { it != 0 }
        val suffixLabel = parentItemName?.let { RandomSuffixResolver.splitBaseNameAndSuffix(it)?.second }
        return if (suffixId != null) {
            ParsedKey(
                key = "gr:$id:$suffixId",
                itemId = id,
                suffix = suffixId.toString(),
                observedSuffixId = suffixId.toString(),
                observedSuffixLabel = suffixLabel
            )
        } else if (suffixLabel != null) {
            ParsedKey(
                key = "gr:$id:$suffixLabel",
                itemId = id,
                suffix = suffixLabel
            )
        } else {
            ParsedKey(key = id.toString(), itemId = id)
        }
    }

    /** Legacy `id = "itemId:suffixId:enchantId"` payloads; preserves exact suffix text from the Lua table key when present. */
    private fun parseLegacyIdKey(raw: String, parentItemName: String? = null): ParsedKey? {
        val trimmed = raw.trim()
        val parts = trimmed.split(':')
        val id = parts.firstOrNull()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val suffixId = if (parts.size >= 7) {
            parts.getOrNull(6)?.trim()?.toIntOrNull()?.takeIf { it != 0 }
        } else {
            parts.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it != 0 }
        }
        val suffixLabel = parentItemName?.let { RandomSuffixResolver.splitBaseNameAndSuffix(it)?.second }
        return if (suffixId != null) {
            ParsedKey(
                key = "gr:$id:$suffixId",
                itemId = id,
                suffix = suffixId.toString(),
                observedSuffixId = suffixId.toString(),
                observedSuffixLabel = suffixLabel
            )
        } else if (suffixLabel != null) {
            ParsedKey(
                key = "gr:$id:$suffixLabel",
                itemId = id,
                suffix = suffixLabel
            )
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

    private fun backfillObservedTime(
        entries: MutableMap<String, AuctionatorPriceEntry>,
        fallbackMs: Long
    ) {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val mapEntry = iterator.next()
            if (mapEntry.value.observedAtEpochMs == null) {
                mapEntry.setValue(mapEntry.value.copy(observedAtEpochMs = fallbackMs))
            }
        }
    }

    /**
     * Single-pass buffered Lua scanner that extracts only Auctionator price tables and scan
     * timestamps while skipping unrelated top-level assignments and huge compressed string
     * literals with zero heap allocation.
     */
    private class StreamLuaParser(private val reader: Reader) {
        private val buf = CharArray(STREAM_BUFFER_CHARS)
        private var pos = 0
        private var len = 0
        private var eof = false
        private var consumedChars = 0L

        private var recognizedAuctionatorKey = false
        private var dbVersion: Int? = null
        private var serialized = false
        private var lastScanMs: Long? = null
        private val priceDbEntries = linkedMapOf<String, AuctionatorPriceEntry>()
        private var priceDbSkipped = 0
        private val historyEntries = linkedMapOf<String, AuctionatorPriceEntry>()
        private var historySkipped = 0
        private val suffixIdLabels = linkedMapOf<String, String>()

        fun parse(): StreamParseOutcome {
            skipWhitespaceAndComments()
            while (peek() >= 0) {
                var ident = readIdentifierOrNull()
                if (ident == null) {
                    next()
                    skipWhitespaceAndComments()
                    continue
                }
                if (ident == "local") {
                    skipWhitespaceAndComments()
                    if (peek() != '='.code) {
                        ident = readIdentifierOrNull()
                        if (ident == null) {
                            skipWhitespaceAndComments()
                            continue
                        }
                    }
                }
                skipWhitespaceAndComments()
                if (peek() == '='.code) {
                    next()
                    skipWhitespaceAndComments()
                    when (ident) {
                        PRICE_DATABASE_KEY -> {
                            recognizedAuctionatorKey = true
                            priceDbEntries.clear()
                            priceDbSkipped = 0
                            serialized = false
                            dbVersion = null
                            if (peek() == '{'.code) {
                                priceDbSkipped = streamContainerTable(
                                    depth = 0,
                                    origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                                    out = priceDbEntries,
                                    isPriceDbRoot = true,
                                    parentKey = null
                                )
                            } else {
                                skipValueEnsuringProgress()
                            }
                        }
                        POSTING_HISTORY_KEY -> {
                            recognizedAuctionatorKey = true
                            historyEntries.clear()
                            historySkipped = 0
                            if (peek() == '{'.code) {
                                historySkipped = streamContainerTable(
                                    depth = 0,
                                    origin = AuctionatorPriceEntry.ORIGIN_POSTING_HISTORY,
                                    out = historyEntries,
                                    isPriceDbRoot = false,
                                    parentKey = null
                                )
                            } else {
                                skipValueEnsuringProgress()
                            }
                        }
                        SAVEDVARS_KEY -> {
                            if (peek() == '{'.code) {
                                lastScanMs = streamSavedVarsScanTime()
                            } else {
                                skipValueEnsuringProgress()
                            }
                        }
                        else -> skipValueEnsuringProgress()
                    }
                }
                skipWhitespaceAndComments()
                val sep = peek()
                if (sep == ';'.code || sep == ','.code) {
                    next()
                    skipWhitespaceAndComments()
                }
            }

            if (serialized) {
                priceDbEntries.clear()
                priceDbSkipped = 0
            }

            val resolvedLastScanMs = lastScanMs
            if (resolvedLastScanMs != null) {
                backfillObservedTime(priceDbEntries, resolvedLastScanMs)
                backfillObservedTime(historyEntries, resolvedLastScanMs)
            }

            // The price database wins unless the posting-history observation is strictly newer.
            historyEntries.forEach { (key, candidate) ->
                val existing = priceDbEntries[key]
                if (existing == null) {
                    priceDbEntries[key] = candidate
                } else {
                    val existingTs = existing.observedAtEpochMs ?: 0L
                    val candidateTs = candidate.observedAtEpochMs ?: 0L
                    if (candidateTs > existingTs) priceDbEntries[key] = candidate
                }
            }

            return StreamParseOutcome(
                result = AuctionatorParseResult(
                    prices = priceDbEntries,
                    dbVersion = dbVersion,
                    serializedPriceDatabaseDetected = serialized,
                    skippedRows = priceDbSkipped + historySkipped,
                    lastScanEpochMs = resolvedLastScanMs,
                    suffixIdLabels = suffixIdLabels
                ),
                recognizedAuctionatorKey = recognizedAuctionatorKey
            )
        }

        private fun streamSavedVarsScanTime(): Long? {
            if (peek() != '{'.code) return null
            next() // '{'
            var best: Long? = null
            while (peek() >= 0) {
                skipWhitespaceAndComments()
                val c = peek()
                if (c < 0) break
                if (c == '}'.code) {
                    next()
                    break
                }
                val key = readTableEntryKeyOrNull()
                if (key === POSITIONAL_CONSUMED) {
                    // Positional identifier already consumed.
                } else if (key == null) {
                    skipValueEnsuringProgress()
                } else if (key == "TimeOfLastBrowseScan" || key == "TimeOfLastReplicateScan") {
                    val ts = readScalarValue().asDoubleOrNull()?.let(::normalizeEpochMs)
                    if (ts != null && (best == null || ts > best)) {
                        best = ts
                    }
                } else {
                    skipValueEnsuringProgress()
                }
                consumeOptionalEntrySeparator()
            }
            return best
        }

        private fun streamContainerTable(
            depth: Int,
            origin: String,
            out: MutableMap<String, AuctionatorPriceEntry>,
            isPriceDbRoot: Boolean,
            parentKey: String?
        ): Int {
            if (peek() != '{'.code) return 0
            next() // '{'
            var nextArrayIndex = 1L
            var localSkipped = 0
            var childSkipped = 0
            var legacyIdStr: String? = null
            var bestPriceRank = Int.MAX_VALUE
            var bestPriceCopper: Long? = null
            var bestTimeRank = Int.MAX_VALUE
            var bestTimeMs: Long? = null

            while (peek() >= 0) {
                skipWhitespaceAndComments()
                val c = peek()
                if (c < 0) break
                if (c == '}'.code) {
                    next()
                    break
                }

                var keyText: String? = null
                var isPositional = false

                if (c == '['.code && peek2() != '['.code && peek2() != '='.code) {
                    next() // '['
                    skipWhitespaceAndComments()
                    val rawKey = readScalarValue()
                    skipWhitespaceAndComments()
                    if (peek() == ']'.code) next()
                    skipWhitespaceAndComments()
                    if (peek() == '='.code) next()
                    skipWhitespaceAndComments()
                    when (rawKey) {
                        is LuaValue.Num -> {
                            val idx = rawKey.value.toLong()
                            if (idx == nextArrayIndex) {
                                nextArrayIndex++
                                isPositional = true
                            } else {
                                keyText = idx.toString()
                            }
                        }
                        is LuaValue.Str -> keyText = rawKey.value
                        is LuaValue.Bool -> keyText = rawKey.value.toString()
                        else -> isPositional = true
                    }
                } else if (isIdentifierStart(c)) {
                    val ident = readIdentifierOrNull()
                    skipWhitespaceAndComments()
                    if (peek() == '='.code) {
                        next()
                        skipWhitespaceAndComments()
                        keyText = ident
                    } else {
                        // Positional identifier (true/false/nil/bareword) already consumed.
                        nextArrayIndex++
                        consumeOptionalEntrySeparator()
                        continue
                    }
                } else {
                    isPositional = true
                    nextArrayIndex++
                }

                if (isPositional || keyText == null) {
                    skipValueEnsuringProgress()
                    consumeOptionalEntrySeparator()
                    continue
                }

                val trimmedKey = keyText.trim()
                if (isPriceDbRoot && trimmedKey == "__dbversion") {
                    dbVersion = readScalarValue().asIntOrNull()
                    consumeOptionalEntrySeparator()
                    continue
                }
                if (isPriceDbRoot && trimmedKey == "serialized") {
                    val isSerialized = (readScalarValue() as? LuaValue.Bool)?.value == true
                    if (isSerialized) {
                        serialized = true
                        priceDbEntries.clear()
                        priceDbSkipped = 0
                    }
                    consumeOptionalEntrySeparator()
                    continue
                }
                if (isPriceDbRoot && serialized) {
                    skipValueEnsuringProgress()
                    consumeOptionalEntrySeparator()
                    continue
                }
                if (trimmedKey.isEmpty() || trimmedKey.startsWith("__") || trimmedKey == "serialized") {
                    skipValueEnsuringProgress()
                    consumeOptionalEntrySeparator()
                    continue
                }

                val parsedKey = parseItemKey(trimmedKey)
                if (parsedKey != null) {
                    val value = readSmallValue(depth = 0)
                    val point = extractPrice(value, lastScanMs)
                    if (point == null) {
                        localSkipped++
                    } else {
                        store(out, parsedKey, point, origin, suffixIdLabels)
                    }
                    consumeOptionalEntrySeparator()
                    continue
                }

                if (peek() != '{'.code) {
                    if (!isPriceDbRoot && trimmedKey == "id") {
                        legacyIdStr = readScalarValue().asStringOrNull()
                    } else if (!isPriceDbRoot) {
                        val priceRank = PRICE_FIELDS.indexOf(trimmedKey)
                        val timeRank = if (priceRank < 0) TIME_FIELDS.indexOf(trimmedKey) else -1
                        when {
                            priceRank >= 0 -> {
                                val copper = readScalarValue().asDoubleOrNull()?.let(::toCopper)
                                if (copper != null && priceRank < bestPriceRank) {
                                    bestPriceRank = priceRank
                                    bestPriceCopper = copper
                                }
                            }
                            timeRank >= 0 -> {
                                val ts = readScalarValue().asDoubleOrNull()?.let(::normalizeEpochMs)
                                if (ts != null && timeRank < bestTimeRank) {
                                    bestTimeRank = timeRank
                                    bestTimeMs = ts
                                }
                            }
                            else -> skipValueEnsuringProgress()
                        }
                    } else {
                        skipValueEnsuringProgress()
                    }
                    localSkipped++
                } else if (depth < MAX_REALM_DEPTH) {
                    childSkipped += streamContainerTable(
                        depth = depth + 1,
                        origin = origin,
                        out = out,
                        isPriceDbRoot = false,
                        parentKey = trimmedKey
                    )
                } else {
                    childSkipped += streamLegacyLeafOnlyTable(
                        origin = origin,
                        out = out,
                        parentKey = trimmedKey
                    )
                }

                consumeOptionalEntrySeparator()
            }

            if (!isPriceDbRoot) {
                val legacyKey = legacyIdStr?.let { parseLegacyIdKey(it, parentItemName = parentKey) }
                if (legacyKey != null) {
                    return if (bestPriceCopper != null) {
                        store(out, legacyKey, PricePoint(bestPriceCopper, bestTimeMs ?: lastScanMs), origin, suffixIdLabels)
                        childSkipped
                    } else {
                        childSkipped + 1
                    }
                }
            }
            return localSkipped + childSkipped
        }

        private fun streamLegacyLeafOnlyTable(
            origin: String,
            out: MutableMap<String, AuctionatorPriceEntry>,
            parentKey: String?
        ): Int {
            if (peek() != '{'.code) return 0
            next() // '{'
            var legacyIdStr: String? = null
            var bestPriceRank = Int.MAX_VALUE
            var bestPriceCopper: Long? = null
            var bestTimeRank = Int.MAX_VALUE
            var bestTimeMs: Long? = null

            while (peek() >= 0) {
                skipWhitespaceAndComments()
                val c = peek()
                if (c < 0) break
                if (c == '}'.code) {
                    next()
                    break
                }
                val key = readTableEntryKeyOrNull()
                if (key === POSITIONAL_CONSUMED) {
                    // Positional identifier already consumed.
                } else if (key == null) {
                    skipValueEnsuringProgress()
                } else if (key == "id") {
                    legacyIdStr = readScalarValue().asStringOrNull()
                } else {
                    val priceRank = PRICE_FIELDS.indexOf(key)
                    val timeRank = if (priceRank < 0) TIME_FIELDS.indexOf(key) else -1
                    when {
                        priceRank >= 0 -> {
                            val copper = readScalarValue().asDoubleOrNull()?.let(::toCopper)
                            if (copper != null && priceRank < bestPriceRank) {
                                bestPriceRank = priceRank
                                bestPriceCopper = copper
                            }
                        }
                        timeRank >= 0 -> {
                            val ts = readScalarValue().asDoubleOrNull()?.let(::normalizeEpochMs)
                            if (ts != null && timeRank < bestTimeRank) {
                                bestTimeRank = timeRank
                                bestTimeMs = ts
                            }
                        }
                        else -> skipValueEnsuringProgress()
                    }
                }
                consumeOptionalEntrySeparator()
            }

            val legacyKey = legacyIdStr?.let { parseLegacyIdKey(it, parentItemName = parentKey) } ?: return 0
            return if (bestPriceCopper != null) {
                store(out, legacyKey, PricePoint(bestPriceCopper, bestTimeMs ?: lastScanMs), origin, suffixIdLabels)
                0
            } else {
                1
            }
        }

        /**
         * Reads a table entry's explicit key (`[key] =` or `ident =`) and leaves the cursor
         * positioned at the value, returns [POSITIONAL_CONSUMED] when a positional bareword
         * (`true`/`false`/`nil`/ident) was already consumed, or returns `null` for an unconsumed
         * positional value.
         */
        private fun readTableEntryKeyOrNull(): String? {
            val c = peek()
            if (c == '['.code && peek2() != '['.code && peek2() != '='.code) {
                next() // '['
                skipWhitespaceAndComments()
                val rawKey = readScalarValue()
                skipWhitespaceAndComments()
                if (peek() == ']'.code) next()
                skipWhitespaceAndComments()
                if (peek() == '='.code) next()
                skipWhitespaceAndComments()
                return rawKey.asStringOrNull()?.trim()
            }
            if (isIdentifierStart(c)) {
                val ident = readIdentifierOrNull()
                skipWhitespaceAndComments()
                if (peek() == '='.code) {
                    next()
                    skipWhitespaceAndComments()
                    return ident
                }
                return POSITIONAL_CONSUMED
            }
            return null
        }

        private fun readScalarValue(): LuaValue {
            skipWhitespaceAndComments()
            val c = peek()
            if (c < 0) return LuaValue.Nil
            return when {
                c == '{'.code -> {
                    skipTable()
                    LuaValue.Nil
                }
                c == '"'.code || c == '\''.code -> LuaValue.Str(readBoundedQuotedString(MAX_SCALAR_STRING_CHARS))
                c == '['.code && (peek2() == '['.code || peek2() == '='.code) ->
                    LuaValue.Str(readBoundedBracketOrLongString(MAX_SCALAR_STRING_CHARS))
                isNumberStart(c) -> readNumber()
                isIdentifierStart(c) -> when (val ident = readIdentifierOrNull()) {
                    "true" -> LuaValue.Bool(true)
                    "false" -> LuaValue.Bool(false)
                    "nil", null -> LuaValue.Nil
                    else -> LuaValue.Str(ident)
                }
                else -> LuaValue.Nil
            }
        }

        private fun readSmallValue(depth: Int): LuaValue {
            skipWhitespaceAndComments()
            val c = peek()
            if (c < 0) return LuaValue.Nil
            return when {
                c == '{'.code -> {
                    if (depth >= MAX_ITEM_TABLE_DEPTH) {
                        skipTable()
                        LuaValue.Nil
                    } else {
                        readSmallTable(depth)
                    }
                }
                c == '"'.code || c == '\''.code -> LuaValue.Str(readBoundedQuotedString(MAX_SCALAR_STRING_CHARS))
                c == '['.code && (peek2() == '['.code || peek2() == '='.code) ->
                    LuaValue.Str(readBoundedBracketOrLongString(MAX_SCALAR_STRING_CHARS))
                isNumberStart(c) -> readNumber()
                isIdentifierStart(c) -> when (val ident = readIdentifierOrNull()) {
                    "true" -> LuaValue.Bool(true)
                    "false" -> LuaValue.Bool(false)
                    "nil", null -> LuaValue.Nil
                    else -> LuaValue.Str(ident)
                }
                else -> LuaValue.Nil
            }
        }

        private fun readSmallTable(depth: Int): LuaValue.Table {
            next() // '{'
            val map = linkedMapOf<LuaKey, LuaValue>()
            val array = mutableListOf<LuaValue>()
            var nextArrayIndex = 1L

            while (peek() >= 0) {
                skipWhitespaceAndComments()
                val c = peek()
                if (c < 0) break
                if (c == '}'.code) {
                    next()
                    break
                }

                if (c == '['.code && peek2() != '['.code && peek2() != '='.code) {
                    next() // '['
                    skipWhitespaceAndComments()
                    val rawKey = readScalarValue()
                    skipWhitespaceAndComments()
                    if (peek() == ']'.code) next()
                    skipWhitespaceAndComments()
                    if (peek() == '='.code) next()
                    val value = readSmallValue(depth + 1)
                    val luaKey = when (rawKey) {
                        is LuaValue.Str -> LuaKey.StrKey(rawKey.value)
                        is LuaValue.Num -> {
                            val idx = rawKey.value.toLong()
                            if (idx == nextArrayIndex) {
                                array += value
                                nextArrayIndex++
                            }
                            LuaKey.NumKey(idx)
                        }
                        else -> LuaKey.StrKey(rawKey.toString())
                    }
                    if (value != LuaValue.Nil) {
                        map[luaKey] = value
                    }
                } else if (isIdentifierStart(c)) {
                    val ident = readIdentifierOrNull()
                    skipWhitespaceAndComments()
                    if (ident != null && peek() == '='.code) {
                        next()
                        val value = readSmallValue(depth + 1)
                        if (value != LuaValue.Nil) {
                            map[LuaKey.StrKey(ident)] = value
                        }
                    } else {
                        val value = when (ident) {
                            "true" -> LuaValue.Bool(true)
                            "false" -> LuaValue.Bool(false)
                            "nil", null -> LuaValue.Nil
                            else -> LuaValue.Str(ident)
                        }
                        array += value
                        if (value != LuaValue.Nil) {
                            map[LuaKey.NumKey(nextArrayIndex)] = value
                        }
                        nextArrayIndex++
                    }
                } else {
                    val before = consumedChars
                    val value = readSmallValue(depth + 1)
                    if (consumedChars == before) {
                        next()
                    } else {
                        array += value
                        if (value != LuaValue.Nil) {
                            map[LuaKey.NumKey(nextArrayIndex)] = value
                        }
                        nextArrayIndex++
                    }
                }
                consumeOptionalEntrySeparator()
            }
            return LuaValue.Table(map, array)
        }

        private fun skipValueEnsuringProgress() {
            skipWhitespaceAndComments()
            val c = peek()
            if (c < 0 || c == '}'.code) return
            val before = consumedChars
            skipValue()
            if (consumedChars == before && peek() >= 0 && peek() != '}'.code) {
                next()
            }
        }

        private fun skipValue() {
            skipWhitespaceAndComments()
            val c = peek()
            if (c < 0) return
            when {
                c == '{'.code -> skipTable()
                c == '"'.code || c == '\''.code -> skipQuotedString()
                c == '['.code && (peek2() == '['.code || peek2() == '='.code) -> skipBracketOrLongString()
                isNumberStart(c) -> skipNumber()
                isIdentifierStart(c) -> skipIdentifier()
            }
        }

        private fun skipTable() {
            if (peek() != '{'.code) return
            next() // '{'
            var braceDepth = 1
            while (braceDepth > 0) {
                skipWhitespaceAndComments()
                val c = peek()
                if (c < 0) return
                when (c) {
                    '{'.code -> {
                        next()
                        braceDepth++
                    }
                    '}'.code -> {
                        next()
                        braceDepth--
                    }
                    '"'.code, '\''.code -> skipQuotedString()
                    '['.code -> {
                        if (peek2() == '['.code || peek2() == '='.code) {
                            skipBracketOrLongString()
                        } else {
                            next()
                        }
                    }
                    else -> next()
                }
            }
        }

        private fun skipQuotedString() {
            val quote = next()
            if (quote < 0) return
            while (true) {
                val c = next()
                if (c < 0 || c == quote) return
                if (c == '\\'.code) {
                    if (next() < 0) return
                }
            }
        }

        private fun readBoundedQuotedString(maxChars: Int): String {
            val quote = next()
            if (quote < 0) return ""
            val sb = StringBuilder()
            while (true) {
                val c = next()
                if (c < 0 || c == quote) break
                if (c == '\\'.code) {
                    val esc = next()
                    if (esc < 0) break
                    val decoded: Char = when (esc) {
                        'n'.code -> '\n'
                        'r'.code -> '\r'
                        't'.code -> '\t'
                        'a'.code -> '\u0007'
                        'b'.code -> '\b'
                        'f'.code -> '\u000C'
                        'v'.code -> '\u000B'
                        '\\'.code, '"'.code, '\''.code, '\n'.code, '\r'.code -> esc.toChar()
                        in '0'.code..'9'.code -> {
                            var num = esc - '0'.code
                            var digits = 1
                            while (digits < 3 && peek() in '0'.code..'9'.code) {
                                num = num * 10 + (next() - '0'.code)
                                digits++
                            }
                            num.toChar()
                        }
                        else -> esc.toChar()
                    }
                    if (sb.length < maxChars) sb.append(decoded)
                } else if (sb.length < maxChars) {
                    sb.append(c.toChar())
                }
            }
            return sb.toString()
        }

        private fun skipBracketOrLongString() {
            if (peek() != '['.code) return
            next() // '['
            var level = 0
            while (peek() == '='.code) {
                next()
                level++
            }
            if (peek() == '['.code) {
                next() // second '['
                skipLongStringBody(level)
            }
        }

        private fun skipLongStringBody(level: Int) {
            var c = next()
            while (c >= 0) {
                if (c == ']'.code) {
                    var eq = 0
                    c = next()
                    while (c == '='.code) {
                        eq++
                        c = next()
                    }
                    if (eq == level && c == ']'.code) return
                } else {
                    c = next()
                }
            }
        }

        private fun readBoundedBracketOrLongString(maxChars: Int): String {
            if (peek() != '['.code) return ""
            next() // '['
            var level = 0
            while (peek() == '='.code) {
                next()
                level++
            }
            if (peek() != '['.code) return ""
            next() // second '['
            if (peek() == '\r'.code) next()
            if (peek() == '\n'.code) next()
            val sb = StringBuilder()
            var c = next()
            while (c >= 0) {
                if (c == ']'.code) {
                    var eq = 0
                    c = next()
                    while (c == '='.code) {
                        eq++
                        c = next()
                    }
                    if (eq == level && c == ']'.code) break
                    if (sb.length < maxChars) sb.append(']')
                    repeat(eq) {
                        if (sb.length < maxChars) sb.append('=')
                    }
                } else {
                    if (sb.length < maxChars) sb.append(c.toChar())
                    c = next()
                }
            }
            return sb.toString()
        }

        private fun skipNumber() {
            if (peek() == '-'.code) next()
            if (peek() == '0'.code && (peek2() == 'x'.code || peek2() == 'X'.code)) {
                next()
                next()
                while (isHexDigit(peek())) next()
                return
            }
            while (isAsciiDigit(peek()) || peek() == '.'.code) next()
            if (peek() == 'e'.code || peek() == 'E'.code) {
                next()
                if (peek() == '+'.code || peek() == '-'.code) next()
                while (isAsciiDigit(peek())) next()
            }
        }

        private fun readNumber(): LuaValue.Num {
            val sb = StringBuilder(24)
            val negative = peek() == '-'.code
            if (negative) {
                next()
                sb.append('-')
            }
            if (peek() == '0'.code && (peek2() == 'x'.code || peek2() == 'X'.code)) {
                next()
                next()
                val hex = StringBuilder(16)
                while (isHexDigit(peek())) {
                    val ch = next().toChar()
                    if (hex.length < 32) hex.append(ch)
                }
                val hexVal = hex.toString().toLongOrNull(16) ?: 0L
                return LuaValue.Num(if (negative) -hexVal.toDouble() else hexVal.toDouble())
            }
            while (isAsciiDigit(peek()) || peek() == '.'.code) {
                val ch = next().toChar()
                if (sb.length < 64) sb.append(ch)
            }
            if (peek() == 'e'.code || peek() == 'E'.code) {
                val eCh = next().toChar()
                if (sb.length < 64) sb.append(eCh)
                if (peek() == '+'.code || peek() == '-'.code) {
                    val sign = next().toChar()
                    if (sb.length < 64) sb.append(sign)
                }
                while (isAsciiDigit(peek())) {
                    val ch = next().toChar()
                    if (sb.length < 64) sb.append(ch)
                }
            }
            return LuaValue.Num(sb.toString().toDoubleOrNull() ?: 0.0)
        }

        private fun skipIdentifier() {
            if (!isIdentifierStart(peek())) return
            next()
            while (isIdentifierPart(peek())) next()
        }

        private fun readIdentifierOrNull(): String? {
            if (!isIdentifierStart(peek())) return null
            val sb = StringBuilder(32)
            sb.append(next().toChar())
            while (isIdentifierPart(peek())) {
                val ch = next().toChar()
                if (sb.length < MAX_SCALAR_STRING_CHARS) sb.append(ch)
            }
            return sb.toString()
        }

        private fun consumeOptionalEntrySeparator() {
            skipWhitespaceAndComments()
            val sep = peek()
            if (sep == ','.code || sep == ';'.code) {
                next()
            }
        }

        private fun skipWhitespaceAndComments() {
            while (true) {
                val c = peek()
                if (c < 0) return
                when {
                    c.toChar().isWhitespace() -> next()
                    c == '-'.code && peek2() == '-'.code -> {
                        next()
                        next()
                        if (peek() == '['.code && (peek2() == '['.code || peek2() == '='.code)) {
                            next() // '['
                            var level = 0
                            while (peek() == '='.code) {
                                next()
                                level++
                            }
                            if (peek() == '['.code) {
                                next()
                                skipLongStringBody(level)
                            } else {
                                skipToEndOfLine()
                            }
                        } else {
                            skipToEndOfLine()
                        }
                    }
                    else -> return
                }
            }
        }

        private fun skipToEndOfLine() {
            while (true) {
                val c = peek()
                if (c < 0 || c == '\n'.code) return
                next()
            }
        }

        private fun isNumberStart(c: Int): Boolean {
            if (isAsciiDigit(c)) return true
            if (c == '.'.code) return isAsciiDigit(peek2())
            if (c == '-'.code) {
                val c2 = peek2()
                return isAsciiDigit(c2) || c2 == '.'.code
            }
            return false
        }

        private fun isAsciiDigit(c: Int): Boolean = c in '0'.code..'9'.code

        private fun isHexDigit(c: Int): Boolean =
            c in '0'.code..'9'.code || c in 'a'.code..'f'.code || c in 'A'.code..'F'.code

        private fun isIdentifierStart(c: Int): Boolean =
            c >= 0 && (c.toChar().isLetter() || c == '_'.code)

        private fun isIdentifierPart(c: Int): Boolean =
            c >= 0 && (c.toChar().isLetterOrDigit() || c == '_'.code)

        private fun ensure(needed: Int): Boolean {
            if (len - pos >= needed) return true
            if (eof) return false
            val remaining = len - pos
            if (remaining > 0 && pos > 0) {
                System.arraycopy(buf, pos, buf, 0, remaining)
            }
            pos = 0
            len = remaining
            while (len < needed && !eof) {
                val n = reader.read(buf, len, buf.size - len)
                if (n < 0) {
                    eof = true
                    break
                }
                len += n
            }
            return len - pos >= needed
        }

        private fun peek(): Int = if (ensure(1)) buf[pos].code else -1

        private fun peek2(): Int = if (ensure(2)) buf[pos + 1].code else -1

        private fun next(): Int {
            if (!ensure(1)) return -1
            consumedChars++
            return buf[pos++].code
        }
    }
}
