package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallAnchorSlot
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildHallTimeAmbience
import com.example.data.GuildSixtyMilestoneTier
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

internal val GuildHallUmberDark = Color(0xFF17120E)
internal val GuildHallDeepShadow = Color(0xFF0D0805)
internal val GuildHallWarmShadow = Color(0xFF28190E)
internal val GuildHallWoodFooter = Color(0xFF1E1712)
internal val GuildHallGoldRim = Color(0xFFE8A44C)
internal val GuildHallAmberFlame = Color(0xFFFF8E32)
internal val GuildHallLanternCore = Color(0xFFFFE4A4)
internal val GuildHallTwilightBlue = Color(0xFF284276)
internal val GuildHallDawnPeach = Color(0xFFF0B272)

private val LedgerInkDark = Color(0xFF26170F)
private val LedgerInkWet = Color(0xFF472C1A)
private val LedgerQuillShaft = Color(0xFFEBD9B8)
private val LedgerQuillBarb = Color(0xFFD6BE96)
private val LedgerQuillOutline = Color(0xFF2F1E12)
private val BookmarkCrimsonDark = Color(0xFF6B1818)
private val BookmarkCrimsonMid = Color(0xFFA62626)
private val BookmarkCrimsonHighlight = Color(0xFFCC3B33)
private val BookmarkGoldTrim = Color(0xFFE7B65A)
private val BookmarkOutline = Color(0xFF2B130E)

internal data class GuildHallArtViewport(
    val artWidthPx: Float,
    val artHeightPx: Float,
    val artOffsetX: Float,
    val artOffsetY: Float
) {
    fun point(xFraction: Float, yFraction: Float): Offset = Offset(
        x = artOffsetX + artWidthPx * xFraction,
        y = artOffsetY + artHeightPx * yFraction
    )

    fun unit(): Float = artHeightPx
}

internal data class GuildHallReactionSnapshot(
    val slot0Pulse: Float = 0f,
    val slot1Pulse: Float = 0f,
    val slot2Pulse: Float = 0f,
    val hearthDogPulse: Float = 0f,
    val hearthFlare: Float = 0f,
    val lanternFlare: Float = 0f,
    val slot0PeakPose: Boolean = false,
    val slot1PeakPose: Boolean = false,
    val slot2PeakPose: Boolean = false,
    val hearthEarFlickPose: Boolean = false,
    val hearthTapEmberProgress: Float = 0f,
    val ledgerStrokeProgress: Float = 0f,
    val ledgerBookmarkProgress: Float = 0f,
    val isCelebratingLevelUp: Boolean = false
) {
    fun pulseForSlot(slotIndex: Int): Float = when (slotIndex) {
        0 -> slot0Pulse
        1 -> slot1Pulse
        2 -> slot2Pulse
        else -> 0f
    }
}

/**
 * Smooth periodic micro-shift envelope (`0f..1f`) retained for subtle lighting shimmer.
 */
internal fun gentleIdleShiftPulse(ambientPhase: Float, phaseOffset: Float, reducedMotion: Boolean): Float {
    if (reducedMotion) return 0f
    val local = ((ambientPhase + phaseOffset) % 1f + 1f) % 1f
    val start = 0.08f
    val width = 0.14f
    if (local < start || local > start + width) return 0f
    val t = (local - start) / width
    return sin(t * PI).toFloat().pow(2f)
}

/**
 * Layer 2: Background room dynamic lighting — time-of-day leaded window wash, soft animated
 * painterly flames inside the stone fireplace arch, and Guild Lv 60 milestone wall banner shimmer.
 */
