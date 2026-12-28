package com.example.domain

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.ClassDruid
import com.example.ui.theme.ClassHunter
import com.example.ui.theme.ClassMage
import com.example.ui.theme.ClassPaladin
import com.example.ui.theme.ClassPriest
import com.example.ui.theme.ClassRogue
import com.example.ui.theme.ClassShaman
import com.example.ui.theme.ClassWarlock
import com.example.ui.theme.ClassWarrior
import com.example.ui.theme.RarityCommon
import com.example.ui.theme.RarityEpic
import com.example.ui.theme.RarityLegendary
import com.example.ui.theme.RarityRare
import com.example.ui.theme.RarityUncommon
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class WowRegion(val code: String, val label: String) {
    US("US", "Americas & OC"),
    EU("EU", "Europe");

    companion object {
        fun fromCode(raw: String?): WowRegion =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: EU
    }
}

enum class WowRuleset(val apiName: String, val rulesetId: Int) {
    Normal("Normal", 1),
    PvP("PvP", 2),
    RP("RP", 3),
    RP_PvP("RP-PvP", 4),
    Hardcore("Hardcore", 5);

    companion object {
        fun fromApiName(raw: String?): WowRuleset =
            entries.firstOrNull { it.apiName.equals(raw, ignoreCase = true) } ?: PvP
    }
}

enum class WowFaction(val label: String) {
    HORDE("Horde"),
    ALLIANCE("Alliance");

    companion object {
        fun fromRaw(raw: String?): WowFaction =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HORDE
    }
}

enum class WowClass(
    val displayName: String,
    val color: Color,
    val specs: List<String>,
    val isCasterOrHealer: Boolean,
    val isHealerCapable: Boolean
) {
    WARRIOR("Warrior", ClassWarrior, listOf("Fury", "Arms", "Protection"), false, false),
    MAGE("Mage", ClassMage, listOf("Frost", "Fire", "Arcane"), true, false),
    ROGUE("Rogue", ClassRogue, listOf("Combat", "Assassination", "Subtlety"), false, false),
    PRIEST("Priest", ClassPriest, listOf("Holy", "Shadow", "Discipline"), true, true),
    HUNTER("Hunter", ClassHunter, listOf("Marksmanship", "Beast Mastery", "Survival"), false, false),
    WARLOCK("Warlock", ClassWarlock, listOf("Affliction", "Destruction", "Demonology"), true, false),
    PALADIN("Paladin", ClassPaladin, listOf("Holy", "Retribution", "Protection"), false, true),
    SHAMAN("Shaman", ClassShaman, listOf("Restoration", "Elemental", "Enhancement"), true, true),
    DRUID("Druid", ClassDruid, listOf("Feral", "Restoration", "Balance"), true, true);

    companion object {
        fun fromRaw(raw: String?): WowClass =
            entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) || it.displayName.equals(raw, ignoreCase = true)
            } ?: WARRIOR
    }
}

enum class GearSlot(val label: String, val shortLabel: String, val enchantable: Boolean) {
    HEAD("Head", "Head", true),
    NECK("Neck", "Neck", false),
    SHOULDERS("Shoulders", "Shld", true),
    BACK("Back", "Back", true),
    CHEST("Chest", "Chst", true),
    WRIST("Wrist", "Wrst", true),
    HANDS("Hands", "Hnds", true),
    WAIST("Waist", "Wst", false),
    LEGS("Legs", "Legs", true),
    FEET("Feet", "Feet", true),
    FINGER1("Finger 1", "Rng1", false),
    FINGER2("Finger 2", "Rng2", false),
    TRINKET1("Trinket 1", "Trk1", false),
    TRINKET2("Trinket 2", "Trk2", false),
    MAIN_HAND("Main Hand", "MH", true),
    OFF_HAND("Off Hand", "OH", true),
    RANGED("Ranged", "Rngd", false);

