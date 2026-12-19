package com.example.data

import java.io.StringReader

enum class SavedVariablesFormat(val displayName: String) {
    SYNDICATOR("Syndicator"),
    TRAINER_SPELLS("TrainerSpells"),
    POISE("Poise"),
    JOURNALATOR_STATISTICS("Journalator"),
    AUCTIONATOR("Auctionator"),
    UNKNOWN("Unknown")
}

sealed interface SavedVariablesImportResult {
    val format: SavedVariablesFormat

    data class Syndicator(val data: SyndicatorParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.SYNDICATOR
    }

    data class TrainerSpells(val data: TrainerSpellsParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.TRAINER_SPELLS
    }

    data class Poise(val data: PoiseParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.POISE
    }

    data class JournalatorStatistics(val data: JournalatorStatisticsParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.JOURNALATOR_STATISTICS
    }

    data class Auctionator(val data: AuctionatorParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.AUCTIONATOR
    }

    data class Unsupported(
        val detectedTopLevelKeys: Set<String>,
        val isLegacyMaruBridge: Boolean = false,
        val isIgnoredJournalatorArchive: Boolean = false
    ) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.UNKNOWN
    }
}

/**
 * Auto-detects WoW: Forever SavedVariables `.lua` files (`SYNDICATOR_DATA` / `SYNDICATOR_SUMMARIES`,
 * `TrainerSpells_Global` / `TrainerSpells_Data` / `TrainerSpells_ProfessionData`, `PoiseDB`, and
 * `JOURNALATOR_STATISTICS`, `AUCTIONATOR_PRICE_DATABASE` / `AUCTIONATOR_POSTING_HISTORY`) and routes them to the matching parser. Legacy `MaruBridgeDB` files and
 * compressed `Journalator.lua` (`JOURNALATOR_ARCHIVE` / `JOURNALATOR_CONFIG`) files are flagged as
 * unsupported without crashing.
 */
object SavedVariablesImportRouter {

    private val SYNDICATOR_KEYS = setOf("SYNDICATOR_DATA", "SYNDICATOR_SUMMARIES")
    private val TRAINER_SPELLS_KEYS = setOf(
        "TrainerSpells_Global",
        "TrainerSpells_Data",
        "TrainerSpells_ProfessionData"
    )
    private val POISE_KEYS = setOf("PoiseDB")
    private val JOURNALATOR_STATS_KEYS = setOf("JOURNALATOR_STATISTICS")
    private val AUCTIONATOR_KEYS = setOf(
        AuctionatorLuaParser.PRICE_DATABASE_KEY,
        AuctionatorLuaParser.POSTING_HISTORY_KEY
    )
    private val SUPPORTED_TOP_LEVEL_REGEX = Regex(
        """(?m)^\s*(?:local\s+)?(SYNDICATOR_DATA|SYNDICATOR_SUMMARIES|TrainerSpells_Global|TrainerSpells_Data|TrainerSpells_ProfessionData|PoiseDB|JOURNALATOR_STATISTICS|AUCTIONATOR_PRICE_DATABASE|AUCTIONATOR_POSTING_HISTORY)\s*="""
    )
    private val NON_AUCTIONATOR_SUPPORTED_REGEX = Regex(
        """(?m)^\s*(?:local\s+)?(SYNDICATOR_DATA|SYNDICATOR_SUMMARIES|TrainerSpells_Global|TrainerSpells_Data|TrainerSpells_ProfessionData|PoiseDB|JOURNALATOR_STATISTICS)\s*="""
    )
    private val AUCTIONATOR_TOP_LEVEL_REGEX = Regex(
        """(?m)^\s*(?:local\s+)?(AUCTIONATOR_PRICE_DATABASE|AUCTIONATOR_POSTING_HISTORY)\s*="""
    )

    fun detectFormat(rawLua: String): SavedVariablesFormat {
        if (rawLua.isBlank()) return SavedVariablesFormat.UNKNOWN
        if (isIgnoredJournalatorArchiveOnly(rawLua)) return SavedVariablesFormat.UNKNOWN
        if (isAuctionatorOnlyCandidate(rawLua)) {
            val outcome = runCatching {
                AuctionatorLuaParser.parseStreamWithMeta(StringReader(rawLua))
            }.getOrNull()
            if (outcome?.recognizedAuctionatorKey == true) {
                return SavedVariablesFormat.AUCTIONATOR
            }
        }
        val assignments = runCatching {
            LuaTableReader(rawLua).parseTopLevelAssignments()
        }.getOrElse { return SavedVariablesFormat.UNKNOWN }
        return detectFormatFromKeys(assignments.keys)
    }

