package com.example.data

import java.util.TimeZone
import kotlin.math.abs

/** When the player tends to sit down by the fire. */
data class MaruRoutine(val kind: Kind, val partOfDay: PartOfDay) {
    enum class Kind { SAME_HOUR, SAME_WEEKDAY }
    enum class PartOfDay { MORNING, DAY, EVENING, NIGHT }
}

/**
 * Recognises that this visit is one of the usual ones, from when earlier visits began. That is all it knows: not
 * whether anyone played, and nothing about visits that didn't happen, so a broken routine is simply no routine.
 */
object MaruRoutines {
    private const val MINUTE_MS = 60_000L
    private const val DAY_MS = 24L * 60L * MINUTE_MS
    private const val WEEK_DAYS = 7
    private const val SAME_TIME_MS = 75L * MINUTE_MS
    private const val HOUR_WINDOW_DAYS = 21
    private const val WEEKDAY_WINDOW_DAYS = 28
    private const val MIN_DAYS = 6
    private const val MIN_SPREAD_DAYS = 7
    private const val MIN_WEEKS = 3

    fun of(visitStarts: List<Long>, visitStartedAtMs: Long, timeZone: TimeZone = TimeZone.getDefault()): MaruRoutine? {
        if (visitStartedAtMs <= 0L) return null
        fun local(ms: Long) = ms + timeZone.getOffset(ms)
        val now = local(visitStartedAtMs)
        // How many days ago each visit was, counted from this time of day, and whether it was at this time of day.
        val earlier = visitStarts.filter { it in 1 until visitStartedAtMs }.map { start ->
            val ago = now - local(start)
            val days = ((ago + DAY_MS / 2) / DAY_MS).toInt()
            days to (abs(ago - days * DAY_MS) <= SAME_TIME_MS)
        }.filter { (days, _) -> days in 1..WEEKDAY_WINDOW_DAYS }
        val daysAtThisTime = earlier.filter { it.second }.mapTo(sortedSetOf()) { it.first }
        val partOfDay = when ((now.mod(DAY_MS) / (60L * MINUTE_MS)).toInt()) {
            in 5..11 -> MaruRoutine.PartOfDay.MORNING
            in 12..16 -> MaruRoutine.PartOfDay.DAY
            in 17..21 -> MaruRoutine.PartOfDay.EVENING
            else -> MaruRoutine.PartOfDay.NIGHT
        }

        val (sameWeekday, otherDays) = daysAtThisTime.partition { it % WEEK_DAYS == 0 }
        if (sameWeekday.size >= MIN_WEEKS && otherDays.size <= sameWeekday.size) {
            return MaruRoutine(MaruRoutine.Kind.SAME_WEEKDAY, partOfDay)
        }

        val recent = earlier.filter { it.first <= HOUR_WINDOW_DAYS }
        val recentDays = daysAtThisTime.filter { it <= HOUR_WINDOW_DAYS }
        val isUsual = recentDays.size >= MIN_DAYS &&
            recentDays.last() - recentDays.first() >= MIN_SPREAD_DAYS &&
            recentDays.size * 2 >= recent.map { it.first }.distinct().size &&
            // Someone who looks in at all hours has no usual hour.
            recent.count { it.second } * 3 >= recent.size
        return if (isUsual) MaruRoutine(MaruRoutine.Kind.SAME_HOUR, partOfDay) else null
    }
}
