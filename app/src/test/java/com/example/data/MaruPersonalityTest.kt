package com.example.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

/** Whose hours he knows, and how he takes being tapped. */
class MaruPersonalityTest {

    private val berlin = TimeZone.getTimeZone("Europe/Berlin")

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, month, day, hour, minute).atZone(ZoneId.of("Europe/Berlin")).toInstant().toEpochMilli()

    private fun routine(earlier: List<Long>, now: Long) = MaruRoutines.of(earlier, now, berlin)

    // --- Routines ---

    @Test
    fun eveningsByTheFire_areAUsualHour_butOnlyAtThatHour() {
        val evenings = (1..10).map { at(6, it, 20, it * 4) }
        assertEquals(
            MaruRoutine(MaruRoutine.Kind.SAME_HOUR, MaruRoutine.PartOfDay.EVENING),
            routine(evenings, at(6, 11, 20, 30))
        )
        assertNull(routine(evenings, at(6, 11, 9)))
    }

    @Test
    fun aFewVisits_orOneBusyWeek_areNotARoutine() {
        assertNull(routine((1..5).map { at(6, it * 2, 20) }, at(6, 11, 20)))
        assertNull("six days in a row prove nothing", routine((5..10).map { at(6, it, 20) }, at(6, 11, 20)))
        assertNull("nor does one long evening", routine((0..30).map { at(6, 10, 20) + it * 60_000L }, at(6, 11, 20)))
        assertNull("nor last season", routine((1..20).map { at(3, it, 20) }, at(6, 11, 20)))
    }

    @Test
    fun oneEveningAWeek_isAWeekday_andOtherEveningsAreNot() {
        val raids = listOf(at(6, 3, 19, 45), at(6, 10, 20), at(6, 17, 20, 10))
        assertEquals(MaruRoutine.Kind.SAME_WEEKDAY, routine(raids, at(6, 24, 20))?.kind)
        assertNull(routine(raids, at(6, 25, 20)))
        assertNull(routine(raids.drop(1), at(6, 24, 20)))
    }

    @Test
    fun midnightAndSummerTime_doNotBreakAnHour() {
        val late = (1..10).map { if (it % 2 == 0) at(6, it, 23, 40) else at(6, it + 1, 0, 20) }
        assertEquals(MaruRoutine.PartOfDay.NIGHT, routine(late, at(6, 13, 0, 5))?.partOfDay)
        // The clocks went forward on 29 March.
        assertEquals(MaruRoutine.Kind.SAME_HOUR, routine((20..30).map { at(3, it, 20) }, at(3, 31, 20))?.kind)
    }

    @Test
    fun someoneWhoLooksInAtAllHours_hasNoUsualHour() {
        val always = (1..14).flatMap { day -> (8..22 step 2).map { at(6, day, it) } }
        assertNull(routine(always, at(6, 15, 20)))
    }

    @Test
    fun thisVisitAndLaterOnes_proveNothing() {
        val now = at(6, 11, 20)
        assertNull(routine((0..10).map { now + it * 24L * 3_600_000L }, now))
    }

    // --- Taps ---

    private val hourMs = 3_600_000L
    private var history = MaruGreetingMemory()

    private fun tap(
        n: Int,
        visitId: Long = 1L,
        familiarity: MaruFamiliarity = MaruFamiliarity("c"),
        isAsleep: Boolean = false,
        moment: MaruMoment = MaruMoment.Silent,
        situation: MaruTapSituation = MaruTapSituation(nowMs = 1_000L * hourMs)
    ): MaruTapReply = MaruTapReplies.reply(n, isAsleep, moment, familiarity, null, history, visitId, situation).also { reply ->
        reply.line?.let { history = history.recordPresentation(MaruTapReplies.record(it, "c", visitId, situation.nowMs)) }
    }

    private fun idsOf(pool: List<MaruLine>) = pool.map { it.id }

    @Test
    fun beingPetted_isRemarkedOn_whateverTapItIs_andWearsOff() {
        val petted = MaruTapSituation(nowMs = 1_000L * hourMs, wasJustPetted = true)
        assertEquals("You stopped.", tap(1, situation = petted).line?.text)
        val said = (2..MaruDialogue.petted.size).map { tap(it, situation = petted).line!!.id }
        assertTrue(said.all { it in idsOf(MaruDialogue.petted) } && said.toSet().size == said.size)
        assertTrue("then his usual answers", tap(1, situation = petted).line!!.id in idsOf(MaruDialogue.attending))
    }

    @Test
    fun noddingOff_isOnlyForADogWhoIsUp() {
        val drowsy = MaruTapSituation(nowMs = 1_000L * hourMs, isNoddingOff = true)
        assertTrue(tap(3, situation = drowsy).line!!.id in idsOf(MaruDialogue.noddingOff))
        assertTrue(tap(1, isAsleep = true, situation = drowsy).line!!.id in idsOf(MaruDialogue.woken))
    }

    @Test
    fun strangersGetHisManners_friendsGetHisMoods() {
        fun course(visitId: Long, ease: MaruEase) = (2..6).map { tap(it, visitId, MaruFamiliarity("c", ease)).reaction }
        assertEquals(1, (1L..40L).map { course(it, MaruEase.NEW_HERE) }.toSet().size)
        val moods = (1L..40L).map { course(it, MaruEase.OLD_HANDS) }
        assertEquals(3, moods.toSet().size)
        assertTrue("he always comes round in the end", moods.all { MaruTapReaction.SETTLE in it })
        assertEquals("one mood per visit", course(7L, MaruEase.SETTLED), course(7L, MaruEase.SETTLED))
    }

    @Test
    fun aGlance_isAnAnswerWithoutWords() {
        val glances = (1L..40L).map { tap(2, it, MaruFamiliarity("c", MaruEase.OLD_HANDS)) }.filter { it.line == null }
        assertTrue(glances.isNotEmpty() && glances.all { it.reaction == MaruTapReaction.SIDE_EYE })
    }

    @Test
    fun sharedHistory_isOnlyMentionedWhenItIsOnRecord_andSeldom() {
        assertTrue(MaruDialogue.shared(MaruFamiliarity("c", MaruEase.OLD_HANDS)).isEmpty())
        val known = MaruFamiliarity(
            "c", MaruEase.OLD_HANDS, faithfulItem = MaruFaithfulItem(7717, "Ravager"), levelWhenMet = 12
        )
        val shared = idsOf(MaruDialogue.shared(known))
        assertTrue("not the first time he is ever tapped", (1L..60L).all { visit ->
            history = MaruGreetingMemory()
            tap(1, visit, known).line!!.id !in shared
        })
        val told = (1L..60L).mapNotNull { visit ->
            tap(1, visit, known, situation = MaruTapSituation(nowMs = (1_000L + visit * 24L) * hourMs)).line!!.id.takeIf { it in shared }
        }
        assertTrue("${told.size} in 60 visits", told.size in 3..9)
        assertTrue("nobody it is not true of", (1L..60L).none { tap(1, it, MaruFamiliarity("c", MaruEase.NEW_HERE)).line!!.id in shared })
    }

    @Test
    fun lateNight_andTheUsualTime_colourTheFirstTap() {
        val late = MaruTapSituation(nowMs = 1_000L * hourMs, isLateNight = true)
        val settled = MaruFamiliarity("c", MaruEase.SETTLED)
        assertEquals("I was sleeping.", tap(1, familiarity = settled, isAsleep = true, situation = late).line?.text)
        assertTrue("he gets up the usual way at least once", !MaruTapReplies.isReluctantAtNight(settled, history))
        history = history.recordPresentation(MaruTapReplies.record(MaruTapReplies.waking(history, 1L, 2)!!, "c", 1L, 1L))
        assertTrue(MaruTapReplies.isReluctantAtNight(settled, history))
        assertTrue("strangers are spared", !MaruTapReplies.isReluctantAtNight(MaruFamiliarity("c"), history))
        assertTrue(tap(1, familiarity = settled, isAsleep = true, situation = late).line!!.id in idsOf(MaruDialogue.lateNight))
        val usual = MaruFamiliarity("c", routine = MaruRoutine(MaruRoutine.Kind.SAME_HOUR, MaruRoutine.PartOfDay.EVENING))
        assertTrue(tap(1, familiarity = usual).line!!.id in idsOf(MaruDialogue.expected))
    }

    @Test
    fun afterGotIt_heSaysHeIsDone_unlessThereIsNews() {
        history = history.recordPresentation(
            MaruPresentationRecord("c", MaruPresentationKind.PROGRESS, "level.step.1", 1L, 1L, eventKey = "e", acknowledgedAtEpochMs = 2L)
        )
        assertTrue(tap(1).line!!.id in idsOf(MaruDialogue.saidHisPiece))
        val news = MaruMoment(null, arrival = HearthArrivalVerdict(HearthArrivalKind.STANDARD_LEVEL, HearthDogPose.ATTENTIVE_CLASS))
        assertTrue(tap(1, moment = news).line!!.id in idsOf(MaruDialogue.attendingNews))
    }

    @Test
    fun lines_useEveryWording_thenNeverRepeatSoon_andDoNotGoRoundInACircle() {
        val pool = MaruDialogue.woken
        val said = (1..60).map { i ->
            MaruDialogue.pick(pool, history, "visit $i").also {
                history = history.recordPresentation(MaruTapReplies.record(it, "c", i.toLong(), i.toLong()))
            }.id
        }
        assertEquals(pool.size, said.take(pool.size).toSet().size)
        assertTrue("$said", said.windowed(pool.size / 2 + 1).all { it.toSet().size == it.size })
        val rounds = said.chunked(pool.size)
        assertNotEquals("a fixed round", 1, rounds.drop(1).toSet().size)
    }

    @Test
    fun theNewLines_keepHisTone() {
        val routines = MaruRoutine.Kind.entries.flatMap { kind ->
            MaruRoutine.PartOfDay.entries.flatMap { MaruDialogue.routine(MaruRoutine(kind, it)) }
        }.distinct()
        val shared = MaruDialogue.shared(
            MaruFamiliarity("c", faithfulItem = MaruFaithfulItem(1, "Whirlwind Axe of the Northern Gale"), levelWhenMet = 12)
        )
        val lines = MaruDialogue.notYet + MaruDialogue.dozedOff + MaruDialogue.noddingOff + MaruDialogue.petted +
            MaruDialogue.lateNight + MaruDialogue.saidHisPiece + MaruDialogue.expected + routines + shared
        assertEquals("ids must be unique", lines.size, lines.map { it.id }.toSet().size)
        val banned = listOf("autis", "spectrum", "amazing", "proud of you", "streak", "days in a row", "missed you", "where were you", "!")
        lines.forEach { line ->
            assertTrue(line.text, banned.none { it in line.text.lowercase() })
            assertTrue("too long: ${line.text}", line.text.length <= 90)
        }
        assertTrue((MaruDialogue.restingTray + MaruDialogue.awakeTray).none { tray ->
            MaruDialogue.quietPhrases(MaruEase.OLD_HANDS).any { it.text == tray }
        })
    }
}
