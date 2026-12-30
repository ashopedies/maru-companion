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
import com.example.data.ArmoryTalent
import com.example.data.ArmoryTalentTree
import com.example.data.AuctionUpgradeScan
import com.example.data.ForeverArmoryLinkClient
import com.example.data.LedgerScanStore
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.data.rankAllAuctionOffers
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
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.GearMaruCallout
import com.example.domain.GearMaruVoice
import com.example.domain.QuoteProvenance
import com.example.domain.RandomSuffixResolver
import com.example.domain.RandomSuffixRollConfidence
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.HearthItemCatalogIndex
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.runBlocking
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeKind
import com.example.data.InMemoryPersonalStore
import com.example.domain.GearBrowserEntry
import com.example.domain.GearCategoryFilter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.resolveAhUpgradeTradeoffObservation
import com.example.ui.controllers.GearSimController
import com.example.ui.controllers.LocalWorkspaceState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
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
        assertEquals(RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL, baseNightshade.randomSuffixConfidence)
        assertTrue(baseNightshade.hasObservedForeverSuffixPool)
        assertFalse(baseNightshade.isUnverifiedRandomSuffixGuess)
        assertEquals(16_500L, baseNightshade.ahPriceCopper)
        assertEquals(ArmorType.LEATHER, baseNightshade.item.armorType)
        assertTrue(baseNightshade.metricDelta > 5.0)
        assertTrue(baseNightshade.longevityLabel.contains("Observed on Forever AH"))
        assertTrue(baseNightshade.longevityLabel.contains("Best roll:"))
        // Strictly grounded to the Forever AH observed suffix (1022201 of the Gorilla) instead of fabricating unobserved rolls
        assertTrue(baseNightshade.longevityLabel.contains("of the Gorilla"))
        assertFalse(baseNightshade.longevityLabel.contains("of the Tiger"))
        val parsedLive = RandomSuffixResolver.parseTopRollsBreakdown(baseNightshade.longevityLabel)
        assertNotNull(parsedLive)
        assertTrue(parsedLive!!.bestRollLabel.contains("+13 Str, +13 Int"))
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

        // At Lv 53, Req Lv 54 items are listed as wearable soon, but never in the wear-now shortlist
        val scanLv53 = AuctionUpgradeScan(context).run(
            character = enhancementShaman(level = 53),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!
        assertNull(scanLv53.offers.firstOrNull { it.item.itemId == 1022201 })
        assertNotNull(scanLv53.allRankedOffers.firstOrNull { it.item.itemId == 1022201 })
        assertNotNull(scanLv53.unverifiedOffers.firstOrNull { it.item.itemId == 10222 })

        // At Lv 50 they are more than three levels away
        val scanLv50 = AuctionUpgradeScan(context).run(
            character = enhancementShaman(level = 50),
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!
        assertNull(scanLv50.allRankedOffers.firstOrNull { it.item.itemId == 1022201 })
        assertNull(scanLv50.unverifiedOffers.firstOrNull { it.item.itemId == 10222 })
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
            isRandomSuffixRollEstimate = true,
            randomSuffixConfidence = RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL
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

        // Nightshade Boots surfaces with evaluated suffix in title, Check AH roll pill, ilvl 59, highlighted #1 Best roll, and compact Also good line (max 2 runners-up)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_10222")) and hasText("Nightshade Boots of the Gorilla"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_item_level_10222")) and hasText("ilvl 59"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_offer_verdict_10222")) and hasText("Check AH roll"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_random_suffix_best_roll_10222") and hasText("Best roll: +10 Str, +10 Int"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(
                hasTestTag("gear_random_suffix_best_roll_10222") and hasText("of the Gorilla", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasTestTag("gear_random_suffix_runners_up_10222") and
                hasText("Also good: of the Tiger (+10 Str/+10 Agi) · of the Falcon (+10 Agi/+10 Int)"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        val nightshadeSheet = buildUpgradeOfferSheetData(
            offer = nightshadeEstimate,
            character = shaman54,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = 1_796_560_000_000L,
            profileLabel = "Enhancement · Melee + Shocks",
            nowMs = 1_796_560_000_000L
        )
        assertEquals("Nightshade Boots of the Gorilla", nightshadeSheet.baseItem.name)
        assertEquals("Nightshade Boots of the Gorilla", nightshadeSheet.swapComparison?.candidateName)

        // Suffix tab is removed; AH tab + Armor filter keeps Nightshade Boots and hides Totem relic
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_source_suffix"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_category_armor"))
        composeRule.onNodeWithTag("gear_category_armor").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNodeWithTag("gear_upgrade_card_10222", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(composeRule.onAllNodes(hasTestTag("gear_upgrade_card_70002"), useUnmergedTree = true).fetchSemanticsNodes().isEmpty())

        // AH tab + Weapons filter -> Totem relic appears, Armor pieces are hidden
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

        // BEST_VALUE order puts the positively priced item first, ahead of null and zero-priced entries
        val sorted = GearUpgradeBrowser.filterAndSortEntries(
            entries = listOf(unpricedEntry, pricedEntry, zeroEntry),
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(99003, sorted[0].offer.item.itemId)
        assertEquals(99001, sorted[1].offer.item.itemId)
        assertEquals(99002, sorted[2].offer.item.itemId)

        // Disjoint category filter on only armor items returns empty list cleanly
        val weaponsOnly = GearUpgradeBrowser.filterAndSortEntries(
            entries = listOf(unpricedEntry, pricedEntry),
            sourceFilter = GearUpgradeSourceFilter.AH,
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

    @Test
    fun unifiedScoring_randomEnchantFeedBannerAndSwapComparison_matchExactly(): Unit = runBlocking {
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

            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, spirit, armor) VALUES (61920, 'Southsea Mojo Boots', 2, 'Uncommon', 47, 42, 'Armor', 'Leather', 8, 'Feet', 5, 10, 85)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, armor) VALUES (4045, 'Heraldic Pauldrons', 2, 'Uncommon', 40, 35, 'Armor', 'Mail', 3, 'Shoulder', 4, 4, 90)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (10222, 'Nightshade Boots', 2, 'Uncommon', 59, 54, 'Armor', 'Leather', 8, 'Feet', 105, 1)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (9882, 'Lunar Mantle', 2, 'Uncommon', 44, 39, 'Armor', 'Cloth', 3, 'Shoulder', 43, 1)")
        }

        val pool = "forever.normal.horde.eu"
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        LedgerScanStore(context.filesDir).save(
            pool,
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|$observedSec|2")
                appendLine("10222:16500:16500:35:30988:31982:15000:46540:208")
                appendLine("9882:4473:4473:10:::::")
            },
            nowMs
        )

        val hero = ForeverCharacter(
            id = "drug_freeyth_lv56_upgrade_parity",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 56,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.FEET,
                    itemId = 61920,
                    name = "Southsea Mojo Boots",
                    itemLevel = 47,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(armor = 85.0, stamina = 5.0, spirit = 10.0)
                ),
                EquippedSlotItem(
                    slot = GearSlot.SHOULDERS,
                    itemId = 4045,
                    name = "Heraldic Pauldrons",
                    itemLevel = 40,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(armor = 90.0, strength = 4.0, stamina = 4.0)
                )
            )
        )
        val config = SimConfig(FightStyle.PATCHWERK, leveling = true, bossLevelDelta = 0)
        val shamanTalents = mapOf("Mental Dexterity" to 3, "Mental Quickness" to 2, "Maelstrom Weapon" to 1)
        val scorer = GearScore.forCharacter(
            hero = hero,
            config = config,
            ranks = emptyMap(),
            intent = CharacterPlayIntent.AUTO,
            talentsAvailable = true,
            talentNames = shamanTalents
        )
        val equippedBySlot = hero.equippedItems.associateBy { it.slot }

        val scan = AuctionUpgradeScan(context).run(
            character = hero,
            config = config,
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!

        val tigerOffer = scan.unverifiedOffers.firstOrNull { it.item.itemId == 10222 }
        val gorillaOffer = scan.unverifiedOffers.firstOrNull { it.item.itemId == 9882 }
        assertNotNull("Expected Nightshade Boots (of the Tiger) estimate", tigerOffer)
        assertNotNull("Expected Lunar Mantle (of the Gorilla) estimate", gorillaOffer)

        listOf(tigerOffer!!, gorillaOffer!!).forEach { scanOffer ->
            // Simulate a stale cached offer score to confirm wrapAhOffer & Swap comparison share one live source of truth
            val staleOffer = scanOffer.copy(
                metricDelta = scanOffer.metricDelta + 42.0,
                pctGain = 999.0,
                equippedScore = 1.0,
                candidateScore = 99.0
            )
            val feedEntry = GearUpgradeBrowser.wrapAhOffer(
                offer = staleOffer,
                scorer = scorer,
                equippedBySlot = equippedBySlot,
                currentHit = null
            )
            val sheet = buildUpgradeOfferSheetData(
                offer = staleOffer,
                character = hero,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = nowMs,
                profileLabel = scorer.profile.displayName,
                scorer = scorer,
                currentHit = null,
                nowMs = nowMs
            )
            val swap = sheet.swapComparison!!

            assertEquals(swap.deltaPoints!!, feedEntry.displayedDelta, 0.0001)
            assertEquals(swap.deltaPoints, feedEntry.offer.metricDelta, 0.0001)
            assertEquals(swap.gainPercent!!, feedEntry.gainPercent, 0.0001)
            assertEquals(swap.gainPercent, feedEntry.offer.pctGain, 0.0001)
            assertEquals(swap.equippedScore!!, feedEntry.offer.equippedScore, 0.0001)
            assertEquals(swap.candidateScore!!, feedEntry.offer.candidateScore, 0.0001)
            assertNull("Random-suffix feed entry must omit ptsPerGold", feedEntry.ptsPerGold)
            assertNull("Random-suffix swap comparison must omit gainPerGold", swap.gainPerGold)
            assertEquals(swap.gainPerGold, feedEntry.ptsPerGold)
        }
    }

    @Test
    fun downgradeRandomEnchant_lunarMantleVsRockshardPauldrons_excludedFromFeedScanAndBanner(): Unit = runBlocking {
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

            // Deliberately store incomplete SQLite stats for Rockshard Pauldrons to verify Armory equipped stats win
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, armor) VALUES (17779, 'Rockshard Pauldrons', 3, 'Rare', 52, 47, 'Armor', 'Mail', 3, 'Shoulder', 3, 209)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (9882, 'Lunar Mantle', 2, 'Uncommon', 44, 39, 'Armor', 'Cloth', 3, 'Shoulder', 43, 1)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, intellect, armor) VALUES (10328, 'Lordly Armguards', 3, 'Rare', 54, 49, 'Armor', 'Mail', 9, 'Wrist', 10, 6, 4, 155)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, attack_power, hit, crit, armor) VALUES (15074, 'Black Dragonscale Helm', 3, 'Rare', 60, 55, 'Armor', 'Mail', 1, 'Head', 18, 40, 1, 1, 290)")
        }

        val pool = "forever.normal.horde.eu"
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        LedgerScanStore(context.filesDir).save(
            pool,
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|$observedSec|3")
                appendLine("9882:4473:4473:10:::::")
                appendLine("10328:20000:20000:3:::::")
                appendLine("15074:994400:994400:2:::::")
            },
            nowMs
        )

        val rockshard = EquippedSlotItem(
            slot = GearSlot.SHOULDERS,
            itemId = 17779,
            name = "Rockshard Pauldrons",
            itemLevel = 52,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(
                strength = 3.0,
                intellect = 13.0,
                spirit = 6.0,
                spellPower = 12.0,
                armor = 209.0
            )
        )
        val hero = ForeverCharacter(
            id = "drug_freeyth_lv56_downgrade",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 56,
            averageItemLevel = 54,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(rockshard)
        )
        val config = SimConfig(FightStyle.PATCHWERK, leveling = true, bossLevelDelta = 0)
        val shamanTalents = mapOf("Mental Dexterity" to 3, "Mental Quickness" to 2, "Maelstrom Weapon" to 1)
        val scorer = GearScore.forCharacter(
            hero = hero,
            config = config,
            ranks = emptyMap(),
            intent = CharacterPlayIntent.AUTO,
            talentsAvailable = true,
            talentNames = shamanTalents
        )
        val equippedBySlot = hero.equippedItems.associateBy { it.slot }

        val talentProfile = SavedArmoryProfileRecord(
            armoryUrl = "https://example.com",
            locale = "en_us",
            characterId = hero.id,
            cachedCharacter = hero,
            lastSuccessfulImportMs = nowMs,
            talentTrees = listOf(
                ArmoryTalentTree(
                    id = "enhancement",
                    name = "Enhancement",
                    spent = 6,
                    talents = listOf(
                        ArmoryTalent(29192, "Mental Dexterity", 3),
                        ArmoryTalent(30814, "Mental Quickness", 2),
                        ArmoryTalent(51530, "Maelstrom Weapon", 1)
                    )
                )
            )
        )

        // 1. Live scan must score Lunar Mantle against Armory Rockshard Pauldrons and exclude it as a downgrade
        val scan = AuctionUpgradeScan(context).run(
            character = hero,
            config = config,
            refresh = false,
            profile = talentProfile,
            intent = CharacterPlayIntent.AUTO
        )!!
        assertNull(scan.offers.firstOrNull { it.item.itemId == 9882 })
        assertNull(scan.unverifiedOffers.firstOrNull { it.item.itemId == 9882 })

        // 2. Even if a stale positive Lunar Mantle estimate exists, Swap comparison shows a negative downgrade,
        //    GearUpgradeBrowser excludes it, and resolveAhUpgradeTradeoffObservation ignores it.
        val staleLunarMantle = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 9882,
                name = "Lunar Mantle",
                slot = GearSlot.SHOULDERS,
                itemLevel = 44,
                requiredLevel = 39,
                rarity = ItemRarity.UNCOMMON,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Random suffix roll · check AH",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 49,
                stats = CharacterStats(armor = 43.0, strength = 10.0, intellect = 10.0),
                armorType = ArmorType.CLOTH
            ),
            currentItemName = "Rockshard Pauldrons",
            metricDelta = 5.75,
            pctGain = 40.0,
            metricUnit = "pts",
            longevityLabel = "Best roll: of the Gorilla · +10 Str, +10 Int\nAlso good: of the Tiger (+10 Str/+10 Agi) · of the Falcon (+10 Agi/+10 Int)",
            ahPriceCopper = 4_473L,
            copperPerDps = null,
            equippedScore = 14.4,
            candidateScore = 20.15,
            isRandomSuffixRollEstimate = true
        )
        val lunarSheet = buildUpgradeOfferSheetData(
            offer = staleLunarMantle,
            character = hero,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = nowMs,
            profileLabel = scorer.profile.displayName,
            scorer = scorer,
            currentHit = null,
            nowMs = nowMs
        )
        assertTrue(
            "Expected Lunar Mantle vs Rockshard Pauldrons to be a negative downgrade, was ${lunarSheet.swapComparison?.deltaPoints}",
            (lunarSheet.swapComparison?.deltaPoints ?: 0.0) < -0.5
        )
        assertTrue((lunarSheet.swapComparison?.gainPercent ?: 0.0) < 0.0)

        val wrappedDowngrade = GearUpgradeBrowser.wrapAhOffer(
            offer = staleLunarMantle,
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        assertTrue(wrappedDowngrade.displayedDelta < 0.0)
        assertTrue(
            GearUpgradeBrowser.filterAndSortEntries(
                entries = listOf(wrappedDowngrade),
                sourceFilter = GearUpgradeSourceFilter.AH,
                categoryFilter = GearCategoryFilter.ALL,
                sortOrder = GearUpgradeSortOrder.BEST_VALUE
            ).isEmpty()
        )

        val lordlyOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 10328,
                name = "Lordly Armguards",
                slot = GearSlot.WRIST,
                itemLevel = 54,
                requiredLevel = 49,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Auction snapshot",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 59,
                stats = CharacterStats(armor = 155.0, strength = 10.0, stamina = 6.0, intellect = 4.0),
                armorType = ArmorType.MAIL
            ),
            currentItemName = "Empty slot",
            metricDelta = 15.0,
            pctGain = 100.0,
            metricUnit = "pts",
            longevityLabel = "Strength +10.0 pts",
            ahPriceCopper = 20_000L,
            copperPerDps = null,
            equippedScore = 0.0,
            candidateScore = 15.0
        )
        val helmOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 15074,
                name = "Black Dragonscale Helm",
                slot = GearSlot.HEAD,
                itemLevel = 60,
                requiredLevel = 55,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "Auction snapshot",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats(armor = 290.0, stamina = 18.0, attackPower = 40.0, hitPct = 1.0, critPct = 1.0),
                armorType = ArmorType.MAIL
            ),
            currentItemName = "Empty slot",
            metricDelta = 39.1,
            pctGain = 100.0,
            metricUnit = "pts",
            longevityLabel = "Attack Power +20.0 pts",
            ahPriceCopper = 994_400L,
            copperPerDps = null,
            equippedScore = 0.0,
            candidateScore = 39.1
        )

        // Banner only uses genuine positive upgrades, excluding staleLunarMantle
        val banner = resolveAhUpgradeTradeoffObservation(
            offers = listOf(staleLunarMantle.copy(isRandomSuffixRollEstimate = false), lordlyOffer, helmOffer),
            scorer = scorer,
            equippedBySlot = equippedBySlot,
            currentHit = null
        )
        assertNotNull(banner)
        assertFalse(banner!!.message.contains("Lunar Mantle"))
        assertTrue(banner.message.contains("Lordly Armguards leads value"))

        // 3. SimScreen UI excludes staleLunarMantle from Gear feed while rendering genuine upgrades
        val market = mapOf(
            10328 to MarketItemSnapshot(
                itemId = 10328, name = "Lordly Armguards", category = "Armor", rarity = ItemRarity.RARE,
                minBuyoutCopper = 20_000L, marketAvg7dCopper = 20_000L, quantity = 3,
                volatilityPct = 5.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs, sourceLabel = "AHledger"
            ),
            15074 to MarketItemSnapshot(
                itemId = 15074, name = "Black Dragonscale Helm", category = "Armor", rarity = ItemRarity.RARE,
                minBuyoutCopper = 994_400L, marketAvg7dCopper = 994_400L, quantity = 2,
                volatilityPct = 5.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs, sourceLabel = "AHledger"
            )
        )
        val staleScan = UpgradeScanResult(
            observed = nowMs,
            scored = 2,
            positive = 2,
            skipReasons = emptyMap(),
            offers = listOf(lordlyOffer, helmOffer),
            refreshFailed = false,
            allRankedOffers = listOf(lordlyOffer, helmOffer),
            unverifiedOffers = listOf(staleLunarMantle),
            profileLabel = scorer.profile.displayName
        )
        val simResult = SimEngine.simulate(hero, config, market)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = staleScan,
                                marketItems = market,
                                savedArmoryProfile = talentProfile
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
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()

        assertTrue(
            "Downgrade random-enchant Lunar Mantle must not appear in Gear upgrade feed",
            composeRule.onAllNodes(hasTestTag("gear_upgrade_card_9882"), useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10328"))
        composeRule.onNodeWithTag("gear_upgrade_card_10328", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun foreverObservedSuffixes_strictlyGroundedAndAllowsCustomForeverDropsWithoutClassicArmorBans(): Unit = runBlocking {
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
                    suffix_pool TEXT DEFAULT '',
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

            // Equipped starter boots (low stats so both caster and hybrid suffixes are positive upgrades)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, armor) VALUES (61921, 'Worn Leather Boots', 2, 'Uncommon', 28, 23, 'Armor', 'Leather', 8, 'Feet', 2, 40)")
            // Base Royal Boots (Cloth) with observed Forever AH suffix rows: of the Owl & of the Eagle (NO Gorilla)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (9912, 'Royal Boots', 2, 'Uncommon', 55, 50, 'Armor', 'Cloth', 8, 'Feet', 58, 1)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (991201, 'Royal Boots of the Owl', 2, 'Uncommon', 55, 50, 'Armor', 'Cloth', 8, 'Feet', 58, 1)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (991202, 'Royal Boots of the Eagle', 2, 'Uncommon', 55, 50, 'Armor', 'Cloth', 8, 'Feet', 58, 1)")
            // Base Sorcerer Slippers (Cloth) with an explicit custom WoW: Forever suffix_pool including "of the Gorilla"
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, suffix_pool, armor, estimated) VALUES (10044, 'Sorcerer Slippers', 2, 'Uncommon', 57, 52, 'Armor', 'Cloth', 8, 'Feet', 'of the Gorilla, of the Owl', 60, 1)")
        }

        val pool = "forever.normal.horde.eu"
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        LedgerScanStore(context.filesDir).save(
            pool,
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|$observedSec|4")
                appendLine("9912:9000:9000:5:::::")
                appendLine("991201:12000:12000:2:::::")
                appendLine("991202:11000:11000:2:::::")
                appendLine("10044:9500:9500:3:::::")
            },
            nowMs
        )

        val hero = enhancementShaman(level = 54).copy(
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.FEET,
                    itemId = 61921,
                    name = "Worn Leather Boots",
                    itemLevel = 28,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(armor = 40.0, stamina = 2.0)
                )
            )
        )
        val scan = AuctionUpgradeScan(context).run(
            character = hero,
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!

        // 1. Royal Boots only evaluates observed Forever AH suffixes (Eagle / Owl) — NEVER fabricates of the Gorilla or Tiger
        val royalBoots = scan.unverifiedOffers.firstOrNull { it.item.itemId == 9912 }
        assertNotNull("Expected base Royal Boots grounded to observed Forever AH suffixes", royalBoots)
        assertEquals(RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL, royalBoots!!.randomSuffixConfidence)
        assertTrue(royalBoots.hasObservedForeverSuffixPool)
        assertFalse(royalBoots.isUnverifiedRandomSuffixGuess)
        assertTrue(royalBoots.longevityLabel.contains("Observed on Forever AH"))
        assertTrue(royalBoots.longevityLabel.contains("Best roll:"))
        assertTrue(
            "Royal Boots must score from observed Eagle/Owl suffixes, was: ${royalBoots.longevityLabel}",
            royalBoots.longevityLabel.contains("of the Eagle") || royalBoots.longevityLabel.contains("of the Owl")
        )
        assertFalse("Must not fabricate unobserved of the Gorilla on Royal Boots", royalBoots.longevityLabel.contains("of the Gorilla"))
        assertFalse("Must not fabricate unobserved of the Tiger on Royal Boots", royalBoots.longevityLabel.contains("of the Tiger"))

        // 2. Sorcerer Slippers with explicit custom Forever suffix_pool allows of the Gorilla on Cloth without Classic armor bans
        val sorcererSlippers = scan.unverifiedOffers.firstOrNull { it.item.itemId == 10044 }
        assertNotNull("Expected Sorcerer Slippers grounded to explicit Forever suffix_pool", sorcererSlippers)
        assertEquals(RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL, sorcererSlippers!!.randomSuffixConfidence)
        assertTrue(sorcererSlippers.longevityLabel.contains("Forever catalog suffix pool"))
        assertTrue(sorcererSlippers.longevityLabel.contains("Best roll: of the Gorilla"))
        assertFalse("Must not fabricate suffixes outside Sorcerer Slippers pool", sorcererSlippers.longevityLabel.contains("of the Tiger"))
    }

    @Test
    fun unverifiedBaseRandomSuffix_royalBootsAndSorcererSlippers_neverOutrankConfirmedItemsAndMarkedUnverified(): Unit = runBlocking {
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

            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, armor) VALUES (61921, 'Worn Leather Boots', 2, 'Uncommon', 28, 23, 'Armor', 'Leather', 8, 'Feet', 2, 40)")
            // Bare Royal Boots & Sorcerer Slippers with NO observed Forever suffixes and NO suffix_pool
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (9912, 'Royal Boots', 2, 'Uncommon', 58, 53, 'Armor', 'Cloth', 8, 'Feet', 60, 1)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (10044, 'Sorcerer Slippers', 2, 'Uncommon', 59, 54, 'Armor', 'Cloth', 8, 'Feet', 62, 1)")
            // Confirmed fixed-stat AH item at higher gold cost (lower raw pts/gold than cheap bare boots)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, intellect, armor) VALUES (10328, 'Lordly Armguards', 3, 'Rare', 54, 49, 'Armor', 'Mail', 9, 'Wrist', 10, 6, 4, 155)")
        }

        val pool = "forever.normal.horde.eu"
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        LedgerScanStore(context.filesDir).save(
            pool,
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|$observedSec|3")
                appendLine("9912:5000:5000:4:::::")
                appendLine("10044:6000:6000:3:::::")
                appendLine("10328:40000:40000:2:::::")
            },
            nowMs
        )

        val hero = enhancementShaman(level = 54).copy(
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.FEET,
                    itemId = 61921,
                    name = "Worn Leather Boots",
                    itemLevel = 28,
                    rarity = ItemRarity.UNCOMMON,
                    stats = CharacterStats(armor = 40.0, stamina = 2.0)
                )
            )
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val scan = AuctionUpgradeScan(context).run(
            character = hero,
            config = config,
            refresh = false,
            intent = CharacterPlayIntent.AUTO
        )!!

        val confirmedWrist = scan.allRankedOffers.firstOrNull { it.item.itemId == 10328 }
        val unverifiedRoyal = scan.unverifiedOffers.firstOrNull { it.item.itemId == 9912 }
        val unverifiedSorcerer = scan.unverifiedOffers.firstOrNull { it.item.itemId == 10044 }
        assertNotNull(confirmedWrist)
        assertNotNull(unverifiedRoyal)
        assertNotNull(unverifiedSorcerer)

        assertTrue(unverifiedRoyal!!.isUnverifiedRandomSuffixGuess)
        assertEquals(RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL, unverifiedRoyal.randomSuffixConfidence)
        assertTrue(unverifiedRoyal.longevityLabel.contains("Unverified roll"))
        assertTrue(unverifiedRoyal.longevityLabel.contains("Possible roll:"))
        assertFalse(unverifiedRoyal.longevityLabel.contains("Best roll:"))

        val scorer = GearScore.forCharacter(hero, config, ranks = emptyMap())
        val equippedBySlot = hero.equippedItems.associateBy { it.slot }
        val entries = listOf(unverifiedRoyal, unverifiedSorcerer!!, confirmedWrist!!).map { offer ->
            GearUpgradeBrowser.wrapAhOffer(offer, scorer, equippedBySlot, currentHit = null)
        }

        // With the Suffix tab removed, AH includes all AH offers; confirmed fixed-stat offers expose ptsPerGold and rank first, while legacy unverified estimates omit ptsPerGold
        val ahAll = GearUpgradeBrowser.filterAndSortEntries(
            entries = entries,
            sourceFilter = GearUpgradeSourceFilter.AH,
            categoryFilter = GearCategoryFilter.ALL,
            sortOrder = GearUpgradeSortOrder.BEST_VALUE
        )
        assertEquals(
            "AH tab must include all AH offers now that Suffix tab is removed",
            setOf(10328, 9912, 10044),
            ahAll.map { it.offer.item.itemId }.toSet()
        )
        assertEquals(
            "Confirmed item with ptsPerGold must sort ahead of legacy unverified suffix estimates",
            10328,
            ahAll.first().offer.item.itemId
        )
        assertNotNull(ahAll.first().ptsPerGold)
        val unverifiedEntries = ahAll.filter { it.offer.item.itemId in setOf(9912, 10044) }
        assertTrue(
            "Legacy unverified suffix estimates must omit ptsPerGold so base-item prices are not presented as value ratios",
            unverifiedEntries.all { it.ptsPerGold == null }
        )
        assertTrue(
            "Legacy unverified suffix estimates still order by upgrade gain",
            unverifiedEntries.first().displayedDelta >= unverifiedEntries.last().displayedDelta
        )

        // Exact ties in value and gain still break in favor of the confirmed item
        val tiedUnverified = GearBrowserEntry(
            offer = unverifiedRoyal.copy(
                item = unverifiedRoyal.item.copy(itemId = 99120),
                metricDelta = 18.0,
                pctGain = 40.0,
                ahPriceCopper = 20_000L
            ),
            displayedDelta = 18.0,
            gainPercent = 40.0,
            isAhOffer = true,
            ptsPerGold = 9.0
        )
        val tiedConfirmed = GearBrowserEntry(
            offer = confirmedWrist.copy(
                item = confirmedWrist.item.copy(itemId = 99121, slot = GearSlot.FEET),
                metricDelta = 18.0,
                pctGain = 40.0,
                ahPriceCopper = 20_000L
            ),
            displayedDelta = 18.0,
            gainPercent = 40.0,
            isAhOffer = true,
            ptsPerGold = 9.0
        )
        for (sortOrder in GearUpgradeSortOrder.entries) {
            val tieRanked = GearUpgradeBrowser.filterAndSortEntries(
                entries = listOf(tiedUnverified, tiedConfirmed),
                sourceFilter = GearUpgradeSourceFilter.AH,
                categoryFilter = GearCategoryFilter.ALL,
                sortOrder = sortOrder
            )
            assertEquals(
                "Confirmed item must still win exact ties under $sortOrder",
                99121,
                tieRanked.first().offer.item.itemId
            )
        }

        // GearMaruVoice must NOT emit a PowerJump callout pointing at an unverified theoretical roll
        val hugeUnverified = GearBrowserEntry(
            offer = unverifiedRoyal.copy(metricDelta = 45.0, pctGain = 90.0),
            displayedDelta = 45.0,
            gainPercent = 90.0,
            isAhOffer = true,
            ptsPerGold = 90.0
        )
        val modestConfirmed = GearBrowserEntry(
            offer = confirmedWrist.copy(metricDelta = 10.0, pctGain = 20.0),
            displayedDelta = 10.0,
            gainPercent = 20.0,
            isAhOffer = true,
            ptsPerGold = 2.5
        )
        val callout = GearMaruVoice.resolveTopCallout(
            character = hero,
            displayedEntries = listOf(modestConfirmed, hugeUnverified),
            categoryFilter = GearCategoryFilter.ALL,
            epochDay = 20_500L
        )
        assertFalse(
            "Maru must not pitch an unverified theoretical suffix roll as a PowerJump",
            callout is GearMaruCallout.PowerJump && callout.targetItemId == 9912
        )

        // SimScreen renders "Unverified roll" badge and "Possible roll:" hint for bare Royal Boots
        val market = mapOf(
            10328 to MarketItemSnapshot(
                itemId = 10328, name = "Lordly Armguards", category = "Armor", rarity = ItemRarity.RARE,
                minBuyoutCopper = 40_000L, marketAvg7dCopper = 40_000L, quantity = 2,
                volatilityPct = 5.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs, sourceLabel = "AHledger"
            )
        )
        val simResult = SimEngine.simulate(hero, config, market)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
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

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_9912"))
        assertTrue(
            "Suffix cards must omit the 'Unverified roll' badge",
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_9912")) and hasText("Unverified roll", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNode(
            hasTestTag("gear_random_suffix_best_roll_9912") and
                hasText("Possible roll (not confirmed on AH):", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val royalSuffix = unverifiedRoyal.evaluatedSuffixLabel
        if (!royalSuffix.isNullOrBlank()) {
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_9912")) and hasText("Royal Boots $royalSuffix"),
                useUnmergedTree = true
            ).assertIsDisplayed()
            assertTrue(
                composeRule.onAllNodes(
                    hasTestTag("gear_random_suffix_best_roll_9912") and hasText(royalSuffix, substring = true),
                    useUnmergedTree = true
                ).fetchSemanticsNodes().isEmpty()
            )
        }
    }

    @Test
    fun unverifiedFallback_narrowsByForeverBaseStats_andParsesObservedNamesAndPools() {
        assertEquals("Royal Boots" to "of the Owl", RandomSuffixResolver.splitBaseNameAndSuffix("Royal Boots of the Owl"))
        assertNull(RandomSuffixResolver.splitBaseNameAndSuffix("Ring of Saviors"))
        assertNull(RandomSuffixResolver.splitBaseNameAndSuffix("Royal Boots"))

        val grouped = RandomSuffixResolver.collectObservedSuffixesByBaseName(
            listOf("Royal Boots of the Owl", "Royal Boots of the Eagle", "Ring of Saviors")
        )
        assertEquals(setOf("of the Owl", "of the Eagle"), grouped["royal boots"])

        assertEquals(
            setOf("of the Owl", "of the Eagle", "of Healing"),
            RandomSuffixResolver.parseExplicitSuffixPool("[Owl, of the Eagle, Healing]")
        )

        // When a base item carries caster Forever base stats (+Int/+SP) and has no observed suffix pool yet,
        // speculative fallback narrows to caster/survivability suffixes rather than physical Gorilla/Tiger rolls.
        val hero = enhancementShaman(level = 54)
        val config = SimConfig(FightStyle.PATCHWERK, leveling = true, bossLevelDelta = 0)
        val scorer = GearScore.forCharacter(hero, config, ranks = emptyMap())
        val eval = RandomSuffixResolver.evaluateBestSpecRolls(
            itemLevel = 55,
            inventoryType = 8,
            rarity = ItemRarity.UNCOMMON,
            baseStats = CharacterStats(armor = 58.0, intellect = 6.0, spellPower = 8.0),
            usableSlots = listOf(GearSlot.FEET),
            equippedBefore = mapOf(GearSlot.FEET to (CharacterStats() to 0.0)),
            scorer = scorer,
            currentHit = null,
            observedForeverSuffixes = emptySet()
        )
        assertNotNull(eval)
        assertEquals(RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL, eval!!.confidence)
        assertTrue(
            "Expected caster-consistent fallback suffix, got ${eval.topRolls.map { it.canonicalLabel }}",
            eval.topRolls.none { it.canonicalLabel in setOf("of the Gorilla", "of the Tiger", "of the Bear", "of Strength") }
        )
    }

    @Test
    fun itemDisplayResolver_and_armoryExtractor_preserveAffixesWithoutBreakingUniqueTitles() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
            // Even if a base ID had another suffixed entry cached, resolving an explicit affix preserves the item's affix
            ItemDisplayResolver.registerEnglishNames(
                mapOf(
                    10222 to "Nightshade Boots of the Gorilla",
                    20101 to "Brigandine Boots"
                )
            )
            val conflictingMarket = mapOf(
                20102 to MarketItemSnapshot(
                    itemId = 20102, name = "Copper Band of the Bear", category = "Armor", rarity = ItemRarity.UNCOMMON,
                    minBuyoutCopper = 10_000L, marketAvg7dCopper = 10_000L, quantity = 1,
                    volatilityPct = 0.0, pctVsAvg = 0.0, dealScore = null,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                    observedAtEpochMs = 1_796_560_000_000L, sourceLabel = "AHledger"
                ),
                20103 to MarketItemSnapshot(
                    itemId = 20103, name = "Nightshade Boots of the Monkey", category = "Armor", rarity = ItemRarity.UNCOMMON,
                    minBuyoutCopper = 15_000L, marketAvg7dCopper = 15_000L, quantity = 1,
                    volatilityPct = 0.0, pctVsAvg = 0.0, dealScore = null,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                    observedAtEpochMs = 1_796_560_000_000L, sourceLabel = "AHledger"
                )
            )

            assertEquals(
                "Nightshade Boots of the Monkey",
                ItemDisplayResolver.resolve(10222, "Nightshade Boots of the Monkey").displayName
            )
            // Persisted/cached base English name strips stale suffixes so a bare lookup returns the clean base name
            assertEquals(
                "Nightshade Boots",
                ItemDisplayResolver.resolve(10222, "").displayName
            )
            assertEquals(
                "Nightshade Boots",
                ItemDisplayResolver.resolve(10222, "Nightshade Boots").displayName
            )
            assertEquals(
                "Brigandine Boots of Strength",
                ItemDisplayResolver.resolve(20101, "Brigandine Boots of Strength").displayName
            )
            assertEquals(
                "Copper Band of the Tiger",
                ItemDisplayResolver.resolve(20102, "Copper Band of the Tiger", marketItems = conflictingMarket).displayName
            )
            assertEquals(
                "Iron Shield of Eluding",
                ItemDisplayResolver.resolve(20106, "Iron Shield of Eluding").displayName
            )
            assertEquals("of Eluding", ItemDisplayResolver.extractLocalizedRandomSuffix("Iron Shield of Eluding", ""))
            assertEquals("of the Bandit", ItemDisplayResolver.extractLocalizedRandomSuffix("Leather Vest of the Bandit", ""))

            // displayOfferName recovers affix from market snapshot when not a random-suffix estimate,
            // appends evaluated suffix for random-suffix estimates, and keeps bare title when no roll suffix exists
            val baseFixedOffer = UpgradeCandidateResult(
                item = sampleCatalogItem(20103, "Nightshade Boots", GearSlot.FEET, CharacterStats(agility = 13.0, stamina = 13.0)),
                currentItemName = "Old Boots", metricDelta = 12.0, pctGain = 15.0,
                metricUnit = "pts", longevityLabel = "", ahPriceCopper = 15_000L, copperPerDps = null,
                isRandomSuffixRollEstimate = false
            )
            assertEquals(
                "Nightshade Boots of the Monkey",
                ItemDisplayResolver.displayOfferName(baseFixedOffer, conflictingMarket)
            )
            assertEquals(
                "Nightshade Boots",
                ItemDisplayResolver.displayOfferName(baseFixedOffer.copy(isRandomSuffixRollEstimate = true), conflictingMarket)
            )
            assertEquals(
                "Nightshade Boots of the Gorilla",
                ItemDisplayResolver.displayOfferName(
                    baseFixedOffer.copy(
                        isRandomSuffixRollEstimate = true,
                        evaluatedSuffixLabel = "of the Gorilla"
                    ),
                    conflictingMarket
                )
            )
            assertEquals(
                "Nightshade Boots of the Tiger",
                ItemDisplayResolver.displayOfferName(
                    baseFixedOffer.copy(
                        isRandomSuffixRollEstimate = true,
                        longevityLabel = "Best roll: of the Tiger · +10 Str, +10 Agi"
                    ),
                    conflictingMarket
                )
            )

            // Unique "of ..." item titles stay completely untouched
            assertEquals("Ring of Saviors", ItemDisplayResolver.resolve(1447, "Ring of Saviors").displayName)
            assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Ring of Saviors", ""))
            assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Axe of the Deep Woods", ""))
            assertEquals("of Restoration", ItemDisplayResolver.extractLocalizedRandomSuffix("Royal Boots of Restoration", ""))

            // Armory /en-us/ extractor skips all random-suffix items while retaining unique "of ..." base names
            val enArmoryHtml = """
                <html><body><script id="character-profile-mount-initial-state">
                var characterProfileInitialState = {
                  "character": {
                    "gear": {
                      "foot": { "id": 10222, "slot": {"type": "FEET"}, "quality": {"type": "UNCOMMON"}, "name": "Nightshade Boots of the Monkey" },
                      "waist": { "id": 20104, "slot": {"type": "WAIST"}, "quality": {"type": "UNCOMMON"}, "name": "Girdle of Restoration" },
                      "hand": { "id": 20105, "slot": {"type": "HANDS"}, "quality": {"type": "UNCOMMON"}, "name": "Gloves of Strength" },
                      "leftFinger": { "id": 1447, "slot": {"type": "FINGER_1"}, "quality": {"type": "RARE"}, "name": "Ring of Saviors" },
                      "rightFinger": { "id": 20102, "slot": {"type": "FINGER_2"}, "quality": {"type": "UNCOMMON"}, "name": "Copper Band of the Tiger" }
                    }
                  }
                };
                </script></body></html>
            """.trimIndent()
            val extracted = ForeverArmoryLinkClient().extractEnglishItemNamesFromHtml(enArmoryHtml)
            assertEquals(mapOf(1447 to "Ring of Saviors"), extracted)
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun itemDisplayResolver_translatesVerifiedGermanAndParenthesizedSuffixesWithoutDuplication() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
            ItemDisplayResolver.registerEnglishNames(
                mapOf(
                    25001 to "Merc Sword",
                    25002 to "Ivory Wand",
                    25003 to "Ring of Saviors",
                    25004 to "Merc Sword of the Bear"
                )
            )

            // 1. German random suffix on German base -> canonical English base + English suffix, preserving original
            val deOwl = ItemDisplayResolver.resolve(25001, "Söldnerschwert der Eule", sourceLocale = "de-de")
            assertEquals(25001, deOwl.itemId)
            assertEquals("Merc Sword of the Owl", deOwl.displayName)
            assertEquals("Merc Sword", deOwl.baseEnglishName)
            assertEquals("Söldnerschwert der Eule", deOwl.originalImportedName)
            assertEquals("of the Owl", deOwl.randomSuffixNote)
            assertEquals("Imported as Söldnerschwert der Eule (de-de)", deOwl.importedSubtitle)

            val deHealing = ItemDisplayResolver.resolve(25002, "Elfenbeinzauberstab der Heilung", sourceLocale = "de-de")
            assertEquals("Ivory Wand of Healing", deHealing.displayName)
            assertEquals("Elfenbeinzauberstab der Heilung", deHealing.originalImportedName)
            assertEquals("of Healing", deHealing.randomSuffixNote)

            // Alias present in RandomSuffixResolver but not in the German regex list
            val deSpirit = ItemDisplayResolver.resolve(25002, "Elfenbeinzauberstab der Willenskraft", sourceLocale = "de-de")
            assertEquals("Ivory Wand of Spirit", deSpirit.displayName)
            assertEquals("of Spirit", deSpirit.randomSuffixNote)

            // 2. Parenthesized suffixes (German & English, with and without cached baseEnglish)
            val parenGermanKnown = ItemDisplayResolver.resolve(25001, "Merc Sword (der Eule)", sourceLocale = "de-de")
            assertEquals("Merc Sword of the Owl", parenGermanKnown.displayName)
            assertEquals("Merc Sword (der Eule)", parenGermanKnown.originalImportedName)
            assertEquals("of the Owl", parenGermanKnown.randomSuffixNote)
            assertEquals("Imported as Merc Sword (der Eule) (de-de)", parenGermanKnown.importedSubtitle)

            val parenGermanFullDe = ItemDisplayResolver.resolve(25001, "Söldnerschwert (der Eule)", sourceLocale = "de-de")
            assertEquals("Merc Sword of the Owl", parenGermanFullDe.displayName)
            assertEquals("Söldnerschwert (der Eule)", parenGermanFullDe.originalImportedName)

            val parenEnglishKnown = ItemDisplayResolver.resolve(25001, "Merc Sword (of the Owl)")
            assertEquals("Merc Sword of the Owl", parenEnglishKnown.displayName)
            assertEquals("Merc Sword (of the Owl)", parenEnglishKnown.originalImportedName)

            val bareGermanOnEnglishBase = ItemDisplayResolver.resolve(25001, "Merc Sword der Eule", sourceLocale = "de-de")
            assertEquals("Merc Sword of the Owl", bareGermanOnEnglishBase.displayName)

            val parenGermanUnknownBase = ItemDisplayResolver.resolve(99901, "Merc Sword (der Eule)", sourceLocale = "de-de")
            assertEquals(99901, parenGermanUnknownBase.itemId)
            assertEquals("Merc Sword of the Owl", parenGermanUnknownBase.displayName)
            assertEquals("Merc Sword (der Eule)", parenGermanUnknownBase.originalImportedName)
            assertEquals("of the Owl", parenGermanUnknownBase.randomSuffixNote)
            assertFalse(parenGermanUnknownBase.resolvedFromEnglishCatalog)

            // Pure German name without verified English base stays untouched (no mixed-language output)
            val pureGermanUnknownBase = ItemDisplayResolver.resolve(99902, "Söldnerschwert der Eule", sourceLocale = "de-de")
            assertEquals("Söldnerschwert der Eule", pureGermanUnknownBase.displayName)
            assertFalse(pureGermanUnknownBase.resolvedFromEnglishCatalog)

            // 3. Correct English suffixes preserved
            val enOwl = ItemDisplayResolver.resolve(25001, "Merc Sword of the Owl")
            assertEquals("Merc Sword of the Owl", enOwl.displayName)
            assertNull(enOwl.importedSubtitle)

            // 4. Unknown suffixes preserved safely without inventing translations
            val unknownGermanParen = ItemDisplayResolver.resolve(25001, "Söldnerschwert (der Elfen)", sourceLocale = "de-de")
            assertEquals("Merc Sword (der Elfen)", unknownGermanParen.displayName)
            assertEquals("Söldnerschwert (der Elfen)", unknownGermanParen.originalImportedName)

            val unknownMultiWordGerman = ItemDisplayResolver.resolve(25001, "Söldnerschwert der Heilung des Nordens", sourceLocale = "de-de")
            assertEquals("Merc Sword (der Heilung des Nordens)", unknownMultiWordGerman.displayName)

            val unknownNoteParen = ItemDisplayResolver.resolve(25001, "Merc Sword (unbekanntes Suffix)", sourceLocale = "de-de")
            assertEquals("Merc Sword (unbekanntes Suffix)", unknownNoteParen.displayName)

            val unknownParenNoBase = ItemDisplayResolver.resolve(99903, "Merc Sword (Starter)")
            assertEquals("Merc Sword (Starter)", unknownParenNoBase.displayName)

            // 5. Unsuffixed equipment & ordinary "of ..." titles untouched
            val unsuffixed = ItemDisplayResolver.resolve(25001, "Merc Sword")
            assertEquals("Merc Sword", unsuffixed.displayName)
            assertNull(unsuffixed.randomSuffixNote)

            val uniqueTitle = ItemDisplayResolver.resolve(25003, "Ring of Saviors")
            assertEquals("Ring of Saviors", uniqueTitle.displayName)
            assertNull(uniqueTitle.randomSuffixNote)
            assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Ring of Saviors", "Ring of Saviors"))
            assertNull(ItemDisplayResolver.extractLocalizedRandomSuffix("Merc Sword (Starter)", "Merc Sword"))

            // 6. Duplicate suffix prevention
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(25001, "Merc Sword of the Owl of the Owl").displayName)
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(25001, "Merc Sword of the Owl (der Eule)").displayName)
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(25001, "Merc Sword of the Owl (of the Owl)").displayName)
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(25001, "Söldnerschwert der Eule (der Eule)", sourceLocale = "de-de").displayName)
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(25004, "Söldnerschwert der Eule", sourceLocale = "de-de").displayName)
            assertEquals("Merc Sword of the Owl", ItemDisplayResolver.resolve(99904, "Merc Sword of the Owl (der Eule)", sourceLocale = "de-de").displayName)

            // Exact suffix matching must reject prefixed strings
            assertNull(RandomSuffixResolver.matchExactSuffixLabel("of the Owl of the Bear"))
            assertEquals("of the Owl", RandomSuffixResolver.matchExactSuffixLabel("der Eule"))

            // 7. Armory extractor ignores parenthesized random-suffix names while retaining unique titles
            val enArmoryHtml = """
                <html><body><script id="character-profile-mount-initial-state">
                var characterProfileInitialState = {
                  "character": {
                    "gear": {
                      "mainHand": { "id": 25001, "slot": {"type": "MAIN_HAND"}, "quality": {"type": "UNCOMMON"}, "name": "Merc Sword (der Eule)" },
                      "leftFinger": { "id": 1447, "slot": {"type": "FINGER_1"}, "quality": {"type": "RARE"}, "name": "Ring of Saviors" }
                    }
                  }
                };
                </script></body></html>
            """.trimIndent()
            val extracted = ForeverArmoryLinkClient().extractEnglishItemNamesFromHtml(enArmoryHtml)
            assertEquals(mapOf(1447 to "Ring of Saviors"), extracted)
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun sqliteScan_and_itemSheet_preserveMonkeyStrengthAndTigerAffixes() = runBlocking {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val dbFile = File(context.filesDir, "forever-upgrade-items.db")
            dbFile.delete()
            SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
                db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
                db.execSQL(
                    """
                    CREATE TABLE items (
                        id INTEGER PRIMARY KEY, name TEXT, suffix TEXT DEFAULT '', random_suffix TEXT DEFAULT '',
                        quality INTEGER, quality_name TEXT DEFAULT 'Uncommon',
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
                db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Miscellaneous', 1)")

                db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, spirit, armor) VALUES (61920, 'Southsea Mojo Boots', 2, 'Uncommon', 47, 42, 'Armor', 'Leather', 8, 'Feet', 5, 10, 85)")
                // 1) Base name + explicit suffix column with 0 base secondary stats
                db.execSQL("INSERT INTO items (id, name, suffix, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (102221, 'Nightshade Boots', 'of the Monkey', 2, 'Uncommon', 59, 54, 'Armor', 'Leather', 8, 'Feet', 105, 1)")
                // 2) Base name + random_suffix column when item also has pre-populated stats
                db.execSQL("INSERT INTO items (id, name, random_suffix, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, armor) VALUES (102222, 'Brigandine Boots', 'of Strength', 2, 'Uncommon', 58, 53, 'Armor', 'Mail', 8, 'Feet', 19, 190)")
                // 3) Full suffixed item name directly in name column
                db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (102223, 'Copper Band of the Tiger', 2, 'Uncommon', 56, 51, 'Armor', 'Miscellaneous', 11, 'Finger', 0, 1)")
            }

            val pool = "forever.normal.horde.eu"
            val nowMs = System.currentTimeMillis()
            val observedSec = (nowMs - 300_000L) / 1000L
            LedgerScanStore(context.filesDir).save(
                pool,
                buildString {
                    appendLine("AHL1|forever/normal/horde/eu|$observedSec|3")
                    appendLine("102221:16500:16500:2:::::")
                    appendLine("102222:18000:18000:1:::::")
                    appendLine("102223:14000:14000:2:::::")
                },
                nowMs
            )

            val hero = enhancementShaman(level = 54)
            val config = SimConfig(leveling = true, bossLevelDelta = 0)
            val scan = AuctionUpgradeScan(context).run(
                character = hero,
                config = config,
                refresh = false,
                intent = CharacterPlayIntent.AUTO
            )!!

            val monkeyBoots = scan.offers.firstOrNull { it.item.itemId == 102221 }
            val strengthBoots = scan.offers.firstOrNull { it.item.itemId == 102222 }
            val tigerRing = scan.offers.firstOrNull { it.item.itemId == 102223 }

            assertNotNull("Expected 102221 in scan.offers (skipReasons=${scan.skipReasons})", monkeyBoots)
            assertNotNull("Expected 102222 in scan.offers (skipReasons=${scan.skipReasons})", strengthBoots)
            assertNotNull("Expected 102223 in scan.offers (skipReasons=${scan.skipReasons})", tigerRing)
            assertEquals("Nightshade Boots of the Monkey", monkeyBoots!!.item.name)
            assertEquals("Brigandine Boots of Strength", strengthBoots!!.item.name)
            assertEquals("Copper Band of the Tiger", tigerRing!!.item.name)

            // Item sheet & BaseItemFacts retain affixes even when market snapshot carries a conflicting suffix
            val sheet = buildUpgradeOfferSheetData(
                offer = tigerRing,
                character = hero,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = nowMs,
                profileLabel = "Enhancement",
                marketItem = MarketItemSnapshot(
                    itemId = 102223, name = "Copper Band of the Bear", category = "Armor", rarity = ItemRarity.UNCOMMON,
                    minBuyoutCopper = 14_000L, marketAvg7dCopper = 14_000L, quantity = 2,
                    volatilityPct = 0.0, pctVsAvg = 0.0, dealScore = null,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                    observedAtEpochMs = nowMs, sourceLabel = "AHledger"
                ),
                nowMs = nowMs
            )
            assertEquals("Copper Band of the Tiger", sheet.baseItem.name)
            assertEquals("Copper Band of the Tiger", sheet.swapComparison?.candidateName)
            assertEquals(
                "Nightshade Boots of the Monkey",
                HearthItemCatalogIndex.resolveBaseItemFacts(
                    itemId = 102221,
                    fallbackName = monkeyBoots.item.name
                ).name
            )
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun simScreen_gearUpgradeCards_preserveAndDisplayItemAffixes() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
            val shaman54 = enhancementShaman(level = 54)
            val nowMs = 1_796_560_000_000L

            // Even if a base ID had another suffix registered, Gear upgrade cards keep the item's own affix
            ItemDisplayResolver.registerEnglishNames(mapOf(20201 to "Nightshade Boots of the Gorilla"))

            val monkeyBoots = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = 20201,
                    name = "Nightshade Boots of the Monkey",
                    slot = GearSlot.FEET,
                    stats = CharacterStats(armor = 105.0, agility = 13.0, stamina = 13.0),
                    requiredLevel = 54,
                    itemLevel = 59,
                    rarity = ItemRarity.UNCOMMON
                ).copy(armorType = ArmorType.LEATHER),
                currentItemName = "Southsea Mojo Boots",
                metricDelta = 15.0,
                pctGain = 20.0,
                metricUnit = "pts",
                longevityLabel = "Agility +13.00 pts",
                ahPriceCopper = 15_000L,
                copperPerDps = null,
                equippedScore = 5.0,
                candidateScore = 20.0
            )
            val strengthHands = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = 20202,
                    name = "Brigandine Gloves of Strength",
                    slot = GearSlot.HANDS,
                    stats = CharacterStats(armor = 160.0, strength = 19.0),
                    requiredLevel = 53,
                    itemLevel = 58,
                    rarity = ItemRarity.UNCOMMON
                ).copy(armorType = ArmorType.MAIL),
                currentItemName = "Empty slot",
                metricDelta = 24.0,
                pctGain = 100.0,
                metricUnit = "pts",
                longevityLabel = "Strength +24.00 pts",
                ahPriceCopper = 30_000L,
                copperPerDps = null,
                equippedScore = 0.0,
                candidateScore = 24.0
            )
            val tigerRing = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = 20203,
                    name = "Copper Band of the Tiger",
                    slot = GearSlot.FINGER1,
                    stats = CharacterStats(strength = 10.0, agility = 10.0),
                    requiredLevel = 51,
                    itemLevel = 56,
                    rarity = ItemRarity.UNCOMMON
                ),
                currentItemName = "Empty slot",
                metricDelta = 28.0,
                pctGain = 100.0,
                metricUnit = "pts",
                longevityLabel = "Strength +14.00 pts",
                ahPriceCopper = 45_000L,
                copperPerDps = null,
                equippedScore = 0.0,
                candidateScore = 28.0
            )

            fun quote(id: Int, name: String, buyout: Long) = MarketItemSnapshot(
                itemId = id, name = name, category = "Armor", rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = buyout, marketAvg7dCopper = buyout, quantity = 2,
                volatilityPct = 0.0, pctVsAvg = 0.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs, sourceLabel = "AHledger"
            )

            val market = mapOf(
                20201 to quote(20201, "Nightshade Boots", 15_000L),
                20202 to quote(20202, "Brigandine Gloves of Strength", 30_000L),
                20203 to quote(20203, "Copper Band of the Tiger", 45_000L)
            )
            val scan = UpgradeScanResult(
                observed = nowMs,
                scored = 3,
                positive = 3,
                skipReasons = emptyMap(),
                offers = listOf(monkeyBoots, strengthHands, tigerRing),
                refreshFailed = false,
                allRankedOffers = listOf(monkeyBoots, strengthHands, tigerRing),
                profileLabel = "Enhancement"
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
                                onScanAhUpgrades = {},
                                currentEpochDay = 20_500L
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
            composeRule.onNodeWithTag("gear_source_ah").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_20201"))
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_20201")) and hasText("Nightshade Boots of the Monkey"),
                useUnmergedTree = true
            ).assertIsDisplayed()

            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_20202"))
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_20202")) and hasText("Brigandine Gloves of Strength"),
                useUnmergedTree = true
            ).assertIsDisplayed()

            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_20203"))
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_20203")) and hasText("Copper Band of the Tiger"),
                useUnmergedTree = true
            ).assertIsDisplayed()
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun tradeoffObservation_preservesEvaluatedAndMarketSuffixes() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
            val hero = enhancementShaman(level = 54)
            val config = SimConfig(FightStyle.PATCHWERK, leveling = true, bossLevelDelta = 0)
            val scorer = GearScore.forCharacter(hero, config, ranks = emptyMap())
            val equippedBySlot = hero.equippedItems.associateBy { it.slot }

            val gorillaBootsValueLead = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = 20301,
                    name = "Nightshade Boots",
                    slot = GearSlot.FEET,
                    stats = CharacterStats(armor = 105.0, strength = 10.0, intellect = 10.0),
                    requiredLevel = 54,
                    itemLevel = 59,
                    rarity = ItemRarity.UNCOMMON
                ).copy(armorType = ArmorType.LEATHER),
                currentItemName = "Southsea Mojo Boots",
                metricDelta = 15.0,
                pctGain = 20.0,
                metricUnit = "pts",
                longevityLabel = "Observed on Forever AH · verify suffix before buying\nBest roll: of the Gorilla · +10 Str, +10 Int",
                ahPriceCopper = 5_000L,
                copperPerDps = null,
                equippedScore = 4.0,
                candidateScore = 19.0,
                isRandomSuffixRollEstimate = true,
                randomSuffixConfidence = RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL,
                evaluatedSuffixLabel = "of the Gorilla"
            )
            val strengthGlovesGainLead = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = 20302,
                    name = "Brigandine Gloves of Strength",
                    slot = GearSlot.HANDS,
                    stats = CharacterStats(armor = 160.0, strength = 19.0),
                    requiredLevel = 53,
                    itemLevel = 58,
                    rarity = ItemRarity.UNCOMMON
                ).copy(armorType = ArmorType.MAIL),
                currentItemName = "Empty slot",
                metricDelta = 26.0,
                pctGain = 100.0,
                metricUnit = "pts",
                longevityLabel = "Strength +26.00 pts",
                ahPriceCopper = 90_000L,
                copperPerDps = null,
                equippedScore = 0.0,
                candidateScore = 26.0
            )

            val observation = resolveAhUpgradeTradeoffObservation(
                offers = listOf(gorillaBootsValueLead, strengthGlovesGainLead),
                scorer = scorer,
                equippedBySlot = equippedBySlot,
                currentHit = null
            )
            assertNotNull(observation)
            assertTrue(
                "Expected tradeoff message to include evaluated suffix, got: ${observation?.message}",
                observation!!.message.contains("Nightshade Boots of the Gorilla")
            )
            assertTrue(
                "Expected tradeoff message to include explicit suffix, got: ${observation.message}",
                observation.message.contains("Brigandine Gloves of Strength")
            )
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun sqliteScan_bakedStatEstimatedUncommons_routeWorldDropsAndObservedBasesToRandomSuffixEvaluation_andKeepFixedItems(): Unit = runBlocking {
        ItemDisplayResolver.clearDynamicCachesForTest()
        try {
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
                db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Miscellaneous', 1)")

                // Equipped starter gloves
                db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, armor) VALUES (61925, 'Worn Leather Gloves', 2, 'Uncommon', 28, 23, 'Armor', 'Leather', 10, 'Hands', 3, 50)")

                // 1) BoE World drop random-enchant greens carrying baked sample primary stats (real wow_forever.db rows)
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, strength, intellect, armor, estimated)
                    VALUES (8298, 'Traveler''s Gloves', 2, 'Uncommon', 57, 52, 'Armor', 'Leather', 10, 'Hands', 'Binds when equipped', 'World drop: 670 creatures, lvl 50-62, up to 0.89% each | Chest/object: Solid Chest (0.218%)', 13, 12, 92, 1)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, agility, intellect, armor, estimated)
                    VALUES (8305, 'Hero''s Gauntlets', 2, 'Uncommon', 59, 54, 'Armor', 'Mail', 10, 'Hands', 'Binds when equipped', 'World drop: 738 creatures, lvl 52-63, up to 0.89% each | Chest/object: Solid Chest (0.218%)', 13, 13, 198, 1)
                    """.trimIndent()
                )

                // 2) Baked-stat estimated=1 item without World drop source, but with an observed suffixed name
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, strength, spirit, armor, estimated)
                    VALUES (8399, 'Pathfinder Gloves', 2, 'Uncommon', 56, 51, 'Armor', 'Leather', 10, 'Hands', 'Binds when equipped', 'Vendor: Wandering Merchant', 11, 11, 88, 1)
                    """.trimIndent()
                )

                // 3) Genuine fixed-stat quality=2, estimated=1 items that MUST remain fixed offers
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, agility, stamina, estimated)
                    VALUES (1076, 'Defias Renegade Ring', 2, 'Uncommon', 24, 19, 'Armor', 'Miscellaneous', 11, 'Finger', 'Binds when equipped', 'Drop: Defias Prisoner (1.2%)', 4, 3, 1)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, strength, stamina, armor, estimated)
                    VALUES (1264, 'Headbasher', 2, 'Uncommon', 50, 45, 'Armor', 'Mail', 10, 'Hands', 'Binds when picked up', 'Quest: Smash the Camp', 10, 10, 150, 1)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, bonding, source_summary, strength, crit, armor, estimated)
                    VALUES (8450, 'Precision Worlddrop Grips', 2, 'Uncommon', 58, 53, 'Armor', 'Mail', 10, 'Hands', 'Binds when equipped', 'World drop: 120 creatures', 10, 14, 180, 1)
                    """.trimIndent()
                )
            }

            val pool = "forever.normal.horde.eu"
            val nowMs = System.currentTimeMillis()
            val observedSec = (nowMs - 300_000L) / 1000L
            LedgerScanStore(context.filesDir).save(
                pool,
                buildString {
                    appendLine("AHL1|forever/normal/horde/eu|$observedSec|6")
                    appendLine("8298:18000:18000:2:::::")
                    appendLine("8305:24000:24000:2:::::")
                    appendLine("8399:16000:16000:2:::::")
                    appendLine("1076:12000:12000:2:::::")
                    appendLine("1264:15000:15000:2:::::")
                    appendLine("8450:32000:32000:2:::::")
                },
                nowMs
            )

            val hero = enhancementShaman(level = 54).copy(
                equippedItems = listOf(
                    EquippedSlotItem(
                        slot = GearSlot.HANDS,
                        itemId = 61925,
                        name = "Worn Leather Gloves",
                        itemLevel = 28,
                        rarity = ItemRarity.UNCOMMON,
                        stats = CharacterStats(armor = 50.0, stamina = 3.0)
                    )
                )
            )
            val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
            val scan = AuctionUpgradeScan(context).run(
                character = hero,
                config = config,
                refresh = false,
                intent = CharacterPlayIntent.AUTO,
                observedItemNames = listOf("Pathfinder Gloves of the Monkey")
            )!!

            // 8298 Traveler's Gloves & 8305 Hero's Gauntlets route through randomSuffixEstimates (not fixed offers)
            assertNull("8298 Traveler's Gloves must not remain a fixed offer", scan.allRankedOffers.firstOrNull { it.item.itemId == 8298 })
            assertNull("8305 Hero's Gauntlets must not remain a fixed offer", scan.allRankedOffers.firstOrNull { it.item.itemId == 8305 })
            assertNull("8399 Pathfinder Gloves must not remain a fixed offer", scan.allRankedOffers.firstOrNull { it.item.itemId == 8399 })

            val traveler = scan.unverifiedOffers.firstOrNull { it.item.itemId == 8298 }
            val heroGauntlets = scan.unverifiedOffers.firstOrNull { it.item.itemId == 8305 }
            val pathfinder = scan.unverifiedOffers.firstOrNull { it.item.itemId == 8399 }
            assertNotNull("Expected 8298 Traveler's Gloves in unverifiedOffers", traveler)
            assertNotNull("Expected 8305 Hero's Gauntlets in unverifiedOffers", heroGauntlets)
            assertNotNull("Expected 8399 Pathfinder Gloves in unverifiedOffers", pathfinder)

            assertTrue(traveler!!.isRandomSuffixRollEstimate)
            assertTrue(heroGauntlets!!.isRandomSuffixRollEstimate)
            assertTrue(pathfinder!!.isRandomSuffixRollEstimate)
            assertNotNull(traveler.evaluatedSuffixLabel)
            assertNotNull(heroGauntlets.evaluatedSuffixLabel)
            assertEquals("of the Monkey", pathfinder.evaluatedSuffixLabel)
            assertEquals(RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL, pathfinder.randomSuffixConfidence)

            // Baked sample stats must NOT be double-counted on top of the evaluated suffix roll
            val expectedTravelerRoll = RandomSuffixResolver.resolveExplicitSuffixStats(
                name = "Traveler's Gloves",
                explicitSuffix = traveler.evaluatedSuffixLabel!!,
                itemLevel = 57,
                inventoryType = 10,
                rarity = ItemRarity.UNCOMMON
            )!!
            assertEquals(
                CharacterStats(armor = 92.0) + expectedTravelerRoll.stats,
                traveler.item.stats
            )
            val expectedHeroRoll = RandomSuffixResolver.resolveExplicitSuffixStats(
                name = "Hero's Gauntlets",
                explicitSuffix = heroGauntlets.evaluatedSuffixLabel!!,
                itemLevel = 59,
                inventoryType = 10,
                rarity = ItemRarity.UNCOMMON
            )!!
            assertEquals(
                CharacterStats(armor = 198.0) + expectedHeroRoll.stats,
                heroGauntlets.item.stats
            )
            val expectedPathfinderRoll = RandomSuffixResolver.resolveExplicitSuffixStats(
                name = "Pathfinder Gloves",
                explicitSuffix = "of the Monkey",
                itemLevel = 56,
                inventoryType = 10,
                rarity = ItemRarity.UNCOMMON
            )!!
            assertEquals(
                CharacterStats(armor = 88.0) + expectedPathfinderRoll.stats,
                pathfinder.item.stats
            )
            assertEquals(0.0, pathfinder.item.stats.strength, 0.001)
            assertEquals(0.0, pathfinder.item.stats.spirit, 0.001)

            // Display title & detail sheet attach the evaluated affix
            val travelerTitle = "Traveler's Gloves ${traveler.evaluatedSuffixLabel}"
            val heroTitle = "Hero's Gauntlets ${heroGauntlets.evaluatedSuffixLabel}"
            assertEquals(travelerTitle, ItemDisplayResolver.displayOfferName(traveler))
            assertEquals(heroTitle, ItemDisplayResolver.displayOfferName(heroGauntlets))
            assertEquals("Pathfinder Gloves of the Monkey", ItemDisplayResolver.displayOfferName(pathfinder))

            val travelerSheet = buildUpgradeOfferSheetData(
                offer = traveler,
                character = hero,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = nowMs,
                profileLabel = "Enhancement",
                marketItem = null,
                nowMs = nowMs
            )
            assertEquals(travelerTitle, travelerSheet.baseItem.name)
            assertEquals(travelerTitle, travelerSheet.swapComparison?.candidateName)

            // Genuine fixed-stat quality=2, estimated=1 items stay fixed offers
            val fixedIds = scan.allRankedOffers.map { it.item.itemId }.toSet()
            assertTrue("Named Drop: item 1076 must stay fixed", 1076 in fixedIds)
            assertTrue("BoP Quest: item 1264 must stay fixed", 1264 in fixedIds)
            assertTrue("Non-suffix crit item 8450 must stay fixed", 8450 in fixedIds)
            for (fixedId in listOf(1076, 1264, 8450)) {
                val fixedOffer = scan.allRankedOffers.first { it.item.itemId == fixedId }
                assertFalse(fixedOffer.isRandomSuffixRollEstimate)
                assertNull(fixedOffer.evaluatedSuffixLabel)
                assertNull(scan.unverifiedOffers.firstOrNull { it.item.itemId == fixedId })
            }

            // SimScreen renders the evaluated affix on the Gear upgrade cards for Traveler's Gloves & Hero's Gauntlets
            val focusedScan = UpgradeScanResult(
                observed = nowMs,
                scored = 0,
                positive = 0,
                skipReasons = scan.skipReasons,
                offers = emptyList(),
                refreshFailed = false,
                allRankedOffers = emptyList(),
                unverifiedOffers = listOf(traveler, heroGauntlets),
                profileLabel = "Enhancement"
            )
            val simResult = SimEngine.simulate(hero, config, emptyMap())
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            SimScreen(
                                uiState = MaruUiState(
                                    activeCharacter = hero,
                                    characters = listOf(hero),
                                    simConfig = config,
                                    simResult = simResult,
                                    ahUpgradeScan = focusedScan,
                                    marketItems = emptyMap()
                                ),
                                listState = LazyListState(),
                                onOpenArmory = {},
                                onScanAhUpgrades = {},
                                currentEpochDay = 20_500L
                            )
                        }
                    }
                }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
            composeRule.onNodeWithTag("gear_source_ah").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_8298"))
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_8298")) and hasText(travelerTitle),
                useUnmergedTree = true
            ).assertIsDisplayed()

            composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_8305"))
            composeRule.onNode(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_8305")) and hasText(heroTitle),
                useUnmergedTree = true
            ).assertIsDisplayed()
        } finally {
            ItemDisplayResolver.clearDynamicCachesForTest()
        }
    }

    @Test
    fun gearSimController_upgradeScanKey_includesClassificationVersionAndDbLastModified() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        dbFile.writeBytes(byteArrayOf(1, 2, 3))
        dbFile.setLastModified(1_796_000_000_000L)

        val scanner = AuctionUpgradeScan(context)
        val controller = GearSimController(
            scope = CoroutineScope(Dispatchers.Unconfined),
            personalStore = InMemoryPersonalStore(),
            upgradeScanner = scanner,
            upgradeScanRunner = null,
            clockMillis = { 1_796_560_000_000L },
            localState = MutableStateFlow(LocalWorkspaceState()),
            uiStateProvider = { MaruUiState() }
        )
        val hero = enhancementShaman(level = 54)
        val config = SimConfig(leveling = true, bossLevelDelta = 0)

        val keyBefore = controller.upgradeScanKey(hero, config, CharacterPlayIntent.AUTO)
        assertTrue(
            "Expected scan key to include classification version token, was: $keyBefore",
            keyBefore.startsWith("v${AuctionUpgradeScan.CLASSIFICATION_VERSION}|")
        )

        dbFile.setLastModified(1_796_123_456_000L)
        val keyAfter = controller.upgradeScanKey(hero, config, CharacterPlayIntent.AUTO)
        assertNotEquals(
            "Updating forever-upgrade-items.db lastModified() must invalidate cached upgradeScanKey",
            keyBefore,
            keyAfter
        )
    }

    @Test
    fun curateUpgradeEntries_and_auctionOfferComparator_rankHighValueRandomSuffixInTop18_andBreakTiesForConfirmed() {
        // 18 modest fixed AH / dungeon upgrades across slots that previously filled all 18 Top-18 slots
        val fillerSlots = listOf(
            GearSlot.HEAD, GearSlot.NECK, GearSlot.SHOULDERS, GearSlot.BACK,
            GearSlot.CHEST, GearSlot.WRIST, GearSlot.HANDS, GearSlot.WAIST,
            GearSlot.LEGS, GearSlot.FEET, GearSlot.FINGER1, GearSlot.TRINKET1,
            GearSlot.MAIN_HAND, GearSlot.OFF_HAND, GearSlot.RANGED,
            GearSlot.HEAD, GearSlot.CHEST, GearSlot.LEGS
        )
        val fixedFillerEntries = fillerSlots.mapIndexed { idx, slot ->
            val isAh = idx < 10
            val id = 50_000 + idx
            val delta = 8.0 + (idx % 5)
            val priceCopper = if (isAh) 80_000L + idx * 10_000L else null
            val offer = UpgradeCandidateResult(
                item = sampleCatalogItem(
                    itemId = id,
                    name = "Fixed Upgrade $idx",
                    slot = slot,
                    stats = CharacterStats(strength = delta),
                    rarity = ItemRarity.RARE
                ).copy(
                    acquireType = if (isAh) ItemAcquireType.AH_BOE else ItemAcquireType.DUNGEON
                ),
                currentItemName = "Old Item",
                metricDelta = delta,
                pctGain = 14.0,
                metricUnit = "pts",
                longevityLabel = "Strength +$delta pts",
                ahPriceCopper = priceCopper,
                copperPerDps = null,
                equippedScore = 50.0,
                candidateScore = 50.0 + delta
            )
            GearBrowserEntry(
                offer = offer,
                displayedDelta = delta,
                gainPercent = 14.0,
                isAhOffer = isAh,
                ptsPerGold = priceCopper?.let { delta / (it / 10_000.0) }
            )
        }

        // Massive random-suffix AH upgrade: Mercurial Greaves of the Gorilla (2g 33s, +28 pts / +91% over Southsea Mojo Boots)
        val mercurialGreavesOffer = UpgradeCandidateResult(
            item = sampleCatalogItem(
                itemId = 10256,
                name = "Mercurial Greaves",
                slot = GearSlot.FEET,
                stats = CharacterStats(armor = 215.0, strength = 13.0, intellect = 13.0),
                requiredLevel = 54,
                itemLevel = 59,
                rarity = ItemRarity.UNCOMMON
            ).copy(armorType = ArmorType.MAIL, acquireType = ItemAcquireType.AH_BOE),
            currentItemName = "Southsea Mojo Boots",
            metricDelta = 28.0,
            pctGain = 91.0,
            metricUnit = "pts",
            longevityLabel = "Unverified roll · suffix not yet observed on Forever AH\nPossible roll: of the Gorilla · +13 Str, +13 Int",
            ahPriceCopper = 23_300L,
            copperPerDps = null,
            equippedScore = 30.8,
            candidateScore = 58.8,
            isRandomSuffixRollEstimate = true,
            randomSuffixConfidence = RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL,
            evaluatedSuffixLabel = "of the Gorilla"
        )
        val mercurialEntry = GearBrowserEntry(
            offer = mercurialGreavesOffer,
            displayedDelta = 28.0,
            gainPercent = 91.0,
            isAhOffer = true,
            ptsPerGold = 28.0 / 2.33
        )

        val allEntries = fixedFillerEntries + mercurialEntry

        // Under BEST_VALUE and LARGEST_GAIN, Mercurial Greaves must NOT be pushed out of Top 18
        for (sortOrder in GearUpgradeBrowser.availableSortOrders(GearUpgradeSourceFilter.AH)) {
            val top18 = GearUpgradeBrowser.curateUpgradeEntries(
                entries = allEntries,
                maxTotal = GearUpgradeBrowser.CURATED_UPGRADE_LIMIT,
                sortOrder = sortOrder
            )
            assertEquals(18, top18.size)
            assertTrue(
                "Expected Mercurial Greaves (10256) in Top 18 under $sortOrder",
                top18.any { it.offer.item.itemId == 10256 }
            )
            val sorted = GearUpgradeBrowser.filterAndSortEntries(
                entries = allEntries,
                sourceFilter = GearUpgradeSourceFilter.AH,
                categoryFilter = GearCategoryFilter.ALL,
                sortOrder = sortOrder
            )
            assertEquals(
                "Mercurial Greaves should rank #1 under $sortOrder ahead of weaker/pricier fixed items",
                10256,
                sorted.first().offer.item.itemId
            )
        }

        // auctionOfferComparator (via rankAllAuctionOffers(..., includeUnverified = true)):
        // higher-value unverified roll outranks weaker fixed offer, while exact ties favor confirmed items
        val weakerConfirmed = fixedFillerEntries.first().offer
        val rankedMixed = rankAllAuctionOffers(
            offers = listOf(weakerConfirmed, mercurialGreavesOffer),
            includeUnverified = true
        )
        assertEquals(10256, rankedMixed.first().item.itemId)

        val tiedConfirmed = mercurialGreavesOffer.copy(
            item = mercurialGreavesOffer.item.copy(itemId = 10257, name = "Confirmed Greaves"),
            isRandomSuffixRollEstimate = false,
            randomSuffixConfidence = RandomSuffixRollConfidence.CONFIRMED_FIXED_OR_EXPLICIT,
            evaluatedSuffixLabel = null,
            longevityLabel = "Strength +28.00 pts"
        )
        val rankedTie = rankAllAuctionOffers(
            offers = listOf(mercurialGreavesOffer, tiedConfirmed),
            includeUnverified = true
        )
        assertEquals(
            "Confirmed item must still win exact ties in auctionOfferComparator",
            10257,
            rankedTie.first().item.itemId
        )
    }

    @Test
    fun formatBestRollPillLabel_omitsDuplicateSuffixWhenIncludedInTitle_andKeepsFallbackOtherwise() {
        assertEquals(
            "Possible roll (not confirmed on AH): +10 Str, +10 Int",
            RandomSuffixResolver.formatBestRollPillLabel(
                itemTitle = "Royal Boots of the Gorilla",
                bestRollLabel = "of the Gorilla · +10 Str, +10 Int",
                isUnverifiedRoll = true
            )
        )
        assertEquals(
            "Best roll: +10 Str, +10 Int",
            RandomSuffixResolver.formatBestRollPillLabel(
                itemTitle = "Nightshade Boots of the Gorilla",
                bestRollLabel = "of the Gorilla · +10 Str, +10 Int",
                isUnverifiedRoll = false
            )
        )
        assertEquals(
            "Possible roll (not confirmed on AH): of the Gorilla · +10 Str, +10 Int",
            RandomSuffixResolver.formatBestRollPillLabel(
                itemTitle = "Royal Boots",
                bestRollLabel = "of the Gorilla · +10 Str, +10 Int",
                isUnverifiedRoll = true
            )
        )
        assertEquals(
            "Best roll: of the Owl · +5 Int, +5 Spi",
            RandomSuffixResolver.formatBestRollPillLabel(
                itemTitle = "Ring of the Owlbear",
                bestRollLabel = "of the Owl · +5 Int, +5 Spi",
                isUnverifiedRoll = false
            )
        )
        assertEquals(
            "Best roll: +24 Heal",
            RandomSuffixResolver.formatBestRollPillLabel(
                itemTitle = "Royal Boots of Healing",
                bestRollLabel = "of Healing (+24 Heal)",
                isUnverifiedRoll = false
            )
        )
    }
}

