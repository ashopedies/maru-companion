package com.example.data

import androidx.compose.runtime.Immutable
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import org.json.JSONObject

/**
 * What Maru's snapshots say about one item on one character.
 *
 * Holds observations only: when the item was first and last seen, how many separate check-ins showed
 * it, and whether something else has since been seen in its place. It never claims uninterrupted use
 * or an acquisition date.
 *
 * Ring, trinket and weapon slots share a [slotGroup], so moving an item between them keeps its history.
 */
@Immutable
data class EquipmentTenureRecord(
    val key: String,
    val characterKey: String,
    val characterId: String,
    val slotGroup: String,
    val lastSlot: GearSlot,
    val itemId: Int,
    val itemName: String,
    val firstObservedLevel: Int,
    val lastObservedLevel: Int,
    val firstObservedEpochMs: Long,
    val lastObservedEpochMs: Long,
    val distinctObservationCount: Int = 1,
    /** When something else was first seen in this item's place. One sighting can still be a loan or a mistake. */
    val confirmedReplacedAtEpochMs: Long? = null,
    val replacedAtLevel: Int? = null,
    val replacedByItemId: Int? = null,
    val replacedByItemName: String? = null,
    /** Already equipped when Maru first noted it, so its real start is unknown. */
    val wasPresentAtBaseline: Boolean = false,
    /** Separate later check-ins that still showed it replaced. */
    val laterReplacementCheckIns: Int = 0,
    /** Times it came back after being replaced. */
    val returnCount: Int = 0,
    /** The last sighting that counted as a separate check-in; null on records written before this was tracked. */
    val lastCheckInEpochMs: Long? = null,
    /** Blizzard's own profile timestamp for the last sighting, used to recognise an unchanged profile. */
    val sourceUpdatedEpochMs: Long? = null,
    /** Character spec when this item was last observed; `"unknown"` on legacy records without one. */
    val spec: String = EquipmentTenureRules.UNKNOWN_SPEC,
    /** Every concrete spec it was seen worn in, with the last sighting in each. Read it through [wornSpecs]. */
    val specLastWornEpochMs: Map<String, Long> = emptyMap()
) {
    /** [specLastWornEpochMs], including the single [spec] that older records were saved with. */
    val wornSpecs: Map<String, Long>
        get() {
            val last = EquipmentTenureRules.normalizeSpec(spec)
            return if (!EquipmentTenureRules.isKnownSpec(last) || last in specLastWornEpochMs) {
                specLastWornEpochMs
            } else {
                specLastWornEpochMs + (last to lastObservedEpochMs)
            }
        }

    val levelsObservedSpan: Int
        get() = (lastObservedLevel - firstObservedLevel).coerceAtLeast(0)

    val durationObservedMs: Long
        get() = (lastObservedEpochMs - firstObservedEpochMs).coerceAtLeast(0L)

    /** Something else was in its place when Maru last looked. */
    val isRetired: Boolean
        get() = confirmedReplacedAtEpochMs != null

    /** Still replaced at a later, separate check-in. Only this supports calling the item retired. */
    val isRetirementConfirmed: Boolean
        get() = isRetired && laterReplacementCheckIns > 0

    val isLongServingActive: Boolean
        get() = !isRetired && hasMeaningfulTenure

    val isSignificantRetirement: Boolean
        get() = isRetired && hasMeaningfulTenure

    val hasMeaningfulTenure: Boolean
        get() = !NonMilestoneUtilityItems.isUtilityItem(itemId, itemName) &&
            EquipmentTenureRules.isMeaningful(distinctObservationCount, levelsObservedSpan, durationObservedMs)
}

data class EquipmentTenureUpdateResult(
    val updatedRecords: Map<String, EquipmentTenureRecord>,
    /** Items with meaningful history that were first seen replaced in this snapshot. */
    val newlyRetiredLongServing: List<EquipmentTenureRecord> = emptyList(),
    /**
     * Items Maru has never noted before that went into a slot with nothing ordinary in it: an empty
     * slot, or one that last held a fishing pole or riding trinket. There is nothing to compare them to.
     */
    val unpairedArrivals: List<EquippedSlotItem> = emptyList()
)

object EquipmentTenureTracker {

    private const val MAX_STORED_RECORDS_PER_CHARACTER = 80

    /** Below this the previous snapshot is too thin to trust that a slot was really empty. */
    private const val MIN_TRUSTED_EQUIPPED_COUNT = 6
    private const val MAX_BELIEVABLE_EMPTY_SLOT_FILLS = 2

