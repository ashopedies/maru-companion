package com.example.domain

import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.round

enum class GearMaruQuipBucket {
    POWER_JUMP_EXPENSIVE,
    POWER_JUMP_AFFORDABLE,
    SLOT_LAG_EXTREME,
    SLOT_LAG_OUTDATED
}

sealed interface GearMaruCallout {
    val id: String
    val message: String
    val bucket: GearMaruQuipBucket
    val quipIndex: Int

    data class PowerJump(
        override val id: String,
        override val message: String,
        override val bucket: GearMaruQuipBucket,
        override val quipIndex: Int,
        val targetItemId: Int,
        val itemName: String,
        val deltaPoints: Double,
        val gainPercent: Double,
        val priceCopper: Long,
        val isExpensive: Boolean
    ) : GearMaruCallout

    data class LaggingSlot(
        override val id: String,
        override val message: String,
        override val bucket: GearMaruQuipBucket,
        override val quipIndex: Int,
        val slot: GearSlot,
        val slotLabel: String,
        val equippedItemId: Int,
        val equippedItemName: String,
        val equippedItemLevel: Int,
        val characterLevel: Int,
        val ilvlGap: Int,
        val isExtremeRelic: Boolean
    ) : GearMaruCallout
}

/**
 * Resolves a single-item, snarky, context-aware top Maru callout for the Gear screen using
 * a strict 2-step priority:
 *
 * 1. **Huge Raw Power Jump (not already card #1)**: Looks at the exact scored [displayedEntries]
 *    rendered in the Gear feed (respecting All/Armor/Weapons and active source/sort). If the
 *    largest raw-point AH jump is NOT already card #1 and clears the threshold (>= +25 pts or
 *    >= +35%), picks an expensive (>= 3g) or affordable (< 3g) taunt pointing to that single item.
 * 2. **Lagging Equipped Slot**: Otherwise inspects [character]'s equipped items matching
 *    [categoryFilter] (skipping empty slots, ilvl <= 0, and optionally Rare+ trinkets, rings,
 *    and totems/idols/librams/relics). Flags the single most outdated slot when
 *    `(minOf(level, 60) - itemLevel) >= 12`, scaling snark between 12..19 and 20+ ilvls behind.
 *
 * Returns `null` (quiet default) when neither priority qualifies.
 */
object GearMaruVoice {

    const val POWER_JUMP_MIN_POINTS: Double = 25.0
    const val POWER_JUMP_MIN_GAIN_PCT: Double = 35.0
    const val EXPENSIVE_PRICE_THRESHOLD_COPPER: Long = 30_000L // 3g
    const val LAGGING_SLOT_MIN_GAP: Int = 12
    const val LAGGING_SLOT_EXTREME_GAP: Int = 20
    const val MAX_REFERENCE_LEVEL: Int = 60

    private val ARMOR_SLOTS: Set<GearSlot> = setOf(
        GearSlot.HEAD,
        GearSlot.NECK,
        GearSlot.SHOULDERS,
        GearSlot.BACK,
        GearSlot.CHEST,
        GearSlot.WRIST,
        GearSlot.HANDS,
        GearSlot.WAIST,
        GearSlot.LEGS,
        GearSlot.FEET,
        GearSlot.FINGER1,
        GearSlot.FINGER2,
        GearSlot.TRINKET1,
        GearSlot.TRINKET2
    )

    private val WEAPON_SLOTS: Set<GearSlot> = setOf(
        GearSlot.MAIN_HAND,
        GearSlot.OFF_HAND,
        GearSlot.RANGED
    )

    private val RARE_OR_HIGHER: Set<ItemRarity> = setOf(
        ItemRarity.RARE,
        ItemRarity.EPIC,
        ItemRarity.LEGENDARY
    )

    private val RELIC_CLASSES: Set<WowClass> = setOf(
        WowClass.SHAMAN,
        WowClass.PALADIN,
        WowClass.DRUID
    )

    private val RELIC_NAME_KEYWORDS: List<String> = listOf(
        "totem",
        "idol",
        "libram",
        "relic",
        "sigil"
    )

    fun currentLocalDateEpochDay(
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val adjusted = nowMs + timeZone.getOffset(nowMs)
        return if (adjusted >= 0L) {
            adjusted / 86_400_000L
        } else {
            ((adjusted + 1L) / 86_400_000L) - 1L
        }
    }

