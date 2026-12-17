package com.example.data

import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import java.util.Locale

/**
 * Single cumulative item highlight derived from `Journalator_Statistics.lua`.
 * Never includes `lastSold` or `lastBought` timestamps.
 */
data class JournalatorItemMilestone(
    val itemKey: String,
    val itemId: Int? = null,
    val itemName: String,
    val copperValue: Long = 0L,
    val unitCount: Long = 0L,
    val successes: Long = 0L,
    val failures: Long = 0L
)

/**
 * Device-local cumulative auction ledger milestones parsed from `Journalator_Statistics.lua`.
 * Intentionally excludes `lastSold` / `lastBought` recency logs and compressed `Journalator.lua`
 * archive blobs.
 */
data class JournalatorStatsSnapshot(
    val totalGrossSoldCopper: Long = 0L,
    val totalUnitsSold: Long = 0L,
    val totalSpentCopper: Long = 0L,
    val totalUnitsBought: Long = 0L,
    val distinctTrackedItems: Int = 0,
    val realmBuckets: List<String> = emptyList(),
    val biggestSingleSale: JournalatorItemMilestone? = null,
    val topVolumeStaple: JournalatorItemMilestone? = null,
    val cleanSheetHighlight: JournalatorItemMilestone? = null,
    val syncedAtMs: Long = 0L
) {
    val hasAnyActivity: Boolean
        get() = totalGrossSoldCopper > 0L ||
            totalUnitsSold > 0L ||
            totalSpentCopper > 0L ||
            totalUnitsBought > 0L ||
            biggestSingleSale != null ||
            topVolumeStaple != null ||
            cleanSheetHighlight != null
}

data class JournalatorParsedItemStat(
    val itemKey: String,
    val itemId: Int? = null,
    val rawName: String? = null,
    val totalSoldCopper: Long = 0L,
    val totalSoldCount: Long = 0L,
    val totalBoughtCopper: Long = 0L,
    val totalBoughtCount: Long = 0L,
    val maxSoldCopper: Long = 0L,
    val successes: Long = 0L,
    val failures: Long = 0L
) {
    fun resolveDisplayName(
        verifiedNamesById: Map<Int, String> = emptyMap(),
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): String {
        val id = itemId?.takeIf { it > 0 }
        if (id != null) {
            verifiedNamesById[id]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            ItemDisplayResolver.verifiedEnglishBaseName(itemId = id, marketItems = marketItems)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }
        rawName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return if (id != null) "Item #$id" else itemKey
    }
}

