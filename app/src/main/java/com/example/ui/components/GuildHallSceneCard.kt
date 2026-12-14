package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallAnchorSlot
import com.example.data.GuildHallBackgroundShiba
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildSixtyMilestoneTier
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val GUILD_HALL_NATIVE_ASPECT = 1280f / 714f
private const val ASPECT_WAR_TABLE = 720f / 401f
private const val ASPECT_MAP_STUDY = 460f / 408f
private const val ASPECT_BENCH_TENDING = 480f / 447f
private const val ASPECT_LANTERN_SCRIBE = 419f / 460f
private const val ASPECT_HEARTH_CURLED = 360f / 239f

private const val PEAK_POSE_HOLD_MS = 320L
private const val REDUCED_MOTION_HOLD_MS = 420L
private const val HEARTH_EAR_FLICK_HOLD_MS = 300L
private const val SCRIBE_STROKES_DURATION_MS = 920
private const val LEVEL_UP_STROKES_DURATION_MS = 960
private const val BOOKMARK_UNFURL_DURATION_MS = 360

/**
 * Self-contained tactile visual reaction controller for the painterly Guild Hall scene.
 * Tapping any Shiba, the stone hearth, the brass lantern, a legend plaque, or the scene surface
 * drives purely in-scene aligned pose gestures & warm light pulses — never whole-dog rocking,
 * stretching, lifting, navigation, sheets, or WoW links.
 *
 * Repeated taps cancel and replace the in-flight gesture for that station rather than queuing.
 */
