package com.example.advisor

import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneCharacterMatch
import com.example.data.CampfireMemory
import com.example.data.EquipmentTenureRecord
import com.example.data.EquipmentTenureRules
import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildLedger
import com.example.data.HearthKeepsakeRecord
import com.example.data.PersonalJourneyResolver
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryRecord
import com.example.data.evidenceKind
import com.example.domain.CraftGoldOpportunity
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldSort
import com.example.domain.UpgradeCandidateResult
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.ui.MaruUiState
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/**
 * Pure, deterministic context selector and evidence builder for Ask Maru.
 *
 * Guarantees:
 * - Strictly scoped to the active character and active region/ruleset/faction.
 * - Strict payload budget cap ([MAX_CONTEXT_CHARS]) so requests stay predictable on free tiers.
 * - Collects exact verified item IDs and numerical evidence for downstream response validation.
 * - Personal Journey / Sketchbook / Hearth Keepsakes / Guild Chronicle memory context is ONLY
 *   included when [includeMemoryContext] is explicitly enabled by the user (default false).
 * - Never reads or includes API keys, credentials, Lua file URIs, or unrelated characters' bags.
 */
object AskMaruContextBuilder {

    const val MAX_CONTEXT_CHARS = 10_000
    const val PERSONAL_MEMORY_KEY = "personalMemory"
    private const val STALE_MARKET_THRESHOLD_MS = 6L * 60L * 60L * 1000L // 6 hours
    private const val MAX_GEAR_UPGRADES = 8
    private const val MAX_LAGGING_SLOTS = 5
    private const val MAX_CRAFT_OPPS = 6
    private const val MAX_FARM_OPPS = 6
    private const val MAX_WATCH_ALERTS = 5
    private const val MAX_OWNED_MATS = 10
    private const val MAX_SKETCHBOOK_MEMORIES = 5
    private const val MAX_KEEPSAKES = 4
    private const val MAX_GUILD_EVENTS = 5
    private const val MAX_ATTUNE_CHAINS = 2

    fun buildKnowledgeSummary(
        uiState: MaruUiState,
        includeMemoryContext: Boolean,
        nowMs: Long = System.currentTimeMillis()
    ): AskMaruKnowledgeSummary {
        val hero = uiState.activeCharacter
        val characterLabel = if (hero != null) {
            val specPart = hero.spec.trim()
                .takeIf { it.isNotEmpty() && !it.equals("Unknown", ignoreCase = true) }
                ?.let { "$it " }
                .orEmpty()
            "${hero.name} · Lv ${hero.level} $specPart${hero.wowClass.displayName}"
        } else {
            "No active character selected"
        }
        val realmLabel = "${uiState.region.label} · ${uiState.ruleset.apiName} · ${uiState.faction.label}"
        val stalenessWarnings = mutableListOf<String>()

        val marketCount = uiState.marketItems.size
        val marketAgeMs = if (uiState.marketLastSyncedMs > 0L) (nowMs - uiState.marketLastSyncedMs).coerceAtLeast(0L) else null
        val marketIsStale = marketAgeMs != null && marketAgeMs > STALE_MARKET_THRESHOLD_MS
        val marketDetail = when {
            marketCount == 0 -> "No market scan loaded yet"
            marketAgeMs != null -> "$marketCount items · ${formatRelativeAge(uiState.marketLastSyncedMs, nowMs)}"
            else -> "$marketCount items · age unknown"
        }
        if (marketIsStale) {
            stalenessWarnings.add("Market prices are ${formatRelativeAge(uiState.marketLastSyncedMs, nowMs)}.")
        }

        val upgradeOffers = uiState.ahUpgradeScan?.offers.orEmpty()
        val upgradesDetail = when {
            hero == null -> "Needs an active character"
            upgradeOffers.isNotEmpty() -> "${upgradeOffers.size} scored upgrades"
            uiState.ahUpgradeScan != null -> "Scanned · no positive upgrades"
            else -> "Not scanned yet"
        }

        val craftCount = uiState.craftGoldOpportunities.size
        val profCount = uiState.activeProfessionProfile?.professions?.size ?: 0
        val craftDetail = when {
            craftCount > 0 && profCount > 0 -> "$craftCount crafts · $profCount professions"
            craftCount > 0 -> "$craftCount market crafts"
            profCount > 0 -> "$profCount professions synced"
            else -> "No crafting data synced"
        }

        val farmCount = uiState.farmGoldOpportunities.size
        val farmDetail = if (farmCount > 0) "$farmCount tracked farms" else "No farm data loaded"

        val bagSnapshot = uiState.activeSyndicatorSnapshot
        val stockDetail = when {
            bagSnapshot == null -> "Not synced"
            bagSnapshot.syncedAtMs > 0L ->
                "${bagSnapshot.distinctItemCount} items · ${formatGoldCompact(bagSnapshot.moneyCopper)} · ${formatRelativeAge(bagSnapshot.syncedAtMs, nowMs)}"
            else -> "${bagSnapshot.distinctItemCount} items · ${formatGoldCompact(bagSnapshot.moneyCopper)}"
        }

        val heroJournalStats = uiState.journalatorStatsSnapshot?.characterStatsFor(hero)
        val journalDetail = when {
            heroJournalStats != null -> {
                val syncedAtMs = uiState.journalatorStatsSnapshot?.syncedAtMs ?: 0L
                val age = if (syncedAtMs > 0L) " · ${formatRelativeAge(syncedAtMs, nowMs)}" else ""
                "${heroJournalStats.totalUnitsSold} sold · ${formatGoldCompact(heroJournalStats.totalGrossSoldCopper)}$age"
            }
            uiState.journalatorStatsSnapshot != null -> "No per-character data"
            else -> "Not synced"
        }

        val heroMemoryCount = if (hero != null) {
            uiState.sketchbookMemories.count { it.characterId == hero.id }
        } else {
            0
        }
        val guildEventCount = countScopedGuildEvents(uiState)
        val memoryDetail = if (includeMemoryContext) {
            "On · $heroMemoryCount memories, $guildEventCount guild notes"
        } else {
            "Off (enable in AI-enhanced Maru Settings)"
        }

        val sources = listOf(
            AskMaruKnownSource(
                label = "Character & Gear",
                detail = if (hero != null) "${hero.equippedItems.size} equipped slots" else "Not selected",
                isAvailable = hero != null
            ),
            AskMaruKnownSource(
                label = "Market Snapshot",
                detail = marketDetail,
                isAvailable = marketCount > 0,
                isStale = marketIsStale
            ),
            AskMaruKnownSource(
                label = "AH Upgrades",
                detail = upgradesDetail,
                isAvailable = uiState.ahUpgradeScan != null
            ),
            AskMaruKnownSource(
                label = "Crafting & Professions",
                detail = craftDetail,
                isAvailable = craftCount > 0 || profCount > 0
            ),
            AskMaruKnownSource(
                label = "Farming",
                detail = farmDetail,
                isAvailable = farmCount > 0
            ),
            AskMaruKnownSource(
                label = "Bags & Bank",
                detail = stockDetail,
                isAvailable = bagSnapshot != null
            ),
            AskMaruKnownSource(
                label = "AH History",
                detail = journalDetail,
                isAvailable = heroJournalStats != null
            ),
            AskMaruKnownSource(
                label = "Journey & Memories",
                detail = memoryDetail,
                isAvailable = includeMemoryContext && (heroMemoryCount > 0 || guildEventCount > 0 || uiState.hearthKeepsakes.isNotEmpty())
            )
        )

        return AskMaruKnowledgeSummary(
            characterLabel = characterLabel,
            realmLabel = realmLabel,
            sources = sources,
            stalenessWarnings = stalenessWarnings.distinct()
        )
    }