    fun parse(rawLua: String): SavedVariablesImportResult {
        if (rawLua.isBlank()) return SavedVariablesImportResult.Unsupported(emptySet())
        val archiveKeys = JournalatorStatisticsLuaParser.detectIgnoredArchiveKeys(rawLua)
        if (archiveKeys.isNotEmpty() && !SUPPORTED_TOP_LEVEL_REGEX.containsMatchIn(rawLua)) {
            return SavedVariablesImportResult.Unsupported(
                detectedTopLevelKeys = archiveKeys,
                isIgnoredJournalatorArchive = true
            )
        }
        if (isAuctionatorOnlyCandidate(rawLua)) {
            val outcome = runCatching {
                AuctionatorLuaParser.parseStreamWithMeta(StringReader(rawLua))
            }.getOrNull()
            if (outcome?.recognizedAuctionatorKey == true) {
                return SavedVariablesImportResult.Auctionator(outcome.result)
            }
        }
        val assignments = runCatching {
            LuaTableReader(rawLua).parseTopLevelAssignments()
        }.getOrElse {
            return SavedVariablesImportResult.Unsupported(
                detectedTopLevelKeys = archiveKeys,
                isIgnoredJournalatorArchive = archiveKeys.isNotEmpty()
            )
        }
        if (assignments.isEmpty()) return SavedVariablesImportResult.Unsupported(emptySet())
        return when (detectFormatFromKeys(assignments.keys)) {
            SavedVariablesFormat.SYNDICATOR ->
                SavedVariablesImportResult.Syndicator(SyndicatorLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.TRAINER_SPELLS ->
                SavedVariablesImportResult.TrainerSpells(TrainerSpellsLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.POISE ->
                SavedVariablesImportResult.Poise(PoiseLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.JOURNALATOR_STATISTICS ->
                SavedVariablesImportResult.JournalatorStatistics(
                    JournalatorStatisticsLuaParser.parseAssignments(
                        assignments = assignments,
                        ignoredArchiveDetected = archiveKeys.isNotEmpty()
                    )
                )
            SavedVariablesFormat.AUCTIONATOR ->
                SavedVariablesImportResult.Auctionator(AuctionatorLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.UNKNOWN -> {
                val isLegacy = assignments.keys.any {
                    it == "MaruBridgeDB" || it.contains("MaruBridge", ignoreCase = true)
                }
                val isArchive = archiveKeys.isNotEmpty() || assignments.keys.any {
                    it == "JOURNALATOR_ARCHIVE" || it == "JOURNALATOR_CONFIG" || it == "JOURNALATOR_LOGS"
                }
                SavedVariablesImportResult.Unsupported(
                    detectedTopLevelKeys = assignments.keys,
                    isLegacyMaruBridge = isLegacy,
                    isIgnoredJournalatorArchive = isArchive
                )
            }
        }
    }

    private fun isIgnoredJournalatorArchiveOnly(rawLua: String): Boolean =
        JournalatorStatisticsLuaParser.detectIgnoredArchiveKeys(rawLua).isNotEmpty() &&
            !SUPPORTED_TOP_LEVEL_REGEX.containsMatchIn(rawLua)

    private fun isAuctionatorOnlyCandidate(rawLua: String): Boolean =
        AUCTIONATOR_TOP_LEVEL_REGEX.containsMatchIn(rawLua) &&
            !NON_AUCTIONATOR_SUPPORTED_REGEX.containsMatchIn(rawLua)

    private fun detectFormatFromKeys(keys: Set<String>): SavedVariablesFormat = when {
        keys.any { it in SYNDICATOR_KEYS } -> SavedVariablesFormat.SYNDICATOR
        keys.any { it in TRAINER_SPELLS_KEYS } -> SavedVariablesFormat.TRAINER_SPELLS
        keys.any { it in POISE_KEYS } -> SavedVariablesFormat.POISE
        keys.any { it in JOURNALATOR_STATS_KEYS } -> SavedVariablesFormat.JOURNALATOR_STATISTICS
        keys.any { it in AUCTIONATOR_KEYS } -> SavedVariablesFormat.AUCTIONATOR
        else -> SavedVariablesFormat.UNKNOWN
    }
}
