package com.example.domain

import java.util.Locale

enum class ArmorType {
    CLOTH,
    LEATHER,
    MAIL,
    PLATE,
    SHIELD,
    MISC;

    companion object {
        fun fromSubclass(raw: String?): ArmorType? {
            val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            return when {
                clean.isBlank() -> null
                clean.contains("cloth") || clean.contains("stoff") -> CLOTH
                clean.contains("leather") || clean.contains("leder") -> LEATHER
                clean.contains("mail") || clean.contains("schwere") || clean.contains("kette") -> MAIL
                clean.contains("plate") || clean.contains("platte") -> PLATE
                clean.contains("shield") || clean.contains("schild") -> SHIELD
                clean.contains("misc") || clean.contains("cloak") || clean.contains("ring") ||
                    clean.contains("neck") || clean.contains("trinket") || clean.contains("idol") ||
                    clean.contains("libram") || clean.contains("totem") -> MISC
                else -> null
            }
        }
    }
}

enum class WeaponType {
    ONE_HAND_SWORD,
    TWO_HAND_SWORD,
    ONE_HAND_AXE,
    TWO_HAND_AXE,
    ONE_HAND_MACE,
    TWO_HAND_MACE,
    DAGGER,
    FIST_WEAPON,
    POLEARM,
    STAFF,
    BOW,
    CROSSBOW,
    GUN,
    THROWN,
    WAND,
    SHIELD,
    HELD_IN_OFF_HAND;

    val isTwoHanded: Boolean
        get() = this in setOf(TWO_HAND_SWORD, TWO_HAND_AXE, TWO_HAND_MACE, POLEARM, STAFF)

    val isRangedPhysical: Boolean
        get() = this in setOf(BOW, CROSSBOW, GUN, THROWN)

    companion object {
        fun fromSubclass(raw: String?, inventoryType: Int = 0): WeaponType? {
            if (inventoryType == 14) return SHIELD
            if (inventoryType == 23) return HELD_IN_OFF_HAND
            val clean = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
            val twoHand = inventoryType == 17 ||
                clean.contains("two-hand") || clean.contains("two hand") || clean.contains("2h") || clean.contains("zweihand")
            return when {
                clean.contains("wand") || clean.contains("zauberstab") -> WAND
                clean.contains("crossbow") || clean.contains("armbrust") -> CROSSBOW
                clean.contains("bow") || clean.contains("bogen") -> BOW
                clean.contains("gun") || clean.contains("schusswaffe") -> GUN
                clean.contains("thrown") || clean.contains("wurfwaffe") -> THROWN
                clean.contains("dagger") || clean.contains("dolch") -> DAGGER
                clean.contains("fist") || clean.contains("faustwaffe") -> FIST_WEAPON
                clean.contains("polearm") || clean.contains("stangenwaffe") -> POLEARM
                clean.contains("staff") || clean.contains("staves") || clean.contains("stab") -> STAFF
                clean.contains("shield") || clean.contains("schild") -> SHIELD
                clean.contains("sword") || clean.contains("schwert") ->
                    if (twoHand) TWO_HAND_SWORD else ONE_HAND_SWORD
                clean.contains("axe") || clean.contains("axt") ->
                    if (twoHand) TWO_HAND_AXE else ONE_HAND_AXE
                clean.contains("mace") || clean.contains("streitkolben") ->
                    if (twoHand) TWO_HAND_MACE else ONE_HAND_MACE
                else -> null
            }
        }
    }
}

/**
 * Authoritative WoW Classic / Forever 9-class equipment rules:
 * - Level-gated armor proficiency (Leather 1-39 -> Mail 40+ for Hunter/Shaman; Mail 1-39 -> Plate 40+ for Warrior/Paladin)
 * - Class weapon, shield, wand, ranged, and off-hand/dual-wield proficiencies
 * - Default leveling spec fallback for unspec'd or low-level characters
 */
object ClassEquipmentRules {

    fun highestArmorProficiency(wowClass: WowClass, level: Int): ArmorType = when (wowClass) {
        WowClass.MAGE, WowClass.PRIEST, WowClass.WARLOCK -> ArmorType.CLOTH
        WowClass.ROGUE, WowClass.DRUID -> ArmorType.LEATHER
        WowClass.HUNTER, WowClass.SHAMAN -> if (level >= 40) ArmorType.MAIL else ArmorType.LEATHER
        WowClass.WARRIOR, WowClass.PALADIN -> if (level >= 40) ArmorType.PLATE else ArmorType.MAIL
    }

    fun canEquipArmor(wowClass: WowClass, level: Int, armorType: ArmorType): Boolean = when (armorType) {
        ArmorType.MISC, ArmorType.CLOTH -> true
        ArmorType.LEATHER -> wowClass !in setOf(WowClass.MAGE, WowClass.PRIEST, WowClass.WARLOCK)
        ArmorType.MAIL -> when (wowClass) {
            WowClass.WARRIOR, WowClass.PALADIN -> true
            WowClass.HUNTER, WowClass.SHAMAN -> level >= 40
            else -> false
        }
        ArmorType.PLATE -> wowClass in setOf(WowClass.WARRIOR, WowClass.PALADIN) && level >= 40
        ArmorType.SHIELD -> wowClass in setOf(WowClass.WARRIOR, WowClass.PALADIN, WowClass.SHAMAN)
    }

