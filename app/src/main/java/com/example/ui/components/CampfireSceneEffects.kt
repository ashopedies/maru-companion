package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.MaruTapReaction
import com.example.R
import com.example.data.CampfireMemory
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.domain.ForeverCharacter
import com.example.domain.formatRelativeAge
import kotlin.math.PI
import kotlin.math.sin

/**
 * Interactive props painted inside the Quiet Sleep Campfire tavern scene, using normalized
 * coordinates inside the `1280×714` base illustration (`img_maru_campfire_quiet_sleep.webp`).
 */
enum class HearthSceneProp(
    val id: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val hitRadiusDp: Dp
) {
    FIREPLACE("fire", "Tavern hearth fire", 0.42f, 0.42f, 52.dp),
    MUG("mug", "Steaming tavern mug", 0.495f, 0.755f, 44.dp),
    MOUNT_MEDALLION("mount", "Bronze mount medallion", 0.685f, 0.755f, 44.dp),
    ALCHEMY_VIAL("alchemy", "Alchemist's crystal vial", 0.80f, 0.67f, 46.dp),
    LEVEL60_CREST("level60", "Guildmaster's wax seal", 0.79f, 0.855f, 44.dp)
}

data class HearthPropMemoryNote(
    val prop: HearthSceneProp,
    val title: String,
    val body: String
)

/**
 * Builds a warm, understated sketchbook memory note from `CampfireMemory`, keepsake unlock records,
 * and active character state when the user taps an illustrated prop in the hearth scene.
 */
fun resolveHearthPropMemoryNote(
    prop: HearthSceneProp,
    hero: ForeverCharacter?,
    campfireMemory: CampfireMemory?,
    keepsakes: List<HearthKeepsakeRecord>,
    nowMs: Long
): HearthPropMemoryNote {
    val latestChange = campfireMemory?.mentionWorthyGearChanges()?.firstOrNull()
    val byKind = keepsakes.associateBy { it.kind }
    return when (prop) {
        HearthSceneProp.MUG -> {
            val gearLine = when {
                latestChange != null -> {
                    val prev = latestChange.outgoing
                    val age = formatRelativeAge(campfireMemory.observed, nowMs)
                    if (prev != null) {
                        "Last ink entry: ${prev.name} → ${latestChange.incoming.name} ($age)."
                    } else {
                        "Last ink entry: Equipped ${latestChange.incoming.name} ($age)."
                    }
                }
                campfireMemory != null ->
                    "Hearth log steady for ${hero?.name ?: campfireMemory.latest.name} (${formatRelativeAge(campfireMemory.observed, nowMs)})."
                hero != null ->
                    "A warm mug set beside ${hero.name}'s resting place."
                else ->
                    "A warm spiced cider resting by the hearth embers."
            }
            HearthPropMemoryNote(
                prop = prop,
                title = "Warm Hearth Mug",
                body = gearLine
            )
        }
        HearthSceneProp.ALCHEMY_VIAL -> {
            val ks = byKind[HearthKeepsakeKind.PROF_ALCHEMY_300]
            HearthPropMemoryNote(
                prop = prop,
                title = ks?.title ?: HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle,
                body = ks?.story?.takeIf { it.isNotBlank() }
                    ?: HearthKeepsakeKind.PROF_ALCHEMY_300.flavorText
            )
        }
        HearthSceneProp.MOUNT_MEDALLION -> {
            val ks = byKind[HearthKeepsakeKind.LEVEL_40_BRIDLE]
            HearthPropMemoryNote(
                prop = prop,
                title = ks?.title ?: HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                body = ks?.story?.takeIf { it.isNotBlank() }
                    ?: HearthKeepsakeKind.LEVEL_40_BRIDLE.flavorText
            )
        }
        HearthSceneProp.LEVEL60_CREST -> {
            val ks = byKind[HearthKeepsakeKind.LEVEL_60_CREST]
            HearthPropMemoryNote(
                prop = prop,
                title = ks?.title ?: HearthKeepsakeKind.LEVEL_60_CREST.defaultTitle,
                body = ks?.story?.takeIf { it.isNotBlank() }
                    ?: HearthKeepsakeKind.LEVEL_60_CREST.flavorText
            )
        }
        HearthSceneProp.FIREPLACE -> {
            HearthPropMemoryNote(
                prop = prop,
                title = "Tavern Hearth",
                body = if (hero != null) {
                    "Crackling cedar logs keeping ${hero.name}'s corner warm."
                } else {
                    "Warm cedar embers drifting up the stone chimney."
                }
            )
        }
    }
}

