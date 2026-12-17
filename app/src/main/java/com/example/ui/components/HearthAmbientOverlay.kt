package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight atmospheric style modes for [HearthAmbientOverlay], complementing
 * static painterly Campfire and Guild illustrations without altering their art style.
 */
enum class HearthAmbientStyle {
    /** Soft warm radial hearth glow + a few slow, delicate rising ember specks. */
    CAMPFIRE,

    /** Subtle warm hearth/lantern glow + slow drifting warm dust/light motes. */
    GUILD
}

@Immutable
internal data class HearthAmbientParticle(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val alpha: Float,
    val isGoldTint: Boolean
)

private data class CampfireEmberSeed(
    val xOffsetFraction: Float,
    val yStartOffsetFraction: Float,
    val riseFraction: Float,
    val phaseOffset: Float,
    val swayFraction: Float,
    val radiusDp: Float,
    val isGoldTint: Boolean
)

private data class GuildDustMoteSeed(
    val baseXFraction: Float,
    val baseYFraction: Float,
    val driftXFraction: Float,
    val driftYFraction: Float,
    val phaseOffset: Float,
    val radiusDp: Float
)

private val CAMPFIRE_EMBER_SEEDS = listOf(
    CampfireEmberSeed(-0.028f, 0.14f, 0.24f, 0.04f, 0.009f, 2.4f, isGoldTint = true),
    CampfireEmberSeed(-0.008f, 0.16f, 0.28f, 0.26f, -0.010f, 2.8f, isGoldTint = false),
    CampfireEmberSeed(0.012f, 0.13f, 0.22f, 0.48f, 0.008f, 2.1f, isGoldTint = true),
    CampfireEmberSeed(0.026f, 0.15f, 0.26f, 0.69f, -0.009f, 2.5f, isGoldTint = false),
    CampfireEmberSeed(0.002f, 0.12f, 0.20f, 0.87f, 0.007f, 2.0f, isGoldTint = true)
)

private val GUILD_DUST_MOTE_SEEDS = listOf(
    GuildDustMoteSeed(0.22f, 0.34f, 0.016f, -0.045f, 0.05f, 2.2f),
    GuildDustMoteSeed(0.38f, 0.28f, -0.014f, -0.038f, 0.22f, 1.9f),
    GuildDustMoteSeed(0.54f, 0.36f, 0.015f, -0.042f, 0.41f, 2.4f),
    GuildDustMoteSeed(0.70f, 0.30f, -0.013f, -0.036f, 0.59f, 2.0f),
    GuildDustMoteSeed(0.84f, 0.44f, 0.012f, -0.040f, 0.76f, 2.3f),
    GuildDustMoteSeed(0.46f, 0.48f, -0.011f, -0.032f, 0.91f, 1.8f)
)

/**
 * Pure deterministic particle resolver for [HearthAmbientOverlay].
 * Returns an empty list whenever [reducedMotion] is enabled or [animateParticles] is false
 * so reduced-motion mode renders strictly the static warm glow with zero particle motion.
 */