    fun resolveTopCallout(
        character: ForeverCharacter,
        displayedEntries: List<GearBrowserEntry>,
        categoryFilter: GearCategoryFilter,
        ignoreRareTrinketsRingsRelics: Boolean = true,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        epochDay: Long = currentLocalDateEpochDay()
    ): GearMaruCallout? {
        val characterKey = "${character.id.ifBlank { character.name }}|${character.region.code}|${character.ruleset.apiName}"

        resolvePowerJumpCallout(
            characterKey = characterKey,
            displayedEntries = displayedEntries,
            marketItems = marketItems,
            epochDay = epochDay
        )?.let { return it }

        return resolveLaggingSlotCallout(
            character = character,
            characterKey = characterKey,
            categoryFilter = categoryFilter,
            ignoreRareTrinketsRingsRelics = ignoreRareTrinketsRingsRelics,
            marketItems = marketItems,
            epochDay = epochDay
        )
    }

    private fun resolvePowerJumpCallout(
        characterKey: String,
        displayedEntries: List<GearBrowserEntry>,
        marketItems: Map<Int, MarketItemSnapshot>,
        epochDay: Long
    ): GearMaruCallout.PowerJump? {
        if (displayedEntries.size < 2) return null
        val cardOne = displayedEntries.first()
        val pricedAhEntries = displayedEntries.filter { entry ->
            entry.isAhOffer &&
                (entry.offer.ahPriceCopper ?: 0L) > 0L &&
                !entry.offer.isUnverifiedRandomSuffixGuess
        }
        if (pricedAhEntries.isEmpty()) return null

        val bestGainEntry = pricedAhEntries.maxWithOrNull(
            compareBy<GearBrowserEntry> { it.displayedDelta }
                .thenBy { it.gainPercent }
                .thenByDescending { -it.offer.item.itemId }
        ) ?: return null

        if (bestGainEntry.offer.item.itemId == cardOne.offer.item.itemId) return null
        if (bestGainEntry.displayedDelta <= cardOne.displayedDelta + 0.05) return null
        if (bestGainEntry.displayedDelta < POWER_JUMP_MIN_POINTS &&
            bestGainEntry.gainPercent < POWER_JUMP_MIN_GAIN_PCT
        ) {
            return null
        }

        val priceCopper = bestGainEntry.offer.ahPriceCopper ?: return null
        val isExpensive = priceCopper >= EXPENSIVE_PRICE_THRESHOLD_COPPER
        val bucket = if (isExpensive) {
            GearMaruQuipBucket.POWER_JUMP_EXPENSIVE
        } else {
            GearMaruQuipBucket.POWER_JUMP_AFFORDABLE
        }
        val itemName = ItemDisplayResolver.displayOfferName(bestGainEntry.offer, marketItems)
            .ifBlank { "Item #${bestGainEntry.offer.item.itemId}" }
        val ptsLabel = formatPointsCompact(bestGainEntry.displayedDelta)
        val priceLabel = formatGoldCompact(priceCopper)
        val pool = if (isExpensive) {
            expensivePowerJumpPool(itemName, ptsLabel, priceLabel)
        } else {
            affordablePowerJumpPool(itemName, ptsLabel, priceLabel)
        }
        val quipIndex = deterministicQuipIndex(
            characterKey = characterKey,
            targetKey = "item:${bestGainEntry.offer.item.itemId}",
            epochDay = epochDay,
            poolSize = pool.size
        )

        return GearMaruCallout.PowerJump(
            id = "gear_power_jump_${bestGainEntry.offer.item.itemId}",
            message = pool[quipIndex],
            bucket = bucket,
            quipIndex = quipIndex,
            targetItemId = bestGainEntry.offer.item.itemId,
            itemName = itemName,
            deltaPoints = bestGainEntry.displayedDelta,
            gainPercent = bestGainEntry.gainPercent,
            priceCopper = priceCopper,
            isExpensive = isExpensive
        )
    }