/**
 * Pure atmospheric Canvas particles & light accents bound directly to existing painted hearth props:
 * - Subtle rising steam wisps from the hearth mug (intensifying briefly on tap)
 * - Faint emerald shimmer around the Alchemy 300 vial when unlocked
 * - Soft golden gleam when the mount medallion or Lv 60 seal is tapped
 * - Gentle ambient late-night `z Z` wisps when sleeping late at night
 * - Post-sync warm aura halo when Maru perks up after a sync
 */
@Composable
fun CampfireAtmosphericPropEffects(
    isQuietSleepMode: Boolean,
    unlockedKinds: Set<HearthKeepsakeKind>,
    ambientPhase: Float,
    mood: CampfireMaruMood,
    reducedMotion: Boolean,
    activePropReaction: HearthSceneProp?,
    propReactionProgress: Float,
    postSyncGlowStrength: Float,
    modifier: Modifier = Modifier
) {
    val activeReaction = propReactionProgress.coerceIn(0f, 1f)
    val reactionEnvelope = if (reducedMotion) {
        if (activePropReaction != null) 0.7f else 0f
    } else {
        sin(activeReaction * PI).toFloat().coerceIn(0f, 1f)
    }

    if (isQuietSleepMode) {
        Image(
            painter = painterResource(R.drawable.overlay_keepsake_mug),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.95f)
                .testTag("campfire_quiet_mug_prop")
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Match ContentScale.Crop + Alignment.Center frame of 1280x714 Quiet Sleep canvas
        val containerRatio = w / h
        val artW: Float
        val artH: Float
        if (containerRatio >= HEARTH_QUIET_ARTWORK_ASPECT_RATIO) {
            artW = w
            artH = w / HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        } else {
            artH = h
            artW = h * HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        }
        val originX = (w - artW) / 2f
        val originY = (h - artH) / 2f
        fun artOffset(xFraction: Float, yFraction: Float): Offset = Offset(
            x = originX + artW * xFraction,
            y = originY + artH * yFraction
        )

        if (isQuietSleepMode) {
            // 1. Delicate rising translucent steam wisps above the hearth mug
            val mugTop = artOffset(HearthSceneProp.MUG.xFraction - 0.008f, HearthSceneProp.MUG.yFraction - 0.048f)
            val steamBoost = if (activePropReaction == HearthSceneProp.MUG) reactionEnvelope else 0f
            val baseSteamAlpha = if (reducedMotion) 0.14f else 0.18f
            val wispCount = if (steamBoost > 0.05f) 3 else 2
            for (i in 0 until wispCount) {
                val drift = if (reducedMotion) 0.42f + i * 0.16f else (ambientPhase + i * 0.43f) % 1f
                val alpha = (if (reducedMotion) 0.14f else sin(drift * PI).toFloat().coerceIn(0f, 1f)) *
                    (baseSteamAlpha + 0.16f * steamBoost)
                if (alpha > 0.01f) {
                    val rise = artH * (0.075f + 0.03f * steamBoost) * drift
                    val sway = artW * 0.009f * sin((drift * 2f + i * 0.6f) * PI).toFloat()
                    val startX = mugTop.x + (i - 0.5f) * (artW * 0.009f)
                    val steamPath = Path().apply {
                        moveTo(startX, mugTop.y - rise * 0.15f)
                        quadraticTo(
                            startX + sway,
                            mugTop.y - rise * 0.55f,
                            startX - sway * 0.7f,
                            mugTop.y - rise
                        )
                    }
                    drawPath(
                        path = steamPath,
                        color = Color(0xFFFFEBD0).copy(alpha = alpha),
                        style = Stroke(
                            width = (artW * 0.0024f).coerceAtLeast(1.8f),
                            cap = StrokeCap.Round
                        )
                    )
                }
            }

            // 2. Faint emerald shimmer around unlocked Alchemy 300 crystal vial
            if (HearthKeepsakeKind.PROF_ALCHEMY_300 in unlockedKinds) {
                val vialCenter = artOffset(HearthSceneProp.ALCHEMY_VIAL.xFraction, HearthSceneProp.ALCHEMY_VIAL.yFraction)
                val emeraldBoost = if (activePropReaction == HearthSceneProp.ALCHEMY_VIAL) reactionEnvelope else 0f
                val emeraldPulse = if (reducedMotion) 0.5f else (0.5f + 0.5f * sin(ambientPhase * 2.0 * PI).toFloat())
                val emeraldAlpha = (0.09f + 0.06f * emeraldPulse + 0.16f * emeraldBoost).coerceIn(0f, 0.34f)
                val vialRadius = artH * (0.075f + 0.035f * emeraldBoost)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AlchemyEmerald.copy(alpha = emeraldAlpha),
                            AlchemyEmerald.copy(alpha = emeraldAlpha * 0.35f),
                            Color.Transparent
                        ),
                        center = vialCenter,
                        radius = vialRadius
                    ),
                    radius = vialRadius,
                    center = vialCenter,
                    blendMode = BlendMode.Screen
                )
            }

            // 3. Soft golden gleam on tapped unlocked keepsake medallion / crest
            if (activePropReaction == HearthSceneProp.MOUNT_MEDALLION &&
                HearthKeepsakeKind.LEVEL_40_BRIDLE in unlockedKinds &&
                reactionEnvelope > 0.02f
            ) {
                val mountCenter = artOffset(HearthSceneProp.MOUNT_MEDALLION.xFraction, HearthSceneProp.MOUNT_MEDALLION.yFraction)
                val r = artH * (0.07f + 0.03f * reactionEnvelope)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(WarmHearthGold.copy(alpha = 0.24f * reactionEnvelope), Color.Transparent),
                        center = mountCenter,
                        radius = r
                    ),
                    radius = r,
                    center = mountCenter,
                    blendMode = BlendMode.Screen
                )
            }
            if (activePropReaction == HearthSceneProp.LEVEL60_CREST &&
                HearthKeepsakeKind.LEVEL_60_CREST in unlockedKinds &&
                reactionEnvelope > 0.02f
            ) {
                val crestCenter = artOffset(HearthSceneProp.LEVEL60_CREST.xFraction, HearthSceneProp.LEVEL60_CREST.yFraction)
                val r = artH * (0.07f + 0.03f * reactionEnvelope)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(WarmHearthAmber.copy(alpha = 0.26f * reactionEnvelope), Color.Transparent),
                        center = crestCenter,
                        radius = r
                    ),
                    radius = r,
                    center = crestCenter,
                    blendMode = BlendMode.Screen
                )
            }
        }

        // 4. Post-sync perk aura around Maru right after a sync completes
        if (postSyncGlowStrength > 0.02f) {
            val auraCenter = Offset(w * 0.50f, h * 0.48f)
            val auraRadius = maxOf(w, h) * 0.28f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        WarmHearthGold.copy(alpha = 0.16f * postSyncGlowStrength),
                        WarmHearthAmber.copy(alpha = 0.07f * postSyncGlowStrength),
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
    }
}

