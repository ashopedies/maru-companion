package com.example.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A single class/spec stat-weight scale parsed from Poise's `Defaults.lua`.
 */
data class PoiseScaleDefinition(
    val wowClass: WowClass,
    val key: String,
    val name: String,
    val tab: Int? = null,
    val match: String? = null,
    val leveling: Boolean = false,
    val tank: Boolean = false,
    val swing: Double? = null,
    val spell: Boolean = false,
    val note: String = "",
    val weights: Map<String, Double> = emptyMap()
)

/**
 * A talent-based weight adjustment parsed from `ns.talentWeights` in Poise's `Defaults.lua`.
 * Amounts are at full [ranks] and scaled linearly by `min(rank / ranks, 1.0)`.
 */
data class PoiseTalentWeightRule(
    val wowClass: WowClass,
    val talent: String,
    val ranks: Int,
    val addByScaleKey: Map<String, Map<String, Double>>
)

/**
 * School-specific hit talent rule parsed from `SCHOOL_HIT` in Poise's `Scales.lua`.
 */
data class PoiseSchoolHitRule(
    val wowClass: WowClass,
    val scaleKey: String,
    val talent: String,
    val perRank: Double,
    val share: Double
)

/**
 * Verified scaling constants parsed as data from Poise's `Scales.lua`.
 */
data class PoiseScalingRules(
    val levelScaledStats: Set<String> = DEFAULT_LEVEL_SCALED_STATS,
    val meleeUntilLevel: Int = 20,
    val wandLevelingMultiplier: Double = 2.5,
    val spellHitCap60: Double = 17.0,
    val spellHitCapLeveling: Double = 4.0,
    val physicalHitCap60: Double = 8.0,
    val physicalHitCapLeveling: Double = 6.0,
    val dualWieldBeyond: Double = 0.4,
    val tankHealthRef: Double = 6000.0,
    val tankArmorRef: Double = 6000.0,
    val tankHealthMaxMult: Double = 2.0,
    val healthPerStamina: Double = 15.0,
    val schoolHitRules: List<PoiseSchoolHitRule> = DEFAULT_SCHOOL_HIT_RULES
) {
    companion object {
        val DEFAULT_LEVEL_SCALED_STATS: Set<String> = setOf(
            "HIT",
            "CRIT",
            "EXPERTISE",
            "HASTE",
            "WEAPON_SKILL",
            "DEFENSE",
            "DODGE",
            "PARRY",
            "BLOCK"
        )

        val DEFAULT_SCHOOL_HIT_RULES: List<PoiseSchoolHitRule> = listOf(
            PoiseSchoolHitRule(
                wowClass = WowClass.PRIEST,
                scaleKey = "SHADOW",
                talent = "shadow focus",
                perRank = 1.0,
                share = 1.0
            ),
            PoiseSchoolHitRule(
                wowClass = WowClass.MAGE,
                scaleKey = "ARCANE",
                talent = "arcane focus",
                perRank = 1.0,
                share = 0.6
            )
        )
    }
}

/**
 * Locally imported Poise release parsed from an official CurseForge ZIP (`Poise.toc`,
 * `Defaults.lua`, `Scales.lua`). Stored strictly on-device.
 */
data class PoiseWeightPackage(
    val addonVersion: String,
    val interfaceVersion: String = "",
    val author: String = "",
    val defaultsRevision: Int,
    val importedAtMs: Long = 0L,
    val sourceFileName: String = "",
    val tocFileOrder: List<String> = emptyList(),
    val scalesByClass: Map<WowClass, List<PoiseScaleDefinition>> = emptyMap(),
    val talentWeightsByClass: Map<WowClass, List<PoiseTalentWeightRule>> = emptyMap(),
    val scalingRules: PoiseScalingRules = PoiseScalingRules(),
    val contentHash: String = ""
) {
    val totalScaleCount: Int
        get() = scalesByClass.values.sumOf { it.size }

    fun scalesFor(wowClass: WowClass): List<PoiseScaleDefinition> =
        scalesByClass[wowClass].orEmpty()

    fun findScale(wowClass: WowClass, key: String?): PoiseScaleDefinition? {
        if (key.isNullOrBlank()) return null
        return scalesFor(wowClass).firstOrNull { it.key.equals(key.trim(), ignoreCase = true) }
    }
}

/**
 * Per-character preference for using imported Poise weights in Gear and Campfire.
 * When [selectedScaleKey] is null, Maru auto-matches the Poise scale from the character's spec/intent.
 */
