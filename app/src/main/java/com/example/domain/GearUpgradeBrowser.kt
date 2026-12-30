package com.example.domain

import java.util.Locale

enum class GearUpgradeSourceFilter(val label: String) {
    AH("AH"),
    DUNGEONS("Dungeons")
}

enum class GearUpgradeSortOrder(val label: String) {
    BEST_VALUE("pts / gold"),
    LARGEST_GAIN("Largest +pts"),
    LOWEST_ITEM_LEVEL("Lowest ilvl")
}

data class GearDropMeta(
    val location: String,
    val bossOrQuest: String,
    val dropPct: Double?,
    val sampleKills: Int?,
    val isForeverVerified: Boolean,
    /** Level or level range of the boss, e.g. "57" or "56-57". */
    val bossLevel: String? = null
) {
    fun summaryBadge(): String = buildString {
        append(location.ifBlank { "Drop" })
        if (bossOrQuest.isNotBlank() && !bossOrQuest.equals(location, ignoreCase = true)) {
            append(" · ")
            append(bossOrQuest)
            if (bossLevel != null) append(" ($bossLevel)")
        }
        if (dropPct != null && dropPct > 0.0) {
            append(" · ")
            append(String.format(Locale.US, "%.1f%% drop", dropPct))
            if (sampleKills != null && sampleKills > 0) {
                append(" ($sampleKills)")
            }
        }
    }
}

data class GearBrowserEntry(
    val offer: UpgradeCandidateResult,
    val displayedDelta: Double,
    val gainPercent: Double,
    val isAhOffer: Boolean,
    val dropMeta: GearDropMeta? = null,
    val ptsPerGold: Double? = if (offer.isRandomSuffixRollEstimate) {
        null
    } else {
        offer.ahPriceCopper?.takeIf { it > 0L }?.let { copper ->
            displayedDelta / (copper / 10_000.0)
        } ?: offer.gainPerGold
    },
    val filterSlot: GearFilterSlot = GearFilterSlot.fromGearSlot(
        slot = offer.item.slot,
        isTwoHanded = offer.item.isTwoHanded || offer.item.weaponType?.isTwoHanded == true
    ),
    val weaponSubtype: GearEquipmentSubtype? = ClassEquipmentRules.resolveWeaponSubtype(offer.item),
    val itemLevel: Int = GearUpgradeBrowser.resolveItemLevel(offer.item.itemId, offer.item.itemLevel),
    /** True when the assessment calls this a "Small gain" or "Sidegrade". Only set for dungeon entries. */
    val isMinorGain: Boolean = false,
    /** True when this comes from a dungeon far below the character. Only set for dungeon entries. */
    val isLowDungeon: Boolean = false
) {
    fun itemLevelLabel(): String? = GearUpgradeBrowser.formatItemLevelLabel(itemLevel)

    fun canEquipNow(characterLevel: Int): Boolean =
        offer.item.requiredLevel <= 0 || offer.item.requiredLevel <= characterLevel

    fun requiredLevelLabel(characterLevel: Int): String =
        if (canEquipNow(characterLevel)) "Equip now" else "Req Lv ${offer.item.requiredLevel}"

    fun weaponSpeedDpsLabel(): String? {
        val dps = offer.item.stats.weaponDps
        val isWeaponOrWand = offer.item.slot == GearSlot.MAIN_HAND ||
            offer.item.slot == GearSlot.RANGED ||
            offer.item.weaponType != null
        if (!isWeaponOrWand || dps <= 0.05) return null
        val speed = offer.item.weaponSpeedSec?.takeIf { it > 0.0 }
        return if (speed != null) {
            "${String.format(Locale.US, "%.2f", speed)} spd · ${String.format(Locale.US, "%.1f", dps)} DPS"
        } else {
            "${String.format(Locale.US, "%.1f", dps)} DPS"
        }
    }
}

/** The upgrades matching the current filters, split into pages for "Show more". */
data class GearUpgradePages(
    val pages: List<List<GearBrowserEntry>>,
    val totalCount: Int,
    val hiddenMinorCount: Int = 0,
    /** Entries hidden for both reasons count here only. */
    val hiddenLowDungeonCount: Int = 0
) {
    val isEmpty: Boolean get() = pages.isEmpty()

    fun shown(pageCount: Int): List<GearBrowserEntry> = pages.take(pageCount.coerceAtLeast(1)).flatten()

    fun hasMore(pageCount: Int): Boolean = pageCount.coerceAtLeast(1) < pages.size
}

object GearUpgradeBrowser {

    /** How many levels ahead Gear looks for items to wear soon, in both AH and Dungeons. */
    const val MAX_SOON_LEVELS = 3
    private const val MAX_CHARACTER_LEVEL = 60

    /** Highest required level Gear > AH lists for a character of [characterLevel]; never above 60. */
    fun maxListedRequiredLevel(characterLevel: Int): Int =
        (characterLevel + MAX_SOON_LEVELS).coerceAtMost(MAX_CHARACTER_LEVEL)

    fun resolveItemLevel(itemId: Int, fallbackItemLevel: Int): Int =
        fallbackItemLevel.takeIf { it > 0 }
            ?: ForeverCatalog.gearCatalog.firstOrNull { it.itemId == itemId }?.itemLevel?.takeIf { it > 0 }
            ?: 0

    fun formatItemLevelLabel(itemLevel: Int): String? =
        itemLevel.takeIf { it > 0 }?.let { "ilvl $it" }

    fun formatItemLevelLabel(itemId: Int, fallbackItemLevel: Int): String? =
        formatItemLevelLabel(resolveItemLevel(itemId, fallbackItemLevel))

    fun simCapSummaryTitle(statCaps: List<StatCapStatus>): String {
        if (statCaps.isEmpty()) return "Combat stat caps"
        val labels = statCaps.map { it.label.lowercase(Locale.ROOT) }
        val hasDefense = labels.any { "defense" in it }
        val hasSpellHit = labels.any { "spell hit" in it }
        val hasMeleeHit = labels.any { "melee hit" in it }
        val hasRangedHit = labels.any { "ranged hit" in it }
        val hasCrit = labels.any { "crit" in it }
        val hasMp5 = labels.any { "mp5" in it }
        return when {
            hasDefense -> "Tank Defense & Threat Caps"
            hasMeleeHit && hasSpellHit && hasCrit -> "Melee & Spell Hit / Crit Caps"
            hasSpellHit && hasCrit && hasMp5 -> "Spell Hit, Crit & MP5"
            !hasSpellHit && !hasMeleeHit && !hasRangedHit && hasCrit && hasMp5 -> "Spell Crit & MP5"
            hasSpellHit && hasCrit -> "Spell hit and crit caps"
            hasSpellHit -> "Spell Hit Cap"
            hasRangedHit && hasCrit -> "Ranged Hit & Crit Caps"
            hasRangedHit -> "Ranged Hit Cap"
            hasMeleeHit && hasCrit -> "Melee Hit & Crit Caps"
            hasMeleeHit -> "Melee Hit Cap"
            labels.any { "hit" in it } && hasCrit -> "Hit and crit caps"
            statCaps.size == 1 -> statCaps.first().label.replaceFirstChar { it.uppercase() }
            else -> "Combat stat caps"
        }
    }

