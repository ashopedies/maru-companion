package com.example.data

import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import kotlin.math.roundToInt

/**
 * Single character entry extracted from `Attune_DB.toons` in `Attune.lua` SavedVariables.
 *
 * `Attune_DB.toons` is typically keyed by character name only (no realm or region field is stored
 * in standard Forever 16001-52 saves, though optional `realm`, `region`, or `"Name-Realm"` keys are
 * preserved when present). Step keys inside [doneSteps] and [nextSteps] are opaque `"<chainId>-<stepId>"`
 * pairs that require verified Attune addon definitions before titles, level/faction gates, or
 * prerequisites can be trusted.
 */
data class AttuneToonRecord(
    val tableKey: String,
    val name: String,
    val guild: String = "",
    val wowClass: WowClass? = null,
    val rawClass: String? = null,
    val level: Int = 0,
    val faction: WowFaction? = null,
    val rawFaction: String? = null,
    val race: String = "",
    val realm: String? = null,
    val region: WowRegion? = null,
    val ownerRaw: Int? = null,
    val surveyEpochSec: Long = 0L,
    val addonVersion: String = "",
    val attunedPercentages: Map<String, Int> = emptyMap(),
    val doneSteps: Set<String> = emptySet(),
    val nextSteps: Set<String> = emptySet(),
    val skippedChains: Set<String> = emptySet()
) {
    /** True when Attune explicitly marked this record as the player's own character (`owner = 1`). */
    val isExplicitOwner: Boolean
        get() = ownerRaw == 1

    /** True when Attune explicitly marked this record as a surveyed guildmate (`owner = 0`). */
    val isSurveyedNonOwner: Boolean
        get() = ownerRaw == 0
}

/**
 * Parsed result of reading `Attune.lua` (`Attune_DB`) as pure data (never executing Lua).
 */
data class AttuneParseResult(
    val addonVersion: String? = null,
    val websiteUrl: String? = null,
    val toons: List<AttuneToonRecord> = emptyList(),
    val isRecognized: Boolean = false
) {
    fun toSnapshot(syncedAtMs: Long): AttuneSnapshot = AttuneSnapshot(
        addonVersion = addonVersion,
        websiteUrl = websiteUrl,
        toons = toons,
        syncedAtMs = syncedAtMs
    )
}

/**
 * Device-local persisted snapshot of the latest usable `Attune.lua` import.
 */
data class AttuneSnapshot(
    val addonVersion: String? = null,
    val websiteUrl: String? = null,
    val toons: List<AttuneToonRecord> = emptyList(),
    val syncedAtMs: Long = 0L
) {
    val hasUsableData: Boolean
        get() = toons.isNotEmpty()
}

/**
 * Pure-data parser for WoW: Forever `Attune.lua` (`Attune_DB`) SavedVariables.
 *
 * Exposes [parseAssignments] so [SavedVariablesImportRouter] parses each linked file once per sync.
 */
object AttuneLuaParser {

    private const val TOP_LEVEL_KEY = "Attune_DB"