data class CharacterPoiseSelection(
    val usePoiseWeights: Boolean = false,
    val selectedScaleKey: String? = null
)

enum class PoiseScaleDiffKind {
    ADDED,
    UPDATED,
    REMOVED
}

data class PoiseStatWeightChange(
    val statKey: String,
    val previous: Double?,
    val incoming: Double?
)

data class PoiseScaleDiff(
    val wowClass: WowClass,
    val scaleKey: String,
    val scaleName: String,
    val changeKind: PoiseScaleDiffKind,
    val weightChanges: List<PoiseStatWeightChange> = emptyList(),
    val talentChanges: List<String> = emptyList()
)

data class PoisePackageDiff(
    val previousVersion: String?,
    val incomingVersion: String,
    val previousDefaultsRevision: Int?,
    val incomingDefaultsRevision: Int,
    val changedScales: List<PoiseScaleDiff>,
    val scalingRulesChanged: Boolean,
    val scalingRuleNotes: List<String> = emptyList()
) {
    val hasChanges: Boolean
        get() = previousVersion == null ||
            previousVersion != incomingVersion ||
            previousDefaultsRevision != incomingDefaultsRevision ||
            changedScales.isNotEmpty() ||
            scalingRulesChanged

    companion object {
        private const val EPSILON = 1e-6

        fun compute(
            previous: PoiseWeightPackage?,
            incoming: PoiseWeightPackage
        ): PoisePackageDiff {
            if (previous == null) {
                return PoisePackageDiff(
                    previousVersion = null,
                    incomingVersion = incoming.addonVersion,
                    previousDefaultsRevision = null,
                    incomingDefaultsRevision = incoming.defaultsRevision,
                    changedScales = emptyList(),
                    scalingRulesChanged = false
                )
            }

            val changedScales = mutableListOf<PoiseScaleDiff>()
            val allClasses = (previous.scalesByClass.keys + incoming.scalesByClass.keys)
                .distinct()
                .sortedBy { it.ordinal }

            for (wowClass in allClasses) {
                val prevByKey = previous.scalesFor(wowClass).associateBy { it.key }
                val nextByKey = incoming.scalesFor(wowClass).associateBy { it.key }
                val allKeys = (prevByKey.keys + nextByKey.keys).distinct()

                val prevTalents = previous.talentWeightsByClass[wowClass].orEmpty()
                val nextTalents = incoming.talentWeightsByClass[wowClass].orEmpty()

                for (scaleKey in allKeys) {
                    val prevScale = prevByKey[scaleKey]
                    val nextScale = nextByKey[scaleKey]
                    val talentDiffs = diffTalentRulesForScale(scaleKey, prevTalents, nextTalents)

                    when {
                        prevScale == null && nextScale != null -> {
                            changedScales += PoiseScaleDiff(
                                wowClass = wowClass,
                                scaleKey = scaleKey,
                                scaleName = nextScale.name,
                                changeKind = PoiseScaleDiffKind.ADDED,
                                weightChanges = nextScale.weights.entries
                                    .sortedBy { it.key }
                                    .map { PoiseStatWeightChange(it.key, null, it.value) },
                                talentChanges = talentDiffs
                            )
                        }
                        prevScale != null && nextScale == null -> {
                            changedScales += PoiseScaleDiff(
                                wowClass = wowClass,
                                scaleKey = scaleKey,
                                scaleName = prevScale.name,
                                changeKind = PoiseScaleDiffKind.REMOVED,
                                weightChanges = prevScale.weights.entries
                                    .sortedBy { it.key }
                                    .map { PoiseStatWeightChange(it.key, it.value, null) },
                                talentChanges = talentDiffs
                            )
                        }
                        prevScale != null && nextScale != null -> {
                            val statKeys = (prevScale.weights.keys + nextScale.weights.keys).sorted()
                            val weightDiffs = statKeys.mapNotNull { stat ->
                                val oldVal = prevScale.weights[stat]
                                val newVal = nextScale.weights[stat]
                                val changed = when {
                                    oldVal == null && newVal == null -> false
                                    oldVal == null || newVal == null -> true
                                    else -> abs(oldVal - newVal) > EPSILON
                                }
                                if (changed) PoiseStatWeightChange(stat, oldVal, newVal) else null
                            }
                            val metaChanged = prevScale.tank != nextScale.tank ||
                                prevScale.spell != nextScale.spell ||
                                prevScale.swing != nextScale.swing
                            if (weightDiffs.isNotEmpty() || talentDiffs.isNotEmpty() || metaChanged) {
                                changedScales += PoiseScaleDiff(
                                    wowClass = wowClass,
                                    scaleKey = scaleKey,
                                    scaleName = nextScale.name,
                                    changeKind = PoiseScaleDiffKind.UPDATED,
                                    weightChanges = weightDiffs,
                                    talentChanges = talentDiffs
                                )
                            }
                        }
                    }
                }
            }

            val scalingNotes = diffScalingRules(previous.scalingRules, incoming.scalingRules)

            return PoisePackageDiff(
                previousVersion = previous.addonVersion,
                incomingVersion = incoming.addonVersion,
                previousDefaultsRevision = previous.defaultsRevision,
                incomingDefaultsRevision = incoming.defaultsRevision,
                changedScales = changedScales,
                scalingRulesChanged = scalingNotes.isNotEmpty(),
                scalingRuleNotes = scalingNotes
            )
        }

        private fun diffTalentRulesForScale(
            scaleKey: String,
            previous: List<PoiseTalentWeightRule>,
            incoming: List<PoiseTalentWeightRule>
        ): List<String> {
            fun flatten(rules: List<PoiseTalentWeightRule>): Map<String, Double> {
                val out = linkedMapOf<String, Double>()
                rules.forEach { rule ->
                    val scaleAdd = rule.addByScaleKey[scaleKey] ?: return@forEach
                    scaleAdd.forEach { (stat, amount) ->
                        out["${rule.talent}:${rule.ranks}:$stat"] = amount
                    }
                }
                return out
            }
            val oldMap = flatten(previous)
            val newMap = flatten(incoming)
            val keys = (oldMap.keys + newMap.keys).sorted()
            return keys.mapNotNull { k ->
                val a = oldMap[k]
                val b = newMap[k]
                val changed = when {
                    a == null && b == null -> false
                    a == null || b == null -> true
                    else -> abs(a - b) > EPSILON
                }
                if (!changed) return@mapNotNull null
                val parts = k.split(":")
                val talentName = parts.getOrNull(0)?.replaceFirstChar { it.titlecase(Locale.US) }.orEmpty()
                val statName = PoiseWeightsResolver.statDisplayLabel(parts.getOrNull(2).orEmpty())
                when {
                    a == null -> "+$talentName ($statName +${formatWeight(b!!)})"
                    b == null -> "-$talentName ($statName)"
                    else -> "$talentName ($statName ${formatWeight(a)} → ${formatWeight(b)})"
                }
            }
        }

        private fun diffScalingRules(
            prev: PoiseScalingRules,
            next: PoiseScalingRules
        ): List<String> = buildList {
            if (prev.levelScaledStats != next.levelScaledStats) {
                add("Level-scaled stats updated")
            }
            if (abs(prev.spellHitCap60 - next.spellHitCap60) > EPSILON ||
                abs(prev.spellHitCapLeveling - next.spellHitCapLeveling) > EPSILON
            ) {
                add("Spell hit cap ${formatWeight(prev.spellHitCapLeveling)}%/${formatWeight(prev.spellHitCap60)}% → ${formatWeight(next.spellHitCapLeveling)}%/${formatWeight(next.spellHitCap60)}%")
            }
            if (abs(prev.physicalHitCap60 - next.physicalHitCap60) > EPSILON ||
                abs(prev.physicalHitCapLeveling - next.physicalHitCapLeveling) > EPSILON
            ) {
                add("Weapon hit cap ${formatWeight(prev.physicalHitCapLeveling)}%/${formatWeight(prev.physicalHitCap60)}% → ${formatWeight(next.physicalHitCapLeveling)}%/${formatWeight(next.physicalHitCap60)}%")
            }
            if (prev.meleeUntilLevel != next.meleeUntilLevel ||
                abs(prev.wandLevelingMultiplier - next.wandLevelingMultiplier) > EPSILON
            ) {
                add("Caster weapon level scaling updated")
            }
            if (abs(prev.healthPerStamina - next.healthPerStamina) > EPSILON ||
                abs(prev.tankHealthRef - next.tankHealthRef) > EPSILON ||
                abs(prev.tankArmorRef - next.tankArmorRef) > EPSILON
            ) {
                add("Tank survival reference constants updated")
            }
            if (prev.schoolHitRules != next.schoolHitRules) {
                add("School hit talent rules updated")
            }
        }

        fun formatWeight(value: Double): String {
            val rounded = kotlin.math.round(value * 100.0) / 100.0
            return if (abs(rounded - rounded.toLong()) < 1e-4) {
                rounded.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
            }
        }
    }
}

