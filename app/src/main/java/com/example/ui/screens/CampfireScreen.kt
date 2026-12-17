package com.example.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.disabled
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
import com.example.data.JournalatorItemMilestone
import com.example.data.JournalatorStatsSnapshot
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingSelector
import com.example.data.SavedVariablesFormat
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
import com.example.domain.deriveCampfireConnectivityStatus
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.components.CampfireAtmosphericPropEffects
import com.example.ui.components.CampfireHearthPropTouchLayer
import com.example.ui.components.CampfireMaruMood
import com.example.ui.components.HearthHeroReactionState
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.components.HearthMetaPill
import com.example.ui.components.HearthPropMemoryNote
import com.example.ui.components.HearthScanProgressArc
import com.example.ui.components.HearthSceneProp
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.WarmHearthAmber
import com.example.ui.components.buildEquippedItemSheetData
import com.example.ui.components.buildImmutableSketchComparisonSheetData
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.deriveCampfireMaruMood
import com.example.ui.components.rememberHearthFlareStrength
import com.example.ui.components.rememberHearthHeroReactionState
import com.example.ui.components.resolveHearthPropMemoryNote
import com.example.ui.theme.AmberHighlight
import com.example.ui.theme.DealEmerald
import com.example.ui.theme.ShibaGingerGold
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors
import com.example.ui.theme.wowClassBorderAccent
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

enum class CampfirePromptMode {
    FIND_SOMETHING,
    ACCOMPLISHMENTS
}

internal fun isSystemReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
}.getOrDefault(false)

internal fun isDeviceOfflineNow(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return@runCatching false
    val active = cm.activeNetwork ?: return@runCatching true
    val caps = cm.getNetworkCapabilities(active) ?: return@runCatching true
    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)

