package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlin.math.roundToInt

private const val SHIBA_M_BASELINE_FRACTION = 0.955f
private const val SHIBA_M_WIDTH_TO_HEIGHT_RATIO = 1.12f

/**
 * Compact integrated "Maru" header wordmark:
 * - A single unified custom-drawn serif capital "M" whose left and right peaks grow seamlessly
 *   into gently curved, warm amber-filled Shiba Inu ears with cream outer fur rims and darker
 *   amber-brown inner ear folds (zero horizontal serif bar or detached pasted ears).
 * - Immediately followed by tightly kerned serif "aru" sharing the same vertical cream-to-amber
 *   metallic gradient (#FFF4DC -> #F3C37B -> #E09645) and mathematically locked on FirstBaseline.
 */
@Composable
fun MaruWordmarkGraphic(
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    isLightSurface: Boolean = MaterialTheme.colorScheme.surface.luminance() > 0.5f
) {
    val creamTop = if (isLightSurface) Color(0xFF4A2E12) else Color(0xFFFFF4DC)
    val amberMid = if (isLightSurface) Color(0xFF8B531A) else Color(0xFFF3C37B)
    val amberBottom = if (isLightSurface) Color(0xFFB56E22) else Color(0xFFE09645)
    val serifFootAccent = if (isLightSurface) Color(0xFF6B3F16) else Color(0xFFF5D5A3)
    val earCreamRim = if (isLightSurface) Color(0xFF3E260E) else Color(0xFFFFF3DC)
    val earFurTop = if (isLightSurface) Color(0xFFD99442) else Color(0xFFF3B96B)
    val earFurBottom = if (isLightSurface) Color(0xFFAC611F) else Color(0xFFD98536)
    val earInnerFold = if (isLightSurface) Color(0xFF7B3E13) else Color(0xFFA85D22)
    val earInnerDeep = if (isLightSurface) Color(0xFF56280B) else Color(0xFF7A3E15)

    val scaleFactor = height.value / 32f
    val aruFontSize = (28f * scaleFactor).sp
    val density = LocalDensity.current
    // Size the custom 'M' glyph proportionally to the exact scaled sp size of "aru"
    // so both parts stay locked at any height (32dp, 96dp) and system fontScale (1.0x, 1.3x).
    val mGlyphHeightDp = with(density) { (29.2f * scaleFactor).sp.toDp() }
    val mGlyphWidthDp = mGlyphHeightDp * SHIBA_M_WIDTH_TO_HEIGHT_RATIO
    val topClearance = (6f * scaleFactor).dp
    val kerningOverlap = (-2.2f * scaleFactor).dp

    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = modifier
            .heightIn(min = height)
            .padding(top = topClearance)
            .testTag("top_bar_brand_wordmark")
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.Start
        ) {
            Canvas(
                modifier = Modifier
                    .size(width = mGlyphWidthDp, height = mGlyphHeightDp)
                    .alignBy { measured ->
                        (measured.measuredHeight * SHIBA_M_BASELINE_FRACTION).roundToInt()
                    }
                    .testTag("top_bar_brand_shiba_m")
            ) {
                drawUnifiedShibaMGlyph(
                    creamTop = creamTop,
                    amberMid = amberMid,
                    amberBottom = amberBottom,
                    serifFootAccent = serifFootAccent,
                    earCreamRim = earCreamRim,
                    earFurTop = earFurTop,
                    earFurBottom = earFurBottom,
                    earInnerFold = earInnerFold,
                    earInnerDeep = earInnerDeep
                )
            }

            Text(
                text = "aru",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = aruFontSize,
                    lineHeight = (30f * scaleFactor).sp,
                    letterSpacing = (-0.25f * scaleFactor).sp,
                    // Align gradient stops to the lowercase x-height band so "aru" displays
                    // the full cream-to-amber metallic sheen matching the custom "M".
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.24f to creamTop,
                            0.58f to amberMid,
                            0.88f to amberBottom
                        )
                    ),
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                softWrap = false,
                maxLines = 1,
                modifier = Modifier
                    .alignByBaseline()
                    .offset(x = kerningOverlap)
                    .clearAndSetSemantics {}
            )
        }
    }
}

