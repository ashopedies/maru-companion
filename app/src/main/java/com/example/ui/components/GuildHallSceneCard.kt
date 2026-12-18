package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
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
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallAnchorMember
import com.example.data.GuildHallAnchorSlot
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildSixtyMilestoneTier
import com.example.domain.WowClass
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val GUILD_SCENE_CROSSFADE_MS = 300
private const val PLAQUE_HIGHLIGHT_HOLD_MS = 380L
private const val LEVEL_UP_WARMTH_HOLD_MS = 620L
private const val GUILD_ROOM_ASPECT_RATIO = 1280f / 714f
private const val GUILD_WAR_TABLE_ASPECT_RATIO = 720f / 401f
private const val GUILD_HEARTH_RESTING_ASPECT_RATIO = 295f / 210f

/**
 * Test-only semantics key carrying the Guild Hall scene's raw diagnostics.
 * Published on the [Surface] node instead of [androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
 * so the pipe-delimited debug string never leaks into a screen reader's spoken state.
 */
internal object GuildHallSemantics {
    val diagnostics = SemanticsPropertyKey<String>("guildHallDiagnostics")
}

/**
 * Resolves the verified complete Guild Hall illustration for empty/unfollowed states:
 * - [GuildHallActivityState.ACTIVE] -> [R.drawable.img_maru_guild_hall_active]
 * - [GuildHallActivityState.QUIET] -> [R.drawable.img_maru_guild_hall_quiet]
 */
@DrawableRes
internal fun resolveGuildHallSceneDrawableRes(sceneState: GuildHallSceneState): Int =
    when (sceneState.activityState) {
        GuildHallActivityState.ACTIVE -> R.drawable.img_maru_guild_hall_active
        GuildHallActivityState.QUIET -> R.drawable.img_maru_guild_hall_quiet
    }

/**
 * Resolves the clean dog-free tavern room backdrop for multi-Shiba Guild Hall rendering:
 * - [GuildHallActivityState.ACTIVE] -> [R.drawable.img_maru_guild_hall_room_active]
 * - [GuildHallActivityState.QUIET] -> [R.drawable.img_maru_guild_hall_room_quiet]
 */
@DrawableRes
internal fun resolveGuildHallRoomBackdropDrawableRes(sceneState: GuildHallSceneState): Int =
    when (sceneState.activityState) {
        GuildHallActivityState.ACTIVE -> R.drawable.img_maru_guild_hall_room_active
        GuildHallActivityState.QUIET -> R.drawable.img_maru_guild_hall_room_quiet
    }

/**
 * Resolves the waking, class-geared Shiba sprite for an active/awake Guild Hall anchor member.
 * Always uses waking class-geared `guild_crew_*` artwork rather than sleeping poses.
 */
@DrawableRes
internal fun resolveGuildCrewShibaDrawableRes(wowClass: WowClass?): Int = when (wowClass) {
    WowClass.WARRIOR -> R.drawable.guild_crew_warrior
    WowClass.PALADIN -> R.drawable.guild_crew_paladin
    WowClass.HUNTER -> R.drawable.guild_crew_hunter
    WowClass.ROGUE -> R.drawable.guild_crew_rogue
    WowClass.PRIEST -> R.drawable.guild_crew_priest
    WowClass.SHAMAN -> R.drawable.guild_crew_shaman
    WowClass.MAGE -> R.drawable.guild_crew_mage
    WowClass.WARLOCK -> R.drawable.guild_crew_warlock
    WowClass.DRUID -> R.drawable.guild_crew_druid
    null -> R.drawable.guild_crew_warrior
}

internal fun resolveGuildCrewAspectRatio(wowClass: WowClass?): Float = when (wowClass) {
    WowClass.WARRIOR -> 219f / 280f
    WowClass.PALADIN -> 231f / 280f
    WowClass.HUNTER -> 238f / 280f
    WowClass.ROGUE -> 211f / 280f
    WowClass.PRIEST -> 246f / 280f
    WowClass.SHAMAN -> 239f / 280f
    WowClass.MAGE -> 247f / 280f
    WowClass.WARLOCK -> 268f / 280f
    WowClass.DRUID -> 271f / 280f
    null -> 219f / 280f
}

internal data class GuildCrewScenePlacement(
    val xCenterFraction: Float,
    val bottomYFraction: Float,
    val heightFraction: Float,
    val flipHorizontally: Boolean = false
)

