package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.rounded.Backpack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildChronicleDisplayEntry
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildHallAchievement
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallMood
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildHallTimeAmbience
import com.example.data.GuildLedgerEntry
import com.example.data.GuildLedgerEntryKind
import com.example.data.GuildLedgerSummary
import com.example.data.GuildSixtyMilestoneTier
import com.example.data.HearthCompanion
import com.example.domain.formatRelativeAge
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

private const val GUILD_SCENE_CROSSFADE_MS = 300
private const val GUILD_DAY_NIGHT_CROSSFADE_MS = 1_200
private const val HOUR_MS = 3_600_000L
private const val EVENT_AWAKE_HOLD_MS = 2_000L
private const val PLAQUE_HIGHLIGHT_HOLD_MS = 380L
private const val LEVEL_UP_WARMTH_HOLD_MS = 620L
private const val PLAQUE_FACT_HOLD_MS = 4_000L

/**
 * Explicit Guild Hall drawable keys isolated from Campfire artwork (Tank, Healer, DPS + 1 sleeping
 * dog naturally painted into the Guild Hall). Both `guild_hall_idle.webp` and
 * `guild_hall_event_awake.webp` are referenced directly via `R.drawable.*`, while `keep.xml`
 * protects optional dynamic `@drawable/guild_prop_*` overlays.
 */
internal const val GUILD_HALL_IDLE_DRAWABLE_NAME = "guild_hall_idle"
internal const val GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME = "guild_hall_event_awake"
internal const val GUILD_HALL_NIGHT_DRAWABLE_NAME = "guild_hall_night"
internal const val GUILD_HALL_NIGHT_AWAKE_DRAWABLE_NAME = "guild_hall_night_awake"
internal const val GUILD_HALL_EVENT_AWAKE_STATUS_CAPTION = "Crew Stirred · Event"

/**
 * Test-only semantics key carrying the Guild Hall scene's raw diagnostics.
 * Published on the [Surface] node instead of [androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
 * so the pipe-delimited debug string never leaks into a screen reader's spoken state.
 */
internal object GuildHallSemantics {
    val diagnostics = SemanticsPropertyKey<String>("guildHallDiagnostics")
}

/**
 * Resolves the unified 4-Shiba Guild Hall illustration for the active [mood] and [sceneState].
 * Defaults directly to the compile-time Guild Hall drawables (`R.drawable.guild_hall_idle` and
 * `R.drawable.guild_hall_event_awake`), completely separate from Campfire drawables.
 * When a custom [resolveDrawableByName] lookup is supplied (e.g. in fallback unit tests),
 * locks both moods to the same frame whenever a distinct `EVENT_AWAKE` frame is absent so
 * tapping never shifts framing between mismatched images.
 *
 * During [GuildHallTimeAmbience.LATE_NIGHT] the night pair is used, but only when both of its frames
 * resolve, so a night frame is never mixed with a daytime one.
 */
@DrawableRes
internal fun resolveGuildHallSceneDrawableRes(
    sceneState: GuildHallSceneState,
    mood: GuildHallMood = GuildHallMood.IDLE,
    resolveDrawableByName: ((String) -> Int)? = null,
    timeAmbience: GuildHallTimeAmbience = sceneState.timeAmbience
): Int {
    if (timeAmbience == GuildHallTimeAmbience.LATE_NIGHT) {
        val nightRes = resolveDrawableByName?.invoke(GUILD_HALL_NIGHT_DRAWABLE_NAME)
            ?: R.drawable.guild_hall_night
        val nightAwakeRes = resolveDrawableByName?.invoke(GUILD_HALL_NIGHT_AWAKE_DRAWABLE_NAME)
            ?: R.drawable.guild_hall_night_awake
        if (nightRes != 0 && nightAwakeRes != 0) {
            return when (mood) {
                GuildHallMood.IDLE -> nightRes
                GuildHallMood.EVENT_AWAKE -> nightAwakeRes
            }
        }
    }
    val idleRes = resolveDrawableByName?.invoke(GUILD_HALL_IDLE_DRAWABLE_NAME)
        ?: R.drawable.guild_hall_idle
    val eventAwakeRes = resolveDrawableByName?.invoke(GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME)
        ?: R.drawable.guild_hall_event_awake
    if (idleRes != 0 || eventAwakeRes != 0) {
        return when (mood) {
            GuildHallMood.IDLE -> if (idleRes != 0) idleRes else eventAwakeRes
            GuildHallMood.EVENT_AWAKE -> if (eventAwakeRes != 0) eventAwakeRes else idleRes
        }
    }
    return when (sceneState.activityState) {
        GuildHallActivityState.ACTIVE -> R.drawable.img_maru_guild_hall_active
        GuildHallActivityState.QUIET -> R.drawable.img_maru_guild_hall_quiet
    }
}

/** The two frames shown together at one time of day. */
private data class GuildHallScenePair(
    @param:DrawableRes val idleRes: Int,
    @param:DrawableRes val awakeRes: Int
)

/**
 * Current time of day for the painting. Checks the clock when the hall opens, on [resumeTick], when [nowMs]
 * changes and at each full local hour, so the scene follows the evening without a sync. Kept apart from
 * [GuildHallSceneState] so a passing hour never touches status text, freshness or level-up celebrations.
 * A fixed [nowMs] without a [clock] stays fixed; without either, the system clock is used.
 */
@Composable
internal fun rememberGuildHallTimeAmbience(
    nowMs: Long?,
    resumeTick: Int,
    clock: (() -> Long)? = null
): GuildHallTimeAmbience {
    if (clock == null && nowMs != null) return GuildHallSceneResolver.resolveTimeAmbience(nowMs)
    val readClock = clock ?: System::currentTimeMillis
    var ambience by remember(nowMs) { mutableStateOf(GuildHallSceneResolver.resolveTimeAmbience(readClock())) }
    LaunchedEffect(nowMs, resumeTick) {
        while (true) {
            val now = readClock()
            ambience = GuildHallSceneResolver.resolveTimeAmbience(now)
            val localMs = now + TimeZone.getDefault().getOffset(now)
            delay((HOUR_MS - Math.floorMod(localMs, HOUR_MS)).milliseconds)
        }
    }
    return ambience
}