    companion object {
        fun fromRaw(raw: String?): GearSlot =
            entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) || it.label.equals(raw, ignoreCase = true)
            } ?: MAIN_HAND
    }
}

enum class ItemRarity(val color: Color) {
    COMMON(RarityCommon),
    UNCOMMON(RarityUncommon),
    RARE(RarityRare),
    EPIC(RarityEpic),
    LEGENDARY(RarityLegendary);

    companion object {
        fun fromRaw(raw: String?): ItemRarity =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: RARE
    }
}

enum class FightStyle(val label: String, val targetCount: Int) {
    PATCHWERK("Single Target", 1),
    CLEAVE("2-Target Cleave", 2),
    DUNGEON("Dungeon Pack", 3);

    companion object {
        fun fromRaw(raw: String?): FightStyle =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PATCHWERK
    }
}

enum class CharacterSourceType(val label: String) {
    BLIZZARD_ARMORY("Blizzard Armory"),
    WOWSIMS_IMPORT("WoWSims Import"),
    SIMC_IMPORT("/simc Import");

    companion object {
        fun fromRaw(raw: String?): CharacterSourceType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WOWSIMS_IMPORT
    }
}

data class CharacterStats(
    val strength: Double = 0.0,
    val agility: Double = 0.0,
    val stamina: Double = 0.0,
    val intellect: Double = 0.0,
    val spirit: Double = 0.0,
    val attackPower: Double = 0.0,
    val spellPower: Double = 0.0,
    val healingPower: Double = 0.0,
    val hitPct: Double = 0.0,
    val critPct: Double = 0.0,
    val hastePct: Double = 0.0,
    val mp5: Double = 0.0,
    val armor: Double = 0.0,
    val weaponDps: Double = 0.0,
    val defense: Double = 0.0,
    val dodgePct: Double = 0.0,
    val parryPct: Double = 0.0,
    val blockPct: Double = 0.0,
    val blockValue: Double = 0.0
) {
    operator fun plus(other: CharacterStats): CharacterStats = CharacterStats(
        strength = strength + other.strength,
        agility = agility + other.agility,
        stamina = stamina + other.stamina,
        intellect = intellect + other.intellect,
        spirit = spirit + other.spirit,
        attackPower = attackPower + other.attackPower,
        spellPower = spellPower + other.spellPower,
        healingPower = healingPower + other.healingPower,
        hitPct = hitPct + other.hitPct,
        critPct = critPct + other.critPct,
        hastePct = hastePct + other.hastePct,
        mp5 = mp5 + other.mp5,
        armor = armor + other.armor,
        weaponDps = weaponDps + other.weaponDps,
        defense = defense + other.defense,
        dodgePct = dodgePct + other.dodgePct,
        parryPct = parryPct + other.parryPct,
        blockPct = blockPct + other.blockPct,
        blockValue = blockValue + other.blockValue
    )

    fun toFirestoreMap(): Map<String, Any> = buildMap {
        put("strength", strength)
        put("agility", agility)
        put("stamina", stamina)
        put("intellect", intellect)
        put("spirit", spirit)
        put("attackPower", attackPower)
        put("spellPower", spellPower)
        put("healingPower", healingPower)
        put("hitPct", hitPct)
        put("critPct", critPct)
        put("hastePct", hastePct)
        put("mp5", mp5)
        put("armor", armor)
        put("weaponDps", weaponDps)
        if (defense != 0.0) put("defense", defense)
        if (dodgePct != 0.0) put("dodgePct", dodgePct)
        if (parryPct != 0.0) put("parryPct", parryPct)
        if (blockPct != 0.0) put("blockPct", blockPct)
        if (blockValue != 0.0) put("blockValue", blockValue)
    }

    companion object {
        fun fromMap(map: Map<String, Any?>?): CharacterStats {
            if (map == null) return CharacterStats()
            fun num(key: String) = (map[key] as? Number)?.toDouble() ?: 0.0
            return CharacterStats(
                strength = num("strength"),
                agility = num("agility"),
                stamina = num("stamina"),
                intellect = num("intellect"),
                spirit = num("spirit"),
                attackPower = num("attackPower"),
                spellPower = num("spellPower"),
                healingPower = num("healingPower"),
                hitPct = num("hitPct"),
                critPct = num("critPct"),
                hastePct = num("hastePct"),
                mp5 = num("mp5"),
                armor = num("armor"),
                weaponDps = num("weaponDps"),
                defense = num("defense"),
                dodgePct = num("dodgePct"),
                parryPct = num("parryPct"),
                blockPct = num("blockPct"),
                blockValue = num("blockValue")
            )
        }
    }
}

