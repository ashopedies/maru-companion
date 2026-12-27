package com.example.data

import com.example.domain.GearSlot
import java.util.Locale

/** One way of saying something. A gesture describes what Maru does instead of quoting him. */
data class MaruLine(val id: String, val text: String, val isGesture: Boolean = false)

/**
 * Maru's handwritten lines.
 *
 * He is a particular dog with opinions about somebody else's adventures: dry, observant, a bit stubborn,
 * unimpressed by default and fond of the player mostly through what he does. When writing more:
 * - Short. He would rather not be talking.
 * - Tease the habit, never the person. No line may discourage, guilt or keep count of absences.
 * - No praise as punctuation. Real milestones get a real reaction, which only works if it stays rare.
 * - Warmth is a gesture (moving over, staying awake), not a declaration.
 * - Never claim more than the records passed in, and never invent a past for him.
 * - The first line of a pool is the one used the first time.
 */
object MaruDialogue {

    /** How recent the previous change must be for "we just did this". */
    private const val JUST_NOW_MS = 10L * 24L * 3_600_000L
    /** From here on the number is the joke. */
    private const val LONG_JOKE_SWAPS = 10

    /**
     * Prefers wording he has not used, then any of the ones he used longest ago, so a small pool doesn't turn into
     * a fixed round. Same inputs, same line.
     */
    fun pick(pool: List<MaruLine>, history: MaruGreetingMemory, seed: String): MaruLine {
        require(pool.isNotEmpty()) { "Maru needs something to say" }
        val shownAt = pool.associateWith { history.lastShownAt(it.id) }
        if (shownAt.values.all { it == 0L }) return pool.first()
        val unused = pool.filter { shownAt[it] == 0L }
        val candidates = unused.ifEmpty { pool.sortedBy { shownAt.getValue(it) }.take(maxOf(1, pool.size / 2)) }
        return candidates[(seed.hashCode() and 0x7fffffff) % candidates.size]
    }

    private fun lines(prefix: String, vararg texts: String, gesture: Boolean = false) =
        texts.mapIndexed { i, text -> MaruLine("$prefix.${i + 1}", text, gesture) }

    // --- Tapping him -------------------------------------------------------------------------------

    val woken = lines(
        "tap.woken",
        "I was sleeping.",
        "This had better be interesting.",
        "You're standing in my warm.",
        "One eye. That's what you get.",
        "I heard you. I was hoping you'd think I hadn't.",
        "Mm. Is it morning."
    )

    /** For the tap that actually gets him up. */
    val wakingUp = lines(
        "tap.wake",
        "Fine. I'm awake.",
        "Both eyes. I hope you're satisfied.",
        "Up. Under protest.",
        "You win. Don't tell anyone.",
        "I was in the middle of something. It was sleep."
    )

    /** For the tap he turns down first. The next one always works. */
    val notYet = lines("tap.not_yet.said", "No.", "In a minute.", "You're very sure about this. I'm not.") +
        lines("tap.not_yet.done", "He looks at you. He shuts the eye again.", "He breathes out and stays exactly where he is.", gesture = true)

    /** The tray's last word when he goes back to sleep. */
    val dozedOff = lines(
        "tap.dozed",
        "He held out for a while. Then he didn't.",
        "He turns around once and lies down where he was.",
        "He's asleep again. It didn't take long.",
        gesture = true
    )

    /** For a tap while his eyes are already closing. */
    val noddingOff = lines(
        "tap.nodding",
        "I was almost gone.",
        "My eyes were closing for a reason.",
        "I'd just got comfortable. You have a gift."
    )

    /** For a tap right after being petted. */
    val petted = lines(
        "tap.petted",
        "You stopped.",
        "I didn't say stop.",
        "We can do that again. I'm not going to ask.",
        "That was nearly the right spot."
    )

    val lateNight = lines(
        "tap.late",
        "It's dark out. I checked. With one eye.",
        "Night's for sleeping. I've been demonstrating.",
        "You're up late. So now I'm up late."
    )

    /** For a tap after his news was answered. */
    val saidHisPiece = lines(
        "tap.said",
        "I've said my bit.",
        "That was all of it. I only had the one."
    )

    /** For a visit at the usual time. */
    val expected = lines(
        "tap.expected",
        "About when I thought.",
        "I'd set this time aside for ignoring you.",
        "You keep regular hours. I approve of that."
    )

