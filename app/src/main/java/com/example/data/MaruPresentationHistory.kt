package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * What Maru has actually said, kept apart from what actually happened.
 *
 * Sketchbook pages, keepsakes and equipment tenure are the facts. The records here only say which of
 * those facts Maru has already mentioned, in which words, to which character and whether the player
 * answered. They live inside [MaruGreetingMemory], so there is one history to persist, transfer and merge.
 * Nothing here is ever evidence: no line may cite a presentation as proof that something happened.
 */
enum class MaruPresentationKind(
    /** Lower wins. */
    val rank: Int,
    /** Uses up the visit's single unprompted line. */
    val isPrimary: Boolean,
    /** How many visits an unanswered line may be offered in before Maru drops it. */
    val maxVisits: Int = 1
) {
    MAJOR_MILESTONE(0, true, maxVisits = Int.MAX_VALUE),
    FAREWELL(1, true, maxVisits = 2),
    PROGRESS(2, true, maxVisits = 2),
    NOTICE(3, true, maxVisits = 2),
    GUILD(4, true),
    RETURN(5, true),
    CALLBACK(6, true),
    AMBIENT(7, true),
    SILENCE(8, true),

    /** Answer to a deliberate sync that found nothing new. */
    SYNC_REPLY(9, true),

    /** Something the player asked to hear. */
    REQUESTED(10, false),
    TAP_REPLY(11, false);

    val isQuiet: Boolean
        get() = this == AMBIENT || this == SILENCE || this == SYNC_REPLY
}

data class MaruPresentationRecord(
    val characterKey: String,
    val kind: MaruPresentationKind,
    /** Which wording was used. */
    val variantId: String,
    val shownAtEpochMs: Long,
    /** The visit it was last shown in, identified by when that visit began. */
    val visitId: Long,
    /** Canonical identity of the event behind the line, or null for remarks about nothing in particular. */
    val eventKey: String? = null,
    /** Other events this line also covered, e.g. the farewell inside a gear change. */
    val relatedEventKeys: List<String> = emptyList(),
    /** The raw key the UI acknowledges with. */
    val sourceKey: String? = null,
    val ideaGroup: String? = null,
    val text: String? = null,
    val linkedMemoryId: String? = null,
    val linkedKeepsakeId: String? = null,
    val visitCount: Int = 1,
    val acknowledgedAtEpochMs: Long? = null
) {
    val isAcknowledged: Boolean
        get() = acknowledgedAtEpochMs != null

    internal val identity: String
        get() = when {
            eventKey != null -> "event|$characterKey|$eventKey"
            kind == MaruPresentationKind.SILENCE -> "silence|$characterKey"
            else -> "line|$variantId"
        }

    internal fun covers(keys: Collection<String>): Boolean =
        (eventKey != null && eventKey in keys) || relatedEventKeys.any { it in keys }

    /** Guild news is about somebody else, so hearing it on one character counts for all of them. */
    internal fun isAudibleTo(characterKey: String): Boolean =
        this.characterKey == characterKey || eventKey?.startsWith(MaruEventKeys.GUILD_PREFIX) == true
}

/**
 * One sitting by the fire. It ends only after a real absence, so rotating, switching tabs, reading a
 * message or a quick restart all stay in the same visit. Moved by app lifecycle events, never by a timer.
 */
data class MaruVisitState(
    val startedAtEpochMs: Long,
    val lastActiveEpochMs: Long,
    val previousEndedAtEpochMs: Long? = null
) {
    /** The app is leaving the screen; however long this sitting was, the absence starts now. */
    fun paused(nowMs: Long): MaruVisitState =
        if (nowMs > lastActiveEpochMs) copy(lastActiveEpochMs = nowMs) else this

    companion object {
        const val NEW_VISIT_GAP_MS = 30L * 60L * 1000L

        fun resume(current: MaruVisitState?, nowMs: Long, fallbackPreviousMs: Long? = null): MaruVisitState = when {
            current == null -> MaruVisitState(nowMs, nowMs, fallbackPreviousMs?.takeIf { it in 1 until nowMs })
            nowMs - current.lastActiveEpochMs >= NEW_VISIT_GAP_MS ->
                MaruVisitState(nowMs, nowMs, current.lastActiveEpochMs)
            nowMs > current.lastActiveEpochMs -> current.copy(lastActiveEpochMs = nowMs)
            else -> current
        }
    }
}

