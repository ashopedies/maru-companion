package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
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

/** A weapon that is new in the notes, and an earlier one of the same kind that has a place on the [RetirementShelf]. */
data class MaruWeaponEcho(val newItemId: Int, val newSinceMs: Long, val retired: EquipmentTenureRecord)

/** A milestone Maru saw happen between two looks, a few weeks ago. */
data class MaruPastMilestone(
    val page: SketchbookMemoryRecord,
    /** Everything this event may have been called before, so it is recognised however it was told. */
    val eventKeys: List<String>,
    val level: Int? = null,
    val profession: String? = null
)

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
    val weaponEcho: MaruWeaponEcho? = null,
    /** Newest first. Whether one has been brought up already is for [MaruVisitDirector] to check. */
    val pastMilestones: List<MaruPastMilestone> = emptyList(),
    private val history: MaruGreetingMemory = MaruGreetingMemory()
) {
    fun habitFor(slot: GearSlot): MaruSlotHabit? = habits[EquipmentTenureRules.slotGroupFor(slot)]

    /** Whether this character has heard this stage of a running joke. It only moves on when the count does. */
    fun hasHeardJoke(variantId: String, nowMs: Long): Boolean = history.presentations.any {
        it.characterKey == characterKey && it.variantId == variantId && nowMs - it.shownAtEpochMs < HABIT_WINDOW_MS
    }

    /** Whether he has mentioned this guildmate's progress before. */
    fun hasMentionedGuildmate(guildKey: String, slug: String): Boolean = history.presentations
        .any { it.eventKey?.startsWith("${MaruEventKeys.GUILD_PREFIX}$guildKey|$slug|") == true }

    companion object {
        private const val ONE_DAY_MS = 24L * 3_600_000L
        const val HABIT_WINDOW_MS = 60L * ONE_DAY_MS
        const val HABIT_MIN_SWAPS = 3
        /** How long a weapon counts as new. */
        const val NEW_WEAPON_MS = 14L * ONE_DAY_MS
        /** "A few weeks", which is what he says. */
        const val PAST_MILESTONE_MIN_MS = 21L * ONE_DAY_MS
        const val PAST_MILESTONE_MAX_MS = 42L * ONE_DAY_MS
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
                weaponEcho = weaponEcho(hero, key, witnessed.filter { it.characterKey == key }, tenure, nowMs),
                pastMilestones = pastMilestones(hero, key, witnessed.filter { it.characterKey == key }, nowMs),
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

        private fun weaponEcho(
            hero: ForeverCharacter,
            key: String,
            witnessed: List<SketchbookMemoryRecord>,
            tenure: Collection<EquipmentTenureRecord>,
            nowMs: Long
        ): MaruWeaponEcho? {
            val shelf = RetirementShelf.of(tenure, hero)
            if (shelf.isEmpty()) return null
            // An off hand may hold a shield, and these classes keep a relic where others have a bow or a wand.
            val hasRelic = hero.wowClass in setOf(WowClass.PALADIN, WowClass.SHAMAN, WowClass.DRUID)
            val weaponSlots = if (hasRelic) setOf(GearSlot.MAIN_HAND) else setOf(GearSlot.MAIN_HAND, GearSlot.RANGED)
            return witnessed
                .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.incomingItem?.slot in weaponSlots }
                .filter { nowMs - it.observedAtEpochMs in 0L..NEW_WEAPON_MS }
                .sortedByDescending { it.observedAtEpochMs }
                .firstNotNullOfOrNull { page ->
                    val weapon = page.incomingItem!!
                    val isWorn = hero.equippedItems.any { it.slot == weapon.slot && it.itemId == weapon.itemId }
                    // An old friend coming back, or moving over from the other hand, is not a new weapon.
                    val isNew = tenure.any {
                        it.key == EquipmentTenureTracker.recordKey(key, weapon.slot, weapon.itemId) &&
                            !it.wasPresentAtBaseline && it.returnCount == 0 && it.firstObservedEpochMs >= page.observedAtEpochMs
                    }
                    if (!isWorn || !isNew) return@firstNotNullOfOrNull null
                    shelf.firstOrNull {
                        it.lastSlot == weapon.slot && !it.itemName.startsWith("Item #") &&
                            // The one it took the place of gets a proper farewell instead.
                            (it.confirmedReplacedAtEpochMs ?: Long.MAX_VALUE) < page.observedAtEpochMs
                    }?.let { MaruWeaponEcho(weapon.itemId, page.observedAtEpochMs, it) }
                }
        }

        private fun pastMilestones(
            hero: ForeverCharacter,
            key: String,
            witnessed: List<SketchbookMemoryRecord>,
            nowMs: Long
        ): List<MaruPastMilestone> = witnessed
            .filter { nowMs - it.observedAtEpochMs in PAST_MILESTONE_MIN_MS..PAST_MILESTONE_MAX_MS }
            .sortedByDescending { it.observedAtEpochMs }
            .mapNotNull { page ->
                when (page.kind) {
                    SketchbookMemoryKind.LEVEL_UP -> LivingCompanionEngine.crossedMilestone(page.oldLevel ?: 0, page.newLevel ?: 0)
                        ?.takeIf { hero.level >= it }
                        // Going from 39 to 41 is one event under two names: the page's level and the keepsake's.
                        ?.let { MaruPastMilestone(page, listOf(MaruEventKeys.level(key, it), MaruEventKeys.memory(page)).distinct(), level = it) }
                    SketchbookMemoryKind.PROFESSION_MILESTONE -> page.professionName?.trim()
                        ?.takeIf { it.isNotEmpty() && MaruEventKeys.professionTier(page) >= 300 }
                        ?.let { MaruPastMilestone(page, listOf(MaruEventKeys.memory(page)), profession = it) }
                    else -> null
                }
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
