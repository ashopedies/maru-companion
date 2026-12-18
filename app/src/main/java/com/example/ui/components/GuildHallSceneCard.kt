package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.rounded.Backpack
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallAchievement
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallMood
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildSixtyMilestoneTier
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val GUILD_SCENE_CROSSFADE_MS = 300
private const val EVENT_AWAKE_HOLD_MS = 2_000L
private const val PLAQUE_HIGHLIGHT_HOLD_MS = 380L
private const val LEVEL_UP_WARMTH_HOLD_MS = 620L

/**
 * Explicit Guild Hall drawable keys isolated from Campfire artwork (Tank, Healer, DPS + 1 sleeping
 * dog naturally painted into the Guild Hall). Dropping `guild_hall_idle.webp` (or `.png`) and
 * `guild_hall_event_awake.webp` (or `.png`) into `app/src/main/res/drawable/` activates both frames
 * automatically while `keep.xml` protects `@drawable/guild_*`.
 */
internal const val GUILD_HALL_IDLE_DRAWABLE_NAME = "guild_hall_idle"
internal const val GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME = "guild_hall_event_awake"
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
 * Resolves the unified Guild Hall illustration for the active [mood] and [sceneState].
 * 1. Checks the dedicated Guild Hall drawable keys (`guild_hall_idle` / `guild_hall_event_awake`)
 *    via [resolveDrawableByName], fully isolated from Campfire drawables.
 * 2. If only `guild_hall_idle` is present, `EVENT_AWAKE` falls back to `guild_hall_idle` so the
 *    room framing stays locked (using only a subtle warm glow shift + status pill cue).
 * 3. Until those paintings are added to `res/drawable/`, locks BOTH `IDLE` and `EVENT_AWAKE` to
 *    the hall's current compile-time fallback (`img_maru_guild_hall_quiet` or
 *    `img_maru_guild_hall_active`) so tapping never swaps between two differently-framed legacy
 *    single-Shiba renders.
 */
