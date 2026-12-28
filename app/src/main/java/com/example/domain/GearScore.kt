package com.example.domain

import java.util.Locale

data class GearSwapExplanation(
    val profileName: String,
    val assumptionsNote: String,
    val totalDeltaPoints: Double,
    val statBreakdown: List<Pair<String, Double>>,
    val ignoredWandDpsDelta: Double? = null,
    val summaryLine: String,
    val equippedScore: Double = 0.0,
    val candidateScore: Double = totalDeltaPoints,
    val gainPercent: Double = GearScore.computeGainPercent(equippedScore, candidateScore)
)

enum class CharacterPlayIntent(val label: String) {
    AUTO("Auto (from spec)"),
    SOLO_DAMAGE("Solo damage"),
    HEALING("Healing"),
    TANK("Tank")
}

enum class GearScoreRole {
    PHYSICAL,
    CASTER,
    HEALER,
    TANK;

    fun displayLabel(wowClass: WowClass): String = when (this) {
        PHYSICAL -> "Physical"
        CASTER -> if (wowClass in setOf(WowClass.MAGE, WowClass.WARLOCK)) "Spell damage" else "Solo damage"
        HEALER -> "Healing"
        TANK -> "Tank"
    }
}

/**
 * Declarative, versioned per-class/role gear scoring profile.
 * Adding a new class or spec requires only adding a profile entry here;
 * market lookup, equippability, slot comparison, and ranking remain shared.
 */
data class GearScoringProfile(
    val id: String,
    val version: Int = SCORING_VERSION,
    val displayName: String,
    val role: GearScoreRole,
    val baseWeights: CharacterStats,
    val wandDpsWeight: Double = 0.0,
    val slowMainHandFactor: Double = 0.0,
    val slowRangedFactor: Double = 0.0,
    val assumptionsNote: String
) {
    companion object {
        const val SCORING_VERSION = 2
    }
}

object GearScoringProfiles {
    private val defaultPhysical = CharacterStats(
        strength = 1.0, agility = 0.60, stamina = 0.15, attackPower = 0.50,
        hitPct = 13.0, critPct = 12.0, hastePct = 4.0, weaponDps = 4.6, armor = 0.01
    )

    private val defaultHealer = CharacterStats(
        intellect = 1.0, spirit = 0.65, healingPower = 1.0,
        spellPower = 0.25, mp5 = 2.0, critPct = 6.0, hastePct = 5.0, stamina = 0.1
    )

    private val defaultCaster = CharacterStats(
        spellPower = 1.0, intellect = 0.65, spirit = 0.25,
        stamina = 0.15, mp5 = 0.6, critPct = 9.0, hastePct = 8.0, hitPct = 13.0
    )

    private fun effectiveSpec(hero: ForeverCharacter): String {
        val canonical = ItemDisplayResolver.canonicalSpecName(hero.spec)
        return if (ClassEquipmentRules.isKnownSpecForClass(hero.wowClass, canonical)) {
            canonical
        } else {
            ClassEquipmentRules.defaultLevelingSpec(hero.wowClass)
        }
    }

    internal fun levelingTier(level: Int, leveling: Boolean): String = when {
        !leveling || level >= 60 -> "endgame"
        level <= 39 -> "early"
        level <= 54 -> "mid"
        else -> "pre60"
    }

    private fun applyProgressiveLevelingScale(
        hero: ForeverCharacter,
        profile: GearScoringProfile,
        leveling: Boolean
    ): GearScoringProfile {
        if (!leveling || hero.level >= 60) return profile
        if (hero.wowClass == WowClass.SHAMAN || hero.wowClass == WowClass.PRIEST) return profile
        val m = when (levelingTier(hero.level, leveling)) {
            "early" -> doubleArrayOf(0.60, 0.80, 1.45, 1.25, 1.15, 0.65, 1.08)
            "mid" -> doubleArrayOf(0.82, 0.92, 1.18, 1.10, 1.05, 0.85, 1.03)
            else -> doubleArrayOf(0.96, 0.98, 1.05, 1.00, 1.00, 0.96, 1.00)
        }
        val w = profile.baseWeights
        return profile.copy(
            baseWeights = w.copy(
                hitPct = w.hitPct * m[0],
                critPct = w.critPct * m[1],
                stamina = w.stamina * m[2],
                spirit = w.spirit * m[3],
                mp5 = w.mp5 * m[4],
                defense = w.defense * m[5],
                weaponDps = w.weaponDps * m[6]
            )
        )
    }