    fun slotGroupFor(slot: GearSlot): String = EquipmentTenureRules.slotGroupFor(slot)

    fun recordKey(characterKey: String, slot: GearSlot, itemId: Int): String =
        "$characterKey|${slotGroupFor(slot)}|$itemId"

    /**
     * Updates equipment tenure strictly from a complete, non-partial character snapshot.
     *
     * Nothing changes for partial, out-of-order or unchanged imports, and characters never mix. An
     * item only counts as replaced when an ordinary item that wasn't there before now sits in its
     * place: not when it moved to its partner slot, not when the slot is merely empty, and not while
     * a fishing pole or riding trinket is in the way.
     *
     * @param previousHero the last trusted snapshot, observed at [previousObservedAtEpochMs]. Any item
     *   in it that has no record yet is written down first, so characters synced before this history
     *   existed keep what they were wearing even if it was replaced by the first new sync.
     * @param sketchbookMemories pages that may show an earlier sighting of those items.
     * @param sourceUpdatedAtEpochMs Blizzard's own profile timestamp, when the Armory supplies one.
     */
    fun observeSnapshot(
        existing: Map<String, EquipmentTenureRecord>,
        hero: ForeverCharacter,
        previousHero: ForeverCharacter? = null,
        observedAtEpochMs: Long,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        isPartialSnapshot: Boolean = false,
        missingFields: List<String> = emptyList(),
        isInitialBaseline: Boolean = false,
        previousObservedAtEpochMs: Long = 0L,
        sketchbookMemories: List<SketchbookMemoryRecord> = emptyList(),
        sourceUpdatedAtEpochMs: Long? = null
    ): EquipmentTenureUpdateResult {
        val unchanged = EquipmentTenureUpdateResult(existing)
        if (observedAtEpochMs <= 0L || isPartialSnapshot) return unchanged
        if (missingFields.any { it.contains("Equipment", ignoreCase = true) }) return unchanged
        val equipped = hero.equippedItems.filter { it.itemId > 0 }
        if (equipped.isEmpty()) return unchanged

        val charKey = CampfireMemory.key(hero)
        val prior = previousHero?.takeIf { CampfireMemory.key(it) == charKey }
        if (prior != null && (isPartialEquipmentSnapshot(prior, hero) || hero.level < prior.level)) return unchanged

        val records = normalizeRecords(existing) { it.characterKey == charKey }.toMutableMap()
        fun ownRecords() = records.values.filter { it.characterKey == charKey }
        if (ownRecords().any { it.lastObservedEpochMs > observedAtEpochMs || it.lastObservedLevel > hero.level }) return unchanged

        val hadRecords = ownRecords().isNotEmpty()
        val currentSpec = EquipmentTenureRules.normalizeSpec(hero.spec)
        val previousSpec = prior?.let { EquipmentTenureRules.normalizeSpec(it.spec) }
        val isCheckInSpecSwap = prior != null && EquipmentTenureRules.isSpecSwap(previousSpec, currentSpec)
        val sourceStamp = sourceUpdatedAtEpochMs?.takeIf { it > 0L }
        val ordinary = equipped.filterNot(NonMilestoneUtilityItems::isUtilityItem).distinctBy { recordKey(charKey, it.slot, it.itemId) }
        val isSameProfileAgain = sourceStamp != null && ordinary.isNotEmpty() && ordinary.all { item ->
            records[recordKey(charKey, item.slot, item.itemId)].let { rec ->
                rec != null && !rec.isRetired && rec.lastSlot == item.slot &&
                    rec.sourceUpdatedEpochMs == sourceStamp && rec.lastObservedLevel == hero.level &&
                    EquipmentTenureRules.normalizeSpec(rec.spec) == currentSpec
            }
        }
        if (isSameProfileAgain) return EquipmentTenureUpdateResult(if (records == existing) existing else records)

        if (prior != null && previousObservedAtEpochMs in 1L until observedAtEpochMs) {
            recordUnseenPriorItems(records, prior, charKey, previousObservedAtEpochMs, marketItems, sketchbookMemories)
        }
        val before = ownRecords().associateBy { it.key }
        val specLastUsed = mutableMapOf<String, Long>()
        before.values.forEach { rec ->
            rec.wornSpecs.forEach { (spec, at) -> specLastUsed[spec] = maxOf(specLastUsed[spec] ?: 0L, at) }
        }
        fun isOtherSpecGear(rec: EquipmentTenureRecord) =
            EquipmentTenureRules.isSpecSwap(rec.spec, currentSpec) && currentSpec !in rec.wornSpecs
        /** Belongs only to other specs, at least one of which was in use recently enough to come back to. */
        fun isProtected(rec: EquipmentTenureRecord) = isOtherSpecGear(rec) && rec.wornSpecs.keys.any {
            observedAtEpochMs - (specLastUsed[it] ?: 0L) < EquipmentTenureRules.SPEC_PROTECTION_MS
        }
        val priorItems = prior?.equippedItems.orEmpty().filter { it.itemId > 0 }
        val priorKeys = if (prior != null) {
            priorItems.mapTo(mutableSetOf()) { recordKey(charKey, it.slot, it.itemId) }
        } else {
            before.values.filterNot { it.isRetired }.mapTo(mutableSetOf()) { it.key }
        }

        // 1. Later check-ins that still show an earlier replacement (never confirmed on or across a spec swap).
        val equippedKeys = equipped.mapTo(mutableSetOf()) { recordKey(charKey, it.slot, it.itemId) }
        val occupantBySlot = equipped.associateBy { it.slot }
        if (!isCheckInSpecSwap) {
            before.values.filter {
                it.isRetired && it.key !in equippedKeys && !isProtected(it)
            }.forEach { rec ->
                val occupant = occupantBySlot[rec.lastSlot] ?: return@forEach
                if (NonMilestoneUtilityItems.isUtilityItem(occupant)) return@forEach
                val replacedAt = rec.confirmedReplacedAtEpochMs ?: return@forEach
                val isLaterCheckIn = EquipmentTenureRules.isDistinctCheckIn(
                    gainedLevel = rec.laterReplacementCheckIns == 0 && hero.level > (rec.replacedAtLevel ?: hero.level),
                    elapsedMs = observedAtEpochMs - maxOf(replacedAt, rec.lastCheckInEpochMs ?: replacedAt)
                )
                if (observedAtEpochMs > replacedAt && isLaterCheckIn) {
                    records[rec.key] = rec.copy(
                        laterReplacementCheckIns = (rec.laterReplacementCheckIns + 1).coerceAtMost(999),
                        lastCheckInEpochMs = observedAtEpochMs
                    )
                }
            }
        }

        // 2. Everything equipped now. Enchants don't matter, and utility gear never gets a record.
        val startsUnknown = isInitialBaseline || (prior == null && !hadRecords)
        ordinary.forEach { item ->
            val key = recordKey(charKey, item.slot, item.itemId)
            val name = resolveName(item, marketItems)
            val cur = before[key]
            records[key] = if (cur == null) {
                newRecord(
                    charKey = charKey,
                    hero = hero,
                    item = item,
                    name = name,
                    observedAtEpochMs = observedAtEpochMs,
                    wasPresentAtBaseline = startsUnknown || key in priorKeys
                ).copy(sourceUpdatedEpochMs = sourceStamp)
            } else {
                refreshed(cur, hero, item, name, observedAtEpochMs, sourceStamp, currentSpec)
            }
        }

        // On a spec swap, keep records for the new spec's worn items so the next check-in compares
        // cleanly, but never retire anything or emit unpaired arrivals from the swap.
        if (isCheckInSpecSwap) {
            return EquipmentTenureUpdateResult(
                updatedRecords = prunePerCharacter(records, charKey)
            )
        }

        // 3. Items that something new has taken the place of (skip gear that belongs to another spec still in use).
        fun isNewcomerTo(rec: EquipmentTenureRecord, item: EquippedSlotItem): Boolean {
            if (NonMilestoneUtilityItems.isUtilityItem(item)) return false
            val key = recordKey(charKey, item.slot, item.itemId)
            if (key !in priorKeys || (records[key]?.firstObservedEpochMs ?: 0L) > rec.lastObservedEpochMs) return true
            // Gear of an abandoned spec gives way to what the current spec wears there, however old that
            // is, unless both were on together when the item was last seen.
            val lastSpec = EquipmentTenureRules.normalizeSpec(rec.spec)
            return isOtherSpecGear(rec) && before[key]?.wornSpecs?.get(lastSpec) != rec.wornSpecs[lastSpec]
        }
        val missing = before.values
            .filter {
                !it.isRetired && it.key !in equippedKeys && it.lastObservedEpochMs < observedAtEpochMs &&
                    !isProtected(it)
            }
            .sortedWith(compareBy({ it.lastSlot.ordinal }, { -it.lastObservedEpochMs }, { it.itemId }))
        val replacements = mutableMapOf<String, EquippedSlotItem>()
        missing.forEach { rec ->
            occupantBySlot[rec.lastSlot]?.takeIf { isNewcomerTo(rec, it) }?.let { replacements[rec.key] = it }
        }
        missing.filter { it.key !in replacements }.forEach { rec ->
            // Its partner slid into this slot, as when rings [A, B] become [B, C]: the newcomer is next door.
            val occupant = occupantBySlot[rec.lastSlot]?.takeUnless(NonMilestoneUtilityItems::isUtilityItem) ?: return@forEach
            val slidOver = before[recordKey(charKey, occupant.slot, occupant.itemId)]?.lastSlot.let { it != null && it != rec.lastSlot }
            if (!slidOver && !isOtherSpecGear(rec)) return@forEach
            val takenSlots = replacements.values.mapTo(mutableSetOf()) { it.slot }
            EquipmentTenureRules.slotFamily(rec.lastSlot)
                .mapNotNull { occupantBySlot[it] }
                .firstOrNull { it.slot !in takenSlots && isNewcomerTo(rec, it) }
                ?.let { replacements[rec.key] = it }
        }
        val newlyRetiredLongServing = mutableListOf<EquipmentTenureRecord>()
        replacements.forEach { (key, replacement) ->
            val replaced = before.getValue(key).copy(
                confirmedReplacedAtEpochMs = observedAtEpochMs,
                replacedAtLevel = hero.level,
                replacedByItemId = replacement.itemId,
                replacedByItemName = resolveName(replacement, marketItems),
                laterReplacementCheckIns = 0,
                lastCheckInEpochMs = observedAtEpochMs
            )
            records[key] = replaced
            if (replaced.isSignificantRetirement) newlyRetiredLongServing += replaced
        }

        return EquipmentTenureUpdateResult(
            updatedRecords = prunePerCharacter(records, charKey),
            newlyRetiredLongServing = newlyRetiredLongServing,
            unpairedArrivals = findUnpairedArrivals(ordinary, priorItems, charKey, before.keys, sketchbookMemories)
        )
    }