/**
 * Safely resolves an optional diegetic painted prop drawable (`guild_prop_*`) from `res/drawable/`.
 * Returns `0` whenever [drawableName] is absent or no matching PNG/WebP resource exists so the
 * scene renders zero placeholders on top of the painting.
 */
@DrawableRes
internal fun resolveOptionalGuildPropDrawableRes(
    drawableName: String?,
    resolveDrawableByName: (String) -> Int
): Int {
    val normalized = drawableName?.trim().orEmpty()
    if (normalized.isEmpty()) return 0
    return runCatching { resolveDrawableByName(normalized) }.getOrDefault(0)
}

private fun resolveGuildAchievementIcon(id: GuildHallAchievementId): ImageVector = when (id) {
    GuildHallAchievementId.FIRST_LEDGER_SYNC -> Icons.AutoMirrored.Rounded.MenuBook
    GuildHallAchievementId.FOUNDING_PACK -> Icons.Filled.Bookmark
    GuildHallAchievementId.MASTER_CRAFTER -> Icons.Filled.Science
    GuildHallAchievementId.FIRST_MILESTONE -> Icons.Rounded.Whatshot
    GuildHallAchievementId.CORE_LEVEL_20 -> Icons.Filled.Groups
    GuildHallAchievementId.CORE_LEVEL_40 -> Icons.AutoMirrored.Rounded.Assignment
    GuildHallAchievementId.LEVEL_60_TRAILBLAZER -> Icons.Rounded.Shield
    GuildHallAchievementId.CORE_LEVEL_60 -> Icons.Filled.Star
    GuildHallAchievementId.FULL_ROSTER_SYNCED -> Icons.Filled.Sync
    GuildHallAchievementId.GUILD_CENTURY -> Icons.Filled.AutoAwesome
    GuildHallAchievementId.HEALTHY_COFFERS -> Icons.Rounded.Backpack
    GuildHallAchievementId.ARTISAN_GUILD -> Icons.Rounded.EmojiEvents
}

/**
 * Lightweight, grounded in-scene reaction controller for the unified Guild Hall scene.
 * Tapping the background scene or receiving a guild event (fresh sync, level-up, or new
 * achievement) transitions [mood] from [GuildHallMood.IDLE] to [GuildHallMood.EVENT_AWAKE]
 * for ~2 seconds with a warm hearth/lantern flare, then settles cleanly back to [GuildHallMood.IDLE].
 * Repeated triggers cancel and replace any in-flight hold rather than queuing.
 */
@Stable
internal class GuildHallSceneReactionState(
    private val scope: CoroutineScope,
    private val reducedMotionProvider: () -> Boolean,
) {
    private val warmthFlareAnim = Animatable(0f)

    private var moodJob: Job? = null
    private var highlightJob: Job? = null
    private var warmthJob: Job? = null
    private var levelUpJob: Job? = null
    private var plaqueFactJob: Job? = null

    private var moodToken = 0
    private var highlightToken = 0
    private var levelUpToken = 0

    var mood by mutableStateOf(GuildHallMood.IDLE)
        private set

    var highlightedSlotIndex by mutableStateOf<Int?>(null)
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

    /** Whose fact the oak footer shows right now. */
    var factMemberSlug by mutableStateOf<String?>(null)
        private set

    val warmthFlare: Float
        get() = warmthFlareAnim.value

    fun isSlotHighlighted(slotIndex: Int): Boolean = highlightedSlotIndex == slotIndex

    fun triggerAnchor(anchor: GuildHallAnchorMember) {
        val slotIndex = anchor.slot.slotIndex
        reactionCount += 1
        lastReactionTarget = "anchor_$slotIndex"
        lastReactionSummary = "${anchor.shortName} ${anchor.posture.activityLabel}"
        triggerSlotHighlight(slotIndex)
        triggerWarmthPulse(peak = 0.72f)
        if (anchor.familiarFact != null) showFact(anchor.member.normalizedSlug)
    }

    fun triggerSceneSurface() {
        reactionCount += 1
        lastReactionTarget = "scene"
        lastReactionSummary = "guild hall perks up in the warm firelight"
        triggerEventAwake(holdMs = EVENT_AWAKE_HOLD_MS)
        triggerWarmthPulse(peak = 0.85f)
    }

    /**
     * Triggers the brief [GuildHallMood.EVENT_AWAKE] scene state (~2s) for a live guild event
     * such as a fresh ledger sync or a newly unlocked achievement.
     */
    fun triggerGuildEvent(reason: String, holdMs: Long = EVENT_AWAKE_HOLD_MS) {
        lastReactionSummary = "guild hall stirs for $reason"
        triggerEventAwake(holdMs = holdMs)
        if (!reducedMotionProvider()) {
            triggerWarmthPulse(peak = 0.82f)
        }
    }

    /**
     * Records a one-time confirmed guildmate level-up acknowledgement with a brief [GuildHallMood.EVENT_AWAKE]
     * state and warm hearth glow. Under reduced motion, settles immediately with zero animation.
     */
    fun triggerLevelUpWarmth() {
        if (reducedMotionProvider()) {
            isCelebratingLevelUp = false
            levelUpJob?.cancel()
            moodJob?.cancel()
            mood = GuildHallMood.IDLE
            scope.launch {
                warmthFlareAnim.snapTo(0f)
            }
            return
        }
        levelUpCelebrationCount += 1
        val token = ++levelUpToken
        isCelebratingLevelUp = true
        lastReactionSummary = "ledger bookmark warms in the firelight"
        triggerEventAwake(holdMs = EVENT_AWAKE_HOLD_MS)
        triggerWarmthPulse(peak = 1.0f)
        levelUpJob?.cancel()
        levelUpJob = scope.launch {
            delay(LEVEL_UP_WARMTH_HOLD_MS.milliseconds)
            if (levelUpToken == token) {
                isCelebratingLevelUp = false
            }
        }
    }

    private fun triggerEventAwake(holdMs: Long) {
        val token = ++moodToken
        mood = GuildHallMood.EVENT_AWAKE
        moodJob?.cancel()
        moodJob = scope.launch {
            delay(holdMs.milliseconds)
            if (moodToken == token) {
                mood = GuildHallMood.IDLE
            }
        }
    }

    private fun showFact(memberSlug: String) {
        factMemberSlug = memberSlug
        plaqueFactJob?.cancel()
        plaqueFactJob = scope.launch {
            delay(PLAQUE_FACT_HOLD_MS.milliseconds)
            factMemberSlug = null
        }
    }

    private fun triggerSlotHighlight(slotIndex: Int) {
        val token = ++highlightToken
        highlightedSlotIndex = slotIndex
        highlightJob?.cancel()
        highlightJob = scope.launch {
            delay(PLAQUE_HIGHLIGHT_HOLD_MS.milliseconds)
            if (highlightToken == token) {
                highlightedSlotIndex = null
            }
        }
    }

    private fun triggerWarmthPulse(peak: Float) {
        warmthJob?.cancel()
        warmthJob = scope.launch {
            if (reducedMotionProvider()) {
                warmthFlareAnim.snapTo(0.45f)
                delay(PLAQUE_HIGHLIGHT_HOLD_MS.milliseconds)
                warmthFlareAnim.snapTo(0f)
            } else {
                warmthFlareAnim.animateTo(
                    targetValue = peak,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                )
                delay(180.milliseconds)
                warmthFlareAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
                )
            }
        }
    }
}

