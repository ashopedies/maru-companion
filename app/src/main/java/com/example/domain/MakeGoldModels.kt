package com.example.domain

enum class OpportunityReadiness(val label: String) {
    READY_NOW("Ready now"),
    REQUIRES_RECIPE_OR_SKILL("Needs recipe / skill"),
    REQUIREMENTS_UNKNOWN("Requirements unknown")
}

enum class DemandStatus(val label: String) {
    HIGH_DEMAND("High demand"),
    MODERATE_DEMAND("Moderate demand"),
    LOW_DEMAND("Low demand"),
    DEMAND_UNKNOWN("Demand unknown")
}

data class DemandAssessment(
    val status: DemandStatus,
    val evidenceSummary: String,
    val observationPeriodLabel: String? = null
)

enum class MaruFontChoice(
    val storageKey: String,
    val label: String,
    val caption: String
) {
    DEFAULT(
        storageKey = "default",
        label = "Maru default",
        caption = "Cinzel titles · Plus Jakarta Sans · JetBrains Mono"
    ),
    BARLOW_SEMI_CONDENSED(
        storageKey = "barlow_semi_condensed",
        label = "Barlow Semi Condensed",
        caption = "Compact, high-legibility condensed humanist sans"
    );

    companion object {
        fun fromStorageKey(raw: String?): MaruFontChoice {
            val normalized = raw?.trim() ?: return DEFAULT
            if (normalized.equals("expressway", ignoreCase = true)) {
                return BARLOW_SEMI_CONDENSED
            }
            return entries.firstOrNull { it.storageKey.equals(normalized, ignoreCase = true) } ?: DEFAULT
        }
    }
}

data class AppearanceSettings(
    val useClassColor: Boolean = false,
    val matchMaruClassLook: Boolean = false,
    val darkTheme: Boolean = true,
    val showResetTimers: Boolean = true,
    val fontChoice: MaruFontChoice = MaruFontChoice.DEFAULT
)

data class CharacterProfessionEntry(
    val name: String,
    val skillLevel: Int
)

internal fun professionKey(name: String): String {
    val raw = name.trim().lowercase()
        .removePrefix("classic ")
        .removePrefix("forever ")
        .trim()
    return when (raw) {
        "alchemie" -> "alchemy"
        "kräuterkunde" -> "herbalism"
        "bergbau" -> "mining"
        "schmiedekunst" -> "blacksmithing"
        "lederverarbeitung" -> "leatherworking"
        "kürschnerei" -> "skinning"
        "verzauberkunst" -> "enchanting"
        "schneiderei" -> "tailoring"
        "ingenieurskunst" -> "engineering"
        "kochkunst" -> "cooking"
        "erste hilfe" -> "first aid"
        "angeln" -> "fishing"
        else -> raw
    }
}

data class ScannedRecipeReagent(
    val id: Int,
    val name: String,
    val count: Int
)

data class ScannedTradeSkillRecipe(
    val name: String,
    val learned: Boolean,
    val difficulty: String = "unknown",
    val craftedItemId: Int = 0,
    val minMade: Int = 1,
    val maxMade: Int = 1,
    val reagents: List<ScannedRecipeReagent> = emptyList()
)

data class ScannedProfessionRecipes(
    val profession: String,
    val skill: Int = 0,
    val maxSkill: Int = 0,
    val scannedAtEpochSec: Long = 0L,
    val learnedCount: Int = 0,
    val unlearnedCount: Int = 0,
    val entries: List<ScannedTradeSkillRecipe> = emptyList()
)

data class CharacterProfessionProfile(
    val characterId: String,
    val professions: List<CharacterProfessionEntry> = emptyList(),
    val knownRecipeIds: Set<Int> = emptySet(),
    val ownedMaterials: Map<Int, Int> = emptyMap(),
    val scannedRecipes: Map<String, ScannedProfessionRecipes> = emptyMap(),
    val presentMaterialIds: Set<Int> = emptySet()
) {
    fun skillFor(professionName: String): Int? =
        professions.firstOrNull { professionKey(it.name) == professionKey(professionName) }?.skillLevel

    fun hasProfession(professionName: String): Boolean = skillFor(professionName) != null

    fun scannedFor(professionName: String): ScannedProfessionRecipes? {
        val target = professionKey(professionName)
        return scannedRecipes.entries.firstOrNull { (prof, _) -> professionKey(prof) == target }?.value
    }

    fun exactOwnedCount(itemId: Int): Int = (ownedMaterials[itemId] ?: 0).coerceAtLeast(0)

    fun isMaterialPresentWithoutExactCount(itemId: Int): Boolean =
        itemId in presentMaterialIds && exactOwnedCount(itemId) == 0

    fun allMarkedMaterialIds(): Set<Int> =
        ownedMaterials.filterValues { it > 0 }.keys + presentMaterialIds
}