    fun resolve(
        hero: ForeverCharacter,
        role: GearScoreRole,
        leveling: Boolean = hero.level < 60
    ): GearScoringProfile {
        val spec = effectiveSpec(hero)
        val rawProfile = when (hero.wowClass) {
            // Preserved calibrated Shaman baseline (Elemental, Enhancement, Restoration)
            WowClass.SHAMAN -> when (role) {
                GearScoreRole.HEALER -> GearScoringProfile(
                    id = "shaman_restoration",
                    displayName = "Shaman · Healing",
                    role = GearScoreRole.HEALER,
                    baseWeights = if (leveling) defaultHealer.copy(stamina = 0.25, mp5 = 2.2) else defaultHealer,
                    assumptionsNote = "Shaman Restoration: Healing, Int, Spirit & MP5 in points (not HPS)."
                )
                GearScoreRole.CASTER -> GearScoringProfile(
                    id = "shaman_elemental",
                    displayName = "Shaman · Elemental",
                    role = GearScoreRole.CASTER,
                    baseWeights = if (leveling) defaultCaster.copy(spirit = 0.40, mp5 = 0.85, stamina = 0.25) else defaultCaster,
                    assumptionsNote = "Shaman Elemental: Spell Power, Crit, Haste & Hit in points (not DPS)."
                )
                else -> GearScoringProfile(
                    id = "shaman_enhancement",
                    displayName = "Enhancement · Melee + Shocks",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        intellect = 0.35,
                        spirit = if (leveling) 0.20 else 0.10,
                        spellPower = 0.35,
                        mp5 = if (leveling) 0.45 else 0.30,
                        stamina = if (leveling) 0.30 else 0.15
                    ),
                    slowMainHandFactor = 0.55,
                    assumptionsNote = "Melee swings + shocks + hybrid Int/SP; slow main-hand hit bonus; talent-scaled when Armory ranks are present."
                )
            }

            // Preserved calibrated Priest baseline (Discipline, Holy, Shadow)
            WowClass.PRIEST -> when (role) {
                GearScoreRole.HEALER -> GearScoringProfile(
                    id = "priest_healing",
                    displayName = "Priest · Healing & Sustain",
                    role = GearScoreRole.HEALER,
                    baseWeights = if (leveling) defaultHealer.copy(stamina = 0.25, mp5 = 2.2) else defaultHealer,
                    wandDpsWeight = 0.0,
                    assumptionsNote = "Values Healing Power, Int, Spirit (with Spiritual Guidance when known), and MP5 in points (not HPS)."
                )
                else -> {
                    val isShadow = ItemDisplayResolver.canonicalSpecName(hero.spec).equals("Shadow", ignoreCase = true)
                    GearScoringProfile(
                        id = if (leveling) "priest_solo_leveling" else if (isShadow) "priest_shadow" else "priest_solo_damage",
                        displayName = when {
                            leveling -> "Priest · Solo Leveling (Wand + Spell)"
                            isShadow -> "Priest · Shadow"
                            else -> "Priest · Solo Damage"
                        },
                        role = GearScoreRole.CASTER,
                        baseWeights = if (leveling) {
                            defaultCaster.copy(spirit = 0.45, mp5 = 0.80)
                        } else {
                            defaultCaster
                        },
                        wandDpsWeight = if (leveling) 2.8 else 0.35,
                        assumptionsNote = if (leveling) {
                            "Solo leveling: values Wand DPS alongside Spell Power, Int, and Spirit regen in points (not DPS)."
                        } else {
                            "Spell damage profile in points (not DPS); minor wand weight."
                        }
                    )
                }
            }

            // Warrior: Arms (2H physical), Fury (DW physical), Protection (Tank mitigation + threat)
            WowClass.WARRIOR -> when {
                role == GearScoreRole.TANK -> GearScoringProfile(
                    id = "warrior_protection",
                    displayName = "Warrior · Protection Tank",
                    role = GearScoreRole.TANK,
                    baseWeights = defaultPhysical.copy(
                        stamina = if (leveling) 2.40 else 2.20,
                        armor = 0.12,
                        strength = 1.00,
                        agility = 0.95,
                        attackPower = 0.40,
                        hitPct = 14.0,
                        critPct = 9.0,
                        weaponDps = if (leveling) 3.0 else 2.6,
                        defense = 1.60,
                        dodgePct = 10.5,
                        parryPct = 10.5,
                        blockPct = 4.5,
                        blockValue = 0.55
                    ),
                    assumptionsNote = "Tank survivability (Stamina, Armor, Defense, Dodge, Parry, Block) paired with threat (Hit, Strength, Weapon DPS)."
                )
                spec.equals("Fury", ignoreCase = true) -> GearScoringProfile(
                    id = "warrior_fury",
                    displayName = "Warrior · Fury",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        strength = 1.15,
                        agility = 0.70,
                        attackPower = 0.55,
                        hitPct = 15.0,
                        critPct = 13.5,
                        hastePct = 5.0,
                        weaponDps = if (leveling) 5.2 else 4.9,
                        stamina = if (leveling) 0.50 else 0.15,
                        armor = 0.015
                    ),
                    slowMainHandFactor = 0.35,
                    assumptionsNote = "Dual-wield physical weights emphasizing Hit, Crit, Strength, AP, and main-hand DPS."
                )
                else -> GearScoringProfile(
                    id = "warrior_arms",
                    displayName = "Warrior · Arms",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        strength = 1.20,
                        agility = 0.65,
                        attackPower = 0.55,
                        hitPct = 13.0,
                        critPct = 13.0,
                        hastePct = 3.5,
                        weaponDps = if (leveling) 5.6 else 5.2,
                        stamina = if (leveling) 0.60 else 0.18,
                        armor = 0.015
                    ),
                    slowMainHandFactor = 0.70,
                    assumptionsNote = "Two-handed physical weights prioritizing slow top-end Weapon DPS, Strength, Crit, Hit, and leveling Stamina."
                )
            }

            // Paladin: Holy (Healer), Protection (Tank/spell-threat), Retribution (2H physical/hybrid)
            WowClass.PALADIN -> when (role) {
                GearScoreRole.HEALER -> GearScoringProfile(
                    id = "paladin_holy",
                    displayName = "Paladin · Holy",
                    role = GearScoreRole.HEALER,
                    baseWeights = defaultHealer.copy(
                        healingPower = 1.05,
                        intellect = 1.15,
                        critPct = 9.5,
                        mp5 = 2.20,
                        spirit = 0.35,
                        spellPower = 0.25,
                        stamina = if (leveling) 0.35 else 0.12
                    ),
                    assumptionsNote = "Holy healer weights emphasizing Healing Power, Intellect, Spell Crit (Illumination), and MP5."
                )
                GearScoreRole.TANK -> GearScoringProfile(
                    id = "paladin_protection",
                    displayName = "Paladin · Protection Tank",
                    role = GearScoreRole.TANK,
                    baseWeights = defaultPhysical.copy(
                        stamina = if (leveling) 2.30 else 2.10,
                        armor = 0.12,
                        spellPower = 0.95,
                        intellect = 0.70,
                        mp5 = 1.20,
                        strength = 0.65,
                        agility = 0.60,
                        attackPower = 0.25,
                        hitPct = 11.0,
                        critPct = 7.0,
                        weaponDps = if (leveling) 2.6 else 2.0,
                        defense = 1.50,
                        dodgePct = 9.5,
                        parryPct = 9.5,
                        blockPct = 5.0,
                        blockValue = 0.50
                    ),
                    assumptionsNote = "Protection Paladin weights pairing mitigation (Stamina, Armor, Defense, Block) with Consecration/Seal spell threat (SP, Int, MP5)."
                )
                else -> GearScoringProfile(
                    id = "paladin_retribution",
                    displayName = "Paladin · Retribution",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        strength = 1.10,
                        agility = 0.60,
                        attackPower = 0.50,
                        critPct = 12.5,
                        hitPct = 12.0,
                        intellect = 0.35,
                        spellPower = 0.40,
                        mp5 = 0.35,
                        weaponDps = if (leveling) 5.4 else 4.9,
                        stamina = if (leveling) 0.55 else 0.15
                    ),
                    slowMainHandFactor = 0.65,
                    assumptionsNote = "Two-handed hybrid weights valuing slow Weapon DPS, Strength, Crit, Hit, and Seal/Judgement SP/Int."
                )
            }

            // Hunter: Beast Mastery, Marksmanship, Survival (Ranged weapon DPS/speed + Agi/RAP/Hit/Crit)
            WowClass.HUNTER -> when {
                spec.equals("Marksmanship", ignoreCase = true) -> GearScoringProfile(
                    id = "hunter_marksmanship",
                    displayName = "Hunter · Marksmanship",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.75,
                        attackPower = 0.50,
                        strength = 0.05,
                        hitPct = 14.5,
                        critPct = 13.5,
                        hastePct = 4.0,
                        intellect = 0.30,
                        mp5 = 0.25,
                        weaponDps = if (leveling) 6.0 else 5.8,
                        stamina = if (leveling) 0.40 else 0.12
                    ),
                    slowRangedFactor = 0.75,
                    assumptionsNote = "Marksmanship weights prioritizing slow Ranged Weapon DPS, Agility, Ranged AP, Hit, and Crit."
                )
                spec.equals("Survival", ignoreCase = true) -> GearScoringProfile(
                    id = "hunter_survival",
                    displayName = "Hunter · Survival",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.90,
                        attackPower = 0.50,
                        strength = 0.10,
                        hitPct = 14.0,
                        critPct = 13.0,
                        hastePct = 4.0,
                        intellect = 0.30,
                        mp5 = 0.25,
                        weaponDps = if (leveling) 5.5 else 5.2,
                        stamina = if (leveling) 0.60 else 0.25
                    ),
                    slowRangedFactor = 0.50,
                    assumptionsNote = "Survival weights emphasizing Agility scaling (Lightning Reflexes), Ranged DPS/speed, Hit, Crit, and Stamina."
                )
                else -> GearScoringProfile(
                    id = "hunter_beast_mastery",
                    displayName = "Hunter · Beast Mastery",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.60,
                        attackPower = 0.50,
                        strength = 0.05,
                        hitPct = 13.5,
                        critPct = 12.5,
                        hastePct = 4.5,
                        intellect = 0.35,
                        mp5 = 0.30,
                        weaponDps = if (leveling) 5.8 else 5.4,
                        stamina = if (leveling) 0.50 else 0.15
                    ),
                    slowRangedFactor = 0.45,
                    assumptionsNote = "Beast Mastery weights balancing Ranged Weapon DPS/speed, Agility, RAP, Hit, Crit, and sustain."
                )
            }

            // Rogue: Assassination, Combat, Subtlety (Melee weapon DPS/speed + Agi/AP/Hit/Crit/Str)
            WowClass.ROGUE -> when {
                spec.equals("Assassination", ignoreCase = true) -> GearScoringProfile(
                    id = "rogue_assassination",
                    displayName = "Rogue · Assassination",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.45,
                        strength = 0.55,
                        attackPower = 0.55,
                        hitPct = 14.0,
                        critPct = 13.5,
                        hastePct = 5.0,
                        weaponDps = if (leveling) 5.4 else 5.0,
                        stamina = if (leveling) 0.50 else 0.12
                    ),
                    slowMainHandFactor = 0.25,
                    assumptionsNote = "Assassination weights emphasizing Agility, Crit, Hit, AP, Strength, and dagger/melee DPS."
                )
                spec.equals("Subtlety", ignoreCase = true) -> GearScoringProfile(
                    id = "rogue_subtlety",
                    displayName = "Rogue · Subtlety",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.50,
                        strength = 0.55,
                        attackPower = 0.52,
                        hitPct = 13.5,
                        critPct = 13.0,
                        hastePct = 4.0,
                        weaponDps = if (leveling) 5.5 else 5.1,
                        stamina = if (leveling) 0.50 else 0.15
                    ),
                    slowMainHandFactor = 0.55,
                    assumptionsNote = "Subtlety weights prioritizing slow main-hand hit damage, Agility, Crit, AP, Hit, and Strength."
                )
                else -> GearScoringProfile(
                    id = "rogue_combat",
                    displayName = "Rogue · Combat",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        agility = 1.40,
                        strength = 0.60,
                        attackPower = 0.55,
                        hitPct = 15.5,
                        critPct = 12.5,
                        hastePct = 5.5,
                        weaponDps = if (leveling) 5.7 else 5.3,
                        stamina = if (leveling) 0.50 else 0.12
                    ),
                    slowMainHandFactor = 0.60,
                    assumptionsNote = "Combat Rogue weights emphasizing slow main-hand DPS, Hit, Agility, AP, Crit, and Strength."
                )
            }

            // Mage: Arcane, Fire, Frost (Spell/School Damage, Spell Hit, Spell Crit, Int, Stamina, Wand DPS while leveling)
            WowClass.MAGE -> when {
                spec.equals("Fire", ignoreCase = true) -> GearScoringProfile(
                    id = "mage_fire",
                    displayName = "Mage · Fire",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.05,
                        hitPct = 14.0,
                        critPct = 12.5,
                        intellect = 0.65,
                        spirit = 0.20,
                        mp5 = 0.50,
                        stamina = if (leveling) 0.45 else 0.15,
                        hastePct = 8.0
                    ),
                    wandDpsWeight = if (leveling) 2.0 else 0.20,
                    assumptionsNote = if (leveling) {
                        "Fire Mage leveling weights: Spell/Fire Damage, Spell Crit, Spell Hit, Int, Stamina, and Wand DPS."
                    } else {
                        "Fire Mage weights emphasizing Spell/Fire Damage, high Spell Crit (Ignite), Spell Hit, and Intellect."
                    }
                )
                spec.equals("Arcane", ignoreCase = true) -> GearScoringProfile(
                    id = "mage_arcane",
                    displayName = "Mage · Arcane",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.05,
                        hitPct = 13.5,
                        critPct = 10.0,
                        intellect = 0.85,
                        spirit = 0.25,
                        mp5 = 0.85,
                        stamina = if (leveling) 0.45 else 0.15,
                        hastePct = 8.0
                    ),
                    wandDpsWeight = if (leveling) 2.0 else 0.20,
                    assumptionsNote = if (leveling) {
                        "Arcane Mage leveling weights: Spell Damage, Intellect, Spell Crit/Hit, MP5, Stamina, and Wand DPS."
                    } else {
                        "Arcane Mage weights emphasizing Spell Damage, Intellect, Spell Hit, Spell Crit, and mana sustain."
                    }
                )
                else -> GearScoringProfile(
                    id = "mage_frost",
                    displayName = "Mage · Frost",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.05,
                        hitPct = 13.5,
                        critPct = 9.5,
                        intellect = 0.70,
                        spirit = 0.25,
                        mp5 = 0.55,
                        stamina = if (leveling) 0.50 else 0.15,
                        hastePct = 8.0
                    ),
                    wandDpsWeight = if (leveling) 2.1 else 0.20,
                    assumptionsNote = if (leveling) {
                        "Frost Mage leveling weights: Spell/Frost Damage, Int, Stamina, Spell Hit/Crit, and Wand DPS."
                    } else {
                        "Frost Mage weights emphasizing Spell/Frost Damage, Spell Hit, Spell Crit, and Intellect."
                    }
                )
            }

            // Warlock: Affliction, Demonology, Destruction (Shadow/Fire/Spell Damage, Spell Hit, Stamina, Int, Spell Crit, Wand DPS while leveling)
            WowClass.WARLOCK -> when {
                spec.equals("Destruction", ignoreCase = true) -> GearScoringProfile(
                    id = "warlock_destruction",
                    displayName = "Warlock · Destruction",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.05,
                        hitPct = 14.5,
                        critPct = 12.0,
                        intellect = 0.65,
                        stamina = if (leveling) 0.55 else 0.25,
                        spirit = 0.15,
                        mp5 = 0.40,
                        hastePct = 8.0
                    ),
                    wandDpsWeight = if (leveling) 2.2 else 0.25,
                    assumptionsNote = if (leveling) {
                        "Destruction Warlock leveling weights: Spell/Fire/Shadow Damage, Crit (Ruin), Hit, Stamina, Int, and Wand DPS."
                    } else {
                        "Destruction Warlock weights emphasizing Spell Damage, high Spell Crit (Ruin), Spell Hit, Int, and Stamina."
                    }
                )
                spec.equals("Demonology", ignoreCase = true) -> GearScoringProfile(
                    id = "warlock_demonology",
                    displayName = "Warlock · Demonology",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.00,
                        hitPct = 13.5,
                        critPct = 8.5,
                        intellect = 0.65,
                        stamina = if (leveling) 0.80 else 0.45,
                        spirit = 0.20,
                        mp5 = 0.45,
                        hastePct = 7.5
                    ),
                    wandDpsWeight = if (leveling) 2.3 else 0.25,
                    assumptionsNote = if (leveling) {
                        "Demonology Warlock leveling weights: Spell Damage, high Stamina (pet/Soul Link), Int, Hit, and Wand DPS."
                    } else {
                        "Demonology Warlock weights balancing Spell Damage, Spell Hit, Stamina, Intellect, and Spell Crit."
                    }
                )
                else -> GearScoringProfile(
                    id = "warlock_affliction",
                    displayName = "Warlock · Affliction",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.10,
                        hitPct = 14.5,
                        critPct = 7.5,
                        intellect = 0.60,
                        stamina = if (leveling) 0.70 else 0.35,
                        spirit = 0.20,
                        mp5 = 0.45,
                        hastePct = 7.5
                    ),
                    wandDpsWeight = if (leveling) 2.4 else 0.25,
                    assumptionsNote = if (leveling) {
                        "Affliction Warlock leveling weights: Shadow/Spell Damage, Spell Hit, Stamina (Life Tap), Int, and Wand DPS."
                    } else {
                        "Affliction Warlock weights emphasizing Shadow/Spell Damage, Spell Hit, Stamina (Life Tap), and Intellect."
                    }
                )
            }

            // Druid: Balance, Feral Combat (Cat/Bear hybrid), Restoration
            WowClass.DRUID -> when (role) {
                GearScoreRole.HEALER -> GearScoringProfile(
                    id = "druid_restoration",
                    displayName = "Druid · Restoration",
                    role = GearScoreRole.HEALER,
                    baseWeights = defaultHealer.copy(
                        healingPower = 1.05,
                        spirit = 0.80,
                        intellect = 0.95,
                        mp5 = 2.15,
                        spellPower = 0.20,
                        critPct = 5.5,
                        hastePct = 5.0,
                        stamina = if (leveling) 0.35 else 0.12
                    ),
                    assumptionsNote = "Restoration Druid weights emphasizing Healing Power, Spirit, Intellect, and MP5."
                )
                GearScoreRole.CASTER -> GearScoringProfile(
                    id = "druid_balance",
                    displayName = "Druid · Balance",
                    role = GearScoreRole.CASTER,
                    baseWeights = defaultCaster.copy(
                        spellPower = 1.05,
                        critPct = 10.5,
                        hitPct = 13.5,
                        intellect = 0.75,
                        mp5 = 1.10,
                        spirit = 0.30,
                        stamina = if (leveling) 0.50 else 0.15,
                        hastePct = 7.5
                    ),
                    assumptionsNote = "Balance Druid weights emphasizing Spell/Nature/Arcane Damage, Crit, Hit, Intellect, and MP5."
                )
                GearScoreRole.TANK -> GearScoringProfile(
                    id = "druid_feral_tank",
                    displayName = "Druid · Feral Bear",
                    role = GearScoreRole.TANK,
                    baseWeights = defaultPhysical.copy(
                        stamina = 2.15,
                        armor = 0.14,
                        agility = 1.25,
                        strength = 0.95,
                        attackPower = 0.45,
                        hitPct = 13.0,
                        critPct = 9.5,
                        weaponDps = 0.0,
                        defense = 1.30,
                        dodgePct = 11.5
                    ),
                    assumptionsNote = "Feral Bear tank weights emphasizing Stamina, Bonus Armor, Agility, Dodge, Defense, Strength, Feral AP, and Hit."
                )
                else -> GearScoringProfile(
                    id = "druid_feral",
                    displayName = "Druid · Feral Combat",
                    role = GearScoreRole.PHYSICAL,
                    baseWeights = defaultPhysical.copy(
                        strength = 1.15,
                        agility = 1.35,
                        attackPower = 0.55,
                        stamina = if (leveling) 0.90 else 0.65,
                        armor = 0.075,
                        hitPct = 13.5,
                        critPct = 12.0,
                        hastePct = 3.5,
                        weaponDps = if (leveling) 0.8 else 0.0
                    ),
                    assumptionsNote = "Feral Cat/Bear hybrid weights valuing Feral AP, Strength, Agility, Stamina, Bonus Armor, Hit, and Crit (raw melee weapon DPS is minimal in shapeshift)."
                )
            }
        }
        return applyProgressiveLevelingScale(hero, rawProfile, leveling)
    }
}