@Stable
internal class GuildHallSceneReactionState(
    private val scope: CoroutineScope,
    private val reducedMotionProvider: () -> Boolean
) {
    private val slot0PulseAnim = Animatable(0f)
    private val slot1PulseAnim = Animatable(0f)
    private val slot2PulseAnim = Animatable(0f)
    private val hearthDogPulseAnim = Animatable(0f)
    private val hearthFlareAnim = Animatable(0f)
    private val lanternFlareAnim = Animatable(0f)
    private val ledgerStrokeAnim = Animatable(0f)
    private val ledgerBookmarkAnim = Animatable(1f)

    private var slot0Job: Job? = null
    private var slot1Job: Job? = null
    private var slot2Job: Job? = null
    private var hearthDogJob: Job? = null
    private var hearthFlareJob: Job? = null
    private var lanternFlareJob: Job? = null
    private var levelUpJob: Job? = null

    private var slot0Token = 0
    private var slot1Token = 0
    private var slot2Token = 0
    private var hearthDogToken = 0
    private var levelUpToken = 0

    var slot0PeakPose by mutableStateOf(false)
        private set
    var slot1PeakPose by mutableStateOf(false)
        private set
    var slot2PeakPose by mutableStateOf(false)
        private set
    var hearthEarFlickPose by mutableStateOf(false)
        private set
    var isCelebratingLevelUp by mutableStateOf(false)
        private set

    var reactionCount by mutableIntStateOf(0)
        private set

    var levelUpCelebrationCount by mutableIntStateOf(0)
        private set

    var lastReactionTarget by mutableStateOf("none")
        private set

    var lastReactionSummary by mutableStateOf("calm")
        private set

    fun snapshot(): GuildHallReactionSnapshot = GuildHallReactionSnapshot(
        slot0Pulse = slot0PulseAnim.value,
        slot1Pulse = slot1PulseAnim.value,
        slot2Pulse = slot2PulseAnim.value,
        hearthDogPulse = hearthDogPulseAnim.value,
        hearthFlare = hearthFlareAnim.value,
        lanternFlare = lanternFlareAnim.value,
        slot0PeakPose = slot0PeakPose,
        slot1PeakPose = slot1PeakPose,
        slot2PeakPose = slot2PeakPose,
        hearthEarFlickPose = hearthEarFlickPose,
        ledgerStrokeProgress = ledgerStrokeAnim.value,
        ledgerBookmarkProgress = ledgerBookmarkAnim.value,
        isCelebratingLevelUp = isCelebratingLevelUp
    )

    fun isSlotHighlighted(slotIndex: Int): Boolean = when (slotIndex) {
        0 -> slot0PeakPose || slot0PulseAnim.value > 0.02f
        1 -> slot1PeakPose || slot1PulseAnim.value > 0.02f
        2 -> slot2PeakPose || slot2PulseAnim.value > 0.02f
        else -> false
    }

    fun triggerAnchor(anchor: GuildHallAnchorMember) {
        val slotIndex = anchor.slot.slotIndex
        reactionCount += 1
        lastReactionTarget = "anchor_$slotIndex"
        lastReactionSummary = "${anchor.shortName} ${anchor.posture.reactionHint}"

        when (slotIndex) {
            0 -> {
                triggerEarGlancePose(
                    currentJob = slot0Job,
                    assignJob = { slot0Job = it },
                    nextToken = { ++slot0Token },
                    isLatestToken = { it == slot0Token },
                    setPeak = { slot0PeakPose = it },
                    pulseAnim = slot0PulseAnim,
                    holdMs = PEAK_POSE_HOLD_MS
                )
                triggerLanternWarmth(peak = 0.50f)
            }

            1 -> {
                triggerEarGlancePose(
                    currentJob = slot1Job,
                    assignJob = { slot1Job = it },
                    nextToken = { ++slot1Token },
                    isLatestToken = { it == slot1Token },
                    setPeak = { slot1PeakPose = it },
                    pulseAnim = slot1PulseAnim,
                    holdMs = PEAK_POSE_HOLD_MS
                )
                triggerHearthWarmth(peak = 0.55f)
            }

            2 -> {
                triggerScribeWritingGesture()
                triggerLanternWarmth(peak = 0.82f)
            }
        }
    }

    fun triggerHearthShiba(shiba: GuildHallBackgroundShiba) {
        reactionCount += 1
        lastReactionTarget = "hearth_shiba_${shiba.seat.seatIndex}"
        lastReactionSummary = "${shiba.coat.label} hearth Shiba ${shiba.posture.reactionHint}"
        triggerEarGlancePose(
            currentJob = hearthDogJob,
            assignJob = { hearthDogJob = it },
            nextToken = { ++hearthDogToken },
            isLatestToken = { it == hearthDogToken },
            setPeak = { hearthEarFlickPose = it },
            pulseAnim = hearthDogPulseAnim,
            holdMs = HEARTH_EAR_FLICK_HOLD_MS
        )
        triggerHearthWarmth(peak = 0.65f)
    }

    /**
     * Calm ambient ear flick for the sleeping hearth Shiba between stretches of stillness.
     * Skips quietly if a user tap is already active on the hearth Shiba.
     */
    fun triggerAmbientHearthEarFlick() {
        if (reducedMotionProvider() || hearthDogJob?.isActive == true) return
        val token = ++hearthDogToken
        hearthDogJob = scope.launch {
            hearthEarFlickPose = true
            delay(280L)
            if (token == hearthDogToken) {
                hearthEarFlickPose = false
            }
        }
    }

    /**
     * Calm ambient quill strokes for the white scribe between stretches of stillness when the
     * hall is active. Skips quietly if a tap or confirmed level-up celebration is already running.
     */
    fun triggerAmbientScribeStroke() {
        if (reducedMotionProvider() || slot2Job?.isActive == true || isCelebratingLevelUp) return
        val token = ++slot2Token
        slot2Job = scope.launch {
            slot2PeakPose = true
            ledgerStrokeAnim.snapTo(0f)
            ledgerStrokeAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1040, easing = LinearEasing)
            )
            if (token == slot2Token) {
                ledgerStrokeAnim.snapTo(0f)
                slot2PeakPose = false
            }
        }
    }

    /**
     * Runs the one-time confirmed guildmate level-up ledger reaction: two short ink strokes
     * across the open Guild Ledger (with the scribe attentive if visible, or directly at the
     * ledger if no scribe is seated), then unfurls and settles the single painted bookmark.
     * Under reduced motion, immediately settles with the finished bookmark and no stroke animation.
     */
    fun triggerLevelUpLedgerMark(hasScribe: Boolean) {
        if (reducedMotionProvider()) {
            isCelebratingLevelUp = false
            slot2Job?.cancel()
            levelUpJob?.cancel()
            scope.launch {
                ledgerStrokeAnim.snapTo(0f)
                ledgerBookmarkAnim.snapTo(1f)
            }
            return
        }

        levelUpCelebrationCount += 1
        levelUpJob?.cancel()
        slot2Job?.cancel()
        val token = ++levelUpToken
        val scribeToken = ++slot2Token
        levelUpJob = scope.launch {
            isCelebratingLevelUp = true
            if (hasScribe) {
                slot2PeakPose = true
            }
            ledgerBookmarkAnim.snapTo(0f)
            ledgerStrokeAnim.snapTo(0f)
            triggerLanternWarmth(peak = 0.85f)

            ledgerStrokeAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = LEVEL_UP_STROKES_DURATION_MS, easing = LinearEasing)
            )
            ledgerBookmarkAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = BOOKMARK_UNFURL_DURATION_MS, easing = FastOutSlowInEasing)
            )
            delay(220L)

            if (token == levelUpToken) {
                ledgerStrokeAnim.snapTo(0f)
                isCelebratingLevelUp = false
                if (scribeToken == slot2Token) {
                    slot2PeakPose = false
                }
            }
        }
    }

    fun triggerHearth() {
        reactionCount += 1
        lastReactionTarget = "hearth"
        lastReactionSummary = "hearth flames and embers brighten softly"
        triggerHearthWarmth(peak = 1.0f)
    }

    fun triggerLantern() {
        reactionCount += 1
        lastReactionTarget = "lantern"
        lastReactionSummary = "brass lantern casts a warmer amber glow"
        triggerLanternWarmth(peak = 1.0f)
    }

    fun triggerSceneSurface() {
        reactionCount += 1
        lastReactionTarget = "scene"
        lastReactionSummary = "hearth and lantern ripple warmly across the hall"
        triggerHearthWarmth(peak = 0.55f)
        triggerLanternWarmth(peak = 0.55f)
    }

    private fun triggerEarGlancePose(
        currentJob: Job?,
        assignJob: (Job) -> Unit,
        nextToken: () -> Int,
        isLatestToken: (Int) -> Boolean,
        setPeak: (Boolean) -> Unit,
        pulseAnim: Animatable<Float, *>,
        holdMs: Long
    ) {
        currentJob?.cancel()
        val token = nextToken()
        assignJob(
            scope.launch {
                if (reducedMotionProvider()) {
                    setPeak(true)
                    pulseAnim.snapTo(0.5f)
                    delay(REDUCED_MOTION_HOLD_MS)
                    if (isLatestToken(token)) {
                        setPeak(false)
                        pulseAnim.snapTo(0f)
                    }
                } else {
                    // Instant crisp pose switch held ~300-320 ms so the gesture reads cleanly at phone size,
                    // followed by a gentle glow settle with fixed paws, table, bench, and shadows.
                    setPeak(true)
                    pulseAnim.snapTo(0.35f)
                    pulseAnim.animateTo(
                        targetValue = 0.65f,
                        animationSpec = tween(durationMillis = holdMs.toInt(), easing = LinearEasing)
                    )
                    if (isLatestToken(token)) {
                        setPeak(false)
                    }
                    pulseAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
                    )
                    if (isLatestToken(token)) {
                        pulseAnim.snapTo(0f)
                    }
                }
            }
        )
    }

    private fun triggerScribeWritingGesture() {
        slot2Job?.cancel()
        val token = ++slot2Token
        slot2Job = scope.launch {
            if (reducedMotionProvider()) {
                slot2PeakPose = true
                slot2PulseAnim.snapTo(0.5f)
                delay(REDUCED_MOTION_HOLD_MS)
                if (token == slot2Token) {
                    slot2PeakPose = false
                    slot2PulseAnim.snapTo(0f)
                }
            } else {
                slot2PeakPose = true
                slot2PulseAnim.snapTo(0.5f)
                if (!isCelebratingLevelUp) {
                    ledgerStrokeAnim.snapTo(0f)
                    ledgerStrokeAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = SCRIBE_STROKES_DURATION_MS, easing = LinearEasing)
                    )
                } else {
                    delay(PEAK_POSE_HOLD_MS)
                }
                if (token == slot2Token) {
                    if (!isCelebratingLevelUp) {
                        ledgerStrokeAnim.snapTo(0f)
                        slot2PeakPose = false
                    }
                    slot2PulseAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                    )
                    if (token == slot2Token) {
                        slot2PulseAnim.snapTo(0f)
                    }
                }
            }
        }
    }

    private fun triggerHearthWarmth(peak: Float) {
        hearthFlareJob?.cancel()
        hearthFlareJob = launchFlareEnvelope(hearthFlareAnim, peak)
    }

    private fun triggerLanternWarmth(peak: Float) {
        lanternFlareJob?.cancel()
        lanternFlareJob = launchFlareEnvelope(lanternFlareAnim, peak)
    }

    private fun launchFlareEnvelope(anim: Animatable<Float, *>, peak: Float): Job =
        scope.launch {
            if (reducedMotionProvider()) {
                anim.snapTo(peak * 0.55f)
                delay(REDUCED_MOTION_HOLD_MS)
                anim.snapTo(0f)
            } else {
                anim.animateTo(
                    targetValue = peak,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                )
                anim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 740, easing = FastOutSlowInEasing)
                )
            }
        }
}

