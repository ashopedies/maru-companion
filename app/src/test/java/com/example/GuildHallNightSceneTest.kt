package com.example

import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import com.example.data.GuildHallMood
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildHallTimeAmbience
import com.example.ui.components.GUILD_HALL_NIGHT_AWAKE_DRAWABLE_NAME
import com.example.ui.components.GUILD_HALL_NIGHT_DRAWABLE_NAME
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.components.GuildHallSemantics
import com.example.ui.components.rememberForegroundResumeTick
import com.example.ui.components.rememberGuildHallTimeAmbience
import com.example.ui.components.resolveGuildHallSceneDrawableRes
import com.example.ui.theme.MaruTheme
import java.time.Instant
import java.util.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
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
class GuildHallNightSceneTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // India is UTC+5:30, so this also proves the switch follows the local hour and not the UTC hour.
    private val zone = TimeZone.getTimeZone("Asia/Kolkata")
    private lateinit var originalZone: TimeZone

    @Before
    fun fixTimeZone() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(zone)
    }

    @After
    fun restoreTimeZone() = TimeZone.setDefault(originalZone)

    private fun local(time: String): Long = Instant.parse("2026-12-13T$time+05:30").toEpochMilli()

    private fun sceneAt(nowMs: Long): GuildHallSceneState =
        GuildHallSceneResolver.resolve(guild = null, resolvedMembers = emptyList(), nowMs = nowMs, timeZone = zone)

    private fun diagnosticsContains(expected: String) = SemanticsMatcher("Diagnostics contain '$expected'") { node ->
        node.config.getOrElseNullable(GuildHallSemantics.diagnostics) { null }?.contains(expected) == true
    }

    private fun assertFrames(vararg expected: Int) {
        listOf(
            R.drawable.guild_hall_idle,
            R.drawable.guild_hall_event_awake,
            R.drawable.guild_hall_night,
            R.drawable.guild_hall_night_awake
        ).forEach { res ->
            composeRule.onAllNodesWithTag("guild_hall_frame_$res", useUnmergedTree = true)
                .assertCountEquals(if (res in expected) 1 else 0)
        }
    }

    private fun assertPair(state: GuildHallSceneState, night: Boolean, resolver: ((String) -> Int)? = null) {
        assertEquals(
            if (night) R.drawable.guild_hall_night else R.drawable.guild_hall_idle,
            resolveGuildHallSceneDrawableRes(state, GuildHallMood.IDLE, resolver)
        )
        assertEquals(
            if (night) R.drawable.guild_hall_night_awake else R.drawable.guild_hall_event_awake,
            resolveGuildHallSceneDrawableRes(state, GuildHallMood.EVENT_AWAKE, resolver)
        )
    }

    @Test
    fun onlyLateNightUsesTheNightPair() {
        val base = sceneAt(local("12:00:00"))
        GuildHallTimeAmbience.entries.forEach { ambience ->
            assertPair(base.copy(timeAmbience = ambience), night = ambience == GuildHallTimeAmbience.LATE_NIGHT)
        }
    }

    @Test
    fun nightStartsAtTwentyTwoAndEndsAtFive() {
        assertPair(sceneAt(local("21:59:00")), night = false)
        assertPair(sceneAt(local("22:00:00")), night = true)
        assertPair(sceneAt(local("04:59:00")), night = true)
        assertPair(sceneAt(local("05:00:00")), night = false)
    }

    @Test
    fun missingNightFrameFallsBackToTheCurrentPairForBothMoods() {
        val resources = composeRule.activity.resources
        val night = sceneAt(local("23:00:00"))
        listOf(GUILD_HALL_NIGHT_DRAWABLE_NAME, GUILD_HALL_NIGHT_AWAKE_DRAWABLE_NAME).forEach { missing ->
            assertPair(night, night = false) { name ->
                if (name == missing) 0
                else resources.getIdentifier(name, "drawable", composeRule.activity.packageName)
            }
        }
    }

    @Test
    fun allFourFramesShareTheSameSize() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val sizes = listOf(
            R.drawable.guild_hall_idle,
            R.drawable.guild_hall_event_awake,
            R.drawable.guild_hall_night,
            R.drawable.guild_hall_night_awake
        ).map { BitmapFactory.decodeResource(composeRule.activity.resources, it, options).let { b -> b.width to b.height } }
        assertEquals(1, sizes.distinct().size)
    }

    @Test
    fun tapAtNightShowsTheAwakeNightFrameThenSettlesBack() {
        val now = local("23:00:00")
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(sceneState = sceneAt(now), reducedMotion = false, nowMs = now)
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertFrames(R.drawable.guild_hall_night)
        composeRule.onNodeWithTag("guild_hall_scene_card").assertContentDescriptionContains("at night", substring = true)

        composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()
        composeRule.mainClock.advanceTimeBy(500L)
        assertFrames(R.drawable.guild_hall_night_awake)

        composeRule.mainClock.advanceTimeBy(2_000L)
        assertFrames(R.drawable.guild_hall_night)
    }

    /** Shows the card on a clock that follows the test clock, starting at [startMs]. */
    private fun openHall(startMs: Long, state: GuildHallSceneState, reducedMotion: Boolean, onSeen: (String) -> Unit = {}) {
        composeRule.mainClock.autoAdvance = false
        val openedAt = composeRule.mainClock.currentTime
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    reducedMotion = reducedMotion,
                    nowMs = startMs,
                    timeAmbience = rememberGuildHallTimeAmbience(
                        nowMs = null,
                        resumeTick = 0,
                        clock = { startMs + composeRule.mainClock.currentTime - openedAt }
                    ),
                    onMarkLevelUpSeen = onSeen
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    @Test
    fun crossingTwentyTwoFadesToNightWithoutCountingAsAnEvent() {
        val start = local("21:59:50")
        val seen = mutableListOf<String>()
        val state = sceneAt(start).copy(
            levelUpSeenKey = "wita-52",
            isFreshLevelUpForCelebration = true,
            hasPendingLevelUpCelebration = true
        )
        openHall(start, state, reducedMotion = false) { seen += it }

        // The pending level-up is celebrated once on opening, as before.
        composeRule.mainClock.advanceTimeBy(5_000L)
        assertEquals(listOf("wita-52"), seen)
        assertFrames(R.drawable.guild_hall_idle)

        composeRule.mainClock.advanceTimeBy(5_300L)
        assertFrames(R.drawable.guild_hall_idle, R.drawable.guild_hall_night)

        composeRule.mainClock.advanceTimeBy(1_500L)
        assertFrames(R.drawable.guild_hall_night)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:0|"))
            .assert(diagnosticsContains("levelUpCelebrations:1|mood:idle"))
        composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
            .assertTextContains(state.statusCaption)
        assertEquals(listOf("wita-52"), seen)
    }

    @Test
    fun crossingFiveInTheMorningReturnsToTheCurrentPair() {
        val start = local("04:59:58")
        openHall(start, sceneAt(start), reducedMotion = false)
        assertFrames(R.drawable.guild_hall_night)
        composeRule.mainClock.advanceTimeBy(4_000L)
        assertFrames(R.drawable.guild_hall_idle)
    }

    @Test
    fun reducedMotionSwitchesImmediately() {
        val start = local("21:59:58")
        openHall(start, sceneAt(start), reducedMotion = true)
        assertFrames(R.drawable.guild_hall_idle)
        composeRule.mainClock.advanceTimeBy(2_050L)
        assertFrames(R.drawable.guild_hall_night)
    }

    @Test
    fun returningFromTheBackgroundChecksTheTimeAgain() {
        var now = local("20:00:00")
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = sceneAt(local("20:00:00")),
                    reducedMotion = true,
                    timeAmbience = rememberGuildHallTimeAmbience(
                        nowMs = null,
                        resumeTick = rememberForegroundResumeTick(),
                        clock = { now }
                    )
                )
            }
        }
        composeRule.waitForIdle()
        assertFrames(R.drawable.guild_hall_idle)

        composeRule.runOnIdle {
            now = local("23:30:00")
            val lifecycle = composeRule.activity.lifecycle as LifecycleRegistry
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycle.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()
        assertFrames(R.drawable.guild_hall_night)
        assertTrue(composeRule.activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
}
