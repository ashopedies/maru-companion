package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.height
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.MaruDialogue
import com.example.data.MaruLine
import com.example.data.MaruPresentationKind
import com.example.data.MaruPresentationRecord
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Waking Maru on purpose. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h560dp-xhdpi")
class CampfireWakeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_796_560_000_000L
    private var wowClass by mutableStateOf(WowClass.SHAMAN)
    private var hasNews by mutableStateOf(false)
    private val recorded = mutableListOf<MaruPresentationRecord>()
    private val acknowledged = mutableListOf<String>()

    private fun hero(of: WowClass) = ForeverCharacter(
        id = "hero-${of.name}", name = "Toren", region = WowRegion.EU, ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE, wowClass = of, spec = "", level = 35, averageItemLevel = 35,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun show(
        reducedMotion: Boolean = false,
        setContent: (@Composable () -> Unit) -> Unit = composeRule::setContent
    ) {
        val baselines = WowClass.entries.map(::hero).associate {
            CampfireMemory.key(it) to
                CharacterHearthBaseline(CampfireMemory.key(it), it.id, nowMs - 90L * 86_400_000L, 35, 35)
        }
        composeRule.mainClock.autoAdvance = false
        setContent {
            val hero = hero(wowClass)
            MaruTheme(darkTheme = true, activeClass = wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            characterHearthBaselines = baselines,
                            latestNewAhUpgradeMs = nowMs.takeIf { hasNews }
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = { acknowledged += it },
                        onRecordMaruPresentation = { recorded += it },
                        reducedMotionOverride = reducedMotion,
                        isOfflineOverride = false,
                        nowMs = nowMs
                    )
                }
            }
        }
        advance(50)
    }

    private fun advance(ms: Long) {
        composeRule.mainClock.advanceTimeBy(ms)
        composeRule.mainClock.advanceTimeByFrame()
    }

    private val maru get() = composeRule.onNodeWithTag("campfire_maru_tap_target")

    private fun tap(thenWait: Long = 600) {
        maru.assertIsDisplayed()
        maru.performClick()
        composeRule.waitForIdle()
        advance(thenWait)
    }

    private fun wakeHim() {
        tap()
        tap()
    }

    private val isAsleep: Boolean
        get() = composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    private val description: String
        get() = maru.fetchSemanticsNode().config[SemanticsProperties.StateDescription]

    private fun assertPeeking() {
        assertTrue(isAsleep)
        composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
    }

    private fun assertAwake() {
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertExists()
    }

    private fun isShown(text: String) =
        composeRule.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()


    private fun paintingUp(): String = if (isAsleep) "asleep" else "awake"

    @Test
    fun waking_changesThePaintingInTheDark_andOnlyThenDoesHeSpeak() {
        show()
        tap()
        maru.performClick()
        val line = MaruDialogue.wakingUp.first().text
        advance(WAKE_DARKEN_MS - 80L)
        assertEquals("asleep", paintingUp())
        assertFalse("not from the dark", isShown(line))
        advance(150)
        assertEquals("awake", paintingUp())
        advance(200)
        assertTrue(isShown(line))
    }

    @Test
    fun hammeringOnHim_wakesHimOnce_andLeavesHisWordsAlone() {
        show()
        tap()
        repeat(6) {
            maru.performClick()
            advance(40)
        }
        advance(600)
        assertAwake()
        assertTrue(isShown(MaruDialogue.wakingUp.first().text))
        assertEquals(1, recorded.count { record -> MaruDialogue.wakingUp.any { it.id == record.variantId } })
    }

    @Test
    fun rotatingHalfWay_losesNothingHeSaid_andLeavesNoShadow() {
        var isUp by mutableStateOf(true)
        show(setContent = { screen ->
            composeRule.setContent {
                val saved = rememberSaveableStateHolder()
                if (isUp) saved.SaveableStateProvider("campfire") { screen() }
            }
        })
        tap()
        maru.performClick()
        advance(100)
        isUp = false
        composeRule.waitForIdle()
        advance(50)
        maru.assertDoesNotExist()
        isUp = true
        composeRule.waitForIdle()
        advance(600)
        // The wake belongs to the screen, so he is back on his rug, but not mid-sentence.
        assertTrue(isAsleep)
        assertTrue(isShown(MaruDialogue.wakingUp.first().text))
        tap()
        tap()
        assertAwake()
    }

    @Test
    fun switchingCharacterHalfWay_showsTheNewOneAsleepAtOnce() {
        show()
        tap()
        maru.performClick()
        advance(100)
        wowClass = WowClass.DRUID
        advance(20)
        assertTrue(isAsleep)
        composeRule.onNodeWithTag("campfire_quiet_class_overlay_druid", useUnmergedTree = true).assertExists()
        composeRule.onAllNodesWithTag("campfire_quiet_class_overlay_shaman", useUnmergedTree = true).assertCountEquals(0)
        advance(2_000)
        assertTrue(isAsleep)
    }

    @Test
    fun betweenTwoPaintings_thereIsNothingToTap() {
        show()
        val fire = "campfire_prop_hotspot_fire"
        composeRule.onNodeWithTag(fire, useUnmergedTree = true).assertExists()
        tap()
        maru.performClick()
        advance(100)
        composeRule.onAllNodesWithTag(fire, useUnmergedTree = true).assertCountEquals(0)
        advance(600)
        composeRule.onNodeWithTag(fire, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(fire, useUnmergedTree = true).performClick()
        advance(400)
        assertAwake()
        assertTrue(isShown("Tavern Hearth"))
    }

    @Test
    fun secondTap_wakesEveryClass_andEachNewCharacterStartsAsleep() {
        show()
        for (next in listOf(WowClass.SHAMAN) + (WowClass.entries - WowClass.SHAMAN)) {
            wowClass = next
            advance(600)
            assertTrue("$next starts asleep", isAsleep)
            val height = maru.getBoundsInRoot().height
            tap()
            assertPeeking()
            tap()
            assertAwake()
            assertEquals("$next keeps the card's size", height, maru.getBoundsInRoot().height)
        }
        // Coming back to him does not bring the old wake-up with it.
        wowClass = WowClass.SHAMAN
        advance(600)
        assertTrue(isAsleep)
    }

    @Test
    fun waking_saysSoOnce_andLeavesNoMarkOnProgression() {
        show()
        wakeHim()
        assertEquals(MaruDialogue.wakingUp.first().text, recorded.last().text)
        assertTrue(recorded.none { it.kind.isPrimary })
        assertTrue(recorded.any { it.kind == MaruPresentationKind.TAP_REPLY })
        assertEquals(emptyList<String>(), acknowledged)
        // More taps are ordinary awake taps.
        tap()
        assertAwake()
    }

    @Test
    fun aDoubleTap_isOneTap() {
        show()
        tap(thenWait = 100)
        tap()
        assertPeeking()
        tap()
        assertAwake()
    }

    @Test
    fun aSecondTapThatComesTooLate_onlyPeeksAgain() {
        show()
        tap(thenWait = WAKE_WINDOW_MS + 500)
        tap()
        assertPeeking()
    }

    @Test
    fun heDozesOffAMinuteAfterTheLastThingYouDid() {
        show()
        wakeHim()
        advance(WAKE_LINGER_MS - 10_000)
        tap()
        advance(WAKE_LINGER_MS - 10_000)
        assertAwake()
        maru.performTouchInput { longClick() }
        advance(WAKE_LINGER_MS - 10_000)
        assertAwake()
        advance(11_000)
        assertTrue(isAsleep)
        assertEquals("Maru curled asleep by the hearth", description)
    }

    private val speech: String
        get() = composeRule.onNodeWithTag("campfire_companion_speech_text", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].joinToString { it.text }

    private fun assertSays(pool: List<MaruLine>) = assertTrue(speech, pool.any { it.text == speech })

    @Test
    fun gettingHimUpASecondTime_takesOneMoreTap_andNeverTwo() {
        show()
        wakeHim()
        advance(WAKE_LINGER_MS + 1_000)
        assertTrue(isAsleep)
        tap()
        tap()
        assertTrue("not yet", isAsleep)
        assertEquals("Maru curled asleep by the hearth", description)
        assertSays(MaruDialogue.notYet)
        tap()
        assertAwake()
    }

    @Test
    fun reluctance_worksTheSameWithReducedMotion() {
        show(reducedMotion = true)
        wakeHim()
        advance(WAKE_LINGER_MS + 1_000)
        tap()
        assertPeeking()
        tap()
        assertEquals("Maru curled asleep by the hearth", description)
        tap()
        assertAwake()
    }

    /** How often his eyes turn out to be closed when looking every eighth of a second until [untilMs] on the test clock. */
    private fun shutEyes(untilMs: Long): Int = generateSequence {
        if (composeRule.mainClock.currentTime >= untilMs) return@generateSequence null
        advance(100)
        composeRule.onAllNodesWithTag("campfire_maru_blink_frame", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }.count { it }

    @Test
    fun heIsGroggyAtFirst_thenWideAwake_andHisEyesGetHeavyBeforeHeDozesOff() {
        show()
        wakeHim()
        val up = composeRule.mainClock.currentTime
        val groggy = shutEyes(up + GROGGY_MS - 1_000)
        advance(1_500)
        val awake = shutEyes(up + WAKE_LINGER_MS - NODDING_OFF_MS - 1_000)
        val heavy = shutEyes(up + WAKE_LINGER_MS - 3_000)
        assertTrue("groggy $groggy, awake $awake, heavy $heavy", groggy >= 6 && awake <= 16 && heavy >= 6)
        assertAwake()
        tap()
        assertSays(MaruDialogue.noddingOff)
        advance(WAKE_LINGER_MS - 5_000)
        assertAwake()
    }

    @Test
    fun dozingOff_takesBackWhatHeSaidAboutBeingAwake() {
        show()
        wakeHim()
        assertSays(MaruDialogue.wakingUp)
        advance(WAKE_LINGER_MS + 1_500)
        assertTrue(isAsleep)
        assertSays(MaruDialogue.dozedOff)
        assertTrue(recorded.none { it.kind.isPrimary })
    }

    @Test
    fun aTapAfterPetting_isAboutThePetting_butNotForLong() {
        show()
        maru.performTouchInput { longClick() }
        advance(1_500)
        tap()
        assertEquals("You stopped.", speech)
        maru.performTouchInput { longClick() }
        advance(PET_MEMORY_MS + 500)
        tap()
        assertSays(MaruDialogue.woken)
    }

    @Test
    fun leftAlone_heForgetsHowOftenHeWasTapped() {
        hasNews = true
        show()
        repeat(6) { tap() }
        assertSays(MaruDialogue.settling)
        advance(TAP_MEMORY_MS)
        tap()
        assertSays(MaruDialogue.attending)
    }

    @Test
    fun pokingTheFire_alsoKeepsHimUp() {
        show()
        wakeHim()
        advance(WAKE_LINGER_MS - 10_000)
        composeRule.onNodeWithTag("campfire_prop_hotspot_fire", useUnmergedTree = true).performClick()
        advance(WAKE_LINGER_MS - 10_000)
        assertAwake()
        advance(11_000)
        assertTrue(isAsleep)
    }

    @Test
    fun petting_neverWakesHim() {
        show()
        repeat(2) {
            maru.performTouchInput { longClick() }
            advance(1_500)
        }
        assertTrue(isAsleep)
    }

    @Test
    fun realNews_outranksTheManualWake() {
        show()
        wakeHim()
        hasNews = true
        advance(600)
        assertAwake()
        advance(WAKE_LINGER_MS + 1_000)
        assertAwake()
        hasNews = false
        advance(600)
        assertTrue(isAsleep)
    }

    @Test
    fun reducedMotion_peeksThenWakes_andALapsedPeekCloses() {
        show(reducedMotion = true)
        tap()
        assertPeeking()
        advance(WAKE_WINDOW_MS)
        assertEquals("Maru curled asleep by the hearth", description)
        tap()
        assertPeeking()
        tap()
        assertAwake()
    }
}
