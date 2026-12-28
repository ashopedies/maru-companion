package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.UpgradeScanResult
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DataFreshnessPolicy
import com.example.domain.EffectLineCategory
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.GearComparisonReliability
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.ItemAcquireType
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UnscoredEffectChipKind
import com.example.domain.UnscoredEffectClassifier
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UpgradeDbItemDetails
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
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
class GearTabCleanupTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun cleanupLocalFiles() {
        File(appContext.filesDir, "forever-upgrade-items.db").delete()
        File(appContext.filesDir, "forever-upgrade-items.db-journal").delete()
        File(appContext.filesDir, "auction-scans").deleteRecursively()
        File(appContext.filesDir, "umbral-scans").deleteRecursively()
    }

    @Before
    fun setUp() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        cleanupLocalFiles()
    }

    @After
    fun tearDown() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        cleanupLocalFiles()
    }

    private fun shamanHero(
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.CHEST,
                itemId = 94001,
                name = "Worn Mail Hauberk",
                itemLevel = 50,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(strength = 8.0, stamina = 8.0, armor = 260.0)
            )
        )
    ) = ForeverCharacter(
        id = "cleanup_shaman_59",
        name = "Torka",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 59,
        averageItemLevel = 52,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private fun marketSnapshot(
        itemId: Int,
        name: String,
        priceCopper: Long,
        observedAtMs: Long,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.Normal
    ) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Armor",
        rarity = ItemRarity.RARE,
        minBuyoutCopper = priceCopper,
        marketAvg7dCopper = priceCopper,
        quantity = 2,
        volatilityPct = 5.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = region,
        observedRuleset = ruleset,
        observedAtEpochMs = observedAtMs,
        sourceLabel = "AHledger"
    )

    @Test
    fun unscoredEffectClassifier_ignoresFlavorDescriptionsAndBenignTooltipLines_flagsRealMechanicsAndUnclearLines() {
        // Benign tooltip metadata, flavor descriptions, and already-counted base stats
        val benignTooltipLines = listOf(
            "\"Forged in the fires of Blackrock Mountain.\"",
            "“A relic of the old Horde.”",
            "Binds when equipped",
            "Binds when picked up",
            "Soulbound",
            "Unique",
            "Unique-Equipped",
            "Requires Level 54",
            "Classes: Shaman, Hunter",
            "Durability 70 / 70",
            "Item Level 58",
            "Sell Price: 1g 20s",
            "Head · Mail",
            "45 - 84 Damage",
            "Speed 2.60",
            "(24.8 damage per second)",
            "140 Armor",
            "+12 Strength",
            "+10 Stamina"
        )
        benignTooltipLines.forEach { line ->
            assertEquals(
                "Expected benign tooltip/flavor line to be ignored: $line",
                EffectLineCategory.IGNORED_NON_EFFECT,
                UnscoredEffectClassifier.classifyLine(line, itemName = "Ironforged Hauberk")
            )
        }
        assertEquals(
            "Item's own name in tooltip should be ignored",
            EffectLineCategory.IGNORED_NON_EFFECT,
            UnscoredEffectClassifier.classifyLine("Ironforged Hauberk", itemName = "Ironforged Hauberk")
        )
        assertEquals(
            "Plain lore description from DB description column should be ignored",
            EffectLineCategory.IGNORED_NON_EFFECT,
            UnscoredEffectClassifier.classifyLine(
                "Worn by scouts crossing the Barrens.",
                isFromDescriptionColumn = true
            )
        )

        // Real procs, Use/Equip effects, and uncounted stats stay flagged as UNSCORED_EFFECT
        val realEffectLines = listOf(
            "Use: Restores 9 health every 5 sec for 1 min.",
            "Equip: Increases your chance to get a critical strike with spells by 1%.",
            "Chance on hit: Blasts the target for 40 Shadow damage.",
            "On hit: Sends a bolt of lightning at the enemy.",
            "+10 Fire Resistance",
            "Increased Swords +5",
            "+20 Attack Power against Undead",
            "Feral Attack Power +45",
            "Restores 4 health per 5 sec.",
            "Thorns damage when struck"
        )
        realEffectLines.forEach { line ->
            assertEquals(
                "Expected real mechanic/uncounted stat to be flagged: $line",
                EffectLineCategory.UNSCORED_EFFECT,
                UnscoredEffectClassifier.classifyLine(line, isFromDescriptionColumn = true)
            )
        }

        // Set pieces and set bonuses flag as SET_BONUS
        val setLines = listOf(
            "Set: Bloodmail Regalia",
            "(2) Set: +10 Attack Power",
            "Set 2/5"
        )
        setLines.forEach { line ->
            assertEquals(
                "Expected set line to classify as SET_BONUS: $line",
                EffectLineCategory.SET_BONUS,
                UnscoredEffectClassifier.classifyLine(line, isFromDescriptionColumn = true)
            )
        }

        // Unclear non-description lines stay conservatively flagged so real mechanics aren't hidden
        val unclearLines = listOf(
            "Channels lunar energy on critical strikes",
            "Hidden arcane surge",
            "+14 Shadow Damage"
        )
        unclearLines.forEach { line ->
            assertEquals(
                "Expected unclear line to stay flagged as UNSCORED_EFFECT: $line",
                EffectLineCategory.UNSCORED_EFFECT,
                UnscoredEffectClassifier.classifyLine(line, isFromDescriptionColumn = false)
            )
        }
    }

    @Test
    fun effectLines_neverShowRawSpellPlaceholders() {
        fun shown(raw: String) = ItemDisplayResolver.parseUpgradeDbEffectLines(effects = raw).single()

        assertEquals("Equip: Restores ? mana per 5 sec.", shown("Equip: Restores \$s1 mana per 5 sec."))
        assertEquals("Use: Cast ? sec faster.", shown("Use: Cast \$/1000;s1 sec faster."))
        assertEquals("Chance on hit: ? to ? Fire damage.", shown("Chance on hit: \$m1 to \$M1 Fire damage."))
        assertEquals("Use: ?% haste for an unknown time.", shown("Use: \$12345s1% haste for \$12345d."))
        assertEquals("Use: Heals ? every ? sec.", shown("Use: Heals \${\$m1*(1+\${\$s2/10})}.1 every \$t1 sec."))
        assertEquals("Equip: Lasts ? secs.", shown("Equip: Lasts \$/1000;12345S1 \$lsec:secs;."))
        assertEquals("Equip: ?", shown("Equip: \$?s123|a45[Heals you][Harms you]"))
        assertEquals("Equip: Effect details unavailable.", shown("Equip: \$@spelldesc12345"))
        // Real text is left exactly as it is.
        listOf("Use: Restores 9 health every 5 sec.", "Costs $5 at the fair", "Chance on hit: 35% slow").forEach {
            assertEquals(it, shown(it))
        }
    }

    @Test
    fun warmFromUpgradeDb_cleansPlaceholders_andStillFlagsTheEffect() {
        val dbFile = File(appContext.filesDir, "forever-upgrade-items.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT NOT NULL, description TEXT, effects TEXT)")
            db.execSQL(
                "INSERT INTO items VALUES (95201, 'Humming Charm', 'It hums \$s1 notes.', " +
                    "'Equip: Reduces cast time by \$/1000;s1 sec.')"
            )
        }
        ItemDisplayResolver.warmFromUpgradeDb(appContext)

        val details = ItemDisplayResolver.upgradeDbItemDetails(95201)!!
        assertEquals(listOf("Equip: Reduces cast time by ? sec.", "It hums ? notes."), details.effectLines)
        val flagged = UnscoredEffectClassifier.classify(
            details.effectLines,
            itemName = details.name,
            knownFlavorLines = details.flavorDescriptionLines
        )
        assertEquals(listOf("Equip: Reduces cast time by ? sec."), flagged.flaggedLines)
        assertTrue(details.hasUnscoredEffects)
    }

    @Test
    fun warmFromUpgradeDb_ignoresDescriptionAndBenignTooltip_flagsRealEffectsSetPiecesAndUnclearLines() {
        val dbFile = File(appContext.filesDir, "forever-upgrade-items.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY,
                    name TEXT NOT NULL,
                    quality INTEGER,
                    item_level INTEGER,
                    required_level INTEGER,
                    inventory_type INTEGER,
                    bonding TEXT,
                    strength REAL,
                    stamina REAL,
                    armor REAL,
                    description TEXT,
                    tooltip TEXT,
                    effects TEXT,
                    other_stats TEXT,
                    item_set TEXT,
                    use_effect TEXT,
                    spell_description TEXT
                )
                """.trimIndent()
            )
            // Item A: benign flavor description + benign tooltip metadata only -> NOT flagged
            db.execSQL(
                """
                INSERT INTO items VALUES (
                    95101, 'Plain Mail Hauberk', 3, 58, 54, 5, 'Binds when equipped',
                    18, 16, 360,
                    'Crafted for long marches across Kalimdor.',
                    'Plain Mail Hauberk|Binds when equipped|Chest · Mail|360 Armor|+18 Strength|+16 Stamina|Durability 120 / 120|Requires Level 54',
                    '', '', '', '', ''
                )
                """.trimIndent()
            )
            // Item B: set piece only -> flagged as SET_BONUS
            db.execSQL(
                """
                INSERT INTO items VALUES (
                    95102, 'Bloodmail Hauberk', 3, 60, 56, 5, 'Binds when picked up',
                    16, 15, 370,
                    '', 'Binds when picked up', '', '', 'Bloodmail Regalia', '', ''
                )
                """.trimIndent()
            )
            // Item C: real proc effect -> flagged as EFFECT
            db.execSQL(
                """
                INSERT INTO items VALUES (
                    95103, 'Stormstrike Chestguard', 3, 60, 56, 5, 'Binds when equipped',
                    17, 15, 365,
                    'Crackles faintly in rain.', '',
                    'Chance on hit: Blasts the target for 40 Nature damage.', '', '', '', ''
                )
                """.trimIndent()
            )
            // Item D: unclear tooltip text -> stays conservatively flagged as EFFECT
            db.execSQL(
                """
                INSERT INTO items VALUES (
                    95104, 'Enigmatic Mail Vest', 3, 59, 55, 5, 'Binds when equipped',
                    17, 14, 355,
                    '', 'Resonates with ancient spirits', '', '', '', '', ''
                )
                """.trimIndent()
            )
        }

        ItemDisplayResolver.warmFromUpgradeDb(appContext)

        val benignDb = ItemDisplayResolver.upgradeDbItemDetails(95101)
        val setDb = ItemDisplayResolver.upgradeDbItemDetails(95102)
        val procDb = ItemDisplayResolver.upgradeDbItemDetails(95103)
        val unclearDb = ItemDisplayResolver.upgradeDbItemDetails(95104)

        assertNotNull(benignDb)
        assertFalse("Benign description + tooltip metadata must not set hasUnscoredEffects", benignDb!!.hasUnscoredEffects)
        assertTrue(setDb!!.hasUnscoredEffects)
        assertTrue(procDb!!.hasUnscoredEffects)
        assertTrue("Unclear tooltip line must stay flagged", unclearDb!!.hasUnscoredEffects)

        val hero = shamanHero()
        val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val scorer = GearScore.forCharacter(hero, config, emptyMap())
        val equippedChest = hero.equippedItems.first()
        val equippedBySlot = mapOf(GearSlot.CHEST to equippedChest)

        fun assessCandidate(itemId: Int, name: String, stats: CharacterStats) = GearUpgradeBrowser.assessOffer(
            offer = UpgradeCandidateResult(
                item = com.example.domain.CatalogItem(
                    itemId = itemId,
                    name = name,
                    slot = GearSlot.CHEST,
                    itemLevel = 58,
                    requiredLevel = 54,
                    rarity = ItemRarity.RARE,
                    acquireType = ItemAcquireType.AH_BOE,
                    sourceLocation = "Auction House",
                    bossOrQuestName = "",
                    suitableClasses = setOf(WowClass.SHAMAN),
                    expectedOutscaleLevel = 60,
                    stats = stats
                ),
                currentItemName = equippedChest.name,
                metricDelta = 18.0,
                pctGain = 45.0,
                metricUnit = "pts",
                longevityLabel = "",
                ahPriceCopper = 80_000L,
                copperPerDps = null
            ),
            scorer = scorer,
            equipped = equippedChest,
            currentHit = 0.0,
            equippedBySlot = equippedBySlot,
            character = hero
        )

        val benignAssessment = assessCandidate(95101, "Plain Mail Hauberk", benignDb.stats)
        assertNull("Benign item must have no unscored effect warning", benignAssessment.unscoredEffectWarning)
        assertEquals(GearComparisonReliability.HIGH, benignAssessment.reliability)

        val setAssessment = assessCandidate(95102, "Bloodmail Hauberk", setDb.stats)
        assertEquals(UnscoredEffectChipKind.SET_BONUS, setAssessment.unscoredEffectWarning?.chipKind)
        assertEquals("Set bonus not scored", setAssessment.unscoredEffectWarning?.chipLabel)
        assertNull("Unscored set bonus uses chip instead of long card hint", setAssessment.compactCardHint)

        val procAssessment = assessCandidate(95103, "Stormstrike Chestguard", procDb.stats)
        assertEquals(UnscoredEffectChipKind.EFFECT, procAssessment.unscoredEffectWarning?.chipKind)
        assertEquals("Effect not scored", procAssessment.unscoredEffectWarning?.chipLabel)
        assertEquals(
            listOf("Chance on hit: Blasts the target for 40 Nature damage."),
            procAssessment.unscoredEffectWarning?.affectedItems?.single()?.flaggedLines
        )

        val unclearAssessment = assessCandidate(95104, "Enigmatic Mail Vest", unclearDb.stats)
        assertEquals(UnscoredEffectChipKind.EFFECT, unclearAssessment.unscoredEffectWarning?.chipKind)
        assertTrue(
            unclearAssessment.unscoredEffectWarning?.affectedItems?.single()?.flaggedLines
                ?.contains("Resonates with ancient spirits") == true
        )
    }

    @Test
    fun simScreen_showsCompactUnscoredChipAndTapDialog_andOmitsChipForBenignDescription() {
        val nowMs = 1_796_600_000_000L
        val hero = shamanHero()
        val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, emptyMap())

        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                95201 to UpgradeDbItemDetails(
                    itemId = 95201,
                    name = "Clean Lore Hauberk",
                    rarity = ItemRarity.RARE,
                    slot = GearSlot.CHEST,
                    itemLevel = 58,
                    requiredLevel = 54,
                    effectLines = listOf("Woven by thunderhorn smiths.", "Binds when equipped", "+18 Strength"),
                    flavorDescriptionLines = setOf("Woven by thunderhorn smiths."),
                    stats = CharacterStats(strength = 18.0, stamina = 16.0, armor = 360.0),
                    hasUnscoredEffects = false
                ),
                95202 to UpgradeDbItemDetails(
                    itemId = 95202,
                    name = "Tempest Proc Hauberk",
                    rarity = ItemRarity.RARE,
                    slot = GearSlot.CHEST,
                    itemLevel = 59,
                    requiredLevel = 55,
                    effectLines = listOf("Chance on hit: Deals 35 Nature damage."),
                    stats = CharacterStats(strength = 17.0, stamina = 15.0, armor = 355.0),
                    hasUnscoredEffects = true
                ),
                95203 to UpgradeDbItemDetails(
                    itemId = 95203,
                    name = "Bloodmail Chestpiece",
                    rarity = ItemRarity.RARE,
                    slot = GearSlot.CHEST,
                    itemLevel = 59,
                    requiredLevel = 55,
                    effectLines = listOf("Set: Bloodmail Regalia"),
                    stats = CharacterStats(strength = 20.0, stamina = 14.0, armor = 350.0),
                    hasUnscoredEffects = true
                )
            )
        )

        fun ahOffer(itemId: Int, name: String, str: Double) = UpgradeCandidateResult(
            item = com.example.domain.CatalogItem(
                itemId = itemId,
                name = name,
                slot = GearSlot.CHEST,
                itemLevel = 58,
                requiredLevel = 54,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats(strength = str, stamina = 15.0, armor = 355.0)
            ),
            currentItemName = "Worn Mail Hauberk",
            metricDelta = 15.0,
            pctGain = 40.0,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = 60_000L,
            copperPerDps = null
        )

        val offers = listOf(
            ahOffer(95201, "Clean Lore Hauberk", 18.0),
            ahOffer(95202, "Tempest Proc Hauberk", 17.0),
            ahOffer(95203, "Bloodmail Chestpiece", 20.0)
        )
        val scan = UpgradeScanResult(
            observed = nowMs - 10 * 60_000L,
            scored = 3,
            positive = 3,
            skipReasons = emptyMap(),
            offers = offers,
            refreshFailed = false,
            profileLabel = "Enhancement · Leveling"
        )
        val market = mapOf(
            95201 to marketSnapshot(95201, "Clean Lore Hauberk", 60_000L, scan.observed),
            95202 to marketSnapshot(95202, "Tempest Proc Hauberk", 60_000L, scan.observed),
            95203 to marketSnapshot(95203, "Bloodmail Chestpiece", 60_000L, scan.observed)
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simConfig = config,
                        simResult = simResult,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        marketItems = market,
                        isLiveMarketApi = true,
                        ahUpgradeScan = scan,
                        hasExactGearScanForCurrentScoring = true
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()

        // Benign lore-description card has no unscored chip
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_95201"))
        assertTrue(
            "Benign description item must not display unscored effect chip",
            composeRule.onAllNodes(hasTestTag("gear_unscored_effect_chip_95201"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Proc item shows compact "Effect not scored" chip (no long warning text on card) and opens dialog on tap
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_95202"))
        assertTrue(
            "Long unscored warning text should not clutter collapsed card",
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_upgrade_card_95202")) and hasText("not included in the score", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("gear_unscored_effect_chip_95202")
            .assertIsDisplayed()
            .assertTextContains("Effect not scored", substring = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gear_unscored_effect_dialog").assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_unscored_effect_dialog")) and hasText("Candidate: Tempest Proc Hauberk", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_unscored_effect_dialog")) and hasText("Deals 35 Nature damage", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_unscored_effect_dialog_close").performClick()
        composeRule.waitForIdle()

        // Set-only item shows compact "Set bonus not scored" chip and names the set piece in the dialog
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_95203"))
        composeRule.onNodeWithTag("gear_unscored_effect_chip_95203")
            .assertIsDisplayed()
            .assertTextContains("Set bonus not scored", substring = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gear_unscored_effect_dialog").assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_unscored_effect_dialog")) and hasText("Candidate: Bloodmail Chestpiece", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_unscored_effect_dialog")) and hasText("Set: Bloodmail Regalia", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_unscored_effect_dialog_close").performClick()
    }

    @Test
    fun weightsCardNamesSpecOnce_andCardOmitsMatchingRealmAndScanAge() {
        val nowMs = 1_796_600_000_000L
        val scanObservedMs = nowMs - 15 * 60_000L
        val olderItemObservedMs = nowMs - 4 * 60 * 60_000L
        val formatAge: (Long, Long) -> String = { ts, now ->
            val mins = ((now - ts) / 60_000L).coerceAtLeast(0L)
            if (mins < 60L) "${mins}m ago" else "${mins / 60L}h ago"
        }

        // Pure helper checks for realm and scan-age deduplication
        val matching = GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
            activeRegion = WowRegion.EU,
            activeRuleset = WowRuleset.Normal,
            marketItem = marketSnapshot(95301, "Same Pool Chest", 50_000L, scanObservedMs),
            summaryScanObservedMs = scanObservedMs,
            summaryShowsScanAge = true,
            nowMs = nowMs,
            formatAge = formatAge
        )
        assertNull("Matching realm/ruleset must be omitted from card", matching.marketLabel)
        assertNull("Matching scan age must be omitted from card", matching.quoteAgeLabel)

        val differentRealm = GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
            activeRegion = WowRegion.EU,
            activeRuleset = WowRuleset.Normal,
            marketItem = marketSnapshot(95302, "PvP Pool Chest", 50_000L, scanObservedMs, region = WowRegion.EU, ruleset = WowRuleset.PvP),
            summaryScanObservedMs = scanObservedMs,
            summaryShowsScanAge = true,
            nowMs = nowMs,
            formatAge = formatAge
        )
        assertEquals("EU PvP", differentRealm.marketLabel)
        assertNull(differentRealm.quoteAgeLabel)

        val differentAge = GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
            activeRegion = WowRegion.EU,
            activeRuleset = WowRuleset.Normal,
            marketItem = marketSnapshot(95303, "Older Quote Chest", 50_000L, olderItemObservedMs),
            summaryScanObservedMs = scanObservedMs,
            summaryShowsScanAge = true,
            nowMs = nowMs,
            formatAge = formatAge
        )
        assertNull(differentAge.marketLabel)
        assertEquals("4h ago", differentAge.quoteAgeLabel)

        val summaryHidden = GearUpgradeBrowser.resolveCardMarketAndAgeDiff(
            activeRegion = WowRegion.EU,
            activeRuleset = WowRuleset.Normal,
            marketItem = marketSnapshot(95304, "No Summary Age Chest", 50_000L, scanObservedMs),
            summaryScanObservedMs = scanObservedMs,
            summaryShowsScanAge = false,
            nowMs = nowMs,
            formatAge = formatAge
        )
        assertEquals("15m ago", summaryHidden.quoteAgeLabel)

        // UI check: top weights/profile card names Enhancement only once when Poise is active
        val hero = shamanHero()
        val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, emptyMap())
        val poisePkg = PoiseWeightPackage(
            addonVersion = "1.12.1",
            defaultsRevision = 4,
            scalesByClass = mapOf(
                WowClass.SHAMAN to listOf(
                    PoiseScaleDefinition(
                        wowClass = WowClass.SHAMAN,
                        key = "ENHANCEMENT",
                        name = "Enhancement",
                        tab = 2,
                        leveling = true,
                        spell = false,
                        weights = mapOf("STRENGTH" to 2.0, "AGILITY" to 1.5, "STAMINA" to 0.8)
                    )
                )
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simConfig = config,
                        simResult = simResult,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        poisePackage = poisePkg,
                        activePoiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENHANCEMENT")
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gear_spec_profile_title")
            .assertIsDisplayed()
            .assertTextContains("Poise · Enhancement", substring = true)
        composeRule.onNodeWithTag("gear_scoring_source_badge")
            .assertIsDisplayed()
            .assertTextContains("Active weights: Poise v1.12.1", substring = true)
        assertEquals(
            "Spec name should appear only once in the top weights card",
            1,
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag("gear_summary_and_caps_card")) and hasText("Enhancement", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().size
        )
    }

    @Test
    fun outdatedScoring_autoRescoresOfflineWhenLocalDataPresent_orShowsReasonWhenMissing() {
        // Pure reason helper checks
        assertEquals(
            DataFreshnessPolicy.GearLocalRescoreReason.READY_LOCALLY,
            DataFreshnessPolicy.resolveGearLocalRescoreReason(hasCachedItemDatabase = true, hasCachedMarketSnapshot = true)
        )
        assertNull(DataFreshnessPolicy.outdatedScoringReasonLabel(DataFreshnessPolicy.GearLocalRescoreReason.READY_LOCALLY))
        assertEquals(
            "Scoring outdated · needs item DB & AH scan",
            DataFreshnessPolicy.outdatedScoringReasonLabel(
                DataFreshnessPolicy.resolveGearLocalRescoreReason(hasCachedItemDatabase = false, hasCachedMarketSnapshot = false)
            )
        )
        assertEquals(
            "Scoring outdated · item DB not on phone",
            DataFreshnessPolicy.outdatedScoringReasonLabel(
                DataFreshnessPolicy.resolveGearLocalRescoreReason(hasCachedItemDatabase = false, hasCachedMarketSnapshot = true)
            )
        )
        assertEquals(
            "Scoring outdated · no local AH scan",
            DataFreshnessPolicy.outdatedScoringReasonLabel(
                DataFreshnessPolicy.resolveGearLocalRescoreReason(hasCachedItemDatabase = true, hasCachedMarketSnapshot = false)
            )
        )
        assertEquals(
            "Scoring outdated · couldn't rescore locally",
            DataFreshnessPolicy.outdatedScoringReasonLabel(
                DataFreshnessPolicy.resolveGearLocalRescoreReason(
                    hasCachedItemDatabase = true,
                    hasCachedMarketSnapshot = true,
                    localRescoreFailed = true
                )
            )
        )

        // Compose case A: Scoring outdated with NO local DB/AH files -> no auto-scan, keeps button with reason
        val nowMs = 1_796_600_000_000L
        val hero = shamanHero()
        val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, emptyMap())
        val ahScope = DataFreshnessPolicy.ahMarketScopeKey(hero.region, hero.ruleset, hero.faction)
        val gearScope = DataFreshnessPolicy.gearScanScopeKey(hero.id, hero.region, hero.ruleset, hero.faction)
        val outdatedState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            simConfig = config,
            simResult = simResult,
            region = hero.region,
            ruleset = hero.ruleset,
            faction = hero.faction,
            currentGearScoringProfileKey = "profile_v2",
            hasExactGearScanForCurrentScoring = false,
            sourceFreshness = mapOf(
                ahScope to PersistedSourceFreshness(
                    scopeKey = ahScope,
                    sourceId = FreshnessSource.AH_MARKET.id,
                    lastSyncedAtMs = nowMs - 8 * 60_000L,
                    dataObservedAtMs = nowMs - 8 * 60_000L
                ),
                gearScope to PersistedSourceFreshness(
                    scopeKey = gearScope,
                    sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
                    lastSyncedAtMs = nowMs - 8 * 60_000L,
                    dataObservedAtMs = nowMs - 8 * 60_000L,
                    scoringProfileKey = "profile_v1",
                    marketObservedAtMs = nowMs - 8 * 60_000L
                )
            )
        )

        var missingCalls = 0
        var missingLastRefresh: Boolean? = null
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = outdatedState,
                    onOpenArmory = {},
                    onScanAhUpgrades = { refresh ->
                        missingCalls += 1
                        missingLastRefresh = refresh
                    },
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals("Must not auto-scan when local DB and AH snapshot are missing", 0, missingCalls)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("ah_upgrade_scan_button"))
        composeRule.onNodeWithTag("ah_upgrade_scan_button")
            .assertIsDisplayed()
            .assertTextContains("Scan to update", substring = true)
            .assertTextContains("Scoring outdated · needs item DB & AH scan", substring = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, missingCalls)
        assertEquals("Manual tap when local files are missing must request refresh=true", true, missingLastRefresh)
    }

    @Test
    fun outdatedScoring_autoRescoresOfflineWhenBothLocalFilesExist() {
        val nowMs = 1_796_600_000_000L
        val hero = shamanHero()
        val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, emptyMap())
        val ahScope = DataFreshnessPolicy.ahMarketScopeKey(hero.region, hero.ruleset, hero.faction)
        val gearScope = DataFreshnessPolicy.gearScanScopeKey(hero.id, hero.region, hero.ruleset, hero.faction)

        // Create both required local offline files on disk for the active Umbral Market source
        val dbFile = File(appContext.filesDir, "forever-upgrade-items.db")
        dbFile.writeBytes(byteArrayOf(1, 2, 3, 4))
        val scanDir = File(appContext.filesDir, "umbral-scans").apply { mkdirs() }
        val ahFile = File(scanDir, "eu.normal.horde.json")
        ahFile.writeText("""{"version":1,"region":"eu","ruleset":"normal","faction":"horde","set":"eu-normal","houseId":114,"observedAtEpochMs":$nowMs,"scannedAtEpochMs":$nowMs,"snapshotKey":"test_snap","rows":[]}""")

        val calls = mutableListOf<Boolean>()
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simConfig = config,
                        simResult = simResult,
                        region = hero.region,
                        ruleset = hero.ruleset,
                        faction = hero.faction,
                        currentGearScoringProfileKey = "profile_v2",
                        hasExactGearScanForCurrentScoring = false,
                        sourceFreshness = mapOf(
                            ahScope to PersistedSourceFreshness(
                                scopeKey = ahScope,
                                sourceId = FreshnessSource.AH_MARKET.id,
                                lastSyncedAtMs = nowMs - 8 * 60_000L,
                                dataObservedAtMs = nowMs - 8 * 60_000L
                            ),
                            gearScope to PersistedSourceFreshness(
                                scopeKey = gearScope,
                                sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
                                lastSyncedAtMs = nowMs - 8 * 60_000L,
                                dataObservedAtMs = nowMs - 8 * 60_000L,
                                scoringProfileKey = "profile_v1",
                                marketObservedAtMs = nowMs - 8 * 60_000L
                            )
                        )
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = { refresh -> calls += refresh },
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals("Should auto-rescore once when both local files exist", listOf(false), calls)
    }
}