/**
 * Transparent accessibility/touch overlay hotspots aligned to the illustrated props in
 * `img_maru_campfire_quiet_sleep.webp`, deliberately clear of Maru's center `(0.50, 0.50)`.
 */
@Composable
fun CampfireHearthPropTouchLayer(
    unlockedKinds: Set<HearthKeepsakeKind>,
    onTapProp: (HearthSceneProp) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeProps = remember(unlockedKinds) {
        buildList {
            add(HearthSceneProp.FIREPLACE)
            add(HearthSceneProp.MUG)
            if (HearthKeepsakeKind.LEVEL_40_BRIDLE in unlockedKinds) add(HearthSceneProp.MOUNT_MEDALLION)
            if (HearthKeepsakeKind.PROF_ALCHEMY_300 in unlockedKinds) add(HearthSceneProp.ALCHEMY_VIAL)
            if (HearthKeepsakeKind.LEVEL_60_CREST in unlockedKinds) add(HearthSceneProp.LEVEL60_CREST)
        }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        val artWidth: Dp
        val artHeight: Dp
        if (containerRatio >= HEARTH_QUIET_ARTWORK_ASPECT_RATIO) {
            artWidth = maxWidth
            artHeight = maxWidth / HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        } else {
            artHeight = maxHeight
            artWidth = maxHeight * HEARTH_QUIET_ARTWORK_ASPECT_RATIO
        }
        val originX = (maxWidth - artWidth) / 2f
        val originY = (maxHeight - artHeight) / 2f

        activeProps.forEach { prop ->
            val x = originX + artWidth * prop.xFraction - prop.hitRadiusDp / 2f
            val y = originY + artHeight * prop.yFraction - prop.hitRadiusDp / 2f
            val interactionSource = remember(prop) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(prop.hitRadiusDp)
                    .semantics {
                        contentDescription = prop.label
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClickLabel = "Inspect ${prop.label}",
                        onClick = { onTapProp(prop) }
                    )
                    .testTag("campfire_prop_hotspot_${prop.id}")
            )
        }
    }
}