internal fun resolveHearthAmbientParticles(
    style: HearthAmbientStyle,
    phase: Float,
    reducedMotion: Boolean,
    animateParticles: Boolean = !reducedMotion,
    originXFraction: Float = 0.42f,
    originYFraction: Float = 0.46f,
    isRoomActive: Boolean = true,
    flareIntensity: Float = 0f
): List<HearthAmbientParticle> {
    if (reducedMotion || !animateParticles) return emptyList()
    val clampedPhase = ((phase % 1f) + 1f) % 1f
    val clampedFlare = flareIntensity.coerceIn(0f, 1f)

    return when (style) {
        HearthAmbientStyle.CAMPFIRE -> {
            val baseIntensity = (if (isRoomActive) 0.62f else 0.46f) + 0.28f * clampedFlare
            CAMPFIRE_EMBER_SEEDS.mapNotNull { seed ->
                val t = (clampedPhase + seed.phaseOffset) % 1f
                val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
                val alpha = (baseIntensity * fade).coerceIn(0f, 0.88f)
                if (alpha <= 0.02f) return@mapNotNull null
                val sway = seed.swayFraction * sin((t * 2.0 + seed.phaseOffset) * PI).toFloat()
                val x = (originXFraction + seed.xOffsetFraction + sway).coerceIn(0.05f, 0.95f)
                val y = (originYFraction + seed.yStartOffsetFraction - seed.riseFraction * t).coerceIn(0.06f, 0.94f)
                val radius = seed.radiusDp * (1.06f - 0.34f * t) * (1f + 0.14f * clampedFlare)
                HearthAmbientParticle(
                    xFraction = x,
                    yFraction = y,
                    radiusDp = radius,
                    alpha = alpha,
                    isGoldTint = seed.isGoldTint
                )
            }
        }

        HearthAmbientStyle.GUILD -> {
            val baseIntensity = (if (isRoomActive) 0.34f else 0.20f) + 0.16f * clampedFlare
            GUILD_DUST_MOTE_SEEDS.mapNotNull { seed ->
                val t = (clampedPhase + seed.phaseOffset) % 1f
                val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
                val alpha = (baseIntensity * fade).coerceIn(0f, 0.56f)
                if (alpha <= 0.015f) return@mapNotNull null
                val swayX = seed.driftXFraction * sin((t * 1.5 + seed.phaseOffset) * PI).toFloat()
                val x = (seed.baseXFraction + swayX).coerceIn(0.06f, 0.94f)
                val y = (seed.baseYFraction + seed.driftYFraction * t).coerceIn(0.08f, 0.90f)
                HearthAmbientParticle(
                    xFraction = x,
                    yFraction = y,
                    radiusDp = seed.radiusDp * (0.95f + 0.15f * fade),
                    alpha = alpha,
                    isGoldTint = true
                )
            }
        }
    }
}

/**
 * Lightweight, reusable atmospheric overlay designed to sit over static Campfire and Guild
 * artwork without altering their painterly style:
 * - [HearthAmbientStyle.CAMPFIRE]: soft warm radial glow near the fire + slow, delicate rising embers.
 * - [HearthAmbientStyle.GUILD]: subtle warm hearth/lantern glow + slow drifting warm dust/light motes.
 *
 * When [reducedMotion] is true (or [isActive] is false / preview inspection mode), no infinite
 * transition is allocated: only the calm static warm glow is rendered with zero particle motion.
 */
