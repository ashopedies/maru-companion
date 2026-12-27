package com.example.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay

/** Something small Maru does of his own accord: [waitMs] of nothing, and then it for [lastsMs]. */
internal data class MaruIdleMoment(val waitMs: Long, val lastsMs: Long)

private fun between(from: Long, to: Long, at: Float): Long = from + ((to - from) * at).toLong()

/** Awake: a blink every 8 to 22 seconds, sometimes a slow contented one, and sometimes none for a good while. */
internal fun idleBlink(seed: Int, index: Int): MaruIdleMoment {
    val pace = scattered(index, seed + 1)
    val mood = scattered(index, seed + 2)
    return MaruIdleMoment(
        waitMs = if (index > 0 && mood < 0.2f) between(28_000, 50_000, pace) else between(8_000, 22_000, pace),
        lastsMs = if (mood > 0.82f) between(360, 460, pace) else between(140, 190, pace)
    )
}

/** Only just up, or nearly gone again: his eyes keep closing, and take their time about opening. */
internal fun drowsyBlink(seed: Int, index: Int): MaruIdleMoment = MaruIdleMoment(
    waitMs = between(1_600, 3_400, scattered(index, seed + 5)),
    lastsMs = between(420, 900, scattered(index, seed + 6))
)

/** Anything longer than this is not sleepiness. It is an opinion. */
internal const val UNIMPRESSED_MS = 3_200L

/**
 * Asleep: one eye opens after the first half minute or so, and then once every minute or three. Now and then he
 * keeps looking.
 */
internal fun idlePeek(seed: Int, index: Int): MaruIdleMoment {
    val pace = scattered(index, seed + 3)
    val isUnimpressed = index > 0 && scattered(index, seed + 4) < 0.2f
    return MaruIdleMoment(
        waitMs = if (index == 0) between(25_000, 50_000, pace) else between(70_000, 190_000, pace),
        lastsMs = if (isUnimpressed) between(UNIMPRESSED_MS, 4_600, pace) else between(1_300, 2_200, pace)
    )
}

/**
 * Plays [next] over and over through [onChange]. Anything in [restartKey] changing, such as a touch, starts the
 * wait again, so he never does it straight after the player did something. It stops when the app is not in front,
 * and in between nothing runs but one timer.
 */
@Composable
internal fun MaruIdleLifeEffect(
    enabled: Boolean,
    seed: Int,
    next: (seed: Int, index: Int) -> MaruIdleMoment,
    onChange: (isDoingIt: Boolean) -> Unit,
    restartKey: Any? = null
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isRunning = enabled && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val currentOnChange by rememberUpdatedState(onChange)
    val index = remember(seed) { intArrayOf(0) }
    LaunchedEffect(isRunning, seed, restartKey) {
        if (!isRunning) return@LaunchedEffect
        try {
            while (true) {
                val moment = next(seed, index[0])
                delay(moment.waitMs)
                index[0]++
                currentOnChange(true)
                delay(moment.lastsMs)
                currentOnChange(false)
            }
        } finally {
            currentOnChange(false)
        }
    }
}
