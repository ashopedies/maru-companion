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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallAnchorMember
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
private const val PLAQUE_HIGHLIGHT_HOLD_MS = 380L
private const val LEVEL_UP_WARMTH_HOLD_MS = 620L

/**
 * Test-only semantics key carrying the Guild Hall scene's raw diagnostics.
 * Published on the [Surface] node instead of [androidx.compose.ui.semantics.SemanticsProperties.StateDescription]
 * so the pipe-delimited debug string never leaks into a screen reader's spoken state.
 */
internal object GuildHallSemantics {
    val diagnostics = SemanticsPropertyKey<String>("guildHallDiagnostics")
}

/**
 * Resolves the verified existing Guild Hall illustration for the current [GuildHallSceneState]:
 * - [GuildHallActivityState.ACTIVE] (syncing, recent level-up, roster milestone, fresh sync) ->
 *   [R.drawable.img_maru_guild_hall_active]
 * - [GuildHallActivityState.QUIET] (quiet, idle, night, offline, empty) ->
 *   [R.drawable.img_maru_guild_hall_quiet]
 */
@DrawableRes
internal fun resolveGuildHallSceneDrawableRes(sceneState: GuildHallSceneState): Int =
    when (sceneState.activityState) {
        GuildHallActivityState.ACTIVE -> R.drawable.img_maru_guild_hall_active
        GuildHallActivityState.QUIET -> R.drawable.img_maru_guild_hall_quiet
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
 * Cohesive, grounded Guild Hall scene using existing complete painterly illustrations:
 * - State-driven [Crossfade] (~300ms, immediate when [reducedMotion] is enabled) between
 *   [R.drawable.img_maru_guild_hall_active] and [R.drawable.img_maru_guild_hall_quiet].
 * - Subtle atmospheric warm glow and slow drifting dust/light motes via [HearthAmbientOverlay]
 *   (static glow only with zero particles when reduced motion is enabled or scrolled off-screen).
 * - Preserves generous ~16:9 framing, top status & Lv 60 milestone badges, oak title bar, and
 *   bounded 3-anchor plaque strip with strictly in-scene tap feedback (never opening character links).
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

    val sceneDrawableRes = resolveGuildHallSceneDrawableRes(sceneState)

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
                    append(" tavern scene with Maru at the oak war table. ")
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
            // 1. Cohesive ~16:9 Guild Hall Scene with Crossfade + subtle HearthAmbientOverlay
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
                    // Activity state semantic marker
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(
                                if (sceneState.isActiveHall) "guild_hall_state_active"
                                else "guild_hall_state_quiet"
                            )
                    )

                    // State-driven Guild Hall illustration (smooth ~300ms Crossfade, instant under reducedMotion)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guild_hall_scene_artwork")
                    ) {
                        if (effectiveReducedMotion) {
                            GuildHallIllustrationImage(drawableRes = sceneDrawableRes)
                        } else {
                            Crossfade(
                                targetState = sceneDrawableRes,
                                animationSpec = tween(durationMillis = GUILD_SCENE_CROSSFADE_MS),
                                label = "guild_hall_scene_crossfade"
                            ) { resId ->
                                GuildHallIllustrationImage(drawableRes = resId)
                            }
                        }
                    }

                    // Subtle warm hearth/lantern glow + slow drifting dust/light motes (static glow only when paused/reduced)
                    HearthAmbientOverlay(
                        style = HearthAmbientStyle.GUILD,
                        reducedMotion = effectiveReducedMotion,
                        isActive = isAmbientRunning,
                        isRoomActive = sceneState.isActiveHall,
                        glowCenterXFraction = 0.42f,
                        glowCenterYFraction = 0.44f,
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