@Composable
fun HearthAmbientOverlay(
    style: HearthAmbientStyle,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    isActive: Boolean = true,
    isRoomActive: Boolean = true,
    glowCenterXFraction: Float = 0.42f,
    glowCenterYFraction: Float = 0.45f,
    flareIntensity: Float = 0f
) {
    val animateParticles = !reducedMotion && isActive && !LocalInspectionMode.current
    val particlePhase: Float
    val glowPulse: Float

    if (animateParticles) {
        val transition = rememberInfiniteTransition(label = "hearth_ambient_${style.name.lowercase()}")
        val particleDurationMs = when (style) {
            HearthAmbientStyle.CAMPFIRE -> 9_400
            HearthAmbientStyle.GUILD -> 12_200
        }
        val animatedPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = particleDurationMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambient_particle_phase"
        )
        val animatedPulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ambient_glow_pulse"
        )
        particlePhase = animatedPhase
        glowPulse = animatedPulse
    } else {
        particlePhase = 0f
        glowPulse = 0.5f
    }

    val clampedFlare = flareIntensity.coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (style) {
            HearthAmbientStyle.CAMPFIRE -> {
                val fireCenter = Offset(x = w * glowCenterXFraction, y = h * glowCenterYFraction)
                val fireRadius = maxOf(w, h) * (0.28f + 0.08f * clampedFlare) * (0.95f + 0.08f * glowPulse)
                val fireAlpha = (
                    (if (isRoomActive) 0.11f else 0.085f) +
                        0.045f * glowPulse +
                        0.15f * clampedFlare
                    ).coerceIn(0f, 0.34f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFC570).copy(alpha = fireAlpha),
                            Color(0xFFE06B22).copy(alpha = fireAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = fireCenter,
                        radius = fireRadius
                    ),
                    radius = fireRadius,
                    center = fireCenter,
                    blendMode = BlendMode.Screen
                )
            }

            HearthAmbientStyle.GUILD -> {
                // Soft warm glow near the stone fireplace
                val hearthCenter = Offset(x = w * glowCenterXFraction, y = h * glowCenterYFraction)
                val hearthRadius = maxOf(w, h) * (0.20f + 0.05f * clampedFlare) * (0.96f + 0.06f * glowPulse)
                val hearthAlpha = (
                    (if (isRoomActive) 0.11f else 0.06f) +
                        0.03f * glowPulse +
                        0.10f * clampedFlare
                    ).coerceIn(0f, 0.26f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFD082).copy(alpha = hearthAlpha),
                            Color(0xFFE07428).copy(alpha = hearthAlpha * 0.42f),
                            Color.Transparent
                        ),
                        center = hearthCenter,
                        radius = hearthRadius
                    ),
                    radius = hearthRadius,
                    center = hearthCenter,
                    blendMode = BlendMode.Screen
                )

                // Soft warm glow around the tabletop brass lantern on the right
                val lanternCenter = Offset(x = w * 0.91f, y = h * 0.65f)
                val lanternRadius = maxOf(w, h) * (0.14f + 0.04f * clampedFlare) * (0.96f + 0.06f * (1f - glowPulse))
                val lanternAlpha = (
                    (if (isRoomActive) 0.12f else 0.07f) +
                        0.025f * (1f - glowPulse) +
                        0.09f * clampedFlare
                    ).coerceIn(0f, 0.26f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFE6A8).copy(alpha = lanternAlpha),
                            Color(0xFFE8A44C).copy(alpha = lanternAlpha * 0.40f),
                            Color.Transparent
                        ),
                        center = lanternCenter,
                        radius = lanternRadius
                    ),
                    radius = lanternRadius,
                    center = lanternCenter,
                    blendMode = BlendMode.Screen
                )
            }
        }

        val particles = resolveHearthAmbientParticles(
            style = style,
            phase = particlePhase,
            reducedMotion = reducedMotion,
            animateParticles = animateParticles,
            originXFraction = glowCenterXFraction,
            originYFraction = glowCenterYFraction,
            isRoomActive = isRoomActive,
            flareIntensity = clampedFlare
        )

        particles.forEach { particle ->
            val center = Offset(x = w * particle.xFraction, y = h * particle.yFraction)
            val radiusPx = particle.radiusDp.dp.toPx().coerceAtLeast(1.2f)
            when (style) {
                HearthAmbientStyle.CAMPFIRE -> {
                    val haloColor = if (particle.isGoldTint) Color(0xFFFFB84A) else Color(0xFFFF8E32)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                haloColor.copy(alpha = (0.36f * particle.alpha).coerceIn(0f, 0.44f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 1.65f
                        ),
                        radius = radiusPx * 1.65f,
                        center = center,
                        blendMode = BlendMode.Screen
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFF4CC).copy(alpha = (0.86f * particle.alpha).coerceIn(0f, 0.90f)),
                                Color(0xFFFFBF5A).copy(alpha = (0.45f * particle.alpha).coerceIn(0f, 0.52f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 0.78f
                        ),
                        radius = radiusPx * 0.78f,
                        center = center,
                        blendMode = BlendMode.Screen
                    )
                }

                HearthAmbientStyle.GUILD -> {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFEBB8).copy(alpha = particle.alpha),
                                Color(0xFFE8A44C).copy(alpha = particle.alpha * 0.35f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 1.75f
                        ),
                        radius = radiusPx * 1.75f,
                        center = center,
                        blendMode = BlendMode.Screen
                    )
                }
            }
        }
    }
}
