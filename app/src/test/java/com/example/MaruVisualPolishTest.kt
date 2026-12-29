package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.GearSlotHistoryEntry
import com.example.data.GearSlotHistorySectionData
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DealScore
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldCraftSpec
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.MarketRadarPreferences
import com.example.domain.OpportunityReadiness
import com.example.domain.PriceHistoryCoverage
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.CampfireMaruMood
import com.example.ui.components.HearthChronicleSemantics
import com.example.ui.components.HearthSceneProp
import com.example.ui.components.ItemPriceHistorySection
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MarketRadarCard
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.MaruSyncButtonPhase
import com.example.ui.components.MaruSyncButtonSemantics
import com.example.ui.components.deriveCampfireMaruMood
import com.example.ui.components.deriveGuildFreshnessIntensity
import com.example.ui.components.hasActiveDealOrSpike
import com.example.ui.components.isCraftRecipeMaterialsReady
import com.example.ui.components.isGearSlotRecentlyUpdated
import com.example.ui.components.isLateNightHour
import com.example.ui.components.resolveHearthPropMemoryNote
import com.example.ui.components.resolveMaruSyncButtonPalette
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class MaruVisualPolishTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_760_000_000_000L
    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs

    private fun sampleHero(): ForeverCharacter = ForeverCharacter(
        id = "hero_drug",
        name = "Drug",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 42,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 7719,
                name = "Raging Berserker's Helm",
                rarity = ItemRarity.RARE,
                itemLevel = 42
            )
        )
    )

    private fun sampleCraftOpp(
        finishedItemId: Int = 13454,
        name: String = "Greater Arcane Elixir",
        ownedQty: Int = 0
    ): CraftGoldOpportunity = CraftGoldOpportunity(
        spec = GoldCraftSpec(
            finishedItemId = finishedItemId,
            name = name,
            profession = "Alchemy",
            requiredSkill = 285,
            reagents = listOf(13463 to 1)
        ),
        readiness = OpportunityReadiness.READY_NOW,
        readinessReason = "Alchemy skill meets requirement",
        crossProfessionNote = null,
        demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "Steady volume"),
        outputPerBatch = 1,
        finishedUnitBuyoutCopper = 45_000L,
        grossProceedsCopper = 45_000L,
        ahFeeCopper = 2_250L,
        estimatedNetProceedsCopper = 42_750L,
        fullMaterialCostCopper = 20_000L,
        cashOutlayNowCopper = if (ownedQty >= 1) 0L else 20_000L,
        estimatedEconomicMarginCopper = 22_750L,
        priceBasisLabel = "Lowest unit buyout",
        pricingStatusNote = null,
        reagents = listOf(
            CraftReagentBreakdown(
                itemId = 13463,
                itemName = "Dreamfoil",
                requiredQty = 1,
                ownedQty = ownedQty,
                toBuyQty = (1 - ownedQty).coerceAtLeast(0),
                unitBuyoutCopper = 20_000L,
                fullOpportunityCostCopper = 20_000L,
                cashOutlayCopper = if (ownedQty >= 1) 0L else 20_000L
            )
        ),
        sourceLabel = "AHledger",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        observedAtEpochMs = anchorMs,
        isStale = false,
        listingCount = 14,
        calculationSummary = "Net 4g 27s - Mat 2g",
        markedGain = 22_750L,
        isRecipeConfirmedKnown = true
    )

    // ---------- 1. Pure Motion & Derivation Helper Tests ----------

    @Test
    fun pureMotionDerivations_moodHourFreshnessCraftSlotAndMarketHelpers_behaveDeterministically() {
        val utc = TimeZone.getTimeZone("UTC")
        val lateNightCal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.NOVEMBER, 12, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val afternoonCal = Calendar.getInstance(utc).apply {
            set(2026, Calendar.NOVEMBER, 12, 14, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }

        assertTrue(isLateNightHour(lateNightCal.timeInMillis, utc))
        assertFalse(isLateNightHour(afternoonCal.timeInMillis, utc))

        assertEquals(
            CampfireMaruMood.HAPPY_PET,
            deriveCampfireMaruMood(
                nowMs = lateNightCal.timeInMillis,
                lastSyncMs = lateNightCal.timeInMillis - 10_000L,
                isQuietSleepMode = true,
                isPetting = true,
                timeZone = utc
            )
        )
        assertEquals(
            CampfireMaruMood.ALERT_POST_SYNC,
            deriveCampfireMaruMood(
                nowMs = afternoonCal.timeInMillis,
                lastSyncMs = afternoonCal.timeInMillis - 60_000L,
                isQuietSleepMode = false,
                isPetting = false,
                timeZone = utc
            )
        )
        assertEquals(
            CampfireMaruMood.SLEEPY_NIGHT,
            deriveCampfireMaruMood(
                nowMs = lateNightCal.timeInMillis,
                lastSyncMs = lateNightCal.timeInMillis - hourMs,
                isQuietSleepMode = true,
                isPetting = false,
                timeZone = utc
            )
        )
        assertEquals(
            CampfireMaruMood.CALM,
            deriveCampfireMaruMood(
                nowMs = afternoonCal.timeInMillis,
                lastSyncMs = afternoonCal.timeInMillis - hourMs,
                isQuietSleepMode = true,
                isPetting = false,
                timeZone = utc
            )
        )

        // Freshness intensity decays smoothly from 1.0f within 5m to 0f beyond 24h
        assertEquals(1.0f, deriveGuildFreshnessIntensity(anchorMs - 60_000L, anchorMs), 0.001f)
        val sixHourFreshness = deriveGuildFreshnessIntensity(anchorMs - 6L * hourMs, anchorMs)
        assertTrue(sixHourFreshness in 0.25f..0.35f)
        assertEquals(0f, deriveGuildFreshnessIntensity(anchorMs - 25L * hourMs, anchorMs), 0.001f)
        assertEquals(0f, deriveGuildFreshnessIntensity(null, anchorMs), 0.001f)

        // Craft readiness helper
        val oppMissing = sampleCraftOpp(ownedQty = 0)
        val profileReady = CharacterProfessionProfile(
            characterId = "hero_drug",
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(13463 to 2)
        )
        val profileShort = profileReady.copy(ownedMaterials = emptyMap())
        assertTrue(isCraftRecipeMaterialsReady(oppMissing, profileReady))
        assertFalse(isCraftRecipeMaterialsReady(oppMissing, profileShort))

        // Gear slot recency helper
        val item = sampleHero().equippedItems.first()
        val recentHistory = GearSlotHistorySectionData(
            characterKey = "hero_drug",
            characterId = "hero_drug",
            characterName = "Drug",
            slot = GearSlot.HEAD,
            slotGroupLabel = "Head",
            entries = listOf(
                GearSlotHistoryEntry(
                    id = "hist_1",
                    characterKey = "hero_drug",
                    characterId = "hero_drug",
                    characterName = "Drug",
                    wowClass = WowClass.SHAMAN,
                    slot = GearSlot.HEAD,
                    outgoingItem = null,
                    incomingItem = item,
                    outgoingName = null,
                    incomingName = item.name,
                    observedAtEpochMs = anchorMs - 2L * hourMs
                )
            )
        )
        assertTrue(isGearSlotRecentlyUpdated(recentHistory, anchorMs))
        assertFalse(isGearSlotRecentlyUpdated(recentHistory, anchorMs + 30L * hourMs))

        // Active deal or spike market helper
        val dealMarket = MarketItemSnapshot(
            itemId = 13454,
            name = "Greater Arcane Elixir",
            category = "Alchemy",
            rarity = ItemRarity.COMMON,
            minBuyoutCopper = 32_000L,
            marketAvg7dCopper = 45_000L,
            quantity = 10,
            volatilityPct = 12.0,
            pctVsAvg = -28.9,
            dealScore = DealScore.GREAT_DEAL,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedAtEpochMs = anchorMs,
            sourceLabel = "AHledger"
        )
        assertTrue(hasActiveDealOrSpike(dealMarket))
        assertFalse(hasActiveDealOrSpike(dealMarket.copy(isStale = true)))
        assertFalse(
            hasActiveDealOrSpike(
                dealMarket.copy(dealScore = DealScore.FAIR, pctVsAvg = 2.0)
            )
        )

        // Hearth prop memory note resolver uses keepsakes + CampfireMemory
        val keepsake = HearthKeepsakeRecord(
            id = "ks_alc",
            kind = HearthKeepsakeKind.PROF_ALCHEMY_300,
            title = "Master Alchemist Vial",
            story = "Brewed in Scholomance.",
            characterId = "hero_drug",
            characterName = "Drug",
            earnedAtEpochMs = anchorMs - dayMs
        )
        val vialNote = resolveHearthPropMemoryNote(
            prop = HearthSceneProp.ALCHEMY_VIAL,
            hero = sampleHero(),
            keepsakes = listOf(keepsake)
        )
        assertEquals("Master Alchemist Vial", vialNote.title)
        assertEquals("Brewed in Scholomance.", vialNote.body)
    }

    // ---------- 2. Campfire Diorama, Prop Hotspots, Long-Press Petting & Reduced Motion ----------

    @Test
    fun campfire_quietPropHotspot_opensMemoryNoteWithoutArrivalBanner_andRespectsReducedMotion() {
        val drug = sampleHero()
        val drugKey = CampfireMemory.key(drug)
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(
                    characterKey = drugKey,
                    characterId = drug.id,
                    firstSeenEpochMs = anchorMs - 2L * dayMs,
                    firstSeenLevel = drug.level,
                    lastObservedLevel = drug.level
                )
            ),
            campfireMemory = CampfireMemory(drug, null, anchorMs - 2L * hourMs, null),
            lastAppOpenEpochMs = anchorMs - hourMs,
            previousSessionOpenEpochMs = anchorMs - hourMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Quiet Sleep active + reduced motion frozen state + no arrival banner clutter
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_ambient_effects_frozen", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_arrival_greeting", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_maru_reaction", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_prop_memory_note", useUnmergedTree = true).assertCountEquals(0)

        // There is no mug in the painting, so there is nothing to tap where it used to be
        composeRule.onAllNodesWithTag("campfire_prop_hotspot_mug", useUnmergedTree = true).assertCountEquals(0)

        // Tap Fireplace prop -> shows the Tavern Hearth note below artwork
        composeRule.onNodeWithTag("campfire_prop_hotspot_fire", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_prop_memory_note", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_prop_memory_title", useUnmergedTree = true)
            .assertTextEquals("Tavern Hearth")
    }

    @Test
    fun campfire_longPressPetting_triggersPetSparkEffectWhenMotionEnabled() {
        val drug = sampleHero()
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            campfireMemory = CampfireMemory(drug, null, anchorMs - 2L * hourMs, null)
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                        CampfireScreen(
                            uiState = state,
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = anchorMs
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeBy(100)

            composeRule.onNodeWithTag("campfire_ambient_effects_active", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_tap_target").performTouchInput { longClick() }
            composeRule.mainClock.advanceTimeBy(120)

            composeRule.onNodeWithTag("campfire_pet_spark_effect", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun campfire_syncAllTap_triggersFireplaceEmberBurstAndMaruPeekWhenMotionEnabled() {
        val drug = sampleHero()
        val drugKey = CampfireMemory.key(drug)
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(
                    characterKey = drugKey,
                    characterId = drug.id,
                    firstSeenEpochMs = anchorMs - 2L * dayMs,
                    firstSeenLevel = drug.level,
                    lastObservedLevel = drug.level
                )
            ),
            campfireMemory = CampfireMemory(drug, null, anchorMs - 2L * hourMs, null),
            lastAppOpenEpochMs = anchorMs - hourMs,
            previousSessionOpenEpochMs = anchorMs - hourMs
        )
        var syncInvoked = false

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                        CampfireScreen(
                            uiState = state,
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            onSync = { syncInvoked = true },
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = anchorMs
                        )
                    }
                }
            }
            composeRule.mainClock.advanceTimeBy(100)

            composeRule.onAllNodesWithTag("campfire_sync_ember_burst", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
            composeRule.mainClock.advanceTimeBy(160)

            assertTrue(syncInvoked)
            composeRule.onNodeWithTag("campfire_sync_ember_burst", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertCountEquals(0)

            // Tapping Maru directly should display the sleepy z Z overlay
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(160)
            composeRule.onNodeWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun marketRadarCard_collapsesToCompactHeaderAndReExpandsOnToggle() {
        val alert = MarketAlert(
            itemId = 13468,
            itemName = "Black Lotus",
            kind = MarketAlertKind.SNIPE,
            currentBuyoutCopper = 420_000L,
            baselineCopper = 520_000L,
            ratioVsBaseline = 420_000.0 / 520_000.0,
            deltaCopper = -100_000L,
            sampleCount = 8,
            isPinned = false
        )
        val summary = MarketAlertSummary(
            sensitivity = MarketAlertSensitivity.BALANCED,
            alerts = listOf(alert),
            snipeCount = 1,
            spikeCount = 0,
            snoozedCount = 0
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MarketRadarCard(
                    summary = summary,
                    preferences = MarketRadarPreferences(),
                    onInspectItem = {},
                    onSelectSensitivity = {},
                    onTogglePin = {},
                    onSnoozeItem = {},
                    onClearSnoozes = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Expanded by default
        composeRule.onNodeWithTag("market_radar_expanded_body", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("radar_alert_row_13468", useUnmergedTree = true).assertIsDisplayed()

        // Tap header -> collapses cleanly while keeping title & count visible
        composeRule.onNodeWithTag("market_radar_toggle_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_radar_count_label", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("market_radar_expanded_body", useUnmergedTree = true).assertCountEquals(0)

        // Tap header again -> re-expands
        composeRule.onNodeWithTag("market_radar_toggle_header").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_radar_expanded_body", useUnmergedTree = true).assertIsDisplayed()
    }

    // ---------- 3. MakeGold Craft-Ready Cue & Sparkline Deal Pulse ----------

    @Test
    fun makeGold_craftReadyCue_showsOnlyWhenReagentsOwned_andSparklinePulsesOnDeal() {
        val drug = sampleHero()
        val oppMissing = sampleCraftOpp(finishedItemId = 13454, name = "Greater Arcane Elixir", ownedQty = 0)
        val oppReady = sampleCraftOpp(finishedItemId = 13455, name = "Greater Stoneshield Potion", ownedQty = 1)

        val profile = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 290)),
            ownedMaterials = mapOf(13463 to 1)
        )
        // Profile has Dreamfoil (13463 x1): both oppReady (ownedQty=1) and oppMissing have ownedMaterials covering reagent?
        // Test exact discrimination by making oppMissing require itemId 99999 that is NOT in ownedMaterials:
        val oppUnowned = oppMissing.copy(
            reagents = listOf(
                CraftReagentBreakdown(
                    itemId = 13468,
                    itemName = "Black Lotus",
                    requiredQty = 1,
                    ownedQty = 0,
                    toBuyQty = 1,
                    unitBuyoutCopper = 90_000L,
                    fullOpportunityCostCopper = 90_000L,
                    cashOutlayCopper = 90_000L
                )
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    MakeGoldScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.CRAFT),
                            craftGoldOpportunities = listOf(oppReady, oppUnowned),
                            activeProfessionProfile = profile,
                            marketLastSyncedMs = anchorMs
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
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("craft_card_13455"))
        composeRule.onNodeWithTag("craft_ready_cue_13455", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Mats ready")

        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("craft_card_13454"))
        composeRule.onAllNodesWithTag("craft_ready_cue_13454", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun sparkline_withActiveDeal_usesPulsingCanvasTag() {
        val history = ItemPriceHistoryRecord(
            marketKey = "eu|normal|horde",
            marketLabel = "EU Normal · Horde",
            itemId = 13454,
            latestQuote = MarketLatestQuoteRecord(
                marketKey = "eu|normal|horde",
                marketLabel = "EU Normal · Horde",
                itemId = 13454,
                observedAtEpochMs = anchorMs,
                snapshotKey = "snap_2",
                unitPriceCopper = 32_000L
            ),
            observations = listOf(
                HistoricalPricePoint(anchorMs - 2L * dayMs, "snap_1", 45_000L, 12),
                HistoricalPricePoint(anchorMs, "snap_2", 32_000L, 18)
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                ItemPriceHistorySection(
                    history = history,
                    referenceNowMs = anchorMs,
                    coverage = PriceHistoryCoverage.TRACKED,
                    hasActiveDealOrSpike = true
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_canvas_pulsing", useUnmergedTree = true).assertIsDisplayed()
    }

    // ---------- 4. Guild Lantern Freshness Glow & Ink-Stamp Badge ----------

    @Test
    fun guild_freshLanternGlowAndInkStamp_preserveLevelUpContract_andHideWhenStale() {
        val drug = sampleHero()
        val guildSlug = "dahna-and-friends"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val guildProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "Dahna And Friends"
        )
        val nowMs = anchorMs + 60_000L
        val snap1 = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "Dahna And Friends",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 42, WowClass.SHAMAN, 1, "Member", lastSeenEpochMs = anchorMs),
                GuildRosterMemberSnapshot("elorah-dahna", "Elorah Dahna", 20, WowClass.DRUID, 1, "Member", lastSeenEpochMs = anchorMs)
            ),
            observedAtEpochMs = anchorMs - hourMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val snap2 = snap1.copy(
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 42, WowClass.SHAMAN, 1, "Member", lastSeenEpochMs = anchorMs),
                GuildRosterMemberSnapshot("elorah-dahna", "Elorah Dahna", 21, WowClass.DRUID, 1, "Member", lastSeenEpochMs = anchorMs)
            ),
            observedAtEpochMs = anchorMs
        )
        val freshGuild: FollowedGuildRecord = GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2)
            .copy(lastCheckedAtEpochMs = anchorMs)

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = drug,
                        characters = listOf(drug),
                        savedArmoryProfile = guildProfile,
                        followedGuilds = listOf(freshGuild)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        // Golden lantern freshness hue removed from header icon & roster avatars; keep level-up ink-stamp & freshness text
        composeRule.onAllNodesWithTag("guild_header_lantern_glow", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("guild_latest_level_up").assertTextEquals("Elorah Dahna · 20 → 21")
        composeRule.onNodeWithTag("guild_latest_level_up_ink_stamp", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToNode(hasTestTag("guild_roster_member_elorah-dahna"))
        composeRule.onAllNodesWithTag("guild_member_lantern_elorah-dahna", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun guild_staleSyncBeyond24h_omitsHeaderLanternGlow() {
        val drug = sampleHero()
        val guildSlug = "dahna-and-friends"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val guildProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "Dahna And Friends"
        )
        val staleTimestamp = anchorMs - 26L * hourMs
        val staleSnap = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "Dahna And Friends",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 1,
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 42, WowClass.SHAMAN, 1, "Member", lastSeenEpochMs = staleTimestamp)
            ),
            observedAtEpochMs = staleTimestamp,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val staleGuild = GuildLedger.recordSync(null, staleSnap).copy(lastCheckedAtEpochMs = staleTimestamp)

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = drug,
                        characters = listOf(drug),
                        savedArmoryProfile = guildProfile,
                        followedGuilds = listOf(staleGuild)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = anchorMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("guild_header_lantern_glow", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_member_lantern_drug", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun campfire_syncButton_transitionsThroughGatherLatestScoutingRealmAndBriefUpToDateSettle() {
        val drug = sampleHero()
        val drugKey = CampfireMemory.key(drug)
        var syncingKey by mutableStateOf<String?>(null)
        var syncClicks = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            campfireMemory = CampfireMemory(drug, null, anchorMs - 2L * hourMs, null),
                            // "Up to Date" needs a sync result in which nothing failed.
                            sessionSummary = CampfireSync(gear = drug, checked = anchorMs),
                            syncKey = syncingKey
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onSync = { syncClicks += 1 },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Idle state: "Gather Latest", enabled, >= 48dp touch target, refresh icon
        composeRule.onNodeWithTag("campfire_header_sync_all")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertHeightIsAtLeast(48.dp)
            .assertTextContains("Gather Latest", substring = true)
        composeRule.onNodeWithTag("campfire_sync_icon_idle", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
        assertEquals(1, syncClicks)

        // 2. Syncing state: "Scouting Realm…", disabled, HearthScanProgressArc
        composeRule.runOnIdle { syncingKey = drugKey }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_header_sync_all")
            .assertIsNotEnabled()
            .assertTextContains("Scouting Realm…", substring = true)
        composeRule.onNodeWithTag("campfire_sync_icon_syncing", useUnmergedTree = true).assertIsDisplayed()

        // Freeze clock before ending sync so the 2.2s "Up to Date" confirmation stays observable
        composeRule.mainClock.autoAdvance = false
        try {
            // 3. Completion state: briefly shows "Up to Date" + check icon and re-enables button
            composeRule.runOnIdle {
                syncingKey = null
                Snapshot.sendApplyNotifications()
            }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_header_sync_all")
                .assertIsEnabled()
                .assertTextContains("Up to Date", substring = true)
            composeRule.onNodeWithTag("campfire_sync_icon_done", useUnmergedTree = true).assertIsDisplayed()

            // 4. After ~2.2s settle window, returns cleanly to "Gather Latest"
            composeRule.mainClock.advanceTimeBy(2_300L)
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_header_sync_all")
                .assertIsEnabled()
                .assertTextContains("Gather Latest", substring = true)
            composeRule.onNodeWithTag("campfire_sync_icon_idle", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun maruSyncButtonPalette_resolvesDistinctClassColorsAndStates() {
        for (darkTheme in listOf(true, false)) {
            val shaman = resolveMaruSyncButtonPalette(
                activeClass = WowClass.SHAMAN,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.IDLE,
                enabled = true
            )
            val hunter = resolveMaruSyncButtonPalette(
                activeClass = WowClass.HUNTER,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.IDLE,
                enabled = true
            )
            val priest = resolveMaruSyncButtonPalette(
                activeClass = WowClass.PRIEST,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.IDLE,
                enabled = true
            )
            val fallback = resolveMaruSyncButtonPalette(
                activeClass = null,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.IDLE,
                enabled = true
            )
            val done = resolveMaruSyncButtonPalette(
                activeClass = WowClass.SHAMAN,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.DONE,
                enabled = true
            )
            val disabled = resolveMaruSyncButtonPalette(
                activeClass = WowClass.SHAMAN,
                darkTheme = darkTheme,
                phase = MaruSyncButtonPhase.IDLE,
                enabled = false
            )

            assertNotEquals("Shaman and Hunter buttons should differ in dark=$darkTheme", shaman.borderColors, hunter.borderColors)
            assertNotEquals("Shaman and Priest buttons should differ in dark=$darkTheme", shaman.gradientColors, priest.gradientColors)
            assertNotEquals("Class-tinted button should differ from hearth fallback in dark=$darkTheme", shaman.borderColors, fallback.borderColors)
            assertNotEquals("Done state should use semantic emerald rather than class border in dark=$darkTheme", shaman.borderColors, done.borderColors)
            assertNotEquals("Disabled state should mute class fill in dark=$darkTheme", shaman.gradientColors, disabled.gradientColors)

            // Every WoW class resolves a complete 3-stop fill and 2-stop border
            WowClass.entries.forEach { wowClass ->
                val palette = resolveMaruSyncButtonPalette(
                    activeClass = wowClass,
                    darkTheme = darkTheme,
                    phase = MaruSyncButtonPhase.IDLE,
                    enabled = true
                )
                assertEquals(3, palette.gradientColors.size)
                assertEquals(2, palette.borderColors.size)
                assertNotEquals(palette.gradientColors[1], palette.contentColor)
            }
        }
    }

    @Test
    fun unifiedSyncButton_usesActiveClassAccentOnCampfire() {
        val drug = sampleHero()
        val wita = drug.copy(id = "hero_wita", name = "Wita", wowClass = WowClass.PRIEST, spec = "Holy", level = 20)
        var activeHero by mutableStateOf(drug)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(activeHero.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = activeHero,
                            characters = listOf(drug, wita),
                            campfireMemory = CampfireMemory(activeHero, null, anchorMs - 2L * hourMs, null)
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onSync = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_header_sync_all")
            .assert(SemanticsMatcher.expectValue(MaruSyncButtonSemantics.classAccent, "shaman"))

        composeRule.runOnIdle { activeHero = wita }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_header_sync_all")
            .assert(SemanticsMatcher.expectValue(MaruSyncButtonSemantics.classAccent, "priest"))
    }

    @Test
    fun unifiedSyncButton_usesActiveClassAccentOnGuildAndRespectsOfflineState() {
        val drug = sampleHero()
        val wita = drug.copy(id = "hero_wita", name = "Wita", wowClass = WowClass.PRIEST, spec = "Holy", level = 20)
        var activeHero by mutableStateOf(wita)
        var offline by mutableStateOf(false)

        val guildSlug = "people-centered-violence"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val witaProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita"),
            locale = "en-us",
            characterId = wita.id,
            cachedCharacter = wita,
            guildName = "People Centered Violence"
        )
        val drugProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "People Centered Violence"
        )
        val guildSnap = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 56, WowClass.SHAMAN, 0, "Leader", lastSeenEpochMs = anchorMs - hourMs),
                GuildRosterMemberSnapshot("wita", "Wita", 20, WowClass.PRIEST, 2, "Member", lastSeenEpochMs = anchorMs - hourMs)
            ),
            observedAtEpochMs = anchorMs - hourMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val guildRecord = GuildLedger.recordSync(null, guildSnap).copy(lastCheckedAtEpochMs = anchorMs - hourMs)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(drug, wita),
                        savedArmoryProfile = if (activeHero.id == wita.id) witaProfile else drugProfile,
                        followedGuilds = listOf(guildRecord)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = offline,
                    nowMs = anchorMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_header_refresh_btn")
            .assertIsDisplayed()
            .assertIsEnabled()
            .assertTextContains("Sync guild", substring = true)
            .assert(SemanticsMatcher.expectValue(MaruSyncButtonSemantics.classAccent, "priest"))
        composeRule.onNodeWithTag("guild_sync_icon_idle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_trophy_pill")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(HearthChronicleSemantics.triggerStyle, "chronicle_gold"))
            .assert(SemanticsMatcher.expectValue(HearthChronicleSemantics.badgeStyle, "chronicle_chip_v1"))

        composeRule.runOnIdle { activeHero = drug }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_header_refresh_btn")
            .assert(SemanticsMatcher.expectValue(MaruSyncButtonSemantics.classAccent, "shaman"))

        composeRule.runOnIdle { offline = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_header_refresh_btn").assertIsNotEnabled()
    }

    @Test
    fun sketchbookSheet_sharesChronicleSnapshotAndHeaderStylingWithGuildLedger() {
        val drug = sampleHero()
        val memory = SketchbookMemoryRecord(
            id = "mem_level_42",
            characterId = drug.id,
            characterKey = CampfireMemory.key(drug),
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - hourMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Drug reached Level 42",
            caption = "Steady progress across the wilds."
        )
        val keepsake = HearthKeepsakeRecord(
            id = "ks_mount_40",
            kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
            title = "Road-Worn Bridle",
            story = "First mount earned at level 40.",
            characterId = drug.id,
            characterName = drug.name,
            earnedAtEpochMs = anchorMs - dayMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drug.wowClass, useClassColor = true) {
                MaruSketchbookSheet(
                    memories = listOf(memory),
                    activeCharacter = drug,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = listOf(keepsake),
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("close_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNode(
            SemanticsMatcher.expectValue(HearthChronicleSemantics.bookChrome, "hearth_chronicle_v2"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("maru_sketchbook_sheet", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("Lv 42 Shaman · EU Normal · Horde", substring = true)))
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list")
            .performScrollToKey("hearth_table_keepsakes_header")
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("1 / ${HearthKeepsakeKind.activeEntries.size} unlocked", substring = true)))
        composeRule.onAllNodesWithText("1 / ${HearthKeepsakeKind.activeEntries.size} keepsakes", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun chronicleTriggers_shareChronicleGoldStylingAcrossCampfireAndGuild() {
        val drug = sampleHero()
        val keepsake = HearthKeepsakeRecord(
            id = "ks_mount_40",
            kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
            title = "Road-Worn Bridle",
            story = "First mount earned at level 40.",
            characterId = drug.id,
            characterName = drug.name,
            earnedAtEpochMs = anchorMs - dayMs
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drug.wowClass, useClassColor = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(drug.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            campfireMemory = CampfireMemory(drug, null, anchorMs - 2L * hourMs, null),
                            hearthKeepsakes = mapOf(keepsake.id to keepsake)
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_prompt_controls")
        composeRule.onNodeWithTag("campfire_sketchbook_btn")
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(HearthChronicleSemantics.triggerStyle, "chronicle_gold"))
        composeRule.onNodeWithTag("campfire_sketchbook_new_badge", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(HearthChronicleSemantics.badgeStyle, "chronicle_chip_v1"))
        composeRule.onNodeWithTag("campfire_sketchbook_keepsake_pill", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("1/${HearthKeepsakeKind.activeEntries.size}")))
            .assert(SemanticsMatcher.expectValue(HearthChronicleSemantics.badgeStyle, "chronicle_chip_v1"))
    }
}
