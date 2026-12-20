package com.example.data

import com.example.domain.RandomSuffixResolver
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.StringReader
import java.util.Locale
import java.util.zip.Inflater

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

    val unmappedNumericSuffixCount: Int
        get() = prices.values.count { entry ->
            val raw = entry.suffix?.trim().orEmpty()
            raw.isNotEmpty() && raw.matches(NUMERIC_SUFFIX_REGEX) && !suffixIdLabels.containsKey(raw)
        }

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
        val unmappedNumeric = unmappedNumericSuffixCount
        if (unmappedNumeric > 0) {
            append(", ").append(unmappedNumeric).append(" numeric suffix ID(s) awaiting item-link names")
        }
        if (skippedRows > 0) append(", ").append(skippedRows).append(" skipped row(s)")
        append(").")
        if (serializedPriceDatabaseDetected) {
            append(" The compressed AUCTIONATOR_PRICE_DATABASE is not readable on-device; ")
            append("used AUCTIONATOR_POSTING_HISTORY instead.")
        }
    }

    companion object {
        private val NUMERIC_SUFFIX_REGEX = Regex("""^-?\d+$""")
    }
}

/**
 * Parses `Auctionator.lua` SavedVariables.
 *
 * - `AUCTIONATOR_PRICE_DATABASE` (both plain Lua tables and modern `__dbversion = 8` serialized
 *   CBOR / Deflate / Base64 payloads flagged with `["serialized"] = true`; unrecognized or corrupt
 *   serialized blobs are flagged without throwing and fall back to posting history).
 * - `AUCTIONATOR_POSTING_HISTORY` (plain Lua: item key -> list of `{ price, quantity, time }`).
 * - `AUCTIONATOR_LAST_SCAN_TIME` and `AUCTIONATOR_SAVEDVARS` scan timestamps as fallback
 *   observation times, alongside per-item day-indexed `h`/`l`/`a` scan timestamps (`SCAN_DAY_0`).
 *
 * Prices are copper. Timestamps are epoch seconds in Auctionator and are converted to epoch
 * milliseconds. Malformed rows, `__dbversion`, and non-numeric values are skipped without throwing.
 *
 * Streaming via [parse] over an [InputStream] or [Reader] skips unrelated top-level tables and
 * walks CBOR item maps in-place with minimal heap allocation, keeping 10–30 MB `Auctionator.lua`
 * files fast and low-memory on Android.
 */
object AuctionatorLuaParser {

    const val PRICE_DATABASE_KEY = "AUCTIONATOR_PRICE_DATABASE"
    const val POSTING_HISTORY_KEY = "AUCTIONATOR_POSTING_HISTORY"
    const val SAVEDVARS_KEY = "AUCTIONATOR_SAVEDVARS"
    const val LAST_SCAN_TIME_KEY = "AUCTIONATOR_LAST_SCAN_TIME"

    /** Auctionator's Day-0 reference epoch (`Source/Constants/Main.lua`: `SCAN_DAY_0 = 1577826000`). */
    internal const val SCAN_DAY_0_EPOCH_SECONDS = 1_577_826_000L
    private const val SECONDS_PER_DAY = 86_400L
    private const val MAX_SCAN_DAY_INDEX = 25_000L

    private const val MAX_COPPER = 9_999_999_999L
    private const val MAX_REALM_DEPTH = 3
    private const val LATEST_WINDOW_MS = 24L * 60L * 60L * 1000L
    private const val EPOCH_MS_THRESHOLD = 100_000_000_000.0
    private const val STREAM_BUFFER_CHARS = 16 * 1024
    private const val MAX_SCALAR_STRING_CHARS = 512
    private const val MAX_ITEM_TABLE_DEPTH = 4
    private const val MAX_SERIALIZED_BLOB_BYTES = 30 * 1024 * 1024
    private const val MAX_DECOMPRESSED_BLOB_BYTES = 48 * 1024 * 1024
    private const val MAX_CBOR_DEPTH = 12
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

    fun parse(inputStream: InputStream): AuctionatorParseResult =
        runCatching { parseStreamWithMeta(inputStream).result }
            .getOrElse { AuctionatorParseResult() }

    fun parse(reader: Reader): AuctionatorParseResult =
        runCatching { parseStreamWithMeta(reader).result }
            .getOrElse { AuctionatorParseResult() }

    @Throws(IOException::class)
    internal fun parseStreamWithMeta(inputStream: InputStream): StreamParseOutcome =
        try {
            StreamLuaParser(
                reader = InputStreamReader(inputStream, Charsets.ISO_8859_1),
                decodeUtf8Text = true
            ).parse()
        } catch (io: IOException) {
            throw io
        } catch (_: Throwable) {
            StreamParseOutcome(AuctionatorParseResult(), recognizedAuctionatorKey = false)
        }

    @Throws(IOException::class)
    internal fun parseStreamWithMeta(reader: Reader): StreamParseOutcome =
        try {
            StreamLuaParser(reader = reader, decodeUtf8Text = false).parse()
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
            assignments[LAST_SCAN_TIME_KEY]?.asDoubleOrNull()?.let(::normalizeEpochMs),
            savedVars?.get("TimeOfLastBrowseScan")?.asDoubleOrNull()?.let(::normalizeEpochMs),
            savedVars?.get("TimeOfLastReplicateScan")?.asDoubleOrNull()?.let(::normalizeEpochMs)
        ).maxOrNull()

        val serializedFlag = priceDb?.bool("serialized") == true
        val dbVersion = priceDb?.int("__dbversion")

        val out = linkedMapOf<String, AuctionatorPriceEntry>()
        val suffixIdLabels = linkedMapOf<String, String>()
        var skipped = 0
        var decodedSerializedEntries = 0
        var serializedBlobAttempted = false