private fun DrawScope.drawUnifiedShibaMGlyph(
    creamTop: Color,
    amberMid: Color,
    amberBottom: Color,
    serifFootAccent: Color,
    earCreamRim: Color,
    earFurTop: Color,
    earFurBottom: Color,
    earInnerFold: Color,
    earInnerDeep: Color
) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return

    val baselineY = h * SHIBA_M_BASELINE_FRACTION

    // 1. Unified single silhouette path: wide, graceful serif 'M' with sturdy slightly flared
    //    stems, crisp bottom serif feet, a low open central V-valley (~45% of cap height),
    //    and two rounded-triangular Shiba Inu ears growing directly out of the left/right peaks.
    val unifiedMPath = Path().apply {
        // Left bottom serif foot (flat on baseline)
        moveTo(w * 0.045f, baselineY)
        lineTo(w * 0.315f, baselineY)
        lineTo(w * 0.315f, h * 0.920f)
        // Inner-left serif foot bracket sweeping up into sturdy left stem
        cubicTo(
            w * 0.268f, h * 0.914f,
            w * 0.242f, h * 0.890f,
            w * 0.240f, h * 0.836f
        )
        // Inner edge of left stem rising smoothly to meet underside of central V
        cubicTo(
            w * 0.238f, h * 0.695f,
            w * 0.241f, h * 0.562f,
            w * 0.245f, h * 0.468f
        )
        // Underside of central V plunging down to a crisp low apex
        cubicTo(
            w * 0.335f, h * 0.580f,
            w * 0.425f, h * 0.700f,
            w * 0.487f, h * 0.782f
        )
        // Crisp serif-crafted bottom V point
        quadraticTo(w * 0.500f, h * 0.798f, w * 0.513f, h * 0.782f)
        // Underside of right V rising symmetrically to right stem
        cubicTo(
            w * 0.575f, h * 0.700f,
            w * 0.665f, h * 0.580f,
            w * 0.755f, h * 0.468f
        )
        // Inner edge of right stem descending to right serif bracket
        cubicTo(
            w * 0.759f, h * 0.562f,
            w * 0.762f, h * 0.695f,
            w * 0.760f, h * 0.836f
        )
        // Inner-right serif foot bracket
        cubicTo(
            w * 0.758f, h * 0.890f,
            w * 0.732f, h * 0.914f,
            w * 0.685f, h * 0.920f
        )
        // Right bottom serif foot (flat on baseline)
        lineTo(w * 0.685f, baselineY)
        lineTo(w * 0.955f, baselineY)
        lineTo(w * 0.955f, h * 0.920f)
        // Outer-right serif foot bracket sweeping up into outer edge of right stem
        cubicTo(
            w * 0.905f, h * 0.912f,
            w * 0.882f, h * 0.884f,
            w * 0.878f, h * 0.828f
        )
        // Outer right stem rising slightly outward into right Shiba ear base (no horizontal bar)
        cubicTo(
            w * 0.875f, h * 0.685f,
            w * 0.882f, h * 0.545f,
            w * 0.896f, h * 0.435f
        )
        // Right Shiba ear outer contour: smooth outward cheek curve rising to gently pointed tip
        cubicTo(
            w * 0.934f, h * 0.305f,
            w * 0.916f, h * 0.145f,
            w * 0.858f, h * 0.064f
        )
        // Rounded-triangular Shiba right ear tip
        cubicTo(
            w * 0.840f, h * 0.042f,
            w * 0.816f, h * 0.048f,
            w * 0.788f, h * 0.080f
        )
        // Right ear inner slope sweeping continuously down into the low central V-valley
        cubicTo(
            w * 0.695f, h * 0.195f,
            w * 0.592f, h * 0.408f,
            w * 0.514f, h * 0.562f
        )
        // Smooth low V-valley saddle (~45% of cap height)
        quadraticTo(w * 0.500f, h * 0.584f, w * 0.486f, h * 0.562f)
        // Left ear inner slope sweeping continuously up to left Shiba ear tip
        cubicTo(
            w * 0.408f, h * 0.408f,
            w * 0.305f, h * 0.195f,
            w * 0.212f, h * 0.080f
        )
        // Rounded-triangular Shiba left ear tip
        cubicTo(
            w * 0.184f, h * 0.048f,
            w * 0.160f, h * 0.042f,
            w * 0.142f, h * 0.064f
        )
        // Left Shiba ear outer contour sweeping smoothly down into left stem shoulder
        cubicTo(
            w * 0.084f, h * 0.145f,
            w * 0.066f, h * 0.305f,
            w * 0.104f, h * 0.435f
        )
        // Outer left stem descending to outer-left serif bracket
        cubicTo(
            w * 0.118f, h * 0.545f,
            w * 0.125f, h * 0.685f,
            w * 0.122f, h * 0.828f
        )
        // Outer-left serif foot bracket
        cubicTo(
            w * 0.118f, h * 0.884f,
            w * 0.095f, h * 0.912f,
            w * 0.045f, h * 0.920f
        )
        close()
    }

    // Metallic vertical cream-to-amber gradient across the unified 'M' body
    val mBodyGradient = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to creamTop,
            0.50f to amberMid,
            1.0f to amberBottom
        ),
        startY = h * 0.04f,
        endY = baselineY
    )
    drawPath(path = unifiedMPath, brush = mBodyGradient)

    // 2. Clipped interior layers: seamless golden-amber Shiba fur gradient across both ear peaks
    //    (full-width rect clipped to unifiedMPath -> zero vertical seams), darker amber-brown inner
    //    ear folds, subtle bottom serif foot sheen, and crisp cream outer fur rim.
    clipPath(unifiedMPath) {
        // Golden-amber Shiba ear fur fill blending seamlessly into the top shoulders of the 'M'
        val earFurBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to earFurTop,
                0.48f to earFurBottom,
                0.78f to earFurBottom.copy(alpha = 0.45f),
                1.0f to Color.Transparent
            ),
            startY = h * 0.05f,
            endY = h * 0.54f
        )
        drawRect(
            brush = earFurBrush,
            topLeft = Offset(0f, h * 0.03f),
            size = Size(w, h * 0.52f)
        )

        // Subtle warm highlight across the bottom serif feet (#F5D5A3)
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.Transparent,
                    0.45f to serifFootAccent.copy(alpha = 0.45f),
                    1.0f to serifFootAccent.copy(alpha = 0.22f)
                ),
                startY = h * 0.905f,
                endY = baselineY
            ),
            topLeft = Offset(0f, h * 0.905f),
            size = Size(w, baselineY - h * 0.905f)
        )

        // 3. Soft darker amber-brown inner ear folds (#A85D22 -> deep shadow) nestled cleanly
        //    inside each Shiba ear with organic rounded-triangular contours.
        val innerEarBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to earInnerDeep,
                0.55f to earInnerFold,
                1.0f to earInnerFold.copy(alpha = 0.78f)
            ),
            startY = h * 0.14f,
            endY = h * 0.43f
        )

        val leftInnerEar = Path().apply {
            moveTo(w * 0.184f, h * 0.155f)
            cubicTo(
                w * 0.134f, h * 0.225f,
                w * 0.128f, h * 0.330f,
                w * 0.158f, h * 0.396f
            )
            cubicTo(
                w * 0.196f, h * 0.382f,
                w * 0.252f, h * 0.392f,
                w * 0.310f, h * 0.420f
            )
            cubicTo(
                w * 0.284f, h * 0.318f,
                w * 0.236f, h * 0.212f,
                w * 0.184f, h * 0.155f
            )
            close()
        }

        val rightInnerEar = Path().apply {
            moveTo(w * 0.816f, h * 0.155f)
            cubicTo(
                w * 0.866f, h * 0.225f,
                w * 0.872f, h * 0.330f,
                w * 0.842f, h * 0.396f
            )
            cubicTo(
                w * 0.804f, h * 0.382f,
                w * 0.748f, h * 0.392f,
                w * 0.690f, h * 0.420f
            )
            cubicTo(
                w * 0.716f, h * 0.318f,
                w * 0.764f, h * 0.212f,
                w * 0.816f, h * 0.155f
            )
            close()
        }

        drawPath(path = leftInnerEar, brush = innerEarBrush)
        drawPath(path = rightInnerEar, brush = innerEarBrush)

        // Delicate warm inner-ear rim glint along the upper inner contour
        val innerRimStroke = Stroke(
            width = (h * 0.017f).coerceAtLeast(0.75f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val leftInnerHighlight = Path().apply {
            moveTo(w * 0.152f, h * 0.365f)
            cubicTo(w * 0.134f, h * 0.295f, w * 0.146f, h * 0.205f, w * 0.184f, h * 0.155f)
            cubicTo(w * 0.228f, h * 0.205f, w * 0.270f, h * 0.298f, w * 0.296f, h * 0.392f)
        }
        val rightInnerHighlight = Path().apply {
            moveTo(w * 0.848f, h * 0.365f)
            cubicTo(w * 0.866f, h * 0.295f, w * 0.854f, h * 0.205f, w * 0.816f, h * 0.155f)
            cubicTo(w * 0.772f, h * 0.205f, w * 0.730f, h * 0.298f, w * 0.704f, h * 0.392f)
        }
        drawPath(path = leftInnerHighlight, color = earFurTop.copy(alpha = 0.62f), style = innerRimStroke)
        drawPath(path = rightInnerHighlight, color = earFurTop.copy(alpha = 0.62f), style = innerRimStroke)

        // 4. Crisp warm cream outer fur rim (#FFF3DC) drawn inside the clipped silhouette so its
        //    outer edge stays razor-sharp against dark backgrounds with zero outer halo.
        val clippedRimStroke = Stroke(
            width = (h * 0.068f).coerceAtLeast(2.2f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val leftEarRim = Path().apply {
            moveTo(w * 0.104f, h * 0.435f)
            cubicTo(
                w * 0.066f, h * 0.305f,
                w * 0.084f, h * 0.145f,
                w * 0.142f, h * 0.064f
            )
            cubicTo(
                w * 0.160f, h * 0.042f,
                w * 0.184f, h * 0.048f,
                w * 0.212f, h * 0.080f
            )
            cubicTo(
                w * 0.295f, h * 0.182f,
                w * 0.382f, h * 0.355f,
                w * 0.455f, h * 0.495f
            )
        }
        val rightEarRim = Path().apply {
            moveTo(w * 0.896f, h * 0.435f)
            cubicTo(
                w * 0.934f, h * 0.305f,
                w * 0.916f, h * 0.145f,
                w * 0.858f, h * 0.064f
            )
            cubicTo(
                w * 0.840f, h * 0.042f,
                w * 0.816f, h * 0.048f,
                w * 0.788f, h * 0.080f
            )
            cubicTo(
                w * 0.705f, h * 0.182f,
                w * 0.618f, h * 0.355f,
                w * 0.545f, h * 0.495f
            )
        }
        val earRimBrush = Brush.verticalGradient(
            colorStops = arrayOf(
                0.0f to earCreamRim,
                0.68f to earCreamRim.copy(alpha = 0.88f),
                1.0f to creamTop.copy(alpha = 0.0f)
            ),
            startY = h * 0.03f,
            endY = h * 0.49f
        )
        drawPath(path = leftEarRim, brush = earRimBrush, style = clippedRimStroke)
        drawPath(path = rightEarRim, brush = earRimBrush, style = clippedRimStroke)
    }
}

/**
 * Compact header brand lockup: custom Shiba-eared "Maru" serif wordmark,
 * slim vertical amber divider (1.dp x 20.dp, #D98A3C), and "A WoW companion" serif subtitle.
 * Exposed to TalkBack as a single unified label ("Maru, a WoW Forever companion")
 * with no duplicate announcements.
 */
@Composable
fun MaruHeaderBrandLockup(
    modifier: Modifier = Modifier,
    wordmarkHeight: Dp = 32.dp
) {
    val unifiedA11yLabel = stringResource(R.string.brand_header_a11y_label)
    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    val dividerColor = Color(0xFFD98A3C)
    val subtitleColor = if (isLightSurface) Color(0xFF5C4326) else Color(0xFFEDE0C8)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .semantics(mergeDescendants = true) {
                contentDescription = unifiedA11yLabel
            }
            .testTag("top_bar_brand_lockup")
    ) {
        MaruWordmarkGraphic(
            height = wordmarkHeight,
            isLightSurface = isLightSurface,
            modifier = Modifier.alignByBaseline()
        )
        Box(
            modifier = Modifier
                .alignByBaseline()
                .padding(horizontal = 6.dp)
                .testTag("top_bar_brand_accent_rule")
        ) {
            Text(
                text = "·",
                color = dividerColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
        Box(
            modifier = Modifier
                .alignByBaseline()
                .testTag("top_bar_brand_subtitle")
        ) {
            Text(
                text = "A WoW companion",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontSize = 13.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp,
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                color = subtitleColor,
                softWrap = false,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clearAndSetSemantics {}
            )
        }
    }
}
