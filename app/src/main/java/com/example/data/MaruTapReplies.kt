package com.example.data

/** How Maru's body answers a tap. Each one maps onto a pose the Campfire illustration already has. */
enum class MaruTapReaction {
    /** Lifts his head for a moment. */
    LOOK_UP,

    /** A glance, and back to what he was doing. */
    SIDE_EYE,

    /** Nothing. On purpose. */
    IGNORE,

    /** Slow to surface and slow to go under again. */
    SLEEPY,

    /** Makes himself comfortable next to the player. */
    SETTLE,

    /** Openly pleased. Milestones only. */
    GLAD
}

data class MaruTapReply(val line: MaruLine?, val reaction: MaruTapReaction)

/** What was going on when the player tapped him. */
data class MaruTapSituation(
    val nowMs: Long = 0L,
    /** The player was petting him a moment ago. */
    val wasJustPetted: Boolean = false,
    /** Up, but not for much longer. */
    val isNoddingOff: Boolean = false,
    val isLateNight: Boolean = false
)

/**
 * What a deliberate tap gets. The first tap always gets his attention, because it also opens the tray.
 * After that he answers, pretends not to notice, gives in and finally moves over, in an order that depends on his
 * mood that visit; he never blocks anything.
 */
object MaruTapReplies {

    private const val ONE_HOUR_MS = 3_600_000L
    /** A remark about the moment is only good once in a while. After these he falls back on his usual answers. */
    private const val MOMENT_REST_MS = 12L * ONE_HOUR_MS
    private const val HABIT_REST_MS = 4L * 24L * ONE_HOUR_MS
    private const val SHARED_REST_MS = 21L * 24L * ONE_HOUR_MS

    private enum class Beat { GLANCE, AGAIN, IGNORE, CONCEDE, SETTLE }

    private val even = listOf(Beat.AGAIN, Beat.IGNORE, Beat.CONCEDE, Beat.SETTLE)
    /** Looks, and leaves it at that for a while. */
    private val aloof = listOf(Beat.GLANCE, Beat.IGNORE, Beat.AGAIN, Beat.CONCEDE, Beat.SETTLE)
    private val fond = listOf(Beat.CONCEDE, Beat.SETTLE)

    /** One mood per visit. Moods are for people he knows; with anyone else he sticks to his manners. */
    private fun moodOf(ease: MaruEase, visitId: Long): List<Beat> =
        if (ease == MaruEase.NEW_HERE) even else when (roll("$visitId|mood") % 5) {
            0, 1 -> even
            2, 3 -> aloof
            else -> fond
        }

    private fun roll(seed: String) = seed.hashCode() and 0x7fffffff

