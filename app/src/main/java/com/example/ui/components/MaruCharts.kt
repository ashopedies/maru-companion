package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.DealScore
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MarketItemSnapshot
import com.example.domain.HistoricalPricePoint
import com.example.domain.PeriodDeltaState
import com.example.domain.PriceHistoryCoverage
import com.example.domain.PriceHistoryPeriod
import com.example.domain.PriceMeasure
import com.example.domain.computePricePeriodSummary
import com.example.domain.formatExactCurrency
import com.example.domain.formatGoldCompact
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun MaruCard(
    modifier: Modifier = Modifier,
    accentBorder: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, accentBorder ?: MaterialTheme.maruColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.padding(contentPadding)) {
            content()
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
fun MaruGuideBanner(
    @DrawableRes avatarRes: Int,
    title: String,
    message: String,
    badgeText: String? = null,
    modifier: Modifier = Modifier
) {
    val mascot = LocalMaruMascot.current
    val inferredScene = when (avatarRes) {
        R.drawable.img_maru_anime_merchant_1796557522819 -> MaruMascotScene.MERCHANT
        R.drawable.img_maru_anime_armory_1796557524106 -> MaruMascotScene.ARMORY
        R.drawable.img_maru_anime_hero_1796557522390 -> MaruMascotScene.CAMPFIRE_HERO
        else -> null
    }
    val resolvedRes = inferredScene?.let {
        MaruMascotResolver.resolveDrawableRes(it, mascot.activeClass, mascot.matchClassLook)
    } ?: avatarRes
    val resolvedDesc = inferredScene?.let {
        MaruMascotResolver.contentDescription(it, mascot.activeClass, mascot.matchClassLook)
    } ?: "Maru the Shiba Inu companion"

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = resolvedRes),
                contentDescription = resolvedDesc,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun MaruScreenHeroBanner(
    @DrawableRes avatarRes: Int,
    avatarContentDescription: String,
    title: String,
    subtitle: String,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = avatarRes),
                contentDescription = avatarContentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trailingContent != null) {
                trailingContent()
            }
        }
    }
}

@Composable
fun WowCurrencyText(
    copper: Long,
    modifier: Modifier = Modifier,
    large: Boolean = false
) {
    val absVal = abs(copper)
    val sign = if (copper < 0) "-" else ""
    val g = absVal / 10000
    val s = (absVal % 10000) / 100
    val c = absVal % 100
    val colors = MaterialTheme.maruColors

    val annotated = buildAnnotatedString {
        if (sign.isNotEmpty()) append(sign)
        if (g > 0) {
            withStyle(SpanStyle(color = colors.coinGold, fontWeight = FontWeight.Bold)) {
                append("${g}g")
            }
            if (s > 0 && g < 500) append(" ")
        }
        if (s > 0 && g < 500) {
            withStyle(SpanStyle(color = colors.coinSilver, fontWeight = FontWeight.SemiBold)) {
                append("${s}s")
            }
        }
        if (g == 0L && (c > 0 || s == 0L)) {
            if (s > 0) append(" ")
            withStyle(SpanStyle(color = colors.coinCopper)) {
                append("${c}c")
            }
        }
    }

    Text(
        text = annotated,
        style = if (large) {
            MaterialTheme.typography.titleMedium.copy(fontFamily = maruTabularFontFamily())
        } else {
            MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily())
        },
        modifier = modifier
    )
}

