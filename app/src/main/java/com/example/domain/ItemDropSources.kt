package com.example.domain

import java.util.Locale

enum class DropCreatureRank { NORMAL, RARE, ELITE, RARE_ELITE, BOSS }

/** One creature that drops an item, as written in the item database's `source_summary`. */
data class ItemDropSource(
    val creatureName: String,
    val minLevel: Int? = null,
    val maxLevel: Int? = null,
    val rank: DropCreatureRank = DropCreatureRank.NORMAL,
    val place: String? = null,
    val isRaid: Boolean = false,
    val dropPct: Double? = null,
    /** Kills behind [dropPct]. Only recorded Forever drops have them. */
    val sampleKills: Int? = null,
    val isForeverVerified: Boolean = false
) {
    /** "57", "56-57", or null when the level is unknown. */
    fun levelLabel(): String? = when {
        minLevel == null -> null
        maxLevel == null || maxLevel == minLevel -> "$minLevel"
        else -> "$minLevel-$maxLevel"
    }
}

data class ItemSourceSummary(
    val drops: List<ItemDropSource> = emptyList(),
    val isWorldDrop: Boolean = false
)

/**
 * Reads `source_summary` texts such as
 * `Drop: Baron Geddon (lvl 63 boss, Molten Core (raid), 7.84%); Magmadar (...) +2 more | Vendor: ...`.
 * Parts that are missing stay null, and nothing is guessed.
 */
object ItemSourceSummaryParser {

    private const val DROP_PREFIX = "Drop:"
    private const val WORLD_DROP_PREFIX = "World drop:"
    private const val RAID_MARK = "(raid)"
    private val moreSourcesRegex = Regex("""\s*\+\d+ more$""")
    private val percentRegex = Regex("""^(\d+(?:\.\d+)?)%$""")
    private val levelRegex = Regex("""^lvl (\d+)(?:-(\d+))?\b\s*""")
    private val ranks = mapOf(
        "boss" to DropCreatureRank.BOSS,
        "rare elite" to DropCreatureRank.RARE_ELITE,
        "elite" to DropCreatureRank.ELITE,
        "rare" to DropCreatureRank.RARE
    )

    fun parse(summary: String): ItemSourceSummary {
        val segments = summary.split('|').map { it.trim() }
        return ItemSourceSummary(
            drops = segments
                .filter { it.startsWith(DROP_PREFIX, ignoreCase = true) }
                .flatMap { it.substring(DROP_PREFIX.length).replace(moreSourcesRegex, "").split(';') }
                .mapNotNull { parseDrop(it.trim()) },
            isWorldDrop = segments.any { it.startsWith(WORLD_DROP_PREFIX, ignoreCase = true) }
        )
    }

    private fun parseDrop(text: String): ItemDropSource? {
        if (text.isBlank()) return null
        val detailStart = trailingParenthesisStart(text)
        val details = detailStart?.let { text.substring(it + 1, text.length - 1) }
        // "Plague Slime (Blue)" is a whole name, so only accept details that look like details.
        val tokens = details?.split(',')?.map { it.trim() }.orEmpty()
        if (detailStart == null || tokens.none { it.startsWith("lvl ") || percentRegex.matches(it) }) {
            return ItemDropSource(creatureName = text)
        }
        val name = text.substring(0, detailStart).trim()
        if (name.isBlank()) return null

        var source = ItemDropSource(creatureName = name)
        for (token in tokens) {
            val percent = percentRegex.matchEntire(token)
            source = when {
                token.isBlank() -> source
                percent != null -> source.copy(dropPct = percent.groupValues[1].toDoubleOrNull())
                token.startsWith("lvl ") -> {
                    val level = levelRegex.find(token)
                    val rankText = if (level != null) token.substring(level.range.last + 1) else token.substringAfterLast(' ')
                    val min = level?.groupValues?.get(1)?.toIntOrNull()
                    source.copy(
                        minLevel = min,
                        maxLevel = level?.groupValues?.get(2)?.toIntOrNull() ?: min,
                        rank = ranks[rankText.trim().lowercase(Locale.ROOT)] ?: DropCreatureRank.NORMAL
                    )
                }
                else -> source.copy(
                    place = token.removeSuffix(RAID_MARK).trim().takeIf { it.isNotBlank() },
                    isRaid = token.endsWith(RAID_MARK)
                )
            }
        }
        return source
    }

    /** Index of the "(" that belongs to a ")" at the very end of [text]. */
    private fun trailingParenthesisStart(text: String): Int? {
        if (!text.endsWith(')')) return null
        var depth = 0
        for (index in text.indices.reversed()) {
            when (text[index]) {
                ')' -> depth++
                '(' -> if (--depth == 0) return index
            }
        }
        return null
    }
}

internal enum class DropPlaceKind { DUNGEON, RAID, OPEN_WORLD, UNKNOWN }

/** The WoW Forever dungeons and raids. Every other named place counts as open world. */
internal object DropPlaces {

    /** Database spelling (lower case) to the name shown in the app. */
    private val dungeons: Map<String, String> = listOf(
        "Ragefire Chasm",
        "Wailing Caverns",
        "Deadmines",
        "Shadowfang Keep",
        "Blackfathom Deeps",
        "Stormwind Stockade",
        "Gnomeregan",
        "Razorfen Kraul",
        "Scarlet Monastery",
        "Razorfen Downs",
        "Uldaman",
        "Zul'Farrak",
        "Maraudon",
        "Sunken Temple",
        "Blackrock Depths",
        "Blackrock Spire",
        "Dire Maul",
        "Stratholme",
        "Scholomance"
    ).associateBy { it.lowercase(Locale.ROOT) } + mapOf(
        "the deadmines" to "Deadmines",
        "the stockade" to "Stormwind Stockade"
    )

    /** Needed because a few rows name a raid without its "(raid)" mark. */
    private val raids: Set<String> = setOf(
        "molten core",
        "onyxia's lair",
        "blackwing lair",
        "zul'gurub",
        "ruins of ahn'qiraj",
        "ahn'qiraj temple",
        "naxxramas"
    )

    fun displayName(place: String): String = dungeons[place.trim().lowercase(Locale.ROOT)] ?: place.trim()

    fun kindOf(source: ItemDropSource): DropPlaceKind {
        val place = source.place?.trim()?.lowercase(Locale.ROOT)
        return when {
            source.isRaid || (place != null && place in raids) -> DropPlaceKind.RAID
            place.isNullOrBlank() -> DropPlaceKind.UNKNOWN
            place in dungeons -> DropPlaceKind.DUNGEON
            else -> DropPlaceKind.OPEN_WORLD
        }
    }
}
