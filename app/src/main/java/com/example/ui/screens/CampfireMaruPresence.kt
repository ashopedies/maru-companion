package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import com.example.data.ActiveGuildSelection
import com.example.data.AttuneCampfireEvaluation
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionSnapshot
import com.example.data.GuildLedger
import com.example.data.HearthArrivalKind
import com.example.data.HearthArrivalVerdict
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeRecord
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionObservation
import com.example.data.MaruFamiliarity
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingMemory
import com.example.data.MaruLine
import com.example.data.MaruMoment
import com.example.data.MaruPresentationKind
import com.example.data.MaruPresentationRecord
import com.example.data.MaruTapReaction
import com.example.data.MaruTapReplies
import com.example.data.MaruTapSituation
import com.example.data.MaruVisitDirector
import com.example.data.MaruVisitInput
import com.example.data.MaruVisitState
import com.example.data.ResolvedGearChange
import com.example.data.SyncSourceOutcome
import com.example.domain.CharacterProfessionEntry
import com.example.data.GearChangeEvaluation
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruUiState
import com.example.ui.components.HearthHeroReactionState
import com.example.ui.components.isLateNightHour

/** Where Maru's words go once they have been seen. */
@Immutable
internal class CampfireMaruCallbacks(
    val onPinGreeting: (CampfirePinnedGreeting) -> Unit,
    val onRecordGreeting: (CampfirePinnedGreeting, Long) -> Unit,
    val onRecordPresentation: (MaruPresentationRecord) -> Unit
)

/**
 * Everything the Campfire needs to know about Maru right now, decided in one place: what he is saying
 * ([moment]), whether he is asleep, and what the tray may offer. [MaruVisitDirector] makes the decision;
 * this only feeds it and reports back what really appeared on screen.
 */
@Stable
internal class CampfireMaruPresence(
    val moment: MaruMoment,
    val arrivalVerdict: HearthArrivalVerdict,
    val isQuietSleepMode: Boolean,
    val snapshot: CompanionSnapshot,
    private val characterKey: String?,
    private val familiarity: MaruFamiliarity,
    private val history: MaruGreetingMemory,
    private val visitId: Long,
    private val firstSeenLevel: Int?,
    private val nowMs: Long,
    private val onShown: (MaruMoment) -> Unit,
    private val onRecord: (MaruPresentationRecord) -> Unit
) {
    val greetingText: String? get() = moment.greeting?.takeUnless { it.isSilence }?.text?.takeIf { it.isNotBlank() }

    /** Identifies the line on screen, so it is reported once however often it is redrawn. */
    val shownKey: String get() = moment.record?.let { "${it.visitId}|${it.variantId}|${it.eventKey}" }.orEmpty()

    fun markShown() = onShown(moment)

    fun markHeard(observation: LivingCompanionObservation) {
        if (characterKey == null) return
        onRecord(MaruVisitDirector.requested(observation, characterKey, visitId, nextTimestamp()))
    }

    /**
     * The first tap always opens the tray. After that, how he answers is up to him. Asleep, a first tap gets one
     * eye open and a second one gets him up, unless he would rather not, and then the third does; see
     * [CampfireWakeState].
     */
    fun onTapped(
        tray: CampfireCompanionTrayState,
        reaction: HearthHeroReactionState,
        wake: CampfireWakeState,
        isReflecting: Boolean,
        reducedMotion: Boolean,
        hasBlinkDrawable: Boolean
    ) {
        if (wake.isRising) return
        val isAsleep = isQuietSleepMode && !wake.isAwake
        val isOpening = !tray.isOpen
        val isLateNight = isLateNightHour(nowMs)
        if (isAsleep && wake.isStirring) {
            if (!wake.isReadyToWake) return
            if (wake.wouldRatherNot(isLateNight && MaruTapReplies.isReluctantAtNight(familiarity, history))) {
                if (isOpening) tray.open(snapshot, isReflecting)
                val line = MaruTapReplies.notYet(history, visitId, tray.tapCount + 1)
                tray.hear(line, isReflecting)
                reaction.closePeek()
                wake.refuse()
                record(line)
                return
            }
            if (isOpening) tray.open(snapshot, isReflecting)
            val line = MaruTapReplies.waking(history, visitId, tray.tapCount + 1)
            // Not from the dark, unless there is nothing else in the tray to look at meanwhile.
            tray.hear(line, isReflecting, isHeldBack = !isOpening)
            wake.wake()
            record(line)
            return
        }
        if (!isAsleep && !isOpening && !reaction.canAnswerTap(false, reducedMotion)) return
        val situation = MaruTapSituation(nowMs, wake.wasJustPetted, wake.isNoddingOff, isLateNight)
        wake.touch()
        wake.forgetPetting()
        if (isOpening) tray.open(snapshot, isReflecting)
        val reply = MaruTapReplies.reply(
            tapNumber = tray.tapCount + 1,
            isAsleep = isAsleep,
            moment = moment,
            familiarity = familiarity,
            firstSeenLevel = firstSeenLevel,
            history = history,
            visitId = visitId,
            situation = situation
        )
        tray.hear(reply.line, isReflecting)
        if (isAsleep) {
            // Whatever he says about it, the first tap always shows one eye.
            reaction.closePeek()
            val peek = reply.reaction.takeUnless { it == MaruTapReaction.IGNORE } ?: MaruTapReaction.LOOK_UP
            reaction.answerTap(peek, true, reducedMotion, hasBlinkDrawable)
            wake.stir()
        } else {
            reaction.answerTap(reply.reaction, false, reducedMotion, hasBlinkDrawable)
        }
        record(reply.line)
    }

    /** He gave up on staying awake, so whatever he said while he was up goes too. */
    fun onDozedOff(tray: CampfireCompanionTrayState) {
        val line = MaruTapReplies.dozedOff(history, visitId)
        if (tray.replaceReply(line)) record(line)
    }

    private fun record(line: MaruLine?) {
        if (line != null && characterKey != null) {
            onRecord(MaruTapReplies.record(line, characterKey, visitId, nextTimestamp()))
        }
    }

    /** The screen's clock only moves with the data, so taps get their own order on top of it. */
    private fun nextTimestamp(): Long =
        maxOf(nowMs, (history.presentations.maxOfOrNull { it.shownAtEpochMs } ?: 0L) + 1L)
}

