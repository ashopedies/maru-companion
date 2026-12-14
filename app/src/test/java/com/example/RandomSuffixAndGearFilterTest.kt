package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.LedgerScanStore
import com.example.data.UpgradeScanResult
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ClassEquipmentRules
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearFilterSlot
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.RandomSuffixResolver
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.runBlocking
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeKind
import com.example.domain.GearBrowserEntry
import com.example.domain.GearCategoryFilter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class RandomSuffixAndGearFilterTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun enhancementShaman(level: Int = 54): ForeverCharacter = ForeverCharacter(
        id = "drug_freeyth_lv$level",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.FEET,
                itemId = 61920,
                name = "Southsea Mojo Boots",
                itemLevel = 47,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(armor = 85.0, stamina = 5.0, spirit = 10.0)
            )
        )
    )

    @Test
    fun randomSuffixResolver_parsesClassicGorillaStatsAndRejectsUniqueTitles() {
        val gorilla = RandomSuffixResolver.resolveExplicitSuffixStats(
            name = "Nightshade Boots of the Gorilla",
            itemLevel = 59,
            inventoryType = 8,
            rarity = ItemRarity.UNCOMMON
        )
        assertNotNull(gorilla)
        assertEquals("of the Gorilla", gorilla!!.canonicalLabel)
        assertEquals(13.0, gorilla.stats.strength, 0.01)
        assertEquals(13.0, gorilla.stats.intellect, 0.01)
        assertEquals(0.0, gorilla.stats.agility, 0.01)

        // Unique/fixed item names containing "of ..." must never be misclassified as random suffixes
        assertNull(
            RandomSuffixResolver.resolveExplicitSuffixStats(
                name = "Ring of Saviors",
                itemLevel = 56,
                inventoryType = 11,
                rarity = ItemRarity.RARE
            )
        )
        assertNull(
            RandomSuffixResolver.resolveExplicitSuffixStats(
                name = "Axe of the Deep Woods",
                itemLevel = 57,
                inventoryType = 13,
                rarity = ItemRarity.EPIC
            )
        )
    }

    @Test
    fun sqliteScan_surfacesNightshadeBootsExplicitAndBaseRandomSuffix_respectsReqLevelAndLeatherEligibility() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        dbFile.delete()
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Uncommon',
                    item_level INTEGER, required_level INTEGER,
                    item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                    slot TEXT DEFAULT '', is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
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

            // Equipped Southsea Mojo Boots
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, spirit, armor) VALUES (61920, 'Southsea Mojo Boots', 2, 'Uncommon', 47, 42, 'Armor', 'Leather', 8, 'Feet', 5, 10, 85)")
            // Real DB2 Nightshade Boots row (quality=2, estimated=1, zero fixed secondary stats)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (10222, 'Nightshade Boots', 2, 'Uncommon', 59, 54, 'Armor', 'Leather', 8, 'Feet', 105, 1)")
            // Explicit random-suffix item listing (e.g., if feed includes full suffix name)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (1022201, 'Nightshade Boots of the Gorilla', 2, 'Uncommon', 59, 54, 'Armor', 'Leather', 8, 'Feet', 105, 1)")
        }

        val pool = "forever.normal.horde.eu"
        val store = LedgerScanStore(context.filesDir)
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        val ahlPayload = buildString {
            appendLine("AHL1|forever/normal/horde/eu|$observedSec|2")
            appendLine("10222:17300:16500:35:30988:31982:15000:46540:208")
            appendLine("1022201:16800:16800:2:::::")
        }
        store.save(pool, ahlPayload, nowMs)

        // At Lv 54: Leather + Req Lv 54 are both eligible!
        val scanLv54 = AuctionUpgradeScan(context).run(
            character = enhancementShaman(level = 54),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!

        val explicitGorilla = scanLv54.offers.firstOrNull { it.item.itemId == 1022201 }
        assertNotNull("Explicit Nightshade Boots of the Gorilla must be scored into offers", explicitGorilla)
        assertEquals(ArmorType.LEATHER, explicitGorilla!!.item.armorType)
        assertEquals(13.0, explicitGorilla.item.stats.strength, 0.01)
        assertEquals(13.0, explicitGorilla.item.stats.intellect, 0.01)
        assertTrue("Nightshade Boots of the Gorilla must beat Southsea Mojo Boots", explicitGorilla.metricDelta > 5.0)
        assertEquals(16_800L, explicitGorilla.ahPriceCopper)
        assertFalse(explicitGorilla.isRandomSuffixRollEstimate)

        val baseNightshade = scanLv54.unverifiedOffers.firstOrNull { it.item.itemId == 10222 }
        assertNotNull("Base Nightshade Boots (10222) at 1g 65s must be evaluated via RandomSuffixResolver", baseNightshade)
        assertTrue(baseNightshade!!.isRandomSuffixRollEstimate)
        assertEquals(16_500L, baseNightshade.ahPriceCopper)
        assertEquals(ArmorType.LEATHER, baseNightshade.item.armorType)
        assertTrue(baseNightshade.metricDelta > 10.0)
        assertTrue(baseNightshade.longevityLabel.contains("Best roll:"))
        assertTrue(baseNightshade.longevityLabel.contains("of the Tiger"))
        val parsedLive = RandomSuffixResolver.parseTopRollsBreakdown(baseNightshade.longevityLabel)
        assertNotNull(parsedLive)
        assertTrue(parsedLive!!.bestRollLabel.contains("+13 Str, +13 Agi"))
        assertEquals(1, scanLv54.skipReasons["Random suffix / unfixed stats"])
        assertTrue(ClassEquipmentRules.canEquipArmor(WowClass.SHAMAN, 54, ArmorType.LEATHER))
        assertTrue(ClassEquipmentRules.canEquipArmor(WowClass.SHAMAN, 54, ArmorType.MAIL))

        // Verify parseTopRollsBreakdown caps runner-ups at 2 max and formats Best roll cleanly
        val parsedLegacy = RandomSuffixResolver.parseTopRollsBreakdown(
            "Top rolls: of the Gorilla (+10 Str / +10 Int), of the Tiger (+10 Str / +10 Agi), of the Falcon (+10 Agi / +10 Int), of the Bear (+10 Str / +10 Sta)"
        )
        assertEquals("of the Gorilla · +10 Str, +10 Int", parsedLegacy?.bestRollLabel)
        assertEquals(
            "of the Tiger (+10 Str/+10 Agi) · of the Falcon (+10 Agi/+10 Int)",
            parsedLegacy?.runnerUpLabel
        )

        // At Lv 53: Req Lv 54 items must be excluded
        val scanLv53 = AuctionUpgradeScan(context).run(
            character = enhancementShaman(level = 53),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!
        assertNull(scanLv53.offers.firstOrNull { it.item.itemId == 1022201 })
        assertNull(scanLv53.unverifiedOffers.firstOrNull { it.item.itemId == 10222 })
    }

    @Test
    fun simScreen_displaysBestRollAndRunnerUpsForRandomSuffixNightshadeBoots_andCategoryFilters() {
        val shaman54 = enhancementShaman(level = 54)
        val nightshadeEstimate = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 10222,
                name = "Nightshade Boots",
                slot = GearSlot.FEET,
                itemLevel = 59,
                requiredLevel = 54,
                rarity = ItemRarity.UNCOMMON,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Random suffix roll · check AH",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 54,
                stats = CharacterStats(armor = 105.0, strength = 13.0, agility = 13.0),
                armorType = ArmorType.LEATHER
            ),
            currentItemName = "Southsea Mojo Boots",
            metricDelta = 17.4,
            pctGain = 22.0,
            metricUnit = "pts",
            longevityLabel = "Random enchant on AH · verify suffix before buying\n" +
                "Top rolls: of the Gorilla (+10 Str / +10 Int), of the Tiger (+10 Str / +10 Agi), of the Falcon (+10 Agi / +10 Int), of the Bear (+10 Str / +10 Sta)",
            ahPriceCopper = 16_500L,
            copperPerDps = null,
            equippedScore = 4.0,
            candidateScore = 21.4,
            isRandomSuffixRollEstimate = true
        )
        val mailChest = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 70001,
                name = "Verified Mail Hauberk",
                slot = GearSlot.CHEST,
                itemLevel = 55,
                requiredLevel = 50,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Auction snapshot",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 54,
                stats = CharacterStats(armor = 340.0, strength = 16.0, stamina = 12.0),
                armorType = ArmorType.MAIL
            ),
            currentItemName = "Empty slot",
            metricDelta = 19.6,
            pctGain = 100.0,
            metricUnit = "pts",
            longevityLabel = "Strength +16.00 pts",
            ahPriceCopper = 50_000L,
            copperPerDps = null,
            equippedScore = 0.0,
            candidateScore = 19.6,
            isRandomSuffixRollEstimate = false
        )
        val totemRelic = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 70002,
                name = "Totem of Sustaining",
                slot = GearSlot.RANGED,
                itemLevel = 55,
                requiredLevel = 50,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Auction snapshot",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats(spellPower = 20.0)
            ),
            currentItemName = "Empty slot",
            metricDelta = 12.0,
            pctGain = 15.0,
            metricUnit = "pts",
            longevityLabel = "Spell Power +12.00 pts",
            ahPriceCopper = 80_000L,
            copperPerDps = null,
            equippedScore = 0.0,
            candidateScore = 12.0,
            isRandomSuffixRollEstimate = false
        )
        val market = mapOf(
            70001 to MarketItemSnapshot(
                itemId = 70001, name = "Verified Mail Hauberk", category = "Armor", rarity = ItemRarity.RARE,
                minBuyoutCopper = 50_000L, marketAvg7dCopper = 50_000L, quantity = 2,
                volatilityPct = 5.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = 1_796_560_000_000L, sourceLabel = "AHledger"
            ),
            70002 to MarketItemSnapshot(
                itemId = 70002, name = "Totem of Sustaining", category = "Armor", rarity = ItemRarity.RARE,
                minBuyoutCopper = 80_000L, marketAvg7dCopper = 80_000L, quantity = 1,
                volatilityPct = 5.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = 1_796_560_000_000L, sourceLabel = "AHledger"
            )
        )
        val scan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 2,
            positive = 2,
            skipReasons = mapOf("Random suffix / unfixed stats" to 1),
            offers = listOf(mailChest, totemRelic),
            refreshFailed = false,
            allRankedOffers = listOf(mailChest, totemRelic),
            unverifiedOffers = listOf(nightshadeEstimate),
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(shaman54, config, market)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = shaman54,
                                characters = listOf(shaman54),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {}
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // No slot chip clutter and no Filters popup button
        assertTrue(composeRule.onAllNodes(hasTestTag("ah_upgrade_slot_filters"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_filters_sheet_button"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // Nightshade Boots surfaces with Check AH roll pill, highlighted #1 Best roll, and compact Also good line (max 2 runners-up)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_offer_verdict_10222")) and hasText("Check AH roll"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_random_suffix_best_roll_10222") and hasText("Best roll: of the Gorilla · +10 Str, +10 Int"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_random_suffix_runners_up_10222") and
                hasText("Also good: of the Tiger (+10 Str/+10 Agi) · of the Falcon (+10 Agi/+10 Int)"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Switch segmented filter to Armor -> Nightshade Boots + Mail Hauberk stay visible, Totem relic is hidden
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_category_armor"))
        composeRule.onNodeWithTag("gear_category_armor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNodeWithTag("gear_upgrade_card_10222", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_card_70002"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // Switch segmented filter to Weapons -> Totem relic appears, Armor pieces are hidden
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_category_weapons"))
        composeRule.onNodeWithTag("gear_category_weapons").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_70002"))
        composeRule.onNodeWithTag("gear_upgrade_card_70002", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_card_10222"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_card_70001"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
    }

    private fun sampleCatalogItem(
        itemId: Int,
        name: String,
        slot: GearSlot,
        stats: CharacterStats,
        requiredLevel: Int = 45,
        itemLevel: Int = 50,
        rarity: ItemRarity = ItemRarity.RARE
    ) = CatalogItem(
        itemId = itemId,
        name = name,
        slot = slot,
        itemLevel = itemLevel,
        requiredLevel = requiredLevel,
        rarity = rarity,
        acquireType = ItemAcquireType.AH_BOE,
        sourceLocation = "Auction House",
        bossOrQuestName = "Auction snapshot",
        suitableClasses = setOf(WowClass.DRUID, WowClass.SHAMAN),
        expectedOutscaleLevel = 60,
        stats = stats
    )

    @Test
    fun boundary_zeroOrUnpricedAhQuote_and_emptyCategoryPools() {
        val unpricedItem = sampleCatalogItem(
            itemId = 99001,
            name = "Unpriced Boots",
            slot = GearSlot.FEET,
            stats = CharacterStats(strength = 10.0)
        )
        val zeroPricedItem = sampleCatalogItem(
            itemId = 99002,
            name = "Free Boots",
            slot = GearSlot.FEET,
            stats = CharacterStats(strength = 10.0)
        )
        val pricedItem = sampleCatalogItem(
            itemId = 99003,
            name = "Priced Boots",
            slot = GearSlot.FEET,
            stats = CharacterStats(strength = 10.0)
        )
        val unpricedCandidate = UpgradeCandidateResult(
            item = unpricedItem, currentItemName = "Old Boots",
            metricDelta = 10.0, pctGain = 10.0, metricUnit = "pts",
            longevityLabel = "", ahPriceCopper = null, copperPerDps = null
        )
        val zeroPricedCandidate = UpgradeCandidateResult(
            item = zeroPricedItem, currentItemName = "Old Boots",
            metricDelta = 10.0, pctGain = 10.0, metricUnit = "pts",
            longevityLabel = "", ahPriceCopper = 0L, copperPerDps = null
        )
        val pricedCandidate = UpgradeCandidateResult(
            item = pricedItem, currentItemName = "Old Boots",
            metricDelta = 10.0, pctGain = 10.0, metricUnit = "pts",
            longevityLabel = "", ahPriceCopper = 50_000L, copperPerDps = null
        )
        val unpricedEntry = GearBrowserEntry(offer = unpricedCandidate, displayedDelta = 10.0, gainPercent = 10.0, isAhOffer = true)
        val zeroEntry = GearBrowserEntry(offer = zeroPricedCandidate, displayedDelta = 10.0, gainPercent = 10.0, isAhOffer = true)
        val pricedEntry = GearBrowserEntry(offer = pricedCandidate, displayedDelta = 10.0, gainPercent = 10.0, isAhOffer = true)

        // Safe ptsPerGold calculation without divide-by-zero
        assertNull(unpricedEntry.ptsPerGold)
        assertNull(zeroEntry.ptsPerGold)
        assertNotNull(pricedEntry.ptsPerGold)

        // LOWEST_GOLD order puts 0 copper first, then 50,000 copper, then null copper (Long.MAX_VALUE)
        val sorted = GearUpgradeBrowser.filterAndSortEntries(
            entries = listOf(unpricedEntry, pricedEntry, zeroEntry),
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.LOWEST_GOLD
        )
        assertEquals(99002, sorted[0].offer.item.itemId)
        assertEquals(99003, sorted[1].offer.item.itemId)
        assertEquals(99001, sorted[2].offer.item.itemId)

        // Disjoint category filter on only armor items returns empty list cleanly
        val weaponsOnly = GearUpgradeBrowser.filterAndSortEntries(
            entries = listOf(unpricedEntry, pricedEntry),
            sourceFilter = GearUpgradeSourceFilter.ALL,
            categoryFilter = GearCategoryFilter.WEAPONS,
            sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        )
        assertTrue(weaponsOnly.isEmpty())

        // Zero total or per-slot limits return empty list
        assertTrue(GearUpgradeBrowser.curateUpgradeEntries(listOf(pricedEntry), maxTotal = 0).isEmpty())
        assertTrue(GearUpgradeBrowser.curateUpgradeEntries(listOf(pricedEntry), maxPerSlot = 0).isEmpty())
    }

    @Test
    fun boundary_level60InitialImport_baselineSightingKeepsake_withoutCelebrationArrival() {
        val level60Hero = ForeverCharacter(
            id = "wita_lv60",
            name = "Wita",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            wowClass = WowClass.PRIEST,
            spec = "Holy",
            level = 60,
            averageItemLevel = 60,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        // Milestones on initial import (previousLevel == null) record Level 60 Crest as baseline sighting
        val keepsakes = HearthCompanion.evaluateCharacterKeepsakes(
            hero = level60Hero,
            previousLevel = null,
            nowMs = 1_796_560_000_000L
        )
        val level60Crest = keepsakes.firstOrNull { it.kind == HearthKeepsakeKind.LEVEL_60_CREST }
        assertNotNull(level60Crest)
        assertTrue(level60Crest!!.isBaselineSighting)
        assertFalse(level60Crest.story.contains("reached Level 60 ("))
        assertTrue(level60Crest.story.contains("Maru noted Wita at Level 60"))

        // Arrival on initial meeting without existing baseline returns FIRST_MEETING, not a milestone celebration
        val arrival = HearthCompanion.evaluateArrival(
            activeHero = level60Hero,
            gearMemory = null,
            summary = null,
            baseline = null,
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = emptyList(),
            keepsakes = keepsakes,
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = 1_796_560_000_000L,
            nowMs = 1_796_560_000_000L
        )
        assertEquals(HearthArrivalKind.FIRST_MEETING, arrival.kind)
        assertEquals(HearthDogPose.ATTENTIVE_CLASS, arrival.dogPose)
        assertNull(arrival.keepsakeEarned)
    }

    @Test
    fun boundary_roleRespecInvalidation_updatesStatWeightsAndTopCandidate() {
        val druid = ForeverCharacter(
            id = "moofasa_lv60",
            name = "Moofasa",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.DRUID,
            spec = "Feral",
            level = 60,
            averageItemLevel = 60,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = false, leveling = false)
        val tankScore = GearScore.forRole(druid, config, GearScoreRole.TANK, ranks = emptyMap())
        val dpsScore = GearScore.forRole(druid, config, GearScoreRole.PHYSICAL, ranks = emptyMap())

        val tankKey = GearScore.scoringProfileKey(druid, config, intent = CharacterPlayIntent.TANK)
        val dpsKey = GearScore.scoringProfileKey(druid, config, intent = CharacterPlayIntent.SOLO_DAMAGE)
        assertNotEquals(tankKey, dpsKey)

        val defensiveStats = CharacterStats(armor = 260.0, defense = 10.0, stamina = 10.0)
        val offensiveStats = CharacterStats(strength = 30.0, attackPower = 40.0)

        val tankDefScore = tankScore.scoreItem(defensiveStats, slot = GearSlot.MAIN_HAND)
        val tankOffScore = tankScore.scoreItem(offensiveStats, slot = GearSlot.MAIN_HAND)
        val dpsDefScore = dpsScore.scoreItem(defensiveStats, slot = GearSlot.MAIN_HAND)
        val dpsOffScore = dpsScore.scoreItem(offensiveStats, slot = GearSlot.MAIN_HAND)

        // Defensive piece wins for Tank role; offensive piece wins for Cat DPS role
        assertTrue("Defensive piece should score higher for Tank: $tankDefScore vs $tankOffScore", tankDefScore > tankOffScore)
        assertTrue("Offensive piece should score higher for DPS: $dpsOffScore vs $dpsDefScore", dpsOffScore > dpsDefScore)
    }
}

