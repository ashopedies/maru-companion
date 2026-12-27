package com.example.data

import com.example.domain.GearSlot

/**
 * The single interpretation of "how long has this item been around" used everywhere in the app.
 *
 * Two features need it: [EquipmentTenureTracker], which keeps a persistent record per item from
 * complete Armory snapshots, and [MaruRemembersEngine], which reads older Sketchbook pages. Both ask
 * these rules which slots belong together, what counts as a separate sighting and when a run of
 * sightings is worth mentioning, so they can't disagree about the same item.
 *
 * Maru only ever sees snapshots. Nothing here implies uninterrupted use between two of them.
 */
object EquipmentTenureRules {

    const val WEAPON_GROUP = "WEAPON"

    const val MIN_SIGHTINGS = 2
    const val LONG_SERVING_LEVEL_SPAN = 5
    const val MODERATE_LEVEL_SPAN = 3
    const val LONG_SERVING_DURATION_MS = 14L * 24L * 3_600_000L
    const val REPEATED_SIGHTING_DURATION_MS = 7L * 24L * 3_600_000L
    const val MODERATE_DURATION_MS = 5L * 24L * 3_600_000L

    /** Syncing again within this gap, without a level gained, is the same visit and not new evidence. */
    const val DISTINCT_CHECK_IN_GAP_MS = 12L * 3_600_000L

    private val RINGS = setOf(GearSlot.FINGER1, GearSlot.FINGER2)
    private val TRINKETS = setOf(GearSlot.TRINKET1, GearSlot.TRINKET2)
    private val WEAPONS = setOf(GearSlot.MAIN_HAND, GearSlot.OFF_HAND)

    /** Slots an item can move between while still being worn. */
    fun slotFamily(slot: GearSlot): Set<GearSlot> = when (slot) {
        in RINGS -> RINGS
        in TRINKETS -> TRINKETS
        in WEAPONS -> WEAPONS
        else -> setOf(slot)
    }

    fun slotGroupFor(slot: GearSlot): String = when (slot) {
        in RINGS -> "FINGER"
        in TRINKETS -> "TRINKET"
        in WEAPONS -> WEAPON_GROUP
        else -> slot.name
    }

    /** Rings and trinkets have two equal slots. A main hand and an off hand do different jobs. */
    fun hasEqualSlots(slot: GearSlot): Boolean = slot in RINGS || slot in TRINKETS

    fun isDistinctCheckIn(gainedLevel: Boolean, elapsedMs: Long): Boolean =
        gainedLevel || elapsedMs >= DISTINCT_CHECK_IN_GAP_MS

    fun isMeaningful(sightings: Int, levelSpan: Int, durationMs: Long): Boolean =
        sightings >= MIN_SIGHTINGS && (
            levelSpan >= LONG_SERVING_LEVEL_SPAN ||
                durationMs >= LONG_SERVING_DURATION_MS ||
                (sightings > MIN_SIGHTINGS && durationMs >= REPEATED_SIGHTING_DURATION_MS) ||
                (levelSpan >= MODERATE_LEVEL_SPAN && durationMs >= MODERATE_DURATION_MS)
            )
}
