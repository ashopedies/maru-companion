package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryReportedStats
import com.example.data.AuctionUpgradeScan
import com.example.data.ForeverArmoryLinkClient
import com.example.data.LedgerScanStore
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.decodeEquippedSlotItemJson
import com.example.data.encodeEquippedSlotItemJson
import com.example.data.parseOfficialForeverArmoryUrl
import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.ItemAcquireType
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UpgradeDbItemDetails
import com.example.domain.WeaponType
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.filterWhatIfSlotCandidates
import com.example.ui.components.buildUpgradeOfferSheetData
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class GearFairComparisonBatch1Test {

    private lateinit var context: Context
    private lateinit var dbFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbFile = File(context.filesDir, "forever-upgrade-items.db")
        ItemDisplayResolver.clearDynamicCachesForTest()
        dbFile.delete()
    }

    @After
    fun tearDown() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        dbFile.delete()
    }

    private fun createUpgradeDb(insertBlock: (SQLiteDatabase) -> Unit) {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Rare',
                    item_level INTEGER, required_level INTEGER,
                    item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                    slot TEXT DEFAULT '', bonding TEXT DEFAULT '', source_summary TEXT DEFAULT '',
                    is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
                    strength REAL DEFAULT 0, agility REAL DEFAULT 0, stamina REAL DEFAULT 0,
                    intellect REAL DEFAULT 0, spirit REAL DEFAULT 0, attack_power REAL DEFAULT 0,
                    ranged_attack_power REAL DEFAULT 0, spell_damage REAL DEFAULT 0, spell_power REAL DEFAULT 0,
                    healing REAL DEFAULT 0, mp5 REAL DEFAULT 0, armor REAL DEFAULT 0, bonus_armor REAL DEFAULT 0,
                    hit REAL DEFAULT 0, crit REAL DEFAULT 0, haste REAL DEFAULT 0, dps REAL DEFAULT 0,
                    dps_approx REAL DEFAULT 0, speed REAL DEFAULT 0, estimated REAL DEFAULT 0,
                    hidden REAL DEFAULT 0, junk REAL DEFAULT 0, effects TEXT DEFAULT '',
                    other_stats TEXT DEFAULT '', item_set TEXT DEFAULT '',
                    defense REAL DEFAULT 0, dodge REAL DEFAULT 0, parry REAL DEFAULT 0,
                    block REAL DEFAULT 0, block_value REAL DEFAULT 0, expertise REAL DEFAULT 0,
                    fire_res REAL DEFAULT 0, frost_res REAL DEFAULT 0, nature_res REAL DEFAULT 0,
                    shadow_res REAL DEFAULT 0, arcane_res REAL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Cloth', 1)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Leather', 1)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Mail', 40)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Shield', 1)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Miscellaneous', 1)")
            db.execSQL("INSERT INTO proficiency VALUES ('Shaman', 'Two-Handed Axes')")
            db.execSQL("INSERT INTO proficiency VALUES ('Shaman', 'One-Handed Axes')")
            db.execSQL("INSERT INTO proficiency VALUES ('Shaman', 'One-Handed Maces')")
            db.execSQL("INSERT INTO proficiency VALUES ('Shaman', 'Staves')")
            insertBlock(db)
        }
    }

    private fun saveAhSnapshot(vararg rows: Pair<Int, Long>) {
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 120_000L) / 1000L
        LedgerScanStore(context.filesDir).save(
            "forever.normal.horde.eu",
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|$observedSec|${rows.size}")
                rows.forEach { (id, copper) ->
                    appendLine("$id:$copper:$copper:2:::::")
                }
            },
            nowMs
        )
    }

    private fun shaman59(equipped: List<EquippedSlotItem>, spec: String = "Enhancement") = ForeverCharacter(
        id = "shaman_59",
        name = "Testshaman",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = 59,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    @Test
    fun pristineScorpidLeggingsVsTravelersLeggings_recoversEquippedCritAndRejectsDowngrade() = runBlocking {
        // Equipped Pristine Scorpid Leggings has fixed +1% crit (crit=14 in DB) that Armory omitted.
        // Candidate Traveler's Leggings has slightly higher Agi/Str but 0% crit — a net downgrade once crit is recovered.
        createUpgradeDb { db ->
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, agility, stamina, crit, armor)
                VALUES (15091, 'Pristine Scorpid Leggings', 3, 'Rare', 57, 52, 'Armor', 'Leather', 7, 'Legs', 18, 12, 14, 144)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, agility, stamina, armor)
                VALUES (90001, 'Traveler''s Leggings', 3, 'Rare', 58, 53, 'Armor', 'Leather', 7, 'Legs', 22, 14, 150)
                """.trimIndent()
            )
        }
        saveAhSnapshot(90001 to 250_000L)

        // Armory snapshot omits critPct on equipped Pristine Scorpid Leggings
        val equippedLegs = EquippedSlotItem(
            slot = GearSlot.LEGS,
            itemId = 15091,
            name = "Pristine Scorpid Leggings",
            itemLevel = 57,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(agility = 18.0, stamina = 12.0, armor = 144.0)
        )
        val hero = shaman59(listOf(equippedLegs))
        val scan = AuctionUpgradeScan(context).run(hero, SimConfig(leveling = true, bossLevelDelta = 0), refresh = false)
        assertNotNull(scan)
        assertNull(
            "Traveler's Leggings must NOT be recommended when Pristine Scorpid's fixed crit is recovered",
            scan!!.allRankedOffers.firstOrNull { it.item.itemId == 90001 }
        )

        // Confirm GearUpgradeBrowser.evaluateOffer agrees identically after warmFromUpgradeDb
        val candidateOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 90001,
                name = "Traveler's Leggings",
                slot = GearSlot.LEGS,
                itemLevel = 58,
                requiredLevel = 53,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Auction snapshot",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 59,
                stats = CharacterStats(agility = 22.0, stamina = 14.0, armor = 150.0)
            ),
            currentItemName = equippedLegs.name,
            metricDelta = 0.0,
            pctGain = 0.0,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = 250_000L,
            copperPerDps = null
        )
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val eval = GearUpgradeBrowser.evaluateOffer(
            offer = candidateOffer,
            scorer = scorer,
            equipped = equippedLegs,
            currentHit = null,
            equippedBySlot = mapOf(GearSlot.LEGS to equippedLegs)
        )
        assertTrue("Expected negative delta vs recovered Pristine Scorpid crit, got ${eval.deltaPoints}", eval.deltaPoints < 0.0)
    }

    @Test
    fun gatorbiteAxeVsRazorAxe_recoversEquippedWeaponSpeedForSlowEnhancementScoring() = runBlocking {
        // Gatorbite Axe (17730): slower 3.60 spd, 45.8 DPS -> hit damage 164.88
        // Razor Axe: faster 2.60 spd, 47.0 DPS -> hit damage 122.20
        // Without equipped speed, Razor Axe gains (+1.2 * 4.6 = +5.52 pts).
        // With equipped speed recovered (3.60), slowMainHandFactor gives 0.55 * (122.20 - 164.88) = -23.47 pts -> downgrade!
        createUpgradeDb { db ->
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, dps, speed)
                VALUES (17730, 'Gatorbite Axe', 3, 'Rare', 53, 48, 'Weapon', 'Two-Handed Axes', 17, 'Main Hand', 12, 12, 45.8, 3.60)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, dps, speed)
                VALUES (90002, 'Razor Axe', 3, 'Rare', 54, 49, 'Weapon', 'Two-Handed Axes', 17, 'Main Hand', 12, 12, 47.0, 2.60)
                """.trimIndent()
            )
        }
        saveAhSnapshot(90002 to 400_000L)

        // Armory snapshot omits weaponSpeedSec on Gatorbite Axe
        val gatorbite = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 17730,
            name = "Gatorbite Axe",
            itemLevel = 53,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 12.0, stamina = 12.0, weaponDps = 45.8),
            weaponSpeedSec = null
        )
        val hero = shaman59(listOf(gatorbite))
        val scan = AuctionUpgradeScan(context).run(hero, SimConfig(leveling = true, bossLevelDelta = 0), refresh = false)
        assertNotNull(scan)
        assertNull(
            "Faster Razor Axe must NOT beat slower Gatorbite Axe once equipped speed is recovered",
            scan!!.allRankedOffers.firstOrNull { it.item.itemId == 90002 }
        )

        // Verify exact calculation independently
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val expectedDpsDelta = (47.0 - 45.8) * scorer.profile.baseWeights.weaponDps
        val expectedHitDelta = scorer.profile.slowMainHandFactor * (47.0 * 2.60 - 45.8 * 3.60)
        val expectedTotal = expectedDpsDelta + expectedHitDelta
        val swap = scorer.explainSwap(
            old = gatorbite.stats,
            new = CharacterStats(strength = 12.0, stamina = 12.0, weaponDps = 47.0),
            currentHit = 0.0,
            slot = GearSlot.MAIN_HAND,
            oldSpeed = 3.60,
            newSpeed = 2.60
        )!!
        assertEquals(expectedTotal, swap.totalDeltaPoints, 1e-4)
        assertTrue(swap.totalDeltaPoints < 0.0)
    }

    @Test
    fun arcaniteReaper_twoHandedSwapDoesNotMultiplyOffHandDpsByMainHandSpeed() {
        val mh = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 90101,
            name = "One-Hand Mace",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(weaponDps = 40.0, strength = 6.0),
            weaponSpeedSec = 2.8
        )
        val oh = EquippedSlotItem(
            slot = GearSlot.OFF_HAND,
            itemId = 90102,
            name = "Off-Hand Axe",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(weaponDps = 30.0, stamina = 10.0),
            weaponSpeedSec = 1.8
        )
        val arcaniteReaper = CatalogItem(
            itemId = 12784,
            name = "Arcanite Reaper",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 63,
            requiredLevel = 58,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.CRAFTED,
            sourceLocation = "Blacksmithing",
            bossOrQuestName = "Crafted",
            suitableClasses = setOf(WowClass.SHAMAN, WowClass.WARRIOR, WowClass.PALADIN),
            expectedOutscaleLevel = 63,
            stats = CharacterStats(weaponDps = 53.9, attackPower = 62.0, stamina = 13.0),
            weaponType = WeaponType.TWO_HAND_AXE,
            weaponSpeedSec = 3.8,
            isTwoHanded = true
        )
        val hero = shaman59(listOf(mh, oh))
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())

        val swap = scorer.explainSwap(
            old = mh.stats,
            new = arcaniteReaper.stats,
            currentHit = 0.0,
            slot = GearSlot.MAIN_HAND,
            oldSpeed = 2.8,
            newSpeed = 3.8,
            displacedOffHand = oh.stats
        )!!

        // Verify slowMainHandFactor uses ONLY MH (40.0 * 2.8), NOT (40.0 + 30.0 * 0.5) * 2.8!
        val expectedMhHitGain = scorer.profile.slowMainHandFactor * (53.9 * 3.8 - 40.0 * 2.8)
        val mhHitEntry = swap.statBreakdown.first { it.first == "Main-hand hit damage" }.second
        assertEquals(expectedMhHitGain, mhHitEntry, 1e-4)

        val expectedOhDpsLoss = -30.0 * (scorer.profile.baseWeights.weaponDps * 0.5)
        val ohEntry = swap.statBreakdown.first { it.first == "Off-hand DPS" }.second
        assertEquals(expectedOhDpsLoss, ohEntry, 1e-4)

        // Exact accounting identity: equippedScore + totalDelta == candidateScore
        assertEquals(swap.equippedScore + swap.totalDeltaPoints, swap.candidateScore, 1e-4)
    }

    @Test
    fun twigOfTheWorldTree_accountsForDisplacedShieldAcrossBrowserSheetAndCampfire() {
        val mh = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 90201,
            name = "1H Caster Mace",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 10.0, healingPower = 20.0, spellPower = 10.0, weaponDps = 35.0),
            weaponSpeedSec = 2.4
        )
        val shield = EquippedSlotItem(
            slot = GearSlot.OFF_HAND,
            itemId = 90202,
            name = "Stout Buckler",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 12.0, stamina = 15.0, armor = 1800.0, healingPower = 18.0)
        )
        val twig = CatalogItem(
            itemId = 13047,
            name = "Twig of the World Tree",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.EPIC,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Stratholme",
            bossOrQuestName = "Trash",
            suitableClasses = setOf(WowClass.SHAMAN, WowClass.DRUID),
            expectedOutscaleLevel = 62,
            stats = CharacterStats(intellect = 26.0, stamina = 20.0, spirit = 20.0, healingPower = 55.0, weaponDps = 49.0),
            weaponType = WeaponType.STAFF,
            weaponSpeedSec = 2.9,
            isTwoHanded = true
        )
        val hero = shaman59(listOf(mh, shield), spec = "Restoration")
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val equippedBySlot = hero.equippedItems.associateBy { it.slot }

        val dungeonEntries = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = hero,
            scorer = scorer,
            currentHit = 0.0,
            maxSoonLevels = 3,
            catalog = listOf(twig)
        )
        val offer = dungeonEntries.single().offer
        assertTrue(offer.longevityLabel.contains("Also removes Stout Buckler"))

        val eval = GearUpgradeBrowser.evaluateOffer(
            offer = offer,
            scorer = scorer,
            equipped = mh,
            currentHit = 0.0,
            equippedBySlot = equippedBySlot
        )
        val wrapped = GearUpgradeBrowser.wrapAhOffer(offer, scorer, equippedBySlot, currentHit = 0.0)
        val sheet = buildUpgradeOfferSheetData(
            offer = offer,
            character = hero,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = null,
            profileLabel = scorer.profile.displayName,
            scorer = scorer,
            currentHit = 0.0
        )

        // All surfaces match the displaced-shield delta identically (and are strictly less than MH-only naive gain)
        val naiveMhOnlyDelta = scorer.explainSwap(mh.stats, twig.stats, 0.0, GearSlot.MAIN_HAND, 2.4, 2.9)!!.totalDeltaPoints
        assertTrue(
            "2H delta (${eval.deltaPoints}) must be strictly smaller than naive MH-only delta ($naiveMhOnlyDelta)",
            eval.deltaPoints < naiveMhOnlyDelta
        )
        assertEquals(eval.deltaPoints, dungeonEntries.single().displayedDelta, 1e-4)
        assertEquals(eval.deltaPoints, wrapped.displayedDelta, 1e-4)
        val swapComp = requireNotNull(sheet.swapComparison)
        assertEquals(eval.deltaPoints, swapComp.deltaPoints!!, 1e-4)
        assertEquals(eval.gainPercent, swapComp.gainPercent!!, 1e-4)
        assertEquals("Stout Buckler", swapComp.removedOffhandName)
        assertTrue(
            "Raw stat deltas on the unified sheet must include lost shield armor",
            swapComp.rawStatDeltas.any { it.contains("Armor") && it.startsWith("-") }
        )
    }

    @Test
    fun standaloneOffHandIsRejectedWhileTwoHandedWeaponIsEquipped() {
        val equipped2h = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 17730,
            name = "Gatorbite Axe",
            itemLevel = 53,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 12.0, stamina = 12.0, weaponDps = 45.8),
            weaponSpeedSec = 3.60
        )
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                17730 to UpgradeDbItemDetails(
                    itemId = 17730,
                    name = "Gatorbite Axe",
                    slot = GearSlot.MAIN_HAND,
                    inventoryType = 17,
                    isTwoHanded = true,
                    weaponSpeedSec = 3.60
                )
            )
        )
        val hero = shaman59(listOf(equipped2h))
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val shieldCandidate = CatalogItem(
            itemId = 90301,
            name = "Strong Buckler",
            slot = GearSlot.OFF_HAND,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "BRD",
            bossOrQuestName = "Boss",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 62,
            stats = CharacterStats(strength = 12.0, stamina = 15.0, armor = 2000.0),
            armorType = ArmorType.SHIELD,
            weaponType = WeaponType.SHIELD
        )

        val dungeon = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = hero,
            scorer = scorer,
            currentHit = 0.0,
            catalog = listOf(shieldCandidate)
        )
        assertTrue("Standalone off-hand must not be suggested while 2H is equipped", dungeon.isEmpty())

        val whatIf = filterWhatIfSlotCandidates(
            character = hero,
            slot = GearSlot.OFF_HAND,
            scorer = scorer,
            currentHit = 0.0,
            catalog = listOf(shieldCandidate)
        )
        assertTrue("What-If off-hand must be blocked while 2H is equipped", whatIf.isEmpty())

        val eval = GearUpgradeBrowser.evaluateOffer(
            offer = UpgradeCandidateResult(
                item = shieldCandidate,
                currentItemName = "Empty slot",
                metricDelta = 50.0,
                pctGain = 100.0,
                metricUnit = "pts",
                longevityLabel = "",
                ahPriceCopper = null,
                copperPerDps = null
            ),
            scorer = scorer,
            equipped = null,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.MAIN_HAND to equipped2h)
        )
        assertTrue(eval.isInvalidSwap)
        assertEquals(0.0, eval.deltaPoints, 1e-6)
    }

    @Test
    fun healingEquipmentScoresIdenticallyBeforeAndAfterEquipping_andIdenticalItemIsZero() = runBlocking {
        createUpgradeDb { db ->
            db.execSQL(
                """
                INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, intellect, spell_power, armor)
                VALUES (90401, 'Healer''s Band', 3, 'Rare', 58, 53, 'Armor', 'Miscellaneous', 11, 'Finger', 10, 20, 0)
                """.trimIndent()
            )
        }
        ItemDisplayResolver.warmFromUpgradeDb(context)

        val scorer = GearScore.forCharacter(
            shaman59(emptyList(), spec = "Restoration"),
            SimConfig(leveling = true, bossLevelDelta = 0),
            emptyMap()
        )
        // Before equipping (from DB): spell_power=20 gives spellPower=20 AND healingPower=20
        val dbRingStats = ItemDisplayResolver.upgradeDbItemDetails(90401)!!.stats
        assertEquals(20.0, dbRingStats.spellPower, 1e-6)
        assertEquals(20.0, dbRingStats.healingPower, 1e-6)

        // After equipping (from Armory): healingPower omitted (0.0)
        val armoryEquippedRing = EquippedSlotItem(
            slot = GearSlot.FINGER1,
            itemId = 90401,
            name = "Healer's Band",
            itemLevel = 58,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 10.0, spellPower = 20.0)
        )
        val resolvedEquipped = GearUpgradeBrowser.resolveEquippedSlot(armoryEquippedRing)
        assertEquals(20.0, resolvedEquipped.stats.healingPower, 1e-6)

        val scoreBefore = scorer.scoreItem(dbRingStats, currentHit = 0.0, slot = GearSlot.FINGER1)
        val scoreAfter = scorer.scoreItem(resolvedEquipped.stats, currentHit = 0.0, slot = GearSlot.FINGER1)
        assertEquals(scoreBefore, scoreAfter, 1e-6)

        // Identical item comparison produces strictly 0 delta even when currentHit is null
        val sameSwap = scorer.explainSwap(
            old = dbRingStats,
            new = dbRingStats,
            currentHit = null,
            slot = GearSlot.FINGER1
        )!!
        assertEquals(0.0, sameSwap.totalDeltaPoints, 1e-6)
        assertEquals(0.0, sameSwap.gainPercent, 1e-6)
    }

    @Test
    fun effectOnlyEquippedTrinketIsNotTreatedAsEmptySlot_andWeakestRingIsPicked() {
        val effectTrinket = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 90501,
            name = "Effect Only Trinket",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats()
        )
        val statTrinket = EquippedSlotItem(
            slot = GearSlot.TRINKET2,
            itemId = 90502,
            name = "Small Stat Trinket",
            itemLevel = 45,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(strength = 4.0)
        )
        val ring1 = EquippedSlotItem(
            slot = GearSlot.FINGER1,
            itemId = 90503,
            name = "Strong Ring",
            itemLevel = 58,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 14.0, stamina = 12.0)
        )
        val ring2 = EquippedSlotItem(
            slot = GearSlot.FINGER2,
            itemId = 90504,
            name = "Weak Ring",
            itemLevel = 45,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(strength = 5.0)
        )
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                90501 to UpgradeDbItemDetails(
                    itemId = 90501,
                    name = "Effect Only Trinket",
                    slot = GearSlot.TRINKET1,
                    hasUnscoredEffects = true,
                    effectLines = listOf("Use: Increases attack speed by 20% for 15 sec.")
                )
            )
        )
        val hero = shaman59(listOf(effectTrinket, statTrinket, ring1, ring2))
        val scorer = GearScore.forCharacter(hero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val candTrinket = CatalogItem(
            itemId = 90510,
            name = "Upgrade Trinket",
            slot = GearSlot.TRINKET1,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "BRD",
            bossOrQuestName = "Boss",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 62,
            stats = CharacterStats(strength = 10.0)
        )
        val candRing = CatalogItem(
            itemId = 90511,
            name = "Upgrade Ring",
            slot = GearSlot.FINGER1,
            itemLevel = 58,
            requiredLevel = 53,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "BRD",
            bossOrQuestName = "Boss",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 62,
            stats = CharacterStats(strength = 10.0)
        )

        val entries = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = hero,
            scorer = scorer,
            currentHit = 0.0,
            catalog = listOf(candTrinket, candRing)
        )
        assertEquals(GearSlot.TRINKET2, entries.first { it.offer.item.itemId == 90510 }.offer.item.slot)
        assertEquals(GearSlot.FINGER2, entries.first { it.offer.item.itemId == 90511 }.offer.item.slot)
    }

    @Test
    fun hunterMeleeAndWarriorRogueRangedWeaponDpsAreRoutedProperly() {
        val hunter = ForeverCharacter(
            "h1", "Hunt", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE,
            WowClass.HUNTER, "Marksmanship", 60, 58, CharacterSourceType.BLIZZARD_ARMORY
        )
        val warrior = ForeverCharacter(
            "w1", "Warr", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE,
            WowClass.WARRIOR, "Arms", 60, 58, CharacterSourceType.BLIZZARD_ARMORY
        )
        val rogue = ForeverCharacter(
            "r1", "Rog", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE,
            WowClass.ROGUE, "Combat", 60, 58, CharacterSourceType.BLIZZARD_ARMORY
        )
        val config = SimConfig(leveling = false, bossLevelDelta = 3)
        val hunterScorer = GearScore.forCharacter(hunter, config, emptyMap())
        val warriorScorer = GearScore.forCharacter(warrior, config, emptyMap())
        val rogueScorer = GearScore.forCharacter(rogue, config, emptyMap())

        // Hunter melee weapon DPS is ignored (0 pts), ranged weapon DPS is scored strongly
        assertEquals(
            0.0,
            hunterScorer.compare(CharacterStats(weaponDps = 30.0), CharacterStats(weaponDps = 50.0), 0.0, GearSlot.MAIN_HAND)!!.sumOf { it.second },
            1e-6
        )
        assertTrue(
            hunterScorer.compare(CharacterStats(weaponDps = 30.0), CharacterStats(weaponDps = 50.0), 0.0, GearSlot.RANGED)!!.sumOf { it.second } > 50.0
        )

        // Warrior & Rogue ranged weapon DPS is ignored (0 pts), stat-stick agility is still scored
        assertEquals(
            0.0,
            warriorScorer.compare(CharacterStats(weaponDps = 20.0), CharacterStats(weaponDps = 45.0), 0.0, GearSlot.RANGED)!!.sumOf { it.second },
            1e-6
        )
        assertEquals(
            0.0,
            rogueScorer.compare(CharacterStats(weaponDps = 20.0), CharacterStats(weaponDps = 45.0), 0.0, GearSlot.RANGED)!!.sumOf { it.second },
            1e-6
        )
        assertTrue(
            rogueScorer.compare(CharacterStats(weaponDps = 20.0), CharacterStats(weaponDps = 45.0, agility = 10.0), 0.0, GearSlot.RANGED)!!.sumOf { it.second } > 10.0
        )
    }

    @Test
    fun armoryStatSummary_distinguishesUnavailableHitAndReportedCritWithoutDoubleCounting() {
        val hero = shaman59(
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 1,
                    name = "Helm",
                    itemLevel = 55,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(agility = 20.0, intellect = 15.0)
                )
            )
        )
        // Unknown hit, known Armory crit (11.6%)
        val capsUnknownHit = SimEngine.computeStatCaps(
            character = hero,
            stats = CharacterStats(agility = 80.0, intellect = 120.0, hitPct = 0.0),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            reportedHitPct = null,
            reportedCritPct = 11.6
        )
        val meleeHit = capsUnknownHit.first { it.label == "Melee Hit Cap" }
        assertTrue(meleeHit.isUnavailable)
        assertFalse(meleeHit.isUnderCap)
        assertEquals("Unavailable", meleeHit.sourceLabel)
        val meleeCrit = capsUnknownHit.first { it.label == "Melee Crit" }
        assertEquals(11.6, meleeCrit.currentPct, 1e-6) // NOT 11.6 + 80/20!
        assertEquals("Armory", meleeCrit.sourceLabel)

        // Unknown Armory hit, but DB-recovered gear hit = 2.0% -> marked Gear only, not authoritative
        val capsGearOnlyHit = SimEngine.computeStatCaps(
            character = hero,
            stats = CharacterStats(agility = 80.0, hitPct = 2.0),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            reportedHitPct = null,
            reportedCritPct = null
        )
        val gearHit = capsGearOnlyHit.first { it.label == "Melee Hit Cap" }
        assertFalse(gearHit.isUnavailable)
        assertEquals(2.0, gearHit.currentPct, 1e-6)
        assertEquals("Gear only", gearHit.sourceLabel)
        assertEquals("Estimate", capsGearOnlyHit.first { it.label == "Melee Crit" }.sourceLabel)
    }

    @Test
    fun persistenceAndArmoryParser_preserveWeaponSpeedAndDefensiveStats_withoutMutatingRandomSuffixes() {
        val weapon = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 17730,
            name = "Gatorbite Axe",
            itemLevel = 53,
            rarity = ItemRarity.RARE,
            enchantName = "Crusader",
            stats = CharacterStats(
                strength = 12.0,
                stamina = 12.0,
                weaponDps = 45.8,
                defense = 7.0,
                dodgePct = 1.0,
                parryPct = 2.0,
                blockPct = 3.0,
                blockValue = 25.0
            ),
            weaponSpeedSec = 3.6
        )

        // HearthCompanion JSON round-trip
        val decodedCompanion = decodeEquippedSlotItemJson(encodeEquippedSlotItemJson(weapon))
        assertEquals(3.6, decodedCompanion.weaponSpeedSec ?: 0.0, 1e-6)
        assertEquals(7.0, decodedCompanion.stats.defense, 1e-6)
        assertEquals(1.0, decodedCompanion.stats.dodgePct, 1e-6)
        assertEquals(2.0, decodedCompanion.stats.parryPct, 1e-6)
        assertEquals(3.0, decodedCompanion.stats.blockPct, 1e-6)
        assertEquals(25.0, decodedCompanion.stats.blockValue, 1e-6)

        // SharedPreferencesPersonalStore round-trip
        val store = SharedPreferencesPersonalStore(context, "batch1_persist_${System.nanoTime()}")
        val hero = shaman59(listOf(weapon))
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/character/eu/forever/test",
                locale = "en-us",
                characterId = hero.id,
                cachedCharacter = hero,
                reportedStats = ArmoryReportedStats(critPct = 11.6),
                lastSuccessfulImportMs = 1_796_555_000_000L
            )
        )
        val loaded = store.state.value.armoryProfileFor(hero)?.cachedCharacter?.equippedItems?.single()
        assertNotNull(loaded)
        assertEquals(3.6, loaded!!.weaponSpeedSec ?: 0.0, 1e-6)
        assertEquals(7.0, loaded.stats.defense, 1e-6)
        assertEquals(25.0, loaded.stats.blockValue, 1e-6)

        // Random suffix equipped green does NOT pull baked sample stats from DB, but DOES recover weapon speed
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                90601 to UpgradeDbItemDetails(
                    itemId = 90601,
                    name = "Wicked Greataxe",
                    inventoryType = 17,
                    isTwoHanded = true,
                    isEstimatedRandomEnchant = true,
                    stats = CharacterStats(intellect = 20.0, spirit = 20.0, armor = 0.0, weaponDps = 42.0),
                    weaponSpeedSec = 3.5
                )
            )
        )
        val suffixedWeapon = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 90601,
            name = "Wicked Greataxe of the Tiger",
            itemLevel = 55,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(agility = 14.0, strength = 14.0, weaponDps = 42.0)
        )
        val resolvedSuffix = GearUpgradeBrowser.resolveEquippedSlot(suffixedWeapon)
        assertEquals(0.0, resolvedSuffix.stats.intellect, 1e-6)
        assertEquals(14.0, resolvedSuffix.stats.strength, 1e-6)
        assertEquals(3.5, resolvedSuffix.weaponSpeedSec, 1e-6)
        assertTrue(resolvedSuffix.isTwoHanded)

        // Armory HTML parses explicit weapon attack_speed.value
        val url = parseOfficialForeverArmoryUrl("https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/testshaman")!!
        val html = """
            <script id="character-profile-mount-initial-state">
            var characterProfileInitialState = {
              "character": {
                "name": "Test",
                "level": 59,
                "class": {"enum": "SHAMAN", "id": 7, "name": "Shaman"},
                "faction": {"enum": "HORDE"},
                "region": "eu",
                "ruleset": {"name": "Normal"},
                "gear": {
                  "weapon": {
                    "id": 17730,
                    "slot": {"type": "MAIN_HAND"},
                    "quality": {"type": "RARE"},
                    "name": "Gatorbite Axe",
                    "weapon": {"dps": {"value": 45.8}, "attack_speed": {"value": 3.6}}
                  }
                }
              }
            };
            </script>
        """.trimIndent()
        val parsed = ForeverArmoryLinkClient().parseArmoryHtml(html, url)
        assertTrue(parsed is ArmoryFetchResult.Success)
        val mh = (parsed as ArmoryFetchResult.Success).preview.character.equippedItems.single()
        assertEquals(3.6, mh.weaponSpeedSec ?: 0.0, 1e-6)
    }

    @Test
    fun enchantStatsOnEquippedItemArePreservedWithoutDoubleCounting() {
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                15091 to UpgradeDbItemDetails(
                    itemId = 15091,
                    name = "Pristine Scorpid Leggings",
                    slot = GearSlot.LEGS,
                    stats = CharacterStats(agility = 18.0, stamina = 12.0, critPct = 1.0, armor = 144.0)
                )
            )
        )
        // Suppose Armory bakes +8 stamina armor kit into equipped stamina (12 + 8 = 20) while omitting crit
        val enchanted = EquippedSlotItem(
            slot = GearSlot.LEGS,
            itemId = 15091,
            name = "Pristine Scorpid Leggings",
            itemLevel = 57,
            rarity = ItemRarity.RARE,
            enchantName = "+8 Stamina Armor Kit",
            stats = CharacterStats(agility = 18.0, stamina = 20.0, armor = 144.0)
        )
        val resolved = GearUpgradeBrowser.resolveEquippedSlot(enchanted)
        assertEquals(20.0, resolved.stats.stamina, 1e-6) // Enchant preserved, NOT 32!
        assertEquals(18.0, resolved.stats.agility, 1e-6) // Not double-counted!
        assertEquals(1.0, resolved.stats.critPct, 1e-6)  // Missing fixed crit recovered!
    }
}