internal fun resolveGuildCrewPlacement(slot: GuildHallAnchorSlot): GuildCrewScenePlacement = when (slot) {
    GuildHallAnchorSlot.MAP_TABLE -> GuildCrewScenePlacement(
        xCenterFraction = 0.615f,
        bottomYFraction = 0.745f,
        heightFraction = 0.405f,
        flipHorizontally = false
    )
    GuildHallAnchorSlot.CRAFT_BENCH -> GuildCrewScenePlacement(
        xCenterFraction = 0.210f,
        bottomYFraction = 0.915f,
        heightFraction = 0.450f,
        flipHorizontally = false
    )
    GuildHallAnchorSlot.LANTERN_SIDE -> GuildCrewScenePlacement(
        xCenterFraction = 0.865f,
        bottomYFraction = 0.895f,
        heightFraction = 0.430f,
        flipHorizontally = true
    )
}

/**
 * Resolves a subtle multiplicative warm/dim room lighting tint so guildmate Shiba sprites
 * settle naturally into the firelit tavern rather than reading as untinted bright cutouts.
 * Shibas closer to the brass lantern/hearth stay slightly warmer; the dimmer left edge is
 * gently shaded, and Quiet Hall lowers ambient brightness slightly across all slots.
 */
internal fun resolveGuildCrewLightingTint(
    slot: GuildHallAnchorSlot,
    isActiveHall: Boolean
): Color = when (slot) {
    GuildHallAnchorSlot.LANTERN_SIDE -> if (isActiveHall) Color(0xFFFAEBD8) else Color(0xFFE5D2BB)
    GuildHallAnchorSlot.MAP_TABLE -> if (isActiveHall) Color(0xFFEDD9C2) else Color(0xFFD7C0A7)
    GuildHallAnchorSlot.CRAFT_BENCH -> if (isActiveHall) Color(0xFFE0C8AE) else Color(0xFFC8B096)
}

/**
 * Lightweight, grounded in-scene reaction controller for the Guild Hall scene.
 * Tapping the scene surface or an anchor plaque softly brightens the ambient hearth/lantern glow
 * and highlights the tapped plaque briefly without moving, distorting, or swapping any dog limbs.
 * Repeated taps cancel and replace any in-flight pulse rather than queuing.
 */
@Stable
internal class GuildHallSceneReactionState(
    private val scope: CoroutineScope,
    private val reducedMotionProvider: () -> Boolean,
) {
    private val warmthFlareAnim = Animatable(0f)

    private var highlightJob: Job? = null
    private var warmthJob: Job? = null
    private var levelUpJob: Job? = null

    private var highlightToken = 0
    private var levelUpToken = 0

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
        lastReactionSummary = "guild hall settles quietly in the warm firelight"
        triggerWarmthPulse(peak = 0.85f)
    }

    /**
     * Records a one-time confirmed guildmate level-up acknowledgement with a brief warm hearth glow.
     * Under reduced motion, settles immediately with zero animation.
     */
    fun triggerLevelUpWarmth() {
        if (reducedMotionProvider()) {
            isCelebratingLevelUp = false
            levelUpJob?.cancel()
            scope.launch {
                warmthFlareAnim.snapTo(0f)
            }
            return
        }

        levelUpCelebrationCount += 1
        levelUpJob?.cancel()
        val token = ++levelUpToken
        levelUpJob = scope.launch {
            isCelebratingLevelUp = true
            warmthFlareAnim.animateTo(
                targetValue = 0.90f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
            )
            delay(LEVEL_UP_WARMTH_HOLD_MS.milliseconds)
            warmthFlareAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
            if (token == levelUpToken) {
                isCelebratingLevelUp = false
            }
        }
    }

    private fun triggerSlotHighlight(slotIndex: Int) {
        highlightJob?.cancel()
        val token = ++highlightToken
        highlightJob = scope.launch {
            highlightedSlotIndex = slotIndex
            delay(PLAQUE_HIGHLIGHT_HOLD_MS.milliseconds)
            if (token == highlightToken) {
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
                warmthFlareAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 540, easing = FastOutSlowInEasing)
                )
            }
        }
    }
}

@Composable
internal fun rememberGuildHallReactionState(reducedMotion: Boolean): GuildHallSceneReactionState {
    val scope = rememberCoroutineScope()
    val reducedMotionRef = remember { mutableStateOf(reducedMotion) }
    reducedMotionRef.value = reducedMotion
    return remember(scope) {
        GuildHallSceneReactionState(scope = scope) { reducedMotionRef.value }
    }
}