internal fun DrawScope.drawGuildHallBackgroundAtmosphere(
    vp: GuildHallArtViewport,
    sceneState: GuildHallSceneState,
    ambientPhase: Float,
    reducedMotion: Boolean,
    reactions: GuildHallReactionSnapshot
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val hearthWave = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin(ambientPhase * 2.0 * PI).toFloat())
    val flameWave = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin((ambientPhase * 2.0 + 0.17f) * 2.0 * PI).toFloat())
    val bannerWave = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin((ambientPhase + 0.34f) * 2.0 * PI).toFloat())

    // 1. Subtle localized leaded-window spill from the upper-left casement (never fogging the room center)
    val windowColor = when (sceneState.timeAmbience) {
        GuildHallTimeAmbience.DAWN -> GuildHallDawnPeach
        GuildHallTimeAmbience.LATE_NIGHT,
        GuildHallTimeAmbience.DUSK_EVENING -> GuildHallTwilightBlue
        GuildHallTimeAmbience.DAY -> Color(0xFFD4BE9E)
    }
    val windowAlpha = when (sceneState.timeAmbience) {
        GuildHallTimeAmbience.LATE_NIGHT,
        GuildHallTimeAmbience.DUSK_EVENING -> (0.07f + sceneState.twilightCoolness * 0.11f).coerceAtMost(0.16f)
        GuildHallTimeAmbience.DAWN -> 0.08f
        GuildHallTimeAmbience.DAY -> 0.06f
    }
    val winCenter = vp.point(0.03f, 0.20f)
    val winRadius = maxOf(w, h) * 0.23f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                windowColor.copy(alpha = windowAlpha),
                windowColor.copy(alpha = windowAlpha * 0.30f),
                Color.Transparent
            ),
            center = winCenter,
            radius = winRadius
        ),
        radius = winRadius,
        center = winCenter
    )

    // 2. Crisp layered painterly flames & glowing coal bed inside the stone hearth arch
    val fireBase = vp.point(0.425f, 0.485f)
    val u = vp.unit()
    val flareBoost = reactions.hearthFlare
    val activeFactor = if (sceneState.isActiveHall) 1.0f else 0.55f
    val flameHeight = u * (0.084f * activeFactor + 0.022f * flareBoost + 0.010f * flameWave)
    val flameSway = if (reducedMotion) 0f else u * 0.006f * sin(ambientPhase * 4.0 * PI).toFloat()

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFB85C).copy(alpha = (0.30f * activeFactor + 0.18f * flareBoost).coerceAtMost(0.58f)),
                Color(0xFFE05A18).copy(alpha = (0.16f * activeFactor + 0.10f * flareBoost).coerceAtMost(0.36f)),
                Color.Transparent
            ),
            center = fireBase,
            radius = u * (0.078f + 0.016f * flareBoost)
        ),
        radius = u * (0.078f + 0.016f * flareBoost),
        center = fireBase,
        blendMode = BlendMode.Screen
    )

    val outerFlame = Path().apply {
        moveTo(fireBase.x - u * 0.034f, fireBase.y)
        cubicTo(
            fireBase.x - u * 0.042f, fireBase.y - flameHeight * 0.55f,
            fireBase.x - u * 0.010f + flameSway, fireBase.y - flameHeight * 0.85f,
            fireBase.x + flameSway * 1.15f, fireBase.y - flameHeight
        )
        cubicTo(
            fireBase.x + u * 0.020f + flameSway * 0.6f, fireBase.y - flameHeight * 0.72f,
            fireBase.x + u * 0.040f, fireBase.y - flameHeight * 0.42f,
            fireBase.x + u * 0.032f, fireBase.y
        )
        close()
    }
    drawPath(
        path = outerFlame,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFD875).copy(alpha = (0.54f * activeFactor + 0.22f * flareBoost).coerceAtMost(0.84f)),
                GuildHallAmberFlame.copy(alpha = (0.44f * activeFactor + 0.20f * flareBoost).coerceAtMost(0.76f)),
                Color(0xFFB83E10).copy(alpha = 0.12f)
            ),
            startY = fireBase.y - flameHeight,
            endY = fireBase.y
        ),
        blendMode = BlendMode.Screen
    )

    val innerFlame = Path().apply {
        val hIn = flameHeight * 0.62f
        moveTo(fireBase.x - u * 0.016f, fireBase.y - u * 0.004f)
        cubicTo(
            fireBase.x - u * 0.018f, fireBase.y - hIn * 0.55f,
            fireBase.x - flameSway * 0.5f, fireBase.y - hIn * 0.85f,
            fireBase.x - flameSway * 0.75f, fireBase.y - hIn
        )
        cubicTo(
            fireBase.x + u * 0.014f, fireBase.y - hIn * 0.60f,
            fireBase.x + u * 0.018f, fireBase.y - hIn * 0.30f,
            fireBase.x + u * 0.015f, fireBase.y - u * 0.004f
        )
        close()
    }
    drawPath(
        path = innerFlame,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFFF7D4).copy(alpha = (0.58f * activeFactor + 0.20f * flareBoost).coerceAtMost(0.86f)),
                GuildHallLanternCore.copy(alpha = (0.38f * activeFactor + 0.14f * flareBoost).coerceAtMost(0.68f))
            ),
            startY = fireBase.y - flameHeight * 0.62f,
            endY = fireBase.y
        ),
        blendMode = BlendMode.Screen
    )

    // Local warm stone-arch firelight pool (restrained radius so timber & stone keep deep Campfire contrast)
    val hearthCenter = vp.point(0.425f, 0.45f)
    val hearthRadius = maxOf(w, h) * (0.145f + 0.025f * sceneState.ambientWarmth + 0.012f * hearthWave + 0.032f * flareBoost)
    val hearthAlpha = (
        0.07f +
            0.09f * sceneState.ambientWarmth +
            0.03f * sceneState.sixtyTier.brazierWarmth +
            0.02f * hearthWave +
            0.12f * flareBoost
        ).coerceAtMost(0.32f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                GuildHallLanternCore.copy(alpha = hearthAlpha),
                GuildHallAmberFlame.copy(alpha = hearthAlpha * 0.45f),
                Color.Transparent
            ),
            center = hearthCenter,
            radius = hearthRadius
        ),
        radius = hearthRadius,
        center = hearthCenter,
        blendMode = BlendMode.Screen
    )

    // 2b. Tiny localized sparks rising strictly inside the fireplace grate when the sleeping Shiba is tapped.
    // Drawn without any radial room/fire flash so the ear flick stays primary and clean.
    if (!reducedMotion && reactions.hearthTapEmberProgress in 0.005f..0.995f) {
        drawHearthTapGrateEmbers(
            vp = vp,
            progress = reactions.hearthTapEmberProgress,
            isActiveHall = sceneState.isActiveHall
        )
    }

    // 3. Subtle Guild Lv 60 Milestone Banner warm illumination on the back-right stone wall
    if (sceneState.sixtyTier != GuildSixtyMilestoneTier.NONE) {
        val bannerX = if (sceneState.isActiveHall) 0.84f else 0.725f
        val bannerCenter = vp.point(bannerX, 0.25f)
        val bannerRadius = maxOf(w, h) * (0.10f + 0.03f * sceneState.sixtyTier.brazierWarmth)
        val bannerAlpha = (sceneState.sixtyTier.bannerGlowAlpha * (0.65f + 0.12f * bannerWave)).coerceAtMost(0.22f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallLanternCore.copy(alpha = bannerAlpha),
                    GuildHallGoldRim.copy(alpha = bannerAlpha * 0.40f),
                    Color.Transparent
                ),
                center = bannerCenter,
                radius = bannerRadius
            ),
            radius = bannerRadius,
            center = bannerCenter,
            blendMode = BlendMode.Screen
        )
    }
}

