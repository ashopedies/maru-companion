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

import com.example.ui.components.EBB_REACH
import com.example.ui.components.HearthArtFrame
import com.example.ui.components.HearthFire
import com.example.ui.components.HearthHeroReactionState
import com.example.ui.components.HearthPropMemoryNote
import com.example.ui.components.HearthSceneProp
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruIdleLifeEffect
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.hearthGlowAlpha
import com.example.ui.components.hearthGlowFalloff
import com.example.ui.components.STOKE_SECONDS
import com.example.ui.components.UNIMPRESSED_MS
import com.example.ui.components.candlelightAt
import com.example.ui.components.firelightAt
import com.example.ui.components.hearthEbbAlpha
import com.example.ui.components.hearthEmbersAt
import com.example.ui.components.idleBlink
import com.example.ui.components.idlePeek
import com.example.ui.theme.MaruTheme
import kotlin.math.abs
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
    private val seed = (nowMs / 1000L).toInt()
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

    /** Read off the paintings: where he and what he wears begin, at the height of the fire's tap spot. */
    private fun leftEdgeOfMaru(wowClass: WowClass?): Float = when (wowClass) {
        null, WowClass.SHAMAN -> 640f
        WowClass.PRIEST -> 610f
        WowClass.PALADIN -> 702f
        WowClass.WARRIOR -> 679f
        WowClass.ROGUE -> 704f
        WowClass.MAGE -> 700f
        WowClass.HUNTER -> 613f // the arrows in his quiver
        WowClass.DRUID -> 675f
        WowClass.WARLOCK -> 691f
    } / 1280f

    @Test
    fun embers_areFewSmallAndInsideThePaintedOpening() {
        everyFire.forEach { fire ->
            for (step in 0..1_200) {
                val embers = hearthEmbersAt(step / 10f, fire.emberArea, stokedAt = 60f)
                assertTrue(embers.size <= if (step in 600..(600 + STOKE_SECONDS * 10).toInt()) 6 else 2)
                embers.forEach { ember ->
                    val area = fire.emberArea!!
                    assertTrue(ember.x in area.left..area.right && ember.y in area.top..area.bottom)
                    assertTrue(ember.alpha in 0f..1f && ember.radiusDp <= 1.1f)
                }
            }
        }
        val quiet = (0..6_000).count { hearthEmbersAt(it / 10f, HearthFire.Sleeping.emberArea).isEmpty() } / 6_000f
        assertTrue("mostly there is no spark at all, was $quiet", quiet in 0.5f..0.9f)
        for (look in listOf(null) + WowClass.entries) {
            val sparks = HearthFire.awake(look, look != null).emberArea!!
            assertTrue("$look: sparks stay off him", sparks.right < leftEdgeOfMaru(look))
        }
        assertFalse(HearthFire.Sleeping.emberArea!!.overlaps(sleepingMaru))
    }

    @Test
    fun glow_isWarmAtTheFireAndFaintOnMaru() {
        fun glowAt(fire: HearthFire, x: Float, y: Float, isAwake: Boolean): Float {
            val distance = hypot(x - fire.centerX, (y - fire.centerY) / fire.aspectRatio) / fire.glowRadius
            return hearthGlowAlpha(isAwake, pulse = 1f, flare = 0f) * hearthGlowFalloff(distance)
        }
        fun ebbAt(fire: HearthFire, x: Float, y: Float): Float {
            val distance = hypot(x - fire.centerX, (y - fire.centerY) / fire.aspectRatio) / (fire.glowRadius * EBB_REACH)
            return hearthEbbAlpha(firelight = 0f, flare = 0f) * hearthGlowFalloff(distance)
        }
        assertTrue("sleeping back never darkens", ebbAt(HearthFire.Sleeping, 0.44f, 0.54f) < 0.05f)
        assertEquals("warrior eyes", 0f, ebbAt(HearthFire.awake(WowClass.WARRIOR, true), 0.653f, 0.328f), 0f)
        assertTrue("hunter arrows never darken", ebbAt(HearthFire.awake(WowClass.HUNTER, true), 0.482f, 0.387f) < 0.05f)
        assertTrue(glowAt(HearthFire.Sleeping, 0.428f, 0.40f, isAwake = false) > 0.18f)
        assertTrue("sleeping back", glowAt(HearthFire.Sleeping, 0.44f, 0.54f, isAwake = false) < 0.07f)
        assertEquals("sleeping face", 0f, glowAt(HearthFire.Sleeping, 0.42f, 0.66f, isAwake = false), 0.005f)
        assertTrue("warrior shoulder", glowAt(HearthFire.awake(WowClass.WARRIOR, true), 0.531f, 0.505f, isAwake = true) < 0.09f)
        assertTrue("hunter arrows", glowAt(HearthFire.awake(WowClass.HUNTER, true), 0.482f, 0.387f, isAwake = true) < 0.09f)
        assertEquals("warrior eyes", 0f, glowAt(HearthFire.awake(WowClass.WARRIOR, true), 0.653f, 0.328f, isAwake = true), 0.001f)
    }

    // --- Blinking ---

    @Test
    fun awakeMaru_blinksOnHisOwn_withoutAnnouncingIt() {
        show(WowClass.SHAMAN, isKnown = false)
        assertGone("campfire_maru_blink_frame")
        advance(idleBlink(seed, 0).waitMs - 20)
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

    private fun assertNoBlinkForAWhile() = repeat(250) {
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
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                MaruIdleLifeEffect(enabled = true, seed, ::idleBlink, onChange = { state.isIdleBlinking = it })
            }
        }
        repeat(250) {
            advance(100)
            assertFalse(state.isIdleBlinking)
        }
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
        advance(30)
        advance(idleBlink(seed, 0).waitMs + 40)
        assertTrue(state.isIdleBlinking)
        assertTrue("a blink never holds up a tap", state.canAnswerTap(isQuietSleepMode = false, reducedMotion = false))
        composeRule.runOnUiThread { owner.lifecycle.currentState = Lifecycle.State.STARTED }
        advance(30)
        assertFalse("he is not left with his eyes shut", state.isIdleBlinking)
    }

    @Test
    fun blinks_areOccasionalAndUneven() {
        for (seed in 0 until 50) {
            val blinks = (0 until 60).map { idleBlink(seed, it) }
            assertTrue(blinks.all { it.waitMs in 8_000L..50_000L && it.lastsMs in 140L..460L })
            assertTrue("no rhythm", blinks.zipWithNext().count { (a, b) -> abs(a.waitMs - b.waitMs) > 500L } > 45)
            assertTrue("sometimes he just looks", blinks.any { it.waitMs > 28_000L })
        }
    }

    // --- Asleep, of his own accord ---

    @Test
    fun peeks_areRare_andOnlySometimesUnimpressed() {
        val long = (0 until 50).sumOf { seed ->
            val peeks = (0 until 20).map { idlePeek(seed, it) }
            assertTrue(peeks.first().waitMs >= 25_000L && peeks.first().lastsMs < UNIMPRESSED_MS)
            assertTrue(peeks.drop(1).all { it.waitMs >= 70_000L })
            peeks.count { it.lastsMs >= UNIMPRESSED_MS }
        }
        assertTrue("one in five or so, was $long in 1000", long in 120..280)
    }

    @Test
    fun sleepingMaru_opensAnEyeByHimself_quietly_andNotRightAfterATouch() {
        show(WowClass.WARRIOR)
        val first = idlePeek(seed, 0)
        advance(first.waitMs - 5_000)
        composeRule.onNodeWithTag("campfire_maru_tap_target").performTouchInput { longClick() }
        advance(6_000)
        assertGone("campfire_maru_quiet_peek")
        advance(first.waitMs - 6_000 + 500)
        assertShown("campfire_maru_quiet_peek")
        assertEquals("nothing to announce", "Maru curled asleep by the hearth", stateDescription)
        advance(first.lastsMs + 500)
        assertGone("campfire_maru_quiet_peek")
    }

    @Test
    fun reducedMotion_neverPeeksByItself() {
        show(WowClass.WARRIOR, reducedMotion = true)
        repeat(60) {
            advance(1_000)
            assertGone("campfire_maru_quiet_peek")
        }
    }

    @Test
    fun botheringHim_earnsALongLook_butDoesNotWakeHim() {
        show(WowClass.WARRIOR)
        val fire = composeRule.onNodeWithTag("campfire_prop_hotspot_fire", useUnmergedTree = true)
        repeat(2) {
            fire.performClick()
            advance(500)
        }
        assertGone("campfire_maru_quiet_peek")
        fire.performClick()
        advance(500)
        assertShown("campfire_maru_quiet_peek")
        advance(UNIMPRESSED_MS - 700)
        assertShown("campfire_maru_quiet_peek")
        advance(1_200)
        assertGone("campfire_maru_quiet_peek")
        assertShown("campfire_maru_quiet_sleep")
    }

    @Test
    fun botheringHimNowAndThen_isForgotten() {
        show(WowClass.WARRIOR)
        repeat(4) {
            composeRule.onNodeWithTag("campfire_prop_hotspot_fire", useUnmergedTree = true).performClick()
            advance(HearthHeroReactionState.BOTHER_MEMORY_MS + 100)
            assertGone("campfire_maru_quiet_peek")
        }
    }

    // --- Both rooms ---

    @Test
    fun theFire_canBeTappedInEveryRoom_withoutTakingTapsFromMaru() {
        var look by mutableStateOf<WowClass?>(null)
        var width by mutableStateOf(328.dp)
        composeRule.setContent {
            val alignment = resolveCampfireHeroAlignment(look, matchClassLook = look != null)
            Box(Modifier.size(width, 190.dp).testTag("scene")) {
                CampfireHearthPropTouchLayer(
                    emptySet(), {}, fire = HearthFire.awake(look, look != null),
                    horizontalBias = alignment.horizontalBias, verticalBias = alignment.verticalBias
                )
            }
        }
        for (next in listOf(null) + WowClass.entries) for (nextWidth in listOf(288.dp, 328.dp, 360.dp)) {
            look = next
            width = nextWidth
            composeRule.waitForIdle()
            val fire = HearthFire.awake(next, next != null)
            val alignment = resolveCampfireHeroAlignment(next, next != null)
            val frame = HearthArtFrame.crop(
                Size(nextWidth.value, 190f), fire.aspectRatio, alignment.horizontalBias, alignment.verticalBias
            )
            val spot = bounds("campfire_prop_hotspot_fire").toRect()
            assertTrue("$next: reaches the flames", spot.contains(frame.at(fire.centerX - 0.01f, fire.centerY)))
            val reach = (spot.right - frame.left) / frame.width
            assertTrue("$next at $nextWidth: reaches $reach", reach <= leftEdgeOfMaru(next) + 0.02f)
            assertFalse(spot.inflate(1.5f).contains(Offset(nextWidth.value / 2f, 95f)))
        }
    }

    @Test
    fun everyLight_isOnSomethingThatIsPaintedBright() {
        val rooms = listOf(
            HearthFire.Sleeping to R.drawable.img_maru_campfire_quiet_sleep,
            HearthFire.awake(null, false) to R.drawable.img_maru_anime_hero_1796557522390
        ) + WowClass.entries.map {
            HearthFire.awake(it, true) to resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_IDLE, MaruMascotContext(it, true))
        }
        rooms.forEach { (fire, res) ->
            val painting = decode(res)
            assertEquals(fire.aspectRatio, painting.width / painting.height.toFloat(), 0.01f)
            fire.lights.forEach { light ->
                val reach = (light.radius * 0.6f * painting.width).toInt()
                val x = (light.x * painting.width).toInt()
                val y = (light.y * painting.height).toInt()
                val brightest = (-reach..reach step 2).maxOf { dy ->
                    (-reach..reach step 2).maxOf { dx ->
                        val pixel = painting.getPixel(
                            (x + dx).coerceIn(0, painting.width - 1), (y + dy).coerceIn(0, painting.height - 1)
                        )
                        (pixel shr 16 and 0xff) + (pixel shr 8 and 0xff)
                    }
                }
                assertTrue("$light in ${fire.lights.size}", brightest > 360)
            }
        }
    }

    @Test
    fun firelight_wandersWithoutAPulse() {
        for (light in listOf(::firelightAt, { s: Float -> candlelightAt(s, 0) }, { s: Float -> candlelightAt(s, 3) })) {
            val seen = (0..6_000).map { light(it / 20f) }
            assertTrue(seen.all { it in 0f..1f } && seen.max() - seen.min() > 0.7f)
            assertTrue("never jumps", seen.zipWithNext().all { (a, b) -> abs(a - b) < 0.2f })
            // Time between brightenings: a pulse would make these all alike.
            val rises = (1 until seen.size).filter { seen[it - 1] < 0.5f && seen[it] >= 0.5f }
            val gaps = rises.zipWithNext { a, b -> b - a }
            assertTrue(gaps.size > 10 && gaps.max() > 3 * gaps.min())
        }
        assertTrue((0..2_000).any { abs(candlelightAt(it / 10f, 0) - candlelightAt(it / 10f, 1)) > 0.5f })
    }

    @Test
    fun aKeepsake_catchesTheLightBrieflyWhenInspected() {
        val state = sleepingState()
        val note = HearthPropMemoryNote(HearthSceneProp.ALCHEMY_VIAL, "", "")
        state.onTapSceneProp(HearthSceneProp.ALCHEMY_VIAL, note, isQuietSleepMode = true)
        assertEquals(HearthSceneProp.ALCHEMY_VIAL to 1, state.inspectedProp to state.inspectNonce)
        state.onTapSceneProp(HearthSceneProp.ALCHEMY_VIAL, note, isQuietSleepMode = true)
        assertEquals("putting it back is not looking at it", 1, state.inspectNonce)
        assertEquals("nor does it touch the fire", 0, state.stokeNonce + state.hearthFlareNonce)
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