data class JournalatorStatisticsParseResult(
    val items: List<JournalatorParsedItemStat> = emptyList(),
    val realmBuckets: List<String> = emptyList(),
    val totalRealmBucketCount: Int = 0,
    val realmConversion: Map<String, String> = emptyMap(),
    val ignoredArchiveDetected: Boolean = false
) {
    val totalGrossSoldCopper: Long
        get() = items.sumOf { it.totalSoldCopper }

    val totalUnitsSold: Long
        get() = items.sumOf { it.totalSoldCount }

    val totalSpentCopper: Long
        get() = items.sumOf { it.totalBoughtCopper }

    val totalUnitsBought: Long
        get() = items.sumOf { it.totalBoughtCount }

    fun toSnapshot(
        syncedAtMs: Long = 0L,
        verifiedNamesById: Map<Int, String> = emptyMap(),
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): JournalatorStatsSnapshot {
        fun JournalatorParsedItemStat.nameLower(): String =
            resolveDisplayName(verifiedNamesById, marketItems).lowercase(Locale.ROOT)

        val biggestSale = items
            .filter { it.maxSoldCopper > 0L }
            .maxWithOrNull(
                compareBy<JournalatorParsedItemStat> { it.maxSoldCopper }
                    .thenBy { it.totalSoldCopper }
                    .thenBy { it.totalSoldCount }
                    .thenByDescending { it.nameLower() }
            )
            ?.let { stat ->
                JournalatorItemMilestone(
                    itemKey = stat.itemKey,
                    itemId = stat.itemId,
                    itemName = stat.resolveDisplayName(verifiedNamesById, marketItems),
                    copperValue = stat.maxSoldCopper,
                    unitCount = stat.totalSoldCount,
                    successes = stat.successes,
                    failures = stat.failures
                )
            }

        val topStaple = items
            .filter { it.totalSoldCount > 0L || it.successes > 0L }
            .maxWithOrNull(
                compareBy<JournalatorParsedItemStat> { it.totalSoldCount }
                    .thenBy { it.successes }
                    .thenBy { it.totalSoldCopper }
                    .thenByDescending { it.nameLower() }
            )
            ?.let { stat ->
                JournalatorItemMilestone(
                    itemKey = stat.itemKey,
                    itemId = stat.itemId,
                    itemName = stat.resolveDisplayName(verifiedNamesById, marketItems),
                    copperValue = stat.totalSoldCopper,
                    unitCount = stat.totalSoldCount,
                    successes = stat.successes,
                    failures = stat.failures
                )
            }

        val cleanSheet = items
            .filter { it.successes > 0L && it.failures == 0L }
            .maxWithOrNull(
                compareBy<JournalatorParsedItemStat> { it.successes }
                    .thenBy { it.totalSoldCount }
                    .thenBy { it.totalSoldCopper }
                    .thenByDescending { it.nameLower() }
            )
            ?.let { stat ->
                JournalatorItemMilestone(
                    itemKey = stat.itemKey,
                    itemId = stat.itemId,
                    itemName = stat.resolveDisplayName(verifiedNamesById, marketItems),
                    copperValue = stat.totalSoldCopper,
                    unitCount = stat.totalSoldCount,
                    successes = stat.successes,
                    failures = 0L
                )
            }

        return JournalatorStatsSnapshot(
            totalGrossSoldCopper = totalGrossSoldCopper,
            totalUnitsSold = totalUnitsSold,
            totalSpentCopper = totalSpentCopper,
            totalUnitsBought = totalUnitsBought,
            distinctTrackedItems = items.size,
            realmBuckets = realmBuckets,
            biggestSingleSale = biggestSale,
            topVolumeStaple = topStaple,
            cleanSheetHighlight = cleanSheet,
            syncedAtMs = syncedAtMs.coerceAtLeast(0L)
        )
    }
}

/**
 * Pure Kotlin parser for `Journalator_Statistics.lua` (`JOURNALATOR_STATISTICS`).
 *
 * - Extracts cumulative sales/purchase totals (`totalSold`, `totalBought`), single-unit trophy
 *   (`maxSold`), top-volume staple (`totalSold.count` / `successes`), and clean-sheet reliability
 *   (`successes` with `0` `failures`).
 * - Handles realm buckets such as `"PvE"` and `""`, numeric item-ID keys (`"3575"`, `"4234"`),
 *   and empty/optional sub-tables safely.
 * - Intentionally ignores `lastSold` / `lastBought` timestamps and safely ignores compressed or
 *   encoded `JOURNALATOR_ARCHIVE` / `JOURNALATOR_CONFIG` payloads from `Journalator.lua`.
 */
object JournalatorStatisticsLuaParser {

    private val TOP_LEVEL_STATS_REGEX = Regex("""(?m)^\s*(?:local\s+)?JOURNALATOR_STATISTICS\s*=""")
    private val TOP_LEVEL_ARCHIVE_REGEX = Regex(
        """(?m)^\s*(?:local\s+)?(JOURNALATOR_ARCHIVE|JOURNALATOR_CONFIG|JOURNALATOR_LOGS|JOURNALATOR_POSTING_HISTORY)\s*="""
    )
    private val PREFIXED_ITEM_ID_REGEX = Regex("""^(?:i|g):(\d+)$""", RegexOption.IGNORE_CASE)

    internal fun containsStatisticsAssignment(rawLua: String): Boolean =
        TOP_LEVEL_STATS_REGEX.containsMatchIn(rawLua)

    internal fun detectIgnoredArchiveKeys(rawLua: String): Set<String> =
        TOP_LEVEL_ARCHIVE_REGEX.findAll(rawLua)
            .mapNotNull { it.groupValues.getOrNull(1)?.takeIf { k -> k.isNotBlank() } }
            .toSet()

    fun parse(rawLua: String): JournalatorStatisticsParseResult {
        if (rawLua.isBlank()) return JournalatorStatisticsParseResult()
        val archiveKeys = detectIgnoredArchiveKeys(rawLua)
        if (archiveKeys.isNotEmpty() && !containsStatisticsAssignment(rawLua)) {
            return JournalatorStatisticsParseResult(ignoredArchiveDetected = true)
        }
        val assignments = runCatching {
            LuaTableReader(rawLua).parseTopLevelAssignments()
        }.getOrElse {
            return JournalatorStatisticsParseResult(ignoredArchiveDetected = archiveKeys.isNotEmpty())
        }
        return parseAssignments(assignments, ignoredArchiveDetected = archiveKeys.isNotEmpty())
    }

