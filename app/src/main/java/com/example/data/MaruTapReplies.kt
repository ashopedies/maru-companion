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

/**
 * What a deliberate tap gets. The first tap always gets his attention, because it also opens the tray.
 * After that he answers, pretends not to notice, gives in and finally moves over; he never blocks anything.
 */
object MaruTapReplies {

    private const val AGAIN = 2
    private const val IGNORING = 3
    private const val CONCEDING = 4
    private const val SETTLING = 5

    fun reply(
        tapNumber: Int,
        isAsleep: Boolean,
        moment: MaruMoment,
        familiarity: MaruFamiliarity,
        firstSeenLevel: Int?,
        history: MaruGreetingMemory,
        visitId: Long
    ): MaruTapReply {
        val seed = "$visitId|tap|$tapNumber"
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

        return when (tapNumber) {
            0, 1 -> when {
                moment.arrival != null -> say(MaruDialogue.attendingNews, MaruTapReaction.LOOK_UP)
                isAsleep -> say(MaruDialogue.woken, MaruTapReaction.LOOK_UP)
                familiarity.ease == MaruEase.OLD_HANDS ->
                    say(MaruDialogue.attending + MaruDialogue.oldHandsAttending, MaruTapReaction.LOOK_UP)
                else -> say(MaruDialogue.attending, MaruTapReaction.LOOK_UP)
            }
            AGAIN -> say(MaruDialogue.again, MaruTapReaction.SIDE_EYE)
            IGNORING -> say(MaruDialogue.ignoring, MaruTapReaction.IGNORE)
            CONCEDING -> say(MaruDialogue.conceding, if (isAsleep) MaruTapReaction.SLEEPY else MaruTapReaction.LOOK_UP)
            SETTLING -> say(MaruDialogue.settling, MaruTapReaction.SETTLE)
            // He has moved over. That was the answer; more tapping doesn't get a better one.
            else -> MaruTapReply(null, MaruTapReaction.IGNORE)
        }
    }

    /**
     * The tap that gets a sleeping Maru up. He complains the first time, and only now and then after that;
     * otherwise getting up is answer enough.
     */
    fun waking(history: MaruGreetingMemory, visitId: Long, tapNumber: Int): MaruLine? {
        val seed = "$visitId|wake|$tapNumber"
        val hasComplained = MaruDialogue.wakingUp.any { history.lastShownAt(it.id) > 0L }
        if (hasComplained && (seed.hashCode() and 0x7fffffff) % 3 != 0) return null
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