/** Stands in for the saved visit where the Campfire is shown without one, such as previews. */
@Stable
private class LocalMaruVisit(val visit: MaruVisitState) {
    var presentations by mutableStateOf(emptyList<MaruPresentationRecord>())
        private set

    fun over(base: MaruGreetingMemory): MaruGreetingMemory =
        if (base.visit != null) base else base.copy(presentations = base.presentations + presentations, visit = visit)

    fun record(shown: MaruPresentationRecord) {
        presentations = MaruGreetingMemory(presentations = presentations).recordPresentation(shown).presentations
    }
}

@Composable
internal fun rememberCampfireMaruPresence(
    uiState: MaruUiState,
    activeCharKey: String?,
    baseline: CharacterHearthBaseline?,
    gearMemory: CampfireMemory?,
    levelGain: Pair<Int, Int>?,
    perItemEvaluations: List<Pair<ResolvedGearChange, GearChangeEvaluation>>,
    hearthKeepsakes: List<HearthKeepsakeRecord>,
    guildSelection: ActiveGuildSelection,
    activeProfessions: List<CharacterProfessionEntry>,
    attuneEvaluation: AttuneCampfireEvaluation,
    isOffline: Boolean,
    isAiEnhancedReady: Boolean,
    nowMs: Long,
    callbacks: CampfireMaruCallbacks
): CampfireMaruPresence {
    val hero = uiState.activeCharacter
    val summary = uiState.sessionSummary
    val local = remember {
        LocalMaruVisit(MaruVisitState(nowMs, nowMs, uiState.previousSessionOpenEpochMs ?: uiState.lastAppOpenEpochMs))
    }
    val hasSavedVisit = uiState.maruGreetingHistory.visit != null
    val history = remember(uiState.maruGreetingHistory, local.presentations) { local.over(uiState.maruGreetingHistory) }
    val visit = history.visit ?: local.visit

    val (arrivals, restingVerdict) = remember(
        hero, gearMemory, summary, baseline, perItemEvaluations, levelGain,
        uiState.sketchbookMemories, hearthKeepsakes, uiState.acknowledgedArrivalKeys, uiState.marketItems,
        uiState.latestNewAhUpgradeMs, uiState.marketRadarSummary, visit.previousEndedAtEpochMs, nowMs
    ) {
        MaruVisitDirector.collectArrivals(uiState.acknowledgedArrivalKeys) { acknowledged ->
            HearthCompanion.evaluateArrival(
                activeHero = hero,
                gearMemory = gearMemory,
                summary = summary,
                baseline = baseline,
                perItemEvaluations = perItemEvaluations,
                levelGain = levelGain,
                recentMemories = uiState.sketchbookMemories,
                keepsakes = hearthKeepsakes,
                acknowledgedArrivalKeys = acknowledged,
                marketItems = uiState.marketItems,
                lastAppOpenEpochMs = visit.previousEndedAtEpochMs,
                nowMs = nowMs,
                latestNewAhUpgradeMs = uiState.latestNewAhUpgradeMs,
                watchAlertSummary = uiState.marketRadarSummary
            )
        }
    }
    // Stays available after it is acknowledged; the director keeps it up for the rest of the visit.
    val guildmate = remember(guildSelection, hero?.name, nowMs) {
        GuildLedger.latestGuildmateLevelUp(
            guild = guildSelection.resolvedGuild,
            nowMs = nowMs,
            activeCharacterName = hero?.name,
            maxAgeMs = GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
        )
    }
    val notes = rememberCampfireCompanionSnapshot(
        uiState = uiState,
        activeCharKey = activeCharKey,
        baseline = baseline,
        gearMemory = gearMemory,
        levelGain = levelGain,
        hearthKeepsakes = hearthKeepsakes,
        guildSelection = guildSelection,
        activeProfessions = activeProfessions,
        attuneEvaluation = attuneEvaluation,
        isQuietSleepMode = restingVerdict.dogPose == HearthDogPose.QUIET_SLEEP,
        hasActiveArrivalCelebration = false,
        isOffline = isOffline,
        isAiEnhancedReady = isAiEnhancedReady,
        greetingHistory = history,
        visitStartedAtMs = visit.startedAtEpochMs,
        nowMs = nowMs
    )
    val familiarity = remember(
        hero, baseline, uiState.sketchbookMemories, hearthKeepsakes, uiState.equipmentTenure, history, nowMs
    ) {
        MaruFamiliarity.of(
            hero, baseline, uiState.sketchbookMemories, hearthKeepsakes, uiState.equipmentTenure.values, history, nowMs,
            uiState.marketItems
        )
    }
    val pin = uiState.pinnedCampfireGreeting?.takeIf { it.characterKey == activeCharKey }
    val moment = remember(
        hero, arrivals, restingVerdict, guildmate, notes, uiState.acknowledgedArrivalKeys, history, familiarity,
        uiState.equipmentTenure, uiState.deliberateQuietSyncToken, summary, pin, nowMs
    ) {
        if (hero == null || activeCharKey == null) {
            MaruMoment.Silent
        } else {
            val token = uiState.deliberateQuietSyncToken
                .takeIf { summary?.answersQuietSync() == true && pin?.appliedSyncToken == null }
            val input = MaruVisitInput(
                characterKey = activeCharKey,
                arrivals = arrivals,
                guildmate = guildmate,
                observations = notes.allObservations,
                acknowledgedKeys = uiState.acknowledgedArrivalKeys,
                quiet = quietContext(
                    uiState, activeCharKey, baseline, gearMemory, hearthKeepsakes, history, familiarity, visit, token, nowMs
                ),
                familiarity = familiarity,
                visit = visit,
                tenure = uiState.equipmentTenure.values,
                quietSyncToken = token,
                marketNewsAtMs = summary
                    ?.takeIf { it.marketOutcome != SyncSourceOutcome.FAILED && it.marketOutcome != SyncSourceOutcome.NOT_ATTEMPTED }
                    ?.checked ?: 0L
            )
            if (restingVerdict.kind == HearthArrivalKind.FIRST_MEETING) {
                MaruVisitDirector.decideBeforeFirstPage(input)
            } else {
                MaruVisitDirector.decide(input).orPinned(pin, input, hasSavedVisit)
            }
        }
    }

    val isSpeakingUp = moment.arrival != null || moment.guildmate != null || moment.isCelebration
    val currentCallbacks by rememberUpdatedState(callbacks)
    val presence = remember(moment, restingVerdict, notes, familiarity, history, visit, isAiEnhancedReady, nowMs) {
        fun record(shown: MaruPresentationRecord) {
            if (!hasSavedVisit) local.record(shown)
            currentCallbacks.onRecordPresentation(shown)
        }
        CampfireMaruPresence(
            moment = moment,
            arrivalVerdict = moment.arrival ?: restingVerdict,
            isQuietSleepMode = restingVerdict.dogPose == HearthDogPose.QUIET_SLEEP && !isSpeakingUp,
            snapshot = LivingCompanionEngine.forMoment(notes, moment, isAiEnhancedReady),
            characterKey = activeCharKey,
            familiarity = familiarity,
            history = history,
            visitId = visit.startedAtEpochMs,
            firstSeenLevel = baseline?.firstSeenLevel,
            nowMs = nowMs,
            onShown = { shown ->
                val greeting = shown.greeting
                val entry = shown.record
                if (greeting != null && activeCharKey != null) {
                    if (!hasSavedVisit && entry != null) local.record(entry)
                    val said = pin?.takeIf { it.selection == greeting } ?: CampfirePinnedGreeting(
                        characterKey = activeCharKey,
                        selection = greeting,
                        recordKey = "$activeCharKey|${visit.startedAtEpochMs}|${entry?.kind}|${entry?.variantId}",
                        appliedSyncToken = shown.answeredSyncToken,
                        presentation = entry
                    )
                    currentCallbacks.onPinGreeting(said)
                    currentCallbacks.onRecordGreeting(said, nowMs)
                } else if (entry != null) {
                    record(entry)
                }
            },
            onRecord = ::record
        )
    }
    // Saying nothing is also a choice, and there is no card to report it.
    val isChosenSilence = moment.greeting?.isSilence == true
    LaunchedEffect(presence.shownKey, isChosenSilence) { if (isChosenSilence) presence.markShown() }
    return presence
}

