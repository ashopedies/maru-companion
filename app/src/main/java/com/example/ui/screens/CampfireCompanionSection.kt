package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.advisor.AskMaruUiState
import com.example.advisor.CompanionAiReflection
import com.example.data.AttuneCampfireEvaluation
import com.example.data.ActiveGuildSelection
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionChoiceId
import com.example.data.CompanionInteractionChoice
import com.example.data.CompanionReflectionTopic
import com.example.data.CompanionSnapshot
import com.example.data.CompanionSuggestionAction
import com.example.data.CompanionTodaySuggestion
import com.example.data.HearthKeepsakeRecord
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.LivingCompanionObservation
import com.example.data.MaruGreetingMemory
import com.example.data.MaruLine
import com.example.domain.CharacterProfessionEntry
import com.example.domain.ForeverCharacter
import com.example.ui.MaruUiState
import com.example.ui.theme.maruColors

/**
 * The Living Companion's Campfire UI: Maru's fireside tray, his unprompted note and the state behind them.
 *
 * Kept out of [CampfireScreen] on purpose. Every delegated `var` and nullable local declared in one
 * function multiplies the Kotlin compiler's smart-cast analysis, and adding this feature inline made
 * that function too expensive to compile. New companion UI belongs here, not in CampfireScreen.
 */
internal enum class CompanionTrayMode {
    SPEECH,
    OBSERVATION_DETAIL,
    REMEMBERED,
    WHAT_TODAY,
    AI_REFLECTION
}

@Stable
internal class CampfireCompanionTrayState(
    isOpen: Boolean = false,
    mode: CompanionTrayMode = CompanionTrayMode.SPEECH,
    memoryIndex: Int = 0,
    observationKey: String? = null,
    tapCount: Int = 0,
    replyText: String? = null,
    isReplyGesture: Boolean = false
) {
    var isOpen by mutableStateOf(isOpen)
        private set
    /** Taps he has noticed since the tray opened. */
    var tapCount by mutableIntStateOf(tapCount)
        private set
    /** His answer to the last tap, shown instead of his resting line. */
    var replyText by mutableStateOf(replyText)
        private set
    var isReplyGesture by mutableStateOf(isReplyGesture)
        private set
    /** Something he is about to say, once he can be seen saying it. */
    private var heldBack: MaruLine? = null
    /** Goes up whenever the player asks for something in the tray, so it can be scrolled into view. Not restored. */
    var revealRequests by mutableIntStateOf(0)
        private set
    var mode by mutableStateOf(mode)
        private set
    var memoryIndex by mutableIntStateOf(memoryIndex)
        private set
    var observationKey by mutableStateOf(observationKey)
        private set

    /** Opens on Maru's current line, or on the reflection he is still working on so it can be stopped. */
    fun open(snapshot: CompanionSnapshot, isReflecting: Boolean) {
        mode = if (isReflecting) CompanionTrayMode.AI_REFLECTION else CompanionTrayMode.SPEECH
        observationKey = (snapshot.unsolicitedObservation ?: snapshot.nextToNotice)?.observationKey
        clearReply()
        tapCount = 0
        isOpen = true
        revealRequests++
    }

    /**
     * Counts a tap and shows his answer to it. A null [line] leaves the last thing he said standing, and so does
     * [isHeldBack] until [sayHeldBack].
     */
    fun hear(line: MaruLine?, isReflecting: Boolean, isHeldBack: Boolean = false) {
        tapCount++
        heldBack = line
        if (!isHeldBack) sayHeldBack()
        if (!isReflecting) mode = CompanionTrayMode.SPEECH
    }

    fun sayHeldBack() {
        val line = heldBack ?: return
        heldBack = null
        replyText = line.text
        isReplyGesture = line.isGesture
    }

    /** Left alone for a while, he starts over: the next tap is a first tap again. */
    fun forgetTaps() {
        tapCount = 0
    }

    /** Puts [line] in place of an answer that no longer fits. Whatever the player is reading instead is left alone. */
    fun replaceReply(line: MaruLine): Boolean {
        if (!isOpen || mode != CompanionTrayMode.SPEECH || replyText == null) return false
        replyText = line.text
        isReplyGesture = line.isGesture
        return true
    }

    private fun clearReply() {
        heldBack = null
        replyText = null
        isReplyGesture = false
    }

    fun openObservation(key: String) {
        observationKey = key
        mode = CompanionTrayMode.OBSERVATION_DETAIL
        isOpen = true
        revealRequests++
    }

    fun show(next: CompanionTrayMode) {
        mode = next
        clearReply()
        revealRequests++
    }

    fun cycleMemory(count: Int) {
        if (count > 0) memoryIndex = (memoryIndex + 1) % count
    }

    fun close() {
        isOpen = false
        mode = CompanionTrayMode.SPEECH
        clearReply()
        tapCount = 0
    }

    companion object {
        val Saver: Saver<CampfireCompanionTrayState, Any> = listSaver(
            save = {
                listOf(
                    it.isOpen, it.mode.name, it.memoryIndex, it.observationKey,
                    it.tapCount, it.heldBack?.text ?: it.replyText, it.heldBack?.isGesture ?: it.isReplyGesture
                )
            },
            restore = { saved ->
                CampfireCompanionTrayState(
                    isOpen = saved[0] as Boolean,
                    mode = CompanionTrayMode.entries.firstOrNull { it.name == saved[1] } ?: CompanionTrayMode.SPEECH,
                    memoryIndex = saved[2] as Int,
                    observationKey = saved[3] as String?,
                    tapCount = saved[4] as Int,
                    replyText = saved[5] as String?,
                    isReplyGesture = saved[6] as Boolean
                )
            }
        )
    }
}

