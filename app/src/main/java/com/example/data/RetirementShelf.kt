package com.example.data

import com.example.domain.ForeverCharacter

/**
 * Gear a character was seen in for a good while and that was still replaced when Maru looked again. It is only a view
 * of the [EquipmentTenureRecord]s, so an item that comes back leaves it by itself.
 */
object RetirementShelf {
    private const val ONE_DAY_MS = 24L * 3_600_000L
    /** He doesn't have something to say every time. */
    const val LINE_GAP_MS = 3L * ONE_DAY_MS
    /** How long before he uses the same words again. Until then he has simply run out. */
    const val LINE_REST_MS = 60L * ONE_DAY_MS

    /** Newest retirement first. */
    fun of(records: Collection<EquipmentTenureRecord>, hero: ForeverCharacter?): List<EquipmentTenureRecord> {
        if (hero == null) return emptyList()
        val characterKey = CampfireMemory.key(hero)
        val worn = hero.equippedItems.mapTo(HashSet()) { EquipmentTenureRules.slotGroupFor(it.slot) to it.itemId }
        return records
            .filter { it.characterKey == characterKey && it.isRetirementConfirmed && it.hasMeaningfulTenure }
            .filterNot { (EquipmentTenureRules.slotGroupFor(it.lastSlot) to it.itemId) in worn }
            .sortedWith(
                compareByDescending<EquipmentTenureRecord> { it.confirmedReplacedAtEpochMs }
                    .thenByDescending { it.lastObservedEpochMs }
                    .thenBy { it.key }
            )
    }

    /** What he says when the player opens the shelf, which is usually nothing. */
    fun line(history: MaruGreetingMemory, nowMs: Long): MaruLine? {
        val pool = MaruDialogue.retirementShelf
        val lastSaid = pool.maxOf { history.lastShownAt(it.id) }
        if (lastSaid > 0L && nowMs - lastSaid < LINE_GAP_MS) return null
        val rested = pool.filter { line ->
            val saidAt = history.lastShownAt(line.id)
            saidAt == 0L || nowMs - saidAt >= LINE_REST_MS
        }
        return if (rested.isEmpty()) null else MaruDialogue.pick(rested, history, "shelf|$nowMs")
    }

    fun record(line: MaruLine, hero: ForeverCharacter, history: MaruGreetingMemory, nowMs: Long) = MaruPresentationRecord(
        characterKey = CampfireMemory.key(hero),
        kind = MaruPresentationKind.REQUESTED,
        variantId = line.id,
        shownAtEpochMs = nowMs,
        visitId = history.visit?.startedAtEpochMs ?: nowMs,
        text = line.text
    )
}