data class FarmRunLog(
    val id: String,
    val farmId: String,
    val characterId: String,
    val durationMinutes: Int,
    val drops: Map<Int, Int>,
    val recordedAtEpochMs: Long
)

enum class GoldPlanKind(val label: String) {
    FARM("Farm"),
    CRAFT("Crafting")
}

data class PinnedGoldPlan(
    val id: String,
    val characterId: String?,
    val characterName: String,
    val kind: GoldPlanKind,
    val title: String,
    val subtitle: String,
    val targetItemId: Int,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val summaryLine: String,
    val calculationBreakdown: String,
    val sourceLabel: String,
    val observedAtEpochMs: Long?,
    val pinnedAtEpochMs: Long
)

data class GoldCraftSpec(
    val finishedItemId: Int,
    val name: String,
    val profession: String,
    val requiredSkill: Int?,
    val requiresLearnedRecipe: Boolean = false,
    val recipeSourceHint: String? = null,
    val reagents: List<Pair<Int, Int>>,
    val confirmedOutputQuantity: Int? = null,
    val ahFeeRate: Double = 0.05,
    val cooldownMinutes: Int? = null
)

enum class FarmSourceKind(val label: String, val wowheadAnchor: String) {
    CREATURE_DROP("Creature drop", "dropped-by"),
    HERBALISM_NODE("Herbalism node", "gathered-from-object"),
    MINING_VEIN("Mining vein", "mined-from-object"),
    SKINNING_BEAST("Skinning", "skinned-from"),
    FISHING_POOL("Fishing", "fished-in")
}

enum class DropRateBasis(val label: String) {
    FOREVER_OBSERVED("Forever drop"),
    CLASSIC_ERA_FALLBACK("Classic est."),
    FOREVER_UNKNOWN("Drop rate unrecorded")
}

data class ForeverDropRateEntry(
    val itemId: Int,
    val sourceName: String,
    val dropChancePct: Double,
    val sampleKills: Int,
    val isForeverVerified: Boolean
)

/**
 * Validates exact human-readable drop-table reference URLs (Wowhead Forever item pages
 * or warcraft.wiki.gg pages) before opening them in an external browser.
 */
fun isAllowedDropReferenceUrl(rawUrl: String): Boolean {
    val trimmed = rawUrl.trim()
    if (trimmed.isBlank()) return false
    val wowheadForever = Regex(
        """^https://www\.wowhead\.com/forever/item=\d+(?:#[a-z0-9-]+)?$""",
        RegexOption.IGNORE_CASE
    )
    val warcraftWiki = Regex(
        """^https://warcraft\.wiki\.gg/wiki/[A-Za-z0-9_%'()./-]+(?:#[A-Za-z0-9_.-]+)?$"""
    )
    return wowheadForever.matches(trimmed) || warcraftWiki.matches(trimmed)
}

data class FarmDropObservation(
    val farmId: String,
    val itemId: Int,
    val sourceName: String,
    val zone: String,
    val basis: DropRateBasis,
    val dropChancePct: Double? = null,
    val sampleSize: Int? = null,
    val gameVersionLabel: String = "WoW: Forever",
    val sourceReferenceName: String = "Wowhead Forever",
    val sourceReferenceUrl: String,
    val cachedAtEpochMs: Long? = null
) {
    val sampleKills: Int?
        get() = sampleSize

    val isForeverVerified: Boolean
        get() = basis == DropRateBasis.FOREVER_OBSERVED && dropChancePct != null

    /**
     * Classic Era fallback rows and unknown percentages are strictly excluded
     * from Forever-based drop-rate rankings.
     */
    val isEligibleForForeverRanking: Boolean
        get() = isForeverVerified

    val hasValidReferenceUrl: Boolean
        get() = isAllowedDropReferenceUrl(sourceReferenceUrl)
}