    fun build(
        uiState: MaruUiState,
        question: String,
        focusContext: AskMaruFocusContext? = null,
        includeMemoryContext: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        /** Set when the topic is already known, so gear words in a quoted note can't steer the data selection. */
        fixedIntent: AskMaruIntent? = null
    ): AskMaruContextBundle {
        if (focusContext?.memoryId != null && !includeMemoryContext) {
            // A shortcut opened from a memory is itself memory-derived.
            return build(uiState, question, null, false, nowMs, fixedIntent)
        }
        val hero = uiState.activeCharacter
        val sessionKey = AskMaruSessionKey(
            characterId = hero?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
            regionCode = uiState.region.name,
            rulesetName = uiState.ruleset.name,
            factionName = uiState.faction.name
        )
        val intent = fixedIntent ?: AskMaruIntentRouter.classify(question, focusContext)
        val knowledgeSummary = buildKnowledgeSummary(uiState, includeMemoryContext, nowMs)

        val allowedItemIds = LinkedHashSet<Int>()
        val itemEvidenceById = LinkedHashMap<Int, AskMaruVerifiedItemEvidence>()
        val copperValues = LinkedHashSet<Long>()
        val percentValues = LinkedHashSet<Double>()
        val scalarValues = LinkedHashSet<Double>()
        val stalenessWarnings = LinkedHashSet<String>()
        stalenessWarnings.addAll(knowledgeSummary.stalenessWarnings)

        var allowDropRatePercent = false
        var allowDpsClaims = false
        val allowGoldPerHourClaims = false // App never measures verified live gold/hour.

        fun registerCopper(value: Long?) {
            if (value != null) copperValues.add(abs(value))
        }

        fun registerPercent(value: Double?) {
            if (value != null && value.isFinite()) percentValues.add(abs(value))
        }

        fun registerScalar(value: Double?) {
            if (value != null && value.isFinite()) scalarValues.add(abs(value))
        }

        fun registerItem(evidence: AskMaruVerifiedItemEvidence) {
            if (evidence.itemId <= 0) return
            allowedItemIds.add(evidence.itemId)
            itemEvidenceById.putIfAbsent(evidence.itemId, evidence)
            registerCopper(evidence.unitBuyoutCopper)
            registerCopper(evidence.avg7dCopper)
            registerCopper(evidence.craftMarginCopper)
            registerCopper(evidence.cashOutlayCopper)
            registerPercent(evidence.scoreGainPct)
            registerPercent(evidence.dropChancePct)
            registerScalar(evidence.scoreDeltaPoints)
            if (evidence.dropChancePct != null) allowDropRatePercent = true
            if (evidence.isStale) {
                stalenessWarnings.add("${evidence.name} uses a stale or cached price.")
            }
        }

        val root = JSONObject()
        root.put(
            "realm",
            JSONObject()
                .put("region", uiState.region.label)
                .put("ruleset", uiState.ruleset.apiName)
                .put("faction", uiState.faction.label)
                .put("marketItemCount", uiState.marketItems.size)
                .put(
                    "marketAge",
                    if (uiState.marketLastSyncedMs > 0L) formatRelativeAge(uiState.marketLastSyncedMs, nowMs) else "none"
                )
        )
        registerScalar(uiState.marketItems.size.toDouble())

        if (hero != null) {
            val heroObj = JSONObject()
                .put("name", hero.name)
                .put("class", hero.wowClass.displayName)
                .put("spec", hero.spec.ifBlank { "Unknown" })
                .put("level", hero.level)
                .put("avgItemLevel", hero.averageItemLevel)
            registerScalar(hero.level.toDouble())
            registerScalar(hero.averageItemLevel.toDouble())
            uiState.activeSyndicatorSnapshot?.let { bags ->
                heroObj.put("goldCopper", bags.moneyCopper)
                heroObj.put("goldLabel", formatGoldCompact(bags.moneyCopper))
                registerCopper(bags.moneyCopper)
            }
            uiState.activeProfessionProfile?.professions?.take(6)?.let { profs ->
                if (profs.isNotEmpty()) {
                    val profArr = JSONArray()
                    for (p in profs) {
                        profArr.put(JSONObject().put("name", p.name).put("skill", p.skillLevel))
                        registerScalar(p.skillLevel.toDouble())
                    }
                    heroObj.put("professions", profArr)
                }
            }
            root.put("character", heroObj)
        } else {
            root.put("character", JSONObject.NULL)
        }

        // Focused item / context shortcut (always included when present & matching local data)
        if (focusContext?.itemId != null && focusContext.itemId > 0) {
            val focusedId = focusContext.itemId
            val marketSnap = uiState.marketItems[focusedId]
            val upgradeMatch = uiState.ahUpgradeScan?.allRankedOffers?.firstOrNull {
                it.item.itemId == focusedId &&
                    it.item.requiredLevel <= (uiState.activeCharacter?.level ?: it.item.requiredLevel)
            }
            val craftMatch = uiState.craftGoldOpportunities.firstOrNull { it.spec.finishedItemId == focusedId }
            val farmMatch = uiState.farmGoldOpportunities.firstOrNull { it.spec.primaryItemId == focusedId }
            val focusedObj = JSONObject()
                .put("itemId", focusedId)
                .put("label", focusContext.label ?: marketSnap?.name ?: craftMatch?.spec?.name ?: farmMatch?.spec?.primaryItemName ?: "Item #$focusedId")
                .put("origin", focusContext.originLabel ?: "shortcut")
            if (marketSnap != null) {
                focusedObj.put("buyoutCopper", marketSnap.minBuyoutCopper)
                focusedObj.put("buyout", marketSnap.minBuyoutCopper?.let(::formatGoldCompact))
                focusedObj.put("avg7dCopper", marketSnap.marketAvg7dCopper)
                focusedObj.put("avg7d", marketSnap.marketAvg7dCopper?.let(::formatGoldCompact))
                focusedObj.put("quantity", marketSnap.quantity)
                registerCopper(marketSnap.minBuyoutCopper)
                registerCopper(marketSnap.marketAvg7dCopper)
                registerPercent(marketSnap.pctVsAvg)
                registerScalar(marketSnap.quantity?.toDouble())
                registerItem(
                    AskMaruVerifiedItemEvidence(
                        itemId = marketSnap.itemId,
                        name = marketSnap.name,
                        rarity = marketSnap.rarity,
                        slotOrCategory = marketSnap.category,
                        unitBuyoutCopper = marketSnap.minBuyoutCopper,
                        avg7dCopper = marketSnap.marketAvg7dCopper,
                        sourceNote = marketSnap.category,
                        isStale = uiState.marketLastSyncedMs > 0L && (nowMs - uiState.marketLastSyncedMs) > STALE_MARKET_THRESHOLD_MS,
                        badgeText = marketSnap.minBuyoutCopper?.let(::formatGoldCompact)
                    )
                )
            } else if (craftMatch != null) {
                registerCraftEvidence(craftMatch, ::registerItem)
            } else if (farmMatch != null) {
                registerFarmEvidence(farmMatch, ::registerItem)
            } else if (upgradeMatch != null) {
                registerUpgradeEvidence(upgradeMatch, ::registerItem)
                if (upgradeMatch.metricUnit.contains("DPS", ignoreCase = true) || upgradeMatch.metricUnit.contains("HPS", ignoreCase = true)) {
                    allowDpsClaims = true
                }
            }
            root.put("focusedItem", focusedObj)
        }

        val wantsGear = intent in setOf(AskMaruIntent.GEAR, AskMaruIntent.COMBINED)
        val wantsCraft = intent in setOf(AskMaruIntent.CRAFTING, AskMaruIntent.COMBINED, AskMaruIntent.GOLD_MARKET)
        val wantsFarm = intent in setOf(AskMaruIntent.FARMING, AskMaruIntent.COMBINED, AskMaruIntent.GOLD_MARKET)
        val wantsMarket = intent in setOf(AskMaruIntent.GOLD_MARKET, AskMaruIntent.COMBINED, AskMaruIntent.CRAFTING)
        val wantsMemory = includeMemoryContext && intent in setOf(AskMaruIntent.PERSONAL_MEMORY, AskMaruIntent.COMBINED, AskMaruIntent.CASUAL)

        // Gear upgrades & lagging equipped slots
        if (wantsGear && hero != null) {
            val lagging = hero.equippedItems
                .filter { it.itemLevel > 0 }
                .sortedBy { it.itemLevel }
                .take(MAX_LAGGING_SLOTS)
            if (lagging.isNotEmpty()) {
                val arr = JSONArray()
                for (eq in lagging) {
                    arr.put(
                        JSONObject()
                            .put("slot", eq.slot.label)
                            .put("itemId", eq.itemId)
                            .put("name", eq.name)
                            .put("ilvl", eq.itemLevel)
                            .put("enchant", eq.enchantName ?: "none")
                    )
                    registerScalar(eq.itemLevel.toDouble())
                    registerItem(
                        AskMaruVerifiedItemEvidence(
                            itemId = eq.itemId,
                            name = eq.name,
                            rarity = eq.rarity,
                            slotOrCategory = eq.slot.label,
                            badgeText = "ilvl ${eq.itemLevel}"
                        )
                    )
                }
                root.put("lowestSlots", arr)
            }

            val upgrades = uiState.ahUpgradeScan?.offers.orEmpty()
                .sortedByDescending { it.pctGain }
                .take(MAX_GEAR_UPGRADES)
            if (upgrades.isNotEmpty()) {
                val arr = JSONArray()
                for (up in upgrades) {
                    val unitUpper = up.metricUnit.uppercase()
                    if (unitUpper.contains("DPS") || unitUpper.contains("HPS")) {
                        allowDpsClaims = true
                    }
                    arr.put(
                        JSONObject()
                            .put("itemId", up.item.itemId)
                            .put("name", up.item.name)
                            .put("slot", up.item.slot.label)
                            .put("ilvl", up.item.itemLevel)
                            .put("replaces", up.currentItemName)
                            .put("metricDelta", up.metricDelta)
                            .put("metricUnit", up.metricUnit)
                            .put("pctGain", up.pctGain)
                            .put("ahPriceCopper", up.ahPriceCopper)
                            .put("ahPrice", up.ahPriceCopper?.let(::formatGoldCompact))
                            .put("avg7dCopper", up.baseAvg7dCopper)
                            .put("suffixNote", up.evaluatedSuffixLabel)
                    )
                    registerUpgradeEvidence(up, ::registerItem)
                    registerScalar(up.item.itemLevel.toDouble())
                }
                root.put("ahUpgrades", arr)
            }
        }

        // Crafting opportunities & owned materials
        if (wantsCraft) {
            val crafts = MakeGoldEngine.sortCraftOpportunitiesForGain(uiState.craftGoldOpportunities)
                .filter { it.spec.finishedItemId > 0 }
                .take(MAX_CRAFT_OPPS)
            if (crafts.isNotEmpty()) {
                val arr = JSONArray()
                for (c in crafts) {
                    arr.put(
                        JSONObject()
                            .put("itemId", c.spec.finishedItemId)
                            .put("name", c.spec.name)
                            .put("profession", c.spec.profession)
                            .put("readiness", c.readiness.label)
                            .put("recipeKnown", c.isRecipeConfirmedKnown)
                            .put("buyoutCopper", c.finishedUnitBuyoutCopper)
                            .put("buyout", c.finishedUnitBuyoutCopper?.let(::formatGoldCompact))
                            .put("fullCostCopper", c.fullMaterialCostCopper)
                            .put("cashOutlayCopper", c.cashOutlayNowCopper)
                            .put("marginCopper", c.estimatedEconomicMarginCopper)
                            .put("margin", c.estimatedEconomicMarginCopper?.let(::formatGoldCompact))
                            .put("avg7dCopper", c.marketAvg7dCopper)
                            .put("pctVsAvg", c.pctVsAvg)
                            .put("listings", c.listingCount)
                            .put("isStale", c.isStale)
                    )
                    registerCraftEvidence(c, ::registerItem)
                    registerCopper(c.fullMaterialCostCopper)
                    registerPercent(c.pctVsAvg)
                    registerScalar(c.listingCount?.toDouble())
                }
                root.put("crafts", arr)
            }

            val mats = uiState.activeProfessionProfile?.ownedMaterials.orEmpty()
                .entries
                .filter { it.key > 0 && it.value > 0 }
                .sortedByDescending { it.value }
                .take(MAX_OWNED_MATS)
            if (mats.isNotEmpty()) {
                val arr = JSONArray()
                for ((itemId, qty) in mats) {
                    val snap = uiState.marketItems[itemId]
                    val name = snap?.name ?: "Item #$itemId"
                    arr.put(
                        JSONObject()
                            .put("itemId", itemId)
                            .put("name", name)
                            .put("ownedQty", qty)
                            .put("unitBuyoutCopper", snap?.minBuyoutCopper)
                    )
                    registerScalar(qty.toDouble())
                    if (snap != null) {
                        registerItem(
                            AskMaruVerifiedItemEvidence(
                                itemId = itemId,
                                name = snap.name,
                                rarity = snap.rarity,
                                slotOrCategory = "Material",
                                unitBuyoutCopper = snap.minBuyoutCopper,
                                avg7dCopper = snap.marketAvg7dCopper,
                                badgeText = "×$qty owned"
                            )
                        )
                    }
                }
                root.put("ownedMaterials", arr)
            }
        }

        // Farming opportunities (strict Forever drop-rate transparency)
        if (wantsFarm) {
            val farms = MakeGoldEngine.sortFarmOpportunities(uiState.farmGoldOpportunities, MakeGoldSort.READINESS)
                .filter { it.spec.primaryItemId > 0 }
                .take(MAX_FARM_OPPS)
            if (farms.isNotEmpty()) {
                val arr = JSONArray()
                for (f in farms) {
                    val buyout = f.verifiedUnitBuyoutCopper ?: f.staleUnitBuyoutCopper
                    arr.put(
                        JSONObject()
                            .put("itemId", f.spec.primaryItemId)
                            .put("title", f.spec.title)
                            .put("itemName", f.spec.primaryItemName)
                            .put("source", f.spec.sourceName)
                            .put("location", f.spec.location)
                            .put("readiness", f.readiness.label)
                            .put("dropChancePct", f.dropChancePct)
                            .put("sampleKills", f.sampleKills)
                            .put("foreverVerifiedDrop", f.isForeverVerified)
                            .put("unitBuyoutCopper", buyout)
                            .put("unitBuyout", buyout?.let(::formatGoldCompact))
                            .put("priceStatus", f.priceStatusLabel)
                            .put("isStale", f.isStale)
                    )
                    registerFarmEvidence(f, ::registerItem)
                    registerScalar(f.sampleKills?.toDouble())
                }
                root.put("farms", arr)
            }
        }

        // Market Radar alerts, watched items & Journalator summary
        if (wantsMarket) {
            val alerts = uiState.marketRadarSummary.alerts.take(MAX_WATCH_ALERTS)
            if (alerts.isNotEmpty()) {
                val arr = JSONArray()
                for (alert in alerts) {
                    arr.put(
                        JSONObject()
                            .put("itemId", alert.itemId)
                            .put("name", alert.itemName)
                            .put("kind", alert.kind.label)
                            .put("currentCopper", alert.currentBuyoutCopper)
                            .put("current", formatGoldCompact(alert.currentBuyoutCopper))
                            .put("baselineCopper", alert.baselineCopper)
                            .put("deltaCopper", alert.deltaCopper)
                            .put("pctDelta", ((alert.ratioVsBaseline - 1.0) * 100.0))
                            .put("listings", alert.listedQuantity)
                    )
                    registerCopper(alert.currentBuyoutCopper)
                    registerCopper(alert.baselineCopper)
                    registerCopper(alert.deltaCopper)
                    registerPercent((alert.ratioVsBaseline - 1.0) * 100.0)
                    registerScalar(alert.listedQuantity?.toDouble())
                    val snap = uiState.marketItems[alert.itemId]
                    registerItem(
                        AskMaruVerifiedItemEvidence(
                            itemId = alert.itemId,
                            name = snap?.name ?: alert.itemName,
                            rarity = snap?.rarity ?: ItemRarity.COMMON,
                            slotOrCategory = alert.kind.label,
                            unitBuyoutCopper = alert.currentBuyoutCopper,
                            avg7dCopper = alert.baselineCopper,
                            badgeText = alert.kind.label
                        )
                    )
                }
                root.put("marketAlerts", arr)
            }

            val watched = uiState.watchStatuses.take(MAX_WATCH_ALERTS)
            if (watched.isNotEmpty()) {
                val arr = JSONArray()
                for (w in watched) {
                    arr.put(
                        JSONObject()
                            .put("itemId", w.record.itemId)
                            .put("name", w.record.itemName)
                            .put("currentCopper", w.currentBuyoutCopper)
                            .put("current", w.currentBuyoutCopper?.let(::formatGoldCompact))
                            .put("baselineCopper", w.baselineCopper)
                            .put("pctVsBaseline", w.pctVsBaseline)
                            .put("isStale", w.isStale)
                    )
                    registerCopper(w.currentBuyoutCopper)
                    registerCopper(w.baselineCopper)
                    registerCopper(w.deltaCopper)
                    registerPercent(w.pctVsBaseline)
                    val snap = uiState.marketItems[w.record.itemId]
                    registerItem(
                        AskMaruVerifiedItemEvidence(
                            itemId = w.record.itemId,
                            name = snap?.name ?: w.record.itemName,
                            rarity = snap?.rarity ?: ItemRarity.COMMON,
                            slotOrCategory = "Watched",
                            unitBuyoutCopper = w.currentBuyoutCopper,
                            avg7dCopper = w.baselineCopper,
                            isStale = w.isStale,
                            badgeText = "Watched"
                        )
                    )
                }
                root.put("watchedItems", arr)
            }

            uiState.journalatorStatsSnapshot?.characterStatsFor(hero)?.let { j ->
                val jObj = JSONObject()
                    .put("grossSoldCopper", j.totalGrossSoldCopper)
                    .put("grossSold", formatGoldCompact(j.totalGrossSoldCopper))
                    .put("unitsSold", j.totalUnitsSold)
                    .put("spentCopper", j.totalSpentCopper)
                    .put("unitsBought", j.totalUnitsBought)
                registerCopper(j.totalGrossSoldCopper)
                registerCopper(j.totalSpentCopper)
                registerScalar(j.totalUnitsSold.toDouble())
                registerScalar(j.totalUnitsBought.toDouble())
                j.biggestSingleSale?.let { big ->
                    jObj.put("biggestSale", "${big.itemName} (${formatGoldCompact(big.copperValue)})")
                    registerCopper(big.copperValue)
                }
                j.topVolumeStaple?.let { top ->
                    jObj.put("topVolumeItem", "${top.itemName} (${top.unitCount} sold)")
                    registerScalar(top.unitCount.toDouble())
                }
                root.put("journalatorStats", jObj)
            }
        }

        // Bounded active Attune chains for the active hero
        if (hero != null && uiState.attuneSnapshot?.hasUsableData == true && uiState.attunePackage != null) {
            val match = AttuneCampfirePlanner.matchCharacter(uiState.attuneSnapshot, hero)
            if (match is AttuneCharacterMatch.Matched) {
                val activeChains = match.record.attunedPercentages
                    .filterValues { it in 1..99 }
                    .entries
                    .sortedByDescending { it.value }
                    .take(MAX_ATTUNE_CHAINS)
                if (activeChains.isNotEmpty()) {
                    val arr = JSONArray()
                    for ((chainId, pct) in activeChains) {
                        val def = uiState.attunePackage.allChains.firstOrNull { it.chainId == chainId }
                        arr.put(
                            JSONObject()
                                .put("chainName", def?.chainName ?: chainId)
                                .put("progressPct", pct)
                        )
                        registerPercent(pct.toDouble())
                    }
                    root.put("attunements", arr)
                }
            }
        }

        // Optional Phase AI.6: Personal Journey / Sketchbook / Hearth Keepsakes / Guild Chronicle
        var memoryActuallyIncluded = false
        if (wantsMemory) {
            val memObj = JSONObject()
            if (hero != null) {
                val journey = PersonalJourneyResolver.resolve(
                    activeCharacter = hero,
                    filterByActiveHero = true,
                    baselines = uiState.characterHearthBaselines,
                    memories = uiState.sketchbookMemories,
                    keepsakes = uiState.hearthKeepsakes.values.toList(),
                    campfireMemoriesByKey = uiState.campfireMemoriesByKey,
                    savedArmoryProfiles = uiState.savedArmoryProfiles,
                    professions = uiState.activeProfessionProfile?.professions.orEmpty(),
                    attuneSnapshot = uiState.attuneSnapshot,
                    attunePackage = uiState.attunePackage,
                    nowMs = nowMs
                )
                val journeyObj = JSONObject()
                    .put("levelsGained", journey.levelsGained)
                    .put("equipmentChanges", journey.equipmentChangesCount)
                    .put("confirmedUpgrades", journey.confirmedUpgradesCount)
                    .put("professionImprovements", journey.professionImprovementEventsCount)
                    .put("observedKeepsakes", journey.observedKeepsakesCount)
                    .put("baselineKeepsakes", journey.baselineKeepsakesCount)
                    .put("completedAttunements", journey.completedAttunementsCount)
                    .put("highlights", JSONArray(journey.compactHighlights.take(4)))
                journey.firstRecordedLevel?.let {
                    journeyObj.put("firstRecordedLevel", it)
                    registerScalar(it.toDouble())
                }
                registerScalar(journey.levelsGained.toDouble())
                registerScalar(journey.equipmentChangesCount.toDouble())
                registerScalar(journey.confirmedUpgradesCount.toDouble())
                registerScalar(journey.observedKeepsakesCount.toDouble())
                registerScalar(journey.baselineKeepsakesCount.toDouble())
                memObj.put("journey", journeyObj)
                memoryActuallyIncluded = true

                val heroKey = CampfireMemory.key(hero)
                val recentMemories = uiState.sketchbookMemories
                    .filter { it.characterId == hero.id || (it.characterKey.isNotBlank() && it.characterKey == heroKey) }
                    .sortedByDescending { it.observedAtEpochMs }
                    .take(MAX_SKETCHBOOK_MEMORIES)
                if (recentMemories.isNotEmpty()) {
                    val mArr = JSONArray()
                    for (m in recentMemories) {
                        mArr.put(
                            JSONObject()
                                .put("kind", m.kind.name)
                                .put("evidenceKind", m.evidenceKind.name)
                                .put("headline", m.headline)
                                .put("caption", m.caption.take(120))
                                .put("age", formatRelativeAge(m.observedAtEpochMs, nowMs))
                        )
                    }
                    memObj.put("sketchbookMemories", mArr)
                    memoryActuallyIncluded = true
                }

                val heroKeepsakes = uiState.hearthKeepsakes.values
                    .filter { it.characterId == hero.id }
                    .sortedByDescending { it.earnedAtEpochMs }
                    .take(MAX_KEEPSAKES)
                if (heroKeepsakes.isNotEmpty()) {
                    val kArr = JSONArray()
                    for (k in heroKeepsakes) {
                        val evidenceKind = if (k.isBaselineSighting) {
                            GuildChronicleEvidenceKind.BASELINE_OBSERVED.name
                        } else {
                            GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION.name
                        }
                        kArr.put(
                            JSONObject()
                                .put("title", k.title)
                                .put("evidenceKind", evidenceKind)
                                .put("story", k.story.take(100))
                        )
                    }
                    memObj.put("keepsakes", kArr)
                    memoryActuallyIncluded = true
                }

                val heroTenure = uiState.equipmentTenure.values
                    .filter { it.characterKey == heroKey || it.characterId == hero.id }
                    .filter { it.isLongServingActive || it.isSignificantRetirement }
                    .sortedWith(
                        compareByDescending<com.example.data.EquipmentTenureRecord> { it.isSignificantRetirement }
                            .thenByDescending { it.confirmedReplacedAtEpochMs ?: it.lastObservedEpochMs }
                    )
                    .take(4)
                if (heroTenure.isNotEmpty()) {
                    val tArr = JSONArray()
                    for (rec in heroTenure) {
                        val evidenceKind = if (rec.wasPresentAtBaseline) {
                            GuildChronicleEvidenceKind.BASELINE_OBSERVED.name
                        } else {
                            GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION.name
                        }
                        val tObj = JSONObject()
                            .put("itemId", rec.itemId)
                            .put("name", rec.itemName)
                            .put("slot", rec.lastSlot.label)
                            .put("firstObservedLevel", rec.firstObservedLevel)
                            .put("lastObservedLevel", rec.lastObservedLevel)
                            .put("distinctObservations", rec.distinctObservationCount)
                            .put("status", tenureStatus(rec, hero))
                            .put("evidenceKind", evidenceKind)
                        rec.replacedByItemName?.let { tObj.put("replacedBy", it) }
                        rec.replacedByItemId?.let { replacedId ->
                            tObj.put("replacedByItemId", replacedId)
                            registerItem(
                                AskMaruVerifiedItemEvidence(
                                    itemId = replacedId,
                                    name = rec.replacedByItemName ?: "Item #$replacedId",
                                    slotOrCategory = rec.lastSlot.label
                                )
                            )
                        }
                        registerItem(
                            AskMaruVerifiedItemEvidence(
                                itemId = rec.itemId,
                                name = rec.itemName,
                                slotOrCategory = rec.lastSlot.label
                            )
                        )
                        registerScalar(rec.firstObservedLevel.toDouble())
                        registerScalar(rec.lastObservedLevel.toDouble())
                        registerScalar(rec.distinctObservationCount.toDouble())
                        tArr.put(tObj)
                    }
                    memObj.put("longServingEquipment", tArr)
                    memoryActuallyIncluded = true
                }
            }

            val guildEvents = collectScopedGuildEvents(uiState)
            if (guildEvents.isNotEmpty()) {
                val gArr = JSONArray()
                for (ev in guildEvents.take(MAX_GUILD_EVENTS)) {
                    gArr.put(
                        JSONObject()
                            .put("guild", ev.guildName)
                            .put("evidenceKind", ev.evidence.name)
                            .put("headline", ev.headline)
                            .put("age", formatRelativeAge(ev.observedAtEpochMs, nowMs))
                    )
                }
                memObj.put("guildChronicle", gArr)
                memoryActuallyIncluded = true
            }

            if (memoryActuallyIncluded) {
                root.put(PERSONAL_MEMORY_KEY, memObj)
            }
        } else if (!includeMemoryContext && intent == AskMaruIntent.PERSONAL_MEMORY) {
            root.put("personalMemoryNote", "Personal memory sharing is currently turned OFF by the user.")
        }

        if (stalenessWarnings.isNotEmpty()) {
            root.put("stalenessWarnings", JSONArray(stalenessWarnings.toList()))
        }

        // Enforce strict payload size cap cleanly by trimming lower-priority optional sections.
        var jsonString = root.toString()
        val trimOrder = listOf("ownedMaterials", "watchedItems", "farms", "guildChronicle", "journalatorStats", "lowestSlots")
        for (key in trimOrder) {
            if (jsonString.length <= MAX_CONTEXT_CHARS) break
            if (root.has(key)) {
                root.remove(key)
                jsonString = root.toString()
            } else if (root.has(PERSONAL_MEMORY_KEY)) {
                val pm = root.getJSONObject(PERSONAL_MEMORY_KEY)
                if (pm.has(key)) {
                    pm.remove(key)
                    jsonString = root.toString()
                }
            }
        }
        // Still too long: drop whole entries from the end of the longest list, so the JSON stays valid
        // and the most relevant entries (listed first) survive.
        while (jsonString.length > MAX_CONTEXT_CHARS) {
            val longest = collectArrays(root).filter { it.length() > 0 }.maxByOrNull { it.toString().length } ?: break
            longest.remove(longest.length() - 1)
            jsonString = root.toString()
        }
        if (jsonString.length > MAX_CONTEXT_CHARS) {
            jsonString = "{}"
        }

        return AskMaruContextBundle(
            sessionKey = sessionKey,
            intent = intent,
            contextJson = jsonString,
            allowedItemIds = allowedItemIds,
            itemEvidenceById = itemEvidenceById,
            numberEvidence = AskMaruNumberEvidence(
                allowedCopperValues = copperValues,
                allowedPercentValues = percentValues,
                allowedScalarValues = scalarValues,
                allowDropRatePercent = allowDropRatePercent,
                allowDpsClaims = allowDpsClaims,
                allowGoldPerHourClaims = allowGoldPerHourClaims
            ),
            stalenessWarnings = stalenessWarnings.toList(),
            knowledgeSummary = knowledgeSummary,
            memoryIncluded = memoryActuallyIncluded,
            approxCharCount = jsonString.length,
            focusContext = focusContext,
            memorySharingAllowed = includeMemoryContext
        )
    }