@Composable
internal fun rememberIsDeviceOffline(context: Context): Boolean {
    if (LocalInspectionMode.current) return false

    var offline by remember(context) { mutableStateOf(isDeviceOfflineNow(context)) }
    DisposableEffect(context) {
        val cm = runCatching {
            context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        val mainHandler = Handler(Looper.getMainLooper())
        fun updateOffline(next: Boolean) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                offline = next
            } else {
                mainHandler.post { offline = next }
            }
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                updateOffline(isDeviceOfflineNow(context))
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                updateOffline(!networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET))
            }

            override fun onLost(network: Network) {
                updateOffline(isDeviceOfflineNow(context))
            }

            override fun onUnavailable() {
                updateOffline(true)
            }
        }
        val registered = if (cm != null) {
            runCatching {
                cm.registerDefaultNetworkCallback(callback)
                true
            }.getOrDefault(false)
        } else false
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            if (registered && cm != null) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }
    return offline
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
    onOpenWatchItem: (Int?) -> Unit = { onOpenGold(MakeGoldSegment.WATCH) },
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
    onLinkLuaFiles: (() -> Unit)? = null,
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
        uiState.marketRadarSummary,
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
            latestNewAhUpgradeMs = uiState.latestNewAhUpgradeMs,
            watchAlertSummary = uiState.marketRadarSummary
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
    val activeSyndicator = uiState.activeSyndicatorSnapshot
    val activePoise = uiState.activePoiseSnapshot
    val activeProf = uiState.activeProfessionProfile
    val hasExistingLuaBaseline = activeSyndicator != null ||
        activePoise != null ||
        uiState.journalatorStatsSnapshot != null ||
        activeProf?.knownRecipeIds?.isNotEmpty() == true ||
        uiState.linkedLuaFiles.any { it.lastSyncedAtMs != null }
    val syndicatorMailQty = activeSyndicator?.mailByItemId?.values?.sum() ?: 0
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
                    luaOutcome = summary?.luaOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
                    hasExistingLuaBaseline = hasExistingLuaBaseline,
                    hasSyncedSyndicator = activeSyndicator != null,
                    syndicatorMailItemCount = syndicatorMailQty,
                    syndicatorMoneyCopper = activeSyndicator?.moneyCopper,
                    poiseScale = activePoise?.scale,
                    hasSyncedTrainerSpells = activeProf?.knownRecipeIds?.isNotEmpty() == true,
                    memory = uiState.maruGreetingHistory,
                    visitSeed = "$charKey|visit|$currentNowMs|${token.orEmpty()}"
                )
                val canUseSyncGreeting = !token.isNullOrBlank() &&
                    summary?.hasNewResult != true &&
                    summary?.armoryOutcome != SyncSourceOutcome.FAILED &&
                    summary?.armoryOutcome != SyncSourceOutcome.INCOMPLETE &&
                    summary?.luaOutcome != SyncSourceOutcome.FAILED
                val syncSelection = if (canUseSyncGreeting) {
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
        val eligibleSyncSummary = summary != null &&
            !summary.hasNewResult &&
            summary.armoryOutcome != SyncSourceOutcome.FAILED &&
            summary.armoryOutcome != SyncSourceOutcome.INCOMPLETE &&
            summary.luaOutcome != SyncSourceOutcome.FAILED &&
            (summary.armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED ||
                summary.luaOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED)
        if (!isEligibleForQuietGreeting || activeHero == null || charKey == null || token.isNullOrBlank()) {
            null
        } else if (existing?.appliedSyncToken != null) {
            // Deliberate sync replaces an ambient welcome at most once per visit.
            null
        } else if (eligibleSyncSummary && summary != null) {
            val hasExistingBaseline = activeBaseline != null || gearMemory != null || summary.gear != null
            val ctx = MaruGreetingContext(
                activeHero = activeHero,
                armoryOutcome = summary.armoryOutcome,
                hasExistingBaseline = hasExistingBaseline,
                luaOutcome = summary.luaOutcome,
                hasExistingLuaBaseline = hasExistingLuaBaseline,
                hasSyncedSyndicator = activeSyndicator != null,
                syndicatorMailItemCount = syndicatorMailQty,
                syndicatorMoneyCopper = activeSyndicator?.moneyCopper,
                poiseScale = activePoise?.scale,
                hasSyncedTrainerSpells = activeProf?.knownRecipeIds?.isNotEmpty() == true,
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
    val connectivityStatus = deriveCampfireConnectivityStatus(
        deviceOffline = deviceOffline,
        isOfflineOverride = isOfflineOverride,
        isLiveMarketApi = uiState.isLiveMarketApi,
        marketLastSyncedMs = uiState.marketLastSyncedMs,
        ahUpgradeScanRefreshFailed = uiState.ahUpgradeScan?.refreshFailed == true,
        lastSyncCheckedMs = summary?.checked ?: 0L,
        lastSyncHadMarketFailure = summary?.marketOutcome == SyncSourceOutcome.FAILED ||
            summary?.lines?.any { it.contains("AH failed", ignoreCase = true) || it.contains("Refresh failed", ignoreCase = true) } == true,
        lastSyncHadArmoryFailure = summary?.armoryOutcome == SyncSourceOutcome.FAILED ||
            summary?.armoryOutcome == SyncSourceOutcome.INCOMPLETE ||
            summary?.lines?.any { it.contains("Armory failed", ignoreCase = true) } == true
    )
    val isOffline = connectivityStatus.isDeviceOffline
    val isMarketCachedOrStale = connectivityStatus.isMarketCachedOrStale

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

    val scanObservedMsForHero = uiState.ahUpgradeScan?.observed?.takeIf { it > 0L }
        ?: uiState.marketLastSyncedMs.takeIf { it > 0L }
    val busySyncing = activeHero != null && (
        uiState.syncKey == CampfireMemory.key(activeHero) ||
            uiState.isRefreshingSavedArmory ||
            uiState.isSyncingLinkedLuaFiles ||
            (guildSelection.resolvedGuild != null && uiState.syncingGuildKey == guildSelection.resolvedGuild.guildKey)
        )
    val characterSyncObservedMs = maxOf(
        linkedArmoryForHero?.lastSuccessfulImportMs ?: 0L,
        summary?.gearObserved ?: 0L,
        uiState.campfireMemory?.observed ?: 0L
    ).takeIf { it > 0L }
    val guildSyncObservedMs = guildSelection.resolvedGuild?.lastCheckedAtEpochMs?.takeIf { it > 0L }
    val luaSyncObservedMs = uiState.linkedLuaFiles.mapNotNull { it.lastSyncedAtMs }.maxOrNull()?.takeIf { it > 0L }
    val ahSyncObservedMs = maxOf(
        scanObservedMsForHero ?: 0L,
        summary?.marketTime ?: 0L
    ).takeIf { it > 0L }

    // State-specific Maru tap, petting, sync-flare & prop reactions stored in @Stable holder
    // outside CampfireScreen so K2 FIR DFA stays fast and clean across recompositions.
    val latestSyncTimestampMs = maxOf(
        uiState.linkedLuaFiles.mapNotNull { it.lastSyncedAtMs }.maxOrNull() ?: 0L,
        summary?.checked ?: 0L,
        characterSyncObservedMs ?: 0L,
        guildSyncObservedMs ?: 0L,
        ahSyncObservedMs ?: 0L
    ).takeIf { it > 0L }
    val hearthReaction = rememberHearthHeroReactionState(
        heroId = activeHero?.id,
        reducedMotion = reducedMotion,
        isQuietSleepMode = isQuietSleepMode,
        initialBlinkPreview = initialBlinkPreview,
        latestSyncTimestampMs = latestSyncTimestampMs,
        busySyncing = busySyncing
    )
    val maruMood = deriveCampfireMaruMood(
        nowMs = currentNowMs,
        lastSyncMs = latestSyncTimestampMs,
        isQuietSleepMode = isQuietSleepMode,
        isPetting = hearthReaction.isLongPressPetting
    )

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
        when {
            isOffline -> "Offline · ${formatRelativeAge(ts, currentNowMs)}"
            isMarketCachedOrStale -> "Cached · ${formatRelativeAge(ts, currentNowMs)}"
            else -> formatRelativeAge(ts, currentNowMs)
        }
    }
    val activeSaved = remember(activeHero, uiState.savedArmoryProfile) {
        activeHero?.let { matchingScoreProfile(it, uiState.savedArmoryProfile) }
    }
    val activeScorer = remember(activeHero, uiState.simConfig, activeSaved, uiState.activePlayIntent, uiState.activePoiseSnapshot) {
        activeHero?.let { gearScoreFor(it, uiState.simConfig, activeSaved, uiState.activePlayIntent, uiState.activePoiseSnapshot) }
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
    val hasLuaFilesToSync = uiState.linkedLuaFiles.isNotEmpty()
    val scopesForLabel = buildList {
        if (hasArmoryLink) add("Character")
        if (hasGuildToSync) add("Guild")
        if (hasLuaFilesToSync) add("Lua")
        add("AH")
    }
    val syncScopeLabel = when (scopesForLabel.size) {
        1 -> scopesForLabel.single()
        else -> scopesForLabel.dropLast(1).joinToString(", ") + " & " + scopesForLabel.last()
    }
    val headerSyncProgressLabel = uiState.activeSyncStep?.takeIf { it.isNotBlank() }
        ?: "Syncing $syncScopeLabel…"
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
        nowMs = currentNowMs,
        hasLuaFilesToSync = hasLuaFilesToSync,
        luaSyncMs = luaSyncObservedMs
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
            val hasActiveArrivalHighlight = arrivalVerdict.kind != HearthArrivalKind.FIRST_MEETING &&
                !arrivalVerdict.isQuietCaptionFree
            val hasNonCraftSyncResult = summary?.hasNewResult == true &&
                summary.destinationKind != CampfireDestinationKind.VIEW_CRAFT
            val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
            val heroClassBorderAccent = activeHero?.wowClass?.let { wowClassBorderAccent(it, isDarkSurface) }
            val heroCardBorderColor = when {
                heroClassBorderAccent != null && (hasActiveArrivalHighlight || hasNonCraftSyncResult) ->
                    heroClassBorderAccent.copy(alpha = 0.82f)
                heroClassBorderAccent != null ->
                    heroClassBorderAccent.copy(alpha = 0.50f)
                hasActiveArrivalHighlight || hasNonCraftSyncResult ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else -> MaterialTheme.maruColors.cardBorder
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = if (hasActiveArrivalHighlight || hasNonCraftSyncResult) 1.5.dp else 1.25.dp,
                    color = heroCardBorderColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("campfire_hero_card")
            ) {
                Column {
                    CampfireHearthHeroArtworkSection(
                        activeHero = activeHero,
                        mascot = mascot,
                        isQuietSleepMode = isQuietSleepMode,
                        reducedMotion = reducedMotion,
                        maruMood = maruMood,
                        unlockedKeepsakeKinds = unlockedKeepsakeKinds,
                        heroClassBorderAccent = heroClassBorderAccent,
                        isOffline = isOffline,
                        gearMemory = gearMemory,
                        activeHeroKeepsakes = activeHeroKeepsakes,
                        currentNowMs = currentNowMs,
                        hearthReaction = hearthReaction
                    )

                    val quietGreetingText = activeQuietGreetingPin
                        ?.takeUnless { it.selection.isSilence }
                        ?.selection
                        ?.text
                        ?.takeIf { it.isNotBlank() }

                    // Dedicated readable character identity surface BELOW the artwork + above-the-fold Hearth Sync button
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 14.dp,
                                top = 12.dp,
                                bottom = if (arrivalVerdict.isQuietCaptionFree && quietGreetingText == null) 12.dp else 6.dp
                            )
                    ) {
                        val density = LocalDensity.current
                        val stackSyncBelow = maxWidth < 332.dp || density.fontScale >= 1.2f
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
                        val statusColor = if (busySyncing) {
                            if (isDarkSurface) AmberHighlight else Color(0xFFA8540D)
                        } else {
                            MaterialTheme.maruColors.mutedText
                        }

                        val identityColumn: @Composable (Modifier) -> Unit = { colModifier ->
                            Column(
                                modifier = colModifier,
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
                                        color = statusColor,
                                        fontWeight = if (busySyncing) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("campfire_header_sync_status")
                                    )
                                }
                            }
                        }

                        if (stackSyncBelow) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                identityColumn(Modifier.fillMaxWidth())
                                if (activeHero != null) {
                                    CampfireSyncAllPillButton(
                                        busySyncing = busySyncing,
                                        reducedMotion = reducedMotion,
                                        syncScopeLabel = syncScopeLabel,
                                        showSuccessOnComplete = !isOffline,
                                        heroKey = activeHero.id,
                                        fillMaxWidth = true,
                                        onClick = {
                                            hearthReaction.onSyncRequested(isQuietSleepMode, reducedMotion)
                                            onSync()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("campfire_header_sync_all")
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                identityColumn(Modifier.weight(1f))
                                if (activeHero != null) {
                                    CampfireSyncAllPillButton(
                                        busySyncing = busySyncing,
                                        reducedMotion = reducedMotion,
                                        syncScopeLabel = syncScopeLabel,
                                        showSuccessOnComplete = !isOffline,
                                        heroKey = activeHero.id,
                                        fillMaxWidth = false,
                                        onClick = {
                                            hearthReaction.onSyncRequested(isQuietSleepMode, reducedMotion)
                                            onSync()
                                        },
                                        modifier = Modifier.testTag("campfire_header_sync_all")
                                    )
                                }
                            }
                        }
                    }

                    when {
                        arrivalVerdict.isQuietCaptionFree -> {
                            if (quietGreetingText != null) {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("campfire_quiet_greeting")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = quietGreetingText,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(vertical = 3.dp)
                                                    .testTag("campfire_quiet_greeting_text")
                                            )
                                            TextButton(
                                                onClick = {
                                                    unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                                                    sketchbookOpen = true
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                modifier = Modifier.testTag("campfire_quiet_open_sketchbook")
                                            ) {
                                                Text(
                                                    text = "Open Sketchbook",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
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
                                        if (arrivalVerdict.kind == HearthArrivalKind.WATCH_PRICE_SWING) {
                                            Text(
                                                text = "Watched market move",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.testTag("campfire_watch_swing_badge")
                                            )
                                        }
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

                                                    HearthArrivalKind.WATCH_PRICE_SWING -> {
                                                        onOpenWatchItem(arrivalVerdict.watchAlert?.itemId)
                                                    }

                                                    HearthArrivalKind.BANK_INSIGHT -> {
                                                        onOpenGold(MakeGoldSegment.PROFESSIONS)
                                                    }

                                                    HearthArrivalKind.LUA_PROGRESS -> when (summary?.destinationKind) {
                                                        CampfireDestinationKind.VIEW_GEAR -> onNavigateTab(MaruTab.SIM)
                                                        CampfireDestinationKind.VIEW_CRAFT -> onOpenGold(MakeGoldSegment.CRAFT)
                                                        CampfireDestinationKind.VIEW_GOLD -> onOpenGold(MakeGoldSegment.PROFESSIONS)
                                                        CampfireDestinationKind.NONE, null -> {
                                                            unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                                                            sketchbookOpen = true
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
                            // First meeting (no baseline yet): preserve initial onboarding/sync prompt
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
                                    nowMs = currentNowMs,
                                    ahSupersededAfterSyncFailure = connectivityStatus.ahSupersededAfterSyncFailure
                                )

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
                                                ObservationActionKind.SYNC_COMPARE -> {
                                                    hearthReaction.onSyncRequested(isQuietSleepMode, reducedMotion)
                                                    onSync()
                                                }
                                                ObservationActionKind.OPEN_FIND -> {
                                                    activePrompt = CampfirePromptMode.FIND_SOMETHING
                                                }
                                                ObservationActionKind.OPEN_ACCOMPLISHMENTS -> {
                                                    activePrompt = CampfirePromptMode.ACCOMPLISHMENTS
                                                }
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
                                                ObservationActionKind.OPEN_ACCOMPLISHMENTS -> Icons.Filled.History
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

        // 3. Interactive Hearth Prompts: responsive action group with no awkward gap beside Sketchbook
        if (activeHero != null || uiState.sketchbookMemories.isNotEmpty() || hearthKeepsakesList.isNotEmpty()) {
            item(key = "campfire_prompt_controls") {
                val sketchCount = uiState.sketchbookMemories.size + hearthKeepsakesList.size
                val sketchLabel = if (sketchCount > 0) "Sketchbook ($sketchCount)" else "Sketchbook"
                val sketchBadge = if (unseenKeepsakeIds.isNotEmpty()) "New" else null
                val openSketchbookAction = {
                    unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                    sketchbookOpen = true
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("campfire_prompt_controls_group")
                ) {
                    val fontScale = LocalDensity.current.fontScale
                    when {
                        activeHero == null -> {
                            HearthPromptButton(
                                label = sketchLabel,
                                icon = Icons.Filled.AutoStories,
                                selected = sketchbookOpen,
                                badgeText = sketchBadge,
                                badgeTag = "campfire_sketchbook_new_badge",
                                onClick = openSketchbookAction,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("campfire_sketchbook_btn")
                            )
                        }

                        maxWidth >= 520.dp && fontScale <= 1.15f -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Max),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HearthPromptButton(
                                    label = "Find me something",
                                    icon = Icons.Filled.Explore,
                                    selected = activePrompt == CampfirePromptMode.FIND_SOMETHING,
                                    onClick = {
                                        activePrompt = if (activePrompt == CampfirePromptMode.FIND_SOMETHING) null
                                        else CampfirePromptMode.FIND_SOMETHING
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("campfire_find_something_btn")
                                )
                                HearthPromptButton(
                                    label = "What did I accomplish?",
                                    icon = Icons.Filled.History,
                                    selected = activePrompt == CampfirePromptMode.ACCOMPLISHMENTS,
                                    onClick = {
                                        activePrompt = if (activePrompt == CampfirePromptMode.ACCOMPLISHMENTS) null
                                        else CampfirePromptMode.ACCOMPLISHMENTS
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("campfire_accomplish_btn")
                                )
                                HearthPromptButton(
                                    label = sketchLabel,
                                    icon = Icons.Filled.AutoStories,
                                    selected = sketchbookOpen,
                                    badgeText = sketchBadge,
                                    badgeTag = "campfire_sketchbook_new_badge",
                                    onClick = openSketchbookAction,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .testTag("campfire_sketchbook_btn")
                                )
                            }
                        }

                        maxWidth < 260.dp && fontScale >= 1.35f -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HearthPromptButton(
                                    label = "Find me something",
                                    icon = Icons.Filled.Explore,
                                    selected = activePrompt == CampfirePromptMode.FIND_SOMETHING,
                                    onClick = {
                                        activePrompt = if (activePrompt == CampfirePromptMode.FIND_SOMETHING) null
                                        else CampfirePromptMode.FIND_SOMETHING
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_find_something_btn")
                                )
                                HearthPromptButton(
                                    label = "What did I accomplish?",
                                    icon = Icons.Filled.History,
                                    selected = activePrompt == CampfirePromptMode.ACCOMPLISHMENTS,
                                    onClick = {
                                        activePrompt = if (activePrompt == CampfirePromptMode.ACCOMPLISHMENTS) null
                                        else CampfirePromptMode.ACCOMPLISHMENTS
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_accomplish_btn")
                                )
                                HearthPromptButton(
                                    label = sketchLabel,
                                    icon = Icons.Filled.AutoStories,
                                    selected = sketchbookOpen,
                                    badgeText = sketchBadge,
                                    badgeTag = "campfire_sketchbook_new_badge",
                                    onClick = openSketchbookAction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_sketchbook_btn")
                                )
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(IntrinsicSize.Max),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HearthPromptButton(
                                        label = "Find me something",
                                        icon = Icons.Filled.Explore,
                                        selected = activePrompt == CampfirePromptMode.FIND_SOMETHING,
                                        onClick = {
                                            activePrompt = if (activePrompt == CampfirePromptMode.FIND_SOMETHING) null
                                            else CampfirePromptMode.FIND_SOMETHING
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("campfire_find_something_btn")
                                    )
                                    HearthPromptButton(
                                        label = "What did I accomplish?",
                                        icon = Icons.Filled.History,
                                        selected = activePrompt == CampfirePromptMode.ACCOMPLISHMENTS,
                                        onClick = {
                                            activePrompt = if (activePrompt == CampfirePromptMode.ACCOMPLISHMENTS) null
                                            else CampfirePromptMode.ACCOMPLISHMENTS
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .testTag("campfire_accomplish_btn")
                                    )
                                }
                                HearthPromptButton(
                                    label = sketchLabel,
                                    icon = Icons.Filled.AutoStories,
                                    selected = sketchbookOpen,
                                    badgeText = sketchBadge,
                                    badgeTag = "campfire_sketchbook_new_badge",
                                    onClick = openSketchbookAction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_sketchbook_btn")
                                )
                            }
                        }
                    }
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
                                    isOfflineOrCached = isMarketCachedOrStale,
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
                                    isOfflineOrCached = isMarketCachedOrStale,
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
                            ahSupersededAfterSyncFailure = connectivityStatus.ahSupersededAfterSyncFailure,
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
                        val highlightedProgressEvent = arrivalVerdict.kind.takeIf { kind ->
                            !arrivalVerdict.isQuietCaptionFree && kind in setOf(
                                HearthArrivalKind.CONFIRMED_GEAR,
                                HearthArrivalKind.STANDARD_LEVEL,
                                HearthArrivalKind.MILESTONE_LEVEL,
                                HearthArrivalKind.PROFESSION_MILESTONE
                            )
                        }
                        CampfireHearthSnapshotCard(
                            uiState = uiState,
                            activeHero = activeHero,
                            topFind = currentFind,
                            totalFinds = activeFinds.size,
                            totalBeforeIgnore = totalBeforeIgnore,
                            levelGain = levelGain,
                            gearChangeCount = perItemEvaluations.size,
                            hasConfirmedBaseline = hasConfirmedBaseline,
                            marketShortLabel = marketShortLabel,
                            quoteAgeLabel = quoteAgeLabel,
                            isOffline = isOffline,
                            scorer = activeScorer,
                            currentHit = activeSaved?.reportedStats?.hitPct,
                            highlightedConfirmedEventKind = highlightedProgressEvent,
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
                                        isOfflineOrCached = isMarketCachedOrStale,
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

        // 4. Hearth & Ledger Milestones (Journalator_Statistics.lua cumulative auction reflections)
        item(key = "campfire_ledger_milestones") {
            val isJournalatorLinked = uiState.linkedLuaFiles.any { file ->
                file.detectedKind == SavedVariablesFormat.JOURNALATOR_STATISTICS.displayName ||
                    file.displayName.contains("Journalator_Statistics", ignoreCase = true)
            }
            CampfireLedgerMilestonesCard(
                snapshot = uiState.journalatorStatsSnapshot,
                marketItems = uiState.marketItems,
                isJournalatorLinked = isJournalatorLinked,
                busySyncing = busySyncing,
                nowMs = currentNowMs,
                onLinkLuaFiles = onLinkLuaFiles,
                onSync = onSync,
                onInspectItem = onInspectMarketItem
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

private enum class ObservationActionKind {
    ADD_HERO,
    SYNC_COMPARE,
    OPEN_FIND,
    OPEN_ACCOMPLISHMENTS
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
    nowMs: Long,
    ahSupersededAfterSyncFailure: Boolean = false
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
    if (ahSupersededAfterSyncFailure) {
        return PrimaryObservation(
            headline = "Quiet camp for ${activeHero.name}",
            detail = "Last sync $syncAge · $marketShortLabel${quoteAgeLabel?.let { " · prices $it" }.orEmpty()}",
            actionLabel = if (busySyncing) "Checking gear and prices…" else "Sync & Compare",
            actionKind = ObservationActionKind.SYNC_COMPARE
        )
    }
    return PrimaryObservation(
        headline = summary.lines.firstOrNull() ?: "Quiet camp for ${activeHero.name}",
        detail = summary.lines.drop(1).firstOrNull()
            ?: "Last sync $syncAge · $marketShortLabel${quoteAgeLabel?.let { " · prices $it" }.orEmpty()}",
        actionLabel = if (busySyncing) "Checking gear and prices…" else "Sync & Compare",
        actionKind = ObservationActionKind.SYNC_COMPARE
    )
}

internal fun resolveCraftEstimateSourceAgeLabel(
    marketTimeMs: Long?,
    fallbackSyncedMs: Long?,
    isOffline: Boolean,
    isCachedOrStale: Boolean,
    nowMs: Long
): String? {
    val ts = marketTimeMs?.takeIf { it > 0L }
        ?: fallbackSyncedMs?.takeIf { it > 0L }
        ?: return when {
            isOffline -> "Offline AH snapshot"
            isCachedOrStale -> "Cached AH snapshot"
            else -> null
        }
    val ageMs = (nowMs - ts).coerceAtLeast(0L)
    val ageText = formatRelativeAge(ts, nowMs)
    val source = when {
        isOffline -> "Offline AH snapshot"
        isCachedOrStale || ageMs >= 15 * 60_000L -> "Cached AH snapshot"
        else -> "AH snapshot"
    }
    return "$source · $ageText"
}

@Composable
internal fun CampfireCraftObservationRow(
    recipeName: String,
    verdict: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sourceAgeLabel: String? = null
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
                    maxLines = 2,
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
                if (!sourceAgeLabel.isNullOrBlank()) {
                    Text(
                        text = sourceAgeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("campfire_craft_source_age")
                    )
                }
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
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
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                softWrap = true,
                overflow = TextOverflow.Ellipsis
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
                            name = ItemDisplayResolver.displayOfferName(offer),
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
    ahSupersededAfterSyncFailure: Boolean = false,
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
                        if (!ahSupersededAfterSyncFailure) {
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
    nowMs: Long,
    hasLuaFilesToSync: Boolean = false,
    luaSyncMs: Long? = null
): String {
    if (busySyncing) return headerSyncProgressLabel

    val scopes = buildList {
        if (hasArmoryLink) add("Character" to characterSyncMs?.takeIf { it > 0L })
        if (hasGuildToSync) add("Guild" to guildSyncMs?.takeIf { it > 0L })
        if (hasLuaFilesToSync) add("Lua" to luaSyncMs?.takeIf { it > 0L })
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

private enum class CampfireSyncButtonPhase {
    IDLE,
    SYNCING,
    DONE
}

@Composable
private fun CampfireSyncAllPillButton(
    busySyncing: Boolean,
    reducedMotion: Boolean,
    syncScopeLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSuccessOnComplete: Boolean = true,
    heroKey: String? = null,
    fillMaxWidth: Boolean = false
) {
    val isInspection = LocalInspectionMode.current
    val effectiveReducedMotion = reducedMotion || isInspection
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f

    var wasSyncing by remember(heroKey) { mutableStateOf(busySyncing) }
    var showDoneConfirmation by remember(heroKey) { mutableStateOf(false) }

    LaunchedEffect(busySyncing, showSuccessOnComplete, heroKey) {
        if (busySyncing) {
            wasSyncing = true
            showDoneConfirmation = false
        } else if (wasSyncing) {
            wasSyncing = false
            if (showSuccessOnComplete) {
                showDoneConfirmation = true
                delay(2_200L)
                showDoneConfirmation = false
            }
        }
    }

    val phase = when {
        busySyncing -> CampfireSyncButtonPhase.SYNCING
        showDoneConfirmation -> CampfireSyncButtonPhase.DONE
        else -> CampfireSyncButtonPhase.IDLE
    }

    // Subtle ember pulse & firelight sheen while actively scouting (suppressed under Reduced Motion)
    val syncPulse = if (phase == CampfireSyncButtonPhase.SYNCING && !effectiveReducedMotion) {
        val transition = rememberInfiniteTransition(label = "campfire_sync_ember_pulse")
        val pulse by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "campfire_sync_ember_alpha"
        )
        pulse
    } else {
        0.5f
    }

    // Brief tactile settle pop when sync completes (suppressed under Reduced Motion)
    val doneSettleScale = remember(heroKey) { Animatable(1f) }
    LaunchedEffect(phase, effectiveReducedMotion) {
        if (phase == CampfireSyncButtonPhase.DONE && !effectiveReducedMotion) {
            doneSettleScale.snapTo(1.04f)
            doneSettleScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.62f,
                    stiffness = Spring.StiffnessMedium
                )
            )
        } else {
            doneSettleScale.snapTo(1f)
        }
    }

    val shape = RoundedCornerShape(16.dp)

    val gradientColors = when (phase) {
        CampfireSyncButtonPhase.IDLE -> if (isDarkSurface) {
            listOf(Color(0xFF6A3D15), Color(0xFF512C0D), Color(0xFF3A1E08))
        } else {
            listOf(Color(0xFFFFEBD0), Color(0xFFFAD8AA), Color(0xFFF3C68B))
        }
        CampfireSyncButtonPhase.SYNCING -> if (isDarkSurface) {
            listOf(Color(0xFF573111), Color(0xFF42240B), Color(0xFF301A08))
        } else {
            listOf(Color(0xFFFAE3C3), Color(0xFFF5D5A8), Color(0xFFEFCA95))
        }
        CampfireSyncButtonPhase.DONE -> if (isDarkSurface) {
            listOf(Color(0xFF204C35), Color(0xFF173A28), Color(0xFF122E1F))
        } else {
            listOf(Color(0xFFE3F8EC), Color(0xFFD2F2E1), Color(0xFFC4ECD7))
        }
    }

    val borderBrush = when (phase) {
        CampfireSyncButtonPhase.IDLE -> if (isDarkSurface) {
            Brush.verticalGradient(
                listOf(AmberHighlight.copy(alpha = 0.78f), ShibaGingerGold.copy(alpha = 0.45f))
            )
        } else {
            Brush.verticalGradient(
                listOf(Color(0xFFD98A36), Color(0xFFB5641A))
            )
        }
        CampfireSyncButtonPhase.SYNCING -> {
            val alpha = if (effectiveReducedMotion) 0.65f else (0.44f + 0.42f * syncPulse)
            val base = if (isDarkSurface) AmberHighlight else Color(0xFFC26E1B)
            Brush.verticalGradient(listOf(base.copy(alpha = alpha), base.copy(alpha = alpha * 0.65f)))
        }
        CampfireSyncButtonPhase.DONE -> {
            val base = if (isDarkSurface) DealEmerald else Color(0xFF1A8452)
            Brush.verticalGradient(listOf(base.copy(alpha = 0.75f), base.copy(alpha = 0.48f)))
        }
    }

    val topSheenColor = when (phase) {
        CampfireSyncButtonPhase.DONE -> if (isDarkSurface) DealEmerald.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.50f)
        else -> if (isDarkSurface) AmberHighlight.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.58f)
    }

    val contentColor = when (phase) {
        CampfireSyncButtonPhase.IDLE -> if (isDarkSurface) Color(0xFFFFEED6) else Color(0xFF3B1A03)
        CampfireSyncButtonPhase.SYNCING -> if (isDarkSurface) Color(0xFFFCE4C0) else Color(0xFF4A2307)
        CampfireSyncButtonPhase.DONE -> if (isDarkSurface) Color(0xFFDFFAEA) else Color(0xFF0A3D25)
    }

    val iconTint = when (phase) {
        CampfireSyncButtonPhase.IDLE -> if (isDarkSurface) AmberHighlight else Color(0xFF9E4B0A)
        CampfireSyncButtonPhase.SYNCING -> if (isDarkSurface) AmberHighlight else Color(0xFF9E4B0A)
        CampfireSyncButtonPhase.DONE -> if (isDarkSurface) DealEmerald else Color(0xFF157A4B)
    }

    val medallionBg = iconTint.copy(alpha = if (isDarkSurface) 0.17f else 0.14f)
    val medallionBorder = iconTint.copy(alpha = if (isDarkSurface) 0.34f else 0.28f)

    val labelText = when (phase) {
        CampfireSyncButtonPhase.IDLE -> "Gather Latest"
        CampfireSyncButtonPhase.SYNCING -> "Scouting Realm…"
        CampfireSyncButtonPhase.DONE -> "Up to Date"
    }

    val shadowElevation = when (phase) {
        CampfireSyncButtonPhase.IDLE -> if (isDarkSurface) 4.dp else 2.dp
        CampfireSyncButtonPhase.SYNCING -> 1.dp
        CampfireSyncButtonPhase.DONE -> if (isDarkSurface) 3.dp else 2.dp
    }

    Surface(
        onClick = onClick,
        enabled = !busySyncing,
        shape = shape,
        color = gradientColors[1],
        shadowElevation = shadowElevation,
        border = BorderStroke(1.1.dp, borderBrush),
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                val s = doneSettleScale.value
                scaleX = s
                scaleY = s
            }
            .semantics {
                role = Role.Button
                if (busySyncing) disabled()
                contentDescription = when (phase) {
                    CampfireSyncButtonPhase.SYNCING -> "Scouting realm, syncing $syncScopeLabel"
                    CampfireSyncButtonPhase.DONE -> "Up to date, $syncScopeLabel synced"
                    CampfireSyncButtonPhase.IDLE -> "Gather latest for $syncScopeLabel"
                }
                stateDescription = when (phase) {
                    CampfireSyncButtonPhase.SYNCING -> "Syncing"
                    CampfireSyncButtonPhase.DONE -> "Up to date"
                    CampfireSyncButtonPhase.IDLE -> "Ready"
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .then(if (fillMaxWidth) Modifier.fillMaxWidth() else Modifier)
                .background(Brush.verticalGradient(gradientColors), shape)
                .drawWithContent {
                    val cornerPx = 16.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(topSheenColor, Color.Transparent),
                            startY = 0f,
                            endY = size.height * 0.48f
                        ),
                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                    )
                    if (phase == CampfireSyncButtonPhase.SYNCING && !effectiveReducedMotion) {
                        val glowX = size.width * (0.18f + 0.64f * syncPulse)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    AmberHighlight.copy(alpha = if (isDarkSurface) 0.14f else 0.18f),
                                    Color.Transparent
                                ),
                                center = Offset(glowX, size.height * 0.5f),
                                radius = size.width * 0.45f
                            ),
                            radius = size.width * 0.45f,
                            center = Offset(glowX, size.height * 0.5f)
                        )
                    }
                    drawContent()
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(medallionBg)
                        .border(0.75.dp, medallionBorder, CircleShape)
                ) {
                    val renderLeadingIcon: @Composable (CampfireSyncButtonPhase) -> Unit = { targetPhase ->
                        when (targetPhase) {
                            CampfireSyncButtonPhase.IDLE -> Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("campfire_sync_icon_idle")
                            )
                            CampfireSyncButtonPhase.SYNCING -> HearthScanProgressArc(
                                color = iconTint,
                                strokeWidth = 2.dp,
                                size = 16.dp,
                                reducedMotion = effectiveReducedMotion,
                                modifier = Modifier.testTag("campfire_sync_icon_syncing")
                            )
                            CampfireSyncButtonPhase.DONE -> Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier
                                    .size(16.dp)
                                    .testTag("campfire_sync_icon_done")
                            )
                        }
                    }
                    if (effectiveReducedMotion) {
                        renderLeadingIcon(phase)
                    } else {
                        AnimatedContent(
                            targetState = phase,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                            },
                            label = "campfire_sync_icon"
                        ) { targetPhase ->
                            renderLeadingIcon(targetPhase)
                        }
                    }
                }
                val renderLabel: @Composable (String) -> Unit = { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (effectiveReducedMotion) {
                    renderLabel(labelText)
                } else {
                    AnimatedContent(
                        targetState = labelText,
                        transitionSpec = {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(130))
                        },
                        label = "campfire_sync_label"
                    ) { text ->
                        renderLabel(text)
                    }
                }
            }
        }
    }
}

@Composable
private fun CampfireHearthSnapshotCard(
    uiState: MaruUiState,
    activeHero: ForeverCharacter?,
    topFind: UpgradeCandidateResult?,
    totalFinds: Int,
    totalBeforeIgnore: Int = totalFinds,
    levelGain: Pair<Int, Int>?,
    gearChangeCount: Int,
    hasConfirmedBaseline: Boolean,
    marketShortLabel: String,
    quoteAgeLabel: String?,
    isOffline: Boolean = false,
    scorer: GearScore? = null,
    currentHit: Double? = null,
    highlightedConfirmedEventKind: HearthArrivalKind? = null,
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
                    text = "Hearth snapshot",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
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
                            text = "Top verified AH deal",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("campfire_snapshot_top_find_overline")
                        )
                        Text(
                            text = topFind.item.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = topFind.item.rarity.color,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        val countNote = if (totalFinds > 1) " · $totalFinds verified finds" else ""
                        Text(
                            text = "${topFind.item.slot.label} · Replaces $replacedName$countNote",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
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
                    val hasFinishedScan = activeHero != null && (
                        uiState.isAhUpgradeScanFromFullIndex ||
                            (uiState.ahUpgradeScan != null && !uiState.ahUpgradeScan.refreshFailed)
                        )
                    val allIgnored = totalBeforeIgnore > 0 && uiState.ignoredFindItemIds.isNotEmpty()
                    val emptyFindTitle = when {
                        activeHero == null -> "Gear upgrades"
                        uiState.isScanningAhUpgrades -> "Scanning for gear upgrades…"
                        allIgnored -> "All AH upgrades ignored"
                        hasFinishedScan -> "No verified AH upgrades found"
                        else -> "Scan for gear upgrades"
                    }
                    val emptyFindDetail = when {
                        activeHero == null -> "Add a character to check verified AH upgrades"
                        uiState.isScanningAhUpgrades -> "Checking $marketShortLabel listings for ${activeHero.name}"
                        allIgnored -> "Tap to review or restore ignored finds"
                        hasFinishedScan -> "Checked $marketShortLabel${quoteAgeLabel?.let { " · $it" }.orEmpty()} · tap to scan again"
                        isOffline -> "Offline · connect to scan $marketShortLabel listings"
                        else -> "Check $marketShortLabel listings for ${activeHero.name}"
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = emptyFindTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("campfire_snapshot_top_find_title")
                        )
                        Text(
                            text = emptyFindDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("campfire_snapshot_top_find_detail")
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

            // 2. Accomplishments summary (reduces to a short evidence link if already reacted to above)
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
                if (highlightedConfirmedEventKind != null) {
                    Text(
                        text = "View confirmed progress evidence",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("campfire_snapshot_evidence_link")
                    )
                } else {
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
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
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
    val idleBlink: State<Float>,
    val earTwitch: State<Float>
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
    val earTwitch = transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 9400
                0f at 0
                0f at 8750
                1f at 8880
                -0.4f at 9010
                0.7f at 9140
                0f at 9300
                0f at 9400
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "maru_ear_twitch"
    )
    return remember {
        CampfireAmbientStates(
            hearthPulse = hearthPulse,
            emberProgress = emberProgress,
            keepsakePhase = keepsakePhase,
            breathPhase = breathPhase,
            idleBlink = idleBlink,
            earTwitch = earTwitch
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

/**
 * Strictly constrained to 3 tiny, soft, translucent fire-ember motes rising inside the fireplace
 * opening itself — never floating over Maru's face, wooden beams, or shaped like icons.
 */
private val HEARTH_FIREBOX_EMBER_SPECS = listOf(
    HearthEmberSpec(0.410f, 0.62f, 0.17f, 0.08f, 3.2f, 2.4f),
    HearthEmberSpec(0.432f, 0.64f, 0.19f, 0.44f, 2.8f, 2.0f),
    HearthEmberSpec(0.452f, 0.60f, 0.15f, 0.78f, 3.0f, 2.2f)
)

internal data class CampfireTapMotionState(
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val translationYDp: Float = 0f,
    val lightEnvelope: Float = 0f
)

/**
 * Computes the atmospheric hearth/lantern light envelope for tapping or petting Maru by the
 * hearth while keeping the tavern illustration completely grounded and steady (zero whole-image
 * shake, tilt, or wobble). Under [reducedMotion], physical motion remains static and only a
 * calm static warm glow envelope is returned.
 */
internal fun computeCampfireTapMotion(
    progress: Float,
    isLongPressPet: Boolean,
    isQuietSleepMode: Boolean,
    reducedMotion: Boolean
): CampfireTapMotionState {
    val p = progress.coerceIn(0f, 1f)
    if (reducedMotion) {
        return CampfireTapMotionState(
            scale = 1f,
            rotationDeg = 0f,
            translationYDp = 0f,
            lightEnvelope = if (p > 0f && p < 1f) 0.55f else 0f
        )
    }
    if (p <= 0f || p >= 1f) return CampfireTapMotionState()
    val baseEnvelope = sin(p.toDouble().pow(0.75) * PI).toFloat().coerceIn(0f, 1f)
    val moodMultiplier = when {
        isLongPressPet -> 1.12f
        isQuietSleepMode -> 0.90f
        else -> 1.0f
    }
    return CampfireTapMotionState(
        scale = 1f,
        rotationDeg = 0f,
        translationYDp = 0f,
        lightEnvelope = (baseEnvelope * moodMultiplier).coerceIn(0f, 1f)
    )
}

private data class TapEmberSparkSpec(
    val xOffsetFrac: Float,
    val yOffsetFrac: Float,
    val riseFrac: Float,
    val driftFrac: Float,
    val swayAmpDp: Float,
    val radiusDp: Float,
    val delay: Float,
    val isGoldTint: Boolean
)

private val TAP_HEARTH_SPARK_SPECS = listOf(
    TapEmberSparkSpec(-0.028f, 0.03f, 0.21f, -0.012f, 2.8f, 3.8f, 0.00f, isGoldTint = true),
    TapEmberSparkSpec(-0.012f, 0.04f, 0.25f, 0.008f, 3.2f, 4.4f, 0.04f, isGoldTint = false),
    TapEmberSparkSpec(0.004f, 0.02f, 0.27f, -0.006f, 2.6f, 4.8f, 0.08f, isGoldTint = true),
    TapEmberSparkSpec(0.019f, 0.04f, 0.22f, 0.014f, 3.0f, 3.9f, 0.12f, isGoldTint = false),
    TapEmberSparkSpec(-0.020f, 0.01f, 0.17f, -0.010f, 2.2f, 3.1f, 0.16f, isGoldTint = true),
    TapEmberSparkSpec(0.012f, 0.01f, 0.18f, 0.010f, 2.4f, 3.3f, 0.20f, isGoldTint = true),
    TapEmberSparkSpec(0.030f, 0.03f, 0.15f, 0.016f, 2.0f, 2.9f, 0.22f, isGoldTint = false)
)

private val PET_EXTRA_HEARTH_SPARK_SPECS = listOf(
    TapEmberSparkSpec(-0.005f, 0.05f, 0.29f, -0.014f, 3.4f, 4.6f, 0.14f, isGoldTint = true),
    TapEmberSparkSpec(0.024f, 0.02f, 0.24f, 0.012f, 2.9f, 3.7f, 0.24f, isGoldTint = false)
)

private val TAP_LANTERN_SPARK_SPECS = listOf(
    TapEmberSparkSpec(-0.010f, -0.01f, 0.13f, -0.006f, 1.8f, 3.1f, 0.06f, isGoldTint = true),
    TapEmberSparkSpec(0.004f, -0.02f, 0.16f, 0.005f, 2.1f, 3.4f, 0.12f, isGoldTint = true),
    TapEmberSparkSpec(0.014f, -0.01f, 0.11f, 0.008f, 1.6f, 2.7f, 0.18f, isGoldTint = false)
)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSoftFireboxEmberMote(
    center: Offset,
    radiusPx: Float,
    alpha: Float,
    isGoldTint: Boolean = false
) {
    if (alpha <= 0.01f || radiusPx <= 0.5f) return
    val outerRadius = radiusPx * 1.45f
    val haloColor = if (isGoldTint) Color(0xFFFFB84A) else Color(0xFFFF8E32)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                haloColor.copy(alpha = (0.34f * alpha).coerceIn(0f, 0.42f)),
                Color(0xFFE0641C).copy(alpha = (0.12f * alpha).coerceIn(0f, 0.18f)),
                Color.Transparent
            ),
            center = center,
            radius = outerRadius
        ),
        radius = outerRadius,
        center = center,
        blendMode = BlendMode.Screen
    )
    val coreRadius = radiusPx * 0.68f
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Color(0xFFFFF2C6).copy(alpha = (0.85f * alpha).coerceIn(0f, 0.90f)),
                Color(0xFFFFBE55).copy(alpha = (0.45f * alpha).coerceIn(0f, 0.52f)),
                Color.Transparent
            ),
            center = center,
            radius = coreRadius
        ),
        radius = coreRadius,
        center = center,
        blendMode = BlendMode.Screen
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTapEmberSparkCluster(
    origin: Offset,
    widthPx: Float,
    heightPx: Float,
    progress: Float,
    envelope: Float,
    specs: List<TapEmberSparkSpec>,
    intensity: Float = 1f
) {
    if (envelope <= 0.01f) return
    specs.forEachIndexed { idx, spec ->
        val localP = ((progress - spec.delay) / (1f - spec.delay)).coerceIn(0f, 1f)
        if (localP <= 0f || localP >= 1f) return@forEachIndexed
        val sparkFade = sin(localP * PI.toFloat()).coerceIn(0f, 1f)
        val alpha = (sparkFade * envelope * intensity).coerceIn(0f, 1f)
        if (alpha <= 0.02f) return@forEachIndexed
        val sway = (if (idx % 2 == 0) 1f else -1f) *
            spec.swayAmpDp.dp.toPx() *
            sin(localP * 2.1f * PI.toFloat())
        val cx = origin.x + widthPx * (spec.xOffsetFrac + spec.driftFrac * localP) + sway
        val cy = origin.y + heightPx * spec.yOffsetFrac - heightPx * spec.riseFrac * localP
        val rPx = spec.radiusDp.dp.toPx() * (1.08f - 0.32f * localP)
        drawSoftFireboxEmberMote(
            center = Offset(cx, cy),
            radiusPx = rPx,
            alpha = alpha,
            isGoldTint = spec.isGoldTint
        )
    }
}

@Composable
private fun CampfireHearthGlowAndEmbersOverlay(
    ambientStates: CampfireAmbientStates?,
    isQuietSleepMode: Boolean,
    isFallbackPortraitLayout: Boolean,
    flareStrength: Float = 0f,
    isSyncing: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pulse = ambientStates?.hearthPulse?.value ?: 0.5f
        val syncSwell = if (isSyncing) 0.55f + 0.30f * pulse else 0f
        val flare = maxOf(flareStrength.coerceIn(0f, 1f), syncSwell)

        // 1. Warm hearth fireplace pulse (+ brief flare when tapping fire or syncing)
        val hearthCenterX = when {
            isQuietSleepMode -> 0.42f
            isFallbackPortraitLayout -> 0.21f
            else -> 0.43f
        }
        val hearthCenterY = when {
            isQuietSleepMode -> 0.44f
            isFallbackPortraitLayout -> 0.46f
            else -> 0.56f
        }
        val hearthCenter = Offset(x = w * hearthCenterX, y = h * hearthCenterY)
        val hearthRadius = (w * (0.30f + 0.09f * flare)) * (0.94f + 0.10f * pulse)
        val hearthAlpha = (0.08f + 0.055f * pulse + 0.18f * flare).coerceIn(0f, 0.36f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFB259).copy(alpha = hearthAlpha),
                    Color(0xFFE0641C).copy(alpha = hearthAlpha * 0.48f),
                    Color.Transparent
                ),
                center = hearthCenter,
                radius = hearthRadius
            ),
            radius = hearthRadius,
            center = hearthCenter,
            blendMode = BlendMode.Screen
        )

        // 2. Warm tabletop lantern pulse aligned to the painted tavern lantern
        val lanternCenter = Offset(
            x = w * when {
                isQuietSleepMode -> 0.16f
                isFallbackPortraitLayout -> 0.84f
                else -> 0.81f
            },
            y = h * when {
                isQuietSleepMode -> 0.68f
                isFallbackPortraitLayout -> 0.62f
                else -> 0.60f
            }
        )
        val lanternRadius = (w * (0.18f + 0.04f * flare)) * (0.95f + 0.08f * (1f - pulse))
        val lanternAlpha = (0.055f + 0.045f * (1f - pulse) + 0.06f * flare).coerceIn(0f, 0.20f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFCC70).copy(alpha = lanternAlpha),
                    Color(0xFFE88A2E).copy(alpha = lanternAlpha * 0.38f),
                    Color.Transparent
                ),
                center = lanternCenter,
                radius = lanternRadius
            ),
            radius = lanternRadius,
            center = lanternCenter,
            blendMode = BlendMode.Screen
        )

        // 3. Three tiny, blurred, translucent fire-ember motes drifting strictly inside the fireplace opening
        val emberBase = ambientStates?.emberProgress?.value ?: return@Canvas
        HEARTH_FIREBOX_EMBER_SPECS.forEach { spec ->
            val t = (emberBase + spec.phaseOffset) % 1f
            val fade = sin(t * PI.toFloat()).coerceIn(0f, 1f)
            val baseXFraction = when {
                isFallbackPortraitLayout -> (spec.xFraction - 0.22f).coerceIn(0.17f, 0.25f)
                isQuietSleepMode -> (spec.xFraction - 0.01f).coerceIn(0.38f, 0.46f)
                else -> spec.xFraction
            }
            val baseX = w * baseXFraction
            val swayPx = spec.swayAmplitudeDp.dp.toPx() * sin((t * 2f + spec.phaseOffset) * 2f * PI.toFloat())
            val yStart = if (isQuietSleepMode) spec.yStartFraction - 0.08f else spec.yStartFraction
            val y = h * (yStart - spec.yRiseFraction * t)
            val rPx = spec.radiusDp.dp.toPx() * (1f + 0.25f * flare)
            drawSoftFireboxEmberMote(
                center = Offset(baseX + swayPx, y),
                radiusPx = rPx,
                alpha = (0.55f + 0.30f * flare).coerceAtMost(0.85f) * fade
            )
        }
    }
}