enum class PoiseHitKind {
    SPELL,
    RANGED,
    MELEE
}

/**
 * Resolved Poise scoring metadata attached to [GearScore] when Poise weights are active.
 * Ensures every Poise adjustment (talents, level scaling, hit cap, weapon weights) is applied once.
 */
data class PoiseAppliedScoringContext(
    val addonVersion: String,
    val defaultsRevision: Int,
    val scaleKey: String,
    val scaleName: String,
    val isSpellScale: Boolean,
    val isTankScale: Boolean,
    val offhandDpsWeight: Double,
    val rangedDpsWeight: Double,
    val hitKind: PoiseHitKind,
    val schoolHitBonusPct: Double,
    val schoolHitShare: Double,
    val dualWielding: Boolean,
    val dualWieldBeyond: Double,
    val dualWieldCap: Double,
    val appliedTalentNotes: List<String>,
    val untrackedPoiseWeights: List<Pair<String, Double>>,
    val tankScalingNote: String? = null
) {
    /**
     * Exact Poise `Scales:HitWorth(base, value)` from `Scales.lua`.
     */
    fun hitWorth(base: Double, value: Double, hitCap: Double): Double {
        val beyond = if (hitKind == PoiseHitKind.MELEE && dualWielding) dualWieldBeyond else 0.0
        val most = if (hitKind == PoiseHitKind.MELEE && dualWielding) dualWieldCap else hitCap
        fun lands(hit: Double): Double {
            val capped = min(hit, hitCap).coerceAtLeast(0.0)
            val extra = max(min(hit, most) - hitCap, 0.0)
            return capped + beyond * extra
        }
        val baseWorth = lands(base + value) - lands(base)
        return if (schoolHitBonusPct > 0.0 && schoolHitShare > 0.0) {
            (1.0 - schoolHitShare) * baseWorth +
                schoolHitShare * (lands(base + schoolHitBonusPct + value) - lands(base + schoolHitBonusPct))
        } else {
            baseWorth
        }
    }
}

