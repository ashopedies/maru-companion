package com.example.data

import androidx.compose.runtime.Immutable

/** The one thing Maru has to say this visit, with whatever the screen needs to draw it. */
@Immutable
data class MaruMoment(
    /** Written to history once the line has really been on screen; null when there is nothing to remember. */
    val record: MaruPresentationRecord?,
    val arrival: HearthArrivalVerdict? = null,
    val guildmate: GuildLevelUpEvent? = null,
    val guildmateLine: String? = null,
    val observation: LivingCompanionObservation? = null,
    val greeting: MaruGreetingSelection? = null,
    /** Set when this answers a deliberate sync, so one sync gets one answer. */
    val answeredSyncToken: String? = null
) {
    val kind: MaruPresentationKind get() = record?.kind ?: MaruPresentationKind.SILENCE
    val isCelebration: Boolean get() = kind == MaruPresentationKind.MAJOR_MILESTONE
    /** A milestone he has only just heard about, or sixty whenever he hears of it: nothing routine goes next to these. */
    val hasTheFloor: Boolean
        get() = isCelebration && (arrival != null || record?.eventKey?.endsWith("|60") == true)
    val isSilent: Boolean
        get() = arrival == null && guildmate == null && observation == null && greeting?.text.isNullOrBlank()

    companion object {
        val Silent = MaruMoment(record = null)
    }
}

data class MaruVisitInput(
    val characterKey: String,
    /** Unacknowledged arrivals, strongest first, as [HearthCompanion.evaluateArrival] orders them. */
    val arrivals: List<HearthArrivalVerdict> = emptyList(),
    val guildmate: GuildLevelUpEvent? = null,
    val observations: List<LivingCompanionObservation> = emptyList(),
    val acknowledgedKeys: Set<String> = emptySet(),
    /** Evidence and history for quiet visits. Its [MaruGreetingContext.memory] is the shared history. */
    val quiet: MaruGreetingContext,
    val familiarity: MaruFamiliarity,
    val visit: MaruVisitState,
    val tenure: Collection<EquipmentTenureRecord> = emptyList(),
    /** Non-null right after a deliberate sync that succeeded and found nothing new. */
    val quietSyncToken: String? = null,
    /** When a deliberate sync last brought in prices. Background refreshes are not news by themselves. */
    val marketNewsAtMs: Long = 0L
)

/**
 * Decides what Maru says without being asked.
 *
 * There is one unprompted line per visit. Everything that used to speak for itself (arrival cards, guild
 * news, companion observations, quiet greetings, reminiscing, sync replies) is a candidate here, in the
 * order of [MaruPresentationKind.rank], and silence is a valid outcome. Acknowledging a line ends it; the
 * next one waits for the next visit, unless it is about something that happened after the last line was
 * shown, such as the result of a sync the player just asked for.
 *
 * Pure and deterministic: the same evidence, history and visit always give the same answer, which is what
 * keeps a line still through recomposition, rotation and tab changes without pinning it anywhere.
 */
object MaruVisitDirector {

    private const val ONE_DAY_MS = 24L * 3_600_000L
    /** How long before an event he has mentioned may come up again as a memory. */
    const val CALLBACK_COOLDOWN_MS = 21L * ONE_DAY_MS
    const val HABIT_COOLDOWN_MS = 14L * ONE_DAY_MS
    /** Knowing somebody's hours is nice to hear now and then. Hearing it daily is being watched. */
    const val ROUTINE_COOLDOWN_MS = 12L * ONE_DAY_MS
    /** Back sooner than this, and there is nothing to greet. */
    const val JUST_STEPPED_OUT_MS = 2L * 3_600_000L
    private const val RETURN_GAP_MS = 3L * ONE_DAY_MS
    /** Guild gossip is for news, not a feed: this long passes between two remarks about the roster. */
    const val GOSSIP_COOLDOWN_MS = 3L * ONE_DAY_MS
    /** Between two quiet lines that connect one memory with another. */
    const val ASSOCIATION_COOLDOWN_MS = 7L * ONE_DAY_MS
    /** A habit has to be quiet this long before he remarks on that. */
    private const val HABIT_PAUSE_DAYS = 7L
    private const val MAX_QUEUED_ARRIVALS = 8

    private class Candidate(
        val kind: MaruPresentationKind,
        val eventKey: String,
        val sourceKey: String,
        /** When this became known, to tell fresh news from what was already waiting. */
        val knownAtMs: Long,
        val relatedKeys: List<String> = emptyList(),
        val build: (told: MaruPresentationRecord?) -> MaruMoment
    ) {
        val allKeys = relatedKeys + eventKey
    }