    /** Writes down previously equipped items that have no record yet, dated to when they were really seen. */
    private fun recordUnseenPriorItems(
        records: MutableMap<String, EquipmentTenureRecord>,
        prior: ForeverCharacter,
        charKey: String,
        priorObservedAtEpochMs: Long,
        marketItems: Map<Int, MarketItemSnapshot>,
        memories: List<SketchbookMemoryRecord>
    ) {
        val pages = memories
            .filter { it.characterKey == charKey && it.observedAtEpochMs in 1L..priorObservedAtEpochMs }
            .sortedBy { it.observedAtEpochMs }
        prior.equippedItems
            .filter { it.itemId > 0 && !NonMilestoneUtilityItems.isUtilityItem(it) }
            .forEach { item ->
                val key = recordKey(charKey, item.slot, item.itemId)
                if (key in records) return@forEach
                val record = newRecord(
                    charKey = charKey,
                    hero = prior,
                    item = item,
                    name = resolveName(item, marketItems),
                    observedAtEpochMs = priorObservedAtEpochMs,
                    wasPresentAtBaseline = true
                )
                val arrival = findRecordedArrival(pages, item)
                records[key] = if (arrival == null) {
                    record
                } else {
                    val levelThen = pages
                        .lastOrNull { it.kind == SketchbookMemoryKind.LEVEL_UP && it.newLevel != null && it.observedAtEpochMs <= arrival.observedAtEpochMs }
                        ?.newLevel
                        ?.coerceAtMost(prior.level)
                    val isSeparate = EquipmentTenureRules.isDistinctCheckIn(
                        gainedLevel = levelThen != null && levelThen < prior.level,
                        elapsedMs = priorObservedAtEpochMs - arrival.observedAtEpochMs
                    )
                    record.copy(
                        firstObservedLevel = levelThen ?: record.firstObservedLevel,
                        firstObservedEpochMs = arrival.observedAtEpochMs,
                        distinctObservationCount = if (isSeparate) 2 else 1,
                        wasPresentAtBaseline = false
                    )
                }
            }
    }