@Composable
internal fun rememberGuildHallReactionState(reducedMotion: Boolean): GuildHallSceneReactionState {
    val scope = rememberCoroutineScope()
    val reducedMotionRef = remember { mutableStateOf(reducedMotion) }
    reducedMotionRef.value = reducedMotion
    return remember(scope) {
        GuildHallSceneReactionState(scope = scope, reducedMotionProvider = { reducedMotionRef.value })
    }
}

/**
 * Allocates the infinite firelight/dust ambient transition ONLY while [isRunning] is true,
 * pausing cleanly with zero background animation frames when reduced motion is enabled or when
 * the Guild Hall header is scrolled off-screen / backgrounded.
 */
@Composable
private fun rememberPausableAmbientPhase(isRunning: Boolean): Float {
    var frozenPhase by remember { mutableFloatStateOf(0.35f) }
    if (isRunning) {
        val infinite = rememberInfiniteTransition(label = "guild_hall_ambient")
        val phase by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 6400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "guild_hall_cycle"
        )
        frozenPhase = phase
        return phase
    }
    return frozenPhase
}

/**
 * Multi-layered, painterly Guild Hall scene matching Campfire's rich tavern brushwork:
 * - Layer 1: Dog-free painterly tavern hall backdrop ([GuildHallActivityState.ACTIVE] vs [GuildHallActivityState.QUIET])
 * - Layer 2: Dynamic room atmosphere (window time-of-day wash, animated stone hearth fire, Lv 60 banner shimmer)
 * - Layer 3: Grounded background Sesame Shiba curled sleeping on the braided hearth rug (strictly capped at 1)
 * - Layer 4: Depth-sorted painterly mid-ground stack with pixel-locked paws, table, bench & shadows:
 *     (a) Cream-White scribe Shiba behind the right side of the oak war table,
 *     (b) Heavy beveled oak war table with unrolled fantasy map, compass, open ledger, scrolls & brass lantern,
 *     (c) Foreground ledger overlay: two short visible ink strokes at the quill tip + one painted silk bookmark
 *         for the latest confirmed guildmate level-up (works even when the scribe is not visible),
 *     (d) Red-Orange Shiba at the war map turning its near ear and glancing up cleanly on tap,
 *     (e) Foreground-left Black-and-Tan Shiba on the oak bench perking its ear on tap,
 *     plus subtle class-cued atmospheric rim/prop shimmer
 * - Layer 5: Foreground warm brass lantern halo, firelight bounce, rising embers & floating dust motes
 *
 * All taps on dogs, hearth, lantern, scene surface, or legend plaques trigger gentle in-scene visual reactions only
 * and never open external links or character profile popups.
 */
