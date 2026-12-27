package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import java.util.TimeZone

/**
 * How much verified history a character and Maru have between them. It only decides which wording he
 * may use. It is never shown, stored, counted down or tied to how often the app is opened.
 */
enum class MaruEase { NEW_HERE, SETTLED, OLD_HANDS }

/** The same slot changing again and again, counted from Sketchbook pages that saw both items. */
data class MaruSlotHabit(
    val slotGroup: String,
    val swaps: Int,
    val lastSwapAtMs: Long,
    /** Time between the last two swaps, so "again" is only said when it really was just now. */
    val lastGapMs: Long,
    val currentItemId: Int,
    val currentItemName: String?
)

/** Something the character has worn through a good part of what Maru has seen, and is still wearing. */
data class MaruFaithfulItem(val itemId: Int, val name: String)

/**
 * What Maru may treat as shared history with one character. Everything comes from verified records;
 * a running joke exists only while the pattern behind it does.
 */
data class MaruFamiliarity(
    val characterKey: String,
    val ease: MaruEase = MaruEase.NEW_HERE,
    val habits: Map<String, MaruSlotHabit> = emptyMap(),
    /** Set when this visit is one of the usual ones. */
    val routine: MaruRoutine? = null,
    val faithfulItem: MaruFaithfulItem? = null,
    /** The level on his first page, once that is a real climb ago. */
    val levelWhenMet: Int? = null,
    private val history: MaruGreetingMemory = MaruGreetingMemory()
) {
    fun habitFor(slot: GearSlot): MaruSlotHabit? = habits[EquipmentTenureRules.slotGroupFor(slot)]

    /** How often he has already teased about this slot, so the joke can move on instead of repeating. */
    fun timesTeasedAbout(slotGroup: String): Int = history.presentations
        .filter { it.characterKey == characterKey && it.variantId.startsWith("habit.$slotGroup.") }
        .sumOf { it.visitCount }

    /** Whether he has mentioned this guildmate's progress before. */
    fun hasMentionedGuildmate(guildKey: String, slug: String): Boolean = history.presentations
        .any { it.eventKey?.startsWith("${MaruEventKeys.GUILD_PREFIX}$guildKey|$slug|") == true }

    companion object {
        private const val ONE_DAY_MS = 24L * 3_600_000L
        const val HABIT_WINDOW_MS = 60L * ONE_DAY_MS
        const val HABIT_MIN_SWAPS = 3
        private const val SETTLED_MOMENTS = 4
        private const val OLD_HANDS_MOMENTS = 14
        private const val REAL_CLIMB_LEVELS = 10

        fun of(
            hero: ForeverCharacter?,
            baseline: CharacterHearthBaseline?,
            memories: List<SketchbookMemoryRecord>,
            keepsakes: List<HearthKeepsakeRecord>,
            tenure: Collection<EquipmentTenureRecord>,
            history: MaruGreetingMemory,
            nowMs: Long,
            marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
            timeZone: TimeZone = TimeZone.getDefault()
        ): MaruFamiliarity {
            if (hero == null) return MaruFamiliarity(characterKey = "")
            val key = CampfireMemory.key(hero)
            val witnessed = memories
                .filter { it.characterKey == key || (it.characterKey.isBlank() && it.characterId == hero.id) }
                .filter { it.evidenceKind == GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION }
                .filterNot(NonMilestoneUtilityItems::isUtilitySwap)
                .distinctBy { it.id }
            val levelsClimbed = baseline
                ?.takeIf { it.characterKey == key && it.firstSeenLevel > 0 }
                ?.let { (hero.level - it.firstSeenLevel).coerceAtLeast(0) }
                ?: 0
            val moments = witnessed.size +
                keepsakes.count { it.characterId == hero.id && !it.isBaselineSighting } +
                tenure.count { it.characterKey == key && it.hasMeaningfulTenure } +
                levelsClimbed / 5
            return MaruFamiliarity(
                characterKey = key,
                ease = when {
                    moments >= OLD_HANDS_MOMENTS -> MaruEase.OLD_HANDS
                    moments >= SETTLED_MOMENTS -> MaruEase.SETTLED
                    else -> MaruEase.NEW_HERE
                },
                habits = habits(witnessed, nowMs, marketItems),
                routine = MaruRoutines.of(history.recentVisits, history.visit?.startedAtEpochMs ?: 0L, timeZone),
                faithfulItem = faithfulItem(hero, tenure.filter { it.characterKey == key }, marketItems),
                levelWhenMet = baseline?.firstSeenLevel?.takeIf { levelsClimbed >= REAL_CLIMB_LEVELS },
                history = history
            )
        }

        private fun faithfulItem(
            hero: ForeverCharacter,
            tenure: List<EquipmentTenureRecord>,
            marketItems: Map<Int, MarketItemSnapshot>
        ): MaruFaithfulItem? = tenure
            .filter { it.isLongServingActive }
            .sortedWith(compareByDescending<EquipmentTenureRecord> { it.durationObservedMs }.thenBy { it.key })
            .firstNotNullOfOrNull { record ->
                hero.equippedItems
                    .firstOrNull { it.itemId == record.itemId && EquipmentTenureRules.slotGroupFor(it.slot) == record.slotGroup }
                    ?.let { ItemDisplayResolver.displayName(it, marketItems) }
                    ?.takeUnless { it.isBlank() || it.startsWith("Item #") }
                    ?.let { MaruFaithfulItem(record.itemId, it) }
            }

        private fun habits(
            witnessed: List<SketchbookMemoryRecord>,
            nowMs: Long,
            marketItems: Map<Int, MarketItemSnapshot>
        ): Map<String, MaruSlotHabit> = witnessed
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.incomingItem != null }
            .filter { nowMs <= 0L || nowMs - it.observedAtEpochMs in 0L..HABIT_WINDOW_MS }
            .groupBy { EquipmentTenureRules.slotGroupFor(it.incomingItem!!.slot) }
            .mapNotNull { (group, pages) ->
                val ordered = pages.sortedBy { it.observedAtEpochMs }
                var swaps = 0
                var countedAt = Long.MIN_VALUE / 2
                var gap = 0L
                ordered.forEach { page ->
                    // Two rings in one sync, or trying things on for an hour, is one change of mind.
                    if (page.observedAtEpochMs - countedAt >= EquipmentTenureRules.DISTINCT_CHECK_IN_GAP_MS) {
                        swaps++
                        gap = page.observedAtEpochMs - countedAt
                        countedAt = page.observedAtEpochMs
                    }
                }
                val latest = ordered.last()
                val item = latest.incomingItem!!
                if (swaps < HABIT_MIN_SWAPS) null else group to MaruSlotHabit(
                    slotGroup = group,
                    swaps = swaps,
                    lastSwapAtMs = latest.observedAtEpochMs,
                    lastGapMs = gap,
                    currentItemId = item.itemId,
                    currentItemName = ItemDisplayResolver.displayName(item, marketItems).takeUnless { it.startsWith("Item #") }
                )
            }
            .toMap()
    }
}
