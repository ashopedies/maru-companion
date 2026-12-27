package com.example.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import com.example.domain.WowClass

/** Where a cropped painting really sits inside its box, so effects can be placed on what is painted. */
@Immutable
internal data class HearthArtFrame(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun at(xFraction: Float, yFraction: Float): Offset = Offset(left + width * xFraction, top + height * yFraction)

    fun area(fractions: Rect): Rect = Rect(at(fractions.left, fractions.top), at(fractions.right, fractions.bottom))

    companion object {
        /** Same arithmetic as `ContentScale.Crop` with a `BiasAlignment`. */
        fun crop(box: Size, aspectRatio: Float, horizontalBias: Float = 0f, verticalBias: Float = 0f): HearthArtFrame {
            val isWider = box.width / box.height >= aspectRatio
            val width = if (isWider) box.width else box.height * aspectRatio
            val height = if (isWider) box.width / aspectRatio else box.height
            return HearthArtFrame(
                left = (box.width - width) / 2f * (1f + horizontalBias),
                top = (box.height - height) / 2f * (1f + verticalBias),
                width = width,
                height = height
            )
        }
    }
}

/**
 * Shows only a soft-edged oval of a full-size painting, [area] being fractions of the artwork.
 *
 * The blink and peek frames were painted a second time, so the whole room differs a little from the frame below.
 * Shown whole, every blink would make the walls shimmer; kept to his face, only he moves.
 */
internal fun Modifier.onlyAt(
    area: Rect,
    aspectRatio: Float,
    horizontalBias: Float = 0f,
    verticalBias: Float = 0f,
    alpha: () -> Float = { 1f }
): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
    this.alpha = alpha()
}.drawWithCache {
    val spot = HearthArtFrame.crop(size, aspectRatio, horizontalBias, verticalBias).area(area)
    val mask = Brush.radialGradient(
        0f to Color.Black,
        0.84f to Color.Black,
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = 1f
    )
    onDrawWithContent {
        clipRect(spot.left, spot.top, spot.right, spot.bottom) {
            this@onDrawWithContent.drawContent()
            withTransform({
                translate(spot.center.x, spot.center.y)
                scale(spot.width / 2f, spot.height / 2f, Offset.Zero)
            }) {
                drawRect(mask, Offset(-1f, -1f), Size(2f, 2f), blendMode = BlendMode.DstIn)
            }
        }
    }
}

/** What really changes between two frames of Maru, as fractions of the artwork. */
internal object MaruFaceArea {
    /** Both ears too: the one towards the fire turns when the eye opens. */
    val Peeking = around(535f, 445f, 95f, 78f)

    fun blinking(wowClass: WowClass?, matchClassLook: Boolean): Rect =
        if (matchClassLook && wowClass == WowClass.PRIEST) around(768f, 262f, 64f, 40f) else around(866f, 231f, 76f, 48f)

    private fun around(x: Float, y: Float, halfWidth: Float, halfHeight: Float) =
        Rect((x - halfWidth) / 1280f, (y - halfHeight) / 714f, (x + halfWidth) / 1280f, (y + halfHeight) / 714f)
}

/** A painted candle, lantern or lit stretch of stone. [radius] is a fraction of the artwork's width. */
@Immutable
internal data class HearthLight(val x: Float, val y: Float, val radius: Float, val strength: Float)

/**
 * The painted fire in one Campfire scene, as fractions of the artwork. All of it was read off the paintings, so a
 * repainted scene needs new numbers.
 */
