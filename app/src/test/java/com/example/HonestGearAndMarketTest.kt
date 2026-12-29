package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.data.UpgradeScanResult
import com.example.data.gearScoreFor
import com.example.data.isVerifiedAhGearOffer
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DealScore
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearBrowserEntry
import com.example.domain.GearFilterSlot
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.GearUpgradeSortOrder
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemAcquireType
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.MarketSortOrder
import com.example.domain.OpportunityReadiness
import com.example.domain.PriceHistoryCoverage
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
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Gear, item sheet and Market must say what the saved data supports, no more and no less. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class HonestGearAndMarketTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nowMs = 1_796_600_000_000L
    private val twoDaysAgoMs = nowMs - 2 * 86_400_000L
    private val config = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)

    @Before
    fun setUp() = ItemDisplayResolver.clearDynamicCachesForTest()

    @After
    fun tearDown() = ItemDisplayResolver.clearDynamicCachesForTest()

    private fun hero(
        equipped: List<EquippedSlotItem>,
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement"
    ) = ForeverCharacter(
        id = "honest_hero",
        name = "Testhero",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = 55,
        averageItemLevel = 45,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    private val wornChest = EquippedSlotItem(
        GearSlot.CHEST, 94001, "Worn Chest", 45, ItemRarity.UNCOMMON,
        stats = CharacterStats(strength = 3.0, armor = 100.0)
    )

    private fun chestOffer(id: Int, delta: Double = 30.0, isStale: Boolean = false) = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = id,
            name = "Stormforged Hauberk $id",
            slot = GearSlot.CHEST,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 25.0, stamina = 10.0, armor = 200.0),
            armorType = ArmorType.MAIL
        ),
        currentItemName = "Worn Chest",
        metricDelta = delta,
        pctGain = 20.0,
        metricUnit = "pts",
        longevityLabel = "",
        ahPriceCopper = 40_000L,
        copperPerDps = null,
        isStaleListing = isStale
    )

    private fun quote(id: Int, isStale: Boolean = false, avg7d: Long? = null, buyout: Long = 40_000L) = MarketItemSnapshot(
        itemId = id,
        name = "Stormforged Hauberk $id",
        category = "Armor",
        rarity = ItemRarity.RARE,
        minBuyoutCopper = buyout,
        marketAvg7dCopper = avg7d,
        quantity = 5,
        volatilityPct = 5.0,
        pctVsAvg = avg7d?.let { (buyout - it) * 100.0 / it },
        dealScore = avg7d?.let { DealScore.GOOD_BUY },
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = if (isStale) twoDaysAgoMs else nowMs - 60_000L,
        isStale = isStale,
        sourceLabel = "Umbral Market"
    )

    private fun gearState(
        hero: ForeverCharacter,
        offers: List<UpgradeCandidateResult> = emptyList(),
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ) = MaruUiState(
        activeCharacter = hero,
        characters = listOf(hero),
        simConfig = config,
        simResult = SimEngine.simulate(hero, config, emptyMap()),
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        marketItems = marketItems,
        ahUpgradeScan = UpgradeScanResult(
            observed = twoDaysAgoMs,
            scored = offers.size,
            positive = offers.size,
            skipReasons = emptyMap(),
            offers = offers,
            refreshFailed = false,
            allRankedOffers = offers
        ).takeIf { offers.isNotEmpty() }
    )

    private fun showGear(state: MaruUiState) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = state,
                    onOpenArmory = {},
                    onScanAhUpgrades = {},
                    currentEpochDay = 20_500L,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollTo(matcher: SemanticsMatcher) =
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(matcher)

    private fun count(matcher: SemanticsMatcher) =
        composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size

    private fun hasTagStarting(prefix: String) = SemanticsMatcher("tag starts with $prefix") {
        it.config.getOrElseNullable(SemanticsProperties.TestTag) { null }?.startsWith(prefix) == true
    }

    private fun openAuctionTab() {
        scrollTo(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
    }

    // 1. Saved auction upgrades

    @Test
    fun savedAuctionUpgrades_stayListedWithTheirAge_whileCampfireStaysStrict() {
        val offer = chestOffer(95001, isStale = true)
        val saved = mapOf(95001 to quote(95001, isStale = true))
        assertFalse("Campfire only uses current offers", isVerifiedAhGearOffer(offer, saved))
        assertTrue(isVerifiedAhGearOffer(offer, saved, allowSaved = true))
        val bidOnly = saved.mapValues { it.value.copy(provenance = QuoteProvenance.entries.first { p -> p != QuoteProvenance.VERIFIED_UNIT_BUYOUT }) }
        assertFalse("Being saved excuses nothing else", isVerifiedAhGearOffer(offer, bidOnly, allowSaved = true))

        showGear(gearState(hero(listOf(wornChest)), listOf(offer), saved))
        openAuctionTab()
        scrollTo(hasTestTag("gear_upgrade_card_95001"))
        assertTrue("The card says it is saved, and how old it is", count(hasText("Saved · 2d", substring = true)) > 0)
        assertEquals(0, count(hasText("No AH upgrades found", substring = true)))
    }

    // 2. Weak slot with a two-handed weapon, and one slot on AH

    @Test
    fun weakSlotCallout_withATwoHandedWeapon_opensTwoHandedUpgrades() {
        val twoHander = ForeverCatalog.gearCatalog.first {
            it.isTwoHanded && it.slot == GearSlot.MAIN_HAND && WowClass.SHAMAN in it.suitableClasses
        }
        showGear(
            gearState(
                hero(
                    listOf(
                        EquippedSlotItem(
                            GearSlot.MAIN_HAND, twoHander.itemId, twoHander.name, 20, ItemRarity.UNCOMMON,
                            stats = twoHander.stats
                        )
                    )
                )
            )
        )
        scrollTo(hasTestTag("gear_top_maru_callout"))
        composeRule.onNodeWithTag("gear_top_maru_callout").performClick()
        composeRule.waitForIdle()
        scrollTo(hasTestTag("gear_focused_slot_chip"))
        assertEquals(1, count(hasText("Slot: Two-Hand")))
    }

    @Test
    fun singleSlotOnAuctionTab_isNotCutToThree() {
        val entries = (1..8).map {
            GearBrowserEntry(
                offer = chestOffer(95100 + it, delta = 50.0 - it),
                displayedDelta = 50.0 - it,
                gainPercent = 20.0,
                isAhOffer = true,
                itemLevel = 55
            )
        }
        fun shown(slot: GearFilterSlot) = GearUpgradeBrowser.pageUpgradeEntries(
            entries, GearUpgradeSourceFilter.AH, slot, sortOrder = GearUpgradeSortOrder.LARGEST_GAIN
        ).shown(1).size
        assertEquals(8, shown(GearFilterSlot.CHEST))
        assertEquals("All slots keeps its variety", 3, shown(GearFilterSlot.ALL))
    }

    // 3. Market links

    @Test
    fun marketLink_isOnAuctionCardsOnly() {
        showGear(gearState(hero(listOf(wornChest)), listOf(chestOffer(95001)), mapOf(95001 to quote(95001))))
        openAuctionTab()
        scrollTo(hasTestTag("gear_upgrade_card_95001"))
        assertEquals(1, count(hasTestTag("ah_upgrade_ahledger_95001")))

        scrollTo(hasTestTag("gear_source_dungeons"))
        composeRule.onNodeWithTag("gear_source_dungeons").performClick()
        composeRule.waitForIdle()
        scrollTo(hasTagStarting("gear_upgrade_card_"))
        assertTrue(count(hasTagStarting("gear_upgrade_card_")) > 0)
        assertEquals("Dungeon drops cannot be sold there", 0, count(hasTagStarting("ah_upgrade_ahledger_")))
    }

    // 4. Compared ring or trinket slot

    @Test
    fun itemSheet_namesTheComparedRingAndTrinketSlot() {
        listOf(GearSlot.FINGER1 to GearSlot.FINGER2, GearSlot.TRINKET1 to GearSlot.TRINKET2).forEach { (first, second) ->
            val item = ForeverCatalog.gearCatalog.first { it.slot == first }
            val sheet = buildUpgradeOfferSheetData(
                offer = chestOffer(item.itemId).copy(item = item.copy(slot = second)),
                character = hero(listOf(wornChest)),
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = nowMs,
                profileLabel = "",
                nowMs = nowMs
            )
            assertEquals(second, sheet.baseItem.slot)
        }
    }

    // 5. One verdict everywhere

    @Test
    fun unifiedItemSheet_givesTheSameVerdictAsTheGearSheet() {
        val priest = hero(listOf(wornChest), WowClass.PRIEST, "Holy")
        val offer = chestOffer(95001).let {
            it.copy(
                item = it.item.copy(
                    stats = CharacterStats(intellect = 12.0, spirit = 14.0, healingPower = 40.0, hitPct = 1.0),
                    armorType = ArmorType.CLOTH,
                    suitableClasses = setOf(WowClass.PRIEST)
                )
            )
        }
        val state = gearState(priest, listOf(offer), mapOf(95001 to quote(95001)))
            .copy(activePlayIntent = CharacterPlayIntent.HEALING)
        fun gearSheet(isScored: Boolean) = buildUpgradeOfferSheetData(
            offer = offer,
            character = priest,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = twoDaysAgoMs,
            profileLabel = "",
            marketItem = state.marketItems[95001],
            scorer = if (isScored) gearScoreFor(priest, config, saved = null, intent = CharacterPlayIntent.HEALING) else null,
            playIntent = if (isScored) CharacterPlayIntent.HEALING else CharacterPlayIntent.AUTO,
            nowMs = nowMs
        ).swapComparison
        val unified = buildUnifiedItemSheetData(itemId = 95001, uiState = state, nowMs = nowMs).swapComparison
        assertEquals(gearSheet(isScored = true), unified)
        assertNotEquals("The scorer matters here", gearSheet(isScored = false), unified)
    }

    // 7. No average, nothing that depends on one

    @Test
    fun marketWithoutAnAverage_sortsByPriceAndHidesAverageParts() {
        assertEquals(MarketSortOrder.ASKING_PRICE, MakeGoldFilterState().marketSort)
        assertFalse(MarketSortOrder.PCT_VS_AVG in MarketSortOrder.optionsFor(MarketPriceSourceId.UMBRAL))
        assertEquals(MarketSortOrder.entries, MarketSortOrder.optionsFor(MarketPriceSourceId.AHLEDGER))

        // Even an average left over from another source is not shown as if Umbral reported it.
        val market = mapOf(
            13468 to quote(13468, avg7d = 400_000L, buyout = 600_000L).copy(name = "Black Lotus", category = "Herb"),
            13465 to quote(13465, avg7d = 20_000L, buyout = 12_000L).copy(name = "Mountain Silversage", category = "Herb")
        )
        var source by mutableStateOf(MarketPriceSourceId.UMBRAL)
        composeRule.setContent {
            MaruTheme {
                AuctionsScreen(
                    uiState = MaruUiState(
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        marketItems = market,
                        marketSourceId = source
                    ),
                    onRefreshMarket = {},
                    onInspectMarketItem = {}
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, count(hasTestTag("market_movers_card")))
        assertEquals(0, count(hasTagStarting("market_deal_pulse_")))
        assertEquals(0, count(hasText(MarketSortOrder.PCT_VS_AVG.label, substring = true)))

        source = MarketPriceSourceId.AHLEDGER
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_movers_card").assertIsDisplayed()
    }

    @Test
    fun craftCard_waitsForHistoryOnlyWhenTheSourceHasAnAverage() {
        val opp = CraftGoldOpportunity(
            spec = GoldCraftSpec(
                finishedItemId = 13445,
                name = "Elixir of Superior Defense",
                profession = "Alchemy",
                requiredSkill = 265,
                reagents = listOf(13463 to 2),
                confirmedOutputQuantity = 1
            ),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Ready",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "Steady", "7d"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 3000L,
            grossProceedsCopper = 3000L,
            ahFeeCopper = 150L,
            estimatedNetProceedsCopper = 2850L,
            fullMaterialCostCopper = 2000L,
            cashOutlayNowCopper = 2000L,
            estimatedEconomicMarginCopper = 850L,
            priceBasisLabel = "Live AH",
            pricingStatusNote = null,
            reagents = emptyList(),
            sourceLabel = "Umbral Market",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = nowMs,
            isStale = false,
            listingCount = 20,
            calculationSummary = "test",
            marketAvg7dCopper = 3_500L
        )
        val hero = hero(listOf(wornChest))
        var source by mutableStateOf(MarketPriceSourceId.UMBRAL)
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        activeProfessionProfile = CharacterProfessionProfile(
                            characterId = hero.id,
                            professions = listOf(CharacterProfessionEntry("Alchemy", 300))
                        ),
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        craftGoldOpportunities = listOf(opp),
                        makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.CRAFT),
                        marketLastSyncedMs = nowMs,
                        marketSourceId = source
                    ),
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()
        val craftList = SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)
        val card = hasText("Elixir of Superior Defense", substring = true)
        composeRule.onNode(craftList).performScrollToNode(card)
        assertEquals(0, count(hasTestTag("craft_trend_13445")))
        source = MarketPriceSourceId.AHLEDGER
        composeRule.waitForIdle()
        assertEquals(1, count(hasTestTag("craft_trend_13445")))
    }

    // 8. History copy follows the source

    @Test
    fun priceHistoryCopy_followsTheActiveSource() {
        fun coverage(source: MarketPriceSourceId) = buildUnifiedItemSheetData(
            itemId = 95001,
            uiState = gearState(hero(listOf(wornChest)), marketItems = mapOf(95001 to quote(95001).copy(sourceId = source)))
                .copy(marketSourceId = source),
            nowMs = nowMs
        ).marketQuote?.historyCoverage
        assertEquals("Umbral records every verified buyout", PriceHistoryCoverage.TRACKED, coverage(MarketPriceSourceId.UMBRAL))
        assertEquals(PriceHistoryCoverage.UNTRACKED, coverage(MarketPriceSourceId.AHLEDGER))
    }
}