    /** Things the two of them both know. Everything here comes from [MaruFamiliarity]'s records. */
    fun shared(familiarity: MaruFamiliarity): List<MaruLine> = buildList {
        familiarity.faithfulItem?.let {
            add(MaruLine("tap.shared.item.${it.itemId}.1", "Still ${it.name}, I see. I've got used to it."))
            add(MaruLine("tap.shared.item.${it.itemId}.2", "You and ${it.name}. I don't ask any more."))
        }
        familiarity.levelWhenMet?.let {
            add(MaruLine("tap.shared.met.$it", "You were level $it on my first page. I've had to buy more pages."))
        }
    }

    val attending = lines(
        "tap.attending",
        "Yes?",
        "Go on, then.",
        "I'm listening. Mostly.",
        "I was watching the door. It can wait.",
        "You have my attention. Some of it."
    )

    /** For a tap while his own news card is still open. */
    val attendingNews = lines(
        "tap.news",
        "It's on the card. I'm not reading it to you.",
        "I noticed before you did.",
        "Yes. I saw."
    )

    val again = lines(
        "tap.again",
        "Yes. Still here.",
        "Nothing's changed since a moment ago.",
        "I haven't moved. You'd have noticed.",
        "You did that already.",
        "Still me."
    )

    val ignoring = lines(
        "tap.ignoring",
        "One ear turns your way. The rest of him doesn't.",
        "He looks at the fire instead. Very carefully.",
        "He has decided to be asleep.",
        "A long breath, out through the nose.",
        gesture = true
    )

    val conceding = lines(
        "tap.conceding",
        "All right. But I'm not getting up.",
        "You're persistent. I respect it. Slightly.",
        "If this is about ears, go on.",
        "Fine. You can sit."
    )

    val settling = lines(
        "tap.settling",
        "He shifts over. There's room beside him now.",
        "He puts his chin on your boot and closes his eyes.",
        "He turns around once and lies down closer.",
        gesture = true
    )

    /** Only with characters he shares some history with. */
    val oldHandsAttending = lines(
        "tap.known",
        "I knew it was you.",
        "You again. Good.",
        "You sit there. I sit here. It works."
    )

    // --- Quiet visits ------------------------------------------------------------------------------

    private class Quiet(val idea: String, val ease: MaruEase, val text: String)

    private val quiet = listOf(
        Quiet("no_plans", MaruEase.NEW_HERE, "I had no plans. It was going rather well."),
        Quiet("report", MaruEase.NEW_HERE, "Nothing to report. I checked lying down."),
        Quiet("sit", MaruEase.NEW_HERE, "You can sit. You don't have to say anything."),
        Quiet("moved", MaruEase.NEW_HERE, "I moved once. It wasn't worth it."),
        Quiet("noise", MaruEase.NEW_HERE, "There was a noise earlier. I ignored it until it left."),
        Quiet("supervising", MaruEase.NEW_HERE, "Somebody has to watch the fire. I'm doing it with my eyes shut."),
        Quiet("floor", MaruEase.NEW_HERE, "The floor's better than the chair. You'd know if you tried it."),
        Quiet("enthusiasm", MaruEase.NEW_HERE, "If you want enthusiasm, try the kettle."),
        Quiet("footsteps", MaruEase.SETTLED, "Knew it was you. Same footsteps."),
        Quiet("arrangement", MaruEase.SETTLED, "You do the adventuring. I do this. It's a fair split."),
        Quiet("wrong_chair", MaruEase.SETTLED, "You always pick that chair. It's the wrong one. Sit."),
        Quiet("getting_up", MaruEase.OLD_HANDS, "I don't get up for people. I thought about it, though."),
        Quiet("book", MaruEase.OLD_HANDS, "Your book's getting heavy. I use it as a pillow."),
        Quiet("stay", MaruEase.OLD_HANDS, "You can stay as long as you like. I wasn't going to say so."),
        Quiet("usual", MaruEase.OLD_HANDS, "The usual? The usual is nothing. I've got it ready.")
    )

    internal fun quietPhrases(ease: MaruEase): List<MaruPhrase> = quiet
        .filter { it.ease <= ease }
        .map { MaruPhrase("ambient.maru.${it.idea}", MaruGreetingTrigger.QUIET_AMBIENT, "maru_${it.idea}", it.text) }

