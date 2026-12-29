package com.example.domain

import java.util.Locale

enum class DropCreatureRank { NORMAL, RARE, ELITE, RARE_ELITE, BOSS }

/** One creature or chest that drops an item, as written in the item database's `source_summary`. */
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
    val isWorldDrop: Boolean = false,
    /** `Chest/object:` sources. The chest name is in [ItemDropSource.creatureName], without a level. */
    val chests: List<ItemDropSource> = emptyList()
)

/**
 * Reads `source_summary` texts such as
 * `Drop: Baron Geddon (lvl 63 boss, Molten Core (raid), 7.84%); Magmadar (...) +2 more | Vendor: ...`
 * or `Chest/object: Chest of The Seven (Blackrock Depths, 25%)`.
 * Parts that are missing stay null, and nothing is guessed.
 */
object ItemSourceSummaryParser {

    private const val DROP_PREFIX = "Drop:"
    private const val WORLD_DROP_PREFIX = "World drop:"
    private const val CHEST_PREFIX = "Chest/object:"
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
        fun sources(prefix: String, isChest: Boolean) = segments
            .filter { it.startsWith(prefix, ignoreCase = true) }
            .flatMap { it.substring(prefix.length).replace(moreSourcesRegex, "").split(';') }
            .mapNotNull { parseSource(it.trim(), isChest) }
        return ItemSourceSummary(
            drops = sources(DROP_PREFIX, isChest = false),
            isWorldDrop = segments.any { it.startsWith(WORLD_DROP_PREFIX, ignoreCase = true) },
            chests = sources(CHEST_PREFIX, isChest = true)
        )
    }

    private fun parseSource(text: String, isChest: Boolean): ItemDropSource? {
        if (text.isBlank()) return null
        val detailStart = trailingParenthesisStart(text)
        val details = detailStart?.let { text.substring(it + 1, text.length - 1) }
        // "Plague Slime (Blue)" is a whole name, so only accept details that look like details.
        val tokens = details?.split(',')?.map { it.trim() }.orEmpty()
        // A chest can name its place without a chance, so a known dungeon or raid counts as a detail too.
        val looksLikeDetails = tokens.any {
            it.startsWith("lvl ") || percentRegex.matches(it) ||
                (isChest && (it.endsWith(RAID_MARK) || DropPlaces.isDungeonOrRaid(it)))
        }
        if (detailStart == null || !looksLikeDetails) {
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

    /** The new Forever dungeons, keyed by [looseKey]. */
    private val newDungeons: Map<String, String> = listOf(
        "The Hall of Thanes",
        "Ruins of Lordaeron",
        "Excavation Site: Wetlands",
        "City of Dalaran",
        "The Drowned City",
        "Krol'dok Stronghold",
        "Alcaz Prison",
        "Blackmaw Hold",
        "The Shaper's Terrace"
    ).associateBy { looseKey(it) }

    /** Ignores case, a leading "The" and straight or curly apostrophes. */
    private fun looseKey(place: String): String =
        place.trim().lowercase(Locale.ROOT).replace('\u2019', '\'').replace('\u2018', '\'').removePrefix("the ")

    private fun dungeonName(place: String): String? =
        dungeons[place.trim().lowercase(Locale.ROOT)] ?: newDungeons[looseKey(place)]

    fun isNewDungeon(place: String): Boolean = looseKey(place) in newDungeons

    fun isDungeonOrRaid(place: String): Boolean =
        dungeonName(place) != null || place.trim().lowercase(Locale.ROOT) in raids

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

    fun displayName(place: String): String = dungeonName(place) ?: place.trim()

    /** Wing and half names used by the curated catalog, to the dungeon the database names. */
    private val wings: Map<String, String> = mapOf(
        "scarlet monastery armory" to "Scarlet Monastery",
        "scarlet monastery cathedral" to "Scarlet Monastery",
        "stratholme live" to "Stratholme",
        "stratholme undead" to "Stratholme",
        "upper blackrock spire" to "Blackrock Spire"
    )

    /** [displayName] of the whole dungeon that [place] belongs to. */
    fun wholeDungeonName(place: String): String = wings[place.trim().lowercase(Locale.ROOT)] ?: displayName(place)

    fun kindOf(source: ItemDropSource): DropPlaceKind {
        val place = source.place?.trim()?.lowercase(Locale.ROOT)
        return when {
            source.isRaid || (place != null && place in raids) -> DropPlaceKind.RAID
            place.isNullOrBlank() -> DropPlaceKind.UNKNOWN
            dungeonName(place) != null -> DropPlaceKind.DUNGEON
            else -> DropPlaceKind.OPEN_WORLD
        }
    }
}