data class EquippedSlotItem(
    val slot: GearSlot,
    val itemId: Int,
    val name: String,
    val itemLevel: Int,
    val rarity: ItemRarity,
    val enchantName: String? = null,
    val stats: CharacterStats = CharacterStats(),
    val weaponSpeedSec: Double? = null,
    val iconName: String? = null
) {
    fun toFirestoreMap(): Map<String, Any> = buildMap {
        put("slot", slot.name)
        put("itemId", itemId)
        put("name", name)
        put("itemLevel", itemLevel)
        put("rarity", rarity.name)
        if (!enchantName.isNullOrBlank()) put("enchantName", enchantName)
        put("stats", stats.toFirestoreMap())
        if (weaponSpeedSec != null && weaponSpeedSec > 0.0) put("weaponSpeedSec", weaponSpeedSec)
        if (!iconName.isNullOrBlank()) put("iconName", iconName)
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun fromMap(map: Map<String, Any?>): EquippedSlotItem {
            return EquippedSlotItem(
                slot = GearSlot.fromRaw(map["slot"] as? String),
                itemId = (map["itemId"] as? Number)?.toInt() ?: 0,
                name = (map["name"] as? String).orEmpty(),
                itemLevel = (map["itemLevel"] as? Number)?.toInt() ?: 0,
                rarity = ItemRarity.fromRaw(map["rarity"] as? String),
                enchantName = map["enchantName"] as? String,
                stats = CharacterStats.fromMap(map["stats"] as? Map<String, Any?>),
                weaponSpeedSec = (map["weaponSpeedSec"] as? Number)?.toDouble()?.takeIf { it > 0.0 },
                iconName = WowIconResolver.normalizeIconName(map["iconName"] as? String)
            )
        }
    }
}

// --- Firestore Entities (1:1 parity with firestore.rules) ---

@Keep
@IgnoreExtraProperties
data class UserPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val defaultRegion: String = "EU",
    val defaultRuleset: String = "PvP",
    val defaultFaction: String = "HORDE",
    val activeCharacterId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SavedCharacterDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val region: String = "EU",
    val ruleset: String = "PvP",
    val faction: String = "HORDE",
    val wowClass: String = "WARRIOR",
    val spec: String = "Fury",
    val level: Long = 60L,
    val averageItemLevel: Long = 0L,
    val sourceType: String = "WOWSIMS_IMPORT",
    val renderUrl: String? = null,
    val talentsSummary: String? = null,
    val equippedSlots: List<Map<String, Any?>> = emptyList(),
    val baseStats: Map<String, Any?> = emptyMap(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomain(): ForeverCharacter = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.fromCode(region),
        ruleset = WowRuleset.fromApiName(ruleset),
        faction = WowFaction.fromRaw(faction),
        wowClass = WowClass.fromRaw(wowClass),
        spec = spec,
        level = level.toInt().coerceIn(1, 60),
        averageItemLevel = averageItemLevel.toInt().coerceAtLeast(0),
        sourceType = CharacterSourceType.fromRaw(sourceType),
        renderUrl = renderUrl,
        talentsSummary = talentsSummary,
        equippedItems = equippedSlots.map { EquippedSlotItem.fromMap(it) },
        baseStats = CharacterStats.fromMap(baseStats),
        updatedAtEpochMs = updatedAt?.toDate()?.time ?: 0L
    )
}