@Composable
private fun CampfireSyncEmberBurstOverlay(
    isQuietSleepMode: Boolean,
    isFallbackPortraitLayout: Boolean,
    isSyncing: Boolean,
    burstProgress: Float,
    ambientPulse: Float,
    modifier: Modifier = Modifier
) {
    val p = burstProgress.coerceIn(0f, 1f)
    val burstEnvelope = if (p > 0f && p < 1f) sin(p * PI.toFloat()).coerceIn(0f, 1f) else 0f
    val activeEnvelope = if (isSyncing) maxOf(burstEnvelope, 0.42f + 0.24f * ambientPulse) else burstEnvelope
    if (activeEnvelope <= 0.01f) return

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val originX = w * when {
            isQuietSleepMode -> 0.42f
            isFallbackPortraitLayout -> 0.21f
            else -> 0.43f
        }
        val originY = h * if (isQuietSleepMode) 0.46f else 0.56f

        // Warm firelight bloom radiating softly from the fireplace opening during sync
        val bloomRadius = maxOf(w, h) * (0.30f + 0.12f * activeEnvelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFD180).copy(alpha = 0.24f * activeEnvelope),
                    Color(0xFFFF8A33).copy(alpha = 0.12f * activeEnvelope),
                    Color.Transparent
                ),
                center = Offset(originX, originY),
                radius = bloomRadius
            ),
            radius = bloomRadius,
            center = Offset(originX, originY),
            blendMode = BlendMode.Screen
        )

        // 3 tiny soft radial-gradient warm embers drifting strictly upward inside the fireplace opening
        val fireboxMotes = listOf(
            Triple(-0.020f, 0.16f, 3.4f),
            Triple(0.004f, 0.20f, 3.8f),
            Triple(0.022f, 0.15f, 3.1f)
        )
        val driver = if (p > 0f) p else ambientPulse
        fireboxMotes.forEachIndexed { idx, (dxFrac, riseFrac, radiusDpVal) ->
            val delay = idx * 0.08f
            val localP = ((driver - delay) / (1f - delay)).coerceIn(0f, 1f)
            val moteAlpha = sin(localP * PI.toFloat()).coerceIn(0f, 1f) * activeEnvelope
            if (moteAlpha > 0.02f) {
                val sway = (if (idx % 2 == 0) 1f else -1f) * 3.dp.toPx() * sin(localP * 2f * PI.toFloat())
                val ex = originX + w * dxFrac + sway
                val ey = originY + h * 0.04f - h * riseFrac * localP
                val rPx = radiusDpVal.dp.toPx() * (1.10f - 0.25f * localP)
                drawSoftFireboxEmberMote(
                    center = Offset(ex, ey),
                    radiusPx = rPx,
                    alpha = moteAlpha
                )
            }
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
 * Transient warm firelight hush & gentle rising hearth embers shown when tapping Maru in Quiet Sleep
 * (paired with the painted ear-lift peek frame). Uses only soft radial-gradient light blooms and
 * painterly embers — zero vector icons, hearts, or stickers; particles pause under [reducedMotion].
 */
@Composable
private fun CampfireSleepyBlinkOverlay(
    progress: Float,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val warmCream = Color(0xFFFFE0A3)
    val warmAmber = Color(0xFFFFA840)
    val p = progress.coerceIn(0f, 1f)
    val envelope = if (reducedMotion) 0.62f else sin(p * PI).toFloat().coerceIn(0f, 1f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f || envelope <= 0.01f) return@Canvas

        // Soft warm hearth glow swelling gently from the fireplace toward Maru's rug
        val hearthCenter = Offset(w * 0.42f, h * 0.46f)
        val hearthRadius = maxOf(w, h) * (0.28f + 0.06f * envelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmAmber.copy(alpha = 0.22f * envelope),
                    Color(0xFFE06B22).copy(alpha = 0.09f * envelope),
                    Color.Transparent
                ),
                center = hearthCenter,
                radius = hearthRadius
            ),
            radius = hearthRadius,
            center = hearthCenter,
            blendMode = BlendMode.Screen
        )

        // Subtle warm tabletop lantern lift on the left tavern bench
        val lanternCenter = Offset(w * 0.16f, h * 0.68f)
        val lanternRadius = maxOf(w, h) * (0.16f + 0.03f * envelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmCream.copy(alpha = 0.14f * envelope),
                    warmAmber.copy(alpha = 0.05f * envelope),
                    Color.Transparent
                ),
                center = lanternCenter,
                radius = lanternRadius
            ),
            radius = lanternRadius,
            center = lanternCenter,
            blendMode = BlendMode.Screen
        )

        // Cozy low-alpha firelight wash on the rug around sleeping Maru
        val rugCenter = Offset(w * 0.50f, h * 0.64f)
        val rugRadius = maxOf(w, h) * 0.26f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    warmCream.copy(alpha = 0.14f * envelope),
                    warmAmber.copy(alpha = 0.05f * envelope),
                    Color.Transparent
                ),
                center = rugCenter,
                radius = rugRadius
            ),
            radius = rugRadius,
            center = rugCenter,
            blendMode = BlendMode.Screen
        )

        // Cozy rising amber/gold ember cluster from fireplace & lantern (disabled when reducedMotion == true)
        if (!reducedMotion) {
            drawTapEmberSparkCluster(
                origin = hearthCenter,
                widthPx = w,
                heightPx = h,
                progress = p,
                envelope = envelope,
                specs = TAP_HEARTH_SPARK_SPECS.take(5),
                intensity = 0.85f
            )
            drawTapEmberSparkCluster(
                origin = lanternCenter,
                widthPx = w,
                heightPx = h,
                progress = p,
                envelope = envelope,
                specs = TAP_LANTERN_SPARK_SPECS.take(2),
                intensity = 0.72f
            )
        }
    }
}

