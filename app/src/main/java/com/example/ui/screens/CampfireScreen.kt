package com.example.ui.screens

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.advisor.CompanionAiReflection
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneChainDefinition
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CompanionAmbientMood
import com.example.data.CompanionChoiceId
import com.example.data.CompanionInteractionChoice
import com.example.data.CompanionReflectionTopic
import com.example.data.CompanionSnapshot
import com.example.data.CompanionSuggestionAction
import com.example.data.CompanionTodaySuggestion
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.LivingCompanionObservation
import com.example.data.formatCraftVerdictComparison
import com.example.data.resolveCraftVerdict
import com.example.data.GearChangeEvaluation
import com.example.data.GuildLedger
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.JournalatorItemMilestone
import com.example.data.JournalatorMilestoneScope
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
import com.example.domain.CharacterProfessionEntry
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.FreshnessSource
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
import com.example.ui.components.CampfireAttuneBreakdownSheet
import com.example.ui.components.CampfireAttuneCard
import com.example.ui.components.CampfireAttuneStatusSheet
import com.example.ui.components.CampfireHearthPropTouchLayer
import com.example.ui.components.CampfireMaruMood
import com.example.ui.components.ChronicleBadgeCornerRadius
import com.example.ui.components.HearthAmbientOverlay
import com.example.ui.components.HearthAmbientStyle
import com.example.ui.components.HearthChronicleBadgeChip
import com.example.ui.components.HearthChronicleSemantics
import com.example.ui.components.HearthHeroReactionState
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.components.HearthKeepsakeStoryDialog
import com.example.ui.components.HearthMetaPill
import com.example.ui.components.HearthPropMemoryNote
import com.example.ui.components.HearthSceneProp
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.MaruSyncActionButton
import com.example.ui.components.MaruSyncButtonSize
import com.example.ui.components.WarmHearthAmber
import com.example.ui.components.buildEquippedItemSheetData
import com.example.ui.components.buildImmutableSketchComparisonSheetData
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.components.deriveCampfireMaruMood
import com.example.ui.components.rememberForegroundResumeTick
import com.example.ui.components.rememberHearthChroniclePalette
import com.example.ui.components.rememberHearthFlareStrength
import com.example.ui.components.rememberReducedMotion
import com.example.ui.components.rememberHearthHeroReactionState
import com.example.ui.components.resolveHearthPropMemoryNote
import com.example.ui.theme.AmberHighlight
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
    onImportAttuneZip: (() -> Unit)? = null,
    onSkipAttuneChain: ((String) -> Unit)? = null,
    onRestoreSkippedAttuneChains: (() -> Unit)? = null,
    initialPrompt: CampfirePromptMode? = null,
    reducedMotionOverride: Boolean? = null,
    isOfflineOverride: Boolean? = null,
    initialBlinkPreview: Boolean = false,
    nowMs: Long? = null,
    attuneChainDefinition: AttuneChainDefinition? = null,
    listState: androidx.compose.foundation.lazy.LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    onRequestAiReflection: ((CompanionReflectionTopic, String, String, String) -> Unit)? = null,
    onStopAiReflection: (() -> Unit)? = null,
    onDismissAiReflection: (() -> Unit)? = null,
    onOpenAiSettings: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activeHero = uiState.activeCharacter
    val memory = uiState.campfireMemory
    val summary = uiState.sessionSummary
    val reducedMotion = rememberReducedMotion(reducedMotionOverride)
    val foregroundResumeTick = rememberForegroundResumeTick(enabled = nowMs == null)
    val currentNowMs = nowMs ?: remember(
        foregroundResumeTick,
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
        if (hasConfirmedBaseline) gearMemory.mentionWorthyGearChanges() else emptyList()
    }
    val arrivals = remember(resolvedChanges) {
        resolvedChanges.map { it.incoming }
    }
    val levelGain = remember(gearMemory, hasConfirmedBaseline) {
        if (hasConfirmedBaseline) gearMemory.levelGain else null
    }
    val perItemEvaluations = remember(
        gearMemory,
        uiState.simConfig,
        uiState.activePlayIntent,
        uiState.savedArmoryProfile,
        uiState.poisePackage,
        uiState.activePoiseSelection,
        resolvedChanges
    ) {
        if (resolvedChanges.isNotEmpty() && gearMemory != null) {
            gearMemory.evaluateMentionWorthyChanges(
                config = uiState.simConfig,
                intent = uiState.activePlayIntent,
                savedProfile = uiState.savedArmoryProfile,
                poisePackage = uiState.poisePackage,
                poiseSelection = uiState.activePoiseSelection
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
            hearthKeepsakesList.filter { it.characterId == activeHero.id }
        } else {
            hearthKeepsakesList
        }
    }
    val roomVisibleKeepsakes = remember(hearthKeepsakesList, activeHero?.id) {
        if (activeHero != null) {
            hearthKeepsakesList.filter { it.characterId == activeHero.id || it.isSharedHearthOwner }
        } else {
            hearthKeepsakesList
        }
    }
    val activeHeroMemories = remember(uiState.sketchbookMemories, activeHero?.id) {
        if (activeHero != null) {
            uiState.sketchbookMemories.filter { it.characterId == activeHero.id }
        } else {
            uiState.sketchbookMemories
        }
    }
    val unlockedKeepsakeKinds = remember(roomVisibleKeepsakes) {
        roomVisibleKeepsakes.mapTo(mutableSetOf()) { it.kind }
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
    val activeProf = uiState.activeProfessionProfile
    val hasExistingLuaBaseline = activeSyndicator != null ||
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
                val hasSyncFailure = summary?.armoryOutcome == SyncSourceOutcome.FAILED ||
                    summary?.armoryOutcome == SyncSourceOutcome.INCOMPLETE ||
                    summary?.luaOutcome == SyncSourceOutcome.FAILED ||
                    summary?.marketOutcome == SyncSourceOutcome.FAILED
                val ctx = MaruGreetingContext(
                    activeHero = activeHero,
                    armoryOutcome = summary?.armoryOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
                    hasExistingBaseline = hasExistingBaseline,
                    luaOutcome = summary?.luaOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
                    hasExistingLuaBaseline = hasExistingLuaBaseline,
                    hasSyncedSyndicator = activeSyndicator != null,
                    syndicatorMailItemCount = syndicatorMailQty,
                    syndicatorMoneyCopper = activeSyndicator?.moneyCopper,
                    hasSyncedTrainerSpells = activeProf?.knownRecipeIds?.isNotEmpty() == true,
                    memory = uiState.maruGreetingHistory,
                    visitSeed = "$charKey|visit|$currentNowMs|${token.orEmpty()}",
                    sketchbookMemories = uiState.sketchbookMemories,
                    hearthKeepsakes = hearthKeepsakesList,
                    baseline = activeBaseline,
                    nowMs = currentNowMs,
                    previousVisitEpochMs = uiState.previousSessionOpenEpochMs ?: uiState.lastAppOpenEpochMs,
                    marketItems = uiState.marketItems,
                    hasSyncError = hasSyncFailure
                )
                val canUseSyncGreeting = !token.isNullOrBlank() &&
                    summary?.hasNewResult != true &&
                    summary?.armoryOutcome != SyncSourceOutcome.FAILED &&
                    summary?.armoryOutcome != SyncSourceOutcome.INCOMPLETE &&
                    summary?.luaOutcome != SyncSourceOutcome.FAILED
                val syncSelection = if (canUseSyncGreeting) {
                    MaruGreetingSelector.selectUnchangedArmorySync(ctx)
                } else null
                val resolved = syncSelection ?: MaruGreetingSelector.selectQuietVisit(ctx)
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
    var attuneBreakdownOpen by remember(activeHero?.id) { mutableStateOf(false) }
    var selectedAttuneChainId by remember(activeHero?.id) { mutableStateOf<String?>(null) }
    val resolvedAttuneChains = remember(attuneChainDefinition, uiState.attunePackage) {
        when {
            attuneChainDefinition != null -> listOf(attuneChainDefinition)
            uiState.attunePackage != null -> uiState.attunePackage.allChains
            else -> emptyList()
        }
    }
    val attuneEvaluation = remember(
        uiState.attuneSnapshot,
        activeHero,
        resolvedAttuneChains,
        currentNowMs,
        uiState.skippedAttuneChainIds
    ) {
        AttuneCampfirePlanner.evaluateAll(
            snapshot = uiState.attuneSnapshot,
            character = activeHero,
            chains = resolvedAttuneChains,
            nowMs = currentNowMs,
            locallySkippedChainIds = uiState.skippedAttuneChainIds
        )
    }
    val handleSkipAttuneChain: ((String) -> Unit)? = onSkipAttuneChain?.let { skipFn ->
        { chainId: String ->
            if (selectedAttuneChainId == chainId) {
                selectedAttuneChainId = null
            }
            skipFn(chainId)
        }
    }
    var selectedSketchMemoryId by rememberSaveable(activeHero?.id) { mutableStateOf<String?>(null) }
    var sketchbookFilterByActiveHero by rememberSaveable(activeHero?.id) { mutableStateOf(activeHero != null) }
    var sketchbookViewModeKey by rememberSaveable(activeHero?.id) { mutableStateOf<String?>(null) }
    var sketchbookScrollIndex by rememberSaveable(activeHero?.id) { mutableStateOf(0) }
    var sketchbookScrollOffset by rememberSaveable(activeHero?.id) { mutableStateOf(0) }
    var sketchbookDisplayedIndexCount by rememberSaveable(activeHero?.id) { mutableStateOf<Int?>(null) }
    var sketchbookDisplayedStoryEntries by rememberSaveable(activeHero?.id) { mutableStateOf<Int?>(null) }
    var sketchbookExpandedBundleIds by remember(activeHero?.id) { mutableStateOf<Set<String>>(emptySet()) }
    var reopenSketchbookAfterDetailDismiss by remember(activeHero?.id) { mutableStateOf(false) }
    var directInspectedKeepsake by remember(activeHero?.id) { mutableStateOf<HearthKeepsakeRecord?>(null) }
    var localSeenKeepsakeIds by remember { mutableStateOf(emptySet<String>()) }
    val unseenKeepsakeIds = remember(roomVisibleKeepsakes, uiState.acknowledgedArrivalKeys, localSeenKeepsakeIds) {
        roomVisibleKeepsakes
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

    val marketShortLabel = "${uiState.region.code} ${uiState.ruleset.apiName}"
    val marketFullLabel = "$marketShortLabel · ${uiState.faction.label}"

    val activeHeroProfessions = remember(uiState.activeProfessionProfile, linkedArmoryForHero) {
        uiState.activeProfessionProfile?.professions?.takeIf { it.isNotEmpty() }
            ?: linkedArmoryForHero?.professions?.map {
                CharacterProfessionEntry(name = it.name, skillLevel = it.skillPoints)
            }.orEmpty()
    }

    val hasActiveHeroArrivalCelebration = arrivalVerdict.kind != HearthArrivalKind.FIRST_MEETING &&
        !arrivalVerdict.isQuietCaptionFree
    val isExplicitQuietSilence = activeQuietGreetingPin?.selection?.isSilence == true
    val companionSnapshot = remember(
        activeHero,
        activeBaseline,
        gearMemory,
        levelGain,
        uiState.sketchbookMemories,
        hearthKeepsakesList,
        uiState.equipmentTenure,
        guildSelection,
        uiState.guildChronicle,
        activeHeroProfessions,
        uiState.campfireGearFinds,
        uiState.craftGoldOpportunities,
        uiState.farmGoldOpportunities,
        uiState.watchStatuses,
        uiState.marketRadarSummary,
        uiState.marketItems,
        attuneEvaluation,
        uiState.acknowledgedArrivalKeys,
        uiState.maruGreetingHistory,
        isQuietSleepMode,
        hasActiveHeroArrivalCelebration,
        guildMoment,
        isOffline,
        uiState.askMaru.isReadyForAiReflection,
        currentNowMs
    ) {
        LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = activeHero,
                baseline = activeBaseline,
                gearMemory = gearMemory,
                levelGain = levelGain,
                sketchbookMemories = uiState.sketchbookMemories,
                hearthKeepsakes = hearthKeepsakesList,
                equipmentTenure = uiState.equipmentTenure,
                guildSelection = guildSelection,
                guildChronicle = uiState.guildChronicle,
                activeProfessions = activeHeroProfessions,
                campfireGearFinds = uiState.campfireGearFinds,
                craftGoldOpportunities = uiState.craftGoldOpportunities,
                farmGoldOpportunities = uiState.farmGoldOpportunities,
                watchStatuses = uiState.watchStatuses,
                marketRadarSummary = uiState.marketRadarSummary,
                marketItems = uiState.marketItems,
                attuneEvaluation = attuneEvaluation,
                acknowledgedArrivalKeys = uiState.acknowledgedArrivalKeys,
                greetingHistory = uiState.maruGreetingHistory,
                isQuietSleepMode = isQuietSleepMode,
                hasActiveArrivalCelebration = hasActiveHeroArrivalCelebration || guildMoment != null,
                isOffline = isOffline,
                isAiEnhancedReady = uiState.askMaru.isReadyForAiReflection && onRequestAiReflection != null,
                nowMs = currentNowMs,
                visitSeed = "${activeCharKey.orEmpty()}|${currentNowMs / 3_600_000L}"
            )
        )
    }

    var companionTrayOpen by rememberSaveable(activeHero?.id) { mutableStateOf(false) }
    var companionTrayMode by rememberSaveable(activeHero?.id) { mutableStateOf(CompanionTrayMode.SPEECH) }
    var selectedCompanionMemoryIndex by rememberSaveable(activeHero?.id) { mutableIntStateOf(0) }
    var selectedCompanionObservationKey by rememberSaveable(activeHero?.id) { mutableStateOf<String?>(null) }

    val openCompanionMemoryLink: (String?, String?) -> Unit = { memoryId, keepsakeId ->
        val mem = memoryId?.let { id -> uiState.sketchbookMemories.firstOrNull { it.id == id } }
        val ks = keepsakeId?.let { id -> hearthKeepsakesList.firstOrNull { it.id == id } }
        when {
            mem != null && mem.kind == SketchbookMemoryKind.GEAR_CHANGE && mem.incomingItem != null -> {
                selectedSketchMemoryId = mem.id
                reopenSketchbookAfterDetailDismiss = false
                activeItemSheet = buildImmutableSketchComparisonSheetData(
                    sketch = mem,
                    marketItems = uiState.marketItems,
                    marketPoolLabel = marketFullLabel,
                    nowMs = currentNowMs,
                    allMemories = uiState.sketchbookMemories,
                    campfireMemoryForCharacter = uiState.campfireMemoriesByKey[mem.characterKey]
                        ?: uiState.campfireMemory
                ) to true
            }
            mem != null -> {
                selectedSketchMemoryId = mem.id
                sketchbookFilterByActiveHero = activeHero != null && mem.characterId == activeHero.id
                unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                sketchbookOpen = true
            }
            ks != null -> {
                directInspectedKeepsake = ks
            }
        }
    }

    val handleCompanionSuggestionAction: (CompanionSuggestionAction) -> Unit = { action ->
        when (action) {
            is CompanionSuggestionAction.OpenItemSheet -> onInspectMarketItem(action.itemId)
            CompanionSuggestionAction.OpenGearTab -> onNavigateTab(MaruTab.SIM)
            is CompanionSuggestionAction.OpenGoldSegment -> onOpenGold(action.segment)
            is CompanionSuggestionAction.OpenCraft -> onOpenCraft(action.recipeId, action.recipeName, action.isTransmute)
            is CompanionSuggestionAction.OpenWatchItem -> onOpenWatchItem(action.itemId)
            CompanionSuggestionAction.OpenAttuneBreakdown -> attuneBreakdownOpen = true
            CompanionSuggestionAction.OpenGuildTab -> onOpenGuild()
            CompanionSuggestionAction.OpenSketchbook -> {
                unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                sketchbookOpen = true
            }
        }
    }
    val sketchbookKeepsakeEvalContext = remember(
        activeHero?.id,
        activeHero?.region,
        activeHero?.ruleset,
        activeHero?.faction,
        uiState.activeCharacter?.id,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.activeProfessionProfile,
        uiState.craftGoldOpportunities,
        uiState.campfireGearFinds.size,
        uiState.activeSyndicatorSnapshot,
        uiState.journalatorStatsSnapshot,
        uiState.linkedLuaFiles,
        characterSyncObservedMs,
        guildSyncObservedMs,
        luaSyncObservedMs,
        ahSyncObservedMs,
        uiState.hearthVisitDays
    ) {
        val profProfile = uiState.activeProfessionProfile
        val knownRecipeCount = profProfile?.let { profile ->
            maxOf(
                profile.knownRecipeIds.size,
                profile.scannedRecipes.values.sumOf { it.learnedCount }
            )
        } ?: 0
        val hasProfitableCraftVerdict = HearthCompanion.hasEligibleProfitableCraftVerdict(
            hero = activeHero,
            activeCharacterId = uiState.activeCharacter?.id,
            opportunities = uiState.craftGoldOpportunities,
            marketRegion = uiState.region,
            marketRuleset = uiState.ruleset,
            marketFaction = uiState.faction
        )
        val hasSuccessfulLuaImport = uiState.linkedLuaFiles.any {
            it.lastSyncedAtMs != null && it.lastError.isNullOrBlank()
        } || uiState.activeSyndicatorSnapshot != null ||
            uiState.journalatorStatsSnapshot != null

        HearthKeepsakeEvalContext(
            knownRecipeCount = knownRecipeCount,
            hasProfitableCraftVerdict = hasProfitableCraftVerdict,
            verifiedAhDealCount = uiState.campfireGearFinds.size,
            characterGoldCopper = uiState.activeSyndicatorSnapshot?.moneyCopper ?: 0L,
            hasSuccessfulLuaImport = hasSuccessfulLuaImport,
            lastCharacterSyncMs = characterSyncObservedMs,
            lastGuildSyncMs = guildSyncObservedMs,
            lastLuaSyncMs = luaSyncObservedMs,
            lastAhSyncMs = ahSyncObservedMs,
            hearthVisitDays = uiState.hearthVisitDays
        )
    }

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
                if (activeHero == null || ks.characterId == activeHero.id || ks.isSharedHearthOwner) {
                    localSeenKeepsakeIds = localSeenKeepsakeIds + ks.id
                    onAcknowledgeArrival("keepsake_seen|${ks.id}")
                }
            },
            campfireMemoriesByKey = uiState.campfireMemoriesByKey,
            characterHearthBaselines = uiState.characterHearthBaselines,
            savedArmoryProfiles = uiState.savedArmoryProfiles,
            keepsakeEvalContext = sketchbookKeepsakeEvalContext,
            activeProfessions = activeHeroProfessions,
            attuneSnapshot = uiState.attuneSnapshot,
            attunePackage = uiState.attunePackage,
            filterByActiveHero = sketchbookFilterByActiveHero,
            onFilterByActiveHeroChange = { next ->
                sketchbookFilterByActiveHero = next
                sketchbookScrollIndex = 0
                sketchbookScrollOffset = 0
                sketchbookDisplayedIndexCount = null
                sketchbookDisplayedStoryEntries = null
            },
            savedViewModeKey = sketchbookViewModeKey,
            onSavedViewModeKeyChange = { nextMode ->
                val effectiveCurrent = sketchbookViewModeKey ?: "SINGLE_PAGE"
                if (effectiveCurrent != nextMode) {
                    sketchbookScrollIndex = 0
                    sketchbookScrollOffset = 0
                }
                sketchbookViewModeKey = nextMode
            },
            savedScrollIndex = sketchbookScrollIndex,
            savedScrollOffset = sketchbookScrollOffset,
            onSaveScrollPosition = { index, offset ->
                sketchbookScrollIndex = index
                sketchbookScrollOffset = offset
            },
            savedDisplayedIndexCount = sketchbookDisplayedIndexCount,
            onSavedDisplayedIndexCountChange = { sketchbookDisplayedIndexCount = it },
            savedDisplayedStoryEntries = sketchbookDisplayedStoryEntries,
            onSavedDisplayedStoryEntriesChange = { sketchbookDisplayedStoryEntries = it },
            savedExpandedBundleIds = sketchbookExpandedBundleIds,
            onSavedExpandedBundleIdsChange = { sketchbookExpandedBundleIds = it },
            onDismiss = {
                reopenSketchbookAfterDetailDismiss = false
                sketchbookFilterByActiveHero = activeHero != null
                sketchbookViewModeKey = null
                sketchbookScrollIndex = 0
                sketchbookScrollOffset = 0
                sketchbookDisplayedIndexCount = null
                sketchbookDisplayedStoryEntries = null
                sketchbookExpandedBundleIds = emptySet()
                markOpenKeepsakesSeen()
                sketchbookOpen = false
            }
        )
    }

    directInspectedKeepsake?.let { inspectedKs ->
        HearthKeepsakeStoryDialog(
            keepsake = inspectedKs,
            allMatchingKind = hearthKeepsakesList.filter { it.kind == inspectedKs.kind },
            onDismiss = { directInspectedKeepsake = null },
            onOpenSketchbook = {
                directInspectedKeepsake = null
                sketchbookFilterByActiveHero = activeHero != null && inspectedKs.characterId == activeHero.id
                unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                sketchbookOpen = true
            }
        )
    }

    val verifiedAttuneEval = attuneEvaluation as? AttuneCampfireEvaluation.VerifiedStepAvailable
    val awaitingAttuneEval = attuneEvaluation as? AttuneCampfireEvaluation.AwaitingVerifiedDefinitions
    LaunchedEffect(verifiedAttuneEval, awaitingAttuneEval, selectedAttuneChainId) {
        if (verifiedAttuneEval == null && awaitingAttuneEval == null) {
            attuneBreakdownOpen = false
        }
        if (selectedAttuneChainId != null &&
            verifiedAttuneEval?.allEligibleChains?.none { it.chain.chainId == selectedAttuneChainId } != false
        ) {
            selectedAttuneChainId = null
        }
    }
    if (attuneBreakdownOpen && verifiedAttuneEval != null) {
        CampfireAttuneBreakdownSheet(
            evaluation = verifiedAttuneEval,
            onDismiss = { attuneBreakdownOpen = false },
            onSync = onSync,
            busySyncing = busySyncing,
            selectedChainId = selectedAttuneChainId,
            onSelectChain = { selectedAttuneChainId = it },
            onSkipChain = handleSkipAttuneChain,
            skippedChainCount = uiState.skippedAttuneChainIds.size,
            onRestoreSkippedChains = onRestoreSkippedAttuneChains
        )
    } else if (attuneBreakdownOpen && awaitingAttuneEval != null) {
        CampfireAttuneStatusSheet(
            evaluation = awaitingAttuneEval,
            onDismiss = { attuneBreakdownOpen = false },
            onImportAttuneZip = onImportAttuneZip,
            onSync = onSync,
            busySyncing = busySyncing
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
    val activeScorer = remember(
        activeHero,
        uiState.simConfig,
        activeSaved,
        uiState.activePlayIntent,
        uiState.poisePackage,
        uiState.activePoiseSelection
    ) {
        activeHero?.let {
            gearScoreFor(
                character = it,
                config = uiState.simConfig,
                saved = activeSaved,
                intent = uiState.activePlayIntent,
                poisePackage = uiState.poisePackage,
                poiseSelection = uiState.activePoiseSelection
            )
        }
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
    val syncAllFreshness = remember(
        activeHero?.id,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.sourceFreshness,
        uiState.linkedLuaFiles,
        uiState.linkedLuaSourceModifiedMsByUri,
        uiState.marketLastSyncedMs,
        uiState.marketLastCheckedAtMs,
        hasArmoryLink,
        hasGuildToSync,
        hasLuaFilesToSync,
        characterSyncObservedMs,
        guildSyncObservedMs,
        ahSyncObservedMs,
        luaSyncObservedMs,
        guildSelection.resolvedGuild?.guildKey,
        summary?.armoryOutcome,
        summary?.guildOutcome,
        summary?.marketOutcome,
        summary?.luaOutcome,
        busySyncing,
        currentNowMs
    ) {
        val evals = buildList {
            if (hasArmoryLink && activeHero != null) {
                val p = uiState.sourceFreshness[DataFreshnessPolicy.armoryScopeKey(activeHero.id)]
                val obs = maxOf(characterSyncObservedMs ?: 0L, p?.dataObservedAtMs ?: 0L).takeIf { it > 0L }
                val synced = maxOf(p?.lastSyncedAtMs ?: 0L, obs ?: 0L).takeIf { it > 0L }
                add(
                    DataFreshnessPolicy.evaluate(
                        source = FreshnessSource.CHARACTER_ARMORY,
                        nowMs = currentNowMs,
                        lastSyncedAtMs = synced,
                        dataObservedAtMs = obs,
                        lastAttemptFailed = summary?.armoryOutcome == SyncSourceOutcome.FAILED
                    )
                )
            }
            if (hasGuildToSync) {
                val gKey = guildSelection.resolvedGuild?.guildKey
                val p = gKey?.let { uiState.sourceFreshness[DataFreshnessPolicy.guildScopeKey(it)] }
                val obs = maxOf(guildSyncObservedMs ?: 0L, p?.dataObservedAtMs ?: 0L).takeIf { it > 0L }
                val synced = maxOf(p?.lastSyncedAtMs ?: 0L, obs ?: 0L).takeIf { it > 0L }
                add(
                    DataFreshnessPolicy.evaluate(
                        source = FreshnessSource.GUILD_ROSTER,
                        nowMs = currentNowMs,
                        lastSyncedAtMs = synced,
                        dataObservedAtMs = obs,
                        lastAttemptFailed = summary?.guildOutcome == SyncSourceOutcome.FAILED
                    )
                )
            }
            if (hasLuaFilesToSync) {
                val anyMod = uiState.linkedLuaFiles.any { file ->
                    val cur = uiState.linkedLuaSourceModifiedMsByUri[file.uriString]
                    val prev = file.lastSyncedSourceModifiedMs
                    cur != null && prev != null && cur > prev
                }
                val anyErr = uiState.linkedLuaFiles.any { !it.lastError.isNullOrBlank() }
                add(
                    DataFreshnessPolicy.evaluate(
                        source = FreshnessSource.LINKED_SAVED_VARIABLES,
                        nowMs = currentNowMs,
                        lastSyncedAtMs = luaSyncObservedMs,
                        dataObservedAtMs = luaSyncObservedMs,
                        lastAttemptFailed = anyErr || summary?.luaOutcome == SyncSourceOutcome.FAILED,
                        isSourceFileModified = anyMod,
                        scanNoun = "sync"
                    )
                )
            }
            val ahScope = DataFreshnessPolicy.ahMarketScopeKey(uiState.region, uiState.ruleset, uiState.faction)
            val ahP = uiState.sourceFreshness[ahScope]
            val ahObs = maxOf(ahSyncObservedMs ?: 0L, ahP?.dataObservedAtMs ?: 0L).takeIf { it > 0L }
            val ahSynced = maxOf(uiState.marketLastCheckedAtMs, ahP?.lastSyncedAtMs ?: 0L, ahObs ?: 0L).takeIf { it > 0L }
            add(
                DataFreshnessPolicy.evaluate(
                    source = FreshnessSource.AH_MARKET,
                    nowMs = currentNowMs,
                    lastSyncedAtMs = ahSynced,
                    dataObservedAtMs = ahObs,
                    lastAttemptFailed = summary?.marketOutcome == SyncSourceOutcome.FAILED &&
                        !connectivityStatus.ahSupersededAfterSyncFailure
                )
            )
        }
        DataFreshnessPolicy.evaluateSyncAll(
            evaluations = evals,
            isScanning = busySyncing,
            nowMs = currentNowMs
        )
    }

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
                        activeHeroKeepsakes = roomVisibleKeepsakes,
                        currentNowMs = currentNowMs,
                        hearthReaction = hearthReaction,
                        onMaruTapped = {
                            if (activeHero != null) {
                                val opening = !companionTrayOpen
                                companionTrayOpen = opening
                                if (opening) {
                                    companionTrayMode = CompanionTrayMode.SPEECH
                                    selectedCompanionObservationKey = companionSnapshot.unsolicitedObservation?.observationKey
                                        ?: companionSnapshot.allObservations.firstOrNull()?.observationKey
                                    if (companionSnapshot.ambientMood == CompanionAmbientMood.WARM_MILESTONE) {
                                        hearthReaction.triggerMilestoneWarmth(reducedMotion)
                                    } else {
                                        hearthReaction.triggerCompanionAttentive(reducedMotion)
                                    }
                                }
                            }
                        }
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
                                        activeClass = activeHero.wowClass,
                                        reducedMotion = reducedMotion,
                                        syncScopeLabel = syncScopeLabel,
                                        showSuccessOnComplete = !isOffline,
                                        heroKey = activeHero.id,
                                        fillMaxWidth = true,
                                        idleSubtitle = if (isOffline) null else syncAllFreshness.buttonSubLabel,
                                        freshnessTier = if (isOffline) null else syncAllFreshness.tier,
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
                                        activeClass = activeHero.wowClass,
                                        reducedMotion = reducedMotion,
                                        syncScopeLabel = syncScopeLabel,
                                        showSuccessOnComplete = !isOffline,
                                        heroKey = activeHero.id,
                                        fillMaxWidth = false,
                                        idleSubtitle = if (isOffline) null else syncAllFreshness.buttonSubLabel,
                                        freshnessTier = if (isOffline) null else syncAllFreshness.tier,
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
                                val quietSelection = activeQuietGreetingPin.selection
                                val linkedMemory = quietSelection?.linkedMemoryId?.let { targetId ->
                                    uiState.sketchbookMemories.firstOrNull { it.id == targetId }
                                }
                                val linkedKeepsake = if (linkedMemory == null) {
                                    quietSelection?.linkedKeepsakeId?.let { targetId ->
                                        hearthKeepsakesList.firstOrNull { it.id == targetId }
                                    }
                                } else {
                                    null
                                }
                                val canOpenRememberedDetail = linkedMemory != null || linkedKeepsake != null
                                val openRememberedDetail: () -> Unit = {
                                    when {
                                        linkedMemory != null &&
                                            linkedMemory.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                                            linkedMemory.incomingItem != null -> {
                                            selectedSketchMemoryId = linkedMemory.id
                                            reopenSketchbookAfterDetailDismiss = false
                                            activeItemSheet = buildImmutableSketchComparisonSheetData(
                                                sketch = linkedMemory,
                                                marketItems = uiState.marketItems,
                                                marketPoolLabel = marketFullLabel,
                                                nowMs = currentNowMs,
                                                allMemories = uiState.sketchbookMemories,
                                                campfireMemoryForCharacter = uiState.campfireMemoriesByKey[linkedMemory.characterKey]
                                                    ?: uiState.campfireMemory
                                            ) to true
                                        }
                                        linkedMemory != null -> {
                                            selectedSketchMemoryId = linkedMemory.id
                                            sketchbookFilterByActiveHero = activeHero != null &&
                                                linkedMemory.characterId == activeHero.id
                                            unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                                            sketchbookOpen = true
                                        }
                                        linkedKeepsake != null -> {
                                            directInspectedKeepsake = linkedKeepsake
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (canOpenRememberedDetail) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)
                                            } else {
                                                MaterialTheme.maruColors.cardBorder
                                            }
                                        ),
                                        tonalElevation = 0.dp,
                                        shadowElevation = 0.dp,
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
                                            val textContainerModifier = if (canOpenRememberedDetail) {
                                                Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(
                                                        role = Role.Button,
                                                        onClickLabel = "Open remembered moment",
                                                        onClick = openRememberedDetail
                                                    )
                                                    .heightIn(min = 36.dp)
                                                    .padding(vertical = 3.dp)
                                                    .testTag("campfire_quiet_memory_tap")
                                            } else {
                                                Modifier
                                                    .weight(1f)
                                                    .padding(vertical = 3.dp)
                                            }
                                            Box(
                                                modifier = textContainerModifier,
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Text(
                                                    text = quietGreetingText,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.testTag("campfire_quiet_greeting_text")
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(ChronicleBadgeCornerRadius))
                                                    .clickable(
                                                        role = Role.Button,
                                                        onClickLabel = if (canOpenRememberedDetail) {
                                                            "Open remembered moment"
                                                        } else {
                                                            "Open Sketchbook"
                                                        },
                                                        onClick = {
                                                            if (canOpenRememberedDetail) {
                                                                openRememberedDetail()
                                                            } else {
                                                                unseenKeepsakesAtSheetOpen = unseenKeepsakeIds
                                                                sketchbookOpen = true
                                                            }
                                                        }
                                                    )
                                                    .heightIn(min = 36.dp)
                                                    .padding(horizontal = 6.dp, vertical = 4.dp)
                                                    .testTag("campfire_quiet_open_sketchbook")
                                            ) {
                                                Text(
                                                    text = if (canOpenRememberedDetail) "Memory" else "Sketchbook",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (canOpenRememberedDetail) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.maruColors.mutedText
                                                    },
                                                    maxLines = 1
                                                )
                                                Icon(
                                                    imageVector = Icons.Filled.ChevronRight,
                                                    contentDescription = null,
                                                    tint = if (canOpenRememberedDetail) {
                                                        MaterialTheme.colorScheme.primary
                                                    } else {
                                                        MaterialTheme.maruColors.mutedText
                                                    },
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            } else if (!companionTrayOpen &&
                                !isExplicitQuietSilence &&
                                guildMoment == null &&
                                companionSnapshot.unsolicitedObservation != null
                            ) {
                                val obs = companionSnapshot.unsolicitedObservation
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("campfire_living_observation_bubble")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = obs.headline,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        selectedCompanionObservationKey = obs.observationKey
                                                        companionTrayMode = CompanionTrayMode.OBSERVATION_DETAIL
                                                        companionTrayOpen = true
                                                        hearthReaction.triggerCompanionAttentive(reducedMotion)
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.testTag("campfire_living_observation_respond")
                                                ) {
                                                    Text("Talk with Maru", style = MaterialTheme.typography.labelMedium)
                                                }
                                                Spacer(modifier = Modifier.weight(1f))
                                                TextButton(
                                                    onClick = { onAcknowledgeArrival(obs.observationKey) },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.testTag("campfire_living_observation_ack")
                                                ) {
                                                    Text(
                                                        "Got it",
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = MaterialTheme.maruColors.mutedText
                                                    )
                                                }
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

                    if (companionTrayOpen && activeHero != null) {
                        CampfireCompanionFiresideTray(
                            snapshot = companionSnapshot,
                            mode = companionTrayMode,
                            selectedObservationKey = selectedCompanionObservationKey,
                            selectedMemoryIndex = selectedCompanionMemoryIndex,
                            aiReflection = uiState.askMaru.activeReflection,
                            isAiSending = uiState.askMaru.isSending,
                            isAiReady = uiState.askMaru.isReadyForAiReflection && onRequestAiReflection != null,
                            onSelectMode = { nextMode -> companionTrayMode = nextMode },
                            onCycleMemory = {
                                val count = companionSnapshot.recallableMemories.size
                                if (count > 0) {
                                    selectedCompanionMemoryIndex = (selectedCompanionMemoryIndex + 1) % count
                                }
                            },
                            onAcknowledgeObservation = { obsKey ->
                                onAcknowledgeArrival(obsKey)
                            },
                            onOpenMemoryLink = openCompanionMemoryLink,
                            onSuggestionAction = handleCompanionSuggestionAction,
                            onRequestGeminiReflection = { topic, focusedObs ->
                                val req = onRequestAiReflection ?: return@CampfireCompanionFiresideTray
                                companionTrayMode = CompanionTrayMode.AI_REFLECTION
                                val prompt = LivingCompanionEngine.buildGeminiReflectionPrompt(
                                    topic = topic,
                                    focusedObservation = focusedObs,
                                    hero = activeHero,
                                    todaySuggestions = companionSnapshot.todaySuggestions
                                )
                                val fallbackHeadline = focusedObs?.headline ?: companionSnapshot.todayIntroLine
                                val fallbackSummary = focusedObs?.followUpDetail
                                    ?: companionSnapshot.todaySuggestions.firstOrNull()?.whyRelevant
                                    ?: companionSnapshot.quietLine
                                req(topic, prompt, fallbackHeadline, fallbackSummary)
                            },
                            onStopAiReflection = onStopAiReflection,
                            onDismissAiReflection = {
                                onDismissAiReflection?.invoke()
                                companionTrayMode = CompanionTrayMode.SPEECH
                            },
                            onOpenAiSettings = onOpenAiSettings,
                            onClose = {
                                companionTrayOpen = false
                                companionTrayMode = CompanionTrayMode.SPEECH
                            }
                        )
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

        // 3. Interactive Hearth Prompts: responsive action group with unified Chronicle Sketchbook bar
        if (activeHero != null || uiState.sketchbookMemories.isNotEmpty() || hearthKeepsakesList.isNotEmpty()) {
            item(key = "campfire_prompt_controls") {
                val sketchCount = if (activeHero != null) {
                    activeHeroMemories.size + activeHeroKeepsakes.size
                } else {
                    uiState.sketchbookMemories.size + hearthKeepsakesList.size
                }
                val sketchLabel = if (sketchCount > 0) "Sketchbook ($sketchCount)" else "Sketchbook"
                val sketchBadge = if (unseenKeepsakeIds.isNotEmpty()) "New" else null
                val entryKeepsakeKinds = remember(activeHero?.id, unlockedKeepsakeKinds, hearthKeepsakesList) {
                    if (activeHero != null) {
                        unlockedKeepsakeKinds
                    } else {
                        hearthKeepsakesList.mapTo(mutableSetOf()) { it.kind }
                    }
                }
                val totalVisibleKeepsakeKinds = remember(entryKeepsakeKinds) {
                    HearthKeepsakeKind.visibleEntries(entryKeepsakeKinds).size
                }
                val keepsakeCountPill = "${entryKeepsakeKinds.size}/$totalVisibleKeepsakeKinds"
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
                                chronicleCountPill = keepsakeCountPill,
                                chronicleCountPillTag = "campfire_sketchbook_keepsake_pill",
                                useSplitChronicleLayout = true,
                                isChronicleAccent = true,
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
                                    chronicleCountPill = keepsakeCountPill,
                                    chronicleCountPillTag = "campfire_sketchbook_keepsake_pill",
                                    useSplitChronicleLayout = false,
                                    isChronicleAccent = true,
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
                                    chronicleCountPill = keepsakeCountPill,
                                    chronicleCountPillTag = "campfire_sketchbook_keepsake_pill",
                                    useSplitChronicleLayout = true,
                                    isChronicleAccent = true,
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
                                    chronicleCountPill = keepsakeCountPill,
                                    chronicleCountPillTag = "campfire_sketchbook_keepsake_pill",
                                    useSplitChronicleLayout = true,
                                    isChronicleAccent = true,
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
                            marketItems = uiState.marketItems,
                            marketHistoriesByItemId = uiState.marketHistoriesByItemId,
                            scanObservedMs = scanObservedMs,
                            nowMs = currentNowMs,
                            onTapItem = { offer ->
                                val cachedHistory = uiState.marketHistoriesByItemId[offer.item.itemId]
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
                                    priceHistory = cachedHistory,
                                    showPriceHistory = cachedHistory != null,
                                    nowMs = currentNowMs
                                )
                                activeItemSheet = sheet to false
                            },
                            onTapCompare = { offer ->
                                val cachedHistory = uiState.marketHistoriesByItemId[offer.item.itemId]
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
                                    priceHistory = cachedHistory,
                                    showPriceHistory = cachedHistory != null,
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

        // 3b. Compact Attune progress card (only when matched with a verified next step, stale last-known state, ambiguous match, or awaiting verified definitions)
        if (attuneEvaluation.shouldShowCampfireCard) {
            item(key = "campfire_attune_card") {
                CampfireAttuneCard(
                    evaluation = attuneEvaluation,
                    onOpenBreakdown = { attuneBreakdownOpen = true },
                    onSync = onSync,
                    busySyncing = busySyncing,
                    selectedChainId = selectedAttuneChainId,
                    onSelectChain = { selectedAttuneChainId = it },
                    onSkipChain = handleSkipAttuneChain,
                    skippedChainCount = uiState.skippedAttuneChainIds.size,
                    onRestoreSkippedChains = onRestoreSkippedAttuneChains
                )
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
                activeCharacter = activeHero,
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

@Composable
private fun HearthPromptButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTag: String? = null,
    chronicleCountPill: String? = null,
    chronicleCountPillTag: String? = null,
    useSplitChronicleLayout: Boolean = false,
    isChronicleAccent: Boolean = false
) {
    val chronicle = if (isChronicleAccent) rememberHearthChroniclePalette() else null
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = when {
            isChronicleAccent && selected -> chronicle!!.pillContainer
            isChronicleAccent -> chronicle!!.triggerContainer
            selected -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = when {
                isChronicleAccent && selected -> chronicle!!.accent
                isChronicleAccent -> chronicle!!.triggerBorder
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.maruColors.cardBorder
            }
        ),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .heightIn(min = 48.dp)
            .then(
                if (isChronicleAccent) {
                    Modifier.semantics {
                        this[HearthChronicleSemantics.triggerStyle] = "chronicle_gold"
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val labelColor = when {
            isChronicleAccent && selected -> chronicle!!.accentText
            isChronicleAccent -> MaterialTheme.colorScheme.onSurface
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        }
        val labelText = if (isChronicleAccent) {
            val parenStart = label.indexOf('(')
            val tabularFamily = maruTabularFontFamily()
            val countTint = MaterialTheme.maruColors.mutedText
            buildAnnotatedString {
                if (parenStart > 0) {
                    // Keep the preceding space in normal sans-serif so tabular digits sit cleanly beside the label
                    append(label.substring(0, parenStart))
                    withStyle(SpanStyle(fontFamily = tabularFamily, color = countTint)) {
                        append(label.substring(parenStart))
                    }
                } else {
                    append(label)
                }
            }
        } else {
            null
        }

        if (isChronicleAccent && chronicle != null && useSplitChronicleLayout) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = chronicle.accentText,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = labelText!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        HearthChronicleBadgeChip(
                            text = badgeText,
                            tint = chronicle.accentText,
                            containerColor = chronicle.pillContainer,
                            borderColor = chronicle.pillBorder,
                            modifier = if (badgeTag != null) Modifier.testTag(badgeTag) else Modifier
                        )
                    }
                    if (!chronicleCountPill.isNullOrBlank()) {
                        HearthChronicleBadgeChip(
                            text = chronicleCountPill,
                            tint = chronicle.accentText,
                            containerColor = chronicle.pillContainer,
                            borderColor = chronicle.pillBorder,
                            tabular = true,
                            modifier = if (chronicleCountPillTag != null) Modifier.testTag(chronicleCountPillTag) else Modifier
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = when {
                        isChronicleAccent && chronicle != null -> chronicle.accentText
                        selected -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(16.dp)
                )
                if (labelText != null) {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = labelColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!badgeText.isNullOrBlank()) {
                    if (isChronicleAccent && chronicle != null) {
                        HearthChronicleBadgeChip(
                            text = badgeText,
                            tint = chronicle.accentText,
                            containerColor = chronicle.pillContainer,
                            borderColor = chronicle.pillBorder,
                            modifier = if (badgeTag != null) Modifier.testTag(badgeTag) else Modifier
                        )
                    } else {
                        HearthMetaPill(
                            text = badgeText,
                            tint = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f),
                            modifier = if (badgeTag != null) Modifier.testTag(badgeTag) else Modifier
                        )
                    }
                } else if (isChronicleAccent && chronicle != null && !chronicleCountPill.isNullOrBlank()) {
                    HearthChronicleBadgeChip(
                        text = chronicleCountPill,
                        tint = chronicle.accentText,
                        containerColor = chronicle.pillContainer,
                        borderColor = chronicle.pillBorder,
                        tabular = true,
                        modifier = if (chronicleCountPillTag != null) Modifier.testTag(chronicleCountPillTag) else Modifier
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
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    marketHistoriesByItemId: Map<Int, com.example.domain.ItemPriceHistoryRecord> = emptyMap(),
    scanObservedMs: Long? = null,
    nowMs: Long = System.currentTimeMillis(),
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
                        val marketComparison = remember(
                            offer,
                            hero.region,
                            hero.ruleset,
                            hero.faction,
                            marketItems[offer.item.itemId],
                            marketHistoriesByItemId[offer.item.itemId],
                            scanObservedMs,
                            nowMs
                        ) {
                            com.example.domain.GearMarketComparison.evaluateForOffer(
                                offer = offer,
                                region = hero.region,
                                ruleset = hero.ruleset,
                                faction = hero.faction,
                                marketItem = marketItems[offer.item.itemId],
                                history = marketHistoriesByItemId[offer.item.itemId],
                                currentObservedAtMs = scanObservedMs,
                                nowMs = nowMs
                            )
                        }
                        HearthItemSummaryRow(
                            name = ItemDisplayResolver.displayOfferName(offer),
                            slot = offer.item.slot,
                            rarity = offer.item.rarity,
                            subtitle = "Replaces $resolvedReplacedFind",
                            priceCopper = offer.ahPriceCopper,
                            marketLabel = marketShortLabel,
                            quoteAgeLabel = quoteAgeLabel,
                            pointsDeltaLabel = offerPctBadge,
                            itemId = offer.item.itemId.takeIf { it > 0 }
                        )
                        if (marketComparison?.compactCardLabel != null) {
                            com.example.ui.components.GearMarketComparisonIndicator(
                                comparison = marketComparison,
                                modifier = Modifier.testTag("campfire_find_price_comparison_${offer.item.itemId}")
                            )
                        }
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
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Confirmed progress",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val observedTs = gearMemory?.observed?.takeIf { it > 0L } ?: summary?.checked?.takeIf { it > 0L }
                val headerMeta = listOfNotNull(
                    hero.name.takeIf { it.isNotBlank() },
                    observedTs?.let { formatRelativeAge(it, nowMs) }
                ).joinToString(" · ")
                if (headerMeta.isNotBlank()) {
                    Text(
                        text = headerMeta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                                    pointsDeltaLabel = ptsPill,
                                    itemId = gear.itemId.takeIf { it > 0 },
                                    iconName = gear.iconName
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

@Composable
private fun CampfireSyncAllPillButton(
    busySyncing: Boolean,
    activeClass: com.example.domain.WowClass?,
    reducedMotion: Boolean,
    syncScopeLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showSuccessOnComplete: Boolean = true,
    heroKey: String? = null,
    fillMaxWidth: Boolean = false,
    idleSubtitle: String? = null,
    freshnessTier: DataFreshnessTier? = null
) {
    MaruSyncActionButton(
        idleLabel = "Gather Latest",
        syncingLabel = "Scouting Realm…",
        doneLabel = "Up to Date",
        isSyncing = busySyncing,
        enabled = true,
        activeClass = activeClass,
        reducedMotion = reducedMotion,
        buttonSize = MaruSyncButtonSize.HERO,
        showSuccessOnComplete = showSuccessOnComplete,
        stateResetKey = heroKey,
        fillMaxWidth = fillMaxWidth,
        idleContentDescription = "Gather latest for $syncScopeLabel",
        syncingContentDescription = "Scouting realm, syncing $syncScopeLabel",
        doneContentDescription = "Up to date, $syncScopeLabel synced",
        idleIconTag = "campfire_sync_icon_idle",
        syncingIconTag = "campfire_sync_icon_syncing",
        doneIconTag = "campfire_sync_icon_done",
        idleSubtitle = idleSubtitle,
        freshnessTier = freshnessTier,
        onClick = onClick,
        modifier = modifier
    )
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
                            style = MaterialTheme.typography.bodySmall,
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

internal enum class CampfireScenePose {
    QUIET_SLEEP,
    QUIET_PEEK,
    AWAKE_IDLE,
    AWAKE_SYNCING,
    AWAKE_POSITIVE
}

internal fun resolveCampfireScenePose(
    isQuietSleepMode: Boolean,
    isQuietPeeking: Boolean,
    isSyncing: Boolean,
    maruMood: CampfireMaruMood
): CampfireScenePose = when {
    isQuietSleepMode && isQuietPeeking -> CampfireScenePose.QUIET_PEEK
    isQuietSleepMode -> CampfireScenePose.QUIET_SLEEP
    isSyncing -> CampfireScenePose.AWAKE_SYNCING
    maruMood == CampfireMaruMood.ALERT_POST_SYNC -> CampfireScenePose.AWAKE_POSITIVE
    else -> CampfireScenePose.AWAKE_IDLE
}

@androidx.annotation.DrawableRes
internal fun resolveCampfireSceneDrawableRes(
    pose: CampfireScenePose,
    mascot: MaruMascotContext,
    showClosedEyes: Boolean = false
): Int = when (pose) {
    CampfireScenePose.QUIET_SLEEP -> MaruMascotResolver.quietSleepDrawableRes()
    CampfireScenePose.QUIET_PEEK -> MaruMascotResolver.quietPeekDrawableRes()
    CampfireScenePose.AWAKE_IDLE,
    CampfireScenePose.AWAKE_SYNCING,
    CampfireScenePose.AWAKE_POSITIVE -> {
        val blinkRes = MaruMascotResolver.resolveBlinkDrawableRes(
            scene = MaruMascotScene.CAMPFIRE_HERO,
            activeClass = mascot.activeClass,
            matchClassLook = mascot.matchClassLook
        )
        if (showClosedEyes && blinkRes != null) {
            blinkRes
        } else {
            MaruMascotResolver.resolveDrawableRes(
                scene = MaruMascotScene.CAMPFIRE_HERO,
                activeClass = mascot.activeClass,
                matchClassLook = mascot.matchClassLook
            )
        }
    }
}

internal data class CampfireTapMotionState(
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val translationYDp: Float = 0f,
    val lightEnvelope: Float = 0f
)

/**
 * Computes the atmospheric hearth glow envelope for tapping or petting Maru by the hearth
 * while keeping the tavern illustration completely grounded and steady (zero whole-image
 * shake, tilt, or wobble). Under [reducedMotion], only a calm static glow envelope is returned.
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

/**
 * Subtle 9-class environmental accents for the Quiet Sleep (`quiet_sleep` / `quiet_peek`) scene:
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
    if (reducedMotion) {
        Image(
            painter = painterResource(MaruMascotResolver.quietSleepClassOverlayRes(activeClass)),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .testTag("campfire_quiet_class_overlay_${activeClass.name.lowercase()}")
        )
    } else {
        Crossfade(
            targetState = activeClass,
            animationSpec = tween(durationMillis = 300),
            modifier = Modifier.fillMaxSize(),
            label = "quiet_hearth_class_prop_crossfade"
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
}

@Composable
private fun CampfireScenePoseArtwork(
    pose: CampfireScenePose,
    mascot: MaruMascotContext,
    isWideScene: Boolean,
    showClassHero: Boolean,
    showClosedEyes: Boolean,
    showFallbackAck: Boolean,
    wideSceneAlignment: Alignment,
    heroClassBorderAccent: Color?
) {
    val drawableRes = resolveCampfireSceneDrawableRes(
        pose = pose,
        mascot = mascot,
        showClosedEyes = showClosedEyes
    )
    when (pose) {
        CampfireScenePose.QUIET_SLEEP,
        CampfireScenePose.QUIET_PEEK -> {
            val isPeeking = pose == CampfireScenePose.QUIET_PEEK
            val quietDescription = if (isPeeking) {
                "Maru lifting one ear and peeking sleepily from the hearth rug"
            } else {
                "Maru curled asleep beside the tavern fireplace"
            }
            Image(
                painter = painterResource(drawableRes),
                contentDescription = quietDescription,
                contentScale = ContentScale.Crop,
                alignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(if (isPeeking) "campfire_maru_quiet_peek" else "campfire_maru_quiet_sleep")
            )
        }

        CampfireScenePose.AWAKE_IDLE,
        CampfireScenePose.AWAKE_SYNCING,
        CampfireScenePose.AWAKE_POSITIVE -> {
            if (isWideScene) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(drawableRes),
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
                // Single-dog fallback composition: steady dog-free hearth backdrop + rounded-card class portrait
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
                            painter = painterResource(drawableRes),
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
    hearthReaction: HearthHeroReactionState,
    onMaruTapped: () -> Unit = {}
) {
    val showClassHero = mascot.matchClassLook &&
        MaruMascotResolver.hasCustomArtworkFor(MaruMascotScene.CAMPFIRE_HERO, mascot.activeClass)
    val isWideScene = MaruMascotResolver.hasDedicatedWideScene(
        scene = MaruMascotScene.CAMPFIRE_HERO,
        wowClass = mascot.activeClass,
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
    val scenePose = resolveCampfireScenePose(
        isQuietSleepMode = isQuietSleepMode,
        isQuietPeeking = hearthReaction.isQuietPeeking,
        isSyncing = hearthReaction.isSyncingActive,
        maruMood = maruMood
    )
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
    val ambientMotionActive = !reducedMotion && !LocalInspectionMode.current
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
    val tapMotion = computeCampfireTapMotion(
        progress = tapMotionProgress,
        isLongPressPet = hearthReaction.isLongPressPetting,
        isQuietSleepMode = isQuietSleepMode,
        reducedMotion = reducedMotion
    )
    val syncFlare = when {
        reducedMotion -> 0f
        hearthReaction.isSyncingActive -> 0.55f
        hearthReaction.isSyncBurstActive -> sin(hearthReaction.syncBurstProgress.coerceIn(0f, 1f) * PI).toFloat() * 0.65f
        else -> 0f
    }
    val postSyncGlow = if (maruMood == CampfireMaruMood.ALERT_POST_SYNC) 0.28f else 0f
    val combinedFlare = maxOf(
        hearthFlareStrength,
        tapMotion.lightEnvelope * 0.55f,
        syncFlare,
        postSyncGlow
    ).coerceIn(0f, 1f)

    // Tappable Maru Hearth Artwork (state-driven Crossfade across existing drawables + HearthAmbientOverlay)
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
                        onMaruTapped()
                    }
                )
                .testTag("campfire_maru_tap_target")
        ) {
            key(activeHero?.id, mascot.activeClass, mascot.matchClassLook) {
                if (reducedMotion) {
                    CampfireScenePoseArtwork(
                        pose = scenePose,
                        mascot = mascot,
                        isWideScene = isWideScene,
                        showClassHero = showClassHero,
                        showClosedEyes = showClosedEyes,
                        showFallbackAck = showFallbackAck,
                        wideSceneAlignment = wideSceneAlignment,
                        heroClassBorderAccent = heroClassBorderAccent
                    )
                } else {
                    Crossfade(
                        targetState = scenePose,
                        animationSpec = tween(durationMillis = 300),
                        label = "campfire_scene_pose_crossfade"
                    ) { pose ->
                        CampfireScenePoseArtwork(
                            pose = pose,
                            mascot = mascot,
                            isWideScene = isWideScene,
                            showClassHero = showClassHero,
                            showClosedEyes = showClosedEyes,
                            showFallbackAck = showFallbackAck,
                            wideSceneAlignment = wideSceneAlignment,
                            heroClassBorderAccent = heroClassBorderAccent
                        )
                    }
                }
            }

            if (isQuietSleepMode) {
                QuietSleepClassEnvironmentalAccents(
                    activeClass = activeHero?.wowClass ?: mascot.activeClass,
                    reducedMotion = reducedMotion
                )
                com.example.ui.components.HearthRoomKeepsakeOverlay(
                    unlockedKinds = unlockedKeepsakeKinds,
                    ambientPhaseState = null,
                    reducedMotion = reducedMotion
                )
            }

            // Lightweight warm firelight glow + slow delicate rising embers (static glow only under reducedMotion)
            HearthAmbientOverlay(
                style = HearthAmbientStyle.CAMPFIRE,
                reducedMotion = reducedMotion,
                isActive = ambientMotionActive,
                isRoomActive = !isQuietSleepMode,
                glowCenterXFraction = when {
                    isQuietSleepMode -> 0.42f
                    isFallbackPortraitLayout -> 0.21f
                    else -> 0.42f
                },
                glowCenterYFraction = when {
                    isQuietSleepMode -> 0.44f
                    isFallbackPortraitLayout -> 0.46f
                    else -> 0.44f
                },
                flareIntensity = combinedFlare,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(
                        if (ambientMotionActive) "campfire_ambient_effects_active"
                        else "campfire_ambient_effects_frozen"
                    )
            )

            // Lightweight semantic state hooks (visual warmth is unified into HearthAmbientOverlay above)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("campfire_mood_${maruMood.name.lowercase()}")
            )
            if (isQuietSleepMode && hearthReaction.isQuietPeeking && hearthReaction.showQuietTapSleepyZs) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("campfire_sleep_blink_effect")
                )
            }
            if (!reducedMotion && (hearthReaction.isSyncingActive || hearthReaction.isSyncBurstActive)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("campfire_sync_ember_burst")
                )
            }
            if (showAwakeTapEffect || showPetSparkEffect) {
                Box(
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
                text = "Tap Maru to talk by the fire, or hold to pet.",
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
    activeCharacter: ForeverCharacter?,
    marketItems: Map<Int, MarketItemSnapshot>,
    isJournalatorLinked: Boolean,
    busySyncing: Boolean,
    nowMs: Long,
    onLinkLuaFiles: (() -> Unit)?,
    onSync: () -> Unit,
    onInspectItem: (Int) -> Unit
) {
    var preferredScope by remember(activeCharacter?.id) {
        mutableStateOf(JournalatorMilestoneScope.CHARACTER)
    }
    val resolved = if (snapshot != null && snapshot.hasAnyActivity) {
        snapshot.resolveForCharacter(activeCharacter, preferredScope)
    } else {
        null
    }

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
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Hearth & Ledger Milestones",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val headerMeta = if (resolved != null) {
                    val scopeBadge = if (
                        resolved.scope == JournalatorMilestoneScope.ALL_CHARACTERS &&
                        !resolved.canToggleScope
                    ) {
                        "Account-wide"
                    } else {
                        null
                    }
                    val realmLabel = resolved.realmBuckets.firstOrNull()?.takeIf { resolved.realmBuckets.size == 1 }
                    val ageLabel = resolved.syncedAtMs.takeIf { it > 0L }?.let { formatRelativeAge(it, nowMs) }
                    listOfNotNull(scopeBadge, realmLabel, ageLabel).joinToString(" · ").ifBlank { "Journalator" }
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

            if (resolved == null) {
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
                if (resolved.canToggleScope && activeCharacter != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = resolved.scope == JournalatorMilestoneScope.CHARACTER,
                            onClick = { preferredScope = JournalatorMilestoneScope.CHARACTER },
                            label = {
                                Text(
                                    text = activeCharacter.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .heightIn(min = 48.dp)
                                .testTag("campfire_milestones_scope_character")
                        )
                        FilterChip(
                            selected = resolved.scope == JournalatorMilestoneScope.ALL_CHARACTERS,
                            onClick = { preferredScope = JournalatorMilestoneScope.ALL_CHARACTERS },
                            label = {
                                Text(
                                    text = "All chars",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("campfire_milestones_scope_all")
                        )
                    }
                }

                resolved.attributionNote?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("campfire_milestones_attribution_note")
                    )
                }

                if (resolved.hasAnyActivity) {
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
                                    text = formatGoldCompact(resolved.totalGrossSoldCopper),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = maruTabularFontFamily(),
                                    color = MaterialTheme.maruColors.dealGreen,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatLedgerInteger(resolved.totalUnitsSold)} unit${if (resolved.totalUnitsSold == 1L) "" else "s"} sold",
                                    style = MaterialTheme.typography.labelSmall,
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
                                    text = formatGoldCompact(resolved.totalSpentCopper),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = maruTabularFontFamily(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${formatLedgerInteger(resolved.totalUnitsBought)} unit${if (resolved.totalUnitsBought == 1L) "" else "s"} bought",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Trophies & reliability highlights
                    val highlightCount = listOfNotNull(
                        resolved.biggestSingleSale,
                        resolved.topVolumeStaple,
                        resolved.cleanSheetHighlight
                    ).size
                    var renderedHighlights = 0

                    resolved.biggestSingleSale?.let { sale ->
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

                    resolved.topVolumeStaple?.let { staple ->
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

                    resolved.cleanSheetHighlight?.let { clean ->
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

private enum class CompanionTrayMode {
    SPEECH,
    OBSERVATION_DETAIL,
    REMEMBERED,
    WHAT_TODAY,
    AI_REFLECTION
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CampfireCompanionFiresideTray(
    snapshot: CompanionSnapshot,
    mode: CompanionTrayMode,
    selectedObservationKey: String?,
    selectedMemoryIndex: Int,
    aiReflection: CompanionAiReflection?,
    isAiSending: Boolean,
    isAiReady: Boolean,
    onSelectMode: (CompanionTrayMode) -> Unit,
    onCycleMemory: () -> Unit,
    onAcknowledgeObservation: (String) -> Unit,
    onOpenMemoryLink: (memoryId: String?, keepsakeId: String?) -> Unit,
    onSuggestionAction: (CompanionSuggestionAction) -> Unit,
    onRequestGeminiReflection: (CompanionReflectionTopic, LivingCompanionObservation?) -> Unit,
    onStopAiReflection: (() -> Unit)?,
    onDismissAiReflection: () -> Unit,
    onOpenAiSettings: (() -> Unit)?,
    onClose: () -> Unit
) {
    val activeObservation = snapshot.allObservations.firstOrNull { it.observationKey == selectedObservationKey }
        ?: snapshot.unsolicitedObservation
        ?: snapshot.allObservations.firstOrNull()
    val recalledMemories = snapshot.recallableMemories
    val currentRecalled = if (recalledMemories.isNotEmpty()) {
        recalledMemories[selectedMemoryIndex % recalledMemories.size]
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 14.dp)
            .testTag("campfire_companion_tray"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.34f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("campfire_companion_speech_bubble")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when (mode) {
                            CompanionTrayMode.SPEECH -> "By the fire"
                            CompanionTrayMode.OBSERVATION_DETAIL -> "What Maru noticed"
                            CompanionTrayMode.REMEMBERED -> "From the Sketchbook"
                            CompanionTrayMode.WHAT_TODAY -> "What shall we do today?"
                            CompanionTrayMode.AI_REFLECTION ->
                                aiReflection?.let {
                                    if (it.isFallbackLocal) "Maru · Local notes"
                                    else "Maru · Gemini ${it.modelShortBadge ?: ""}".trim()
                                } ?: "Reflecting with Gemini…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("campfire_companion_tray_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Return to quiet hearth",
                            tint = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                when (mode) {
                    CompanionTrayMode.SPEECH -> {
                        val headline = snapshot.unsolicitedObservation?.headline ?: snapshot.quietLine
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_companion_speech_text")
                        )
                        snapshot.unsolicitedObservation?.let { obs ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                TextButton(
                                    onClick = { onAcknowledgeObservation(obs.observationKey) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        "Got it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                            }
                        }
                    }

                    CompanionTrayMode.OBSERVATION_DETAIL -> {
                        if (activeObservation != null) {
                            Text(
                                text = activeObservation.headline,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("campfire_companion_speech_text")
                            )
                            activeObservation.followUpDetail?.takeIf { it.isNotBlank() }?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (activeObservation.linkedMemoryId != null) {
                                    TextButton(
                                        onClick = { onOpenMemoryLink(activeObservation.linkedMemoryId, null) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("campfire_companion_show_page")
                                    ) {
                                        Text("Show me that page.", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else if (activeObservation.linkedKeepsakeId != null) {
                                    TextButton(
                                        onClick = { onOpenMemoryLink(null, activeObservation.linkedKeepsakeId) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("campfire_companion_show_keepsake")
                                    ) {
                                        Text("Show me that keepsake.", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                Spacer(modifier = Modifier.weight(1f))
                                TextButton(
                                    onClick = { onAcknowledgeObservation(activeObservation.observationKey) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        "Got it",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "Nothing new in my notes yet — just a quiet hearth for now.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("campfire_companion_speech_text")
                            )
                        }
                    }

                    CompanionTrayMode.REMEMBERED -> {
                        if (currentRecalled != null) {
                            Text(
                                text = currentRecalled.headline,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("campfire_companion_speech_text")
                            )
                            currentRecalled.followUpDetail?.takeIf { it.isNotBlank() }?.let { detail ->
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (currentRecalled.linkedMemoryId != null) {
                                    TextButton(
                                        onClick = { onOpenMemoryLink(currentRecalled.linkedMemoryId, null) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("campfire_companion_show_page")
                                    ) {
                                        Text("Show me that page.", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else if (currentRecalled.linkedKeepsakeId != null) {
                                    TextButton(
                                        onClick = { onOpenMemoryLink(null, currentRecalled.linkedKeepsakeId) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("campfire_companion_show_keepsake")
                                    ) {
                                        Text("Show me that keepsake.", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                if (recalledMemories.size > 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                    TextButton(
                                        onClick = onCycleMemory,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("campfire_companion_next_memory")
                                    ) {
                                        Text("Another memory", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = "Our Sketchbook is still early. Sync after a few adventures and I'll have stories to flip back to.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("campfire_companion_speech_text")
                            )
                        }
                    }

                    CompanionTrayMode.WHAT_TODAY -> {
                        Text(
                            text = snapshot.todayIntroLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("campfire_companion_speech_text")
                        )
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.testTag("campfire_companion_today_list")
                        ) {
                            snapshot.todaySuggestions.forEach { suggestion ->
                                CampfireCompanionSuggestionRow(
                                    suggestion = suggestion,
                                    onAction = { onSuggestionAction(suggestion.action) }
                                )
                            }
                        }
                    }

                    CompanionTrayMode.AI_REFLECTION -> {
                        when {
                            isAiSending -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("campfire_companion_ai_loading"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Maru is thinking it over with Gemini…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (onStopAiReflection != null) {
                                        TextButton(
                                            onClick = onStopAiReflection,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.testTag("campfire_companion_ai_stop")
                                        ) {
                                            Text("Stop", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            aiReflection != null -> {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.testTag("campfire_companion_ai_reflection")
                                ) {
                                    Text(
                                        text = aiReflection.headline,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = aiReflection.summary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    aiReflection.fallbackReason?.takeIf { it.isNotBlank() }?.let { reason ->
                                        Text(
                                            text = reason,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.volatilityAmber
                                        )
                                    }
                                    aiReflection.caveats.take(2).forEach { caveat ->
                                        Text(
                                            text = "Note: $caveat",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.mutedText
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (aiReflection.isFallbackLocal && onOpenAiSettings != null) {
                                            TextButton(
                                                onClick = onOpenAiSettings,
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Text("AI Settings", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        TextButton(
                                            onClick = onDismissAiReflection,
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.testTag("campfire_companion_ai_dismiss")
                                        ) {
                                            Text("Done", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                            else -> {
                                Text(
                                    text = snapshot.quietLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        // Focused 2–3 contextual choices (plus explicit Gemini reflection only when AI-enhanced Maru is ready)
        val displayedChoices = remember(snapshot, mode, isAiReady, activeObservation, currentRecalled) {
            val base = snapshot.defaultChoices.filter { choice ->
                when (mode) {
                    CompanionTrayMode.WHAT_TODAY -> choice.id != CompanionChoiceId.WHAT_TODAY
                    CompanionTrayMode.REMEMBERED -> choice.id != CompanionChoiceId.REMEMBER_ANYTHING
                    CompanionTrayMode.OBSERVATION_DETAIL ->
                        choice.id != CompanionChoiceId.TELL_ME_MORE && choice.id != CompanionChoiceId.WHAT_NOTICED
                    CompanionTrayMode.SPEECH, CompanionTrayMode.AI_REFLECTION -> true
                }
            }
            buildList {
                addAll(base)
                if (mode != CompanionTrayMode.WHAT_TODAY && none { it.id == CompanionChoiceId.WHAT_TODAY }) {
                    add(CompanionInteractionChoice(CompanionChoiceId.WHAT_TODAY, "What shall we do today?"))
                }
                if (mode != CompanionTrayMode.REMEMBERED &&
                    snapshot.recallableMemories.isNotEmpty() &&
                    none { it.id == CompanionChoiceId.REMEMBER_ANYTHING }
                ) {
                    add(CompanionInteractionChoice(CompanionChoiceId.REMEMBER_ANYTHING, "Remember anything interesting?"))
                }
            }.let { list ->
                val nonAi = list.filterNot { it.usesGemini }.distinctBy { it.id }.take(3)
                val aiChoice = if (isAiReady && mode != CompanionTrayMode.AI_REFLECTION) {
                    val topic = when (mode) {
                        CompanionTrayMode.WHAT_TODAY -> CompanionReflectionTopic.WHAT_TODAY
                        CompanionTrayMode.REMEMBERED -> currentRecalled?.reflectionTopic ?: CompanionReflectionTopic.MEMORY_RECALL
                        CompanionTrayMode.OBSERVATION_DETAIL -> activeObservation?.reflectionTopic ?: CompanionReflectionTopic.MILESTONE
                        else -> activeObservation?.reflectionTopic ?: CompanionReflectionTopic.JOURNEY
                    }
                    CompanionInteractionChoice(
                        id = CompanionChoiceId.REFLECT_WITH_GEMINI,
                        label = "Reflect with Gemini",
                        usesGemini = true,
                        reflectionTopic = topic
                    )
                } else {
                    null
                }
                if (aiChoice != null) nonAi + aiChoice else nonAi
            }
        }

        if (displayedChoices.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("campfire_companion_choices")
            ) {
                displayedChoices.forEach { choice ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            when (choice.id) {
                                CompanionChoiceId.WHAT_NOTICED,
                                CompanionChoiceId.TELL_ME_MORE -> onSelectMode(CompanionTrayMode.OBSERVATION_DETAIL)
                                CompanionChoiceId.REMEMBER_ANYTHING -> onSelectMode(CompanionTrayMode.REMEMBERED)
                                CompanionChoiceId.WHAT_TODAY -> onSelectMode(CompanionTrayMode.WHAT_TODAY)
                                CompanionChoiceId.SHOW_PAGE -> onOpenMemoryLink(choice.linkedMemoryId, null)
                                CompanionChoiceId.SHOW_KEEPSAKE -> onOpenMemoryLink(null, choice.linkedKeepsakeId)
                                CompanionChoiceId.REFLECT_WITH_GEMINI -> {
                                    val topic = choice.reflectionTopic ?: CompanionReflectionTopic.JOURNEY
                                    val focused = when (mode) {
                                        CompanionTrayMode.REMEMBERED -> currentRecalled
                                        else -> activeObservation
                                    }
                                    onRequestGeminiReflection(topic, focused)
                                }
                            }
                        },
                        leadingIcon = if (choice.usesGemini) {
                            {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        } else {
                            null
                        },
                        label = {
                            Text(
                                text = choice.label,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        modifier = Modifier.testTag("campfire_companion_choice_${choice.id.name.lowercase()}")
                    )
                }
            }
        }
    }
}

@Composable
private fun CampfireCompanionSuggestionRow(
    suggestion: CompanionTodaySuggestion,
    onAction: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("campfire_today_suggestion_${suggestion.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = suggestion.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = suggestion.whyRelevant,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                suggestion.caveat?.takeIf { it.isNotBlank() }?.let { caveat ->
                    Text(
                        text = caveat,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
            TextButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.testTag("campfire_today_action_${suggestion.id}")
            ) {
                Text(suggestion.actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

