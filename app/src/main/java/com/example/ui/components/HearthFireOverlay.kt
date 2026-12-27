package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private const val STILL_PULSE = 0.35f
/** The glow drops quickly outside the fireplace, then fades to nothing. */
private const val GLOW_SHOULDER = 0.45f
private const val GLOW_SHOULDER_STRENGTH = 0.35f

/** How strong the firelight is at its brightest point. [pulse] and [flare] run from 0 to 1. */
internal fun hearthGlowAlpha(isRoomActive: Boolean, pulse: Float, flare: Float): Float =
    (if (isRoomActive) 0.12f + 0.14f * pulse else 0.10f + 0.11f * pulse) + 0.14f * flare.coerceIn(0f, 1f)

/** What is left of the glow at [distance] from the fire, where 1 is its edge. */
internal fun hearthGlowFalloff(distance: Float): Float = when {
    distance >= 1f -> 0f
    distance <= GLOW_SHOULDER -> 1f - (1f - GLOW_SHOULDER_STRENGTH) * (distance / GLOW_SHOULDER)
    else -> GLOW_SHOULDER_STRENGTH * (1f - distance) / (1f - GLOW_SHOULDER)
}

/**
 * Flickering light and a few sparks over the painted Campfire fire. Both stay where the painting has fire, so
 * nothing glows on Maru or drifts across stone. Without motion only a calm, still glow is left.
 *
 * The animation is read while drawing, so a flicker never recomposes the scene.
 */
@Composable
internal fun HearthFireOverlay(
    fire: HearthFire,
    reducedMotion: Boolean,
    isActive: Boolean,
    isRoomActive: Boolean,
    flareIntensity: Float,
    modifier: Modifier = Modifier,
    horizontalBias: Float = 0f,
    verticalBias: Float = 0f
) {
    var phase: State<Float>? = null
    var pulse: State<Float>? = null
    if (!reducedMotion && isActive && !LocalInspectionMode.current) {
        val transition = rememberInfiniteTransition(label = "hearth_fire")
        phase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(5_400, easing = LinearEasing), RepeatMode.Restart),
            label = "ember_phase"
        )
        pulse = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2_200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "fire_pulse"
        )
    }
    val currentPhase = phase
    val currentPulse = pulse
    val flare by rememberUpdatedState(flareIntensity.coerceIn(0f, 1f))

    Spacer(
        modifier = modifier.drawWithCache {
            if (size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawBehind { }
            val frame = HearthArtFrame.crop(size, fire.aspectRatio, horizontalBias, verticalBias)
            val center = frame.at(fire.centerX, fire.centerY)
            val radius = frame.width * fire.glowRadius
            val glow = Brush.radialGradient(
                0f to Color(0xFFFFC966),
                GLOW_SHOULDER to Color(0xFFF08A34).copy(alpha = GLOW_SHOULDER_STRENGTH),
                1f to Color(0xFFE86E1C).copy(alpha = 0f),
                center = center,
                radius = radius
            )
            val goldSpark = sparkBrush(Color(0xFFFFB84A))
            val orangeSpark = sparkBrush(Color(0xFFFF862B))
            val emberArea = fire.emberArea
            val emberBounds = emberArea?.let(frame::area)

            onDrawBehind {
                val now = currentPhase?.value
                val livePulse = if (now == null || currentPulse == null) {
                    STILL_PULSE
                } else {
                    0.76f * currentPulse.value + 0.24f * (0.5f + 0.5f * sin(now * 6.0 * PI).toFloat())
                }
                drawCircle(glow, radius, center, alpha = hearthGlowAlpha(isRoomActive, livePulse, flare))

                if (now == null || emberBounds == null) return@onDrawBehind
                clipRect(emberBounds.left, emberBounds.top, emberBounds.right, emberBounds.bottom) {
                    resolveHearthAmbientParticles(
                        style = HearthAmbientStyle.CAMPFIRE,
                        phase = now,
                        reducedMotion = false,
                        emberArea = emberArea,
                        isRoomActive = isRoomActive,
                        flareIntensity = flare
                    ).forEach { ember ->
                        val at = frame.at(ember.xFraction, ember.yFraction)
                        val sparkRadius = ember.radiusDp.dp.toPx() * 2f
                        withTransform({
                            translate(at.x, at.y)
                            scale(sparkRadius, sparkRadius, Offset.Zero)
                        }) {
                            drawCircle(
                                brush = if (ember.isGoldTint) goldSpark else orangeSpark,
                                radius = 1f,
                                center = Offset.Zero,
                                alpha = ember.alpha
                            )
                        }
                    }
                }
            }
        }
    )
}

/** A bright point with a soft edge, one pixel in radius so it can be scaled to any spark. */
private fun sparkBrush(tint: Color): Brush = Brush.radialGradient(
    0f to Color(0xFFFFF7D8),
    0.45f to tint.copy(alpha = 0.65f),
    1f to tint.copy(alpha = 0f),
    center = Offset.Zero,
    radius = 1f
)