    /** Asks [evaluate] for each waiting arrival in turn. The second value is the verdict once all are out of the way. */
    fun collectArrivals(
        acknowledgedKeys: Set<String>,
        evaluate: (acknowledged: Set<String>) -> HearthArrivalVerdict
    ): Pair<List<HearthArrivalVerdict>, HearthArrivalVerdict> {
        val waiting = mutableListOf<HearthArrivalVerdict>()
        var seen = acknowledgedKeys
        var verdict = evaluate(seen)
        while (verdict.arrivalKey != null && waiting.size < MAX_QUEUED_ARRIVALS) {
            waiting += verdict
            seen = seen + verdict.arrivalKey
            verdict = evaluate(seen)
        }
        return waiting to verdict
    }

    fun decide(input: MaruVisitInput): MaruMoment {
        val history = input.quiet.memory
        val key = input.characterKey
        val thisVisit = history.presentations
            .filter { it.visitId == input.visit.startedAtEpochMs && it.kind.isPrimary }
            .sortedBy { it.shownAtEpochMs }
        val last = thisVisit.lastOrNull()
        val current = thisVisit.lastOrNull { it.characterKey == key }
        val news = news(input, current)

        // What he already said this visit stays up until it is answered.
        val standing = current?.eventKey?.let { shown -> news.firstOrNull { it.eventKey == shown } }
        if (standing != null && standing.kind == MaruPresentationKind.MAJOR_MILESTONE) return standing.build(current)
        val fresh = if (last == null) {
            news.firstOrNull()
        } else {
            news.firstOrNull { it.knownAtMs > last.shownAtEpochMs || (last.kind.isQuiet && it.interruptsSmallTalk) }
        }
        if (fresh != null && fresh.eventKey != current?.eventKey &&
            !(last == null && isSilenceDue(history) && fresh.kind.rank > MaruPresentationKind.NOTICE.rank && fresh.isPassingRemark)
        ) {
            return fresh.build(history.recordOf(key, fresh))
        }
        if (standing != null) return standing.build(current)

        syncReply(input, thisVisit)?.let { return it }
        if (current != null) return restore(input, current)
        if (last != null) {
            // He has spoken already, on another character. A celebration is always worth a second line. Confirmed
            // progress is too, but only in place of small talk, never after other news.
            return news.firstOrNull {
                it.kind == MaruPresentationKind.MAJOR_MILESTONE ||
                    last.kind.isQuiet && it.kind.rank <= MaruPresentationKind.PROGRESS.rank
            }?.let { it.build(history.recordOf(key, it)) }
                ?: MaruMoment.Silent
        }
        return quietVisit(input, news)
    }

    /** News he has not told yet, for callers outside a visit. */
    internal fun untold(
        observations: List<LivingCompanionObservation>,
        characterKey: String,
        acknowledgedKeys: Set<String>,
        history: MaruGreetingMemory,
        nowMs: Long
    ): List<LivingCompanionObservation> {
        val answered = acknowledgedKeys.mapTo(HashSet(), MaruEventKeys::fromAcknowledgement)
        return observations.filter { obs ->
            obs.observationKey !in acknowledgedKeys && obs.eventKey !in answered &&
                history.presentations.none { told ->
                    told.isAudibleTo(characterKey) && told.covers(listOf(obs.eventKey)) &&
                        (obs.presentationKind != MaruPresentationKind.CALLBACK || nowMs - told.shownAtEpochMs < CALLBACK_COOLDOWN_MS)
                }
        }
    }

    private fun isSilenceDue(history: MaruGreetingMemory) =
        history.quietVisitsSinceSilence >= MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE

    /**
     * Prices load after the screen does, so an alert the player set up themselves may still replace a pleasantry.
     * So may a celebration. Neither may follow anything that needed an answer.
     */
    private val Candidate.interruptsSmallTalk: Boolean
        get() = kind == MaruPresentationKind.MAJOR_MILESTONE || sourceKey.startsWith("watch_swing|")

    /** Guild gossip and welcome-backs don't outrank a nap, except a level-up that would be stale by the next visit. */
    private val Candidate.isPassingRemark: Boolean
        get() = kind == MaruPresentationKind.GUILD && !sourceKey.startsWith("guild_level|")

    private fun MaruGreetingMemory.recordOf(characterKey: String, candidate: Candidate): MaruPresentationRecord? =
        presentations.firstOrNull { it.kind.isPrimary && it.isAudibleTo(characterKey) && it.eventKey == candidate.eventKey }