@Composable
internal fun rememberGuildHallReactionState(reducedMotion: Boolean): GuildHallSceneReactionState {
    val scope = rememberCoroutineScope()
    var latestReducedMotion by remember { mutableStateOf(reducedMotion) }
    latestReducedMotion = reducedMotion
    return remember(scope) {
        GuildHallSceneReactionState(
            scope = scope,
            reducedMotionProvider = { latestReducedMotion }
        )
    }
}

/**
 * Unified, cohesive Guild Hall scene card:
 * - Renders 2 cohesive Guild Hall frames swapped between [GuildHallMood.IDLE] and
 *   [GuildHallMood.EVENT_AWAKE] via smooth 300ms [Crossfade] (instant under [reducedMotion]).
 * - Draws [HearthAmbientOverlay] on top of the scene artwork (pulsing fireplace + tabletop
 *   lantern glows and ~12 slow-drifting warm dust motes/embers; static glow only under reduced motion).
 * - Keeps the painting completely unobstructed (no floating hotspot dots or per-dog hitboxes):
 *   tapping the scene wakes [GuildHallMood.EVENT_AWAKE] briefly (~2s), and a single compact trophy
 *   pill in the scene corner opens the full Guild Hall achievements breakdown sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuildHallSceneCard(
    sceneState: GuildHallSceneState,
    modifier: Modifier = Modifier,
    reducedMotion: Boolean = rememberReducedMotion(),
    embedded: Boolean = false,
    artworkHeight: Dp? = null,
    isSceneVisible: Boolean = true,
    isTabActive: Boolean = true,
    isLifecycleActiveOverride: Boolean? = null,
    nowMs: Long? = null,
    timeAmbience: GuildHallTimeAmbience = sceneState.timeAmbience,
    onMarkLevelUpSeen: (String) -> Unit = {},
    propDrawableResolver: ((String) -> Int)? = null,
    bottomOverlayContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleActive by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    var foregroundClockTick by remember(lifecycleOwner) {
        mutableIntStateOf(0)
    }
    var systemReducedMotion by remember(context) {
        mutableStateOf(isAnimatorDurationScaleDisabled(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        var wasBackgrounded = !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val observer = LifecycleEventObserver { _, event ->
            isLifecycleActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    wasBackgrounded = true
                }
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    if (wasBackgrounded) {
                        wasBackgrounded = false
                        foregroundClockTick += 1
                    }
                    systemReducedMotion = isAnimatorDurationScaleDisabled(context)
                }
                else -> Unit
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
    val effectiveLifecycleActive = isLifecycleActiveOverride ?: isLifecycleActive
    val effectiveSceneVisible = isTabActive && isSceneVisible
    val isAmbientRunning = !effectiveReducedMotion && effectiveSceneVisible && effectiveLifecycleActive
    val isSyncingGuild = sceneState.activityReason == GuildHallActivityReason.SYNCING

    var showAchievementsSheet by rememberSaveable { mutableStateOf(false) }

    // Acknowledge fresh confirmed guildmate level-up once per Guild Hall visit,
    // only when the Guild tab is active, the scene artwork is actually visible,
    // the application is in an appropriate foreground lifecycle state, and the event remains fresh.
    var celebratedInVisitKey by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSeenKey = sceneState.levelUpSeenKey
    val event = sceneState.latestConfirmedLevelUp
    val fallbackNowMs = remember(nowMs == null, pendingSeenKey, event?.observedAtEpochMs, foregroundClockTick) {
        if (nowMs == null) System.currentTimeMillis() else 0L
    }
    val isEventFresh = if (event != null && event.observedAtEpochMs > 0L) {
        val currentMs = nowMs ?: fallbackNowMs
        (currentMs - event.observedAtEpochMs) in 0L..GuildHallSceneResolver.LEVEL_UP_CELEBRATION_WINDOW_MS
    } else {
        sceneState.isFreshLevelUpForCelebration
    }
    val canCelebrateLevelUp = effectiveSceneVisible &&
        effectiveLifecycleActive &&
        isEventFresh &&
        sceneState.hasPendingLevelUpCelebration &&
        pendingSeenKey != null &&
        pendingSeenKey != celebratedInVisitKey

    LaunchedEffect(
        pendingSeenKey,
        sceneState.hasPendingLevelUpCelebration,
        effectiveSceneVisible,
        effectiveLifecycleActive,
        isEventFresh
    ) {
        if (canCelebrateLevelUp && pendingSeenKey != null) {
            celebratedInVisitKey = pendingSeenKey
            onMarkLevelUpSeen(pendingSeenKey)
            reactionState.triggerLevelUpWarmth()
        }
    }

    // Trigger brief EVENT_AWAKE when a live guild sync starts/completes while viewing the hall.
    var seenSyncToken by rememberSaveable { mutableStateOf(sceneState.syncEventToken) }
    var wasSyncing by remember { mutableStateOf(isSyncingGuild) }
    LaunchedEffect(sceneState.syncEventToken, isSyncingGuild) {
        val syncStarted = isSyncingGuild && !wasSyncing
        val syncCompleted = sceneState.syncEventToken != null &&
            seenSyncToken != null &&
            sceneState.syncEventToken != seenSyncToken
        if (syncStarted) {
            reactionState.triggerGuildEvent("guild_sync")
        } else if (syncCompleted) {
            reactionState.triggerGuildEvent("fresh_sync")
        }
        wasSyncing = isSyncingGuild
        seenSyncToken = sceneState.syncEventToken
    }

    // Trigger brief EVENT_AWAKE when a new guild achievement unlocks during the session.
    val unlockedAchievementKey = remember(sceneState.achievements) {
        sceneState.achievements
            .filter { it.isUnlocked }
            .joinToString(",") { it.id.name }
    }
    var seenUnlockedKey by rememberSaveable { mutableStateOf(unlockedAchievementKey) }
    LaunchedEffect(unlockedAchievementKey) {
        val previous = seenUnlockedKey.split(',').filter { it.isNotBlank() }.toSet()
        val current = unlockedAchievementKey.split(',').filter { it.isNotBlank() }.toSet()
        if ((current - previous).isNotEmpty()) {
            reactionState.triggerGuildEvent("achievement_unlocked")
        }
        seenUnlockedKey = unlockedAchievementKey
    }

    val scenePair = GuildHallScenePair(
        idleRes = resolveGuildHallSceneDrawableRes(
            sceneState = sceneState,
            mood = GuildHallMood.IDLE,
            timeAmbience = timeAmbience
        ),
        awakeRes = resolveGuildHallSceneDrawableRes(
            sceneState = sceneState,
            mood = GuildHallMood.EVENT_AWAKE,
            timeAmbience = timeAmbience
        )
    )
    val isNightScene = scenePair.idleRes == R.drawable.guild_hall_night
    // The night brazier has burned down to embers: its glow sits lower and softer, fading along with the painting.
    val nightGlow by animateFloatAsState(
        targetValue = if (isNightScene) 1f else 0f,
        animationSpec = if (effectiveReducedMotion) snap() else tween(durationMillis = GUILD_DAY_NIGHT_CROSSFADE_MS),
        label = "guild_hall_night_glow"
    )

    val effectivePropResolver: (String) -> Int = remember(context, propDrawableResolver) {
        propDrawableResolver ?: { name ->
            context.resources.getIdentifier(name, "drawable", context.packageName)
        }
    }
    val resolvedDiegeticProps = remember(sceneState.achievements, effectivePropResolver) {
        sceneState.achievements.mapNotNull { achievement ->
            if (!achievement.isUnlocked) return@mapNotNull null
            val resId = resolveOptionalGuildPropDrawableRes(
                drawableName = achievement.drawableName,
                resolveDrawableByName = effectivePropResolver
            )
            if (resId != 0) achievement to resId else null
        }
    }

    val cardBorderColor = if (sceneState.isActiveHall || reactionState.mood == GuildHallMood.EVENT_AWAKE) {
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
                this[GuildHallSemantics.diagnostics] = buildString {
                    append("reactions:${reactionState.reactionCount}")
                    append("|target:${reactionState.lastReactionTarget}")
                    append("|reducedMotion:$effectiveReducedMotion")
                    append("|ambientActive:$isAmbientRunning")
                    append("|bookmark:${sceneState.hasLedgerBookmark}")
                    append("|levelUpCelebrations:${reactionState.levelUpCelebrationCount}")
                    append("|mood:${reactionState.mood.name.lowercase()}")
                }
                contentDescription = buildString {
                    append(if (sceneState.isActiveHall) "Active Guild Hall" else "Quiet Guild Hall")
                    append(
                        if (isNightScene) {
                            " unified tavern scene at night with sleeping guildmates and hearth dog. "
                        } else {
                            " unified tavern scene with guildmates and sleeping hearth dog. "
                        }
                    )
                    if (sceneState.maxLevelCount > 0) {
                        append("${sceneState.sixtyTier.label} tier with ${sceneState.maxLevelCount} level 60 members. ")
                    }
                    if (sceneState.achievements.isNotEmpty()) {
                        append("${sceneState.unlockedAchievementCount} of ${sceneState.achievements.size} guild achievements unlocked. ")
                    }
                    sceneState.latestConfirmedLevelUp?.let { event ->
                        append("Guild ledger bookmarked for ${event.memberName} ${event.levelChangeLabel}. ")
                    }
                    if (sceneState.anchors.isNotEmpty()) {
                        append("Featured guildmates: ")
                        append(
                            sceneState.anchors.joinToString(", ") {
                                "${it.shortName} ${it.levelBadge} (${it.propName})"
                            }
                        )
                    }
                }
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 1. Unified ~16:9 Guild Hall Scene (IDLE <-> EVENT_AWAKE) + HearthAmbientOverlay
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val containerWidth = maxWidth
                val resolvedArtworkHeight = artworkHeight ?: if (embedded) {
                    minOf(202.dp, (containerWidth / 1.72f).coerceAtLeast(174.dp))
                } else {
                    minOf(208.dp, (containerWidth / 1.70f).coerceAtLeast(178.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(resolvedArtworkHeight)
                        .clip(RoundedCornerShape(topStart = if (embedded) 15.dp else 16.dp, topEnd = if (embedded) 15.dp else 16.dp))
                        .background(GuildHallUmberDark)
                        .testTag("guild_hall_artwork_container")
                ) {
                    // Activity & mood semantic markers
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(
                                if (sceneState.isActiveHall) "guild_hall_state_active"
                                else "guild_hall_state_quiet"
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_mood_${reactionState.mood.name.lowercase()}")
                    )

                    // Unified two-state Guild Hall illustration (strictly IDLE <-> EVENT_AWAKE via Crossfade, locked framing)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_scene_artwork")
                    ) {
                        if (effectiveReducedMotion) {
                            GuildHallSceneMoodFrame(
                                mood = reactionState.mood,
                                scenePair = scenePair
                            )
                        } else {
                            // Day <-> night fades slowly around the unchanged IDLE <-> EVENT_AWAKE fade
                            Crossfade(
                                targetState = scenePair,
                                animationSpec = tween(durationMillis = GUILD_DAY_NIGHT_CROSSFADE_MS),
                                label = "guild_hall_day_night_crossfade"
                            ) { targetPair ->
                                Crossfade(
                                    targetState = reactionState.mood,
                                    animationSpec = tween(durationMillis = GUILD_SCENE_CROSSFADE_MS),
                                    label = "guild_hall_scene_crossfade"
                                ) { targetMood ->
                                    GuildHallSceneMoodFrame(
                                        mood = targetMood,
                                        scenePair = targetPair
                                    )
                                }
                            }
                        }
                    }

                    // Opt-in diegetic painted props: rendered strictly for unlocked achievements whose
                    // real `guild_prop_*` PNG/WebP exists in res/drawable/; renders nothing when absent.
                    if (resolvedDiegeticProps.isNotEmpty()) {
                        GuildHallDiegeticPropsLayer(
                            props = resolvedDiegeticProps,
                            containerWidth = containerWidth,
                            containerHeight = resolvedArtworkHeight
                        )
                    }

                    // Pulsing iron brazier & tabletop brass lantern glow + slow-drifting warm dust motes on top of artwork & props
                    HearthAmbientOverlay(
                        reducedMotion = effectiveReducedMotion,
                        isActive = isAmbientRunning,
                        isRoomActive = sceneState.isActiveHall || reactionState.mood == GuildHallMood.EVENT_AWAKE,
                        glowCenterXFraction = lerp(0.21f, 0.19f, nightGlow),
                        glowCenterYFraction = lerp(0.60f, 0.64f, nightGlow),
                        hearthGlowStrength = lerp(1f, 0.6f, nightGlow),
                        lanternCenterXFraction = 0.73f,
                        lanternCenterYFraction = 0.66f,
                        flareIntensity = reactionState.warmthFlare,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_ambient_overlay")
                    )

                    // Accessible ledger bookmark marker when confirmed guildmate level-up history exists
                    if (sceneState.hasLedgerBookmark) {
                        val event = sceneState.latestConfirmedLevelUp
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .semantics {
                                    contentDescription = if (event != null) {
                                        "Guild ledger bookmark for ${event.memberName} ${event.levelChangeLabel}"
                                    } else {
                                        "Guild ledger bookmark"
                                    }
                                    stateDescription = if (reactionState.isCelebratingLevelUp) {
                                        "marking"
                                    } else {
                                        "settled"
                                    }
                                }
                                .testTag("guild_hall_ledger_bookmark")
                        )
                    }

                    // Tactile scene background surface: taps anywhere (including painted dogs) briefly wake EVENT_AWAKE
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "Warm the Guild Hall hearth and wake the scene",
                                onClick = { reactionState.triggerSceneSurface() }
                            )
                            .semantics {
                                contentDescription = "Guild Hall scene surface"
                                stateDescription = reactionState.lastReactionSummary
                            }
                            .testTag("guild_hall_scene_surface")
                    )

                    // Subtle top-bar chrome (Hall state / reaction cue on left; optional Lv 60 tier + compact trophy pill on right)
                    val isEventAwake = reactionState.mood == GuildHallMood.EVENT_AWAKE
                    val statusBadgeCaption = if (isEventAwake) {
                        GUILD_HALL_EVENT_AWAKE_STATUS_CAPTION
                    } else {
                        sceneState.statusCaption
                    }
                    val hasSixtyBadge = sceneState.sixtyTier != GuildSixtyMilestoneTier.NONE
                    val hasTrophyPill = sceneState.achievements.isNotEmpty()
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
                            color = GuildHallUmberDark.copy(alpha = if (isEventAwake) 0.84f else 0.76f),
                            border = BorderStroke(
                                width = 0.75.dp,
                                color = when {
                                    isEventAwake -> GuildHallLanternCore.copy(alpha = 0.78f)
                                    sceneState.isActiveHall -> GuildHallGoldRim.copy(alpha = 0.55f)
                                    else -> Color.White.copy(alpha = 0.16f)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(end = if (hasSixtyBadge || hasTrophyPill) 6.dp else 0.dp)
                                .testTag("guild_hall_status_badge")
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
                                            when {
                                                isEventAwake -> GuildHallLanternCore
                                                sceneState.isActiveHall -> GuildHallGoldRim
                                                else -> Color(0xFF94A3B8)
                                            }
                                        )
                                )
                                Text(
                                    text = statusBadgeCaption,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isEventAwake) GuildHallLanternCore else Color(0xFFF5EBDC),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("guild_hall_status_text")
                                )
                            }
                        }

                        if (hasSixtyBadge || hasTrophyPill) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (hasSixtyBadge) {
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

                                if (hasTrophyPill) {
                                    GuildHallTrophyPill(
                                        unlockedCount = sceneState.unlockedAchievementCount,
                                        totalCount = sceneState.achievements.size,
                                        onClick = { showAchievementsSheet = true }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Oak Guild Title Bar (cleanly below the scene artwork)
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

            // 3. Bounded 3-Anchor Oak Table Strip (tapping triggers gentle in-scene highlight only — no links)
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
                val fact = sceneState.anchors
                    .firstOrNull { it.member.normalizedSlug == reactionState.factMemberSlug }?.familiarFact
                (fact ?: sceneState.familiarLine)?.let { line ->
                    Text(
                        text = line,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (fact != null) Color(0xFFF5EBDC) else Color(0xFFCBBBA4),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(GuildHallWoodFooter)
                            .padding(start = 10.dp, end = 10.dp, top = 1.dp, bottom = 5.dp)
                            // Read out after a tap, but not when it settles back.
                            .semantics { if (fact != null) liveRegion = LiveRegionMode.Polite }
                            .testTag("guild_hall_familiar_line")
                    )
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

    if (showAchievementsSheet && sceneState.achievements.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAchievementsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp
        ) {
            GuildLedgerSheet(
                ledgerSummary = sceneState.ledgerSummary,
                achievements = sceneState.achievements,
                unlockedCount = sceneState.unlockedAchievementCount,
                onDismiss = { showAchievementsSheet = false }
            )
        }
    }
}

@Composable
private fun GuildHallSceneMoodFrame(
    mood: GuildHallMood,
    scenePair: GuildHallScenePair
) {
    val drawableRes = when (mood) {
        GuildHallMood.IDLE -> scenePair.idleRes
        GuildHallMood.EVENT_AWAKE -> scenePair.awakeRes
    }
    Box(modifier = Modifier.fillMaxSize().testTag("guild_hall_frame_$drawableRes")) {
        GuildHallIllustrationImage(drawableRes = drawableRes)
        if (mood == GuildHallMood.EVENT_AWAKE && scenePair.idleRes == scenePair.awakeRes) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(GuildHallGoldRim.copy(alpha = 0.08f))
            )
        }
    }
}

@Composable
private fun GuildHallIllustrationImage(@DrawableRes drawableRes: Int) {
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = Alignment.Center,
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * Purely visual, non-interactive layer for optional painted achievement props (`guild_prop_*`).
 * Only unlocked achievements whose actual PNG/WebP drawable exists in `res/drawable/` reach this
 * composable; missing assets render nothing (no placeholder circles, rings, or icons).
 * Drawn directly above the base painting and beneath [HearthAmbientOverlay] so ambient firelight
 * and drifting motes tie each prop naturally into the room.
 */