/** Maru's relative item preferences. A point is a ranking unit, not a combat output. */
internal class GearScore(
    val profile: GearScoringProfile,
    private val level: Int,
    val hitCap: Double,
    val mentalDexterity: Int,
    val mentalQuickness: Int,
    val maelstromWeapon: Int,
    val carefulAim: Int,
    val spiritualGuidance: Int,
    val talentsAvailable: Boolean = false,
    val championOfTheLight: Int = 0,
    val livingSpirit: Int = 0,
    // Warrior
    val cruelty: Int = 0,
    val impale: Int = 0,
    val defiance: Int = 0,
    val anticipation: Int = 0,
    val tacticalMastery: Int = 0,
    // Paladin
    val paladinPrecision: Int = 0,
    val divineIntellect: Int = 0,
    val conviction: Int = 0,
    val reckoning: Int = 0,
    // Hunter
    val surefooted: Int = 0,
    val mortalShots: Int = 0,
    val lethalShots: Int = 0,
    // Mage
    val elementalPrecision: Int = 0,
    val arcaneMind: Int = 0,
    val ignite: Int = 0,
    val iceShards: Int = 0,
    // Warlock
    val suppression: Int = 0,
    val demonicEmbrace: Int = 0,
    val ruin: Int = 0,
    val devastation: Int = 0,
    // Druid
    val heartOfTheWild: Int = 0,
    val naturalWeapons: Int = 0,
    val thickHide: Int = 0,
    val moonfury: Int = 0,
    // Rogue
    val roguePrecision: Int = 0,
    val weaponExpertise: Int = 0,
    val lethality: Int = 0,
    val malice: Int = 0,
    val poiseContext: PoiseAppliedScoringContext? = null
) {
    private val weights: CharacterStats get() = profile.baseWeights
    val role: GearScoreRole get() = profile.role
    val isUsingPoiseWeights: Boolean get() = poiseContext != null
    /** The attack kind that this profile's single hit and crit weights describe. */
    internal val attackStyle: ScoringAttackStyle
        get() = when {
            role == GearScoreRole.CASTER || role == GearScoreRole.HEALER -> ScoringAttackStyle.SPELL
            poiseContext?.hitKind == PoiseHitKind.SPELL -> ScoringAttackStyle.SPELL
            poiseContext?.hitKind == PoiseHitKind.RANGED || profile.id.startsWith("hunter_") -> ScoringAttackStyle.RANGED
            else -> ScoringAttackStyle.MELEE
        }

    /** True when going from [old] to [new] changes the score under this profile's own weights. */
    internal fun valuesDifference(old: CharacterStats, new: CharacterStats): Boolean =
        compare(old, new, currentHit = 0.0).orEmpty().any { kotlin.math.abs(it.second) > 1e-9 }

    val hasDefensiveWeights: Boolean
        get() = weights.defense > 0.0 ||
            weights.dodgePct > 0.0 ||
            weights.parryPct > 0.0 ||
            weights.blockPct > 0.0 ||
            weights.blockValue > 0.0

    /**
     * Exact weapon DPS weight applied by [compare] for [slot], reusing the active profile's
     * routing (Poise scale or Maru Forever profile) without duplicating class/slot rules.
     */
    internal fun weaponDpsWeightForSlot(slot: GearSlot?): Double {
        if (poiseContext != null) {
            return when (slot) {
                GearSlot.RANGED -> poiseContext.rangedDpsWeight
                GearSlot.OFF_HAND -> poiseContext.offhandDpsWeight
                else -> weights.weaponDps
            }
        }
        val isHunterProfile = profile.id.startsWith("hunter_")
        val isWandSwap = slot == GearSlot.RANGED && profile.wandDpsWeight > 0.0
        val isHunterRanged = slot == GearSlot.RANGED && isHunterProfile
        val isHunterMelee = (slot == GearSlot.MAIN_HAND || slot == GearSlot.OFF_HAND) && isHunterProfile
        val isNonHunterNonWandRanged = slot == GearSlot.RANGED && !isWandSwap && !isHunterRanged
        val offHandDpsWeight = if (isHunterProfile) 0.0 else weights.weaponDps * 0.5
        return when {
            isWandSwap -> profile.wandDpsWeight
            isHunterMelee || isNonHunterNonWandRanged -> 0.0
            slot == GearSlot.OFF_HAND -> offHandDpsWeight
            else -> weights.weaponDps
        }
    }

    /**
     * True when the active profile uses weapon speed for slow-hit damage scoring in [slot].
     */
    internal fun usesWeaponSpeedForSlot(slot: GearSlot?): Boolean {
        val isHunterProfile = profile.id.startsWith("hunter_")
        return when (slot) {
            GearSlot.MAIN_HAND -> !isHunterProfile && profile.slowMainHandFactor > 0.0
            GearSlot.RANGED -> profile.slowRangedFactor > 0.0
            else -> false
        }
    }

    /**
     * Compares incremental stat changes `(new - old)` in relative ranking points.
     * Never adds character sheet totals (e.g. Armory AP) to avoid double-counting equipped stats.
     * When [poiseContext] is present, Poise's weights, talent adjustments, level scaling, hit cap,
     * and weapon DPS routing have already been applied ONCE in [PoiseWeightsResolver] — Maru's
     * native talent multipliers and hit formulas are bypassed completely.
     */
    fun compare(
        old: CharacterStats,
        new: CharacterStats,
        currentHit: Double?,
        slot: GearSlot? = null,
        oldSpeed: Double = 0.0,
        newSpeed: Double = 0.0,
        displacedOffHand: CharacterStats? = null
    ): List<Pair<String, Double>>? {
        val offHandLost = if (slot == GearSlot.MAIN_HAND) displacedOffHand else null
        val oldCombined = if (offHandLost != null) old + offHandLost else old
        val hitChange = new.hitPct - oldCombined.hitPct
        if (weights.hitPct > 0 && hitChange != 0.0 && currentHit == null) return null
        val hit = currentHit ?: 0.0
        val usableHit = if (poiseContext != null) {
            poiseContext.hitWorth(hit, hitChange, hitCap)
        } else {
            (hit + hitChange).coerceIn(0.0, hitCap) - hit.coerceIn(0.0, hitCap)
        }

        val effectiveStrWeight: Double
        val effectiveStaWeight: Double
        val effectiveApWeight: Double
        val effectiveSpWeight: Double
        val effectiveArmorWeight: Double
        val effectiveDefWeight: Double
        val effectiveCritWeight: Double
        val intWeight: Double
        val spiritWeight: Double

        if (poiseContext != null) {
            // Poise weights already include Poise talentWeights + Scales.lua Shares() applied ONCE.
            effectiveStrWeight = weights.strength
            effectiveStaWeight = weights.stamina
            effectiveApWeight = weights.attackPower
            effectiveSpWeight = weights.spellPower
            effectiveArmorWeight = weights.armor
            effectiveDefWeight = weights.defense
            effectiveCritWeight = weights.critPct
            intWeight = weights.intellect
            spiritWeight = weights.spirit
        } else {
            // Maelstrom Weapon (134202): biggest jump at rank 1 (instant LB unlock), smaller gains 2-5/5.
            val maelstromSpBonus = if (talentsAvailable && maelstromWeapon > 0 && profile.id == "shaman_enhancement") {
                listOf(0.0, 0.08, 0.10, 0.12, 0.14, 0.16)[maelstromWeapon.coerceIn(0, 5)]
            } else 0.0
            val moonfurySpMult = if (profile.id == "druid_balance") 1.0 + 0.02 * moonfury else 1.0
            effectiveSpWeight = weights.spellPower * moonfurySpMult + maelstromSpBonus

            val hotwIntMult = if (role == GearScoreRole.HEALER || role == GearScoreRole.CASTER) 1.0 + 0.04 * heartOfTheWild else 1.0
            val hotwStrMult = if (role == GearScoreRole.PHYSICAL || role == GearScoreRole.TANK) 1.0 + 0.04 * heartOfTheWild else 1.0
            val hotwStaMult = if (role == GearScoreRole.TANK) 1.0 + 0.04 * heartOfTheWild else 1.0

            effectiveStrWeight = weights.strength * hotwStrMult
            effectiveStaWeight = weights.stamina * (1.0 + 0.03 * demonicEmbrace) * hotwStaMult
            effectiveApWeight = weights.attackPower * (1.0 + 0.02 * naturalWeapons + 0.04 * weaponExpertise)
            effectiveArmorWeight = weights.armor * (1.0 + 0.02 * thickHide)
            effectiveDefWeight = weights.defense * (1.0 + 0.03 * anticipation + 0.02 * defiance + 0.02 * reckoning)

            val critMult = 1.0 +
                0.015 * cruelty + 0.04 * impale +
                0.015 * conviction +
                0.03 * mortalShots + 0.015 * lethalShots +
                0.06 * ignite + 0.03 * iceShards +
                0.18 * ruin + 0.02 * devastation +
                0.03 * lethality + 0.015 * malice
            effectiveCritWeight = weights.critPct * critMult

            // Mental Dexterity (134216): 33%/66%/100% Int -> AP. Mental Quickness (134205): 15%/30% Int -> SP+Heal.
            // Champion of the Light (Paladin): 20%/40%/60% Int -> Spell Power.
            intWeight = weights.intellect * (1.0 + 0.02 * divineIntellect + 0.02 * arcaneMind) * hotwIntMult +
                0.20 * carefulAim * effectiveApWeight +
                listOf(0.0, 0.33, 0.66, 1.0)[mentalDexterity] * effectiveApWeight +
                0.15 * mentalQuickness * (effectiveSpWeight + weights.healingPower) +
                0.20 * championOfTheLight * effectiveSpWeight

            // Spiritual Guidance (135383): up to 25% Spirit -> Healing/Spell power.
            // Living Spirit (Druid): +5%/10%/15% Spirit value.
            spiritWeight = weights.spirit * (1.0 + 0.05 * livingSpirit) +
                0.05 * spiritualGuidance * weights.healingPower +
                listOf(0.0, 0.01, 0.03, 0.05, 0.06, 0.08)[spiritualGuidance] * effectiveSpWeight
        }

        val isHunterProfile = profile.id.startsWith("hunter_")
        val weaponDpsLabel: String
        val weaponDpsWeight: Double
        val offHandDpsWeight: Double
        if (poiseContext != null) {
            offHandDpsWeight = poiseContext.offhandDpsWeight
            when (slot) {
                GearSlot.RANGED -> {
                    weaponDpsLabel = if (poiseContext.isSpellScale) "Wand DPS" else "Ranged DPS"
                    weaponDpsWeight = poiseContext.rangedDpsWeight
                }
                GearSlot.OFF_HAND -> {
                    weaponDpsLabel = "Off-hand DPS"
                    weaponDpsWeight = poiseContext.offhandDpsWeight
                }
                else -> {
                    weaponDpsLabel = "Weapon DPS"
                    weaponDpsWeight = weights.weaponDps
                }
            }
        } else {
            val isWandSwap = slot == GearSlot.RANGED && profile.wandDpsWeight > 0.0
            val isHunterRanged = slot == GearSlot.RANGED && isHunterProfile
            val isHunterMelee = (slot == GearSlot.MAIN_HAND || slot == GearSlot.OFF_HAND) && isHunterProfile
            val isNonHunterNonWandRanged = slot == GearSlot.RANGED && !isWandSwap && !isHunterRanged
            offHandDpsWeight = if (isHunterProfile) 0.0 else weights.weaponDps * 0.5
            weaponDpsLabel = when {
                isWandSwap -> "Wand DPS"
                isHunterRanged -> "Ranged DPS"
                slot == GearSlot.OFF_HAND -> "Off-hand DPS"
                else -> "Weapon DPS"
            }
            weaponDpsWeight = when {
                isWandSwap -> profile.wandDpsWeight
                isHunterMelee || isNonHunterNonWandRanged -> 0.0
                slot == GearSlot.OFF_HAND -> offHandDpsWeight
                else -> weights.weaponDps
            }
        }

        val entries = mutableListOf(
            "Strength" to (new.strength - oldCombined.strength) * effectiveStrWeight,
            "Agility" to (new.agility - oldCombined.agility) * weights.agility,
            "Stamina" to (new.stamina - oldCombined.stamina) * effectiveStaWeight,
            "Intellect" to (new.intellect - oldCombined.intellect) * intWeight,
            "Spirit" to (new.spirit - oldCombined.spirit) * spiritWeight,
            "Attack power" to (new.attackPower - oldCombined.attackPower) * effectiveApWeight,
            "Spell damage" to (new.spellPower - oldCombined.spellPower) * effectiveSpWeight,
            "Healing" to (new.healingPower - oldCombined.healingPower) * weights.healingPower,
            "Hit (cap ${hitCap}%)" to usableHit * weights.hitPct,
            "Crit" to (new.critPct - oldCombined.critPct) * effectiveCritWeight,
            "Haste" to (new.hastePct - oldCombined.hastePct) * weights.hastePct,
            "MP5" to (new.mp5 - oldCombined.mp5) * weights.mp5,
            "Armor" to (new.armor - oldCombined.armor) * effectiveArmorWeight,
            "Defense" to (new.defense - oldCombined.defense) * effectiveDefWeight,
            "Dodge" to (new.dodgePct - oldCombined.dodgePct) * weights.dodgePct,
            "Parry" to (new.parryPct - oldCombined.parryPct) * weights.parryPct,
            "Block" to (new.blockPct - oldCombined.blockPct) * weights.blockPct,
            "Block value" to (new.blockValue - oldCombined.blockValue) * weights.blockValue,
            weaponDpsLabel to (new.weaponDps - old.weaponDps) * weaponDpsWeight
        )
        if (offHandLost != null && offHandLost.weaponDps != 0.0 && offHandDpsWeight != 0.0) {
            entries += "Off-hand DPS" to (-offHandLost.weaponDps) * offHandDpsWeight
        }

        // Slow main-hand hit damage compares ONLY the main-hand weapon DPS * speed,
        // never multiplying a displaced off-hand weapon's DPS by the main-hand speed.
        val canCompareMainHandSpeed = (old.weaponDps <= 0.0 || oldSpeed > 0.0) &&
            (new.weaponDps <= 0.0 || newSpeed > 0.0) &&
            (oldSpeed > 0.0 || newSpeed > 0.0)
        if (slot == GearSlot.MAIN_HAND && !isHunterProfile && profile.slowMainHandFactor > 0.0 && canCompareMainHandSpeed) {
            val oldHit = old.weaponDps * oldSpeed
            val newHit = new.weaponDps * newSpeed
            val hitGain = profile.slowMainHandFactor * (newHit - oldHit)
            if (hitGain != 0.0) {
                entries += "Main-hand hit damage" to hitGain
            }
        }

        val canCompareRangedSpeed = (old.weaponDps <= 0.0 || oldSpeed > 0.0) &&
            (new.weaponDps <= 0.0 || newSpeed > 0.0) &&
            (oldSpeed > 0.0 || newSpeed > 0.0)
        if (slot == GearSlot.RANGED && profile.slowRangedFactor > 0.0 && canCompareRangedSpeed) {
            val oldShot = old.weaponDps * oldSpeed
            val newShot = new.weaponDps * newSpeed
            val shotGain = profile.slowRangedFactor * (newShot - oldShot)
            if (shotGain != 0.0) {
                entries += "Ranged shot damage" to shotGain
            }
        }

        return entries.filter { it.second != 0.0 }.sortedByDescending { kotlin.math.abs(it.second) }
    }

    /**
     * Evaluates the relative point score of a single item/stats bundle against an empty slot.
     * Uses [currentHit] (defaulting to `0.0` when `null`) so items carrying Hit rating still
     * produce a baseline score for Pawn-style percentage gain calculations.
     */
    fun scoreItem(
        stats: CharacterStats,
        currentHit: Double? = 0.0,
        slot: GearSlot? = null,
        speed: Double = 0.0
    ): Double {
        if (stats == CharacterStats() && speed == 0.0) return 0.0
        val effectiveHit = currentHit ?: 0.0
        val entries = compare(
            old = CharacterStats(),
            new = stats,
            currentHit = effectiveHit,
            slot = slot,
            oldSpeed = 0.0,
            newSpeed = speed
        ).orEmpty()
        return entries.sumOf { it.second }.coerceAtLeast(0.0)
    }

    /**
     * Explains an item swap under the active scoring profile, including an explicit note
     * whenever Wand DPS is intentionally ignored (0.00x) under a Healing profile.
     */
    fun explainSwap(
        old: CharacterStats,
        new: CharacterStats,
        currentHit: Double?,
        slot: GearSlot? = null,
        oldSpeed: Double = 0.0,
        newSpeed: Double = 0.0,
        displacedOffHand: CharacterStats? = null
    ): GearSwapExplanation? {
        val offHandLost = if (slot == GearSlot.MAIN_HAND) displacedOffHand else null
        val breakdown = compare(old, new, currentHit, slot, oldSpeed, newSpeed, offHandLost) ?: return null
        val totalDelta = breakdown.sumOf { it.second }
        val combinedOldHit = old.hitPct + (offHandLost?.hitPct ?: 0.0)
        val hitBeforeOld = currentHit?.let { (it - combinedOldHit).coerceAtLeast(0.0) } ?: 0.0
        val mhScore = scoreItem(
            stats = old,
            currentHit = hitBeforeOld,
            slot = slot,
            speed = oldSpeed
        )
        val ohScore = if (offHandLost != null) {
            scoreItem(
                stats = offHandLost,
                currentHit = hitBeforeOld + old.hitPct,
                slot = GearSlot.OFF_HAND,
                speed = 0.0
            )
        } else 0.0
        val equippedScore = mhScore + ohScore
        val candidateScore = (equippedScore + totalDelta).coerceAtLeast(0.0)
        val gainPercent = computeGainPercent(equippedScore, candidateScore)
        val wandDelta = new.weaponDps - old.weaponDps
        val wandIgnoredByProfile = if (poiseContext != null) {
            poiseContext.isSpellScale && profile.wandDpsWeight == 0.0
        } else {
            profile.wandDpsWeight == 0.0
        }
        val ignoredWand = if (slot == GearSlot.RANGED && wandIgnoredByProfile && wandDelta != 0.0) {
            wandDelta
        } else {
            null
        }
        val parts = mutableListOf<String>()
        breakdown.take(3).forEach { (statName, pts) ->
            val sign = if (pts >= 0.0) "+" else ""
            parts += "$sign${String.format(Locale.US, "%.1f", pts)} $statName"
        }
        if (ignoredWand != null) {
            val sign = if (ignoredWand >= 0.0) "+" else ""
            parts += "Wand DPS ($sign${String.format(Locale.US, "%.1f", ignoredWand)}) ignored (0.00x under ${profile.displayName})"
        }
        val summary = if (parts.isEmpty()) {
            "No weighted stat change under ${profile.displayName}"
        } else {
            parts.joinToString(" · ")
        }
        return GearSwapExplanation(
            profileName = profile.displayName,
            assumptionsNote = profile.assumptionsNote,
            totalDeltaPoints = totalDelta,
            statBreakdown = breakdown,
            ignoredWandDpsDelta = ignoredWand,
            summaryLine = summary,
            equippedScore = equippedScore,
            candidateScore = candidateScore,
            gainPercent = gainPercent
        )
    }

    /** Values for one point of each stat; percentage stats use one percentage point. */
    fun marginalWeights(currentHit: Double?): List<Pair<String, Double>> {
        val unit = CharacterStats(
            strength = 1.0, agility = 1.0, stamina = 1.0, intellect = 1.0, spirit = 1.0,
            attackPower = 1.0, spellPower = 1.0, healingPower = 1.0, mp5 = 1.0, armor = 1.0, weaponDps = 1.0,
            hitPct = if (currentHit != null) 1.0 else 0.0, critPct = 1.0, hastePct = 1.0,
            defense = 1.0, dodgePct = 1.0, parryPct = 1.0, blockPct = 1.0, blockValue = 1.0
        )
        val base = compare(CharacterStats(), unit, currentHit).orEmpty().toMutableList()
        if (poiseContext != null) {
            if (poiseContext.offhandDpsWeight > 0.0) {
                base += "Off-hand DPS" to poiseContext.offhandDpsWeight
            }
            if (poiseContext.isSpellScale) {
                if (profile.wandDpsWeight > 0.0) {
                    base += "Wand DPS" to profile.wandDpsWeight
                }
            } else if (poiseContext.rangedDpsWeight > 0.0) {
                base += "Ranged DPS" to poiseContext.rangedDpsWeight
            }
            if (profile.slowMainHandFactor > 0.0) {
                base += "Main-hand hit damage" to profile.slowMainHandFactor
            }
            if (profile.slowRangedFactor > 0.0) {
                base += "Ranged hit damage" to profile.slowRangedFactor
            }
        } else if (profile.wandDpsWeight > 0.0) {
            base += "Wand DPS" to profile.wandDpsWeight
        }
        return base.sortedByDescending { kotlin.math.abs(it.second) }
    }

    private fun activeTalentEntries(hero: ForeverCharacter): List<String> {
        if (!talentsAvailable) return emptyList()
        return buildList {
            when (hero.wowClass) {
                WowClass.SHAMAN -> if (profile.id == "shaman_enhancement") {
                    if (mentalDexterity > 0) add("Mental Dexterity $mentalDexterity/3")
                    if (mentalQuickness > 0) add("Mental Quickness $mentalQuickness/2")
                    if (maelstromWeapon > 0) add("Maelstrom $maelstromWeapon/5 (+SP)")
                }
                WowClass.PRIEST -> {
                    if (spiritualGuidance > 0) add("Spiritual Guidance $spiritualGuidance/5")
                }
                WowClass.WARRIOR -> {
                    if (cruelty > 0) add("Cruelty $cruelty/5")
                    if (impale > 0) add("Impale $impale/2")
                    if (defiance > 0) add("Defiance $defiance/5")
                    if (anticipation > 0) add("Anticipation $anticipation/5")
                    if (tacticalMastery > 0) add("Tactical Mastery $tacticalMastery/5")
                }
                WowClass.PALADIN -> {
                    if (championOfTheLight > 0) add("Champion of the Light $championOfTheLight/3")
                    if (paladinPrecision > 0) add("Precision $paladinPrecision/3 (-${paladinPrecision}% hit cap)")
                    if (divineIntellect > 0) add("Divine Intellect $divineIntellect/5")
                    if (conviction > 0) add("Conviction $conviction/5")
                    if (reckoning > 0) add("Reckoning $reckoning/5")
                }
                WowClass.HUNTER -> {
                    if (carefulAim > 0) add("Careful Aim $carefulAim/5")
                    if (surefooted > 0) add("Surefooted $surefooted/3 (-${surefooted}% hit cap)")
                    if (mortalShots > 0) add("Mortal Shots $mortalShots/5")
                    if (lethalShots > 0) add("Lethal Shots $lethalShots/5")
                }
                WowClass.MAGE -> {
                    if (elementalPrecision > 0) add("Elemental Precision $elementalPrecision/3 (-${elementalPrecision * 2}% hit cap)")
                    if (arcaneMind > 0) add("Arcane Mind $arcaneMind/5")
                    if (ignite > 0) add("Ignite $ignite/5")
                    if (iceShards > 0) add("Ice Shards $iceShards/5")
                }
                WowClass.WARLOCK -> {
                    if (suppression > 0) add("Suppression $suppression/5 (-${suppression * 2}% hit cap)")
                    if (demonicEmbrace > 0) add("Demonic Embrace $demonicEmbrace/5")
                    if (ruin > 0) add("Ruin $ruin/1")
                    if (devastation > 0) add("Devastation $devastation/5")
                }
                WowClass.DRUID -> {
                    if (livingSpirit > 0) add("Living Spirit $livingSpirit/3")
                    if (heartOfTheWild > 0) add("Heart of the Wild $heartOfTheWild/5")
                    if (naturalWeapons > 0) add("Natural Weapons $naturalWeapons/5")
                    if (thickHide > 0) add("Thick Hide $thickHide/5")
                    if (moonfury > 0) add("Moonfury $moonfury/5")
                }
                WowClass.ROGUE -> {
                    if (roguePrecision > 0) add("Precision $roguePrecision/5 (-${roguePrecision}% hit cap)")
                    if (weaponExpertise > 0) add("Weapon Expertise $weaponExpertise/2")
                    if (lethality > 0) add("Lethality $lethality/5")
                    if (malice > 0) add("Malice $malice/5")
                }
            }
        }
    }

    /**
     * Quiet main-card talent disclosure: returns non-null ONLY when at least one scaling
     * talent has active rank > 0, keeping 0/N and unavailable states out of the top card.
     */
    fun activeTalentDisclosure(hero: ForeverCharacter): String? {
        poiseContext?.let { ctx ->
            if (ctx.appliedTalentNotes.isEmpty()) return null
            return "Active talents: ${ctx.appliedTalentNotes.joinToString(" · ")}"
        }
        val active = activeTalentEntries(hero)
        if (active.isEmpty()) return null
        return "Active talents: ${active.joinToString(" · ")}"
    }

    /**
     * Full breakdown disclosure distinguishing "talent ranks unavailable" from
     * "confirmed 0 points" and active talent ranks.
     */
    fun talentDisclosure(hero: ForeverCharacter): String? {
        poiseContext?.let { ctx ->
            return when {
                ctx.appliedTalentNotes.isNotEmpty() -> ctx.appliedTalentNotes.joinToString(" · ")
                !talentsAvailable -> "Talent ranks unavailable · Poise base weights"
                else -> "No active Poise talent weight modifiers (confirmed)"
            }
        }
        return when (hero.wowClass) {
        WowClass.SHAMAN -> when {
            profile.id != "shaman_enhancement" -> null
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            mentalDexterity == 0 && mentalQuickness == 0 && maelstromWeapon == 0 ->
                "Mental Dexterity 0/3 · Mental Quickness 0/2 · Maelstrom 0/5 (confirmed)"
            else -> buildList {
                add("Mental Dexterity $mentalDexterity/3")
                add("Mental Quickness $mentalQuickness/2")
                if (maelstromWeapon > 0) add("Maelstrom $maelstromWeapon/5 (+SP)")
            }.joinToString(" · ")
        }
        WowClass.PRIEST -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights (Spiritual Guidance unknown)"
            spiritualGuidance == 0 -> "Spiritual Guidance 0/5 (confirmed)"
            else -> "Spiritual Guidance $spiritualGuidance/5"
        }
        WowClass.HUNTER -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights (Careful Aim unknown)"
            else -> {
                val active = activeTalentEntries(hero)
                if (active.isEmpty()) "Careful Aim 0/5 (confirmed)"
                else active.joinToString(" · ")
            }
        }
        WowClass.WARRIOR -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Cruelty 0/5 · Impale 0/2 · Defiance 0/5 (confirmed)") }.joinToString(" · ")
        }
        WowClass.PALADIN -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Precision 0/3 · Divine Intellect 0/5 · Conviction 0/5 (confirmed)") }.joinToString(" · ")
        }
        WowClass.MAGE -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Elemental Precision 0/3 · Ignite 0/5 · Ice Shards 0/5 (confirmed)") }.joinToString(" · ")
        }
        WowClass.WARLOCK -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Suppression 0/5 · Demonic Embrace 0/5 · Ruin 0/1 (confirmed)") }.joinToString(" · ")
        }
        WowClass.DRUID -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Heart of the Wild 0/5 · Natural Weapons 0/5 · Thick Hide 0/5 (confirmed)") }.joinToString(" · ")
        }
        WowClass.ROGUE -> when {
            !talentsAvailable -> "Talent ranks unavailable · base weights"
            else -> activeTalentEntries(hero).ifEmpty { listOf("Precision 0/5 · Weapon Expertise 0/2 · Lethality 0/5 (confirmed)") }.joinToString(" · ")
        }
    }
    }

    companion object {
        const val TALENT_MENTAL_DEXTERITY = 134216
        const val TALENT_MENTAL_QUICKNESS = 134205
        const val TALENT_MAELSTROM_WEAPON = 134202
        const val TALENT_CAREFUL_AIM = 134473
        const val TALENT_SPIRITUAL_GUIDANCE = 135383
        const val TALENT_CHAMPION_OF_THE_LIGHT = 135035
        const val TALENT_LIVING_SPIRIT = 134851

        /**
         * Computes Pawn-style percentage upgrade gain from [equippedScore] to [candidateScore].
         * When [equippedScore] <= 0.0 (e.g., an empty slot), returns `100.0` for positive upgrades.
         */
        fun computeGainPercent(equippedScore: Double, candidateScore: Double): Double = when {
            equippedScore > 0.0 -> ((candidateScore - equippedScore) / equippedScore) * 100.0
            candidateScore > 0.0 -> 100.0
            candidateScore < 0.0 -> -100.0
            else -> 0.0
        }

        /**
         * Formats a Pawn-style percentage gain badge (e.g. `+12%`, `+100%`, or `+4.5%` when `< 10%`).
         */
        fun formatGainPercentBadge(gainPercent: Double): String {
            if (kotlin.math.abs(gainPercent) < 0.05) return "+0%"
            val sign = if (gainPercent >= 0.0) "+" else "-"
            val mag = kotlin.math.abs(gainPercent)
            return if (mag >= 10.0) {
                "$sign${kotlin.math.round(mag).toInt()}%"
            } else {
                val roundedTenth = kotlin.math.round(mag * 10.0) / 10.0
                if (kotlin.math.abs(roundedTenth - roundedTenth.toInt()) < 0.05) {
                    "$sign${roundedTenth.toInt()}%"
                } else {
                    "$sign${String.format(Locale.US, "%.1f", roundedTenth)}%"
                }
            }
        }

        fun effectiveLeveling(hero: ForeverCharacter, config: SimConfig): Boolean =
            config.levelingMode ?: (config.leveling || hero.level < 60)

        fun supportedPlayIntents(wowClass: WowClass): List<CharacterPlayIntent> = when (wowClass) {
            WowClass.WARRIOR -> listOf(
                CharacterPlayIntent.AUTO,
                CharacterPlayIntent.SOLO_DAMAGE,
                CharacterPlayIntent.TANK
            )
            WowClass.PALADIN, WowClass.DRUID -> listOf(
                CharacterPlayIntent.AUTO,
                CharacterPlayIntent.SOLO_DAMAGE,
                CharacterPlayIntent.HEALING,
                CharacterPlayIntent.TANK
            )
            WowClass.PRIEST, WowClass.SHAMAN -> listOf(
                CharacterPlayIntent.AUTO,
                CharacterPlayIntent.SOLO_DAMAGE,
                CharacterPlayIntent.HEALING
            )
            else -> emptyList()
        }

        fun supportsPlayIntentOverride(wowClass: WowClass): Boolean =
            supportedPlayIntents(wowClass).isNotEmpty()

        fun isUnknownPriestRole(hero: ForeverCharacter, intent: CharacterPlayIntent): Boolean {
            if (hero.wowClass != WowClass.PRIEST || intent != CharacterPlayIntent.AUTO) return false
            val s = ItemDisplayResolver.canonicalSpecName(hero.spec)
            return !s.contains("Shadow", ignoreCase = true) &&
                !s.contains("Holy", ignoreCase = true) &&
                !s.contains("Disc", ignoreCase = true)
        }

        /**
         * True when a multi-role hybrid class (Priest, Shaman, Paladin, Druid, Warrior) is in
         * [CharacterPlayIntent.AUTO] with a blank or unrecognized spec string so its role cannot be
         * inferred unambiguously from Armory/spec metadata.
         */
        fun isAmbiguousHybridRole(hero: ForeverCharacter, intent: CharacterPlayIntent): Boolean {
            if (intent != CharacterPlayIntent.AUTO) return false
            if (!supportsPlayIntentOverride(hero.wowClass)) return false
            if (hero.wowClass == WowClass.PRIEST) return isUnknownPriestRole(hero, intent)
            val canonical = ItemDisplayResolver.canonicalSpecName(hero.spec)
            if (ClassEquipmentRules.isKnownSpecForClass(hero.wowClass, canonical)) return false
            if (SimEngine.isTankSpec(hero) || SimEngine.isHealerSpec(hero) || SimEngine.isCasterSpec(hero)) return false
            return true
        }

        /**
         * Returns the secondary comparison role for hybrid dual-verdict notes when running in AUTO.
         * Preserves Priest's Healing vs Solo Damage check for all AUTO Priests, and extends
         * secondary-role checks to blank/ambiguous Paladin, Druid, Warrior, and Shaman heroes.
         */
        fun alternateHybridRole(
            hero: ForeverCharacter,
            primaryRole: GearScoreRole,
            intent: CharacterPlayIntent
        ): GearScoreRole? {
            if (intent != CharacterPlayIntent.AUTO) return null
            if (hero.wowClass == WowClass.PRIEST) {
                return if (primaryRole == GearScoreRole.HEALER) GearScoreRole.CASTER else GearScoreRole.HEALER
            }
            if (!isAmbiguousHybridRole(hero, intent)) return null
            return when (hero.wowClass) {
                WowClass.WARRIOR -> if (primaryRole == GearScoreRole.TANK) GearScoreRole.PHYSICAL else GearScoreRole.TANK
                WowClass.PALADIN, WowClass.DRUID, WowClass.SHAMAN ->
                    if (primaryRole == GearScoreRole.HEALER) GearScoreRole.PHYSICAL else GearScoreRole.HEALER
                else -> null
            }
        }

        fun resolveRoles(
            hero: ForeverCharacter,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
        ): List<GearScoreRole> {
            val canonicalSpec = ItemDisplayResolver.canonicalSpecName(hero.spec)
            return when (intent) {
                CharacterPlayIntent.HEALING -> {
                    if (hero.wowClass in setOf(WowClass.PRIEST, WowClass.SHAMAN, WowClass.DRUID, WowClass.PALADIN)) {
                        listOf(GearScoreRole.HEALER)
                    } else {
                        resolveAutoRoles(hero)
                    }
                }
                CharacterPlayIntent.SOLO_DAMAGE -> when (hero.wowClass) {
                    WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK -> listOf(GearScoreRole.CASTER)
                    WowClass.SHAMAN -> if (canonicalSpec.contains("Elemental", ignoreCase = true)) {
                        listOf(GearScoreRole.CASTER)
                    } else {
                        listOf(GearScoreRole.PHYSICAL)
                    }
                    WowClass.DRUID -> if (canonicalSpec.contains("Balance", ignoreCase = true)) {
                        listOf(GearScoreRole.CASTER)
                    } else {
                        listOf(GearScoreRole.PHYSICAL)
                    }
                    else -> listOf(GearScoreRole.PHYSICAL)
                }
                CharacterPlayIntent.TANK -> when (hero.wowClass) {
                    WowClass.WARRIOR, WowClass.PALADIN, WowClass.DRUID -> listOf(GearScoreRole.TANK)
                    else -> resolveAutoRoles(hero)
                }
                CharacterPlayIntent.AUTO -> resolveAutoRoles(hero)
            }
        }

        private fun resolveAutoRoles(hero: ForeverCharacter): List<GearScoreRole> {
            val canonicalSpec = ItemDisplayResolver.canonicalSpecName(hero.spec)
            if (hero.wowClass == WowClass.PRIEST) {
                return when {
                    canonicalSpec.contains("Shadow", ignoreCase = true) -> listOf(GearScoreRole.CASTER)
                    canonicalSpec.contains("Holy", ignoreCase = true) || canonicalSpec.contains("Disc", ignoreCase = true) ->
                        listOf(GearScoreRole.HEALER)
                    else -> listOf(GearScoreRole.HEALER, GearScoreRole.CASTER)
                }
            }
            return when {
                SimEngine.isHealerSpec(hero) -> listOf(GearScoreRole.HEALER)
                SimEngine.isCasterSpec(hero) -> listOf(GearScoreRole.CASTER)
                SimEngine.isTankSpec(hero) -> listOf(GearScoreRole.TANK)
                else -> listOf(GearScoreRole.PHYSICAL)
            }
        }

        fun talentRanksFingerprint(
            ranks: Map<Int, Int>,
            talentsAvailable: Boolean = ranks.isNotEmpty()
        ): String {
            if (!talentsAvailable) return ""
            val nonZero = ranks.entries
                .filter { it.value > 0 }
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}:${it.value}" }
            return if (nonZero.isEmpty()) "zero" else nonZero
        }

        fun scoringProfileKey(
            hero: ForeverCharacter,
            config: SimConfig,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
            talentRanks: Map<Int, Int> = emptyMap(),
            talentsAvailable: Boolean = talentRanks.isNotEmpty(),
            talentFingerprintOverride: String? = null,
            poisePackage: PoiseWeightPackage? = null,
            poiseSelection: CharacterPoiseSelection? = null,
            hasWandEquipped: Boolean = false,
            dualWielding: Boolean = false
        ): String {
            val rawSig = talentFingerprintOverride ?: talentRanksFingerprint(talentRanks, talentsAvailable)
            val talentSig = if (rawSig.isNotEmpty()) "|tal=$rawSig" else ""
            if (poisePackage != null && poiseSelection?.usePoiseWeights == true) {
                val scale = PoiseWeightsResolver.resolveScaleForCharacter(poisePackage, hero, intent, poiseSelection)
                if (scale != null) {
                    val hash = poisePackage.contentHash.take(12).ifBlank { "${poisePackage.addonVersion}-${poisePackage.defaultsRevision}" }
                    return "poise|v=${poisePackage.addonVersion}|rev=${poisePackage.defaultsRevision}|h=$hash|scale=${scale.key}|lvl=${hero.level}|wand=$hasWandEquipped|dw=$dualWielding$talentSig"
                }
            }
            val roles = resolveRoles(hero, intent)
            val isLeveling = effectiveLeveling(hero, config)
            val primaryProfile = GearScoringProfiles.resolve(hero, roles.first(), leveling = isLeveling)
            val roleList = roles.joinToString(",") { it.name }
            val tierSig = if (isLeveling && hero.wowClass != WowClass.SHAMAN && hero.wowClass != WowClass.PRIEST) {
                "|tier=${GearScoringProfiles.levelingTier(hero.level, isLeveling)}"
            } else ""
            return "v${primaryProfile.version}|${primaryProfile.id}|${intent.name}|$roleList|boss=${config.bossLevelDelta >= 3}|lvl=$isLeveling$tierSig$talentSig"
        }

        private fun normalizeTalentKey(name: String): String =
            name.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9äöüß]+"), " ").trim()

        fun forRole(
            hero: ForeverCharacter,
            config: SimConfig,
            role: GearScoreRole,
            ranks: Map<Int, Int>,
            talentsAvailable: Boolean = ranks.isNotEmpty(),
            talentNames: Map<String, Int> = emptyMap(),
            poisePackage: PoiseWeightPackage? = null,
            poiseSelection: CharacterPoiseSelection? = null,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
            hasWandEquipped: Boolean = false,
            dualWielding: Boolean = false,
            reportedMaxHealth: Double? = null,
            reportedArmor: Double? = null
        ): GearScore {
            if (poisePackage != null && poiseSelection?.usePoiseWeights == true) {
                val scale = PoiseWeightsResolver.resolveScaleForCharacter(poisePackage, hero, intent, poiseSelection)
                if (scale != null) {
                    val built = PoiseWeightsResolver.buildScoringConfig(
                        pkg = poisePackage,
                        scale = scale,
                        hero = hero,
                        ranksById = ranks,
                        talentNames = talentNames,
                        talentsAvailable = talentsAvailable || talentNames.isNotEmpty(),
                        hasWandEquipped = hasWandEquipped,
                        dualWielding = dualWielding,
                        reportedMaxHealth = reportedMaxHealth,
                        reportedArmor = reportedArmor
                    )
                    return GearScore(
                        profile = built.profile,
                        level = hero.level,
                        hitCap = built.hitCap,
                        mentalDexterity = 0,
                        mentalQuickness = 0,
                        maelstromWeapon = 0,
                        carefulAim = 0,
                        spiritualGuidance = 0,
                        talentsAvailable = talentsAvailable || talentNames.isNotEmpty(),
                        poiseContext = built.context
                    )
                }
            }
            val isLeveling = effectiveLeveling(hero, config)
            val profile = GearScoringProfiles.resolve(hero, role, leveling = isLeveling)
            val boss = config.bossLevelDelta >= 3
            val caster = role == GearScoreRole.CASTER
            val baseCap = if (caster && boss) 16.0 else if (caster) 6.0 else if (boss) 9.0 else 5.0
            val normalizedNames = if (talentNames.isNotEmpty()) {
                talentNames.entries.associate { (k, v) -> normalizeTalentKey(k) to v }
            } else {
                emptyMap()
            }
            val effectiveTalentsAvailable = talentsAvailable || normalizedNames.isNotEmpty()

            fun resolveRank(
                expectedClass: WowClass,
                max: Int,
                ids: IntArray = intArrayOf(),
                vararg names: String
            ): Int {
                if (hero.wowClass != expectedClass || !effectiveTalentsAvailable) return 0
                for (id in ids) {
                    val found = ranks[id]
                    if (found != null && found > 0) return found.coerceIn(0, max)
                }
                for (alias in names) {
                    val found = normalizedNames[normalizeTalentKey(alias)]
                    if (found != null && found > 0) return found.coerceIn(0, max)
                }
                return 0
            }

            // Shaman & Priest & existing IDs
            val mentalDexterity = resolveRank(WowClass.SHAMAN, 3, intArrayOf(TALENT_MENTAL_DEXTERITY), "Mental Dexterity", "Geistige Gewandtheit")
            val mentalQuickness = resolveRank(WowClass.SHAMAN, 2, intArrayOf(TALENT_MENTAL_QUICKNESS), "Mental Quickness", "Geistige Schnelligkeit")
            val maelstromWeapon = resolveRank(WowClass.SHAMAN, 5, intArrayOf(TALENT_MAELSTROM_WEAPON), "Maelstrom Weapon", "Waffe des Mahlstroms")
            val spiritualGuidance = resolveRank(WowClass.PRIEST, 5, intArrayOf(TALENT_SPIRITUAL_GUIDANCE), "Spiritual Guidance", "Geistige Führung")

            // Warrior
            val cruelty = resolveRank(WowClass.WARRIOR, 5, intArrayOf(12320, 12852, 12853, 12855, 12856), "Cruelty", "Grausamkeit")
            val impale = resolveRank(WowClass.WARRIOR, 2, intArrayOf(16493, 16494), "Impale", "Durchbohren")
            val defiance = resolveRank(WowClass.WARRIOR, 5, intArrayOf(12303, 12788, 12789, 12791, 12792), "Defiance", "Trotz")
            val anticipation = resolveRank(WowClass.WARRIOR, 5, intArrayOf(12297, 12750, 12751, 12752, 12753), "Anticipation", "Vorahnung")
            val tacticalMastery = resolveRank(WowClass.WARRIOR, 5, intArrayOf(12295, 12676, 12677, 12678, 12679), "Tactical Mastery", "Taktiker")

            // Paladin
            val championOfTheLight = resolveRank(WowClass.PALADIN, 3, intArrayOf(TALENT_CHAMPION_OF_THE_LIGHT), "Champion of the Light")
            val paladinPrecision = resolveRank(WowClass.PALADIN, 3, intArrayOf(20189, 20192, 20193), "Precision", "Präzision")
            val divineIntellect = resolveRank(WowClass.PALADIN, 5, intArrayOf(20257, 20258, 20259, 20260, 20261), "Divine Intellect", "Göttliche Weisheit")
            val conviction = resolveRank(WowClass.PALADIN, 5, intArrayOf(20117, 20118, 20119, 20120, 20121), "Conviction", "Überzeugung")
            val reckoning = resolveRank(WowClass.PALADIN, 5, intArrayOf(20177, 20179, 20181, 20180, 20182), "Reckoning", "Abrechnung")

            // Hunter
            val carefulAim = resolveRank(WowClass.HUNTER, 5, intArrayOf(TALENT_CAREFUL_AIM), "Careful Aim", "Sorgfältiges Zielen")
            val surefooted = resolveRank(WowClass.HUNTER, 3, intArrayOf(19290, 19294, 24283), "Surefooted", "Sicherer Stand")
            val mortalShots = resolveRank(WowClass.HUNTER, 5, intArrayOf(19485, 19487, 19488, 19489, 19490), "Mortal Shots", "Todbringende Schüsse")
            val lethalShots = resolveRank(WowClass.HUNTER, 5, intArrayOf(19426, 19427, 19429, 19430, 19431), "Lethal Shots", "Tödliche Schüsse")

            // Mage
            val elementalPrecision = resolveRank(WowClass.MAGE, 3, intArrayOf(29438, 29439, 29440), "Elemental Precision", "Elementare Präzision")
            val arcaneMind = resolveRank(WowClass.MAGE, 5, intArrayOf(11232, 12500, 12501, 12502, 12503), "Arcane Mind", "Arkaner Geist")
            val ignite = resolveRank(WowClass.MAGE, 5, intArrayOf(11119, 11120, 12846, 12847, 12848), "Ignite", "Entzünden")
            val iceShards = resolveRank(WowClass.MAGE, 5, intArrayOf(11207, 12672, 15047, 15052, 15053), "Ice Shards", "Eissplitter")

            // Warlock
            val suppression = resolveRank(WowClass.WARLOCK, 5, intArrayOf(18174, 18175, 18176, 18177, 18178), "Suppression", "Unterdrückung")
            val demonicEmbrace = resolveRank(WowClass.WARLOCK, 5, intArrayOf(18697, 18698, 18699, 18700, 18701), "Demonic Embrace", "Dämonische Umarmung")
            val ruin = resolveRank(WowClass.WARLOCK, 1, intArrayOf(17959), "Ruin", "Verderben")
            val devastation = resolveRank(WowClass.WARLOCK, 5, intArrayOf(18130, 18131, 18132, 18133, 18134), "Devastation", "Verwüstung")

            // Druid
            val livingSpirit = resolveRank(WowClass.DRUID, 3, intArrayOf(TALENT_LIVING_SPIRIT), "Living Spirit", "Lebendiger Geist")
            val heartOfTheWild = resolveRank(WowClass.DRUID, 5, intArrayOf(17003, 17004, 17005, 17006, 24894), "Heart of the Wild", "Herz der Wildnis")
            val naturalWeapons = resolveRank(WowClass.DRUID, 5, intArrayOf(16902, 16903, 16904, 16905, 16906), "Natural Weapons", "Natürliche Waffen")
            val thickHide = resolveRank(WowClass.DRUID, 5, intArrayOf(16929, 16930, 16931, 16932, 16933), "Thick Hide", "Dickes Fell")
            val moonfury = resolveRank(WowClass.DRUID, 5, intArrayOf(16896, 16897, 16899, 16900, 16901), "Moonfury", "Mondfuror")

            // Rogue
            val roguePrecision = resolveRank(WowClass.ROGUE, 5, intArrayOf(13705, 13843, 13844, 13845, 13846), "Precision", "Präzision")
            val weaponExpertise = resolveRank(WowClass.ROGUE, 2, intArrayOf(30919, 30920), "Weapon Expertise", "Waffenexperte")
            val lethality = resolveRank(WowClass.ROGUE, 5, intArrayOf(14128, 14132, 14135, 14136, 14137), "Lethality", "Tödlichkeit")
            val malice = resolveRank(WowClass.ROGUE, 5, intArrayOf(14138, 14139, 14140, 14141, 14142), "Malice", "Tücke")

            val hitReduction = when (hero.wowClass) {
                WowClass.PALADIN -> if (role != GearScoreRole.HEALER) paladinPrecision * 1.0 else 0.0
                WowClass.HUNTER -> surefooted * 1.0
                WowClass.MAGE -> elementalPrecision * 2.0
                WowClass.WARLOCK -> suppression * 2.0
                WowClass.ROGUE -> roguePrecision * 1.0
                else -> 0.0
            }
            val effectiveCap = (baseCap - hitReduction).coerceAtLeast(0.0)

            return GearScore(
                profile = profile,
                level = hero.level,
                hitCap = effectiveCap,
                mentalDexterity = mentalDexterity,
                mentalQuickness = mentalQuickness,
                maelstromWeapon = maelstromWeapon,
                carefulAim = carefulAim,
                spiritualGuidance = spiritualGuidance,
                talentsAvailable = effectiveTalentsAvailable,
                championOfTheLight = championOfTheLight,
                livingSpirit = livingSpirit,
                cruelty = cruelty,
                impale = impale,
                defiance = defiance,
                anticipation = anticipation,
                tacticalMastery = tacticalMastery,
                paladinPrecision = paladinPrecision,
                divineIntellect = divineIntellect,
                conviction = conviction,
                reckoning = reckoning,
                surefooted = surefooted,
                mortalShots = mortalShots,
                lethalShots = lethalShots,
                elementalPrecision = elementalPrecision,
                arcaneMind = arcaneMind,
                ignite = ignite,
                iceShards = iceShards,
                suppression = suppression,
                demonicEmbrace = demonicEmbrace,
                ruin = ruin,
                devastation = devastation,
                heartOfTheWild = heartOfTheWild,
                naturalWeapons = naturalWeapons,
                thickHide = thickHide,
                moonfury = moonfury,
                roguePrecision = roguePrecision,
                weaponExpertise = weaponExpertise,
                lethality = lethality,
                malice = malice
            )
        }

        fun forCharacter(
            hero: ForeverCharacter,
            config: SimConfig,
            ranks: Map<Int, Int>,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
            talentsAvailable: Boolean = ranks.isNotEmpty(),
            talentNames: Map<String, Int> = emptyMap(),
            poisePackage: PoiseWeightPackage? = null,
            poiseSelection: CharacterPoiseSelection? = null,
            hasWandEquipped: Boolean = false,
            dualWielding: Boolean = false,
            reportedMaxHealth: Double? = null,
            reportedArmor: Double? = null
        ): GearScore {
            val primaryRole = resolveRoles(hero, intent).first()
            return forRole(
                hero = hero,
                config = config,
                role = primaryRole,
                ranks = ranks,
                talentsAvailable = talentsAvailable,
                talentNames = talentNames,
                poisePackage = poisePackage,
                poiseSelection = poiseSelection,
                intent = intent,
                hasWandEquipped = hasWandEquipped,
                dualWielding = dualWielding,
                reportedMaxHealth = reportedMaxHealth,
                reportedArmor = reportedArmor
            )
        }
    }
}