@Composable
internal fun rememberCampfireCompanionTrayState(heroId: String?): CampfireCompanionTrayState =
    rememberSaveable(heroId, saver = CampfireCompanionTrayState.Saver) { CampfireCompanionTrayState() }

/**
 * The mode the tray should actually draw. Once a reflection has been stopped, cancelled or lost with
 * the process there is nothing left to show, so the tray returns to Maru's own line instead of
 * claiming he is still reflecting.
 */
internal fun resolveCompanionTrayMode(
    requested: CompanionTrayMode,
    isAiSending: Boolean,
    hasReflection: Boolean
): CompanionTrayMode =
    if (requested == CompanionTrayMode.AI_REFLECTION && !isAiSending && !hasReflection) {
        CompanionTrayMode.SPEECH
    } else {
        requested
    }

@Composable
internal fun rememberCampfireCompanionSnapshot(
    uiState: MaruUiState,
    activeCharKey: String?,
    baseline: CharacterHearthBaseline?,
    gearMemory: CampfireMemory?,
    levelGain: Pair<Int, Int>?,
    hearthKeepsakes: List<HearthKeepsakeRecord>,
    guildSelection: ActiveGuildSelection,
    activeProfessions: List<CharacterProfessionEntry>,
    attuneEvaluation: AttuneCampfireEvaluation,
    isQuietSleepMode: Boolean,
    hasActiveArrivalCelebration: Boolean,
    isOffline: Boolean,
    isAiEnhancedReady: Boolean,
    greetingHistory: MaruGreetingMemory,
    visitStartedAtMs: Long,
    nowMs: Long
): CompanionSnapshot {
    val activeHero = uiState.activeCharacter
    return remember(
        activeHero,
        baseline,
        gearMemory,
        levelGain,
        uiState.sketchbookMemories,
        hearthKeepsakes,
        uiState.equipmentTenure,
        guildSelection,
        uiState.guildChronicle,
        activeProfessions,
        uiState.campfireGearFinds,
        uiState.craftGoldOpportunities,
        uiState.farmGoldOpportunities,
        uiState.watchStatuses,
        uiState.marketRadarSummary,
        uiState.marketItems,
        uiState.marketLastSyncedMs,
        uiState.ahUpgradeScan,
        uiState.region,
        uiState.ruleset,
        uiState.faction,
        uiState.activeSyndicatorSnapshot,
        attuneEvaluation,
        uiState.acknowledgedArrivalKeys,
        greetingHistory,
        visitStartedAtMs,
        isQuietSleepMode,
        hasActiveArrivalCelebration,
        isOffline,
        isAiEnhancedReady,
        nowMs
    ) {
        LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = activeHero,
                baseline = baseline,
                gearMemory = gearMemory,
                levelGain = levelGain,
                sketchbookMemories = uiState.sketchbookMemories,
                hearthKeepsakes = hearthKeepsakes,
                equipmentTenure = uiState.equipmentTenure,
                guildSelection = guildSelection,
                guildChronicle = uiState.guildChronicle,
                activeProfessions = activeProfessions,
                campfireGearFinds = uiState.campfireGearFinds,
                craftGoldOpportunities = uiState.craftGoldOpportunities,
                farmGoldOpportunities = uiState.farmGoldOpportunities,
                watchStatuses = uiState.watchStatuses,
                marketRadarSummary = uiState.marketRadarSummary,
                marketItems = uiState.marketItems,
                marketObservedAtMs = uiState.marketLastSyncedMs.takeIf { it > 0L },
                gearScanObservedAtMs = uiState.ahUpgradeScan?.observed?.takeIf { it > 0L },
                isMarketForHero = activeHero == null || (
                    activeHero.region == uiState.region &&
                        activeHero.ruleset == uiState.ruleset &&
                        activeHero.faction == uiState.faction
                    ),
                characterMoneyCopper = uiState.activeSyndicatorSnapshot?.moneyCopper?.takeIf { it > 0L },
                attuneEvaluation = attuneEvaluation,
                acknowledgedArrivalKeys = uiState.acknowledgedArrivalKeys,
                greetingHistory = greetingHistory,
                isQuietSleepMode = isQuietSleepMode,
                hasActiveArrivalCelebration = hasActiveArrivalCelebration,
                isOffline = isOffline,
                isAiEnhancedReady = isAiEnhancedReady,
                nowMs = nowMs,
                visitSeed = "${activeCharKey.orEmpty()}|$visitStartedAtMs"
            )
        )
    }
}