    /** What he says of his own accord about the time of the visit, which has to be a usual one. */
    fun routine(routine: MaruRoutine): List<MaruLine> = when (routine.kind) {
        MaruRoutine.Kind.SAME_WEEKDAY -> lines(
            "$ROUTINE_PREFIX.weekday",
            "This is your day for it. I'd worked that out.",
            "Same day, about the same time. One of us is predictable. I was already here."
        )
        MaruRoutine.Kind.SAME_HOUR -> when (routine.partOfDay) {
            MaruRoutine.PartOfDay.MORNING -> lines("$ROUTINE_PREFIX.morning", "Mornings, then. I'd have picked later.")
            MaruRoutine.PartOfDay.NIGHT -> lines("$ROUTINE_PREFIX.night", "Late again. The fire's used to it. So am I.")
            else -> emptyList()
        } + lines(
            "$ROUTINE_PREFIX.hour",
            "You're usually here about now. I'd moved over already. Slightly.",
            "You turn up, I pretend to be asleep. It's a good arrangement.",
            "About this time, then. I don't have a clock. I have you."
        )
    }

    const val ROUTINE_PREFIX = "routine"

    val restingTray = listOf(
        "The rug and I are busy.",
        "I'm listening. This is what it looks like.",
        "There's room. There's always been room.",
        "Nothing needs doing. I've made sure of it."
    )

    val awakeTray = listOf(
        "I'm up. Don't get used to it.",
        "The ledger's there. So is the floor. Your choice.",
        "I got up for this. I'd like that noted."
    )

    // --- Coming back -------------------------------------------------------------------------------

    val returning = lines(
        "return.long",
        "Oh. You're back.",
        "There you are.",
        "Your chair's still there. I only sat in it a bit."
    )

    val returningGesture = lines(
        "return.gesture",
        "He doesn't get up. His tail gives him away.",
        "He looks away first. Then he looks back.",
        "He moves over. Only slightly.",
        gesture = true
    )

    // --- Milestones --------------------------------------------------------------------------------

    fun levelSixty() = lines("level.60", "Well. Look at you.", "Sixty. Come here a minute.")

    fun levelMilestone(level: Int) = if (level >= 40) {
        lines("level.40", "Forty. You'll be wanting something faster than feet.", "Forty. All right. That one's worth getting up for.")
    } else {
        lines("level.20", "Twenty. You're getting hard to ignore.", "Twenty already. I'm impressed. Briefly.")
    }

    fun level(from: Int, to: Int): List<MaruLine> = when {
        to in 55..59 -> lines("level.near60", "Level $to. I can see sixty from here.", "Level $to. Nearly. I'm not saying anything.")
        to - from >= 3 -> lines("level.jump", "${to - from} levels. You might have said something.", "Level $to. You've been busy. I haven't.")
        else -> lines(
            "level.step",
            "Level $to. I saw.",
            "That's level $to written down. Carry on.",
            "Level $to. You look the same to me.",
            "Another level. The fire didn't notice. I did."
        )
    }

    fun mastery(profession: String) = lines(
        "prof.mastery",
        "Right. I suppose you're the expert now.",
        "$profession. All of it. Hm. Good."
    )

    fun professionStep(profession: String, tier: Int) = lines(
        "prof.step",
        "$profession, $tier. It's starting to look deliberate.",
        "$profession $tier. I can smell it from here.",
        "$tier in $profession. You kept at it. I noticed."
    )

    /** While a major milestone is open, everything he says is about that. The snark waits. */
    fun celebration(level: Int?, profession: String?, firstSeenLevel: Int?): List<MaruLine> = when {
        level != null && level >= 60 -> buildList {
            add(MaruLine("cheer.60.1", "I stayed awake for this one."))
            if (firstSeenLevel != null && firstSeenLevel in 1 until level) {
                add(MaruLine("cheer.60.2", "You were level $firstSeenLevel when I started this book. I just looked."))
            }
            add(MaruLine("cheer.60.3", "Sit down. Nobody needs anything from you tonight."))
            add(MaruLine("cheer.60.4", "He leans against your leg and stays there.", isGesture = true))
        }
        level != null -> listOf(
            MaruLine("cheer.level.1", "I'm allowed to be pleased. Don't make it strange."),
            MaruLine("cheer.level.2", "That was a proper climb."),
            MaruLine("cheer.level.3", "His tail hits the floor twice. Then he remembers himself.", isGesture = true)
        )
        else -> listOf(
            MaruLine("cheer.prof.1", "There isn't a three hundred and one. You can stop now."),
            MaruLine("cheer.prof.2", "${profession ?: "That"}, all the way up. I'll admit it. Well done."),
            MaruLine("cheer.prof.3", "He sniffs your hands for a while. He seems satisfied.", isGesture = true)
        )
    }

    // --- Equipment ---------------------------------------------------------------------------------

    fun gearChange(slot: GearSlot) = lines(
        "gear.new",
        "That one's new.",
        "You've changed something. The ${slot.label.lowercase(Locale.ROOT)}. I can tell.",
        "Hm. That doesn't smell like you yet.",
        "I'd only just got used to the last one."
    )

