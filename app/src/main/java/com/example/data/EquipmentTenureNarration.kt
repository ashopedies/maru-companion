package com.example.data

/**
 * Turns an [EquipmentTenureRecord] into sentences that claim no more than its snapshots show.
 * Used for Maru's local lines and, through them, for anything quoted to Gemini.
 */
internal object EquipmentTenureNarration {

    private const val ONE_DAY_MS = 24L * 3_600_000L

    /** e.g. "I first noted Ravager on Toren at level 37 and last saw it on at level 44 (3 check-ins)." */
    fun sightings(record: EquipmentTenureRecord, shortName: String): String {
        val start = if (record.wasPresentAtBaseline) {
            "${record.itemName} was already on $shortName when I first noted it at level ${record.firstObservedLevel}"
        } else {
            "I first noted ${record.itemName} on $shortName at level ${record.firstObservedLevel}"
        }
        val days = record.durationObservedMs / ONE_DAY_MS
        val end = when {
            record.levelsObservedSpan > 0 -> " and last saw it on at level ${record.lastObservedLevel}"
            days > 0 -> " and last saw it on $days ${if (days == 1L) "day" else "days"} later"
            else -> ""
        }
        val count = record.distinctObservationCount
        val between = if (record.returnCount > 0) " It came off and went back on in between." else ""
        return "$start$end ($count ${if (count == 1) "check-in" else "check-ins"}).$between"
    }

    /** How much of it Maru saw, from first look to last, e.g. "Seen across 23 days · Lv 37 to 44". */
    fun span(record: EquipmentTenureRecord): String {
        val days = record.durationObservedMs / ONE_DAY_MS
        return listOfNotNull(
            if (days > 0) "Seen across $days ${if (days == 1L) "day" else "days"}" else null,
            if (record.levelsObservedSpan > 0) {
                "Lv ${record.firstObservedLevel} to ${record.lastObservedLevel}"
            } else {
                "Lv ${record.lastObservedLevel}"
            },
            if (record.returnCount > 0) "came off and went back on in between" else null
        ).joinToString(" · ")
    }

    /** The first and last look. Gear that was already on at the first one has no known start. */
    fun dates(record: EquipmentTenureRecord): String {
        val first = HearthCompanion.formatHearthShortDate(record.firstObservedEpochMs)
        val last = HearthCompanion.formatHearthShortDate(record.lastObservedEpochMs)
        return if (record.wasPresentAtBaseline) {
            "Already on when first noted, $first · Last seen on $last"
        } else {
            "First noted $first · Last seen on $last"
        }
    }

    /** What is known about its replacement. One sighting is reported as exactly that. */
    fun replacement(record: EquipmentTenureRecord): String {
        val newName = record.replacedByItemName
        val lookedOnce = if (newName != null) "$newName was in its place at" else "It was gone by"
        return if (record.isRetirementConfirmed) {
            val later = record.laterReplacementCheckIns
            "$lookedOnce level ${record.replacedAtLevel ?: record.lastObservedLevel}, " +
                "and ${record.itemName} was still off at $later later ${if (later == 1) "check-in" else "check-ins"}."
        } else {
            "$lookedOnce my last look. One swap isn't a goodbye, so I'm keeping its page open."
        }
    }
}
