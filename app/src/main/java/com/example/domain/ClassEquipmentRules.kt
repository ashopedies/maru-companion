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

    /** The game's own class numbers, used by the item database's `class_mask`. */
    private val classNumbers: Map<WowClass, Int> = mapOf(
        WowClass.WARRIOR to 1,
        WowClass.PALADIN to 2,
        WowClass.HUNTER to 3,
        WowClass.ROGUE to 4,
        WowClass.PRIEST to 5,
        WowClass.SHAMAN to 7,
        WowClass.MAGE to 8,
        WowClass.WARLOCK to 9,
        WowClass.DRUID to 11
    )

    fun classMaskBit(wowClass: WowClass): Int = 1 shl (classNumbers.getValue(wowClass) - 1)

    /** Classes allowed by a database `class_mask`. No mask, 0 and -1 all mean every class. */
    fun classesForMask(classMask: Int?): Set<WowClass> =
        if (classMask == null || classMask == 0 || classMask == -1) {
            WowClass.entries.toSet()
        } else {
            WowClass.entries.filterTo(mutableSetOf()) { classMask and classMaskBit(it) != 0 }
        }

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

    /**
     * Deterministic ordered slot filters usable by [wowClass] (hiding Two-Hand for Rogue
     * and labeling the Ranged/Relic slot accurately as Totem/Libram/Idol/Wand/Ranged).
     */
    fun equippableFilterSlots(
        wowClass: WowClass,
        level: Int = 60,
        spec: String = ""
    ): List<GearFilterSlot> {
        val canUseTwoHand = equippableWeaponSubtypes(wowClass).any { it.isTwoHanded }
        return buildList {
            add(GearFilterSlot.ALL)
            add(GearFilterSlot.HEAD)
            add(GearFilterSlot.NECK)
            add(GearFilterSlot.SHOULDERS)
            add(GearFilterSlot.BACK)
            add(GearFilterSlot.CHEST)
            add(GearFilterSlot.WRIST)
            add(GearFilterSlot.HANDS)
            add(GearFilterSlot.WAIST)
            add(GearFilterSlot.LEGS)
            add(GearFilterSlot.FEET)
            add(GearFilterSlot.FINGER)
            add(GearFilterSlot.TRINKET)
            add(GearFilterSlot.MAIN_HAND)
            add(GearFilterSlot.OFF_HAND)
            if (canUseTwoHand) add(GearFilterSlot.TWO_HAND)
            add(GearFilterSlot.RANGED_OR_RELIC)
        }
    }

    /**
     * All wearable armor proficiencies (including Shields for shield classes) at [level].
     */
    fun equippableArmorTypes(wowClass: WowClass, level: Int): List<ArmorType> =
        listOf(ArmorType.CLOTH, ArmorType.LEATHER, ArmorType.MAIL, ArmorType.PLATE, ArmorType.SHIELD)
            .filter { canEquipArmor(wowClass, level, it) }

    /**
     * Every equippable weapon, off-hand, shield, and class relic subtype for [wowClass],
     * in deterministic UI order (e.g., Shaman sees 1H/2H Axes, 1H/2H Maces, Daggers,
     * Fist Weapons, Staves, Shields, Off-Hand Frills, Totems — never Swords or Polearms).
     */
    fun equippableWeaponSubtypes(wowClass: WowClass): List<GearEquipmentSubtype> = when (wowClass) {
        WowClass.WARRIOR -> listOf(
            GearEquipmentSubtype.ONE_HAND_AXES,
            GearEquipmentSubtype.TWO_HAND_AXES,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.TWO_HAND_MACES,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.TWO_HAND_SWORDS,
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.FIST_WEAPONS,
            GearEquipmentSubtype.POLEARMS,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.BOWS,
            GearEquipmentSubtype.CROSSBOWS,
            GearEquipmentSubtype.GUNS,
            GearEquipmentSubtype.THROWN,
            GearEquipmentSubtype.SHIELDS
        )
        WowClass.PALADIN -> listOf(
            GearEquipmentSubtype.ONE_HAND_AXES,
            GearEquipmentSubtype.TWO_HAND_AXES,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.TWO_HAND_MACES,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.TWO_HAND_SWORDS,
            GearEquipmentSubtype.POLEARMS,
            GearEquipmentSubtype.SHIELDS,
            GearEquipmentSubtype.HELD_IN_OFF_HAND,
            GearEquipmentSubtype.LIBRAMS
        )
        WowClass.HUNTER -> listOf(
            GearEquipmentSubtype.ONE_HAND_AXES,
            GearEquipmentSubtype.TWO_HAND_AXES,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.TWO_HAND_SWORDS,
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.FIST_WEAPONS,
            GearEquipmentSubtype.POLEARMS,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.BOWS,
            GearEquipmentSubtype.CROSSBOWS,
            GearEquipmentSubtype.GUNS,
            GearEquipmentSubtype.THROWN
        )
        WowClass.ROGUE -> listOf(
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.FIST_WEAPONS,
            GearEquipmentSubtype.BOWS,
            GearEquipmentSubtype.CROSSBOWS,
            GearEquipmentSubtype.GUNS,
            GearEquipmentSubtype.THROWN
        )
        WowClass.PRIEST -> listOf(
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.WANDS,
            GearEquipmentSubtype.HELD_IN_OFF_HAND
        )
        WowClass.SHAMAN -> listOf(
            GearEquipmentSubtype.ONE_HAND_AXES,
            GearEquipmentSubtype.TWO_HAND_AXES,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.TWO_HAND_MACES,
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.FIST_WEAPONS,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.SHIELDS,
            GearEquipmentSubtype.HELD_IN_OFF_HAND,
            GearEquipmentSubtype.TOTEMS
        )
        WowClass.MAGE -> listOf(
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.WANDS,
            GearEquipmentSubtype.HELD_IN_OFF_HAND
        )
        WowClass.WARLOCK -> listOf(
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.ONE_HAND_SWORDS,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.WANDS,
            GearEquipmentSubtype.HELD_IN_OFF_HAND
        )
        WowClass.DRUID -> listOf(
            GearEquipmentSubtype.DAGGERS,
            GearEquipmentSubtype.FIST_WEAPONS,
            GearEquipmentSubtype.ONE_HAND_MACES,
            GearEquipmentSubtype.TWO_HAND_MACES,
            GearEquipmentSubtype.STAVES,
            GearEquipmentSubtype.HELD_IN_OFF_HAND,
            GearEquipmentSubtype.IDOLS
        )
    }

    fun resolveWeaponSubtype(item: CatalogItem): GearEquipmentSubtype? {
        item.weaponType?.let { wt ->
            return GearEquipmentSubtype.entries.firstOrNull { it.weaponType == wt }
        }
        val lower = item.name.lowercase(Locale.ROOT)
        return when {
            item.slot == GearSlot.RANGED -> when {
                lower.contains("totem") -> GearEquipmentSubtype.TOTEMS
                lower.contains("libram") -> GearEquipmentSubtype.LIBRAMS
                lower.contains("idol") -> GearEquipmentSubtype.IDOLS
                lower.contains("wand") || lower.contains("scepter") || lower.contains("stylus") || lower.contains("rod") ->
                    GearEquipmentSubtype.WANDS
                lower.contains("crossbow") -> GearEquipmentSubtype.CROSSBOWS
                lower.contains("bow") -> GearEquipmentSubtype.BOWS
                lower.contains("gun") || lower.contains("rifle") || lower.contains("blaster") -> GearEquipmentSubtype.GUNS
                lower.contains("thrown") || lower.contains("throwing") || lower.contains("shuriken") ||
                    lower.contains("dart") || lower.contains("chakram") -> GearEquipmentSubtype.THROWN
                else -> null
            }
            item.slot == GearSlot.OFF_HAND -> when {
                item.armorType == ArmorType.SHIELD || lower.contains("shield") || lower.contains("buckler") || lower.contains("aegis") ->
                    GearEquipmentSubtype.SHIELDS
                else -> GearEquipmentSubtype.HELD_IN_OFF_HAND
            }
            item.slot == GearSlot.MAIN_HAND -> when {
                lower.contains("staff") || lower.contains("cane") || lower.contains("spire") ->
                    GearEquipmentSubtype.STAVES
                lower.contains("dagger") || lower.contains("blade") && lower.contains("knife") ->
                    GearEquipmentSubtype.DAGGERS
                lower.contains("axe") -> if (item.isTwoHanded || lower.contains("ravager") || lower.contains("whirlwind")) {
                    GearEquipmentSubtype.TWO_HAND_AXES
                } else {
                    GearEquipmentSubtype.ONE_HAND_AXES
                }
                lower.contains("mace") || lower.contains("hammer") || lower.contains("mass") || lower.contains("hand of") ->
                    if (item.isTwoHanded) GearEquipmentSubtype.TWO_HAND_MACES else GearEquipmentSubtype.ONE_HAND_MACES
                lower.contains("sword") || lower.contains("mageblade") || lower.contains("charge") || lower.contains("thrash") ->
                    if (item.isTwoHanded) GearEquipmentSubtype.TWO_HAND_SWORDS else GearEquipmentSubtype.ONE_HAND_SWORDS
                lower.contains("fist") || lower.contains("claw") -> GearEquipmentSubtype.FIST_WEAPONS
                lower.contains("polearm") || lower.contains("halberd") || lower.contains("spear") -> GearEquipmentSubtype.POLEARMS
                else -> null
            }
            else -> null
        }
    }

    fun matchesClassRelicOrRanged(wowClass: WowClass, item: CatalogItem): Boolean {
        if (item.slot != GearSlot.RANGED) return true
        item.weaponType?.let { return canEquipWeapon(wowClass, it) }
        val resolved = resolveWeaponSubtype(item)
        if (resolved != null) {
            return resolved in equippableWeaponSubtypes(wowClass)
        }
        return wowClass in item.suitableClasses
    }

    fun matchesCategory(item: CatalogItem, category: GearCategoryFilter): Boolean = when (category) {
        GearCategoryFilter.ALL -> true
        GearCategoryFilter.ARMOR -> item.slot in setOf(
            GearSlot.HEAD, GearSlot.NECK, GearSlot.SHOULDERS, GearSlot.BACK,
            GearSlot.CHEST, GearSlot.WRIST, GearSlot.HANDS, GearSlot.WAIST,
            GearSlot.LEGS, GearSlot.FEET,
            GearSlot.FINGER1, GearSlot.FINGER2,
            GearSlot.TRINKET1, GearSlot.TRINKET2
        ) || (item.slot !in setOf(GearSlot.MAIN_HAND, GearSlot.OFF_HAND, GearSlot.RANGED) &&
            item.armorType in setOf(
                ArmorType.CLOTH, ArmorType.LEATHER, ArmorType.MAIL, ArmorType.PLATE, ArmorType.MISC
            ))
        GearCategoryFilter.WEAPONS -> item.slot in setOf(GearSlot.MAIN_HAND, GearSlot.OFF_HAND, GearSlot.RANGED) ||
            item.weaponType != null ||
            item.armorType == ArmorType.SHIELD
    }
}

