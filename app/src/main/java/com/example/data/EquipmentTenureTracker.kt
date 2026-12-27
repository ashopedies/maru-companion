package com.example.data

import androidx.compose.runtime.Immutable
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import org.json.JSONObject

/**
 * Lightweight persistent tenure record for an equipped item observed on a specific character.
 *
 * Tracks only verified observations (first/last level and timestamps, distinct observations,
 * and confirmed replacement). Never claims uninterrupted use unless directly supported by data.
 *
 * Paired slots (FINGER_1/FINGER_2 and TRINKET_1/TRINKET_2) share a canonical slot group so
 * reordering rings or trinkets never creates a false retirement or resets tenure.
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
    val confirmedReplacedAtEpochMs: Long? = null,
    val replacedAtLevel: Int? = null,
    val replacedByItemId: Int? = null,
    val replacedByItemName: String? = null,
    val wasPresentAtBaseline: Boolean = false
) {
    val levelsObservedSpan: Int
        get() = (lastObservedLevel - firstObservedLevel).coerceAtLeast(0)

    val durationObservedMs: Long
        get() = (lastObservedEpochMs - firstObservedEpochMs).coerceAtLeast(0L)

    val isRetired: Boolean
        get() = confirmedReplacedAtEpochMs != null

    /**
     * True when the item is still equipped and has been seen across meaningful progression
     * (at least 2 distinct observations plus either >= 5 levels, >= 14 days, or >= 3 levels over >= 5 days).
     */
    val isLongServingActive: Boolean
        get() = !isRetired && hasMeaningfulTenure

    /**
     * True when a confirmed replacement retired an item with meaningful observed tenure.
     */
    val isSignificantRetirement: Boolean
        get() = isRetired && hasMeaningfulTenure

    val hasMeaningfulTenure: Boolean
        get() = distinctObservationCount >= 2 && (
            levelsObservedSpan >= EquipmentTenureTracker.MIN_LONG_SERVING_LEVEL_SPAN ||
                durationObservedMs >= EquipmentTenureTracker.MIN_LONG_SERVING_DURATION_MS ||
                (levelsObservedSpan >= EquipmentTenureTracker.MODERATE_LEVEL_SPAN &&
                    durationObservedMs >= EquipmentTenureTracker.MODERATE_DURATION_MS)
            )
}

data class EquipmentTenureUpdateResult(
    val updatedRecords: Map<String, EquipmentTenureRecord>,
    val newlyRetiredLongServing: List<EquipmentTenureRecord> = emptyList(),
    val retirementMemories: List<SketchbookMemoryRecord> = emptyList()
)

object EquipmentTenureTracker {

    const val MIN_LONG_SERVING_LEVEL_SPAN = 5
    const val MODERATE_LEVEL_SPAN = 3
    const val MODERATE_DURATION_MS = 5L * 24L * 3_600_000L
    const val MIN_LONG_SERVING_DURATION_MS = 14L * 24L * 3_600_000L
    private const val MAX_STORED_RECORDS_PER_CHARACTER = 80

    fun slotGroupFor(slot: GearSlot): String = when (slot) {
        GearSlot.FINGER_1, GearSlot.FINGER_2 -> "FINGER"
        GearSlot.TRINKET_1, GearSlot.TRINKET_2 -> "TRINKET"
        else -> slot.name
    }

    fun recordKey(characterKey: String, slot: GearSlot, itemId: Int): String =
        "$characterKey|${slotGroupFor(slot)}|$itemId"