    private fun collectArrays(node: JSONObject): List<JSONArray> =
        node.keys().asSequence().toList().flatMap { key ->
            when (val value = node.get(key)) {
                is JSONArray -> listOf(value)
                is JSONObject -> collectArrays(value)
                else -> emptyList()
            }
        }

    private fun registerUpgradeEvidence(
        up: UpgradeCandidateResult,
        register: (AskMaruVerifiedItemEvidence) -> Unit
    ) {
        register(
            AskMaruVerifiedItemEvidence(
                itemId = up.item.itemId,
                name = up.item.name,
                rarity = up.item.rarity,
                slotOrCategory = up.item.slot.label,
                unitBuyoutCopper = up.ahPriceCopper,
                avg7dCopper = up.baseAvg7dCopper,
                scoreDeltaPoints = up.metricDelta,
                scoreGainPct = up.pctGain,
                sourceNote = "AH upgrade vs ${up.currentItemName}",
                badgeText = up.ahPriceCopper?.let(::formatGoldCompact)
            )
        )
    }

    private fun registerCraftEvidence(
        c: CraftGoldOpportunity,
        register: (AskMaruVerifiedItemEvidence) -> Unit
    ) {
        register(
            AskMaruVerifiedItemEvidence(
                itemId = c.spec.finishedItemId,
                name = c.spec.name,
                rarity = ItemRarity.COMMON,
                slotOrCategory = c.spec.profession,
                unitBuyoutCopper = c.finishedUnitBuyoutCopper,
                avg7dCopper = c.marketAvg7dCopper,
                craftMarginCopper = c.estimatedEconomicMarginCopper,
                cashOutlayCopper = c.cashOutlayNowCopper,
                sourceNote = c.priceBasisLabel,
                isStale = c.isStale,
                badgeText = c.estimatedEconomicMarginCopper?.let { formatGoldCompact(it) }
            )
        )
    }

