package com.example.ui.components

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.GearSlotHistorySectionData
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DealScore
import com.example.domain.MarketItemSnapshot
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sin

internal val WarmHearthGold = Color(0xFFE8A44C)
internal val WarmHearthAmber = Color(0xFFFFB74D)
internal val AlchemyEmerald = Color(0xFF4ADE80)

/**
 * Optional app- or test-level reduced-motion override. When `null`, [rememberReducedMotion]
 * falls back to [LocalMotionDurationScale], Compose inspection mode, and Android's system animator duration scale.
 */
val LocalReducedMotion = staticCompositionLocalOf<Boolean?> { null }

/**
 * Optional CompositionLocal for motion duration scale (e.g. 0f = animations disabled / reduced motion).
 */
val LocalMotionDurationScale = staticCompositionLocalOf<Float?> { null }

/**
 * Resolves whether animations should be suppressed based on an optional explicit override,
 * [LocalReducedMotion], [LocalMotionDurationScale], Compose inspection mode, or Android's system animator duration scale.
 * Automatically refreshes system animator duration scale when returning from the background.
 */
@Composable
fun rememberReducedMotion(override: Boolean? = null): Boolean {
    if (override != null) return override
    LocalReducedMotion.current?.let { return it }
    LocalMotionDurationScale.current?.let { return it <= 0f }
    if (LocalInspectionMode.current) return true
    val context = LocalContext.current
    var isSystemDisabled by remember(context) {
        mutableStateOf(isAnimatorDurationScaleDisabled(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                isSystemDisabled = isAnimatorDurationScaleDisabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return isSystemDisabled
}

internal fun isAnimatorDurationScaleDisabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

/**
 * Increments a foreground generation counter when the app returns to the foreground after being
 * paused or stopped (or when first reaching STARTED/RESUMED from an earlier lifecycle state).
 * Uses lifecycle callbacks only — no polling, background timers, or network calls.
 */
@Composable
internal fun rememberForegroundResumeTick(enabled: Boolean = true): Int {
    if (!enabled) return 0
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember(lifecycleOwner) { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        var wasBackgrounded = !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasBackgrounded = true
                }
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    if (wasBackgrounded) {
                        wasBackgrounded = false
                        resumeTick += 1
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    return resumeTick
}

/** Tells Maru when the player comes and goes. Rotation is neither: the activity stops and starts within a moment. */
@Composable
internal fun MaruVisitLifecycle(onResume: () -> Unit, onPause: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnResume by rememberUpdatedState(onResume)
    val currentOnPause by rememberUpdatedState(onPause)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> currentOnResume()
                Lifecycle.Event.ON_STOP -> currentOnPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * Contextual ambient mood state for Maru beside the hearth.
 */
enum class CampfireMaruMood {
    CALM,
    SLEEPY_NIGHT,
    ALERT_POST_SYNC,
    HAPPY_PET
}

/**
 * Pure state derivation for Maru's contextual mood driven by local hour, recent syncs,
 * and active user petting.
 */
fun deriveCampfireMaruMood(
    nowMs: Long,
    lastSyncMs: Long?,
    isQuietSleepMode: Boolean,
    isPetting: Boolean,
    timeZone: TimeZone = TimeZone.getDefault(),
    recentSyncWindowMs: Long = 3 * 60_000L
): CampfireMaruMood {
    if (isPetting) return CampfireMaruMood.HAPPY_PET
    if (lastSyncMs != null && lastSyncMs > 0L && (nowMs - lastSyncMs) in 0L..recentSyncWindowMs) {
        return CampfireMaruMood.ALERT_POST_SYNC
    }
    if (isQuietSleepMode && isLateNightHour(nowMs, timeZone)) {
        return CampfireMaruMood.SLEEPY_NIGHT
    }
    return CampfireMaruMood.CALM
}

fun isLateNightHour(nowMs: Long, timeZone: TimeZone = TimeZone.getDefault()): Boolean {
    val hour = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
    return hour >= 22 || hour < 6
}

/**
 * Returns a soft hearth lantern freshness intensity in `0f..1f` decaying smoothly over 24 hours.
 */
fun deriveGuildFreshnessIntensity(lastUpdatedMs: Long?, nowMs: Long): Float {
    if (lastUpdatedMs == null || lastUpdatedMs <= 0L) return 0f
    val ageMs = (nowMs - lastUpdatedMs).coerceAtLeast(0L)
    return when {
        ageMs <= 5 * 60_000L -> 1.0f
        ageMs <= 60 * 60_000L ->
            1.0f - 0.35f * ((ageMs - 5 * 60_000L).toFloat() / (55 * 60_000f))
        ageMs <= 6 * 3_600_000L ->
            0.65f - 0.35f * ((ageMs - 60 * 60_000L).toFloat() / (5 * 3_600_000f))
        ageMs <= 24 * 3_600_000L ->
            0.30f - 0.22f * ((ageMs - 6 * 3_600_000L).toFloat() / (18 * 3_600_000f))
        else -> 0f
    }.coerceIn(0f, 1f)
}

/**
 * Returns `true` when bank/bag materials cover 100% of every reagent in [opp].
 */
fun isCraftRecipeMaterialsReady(
    opp: CraftGoldOpportunity,
    profile: CharacterProfessionProfile?
): Boolean {
    if (opp.reagents.isEmpty()) return false
    return opp.reagents.all { reagent ->
        if (reagent.requiredQty <= 0) return@all false
        val profileExact = profile?.exactOwnedCount(reagent.itemId) ?: 0
        val exactOwned = when {
            profile != null -> maxOf(if (reagent.isPresenceOnly) 0 else reagent.ownedQty, profileExact)
            reagent.isPresenceOnly -> 0
            else -> reagent.ownedQty
        }
        exactOwned >= reagent.requiredQty &&
            (!reagent.isPresenceOnly || profileExact >= reagent.requiredQty)
    }
}

/**
 * Returns `true` when [slotHistory] records an equipment update within [windowMs].
 */
fun isGearSlotRecentlyUpdated(
    slotHistory: GearSlotHistorySectionData?,
    nowMs: Long,
    windowMs: Long = 24 * 60 * 60_000L
): Boolean {
    val latest = slotHistory?.entries?.firstOrNull() ?: return false
    val age = nowMs - latest.observedAtEpochMs
    return age in 0L..windowMs
}

/**
 * Returns `true` when a market item shows an active deal or notable price spike delta.
 */
fun hasActiveDealOrSpike(marketItem: MarketItemSnapshot?): Boolean {
    if (marketItem == null || !marketItem.hasObservedQuote || marketItem.isStale) return false
    return marketItem.dealScore == DealScore.GREAT_DEAL ||
        marketItem.dealScore == DealScore.GOOD_BUY ||
        marketItem.dealScore == DealScore.OVERPRICED ||
        (marketItem.pctVsAvg != null && abs(marketItem.pctVsAvg) >= 6.0)
}

/**
 * Brief rarity-tinted border and diagonal gleam across recently updated gear slots.
 */
fun Modifier.rarityUpgradeGleam(
    rarityColor: Color,
    isRecent: Boolean,
    triggerKey: Any?,
    reducedMotion: Boolean,
    cornerRadius: Dp = 10.dp
): Modifier = composed {
    if (!isRecent) return@composed this
    val progress = remember(triggerKey, reducedMotion) {
        Animatable(if (reducedMotion) 0.5f else 0f)
    }
    LaunchedEffect(triggerKey, isRecent, reducedMotion) {
        if (!reducedMotion && isRecent) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 950, easing = FastOutSlowInEasing)
            )
        }
    }
    val p = progress.value
    val envelope = if (reducedMotion) 0.45f else sin(p * Math.PI).toFloat().coerceIn(0f, 1f)
    this
        .border(
            width = if (envelope > 0.1f) 1.dp else 0.dp,
            color = rarityColor.copy(alpha = 0.48f * envelope),
            shape = RoundedCornerShape(cornerRadius)
        )
        .drawWithContent {
            drawContent()
            if (!reducedMotion && envelope > 0.02f && size.width > 0f && size.height > 0f) {
                val radiusPx = cornerRadius.toPx()
                val bandX = -size.width * 0.3f + size.width * 1.6f * p
                val bandWidth = (size.width * 0.34f).coerceAtLeast(24f)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            rarityColor.copy(alpha = 0.24f * envelope),
                            Color.White.copy(alpha = 0.18f * envelope),
                            Color.Transparent
                        ),
                        start = Offset(bandX - bandWidth, 0f),
                        end = Offset(bandX + bandWidth, size.height)
                    ),
                    cornerRadius = CornerRadius(radiusPx, radiusPx)
                )
            }
        }
}