    /**
     * Updates equipment tenure strictly from a complete, non-partial character snapshot.
     *
     * Guards against false retirements from:
     * - incomplete or partial imports (missing Equipment field or partial slot subset),
     * - repeated identical imports (same or older timestamp & level),
     * - ring/trinket slot swaps (paired slots share a canonical slot group),
     * - enchantment-only changes (tracked by itemId, ignoring enchant text/id),
     * - character switching (strictly scoped by [CampfireMemory.key]),
     * - stale/out-of-order imports (older than latest observed timestamp or regressed level).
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
        emitStandaloneRetirementMemories: Boolean = false
    ): EquipmentTenureUpdateResult {
        if (observedAtEpochMs <= 0L) return EquipmentTenureUpdateResult(existing)
        if (isPartialSnapshot) return EquipmentTenureUpdateResult(existing)
        if (missingFields.any { it.contains("Equipment", ignoreCase = true) }) {
            return EquipmentTenureUpdateResult(existing)
        }
        val validEquipped = hero.equippedItems.filter { it.itemId > 0 }
        if (validEquipped.isEmpty()) return EquipmentTenureUpdateResult(existing)

        val charKey = CampfireMemory.key(hero)
        val sameCharacterPrior = previousHero?.takeIf { CampfireMemory.key(it) == charKey }
        if (sameCharacterPrior != null) {
            if (isPartialEquipmentSnapshot(sameCharacterPrior, hero)) {
                return EquipmentTenureUpdateResult(existing)
            }
            if (hero.level < sameCharacterPrior.level) {
                return EquipmentTenureUpdateResult(existing)
            }
        }

        val charExistingRecords = existing.values.filter { it.characterKey == charKey }
        val maxKnownCharTimestamp = charExistingRecords.maxOfOrNull { it.lastObservedEpochMs } ?: 0L
        val maxKnownCharLevel = charExistingRecords.maxOfOrNull { it.lastObservedLevel } ?: 0
        // Out-of-order older snapshot or level regression: do not retire or corrupt newer observations.
        if (maxKnownCharTimestamp > 0L && observedAtEpochMs < maxKnownCharTimestamp) {
            return EquipmentTenureUpdateResult(existing)
        }
        if (maxKnownCharLevel > 0 && hero.level < maxKnownCharLevel) {
            return EquipmentTenureUpdateResult(existing)
        }

        val nextMap = existing.toMutableMap()
        val equippedByGroup: Map<String, List<EquippedSlotItem>> = validEquipped.groupBy { slotGroupFor(it.slot) }
        val equippedIdsByGroup: Map<String, Set<Int>> = equippedByGroup.mapValues { (_, items) ->
            items.mapTo(mutableSetOf()) { it.itemId }
        }

        // 1. Record / refresh all currently equipped items (ignoring enchant-only differences & ring/trinket slot order).
        val processedKeys = mutableSetOf<String>()
        validEquipped.forEach { item ->
            val group = slotGroupFor(item.slot)
            val key = recordKey(charKey, item.slot, item.itemId)
            if (!processedKeys.add(key)) return@forEach
            val resolvedName = ItemDisplayResolver.displayName(item, marketItems)
                .takeIf { it.isNotBlank() && !it.startsWith("Item #") }
                ?: item.name.takeIf { it.isNotBlank() }
                ?: "Item #${item.itemId}"
            val cur = nextMap[key]
            if (cur == null) {
                nextMap[key] = EquipmentTenureRecord(
                    key = key,
                    characterKey = charKey,
                    characterId = hero.id,
                    slotGroup = group,
                    lastSlot = item.slot,
                    itemId = item.itemId,
                    itemName = resolvedName,
                    firstObservedLevel = hero.level,
                    lastObservedLevel = hero.level,
                    firstObservedEpochMs = observedAtEpochMs,
                    lastObservedEpochMs = observedAtEpochMs,
                    distinctObservationCount = 1,
                    wasPresentAtBaseline = isInitialBaseline
                )
            } else {
                // Identical repeated import (same timestamp & level) must NOT inflate observation count.
                val isDistinctCheckpoint = observedAtEpochMs > cur.lastObservedEpochMs || hero.level > cur.lastObservedLevel
                val nextCount = if (isDistinctCheckpoint) {
                    (cur.distinctObservationCount + 1).coerceAtMost(999)
                } else {
                    cur.distinctObservationCount
                }
                val preferName = if (cur.itemName.startsWith("Item #") && !resolvedName.startsWith("Item #")) {
                    resolvedName
                } else if (!resolvedName.startsWith("Item #")) {
                    resolvedName
                } else {
                    cur.itemName
                }
                nextMap[key] = cur.copy(
                    characterId = hero.id.ifBlank { cur.characterId },
                    lastSlot = item.slot,
                    itemName = preferName,
                    firstObservedLevel = minOf(cur.firstObservedLevel, hero.level),
                    lastObservedLevel = maxOf(cur.lastObservedLevel, hero.level),
                    firstObservedEpochMs = minOf(cur.firstObservedEpochMs, observedAtEpochMs),
                    lastObservedEpochMs = maxOf(cur.lastObservedEpochMs, observedAtEpochMs),
                    distinctObservationCount = nextCount,
                    // If previously retired and later re-equipped at a newer timestamp, clear retirement cleanly.
                    confirmedReplacedAtEpochMs = if (cur.confirmedReplacedAtEpochMs != null && observedAtEpochMs > cur.confirmedReplacedAtEpochMs) {
                        null
                    } else {
                        cur.confirmedReplacedAtEpochMs
                    },
                    replacedAtLevel = if (cur.confirmedReplacedAtEpochMs != null && observedAtEpochMs > cur.confirmedReplacedAtEpochMs) {
                        null
                    } else {
                        cur.replacedAtLevel
                    },
                    replacedByItemId = if (cur.confirmedReplacedAtEpochMs != null && observedAtEpochMs > cur.confirmedReplacedAtEpochMs) {
                        null
                    } else {
                        cur.replacedByItemId
                    },
                    replacedByItemName = if (cur.confirmedReplacedAtEpochMs != null && observedAtEpochMs > cur.confirmedReplacedAtEpochMs) {
                        null
                    } else {
                        cur.replacedByItemName
                    }
                )
            }
        }

        // 2. Detect confirmed replacements strictly for this character when a different item now occupies that slot group.
        val newlyRetiredLongServing = mutableListOf<EquipmentTenureRecord>()
        val retirementMemories = mutableListOf<SketchbookMemoryRecord>()

        val activeForChar = nextMap.values.filter { it.characterKey == charKey && !it.isRetired }
        activeForChar.forEach { rec ->
            val currentIdsInGroup = equippedIdsByGroup[rec.slotGroup].orEmpty()
            // Still equipped (even if moved between FINGER_1/FINGER_2 or TRINKET_1/TRINKET_2, or re-enchanted).
            if (rec.itemId in currentIdsInGroup) return@forEach
            // Slot group empty in this snapshot: do NOT assume confirmed replacement (could be unequipped or partial).
            if (currentIdsInGroup.isEmpty()) return@forEach
            // Never retire an item observed at the same or newer timestamp.
            if (observedAtEpochMs <= rec.lastObservedEpochMs) return@forEach

            val replacementCandidates = equippedByGroup[rec.slotGroup].orEmpty()
                .filter { it.itemId != rec.itemId }
            val priorIdsInGroup = sameCharacterPrior?.equippedItems
                ?.filter { it.itemId > 0 && slotGroupFor(it.slot) == rec.slotGroup }
                ?.mapTo(mutableSetOf()) { it.itemId }
                .orEmpty()
            val replacementItem = replacementCandidates.firstOrNull { it.itemId !in priorIdsInGroup }
                ?: replacementCandidates.firstOrNull { it.slot == rec.lastSlot }
                ?: replacementCandidates.firstOrNull()
                ?: return@forEach

            val replacementName = ItemDisplayResolver.displayName(replacementItem, marketItems)
                .takeIf { it.isNotBlank() && !it.startsWith("Item #") }
                ?: replacementItem.name.takeIf { it.isNotBlank() }
                ?: "Item #${replacementItem.itemId}"

            val retiredRecord = rec.copy(
                confirmedReplacedAtEpochMs = observedAtEpochMs,
                replacedAtLevel = hero.level,
                replacedByItemId = replacementItem.itemId,
                replacedByItemName = replacementName
            )
            nextMap[rec.key] = retiredRecord

            if (retiredRecord.isSignificantRetirement) {
                newlyRetiredLongServing += retiredRecord
                if (emitStandaloneRetirementMemories) {
                    val shortName = hero.name.trim().substringBefore(' ').ifBlank { hero.name }
                    val spanNote = when {
                        retiredRecord.levelsObservedSpan >= 2 ->
                            "Seen in Maru's notes from Lv ${retiredRecord.firstObservedLevel} to Lv ${retiredRecord.lastObservedLevel}"
                        retiredRecord.durationObservedMs >= MIN_LONG_SERVING_DURATION_MS ->
                            "Seen across ${retiredRecord.durationObservedMs / (24L * 3_600_000L)} days in Maru's notes"
                        else -> "Long-serving piece in Maru's notes"
                    }
                    retirementMemories += SketchbookMemoryRecord(
                        id = "sketch|tenure_retire|$charKey|${retiredRecord.itemId}|${replacementItem.itemId}",
                        characterId = hero.id,
                        characterKey = charKey,
                        characterName = hero.name,
                        wowClass = hero.wowClass,
                        observedAtEpochMs = observedAtEpochMs,
                        kind = SketchbookMemoryKind.GEAR_CHANGE,
                        headline = "$shortName retired long-serving ${retiredRecord.itemName}",
                        caption = "$spanNote · Replaced by $replacementName",
                        incomingItem = replacementItem,
                        outgoingItem = sameCharacterPrior?.equippedItems?.firstOrNull { it.itemId == retiredRecord.itemId }
                    )
                }
            }
        }

        val pruned = prunePerCharacter(nextMap, charKey)
        return EquipmentTenureUpdateResult(
            updatedRecords = pruned,
            newlyRetiredLongServing = newlyRetiredLongServing,
            retirementMemories = retirementMemories
        )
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
        val merged = current.toMutableMap()
        incoming.forEach { (key, inc) ->
            val cur = merged[key]
            if (cur == null) {
                merged[key] = inc
            } else {
                val curRetired = cur.confirmedReplacedAtEpochMs
                val incRetired = inc.confirmedReplacedAtEpochMs
                val (retiredAt, retiredLevel, replacedId, replacedName) = when {
                    curRetired != null && incRetired != null -> {
                        if (incRetired > curRetired) {
                            Quad(incRetired, inc.replacedAtLevel, inc.replacedByItemId, inc.replacedByItemName)
                        } else {
                            Quad(curRetired, cur.replacedAtLevel, cur.replacedByItemId, cur.replacedByItemName)
                        }
                    }
                    curRetired != null -> Quad(curRetired, cur.replacedAtLevel, cur.replacedByItemId, cur.replacedByItemName)
                    incRetired != null -> Quad(incRetired, inc.replacedAtLevel, inc.replacedByItemId, inc.replacedByItemName)
                    else -> Quad(null, null, null, null)
                }
                val bestLastEpoch = maxOf(cur.lastObservedEpochMs, inc.lastObservedEpochMs)
                val finalRetired = retiredAt?.takeIf { it >= bestLastEpoch }
                merged[key] = cur.copy(
                    characterId = cur.characterId.ifBlank { inc.characterId },
                    itemName = when {
                        cur.itemName.startsWith("Item #") && !inc.itemName.startsWith("Item #") -> inc.itemName
                        else -> cur.itemName.ifBlank { inc.itemName }
                    },
                    firstObservedLevel = minOf(cur.firstObservedLevel, inc.firstObservedLevel),
                    lastObservedLevel = maxOf(cur.lastObservedLevel, inc.lastObservedLevel),
                    firstObservedEpochMs = minPositive(cur.firstObservedEpochMs, inc.firstObservedEpochMs),
                    lastObservedEpochMs = bestLastEpoch,
                    distinctObservationCount = maxOf(cur.distinctObservationCount, inc.distinctObservationCount),
                    confirmedReplacedAtEpochMs = finalRetired,
                    replacedAtLevel = if (finalRetired != null) retiredLevel else null,
                    replacedByItemId = if (finalRetired != null) replacedId else null,
                    replacedByItemName = if (finalRetired != null) replacedName else null,
                    wasPresentAtBaseline = cur.wasPresentAtBaseline || inc.wasPresentAtBaseline
                )
            }
        }
        return merged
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

    private fun minPositive(a: Long, b: Long): Long = when {
        a <= 0L -> b
        b <= 0L -> a
        else -> minOf(a, b)
    }

    private data class Quad(
        val a: Long?,
        val b: Int?,
        val c: Int?,
        val d: String?
    )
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
        wasPresentAtBaseline = obj.optBoolean("wasPresentAtBaseline", false)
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
