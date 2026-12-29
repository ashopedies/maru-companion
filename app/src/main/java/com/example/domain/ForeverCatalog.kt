package com.example.domain

enum class ItemAcquireType(val label: String) {
    DUNGEON("Dungeon"),
    RAID("Raid"),
    QUEST("Quest"),
    CRAFTED("Crafted"),
    AH_BOE("AH BoE")
}

data class CatalogItem(
    val itemId: Int,
    val name: String,
    val slot: GearSlot,
    val itemLevel: Int,
    val requiredLevel: Int,
    val rarity: ItemRarity,
    val acquireType: ItemAcquireType,
    val sourceLocation: String,
    val bossOrQuestName: String,
    val factionOnly: WowFaction? = null,
    val suitableClasses: Set<WowClass>,
    val expectedOutscaleLevel: Int,
    val stats: CharacterStats,
    val outdoorQuest: Boolean = false,
    val dungeonQuest: Boolean = false,
    val weaponType: WeaponType? = null,
    val armorType: ArmorType? = null,
    val weaponSpeedSec: Double? = null,
    val isTwoHanded: Boolean = false,
    /** The creature behind an item database drop. Null for curated items. */
    val dropSource: ItemDropSource? = null
)

data class CatalogEnchant(
    val id: Int,
    val name: String,
    val slot: GearSlot,
    val reagentItemId: Int,
    val reagentCount: Int,
    val stats: CharacterStats,
    val suitableClasses: Set<WowClass>
)

data class CatalogCraftRecipe(
    val finishedItemId: Int,
    val name: String,
    val profession: String,
    val reagents: List<Pair<Int, Int>>, // itemId to qty
    val confirmedOutputQuantity: Int? = null
)

data class CatalogFarmSpot(
    val farmId: String,
    val name: String,
    val zone: String,
    val minLevel: Int,
    val competition: String,
    val dropsPerHour: List<Pair<Int, Double>> // itemId to avg drops/hr
)

data class ProfessionStep(
    val minSkill: Int,
    val maxSkill: Int,
    val itemId: Int,
    val qty: Int
)

data class CatalogProfessionRoute(
    val name: String,
    val routeNote: String,
    val steps: List<ProfessionStep>
)

data class SpellRankSpec(
    val spellName: String,
    val wowClass: WowClass,
    val isHealing: Boolean,
    val rank: Int,
    val manaCost: Int,
    val castTimeSec: Double,
    val baseAvg: Double,
    val learnedLevel: Int
)

object ForeverCatalog {

