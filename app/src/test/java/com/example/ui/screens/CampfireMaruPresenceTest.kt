package com.example.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.example.advisor.AskMaruUiState
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruPresentationKind
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Campfire with a real store behind it, on a short phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h560dp-xhdpi")
class CampfireMaruPresenceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_796_560_000_000L
    private val dayMs = 24L * 3_600_000L
    private val store = InMemoryPersonalStore()
    private var isCampfireOpen by mutableStateOf(true)
    private var pin by mutableStateOf<CampfirePinnedGreeting?>(null)
    private var aiRequests = 0

    private fun hero(level: Int) = ForeverCharacter(
        id = "hero", name = "Toren", region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN, spec = "Enhancement", level = level, averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun show(from: Int, to: Int) {
        val hero = hero(to)
        val key = CampfireMemory.key(hero)
        store.saveCharacterHearthBaseline(CharacterHearthBaseline(key, hero.id, nowMs - 90L * dayMs, 12, to))
        if (to > from) {
            store.recordSketchbookMemories(
                listOf(
                    SketchbookMemoryRecord(
                        id = "sketch|level|$key|$to", characterId = hero.id, characterKey = key, characterName = hero.name,
                        wowClass = hero.wowClass, observedAtEpochMs = nowMs - 60_000L, kind = SketchbookMemoryKind.LEVEL_UP,
                        headline = "Toren reached Level $to", caption = "Level $from → $to", oldLevel = from, newLevel = to
                    )
                )
            )
        }
        store.resumeMaruVisit(nowMs)
        composeRule.setContent {
            val saved by store.state.collectAsStateForTest()
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    if (isCampfireOpen) {
                        CampfireScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
                                characterHearthBaselines = saved.characterHearthBaselines,
                                campfireMemory = CampfireMemory(hero, hero(from).takeIf { to > from }, nowMs - 60_000L),
                                sketchbookMemories = saved.sketchbookMemories,
                                acknowledgedArrivalKeys = saved.acknowledgedArrivalKeys,
                                maruGreetingHistory = saved.maruGreetingHistory,
                                pinnedCampfireGreeting = pin,
                                askMaru = AskMaruUiState(isEnabled = false)
                            ),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            onAcknowledgeArrival = store::acknowledgeHearthArrival,
                            onPinCampfireGreeting = { pin = it },
                            onRecordMaruGreeting = { said, _ -> store.recordMaruPresentation(said.presentation!!) },
                            onRecordMaruPresentation = store::recordMaruPresentation,
                            onRequestAiReflection = { _, _, _, _ -> aiRequests++ },
                            reducedMotionOverride = true,
                            isOfflineOverride = false,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @androidx.compose.runtime.Composable
    private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateForTest() =
        androidx.compose.runtime.produceState(value) { collect { value = it } }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private val primaries get() = store.state.value.maruGreetingHistory.presentations.filter { it.kind.isPrimary }

    @Test
    fun levelSixty_hasTheFloor_andGotItIsFollowedByNothing() {
        show(from = 59, to = 60)
        composeRule.onNodeWithText("Well. Look at you.").assertIsDisplayed()
        composeRule.onNodeWithText("My first page says level 12.", substring = true).assertExists()
        composeRule.onNodeWithTag("campfire_quiet_greeting").assertDoesNotExist()
        assertEquals(listOf(MaruPresentationKind.MAJOR_MILESTONE), primaries.map { it.kind })

        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertTextEquals("I stayed awake for this one.")
        composeRule.onNodeWithTag("campfire_companion_choice_what_today").assertDoesNotExist()
        tap("campfire_companion_tray_close")

        composeRule.onNodeWithTag("campfire_arrival_dismiss").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_arrival_greeting").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_living_observation_bubble").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_quiet_greeting").assertDoesNotExist()
        assertTrue(primaries.single().isAcknowledged)
    }

    @Test
    fun shortScreen_firstTapBringsTheTrayIntoView_andLaterTapsKeepItOpen() {
        show(from = 35, to = 35)
        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertIsDisplayed().assertTextEquals("I was sleeping.")
        composeRule.onNodeWithTag("campfire_companion_choice_what_today").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_tray_close").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("campfire_maru_tap_target").assertIsDisplayed()

        tap("campfire_maru_tap_target")
        // The test clock has not moved, so this is a double tap: still one tap to a sleeping Maru.
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertTextEquals("I was sleeping.")
        composeRule.mainClock.advanceTimeBy(WAKE_DOUBLE_TAP_MS + 100)
        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertTextEquals("Fine. I'm awake.")
        repeat(5) { tap("campfire_maru_tap_target") }
        composeRule.onNodeWithTag("campfire_companion_choice_what_today").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_companion_today_list").assertExists()
        assertEquals("nothing here may call Gemini", 0, aiRequests)
        assertEquals("tapping is not a second announcement", 1, primaries.size)
    }

    @Test
    fun levelSixty_keepsItsCelebration_andNeedsNoWaking() {
        show(from = 59, to = 60)
        tap("campfire_maru_tap_target")
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_companion_speech_text").assertTextEquals("I stayed awake for this one.")
    }

    @Test
    fun leavingAndReturningToTheTab_keepsTheSameLine_andOneRecord() {
        show(from = 35, to = 35)
        val before = primaries
        assertEquals(1, before.size)
        repeat(4) {
            isCampfireOpen = !isCampfireOpen
            composeRule.waitForIdle()
        }
        assertEquals(before, primaries)
    }
}