internal data class HearthTapEmberSample(
    val xFraction: Float,
    val yFraction: Float,
    val radiusFraction: Float,
    val alpha: Float
)

/**
 * Computes up to two tiny localized sparks rising from inside the fireplace grate
 * while the sleeping hearth Shiba flicks its ear on tap. Kept strictly inside the
 * stone arch opening (`x in 0.405..0.445`, `y in 0.32..0.485`) with zero broad halo or room flash.
 */
internal fun resolveHearthTapGrateEmbers(
    progress: Float,
    isActiveHall: Boolean
): List<HearthTapEmberSample> {
    if (progress !in 0.005f..0.995f) return emptyList()
    val hallVisibility = if (isActiveHall) 0.96f else 0.88f
    val samples = ArrayList<HearthTapEmberSample>(2)

    // Ember 1: primary tiny spark rising from the center-right grate logs up into the darker stone arch
    val t1 = (progress / 0.88f).coerceIn(0f, 1f)
    if (t1 in 0.01f..0.99f) {
        val fade1 = sin(t1 * PI).toFloat().coerceIn(0f, 1f).pow(0.70f)
        val sway1 = 0.0055f * sin(t1 * 1.5f * PI).toFloat()
        samples.add(
            HearthTapEmberSample(
                xFraction = 0.420f + sway1,
                yFraction = 0.470f - 0.132f * t1,
                radiusFraction = 0.0062f,
                alpha = hallVisibility * fade1
            )
        )
    }

    // Ember 2: slightly delayed smaller spark curling upward on the right side of the grate
    val t2 = ((progress - 0.14f) / 0.84f).coerceIn(0f, 1f)
    if (t2 in 0.01f..0.99f) {
        val fade2 = sin(t2 * PI).toFloat().coerceIn(0f, 1f).pow(0.75f)
        val sway2 = -0.0045f * sin(t2 * 1.4f * PI).toFloat()
        samples.add(
            HearthTapEmberSample(
                xFraction = 0.431f + sway2,
                yFraction = 0.476f - 0.118f * t2,
                radiusFraction = 0.0048f,
                alpha = hallVisibility * 0.90f * fade2
            )
        )
    }

    return samples
}