/** Reports a line once it has really been on screen, which on a short display can be after scrolling. */
@Composable
internal fun MaruSaid(shownKey: String, onShown: () -> Unit, content: @Composable () -> Unit) {
    val currentOnShown by rememberUpdatedState(onShown)
    key(shownKey) {
        val reported = remember { booleanArrayOf(false) }
        Box(
            Modifier.onGloballyPositioned { bounds ->
                if (!reported[0] && bounds.isMostlyVisible()) {
                    reported[0] = true
                    currentOnShown()
                }
            }
        ) { content() }
    }
}

private fun LayoutCoordinates.isMostlyVisible(): Boolean =
    isAttached && size.height > 0 && boundsInWindow().height * 2f >= size.height

/** A greeting handed in from outside is his line for this visit, unless he has said something since. */
private fun MaruMoment.orPinned(pin: CampfirePinnedGreeting?, input: MaruVisitInput, hasSavedVisit: Boolean): MaruMoment {
    if (pin == null || arrival != null || guildmate != null || answeredSyncToken != null) return this
    val hasSpoken = hasSavedVisit && input.quiet.memory.presentations.any {
        it.visitId == input.visit.startedAtEpochMs && it.characterKey == input.characterKey && it.kind.isPrimary
    }
    if (hasSpoken) return this
    return MaruMoment(
        record = pin.presentation ?: MaruVisitDirector.recordFor(pin.selection, input),
        greeting = pin.selection
    )
}

