package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Hardware
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Phishing
import androidx.compose.material.icons.filled.PrecisionManufacturing
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Signpost
import androidx.compose.material.icons.filled.SoupKitchen
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.WbIncandescent
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.HearthKeepsakeKind
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Exact native aspect ratio of `img_maru_campfire_quiet_sleep.webp` (`1280×714`). */
internal const val HEARTH_QUIET_ARTWORK_ASPECT_RATIO = 1280f / 714f

private val HearthShadowUmber = Color(0xFF1A1410)
private val HearthFirelightGold = Color(0xFFE8A44C)

/**
 * Resolved hand-painted raster asset for a [HearthKeepsakeKind] in the Campfire room environment.
 * Only real painted WebP/PNG drawables explicitly verified for room placement are ever drawn on
 * the Hearth illustration—never flat icons, geometric vector placeholders, or Sketchbook-only
 * `keepsake_thumb_*` thumbnails.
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
 * Dynamically discovers a hand-painted keepsake raster asset for [kind] in the Campfire room:
 * 1. First looks for `res/drawable-nodpi/keepsake_<id>.webp` (via [HearthKeepsakeKind.spriteDrawableName])
 *    when placement, scale, and lighting have been deliberately verified for the Hearth painting.
 * 2. Falls back to any existing hand-painted full-canvas overlay already verified in `res/drawable/`.
 * 3. Returns `null` when no room-verified painted raster asset exists yet, keeping the Hearth painting clean.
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

private val CatchingTheLight = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            1.40f, 0f, 0f, 0f, 14f,
            0f, 1.30f, 0f, 0f, 9f,
            0f, 0f, 1.12f, 0f, 2f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

/**
 * Lets the keepsake the player is looking at catch the light: its own painting, a little brighter, over itself.
 * [strength] is read while drawing. It keeps to the object, because the overlays carry scraps of the table too.
 */
@Composable
internal fun HearthKeepsakeHighlight(prop: HearthSceneProp, strength: () -> Float, modifier: Modifier = Modifier) {
    val drawableRes = prop.keepsake?.let(MaruMascotResolver::legacyQuietKeepsakeOverlayRes) ?: return
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.Center,
        colorFilter = CatchingTheLight,
        modifier = modifier
            .fillMaxSize()
            .onlyAt(
                area = Rect(
                    prop.xFraction - 0.047f, prop.yFraction - 0.092f, prop.xFraction + 0.047f, prop.yFraction + 0.092f
                ),
                aspectRatio = HEARTH_QUIET_ARTWORK_ASPECT_RATIO,
                alpha = strength
            )
            .testTag("campfire_keepsake_highlight_${prop.id}")
    )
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
 * Normalized crop rectangle (0f..1f of a `1280×714` full-canvas overlay) around each painted
 * keepsake prop already in `res/drawable/`, keeping thumbnails crisp and density-independent.
 */