private fun DrawScope.drawHearthTapGrateEmbers(
    vp: GuildHallArtViewport,
    progress: Float,
    isActiveHall: Boolean
) {
    val u = vp.unit()
    if (u <= 0f) return
    val samples = resolveHearthTapGrateEmbers(progress = progress, isActiveHall = isActiveHall)
    for (ember in samples) {
        val pos = vp.point(ember.xFraction, ember.yFraction)
        val coreR = (u * ember.radiusFraction).coerceIn(1.4f, 3.8f)
        val haloR = coreR * 2.1f
        val alpha = ember.alpha.coerceIn(0f, 1f)

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallAmberFlame.copy(alpha = (alpha * 0.62f).coerceAtMost(0.78f)),
                    Color.Transparent
                ),
                center = pos,
                radius = haloR
            ),
            radius = haloR,
            center = pos,
            blendMode = BlendMode.Screen
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFFCE6).copy(alpha = (alpha * 0.98f).coerceAtMost(1f)),
                    GuildHallLanternCore.copy(alpha = (alpha * 0.68f).coerceAtMost(0.82f)),
                    Color.Transparent
                ),
                center = pos,
                radius = coreR
            ),
            radius = coreR,
            center = pos,
            blendMode = BlendMode.Screen
        )
    }
}

/**
 * Grounded elliptical contact shadow helper drawn directly beneath painterly props and Shibas
 * so every sprite sits convincingly on the tavern timber floorboards and braided hearth rug.
 */
internal fun DrawScope.drawGroundedContactShadow(
    center: Offset,
    radiusPx: Float,
    scaleX: Float = 1.45f,
    scaleY: Float = 0.38f,
    alpha: Float = 0.68f
) {
    scale(scaleX = scaleX, scaleY = scaleY, pivot = center) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A0503).copy(alpha = alpha),
                    Color(0xFF0A0503).copy(alpha = alpha * 0.42f),
                    Color.Transparent
                ),
                center = center,
                radius = radiusPx
            ),
            radius = radiusPx,
            center = center
        )
    }
}

/**
 * Painterly foreground overlay on the open Guild Ledger (aligned directly to `guild_hall_war_table.webp`):
 * 1. When a confirmed guildmate level-up exists in history, paints one crimson-and-gold silk
 *    ribbon bookmark tucked into the ledger spine and draping neatly over the bottom cover edge.
 * 2. When the scribe is tapped or a fresh confirmed level-up is being recorded (even if no scribe
 *    dog is present in a small 1-2 member guild), animates two short ink strokes across the open
 *    right parchment page with visible dark-sepia ink flowing from the quill tip.
 */
internal fun DrawScope.drawGuildHallLedgerMarkAndQuill(
    vp: GuildHallArtViewport,
    sceneState: GuildHallSceneState,
    reactions: GuildHallReactionSnapshot
) {
    val u = vp.unit()
    if (u <= 0f) return

    // 1. One painted crimson-and-gold ribbon bookmark for the latest confirmed guildmate level-up
    val showBookmark = sceneState.hasLedgerBookmark
    val bookmarkAlpha = when {
        !showBookmark -> 0f
        reactions.isCelebratingLevelUp -> reactions.ledgerBookmarkProgress.coerceIn(0f, 1f)
        else -> 1f
    }
    if (bookmarkAlpha > 0.01f) {
        drawPaintedLedgerBookmark(
            vp = vp,
            revealProgress = bookmarkAlpha,
            isQuietHall = !sceneState.isActiveHall,
            celebrationGleam = if (reactions.isCelebratingLevelUp) {
                sin(bookmarkAlpha * PI).toFloat().coerceIn(0f, 1f)
            } else {
                0f
            }
        )
    }

    // 2. Two short writing strokes with visible ink at the quill tip on the open right ledger page
    val strokeP = reactions.ledgerStrokeProgress.coerceIn(0f, 1f)
    if (strokeP > 0.005f) {
        drawLedgerWritingStrokesAndQuill(
            vp = vp,
            progress = strokeP,
            isLevelUpEntry = reactions.isCelebratingLevelUp
        )
    }
}

