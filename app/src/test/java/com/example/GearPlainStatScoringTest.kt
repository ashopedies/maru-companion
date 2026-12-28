package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.LedgerScanStore
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearComparisonAssessment
import com.example.domain.GearComparisonReliability
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.ItemAcquireType
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.PlainStatKind
import com.example.domain.PlainStatLines
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.ScoringAttackStyle
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UnscoredEffectChipKind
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
import kotlinx.coroutines.runBlocking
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
class GearPlainStatScoringTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)

    private fun cleanup() {
        ItemDisplayResolver.clearDynamicCachesForTest()
        File(context.filesDir, "forever-upgrade-items.db").delete()
        File(context.filesDir, "auction-scans").deleteRecursively()
    }

    @Before
    fun setUp() = cleanup()

    @After
    fun tearDown() = cleanup()

    private companion object {
        const val MELEE_CRIT_2 = "Equip: Improves your chance to get a critical strike with melee attacks by 2%."
        const val SPELL_CRIT_1 = "Equip: Improves your chance to get a critical strike with spells by 1%."
        const val SPELL_POWER_22 = "Equip: Increases damage and healing done by magical spells and effects by up to 22."
        const val AP_26 = "Equip: +26 Attack Power."
        const val MP5_10 = "Equip: Restores 10 mana per 5 sec."
    }

    private fun hero(
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        equipped: List<EquippedSlotItem> = emptyList()
    ) = ForeverCharacter(
        id = "plain_stat_hero",
        name = "Testhero",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = 59,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private fun scorer(hero: ForeverCharacter) = GearScore.forCharacter(hero, config, emptyMap())
    private val enhancement get() = scorer(hero())
    private val elemental get() = scorer(hero(spec = "Elemental"))
    private val hunter get() = scorer(hero(WowClass.HUNTER, "Marksmanship"))
    private val tank get() = scorer(hero(WowClass.WARRIOR, "Protection"))

    private fun details(id: Int, name: String, stats: CharacterStats, vararg lines: String) = UpgradeDbItemDetails(
        itemId = id, name = name, stats = stats, effectLines = lines.toList(), isClassicEstimate = true
    )

    private fun register(vararg items: UpgradeDbItemDetails) =
        ItemDisplayResolver.registerUpgradeDbDetails(items.associateBy { it.itemId })

    private fun worn(slot: GearSlot, id: Int, name: String, stats: CharacterStats = CharacterStats()) =
        EquippedSlotItem(slot, id, name, 55, ItemRarity.RARE, stats = stats)

    private fun offer(id: Int, name: String, slot: GearSlot, stats: CharacterStats, requiredLevel: Int = 55) =
        UpgradeCandidateResult(
            item = CatalogItem(
                itemId = id, name = name, slot = slot, itemLevel = 60, requiredLevel = requiredLevel,
                rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House", bossOrQuestName = "",
                suitableClasses = WowClass.entries.toSet(), expectedOutscaleLevel = 65, stats = stats
            ),
            currentItemName = "Worn item", metricDelta = 10.0, pctGain = 20.0, metricUnit = "pts",
            longevityLabel = "", ahPriceCopper = 60_000L, copperPerDps = null
        )

    private fun assess(
        offer: UpgradeCandidateResult,
        worn: EquippedSlotItem?,
        scorer: GearScore
    ): GearComparisonAssessment = GearUpgradeBrowser.assessOffer(
        offer = offer, scorer = scorer, equipped = worn, currentHit = 0.0,
        equippedBySlot = worn?.let { mapOf(it.slot to it) }.orEmpty()
    )

    @Test
    fun parser_readsPlainLines_andRejectsConditionalOnes() {
        val plain = mapOf(
            MELEE_CRIT_2 to (PlainStatKind.MELEE_CRIT to 2.0),
            SPELL_CRIT_1 to (PlainStatKind.SPELL_CRIT to 1.0),
            SPELL_POWER_22 to (PlainStatKind.SPELL_DAMAGE_AND_HEALING to 22.0),
            AP_26 to (PlainStatKind.ATTACK_POWER to 26.0),
            MP5_10 to (PlainStatKind.MANA_PER_5 to 10.0),
            "Equip: +17 ranged Attack Power." to (PlainStatKind.RANGED_ATTACK_POWER to 17.0),
            "Equip: Increases healing done by spells and effects by up to 44." to (PlainStatKind.HEALING to 44.0),
            "Equip: Improves your chance to hit by 1%." to (PlainStatKind.PHYSICAL_HIT to 1.0),
            "Equip: Improves your chance to hit with spells by 1%." to (PlainStatKind.SPELL_HIT to 1.0),
            "Equip: Restores 10 health every 5 sec." to (PlainStatKind.HEALTH_PER_5 to 10.0),
            "hp5 +5" to (PlainStatKind.HEALTH_PER_5 to 5.0),
            "Equip: Increased Defense +7." to (PlainStatKind.DEFENSE to 7.0),
            "Equip: Increases your chance to dodge an attack by 1%." to (PlainStatKind.DODGE to 1.0),
            "Equip: Increases your chance to parry an attack by 1%." to (PlainStatKind.PARRY to 1.0),
            "Equip: Increases your chance to block attacks with a shield by 2%." to (PlainStatKind.BLOCK to 2.0),
            "Equip: Increases the block value of your shield by 14." to (PlainStatKind.BLOCK_VALUE to 14.0)
        )
        plain.forEach { (line, expected) ->
            val parsed = PlainStatLines.parse(line)
            assertEquals(line, expected, parsed?.let { it.kind to it.amount })
        }
        listOf(
            "Equip: +30 Attack Power against Undead.",
            "+15 Attack Power against Beasts",
            "Equip: +40 Attack Power in Cat, Bear, and Dire Bear forms only.",
            "Equip: +20 Attack Power. This effect is tripled in Forest and Grassland areas.",
            "Equip: Restores 4 mana per 5 sec to your Imp.",
            "Equip: Restores 3 health every 4 sec.",
            "Equip: Increases the critical strike chance of Lightning Bolt by 1%.",
            "Equip: Increases damage done by Fire spells and effects by up to 14.",
            "+14 Fire spell damage",
            "Equip: Restores ? mana per 5 sec.",
            "Chance on hit: Blasts the target for 40 Nature damage.",
            "Use: +26 Attack Power.",
            "Use: Restores 10 mana per 5 sec.",
            "Resonates with ancient spirits"
        ).forEach { assertNull(it, PlainStatLines.parse(it)) }
    }

    @Test
    fun textStats_areNeverDoubleCounted_andKeepRealPercentages() {
        val numeric = CharacterStats(attackPower = 30.0, critPct = 1.0)
        assertEquals(numeric, PlainStatLines.addMissing(numeric, listOf(AP_26, MELEE_CRIT_2), ScoringAttackStyle.MELEE))
        assertEquals(
            CharacterStats(attackPower = 26.0, critPct = 2.0),
            PlainStatLines.addMissing(CharacterStats(), listOf(AP_26, MELEE_CRIT_2), ScoringAttackStyle.MELEE)
        )
    }

    @Test
    fun critHitAndRangedAttackPower_onlyCountForTheMatchingProfile() {
        fun stats(line: String, scorer: GearScore) =
            PlainStatLines.addMissing(CharacterStats(), listOf(line), scorer.attackStyle)

        assertEquals(CharacterStats(), stats(SPELL_CRIT_1, enhancement))
        assertEquals(1.0, stats(SPELL_CRIT_1, elemental).critPct, 0.0)
        assertEquals(CharacterStats(), stats(MELEE_CRIT_2, elemental))
        assertEquals(CharacterStats(), stats(MELEE_CRIT_2, hunter))
        assertEquals(CharacterStats(), stats("Equip: Improves your chance to hit with spells by 1%.", enhancement))
        assertEquals(CharacterStats(), stats("Equip: Improves your chance to hit by 1%.", elemental))
        assertEquals(CharacterStats(), stats("Equip: +17 ranged Attack Power.", enhancement))
        assertEquals(17.0, stats("Equip: +17 ranged Attack Power.", hunter).attackPower, 0.0)

        val gun = details(1, "Gun", CharacterStats(attackPower = 17.0)).copy(rangedAttackPower = 17.0)
        assertEquals(0.0, gun.scoringStatsFor(enhancement.attackStyle).attackPower, 0.0)
        assertEquals(17.0, gun.scoringStatsFor(hunter.attackStyle).attackPower, 0.0)
    }

    @Test
    fun curatedSpellCrit_isNotScoredAsMeleeCrit() {
        val staff = ForeverCatalog.gearCatalog.first { it.itemId == 18842 }
        register(details(18842, staff.name, CharacterStats(intellect = 37.0), SPELL_CRIT_1))
        assertEquals(0.0, GearUpgradeBrowser.withSuitedHitAndCrit(staff, enhancement).stats.critPct, 0.0)
        assertEquals(1.0, GearUpgradeBrowser.withSuitedHitAndCrit(staff, elemental).stats.critPct, 0.0)
    }

    @Test
    fun wornItem_usesClassicTextOnlyWithoutArmoryStats() {
        register(details(11823, "Luminary Kilt", CharacterStats(intellect = 20.0, stamina = 8.0), SPELL_POWER_22))
        val armory = CharacterStats(intellect = 20.0, stamina = 8.0, armor = 218.0)

        val withArmory = GearUpgradeBrowser.resolveEquippedSlot(
            worn(GearSlot.LEGS, 11823, "Luminary Kilt", armory), scorer = elemental
        )
        assertEquals(armory, withArmory.stats)
        assertFalse(withArmory.hasUnscoredEffects)

        val withoutArmory = GearUpgradeBrowser.resolveEquippedSlot(
            worn(GearSlot.LEGS, 11823, "Luminary Kilt"), scorer = elemental
        )
        assertEquals(22.0, withoutArmory.stats.spellPower, 0.0)
        assertFalse(withoutArmory.hasUnscoredEffects)
    }

    @Test
    fun enhancementExamples_ringLeggingsAndGloves_showNoEffectBadge() {
        register(
            details(275044, "Bloodsport Band", CharacterStats(stamina = 6.0, attackPower = 22.0), "hp5 +5"),
            details(11823, "Luminary Kilt", CharacterStats(intellect = 20.0, stamina = 8.0), SPELL_POWER_22),
            details(20369, "Azurite Fists", CharacterStats(agility = 6.0, stamina = 7.0, intellect = 7.0), SPELL_CRIT_1)
        )
        val cases = listOf(
            offer(18821, "Quick Strike Ring", GearSlot.FINGER1, CharacterStats(strength = 5.0, stamina = 8.0, attackPower = 30.0, critPct = 1.0)) to
                worn(GearSlot.FINGER1, 275044, "Bloodsport Band", CharacterStats(stamina = 6.0, attackPower = 22.0)),
            offer(252606, "Pristine Scorpid Leggings", GearSlot.LEGS, CharacterStats(strength = 18.0, spellPower = 38.0, healingPower = 38.0, critPct = 1.0)) to
                worn(GearSlot.LEGS, 11823, "Luminary Kilt", CharacterStats(intellect = 20.0, stamina = 8.0)),
            offer(19049, "Timbermaw Brawlers", GearSlot.HANDS, CharacterStats(strength = 21.0, agility = 14.0, stamina = 9.0)) to
                worn(GearSlot.HANDS, 20369, "Azurite Fists", CharacterStats(agility = 6.0, stamina = 7.0, intellect = 7.0))
        )
        cases.forEach { (candidate, equipped) ->
            val result = assess(candidate, equipped, enhancement)
            assertNull(candidate.item.name, result.unscoredEffectWarning)
            assertTrue(result.caveats.toString(), result.caveats.isEmpty())
            assertEquals(GearComparisonReliability.HIGH, result.reliability)
        }
    }

    @Test
    fun savageGladiatorChain_countsMeleeCrit_andShowsOnlyTheSetBadge() {
        val base = CharacterStats(strength = 13.0, agility = 14.0, stamina = 13.0)
        val chain = details(11726, "Savage Gladiator Chain", base, MELEE_CRIT_2, "Set: The Gladiator")
        register(chain)
        val stats = chain.scoringStatsFor(enhancement.attackStyle)
        assertEquals(2.0, stats.critPct, 0.0)

        val equipped = worn(GearSlot.CHEST, 1, "Worn Mail", CharacterStats(strength = 5.0))
        val scored = assess(offer(11726, chain.name, GearSlot.CHEST, stats), equipped, enhancement)
        assertEquals(UnscoredEffectChipKind.SET_BONUS, scored.unscoredEffectWarning?.chipKind)
        assertEquals("Set bonus not scored", scored.unscoredEffectWarning?.chipLabel)
        assertTrue(scored.filteredWeightedContributions.any { it.first == "Crit" && it.second > 0.0 })

        // The same line stays flagged when a score left that crit out.
        val leftOut = assess(offer(11726, chain.name, GearSlot.CHEST, base), equipped, enhancement)
        assertEquals("Effect not scored", leftOut.unscoredEffectWarning?.chipLabel)
    }

    @Test
    fun procsUnclearLinesAndTankHealthRegen_stayFlagged_andWornOnlyIsNamed() {
        val stats = CharacterStats(strength = 20.0, stamina = 10.0)
        register(
            details(1, "Proc Band", stats, "Chance on hit: Blasts the target for 40 Nature damage.", SPELL_CRIT_1),
            details(2, "Odd Band", stats, "Resonates with ancient spirits"),
            details(3, "Bloodsport Band", stats, "hp5 +5"),
            details(4, "Plain Band", stats)
        )
        fun warning(candidateId: Int, wornId: Int, scorer: GearScore) = assess(
            offer(candidateId, "Candidate", GearSlot.FINGER1, stats.copy(strength = 30.0)),
            worn(GearSlot.FINGER1, wornId, "Worn Band", stats),
            scorer
        ).unscoredEffectWarning

        val proc = warning(1, 4, enhancement)!!
        assertEquals("Effect not scored", proc.chipLabel)
        assertEquals(1, proc.affectedItems.single().flaggedLines.size)
        assertEquals(listOf(SPELL_CRIT_1), proc.notRelevantLines.map { it.line })
        assertEquals("Effect not scored", warning(2, 4, enhancement)?.chipLabel)
        assertEquals("Worn item: effect not scored", warning(4, 2, enhancement)?.chipLabel)

        assertEquals("Effect not scored", warning(3, 4, tank)?.chipLabel)
        assertEquals("Worn item: effect not scored", warning(4, 3, tank)?.chipLabel)
        listOf(enhancement, elemental, scorer(hero(spec = "Restoration"))).forEach {
            assertNull(it.profile.displayName, warning(3, 3, it))
        }
    }

    @Test
    fun poiseWeights_decideWhichStatsMatter() {
        fun poise(weights: Map<String, Double>): GearScore {
            val scale = PoiseScaleDefinition(
                wowClass = WowClass.SHAMAN, key = "ENHANCEMENT", name = "Enhancement", weights = weights
            )
            return GearScore.forCharacter(
                hero(), config, emptyMap(),
                poisePackage = PoiseWeightPackage(
                    addonVersion = "1", defaultsRevision = 1, scalesByClass = mapOf(WowClass.SHAMAN to listOf(scale))
                ),
                poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = scale.key)
            )
        }
        val stats = CharacterStats(strength = 20.0)
        register(details(1, "Mana Band", stats, MP5_10), details(2, "Plain Band", stats))
        fun warning(scorer: GearScore): String? {
            assertTrue(scorer.isUsingPoiseWeights)
            return assess(
                offer(1, "Mana Band", GearSlot.FINGER1, stats),
                worn(GearSlot.FINGER1, 2, "Plain Band", stats),
                scorer
            ).unscoredEffectWarning?.chipLabel
        }
        assertNull(warning(poise(mapOf("STRENGTH" to 1.0))))
        assertEquals("Effect not scored", warning(poise(mapOf("STRENGTH" to 1.0, "MP5" to 0.5))))
    }

    @Test
    fun auctionScan_scoresPlainText_likeTheCatalog_andKeepsExclusions() = runBlocking {
        createDb { db ->
            fun item(id: Int, name: String, effects: String, set: String = "", quality: Int = 3, source: String = "") =
                db.execSQL(
                    "INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, " +
                        "inventory_type, slot, strength, estimated, effects, item_set, bonding, source_summary) " +
                        "VALUES (?, ?, ?, 57, 52, 'Armor', 'Mail', 10, 'Hands', 12, 1, ?, ?, 'Binds when equipped', ?)",
                    arrayOf<Any>(id, name, quality, effects, set, source)
                )
            item(97001, "Plain Text Gauntlets", "$MELEE_CRIT_2 | $AP_26 | $SPELL_CRIT_1")
            item(97002, "Proc Gauntlets", "$AP_26 | Chance on hit: Blasts the target for 40 Nature damage.")
            item(97003, "Set Gauntlets", AP_26, set = "Some Set")
            item(97004, "Sampled Gauntlets", AP_26, quality = 2, source = "World drop: 527 creatures")
        }
        saveAhSnapshot(97001, 97002, 97003, 97004)
        val hero = hero(equipped = listOf(worn(GearSlot.HANDS, 1, "Old Gloves", CharacterStats(strength = 3.0))))
        val scan = AuctionUpgradeScan(context).run(hero, config, refresh = false)!!

        val scanned = scan.allRankedOffers.single()
        assertEquals(97001, scanned.item.itemId)
        assertEquals(CharacterStats(strength = 12.0, attackPower = 26.0, critPct = 2.0), scanned.item.stats)
        assertEquals(3, scan.skipReasons["Unscored effect, stat or set bonus"])

        val catalog = ItemDisplayResolver.upgradeDbItemDetails(97001)!!
        assertTrue(catalog.isClassicEstimate)
        assertEquals(scanned.item.stats, catalog.scoringStatsFor(scorer(hero).attackStyle))
        assertEquals(
            12.0,
            ItemDisplayResolver.upgradeDbItemDetails(97004)!!.scoringStatsFor(ScoringAttackStyle.MELEE).strength,
            0.0
        )
        assertEquals(
            0.0,
            ItemDisplayResolver.upgradeDbItemDetails(97004)!!.scoringStatsFor(ScoringAttackStyle.MELEE).attackPower,
            0.0
        )

        val sheet = buildUpgradeOfferSheetData(
            offer = scanned, character = hero, marketPoolLabel = "EU", observedAtEpochMs = null,
            profileLabel = "", scorer = scorer(hero), currentHit = 0.0
        )
        assertEquals(CLASSIC_STATS_NOTE, sheet.baseItem.statsSourceNote)
        assertNull(sheet.swapComparison?.assessment?.unscoredEffectWarning)
    }

    private fun createDb(insert: (SQLiteDatabase) -> Unit) {
        SQLiteDatabase.openOrCreateDatabase(File(context.filesDir, "forever-upgrade-items.db"), null).use { db ->
            val realColumns = listOf(
                "is_unique", "strength", "agility", "stamina", "intellect", "spirit", "attack_power",
                "ranged_attack_power", "spell_damage", "spell_power", "healing", "mp5", "armor", "bonus_armor",
                "hit", "crit", "haste", "dps", "dps_approx", "speed", "estimated", "hidden", "junk", "defense",
                "dodge", "parry", "block", "block_value", "expertise", "fire_res", "frost_res", "nature_res",
                "shadow_res", "arcane_res"
            ).joinToString { "$it REAL DEFAULT 0" }
            val textColumns = listOf(
                "item_class", "subclass", "slot", "bonding", "source_summary", "required_reputation",
                "effects", "other_stats", "item_set"
            ).joinToString { "$it TEXT DEFAULT ''" }
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Mail', 40)")
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, " +
                    "quality_name TEXT DEFAULT 'Rare', item_level INTEGER, required_level INTEGER, " +
                    "inventory_type INTEGER, class_mask INTEGER, $realColumns, $textColumns)"
            )
            insert(db)
        }
    }

    private fun saveAhSnapshot(vararg ids: Int) {
        val nowMs = System.currentTimeMillis()
        LedgerScanStore(context.filesDir).save(
            "forever.normal.horde.eu",
            buildString {
                appendLine("AHL1|forever/normal/horde/eu|${(nowMs - 120_000L) / 1000L}|${ids.size}")
                ids.forEach { appendLine("$it:50000:50000:2:::::") }
            },
            nowMs
        )
    }

    @Test
    fun gearCardFooter_alignsPillAndBadge_andBadgeStaysEasyToTap() = checkFooter(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h780dp-xhdpi")
    fun gearCardFooter_worksOnNarrowScreenWithLargeFont() = checkFooter(fontScale = 1.6f)

    private fun checkFooter(fontScale: Float) {
        val stats = CharacterStats(strength = 8.0, stamina = 8.0, armor = 260.0)
        val hero = hero(equipped = listOf(worn(GearSlot.CHEST, 94001, "Worn Mail Hauberk", stats)))
        register(details(95202, "Tempest Hauberk", stats, "Chance on hit: Deals 35 Nature damage.", SPELL_CRIT_1))
        val candidate = offer(95202, "Tempest Hauberk", GearSlot.CHEST, stats.copy(strength = 25.0), requiredLevel = 60)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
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
                            isLiveMarketApi = true,
                            ahUpgradeScan = UpgradeScanResult(
                                observed = System.currentTimeMillis(), scored = 1, positive = 1,
                                skipReasons = emptyMap(), offers = listOf(candidate), refreshFailed = false
                            ),
                            hasExactGearScanForCurrentScoring = true
                        ),
                        onOpenArmory = {},
                        onScanAhUpgrades = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
        val list = composeRule.onNodeWithTag("sim_lazy_column")
        list.performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        list.performScrollToNode(hasTestTag("gear_upgrade_card_95202"))

        fun bounds(tag: String) =
            composeRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val dp = composeRule.density.density
        val chip = bounds("gear_unscored_effect_chip_95202")
        val pill = bounds("gear_req_level_95202")
        val watch = bounds("ah_upgrade_watch_95202")
        val card = bounds("gear_upgrade_card_95202")
        val value = composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_95202")) and hasText("pts / gold", substring = true),
            useUnmergedTree = true
        ).fetchSemanticsNode().boundsInRoot
        // Same line at normal size. At large sizes the pill may wrap, but must never overlap the chip.
        if (fontScale == 1f) {
            assertEquals(chip.center.y, pill.center.y, 1f)
            assertTrue("chip reserves too much height: ${chip.height / dp}", chip.height / dp <= 36.5f)
        }
        assertTrue("tap area: ${chip.height / dp}", chip.height / dp >= 35.5f)
        assertTrue(chip.right <= pill.left || chip.bottom <= pill.top)
        assertTrue(chip.right <= watch.left)
        assertTrue("space below footer", (card.bottom - maxOf(maxOf(watch.bottom, pill.bottom, chip.bottom), value.bottom)) / dp <= 14f)

        list.performScrollToNode(hasTestTag("gear_unscored_effect_chip_95202"))
        // The tap area reaches past the visible badge, also when a pill wraps right next to it.
        composeRule.onNodeWithTag("gear_unscored_effect_chip_95202").assertIsDisplayed()
            .assertTextContains("Effect not scored", substring = true)
            .performTouchInput { down(Offset(centerX, height - 1f)); up() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_unscored_effect_dialog").assertIsDisplayed()
        assertNotNull(composeRule.onNodeWithTag("gear_unscored_effect_not_relevant", useUnmergedTree = true).fetchSemanticsNode())

        // The comparison sheet says once, quietly, that the candidate comes from Classic data.
        composeRule.onNodeWithTag("gear_unscored_effect_dialog_close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_upgrade_card_95202").performTouchInput { down(Offset(width / 3f, 20f)); up() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_stats_source_note", useUnmergedTree = true).assertTextContains(CLASSIC_STATS_NOTE)
    }
}