data class ForeverCharacter(
    val id: String,
    val name: String,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val faction: WowFaction,
    val wowClass: WowClass,
    val spec: String,
    val level: Int,
    val averageItemLevel: Int,
    val sourceType: CharacterSourceType,
    val renderUrl: String? = null,
    val talentsSummary: String? = null,
    val equippedItems: List<EquippedSlotItem> = emptyList(),
    val baseStats: CharacterStats = CharacterStats(),
    val updatedAtEpochMs: Long = 0L
)

@Keep
@IgnoreExtraProperties
data class SimProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val characterId: String = "",
    val label: String = "",
    val fightStyle: String = "PATCHWERK",
    val fightDurationSec: Long = 180L,
    val buffFlags: List<String> = emptyList(),
    val lastSimulatedDps: Double = 0.0,
    val overrideSlot: String? = null,
    val overrideItemId: Long? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

// --- Live Market, Analytics, Sim & Proactive Models ---

enum class QuoteProvenance {
    UNOBSERVED,
    PROVIDER_UNVERIFIED,
    VERIFIED_UNIT_BUYOUT
}

enum class DealScore(val label: String) {
    GREAT_DEAL("GREAT DEAL"),
    GOOD_BUY("BELOW AVG"),
    FAIR("STABLE"),
    VOLATILE("VOLATILE"),
    OVERPRICED("PEAK PRICE")
}

data class MarketPricePoint(
    val label: String,
    val dayLabel: String,
    val priceCopper: Long,
    val movingAvgCopper: Long,
    val quantity: Int
)

data class SalesEvidence(
    val soldUnitsObserved: Int,
    val observationWindowHours: Int,
    val sourceLabel: String
)

data class MarketItemSnapshot(
    val itemId: Int,
    val name: String,
    val category: String,
    val rarity: ItemRarity,
    val minBuyoutCopper: Long?,
    val marketAvg7dCopper: Long?,
    val quantity: Int?,
    val volatilityPct: Double?,
    val pctVsAvg: Double?,
    val dealScore: DealScore?,
    val provenance: QuoteProvenance = QuoteProvenance.UNOBSERVED,
    val observedRegion: WowRegion? = null,
    val observedRuleset: WowRuleset? = null,
    val observedAtEpochMs: Long? = null,
    val isStale: Boolean = false,
    val isCarriedForward: Boolean = false,
    val salesEvidence: SalesEvidence? = null,
    val priceSeries7d: List<MarketPricePoint> = emptyList(),
    val buyWindowMatrix: List<List<Double>> = emptyList(), // 7 days x 6 4-hour blocks (ratio vs weekly mean)
    val bestWindowTip: String? = null,
    val sourceLabel: String,
    val bidCopper: Long? = null,
    val marketValueCopper: Long? = null,
    val marketMedianCopper: Long? = null,
    val sourceId: MarketPriceSourceId? = null
) {
    val hasObservedQuote: Boolean
        get() = minBuyoutCopper != null &&
            minBuyoutCopper > 0L &&
            provenance != QuoteProvenance.UNOBSERVED

    val isBidOnlyListing: Boolean
        get() = !hasObservedQuote && bidCopper != null && bidCopper > 0L

    fun isFreshVerifiedUnitBuyoutFor(region: WowRegion, ruleset: WowRuleset): Boolean =
        provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT &&
            !isStale &&
            !isCarriedForward &&
            minBuyoutCopper != null &&
            minBuyoutCopper > 0L &&
            observedRegion == region &&
            observedRuleset == ruleset
}

data class StatCapStatus(
    val label: String,
    val currentPct: Double,
    val capPct: Double,
    val statusText: String,
    val isUnderCap: Boolean,
    val isOverCap: Boolean,
    val isRawNumber: Boolean = false,
    val showInCollapsed: Boolean = true,
    val isUnavailable: Boolean = false,
    val sourceLabel: String? = null
)