    fun resolveDropMeta(item: CatalogItem): GearDropMeta? {
        if (item.acquireType == ItemAcquireType.AH_BOE) return null
        item.dropSource?.let { source ->
            return GearDropMeta(
                location = item.sourceLocation,
                bossOrQuest = source.creatureName,
                dropPct = source.dropPct?.takeIf { it > 0.0 },
                sampleKills = source.sampleKills,
                isForeverVerified = source.isForeverVerified,
                bossLevel = source.levelLabel()
            )
        }
        val tsv = MakeGoldEngine.resolveBestDropRateEntry(
            itemId = item.itemId,
            preferredSourceHint = item.bossOrQuestName,
            preferredZoneHint = item.sourceLocation
        )
        val location = item.sourceLocation.ifBlank { item.acquireType.label }
        val boss = when {
            tsv != null && !tsv.sourceName.startsWith("NPC #") &&
                (item.bossOrQuestName.isBlank() || item.acquireType == ItemAcquireType.DUNGEON || item.acquireType == ItemAcquireType.RAID) ->
                tsv.sourceName
            else -> item.bossOrQuestName
        }
        return GearDropMeta(
            location = location,
            bossOrQuest = boss,
            dropPct = tsv?.dropChancePct?.takeIf { it > 0.0 },
            sampleKills = tsv?.sampleKills?.takeIf { it > 0 },
            isForeverVerified = tsv?.isForeverVerified == true,
            bossLevel = bossLevelFromDatabase(item.itemId, boss)
        )
    }

    /** Level of [boss] when the item database lists it as a source of this item. */
    private fun bossLevelFromDatabase(itemId: Int, boss: String): String? {
        val summary = ItemDisplayResolver.upgradeDbItemDetails(itemId)?.sourceSummary.orEmpty()
        if (boss.isBlank() || summary.isBlank()) return null
        // Curated names can carry a note, e.g. "Gorosh the Dervish (Arena)".
        val bossName = boss.substringBefore(" (")
        return ItemSourceSummaryParser.parse(summary).drops
            .firstOrNull { it.creatureName.equals(bossName, ignoreCase = true) }
            ?.levelLabel()
    }

    /**
     * Trusted local metadata recovered for an equipped item without mutating the stored snapshot.
     * Preserves actual equipped stats, random suffixes, and enchantments while filling missing
     * fixed stats (hit, crit, haste, defensive, healing, weapon speed, 2H flag) from local records.
     */
    internal data class ResolvedEquippedSlot(
        val equipped: EquippedSlotItem,
        val stats: CharacterStats,
        val weaponSpeedSec: Double,
        val inventoryType: Int,
        val isTwoHanded: Boolean,
        val isEffectOnlyOrUnknown: Boolean,
        val excludedReason: String? = null,
        val hasUnscoredEffects: Boolean = false,
        val effectLines: List<String> = emptyList(),
        val isShield: Boolean = false,
        val unscoredEffectClassification: UnscoredEffectClassification = UnscoredEffectClassification()
    )

    internal fun mergeMissingFixedStats(raw: CharacterStats, catalog: CharacterStats): CharacterStats = CharacterStats(
        strength = if (raw.strength != 0.0) raw.strength else catalog.strength,
        agility = if (raw.agility != 0.0) raw.agility else catalog.agility,
        stamina = if (raw.stamina != 0.0) raw.stamina else catalog.stamina,
        intellect = if (raw.intellect != 0.0) raw.intellect else catalog.intellect,
        spirit = if (raw.spirit != 0.0) raw.spirit else catalog.spirit,
        attackPower = if (raw.attackPower != 0.0) raw.attackPower else catalog.attackPower,
        spellPower = if (raw.spellPower != 0.0) raw.spellPower else catalog.spellPower,
        healingPower = if (raw.healingPower != 0.0) raw.healingPower else catalog.healingPower,
        hitPct = if (raw.hitPct != 0.0) raw.hitPct else catalog.hitPct,
        critPct = if (raw.critPct != 0.0) raw.critPct else catalog.critPct,
        hastePct = if (raw.hastePct != 0.0) raw.hastePct else catalog.hastePct,
        mp5 = if (raw.mp5 != 0.0) raw.mp5 else catalog.mp5,
        armor = if (raw.armor != 0.0) raw.armor else catalog.armor,
        weaponDps = if (raw.weaponDps != 0.0) raw.weaponDps else catalog.weaponDps,
        defense = if (raw.defense != 0.0) raw.defense else catalog.defense,
        dodgePct = if (raw.dodgePct != 0.0) raw.dodgePct else catalog.dodgePct,
        parryPct = if (raw.parryPct != 0.0) raw.parryPct else catalog.parryPct,
        blockPct = if (raw.blockPct != 0.0) raw.blockPct else catalog.blockPct,
        blockValue = if (raw.blockValue != 0.0) raw.blockValue else catalog.blockValue
    )

    internal fun isTwoHandedWeapon(item: CatalogItem): Boolean =
        item.isTwoHanded ||
            item.weaponType?.isTwoHanded == true ||
            ItemDisplayResolver.upgradeDbItemDetails(item.itemId)?.isTwoHanded == true

    private fun defaultInventoryType(slot: GearSlot): Int = when (slot) {
        GearSlot.HEAD -> 1
        GearSlot.NECK -> 2
        GearSlot.SHOULDERS -> 3
        GearSlot.CHEST -> 5
        GearSlot.WAIST -> 6
        GearSlot.LEGS -> 7
        GearSlot.FEET -> 8
        GearSlot.WRIST -> 9
        GearSlot.HANDS -> 10
        GearSlot.FINGER1, GearSlot.FINGER2 -> 11
        GearSlot.TRINKET1, GearSlot.TRINKET2 -> 12
        GearSlot.BACK -> 16
        GearSlot.MAIN_HAND -> 21
        GearSlot.OFF_HAND -> 14
        GearSlot.RANGED -> 15
    }

    /** Copy of a curated [item] without hit or crit of a kind that [scorer] can't use. */
    internal fun withSuitedHitAndCrit(item: CatalogItem, scorer: GearScore): CatalogItem {
        val suited = PlainStatLines.withoutUnsuitedHitAndCrit(
            stats = item.stats,
            details = ItemDisplayResolver.upgradeDbItemDetails(item.itemId),
            scorer = scorer
        )
        return if (suited == item.stats) item else item.copy(stats = suited)
    }

