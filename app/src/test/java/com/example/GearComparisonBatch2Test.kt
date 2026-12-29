package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.UpgradeScanResult
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearComparisonReliability
import com.example.domain.GearComparisonVerdict
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearStatRelevance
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
import com.example.ui.MaruUiState
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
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
class GearComparisonBatch2Test {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setUp() {
        ItemDisplayResolver.clearDynamicCachesForTest()
    }

    @After
    fun tearDown() {
        ItemDisplayResolver.clearDynamicCachesForTest()
    }

    private fun hero(
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        level: Int = 59,
        equipped: List<EquippedSlotItem> = emptyList()
    ) = ForeverCharacter(
        id = "batch2_${wowClass.name.lowercase()}_$level",
        name = "TestHero",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private fun offerFor(
        item: CatalogItem,
        currentName: String = "Current Item",
        metricDelta: Double = 0.0,
        pctGain: Double = 0.0,
        ahPriceCopper: Long? = 100_000L
    ) = UpgradeCandidateResult(
        item = item,
        currentItemName = currentName,
        metricDelta = metricDelta,
        pctGain = pctGain,
        metricUnit = "pts",
        longevityLabel = "",
        ahPriceCopper = ahPriceCopper,
        copperPerDps = null
    )

    private fun verifiedMarketSnap(itemId: Int, name: String, priceCopper: Long) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Armor",
        rarity = ItemRarity.RARE,
        minBuyoutCopper = priceCopper,
        marketAvg7dCopper = priceCopper,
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
    fun verdictClassifications_coverUpgradeSmallGainSidegradeDowngradeAndEmptySlot() {
        val warrior = hero(wowClass = WowClass.WARRIOR, spec = "Protection", level = 60)
        val config = SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3)
        val tankScorer = GearScore.forCharacter(warrior, config, emptyMap())

        val equippedChest = EquippedSlotItem(
            slot = GearSlot.CHEST,
            itemId = 91001,
            name = "Solid Breastplate",
            itemLevel = 58,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 20.0, stamina = 20.0, armor = 600.0)
        )