    fun canEquipWeapon(wowClass: WowClass, weaponType: WeaponType): Boolean {
        if (weaponType == WeaponType.HELD_IN_OFF_HAND) return true
        if (weaponType == WeaponType.SHIELD) {
            return wowClass in setOf(WowClass.WARRIOR, WowClass.PALADIN, WowClass.SHAMAN)
        }
        return when (wowClass) {
            WowClass.WARRIOR -> weaponType != WeaponType.WAND
            WowClass.PALADIN -> weaponType in setOf(
                WeaponType.ONE_HAND_SWORD, WeaponType.TWO_HAND_SWORD,
                WeaponType.ONE_HAND_AXE, WeaponType.TWO_HAND_AXE,
                WeaponType.ONE_HAND_MACE, WeaponType.TWO_HAND_MACE,
                WeaponType.POLEARM
            )
            WowClass.HUNTER -> weaponType in setOf(
                WeaponType.ONE_HAND_AXE, WeaponType.TWO_HAND_AXE,
                WeaponType.ONE_HAND_SWORD, WeaponType.TWO_HAND_SWORD,
                WeaponType.DAGGER, WeaponType.FIST_WEAPON,
                WeaponType.POLEARM, WeaponType.STAFF,
                WeaponType.BOW, WeaponType.CROSSBOW, WeaponType.GUN, WeaponType.THROWN
            )
            WowClass.ROGUE -> weaponType in setOf(
                WeaponType.DAGGER, WeaponType.ONE_HAND_SWORD,
                WeaponType.ONE_HAND_MACE, WeaponType.FIST_WEAPON,
                WeaponType.BOW, WeaponType.CROSSBOW, WeaponType.GUN, WeaponType.THROWN
            )
            WowClass.PRIEST -> weaponType in setOf(
                WeaponType.DAGGER, WeaponType.ONE_HAND_MACE, WeaponType.STAFF, WeaponType.WAND
            )
            WowClass.SHAMAN -> weaponType in setOf(
                WeaponType.ONE_HAND_AXE, WeaponType.TWO_HAND_AXE,
                WeaponType.ONE_HAND_MACE, WeaponType.TWO_HAND_MACE,
                WeaponType.DAGGER, WeaponType.FIST_WEAPON, WeaponType.STAFF
            )
            WowClass.MAGE -> weaponType in setOf(
                WeaponType.DAGGER, WeaponType.ONE_HAND_SWORD, WeaponType.STAFF, WeaponType.WAND
            )
            WowClass.WARLOCK -> weaponType in setOf(
                WeaponType.DAGGER, WeaponType.ONE_HAND_SWORD, WeaponType.STAFF, WeaponType.WAND
            )
            WowClass.DRUID -> weaponType in setOf(
                WeaponType.DAGGER, WeaponType.FIST_WEAPON,
                WeaponType.ONE_HAND_MACE, WeaponType.TWO_HAND_MACE, WeaponType.STAFF
            )
        }
    }

    fun canDualWield(wowClass: WowClass, level: Int): Boolean = when (wowClass) {
        WowClass.ROGUE -> level >= 10
        WowClass.WARRIOR, WowClass.HUNTER -> level >= 20
        else -> false
    }

    fun canEquipOffHand(
        wowClass: WowClass,
        level: Int,
        offHandType: WeaponType,
        mainHandIsTwoHanded: Boolean = false
    ): Boolean {
        if (mainHandIsTwoHanded) return false
        return when (offHandType) {
            WeaponType.HELD_IN_OFF_HAND -> true
            WeaponType.SHIELD -> canEquipArmor(wowClass, level, ArmorType.SHIELD)
            else -> !offHandType.isTwoHanded &&
                !offHandType.isRangedPhysical &&
                offHandType != WeaponType.WAND &&
                canDualWield(wowClass, level) &&
                canEquipWeapon(wowClass, offHandType)
        }
    }

    fun defaultLevelingSpec(wowClass: WowClass): String = when (wowClass) {
        WowClass.WARRIOR -> "Arms"
        WowClass.PALADIN -> "Retribution"
        WowClass.HUNTER -> "Beast Mastery"
        WowClass.ROGUE -> "Combat"
        WowClass.PRIEST -> "Shadow"
        WowClass.SHAMAN -> "Enhancement"
        WowClass.MAGE -> "Frost"
        WowClass.WARLOCK -> "Affliction"
        WowClass.DRUID -> "Feral"
    }

    fun isKnownSpecForClass(wowClass: WowClass, spec: String?): Boolean {
        val canonical = ItemDisplayResolver.canonicalSpecName(spec)
        return wowClass.specs.any { it.equals(canonical, ignoreCase = true) }
    }
}