data class GoldFarmSpec(
    val farmId: String,
    val title: String,
    val primaryItemId: Int,
    val primaryItemName: String,
    val sourceName: String,
    val sourceKind: FarmSourceKind,
    val location: String,
    val minLevel: Int?,
    val requiredProfession: String? = null,
    val requiredSkill: Int? = null,
    val isGathering: Boolean = false,
    val trackedDropIds: List<Int>,
    val sourceReferenceName: String = "Wowhead Forever",
    val sourceReferenceUrl: String = "https://www.wowhead.com/forever/item=$primaryItemId#${sourceKind.wowheadAnchor}",
    val notes: String
) {
    val zone: String
        get() = location
}

data class CraftReagentBreakdown(
    val itemId: Int,
    val itemName: String,
    val requiredQty: Int,
    val ownedQty: Int,
    val toBuyQty: Int,
    val unitBuyoutCopper: Long?,
    val fullOpportunityCostCopper: Long?,
    val cashOutlayCopper: Long?,
    val suppliedByProfession: String? = null,
    val buySource: String = "AH",
    val auctionUnit: Long? = unitBuyoutCopper,
    val listingCount: Int? = null,
    val isPresenceOnly: Boolean = false
)

data class CraftGoldOpportunity(
    val spec: GoldCraftSpec,
    val readiness: OpportunityReadiness,
    val readinessReason: String,
    val crossProfessionNote: String?,
    val demand: DemandAssessment,
    val outputPerBatch: Int?,
    val finishedUnitBuyoutCopper: Long?,
    val grossProceedsCopper: Long?,
    val ahFeeCopper: Long?,
    val estimatedNetProceedsCopper: Long?,
    val fullMaterialCostCopper: Long?,
    val cashOutlayNowCopper: Long?,
    val estimatedEconomicMarginCopper: Long?,
    val priceBasisLabel: String,
    val pricingStatusNote: String?,
    val reagents: List<CraftReagentBreakdown>,
    val sourceLabel: String,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val observedAtEpochMs: Long?,
    val isStale: Boolean,
    val listingCount: Int?,
    val calculationSummary: String,
    val markedGain: Long? = null,
    val marketAvg7dCopper: Long? = null,
    val pctVsAvg: Double? = null,
    val priceHistoryCopper: List<Long> = emptyList(),
    val isRecipeConfirmedKnown: Boolean = false,
    val thinSupplyWarning: String? = null,
    val depositCautionNote: String? = null,
    val cachedFallbackAgeLabel: String? = null,
    val isScannedFromAddon: Boolean = false,
    val isScannedUnlearned: Boolean = false,
    /** Learned according to a Lua scan, whatever the user marked by hand. */
    val isKnownFromScan: Boolean = false,
    val usesCachedFallbackPrice: Boolean = false,
    val effectSummary: String? = ConsumableEffectCatalog.summaryFor(spec.finishedItemId, spec.name)
) {
    val isEligibleForPersonalSuggestion: Boolean
        get() = isRecipeConfirmedKnown &&
            !isStale &&
            !usesCachedFallbackPrice &&
            cachedFallbackAgeLabel == null &&
            estimatedEconomicMarginCopper != null &&
            estimatedEconomicMarginCopper > 0L

    val shouldShowUnlearnedBadge: Boolean
        get() = !isRecipeConfirmedKnown && (isScannedUnlearned || spec.requiresLearnedRecipe)

    val marginPercent: Double? get() = grossProceedsCopper?.takeIf { it > 0 }?.let { gross ->
        estimatedEconomicMarginCopper?.let { 100.0 * it / gross }
    }
    val markedMarginPercent: Double? get() = grossProceedsCopper?.takeIf { it > 0 }?.let { gross ->
        markedGain?.let { 100.0 * it / gross }
    }
    val closeThreshold: Long get() = maxOf(1L, (grossProceedsCopper ?: 0L) / 100)
}

enum class CraftSelfUseVerdict {
    CRAFT_CHEAPER,
    BUY_AH_CHEAPER,
    BREAK_EVEN,
    MISSING_QUOTE
}