/**
 * Brief fire-flare envelope when tapping the fireplace or completing a `MaruBridge` sync.
 */
@Composable
fun rememberHearthFlareStrength(
    flareTriggerNonce: Int,
    reducedMotion: Boolean
): Float {
    val flareAnim = remember(reducedMotion) { Animatable(0f) }
    LaunchedEffect(flareTriggerNonce, reducedMotion) {
        if (flareTriggerNonce <= 0 || reducedMotion) {
            flareAnim.snapTo(0f)
        } else {
            flareAnim.snapTo(1f)
            flareAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 1400)
            )
        }
    }
    return flareAnim.value
}

@Stable
class HearthHeroReactionState(
    initialQuietPeek: Boolean,
    initialQuietPeekProgress: Float,
    initialBlinking: Boolean,
    initialReducedMotionPoseActive: Boolean,
    initialObservedSyncMs: Long?,
    initialBusySyncing: Boolean = false
) {
    var isQuietPeeking by mutableStateOf(initialQuietPeek)
    var showQuietTapSleepyZs by mutableStateOf(initialQuietPeek)
    var quietPeekNonce by mutableIntStateOf(0)
    var quietPeekProgress by mutableFloatStateOf(initialQuietPeekProgress)
    internal var quietPeekDurationMs = LOOK_UP_MS
    var isBlinking by mutableStateOf(initialBlinking)
    var reducedMotionPoseActive by mutableStateOf(initialReducedMotionPoseActive)
    var fallbackAckActive by mutableStateOf(false)
    var blinkNonce by mutableIntStateOf(0)
    var isAwakeTapReacting by mutableStateOf(false)
    var awakeTapNonce by mutableIntStateOf(0)
    var awakeTapProgress by mutableFloatStateOf(0f)
    var isLongPressPetting by mutableStateOf(false)
    var petNonce by mutableIntStateOf(0)
    var petEffectProgress by mutableFloatStateOf(0f)
    var hearthFlareNonce by mutableIntStateOf(0)
    var isSyncingActive by mutableStateOf(initialBusySyncing)
    var isSyncBurstActive by mutableStateOf(false)
    var syncBurstNonce by mutableIntStateOf(0)
    var syncBurstProgress by mutableFloatStateOf(0f)
    var previousObservedSyncMs by mutableStateOf(initialObservedSyncMs)
    private var wasBusySyncing: Boolean = initialBusySyncing
    var activePropReaction by mutableStateOf<HearthSceneProp?>(null)
    var propReactionNonce by mutableIntStateOf(0)
    var propReactionProgress by mutableFloatStateOf(0f)
    var selectedPropMemoryNote by mutableStateOf<HearthPropMemoryNote?>(null)

    private fun triggerMaruSyncPerk(isQuietSleepMode: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) return
        if (isQuietSleepMode) {
            showQuietTapSleepyZs = false
            isQuietPeeking = true
            quietPeekDurationMs = LOOK_UP_MS
            quietPeekProgress = 0f
            quietPeekNonce += 1
        } else {
            isAwakeTapReacting = true
            awakeTapProgress = 0f
            awakeTapNonce += 1
        }
    }

    fun triggerSyncCelebration(isQuietSleepMode: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) return
        hearthFlareNonce += 1
        isSyncBurstActive = true
        syncBurstProgress = 0f
        syncBurstNonce += 1
        triggerMaruSyncPerk(isQuietSleepMode = isQuietSleepMode, reducedMotion = false)
    }

    fun onSyncRequested(isQuietSleepMode: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) return
        hearthFlareNonce += 1
        isSyncBurstActive = true
        syncBurstProgress = 0f
        syncBurstNonce += 1
        triggerMaruSyncPerk(isQuietSleepMode = isQuietSleepMode, reducedMotion = false)
    }

    fun onBusySyncingChanged(
        busySyncing: Boolean,
        isQuietSleepMode: Boolean,
        reducedMotion: Boolean
    ) {
        isSyncingActive = busySyncing
        if (!wasBusySyncing && busySyncing) {
            if (!reducedMotion) {
                hearthFlareNonce += 1
                if (!isSyncBurstActive) {
                    isSyncBurstActive = true
                    syncBurstProgress = 0f
                    syncBurstNonce += 1
                }
            }
        } else if (wasBusySyncing && !busySyncing) {
            triggerSyncCelebration(isQuietSleepMode = isQuietSleepMode, reducedMotion = reducedMotion)
        }
        wasBusySyncing = busySyncing
    }

    fun triggerSyncFlareIfNewer(
        latestSyncTimestampMs: Long?,
        isQuietSleepMode: Boolean,
        reducedMotion: Boolean
    ) {
        val prev = previousObservedSyncMs
        val isFirstObservedSync = prev == null && latestSyncTimestampMs != null
        val isNewerSync = latestSyncTimestampMs != null && prev != null && latestSyncTimestampMs > prev
        if (isFirstObservedSync || isNewerSync) {
            triggerSyncCelebration(isQuietSleepMode = isQuietSleepMode, reducedMotion = reducedMotion)
        }
        previousObservedSyncMs = latestSyncTimestampMs
    }

    fun onLongPressMaru(isQuietSleepMode: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) {
            if (isQuietSleepMode) {
                isQuietPeeking = !isQuietPeeking
                showQuietTapSleepyZs = isQuietPeeking
                quietPeekProgress = if (isQuietPeeking) 0.45f else 0f
            } else {
                reducedMotionPoseActive = !reducedMotionPoseActive
            }
        } else {
            isLongPressPetting = true
            petEffectProgress = 0f
            petNonce += 1
            hearthFlareNonce += 1
        }
    }

    fun onTapMaru(isQuietSleepMode: Boolean, reducedMotion: Boolean, hasBlinkDrawable: Boolean) {
        if (isQuietSleepMode) {
            if (reducedMotion) {
                isQuietPeeking = !isQuietPeeking
                showQuietTapSleepyZs = isQuietPeeking
                quietPeekProgress = if (isQuietPeeking) 0.45f else 0f
            } else if (!isQuietPeeking || !showQuietTapSleepyZs) {
                isQuietPeeking = true
                showQuietTapSleepyZs = true
                quietPeekProgress = 0f
                quietPeekNonce += 1
            }
        } else {
            if (reducedMotion) {
                reducedMotionPoseActive = !reducedMotionPoseActive
            } else if (!isBlinking && !fallbackAckActive) {
                if (hasBlinkDrawable) {
                    isBlinking = true
                } else {
                    fallbackAckActive = true
                }
                blinkNonce += 1
                isAwakeTapReacting = true
                awakeTapProgress = 0f
                awakeTapNonce += 1
            }
        }
    }

    /** False while he is still busy with the last tap. */
    fun canAnswerTap(isQuietSleepMode: Boolean, reducedMotion: Boolean): Boolean = when {
        reducedMotion -> true
        isQuietSleepMode -> !isQuietPeeking || !showQuietTapSleepyZs
        else -> !isBlinking && !fallbackAckActive
    }

    /**
     * Plays Maru's answer to a tap with the poses he already has. With reduced motion every answer is the
     * same still change of pose, and the words carry the difference.
     */
    fun answerTap(
        reaction: MaruTapReaction,
        isQuietSleepMode: Boolean,
        reducedMotion: Boolean,
        hasBlinkDrawable: Boolean
    ) {
        if (reaction == MaruTapReaction.IGNORE && !reducedMotion) return
        quietPeekDurationMs = when (reaction) {
            MaruTapReaction.SIDE_EYE -> SIDE_EYE_MS
            MaruTapReaction.SLEEPY, MaruTapReaction.SETTLE -> SLEEPY_MS
            else -> LOOK_UP_MS
        }
        onTapMaru(isQuietSleepMode, reducedMotion, hasBlinkDrawable)
        if (reducedMotion) return
        if (reaction != MaruTapReaction.SIDE_EYE) hearthFlareNonce += 1
        if (reaction == MaruTapReaction.GLAD) {
            isLongPressPetting = true
            petEffectProgress = 0f
            petNonce += 1
        }
    }

    fun triggerCompanionAttentive(reducedMotion: Boolean) {
        if (reducedMotion) return
        hearthFlareNonce += 1
    }

    fun onTapSceneProp(
        prop: HearthSceneProp,
        resolvedNote: HearthPropMemoryNote
    ) {
        if (prop == HearthSceneProp.FIREPLACE) {
            hearthFlareNonce += 1
        }
        activePropReaction = prop
        propReactionProgress = 0f
        propReactionNonce += 1
        selectedPropMemoryNote = if (selectedPropMemoryNote?.prop == prop) null else resolvedNote
    }

    private companion object {
        const val LOOK_UP_MS = 900L
        /** Just long enough to be sure he saw. */
        const val SIDE_EYE_MS = 450L
        const val SLEEPY_MS = 1_500L
    }
}

