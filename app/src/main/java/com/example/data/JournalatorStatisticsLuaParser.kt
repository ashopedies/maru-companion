package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
import java.util.Locale

/**
 * Describes how much of a synced `Journalator_Statistics.lua` snapshot carries character attribution.
 */
enum class JournalatorAttributionCoverage {
    /** Standard account/realm-wide `JOURNALATOR_STATISTICS.Items` data with no character attribution. */
    NONE,
    /** Mix of per-character attributed records and unattributed legacy/account-wide records. */
    PARTIAL,
    /** All parsed records carry character attribution. */
    FULL
}

enum class JournalatorMilestoneScope {
    CHARACTER,
    ALL_CHARACTERS
}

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
 * Per-character cumulative auction ledger milestones when `Journalator_Statistics.lua` includes
 * character attribution (`Characters`, per-item `byCharacter`/`characters`, or item-row
 * `character`/`player`/`source`/`guid` fields).
 */
data class JournalatorCharacterStats(
    val characterKey: String,
    val characterName: String,
    val realm: String? = null,
    val characterGuid: String? = null,
    val wowClass: WowClass? = null,
    val totalGrossSoldCopper: Long = 0L,
    val totalUnitsSold: Long = 0L,
    val totalSpentCopper: Long = 0L,
    val totalUnitsBought: Long = 0L,
    val distinctTrackedItems: Int = 0,
    val realmBuckets: List<String> = emptyList(),
    val biggestSingleSale: JournalatorItemMilestone? = null,
    val topVolumeStaple: JournalatorItemMilestone? = null,
    val cleanSheetHighlight: JournalatorItemMilestone? = null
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

/**
 * Scoped view of `JournalatorStatsSnapshot` for the Hearth & Ledger Milestones card and sync deltas.
 */
data class ResolvedJournalatorMilestonesView(
    val scope: JournalatorMilestoneScope,
    val canToggleScope: Boolean,
    val coverage: JournalatorAttributionCoverage,
    val scopeLabel: String,
    val attributionNote: String?,
    val characterHasRecordedActivity: Boolean,
    val matchedCharacterName: String?,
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

/**
 * Device-local cumulative auction ledger milestones parsed from `Journalator_Statistics.lua`.
 * Intentionally excludes `lastSold` / `lastBought` recency logs and compressed `Journalator.lua`
 * archive blobs.
 *
 * When character attribution is present in the synced Lua file, [characterStats] holds isolated
 * per-character totals and highlights while top-level fields hold account-wide totals.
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
    val syncedAtMs: Long = 0L,
    val characterStats: List<JournalatorCharacterStats> = emptyList(),
    val unattributedItemCount: Int = 0
) {
    val hasAnyActivity: Boolean
        get() = totalGrossSoldCopper > 0L ||
            totalUnitsSold > 0L ||
            totalSpentCopper > 0L ||
            totalUnitsBought > 0L ||
            biggestSingleSale != null ||
            topVolumeStaple != null ||
            cleanSheetHighlight != null ||
            characterStats.any { it.hasAnyActivity }

    val attributionCoverage: JournalatorAttributionCoverage
        get() = when {
            characterStats.isEmpty() -> JournalatorAttributionCoverage.NONE
            unattributedItemCount > 0 -> JournalatorAttributionCoverage.PARTIAL
            else -> JournalatorAttributionCoverage.FULL
        }

    fun characterStatsFor(hero: ForeverCharacter?): JournalatorCharacterStats? {
        if (hero == null || characterStats.isEmpty()) return null
        return characterStats.firstOrNull { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.characterName,
                targetName = hero.name,
                entryClass = entry.wowClass,
                targetClass = hero.wowClass
            )
        }
    }

    fun resolveForCharacter(
        hero: ForeverCharacter?,
        preferredScope: JournalatorMilestoneScope = JournalatorMilestoneScope.CHARACTER
    ): ResolvedJournalatorMilestonesView {
        val coverage = attributionCoverage
        val charCount = characterStats.size
        val charNoun = if (charCount == 1) "character" else "characters"

        fun allCharactersView(
            canToggle: Boolean,
            note: String?,
            matchedName: String? = null,
            charHasActivity: Boolean = matchedName != null
        ): ResolvedJournalatorMilestonesView = ResolvedJournalatorMilestonesView(
            scope = JournalatorMilestoneScope.ALL_CHARACTERS,
            canToggleScope = canToggle,
            coverage = coverage,
            scopeLabel = "Account-wide",
            attributionNote = note,
            characterHasRecordedActivity = charHasActivity,
            matchedCharacterName = matchedName,
            totalGrossSoldCopper = totalGrossSoldCopper,
            totalUnitsSold = totalUnitsSold,
            totalSpentCopper = totalSpentCopper,
            totalUnitsBought = totalUnitsBought,
            distinctTrackedItems = distinctTrackedItems,
            realmBuckets = realmBuckets,
            biggestSingleSale = biggestSingleSale,
            topVolumeStaple = topVolumeStaple,
            cleanSheetHighlight = cleanSheetHighlight,
            syncedAtMs = syncedAtMs
        )

        if (coverage == JournalatorAttributionCoverage.NONE) {
            return allCharactersView(
                canToggle = false,
                note = "Account-wide totals · Journalator_Statistics.lua does not include per-character attribution.",
                matchedName = null,
                charHasActivity = false
            )
        }

        if (hero == null) {
            val note = if (coverage == JournalatorAttributionCoverage.PARTIAL) {
                "Account-wide totals across $charCount $charNoun plus unattributed legacy rows."
            } else {
                "Account-wide totals across $charCount $charNoun."
            }
            return allCharactersView(canToggle = false, note = note)
        }

        val matched = characterStatsFor(hero)

        if (preferredScope == JournalatorMilestoneScope.ALL_CHARACTERS) {
            val canToggle = matched != null || coverage == JournalatorAttributionCoverage.FULL
            val note = if (coverage == JournalatorAttributionCoverage.PARTIAL) {
                "Account-wide totals across $charCount $charNoun plus unattributed legacy rows."
            } else {
                "Account-wide totals across $charCount $charNoun."
            }
            return allCharactersView(
                canToggle = canToggle,
                note = note,
                matchedName = matched?.characterName,
                charHasActivity = matched?.hasAnyActivity == true
            )
        }

        if (matched != null) {
            val note = if (coverage == JournalatorAttributionCoverage.PARTIAL) {
                "Scoped to ${hero.name} · Some legacy ledger rows lack character attribution (included in All chars)."
            } else {
                null
            }
            return ResolvedJournalatorMilestonesView(
                scope = JournalatorMilestoneScope.CHARACTER,
                canToggleScope = true,
                coverage = coverage,
                scopeLabel = hero.name,
                attributionNote = note,
                characterHasRecordedActivity = matched.hasAnyActivity,
                matchedCharacterName = matched.characterName,
                totalGrossSoldCopper = matched.totalGrossSoldCopper,
                totalUnitsSold = matched.totalUnitsSold,
                totalSpentCopper = matched.totalSpentCopper,
                totalUnitsBought = matched.totalUnitsBought,
                distinctTrackedItems = matched.distinctTrackedItems,
                realmBuckets = matched.realmBuckets.ifEmpty { realmBuckets },
                biggestSingleSale = matched.biggestSingleSale,
                topVolumeStaple = matched.topVolumeStaple,
                cleanSheetHighlight = matched.cleanSheetHighlight,
                syncedAtMs = syncedAtMs
            )
        }

        // No attributed rows matched the active character.
        if (coverage == JournalatorAttributionCoverage.PARTIAL) {
            // Unattributed legacy rows may belong to this character; fall back honestly instead of silently zeroing out.
            return allCharactersView(
                canToggle = false,
                note = "Account-wide totals · No per-character rows matched ${hero.name}, and some ledger data is unattributed.",
                matchedName = null,
                charHasActivity = false
            )
        }

        // FULL attribution, and this character genuinely has no attributed AH records yet.
        return ResolvedJournalatorMilestonesView(
            scope = JournalatorMilestoneScope.CHARACTER,
            canToggleScope = true,
            coverage = coverage,
            scopeLabel = hero.name,
            attributionNote = "No attributed auction activity recorded for ${hero.name} yet. Switch to All chars to view account totals.",
            characterHasRecordedActivity = false,
            matchedCharacterName = null,
            realmBuckets = realmBuckets,
            syncedAtMs = syncedAtMs
        )
    }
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
        rawName?.trim()?.takeIf { it.isNotEmpty() && !it.startsWith("Item #") }?.let { return it }
        val id = itemId?.takeIf { it > 0 }
        if (id != null) {
            verifiedNamesById[id]?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
            ItemDisplayResolver.verifiedEnglishBaseName(itemId = id, marketItems = marketItems)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { return it }
        }
        return if (id != null) "Item #$id" else itemKey
    }
}

data class JournalatorParsedCharacterBucket(
    val characterKey: String,
    val characterName: String,
    val realm: String? = null,
    val characterGuid: String? = null,
    val wowClass: WowClass? = null,
    val realmBuckets: List<String> = emptyList(),
    val items: List<JournalatorParsedItemStat> = emptyList()
)

data class JournalatorStatisticsParseResult(
    val items: List<JournalatorParsedItemStat> = emptyList(),
    val realmBuckets: List<String> = emptyList(),
    val totalRealmBucketCount: Int = 0,
    val realmConversion: Map<String, String> = emptyMap(),
    val ignoredArchiveDetected: Boolean = false,
    val characterBuckets: List<JournalatorParsedCharacterBucket> = emptyList(),
    val unattributedItemCount: Int = 0
) {
    val totalGrossSoldCopper: Long
        get() = items.sumOf { it.totalSoldCopper }

    val totalUnitsSold: Long
        get() = items.sumOf { it.totalSoldCount }

    val totalSpentCopper: Long
        get() = items.sumOf { it.totalBoughtCopper }

    val totalUnitsBought: Long
        get() = items.sumOf { it.totalBoughtCount }

    val attributionCoverage: JournalatorAttributionCoverage
        get() = when {
            characterBuckets.isEmpty() -> JournalatorAttributionCoverage.NONE
            unattributedItemCount > 0 -> JournalatorAttributionCoverage.PARTIAL
            else -> JournalatorAttributionCoverage.FULL
        }

    fun toSnapshot(
        syncedAtMs: Long = 0L,
        verifiedNamesById: Map<Int, String> = emptyMap(),
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): JournalatorStatsSnapshot {
        val accountHighlights = computeMilestones(items, verifiedNamesById, marketItems)
        val perCharacter = characterBuckets.map { bucket ->
            val highlights = computeMilestones(bucket.items, verifiedNamesById, marketItems)
            JournalatorCharacterStats(
                characterKey = bucket.characterKey,
                characterName = bucket.characterName,
                realm = bucket.realm,
                characterGuid = bucket.characterGuid,
                wowClass = bucket.wowClass,
                totalGrossSoldCopper = bucket.items.sumOf { it.totalSoldCopper },
                totalUnitsSold = bucket.items.sumOf { it.totalSoldCount },
                totalSpentCopper = bucket.items.sumOf { it.totalBoughtCopper },
                totalUnitsBought = bucket.items.sumOf { it.totalBoughtCount },
                distinctTrackedItems = bucket.items.size,
                realmBuckets = bucket.realmBuckets,
                biggestSingleSale = highlights.biggestSingleSale,
                topVolumeStaple = highlights.topVolumeStaple,
                cleanSheetHighlight = highlights.cleanSheetHighlight
            )
        }

        return JournalatorStatsSnapshot(
            totalGrossSoldCopper = totalGrossSoldCopper,
            totalUnitsSold = totalUnitsSold,
            totalSpentCopper = totalSpentCopper,
            totalUnitsBought = totalUnitsBought,
            distinctTrackedItems = items.size,
            realmBuckets = realmBuckets,
            biggestSingleSale = accountHighlights.biggestSingleSale,
            topVolumeStaple = accountHighlights.topVolumeStaple,
            cleanSheetHighlight = accountHighlights.cleanSheetHighlight,
            syncedAtMs = syncedAtMs.coerceAtLeast(0L),
            characterStats = perCharacter,
            unattributedItemCount = unattributedItemCount
        )
    }

    private data class ComputedMilestones(
        val biggestSingleSale: JournalatorItemMilestone?,
        val topVolumeStaple: JournalatorItemMilestone?,
        val cleanSheetHighlight: JournalatorItemMilestone?
    )

    private fun computeMilestones(
        sourceItems: List<JournalatorParsedItemStat>,
        verifiedNamesById: Map<Int, String>,
        marketItems: Map<Int, MarketItemSnapshot>
    ): ComputedMilestones {
        fun JournalatorParsedItemStat.nameLower(): String =
            resolveDisplayName(verifiedNamesById, marketItems).lowercase(Locale.ROOT)

        val biggestSale = sourceItems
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

        val topStaple = sourceItems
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

        val cleanSheet = sourceItems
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

        return ComputedMilestones(
            biggestSingleSale = biggestSale,
            topVolumeStaple = topStaple,
            cleanSheetHighlight = cleanSheet
        )
    }
}

/**
 * Pure Kotlin parser for `Journalator_Statistics.lua` (`JOURNALATOR_STATISTICS`).
 *
 * - Extracts cumulative sales/purchase totals (`totalSold`, `totalBought`), single-unit trophy
 *   (`maxSold`), top-volume staple (`totalSold.count` / `successes`), and clean-sheet reliability
 *   (`successes` with `0` `failures`).
 * - Handles standard account/realm-wide `Items[realmBucket][itemKey]` tables as well as optional
 *   per-character attribution (`Characters[charKey]`, per-item `byCharacter`/`characters`, or
 *   direct `character`/`player`/`source`/`guid` fields) without leaking totals across characters.
 * - Intentionally ignores `lastSold` / `lastBought` timestamps and safely ignores compressed or
 *   encoded `JOURNALATOR_ARCHIVE` / `JOURNALATOR_CONFIG` payloads from `Journalator.lua`.
 */
object JournalatorStatisticsLuaParser {

    private val TOP_LEVEL_STATS_REGEX = Regex("""(?m)^\s*(?:local\s+)?JOURNALATOR_STATISTICS\s*=""")
    private val TOP_LEVEL_ARCHIVE_REGEX = Regex(
        """(?m)^\s*(?:local\s+)?(JOURNALATOR_ARCHIVE|JOURNALATOR_CONFIG|JOURNALATOR_LOGS|JOURNALATOR_POSTING_HISTORY)\s*="""
    )
    private val PREFIXED_ITEM_ID_REGEX = Regex("""^(?:i|g|gr):(\d+)(?::.*)?$""", RegexOption.IGNORE_CASE)
    private val CHARACTER_METADATA_KEYS = setOf(
        "name",
        "character",
        "charactername",
        "player",
        "realm",
        "realmname",
        "guid",
        "characterguid",
        "playerguid",
        "class",
        "classname",
        "classid",
        "faction",
        "details",
        "updatedat",
        "lastupdated"
    )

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

        val knownRealmBuckets = linkedSetOf("", "pve", "pvp", "rp", "rppvp", "normal")
        realmConversion.keys.forEach { knownRealmBuckets += it.trim().lowercase(Locale.ROOT) }
        realmConversion.values.forEach { knownRealmBuckets += it.trim().lowercase(Locale.ROOT) }

        val itemsTable = root.table("Items") ?: root.table("items")
        val charactersTable = root.table("Characters") ?: root.table("characters")
        if (itemsTable == null && charactersTable == null) {
            return JournalatorStatisticsParseResult(
                realmConversion = realmConversion,
                ignoredArchiveDetected = hasArchiveKey
            )
        }

        val observedBuckets = linkedSetOf<String>()
        val allObservedBucketKeys = linkedSetOf<String>()
        val characterAccumulators = mutableListOf<MutableCharacterAccumulator>()
        val rawTopLevelUnattributedRows = mutableListOf<RawObservedItemRow>()
        val inlineUnattributedByKey = linkedMapOf<String, MutableItemAccumulator>()
        var hasTopLevelCharacterRecords = false

        fun recordBucket(rawBucketLabel: String) {
            val trimmed = rawBucketLabel.trim()
            allObservedBucketKeys += trimmed.lowercase(Locale.ROOT)
            if (trimmed.isNotEmpty()) {
                observedBuckets += trimmed
            }
        }

        // 1. Parse explicit top-level Characters[charKey] buckets if present
        if (charactersTable != null) {
            charactersTable.entries().forEach { (rawCharKey, charValue) ->
                val charTable = charValue as? LuaValue.Table ?: return@forEach
                val identity = extractCharacterIdentity(rawCharKey.toString(), charTable) ?: return@forEach
                val charAcc = findOrCreateCharacterAccumulator(characterAccumulators, identity)

                val nestedItems = charTable.table("Items") ?: charTable.table("items")
                if (nestedItems != null) {
                    parseCharacterItemsContainer(
                        container = nestedItems,
                        knownRealmBuckets = knownRealmBuckets,
                        charAcc = charAcc,
                        onBucketObserved = { recordBucket(it) },
                        onRecordAdded = { hasTopLevelCharacterRecords = true }
                    )
                } else {
                    charTable.entries().forEach { (entryKey, entryValue) ->
                        val keyLower = entryKey.toString().trim().lowercase(Locale.ROOT)
                        if (keyLower in CHARACTER_METADATA_KEYS) return@forEach
                        val entryTable = entryValue as? LuaValue.Table ?: return@forEach
                        parseContainerEntryForCharacter(
                            outerKey = entryKey,
                            outerTable = entryTable,
                            knownRealmBuckets = knownRealmBuckets,
                            charAcc = charAcc,
                            onBucketObserved = { recordBucket(it) },
                            onRecordAdded = { hasTopLevelCharacterRecords = true }
                        )
                    }
                }
            }
        }

        // 2. Parse Items (supports both real Journalator v5 Items[itemKey][realmBucket] and legacy Items[realmBucket][itemKey])
        if (itemsTable != null) {
            itemsTable.entries().forEach { (outerKey, outerValue) ->
                val outerTable = outerValue as? LuaValue.Table ?: return@forEach
                if (isItemStatTable(outerTable)) {
                    parseSingleItemsTableRow(
                        rawItemKey = outerKey,
                        itemTable = outerTable,
                        bucketLabel = null,
                        characterAccumulators = characterAccumulators,
                        rawTopLevelUnattributedRows = rawTopLevelUnattributedRows,
                        inlineUnattributedByKey = inlineUnattributedByKey
                    )
                } else {
                    val outerKeyNorm = outerKey.toString().trim().lowercase(Locale.ROOT)
                    val childTables = outerTable.entries().mapNotNull { (k, v) ->
                        (v as? LuaValue.Table)?.let { k to it }
                    }
                    if (childTables.isEmpty()) return@forEach

                    val childrenAreRealmBuckets = childTables.all { (childKey, childTable) ->
                        childKey.toString().trim().lowercase(Locale.ROOT) in knownRealmBuckets &&
                            isItemStatTable(childTable)
                    }

                    if (outerKeyNorm !in knownRealmBuckets && childrenAreRealmBuckets) {
                        // Real Journalator v5 layout: Items[itemKey][realmBucket] = { totalSold, totalBought, ... }
                        childTables.forEach { (bucketKey, statsTable) ->
                            val bucketLabel = bucketKey.toString().trim()
                            recordBucket(bucketLabel)
                            parseSingleItemsTableRow(
                                rawItemKey = outerKey,
                                itemTable = statsTable,
                                bucketLabel = bucketLabel,
                                characterAccumulators = characterAccumulators,
                                rawTopLevelUnattributedRows = rawTopLevelUnattributedRows,
                                inlineUnattributedByKey = inlineUnattributedByKey
                            )
                        }
                    } else {
                        // Legacy/bucket-first layout: Items[realmBucket][itemKey] = { totalSold, totalBought, ... }
                        val bucketLabel = outerKey.toString().trim()
                        recordBucket(bucketLabel)
                        childTables.forEach { (rawItemKey, itemTable) ->
                            parseSingleItemsTableRow(
                                rawItemKey = rawItemKey,
                                itemTable = itemTable,
                                bucketLabel = bucketLabel,
                                characterAccumulators = characterAccumulators,
                                rawTopLevelUnattributedRows = rawTopLevelUnattributedRows,
                                inlineUnattributedByKey = inlineUnattributedByKey
                            )
                        }
                    }
                }
            }
        }

        // Deduplicate Journalator v5 buy-only Auctionator ID mirror rows (e.g. "12363" / "gr:10146:8" mirroring
        // the exact same purchase already stored under "Arcane Crystal" / "Mighty Boots of the Gorilla")
        val topLevelUnattributedByKey = aggregateRowsWithMirrorDedup(rawTopLevelUnattributedRows)
        characterAccumulators.forEach { charAcc ->
            charAcc.itemsByCanonicalKey.clear()
            charAcc.itemsByCanonicalKey.putAll(aggregateRowsWithMirrorDedup(charAcc.rawRows))
        }

        // 3. Reconcile attributed character totals + unattributed entries without double-counting
        val attributedCombinedByKey = linkedMapOf<String, MutableItemAccumulator>()
        characterAccumulators.forEach { charAcc ->
            charAcc.itemsByCanonicalKey.forEach { (canonicalKey, itemAcc) ->
                mergeAccumulator(attributedCombinedByKey, canonicalKey, itemAcc)
            }
        }

        val finalUnattributedByKey = linkedMapOf<String, MutableItemAccumulator>()
        inlineUnattributedByKey.forEach { (k, acc) ->
            mergeAccumulator(finalUnattributedByKey, k, acc)
        }

        val isTopLevelItemsRollup = hasTopLevelCharacterRecords &&
            topLevelUnattributedByKey.isNotEmpty() &&
            attributedCombinedByKey.isNotEmpty() &&
            attributedCombinedByKey.all { (key, attrAcc) ->
                val topAcc = topLevelUnattributedByKey[key]
                topAcc != null &&
                    topAcc.totalSoldCopper >= attrAcc.totalSoldCopper &&
                    topAcc.totalSoldCount >= attrAcc.totalSoldCount &&
                    topAcc.totalBoughtCopper >= attrAcc.totalBoughtCopper &&
                    topAcc.totalBoughtCount >= attrAcc.totalBoughtCount &&
                    topAcc.successes >= attrAcc.successes &&
                    topAcc.failures >= attrAcc.failures
            }

        if (isTopLevelItemsRollup) {
            topLevelUnattributedByKey.forEach { (key, topAcc) ->
                val attrAcc = attributedCombinedByKey[key]
                if (attrAcc == null) {
                    mergeAccumulator(finalUnattributedByKey, key, topAcc)
                } else {
                    val remainder = ItemMetrics(
                        soldCopper = (topAcc.totalSoldCopper - attrAcc.totalSoldCopper).coerceAtLeast(0L),
                        soldCount = (topAcc.totalSoldCount - attrAcc.totalSoldCount).coerceAtLeast(0L),
                        boughtCopper = (topAcc.totalBoughtCopper - attrAcc.totalBoughtCopper).coerceAtLeast(0L),
                        boughtCount = (topAcc.totalBoughtCount - attrAcc.totalBoughtCount).coerceAtLeast(0L),
                        maxSoldCopper = if (topAcc.maxSoldCopper > attrAcc.maxSoldCopper) topAcc.maxSoldCopper else 0L,
                        successes = (topAcc.successes - attrAcc.successes).coerceAtLeast(0L),
                        failures = (topAcc.failures - attrAcc.failures).coerceAtLeast(0L)
                    )
                    if (remainder.hasAny) {
                        addMetrics(
                            finalUnattributedByKey,
                            ParsedKeyInfo(key, topAcc.itemKey, topAcc.itemId, topAcc.rawName),
                            remainder
                        )
                    }
                }
            }
        } else {
            topLevelUnattributedByKey.forEach { (key, topAcc) ->
                mergeAccumulator(finalUnattributedByKey, key, topAcc)
            }
        }

        val mergedAccountByKey = linkedMapOf<String, MutableItemAccumulator>()
        attributedCombinedByKey.forEach { (key, acc) ->
            mergeAccumulator(mergedAccountByKey, key, acc)
        }
        finalUnattributedByKey.forEach { (key, acc) ->
            mergeAccumulator(mergedAccountByKey, key, acc)
        }

        val items = mergedAccountByKey.values.map { it.toParsedItemStat() }
        val characterBuckets = characterAccumulators
            .filter { it.itemsByCanonicalKey.isNotEmpty() }
            .map { charAcc ->
                val canonicalRealm = SavedVariablesIdentity.pickCanonicalRealm(
                    characterName = charAcc.characterName,
                    realms = charAcc.realmVariants
                )
                JournalatorParsedCharacterBucket(
                    characterKey = charAcc.characterKey,
                    characterName = charAcc.characterName,
                    realm = canonicalRealm,
                    characterGuid = charAcc.characterGuid,
                    wowClass = charAcc.wowClass,
                    realmBuckets = charAcc.realmBuckets.toList(),
                    items = charAcc.itemsByCanonicalKey.values.map { it.toParsedItemStat() }
                )
            }

        return JournalatorStatisticsParseResult(
            items = items,
            realmBuckets = observedBuckets.toList(),
            totalRealmBucketCount = allObservedBucketKeys.size,
            realmConversion = realmConversion,
            ignoredArchiveDetected = hasArchiveKey,
            characterBuckets = characterBuckets,
            unattributedItemCount = finalUnattributedByKey.size
        )
    }

    private data class RawObservedItemRow(
        val parsedKey: ParsedKeyInfo,
        val bucketLabel: String,
        val metrics: ItemMetrics
    )

    private fun aggregateRowsWithMirrorDedup(
        rows: List<RawObservedItemRow>
    ): MutableMap<String, MutableItemAccumulator> {
        if (rows.isEmpty()) return linkedMapOf()

        // Match buy-only Auctionator item-ID keys (e.g. "12363", "gr:10146:8") against named rows
        // in the same realm bucket with identical purchase totals and lastBought timestamp.
        val namedBuyRows = rows.filter { row ->
            !row.parsedKey.rawName.isNullOrBlank() &&
                row.metrics.boughtCount > 0L &&
                row.metrics.lastBoughtTimeSec > 0L
        }
        val skippedMirrorIndices = mutableSetOf<Int>()
        val discoveredItemIdByNameLower = linkedMapOf<String, Int>()

        rows.forEachIndexed { idx, row ->
            val id = row.parsedKey.itemId
            val isBuyOnlyKeyMirror = id != null &&
                row.parsedKey.rawName.isNullOrBlank() &&
                row.metrics.soldCopper == 0L &&
                row.metrics.soldCount == 0L &&
                row.metrics.successes == 0L &&
                row.metrics.failures == 0L &&
                row.metrics.boughtCount > 0L &&
                row.metrics.lastBoughtTimeSec > 0L
            if (!isBuyOnlyKeyMirror) return@forEachIndexed

            val matchedNamed = namedBuyRows.firstOrNull { named ->
                named.bucketLabel.equals(row.bucketLabel, ignoreCase = true) &&
                    named.metrics.boughtCount == row.metrics.boughtCount &&
                    named.metrics.boughtCopper == row.metrics.boughtCopper &&
                    named.metrics.lastBoughtTimeSec == row.metrics.lastBoughtTimeSec
            }
            if (matchedNamed != null) {
                skippedMirrorIndices += idx
                val nameKey = matchedNamed.parsedKey.rawName!!.trim().lowercase(Locale.ROOT)
                discoveredItemIdByNameLower.putIfAbsent(nameKey, id!!)
            }
        }

        val aggregated = linkedMapOf<String, MutableItemAccumulator>()
        rows.forEachIndexed { idx, row ->
            if (idx in skippedMirrorIndices) return@forEachIndexed
            val enrichedKey = if (row.parsedKey.itemId == null && !row.parsedKey.rawName.isNullOrBlank()) {
                val discoveredId = discoveredItemIdByNameLower[row.parsedKey.rawName.trim().lowercase(Locale.ROOT)]
                if (discoveredId != null) {
                    row.parsedKey.copy(itemId = discoveredId)
                } else {
                    row.parsedKey
                }
            } else {
                row.parsedKey
            }
            addMetrics(aggregated, enrichedKey, row.metrics)
        }
        return aggregated
    }

    private fun parseCharacterItemsContainer(
        container: LuaValue.Table,
        knownRealmBuckets: Set<String>,
        charAcc: MutableCharacterAccumulator,
        onBucketObserved: (String) -> Unit,
        onRecordAdded: () -> Unit
    ) {
        container.entries().forEach { (entryKey, entryValue) ->
            val entryTable = entryValue as? LuaValue.Table ?: return@forEach
            parseContainerEntryForCharacter(
                outerKey = entryKey,
                outerTable = entryTable,
                knownRealmBuckets = knownRealmBuckets,
                charAcc = charAcc,
                onBucketObserved = onBucketObserved,
                onRecordAdded = onRecordAdded
            )
        }
    }

    private fun parseContainerEntryForCharacter(
        outerKey: LuaKey,
        outerTable: LuaValue.Table,
        knownRealmBuckets: Set<String>,
        charAcc: MutableCharacterAccumulator,
        onBucketObserved: (String) -> Unit,
        onRecordAdded: () -> Unit
    ) {
        if (isItemStatTable(outerTable)) {
            val parsedKey = parseItemKey(outerKey, outerTable) ?: return
            val metrics = readMetrics(outerTable)
            if (metrics.hasAny) {
                charAcc.rawRows += RawObservedItemRow(parsedKey, "", metrics)
                onRecordAdded()
            }
            return
        }

        val outerKeyNorm = outerKey.toString().trim().lowercase(Locale.ROOT)
        val childTables = outerTable.entries().mapNotNull { (k, v) ->
            (v as? LuaValue.Table)?.let { k to it }
        }
        if (childTables.isEmpty()) return

        val childrenAreRealmBuckets = childTables.all { (childKey, childTable) ->
            childKey.toString().trim().lowercase(Locale.ROOT) in knownRealmBuckets &&
                isItemStatTable(childTable)
        }

        if (outerKeyNorm !in knownRealmBuckets && childrenAreRealmBuckets) {
            childTables.forEach { (bucketKey, statsTable) ->
                val bucketLabel = bucketKey.toString().trim()
                onBucketObserved(bucketLabel)
                if (bucketLabel.isNotEmpty()) charAcc.realmBuckets += bucketLabel
                val parsedKey = parseItemKey(outerKey, statsTable) ?: return@forEach
                val metrics = readMetrics(statsTable)
                if (metrics.hasAny) {
                    charAcc.rawRows += RawObservedItemRow(parsedKey, bucketLabel, metrics)
                    onRecordAdded()
                }
            }
        } else {
            val bucketLabel = outerKey.toString().trim()
            onBucketObserved(bucketLabel)
            if (bucketLabel.isNotEmpty()) charAcc.realmBuckets += bucketLabel
            childTables.forEach { (rawItemKey, itemTable) ->
                val parsedKey = parseItemKey(rawItemKey, itemTable) ?: return@forEach
                val metrics = readMetrics(itemTable)
                if (metrics.hasAny) {
                    charAcc.rawRows += RawObservedItemRow(parsedKey, bucketLabel, metrics)
                    onRecordAdded()
                }
            }
        }
    }

    private fun parseSingleItemsTableRow(
        rawItemKey: LuaKey,
        itemTable: LuaValue.Table,
        bucketLabel: String?,
        characterAccumulators: MutableList<MutableCharacterAccumulator>,
        rawTopLevelUnattributedRows: MutableList<RawObservedItemRow>,
        inlineUnattributedByKey: MutableMap<String, MutableItemAccumulator>
    ) {
        val parsedKey = parseItemKey(rawItemKey, itemTable) ?: return
        val rowMetrics = readMetrics(itemTable)
        val safeBucket = bucketLabel.orEmpty()

        val perCharTable = itemTable.table("byCharacter")
            ?: itemTable.table("characters")
            ?: itemTable.table("Characters")

        if (perCharTable != null && !perCharTable.isEmpty()) {
            var attrSoldCopper = 0L
            var attrSoldCount = 0L
            var attrBoughtCopper = 0L
            var attrBoughtCount = 0L
            var attrMaxSold = 0L
            var attrSuccesses = 0L
            var attrFailures = 0L
            var matchedAnyCharRow = false

            perCharTable.entries().forEach { (rawCharKey, charStatVal) ->
                val charStatTable = charStatVal as? LuaValue.Table ?: return@forEach
                val identity = extractCharacterIdentity(rawCharKey.toString(), charStatTable) ?: return@forEach
                val charMetrics = readMetrics(charStatTable)
                if (!charMetrics.hasAny) return@forEach

                val charAcc = findOrCreateCharacterAccumulator(characterAccumulators, identity)
                if (safeBucket.isNotEmpty()) {
                    charAcc.realmBuckets += safeBucket
                }
                charAcc.rawRows += RawObservedItemRow(parsedKey, safeBucket, charMetrics)
                matchedAnyCharRow = true
                attrSoldCopper += charMetrics.soldCopper
                attrSoldCount += charMetrics.soldCount
                attrBoughtCopper += charMetrics.boughtCopper
                attrBoughtCount += charMetrics.boughtCount
                if (charMetrics.maxSoldCopper > attrMaxSold) attrMaxSold = charMetrics.maxSoldCopper
                attrSuccesses += charMetrics.successes
                attrFailures += charMetrics.failures
            }

            if (matchedAnyCharRow) {
                val remainder = ItemMetrics(
                    soldCopper = (rowMetrics.soldCopper - attrSoldCopper).coerceAtLeast(0L),
                    soldCount = (rowMetrics.soldCount - attrSoldCount).coerceAtLeast(0L),
                    boughtCopper = (rowMetrics.boughtCopper - attrBoughtCopper).coerceAtLeast(0L),
                    boughtCount = (rowMetrics.boughtCount - attrBoughtCount).coerceAtLeast(0L),
                    maxSoldCopper = if (rowMetrics.maxSoldCopper > attrMaxSold) rowMetrics.maxSoldCopper else 0L,
                    successes = (rowMetrics.successes - attrSuccesses).coerceAtLeast(0L),
                    failures = (rowMetrics.failures - attrFailures).coerceAtLeast(0L)
                )
                if (remainder.hasAny) {
                    addMetrics(inlineUnattributedByKey, parsedKey, remainder)
                }
                return
            }
        }

        if (!rowMetrics.hasAny) return

        val directIdentity = extractDirectRowCharacterIdentity(itemTable)
        if (directIdentity != null) {
            val charAcc = findOrCreateCharacterAccumulator(characterAccumulators, directIdentity)
            if (safeBucket.isNotEmpty()) {
                charAcc.realmBuckets += safeBucket
            }
            charAcc.rawRows += RawObservedItemRow(parsedKey, safeBucket, rowMetrics)
            return
        }

        rawTopLevelUnattributedRows += RawObservedItemRow(parsedKey, safeBucket, rowMetrics)
    }

    private data class ItemMetrics(
        val soldCopper: Long = 0L,
        val soldCount: Long = 0L,
        val boughtCopper: Long = 0L,
        val boughtCount: Long = 0L,
        val maxSoldCopper: Long = 0L,
        val successes: Long = 0L,
        val failures: Long = 0L,
        val lastBoughtTimeSec: Long = 0L
    ) {
        val hasAny: Boolean
            get() = soldCopper > 0L ||
                soldCount > 0L ||
                boughtCopper > 0L ||
                boughtCount > 0L ||
                maxSoldCopper > 0L ||
                successes > 0L ||
                failures > 0L
    }

    private data class CharacterIdentity(
        val characterName: String,
        val realm: String?,
        val characterGuid: String?,
        val wowClass: WowClass?
    )

    private class MutableCharacterAccumulator(
        val characterKey: String,
        val characterName: String,
        var characterGuid: String? = null,
        var wowClass: WowClass? = null,
        val realmVariants: MutableSet<String> = linkedSetOf(),
        val realmBuckets: MutableSet<String> = linkedSetOf(),
        val rawRows: MutableList<RawObservedItemRow> = mutableListOf(),
        val itemsByCanonicalKey: MutableMap<String, MutableItemAccumulator> = linkedMapOf()
    )

    private fun isItemStatTable(table: LuaValue.Table): Boolean =
        table.get("totalSold") != null ||
            table.get("totalBought") != null ||
            table.get("maxSold") != null ||
            table.get("successes") != null ||
            table.get("failures") != null ||
            table.get("byCharacter") != null ||
            table.get("characters") != null ||
            table.get("Characters") != null

    private fun readMetrics(itemTable: LuaValue.Table): ItemMetrics {
        // Intentionally ignore `lastSold` and never persist `lastBought` recency logs;
        // `lastBought.time` is read solely for internal buy-only mirror deduplication.
        val totalSoldTable = itemTable.table("totalSold")
        val soldCopper = totalSoldTable?.long("value")?.coerceAtLeast(0L) ?: 0L
        val soldCount = totalSoldTable?.long("count")?.coerceAtLeast(0L) ?: 0L

        val totalBoughtTable = itemTable.table("totalBought")
        val boughtCopper = totalBoughtTable?.long("value")?.coerceAtLeast(0L) ?: 0L
        val boughtCount = totalBoughtTable?.long("count")?.coerceAtLeast(0L) ?: 0L

        val maxSoldCopper = readCopperAmount(itemTable, "maxSold")
        val successes = itemTable.long("successes")?.coerceAtLeast(0L) ?: 0L
        val failures = itemTable.long("failures")?.coerceAtLeast(0L) ?: 0L
        val lastBoughtTimeSec = itemTable.table("lastBought")?.long("time")?.coerceAtLeast(0L) ?: 0L

        return ItemMetrics(
            soldCopper = soldCopper,
            soldCount = soldCount,
            boughtCopper = boughtCopper,
            boughtCount = boughtCount,
            maxSoldCopper = maxSoldCopper,
            successes = successes,
            failures = failures,
            lastBoughtTimeSec = lastBoughtTimeSec
        )
    }

    private fun extractCharacterIdentity(
        rawCharKey: String,
        charTable: LuaValue.Table
    ): CharacterIdentity? {
        val detailsTable = charTable.table("details") ?: charTable.table("source")
        val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(rawCharKey)
        val rawNameField = charTable.string("name")
            ?: charTable.string("character")
            ?: charTable.string("characterName")
            ?: charTable.string("player")
            ?: detailsTable?.string("character")
            ?: detailsTable?.string("name")
        val (fieldName, fieldRealm) = rawNameField?.let {
            SavedVariablesIdentity.splitCharacterRealmKey(it)
        } ?: ("" to null)
        val guid = (charTable.string("guid")
            ?: charTable.string("characterGuid")
            ?: charTable.string("playerGuid")
            ?: detailsTable?.string("guid")
            ?: detailsTable?.string("characterGuid"))?.trim()?.takeIf { it.isNotEmpty() }
        val resolvedName = fieldName.trim().takeIf { it.isNotEmpty() }
            ?: keyName.trim().takeIf { it.isNotEmpty() }
            ?: guid
            ?: return null
        val realm = (charTable.string("realm")
            ?: charTable.string("realmName")
            ?: detailsTable?.string("realm")
            ?: fieldRealm
            ?: keyRealm)?.trim()?.takeIf { it.isNotEmpty() }
        val classToken = charTable.string("class")
            ?: charTable.string("className")
            ?: detailsTable?.string("class")
            ?: detailsTable?.string("className")
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(charTable.int("classId") ?: detailsTable?.int("classId"))
        return CharacterIdentity(
            characterName = resolvedName,
            realm = realm,
            characterGuid = guid,
            wowClass = wowClass
        )
    }

    private fun extractDirectRowCharacterIdentity(itemTable: LuaValue.Table): CharacterIdentity? {
        val sourceTable = itemTable.table("source")
        val rawCharString = itemTable.string("character")
            ?: itemTable.string("characterName")
            ?: itemTable.string("player")
            ?: itemTable.string("source")
            ?: sourceTable?.string("character")
            ?: sourceTable?.string("characterName")
            ?: sourceTable?.string("name")
            ?: sourceTable?.string("player")
        val guid = (itemTable.string("guid")
            ?: itemTable.string("characterGuid")
            ?: itemTable.string("playerGuid")
            ?: sourceTable?.string("guid")
            ?: sourceTable?.string("characterGuid"))?.trim()?.takeIf { it.isNotEmpty() }

        if (rawCharString.isNullOrBlank() && guid == null) return null

        val (splitName, splitRealm) = rawCharString?.let {
            SavedVariablesIdentity.splitCharacterRealmKey(it)
        } ?: ("" to null)
        val resolvedName = splitName.trim().takeIf { it.isNotEmpty() } ?: guid ?: return null
        val realm = (itemTable.string("realm")
            ?: itemTable.string("realmName")
            ?: sourceTable?.string("realm")
            ?: splitRealm)?.trim()?.takeIf { it.isNotEmpty() }
        val classToken = itemTable.string("class")
            ?: itemTable.string("className")
            ?: sourceTable?.string("class")
            ?: sourceTable?.string("className")
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(itemTable.int("classId") ?: sourceTable?.int("classId"))

        return CharacterIdentity(
            characterName = resolvedName,
            realm = realm,
            characterGuid = guid,
            wowClass = wowClass
        )
    }

    private fun findOrCreateCharacterAccumulator(
        accumulators: MutableList<MutableCharacterAccumulator>,
        identity: CharacterIdentity
    ): MutableCharacterAccumulator {
        val normName = SavedVariablesIdentity.normalizeCharacterName(identity.characterName)
        val existing = accumulators.firstOrNull { cur ->
            val guidMatches = !identity.characterGuid.isNullOrBlank() &&
                !cur.characterGuid.isNullOrBlank() &&
                cur.characterGuid.equals(identity.characterGuid, ignoreCase = true)
            if (guidMatches) return@firstOrNull true

            val nameMatches = normName.isNotEmpty() &&
                SavedVariablesIdentity.normalizeCharacterName(cur.characterName) == normName
            if (!nameMatches) return@firstOrNull false

            val classConflict = cur.wowClass != null && identity.wowClass != null && cur.wowClass != identity.wowClass
            val guidConflict = !cur.characterGuid.isNullOrBlank() &&
                !identity.characterGuid.isNullOrBlank() &&
                !cur.characterGuid.equals(identity.characterGuid, ignoreCase = true)
            !classConflict && !guidConflict
        }
        if (existing != null) {
            if (existing.characterGuid == null && identity.characterGuid != null) {
                existing.characterGuid = identity.characterGuid
            }
            if (existing.wowClass == null && identity.wowClass != null) {
                existing.wowClass = identity.wowClass
            }
            identity.realm?.let { existing.realmVariants += it }
            return existing
        }

        val keyBase = normName.ifBlank { identity.characterGuid?.lowercase(Locale.ROOT) ?: "unknown" }
        val key = buildString {
            append(keyBase)
            if (identity.wowClass != null) append("|${identity.wowClass.name}")
            else if (!identity.characterGuid.isNullOrBlank() && normName.isNotEmpty()) {
                append("|${identity.characterGuid.lowercase(Locale.ROOT)}")
            }
        }
        return MutableCharacterAccumulator(
            characterKey = key,
            characterName = identity.characterName,
            characterGuid = identity.characterGuid,
            wowClass = identity.wowClass
        ).also { created ->
            identity.realm?.let { created.realmVariants += it }
            accumulators += created
        }
    }

    private fun addMetrics(
        target: MutableMap<String, MutableItemAccumulator>,
        parsedKey: ParsedKeyInfo,
        metrics: ItemMetrics
    ) {
        val acc = target.getOrPut(parsedKey.canonicalKey) {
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
        acc.totalSoldCopper += metrics.soldCopper
        acc.totalSoldCount += metrics.soldCount
        acc.totalBoughtCopper += metrics.boughtCopper
        acc.totalBoughtCount += metrics.boughtCount
        if (metrics.maxSoldCopper > acc.maxSoldCopper) {
            acc.maxSoldCopper = metrics.maxSoldCopper
        }
        acc.successes += metrics.successes
        acc.failures += metrics.failures
    }

    private fun mergeAccumulator(
        target: MutableMap<String, MutableItemAccumulator>,
        canonicalKey: String,
        source: MutableItemAccumulator
    ) {
        val acc = target.getOrPut(canonicalKey) {
            MutableItemAccumulator(
                itemKey = source.itemKey,
                itemId = source.itemId,
                rawName = source.rawName
            )
        }
        if (acc.itemId == null && source.itemId != null) {
            acc.itemId = source.itemId
        }
        if (acc.rawName.isNullOrBlank() && !source.rawName.isNullOrBlank()) {
            acc.rawName = source.rawName
        }
        acc.totalSoldCopper += source.totalSoldCopper
        acc.totalSoldCount += source.totalSoldCount
        acc.totalBoughtCopper += source.totalBoughtCopper
        acc.totalBoughtCount += source.totalBoughtCount
        if (source.maxSoldCopper > acc.maxSoldCopper) {
            acc.maxSoldCopper = source.maxSoldCopper
        }
        acc.successes += source.successes
        acc.failures += source.failures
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
    ) {
        fun toParsedItemStat(): JournalatorParsedItemStat = JournalatorParsedItemStat(
            itemKey = itemKey,
            itemId = itemId,
            rawName = rawName,
            totalSoldCopper = totalSoldCopper,
            totalSoldCount = totalSoldCount,
            totalBoughtCopper = totalBoughtCopper,
            totalBoughtCount = totalBoughtCount,
            maxSoldCopper = maxSoldCopper,
            successes = successes,
            failures = failures
        )
    }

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