/**
 * One name per real event. The arrival card, the companion's observations, Sketchbook pages and
 * keepsakes each had their own key for the same level or the same pair of boots, which is how an
 * acknowledged event used to come back in different words.
 */
object MaruEventKeys {
    const val GUILD_PREFIX = "guild|"

    /** Names a Sketchbook page by its id, which never changes, even when a character id does. */
    const val PAGE_PREFIX = "page|"

    /** Something that reminded him of something else. There is no observation behind it, so its words are kept as said. */
    const val ASSOCIATION_PREFIX = "association|"

    /** A character key is id|region|ruleset|faction|name. */
    private const val CHARACTER_KEY_PARTS = 5
    private val PROFESSION_TIERS = listOf(300, 225, 150, 75)

    fun level(characterKey: String, level: Int) = "level|$characterKey|$level"

    /** Everything put on between two looks is one event, however many pieces changed. */
    fun gear(characterKey: String, observedAtMs: Long) = "gear|$characterKey|$observedAtMs"

    fun retirement(characterKey: String, itemId: Int, replacedAtMs: Long) = "retire|$characterKey|$itemId|$replacedAtMs"

    fun profession(characterKey: String, name: String, tier: Int) =
        "prof|$characterKey|${name.trim().lowercase(Locale.ROOT)}|$tier"

    fun guildLevel(guildKey: String, slug: String, level: Int) = "$GUILD_PREFIX$guildKey|$slug|$level"

    fun weaponEcho(characterKey: String, newItemId: Int, newSinceMs: Long, retiredItemId: Int) =
        "${ASSOCIATION_PREFIX}weapon|$characterKey|$newItemId|$newSinceMs|$retiredItemId"

    fun recall(milestoneKey: String) = "${ASSOCIATION_PREFIX}recall|$milestoneKey"

    fun professionTier(page: SketchbookMemoryRecord): Int {
        val new = page.newSkill ?: 0
        return PROFESSION_TIERS.firstOrNull { new >= it && (page.oldSkill ?: 0) < it } ?: new
    }

    fun memory(page: SketchbookMemoryRecord): String {
        val owner = page.characterKey
        return when {
            page.kind == SketchbookMemoryKind.LEVEL_UP && page.newLevel != null -> level(owner, page.newLevel)
            page.kind == SketchbookMemoryKind.GEAR_CHANGE && page.incomingItem != null ->
                gear(owner, page.observedAtEpochMs)
            page.kind == SketchbookMemoryKind.PROFESSION_MILESTONE && !page.professionName.isNullOrBlank() ->
                profession(owner, page.professionName, professionTier(page))
            else -> "$PAGE_PREFIX${page.id}"
        }
    }

    fun keepsake(characterKey: String, keepsake: HearthKeepsakeRecord): String {
        val level = LEVEL_KEEPSAKES[keepsake.kind]
        val profession = keepsake.professionName
        return when {
            level != null -> level(characterKey, level)
            !profession.isNullOrBlank() && keepsake.kind.name.endsWith("_300") -> profession(characterKey, profession, 300)
            else -> "keepsake|${keepsake.id}"
        }
    }