    /**
     * With a [scorer], stats and effect flags follow its profile. Classic stat text is only used when
     * the worn item has no Armory stats at all, because Armory stats are the truth.
     */
    internal fun resolveEquippedSlot(
        equipped: EquippedSlotItem,
        dbDetailsOverride: UpgradeDbItemDetails? = null,
        scorer: GearScore? = null
    ): ResolvedEquippedSlot {
        val dbMeta = dbDetailsOverride ?: ItemDisplayResolver.upgradeDbItemDetails(equipped.itemId)
        val catalogItem = if (equipped.itemId > 0) {
            ForeverCatalog.gearCatalog.firstOrNull { it.itemId == equipped.itemId }
        } else null
        val hasRandomSuffix = RandomSuffixResolver.splitBaseNameAndSuffix(equipped.name) != null ||
            (dbMeta?.name?.let { ItemDisplayResolver.extractLocalizedRandomSuffix(equipped.name, it) } != null) ||
            (catalogItem?.name?.let { ItemDisplayResolver.extractLocalizedRandomSuffix(equipped.name, it) } != null)
        val catalogIsRandomGreen = dbMeta?.isEstimatedRandomEnchant == true
        val hasArmoryStats = equipped.stats != CharacterStats()
        val dbStats = when {
            dbMeta == null -> CharacterStats()
            scorer == null -> dbMeta.stats
            hasArmoryStats -> dbMeta.numericStatsFor(scorer.attackStyle)
            else -> dbMeta.scoringStatsFor(scorer.attackStyle)
        }
        val trustedCatalogStats = when {
            dbStats != CharacterStats() && !catalogIsRandomGreen -> dbStats
            catalogItem != null && catalogItem.stats != CharacterStats() -> catalogItem.stats
            else -> CharacterStats()
        }
        val mergedStats = when {
            hasRandomSuffix || catalogIsRandomGreen -> equipped.stats.copy(
                armor = if (equipped.stats.armor != 0.0) equipped.stats.armor else (dbMeta?.stats?.armor ?: catalogItem?.stats?.armor ?: 0.0),
                weaponDps = if (equipped.stats.weaponDps != 0.0) equipped.stats.weaponDps else (dbMeta?.stats?.weaponDps ?: catalogItem?.stats?.weaponDps ?: 0.0)
            )
            trustedCatalogStats != CharacterStats() -> mergeMissingFixedStats(equipped.stats, trustedCatalogStats)
            else -> equipped.stats
        }
        val speed = equipped.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: dbMeta?.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: catalogItem?.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: 0.0
        val invType = dbMeta?.inventoryType?.takeIf { it > 0 }
            ?: catalogItem?.let {
                if (it.isTwoHanded || it.weaponType?.isTwoHanded == true) 17 else defaultInventoryType(equipped.slot)
            }
            ?: defaultInventoryType(equipped.slot)
        val isTwoHanded = invType == 17 ||
            dbMeta?.isTwoHanded == true ||
            catalogItem?.let { it.isTwoHanded || it.weaponType?.isTwoHanded == true } == true
        val effectLines = dbMeta?.effectLines.orEmpty()
        val effectClassification = UnscoredEffectClassifier.classify(
            lines = effectLines,
            itemName = dbMeta?.name?.takeIf { it.isNotBlank() } ?: equipped.name,
            knownFlavorLines = dbMeta?.flavorDescriptionLines.orEmpty(),
            fallbackHasUnscoredEffects = dbMeta?.hasUnscoredEffects == true,
            plainStats = scorer?.let { PlainStatScoring(it, countedStats = if (hasArmoryStats) null else mergedStats) }
        )
        val hasEffectLines = effectClassification.hasAny
        val isEffectOnlyOrUnknown = when {
            mergedStats == CharacterStats() -> true
            hasEffectLines && equipped.slot in setOf(GearSlot.TRINKET1, GearSlot.TRINKET2) && equipped.stats == CharacterStats() -> true
            else -> false
        }
        val lowerName = equipped.name.lowercase(Locale.ROOT)
        val isShield = dbMeta?.inventoryType == 14 ||
            dbMeta?.subclass?.contains("shield", ignoreCase = true) == true ||
            catalogItem?.armorType == ArmorType.SHIELD ||
            catalogItem?.weaponType == WeaponType.SHIELD ||
            (equipped.slot == GearSlot.OFF_HAND && mergedStats.weaponDps <= 0.05 && (
                mergedStats.blockPct > 0.0 ||
                    mergedStats.blockValue > 0.0 ||
                    lowerName.contains("shield") ||
                    lowerName.contains("buckler") ||
                    lowerName.contains("aegis") ||
                    lowerName.contains("bulwark") ||
                    lowerName.contains("barrier")
                ))
        val excludedReason = when {
            mergedStats == CharacterStats() && hasEffectLines -> "Unscored effect, stat or set bonus"
            mergedStats == CharacterStats() -> "Equipped item has unknown bonuses"
            else -> null
        }
        return ResolvedEquippedSlot(
            equipped = equipped,
            stats = mergedStats,
            weaponSpeedSec = speed,
            inventoryType = invType,
            isTwoHanded = isTwoHanded,
            isEffectOnlyOrUnknown = isEffectOnlyOrUnknown,
            excludedReason = excludedReason,
            hasUnscoredEffects = hasEffectLines,
            effectLines = effectLines,
            isShield = isShield,
            unscoredEffectClassification = effectClassification
        )
    }

    internal fun isMainHandTwoHanded(equippedBySlot: Map<GearSlot, EquippedSlotItem>): Boolean {
        val mainHand = equippedBySlot[GearSlot.MAIN_HAND] ?: return false
        return resolveEquippedSlot(mainHand).isTwoHanded
    }

    internal fun isComparableEquippedSlot(
        equipped: EquippedSlotItem?,
        dbDetailsOverride: UpgradeDbItemDetails? = null,
        scorer: GearScore? = null
    ): Boolean = equipped == null || !resolveEquippedSlot(equipped, dbDetailsOverride, scorer).isEffectOnlyOrUnknown

    /**
     * Evaluates non-AH catalog upgrades (Dungeon, Raid, Quest, Crafted) against the character's
     * current worn items, respecting class weapon/armor/relic proficiencies, faction, 2H/OH rules,
     * effect-only trinkets, and level window, enriched with `forever_drop_rates.tsv` drop probabilities.
     */
    internal fun buildDungeonCatalogEntries(
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double?,
        maxSoonLevels: Int = MAX_SOON_LEVELS,
        excludeItemIds: Set<Int> = emptySet(),
        catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
    ): List<GearBrowserEntry> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        val equippedIds = character.equippedItems.map { it.itemId }.toSet()
        val mainHandTwoHanded = isMainHandTwoHanded(equippedBySlot)
        val resolvedOffHand = equippedBySlot[GearSlot.OFF_HAND]?.let { resolveEquippedSlot(it, scorer = scorer) }

