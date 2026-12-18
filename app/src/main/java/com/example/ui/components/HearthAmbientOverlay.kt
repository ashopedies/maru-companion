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
    val radiusDp: Float,
    val isGoldTint: Boolean
)

// 12 staggered campfire embers rising from the hearth flames into the darker chimney & tavern air.
private val CAMPFIRE_EMBER_SEEDS = listOf(
    CampfireEmberSeed(-0.095f, 0.14f, 0.36f, 0.02f, 0.022f, 2.5f, isGoldTint = true),
    CampfireEmberSeed(-0.062f, 0.10f, 0.44f, 0.10f, -0.026f, 3.2f, isGoldTint = false),
    CampfireEmberSeed(-0.030f, 0.16f, 0.48f, 0.18f, 0.028f, 2.3f, isGoldTint = true),
    CampfireEmberSeed(-0.004f, 0.08f, 0.42f, 0.27f, -0.020f, 3.5f, isGoldTint = false),
    CampfireEmberSeed(0.026f, 0.15f, 0.50f, 0.35f, 0.032f, 2.6f, isGoldTint = true),
    CampfireEmberSeed(0.058f, 0.11f, 0.38f, 0.43f, -0.024f, 2.9f, isGoldTint = false),
    CampfireEmberSeed(0.092f, 0.13f, 0.34f, 0.52f, 0.018f, 2.2f, isGoldTint = true),
    CampfireEmberSeed(-0.078f, 0.06f, 0.40f, 0.60f, 0.030f, 2.8f, isGoldTint = false),
    CampfireEmberSeed(-0.018f, 0.17f, 0.52f, 0.68f, -0.034f, 3.1f, isGoldTint = true),
    CampfireEmberSeed(0.042f, 0.07f, 0.45f, 0.77f, 0.024f, 2.4f, isGoldTint = false),
    CampfireEmberSeed(-0.046f, 0.12f, 0.37f, 0.85f, -0.022f, 2.7f, isGoldTint = true),
    CampfireEmberSeed(0.074f, 0.09f, 0.41f, 0.93f, -0.026f, 2.1f, isGoldTint = false)
)

// 12 staggered warm hearth embers & drifting tavern dust motes across the fireplace and table lantern.
private val GUILD_DUST_MOTE_SEEDS = listOf(
    // Gentle rising embers near the stone fireplace (x ~ 0.36..0.48)
    GuildDustMoteSeed(0.37f, 0.52f, 0.024f, -0.24f, 0.04f, 2.7f, isGoldTint = false),
    GuildDustMoteSeed(0.41f, 0.49f, -0.026f, -0.27f, 0.21f, 3.1f, isGoldTint = false),
    GuildDustMoteSeed(0.45f, 0.54f, 0.022f, -0.25f, 0.46f, 2.5f, isGoldTint = false),
    GuildDustMoteSeed(0.39f, 0.46f, -0.020f, -0.22f, 0.67f, 2.9f, isGoldTint = false),
    GuildDustMoteSeed(0.47f, 0.50f, 0.025f, -0.23f, 0.84f, 2.4f, isGoldTint = false),
    // Slow drifting warm tavern dust motes illuminated by firelight & table lantern
    GuildDustMoteSeed(0.18f, 0.44f, 0.034f, -0.17f, 0.12f, 2.4f, isGoldTint = true),
    GuildDustMoteSeed(0.28f, 0.36f, -0.030f, -0.15f, 0.30f, 2.8f, isGoldTint = true),
    GuildDustMoteSeed(0.56f, 0.40f, 0.036f, -0.18f, 0.38f, 2.6f, isGoldTint = true),
    GuildDustMoteSeed(0.67f, 0.58f, -0.032f, -0.20f, 0.55f, 3.0f, isGoldTint = true),
    GuildDustMoteSeed(0.75f, 0.68f, 0.028f, -0.22f, 0.63f, 2.7f, isGoldTint = true),
    GuildDustMoteSeed(0.83f, 0.56f, -0.028f, -0.19f, 0.76f, 2.5f, isGoldTint = true),
    GuildDustMoteSeed(0.72f, 0.34f, 0.032f, -0.16f, 0.92f, 2.3f, isGoldTint = true)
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
            val baseIntensity = (if (isRoomActive) 0.90f else 0.76f) + 0.12f * clampedFlare
            CAMPFIRE_EMBER_SEEDS.mapNotNull { seed ->
                val t = (clampedPhase + seed.phaseOffset) % 1f
                val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
                val alpha = (baseIntensity * fade).coerceIn(0f, 0.96f)
                if (alpha <= 0.02f) return@mapNotNull null
                val sway = seed.swayFraction * sin((t * 2.2 + seed.phaseOffset) * PI).toFloat()
                val x = (originXFraction + seed.xOffsetFraction + sway).coerceIn(0.05f, 0.95f)
                val y = (originYFraction + seed.yStartOffsetFraction - seed.riseFraction * t).coerceIn(0.06f, 0.94f)
                val radius = seed.radiusDp * (1.10f - 0.34f * t) * (1f + 0.14f * clampedFlare)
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
            val baseIntensity = (if (isRoomActive) 0.84f else 0.64f) + 0.16f * clampedFlare
            GUILD_DUST_MOTE_SEEDS.mapNotNull { seed ->
                val t = (clampedPhase + seed.phaseOffset) % 1f
                val fade = sin(t * PI).toFloat().coerceIn(0f, 1f)
                val alpha = (baseIntensity * fade).coerceIn(0f, 0.92f)
                if (alpha <= 0.015f) return@mapNotNull null
                val swayX = seed.driftXFraction * sin((t * 1.8 + seed.phaseOffset) * PI).toFloat()
                val x = (seed.baseXFraction + swayX).coerceIn(0.06f, 0.94f)
                val y = (seed.baseYFraction + seed.driftYFraction * t).coerceIn(0.08f, 0.90f)
                HearthAmbientParticle(
                    xFraction = x,
                    yFraction = y,
                    radiusDp = seed.radiusDp * (0.94f + 0.20f * fade),
                    alpha = alpha,
                    isGoldTint = seed.isGoldTint
                )
            }
        }
    }
}

