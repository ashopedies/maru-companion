package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.UpgradeScanResult
import com.example.data.mergePersonalStateIdempotent
import com.example.domain.AppearanceSettings
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearBrowserEntry
import com.example.domain.GearCategoryFilter
import com.example.domain.GearMaruCallout
import com.example.domain.GearMaruQuipBucket
import com.example.domain.GearMaruVoice
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WeaponType
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class GearMaruCalloutAndSettingsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun testCharacter(
        id: String = "char-shaman-53",
        name: String = "Drug",
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        level: Int = 53,
        equipped: List<EquippedSlotItem> = emptyList()
    ): ForeverCharacter = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        baseStats = CharacterStats(
            strength = 95.0,
            agility = 78.0,
            stamina = 110.0,
            intellect = 85.0,
            attackPower = 260.0,
            critPct = 10.0,
            hitPct = 2.0
        ),
        equippedItems = equipped
    )

    private fun verifiedAhQuote(itemId: Int, name: String, buyoutCopper: Long): MarketItemSnapshot =
        MarketItemSnapshot(
            itemId = itemId,
            name = name,
            category = "Equipment",
            rarity = ItemRarity.RARE,
            minBuyoutCopper = buyoutCopper,
            marketAvg7dCopper = buyoutCopper,
            quantity = 4,
            volatilityPct = 8.0,
            pctVsAvg = 0.0,
            dealScore = null,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            sourceLabel = "AHledger"
        )

    private fun browserEntry(
        itemId: Int,
        name: String,
        slot: GearSlot,
        deltaPoints: Double,
        gainPercent: Double,
        priceCopper: Long?,
        isAhOffer: Boolean = priceCopper != null
    ): GearBrowserEntry {
        val item = CatalogItem(
            itemId = itemId,
            name = name,
            slot = slot,
            itemLevel = 56,
            requiredLevel = 51,
            rarity = ItemRarity.RARE,
            acquireType = if (isAhOffer) ItemAcquireType.AH_BOE else ItemAcquireType.DUNGEON,
            sourceLocation = if (isAhOffer) "Auction House" else "Blackrock Depths",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 10.0, stamina = 10.0)
        )
        val offer = UpgradeCandidateResult(
            item = item,
            currentItemName = "Old Item",
            metricDelta = deltaPoints,
            pctGain = gainPercent,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = priceCopper,
            copperPerDps = null,
            equippedScore = 50.0,
            candidateScore = 50.0 + deltaPoints
        )
        return GearBrowserEntry(
            offer = offer,
            displayedDelta = deltaPoints,
            gainPercent = gainPercent,
            isAhOffer = isAhOffer
        )
    }

    @Test
    fun powerJumpCallout_selectsExpensiveVsAffordablePool_andStaysQuietWhenCardOneWins() {
        val hero = testCharacter(level = 53, equipped = emptyList())
        val cardOne = browserEntry(
            itemId = 1447,
            name = "Ring of Saviors",
            slot = GearSlot.FINGER1,
            deltaPoints = 12.0,
            gainPercent = 8.0,
            priceCopper = 10_000L // 1g -> 12 pts/g (card #1)
        )

        // 1. Expensive power jump (>= 3g) when not already card #1
        val expensiveJump = browserEntry(
            itemId = 13006,
            name = "Mass of McGowan",
            slot = GearSlot.MAIN_HAND,
            deltaPoints = 64.0,
            gainPercent = 42.0,
            priceCopper = 120_000L // 12g -> 5.33 pts/g (card #2)
        )
        val expensiveCallout = GearMaruVoice.resolveTopCallout(
            character = hero,
            displayedEntries = listOf(cardOne, expensiveJump),
            categoryFilter = GearCategoryFilter.ALL,
            epochDay = 20_500L
        )
        assertTrue(expensiveCallout is GearMaruCallout.PowerJump)
        val exp = expensiveCallout as GearMaruCallout.PowerJump
        assertEquals(13006, exp.targetItemId)
        assertEquals(GearMaruQuipBucket.POWER_JUMP_EXPENSIVE, exp.bucket)
        assertTrue(exp.isExpensive)
        assertTrue(exp.message.contains("Mass of McGowan"))
        assertFalse(exp.message.contains("Ring of Saviors"))
        assertTrue(exp.message.contains("12g"))

        // 2. Affordable / bargain power jump (< 3g) when not already card #1
        val cheapJump = browserEntry(
            itemId = 13007,
            name = "Bargain Battleaxe",
            slot = GearSlot.MAIN_HAND,
            deltaPoints = 32.0,
            gainPercent = 38.0,
            priceCopper = 24_000L // 2g 40s (< 3g)
        )
        val cheapCallout = GearMaruVoice.resolveTopCallout(
            character = hero,
            displayedEntries = listOf(cardOne, cheapJump),
            categoryFilter = GearCategoryFilter.ALL,
            epochDay = 20_500L
        )
        assertTrue(cheapCallout is GearMaruCallout.PowerJump)
        val cheap = cheapCallout as GearMaruCallout.PowerJump
        assertEquals(13007, cheap.targetItemId)
        assertEquals(GearMaruQuipBucket.POWER_JUMP_AFFORDABLE, cheap.bucket)
        assertFalse(cheap.isExpensive)
        assertTrue(cheap.message.contains("Bargain Battleaxe"))
        assertFalse(cheap.message.contains("Ring of Saviors"))

        // 3. Quiet default when card #1 is already the biggest raw power jump
        val quietAlreadyTop = GearMaruVoice.resolveTopCallout(
            character = hero,
            displayedEntries = listOf(expensiveJump, cardOne),
            categoryFilter = GearCategoryFilter.ALL,
            epochDay = 20_500L
        )
        assertNull(quietAlreadyTop)

        // 4. Quiet default when runner-up does not clear >= 25 pts or >= 35% threshold
        val smallJump = browserEntry(
            itemId = 13008,
            name = "Modest Belt",
            slot = GearSlot.WAIST,
            deltaPoints = 18.0,
            gainPercent = 15.0,
            priceCopper = 50_000L
        )
        val quietBelowThreshold = GearMaruVoice.resolveTopCallout(
            character = hero,
            displayedEntries = listOf(cardOne, smallJump),
            categoryFilter = GearCategoryFilter.ALL,
            epochDay = 20_500L
        )
        assertNull(quietBelowThreshold)

        // 5. All four pools expose at least 6 distinct quips (24+ total)
        val expPool = GearMaruVoice.expensivePowerJumpPool("Item", "40", "10g")
        val affPool = GearMaruVoice.affordablePowerJumpPool("Item", "40", "2g")
        val extPool = GearMaruVoice.extremeSlotLagPool("Chest", "Robe", 25, 53, 28)
        val outPool = GearMaruVoice.outdatedSlotLagPool("Chest", "Robe", 38, 53, 15)
        assertTrue(expPool.distinct().size >= 6)
        assertTrue(affPool.distinct().size >= 6)
        assertTrue(extPool.distinct().size >= 6)
        assertTrue(outPool.distinct().size >= 6)
    }

    @Test
    fun laggingSlotCallout_scalesGapBuckets_respectsLevelCapAndCategory_andHonorsRareJewelryRelicSetting() {
        val rareTrinket = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 11815,
            name = "Rune of the Guard Captain",
            itemLevel = 32,
            rarity = ItemRarity.RARE
        )
        val epicRing = EquippedSlotItem(
            slot = GearSlot.FINGER1,
            itemId = 17063,
            name = "Band of Accuria",
            itemLevel = 30,
            rarity = ItemRarity.EPIC
        )
        val rareTotem = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 22395,
            name = "Totem of Rage",
            itemLevel = 28,
            rarity = ItemRarity.RARE
        )
        val outdatedChest = EquippedSlotItem(
            slot = GearSlot.CHEST,
            itemId = 5001,
            name = "Dusty Mail Hauberk",
            itemLevel = 45, // 60 - 45 = 15 ilvls behind -> 12..19 bucket
            rarity = ItemRarity.UNCOMMON
        )
        val shaman60 = testCharacter(
            wowClass = WowClass.SHAMAN,
            level = 60,
            equipped = listOf(rareTrinket, epicRing, rareTotem, outdatedChest)
        )

        // Default toggle ON (true): skips Rare trinket, Epic ring, and Rare Shaman totem -> flags Chest (15 ilvls behind)
        val withIgnoreOn = GearMaruVoice.resolveTopCallout(
            character = shaman60,
            displayedEntries = emptyList(),
            categoryFilter = GearCategoryFilter.ALL,
            ignoreRareTrinketsRingsRelics = true,
            epochDay = 20_501L
        )
        assertTrue(withIgnoreOn is GearMaruCallout.LaggingSlot)
        val chestCallout = withIgnoreOn as GearMaruCallout.LaggingSlot
        assertEquals(GearSlot.CHEST, chestCallout.slot)
        assertEquals(15, chestCallout.ilvlGap)
        assertEquals(GearMaruQuipBucket.SLOT_LAG_OUTDATED, chestCallout.bucket)
        assertFalse(chestCallout.isExtremeRelic)
        assertTrue(chestCallout.message.contains("Dusty Mail Hauberk"))

        // Toggle OFF (false): flags the most outdated protected slot — Rare Shaman Totem (32 ilvls behind -> 20+ extreme bucket)
        val withIgnoreOff = GearMaruVoice.resolveTopCallout(
            character = shaman60,
            displayedEntries = emptyList(),
            categoryFilter = GearCategoryFilter.ALL,
            ignoreRareTrinketsRingsRelics = false,
            epochDay = 20_501L
        )
        assertTrue(withIgnoreOff is GearMaruCallout.LaggingSlot)
        val totemCallout = withIgnoreOff as GearMaruCallout.LaggingSlot
        assertEquals(GearSlot.RANGED, totemCallout.slot)
        assertEquals("Totem", totemCallout.slotLabel)
        assertEquals(32, totemCallout.ilvlGap)
        assertEquals(GearMaruQuipBucket.SLOT_LAG_EXTREME, totemCallout.bucket)
        assertTrue(totemCallout.isExtremeRelic)
        assertTrue(totemCallout.message.contains("Totem of Rage"))

        // Category filter Weapons hides Armor-slot Chest when ignore=true -> quiet default
        val weaponsOnlyWithIgnoreOn = GearMaruVoice.resolveTopCallout(
            character = shaman60,
            displayedEntries = emptyList(),
            categoryFilter = GearCategoryFilter.WEAPONS,
            ignoreRareTrinketsRingsRelics = true,
            epochDay = 20_501L
        )
        assertNull(weaponsOnlyWithIgnoreOn)

        // Uncommon (green) ring is NOT ignored even when ignoreRareTrinketsRingsRelics=true
        val greenRingChar = testCharacter(
            wowClass = WowClass.WARRIOR,
            level = 55,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.FINGER2,
                    itemId = 7001,
                    name = "Copper Band of the Tiger",
                    itemLevel = 30, // 25 behind -> extreme
                    rarity = ItemRarity.UNCOMMON
                )
            )
        )
        val greenRingCallout = GearMaruVoice.resolveTopCallout(
            character = greenRingChar,
            displayedEntries = emptyList(),
            categoryFilter = GearCategoryFilter.ALL,
            ignoreRareTrinketsRingsRelics = true,
            epochDay = 20_501L
        ) as GearMaruCallout.LaggingSlot
        assertEquals(GearSlot.FINGER2, greenRingCallout.slot)
        assertEquals("Ring", greenRingCallout.slotLabel)
        assertEquals(GearMaruQuipBucket.SLOT_LAG_EXTREME, greenRingCallout.bucket)

        // Rare Bow on a Hunter is NOT a relic, so it still flags even with ignore=true
        val hunterWithRareBow = testCharacter(
            wowClass = WowClass.HUNTER,
            level = 58,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.RANGED,
                    itemId = 8001,
                    name = "Venomstrike",
                    itemLevel = 34, // 24 behind
                    rarity = ItemRarity.RARE
                )
            )
        )
        val bowCallout = GearMaruVoice.resolveTopCallout(
            character = hunterWithRareBow,
            displayedEntries = emptyList(),
            categoryFilter = GearCategoryFilter.WEAPONS,
            ignoreRareTrinketsRingsRelics = true,
            epochDay = 20_501L
        ) as GearMaruCallout.LaggingSlot
        assertEquals(GearSlot.RANGED, bowCallout.slot)
        assertEquals("Ranged", bowCallout.slotLabel)
        assertEquals(24, bowCallout.ilvlGap)

        // Level 60 cap check: ilvl 49 at level 60 (gap 11 < 12) stays quiet
        val freshSixty = testCharacter(
            level = 60,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 9001,
                    name = "Helm of Adequate Level",
                    itemLevel = 49,
                    rarity = ItemRarity.RARE
                )
            )
        )
        assertNull(
            GearMaruVoice.resolveTopCallout(
                character = freshSixty,
                displayedEntries = emptyList(),
                categoryFilter = GearCategoryFilter.ALL,
                ignoreRareTrinketsRingsRelics = true,
                epochDay = 20_501L
            )
        )
    }

    @Test
    fun deterministicQuipRotation_staysStableSameDayAndRotatesAcrossDaysAndItems() {
        val hero = testCharacter(level = 55)
        val cardOne = browserEntry(1447, "Ring of Saviors", GearSlot.FINGER1, 10.0, 6.0, 10_000L)
        val itemA = browserEntry(13006, "Mass of McGowan", GearSlot.MAIN_HAND, 80.0, 45.0, 90_000L)
        val itemB = browserEntry(13009, "Blade of Reckoning", GearSlot.MAIN_HAND, 85.0, 48.0, 95_000L)

        // Identical inputs on same day always produce identical message and index
        val firstCall = GearMaruVoice.resolveTopCallout(hero, listOf(cardOne, itemA), GearCategoryFilter.ALL, epochDay = 20_510L)!!
        val secondCall = GearMaruVoice.resolveTopCallout(hero, listOf(cardOne, itemA), GearCategoryFilter.ALL, epochDay = 20_510L)!!
        assertEquals(firstCall.quipIndex, secondCall.quipIndex)
        assertEquals(firstCall.message, secondCall.message)

        // Across 30 consecutive days, rotation visits multiple distinct quips
        val seenIndicesAcrossDays = (20_500L until 20_530L).map { day ->
            GearMaruVoice.resolveTopCallout(hero, listOf(cardOne, itemA), GearCategoryFilter.ALL, epochDay = day)!!.quipIndex
        }.toSet()
        assertTrue("Expected rotation across multiple quips over 30 days, got $seenIndicesAcrossDays", seenIndicesAcrossDays.size >= 4)

        // Different items produce distinct deterministic sequences across days
        val seqA = (20_500L until 20_510L).map { day ->
            GearMaruVoice.resolveTopCallout(hero, listOf(cardOne, itemA), GearCategoryFilter.ALL, epochDay = day)!!.quipIndex
        }
        val seqB = (20_500L until 20_510L).map { day ->
            GearMaruVoice.resolveTopCallout(hero, listOf(cardOne, itemB), GearCategoryFilter.ALL, epochDay = day)!!.quipIndex
        }
        assertFalse("Different target items should not share identical daily quip sequences", seqA == seqB)
    }

    @Test
    fun simScreen_removesMiddleBanner_rendersSingleItemTopCallout_stableAcrossRecomposition_andHandlesTaps() {
        val hero = testCharacter(
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 53,
            equipped = listOf(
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
                    stats = CharacterStats(stamina = 3.0)
                )
            )
        )
        val ringOffer = CatalogItem(
            itemId = 1447,
            name = "Ring of Saviors",
            slot = GearSlot.FINGER1,
            itemLevel = 56,
            requiredLevel = 51,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 61,
            stats = CharacterStats(strength = 8.0, agility = 8.0, stamina = 12.0)
        )
        val maceOffer = CatalogItem(
            itemId = 13006,
            name = "Mass of McGowan",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 57,
            requiredLevel = 57,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            weaponType = WeaponType.ONE_HAND_MACE,
            weaponSpeedSec = 2.8,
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
        val simResult = SimEngine.simulate(hero, config, market)

        var recomposeTick by mutableIntStateOf(0)

        composeRule.setContent {
            val unusedTick = recomposeTick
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
                                marketItems = market,
                                statusMessage = if (unusedTick > 0) "tick_$unusedTick" else null
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            currentEpochDay = 20_520L
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Middle two-item banner is completely removed
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_single_maru_observation"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Switch to AH tab (sorted by pts/gold so Ring of Saviors is #1 and Mass of McGowan triggers PowerJump)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()

        // Single-item top Maru callout renders at top of Gear list and points only to Mass of McGowan
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_top_maru_callout"))
        composeRule.onNodeWithTag("gear_top_maru_callout", useUnmergedTree = true).assertIsDisplayed()
        val initialText = composeRule.onNodeWithTag("gear_top_maru_callout_text", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        assertTrue("Expected top callout to reference Mass of McGowan, got: $initialText", initialText.contains("Mass of McGowan"))
        assertFalse("Top callout must not name two items, got: $initialText", initialText.contains("Ring of Saviors"))

        // Quip stays identical across recomposition on the same day
        recomposeTick = 1
        composeRule.waitForIdle()
        val afterRecomposeText = composeRule.onNodeWithTag("gear_top_maru_callout_text", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString("") { it.text }
        assertEquals(initialText, afterRecomposeText)

        // Tapping top PowerJump callout opens that single item's comparison sheet
        composeRule.onNodeWithTag("gear_top_maru_callout").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun simScreen_laggingSlotTap_activatesSlotFilterChip_andHonorsIgnoreToggle() {
        val hero = testCharacter(
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 60,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.RANGED,
                    itemId = 22395,
                    name = "Totem of Rage",
                    itemLevel = 32, // 28 behind
                    rarity = ItemRarity.RARE
                )
            )
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = false, leveling = false, bossLevelDelta = 3)
        val simResult = SimEngine.simulate(hero, config, emptyMap())
        var ignoreRareJewelry by mutableStateOf(true)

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
                                ahUpgradeScan = UpgradeScanResult(
                                    observed = 1_796_560_000_000L,
                                    scored = 0,
                                    positive = 0,
                                    skipReasons = emptyMap(),
                                    offers = emptyList(),
                                    refreshFailed = false
                                ),
                                marketItems = emptyMap(),
                                ignoreRareTrinketsRingsRelicsForUpgradePrompts = ignoreRareJewelry
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            currentEpochDay = 20_525L
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // With toggle ON, Rare Shaman totem is ignored -> quiet default (no top Maru callout)
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_top_maru_callout"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Flip toggle OFF -> Totem of Rage is flagged and tapping callout focuses the Totem slot filter
        ignoreRareJewelry = false
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_top_maru_callout"))
        composeRule.onNodeWithTag("gear_top_maru_callout", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_top_maru_callout_text") and hasText("Totem of Rage", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("gear_top_maru_callout").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_focused_slot_chip"))
        composeRule.onNodeWithTag("gear_focused_slot_chip", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_focused_slot_chip")) and hasText("Slot: Totem"),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun settingsToggle_rendersWithExpectedCopy_andPersistsAcrossStoreReopenAndTransferCodec() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_gear_maru_pref_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)

        // Default is true
        assertTrue(store.state.value.ignoreRareTrinketsRingsRelicsForUpgradePrompts)

        // Render SettingsBottomSheet and verify title, subtitle, default ON, and toggle click
        var toggleState by mutableStateOf(store.state.value.ignoreRareTrinketsRingsRelicsForUpgradePrompts)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    ignoreRareTrinketsRingsRelicsForUpgradePrompts = toggleState,
                    onIgnoreRareTrinketsRingsRelicsForUpgradePrompts = { enabled ->
                        toggleState = enabled
                        store.setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled)
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Ignore Rare+ trinkets, rings & relics in upgrade prompts")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Skip blue/epic trinkets, rings, and totems/relics when flagging outdated item levels.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("switch_ignore_rare_trinkets_rings_relics")
            .performScrollTo()
            .assertIsOn()
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("switch_ignore_rare_trinkets_rings_relics").assertIsOff()

        // Persists across SharedPreferencesPersonalStore reopen
        assertFalse(store.state.value.ignoreRareTrinketsRingsRelicsForUpgradePrompts)
        val reopened = SharedPreferencesPersonalStore(context, prefsName)
        assertFalse(reopened.state.value.ignoreRareTrinketsRingsRelicsForUpgradePrompts)

        // PhoneTransferCodec round-trip preserves false and defaults missing field to true
        val encoded = PhoneTransferCodec.encodeBundle(
            com.example.data.MaruTransferBundle(
                exportedAtEpochMs = 1_796_560_000_000L,
                preferences = null,
                characters = emptyList(),
                simProfiles = emptyList(),
                personalState = reopened.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertFalse(decoded.personalState.ignoreRareTrinketsRingsRelicsForUpgradePrompts)

        val legacyJson = JSONObject(encoded)
        legacyJson.getJSONObject("personalState").remove("ignoreRareTrinketsRingsRelicsForUpgradePrompts")
        val decodedLegacy = PhoneTransferCodec.decodeBundle(legacyJson.toString()).getOrThrow()
        assertTrue(decodedLegacy.personalState.ignoreRareTrinketsRingsRelicsForUpgradePrompts)

        // mergePersonalStateIdempotent carries incoming setting cleanly
        val merged = mergePersonalStateIdempotent(
            current = PersonalLocalState(ignoreRareTrinketsRingsRelicsForUpgradePrompts = true),
            incoming = PersonalLocalState(ignoreRareTrinketsRingsRelicsForUpgradePrompts = false)
        )
        assertFalse(merged.ignoreRareTrinketsRingsRelicsForUpgradePrompts)
    }
}