@Composable
private fun GuildHallDiegeticPropsLayer(
    props: List<Pair<GuildHallAchievement, Int>>,
    containerWidth: Dp,
    containerHeight: Dp
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("guild_hall_diegetic_props_layer")
    ) {
        props.forEach { (achievement, drawableRes) ->
            val propSize = containerWidth * achievement.propWidthFraction.coerceIn(0.05f, 0.30f)
            val offsetX = (containerWidth * achievement.anchorX.coerceIn(0f, 1f)) - (propSize / 2f)
            val offsetY = (containerHeight * achievement.anchorY.coerceIn(0f, 1f)) - (propSize / 2f)
            Image(
                painter = painterResource(drawableRes),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .offset(x = offsetX, y = offsetY)
                    .size(propSize)
                    .testTag("guild_hall_diegetic_prop_${achievement.id.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun GuildHallTrophyPill(
    unlockedCount: Int,
    totalCount: Int,
    onClick: () -> Unit
) {
    val palette = rememberHearthChroniclePalette()
    val hasUnlocked = unlockedCount > 0
    val pillShape = RoundedCornerShape(ChronicleBadgeCornerRadius)
    HearthChronicleBadgeChip(
        text = "$unlockedCount/$totalCount",
        leadingIcon = Icons.Filled.AutoStories,
        leadingIconTint = if (hasUnlocked) palette.accentText else Color(0xFFB5A38C),
        tint = if (hasUnlocked) palette.accentText else Color(0xFFD8C8B2),
        containerColor = GuildHallUmberDark.copy(alpha = 0.86f),
        borderColor = if (hasUnlocked) {
            palette.pillBorder
        } else {
            Color.White.copy(alpha = 0.18f)
        },
        tabular = true,
        modifier = Modifier
            .clip(pillShape)
            .clickable(
                role = Role.Button,
                onClickLabel = "Open Guild Ledger ($unlockedCount of $totalCount unlocked)",
                onClick = onClick
            )
            .semantics {
                this[HearthChronicleSemantics.triggerStyle] = "chronicle_gold"
                contentDescription = "Guild Ledger: $unlockedCount of $totalCount unlocked"
            }
            .testTag("guild_hall_trophy_pill")
    )
}

/**
 * Scrollable Guild Ledger bottom sheet — Guild's 1:1 counterpart to Campfire's [MaruSketchbookSheet],
 * reusing its warm theme surfaces, section dividers, pill badges, and date formatting.
 */
@Composable
private fun GuildLedgerSheet(
    ledgerSummary: GuildLedgerSummary,
    achievements: List<GuildHallAchievement>,
    unlockedCount: Int,
    onDismiss: () -> Unit
) {
    val unlockedAchievements = remember(achievements) {
        achievements.filter { it.isUnlocked }
    }
    val lockedAchievements = remember(achievements) {
        achievements.filterNot { it.isUnlocked }
    }
    val totalAchievements = achievements.size
    val overallProgress = if (totalAchievements > 0) {
        (unlockedCount.toFloat() / totalAchievements.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                horizontal = ChronicleSheetHorizontalPadding,
                vertical = ChronicleSheetTopPadding
            )
            .testTag("guild_hall_achievements_sheet"),
        verticalArrangement = Arrangement.spacedBy(ChronicleSheetSectionSpacing)
    ) {
        // Shared Chronicle header (sibling to MaruSketchbookSheet)
        HearthChronicleSheetHeader(
            title = "Guild Ledger",
            subtitle = "Shared chronicle & upcoming pages",
            closeContentDescription = "Close guild ledger",
            closeButtonTag = "guild_hall_achievements_sheet_close",
            onDismiss = onDismiss
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(bottom = ChronicleSheetBottomPadding)
                .testTag("guild_ledger_scroll_body"),
            verticalArrangement = Arrangement.spacedBy(ChronicleSheetSectionSpacing)
        ) {
            // 1. Header & Snapshot
            val syncCaption = buildString {
                val syncedAt = ledgerSummary.lastSyncedAtEpochMs
                if (syncedAt != null && syncedAt > 0L) {
                    append("Last synced ${HearthCompanion.formatHearthDate(syncedAt)}")
                    if (ledgerSummary.nowMs > 0L) {
                        append(" · ${formatRelativeAge(syncedAt, ledgerSummary.nowMs)}")
                    }
                } else {
                    append("Not synced yet · Sync your guild to record the first page")
                }
                if (ledgerSummary.maxedProfessionCount > 0) {
                    append(" · ${ledgerSummary.maxedProfessionCount} at 300/300")
                }
            }
            HearthChronicleSnapshotCard(
                title = ledgerSummary.guildName ?: "Followed Guild",
                badgeText = "$unlockedCount / $totalAchievements unlocked",
                progressFraction = overallProgress,
                subtitle = ledgerSummary.realmMetaLine,
                footerCaption = syncCaption,
                modifier = Modifier.testTag("guild_ledger_snapshot_card")
            )

            // 2. Unlocked Milestones (Chronicle)
            HearthChronicleSectionHeader(
                title = "Chronicle · Unlocked Milestones",
                subtitle = "Shared guild keepsakes earned together in the hall",
                trailingPillText = "${unlockedAchievements.size} / $totalAchievements",
                modifier = Modifier.testTag("guild_ledger_chronicle_section")
            )

            if (unlockedAchievements.isEmpty()) {
                HearthChronicleEmptyCard(
                    title = "Blank chronicle pages waiting for your guild",
                    body = "Sync your followed guild roster to ink the first milestone in the ledger."
                )
            } else {
                unlockedAchievements.forEach { achievement ->
                    GuildLedgerMilestoneCard(
                        achievement = achievement,
                        nowMs = ledgerSummary.nowMs
                    )
                }
            }

            // 3. Upcoming Goals (Next Pages)
            if (lockedAchievements.isNotEmpty()) {
                HearthChronicleSectionHeader(
                    title = "Next Pages · Upcoming Goals",
                    subtitle = "Live guild progress toward upcoming hall milestones",
                    trailingCount = "${lockedAchievements.size} remaining",
                    modifier = Modifier.testTag("guild_ledger_next_pages_section")
                )

                lockedAchievements.forEach { achievement ->
                    GuildLedgerMilestoneCard(
                        achievement = achievement,
                        nowMs = ledgerSummary.nowMs
                    )
                }
            }

            // 4. Recent Ledger Entries
            HearthChronicleSectionHeader(
                title = "Recent Ledger Entries",
                subtitle = "Recent 7-day activity, current masteries, and latest sync",
                trailingPillText = "${ledgerSummary.recentEntries.size} logged",
                modifier = Modifier.testTag("guild_ledger_entries_section")
            )

            if (ledgerSummary.recentEntries.isEmpty()) {
                HearthChronicleEmptyCard(
                    title = "No ledger entries recorded yet",
                    body = "Sync your guild roster regularly to log level-ups, joins, and craft milestones."
                )
            } else {
                ledgerSummary.recentEntries.forEach { entry ->
                    GuildLedgerEntryRow(
                        entry = entry,
                        nowMs = ledgerSummary.nowMs
                    )
                }
            }

            // 5. Permanent Guild History
            var visibleHistoryLimit by rememberSaveable(ledgerSummary.guildName) { mutableIntStateOf(20) }
            HearthChronicleSectionHeader(
                title = "Permanent Guild History",
                subtitle = "Verified milestones kept permanently beyond recent activity",
                trailingPillText = "${ledgerSummary.totalPermanentHistoryCount} recorded",
                modifier = Modifier.testTag("guild_ledger_history_section")
            )
            ledgerSummary.story?.let { story ->
                Text(
                    text = "${story.line} ${story.dates}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("guild_ledger_story")
                )
            }

            if (ledgerSummary.permanentHistoryEntries.isEmpty()) {
                HearthChronicleEmptyCard(
                    title = "Permanent history begins on first sync",
                    body = "Verified level milestones, profession mastery, and complete roster changes stay recorded here."
                )
            } else {
                val visibleHistory = remember(ledgerSummary.permanentHistoryEntries, visibleHistoryLimit) {
                    ledgerSummary.permanentHistoryEntries.take(visibleHistoryLimit)
                }
                visibleHistory.forEach { entry ->
                    GuildChronicleHistoryRow(entry = entry)
                }
                val remaining = ledgerSummary.permanentHistoryEntries.size - visibleHistory.size
                if (remaining > 0) {
                    OutlinedButton(
                        onClick = { visibleHistoryLimit += 30 },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("guild_ledger_history_show_more")
                    ) {
                        Text(text = "Show earlier history ($remaining more)")
                    }
                }
            }
        }
    }
}

@Composable
private fun GuildLedgerMilestoneCard(
    achievement: GuildHallAchievement,
    nowMs: Long
) {
    val palette = rememberHearthChroniclePalette()
    val isUnlocked = achievement.isUnlocked
    val footerMeta = if (isUnlocked) {
        val datePart = achievement.unlockedAtEpochMs?.takeIf { it > 0L }?.let { ts ->
            val date = HearthCompanion.formatHearthDate(ts)
            if (nowMs > 0L) "$date · ${formatRelativeAge(ts, nowMs)}" else date
        }
        if (datePart != null) {
            "${achievement.propName} · $datePart"
        } else {
            "${achievement.propName} · ${achievement.roomSpot}"
        }
    } else {
        "Hall spot · ${achievement.propName} (${achievement.roomSpot})"
    }

    HearthChronicleMilestoneCard(
        title = achievement.title,
        statusLabel = achievement.statusLabel,
        isUnlocked = isUnlocked,
        primaryMeta = achievement.progressLabel,
        progressFraction = if (!isUnlocked) achievement.progressFraction else null,
        progressBarTag = if (!isUnlocked) "guild_ledger_progress_${achievement.id.name.lowercase()}" else null,
        progressDetail = if (!isUnlocked) achievement.progressDetail else null,
        description = achievement.detailText,
        footerMeta = footerMeta,
        leadingContent = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        if (isUnlocked) {
                            palette.iconBadgeContainer
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (isUnlocked) {
                            palette.iconBadgeBorder
                        } else {
                            MaterialTheme.maruColors.cardBorder
                        },
                        shape = RoundedCornerShape(11.dp)
                    )
            ) {
                Icon(
                    imageVector = resolveGuildAchievementIcon(achievement.id),
                    contentDescription = null,
                    tint = if (isUnlocked) {
                        palette.accentText
                    } else {
                        MaterialTheme.maruColors.mutedText
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        modifier = Modifier.testTag("guild_hall_achievement_row_${achievement.id.name.lowercase()}")
    )
}

@Composable
private fun GuildLedgerEntryRow(
    entry: GuildLedgerEntry,
    nowMs: Long
) {
    val palette = rememberHearthChroniclePalette()
    val badgeTint = when (entry.kind) {
        GuildLedgerEntryKind.HIT_MAX_LEVEL,
        GuildLedgerEntryKind.LEVEL_UP,
        GuildLedgerEntryKind.PROFESSION_MASTERY -> palette.accentText
        GuildLedgerEntryKind.JOINED,
        GuildLedgerEntryKind.RANK_CHANGE -> MaterialTheme.maruColors.dealGreen
        GuildLedgerEntryKind.LEFT,
        GuildLedgerEntryKind.ROSTER_COUNT,
        GuildLedgerEntryKind.SYNC -> MaterialTheme.maruColors.mutedText
    }
    val badgeContainer = when (entry.kind) {
        GuildLedgerEntryKind.HIT_MAX_LEVEL,
        GuildLedgerEntryKind.LEVEL_UP,
        GuildLedgerEntryKind.PROFESSION_MASTERY -> palette.pillContainer
        else -> badgeTint.copy(alpha = 0.12f)
    }
    val badgeBorder = when (entry.kind) {
        GuildLedgerEntryKind.HIT_MAX_LEVEL,
        GuildLedgerEntryKind.LEVEL_UP,
        GuildLedgerEntryKind.PROFESSION_MASTERY -> palette.pillBorder
        else -> badgeTint.copy(alpha = 0.34f)
    }

    Surface(
        shape = RoundedCornerShape(ChronicleCardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleEntryCardAlpha),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_ledger_entry_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HearthChronicleBadgeChip(
                    text = entry.badgeLabel,
                    tint = badgeTint,
                    containerColor = badgeContainer,
                    borderColor = badgeBorder
                )
                entry.timestampEpochMs?.takeIf { it > 0L }?.let { ts ->
                    val timeLabel = if (nowMs > 0L) {
                        "${HearthCompanion.formatHearthDate(ts)} · ${formatRelativeAge(ts, nowMs)}"
                    } else {
                        HearthCompanion.formatHearthDate(ts)
                    }
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GuildChronicleHistoryRow(
    entry: GuildChronicleDisplayEntry
) {
    val palette = rememberHearthChroniclePalette()
    val badgeTint = when (entry.kind) {
        GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
        GuildChronicleEventKind.LEVEL_60_ACHIEVED,
        GuildChronicleEventKind.LEVEL_MILESTONE,
        GuildChronicleEventKind.PROFESSION_MASTERY,
        GuildChronicleEventKind.PROFESSION_MILESTONE -> palette.accentText
        GuildChronicleEventKind.MEMBER_JOINED -> MaterialTheme.maruColors.dealGreen
        GuildChronicleEventKind.MEMBER_LEFT,
        GuildChronicleEventKind.LEVEL_PROGRESSION,
        GuildChronicleEventKind.PROFESSION_PROGRESSION,
        GuildChronicleEventKind.GUILD_FIRST_OBSERVED -> MaterialTheme.maruColors.mutedText
    }
    val badgeContainer = when (entry.kind) {
        GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
        GuildChronicleEventKind.LEVEL_60_ACHIEVED,
        GuildChronicleEventKind.LEVEL_MILESTONE,
        GuildChronicleEventKind.PROFESSION_MASTERY,
        GuildChronicleEventKind.PROFESSION_MILESTONE -> palette.pillContainer
        else -> badgeTint.copy(alpha = 0.12f)
    }
    val badgeBorder = when (entry.kind) {
        GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
        GuildChronicleEventKind.LEVEL_60_ACHIEVED,
        GuildChronicleEventKind.LEVEL_MILESTONE,
        GuildChronicleEventKind.PROFESSION_MASTERY,
        GuildChronicleEventKind.PROFESSION_MILESTONE -> palette.pillBorder
        else -> badgeTint.copy(alpha = 0.34f)
    }
    val dateLabel = remember(entry.observedAtEpochMs, entry.earliestObservedAtEpochMs) {
        val latestMs = entry.observedAtEpochMs
        if (latestMs <= 0L) {
            null
        } else {
            val latestDate = HearthCompanion.formatHearthDate(latestMs)
            val earliestMs = entry.earliestObservedAtEpochMs
            if (earliestMs != null && earliestMs > 0L) {
                val earliestDate = HearthCompanion.formatHearthDate(earliestMs)
                if (earliestDate != latestDate) "$earliestDate – $latestDate" else latestDate
            } else {
                latestDate
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(ChronicleCardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleEntryCardAlpha),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_ledger_history_entry_${entry.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HearthChronicleBadgeChip(
                    text = entry.badgeLabel,
                    tint = badgeTint,
                    containerColor = badgeContainer,
                    borderColor = badgeBorder
                )
                dateLabel?.let { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (entry.subtitle.isNotBlank()) {
                Text(
                    text = entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            entry.evidenceCaption?.let { caption ->
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (entry.evidence == GuildChronicleEvidenceKind.DISCOVERED_LATER) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.maruColors.mutedText
                    }
                )
            }
        }
    }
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
                onClickLabel = if (anchor.familiarFact != null) {
                    "Show Maru's note on ${anchor.shortName}"
                } else {
                    "Highlight ${anchor.shortName} in the Guild Hall"
                },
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