/**
 * Cohesive, grounded Guild Hall scene featuring Maru's guild pack in their tavern hall:
 * - When guild anchors are present, layers the clean dog-free room backdrop
 *   ([R.drawable.img_maru_guild_hall_room_active] / [R.drawable.img_maru_guild_hall_room_quiet]),
 *   up to 3 waking class-geared guildmate Shibas (`R.drawable.guild_crew_*`) seated around the
 *   oak war table, hearthside floorboards, and brass lantern, the oak war table overlay
 *   ([R.drawable.guild_hall_war_table]), and at most 1 quiet resting hearth rug Shiba
 *   ([R.drawable.guild_hearth_shiba_resting]) for larger guilds.
 * - When no guild roster is loaded yet, falls back to the complete single-Shiba tavern illustration.
 * - Keeps paws/furniture anchored with calm, reliable idle breathing and tap settle (no limb
 *   offsets or walking paths), strictly respecting [reducedMotion] alongside [HearthAmbientOverlay].
 */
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

    val hasCrewAnchors = sceneState.anchors.isNotEmpty()
    val backdropDrawableRes = if (hasCrewAnchors) {
        resolveGuildHallRoomBackdropDrawableRes(sceneState)
    } else {
        resolveGuildHallSceneDrawableRes(sceneState)
    }

    val idleBreathCycle = if (isAmbientRunning && hasCrewAnchors && !LocalInspectionMode.current) {
        val transition = rememberInfiniteTransition(label = "guild_crew_breath")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3_600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "guild_crew_breath_phase"
        )
        value
    } else {
        0f
    }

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
                this[GuildHallSemantics.diagnostics] = buildString {
                    append("reactions:${reactionState.reactionCount}")
                    append("|target:${reactionState.lastReactionTarget}")
                    append("|reducedMotion:$effectiveReducedMotion")
                    append("|ambientActive:$isAmbientRunning")
                    append("|bookmark:${sceneState.hasLedgerBookmark}")
                    append("|levelUpCelebrations:${reactionState.levelUpCelebrationCount}")
                }
                contentDescription = buildString {
                    append(if (sceneState.isActiveHall) "Active Guild Hall" else "Quiet Guild Hall")
                    if (hasCrewAnchors) {
                        append(" tavern scene with ${sceneState.totalShibaCount} guildmate Shibas around the oak war table. ")
                    } else {
                        append(" tavern scene with Maru at the oak war table. ")
                    }
                    if (sceneState.maxLevelCount > 0) {
                        append("${sceneState.sixtyTier.label} tier with ${sceneState.maxLevelCount} level 60 members. ")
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
            // 1. Cohesive ~16:9 Guild Hall Scene with layered waking class-geared Shibas + HearthAmbientOverlay
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val resolvedArtworkHeight = artworkHeight ?: if (embedded) {
                    minOf(202.dp, (maxWidth / 1.72f).coerceAtLeast(174.dp))
                } else {
                    minOf(208.dp, (maxWidth / 1.70f).coerceAtLeast(178.dp))
                }
                val containerRatio = if (resolvedArtworkHeight > 0.dp) {
                    maxWidth / resolvedArtworkHeight
                } else {
                    GUILD_ROOM_ASPECT_RATIO
                }
                val artWidth: Dp
                val artHeight: Dp
                if (containerRatio >= GUILD_ROOM_ASPECT_RATIO) {
                    artWidth = maxWidth
                    artHeight = maxWidth / GUILD_ROOM_ASPECT_RATIO
                } else {
                    artHeight = resolvedArtworkHeight
                    artWidth = resolvedArtworkHeight * GUILD_ROOM_ASPECT_RATIO
                }
                val originX = (maxWidth - artWidth) / 2f
                val originY = (resolvedArtworkHeight - artHeight) / 2f

                val visibleAnchors = sceneState.anchors.take(GuildHallSceneResolver.MAX_ANCHORS)
                val mapTableAnchor = visibleAnchors.firstOrNull { it.slot == GuildHallAnchorSlot.MAP_TABLE }
                val foregroundAnchors = visibleAnchors.filter { it.slot != GuildHallAnchorSlot.MAP_TABLE }
                val hearthBackgroundShiba = sceneState.backgroundShibas.firstOrNull()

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

                    // State-driven Guild Hall illustration + grounded class-geared Shiba crew
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_scene_artwork")
                    ) {
                        if (effectiveReducedMotion) {
                            GuildHallIllustrationImage(drawableRes = backdropDrawableRes)
                        } else {
                            Crossfade(
                                targetState = backdropDrawableRes,
                                animationSpec = tween(durationMillis = GUILD_SCENE_CROSSFADE_MS),
                                label = "guild_hall_scene_crossfade"
                            ) { resId ->
                                GuildHallIllustrationImage(drawableRes = resId)
                            }
                        }

                        if (hasCrewAnchors) {
                            // Optional 4th quiet resting Shiba on the braided hearth rug (capped at 1)
                            if (hearthBackgroundShiba != null) {
                                GuildHearthRestingShibaLayer(
                                    artWidth = artWidth,
                                    artHeight = artHeight,
                                    originX = originX,
                                    originY = originY,
                                    isActiveHall = sceneState.isActiveHall,
                                    breathFactor = if (isAmbientRunning) (1f - idleBreathCycle) else 0f,
                                    reducedMotion = effectiveReducedMotion
                                )
                            }

                            // Slot 0 (War Map Table): seated behind the oak war table so paws tuck behind table edge
                            if (mapTableAnchor != null) {
                                val slotBreath = if (isAmbientRunning) idleBreathCycle else 0f
                                GuildCrewShibaLayer(
                                    anchor = mapTableAnchor,
                                    artWidth = artWidth,
                                    artHeight = artHeight,
                                    originX = originX,
                                    originY = originY,
                                    drawFloorShadow = false,
                                    isActiveHall = sceneState.isActiveHall,
                                    highlighted = reactionState.isSlotHighlighted(mapTableAnchor.slot.slotIndex),
                                    isSyncing = isSyncingGuild,
                                    isLevelUpAccent = reactionState.isCelebratingLevelUp || mapTableAnchor.syncLevelDelta > 0,
                                    breathFactor = slotBreath,
                                    reducedMotion = effectiveReducedMotion
                                )
                            }

                            // Oak war table (war map, compass, scrolls, Guild Ledger, and brass lantern)
                            val tableWidth = artWidth * 0.505f
                            val tableHeight = tableWidth / GUILD_WAR_TABLE_ASPECT_RATIO
                            val tableLeft = originX + artWidth * 0.585f - tableWidth / 2f
                            val tableTop = originY + artHeight * 1.095f - tableHeight
                            Image(
                                painter = painterResource(R.drawable.guild_hall_war_table),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .offset(x = tableLeft, y = tableTop)
                                    .size(width = tableWidth, height = tableHeight)
                                    .testTag("guild_hall_war_table")
                            )

                            // Foreground Slots 1 (hearthside left) & 2 (lantern side right)
                            foregroundAnchors.forEach { anchor ->
                                val slotBreath = if (isAmbientRunning) {
                                    if (anchor.slot == GuildHallAnchorSlot.CRAFT_BENCH) {
                                        1f - idleBreathCycle
                                    } else {
                                        (0.5f + 0.5f * idleBreathCycle)
                                    }
                                } else {
                                    0f
                                }
                                GuildCrewShibaLayer(
                                    anchor = anchor,
                                    artWidth = artWidth,
                                    artHeight = artHeight,
                                    originX = originX,
                                    originY = originY,
                                    drawFloorShadow = true,
                                    isActiveHall = sceneState.isActiveHall,
                                    highlighted = reactionState.isSlotHighlighted(anchor.slot.slotIndex),
                                    isSyncing = isSyncingGuild,
                                    isLevelUpAccent = reactionState.isCelebratingLevelUp || anchor.syncLevelDelta > 0,
                                    breathFactor = slotBreath,
                                    reducedMotion = effectiveReducedMotion
                                )
                            }
                        }
                    }

                    // Pulsing warm fireplace & table lantern glows + slow drifting dust motes/embers (static glow only when paused/reduced)
                    HearthAmbientOverlay(
                        style = HearthAmbientStyle.GUILD,
                        reducedMotion = effectiveReducedMotion,
                        isActive = isAmbientRunning,
                        isRoomActive = sceneState.isActiveHall,
                        glowCenterXFraction = 0.42f,
                        glowCenterYFraction = 0.43f,
                        lanternCenterXFraction = if (hasCrewAnchors) 0.76f else 0.84f,
                        lanternCenterYFraction = if (hasCrewAnchors) 0.71f else 0.64f,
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
                        ) {
                            if (hasCrewAnchors) {
                                val bookmarkLeft = originX + artWidth * 0.72f
                                val bookmarkTop = originY + artHeight * 0.80f
                                Box(
                                    modifier = Modifier
                                        .offset(x = bookmarkLeft, y = bookmarkTop)
                                        .size(width = 6.dp, height = 11.dp)
                                        .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                                        .background(
                                            if (reactionState.isCelebratingLevelUp) GuildHallLanternCore
                                            else GuildHallGoldRim.copy(alpha = 0.90f)
                                        )
                                        .border(0.5.dp, Color(0xFF4A250C), RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                                )
                            }
                        }
                    }

                    // Tactile scene surface: calm in-scene warmth only (never opens links or character sheets)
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

                    // Direct in-scene tap targets on each waking guildmate Shiba (clear of scene center 0.50, 0.50)
                    if (hasCrewAnchors) {
                        visibleAnchors.forEach { anchor ->
                            val placement = resolveGuildCrewPlacement(anchor.slot)
                            val spriteHeight = artHeight * placement.heightFraction
                            val spriteWidth = spriteHeight * resolveGuildCrewAspectRatio(anchor.wowClass)
                            val hitWidth = (spriteWidth * 0.78f).coerceAtLeast(36.dp)
                            val hitHeight = (spriteHeight * 0.82f).coerceAtLeast(42.dp)
                            val hitLeft = originX + artWidth * placement.xCenterFraction - hitWidth / 2f
                            val hitTop = originY + artHeight * placement.bottomYFraction - spriteHeight + 4.dp
                            val className = anchor.wowClass?.displayName ?: "Adventurer"
                            Box(
                                modifier = Modifier
                                    .offset(x = hitLeft, y = hitTop)
                                    .size(width = hitWidth, height = hitHeight)
                                    .clickable(
                                        interactionSource = remember(anchor.slot) { MutableInteractionSource() },
                                        indication = null,
                                        role = Role.Button,
                                        onClickLabel = "Highlight ${anchor.shortName} in the Guild Hall",
                                        onClick = { reactionState.triggerAnchor(anchor) }
                                    )
                                    .semantics {
                                        contentDescription = "${anchor.shortName}, $className ${anchor.levelBadge} (${anchor.propName})"
                                        stateDescription = if (reactionState.isSlotHighlighted(anchor.slot.slotIndex)) {
                                            "highlighted"
                                        } else {
                                            "steady"
                                        }
                                    }
                                    .testTag("guild_hall_scene_member_${anchor.slot.slotIndex}")
                            )
                        }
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
private fun GuildCrewShibaLayer(
    anchor: GuildHallAnchorMember,
    artWidth: Dp,
    artHeight: Dp,
    originX: Dp,
    originY: Dp,
    drawFloorShadow: Boolean,
    isActiveHall: Boolean,
    highlighted: Boolean,
    isSyncing: Boolean,
    isLevelUpAccent: Boolean,
    breathFactor: Float,
    reducedMotion: Boolean
) {
    val placement = resolveGuildCrewPlacement(anchor.slot)
    val spriteHeight = artHeight * placement.heightFraction
    val spriteWidth = spriteHeight * resolveGuildCrewAspectRatio(anchor.wowClass)
    val left = originX + artWidth * placement.xCenterFraction - spriteWidth / 2f
    val top = originY + artHeight * placement.bottomYFraction - spriteHeight
    val classColor = anchor.wowClass?.color ?: GuildHallGoldRim
    val isEndgame = anchor.propTier == GuildAnchorPropTier.ENDGAME_60

    val highlightBoost by animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "guild_crew_highlight_${anchor.slot.slotIndex}"
    )

    val subtleBreathScale = if (reducedMotion) 1f else 1f + 0.014f * breathFactor
    val highlightScale = if (reducedMotion) 1f else 1f + 0.032f * highlightBoost
    val finalScale = subtleBreathScale * highlightScale
    val facingSign = if (placement.flipHorizontally) -1f else 1f

    val baseTint = resolveGuildCrewLightingTint(anchor.slot, isActiveHall = isActiveHall)
    val effectiveTint = lerp(baseTint, Color(0xFFFFF6E8), highlightBoost * 0.75f)

    val baseAuraAlpha = when {
        highlighted -> 0.38f
        isLevelUpAccent || isSyncing -> 0.25f
        isEndgame -> 0.14f
        else -> 0.09f
    }

    Box(
        modifier = Modifier
            .offset(x = left, y = top)
            .size(width = spriteWidth, height = spriteHeight)
    ) {
        // Grounded soft elliptical contact shadow + subtle class-colored warm accent aura
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (drawFloorShadow) {
                val shadowShiftX = if (placement.flipHorizontally) w * 0.025f else -w * 0.025f
                drawSoftEllipticalContactShadow(
                    center = Offset(w * 0.50f + shadowShiftX, h * 0.945f),
                    radiusX = w * 0.47f,
                    verticalSquash = 0.25f,
                    outerAlpha = 0.52f,
                    coreAlpha = 0.72f
                )
            } else {
                // Soft depth shadow along the lower seated edge behind the oak war table
                drawSoftEllipticalContactShadow(
                    center = Offset(w * 0.50f, h * 0.92f),
                    radiusX = w * 0.42f,
                    verticalSquash = 0.24f,
                    outerAlpha = 0.34f,
                    coreAlpha = 0.44f
                )
            }
            val auraCenter = Offset(w * 0.50f, h * 0.52f)
            val auraRadius = maxOf(w, h) * (0.50f + 0.08f * highlightBoost)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        classColor.copy(alpha = baseAuraAlpha),
                        classColor.copy(alpha = baseAuraAlpha * 0.32f),
                        Color.Transparent
                    ),
                    center = auraCenter,
                    radius = auraRadius
                ),
                radius = auraRadius,
                center = auraCenter,
                blendMode = BlendMode.Screen
            )
        }

        Image(
            painter = painterResource(resolveGuildCrewShibaDrawableRes(anchor.wowClass)),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(effectiveTint, BlendMode.Modulate),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = facingSign * finalScale
                    scaleY = finalScale
                    transformOrigin = TransformOrigin(0.5f, 1.0f)
                }
        )
    }
}