    // --- News ------------------------------------------------------------------------------------

    private fun news(input: MaruVisitInput, current: MaruPresentationRecord?): List<Candidate> {
        val history = input.quiet.memory
        val answered = input.acknowledgedKeys.mapTo(HashSet(), MaruEventKeys::fromAcknowledgement)
        val arrivals = input.arrivals.map { arrivalCandidate(it, input) }
        val guild = input.guildmate?.let { listOf(guildCandidate(it, input)) }.orEmpty()
        val known = (arrivals + guild).flatMapTo(HashSet()) { it.allKeys }
        val observed = input.observations
            .filter { it.presentationKind != MaruPresentationKind.CALLBACK && it.eventKey !in known }
            .map { observationCandidate(it, input) }

        return (arrivals + guild + observed)
            .distinctBy { it.eventKey }
            .filter { candidate ->
                // Guild news is acknowledged the moment it is seen, but it stays up for the rest of the visit.
                val isGuildStillUp = candidate.kind == MaruPresentationKind.GUILD && current?.eventKey == candidate.eventKey &&
                    input.guildmate != null
                if (isGuildStillUp) return@filter true
                if (candidate.isPassingRemark && current?.eventKey != candidate.eventKey && history.presentations.any {
                        it.kind == MaruPresentationKind.GUILD &&
                            input.quiet.nowMs - it.shownAtEpochMs < GOSSIP_COOLDOWN_MS
                    }
                ) {
                    return@filter false
                }
                if (candidate.sourceKey in input.acknowledgedKeys || candidate.allKeys.any { it in answered }) return@filter false
                val told = history.presentations.filter {
                    it.isAudibleTo(input.characterKey) && it.covers(candidate.allKeys)
                }
                val alreadyAskedAbout = candidate.kind != MaruPresentationKind.MAJOR_MILESTONE &&
                    told.any { it.kind == MaruPresentationKind.REQUESTED }
                !alreadyAskedAbout && told.none { it.isAcknowledged } && told.all { record ->
                    record.visitId == input.visit.startedAtEpochMs && record.eventKey == candidate.eventKey ||
                        record.visitCount < candidate.kind.maxVisits
                }
            }
            .sortedBy { it.kind.rank }
    }