@Composable
fun GuildHallSceneCard(
    sceneState: GuildHallSceneState,
    reducedMotion: Boolean = rememberReducedMotion(),
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
    artworkHeight: Dp? = null,
    isSceneVisible: Boolean = true,
    onMarkLevelUpSeen: (String) -> Unit = {},
    bottomOverlayContent: (@Composable () -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var systemReducedMotion by remember(context) {
        mutableStateOf(isAnimatorDurationScaleDisabled(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                systemReducedMotion = isAnimatorDurationScaleDisabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val effectiveReducedMotion = reducedMotion ||
        systemReducedMotion ||
        (LocalReducedMotion.current == true) ||
        (LocalMotionDurationScale.current?.let { it <= 0f } == true)
    val reactionState = rememberGuildHallReactionState(reducedMotion = effectiveReducedMotion)

    val isAmbientRunning = !effectiveReducedMotion && isSceneVisible && isLifecycleActive
    val ambientPhase = rememberPausableAmbientPhase(isRunning = isAmbientRunning)

    val anchors = sceneState.anchors.take(GuildHallSceneResolver.MAX_ANCHORS)
    val slot0 = anchors.firstOrNull { it.slot == GuildHallAnchorSlot.MAP_TABLE }
    val slot1 = anchors.firstOrNull { it.slot == GuildHallAnchorSlot.CRAFT_BENCH }
    val slot2 = anchors.firstOrNull { it.slot == GuildHallAnchorSlot.LANTERN_SIDE }
    val backgroundShiba = sceneState.backgroundShibas
        .take(GuildHallSceneResolver.MAX_BACKGROUND_HEARTH_SHIBAS)
        .firstOrNull()

    // Trigger one-time confirmed guildmate level-up ledger reaction when fresh and unseen in Guild Hall.
    // Remembered via rememberSaveable so rotation / recomposition never replays it even before storage flushes.
    var celebratedInVisitKey by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSeenKey = sceneState.levelUpSeenKey
    LaunchedEffect(pendingSeenKey, sceneState.hasPendingLevelUpCelebration, effectiveReducedMotion) {
        if (sceneState.hasPendingLevelUpCelebration &&
            pendingSeenKey != null &&
            pendingSeenKey != celebratedInVisitKey
        ) {
            celebratedInVisitKey = pendingSeenKey
            onMarkLevelUpSeen(pendingSeenKey)
            reactionState.triggerLevelUpLedgerMark(hasScribe = slot2 != null)
        }
    }

    // Stretches of stillness between occasional gentle ambient gestures (paused when off-screen or reduced motion).
    LaunchedEffect(isAmbientRunning, backgroundShiba != null, slot2 != null, sceneState.isActiveHall) {
        if (!isAmbientRunning) return@LaunchedEffect
        var step = 0
        while (true) {
            delay(if (step == 0) 9_000L else 13_000L)
            if (backgroundShiba != null && (step % 2 == 0 || slot2 == null || !sceneState.isActiveHall)) {
                reactionState.triggerAmbientHearthEarFlick()
            } else if (slot2 != null && sceneState.isActiveHall) {
                reactionState.triggerAmbientScribeStroke()
            }
            step += 1
        }
    }

    val cardBorderColor = if (sceneState.isActiveHall) {
        GuildHallGoldRim.copy(alpha = 0.50f)
    } else {
        MaterialTheme.maruColors.cardBorder
    }

    Surface(
        shape = if (embedded) RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp) else RoundedCornerShape(16.dp),
        color = GuildHallWoodFooter,
        border = if (embedded) null else BorderStroke(1.dp, cardBorderColor),
        modifier = modifier
            .fillMaxWidth()
            .testTag("guild_hall_scene_card")
            .semantics {
                stateDescription = buildString {
                    append("reactions:${reactionState.reactionCount}")
                    append("|target:${reactionState.lastReactionTarget}")
                    append("|reducedMotion:$effectiveReducedMotion")
                    append("|ambientActive:$isAmbientRunning")
                    append("|bookmark:${sceneState.hasLedgerBookmark}")
                    append("|levelUpCelebrations:${reactionState.levelUpCelebrationCount}")
                }
                contentDescription = buildString {
                    append(if (sceneState.isActiveHall) "Active Guild Hall" else "Quiet Guild Hall")
                    append(" painterly multi-layered tavern scene with ${sceneState.totalShibaCount} busy Shibas. ")
                    if (sceneState.maxLevelCount > 0) {
                        append("${sceneState.sixtyTier.label} tier with ${sceneState.maxLevelCount} level 60 members. ")
                    }
                    sceneState.latestConfirmedLevelUp?.let { event ->
                        append("Guild ledger bookmarked for ${event.memberName} ${event.levelChangeLabel}. ")
                    }
                    if (sceneState.anchors.isNotEmpty()) {
                        append("Working guildmates: ")
                        append(
                            sceneState.anchors.joinToString(", ") {
                                "${it.shortName} ${it.levelBadge} (${it.coat.label}) ${it.posture.activityLabel}"
                            }
                        )
                    }
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Generous ~16:9 Multi-Layered Animated Painterly Guild Hall Scene
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val resolvedArtworkHeight = artworkHeight ?: if (embedded) {
                    minOf(202.dp, (maxWidth / 1.72f).coerceAtLeast(174.dp))
                } else {
                    minOf(208.dp, (maxWidth / 1.70f).coerceAtLeast(178.dp))
                }
                val density = LocalDensity.current
                val boxWidthPx = with(density) { maxWidth.toPx() }
                val boxHeightPx = with(density) { resolvedArtworkHeight.toPx() }

                // Exact ContentScale.Crop geometry of the 1280x714 painterly backdrop
                val artWidthPx = maxOf(boxWidthPx, boxHeightPx * GUILD_HALL_NATIVE_ASPECT)
                val artHeightPx = maxOf(boxHeightPx, boxWidthPx / GUILD_HALL_NATIVE_ASPECT)
                val artOffsetX = (boxWidthPx - artWidthPx) / 2f
                val artOffsetY = (boxHeightPx - artHeightPx) / 2f
                val viewport = GuildHallArtViewport(
                    artWidthPx = artWidthPx,
                    artHeightPx = artHeightPx,
                    artOffsetX = artOffsetX,
                    artOffsetY = artOffsetY
                )

                val reactionSnapshot = reactionState.snapshot()
                val isQuietHall = !sceneState.isActiveHall
                val freezeAmbientVisuals = !isAmbientRunning

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(resolvedArtworkHeight)
                        .clip(RoundedCornerShape(topStart = if (embedded) 15.dp else 16.dp, topEnd = if (embedded) 15.dp else 16.dp))
                        .background(GuildHallUmberDark)
                        .testTag("guild_hall_artwork_container")
                ) {
                    // Activity state semantic marker
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(
                                if (sceneState.isActiveHall) "guild_hall_state_active"
                                else "guild_hall_state_quiet"
                            )
                    )

                    // LAYER 1: Dog-free painterly tavern hall backdrop
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_layer_backdrop")
                    ) {
                        if (effectiveReducedMotion) {
                            GuildHallRoomBackdrop(sceneState.activityState)
                        } else {
                            Crossfade(
                                targetState = sceneState.activityState,
                                animationSpec = tween(durationMillis = 520),
                                label = "guild_hall_room_crossfade"
                            ) { state ->
                                GuildHallRoomBackdrop(state)
                            }
                        }
                    }

                    // LAYER 2: Dynamic room lighting (window time-of-day wash, animated hearth flames, Lv 60 banner glow)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_layer_room_lighting")
                    ) {
                        drawGuildHallBackgroundAtmosphere(
                            vp = viewport,
                            sceneState = sceneState,
                            ambientPhase = ambientPhase,
                            reducedMotion = freezeAmbientVisuals,
                            reactions = reactionSnapshot
                        )
                    }

                    // LAYER 3: Subtle background Sesame Shiba curled sleeping on the braided hearth rug (max 1)
                    // Stays asleep with fixed body, paws & contact shadow; only its ear flicks gently.
                    if (backgroundShiba != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("guild_hall_layer_hearth_shiba")
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val u = viewport.unit()
                                drawGroundedContactShadow(
                                    center = viewport.point(backgroundShiba.seat.xFraction, backgroundShiba.seat.yFraction - 0.018f),
                                    radiusPx = u * 0.135f,
                                    scaleX = 1.42f,
                                    scaleY = 0.34f,
                                    alpha = 0.62f
                                )
                            }
                            AlignedPoseSceneSprite(
                                restingDrawableRes = R.drawable.guild_shiba_hearth_curled,
                                peakDrawableRes = R.drawable.guild_shiba_hearth_curled_peak,
                                showPeakPose = reactionSnapshot.hearthEarFlickPose,
                                aspectRatio = ASPECT_HEARTH_CURLED,
                                vp = viewport,
                                centerXFraction = backgroundShiba.seat.xFraction,
                                bottomYFraction = backgroundShiba.seat.yFraction,
                                heightFraction = backgroundShiba.seat.heightFraction,
                                ambientTintAlpha = if (isQuietHall) 0.24f else 0.08f,
                                ambientTintColor = if (isQuietHall) Color(0xFF1A120D) else GuildHallWarmShadow,
                                pulseProgress = reactionSnapshot.hearthDogPulse,
                                reducedMotion = effectiveReducedMotion,
                                testTag = "guild_hall_sprite_hearth"
                            )
                        }
                    }

                    // LAYER 4: Depth-sorted painterly mid-ground (working Shibas + fixed oak war table + ledger mark)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_layer_midground_scene")
                    ) {
                        // Grounded floor shadows under the oak war table and foreground craft bench (always fixed)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val u = viewport.unit()
                            drawGroundedContactShadow(
                                center = viewport.point(0.685f, 0.965f),
                                radiusPx = u * 0.36f,
                                scaleX = 1.65f,
                                scaleY = 0.28f,
                                alpha = 0.68f
                            )
                            if (slot1 != null) {
                                drawGroundedContactShadow(
                                    center = viewport.point(0.220f, 0.965f),
                                    radiusPx = u * 0.25f,
                                    scaleX = 1.50f,
                                    scaleY = 0.30f,
                                    alpha = 0.66f
                                )
                            }
                        }

                        // 4A. Slot 2 (LANTERN_SIDE): Cream-White scribe Shiba behind right edge of war table
                        if (slot2 != null) {
                            AlignedPoseSceneSprite(
                                restingDrawableRes = R.drawable.guild_shiba_lantern_scribe,
                                peakDrawableRes = R.drawable.guild_shiba_lantern_scribe_peak,
                                showPeakPose = reactionSnapshot.slot2PeakPose,
                                aspectRatio = ASPECT_LANTERN_SCRIBE,
                                vp = viewport,
                                centerXFraction = slot2.slot.xFraction,
                                bottomYFraction = slot2.slot.yFraction,
                                heightFraction = slot2.slot.heightFraction,
                                ambientTintAlpha = if (isQuietHall) 0.22f else 0.05f,
                                ambientTintColor = if (isQuietHall) Color(0xFF1A120D) else GuildHallWarmShadow,
                                pulseProgress = reactionSnapshot.slot2Pulse,
                                reducedMotion = effectiveReducedMotion,
                                testTag = "guild_hall_sprite_slot_2"
                            )
                        }

                        // 4B. Heavy Beveled Oak War Table with parchment map, compass, open ledger, scrolls & brass lantern
                        PainterlySceneSprite(
                            drawableRes = R.drawable.guild_hall_war_table,
                            aspectRatio = ASPECT_WAR_TABLE,
                            vp = viewport,
                            centerXFraction = 0.695f,
                            bottomYFraction = 1.035f,
                            heightFraction = 0.520f,
                            ambientTintAlpha = if (isQuietHall) 0.18f else 0.02f,
                            ambientTintColor = Color(0xFF17100A)
                        )

                        // 4B-2. Foreground Guild Ledger overlay: visible two-stroke quill ink + single painted bookmark
                        // Layered above the war table so it reads crisply even when no scribe dog is seated.
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("guild_hall_layer_ledger_mark")
                        ) {
                            drawGuildHallLedgerMarkAndQuill(
                                vp = viewport,
                                sceneState = sceneState,
                                reactions = reactionSnapshot
                            )
                        }

                        if (sceneState.hasLedgerBookmark) {
                            val event = sceneState.latestConfirmedLevelUp
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .semantics {
                                        contentDescription = if (event != null) {
                                             "Painted ledger bookmark for ${event.memberName} ${event.levelChangeLabel}"
                                        } else {
                                             "Painted ledger bookmark"
                                        }
                                        stateDescription = if (reactionSnapshot.isCelebratingLevelUp) {
                                            "marking"
                                        } else {
                                            "settled"
                                        }
                                    }
                                    .testTag("guild_hall_ledger_bookmark")
                            )
                        }

                        // 4C. Slot 0 (MAP_TABLE): Red-Orange Shiba over the war map (or solo quiet Maru if empty)
                        // Pixel-locked paws, shoulders & collar; on tap turns near ear toward viewer & glances up ~320 ms.
                        AlignedPoseSceneSprite(
                            restingDrawableRes = R.drawable.guild_shiba_map_study,
                            peakDrawableRes = R.drawable.guild_shiba_map_study_peak,
                            showPeakPose = reactionSnapshot.slot0PeakPose,
                            aspectRatio = ASPECT_MAP_STUDY,
                            vp = viewport,
                            centerXFraction = GuildHallAnchorSlot.MAP_TABLE.xFraction,
                            bottomYFraction = GuildHallAnchorSlot.MAP_TABLE.yFraction,
                            heightFraction = GuildHallAnchorSlot.MAP_TABLE.heightFraction,
                            ambientTintAlpha = if (isQuietHall) 0.19f else 0.03f,
                            ambientTintColor = if (isQuietHall) Color(0xFF1B120C) else GuildHallWarmShadow,
                            pulseProgress = reactionSnapshot.slot0Pulse,
                            reducedMotion = effectiveReducedMotion,
                            testTag = "guild_hall_sprite_slot_0"
                        )

                        // 4D. Slot 1 (CRAFT_BENCH): Foreground-left Black-and-Tan Shiba on oak bench
                        // Pixel-locked bench, totem, quiver & paws; on tap perks near ear with warm hearthlight on gear.
                        if (slot1 != null) {
                            AlignedPoseSceneSprite(
                                restingDrawableRes = R.drawable.guild_shiba_bench_tending,
                                peakDrawableRes = R.drawable.guild_shiba_bench_tending_peak,
                                showPeakPose = reactionSnapshot.slot1PeakPose,
                                aspectRatio = ASPECT_BENCH_TENDING,
                                vp = viewport,
                                centerXFraction = slot1.slot.xFraction,
                                bottomYFraction = slot1.slot.yFraction,
                                heightFraction = slot1.slot.heightFraction,
                                ambientTintAlpha = if (isQuietHall) 0.18f else 0.03f,
                                ambientTintColor = if (isQuietHall) Color(0xFF1A120C) else GuildHallWarmShadow,
                                pulseProgress = reactionSnapshot.slot1Pulse,
                                reducedMotion = effectiveReducedMotion,
                                testTag = "guild_hall_sprite_slot_1"
                            )
                        }

                        // 4E. Subtle class-cued atmospheric prop shimmer (no flat icons or stickers)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawGuildHallClassAndLightingRim(
                                vp = viewport,
                                sceneState = sceneState,
                                ambientPhase = ambientPhase,
                                reducedMotion = freezeAmbientVisuals,
                                reactions = reactionSnapshot
                            )
                        }
                    }

                    // LAYER 5: Foreground atmospheric light, brass lantern glow, rising embers & floating dust motes
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_layer_atmosphere_foreground")
                    ) {
                        drawGuildHallForegroundAtmosphere(
                            vp = viewport,
                            sceneState = sceneState,
                            ambientPhase = ambientPhase,
                            reducedMotion = freezeAmbientVisuals,
                            reactions = reactionSnapshot
                        )
                    }

                    // TACTILE INTERACTION LAYER: purely in-scene visual reactions (zero character links or popups)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Warm the Guild Hall hearth and lantern",
                                onClick = { reactionState.triggerSceneSurface() }
                            )
                            .semantics {
                                contentDescription = "Guild Hall scene surface"
                                stateDescription = reactionState.lastReactionSummary
                            }
                            .testTag("guild_hall_scene_surface")
                    )

                    // Stone hearth tactile hotspot
                    SceneTactileHotspot(
                        vp = viewport,
                        centerXFraction = 0.425f,
                        centerYFraction = 0.39f,
                        widthArtHeightFraction = 0.20f,
                        heightArtHeightFraction = 0.20f,
                        contentDescription = "Crackling stone fireplace hearth",
                        onClickLabel = "Stoke the hearth embers",
                        stateDescription = if (reactionState.lastReactionTarget == "hearth") "brightened" else "steady",
                        onClick = { reactionState.triggerHearth() },
                        testTag = "guild_hall_hearth_hotspot"
                    )

                    // Brass table lantern tactile hotspot
                    SceneTactileHotspot(
                        vp = viewport,
                        centerXFraction = 0.865f,
                        centerYFraction = 0.74f,
                        widthArtHeightFraction = 0.16f,
                        heightArtHeightFraction = 0.18f,
                        contentDescription = "Warm brass war-table lantern",
                        onClickLabel = "Brighten the brass lantern",
                        stateDescription = if (reactionState.lastReactionTarget == "lantern") "brightened" else "steady",
                        onClick = { reactionState.triggerLantern() },
                        testTag = "guild_hall_lantern_hotspot"
                    )

                    // Background hearth Sesame Shiba tactile target (at most 1)
                    if (backgroundShiba != null) {
                        SceneTactileHotspot(
                            vp = viewport,
                            centerXFraction = 0.492f,
                            centerYFraction = 0.59f,
                            widthArtHeightFraction = 0.22f,
                            heightArtHeightFraction = 0.16f,
                            contentDescription = "${backgroundShiba.coat.label} Shiba ${backgroundShiba.posture.activityLabel}",
                            onClickLabel = "Sleepy ear flick reaction",
                            stateDescription = buildString {
                                append(
                                    if (reactionState.lastReactionTarget == "hearth_shiba_${backgroundShiba.seat.seatIndex}") {
                                        "reacted"
                                    } else {
                                        "resting"
                                    }
                                )
                                append(if (reactionSnapshot.hearthEarFlickPose) "|pose:peak" else "|pose:rest")
                            },
                            onClick = { reactionState.triggerHearthShiba(backgroundShiba) },
                            testTag = "guild_hall_hearth_shiba_${backgroundShiba.seat.seatIndex}"
                        )
                    }

                    // Prominent class-styled working Shibas tactile targets (strictly capped at 3)
                    anchors.forEach { anchor ->
                        val classTitle = anchor.wowClass?.displayName ?: "Guildmate"
                        val (cx, cy, wf, hf) = when (anchor.slot.slotIndex) {
                            0 -> Quad(0.665f, 0.52f, 0.28f, 0.30f)
                            1 -> Quad(0.228f, 0.74f, 0.34f, 0.38f)
                            else -> Quad(0.885f, 0.52f, 0.22f, 0.24f)
                        }
                        val isAtPeakPose = when (anchor.slot.slotIndex) {
                            0 -> reactionSnapshot.slot0PeakPose
                            1 -> reactionSnapshot.slot1PeakPose
                            else -> reactionSnapshot.slot2PeakPose
                        }
                        SceneTactileHotspot(
                            vp = viewport,
                            centerXFraction = cx,
                            centerYFraction = cy,
                            widthArtHeightFraction = wf,
                            heightArtHeightFraction = hf,
                            contentDescription = "${anchor.shortName}, ${anchor.levelBadge} $classTitle (${anchor.coat.label}) ${anchor.posture.activityLabel} with ${anchor.propName}",
                            onClickLabel = "Play gentle in-scene reaction",
                            stateDescription = buildString {
                                append(
                                    if (reactionState.lastReactionTarget == "anchor_${anchor.slot.slotIndex}") {
                                        "reacted"
                                    } else {
                                        "focused"
                                    }
                                )
                                append(if (isAtPeakPose) "|pose:peak" else "|pose:rest")
                            },
                            onClick = { reactionState.triggerAnchor(anchor) },
                            testTag = "guild_hall_crew_shiba_${anchor.slot.slotIndex}"
                        )
                    }

                    // Subtle top-bar whisper status (Hall state + Lv 60 Milestone tier)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = GuildHallUmberDark.copy(alpha = 0.76f),
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = if (sceneState.isActiveHall) {
                                    GuildHallGoldRim.copy(alpha = 0.55f)
                                } else {
                                    Color.White.copy(alpha = 0.16f)
                                }
                            ),
                            modifier = Modifier.testTag("guild_hall_status_badge")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (sceneState.isActiveHall) GuildHallGoldRim
                                            else Color(0xFF94A3B8)
                                        )
                                )
                                Text(
                                    text = sceneState.statusCaption,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFF5EBDC),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("guild_hall_status_text")
                                )
                            }
                        }

                        if (sceneState.sixtyTier != GuildSixtyMilestoneTier.NONE) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = GuildHallUmberDark.copy(alpha = 0.76f),
                                border = BorderStroke(0.75.dp, GuildHallGoldRim.copy(alpha = 0.48f))
                            ) {
                                Text(
                                    text = "${sceneState.sixtyTier.label} · ${sceneState.maxLevelCount} Lv 60",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = maruTabularFontFamily()
                                    ),
                                    color = GuildHallLanternCore,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                        .testTag("guild_hall_sixty_tier_badge")
                                )
                            }
                        }
                    }
                }
            }

            // 2. Oak Guild Title Bar (cleanly below the scene so foreground Shibas stay unobstructed)
            if (bottomOverlayContent != null) {
                HorizontalDivider(color = Color(0xFF33261C), thickness = 0.75.dp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GuildHallWoodFooter)
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    bottomOverlayContent()
                }
            }

            // 3. Bounded 3-Anchor Oak Table Strip (tapping triggers in-scene Shiba reaction only — no links)
            if (sceneState.anchors.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GuildHallWoodFooter)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("guild_hall_anchor_strip"),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    sceneState.anchors.take(GuildHallSceneResolver.MAX_ANCHORS).forEach { anchor ->
                        GuildHallAnchorPlaque(
                            anchor = anchor,
                            highlighted = reactionState.isSlotHighlighted(anchor.slot.slotIndex),
                            onClick = { reactionState.triggerAnchor(anchor) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GuildHallWoodFooter)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("guild_hall_empty_table_note"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Quiet war table · Refresh guild roster to seat your top 3.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCBBBA4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private data class Quad(val a: Float, val b: Float, val c: Float, val d: Float)

/**
 * Tap transform for a Guild Hall Shiba sprite ensuring uniform proportions (scaleX == scaleY)
 * anchored at the paws/base (TransformOrigin(0.5f, 1.0f)), keeping the head, face, and snout
 * completely undistorted throughout the entire reaction curve.
 */
data class GuildHallTapTransform(
    val scaleX: Float,
    val scaleY: Float,
    val pivotX: Float = 0.5f,
    val pivotY: Float = 1.0f,
    val rotationZ: Float = 0f,
    val shearX: Float = 0f,
    val shearY: Float = 0f
) {
    val isUniformScale: Boolean
        get() = kotlin.math.abs(scaleX - scaleY) < 0.0001f

    val isGroundedAtPaws: Boolean
        get() = pivotY >= 0.99f

    val isUndistorted: Boolean
        get() = isUniformScale && rotationZ == 0f && shearX == 0f && shearY == 0f

    val isFixedBase: Boolean
        get() = kotlin.math.abs(scaleX - 1.0f) < 0.0001f &&
            kotlin.math.abs(scaleY - 1.0f) < 0.0001f &&
            rotationZ == 0f && shearX == 0f && shearY == 0f &&
            pivotY >= 0.99f && kotlin.math.abs(pivotX - 0.5f) < 0.0001f
}

/**
 * Derives the tap reaction transform for a Shiba Inu in the Guild Hall scene.
 * Grounded at the paws/base (pivot = 0.5f, 1.0f) and maintains strictly uniform proportions
 * (scaleX == scaleY == 1.0f) with zero shear or rotation, keeping the head and snout completely
 * undistorted across all animation frames.
 */
fun resolveGuildHallShibaTapTransform(
    pulseProgress: Float,
    isPeakPose: Boolean,
    reducedMotion: Boolean
): GuildHallTapTransform {
    if (reducedMotion) {
        return GuildHallTapTransform(
            scaleX = 1f,
            scaleY = 1f,
            pivotX = 0.5f,
            pivotY = 1.0f
        )
    }
    return GuildHallTapTransform(
        scaleX = 1f,
        scaleY = 1f,
        pivotX = 0.5f,
        pivotY = 1.0f
    )
}

/**
 * Positions one pixel-locked static painterly transparent WebP layer within the exact 16:9 viewport
 * of the tavern backdrop without rocking, stretching, or lifting.
 */
@Composable
private fun PainterlySceneSprite(
    @DrawableRes drawableRes: Int,
    aspectRatio: Float,
    vp: GuildHallArtViewport,
    centerXFraction: Float,
    bottomYFraction: Float,
    heightFraction: Float,
    ambientTintAlpha: Float = 0f,
    ambientTintColor: Color = GuildHallWarmShadow
) {
    val density = LocalDensity.current
    val spriteHeightPx = vp.artHeightPx * heightFraction
    val spriteWidthPx = spriteHeightPx * aspectRatio
    val anchorPt = vp.point(centerXFraction, bottomYFraction)
    val leftPx = (anchorPt.x - spriteWidthPx / 2f).roundToInt()
    val topPx = (anchorPt.y - spriteHeightPx).roundToInt()
    val wDp = with(density) { spriteWidthPx.toDp() }
    val hDp = with(density) { spriteHeightPx.toDp() }

    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = if (ambientTintAlpha > 0.005f) {
            ColorFilter.tint(
                color = ambientTintColor.copy(alpha = ambientTintAlpha),
                blendMode = BlendMode.SrcAtop
            )
        } else {
            null
        },
        modifier = Modifier
            .offset { IntOffset(leftPx, topPx) }
            .size(width = wDp, height = hDp)
    )
}

/**
 * Renders a pixel-aligned two-pose Shiba sprite (resting vs peak feature pose) at fixed coordinates.
 * Both painters are preloaded so swapping poses is instantaneous with zero double edges, zero
 * rocking/stretching, zero snout distortion, and zero paw or furniture shift.
 * A subtle grounded reaction anchored at paws/base preserves uniform proportions (scaleX == scaleY)
 * throughout the animation curve.
 */
@Composable
private fun AlignedPoseSceneSprite(
    @DrawableRes restingDrawableRes: Int,
    @DrawableRes peakDrawableRes: Int,
    showPeakPose: Boolean,
    aspectRatio: Float,
    vp: GuildHallArtViewport,
    centerXFraction: Float,
    bottomYFraction: Float,
    heightFraction: Float,
    ambientTintAlpha: Float = 0f,
    ambientTintColor: Color = GuildHallWarmShadow,
    pulseProgress: Float = 0f,
    reducedMotion: Boolean = false,
    testTag: String? = null
) {
    val density = LocalDensity.current
    val spriteHeightPx = vp.artHeightPx * heightFraction
    val spriteWidthPx = spriteHeightPx * aspectRatio
    val anchorPt = vp.point(centerXFraction, bottomYFraction)
    val leftPx = (anchorPt.x - spriteWidthPx / 2f).roundToInt()
    val topPx = (anchorPt.y - spriteHeightPx).roundToInt()
    val wDp = with(density) { spriteWidthPx.toDp() }
    val hDp = with(density) { spriteHeightPx.toDp() }

    val restingPainter = painterResource(restingDrawableRes)
    val peakPainter = painterResource(peakDrawableRes)
    val transform = resolveGuildHallShibaTapTransform(
        pulseProgress = pulseProgress,
        isPeakPose = showPeakPose,
        reducedMotion = reducedMotion
    )

    Image(
        painter = if (showPeakPose) peakPainter else restingPainter,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        colorFilter = if (ambientTintAlpha > 0.005f) {
            ColorFilter.tint(
                color = ambientTintColor.copy(alpha = ambientTintAlpha),
                blendMode = BlendMode.SrcAtop
            )
        } else {
            null
        },
        modifier = Modifier
            .offset { IntOffset(leftPx, topPx) }
            .size(width = wDp, height = hDp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(transform.pivotX, transform.pivotY)
                scaleX = transform.scaleX
                scaleY = transform.scaleY
                rotationZ = transform.rotationZ
            }
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
    )
}

@Composable
private fun SceneTactileHotspot(
    vp: GuildHallArtViewport,
    centerXFraction: Float,
    centerYFraction: Float,
    widthArtHeightFraction: Float,
    heightArtHeightFraction: Float,
    contentDescription: String,
    onClickLabel: String,
    stateDescription: String,
    onClick: () -> Unit,
    testTag: String
) {
    val density = LocalDensity.current
    val wPx = vp.artHeightPx * widthArtHeightFraction
    val hPx = vp.artHeightPx * heightArtHeightFraction
    val center = vp.point(centerXFraction, centerYFraction)
    val leftPx = (center.x - wPx / 2f).roundToInt()
    val topPx = (center.y - hPx / 2f).roundToInt()
    val wDp = with(density) { wPx.toDp() }
    val hDp = with(density) { hPx.toDp() }

    Box(
        modifier = Modifier
            .offset { IntOffset(leftPx, topPx) }
            .size(width = wDp, height = hDp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClickLabel = onClickLabel,
                onClick = onClick
            )
            .semantics {
                this.contentDescription = contentDescription
                this.stateDescription = stateDescription
            }
            .testTag(testTag)
    )
}

@Composable
private fun GuildHallRoomBackdrop(activityState: GuildHallActivityState) {
    val drawableRes = when (activityState) {
        GuildHallActivityState.QUIET -> R.drawable.img_maru_guild_hall_room_quiet
        GuildHallActivityState.ACTIVE -> R.drawable.img_maru_guild_hall_room_active
    }
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun GuildHallAnchorPlaque(
    anchor: GuildHallAnchorMember,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val classColor = anchor.wowClass?.color ?: GuildHallGoldRim
    val isEndgame = anchor.propTier == GuildAnchorPropTier.ENDGAME_60
    val borderColor = when {
        highlighted -> GuildHallLanternCore.copy(alpha = 0.85f)
        isEndgame -> GuildHallGoldRim.copy(alpha = 0.45f)
        else -> Color(0xFF3A2D23)
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) Color(0xFF33271E) else Color(0xFF261E18))
            .border(width = if (highlighted) 1.1.dp else 0.85.dp, color = borderColor, shape = RoundedCornerShape(8.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = "Nudge ${anchor.shortName} in the Guild Hall scene",
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .semantics {
                stateDescription = if (highlighted) "highlighted" else "steady"
            }
            .testTag("guild_hall_anchor_slot_${anchor.slot.slotIndex}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isEndgame) 8.dp else 7.dp)
                .clip(CircleShape)
                .background(classColor)
                .then(
                    if (isEndgame) {
                        Modifier.border(1.dp, GuildHallLanternCore, CircleShape)
                    } else {
                        Modifier
                    }
                )
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = anchor.shortName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = TextUnit(11f, TextUnitType.Sp),
                        lineHeight = TextUnit(13f, TextUnitType.Sp)
                    ),
                    color = Color(0xFFF5EBDC),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = anchor.levelBadge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = maruTabularFontFamily(),
                        fontSize = TextUnit(10.5f, TextUnitType.Sp),
                        lineHeight = TextUnit(13f, TextUnitType.Sp)
                    ),
                    color = if (isEndgame) GuildHallLanternCore else Color(0xFFCBBBA4),
                    fontWeight = if (isEndgame) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1
                )
            }
            Text(
                text = anchor.propName,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = TextUnit(10f, TextUnitType.Sp),
                    lineHeight = TextUnit(12f, TextUnitType.Sp)
                ),
                color = Color(0xFFB5A38C),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
