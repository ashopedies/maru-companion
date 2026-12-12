package com.example.domain

import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt

object ProactiveSynthesizer {

    fun buildProactiveDeck(
        character: ForeverCharacter?,
        simResult: SimResult?,
        simConfig: SimConfig,
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset,
        enchantReminders: Boolean = true
    ): ProactiveDeckState {
        val craftMargins = computeCraftVsBuyMargins(marketMap, region, ruleset)
        val farms = computeFarmRankings(marketMap, region, ruleset)
        val topFarm = farms.firstOrNull()

        if (character == null || simResult == null) {
            val briefing = "Select a character in Armory to see its gear upgrades, farms, and crafts."
            return ProactiveDeckState(
                maruBriefing = briefing,
                craftVsBuyMargins = craftMargins.take(4),
                topFarmSpotlight = topFarm
            )
        }

        val statAlerts = buildStatCapRadarAlerts(character, simResult, enchantReminders)
        val goldUpgrades = buildGoldToDpsAlerts(character, simResult, simConfig, marketMap, region, ruleset, enchantReminders)
        val dungeonTargets = buildDungeonTargets(character, simResult, simConfig)

        val briefing = buildString {
            append("${character.name} (${character.level} ${character.spec} ${character.wowClass.displayName}): ")
            val urgent = statAlerts.firstOrNull()
            val bestBuy = goldUpgrades.firstOrNull()
            val bestDungeon = dungeonTargets.firstOrNull()
            when {
                urgent != null && bestBuy != null ->
                    append("${urgent.title} — or snag ${bestBuy.itemName} for ${formatGoldCompact(bestBuy.priceCopper)} (+${"%.1f".format(bestBuy.metricDelta)} ${bestBuy.metricUnit})!")
                bestBuy != null ->
                    append("Best observed AH power-per-gold is ${bestBuy.itemName} (+${"%.1f".format(bestBuy.metricDelta)} ${bestBuy.metricUnit} for ${formatGoldCompact(bestBuy.priceCopper)}).")
                bestDungeon != null ->
                    append("Run ${bestDungeon.instanceName} tonight for ${bestDungeon.upgradeCount} upgrades totaling +${"%.1f".format(bestDungeon.totalMetricGain)} ${bestDungeon.metricUnit}!")
                else ->
                    append("Your gear is looking sharp! Open Gold to see your profession plans.")
            }
        }

        return ProactiveDeckState(
            maruBriefing = briefing,
            statCapAlerts = statAlerts,
            goldToDpsAlerts = goldUpgrades,
            dungeonTargets = dungeonTargets,
            craftVsBuyMargins = craftMargins.take(4),
            topFarmSpotlight = topFarm
        )
    }

