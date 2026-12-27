package com.example.ui.components

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val STILL_FIRELIGHT = 0.35f
/** The glow drops quickly outside the fireplace, then fades to nothing. */
private const val GLOW_SHOULDER = 0.45f
private const val GLOW_SHOULDER_STRENGTH = 0.35f
/** Firelight needs no more than about 20 pictures a second. */
private const val CLOCK_GAP_MS = 34L

/** How strong the firelight is at its brightest point. [pulse] and [flare] run from 0 to 1. */
internal fun hearthGlowAlpha(isRoomActive: Boolean, pulse: Float, flare: Float): Float =
    (if (isRoomActive) 0.05f + 0.21f * pulse else 0.04f + 0.17f * pulse) + 0.14f * flare.coerceIn(0f, 1f)

/**
 * How far the fire sinks below the way it is painted when it burns low. The painted flames are nearly as bright as
 * a screen gets, so most of what can be seen of a flicker is this half of it.
 */
internal fun hearthEbbAlpha(firelight: Float, flare: Float): Float =
    0.26f * ((0.55f - firelight) / 0.55f).coerceIn(0f, 1f) * (1f - flare.coerceIn(0f, 1f))

/** Of the glow's radius, so that it never darkens Maru. */
internal const val EBB_REACH = 0.72f

/** What is left of the glow at [distance] from the fire, where 1 is its edge. */
internal fun hearthGlowFalloff(distance: Float): Float = when {
    distance >= 1f -> 0f
    distance <= GLOW_SHOULDER -> 1f - (1f - GLOW_SHOULDER_STRENGTH) * (distance / GLOW_SHOULDER)
    else -> GLOW_SHOULDER_STRENGTH * (1f - distance) / (1f - GLOW_SHOULDER)
}

/** Seconds the fire has been burning in view. Stands still, and costs nothing, while [isRunning] is false. */
@Composable
private fun rememberHearthClock(isRunning: Boolean): State<Float> {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isRunning) {
        if (!isRunning) return@LaunchedEffect
        var last = withInfiniteAnimationFrameMillis { it }
        while (true) {
            delay(CLOCK_GAP_MS)
            val now = withInfiniteAnimationFrameMillis { it }
            // Time spent in the background is not caught up on.
            seconds.floatValue += (now - last).coerceIn(0L, 100L) / 1000f
            last = now
        }
    }
    return seconds
}

/**
 * Living light over the painted Campfire: the fire, the stone it lights, the candles and lanterns, and a rare
 * spark. Everything stays where the painting has a flame, so nothing glows on Maru or drifts across stone.
 *
 * The light multiplies what is painted instead of lying on top of it, so dark lines stay dark and there is no haze.
 * (Before Android 9 it is a plain faint tint.) With [reducedMotion] only a calm, still glow is left.
 *
 * The clock and [flare] are read while drawing, so a flicker never recomposes the scene.
 */
@Composable
internal fun HearthFireOverlay(
    fire: HearthFire,
    reducedMotion: Boolean,
    isMoving: Boolean,
    isRoomActive: Boolean,
    flare: () -> Float,
    stokes: Int,
    modifier: Modifier = Modifier,
    horizontalBias: Float = 0f,
    verticalBias: Float = 0f
) {
    val clock = rememberHearthClock(isRunning = isMoving && !reducedMotion)
    val currentFlare by rememberUpdatedState(flare)
    var stokedAt by remember { mutableStateOf<Float?>(null) }
    // Coming back to the fire is not poking it.
    val seenStokes = remember { intArrayOf(stokes) }
    LaunchedEffect(stokes) {
        if (stokes > seenStokes[0]) stokedAt = clock.value
        seenStokes[0] = stokes
    }

    Spacer(
        // Its own layer, so a flicker does not record the paintings again.
        modifier = modifier.graphicsLayer().drawWithCache {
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
            val lick = softBrush(Color(0xFFFFE0A0), Color(0xFFFFB050))
            val ebbing = softBrush(Color(0xFF2A1408), Color(0xFF2A1408))
            val warmStone = softBrush(Color(0xFFFFC07A), Color(0xFFFFA050))
            val candle = softBrush(Color(0xFFFFE6B0), Color(0xFFFFC870))
            val goldSpark = softBrush(Color(0xFFFFF7D8), Color(0xFFFFB84A))
            val orangeSpark = softBrush(Color(0xFFFFF7D8), Color(0xFFFF862B))
            val emberBounds = fire.emberArea?.let(frame::area)

            onDrawBehind {
                val flaring = currentFlare().coerceIn(0f, 1f)
                if (reducedMotion) {
                    drawCircle(
                        glow, radius, center,
                        alpha = hearthGlowAlpha(isRoomActive, STILL_FIRELIGHT, flaring), blendMode = BlendMode.Overlay
                    )
                    return@onDrawBehind
                }

                fun soft(brush: Brush, at: Offset, spread: Float, alpha: Float, blendMode: BlendMode = BlendMode.Overlay) =
                    withTransform({
                        translate(at.x, at.y)
                        scale(spread, spread, Offset.Zero)
                    }) {
                        drawCircle(brush, 1f, Offset.Zero, alpha = alpha.coerceIn(0f, 1f), blendMode = blendMode)
                    }

                val seconds = clock.value
                val firelight = firelightAt(seconds)
                val ebb = hearthEbbAlpha(firelight, flaring)
                if (ebb > 0f) soft(ebbing, center, radius * EBB_REACH, ebb, BlendMode.SrcOver)
                drawCircle(
                    glow, radius, center,
                    alpha = hearthGlowAlpha(isRoomActive, firelight, flaring), blendMode = BlendMode.Overlay
                )
                for (side in 0..1) {
                    val offset = radius * (if (side == 0) -0.12f else 0.12f)
                    soft(lick, center.copy(x = center.x + offset), radius * 0.30f, 0.36f * flameLickAt(seconds, side) + 0.20f * flaring)
                }
                fire.arch?.let {
                    soft(warmStone, frame.at(it.x, it.y), frame.width * it.radius, it.strength * (stoneWarmthAt(seconds) + 0.5f * flaring))
                }
                fire.lights.forEachIndexed { i, light ->
                    soft(candle, frame.at(light.x, light.y), frame.width * light.radius, light.strength * candlelightAt(seconds, i))
                }

                if (emberBounds == null) return@onDrawBehind
                val embers = hearthEmbersAt(seconds, fire.emberArea, stokedAt)
                if (embers.isEmpty()) return@onDrawBehind
                clipRect(emberBounds.left, emberBounds.top, emberBounds.right, emberBounds.bottom) {
                    embers.forEach { ember ->
                        soft(
                            brush = if (ember.isGoldTint) goldSpark else orangeSpark,
                            at = frame.at(ember.x, ember.y),
                            spread = ember.radiusDp.dp.toPx() * 2f,
                            alpha = ember.alpha * (if (isRoomActive) 1f else 0.85f),
                            blendMode = BlendMode.SrcOver
                        )
                    }
                }
            }
        }
    )
}

/** A light with a soft edge, one pixel in radius so it can be scaled to any size. */
private fun softBrush(core: Color, edge: Color): Brush = Brush.radialGradient(
    0f to core,
    0.45f to edge.copy(alpha = 0.65f),
    1f to edge.copy(alpha = 0f),
    center = Offset.Zero,
    radius = 1f
)