/**
 * Pure-domain resolver translating a [PoiseWeightPackage] + [CharacterPoiseSelection]
 * into a [GearScoringProfile] + [PoiseAppliedScoringContext] following `Defaults.lua` and `Scales.lua`.
 */
object PoiseWeightsResolver {
    private val KNOWN_MARU_MAPPED_STATS = setOf(
        "STRENGTH",
        "AGILITY",
        "STAMINA",
        "INTELLECT",
        "SPIRIT",
        "ATTACK_POWER",
        "SPELL_DAMAGE",
        "HEALING",
        "HIT",
        "CRIT",
        "HASTE",
        "MP5",
        "ARMOR",
        "DEFENSE",
        "DODGE",
        "PARRY",
        "BLOCK",
        "BLOCK_VALUE",
        "MELEE_DPS",
        "OFFHAND_DPS",
        "RANGED_DPS",
        "MELEE_HIT",
        "RANGED_HIT"
    )

    // Known spell IDs & German aliases for Poise talent names so Armory talent IDs and localized names match.
    private val TALENT_ID_MAP: Map<String, IntArray> = mapOf(
        "mental dexterity" to intArrayOf(GearScore.TALENT_MENTAL_DEXTERITY),
        "mental quickness" to intArrayOf(GearScore.TALENT_MENTAL_QUICKNESS),
        "spiritual guidance" to intArrayOf(GearScore.TALENT_SPIRITUAL_GUIDANCE),
        "careful aim" to intArrayOf(GearScore.TALENT_CAREFUL_AIM),
        "champion of the light" to intArrayOf(GearScore.TALENT_CHAMPION_OF_THE_LIGHT),
        "living spirit" to intArrayOf(GearScore.TALENT_LIVING_SPIRIT),
        "arcane mind" to intArrayOf(11232, 12500, 12501, 12502, 12503),
        "mental strength" to intArrayOf(18551, 18552, 18553, 18554, 18555),
        "shadow focus" to intArrayOf(15260, 15327, 15328, 15329, 15330),
        "arcane focus" to intArrayOf(11222, 12839, 12840, 12841, 12842),
        "holy power" to intArrayOf(5923, 5924, 5925, 5926, 25829)
    )