    /** The page on which [item] was last put on, unless a later page shows it coming off again. */
    private fun findRecordedArrival(pages: List<SketchbookMemoryRecord>, item: EquippedSlotItem): SketchbookMemoryRecord? {
        val family = EquipmentTenureRules.slotFamily(item.slot)
        var arrival: SketchbookMemoryRecord? = null
        pages.filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && !NonMilestoneUtilityItems.isUtilitySwap(it) }.forEach { page ->
            fun shows(other: EquippedSlotItem?) = other != null && other.itemId == item.itemId && other.slot in family
            if (shows(page.incomingItem)) arrival = arrival ?: page else if (shows(page.outgoingItem)) arrival = null
        }
        return arrival
    }

    private fun findUnpairedArrivals(
        ordinary: List<EquippedSlotItem>,
        priorItems: List<EquippedSlotItem>,
        charKey: String,
        knownKeys: Set<String>,
        memories: List<SketchbookMemoryRecord>
    ): List<EquippedSlotItem> {
        if (priorItems.isEmpty()) return emptyList()
        val priorBySlot = priorItems.associateBy { it.slot }
        val seenOnPages = memories.filter { it.characterKey == charKey }
            .flatMapTo(mutableSetOf()) { listOfNotNull(it.incomingItem?.itemId, it.outgoingItem?.itemId) }
        val neverNoted = ordinary.filter {
            recordKey(charKey, it.slot, it.itemId) !in knownKeys && it.itemId !in seenOnPages
        }
        val behindUtility = neverNoted.filter { NonMilestoneUtilityItems.isUtilityItem(priorBySlot[it.slot]) }
        val intoEmptySlots = neverNoted.filter { it.slot !in priorBySlot }
        // Many slots filling at once means the earlier snapshot was incomplete, not that everything is new.
        val emptySlotsAreBelievable = priorItems.size >= MIN_TRUSTED_EQUIPPED_COUNT &&
            intoEmptySlots.size <= MAX_BELIEVABLE_EMPTY_SLOT_FILLS
        return behindUtility + if (emptySlotsAreBelievable) intoEmptySlots else emptyList()
    }

    private fun newRecord(
        charKey: String,
        hero: ForeverCharacter,
        item: EquippedSlotItem,
        name: String,
        observedAtEpochMs: Long,
        wasPresentAtBaseline: Boolean
    ) = EquipmentTenureRecord(
        key = recordKey(charKey, item.slot, item.itemId),
        characterKey = charKey,
        characterId = hero.id,
        slotGroup = slotGroupFor(item.slot),
        lastSlot = item.slot,
        itemId = item.itemId,
        itemName = name,
        firstObservedLevel = hero.level,
        lastObservedLevel = hero.level,
        firstObservedEpochMs = observedAtEpochMs,
        lastObservedEpochMs = observedAtEpochMs,
        wasPresentAtBaseline = wasPresentAtBaseline,
        lastCheckInEpochMs = observedAtEpochMs,
        spec = EquipmentTenureRules.normalizeSpec(hero.spec)
    ).let { it.copy(specLastWornEpochMs = it.wornSpecs) }

    private fun refreshed(
        cur: EquipmentTenureRecord,
        hero: ForeverCharacter,
        item: EquippedSlotItem,
        name: String,
        observedAtEpochMs: Long,
        sourceStamp: Long?,
        currentSpec: String
    ): EquipmentTenureRecord {
        val replacedAt = cur.confirmedReplacedAtEpochMs
        val cameBack = replacedAt != null && observedAtEpochMs > replacedAt
        val lastCheckIn = cur.lastCheckInEpochMs ?: cur.lastObservedEpochMs
        val isDistinct = EquipmentTenureRules.isDistinctCheckIn(
            gainedLevel = hero.level > cur.lastObservedLevel,
            elapsedMs = observedAtEpochMs - lastCheckIn
        )
        val nextSpec = if (currentSpec != EquipmentTenureRules.UNKNOWN_SPEC) {
            currentSpec
        } else {
            EquipmentTenureRules.normalizeSpec(cur.spec)
        }
        val seen = cur.copy(
            characterId = hero.id.ifBlank { cur.characterId },
            lastSlot = item.slot,
            itemName = if (name.startsWith("Item #")) cur.itemName else name,
            lastObservedLevel = maxOf(cur.lastObservedLevel, hero.level),
            lastObservedEpochMs = maxOf(cur.lastObservedEpochMs, observedAtEpochMs),
            distinctObservationCount = if (isDistinct) (cur.distinctObservationCount + 1).coerceAtMost(999) else cur.distinctObservationCount,
            lastCheckInEpochMs = if (isDistinct) observedAtEpochMs else lastCheckIn,
            sourceUpdatedEpochMs = sourceStamp ?: cur.sourceUpdatedEpochMs,
            spec = nextSpec,
            specLastWornEpochMs = if (EquipmentTenureRules.isKnownSpec(currentSpec)) {
                cur.wornSpecs + (currentSpec to maxOf(cur.wornSpecs[currentSpec] ?: 0L, observedAtEpochMs))
            } else {
                cur.wornSpecs
            }
        )
        return if (cameBack) seen.withoutReplacement().copy(returnCount = (cur.returnCount + 1).coerceAtMost(999)) else seen
    }

    private fun EquipmentTenureRecord.withoutReplacement() = copy(
        confirmedReplacedAtEpochMs = null,
        replacedAtLevel = null,
        replacedByItemId = null,
        replacedByItemName = null,
        laterReplacementCheckIns = 0
    )

    private fun resolveName(item: EquippedSlotItem, marketItems: Map<Int, MarketItemSnapshot>): String =
        ItemDisplayResolver.displayName(item, marketItems)
            .takeIf { it.isNotBlank() && !it.startsWith("Item #") }
            ?: item.name.takeIf { it.isNotBlank() }
            ?: "Item #${item.itemId}"

    /**
     * Brings records written by earlier versions up to the current rules: main hand and off hand share
     * one history, and a fishing pole or riding trinket never counts as a replacement.
     */
    private fun normalizeRecords(
        records: Map<String, EquipmentTenureRecord>,
        appliesTo: (EquipmentTenureRecord) -> Boolean = { true }
    ): Map<String, EquipmentTenureRecord> {
        val out = linkedMapOf<String, EquipmentTenureRecord>()
        records.forEach { (key, rec) ->
            if (!appliesTo(rec)) {
                out[key] = rec
                return@forEach
            }
            val group = slotGroupFor(rec.lastSlot)
            val replacedByUtility = rec.isRetired &&
                NonMilestoneUtilityItems.isUtilityItem(rec.replacedByItemId ?: 0, rec.replacedByItemName.orEmpty())
            val normalized = (if (replacedByUtility) rec.withoutReplacement() else rec)
                .copy(key = "${rec.characterKey}|$group|${rec.itemId}", slotGroup = group)
            out[normalized.key] = out[normalized.key]?.let { mergePair(it, normalized) } ?: normalized
        }
        return out
    }

    /**
     * Merges two maps of [EquipmentTenureRecord] without losing earlier first-observed history
     * or newer confirmed progression.
     */
    fun mergeRecords(
        current: Map<String, EquipmentTenureRecord>,
        incoming: Map<String, EquipmentTenureRecord>
    ): Map<String, EquipmentTenureRecord> {
        if (incoming.isEmpty()) return current
        if (current.isEmpty()) return incoming
        val merged = normalizeRecords(current).toMutableMap()
        normalizeRecords(incoming).forEach { (key, inc) ->
            merged[key] = merged[key]?.let { mergePair(it, inc) } ?: inc
        }
        return merged
    }

    private fun mergePair(cur: EquipmentTenureRecord, inc: EquipmentTenureRecord): EquipmentTenureRecord {
        val latest = if (inc.lastObservedEpochMs > cur.lastObservedEpochMs) inc else cur
        val earliest = if (inc.firstObservedEpochMs < cur.firstObservedEpochMs) inc else cur
        // A replacement only stands if the other record didn't still see the item then or afterwards.
        val replacement = listOf(cur to inc, inc to cur)
            .filter { (rec, other) ->
                val replacedAt = rec.confirmedReplacedAtEpochMs ?: return@filter false
                replacedAt >= latest.lastObservedEpochMs && (other.isRetired || other.lastObservedEpochMs < replacedAt)
            }
            .map { it.first }
            .maxWithOrNull(compareBy({ it.confirmedReplacedAtEpochMs }, { it.laterReplacementCheckIns }))
        return cur.copy(
            characterId = cur.characterId.ifBlank { inc.characterId },
            lastSlot = latest.lastSlot,
            itemName = when {
                cur.itemName.startsWith("Item #") && !inc.itemName.startsWith("Item #") -> inc.itemName
                else -> cur.itemName.ifBlank { inc.itemName }
            },
            firstObservedLevel = minOf(cur.firstObservedLevel, inc.firstObservedLevel),
            lastObservedLevel = maxOf(cur.lastObservedLevel, inc.lastObservedLevel),
            firstObservedEpochMs = earliest.firstObservedEpochMs,
            lastObservedEpochMs = latest.lastObservedEpochMs,
            distinctObservationCount = maxOf(cur.distinctObservationCount, inc.distinctObservationCount),
            confirmedReplacedAtEpochMs = replacement?.confirmedReplacedAtEpochMs,
            replacedAtLevel = replacement?.replacedAtLevel,
            replacedByItemId = replacement?.replacedByItemId,
            replacedByItemName = replacement?.replacedByItemName,
            wasPresentAtBaseline = if (cur.firstObservedEpochMs == inc.firstObservedEpochMs) {
                cur.wasPresentAtBaseline || inc.wasPresentAtBaseline
            } else {
                earliest.wasPresentAtBaseline
            },
            laterReplacementCheckIns = replacement?.laterReplacementCheckIns ?: 0,
            returnCount = maxOf(cur.returnCount, inc.returnCount),
            lastCheckInEpochMs = listOfNotNull(cur.lastCheckInEpochMs, inc.lastCheckInEpochMs).maxOrNull(),
            sourceUpdatedEpochMs = latest.sourceUpdatedEpochMs,
            spec = run {
                val latestSpec = EquipmentTenureRules.normalizeSpec(latest.spec)
                val otherSpec = EquipmentTenureRules.normalizeSpec(if (latest === cur) inc.spec else cur.spec)
                if (latestSpec != EquipmentTenureRules.UNKNOWN_SPEC) latestSpec else otherSpec
            },
            specLastWornEpochMs = (cur.wornSpecs.keys + inc.wornSpecs.keys).associateWith {
                maxOf(cur.wornSpecs[it] ?: 0L, inc.wornSpecs[it] ?: 0L)
            }
        )
    }

    private fun prunePerCharacter(
        records: MutableMap<String, EquipmentTenureRecord>,
        charKey: String
    ): Map<String, EquipmentTenureRecord> {
        val forChar = records.values.filter { it.characterKey == charKey }
        if (forChar.size <= MAX_STORED_RECORDS_PER_CHARACTER) return records
        // Always keep active items and significant retirements first; trim oldest minor retirements.
        val keepKeys = forChar
            .sortedWith(
                compareByDescending<EquipmentTenureRecord> { !it.isRetired }
                    .thenByDescending { it.isSignificantRetirement }
                    .thenByDescending { it.lastObservedEpochMs }
            )
            .take(MAX_STORED_RECORDS_PER_CHARACTER)
            .mapTo(mutableSetOf()) { it.key }
        records.entries.removeAll { it.value.characterKey == charKey && it.key !in keepKeys }
        return records
    }
}