data class StatWeightEntry(
    val statName: String,
    val shortCode: String,
    val dpsPerPoint: Double,
    val normalizedEp: Double
)

enum class RandomSuffixRollConfidence {
    /** Fixed-stat item or listing with an explicit confirmed suffix. */
    CONFIRMED_FIXED_OR_EXPLICIT,
    /** Base random-enchant item scored strictly against suffixes observed in WoW: Forever AH or catalog data. */
    OBSERVED_FOREVER_POOL,
    /** Base random-enchant item with no observed WoW: Forever suffix listings or catalog suffix pool yet. */
    UNVERIFIED_THEORETICAL
}

data class UpgradeCandidateResult(
    val item: CatalogItem,
    val currentItemName: String,
    val metricDelta: Double,
    val pctGain: Double,
    val metricUnit: String,
    val longevityLabel: String,
    val ahPriceCopper: Long?,
    val copperPerDps: Long?,
    val equippedScore: Double = 0.0,
    val candidateScore: Double = metricDelta,
    val isRandomSuffixRollEstimate: Boolean = false,
    val randomSuffixConfidence: RandomSuffixRollConfidence = if (isRandomSuffixRollEstimate) {
        RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL
    } else {
        RandomSuffixRollConfidence.CONFIRMED_FIXED_OR_EXPLICIT
    },
    val evaluatedSuffixLabel: String? = null,
    val baseMarketCopper: Long? = null,
    val baseMedianCopper: Long? = null,
    val baseAvg7dCopper: Long? = null,
    val bonusKey: String? = null,
    val isEstimatedSuffixStats: Boolean = false,
    val listedQuantity: Int? = null,
    /** True when a live suffix listing was read from a stale saved scan. */
    val isStaleListing: Boolean = false
) {
    val gainPercent: Double get() = pctGain
    val isUnverifiedRandomSuffixGuess: Boolean
        get() = isRandomSuffixRollEstimate &&
            randomSuffixConfidence == RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL
    val hasObservedForeverSuffixPool: Boolean
        get() = isRandomSuffixRollEstimate &&
            randomSuffixConfidence == RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL
    /** True when this offer is a live AH listing for a specific random-suffix variant (exact price, estimated stats). */
    val isLiveListedSuffixVariant: Boolean
        get() = !isRandomSuffixRollEstimate &&
            (!bonusKey.isNullOrBlank() || isEstimatedSuffixStats) &&
            (ahPriceCopper ?: 0L) > 0L
    /** Stable key distinguishing multiple suffix variants of the same base item ID in lists and caches. */
    val offerIdentityKey: String
        get() = if (!bonusKey.isNullOrBlank()) "${item.itemId}_$bonusKey" else "${item.itemId}"
}

data class SimResult(
    val primaryScore: Double,
    val metricUnit: String, // "DPS", "HPS", or "EHP"
    val totalStats: CharacterStats,
    val statCaps: List<StatCapStatus>,
    val dynamicWeights: List<StatWeightEntry>,
    val nextTenUpgrades: List<UpgradeCandidateResult>,
    val whatIfLabel: String? = null,
    val whatIfDelta: Double = 0.0
)

data class DownrankSpellRow(
    val spellName: String,
    val rank: Int,
    val manaCost: Int,
    val castTimeSec: Double,
    val avgOutput: Double,
    val outputPerMana: Double,
    val outputPerSec: Double,
    val isBestEfficiency: Boolean,
    val learnedLevel: Int = 1,
    val whatIfOutputPerMana: Double? = null,
    val isMaxRank: Boolean = false
)

// Proactive Dashboard Intelligence Models

data class StatCapRadarAlert(
    val title: String,
    val detail: String,
    val severity: String, // "HIGH" or "TIP"
    val targetSlot: GearSlot,
    val suggestedItem: CatalogItem?
)

