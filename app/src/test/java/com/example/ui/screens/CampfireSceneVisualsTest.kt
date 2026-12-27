package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.HearthKeepsakeKind
import com.example.data.MaruTapReaction
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.CampfireHearthPropTouchLayer
import com.example.ui.components.HearthAmbientStyle
import com.example.ui.components.HearthArtFrame
import com.example.ui.components.HearthFire
import com.example.ui.components.HearthHeroReactionState
import com.example.ui.components.HearthSceneProp
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruIdleBlinkEffect
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.hearthGlowAlpha
import com.example.ui.components.hearthGlowFalloff
import com.example.ui.components.idleBlinkDelayMs
import com.example.ui.components.resolveHearthAmbientParticles
import com.example.ui.theme.MaruTheme
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What the Campfire shows, and where, on a short phone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h560dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampfireSceneVisualsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_796_560_000_000L
    /** Sleeping Maru in the 1280×714 painting, tail included. */
    private val sleepingMaru = Rect(458f / 1280f, 378f / 714f, 706f / 1280f, 528f / 714f)

    private var hasNews by mutableStateOf(false)
    private var isSyncing by mutableStateOf(false)

    private fun show(wowClass: WowClass, reducedMotion: Boolean = false, isKnown: Boolean = true) {
        val hero = ForeverCharacter(
            id = "hero", name = "Toren", region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
            wowClass = wowClass, spec = "", level = 35, averageItemLevel = 35,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val key = CampfireMemory.key(hero)
        // Someone he knows finds him asleep; a first meeting finds him awake.
        val baselines = if (isKnown) {
            mapOf(key to CharacterHearthBaseline(key, hero.id, nowMs - 90L * 86_400_000L, 35, 35))
        } else {
            emptyMap()
        }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            characterHearthBaselines = baselines,
                            latestNewAhUpgradeMs = nowMs.takeIf { hasNews },
                            isRefreshingSavedArmory = isSyncing
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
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

    private fun assertShown(tag: String) {
        composeRule.onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed()
    }

    private fun assertGone(tag: String) {
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true).assertCountEquals(0)
    }

    private fun bounds(tag: String): DpRect = composeRule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()

    private fun tapMaru() = composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()

    private val stateDescription: String
        get() = composeRule.onNodeWithTag("campfire_maru_tap_target").fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]

    // --- Things to tap ---

    @Test
    fun hotspots_areInViewAndNeverOnMaru_atAnySize() {
        val spots = HearthSceneProp.entries.map { "campfire_prop_hotspot_${it.id}" }
        var size by mutableStateOf(DpSize(288.dp, 176.dp))
        composeRule.setContent {
            Box(Modifier.size(size).testTag("scene")) {
                CampfireHearthPropTouchLayer(HearthKeepsakeKind.entries.toSet(), onTapProp = {})
            }
        }
        // The screen in this test is 360dp wide; 288 and 328 are a 320dp and a 360dp phone inside the card's margins.
        val widths = listOf(288.dp, 328.dp, 360.dp)
        val sizes = widths.flatMap { width -> listOf(480, 800).map { DpSize(width, campfireHeroHeight(it, width)) } }
        for (candidate in sizes) {
            size = candidate
            composeRule.waitForIdle()
            val scene = bounds("scene")
            val frame = HearthArtFrame.crop(Size(candidate.width.value, candidate.height.value), 1280f / 714f)
            val maru = frame.area(sleepingMaru)
            val sceneMiddle = Offset(candidate.width.value / 2f, candidate.height.value / 2f)
            val visible = spots.filter {
                composeRule.onAllNodesWithTag(it, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            assertTrue("fire can be tapped at $candidate", "campfire_prop_hotspot_fire" in visible)
            if (candidate.width >= 328.dp) assertEquals(spots, visible)
            visible.forEach { tag ->
                val spot = bounds(tag).toRect()
                assertTrue("$tag is a comfortable size", spot.width >= 43.5f && spot.height >= 43.5f)
                assertEquals("$tag inside the scene at $candidate", spot, scene.toRect().inflate(0.5f).intersect(spot))
                assertFalse("$tag covers Maru at $candidate", spot.overlaps(maru))
                assertFalse("$tag takes taps meant for the middle", spot.inflate(1.5f).contains(sceneMiddle))
            }
        }
    }

    @Test
    @Config(qualifiers = "w900dp-h400dp-xhdpi")
    fun croppedAwayObjects_cannotBeTappedInLandscape() {
        composeRule.setContent {
            Box(Modifier.size(860.dp, campfireHeroHeight(400, 860.dp)).testTag("scene")) {
                CampfireHearthPropTouchLayer(HearthKeepsakeKind.entries.toSet(), onTapProp = {})
            }
        }
        composeRule.waitForIdle()
        assertShown("campfire_prop_hotspot_fire")
        assertGone("campfire_prop_hotspot_mount")
        assertGone("campfire_prop_hotspot_level60")
    }

    @Test
    fun everyHotspot_isOnSomethingPainted() {
        val painted = mapOf(
            HearthSceneProp.MOUNT_MEDALLION to R.drawable.overlay_keepsake_mount,
            HearthSceneProp.ALCHEMY_VIAL to R.drawable.overlay_keepsake_alchemy,
            HearthSceneProp.LEVEL60_CREST to R.drawable.overlay_keepsake_level60
        )
        assertEquals("a new hotspot needs something to point at", HearthSceneProp.entries.toSet(), painted.keys + HearthSceneProp.FIREPLACE)
        painted.forEach { (prop, res) ->
            val item = decode(res).paintedArea()
            assertTrue("$prop points at $item", item.contains(Offset(prop.xFraction, prop.yFraction)))
        }
        val scene = decode(R.drawable.img_maru_campfire_quiet_sleep)
        val fire = HearthSceneProp.FIREPLACE
        val halfSpot = fire.touchSize.value / 2f / (campfireHeroHeight(800, 328.dp).value * 1280f / 714f)
        val flames = (0 until 400).count { i ->
            val x = fire.xFraction + halfSpot * ((i % 20) / 10f - 1f)
            val y = fire.yFraction + halfSpot * 1280f / 714f * ((i / 20) / 10f - 1f)
            val pixel = scene.getPixel((x * scene.width).toInt(), (y * scene.height).toInt())
            (pixel shr 16 and 0xff) > 230 && (pixel shr 8 and 0xff) > 130
        }
        assertTrue("the fireplace hotspot covers the flames, found $flames", flames > 20)
    }

    // --- Reactions ---

    @Test
    fun peek_staysVisibleLongEnough_overAnUndimmedScene() {
        show(WowClass.WARRIOR)
        tapMaru()
        advance(150)
        assertShown("campfire_maru_quiet_peek")
        assertShown("campfire_maru_quiet_sleep")
        advance(1_300)
        assertShown("campfire_maru_quiet_peek")
        assertShown("campfire_maru_quiet_sleep")
        assertEquals("Maru peeking sleepily from the hearth rug", stateDescription)
        advance(600)
        assertGone("campfire_maru_quiet_peek")
        assertEquals("Maru curled asleep by the hearth", stateDescription)
    }

    @Test
    fun everyTappedPeek_lastsBetweenOneAndAHalfAndTwoSeconds() {
        for (reaction in MaruTapReaction.entries - MaruTapReaction.IGNORE) {
            val state = sleepingState()
            state.answerTap(reaction, isQuietSleepMode = true, reducedMotion = false, hasBlinkDrawable = false)
            assertTrue("$reaction", state.isQuietPeeking)
            assertTrue("$reaction: ${state.quietPeekDurationMs}", state.quietPeekDurationMs in 1_500L..2_000L)
        }
    }

    @Test
    fun aLongPeek_doesNotSwallowTheNextTap() {
        val state = sleepingState()
        state.answerTap(MaruTapReaction.SIDE_EYE, true, false, false)
        val first = state.quietPeekNonce
        state.quietPeekElapsedMs = 400L
        assertFalse("a double tap is one tap", state.canAnswerTap(true, false))
        state.quietPeekElapsedMs = 950L
        assertTrue(state.canAnswerTap(true, false))
        state.answerTap(MaruTapReaction.SLEEPY, true, false, false)
        assertEquals("he looks up again", first + 1, state.quietPeekNonce)
        assertEquals(0L, state.quietPeekElapsedMs)
    }

    @Test
    fun petting_isDescribedAsWhatIsPainted() {
        show(WowClass.SHAMAN)
        composeRule.onNodeWithTag("campfire_maru_tap_target").performTouchInput { longClick() }
        advance(100)
        assertEquals("Maru asleep by the hearth while you pet him", stateDescription)
        val actions = composeRule.onNodeWithTag("campfire_maru_tap_target").fetchSemanticsNode().config
        assertEquals("Talk to Maru", actions.getOrNull(SemanticsActions.OnClick)?.label)
        assertEquals("Pet Maru", actions.getOrNull(SemanticsActions.OnLongClick)?.label)
    }

    @Test
    fun pettingAwakeMaru_onlyClosesHisEyesWhereThatIsPainted() {
        show(WowClass.WARRIOR, isKnown = false)
        composeRule.onNodeWithTag("campfire_maru_tap_target").performTouchInput { longClick() }
        advance(100)
        assertGone("campfire_maru_blink_frame")
        assertEquals("Maru by the hearth while you pet him", stateDescription)
    }

    // --- Layout ---

    @Test
    fun card_keepsItsSizeAsleepPeekingSyncingAndAwake() {
        assertCardIsSteady(expectedHeight = 190f)
    }

    @Test
    @Config(qualifiers = "w320dp-h470dp-xhdpi")
    fun card_keepsItsSizeOnAVeryShortScreen() {
        assertCardIsSteady(expectedHeight = 288f / 1.78f)
    }

    private fun assertCardIsSteady(expectedHeight: Float) {
        show(WowClass.SHAMAN)
        val asleep = bounds("campfire_maru_tap_target")
        val header = bounds("campfire_active_character_title")
        assertEquals(expectedHeight, asleep.height.value, 0.5f)
        composeRule.onNodeWithTag("campfire_maru_tap_target").performTouchInput { longClick() }
        advance(100)
        // The first touch also puts the one-time hint away.
        val headerWithoutHint = bounds("campfire_active_character_title").top
        assertEquals("asleep, petted", asleep, bounds("campfire_maru_tap_target"))
        assertTrue(headerWithoutHint <= header.top)
        isSyncing = true
        advance(200)
        assertEquals("syncing", asleep, bounds("campfire_maru_tap_target"))
        assertEquals(headerWithoutHint, bounds("campfire_active_character_title").top)
        assertShown("campfire_maru_quiet_sleep")
        isSyncing = false
        hasNews = true
        for (step in 1..8) {
            advance(60)
            assertEquals("waking, step $step", asleep, bounds("campfire_maru_tap_target"))
            assertEquals("waking, step $step", headerWithoutHint, bounds("campfire_active_character_title").top)
        }
        assertShown("campfire_class_maru_art")
        assertGone("campfire_maru_quiet_sleep")
    }

    // --- Fire ---

    private val everyFire = listOf(HearthFire.Sleeping, HearthFire.awake(null, false)) +
        WowClass.entries.map { HearthFire.awake(it, true) }

    @Test
    fun embers_areFewSmallAndInsideThePaintedOpening() {
        everyFire.forEach { fire ->
            for (step in 0..40) {
                val embers = resolveHearthAmbientParticles(
                    HearthAmbientStyle.CAMPFIRE, step / 40f, reducedMotion = false, emberArea = fire.emberArea
                )
                assertTrue(embers.size <= 5)
                embers.forEach { ember ->
                    val area = fire.emberArea!!
                    assertTrue(ember.xFraction in area.left..area.right && ember.yFraction in area.top..area.bottom)
                    assertTrue(ember.radiusDp <= 1.3f)
                }
            }
        }
        assertEquals("his hat covers the fire", null, HearthFire.awake(WowClass.MAGE, true).emberArea)
        assertFalse(HearthFire.Sleeping.emberArea!!.overlaps(sleepingMaru))
    }

    @Test
    fun glow_isWarmAtTheFireAndFaintOnMaru() {
        fun glowAt(fire: HearthFire, x: Float, y: Float, isAwake: Boolean): Float {
            val distance = hypot(x - fire.centerX, (y - fire.centerY) / fire.aspectRatio) / fire.glowRadius
            return hearthGlowAlpha(isAwake, pulse = 1f, flare = 0f) * hearthGlowFalloff(distance)
        }
        assertTrue(glowAt(HearthFire.Sleeping, 0.428f, 0.40f, isAwake = false) > 0.18f)
        assertTrue("sleeping back", glowAt(HearthFire.Sleeping, 0.44f, 0.54f, isAwake = false) < 0.07f)
        assertEquals("sleeping face", 0f, glowAt(HearthFire.Sleeping, 0.42f, 0.66f, isAwake = false), 0.005f)
        assertTrue("warrior cheek", glowAt(HearthFire.awake(WowClass.WARRIOR, true), 0.456f, 0.40f, isAwake = true) < 0.09f)
        assertEquals("warrior eyes", 0f, glowAt(HearthFire.awake(WowClass.WARRIOR, true), 0.52f, 0.33f, isAwake = true), 0.001f)
    }

    // --- Blinking ---

    @Test
    fun awakeMaru_blinksOnHisOwn_withoutAnnouncingIt() {
        show(WowClass.SHAMAN, isKnown = false)
        assertGone("campfire_maru_blink_frame")
        advance(idleBlinkDelayMs(0) - 20)
        assertShown("campfire_maru_blink_frame")
        assertEquals("Maru watching by the hearth", stateDescription)
        advance(200)
        assertGone("campfire_maru_blink_frame")
        assertShown("campfire_class_maru_art")
    }

    @Test
    fun looksWithoutAClosedEyeFrame_neverBlink() {
        show(WowClass.HUNTER, isKnown = false)
        assertNoBlinkForAWhile()
    }

    @Test
    fun reducedMotion_neverBlinks_andHasNoEmbers() {
        show(WowClass.SHAMAN, reducedMotion = true, isKnown = false)
        assertShown("campfire_ambient_effects_frozen")
        assertNoBlinkForAWhile()
    }

    @Test
    fun sleepingMaru_neverBlinks() {
        show(WowClass.SHAMAN)
        assertNoBlinkForAWhile()
    }

    private fun assertNoBlinkForAWhile() = repeat(170) {
        advance(100)
        assertGone("campfire_maru_blink_frame")
    }

    @Test
    fun blinking_stopsWhileTheAppIsInTheBackground() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val state = HearthHeroReactionState(false, 0f, false, false, null)
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { MaruIdleBlinkEffect(state, enabled = true) }
        }
        repeat(200) {
            advance(100)
            assertFalse(state.isIdleBlinking)
        }
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        advance(30)
        advance(idleBlinkDelayMs(0) + 40)
        assertTrue(state.isIdleBlinking)
        assertTrue("a blink never holds up a tap", state.canAnswerTap(isQuietSleepMode = false, reducedMotion = false))
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        advance(30)
        assertFalse("he is not left with his eyes shut", state.isIdleBlinking)
    }

    @Test
    fun blinks_areOccasionalAndUneven() {
        val delays = (0 until 60).map(::idleBlinkDelayMs)
        assertTrue(delays.all { it in 6_000L..15_000L })
        assertTrue(delays.zipWithNext().count { (a, b) -> kotlin.math.abs(a - b) > 500L } > 45)
    }

    private fun sleepingState() = HearthHeroReactionState(false, 0f, false, false, null)

    private fun DpRect.toRect() = Rect(left.value, top.value, right.value, bottom.value)

    private fun decode(@DrawableRes res: Int): Bitmap = BitmapFactory.decodeResource(
        ApplicationProvider.getApplicationContext<android.content.Context>().resources,
        res,
        BitmapFactory.Options().apply { inScaled = false }
    )

    /** The box around everything that isn't transparent, as fractions of the picture. */
    private fun Bitmap.paintedArea(): Rect {
        val pixels = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        val painted = pixels.indices.filter { pixels[it] ushr 24 > 128 }
        return Rect(
            painted.minOf { it % width } / width.toFloat(),
            painted.minOf { it / width } / height.toFloat(),
            painted.maxOf { it % width } / width.toFloat(),
            painted.maxOf { it / width } / height.toFloat()
        )
    }
}