enum class GearCategoryFilter(val label: String) {
    ALL("All"),
    ARMOR("Armor"),
    WEAPONS("Weapons")
}

enum class GearFilterSlot(val label: String, val shortLabel: String) {
    ALL("All slots", "All"),
    HEAD("Head", "Head"),
    NECK("Neck", "Neck"),
    SHOULDERS("Shoulders", "Shld"),
    BACK("Back", "Back"),
    CHEST("Chest", "Chest"),
    WRIST("Wrist", "Wrist"),
    HANDS("Hands", "Hands"),
    WAIST("Waist", "Waist"),
    LEGS("Legs", "Legs"),
    FEET("Feet", "Feet"),
    FINGER("Finger", "Ring"),
    TRINKET("Trinket", "Trinket"),
    MAIN_HAND("Main Hand", "MH"),
    OFF_HAND("Off Hand", "OH"),
    TWO_HAND("Two-Hand", "2H"),
    RANGED_OR_RELIC("Ranged / Relic", "Relic");

    fun displayLabel(wowClass: WowClass): String = if (this == RANGED_OR_RELIC) {
        when (wowClass) {
            WowClass.SHAMAN -> "Totem"
            WowClass.PALADIN -> "Libram"
            WowClass.DRUID -> "Idol"
            WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK -> "Wand"
            WowClass.HUNTER, WowClass.WARRIOR, WowClass.ROGUE -> "Ranged"
        }
    } else {
        label
    }

