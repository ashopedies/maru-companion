package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterStats
import com.example.domain.ClassEquipmentRules
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearCategoryFilter
import com.example.domain.GearEquipmentSubtype
import com.example.domain.GearFilterSlot
import com.example.domain.GearScoreRole
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WeaponType
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.CharacterSourceType
    import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.resolveObservationBadgeDrawableRes
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearTabOverhaulTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun testCharacter(
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        level: Int = 53,
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 1901,
                name = "Weathered Battleaxe",
                itemLevel = 44,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(strength = 4.0, stamina = 4.0, weaponDps = 28.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.FINGER1,
                itemId = 1902,
                name = "Band of Dust",
                itemLevel = 40,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(stamina = 4.0)
            )
        )
    ) = ForeverCharacter(
        id = "test-${wowClass.name.lowercase()}-$spec-$level",
        name = "Drug Freeyth",
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        equippedItems = equipped
    )

    private fun verifiedAhQuote(itemId: Int, name: String, buyout: Long) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Armor",
        rarity = ItemRarity.RARE,
        minBuyoutCopper = buyout,
        marketAvg7dCopper = buyout,
        quantity = 3,
        volatilityPct = 5.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = 1_796_560_000_000L,
        sourceLabel = "AHledger"
    )

    @Test
    fun nineClassEquipmentRules_slotOrderRelicLabelsArmorAndWeapons_areAccurate() {
        val rogueSlots = ClassEquipmentRules.equippableFilterSlots(WowClass.ROGUE, 60, "Combat")
        assertFalse(GearFilterSlot.TWO_HAND in rogueSlots)
        assertEquals("Ranged", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.ROGUE))

        val shamanSlots = ClassEquipmentRules.equippableFilterSlots(WowClass.SHAMAN, 53, "Enhancement")
        assertTrue(GearFilterSlot.TWO_HAND in shamanSlots)
        assertTrue(GearFilterSlot.OFF_HAND in shamanSlots)
        assertEquals("Totem", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.SHAMAN))
        assertEquals("Libram", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.PALADIN))
        assertEquals("Idol", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.DRUID))
        assertEquals("Wand", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.MAGE))
        assertEquals("Wand", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.PRIEST))
        assertEquals("Wand", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.WARLOCK))
        assertEquals("Ranged", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.HUNTER))
        assertEquals("Ranged", GearFilterSlot.RANGED_OR_RELIC.displayLabel(WowClass.WARRIOR))

        assertEquals(listOf(ArmorType.CLOTH, ArmorType.LEATHER, ArmorType.SHIELD), ClassEquipmentRules.equippableArmorTypes(WowClass.SHAMAN, 39))
        assertEquals(listOf(ArmorType.CLOTH, ArmorType.LEATHER, ArmorType.MAIL, ArmorType.SHIELD), ClassEquipmentRules.equippableArmorTypes(WowClass.SHAMAN, 40))
        assertEquals(listOf(ArmorType.CLOTH, ArmorType.LEATHER, ArmorType.MAIL, ArmorType.PLATE, ArmorType.SHIELD), ClassEquipmentRules.equippableArmorTypes(WowClass.WARRIOR, 40))
        assertEquals(listOf(ArmorType.CLOTH), ClassEquipmentRules.equippableArmorTypes(WowClass.WARLOCK, 60))

        val shamanWeapons = ClassEquipmentRules.equippableWeaponSubtypes(WowClass.SHAMAN)
        assertTrue(GearEquipmentSubtype.ONE_HAND_AXES in shamanWeapons)
        assertTrue(GearEquipmentSubtype.TWO_HAND_MACES in shamanWeapons)
        assertTrue(GearEquipmentSubtype.SHIELDS in shamanWeapons)
        assertTrue(GearEquipmentSubtype.TOTEMS in shamanWeapons)
        assertFalse(GearEquipmentSubtype.ONE_HAND_SWORDS in shamanWeapons)
        assertFalse(GearEquipmentSubtype.POLEARMS in shamanWeapons)
        assertFalse(GearEquipmentSubtype.WANDS in shamanWeapons)
    }

    @Test
    fun statCaps_areSpecAndClassAccurateAcrossNineClasses() {
        val cfg = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)

        val enh = testCharacter(WowClass.SHAMAN, "Enhancement", 53)
        val enhCaps = SimEngine.computeStatCaps(enh, enh.baseStats, cfg, GearScoreRole.PHYSICAL)
        assertEquals("Melee & Spell Hit / Crit Caps", GearUpgradeBrowser.simCapSummaryTitle(enhCaps))
        assertTrue(enhCaps.any { it.label.contains("Melee Hit", ignoreCase = true) })
        assertTrue(enhCaps.any { it.label.contains("Spell Hit", ignoreCase = true) })
        assertFalse(enhCaps.any { it.label.contains("Ranged", ignoreCase = true) })

        val ele = testCharacter(WowClass.SHAMAN, "Elemental", 53)
        val eleCaps = SimEngine.computeStatCaps(ele, ele.baseStats, cfg, GearScoreRole.CASTER)
        assertEquals("Spell Hit, Crit & MP5", GearUpgradeBrowser.simCapSummaryTitle(eleCaps))

        val resto = testCharacter(WowClass.SHAMAN, "Restoration", 60)
        val restoCaps = SimEngine.computeStatCaps(resto, resto.baseStats, cfg, GearScoreRole.HEALER)
        assertEquals("Spell Crit & MP5", GearUpgradeBrowser.simCapSummaryTitle(restoCaps))

        val hunter = testCharacter(WowClass.HUNTER, "Marksmanship", 60)
        val hunterCaps = SimEngine.computeStatCaps(hunter, hunter.baseStats, cfg, GearScoreRole.PHYSICAL)
        assertEquals("Ranged Hit & Crit Caps", GearUpgradeBrowser.simCapSummaryTitle(hunterCaps))

        val mage = testCharacter(WowClass.MAGE, "Frost", 60)
        val mageCaps = SimEngine.computeStatCaps(mage, mage.baseStats, cfg, GearScoreRole.CASTER)
        assertEquals("Spell hit and crit caps", GearUpgradeBrowser.simCapSummaryTitle(mageCaps))

        val rogue = testCharacter(WowClass.ROGUE, "Combat", 60)
        val rogueCaps = SimEngine.computeStatCaps(rogue, rogue.baseStats, cfg, GearScoreRole.PHYSICAL)
        assertEquals("Melee Hit & Crit Caps", GearUpgradeBrowser.simCapSummaryTitle(rogueCaps))
    }

    @Test
    fun observationBadge_differsFromTopAvatarAcrossAllClasses() {
        WowClass.entries.forEach { wowClass ->
            listOf(false, true).forEach { matchLook ->
                val avatar = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, wowClass, matchLook)
                val badge = resolveObservationBadgeDrawableRes(wowClass, matchLook)
                assertNotEquals("Merchant observation badge must differ from avatar for $wowClass ($matchLook)", avatar, badge)
            }
        }
    }

    @Test
    fun dungeonDropIntegrationAndSortingFiltering_enrichesTsvDropRatesAndWeaponDps() {
        val sampleTsv = """
            itemId	sourceName	dropPct	sampleKills	sourceTag
            7717	Herod	36.36	11	Forever
            11815	General Angerforge	19.80	101	Forever
            12930	Jed Runewatcher	33.33	12	Forever
        """.trimIndent().lineSequence()
        MakeGoldEngine.loadForeverDropRatesFromLines(sampleTsv)

        val warrior = testCharacter(WowClass.WARRIOR, "Arms", 37, equipped = emptyList())
        val warScorer = gearScoreFor(warrior, SimConfig(levelingMode = true, leveling = true), saved = null)
        val warriorDrops = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = warrior,
            scorer = warScorer,
            currentHit = 0.0,
            maxSoonLevels = 5
        )
        val ravager = warriorDrops.firstOrNull { it.offer.item.itemId == 7717 }
        assertNotNull("Lv37 Warrior should see Ravager (Req 37)", ravager)
        assertEquals("Herod", ravager?.dropMeta?.bossOrQuest)
        assertEquals(36.36, ravager?.dropMeta?.dropPct ?: 0.0, 0.01)
        assertEquals("Equip now", ravager?.requiredLevelLabel(37))
        assertTrue(ravager?.weaponSpeedDpsLabel()?.contains("spd") == true)
        assertTrue(ravager?.weaponSpeedDpsLabel()?.contains("DPS") == true)

        val shaman = testCharacter(WowClass.SHAMAN, "Enhancement", 53)
        val shamanScorer = gearScoreFor(shaman, SimConfig(levelingMode = true, leveling = true), saved = null)
        val shamanDrops = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = shaman,
            scorer = shamanScorer,
            currentHit = 0.0,
            maxSoonLevels = 3
        )
        assertNull("Shaman cannot equip Ravager 2H Axe without issue, or Lv53 outscaled it", shamanDrops.firstOrNull { it.offer.item.itemId == 7717 })
        val hoj = shamanDrops.firstOrNull { it.offer.item.itemId == 11815 }
        assertNotNull("Lv53 Shaman should see Hand of Justice (Req 53) dungeon drop", hoj)
        assertEquals(19.80, hoj?.dropMeta?.dropPct ?: 0.0, 0.01)

        // Check sorting modes (Best pts/g, Largest +pts, Lowest gold) & Weapon subtype filtering
        val cheapRing = CatalogItem(
            itemId = 1447, name = "Ring of Saviors", slot = GearSlot.FINGER1,
            itemLevel = 56, requiredLevel = 51, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val bigAxe = CatalogItem(
            itemId = 13006, name = "Mass of McGowan", slot = GearSlot.MAIN_HAND,
            itemLevel = 57, requiredLevel = 55, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
            weaponType = WeaponType.ONE_HAND_MACE, weaponSpeedSec = 2.8,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 41.2)
        )
        val ahEntries = listOf(
            GearUpgradeBrowser.wrapAhOffer(
                UpgradeCandidateResult(cheapRing, "Band of Dust", 14.6, 5.0, "pts", "", 40_000L, 2_740L),
                shamanScorer, emptyMap(), null
            ),
            GearUpgradeBrowser.wrapAhOffer(
                UpgradeCandidateResult(bigAxe, "Weathered Battleaxe", 201.3, 40.0, "pts", "", 1_200_000L, 5_960L),
                shamanScorer, emptyMap(), null
            )
        )
        assertEquals("Req Lv 55", ahEntries[1].requiredLevelLabel(53))
        assertEquals("2.80 spd · 41.2 DPS", ahEntries[1].weaponSpeedDpsLabel())

        val byGain = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahEntries,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            slotFilter = GearFilterSlot.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            weaponSubtypeFilter = null,
            maxGoldFilter = null,
            sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertEquals(13006, byGain.first().offer.item.itemId)

        val byGold = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahEntries,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            slotFilter = GearFilterSlot.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            weaponSubtypeFilter = null,
            maxGoldFilter = null,
            sortOrder = GearUpgradeSortOrder.LOWEST_GOLD
        )
        assertEquals(1447, byGold.first().offer.item.itemId)

        val macesOnly = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahEntries,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.WEAPONS,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(listOf(13006), macesOnly.map { it.offer.item.itemId })

        val armorAndAccessories = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahEntries,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ARMOR,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(listOf(1447), armorAndAccessories.map { it.offer.item.itemId })

        // Verify curation caps a large flood (e.g., 25 cheap rings + 4 major slots) to Top 18 with per-slot cap
        val floodedPool = buildList {
            for (idx in 1..25) {
                val ring = CatalogItem(
                    itemId = 90_000 + idx,
                    name = "Green Ring #$idx",
                    slot = GearSlot.FINGER1,
                    itemLevel = 50,
                    requiredLevel = 45,
                    rarity = ItemRarity.UNCOMMON,
                    acquireType = ItemAcquireType.AH_BOE,
                    sourceLocation = "Auction House",
                    bossOrQuestName = "World Drop",
                    suitableClasses = setOf(WowClass.SHAMAN),
                    expectedOutscaleLevel = 60,
                    stats = CharacterStats(strength = 4.0)
                )
                add(
                    GearUpgradeBrowser.wrapAhOffer(
                        UpgradeCandidateResult(ring, "Empty", 4.0 + idx * 0.05, 1.0, "pts", "", 10_000L, 4_000L),
                        shamanScorer,
                        emptyMap(),
                        null
                    )
                )
            }
            val chest = CatalogItem(
                itemId = 91_001, name = "Savage Gladiator Chain", slot = GearSlot.CHEST,
                itemLevel = 57, requiredLevel = 52, rarity = ItemRarity.EPIC,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "BRD",
                bossOrQuestName = "Gorosh", suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
                stats = CharacterStats(strength = 13.0, agility = 14.0, stamina = 13.0)
            )
            add(GearUpgradeBrowser.wrapAhOffer(UpgradeCandidateResult(chest, "Empty", 48.0, 14.0, "pts", "", null, null), shamanScorer, emptyMap(), null))
            addAll(ahEntries)
        }
        val curatedGain = GearUpgradeBrowser.filterAndSortEntries(
            entries = floodedPool,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertTrue("Curated pool should stay compact (<= 18)", curatedGain.size <= GearUpgradeBrowser.CURATED_UPGRADE_LIMIT)
        assertTrue(
            "Per-slot cap prevents 25 rings from flooding curated results",
            curatedGain.count { it.filterSlot == GearFilterSlot.FINGER } <= GearUpgradeBrowser.CURATED_PER_SLOT_LIMIT
        )
        assertEquals(13006, curatedGain.first().offer.item.itemId)
        assertTrue(curatedGain.any { it.offer.item.itemId == 91_001 })

        // Curating by LOWEST_GOLD selects the cheapest rings for the per-slot cap and sorts unpriced drops after priced AH items
        val curatedByGold = GearUpgradeBrowser.filterAndSortEntries(
            entries = floodedPool,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LOWEST_GOLD
        )
        val curatedByGoldIds = curatedByGold.map { it.offer.item.itemId }.toSet()
        assertTrue(curatedByGold.size <= GearUpgradeBrowser.CURATED_UPGRADE_LIMIT)
        assertTrue(curatedByGold.count { it.filterSlot == GearFilterSlot.FINGER } <= GearUpgradeBrowser.CURATED_PER_SLOT_LIMIT)
        assertNotEquals(curatedGain.map { it.offer.item.itemId }.toSet(), curatedByGoldIds)
        assertFalse("4g ring should be displaced by 1g rings under LOWEST_GOLD curation", 1447 in curatedByGoldIds)
        assertTrue(13006 in curatedByGoldIds)
        assertTrue(91_001 in curatedByGoldIds)
        assertEquals(10_000L, curatedByGold.first().offer.ahPriceCopper)
        assertNull("Unpriced dungeon drop must not rank ahead of priced AH offers", curatedByGold.last().offer.ahPriceCopper)
        assertEquals(91_001, curatedByGold.last().offer.item.itemId)
    }

    @Test
    fun level56Shaman_fourQualifyingAhUpgradesInOneSlot_shortlistsBySelectedSortAndKeepsUnpricedBelowPriced() {
        val shaman56 = testCharacter(
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 56,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.WAIST,
                    itemId = 95_000,
                    name = "Worn Mail Belt",
                    itemLevel = 44,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(strength = 3.0, stamina = 3.0, armor = 120.0)
                )
            )
        )
        val scorer = gearScoreFor(shaman56, SimConfig(levelingMode = true, leveling = true, bossLevelDelta = 0), saved = null)
        val equippedBySlot = shaman56.equippedItems.associateBy { it.slot }

        fun makeAhWaistCandidate(id: Int, name: String, reqLevel: Int, strength: Double, agility: Double, priceCopper: Long): com.example.domain.GearBrowserEntry {
            val item = CatalogItem(
                itemId = id,
                name = name,
                slot = GearSlot.WAIST,
                itemLevel = reqLevel + 5,
                requiredLevel = reqLevel,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "World BoE Drop",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 61,
                armorType = ArmorType.MAIL,
                stats = CharacterStats(strength = strength, agility = agility, stamina = 8.0, armor = 190.0)
            )
            val worn = equippedBySlot.getValue(GearSlot.WAIST)
            val swap = scorer.explainSwap(worn.stats, item.stats, currentHit = null, slot = GearSlot.WAIST)!!
            val offer = UpgradeCandidateResult(
                item = item,
                currentItemName = worn.name,
                metricDelta = swap.totalDeltaPoints,
                pctGain = swap.gainPercent,
                metricUnit = "pts",
                longevityLabel = swap.summaryLine,
                ahPriceCopper = priceCopper,
                copperPerDps = null,
                equippedScore = swap.equippedScore,
                candidateScore = swap.candidateScore
            )
            return GearUpgradeBrowser.wrapAhOffer(offer, scorer, equippedBySlot, currentHit = null)
        }

        // Level-51 item: smaller raw +pts than the other 3, but cheapest (1g) and best pts/g
        val lv51BudgetBelt = makeAhWaistCandidate(95_051, "Budget Earthbind Cord", 51, strength = 9.0, agility = 6.0, priceCopper = 10_000L)
        val lv53Belt = makeAhWaistCandidate(95_053, "Stormhide Girdle", 53, strength = 13.0, agility = 10.0, priceCopper = 400_000L)
        val lv54Belt = makeAhWaistCandidate(95_054, "Warlord's Chain Belt", 54, strength = 15.0, agility = 12.0, priceCopper = 500_000L)
        val lv56Belt = makeAhWaistCandidate(95_056, "Tempestforged Waistguard", 56, strength = 18.0, agility = 14.0, priceCopper = 600_000L)

        // Sanity-check raw gain vs pts/g relationship
        assertTrue(lv51BudgetBelt.displayedDelta < lv53Belt.displayedDelta)
        assertTrue(lv53Belt.displayedDelta < lv54Belt.displayedDelta)
        assertTrue(lv54Belt.displayedDelta < lv56Belt.displayedDelta)
        assertTrue((lv51BudgetBelt.ptsPerGold ?: 0.0) > (lv53Belt.ptsPerGold ?: 0.0))
        assertTrue((lv51BudgetBelt.ptsPerGold ?: 0.0) > (lv54Belt.ptsPerGold ?: 0.0))
        assertTrue((lv51BudgetBelt.ptsPerGold ?: 0.0) > (lv56Belt.ptsPerGold ?: 0.0))

        // Unpriced dungeon drop in the same slot (and another slot) to confirm price-based views keep unpriced entries behind priced ones
        val dungeonBeltItem = CatalogItem(
            itemId = 95_099,
            name = "Dungeon Mail Sash",
            slot = GearSlot.WAIST,
            itemLevel = 58,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "BRD",
            bossOrQuestName = "Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.MAIL,
            stats = CharacterStats(strength = 12.0, agility = 9.0, stamina = 8.0, armor = 200.0)
        )
        val dungeonBelt = GearUpgradeBrowser.wrapAhOffer(
            UpgradeCandidateResult(dungeonBeltItem, "Worn Mail Belt", 15.0, 20.0, "pts", "", ahPriceCopper = null, copperPerDps = null),
            scorer, equippedBySlot, currentHit = null
        )
        val otherSlotBoots = CatalogItem(
            itemId = 95_100,
            name = "Slagwalker Sabatons",
            slot = GearSlot.FEET,
            itemLevel = 57,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World BoE Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            armorType = ArmorType.MAIL,
            stats = CharacterStats(strength = 11.0, agility = 10.0, stamina = 8.0, armor = 210.0)
        )
        val bootsEntry = GearUpgradeBrowser.wrapAhOffer(
            UpgradeCandidateResult(otherSlotBoots, "Empty slot", 22.0, 10.0, "pts", "", ahPriceCopper = 250_000L, copperPerDps = null),
            scorer, equippedBySlot, currentHit = null
        )

        val ahOnlyPool = listOf(lv51BudgetBelt, lv53Belt, lv54Belt, lv56Belt, bootsEntry)
        val mixedPool = ahOnlyPool + dungeonBelt

        // 1. Best pts/g puts Lv 51 budget belt into the 3-per-slot shortlist and ranks it #1
        val bestValueAh = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahOnlyPool,
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(GearUpgradeBrowser.CURATED_PER_SLOT_LIMIT, bestValueAh.count { it.filterSlot == GearFilterSlot.WAIST })
        assertTrue("Lv 51 cheapest/highest-pts/g item must make Best pts/g shortlist", bestValueAh.any { it.offer.item.itemId == 95_051 })
        assertEquals(95_051, bestValueAh.first().offer.item.itemId)
        assertTrue("Slot diversity keeps other slot upgrade", bestValueAh.any { it.offer.item.itemId == 95_100 })

        // 2. Lowest gold puts Lv 51 budget belt into the 3-per-slot shortlist and selects the 3 cheapest waist items
        val lowestGoldAh = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahOnlyPool,
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LOWEST_GOLD
        )
        assertEquals(
            setOf(95_051, 95_053, 95_054),
            lowestGoldAh.filter { it.filterSlot == GearFilterSlot.WAIST }.map { it.offer.item.itemId }.toSet()
        )
        assertEquals(95_051, lowestGoldAh.first().offer.item.itemId)

        // 3. Price-based views keep unpriced entries behind all priced AH entries
        val bestValueMixed = GearUpgradeBrowser.filterAndSortEntries(
            entries = mixedPool,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertTrue(bestValueMixed.any { it.offer.item.itemId == 95_051 })
        val firstUnpricedInValue = bestValueMixed.indexOfFirst { it.offer.ahPriceCopper == null }
        val lastPricedInValue = bestValueMixed.indexOfLast { it.offer.ahPriceCopper != null }
        assertTrue(firstUnpricedInValue == -1 || firstUnpricedInValue > lastPricedInValue)

        val lowestGoldMixed = GearUpgradeBrowser.filterAndSortEntries(
            entries = mixedPool,
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LOWEST_GOLD
        )
        assertTrue(lowestGoldMixed.any { it.offer.item.itemId == 95_051 })
        val firstUnpricedInGold = lowestGoldMixed.indexOfFirst { it.offer.ahPriceCopper == null }
        val lastPricedInGold = lowestGoldMixed.indexOfLast { it.offer.ahPriceCopper != null }
        assertTrue(firstUnpricedInGold == -1 || firstUnpricedInGold > lastPricedInGold)

        // 4. Largest +pts still selects the three strongest items in the waist slot (excluding Lv 51)
        val largestGainAh = GearUpgradeBrowser.filterAndSortEntries(
            entries = ahOnlyPool,
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        val waistIdsByGain = largestGainAh.filter { it.filterSlot == GearFilterSlot.WAIST }.map { it.offer.item.itemId }
        assertEquals(listOf(95_056, 95_054, 95_053), waistIdsByGain)
        assertFalse(95_051 in waistIdsByGain)
    }

    @Test
    fun simScreen_360dp_aboveTheFoldCards_filters_equippedStrip_dungeons_and_watchHook() {
        val sampleTsv = """
            itemId	sourceName	dropPct	sampleKills	sourceTag
            11815	General Angerforge	19.80	101	Forever
        """.trimIndent().lineSequence()
        MakeGoldEngine.loadForeverDropRatesFromLines(sampleTsv)

        val drug = testCharacter(WowClass.SHAMAN, "Enhancement", 53)
        val ringOffer = CatalogItem(
            itemId = 1447, name = "Ring of Saviors", slot = GearSlot.FINGER1,
            itemLevel = 56, requiredLevel = 51, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val maceOffer = CatalogItem(
            itemId = 13006, name = "Mass of McGowan", slot = GearSlot.MAIN_HAND,
            itemLevel = 57, requiredLevel = 57, rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
            weaponType = WeaponType.ONE_HAND_MACE, weaponSpeedSec = 2.8,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 41.2)
        )
        val scan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 12,
            positive = 2,
            skipReasons = emptyMap(),
            offers = listOf(
                UpgradeCandidateResult(ringOffer, "Band of Dust", 14.6, 5.0, "pts", "", 40_000L, 2_740L),
                UpgradeCandidateResult(maceOffer, "Weathered Battleaxe", 201.3, 40.0, "pts", "", 1_200_000L, 5_960L)
            ),
            refreshFailed = false,
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val market = mapOf(
            1447 to verifiedAhQuote(1447, "Ring of Saviors", 40_000L),
            13006 to verifiedAhQuote(13006, "Mass of McGowan", 1_200_000L)
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(drug, config, market)
        val watchedIds = mutableListOf<Int>()

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    androidx.compose.material3.Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = drug,
                                characters = listOf(drug),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            onToggleWatchItem = { watchedIds.add(it) }
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // Part 1 checks WITHOUT scrolling: no duplicate Maru avatar inside spec card, accurate cap header, and Card 1 visible above the fold
        assertTrue(composeRule.onAllNodes(hasTestTag("sim_spec_class_aura"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("gear_spec_profile_title", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_cap_summary_title") and hasText("Melee & Spell Hit / Crit Caps"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_upgrade_card_1447", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_item_level_1447")) and hasText("ilvl 56"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_req_level_1447")) and hasText("Equip now"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // De-cluttered UI checks: no EquippedGearStrip, no per-slot chip row, no Filters popup button, clean All | Armor | Weapons row
        assertTrue(composeRule.onAllNodes(hasTestTag("equipped_gear_strip"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag("ah_upgrade_slot_filters"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_filters_sheet_button"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("gear_category_filters", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_category_all", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_category_armor", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_category_weapons", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText("Top ", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Top Maru callout replaces the removed middle two-item banner and renders Maru's merchant badge
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_single_maru_observation"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_top_maru_callout"))
        composeRule.onNodeWithTag("gear_top_maru_callout", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("observation_merchant_badge", useUnmergedTree = true).assertIsDisplayed()

        // Toggle Stat Cap Bars open
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_cap_bars_toggle"))
        composeRule.onNodeWithTag("gear_cap_bars_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_cap_bars_expanded", useUnmergedTree = true).assertIsDisplayed()

        // Part 2 checks: Weapons segmented filter hides Ring of Saviors and keeps Mass of McGowan; Watch toggle fires
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_category_weapons"))
        composeRule.onNodeWithTag("gear_category_weapons").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_card_1447"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_13006"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_item_level_13006")) and hasText("ilvl 57"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_req_level_13006")) and hasText("Req Lv 57"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_weapon_speed_dps_13006")) and hasText("2.80 spd · 41.2 DPS"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("ah_upgrade_watch_13006", useUnmergedTree = true).performClick()
        assertEquals(listOf(13006), watchedIds)

        // Reset category filter back to All, switch to Dungeons source filter -> Hand of Justice drop row + comparison sheet
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_category_all"))
        composeRule.onNodeWithTag("gear_category_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_dungeons").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_11815"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_item_level_11815")) and hasText("ilvl 58"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_drop_source_11815") and hasText("19.8% drop", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_upgrade_card_11815").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("compare_raw_stat_deltas", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun gearBrowserEntry_preservesAndFormatsItemLevel_withCatalogFallbackAndZeroGuard() {
        val shaman = testCharacter(WowClass.SHAMAN, "Enhancement", 53)
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val scorer = gearScoreFor(shaman, config, saved = null)

        val explicitIlvlItem = CatalogItem(
            itemId = 9882,
            name = "Lunar Mantle",
            slot = GearSlot.SHOULDERS,
            itemLevel = 44,
            requiredLevel = 39,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 49,
            stats = CharacterStats(strength = 10.0, intellect = 10.0, armor = 43.0)
        )
        val explicitEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(explicitIlvlItem, "Old Shoulders", 12.0, 15.0, "pts", "", 4_500L, null),
            scorer = scorer,
            equippedBySlot = emptyMap(),
            currentHit = null
        )
        assertEquals(44, explicitEntry.itemLevel)
        assertEquals("ilvl 44", explicitEntry.itemLevelLabel())

        // Known catalog item with missing (0) itemLevel falls back cleanly to ForeverCatalog itemLevel
        val catalogFallbackItem = CatalogItem(
            itemId = 11815,
            name = "Hand of Justice",
            slot = GearSlot.TRINKET1,
            itemLevel = 0,
            requiredLevel = 53,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Catalog fallback",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 64,
            stats = CharacterStats(attackPower = 38.0, hastePct = 2.0)
        )
        val fallbackEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(catalogFallbackItem, "Empty slot", 20.0, 25.0, "pts", "", 100_000L, null),
            scorer = scorer,
            equippedBySlot = emptyMap(),
            currentHit = null
        )
        assertEquals(58, fallbackEntry.itemLevel)
        assertEquals("ilvl 58", fallbackEntry.itemLevelLabel())

        // Unknown item with itemLevel == 0 omits ilvl pill instead of showing "ilvl 0"
        val zeroIlvlItem = explicitIlvlItem.copy(itemId = 999_999, name = "Mystery Shoulders", itemLevel = 0)
        val zeroEntry = GearUpgradeBrowser.wrapAhOffer(
            offer = UpgradeCandidateResult(zeroIlvlItem, "Empty slot", 10.0, 10.0, "pts", "", 10_000L, null),
            scorer = scorer,
            equippedBySlot = emptyMap(),
            currentHit = null
        )
        assertEquals(0, zeroEntry.itemLevel)
        assertNull(zeroEntry.itemLevelLabel())

        // Dungeon catalog entries also preserve itemLevel
        val dungeonEntries = GearUpgradeBrowser.buildDungeonCatalogEntries(shaman, scorer, currentHit = null)
        val hoj = dungeonEntries.firstOrNull { it.offer.item.itemId == 11815 }
        assertNotNull(hoj)
        assertEquals(58, hoj!!.itemLevel)
        assertEquals("ilvl 58", hoj.itemLevelLabel())
    }
}