    /** Maps any acknowledgement ever saved, including ones from before this history existed. */
    fun fromAcknowledgement(rawKey: String): String {
        val parts = rawKey.split('|')
        fun owner(from: Int) = parts.subList(from, from + CHARACTER_KEY_PARTS).joinToString("|")
        return when {
            (parts[0] == "level_milestone" || parts[0] == "level") && parts.size == CHARACTER_KEY_PARTS + 3 ->
                parts[CHARACTER_KEY_PARTS + 1].toIntOrNull()?.let { level(owner(1), it) }
            parts[0] == "companion" && parts.getOrNull(1) == "level" && parts.size == CHARACTER_KEY_PARTS + 3 ->
                parts.last().substringAfter("->").toIntOrNull()?.let { level(owner(2), it) }
            parts[0] == "gear" && parts.size == CHARACTER_KEY_PARTS + 4 ->
                parts[CHARACTER_KEY_PARTS + 1].toLongOrNull()?.let { gear(owner(1), it) }
            parts[0] == "guild_level" && parts.size >= 5 -> parts.last().toIntOrNull()?.let { to ->
                guildLevel(parts.subList(1, parts.size - 3).joinToString("|"), parts[parts.size - 3], to)
            }
            else -> null
        } ?: rawKey
    }

    private val LEVEL_KEEPSAKES = mapOf(
        HearthKeepsakeKind.LEVEL_10_SIGNPOST to 10,
        HearthKeepsakeKind.LEVEL_20_SATCHEL to 20,
        HearthKeepsakeKind.LEVEL_30_LANTERN to 30,
        HearthKeepsakeKind.LEVEL_40_BRIDLE to 40,
        HearthKeepsakeKind.LEVEL_50_ASTROLABE to 50,
        HearthKeepsakeKind.LEVEL_55_PENNANT to 55,
        HearthKeepsakeKind.LEVEL_60_CREST to 60
    )
}

internal object MaruPresentations {
    /** Events and small talk are bounded separately so chatting to Maru never pushes out a milestone. */
    const val MAX_EVENTS = 60
    const val MAX_LINES = 120
    const val MAX_TEXT_CHARS = 240

    fun bounded(records: Collection<MaruPresentationRecord>): List<MaruPresentationRecord> {
        val (events, lines) = records.sortedBy { it.shownAtEpochMs }.partition { it.eventKey != null }
        return (events.takeLast(MAX_EVENTS) + lines.takeLast(MAX_LINES)).sortedBy { it.shownAtEpochMs }
    }

    fun add(existing: List<MaruPresentationRecord>, shown: MaruPresentationRecord): List<MaruPresentationRecord> {
        val clean = shown.copy(text = shown.text?.take(MAX_TEXT_CHARS))
        val before = existing.firstOrNull { it.identity == clean.identity } ?: return bounded(existing + clean)
        // Seeing the same news twice in one sitting is one telling. Hearing it unprompted after asking still counts.
        val nowUnprompted = clean.kind.isPrimary && !before.kind.isPrimary
        if (before.eventKey != null && before.visitId == clean.visitId && !nowUnprompted) return existing
        val next = if (before.eventKey == null) {
            clean
        } else {
            clean.copy(
                relatedEventKeys = (before.relatedEventKeys + clean.relatedEventKeys).distinct(),
                visitCount = before.visitCount + 1,
                acknowledgedAtEpochMs = before.acknowledgedAtEpochMs
            )
        }
        return bounded(existing.filterNot { it.identity == clean.identity } + next)
    }

    fun acknowledge(existing: List<MaruPresentationRecord>, rawKey: String, nowMs: Long): List<MaruPresentationRecord> {
        val canonical = MaruEventKeys.fromAcknowledgement(rawKey)
        return existing.map { record ->
            val matches = record.sourceKey == rawKey || record.eventKey == canonical
            if (matches && !record.isAcknowledged) record.copy(acknowledgedAtEpochMs = nowMs) else record
        }
    }

    fun merge(a: List<MaruPresentationRecord>, b: List<MaruPresentationRecord>): List<MaruPresentationRecord> =
        bounded(
            (a + b).groupBy { it.identity }.values.map { same ->
                same.maxBy { it.shownAtEpochMs }.copy(
                    visitCount = same.maxOf { it.visitCount },
                    acknowledgedAtEpochMs = same.mapNotNull { it.acknowledgedAtEpochMs }.maxOrNull()
                )
            }
        )

