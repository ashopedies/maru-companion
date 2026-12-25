package com.example.ui.components

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.HearthKeepsakeCategory
import com.example.data.HearthKeepsakeKind
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Exact native aspect ratio of `img_maru_campfire_quiet_sleep.webp` (`1280×714`). */
internal const val HEARTH_QUIET_ARTWORK_ASPECT_RATIO = 1280f / 714f

private val HearthShadowUmber = Color(0xFF1A1410)
private val HearthFirelightGold = Color(0xFFE8A44C)

/**
 * Resolved hand-painted raster asset for a [HearthKeepsakeKind].
 * Only real painted WebP/PNG drawables are ever drawn on the Hearth illustration—never flat icons
 * or geometric vector placeholders.
 */
sealed interface HearthKeepsakeAsset {
    @get:DrawableRes
    val drawableRes: Int

    /**
     * Standalone hand-painted WebP cutout placed in `res/drawable-nodpi/keepsake_<id>.webp` and
     * anchored at `(kind.xFraction, kind.yFraction)` inside the exact-aspect-ratio Hearth box.
     */
    data class AnchoredSprite(@DrawableRes override val drawableRes: Int) : HearthKeepsakeAsset

    /**
     * Existing hand-painted full-canvas (`1280×714`) transparent WebP overlay in `res/drawable/`
     * aligned 1:1 with `img_maru_campfire_quiet_sleep.webp`.
     */
    data class FullCanvasOverlay(@DrawableRes override val drawableRes: Int) : HearthKeepsakeAsset
}

/**
 * Dynamically discovers a hand-painted keepsake raster asset for [kind]:
 * 1. First looks for `res/drawable-nodpi/keepsake_<id>.webp` (via [HearthKeepsakeKind.spriteDrawableName])
 *    so new painted cutouts can be dropped directly into `drawable-nodpi` without editing Kotlin.
 * 2. Falls back to any existing hand-painted full-canvas overlay already in `res/drawable/`.
 * 3. Returns `null` when no painted raster asset exists yet, keeping the Hearth painting clean.
 */
fun resolveHearthKeepsakeAsset(
    context: Context,
    kind: HearthKeepsakeKind
): HearthKeepsakeAsset? {
    val spriteRes = context.resources.getIdentifier(
        kind.spriteDrawableName,
        "drawable",
        context.packageName
    )
    if (spriteRes != 0) {
        return HearthKeepsakeAsset.AnchoredSprite(spriteRes)
    }
    val legacyRes = MaruMascotResolver.legacyQuietKeepsakeOverlayRes(kind)
    return legacyRes?.let { HearthKeepsakeAsset.FullCanvasOverlay(it) }
}

/**
 * Renders ONLY hand-painted raster keepsake assets on top of the Quiet Sleep Hearth painting,
 * inside a `BoxWithConstraints` matched to the exact `1280×714` aspect ratio of the artwork so
 * every anchored sprite scales proportionally across screen sizes and never covers Maru sleeping
 * on the woven rug.
 *
 * Milestones without a matching painted raster drawable in `res/drawable*` are intentionally
 * omitted from the painting (no flat icons or vector stickers), while remaining visible with
 * full unlock status and Classic/Forever lore inside `MaruSketchbookSheet`.
 */
