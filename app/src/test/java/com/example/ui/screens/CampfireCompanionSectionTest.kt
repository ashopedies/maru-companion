package com.example.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.advisor.AskMaruUiState
import com.example.advisor.MaruDream
import com.example.advisor.MaruDreamLootSuggestion
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the companion tray and sleeping dream controls inside the real Campfire screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class CampfireCompanionSectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_796_560_000_000L
    private val dayMs = 24L * 3_600_000L
    private val hero = ForeverCharacter(
        id = "hero_campfire",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 42,
        averageItemLevel = 40,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )
    private val heroKey = CampfireMemory.key(hero)
    private var askMaru by mutableStateOf(AskMaruUiState(isEnabled = true, hasApiKey = true))
    private var activeHero by mutableStateOf(hero)
    private var requests = 0

    private fun memory(id: String, level: Int, ageDays: Long) = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = heroKey,
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = nowMs - ageDays * dayMs,
        kind = SketchbookMemoryKind.LEVEL_UP,
        headline = "Toren reached Lv $level",
        caption = "Recorded by the fire.",
        oldLevel = level - 1,
        newLevel = level
    )

    private fun showCampfire(restoration: StateRestorationTester, openTray: Boolean = true) {
        restoration.setContent {
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(hero.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = activeHero,
                            characters = listOf(activeHero),
                            characterHearthBaselines = mapOf(
                                heroKey to CharacterHearthBaseline(heroKey, hero.id, nowMs - 60L * dayMs, 35, 34)
                            ),
                            campfireMemory = CampfireMemory(hero, null, nowMs - 3_600_000L),
                            sketchbookMemories = listOf(memory("m40", 40, 14), memory("m30", 30, 40)),
                            askMaru = askMaru
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = nowMs,
                        onRequestMaruDream = { isAsleep ->
                            if (isAsleep) {
                                requests++
                                askMaru = askMaru.copy(isDreamSending = true, activeDream = null)
                            }
                        },
                        onStopMaruDream = { askMaru = askMaru.copy(isDreamSending = false, activeDream = null) },
                        onDismissMaruDream = { askMaru = askMaru.copy(isDreamSending = false, activeDream = null) }
                    )
                }
            }
        }
        if (openTray) {
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.waitForIdle()
        } else {
            composeRule.waitForIdle()
        }
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun openTrayAndItsPage_surviveRecreation_andResetForAnotherCharacter() {
        val restoration = StateRestorationTester(composeRule)
        showCampfire(restoration)
        tap("campfire_companion_choice_what_today")
        composeRule.onNodeWithTag("campfire_companion_today_list").assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_companion_today_list").assertIsDisplayed()
        assertEquals("Restoring the screen must not send anything", 0, requests)

        activeHero = hero.copy(id = "hero_other", name = "Mira")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_companion_tray").assertDoesNotExist()
    }

    @Test
    fun stoppingADream_returnsQuietTriggerWithoutWakingMaru() {
        showCampfire(StateRestorationTester(composeRule), openTray = false)
        tap("campfire_maru_dream_trigger")
        assertEquals(1, requests)
        composeRule.onNodeWithTag("campfire_maru_dream_loading").assertIsDisplayed()
        composeRule.onNodeWithText("Listening in on Maru's dream…").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertExists()

        tap("campfire_maru_dream_stop")
        composeRule.onNodeWithTag("campfire_maru_dream_loading").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_maru_dream_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertExists()
    }

    @Test
    fun dreamFallback_isLabelledHonestly_andDismissesWithDone() {
        showCampfire(StateRestorationTester(composeRule), openTray = false)
        tap("campfire_maru_dream_trigger")
        askMaru = askMaru.copy(
            isDreamSending = false,
            activeDream = MaruDream(
                id = "df1",
                text = "He's twitching. No idea why.",
                isLocalFallback = true
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Maru's dream · Local").assertIsDisplayed()
        composeRule.onNodeWithText("He's twitching. No idea why.").assertIsDisplayed()
        tap("campfire_maru_dream_dismiss")
        composeRule.onNodeWithTag("campfire_maru_dream_card").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_maru_dream_trigger").assertIsDisplayed()
    }

    @Test
    fun lootDream_showsDungeonBossClassicEstimate_andOpensItemSheet_thenClearsOnWake() {
        val sampleItem = CatalogItem(
            itemId = 7720,
            name = "Whitemane's Chapeau",
            slot = GearSlot.HEAD,
            itemLevel = 44,
            requiredLevel = 39,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Scarlet Monastery Cathedral",
            bossOrQuestName = "High Inquisitor Whitemane",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 55,
            stats = CharacterStats(intellect = 14.0, stamina = 14.0, spirit = 14.0, spellPower = 12.0, healingPower = 18.0),
            armorType = ArmorType.CLOTH
        )
        val offer = UpgradeCandidateResult(
            item = sampleItem,
            currentItemName = "Empty Head slot",
            metricDelta = 12.0,
            pctGain = 20.0,
            metricUnit = "pts",
            longevityLabel = "Good to Lv 55",
            ahPriceCopper = null,
            copperPerDps = null
        )
        askMaru = askMaru.copy(
            activeDream = MaruDream(
                id = "d1",
                text = "He is dreaming of wearing Whitemane's Chapeau as a soup bowl in Scarlet Monastery Cathedral.",
                loot = MaruDreamLootSuggestion(
                    offer = offer,
                    itemId = sampleItem.itemId,
                    itemName = sampleItem.name,
                    dungeonName = sampleItem.sourceLocation,
                    bossName = sampleItem.bossOrQuestName,
                    isClassicEstimate = true
                ),
                modelShortBadge = "Helium",
                isLocalFallback = false
            )
        )

        showCampfire(StateRestorationTester(composeRule), openTray = false)
        composeRule.onNodeWithText("Maru's dream").assertIsDisplayed()
        composeRule.onNodeWithText("Whitemane's Chapeau").assertIsDisplayed()
        composeRule.onNodeWithText("Scarlet Monastery Cathedral · High Inquisitor Whitemane").assertIsDisplayed()
        composeRule.onNodeWithText("Classic data estimate").assertIsDisplayed()

        tap("campfire_maru_dream_loot")
        composeRule.onNodeWithTag("maru_offline_item_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_close_button").assertIsDisplayed()

        // Close sheet, then wake Maru via two spaced taps -> dream disappears immediately
        tap("item_sheet_close_button")
        tap("campfire_maru_tap_target")
        composeRule.mainClock.advanceTimeBy(WAKE_DOUBLE_TAP_MS + 100)
        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_maru_dream_section").assertDoesNotExist()
        assertEquals(null, askMaru.activeDream)
    }

    @Test
    fun memoryPages_cycleAndStayInRange() {
        val tray = CampfireCompanionTrayState()
        tray.cycleMemory(0)
        assertEquals(0, tray.memoryIndex)
        tray.cycleMemory(2)
        assertEquals(1, tray.memoryIndex)
        tray.cycleMemory(2)
        assertEquals(0, tray.memoryIndex)
        tray.openObservation("key")
        assertEquals("key", tray.observationKey)
        tray.close()
        assertFalse(tray.isOpen)
        assertEquals(CompanionTrayMode.SPEECH, tray.mode)
    }
}
