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
import androidx.compose.ui.geometry.Rect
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
    /** Firelight held to the painted fireplace + a few tiny sparks above the logs. */
    CAMPFIRE,

    /** Subtle warm hearth/lantern glow + slow drifting warm dust/light motes. */
    GUILD
}

@Immutable
internal data class HearthAmbientParticle(
    /** Of the whole box for the Guild Hall, of the artwork itself for the Campfire. */
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val alpha: Float,
    val isGoldTint: Boolean
)

private data class CampfireEmberSeed(
    /** Across the open space above the logs, 0 to 1. */
    val x: Float,
    val phaseOffset: Float,
    val sway: Float,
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

// Few and small: the painted flame is only about 20dp wide on a phone.
private val CAMPFIRE_EMBER_SEEDS = listOf(
    CampfireEmberSeed(0.30f, 0.04f, 0.10f, 0.9f, isGoldTint = true),
    CampfireEmberSeed(0.56f, 0.27f, -0.12f, 1.1f, isGoldTint = false),
    CampfireEmberSeed(0.42f, 0.46f, 0.08f, 0.7f, isGoldTint = true),
    CampfireEmberSeed(0.70f, 0.68f, -0.10f, 0.8f, isGoldTint = false),
    CampfireEmberSeed(0.36f, 0.85f, 0.12f, 1.0f, isGoldTint = true)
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
    emberArea: Rect? = HearthFire.Sleeping.emberArea,
    isRoomActive: Boolean = true,
    flareIntensity: Float = 0f
): List<HearthAmbientParticle> {
    if (reducedMotion || !animateParticles) return emptyList()
    val clampedPhase = ((phase % 1f) + 1f) % 1f
    val clampedFlare = flareIntensity.coerceIn(0f, 1f)

    return when (style) {
        HearthAmbientStyle.CAMPFIRE -> {
            if (emberArea == null) return emptyList()
            val baseIntensity = (if (isRoomActive) 0.80f else 0.66f) + 0.16f * clampedFlare
            CAMPFIRE_EMBER_SEEDS.mapNotNull { seed ->
                val t = (clampedPhase + seed.phaseOffset) % 1f
                val alpha = baseIntensity * sin(t * PI).toFloat().coerceIn(0f, 1f)
                if (alpha <= 0.02f) return@mapNotNull null
                val x = (seed.x + seed.sway * sin((t * 2.2 + seed.phaseOffset) * PI).toFloat()).coerceIn(0f, 1f)
                HearthAmbientParticle(
                    xFraction = emberArea.left + emberArea.width * x,
                    yFraction = emberArea.bottom - emberArea.height * t,
                    radiusDp = seed.radiusDp * (1.10f - 0.34f * t),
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
 * Pulsing warm fireplace & table lantern glows + slow drifting dust motes/embers over the Guild Hall artwork,
 * without altering its painterly style.
 *
 * When [reducedMotion] is true (or [isActive] is false / preview inspection mode), no infinite
 * transition is allocated: only the calm static warm glow is rendered with zero particle motion.
 */
@Composable
fun HearthAmbientOverlay(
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
        val transition = rememberInfiniteTransition(label = "hearth_ambient_guild")
        val animatedPhase by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 7_000, easing = LinearEasing),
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

        val particles = resolveHearthAmbientParticles(
            style = HearthAmbientStyle.GUILD,
            phase = particlePhase,
            reducedMotion = reducedMotion,
            animateParticles = animateParticles,
            isRoomActive = isRoomActive,
            flareIntensity = clampedFlare
        )

        particles.forEach { particle ->
            val center = Offset(x = w * particle.xFraction, y = h * particle.yFraction)
            val radiusPx = particle.radiusDp.dp.toPx().coerceAtLeast(1.4f)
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
