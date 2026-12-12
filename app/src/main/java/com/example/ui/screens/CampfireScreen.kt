package com.example.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.formatCraftVerdictComparison
import com.example.data.resolveCraftVerdict
import com.example.data.GearChangeEvaluation
import com.example.data.GuildLedger
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeKind
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingSelector
import com.example.data.SketchbookMemoryKind
import com.example.data.SyncSourceOutcome
import com.example.data.filterCampfireGearFinds
import com.example.data.gearScoreFor
import com.example.data.matchingScoreProfile
import com.example.domain.CatalogItem
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowRegion
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.components.HearthMetaPill
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.buildEquippedItemSheetData
import com.example.ui.components.buildImmutableSketchComparisonSheetData
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors
import com.example.ui.theme.wowClassBorderAccent
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

enum class CampfirePromptMode {
    FIND_SOMETHING,
    ACCOMPLISHMENTS
}

internal fun isSystemReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

@Composable
internal fun rememberIsDeviceOffline(context: Context): Boolean {
    if (LocalInspectionMode.current) return false
    fun checkOffline(): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)

    var offline by remember(context) { mutableStateOf(checkOffline()) }
    DisposableEffect(context) {
        val cm = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                offline = false
            }

            override fun onLost(network: Network) {
                offline = checkOffline()
            }
        }
        val registered = if (cm != null) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
                true
            }.getOrDefault(false)
        } else false
        onDispose {
            if (registered && cm != null) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
    return offline
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CampfireScreen(
    uiState: MaruUiState,
    onNavigateTab: (MaruTab) -> Unit,
    onOpenGold: (MakeGoldSegment) -> Unit,
    onPreviewFixInSim: (GearSlot, CatalogItem?) -> Unit,
    onInspectMarketItem: (Int) -> Unit,
    onOpenQuickPriceCheck: () -> Unit,
    modifier: Modifier = Modifier,
    onSync: () -> Unit = {},
    onOpenCraft: (Int, String, Boolean) -> Unit = { _, _, _ -> },
    onScanAhUpgrades: (Boolean) -> Unit = {},
    onAdvanceFind: () -> Unit = {},
    onIgnoreFind: (Int) -> Unit = {},
    onClearIgnoredFinds: () -> Unit = {},
    onFollowGuild: (WowRegion, String, String?) -> Unit = { _, _, _ -> },
    onSyncFollowedGuild: (String) -> Unit = {},
    onInspectGuildmate: (com.example.data.GuildRosterMemberSnapshot, String, WowRegion) -> Unit = { _, _, _ -> },
    onOpenGuild: () -> Unit = { onNavigateTab(MaruTab.GUILD) },
    onMarkGuildEventSeen: (String) -> Unit = {},
    onAcknowledgeArrival: (String) -> Unit = {},
    onPinCampfireGreeting: (CampfirePinnedGreeting) -> Unit = {},
    onRecordMaruGreeting: (CampfirePinnedGreeting, Long) -> Unit = { _, _ -> },
    onLoadItemPriceHistory: (suspend (Int) -> com.example.domain.ItemPriceHistoryRecord?)? = null,
    initialPrompt: CampfirePromptMode? = null,
    reducedMotionOverride: Boolean? = null,
    isOfflineOverride: Boolean? = null,
    initialBlinkPreview: Boolean = false,
    nowMs: Long? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState()
) {
    val context = LocalContext.current
    val activeHero = uiState.activeCharacter
    val memory = uiState.campfireMemory
    val summary = uiState.sessionSummary
    val reducedMotion = reducedMotionOverride ?: remember(context) { isSystemReducedMotion(context) }
    val currentNowMs = nowMs ?: remember(
        activeHero?.id,
        summary?.checked,
        summary?.gearObserved,
        uiState.marketLastSyncedMs,
        uiState.latestNewAhUpgradeMs,
        uiState.followedGuilds,
        uiState.lastAppOpenEpochMs
    ) { System.currentTimeMillis() }

    val gearMemory = remember(summary, memory) {
        when {
            summary?.gear != null && summary.previousGear != null -> CampfireMemory(
                latest = summary.gear,
                previous = summary.previousGear,
                observed = summary.gearObserved.takeIf { it > 0L } ?: summary.checked
            )
            memory != null -> memory
            else -> null
        }
    }
    val hasConfirmedBaseline = gearMemory?.previous != null
    val resolvedChanges = remember(gearMemory, hasConfirmedBaseline) {
        if (hasConfirmedBaseline) gearMemory.resolvedChanges() else emptyList()
    }
    val arrivals = remember(resolvedChanges) {
        resolvedChanges.map { it.incoming }
    }
    val levelGain = remember(gearMemory, hasConfirmedBaseline) {
        if (hasConfirmedBaseline) gearMemory.levelGain else null
    }
    val perItemEvaluations = remember(gearMemory, uiState.simConfig, uiState.activePlayIntent, uiState.savedArmoryProfile, resolvedChanges) {
        if (resolvedChanges.isNotEmpty() && gearMemory != null) {
            gearMemory.evaluateEachChange(
                config = uiState.simConfig,
                intent = uiState.activePlayIntent,
                savedProfile = uiState.savedArmoryProfile
            )
        } else emptyList()
    }

    val activeCharKey = activeHero?.let { CampfireMemory.key(it) }
    val activeBaseline = activeCharKey?.let { uiState.characterHearthBaselines[it] }
    val hearthKeepsakesList = remember(uiState.hearthKeepsakes) {
        uiState.hearthKeepsakes.values.sortedBy { it.earnedAtEpochMs }
    }
    val activeHeroKeepsakes = remember(hearthKeepsakesList, activeHero?.id) {
        if (activeHero != null) {
            hearthKeepsakesList.filter { it.characterId == activeHero.id || it.characterId.isBlank() }
        } else {
            hearthKeepsakesList
        }
    }
    val unlockedKeepsakeKinds = remember(activeHeroKeepsakes) {
        activeHeroKeepsakes.mapTo(mutableSetOf()) { it.kind }
    }
    val guildSelection = remember(
        activeHero,
        uiState.savedArmoryProfile,
        uiState.followedGuilds,
        uiState.region,
        uiState.selectedManualGuildKey
    ) {
        GuildLedger.resolveActiveGuildSelection(
            activeCharacter = activeHero,
            savedArmoryProfile = uiState.savedArmoryProfile,
            followedGuilds = uiState.followedGuilds,
            fallbackRegion = uiState.region,
            manualSelectedGuildKey = uiState.selectedManualGuildKey
        )
    }
    val linkedArmoryForHero = remember(activeHero, activeCharKey, uiState.savedArmoryProfile) {
        val saved = uiState.savedArmoryProfile ?: return@remember null
        if (activeHero == null) {
            null
        } else {
            saved.takeIf { rec ->
                rec.characterId == activeHero.id ||
                    rec.cachedCharacter?.let { CampfireMemory.key(it) == activeCharKey } == true
            }
        }
    }
    val arrivalVerdict = remember(
        activeHero,
        gearMemory,
        summary,
        activeBaseline,
        perItemEvaluations,
        levelGain,
        uiState.sketchbookMemories,
        hearthKeepsakesList,
        uiState.acknowledgedArrivalKeys,
        uiState.marketItems,
        uiState.previousSessionOpenEpochMs,
        uiState.lastAppOpenEpochMs,
        uiState.latestNewAhUpgradeMs,
        currentNowMs
    ) {
        HearthCompanion.evaluateArrival(
            activeHero = activeHero,
            gearMemory = gearMemory,
            summary = summary,
            baseline = activeBaseline,
            perItemEvaluations = perItemEvaluations,
            levelGain = levelGain,
            recentMemories = uiState.sketchbookMemories,
            keepsakes = hearthKeepsakesList,
            acknowledgedArrivalKeys = uiState.acknowledgedArrivalKeys,
            marketItems = uiState.marketItems,
            lastAppOpenEpochMs = uiState.previousSessionOpenEpochMs ?: uiState.lastAppOpenEpochMs,
            nowMs = currentNowMs,
            latestNewAhUpgradeMs = uiState.latestNewAhUpgradeMs
        )
    }
    // Guild moment: a confirmed guildmate level-up still pending acknowledgement (independent of the
    // Guild tab's "seen" flag). Once presented it stays on screen for this visit via guildMomentShownKey.
    var guildMomentShownKey by rememberSaveable(activeHero?.id) { mutableStateOf<String?>(null) }
    val guildMoment = remember(
        guildSelection,
        activeHero?.name,
        uiState.acknowledgedArrivalKeys,
        guildMomentShownKey,
        currentNowMs
    ) {
        val latestEvent = GuildLedger.latestGuildmateLevelUp(
            guild = guildSelection.resolvedGuild,
            nowMs = currentNowMs,
            activeCharacterName = activeHero?.name,
            maxAgeMs = GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
        )
        latestEvent?.takeIf {
            it.arrivalKey !in uiState.acknowledgedArrivalKeys || it.arrivalKey == guildMomentShownKey
        }
    }
    val isQuietSleepMode = arrivalVerdict.dogPose == HearthDogPose.QUIET_SLEEP && guildMoment == null
    val isEligibleForQuietGreeting = activeHero != null &&
        arrivalVerdict.isQuietCaptionFree &&
        guildMoment == null

    var localSyncedQuietPin by remember(activeCharKey) { mutableStateOf<CampfirePinnedGreeting?>(null) }
    val initialLocalQuietPin = remember(activeCharKey, isEligibleForQuietGreeting) {
        val charKey = activeCharKey
        if (!isEligibleForQuietGreeting || activeHero == null || charKey == null) {
            null
        } else {
            val existingVmPin = uiState.pinnedCampfireGreeting?.takeIf { it.characterKey == charKey }
            if (existingVmPin != null) {
                existingVmPin
            } else {
                val token = uiState.deliberateQuietSyncToken
                val hasExistingBaseline = activeBaseline != null || gearMemory != null || summary?.gear != null
                val ctx = MaruGreetingContext(
                    activeHero = activeHero,
                    armoryOutcome = summary?.armoryOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
                    hasExistingBaseline = hasExistingBaseline,
                    memory = uiState.maruGreetingHistory,
                    visitSeed = "$charKey|visit|$currentNowMs|${token.orEmpty()}"
                )
                val syncSelection = if (!token.isNullOrBlank() && summary?.hasNewResult != true) {
                    MaruGreetingSelector.selectUnchangedArmorySync(ctx)
                } else null
                val resolved = syncSelection ?: MaruGreetingSelector.selectQuietAmbient(ctx)
                val appliedToken = if (syncSelection != null) token else null
                CampfirePinnedGreeting(
                    characterKey = charKey,
                    selection = resolved,
                    recordKey = "$charKey|${resolved.trigger.name}|$currentNowMs|${resolved.lineId ?: "silence"}|${appliedToken.orEmpty()}",
                    appliedSyncToken = appliedToken
                )
            }
        }
    }
    val syncReplacementQuietPin = remember(
        activeCharKey,
        isEligibleForQuietGreeting,
        uiState.deliberateQuietSyncToken
    ) {
        val charKey = activeCharKey
        val token = uiState.deliberateQuietSyncToken
        val existing = uiState.pinnedCampfireGreeting?.takeIf { it.characterKey == charKey }
            ?: localSyncedQuietPin
            ?: initialLocalQuietPin
        if (!isEligibleForQuietGreeting || activeHero == null || charKey == null || token.isNullOrBlank()) {
            null
        } else if (existing?.appliedSyncToken != null) {
            // Deliberate sync replaces an ambient welcome at most once per visit.
            null
        } else if (summary?.armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED && !summary.hasNewResult) {
            val hasExistingBaseline = activeBaseline != null || gearMemory != null || summary.gear != null
            val ctx = MaruGreetingContext(
                activeHero = activeHero,
                armoryOutcome = summary.armoryOutcome,
                hasExistingBaseline = hasExistingBaseline,
                memory = uiState.maruGreetingHistory,
                visitSeed = "$charKey|sync|$token"
            )
            MaruGreetingSelector.selectUnchangedArmorySync(ctx)?.let { sel ->
                CampfirePinnedGreeting(
                    characterKey = charKey,
                    selection = sel,
                    recordKey = "$charKey|${sel.trigger.name}|$token|${sel.lineId ?: "silence"}",
                    appliedSyncToken = token
                )
            }
        } else {
            null
        }
    }
    val activeQuietGreetingPin = if (!isEligibleForQuietGreeting) {
        null
    } else {
        val vmPin = uiState.pinnedCampfireGreeting?.takeIf { it.characterKey == activeCharKey }
        when {
            syncReplacementQuietPin != null -> syncReplacementQuietPin
            vmPin != null -> vmPin
            localSyncedQuietPin != null -> localSyncedQuietPin
            else -> initialLocalQuietPin
        }
    }
    LaunchedEffect(activeQuietGreetingPin?.recordKey) {
        val pin = activeQuietGreetingPin ?: return@LaunchedEffect
        if (pin.appliedSyncToken != null && localSyncedQuietPin == null) {
            localSyncedQuietPin = pin
        }
        onPinCampfireGreeting(pin)
        onRecordMaruGreeting(pin, currentNowMs)
    }

    val deviceOffline = rememberIsDeviceOffline(context)
    val isOffline = isOfflineOverride ?: (
        deviceOffline ||
            (!uiState.isLiveMarketApi && uiState.marketLastSyncedMs > 0L && uiState.marketSourceSummary.contains("offline", ignoreCase = true)) ||
            (!uiState.isLiveMarketApi && uiState.marketDiagnostics?.playerSummary?.contains("offline", ignoreCase = true) == true) ||
            (uiState.ahUpgradeScan?.refreshFailed == true) ||
            (summary?.lines?.any { it.contains("failed", ignoreCase = true) } == true && !uiState.isLiveMarketApi)
        )

    var activePrompt by rememberSaveable(activeHero?.id) { mutableStateOf(initialPrompt) }
    var activeItemSheet by remember(activeHero?.id) { mutableStateOf<Pair<MaruItemSheetData, Boolean>?>(null) }
    var activeItemHistory by remember(activeHero?.id) {
        mutableStateOf<com.example.domain.ItemPriceHistoryRecord?>(null)
    }
    LaunchedEffect(activeItemSheet?.first?.baseItem?.itemId, onLoadItemPriceHistory) {
        val itemId = activeItemSheet?.first?.baseItem?.itemId?.takeIf { it > 0 }
        activeItemHistory = if (itemId != null && onLoadItemPriceHistory != null && activeItemSheet?.first?.priceHistory == null) {
            onLoadItemPriceHistory(itemId)
        } else {
            null
        }
    }
    var sketchbookOpen by remember(activeHero?.id) { mutableStateOf(false) }
    var selectedSketchMemoryId by rememberSaveable(activeHero?.id) { mutableStateOf<String?>(null) }
    var reopenSketchbookAfterDetailDismiss by remember(activeHero?.id) { mutableStateOf(false) }
    var localSeenKeepsakeIds by remember { mutableStateOf(emptySet<String>()) }
    val unseenKeepsakeIds = remember(activeHeroKeepsakes, uiState.acknowledgedArrivalKeys, localSeenKeepsakeIds) {
        activeHeroKeepsakes
            .filter { ks ->
                ks.id !in localSeenKeepsakeIds && "keepsake_seen|${ks.id}" !in uiState.acknowledgedArrivalKeys
            }
            .mapTo(mutableSetOf()) { it.id }
    }
    var unseenKeepsakesAtSheetOpen by remember(activeHero?.id) { mutableStateOf(emptySet<String>()) }
    val markOpenKeepsakesSeen: () -> Unit = {
        val toMark = (unseenKeepsakesAtSheetOpen + unseenKeepsakeIds).filter { it.isNotBlank() }
        if (toMark.isNotEmpty()) {
            localSeenKeepsakeIds = localSeenKeepsakeIds + toMark
            toMark.forEach { ksId -> onAcknowledgeArrival("keepsake_seen|$ksId") }
        }
        unseenKeepsakesAtSheetOpen = emptySet()
    }

    // State-specific Maru tap reactions (resets cleanly on character switch or pose change; never queues):
    // - Sleeping (Quiet Sleep): ~900ms sleepy blink / peek animation without waking Maru
    // - Awake (Active 9-Class): ~800ms happy perk / hearth-spark burst (+ 240ms blink where available)
    var isQuietPeeking by remember(activeHero?.id, reducedMotion, isQuietSleepMode) {
        mutableStateOf(initialBlinkPreview && isQuietSleepMode)
    }
    var quietPeekNonce by remember(activeHero?.id, isQuietSleepMode) { mutableIntStateOf(0) }
    var quietPeekProgress by remember(activeHero?.id, reducedMotion, isQuietSleepMode) {
        mutableFloatStateOf(if (initialBlinkPreview && isQuietSleepMode) 0.45f else 0f)
    }
    var isBlinking by remember(activeHero?.id, reducedMotion, isQuietSleepMode) {
        mutableStateOf(initialBlinkPreview && !reducedMotion && !isQuietSleepMode)
    }
    var reducedMotionPoseActive by remember(activeHero?.id, reducedMotion, isQuietSleepMode) {
        mutableStateOf(initialBlinkPreview && reducedMotion && !isQuietSleepMode)
    }
    var fallbackAckActive by remember(activeHero?.id, reducedMotion, isQuietSleepMode) { mutableStateOf(false) }
    var blinkNonce by remember(activeHero?.id, isQuietSleepMode) { mutableIntStateOf(0) }
    var isAwakeTapReacting by remember(activeHero?.id, reducedMotion, isQuietSleepMode) {
        mutableStateOf(false)
    }
    var awakeTapNonce by remember(activeHero?.id, isQuietSleepMode) { mutableIntStateOf(0) }
    var awakeTapProgress by remember(activeHero?.id, reducedMotion, isQuietSleepMode) { mutableFloatStateOf(0f) }

    LaunchedEffect(quietPeekNonce, reducedMotion) {
        if (reducedMotion || !isQuietPeeking || quietPeekNonce <= 0) return@LaunchedEffect
        val durationNs = 900_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            quietPeekProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        isQuietPeeking = false
        quietPeekProgress = 0f
    }

    LaunchedEffect(blinkNonce, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        if ((!isBlinking && !fallbackAckActive) || blinkNonce <= 0) return@LaunchedEffect
        val durationNs = if (isBlinking) 240_000_000L else 260_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            if (nowNs - startNs >= durationNs) break
        }
        isBlinking = false
        fallbackAckActive = false
    }

    LaunchedEffect(awakeTapNonce, reducedMotion) {
        if (reducedMotion || !isAwakeTapReacting || awakeTapNonce <= 0) return@LaunchedEffect
        val durationNs = 800_000_000L
        val startNs = withFrameNanos { it }
        while (true) {
            val nowNs = withFrameNanos { it }
            val elapsedNs = (nowNs - startNs).coerceAtLeast(0L)
            awakeTapProgress = (elapsedNs.toFloat() / durationNs.toFloat()).coerceIn(0f, 1f)
            if (elapsedNs >= durationNs) break
        }
        isAwakeTapReacting = false
        awakeTapProgress = 0f
    }

    // Load cached offline AH gear index on Campfire open (and when opening "Find me something") without network calls
    LaunchedEffect(activePrompt, activeHero?.id) {
        if (activeHero != null && !uiState.isAhUpgradeScanFromFullIndex &&
            (activePrompt == null || activePrompt == CampfirePromptMode.FIND_SOMETHING)
        ) {
            onScanAhUpgrades(false)
        }
    }

    val marketShortLabel = "${uiState.region.code} ${uiState.ruleset.apiName}"
    val marketFullLabel = "$marketShortLabel · ${uiState.faction.label}"

    if (sketchbookOpen) {
        MaruSketchbookSheet(
            memories = uiState.sketchbookMemories,
            activeCharacter = activeHero,
            marketItems = uiState.marketItems,
            marketPoolLabel = marketFullLabel,
            nowMs = currentNowMs,
            selectedMemoryId = selectedSketchMemoryId,
            onSelectedMemoryChange = { selectedSketchMemoryId = it },
            reducedMotion = reducedMotion,
            onInspectGearSketch = { sheetData ->
                reopenSketchbookAfterDetailDismiss = true
                sketchbookOpen = false
                activeItemSheet = sheetData to true
            },
            onInspectGearSketchMemory = { mem, sheetData ->
                selectedSketchMemoryId = mem.id
                reopenSketchbookAfterDetailDismiss = true
                sketchbookOpen = false
                activeItemSheet = sheetData to true
            },
            keepsakes = hearthKeepsakesList,
            unseenKeepsakeIds = unseenKeepsakesAtSheetOpen,
            onInspectKeepsake = { ks ->
                localSeenKeepsakeIds = localSeenKeepsakeIds + ks.id
                onAcknowledgeArrival("keepsake_seen|${ks.id}")
            },
            campfireMemoriesByKey = uiState.campfireMemoriesByKey,
            onDismiss = {
                reopenSketchbookAfterDetailDismiss = false
                markOpenKeepsakesSeen()
                sketchbookOpen = false
            }
        )
    }

    activeItemSheet?.let { (sheetData, startCompare) ->
        val matchedHistory = activeItemHistory?.takeIf { it.itemId == sheetData.baseItem.itemId }
        val resolvedData = if (sheetData.priceHistory == null && matchedHistory != null) {
            sheetData.copy(
                priceHistory = matchedHistory,
                showPriceHistory = true
            )
        } else {
            sheetData
        }
        MaruItemDetailSheet(
            data = resolvedData,
            initialShowCompare = startCompare,
            onDismiss = {
                println("MARU ITEM DETAIL SHEET ON_DISMISS CALLED, reopenSketchbook=" + reopenSketchbookAfterDetailDismiss)
                activeItemSheet = null
                if (reopenSketchbookAfterDetailDismiss) {
                    reopenSketchbookAfterDetailDismiss = false
                    sketchbookOpen = true
                }
            }
        )
    }

    val activeFinds = uiState.campfireGearFinds
    val currentFind = activeFinds.getOrNull(uiState.activeCampfireFindIndex)
    val totalBeforeIgnore = remember(uiState.ahUpgradeScan, uiState.marketItems) {
        filterCampfireGearFinds(uiState.ahUpgradeScan, emptySet(), uiState.marketItems).size
    }
    val scanObservedMs = uiState.ahUpgradeScan?.observed?.takeIf { it > 0L } ?: uiState.marketLastSyncedMs.takeIf { it > 0L }
    val quoteAgeLabel = scanObservedMs?.let { ts ->
        if (isOffline) "Offline · ${formatRelativeAge(ts, currentNowMs)}" else formatRelativeAge(ts, currentNowMs)
    }
    val activeSaved = remember(activeHero, uiState.savedArmoryProfile) {
        activeHero?.let { matchingScoreProfile(it, uiState.savedArmoryProfile) }
    }
    val activeScorer = remember(activeHero, uiState.simConfig, activeSaved, uiState.activePlayIntent) {
        activeHero?.let { gearScoreFor(it, uiState.simConfig, activeSaved, uiState.activePlayIntent) }
    }
    val activeProfileLabel = remember(activeHero, uiState.ahUpgradeScan, activeScorer) {
        uiState.ahUpgradeScan?.profileLabel?.takeIf { it.isNotBlank() }
            ?: activeScorer?.profile?.displayName
            ?: ""
    }

    val hasArmoryLink = activeHero != null && (
        !linkedArmoryForHero?.armoryUrl.isNullOrBlank() ||
            !uiState.campfireMemory?.armoryUrl.isNullOrBlank()
        )
    val hasGuildToSync = guildSelection.resolvedGuild != null
    val syncScopeLabel = when {
        hasArmoryLink && hasGuildToSync -> "Character, Guild & AH"
        hasArmoryLink -> "Character & AH"
        hasGuildToSync -> "Guild & AH"
        else -> "AH"
    }
    val headerSyncProgressLabel = uiState.activeSyncStep?.takeIf { it.isNotBlank() }
        ?: "Syncing $syncScopeLabel…"
    val busySyncing = activeHero != null && (
        uiState.syncKey == CampfireMemory.key(activeHero) ||
            uiState.isRefreshingSavedArmory ||
            (guildSelection.resolvedGuild != null && uiState.syncingGuildKey == guildSelection.resolvedGuild.guildKey)
        )
    val characterSyncObservedMs = maxOf(
        linkedArmoryForHero?.lastSuccessfulImportMs ?: 0L,
        summary?.gearObserved ?: 0L,
        uiState.campfireMemory?.observed ?: 0L
    ).takeIf { it > 0L }
    val guildSyncObservedMs = guildSelection.resolvedGuild?.lastCheckedAtEpochMs?.takeIf { it > 0L }
    val ahSyncObservedMs = maxOf(
        scanObservedMs ?: 0L,
        summary?.marketTime ?: 0L
    ).takeIf { it > 0L }
    val headerFreshnessLabel = resolveCampfireHeaderFreshnessLabel(
        busySyncing = busySyncing,
        headerSyncProgressLabel = headerSyncProgressLabel,
        syncScopeLabel = syncScopeLabel,
        hasArmoryLink = hasArmoryLink,
        hasGuildToSync = hasGuildToSync,
        characterSyncMs = characterSyncObservedMs,
        guildSyncMs = guildSyncObservedMs,
        ahSyncMs = ahSyncObservedMs,
        isOffline = isOffline,
        nowMs = currentNowMs
    )

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .testTag("campfire_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hearth Ledger Focal Card: Interactive Maru + Active Character + One Useful Observation + One Next Tap
        item(key = "hearth_ledger_hero") {
            val mascot = LocalMaruMascot.current
            val showClassHero = mascot.matchClassLook &&
                MaruMascotResolver.hasCustomArtworkFor(MaruMascotScene.CAMPFIRE_HERO, mascot.activeClass)
            val isWideScene = MaruMascotResolver.hasDedicatedWideScene(
                scene = MaruMascotScene.CAMPFIRE_HERO,
                wowClass = mascot.activeClass,
                matchClassLook = mascot.matchClassLook
            )
            val openDrawableRes = MaruMascotResolver.resolveDrawableRes(
                scene = MaruMascotScene.CAMPFIRE_HERO,
                activeClass = mascot.activeClass,
                matchClassLook = mascot.matchClassLook
            )
            val blinkDrawableRes = MaruMascotResolver.resolveBlinkDrawableRes(
                scene = MaruMascotScene.CAMPFIRE_HERO,
                activeClass = mascot.activeClass,
                matchClassLook = mascot.matchClassLook
            )
            val showClosedEyes = blinkDrawableRes != null && (
                (reducedMotion && reducedMotionPoseActive) || (!reducedMotion && isBlinking)
            )
            val showFallbackAck = blinkDrawableRes == null && (
                (reducedMotion && reducedMotionPoseActive) || (!reducedMotion && fallbackAckActive)
            )
            val activeHeroDrawableRes = if (blinkDrawableRes != null && showClosedEyes) {
                blinkDrawableRes
            } else {
                openDrawableRes
            }
            val heroStateDescription = when {
                isQuietSleepMode && isQuietPeeking -> "Maru peeking sleepily from the hearth rug"
                isQuietSleepMode -> "Maru curled asleep by the hearth"
                showClosedEyes && reducedMotion -> "Maru resting pose with eyes closed"
                showClosedEyes -> "Maru blinking"
                showFallbackAck && reducedMotion -> "Maru static hearth highlight active"
                showFallbackAck -> "Maru hearth acknowledgement"
                else -> "Maru watching by the hearth"
            }

            val sleepyBreathPeak = isQuietSleepMode && isQuietPeeking && !reducedMotion && quietPeekProgress < 0.58f
            val sleepyScale by animateFloatAsState(
                targetValue = if (sleepyBreathPeak) 1.022f else 1f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 210f),
                label = "campfire_sleepy_scale"
            )
            val sleepyNudgeY by animateFloatAsState(
                targetValue = if (sleepyBreathPeak) 2.5f else 0f,
                animationSpec = spring(dampingRatio = 0.65f, stiffness = 210f),
                label = "campfire_sleepy_nudge"
            )
            val awakePerkPeak = !isQuietSleepMode && isAwakeTapReacting && !reducedMotion && awakeTapProgress < 0.40f
            val awakePerkScale by animateFloatAsState(
                targetValue = if (awakePerkPeak) 1.036f else 1f,
                animationSpec = spring(dampingRatio = 0.45f, stiffness = 360f),
                label = "campfire_awake_perk_scale"
            )
            val awakePerkNudgeY by animateFloatAsState(
                targetValue = if (awakePerkPeak) -6f else 0f,
                animationSpec = spring(dampingRatio = 0.48f, stiffness = 360f),
                label = "campfire_awake_perk_nudge"
            )
            val showAwakeTapEffect = !isQuietSleepMode && (
                (!reducedMotion && isAwakeTapReacting) || (reducedMotion && reducedMotionPoseActive)
            )

            val hasActiveArrivalHighlight = arrivalVerdict.kind != HearthArrivalKind.FIRST_MEETING &&
                !arrivalVerdict.isQuietCaptionFree
            val isFallbackPortraitLayout = !isQuietSleepMode && !isWideScene
            val ambientStates = rememberCampfireAmbientStates(
                enabled = !reducedMotion && !LocalInspectionMode.current
            )

            val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
            val heroClassBorderAccent = activeHero?.wowClass?.let { wowClassBorderAccent(it, isDarkSurface) }
            val heroCardBorderColor = when {
                heroClassBorderAccent != null && (hasActiveArrivalHighlight || summary?.hasNewResult == true) ->
                    heroClassBorderAccent.copy(alpha = 0.82f)
                heroClassBorderAccent != null ->
                    heroClassBorderAccent.copy(alpha = 0.50f)
                hasActiveArrivalHighlight || summary?.hasNewResult == true ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else -> MaterialTheme.maruColors.cardBorder
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (hasActiveArrivalHighlight || summary?.hasNewResult == true) 1.5.dp else 1.25.dp,
                    color = heroCardBorderColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("campfire_hero_card")
            ) {
                Column {
                    // Tappable Maru Hearth Artwork (sleeping sleepy-blink/peek OR awake happy perk/hearth-spark)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isQuietSleepMode) 190.dp else 176.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                            .semantics {
                                stateDescription = heroStateDescription
                            }
                            .clickable(
                                role = Role.Button,
                                onClickLabel = when {
                                    isQuietSleepMode -> "Pet sleeping Maru"
                                    reducedMotion -> "Toggle Maru hearth pose"
                                    else -> "Pet awake Maru"
                                }
                            ) {
                                if (isQuietSleepMode) {
                                    if (reducedMotion) {
                                        isQuietPeeking = !isQuietPeeking
                                        quietPeekProgress = if (isQuietPeeking) 0.45f else 0f
                                    } else if (!isQuietPeeking) {
                                        isQuietPeeking = true
                                        quietPeekProgress = 0f
                                        quietPeekNonce += 1
                                    }
                                } else {
                                    if (reducedMotion) {
                                        reducedMotionPoseActive = !reducedMotionPoseActive
                                    } else if (!isBlinking && !fallbackAckActive) {
                                        if (blinkDrawableRes != null) {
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
                            .testTag("campfire_maru_tap_target")
                    ) {
                        AnimatedContent(
                            targetState = isQuietSleepMode,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                                }
                            },
                            label = "campfire_quiet_vs_active_scene"
                        ) { quietMode ->
                            if (quietMode) {
                                val sleepRes = MaruMascotResolver.quietSleepDrawableRes()
                                val peekRes = MaruMascotResolver.quietPeekDrawableRes()
                                val quietDescription = if (isQuietPeeking) {
                                    "Maru lifting one ear and peeking sleepily from the hearth rug"
                                } else {
                                    "Maru curled asleep beside the tavern fireplace"
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            scaleX = sleepyScale
                                            scaleY = sleepyScale
                                            translationY = sleepyNudgeY
                                            transformOrigin = TransformOrigin(0.5f, 0.85f)
                                        }
                                ) {
                                    if (reducedMotion) {
                                        Image(
                                            painter = painterResource(if (isQuietPeeking) peekRes else sleepRes),
                                            contentDescription = quietDescription,
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.Center,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag(if (isQuietPeeking) "campfire_maru_quiet_peek" else "campfire_maru_quiet_sleep")
                                        )
                                    } else {
                                        AnimatedContent(
                                            targetState = isQuietPeeking,
                                            transitionSpec = { fadeIn(tween(140)) togetherWith fadeOut(tween(180)) },
                                            label = "quiet_maru_peek_transition"
                                        ) { peeking ->
                                            Image(
                                                painter = painterResource(if (peeking) peekRes else sleepRes),
                                                contentDescription = quietDescription,
                                                contentScale = ContentScale.Crop,
                                                alignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .testTag(if (peeking) "campfire_maru_quiet_peek" else "campfire_maru_quiet_sleep")
                                            )
                                        }
                                    }
                                    QuietSleepClassEnvironmentalAccents(
                                        activeClass = activeHero?.wowClass ?: mascot.activeClass,
                                        reducedMotion = reducedMotion
                                    )
                                    com.example.ui.components.HearthRoomKeepsakeOverlay(
                                        unlockedKinds = unlockedKeepsakeKinds,
                                        ambientPhaseState = ambientStates?.keepsakePhase,
                                        reducedMotion = reducedMotion
                                    )
                                    if (isQuietPeeking) {
                                        CampfireSleepyBlinkOverlay(
                                            progress = if (reducedMotion) 0.45f else quietPeekProgress,
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("campfire_sleep_blink_effect")
                                        )
                                    }
                                }
                            } else if (isWideScene) {
                                val breathModifier = Modifier.graphicsLayer {
                                    val breath = ambientStates?.breathPhase?.value ?: 0f
                                    scaleY = (1f + 0.011f * breath) * awakePerkScale
                                    scaleX = (1f + 0.004f * breath) * awakePerkScale
                                    translationY = awakePerkNudgeY
                                    transformOrigin = TransformOrigin(0.5f, 0.90f)
                                }
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Image(
                                        painter = painterResource(activeHeroDrawableRes),
                                        contentDescription = MaruMascotResolver.contentDescription(
                                            MaruMascotScene.CAMPFIRE_HERO,
                                            mascot.activeClass,
                                            mascot.matchClassLook
                                        ),
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(breathModifier)
                                            .then(
                                                if (showClosedEyes) Modifier.testTag("campfire_maru_blink_frame")
                                                else if (showClassHero) Modifier.testTag("campfire_class_maru_art")
                                                else Modifier
                                            )
                                    )
                                    if (ambientStates != null && blinkDrawableRes != null && !isBlinking) {
                                        Image(
                                            painter = painterResource(blinkDrawableRes),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(breathModifier)
                                                .graphicsLayer {
                                                    alpha = if (ambientStates.idleBlink.value > 0.5f) 1f else 0f
                                                }
                                        )
                                    }
                                    if (showFallbackAck) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .border(
                                                    width = 2.dp,
                                                    color = (heroClassBorderAccent ?: MaterialTheme.maruColors.coinGold).copy(alpha = 0.72f),
                                                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                                                )
                                        )
                                    }
                                    if (showAwakeTapEffect) {
                                        CampfireAwakeSparkOverlay(
                                            progress = if (reducedMotion) 0.35f else awakeTapProgress,
                                            accentColor = heroClassBorderAccent ?: MaterialTheme.maruColors.coinGold,
                                            reducedMotion = reducedMotion,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .testTag("campfire_awake_tap_effect")
                                        )
                                    }
                                }
                            } else {
                            // Single-dog fallback composition: dog-free hearth backdrop + ONE intact rounded-card class portrait
                            val portraitBreathModifier = Modifier.graphicsLayer {
                                val breath = ambientStates?.breathPhase?.value ?: 0f
                                scaleY = (1f + 0.012f * breath) * awakePerkScale
                                scaleX = (1f + 0.004f * breath) * awakePerkScale
                                translationY = awakePerkNudgeY
                                transformOrigin = TransformOrigin(0.5f, 0.90f)
                            }
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    painter = painterResource(MaruMascotResolver.hearthFallbackBackdropRes()),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .testTag("campfire_dogfree_hearth_backdrop")
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color.Black.copy(alpha = 0.16f),
                                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.48f)
                                                )
                                            )
                                        )
                                )
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(
                                        width = if (showFallbackAck) 2.5.dp else 1.5.dp,
                                        color = if (showFallbackAck) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.maruColors.coinGold.copy(alpha = 0.85f)
                                        }
                                    ),
                                    shadowElevation = 4.dp,
                                    modifier = Modifier
                                        .size(134.dp)
                                        .align(Alignment.Center)
                                ) {
                                    Image(
                                        painter = painterResource(openDrawableRes),
                                        contentDescription = MaruMascotResolver.contentDescription(
                                            MaruMascotScene.CAMPFIRE_HERO,
                                            mascot.activeClass,
                                            mascot.matchClassLook
                                        ),
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(16.dp))
                                            .then(portraitBreathModifier)
                                            .then(if (showClassHero) Modifier.testTag("campfire_class_maru_art") else Modifier)
                                    )
                                }
                                if (showAwakeTapEffect) {
                                    CampfireAwakeSparkOverlay(
                                        progress = if (reducedMotion) 0.35f else awakeTapProgress,
                                        accentColor = heroClassBorderAccent ?: MaterialTheme.maruColors.coinGold,
                                        reducedMotion = reducedMotion,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .testTag("campfire_awake_tap_effect")
                                    )
                                }
                            }
                        }
                        }

                        // Subtle ambient hearth/lantern glow pulse + sparse rising embers (freezes when reducedMotion == true)
                        CampfireHearthGlowAndEmbersOverlay(
                            ambientStates = ambientStates,
                            isFallbackPortraitLayout = isFallbackPortraitLayout,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag(
                                    if (ambientStates != null) "campfire_ambient_effects_active"
                                    else "campfire_ambient_effects_frozen"
                                )
                        )

                        // Top-right Offline badge only (strictly zero reaction captions on sleep/peek)
                        if (isOffline) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.94f),
                                border = BorderStroke(1.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(10.dp)
                                    .testTag("campfire_offline_badge")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudOff,
                                        contentDescription = "Offline mode",
                                        tint = MaterialTheme.maruColors.volatilityAmber,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    val quietGreetingText = activeQuietGreetingPin
                        ?.takeUnless { it.selection.isSilence }
                        ?.selection
                        ?.text
                        ?.takeIf { it.isNotBlank() }

                    // Dedicated readable character identity surface BELOW the artwork + above-the-fold Sync All pill
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 14.dp,
                                top = 12.dp,
                                bottom = if (arrivalVerdict.isQuietCaptionFree && quietGreetingText == null) 12.dp else 4.dp
                            ),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = activeHero?.name ?: "Hearth Ledger",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("campfire_active_character_title")
                                )
                                val heroMetaLine = if (activeHero != null) {
                                    val normalizedSpec = activeHero.spec.trim().takeIf { it.isNotBlank() }?.let { raw ->
                                        ItemDisplayResolver.canonicalSpecName(raw).takeUnless {
                                            it.equals("Unknown", ignoreCase = true)
                                        }
                                    }
                                    listOfNotNull(normalizedSpec, marketFullLabel).joinToString(" · ")
                                } else {
                                    "Add a character to start your Hearth Ledger"
                                }
                                Text(
                                    text = heroMetaLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("campfire_active_character_meta")
                                )
                                if (activeHero != null) {
                                    Text(
                                        text = headerFreshnessLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (busySyncing) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.mutedText,
                                        fontWeight = if (busySyncing) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("campfire_header_sync_status")
                                    )
                                }
                            }
                            if (activeHero != null) {
                                CampfireSyncAllPillButton(
                                    busySyncing = busySyncing,
                                    reducedMotion = reducedMotion,
                                    onClick = onSync,
                                    modifier = Modifier.testTag("campfire_header_sync_all")
                                )
                            }
                        }
                    }

                    val isCraftFlipVerdict = summary?.hasNewResult == true &&
                        summary.destinationKind == CampfireDestinationKind.VIEW_CRAFT &&
                        arrivalVerdict.kind == HearthArrivalKind.BANK_INSIGHT &&
                        arrivalVerdict.memoryLinked == null

                    when {
                        arrivalVerdict.isQuietCaptionFree -> {
                            if (quietGreetingText != null) {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("campfire_quiet_greeting")
                                    ) {
                                        Text(
                                            text = quietGreetingText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                                .testTag("campfire_quiet_greeting_text")
                                        )
                                    }
                                }
                            }
                        }

                        isCraftFlipVerdict && summary != null -> {
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp)
                            ) {
                                val craftRecipeName = summary.destinationRecipeName
                                    ?: arrivalVerdict.headline
                                    ?: "Craft recipe"
                                val craftVerdict = resolveCraftVerdict(summary)
                                    ?: arrivalVerdict.detail
                                    ?: "Confirmed market shift."
                                CampfireCraftObservationRow(
                                    recipeName = craftRecipeName,
                                    verdict = craftVerdict,
                                    onClick = {
                                        arrivalVerdict.arrivalKey?.let(onAcknowledgeArrival)
                                        val id = summary.destinationRecipeId
                                        if (id != null) {
                                            onOpenCraft(id, summary.destinationRecipeName.orEmpty(), summary.destinationIsTransmute)
                                        } else {
                                            activePrompt = CampfirePromptMode.ACCOMPLISHMENTS
                                        }
                                    },
                                    modifier = Modifier.testTag("campfire_craft_observation_row")
                                )
                            }
                        }

                        arrivalVerdict.kind != HearthArrivalKind.FIRST_MEETING -> {
                            // One winning dry, affectionate greeting moment
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_arrival_greeting")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = arrivalVerdict.headline.orEmpty(),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        arrivalVerdict.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                                            Text(
                                                text = detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        arrivalVerdict.keepsakeEarned?.let { ks ->
                                            Text(
                                                text = "Mantel keepsake: ${ks.title}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.testTag("campfire_arrival_keepsake_pill")
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val actionLabel = arrivalVerdict.actionLabel
                                    if (!actionLabel.isNullOrBlank()) {
                                        Button(
                                            onClick = {
                                                arrivalVerdict.arrivalKey?.let(onAcknowledgeArrival)
                                                when (arrivalVerdict.kind) {
                                                    HearthArrivalKind.CONFIRMED_GEAR -> {
                                                        val memForChange = uiState.sketchbookMemories.firstOrNull {
                                                            it.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                                                                it.characterId == activeHero?.id &&
                                                                it.incomingItem?.itemId == arrivalVerdict.gearChange?.incoming?.itemId
                                                        }
                                                        if (memForChange?.incomingItem != null) {
                                                            activeItemSheet = buildImmutableSketchComparisonSheetData(
                                                                sketch = memForChange,
                                                                marketItems = uiState.marketItems,
                                                                marketPoolLabel = marketFullLabel,
                                                                nowMs = currentNowMs,
                                                                allMemories = uiState.sketchbookMemories,
                                                                campfireMemoryForCharacter = uiState.campfireMemoriesByKey[memForChange.characterKey]
                                                                    ?: uiState.campfireMemory
                                                            ) to true
                                                        } else {
                                                            val chg = arrivalVerdict.gearChange
                                                            val eval = arrivalVerdict.gearEvaluation
                                                            if (chg != null) {
                                                                val notes = buildList {
                                                                    eval?.primaryVerdict?.breakdown
                                                                        ?.sortedByDescending { kotlin.math.abs(it.second) }
                                                                        ?.forEach { (stat, pts) -> add("$stat ${"%+.2f".format(pts)} pts") }
                                                                    eval?.primaryVerdict?.unavailableReason?.let { add(it) }
                                                                }
                                                                val slotHist = com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
                                                                    character = activeHero,
                                                                    slot = chg.incoming.slot,
                                                                    sketchbookMemories = uiState.sketchbookMemories,
                                                                    campfireMemory = gearMemory,
                                                                    marketItems = uiState.marketItems
                                                                )
                                                                activeItemSheet = buildEquippedItemSheetData(
                                                                    equipped = chg.incoming,
                                                                    replacedItem = chg.outgoing,
                                                                    marketPoolLabel = marketFullLabel,
                                                                    marketItem = uiState.marketItems[chg.incoming.itemId],
                                                                    profileLabel = eval?.primaryVerdict?.roleLabel ?: activeProfileLabel,
                                                                    deltaPoints = eval?.primaryVerdict?.deltaPoints,
                                                                    scoreNotes = notes,
                                                                    nowMs = currentNowMs,
                                                                    slotHistory = slotHist
                                                                ) to true
                                                            }
                                                        }
                                                    }

                                                    HearthArrivalKind.PROFESSION_MILESTONE -> onOpenGold(MakeGoldSegment.CRAFT)

                                                    HearthArrivalKind.BANK_INSIGHT -> {
                                                        val rid = arrivalVerdict.memoryLinked?.recipeId
                                                        val rName = arrivalVerdict.memoryLinked?.recipeName
                                                        if (rid != null && !rName.isNullOrBlank()) {
                                                            onOpenCraft(rid, rName, false)
                                                        } else {
                                                            onOpenGold(MakeGoldSegment.PROFESSIONS)
                                                        }
                                                    }

                                                    HearthArrivalKind.FIRST_PAIRING -> onOpenGuild()

                                                    HearthArrivalKind.MILESTONE_LEVEL,
                                                    HearthArrivalKind.STANDARD_LEVEL,
                                                    HearthArrivalKind.WELCOME_BACK,
                                                    HearthArrivalKind.FIRST_MEETING,
                                                    HearthArrivalKind.QUIET_SLEEP -> {
                                                        unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                                                        sketchbookOpen = true
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("campfire_arrival_action")
                                        ) {
                                            Text(actionLabel)
                                        }
                                    }
                                    arrivalVerdict.arrivalKey?.let { key ->
                                        TextButton(
                                            onClick = { onAcknowledgeArrival(key) },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag("campfire_arrival_dismiss")
                                        ) {
                                            Text("Got it")
                                        }
                                    }
                                }
                            }
                        }

                        else -> {
                            // First meeting (no baseline yet): preserve initial onboarding/sync prompt & craft summary compatibility
                            Column(
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val observation = resolvePrimaryObservation(
                                    activeHero = activeHero,
                                    summary = summary,
                                    arrivals = arrivals,
                                    levelGain = levelGain,
                                    topFind = null,
                                    scorer = activeScorer,
                                    currentHit = activeSaved?.reportedStats?.hitPct,
                                    marketItems = uiState.marketItems,
                                    marketShortLabel = marketShortLabel,
                                    quoteAgeLabel = quoteAgeLabel,
                                    isOffline = isOffline,
                                    busySyncing = busySyncing,
                                    nowMs = currentNowMs
                                )

                                if (observation.actionKind == ObservationActionKind.OPEN_CRAFT) {
                                    val craftRecipeName = summary?.destinationRecipeName ?: observation.headline
                                    val craftVerdict = resolveCraftVerdict(summary) ?: observation.detail
                                    CampfireCraftObservationRow(
                                        recipeName = craftRecipeName,
                                        verdict = craftVerdict,
                                        onClick = {
                                            val id = summary?.destinationRecipeId
                                            if (id != null) {
                                                onOpenCraft(id, summary.destinationRecipeName.orEmpty(), summary.destinationIsTransmute)
                                            } else {
                                                activePrompt = CampfirePromptMode.ACCOMPLISHMENTS
                                            }
                                        },
                                        modifier = Modifier.testTag("campfire_craft_observation_row")
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("campfire_primary_observation")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = observation.headline,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = observation.detail,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    if (observation.actionKind != ObservationActionKind.SYNC_COMPARE || activeHero == null) {
                                        Button(
                                            onClick = {
                                                when (observation.actionKind) {
                                                    ObservationActionKind.ADD_HERO -> onNavigateTab(MaruTab.ARMORY)
                                                    ObservationActionKind.SYNC_COMPARE -> onSync()
                                                    ObservationActionKind.OPEN_FIND -> {
                                                        activePrompt = CampfirePromptMode.FIND_SOMETHING
                                                    }
                                                    ObservationActionKind.OPEN_ACCOMPLISHMENTS -> {
                                                        activePrompt = CampfirePromptMode.ACCOMPLISHMENTS
                                                    }
                                                    ObservationActionKind.OPEN_CRAFT -> Unit
                                                }
                                            },
                                            enabled = !(observation.actionKind == ObservationActionKind.SYNC_COMPARE && busySyncing),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag(
                                                    if (observation.actionKind == ObservationActionKind.SYNC_COMPARE) "campfire_sync_compare"
                                                    else "campfire_primary_cta"
                                                )
                                        ) {
                                            Icon(
                                                imageVector = when (observation.actionKind) {
                                                    ObservationActionKind.ADD_HERO -> Icons.Filled.PersonAdd
                                                    ObservationActionKind.SYNC_COMPARE -> Icons.Filled.Refresh
                                                    ObservationActionKind.OPEN_FIND -> Icons.Filled.Explore
                                                    ObservationActionKind.OPEN_ACCOMPLISHMENTS,
                                                    ObservationActionKind.OPEN_CRAFT -> Icons.Filled.History
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(observation.actionLabel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1b. One-time guild moment (guildmate level-up), separate from the hero's own arrival above
        if (guildMoment != null && activeHero != null) {
            item(key = "campfire_guild_moment") {
                LaunchedEffect(guildMoment.arrivalKey) {
                    guildMomentShownKey = guildMoment.arrivalKey
                    onAcknowledgeArrival(guildMoment.arrivalKey)
                }
                Surface(
                    onClick = onOpenGuild,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("campfire_guild_moment")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = guildMoment.maruLine,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_guild_moment_line")
                        )
                        Text(
                            text = "${guildMoment.memberName} · ${guildMoment.levelChangeLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("campfire_guild_moment_detail")
                        )
                    }
                }
            }
        }

        // 2. Guild Activity Card (unread guild news) or Compact Caught-Up Guild Pill (after viewing)
        val guildChangesSummary = GuildLedger.campfireGuildRowSummary(
            selection = guildSelection,
            isOffline = isOffline,
            nowMs = currentNowMs
        )
        val isGuildEventSeen = guildChangesSummary != null &&
            guildChangesSummary.eventKey.isNotBlank() &&
            guildChangesSummary.eventKey == uiState.lastSeenGuildEventKey
        if (guildChangesSummary != null) {
            item(key = "campfire_guild_entry") {
                if (isGuildEventSeen) {
                    val lastGuildSyncMs = guildSelection.resolvedGuild?.lastCheckedAtEpochMs?.takeIf { it > 0L }
                    val guildPillStatusLabel = resolveCampfireGuildPillStatusLabel(
                        isSyncing = busySyncing,
                        unreadCount = 0,
                        lastGuildSyncMs = lastGuildSyncMs,
                        nowMs = currentNowMs
                    )
                    CampfireGuildCaughtUpPill(
                        guildName = guildChangesSummary.title,
                        statusLabel = guildPillStatusLabel,
                        isManuallySelected = guildChangesSummary.isManuallySelected,
                        onOpenGuild = onOpenGuild
                    )
                } else {
                    CampfireGuildEntryRow(
                        summary = guildChangesSummary,
                        onOpenGuild = {
                            if (guildChangesSummary.eventKey.isNotBlank()) {
                                onMarkGuildEventSeen(guildChangesSummary.eventKey)
                            }
                            onOpenGuild()
                        }
                    )
                }
            }
        }

        // 3. Interactive Hearth Prompts: "Find me something", "What did I accomplish?", "Maru's Sketchbook"
        if (activeHero != null || uiState.sketchbookMemories.isNotEmpty() || hearthKeepsakesList.isNotEmpty()) {
            item(key = "campfire_prompt_controls") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (activeHero != null) {
                        HearthPromptButton(
                            label = "Find me something",
                            icon = Icons.Filled.Explore,
                            selected = activePrompt == CampfirePromptMode.FIND_SOMETHING,
                            onClick = {
                                activePrompt = if (activePrompt == CampfirePromptMode.FIND_SOMETHING) null
                                else CampfirePromptMode.FIND_SOMETHING
                            },
                            modifier = Modifier.testTag("campfire_find_something_btn")
                        )
                        HearthPromptButton(
                            label = "What did I accomplish?",
                            icon = Icons.Filled.History,
                            selected = activePrompt == CampfirePromptMode.ACCOMPLISHMENTS,
                            onClick = {
                                activePrompt = if (activePrompt == CampfirePromptMode.ACCOMPLISHMENTS) null
                                else CampfirePromptMode.ACCOMPLISHMENTS
                            },
                            modifier = Modifier.testTag("campfire_accomplish_btn")
                        )
                    }
                    val sketchCount = uiState.sketchbookMemories.size + hearthKeepsakesList.size
                    HearthPromptButton(
                        label = if (sketchCount > 0) "Sketchbook ($sketchCount)" else "Sketchbook",
                        icon = Icons.Filled.AutoStories,
                        selected = sketchbookOpen,
                        badgeText = if (unseenKeepsakeIds.isNotEmpty()) "New" else null,
                        badgeTag = "campfire_sketchbook_new_badge",
                        onClick = {
                            unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                            sketchbookOpen = true
                        },
                        modifier = Modifier.testTag("campfire_sketchbook_btn")
                    )
                }
            }
        }

        if (activeHero != null || uiState.followedGuilds.isNotEmpty()) {
            // 3. Focused Revealed Card (or calm Hearth Snapshot on initial load so the screen feels balanced)
            item(key = "campfire_revealed_panel") {
                when (activePrompt) {
                    CampfirePromptMode.FIND_SOMETHING -> if (activeHero != null) {
                        CampfireFindOpportunityCard(
                            hero = activeHero,
                            offer = currentFind,
                            findIndex = uiState.activeCampfireFindIndex,
                            totalAvailable = activeFinds.size,
                            ignoredCount = uiState.ignoredFindItemIds.size,
                            totalBeforeIgnore = totalBeforeIgnore,
                            marketShortLabel = marketShortLabel,
                            marketFullLabel = marketFullLabel,
                            quoteAgeLabel = quoteAgeLabel,
                            profileLabel = activeProfileLabel,
                            isScanning = uiState.isScanningAhUpgrades,
                            scanError = uiState.ahUpgradeScanError,
                            isOffline = isOffline,
                            isFromFullIndex = uiState.isAhUpgradeScanFromFullIndex,
                            scorer = activeScorer,
                            currentHit = activeSaved?.reportedStats?.hitPct,
                            onTapItem = { offer ->
                                val sheet = buildUpgradeOfferSheetData(
                                    offer = offer,
                                    character = activeHero,
                                    marketPoolLabel = marketFullLabel,
                                    observedAtEpochMs = scanObservedMs,
                                    profileLabel = activeProfileLabel,
                                    marketItem = uiState.marketItems[offer.item.itemId],
                                    isOfflineOrCached = isOffline,
                                    scorer = activeScorer,
                                    currentHit = activeSaved?.reportedStats?.hitPct,
                                    nowMs = currentNowMs
                                )
                                activeItemSheet = sheet to false
                            },
                            onTapCompare = { offer ->
                                val sheet = buildUpgradeOfferSheetData(
                                    offer = offer,
                                    character = activeHero,
                                    marketPoolLabel = marketFullLabel,
                                    observedAtEpochMs = scanObservedMs,
                                    profileLabel = activeProfileLabel,
                                    marketItem = uiState.marketItems[offer.item.itemId],
                                    isOfflineOrCached = isOffline,
                                    scorer = activeScorer,
                                    currentHit = activeSaved?.reportedStats?.hitPct,
                                    nowMs = currentNowMs
                                )
                                activeItemSheet = sheet to true
                            },
                            onFindAnother = onAdvanceFind,
                            onIgnore = { itemId -> onIgnoreFind(itemId) },
                            onClearIgnored = onClearIgnoredFinds,
                            onScanNow = { onScanAhUpgrades(true) },
                            onOpenGearTab = { onNavigateTab(MaruTab.SIM) }
                        )
                    }

                    CampfirePromptMode.ACCOMPLISHMENTS -> if (activeHero != null) {
                        val activeKey = CampfireMemory.key(activeHero)
                        val latestSyncCheckMs = maxOf(gearMemory?.observed ?: 0L, summary?.checked ?: 0L)
                        val recentProfessionChanges = uiState.sketchbookMemories.filter { mem ->
                            mem.characterKey == activeKey &&
                                (mem.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || mem.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                                mem.observedAtEpochMs >= latestSyncCheckMs
                        }
                        CampfireAccomplishCard(
                            hero = activeHero,
                            summary = summary,
                            gearMemory = gearMemory,
                            hasConfirmedBaseline = hasConfirmedBaseline,
                            perItemEvaluations = perItemEvaluations,
                            levelGain = levelGain,
                            professionChanges = recentProfessionChanges,
                            marketItems = uiState.marketItems,
                            marketFullLabel = marketFullLabel,
                            isOffline = isOffline,
                            busySyncing = busySyncing,
                            nowMs = currentNowMs,
                            onTapGearItem = { item, prior, eval ->
                                val notes = buildList {
                                    eval?.primaryVerdict?.breakdown
                                        ?.sortedByDescending { kotlin.math.abs(it.second) }
                                        ?.forEach { (stat, pts) -> add("$stat ${"%+.2f".format(pts)} pts") }
                                    eval?.primaryVerdict?.unavailableReason?.let { add(it) }
                                    eval?.alternateVerdict?.let { alt ->
                                        if (eval.unknownRole || eval.rolesDisagree) {
                                            val altText = alt.deltaPoints?.let { "%+.2f pts".format(it) } ?: "unavailable"
                                            add("${alt.roleLabel}: $altText")
                                        }
                                    }
                                    eval?.talentDisclosure?.let { add(it) }
                                }
                                val slotHist = com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
                                    character = activeHero,
                                    slot = item.slot,
                                    sketchbookMemories = uiState.sketchbookMemories,
                                    campfireMemory = gearMemory,
                                    marketItems = uiState.marketItems
                                )
                                val sheet = buildEquippedItemSheetData(
                                    equipped = item,
                                    replacedItem = prior,
                                    marketPoolLabel = marketFullLabel,
                                    marketItem = uiState.marketItems[item.itemId],
                                    profileLabel = eval?.primaryVerdict?.roleLabel ?: activeProfileLabel,
                                    deltaPoints = eval?.primaryVerdict?.deltaPoints,
                                    scoreNotes = notes,
                                    nowMs = currentNowMs,
                                    slotHistory = slotHist
                                )
                                activeItemSheet = sheet to false
                            },
                            onTapCompareGear = { item, prior, eval ->
                                val notes = buildList {
                                    eval?.primaryVerdict?.breakdown
                                        ?.sortedByDescending { kotlin.math.abs(it.second) }
                                        ?.forEach { (stat, pts) -> add("$stat ${"%+.2f".format(pts)} pts") }
                                    eval?.primaryVerdict?.unavailableReason?.let { add(it) }
                                    eval?.alternateVerdict?.let { alt ->
                                        if (eval.unknownRole || eval.rolesDisagree) {
                                            val altText = alt.deltaPoints?.let { "%+.2f pts".format(it) } ?: "unavailable"
                                            add("${alt.roleLabel}: $altText")
                                        }
                                    }
                                    eval?.talentDisclosure?.let { add(it) }
                                }
                                val slotHist = com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
                                    character = activeHero,
                                    slot = item.slot,
                                    sketchbookMemories = uiState.sketchbookMemories,
                                    campfireMemory = gearMemory,
                                    marketItems = uiState.marketItems
                                )
                                val sheet = buildEquippedItemSheetData(
                                    equipped = item,
                                    replacedItem = prior,
                                    marketPoolLabel = marketFullLabel,
                                    marketItem = uiState.marketItems[item.itemId],
                                    profileLabel = eval?.primaryVerdict?.roleLabel ?: activeProfileLabel,
                                    deltaPoints = eval?.primaryVerdict?.deltaPoints,
                                    scoreNotes = notes,
                                    nowMs = currentNowMs,
                                    slotHistory = slotHist
                                )
                                activeItemSheet = sheet to true
                            },
                            onOpenCraft = onOpenCraft,
                            onSync = onSync
                        )
                    }

                    null -> {
                        CampfireHearthSnapshotCard(
                            uiState = uiState,
                            activeHero = activeHero,
                            topFind = currentFind,
                            totalFinds = activeFinds.size,
                            levelGain = levelGain,
                            gearChangeCount = perItemEvaluations.size,
                            hasConfirmedBaseline = hasConfirmedBaseline,
                            marketShortLabel = marketShortLabel,
                            quoteAgeLabel = quoteAgeLabel,
                            scorer = activeScorer,
                            currentHit = activeSaved?.reportedStats?.hitPct,
                            onOpenFind = { activePrompt = CampfirePromptMode.FIND_SOMETHING },
                            onTapTopFind = { offer ->
                                if (activeHero != null) {
                                    val sheet = buildUpgradeOfferSheetData(
                                        offer = offer,
                                        character = activeHero,
                                        marketPoolLabel = marketFullLabel,
                                        observedAtEpochMs = scanObservedMs,
                                        profileLabel = activeProfileLabel,
                                        marketItem = uiState.marketItems[offer.item.itemId],
                                        isOfflineOrCached = isOffline,
                                        scorer = activeScorer,
                                        currentHit = activeSaved?.reportedStats?.hitPct,
                                        nowMs = currentNowMs
                                    )
                                    activeItemSheet = sheet to false
                                }
                            },
                            onOpenAccomplishments = { activePrompt = CampfirePromptMode.ACCOMPLISHMENTS }
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

private enum class ObservationActionKind {
    ADD_HERO,
    SYNC_COMPARE,
    OPEN_FIND,
    OPEN_ACCOMPLISHMENTS,
    OPEN_CRAFT
}

private data class PrimaryObservation(
    val headline: String,
    val detail: String,
    val actionLabel: String,
    val actionKind: ObservationActionKind
)

private fun resolveUpgradeGainPercent(
    offer: UpgradeCandidateResult,
    hero: ForeverCharacter?,
    scorer: GearScore?,
    currentHit: Double?
): Double {
    val equipped = hero?.equippedItems?.firstOrNull { it.slot == offer.item.slot }
    if (equipped != null && scorer != null) {
        scorer.explainSwap(
            old = equipped.stats,
            new = offer.item.stats,
            currentHit = currentHit,
            slot = offer.item.slot
        )?.let { return it.gainPercent }
    }
    if (offer.gainPercent != 0.0 || offer.equippedScore > 0.0) {
        return offer.gainPercent
    }
    if (scorer != null) {
        scorer.explainSwap(
            old = com.example.domain.CharacterStats(),
            new = offer.item.stats,
            currentHit = currentHit,
            slot = offer.item.slot
        )?.let { return it.gainPercent }
    }
    return GearScore.computeGainPercent(offer.equippedScore, offer.candidateScore)
}

private fun resolvePrimaryObservation(
    activeHero: ForeverCharacter?,
    summary: CampfireSync?,
    arrivals: List<EquippedSlotItem>,
    levelGain: Pair<Int, Int>?,
    topFind: UpgradeCandidateResult?,
    scorer: GearScore? = null,
    currentHit: Double? = null,
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    marketShortLabel: String,
    quoteAgeLabel: String?,
    isOffline: Boolean,
    busySyncing: Boolean,
    nowMs: Long
): PrimaryObservation {
    if (activeHero == null) {
        return PrimaryObservation(
            headline = "No active hero at the fire",
            detail = "Import an official WoW: Forever Armory character or create one offline to unlock gear finds and progress tracking.",
            actionLabel = "Add Hero",
            actionKind = ObservationActionKind.ADD_HERO
        )
    }

    if (arrivals.isNotEmpty()) {
        val newest = arrivals.first()
        val newestDisplayName = ItemDisplayResolver.displayName(newest, marketItems)
        val syncAge = summary?.checked?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
        return PrimaryObservation(
            headline = "New ${newest.slot.label}: $newestDisplayName",
            detail = buildList {
                summary?.lines?.firstOrNull()?.let { add(it) }
                syncAge?.let { add("Observed $it") }
            }.joinToString(" · ").ifBlank { "Confirmed change against your saved baseline." },
            actionLabel = "See what changed",
            actionKind = ObservationActionKind.OPEN_ACCOMPLISHMENTS
        )
    }

    if (levelGain != null) {
        return PrimaryObservation(
            headline = "Level ${levelGain.first} → ${levelGain.second}",
            detail = "Confirmed progress for ${activeHero.name} since your previous saved snapshot.",
            actionLabel = "See what changed",
            actionKind = ObservationActionKind.OPEN_ACCOMPLISHMENTS
        )
    }

    if (summary?.hasNewResult == true && summary.destinationKind == CampfireDestinationKind.VIEW_CRAFT) {
        val recipeName = summary.destinationRecipeName
            ?: summary.lines.firstOrNull()?.substringBefore(" ·")?.trim()
            ?: "Craft recipe"
        val verdict = resolveCraftVerdict(summary)
            ?: summary.lines.firstOrNull()
            ?: "Confirmed market shift on $marketShortLabel."
        return PrimaryObservation(
            headline = recipeName,
            detail = verdict,
            actionLabel = "View craft",
            actionKind = ObservationActionKind.OPEN_CRAFT
        )
    }

    if (topFind != null && topFind.ahPriceCopper != null) {
        val pricePart = formatGoldCompact(topFind.ahPriceCopper)
        val marketPart = listOfNotNull(marketShortLabel, quoteAgeLabel).joinToString(" · ")
        val replacedDisplay = activeHero.equippedItems
            .firstOrNull { it.slot == topFind.item.slot }
            ?.let { ItemDisplayResolver.displayName(it, marketItems) }
            ?: topFind.currentItemName
        val pctBadge = GearScore.formatGainPercentBadge(
            resolveUpgradeGainPercent(topFind, activeHero, scorer, currentHit)
        )
        return PrimaryObservation(
            headline = "Top AH gear find: ${topFind.item.name}",
            detail = "$pctBadge over $replacedDisplay · $pricePart ($marketPart)",
            actionLabel = "Inspect opportunity",
            actionKind = ObservationActionKind.OPEN_FIND
        )
    }

    if (isOffline) {
        val savedAge = summary?.checked?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
            ?: quoteAgeLabel
            ?: "saved on device"
        return PrimaryObservation(
            headline = "Offline · Saved ledger ready",
            detail = "Showing on-device data for ${activeHero.name} ($marketShortLabel · $savedAge). Tap Maru or review your saved history anytime.",
            actionLabel = "Check saved progress",
            actionKind = ObservationActionKind.OPEN_ACCOMPLISHMENTS
        )
    }

    if (summary == null) {
        return PrimaryObservation(
            headline = "Save your first baseline",
            detail = "Sync once to record ${activeHero.name}’s starting gear and $marketShortLabel prices so future changes stay honest.",
            actionLabel = if (busySyncing) "Checking gear and prices…" else "Sync & Compare",
            actionKind = ObservationActionKind.SYNC_COMPARE
        )
    }

    val syncAge = summary.checked.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) } ?: "recently"
    return PrimaryObservation(
        headline = summary.lines.firstOrNull() ?: "Quiet camp for ${activeHero.name}",
        detail = summary.lines.drop(1).firstOrNull()
            ?: "Last sync $syncAge · $marketShortLabel${quoteAgeLabel?.let { " · prices $it" }.orEmpty()}",
        actionLabel = if (busySyncing) "Checking gear and prices…" else "Sync & Compare",
        actionKind = ObservationActionKind.SYNC_COMPARE
    )
}

@Composable
internal fun CampfireCraftObservationRow(
    recipeName: String,
    verdict: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { role = Role.Button }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = recipeName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("campfire_craft_recipe_name")
                )
                Text(
                    text = verdict,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("campfire_craft_verdict")
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(20.dp)
                    .testTag("campfire_craft_chevron")
            )
        }
    }
}

@Composable
private fun HearthPromptButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTag: String? = null
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.maruColors.cardBorder
        ),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    modifier = if (badgeTag != null) Modifier.testTag(badgeTag) else Modifier
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampfireFindOpportunityCard(
    hero: ForeverCharacter,
    offer: UpgradeCandidateResult?,
    findIndex: Int,
    totalAvailable: Int,
    ignoredCount: Int,
    totalBeforeIgnore: Int,
    marketShortLabel: String,
    marketFullLabel: String,
    quoteAgeLabel: String?,
    profileLabel: String,
    isScanning: Boolean,
    scanError: String?,
    isOffline: Boolean,
    isFromFullIndex: Boolean,
    scorer: GearScore? = null,
    currentHit: Double? = null,
    onTapItem: (UpgradeCandidateResult) -> Unit,
    onTapCompare: (UpgradeCandidateResult) -> Unit,
    onFindAnother: () -> Unit,
    onIgnore: (Int) -> Unit,
    onClearIgnored: () -> Unit,
    onScanNow: () -> Unit,
    onOpenGearTab: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_find_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AH gear opportunity",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = buildList {
                            if (profileLabel.isNotBlank()) add(profileLabel)
                            add(marketFullLabel)
                        }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (totalAvailable > 0) {
                    HearthMetaPill(
                        text = "${findIndex + 1} / $totalAvailable",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            if (offer != null) {
                val gainPerGoldVal = offer.gainPerGold
                val valueLabel = gainPerGoldVal?.let {
                    if (it < 0.01) "<0.01 pts/g" else "${"%.2f".format(it)} pts/g"
                }

                // Tappable shared item block (identical visual identity to Gear)
                Surface(
                    onClick = { onTapItem(offer) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_find_item_tap")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val resolvedReplacedFind = hero.equippedItems
                            .firstOrNull { it.slot == offer.item.slot }
                            ?.let { ItemDisplayResolver.displayName(it) }
                            ?: offer.currentItemName
                        val offerPctBadge = GearScore.formatGainPercentBadge(
                            resolveUpgradeGainPercent(offer, hero, scorer, currentHit)
                        )
                        HearthItemSummaryRow(
                            name = offer.item.name,
                            slot = offer.item.slot,
                            rarity = offer.item.rarity,
                            subtitle = "Replaces $resolvedReplacedFind",
                            priceCopper = offer.ahPriceCopper,
                            marketLabel = marketShortLabel,
                            quoteAgeLabel = quoteAgeLabel,
                            pointsDeltaLabel = offerPctBadge
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = listOfNotNull(
                                    valueLabel,
                                    if (!isFromFullIndex) "Cached catalog quote" else "Same ranking as Gear"
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Item sheet",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Open item sheet",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onTapCompare(offer) },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("campfire_find_compare_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Compare")
                    }
                    OutlinedButton(
                        onClick = onFindAnother,
                        enabled = totalAvailable > 1,
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("campfire_find_another_btn")
                    ) {
                        Text("Find another")
                    }
                    TextButton(
                        onClick = { onIgnore(offer.item.itemId) },
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .testTag("campfire_find_ignore_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VisibilityOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ignore")
                    }
                }
            } else {
                val emptyText = when {
                    isScanning -> "Checking saved auction gear for ${hero.name}…"
                    totalBeforeIgnore > 0 && ignoredCount > 0 ->
                        "You’ve ignored all $ignoredCount eligible gear finds for ${hero.name}. Other characters are unaffected."
                    isOffline ->
                        "Offline · No cached AH gear upgrades for ${hero.name} on $marketShortLabel yet."
                    else ->
                        "No eligible AH gear upgrades loaded for ${hero.name} yet. Enchants and consumables are excluded."
                }
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("campfire_find_empty_state")
                )
                if (!scanError.isNullOrBlank()) {
                    Text(
                        text = scanError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.maruColors.volatilityAmber
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (ignoredCount > 0) {
                        OutlinedButton(
                            onClick = onClearIgnored,
                            modifier = Modifier.testTag("campfire_find_restore_ignored_btn")
                        ) {
                            Text("Restore ignored ($ignoredCount)")
                        }
                    }
                    if (!isOffline && !isScanning) {
                        Button(
                            onClick = onScanNow,
                            modifier = Modifier.testTag("campfire_find_scan_btn")
                        ) {
                            Text("Scan AH for gear")
                        }
                    }
                    TextButton(onClick = onOpenGearTab) {
                        Text("Open Gear")
                    }
                }
            }
        }
    }
}

@Composable
private fun CampfireAccomplishCard(
    hero: ForeverCharacter,
    summary: CampfireSync?,
    gearMemory: CampfireMemory?,
    hasConfirmedBaseline: Boolean,
    perItemEvaluations: List<Pair<com.example.data.ResolvedGearChange, GearChangeEvaluation>>,
    levelGain: Pair<Int, Int>?,
    professionChanges: List<com.example.data.SketchbookMemoryRecord> = emptyList(),
    marketItems: Map<Int, MarketItemSnapshot>,
    marketFullLabel: String,
    isOffline: Boolean,
    busySyncing: Boolean,
    nowMs: Long,
    onTapGearItem: (EquippedSlotItem, EquippedSlotItem?, GearChangeEvaluation?) -> Unit,
    onTapCompareGear: (EquippedSlotItem, EquippedSlotItem?, GearChangeEvaluation?) -> Unit,
    onOpenCraft: (Int, String, Boolean) -> Unit,
    onSync: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_accomplish_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Confirmed progress · ${hero.name}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val observedTs = gearMemory?.observed?.takeIf { it > 0L } ?: summary?.checked?.takeIf { it > 0L }
                if (observedTs != null) {
                    Text(
                        text = formatRelativeAge(observedTs, nowMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }

            when {
                // Only show gear milestones when the baseline supports it; each item carries its
                // OWN resolved replacement and OWN per-item score (never combined multi-slot totals).
                hasConfirmedBaseline && perItemEvaluations.isNotEmpty() -> {
                    val primaryPair = perItemEvaluations.first()
                    val primaryChange = primaryPair.first
                    val primaryEval = primaryPair.second

                    perItemEvaluations.take(4).forEachIndexed { idx, (change, itemEval) ->
                        val gear = change.incoming
                        val prior = change.outgoing
                        val gearDisplay = ItemDisplayResolver.displayName(gear, marketItems)
                        val priorDisplay = prior?.let { ItemDisplayResolver.displayName(it, marketItems) }
                            ?: "previously unrecorded"
                        val deltaPts = itemEval.primaryVerdict.deltaPoints
                        val ptsPill = deltaPts?.let { "%+.1f pts".format(it) }

                        Surface(
                            onClick = { onTapGearItem(gear, prior, itemEval) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (idx == 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                else MaterialTheme.maruColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(
                                    if (idx == 0) "campfire_accomplish_gear_milestone"
                                    else "campfire_accomplish_gear_milestone_$idx"
                                )
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HearthItemSummaryRow(
                                    name = gearDisplay,
                                    slot = gear.slot,
                                    rarity = gear.rarity,
                                    subtitle = "Replaced $priorDisplay",
                                    pointsDeltaLabel = ptsPill
                                )
                                if (itemEval.unknownRole || itemEval.rolesDisagree) {
                                    Text(
                                        text = "Role note: Healing and Solo damage weights differ on this piece. Open Compare for both.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.maruColors.volatilityAmber
                                    )
                                }
                            }
                        }
                    }

                    if (perItemEvaluations.size > 4) {
                        Text(
                            text = "+${perItemEvaluations.size - 4} more confirmed slot change(s) in this snapshot",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onTapCompareGear(primaryChange.incoming, primaryChange.outgoing, primaryEval) },
                            modifier = Modifier.testTag("campfire_accomplish_compare_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Compare")
                        }
                        TextButton(onClick = { onTapGearItem(primaryChange.incoming, primaryChange.outgoing, primaryEval) }) {
                            Text("Item sheet")
                        }
                    }
                }

                hasConfirmedBaseline && levelGain != null -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.dealGreen.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campfire_accomplish_level_milestone")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Level ${levelGain.first} → ${levelGain.second}",
                                style = MaterialTheme.typography.titleMedium.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.maruColors.dealGreen,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Verified against your prior Armory snapshot for ${hero.name}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                hasConfirmedBaseline && professionChanges.isNotEmpty() -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("campfire_accomplish_profession_milestone")
                    ) {
                        professionChanges.take(3).forEach { mem ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.maruColors.dealGreenContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.maruColors.dealGreen.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = mem.headline,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.maruColors.dealGreen,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = mem.caption,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                !hasConfirmedBaseline -> {
                    val hasCharacterSnapshot = gearMemory != null ||
                        summary?.gear != null ||
                        (summary?.gearObserved ?: 0L) > 0L
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("campfire_accomplish_first_sync")
                    ) {
                        Text(
                            text = if (hasCharacterSnapshot) {
                                "First snapshot saved"
                            } else {
                                "No baseline saved yet"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasCharacterSnapshot) {
                                "Maru saved ${hero.name}’s starting snapshot ($marketFullLabel). Sync again after your next session to verify real gear, level, or profession changes."
                            } else {
                                "Sync once to record ${hero.name}’s starting gear and level. Maru only reports a personal milestone once a baseline exists to compare against."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!isOffline) {
                            OutlinedButton(
                                onClick = onSync,
                                enabled = !busySyncing
                            ) {
                                Text(if (busySyncing) "Checking…" else "Sync & Compare")
                            }
                        }
                    }
                }

                else -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.testTag("campfire_accomplish_quiet")
                    ) {
                        Text(
                            text = "No changes since your last sync.",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val age = summary?.checked?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                            ?: gearMemory?.observed?.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                            ?: "your last snapshot"
                        Text(
                            text = "No confirmed gear, level, or profession changes for ${hero.name} since $age.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        summary?.lines?.firstOrNull()?.takeIf { it.contains("failed", ignoreCase = true) }?.let { note ->
                            Text(
                                text = note,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.volatilityAmber
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CampfireGuildEntryRow(
    summary: com.example.data.CampfireGuildRowSummary,
    onOpenGuild: () -> Unit
) {
    val linesToShow = summary.eventLines.ifEmpty {
        listOf(
            com.example.data.CampfireGuildEventLine(
                headline = summary.subtitle,
                ageLabel = summary.ageLabel,
                detectedAtMillis = 0L
            )
        )
    }
    val accessibilityLabel = buildString {
        append(summary.title)
        if (summary.isManuallySelected) append(", manually selected")
        if (summary.isOffline) append(", offline")
        append(". Guild changes: ")
        append(linesToShow.joinToString("; ") { "${it.headline}, ${it.ageLabel}" })
        if (summary.overflowCount > 0) append(", plus ${summary.overflowCount} more")
        append(". Open Guild.")
    }

    Surface(
        onClick = onOpenGuild,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = accessibilityLabel
            }
            .testTag("campfire_guild_entry_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_guild_entry_header"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = summary.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("campfire_guild_entry_title")
                    )
                    if (summary.isManuallySelected) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.testTag("campfire_guild_manual_badge")
                        ) {
                            Text(
                                text = "Manual",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (summary.isOffline) {
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.testTag("campfire_guild_offline_badge")
                        ) {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                linesToShow.forEachIndexed { idx, event ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("campfire_guild_event_row_$idx"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = event.headline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(
                                    if (idx == 0) "campfire_guild_entry_subtitle"
                                    else "campfire_guild_event_headline_$idx"
                                )
                        )
                        Text(
                            text = event.ageLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.testTag(
                                if (idx == 0) "campfire_guild_entry_age"
                                else "campfire_guild_event_age_$idx"
                            )
                        )
                    }
                }
                if (summary.overflowCount > 0) {
                    Text(
                        text = "+${summary.overflowCount} more",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_guild_event_overflow")
                    )
                }
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

internal fun resolveCampfireGuildPillStatusLabel(
    isSyncing: Boolean,
    unreadCount: Int,
    lastGuildSyncMs: Long?,
    nowMs: Long
): String = when {
    isSyncing -> "Syncing…"
    unreadCount > 0 -> "$unreadCount new"
    lastGuildSyncMs == null -> "Not synced"
    nowMs - lastGuildSyncMs > 15 * 60_000L -> "Synced ${formatRelativeAge(lastGuildSyncMs, nowMs)}"
    else -> "All caught up"
}

internal fun resolveCampfireHeaderFreshnessLabel(
    busySyncing: Boolean,
    headerSyncProgressLabel: String,
    syncScopeLabel: String,
    hasArmoryLink: Boolean,
    hasGuildToSync: Boolean,
    characterSyncMs: Long?,
    guildSyncMs: Long?,
    ahSyncMs: Long?,
    isOffline: Boolean,
    nowMs: Long
): String {
    if (busySyncing) return headerSyncProgressLabel

    val scopes = buildList {
        if (hasArmoryLink) add("Character" to characterSyncMs?.takeIf { it > 0L })
        if (hasGuildToSync) add("Guild" to guildSyncMs?.takeIf { it > 0L })
        add("AH" to ahSyncMs?.takeIf { it > 0L })
    }
    val synced = scopes.mapNotNull { (label, ts) -> ts?.let { label to it } }
    if (synced.isEmpty()) return "$syncScopeLabel · Saved locally"

    val missing = scopes.filter { it.second == null }.map { it.first }
    val oldestMs = synced.minOf { it.second }
    val newestMs = synced.maxOf { it.second }
    val aligned = missing.isEmpty() && (synced.size == 1 || newestMs - oldestMs <= 15 * 60_000L)

    if (aligned) {
        val age = formatRelativeAge(oldestMs, nowMs)
        return if (isOffline) "$syncScopeLabel · Offline · $age" else "$syncScopeLabel · Synced $age"
    }

    val parts = buildList {
        if (isOffline) add("Offline")
        scopes.forEach { (label, ts) ->
            if (ts != null) add("$label ${formatRelativeAge(ts, nowMs)}")
            else add("$label unsynced")
        }
    }
    return parts.joinToString(" · ")
}

@Composable
private fun CampfireGuildCaughtUpPill(
    guildName: String,
    statusLabel: String,
    isManuallySelected: Boolean,
    onOpenGuild: () -> Unit
) {
    val accessibilityLabel = buildString {
        append(guildName)
        if (isManuallySelected) append(", manually selected")
        append(", $statusLabel. Open Guild.")
    }
    Surface(
        onClick = onOpenGuild,
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = accessibilityLabel
            }
            .testTag("campfire_guild_caught_up_pill")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Groups,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = guildName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("campfire_guild_caught_up_title")
            )
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.mutedText,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.testTag("campfire_guild_caught_up_label")
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun CampfireSyncAllPillButton(
    busySyncing: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotationDeg = if (busySyncing && !reducedMotion && !LocalInspectionMode.current) {
        val transition = rememberInfiniteTransition(label = "campfire_sync_all_spin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "campfire_sync_all_rotation"
        )
        angle
    } else {
        0f
    }

    val containerColor = if (busySyncing) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    Surface(
        onClick = onClick,
        enabled = !busySyncing,
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (busySyncing) 0.35f else 0.55f)),
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                role = Role.Button
                contentDescription = "Sync Character, Guild & AH"
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = rotationDeg }
            )
            Text(
                text = "Sync All",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun CampfireHearthSnapshotCard(
    uiState: MaruUiState,
    activeHero: ForeverCharacter?,
    topFind: UpgradeCandidateResult?,
    totalFinds: Int,
    levelGain: Pair<Int, Int>?,
    gearChangeCount: Int,
    hasConfirmedBaseline: Boolean,
    marketShortLabel: String,
    quoteAgeLabel: String?,
    scorer: GearScore? = null,
    currentHit: Double? = null,
    onOpenFind: () -> Unit,
    onTapTopFind: (UpgradeCandidateResult) -> Unit,
    onOpenAccomplishments: () -> Unit
) {

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_hearth_snapshot")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HEARTH SNAPSHOT",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = listOfNotNull(
                        marketShortLabel.takeIf { it.isNotBlank() },
                        quoteAgeLabel
                    ).joinToString(" · ").ifBlank { "Offline ledger" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 1. Top verified AH find
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        if (topFind != null) onTapTopFind(topFind) else onOpenFind()
                    }
                    .padding(vertical = 4.dp)
                    .testTag("campfire_snapshot_top_find"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Explore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                if (topFind != null) {
                    val replacedName = activeHero?.equippedItems
                        ?.firstOrNull { it.slot == topFind.item.slot }
                        ?.let { ItemDisplayResolver.displayName(it, uiState.marketItems) }
                        ?: topFind.currentItemName
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = topFind.item.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = topFind.item.rarity.color,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val countNote = if (totalFinds > 1) " · $totalFinds verified finds" else ""
                        Text(
                            text = "${topFind.item.slot.label} · Replaces $replacedName$countNote",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        val topFindPctBadge = GearScore.formatGainPercentBadge(
                            resolveUpgradeGainPercent(topFind, activeHero, scorer, currentHit)
                        )
                        Text(
                            text = topFindPctBadge,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.maruColors.dealGreen,
                            fontWeight = FontWeight.Bold,
                            fontFamily = maruTabularFontFamily(),
                            modifier = Modifier.testTag("campfire_snapshot_top_find_badge")
                        )
                        topFind.ahPriceCopper?.let { copper ->
                            Text(
                                text = formatGoldCompact(copper),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = maruTabularFontFamily()
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Top verified AH deal",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                uiState.isScanningAhUpgrades -> "Checking saved auction snapshot…"
                                activeHero != null -> "No verified AH upgrades yet · tap to scan ${activeHero.name}"
                                else -> "Add a character to check verified AH upgrades"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Open AH finds",
                    tint = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

            // 2. Accomplishments summary
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onOpenAccomplishments() }
                    .padding(vertical = 4.dp)
                    .testTag("campfire_snapshot_accomplishments"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "What you accomplished",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val gainedLevels = levelGain?.let { (before, after) -> (after - before).coerceAtLeast(0) } ?: 0
                    val summary = when {
                        activeHero == null -> "Add a character to track level-ups and gear changes."
                        !hasConfirmedBaseline -> "Baseline saved at Lv ${activeHero.level} · sync again later to see progress."
                        gainedLevels > 0 || gearChangeCount > 0 -> buildList {
                            if (gainedLevels > 0) add("+$gainedLevels ${if (gainedLevels == 1) "level" else "levels"}")
                            if (gearChangeCount > 0) add("$gearChangeCount ${if (gearChangeCount == 1) "gear change" else "gear changes"}")
                        }.joinToString(" · ") + " since your last check"
                        else -> "Steady at Lv ${activeHero.level} · no changes since your last Armory sync."
                    }
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Filled.ChevronRight,
                    contentDescription = "Open accomplishments",
                    tint = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private class CampfireAmbientStates(
    val hearthPulse: State<Float>,
    val emberProgress: State<Float>,
    val keepsakePhase: State<Float>,
    val breathPhase: State<Float>,
    val idleBlink: State<Float>
)

@Composable
private fun rememberCampfireAmbientStates(enabled: Boolean): CampfireAmbientStates? {
    if (!enabled) return null
    val transition = rememberInfiniteTransition(label = "campfire_ambient")
    val hearthPulse = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hearth_pulse"
    )
    val emberProgress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ember_drift"
    )
    val keepsakePhase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "keepsake_micro_life"
    )
    val breathPhase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "maru_breath"
    )
    val idleBlink = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 7800
                0f at 0
                0f at 7520
                1f at 7560
                1f at 7740
                0f at 7800
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "maru_idle_blink"
    )
    return remember {
        CampfireAmbientStates(
            hearthPulse = hearthPulse,
            emberProgress = emberProgress,
            keepsakePhase = keepsakePhase,
            breathPhase = breathPhase,
            idleBlink = idleBlink
        )
    }
}

private data class HearthEmberSpec(
    val xFraction: Float,
    val yStartFraction: Float,
    val yRiseFraction: Float,
    val phaseOffset: Float,
    val radiusDp: Float,
    val swayAmplitudeDp: Float
)

private val HEARTH_EMBER_SPECS = listOf(
    HearthEmberSpec(0.16f, 0.62f, 0.44f, 0.05f, 1.8f, 5.5f),
    HearthEmberSpec(0.21f, 0.58f, 0.40f, 0.22f, 1.3f, 4.0f),
    HearthEmberSpec(0.27f, 0.64f, 0.46f, 0.37f, 1.6f, 6.0f),
    HearthEmberSpec(0.33f, 0.59f, 0.39f, 0.51f, 1.2f, 4.5f),
    HearthEmberSpec(0.19f, 0.65f, 0.43f, 0.68f, 1.5f, 5.0f),
    HearthEmberSpec(0.30f, 0.61f, 0.42f, 0.81f, 1.9f, 6.5f),
    HearthEmberSpec(0.24f, 0.56f, 0.38f, 0.93f, 1.3f, 3.5f)
)

@Composable
private fun CampfireHearthGlowAndEmbersOverlay(
    ambientStates: CampfireAmbientStates?,
    isFallbackPortraitLayout: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pulse = ambientStates?.hearthPulse?.value ?: 0.5f

        // 1. Warm hearth fireplace pulse
        val hearthCenter = Offset(
            x = w * if (isFallbackPortraitLayout) 0.20f else 0.25f,
            y = h * 0.43f
        )
        val hearthRadius = (w * 0.34f) * (0.94f + 0.12f * pulse)
        val hearthAlpha = 0.085f + 0.065f * pulse
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFA548).copy(alpha = hearthAlpha),
                    Color(0xFFE0641C).copy(alpha = hearthAlpha * 0.48f),
                    Color.Transparent
                ),
                center = hearthCenter,
                radius = hearthRadius
            ),
            radius = hearthRadius,
            center = hearthCenter
        )

        // 2. Warm tabletop lantern pulse
        val lanternCenter = Offset(
            x = w * if (isFallbackPortraitLayout) 0.84f else 0.13f,
            y = h * if (isFallbackPortraitLayout) 0.62f else 0.68f
        )
        val lanternRadius = (w * 0.20f) * (0.95f + 0.10f * (1f - pulse))
        val lanternAlpha = 0.06f + 0.05f * (1f - pulse)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFCC70).copy(alpha = lanternAlpha),
                    Color.Transparent
                ),
                center = lanternCenter,
                radius = lanternRadius
            ),
            radius = lanternRadius,
            center = lanternCenter
        )

        // 3. Sparse slow-drifting warm embers (only when ambient motion is active)
        val emberBase = ambientStates?.emberProgress?.value ?: return@Canvas
        val emberColor = Color(0xFFFFC164)
        val emberHaloColor = Color(0xFFFF8830)
        HEARTH_EMBER_SPECS.forEach { spec ->
            val t = (emberBase + spec.phaseOffset) % 1f
            val fade = sin(t * PI.toFloat()).coerceIn(0f, 1f)
            val baseX = w * (if (isFallbackPortraitLayout) spec.xFraction * 0.82f else spec.xFraction)
            val swayPx = spec.swayAmplitudeDp.dp.toPx() * sin((t * 2f + spec.phaseOffset) * 2f * PI.toFloat())
            val y = h * (spec.yStartFraction - spec.yRiseFraction * t)
            val rPx = spec.radiusDp.dp.toPx()
            val pos = Offset(baseX + swayPx, y)
            drawCircle(
                color = emberHaloColor.copy(alpha = 0.24f * fade),
                radius = rPx * 2.2f,
                center = pos
            )
            drawCircle(
                color = emberColor.copy(alpha = 0.72f * fade),
                radius = rPx,
                center = pos
            )
        }
    }
}

/**
 * Subtle 9-class environmental accents for the `Quiet Sleep` (`quiet_sleep` / `quiet_peek`) scene:
 * 1. An 8% alpha radial hearth glow near the fireplace embers tinted with the active WoW class color.
 * 2. The exact-canvas (1280x714) left-hearth class prop overlay aligned identically to the base
 *    sleeping illustration, leaving sleeping Maru and the right keepsake table untouched.
 */
@Composable
private fun QuietSleepClassEnvironmentalAccents(
    activeClass: com.example.domain.WowClass?,
    reducedMotion: Boolean
) {
    if (activeClass == null) return
    val accentColor = activeClass.color
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .testTag("campfire_quiet_class_hearth_glow_${activeClass.name.lowercase()}")
    ) {
        val w = size.width
        val h = size.height
        val emberCenter = Offset(w * 0.42f, h * 0.44f)
        val glowRadius = maxOf(w, h) * 0.34f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.08f),
                    accentColor.copy(alpha = 0.03f),
                    Color.Transparent
                ),
                center = emberCenter,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = emberCenter
        )
    }
    AnimatedContent(
        targetState = activeClass,
        transitionSpec = {
            if (reducedMotion) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                fadeIn(tween(240)) togetherWith fadeOut(tween(180))
            }
        },
        modifier = Modifier.fillMaxSize(),
        label = "quiet_hearth_class_prop_overlay"
    ) { wowClass ->
        Image(
            painter = painterResource(MaruMascotResolver.quietSleepClassOverlayRes(wowClass)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .testTag("campfire_quiet_class_overlay_${wowClass.name.lowercase()}")
        )
    }
}

/**
 * Transient ~900ms sleepy blink / drowsy "zZ" overlay shown when tapping Maru in Quiet Sleep.
 * Uses pure Canvas vector paths (no captions or wake triggers) and adapts to container bounds.
 */
@Composable
private fun CampfireSleepyBlinkOverlay(
    progress: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val warmCream = Color(0xFFFFE7B8)
    val warmAmber = Color(0xFFFFB74D)
    val p = progress.coerceIn(0f, 1f)
    val envelope = if (reducedMotion) 0.78f else sin(p * PI).toFloat().coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || envelope <= 0.01f) return@Canvas

        // Soft drowsy firelight halo centered on Maru's resting spot
        val haloCenter = Offset(w * 0.50f, h * 0.58f)
        val haloRadius = maxOf(w, h) * 0.30f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmAmber.copy(alpha = 0.16f * envelope),
                    warmCream.copy(alpha = 0.05f * envelope),
                    Color.Transparent
                ),
                center = haloCenter,
                radius = haloRadius
            ),
            radius = haloRadius,
            center = haloCenter
        )

        // Two gentle rising "z" / "Z" drowsy wisps above Maru (vector strokes, zero text clutter)
        fun drawSleepZ(cx: Float, cy: Float, zSize: Float, alpha: Float) {
            if (alpha <= 0.02f) return
            val path = Path().apply {
                moveTo(cx - zSize * 0.45f, cy - zSize * 0.42f)
                lineTo(cx + zSize * 0.45f, cy - zSize * 0.42f)
                lineTo(cx - zSize * 0.45f, cy + zSize * 0.42f)
                lineTo(cx + zSize * 0.45f, cy + zSize * 0.42f)
            }
            drawPath(
                path = path,
                color = warmCream.copy(alpha = alpha),
                style = Stroke(
                    width = (zSize * 0.16f).coerceAtLeast(1.8f),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        val unit = minOf(w, h)
        val drift1 = if (reducedMotion) 0.35f else p
        val drift2 = if (reducedMotion) 0.55f else ((p - 0.16f) / 0.84f).coerceIn(0f, 1f)
        val alpha1 = if (reducedMotion) 0.72f else sin(drift1 * PI).toFloat().coerceIn(0f, 1f) * 0.82f
        val alpha2 = if (reducedMotion) 0.56f else sin(drift2 * PI).toFloat().coerceIn(0f, 1f) * 0.70f

        drawSleepZ(
            cx = w * (0.56f + 0.03f * drift1),
            cy = h * (0.40f - 0.14f * drift1),
            zSize = unit * 0.068f,
            alpha = alpha1
        )
        drawSleepZ(
            cx = w * (0.61f + 0.04f * drift2),
            cy = h * (0.31f - 0.15f * drift2),
            zSize = unit * 0.092f,
            alpha = alpha2
        )
    }
}

/**
 * Transient ~800ms happy perk / golden hearth-spark particle burst shown when tapping Maru
 * while he is awake in his active 9-class Campfire scene.
 */
@Composable
private fun CampfireAwakeSparkOverlay(
    progress: Float,
    accentColor: Color,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val goldCore = Color(0xFFFFE082)
    val emberOrange = Color(0xFFFFA726)
    val p = progress.coerceIn(0f, 1f)
    val envelope = if (reducedMotion) 0.82f else sin(p * PI).toFloat().coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || envelope <= 0.01f) return@Canvas

        val unit = minOf(w, h)

        // Warm golden perk halo around Maru's head
        val glowCenter = Offset(w * 0.50f, h * 0.42f)
        val glowRadius = maxOf(w, h) * (0.24f + 0.08f * p)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    goldCore.copy(alpha = 0.22f * envelope),
                    accentColor.copy(alpha = 0.10f * envelope),
                    Color.Transparent
                ),
                center = glowCenter,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = glowCenter
        )

        // 4-point hearth spark star helper
        fun drawSparkStar(cx: Float, cy: Float, r: Float, color: Color, alpha: Float) {
            if (alpha <= 0.02f || r <= 0.5f) return
            val inner = r * 0.32f
            val path = Path().apply {
                moveTo(cx, cy - r)
                lineTo(cx + inner, cy - inner)
                lineTo(cx + r, cy)
                lineTo(cx + inner, cy + inner)
                lineTo(cx, cy + r)
                lineTo(cx - inner, cy + inner)
                lineTo(cx - r, cy)
                lineTo(cx - inner, cy - inner)
                close()
            }
            drawPath(path = path, color = color.copy(alpha = alpha))
        }

        // Tiny warm hearth-heart rising gently above Maru's crown
        val heartT = if (reducedMotion) 0.35f else p
        val heartAlpha = (if (reducedMotion) 0.80f else sin(heartT * PI).toFloat().coerceIn(0f, 1f)) * 0.90f
        if (heartAlpha > 0.02f) {
            val hx = w * 0.50f
            val hy = h * (0.34f - 0.18f * heartT)
            val hs = unit * (0.045f + 0.014f * (1f - heartT))
            val heartPath = Path().apply {
                moveTo(hx, hy + hs * 0.72f)
                cubicTo(hx - hs * 1.15f, hy + hs * 0.05f, hx - hs * 0.85f, hy - hs * 0.95f, hx, hy - hs * 0.28f)
                cubicTo(hx + hs * 0.85f, hy - hs * 0.95f, hx + hs * 1.15f, hy + hs * 0.05f, hx, hy + hs * 0.72f)
                close()
            }
            drawPath(path = heartPath, color = goldCore.copy(alpha = heartAlpha))
        }

        // Seven golden/ember hearth-spark particles arcing upward around Maru
        val sparks = listOf(
            Triple(0.36f, -0.05f, 0.036f),
            Triple(0.42f, -0.03f, 0.028f),
            Triple(0.46f, -0.01f, 0.022f),
            Triple(0.54f, 0.01f, 0.024f),
            Triple(0.58f, 0.03f, 0.032f),
            Triple(0.64f, 0.05f, 0.030f),
            Triple(0.50f, 0.00f, 0.026f)
        )
        sparks.forEachIndexed { idx, (baseX, dx, sizeFrac) ->
            val phaseOffset = (idx % 3) * 0.07f
            val localP = if (reducedMotion) 0.42f else ((p - phaseOffset) / (1f - phaseOffset)).coerceIn(0f, 1f)
            val sparkAlpha = if (reducedMotion) 0.76f else sin(localP * PI).toFloat().coerceIn(0f, 1f) * 0.92f
            val sx = w * (baseX + dx * localP)
            val sy = h * (0.46f - (0.24f + (idx % 3) * 0.05f) * localP)
            val sparkColor = when (idx % 3) {
                0 -> goldCore
                1 -> emberOrange
                else -> accentColor
            }
            if (idx % 2 == 0) {
                drawSparkStar(sx, sy, unit * sizeFrac, sparkColor, sparkAlpha)
            } else {
                drawCircle(
                    color = sparkColor.copy(alpha = sparkAlpha),
                    radius = unit * sizeFrac * 0.55f,
                    center = Offset(sx, sy)
                )
            }
        }
    }
}