/**
 * A level-appropriate What-If slot preview candidate.
 * [isSoon] is true when the item requires 1..[maxSoonLevels] above the character's current level.
 */
data class WhatIfSlotCandidate(
    val item: CatalogItem,
    val isSoon: Boolean,
    val explanation: GearSwapExplanation?
)

/**
 * Filters catalog items for the What-If Slot Preview to a sensible window around [character.level]:
 * - Matches slot (including interchangeable ring/trinket slots), class, and faction, excluding the
 *   currently equipped item in [slot].
 * - Keeps items equippable now (`requiredLevel <= character.level`) and up to `+[maxSoonLevels]`
 *   above the character's level (badged `isSoon = true`); drops anything higher.
 * - Drops obsolete low-level items that are far below the character's level or current slot item
 *   level (`[lowLevelBuffer]`), unless they represent a genuine positive score upgrade over the
 *   character's worn item (`totalDeltaPoints > 0.05`).
 */
internal fun filterWhatIfSlotCandidates(
    character: ForeverCharacter,
    slot: GearSlot,
    scorer: GearScore,
    currentHit: Double?,
    maxSoonLevels: Int = 2,
    lowLevelBuffer: Int = 12,
    catalog: List<CatalogItem> = ForeverCatalog.gearCatalog
): List<WhatIfSlotCandidate> {
    val equippedBySlot = character.equippedItems.associateBy { it.slot }
    val equipped = equippedBySlot[slot]
    val resolvedEquipped = equipped?.let { GearUpgradeBrowser.resolveEquippedSlot(it, scorer = scorer) }
    val mainHandIsTwoHanded = GearUpgradeBrowser.isMainHandTwoHanded(equippedBySlot)
    if (resolvedEquipped?.isEffectOnlyOrUnknown == true) return emptyList()
    val offHand = equippedBySlot[GearSlot.OFF_HAND]
    val resolvedOffHand = offHand?.let { GearUpgradeBrowser.resolveEquippedSlot(it, scorer = scorer) }
    val equippedIlvl = equipped?.itemLevel ?: 0
    val minCharWindowLevel = (character.level - lowLevelBuffer).coerceAtLeast(1)
    val maxAllowedReqLevel = (character.level + maxSoonLevels).coerceAtMost(60)

    return catalog
        .asSequence()
        .map { GearUpgradeBrowser.withSuitedHitAndCrit(it, scorer) }
        .filter { item ->
            val slotMatches = when (slot) {
                GearSlot.FINGER1, GearSlot.FINGER2 -> item.slot == GearSlot.FINGER1 || item.slot == GearSlot.FINGER2
                GearSlot.TRINKET1, GearSlot.TRINKET2 -> item.slot == GearSlot.TRINKET1 || item.slot == GearSlot.TRINKET2
                else -> item.slot == slot
            }
            val equipCheckLevel = maxOf(character.level, item.requiredLevel)
            val armorOk = item.armorType == null ||
                ClassEquipmentRules.canEquipArmor(character.wowClass, equipCheckLevel, item.armorType)
            val weaponOk = item.weaponType == null || if (slot == GearSlot.OFF_HAND) {
                ClassEquipmentRules.canEquipOffHand(
                    character.wowClass,
                    equipCheckLevel,
                    item.weaponType,
                    mainHandIsTwoHanded = mainHandIsTwoHanded
                )
            } else {
                ClassEquipmentRules.canEquipWeapon(character.wowClass, item.weaponType)
            }
            val standaloneOffHandBlocked = slot == GearSlot.OFF_HAND && mainHandIsTwoHanded
            val twoHandBlockedByUnknownOffHand = slot == GearSlot.MAIN_HAND &&
                GearUpgradeBrowser.isTwoHandedWeapon(item) &&
                resolvedOffHand?.isEffectOnlyOrUnknown == true
            val relicOk = ClassEquipmentRules.matchesClassRelicOrRanged(character.wowClass, item)
            slotMatches &&
                !standaloneOffHandBlocked &&
                !twoHandBlockedByUnknownOffHand &&
                character.wowClass in item.suitableClasses &&
                (item.factionOnly == null || item.factionOnly == character.faction) &&
                item.itemId != equipped?.itemId &&
                item.requiredLevel <= maxAllowedReqLevel &&
                armorOk &&
                weaponOk &&
                relicOk
        }
        .mapNotNull { item ->
            val isSoon = item.requiredLevel > character.level
            val displacedOffHand = if (slot == GearSlot.MAIN_HAND && GearUpgradeBrowser.isTwoHandedWeapon(item)) {
                resolvedOffHand?.stats
            } else {
                null
            }
            val explanation = scorer.explainSwap(
                old = resolvedEquipped?.stats ?: CharacterStats(),
                new = item.stats,
                currentHit = currentHit,
                slot = slot,
                oldSpeed = resolvedEquipped?.weaponSpeedSec ?: 0.0,
                newSpeed = item.weaponSpeedSec ?: 0.0,
                displacedOffHand = displacedOffHand
            )
            val delta = explanation?.totalDeltaPoints ?: 0.0
            val effectiveLevel = maxOf(item.requiredLevel, item.itemLevel)
            val farBelowCharacter = effectiveLevel < minCharWindowLevel
            val farBelowEquipped = equippedIlvl > 0 && item.itemLevel > 0 && item.itemLevel < (equippedIlvl - lowLevelBuffer)
            val isRealUpgradeOverWorn = equipped != null && delta > 0.05
            if ((farBelowCharacter || farBelowEquipped) && !isRealUpgradeOverWorn) {
                return@mapNotNull null
            }
            WhatIfSlotCandidate(
                item = item.copy(slot = slot),
                isSoon = isSoon,
                explanation = explanation
            )
        }
        .sortedWith(
            compareBy<WhatIfSlotCandidate> { it.isSoon }
                .thenByDescending { it.explanation?.totalDeltaPoints ?: Double.NEGATIVE_INFINITY }
                .thenByDescending { it.item.itemLevel }
                .thenBy { it.item.name }
        )
        .toList()
}

