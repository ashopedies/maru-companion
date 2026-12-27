package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import com.example.data.MaruTapReaction
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.domain.ForeverCharacter
import kotlinx.coroutines.delay

/**
 * Interactive props visible in the Quiet Sleep Campfire tavern scene, clear of Maru himself, using normalized
 * coordinates inside the `1280×714` base illustration (`img_maru_campfire_quiet_sleep.webp`). The fire burns in
 * the awake scenes too, at [HearthFire.touch].
 */
enum class HearthSceneProp(
    val id: String,
    val label: String,
    val xFraction: Float,
    val yFraction: Float,
    val touchSize: Dp,
    /** What has to be earned before it is there. */
    val keepsake: HearthKeepsakeKind?
) {
    FIREPLACE("fire", "Tavern hearth fire", 0.415f, 0.330f, 48.dp, null),
    MOUNT_MEDALLION("mount", "Bronze mount medallion", 0.685f, 0.755f, 44.dp, HearthKeepsakeKind.LEVEL_40_BRIDLE),
    ALCHEMY_VIAL("alchemy", "Alchemist's crystal vial", 0.80f, 0.67f, 46.dp, HearthKeepsakeKind.PROF_ALCHEMY_300),
    LEVEL60_CREST("level60", "Guildmaster's wax seal", 0.79f, 0.855f, 44.dp, HearthKeepsakeKind.LEVEL_60_CREST)
}

data class HearthPropMemoryNote(
    val prop: HearthSceneProp,
    val title: String,
    val body: String
)

/**
 * Builds a warm, understated sketchbook memory note from keepsake unlock records
 * and active character state when the user taps an illustrated prop in the hearth scene.
 */