data class GoldToDpsUpgradeAlert(
    val itemName: String,
    val slot: GearSlot,
    val isEnchant: Boolean,
    val itemId: Int,
    val metricDelta: Double,
    val metricUnit: String,
    val priceCopper: Long,
    val goldPerMetric: Double,
    val catalogItem: CatalogItem?
)

data class DungeonTargetRecommendation(
    val instanceName: String,
    val minLevel: Int,
    val maxLevel: Int,
    val upgradeCount: Int,
    val totalMetricGain: Double,
    val metricUnit: String,
    val topBossDrops: List<String>
)

data class CraftVsBuyMargin(
    val itemId: Int,
    val itemName: String,
    val profession: String,
    val confirmedOutputQuantity: Int,
    val finishedUnitBuyoutCopper: Long,
    val batchBuyCostCopper: Long,
    val batchCraftCostCopper: Long,
    val savingsCopper: Long,
    val savingsPct: Double,
    val recommendCraft: Boolean,
    val reagentSummary: String
)

data class FarmRankResult(
    val farmId: String,
    val name: String,
    val zone: String,
    val minLevel: Int,
    val competition: String,
    val liveGoldPerHourCopper: Long,
    val trendVsAvgPct: Double,
    val primaryDropItemId: Int,
    val primaryDropName: String,
    val dropBreakdown: String,
    val dropChancePct: Double? = null,
    val sampleKills: Int? = null,
    val isForeverVerified: Boolean = false
)

data class ProfessionReagentCost(
    val itemId: Int,
    val itemName: String,
    val quantity: Int,
    val unitPriceCopper: Long?,
    val totalPriceCopper: Long?,
    val pctVsAvg: Double?,
    val isDipping: Boolean,
    val isStale: Boolean = false
)

data class ProfessionCostSummary(
    val professionName: String,
    val fromSkill: Int,
    val toSkill: Int,
    val totalCostCopper: Long?,
    val quotedReagentCount: Int,
    val dippingCount: Int,
    val reagents: List<ProfessionReagentCost>,
    val routeNote: String
)

data class ResetTimerInfo(
    val title: String,
    val subtitle: String,
    val remainingMillis: Long
)

data class ProactiveDeckState(
    val maruBriefing: String = "Woof! Import a character or pick one from the Armory so I can sniff out upgrades and AH deals.",
    val statCapAlerts: List<StatCapRadarAlert> = emptyList(),
    val goldToDpsAlerts: List<GoldToDpsUpgradeAlert> = emptyList(),
    val dungeonTargets: List<DungeonTargetRecommendation> = emptyList(),
    val craftVsBuyMargins: List<CraftVsBuyMargin> = emptyList(),
    val topFarmSpotlight: FarmRankResult? = null
)

fun formatGoldCompact(copper: Long): String {
    val abs = kotlin.math.abs(copper)
    val sign = if (copper < 0) "-" else ""
    val g = abs / 10000
    val s = (abs % 10000) / 100
    val c = abs % 100
    return when {
        g >= 100 -> "${sign}${g}g"
        g > 0 && s > 0 -> "${sign}${g}g ${s}s"
        g > 0 -> "${sign}${g}g"
        s > 0 -> "${sign}${s}s ${c}c"
        else -> "${sign}${c}c"
    }
}

fun formatDurationCountdown(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val days = totalSec / 86400
    val hours = (totalSec % 86400) / 3600
    val mins = (totalSec % 3600) / 60
    val secs = totalSec % 60
    return when {
        days > 0 -> "${days}d ${hours}h ${mins}m"
        hours > 0 -> "${hours}h ${mins}m ${secs}s"
        else -> "${mins}m ${secs}s"
    }
}

fun formatRelativeAge(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs == null || epochMs <= 0L) return "unknown age"
    val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days < 14L -> "${days}d ago"
        else -> "${days / 7L}w ago"
    }
}

