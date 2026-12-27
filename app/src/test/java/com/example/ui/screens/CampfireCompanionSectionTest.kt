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
import com.example.advisor.CompanionAiReflection
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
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

/** Drives the companion tray inside the real Campfire screen. */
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

    private fun showCampfire(restoration: StateRestorationTester) {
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
                            sketchbookMemories = listOf(memory("m40", 40, 3), memory("m30", 30, 40)),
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
                        onRequestAiReflection = { _, _, _, _ ->
                            requests++
                            askMaru = askMaru.copy(isSending = true, activeReflection = null)
                        },
                        onStopAiReflection = { askMaru = askMaru.copy(isSending = false) },
                        onDismissAiReflection = { askMaru = askMaru.copy(activeReflection = null) }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
        composeRule.waitForIdle()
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
    fun stoppingAReflection_returnsToMarusOwnLine() {
        showCampfire(StateRestorationTester(composeRule))
        tap("campfire_companion_choice_reflect_with_gemini")
        assertEquals(1, requests)
        composeRule.onNodeWithTag("campfire_companion_ai_loading").assertIsDisplayed()
        composeRule.onNodeWithText("Reflecting with Gemini…").assertIsDisplayed()

        tap("campfire_companion_ai_stop")
        composeRule.onNodeWithTag("campfire_companion_ai_loading").assertDoesNotExist()
        composeRule.onNodeWithText("Reflecting with Gemini…").assertDoesNotExist()
        composeRule.onNodeWithText("By the fire").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_choice_reflect_with_gemini").assertIsDisplayed()
    }

    @Test
    fun finishedReflection_labelsLocalNotesHonestly_andClosesWithDone() {
        showCampfire(StateRestorationTester(composeRule))
        tap("campfire_companion_choice_reflect_with_gemini")
        askMaru = askMaru.copy(
            isSending = false,
            activeReflection = CompanionAiReflection(
                id = "r1",
                topicLabel = "Journey",
                headline = "From my own notes",
                summary = "Quiet week.",
                isFallbackLocal = true,
                fallbackReason = "Showing Maru's local notes instead."
            )
        )
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Maru · Local notes").assertIsDisplayed()
        composeRule.onNodeWithText("From my own notes").assertIsDisplayed()
        tap("campfire_companion_ai_dismiss")
        composeRule.onNodeWithText("By the fire").assertIsDisplayed()
    }

    @Test
    fun reopeningTheTrayDuringAReflection_showsItSoItCanBeStopped() {
        showCampfire(StateRestorationTester(composeRule))
        tap("campfire_companion_choice_reflect_with_gemini")
        tap("campfire_companion_tray_close")
        composeRule.onNodeWithTag("campfire_companion_tray").assertDoesNotExist()
        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_companion_ai_stop").assertIsDisplayed()
        assertEquals(1, requests)
    }

    @Test
    fun trayModes_onlyShowAReflectionThatExists() {
        val ai = CompanionTrayMode.AI_REFLECTION
        assertEquals(ai, resolveCompanionTrayMode(ai, isAiSending = true, hasReflection = false))
        assertEquals(ai, resolveCompanionTrayMode(ai, isAiSending = false, hasReflection = true))
        assertEquals(CompanionTrayMode.SPEECH, resolveCompanionTrayMode(ai, isAiSending = false, hasReflection = false))
        for (mode in CompanionTrayMode.entries.minus(ai)) {
            assertEquals(mode, resolveCompanionTrayMode(mode, isAiSending = true, hasReflection = true))
        }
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