/**
 * Subtle rotating hearth-tinted progress arc shown during active AH / Sim evaluations.
 */
@Composable
fun HearthScanProgressArc(
    modifier: Modifier = Modifier,
    color: Color = WarmHearthGold,
    strokeWidth: Dp = 2.2.dp,
    size: Dp = 18.dp,
    reducedMotion: Boolean = rememberReducedMotion()
) {
    val rotation = if (reducedMotion) {
        45f
    } else {
        val transition = rememberInfiniteTransition(label = "hearth_scan_arc")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "hearth_scan_angle"
        )
        angle
    }
    Canvas(modifier = modifier.size(size)) {
        val strokePx = strokeWidth.toPx()
        drawArc(
            color = color.copy(alpha = 0.18f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            brush = Brush.sweepGradient(
                colors = listOf(
                    color.copy(alpha = 0.12f),
                    color.copy(alpha = 0.95f),
                    color.copy(alpha = 0.35f)
                )
            ),
            startAngle = rotation,
            sweepAngle = 225f,
            useCenter = false,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/**
 * Animates numeric metric transitions cleanly while remaining instant under Reduced Motion.
 */
@Composable
fun AnimatedRollUpMetricText(
    value: Double,
    formatter: (Double) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    reducedMotion: Boolean = rememberReducedMotion()
) {
    val animated by animateFloatAsState(
        targetValue = value.toFloat(),
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "metric_roll_up"
    )
    Text(
        text = formatter(animated.toDouble()),
        style = style,
        color = color,
        fontWeight = fontWeight,
        maxLines = maxLines,
        overflow = overflow,
        modifier = modifier
    )
}

/**
 * Sketchbook ink-press scale-in (`1.15f -> 1.0f`) when a new milestone/keepsake arrives.
 */
@Composable
fun HearthInkStampBadge(
    stampKey: Any?,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    content: @Composable () -> Unit
) {
    val scale = remember(stampKey, reducedMotion) {
        Animatable(if (reducedMotion) 1f else 1.15f)
    }
    LaunchedEffect(stampKey, reducedMotion) {
        if (reducedMotion) {
            scale.snapTo(1f)
        } else {
            scale.snapTo(1.15f)
            scale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)
            )
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.graphicsLayer {
            val s = scale.value
            scaleX = s
            scaleY = s
        }
    ) {
        content()
    }
}
