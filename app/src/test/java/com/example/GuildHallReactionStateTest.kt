package com.example

import androidx.compose.runtime.MonotonicFrameClock
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallAnchorSlot
import com.example.data.GuildHallBackgroundShiba
import com.example.data.GuildHearthBackgroundSeat
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildShibaCoat
import com.example.data.GuildShibaPosture
import com.example.domain.WowClass
import com.example.ui.components.GuildHallSceneReactionState
import com.example.ui.components.resolveGuildHallShibaTapTransform
import com.example.ui.components.resolveHearthTapGrateEmbers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GuildHallReactionStateTest {

    private class TestFrameClock : MonotonicFrameClock {
        private var frameTimeNanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            delay(16L)
            frameTimeNanos += 16_000_000L
            return onFrame(frameTimeNanos)
        }
    }

    private fun anchor(slot: GuildHallAnchorSlot, name: String, wowClass: WowClass): GuildHallAnchorMember =
        GuildHallAnchorMember(
            slot = slot,
            member = GuildRosterMemberSnapshot(
                characterSlug = name.lowercase(),
                name = name,
                level = 60,
                wowClass = wowClass,
                rankId = slot.slotIndex,
                averageItemLevel = 64
            ),
            resolvedMember = null,
            wowClass = wowClass,
            propTier = GuildAnchorPropTier.ENDGAME_60,
            propName = "Class Prop",
            verifiedLevel = 60,
            syncLevelDelta = 0,
            recentActivityEpochMs = 0L,
            gearProgressionScore = 64,
            effectiveRankOrder = slot.slotIndex,
            coat = slot.defaultCoat,
            posture = slot.posture
        )

    private fun hearthShiba(): GuildHallBackgroundShiba =
        GuildHallBackgroundShiba(
            seat = GuildHearthBackgroundSeat.HEARTH_RUG,
            coat = GuildShibaCoat.SESAME,
            posture = GuildShibaPosture.CURLED_BY_HEARTH
        )

    @Test
    fun allFourShibas_routeDistinctTapReactionsAndSettleCleanly() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { false })

        val mapDog = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)
        val benchDog = anchor(GuildHallAnchorSlot.CRAFT_BENCH, "Wita", WowClass.PRIEST)
        val scribeDog = anchor(GuildHallAnchorSlot.LANTERN_SIDE, "Mirella", WowClass.MAGE)
        val hearthDog = hearthShiba()

        // 1. Orange map-reader (slot 0) looks up and turns ear, then settles
        state.triggerAnchor(mapDog)
        runCurrent()
        assertEquals("anchor_0", state.lastReactionTarget)
        assertTrue("Map-reader should enter peak pose on tap", state.slot0PeakPose)
        assertFalse("Bench dog must stay resting when map-reader is tapped", state.slot1PeakPose)
        assertFalse("Scribe paw must stay resting when map-reader is tapped", state.slot2PeakPose)
        assertFalse("Hearth dog must stay resting when map-reader is tapped", state.hearthEarFlickPose)
        assertTrue(state.isSlotHighlighted(0))
        advanceTimeBy(420L)
        runCurrent()
        assertFalse("Map-reader should settle cleanly after peak beat", state.slot0PeakPose)
        assertFalse(state.isSlotHighlighted(0))

        // 2. Black-and-tan bench dog (slot 1) wags curled tail, then settles
        state.triggerAnchor(benchDog)
        runCurrent()
        assertEquals("anchor_1", state.lastReactionTarget)
        assertTrue("Bench dog should enter tail-wag peak pose on tap", state.slot1PeakPose)
        assertFalse(state.slot0PeakPose)
        assertTrue(state.isSlotHighlighted(1))
        advanceTimeBy(380L)
        runCurrent()
        assertFalse("Bench dog should settle cleanly after tail wag", state.slot1PeakPose)

        // 3. White scribe (slot 2) dips paw to initiate Stroke 1 while animating quill ink, then settles
        state.triggerAnchor(scribeDog)
        runCurrent()
        assertEquals("anchor_2", state.lastReactionTarget)
        assertTrue("Scribe paw should visibly initiate Stroke 1 immediately on tap", state.slot2PeakPose)
        assertTrue(state.isSlotHighlighted(2))
        advanceTimeBy(160L)
        runCurrent()
        val midSnap = state.snapshot()
        assertTrue("Scribe paw should remain engaged during Stroke 1", midSnap.slot2PeakPose)
        assertTrue("Scribe ledger ink should progress during writing", midSnap.ledgerStrokeProgress > 0.05f)
        advanceTimeBy(900L)
        runCurrent()
        val endSnap = state.snapshot()
        assertFalse("Scribe paw should settle after strokes finish", endSnap.slot2PeakPose)
        assertEquals(0f, endSnap.ledgerStrokeProgress, 0.001f)

        // 4. Sleeping hearth dog flicks ear gently while staying asleep and raising 1-2 tiny grate embers (zero flash), then settles
        state.triggerHearthShiba(hearthDog)
        runCurrent()
        assertEquals("hearth_shiba_0", state.lastReactionTarget)
        assertTrue("Hearth dog should flick ear on tap", state.hearthEarFlickPose)
        assertEquals("Dog tap must never trigger a room/fire flare", 0f, state.snapshot().hearthFlare, 0.0001f)
        advanceTimeBy(160L)
        runCurrent()
        val hearthMidSnap = state.snapshot()
        assertTrue(
            "Hearth tap should emit localized grate embers while ear flicks",
            hearthMidSnap.hearthTapEmberProgress in 0.005f..0.995f
        )
        assertTrue(
            "Grate ember helper should yield 1-2 sparks mid-rise",
            resolveHearthTapGrateEmbers(hearthMidSnap.hearthTapEmberProgress, isActiveHall = false).size in 1..2
        )
        advanceTimeBy(180L)
        runCurrent()
        assertFalse("Hearth dog should settle back to sleep after ear flick", state.hearthEarFlickPose)
        advanceTimeBy(120L)
        runCurrent()
        assertEquals("Tap embers must fade out cleanly after ~420ms", 0f, state.snapshot().hearthTapEmberProgress, 0.001f)
        assertEquals(4, state.reactionCount)
    }

    @Test
    fun rapidRepeatedTaps_cancelAndReplaceWithoutQueuingForAllFourShibas() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { false })

        val mapDog = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)
        val benchDog = anchor(GuildHallAnchorSlot.CRAFT_BENCH, "Wita", WowClass.PRIEST)
        val scribeDog = anchor(GuildHallAnchorSlot.LANTERN_SIDE, "Mirella", WowClass.MAGE)
        val hearthDog = hearthShiba()

        // Rapidly tap map-reader 5 times: must settle ~380ms after the LAST tap (not 5 * 380ms = 1900ms)
        repeat(5) {
            state.triggerAnchor(mapDog)
            advanceTimeBy(50L)
            runCurrent()
        }
        assertTrue(state.slot0PeakPose)
        advanceTimeBy(350L)
        runCurrent()
        assertFalse("Rapid map-reader taps must not queue additional holds", state.slot0PeakPose)

        // Rapidly tap bench dog 5 times: must settle ~340ms after the LAST tap
        repeat(5) {
            state.triggerAnchor(benchDog)
            advanceTimeBy(50L)
            runCurrent()
        }
        assertTrue(state.slot1PeakPose)
        advanceTimeBy(310L)
        runCurrent()
        assertFalse("Rapid bench dog taps must not queue additional tail wags", state.slot1PeakPose)

        // Rapidly tap white scribe 4 times: must complete a single ~920ms cycle from the LAST tap
        repeat(4) {
            state.triggerAnchor(scribeDog)
            advanceTimeBy(40L)
            runCurrent()
        }
        assertTrue(state.slot2PeakPose)
        advanceTimeBy(1_050L)
        runCurrent()
        assertFalse("Rapid scribe taps must not queue multiple stroke cycles", state.slot2PeakPose)
        assertEquals(0f, state.snapshot().ledgerStrokeProgress, 0.001f)

        // Rapidly tap hearth dog 5 times: must settle ~300ms after the LAST tap with no ember stacking (~420ms from last tap)
        repeat(5) {
            state.triggerHearthShiba(hearthDog)
            advanceTimeBy(40L)
            runCurrent()
        }
        assertTrue(state.hearthEarFlickPose)
        advanceTimeBy(280L)
        runCurrent()
        assertFalse("Rapid hearth taps must not queue additional ear flicks", state.hearthEarFlickPose)
        advanceTimeBy(160L)
        runCurrent()
        assertEquals(
            "Rapid hearth taps must replace rather than stack grate ember cycles",
            0f,
            state.snapshot().hearthTapEmberProgress,
            0.001f
        )
    }

    @Test
    fun reducedMotion_suppressesAmbientAndContinuousStrokesWhileKeepingCalmTapPosesAndBookmark() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { true })

        val mapDog = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)
        val benchDog = anchor(GuildHallAnchorSlot.CRAFT_BENCH, "Wita", WowClass.PRIEST)
        val scribeDog = anchor(GuildHallAnchorSlot.LANTERN_SIDE, "Mirella", WowClass.MAGE)
        val hearthDog = hearthShiba()

        // Ambient triggers are suppressed completely under reduced motion
        state.triggerAmbientHearthEarFlick()
        state.triggerAmbientScribeStroke()
        runCurrent()
        assertFalse(state.hearthEarFlickPose)
        assertEquals(0f, state.snapshot().ledgerStrokeProgress, 0.001f)

        // Confirmed level-up settles immediately with the painted bookmark and zero stroke animation
        state.triggerLevelUpLedgerMark(hasScribe = true)
        runCurrent()
        assertFalse(state.isCelebratingLevelUp)
        assertEquals(1f, state.snapshot().ledgerBookmarkProgress, 0.001f)
        assertEquals(0f, state.snapshot().ledgerStrokeProgress, 0.001f)

        // Tapping each of the 4 dogs gives a calm static pose beat without continuous ink playback or tap sparks
        state.triggerAnchor(mapDog)
        state.triggerAnchor(benchDog)
        state.triggerAnchor(scribeDog)
        state.triggerHearthShiba(hearthDog)
        runCurrent()
        assertTrue(state.slot0PeakPose)
        assertTrue(state.slot1PeakPose)
        assertTrue(state.slot2PeakPose)
        assertTrue(state.hearthEarFlickPose)
        assertEquals(0f, state.snapshot().ledgerStrokeProgress, 0.001f)
        assertEquals(0f, state.snapshot().hearthTapEmberProgress, 0.001f)

        advanceTimeBy(460L)
        runCurrent()
        assertFalse(state.slot0PeakPose)
        assertFalse(state.slot1PeakPose)
        assertFalse(state.slot2PeakPose)
        assertFalse(state.hearthEarFlickPose)
    }

    @Test
    fun shibaTapTransform_staysStrictlyFixedAndGrounded() {
        for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            for (peak in listOf(false, true)) {
                for (reduced in listOf(false, true)) {
                    val tx = resolveGuildHallShibaTapTransform(
                        pulseProgress = p,
                        isPeakPose = peak,
                        reducedMotion = reduced
                    )
                    assertTrue(tx.isFixedBase)
                    assertTrue(tx.isUniformScale)
                    assertTrue(tx.isGroundedAtPaws)
                    assertTrue(tx.isUndistorted)
                }
            }
        }
    }

    @Test
    fun hearthTapGrateEmbers_stayStrictlyInsideFireplaceGrateAndSkipAmbientFlick() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { false })

        // Ambient sleeping ear flick must remain spark-free
        state.triggerAmbientHearthEarFlick()
        runCurrent()
        assertTrue(state.hearthEarFlickPose)
        assertEquals(0f, state.snapshot().hearthTapEmberProgress, 0.001f)

        // Geometry check across entire ember lifecycle in both Quiet and Active Halls
        assertTrue(resolveHearthTapGrateEmbers(0f, isActiveHall = false).isEmpty())
        assertTrue(resolveHearthTapGrateEmbers(1f, isActiveHall = true).isEmpty())

        for (isActive in listOf(false, true)) {
            for (p in listOf(0.08f, 0.25f, 0.45f, 0.65f, 0.85f)) {
                val embers = resolveHearthTapGrateEmbers(progress = p, isActiveHall = isActive)
                assertTrue("Expected 1-2 sparks at progress=$p", embers.size in 1..2)
                for (ember in embers) {
                    assertTrue("Ember x=${ember.xFraction} must stay inside grate width", ember.xFraction in 0.405f..0.445f)
                    assertTrue("Ember y=${ember.yFraction} must stay inside stone arch height", ember.yFraction in 0.32f..0.485f)
                    assertTrue("Ember radius must remain tiny", ember.radiusFraction in 0.003f..0.008f)
                    assertTrue("Ember alpha must stay in (0..1]", ember.alpha in 0f..1f)
                }
            }
        }
    }
}