    val allMelee = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER, WowClass.PALADIN, WowClass.SHAMAN, WowClass.DRUID)
    val allCasters = setOf(WowClass.MAGE, WowClass.WARLOCK, WowClass.PRIEST, WowClass.SHAMAN, WowClass.DRUID)
    val allHealers = setOf(WowClass.PRIEST, WowClass.PALADIN, WowClass.SHAMAN, WowClass.DRUID)
    val allClasses = WowClass.entries.toSet()

    // Authentic WoW Classic / Forever item catalog spanning levels 18 to 60+ Raid BiS
    val gearCatalog: List<CatalogItem> = listOf(
        // Leveling 20-45 Upgrades
        // Forever outdoor quest rewards. Use the quest level as a conservative route threshold.
        CatalogItem(9633, "Jangdor's Handcrafted Boots", GearSlot.FEET, 45, 46, ItemRarity.UNCOMMON,
            ItemAcquireType.QUEST, "Feralas", "The Mark of Quality", WowFaction.HORDE, allMelee, 54,
            CharacterStats(armor = 84.0, agility = 11.0, stamina = 6.0), outdoorQuest = true, armorType = ArmorType.LEATHER),
        CatalogItem(9630, "Pratt's Handcrafted Boots", GearSlot.FEET, 45, 46, ItemRarity.UNCOMMON,
            ItemAcquireType.QUEST, "Feralas", "The Mark of Quality", WowFaction.ALLIANCE, allMelee, 54,
            CharacterStats(armor = 84.0, agility = 11.0, stamina = 6.0), outdoorQuest = true, armorType = ArmorType.LEATHER),
        CatalogItem(275043, "Bloodmaster's Ring", GearSlot.FINGER1, 45, 45, ItemRarity.RARE,
            ItemAcquireType.QUEST, "Riverglades", "Bloodmaster's Ring", WowFaction.HORDE, allClasses, 54,
            CharacterStats(spellPower = 9.0, intellect = 6.0, stamina = 7.0), outdoorQuest = true, armorType = ArmorType.MISC),
        CatalogItem(274915, "Sacristan Band", GearSlot.FINGER1, 38, 38, ItemRarity.UNCOMMON,
            ItemAcquireType.QUEST, "Riverglades", "In Memoriam", WowFaction.ALLIANCE, allClasses, 49,
            CharacterStats(healingPower = 6.0, spellPower = 2.0, stamina = 7.0), outdoorQuest = true, armorType = ArmorType.MISC),
        CatalogItem(11917, "Shizzle's Nozzle Wiper", GearSlot.WRIST, 55, 51, ItemRarity.UNCOMMON,
            ItemAcquireType.QUEST, "Un'Goro Crater", "Shizzle's Flyer", suitableClasses = allClasses,
            expectedOutscaleLevel = 58, stats = CharacterStats(armor = 31.0, intellect = 12.0, stamina = 3.0, spirit = 3.0),
            outdoorQuest = true, armorType = ArmorType.CLOTH),
        // Priest / Mage / Warlock Wands (Ranged)
        CatalogItem(
            itemId = 11288, name = "Greater Magic Wand", slot = GearSlot.RANGED, itemLevel = 18, requiredLevel = 13,
            rarity = ItemRarity.UNCOMMON, acquireType = ItemAcquireType.CRAFTED, sourceLocation = "Enchanting / Auction House",
            bossOrQuestName = "Crafted BoE (Enchanting 70)", suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 24, stats = CharacterStats(weaponDps = 17.5),
            weaponType = WeaponType.WAND, weaponSpeedSec = 1.60
        ),
        CatalogItem(
            itemId = 7001, name = "Gravestone Scepter", slot = GearSlot.RANGED, itemLevel = 24, requiredLevel = 18,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Blackfathom Deeps", dungeonQuest = true,
            bossOrQuestName = "Blackfathom Villainy", suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 34, stats = CharacterStats(weaponDps = 29.0, spellPower = 5.0),
            weaponType = WeaponType.WAND, weaponSpeedSec = 1.50
        ),
        CatalogItem(
            itemId = 13938, name = "Bonecreeper Stylus", slot = GearSlot.RANGED, itemLevel = 62, requiredLevel = 57,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scholomance",
            bossOrQuestName = "Darkmaster Gandling", suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 62, stats = CharacterStats(weaponDps = 47.2, intellect = 4.0, spellPower = 11.0),
            weaponType = WeaponType.WAND, weaponSpeedSec = 1.50
        ),
        CatalogItem(
            itemId = 19927, name = "Mar'li's Touch", slot = GearSlot.RANGED, itemLevel = 68, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Zul'Gurub",
            bossOrQuestName = "High Priestess Mar'li", suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 65, stats = CharacterStats(weaponDps = 52.0, intellect = 5.0, spirit = 5.0, spellPower = 11.0, healingPower = 11.0, mp5 = 6.0),
            weaponType = WeaponType.WAND, weaponSpeedSec = 1.50
        ),
        CatalogItem(
            itemId = 10399, name = "Blackened Defias Armor", slot = GearSlot.CHEST, itemLevel = 24, requiredLevel = 19,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "The Deadmines",
            bossOrQuestName = "Edwin VanCleef", suitableClasses = setOf(WowClass.ROGUE, WowClass.HUNTER, WowClass.DRUID, WowClass.SHAMAN),
            expectedOutscaleLevel = 34, stats = CharacterStats(strength = 4.0, agility = 11.0, stamina = 4.0, armor = 112.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 6414, name = "Seal of Sylvanas", slot = GearSlot.FINGER1, itemLevel = 26, requiredLevel = 20,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Shadowfang Keep", dungeonQuest = true,
            bossOrQuestName = "Arugal Must Die (Horde)", factionOnly = WowFaction.HORDE, suitableClasses = allClasses,
            expectedOutscaleLevel = 42, stats = CharacterStats(strength = 3.0, stamina = 8.0, intellect = 3.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 6975, name = "Whirlwind Axe", slot = GearSlot.MAIN_HAND, itemLevel = 40, requiredLevel = 30,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Hillsbrad Foothills",
            bossOrQuestName = "Cyclonian (Warrior)", suitableClasses = setOf(WowClass.WARRIOR),
            expectedOutscaleLevel = 48, stats = CharacterStats(strength = 15.0, stamina = 14.0, weaponDps = 35.6),
            weaponType = WeaponType.TWO_HAND_AXE, weaponSpeedSec = 3.60, isTwoHanded = true
        ),
        CatalogItem(
            itemId = 7717, name = "Ravager", slot = GearSlot.MAIN_HAND, itemLevel = 42, requiredLevel = 37,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scarlet Monastery Armory",
            bossOrQuestName = "Herod", suitableClasses = setOf(WowClass.WARRIOR, WowClass.PALADIN, WowClass.SHAMAN),
            expectedOutscaleLevel = 51, stats = CharacterStats(strength = 12.0, critPct = 1.0, weaponDps = 37.9),
            weaponType = WeaponType.TWO_HAND_AXE, weaponSpeedSec = 3.70, isTwoHanded = true
        ),
        CatalogItem(
            itemId = 7719, name = "Raging Berserker's Helm", slot = GearSlot.HEAD, itemLevel = 42, requiredLevel = 37,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scarlet Monastery Armory",
            bossOrQuestName = "Herod", suitableClasses = setOf(WowClass.WARRIOR, WowClass.PALADIN, WowClass.SHAMAN, WowClass.HUNTER),
            expectedOutscaleLevel = 54, stats = CharacterStats(strength = 10.0, stamina = 10.0, critPct = 1.0, armor = 264.0),
            armorType = ArmorType.MAIL
        ),
        CatalogItem(
            itemId = 7720, name = "Whitemane's Chapeau", slot = GearSlot.HEAD, itemLevel = 44, requiredLevel = 39,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scarlet Monastery Cathedral",
            bossOrQuestName = "High Inquisitor Whitemane", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 55, stats = CharacterStats(intellect = 14.0, stamina = 14.0, spirit = 14.0, spellPower = 12.0, healingPower = 18.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 7721, name = "Hand of Righteousness", slot = GearSlot.MAIN_HAND, itemLevel = 44, requiredLevel = 39,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scarlet Monastery Cathedral",
            bossOrQuestName = "High Inquisitor Whitemane", suitableClasses = allHealers,
            expectedOutscaleLevel = 54, stats = CharacterStats(intellect = 6.0, spirit = 6.0, healingPower = 24.0, mp5 = 4.0),
            weaponType = WeaponType.ONE_HAND_MACE, weaponSpeedSec = 2.40
        ),
        CatalogItem(
            itemId = 10744, name = "Axe of the Ebon Drake", slot = GearSlot.MAIN_HAND, itemLevel = 51, requiredLevel = 52,
            rarity = ItemRarity.UNCOMMON, acquireType = ItemAcquireType.QUEST, sourceLocation = "Searing Gorge",
            bossOrQuestName = "Set Them Ablaze! (elite)", suitableClasses = setOf(WowClass.WARRIOR, WowClass.SHAMAN, WowClass.PALADIN, WowClass.HUNTER),
            expectedOutscaleLevel = 57, stats = CharacterStats(strength = 9.0, weaponDps = 30.3),
            weaponType = WeaponType.ONE_HAND_AXE, weaponSpeedSec = 2.70
        ),
        CatalogItem(
            itemId = 17705, name = "Thrash Blade", slot = GearSlot.MAIN_HAND, itemLevel = 50, requiredLevel = 45,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Maraudon", dungeonQuest = true,
            bossOrQuestName = "Corruption of Earth and Seed", suitableClasses = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER),
            expectedOutscaleLevel = 60, stats = CharacterStats(attackPower = 24.0, hitPct = 1.0, weaponDps = 41.8),
            weaponType = WeaponType.ONE_HAND_SWORD, weaponSpeedSec = 2.70
        ),
        CatalogItem(
            itemId = 17713, name = "Blackstone Ring", slot = GearSlot.FINGER2, itemLevel = 54, requiredLevel = 49,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Maraudon",
            bossOrQuestName = "Princess Theradras", suitableClasses = allMelee,
            expectedOutscaleLevel = 60, stats = CharacterStats(stamina = 6.0, attackPower = 20.0, hitPct = 1.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 10574, name = "Corpseshroud", slot = GearSlot.BACK, itemLevel = 50, requiredLevel = 45,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Zul'Farrak",
            bossOrQuestName = "Antu'sul", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 58, stats = CharacterStats(intellect = 10.0, spirit = 7.0, spellPower = 14.0, healingPower = 14.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 13103, name = "Pads of the Venom Spider", slot = GearSlot.SHOULDERS, itemLevel = 38, requiredLevel = 33,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "World drop",
            bossOrQuestName = "Twilight Raider / Freshwater Crocolisk", suitableClasses = allClasses,
            expectedOutscaleLevel = 45, stats = CharacterStats(armor = 41.0, spirit = 6.0, stamina = 12.0),
            armorType = ArmorType.CLOTH
        ),
        // Level 52-60 Pre-Raid & Raid Upgrades
        CatalogItem(
            itemId = 12640, name = "Lionheart Helm", slot = GearSlot.HEAD, itemLevel = 61, requiredLevel = 56,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House / Blacksmithing",
            bossOrQuestName = "Crafted BoE", suitableClasses = setOf(WowClass.WARRIOR, WowClass.PALADIN),
            expectedOutscaleLevel = 65, stats = CharacterStats(strength = 18.0, hitPct = 2.0, critPct = 2.0, armor = 565.0),
            armorType = ArmorType.PLATE
        ),
        CatalogItem(
            itemId = 15063, name = "Devilsaur Gauntlets", slot = GearSlot.HANDS, itemLevel = 58, requiredLevel = 53,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House / Leatherworking",
            bossOrQuestName = "Crafted BoE", suitableClasses = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER, WowClass.DRUID, WowClass.SHAMAN),
            expectedOutscaleLevel = 62, stats = CharacterStats(stamina = 9.0, attackPower = 28.0, critPct = 1.0, hitPct = 1.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 15062, name = "Devilsaur Leggings", slot = GearSlot.LEGS, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House / Leatherworking",
            bossOrQuestName = "Crafted BoE", suitableClasses = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER, WowClass.DRUID, WowClass.SHAMAN),
            expectedOutscaleLevel = 62, stats = CharacterStats(stamina = 12.0, attackPower = 46.0, critPct = 1.0, hitPct = 1.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 11815, name = "Hand of Justice", slot = GearSlot.TRINKET1, itemLevel = 58, requiredLevel = 53,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Blackrock Depths",
            bossOrQuestName = "Emperor Dagran Thaurissan", suitableClasses = allMelee,
            expectedOutscaleLevel = 64, stats = CharacterStats(attackPower = 38.0, hastePct = 2.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 11726, name = "Savage Gladiator Chain", slot = GearSlot.CHEST, itemLevel = 57, requiredLevel = 52,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Blackrock Depths",
            bossOrQuestName = "Gorosh the Dervish (Arena)", suitableClasses = setOf(WowClass.WARRIOR, WowClass.HUNTER, WowClass.SHAMAN),
            expectedOutscaleLevel = 65, stats = CharacterStats(strength = 13.0, agility = 14.0, stamina = 13.0, critPct = 2.0, armor = 369.0),
            armorType = ArmorType.MAIL
        ),
        CatalogItem(
            itemId = 13404, name = "Mask of the Unforgiven", slot = GearSlot.HEAD, itemLevel = 57, requiredLevel = 52,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme Live",
            bossOrQuestName = "The Unforgiven", suitableClasses = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER, WowClass.DRUID, WowClass.SHAMAN),
            expectedOutscaleLevel = 61, stats = CharacterStats(stamina = 12.0, hitPct = 2.0, critPct = 1.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 13340, name = "Cape of the Black Baron", slot = GearSlot.BACK, itemLevel = 63, requiredLevel = 58,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme Undead",
            bossOrQuestName = "Baron Rivendare", suitableClasses = allMelee,
            expectedOutscaleLevel = 63, stats = CharacterStats(agility = 15.0, attackPower = 20.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 13346, name = "Robes of the Exalted", slot = GearSlot.CHEST, itemLevel = 63, requiredLevel = 58,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme Undead",
            bossOrQuestName = "Baron Rivendare", suitableClasses = allHealers,
            expectedOutscaleLevel = 64, stats = CharacterStats(intellect = 5.0, spirit = 11.0, healingPower = 68.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 13385, name = "Tome of Knowledge", slot = GearSlot.OFF_HAND, itemLevel = 61, requiredLevel = 56,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme Live",
            bossOrQuestName = "Archivist Galford", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 62, stats = CharacterStats(intellect = 8.0, stamina = 8.0, spirit = 8.0, spellPower = 18.0, healingPower = 24.0),
            weaponType = WeaponType.HELD_IN_OFF_HAND
        ),
        CatalogItem(
            itemId = 13397, name = "Stoneskin Gargoyle Cape", slot = GearSlot.BACK, itemLevel = 61, requiredLevel = 56,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme Undead",
            bossOrQuestName = "Stonespine", suitableClasses = allMelee,
            expectedOutscaleLevel = 61, stats = CharacterStats(strength = 7.0, agility = 8.0, stamina = 14.0, armor = 120.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 12940, name = "Dal'Rend's Sacred Charge", slot = GearSlot.MAIN_HAND, itemLevel = 63, requiredLevel = 58,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Upper Blackrock Spire",
            bossOrQuestName = "Warchief Rend Blackhand", suitableClasses = setOf(WowClass.WARRIOR, WowClass.ROGUE, WowClass.HUNTER),
            expectedOutscaleLevel = 63, stats = CharacterStats(strength = 4.0, critPct = 1.0, attackPower = 25.0, weaponDps = 45.9),
            weaponType = WeaponType.ONE_HAND_SWORD, weaponSpeedSec = 2.80
        ),
        CatalogItem(
            itemId = 12927, name = "Truestrike Shoulders", slot = GearSlot.SHOULDERS, itemLevel = 61, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Upper Blackrock Spire",
            bossOrQuestName = "Pyroguard Emberseer", suitableClasses = allMelee,
            expectedOutscaleLevel = 63, stats = CharacterStats(attackPower = 24.0, hitPct = 2.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 12930, name = "Briarwood Reed", slot = GearSlot.TRINKET1, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Upper Blackrock Spire",
            bossOrQuestName = "Jed Runewatcher", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 63, stats = CharacterStats(spellPower = 29.0, healingPower = 29.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 13965, name = "Blackhand's Breadth", slot = GearSlot.TRINKET2, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Upper Blackrock Spire", dungeonQuest = true,
            bossOrQuestName = "For The Horde! (Horde)", factionOnly = WowFaction.HORDE, suitableClasses = allMelee,
            expectedOutscaleLevel = 64, stats = CharacterStats(critPct = 2.0, attackPower = 12.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 13968, name = "Eye of the Beast", slot = GearSlot.TRINKET2, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.QUEST, sourceLocation = "Upper Blackrock Spire", dungeonQuest = true,
            bossOrQuestName = "For The Horde! (Horde)", factionOnly = WowFaction.HORDE, suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 63, stats = CharacterStats(critPct = 2.0, spellPower = 14.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 14152, name = "Robe of the Archmage", slot = GearSlot.CHEST, itemLevel = 62, requiredLevel = 57,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.CRAFTED, sourceLocation = "Tailoring",
            bossOrQuestName = "Pattern: Robe of the Archmage", suitableClasses = setOf(WowClass.MAGE),
            expectedOutscaleLevel = 65, stats = CharacterStats(intellect = 12.0, spellPower = 40.0, critPct = 1.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 14551, name = "Edgemaster's Handguards", slot = GearSlot.HANDS, itemLevel = 49, requiredLevel = 44,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World BoE Drop", suitableClasses = setOf(WowClass.WARRIOR),
            expectedOutscaleLevel = 65, stats = CharacterStats(hitPct = 3.0, critPct = 1.5, attackPower = 30.0),
            armorType = ArmorType.MAIL
        ),
        CatalogItem(
            itemId = 1447, name = "Ring of Saviors", slot = GearSlot.FINGER1, itemLevel = 56, requiredLevel = 51,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World BoE Drop", suitableClasses = allMelee,
            expectedOutscaleLevel = 61, stats = CharacterStats(strength = 8.0, agility = 8.0, hitPct = 1.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 13001, name = "Maiden's Circle", slot = GearSlot.FINGER1, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World BoE Drop", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 63, stats = CharacterStats(intellect = 7.0, spirit = 6.0, spellPower = 18.0, healingPower = 18.0, critPct = 1.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 18609, name = "Ban'thok Sash", slot = GearSlot.WAIST, itemLevel = 54, requiredLevel = 49,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Blackrock Depths",
            bossOrQuestName = "Ok'thor the Breaker (Arena)", suitableClasses = allCasters,
            expectedOutscaleLevel = 62, stats = CharacterStats(intellect = 11.0, stamina = 10.0, spellPower = 12.0, hitPct = 1.0),
            armorType = ArmorType.CLOTH
        ),
        CatalogItem(
            itemId = 13954, name = "Verdant Footpads", slot = GearSlot.FEET, itemLevel = 59, requiredLevel = 54,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scholomance",
            bossOrQuestName = "Rattlegore", suitableClasses = allHealers,
            expectedOutscaleLevel = 62, stats = CharacterStats(intellect = 10.0, stamina = 10.0, healingPower = 35.0),
            armorType = ArmorType.LEATHER
        ),
        CatalogItem(
            itemId = 13969, name = "Loomguard Armbraces", slot = GearSlot.WRIST, itemLevel = 60, requiredLevel = 55,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Scholomance",
            bossOrQuestName = "Kirtonos the Herald", suitableClasses = allHealers,
            expectedOutscaleLevel = 63, stats = CharacterStats(intellect = 7.0, healingPower = 31.0, mp5 = 3.0),
            armorType = ArmorType.MAIL
        ),
        CatalogItem(
            itemId = 18404, name = "Onyxia Tooth Pendant", slot = GearSlot.NECK, itemLevel = 74, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Onyxia's Lair",
            bossOrQuestName = "Onyxia (Head Quest)", suitableClasses = allMelee,
            expectedOutscaleLevel = 65, stats = CharacterStats(agility = 12.0, stamina = 9.0, hitPct = 1.0, critPct = 1.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 18821, name = "Quick Strike Ring", slot = GearSlot.FINGER2, itemLevel = 67, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Molten Core",
            bossOrQuestName = "Molten Core Bosses", suitableClasses = allMelee,
            expectedOutscaleLevel = 65, stats = CharacterStats(strength = 5.0, stamina = 8.0, attackPower = 30.0, critPct = 1.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 18814, name = "Choker of the Fire Lord", slot = GearSlot.NECK, itemLevel = 78, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Molten Core",
            bossOrQuestName = "Ragnaros", suitableClasses = allCasters,
            expectedOutscaleLevel = 65, stats = CharacterStats(intellect = 7.0, stamina = 7.0, spellPower = 34.0),
            armorType = ArmorType.MISC
        ),
        CatalogItem(
            itemId = 17103, name = "Azuresong Mageblade", slot = GearSlot.MAIN_HAND, itemLevel = 71, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Molten Core",
            bossOrQuestName = "Golemagg the Incinerator", suitableClasses = allCasters,
            expectedOutscaleLevel = 65, stats = CharacterStats(intellect = 12.0, stamina = 7.0, spellPower = 40.0, critPct = 1.0),
            weaponType = WeaponType.ONE_HAND_SWORD, weaponSpeedSec = 1.80
        ),
        CatalogItem(
            itemId = 18842, name = "Staff of Dominance", slot = GearSlot.MAIN_HAND, itemLevel = 70, requiredLevel = 60,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.RAID, sourceLocation = "Molten Core",
            bossOrQuestName = "Golemagg the Incinerator", suitableClasses = allCasters + allHealers,
            expectedOutscaleLevel = 65, stats = CharacterStats(intellect = 37.0, stamina = 16.0, spirit = 14.0, spellPower = 40.0, healingPower = 40.0, critPct = 1.0),
            weaponType = WeaponType.STAFF, weaponSpeedSec = 2.90, isTwoHanded = true
        )
    )

    val enchantsCatalog: List<CatalogEnchant> = listOf(
        CatalogEnchant(
            id = 20034, name = "Enchant Weapon - Crusader", slot = GearSlot.MAIN_HAND,
            reagentItemId = 12811, reagentCount = 2,
            stats = CharacterStats(strength = 34.0, attackPower = 20.0), suitableClasses = allMelee
        ),
        CatalogEnchant(
            id = 22749, name = "Enchant Weapon - +30 Spell Power", slot = GearSlot.MAIN_HAND,
            reagentItemId = 14344, reagentCount = 4,
            stats = CharacterStats(spellPower = 30.0), suitableClasses = allCasters
        ),
        CatalogEnchant(
            id = 22750, name = "Enchant Weapon - +55 Healing Power", slot = GearSlot.MAIN_HAND,
            reagentItemId = 14344, reagentCount = 4,
            stats = CharacterStats(healingPower = 55.0), suitableClasses = allHealers
        ),
        CatalogEnchant(
            id = 25080, name = "Enchant Gloves - +15 Agility", slot = GearSlot.HANDS,
            reagentItemId = 7076, reagentCount = 2,
            stats = CharacterStats(agility = 15.0), suitableClasses = allMelee
        ),
        CatalogEnchant(
            id = 20025, name = "Enchant Chest - +4 All Stats", slot = GearSlot.CHEST,
            reagentItemId = 16203, reagentCount = 4,
            stats = CharacterStats(strength = 4.0, agility = 4.0, stamina = 4.0, intellect = 4.0, spirit = 4.0), suitableClasses = allClasses
        ),
        CatalogEnchant(
            id = 13882, name = "Enchant Cloak - +3 Agility", slot = GearSlot.BACK,
            reagentItemId = 16203, reagentCount = 2,
            stats = CharacterStats(agility = 3.0), suitableClasses = allMelee
        ),
        CatalogEnchant(
            id = 20010, name = "Enchant Bracer - +9 Strength", slot = GearSlot.WRIST,
            reagentItemId = 16203, reagentCount = 2,
            stats = CharacterStats(strength = 9.0), suitableClasses = setOf(WowClass.WARRIOR, WowClass.PALADIN)
        ),
        CatalogEnchant(
            id = 20008, name = "Enchant Bracer - +7 Intellect", slot = GearSlot.WRIST,
            reagentItemId = 16203, reagentCount = 2,
            stats = CharacterStats(intellect = 7.0, spellPower = 6.0), suitableClasses = allCasters + allHealers
        ),
        CatalogEnchant(
            id = 20023, name = "Enchant Boots - +7 Agility", slot = GearSlot.FEET,
            reagentItemId = 16203, reagentCount = 2,
            stats = CharacterStats(agility = 7.0), suitableClasses = allMelee
        )
    )

    // Key Trade Goods, Consumables & BoE Market Seed Metadata (enriched live via Saddlebag Exchange / Blizzard AH)
    data class MarketCatalogEntry(
        val itemId: Int,
        val name: String,
        val category: String,
        val rarity: ItemRarity,
        val baselineCopper: Long,
        val baselineQty: Int
    )

    val trackedMarketItems: List<MarketCatalogEntry> = (listOf(
        MarketCatalogEntry(765, "Silverleaf", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(2447, "Peacebloom", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3358, "Khadgar's Whisker", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3821, "Goldthorn", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3372, "Leaded Vial", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(785, "Mageroyal", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3820, "Stranglekelp", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3371, "Empty Vial", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8925, "Crystal Vial", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(6370, "Blackmouth Oil", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8838, "Sungrass", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8845, "Ghost Mushroom", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8839, "Blindweed", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(5997, "Elixir of Minor Defense", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3385, "Lesser Mana Potion", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(5634, "Free Action Potion", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(6149, "Greater Mana Potion", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(9172, "Invisibility Potion", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(9187, "Elixir of Greater Agility", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(13443, "Superior Mana Potion", "Consumables", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3577, "Gold Bar", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(6037, "Truesilver Bar", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(12360, "Arcanite Bar", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(7078, "Essence of Fire", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(7082, "Essence of Air", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(7068, "Elemental Fire", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(7077, "Heart of Fire", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(2449, "Earthroot", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(2450, "Briarthorn", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(2452, "Swiftthistle", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(2453, "Bruiseweed", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3355, "Wild Steelbloom", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3369, "Grave Moss", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3356, "Kingsblood", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3357, "Liferoot", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3818, "Fadeleaf", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3819, "Wintersbite", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(4625, "Firebloom", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8831, "Purple Lotus", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8836, "Arthas' Tears", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8846, "Gromsblood", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(8153, "Wildvine", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(15417, "Devilsaur Leather", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(14341, "Rune Thread", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(251290, "Legionite Bar", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(251291, "Heavy Thorium Bar", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(248819, "Fel Crystal", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(12365, "Dense Stone", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(18256, "Imbued Vial", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(3713, "Soothing Spices", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        MarketCatalogEntry(13755, "Raw Winter Squid", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        // Consumables
        MarketCatalogEntry(13512, "Flask of Supreme Power", "Consumables", ItemRarity.UNCOMMON, 1450000L, 48),
        MarketCatalogEntry(13510, "Flask of the Titans", "Consumables", ItemRarity.UNCOMMON, 1620000L, 36),
        MarketCatalogEntry(13452, "Elixir of the Mongoose", "Consumables", ItemRarity.COMMON, 68000L, 285),
        MarketCatalogEntry(13454, "Greater Arcane Elixir", "Consumables", ItemRarity.COMMON, 54000L, 210),
        MarketCatalogEntry(13444, "Major Mana Potion", "Consumables", ItemRarity.COMMON, 26500L, 490),
        MarketCatalogEntry(20749, "Brilliant Wizard Oil", "Consumables", ItemRarity.UNCOMMON, 92000L, 95),
        MarketCatalogEntry(18262, "Elemental Sharpening Stone", "Consumables", ItemRarity.UNCOMMON, 74000L, 120),
        MarketCatalogEntry(13928, "Grilled Squid", "Consumables", ItemRarity.COMMON, 18500L, 340),
        // Trade Goods & Reagents
        MarketCatalogEntry(13468, "Black Lotus", "Trade Goods", ItemRarity.UNCOMMON, 980000L, 24),
        MarketCatalogEntry(13463, "Dreamfoil", "Trade Goods", ItemRarity.COMMON, 11800L, 1120),
        MarketCatalogEntry(13465, "Mountain Silversage", "Trade Goods", ItemRarity.COMMON, 14200L, 840),
        MarketCatalogEntry(13464, "Golden Sansam", "Trade Goods", ItemRarity.COMMON, 4200L, 1460),
        MarketCatalogEntry(13467, "Icecap", "Trade Goods", ItemRarity.COMMON, 9800L, 760),
        MarketCatalogEntry(13466, "Plaguebloom", "Trade Goods", ItemRarity.COMMON, 16500L, 610),
        MarketCatalogEntry(12359, "Thorium Bar", "Trade Goods", ItemRarity.COMMON, 6800L, 2450),
        MarketCatalogEntry(12363, "Arcane Crystal", "Trade Goods", ItemRarity.UNCOMMON, 445000L, 62),
        MarketCatalogEntry(14256, "Felcloth", "Trade Goods", ItemRarity.COMMON, 29500L, 310),
        MarketCatalogEntry(7080, "Essence of Water", "Trade Goods", ItemRarity.UNCOMMON, 168000L, 88),
        MarketCatalogEntry(7076, "Essence of Earth", "Trade Goods", ItemRarity.UNCOMMON, 58000L, 175),
        MarketCatalogEntry(7067, "Elemental Earth", "Trade Goods", ItemRarity.COMMON, 49000L, 220),
        MarketCatalogEntry(12811, "Righteous Orb", "Trade Goods", ItemRarity.UNCOMMON, 325000L, 54),
        MarketCatalogEntry(13422, "Stonescale Eel", "Trade Goods", ItemRarity.COMMON, 19200L, 420),
        MarketCatalogEntry(8170, "Rugged Leather", "Trade Goods", ItemRarity.COMMON, 3900L, 1890),
        MarketCatalogEntry(14047, "Runecloth", "Trade Goods", ItemRarity.COMMON, 1850L, 4120),
        MarketCatalogEntry(3860, "Mithril Bar", "Trade Goods", ItemRarity.COMMON, 5200L, 1650),
        MarketCatalogEntry(3575, "Iron Bar", "Trade Goods", ItemRarity.COMMON, 2400L, 2100),
        MarketCatalogEntry(2840, "Copper Bar", "Trade Goods", ItemRarity.COMMON, 850L, 3400),
        MarketCatalogEntry(3857, "Coal", "Trade Goods", ItemRarity.COMMON, 0L, 0),
        // Enchants
        MarketCatalogEntry(14344, "Large Brilliant Shard", "Enchants", ItemRarity.RARE, 64000L, 215),
        MarketCatalogEntry(16203, "Greater Eternal Essence", "Enchants", ItemRarity.UNCOMMON, 52000L, 240),
        MarketCatalogEntry(16204, "Illusion Dust", "Enchants", ItemRarity.COMMON, 6200L, 1520),
        MarketCatalogEntry(11176, "Dream Dust", "Enchants", ItemRarity.COMMON, 4600L, 1280),
        MarketCatalogEntry(10940, "Strange Dust", "Enchants", ItemRarity.COMMON, 1400L, 2240),
        // BoE Gear
        MarketCatalogEntry(12640, "Lionheart Helm", "BoE Gear", ItemRarity.EPIC, 6850000L, 5),
        MarketCatalogEntry(14551, "Edgemaster's Handguards", "BoE Gear", ItemRarity.EPIC, 12400000L, 3),
        MarketCatalogEntry(15063, "Devilsaur Gauntlets", "BoE Gear", ItemRarity.RARE, 890000L, 16),
        MarketCatalogEntry(15062, "Devilsaur Leggings", "BoE Gear", ItemRarity.RARE, 1180000L, 12),
        MarketCatalogEntry(13001, "Maiden's Circle", "BoE Gear", ItemRarity.RARE, 740000L, 9),
        MarketCatalogEntry(1447, "Ring of Saviors", "BoE Gear", ItemRarity.RARE, 285000L, 14),
        MarketCatalogEntry(13103, "Pads of the Venom Spider", "BoE Gear", ItemRarity.RARE, 165000L, 13)
    ) + gearCatalog.filter { it.acquireType == ItemAcquireType.AH_BOE }.map {
        MarketCatalogEntry(it.itemId, it.name, "Gear", it.rarity, 0L, 0)
    } + CookingCatalog.marketEntries + AlchemyCatalog.marketEntries).distinctBy { it.itemId }

    val craftVsBuyRecipes: List<CatalogCraftRecipe> = listOf(
        CatalogCraftRecipe(
            finishedItemId = 13512, name = "Flask of Supreme Power", profession = "Alchemy",
            reagents = listOf(13468 to 1, 13463 to 30, 13465 to 10)
        ),
        CatalogCraftRecipe(
            finishedItemId = 13452, name = "Elixir of the Mongoose", profession = "Alchemy",
            reagents = listOf(13465 to 2, 13466 to 2)
        ),
        CatalogCraftRecipe(
            finishedItemId = 13454, name = "Greater Arcane Elixir", profession = "Alchemy",
            reagents = listOf(13463 to 3, 13465 to 1)
        ),
        CatalogCraftRecipe(
            finishedItemId = 13444, name = "Major Mana Potion", profession = "Alchemy",
            reagents = listOf(13463 to 3, 13467 to 2)
        ),
        CatalogCraftRecipe(
            finishedItemId = 20749, name = "Brilliant Wizard Oil", profession = "Enchanting",
            reagents = listOf(14344 to 1, 16204 to 3)
        ),
        CatalogCraftRecipe(
            finishedItemId = 18262, name = "Elemental Sharpening Stone", profession = "Blacksmithing",
            reagents = listOf(7067 to 2, 12359 to 1)
        )
    )

    val farmSpots: List<CatalogFarmSpot> = listOf(
        CatalogFarmSpot(
            farmId = "farm_strat_orbs", name = "Stratholme Live Orb Run", zone = "Eastern Plaguelands",
            minLevel = 58, competition = "Instanced",
            dropsPerHour = listOf(12811 to 2.2, 14047 to 45.0, 14344 to 1.8)
        ),
        CatalogFarmSpot(
            farmId = "farm_felwood_satyrs", name = "Jaedenar & Jadefire Satyrs", zone = "Felwood",
            minLevel = 52, competition = "Medium",
            dropsPerHour = listOf(14256 to 11.5, 14047 to 65.0, 13463 to 8.0)
        ),
        CatalogFarmSpot(
            farmId = "farm_azshara_water", name = "Azshara Water Elementals & Pools", zone = "Azshara",
            minLevel = 54, competition = "High",
            dropsPerHour = listOf(7080 to 2.6, 13422 to 18.0, 13464 to 12.0)
        ),
        CatalogFarmSpot(
            farmId = "farm_epl_mining", name = "Rich Thorium Loop", zone = "Eastern Plaguelands",
            minLevel = 55, competition = "High",
            dropsPerHour = listOf(12363 to 1.4, 12359 to 42.0, 13466 to 9.0)
        ),
        CatalogFarmSpot(
            farmId = "farm_badlands_earth", name = "Elemental Earth Rock Loop", zone = "Badlands / Arathi",
            minLevel = 40, competition = "Medium",
            dropsPerHour = listOf(7067 to 9.2, 3860 to 18.0)
        ),
        CatalogFarmSpot(
            farmId = "farm_winterspring_herbs", name = "Winterspring Herb & Lotus Route", zone = "Winterspring",
            minLevel = 55, competition = "High",
            dropsPerHour = listOf(13468 to 0.55, 13467 to 22.0, 13465 to 16.0)
        ),
        CatalogFarmSpot(
            farmId = "farm_ungoro_leather", name = "Un'Goro Devilsaur & Leather Loop", zone = "Un'Goro Crater",
            minLevel = 53, competition = "Medium",
            dropsPerHour = listOf(8170 to 58.0, 13463 to 14.0, 13465 to 10.0)
        )
    )

    val professionRoutes: List<CatalogProfessionRoute> = listOf(
        CatalogProfessionRoute(
            name = "Engineering",
            routeNote = "Cheapest Forever path using Rough/Coarse/Dense blasting powders & Thorium Widgets.",
            steps = listOf(
                ProfessionStep(1, 75, 2840, 60),
                ProfessionStep(75, 150, 3575, 45),
                ProfessionStep(150, 225, 3860, 75),
                ProfessionStep(225, 300, 12359, 95),
                ProfessionStep(225, 300, 14047, 50)
            )
        ),
        CatalogProfessionRoute(
            name = "Enchanting",
            routeNote = "Avoids pricy shards until 260; leverages Illusion Dust + Greater Eternal Essence.",
            steps = listOf(
                ProfessionStep(1, 75, 10940, 85),
                ProfessionStep(75, 150, 10940, 70),
                ProfessionStep(150, 225, 11176, 95),
                ProfessionStep(225, 300, 16204, 140),
                ProfessionStep(225, 300, 16203, 18)
            )
        ),
        CatalogProfessionRoute(
            name = "Alchemy",
            routeNote = "Focuses on high-resale Mana Potions & Greater Arcane Elixirs from 225-300.",
            steps = listOf(
                ProfessionStep(1, 150, 13464, 40),
                ProfessionStep(150, 225, 13464, 65),
                ProfessionStep(225, 300, 13463, 75),
                ProfessionStep(225, 300, 13465, 35),
                ProfessionStep(225, 300, 13467, 30)
            )
        ),
        CatalogProfessionRoute(
            name = "Blacksmithing",
            routeNote = "Smooth Iron/Mithril/Thorium bracer route minimizing Arcane Crystal spend.",
            steps = listOf(
                ProfessionStep(1, 75, 2840, 90),
                ProfessionStep(75, 150, 3575, 110),
                ProfessionStep(150, 225, 3860, 130),
                ProfessionStep(225, 300, 12359, 185)
            )
        ),
        CatalogProfessionRoute(
            name = "Leatherworking",
            routeNote = "Uses Rugged Leather & Runecloth thread from 225-300 for lowest gold burn.",
            steps = listOf(
                ProfessionStep(1, 150, 8170, 55),
                ProfessionStep(150, 225, 8170, 120),
                ProfessionStep(225, 300, 8170, 210),
                ProfessionStep(225, 300, 14047, 45)
            )
        ),
        CatalogProfessionRoute(
            name = "Tailoring",
            routeNote = "Runecloth bolts & belts route; huge savings when Runecloth dips under 20s.",
            steps = listOf(
                ProfessionStep(1, 150, 14047, 70),
                ProfessionStep(150, 225, 14047, 140),
                ProfessionStep(225, 300, 14047, 360)
            )
        )
    )

    val spellRankCatalog: List<SpellRankSpec> = listOf(
        // Direct base output, WoWForeverTool /spells/ (Talents Forever, CC BY 4.0).
        // Client snapshot beta-20261127-d6a67b75. Scaling is outside this table.
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 1, 25, 1.5, 19.0, 4),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 2, 35, 1.8, 30.0, 8),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 3, 50, 2.2, 48.0, 14),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 4, 65, 2.6, 73.0, 20),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 5, 100, 3.0, 109.0, 26),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 6, 130, 3.0, 140.0, 32),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 7, 160, 3.0, 189.0, 38),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 8, 195, 3.0, 253.0, 44),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 9, 225, 3.0, 318.0, 50),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 10, 260, 3.0, 397.0, 56),
        SpellRankSpec("Frostbolt", WowClass.MAGE, false, 11, 290, 3.0, 475.0, 60),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 1, 30, 1.5, 18.0, 1),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 2, 45, 2.0, 33.0, 6),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 3, 65, 2.5, 53.0, 12),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 4, 95, 3.0, 80.0, 18),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 5, 140, 3.5, 125.0, 24),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 6, 185, 3.5, 160.0, 30),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 7, 220, 3.5, 196.0, 36),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 8, 260, 3.5, 243.0, 42),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 9, 305, 3.5, 309.0, 48),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 10, 350, 3.5, 384.0, 54),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 11, 395, 3.5, 451.0, 60),
        SpellRankSpec("Fireball", WowClass.MAGE, false, 12, 410, 3.5, 483.0, 60),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 1, 35, 1.5, 51.0, 20),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 2, 50, 1.5, 72.0, 26),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 3, 70, 1.5, 109.0, 34),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 4, 90, 1.5, 160.0, 42),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 5, 115, 1.5, 234.0, 50),
        SpellRankSpec("Flash of Light", WowClass.PALADIN, true, 6, 140, 1.5, 308.0, 58),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 1, 35, 2.5, 46.0, 1),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 2, 60, 2.5, 88.0, 6),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 3, 110, 2.5, 163.0, 14),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 4, 190, 2.5, 299.0, 22),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 5, 275, 2.5, 467.0, 30),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 6, 365, 2.5, 665.0, 38),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 7, 465, 2.5, 922.0, 46),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 8, 580, 2.5, 1243.0, 54),
        SpellRankSpec("Holy Light", WowClass.PALADIN, true, 9, 660, 2.5, 1580.0, 60),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 1, 25, 1.7, 13.0, 1),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 2, 40, 2.2, 24.0, 6),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 3, 70, 2.8, 43.0, 12),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 4, 110, 3.0, 62.0, 20),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 5, 160, 3.0, 84.0, 28),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 6, 210, 3.0, 107.0, 36),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 7, 265, 3.0, 148.0, 44),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 8, 315, 3.0, 199.0, 52),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 9, 370, 3.0, 251.0, 60),
        SpellRankSpec("Shadow Bolt", WowClass.WARLOCK, false, 10, 380, 3.0, 268.0, 60),
        SpellRankSpec("Heal", WowClass.PRIEST, true, 1, 155, 3.0, 280.0, 16),
        SpellRankSpec("Heal", WowClass.PRIEST, true, 2, 205, 3.0, 389.0, 22),
        SpellRankSpec("Heal", WowClass.PRIEST, true, 3, 255, 3.0, 543.0, 28),
        SpellRankSpec("Heal", WowClass.PRIEST, true, 4, 305, 3.0, 673.0, 34),
        SpellRankSpec("Greater Heal", WowClass.PRIEST, true, 1, 370, 3.0, 869.0, 40),
        SpellRankSpec("Greater Heal", WowClass.PRIEST, true, 2, 455, 3.0, 1128.0, 46),
        SpellRankSpec("Greater Heal", WowClass.PRIEST, true, 3, 545, 3.0, 1436.0, 52),
        SpellRankSpec("Greater Heal", WowClass.PRIEST, true, 4, 655, 3.0, 1797.0, 58),
        SpellRankSpec("Greater Heal", WowClass.PRIEST, true, 5, 710, 3.0, 1960.0, 60),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 1, 125, 1.5, 203.0, 20),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 2, 155, 1.5, 260.0, 26),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 3, 185, 1.5, 324.0, 32),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 4, 215, 1.5, 397.0, 38),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 5, 265, 1.5, 523.0, 44),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 6, 315, 1.5, 662.0, 50),
        SpellRankSpec("Flash Heal", WowClass.PRIEST, true, 7, 380, 1.5, 841.0, 56),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 1, 25, 1.5, 47.0, 1),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 2, 55, 2.0, 106.0, 8),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 3, 110, 2.5, 210.0, 14),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 4, 190, 3.0, 375.0, 20),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 5, 280, 3.5, 563.0, 26),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 6, 350, 3.5, 727.0, 32),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 7, 425, 3.5, 920.0, 38),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 8, 520, 3.5, 1199.0, 44),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 9, 630, 3.5, 1545.0, 50),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 10, 755, 3.5, 1946.0, 56),
        SpellRankSpec("Healing Touch", WowClass.DRUID, true, 11, 840, 3.5, 2332.0, 60),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 1, 25, 1.5, 32.0, 4),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 2, 40, 1.5, 56.0, 10),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 3, 75, 1.5, 116.0, 16),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 4, 105, 1.5, 180.0, 22),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 5, 135, 1.5, 244.0, 28),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 6, 160, 1.5, 304.0, 34),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 7, 195, 1.5, 388.0, 40),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 8, 235, 1.5, 488.0, 46),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 9, 280, 1.5, 608.0, 52),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 10, 335, 1.5, 756.0, 58),
        SpellRankSpec("Rejuvenation", WowClass.DRUID, true, 11, 360, 1.5, 888.0, 60),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 1, 20, 1.5, 15.0, 1),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 2, 35, 1.7, 32.0, 6),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 3, 55, 2.0, 55.0, 14),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 4, 70, 2.0, 79.0, 22),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 5, 100, 2.0, 118.0, 30),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 6, 125, 2.0, 160.0, 38),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 7, 155, 2.0, 211.0, 46),
        SpellRankSpec("Wrath", WowClass.DRUID, false, 8, 180, 2.0, 265.0, 54),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 1, 95, 3.5, 107.0, 20),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 2, 135, 3.5, 163.0, 26),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 3, 180, 3.5, 233.0, 34),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 4, 230, 3.5, 319.0, 42),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 5, 275, 3.5, 412.0, 50),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 6, 315, 3.5, 500.0, 58),
        SpellRankSpec("Starfire", WowClass.DRUID, false, 7, 340, 3.5, 546.0, 60),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 1, 25, 1.5, 41.0, 1),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 2, 45, 2.0, 76.0, 6),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 3, 80, 2.5, 138.0, 12),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 4, 155, 3.0, 267.0, 18),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 5, 200, 3.0, 355.0, 24),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 6, 265, 3.0, 500.0, 32),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 7, 340, 3.0, 704.0, 40),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 8, 440, 3.0, 995.0, 48),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 9, 560, 3.0, 1366.0, 56),
        SpellRankSpec("Healing Wave", WowClass.SHAMAN, true, 10, 620, 3.0, 1615.0, 60),
        SpellRankSpec("Chain Heal", WowClass.SHAMAN, true, 1, 260, 2.5, 263.0, 40),
        SpellRankSpec("Chain Heal", WowClass.SHAMAN, true, 2, 315, 2.5, 349.0, 46),
        SpellRankSpec("Chain Heal", WowClass.SHAMAN, true, 3, 405, 2.5, 506.0, 54),
    )
}
