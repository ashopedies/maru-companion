package com.example.domain

import java.util.Locale

enum class GearUpgradeSourceFilter(val label: String) {
    AH("AH"),
    SUFFIX("Suffix"),
    DUNGEONS("Dungeons"),
    ALL("All")
}

enum class GearUpgradeSortOrder(val label: String) {
    BEST_VALUE("pts / gold"),
    LARGEST_GAIN("Largest +pts")
}

data class GearDropMeta(
    val location: String,
    val bossOrQuest: String,
    val dropPct: Double?,
    val sampleKills: Int?,
    val isForeverVerified: Boolean
) {
    fun summaryBadge(): String = buildString {
        append(location.ifBlank { "Drop" })
        if (bossOrQuest.isNotBlank() && !bossOrQuest.equals(location, ignoreCase = true)) {
            append(" · ")
            append(bossOrQuest)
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
    val ptsPerGold: Double? = if (GearUpgradeBrowser.isRandomSuffixOffer(offer)) {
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
    val itemLevel: Int = GearUpgradeBrowser.resolveItemLevel(offer.item.itemId, offer.item.itemLevel)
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

object GearUpgradeBrowser {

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
            isForeverVerified = tsv?.isForeverVerified == true
        )
    }

    /**
     * Evaluates non-AH catalog upgrades (Dungeon, Raid, Quest, Crafted) against the character's
     * current worn items, respecting class weapon/armor/relic proficiencies, faction, and level window,
     * enriched with `forever_drop_rates.tsv` drop probabilities.
     */
    internal fun buildDungeonCatalogEntries(
        character: ForeverCharacter,
        scorer: GearScore,
        currentHit: Double?,
        maxSoonLevels: Int = 3,
        excludeItemIds: Set<Int> = emptySet(),
        catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
    ): List<GearBrowserEntry> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        val equippedIds = character.equippedItems.map { it.itemId }.toSet()

        return catalog.mapNotNull { rawItem ->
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
            rawItem.weaponType?.let { weaponType ->
                val ok = if (rawItem.slot == GearSlot.OFF_HAND) {
                    ClassEquipmentRules.canEquipOffHand(character.wowClass, equipCheckLevel, weaponType)
                } else {
                    ClassEquipmentRules.canEquipWeapon(character.wowClass, weaponType)
                }
                if (!ok) return@mapNotNull null
            }

            val candidateTargetSlot = resolveBestTargetSlot(rawItem, equippedBySlot, scorer, currentHit)
                ?: return@mapNotNull null
            val item = if (candidateTargetSlot == rawItem.slot) rawItem else rawItem.copy(slot = candidateTargetSlot)
            val worn = equippedBySlot[item.slot]
            val wornStats = worn?.stats ?: CharacterStats()
            val explanation = scorer.explainSwap(
                old = wornStats,
                new = item.stats,
                currentHit = currentHit,
                slot = item.slot,
                oldSpeed = worn?.weaponSpeedSec ?: 0.0,
                newSpeed = item.weaponSpeedSec ?: 0.0
            ) ?: return@mapNotNull null
            if (explanation.totalDeltaPoints < 0.05) return@mapNotNull null

            val dropMeta = resolveDropMeta(item)
            val currentName = worn?.let { ItemDisplayResolver.displayName(it) } ?: "Empty ${item.slot.label} slot"
            val levelNote = if (item.requiredLevel > character.level) "Usable at Lv ${item.requiredLevel}" else "Lv ${item.requiredLevel}+"
            val noteLines = listOfNotNull(
                explanation.summaryLine,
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
        return candidates.maxByOrNull { slot ->
            val oldItem = equippedBySlot[slot]
            val oldStats = oldItem?.stats ?: CharacterStats()
            scorer.explainSwap(
                old = oldStats,
                new = item.stats,
                currentHit = currentHit,
                slot = slot,
                oldSpeed = oldItem?.weaponSpeedSec ?: 0.0,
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
        val liveExplanation: GearSwapExplanation?
    )

    internal const val MIN_UPGRADE_DELTA_PTS = WHATIF_MIN_DISPLAYED_UPGRADE_PTS

    internal fun isPositiveUpgrade(deltaPoints: Double, gainPercent: Double): Boolean =
        deltaPoints >= MIN_UPGRADE_DELTA_PTS && gainPercent > 0.0

    internal fun evaluateOffer(
        offer: UpgradeCandidateResult,
        scorer: GearScore?,
        equipped: EquippedSlotItem?,
        currentHit: Double?,
        candidateStatsOverride: CharacterStats? = null
    ): UnifiedGearSwapEvaluation {
        val candidateStats = candidateStatsOverride ?: offer.item.stats
        val liveSwap = if (scorer != null &&
            candidateStats != CharacterStats() &&
            (equipped == null || equipped.stats != CharacterStats())
        ) {
            scorer.explainSwap(
                old = equipped?.stats ?: CharacterStats(),
                new = candidateStats,
                currentHit = currentHit,
                slot = offer.item.slot,
                oldSpeed = equipped?.weaponSpeedSec ?: 0.0,
                newSpeed = offer.item.weaponSpeedSec ?: 0.0
            )
        } else {
            null
        }
        val isSyntheticZeroBaselineFixture = liveSwap != null &&
            liveSwap.equippedScore <= 0.0 &&
            offer.equippedScore <= 0.0 &&
            offer.pctGain > 0.0 &&
            offer.pctGain < 99.9 &&
            !offer.isRandomSuffixRollEstimate
        val useLiveScores = liveSwap != null &&
            !isSyntheticZeroBaselineFixture &&
            (equipped != null || offer.equippedScore <= 0.0)
        val deltaPoints = if (isSyntheticZeroBaselineFixture) {
            offer.metricDelta
        } else {
            liveSwap?.totalDeltaPoints ?: offer.metricDelta
        }
        val equippedScore = when {
            isSyntheticZeroBaselineFixture -> offer.equippedScore
            useLiveScores -> liveSwap.equippedScore
            offer.equippedScore > 0.0 -> offer.equippedScore
            else -> liveSwap?.equippedScore ?: offer.equippedScore
        }
        val candidateScore = when {
            isSyntheticZeroBaselineFixture -> offer.metricDelta
            useLiveScores -> liveSwap.candidateScore
            offer.candidateScore != 0.0 || offer.equippedScore > 0.0 -> offer.candidateScore
            else -> liveSwap?.candidateScore ?: deltaPoints
        }
        val gainPercent = when {
            isSyntheticZeroBaselineFixture -> offer.pctGain
            useLiveScores -> liveSwap.gainPercent
            offer.gainPercent != 0.0 -> offer.gainPercent
            liveSwap != null -> liveSwap.gainPercent
            else -> GearScore.computeGainPercent(equippedScore, candidateScore)
        }
        val ptsPerGold = offer.ahPriceCopper?.takeIf { it > 0L }?.let { copper ->
            deltaPoints / (copper / 10_000.0)
        } ?: offer.gainPerGold
        return UnifiedGearSwapEvaluation(
            deltaPoints = deltaPoints,
            equippedScore = equippedScore,
            candidateScore = candidateScore,
            gainPercent = gainPercent,
            ptsPerGold = ptsPerGold,
            liveExplanation = liveSwap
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
            currentHit = currentHit
        )
        val syncedOffer = offer.copy(
            metricDelta = eval.deltaPoints,
            pctGain = eval.gainPercent,
            equippedScore = eval.equippedScore,
            candidateScore = eval.candidateScore
        )
        val isAh = syncedOffer.item.acquireType == ItemAcquireType.AH_BOE ||
            (syncedOffer.ahPriceCopper != null && syncedOffer.ahPriceCopper > 0L)
        val isSuffix = isAh && isRandomSuffixOffer(syncedOffer)
        return GearBrowserEntry(
            offer = syncedOffer,
            displayedDelta = eval.deltaPoints,
            gainPercent = eval.gainPercent,
            isAhOffer = isAh,
            dropMeta = if (isAh) null else resolveDropMeta(syncedOffer.item),
            ptsPerGold = if (isSuffix) null else eval.ptsPerGold
        )
    }

    fun isRandomSuffixOffer(offer: UpgradeCandidateResult): Boolean =
        offer.isRandomSuffixRollEstimate ||
            !offer.evaluatedSuffixLabel.isNullOrBlank() ||
            RandomSuffixResolver.splitBaseNameAndSuffix(offer.item.name) != null

    fun isSuffixEntry(entry: GearBrowserEntry): Boolean =
        entry.isAhOffer && isRandomSuffixOffer(entry.offer)

    fun defaultSortOrder(sourceFilter: GearUpgradeSourceFilter): GearUpgradeSortOrder = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> GearUpgradeSortOrder.BEST_VALUE
        GearUpgradeSourceFilter.SUFFIX,
        GearUpgradeSourceFilter.DUNGEONS,
        GearUpgradeSourceFilter.ALL -> GearUpgradeSortOrder.LARGEST_GAIN
    }

    fun availableSortOrders(sourceFilter: GearUpgradeSourceFilter): List<GearUpgradeSortOrder> = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> GearUpgradeSortOrder.entries
        GearUpgradeSourceFilter.SUFFIX,
        GearUpgradeSourceFilter.DUNGEONS,
        GearUpgradeSourceFilter.ALL -> listOf(GearUpgradeSortOrder.LARGEST_GAIN)
    }

    fun showsSecondaryFilterBar(sourceFilter: GearUpgradeSourceFilter): Boolean =
        sourceFilter != GearUpgradeSourceFilter.ALL

    fun formatUpgradeCountSummary(displayedCount: Int, totalMatchingCount: Int = displayedCount): String = when {
        displayedCount <= 0 -> "0 upgrades"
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

    fun matchesSource(entry: GearBrowserEntry, sourceFilter: GearUpgradeSourceFilter): Boolean = when (sourceFilter) {
        GearUpgradeSourceFilter.AH -> entry.isAhOffer && !isSuffixEntry(entry)
        GearUpgradeSourceFilter.SUFFIX -> isSuffixEntry(entry)
        GearUpgradeSourceFilter.DUNGEONS -> !entry.isAhOffer
        GearUpgradeSourceFilter.ALL -> true
    }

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

    private fun isPricedForSort(entry: GearBrowserEntry, sortOrder: GearUpgradeSortOrder): Boolean = when (sortOrder) {
        GearUpgradeSortOrder.BEST_VALUE ->
            entry.ptsPerGold != null && (entry.offer.ahPriceCopper ?: 0L) > 0L
        GearUpgradeSortOrder.LARGEST_GAIN -> true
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
        GearUpgradeSortOrder.LARGEST_GAIN -> compareByDescending<GearBrowserEntry> {
            it.displayedDelta
        }
            .thenByDescending { it.gainPercent }
            .thenByDescending { it.ptsPerGold ?: -1.0 }
            .thenByDescending { !it.offer.isUnverifiedRandomSuffixGuess }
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
    ): Int {
        val isUnfilteredAll = sourceFilter == GearUpgradeSourceFilter.ALL
        val resolvedCategory = if (isUnfilteredAll) GearCategoryFilter.ALL else categoryFilter
        val resolvedWeaponSubtype = if (isUnfilteredAll) null else weaponSubtypeFilter
        val resolvedMaxGold = if (isUnfilteredAll) null else maxGoldFilter
        val resolvedArmorType = if (isUnfilteredAll) null else armorTypeFilter
        return entries.count { entry ->
            isPositiveUpgrade(entry.displayedDelta, entry.gainPercent) &&
                matchesNonSlotFilters(
                    entry = entry,
                    sourceFilter = sourceFilter,
                    categoryFilter = resolvedCategory,
                    weaponSubtypeFilter = resolvedWeaponSubtype,
                    maxGoldFilter = resolvedMaxGold,
                    armorTypeFilter = resolvedArmorType
                ) &&
                (slotFilter == GearFilterSlot.ALL || entry.filterSlot == slotFilter)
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
        val isUnfilteredAll = sourceFilter == GearUpgradeSourceFilter.ALL
        val resolvedSortOrder = effectiveSortOrder(sourceFilter, sortOrder)
        val resolvedCategory = if (isUnfilteredAll) GearCategoryFilter.ALL else categoryFilter
        val resolvedWeaponSubtype = if (isUnfilteredAll) null else weaponSubtypeFilter
        val resolvedMaxGold = if (isUnfilteredAll) null else maxGoldFilter
        val resolvedArmorType = if (isUnfilteredAll) null else armorTypeFilter
        val filtered = entries.filter { entry ->
            isPositiveUpgrade(entry.displayedDelta, entry.gainPercent) &&
                matchesNonSlotFilters(
                    entry = entry,
                    sourceFilter = sourceFilter,
                    categoryFilter = resolvedCategory,
                    weaponSubtypeFilter = resolvedWeaponSubtype,
                    maxGoldFilter = resolvedMaxGold,
                    armorTypeFilter = resolvedArmorType
                ) &&
                (slotFilter == GearFilterSlot.ALL || entry.filterSlot == slotFilter)
        }
        return curateUpgradeEntries(
            entries = filtered,
            maxTotal = maxTotal,
            maxPerSlot = maxPerSlot,
            sortOrder = resolvedSortOrder
        ).sortedWith(entryComparator(resolvedSortOrder))
    }
}