        // 1. Clear upgrade
        val strongUpgrade = CatalogItem(
            itemId = 91002,
            name = "Bulwark Chestplate",
            slot = GearSlot.CHEST,
            itemLevel = 62,
            requiredLevel = 58,
            rarity = ItemRarity.EPIC,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "UBRS",
            bossOrQuestName = "Boss",
            suitableClasses = setOf(WowClass.WARRIOR),
            expectedOutscaleLevel = 65,
            stats = CharacterStats(strength = 24.0, stamina = 32.0, armor = 780.0, defense = 10.0)
        )
        val upgradeAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(strongUpgrade, equippedChest.name),
            scorer = tankScorer,
            equipped = equippedChest,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.CHEST to equippedChest),
            character = warrior
        )
        assertEquals(GearComparisonVerdict.UPGRADE, upgradeAssessment.verdict)
        assertEquals(GearComparisonReliability.HIGH, upgradeAssessment.reliability)
        assertTrue(upgradeAssessment.explanation.startsWith("Upgrade —"))
        assertNull("Clean unambiguous upgrade should not clutter compact cards", upgradeAssessment.compactCardHint)

        // 2. Small gain (tiny +0.5 stamina on high-score tank chest -> ~+1.1 pts, < 1%)
        val tinyGain = strongUpgrade.copy(
            itemId = 91003,
            name = "Slightly Better Breastplate",
            stats = CharacterStats(strength = 20.0, stamina = 20.5, armor = 600.0)
        )
        val smallGainAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(tinyGain, equippedChest.name),
            scorer = tankScorer,
            equipped = equippedChest,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.CHEST to equippedChest),
            character = warrior
        )
        assertEquals(GearComparisonVerdict.SMALL_GAIN, smallGainAssessment.verdict)
        assertEquals("Small gain — unlikely to make a noticeable difference.", smallGainAssessment.explanation)
        assertNotNull(smallGainAssessment.compactCardHint)

        // 3. Sidegrade trading damage for survivability (lose 14 Str = -14 pts, gain 7 Sta = +15.4 pts -> +1.4 pts / ~1.0%)
        val sidegradeItem = strongUpgrade.copy(
            itemId = 91004,
            name = "Stalwart Breastplate",
            stats = CharacterStats(strength = 6.0, stamina = 27.0, armor = 600.0)
        )
        val sidegradeAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(sidegradeItem, equippedChest.name),
            scorer = tankScorer,
            equipped = equippedChest,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.CHEST to equippedChest),
            character = warrior
        )
        assertEquals(GearComparisonVerdict.SIDEGRADE, sidegradeAssessment.verdict)
        assertEquals("Sidegrade — trades damage for survivability.", sidegradeAssessment.explanation)

        // 4. Clear downgrade
        val weakerChest = strongUpgrade.copy(
            itemId = 91005,
            name = "Worn Breastplate",
            stats = CharacterStats(strength = 10.0, stamina = 10.0, armor = 400.0)
        )
        val downgradeAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(weakerChest, equippedChest.name),
            scorer = tankScorer,
            equipped = equippedChest,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.CHEST to equippedChest),
            character = warrior
        )
        assertEquals(GearComparisonVerdict.DOWNGRADE, downgradeAssessment.verdict)
        assertTrue(downgradeAssessment.explanation.startsWith("Downgrade —"))

        // 5. Empty slot
        val emptyAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(strongUpgrade, "Empty Chest slot"),
            scorer = tankScorer,
            equipped = null,
            currentHit = 0.0,
            equippedBySlot = emptyMap(),
            character = warrior
        )
        assertEquals(GearComparisonVerdict.UPGRADE, emptyAssessment.verdict)
        assertTrue(emptyAssessment.isEmptySlot)
        assertEquals("Upgrade — fills an empty Chest slot with relevant stats.", emptyAssessment.explanation)
    }

    @Test
    fun enchantedEquippedItemVsUnenchantedCandidate_surfacesCaveatAndSheetEnchant() {
        val equippedWeapon = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 91101,
            name = "Enchanted Waraxe",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            enchantName = "Crusader",
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 45.0),
            weaponSpeedSec = 3.4
        )
        val candidateWeapon = CatalogItem(
            itemId = 91102,
            name = "Fresh Greataxe",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 57,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 14.0, stamina = 12.0, weaponDps = 47.0),
            weaponType = WeaponType.TWO_HAND_AXE,
            weaponSpeedSec = 3.5,
            isTwoHanded = true
        )
        val shaman = hero(equipped = listOf(equippedWeapon))
        val scorer = GearScore.forCharacter(shaman, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())

        val sheet = buildUpgradeOfferSheetData(
            offer = offerFor(candidateWeapon, equippedWeapon.name),
            character = shaman,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = 1_796_560_000_000L,
            profileLabel = scorer.profile.displayName,
            scorer = scorer,
            currentHit = 0.0
        )
        val comp = requireNotNull(sheet.swapComparison)
        val assessment = requireNotNull(comp.assessment)

        assertEquals(GearComparisonReliability.MODERATE, assessment.reliability)
        assertTrue(
            "Caveats must warn about losing Crusader enchant",
            assessment.caveats.any { it.contains("Crusader") && it.contains("unenchanted", ignoreCase = true) }
        )
        assertEquals("Crusader", comp.replacedEnchantName)
        assertEquals(3.4, comp.replacedWeaponSpeedSec ?: 0.0, 1e-4)
        assertEquals(3.5, comp.candidateWeaponSpeedSec ?: 0.0, 1e-4)
    }

    @Test
    fun missingDataAndUnscoredEffects_returnCantTellInsteadOfMisleadingHitMessageOrStaleDelta() {
        val effectOnlyTrinket = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 91201,
            name = "Diamond Flask",
            itemLevel = 52,
            rarity = ItemRarity.RARE,
            stats = CharacterStats()
        )
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                91201 to UpgradeDbItemDetails(
                    itemId = 91201,
                    name = "Diamond Flask",
                    slot = GearSlot.TRINKET1,
                    hasUnscoredEffects = true,
                    effectLines = listOf("Use: Restores 9 health every 5 sec and increases Strength by 75 for 1 min.")
                )
            )
        )
        val statTrinket = CatalogItem(
            itemId = 91202,
            name = "Basic Stat Trinket",
            slot = GearSlot.TRINKET1,
            itemLevel = 55,
            requiredLevel = 52,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 12.0)
        )
        val shaman = hero(equipped = listOf(effectOnlyTrinket))
        val scorer = GearScore.forCharacter(shaman, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())

        // Stale precomputed metricDelta = +12.0 MUST NOT leak through as a confident upgrade!
        val staleOffer = offerFor(statTrinket, effectOnlyTrinket.name, metricDelta = 12.0, pctGain = 100.0)
        val eval = GearUpgradeBrowser.evaluateOffer(
            offer = staleOffer,
            scorer = scorer,
            equipped = effectOnlyTrinket,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.TRINKET1 to effectOnlyTrinket)
        )
        assertTrue(eval.equippedUnknown)
        assertEquals(0.0, eval.deltaPoints, 1e-6)

        val sheet = buildUpgradeOfferSheetData(
            offer = staleOffer,
            character = shaman,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = null,
            profileLabel = scorer.profile.displayName,
            scorer = scorer,
            currentHit = 0.0
        )
        val comp = requireNotNull(sheet.swapComparison)
        val assessment = requireNotNull(comp.assessment)

        assertEquals(GearComparisonVerdict.CANT_TELL, assessment.verdict)
        assertEquals(GearComparisonReliability.LOW, assessment.reliability)
        assertFalse(assessment.canTrustScore)
        assertNull("Unreliable Can't tell comparison should not show fake numeric delta", comp.deltaPoints)
        assertTrue(
            "Explanation must cite unscored effect, NOT falsely blame Hit rating",
            assessment.explanation.contains("unscored effect", ignoreCase = true) &&
                !assessment.explanation.contains("Hit", ignoreCase = true)
        )
        assertTrue(assessment.tradeOffRows.any { it.isMissingData && it.statName.contains("Equipped") })
    }

    @Test
    fun missingWeaponDpsAndMissingWeaponSpeed_areExplicitlyDistinguishedFromZero() {
        val equippedNoDps = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 91301,
            name = "Incomplete Axe",
            itemLevel = 52,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 12.0, stamina = 10.0) // weaponDps missing (0.0)
        )
        val candidateAxe = CatalogItem(
            itemId = 91302,
            name = "Complete Axe",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 55,
            requiredLevel = 52,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 46.0),
            weaponType = WeaponType.TWO_HAND_AXE,
            weaponSpeedSec = 3.6,
            isTwoHanded = true
        )
        val shaman = hero(equipped = listOf(equippedNoDps))
        val scorer = GearScore.forCharacter(shaman, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())

        val missingDpsAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(candidateAxe, equippedNoDps.name),
            scorer = scorer,
            equipped = equippedNoDps,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.MAIN_HAND to equippedNoDps),
            character = shaman
        )
        assertEquals(GearComparisonVerdict.CANT_TELL, missingDpsAssessment.verdict)
        assertEquals(GearComparisonReliability.LOW, missingDpsAssessment.reliability)
        assertTrue(missingDpsAssessment.explanation.contains("weapon DPS is missing", ignoreCase = true))
        assertTrue(missingDpsAssessment.tradeOffRows.any { it.isMissingData && it.rawDeltaText == "Missing on equipped" })

        // Now give equipped weapon DPS, but leave weaponSpeedSec missing -> scorable with MODERATE caveat
        val equippedNoSpeed = equippedNoDps.copy(
            stats = CharacterStats(strength = 12.0, stamina = 10.0, weaponDps = 42.0),
            weaponSpeedSec = null
        )
        val missingSpeedAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(candidateAxe, equippedNoSpeed.name),
            scorer = scorer,
            equipped = equippedNoSpeed,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.MAIN_HAND to equippedNoSpeed),
            character = shaman
        )
        assertEquals(GearComparisonVerdict.UPGRADE, missingSpeedAssessment.verdict)
        assertEquals(GearComparisonReliability.MODERATE, missingSpeedAssessment.reliability)
        assertTrue(missingSpeedAssessment.caveats.any { it.contains("Weapon speed is missing", ignoreCase = true) })
        assertTrue(missingSpeedAssessment.tradeOffRows.any { it.isMissingData && it.statName == "Weapon speed" })
    }

    @Test
    fun pairedSlotsShieldsTwoHandedAndHitUnknown_surfaceAccurateTrustContext() {
        // 1. Paired ring note picks weaker ring slot
        val strongRing = EquippedSlotItem(GearSlot.FINGER1, 91401, "Strong Ring", 58, ItemRarity.RARE, stats = CharacterStats(strength = 18.0))
        val weakRing = EquippedSlotItem(GearSlot.FINGER2, 91402, "Weak Ring", 45, ItemRarity.UNCOMMON, stats = CharacterStats(strength = 5.0))
        val newRing = CatalogItem(
            itemId = 91403, name = "Upgrade Ring", slot = GearSlot.FINGER2, itemLevel = 58, requiredLevel = 54,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House",
            bossOrQuestName = "BoE", suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 14.0)
        )
        val shaman = hero(equipped = listOf(strongRing, weakRing))
        val scorer = GearScore.forCharacter(shaman, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val ringAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(newRing, weakRing.name),
            scorer = scorer,
            equipped = weakRing,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.FINGER1 to strongRing, GearSlot.FINGER2 to weakRing),
            character = shaman
        )
        assertEquals("Compared against your weaker ring slot (Finger 2).", ringAssessment.pairedSlotNote)

        // 2. Hit-changing swap with unknown currentHit -> Can't tell with accurate Hit reason
        val hitRing = newRing.copy(itemId = 91404, name = "Hit Ring", stats = CharacterStats(strength = 10.0, hitPct = 1.0))
        val hitUnknownAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(hitRing, weakRing.name),
            scorer = scorer,
            equipped = weakRing,
            currentHit = null,
            equippedBySlot = mapOf(GearSlot.FINGER1 to strongRing, GearSlot.FINGER2 to weakRing),
            character = shaman
        )
        assertEquals(GearComparisonVerdict.CANT_TELL, hitUnknownAssessment.verdict)
        assertTrue(hitUnknownAssessment.explanation.contains("Hit%", ignoreCase = true))
        assertTrue(hitUnknownAssessment.tradeOffRows.any { it.isMissingData && it.statName == "Current Hit%" })

        // 3. Two-handed swap displacing enchanted shield for Healer -> warns about shield armor loss and enchant, keeps MH/OH clear
        val mh = EquippedSlotItem(GearSlot.MAIN_HAND, 91410, "1H Mace", 55, ItemRarity.RARE, stats = CharacterStats(intellect = 10.0, healingPower = 20.0, weaponDps = 35.0), weaponSpeedSec = 2.4)
        val shield = EquippedSlotItem(GearSlot.OFF_HAND, 91411, "Stout Buckler", 55, ItemRarity.RARE, enchantName = "+7 Stamina", stats = CharacterStats(intellect = 10.0, armor = 1800.0, healingPower = 15.0))
        val staff = CatalogItem(
            itemId = 91412, name = "Healing Staff", slot = GearSlot.MAIN_HAND, itemLevel = 60, requiredLevel = 56,
            rarity = ItemRarity.EPIC, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Stratholme",
            bossOrQuestName = "Boss", suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 65,
            stats = CharacterStats(intellect = 28.0, healingPower = 55.0, weaponDps = 48.0),
            weaponType = WeaponType.STAFF, weaponSpeedSec = 2.9, isTwoHanded = true
        )
        val healer = hero(spec = "Restoration", equipped = listOf(mh, shield))
        val healerScorer = GearScore.forCharacter(healer, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val healerSheet = buildUpgradeOfferSheetData(
            offer = offerFor(staff, mh.name),
            character = healer,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = null,
            profileLabel = healerScorer.profile.displayName,
            scorer = healerScorer,
            currentHit = 0.0
        )
        val healerComp = requireNotNull(healerSheet.swapComparison)
        val healerAssessment = requireNotNull(healerComp.assessment)
        assertTrue(healerAssessment.caveats.any { it.contains("Stout Buckler") && it.contains("1800 Armor") })
        assertTrue(healerAssessment.caveats.any { it.contains("+7 Stamina") })
        assertEquals("+7 Stamina", healerComp.displacedOffhandEnchantName)
        assertNotNull(healerComp.displacedOffhandStats)
        // Armor loss should appear as SECONDARY (not hidden in unweighted) because dropping a shield is a meaningful survivability trade-off
        val armorRow = healerAssessment.tradeOffRows.firstOrNull { it.statName == "Armor" }
        assertNotNull(armorRow)
        assertEquals(GearStatRelevance.SECONDARY, armorRow!!.relevance)

        // 4. Tank incomplete shield defensive stats caveat
        val tank = hero(wowClass = WowClass.WARRIOR, spec = "Protection", level = 60)
        val tankScorer = GearScore.forCharacter(tank, SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3), emptyMap())
        val incompleteShield = EquippedSlotItem(GearSlot.OFF_HAND, 91420, "Plain Buckler", 55, ItemRarity.RARE, stats = CharacterStats(stamina = 12.0, armor = 1900.0))
        val betterShield = CatalogItem(
            itemId = 91421, name = "Aegis Shield", slot = GearSlot.OFF_HAND, itemLevel = 60, requiredLevel = 58,
            rarity = ItemRarity.RARE, acquireType = ItemAcquireType.DUNGEON, sourceLocation = "UBRS",
            bossOrQuestName = "Boss", suitableClasses = setOf(WowClass.WARRIOR), expectedOutscaleLevel = 64,
            stats = CharacterStats(stamina = 18.0, armor = 2300.0, defense = 8.0, blockValue = 30.0),
            armorType = ArmorType.SHIELD, weaponType = WeaponType.SHIELD
        )
        val shieldAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(betterShield, incompleteShield.name),
            scorer = tankScorer,
            equipped = incompleteShield,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.OFF_HAND to incompleteShield),
            character = tank
        )
        assertEquals(GearComparisonReliability.MODERATE, shieldAssessment.reliability)
        assertTrue(shieldAssessment.caveats.any { it.contains("Shield defensive stats", ignoreCase = true) })
    }

    @Test
    fun statTradeOffs_prioritizeActiveSpecOmitZeroRowsAndRecoverEquippedStatsOnSheet() {
        // Equipped legs omit fixed +1% crit in Armory snapshot, DB has it -> replacedStats on sheet MUST include recovered crit
        ItemDisplayResolver.registerUpgradeDbDetails(
            mapOf(
                91501 to UpgradeDbItemDetails(
                    itemId = 91501,
                    name = "Pristine Scorpid Leggings",
                    slot = GearSlot.LEGS,
                    stats = CharacterStats(agility = 18.0, stamina = 12.0, critPct = 1.0, armor = 144.0)
                )
            )
        )
        val equippedLegs = EquippedSlotItem(
            slot = GearSlot.LEGS,
            itemId = 91501,
            name = "Pristine Scorpid Leggings",
            itemLevel = 57,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(agility = 18.0, stamina = 12.0, armor = 144.0)
        )
        // Candidate has +2 armor (0.02 weighted pts -> must be omitted from weightedContributions so "+0.0 pts" never renders!)
        // and +5 Strength (unweighted for Mage) vs +15 Spell Power (primary for Mage)
        val mage = hero(wowClass = WowClass.MAGE, spec = "Frost", level = 60, equipped = listOf(equippedLegs))
        val mageScorer = GearScore.forCharacter(mage, SimConfig(leveling = false, levelingMode = false, bossLevelDelta = 3), emptyMap())
        val casterLegs = CatalogItem(
            itemId = 91502,
            name = "Frostweave Pants",
            slot = GearSlot.LEGS,
            itemLevel = 59,
            requiredLevel = 56,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.MAGE),
            expectedOutscaleLevel = 62,
            stats = CharacterStats(strength = 5.0, agility = 18.0, stamina = 12.0, intellect = 14.0, spellPower = 22.0, critPct = 1.0, armor = 146.0)
        )
        val sheet = buildUpgradeOfferSheetData(
            offer = offerFor(casterLegs, equippedLegs.name),
            character = mage,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = null,
            profileLabel = mageScorer.profile.displayName,
            scorer = mageScorer,
            currentHit = 0.0
        )
        val comp = requireNotNull(sheet.swapComparison)
        val assessment = requireNotNull(comp.assessment)

        // Recovered crit is now reflected on replacedStats!
        assertEquals(1.0, comp.replacedStats?.critPct ?: 0.0, 1e-6)
        // Zero-delta stats (Agility, Stamina, Crit) are omitted
        assertFalse(assessment.tradeOffRows.any { it.statName == "Agility" })
        assertFalse(assessment.tradeOffRows.any { it.statName == "Stamina" })
        assertFalse(assessment.tradeOffRows.any { it.statName == "Crit" })
        // Spell Power & Intellect (PRIMARY) come before Strength (UNWEIGHTED)
        val spIdx = assessment.tradeOffRows.indexOfFirst { it.statName == "Spell Power" }
        val strIdx = assessment.tradeOffRows.indexOfFirst { it.statName == "Strength" }
        assertTrue(spIdx >= 0 && strIdx > spIdx)
        assertEquals(GearStatRelevance.PRIMARY, assessment.tradeOffRows[spIdx].relevance)
        assertEquals(GearStatRelevance.UNWEIGHTED, assessment.tradeOffRows[strIdx].relevance)
        // No sub-0.05 ("+0.0 pts") weighted rows
        assertTrue(comp.weightedContributions.none { kotlin.math.abs(it.second) < 0.05 })

        // Verify physical spec filters out +2 Armor (+0.02 pts -> would otherwise render "+0.0 pts · Armor")
        val physHero = hero(wowClass = WowClass.SHAMAN, spec = "Enhancement", level = 59, equipped = listOf(equippedLegs))
        val physScorer = GearScore.forCharacter(physHero, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val physCandidate = casterLegs.copy(
            itemId = 91503,
            name = "Slightly Tougher Leggings",
            suitableClasses = setOf(WowClass.SHAMAN),
            stats = CharacterStats(strength = 4.0, agility = 18.0, stamina = 12.0, critPct = 1.0, armor = 146.0)
        )
        val physAssessment = GearUpgradeBrowser.assessOffer(
            offer = offerFor(physCandidate, equippedLegs.name),
            scorer = physScorer,
            equipped = equippedLegs,
            currentHit = 0.0,
            equippedBySlot = mapOf(GearSlot.LEGS to equippedLegs),
            character = physHero
        )
        assertTrue(
            "Sub-0.05 weighted Armor entry (+0.02 pts) must be omitted from filteredWeightedContributions",
            physAssessment.filteredWeightedContributions.none { it.first == "Armor" }
        )
    }

    @Test
    fun swapComparisonSheetUi_rendersVerdictReliabilityCaveatsEnchantAndSpecTradeOffs() {
        val equippedWeapon = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 91601,
            name = "Enchanted Waraxe",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            enchantName = "Crusader",
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 45.0),
            weaponSpeedSec = 3.4
        )
        val candidateWeapon = CatalogItem(
            itemId = 91602,
            name = "Fresh Greataxe",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 57,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 16.0, stamina = 12.0, weaponDps = 48.0),
            weaponType = WeaponType.TWO_HAND_AXE,
            weaponSpeedSec = 3.6,
            isTwoHanded = true
        )
        val shaman = hero(equipped = listOf(equippedWeapon))
        val scorer = GearScore.forCharacter(shaman, SimConfig(leveling = true, bossLevelDelta = 0), emptyMap())
        val sheet = buildUpgradeOfferSheetData(
            offer = offerFor(candidateWeapon, equippedWeapon.name),
            character = shaman,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = 1_796_560_000_000L,
            profileLabel = scorer.profile.displayName,
            scorer = scorer,
            currentHit = 0.0
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN) {
                MaruItemDetailSheetContent(
                    data = sheet,
                    showCompare = true,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("compare_verdict_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_reliability_label", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("compare_reliability_label") and hasText("Compare with care"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_main_reason", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_caveats", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_raw_stat_deltas", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("compare_replaced_enchant", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun simScreenCards_distinguishSmallGainFromClearUpgradeWithoutClutteringClearUpgrades() {
        val equippedRing = EquippedSlotItem(
            slot = GearSlot.FINGER1,
            itemId = 91701,
            name = "Solid Band",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(strength = 12.0, stamina = 12.0)
        )
        val smallGainRing = CatalogItem(
            itemId = 91702,
            name = "Tiny Bump Band",
            slot = GearSlot.FINGER1,
            itemLevel = 56,
            requiredLevel = 52,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 12.5, stamina = 12.0) // +0.5 pts -> Small gain
        )
        val clearUpgradeHelm = CatalogItem(
            itemId = 91703,
            name = "Great Helm",
            slot = GearSlot.HEAD,
            itemLevel = 58,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 22.0, agility = 14.0, stamina = 18.0)
        )
        val shaman = hero(equipped = listOf(equippedRing))
        val cfg = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val market = mapOf(
            91702 to verifiedMarketSnap(91702, smallGainRing.name, 50_000L),
            91703 to verifiedMarketSnap(91703, clearUpgradeHelm.name, 100_000L)
        )
        val simResult = SimEngine.simulate(shaman, cfg, market)
        val smallOffer = offerFor(smallGainRing, equippedRing.name, metricDelta = 0.5, pctGain = 3.0, ahPriceCopper = 50_000L)
        val clearOffer = offerFor(clearUpgradeHelm, "Empty Head slot", metricDelta = 35.0, pctGain = 100.0, ahPriceCopper = 100_000L)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = shaman,
                        characters = listOf(shaman),
                        simConfig = cfg,
                        simResult = simResult,
                        marketItems = market,
                        ahUpgradeScan = UpgradeScanResult(
                            observed = 1_796_560_000_000L,
                            scored = 2,
                            positive = 2,
                            skipReasons = emptyMap(),
                            offers = listOf(clearOffer, smallOffer),
                            refreshFailed = false,
                            allRankedOffers = listOf(clearOffer, smallOffer)
                        )
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        // Clear upgrade stays clean without redundant Upgrade badge
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_91703"))
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_offer_verdict_91703"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Small gain clearly displays "Small gain" pill and concise hint
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_91702"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_offer_verdict_91702")) and hasText("Small gain"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_comparison_hint_91702", useUnmergedTree = true).assertIsDisplayed()
    }
}