    private fun arrivalCandidate(verdict: HearthArrivalVerdict, input: MaruVisitInput): Candidate {
        val rawKey = verdict.arrivalKey.orEmpty()
        val hero = input.quiet.activeHero
        val page = verdict.memoryLinked
        val outgoing = verdict.gearChange?.outgoing
        val retired = outgoing?.let { old ->
            input.tenure.firstOrNull {
                it.characterKey == input.characterKey && it.itemId == old.itemId && it.isSignificantRetirement
            }
        }
        val isMastery = verdict.kind == HearthArrivalKind.PROFESSION_MILESTONE && page != null &&
            MaruEventKeys.professionTier(page) >= 300
        val kind = when (verdict.kind) {
            HearthArrivalKind.MILESTONE_LEVEL -> MaruPresentationKind.MAJOR_MILESTONE
            HearthArrivalKind.PROFESSION_MILESTONE ->
                if (isMastery) MaruPresentationKind.MAJOR_MILESTONE else MaruPresentationKind.PROGRESS
            HearthArrivalKind.CONFIRMED_GEAR ->
                if (retired != null) MaruPresentationKind.FAREWELL else MaruPresentationKind.PROGRESS
            HearthArrivalKind.STANDARD_LEVEL, HearthArrivalKind.FIRST_PAIRING -> MaruPresentationKind.PROGRESS
            HearthArrivalKind.WELCOME_BACK -> MaruPresentationKind.RETURN
            else -> MaruPresentationKind.NOTICE
        }
        val eventKey = when {
            page != null -> MaruEventKeys.memory(page)
            // The raw key changes at midnight; the visit he is welcoming the player to does not.
            verdict.kind == HearthArrivalKind.WELCOME_BACK ->
                "welcome_back|${input.characterKey}|${input.visit.startedAtEpochMs}"
            else -> MaruEventKeys.fromAcknowledgement(rawKey)
        }
        val relatedKeys = listOfNotNull(
            retired?.confirmedReplacedAtEpochMs?.let { MaruEventKeys.retirement(input.characterKey, retired.itemId, it) }
        )
        // The keepsake is part of this moment, so it shouldn't come up as a memory next. It doesn't identify the
        // event, though: one keepsake can be attached to several.
        val coveredKeys = relatedKeys +
            listOfNotNull(verdict.keepsakeEarned?.let { MaruEventKeys.keepsake(input.characterKey, it) }) - eventKey
        val knownAt = when (verdict.kind) {
            HearthArrivalKind.PROFESSION_MILESTONE -> page?.observedAtEpochMs ?: 0L
            HearthArrivalKind.WATCH_PRICE_SWING -> input.marketNewsAtMs
            HearthArrivalKind.WELCOME_BACK -> 0L
            else -> verdict.knownAtEpochMs
        }
        return Candidate(
            kind = kind,
            eventKey = eventKey,
            sourceKey = rawKey,
            knownAtMs = knownAt,
            relatedKeys = relatedKeys
        ) { told ->
            val sourceKey = told?.sourceKey ?: rawKey
            val line = told?.let { MaruLine(it.variantId, it.text ?: verdict.headline.orEmpty()) }
                ?: voice(verdict, retired, input)
            val gesture = if (kind == MaruPresentationKind.RETURN) {
                MaruDialogue.returningGesture.let { it[(input.visit.startedAtEpochMs % it.size).toInt()].text }
            } else {
                null
            }
            val detail = when {
                gesture != null -> gesture
                retired != null -> listOfNotNull(
                    verdict.detail,
                    EquipmentTenureNarration.sightings(retired, hero?.name.orEmpty().trim().substringBefore(' '))
                ).joinToString("\n")
                verdict.kind == HearthArrivalKind.MILESTONE_LEVEL -> {
                    val start = input.quiet.baseline?.firstSeenLevel
                    val reached = verdict.levelGain?.second
                    if (start != null && reached != null && start in 1 until reached) {
                        "${verdict.detail} My first page says level $start."
                    } else {
                        verdict.detail
                    }
                }
                else -> verdict.detail
            }
            MaruMoment(
                record = record(input, kind, line, eventKey, sourceKey).copy(
                    relatedEventKeys = coveredKeys,
                    linkedMemoryId = page?.id,
                    linkedKeepsakeId = verdict.keepsakeEarned?.id
                ),
                arrival = verdict.copy(arrivalKey = sourceKey, headline = line.text, detail = detail)
            )
        }
    }

    /** Market and addon results are information the player asked for, so those keep their factual wording. */
    private fun voice(verdict: HearthArrivalVerdict, retired: EquipmentTenureRecord?, input: MaruVisitInput): MaruLine {
        val page = verdict.memoryLinked
        val gain = verdict.levelGain
        val change = verdict.gearChange
        val pool = when (verdict.kind) {
            HearthArrivalKind.MILESTONE_LEVEL -> if (gain == null) null else {
                if (gain.second >= 60) MaruDialogue.levelSixty() else MaruDialogue.levelMilestone(gain.second)
            }
            HearthArrivalKind.STANDARD_LEVEL -> gain?.let { MaruDialogue.level(it.first, it.second) }
            HearthArrivalKind.PROFESSION_MILESTONE -> page?.professionName?.let { name ->
                val tier = MaruEventKeys.professionTier(page)
                if (tier >= 300) MaruDialogue.mastery(name) else MaruDialogue.professionStep(name, tier)
            }
            HearthArrivalKind.CONFIRMED_GEAR -> change?.let { gearPool(it, retired, input) }
            HearthArrivalKind.WELCOME_BACK -> MaruDialogue.returning
            else -> null
        }
        return if (pool == null) {
            MaruLine("arrival.${verdict.kind.name.lowercase()}", verdict.headline.orEmpty())
        } else {
            MaruDialogue.pick(pool, input.quiet.memory, input.quiet.visitSeed)
        }
    }

    private fun gearPool(change: ResolvedGearChange, retired: EquipmentTenureRecord?, input: MaruVisitInput): List<MaruLine> {
        val slot = change.incoming.slot
        val hasMadeAConnection = input.quiet.memory.presentations.any {
            it.visitId == input.visit.startedAtEpochMs && it.kind.isPrimary && MaruDialogue.isAssociation(it.variantId)
        }
        val joke = input.familiarity.habitFor(slot)
            ?.takeUnless { hasMadeAConnection }
            ?.let(MaruDialogue::habitChange)
            ?.takeUnless { input.familiarity.hasHeardJoke(it.id, input.quiet.nowMs) }
        val cameBack = input.tenure.any {
            it.characterKey == input.characterKey && it.itemId == change.incoming.itemId && it.returnCount > 0 &&
                it.lastSlot in EquipmentTenureRules.slotFamily(slot)
        }
        return when {
            retired != null -> MaruDialogue.gearFarewell(retired.itemName)
            joke != null -> listOf(joke)
            cameBack -> MaruDialogue.gearReturned(change.incoming.name)
            else -> MaruDialogue.gearChange(slot)
        }
    }