    private fun registerFarmEvidence(
        f: FarmGoldOpportunity,
        register: (AskMaruVerifiedItemEvidence) -> Unit
    ) {
        val buyout = f.verifiedUnitBuyoutCopper ?: f.staleUnitBuyoutCopper
        register(
            AskMaruVerifiedItemEvidence(
                itemId = f.spec.primaryItemId,
                name = f.spec.primaryItemName,
                rarity = ItemRarity.COMMON,
                slotOrCategory = "Farm · ${f.spec.location}",
                unitBuyoutCopper = buyout,
                avg7dCopper = f.marketAvg7dCopper,
                dropChancePct = f.dropChancePct,
                sourceNote = f.spec.sourceName,
                isStale = f.isStale,
                badgeText = f.dropChancePct?.let { "${String.format(java.util.Locale.US, "%.1f", it)}% drop" }
            )
        )
    }

    /** Says no more than the snapshots do, so a single swap isn't passed on as a permanent retirement. */
    private fun tenureStatus(record: EquipmentTenureRecord, hero: ForeverCharacter): String {
        val family = EquipmentTenureRules.slotFamily(record.lastSlot)
        return when {
            hero.equippedItems.any { it.itemId == record.itemId && it.slot in family } -> "EQUIPPED_AT_LAST_CHECK_IN"
            record.isRetirementConfirmed -> "REPLACED_AND_STILL_OFF_AT_LATER_CHECK_IN"
            record.isRetired -> "REPLACED_AT_ONE_CHECK_IN_MAY_BE_TEMPORARY"
            hero.equippedItems.isEmpty() -> "LAST_SEEN_EQUIPPED"
            else -> "NOT_EQUIPPED_AT_LAST_CHECK_IN"
        }
    }

