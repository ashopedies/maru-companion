package com.example

import androidx.compose.runtime.MonotonicFrameClock
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallAnchorSlot
import com.example.data.GuildRosterMemberSnapshot
import com.example.domain.WowClass
import androidx.compose.ui.graphics.luminance
import com.example.ui.components.CampfireMaruMood
import com.example.ui.components.GuildHallSceneReactionState
import com.example.ui.components.HearthAmbientStyle
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.resolveGuildCrewLightingTint
import com.example.ui.components.resolveGuildCrewPlacement
import com.example.ui.components.resolveHearthAmbientParticles
import com.example.ui.screens.CampfireScenePose
import com.example.ui.screens.resolveCampfireSceneDrawableRes
import com.example.ui.screens.resolveCampfireScenePose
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

    @Test
    fun anchorPlaquesAndSceneSurface_triggerCalmWarmthAndSettleCleanly() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { false })

        val slot0 = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)
        val slot1 = anchor(GuildHallAnchorSlot.CRAFT_BENCH, "Wita", WowClass.PRIEST)
        val slot2 = anchor(GuildHallAnchorSlot.LANTERN_SIDE, "Mirella", WowClass.MAGE)

        state.triggerAnchor(slot0)
        runCurrent()
        assertEquals("anchor_0", state.lastReactionTarget)
        assertTrue(state.isSlotHighlighted(0))
        assertFalse(state.isSlotHighlighted(1))
        advanceTimeBy(120L)
        runCurrent()
        assertTrue("Expected subtle ambient warmth flare on plaque tap", state.warmthFlare > 0.1f)
        advanceTimeBy(700L)
        runCurrent()
        assertFalse(state.isSlotHighlighted(0))
        assertEquals(0f, state.warmthFlare, 0.01f)

        state.triggerAnchor(slot1)
        runCurrent()
        assertEquals("anchor_1", state.lastReactionTarget)
        assertTrue(state.isSlotHighlighted(1))

        state.triggerAnchor(slot2)
        runCurrent()
        assertEquals("anchor_2", state.lastReactionTarget)
        assertTrue(state.isSlotHighlighted(2))
        assertFalse(state.isSlotHighlighted(1))

        state.triggerSceneSurface()
        runCurrent()
        assertEquals("scene", state.lastReactionTarget)
        assertEquals(4, state.reactionCount)
    }

    @Test
    fun rapidRepeatedTaps_cancelAndReplaceWithoutQueuing() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { false })
        val slot0 = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)

        repeat(5) {
            state.triggerAnchor(slot0)
            advanceTimeBy(50L)
            runCurrent()
        }
        assertTrue(state.isSlotHighlighted(0))

        // Settles ~380ms after the last tap rather than queuing 5 * 380ms
        advanceTimeBy(360L)
        runCurrent()
        assertFalse("Rapid taps must not queue extra plaque highlights", state.isSlotHighlighted(0))

        advanceTimeBy(600L)
        runCurrent()
        assertEquals(0f, state.warmthFlare, 0.01f)
    }

    @Test
    fun reducedMotion_suppressesLevelUpCelebrationAndKeepsCalmPlaqueHighlight() = runTest {
        val frameScope = CoroutineScope(coroutineContext + TestFrameClock())
        val state = GuildHallSceneReactionState(scope = frameScope, reducedMotionProvider = { true })
        val slot0 = anchor(GuildHallAnchorSlot.MAP_TABLE, "Korga", WowClass.WARRIOR)

        state.triggerLevelUpWarmth()
        runCurrent()
        assertFalse(state.isCelebratingLevelUp)
        assertEquals(0, state.levelUpCelebrationCount)
        assertEquals(0f, state.warmthFlare, 0.001f)

        state.triggerAnchor(slot0)
        runCurrent()
        assertTrue(state.isSlotHighlighted(0))
        assertEquals(0.45f, state.warmthFlare, 0.01f)

        advanceTimeBy(420L)
        runCurrent()
        assertFalse(state.isSlotHighlighted(0))
        assertEquals(0f, state.warmthFlare, 0.001f)
    }

    @Test
    fun campfirePoseSelection_mapsStateToExistingVerifiedDrawables() {
        val shamanMascot = MaruMascotContext(activeClass = WowClass.SHAMAN, matchClassLook = true)
        val priestMascot = MaruMascotContext(activeClass = WowClass.PRIEST, matchClassLook = true)
        val mageMascot = MaruMascotContext(activeClass = WowClass.MAGE, matchClassLook = true)
        val originalMascot = MaruMascotContext(activeClass = WowClass.SHAMAN, matchClassLook = false)

        assertEquals(
            CampfireScenePose.QUIET_SLEEP,
            resolveCampfireScenePose(
                isQuietSleepMode = true,
                isQuietPeeking = false,
                isSyncing = false,
                maruMood = CampfireMaruMood.SLEEPY_NIGHT
            )
        )
        assertEquals(
            CampfireScenePose.QUIET_PEEK,
            resolveCampfireScenePose(
                isQuietSleepMode = true,
                isQuietPeeking = true,
                isSyncing = false,
                maruMood = CampfireMaruMood.CALM
            )
        )
        assertEquals(
            CampfireScenePose.AWAKE_IDLE,
            resolveCampfireScenePose(
                isQuietSleepMode = false,
                isQuietPeeking = false,
                isSyncing = false,
                maruMood = CampfireMaruMood.CALM
            )
        )
        assertEquals(
            CampfireScenePose.AWAKE_SYNCING,
            resolveCampfireScenePose(
                isQuietSleepMode = false,
                isQuietPeeking = false,
                isSyncing = true,
                maruMood = CampfireMaruMood.CALM
            )
        )
        assertEquals(
            CampfireScenePose.AWAKE_POSITIVE,
            resolveCampfireScenePose(
                isQuietSleepMode = false,
                isQuietPeeking = false,
                isSyncing = false,
                maruMood = CampfireMaruMood.ALERT_POST_SYNC
            )
        )

        assertEquals(
            R.drawable.img_maru_campfire_quiet_sleep,
            resolveCampfireSceneDrawableRes(CampfireScenePose.QUIET_SLEEP, shamanMascot)
        )
        assertEquals(
            R.drawable.img_maru_campfire_quiet_peek,
            resolveCampfireSceneDrawableRes(CampfireScenePose.QUIET_PEEK, shamanMascot)
        )
        assertEquals(
            R.drawable.img_maru_campfire_shaman,
            resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_POSITIVE, shamanMascot)
        )
        assertEquals(
            R.drawable.img_maru_campfire_shaman_blink,
            resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_IDLE, shamanMascot, showClosedEyes = true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_priest_blink,
            resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_IDLE, priestMascot, showClosedEyes = true)
        )
        // Classes without a dedicated blink drawable fall back cleanly to their primary class scene
        assertEquals(
            R.drawable.img_maru_campfire_mage,
            resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_IDLE, mageMascot, showClosedEyes = true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_original_blink,
            resolveCampfireSceneDrawableRes(CampfireScenePose.AWAKE_IDLE, originalMascot, showClosedEyes = true)
        )
    }

    @Test
    fun hearthAmbientOverlayParticles_respectReducedMotionAndStyleBounds() {
        for (phase in listOf(0.05f, 0.25f, 0.55f, 0.85f)) {
            val campfireParticles = resolveHearthAmbientParticles(
                style = HearthAmbientStyle.CAMPFIRE,
                phase = phase,
                reducedMotion = false
            )
            assertTrue(
                "Expected 10..14 rising campfire embers at phase=$phase, was ${campfireParticles.size}",
                campfireParticles.size in 10..14
            )
            campfireParticles.forEach { p ->
                assertTrue(p.xFraction in 0.05f..0.95f)
                assertTrue(p.yFraction in 0.06f..0.94f)
                assertTrue(p.alpha in 0f..1f)
            }

            val guildParticles = resolveHearthAmbientParticles(
                style = HearthAmbientStyle.GUILD,
                phase = phase,
                reducedMotion = false
            )
            assertTrue(
                "Expected 10..14 drifting guild motes/embers at phase=$phase, was ${guildParticles.size}",
                guildParticles.size in 10..14
            )
            guildParticles.forEach { p ->
                assertTrue(p.xFraction in 0.06f..0.94f)
                assertTrue(p.yFraction in 0.08f..0.90f)
                assertTrue(p.alpha in 0f..1f)
            }

            assertTrue(
                resolveHearthAmbientParticles(
                    style = HearthAmbientStyle.CAMPFIRE,
                    phase = phase,
                    reducedMotion = true
                ).isEmpty()
            )
            assertTrue(
                resolveHearthAmbientParticles(
                    style = HearthAmbientStyle.GUILD,
                    phase = phase,
                    reducedMotion = true
                ).isEmpty()
            )
            assertTrue(
                resolveHearthAmbientParticles(
                    style = HearthAmbientStyle.GUILD,
                    phase = phase,
                    reducedMotion = false,
                    animateParticles = false
                ).isEmpty()
            )
        }
    }

    @Test
    fun guildCrewPlacementAndLighting_groundsShibasWithFacingVarietyAndWarmRoomTint() {
        val mapPlacement = resolveGuildCrewPlacement(GuildHallAnchorSlot.MAP_TABLE)
        val benchPlacement = resolveGuildCrewPlacement(GuildHallAnchorSlot.CRAFT_BENCH)
        val lanternPlacement = resolveGuildCrewPlacement(GuildHallAnchorSlot.LANTERN_SIDE)

        // At least one Shiba is horizontally flipped so guildmates face inward rather than sharing one stare
        assertFalse(benchPlacement.flipHorizontally)
        assertTrue(lanternPlacement.flipHorizontally)
        assertTrue(
            "Expected back-table Shiba to sit slightly smaller for room depth",
            mapPlacement.heightFraction < benchPlacement.heightFraction
        )

        // Lighting tint keeps the lantern-side Shiba warmer/brighter than the shaded left edge,
        // and gently dims all slots in Quiet Hall compared to Active Hall
        val activeLantern = resolveGuildCrewLightingTint(GuildHallAnchorSlot.LANTERN_SIDE, isActiveHall = true)
        val activeMap = resolveGuildCrewLightingTint(GuildHallAnchorSlot.MAP_TABLE, isActiveHall = true)
        val activeBench = resolveGuildCrewLightingTint(GuildHallAnchorSlot.CRAFT_BENCH, isActiveHall = true)
        val quietLantern = resolveGuildCrewLightingTint(GuildHallAnchorSlot.LANTERN_SIDE, isActiveHall = false)
        val quietBench = resolveGuildCrewLightingTint(GuildHallAnchorSlot.CRAFT_BENCH, isActiveHall = false)

        assertTrue(activeLantern.luminance() > activeMap.luminance())
        assertTrue(activeMap.luminance() > activeBench.luminance())
        assertTrue(activeLantern.luminance() > quietLantern.luminance())
        assertTrue(activeBench.luminance() > quietBench.luminance())
    }
}