    private fun resolveLaggingSlotCallout(
        character: ForeverCharacter,
        characterKey: String,
        categoryFilter: GearCategoryFilter,
        ignoreRareTrinketsRingsRelics: Boolean,
        marketItems: Map<Int, MarketItemSnapshot>,
        epochDay: Long
    ): GearMaruCallout.LaggingSlot? {
        val referenceLevel = minOf(character.level, MAX_REFERENCE_LEVEL)
        if (referenceLevel < LAGGING_SLOT_MIN_GAP) return null

        val laggingCandidates = character.equippedItems.mapNotNull { equipped ->
            if (equipped.itemLevel <= 0) return@mapNotNull null
            if (!matchesSlotCategory(equipped.slot, categoryFilter)) return@mapNotNull null
            if (ignoreRareTrinketsRingsRelics && isProtectedRareJewelryOrRelic(equipped, character.wowClass)) {
                return@mapNotNull null
            }
            val gap = referenceLevel - equipped.itemLevel
            if (gap < LAGGING_SLOT_MIN_GAP) return@mapNotNull null
            equipped to gap
        }

        val (worstItem, gap) = laggingCandidates.maxWithOrNull(
            compareBy<Pair<EquippedSlotItem, Int>> { it.second }
                .thenByDescending { -it.first.itemLevel }
                .thenByDescending { -it.first.slot.ordinal }
        ) ?: return null

        val isExtreme = gap >= LAGGING_SLOT_EXTREME_GAP
        val bucket = if (isExtreme) {
            GearMaruQuipBucket.SLOT_LAG_EXTREME
        } else {
            GearMaruQuipBucket.SLOT_LAG_OUTDATED
        }
        val slotLabel = friendlySlotLabel(worstItem.slot, character.wowClass)
        val equippedName = ItemDisplayResolver.displayName(worstItem, marketItems)
            .ifBlank { worstItem.name.ifBlank { "Item #${worstItem.itemId}" } }
        val pool = if (isExtreme) {
            extremeSlotLagPool(
                slotLabel = slotLabel,
                equippedName = equippedName,
                ilvl = worstItem.itemLevel,
                charLevel = character.level,
                gap = gap
            )
        } else {
            outdatedSlotLagPool(
                slotLabel = slotLabel,
                equippedName = equippedName,
                ilvl = worstItem.itemLevel,
                charLevel = character.level,
                gap = gap
            )
        }
        val quipIndex = deterministicQuipIndex(
            characterKey = characterKey,
            targetKey = "slot:${worstItem.slot.name}:${worstItem.itemId}",
            epochDay = epochDay,
            poolSize = pool.size
        )

        return GearMaruCallout.LaggingSlot(
            id = "gear_slot_lag_${worstItem.slot.name}_${worstItem.itemId}",
            message = pool[quipIndex],
            bucket = bucket,
            quipIndex = quipIndex,
            slot = worstItem.slot,
            slotLabel = slotLabel,
            equippedItemId = worstItem.itemId,
            equippedItemName = equippedName,
            equippedItemLevel = worstItem.itemLevel,
            characterLevel = character.level,
            ilvlGap = gap,
            isExtremeRelic = isExtreme
        )
    }

    internal fun matchesSlotCategory(slot: GearSlot, category: GearCategoryFilter): Boolean = when (category) {
        GearCategoryFilter.ALL -> true
        GearCategoryFilter.ARMOR -> slot in ARMOR_SLOTS
        GearCategoryFilter.WEAPONS -> slot in WEAPON_SLOTS
    }

    internal fun isProtectedRareJewelryOrRelic(
        item: EquippedSlotItem,
        wowClass: WowClass
    ): Boolean {
        if (item.rarity !in RARE_OR_HIGHER) return false
        if (item.slot in setOf(GearSlot.TRINKET1, GearSlot.TRINKET2, GearSlot.FINGER1, GearSlot.FINGER2)) {
            return true
        }
        if (item.slot == GearSlot.RANGED) {
            if (wowClass in RELIC_CLASSES) return true
            val lowerName = item.name.lowercase(Locale.ROOT)
            if (RELIC_NAME_KEYWORDS.any { it in lowerName }) return true
        }
        return false
    }

    internal fun friendlySlotLabel(slot: GearSlot, wowClass: WowClass): String = when (slot) {
        GearSlot.FINGER1, GearSlot.FINGER2 -> "Ring"
        GearSlot.TRINKET1, GearSlot.TRINKET2 -> "Trinket"
        GearSlot.RANGED -> when (wowClass) {
            WowClass.SHAMAN -> "Totem"
            WowClass.PALADIN -> "Libram"
            WowClass.DRUID -> "Idol"
            WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK -> "Wand"
            else -> "Ranged"
        }
        else -> slot.label
    }