@Composable
fun rememberHearthHeroReactionState(
    heroId: String?,
    reducedMotion: Boolean,
    isQuietSleepMode: Boolean,
    initialBlinkPreview: Boolean,
    latestSyncTimestampMs: Long?,
    busySyncing: Boolean = false
): HearthHeroReactionState {
    val state = remember(heroId, reducedMotion, isQuietSleepMode) {
        HearthHeroReactionState(
            initialQuietPeek = initialBlinkPreview && isQuietSleepMode,
            initialQuietPeekProgress = if (initialBlinkPreview && isQuietSleepMode) 0.45f else 0f,
            initialBlinking = initialBlinkPreview && !reducedMotion && !isQuietSleepMode,
            initialReducedMotionPoseActive = initialBlinkPreview && reducedMotion && !isQuietSleepMode,
            initialObservedSyncMs = latestSyncTimestampMs,
            initialBusySyncing = busySyncing
        )
    }
    LaunchedEffect(busySyncing, isQuietSleepMode, reducedMotion) {
        state.onBusySyncingChanged(
            busySyncing = busySyncing,
            isQuietSleepMode = isQuietSleepMode,
            reducedMotion = reducedMotion
        )
    }
    LaunchedEffect(latestSyncTimestampMs, isQuietSleepMode, reducedMotion) {
        state.triggerSyncFlareIfNewer(
            latestSyncTimestampMs = latestSyncTimestampMs,
            isQuietSleepMode = isQuietSleepMode,
            reducedMotion = reducedMotion
        )
    }
    LaunchedEffect(state.syncBurstNonce, reducedMotion) {
        if (reducedMotion || !state.isSyncBurstActive || state.syncBurstNonce <= 0) {
            state.isSyncBurstActive = false
            state.syncBurstProgress = 0f
            return@LaunchedEffect
        }
        val durationNs = 1_400_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.syncBurstProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        state.isSyncBurstActive = false
        state.syncBurstProgress = 0f
    }
    LaunchedEffect(state.quietPeekNonce, reducedMotion) {
        if (reducedMotion || !state.isQuietPeeking || state.quietPeekNonce <= 0) return@LaunchedEffect
        val durationNs = state.quietPeekDurationMs * 1_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.quietPeekProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        state.isQuietPeeking = false
        state.showQuietTapSleepyZs = false
        state.quietPeekProgress = 0f
    }
    LaunchedEffect(state.blinkNonce, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        if ((!state.isBlinking && !state.fallbackAckActive) || state.blinkNonce <= 0) return@LaunchedEffect
        val durationNs = if (state.isBlinking) 240_000_000L else 260_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            if (nowNs - startNs >= durationNs) break
        }
        state.isBlinking = false
        state.fallbackAckActive = false
    }
    LaunchedEffect(state.awakeTapNonce, reducedMotion) {
        if (reducedMotion || !state.isAwakeTapReacting || state.awakeTapNonce <= 0) return@LaunchedEffect
        val durationNs = 720_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.awakeTapProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        state.isAwakeTapReacting = false
        state.awakeTapProgress = 0f
    }
    LaunchedEffect(state.petNonce, reducedMotion) {
        if (reducedMotion || !state.isLongPressPetting || state.petNonce <= 0) return@LaunchedEffect
        val durationNs = 1_050_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.petEffectProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        state.isLongPressPetting = false
        state.petEffectProgress = 0f
    }
    LaunchedEffect(state.propReactionNonce, reducedMotion) {
        if (reducedMotion || state.activePropReaction == null || state.propReactionNonce <= 0) return@LaunchedEffect
        val durationNs = 950_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.propReactionProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        state.activePropReaction = null
        state.propReactionProgress = 0f
    }
    return state
}