data class CraftSelfUseSummary(
    val verdict: CraftSelfUseVerdict,
    val headline: String,
    val detail: String,
    val cashOutlayLine: String? = null,
    val craftCostPerUnitCopper: Long? = null,
    val ahBuyPerUnitCopper: Long? = null,
    val savingsPerBatchCopper: Long? = null
)

data class FarmGoldOpportunity(
    val spec: GoldFarmSpec,
    val dropObservation: FarmDropObservation,
    val readiness: OpportunityReadiness,
    val readinessReason: String,
    val fitReason: String,
    val crossProfessionNote: String?,
    val demand: DemandAssessment,
    val verifiedUnitBuyoutCopper: Long?,
    val staleUnitBuyoutCopper: Long?,
    val priceStatusLabel: String,
    val listingCount: Int?,
    val sourceLabel: String,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val observedAtEpochMs: Long?,
    val isStale: Boolean,
    val calculationSummary: String,
    val marketAvg7dCopper: Long? = null,
    val pctVsAvg: Double? = null,
    val priceHistoryCopper: List<Long> = emptyList()
) {
    val dropChancePct: Double?
        get() = dropObservation.dropChancePct

    val sampleKills: Int?
        get() = dropObservation.sampleKills

    val isForeverVerified: Boolean
        get() = dropObservation.isForeverVerified
}

enum class MakeGoldSegment(val label: String) {
    PROFESSIONS("My materials"),
    CRAFT("Crafting"),
    MARKET("Market"),
    WATCH("Watch")
}

enum class MarketSortOrder(val label: String) {
    PCT_VS_AVG("% vs avg"),
    ASKING_PRICE("Asking price"),
    LISTINGS("Listings"),
    FOREVER_DROP_RATE("Forever drop %"),
    NAME("Name");

    /** This order, or asking price when [sourceId] has no average to sort by. */
    fun availableFor(sourceId: MarketPriceSourceId): MarketSortOrder =
        if (this == PCT_VS_AVG && !sourceId.hasSevenDayAverage) ASKING_PRICE else this

    companion object {
        fun optionsFor(sourceId: MarketPriceSourceId): List<MarketSortOrder> =
            entries.filter { it.availableFor(sourceId) == it }
    }
}

enum class WatchSourceKind(val label: String) {
    MARKET("Market"),
    CRAFT("Crafting"),
    FARM("Farm"),
    GEAR("Gear"),
    MIGRATED("Saved")
}

data class WatchedItemRecord(
    val itemId: Int,
    val itemName: String,
    val baselineBuyoutCopper: Long? = null,
    val watchedAtEpochMs: Long = 0L,
    val sourceKind: WatchSourceKind = WatchSourceKind.MARKET,
    val sourceNote: String? = null,
    /** Price source of [baselineBuyoutCopper]; null on records saved before Umbral, which used AHledger. */
    val baselineSourceId: MarketPriceSourceId? = null
) {
    /** The captured baseline, or null when there is none or it came from another price source. */
    fun baselineFrom(sourceId: MarketPriceSourceId): Long? = baselineBuyoutCopper?.takeIf {
        it > 0L && (baselineSourceId ?: MarketPriceSourceId.AHLEDGER) == sourceId
    }
}

enum class MakeGoldSort(val label: String) {
    READINESS("Readiness"),
    FOREVER_DROP_RATE("Forever drop %"),
    ASKING_PRICE("Asking price"),
    LISTINGS("Listings"),
    NAME("Name")
}

data class MakeGoldFilterState(
    val segment: MakeGoldSegment = MakeGoldSegment.PROFESSIONS,
    val readyOnly: Boolean = false,
    val searchQuery: String = "",
    val sort: MakeGoldSort = MakeGoldSort.ASKING_PRICE,
    val expandedOpportunityId: String? = null,
    val marketCategory: String = "All",
    val marketSort: MarketSortOrder = MarketSortOrder.ASKING_PRICE,
    val focusedWatchItemId: Int? = null
)

data class WowheadReagentRecipeRef(
    val craftedItemId: Int,
    val craftedName: String
)

data class WowheadReagentLookupCacheEntry(
    val itemId: Int,
    val itemName: String? = null,
    val iconName: String? = null,
    val recipes: List<WowheadReagentRecipeRef> = emptyList(),
    val checkedAtEpochMs: Long
)

