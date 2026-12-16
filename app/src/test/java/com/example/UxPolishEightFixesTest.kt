package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.SyncSourceOutcome
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.OpportunityReadiness
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.StatCapStatus
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.BankImport
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.MaterialDecision
import com.example.ui.screens.MaterialVerdict
import com.example.ui.screens.SimScreen
import com.example.ui.screens.craftDecisionVerdict
import com.example.ui.screens.formatBankUpdatedLabel
import com.example.ui.screens.gearOfferVerdictLabel
import com.example.ui.screens.materialDecisionSummary
import com.example.ui.screens.resolveCampfireHeroAlignment
import com.example.ui.screens.simCapSummaryTitle
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.max
import kotlin.math.min

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class UxPolishEightFixesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun contrastRatio(a: androidx.compose.ui.graphics.Color, b: androidx.compose.ui.graphics.Color): Double {
        val l1 = a.luminance().toDouble()
        val l2 = b.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun testHero(
        id: String = "char_shaman",
        name: String = "Drug Freeyth",
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Restoration",
        level: Int = 52
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 54,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun sampleCraftOpp(
        finishedItemId: Int = 13444,
        name: String = "Major Mana Potion",
        marginCopper: Long? = 20_000L,
        finishedUnitBuyoutCopper: Long? = 60_000L,
        fullMaterialCostCopper: Long? = 37_000L,
        outputPerBatch: Int? = 1,
        isStale: Boolean = false,
        thinSupplyWarning: String? = null,
        markedGain: Long? = marginCopper
    ) = CraftGoldOpportunity(
        spec = GoldCraftSpec(
            finishedItemId = finishedItemId,
            name = name,
            profession = "Alchemy",
            requiredSkill = 295,
            reagents = listOf(13463 to 2, 13465 to 1),
            confirmedOutputQuantity = outputPerBatch
        ),
        readiness = OpportunityReadiness.READY_NOW,
        readinessReason = "Alchemy 300/300",
        crossProfessionNote = null,
        demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "Active listings"),
        outputPerBatch = outputPerBatch,
        finishedUnitBuyoutCopper = finishedUnitBuyoutCopper,
        grossProceedsCopper = finishedUnitBuyoutCopper,
        ahFeeCopper = finishedUnitBuyoutCopper?.let { it / 20L },
        estimatedNetProceedsCopper = finishedUnitBuyoutCopper?.let { (it * 19L) / 20L },
        fullMaterialCostCopper = fullMaterialCostCopper,
        cashOutlayNowCopper = fullMaterialCostCopper,
        estimatedEconomicMarginCopper = marginCopper,
        priceBasisLabel = "Current AH buyout",
        pricingStatusNote = null,
        reagents = listOf(
            CraftReagentBreakdown(
                itemId = 13463,
                itemName = "Dreamfoil",
                requiredQty = 2,
                ownedQty = 2,
                toBuyQty = 0,
                unitBuyoutCopper = 12_000L,
                fullOpportunityCostCopper = 24_000L,
                cashOutlayCopper = 0L
            )
        ),
        sourceLabel = "Saddlebag",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        observedAtEpochMs = 1_796_560_000_000L,
        isStale = isStale,
        listingCount = 18,
        calculationSummary = "Net after 5% AH fee minus full reagent cost.",
        markedGain = markedGain,
        isRecipeConfirmedKnown = true,
        thinSupplyWarning = thinSupplyWarning
    )

    @Before
    fun clearPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("maru_campfire_ui_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // -------------------------------------------------------------------------
    // Fix 1: Selected tab obvious in dark, light, and grayscale + single TalkBack label
    // -------------------------------------------------------------------------

    @Test
    fun fix1_selectedTab_isDistinctInDarkLightAndGrayscale_andAvoidsDuplicateTalkBackLabels() {
        val darkPalette = maruNavSelectionPalette(isDarkSurface = true)
        val lightPalette = maruNavSelectionPalette(isDarkSurface = false)

        assertTrue(
            "Dark nav indicator/icon luminance contrast must be >= 7.0",
            contrastRatio(darkPalette.indicatorColor, darkPalette.selectedIconColor) >= 7.0
        )
        assertTrue(
            "Light nav indicator/icon luminance contrast must be >= 7.0",
            contrastRatio(lightPalette.indicatorColor, lightPalette.selectedIconColor) >= 7.0
        )

        var activeDark by mutableStateOf(true)
        var selectedTab by mutableStateOf(MaruTab.MAKE_GOLD)

        composeRule.setContent {
            MaruTheme(darkTheme = activeDark, activeClass = WowClass.SHAMAN, useClassColor = true) {
                MaruBottomBar(selectedTab = selectedTab, onSelectTab = { selectedTab = it })
            }
        }

        val visibleTabs = listOf(MaruTab.CAMPFIRE, MaruTab.MAKE_GOLD, MaruTab.SIM, MaruTab.GUILD)
        visibleTabs.forEach { tab ->
            composeRule.onNodeWithTag("nav_tab_${tab.route}").assertIsDisplayed()
            composeRule.onNodeWithText(tab.label, useUnmergedTree = true).assertIsDisplayed()
        }
        composeRule.onNodeWithTag("nav_tab_make_gold").assertIsSelected()

        val goldSemantics = composeRule.onNodeWithTag("nav_tab_make_gold").fetchSemanticsNode()
        val texts = goldSemantics.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
        val descriptions = goldSemantics.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        assertEquals(listOf("Gold"), texts)
        assertTrue(
            "Nav item must not duplicate tab label in ContentDescription: $descriptions",
            descriptions.none { it.equals("Gold", ignoreCase = true) }
        )

        activeDark = false
        composeRule.onNodeWithTag("nav_tab_sim").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.SIM, selectedTab)
        composeRule.onNodeWithTag("nav_tab_sim").assertIsSelected()
    }

    @Test
    fun fix1_sideRail_matchesBottomBarSelectionTreatmentAndLabels() {
        var selectedTab by mutableStateOf(MaruTab.GUILD)
        composeRule.setContent {
            MaruTheme(darkTheme = false, activeClass = WowClass.PRIEST, useClassColor = true) {
                MaruSideRail(selectedTab = selectedTab, onSelectTab = { selectedTab = it })
            }
        }

        val visibleTabs = listOf(MaruTab.CAMPFIRE, MaruTab.MAKE_GOLD, MaruTab.SIM, MaruTab.GUILD)
        visibleTabs.forEach { tab ->
            composeRule.onNodeWithTag("rail_tab_${tab.route}").assertIsDisplayed()
            composeRule.onNodeWithText(tab.label, useUnmergedTree = true).assertIsDisplayed()
        }
        composeRule.onNodeWithTag("rail_tab_guild").assertIsSelected()
    }

    // -------------------------------------------------------------------------
    // Fix 2 & Fix 3: Labeled Saved snapshots + First/repeat bank import & multi-page scan
    // -------------------------------------------------------------------------

    @Test
    fun fix2_goldSavedSnapshots_labeledChipAtStandardWidth_andOverflowAtNarrowWidth() {
        val hero = testHero()
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.CRAFT))
        var narrow by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                Box(modifier = if (narrow) Modifier.width(320.dp) else Modifier) {
                    MakeGoldScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            makeGoldFilter = filterState
                        ),
                        onUpdateFilter = { reducer -> filterState = reducer(filterState) },
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {}
                    )
                }
            }
        }

        // Consolidated 4-tab bar: My materials, Crafting, Market, Watch (no Farm/Saved/More overflow)
        composeRule.onNodeWithTag("make_gold_segment_professions").assertExists()
        composeRule.onNodeWithTag("make_gold_segment_craft").assertExists()
        composeRule.onNodeWithTag("make_gold_segment_market").assertExists()
        composeRule.onNodeWithTag("make_gold_segment_watch")
            .assertExists()
            .assertTextContains("Watch")
            .performClick()
        composeRule.waitForIdle()
        assertEquals(MakeGoldSegment.WATCH, filterState.segment)
        composeRule.onNodeWithTag("watch_tab_heading")
            .assertIsDisplayed()
            .assertTextEquals("Watch")
        composeRule.onNodeWithTag("make_gold_segment_farm").assertDoesNotExist()
        composeRule.onNodeWithTag("make_gold_segment_pinned").assertDoesNotExist()
        composeRule.onNodeWithTag("make_gold_segment_overflow").assertDoesNotExist()

        filterState = MakeGoldFilterState(segment = MakeGoldSegment.CRAFT)
        narrow = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_segment_watch").assertExists()
        composeRule.onNodeWithTag("make_gold_segment_overflow").assertDoesNotExist()
    }

    @Test
    fun fix3_bankImport_firstVisitFull_andMultiPageScanNextPageProminent() {
        val nowMs = 1_800_000_000_000L
        assertEquals("Bank updated 2 days ago", formatBankUpdatedLabel(nowMs - 2L * 86_400_000L, nowMs))
        assertEquals("Bank updated just now", formatBankUpdatedLabel(nowMs - 15_000L, nowMs))

        val hero = testHero()
        val page1 = "MB2|EU|Drug Freeyth|Horde|1/2|2S.1"
        var pendingScanCallback: ((String?) -> Unit)? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                BankImport(
                    character = hero,
                    marked = emptySet(),
                    reagentIdsOverride = setOf(100, 101),
                    qrScannerOverride = { cb -> pendingScanCallback = cb },
                    nowMs = nowMs,
                    onAdd = {}
                )
            }
        }

        composeRule.onNodeWithTag("bank_import_full_card").assertIsDisplayed()
        composeRule.onNodeWithText("Export bags & bank with /marubank").assertIsDisplayed()
        composeRule.onNodeWithTag("bank_import_open_button").assertTextContains("Import bank")

        composeRule.onNodeWithTag("bank_import_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { pendingScanCallback?.invoke(page1) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_dialog_progress")
            .assertIsDisplayed()
            .assertTextContains("1 of 2 pages scanned", substring = true)
        composeRule.onNodeWithTag("bank_import_scan_qr_button")
            .assertIsDisplayed()
            .assertTextContains("Scan next page")
    }

    @Test
    fun fix3_bankImport_repeatVisitShowsCompactUpdatedRow() {
        val nowMs = 1_800_000_000_000L
        val hero = testHero()
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE)
            .edit()
            .putLong(hero.id, nowMs - 2L * 86_400_000L)
            .commit()

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                BankImport(
                    character = hero,
                    marked = setOf(13463),
                    nowMs = nowMs,
                    onAdd = {}
                )
            }
        }

        composeRule.onNodeWithTag("bank_import_compact_card").assertIsDisplayed()
        composeRule.onNodeWithTag("bank_import_last_imported")
            .assertIsDisplayed()
            .assertTextEquals("Bank updated 2 days ago")
        composeRule.onNodeWithTag("bank_import_open_button")
            .assertIsDisplayed()
            .assertTextEquals("Import")
    }

    // -------------------------------------------------------------------------
    // Fix 4 & Fix 7: Decision-first Gold & Gear rows + Plain sentence-case headings
    // -------------------------------------------------------------------------

    @Test
    fun fix4_goldVerdicts_andGearPositiveVsNonPositiveCompareRows() {
        val profitOpp = sampleCraftOpp(marginCopper = 20_000L, outputPerBatch = 1)
        assertEquals("Craft for 2g more per batch", craftDecisionVerdict(profitOpp))

        val sellOpp = sampleCraftOpp(marginCopper = -15_000L)
        assertEquals("Sell the materials (1g 50s more)", craftDecisionVerdict(sellOpp))

        val missingOutputOpp = sampleCraftOpp(marginCopper = null, finishedUnitBuyoutCopper = null)
        assertEquals("Missing output price", craftDecisionVerdict(missingOutputOpp))

        val matKeep = MaterialDecision(
            id = 13463,
            name = "Dreamfoil",
            recipes = listOf(profitOpp),
            best = profitOpp,
            verdict = MaterialVerdict.KEEP,
            unpriced = emptyList()
        )
        assertEquals("Craft Major Mana Potion for 2g more", materialDecisionSummary(matKeep))

        val matSell = MaterialDecision(
            id = 13463,
            name = "Dreamfoil",
            recipes = listOf(sellOpp),
            best = sellOpp,
            verdict = MaterialVerdict.SELL,
            unpriced = emptyList()
        )
        assertTrue(materialDecisionSummary(matSell).startsWith("Sell the materials"))

        val caps = listOf(
            StatCapStatus("Spell Hit", 6.0, 16.0, "10% below cap", isUnderCap = true, isOverCap = false),
            StatCapStatus("Spell Crit", 12.0, 100.0, "12%", isUnderCap = false, isOverCap = false)
        )
        assertEquals("Spell hit and crit caps", simCapSummaryTitle(caps))
        assertEquals("Upgrade", gearOfferVerdictLabel(isVerified = true, displayedDelta = 5.2, hasScore = true))
        assertEquals("Compare", gearOfferVerdictLabel(isVerified = true, displayedDelta = 0.0, hasScore = true))
        assertEquals("Compare", gearOfferVerdictLabel(isVerified = true, displayedDelta = -2.4, hasScore = true))
        assertEquals("Compare", gearOfferVerdictLabel(isVerified = false, displayedDelta = 8.0, hasScore = true))
        assertEquals("Compare", gearOfferVerdictLabel(isVerified = true, displayedDelta = 8.0, hasScore = false))

        val hero = testHero(level = 60).copy(
            equippedItems = listOf(
                EquippedSlotItem(GearSlot.TRINKET1, 12930, "Briarwood Reed", 60, ItemRarity.RARE)
            )
        )
        val simResult = SimEngine.simulate(hero, SimConfig(), emptyMap())

        val positiveOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 19950,
                name = "Zandalarian Hero Charm",
                slot = GearSlot.TRINKET1,
                itemLevel = 68,
                requiredLevel = 60,
                rarity = ItemRarity.EPIC,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "BoE",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats(healingPower = 65.0)
            ),
            currentItemName = "Briarwood Reed",
            metricDelta = 12.0,
            pctGain = 8.5,
            metricUnit = "HPS",
            longevityLabel = "Endgame",
            ahPriceCopper = 450_000L,
            copperPerDps = 37_500L
        )
        val negativeCompareOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 18470,
                name = "Royal Seal of Eldre'Thalas",
                slot = GearSlot.TRINKET1,
                itemLevel = 62,
                requiredLevel = 60,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "BoE",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats(healingPower = 20.0)
            ),
            currentItemName = "Briarwood Reed",
            metricDelta = -1.5,
            pctGain = -1.2,
            metricUnit = "HPS",
            longevityLabel = "Pre-Raid",
            ahPriceCopper = 120_000L,
            copperPerDps = null
        )
        val unverifiedOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 21625,
                name = "Scarab Brooch",
                slot = GearSlot.TRINKET1,
                itemLevel = 76,
                requiredLevel = 60,
                rarity = ItemRarity.EPIC,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "BoE",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                stats = CharacterStats()
            ),
            currentItemName = "Briarwood Reed",
            metricDelta = 0.0,
            pctGain = 0.0,
            metricUnit = "HPS",
            longevityLabel = "Unscored",
            ahPriceCopper = null,
            copperPerDps = null
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SimScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        simResult = simResult,
                        ahUpgradeScan = UpgradeScanResult(
                            observed = 1_796_560_000_000L,
                            scored = 2,
                            positive = 1,
                            skipReasons = emptyMap(),
                            offers = listOf(positiveOffer),
                            refreshFailed = false,
                            allRankedOffers = listOf(positiveOffer, negativeCompareOffer),
                            unverifiedOffers = listOf(unverifiedOffer)
                        )
                    ),
                    onOpenArmory = {},
                    onScanAhUpgrades = {}
                )
            }
        }

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_19950"))
        composeRule.onNode(
            androidx.compose.ui.test.hasText("Upgrade") and
                androidx.compose.ui.test.hasAnyAncestor(hasTestTag("gear_offer_verdict_19950")),
            useUnmergedTree = true
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("ah_upgrade_scan_age"))
        composeRule.onNodeWithTag("ah_upgrade_scan_age").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ah_upgrade_toggle_non_upgrades").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_compare_card_18470"))
        composeRule.onNode(
            androidx.compose.ui.test.hasText("Compare") and
                androidx.compose.ui.test.hasAnyAncestor(hasTestTag("gear_offer_verdict_18470")),
            useUnmergedTree = true
        ).assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithText("How gear is scored").assertIsDisplayed()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_compare_card_18470"))
        composeRule.onNodeWithTag("gear_compare_card_18470").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(
            androidx.compose.ui.test.hasText("Royal Seal of Eldre'Thalas"),
            useUnmergedTree = true
        ).assertCountEquals(2)
    }

    // -------------------------------------------------------------------------
    // Fix 5 & Fix 8: Quiet vs Confirmed Campfire + Steady Priest/Shaman Framing + Tap Hint
    // -------------------------------------------------------------------------

    @Test
    fun fix5_and_fix8_campfireQuietAndConfirmed_priestAndShamanNarrowFramingAndDismissibleHint() {
        val nowMs = 1_800_000_000_000L
        val priest = testHero(id = "char_priest", name = "Sable Dawn", wowClass = WowClass.PRIEST, spec = "Holy", level = 44)
        val shamanBefore = testHero(id = "char_shaman", name = "Drug Freeyth", wowClass = WowClass.SHAMAN, spec = "Restoration", level = 51)
        val shamanAfter = shamanBefore.copy(level = 52)

        val shamanAlign = resolveCampfireHeroAlignment(WowClass.SHAMAN, matchClassLook = true) as BiasAlignment
        val priestAlign = resolveCampfireHeroAlignment(WowClass.PRIEST, matchClassLook = true) as BiasAlignment
        assertEquals(0.24f, shamanAlign.horizontalBias, 0.001f)
        assertEquals(0.04f, priestAlign.horizontalBias, 0.001f)

        var activeHero by mutableStateOf(priest)
        var reducedMotion by mutableStateOf(false)
        var sessionSummary by mutableStateOf(
            CampfireSync(
                gear = priest,
                checked = nowMs - 60_000L,
                armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                hasNewResult = false
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(activeHero.wowClass, true)) {
                    Box(modifier = Modifier.width(320.dp)) {
                        val heroKey = com.example.data.CampfireMemory.key(activeHero)
                        val shamanMemory = com.example.data.CampfireMemory(
                            latest = shamanAfter,
                            previous = shamanBefore,
                            observed = nowMs - 30_000L
                        )
                        CampfireScreen(
                            uiState = MaruUiState(
                                activeCharacter = activeHero,
                                characters = listOf(priest, shamanAfter),
                                sessionSummary = sessionSummary,
                                characterHearthBaselines = mapOf(
                                    heroKey to CharacterHearthBaseline(
                                        characterKey = heroKey,
                                        characterId = activeHero.id,
                                        firstSeenEpochMs = nowMs - 86_400_000L,
                                        firstSeenLevel = if (activeHero.id == shamanAfter.id) 51 else activeHero.level,
                                        lastObservedLevel = activeHero.level
                                    )
                                ),
                                campfireMemory = if (activeHero.id == shamanAfter.id) shamanMemory else null,
                                campfireMemoriesByKey = if (activeHero.id == shamanAfter.id) mapOf(heroKey to shamanMemory) else emptyMap()
                            ),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = reducedMotion,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }

        // Quiet Priest visit at narrow 320dp: dismissible tap hint shown, Hearth snapshot sentence case
        composeRule.onNodeWithTag("campfire_maru_tap_hint").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_maru_tap_hint_dismiss").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("campfire_maru_tap_hint").assertCountEquals(0)

        composeRule.onNode(androidx.compose.ui.test.hasScrollAction())
            .performScrollToNode(hasTestTag("campfire_hearth_snapshot"))
        composeRule.onNodeWithText("Hearth snapshot").assertIsDisplayed()

        // Switch to Shaman with reducedMotion = true and a confirmed level-up update
        activeHero = shamanAfter
        reducedMotion = true
        sessionSummary = CampfireSync(
            gear = shamanAfter,
            previousGear = shamanBefore,
            checked = nowMs - 30_000L,
            gearObserved = nowMs - 30_000L,
            armoryOutcome = SyncSourceOutcome.SUCCEEDED_CHANGED,
            hasNewResult = true,
            destinationKind = CampfireDestinationKind.VIEW_GEAR,
            lines = listOf("Reached level 52 (up from 51)."),
            reactionLine = "Level 52 looks good on you!"
        )
        composeRule.waitForIdle()

        composeRule.onNode(androidx.compose.ui.test.hasScrollAction())
            .performScrollToNode(hasTestTag("campfire_hearth_snapshot"))
        composeRule.onNodeWithTag("campfire_snapshot_evidence_link", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("View confirmed progress evidence")
    }

    // -------------------------------------------------------------------------
    // Fix 6 & Fix 7: Guild partial roster, both labeled refresh actions, offline cache, 1.5x font scale
    // -------------------------------------------------------------------------

    @Test
    fun fix6_and_fix7_guildPartialRoster_labeledActions_coverage_offlineCache_andLargeFontScale() {
        val nowMs = 1_800_000_000_000L
        val drug = testHero(id = "char_drug", name = "Drug Freeyth", wowClass = WowClass.SHAMAN, level = 52)
        val elorah = GuildRosterMemberSnapshot(
            characterSlug = "elorah-dahna",
            name = "Elorah Dahna",
            level = 0,
            wowClass = WowClass.WARRIOR,
            rankName = null,
            armoryUrl = null
        )
        val drugMember = GuildRosterMemberSnapshot(
            characterSlug = "drug-freeyth",
            name = "Drug Freeyth",
            level = 52,
            wowClass = WowClass.SHAMAN,
            rankName = "Officer",
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/drug-freeyth"
        )
        val guildUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/guild/people-centered-violence"
        val guild = FollowedGuildRecord(
            guildKey = "eu|people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = guildUrl,
            followedAtEpochMs = nowMs - 86_400_000L,
            lastCheckedAtEpochMs = nowMs - 10 * 60_000L,
            syncCount = 2,
            latest = GuildSnapshot(
                guildKey = "eu|people-centered-violence",
                slug = "people-centered-violence",
                name = "People Centered Violence",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                memberCount = 4,
                members = listOf(drugMember, elorah),
                observedAtEpochMs = nowMs - 10 * 60_000L,
                guildUrl = guildUrl,
                isComplete = false,
                checkedMemberCount = 2
            )
        )
        var inspectedSlug: String? = null
        var offline by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.5f)
            ) {
                MaruTheme(darkTheme = false, activeClass = WowClass.SHAMAN, useClassColor = false) {
                    GuildScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            followedGuilds = listOf(guild),
                            selectedManualGuildKey = guild.guildKey
                        ),
                        searchQuery = "",
                        onSearchQueryChange = {},
                        nearLevelOnly = false,
                        onNearLevelOnlyChange = {},
                        onBack = {},
                        onFollowGuild = { _, _, _ -> },
                        onSyncGuild = {},
                        onSelectManualGuild = {},
                        onInspectGuildmate = { member, _, _ -> inspectedSlug = member.normalizedSlug },
                        onOpenArmory = {},
                        isOfflineOverride = offline,
                        nowMs = nowMs
                    )
                }
            }
        }

        composeRule.onNodeWithTag("guild_header_refresh_btn")
            .assertIsDisplayed()
            .assertTextContains("Sync guild")

        composeRule.onNodeWithTag("guild_screen_list").performScrollToNode(hasTestTag("guild_roster_header"))
        composeRule.onNodeWithTag("guild_roster_header").assertTextEquals("Roster and roles")
        composeRule.onNodeWithTag("guild_refresh_details_btn").assertTextContains("Refresh specs & professions")
        composeRule.onNodeWithTag("guild_profile_coverage")
            .assertTextContains("profiles checked", substring = true)

        offline = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToNode(hasTestTag("guild_roster_member_elorah-dahna"))
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna")
            .assertIsDisplayed()
            .performClick()
        assertEquals("elorah-dahna", inspectedSlug)
    }
}