data class NormalizedOverlayCrop(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/**
 * Resolved visual asset for a [HearthKeepsakeKind] inside `MaruSketchbookSheet` and
 * `HearthKeepsakeStoryDialog`.
 *
 * Intentionally decoupled from [HearthKeepsakeAsset] so Sketchbook illustrations
 * (`res/drawable-nodpi/keepsake_thumb_<id>.webp`) and Sketchbook-only overlay crops
 * (such as `overlay_keepsake_mug.webp`) work independently without ever placing unverified
 * props into the Campfire room environment.
 *
 * See `docs/KEEPSAKE_ARTWORK_MANIFEST.md` for the full 33-keepsake asset inventory and
 * auto-discovery naming convention.
 */
sealed interface SketchbookKeepsakeAsset {
    /**
     * Dedicated transparent hand-painted WebP illustration discovered automatically from
     * `res/drawable-nodpi/keepsake_thumb_<id>.webp` or `res/drawable-nodpi/keepsake_<id>.webp`.
     */
    data class StandaloneIllustration(@DrawableRes val drawableRes: Int) : SketchbookKeepsakeAsset

    /**
     * Reused hand-painted full-canvas (`1280×714`) transparent WebP overlay in `res/drawable/`
     * cropped cleanly around the painted object and cached in [CroppedOverlayBitmapCache].
     */
    data class CroppedOverlay(
        @DrawableRes val drawableRes: Int,
        val crop: NormalizedOverlayCrop
    ) : SketchbookKeepsakeAsset

    /**
     * Distinct, thematically appropriate fallback icon used until a matching painted
     * `keepsake_thumb_<id>.webp` asset is added to `res/drawable-nodpi/`.
     * Renders a verified Classic WoW icon when available/cached and gracefully falls back to
     * the offline Material [icon] vector when offline or uncached.
     */
    data class ThematicFallbackIcon(
        val icon: ImageVector,
        val wowIconName: String? = null
    ) : SketchbookKeepsakeAsset
}

/**
 * Expected auto-discovered Sketchbook illustration drawable name for [HearthKeepsakeKind], e.g.
 * `keepsake_thumb_level_10_signpost` (`app/src/main/res/drawable-nodpi/keepsake_thumb_level_10_signpost.webp`).
 */
val HearthKeepsakeKind.sketchbookThumbnailDrawableName: String
    get() = "keepsake_thumb_${spriteDrawableName.removePrefix("keepsake_")}"

private data class SketchbookOverlayCropSpec(
    @DrawableRes val drawableRes: Int,
    val crop: NormalizedOverlayCrop
)

private fun sketchbookReusableOverlayCrop(kind: HearthKeepsakeKind): SketchbookOverlayCropSpec? = when (kind) {
    // overlay_keepsake_mount.webp: 1280×714, trim=152×116+804+480 (+10px transparent margin)
    HearthKeepsakeKind.LEVEL_40_BRIDLE -> SketchbookOverlayCropSpec(
        drawableRes = R.drawable.overlay_keepsake_mount,
        crop = NormalizedOverlayCrop(
            left = 794f / 1280f,
            top = 470f / 714f,
            width = 172f / 1280f,
            height = 136f / 714f
        )
    )
    // overlay_keepsake_level60.webp: 1280×714, trim=140×124+942+554 (+10px transparent margin)
    HearthKeepsakeKind.LEVEL_60_CREST -> SketchbookOverlayCropSpec(
        drawableRes = R.drawable.overlay_keepsake_level60,
        crop = NormalizedOverlayCrop(
            left = 932f / 1280f,
            top = 544f / 714f,
            width = 160f / 1280f,
            height = 144f / 714f
        )
    )
    // overlay_keepsake_alchemy.webp: 1280×714, trim=162×170+942+390 (+10px transparent margin)
    HearthKeepsakeKind.PROF_ALCHEMY_300 -> SketchbookOverlayCropSpec(
        drawableRes = R.drawable.overlay_keepsake_alchemy,
        crop = NormalizedOverlayCrop(
            left = 932f / 1280f,
            top = 380f / 714f,
            width = 182f / 1280f,
            height = 190f / 714f
        )
    )
    // overlay_keepsake_mug.webp: 1280×714, trim=168×152+554+472 (+10px transparent margin)
    // Reused safely for Sketchbook only; Campfire room placement remains untouched.
    HearthKeepsakeKind.HEARTH_STREAK_7D -> SketchbookOverlayCropSpec(
        drawableRes = R.drawable.overlay_keepsake_mug,
        crop = NormalizedOverlayCrop(
            left = 544f / 1280f,
            top = 462f / 714f,
            width = 188f / 1280f,
            height = 172f / 714f
        )
    )
    else -> null
}

/**
 * Distinct per-keepsake thematic Material vector fallback icon (avoids generic repeated trophies
 * and locks while clearly differentiating each keepsake until painted WebP art is added).
 */
internal fun thematicFallbackIconFor(kind: HearthKeepsakeKind): ImageVector = when (kind) {
    HearthKeepsakeKind.LEVEL_10_SIGNPOST -> Icons.Filled.Signpost
    HearthKeepsakeKind.LEVEL_20_SATCHEL -> Icons.Filled.Backpack
    HearthKeepsakeKind.LEVEL_30_LANTERN -> Icons.Filled.WbIncandescent
    HearthKeepsakeKind.LEVEL_40_BRIDLE -> Icons.Filled.Explore
    HearthKeepsakeKind.LEVEL_50_ASTROLABE -> Icons.Filled.Public
    HearthKeepsakeKind.LEVEL_55_PENNANT -> Icons.Filled.Flag
    HearthKeepsakeKind.LEVEL_60_CREST -> Icons.Filled.Star
    HearthKeepsakeKind.PROF_SKILL_150 -> Icons.Filled.Straighten
    HearthKeepsakeKind.PROF_SKILL_225 -> Icons.Filled.WorkspacePremium
    HearthKeepsakeKind.PROF_DUAL_300 -> Icons.Filled.MilitaryTech
    HearthKeepsakeKind.RECIPE_COLLECTOR_10 -> Icons.AutoMirrored.Filled.MenuBook
    HearthKeepsakeKind.CRAFT_TRACKER_FIRST -> Icons.Filled.Balance
    HearthKeepsakeKind.PROF_ALCHEMY_300 -> Icons.Filled.Science
    HearthKeepsakeKind.PROF_HERBALISM_300 -> Icons.Filled.LocalFlorist
    HearthKeepsakeKind.PROF_MINING_300 -> Icons.Filled.Diamond
    HearthKeepsakeKind.PROF_BLACKSMITHING_300 -> Icons.Filled.Hardware
    HearthKeepsakeKind.PROF_ENGINEERING_300 -> Icons.Filled.PrecisionManufacturing
    HearthKeepsakeKind.PROF_ENCHANTING_300 -> Icons.Filled.AutoFixHigh
    HearthKeepsakeKind.PROF_TAILORING_300 -> Icons.Filled.Checkroom
    HearthKeepsakeKind.PROF_LEATHERWORKING_300 -> Icons.Filled.Shield
    HearthKeepsakeKind.PROF_SKINNING_300 -> Icons.Filled.ContentCut
    HearthKeepsakeKind.PROF_COOKING_300 -> Icons.Filled.SoupKitchen
    HearthKeepsakeKind.PROF_FISHING_300 -> Icons.Filled.Phishing
    HearthKeepsakeKind.PROF_FIRST_AID_300 -> Icons.Filled.MedicalServices
    HearthKeepsakeKind.EPIC_GEAR_TOME -> Icons.Filled.AutoStories
    HearthKeepsakeKind.FIRST_VERIFIED_AH_DEAL -> Icons.Filled.Gavel
    HearthKeepsakeKind.COFFERS_100G -> Icons.Filled.MonetizationOn
    HearthKeepsakeKind.COFFERS_500G -> Icons.Filled.Savings
    HearthKeepsakeKind.COFFERS_1000G -> Icons.Filled.AccountBalance
    HearthKeepsakeKind.SUFFIX_SCAVENGER -> Icons.Filled.Search
    HearthKeepsakeKind.FIRST_LUA_IMPORT -> Icons.Filled.Description
    HearthKeepsakeKind.FULL_KIT_FRESH -> Icons.Filled.Schedule
    HearthKeepsakeKind.HEARTH_STREAK_7D -> Icons.Filled.LocalFireDepartment
}

/**
 * Resolves the Sketchbook illustration/thumbnail asset for [kind]:
 * 1. Dedicated Sketchbook WebP illustration in `res/drawable-nodpi/keepsake_thumb_<id>.webp`
 *    (auto-discovered at runtime so future illustrations require zero Kotlin edits).
 * 2. Standalone room sprite in `res/drawable-nodpi/keepsake_<id>.webp` if present.
 * 3. Reused painted full-canvas overlay crop from `res/drawable/overlay_keepsake_*.webp`.
 * 4. Distinct per-keepsake thematic Material vector fallback icon.
 */
fun resolveSketchbookKeepsakeAsset(
    context: Context,
    kind: HearthKeepsakeKind
): SketchbookKeepsakeAsset {
    val thumbRes = context.resources.getIdentifier(
        kind.sketchbookThumbnailDrawableName,
        "drawable",
        context.packageName
    )
    if (thumbRes != 0) {
        return SketchbookKeepsakeAsset.StandaloneIllustration(thumbRes)
    }
    val spriteRes = context.resources.getIdentifier(
        kind.spriteDrawableName,
        "drawable",
        context.packageName
    )
    if (spriteRes != 0) {
        return SketchbookKeepsakeAsset.StandaloneIllustration(spriteRes)
    }
    val overlaySpec = sketchbookReusableOverlayCrop(kind)
    if (overlaySpec != null) {
        return SketchbookKeepsakeAsset.CroppedOverlay(
            drawableRes = overlaySpec.drawableRes,
            crop = overlaySpec.crop
        )
    }
    return SketchbookKeepsakeAsset.ThematicFallbackIcon(
        icon = thematicFallbackIconFor(kind),
        wowIconName = com.example.domain.WowIconResolver.keepsakeFallbackIconName(kind)
    )
}

/**
 * Small bounded LRU cache storing only the tiny cropped keepsake regions (~180×180 px) sliced
 * out of `1280×714` full-canvas overlays so scrolling `LazyColumn` never decodes full-canvas
 * bitmaps repeatedly or retains full-canvas memory.
 */
private object CroppedOverlayBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(8)

    fun getOrLoad(
        context: Context,
        @DrawableRes drawableRes: Int,
        crop: NormalizedOverlayCrop
    ): ImageBitmap? {
        val key = "${drawableRes}_${crop.left}_${crop.top}_${crop.width}_${crop.height}"
        cache.get(key)?.let { return it }
        val decoded = runCatching {
            BitmapFactory.decodeResource(context.resources, drawableRes)
        }.getOrNull() ?: return null
        return try {
            val bmpW = decoded.width
            val bmpH = decoded.height
            if (bmpW <= 0 || bmpH <= 0) return null
            val srcX = (bmpW * crop.left).roundToInt().coerceIn(0, bmpW - 1)
            val srcY = (bmpH * crop.top).roundToInt().coerceIn(0, bmpH - 1)
            val srcW = (bmpW * crop.width).roundToInt().coerceIn(1, bmpW - srcX)
            val srcH = (bmpH * crop.height).roundToInt().coerceIn(1, bmpH - srcY)
            val cropped = Bitmap.createBitmap(decoded, srcX, srcY, srcW, srcH)
            if (cropped !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            val imageBitmap = cropped.asImageBitmap()
            cache.put(key, imageBitmap)
            imageBitmap
        } catch (_: Throwable) {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
            null
        }
    }
}

/**
 * Thumbnail shown inside `MaruSketchbookSheet` rows and `HearthKeepsakeStoryDialog` (never overlaid
 * on the Hearth painting).
 *
 * - Unlocked keepsakes display a warm firelight medallion frame (with a crisp aged-brass highlight
 *   when [isNew] is true — no neon glow or bouncing).
 * - Locked keepsakes retain an understated, recognizable desaturated preview (for illustrated or
 *   cropped keepsakes) or quiet thematic silhouette icon (for temporary fallback icons).
 */
@Composable
fun SketchbookKeepsakeThumbnail(
    kind: HearthKeepsakeKind,
    isUnlocked: Boolean,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    cornerRadius: Dp = 10.dp,
    iconSize: Dp = 21.dp,
    artworkTestTag: String? = null,
    assetResolver: (Context, HearthKeepsakeKind) -> SketchbookKeepsakeAsset = ::resolveSketchbookKeepsakeAsset
) {
    val context = LocalContext.current
    val asset = remember(context, kind, assetResolver) { assetResolver(context, kind) }
    val lockedDesaturationFilter = remember(isUnlocked) {
        if (isUnlocked) null
        else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.10f) })
    }
    val shape = RoundedCornerShape(cornerRadius)
    val resolvedArtworkTag = artworkTestTag ?: "sketchbook_keepsake_artwork_${kind.name.lowercase()}"
    val resolvedFallbackTag = artworkTestTag ?: "sketchbook_keepsake_fallback_${kind.name.lowercase()}"

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .background(
                Brush.radialGradient(
                    colors = when {
                        isUnlocked && isNew -> listOf(
                            HearthFirelightGold.copy(alpha = 0.32f),
                            HearthShadowUmber.copy(alpha = 0.90f)
                        )
                        isUnlocked -> listOf(
                            HearthFirelightGold.copy(alpha = 0.22f),
                            HearthShadowUmber.copy(alpha = 0.92f)
                        )
                        else -> listOf(
                            HearthShadowUmber.copy(alpha = 0.62f),
                            HearthShadowUmber.copy(alpha = 0.92f)
                        )
                    }
                )
            )
            .border(
                width = if (isUnlocked && isNew) 1.25.dp else 1.dp,
                color = when {
                    isUnlocked && isNew -> HearthFirelightGold.copy(alpha = 0.82f)
                    isUnlocked -> HearthFirelightGold.copy(alpha = 0.52f)
                    else -> HearthFirelightGold.copy(alpha = 0.16f)
                },
                shape = shape
            )
    ) {
        when (asset) {
            is SketchbookKeepsakeAsset.StandaloneIllustration -> {
                Image(
                    painter = painterResource(asset.drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = lockedDesaturationFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp)
                        .alpha(if (isUnlocked) 1f else 0.38f)
                        .testTag(resolvedArtworkTag)
                )
            }

            is SketchbookKeepsakeAsset.CroppedOverlay -> {
                val cachedCrop = remember(context, asset.drawableRes, asset.crop) {
                    CroppedOverlayBitmapCache.getOrLoad(context, asset.drawableRes, asset.crop)
                }
                if (cachedCrop != null) {
                    Image(
                        bitmap = cachedCrop,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = lockedDesaturationFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                            .alpha(if (isUnlocked) 1f else 0.38f)
                            .testTag(resolvedArtworkTag)
                    )
                } else {
                    val bitmap = ImageBitmap.imageResource(id = asset.drawableRes)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(3.dp)
                            .alpha(if (isUnlocked) 1f else 0.38f)
                            .testTag(resolvedArtworkTag)
                    ) {
                        val bmpW = bitmap.width
                        val bmpH = bitmap.height
                        if (bmpW <= 0 || bmpH <= 0 || size.width <= 0f || size.height <= 0f) return@Canvas
                        val srcX = (bmpW * asset.crop.left).roundToInt().coerceIn(0, bmpW - 1)
                        val srcY = (bmpH * asset.crop.top).roundToInt().coerceIn(0, bmpH - 1)
                        val srcW = (bmpW * asset.crop.width).roundToInt().coerceIn(1, bmpW - srcX)
                        val srcH = (bmpH * asset.crop.height).roundToInt().coerceIn(1, bmpH - srcY)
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
                            colorFilter = lockedDesaturationFilter
                        )
                    }
                }
            }

            is SketchbookKeepsakeAsset.ThematicFallbackIcon -> {
                if (asset.wowIconName != null) {
                    WowIconBadge(
                        iconName = asset.wowIconName,
                        size = (iconSize * 1.45f).coerceAtLeast(28.dp),
                        cornerRadius = (cornerRadius - 3.dp).coerceAtLeast(6.dp),
                        borderColor = null,
                        borderWidth = 0.dp,
                        backgroundColor = Color.Transparent,
                        contentDescription = null,
                        colorFilter = lockedDesaturationFilter,
                        iconAlpha = if (isUnlocked) 1f else 0.38f,
                        modifier = Modifier.testTag(resolvedFallbackTag),
                        fallback = {
                            Icon(
                                imageVector = asset.icon,
                                contentDescription = null,
                                tint = if (isUnlocked) HearthFirelightGold else HearthFirelightGold.copy(alpha = 0.34f),
                                modifier = Modifier.size(iconSize)
                            )
                        }
                    )
                } else {
                    Icon(
                        imageVector = asset.icon,
                        contentDescription = null,
                        tint = if (isUnlocked) HearthFirelightGold else HearthFirelightGold.copy(alpha = 0.34f),
                        modifier = Modifier
                            .size(iconSize)
                            .testTag(resolvedFallbackTag)
                    )
                }
            }
        }
    }
}