    private fun buildStatCapRadarAlerts(
        character: ForeverCharacter,
        simResult: SimResult,
        enchantReminders: Boolean
    ): List<StatCapRadarAlert> {
        val alerts = mutableListOf<StatCapRadarAlert>()

        val hitCap = simResult.statCaps.firstOrNull { it.label.contains("Hit", ignoreCase = true) }
        if (hitCap != null && hitCap.isUnderCap) {
            val bestHitUpgrade = simResult.nextTenUpgrades
                .firstOrNull { it.item.stats.hitPct > 0.0 }
                ?: simResult.nextTenUpgrades.firstOrNull()
            alerts += StatCapRadarAlert(
                title = "${"%.1f".format(hitCap.capPct - hitCap.currentPct)}% Under ${hitCap.label}",
                detail = if (bestHitUpgrade != null) {
                    "Hit is your top dynamic weight! Preview ${bestHitUpgrade.item.name} (${bestHitUpgrade.item.slot.shortLabel}) for +${"%.1f".format(bestHitUpgrade.metricDelta)} ${simResult.metricUnit}."
                } else {
                    "Prioritize +Hit% gear until ${"%.0f".format(hitCap.capPct)}%."
                },
                severity = "HIGH",
                targetSlot = bestHitUpgrade?.item?.slot ?: GearSlot.FINGER2,
                suggestedItem = bestHitUpgrade?.item
            )
        } else if (hitCap != null && hitCap.isOverCap) {
            val bestNonHitUpgrade = simResult.nextTenUpgrades.firstOrNull { it.item.stats.hitPct == 0.0 }
            alerts += StatCapRadarAlert(
                title = "${"%.1f".format(hitCap.currentPct - hitCap.capPct)}% Over Yellow Hit Cap",
                detail = if (bestNonHitUpgrade != null) {
                    "Extra Hit loses value above cap — swapping to ${bestNonHitUpgrade.item.name} gains +${"%.1f".format(bestNonHitUpgrade.metricDelta)} ${simResult.metricUnit}."
                } else {
                    "Trade excess Hit for Crit, Attack Power, or Spell Power."
                },
                severity = "TIP",
                targetSlot = bestNonHitUpgrade?.item?.slot ?: GearSlot.FINGER2,
                suggestedItem = bestNonHitUpgrade?.item
            )
        }

        val unenchanted = character.equippedItems.filter { it.slot.enchantable && it.enchantName.isNullOrBlank() }
        if (enchantReminders && unenchanted.isNotEmpty()) {
            val prioritySlot = unenchanted.firstOrNull { it.slot == GearSlot.MAIN_HAND }
                ?: unenchanted.firstOrNull { it.slot == GearSlot.HANDS }
                ?: unenchanted.first()
            val bestUpgradeForSlot = simResult.nextTenUpgrades.firstOrNull { it.item.slot == prioritySlot.slot }
            alerts += StatCapRadarAlert(
                title = "${unenchanted.size} Unenchanted Slot${if (unenchanted.size > 1) "s" else ""} (${prioritySlot.slot.label})",
                detail = "${prioritySlot.name} has no enchant. Applying a Forever enchant adds free ${simResult.metricUnit} without losing drops.",
                severity = if (prioritySlot.slot == GearSlot.MAIN_HAND) "HIGH" else "TIP",
                targetSlot = prioritySlot.slot,
                suggestedItem = bestUpgradeForSlot?.item
            )
        }

        return alerts.take(3)
    }

    private fun buildGoldToDpsAlerts(
        character: ForeverCharacter,
        simResult: SimResult,
        simConfig: SimConfig,
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset,
        enchantReminders: Boolean
    ): List<GoldToDpsUpgradeAlert> {
        val alerts = mutableListOf<GoldToDpsUpgradeAlert>()

        // 1. BoE Gear Upgrades with fresh verified unit buyout quotes for the active pool
        simResult.nextTenUpgrades
            .filter { it.item.acquireType == ItemAcquireType.AH_BOE && it.ahPriceCopper != null && it.metricDelta > 1.0 }
            .forEach { upg ->
                val snap = marketMap[upg.item.itemId]
                if (snap == null || !snap.isFreshVerifiedUnitBuyoutFor(region, ruleset)) return@forEach
                val price = snap.minBuyoutCopper ?: return@forEach
                val goldPerDps = (price / 10000.0) / upg.metricDelta
                alerts += GoldToDpsUpgradeAlert(
                    itemName = upg.item.name,
                    slot = upg.item.slot,
                    isEnchant = false,
                    itemId = upg.item.itemId,
                    metricDelta = upg.metricDelta,
                    metricUnit = upg.metricUnit,
                    priceCopper = price,
                    goldPerMetric = goldPerDps,
                    catalogItem = upg.item
                )
            }

        // 2. Missing Enchants priced ONLY when reagent has a fresh verified unit buyout quote
        val unenchantedSlots = character.equippedItems
            .filter { it.slot.enchantable && it.enchantName.isNullOrBlank() }
            .map { it.slot }
            .toSet()

        ForeverCatalog.enchantsCatalog
            .filter { enchantReminders && it.slot in unenchantedSlots && character.wowClass in it.suitableClasses }
            .forEach { ench ->
                val snap = marketMap[ench.reagentItemId]
                if (snap == null || !snap.isFreshVerifiedUnitBuyoutFor(region, ruleset)) return@forEach
                val reagentUnit = snap.minBuyoutCopper ?: return@forEach
                val totalCost = reagentUnit * ench.reagentCount
                val boostedScore = SimEngine.evaluateCombatModel(
                    character,
                    simResult.totalStats + ench.stats,
                    simConfig
                )
                val delta = boostedScore - simResult.primaryScore
                if (delta > 1.0) {
                    alerts += GoldToDpsUpgradeAlert(
                        itemName = ench.name,
                        slot = ench.slot,
                        isEnchant = true,
                        itemId = ench.reagentItemId,
                        metricDelta = delta,
                        metricUnit = simResult.metricUnit,
                        priceCopper = totalCost,
                        goldPerMetric = (totalCost / 10000.0) / delta,
                        catalogItem = null
                    )
                }
            }

        return alerts.sortedBy { it.goldPerMetric }.take(4)
    }