    fun reply(
        tapNumber: Int,
        isAsleep: Boolean,
        moment: MaruMoment,
        familiarity: MaruFamiliarity,
        firstSeenLevel: Int?,
        history: MaruGreetingMemory,
        visitId: Long,
        situation: MaruTapSituation = MaruTapSituation()
    ): MaruTapReply {
        val seed = "$visitId|tap|$tapNumber"
        fun rested(pool: List<MaruLine>, restMs: Long) =
            pool.filter { situation.nowMs - history.lastShownAt(it.id) >= restMs || history.lastShownAt(it.id) == 0L }
                .takeIf { it.isNotEmpty() }
        fun say(pool: List<MaruLine>, reaction: MaruTapReaction) =
            MaruTapReply(MaruDialogue.pick(pool, history, seed), reaction)

        if (moment.isCelebration) {
            val page = moment.arrival?.memoryLinked
            val level = moment.arrival?.levelGain?.second
                ?: moment.record?.eventKey?.takeIf { it.startsWith("level|") }?.substringAfterLast('|')?.toIntOrNull()
            val pool = MaruDialogue.celebration(level, page?.professionName, firstSeenLevel)
            return MaruTapReply(pool[(tapNumber - 1).mod(pool.size)], MaruTapReaction.GLAD)
        }
        // His own observation is what "Tell me more" refers to, so the first tap leaves it standing.
        if (tapNumber <= 1 && moment.observation != null) return MaruTapReply(null, MaruTapReaction.LOOK_UP)

        if (situation.wasJustPetted) {
            rested(MaruDialogue.petted, MOMENT_REST_MS)?.let { return say(it, MaruTapReaction.LOOK_UP) }
        }
        if (situation.isNoddingOff && !isAsleep) {
            rested(MaruDialogue.noddingOff, MOMENT_REST_MS)?.let { return say(it, MaruTapReaction.SLEEPY) }
        }
        if (tapNumber <= 1) {
            if (moment.arrival != null) return say(MaruDialogue.attendingNews, MaruTapReaction.LOOK_UP)
            val hasSaidHisPiece = moment.isSilent &&
                history.presentations.any { it.visitId == visitId && it.kind.isPrimary && it.isAcknowledged }
            // The first time he is ever tapped he just answers. Anything more personal can wait.
            val knowsThePlayer = familiarity.ease > MaruEase.NEW_HERE &&
                history.presentations.any { it.kind == MaruPresentationKind.TAP_REPLY }
            val pool = MaruDialogue.saidHisPiece.takeIf { hasSaidHisPiece }?.let { rested(it, HABIT_REST_MS) }
                ?: MaruDialogue.lateNight.takeIf { isAsleep && situation.isLateNight && knowsThePlayer }?.let { rested(it, HABIT_REST_MS) }
                ?: MaruDialogue.expected.takeIf { familiarity.routine != null }?.let { rested(it, HABIT_REST_MS) }
                ?: MaruDialogue.shared(familiarity).takeIf { knowsThePlayer && roll("$visitId|shared") % 3 == 0 }?.let { rested(it, SHARED_REST_MS) }
                ?: when {
                    isAsleep -> MaruDialogue.woken
                    familiarity.ease == MaruEase.OLD_HANDS -> MaruDialogue.attending + MaruDialogue.oldHandsAttending
                    else -> MaruDialogue.attending
                }
            return say(pool, MaruTapReaction.LOOK_UP)
        }
        return when (moodOf(familiarity.ease, visitId).getOrNull(tapNumber - 2)) {
            Beat.GLANCE -> MaruTapReply(null, MaruTapReaction.SIDE_EYE)
            Beat.AGAIN -> say(MaruDialogue.again, MaruTapReaction.SIDE_EYE)
            Beat.IGNORE -> say(MaruDialogue.ignoring, MaruTapReaction.IGNORE)
            Beat.CONCEDE -> say(MaruDialogue.conceding, if (isAsleep) MaruTapReaction.SLEEPY else MaruTapReaction.LOOK_UP)
            Beat.SETTLE -> say(MaruDialogue.settling, MaruTapReaction.SETTLE)
            // He has moved over. That was the answer; more tapping doesn't get a better one.
            null -> MaruTapReply(null, MaruTapReaction.IGNORE)
        }
    }

    /** Late at night he would rather stay down, but only for people who have got him up before and know that it works. */
    fun isReluctantAtNight(familiarity: MaruFamiliarity, history: MaruGreetingMemory): Boolean =
        familiarity.ease > MaruEase.NEW_HERE && hasComplained(history)

    private fun hasComplained(history: MaruGreetingMemory) = MaruDialogue.wakingUp.any { history.lastShownAt(it.id) > 0L }

    /** For the tap he turns down before he gets up. */
    fun notYet(history: MaruGreetingMemory, visitId: Long, tapNumber: Int): MaruLine =
        MaruDialogue.pick(MaruDialogue.notYet, history, "$visitId|not yet|$tapNumber")

    fun dozedOff(history: MaruGreetingMemory, visitId: Long): MaruLine =
        MaruDialogue.pick(MaruDialogue.dozedOff, history, "$visitId|dozed")

    /**
     * The tap that gets a sleeping Maru up. He complains the first time, and only now and then after that;
     * otherwise getting up is answer enough.
     */
    fun waking(history: MaruGreetingMemory, visitId: Long, tapNumber: Int): MaruLine? {
        val seed = "$visitId|wake|$tapNumber"
        if (hasComplained(history) && (seed.hashCode() and 0x7fffffff) % 3 != 0) return null
        return MaruDialogue.pick(MaruDialogue.wakingUp, history, seed)
    }

    fun record(reply: MaruLine, characterKey: String, visitId: Long, nowMs: Long) = MaruPresentationRecord(
        characterKey = characterKey,
        kind = MaruPresentationKind.TAP_REPLY,
        variantId = reply.id,
        shownAtEpochMs = nowMs,
        visitId = visitId,
        text = reply.text
    )
}