fun encodeEquipmentTenureRecordJson(record: EquipmentTenureRecord): JSONObject =
    JSONObject()
        .put("key", record.key)
        .put("characterKey", record.characterKey)
        .put("characterId", record.characterId)
        .put("slotGroup", record.slotGroup)
        .put("lastSlot", record.lastSlot.name)
        .put("itemId", record.itemId)
        .put("itemName", record.itemName)
        .put("firstObservedLevel", record.firstObservedLevel)
        .put("lastObservedLevel", record.lastObservedLevel)
        .put("firstObservedEpochMs", record.firstObservedEpochMs)
        .put("lastObservedEpochMs", record.lastObservedEpochMs)
        .put("distinctObservationCount", record.distinctObservationCount)
        .put("confirmedReplacedAtEpochMs", record.confirmedReplacedAtEpochMs ?: JSONObject.NULL)
        .put("replacedAtLevel", record.replacedAtLevel ?: JSONObject.NULL)
        .put("replacedByItemId", record.replacedByItemId ?: JSONObject.NULL)
        .put("replacedByItemName", record.replacedByItemName ?: JSONObject.NULL)
        .put("wasPresentAtBaseline", record.wasPresentAtBaseline)
        .put("laterReplacementCheckIns", record.laterReplacementCheckIns)
        .put("returnCount", record.returnCount)
        .put("lastCheckInEpochMs", record.lastCheckInEpochMs ?: JSONObject.NULL)
        .put("sourceUpdatedEpochMs", record.sourceUpdatedEpochMs ?: JSONObject.NULL)
        .put("spec", EquipmentTenureRules.normalizeSpec(record.spec))
        .put("specLastWornEpochMs", JSONObject(record.specLastWornEpochMs))