private fun DrawScope.drawPaintedLedgerBookmark(
    vp: GuildHallArtViewport,
    revealProgress: Float,
    isQuietHall: Boolean,
    celebrationGleam: Float
) {
    val u = vp.unit()
    val alpha = revealProgress.coerceIn(0f, 1f)
    val dimFactor = if (isQuietHall) 0.84f else 1.0f

    // Spine anchor: runs down the ledger center binding from (0.835, 0.746) to bottom spine (0.801, 0.834),
    // then drapes over the front cover into the clean oak gap between the brass ring and inkwell.
    val topSpine = vp.point(0.835f, 0.746f)
    val midSpine = vp.point(0.818f, 0.790f)
    val creaseEdge = vp.point(0.801f, 0.834f)
    val tailTipLeft = vp.point(0.793f, 0.862f)
    val tailNotch = vp.point(0.799f, 0.856f)
    val tailTipRight = vp.point(0.804f, 0.865f)

    // Smoothly unfurl the tail slightly during fresh celebration reveal
    val tailReach = 0.65f + 0.35f * alpha
    fun lerpOffset(a: Offset, b: Offset, t: Float): Offset = Offset(
        x = a.x + (b.x - a.x) * t,
        y = a.y + (b.y - a.y) * t
    )

    val tipL = lerpOffset(creaseEdge, tailTipLeft, tailReach)
    val notch = lerpOffset(creaseEdge, tailNotch, tailReach)
    val tipR = lerpOffset(creaseEdge, tailTipRight, tailReach)

    val halfWTop = u * 0.0066f
    val halfWCrease = u * 0.0088f

    val ribbonPath = Path().apply {
        moveTo(topSpine.x - halfWTop * 0.85f, topSpine.y - halfWTop * 0.35f)
        lineTo(topSpine.x + halfWTop * 0.85f, topSpine.y + halfWTop * 0.35f)
        quadraticTo(
            midSpine.x + halfWCrease * 0.85f, midSpine.y + halfWCrease * 0.30f,
            creaseEdge.x + halfWCrease * 0.90f, creaseEdge.y + halfWCrease * 0.25f
        )
        lineTo(tipR.x, tipR.y)
        lineTo(notch.x, notch.y)
        lineTo(tipL.x, tipL.y)
        lineTo(creaseEdge.x - halfWCrease * 0.85f, creaseEdge.y - halfWCrease * 0.25f)
        quadraticTo(
            midSpine.x - halfWCrease * 0.80f, midSpine.y - halfWCrease * 0.30f,
            topSpine.x - halfWTop * 0.85f, topSpine.y - halfWTop * 0.35f
        )
        close()
    }

    // Soft grounded shadow under the silk ribbon on parchment and oak
    val shadowOffset = Offset(u * 0.0035f, u * 0.0045f)
    val shadowPath = Path().apply {
        addPath(ribbonPath, shadowOffset)
    }
    drawPath(
        path = shadowPath,
        color = Color(0xFF0E0704).copy(alpha = 0.40f * alpha)
    )

    // Painterly crimson silk body with warm top-to-bottom lantern shading
    drawPath(
        path = ribbonPath,
        brush = Brush.linearGradient(
            colors = listOf(
                BookmarkCrimsonDark.copy(alpha = alpha * dimFactor),
                BookmarkCrimsonMid.copy(alpha = alpha * dimFactor),
                BookmarkCrimsonHighlight.copy(alpha = alpha * dimFactor),
                BookmarkCrimsonDark.copy(alpha = alpha * dimFactor)
            ),
            start = topSpine,
            end = tipR
        )
    )

    // Fine gold-thread weave down the ribbon center
    val stitchPath = Path().apply {
        moveTo(topSpine.x, topSpine.y)
        quadraticTo(midSpine.x, midSpine.y, creaseEdge.x, creaseEdge.y)
        lineTo(notch.x, notch.y - u * 0.0025f)
    }
    drawPath(
        path = stitchPath,
        color = BookmarkGoldTrim.copy(alpha = 0.76f * alpha * dimFactor),
        style = Stroke(width = (u * 0.0032f).coerceAtLeast(1.0f), cap = StrokeCap.Round)
    )

    // Crisp hand-inked dark umber outline matching the ledger brushwork
    drawPath(
        path = ribbonPath,
        color = BookmarkOutline.copy(alpha = 0.86f * alpha),
        style = Stroke(
            width = (u * 0.0030f).coerceAtLeast(1.0f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )

    // Brief warm lantern sheen as the bookmark settles on a fresh level-up
    if (celebrationGleam > 0.02f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallLanternCore.copy(alpha = 0.38f * celebrationGleam),
                    GuildHallGoldRim.copy(alpha = 0.18f * celebrationGleam),
                    Color.Transparent
                ),
                center = creaseEdge,
                radius = u * 0.085f
            ),
            radius = u * 0.085f,
            center = creaseEdge,
            blendMode = BlendMode.Screen
        )
    }
}