@Composable
private fun GuildHearthRestingShibaLayer(
    artWidth: Dp,
    artHeight: Dp,
    originX: Dp,
    originY: Dp,
    isActiveHall: Boolean,
    breathFactor: Float,
    reducedMotion: Boolean
) {
    val spriteHeight = artHeight * 0.190f
    val spriteWidth = spriteHeight * GUILD_HEARTH_RESTING_ASPECT_RATIO
    val left = originX + artWidth * 0.455f - spriteWidth / 2f
    val top = originY + artHeight * 0.625f - spriteHeight
    val breathScale = if (reducedMotion) 1f else 1f + 0.011f * breathFactor
    val rugLightTint = if (isActiveHall) Color(0xFFF0D7BA) else Color(0xFFD9BFA1)

    Box(
        modifier = Modifier
            .offset(x = left, y = top)
            .size(width = spriteWidth, height = spriteHeight)
            .testTag("guild_hall_scene_hearth_shiba")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawSoftEllipticalContactShadow(
                center = Offset(size.width * 0.50f, size.height * 0.89f),
                radiusX = size.width * 0.47f,
                verticalSquash = 0.26f,
                outerAlpha = 0.46f,
                coreAlpha = 0.62f
            )
        }
        Image(
            painter = painterResource(R.drawable.guild_hearth_shiba_resting),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(rugLightTint, BlendMode.Modulate),
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.96f)
                .graphicsLayer {
                    scaleX = breathScale
                    scaleY = breathScale
                    transformOrigin = TransformOrigin(0.5f, 1.0f)
                }
        )
    }
}

private fun DrawScope.drawSoftEllipticalContactShadow(
    center: Offset,
    radiusX: Float,
    verticalSquash: Float,
    outerAlpha: Float,
    coreAlpha: Float
) {
    if (radiusX <= 0f) return
    withTransform({
        scale(scaleX = 1f, scaleY = verticalSquash, pivot = center)
    }) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF0A0503).copy(alpha = outerAlpha),
                    Color(0xFF140A05).copy(alpha = outerAlpha * 0.42f),
                    Color.Transparent
                ),
                center = center,
                radius = radiusX
            ),
            radius = radiusX,
            center = center
        )
        val coreRadius = radiusX * 0.64f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF070301).copy(alpha = coreAlpha),
                    Color(0xFF0D0704).copy(alpha = coreAlpha * 0.38f),
                    Color.Transparent
                ),
                center = center,
                radius = coreRadius
            ),
            radius = coreRadius,
            center = center
        )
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