/**
 * Lightweight, reusable atmospheric overlay designed to sit over static Campfire and Guild
 * artwork without altering their painterly style:
 * - [HearthAmbientStyle.CAMPFIRE]: pulsing warm radial fire glow + slow rising ember specks.
 * - [HearthAmbientStyle.GUILD]: pulsing warm fireplace & table lantern glows + slow drifting dust motes/embers.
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
    flareIntensity: Float = 0f,
    lanternCenterXFraction: Float = 0.76f,
    lanternCenterYFraction: Float = 0.71f
) {
    val animateParticles = !reducedMotion && isActive && !LocalInspectionMode.current
    val particlePhase: Float
    val glowPulse: Float

    if (animateParticles) {
        val transition = rememberInfiniteTransition(label = "hearth_ambient_${style.name.lowercase()}")
        val particleDurationMs = when (style) {
            HearthAmbientStyle.CAMPFIRE -> 5_400
            HearthAmbientStyle.GUILD -> 7_000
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
                animation = tween(durationMillis = 2_200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "ambient_glow_pulse"
        )
        particlePhase = animatedPhase
        glowPulse = animatedPulse
    } else {
        particlePhase = 0f
        glowPulse = 0.35f
    }

    val clampedFlare = flareIntensity.coerceIn(0f, 1f)
    // Subtle organic fire flicker layered over the smooth pulse (zero when paused or reducedMotion)
    val organicFlicker = if (animateParticles) {
        (0.5f + 0.5f * sin(particlePhase * 6.0 * PI).toFloat())
    } else {
        0f
    }
    val livePulse = if (animateParticles) {
        (0.76f * glowPulse + 0.24f * organicFlicker).coerceIn(0f, 1f)
    } else {
        glowPulse
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        when (style) {
            HearthAmbientStyle.CAMPFIRE -> {
                val fireCenter = Offset(x = w * glowCenterXFraction, y = h * glowCenterYFraction)
                val fireRadius = maxOf(w, h) * (0.34f + 0.08f * clampedFlare) * (0.88f + 0.20f * livePulse)
                val fireAlpha = (
                    (if (isRoomActive) 0.14f else 0.11f) +
                        (if (isRoomActive) 0.20f else 0.15f) * livePulse +
                        0.16f * clampedFlare
                    ).coerceIn(0f, 0.48f)
                // Warm outer hearth bloom (SrcOver for consistent visibility across all Android GPUs)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFC966).copy(alpha = fireAlpha),
                            Color(0xFFE86E1C).copy(alpha = fireAlpha * 0.48f),
                            Color.Transparent
                        ),
                        center = fireCenter,
                        radius = fireRadius
                    ),
                    radius = fireRadius,
                    center = fireCenter
                )
                // Brighter inner flame flicker core anchored over the campfire flames
                val coreRadius = fireRadius * 0.44f
                val coreAlpha = (
                    (if (isRoomActive) 0.10f else 0.07f) +
                        (if (isRoomActive) 0.18f else 0.13f) * livePulse +
                        0.14f * clampedFlare
                    ).coerceIn(0f, 0.42f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFE9A8).copy(alpha = coreAlpha),
                            Color(0xFFFF9B32).copy(alpha = coreAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = fireCenter,
                        radius = coreRadius
                    ),
                    radius = coreRadius,
                    center = fireCenter
                )
            }

            HearthAmbientStyle.GUILD -> {
                // Pulsing warm radial glow over the stone fireplace
                val hearthCenter = Offset(x = w * glowCenterXFraction, y = h * glowCenterYFraction)
                val hearthRadius = maxOf(w, h) * (0.28f + 0.06f * clampedFlare) * (0.88f + 0.20f * livePulse)
                val hearthAlpha = (
                    (if (isRoomActive) 0.13f else 0.09f) +
                        (if (isRoomActive) 0.18f else 0.13f) * livePulse +
                        0.14f * clampedFlare
                    ).coerceIn(0f, 0.44f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFCF75).copy(alpha = hearthAlpha),
                            Color(0xFFE06E20).copy(alpha = hearthAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = hearthCenter,
                        radius = hearthRadius
                    ),
                    radius = hearthRadius,
                    center = hearthCenter
                )
                val hearthCoreRadius = hearthRadius * 0.44f
                val hearthCoreAlpha = (
                    (if (isRoomActive) 0.09f else 0.06f) +
                        (if (isRoomActive) 0.15f else 0.10f) * livePulse +
                        0.10f * clampedFlare
                    ).coerceIn(0f, 0.36f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFEAB0).copy(alpha = hearthCoreAlpha),
                            Color(0xFFFF9A30).copy(alpha = hearthCoreAlpha * 0.42f),
                            Color.Transparent
                        ),
                        center = hearthCenter,
                        radius = hearthCoreRadius
                    ),
                    radius = hearthCoreRadius,
                    center = hearthCenter
                )

                // Counter-pulsing warm radial glow anchored over the tabletop brass lantern
                val lanternPulse = if (animateParticles) {
                    (0.78f * (1f - glowPulse) + 0.22f * (1f - organicFlicker)).coerceIn(0f, 1f)
                } else {
                    glowPulse
                }
                val lanternCenter = Offset(x = w * lanternCenterXFraction, y = h * lanternCenterYFraction)
                val lanternRadius = maxOf(w, h) * (0.21f + 0.05f * clampedFlare) * (0.89f + 0.19f * lanternPulse)
                val lanternAlpha = (
                    (if (isRoomActive) 0.14f else 0.10f) +
                        (if (isRoomActive) 0.18f else 0.13f) * lanternPulse +
                        0.14f * clampedFlare
                    ).coerceIn(0f, 0.44f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFE8A6).copy(alpha = lanternAlpha),
                            Color(0xFFE89F3C).copy(alpha = lanternAlpha * 0.44f),
                            Color.Transparent
                        ),
                        center = lanternCenter,
                        radius = lanternRadius
                    ),
                    radius = lanternRadius,
                    center = lanternCenter
                )
                val lanternCoreRadius = lanternRadius * 0.40f
                val lanternCoreAlpha = (
                    (if (isRoomActive) 0.10f else 0.07f) +
                        (if (isRoomActive) 0.16f else 0.10f) * lanternPulse +
                        0.10f * clampedFlare
                    ).coerceIn(0f, 0.38f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFF5CE).copy(alpha = lanternCoreAlpha),
                            Color(0xFFFFC258).copy(alpha = lanternCoreAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = lanternCenter,
                        radius = lanternCoreRadius
                    ),
                    radius = lanternCoreRadius,
                    center = lanternCenter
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
            val radiusPx = particle.radiusDp.dp.toPx().coerceAtLeast(1.4f)
            when (style) {
                HearthAmbientStyle.CAMPFIRE -> {
                    val haloColor = if (particle.isGoldTint) Color(0xFFFFB84A) else Color(0xFFFF862B)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                haloColor.copy(alpha = (0.48f * particle.alpha).coerceIn(0f, 0.56f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 2.15f
                        ),
                        radius = radiusPx * 2.15f,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFFF7D8).copy(alpha = (0.96f * particle.alpha).coerceIn(0f, 0.96f)),
                                Color(0xFFFFB84A).copy(alpha = (0.58f * particle.alpha).coerceIn(0f, 0.65f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 0.92f
                        ),
                        radius = radiusPx * 0.92f,
                        center = center
                    )
                }

                HearthAmbientStyle.GUILD -> {
                    val haloColor = if (particle.isGoldTint) Color(0xFFFFD47A) else Color(0xFFFF9638)
                    val coreColor = if (particle.isGoldTint) Color(0xFFFFF6D2) else Color(0xFFFFEAB0)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                haloColor.copy(alpha = (0.44f * particle.alpha).coerceIn(0f, 0.52f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 2.10f
                        ),
                        radius = radiusPx * 2.10f,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                coreColor.copy(alpha = (0.92f * particle.alpha).coerceIn(0f, 0.92f)),
                                haloColor.copy(alpha = (0.48f * particle.alpha).coerceIn(0f, 0.55f)),
                                Color.Transparent
                            ),
                            center = center,
                            radius = radiusPx * 0.88f
                        ),
                        radius = radiusPx * 0.88f,
                        center = center
                    )
                }
            }
        }
    }
}