    fun parse(rawLua: String): AttuneParseResult {
        if (rawLua.isBlank()) return AttuneParseResult()
        val assignments = runCatching {
            LuaTableReader(rawLua).parseTopLevelAssignments()
        }.getOrElse { return AttuneParseResult() }
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): AttuneParseResult {
        val root = assignments[TOP_LEVEL_KEY] as? LuaValue.Table
            ?: return AttuneParseResult()

        val addonVersion = root.string("version")?.trim()?.takeIf { it.isNotEmpty() }
        val websiteUrl = root.string("websiteUrl")?.trim()?.takeIf { it.isNotEmpty() }
        val toonsTable = root.table("toons")
            ?: return AttuneParseResult(
                addonVersion = addonVersion,
                websiteUrl = websiteUrl,
                toons = emptyList(),
                isRecognized = true
            )

        val toons = mutableListOf<AttuneToonRecord>()
        toonsTable.entries().forEach { (toonKey, toonVal) ->
            val tableKey = toonKey.toString().trim()
            val toonTable = toonVal as? LuaValue.Table ?: return@forEach
            val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(tableKey)
            val name = toonTable.string("name")?.trim()?.takeIf { it.isNotEmpty() } ?: keyName
            if (name.isBlank()) return@forEach

            val guild = toonTable.string("guild")?.trim().orEmpty()
            val rawClass = toonTable.string("class")?.trim()?.takeIf { it.isNotEmpty() }
            val wowClass = SavedVariablesIdentity.parseClassOrNull(rawClass)
            val level = toonTable.int("level")?.takeIf { it > 0 } ?: 0
            val rawFaction = toonTable.string("faction")?.trim()?.takeIf { it.isNotEmpty() }
            val faction = SavedVariablesIdentity.parseFactionOrNull(rawFaction)
            val race = toonTable.string("race")?.trim().orEmpty()
            val realm = toonTable.string("realm")?.trim()?.takeIf { it.isNotEmpty() } ?: keyRealm
            val region = SavedVariablesIdentity.parseRegionOrNull(toonTable.string("region"))
                ?: inferRegionFromRealm(realm)
            val ownerRaw = toonTable.int("owner")
            val surveyEpochSec = toonTable.long("survey")?.takeIf { it > 0L } ?: 0L
            val toonVersion = toonTable.string("version")?.trim().orEmpty()

            val attunedPercentages = linkedMapOf<String, Int>()
            toonTable.table("attuned")?.entries()?.forEach { (k, v) ->
                val chainId = k.toString().trim()
                val pct = parseAttunedPercentage(v)
                if (chainId.isNotEmpty() && pct != null) {
                    attunedPercentages[chainId] = pct.coerceIn(0, 100)
                }
            }

            val doneSteps = linkedSetOf<String>()
            toonTable.table("done")?.entries()?.forEach { (k, v) ->
                val stepKey = k.toString().trim()
                if (stepKey.isNotEmpty() && isRecordedFlag(v)) {
                    doneSteps += stepKey
                }
            }

            val nextSteps = linkedSetOf<String>()
            toonTable.table("next")?.entries()?.forEach { (k, v) ->
                val stepKey = k.toString().trim()
                if (stepKey.isNotEmpty() && isRecordedFlag(v)) {
                    nextSteps += stepKey
                }
            }

            val skippedChains = linkedSetOf<String>()
            toonTable.table("skip")?.entries()?.forEach { (k, v) ->
                val chainId = k.toString().trim()
                if (chainId.isNotEmpty() && isRecordedFlag(v)) {
                    skippedChains += chainId
                }
            }

            toons += AttuneToonRecord(
                tableKey = tableKey.ifBlank { name },
                name = name,
                guild = guild,
                wowClass = wowClass,
                rawClass = rawClass,
                level = level,
                faction = faction,
                rawFaction = rawFaction,
                race = race,
                realm = realm,
                region = region,
                ownerRaw = ownerRaw,
                surveyEpochSec = surveyEpochSec,
                addonVersion = toonVersion,
                attunedPercentages = attunedPercentages,
                doneSteps = doneSteps,
                nextSteps = nextSteps,
                skippedChains = skippedChains
            )
        }

        return AttuneParseResult(
            addonVersion = addonVersion,
            websiteUrl = websiteUrl,
            toons = toons,
            isRecognized = true
        )
    }

    private fun inferRegionFromRealm(realm: String?): WowRegion? {
        val raw = realm?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            Regex("""\bEU\d*\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> WowRegion.EU
            Regex("""\bUS\d*\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> WowRegion.US
            else -> null
        }
    }

    private fun parseAttunedPercentage(value: LuaValue): Int? = when (value) {
        is LuaValue.Bool -> if (value.value) 100 else 0
        is LuaValue.Num -> value.value.roundToInt()
        is LuaValue.Str -> {
            val trimmed = value.value.trim()
            when {
                trimmed.equals("true", ignoreCase = true) -> 100
                trimmed.equals("false", ignoreCase = true) -> 0
                else -> trimmed.toDoubleOrNull()?.roundToInt()
            }
        }
        LuaValue.Nil, is LuaValue.Table -> null
    }

    private fun isRecordedFlag(value: LuaValue): Boolean = when (value) {
        is LuaValue.Bool -> value.value
        is LuaValue.Num -> value.value > 0.0
        is LuaValue.Str -> {
            val trimmed = value.value.trim()
            trimmed.equals("true", ignoreCase = true) ||
                (trimmed.toDoubleOrNull()?.let { it > 0.0 } == true)
        }
        LuaValue.Nil, is LuaValue.Table -> false
    }
}