    fun remap(records: List<MaruPresentationRecord>, remapKey: (String) -> String): List<MaruPresentationRecord> {
        fun remapEvent(key: String) = if (key.startsWith(MaruEventKeys.PAGE_PREFIX)) key else remapKey(key)
        return merge(
            records.map { record ->
                record.copy(
                    characterKey = remapKey(record.characterKey),
                    eventKey = record.eventKey?.let(::remapEvent),
                    relatedEventKeys = record.relatedEventKeys.map(::remapEvent),
                    sourceKey = record.sourceKey?.let(remapKey),
                    linkedKeepsakeId = record.linkedKeepsakeId?.let(remapKey)
                )
            },
            emptyList()
        )
    }

    fun encode(records: List<MaruPresentationRecord>): JSONArray = JSONArray().apply {
        bounded(records).forEach { r ->
            put(
                JSONObject()
                    .put("char", r.characterKey)
                    .put("kind", r.kind.name)
                    .put("variant", r.variantId)
                    .put("shownAt", r.shownAtEpochMs)
                    .put("visit", r.visitId)
                    .put("visits", r.visitCount)
                    .putOpt("event", r.eventKey)
                    .putOpt("related", r.relatedEventKeys.takeIf { it.isNotEmpty() }?.let { JSONArray(it) })
                    .putOpt("source", r.sourceKey)
                    .putOpt("idea", r.ideaGroup)
                    .putOpt("text", r.text)
                    .putOpt("memoryId", r.linkedMemoryId)
                    .putOpt("keepsakeId", r.linkedKeepsakeId)
                    .putOpt("ackAt", r.acknowledgedAtEpochMs)
            )
        }
    }

    /** Skips anything unreadable: losing one remembered line is better than losing the store. */
    fun decode(array: JSONArray?): List<MaruPresentationRecord> {
        if (array == null) return emptyList()
        fun JSONObject.text(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
        return bounded(
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val related = o.optJSONArray("related")
                MaruPresentationRecord(
                    characterKey = o.optString("char"),
                    kind = MaruPresentationKind.entries.firstOrNull { it.name == o.optString("kind") } ?: return@mapNotNull null,
                    variantId = o.text("variant") ?: return@mapNotNull null,
                    shownAtEpochMs = o.optLong("shownAt").takeIf { it > 0L } ?: return@mapNotNull null,
                    visitId = o.optLong("visit"),
                    eventKey = o.text("event"),
                    relatedEventKeys = if (related == null) emptyList() else {
                        (0 until related.length()).mapNotNull { related.optString(it).takeIf(String::isNotBlank) }
                    },
                    sourceKey = o.text("source"),
                    ideaGroup = o.text("idea"),
                    text = o.text("text")?.take(MAX_TEXT_CHARS),
                    linkedMemoryId = o.text("memoryId"),
                    linkedKeepsakeId = o.text("keepsakeId"),
                    visitCount = o.optInt("visits", 1).coerceAtLeast(1),
                    acknowledgedAtEpochMs = o.optLong("ackAt").takeIf { it > 0L }
                )
            }
        )
    }

    fun encodeVisit(visit: MaruVisitState): JSONObject = JSONObject()
        .put("startedAt", visit.startedAtEpochMs)
        .put("lastActiveAt", visit.lastActiveEpochMs)
        .putOpt("previousEndedAt", visit.previousEndedAtEpochMs)

    fun decodeVisit(json: JSONObject?): MaruVisitState? {
        val started = json?.optLong("startedAt")?.takeIf { it > 0L } ?: return null
        return MaruVisitState(
            startedAtEpochMs = started,
            lastActiveEpochMs = json.optLong("lastActiveAt").coerceAtLeast(started),
            previousEndedAtEpochMs = json.optLong("previousEndedAt").takeIf { it > 0L }
        )
    }
}