@Immutable
internal data class HearthFire(
    val aspectRatio: Float,
    val centerX: Float,
    val centerY: Float,
    /** As a fraction of the artwork's width. It ends before the light would lie across Maru. */
    val glowRadius: Float,
    /** Open space above the logs, clear of stone, fire irons and Maru. Null where nothing is clear. */
    val emberArea: Rect?,
    /** The stone arch the fire lights from below. Null where Maru is in front of it. */
    val arch: HearthLight?,
    val lights: List<HearthLight>,
    /** Middle of the spot that answers a tap: as much of the fire as fits without taking taps from Maru. */
    val touch: Offset
) {
    companion object {
        /** `img_maru_campfire_quiet_sleep` and its peek frame. */
        val Sleeping = HearthFire(
            aspectRatio = HEARTH_QUIET_ARTWORK_ASPECT_RATIO,
            centerX = 0.428f,
            centerY = 0.400f,
            glowRadius = 0.14f,
            emberArea = Rect(0.399f, 0.288f, 0.464f, 0.408f),
            arch = HearthLight(0.445f, 0.255f, 0.075f, 0.20f),
            lights = listOf(
                HearthLight(0.828f, 0.215f, 0.060f, LANTERN),
                HearthLight(0.920f, 0.610f, 0.030f, CANDLE),
                HearthLight(0.382f, 0.072f, 0.024f, CANDLE),
                HearthLight(0.516f, 0.118f, 0.020f, CANDLE),
                HearthLight(0.576f, 0.120f, 0.026f, LANTERN)
            ),
            touch = Offset(HearthSceneProp.FIREPLACE.xFraction, HearthSceneProp.FIREPLACE.yFraction)
        )

        /** Original, Shaman and Priest, where Maru sits well to the right of the fire. */
        private val BesideMaru = HearthFire(
            aspectRatio = HEARTH_QUIET_ARTWORK_ASPECT_RATIO,
            centerX = 0.422f,
            centerY = 0.420f,
            glowRadius = 0.14f,
            emberArea = Rect(0.403f, 0.291f, 0.461f, 0.414f),
            arch = HearthLight(0.443f, 0.265f, 0.060f, 0.18f),
            lights = tableLanternAnd(0.841f, 0.535f, 0.050f),
            touch = Offset(0.408f, 0.380f)
        )

        /** The other classes, where his cheek and shoulder cover half the fireplace. */
        private val BehindMaru = HearthFire(
            aspectRatio = 1376f / 768f,
            centerX = 0.418f,
            centerY = 0.390f,
            glowRadius = 0.07f,
            emberArea = Rect(0.402f, 0.294f, 0.428f, 0.396f),
            arch = HearthLight(0.402f, 0.250f, 0.045f, 0.18f),
            // The right-hand candle on the mantel stands too close to his ear.
            lights = listOf(
                HearthLight(0.914f, 0.768f, 0.055f, LANTERN),
                HearthLight(0.384f, 0.073f, 0.024f, CANDLE),
                HearthLight(0.580f, 0.120f, 0.022f, LANTERN)
            ),
            touch = Offset(0.372f, 0.330f)
        )

        private val Shaman = BesideMaru.copy(lights = tableLanternAnd(0.838f, 0.528f, 0.050f))
        private val Priest = BesideMaru.copy(lights = tableLanternAnd(0.914f, 0.763f, 0.055f))
        /** The brim of his hat crosses the opening. */
        private val Mage = BehindMaru.copy(emberArea = null, arch = null, touch = Offset(0.372f, 0.460f))

        fun awake(wowClass: WowClass?, matchClassLook: Boolean): HearthFire = when {
            !matchClassLook -> BesideMaru
            else -> when (wowClass) {
                null -> BesideMaru
                WowClass.SHAMAN -> Shaman
                WowClass.PRIEST -> Priest
                WowClass.MAGE -> Mage
                else -> BehindMaru
            }
        }

        private fun tableLanternAnd(x: Float, y: Float, radius: Float) = listOf(
            HearthLight(x, y, radius, LANTERN),
            HearthLight(0.385f, 0.075f, 0.024f, CANDLE),
            HearthLight(0.519f, 0.125f, 0.020f, CANDLE),
            HearthLight(0.580f, 0.121f, 0.022f, LANTERN)
        )
    }
}

private const val LANTERN = 0.16f
private const val CANDLE = 0.22f