        if (priceDb != null) {
            val rootChunks = priceDb.arrayValues()
                .mapNotNull { (it as? LuaValue.Str)?.value?.let(::stringToRawBytes) }
            if (rootChunks.isNotEmpty()) {
                serializedBlobAttempted = true
                decodedSerializedEntries += decodeSerializedChunks(
                    chunks = rootChunks,
                    fallbackMs = lastScanMs,
                    origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                    out = out,
                    suffixIdLabels = suffixIdLabels
                )
            }
            val positionalCount = priceDb.arrayValues().size
            for ((luaKey, value) in priceDb.entries()) {
                if (luaKey is LuaKey.NumKey && luaKey.value <= positionalCount) continue
                val keyText = luaKey.toString().trim()
                if (keyText.isEmpty() || keyText.startsWith("__") || keyText == "serialized") continue
                if (parseItemKey(keyText) != null) continue
                when (value) {
                    is LuaValue.Str -> {
                        if (value.value.isNotEmpty()) serializedBlobAttempted = true
                        decodedSerializedEntries += CborAuctionatorDecoder.decodeAnyInto(
                            rawBytes = stringToRawBytes(value.value),
                            fallbackMs = lastScanMs,
                            origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                            out = out,
                            suffixIdLabels = suffixIdLabels
                        )
                    }
                    is LuaValue.Table -> {
                        val realmChunks = value.arrayValues()
                            .mapNotNull { (it as? LuaValue.Str)?.value?.let(::stringToRawBytes) }
                        if (realmChunks.isNotEmpty()) {
                            serializedBlobAttempted = true
                            decodedSerializedEntries += decodeSerializedChunks(
                                chunks = realmChunks,
                                fallbackMs = lastScanMs,
                                origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                                out = out,
                                suffixIdLabels = suffixIdLabels
                            )
                        }
                    }
                    else -> Unit
                }
            }
            if (!serializedFlag) {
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
        }

        val serializedUnreadable = (serializedFlag || (serializedBlobAttempted && out.isEmpty())) &&
            decodedSerializedEntries == 0
        if (serializedUnreadable) {
            out.clear()
            skipped = 0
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
            serializedPriceDatabaseDetected = serializedUnreadable,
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
        val (dayCopper, dayObservedMs) = extractDayTableStats(table)
        val copper = PRICE_FIELDS.firstNotNullOfOrNull { field ->
            table.get(field)?.asDoubleOrNull()?.let(::toCopper)
        } ?: dayCopper ?: return null
        val observed = TIME_FIELDS.firstNotNullOfOrNull { field ->
            table.get(field)?.asDoubleOrNull()?.let(::normalizeEpochMs)
        } ?: dayObservedMs ?: fallbackMs
        return PricePoint(copper, observed)
    }

    /**
     * Extracts the latest day-indexed price (preferring `l` lowest over `h` highest) and the most
     * recent Auctionator scan day (`SCAN_DAY_0 + day * 86400`) from modern v7/v8 `{ m, h, l, a }`
     * item rows.
     */
    private fun extractDayTableStats(table: LuaValue.Table): Pair<Long?, Long?> {
        var maxDay = -1L
        var maxLowDay = -1L
        var maxLowCopper: Long? = null
        var maxHighDay = -1L
        var maxHighCopper: Long? = null

        fun scanDaySubtable(fieldName: String, isLow: Boolean, isHigh: Boolean) {
            val sub = table.get(fieldName) as? LuaValue.Table ?: return
            for ((k, v) in sub.entries()) {
                val day = when (k) {
                    is LuaKey.NumKey -> k.value
                    is LuaKey.StrKey -> k.value.trim().toLongOrNull()
                } ?: continue
                if (day !in 0L..MAX_SCAN_DAY_INDEX) continue
                if (day > maxDay) maxDay = day
                val copper = v.asDoubleOrNull()?.let(::toCopper) ?: continue
                if (isLow && day >= maxLowDay) {
                    maxLowDay = day
                    maxLowCopper = copper
                }
                if (isHigh && day >= maxHighDay) {
                    maxHighDay = day
                    maxHighCopper = copper
                }
            }
        }

        scanDaySubtable("l", isLow = true, isHigh = false)
        scanDaySubtable("h", isLow = false, isHigh = true)
        scanDaySubtable("a", isLow = false, isHigh = false)

        val dayEpochMs = if (maxDay >= 0L) dayIndexToEpochMs(maxDay) else null
        return (maxLowCopper ?: maxHighCopper) to dayEpochMs
    }

    private fun dayIndexToEpochMs(day: Long): Long? =
        if (day in 0L..MAX_SCAN_DAY_INDEX) {
            (SCAN_DAY_0_EPOCH_SECONDS + day * SECONDS_PER_DAY) * 1000L
        } else {
            null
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

    private fun stringToRawBytes(text: String): ByteArray {
        val out = ByteArrayOutputStream(text.length)
        for (ch in text) {
            val code = ch.code
            if (code <= 0xFF) {
                out.write(code)
            } else {
                out.write(ch.toString().toByteArray(Charsets.UTF_8))
            }
        }
        return out.toByteArray()
    }

    private fun decodeSerializedChunks(
        chunks: List<ByteArray>,
        fallbackMs: Long?,
        origin: String,
        out: MutableMap<String, AuctionatorPriceEntry>,
        suffixIdLabels: MutableMap<String, String>
    ): Int {
        if (chunks.isEmpty()) return 0
        if (chunks.size == 1) {
            return CborAuctionatorDecoder.decodeAnyInto(chunks[0], fallbackMs, origin, out, suffixIdLabels)
        }
        var totalSize = 0
        for (chunk in chunks) {
            totalSize += chunk.size
            if (totalSize > MAX_SERIALIZED_BLOB_BYTES) break
        }
        if (totalSize <= MAX_SERIALIZED_BLOB_BYTES) {
            val combined = ByteArray(totalSize)
            var offset = 0
            for (chunk in chunks) {
                System.arraycopy(chunk, 0, combined, offset, chunk.size)
                offset += chunk.size
            }
            val decoded = CborAuctionatorDecoder.decodeAnyInto(combined, fallbackMs, origin, out, suffixIdLabels)
            if (decoded > 0) return decoded
        }
        var sum = 0
        for (chunk in chunks) {
            sum += CborAuctionatorDecoder.decodeAnyInto(chunk, fallbackMs, origin, out, suffixIdLabels)
        }
        return sum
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
     * Single-pass buffered Lua scanner that extracts Auctionator price tables (both plain Lua and
     * serialized CBOR/compressed blobs) and scan timestamps while skipping unrelated top-level
     * assignments with bounded heap usage.
     */
    private class StreamLuaParser(
        private val reader: Reader,
        private val decodeUtf8Text: Boolean
    ) {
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
        private val rootSerializedChunks = mutableListOf<ByteArray>()
        private val realmSerializedBlobs = mutableListOf<ByteArray>()
        private var serializedBytesBuffered = 0
        private var serializedBlobAttempted = false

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
                            rootSerializedChunks.clear()
                            realmSerializedBlobs.clear()
                            serializedBytesBuffered = 0
                            serializedBlobAttempted = false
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
                                val ts = streamSavedVarsScanTime()
                                if (ts != null && (lastScanMs == null || ts > lastScanMs!!)) {
                                    lastScanMs = ts
                                }
                            } else {
                                skipValueEnsuringProgress()
                            }
                        }
                        LAST_SCAN_TIME_KEY -> {
                            val ts = readScalarValue().asDoubleOrNull()?.let(::normalizeEpochMs)
                            if (ts != null && (lastScanMs == null || ts > lastScanMs!!)) {
                                lastScanMs = ts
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

            var decodedSerializedCount = 0
            if (rootSerializedChunks.isNotEmpty()) {
                decodedSerializedCount += decodeSerializedChunks(
                    chunks = rootSerializedChunks,
                    fallbackMs = lastScanMs,
                    origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                    out = priceDbEntries,
                    suffixIdLabels = suffixIdLabels
                )
                rootSerializedChunks.clear()
            }
            if (realmSerializedBlobs.isNotEmpty()) {
                for (blob in realmSerializedBlobs) {
                    decodedSerializedCount += CborAuctionatorDecoder.decodeAnyInto(
                        rawBytes = blob,
                        fallbackMs = lastScanMs,
                        origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE,
                        out = priceDbEntries,
                        suffixIdLabels = suffixIdLabels
                    )
                }
                realmSerializedBlobs.clear()
            }

            val serializedUnreadable = (serialized || (serializedBlobAttempted && priceDbEntries.isEmpty())) &&
                decodedSerializedCount == 0
            if (serializedUnreadable) {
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
                    serializedPriceDatabaseDetected = serializedUnreadable,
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
            val nestedPositionalChunks = if (!isPriceDbRoot && depth == 1 && origin == AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE) {
                mutableListOf<ByteArray>()
            } else {
                null
            }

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
                    if (isPriceDbRoot && isStringStart(peek())) {
                        serializedBlobAttempted = true
                        readSerializedBlobBytes()?.let { if (it.isNotEmpty()) rootSerializedChunks += it }
                    } else if (nestedPositionalChunks != null && isStringStart(peek())) {
                        serializedBlobAttempted = true
                        readSerializedBlobBytes()?.let { if (it.isNotEmpty()) nestedPositionalChunks += it }
                    } else {
                        skipValueEnsuringProgress()
                    }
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
                    }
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
                    if (isPriceDbRoot && isStringStart(peek())) {
                        serializedBlobAttempted = true
                        readSerializedBlobBytes()?.let { if (it.isNotEmpty()) realmSerializedBlobs += it }
                    } else if (!isPriceDbRoot && trimmedKey == "id") {
                        legacyIdStr = readScalarValue().asStringOrNull()
                        localSkipped++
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
                        localSkipped++
                    } else {
                        skipValueEnsuringProgress()
                        localSkipped++
                    }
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

            if (nestedPositionalChunks != null && nestedPositionalChunks.isNotEmpty()) {
                if (nestedPositionalChunks.size == 1) {
                    realmSerializedBlobs += nestedPositionalChunks[0]
                } else {
                    val total = nestedPositionalChunks.sumOf { it.size }
                    if (total <= MAX_SERIALIZED_BLOB_BYTES) {
                        val combined = ByteArray(total)
                        var offset = 0
                        for (chunk in nestedPositionalChunks) {
                            System.arraycopy(chunk, 0, combined, offset, chunk.size)
                            offset += chunk.size
                        }
                        realmSerializedBlobs += combined
                    }
                }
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

        private fun isStringStart(c: Int): Boolean =
            c == '"'.code || c == '\''.code ||
                (c == '['.code && (peek2() == '['.code || peek2() == '='.code))

        /**
         * Reads a potentially multi-MB serialized Lua string into raw bytes (`0x00..0xFF`) up to
         * the remaining file-wide [MAX_SERIALIZED_BLOB_BYTES] budget; if exceeded, drains the rest
         * of the string without allocating and returns `null`.
         */
        private fun readSerializedBlobBytes(): ByteArray? {
            val remainingBudget = MAX_SERIALIZED_BLOB_BYTES - serializedBytesBuffered
            if (remainingBudget <= 0) {
                skipValueEnsuringProgress()
                return null
            }
            val c = peek()
            return when {
                c == '"'.code || c == '\''.code -> readRawBytesQuotedString(remainingBudget)
                c == '['.code && (peek2() == '['.code || peek2() == '='.code) ->
                    readRawBytesBracketOrLongString(remainingBudget)
                else -> {
                    skipValueEnsuringProgress()
                    null
                }
            }
        }

        private fun readRawBytesQuotedString(maxBytes: Int): ByteArray? {
            val quote = next()
            if (quote < 0) return null
            val out = ByteArrayOutputStream(256)
            var overflowed = false
            fun emitByte(b: Int) {
                if (overflowed) return
                if (out.size() >= maxBytes) {
                    overflowed = true
                    out.reset()
                    return
                }
                out.write(b and 0xFF)
            }
            while (true) {
                val c = next()
                if (c < 0 || c == quote) break
                if (c == '\\'.code) {
                    val esc = next()
                    if (esc < 0) break
                    when (esc) {
                        'n'.code -> emitByte(0x0A)
                        'r'.code -> emitByte(0x0D)
                        't'.code -> emitByte(0x09)
                        'a'.code -> emitByte(0x07)
                        'b'.code -> emitByte(0x08)
                        'f'.code -> emitByte(0x0C)
                        'v'.code -> emitByte(0x0B)
                        'z'.code -> {
                            while (peek() >= 0 && peek().toChar().isWhitespace()) next()
                        }
                        'x'.code -> {
                            val h1 = hexValue(peek())
                            if (h1 >= 0) {
                                next()
                                val h2 = hexValue(peek())
                                if (h2 >= 0) {
                                    next()
                                    emitByte((h1 shl 4) or h2)
                                } else {
                                    emitByte(h1)
                                }
                            } else {
                                emitByte('x'.code)
                            }
                        }
                        '\\'.code, '"'.code, '\''.code, '\n'.code, '\r'.code -> emitByte(esc)
                        in '0'.code..'9'.code -> {
                            var num = esc - '0'.code
                            var digits = 1
                            while (digits < 3 && peek() in '0'.code..'9'.code) {
                                num = num * 10 + (next() - '0'.code)
                                digits++
                            }
                            emitByte(num)
                        }
                        else -> emitByte(esc)
                    }
                } else if (c <= 0xFF) {
                    emitByte(c)
                } else if (!overflowed) {
                    val utf8 = c.toChar().toString().toByteArray(Charsets.UTF_8)
                    for (b in utf8) emitByte(b.toInt())
                }
            }
            if (overflowed) {
                serializedBytesBuffered = MAX_SERIALIZED_BLOB_BYTES
                return null
            }
            val bytes = out.toByteArray()
            serializedBytesBuffered += bytes.size
            return bytes
        }

        private fun readRawBytesBracketOrLongString(maxBytes: Int): ByteArray? {
            if (peek() != '['.code) return null
            next() // '['
            var level = 0
            while (peek() == '='.code) {
                next()
                level++
            }
            if (peek() != '['.code) return null
            next() // second '['
            if (peek() == '\r'.code) next()
            if (peek() == '\n'.code) next()
            val out = ByteArrayOutputStream(256)
            var overflowed = false
            fun emitChar(ch: Int) {
                if (overflowed) return
                if (ch <= 0xFF) {
                    if (out.size() >= maxBytes) {
                        overflowed = true
                        out.reset()
                        return
                    }
                    out.write(ch)
                } else {
                    val utf8 = ch.toChar().toString().toByteArray(Charsets.UTF_8)
                    if (out.size() + utf8.size > maxBytes) {
                        overflowed = true
                        out.reset()
                        return
                    }
                    out.write(utf8)
                }
            }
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
                    emitChar(']'.code)
                    repeat(eq) { emitChar('='.code) }
                } else {
                    emitChar(c)
                    c = next()
                }
            }
            if (overflowed) {
                serializedBytesBuffered = MAX_SERIALIZED_BLOB_BYTES
                return null
            }
            val bytes = out.toByteArray()
            serializedBytesBuffered += bytes.size
            return bytes
        }

        private fun readBoundedQuotedString(maxChars: Int): String {
            val quote = next()
            if (quote < 0) return ""
            if (decodeUtf8Text) {
                val maxBytes = maxChars * 4
                val out = ByteArrayOutputStream(64)
                while (true) {
                    val c = next()
                    if (c < 0 || c == quote) break
                    if (c == '\\'.code) {
                        val esc = next()
                        if (esc < 0) break
                        val byteVal: Int? = when (esc) {
                            'n'.code -> 0x0A
                            'r'.code -> 0x0D
                            't'.code -> 0x09
                            'a'.code -> 0x07
                            'b'.code -> 0x08
                            'f'.code -> 0x0C
                            'v'.code -> 0x0B
                            'z'.code -> {
                                while (peek() >= 0 && peek().toChar().isWhitespace()) next()
                                null
                            }
                            'x'.code -> {
                                val h1 = hexValue(peek())
                                if (h1 >= 0) {
                                    next()
                                    val h2 = hexValue(peek())
                                    if (h2 >= 0) {
                                        next()
                                        (h1 shl 4) or h2
                                    } else {
                                        h1
                                    }
                                } else {
                                    'x'.code
                                }
                            }
                            '\\'.code, '"'.code, '\''.code, '\n'.code, '\r'.code -> esc
                            in '0'.code..'9'.code -> {
                                var num = esc - '0'.code
                                var digits = 1
                                while (digits < 3 && peek() in '0'.code..'9'.code) {
                                    num = num * 10 + (next() - '0'.code)
                                    digits++
                                }
                                num and 0xFF
                            }
                            else -> esc and 0xFF
                        }
                        if (byteVal != null && out.size() < maxBytes) out.write(byteVal)
                    } else if (out.size() < maxBytes) {
                        out.write(c and 0xFF)
                    }
                }
                val text = String(out.toByteArray(), Charsets.UTF_8)
                return if (text.length <= maxChars) text else text.substring(0, maxChars)
            }
            val sb = StringBuilder()
            while (true) {
                val c = next()
                if (c < 0 || c == quote) break
                if (c == '\\'.code) {
                    val esc = next()
                    if (esc < 0) break
                    val decoded: Char? = when (esc) {
                        'n'.code -> '\n'
                        'r'.code -> '\r'
                        't'.code -> '\t'
                        'a'.code -> '\u0007'
                        'b'.code -> '\b'
                        'f'.code -> '\u000C'
                        'v'.code -> '\u000B'
                        'z'.code -> {
                            while (peek() >= 0 && peek().toChar().isWhitespace()) next()
                            null
                        }
                        'x'.code -> {
                            val h1 = hexValue(peek())
                            if (h1 >= 0) {
                                next()
                                val h2 = hexValue(peek())
                                if (h2 >= 0) {
                                    next()
                                    ((h1 shl 4) or h2).toChar()
                                } else {
                                    h1.toChar()
                                }
                            } else {
                                'x'
                            }
                        }
                        '\\'.code, '"'.code, '\''.code, '\n'.code, '\r'.code -> esc.toChar()
                        in '0'.code..'9'.code -> {
                            var num = esc - '0'.code
                            var digits = 1
                            while (digits < 3 && peek() in '0'.code..'9'.code) {
                                num = num * 10 + (next() - '0'.code)
                                digits++
                            }
                            (num and 0xFF).toChar()
                        }
                        else -> esc.toChar()
                    }
                    if (decoded != null && sb.length < maxChars) sb.append(decoded)
                } else if (sb.length < maxChars) {
                    sb.append(c.toChar())
                }
            }
            return sb.toString()
        }

        private fun hexValue(c: Int): Int = when (c) {
            in '0'.code..'9'.code -> c - '0'.code
            in 'a'.code..'f'.code -> 10 + (c - 'a'.code)
            in 'A'.code..'F'.code -> 10 + (c - 'A'.code)
            else -> -1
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

    /**
     * Self-contained, bounded RFC 8949 CBOR reader (with optional Zlib/Deflate and Base64
     * unwrapping) for modern Auctionator `__dbversion = 8` serialized `AUCTIONATOR_PRICE_DATABASE`
     * blobs. Walks item maps in-place so multi-MB databases decode without intermediate per-item
     * map allocations.
     */
    private object CborAuctionatorDecoder {
        private const val MAX_NESTED_BLOB_DEPTH = 2
        private const val MAX_CBOR_TEXT_BYTES = 1024 * 1024

        fun decodeAnyInto(
            rawBytes: ByteArray,
            fallbackMs: Long?,
            origin: String,
            out: MutableMap<String, AuctionatorPriceEntry>,
            suffixIdLabels: MutableMap<String, String>,
            nestedBlobDepth: Int = 0
        ): Int {
            if (rawBytes.isEmpty() || nestedBlobDepth > MAX_NESTED_BLOB_DEPTH) return 0

            // 1. Raw CBOR directly (C_EncodingUtil.SerializeCBOR / LibCBOR).
            if (looksLikeCborContainer(rawBytes)) {
                val count = decodeCborInto(rawBytes, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                if (count > 0) return count
            }

            // 2. Zlib-wrapped or raw-Deflate compressed CBOR.
            tryInflate(rawBytes, nowrap = false)?.let { inflated ->
                if (looksLikeCborContainer(inflated)) {
                    val count = decodeCborInto(inflated, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                    if (count > 0) return count
                }
            }
            tryInflate(rawBytes, nowrap = true)?.let { inflated ->
                if (looksLikeCborContainer(inflated)) {
                    val count = decodeCborInto(inflated, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                    if (count > 0) return count
                }
            }

            // 3. Base64-encoded CBOR (or Base64 + Zlib/Deflate + CBOR).
            tryDecodeBase64(rawBytes)?.let { decoded ->
                if (looksLikeCborContainer(decoded)) {
                    val count = decodeCborInto(decoded, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                    if (count > 0) return count
                }
                tryInflate(decoded, nowrap = false)?.let { inflated ->
                    if (looksLikeCborContainer(inflated)) {
                        val count = decodeCborInto(inflated, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                        if (count > 0) return count
                    }
                }
                tryInflate(decoded, nowrap = true)?.let { inflated ->
                    if (looksLikeCborContainer(inflated)) {
                        val count = decodeCborInto(inflated, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                        if (count > 0) return count
                    }
                }
            }

            // 4. UTF-8 re-encoded Latin-1 CBOR (e.g. 0xA4 '¤' saved as 0xC2 0xA4).
            tryUnwrapUtf8Latin1(rawBytes)?.let { latin1 ->
                if (looksLikeCborContainer(latin1)) {
                    val count = decodeCborInto(latin1, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                    if (count > 0) return count
                }
            }

            return 0
        }

        private fun tryUnwrapUtf8Latin1(input: ByteArray): ByteArray? {
            if (input.size < 2) return null
            var hasMultiByte = false
            val out = ByteArrayOutputStream(input.size)
            var i = 0
            while (i < input.size) {
                val b0 = input[i].toInt() and 0xFF
                if (b0 < 0x80) {
                    out.write(b0)
                    i++
                } else if ((b0 == 0xC2 || b0 == 0xC3) && i + 1 < input.size) {
                    val b1 = input[i + 1].toInt() and 0xFF
                    if ((b1 and 0xC0) != 0x80) return null
                    val cp = ((b0 and 0x1F) shl 6) or (b1 and 0x3F)
                    out.write(cp)
                    hasMultiByte = true
                    i += 2
                } else {
                    return null
                }
            }
            return if (hasMultiByte) out.toByteArray() else null
        }

        private fun looksLikeCborContainer(bytes: ByteArray): Boolean {
            if (bytes.isEmpty()) return false
            val major = (bytes[0].toInt() and 0xFF) ushr 5
            return major == 5 || major == 4 || major == 6
        }

        private fun decodeCborInto(
            bytes: ByteArray,
            fallbackMs: Long?,
            origin: String,
            out: MutableMap<String, AuctionatorPriceEntry>,
            suffixIdLabels: MutableMap<String, String>,
            nestedBlobDepth: Int
        ): Int {
            return runCatching {
                val cursor = CborCursor(bytes, fallbackMs, origin, out, suffixIdLabels, nestedBlobDepth)
                cursor.readRoot()
            }.getOrDefault(0)
        }

        private fun tryInflate(input: ByteArray, nowrap: Boolean): ByteArray? {
            if (input.size < 2) return null
            if (!nowrap) {
                val cmf = input[0].toInt() and 0xFF
                val flg = input[1].toInt() and 0xFF
                if ((cmf and 0x0F) != 8 || ((cmf shl 8) + flg) % 31 != 0) return null
            }
            val inflater = Inflater(nowrap)
            return try {
                inflater.setInput(input)
                val out = ByteArrayOutputStream(minOf(input.size * 2, 64 * 1024))
                val chunk = ByteArray(8 * 1024)
                while (!inflater.finished()) {
                    val n = inflater.inflate(chunk)
                    if (n > 0) {
                        if (out.size() + n > MAX_DECOMPRESSED_BLOB_BYTES) return null
                        out.write(chunk, 0, n)
                    } else if (inflater.needsInput() || inflater.needsDictionary()) {
                        break
                    } else {
                        break
                    }
                }
                val result = out.toByteArray()
                result.takeIf { it.isNotEmpty() }
            } catch (_: Throwable) {
                null
            } finally {
                inflater.end()
            }
        }

        private fun tryDecodeBase64(input: ByteArray): ByteArray? {
            if (input.size < 4) return null
            val out = ByteArrayOutputStream((input.size * 3) / 4)
            var accum = 0
            var bits = 0
            var seenPadding = false
            for (raw in input) {
                val b = raw.toInt() and 0xFF
                if (b == ' '.code || b == '\n'.code || b == '\r'.code || b == '\t'.code) continue
                if (b == '='.code) {
                    seenPadding = true
                    continue
                }
                if (seenPadding) return null
                val v = when (b) {
                    in 'A'.code..'Z'.code -> b - 'A'.code
                    in 'a'.code..'z'.code -> 26 + (b - 'a'.code)
                    in '0'.code..'9'.code -> 52 + (b - '0'.code)
                    '+'.code, '-'.code -> 62
                    '/'.code, '_'.code -> 63
                    else -> return null
                }
                accum = (accum shl 6) or v
                bits += 6
                if (bits >= 8) {
                    bits -= 8
                    out.write((accum ushr bits) and 0xFF)
                }
            }
            val decoded = out.toByteArray()
            return decoded.takeIf { it.isNotEmpty() }
        }

        private class CborCursor(
            private val bytes: ByteArray,
            private val fallbackMs: Long?,
            private val origin: String,
            private val out: MutableMap<String, AuctionatorPriceEntry>,
            private val suffixIdLabels: MutableMap<String, String>,
            private val nestedBlobDepth: Int
        ) {
            private var pos = 0
            private var decodedEntries = 0

            fun readRoot(): Int {
                skipTags()
                if (pos >= bytes.size) return 0
                val major = peekMajor()
                when (major) {
                    5 -> readContainerMap(depth = 0, parentKey = null)
                    4 -> {
                        val count = readHeaderCount(expectedMajor = 4)
                        var idx = 0L
                        while (hasMoreItems(count, idx)) {
                            skipTags()
                            if (pos < bytes.size && peekMajor() == 5) {
                                readContainerMap(depth = 0, parentKey = null)
                            } else {
                                skipValue(depth = 0)
                            }
                            idx++
                        }
                    }
                    else -> return 0
                }
                return decodedEntries
            }

            private fun readContainerMap(depth: Int, parentKey: String?) {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return
                val count = readHeaderCount(expectedMajor = 5)
                var legacyIdStr: String? = null
                var bestPriceRank = Int.MAX_VALUE
                var bestPriceCopper: Long? = null
                var bestTimeRank = Int.MAX_VALUE
                var bestTimeMs: Long? = null
                var maxDay = -1L
                var maxLowDay = -1L
                var maxLowCopper: Long? = null
                var maxHighDay = -1L
                var maxHighCopper: Long? = null

                var idx = 0L
                while (hasMoreItems(count, idx)) {
                    val rawKey = readKeyString(depth)
                    if (rawKey == null) {
                        skipValue(depth + 1)
                        idx++
                        continue
                    }
                    val trimmedKey = rawKey.trim()
                    if (trimmedKey.isEmpty() || trimmedKey.startsWith("__") || trimmedKey == "serialized") {
                        skipValue(depth + 1)
                        idx++
                        continue
                    }

                    val parsedKey = parseItemKey(trimmedKey)
                    if (parsedKey != null) {
                        val point = readPricePoint(depth + 1)
                        if (point != null) {
                            store(out, parsedKey, point, origin, suffixIdLabels)
                            decodedEntries++
                        }
                        idx++
                        continue
                    }

                    skipTags()
                    val valMajor = if (pos < bytes.size) peekMajor() else -1
                    if (depth > 0 && trimmedKey == "id" && (valMajor == 2 || valMajor == 3)) {
                        legacyIdStr = readTextString(depth + 1)
                    } else if (depth > 0 && (trimmedKey == "l" || trimmedKey == "h" || trimmedKey == "a") && valMajor == 5) {
                        val dayScan = readDayMap(depth + 1)
                        if (dayScan.maxDay > maxDay) maxDay = dayScan.maxDay
                        if (trimmedKey == "l" && dayScan.latestCopper != null && dayScan.latestPriceDay >= maxLowDay) {
                            maxLowDay = dayScan.latestPriceDay
                            maxLowCopper = dayScan.latestCopper
                        }
                        if (trimmedKey == "h" && dayScan.latestCopper != null && dayScan.latestPriceDay >= maxHighDay) {
                            maxHighDay = dayScan.latestPriceDay
                            maxHighCopper = dayScan.latestCopper
                        }
                    } else if (valMajor == 5 && depth < MAX_REALM_DEPTH) {
                        readContainerMap(depth = depth + 1, parentKey = trimmedKey)
                    } else if ((valMajor == 2 || valMajor == 3) && depth == 0) {
                        val nestedBytes = readRawBytes(depth + 1)
                        if (nestedBytes != null && nestedBytes.isNotEmpty()) {
                            decodedEntries += decodeAnyInto(
                                rawBytes = nestedBytes,
                                fallbackMs = fallbackMs,
                                origin = origin,
                                out = out,
                                suffixIdLabels = suffixIdLabels,
                                nestedBlobDepth = nestedBlobDepth + 1
                            )
                        }
                    } else if (depth > 0) {
                        val priceRank = PRICE_FIELDS.indexOf(trimmedKey)
                        val timeRank = if (priceRank < 0) TIME_FIELDS.indexOf(trimmedKey) else -1
                        when {
                            priceRank >= 0 -> {
                                val copper = readNumberOrNull(depth + 1)?.let(::toCopper)
                                if (copper != null && priceRank < bestPriceRank) {
                                    bestPriceRank = priceRank
                                    bestPriceCopper = copper
                                }
                            }
                            timeRank >= 0 -> {
                                val ts = readNumberOrNull(depth + 1)?.let(::normalizeEpochMs)
                                if (ts != null && timeRank < bestTimeRank) {
                                    bestTimeRank = timeRank
                                    bestTimeMs = ts
                                }
                            }
                            else -> skipValue(depth + 1)
                        }
                    } else {
                        skipValue(depth + 1)
                    }
                    idx++
                }

                if (depth > 0 && legacyIdStr != null) {
                    val legacyKey = parseLegacyIdKey(legacyIdStr, parentItemName = parentKey)
                    val resolvedCopper = bestPriceCopper ?: maxLowCopper ?: maxHighCopper
                    val resolvedTime = bestTimeMs
                        ?: (if (maxDay >= 0L) dayIndexToEpochMs(maxDay) else null)
                        ?: fallbackMs
                    if (legacyKey != null && resolvedCopper != null) {
                        store(out, legacyKey, PricePoint(resolvedCopper, resolvedTime), origin, suffixIdLabels)
                        decodedEntries++
                    }
                }
            }

            private fun readPricePoint(depth: Int): PricePoint? {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return null
                skipTags()
                if (pos >= bytes.size) return null
                return when (peekMajor()) {
                    0, 1, 7 -> readNumberOrNull(depth)?.let(::toCopper)?.let { PricePoint(it, fallbackMs) }
                    2, 3 -> readTextString(depth)?.trim()?.toDoubleOrNull()?.let(::toCopper)?.let { PricePoint(it, fallbackMs) }
                    4 -> readPostingArrayPrice(depth)
                    5 -> readItemMapPrice(depth)
                    else -> {
                        skipValue(depth)
                        null
                    }
                }
            }

            private fun readPostingArrayPrice(depth: Int): PricePoint? {
                val count = readHeaderCount(expectedMajor = 4)
                val points = mutableListOf<PricePoint>()
                var idx = 0L
                while (hasMoreItems(count, idx)) {
                    skipTags()
                    if (pos < bytes.size && peekMajor() == 5) {
                        readItemMapPrice(depth + 1)?.let { points += it }
                    } else {
                        skipValue(depth + 1)
                    }
                    idx++
                }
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

            private fun readItemMapPrice(depth: Int): PricePoint? {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return null
                val count = readHeaderCount(expectedMajor = 5)
                var bestPriceRank = Int.MAX_VALUE
                var bestPriceCopper: Long? = null
                var bestTimeRank = Int.MAX_VALUE
                var bestTimeMs: Long? = null
                var maxDay = -1L
                var maxLowDay = -1L
                var maxLowCopper: Long? = null
                var maxHighDay = -1L
                var maxHighCopper: Long? = null

                var idx = 0L
                while (hasMoreItems(count, idx)) {
                    val key = readKeyString(depth + 1)?.trim()
                    if (key == null) {
                        skipValue(depth + 1)
                        idx++
                        continue
                    }
                    skipTags()
                    val valMajor = if (pos < bytes.size) peekMajor() else -1
                    if ((key == "l" || key == "h" || key == "a") && valMajor == 5) {
                        val dayScan = readDayMap(depth + 1)
                        if (dayScan.maxDay > maxDay) maxDay = dayScan.maxDay
                        if (key == "l" && dayScan.latestCopper != null && dayScan.latestPriceDay >= maxLowDay) {
                            maxLowDay = dayScan.latestPriceDay
                            maxLowCopper = dayScan.latestCopper
                        }
                        if (key == "h" && dayScan.latestCopper != null && dayScan.latestPriceDay >= maxHighDay) {
                            maxHighDay = dayScan.latestPriceDay
                            maxHighCopper = dayScan.latestCopper
                        }
                    } else {
                        val priceRank = PRICE_FIELDS.indexOf(key)
                        val timeRank = if (priceRank < 0) TIME_FIELDS.indexOf(key) else -1
                        when {
                            priceRank >= 0 -> {
                                val copper = readNumberOrNull(depth + 1)?.let(::toCopper)
                                if (copper != null && priceRank < bestPriceRank) {
                                    bestPriceRank = priceRank
                                    bestPriceCopper = copper
                                }
                            }
                            timeRank >= 0 -> {
                                val ts = readNumberOrNull(depth + 1)?.let(::normalizeEpochMs)
                                if (ts != null && timeRank < bestTimeRank) {
                                    bestTimeRank = timeRank
                                    bestTimeMs = ts
                                }
                            }
                            else -> skipValue(depth + 1)
                        }
                    }
                    idx++
                }

                val copper = bestPriceCopper ?: maxLowCopper ?: maxHighCopper ?: return null
                val observed = bestTimeMs
                    ?: (if (maxDay >= 0L) dayIndexToEpochMs(maxDay) else null)
                    ?: fallbackMs
                return PricePoint(copper, observed)
            }

            private class DayScanResult(
                val maxDay: Long,
                val latestPriceDay: Long,
                val latestCopper: Long?
            )

            private fun readDayMap(depth: Int): DayScanResult {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return DayScanResult(-1L, -1L, null)
                val count = readHeaderCount(expectedMajor = 5)
                var maxDay = -1L
                var latestPriceDay = -1L
                var latestCopper: Long? = null
                var idx = 0L
                while (hasMoreItems(count, idx)) {
                    val day = readKeyLong(depth + 1)
                    val valueNum = readNumberOrNull(depth + 1)
                    if (day != null && day in 0L..MAX_SCAN_DAY_INDEX) {
                        if (day > maxDay) maxDay = day
                        val copper = valueNum?.let(::toCopper)
                        if (copper != null && day >= latestPriceDay) {
                            latestPriceDay = day
                            latestCopper = copper
                        }
                    }
                    idx++
                }
                return DayScanResult(maxDay, latestPriceDay, latestCopper)
            }

            private fun skipTags() {
                var guard = 0
                while (pos < bytes.size && peekMajor() == 6 && guard < 8) {
                    val addl = nextByte() and 0x1F
                    readUnsignedArg(addl)
                    guard++
                }
            }

            private fun peekMajor(): Int = (bytes[pos].toInt() and 0xFF) ushr 5

            private fun nextByte(): Int {
                if (pos >= bytes.size) throw IllegalStateException("Unexpected EOF in CBOR")
                return bytes[pos++].toInt() and 0xFF
            }

            private fun readHeaderCount(expectedMajor: Int): Long {
                val b = nextByte()
                val major = b ushr 5
                if (major != expectedMajor) throw IllegalStateException("Unexpected CBOR major $major")
                val addl = b and 0x1F
                return if (addl == 31) -1L else readUnsignedArg(addl)
            }

            private fun hasMoreItems(count: Long, index: Long): Boolean {
                if (pos >= bytes.size) return false
                if (count < 0L) {
                    if ((bytes[pos].toInt() and 0xFF) == 0xFF) {
                        pos++
                        return false
                    }
                    return true
                }
                return index < count
            }

            private fun readUnsignedArg(addl: Int): Long = when {
                addl < 24 -> addl.toLong()
                addl == 24 -> nextByte().toLong()
                addl == 25 -> ((nextByte().toLong() shl 8) or nextByte().toLong())
                addl == 26 -> {
                    ((nextByte().toLong() shl 24) or
                        (nextByte().toLong() shl 16) or
                        (nextByte().toLong() shl 8) or
                        nextByte().toLong())
                }
                addl == 27 -> {
                    var v = 0L
                    repeat(8) { v = (v shl 8) or nextByte().toLong() }
                    v
                }
                else -> throw IllegalStateException("Invalid CBOR additional info: $addl")
            }

            private fun readKeyString(depth: Int): String? {
                skipTags()
                if (pos >= bytes.size) return null
                return when (peekMajor()) {
                    2, 3 -> readTextString(depth)
                    0 -> {
                        val addl = nextByte() and 0x1F
                        readUnsignedArg(addl).toString()
                    }
                    1 -> {
                        val addl = nextByte() and 0x1F
                        (-1L - readUnsignedArg(addl)).toString()
                    }
                    else -> {
                        skipValue(depth)
                        null
                    }
                }
            }

            private fun readKeyLong(depth: Int): Long? {
                skipTags()
                if (pos >= bytes.size) return null
                return when (peekMajor()) {
                    0 -> readUnsignedArg(nextByte() and 0x1F)
                    1 -> -1L - readUnsignedArg(nextByte() and 0x1F)
                    2, 3 -> readTextString(depth)?.trim()?.toLongOrNull()
                    7 -> readNumberOrNull(depth)?.takeIf { it.isFinite() }?.toLong()
                    else -> {
                        skipValue(depth)
                        null
                    }
                }
            }

            private fun readNumberOrNull(depth: Int): Double? {
                skipTags()
                if (pos >= bytes.size) return null
                return when (peekMajor()) {
                    0 -> readUnsignedArg(nextByte() and 0x1F).toDouble()
                    1 -> (-1L - readUnsignedArg(nextByte() and 0x1F)).toDouble()
                    2, 3 -> readTextString(depth)?.trim()?.toDoubleOrNull()
                    7 -> {
                        val addl = nextByte() and 0x1F
                        when (addl) {
                            25 -> halfToDouble(readUnsignedArg(25).toInt())
                            26 -> java.lang.Float.intBitsToFloat(readUnsignedArg(26).toInt()).toDouble()
                            27 -> java.lang.Double.longBitsToDouble(readUnsignedArg(27))
                            24 -> {
                                nextByte()
                                null
                            }
                            else -> null
                        }
                    }
                    else -> {
                        skipValue(depth)
                        null
                    }
                }
            }

            private fun readRawBytes(depth: Int): ByteArray? {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return null
                val b = nextByte()
                val major = b ushr 5
                if (major != 2 && major != 3) throw IllegalStateException("Expected string major type")
                val addl = b and 0x1F
                if (addl == 31) {
                    val out = ByteArrayOutputStream(64)
                    while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) != 0xFF) {
                        val chunk = readRawBytes(depth + 1) ?: return null
                        if (out.size() + chunk.size > MAX_SERIALIZED_BLOB_BYTES) return null
                        out.write(chunk)
                    }
                    if (pos < bytes.size) pos++ // 0xFF break
                    return out.toByteArray()
                }
                val length = readUnsignedArg(addl)
                if (length < 0L || length > (bytes.size - pos).toLong() || length > MAX_SERIALIZED_BLOB_BYTES) {
                    throw IllegalStateException("Invalid CBOR string length: $length")
                }
                val intLen = length.toInt()
                val slice = bytes.copyOfRange(pos, pos + intLen)
                pos += intLen
                return slice
            }

            private fun readTextString(depth: Int): String? {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) return null
                val b = nextByte()
                val major = b ushr 5
                if (major != 2 && major != 3) throw IllegalStateException("Expected string major type")
                val addl = b and 0x1F
                if (addl == 31) {
                    val out = ByteArrayOutputStream(64)
                    while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) != 0xFF) {
                        val chunk = readRawBytes(depth + 1) ?: return null
                        if (out.size() + chunk.size <= MAX_CBOR_TEXT_BYTES) {
                            out.write(chunk)
                        }
                    }
                    if (pos < bytes.size) pos++ // 0xFF break
                    return String(out.toByteArray(), Charsets.UTF_8)
                }
                val length = readUnsignedArg(addl)
                if (length < 0L || length > (bytes.size - pos).toLong()) {
                    throw IllegalStateException("Invalid CBOR text length: $length")
                }
                val intLen = length.toInt()
                val start = pos
                pos += intLen
                val capped = minOf(intLen, MAX_CBOR_TEXT_BYTES)
                return String(bytes, start, capped, Charsets.UTF_8)
            }

            private fun skipValue(depth: Int) {
                if (depth > MAX_CBOR_DEPTH || pos >= bytes.size) throw IllegalStateException("CBOR depth exceeded")
                val b = nextByte()
                val major = b ushr 5
                val addl = b and 0x1F
                when (major) {
                    0, 1 -> readUnsignedArg(addl)
                    2, 3 -> {
                        if (addl == 31) {
                            while (pos < bytes.size && (bytes[pos].toInt() and 0xFF) != 0xFF) {
                                skipValue(depth + 1)
                            }
                            if (pos < bytes.size) pos++
                        } else {
                            val length = readUnsignedArg(addl)
                            if (length < 0L || length > (bytes.size - pos).toLong()) {
                                throw IllegalStateException("CBOR string out of bounds")
                            }
                            pos += length.toInt()
                        }
                    }
                    4 -> {
                        val count = if (addl == 31) -1L else readUnsignedArg(addl)
                        var idx = 0L
                        while (hasMoreItems(count, idx)) {
                            skipValue(depth + 1)
                            idx++
                        }
                    }
                    5 -> {
                        val count = if (addl == 31) -1L else readUnsignedArg(addl)
                        var idx = 0L
                        while (hasMoreItems(count, idx)) {
                            skipValue(depth + 1)
                            skipValue(depth + 1)
                            idx++
                        }
                    }
                    6 -> {
                        readUnsignedArg(addl)
                        skipValue(depth + 1)
                    }
                    7 -> when (addl) {
                        24 -> nextByte()
                        25 -> readUnsignedArg(25)
                        26 -> readUnsignedArg(26)
                        27 -> readUnsignedArg(27)
                        else -> Unit
                    }
                }
            }

            private fun halfToDouble(half: Int): Double {
                val sign = if ((half and 0x8000) != 0) -1.0 else 1.0
                val exp = (half ushr 10) and 0x1F
                val mant = half and 0x03FF
                return when (exp) {
                    0 -> sign * Math.scalb(mant.toDouble(), -24)
                    31 -> if (mant == 0) sign * Double.POSITIVE_INFINITY else Double.NaN
                    else -> sign * Math.scalb((mant + 1024).toDouble(), exp - 25)
                }
            }
        }
    }
}