@Composable
fun HearthRoomKeepsakeOverlay(
    unlockedKinds: Set<HearthKeepsakeKind>,
    ambientPhaseState: State<Float>?,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    assetResolver: (Context, HearthKeepsakeKind) -> HearthKeepsakeAsset? = ::resolveHearthKeepsakeAsset
) {
    val context = LocalContext.current
    val resolvedAssets = remember(context, assetResolver) {
        HearthKeepsakeKind.entries.associateWith { kind -> assetResolver(context, kind) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerRatio = if (maxHeight > 0.dp) {
            maxWidth / maxHeight
        } else {
            HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        }
        // Match ContentScale.Crop + Alignment.Center of the 1280x714 base Quiet Sleep illustration
        val artWidth: Dp
        val artHeight: Dp
        if (containerRatio >= HEARTH_QUIET_ARTWORK_ASPECT_RATIO) {
            artWidth = maxWidth
            artHeight = maxWidth / HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        } else {
            artHeight = maxHeight
            artWidth = maxHeight * HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        }
        val artOriginX = (maxWidth - artWidth) / 2f
        val artOriginY = (maxHeight - artHeight) / 2f
        val baseSpriteSize = artHeight * 0.19f

        val candlelightPulse = if (reducedMotion || ambientPhaseState == null) {
            0.5f
        } else {
            (0.5f + 0.5f * sin(ambientPhaseState.value * 2.0 * PI).toFloat())
        }
        val warmCandlelightFilter = remember(candlelightPulse) {
            buildWarmCandlelightColorFilter(candlelightPulse)
        }

        HearthKeepsakeKind.painterOrdered.forEach { kind ->
            val asset = resolvedAssets[kind] ?: return@forEach
            val isVisible = kind in unlockedKinds
            when (asset) {
                is HearthKeepsakeAsset.FullCanvasOverlay -> {
                    AnimatedVisibility(
                        visible = isVisible,
                        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(260)),
                        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(180)),
                        modifier = Modifier.fillMaxSize(),
                        label = "quiet_hearth_keepsake_${kind.name.lowercase()}"
                    ) {
                        Image(
                            painter = painterResource(asset.drawableRes),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.Center,
                            colorFilter = warmCandlelightFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}")
                        )
                    }
                }

                is HearthKeepsakeAsset.AnchoredSprite -> {
                    val spriteSize = baseSpriteSize * kind.sizeScale
                    val xOffset = artOriginX + (artWidth * kind.xFraction) - (spriteSize / 2f)
                    val yOffset = artOriginY + (artHeight * kind.yFraction) - (spriteSize / 2f)
                    AnimatedVisibility(
                        visible = isVisible,
                        enter = if (reducedMotion) EnterTransition.None else fadeIn(tween(260)),
                        exit = if (reducedMotion) ExitTransition.None else fadeOut(tween(180)),
                        modifier = Modifier
                            .offset(x = xOffset, y = yOffset)
                            .size(spriteSize),
                        label = "quiet_hearth_keepsake_${kind.name.lowercase()}"
                    ) {
                        PainterlyAnchoredKeepsakeSprite(
                            drawableRes = asset.drawableRes,
                            hasGroundContactShadow = kind.hasGroundContactShadow,
                            candlelightPulse = candlelightPulse,
                            warmCandlelightFilter = warmCandlelightFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

/**
 * Composites a standalone hand-painted WebP cutout into the warm dark-fantasy tavern scene with:
 * - a soft dark umber (`#1A1410`) surface/wall contact shadow underneath so it rests naturally on
 *   stone, wood, or rug rather than floating like a sticker, and
 * - subtle warm firelight tinting (`#E8A44C` highlights) synchronized with the hearth glow.
 */
@Composable
private fun PainterlyAnchoredKeepsakeSprite(
    @DrawableRes drawableRes: Int,
    hasGroundContactShadow: Boolean,
    candlelightPulse: Float,
    warmCandlelightFilter: ColorFilter,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            if (hasGroundContactShadow) {
                // Soft elliptical surface contact shadow grounded beneath the prop
                val shadowCenter = Offset(w * 0.50f, h * 0.84f)
                val shadowRadius = w * 0.44f
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HearthShadowUmber.copy(alpha = 0.68f),
                            HearthShadowUmber.copy(alpha = 0.34f),
                            Color.Transparent
                        ),
                        center = shadowCenter,
                        radius = shadowRadius
                    ),
                    topLeft = Offset(w * 0.08f, h * 0.72f),
                    size = Size(w * 0.84f, h * 0.24f)
                )
            } else {
                // Soft wall/rafter drop shadow behind hanging/draped props
                val dropCenter = Offset(w * 0.54f, h * 0.56f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            HearthShadowUmber.copy(alpha = 0.48f),
                            HearthShadowUmber.copy(alpha = 0.20f),
                            Color.Transparent
                        ),
                        center = dropCenter,
                        radius = w * 0.48f
                    ),
                    radius = w * 0.48f,
                    center = dropCenter
                )
            }

            // Subtle warm hearth firelight rim wash behind/around the prop
            val rimAlpha = 0.06f + 0.04f * candlelightPulse
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        HearthFirelightGold.copy(alpha = rimAlpha),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.48f, h * 0.46f),
                    radius = w * 0.50f
                ),
                radius = w * 0.50f,
                center = Offset(w * 0.48f, h * 0.46f),
                blendMode = BlendMode.Screen
            )
        }

        Image(
            painter = painterResource(drawableRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = warmCandlelightFilter,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Gentle warm candlelight color grading matrix matching `#1A1410` shadows and `#E8A44C` firelight
 * highlights so painted sprites sit harmoniously inside the tavern room's lighting.
 */
private fun buildWarmCandlelightColorFilter(pulse: Float): ColorFilter {
    val warmBoost = 0.025f * pulse
    val matrix = ColorMatrix(
        floatArrayOf(
            1.02f + warmBoost, 0f, 0f, 0f, 4f * pulse,
            0f, 0.99f + warmBoost * 0.55f, 0f, 0f, 2f * pulse,
            0f, 0f, 0.92f, 0f, -2f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    return ColorFilter.colorMatrix(matrix)
}

/**
 * Normalized crop rectangle (0f..1f of the 1280×714 full-canvas overlay) around each painted
 * keepsake prop already in `res/drawable/`, keeping thumbnails crisp and density-independent.
 */
private data class NormalizedOverlayCrop(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

private fun fullCanvasOverlayThumbnailCrop(kind: HearthKeepsakeKind): NormalizedOverlayCrop? = when (kind) {
    // overlay_keepsake_mount.webp: 1280×714, trim=152×116+804+480 (+10px transparent margin)
    HearthKeepsakeKind.LEVEL_40_BRIDLE -> NormalizedOverlayCrop(
        left = 794f / 1280f,
        top = 470f / 714f,
        width = 172f / 1280f,
        height = 136f / 714f
    )
    // overlay_keepsake_level60.webp: 1280×714, trim=140×124+942+554 (+10px transparent margin)
    HearthKeepsakeKind.LEVEL_60_CREST -> NormalizedOverlayCrop(
        left = 932f / 1280f,
        top = 544f / 714f,
        width = 160f / 1280f,
        height = 144f / 714f
    )
    // overlay_keepsake_alchemy.webp: 1280×714, trim=162×170+942+390 (+10px transparent margin)
    HearthKeepsakeKind.PROF_ALCHEMY_300 -> NormalizedOverlayCrop(
        left = 932f / 1280f,
        top = 380f / 714f,
        width = 182f / 1280f,
        height = 190f / 714f
    )
    else -> null
}

/**
 * Thumbnail shown inside `MaruSketchbookSheet` rows (never overlaid on the Hearth painting).
 * Uses the standalone painted sprite when present in `res/drawable-nodpi/keepsake_<id>.webp`,
 * or crops an existing hand-painted full-canvas overlay in `res/drawable/` preserving aspect ratio;
 * otherwise displays a warm dark-fantasy medallion emblem matching the Sketchbook sheet.
 */
@Composable
fun SketchbookKeepsakeThumbnail(
    kind: HearthKeepsakeKind,
    isUnlocked: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val asset = remember(context, kind) { resolveHearthKeepsakeAsset(context, kind) }
    val overlayCrop = remember(asset, kind) {
        if (asset is HearthKeepsakeAsset.FullCanvasOverlay) fullCanvasOverlayThumbnailCrop(kind)
        else null
    }
    val grayscaleFilter = remember(isUnlocked) {
        if (isUnlocked) null
        else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.15f) })
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.radialGradient(
                    colors = if (isUnlocked) {
                        listOf(
                            HearthFirelightGold.copy(alpha = 0.24f),
                            HearthShadowUmber.copy(alpha = 0.92f)
                        )
                    } else {
                        listOf(
                            HearthShadowUmber.copy(alpha = 0.65f),
                            HearthShadowUmber.copy(alpha = 0.92f)
                        )
                    }
                )
            )
            .border(
                width = 1.dp,
                color = if (isUnlocked) {
                    HearthFirelightGold.copy(alpha = 0.55f)
                } else {
                    HearthFirelightGold.copy(alpha = 0.16f)
                },
                shape = RoundedCornerShape(10.dp)
            )
    ) {
        when {
            asset is HearthKeepsakeAsset.AnchoredSprite -> {
                Image(
                    painter = painterResource(asset.drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = grayscaleFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (isUnlocked) 1f else 0.45f)
                        .testTag("sketchbook_keepsake_artwork_${kind.name.lowercase()}")
                )
            }

            asset is HearthKeepsakeAsset.FullCanvasOverlay && overlayCrop != null -> {
                val bitmap = ImageBitmap.imageResource(id = asset.drawableRes)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .alpha(if (isUnlocked) 1f else 0.45f)
                        .testTag("sketchbook_keepsake_artwork_${kind.name.lowercase()}")
                ) {
                    val bmpW = bitmap.width
                    val bmpH = bitmap.height
                    if (bmpW <= 0 || bmpH <= 0 || size.width <= 0f || size.height <= 0f) return@Canvas
                    val srcX = (bmpW * overlayCrop.left).roundToInt().coerceIn(0, bmpW - 1)
                    val srcY = (bmpH * overlayCrop.top).roundToInt().coerceIn(0, bmpH - 1)
                    val srcW = (bmpW * overlayCrop.width).roundToInt().coerceIn(1, bmpW - srcX)
                    val srcH = (bmpH * overlayCrop.height).roundToInt().coerceIn(1, bmpH - srcY)
                    val scale = minOf(size.width / srcW.toFloat(), size.height / srcH.toFloat())
                    val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
                    val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
                    val dstX = ((size.width - dstW) / 2f).roundToInt()
                    val dstY = ((size.height - dstH) / 2f).roundToInt()
                    drawImage(
                        image = bitmap,
                        srcOffset = IntOffset(srcX, srcY),
                        srcSize = IntSize(srcW, srcH),
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                        colorFilter = grayscaleFilter
                    )
                }
            }

            else -> {
                val emblemIcon = when {
                    !isUnlocked -> Icons.Filled.Lock
                    kind.category == HearthKeepsakeCategory.LEVEL_MILESTONES -> Icons.Filled.EmojiEvents
                    kind.category == HearthKeepsakeCategory.PROFESSION_MASTERY -> Icons.Filled.Build
                    kind.category == HearthKeepsakeCategory.ECONOMY_AH -> Icons.Filled.Storefront
                    kind.category == HearthKeepsakeCategory.HABITS_SYNCS -> Icons.Filled.Sync
                    else -> Icons.Filled.AutoAwesome
                }
                Icon(
                    imageVector = emblemIcon,
                    contentDescription = null,
                    tint = if (isUnlocked) HearthFirelightGold else HearthFirelightGold.copy(alpha = 0.34f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