    private fun activeArmoryProfileFor(
        uiState: MaruUiState,
        hero: ForeverCharacter
    ): SavedArmoryProfileRecord? {
        val heroKey = CampfireMemory.key(hero)
        fun belongsToHero(record: SavedArmoryProfileRecord): Boolean =
            record.characterId == hero.id ||
                record.cachedCharacter?.id == hero.id ||
                record.cachedCharacter?.let { CampfireMemory.key(it) == heroKey } == true

        uiState.savedArmoryProfile?.takeIf(::belongsToHero)?.let { return it }
        uiState.savedArmoryProfiles[hero.id]?.takeIf { rec ->
            (rec.characterId == null && rec.cachedCharacter == null) || belongsToHero(rec)
        }?.let { return it }
        return uiState.savedArmoryProfiles.values.firstOrNull(::belongsToHero)
    }

    private fun collectScopedGuildEvents(uiState: MaruUiState): List<GuildChronicleEvent> {
        val hero = uiState.activeCharacter ?: return emptyList()
        val savedArmory = activeArmoryProfileFor(uiState, hero)
        val selection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = hero,
            savedArmoryProfile = savedArmory,
            followedGuilds = uiState.followedGuilds,
            fallbackRegion = uiState.region,
            manualSelectedGuildKey = null
        )
        val ownGuildKey = selection.resolvedGuild?.guildKey ?: selection.verifiedGuildKey
            ?: return emptyList()
        val verifiedGuildName = selection.verifiedGuildName
        val verifiedGuildSlug = verifiedGuildName?.let(GuildLedger::slugify)?.takeIf { it.isNotBlank() }

        return uiState.guildChronicle.guilds.values
            .filter { guild ->
                guild.region == uiState.region &&
                    guild.region == selection.verifiedGuildRegion &&
                    (guild.ruleset == null || guild.ruleset == uiState.ruleset) &&
                    (guild.faction == null || guild.faction == uiState.faction) &&
                    (
                        guild.guildKey == ownGuildKey ||
                            (selection.verifiedGuildKey != null && guild.guildKey == selection.verifiedGuildKey) ||
                            (verifiedGuildSlug != null && guild.slug.equals(verifiedGuildSlug, ignoreCase = true)) ||
                            (verifiedGuildName != null && guild.name.trim().equals(verifiedGuildName, ignoreCase = true))
                        )
            }
            .flatMap { it.events }
            .sortedByDescending { it.observedAtEpochMs }
    }

    private fun countScopedGuildEvents(uiState: MaruUiState): Int =
        collectScopedGuildEvents(uiState).size
}
