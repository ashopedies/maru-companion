package com.example.data

enum class SavedVariablesFormat(val displayName: String) {
    MARU_BRIDGE("MaruBridge"),
    SYNDICATOR("Syndicator"),
    TRAINER_SPELLS("TrainerSpells"),
    POISE("Poise"),
    UNKNOWN("Unknown")
}

sealed interface SavedVariablesImportResult {
    val format: SavedVariablesFormat

    data class MaruBridge(val data: MaruBridgeParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.MARU_BRIDGE
    }

    data class Syndicator(val data: SyndicatorParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.SYNDICATOR
    }

    data class TrainerSpells(val data: TrainerSpellsParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.TRAINER_SPELLS
    }

    data class Poise(val data: PoiseParseResult) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.POISE
    }

    data class Unsupported(val detectedTopLevelKeys: Set<String>) : SavedVariablesImportResult {
        override val format: SavedVariablesFormat = SavedVariablesFormat.UNKNOWN
    }
}

/**
 * Auto-detects WoW: Forever SavedVariables `.lua` files (`MaruBridgeDB`, `SYNDICATOR_DATA` /
 * `SYNDICATOR_SUMMARIES`, `TrainerSpells_Global` / `TrainerSpells_Data` /
 * `TrainerSpells_ProfessionData`, and `PoiseDB`) and routes them to the matching parser.
 */
object SavedVariablesImportRouter {

    private val SYNDICATOR_KEYS = setOf("SYNDICATOR_DATA", "SYNDICATOR_SUMMARIES")
    private val TRAINER_SPELLS_KEYS = setOf(
        "TrainerSpells_Global",
        "TrainerSpells_Data",
        "TrainerSpells_ProfessionData"
    )
    private val POISE_KEYS = setOf("PoiseDB")

    fun detectFormat(rawLua: String): SavedVariablesFormat {
        if (rawLua.isBlank()) return SavedVariablesFormat.UNKNOWN
        val assignments = LuaTableReader(rawLua).parseTopLevelAssignments()
        return detectFormatFromKeys(assignments.keys)
    }

    fun parse(rawLua: String): SavedVariablesImportResult {
        if (rawLua.isBlank()) return SavedVariablesImportResult.Unsupported(emptySet())
        val assignments = LuaTableReader(rawLua).parseTopLevelAssignments()
        if (assignments.isEmpty()) return SavedVariablesImportResult.Unsupported(emptySet())
        return when (detectFormatFromKeys(assignments.keys)) {
            SavedVariablesFormat.SYNDICATOR ->
                SavedVariablesImportResult.Syndicator(SyndicatorLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.TRAINER_SPELLS ->
                SavedVariablesImportResult.TrainerSpells(TrainerSpellsLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.POISE ->
                SavedVariablesImportResult.Poise(PoiseLuaParser.parseAssignments(assignments))
            SavedVariablesFormat.MARU_BRIDGE ->
                SavedVariablesImportResult.MaruBridge(MaruBridgeLuaParser.parse(rawLua))
            SavedVariablesFormat.UNKNOWN -> {
                val fallback = MaruBridgeLuaParser.parse(rawLua)
                if (fallback.characters.isNotEmpty()) {
                    SavedVariablesImportResult.MaruBridge(fallback)
                } else {
                    SavedVariablesImportResult.Unsupported(assignments.keys)
                }
            }
        }
    }

    private fun detectFormatFromKeys(keys: Set<String>): SavedVariablesFormat = when {
        keys.any { it in SYNDICATOR_KEYS } -> SavedVariablesFormat.SYNDICATOR
        keys.any { it in TRAINER_SPELLS_KEYS } -> SavedVariablesFormat.TRAINER_SPELLS
        keys.any { it in POISE_KEYS } -> SavedVariablesFormat.POISE
        keys.any { it == "MaruBridgeDB" || it.contains("MaruBridge", ignoreCase = true) } ->
            SavedVariablesFormat.MARU_BRIDGE
        else -> SavedVariablesFormat.UNKNOWN
    }
}