/**
 * Atmospheric ~720ms–1050ms hearth, lantern, and totem/class-rune light bloom + cozy rising ember
 * spark cluster triggered on tapping or petting Maru. Uses exclusively soft radial-gradient embers
 * and light blooms — zero flat vector hearts, stars, emoji, or solid stickers; disables particle
 * motion cleanly under [reducedMotion].
 */
@Composable
private fun CampfireHearthLightResponseOverlay(
    progress: Float,
    activeClass: com.example.domain.WowClass?,
    accentColor: Color,
    isLongPressPet: Boolean,
    isQuietSleepMode: Boolean,
    isFallbackPortraitLayout: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val p = progress.coerceIn(0f, 1f)
    val envelope = if (reducedMotion) {
        0.58f
    } else {
        sin(p.toDouble().pow(0.75) * PI).toFloat().coerceIn(0f, 1f)
    }
    if (envelope <= 0.01f) return

    val warmthBoost = if (isLongPressPet) 1.24f else 1.0f

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // 1. Warm ambient firelight swell radiating from the hearth opening & across the floor
        val hearthCenter = Offset(
            x = w * when {
                isQuietSleepMode -> 0.42f
                isFallbackPortraitLayout -> 0.21f
                else -> 0.43f
            },
            y = h * when {
                isQuietSleepMode -> 0.46f
                isFallbackPortraitLayout -> 0.48f
                else -> 0.56f
            }
        )
        val hearthRadius = maxOf(w, h) * (0.31f + 0.08f * envelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFD484).copy(alpha = (0.24f * warmthBoost * envelope).coerceAtMost(0.35f)),
                    Color(0xFFE87A24).copy(alpha = (0.12f * warmthBoost * envelope).coerceAtMost(0.20f)),
                    Color.Transparent
                ),
                center = hearthCenter,
                radius = hearthRadius
            ),
            radius = hearthRadius,
            center = hearthCenter,
            blendMode = BlendMode.Screen
        )

        val floorSpillCenter = Offset(
            x = w * if (isFallbackPortraitLayout) 0.48f else 0.50f,
            y = h * 0.78f
        )
        val floorSpillRadius = maxOf(w, h) * (0.34f + 0.04f * envelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFB85C).copy(alpha = (0.12f * warmthBoost * envelope).coerceAtMost(0.18f)),
                    Color(0xFFD96D1F).copy(alpha = (0.04f * warmthBoost * envelope).coerceAtMost(0.08f)),
                    Color.Transparent
                ),
                center = floorSpillCenter,
                radius = floorSpillRadius
            ),
            radius = floorSpillRadius,
            center = floorSpillCenter,
            blendMode = BlendMode.Screen
        )

        // 2. Soft tabletop lantern glow swell matching the painted lantern
        val lanternCenter = Offset(
            x = w * when {
                isQuietSleepMode -> 0.16f
                isFallbackPortraitLayout -> 0.84f
                else -> 0.81f
            },
            y = h * when {
                isQuietSleepMode -> 0.68f
                isFallbackPortraitLayout -> 0.62f
                else -> 0.60f
            }
        )
        val lanternRadius = maxOf(w, h) * (0.18f + 0.045f * envelope)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFDC92).copy(alpha = (0.18f * warmthBoost * envelope).coerceAtMost(0.26f)),
                    Color(0xFFE89432).copy(alpha = (0.07f * warmthBoost * envelope).coerceAtMost(0.12f)),
                    Color.Transparent
                ),
                center = lanternCenter,
                radius = lanternRadius
            ),
            radius = lanternRadius,
            center = lanternCenter,
            blendMode = BlendMode.Screen
        )

        // 3. Faint diffused totem rune glow (Shaman's painted blue swirl) or subtle class-tinted hearth wash
        if (!isQuietSleepMode && !isFallbackPortraitLayout) {
            val isShaman = activeClass == com.example.domain.WowClass.SHAMAN
            val runeCenter = if (isShaman) Offset(w * 0.34f, h * 0.68f) else Offset(w * 0.36f, h * 0.64f)
            val runeRadius = maxOf(w, h) * (if (isShaman) 0.15f else 0.14f) * (0.94f + 0.12f * envelope)
            val runeCoreColor = if (isShaman) Color(0xFF66C8FF) else accentColor
            val runeMidColor = if (isShaman) Color(0xFF1F7AE0) else accentColor
            val runePeakAlpha = if (isShaman) 0.22f else 0.11f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        runeCoreColor.copy(alpha = runePeakAlpha * envelope),
                        runeMidColor.copy(alpha = runePeakAlpha * 0.42f * envelope),
                        Color.Transparent
                    ),
                    center = runeCenter,
                    radius = runeRadius
                ),
                radius = runeRadius,
                center = runeCenter,
                blendMode = BlendMode.Screen
            )
        }

        // 4. Cozy cluster of glowing amber/gold sparks rising gently from the hearth & lantern
        if (!reducedMotion) {
            val hearthSparks = if (isLongPressPet) {
                TAP_HEARTH_SPARK_SPECS + PET_EXTRA_HEARTH_SPARK_SPECS
            } else {
                TAP_HEARTH_SPARK_SPECS
            }
            drawTapEmberSparkCluster(
                origin = hearthCenter,
                widthPx = w,
                heightPx = h,
                progress = p,
                envelope = envelope,
                specs = hearthSparks,
                intensity = if (isLongPressPet) 1.0f else 0.90f
            )
            drawTapEmberSparkCluster(
                origin = lanternCenter,
                widthPx = w,
                heightPx = h,
                progress = p,
                envelope = envelope,
                specs = TAP_LANTERN_SPARK_SPECS,
                intensity = if (isLongPressPet) 0.88f else 0.78f
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CampfireHearthHeroArtworkSection(
    activeHero: ForeverCharacter?,
    mascot: MaruMascotContext,
    isQuietSleepMode: Boolean,
    reducedMotion: Boolean,
    maruMood: CampfireMaruMood,
    unlockedKeepsakeKinds: Set<HearthKeepsakeKind>,
    heroClassBorderAccent: Color?,
    isOffline: Boolean,
    gearMemory: CampfireMemory?,
    activeHeroKeepsakes: List<com.example.data.HearthKeepsakeRecord>,
    currentNowMs: Long,
    hearthReaction: HearthHeroReactionState
) {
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
        (reducedMotion && hearthReaction.reducedMotionPoseActive) ||
            (!reducedMotion && (hearthReaction.isBlinking || hearthReaction.isLongPressPetting))
    )
    val showFallbackAck = blinkDrawableRes == null && (
        (reducedMotion && hearthReaction.reducedMotionPoseActive) ||
            (!reducedMotion && hearthReaction.fallbackAckActive)
    )
    val activeHeroDrawableRes = if (blinkDrawableRes != null && showClosedEyes) {
        blinkDrawableRes
    } else {
        openDrawableRes
    }
    val heroStateDescription = when {
        isQuietSleepMode && hearthReaction.isQuietPeeking -> "Maru peeking sleepily from the hearth rug"
        isQuietSleepMode && hearthReaction.isLongPressPetting -> "Maru purring warmly by the hearth"
        isQuietSleepMode -> "Maru curled asleep by the hearth"
        hearthReaction.isLongPressPetting -> "Maru squinting happily from hearthside petting"
        showClosedEyes && reducedMotion -> "Maru resting pose with eyes closed"
        showClosedEyes -> "Maru blinking"
        showFallbackAck && reducedMotion -> "Maru static hearth highlight active"
        showFallbackAck -> "Maru hearth acknowledgement"
        else -> "Maru watching by the hearth"
    }

    val context = LocalContext.current
    val hintPrefs = remember(context) {
        context.getSharedPreferences("maru_campfire_ui_prefs", Context.MODE_PRIVATE)
    }
    var tapHintDismissed by remember(hintPrefs) {
        mutableStateOf(hintPrefs.getBoolean("maru_tap_hint_dismissed", false))
    }
    fun dismissTapHint() {
        if (!tapHintDismissed) {
            tapHintDismissed = true
            hintPrefs.edit().putBoolean("maru_tap_hint_dismissed", true).apply()
        }
    }

    val showAwakeTapEffect = !isQuietSleepMode && (
        (!reducedMotion && (hearthReaction.isAwakeTapReacting || hearthReaction.isLongPressPetting)) ||
            (reducedMotion && hearthReaction.reducedMotionPoseActive)
    )
    val showPetSparkEffect = hearthReaction.isLongPressPetting && !reducedMotion
    val hearthFlareStrength = rememberHearthFlareStrength(
        flareTriggerNonce = hearthReaction.hearthFlareNonce,
        reducedMotion = reducedMotion
    )

    val isFallbackPortraitLayout = !isQuietSleepMode && !isWideScene
    val ambientStates = rememberCampfireAmbientStates(
        enabled = !reducedMotion && !LocalInspectionMode.current
    )
    val wideSceneAlignment = resolveCampfireHeroAlignment(
        wowClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    val tapMotionProgress = when {
        hearthReaction.isLongPressPetting -> hearthReaction.petEffectProgress
        isQuietSleepMode && hearthReaction.isQuietPeeking -> hearthReaction.quietPeekProgress
        hearthReaction.isAwakeTapReacting -> hearthReaction.awakeTapProgress
        else -> 0f
    }
    // Keep the tavern illustration completely grounded (zero whole-image shake/wobble/bleed zoom)
    val tapMotion = computeCampfireTapMotion(
        progress = tapMotionProgress,
        isLongPressPet = hearthReaction.isLongPressPetting,
        isQuietSleepMode = isQuietSleepMode,
        reducedMotion = reducedMotion
    )

    // Tappable Maru Hearth Artwork (grounded illustration + blink/peek frames + warm hearth/lantern glow & rising ember sparks)
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val heroHeight = if (isQuietSleepMode) {
            190.dp
        } else {
            minOf(176.dp, (maxWidth / 1.78f).coerceAtLeast(156.dp))
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .semantics {
                    stateDescription = heroStateDescription
                }
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = when {
                        isQuietSleepMode -> "Pet sleeping Maru"
                        reducedMotion -> "Toggle Maru hearth pose"
                        else -> "Pet awake Maru"
                    },
                    onLongClickLabel = "Warm hearthside pet for Maru",
                    onLongClick = {
                        dismissTapHint()
                        hearthReaction.onLongPressMaru(isQuietSleepMode, reducedMotion)
                    },
                    onClick = {
                        dismissTapHint()
                        hearthReaction.onTapMaru(isQuietSleepMode, reducedMotion, blinkDrawableRes != null)
                    }
                )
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
                    val quietDescription = if (hearthReaction.isQuietPeeking) {
                        "Maru lifting one ear and peeking sleepily from the hearth rug"
                    } else {
                        "Maru curled asleep beside the tavern fireplace"
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (reducedMotion) {
                            Image(
                                painter = painterResource(if (hearthReaction.isQuietPeeking) peekRes else sleepRes),
                                contentDescription = quietDescription,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(if (hearthReaction.isQuietPeeking) "campfire_maru_quiet_peek" else "campfire_maru_quiet_sleep")
                            )
                        } else {
                            AnimatedContent(
                                targetState = hearthReaction.isQuietPeeking,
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
                        if (hearthReaction.isQuietPeeking && hearthReaction.showQuietTapSleepyZs) {
                            CampfireSleepyBlinkOverlay(
                                progress = if (reducedMotion) 0.45f else hearthReaction.quietPeekProgress,
                                reducedMotion = reducedMotion,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("campfire_sleep_blink_effect")
                            )
                        }
                    }
                } else if (isWideScene) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Image(
                            painter = painterResource(activeHeroDrawableRes),
                            contentDescription = MaruMascotResolver.contentDescription(
                                MaruMascotScene.CAMPFIRE_HERO,
                                mascot.activeClass,
                                mascot.matchClassLook
                            ),
                            contentScale = ContentScale.Crop,
                            alignment = wideSceneAlignment,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (showClosedEyes) Modifier.testTag("campfire_maru_blink_frame")
                                    else if (showClassHero) Modifier.testTag("campfire_class_maru_art")
                                    else Modifier
                                )
                        )
                        if (ambientStates != null && blinkDrawableRes != null && !hearthReaction.isBlinking) {
                            Image(
                                painter = painterResource(blinkDrawableRes),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                alignment = wideSceneAlignment,
                                modifier = Modifier
                                    .fillMaxSize()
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
                    }
                } else {
                    // Single-dog fallback composition: steady dog-free hearth backdrop + steady rounded-card class portrait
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
                                    .then(if (showClassHero) Modifier.testTag("campfire_class_maru_art") else Modifier)
                            )
                        }
                    }
                }
            }

            // Subtle ambient hearth/lantern glow pulse + sparse rising embers (freezes when reducedMotion == true)
            CampfireHearthGlowAndEmbersOverlay(
                ambientStates = ambientStates,
                isQuietSleepMode = isQuietSleepMode,
                isFallbackPortraitLayout = isFallbackPortraitLayout,
                flareStrength = maxOf(hearthFlareStrength, tapMotion.lightEnvelope * 0.40f),
                isSyncing = hearthReaction.isSyncingActive && !reducedMotion,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(
                        if (ambientStates != null) "campfire_ambient_effects_active"
                        else "campfire_ambient_effects_frozen"
                    )
            )

            // Warm fireplace ember burst & firelight swell during Sync All and on sync completion
            if (!reducedMotion && (hearthReaction.isSyncingActive || hearthReaction.isSyncBurstActive)) {
                CampfireSyncEmberBurstOverlay(
                    isQuietSleepMode = isQuietSleepMode,
                    isFallbackPortraitLayout = isFallbackPortraitLayout,
                    isSyncing = hearthReaction.isSyncingActive,
                    burstProgress = hearthReaction.syncBurstProgress,
                    ambientPulse = ambientStates?.hearthPulse?.value ?: 0.5f,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("campfire_sync_ember_burst")
                )
            }

            // Pure atmospheric Canvas prop steam/emerald shimmer/sleep Z wisps & post-sync aura
            CampfireAtmosphericPropEffects(
                isQuietSleepMode = isQuietSleepMode,
                unlockedKinds = unlockedKeepsakeKinds,
                ambientPhase = ambientStates?.keepsakePhase?.value ?: 0.35f,
                mood = maruMood,
                reducedMotion = reducedMotion,
                activePropReaction = hearthReaction.activePropReaction,
                propReactionProgress = if (reducedMotion && hearthReaction.activePropReaction != null) 0.5f else hearthReaction.propReactionProgress,
                postSyncGlowStrength = if (maruMood == CampfireMaruMood.ALERT_POST_SYNC) {
                    if (reducedMotion) 0.55f else 0.72f + 0.28f * (ambientStates?.hearthPulse?.value ?: 0.5f)
                } else 0f,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("campfire_mood_${maruMood.name.lowercase()}")
            )

            // Soft warm hearth, lantern, and totem light pulse when awake-tapped or long-press petted
            if (showAwakeTapEffect || showPetSparkEffect) {
                CampfireHearthLightResponseOverlay(
                    progress = when {
                        reducedMotion -> 0.35f
                        hearthReaction.isLongPressPetting -> hearthReaction.petEffectProgress
                        else -> hearthReaction.awakeTapProgress
                    },
                    activeClass = activeHero?.wowClass ?: mascot.activeClass,
                    accentColor = if (hearthReaction.isLongPressPetting) WarmHearthAmber else (heroClassBorderAccent ?: MaterialTheme.maruColors.coinGold),
                    isLongPressPet = hearthReaction.isLongPressPetting,
                    isQuietSleepMode = isQuietSleepMode,
                    isFallbackPortraitLayout = isFallbackPortraitLayout,
                    reducedMotion = reducedMotion,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(if (hearthReaction.isLongPressPetting) "campfire_pet_spark_effect" else "campfire_awake_tap_effect")
                )
            }

            // Interactive touch hotspots directly over the painted keepsakes, mug, and hearth fire
            if (isQuietSleepMode) {
                CampfireHearthPropTouchLayer(
                    unlockedKinds = unlockedKeepsakeKinds,
                    onTapProp = { prop ->
                        val resolvedNote = resolveHearthPropMemoryNote(
                            prop = prop,
                            hero = activeHero,
                            campfireMemory = gearMemory,
                            keepsakes = activeHeroKeepsakes,
                            nowMs = currentNowMs
                        )
                        hearthReaction.onTapSceneProp(prop, resolvedNote)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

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
    }

    // Small dismissible affordance hint below the hero art (never overlaid on sleep/peek artwork)
    if (!tapHintDismissed && hearthReaction.selectedPropMemoryNote == null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 2.dp)
                .testTag("campfire_maru_tap_hint"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Tap Maru to say hi, or hold to pet.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = ::dismissTapHint,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("campfire_maru_tap_hint_dismiss")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss Maru tap hint",
                    tint = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }

    // Warm sketchbook memory note rendered cleanly below the artwork when tapping a hearth prop
    AnimatedVisibility(visible = hearthReaction.selectedPropMemoryNote != null) {
        hearthReaction.selectedPropMemoryNote?.let { note ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.coinGold.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .clickable(onClickLabel = "Dismiss hearth memory note") {
                        hearthReaction.selectedPropMemoryNote = null
                    }
                    .testTag("campfire_prop_memory_note")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoStories,
                        contentDescription = null,
                        tint = MaterialTheme.maruColors.coinGold,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = note.title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_prop_memory_title")
                        )
                        Text(
                            text = note.body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveCampfireHeroAlignment(
    wowClass: com.example.domain.WowClass?,
    matchClassLook: Boolean
): Alignment {
    if (!matchClassLook) return Alignment.TopCenter
    return when (wowClass) {
        com.example.domain.WowClass.SHAMAN -> BiasAlignment(0.24f, -0.82f)
        com.example.domain.WowClass.PRIEST -> BiasAlignment(0.04f, -0.82f)
        null -> Alignment.TopCenter
        else -> BiasAlignment(0f, -0.82f)
    }
}

private fun formatLedgerInteger(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value.coerceAtLeast(0L))

private fun resolveMilestoneDisplayName(
    milestone: JournalatorItemMilestone,
    marketItems: Map<Int, MarketItemSnapshot>
): String {
    val id = milestone.itemId?.takeIf { it > 0 }
    if (id != null && (milestone.itemName.isBlank() || milestone.itemName.startsWith("Item #"))) {
        ItemDisplayResolver.verifiedEnglishBaseName(itemId = id, marketItems = marketItems)
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
    }
    return milestone.itemName.ifBlank { milestone.itemKey }
}

@Composable
private fun CampfireLedgerMilestonesCard(
    snapshot: JournalatorStatsSnapshot?,
    marketItems: Map<Int, MarketItemSnapshot>,
    isJournalatorLinked: Boolean,
    busySyncing: Boolean,
    nowMs: Long,
    onLinkLuaFiles: (() -> Unit)?,
    onSync: () -> Unit,
    onInspectItem: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_ledger_milestones_card")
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
                    text = "Hearth & Ledger Milestones",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                val headerMeta = if (snapshot != null && snapshot.hasAnyActivity) {
                    val realmLabel = snapshot.realmBuckets.firstOrNull()?.takeIf { snapshot.realmBuckets.size == 1 }
                    val ageLabel = snapshot.syncedAtMs.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                    listOfNotNull(realmLabel, ageLabel).joinToString(" · ").ifBlank { "Journalator" }
                } else if (isJournalatorLinked) {
                    "Linked"
                } else {
                    "Journalator"
                }
                Text(
                    text = headerMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (snapshot == null || !snapshot.hasAnyActivity) {
                val promptCopy = if (isJournalatorLinked) {
                    "Journalator_Statistics.lua is linked. Tap Sync all to reflect your lifetime auction volume, biggest sale, top staple, and clean-sheet streaks."
                } else {
                    "Link Journalator_Statistics.lua to see your lifetime auction volume, biggest single sale, top staple, and clean-sheet reliability here."
                }
                Text(
                    text = promptCopy,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("campfire_milestones_zero_state")
                )
                if (!isJournalatorLinked && onLinkLuaFiles != null) {
                    OutlinedButton(
                        onClick = onLinkLuaFiles,
                        enabled = !busySyncing,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("campfire_milestones_link_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Link Journalator_Statistics.lua",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isJournalatorLinked) {
                    OutlinedButton(
                        onClick = onSync,
                        enabled = !busySyncing,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("campfire_milestones_sync_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (busySyncing) "Syncing…" else "Sync ledger now",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                // Cumulative AH Volume strip (gross sold & units sold | total spent & units bought)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("campfire_milestones_volume_sold"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Lifetime sold",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatGoldCompact(snapshot.totalGrossSoldCopper),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.maruColors.dealGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatLedgerInteger(snapshot.totalUnitsSold)} unit${if (snapshot.totalUnitsSold == 1L) "" else "s"} sold",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .testTag("campfire_milestones_volume_bought"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Lifetime spent",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatGoldCompact(snapshot.totalSpentCopper),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatLedgerInteger(snapshot.totalUnitsBought)} unit${if (snapshot.totalUnitsBought == 1L) "" else "s"} bought",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Trophies & reliability highlights
                val highlightCount = listOfNotNull(
                    snapshot.biggestSingleSale,
                    snapshot.topVolumeStaple,
                    snapshot.cleanSheetHighlight
                ).size
                var renderedHighlights = 0

                snapshot.biggestSingleSale?.let { sale ->
                    val name = resolveMilestoneDisplayName(sale, marketItems)
                    CampfireLedgerMilestoneRow(
                        overline = "Biggest single sale",
                        itemName = name,
                        metricText = formatGoldCompact(sale.copperValue),
                        metricSubtext = "Single-unit high",
                        metricColor = MaterialTheme.maruColors.coinGold,
                        icon = Icons.Filled.AutoAwesome,
                        iconTint = MaterialTheme.maruColors.coinGold,
                        itemId = sale.itemId,
                        onInspectItem = onInspectItem,
                        tag = "campfire_milestones_biggest_sale"
                    )
                    renderedHighlights += 1
                    if (renderedHighlights < highlightCount) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.65f))
                    }
                }

                snapshot.topVolumeStaple?.let { staple ->
                    val name = resolveMilestoneDisplayName(staple, marketItems)
                    val primaryMetric = if (staple.unitCount > 0L) {
                        "${formatLedgerInteger(staple.unitCount)} sold"
                    } else {
                        "${formatLedgerInteger(staple.successes)} sales"
                    }
                    val subMetric = when {
                        staple.unitCount > 0L && staple.successes > 0L ->
                            "${formatLedgerInteger(staple.successes)} sale${if (staple.successes == 1L) "" else "s"}"
                        staple.copperValue > 0L -> formatGoldCompact(staple.copperValue)
                        else -> null
                    }
                    CampfireLedgerMilestoneRow(
                        overline = "Top-volume staple",
                        itemName = name,
                        metricText = primaryMetric,
                        metricSubtext = subMetric,
                        metricColor = MaterialTheme.colorScheme.primary,
                        icon = Icons.Filled.AutoStories,
                        iconTint = MaterialTheme.colorScheme.primary,
                        itemId = staple.itemId,
                        onInspectItem = onInspectItem,
                        tag = "campfire_milestones_top_staple"
                    )
                    renderedHighlights += 1
                    if (renderedHighlights < highlightCount) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.65f))
                    }
                }

                snapshot.cleanSheetHighlight?.let { clean ->
                    val name = resolveMilestoneDisplayName(clean, marketItems)
                    CampfireLedgerMilestoneRow(
                        overline = "Clean-sheet reliability",
                        itemName = name,
                        metricText = "${formatLedgerInteger(clean.successes)} / 0",
                        metricSubtext = "0 failures",
                        metricColor = MaterialTheme.maruColors.dealGreen,
                        icon = Icons.Filled.CheckCircle,
                        iconTint = MaterialTheme.maruColors.dealGreen,
                        itemId = clean.itemId,
                        onInspectItem = onInspectItem,
                        tag = "campfire_milestones_clean_sheet"
                    )
                }
            }
        }
    }
}

@Composable
private fun CampfireLedgerMilestoneRow(
    overline: String,
    itemName: String,
    metricText: String,
    metricSubtext: String?,
    metricColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    itemId: Int?,
    onInspectItem: (Int) -> Unit,
    tag: String
) {
    val validItemId = itemId?.takeIf { it > 0 }
    val rowModifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .clip(RoundedCornerShape(10.dp))
        .let { base ->
            if (validItemId != null) {
                base.clickable(onClickLabel = "Inspect $itemName") { onInspectItem(validItemId) }
            } else {
                base
            }
        }
        .padding(vertical = 4.dp)
        .testTag(tag)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = overline,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = itemName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = metricText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                fontFamily = maruTabularFontFamily(),
                color = metricColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!metricSubtext.isNullOrBlank()) {
                Text(
                    text = metricSubtext,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = maruTabularFontFamily(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (validItemId != null) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