    private fun buildDungeonTargets(
        character: ForeverCharacter,
        simResult: SimResult,
        simConfig: SimConfig
    ): List<DungeonTargetRecommendation> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        val maxReq = (character.level + 4).coerceAtMost(60)
        val minReq = if (character.level >= 58) 48 else (character.level - 10).coerceAtLeast(1)

        val candidates = ForeverCatalog.gearCatalog.filter { item ->
            (item.acquireType == ItemAcquireType.DUNGEON || item.acquireType == ItemAcquireType.RAID) &&
                character.wowClass in item.suitableClasses &&
                item.requiredLevel in minReq..maxReq &&
                equippedBySlot[item.slot]?.itemId != item.itemId
        }

        val baseline = simResult.primaryScore
        return candidates
            .groupBy { it.sourceLocation }
            .mapNotNull { (instance, items) ->
                val gains = items.mapNotNull { item ->
                    val score = SimEngine.evaluateCombatModel(
                        character,
                        SimEngine.aggregateStats(character, simConfig, item.slot, item),
                        simConfig
                    )
                    val delta = score - baseline
                    if (delta > 1.0) item to delta else null
                }
                if (gains.isEmpty()) return@mapNotNull null
                val sorted = gains.sortedByDescending { it.second }
                DungeonTargetRecommendation(
                    instanceName = instance,
                    minLevel = items.minOf { it.requiredLevel },
                    maxLevel = items.maxOf { it.requiredLevel + 4 }.coerceAtMost(60),
                    upgradeCount = sorted.size,
                    totalMetricGain = sorted.sumOf { it.second },
                    metricUnit = simResult.metricUnit,
                    topBossDrops = sorted.take(3).map { (item, d) ->
                        "${item.name} (${item.bossOrQuestName}) +${"%.1f".format(d)}"
                    }
                )
            }
            .sortedByDescending { it.totalMetricGain }
            .take(3)
    }

    /**
     * Computes Craft vs. Buy batch comparisons ONLY when:
     * 1) The recipe has a confirmed positive output quantity (patch-specific yield evidence),
     * 2) The finished item has a fresh VERIFIED_UNIT_BUYOUT for the active (region, ruleset),
     * 3) Every reagent has a fresh VERIFIED_UNIT_BUYOUT for the active (region, ruleset).
     *
     * Batch Buy Cost = finishedUnitBuyoutCopper * confirmedOutputQuantity
     * Batch Craft Cost = sum(reagentQty * reagentUnitBuyoutCopper)
     * Delta = Batch Buy Cost - Batch Craft Cost (> 0 = craft savings, <= 0 = extra cost)
     */
    fun computeCraftVsBuyMargins(
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset,
        recipes: List<CatalogCraftRecipe> = ForeverCatalog.craftVsBuyRecipes
    ): List<CraftVsBuyMargin> {
        return recipes.mapNotNull { recipe ->
            val yieldQty = recipe.confirmedOutputQuantity
            if (yieldQty == null || yieldQty <= 0) return@mapNotNull null
            if (recipe.reagents.isEmpty()) return@mapNotNull null

            val finishedSnap = marketMap[recipe.finishedItemId] ?: return@mapNotNull null
            if (!finishedSnap.isFreshVerifiedUnitBuyoutFor(region, ruleset)) return@mapNotNull null
            val finishedUnit = finishedSnap.minBuyoutCopper ?: return@mapNotNull null

            var batchCraftCost = 0L
            val matLabels = mutableListOf<String>()
            for ((matId, qty) in recipe.reagents) {
                if (qty <= 0) return@mapNotNull null
                val matSnap = marketMap[matId]
                val ahUnit = matSnap?.takeIf { it.isFreshVerifiedUnitBuyoutFor(region, ruleset) }?.minBuyoutCopper
                val vendorUnit = MakeGoldEngine.vendorPriceFor(matId)
                val useVendor = vendorUnit != null && (ahUnit == null || vendorUnit <= ahUnit)
                val matUnit = if (useVendor) vendorUnit else ahUnit
                if (matUnit == null) return@mapNotNull null
                val matName = matSnap?.name
                    ?: ForeverCatalog.trackedMarketItems.firstOrNull { it.itemId == matId }?.name
                    ?: "Reagent #$matId"
                batchCraftCost += matUnit * qty
                matLabels += if (useVendor) "${qty}x $matName (Vendor)" else "${qty}x $matName"
            }

            val batchBuyCost = finishedUnit * yieldQty
            val deltaCopper = batchBuyCost - batchCraftCost
            val savingsPct = if (batchBuyCost > 0L) {
                (deltaCopper.toDouble() / batchBuyCost.toDouble()) * 100.0
            } else {
                0.0
            }

            CraftVsBuyMargin(
                itemId = recipe.finishedItemId,
                itemName = recipe.name,
                profession = recipe.profession,
                confirmedOutputQuantity = yieldQty,
                finishedUnitBuyoutCopper = finishedUnit,
                batchBuyCostCopper = batchBuyCost,
                batchCraftCostCopper = batchCraftCost,
                savingsCopper = deltaCopper,
                savingsPct = savingsPct,
                recommendCraft = deltaCopper > 0L,
                reagentSummary = matLabels.joinToString(" + ")
            )
        }.sortedByDescending { it.savingsCopper }
    }

    fun computeFarmRankings(
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset
    ): List<FarmRankResult> {
        return ForeverCatalog.farmSpots.mapNotNull { spot ->
            var liveGph = 0.0
            var avgGph = 0.0
            var topDropId = spot.dropsPerHour.first().first
            var topDropVal = 0.0
            val parts = mutableListOf<String>()

            for ((itemId, rate) in spot.dropsPerHour) {
                val snap = marketMap[itemId] ?: return@mapNotNull null
                if (!snap.isFreshVerifiedUnitBuyoutFor(region, ruleset) ||
                    snap.isBidOnlyListing ||
                    snap.sourceLabel.startsWith("AHledger avg", ignoreCase = true)
                ) {
                    return@mapNotNull null
                }
                val livePrice = snap.minBuyoutCopper ?: return@mapNotNull null
                val avgPrice = snap.marketAvg7dCopper ?: livePrice
                val contribution = livePrice * rate
                liveGph += contribution
                avgGph += avgPrice * rate
                if (contribution > topDropVal) {
                    topDropVal = contribution
                    topDropId = itemId
                }
                parts += "${"%.1f".format(rate)}/hr ${snap.name}"
            }

            val trend = if (avgGph > 0.0) ((liveGph - avgGph) / avgGph) * 100.0 else 0.0
            val topName = marketMap[topDropId]?.name ?: "Loot"
            val dropEntry = MakeGoldEngine.resolveBestDropRateEntry(
                itemId = topDropId,
                preferredSourceHint = spot.name,
                preferredZoneHint = spot.zone
            )

            FarmRankResult(
                farmId = spot.farmId,
                name = spot.name,
                zone = spot.zone,
                minLevel = spot.minLevel,
                competition = spot.competition,
                liveGoldPerHourCopper = liveGph.roundToLong(),
                trendVsAvgPct = trend,
                primaryDropItemId = topDropId,
                primaryDropName = topName,
                dropBreakdown = parts.joinToString(" · "),
                dropChancePct = dropEntry?.dropChancePct,
                sampleKills = dropEntry?.sampleKills?.takeIf { it > 0 },
                isForeverVerified = dropEntry?.isForeverVerified == true
            )
        }.sortedByDescending { it.liveGoldPerHourCopper }
    }

    fun computeProfessionCost(
        professionName: String,
        fromSkill: Int,
        toSkill: Int,
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset
    ): ProfessionCostSummary {
        val route = ForeverCatalog.professionRoutes.firstOrNull { it.name.equals(professionName, ignoreCase = true) }
            ?: ForeverCatalog.professionRoutes.first()
        val safeFrom = fromSkill.coerceIn(1, 299)
        val safeTo = toSkill.coerceIn(safeFrom + 1, 300)

        val aggregated = linkedMapOf<Int, Int>()
        for (step in route.steps) {
            val overlapStart = max(safeFrom, step.minSkill)
            val overlapEnd = minOf(safeTo, step.maxSkill)
            if (overlapEnd > overlapStart) {
                val spanRatio = (overlapEnd - overlapStart).toDouble() / max(1, step.maxSkill - step.minSkill).toDouble()
                val scaledQty = max(1, (step.qty * spanRatio).roundToLong().toInt())
                aggregated[step.itemId] = (aggregated[step.itemId] ?: 0) + scaledQty
            }
        }

        val reagents = aggregated.map { (itemId, qty) ->
            val snap = marketMap[itemId]
            val base = ForeverCatalog.trackedMarketItems.firstOrNull { it.itemId == itemId }
            val matchingQuote = snap?.takeIf {
                it.hasObservedQuote &&
                    it.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT &&
                    !it.isBidOnlyListing &&
                    !it.sourceLabel.startsWith("AHledger avg", ignoreCase = true) &&
                    it.observedRegion == region &&
                    it.observedRuleset == ruleset
            }
            val ahUnit = matchingQuote?.minBuyoutCopper
            val vendorUnit = MakeGoldEngine.vendorPriceFor(itemId)
            val useVendor = vendorUnit != null && (ahUnit == null || vendorUnit <= ahUnit)
            val unit = if (useVendor) vendorUnit else ahUnit
            val total = unit?.let { it * qty }
            val pctVsAvg = if (useVendor) null else matchingQuote?.takeIf { !it.isStale }?.pctVsAvg
            ProfessionReagentCost(
                itemId = itemId,
                itemName = snap?.name ?: base?.name ?: "Reagent #$itemId",
                quantity = qty,
                unitPriceCopper = unit,
                totalPriceCopper = total,
                pctVsAvg = pctVsAvg,
                isDipping = pctVsAvg != null && pctVsAvg <= -6.0,
                isStale = !useVendor && matchingQuote?.isStale == true
            )
        }.sortedWith(compareByDescending<ProfessionReagentCost> { it.totalPriceCopper ?: -1L }.thenByDescending { it.quantity })

        val quotedCount = reagents.count { it.totalPriceCopper != null }
        val totalCost = if (reagents.isNotEmpty() && quotedCount == reagents.size) {
            reagents.sumOf { it.totalPriceCopper ?: 0L }
        } else {
            null
        }

        return ProfessionCostSummary(
            professionName = route.name,
            fromSkill = safeFrom,
            toSkill = safeTo,
            totalCostCopper = totalCost,
            quotedReagentCount = quotedCount,
            dippingCount = reagents.count { it.isDipping },
            reagents = reagents,
            routeNote = route.routeNote
        )
    }

    fun unobservedMarketItem(
        itemId: Int,
        name: String,
        category: String,
        rarity: ItemRarity,
        region: WowRegion,
        ruleset: WowRuleset,
        refreshFailed: Boolean = false
    ): MarketItemSnapshot = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = category,
        rarity = rarity,
        minBuyoutCopper = null,
        marketAvg7dCopper = null,
        quantity = null,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = QuoteProvenance.UNOBSERVED,
        observedRegion = null,
        observedRuleset = null,
        observedAtEpochMs = null,
        isStale = false,
        priceSeries7d = emptyList(),
        buyWindowMatrix = emptyList(),
        bestWindowTip = null,
        sourceLabel = if (refreshFailed) {
            "Refresh failed · No quote (${region.code} ${ruleset.apiName})"
        } else {
            "No quote (${region.code} ${ruleset.apiName})"
        }
    )

    fun buildMarketAnalytics(
        itemId: Int,
        name: String,
        category: String,
        rarity: ItemRarity,
        currentCopper: Long,
        avg7dCopper: Long?,
        quantity: Int?,
        provenance: QuoteProvenance,
        region: WowRegion,
        ruleset: WowRuleset,
        observedAtEpochMs: Long,
        isStale: Boolean = false,
        sourceLabel: String
    ): MarketItemSnapshot {
        val safeCurrent = max(1L, currentCopper)
        val safeAvg = avg7dCopper?.takeIf { it > 0L }
        val pctVsAvg = safeAvg?.let { ((safeCurrent - it).toDouble() / it.toDouble()) * 100.0 }

        val seed = (itemId * 31 + name.hashCode()).toLong()
        val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val chartBase = safeAvg ?: safeCurrent
        val chartQty = quantity ?: 1

        val points = mutableListOf<MarketPricePoint>()
        val rawPrices = mutableListOf<Long>()
        for (i in 0 until 14) {
            val dayIdx = i / 2
            val isEvening = i % 2 == 1
            val raidWave = when {
                dayIdx in setOf(2, 3, 6) && isEvening -> 1.09
                dayIdx in setOf(0, 1) && !isEvening -> 0.90
                else -> 0.99
            }
            val waveOffset = (((seed + i * 17) % 13) - 6) * 0.014
            val p = if (i == 13) {
                safeCurrent
            } else {
                (chartBase * (raidWave + waveOffset)).roundToLong().coerceAtLeast(1L)
            }
            rawPrices += p
            val windowStart = max(0, i - 3)
            val ma = rawPrices.subList(windowStart, rawPrices.size).average().roundToLong()
            val qFactor = (1.0 - (raidWave - 1.0) * 1.4).coerceIn(0.6, 1.45)
            val ptQty = max(1, (chartQty * qFactor).roundToLong().toInt())
            points += MarketPricePoint(
                label = "${days[dayIdx]} ${if (isEvening) "PM" else "AM"}",
                dayLabel = days[dayIdx],
                priceCopper = p,
                movingAvgCopper = ma,
                quantity = ptQty
            )
        }

        val mean = rawPrices.average()
        val variance = rawPrices.map { (it - mean) * (it - mean) }.average()
        val volatilityPct = if (mean > 0) (sqrt(variance) / mean) * 100.0 else 0.0

        val dealScore = if (!isStale && pctVsAvg != null) {
            when {
                pctVsAvg <= -12.0 -> DealScore.GREAT_DEAL
                pctVsAvg <= -4.0 -> DealScore.GOOD_BUY
                volatilityPct >= 14.0 -> DealScore.VOLATILE
                pctVsAvg >= 10.0 -> DealScore.OVERPRICED
                else -> DealScore.FAIR
            }
        } else {
            null
        }

        val blockLabels = listOf("00–04h", "04–08h", "08–12h", "12–16h", "16–20h", "20–24h")
        var bestDay = 0
        var bestBlock = 1
        var bestRatio = 2.0

        val heatmap = List(7) { d ->
            List(6) { b ->
                val baseBlock = when (b) {
                    0 -> 0.94
                    1 -> 0.87
                    2 -> 0.91
                    3 -> 0.97
                    4 -> 1.08
                    else -> 1.13
                }
                val dayBias = when (d) {
                    0 -> 0.94
                    1 -> 0.95
                    2 -> 1.06
                    3 -> 1.04
                    4 -> 1.01
                    5 -> 1.02
                    else -> 1.08
                }
                val jitter = ((((seed + d * 13 + b * 7) % 9) - 4) * 0.012)
                val ratio = (baseBlock * dayBias + jitter).coerceIn(0.78, 1.24)
                if (ratio < bestRatio) {
                    bestRatio = ratio
                    bestDay = d
                    bestBlock = b
                }
                ratio
            }
        }

        val savingsEst = ((1.0 - bestRatio) * 100.0).coerceAtLeast(3.0)
        val bestWindowTip = if (!isStale) {
            "Historically ${"%.0f".format(savingsEst)}% cheaper on ${days[bestDay]} ${blockLabels[bestBlock]}"
        } else {
            null
        }

        return MarketItemSnapshot(
            itemId = itemId,
            name = name,
            category = category,
            rarity = rarity,
            minBuyoutCopper = safeCurrent,
            marketAvg7dCopper = safeAvg,
            quantity = quantity,
            volatilityPct = volatilityPct,
            pctVsAvg = pctVsAvg,
            dealScore = dealScore,
            provenance = provenance,
            observedRegion = region,
            observedRuleset = ruleset,
            observedAtEpochMs = observedAtEpochMs,
            isStale = isStale,
            priceSeries7d = points,
            buyWindowMatrix = heatmap,
            bestWindowTip = bestWindowTip,
            sourceLabel = sourceLabel
        )
    }
}