/** The few milestones that matter get a stronger edge and larger words. Everything else stays small. */
@Composable
internal fun maruCardBorder(isCelebration: Boolean, quietAlpha: Float): BorderStroke = if (isCelebration) {
    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
} else {
    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = quietAlpha))
}

/** Maru's single unprompted note under the character header. */
@Composable
internal fun CampfireLivingObservationBubble(
    observation: LivingCompanionObservation,
    isCelebration: Boolean,
    onRespond: () -> Unit,
    onAcknowledge: () -> Unit
) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = maruCardBorder(isCelebration, quietAlpha = 0.36f),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("campfire_living_observation_bubble")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = observation.headline,
                    style = if (isCelebration) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onRespond,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("campfire_living_observation_respond")
                    ) {
                        Text("Talk with Maru", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = onAcknowledge,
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

/** Connects the fireside tray to its state, local notes and the optional, explicitly tapped Gemini reflection. */
@Composable
internal fun CampfireCompanionFireside(
    trayState: CampfireCompanionTrayState,
    activeHero: ForeverCharacter?,
    snapshot: CompanionSnapshot,
    askMaru: AskMaruUiState,
    onAcknowledgeObservation: (String) -> Unit,
    onHeardByRequest: (LivingCompanionObservation) -> Unit,
    onOpenMemoryLink: (memoryId: String?, keepsakeId: String?) -> Unit,
    onSuggestionAction: (CompanionSuggestionAction) -> Unit,
    onRequestAiReflection: ((CompanionReflectionTopic, String, String, String) -> Unit)?,
    onStopAiReflection: (() -> Unit)?,
    onDismissAiReflection: (() -> Unit)?,
    onOpenAiSettings: (() -> Unit)?
) {
    CampfireCompanionFiresideTray(
        snapshot = snapshot,
        mode = resolveCompanionTrayMode(
            requested = trayState.mode,
            isAiSending = askMaru.isSending,
            hasReflection = askMaru.activeReflection != null
        ),
        reply = trayState.replyText,
        isReplyGesture = trayState.isReplyGesture,
        revealRequests = trayState.revealRequests,
        selectedObservationKey = trayState.observationKey,
        selectedMemoryIndex = trayState.memoryIndex,
        aiReflection = askMaru.activeReflection,
        isAiSending = askMaru.isSending,
        isAiReady = askMaru.isReadyForAiReflection && onRequestAiReflection != null,
        onSelectMode = trayState::show,
        onCycleMemory = { trayState.cycleMemory(snapshot.recallableMemories.size) },
        onAcknowledgeObservation = { key ->
            onAcknowledgeObservation(key)
            // Answered. He doesn't start on the next thing; the choices below are there if the player wants more.
            trayState.show(CompanionTrayMode.SPEECH)
        },
        onHeardByRequest = onHeardByRequest,
        onOpenMemoryLink = onOpenMemoryLink,
        onSuggestionAction = onSuggestionAction,
        onRequestGeminiReflection = { topic, focusedObservation ->
            if (onRequestAiReflection != null) {
                trayState.show(CompanionTrayMode.AI_REFLECTION)
                val (fallbackHeadline, fallbackSummary) = LivingCompanionEngine.buildLocalReflection(
                    topic = topic,
                    focusedObservation = focusedObservation,
                    snapshot = snapshot
                )
                onRequestAiReflection(
                    topic,
                    LivingCompanionEngine.buildGeminiReflectionPrompt(
                        topic = topic,
                        focusedObservation = focusedObservation,
                        hero = activeHero,
                        todaySuggestions = snapshot.todaySuggestions
                    ),
                    fallbackHeadline,
                    fallbackSummary
                )
            }
        },
        onStopAiReflection = onStopAiReflection,
        onDismissAiReflection = {
            onDismissAiReflection?.invoke()
            trayState.show(CompanionTrayMode.SPEECH)
        },
        onOpenAiSettings = onOpenAiSettings,
        onClose = trayState::close
    )
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun CampfireCompanionFiresideTray(
    snapshot: CompanionSnapshot,
    mode: CompanionTrayMode,
    reply: String?,
    isReplyGesture: Boolean,
    revealRequests: Int,
    selectedObservationKey: String?,
    selectedMemoryIndex: Int,
    aiReflection: CompanionAiReflection?,
    isAiSending: Boolean,
    isAiReady: Boolean,
    onSelectMode: (CompanionTrayMode) -> Unit,
    onCycleMemory: () -> Unit,
    onAcknowledgeObservation: (String) -> Unit,
    onHeardByRequest: (LivingCompanionObservation) -> Unit,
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

    // The tray opens below the artwork, which on a short screen means below the fold. Half a screen of it is
    // enough to read him and reach the choices, and leaves Maru himself in view.
    val bringIntoView = remember { BringIntoViewRequester() }
    val halfScreenPx = with(LocalDensity.current) { (LocalConfiguration.current.screenHeightDp / 2).dp.toPx() }
    var traySize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(revealRequests) {
        if (revealRequests > 0) {
            withFrameNanos { }
            bringIntoView.bringIntoView(
                Rect(0f, 0f, traySize.width.toFloat(), minOf(traySize.height.toFloat(), halfScreenPx))
            )
        }
    }
    val heard = when (mode) {
        CompanionTrayMode.OBSERVATION_DETAIL -> activeObservation
        CompanionTrayMode.REMEMBERED -> currentRecalled
        else -> null
    }
    LaunchedEffect(heard?.observationKey) { heard?.let(onHeardByRequest) }

    Column(
        modifier = Modifier
            .bringIntoViewRequester(bringIntoView)
            .onSizeChanged { traySize = it }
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
                            .size(48.dp)
                            .testTag("campfire_companion_tray_close")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Return to quiet hearth",
                            tint = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                when (mode) {
                    CompanionTrayMode.SPEECH -> {
                        val headline = reply ?: snapshot.unsolicitedObservation?.headline ?: snapshot.quietLine
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = if (reply != null && isReplyGesture) FontStyle.Italic else FontStyle.Normal,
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
                                text = "Nothing. I've been very thorough about it.",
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
                                text = "The Sketchbook's mostly blank. Go and do something, sync, and I'll draw it.",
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
                if (mode != CompanionTrayMode.WHAT_TODAY && !snapshot.isCelebration && none { it.id == CompanionChoiceId.WHAT_TODAY }) {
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