@DrawableRes
internal fun resolveGuildHallSceneDrawableRes(
    sceneState: GuildHallSceneState,
    mood: GuildHallMood = GuildHallMood.IDLE,
    resolveDrawableByName: (String) -> Int = { 0 }
): Int {
    val idleRes = resolveDrawableByName(GUILD_HALL_IDLE_DRAWABLE_NAME)
    val eventAwakeRes = resolveDrawableByName(GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME)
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

private fun resolveGuildAchievementIcon(id: GuildHallAchievementId): ImageVector = when (id) {
    GuildHallAchievementId.FIRST_LEDGER_SYNC -> Icons.AutoMirrored.Rounded.MenuBook
    GuildHallAchievementId.FOUNDING_PACK -> Icons.Filled.Bookmark
    GuildHallAchievementId.MASTER_CRAFTER -> Icons.Filled.Science
    GuildHallAchievementId.FIRST_MILESTONE -> Icons.Rounded.Whatshot
    GuildHallAchievementId.DUNGEON_CREW -> Icons.AutoMirrored.Rounded.Assignment
    GuildHallAchievementId.LEVEL_60_TRAILBLAZER -> Icons.Rounded.Shield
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
    onMarkLevelUpSeen: (String) -> Unit = {},
    bottomOverlayContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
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
    val isSyncingGuild = sceneState.activityReason == GuildHallActivityReason.SYNCING

    var showAchievementsSheet by rememberSaveable { mutableStateOf(false) }

    // Acknowledge fresh confirmed guildmate level-up once per Guild Hall visit (no replay on re-entry).
    var celebratedInVisitKey by rememberSaveable { mutableStateOf<String?>(null) }
    val pendingSeenKey = sceneState.levelUpSeenKey
    LaunchedEffect(pendingSeenKey, sceneState.hasPendingLevelUpCelebration, effectiveReducedMotion) {
        if (sceneState.hasPendingLevelUpCelebration &&
            pendingSeenKey != null &&
            pendingSeenKey != celebratedInVisitKey
        ) {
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

    val resolveByName: (String) -> Int = remember(context) {
        { drawableName ->
            context.resources.getIdentifier(drawableName, "drawable", context.packageName)
        }
    }
    val idleDrawableRes = remember(context, sceneState.activityState) {
        resolveGuildHallSceneDrawableRes(
            sceneState = sceneState,
            mood = GuildHallMood.IDLE,
            resolveDrawableByName = resolveByName
        )
    }
    val eventAwakeDrawableRes = remember(context, sceneState.activityState) {
        resolveGuildHallSceneDrawableRes(
            sceneState = sceneState,
            mood = GuildHallMood.EVENT_AWAKE,
            resolveDrawableByName = resolveByName
        )
    }
    val hasDistinctEventAwakeFrame = idleDrawableRes != eventAwakeDrawableRes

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
                    append(" unified tavern scene with guildmates and sleeping hearth dog. ")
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
                val resolvedArtworkHeight = artworkHeight ?: if (embedded) {
                    minOf(202.dp, (maxWidth / 1.72f).coerceAtLeast(174.dp))
                } else {
                    minOf(208.dp, (maxWidth / 1.70f).coerceAtLeast(178.dp))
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
                                idleDrawableRes = idleDrawableRes,
                                eventAwakeDrawableRes = eventAwakeDrawableRes,
                                showFallbackWarmWash = !hasDistinctEventAwakeFrame
                            )
                        } else {
                            Crossfade(
                                targetState = reactionState.mood,
                                animationSpec = tween(durationMillis = GUILD_SCENE_CROSSFADE_MS),
                                label = "guild_hall_scene_crossfade"
                            ) { targetMood ->
                                GuildHallSceneMoodFrame(
                                    mood = targetMood,
                                    idleDrawableRes = idleDrawableRes,
                                    eventAwakeDrawableRes = eventAwakeDrawableRes,
                                    showFallbackWarmWash = !hasDistinctEventAwakeFrame
                                )
                            }
                        }
                    }

                    // Pulsing fireplace & tabletop lantern glow + slow-drifting warm dust motes on top of artwork
                    HearthAmbientOverlay(
                        style = HearthAmbientStyle.GUILD,
                        reducedMotion = effectiveReducedMotion,
                        isActive = isAmbientRunning,
                        isRoomActive = sceneState.isActiveHall || reactionState.mood == GuildHallMood.EVENT_AWAKE,
                        glowCenterXFraction = 0.42f,
                        glowCenterYFraction = 0.43f,
                        lanternCenterXFraction = 0.92f,
                        lanternCenterYFraction = 0.63f,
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
            containerColor = Color(0xFF1F1712),
            contentColor = Color(0xFFF5EBDC)
        ) {
            GuildHallAchievementsBreakdownSheet(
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
    @DrawableRes idleDrawableRes: Int,
    @DrawableRes eventAwakeDrawableRes: Int,
    showFallbackWarmWash: Boolean
) {
    val drawableRes = when (mood) {
        GuildHallMood.IDLE -> idleDrawableRes
        GuildHallMood.EVENT_AWAKE -> eventAwakeDrawableRes
    }
    Box(modifier = Modifier.fillMaxSize()) {
        GuildHallIllustrationImage(drawableRes = drawableRes)
        if (mood == GuildHallMood.EVENT_AWAKE && showFallbackWarmWash) {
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

@Composable
private fun GuildHallTrophyPill(
    unlockedCount: Int,
    totalCount: Int,
    onClick: () -> Unit
) {
    val hasUnlocked = unlockedCount > 0
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = GuildHallUmberDark.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 0.75.dp,
            color = if (hasUnlocked) {
                GuildHallGoldRim.copy(alpha = 0.58f)
            } else {
                Color.White.copy(alpha = 0.18f)
            }
        ),
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = "Open guild hall achievements ($unlockedCount of $totalCount unlocked)",
                onClick = onClick
            )
            .semantics {
                contentDescription = "Guild achievements: $unlockedCount of $totalCount unlocked"
            }
            .testTag("guild_hall_trophy_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.EmojiEvents,
                contentDescription = null,
                tint = if (hasUnlocked) GuildHallLanternCore else Color(0xFFB5A38C),
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = "$unlockedCount/$totalCount",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = maruTabularFontFamily()
                ),
                color = if (hasUnlocked) GuildHallLanternCore else Color(0xFFD8C8B2),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun GuildHallAchievementsBreakdownSheet(
    achievements: List<GuildHallAchievement>,
    unlockedCount: Int,
    onDismiss: () -> Unit
) {
    val orderedAchievements = remember(achievements) {
        achievements.filter { it.isUnlocked } + achievements.filterNot { it.isUnlocked }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 22.dp)
            .testTag("guild_hall_achievements_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0xFF2F2217))
                    .border(1.dp, GuildHallGoldRim.copy(alpha = 0.60f), RoundedCornerShape(11.dp))
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = GuildHallLanternCore,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Guild Hall Achievements",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFF5EBDC),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "$unlockedCount of ${achievements.size} unlocked",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = maruTabularFontFamily()
                    ),
                    color = Color(0xFFCBBBA4)
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("guild_hall_achievements_sheet_close")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close guild achievements",
                    tint = Color(0xFFCBBBA4)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            orderedAchievements.forEach { achievement ->
                GuildHallAchievementRow(achievement = achievement)
            }
            Spacer(modifier = Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GuildHallAchievementRow(
    achievement: GuildHallAchievement
) {
    val accentColor = if (achievement.isUnlocked) GuildHallGoldRim else Color(0xFF8C7C6B)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (achievement.isUnlocked) Color(0xFF291F17) else Color(0xFF221A14),
        border = BorderStroke(
            width = 0.85.dp,
            color = accentColor.copy(alpha = if (achievement.isUnlocked) 0.45f else 0.24f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_hall_achievement_row_${achievement.id.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (achievement.isUnlocked) Color(0xFF36271A) else Color(0xFF282019))
                        .border(0.9.dp, accentColor.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = resolveGuildAchievementIcon(achievement.id),
                        contentDescription = null,
                        tint = if (achievement.isUnlocked) GuildHallLanternCore else Color(0xFFB5A38C),
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = achievement.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (achievement.isUnlocked) Color(0xFFF5EBDC) else Color(0xFFD8C8B2),
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${achievement.propName} · ${achievement.roomSpot}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFB5A38C)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = if (achievement.isUnlocked) {
                        GuildHallGoldRim.copy(alpha = 0.16f)
                    } else {
                        Color.White.copy(alpha = 0.06f)
                    },
                    border = BorderStroke(0.75.dp, accentColor.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (achievement.isUnlocked) Icons.Filled.CheckCircle else Icons.Filled.Lock,
                            contentDescription = null,
                            tint = if (achievement.isUnlocked) GuildHallLanternCore else Color(0xFFB5A38C),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = achievement.statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (achievement.isUnlocked) GuildHallLanternCore else Color(0xFFD8C8B2),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                achievement.progressLabel?.takeIf { it.isNotBlank() }?.let { progress ->
                    Surface(
                        shape = RoundedCornerShape(7.dp),
                        color = Color(0xFF1D1611),
                        border = BorderStroke(0.75.dp, Color(0xFF3E3025))
                    ) {
                        Text(
                            text = progress,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = maruTabularFontFamily()
                            ),
                            color = Color(0xFFE6D7C2),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Text(
                text = achievement.detailText,
                style = MaterialTheme.typography.bodySmall,
                color = if (achievement.isUnlocked) Color(0xFFE9DCC8) else Color(0xFFCBBBA4)
            )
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
                onClickLabel = "Highlight ${anchor.shortName} in the Guild Hall",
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