fun resolveHearthPropMemoryNote(
    prop: HearthSceneProp,
    hero: ForeverCharacter?,
    keepsakes: List<HearthKeepsakeRecord>
): HearthPropMemoryNote {
    val byKind = keepsakes.associateBy { it.kind }
    return when (prop) {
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
 * Transparent accessibility/touch overlay hotspots aligned to what is painted in the scene [fire] belongs to. A tap
 * anywhere on Maru has to reach Maru, so they stay off him and off the middle of the painting, where most taps land.
 *
 * Keepsakes only lie on the table of the sleeping scene; pass no [unlockedKinds] for the others.
 */
@Composable
internal fun CampfireHearthPropTouchLayer(
    unlockedKinds: Set<HearthKeepsakeKind>,
    onTapProp: (HearthSceneProp) -> Unit,
    modifier: Modifier = Modifier,
    fire: HearthFire = HearthFire.Sleeping,
    horizontalBias: Float = 0f,
    verticalBias: Float = 0f
) {
    val activeProps = remember(unlockedKinds) {
        HearthSceneProp.entries.filter { it.keepsake == null || it.keepsake in unlockedKinds }
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        if (maxWidth <= 0.dp || maxHeight <= 0.dp) return@BoxWithConstraints
        val frame = HearthArtFrame.crop(
            Size(maxWidth.value, maxHeight.value), fire.aspectRatio, horizontalBias, verticalBias
        )
        activeProps.forEach { prop ->
            val center = if (prop == HearthSceneProp.FIREPLACE) {
                frame.at(fire.touch.x, fire.touch.y)
            } else {
                frame.at(prop.xFraction, prop.yFraction)
            }
            val centerX = center.x.dp
            val centerY = center.y.dp
            // On wide windows the painting is cropped, and what is cropped away can't be tapped.
            if (centerX !in 0.dp..maxWidth || centerY !in 0.dp..maxHeight) return@forEach
            val x = (centerX - prop.touchSize / 2f).coerceIn(0.dp, maxWidth - prop.touchSize)
            val y = (centerY - prop.touchSize / 2f).coerceIn(0.dp, maxHeight - prop.touchSize)
            val interactionSource = remember(prop) { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(prop.touchSize)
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
 * A light that comes up quickly and dies away slowly each time [nonce] goes up, from 0 to 1 and back. It starts
 * from where it is, so tapping fast neither flashes nor queues. Read it while drawing.
 */
@Composable
internal fun rememberBriefGlow(owner: Any, nonce: Int, reducedMotion: Boolean, riseMs: Int, fallMs: Int): State<Float> {
    val glow = remember { Animatable(0f) }
    // Scrolling back to the fire is not a new reason to flare up.
    val seen = remember(owner) { intArrayOf(nonce) }
    LaunchedEffect(owner, nonce, reducedMotion) {
        val isNew = nonce > seen[0]
        seen[0] = nonce
        if (reducedMotion) {
            glow.snapTo(0f)
            return@LaunchedEffect
        }
        if (isNew) glow.animateTo(1f, tween(riseMs, easing = LinearOutSlowInEasing))
        glow.animateTo(0f, tween(fallMs, easing = FastOutSlowInEasing))
    }
    return glow.asState()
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
    internal var quietPeekElapsedMs = 0L
    var isBlinking by mutableStateOf(initialBlinking)
    /** A blink of his own accord. Unlike [isBlinking] it answers nothing and never holds up a tap. */
    var isIdleBlinking by mutableStateOf(false)
        internal set
    /** One eye open of his own accord. Unlike [isQuietPeeking] it answers nothing and isn't announced. */
    var isIdlePeeking by mutableStateOf(false)
        internal set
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
    /** Goes up when the fire itself is poked. */
    var stokeNonce by mutableIntStateOf(0)
        private set
    var inspectedProp by mutableStateOf<HearthSceneProp?>(null)
        private set
    /** Goes up when a keepsake is picked out for a closer look. */
    var inspectNonce by mutableIntStateOf(0)
        private set
    /** Times he has been bothered in his sleep lately. */
    private var bothers = 0
    internal var botherNonce by mutableIntStateOf(0)
        private set
    /** Changes with everything the player does here, so he does nothing of his own accord straight after. */
    internal val touches: Int get() = quietPeekNonce + petNonce + stokeNonce + inspectNonce
    var isSyncingActive by mutableStateOf(initialBusySyncing)
    var isSyncBurstActive by mutableStateOf(false)
    var syncBurstNonce by mutableIntStateOf(0)
    var syncBurstProgress by mutableFloatStateOf(0f)
    var previousObservedSyncMs by mutableStateOf(initialObservedSyncMs)
    private var wasBusySyncing: Boolean = initialBusySyncing
    var selectedPropMemoryNote by mutableStateOf<HearthPropMemoryNote?>(null)

    private fun triggerMaruSyncPerk(isQuietSleepMode: Boolean, reducedMotion: Boolean) {
        if (reducedMotion) return
        if (isQuietSleepMode) {
            glance(GLANCE_MS)
        } else {
            isAwakeTapReacting = true
            awakeTapProgress = 0f
            awakeTapNonce += 1
        }
    }

    /** One eye open at something that isn't a tap on him. */
    private fun glance(durationMs: Long) {
        showQuietTapSleepyZs = false
        isQuietPeeking = true
        quietPeekDurationMs = durationMs
        quietPeekProgress = 0f
        quietPeekElapsedMs = 0L
        quietPeekNonce += 1
    }

    /** Petting him or poking his fire doesn't wake him, but doing it over and over earns a long look. */
    private fun bother() {
        bothers++
        botherNonce++
        if (bothers < BOTHERS_BEFORE_A_LOOK || isQuietPeeking) return
        bothers = 0
        glance(UNIMPRESSED_MS)
    }

    internal fun forgetBothers() {
        bothers = 0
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
            if (isQuietSleepMode) bother()
        }
    }

    fun onTapMaru(isQuietSleepMode: Boolean, reducedMotion: Boolean, hasBlinkDrawable: Boolean) {
        if (isQuietSleepMode) {
            if (reducedMotion) {
                isQuietPeeking = !isQuietPeeking
                showQuietTapSleepyZs = isQuietPeeking
                quietPeekProgress = if (isQuietPeeking) 0.45f else 0f
            } else if (canAnswerTap(isQuietSleepMode = true, reducedMotion = false)) {
                isQuietPeeking = true
                showQuietTapSleepyZs = true
                quietPeekProgress = 0f
                quietPeekElapsedMs = 0L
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

    /** Shuts the eye he opened, without any animation of its own. */
    fun closePeek() {
        isQuietPeeking = false
        showQuietTapSleepyZs = false
        quietPeekProgress = 0f
    }

    /** False while he is still busy with the last tap. */
    fun canAnswerTap(isQuietSleepMode: Boolean, reducedMotion: Boolean): Boolean = when {
        reducedMotion -> true
        isQuietSleepMode -> !isQuietPeeking || !showQuietTapSleepyZs || quietPeekElapsedMs >= READY_AGAIN_MS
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
        resolvedNote: HearthPropMemoryNote,
        isQuietSleepMode: Boolean = false,
        reducedMotion: Boolean = false
    ) {
        val isClosing = selectedPropMemoryNote?.prop == prop
        selectedPropMemoryNote = if (isClosing) null else resolvedNote
        if (prop == HearthSceneProp.FIREPLACE) {
            hearthFlareNonce += 1
            stokeNonce += 1
            if (isQuietSleepMode && !reducedMotion) bother()
        } else if (!isClosing) {
            inspectedProp = prop
            inspectNonce += 1
        }
    }

    internal companion object {
        /** A glance at something that wasn't meant for him, such as a sync. */
        const val GLANCE_MS = 900L
        /** Long enough to see that one eye is open. */
        const val LOOK_UP_MS = 1_600L
        /** He saw. He would like you to know that he saw. */
        const val SIDE_EYE_MS = 1_900L
        const val SLEEPY_MS = 1_500L
        /** From here on another tap is answered, even while he is still looking. */
        const val READY_AGAIN_MS = 900L
        const val BOTHERS_BEFORE_A_LOOK = 3
        /** Leave him be for this long and he has forgotten about it. */
        const val BOTHER_MEMORY_MS = 10_000L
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
    LaunchedEffect(state, state.botherNonce) {
        delay(HearthHeroReactionState.BOTHER_MEMORY_MS)
        state.forgetBothers()
    }
    LaunchedEffect(state.quietPeekNonce, reducedMotion) {
        if (reducedMotion || !state.isQuietPeeking || state.quietPeekNonce <= 0) return@LaunchedEffect
        val durationNs = state.quietPeekDurationMs * 1_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            state.quietPeekElapsedMs = elapsedNs / 1_000_000L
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
    return state
}