    private val TALENT_ALIAS_MAP: Map<String, List<String>> = mapOf(
        "mental dexterity" to listOf("Geistige Gewandtheit"),
        "mental quickness" to listOf("Geistige Schnelligkeit"),
        "spiritual guidance" to listOf("Geistige Führung"),
        "mental strength" to listOf("Mentale Stärke"),
        "shadow focus" to listOf("Schattenfokus"),
        "arcane mind" to listOf("Arkaner Geist"),
        "arcane focus" to listOf("Arkaner Fokus"),
        "careful aim" to listOf("Sorgfältiges Zielen"),
        "living spirit" to listOf("Lebendiger Geist")
    )

    fun statDisplayLabel(statKey: String): String = when (statKey.uppercase(Locale.ROOT)) {
        "STRENGTH" -> "Strength"
        "AGILITY" -> "Agility"
        "STAMINA" -> "Stamina"
        "INTELLECT" -> "Intellect"
        "SPIRIT" -> "Spirit"
        "ATTACK_POWER" -> "Attack power"
        "RANGED_AP" -> "Ranged AP"
        "FERAL_AP" -> "Feral AP"
        "SPELL_DAMAGE" -> "Spell damage"
        "HEALING" -> "Healing"
        "ARCANE_DAMAGE" -> "Arcane damage"
        "FIRE_DAMAGE" -> "Fire damage"
        "FROST_DAMAGE" -> "Frost damage"
        "HOLY_DAMAGE" -> "Holy damage"
        "NATURE_DAMAGE" -> "Nature damage"
        "SHADOW_DAMAGE" -> "Shadow damage"
        "HIT" -> "Hit %"
        "CRIT" -> "Crit %"
        "EXPERTISE" -> "Expertise %"
        "WEAPON_SKILL" -> "Weapon skill"
        "HASTE" -> "Haste %"
        "MP5" -> "MP5"
        "HP5" -> "HP5"
        "ARMOR" -> "Armor"
        "DEFENSE" -> "Defense"
        "DODGE" -> "Dodge %"
        "PARRY" -> "Parry %"
        "BLOCK" -> "Block %"
        "BLOCK_VALUE" -> "Block value"
        "SPELL_PIERCE" -> "Spell pierce"
        "SPELL_PEN" -> "Spell pen"
        "MELEE_DPS" -> "Main-hand DPS"
        "OFFHAND_DPS" -> "Off-hand DPS"
        "RANGED_DPS" -> "Ranged/Wand DPS"
        "MELEE_HIT" -> "Main-hand hit damage"
        "RANGED_HIT" -> "Ranged hit damage"
        "MELEE_SPEED" -> "Main-hand speed"
        "OFFHAND_SPEED" -> "Off-hand speed"
        "RANGED_SPEED" -> "Ranged speed"
        else -> statKey.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.titlecase(Locale.US) }
    }

    fun resolveScaleForCharacter(
        pkg: PoiseWeightPackage,
        hero: ForeverCharacter,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        selection: CharacterPoiseSelection? = null
    ): PoiseScaleDefinition? {
        val classScales = pkg.scalesFor(hero.wowClass)
        if (classScales.isEmpty()) return null

        // 1. Explicit scale chosen by the user for this character
        selection?.selectedScaleKey?.let { key ->
            classScales.firstOrNull { it.key.equals(key, ignoreCase = true) }?.let { return it }
        }

        // 2. Respect explicit Play Intent override when set (e.g., Healing / Solo damage / Tank)
        val canonicalSpec = ItemDisplayResolver.canonicalSpecName(hero.spec).lowercase(Locale.ROOT)
        when (intent) {
            CharacterPlayIntent.HEALING -> {
                classScales.firstOrNull { (it.weights["HEALING"] ?: 0.0) >= 0.99 }?.let { return it }
            }
            CharacterPlayIntent.TANK -> {
                classScales.firstOrNull { it.tank || it.key.contains("BEAR", ignoreCase = true) || it.key.contains("PROTECTION", ignoreCase = true) }
                    ?.let { return it }
            }
            CharacterPlayIntent.SOLO_DAMAGE -> {
                val matchedSpec = matchBySpecName(classScales, canonicalSpec)
                    ?.takeIf { (it.weights["HEALING"] ?: 0.0) < 0.99 && !it.tank }
                if (matchedSpec != null) return matchedSpec
                classScales.firstOrNull { it.leveling && (it.weights["HEALING"] ?: 0.0) < 0.99 && !it.tank }
                    ?.let { return it }
                classScales.firstOrNull { (it.weights["HEALING"] ?: 0.0) < 0.99 && !it.tank }
                    ?.let { return it }
            }
            CharacterPlayIntent.AUTO -> Unit
        }

        // 3. Match by character spec name against Poise's `match`, `name`, or `key`
        matchBySpecName(classScales, canonicalSpec)?.let { return it }

        // 4. Fallback to Poise's `leveling = true` default, then first class scale
        return classScales.firstOrNull { it.leveling } ?: classScales.firstOrNull()
    }

    private fun matchBySpecName(
        scales: List<PoiseScaleDefinition>,
        canonicalSpecLower: String
    ): PoiseScaleDefinition? {
        if (canonicalSpecLower.isBlank() || canonicalSpecLower == "unknown") return null
        scales.firstOrNull { scale ->
            !scale.match.isNullOrBlank() && canonicalSpecLower.contains(scale.match.lowercase(Locale.ROOT))
        }?.let { return it }
        scales.firstOrNull { scale ->
            canonicalSpecLower.contains(scale.name.lowercase(Locale.ROOT)) ||
                canonicalSpecLower.contains(scale.key.lowercase(Locale.ROOT).replace('_', ' '))
        }?.let { return it }
        return null
    }

    fun inferRole(scale: PoiseScaleDefinition): GearScoreRole = when {
        scale.tank || scale.key.contains("BEAR", ignoreCase = true) || scale.key.contains("PROTECTION", ignoreCase = true) ->
            GearScoreRole.TANK
        (scale.weights["HEALING"] ?: 0.0) >= 0.99 -> GearScoreRole.HEALER
        scale.spell || (scale.weights["SPELL_DAMAGE"] ?: 0.0) >= 0.99 -> GearScoreRole.CASTER
        else -> GearScoreRole.PHYSICAL
    }

    private fun normalizeTalentKey(name: String): String =
        name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9äöüß]+"), " ").trim()

    private fun lookupTalentRank(
        talentLower: String,
        maxRanks: Int,
        ranksById: Map<Int, Int>,
        normalizedNames: Map<String, Int>,
        talentsAvailable: Boolean
    ): Int {
        if (!talentsAvailable) return 0
        val normTarget = normalizeTalentKey(talentLower)
        normalizedNames[normTarget]?.takeIf { it > 0 }?.let { return it.coerceIn(0, maxRanks) }
        TALENT_ALIAS_MAP[normTarget].orEmpty().forEach { alias ->
            normalizedNames[normalizeTalentKey(alias)]?.takeIf { it > 0 }?.let { return it.coerceIn(0, maxRanks) }
        }
        TALENT_ID_MAP[normTarget]?.forEach { id ->
            ranksById[id]?.takeIf { it > 0 }?.let { return it.coerceIn(0, maxRanks) }
        }
        return 0
    }

    private fun armorConstant(level: Int): Double =
        if (level < 60) (400.0 + 85.0 * level) else 5882.5

    private fun armorWorth(health: Double, armor: Double, level: Int, healthPerStamina: Double): Double =
        health / (healthPerStamina * (armor + armorConstant(level)))

    internal data class BuiltPoiseScoreConfig(
        val profile: GearScoringProfile,
        val hitCap: Double,
        val context: PoiseAppliedScoringContext
    )

    internal fun buildScoringConfig(
        pkg: PoiseWeightPackage,
        scale: PoiseScaleDefinition,
        hero: ForeverCharacter,
        ranksById: Map<Int, Int>,
        talentNames: Map<String, Int>,
        talentsAvailable: Boolean,
        hasWandEquipped: Boolean,
        dualWielding: Boolean,
        reportedMaxHealth: Double? = null,
        reportedArmor: Double? = null
    ): BuiltPoiseScoreConfig {
        val level = hero.level.coerceIn(1, 60)
        val rules = pkg.scalingRules
        val normalizedNames = if (talentNames.isNotEmpty()) {
            talentNames.entries.associate { (k, v) -> normalizeTalentKey(k) to v }
        } else {
            emptyMap()
        }
        val effectiveTalentsAvailable = talentsAvailable || normalizedNames.isNotEmpty()

        // 1. Base weights from Defaults.lua + Poise talentWeights applied ONCE (before level scaling, matching Scales.lua Merge())
        val merged = LinkedHashMap<String, Double>(scale.weights)
        val appliedTalentNotes = mutableListOf<String>()
        pkg.talentWeightsByClass[hero.wowClass].orEmpty().forEach { rule ->
            val addForScale = rule.addByScaleKey[scale.key] ?: return@forEach
            val rank = lookupTalentRank(
                talentLower = rule.talent,
                maxRanks = rule.ranks,
                ranksById = ranksById,
                normalizedNames = normalizedNames,
                talentsAvailable = effectiveTalentsAvailable
            )
            if (rank > 0) {
                val share = min(rank.toDouble() / rule.ranks.coerceAtLeast(1).toDouble(), 1.0)
                addForScale.forEach { (stat, amount) ->
                    merged[stat] = (merged[stat] ?: 0.0) + amount * share
                }
                val title = rule.talent.split(' ')
                    .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.US) } }
                appliedTalentNotes += "$title $rank/${rule.ranks}"
            }
        }

        // 2. Poise Scales.lua Shares(scale): level scaling + caster weapon shares + tank survival shares (applied ONCE)
        val rawLevelShare = level.toDouble() / 60.0
        val levelShare = if (scale.spell) rawLevelShare * rawLevelShare else rawLevelShare
        val shares = LinkedHashMap<String, Double>()
        rules.levelScaledStats.forEach { stat ->
            shares[stat] = levelShare
        }

        if (scale.spell) {
            val denom = (rules.meleeUntilLevel - 1).coerceAtLeast(1).toDouble()
            var meleeShare = max(0.0, (rules.meleeUntilLevel - level).toDouble() / denom)
            if (meleeShare > 0.0 && hasWandEquipped) {
                meleeShare = 0.0
            }
            val wandDenom = (60 - rules.meleeUntilLevel).coerceAtLeast(1).toDouble()
            val levelling = ((60 - level).toDouble() / wandDenom).coerceIn(0.0, 1.0)
            val wandShare = 1.0 + (rules.wandLevelingMultiplier - 1.0) * levelling
            shares["MELEE_DPS"] = meleeShare
            shares["RANGED_DPS"] = wandShare
        }

        var tankScalingNote: String? = null
        if (scale.tank) {
            val hp = reportedMaxHealth?.takeIf { it > 0.0 }
            val armor = reportedArmor?.takeIf { it > 0.0 }
            if (hp != null) {
                val survival = min(hp / rules.tankHealthRef, rules.tankHealthMaxMult)
                shares["DODGE"] = survival
                shares["PARRY"] = survival
                shares["BLOCK"] = survival
                shares["DEFENSE"] = survival
                if (armor != null) {
                    val baseArmorWorth = armorWorth(rules.tankHealthRef, rules.tankArmorRef, 60, rules.healthPerStamina)
                    if (baseArmorWorth > 0.0) {
                        shares["ARMOR"] = armorWorth(hp, armor, level, rules.healthPerStamina) / baseArmorWorth
                    }
                }
            } else {
                tankScalingNote = "Tank survival stats use level-scaled Poise defaults until character health/armor is synced."
            }
        }

        val scaled = LinkedHashMap<String, Double>()
        merged.forEach { (stat, weight) ->
            scaled[stat] = weight * (shares[stat] ?: 1.0)
        }

        // 3. Poise Scales.lua HitKind, HitCap, and SCHOOL_HIT
        val hitKind = when {
            scale.spell -> PoiseHitKind.SPELL
            (scale.weights["RANGED_HIT"] ?: 0.0) > 0.0 -> PoiseHitKind.RANGED
            else -> PoiseHitKind.MELEE
        }
        val hitCap = when (hitKind) {
            PoiseHitKind.SPELL -> if (level >= 60) rules.spellHitCap60 else rules.spellHitCapLeveling
            PoiseHitKind.RANGED, PoiseHitKind.MELEE ->
                if (level >= 60) rules.physicalHitCap60 else rules.physicalHitCapLeveling
        }

        val schoolRule = rules.schoolHitRules.firstOrNull {
            it.wowClass == hero.wowClass && it.scaleKey.equals(scale.key, ignoreCase = true)
        }
        val schoolRank = if (schoolRule != null) {
            lookupTalentRank(
                talentLower = schoolRule.talent,
                maxRanks = 5,
                ranksById = ranksById,
                normalizedNames = normalizedNames,
                talentsAvailable = effectiveTalentsAvailable
            )
        } else 0
        val schoolHitBonus = if (schoolRule != null && schoolRank > 0) {
            val title = schoolRule.talent.split(' ')
                .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.US) } }
            appliedTalentNotes += "$title $schoolRank/5 (+${PoisePackageDiff.formatWeight(schoolRank * schoolRule.perRank)}% school hit)"
            schoolRank * schoolRule.perRank
        } else 0.0
        val schoolHitShare = if (schoolHitBonus > 0.0 && schoolRule != null) schoolRule.share else 0.0

        // 4. Map supported Poise stats into Maru's CharacterStats + explicit weapon weights
        val effectiveApWeight = if (hitKind == PoiseHitKind.RANGED) {
            max(scaled["ATTACK_POWER"] ?: 0.0, scaled["RANGED_AP"] ?: 0.0)
        } else {
            scaled["ATTACK_POWER"] ?: 0.0
        }

        val baseWeights = CharacterStats(
            strength = scaled["STRENGTH"] ?: 0.0,
            agility = scaled["AGILITY"] ?: 0.0,
            stamina = scaled["STAMINA"] ?: 0.0,
            intellect = scaled["INTELLECT"] ?: 0.0,
            spirit = scaled["SPIRIT"] ?: 0.0,
            attackPower = effectiveApWeight,
            spellPower = scaled["SPELL_DAMAGE"] ?: 0.0,
            healingPower = scaled["HEALING"] ?: 0.0,
            hitPct = scaled["HIT"] ?: 0.0,
            critPct = scaled["CRIT"] ?: 0.0,
            hastePct = scaled["HASTE"] ?: 0.0,
            mp5 = scaled["MP5"] ?: 0.0,
            armor = scaled["ARMOR"] ?: 0.0,
            weaponDps = scaled["MELEE_DPS"] ?: 0.0,
            defense = scaled["DEFENSE"] ?: 0.0,
            dodgePct = scaled["DODGE"] ?: 0.0,
            parryPct = scaled["PARRY"] ?: 0.0,
            blockPct = scaled["BLOCK"] ?: 0.0,
            blockValue = scaled["BLOCK_VALUE"] ?: 0.0
        )

        val offhandDpsWeight = scaled["OFFHAND_DPS"] ?: 0.0
        val rangedDpsWeight = scaled["RANGED_DPS"] ?: 0.0
        val wandDpsWeight = if (scale.spell) rangedDpsWeight else 0.0
        val slowMainHandFactor = scaled["MELEE_HIT"] ?: 0.0
        val slowRangedFactor = scaled["RANGED_HIT"] ?: 0.0

        val untracked = scaled.entries
            .filter { (key, value) ->
                key !in KNOWN_MARU_MAPPED_STATS &&
                    !(key == "RANGED_AP" && hitKind == PoiseHitKind.RANGED) &&
                    abs(value) > 1e-6
            }
            .sortedByDescending { abs(it.value) }
            .map { (key, value) -> statDisplayLabel(key) to value }

        val role = inferRole(scale)
        val assumptions = buildString {
            append("Poise weights v${pkg.addonVersion} (rev ${pkg.defaultsRevision}) · ${hero.wowClass.displayName} ${scale.name}.")
            if (level < 60) {
                append(" Level-scaled for Lv $level (${if (scale.spell) "squared caster curve" else "linear weapon curve"}).")
            }
            if (untracked.isNotEmpty()) {
                append(" Stats not tracked on Maru items (${untracked.joinToString(", ") { it.first }}) are excluded from item deltas.")
            }
            if (!tankScalingNote.isNullOrBlank()) {
                append(" ")
                append(tankScalingNote)
            }
        }

        val profile = GearScoringProfile(
            id = "poise_${hero.wowClass.name.lowercase(Locale.ROOT)}_${scale.key.lowercase(Locale.ROOT)}",
            version = pkg.defaultsRevision,
            displayName = "Poise · ${scale.name}",
            role = role,
            baseWeights = baseWeights,
            wandDpsWeight = wandDpsWeight,
            slowMainHandFactor = slowMainHandFactor,
            slowRangedFactor = slowRangedFactor,
            assumptionsNote = assumptions
        )

        val context = PoiseAppliedScoringContext(
            addonVersion = pkg.addonVersion,
            defaultsRevision = pkg.defaultsRevision,
            scaleKey = scale.key,
            scaleName = scale.name,
            isSpellScale = scale.spell,
            isTankScale = scale.tank,
            offhandDpsWeight = offhandDpsWeight,
            rangedDpsWeight = rangedDpsWeight,
            hitKind = hitKind,
            schoolHitBonusPct = schoolHitBonus,
            schoolHitShare = schoolHitShare,
            dualWielding = dualWielding,
            dualWieldBeyond = rules.dualWieldBeyond,
            dualWieldCap = if (level >= 60) 27.0 else 24.0,
            appliedTalentNotes = appliedTalentNotes,
            untrackedPoiseWeights = untracked,
            tankScalingNote = tankScalingNote
        )

        return BuiltPoiseScoreConfig(
            profile = profile,
            hitCap = hitCap,
            context = context
        )
    }
}
