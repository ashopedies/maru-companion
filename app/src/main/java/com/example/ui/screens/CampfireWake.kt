package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.example.ui.components.HearthHeroReactionState
import kotlinx.coroutines.delay

/** Two taps closer together than this are one tap. */
internal const val WAKE_DOUBLE_TAP_MS = 400L

/** How long after the first tap a second one still wakes him. */
internal const val WAKE_WINDOW_MS = 5_000L

/** He speaks once he can be seen again: the room is dark for [WAKE_DARKEN_MS] and then comes back. */
internal const val WAKE_SPEAKS_MS = WAKE_DARKEN_MS + 150L

/** How long he stays up after the player last did something with him. */
internal const val WAKE_LINGER_MS = 60_000L

/** The last part of that, in which his eyes are already closing. */
internal const val NODDING_OFF_MS = 14_000L

/** How long it takes him to be properly awake once he is up. */
internal const val GROGGY_MS = 9_000L

/** How long after being petted he still thinks about it. */
internal const val PET_MEMORY_MS = 20_000L

/** Leave him alone this long and he no longer counts your taps. */
internal const val TAP_MEMORY_MS = 45_000L

/**
 * The player waking Maru on purpose. It only changes how he looks and answers on this screen: it is never saved
 * and never reaches the visit director, so it acknowledges nothing and makes no history.
 */
@Stable
internal class CampfireWakeState {
    /** Up because the player insisted. */
    var isAwake by mutableStateOf(false)
        private set
    /** He has opened one eye and another tap will count. */
    var isStirring by mutableStateOf(false)
        private set
    var isReadyToWake by mutableStateOf(false)
        private set
    /** On his way up and still out of sight. Taps that land now were meant for the dog who was asleep. */
    var isRising by mutableStateOf(false)
        private set
    /** Up, and about to stop being up. Doing anything with him puts it off. */
    var isNoddingOff by mutableStateOf(false)
        private set
    private var isGroggy by mutableStateOf(false)
    /** Slow, heavy eyes, at either end of being awake. */
    val isDrowsy: Boolean get() = isNoddingOff || isGroggy
    /** Petted a moment ago, and he hasn't brought it up yet. */
    var wasJustPetted by mutableStateOf(false)
        private set
    private var hasRefused = false
    private var pets by mutableIntStateOf(0)
    private var rises by mutableIntStateOf(0)
    private var stirs by mutableIntStateOf(0)
    private var touches by mutableIntStateOf(0)

    fun stir() {
        hasRefused = false
        listenForAnother()
    }

    private fun listenForAnother() {
        isStirring = true
        isReadyToWake = false
        stirs++
    }

    /** Whether he turns this tap down: when he has been got up here before, or it [isLateNight]. Never twice running. */
    fun wouldRatherNot(isLateNight: Boolean): Boolean = !hasRefused && (rises > 0 || isLateNight)

    /** Not yet. The next tap gets him up. */
    fun refuse() {
        hasRefused = true
        listenForAnother()
    }

    fun wake() {
        isStirring = false
        isReadyToWake = false
        isAwake = true
        isRising = true
        rises++
        touches++
    }

    /** Anything the player does with him while he is up. */
    fun touch() {
        touches++
    }

    fun pet() {
        wasJustPetted = true
        pets++
        touch()
    }

    /** He has said something about it. Once is enough. */
    fun forgetPetting() {
        wasJustPetted = false
    }

    fun settle() {
        isStirring = false
        isReadyToWake = false
        isAwake = false
        isNoddingOff = false
        isGroggy = false
    }

    /**
     * The only clocks involved. All of them end with the screen.
     *
     * [isRestingByHimself] is false while real news has him up, which outranks anything done here.
     */
    @Composable
    fun Effects(
        isRestingByHimself: Boolean,
        tray: CampfireCompanionTrayState,
        reaction: HearthHeroReactionState,
        reducedMotion: Boolean,
        onDozedOff: () -> Unit
    ) {
        val currentOnDozedOff by rememberUpdatedState(onDozedOff)
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val isInFront = lifecycle.isAtLeast(Lifecycle.State.STARTED)
        LaunchedEffect(this, isRestingByHimself, isInFront) {
            if (!isRestingByHimself || !isInFront) settle()
        }
        LaunchedEffect(this, rises) {
            if (!isRising) return@LaunchedEffect
            if (!reducedMotion) delay(WAKE_SPEAKS_MS)
            tray.sayHeldBack()
            isRising = false
            isGroggy = isAwake
            delay(GROGGY_MS)
            isGroggy = false
        }
        LaunchedEffect(this, pets) {
            delay(PET_MEMORY_MS)
            forgetPetting()
        }
        LaunchedEffect(tray, tray.tapCount) {
            if (tray.tapCount == 0) return@LaunchedEffect
            delay(TAP_MEMORY_MS)
            tray.forgetTaps()
        }
        LaunchedEffect(this, stirs) {
            if (!isStirring) return@LaunchedEffect
            delay(WAKE_DOUBLE_TAP_MS)
            isReadyToWake = true
            delay(WAKE_WINDOW_MS - WAKE_DOUBLE_TAP_MS)
            isStirring = false
            isReadyToWake = false
            // The still peek does not close by itself.
            if (reducedMotion) reaction.closePeek()
        }
        LaunchedEffect(this, isAwake, touches, tray.revealRequests) {
            isNoddingOff = false
            if (!isAwake) return@LaunchedEffect
            delay(WAKE_LINGER_MS - NODDING_OFF_MS)
            isNoddingOff = true
            delay(NODDING_OFF_MS)
            settle()
            currentOnDozedOff()
        }
    }
}