private fun CampfireSync.answersQuietSync(): Boolean =
    !hasNewResult &&
        armoryOutcome != SyncSourceOutcome.FAILED &&
        armoryOutcome != SyncSourceOutcome.INCOMPLETE &&
        luaOutcome != SyncSourceOutcome.FAILED &&
        (armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED || luaOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED)

private fun quietContext(
    uiState: MaruUiState,
    characterKey: String,
    baseline: CharacterHearthBaseline?,
    gearMemory: CampfireMemory?,
    hearthKeepsakes: List<HearthKeepsakeRecord>,
    history: MaruGreetingMemory,
    familiarity: MaruFamiliarity,
    visit: MaruVisitState,
    syncToken: String?,
    nowMs: Long
): MaruGreetingContext {
    val summary = uiState.sessionSummary
    val syndicator = uiState.activeSyndicatorSnapshot
    val knowsRecipes = uiState.activeProfessionProfile?.knownRecipeIds?.isNotEmpty() == true
    return MaruGreetingContext(
        activeHero = uiState.activeCharacter,
        armoryOutcome = summary?.armoryOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
        hasExistingBaseline = baseline != null || gearMemory != null || summary?.gear != null,
        luaOutcome = summary?.luaOutcome ?: SyncSourceOutcome.NOT_ATTEMPTED,
        hasExistingLuaBaseline = syndicator != null ||
            uiState.journalatorStatsSnapshot != null ||
            knowsRecipes ||
            uiState.linkedLuaFiles.any { it.lastSyncedAtMs != null },
        hasSyncedSyndicator = syndicator != null,
        syndicatorMailItemCount = syndicator?.mailByItemId?.values?.sum() ?: 0,
        syndicatorMoneyCopper = syndicator?.moneyCopper,
        hasSyncedTrainerSpells = knowsRecipes,
        memory = history,
        visitSeed = if (syncToken != null) "$characterKey|sync|$syncToken" else "$characterKey|visit|${visit.startedAtEpochMs}",
        sketchbookMemories = uiState.sketchbookMemories,
        hearthKeepsakes = hearthKeepsakes,
        baseline = baseline,
        nowMs = nowMs,
        previousVisitEpochMs = visit.previousEndedAtEpochMs,
        marketItems = uiState.marketItems,
        hasSyncError = summary?.armoryOutcome == SyncSourceOutcome.FAILED ||
            summary?.armoryOutcome == SyncSourceOutcome.INCOMPLETE ||
            summary?.luaOutcome == SyncSourceOutcome.FAILED ||
            summary?.marketOutcome == SyncSourceOutcome.FAILED,
        ease = familiarity.ease
    )
}
