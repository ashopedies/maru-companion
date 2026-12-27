package com.example.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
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
    val emberArea: Rect?
) {
    companion object {
        /** `img_maru_campfire_quiet_sleep` and its peek frame. */
        val Sleeping = HearthFire(
            aspectRatio = HEARTH_QUIET_ARTWORK_ASPECT_RATIO,
            centerX = 0.428f,
            centerY = 0.400f,
            glowRadius = 0.14f,
            emberArea = Rect(0.399f, 0.288f, 0.464f, 0.408f)
        )

        /** Original, Shaman and Priest, where Maru sits well to the right of the fire. */
        private val BesideMaru = HearthFire(
            aspectRatio = HEARTH_QUIET_ARTWORK_ASPECT_RATIO,
            centerX = 0.422f,
            centerY = 0.420f,
            glowRadius = 0.14f,
            emberArea = Rect(0.403f, 0.291f, 0.461f, 0.414f)
        )

        /** The other classes, where his cheek and shoulder cover half the fireplace. */
        private val BehindMaru = HearthFire(
            aspectRatio = 1376f / 768f,
            centerX = 0.418f,
            centerY = 0.390f,
            glowRadius = 0.07f,
            emberArea = Rect(0.402f, 0.294f, 0.428f, 0.396f)
        )

        fun awake(wowClass: WowClass?, matchClassLook: Boolean): HearthFire = when {
            !matchClassLook -> BesideMaru
            else -> when (wowClass) {
                null, WowClass.SHAMAN, WowClass.PRIEST -> BesideMaru
                // The brim of his hat crosses the opening.
                WowClass.MAGE -> BehindMaru.copy(emberArea = null)
                else -> BehindMaru
            }
        }
    }
}