internal const val WHATIF_RECOMMENDED_LIMIT = 8
internal const val WHATIF_MIN_DISPLAYED_UPGRADE_PTS = 0.05

internal data class WhatIfSlotPartition(
    val recommended: List<WhatIfSlotCandidate>,
    val otherItems: List<WhatIfSlotCandidate>
)

/**
 * Splits What-If candidates into:
 * - [WhatIfSlotPartition.recommended]: equippable now (`!isSoon`), hit-verified (`explanation != null`),
 *   and strictly positive above formatting threshold (`>= +0.05 pts`, so it never renders `+0.0` or negative),
 *   filtered BEFORE applying [limit].
 * - [WhatIfSlotPartition.otherItems]: downgrades, sidegrades, hit-unknowns, Soon items, and any overflow
 *   for the secondary "Compare other items" drawer.
 */
internal fun partitionWhatIfSlotCandidates(
    candidates: List<WhatIfSlotCandidate>,
    limit: Int = WHATIF_RECOMMENDED_LIMIT
): WhatIfSlotPartition {
    val eligiblePositive = candidates.filter { entry ->
        !entry.isSoon &&
            entry.explanation != null &&
            entry.explanation.totalDeltaPoints >= WHATIF_MIN_DISPLAYED_UPGRADE_PTS
    }
    val recommended = eligiblePositive.take(limit.coerceAtLeast(0))
    val recommendedIds = recommended.mapTo(mutableSetOf()) { it.item.itemId }
    val otherItems = candidates.filter { it.item.itemId !in recommendedIds }
    return WhatIfSlotPartition(recommended = recommended, otherItems = otherItems)
}