    private fun guildCandidate(event: GuildLevelUpEvent, input: MaruVisitInput): Candidate {
        val eventKey = MaruEventKeys.guildLevel(event.guildKey, event.characterSlug, event.toLevel)
        return Candidate(MaruPresentationKind.GUILD, eventKey, event.arrivalKey, event.observedAtEpochMs) { told ->
            val line = when {
                told != null -> MaruLine(told.variantId, told.text ?: event.maruLine)
                event.toLevel < 60 && input.familiarity.hasMentionedGuildmate(event.guildKey, event.characterSlug) ->
                    MaruDialogue.pick(
                        MaruDialogue.guildmateAgain(event.memberName.trim().substringBefore(' '), event.toLevel),
                        input.quiet.memory,
                        input.quiet.visitSeed
                    )
                else -> MaruLine("guild.first", event.maruLine)
            }
            MaruMoment(
                record = record(input, MaruPresentationKind.GUILD, line, eventKey, event.arrivalKey),
                guildmate = event,
                guildmateLine = line.text
            )
        }
    }

    private fun observationCandidate(obs: LivingCompanionObservation, input: MaruVisitInput) =
        Candidate(obs.presentationKind, obs.eventKey, obs.observationKey, obs.observedAtEpochMs) { told ->
            observationMoment(obs, obs.presentationKind, input, told)
        }

    private fun observationMoment(
        obs: LivingCompanionObservation,
        kind: MaruPresentationKind,
        input: MaruVisitInput,
        told: MaruPresentationRecord?
    ): MaruMoment {
        val keepsWords = told != null && (told.variantId == obs.id || kind == MaruPresentationKind.MAJOR_MILESTONE)
        val line = MaruLine(obs.id, told?.text?.takeIf { keepsWords } ?: obs.headline)
        return MaruMoment(
            record = record(input, kind, line, obs.eventKey, obs.observationKey).copy(
                ideaGroup = "${MaruRemembersEngine.MEMORY_IDEA_PREFIX}observed.${obs.kind.name.lowercase()}",
                linkedMemoryId = obs.linkedMemoryId,
                linkedKeepsakeId = obs.linkedKeepsakeId
            ),
            observation = obs.copy(headline = line.text)
        )
    }

    // --- Quiet visits ----------------------------------------------------------------------------

    private fun syncReply(input: MaruVisitInput, thisVisit: List<MaruPresentationRecord>): MaruMoment? {
        val token = input.quietSyncToken?.takeIf { it.isNotBlank() } ?: return null
        if (thisVisit.any { it.kind == MaruPresentationKind.SYNC_REPLY }) return null
        return MaruGreetingSelector.selectUnchangedArmorySync(input.quiet)?.let {
            greetingMoment(input, it, MaruPresentationKind.SYNC_REPLY).copy(answeredSyncToken = token)
        }
    }

    /** Shows what he said earlier in this visit again, word for word, even after the app was restarted. */
    private fun restore(input: MaruVisitInput, shown: MaruPresentationRecord): MaruMoment {
        if (shown.isAcknowledged || shown.sourceKey?.let { it in input.acknowledgedKeys } == true) return MaruMoment.Silent
        if (shown.eventKey != null && !shown.eventKey.startsWith(MaruEventKeys.ASSOCIATION_PREFIX)) {
            val obs = input.observations.firstOrNull { it.eventKey == shown.eventKey }
            return if (shown.kind == MaruPresentationKind.CALLBACK && obs != null) {
                observationMoment(obs, shown.kind, input, shown)
            } else {
                MaruMoment.Silent
            }
        }
        val text = shown.text ?: return MaruMoment.Silent
        return MaruMoment(
            record = shown,
            greeting = MaruGreetingSelection(
                trigger = when {
                    shown.kind == MaruPresentationKind.SYNC_REPLY -> MaruGreetingTrigger.QUIET_SYNC_ARMORY
                    shown.kind == MaruPresentationKind.CALLBACK -> MaruGreetingTrigger.QUIET_MEMORY
                    else -> MaruGreetingTrigger.QUIET_AMBIENT
                },
                lineId = shown.variantId,
                ideaGroup = shown.ideaGroup,
                text = text,
                isSilence = false,
                linkedMemoryId = shown.linkedMemoryId,
                linkedKeepsakeId = shown.linkedKeepsakeId
            )
        )
    }