    fun gearReturned(itemName: String) = listOf(MaruLine("gear.returned.1", "Back to $itemName, then. I never closed its page."))

    fun gearFarewell(oldName: String) = lines(
        "gear.farewell",
        "What was wrong with the old one?",
        "I'd got used to $oldName.",
        "So $oldName's off, then. I'll leave its page open. You never know."
    )

    /** For opening the shelf of retired gear. About the shelf and himself, never about why something is on it. */
    val retirementShelf = lines(
        "shelf",
        "I don't throw things out. I lie near them.",
        "They're off duty. I still know which is which.",
        "Old things smell better. It isn't up for discussion.",
        "It's a good shelf. Low enough to guard.",
        "I was against tidying. This is as far as I'll go.",
        "You can look. Put them back the way they were."
    )

    /** For a new weapon while an older one is on the shelf. About his own muddle, never about which is better. */
    fun weaponEcho(oldName: String) = lines(
        "$ECHO_PREFIX.weapon",
        "That new weapon. I nearly called it $oldName.",
        "$oldName is still on the shelf. I haven't told it about the new one.",
        "I looked at the new weapon. Then I checked on $oldName."
    )

    /** For a verified milestone, some weeks on. He only knows when he wrote it down, so that is all he says. */
    fun milestoneRecall(level: Int?, profession: String?): MaruLine = when {
        level != null && level >= 60 ->
            MaruLine("$RECALL_PREFIX.60", "Sixty has been in my book a few weeks now. I sleep on that page.")
        level != null ->
            MaruLine("$RECALL_PREFIX.level.$level", "Your level $level page is a few weeks old. I've kept it flat. By lying on it.")
        else ->
            MaruLine("$RECALL_PREFIX.prof", "${profession ?: "That"}, three hundred. That page is a few weeks old. I haven't chewed it.")
    }

    const val HABIT_PREFIX = "habit"
    const val ECHO_PREFIX = "echo"
    const val RECALL_PREFIX = "recall"

    /** Lines that connect one thing on record with another. They only work while they stay rare. */
    fun isAssociation(variantId: String): Boolean =
        variantId.substringBefore('.') in setOf(HABIT_PREFIX, ECHO_PREFIX, RECALL_PREFIX)

    /** A running joke that moves on as the count rises. Callers must have a real [MaruSlotHabit]. */
    fun habitChange(habit: MaruSlotHabit): MaruLine {
        val feet = habit.slotGroup == GearSlot.FEET.name
        val stages = if (feet) {
            listOf(
                "We just did this.",
                "Boots. Again.",
                "That's ${habit.swaps} boot changes in my recent pages. I counted.",
                "I've stopped getting attached to your boots.",
                "I'm not going to mention the boots.",
                "${habit.swaps} boot changes, lately. I've run out of ways to draw a boot."
            )
        } else {
            listOf(
                "We just did this.",
                "That slot never gets any rest.",
                "${habit.swaps} changes in the same place, lately. I'm not judging. I'm counting.",
                "I'll write this one in pencil.",
                "${habit.swaps} changes in the same place, lately. I draw that bit last now."
            )
        }
        val opening = if (habit.lastGapMs <= JUST_NOW_MS) 0 else 1
        val stage = if (habit.swaps >= LONG_JOKE_SWAPS) {
            stages.lastIndex
        } else {
            (habit.swaps - MaruFamiliarity.HABIT_MIN_SWAPS).coerceIn(opening, stages.lastIndex - 1)
        }
        return MaruLine("habit.${habit.slotGroup}.${stage + 1}", stages[stage])
    }

    /**
     * The other half of the joke: the habit has stopped for a while, and he noticed that too.
     * [days] runs from the last swap to the last check-in that still showed the item, not to today.
     */
    fun habitPaused(habit: MaruSlotHabit, itemName: String, days: Long): MaruLine =
        if (habit.slotGroup == GearSlot.FEET.name) {
            MaruLine("habit.FEET.paused", "Same boots in my notes, $days days on. Are you feeling all right?")
        } else {
            MaruLine("habit.${habit.slotGroup}.paused", "Still $itemName in my notes, $days days on. I'm not getting my hopes up.")
        }

    // --- Guild -------------------------------------------------------------------------------------

    fun guildmateAgain(name: String, level: Int) = lines(
        "guild.again",
        "$name again. Lv $level this time.",
        "Lv $level for $name. That one doesn't sit still."
    )
}