        return catalog.mapNotNull { catalogItem ->
            val rawItem = withSuitedHitAndCrit(catalogItem, scorer)
            if (rawItem.acquireType == ItemAcquireType.AH_BOE) return@mapNotNull null
            if (rawItem.itemId in excludeItemIds || rawItem.itemId in equippedIds) return@mapNotNull null
            if (character.wowClass !in rawItem.suitableClasses) return@mapNotNull null
            if (rawItem.factionOnly != null && rawItem.factionOnly != character.faction) return@mapNotNull null
            if (rawItem.requiredLevel > character.level + maxSoonLevels) return@mapNotNull null
            if (rawItem.expectedOutscaleLevel < character.level) return@mapNotNull null
            if (!ClassEquipmentRules.matchesClassRelicOrRanged(character.wowClass, rawItem)) return@mapNotNull null
            val equipCheckLevel = maxOf(character.level, rawItem.requiredLevel)
            rawItem.armorType?.let { armorType ->
                if (!ClassEquipmentRules.canEquipArmor(character.wowClass, equipCheckLevel, armorType)) {
                    return@mapNotNull null
                }
            }
            if (rawItem.slot == GearSlot.OFF_HAND && mainHandTwoHanded) return@mapNotNull null
            rawItem.weaponType?.let { weaponType ->
                val ok = if (rawItem.slot == GearSlot.OFF_HAND) {
                    ClassEquipmentRules.canEquipOffHand(
                        character.wowClass,
                        equipCheckLevel,
                        weaponType,
                        mainHandIsTwoHanded = mainHandTwoHanded
                    )
                } else {
                    ClassEquipmentRules.canEquipWeapon(character.wowClass, weaponType)
                }
                if (!ok) return@mapNotNull null
            }

            val candidateTargetSlot = resolveBestTargetSlot(rawItem, equippedBySlot, scorer, currentHit)
                ?: return@mapNotNull null
            val item = if (candidateTargetSlot == rawItem.slot) rawItem else rawItem.copy(slot = candidateTargetSlot)
            val worn = equippedBySlot[item.slot]
            val resolvedWorn = worn?.let { resolveEquippedSlot(it, scorer = scorer) }
            if (resolvedWorn?.isEffectOnlyOrUnknown == true) return@mapNotNull null
            val isTwoHand = item.slot == GearSlot.MAIN_HAND && isTwoHandedWeapon(item)
            if (isTwoHand && resolvedOffHand?.isEffectOnlyOrUnknown == true) return@mapNotNull null
            val displacedOffHand = if (isTwoHand) resolvedOffHand?.stats else null
            val explanation = scorer.explainSwap(
                old = resolvedWorn?.stats ?: CharacterStats(),
                new = item.stats,
                currentHit = currentHit,
                slot = item.slot,
                oldSpeed = resolvedWorn?.weaponSpeedSec ?: 0.0,
                newSpeed = item.weaponSpeedSec ?: 0.0,
                displacedOffHand = displacedOffHand
            ) ?: return@mapNotNull null
            if (explanation.totalDeltaPoints < 0.05) return@mapNotNull null

            val dropMeta = resolveDropMeta(item)
            val currentName = worn?.let { ItemDisplayResolver.displayName(it) } ?: "Empty ${item.slot.label} slot"
            val removedOffhandNote = if (isTwoHand && resolvedOffHand != null) {
                "Also removes ${ItemDisplayResolver.displayName(resolvedOffHand.equipped)}"
            } else null
            val levelNote = if (item.requiredLevel > character.level) "Usable at Lv ${item.requiredLevel}" else "Lv ${item.requiredLevel}+"
            val noteLines = listOfNotNull(
                explanation.summaryLine,
                removedOffhandNote,
                dropMeta?.summaryBadge(),
                levelNote
            ).joinToString("\n")

            val offer = UpgradeCandidateResult(
                item = item,
                currentItemName = currentName,
                metricDelta = explanation.totalDeltaPoints,
                pctGain = explanation.gainPercent,
                metricUnit = "pts",
                longevityLabel = noteLines,
                ahPriceCopper = null,
                copperPerDps = null,
                equippedScore = explanation.equippedScore,
                candidateScore = explanation.candidateScore
            )
            GearBrowserEntry(
                offer = offer,
                displayedDelta = explanation.totalDeltaPoints,
                gainPercent = explanation.gainPercent,
                isAhOffer = false,
                dropMeta = dropMeta,
                ptsPerGold = null
            )
        }
    }

    /** Flags the entries that [assessOffer] calls a "Small gain" or "Sidegrade". */
    internal fun markMinorGains(
        entries: List<GearBrowserEntry>,
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double?,
        playIntent: CharacterPlayIntent
    ): List<GearBrowserEntry> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        return entries.map { entry ->
            if (!isPositiveUpgrade(entry.displayedDelta, entry.gainPercent)) return@map entry
            val assessment = assessOffer(
                offer = entry.offer,
                scorer = scorer,
                equipped = equippedBySlot[entry.offer.item.slot],
                currentHit = currentHit,
                equippedBySlot = equippedBySlot,
                character = character,
                playIntent = playIntent
            )
            entry.copy(
                isMinorGain = assessment.verdict == GearComparisonVerdict.SMALL_GAIN ||
                    assessment.verdict == GearComparisonVerdict.SIDEGRADE
            )
        }
    }

    private fun resolveBestTargetSlot(
        item: CatalogItem,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>,
        scorer: GearScore,
        currentHit: Double?
    ): GearSlot? {
        val candidates = when (item.slot) {
            GearSlot.FINGER1, GearSlot.FINGER2 -> listOf(GearSlot.FINGER1, GearSlot.FINGER2)
            GearSlot.TRINKET1, GearSlot.TRINKET2 -> listOf(GearSlot.TRINKET1, GearSlot.TRINKET2)
            else -> return item.slot
        }
        val comparableCandidates = candidates.filter { slot ->
            val oldItem = equippedBySlot[slot]
            isComparableEquippedSlot(oldItem, scorer = scorer)
        }
        if (comparableCandidates.isEmpty()) return null
        return comparableCandidates.maxByOrNull { slot ->
            val oldItem = equippedBySlot[slot]
            val resolved = oldItem?.let { resolveEquippedSlot(it, scorer = scorer) }
            scorer.explainSwap(
                old = resolved?.stats ?: CharacterStats(),
                new = item.stats,
                currentHit = currentHit,
                slot = slot,
                oldSpeed = resolved?.weaponSpeedSec ?: 0.0,
                newSpeed = item.weaponSpeedSec ?: 0.0
            )?.totalDeltaPoints ?: Double.NEGATIVE_INFINITY
        }
    }

    internal data class UnifiedGearSwapEvaluation(
        val deltaPoints: Double,
        val equippedScore: Double,
        val candidateScore: Double,
        val gainPercent: Double,
        val ptsPerGold: Double?,
        val liveExplanation: GearSwapExplanation?,
        val removedOffhandName: String? = null,
        val combinedReplacedStats: CharacterStats? = null,
        val isInvalidSwap: Boolean = false,
        val resolvedEquipped: ResolvedEquippedSlot? = null,
        val resolvedOffHand: ResolvedEquippedSlot? = null,
        val equippedUnknown: Boolean = false,
        val candidateUnknown: Boolean = false,
        val mainHandTwoHandedForOh: Boolean = false,
        val offHandUnknownFor2H: Boolean = false,
        val missingHitForCap: Boolean = false,
        val candidateWeaponSpeedSec: Double = 0.0,
        val isTwoHandSwap: Boolean = false,
        val isSyntheticFixture: Boolean = false
    ) {
        val isUnreliableMissingData: Boolean
            get() = isInvalidSwap || equippedUnknown || candidateUnknown || missingHitForCap
    }

    internal const val MIN_UPGRADE_DELTA_PTS = WHATIF_MIN_DISPLAYED_UPGRADE_PTS

    internal fun isPositiveUpgrade(deltaPoints: Double, gainPercent: Double): Boolean =
        deltaPoints >= MIN_UPGRADE_DELTA_PTS && gainPercent > 0.0

    internal fun evaluateOffer(
        offer: UpgradeCandidateResult,
        scorer: GearScore?,
        equipped: EquippedSlotItem?,
        currentHit: Double?,
        candidateStatsOverride: CharacterStats? = null,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>? = null
    ): UnifiedGearSwapEvaluation {
        val resolvedEquipped = equipped?.let { resolveEquippedSlot(it, scorer = scorer) }
        val isTwoHandSwap = offer.item.slot == GearSlot.MAIN_HAND && isTwoHandedWeapon(offer.item)
        val displacedOffHandItem = if (isTwoHandSwap) equippedBySlot?.get(GearSlot.OFF_HAND) else null
        val resolvedOffHand = displacedOffHandItem?.let { resolveEquippedSlot(it, scorer = scorer) }
        val mainHandTwoHandedForOh = offer.item.slot == GearSlot.OFF_HAND &&
            equippedBySlot != null &&
            isMainHandTwoHanded(equippedBySlot)
        val offHandUnknownFor2H = isTwoHandSwap && resolvedOffHand?.isEffectOnlyOrUnknown == true
        val equippedUnknown = resolvedEquipped?.isEffectOnlyOrUnknown == true
        val isInvalidSwap = mainHandTwoHandedForOh || offHandUnknownFor2H

        val candidateStats = candidateStatsOverride ?: offer.item.stats
        val candidateUnknown = candidateStats == CharacterStats()
        val candidateSpeed = offer.item.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: ItemDisplayResolver.upgradeDbItemDetails(offer.item.itemId)?.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: 0.0
        val displacedOffHandStats = if (isTwoHandSwap && resolvedOffHand != null && !resolvedOffHand.isEffectOnlyOrUnknown) {
            resolvedOffHand.stats
        } else {
            null
        }
        val removedOffhandName = if (isTwoHandSwap && displacedOffHandItem != null) {
            ItemDisplayResolver.displayName(displacedOffHandItem)
        } else {
            null
        }
        val combinedReplacedStats = if (resolvedEquipped != null) {
            if (displacedOffHandStats != null) resolvedEquipped.stats + displacedOffHandStats else resolvedEquipped.stats
        } else {
            displacedOffHandStats
        }

        val liveSwap = if (scorer != null &&
            !isInvalidSwap &&
            !equippedUnknown &&
            !candidateUnknown
        ) {
            scorer.explainSwap(
                old = resolvedEquipped?.stats ?: CharacterStats(),
                new = candidateStats,
                currentHit = currentHit,
                slot = offer.item.slot,
                oldSpeed = resolvedEquipped?.weaponSpeedSec ?: 0.0,
                newSpeed = candidateSpeed,
                displacedOffHand = displacedOffHandStats
            )
        } else {
            null
        }
        val missingHitForCap = scorer != null &&
            !isInvalidSwap &&
            !equippedUnknown &&
            !candidateUnknown &&
            liveSwap == null
        val blockStaleFallback = isInvalidSwap ||
            equippedUnknown ||
            (candidateUnknown && (scorer != null || (offer.metricDelta == 0.0 && offer.candidateScore == 0.0)))
        val isSyntheticZeroBaselineFixture = liveSwap != null &&
            liveSwap.equippedScore <= 0.0 &&
            offer.equippedScore <= 0.0 &&
            offer.pctGain > 0.0 &&
            offer.pctGain < 99.9 &&
            !offer.isRandomSuffixRollEstimate
        val useLiveScores = liveSwap != null &&
            !isSyntheticZeroBaselineFixture &&
            (equipped != null || offer.equippedScore <= 0.0)
        val deltaPoints = when {
            blockStaleFallback -> 0.0
            isSyntheticZeroBaselineFixture -> offer.metricDelta
            else -> liveSwap?.totalDeltaPoints ?: offer.metricDelta
        }
        val equippedScore = when {
            blockStaleFallback -> 0.0
            isSyntheticZeroBaselineFixture -> offer.equippedScore
            useLiveScores -> liveSwap.equippedScore
            offer.equippedScore > 0.0 -> offer.equippedScore
            else -> liveSwap?.equippedScore ?: offer.equippedScore
        }
        val candidateScore = when {
            blockStaleFallback -> equippedScore
            isSyntheticZeroBaselineFixture -> offer.metricDelta
            useLiveScores -> liveSwap.candidateScore
            offer.candidateScore != 0.0 || offer.equippedScore > 0.0 -> offer.candidateScore
            else -> liveSwap?.candidateScore ?: deltaPoints
        }
        val gainPercent = when {
            blockStaleFallback -> 0.0
            isSyntheticZeroBaselineFixture -> offer.pctGain
            useLiveScores -> liveSwap.gainPercent
            offer.gainPercent != 0.0 -> offer.gainPercent
            liveSwap != null -> liveSwap.gainPercent
            else -> GearScore.computeGainPercent(equippedScore, candidateScore)
        }
        val ptsPerGold = if (blockStaleFallback) {
            null
        } else {
            offer.ahPriceCopper?.takeIf { it > 0L }?.let { copper ->
                deltaPoints / (copper / 10_000.0)
            } ?: offer.gainPerGold
        }
        return UnifiedGearSwapEvaluation(
            deltaPoints = deltaPoints,
            equippedScore = equippedScore,
            candidateScore = candidateScore,
            gainPercent = gainPercent,
            ptsPerGold = ptsPerGold,
            liveExplanation = liveSwap,
            removedOffhandName = removedOffhandName,
            combinedReplacedStats = combinedReplacedStats,
            isInvalidSwap = isInvalidSwap,
            resolvedEquipped = resolvedEquipped,
            resolvedOffHand = resolvedOffHand,
            equippedUnknown = equippedUnknown,
            candidateUnknown = candidateUnknown,
            mainHandTwoHandedForOh = mainHandTwoHandedForOh,
            offHandUnknownFor2H = offHandUnknownFor2H,
            missingHitForCap = missingHitForCap,
            candidateWeaponSpeedSec = candidateSpeed,
            isTwoHandSwap = isTwoHandSwap,
            isSyntheticFixture = isSyntheticZeroBaselineFixture
        )
    }

    internal fun assessOffer(
        offer: UpgradeCandidateResult,
        scorer: GearScore?,
        equipped: EquippedSlotItem?,
        currentHit: Double?,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>? = null,
        character: ForeverCharacter? = null,
        playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        candidateStatsOverride: CharacterStats? = null,
        candidateEffectLines: List<String> = emptyList(),
        candidateWeaponSpeedOverride: Double? = null,
        precomputedEval: UnifiedGearSwapEvaluation? = null
    ): GearComparisonAssessment {
        val eval = precomputedEval ?: evaluateOffer(
            offer = offer,
            scorer = scorer,
            equipped = equipped,
            currentHit = currentHit,
            candidateStatsOverride = candidateStatsOverride,
            equippedBySlot = equippedBySlot
        )
        return GearComparisonAssessor.assess(
            offer = offer,
            eval = eval,
            scorer = scorer,
            equipped = equipped,
            equippedBySlot = equippedBySlot,
            currentHit = currentHit,
            character = character,
            playIntent = playIntent,
            candidateStatsOverride = candidateStatsOverride,
            candidateEffectLines = candidateEffectLines,
            candidateWeaponSpeedOverride = candidateWeaponSpeedOverride
        )
    }

    internal fun wrapAhOffer(
        offer: UpgradeCandidateResult,
        scorer: GearScore,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>,
        currentHit: Double?
    ): GearBrowserEntry {
        val equipped = equippedBySlot[offer.item.slot]
        val eval = evaluateOffer(
            offer = offer,
            scorer = scorer,
            equipped = equipped,
            currentHit = currentHit,
            equippedBySlot = equippedBySlot
        )
        val syncedOffer = offer.copy(
            metricDelta = eval.deltaPoints,
            pctGain = eval.gainPercent,
            equippedScore = eval.equippedScore,
            candidateScore = eval.candidateScore
        )
        val isAh = syncedOffer.item.acquireType == ItemAcquireType.AH_BOE ||
            (syncedOffer.ahPriceCopper != null && syncedOffer.ahPriceCopper > 0L)
        return GearBrowserEntry(
            offer = syncedOffer,
            displayedDelta = eval.deltaPoints,
            gainPercent = eval.gainPercent,
            isAhOffer = isAh,
            dropMeta = if (isAh) null else resolveDropMeta(syncedOffer.item),
            ptsPerGold = if (syncedOffer.isRandomSuffixRollEstimate) null else eval.ptsPerGold
        )
    }

    fun isRandomSuffixOffer(offer: UpgradeCandidateResult): Boolean =
        offer.isRandomSuffixRollEstimate ||
            !offer.evaluatedSuffixLabel.isNullOrBlank() ||
            RandomSuffixResolver.splitBaseNameAndSuffix(offer.item.name) != null

    fun isSuffixEntry(entry: GearBrowserEntry): Boolean =
        entry.isAhOffer && isRandomSuffixOffer(entry.offer)

    val DEFAULT_SOURCE = GearUpgradeSourceFilter.DUNGEONS

    /** Reads a saved source. Unknown values, such as the removed "ALL", fall back to the default. */
    fun resolveSourceFilter(rawName: String?): GearUpgradeSourceFilter =
        GearUpgradeSourceFilter.entries.firstOrNull { it.name == rawName?.trim() } ?: DEFAULT_SOURCE

    fun defaultSortOrder(sourceFilter: GearUpgradeSourceFilter): GearUpgradeSortOrder = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> GearUpgradeSortOrder.BEST_VALUE
        GearUpgradeSourceFilter.DUNGEONS -> GearUpgradeSortOrder.LARGEST_GAIN
    }

    fun availableSortOrders(sourceFilter: GearUpgradeSourceFilter): List<GearUpgradeSortOrder> = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> listOf(GearUpgradeSortOrder.BEST_VALUE, GearUpgradeSortOrder.LARGEST_GAIN)
        GearUpgradeSourceFilter.DUNGEONS ->
            listOf(GearUpgradeSortOrder.LARGEST_GAIN, GearUpgradeSortOrder.LOWEST_ITEM_LEVEL)
    }

    fun formatUpgradeCountSummary(
        displayedCount: Int,
        totalMatchingCount: Int = displayedCount,
        sortOrder: GearUpgradeSortOrder = GearUpgradeSortOrder.LARGEST_GAIN
    ): String = when {
        displayedCount <= 0 -> "0 upgrades"
        // The lowest item levels aren't the "top" upgrades.
        sortOrder == GearUpgradeSortOrder.LOWEST_ITEM_LEVEL -> when {
            totalMatchingCount > displayedCount -> "$displayedCount of $totalMatchingCount upgrades"
            displayedCount == 1 -> "1 upgrade"
            else -> "$displayedCount upgrades"
        }
        totalMatchingCount > displayedCount -> "Top $displayedCount of $totalMatchingCount upgrades"
        displayedCount == 1 -> "Top 1 upgrade"
        else -> "Top $displayedCount upgrades"
    }

    fun effectiveSortOrder(
        sourceFilter: GearUpgradeSourceFilter,
        sortOrder: GearUpgradeSortOrder
    ): GearUpgradeSortOrder = if (sortOrder in availableSortOrders(sourceFilter)) {
        sortOrder
    } else {
        defaultSortOrder(sourceFilter)
    }

    fun resolveSortOrder(
        sourceFilter: GearUpgradeSourceFilter,
        rawName: String?
    ): GearUpgradeSortOrder {
        val parsed = rawName?.trim()?.let { name ->
            GearUpgradeSortOrder.entries.firstOrNull { it.name == name }
        }
        return effectiveSortOrder(sourceFilter, parsed ?: defaultSortOrder(sourceFilter))
    }

    fun defaultSortOrdersBySource(): Map<GearUpgradeSourceFilter, GearUpgradeSortOrder> =
        GearUpgradeSourceFilter.entries.associateWith { defaultSortOrder(it) }

    fun encodeSortOrdersBySource(map: Map<GearUpgradeSourceFilter, GearUpgradeSortOrder>): String =
        GearUpgradeSourceFilter.entries.joinToString(",") { source ->
            val resolved = effectiveSortOrder(source, map[source] ?: defaultSortOrder(source))
            "${source.name}=${resolved.name}"
        }

    fun decodeSortOrdersBySource(raw: String?): Map<GearUpgradeSourceFilter, GearUpgradeSortOrder> {
        val result = defaultSortOrdersBySource().toMutableMap()
        if (raw.isNullOrBlank()) return result
        raw.split(',').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@forEach
            val sourceKey = pair.substring(0, idx).trim()
            val sortKey = pair.substring(idx + 1).trim()
            val source = GearUpgradeSourceFilter.entries.firstOrNull { it.name == sourceKey } ?: return@forEach
            result[source] = resolveSortOrder(source, sortKey)
        }
        return result
    }

    internal data class SuffixReferencePrices(
        val marketCopper: Long?,
        val medianCopper: Long?,
        val avg7dCopper: Long?,
        val minBuyoutCopper: Long?
    )

    internal fun resolveSuffixReferencePrices(
        offer: UpgradeCandidateResult,
        marketItem: MarketItemSnapshot?
    ): SuffixReferencePrices = SuffixReferencePrices(
        marketCopper = offer.baseMarketCopper?.takeIf { it > 0L }
            ?: marketItem?.marketValueCopper?.takeIf { it > 0L },
        medianCopper = offer.baseMedianCopper?.takeIf { it > 0L }
            ?: marketItem?.marketMedianCopper?.takeIf { it > 0L },
        avg7dCopper = offer.baseAvg7dCopper?.takeIf { it > 0L }
            ?: marketItem?.marketAvg7dCopper?.takeIf { it > 0L },
        minBuyoutCopper = offer.ahPriceCopper?.takeIf { it > 0L }
            ?: marketItem?.minBuyoutCopper?.takeIf { it > 0L }
    )

    internal fun formatSuffixReferencePriceLine(
        prices: SuffixReferencePrices,
        quoteAgeLabel: String? = null,
        formatCopper: (Long) -> String = ::formatGoldCompact
    ): String? {
        val parts = buildList {
            prices.marketCopper?.let { add("Base market: ${formatCopper(it)}") }
            when {
                prices.medianCopper != null -> {
                    val prefix = if (isEmpty()) "Base median: " else "Median: "
                    add("$prefix${formatCopper(prices.medianCopper)}")
                }
                prices.avg7dCopper != null -> {
                    val prefix = if (isEmpty()) "Base 7d avg: " else "7d avg: "
                    add("$prefix${formatCopper(prices.avg7dCopper)}")
                }
            }
            if (isEmpty() && prices.minBuyoutCopper != null) {
                add("Base min buyout: ${formatCopper(prices.minBuyoutCopper)}")
            }
        }
        if (parts.isEmpty()) return null
        val priceText = parts.joinToString(" · ")
        return if (!quoteAgeLabel.isNullOrBlank()) "$priceText · $quoteAgeLabel" else priceText
    }

    internal data class GearCardMarketDiffLabels(
        val marketLabel: String? = null,
        val quoteAgeLabel: String? = null
    )

    /**
     * Returns realm/pool and scan-age labels for a Gear card only when they differ from what the
     * Gear summary box already displays (or when the summary box is not showing an AH scan age).
     * A saved offer (old listing or carried-forward quote) always shows its own age.
     */
    internal fun resolveCardMarketAndAgeDiff(
        activeRegion: WowRegion,
        activeRuleset: WowRuleset,
        marketItem: MarketItemSnapshot?,
        summaryScanObservedMs: Long?,
        summaryShowsScanAge: Boolean,
        nowMs: Long,
        isCachedFallback: Boolean = false,
        isSavedListing: Boolean = false,
        formatAge: (Long, Long) -> String
    ): GearCardMarketDiffLabels {
        val cardRegion = marketItem?.observedRegion ?: activeRegion
        val cardRuleset = marketItem?.observedRuleset ?: activeRuleset
        val marketLabel = if (cardRegion != activeRegion || cardRuleset != activeRuleset) {
            "${cardRegion.code} ${cardRuleset.apiName}"
        } else {
            null
        }

        val cleanSummaryMs = summaryScanObservedMs?.takeIf { it > 0L }
        val cardObservedMs = marketItem?.observedAtEpochMs?.takeIf { it > 0L } ?: cleanSummaryMs
        val summaryAge = if (summaryShowsScanAge && cleanSummaryMs != null) {
            formatAge(cleanSummaryMs, nowMs)
        } else {
            null
        }
        val rawCardAge = cardObservedMs?.let { formatAge(it, nowMs) }
        val quoteAgeLabel = when {
            isSavedListing || marketItem?.isStale == true || marketItem?.isCarriedForward == true ->
                "Saved · ${rawCardAge ?: "age unknown"}"
            rawCardAge == null -> null
            !summaryShowsScanAge || summaryAge == null ->
                if (isCachedFallback) "Cached · $rawCardAge" else rawCardAge
            rawCardAge != summaryAge ->
                if (isCachedFallback) "Cached · $rawCardAge" else rawCardAge
            else -> null
        }
        return GearCardMarketDiffLabels(
            marketLabel = marketLabel,
            quoteAgeLabel = quoteAgeLabel
        )
    }

    fun matchesSource(entry: GearBrowserEntry, sourceFilter: GearUpgradeSourceFilter): Boolean = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> entry.isAhOffer
        GearUpgradeSourceFilter.DUNGEONS -> !entry.isAhOffer
    }

    fun withoutRaidDrops(entries: List<GearBrowserEntry>): List<GearBrowserEntry> =
        entries.filterNot { it.offer.item.acquireType == ItemAcquireType.RAID }

    fun matchesNonSlotFilters(
        entry: GearBrowserEntry,
        sourceFilter: GearUpgradeSourceFilter,
        categoryFilter: GearCategoryFilter,
        weaponSubtypeFilter: GearEquipmentSubtype?,
        maxGoldFilter: Int?,
        armorTypeFilter: ArmorType? = null
    ): Boolean {
        if (!matchesSource(entry, sourceFilter)) return false
        if (!ClassEquipmentRules.matchesCategory(entry.offer.item, categoryFilter)) return false
        if (armorTypeFilter != null && categoryFilter != GearCategoryFilter.WEAPONS) {
            if (entry.offer.item.armorType != armorTypeFilter) return false
        }
        if (categoryFilter == GearCategoryFilter.WEAPONS && weaponSubtypeFilter != null) {
            if (entry.weaponSubtype != weaponSubtypeFilter) return false
        }
        if (maxGoldFilter != null && sourceFilter != GearUpgradeSourceFilter.DUNGEONS) {
            val price = entry.offer.ahPriceCopper
            if (price != null && price > maxGoldFilter * 10_000L) return false
        }
        return true
    }

    fun computeSlotMatchCounts(
        entries: List<GearBrowserEntry>,
        slots: List<GearFilterSlot>,
        sourceFilter: GearUpgradeSourceFilter,
        categoryFilter: GearCategoryFilter,
        weaponSubtypeFilter: GearEquipmentSubtype?,
        maxGoldFilter: Int?,
        armorTypeFilter: ArmorType? = null
    ): Map<GearFilterSlot, Int> {
        val base = entries.filter {
            matchesNonSlotFilters(it, sourceFilter, categoryFilter, weaponSubtypeFilter, maxGoldFilter, armorTypeFilter)
        }
        return slots.associateWith { slot ->
            if (slot == GearFilterSlot.ALL) {
                base.size
            } else {
                base.count { it.filterSlot == slot }
            }
        }
    }

    const val CURATED_UPGRADE_LIMIT = 18
    const val CURATED_PER_SLOT_LIMIT = 3
    const val ITEM_LEVEL_PAGE_SIZE = 30

    private fun isPricedForSort(entry: GearBrowserEntry, sortOrder: GearUpgradeSortOrder): Boolean = when (sortOrder) {
        GearUpgradeSortOrder.BEST_VALUE ->
            entry.ptsPerGold != null && (entry.offer.ahPriceCopper ?: 0L) > 0L
        GearUpgradeSortOrder.LARGEST_GAIN,
        GearUpgradeSortOrder.LOWEST_ITEM_LEVEL -> true
    }

    private fun entryComparator(sortOrder: GearUpgradeSortOrder): Comparator<GearBrowserEntry> = when (sortOrder) {
        GearUpgradeSortOrder.BEST_VALUE -> compareByDescending<GearBrowserEntry> {
            isPricedForSort(it, GearUpgradeSortOrder.BEST_VALUE)
        }
            .thenByDescending { it.ptsPerGold ?: Double.NEGATIVE_INFINITY }
            .thenByDescending { it.displayedDelta }
            .thenByDescending { it.gainPercent }
            .thenByDescending { !it.offer.isUnverifiedRandomSuffixGuess }
            .thenBy { it.offer.item.itemId }
            .thenBy { it.offer.bonusKey.orEmpty() }
        GearUpgradeSortOrder.LARGEST_GAIN -> compareByDescending<GearBrowserEntry> {
            it.displayedDelta
        }
            .thenByDescending { it.gainPercent }
            .thenByDescending { it.ptsPerGold ?: -1.0 }
            .thenByDescending { !it.offer.isUnverifiedRandomSuffixGuess }
            .thenBy { it.offer.item.itemId }
            .thenBy { it.offer.bonusKey.orEmpty() }
        GearUpgradeSortOrder.LOWEST_ITEM_LEVEL -> compareBy<GearBrowserEntry> {
            if (it.itemLevel > 0) it.itemLevel else Int.MAX_VALUE
        }
            .thenByDescending { it.displayedDelta }
            .thenBy { it.offer.item.itemId }
    }

    /**
     * Curates an upgrade pool down to the top [maxTotal] candidates under [sortOrder] with per-slot
     * diversity (at most [maxPerSlot] candidates per slot, each slot's #1 candidate before adding
     * runner-ups, keeping unpriced items behind priced entries in price-based views, and using
     * confirmed status as a tie-breaker after value/gain/price) so dozens of items in one slot never
     * drown out other gear slots or high-value random-suffix AH upgrades.
     */
    fun curateUpgradeEntries(
        entries: List<GearBrowserEntry>,
        maxTotal: Int = CURATED_UPGRADE_LIMIT,
        maxPerSlot: Int = CURATED_PER_SLOT_LIMIT,
        sortOrder: GearUpgradeSortOrder = GearUpgradeSortOrder.LARGEST_GAIN
    ): List<GearBrowserEntry> {
        if (entries.isEmpty() || maxTotal <= 0 || maxPerSlot <= 0) return emptyList()
        val comparator = entryComparator(sortOrder)
        val perSlotRanked = entries
            .groupBy { it.filterSlot }
            .values
            .map { slotEntries ->
                slotEntries.sortedWith(comparator).take(maxPerSlot)
            }
        return perSlotRanked
            .flatMap { slotTop ->
                slotTop.mapIndexed { slotRank, entry -> slotRank to entry }
            }
            .sortedWith(
                compareByDescending<Pair<Int, GearBrowserEntry>> { (_, entry) ->
                    isPricedForSort(entry, sortOrder)
                }
                    .thenBy { (slotRank, _) -> slotRank }
                    .thenComparator { (_, a), (_, b) -> comparator.compare(a, b) }
            )
            .take(maxTotal)
            .map { it.second }
    }

    fun countPositiveMatches(
        entries: List<GearBrowserEntry>,
        sourceFilter: GearUpgradeSourceFilter,
        slotFilter: GearFilterSlot = GearFilterSlot.ALL,
        categoryFilter: GearCategoryFilter = GearCategoryFilter.ALL,
        weaponSubtypeFilter: GearEquipmentSubtype? = null,
        maxGoldFilter: Int? = null,
        armorTypeFilter: ArmorType? = null
    ): Int = positiveMatches(
        entries, sourceFilter, slotFilter, categoryFilter, weaponSubtypeFilter, maxGoldFilter, armorTypeFilter
    ).size

    private fun positiveMatches(
        entries: List<GearBrowserEntry>,
        sourceFilter: GearUpgradeSourceFilter,
        slotFilter: GearFilterSlot,
        categoryFilter: GearCategoryFilter,
        weaponSubtypeFilter: GearEquipmentSubtype? = null,
        maxGoldFilter: Int? = null,
        armorTypeFilter: ArmorType? = null
    ): List<GearBrowserEntry> = entries.filter { entry ->
        isPositiveUpgrade(entry.displayedDelta, entry.gainPercent) &&
            matchesNonSlotFilters(
                entry = entry,
                sourceFilter = sourceFilter,
                categoryFilter = categoryFilter,
                weaponSubtypeFilter = weaponSubtypeFilter,
                maxGoldFilter = maxGoldFilter,
                armorTypeFilter = armorTypeFilter
            ) &&
            (slotFilter == GearFilterSlot.ALL || entry.filterSlot == slotFilter)
    }

    /**
     * What the Gear list shows for the current filters. AH keeps its one curated page. Dungeon
     * upgrades stay complete apart from minor gains and low-level dungeons: "Largest +pts" starts with
     * the curated page and continues with the rest, and "Lowest ilvl" lists them by item level.
     */
    fun pageUpgradeEntries(
        entries: List<GearBrowserEntry>,
        sourceFilter: GearUpgradeSourceFilter,
        slotFilter: GearFilterSlot = GearFilterSlot.ALL,
        categoryFilter: GearCategoryFilter = GearCategoryFilter.ALL,
        sortOrder: GearUpgradeSortOrder
    ): GearUpgradePages {
        val order = effectiveSortOrder(sourceFilter, sortOrder)
        val comparator = entryComparator(order)
        val positive = positiveMatches(entries, sourceFilter, slotFilter, categoryFilter)
        val (lowDungeon, rest) = positive.partition { it.isLowDungeon }
        val (minor, matches) = rest.partition { it.isMinorGain }
        if (order == GearUpgradeSortOrder.LOWEST_ITEM_LEVEL) {
            return GearUpgradePages(
                pages = matches.sortedWith(comparator).chunked(ITEM_LEVEL_PAGE_SIZE),
                totalCount = matches.size,
                hiddenMinorCount = minor.size,
                hiddenLowDungeonCount = lowDungeon.size
            )
        }
        // Variety between slots means nothing once a single slot is picked.
        val isSingleSlot = slotFilter != GearFilterSlot.ALL
        val firstPage = filterAndSortEntries(
            entries = matches,
            sourceFilter = sourceFilter,
            categoryFilter = categoryFilter,
            sortOrder = order,
            maxPerSlot = if (isSingleSlot) CURATED_UPGRADE_LIMIT else CURATED_PER_SLOT_LIMIT
        )
        val laterPages = if (sourceFilter == GearUpgradeSourceFilter.DUNGEONS) {
            val alreadyShown = firstPage.toSet()
            matches.filterNot { it in alreadyShown }
                .groupBy { it.filterSlot }.values
                .flatMap { slotEntries -> slotEntries.sortedWith(comparator).withIndex() }
                .sortedWith(compareBy<IndexedValue<GearBrowserEntry>> { it.index }.thenBy(comparator) { it.value })
                .map { it.value }
                .chunked(CURATED_UPGRADE_LIMIT) { page -> page.sortedWith(comparator) }
        } else {
            emptyList()
        }
        return GearUpgradePages(
            pages = (listOf(firstPage) + laterPages).filter { it.isNotEmpty() },
            totalCount = matches.size,
            hiddenMinorCount = minor.size,
            hiddenLowDungeonCount = lowDungeon.size
        )
    }

    /**
     * Where to look for [slotFilter]: the other source when only it shows a match, otherwise the
     * [current] one, which can then say what it hides.
     */
    fun sourceForSlot(
        entries: List<GearBrowserEntry>,
        current: GearUpgradeSourceFilter,
        slotFilter: GearFilterSlot,
        categoryFilter: GearCategoryFilter,
        sortOrder: GearUpgradeSortOrder
    ): GearUpgradeSourceFilter {
        fun hasMatch(source: GearUpgradeSourceFilter) =
            !pageUpgradeEntries(entries, source, slotFilter, categoryFilter, sortOrder).isEmpty
        val other = GearUpgradeSourceFilter.entries.first { it != current }
        return if (!hasMatch(current) && hasMatch(other)) other else current
    }

    /** "8 minor · 12 from low-level dungeons hidden", or null when nothing is hidden. */
    fun formatHiddenUpgrades(minorCount: Int, lowDungeonCount: Int): String? {
        val parts = listOfNotNull(
            "$minorCount minor".takeIf { minorCount > 0 },
            "$lowDungeonCount from low-level dungeons".takeIf { lowDungeonCount > 0 }
        )
        return if (parts.isEmpty()) null else parts.joinToString(" · ") + " hidden"
    }

    fun emptyListMessage(
        sourceFilter: GearUpgradeSourceFilter,
        slotLabel: String?,
        categoryFilter: GearCategoryFilter,
        hiddenMinorCount: Int = 0,
        hiddenLowDungeonCount: Int = 0
    ): String {
        val source = if (sourceFilter == GearUpgradeSourceFilter.AH) "AH" else "dungeon"
        val hiddenReason = listOfNotNull(
            "minor".takeIf { hiddenMinorCount > 0 },
            "from low-level dungeons".takeIf { hiddenLowDungeonCount > 0 }
        ).joinToString(" or ")
        val target = slotLabel ?: categoryFilter.label.takeIf { categoryFilter != GearCategoryFilter.ALL }
        return when {
            hiddenReason.isNotEmpty() ->
                "All $source upgrades${target?.let { " for $it" }.orEmpty()} are hidden: $hiddenReason."
            slotLabel != null -> "No $source upgrades found for $slotLabel."
            categoryFilter != GearCategoryFilter.ALL -> "No $source upgrades found for ${categoryFilter.label}."
            else -> "No $source upgrades found for your character right now."
        }
    }

    fun filterAndSortEntries(
        entries: List<GearBrowserEntry>,
        sourceFilter: GearUpgradeSourceFilter,
        slotFilter: GearFilterSlot = GearFilterSlot.ALL,
        categoryFilter: GearCategoryFilter,
        weaponSubtypeFilter: GearEquipmentSubtype? = null,
        maxGoldFilter: Int? = null,
        sortOrder: GearUpgradeSortOrder,
        armorTypeFilter: ArmorType? = null,
        maxTotal: Int = CURATED_UPGRADE_LIMIT,
        maxPerSlot: Int = CURATED_PER_SLOT_LIMIT
    ): List<GearBrowserEntry> {
        val resolvedSortOrder = effectiveSortOrder(sourceFilter, sortOrder)
        return curateUpgradeEntries(
            entries = positiveMatches(
                entries, sourceFilter, slotFilter, categoryFilter, weaponSubtypeFilter, maxGoldFilter, armorTypeFilter
            ),
            maxTotal = maxTotal,
            maxPerSlot = maxPerSlot,
            sortOrder = resolvedSortOrder
        ).sortedWith(entryComparator(resolvedSortOrder))
    }
}