@Composable
fun DealScoreBadge(
    dealScore: DealScore,
    pctVsAvg: Double? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.maruColors
    val (bg, fg) = when (dealScore) {
        DealScore.GREAT_DEAL -> colors.dealGreenContainer to colors.dealGreen
        DealScore.GOOD_BUY -> colors.dealGreenContainer.copy(alpha = 0.7f) to colors.dealGreen
        DealScore.FAIR -> MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
        DealScore.VOLATILE -> colors.volatilityAmberContainer to colors.volatilityAmber
        DealScore.OVERPRICED -> colors.alertRedContainer to colors.alertRed
    }
    val text = if (pctVsAvg != null) {
        val sign = if (pctVsAvg >= 0) "+" else ""
        "${dealScore.label} ($sign${"%.0f".format(pctVsAvg)}%)"
    } else {
        dealScore.label
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(0.75.dp, fg.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

private fun formatHistoryDate(epochMs: Long): String =
    SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))

@Composable
private fun formatInspectionDate(epochMs: Long, period: PriceHistoryPeriod): String {
    if (period != PriceHistoryPeriod.ONE_DAY) {
        return formatHistoryDate(epochMs)
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val is24Hour = remember(context) {
        runCatching { android.text.format.DateFormat.is24HourFormat(context) }.getOrDefault(true)
    }
    val pattern = if (is24Hour) "MMM d, yyyy HH:mm" else "MMM d, yyyy h:mm a"
    return remember(epochMs, is24Hour) {
        SimpleDateFormat(pattern, Locale.getDefault()).format(Date(epochMs))
    }
}

/**
 * Shared stock-quote style Price History section backed strictly by genuine Room observations.
 * Displays:
 * 1. Latest observed price + market + date + exact feed price measure
 * 2. Signed change + % across selected window (1D / 1W / 1M, default 1W)
 * 3. Proportional real-timestamp Canvas line chart with visible dots and tap/drag point inspection
 * 4. Thumb-friendly 1D / 1W / 1M period toggles
 */
internal data class ChartDisplayScale(
    val minCopper: Long,
    val maxCopper: Long,
    val fullMinCopper: Long,
    val fullMaxCopper: Long,
    val isAdjusted: Boolean,
    val belowOutlierCount: Int = 0,
    val aboveOutlierCount: Int = 0,
    val minOutlierCopper: Long? = null,
    val maxOutlierCopper: Long? = null
)

private fun percentileLinear(sorted: List<Long>, p: Double): Double {
    if (sorted.isEmpty()) return 0.0
    if (sorted.size == 1) return sorted[0].toDouble()
    val idx = (p.coerceIn(0.0, 1.0) * (sorted.size - 1))
    val lo = idx.toInt()
    val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
    val frac = idx - lo
    return sorted[lo] + (sorted[hi] - sorted[lo]) * frac
}

/**
 * Computes a conservative outlier-aware vertical display range purely for chart readability.
 * Never removes, smooths, or alters original observations or statistics.
 * Activates only when isolated extreme points (Tukey 3×IQR) materially compress an otherwise
 * populated dataset (at least 8 points, <= 15% outliers, and >= 3× vertical compression).
 */
internal fun computeChartDisplayScale(prices: List<Long>): ChartDisplayScale {
    if (prices.isEmpty()) {
        return ChartDisplayScale(0L, 0L, 0L, 0L, isAdjusted = false)
    }
    val sorted = prices.sorted()
    val fullMin = sorted.first()
    val fullMax = sorted.last()
    val fullSpan = fullMax - fullMin
    val unadjusted = ChartDisplayScale(
        minCopper = fullMin,
        maxCopper = fullMax,
        fullMinCopper = fullMin,
        fullMaxCopper = fullMax,
        isAdjusted = false
    )
    if (sorted.size < 8 || fullSpan <= 0L) return unadjusted

    val q1 = percentileLinear(sorted, 0.25)
    val q3 = percentileLinear(sorted, 0.75)
    val iqr = (q3 - q1).coerceAtLeast(0.0)
    val lowerFence = q1 - 3.0 * iqr
    val upperFence = q3 + 3.0 * iqr

    val inliers = sorted.filter { it.toDouble() in lowerFence..upperFence }
    val belowOutliers = sorted.filter { it.toDouble() < lowerFence }
    val aboveOutliers = sorted.filter { it.toDouble() > upperFence }
    val totalOutliers = belowOutliers.size + aboveOutliers.size

    val minRequiredInliers = maxOf(6, kotlin.math.ceil(sorted.size * 0.75).toInt())
    val maxAllowedOutliers = maxOf(1, (sorted.size * 0.15).toInt())
    if (totalOutliers == 0 || inliers.size < minRequiredInliers || totalOutliers > maxAllowedOutliers) {
        return unadjusted
    }

    val inlierMin = inliers.first()
    val inlierMax = inliers.last()
    val inlierSpan = inlierMax - inlierMin
    if (inlierSpan > 0L) {
        if (fullSpan.toDouble() < inlierSpan.toDouble() * 3.0) {
            return unadjusted
        }
    } else {
        val minJump = maxOf(100L, (inlierMin * 0.25).toLong())
        val maxDeviation = maxOf(
            belowOutliers.firstOrNull()?.let { inlierMin - it } ?: 0L,
            aboveOutliers.lastOrNull()?.let { it - inlierMax } ?: 0L
        )
        if (maxDeviation < minJump) return unadjusted
    }

    val pad = if (inlierSpan > 0L) {
        maxOf(1L, (inlierSpan * 0.12).toLong())
    } else {
        maxOf(100L, (inlierMin * 0.10).toLong())
    }
    val displayMin = if (belowOutliers.isNotEmpty()) {
        (inlierMin - pad).coerceAtLeast(fullMin)
    } else {
        fullMin
    }
    val displayMax = if (aboveOutliers.isNotEmpty()) {
        (inlierMax + pad).coerceAtMost(fullMax)
    } else {
        fullMax
    }
    if (displayMax <= displayMin) return unadjusted

    return ChartDisplayScale(
        minCopper = displayMin,
        maxCopper = displayMax,
        fullMinCopper = fullMin,
        fullMaxCopper = fullMax,
        isAdjusted = true,
        belowOutlierCount = belowOutliers.size,
        aboveOutlierCount = aboveOutliers.size,
        minOutlierCopper = belowOutliers.firstOrNull(),
        maxOutlierCopper = aboveOutliers.lastOrNull()
    )
}

internal fun formatOutlierRangeHint(scale: ChartDisplayScale): String {
    val parts = buildList {
        if (scale.aboveOutlierCount > 0 && scale.maxOutlierCopper != null) {
            val noun = if (scale.aboveOutlierCount == 1) "spike" else "spikes"
            add("${scale.aboveOutlierCount} $noun up to ${formatExactCurrency(scale.maxOutlierCopper)}")
        }
        if (scale.belowOutlierCount > 0 && scale.minOutlierCopper != null) {
            val noun = if (scale.belowOutlierCount == 1) "dip" else "dips"
            add("${scale.belowOutlierCount} $noun down to ${formatExactCurrency(scale.minOutlierCopper)}")
        }
    }
    return parts.joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemPriceHistorySection(
    history: ItemPriceHistoryRecord?,
    fallbackPriceCopper: Long? = null,
    fallbackObservedAtEpochMs: Long? = null,
    fallbackMarketLabel: String = "",
    referenceNowMs: Long = System.currentTimeMillis(),
    modifier: Modifier = Modifier,
    coverage: PriceHistoryCoverage = PriceHistoryCoverage.UNKNOWN,
    hasActiveDealOrSpike: Boolean = false
) {
    val reducedMotion = rememberReducedMotion()
    var selectedPeriod by remember(history?.itemId, fallbackMarketLabel) {
        mutableStateOf(PriceHistoryPeriod.ONE_WEEK)
    }
    var inspectedPointEpochMs by remember(history?.itemId, selectedPeriod) {
        mutableStateOf<Long?>(null)
    }
    var forceFullRange by remember(history?.itemId, selectedPeriod) {
        mutableStateOf(false)
    }

    val effectiveReferenceMs = maxOf(
        referenceNowMs,
        history?.latestQuote?.observedAtEpochMs ?: 0L,
        history?.observations?.maxOfOrNull { it.observedAtEpochMs } ?: 0L
    )
    val summary = remember(history, selectedPeriod, effectiveReferenceMs) {
        computePricePeriodSummary(history, selectedPeriod, effectiveReferenceMs)
    }
    val inspectedPoint = remember(summary.points, inspectedPointEpochMs) {
        inspectedPointEpochMs?.let { ts -> summary.points.firstOrNull { it.observedAtEpochMs == ts } }
    }

    val hasSavedObservations = history?.observations?.isNotEmpty() == true
    val latestSavedPoint = history?.observations?.maxByOrNull { it.observedAtEpochMs }
    // Untracked is only definitive when nothing was ever saved (history may outlive catalog membership).
    val historyNotCollected = coverage == PriceHistoryCoverage.UNTRACKED &&
        !hasSavedObservations && history?.latestQuote == null

    val histQuote = history?.latestQuote
    val fallbackValid = fallbackPriceCopper?.takeIf { it > 0L } != null
    val fallbackObserved = fallbackObservedAtEpochMs?.takeIf { it > 0L }
    // Newest dated quote wins; price and date always come from the same record. The chart stays on recorded points.
    // Candidates: (price, observedMs, isFallback)
    val datedCandidates = buildList<Triple<Long, Long, Boolean>> {
        if (histQuote != null && histQuote.observedAtEpochMs > 0L) {
            add(Triple(histQuote.unitPriceCopper, histQuote.observedAtEpochMs, false))
        }
        if (latestSavedPoint != null && latestSavedPoint.observedAtEpochMs > 0L) {
            add(Triple(latestSavedPoint.unitPriceCopper, latestSavedPoint.observedAtEpochMs, false))
        }
        if (fallbackValid && fallbackObserved != null) {
            add(Triple(fallbackPriceCopper!!, fallbackObserved, true))
        }
    }
    val winner = datedCandidates.maxByOrNull { it.second }
    val useFallback = if (winner != null) winner.third else fallbackValid
    val latestCopper = if (winner != null) winner.first
        else fallbackPriceCopper?.takeIf { it > 0L }
    val latestObservedMs = if (winner != null) winner.second else null
    val marketLabel = (if (useFallback) fallbackMarketLabel.takeIf { it.isNotBlank() } else null)
        ?: histQuote?.marketLabel?.takeIf { it.isNotBlank() }
        ?: history?.marketLabel?.takeIf { it.isNotBlank() }
        ?: fallbackMarketLabel.ifBlank { "Selected market" }
    val measureLabel = (history?.priceMeasure ?: PriceMeasure.LOWEST_UNIT_BUYOUT).displayLabel

    val colors = MaterialTheme.maruColors
    val primaryColor = MaterialTheme.colorScheme.primary
    val trendColor = when {
        summary.state == PeriodDeltaState.TREND && (summary.changeCopper ?: 0L) > 0L -> colors.dealGreen
        summary.state == PeriodDeltaState.TREND && (summary.changeCopper ?: 0L) < 0L -> colors.alertRed
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val lineColor = when {
        summary.state == PeriodDeltaState.TREND && (summary.changeCopper ?: 0L) > 0L -> colors.dealGreen
        summary.state == PeriodDeltaState.TREND && (summary.changeCopper ?: 0L) < 0L -> colors.alertRed
        else -> primaryColor
    }
    val gridColor = colors.cardBorder.copy(alpha = 0.55f)
    val dotOutlineBg = MaterialTheme.colorScheme.surfaceContainerLowest
    val tabularFamily = maruTabularFontFamily()

    val autoScale = remember(summary.points) {
        computeChartDisplayScale(summary.points.map { it.unitPriceCopper })
    }
    val effectiveScale = remember(autoScale, forceFullRange) {
        if (autoScale.isAdjusted && !forceFullRange) {
            autoScale
        } else {
            autoScale.copy(
                minCopper = autoScale.fullMinCopper,
                maxCopper = autoScale.fullMaxCopper,
                isAdjusted = false
            )
        }
    }

    val chartAccessibilityText = remember(
        latestCopper,
        latestObservedMs,
        selectedPeriod,
        summary,
        marketLabel,
        measureLabel,
        effectiveScale
    ) {
        val pricePart = latestCopper?.let { formatExactCurrency(it) } ?: "No recorded price"
        val datePart = latestObservedMs?.let { formatHistoryDate(it) } ?: "unknown date"
        val scaleNote = if (effectiveScale.isAdjusted) {
            " Adjusted scale hides extreme outliers (${formatOutlierRangeHint(effectiveScale)}). Tap Full range to inspect all values."
        } else {
            ""
        }
        "Price history for $marketLabel, $measureLabel. Latest $pricePart on $datePart. " +
            "${selectedPeriod.label} period: ${summary.message}.$scaleNote"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("item_price_history_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "Price history",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

        // 1. Latest observed price + market + date + exact price measure
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (latestCopper != null && latestCopper > 0L) {
                Text(
                    text = formatExactCurrency(latestCopper),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = tabularFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("item_price_history_latest_price")
                )
            } else {
                Text(
                    text = "No observed price yet",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.mutedText,
                    modifier = Modifier.testTag("item_price_history_latest_price")
                )
            }
            val metaLine = buildList {
                add(marketLabel)
                latestObservedMs?.let { add(formatHistoryDate(it)) }
                add(measureLabel)
            }.joinToString(" · ")
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("item_price_history_latest_meta")
            )
        }

        if (historyNotCollected) {
            Text(
                text = "Price history isn’t collected for this item.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.mutedText,
                modifier = Modifier.testTag("item_price_history_not_collected")
            )
            return@Column
        }

        // 2. Price change and percentage across the selected period (clear without color via ▲/▼/Steady)
        if (summary.state != PeriodDeltaState.EMPTY) Text(
            text = summary.message,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = tabularFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = trendColor,
            modifier = Modifier.testTag("item_price_history_delta")
        )

        // Compact outlier notice + Full range toggle (shown ONLY when outlier scaling applies)
        if (autoScale.isAdjusted) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item_price_history_outlier_row"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (!forceFullRange) {
                        "Scaled view · ${formatOutlierRangeHint(autoScale)}"
                    } else {
                        "Full range · ${formatOutlierRangeHint(autoScale)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .align(Alignment.CenterVertically)
                        .padding(end = 8.dp)
                        .testTag("item_price_history_outlier_hint")
                )
                TextButton(
                    onClick = { forceFullRange = !forceFullRange },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .heightIn(min = 32.dp)
                        .testTag("price_history_range_toggle")
                ) {
                    Text(
                        text = if (forceFullRange) "Auto scale" else "Full range",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Selected dot inspection readout when user taps or drags on a recorded point
        if (inspectedPoint != null) {
            val isAboveRange = effectiveScale.isAdjusted && inspectedPoint.unitPriceCopper > effectiveScale.maxCopper
            val isBelowRange = effectiveScale.isAdjusted && inspectedPoint.unitPriceCopper < effectiveScale.minCopper
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, lineColor.copy(alpha = 0.5f)),
                modifier = Modifier
                    .semantics(mergeDescendants = true) {}
                    .fillMaxWidth()
                    .testTag("item_price_history_inspected_point")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = formatInspectionDate(inspectedPoint.observedAtEpochMs, selectedPeriod),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isAboveRange || isBelowRange) {
                            Text(
                                text = if (isAboveRange) "Above scaled range" else "Below scaled range",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.volatilityAmber
                            )
                        }
                    }
                    Text(
                        text = formatExactCurrency(inspectedPoint.unitPriceCopper),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = tabularFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isAboveRange || isBelowRange) colors.volatilityAmber else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // 3. Compose Canvas line chart with proportional timestamp spacing & visible dots
        val windowEndMs = maxOf(effectiveReferenceMs, 0L)
        val windowStartMs = windowEndMs - selectedPeriod.windowMs
        val windowSpanMs = (windowEndMs - windowStartMs).coerceAtLeast(1L)

        fun pickNearestPoint(tapX: Float, widthPx: Float, pts: List<HistoricalPricePoint>): HistoricalPricePoint? {
            if (pts.isEmpty()) return null
            val padH = 14f
            val plotW = (widthPx - padH * 2f).coerceAtLeast(1f)
            return pts.minByOrNull { pt ->
                val normX = ((pt.observedAtEpochMs - windowStartMs).coerceIn(0L, windowSpanMs).toFloat() / windowSpanMs.toFloat())
                val px = padH + normX * plotW
                abs(px - tapX)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .border(1.dp, colors.cardBorder, RoundedCornerShape(14.dp))
                .semantics { contentDescription = chartAccessibilityText }
                .testTag("item_price_history_chart"),
            contentAlignment = Alignment.Center
        ) {
            if (summary.points.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = if (hasSavedObservations) "No prices recorded in this period."
                        else "No price observations saved yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.mutedText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("item_price_history_empty_message")
                    )
                    if (!hasSavedObservations) {
                        Text(
                            text = "Maru records a price when a market sync finds a buyout.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.mutedText,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("item_price_history_empty_hint")
                        )
                    }
                }
            } else {
                val revealAnim = remember(history?.itemId, selectedPeriod, summary.points.size, reducedMotion) {
                    Animatable(if (reducedMotion) 1f else 0f)
                }
                LaunchedEffect(history?.itemId, selectedPeriod, summary.points.size, reducedMotion) {
                    if (reducedMotion) {
                        revealAnim.snapTo(1f)
                    } else {
                        revealAnim.snapTo(0f)
                        revealAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
                        )
                    }
                }
                val latestPulse = if (hasActiveDealOrSpike && !reducedMotion) {
                    val pulseTransition = rememberInfiniteTransition(label = "sparkline_latest_pulse")
                    val p by pulseTransition.animateFloat(
                        initialValue = 0f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "sparkline_latest_pulse_val"
                    )
                    p
                } else {
                    0f
                }
                val revealProgress = revealAnim.value.coerceIn(0f, 1f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .testTag(
                            if (hasActiveDealOrSpike) "item_price_history_canvas_pulsing"
                            else "item_price_history_canvas"
                        )
                        .pointerInput(summary.points, windowStartMs, windowSpanMs) {
                            detectTapGestures { offset ->
                                inspectedPointEpochMs = pickNearestPoint(
                                    offset.x,
                                    size.width.toFloat(),
                                    summary.points
                                )?.observedAtEpochMs
                            }
                        }
                        .pointerInput(summary.points, windowStartMs, windowSpanMs) {
                            detectHorizontalDragGestures { change, _ ->
                                inspectedPointEpochMs = pickNearestPoint(
                                    change.position.x,
                                    size.width.toFloat(),
                                    summary.points
                                )?.observedAtEpochMs
                            }
                        }
                ) {
                    val padH = 14f
                    val padV = 18f
                    val plotW = (size.width - padH * 2f).coerceAtLeast(1f)
                    val plotH = (size.height - padV * 2f).coerceAtLeast(1f)
                    val revealX = padH + plotW * revealProgress

                    // Subtle horizontal gridlines (top, middle, bottom)
                    for (g in 0..2) {
                        val gy = padV + plotH * (g / 2f)
                        drawLine(
                            color = gridColor,
                            start = Offset(padH, gy),
                            end = Offset(size.width - padH, gy),
                            strokeWidth = 1.2f
                        )
                    }

                    val minP = effectiveScale.minCopper
                    val maxP = effectiveScale.maxCopper
                    val spanP = (maxP - minP).coerceAtLeast(1L)
                    val outlierAmber = colors.volatilityAmber

                    data class PlotCoord(
                        val point: HistoricalPricePoint,
                        val pos: Offset,
                        val isAbove: Boolean,
                        val isBelow: Boolean
                    )

                    val coords = summary.points.map { pt ->
                        val normX = ((pt.observedAtEpochMs - windowStartMs).coerceIn(0L, windowSpanMs).toFloat() / windowSpanMs.toFloat())
                        val x = padH + normX * plotW
                        val isAbove = effectiveScale.isAdjusted && pt.unitPriceCopper > maxP
                        val isBelow = effectiveScale.isAdjusted && pt.unitPriceCopper < minP
                        val y = when {
                            summary.points.size == 1 || maxP == minP -> padV + plotH * 0.5f
                            isAbove -> padV - 2f
                            isBelow -> padV + plotH + 2f
                            else -> {
                                val normY = (pt.unitPriceCopper - minP).toFloat() / spanP.toFloat()
                                padV + plotH - normY * plotH
                            }
                        }
                        PlotCoord(pt, Offset(x, y), isAbove = isAbove, isBelow = isBelow)
                    }

                    // Build continuous line/fill segments strictly between in-range points
                    // so capped outlier positions are never drawn as misleading actual prices.
                    if (coords.size >= 2) {
                        val segments = mutableListOf<List<PlotCoord>>()
                        var current = mutableListOf<PlotCoord>()
                        coords.forEach { coord ->
                            if (!coord.isAbove && !coord.isBelow) {
                                current += coord
                            } else {
                                if (current.isNotEmpty()) {
                                    segments += current
                                    current = mutableListOf()
                                }
                            }
                        }
                        if (current.isNotEmpty()) segments += current

                        clipRect(
                            left = 0f,
                            top = 0f,
                            right = if (revealProgress >= 0.999f) size.width else revealX,
                            bottom = size.height
                        ) {
                            segments.forEach { seg ->
                                if (seg.size >= 2) {
                                    val linePath = Path()
                                    val fillPath = Path()
                                    seg.forEachIndexed { idx, c ->
                                        if (idx == 0) {
                                            linePath.moveTo(c.pos.x, c.pos.y)
                                            fillPath.moveTo(c.pos.x, padV + plotH)
                                            fillPath.lineTo(c.pos.x, c.pos.y)
                                        } else {
                                            linePath.lineTo(c.pos.x, c.pos.y)
                                            fillPath.lineTo(c.pos.x, c.pos.y)
                                        }
                                        if (idx == seg.lastIndex) {
                                            fillPath.lineTo(c.pos.x, padV + plotH)
                                            fillPath.close()
                                        }
                                    }
                                    drawPath(
                                        path = fillPath,
                                        brush = Brush.verticalGradient(
                                            colors = listOf(lineColor.copy(alpha = 0.22f), Color.Transparent),
                                            startY = padV,
                                            endY = padV + plotH
                                        )
                                    )
                                    drawPath(
                                        path = linePath,
                                        color = lineColor,
                                        style = Stroke(
                                            width = 4f,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }

                            // Tasteful dashed break stubs linking neighbors to out-of-range markers
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            coords.forEachIndexed { idx, c ->
                                if (c.isAbove || c.isBelow) {
                                    val stubStartY = if (c.isAbove) padV + 14f else padV + plotH - 14f
                                    drawLine(
                                        color = outlierAmber.copy(alpha = 0.65f),
                                        start = Offset(c.pos.x, stubStartY),
                                        end = c.pos,
                                        strokeWidth = 2.2f,
                                        pathEffect = dashEffect
                                    )
                                }
                            }
                        }
                    }

                    // Draw observation dots (and directional chevron markers for out-of-range outliers)
                    coords.forEachIndexed { idx, c ->
                        if (revealProgress < 0.999f && c.pos.x > revealX + 2f) return@forEachIndexed
                        val isSelected = inspectedPointEpochMs == c.point.observedAtEpochMs
                        val isLatest = idx == coords.lastIndex
                        if (isSelected) {
                            drawLine(
                                color = (if (c.isAbove || c.isBelow) outlierAmber else lineColor).copy(alpha = 0.45f),
                                start = Offset(c.pos.x, padV),
                                end = Offset(c.pos.x, padV + plotH),
                                strokeWidth = 2f
                            )
                        }
                        if (c.isAbove || c.isBelow) {
                            val halfW = if (isSelected) 7.5f else 6f
                            val h = if (isSelected) 9f else 7f
                            val tipY = if (c.isAbove) c.pos.y - h * 0.5f else c.pos.y + h * 0.5f
                            val baseY = if (c.isAbove) c.pos.y + h * 0.5f else c.pos.y - h * 0.5f
                            val tri = Path().apply {
                                moveTo(c.pos.x, tipY)
                                lineTo(c.pos.x + halfW, baseY)
                                lineTo(c.pos.x - halfW, baseY)
                                close()
                            }
                            drawPath(path = tri, color = dotOutlineBg, style = Stroke(width = 3f, join = StrokeJoin.Round))
                            drawPath(path = tri, color = outlierAmber)
                        } else {
                            if (isLatest && hasActiveDealOrSpike) {
                                val haloR = 11f + 5f * latestPulse
                                drawCircle(
                                    color = lineColor.copy(alpha = (0.34f - 0.18f * latestPulse).coerceIn(0.08f, 0.36f)),
                                    radius = haloR,
                                    center = c.pos
                                )
                            }
                            val outerR = if (isSelected) 9.5f else 7f
                            val innerR = if (isSelected) 6f else 4.5f
                            drawCircle(color = dotOutlineBg, radius = outerR, center = c.pos)
                            drawCircle(color = lineColor, radius = innerR, center = c.pos)
                        }
                    }
                }
            }
        }

        // Range boundary dates when observations exist
        if (summary.points.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatHistoryDate(windowStartMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText
                )
                Text(
                    text = formatHistoryDate(windowEndMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.mutedText
                )
            }
        }

        // 4. Thumb-friendly 1D / 1W / 1M period toggles (defaulting to 1W)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PriceHistoryPeriod.entries.forEach { period ->
                val selected = selectedPeriod == period
                val tag = when (period) {
                    PriceHistoryPeriod.ONE_DAY -> "price_history_period_1d"
                    PriceHistoryPeriod.ONE_WEEK -> "price_history_period_1w"
                    PriceHistoryPeriod.ONE_MONTH -> "price_history_period_1m"
                }
                Surface(
                    selected = selected,
                    onClick = { selectedPeriod = period },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else colors.cardBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(tag)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = period.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = tabularFamily,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemAnalyticsBottomSheet(
    item: MarketItemSnapshot,
    onDismiss: () -> Unit,
    priceHistory: ItemPriceHistoryRecord? = null,
    marketLabel: String = "",
    referenceNowMs: Long = System.currentTimeMillis()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = item.rarity.color
                    )
                    Text(
                        text = "${item.category} · ${item.sourceLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.isStale) MaterialTheme.maruColors.volatilityAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_analytics_sheet")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close item analytics")
                }
            }

            ItemPriceHistorySection(
                history = priceHistory,
                fallbackPriceCopper = item.takeIf { it.hasObservedQuote }?.minBuyoutCopper,
                fallbackObservedAtEpochMs = item.observedAtEpochMs,
                fallbackMarketLabel = marketLabel,
                referenceNowMs = referenceNowMs,
                coverage = com.example.domain.priceHistoryCoverage(
                    item.itemId,
                    item.sourceId ?: com.example.domain.MarketPriceSourceId.UMBRAL
                ),
                hasActiveDealOrSpike = hasActiveDealOrSpike(item)
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickPriceCheckSheet(
    marketItems: Map<Int, MarketItemSnapshot>,
    onSelectItem: (Int) -> Unit,
    onDismiss: () -> Unit,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(marketItems, query) {
        marketItems.values
            .filter {
                query.isBlank() ||
                    it.name.contains(query, ignoreCase = true) ||
                    it.category.contains(query, ignoreCase = true)
            }
            .sortedWith(
                compareByDescending<MarketItemSnapshot> { it.hasObservedQuote && !it.isStale }
                    .thenBy { it.pctVsAvg ?: Double.MAX_VALUE }
                    .thenBy { it.name }
            )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val mascot = LocalMaruMascot.current
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(
                        id = MaruMascotResolver.resolveDrawableRes(
                            scene = MaruMascotScene.MERCHANT,
                            activeClass = mascot.activeClass,
                            matchClassLook = mascot.matchClassLook
                        )
                    ),
                    contentDescription = MaruMascotResolver.contentDescription(
                        scene = MaruMascotScene.MERCHANT,
                        activeClass = mascot.activeClass,
                        matchClassLook = mascot.matchClassLook
                    ),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Price Check",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Search catalog items or inspect observed quotes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    MarketSourceAttributionLink(
                        sourceId = marketSourceId,
                        compact = true
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Close quick price check")
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search Black Lotus, Crusader, Devilsaur…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("quick_price_search_input")
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filtered, key = { it.itemId }) { item ->
                    val buyout = item.minBuyoutCopper
                    val baseQuick = HearthItemCatalogIndex.resolveBaseItemFacts(
                        itemId = item.itemId,
                        fallbackName = item.name,
                        fallbackCategory = item.category,
                        fallbackRarity = item.rarity,
                        marketItem = item
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onDismiss()
                                onSelectItem(item.itemId)
                            }
                            .testTag("quick_price_item_${item.itemId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HearthItemIcon(
                                slot = baseQuick.slot,
                                rarity = baseQuick.rarity,
                                itemName = baseQuick.name,
                                category = baseQuick.categoryLabel,
                                size = 34.dp,
                                itemId = item.itemId.takeIf { it > 0 }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                ExactTapBounds {
                                    Text(
                                        text = baseQuick.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = itemRarityColor(baseQuick.rarity),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = if (item.itemId > 0) {
                                            Modifier.clickable(
                                                onClickLabel = "Open ${baseQuick.name} on ${marketSourceId.displayName}"
                                            ) {
                                                runCatching {
                                                    uriHandler.openUri(marketSourceId.itemUrl(item.itemId, baseQuick.name))
                                                }
                                            }
                                        } else {
                                            Modifier
                                        }
                                    )
                                }
                                val sub = when {
                                    item.hasObservedQuote -> buildString {
                                        append(item.sourceLabel)
                                        item.quantity?.let { append(" · $it listed") }
                                        if (item.isStale) append(" · Stale")
                                    }
                                    item.isBidOnlyListing -> buildString {
                                        append("${item.category} · Bid only (no buyout)")
                                        item.quantity?.let { append(" · $it listed") }
                                    }
                                    else -> "${item.category} · No quote"
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (item.isStale || item.isBidOnlyListing) {
                                        MaterialTheme.maruColors.volatilityAmber
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (buyout != null && item.hasObservedQuote) {
                                    WowCurrencyText(copper = buyout)
                                    when {
                                        item.isStale -> {
                                            Text(
                                                text = "Stale",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.maruColors.volatilityAmber
                                            )
                                        }

                                        item.pctVsAvg != null -> {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                val isDown = item.pctVsAvg < 0
                                                Icon(
                                                    imageVector = if (isDown) Icons.AutoMirrored.Filled.TrendingDown else Icons.AutoMirrored.Filled.TrendingUp,
                                                    contentDescription = null,
                                                    tint = if (isDown) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.alertRed,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(
                                                    text = "${if (isDown) "" else "+"}${"%.0f".format(item.pctVsAvg)}%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isDown) MaterialTheme.maruColors.dealGreen else MaterialTheme.maruColors.alertRed
                                                )
                                            }
                                        }
                                    }
                                } else if (item.isBidOnlyListing && item.bidCopper != null) {
                                    WowCurrencyText(copper = item.bidCopper)
                                    Text(
                                        text = "Bid only",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber
                                    )
                                } else {
                                    Text(
                                        text = "No quote",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
