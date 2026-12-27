package com.example.ui.screens

import androidx.compose.runtime.MonotonicFrameClock
import kotlin.math.abs
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CampfireSceneTransitionTest {

    private class TestFrameClock : MonotonicFrameClock {
        private var frameTimeNanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            delay(16L)
            frameTimeNanos += 16_000_000L
            return onFrame(frameTimeNanos)
        }
    }

    private data class Seen(val darkness: Float, val showsAsleep: Boolean)

    private val seen = mutableListOf<Seen>()

    private fun TestScope.move(transition: CampfireSceneTransition, isAsleep: Boolean, reducedMotion: Boolean = false): Job =
        launch(TestFrameClock()) { transition.moveTo(isAsleep, reducedMotion) }

    private fun TestScope.watch(transition: CampfireSceneTransition, ms: Int) = repeat(ms / 4) {
        advanceTimeBy(4)
        seen += Seen(transition.darkness, transition.showsAsleep)
    }

    /** Never a change of painting that can be seen, and never a flash. */
    private fun assertSmooth() = seen.zipWithNext().forEachIndexed { i, (before, after) ->
        assertTrue("step $i: $before to $after", abs(after.darkness - before.darkness) < 0.2f)
        if (before.showsAsleep != after.showsAsleep) assertEquals("step $i", 1f, after.darkness, 0f)
    }

    private fun changes() = seen.zipWithNext().count { (a, b) -> a.showsAsleep != b.showsAsleep }

    @Test
    fun waking_isDarkAfterAQuarterSecond_andDoneAfterThreeQuarters() = runTest {
        val transition = CampfireSceneTransition(isAsleep = true)
        move(transition, isAsleep = false)
        watch(transition, 1_000)
        assertSmooth()
        assertEquals(1, changes())
        val darkAt = seen.indexOfFirst { it.darkness == 1f } * 4
        val doneAt = seen.indexOfLast { it.darkness > 0f } * 4
        assertTrue("dark at $darkAt", darkAt in WAKE_DARKEN_MS..WAKE_DARKEN_MS + 40)
        assertTrue("done at $doneAt", doneAt in 700..800)
    }

    @Test
    fun dozingOff_isSlower() = runTest {
        val transition = CampfireSceneTransition(isAsleep = false)
        move(transition, isAsleep = true)
        watch(transition, 1_500)
        assertSmooth()
        val doneAt = seen.indexOfLast { it.darkness > 0f } * 4
        assertTrue("done at $doneAt", doneAt in 1_170..1_290)
        assertTrue(transition.showsAsleep)
    }

    @Test
    fun aChangeOfMind_atAnyMoment_neverFlashes_andEndsWhereItShould() {
        for (first in 20..760 step 37) for (second in listOf(16, 120, 400)) {
            seen.clear()
            runTest {
                val transition = CampfireSceneTransition(isAsleep = true)
                val waking = move(transition, isAsleep = false)
                watch(transition, first)
                waking.cancel()
                val dozing = move(transition, isAsleep = true)
                watch(transition, second)
                dozing.cancel()
                move(transition, isAsleep = false)
                watch(transition, 1_600)
                assertEquals("interrupted at $first and $second", Seen(0f, false), seen.last())
            }
            assertSmooth()
        }
    }

    @Test
    fun turningBackBeforeItIsDark_neverChangesThePainting() = runTest {
        val transition = CampfireSceneTransition(isAsleep = true)
        val waking = move(transition, isAsleep = false)
        watch(transition, 140)
        waking.cancel()
        move(transition, isAsleep = true)
        watch(transition, 1_000)
        assertSmooth()
        assertEquals(0, changes())
        assertEquals(0f, seen.last().darkness, 0f)
    }

    @Test
    fun reducedMotion_simplyChangesThePainting() = runTest {
        val transition = CampfireSceneTransition(isAsleep = true)
        move(transition, isAsleep = false, reducedMotion = true)
        watch(transition, 100)
        assertTrue(seen.all { it.darkness == 0f })
        assertEquals(false, transition.showsAsleep)
    }
}