private fun DrawScope.drawLedgerWritingStrokesAndQuill(
    vp: GuildHallArtViewport,
    progress: Float,
    isLevelUpEntry: Boolean
) {
    val u = vp.unit()
    // Two distinct short ink strokes on the open right parchment page aligned with the ledger's isometric lines:
    // Stroke 1: progress 0.06..0.42
    // Brief lift & move down to next line: progress 0.42..0.52
    // Stroke 2: progress 0.52..0.86
    // Gentle lift & fade: progress 0.86..1.00
    val s1Start = vp.point(0.831f, 0.779f)
    val s1End = vp.point(0.863f, 0.796f)
    val s2Start = vp.point(0.824f, 0.796f)
    val s2End = vp.point(0.854f, 0.812f)

    val s1Frac = ((progress - 0.06f) / 0.36f).coerceIn(0f, 1f)
    val s2Frac = ((progress - 0.52f) / 0.34f).coerceIn(0f, 1f)
    val quillAlpha = when {
        progress < 0.08f -> (progress / 0.08f).coerceIn(0f, 1f)
        progress > 0.88f -> ((1f - progress) / 0.12f).coerceIn(0f, 1f)
        else -> 1f
    }
    val inkFade = if (progress > 0.90f) ((1f - progress) / 0.10f).coerceIn(0f, 1f) else 1f
    val strokeWidth = (u * 0.0040f).coerceAtLeast(1.3f)

    fun strokePoint(start: Offset, end: Offset, t: Float, waveAmp: Float): Offset {
        val x = start.x + (end.x - start.x) * t
        val y = start.y + (end.y - start.y) * t + sin(t * 3.0 * PI).toFloat() * waveAmp
        return Offset(x, y)
    }

    // Draw first sepia ink stroke progressively
    if (s1Frac > 0.01f) {
        val p1 = Path().apply {
            moveTo(s1Start.x, s1Start.y)
            val steps = 8
            for (i in 1..steps) {
                val frac = (i.toFloat() / steps) * s1Frac
                val pt = strokePoint(s1Start, s1End, frac, u * 0.0018f)
                lineTo(pt.x, pt.y)
            }
        }
        drawPath(
            path = p1,
            color = LedgerInkDark.copy(alpha = 0.86f * inkFade),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Draw second sepia ink stroke progressively
    if (s2Frac > 0.01f) {
        val p2 = Path().apply {
            moveTo(s2Start.x, s2Start.y)
            val steps = 8
            for (i in 1..steps) {
                val frac = (i.toFloat() / steps) * s2Frac
                val pt = strokePoint(s2Start, s2End, frac, u * 0.0016f)
                lineTo(pt.x, pt.y)
            }
        }
        drawPath(
            path = p2,
            color = LedgerInkDark.copy(alpha = 0.86f * inkFade),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    // Compute current quill nib position across the two strokes + lift between them
    val nibPos: Offset
    val nibLiftPx: Float
    val writingNow: Boolean
    when {
        progress < 0.06f -> {
            val t = (progress / 0.06f).coerceIn(0f, 1f)
            nibPos = s1Start
            nibLiftPx = u * 0.016f * (1f - t)
            writingNow = false
        }
        progress <= 0.42f -> {
            nibPos = strokePoint(s1Start, s1End, s1Frac, u * 0.0018f)
            nibLiftPx = 0f
            writingNow = true
        }
        progress < 0.52f -> {
            val t = ((progress - 0.42f) / 0.10f).coerceIn(0f, 1f)
            nibPos = Offset(
                x = s1End.x + (s2Start.x - s1End.x) * t,
                y = s1End.y + (s2Start.y - s1End.y) * t
            )
            nibLiftPx = u * 0.015f * sin(t * PI).toFloat()
            writingNow = false
        }
        progress <= 0.86f -> {
            nibPos = strokePoint(s2Start, s2End, s2Frac, u * 0.0016f)
            nibLiftPx = 0f
            writingNow = true
        }
        else -> {
            val t = ((progress - 0.86f) / 0.14f).coerceIn(0f, 1f)
            nibPos = s2End
            nibLiftPx = u * 0.018f * t
            writingNow = false
        }
    }

    val activeNib = Offset(nibPos.x, nibPos.y - nibLiftPx)

    // Visible wet sepia ink bead right at the quill tip while touching the parchment
    if (writingNow) {
        drawCircle(
            color = LedgerInkDark.copy(alpha = 0.92f * quillAlpha),
            radius = (u * 0.0056f).coerceAtLeast(1.8f),
            center = activeNib
        )
        drawCircle(
            color = LedgerInkWet.copy(alpha = 0.72f * quillAlpha),
            radius = (u * 0.0030f).coerceAtLeast(1.0f),
            center = Offset(activeNib.x - u * 0.0012f, activeNib.y - u * 0.0012f)
        )
        // Warm lantern gleam catching the wet ink on the parchment
        val gleamRadius = u * (if (isLevelUpEntry) 0.055f else 0.038f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallLanternCore.copy(alpha = (if (isLevelUpEntry) 0.42f else 0.28f) * quillAlpha),
                    GuildHallGoldRim.copy(alpha = 0.14f * quillAlpha),
                    Color.Transparent
                ),
                center = activeNib,
                radius = gleamRadius
            ),
            radius = gleamRadius,
            center = activeNib,
            blendMode = BlendMode.Screen
        )
    }

    // Slender, gracefully curved painterly feather quill matching the tabletop quill's sepia-and-parchment palette
    val featherTip = Offset(activeNib.x + u * 0.056f, activeNib.y - u * 0.072f)
    val featherMid = Offset(activeNib.x + u * 0.031f, activeNib.y - u * 0.042f)
    val quillShadow = Path().apply {
        moveTo(nibPos.x, nibPos.y + u * 0.002f)
        quadraticTo(
            featherMid.x + u * 0.004f, featherMid.y + u * 0.015f,
            featherTip.x + u * 0.006f, featherTip.y + u * 0.022f
        )
    }
    drawPath(
        path = quillShadow,
        color = Color(0xFF140A05).copy(alpha = 0.20f * quillAlpha),
        style = Stroke(width = (u * 0.0065f).coerceAtLeast(1.5f), cap = StrokeCap.Round)
    )

    val plumePath = Path().apply {
        moveTo(activeNib.x + u * 0.014f, activeNib.y - u * 0.018f)
        quadraticTo(
            featherMid.x - u * 0.007f, featherMid.y - u * 0.011f,
            featherTip.x, featherTip.y
        )
        quadraticTo(
            featherMid.x + u * 0.010f, featherMid.y + u * 0.004f,
            activeNib.x + u * 0.017f, activeNib.y - u * 0.016f
        )
        close()
    }
    drawPath(
        path = plumePath,
        brush = Brush.linearGradient(
            colors = listOf(
                LedgerQuillBarb.copy(alpha = 0.88f * quillAlpha),
                LedgerQuillShaft.copy(alpha = 0.90f * quillAlpha)
            ),
            start = activeNib,
            end = featherTip
        )
    )
    drawPath(
        path = plumePath,
        color = LedgerQuillOutline.copy(alpha = 0.78f * quillAlpha),
        style = Stroke(width = (u * 0.0026f).coerceAtLeast(0.9f), join = StrokeJoin.Round)
    )

    // Delicate curved rachis / shaft down to the ink-dipped nib
    val shaftPath = Path().apply {
        moveTo(activeNib.x, activeNib.y)
        quadraticTo(featherMid.x, featherMid.y, featherTip.x, featherTip.y)
    }
    drawPath(
        path = shaftPath,
        color = LedgerQuillShaft.copy(alpha = 0.94f * quillAlpha),
        style = Stroke(width = (u * 0.0036f).coerceAtLeast(1.1f), cap = StrokeCap.Round)
    )
    // Dark ink-dipped nib point
    val nibBase = Offset(activeNib.x + u * 0.011f, activeNib.y - u * 0.014f)
    drawLine(
        color = LedgerInkDark.copy(alpha = 0.96f * quillAlpha),
        start = activeNib,
        end = nibBase,
        strokeWidth = (u * 0.0044f).coerceAtLeast(1.3f),
        cap = StrokeCap.Round
    )
}

/**
 * Retained hook for mid-ground lighting; decorative station orbs and tap glows are intentionally
 * omitted so the painted wood, parchment map, ledger, and Shiba silhouettes stay crisp and haze-free.
 */
@Suppress("UNUSED_PARAMETER")
internal fun DrawScope.drawGuildHallClassAndLightingRim(
    vp: GuildHallArtViewport,
    sceneState: GuildHallSceneState,
    ambientPhase: Float,
    reducedMotion: Boolean,
    reactions: GuildHallReactionSnapshot
) {
    // Intentionally empty: painted firelight, brass lantern pool, and ink strokes carry the room.
}

/**
 * Layer 5: Foreground atmospheric lighting — local brass lantern glass halo, rising hearth embers,
 * restrained warm dust motes, and deep timber perimeter shadow matching Campfire depth without
 * washing brown haze across the war table or stations.
 */
internal fun DrawScope.drawGuildHallForegroundAtmosphere(
    vp: GuildHallArtViewport,
    sceneState: GuildHallSceneState,
    ambientPhase: Float,
    reducedMotion: Boolean,
    reactions: GuildHallReactionSnapshot
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val u = vp.unit()

    val lanternWave = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin((ambientPhase + 0.28f) * 2.0 * PI).toFloat())

    // 1. Local brass candle lantern pool centered tightly on the painted lantern glass
    val lanternPos = vp.point(0.870f, 0.675f)
    val lanternRadius = maxOf(w, h) * (0.105f + 0.018f * sceneState.syncFreshness + 0.028f * reactions.lanternFlare)
    val lanternAlpha = (
        (if (sceneState.isActiveHall) 0.16f else 0.08f) +
            0.05f * sceneState.syncFreshness +
            0.025f * lanternWave +
            0.14f * reactions.lanternFlare
        ).coerceAtMost(0.34f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF4CC).copy(alpha = lanternAlpha),
                GuildHallGoldRim.copy(alpha = lanternAlpha * 0.42f),
                Color.Transparent
            ),
            center = lanternPos,
            radius = lanternRadius
        ),
        radius = lanternRadius,
        center = lanternPos,
        blendMode = BlendMode.Screen
    )

    // 2. Soft rising fireplace ember motes inside the stone hearth arch (halo + bright warm core)
    val emberSeeds = listOf(
        Triple(-0.020f, 0.00f, 0.010f),
        Triple(0.006f, 0.34f, 0.0085f),
        Triple(0.022f, 0.68f, 0.0075f),
        Triple(-0.008f, 0.51f, 0.007f)
    )
    val emberBoost = reactions.hearthFlare
    val emberCount = if (emberBoost > 0.05f) 4 else 3
    for (i in 0 until emberCount) {
        val (dx, offset, rFrac) = emberSeeds[i]
        val t = if (reducedMotion) (0.28f + offset * 0.35f) % 1f else (ambientPhase + offset) % 1f
        val fade = if (reducedMotion) 0.48f else sin(t * PI).toFloat().coerceIn(0f, 1f)
        val sway = if (reducedMotion) 0f else 0.006f * sin(t * 2.0 * PI).toFloat()
        val pos = vp.point(0.425f + dx + sway, 0.48f - (0.14f + 0.04f * emberBoost) * t)
        val rPx = (u * rFrac).coerceIn(1.8f, 5.4f)
        val alpha = ((if (sceneState.isActiveHall) 0.50f else 0.26f) + 0.26f * emberBoost) * fade

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallAmberFlame.copy(alpha = (alpha * 0.44f).coerceAtMost(0.76f)),
                    Color.Transparent
                ),
                center = pos,
                radius = rPx * 2.0f
            ),
            radius = rPx * 2.0f,
            center = pos,
            blendMode = BlendMode.Screen
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF5D2).copy(alpha = (alpha * 0.88f).coerceAtMost(0.92f)),
                    GuildHallLanternCore.copy(alpha = (alpha * 0.44f).coerceAtMost(0.64f)),
                    Color.Transparent
                ),
                center = pos,
                radius = rPx
            ),
            radius = rPx,
            center = pos,
            blendMode = BlendMode.Screen
        )
    }

    // 3. Restrained warm tavern dust motes catching hearth & lantern light
    val dustSeeds = listOf(
        Triple(0.24f, 0.34f, 0.08f),
        Triple(0.40f, 0.28f, 0.34f),
        Triple(0.62f, 0.36f, 0.61f),
        Triple(0.84f, 0.46f, 0.85f)
    )
    dustSeeds.forEachIndexed { idx, (baseX, baseY, offset) ->
        val t = if (reducedMotion) offset else (ambientPhase + offset) % 1f
        val driftX = if (reducedMotion) 0f else 0.012f * sin((t + idx * 0.17f) * 2.0 * PI).toFloat()
        val driftY = if (reducedMotion) 0f else -0.022f * t
        val fade = if (reducedMotion) 0.34f else sin(t * PI).toFloat().coerceIn(0f, 1f)
        val pos = vp.point(baseX + driftX, baseY + driftY)
        val rPx = (u * (0.0046f + (idx % 2) * 0.0016f)).coerceIn(1.4f, 3.4f)
        val alpha = (if (sceneState.isActiveHall) 0.22f else 0.12f) * fade
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    GuildHallLanternCore.copy(alpha = alpha),
                    Color.Transparent
                ),
                center = pos,
                radius = rPx * 1.8f
            ),
            radius = rPx * 1.8f,
            center = pos,
            blendMode = BlendMode.Screen
        )
    }

    // 4. Deep timber rafter top shadow & dark perimeter vignette matching Campfire contrast
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                GuildHallDeepShadow.copy(alpha = if (sceneState.isActiveHall) 0.34f else 0.44f),
                Color.Transparent
            ),
            startY = 0f,
            endY = h * 0.18f
        )
    )
    drawRect(
        brush = Brush.horizontalGradient(
            colors = listOf(
                GuildHallDeepShadow.copy(alpha = if (sceneState.isActiveHall) 0.24f else 0.34f),
                Color.Transparent,
                Color.Transparent,
                GuildHallDeepShadow.copy(alpha = if (sceneState.isActiveHall) 0.24f else 0.34f)
            )
        )
    )
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                GuildHallDeepShadow.copy(alpha = 0.34f)
            ),
            startY = h * 0.89f,
            endY = h
        )
    )
}