    fun shortDisplayLabel(wowClass: WowClass): String = if (this == RANGED_OR_RELIC) {
        when (wowClass) {
            WowClass.SHAMAN -> "Totem"
            WowClass.PALADIN -> "Libram"
            WowClass.DRUID -> "Idol"
            WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK -> "Wand"
            WowClass.HUNTER, WowClass.WARRIOR, WowClass.ROGUE -> "Rngd"
        }
    } else {
        shortLabel
    }

    fun matchesItem(item: CatalogItem): Boolean = when (this) {
        ALL -> true
        HEAD -> item.slot == GearSlot.HEAD
        NECK -> item.slot == GearSlot.NECK
        SHOULDERS -> item.slot == GearSlot.SHOULDERS
        BACK -> item.slot == GearSlot.BACK
        CHEST -> item.slot == GearSlot.CHEST
        WRIST -> item.slot == GearSlot.WRIST
        HANDS -> item.slot == GearSlot.HANDS
        WAIST -> item.slot == GearSlot.WAIST
        LEGS -> item.slot == GearSlot.LEGS
        FEET -> item.slot == GearSlot.FEET
        FINGER -> item.slot == GearSlot.FINGER1 || item.slot == GearSlot.FINGER2
        TRINKET -> item.slot == GearSlot.TRINKET1 || item.slot == GearSlot.TRINKET2
        MAIN_HAND -> item.slot == GearSlot.MAIN_HAND && !item.isTwoHanded && item.weaponType?.isTwoHanded != true
        OFF_HAND -> item.slot == GearSlot.OFF_HAND
        TWO_HAND -> item.slot == GearSlot.MAIN_HAND && (item.isTwoHanded || item.weaponType?.isTwoHanded == true)
        RANGED_OR_RELIC -> item.slot == GearSlot.RANGED
    }