fun decodeEquipmentTenureRecordJson(obj: JSONObject): EquipmentTenureRecord? {
    val key = obj.optString("key").trim()
    val characterKey = obj.optString("characterKey").trim()
    val itemId = obj.optInt("itemId", 0)
    if (key.isBlank() || characterKey.isBlank() || itemId <= 0) return null
    val slot = runCatching { GearSlot.valueOf(obj.optString("lastSlot")) }.getOrNull() ?: return null
    val slotGroup = obj.optString("slotGroup").trim().ifBlank { EquipmentTenureTracker.slotGroupFor(slot) }
    val firstMs = obj.optLong("firstObservedEpochMs", 0L)
    val lastMs = obj.optLong("lastObservedEpochMs", firstMs)
    if (firstMs <= 0L) return null
    val firstLv = obj.optInt("firstObservedLevel", 1).coerceIn(1, 60)
    val lastLv = obj.optInt("lastObservedLevel", firstLv).coerceIn(firstLv, 60)
    val replacedAt = if (obj.isNull("confirmedReplacedAtEpochMs")) null else obj.optLong("confirmedReplacedAtEpochMs", 0L).takeIf { it > 0L }
    val replacedLv = if (obj.isNull("replacedAtLevel")) null else obj.optInt("replacedAtLevel", 0).takeIf { it > 0 }
    val replacedId = if (obj.isNull("replacedByItemId")) null else obj.optInt("replacedByItemId", 0).takeIf { it > 0 }
    val replacedName = if (obj.isNull("replacedByItemName")) null else obj.optString("replacedByItemName").takeIf { it.isNotBlank() }
    val spec = EquipmentTenureRules.normalizeSpec(if (obj.isNull("spec")) null else obj.optString("spec"))
    val wornSpecs = linkedMapOf<String, Long>()
    obj.optJSONObject("specLastWornEpochMs")?.let { saved ->
        saved.keys().forEach { name ->
            val wornSpec = EquipmentTenureRules.normalizeSpec(name)
            val at = saved.optLong(name, 0L)
            if (at > 0L && EquipmentTenureRules.isKnownSpec(wornSpec)) wornSpecs[wornSpec] = maxOf(wornSpecs[wornSpec] ?: 0L, at)
        }
    }
    return EquipmentTenureRecord(
        key = key,
        characterKey = characterKey,
        characterId = obj.optString("characterId").trim(),
        slotGroup = slotGroup,
        lastSlot = slot,
        itemId = itemId,
        itemName = obj.optString("itemName").ifBlank { "Item #$itemId" },
        firstObservedLevel = firstLv,
        lastObservedLevel = lastLv,
        firstObservedEpochMs = firstMs,
        lastObservedEpochMs = maxOf(firstMs, lastMs),
        distinctObservationCount = obj.optInt("distinctObservationCount", 1).coerceAtLeast(1),
        confirmedReplacedAtEpochMs = replacedAt,
        replacedAtLevel = replacedLv,
        replacedByItemId = replacedId,
        replacedByItemName = replacedName,
        wasPresentAtBaseline = obj.optBoolean("wasPresentAtBaseline", false),
        laterReplacementCheckIns = obj.optInt("laterReplacementCheckIns", 0).coerceAtLeast(0),
        returnCount = obj.optInt("returnCount", 0).coerceAtLeast(0),
        lastCheckInEpochMs = obj.optLong("lastCheckInEpochMs", 0L).takeIf { it > 0L },
        sourceUpdatedEpochMs = obj.optLong("sourceUpdatedEpochMs", 0L).takeIf { it > 0L },
        spec = spec,
        specLastWornEpochMs = wornSpecs
    )
}

fun encodeEquipmentTenureMapJson(records: Map<String, EquipmentTenureRecord>): String {
    val root = JSONObject()
    records.forEach { (key, rec) ->
        if (key.isNotBlank()) root.put(key, encodeEquipmentTenureRecordJson(rec))
    }
    return root.toString()
}

fun decodeEquipmentTenureMapJson(raw: String?): Map<String, EquipmentTenureRecord> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = JSONObject(raw)
        val out = linkedMapOf<String, EquipmentTenureRecord>()
        root.keys().forEach { key ->
            val obj = root.optJSONObject(key) ?: return@forEach
            val decoded = decodeEquipmentTenureRecordJson(obj) ?: return@forEach
            out[decoded.key] = decoded
        }
        out
    }.getOrDefault(emptyMap())
}
