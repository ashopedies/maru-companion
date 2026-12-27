package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag

internal const val WAKE_DARKEN_MS = 250
internal const val WAKE_LIGHTEN_MS = 450
internal const val DOZE_DARKEN_MS = 420
internal const val DOZE_LIGHTEN_MS = 750

/** Leaves gently and is gone by the end. */
private val Darkening = CubicBezierEasing(0.40f, 0f, 0.70f, 1f)
/** Comes back quickly at first, as eyes do, and takes its time over the rest. */
private val Lightening = CubicBezierEasing(0.25f, 0.10f, 0.25f, 1f)

/** The dark of a room with the fire burnt low. */
private val HearthShadow = Color(0xFF1C110A)

/**
 * Sleeping and awake Maru are two different paintings, so one can't turn into the other. The room falls into shadow,
 * the painting changes while nothing can be seen, and the light comes back.
 *
 * [showsAsleep] is the painting that is up, which trails what Maru is really doing by the first half of that.
 */
@Stable
internal class CampfireSceneTransition(isAsleep: Boolean) {
    var showsAsleep by mutableStateOf(isAsleep)
        private set
    private val shadow = Animatable(0f)

    /** 0 is the painting as it is, 1 is complete darkness. Read it while drawing. */
    val darkness: Float get() = shadow.value

    /**
     * Runs to the end or until it is cancelled by a change of mind, which carries on from the light there is: no
     * jump, and never a change of painting in plain sight.
     */
    suspend fun moveTo(isAsleep: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) {
            showsAsleep = isAsleep
            shadow.snapTo(0f)
            return
        }
        if (showsAsleep != isAsleep) {
            val darkenMs = if (isAsleep) DOZE_DARKEN_MS else WAKE_DARKEN_MS
            shadow.animateTo(1f, tween((darkenMs * (1f - shadow.value)).toInt(), easing = Darkening))
            showsAsleep = isAsleep
            // The new painting is loaded and drawn in the dark, so a slow phone doesn't eat into the light coming back.
            repeat(2) { withFrameNanos { } }
        }
        if (shadow.value > 0f) {
            val lightenMs = if (isAsleep) DOZE_LIGHTEN_MS else WAKE_LIGHTEN_MS
            shadow.animateTo(0f, tween((lightenMs * shadow.value).toInt(), easing = Lightening))
        }
    }
}

/** Starts on the right painting. A different character or look, in [scene], is simply there, without a transition. */
@Composable
internal fun rememberCampfireSceneTransition(
    scene: Any,
    isAsleep: Boolean,
    reducedMotion: Boolean
): CampfireSceneTransition {
    val transition = remember(scene) { CampfireSceneTransition(isAsleep) }
    LaunchedEffect(transition, isAsleep, reducedMotion) { transition.moveTo(isAsleep, reducedMotion) }
    return transition
}

/** Goes over everything painted or glowing in the scene, and under anything that is part of the app. */
@Composable
internal fun CampfireSceneShadow(transition: CampfireSceneTransition) {
    Spacer(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val darkness = transition.darkness
                if (darkness > 0f) drawRect(HearthShadow, alpha = darkness.coerceAtMost(1f))
            }
            .testTag("campfire_scene_shadow")
    )
}