    companion object {
        fun fromGearSlot(slot: GearSlot, isTwoHanded: Boolean = false): GearFilterSlot = when (slot) {
            GearSlot.HEAD -> HEAD
            GearSlot.NECK -> NECK
            GearSlot.SHOULDERS -> SHOULDERS
            GearSlot.BACK -> BACK
            GearSlot.CHEST -> CHEST
            GearSlot.WRIST -> WRIST
            GearSlot.HANDS -> HANDS
            GearSlot.WAIST -> WAIST
            GearSlot.LEGS -> LEGS
            GearSlot.FEET -> FEET
            GearSlot.FINGER1, GearSlot.FINGER2 -> FINGER
            GearSlot.TRINKET1, GearSlot.TRINKET2 -> TRINKET
            GearSlot.MAIN_HAND -> if (isTwoHanded) TWO_HAND else MAIN_HAND
            GearSlot.OFF_HAND -> OFF_HAND
            GearSlot.RANGED -> RANGED_OR_RELIC
        }
    }
}

enum class GearEquipmentSubtype(
    val label: String,
    val weaponType: WeaponType? = null,
    val isRelic: Boolean = false,
    val isTwoHanded: Boolean = false
) {
    ONE_HAND_AXES("1H Axes", WeaponType.ONE_HAND_AXE),
    TWO_HAND_AXES("2H Axes", WeaponType.TWO_HAND_AXE, isTwoHanded = true),
    ONE_HAND_MACES("1H Maces", WeaponType.ONE_HAND_MACE),
    TWO_HAND_MACES("2H Maces", WeaponType.TWO_HAND_MACE, isTwoHanded = true),
    ONE_HAND_SWORDS("1H Swords", WeaponType.ONE_HAND_SWORD),
    TWO_HAND_SWORDS("2H Swords", WeaponType.TWO_HAND_SWORD, isTwoHanded = true),
    DAGGERS("Daggers", WeaponType.DAGGER),
    FIST_WEAPONS("Fist Weapons", WeaponType.FIST_WEAPON),
    POLEARMS("Polearms", WeaponType.POLEARM, isTwoHanded = true),
    STAVES("Staves", WeaponType.STAFF, isTwoHanded = true),
    BOWS("Bows", WeaponType.BOW),
    CROSSBOWS("Crossbows", WeaponType.CROSSBOW),
    GUNS("Guns", WeaponType.GUN),
    THROWN("Thrown", WeaponType.THROWN),
    WANDS("Wands", WeaponType.WAND),
    SHIELDS("Shields", WeaponType.SHIELD),
    HELD_IN_OFF_HAND("Off-Hand Frills", WeaponType.HELD_IN_OFF_HAND),
    TOTEMS("Totems", isRelic = true),
    LIBRAMS("Librams", isRelic = true),
    IDOLS("Idols", isRelic = true)
}