    internal fun formatPointsCompact(deltaPoints: Double): String {
        val rounded = round(deltaPoints)
        return if (abs(deltaPoints - rounded) < 0.05) {
            rounded.toInt().toString()
        } else {
            String.format(Locale.US, "%.1f", deltaPoints).removeSuffix(".0")
        }
    }

    internal fun deterministicQuipIndex(
        characterKey: String,
        targetKey: String,
        epochDay: Long,
        poolSize: Int
    ): Int {
        if (poolSize <= 1) return 0
        val seed = "$characterKey|$targetKey|$epochDay"
        var hash = -3750763034362895579L // FNV-1a 64-bit offset basis
        for (i in seed.indices) {
            hash = hash xor seed[i].code.toLong()
            hash *= 1099511628211L
        }
        return ((hash and Long.MAX_VALUE) % poolSize.toLong()).toInt()
    }

    internal fun expensivePowerJumpPool(
        itemName: String,
        ptsLabel: String,
        priceLabel: String
    ): List<String> = listOf(
        "Stop hoarding copper like a kobold. $itemName is +$ptsLabel pts if you can actually afford $priceLabel.",
        "Oh, we're window-shopping now? $itemName gives +$ptsLabel pts, though $priceLabel might hurt your feelings.",
        "I know $priceLabel sounds scary, big spender, but $itemName is a +$ptsLabel pt jump.",
        "Your purse is heavy and your DPS is tragic. $itemName (+$ptsLabel pts · $priceLabel).",
        "You could buy $itemName (+$ptsLabel pts) for $priceLabel, or keep pretending that green rag is fine.",
        "Open the wallet. $itemName is +$ptsLabel pts at $priceLabel, and yes, you need it."
    )

    internal fun affordablePowerJumpPool(
        itemName: String,
        ptsLabel: String,
        priceLabel: String
    ): List<String> = listOf(
        "$itemName is sitting right there for $priceLabel (+$ptsLabel pts). What are you waiting for, a written invitation?",
        "Even your wallet can survive $priceLabel. Grab $itemName for +$ptsLabel pts.",
        "You're really walking past $itemName (+$ptsLabel pts) over $priceLabel? Embarrassing.",
        "Not me doing your shopping for you—$itemName is +$ptsLabel pts for $priceLabel.",
        "For $priceLabel, $itemName gives +$ptsLabel pts. You've wasted more gold on repairs.",
        "Cheap, effective, and somehow still unbought: $itemName (+$ptsLabel pts · $priceLabel)."
    )

    internal fun extremeSlotLagPool(
        slotLabel: String,
        equippedName: String,
        ilvl: Int,
        charLevel: Int,
        gap: Int
    ): List<String> = listOf(
        "Are you attached to $equippedName (ilvl $ilvl) for sentimental reasons? It's $gap ilvls behind.",
        "That $slotLabel ($equippedName, ilvl $ilvl) belongs in Ironforge's museum, not on a level $charLevel character.",
        "$equippedName is $gap ilvls behind. Even the vendor feels awkward looking at your $slotLabel.",
        "You're $gap ilvls behind on $slotLabel ($equippedName, ilvl $ilvl). Did you lose a bet?",
        "Bold choice bringing an ilvl $ilvl $equippedName to level $charLevel. Replace that $slotLabel.",
        "I've seen level $ilvl alts with a better $slotLabel than $equippedName. Fix it."
    )

    internal fun outdatedSlotLagPool(
        slotLabel: String,
        equippedName: String,
        ilvl: Int,
        charLevel: Int,
        gap: Int
    ): List<String> = listOf(
        "Your $slotLabel ($equippedName, ilvl $ilvl) is $gap ilvls behind. Might want to look alive.",
        "Everything else leveled up except your $slotLabel—$equippedName is still ilvl $ilvl ($gap behind).",
        "Quietly carrying an ilvl $ilvl $equippedName at level $charLevel? $gap ilvls behind on $slotLabel.",
        "Nothing screaming on the AH yet, but $equippedName (ilvl $ilvl) is $gap ilvls behind.",
        "Friendly reminder from a dog: your $slotLabel ($equippedName) is $gap ilvls out of date.",
        "Check your $slotLabel soon—$equippedName (ilvl $ilvl) is $gap ilvls behind the rest of you."
    )
}