    internal fun parseAssignments(
        assignments: Map<String, LuaValue>,
        ignoredArchiveDetected: Boolean = false
    ): JournalatorStatisticsParseResult {
        val hasArchiveKey = ignoredArchiveDetected ||
            assignments.containsKey("JOURNALATOR_ARCHIVE") ||
            assignments.containsKey("JOURNALATOR_CONFIG") ||
            assignments.containsKey("JOURNALATOR_LOGS") ||
            assignments.containsKey("JOURNALATOR_POSTING_HISTORY")

        val root = assignments["JOURNALATOR_STATISTICS"] as? LuaValue.Table
            ?: return JournalatorStatisticsParseResult(ignoredArchiveDetected = hasArchiveKey)

        val realmConversion = linkedMapOf<String, String>()
        root.table("RealmConversion")?.entries()?.forEach { (key, value) ->
            val fromRealm = key.toString().trim()
            val toBucket = value.asStringOrNull()?.trim()
            if (fromRealm.isNotEmpty() && !toBucket.isNullOrEmpty()) {
                realmConversion[fromRealm] = toBucket
            }
        }

        val itemsTable = root.table("Items")
            ?: return JournalatorStatisticsParseResult(
                realmConversion = realmConversion,
                ignoredArchiveDetected = hasArchiveKey
            )

        val observedBuckets = linkedSetOf<String>()
        var totalBucketCount = 0
        val mergedByCanonicalKey = linkedMapOf<String, MutableItemAccumulator>()

        itemsTable.entries().forEach { (bucketKey, bucketValue) ->
            val bucketTable = bucketValue as? LuaValue.Table ?: return@forEach
            totalBucketCount += 1
            val bucketLabel = bucketKey.toString().trim()
            if (bucketLabel.isNotEmpty()) {
                observedBuckets += bucketLabel
            }

            bucketTable.entries().forEach { (rawItemKey, itemValue) ->
                val itemTable = itemValue as? LuaValue.Table ?: return@forEach
                val parsedKey = parseItemKey(rawItemKey, itemTable) ?: return@forEach

                // Intentionally ignore `lastSold` and `lastBought` fields.
                val totalSoldTable = itemTable.table("totalSold")
                val soldCopper = totalSoldTable?.long("value")?.coerceAtLeast(0L) ?: 0L
                val soldCount = totalSoldTable?.long("count")?.coerceAtLeast(0L) ?: 0L

                val totalBoughtTable = itemTable.table("totalBought")
                val boughtCopper = totalBoughtTable?.long("value")?.coerceAtLeast(0L) ?: 0L
                val boughtCount = totalBoughtTable?.long("count")?.coerceAtLeast(0L) ?: 0L

                val maxSoldCopper = readCopperAmount(itemTable, "maxSold")
                val successes = itemTable.long("successes")?.coerceAtLeast(0L) ?: 0L
                val failures = itemTable.long("failures")?.coerceAtLeast(0L) ?: 0L

                val hasAnyMetric = soldCopper > 0L ||
                    soldCount > 0L ||
                    boughtCopper > 0L ||
                    boughtCount > 0L ||
                    maxSoldCopper > 0L ||
                    successes > 0L ||
                    failures > 0L
                if (!hasAnyMetric) return@forEach

                val acc = mergedByCanonicalKey.getOrPut(parsedKey.canonicalKey) {
                    MutableItemAccumulator(
                        itemKey = parsedKey.displayKey,
                        itemId = parsedKey.itemId,
                        rawName = parsedKey.rawName
                    )
                }
                if (acc.itemId == null && parsedKey.itemId != null) {
                    acc.itemId = parsedKey.itemId
                }
                if (acc.rawName.isNullOrBlank() && !parsedKey.rawName.isNullOrBlank()) {
                    acc.rawName = parsedKey.rawName
                }
                acc.totalSoldCopper += soldCopper
                acc.totalSoldCount += soldCount
                acc.totalBoughtCopper += boughtCopper
                acc.totalBoughtCount += boughtCount
                if (maxSoldCopper > acc.maxSoldCopper) {
                    acc.maxSoldCopper = maxSoldCopper
                }
                acc.successes += successes
                acc.failures += failures
            }
        }

        val items = mergedByCanonicalKey.values.map { acc ->
            JournalatorParsedItemStat(
                itemKey = acc.itemKey,
                itemId = acc.itemId,
                rawName = acc.rawName,
                totalSoldCopper = acc.totalSoldCopper,
                totalSoldCount = acc.totalSoldCount,
                totalBoughtCopper = acc.totalBoughtCopper,
                totalBoughtCount = acc.totalBoughtCount,
                maxSoldCopper = acc.maxSoldCopper,
                successes = acc.successes,
                failures = acc.failures
            )
        }

        return JournalatorStatisticsParseResult(
            items = items,
            realmBuckets = observedBuckets.toList(),
            totalRealmBucketCount = totalBucketCount,
            realmConversion = realmConversion,
            ignoredArchiveDetected = hasArchiveKey
        )
    }