    private fun quietVisit(input: MaruVisitInput, waiting: List<Candidate>): MaruMoment {
        val ctx = input.quiet
        if (isSilenceDue(ctx.memory)) return greetingMoment(input, MaruGreetingSelector.selectQuietAmbient(ctx))
        if (isComfortablyQuiet(input)) return greetingMoment(input, MaruGreetingSelector.silence())
        routineRemark(input)?.let { return it }

        val recentlyToldKeys = ctx.memory.presentations
            .filter { it.isAudibleTo(input.characterKey) && ctx.nowMs - it.shownAtEpochMs < CALLBACK_COOLDOWN_MS }
            .flatMapTo(HashSet()) { it.relatedEventKeys + listOfNotNull(it.eventKey) }
        // A milestone he has already looked back on is done, however long ago that was.
        val lookedBackOn = ctx.memory.presentations
            .filter { it.isAudibleTo(input.characterKey) && it.variantId.startsWith("${MaruDialogue.RECALL_PREFIX}.") }
            .flatMap { it.relatedEventKeys }
        val waitingKeys = waiting.flatMapTo(HashSet()) { it.allKeys }
        val withheld = recentlyToldKeys + waitingKeys + lookedBackOn
        val remembering = ctx.copy(withheldEventKeys = withheld)
        val justReminisced = ctx.memory.recentIdeaGroups.lastOrNull()
            ?.startsWith(MaruRemembersEngine.MEMORY_IDEA_PREFIX) == true

        if (!justReminisced && !ctx.hasSyncError && MaruRemembersEngine.shouldReminisceThisVisit(ctx)) {
            association(input, withheld, waitingKeys)?.let { return it }
            val observed = untold(
                input.observations.filter { it.presentationKind == MaruPresentationKind.CALLBACK && it.eventKey !in withheld },
                input.characterKey,
                input.acknowledgedKeys,
                ctx.memory,
                ctx.nowMs
            ).firstOrNull()
            val remembered = MaruRemembersEngine.selectQuietMemoryIfEligible(remembering)
            val preferObserved = (ctx.visitSeed.hashCode() ushr 7) % 2 == 0
            if (observed != null && (preferObserved || remembered == null)) {
                return observationMoment(observed, MaruPresentationKind.CALLBACK, input, null)
            }
            if (remembered != null) return greetingMoment(input, remembered)
        }
        return greetingMoment(input, MaruGreetingSelector.selectQuietAmbient(ctx))
    }

    /** The player only stepped out for a while and he has already said hello. With people he knows, that will do. */
    private fun isComfortablyQuiet(input: MaruVisitInput): Boolean {
        val before = input.visit.previousEndedAtEpochMs ?: return false
        val lastPrimary = input.quiet.memory.presentations.filter { it.kind.isPrimary }.maxByOrNull { it.shownAtEpochMs }
        return input.familiarity.ease > MaruEase.NEW_HERE &&
            input.visit.startedAtEpochMs - before < JUST_STEPPED_OUT_MS &&
            lastPrimary != null && lastPrimary.kind != MaruPresentationKind.SILENCE &&
            input.visit.startedAtEpochMs - lastPrimary.shownAtEpochMs < ONE_DAY_MS
    }

