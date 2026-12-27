package com.example.data

import java.util.Calendar
import java.util.TimeZone

/** A short story from the guild's own records: one line for the Hall, and the dates behind it for the ledger sheet. */
data class GuildStory(val line: String, val dates: String)

/**
 * Now and then the quiet line tells a story instead of a note. It only reads the Chronicle.
 *
 * Nothing has to be remembered about what was told. Time is cut into rounds of [ROUND_MS]; during the first [TELLING_MS]
 * of a round at most one story is told, and only about something recorded in the round before. A record belongs to one
 * round, so its story can't come back later. Ten days rather than a week, so the telling days move through the week.
 */
object GuildStories {
    private const val DAY_MS = 24L * 3_600_000L
    private const val WEEK_MS = 7L * DAY_MS
    internal const val ROUND_MS = 10L * DAY_MS
    internal const val TELLING_MS = 3L * DAY_MS
    private const val MIN_CLIMB_MS = 3L * WEEK_MS
    private const val MIN_LEVELS = 5
    private const val MIN_SKILL = 75

    private class Told(val priority: Int, val atMs: Long, val slug: String, val story: GuildStory)

    fun storyFor(
        record: GuildChronicleGuildRecord?,
        activeCharacterName: String?,
        alreadyShown: GuildLevelUpEvent?,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): GuildStory? {
        if (record == null || nowMs <= 0L) return null
        anniversary(record.firstObservedEpochMs, nowMs, timeZone)?.let { return it }

        val roundStart = nowMs / ROUND_MS * ROUND_MS
        if (nowMs - roundStart >= TELLING_MS) return null
        val round = roundStart - ROUND_MS until roundStart
        val self = activeCharacterName?.trim()?.takeIf { it.isNotEmpty() }
        val first60 = GuildChronicle.firstRecordedLevel60Event(record)

        return record.events.filter { it.characterSlug != null }.groupBy { it.characterSlug.orEmpty() }
            .flatMap { (slug, events) ->
                val member = record.members[slug]?.takeIf { it.isCurrentlyInRoster } ?: return@flatMap emptyList()
                val isSelf = self != null && (member.characterName.equals(self, true) || slug == GuildLedger.slugify(self))
                val gains = GuildFamiliarity.witnessed(events).currentStay.filter { isDated(it.event) }
                listOfNotNull(
                    first60?.takeIf { it.characterSlug == slug }?.let { firstSixty(it, gains) },
                    if (isSelf) null else firstReturn(member, events),
                    if (isSelf) null else climb(member, gains, round)
                ).filterNot { it.priority != RETURN && isOnScreen(it, gains, alreadyShown) }
            }
            .filter { it.atMs in round }
            .minWithOrNull(compareBy<Told> { it.priority }.thenByDescending { it.atMs }.thenBy { it.slug })
            ?.story
    }

    /** Counts from Maru's first page, never from when the guild began: that isn't known. */
    private fun anniversary(firstPageMs: Long, nowMs: Long, timeZone: TimeZone): GuildStory? {
        if (firstPageMs !in 1L until nowMs) return null
        val thisYear = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }.get(Calendar.YEAR)
        val firstYear = Calendar.getInstance(timeZone).apply { timeInMillis = firstPageMs }.get(Calendar.YEAR)
        // The days after New Year can still belong to a late December anniversary.
        val years = (thisYear - firstYear downTo thisYear - firstYear - 1).firstOrNull { years ->
            val from = Calendar.getInstance(timeZone).apply {
                timeInMillis = firstPageMs
                add(Calendar.YEAR, years)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            years > 0 && nowMs - from in 0L until TELLING_MS
        } ?: return null
        return GuildStory(
            line = "${if (years == 1) "One year" else "$years years"} since my first page on this guild.",
            dates = "First page ${date(firstPageMs)}. The guild may well be older than my notes."
        )
    }

    private fun firstSixty(event: GuildChronicleEvent, gains: List<GuildFamiliarity.Gain>): Told? {
        if (gains.none { it.event.id == event.id }) return null
        val from = gains.filter { it.track == GuildFamiliarity.LEVEL }.minOf { it.from }
        return Told(
            FIRST_SIXTY, event.observedAtEpochMs, event.characterSlug.orEmpty(),
            GuildStory("First 60 I've recorded: ${event.characterName}, up from Lv $from.", "Noted ${date(event.observedAtEpochMs)}.")
        )
    }

    /** Only the first return. Counting how often someone comes and goes is nobody's business. */
    private fun firstReturn(member: GuildChronicleMemberState, events: List<GuildChronicleEvent>): Told? {
        val left = events.singleOrNull { it.kind == GuildChronicleEventKind.MEMBER_LEFT } ?: return null
        val back = events.singleOrNull {
            it.kind == GuildChronicleEventKind.MEMBER_JOINED && it.observedAtEpochMs > left.observedAtEpochMs
        } ?: return null
        if (!isDated(left) || !isDated(back)) return null
        return Told(
            RETURN, back.observedAtEpochMs, member.characterSlug,
            GuildStory("${member.characterName} is back on the roster. I kept the page.", "Noted ${date(back.observedAtEpochMs)}.")
        )
    }

    /**
     * Splits each track into chapters of at least three weeks and a fair stretch of progress. A chapter is told once, when
     * it closes, and the next one starts from there, so the same levels are never told twice.
     */
    private fun climb(member: GuildChronicleMemberState, gains: List<GuildFamiliarity.Gain>, round: LongRange): Told? =
        gains.groupBy { it.track }.mapNotNull { (track, steps) ->
            val isLevel = track == GuildFamiliarity.LEVEL
            var closed: Told? = null
            var from = 0
            var startMs = 0L
            var highest = 0
            steps.forEach { step ->
                // One climb can be several events, and two phones' notes can overlap.
                if (step.to <= highest) return@forEach
                val atMs = step.event.observedAtEpochMs
                if (startMs == 0L) {
                    startMs = atMs
                    from = maxOf(step.from, highest)
                }
                highest = step.to
                if (atMs - startMs < MIN_CLIMB_MS || highest - from < (if (isLevel) MIN_LEVELS else MIN_SKILL)) return@forEach
                if (atMs in round) {
                    val what = if (isLevel) "Lv" else step.event.professionName.orEmpty()
                    closed = Told(
                        CLIMB, atMs, member.characterSlug,
                        GuildStory(
                            "${member.characterName}, $what $from to $highest across ${(atMs - startMs) / WEEK_MS} weeks of notes.",
                            "First gain noted ${date(startMs)}, the latest of these ${date(atMs)}."
                        )
                    )
                }
                startMs = 0L
            }
            closed
        }.maxByOrNull { it.atMs }

    /** The level-up strip below the Hall may be showing the same moment. */
    private fun isOnScreen(told: Told, gains: List<GuildFamiliarity.Gain>, shown: GuildLevelUpEvent?): Boolean =
        shown != null && shown.characterSlug == told.slug && gains.any {
            it.track == GuildFamiliarity.LEVEL && it.event.observedAtEpochMs == told.atMs && it.to == shown.toLevel
        }

    /** Migrated entries can carry a stand-in date, so they never make a story. */
    private fun isDated(event: GuildChronicleEvent): Boolean =
        event.evidence == GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION &&
            event.source != GuildChronicleObservationSource.LEGACY_MIGRATION &&
            event.observedAtEpochMs > 0L

    private fun date(epochMs: Long): String = HearthCompanion.formatHearthShortDate(epochMs)

    private const val FIRST_SIXTY = 0
    private const val RETURN = 1
    private const val CLIMB = 2
}