    private data class ParsedKeyInfo(
        val canonicalKey: String,
        val displayKey: String,
        val itemId: Int?,
        val rawName: String?
    )

    private class MutableItemAccumulator(
        val itemKey: String,
        var itemId: Int?,
        var rawName: String?,
        var totalSoldCopper: Long = 0L,
        var totalSoldCount: Long = 0L,
        var totalBoughtCopper: Long = 0L,
        var totalBoughtCount: Long = 0L,
        var maxSoldCopper: Long = 0L,
        var successes: Long = 0L,
        var failures: Long = 0L
    )

    private fun parseItemKey(rawKey: LuaKey, itemTable: LuaValue.Table): ParsedKeyInfo? {
        val optionalTableName = itemTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
        val optionalTableItemId = (itemTable.int("itemID") ?: itemTable.int("itemId"))?.takeIf { it > 0 }

        when (rawKey) {
            is LuaKey.NumKey -> {
                val id = rawKey.value.toInt().takeIf { it > 0 } ?: return null
                return ParsedKeyInfo(
                    canonicalKey = "id:$id",
                    displayKey = id.toString(),
                    itemId = id,
                    rawName = optionalTableName
                )
            }
            is LuaKey.StrKey -> {
                val trimmed = rawKey.value.trim()
                if (trimmed.isEmpty()) return null

                val directId = trimmed.toIntOrNull()?.takeIf { it > 0 }
                if (directId != null) {
                    return ParsedKeyInfo(
                        canonicalKey = "id:$directId",
                        displayKey = directId.toString(),
                        itemId = directId,
                        rawName = optionalTableName
                    )
                }

                val prefixedId = PREFIXED_ITEM_ID_REGEX.matchEntire(trimmed)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                if (prefixedId != null) {
                    return ParsedKeyInfo(
                        canonicalKey = "id:$prefixedId",
                        displayKey = prefixedId.toString(),
                        itemId = prefixedId,
                        rawName = optionalTableName
                    )
                }

                val parsedLink = SavedVariablesIdentity.parseWowItemLink(trimmed)
                if (parsedLink != null) {
                    return ParsedKeyInfo(
                        canonicalKey = "id:${parsedLink.itemId}",
                        displayKey = parsedLink.itemId.toString(),
                        itemId = parsedLink.itemId,
                        rawName = parsedLink.itemName ?: optionalTableName
                    )
                }

                val resolvedName = optionalTableName ?: trimmed
                val canonical = if (optionalTableItemId != null) {
                    "id:$optionalTableItemId"
                } else {
                    "name:${resolvedName.lowercase(Locale.ROOT)}"
                }
                return ParsedKeyInfo(
                    canonicalKey = canonical,
                    displayKey = trimmed,
                    itemId = optionalTableItemId,
                    rawName = resolvedName
                )
            }
        }
    }

    private fun readCopperAmount(table: LuaValue.Table, key: String): Long {
        val raw = table.get(key) ?: return 0L
        return when (raw) {
            is LuaValue.Num, is LuaValue.Str -> raw.asLongOrNull()?.coerceAtLeast(0L) ?: 0L
            is LuaValue.Table -> (raw.long("value") ?: raw.long("price") ?: 0L).coerceAtLeast(0L)
            else -> 0L
        }
    }
}
