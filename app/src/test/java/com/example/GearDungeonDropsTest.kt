package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.advisor.MaruDreamSelector
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.domain.ArmorType
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DropCreatureRank
import com.example.domain.DungeonDropCatalog
import com.example.domain.DungeonDropIndex
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearBrowserEntry
import com.example.domain.GearCategoryFilter
import com.example.domain.GearComparisonVerdict
import com.example.domain.GearDataSafety
import com.example.domain.GearFilterSlot
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.ItemAcquireType
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemDropSource
import com.example.domain.ItemRarity
import com.example.domain.ItemSourceSummaryParser
import com.example.domain.MakeGoldEngine
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.ScoringAttackStyle
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UpgradeDbItemDetails
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.CLASSIC_STATS_NOTE
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearDungeonDropsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbFile get() = File(context.filesDir, "forever-upgrade-items.db")
    private val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)

    private fun cleanup() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        MakeGoldEngine.clearForeverDropRatesForTest()
        dbFile.delete()
    }

    @Before
    fun setUp() = cleanup()

    @After
    fun tearDown() = cleanup()

    private companion object {
        const val ARGELMACH = "Drop: Golem Lord Argelmach (lvl 57 elite, Blackrock Depths, 25%)"
        const val GEDDON = "Drop: Baron Geddon (lvl 63 boss, Molten Core (raid), 7.84%)"
        const val SEVEN = "Chest/object: Chest of The Seven (Blackrock Depths, 25%)"
        val STRONG = CharacterStats(strength = 25.0, stamina = 10.0, armor = 200.0)
    }

    private fun worn(slot: GearSlot, id: Int, itemLevel: Int = 45, stats: CharacterStats = CharacterStats(strength = 3.0, armor = 100.0)) =
        EquippedSlotItem(slot, id, "Worn ${slot.label}", itemLevel, ItemRarity.UNCOMMON, stats = stats)

    private fun hero(
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        level: Int = 53,
        faction: WowFaction = WowFaction.HORDE,
        equipped: List<EquippedSlotItem> = listOf(worn(GearSlot.CHEST, 94001), worn(GearSlot.WAIST, 94002))
    ) = ForeverCharacter(
        id = "dungeon_hero",
        name = "Testhero",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = faction,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 45,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private fun scorer(hero: ForeverCharacter) = gearScoreFor(hero, config, saved = null)

    private fun dbItem(
        id: Int,
        source: String = ARGELMACH,
        name: String = "Test Item $id",
        slot: GearSlot = GearSlot.CHEST,
        inventoryType: Int = 5,
        itemClass: String = "Armor",
        subclass: String = "Mail",
        rarity: ItemRarity = ItemRarity.RARE,
        itemLevel: Int = 50,
        requiredLevel: Int = 50,
        stats: CharacterStats = STRONG
    ) = UpgradeDbItemDetails(
        itemId = id, name = name, rarity = rarity, slot = slot, itemLevel = itemLevel,
        requiredLevel = requiredLevel, itemClass = itemClass, subclass = subclass, sourceSummary = source,
        stats = stats, inventoryType = inventoryType, isTwoHanded = inventoryType == 17
    )

    private fun index(vararg items: UpgradeDbItemDetails) = DungeonDropIndex.build(items.toList())

    private fun DungeonDropIndex.ids() = catalogItems(ScoringAttackStyle.MELEE).map { it.itemId }

    private fun upgradeIds(hero: ForeverCharacter, vararg items: UpgradeDbItemDetails): List<Int> =
        DungeonDropCatalog.score(index(*items), hero, scorer(hero), currentHit = null).entries.map { it.offer.item.itemId }

    private fun entry(
        id: Int,
        delta: Double,
        itemLevel: Int = 50,
        slot: GearSlot = GearSlot.CHEST,
        acquireType: ItemAcquireType = ItemAcquireType.DUNGEON,
        isMinorGain: Boolean = false,
        isLowDungeon: Boolean = false
    ): GearBrowserEntry {
        val item = ForeverCatalog.gearCatalog.first().copy(
            itemId = id, name = "Entry $id", slot = slot, itemLevel = itemLevel, acquireType = acquireType,
            armorType = ArmorType.MAIL, weaponType = null
        )
        return GearBrowserEntry(
            offer = UpgradeCandidateResult(item, "Worn", delta, 20.0, "pts", "", null, null),
            displayedDelta = delta,
            gainPercent = 20.0,
            isAhOffer = acquireType == ItemAcquireType.AH_BOE,
            itemLevel = itemLevel,
            isMinorGain = isMinorGain,
            isLowDungeon = isLowDungeon
        )
    }

    private fun List<GearBrowserEntry>.ids() = map { it.offer.item.itemId }

    // Parser

    @Test
    fun parser_readsTheFourKnownShapes() {
        fun single(text: String) = ItemSourceSummaryParser.parse(text).drops.single()

        assertEquals(
            ItemDropSource("Golem Lord Argelmach", 57, 57, DropCreatureRank.ELITE, "Blackrock Depths", dropPct = 25.0),
            single(ARGELMACH)
        )
        assertEquals(
            ItemDropSource("Gorosh the Dervish", 56, 56, DropCreatureRank.ELITE, dropPct = 15.0),
            single("Drop: Gorosh the Dervish (lvl 56 elite, 15%)")
        )
        assertEquals(
            ItemDropSource("Omgorn the Lost", 50, 50, DropCreatureRank.RARE, "Tanaris", dropPct = 20.0),
            single("Drop: Omgorn the Lost (lvl 50 rare, Tanaris, 20%)")
        )
        val raid = ItemSourceSummaryParser.parse("$GEDDON; Magmadar (lvl 63 boss, Molten Core (raid), 5%) +2 more").drops
        assertEquals(
            listOf(
                ItemDropSource("Baron Geddon", 63, 63, DropCreatureRank.BOSS, "Molten Core", isRaid = true, dropPct = 7.84),
                ItemDropSource("Magmadar", 63, 63, DropCreatureRank.BOSS, "Molten Core", isRaid = true, dropPct = 5.0)
            ),
            raid
        )
    }

    @Test
    fun parser_handlesRangesMissingPartsAndOtherSegments() {
        val parsed = ItemSourceSummaryParser.parse(
            "Drop: Plague Slime (Blue) (lvl 53-55 rare elite, Stratholme, 0.5%); Bone Chewer (lvl 26-27, Duskwood); " +
                "Nameless One; Odd Slime (Red) | Vendor: Somebody (Orgrimmar) | Chest/object: Solid Chest (0.2%)"
        )
        assertEquals(
            listOf(
                ItemDropSource("Plague Slime (Blue)", 53, 55, DropCreatureRank.RARE_ELITE, "Stratholme", dropPct = 0.5),
                ItemDropSource("Bone Chewer", 26, 27, DropCreatureRank.NORMAL, "Duskwood"),
                ItemDropSource("Nameless One"),
                ItemDropSource("Odd Slime (Red)")
            ),
            parsed.drops
        )
        assertEquals("53-55", parsed.drops[0].levelLabel())
        assertNull(parsed.drops[2].levelLabel())
        assertFalse(parsed.isWorldDrop)
        assertTrue(ItemSourceSummaryParser.parse("$ARGELMACH | World drop: 5 other creatures, lvl 1-9").isWorldDrop)
        assertTrue(ItemSourceSummaryParser.parse("").drops.isEmpty())
    }

    // Which rows count

    @Test
    fun index_keepsDungeonAndRaidDrops_andLeavesOutTheRest() {
        val index = index(
            dbItem(1),
            dbItem(2, GEDDON),
            dbItem(3, "Drop: Vaelastrasz (lvl 63 boss, Blackwing Lair, 10%)"),
            dbItem(4, "Drop: Omgorn the Lost (lvl 50 rare, Tanaris, 20%)"),
            dbItem(5, "$ARGELMACH | World drop: 502 other creatures, lvl 44-63, up to 0.88% each"),
            dbItem(6, "Vendor: Somebody"),
            dbItem(7, "Quest: Something"),
            dbItem(8, rarity = ItemRarity.COMMON),
            dbItem(9, "Drop: Skarr the Unbreakable (lvl 58 rare elite, Kalimdor, 20%)"),
            dbItem(10, itemClass = "Consumable", subclass = "Potion")
        )
        assertEquals(
            mapOf(1 to ItemAcquireType.DUNGEON, 2 to ItemAcquireType.RAID, 3 to ItemAcquireType.RAID),
            index.catalogItems(ScoringAttackStyle.MELEE).associate { it.itemId to it.acquireType }
        )
        assertEquals("Named open-world places aren't unknown", 0, index.unknownPlaceCount)
    }

    @Test
    fun missingPlace_comesFromTheSameCreature_onlyWhenItIsUnambiguous() {
        val index = index(
            dbItem(1, "Drop: Gorosh the Dervish (lvl 56 elite, 15%)"),
            dbItem(2, "Drop: Gorosh the Dervish (lvl 56 elite, Blackrock Depths, 10%)"),
            dbItem(3, "Drop: Twin Boss (lvl 56 elite, 15%)"),
            dbItem(4, "Drop: Twin Boss (lvl 56 elite, Stratholme, 10%)"),
            dbItem(5, "Drop: Twin Boss (lvl 56 elite, Scholomance, 10%)"),
            dbItem(6, "Drop: Nobody Knows (lvl 56 elite, 15%)"),
            dbItem(7, "Drop: Warden (lvl 25 elite, 15%)"),
            dbItem(8, "Drop: Warden (lvl 25 elite, The Stockade, 15%)"),
            dbItem(9, "Drop: Warden (lvl 25 elite, Stormwind Stockade, 15%)")
        )
        val places = index.catalogItems(ScoringAttackStyle.MELEE).associate { it.itemId to it.sourceLocation }
        assertEquals("Blackrock Depths", places[1])
        assertEquals("Two spellings of one dungeon aren't ambiguous", "Stormwind Stockade", places[7])
        assertEquals(setOf(1, 2, 4, 5, 7, 8, 9), places.keys)
        assertEquals(2, index.unknownPlaceCount)
    }

    @Test
    fun severalSources_useTheBestChanceInTheSameKindOfPlace() {
        val item = index(
            dbItem(
                1,
                "Drop: Baron Geddon (lvl 63 boss, Molten Core (raid), 90%); Low Boss (lvl 55 elite, Scholomance, 5%); " +
                    "High Boss (lvl 58 elite, Stratholme, 12%); Wolf (lvl 50, Tanaris, 50%)"
            )
        ).catalogItems(ScoringAttackStyle.MELEE).single()
        assertEquals(ItemAcquireType.DUNGEON, item.acquireType)
        assertEquals("Stratholme · High Boss (58) · 12.0% drop", GearUpgradeBrowser.resolveDropMeta(item)?.summaryBadge())
    }

    @Test
    fun curatedItemsWin_andNothingIsListedTwice() {
        val curatedIds = ForeverCatalog.gearCatalog.map { it.itemId }.toSet()
        val databaseCopies = curatedIds.map { dbItem(it) }.toTypedArray()
        assertEquals(listOf(1), index(*databaseCopies, dbItem(1)).ids())

        // Seal of Sylvanas is Horde only, so its database copy must not reach an Alliance character.
        val alliance = hero(level = 23, faction = WowFaction.ALLIANCE)
        val seal = dbItem(6414, slot = GearSlot.FINGER1, inventoryType = 11, subclass = "Miscellaneous", requiredLevel = 20)
        val curated = GearUpgradeBrowser.buildDungeonCatalogEntries(alliance, scorer(alliance), currentHit = null)
        assertFalse(6414 in curated.ids() + upgradeIds(alliance, seal))
        val horde = hero(level = 23)
        assertTrue(6414 in GearUpgradeBrowser.buildDungeonCatalogEntries(horde, scorer(horde), currentHit = null).ids())
    }

    @Test
    fun existingEquipRules_applyToDatabaseItems() {
        val shield = dbItem(5, slot = GearSlot.OFF_HAND, inventoryType = 14, subclass = "Shield")
        val items = arrayOf(
            dbItem(1),
            dbItem(2).copy(classMask = 1), // Warrior only
            dbItem(3).copy(classMask = 64), // Shaman only
            dbItem(4, subclass = "Plate"),
            shield,
            dbItem(6, slot = GearSlot.MAIN_HAND, inventoryType = 17, itemClass = "Weapon", subclass = "Two-Handed Sword"),
            dbItem(7, slot = GearSlot.MAIN_HAND, inventoryType = 17, itemClass = "Weapon", subclass = "Two-Handed Axe"),
            dbItem(8, requiredLevel = 56),
            dbItem(9, requiredLevel = 57),
            dbItem(10, itemLevel = 25, requiredLevel = 20),
            dbItem(11, itemClass = "Weapon", subclass = "Fishing Pole", slot = GearSlot.MAIN_HAND, inventoryType = 17)
        )
        assertEquals(setOf(1, 3, 5, 7, 8, 10), upgradeIds(hero(), *items).toSet())

        val twoHander = hero(
            equipped = listOf(worn(GearSlot.MAIN_HAND, 94003, stats = CharacterStats(weaponDps = 20.0)))
        )
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(94003 to dbItem(94003, source = "", slot = GearSlot.MAIN_HAND, inventoryType = 17, itemClass = "Weapon", subclass = "Staff"))
        )
        assertFalse("A shield doesn't fit next to a two-hander", 5 in upgradeIds(twoHander, shield))
        assertFalse("Already worn", 94001 in upgradeIds(hero(), dbItem(94001)))
        assertEquals("Young shamans can't wear mail", emptyList<Int>(), upgradeIds(hero(level = 30), dbItem(1, requiredLevel = 20)))
    }

    @Test
    fun unsafeRows_areExcluded_withTheAuctionScanRules() {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, item_level INTEGER, " +
                    "required_level INTEGER, item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER, " +
                    "strength REAL, armor REAL, dps REAL, hidden INTEGER, junk INTEGER, dps_approx INTEGER, " +
                    "suffix TEXT, estimated INTEGER, source_summary TEXT)"
            )
            fun row(
                id: Int, hidden: Int = 0, junk: Int = 0, approx: Int = 0, dps: Double = 0.0, suffix: String = "",
                quality: Int = 3, strength: Double = 20.0, name: String = "Row $id"
            ) = db.execSQL(
                "INSERT INTO items VALUES (?, ?, ?, 55, 50, 'Armor', 'Mail', 5, 64, ?, 200, ?, ?, ?, ?, ?, 1, ?)",
                arrayOf<Any>(id, name, quality, strength, dps, hidden, junk, approx, suffix, ARGELMACH)
            )
            row(1)
            row(2, hidden = 1)
            row(3, junk = 1)
            row(4, approx = 1, dps = 30.0)
            row(5, suffix = "of the Bear")
            row(6, name = "Row of the Bear")
            row(7, quality = 2, strength = 0.0)
            row(8, quality = 2)
        }
        val before = ItemDisplayResolver.upgradeDbRevision.value
        ItemDisplayResolver.warmFromUpgradeDb(context)
        assertTrue(ItemDisplayResolver.upgradeDbRevision.value > before)
        val loaded = ItemDisplayResolver.upgradeDbRevision.value
        ItemDisplayResolver.warmFromUpgradeDb(context)
        assertEquals("An unchanged file isn't loaded again", loaded, ItemDisplayResolver.upgradeDbRevision.value)

        assertEquals(GearDataSafety.UNVERIFIED, ItemDisplayResolver.upgradeDbItemDetails(2)?.unreliableReason)
        assertEquals(GearDataSafety.APPROXIMATE_DPS, ItemDisplayResolver.upgradeDbItemDetails(4)?.unreliableReason)
        val index = DungeonDropIndex.build(ItemDisplayResolver.allUpgradeDbItemDetails())
        val items = index.catalogItems(ScoringAttackStyle.MELEE)
        assertEquals(setOf(1, 8), items.map { it.itemId }.toSet())
        assertEquals(setOf(WowClass.SHAMAN), items.first().suitableClasses)
    }

    // Scoring and cards

    @Test
    fun scoring_followsSpecAndPoiseWeights() {
        val spellCrit = dbItem(1, stats = CharacterStats(intellect = 12.0, armor = 200.0)).copy(
            effectLines = listOf("Equip: Improves your chance to get a critical strike with spells by 2%."),
            isClassicEstimate = true
        )
        val strength = dbItem(2, stats = CharacterStats(strength = 14.0, armor = 200.0))
        fun best(hero: ForeverCharacter, scorer: GearScore) =
            DungeonDropCatalog.score(index(spellCrit, strength), hero, scorer, currentHit = 0.0)
                .entries.maxByOrNull { it.displayedDelta }

        val enhancement = hero()
        val elemental = hero(spec = "Elemental")
        assertEquals(2, best(enhancement, scorer(enhancement))?.offer?.item?.itemId)
        val casterBest = best(elemental, scorer(elemental))
        assertEquals(1, casterBest?.offer?.item?.itemId)
        assertEquals(2.0, casterBest!!.offer.item.stats.critPct, 0.0)

        val poise = PoiseWeightPackage(
            addonVersion = "1.0",
            defaultsRevision = 1,
            scalesByClass = mapOf(
                WowClass.SHAMAN to listOf(
                    PoiseScaleDefinition(WowClass.SHAMAN, "ENH", "Enhancement", 2, weights = mapOf("INTELLECT" to 5.0, "STRENGTH" to 0.1))
                )
            )
        )
        val poiseScorer = gearScoreFor(
            enhancement, config, saved = null, poisePackage = poise,
            poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENH")
        )
        assertTrue(poiseScorer.isUsingPoiseWeights)
        assertEquals(1, best(enhancement, poiseScorer)?.offer?.item?.itemId)
    }

    @Test
    fun badgesAndClassicNote_workForDatabaseItems() {
        val item = dbItem(1).copy(effectLines = listOf("Chance on hit: Deals 35 Nature damage."), isClassicEstimate = true)
        ItemDisplayResolver.registerUpgradeDbDetails(mapOf(1 to item))
        val hero = hero()
        val offer = DungeonDropCatalog.score(index(item), hero, scorer(hero), null).entries.single().offer
        val sheet = buildUpgradeOfferSheetData(
            offer = offer, character = hero, marketPoolLabel = "EU", observedAtEpochMs = null,
            profileLabel = "", scorer = scorer(hero), currentHit = null
        )
        assertEquals(CLASSIC_STATS_NOTE, sheet.baseItem.statsSourceNote)
        assertNotNull(sheet.swapComparison?.assessment?.unscoredEffectWarning)
    }

    @Test
    fun dropLine_showsBossLevel_andForeverNumbersWin() {
        fun badge(vararg items: UpgradeDbItemDetails) =
            GearUpgradeBrowser.resolveDropMeta(index(*items).catalogItems(ScoringAttackStyle.MELEE).single())

        assertEquals("Blackrock Depths · Golem Lord Argelmach (57) · 25.0% drop", badge(dbItem(1))?.summaryBadge())
        assertEquals(false, badge(dbItem(1))?.isForeverVerified)

        MakeGoldEngine.loadForeverDropRatesFromLines(
            sequenceOf(
                "1\tGolem Lord Argelmach\t31.5\t40\tForever",
                "2\tSome Wolf\t80\t10\tForever",
                "3\tGolem Lord Argelmach\t99\t0\tClassic est."
            )
        )
        assertEquals("Blackrock Depths · Golem Lord Argelmach (57) · 31.5% drop (40)", badge(dbItem(1))?.summaryBadge())
        assertEquals(true, badge(dbItem(1))?.isForeverVerified)
        assertEquals("Another creature's rate says nothing about this boss", 25.0, badge(dbItem(2))?.dropPct)
        assertEquals(25.0, badge(dbItem(3))?.dropPct)

        // Curated items get the level too, once the database lists their boss.
        val handOfJustice = ForeverCatalog.gearCatalog.first { it.itemId == 11815 }
        assertNull(GearUpgradeBrowser.resolveDropMeta(handOfJustice)?.bossLevel)
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(11815 to dbItem(11815, "Drop: Emperor Dagran Thaurissan (lvl 59 elite, Blackrock Depths, 10%)"))
        )
        assertEquals("59", GearUpgradeBrowser.resolveDropMeta(handOfJustice)?.bossLevel)
    }

    // Views

    @Test
    fun raids_areRemovedUntilAskedFor() {
        val entries = listOf(entry(1, 10.0), entry(2, 20.0, acquireType = ItemAcquireType.RAID), entry(3, 5.0, acquireType = ItemAcquireType.QUEST))
        assertEquals(listOf(1, 3), GearUpgradeBrowser.withoutRaidDrops(entries).ids())
    }

    @Test
    fun lowestItemLevel_ordersTiesAndUnknownLevels_andHidesOnlySmallGains() {
        val entries = listOf(
            entry(1, 10.0, itemLevel = 0),
            entry(2, 10.0, itemLevel = 40),
            entry(4, 30.0, itemLevel = 30),
            entry(3, 30.0, itemLevel = 30),
            entry(5, 40.0, itemLevel = 30),
            entry(6, 1.0, itemLevel = 10, isMinorGain = true)
        )
        val view = GearUpgradeBrowser.pageUpgradeEntries(
            entries, GearUpgradeSourceFilter.DUNGEONS, sortOrder = GearUpgradeSortOrder.LOWEST_ITEM_LEVEL
        )
        assertEquals(listOf(5, 3, 4, 2, 1), view.shown(1).ids())
        assertEquals(5, view.totalCount)
        assertEquals(1, view.hiddenMinorCount)
        assertEquals("1 minor hidden", GearUpgradeBrowser.formatHiddenUpgrades(view.hiddenMinorCount, 0))
    }

    @Test
    fun lowestItemLevel_pagesThroughEveryUpgrade_withATrueCountLine() {
        // All in one slot, which the curated view would cut to three.
        val entries = (1..84).map { entry(it, delta = 100.0 - it, itemLevel = 20 + it) }
        val view = GearUpgradeBrowser.pageUpgradeEntries(
            entries, GearUpgradeSourceFilter.DUNGEONS, sortOrder = GearUpgradeSortOrder.LOWEST_ITEM_LEVEL
        )
        fun label(pages: Int) = GearUpgradeBrowser.formatUpgradeCountSummary(
            view.shown(pages).size, view.totalCount, GearUpgradeSortOrder.LOWEST_ITEM_LEVEL
        )
        assertEquals("30 of 84 upgrades", label(1))
        assertEquals("60 of 84 upgrades", label(2))
        assertTrue(view.hasMore(2))
        assertEquals("84 upgrades", label(3))
        assertFalse(view.hasMore(3))
        assertEquals((1..84).toList(), view.shown(3).ids())
    }

    @Test
    fun largestGain_keepsSlotVarietyFirst_thenShowsTheRest() {
        val chests = (1..40).map { entry(it, delta = 100.0 - it) }
        val rings = (101..102).map { entry(it, delta = 5.0, slot = GearSlot.FINGER1) }
        val view = GearUpgradeBrowser.pageUpgradeEntries(
            chests + rings, GearUpgradeSourceFilter.DUNGEONS, sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertEquals(listOf(1, 2, 3, 101, 102), view.shown(1).ids())
        assertEquals((4..21).toList(), view.pages[1].ids())
        val everything = view.shown(view.pages.size).ids()
        assertEquals(42, everything.size)
        assertEquals((chests + rings).ids().toSet(), everything.toSet())
        assertEquals(42, view.totalCount)

        val chestOnly = GearUpgradeBrowser.pageUpgradeEntries(
            chests + rings, GearUpgradeSourceFilter.DUNGEONS, GearFilterSlot.CHEST, sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertEquals((1..18).toList(), chestOnly.shown(1).ids())
        assertEquals(40, chestOnly.totalCount)

        val auction = GearUpgradeBrowser.pageUpgradeEntries(
            (1..40).map { entry(it, delta = 100.0 - it, acquireType = ItemAcquireType.AH_BOE) },
            GearUpgradeSourceFilter.AH, sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertEquals("AH keeps its single curated page", 1, auction.pages.size)
        assertEquals(3, auction.shown(1).size)
        assertEquals(40, auction.totalCount)
    }

    @Test
    fun minorGainFlag_matchesTheAssessment() {
        val hero = hero()
        val entries = DungeonDropCatalog.score(
            index(dbItem(1), dbItem(2, stats = CharacterStats(strength = 3.5, armor = 105.0))), hero, scorer(hero), null
        ).entries
        assertEquals(setOf(1, 2), entries.ids().toSet())
        entries.forEach { entry ->
            val verdict = GearUpgradeBrowser.assessOffer(
                offer = entry.offer, scorer = scorer(hero), equipped = hero.equippedItems.first(), currentHit = null,
                equippedBySlot = hero.equippedItems.associateBy { it.slot }, character = hero
            ).verdict
            assertEquals(verdict in setOf(GearComparisonVerdict.SMALL_GAIN, GearComparisonVerdict.SIDEGRADE), entry.isMinorGain)
        }
        assertEquals(listOf(2), entries.filter { it.isMinorGain }.ids())
    }

    // Low-level dungeons and minor gains

    private fun creature(level: Int, place: String, name: String = "Boss $level $place") =
        "Drop: $name (lvl $level elite, $place, 10%)"

    private fun tabEntries(hero: ForeverCharacter, vararg items: UpgradeDbItemDetails): List<GearBrowserEntry> {
        val loaded = DungeonDropCatalog.score(index(*items), hero, scorer(hero), currentHit = null)
        return DungeonDropCatalog.markLowDungeons(loaded.entries, hero.level, loaded.dungeonTopLevels)
    }

    private fun shownIds(entries: List<GearBrowserEntry>, order: GearUpgradeSortOrder = GearUpgradeSortOrder.LARGEST_GAIN) =
        GearUpgradeBrowser.pageUpgradeEntries(entries, GearUpgradeSourceFilter.DUNGEONS, sortOrder = order)
            .pages.flatten().ids().toSet()

    @Test
    fun theReportedItems_areHiddenAtLevel59() {
        val reported = arrayOf(
            dbItem(10331, "Drop: Scarlet Centurion (lvl 38-39 elite, Scarlet Monastery, 1.35%)"),
            dbItem(7724, "Drop: Scarlet Commander Mograine (lvl 42 elite, Scarlet Monastery, 25%)"),
            dbItem(9479, "Drop: Chief Ukorz Sandscalp (lvl 48 elite, Zul'Farrak, 20%)"),
            dbItem(17767, "Drop: Meshlok the Harvester (lvl 48 rare elite, Maraudon, 33.3%)"),
            // Only sets Maraudon's highest level, as Princess Theradras does in the database.
            dbItem(1, creature(51, "Maraudon"))
        )
        val entries = tabEntries(hero(level = 59), *reported)
        assertEquals(5, entries.size)
        assertEquals(emptySet<Int>(), shownIds(entries))
    }

    @Test
    fun dungeonLevel_sevenBelowIsShown_eightBelowIsHidden() {
        val entries = tabEntries(
            hero(level = 59),
            dbItem(1, creature(52, "Sunken Temple")),
            dbItem(2, creature(51, "Maraudon"))
        )
        assertEquals(setOf(1), shownIds(entries))
    }

    @Test
    fun sunkenTemple_showsAt59And60_andScarletMonasteryAt46() {
        for (level in listOf(59, 60)) {
            val temple = dbItem(1, creature(55, "Sunken Temple"))
            assertEquals("Level $level", setOf(1), shownIds(tabEntries(hero(level = level), temple)))
        }
        val monastery = dbItem(1, creature(42, "Scarlet Monastery"), requiredLevel = 40)
        assertEquals(setOf(1), shownIds(tabEntries(hero(level = 46), monastery)))
    }

    @Test
    fun aShownDungeon_keepsItsLowBossesAndChests() {
        val entries = tabEntries(
            hero(level = 59),
            dbItem(1, creature(59, "Blackrock Depths")),
            dbItem(2, creature(48, "Blackrock Depths")),
            dbItem(3, SEVEN)
        )
        assertEquals(setOf(1, 2, 3), shownIds(entries))
    }

    @Test
    fun anItemFromTwoDungeons_namesTheOneThatIsShown() {
        val entries = tabEntries(
            hero(level = 59),
            dbItem(
                1,
                "Drop: Low Boss (lvl 42 elite, Scarlet Monastery, 90%); High Boss (lvl 59 elite, Blackrock Depths, 1%)"
            )
        )
        assertEquals("Blackrock Depths", entries.single().offer.item.sourceLocation)
        assertEquals(setOf(1), shownIds(entries))
    }

    @Test
    fun curatedPlaces_mapToTheDatabaseDungeon_andUnknownLevelsStayVisible() {
        val curatedPlaces = ForeverCatalog.gearCatalog
            .filter { it.acquireType == ItemAcquireType.DUNGEON || it.dungeonQuest }
            .map { it.sourceLocation }.distinct()
        // Every curated dungeon place must be recognised, whatever its wing is called.
        curatedPlaces.forEach { place ->
            val tops = listOf(
                "Deadmines", "Shadowfang Keep", "Blackfathom Deeps", "Scarlet Monastery", "Zul'Farrak",
                "Maraudon", "Blackrock Depths", "Blackrock Spire", "Stratholme", "Scholomance"
            ).associateWith { 20 }
            assertTrue(place, DungeonDropCatalog.isTooLow(place, 60, tops))
            assertFalse(place, DungeonDropCatalog.isTooLow(place, 60, emptyMap()))
        }
        assertTrue("The Deadmines" in curatedPlaces && "Upper Blackrock Spire" in curatedPlaces)

        fun curated(acquireType: ItemAcquireType, place: String, dungeonQuest: Boolean = false): GearBrowserEntry {
            val base = entry(1, 10.0, acquireType = acquireType)
            val item = base.offer.item.copy(sourceLocation = place, dungeonQuest = dungeonQuest)
            return base.copy(offer = base.offer.copy(item = item))
        }
        fun isLow(entry: GearBrowserEntry) = DungeonDropCatalog
            .markLowDungeons(listOf(entry), 60, mapOf("Scarlet Monastery" to 42, "Molten Core" to 20))
            .single().isLowDungeon
        assertTrue(isLow(curated(ItemAcquireType.DUNGEON, "Scarlet Monastery Cathedral")))
        assertTrue(isLow(curated(ItemAcquireType.QUEST, "Scarlet Monastery", dungeonQuest = true)))
        assertFalse("Open-world quest", isLow(curated(ItemAcquireType.QUEST, "Scarlet Monastery")))
        assertFalse(isLow(curated(ItemAcquireType.CRAFTED, "Scarlet Monastery")))
        assertFalse(isLow(curated(ItemAcquireType.RAID, "Molten Core")))
        assertFalse("Unknown level", isLow(curated(ItemAcquireType.DUNGEON, "Alcaz Prison")))
    }

    @Test
    fun hiddenEntries_areLeftOutOfBothOrders_countsAndPages() {
        val entries = (1..40).map { entry(it, delta = 100.0 - it) } +
            entry(41, 200.0, isMinorGain = true) +
            entry(42, 200.0, isLowDungeon = true) +
            entry(43, 200.0, isMinorGain = true, isLowDungeon = true)
        for (order in GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.DUNGEONS)) {
            val view = GearUpgradeBrowser.pageUpgradeEntries(entries, GearUpgradeSourceFilter.DUNGEONS, sortOrder = order)
            assertEquals((1..40).toSet(), view.pages.flatten().ids().toSet())
            assertEquals(40, view.pages.flatten().size)
            assertEquals(40, view.totalCount)
            assertEquals(1, view.hiddenMinorCount)
            assertEquals("Both reasons count once, as low-level", 2, view.hiddenLowDungeonCount)
        }
    }

    @Test
    fun hiddenLine_andEmptyState_sayWhatIsHidden() {
        assertEquals("8 minor · 12 from low-level dungeons hidden", GearUpgradeBrowser.formatHiddenUpgrades(8, 12))
        assertEquals("8 minor hidden", GearUpgradeBrowser.formatHiddenUpgrades(8, 0))
        assertEquals("12 from low-level dungeons hidden", GearUpgradeBrowser.formatHiddenUpgrades(0, 12))
        assertNull(GearUpgradeBrowser.formatHiddenUpgrades(0, 0))

        fun message(slot: String?, minor: Int, low: Int) = GearUpgradeBrowser.emptyListMessage(
            GearUpgradeSourceFilter.DUNGEONS, slot, GearCategoryFilter.ALL, minor, low
        )
        assertEquals("All dungeon upgrades for Head are hidden: minor or from low-level dungeons.", message("Head", 1, 1))
        assertEquals("All dungeon upgrades are hidden: from low-level dungeons.", message(null, 0, 3))
        assertEquals("No dungeon upgrades found for your character right now.", message(null, 0, 0))
    }

    @Test
    fun weakSlot_neverSwitchesAwayFromAMatch_toAHiddenOrEmptyList() {
        val entries = listOf(
            entry(1, 10.0, isLowDungeon = true),
            entry(2, 10.0, acquireType = ItemAcquireType.AH_BOE),
            entry(3, 10.0, slot = GearSlot.HEAD, isMinorGain = true)
        )
        fun target(current: GearUpgradeSourceFilter, slot: GearFilterSlot) = GearUpgradeBrowser.sourceForSlot(
            entries, current, slot, GearCategoryFilter.ALL, GearUpgradeBrowser.defaultSortOrder(current)
        )
        assertEquals(GearUpgradeSourceFilter.AH, target(GearUpgradeSourceFilter.DUNGEONS, GearFilterSlot.CHEST))
        assertEquals(GearUpgradeSourceFilter.AH, target(GearUpgradeSourceFilter.AH, GearFilterSlot.CHEST))
        // Neither source can show a head item, so the current one stays and explains itself.
        assertEquals(GearUpgradeSourceFilter.DUNGEONS, target(GearUpgradeSourceFilter.DUNGEONS, GearFilterSlot.HEAD))
    }

    @Test
    fun auctionResults_andDreams_areUnaffected() {
        val auction = listOf(entry(1, 10.0, acquireType = ItemAcquireType.AH_BOE))
        val marked = DungeonDropCatalog.markLowDungeons(auction, 60, mapOf("Scarlet Monastery" to 42))
        assertEquals(auction, marked)
        val view = GearUpgradeBrowser.pageUpgradeEntries(
            marked, GearUpgradeSourceFilter.AH, sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertEquals(listOf(1), view.shown(1).ids())
        assertNull(GearUpgradeBrowser.formatHiddenUpgrades(view.hiddenMinorCount, view.hiddenLowDungeonCount))

        // A dream can still come from a dungeon that the tab now hides.
        val hero = hero(level = 59)
        fun dreams() = MaruDreamSelector.findEligibleLootCandidates(hero, scorer(hero))
        val before = dreams()
        ItemDisplayResolver.registerUpgradeDbDetails(mapOf(1 to dbItem(1, creature(20, "Scarlet Monastery"))))
        tabEntries(hero, dbItem(1, creature(20, "Scarlet Monastery")))
        assertEquals(before, dreams())
    }

    // Living without the All tab

    @Test
    fun savedAllState_andSortOrders_fallBackSafely() {
        assertEquals(GearUpgradeSourceFilter.DUNGEONS, GearUpgradeBrowser.resolveSourceFilter("ALL"))
        assertEquals(GearUpgradeSourceFilter.DUNGEONS, GearUpgradeBrowser.resolveSourceFilter(null))
        assertEquals(GearUpgradeSourceFilter.AH, GearUpgradeBrowser.resolveSourceFilter("AH"))

        val decoded = GearUpgradeBrowser.decodeSortOrdersBySource("AH=LOWEST_ITEM_LEVEL,DUNGEONS=LOWEST_ITEM_LEVEL,ALL=LARGEST_GAIN")
        assertEquals(GearUpgradeSortOrder.BEST_VALUE, decoded[GearUpgradeSourceFilter.AH])
        assertEquals(GearUpgradeSortOrder.LOWEST_ITEM_LEVEL, decoded[GearUpgradeSourceFilter.DUNGEONS])
        assertEquals(decoded, GearUpgradeBrowser.decodeSortOrdersBySource(GearUpgradeBrowser.encodeSortOrdersBySource(decoded)))
    }

    @Test
    fun weakSlot_staysOnASourceWithAMatch_orSwitches() {
        val entries = listOf(entry(1, 10.0), entry(2, 10.0, slot = GearSlot.HEAD, acquireType = ItemAcquireType.AH_BOE))
        fun target(current: GearUpgradeSourceFilter, slot: GearFilterSlot) = GearUpgradeBrowser.sourceForSlot(
            entries, current, slot, GearCategoryFilter.ALL, GearUpgradeBrowser.defaultSortOrder(current)
        )
        assertEquals(GearUpgradeSourceFilter.DUNGEONS, target(GearUpgradeSourceFilter.DUNGEONS, GearFilterSlot.CHEST))
        assertEquals(GearUpgradeSourceFilter.AH, target(GearUpgradeSourceFilter.DUNGEONS, GearFilterSlot.HEAD))
        assertEquals(GearUpgradeSourceFilter.DUNGEONS, target(GearUpgradeSourceFilter.AH, GearFilterSlot.CHEST))
        assertEquals(GearUpgradeSourceFilter.AH, target(GearUpgradeSourceFilter.AH, GearFilterSlot.HEAD))
    }

    @Test
    fun dreams_ignoreDatabaseDrops() {
        val hero = hero()
        fun dreams() = MaruDreamSelector.findEligibleLootCandidates(hero, scorer(hero))
        val before = dreams()
        assertTrue(before.isNotEmpty())
        val drops = (1..20).map { dbItem(it, stats = CharacterStats(strength = 200.0)) }
        ItemDisplayResolver.registerUpgradeDbDetails(drops.associateBy { it.itemId })
        assertEquals(before, dreams())
    }

    // Chests and the new dungeons

    @Test
    fun parser_readsChestSources_separatelyFromCreatures() {
        fun chests(text: String) = ItemSourceSummaryParser.parse(text).chests

        assertEquals(
            listOf(ItemDropSource("Chest of The Seven", place = "Blackrock Depths", dropPct = 25.0)),
            chests(SEVEN)
        )
        assertEquals(
            listOf(
                ItemDropSource("Battered Chest", dropPct = 14.3),
                ItemDropSource("Alliance Chest", dropPct = 0.301)
            ),
            chests("Chest/object: Battered Chest (14.3%); Alliance Chest (0.301%) +5 more")
        )
        assertEquals(
            listOf(ItemDropSource("Coffer", place = "Blackrock Depths")),
            chests("Chest/object: Coffer (Blackrock Depths)")
        )
        val mixed = ItemSourceSummaryParser.parse("$ARGELMACH | $SEVEN")
        assertEquals(listOf("Golem Lord Argelmach"), mixed.drops.map { it.creatureName })
        assertEquals(listOf("Chest of The Seven"), mixed.chests.map { it.creatureName })
    }

    @Test
    fun chestDrops_countOnlyWithAKnownPlace() {
        val index = index(
            dbItem(1, SEVEN),
            dbItem(2, "Chest/object: Battered Chest (14.3%); Alliance Chest (0.301%) +5 more"),
            dbItem(3, "Chest/object: Cache of the Firelord (Molten Core (raid), 20%)"),
            dbItem(4, "$SEVEN | World drop: 502 other creatures, lvl 44-63, up to 0.88% each"),
            dbItem(5, "Chest/object: Sunken Chest (Tanaris, 30%)"),
            // A chest never borrows a place from another row with the same chest name.
            dbItem(6, "Chest/object: Chest of The Seven (25%)"),
            dbItem(7, "Drop: Nobody Knows (lvl 56 elite, 15%) | $SEVEN")
        )
        assertEquals(
            mapOf(1 to ItemAcquireType.DUNGEON, 3 to ItemAcquireType.RAID, 7 to ItemAcquireType.DUNGEON),
            index.catalogItems(ScoringAttackStyle.MELEE).associate { it.itemId to it.acquireType }
        )
        assertEquals(0, index.unknownPlaceCount)
    }

    @Test
    fun chestAndCreature_showTheBetterChance_andChestsHaveNoLevel() {
        fun badge(source: String) = GearUpgradeBrowser.resolveDropMeta(
            index(dbItem(1, source)).catalogItems(ScoringAttackStyle.MELEE).single()
        )?.summaryBadge()

        assertEquals("Blackrock Depths · Chest of The Seven · 25.0% drop", badge(SEVEN))
        assertEquals(
            "Blackrock Depths · Chest of The Seven · 25.0% drop",
            badge("Drop: Some Guard (lvl 55 elite, Blackrock Depths, 2%) | $SEVEN")
        )
        assertEquals(
            "Blackrock Depths · Golem Lord Argelmach (57) · 25.0% drop",
            badge("$ARGELMACH | Chest/object: Poor Chest (Blackrock Depths, 1%)")
        )
    }

    @Test
    fun newDungeons_matchTheirVariants_butNotOpenWorldPlaces() {
        val matching = listOf(
            "The Hall of Thanes" to "The Hall of Thanes",
            "hall of thanes" to "The Hall of Thanes",
            "Ruins of Lordaeron" to "Ruins of Lordaeron",
            "Excavation Site: Wetlands" to "Excavation Site: Wetlands",
            "The City of Dalaran" to "City of Dalaran",
            "Drowned City" to "The Drowned City",
            "KROL\u2019DOK STRONGHOLD" to "Krol'dok Stronghold",
            "Alcaz Prison" to "Alcaz Prison",
            "Blackmaw Hold" to "Blackmaw Hold",
            "Shaper\u2019s Terrace" to "The Shaper's Terrace"
        )
        matching.forEachIndexed { i, (place, shown) ->
            val item = index(dbItem(i + 1, "Drop: Somebody (lvl 55 elite, $place, 10%)"))
                .catalogItems(ScoringAttackStyle.MELEE).single()
            assertEquals(place, shown, item.sourceLocation)
        }
        val openWorld = index(
            dbItem(1, "Drop: Somebody (lvl 55 elite, Alcaz Island, 10%)"),
            dbItem(2, "Chest/object: Some Chest (Dalaran, 10%)")
        )
        assertEquals(emptyList<Int>(), openWorld.ids())
        assertTrue(openWorld.isNewDungeonLootMissing)
    }

    @Test
    fun newDungeonNote_dependsOnTheLoadedData() {
        assertFalse("Nothing loaded says nothing", index().isNewDungeonLootMissing)
        assertTrue(index(dbItem(1)).isNewDungeonLootMissing)
        assertFalse(index(dbItem(1), dbItem(2, "Chest/object: Vault (Blackmaw Hold, 5%)")).isNewDungeonLootMissing)
    }

    @Test
    fun dreams_ignoreDatabaseChests() {
        val hero = hero()
        fun dreams() = MaruDreamSelector.findEligibleLootCandidates(hero, scorer(hero))
        val before = dreams()
        val chests = (1..20).map { dbItem(it, SEVEN, stats = CharacterStats(strength = 200.0)) }
        ItemDisplayResolver.registerUpgradeDbDetails(chests.associateBy { it.itemId })
        assertEquals(before, dreams())
    }

    private fun showNewDungeonNote(vararg items: UpgradeDbItemDetails) {
        ItemDisplayResolver.registerUpgradeDbDetails(items.associateBy { it.itemId })
        val hero = hero()
        val scan = UpgradeScanResult(1_700_000_000_000L, 1, 0, emptyMap(), emptyList(), refreshFailed = false)
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simConfig = config,
                        simResult = SimEngine.simulate(hero, config, emptyMap()),
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        ahUpgradeScan = scan
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    currentEpochDay = 20_500L
                )
            }
        }
        composeRule.waitForIdle()
        tap("ah_upgrade_scan_age")
    }

    @Test
    fun screen_showsTheNewDungeonNote_whileNoNewDungeonLootIsLoaded() {
        showNewDungeonNote(dbItem(1))
        composeRule.waitUntil(20_000) { exists("gear_new_dungeon_loot_missing") }
    }

    @Test
    fun screen_hidesTheNewDungeonNote_onceNewDungeonLootExists() {
        showNewDungeonNote(dbItem(1), dbItem(2, "Drop: Somebody (lvl 55 elite, Alcaz Prison, 10%)"))
        // The loaded drops show up as cards, so the hidden note isn't just a slow load.
        composeRule.waitUntil(20_000) { runCatching { scrollTo("gear_upgrade_card_2") }.isSuccess }
        assertFalse(exists("gear_new_dungeon_loot_missing"))
    }

    // Screen

    private fun showGearTab(hero: ForeverCharacter) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simConfig = config,
                        simResult = SimEngine.simulate(hero, config, emptyMap()),
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    currentEpochDay = 20_500L
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollTo(tag: String) = composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag(tag))

    private fun tap(tag: String) {
        scrollTo(tag)
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun exists(tag: String) =
        composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun assertCountLine(text: String) {
        scrollTo("ah_upgrade_scan_age")
        composeRule.onNode(hasAnyAncestor(hasTestTag("ah_upgrade_scan_age")) and hasText(text), useUnmergedTree = true)
            .assertIsDisplayed()
    }

    private fun assertActiveTab(text: String) {
        scrollTo("gear_active_tab_summary")
        composeRule.onNode(hasTestTag("gear_active_tab_summary") and hasText(text), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun screen_withoutDatabase_opensDungeonsWithCuratedItemsAndOneQuietLine() {
        showGearTab(hero())
        assertActiveTab("Dungeons · Largest +pts")
        assertFalse(exists("gear_source_all"))
        assertTrue(exists("gear_category_filters"))
        scrollTo("gear_dungeon_list_incomplete")
        composeRule.onNodeWithTag("gear_dungeon_list_incomplete").assertIsDisplayed()
        scrollTo("gear_upgrade_card_11726")
    }

    @Test
    fun screen_listsDatabaseDrops_byItemLevel_withPagesAndRaidChip() {
        val hero = hero()
        val drops = (1..40).map { dbItem(it, itemLevel = 5 + it, stats = STRONG.copy(strength = 25.0 + it)) }
        val raid = dbItem(500, GEDDON, itemLevel = 3)
        ItemDisplayResolver.registerUpgradeDbDetails((drops + raid).associateBy { it.itemId })
        val curated = GearUpgradeBrowser.pageUpgradeEntries(
            GearUpgradeBrowser.markMinorGains(
                GearUpgradeBrowser.buildDungeonCatalogEntries(hero, scorer(hero), currentHit = null),
                hero, scorer(hero), null, CharacterPlayIntent.AUTO
            ),
            GearUpgradeSourceFilter.DUNGEONS, sortOrder = GearUpgradeSortOrder.LOWEST_ITEM_LEVEL
        ).totalCount
        val total = 40 + curated

        showGearTab(hero)
        assertFalse(exists("gear_dungeon_list_incomplete"))
        tap("gear_sort_toggle")
        composeRule.onNodeWithTag("gear_sort_option_LOWEST_ITEM_LEVEL").performClick()
        // The database drops are scored in the background.
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodes(hasText("30 of $total upgrades"), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        scrollTo("gear_upgrade_card_1")
        composeRule.onNode(
            hasTestTag("gear_drop_source_1") and hasText("Blackrock Depths · Golem Lord Argelmach (57) · 25.0% drop"),
            useUnmergedTree = true
        ).assertExists()
        tap("gear_show_more")
        assertCountLine("$total upgrades")

        tap("gear_include_raids")
        assertCountLine("30 of ${total + 1} upgrades")
        scrollTo("gear_upgrade_card_500")
    }

    @Test
    fun screen_clearFilters_keepsTheSource() {
        showGearTab(hero())
        tap("gear_source_ah")
        tap("gear_category_weapons")
        scrollTo("gear_clear_filters")
        composeRule.onNode(hasText("No AH upgrades found for Weapons.")).assertExists()
        tap("gear_clear_filters")
        assertActiveTab("AH · pts / gold")
        assertFalse(exists("gear_clear_filters"))
    }

    @Test
    fun screen_weakSlotCallout_focusesTheSlot_andPicksASourceWithAMatch() {
        val hero = hero(equipped = listOf(worn(GearSlot.WAIST, 94002, itemLevel = 20)))
        val belt = dbItem(1, slot = GearSlot.WAIST, inventoryType = 6)
        ItemDisplayResolver.registerUpgradeDbDetails(mapOf(1 to belt))
        showGearTab(hero)
        composeRule.waitUntil(20_000) { runCatching { scrollTo("gear_upgrade_card_1") }.isSuccess }
        tap("gear_source_ah")
        tap("gear_top_maru_callout")
        assertActiveTab("Dungeons · Largest +pts")
        scrollTo("gear_focused_slot_chip")
        assertCountLine("Top 1 upgrade")
        scrollTo("gear_upgrade_card_1")
    }
}