/**
 * Pure raw stat delta lines `(new - old)` in item units (never mixed with point weights),
 * for swap comparison headers.
 */
fun computeRawStatDeltaLines(
    old: CharacterStats,
    new: CharacterStats,
    slot: GearSlot? = null
): List<String> = buildList {
    fun formatSigned(delta: Double): String {
        val rounded = kotlin.math.round(delta)
        return if (kotlin.math.abs(delta - rounded) < 0.05) {
            "%+d".format(Locale.US, rounded.toInt())
        } else {
            "%+.1f".format(Locale.US, delta)
        }
    }
    fun addDelta(delta: Double, label: String, isPercent: Boolean = false) {
        if (kotlin.math.abs(delta) < 0.05) return
        val num = if (isPercent) "${"%+.1f".format(Locale.US, delta)}%" else formatSigned(delta)
        add("$num $label")
    }

    val weaponLabel = if (slot == GearSlot.RANGED) "Wand / Ranged DPS" else "Weapon DPS"
    if (kotlin.math.abs(new.weaponDps - old.weaponDps) >= 0.05) {
        add("${"%+.1f".format(Locale.US, new.weaponDps - old.weaponDps)} $weaponLabel")
    }
    addDelta(new.strength - old.strength, "Strength")
    addDelta(new.agility - old.agility, "Agility")
    addDelta(new.stamina - old.stamina, "Stamina")
    addDelta(new.intellect - old.intellect, "Intellect")
    addDelta(new.spirit - old.spirit, "Spirit")
    addDelta(new.attackPower - old.attackPower, "Attack Power")
    addDelta(new.spellPower - old.spellPower, "Spell Power")
    addDelta(new.healingPower - old.healingPower, "Healing Power")
    addDelta(new.hitPct - old.hitPct, "Hit", isPercent = true)
    addDelta(new.critPct - old.critPct, "Crit", isPercent = true)
    addDelta(new.hastePct - old.hastePct, "Haste", isPercent = true)
    addDelta(new.mp5 - old.mp5, "MP5")
    addDelta(new.armor - old.armor, "Armor")
    addDelta(new.defense - old.defense, "Defense")
    addDelta(new.dodgePct - old.dodgePct, "Dodge", isPercent = true)
    addDelta(new.parryPct - old.parryPct, "Parry", isPercent = true)
    addDelta(new.blockPct - old.blockPct, "Block", isPercent = true)
    addDelta(new.blockValue - old.blockValue, "Block Value")
}


