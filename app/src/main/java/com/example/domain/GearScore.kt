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

    fun resolve(
        hero: ForeverCharacter,
        role: GearScoreRole,
        leveling: Boolean = hero.level < 60
    ): GearScoringProfile {
        val spec = effectiveSpec(hero)
        return when (hero.wowClass) {
            // Preserved calibrated Shaman baseline (Elemental, Enhancement, Restoration)
            WowClass.SHAMAN -> when (role) {
                GearScoreRole.HEALER -> GearScoringProfile(
                    id = "shaman_restoration",
                    displayName = "Shaman · Healing",
                    role = GearScoreRole.HEALER,
                    baseWeights = if (leveling) defaultHealer.copy(stamina = 0.25, mp5 = 2.2) else defaultHealer,
                    assumptionsNote = "Poise · Shaman Restoration: Healing, Int, Spirit & MP5 in points (not HPS)."
                )
                GearScoreRole.CASTER -> GearScoringProfile(
                    id = "shaman_elemental",
                    displayName = "Shaman · Elemental",
                    role = GearScoreRole.CASTER,
                    baseWeights = if (leveling) defaultCaster.copy(spirit = 0.40, mp5 = 0.85, stamina = 0.25) else defaultCaster,
                    assumptionsNote = "Poise · Shaman Elemental: Spell Power, Crit, Haste & Hit in points (not DPS)."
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
                role == GearScoreRole.TANK || (role != GearScoreRole.PHYSICAL && spec.equals("Protection", ignoreCase = true)) -> GearScoringProfile(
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
            WowClass.PALADIN -> when {
                role == GearScoreRole.HEALER || (role != GearScoreRole.TANK && spec.equals("Holy", ignoreCase = true)) -> GearScoringProfile(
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
                role == GearScoreRole.TANK || (role != GearScoreRole.PHYSICAL && role != GearScoreRole.HEALER && spec.equals("Protection", ignoreCase = true)) -> GearScoringProfile(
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
            WowClass.DRUID -> when {
                role == GearScoreRole.HEALER || (role != GearScoreRole.TANK && role != GearScoreRole.CASTER && spec.equals("Restoration", ignoreCase = true)) -> GearScoringProfile(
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
                role == GearScoreRole.CASTER || spec.equals("Balance", ignoreCase = true) -> GearScoringProfile(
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
                role == GearScoreRole.TANK -> GearScoringProfile(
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
    }
}

/** Maru's relative item preferences. A point is a ranking unit, not a combat output. */
internal class GearScore(
    val profile: GearScoringProfile,
    private val level: Int,
    private val hitCap: Double,
    val mentalDexterity: Int,
    val mentalQuickness: Int,
    val maelstromWeapon: Int,
    val carefulAim: Int,
    val spiritualGuidance: Int,
    val talentsAvailable: Boolean = false,
    val championOfTheLight: Int = 0,
    val livingSpirit: Int = 0
) {
    private val weights: CharacterStats get() = profile.baseWeights
    val role: GearScoreRole get() = profile.role

    /**
     * Compares incremental stat changes `(new - old)` in relative ranking points.
     * Never adds character sheet totals (e.g. Armory AP) to avoid double-counting equipped stats.
     */
    fun compare(
        old: CharacterStats,
        new: CharacterStats,
        currentHit: Double?,
        slot: GearSlot? = null,
        oldSpeed: Double = 0.0,
        newSpeed: Double = 0.0
    ): List<Pair<String, Double>>? {
        val hitChange = new.hitPct - old.hitPct
        if (weights.hitPct > 0 && hitChange != 0.0 && currentHit == null) return null
        val hit = currentHit ?: 0.0
        val usableHit = (hit + hitChange).coerceIn(0.0, hitCap) - hit.coerceIn(0.0, hitCap)

        // Maelstrom Weapon (134202): biggest jump at rank 1 (instant LB unlock), smaller gains 2-5/5.
        val maelstromSpBonus = if (talentsAvailable && maelstromWeapon > 0 && profile.id == "shaman_enhancement") {
            listOf(0.0, 0.08, 0.10, 0.12, 0.14, 0.16)[maelstromWeapon.coerceIn(0, 5)]
        } else 0.0
        val effectiveSpWeight = weights.spellPower + maelstromSpBonus

        // Mental Dexterity (134216): 33%/66%/100% Int -> AP. Mental Quickness (134205): 15%/30% Int -> SP+Heal.
        // Champion of the Light (Paladin): 20%/40%/60% Int -> Spell Power.
        val intWeight = weights.intellect +
            0.20 * carefulAim * weights.attackPower +
            listOf(0.0, 0.33, 0.66, 1.0)[mentalDexterity] * weights.attackPower +
            0.15 * mentalQuickness * (effectiveSpWeight + weights.healingPower) +
            0.20 * championOfTheLight * effectiveSpWeight

        // Spiritual Guidance (135383): up to 25% Spirit -> Healing/Spell power.
        // Living Spirit (Druid): +5%/10%/15% Spirit value.
        val spiritWeight = weights.spirit * (1.0 + 0.05 * livingSpirit) +
            0.05 * spiritualGuidance * weights.healingPower +
            listOf(0.0, 0.01, 0.03, 0.05, 0.06, 0.08)[spiritualGuidance] * effectiveSpWeight

        val isWandSwap = slot == GearSlot.RANGED && profile.wandDpsWeight > 0.0
        val weaponDpsLabel = if (isWandSwap) "Wand DPS" else "Weapon DPS"
        val weaponDpsWeight = when {
            isWandSwap -> profile.wandDpsWeight
            slot == GearSlot.OFF_HAND -> weights.weaponDps * 0.5
            else -> weights.weaponDps
        }

        val entries = mutableListOf(
            "Strength" to (new.strength - old.strength) * weights.strength,
            "Agility" to (new.agility - old.agility) * weights.agility,
            "Stamina" to (new.stamina - old.stamina) * weights.stamina,
            "Intellect" to (new.intellect - old.intellect) * intWeight,
            "Spirit" to (new.spirit - old.spirit) * spiritWeight,
            "Attack power" to (new.attackPower - old.attackPower) * weights.attackPower,
            "Spell damage" to (new.spellPower - old.spellPower) * effectiveSpWeight,
            "Healing" to (new.healingPower - old.healingPower) * weights.healingPower,
            "Hit (cap ${hitCap}%)" to usableHit * weights.hitPct,
            "Crit" to (new.critPct - old.critPct) * weights.critPct,
            "Haste" to (new.hastePct - old.hastePct) * weights.hastePct,
            "MP5" to (new.mp5 - old.mp5) * weights.mp5,
            "Armor" to (new.armor - old.armor) * weights.armor,
            "Defense" to (new.defense - old.defense) * weights.defense,
            "Dodge" to (new.dodgePct - old.dodgePct) * weights.dodgePct,
            "Parry" to (new.parryPct - old.parryPct) * weights.parryPct,
            "Block" to (new.blockPct - old.blockPct) * weights.blockPct,
            "Block value" to (new.blockValue - old.blockValue) * weights.blockValue,
            weaponDpsLabel to (new.weaponDps - old.weaponDps) * weaponDpsWeight
        )

        if (slot == GearSlot.MAIN_HAND && profile.slowMainHandFactor > 0.0 && (oldSpeed > 0.0 || newSpeed > 0.0)) {
            val oldHit = old.weaponDps * oldSpeed
            val newHit = new.weaponDps * newSpeed
            val hitGain = profile.slowMainHandFactor * (newHit - oldHit)
            if (hitGain != 0.0) {
                entries += "Main-hand hit damage" to hitGain
            }
        }

        if (slot == GearSlot.RANGED && profile.slowRangedFactor > 0.0 && (oldSpeed > 0.0 || newSpeed > 0.0)) {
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
        newSpeed: Double = 0.0
    ): GearSwapExplanation? {
        val breakdown = compare(old, new, currentHit, slot, oldSpeed, newSpeed) ?: return null
        val totalDelta = breakdown.sumOf { it.second }
        val hitBeforeOld = currentHit?.let { (it - old.hitPct).coerceAtLeast(0.0) } ?: 0.0
        val equippedScore = scoreItem(
            stats = old,
            currentHit = hitBeforeOld,
            slot = slot,
            speed = oldSpeed
        )
        val candidateScore = (equippedScore + totalDelta).coerceAtLeast(0.0)
        val gainPercent = computeGainPercent(equippedScore, candidateScore)
        val wandDelta = new.weaponDps - old.weaponDps
        val ignoredWand = if (slot == GearSlot.RANGED && profile.wandDpsWeight == 0.0 && wandDelta != 0.0) {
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
            hitPct = if (currentHit != null) 1.0 else 0.0, critPct = 1.0, hastePct = 1.0
        )
        val base = compare(CharacterStats(), unit, currentHit).orEmpty().toMutableList()
        if (profile.wandDpsWeight > 0.0) {
            base += "Wand DPS" to profile.wandDpsWeight
        }
        return base.sortedByDescending { kotlin.math.abs(it.second) }
    }

    /**
     * Distinguishes "talent ranks unavailable" (Armory returned no talent trees) from
     * "confirmed 0 points" (Armory returned talent trees with 0 invested in this talent).
     */
    fun talentDisclosure(hero: ForeverCharacter): String? = when (hero.wowClass) {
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
            carefulAim == 0 -> "Careful Aim 0/5 (confirmed)"
            else -> "Careful Aim $carefulAim/5"
        }
        else -> null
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

        fun scoringProfileKey(
            hero: ForeverCharacter,
            config: SimConfig,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
        ): String {
            val roles = resolveRoles(hero, intent)
            val isLeveling = effectiveLeveling(hero, config)
            val primaryProfile = GearScoringProfiles.resolve(hero, roles.first(), leveling = isLeveling)
            val roleList = roles.joinToString(",") { it.name }
            return "v${primaryProfile.version}|${primaryProfile.id}|${intent.name}|$roleList|boss=${config.bossLevelDelta >= 3}|lvl=$isLeveling"
        }

        fun forRole(
            hero: ForeverCharacter,
            config: SimConfig,
            role: GearScoreRole,
            ranks: Map<Int, Int>,
            talentsAvailable: Boolean = ranks.isNotEmpty()
        ): GearScore {
            val isLeveling = effectiveLeveling(hero, config)
            val profile = GearScoringProfiles.resolve(hero, role, leveling = isLeveling)
            val boss = config.bossLevelDelta >= 3
            val caster = role == GearScoreRole.CASTER
            val cap = if (caster && boss) 16.0 else if (caster) 6.0 else if (boss) 9.0 else 5.0
            fun shamanRank(id: Int, max: Int) = if (hero.wowClass == WowClass.SHAMAN && talentsAvailable) {
                (ranks[id] ?: 0).coerceIn(0, max)
            } else 0
            val carefulAim = if (hero.wowClass == WowClass.HUNTER && talentsAvailable) {
                (ranks[TALENT_CAREFUL_AIM] ?: 0).coerceIn(0, 5)
            } else 0
            val spiritualGuidance = if (hero.wowClass == WowClass.PRIEST && talentsAvailable) {
                (ranks[TALENT_SPIRITUAL_GUIDANCE] ?: 0).coerceIn(0, 5)
            } else 0
            val championOfTheLight = if (hero.wowClass == WowClass.PALADIN && talentsAvailable) {
                (ranks[TALENT_CHAMPION_OF_THE_LIGHT] ?: 0).coerceIn(0, 3)
            } else 0
            val livingSpirit = if (hero.wowClass == WowClass.DRUID && talentsAvailable) {
                (ranks[TALENT_LIVING_SPIRIT] ?: 0).coerceIn(0, 3)
            } else 0
            return GearScore(
                profile = profile,
                level = hero.level,
                hitCap = cap,
                mentalDexterity = shamanRank(TALENT_MENTAL_DEXTERITY, 3),
                mentalQuickness = shamanRank(TALENT_MENTAL_QUICKNESS, 2),
                maelstromWeapon = shamanRank(TALENT_MAELSTROM_WEAPON, 5),
                carefulAim = carefulAim,
                spiritualGuidance = spiritualGuidance,
                talentsAvailable = talentsAvailable,
                championOfTheLight = championOfTheLight,
                livingSpirit = livingSpirit
            )
        }

        fun forCharacter(
            hero: ForeverCharacter,
            config: SimConfig,
            ranks: Map<Int, Int>,
            intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
            talentsAvailable: Boolean = ranks.isNotEmpty()
        ): GearScore {
            val primaryRole = resolveRoles(hero, intent).first()
            return forRole(hero, config, primaryRole, ranks, talentsAvailable)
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
    val equipped = character.equippedItems.firstOrNull { it.slot == slot }
    val equippedIlvl = equipped?.itemLevel ?: 0
    val minCharWindowLevel = (character.level - lowLevelBuffer).coerceAtLeast(1)
    val maxAllowedReqLevel = (character.level + maxSoonLevels).coerceAtMost(60)

    return catalog
        .asSequence()
        .filter { item ->
            val slotMatches = when (slot) {
                GearSlot.FINGER1, GearSlot.FINGER2 -> item.slot == GearSlot.FINGER1 || item.slot == GearSlot.FINGER2
                GearSlot.TRINKET1, GearSlot.TRINKET2 -> item.slot == GearSlot.TRINKET1 || item.slot == GearSlot.TRINKET2
                else -> item.slot == slot
            }
            slotMatches &&
                character.wowClass in item.suitableClasses &&
                (item.factionOnly == null || item.factionOnly == character.faction) &&
                item.itemId != equipped?.itemId &&
                item.requiredLevel <= maxAllowedReqLevel
        }
        .mapNotNull { item ->
            val isSoon = item.requiredLevel > character.level
            val explanation = scorer.explainSwap(
                old = equipped?.stats ?: CharacterStats(),
                new = item.stats,
                currentHit = currentHit,
                slot = slot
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
}


