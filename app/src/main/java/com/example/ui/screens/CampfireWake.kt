package com.example.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
    private var rises by mutableIntStateOf(0)
    private var stirs by mutableIntStateOf(0)
    private var touches by mutableIntStateOf(0)

    fun stir() {
        isStirring = true
        isReadyToWake = false
        stirs++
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

    fun settle() {
        isStirring = false
        isReadyToWake = false
        isAwake = false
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
        reducedMotion: Boolean
    ) {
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
            if (!isAwake) return@LaunchedEffect
            delay(WAKE_LINGER_MS)
            settle()
        }
    }
}