    /** Lets on that he knows when to expect the player. After days away, being back comes first. */
    private fun routineRemark(input: MaruVisitInput): MaruMoment? {
        val ctx = input.quiet
        val routine = input.familiarity.routine ?: return null
        val gapMs = input.visit.startedAtEpochMs - (input.visit.previousEndedAtEpochMs ?: 0L)
        if (routine.kind == MaruRoutine.Kind.SAME_HOUR && gapMs >= RETURN_GAP_MS) return null
        val wasRecent = ctx.memory.presentations.any {
            it.variantId.startsWith("${MaruDialogue.ROUTINE_PREFIX}.") && ctx.nowMs - it.shownAtEpochMs < ROUTINE_COOLDOWN_MS
        }
        if (wasRecent) return null
        val line = MaruDialogue.pick(MaruDialogue.routine(routine), ctx.memory, ctx.visitSeed)
        return greetingMoment(
            input,
            MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_AMBIENT,
                lineId = line.id,
                ideaGroup = MaruDialogue.ROUTINE_PREFIX,
                text = line.text,
                isSilence = false
            )
        )
    }

    /** One thing on record that reminds him of another. Rare on purpose, whichever character it is about. */
    private fun association(input: MaruVisitInput, withheld: Set<String>, waitingKeys: Set<String>): MaruMoment? {
        val ctx = input.quiet
        val wasRecent = ctx.memory.presentations.any {
            MaruDialogue.isAssociation(it.variantId) && ctx.nowMs - it.shownAtEpochMs < ASSOCIATION_COOLDOWN_MS
        }
        if (wasRecent) return null
        return habitRemark(input) ?: weaponEcho(input, waitingKeys) ?: milestoneRecall(input, withheld)
    }

    /** Once per new weapon, after its own news has been told, and not soon after the old one's farewell. */
    private fun weaponEcho(input: MaruVisitInput, waitingKeys: Set<String>): MaruMoment? {
        val ctx = input.quiet
        val echo = input.familiarity.weaponEcho ?: return null
        val oldName = echo.retired.itemName
        val replacedAt = echo.retired.confirmedReplacedAtEpochMs ?: return null
        val eventKey = MaruEventKeys.weaponEcho(input.characterKey, echo.newItemId, echo.newSinceMs, echo.retired.itemId)
        val farewell = MaruEventKeys.retirement(input.characterKey, echo.retired.itemId, replacedAt)
        if (farewell in waitingKeys || MaruEventKeys.gear(input.characterKey, echo.newSinceMs) in waitingKeys) return null
        // A farewell or an earlier echo needs a long rest. A passing mention needs a shorter one, or it would outlast
        // the time a weapon is new.
        val saidEnough = ctx.memory.presentations.filter { it.isAudibleTo(input.characterKey) }.any {
            val agoMs = ctx.nowMs - it.shownAtEpochMs
            it.eventKey == eventKey ||
                it.covers(listOf(farewell)) && agoMs < CALLBACK_COOLDOWN_MS ||
                it.text?.contains(oldName) == true && agoMs < ASSOCIATION_COOLDOWN_MS
        }
        if (saidEnough) return null
        val line = MaruDialogue.pick(MaruDialogue.weaponEcho(oldName), ctx.memory, ctx.visitSeed)
        return associationMoment(input, line, eventKey, listOf(farewell, MaruEventKeys.gear(input.characterKey, replacedAt)))
    }

    /** Once per milestone. If he has looked back on it in any other words, that was the once. */
    private fun milestoneRecall(input: MaruVisitInput, withheld: Set<String>): MaruMoment? {
        val told = input.quiet.memory.presentations.filter { it.isAudibleTo(input.characterKey) }
        val milestone = input.familiarity.pastMilestones.firstOrNull { past ->
            past.eventKeys.none { it in withheld } &&
                told.none { it.kind == MaruPresentationKind.CALLBACK && it.covers(past.eventKeys) }
        } ?: return null
        val line = MaruDialogue.milestoneRecall(milestone.level, milestone.profession)
        return associationMoment(
            input, line, MaruEventKeys.recall(milestone.eventKeys.first()), milestone.eventKeys, milestone.page.id
        )
    }

    private fun associationMoment(
        input: MaruVisitInput,
        line: MaruLine,
        eventKey: String,
        about: List<String>,
        memoryId: String? = null
    ): MaruMoment {
        val moment = greetingMoment(
            input,
            MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_MEMORY,
                lineId = line.id,
                ideaGroup = "${MaruRemembersEngine.MEMORY_IDEA_PREFIX}${line.id}",
                text = line.text,
                isSilence = false,
                linkedMemoryId = memoryId
            )
        )
        return moment.copy(record = moment.record?.copy(eventKey = eventKey, relatedEventKeys = about))
    }

    /** Teases about a habit that has paused. It needs the habit, a later check-in that saw the pause, and the item still being worn. */
    private fun habitRemark(input: MaruVisitInput): MaruMoment? {
        val ctx = input.quiet
        val worn = ctx.activeHero?.equippedItems.orEmpty()
        // Time without a check-in proves nothing, so the pause only runs to the last look that still showed the item.
        fun daysSeen(habit: MaruSlotHabit): Long = input.tenure
            .filter {
                it.characterKey == input.characterKey && it.itemId == habit.currentItemId &&
                    it.slotGroup == habit.slotGroup && !it.isRetired
            }
            .maxOfOrNull { (it.lastObservedEpochMs - habit.lastSwapAtMs) / ONE_DAY_MS } ?: 0L
        val habit = input.familiarity.habits.values
            .sortedByDescending { it.swaps }
            .firstOrNull { habit ->
                val lastTeased = ctx.memory.presentations
                    .filter { it.characterKey == input.characterKey && it.variantId.startsWith("habit.${habit.slotGroup}.") }
                    .maxOfOrNull { it.shownAtEpochMs } ?: 0L
                habit.currentItemName != null &&
                    daysSeen(habit) >= HABIT_PAUSE_DAYS &&
                    ctx.nowMs - lastTeased >= HABIT_COOLDOWN_MS &&
                    // Once per pause. A bigger number of days is not a new remark.
                    ctx.memory.presentations.none {
                        it.characterKey == input.characterKey && it.variantId == "habit.${habit.slotGroup}.paused" &&
                            it.shownAtEpochMs >= habit.lastSwapAtMs
                    } &&
                    worn.any { it.itemId == habit.currentItemId && EquipmentTenureRules.slotGroupFor(it.slot) == habit.slotGroup }
            } ?: return null
        val line = MaruDialogue.habitPaused(habit, habit.currentItemName!!, daysSeen(habit))
        return greetingMoment(
            input,
            MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_MEMORY,
                lineId = line.id,
                ideaGroup = "${MaruRemembersEngine.MEMORY_IDEA_PREFIX}habit.${habit.slotGroup}",
                text = line.text,
                isSilence = false
            )
        )
    }

    /** A record for something the player asked to hear, so it isn't offered again as news or as a memory. */
    fun requested(obs: LivingCompanionObservation, characterKey: String, visitId: Long, nowMs: Long) =
        MaruPresentationRecord(
            characterKey = characterKey,
            kind = MaruPresentationKind.REQUESTED,
            variantId = obs.id,
            shownAtEpochMs = nowMs,
            visitId = visitId,
            eventKey = obs.eventKey,
            sourceKey = obs.observationKey,
            text = obs.headline,
            linkedMemoryId = obs.linkedMemoryId,
            linkedKeepsakeId = obs.linkedKeepsakeId
        )

    /** Before there is a first page there is nothing to say about this character, but guild news can't wait. */
    fun decideBeforeFirstPage(input: MaruVisitInput): MaruMoment =
        decide(input.copy(arrivals = emptyList(), observations = emptyList())).takeIf { it.guildmate != null }
            ?: MaruMoment.Silent

    /** The history entry for a quiet line that was chosen elsewhere and handed to the Campfire. */
    fun recordFor(selection: MaruGreetingSelection, input: MaruVisitInput): MaruPresentationRecord? =
        greetingMoment(input, selection).record

    private fun greetingMoment(
        input: MaruVisitInput,
        selection: MaruGreetingSelection,
        kind: MaruPresentationKind = when {
            selection.isSilence -> MaruPresentationKind.SILENCE
            selection.trigger == MaruGreetingTrigger.QUIET_MEMORY -> MaruPresentationKind.CALLBACK
            selection.trigger == MaruGreetingTrigger.QUIET_SYNC_ARMORY -> MaruPresentationKind.SYNC_REPLY
            else -> MaruPresentationKind.AMBIENT
        }
    ): MaruMoment {
        val line = MaruLine(selection.lineId ?: "silence", selection.text.orEmpty())
        val memory = selection.linkedMemoryId?.let { id -> input.quiet.sketchbookMemories.firstOrNull { it.id == id } }
        val keepsake = selection.linkedKeepsakeId?.let { id -> input.quiet.hearthKeepsakes.firstOrNull { it.id == id } }
        return MaruMoment(
            record = record(input, kind, line, eventKey = null, sourceKey = null).copy(
                text = selection.text,
                ideaGroup = selection.ideaGroup,
                relatedEventKeys = listOfNotNull(
                    memory?.let(MaruEventKeys::memory),
                    keepsake?.let { MaruEventKeys.keepsake(input.characterKey, it) }
                ),
                linkedMemoryId = selection.linkedMemoryId,
                linkedKeepsakeId = selection.linkedKeepsakeId
            ),
            greeting = selection
        )
    }

    private fun record(
        input: MaruVisitInput,
        kind: MaruPresentationKind,
        line: MaruLine,
        eventKey: String?,
        sourceKey: String?
    ) = MaruPresentationRecord(
        characterKey = input.characterKey,
        kind = kind,
        variantId = line.id,
        shownAtEpochMs = maxOf(input.quiet.nowMs, input.visit.startedAtEpochMs),
        visitId = input.visit.startedAtEpochMs,
        eventKey = eventKey,
        sourceKey = sourceKey,
        text = line.text
    )
}
