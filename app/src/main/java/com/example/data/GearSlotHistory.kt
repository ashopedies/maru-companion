package com.example.data

import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * A single confirmed equipment transition observed for a character and gear slot (or paired ring/trinket group).
 * Always derived from saved confirmed observations ([SketchbookMemoryRecord] and [CampfireMemory]) —
 * never from Auction House previews, what-if simulations, or fabricated gap bridges.
 */
data class GearSlotHistoryEntry(
    val id: String,
    val characterKey: String,
    val characterId: String,
    val characterName: String,
    val wowClass: WowClass?,
    val slot: GearSlot,
    val outgoingItem: EquippedSlotItem?,
    val incomingItem: EquippedSlotItem,
    val outgoingName: String?,
    val incomingName: String,
    val observedAtEpochMs: Long,
    val sourceMemoryId: String? = null
) {
    /**
     * One-line readable transition label, e.g. "Greater Magic Wand → Excavation Rod".
     * When an older or partial record does not safely establish a predecessor item,
     * shows only what the record establishes ("Equipped Excavation Rod").
     */
    val transitionLine: String
        get() = if (!outgoingName.isNullOrBlank()) {
            "$outgoingName → $incomingName"
        } else {
            "Equipped $incomingName"
        }

    fun firstObservedLabel(
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? = GearSlotHistoryResolver.formatFirstObserved(observedAtEpochMs, locale, timeZone)
}

/**
 * Confirmed slot-history data for a specific character and slot (or paired ring/trinket group).
 * Entries are ordered newest-first. When empty, the UI omits the Slot history section entirely.
 */
data class GearSlotHistorySectionData(
    val characterKey: String,
    val characterId: String,
    val characterName: String,
    val slot: GearSlot,
    val slotGroupLabel: String,
    val entries: List<GearSlotHistoryEntry>
)

internal fun GearSlot.slotHistoryGroupKey(): String = when (this) {
    GearSlot.FINGER1, GearSlot.FINGER2 -> "FINGER"
    GearSlot.TRINKET1, GearSlot.TRINKET2 -> "TRINKET"
    else -> name
}

internal fun GearSlot.slotHistoryGroupLabel(): String = when (this) {
    GearSlot.FINGER1, GearSlot.FINGER2 -> "Rings"
    GearSlot.TRINKET1, GearSlot.TRINKET2 -> "Trinkets"
    else -> label
}

object GearSlotHistoryResolver {

    /**
     * Formats an observation timestamp as a locale-appropriate day and month label
     * prefixed with "First observed", e.g. "First observed 8 December" or "First observed December 8".
     * Returns null when no valid observation timestamp was saved.
     */
    fun formatFirstObservedDate(
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? {
        if (epochMs <= 0L) return null
        val pattern = runCatching {
            android.text.format.DateFormat.getBestDateTimePattern(locale, "dMMMM")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallbackDayMonthPattern(locale)
        val formatter = SimpleDateFormat(pattern, locale).apply {
            this.timeZone = timeZone
        }
        return formatter.format(Date(epochMs))
    }

    fun formatFirstObserved(
        epochMs: Long,
        locale: Locale = Locale.getDefault(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String? {
        val dateText = formatFirstObservedDate(epochMs, locale, timeZone) ?: return null
        return "First observed $dateText"
    }

    private fun fallbackDayMonthPattern(locale: Locale): String =
        if (locale.country.equals("US", ignoreCase = true)) "MMMM d" else "d MMMM"

    /**
     * Short, dry Maru one-liner for a confirmed gear-change Sketchbook memory detail.
     * Kept understated and shown beneath the item transition and "First observed" date.
     */
    fun dryReactionForGearChange(
        slot: GearSlot,
        wowClass: WowClass?,
        outgoingItem: EquippedSlotItem?,
        incomingItem: EquippedSlotItem
    ): String {
        if (outgoingItem == null) {
            return "That one looks familiar."
        }
        val isWand = slot == GearSlot.RANGED && (
            wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK) ||
                incomingItem.name.contains("wand", ignoreCase = true) ||
                outgoingItem.name.contains("wand", ignoreCase = true)
            )
        if (isWand) {
            return "The old wand had a good run."
        }
        return when (slot) {
            GearSlot.RANGED -> "The old ranged piece had a good run."
            GearSlot.MAIN_HAND, GearSlot.OFF_HAND -> "The previous piece served well enough."
            GearSlot.FINGER1, GearSlot.FINGER2 -> "The old ring had its turn."
            GearSlot.TRINKET1, GearSlot.TRINKET2 -> "The old trinket can sit in the pack awhile."
            GearSlot.BACK -> "The old cloak saw plenty of road."
            GearSlot.FEET -> "The old boots earned a rest."
            else -> "The old ${slot.label.lowercase(Locale.US)} piece had a good run."
        }
    }

    /**
     * Resolves trustworthy slot history for [character] and [slot] from existing confirmed records.
     * Returns null when only a baseline exists or no safe confirmed change can be reconstructed.
     */
    fun resolveForCharacterSlot(
        character: ForeverCharacter?,
        slot: GearSlot,
        sketchbookMemories: List<SketchbookMemoryRecord>,
        campfireMemory: CampfireMemory? = null,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): GearSlotHistorySectionData? {
        if (character == null) return null
        return resolveForCharacterSlot(
            characterKey = CampfireMemory.key(character),
            characterId = character.id,
            characterName = character.name,
            slot = slot,
            sketchbookMemories = sketchbookMemories,
            campfireMemory = campfireMemory,
            marketItems = marketItems
        )
    }

    /**
     * Resolves trustworthy slot history for a specific character identity and [slot],
     * independent of whichever character is currently selected elsewhere in the app.
     */
    fun resolveForCharacterSlot(
        characterKey: String,
        characterId: String,
        characterName: String,
        slot: GearSlot,
        sketchbookMemories: List<SketchbookMemoryRecord>,
        campfireMemory: CampfireMemory? = null,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): GearSlotHistorySectionData? {
        if (characterKey.isBlank() && characterId.isBlank()) return null

        val targetGroup = slot.slotHistoryGroupKey()
        val rawCandidates = mutableListOf<RawCandidate>()

        sketchbookMemories.forEach { mem ->
            if (mem.kind != SketchbookMemoryKind.GEAR_CHANGE) return@forEach
            if (!matchesCharacter(mem.characterKey, mem.characterId, characterKey, characterId)) return@forEach
            val incoming = mem.incomingItem ?: return@forEach
            if (incoming.slot.slotHistoryGroupKey() != targetGroup) return@forEach
            if (!isSafeItem(incoming)) return@forEach
            val safeOutgoing = mem.outgoingItem?.takeIf { isSafeItem(it) }
            if (safeOutgoing != null && isSameItemIdentity(safeOutgoing, incoming)) return@forEach
            rawCandidates += RawCandidate(
                id = mem.id,
                characterKey = mem.characterKey.ifBlank { characterKey },
                characterId = mem.characterId.ifBlank { characterId },
                characterName = mem.characterName.ifBlank { characterName },
                wowClass = mem.wowClass,
                slot = incoming.slot,
                outgoingItem = safeOutgoing,
                incomingItem = incoming,
                observedAtEpochMs = mem.observedAtEpochMs.coerceAtLeast(0L),
                sourceMemoryId = mem.id
            )
        }

        // Safe fallback for older backups that hold a confirmed CampfireMemory delta
        // before sketchbookMemories existed (deduplicated below against sketchbook records).
        if (campfireMemory != null && campfireMemory.previous != null) {
            val memCharKey = CampfireMemory.key(campfireMemory.latest)
            val memCharId = campfireMemory.latest.id
            if (matchesCharacter(memCharKey, memCharId, characterKey, characterId)) {
                campfireMemory.resolvedChanges().forEach { change ->
                    if (change.incoming.slot.slotHistoryGroupKey() != targetGroup) return@forEach
                    if (!isSafeItem(change.incoming)) return@forEach
                    val safeOutgoing = change.outgoing?.takeIf { isSafeItem(it) }
                    if (safeOutgoing != null && isSameItemIdentity(safeOutgoing, change.incoming)) return@forEach
                    rawCandidates += RawCandidate(
                        id = "campfire|gear|$memCharKey|${campfireMemory.observed}|${change.incoming.slot.name}|${change.incoming.itemId}",
                        characterKey = memCharKey,
                        characterId = memCharId,
                        characterName = campfireMemory.latest.name.ifBlank { characterName },
                        wowClass = campfireMemory.latest.wowClass,
                        slot = change.incoming.slot,
                        outgoingItem = safeOutgoing,
                        incomingItem = change.incoming,
                        observedAtEpochMs = campfireMemory.observed.coerceAtLeast(0L),
                        sourceMemoryId = null
                    )
                }
            }
        }

        if (rawCandidates.isEmpty()) return null

        val cleanedPaired = if (targetGroup == "FINGER" || targetGroup == "TRINKET") {
            collapsePairedSlotReorders(rawCandidates)
        } else {
            rawCandidates
        }
        if (cleanedPaired.isEmpty()) return null

        // Deduplicate exact same transition at the same timestamp (preferring persisted Sketchbook record over fallback).
        val dedupedByTimestamp = linkedMapOf<String, RawCandidate>()
        cleanedPaired.forEach { candidate ->
            val key = "${itemIdentityKey(candidate.outgoingItem)}->${itemIdentityKey(candidate.incomingItem)}@${candidate.observedAtEpochMs}"
            val existing = dedupedByTimestamp[key]
            if (existing == null || (existing.sourceMemoryId == null && candidate.sourceMemoryId != null)) {
                dedupedByTimestamp[key] = candidate
            }
        }

        // Sort chronologically ascending so consecutive duplicate imports of the exact same transition
        // collapse to the earliest "First observed" date without inventing bridges across gaps.
        val chronological = dedupedByTimestamp.values.sortedWith(
            compareBy<RawCandidate> { it.observedAtEpochMs }
                .thenBy { if (it.sourceMemoryId != null) 0 else 1 }
                .thenBy { it.id }
        )

        val collapsedChronological = mutableListOf<RawCandidate>()
        chronological.forEach { candidate ->
            val previous = collapsedChronological.lastOrNull()
            val sameAsPrevious = previous != null &&
                itemIdentityKey(previous.outgoingItem) == itemIdentityKey(candidate.outgoingItem) &&
                itemIdentityKey(previous.incomingItem) == itemIdentityKey(candidate.incomingItem)
            if (sameAsPrevious && previous != null) {
                // Keep the earliest observation timestamp ("First observed"), upgrading sourceMemoryId if needed.
                if (previous.sourceMemoryId == null && candidate.sourceMemoryId != null) {
                    collapsedChronological[collapsedChronological.lastIndex] = previous.copy(
                        id = candidate.id,
                        sourceMemoryId = candidate.sourceMemoryId
                    )
                }
            } else {
                collapsedChronological += candidate
            }
        }

        val newestFirst = collapsedChronological
            .asReversed()
            .map { c ->
                val incomingName = ItemDisplayResolver.displayName(c.incomingItem, marketItems)
                    .ifBlank { c.incomingItem.name.trim() }
                val outgoingName = c.outgoingItem?.let { out ->
                    ItemDisplayResolver.displayName(out, marketItems).ifBlank { out.name.trim() }
                }?.takeIf { it.isNotBlank() }
                GearSlotHistoryEntry(
                    id = c.id,
                    characterKey = c.characterKey,
                    characterId = c.characterId,
                    characterName = c.characterName,
                    wowClass = c.wowClass,
                    slot = c.slot,
                    outgoingItem = c.outgoingItem,
                    incomingItem = c.incomingItem,
                    outgoingName = outgoingName,
                    incomingName = incomingName,
                    observedAtEpochMs = c.observedAtEpochMs,
                    sourceMemoryId = c.sourceMemoryId
                )
            }

        if (newestFirst.isEmpty()) return null
        return GearSlotHistorySectionData(
            characterKey = characterKey.ifBlank { newestFirst.first().characterKey },
            characterId = characterId.ifBlank { newestFirst.first().characterId },
            characterName = characterName.ifBlank { newestFirst.first().characterName },
            slot = slot,
            slotGroupLabel = slot.slotHistoryGroupLabel(),
            entries = newestFirst
        )
    }

    /**
     * Semantic deduplication key for [SketchbookMemoryRecord] of kind [SketchbookMemoryKind.GEAR_CHANGE]
     * used during repeated backup imports and sync merges.
     */
    internal fun semanticGearMemoryKey(record: SketchbookMemoryRecord): String? {
        if (record.kind != SketchbookMemoryKind.GEAR_CHANGE) return null
        val incoming = record.incomingItem ?: return null
        if (!isSafeItem(incoming)) return null
        val charScope = record.characterKey.trim().lowercase(Locale.ROOT)
            .ifBlank { record.characterId.trim().lowercase(Locale.ROOT) }
        val slotGroup = incoming.slot.slotHistoryGroupKey()
        val outKey = itemIdentityKey(record.outgoingItem?.takeIf { isSafeItem(it) })
        val inKey = itemIdentityKey(incoming)
        return "gear|$charScope|$slotGroup|$outKey->$inKey|${record.observedAtEpochMs}"
    }

    private data class RawCandidate(
        val id: String,
        val characterKey: String,
        val characterId: String,
        val characterName: String,
        val wowClass: WowClass?,
        val slot: GearSlot,
        val outgoingItem: EquippedSlotItem?,
        val incomingItem: EquippedSlotItem,
        val observedAtEpochMs: Long,
        val sourceMemoryId: String?
    )

    /**
     * Cancels simultaneous opposite paired-slot swaps (e.g. Ring 1: A→B & Ring 2: B→A at the same sync)
     * and collapses chained shift-plus-replace (Ring 1: A→B & Ring 2: B→C -> single A→C)
     * so ring/trinket reorders from older backups are never shown as duplicate acquisitions.
     */
    private fun collapsePairedSlotReorders(candidates: List<RawCandidate>): List<RawCandidate> {
        val result = mutableListOf<RawCandidate>()
        val byTimestamp = candidates.groupBy { it.observedAtEpochMs }
        byTimestamp.forEach { (ts, bucket) ->
            if (ts <= 0L || bucket.size < 2) {
                result += bucket
                return@forEach
            }
            val remaining = bucket.toMutableList()
            var changed = true
            while (changed) {
                changed = false
                // 1. Cancel opposite swap pairs: (A -> B) and (B -> A)
                outer@ for (i in remaining.indices) {
                    val a = remaining[i]
                    val aOut = a.outgoingItem ?: continue
                    val aOutKey = itemIdentityKey(aOut)
                    val aInKey = itemIdentityKey(a.incomingItem)
                    for (j in i + 1 until remaining.size) {
                        val b = remaining[j]
                        val bOut = b.outgoingItem ?: continue
                        val bOutKey = itemIdentityKey(bOut)
                        val bInKey = itemIdentityKey(b.incomingItem)
                        if (aOutKey == bInKey && aInKey == bOutKey) {
                            remaining.removeAt(j)
                            remaining.removeAt(i)
                            changed = true
                            break@outer
                        }
                    }
                }
                if (changed) continue
                // 2. Collapse shift + replace: (A -> B) and (B -> C) => single (A -> C)
                outerChain@ for (i in remaining.indices) {
                    val first = remaining[i]
                    val firstOut = first.outgoingItem ?: continue
                    val firstInKey = itemIdentityKey(first.incomingItem)
                    for (j in remaining.indices) {
                        if (i == j) continue
                        val second = remaining[j]
                        val secondOut = second.outgoingItem ?: continue
                        if (firstInKey == itemIdentityKey(secondOut) &&
                            itemIdentityKey(firstOut) != itemIdentityKey(second.incomingItem)
                        ) {
                            val collapsed = second.copy(outgoingItem = firstOut)
                            val hi = maxOf(i, j)
                            val lo = minOf(i, j)
                            remaining.removeAt(hi)
                            remaining.removeAt(lo)
                            remaining.add(lo, collapsed)
                            changed = true
                            break@outerChain
                        }
                    }
                }
            }
            result += remaining
        }
        return result
    }

    private fun matchesCharacter(
        memCharKey: String,
        memCharId: String,
        targetCharKey: String,
        targetCharId: String
    ): Boolean {
        if (targetCharKey.isNotBlank() && memCharKey.isNotBlank()) {
            return memCharKey.equals(targetCharKey, ignoreCase = true)
        }
        if (targetCharId.isNotBlank() && memCharId.isNotBlank()) {
            return memCharId.equals(targetCharId, ignoreCase = true)
        }
        return false
    }

    private fun isSafeItem(item: EquippedSlotItem): Boolean =
        item.itemId > 0 || item.name.trim().isNotEmpty()

    private fun isSameItemIdentity(a: EquippedSlotItem?, b: EquippedSlotItem?): Boolean {
        if (a == null || b == null) return false
        if (a.itemId > 0 && b.itemId > 0) return a.itemId == b.itemId
        val na = a.name.trim().lowercase(Locale.ROOT)
        val nb = b.name.trim().lowercase(Locale.ROOT)
        return na.isNotEmpty() && na == nb
    }

    private fun itemIdentityKey(item: EquippedSlotItem?): String {
        if (item == null || !isSafeItem(item)) return "none"
        return if (item.itemId > 0) {
            "id:${item.itemId}"
        } else {
            "name:${item.name.trim().lowercase(Locale.ROOT)}"
        }
    }
}
