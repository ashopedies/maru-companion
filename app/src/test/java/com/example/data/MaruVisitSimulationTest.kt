package com.example.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Plays whole weeks of Campfire visits through the real store, tenure tracker, Sketchbook, companion
 * engine and [MaruVisitDirector], restarting the app in between, and checks what Maru says.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaruVisitSimulationTest {

    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs
    private val startMs = 1_796_560_000_000L
    private lateinit var fire: Fireside

    @Before
    fun setUp() {
        prefs().edit().clear().commit()
        fire = Fireside()
    }

    private fun prefs() = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("maru_simulation", Context.MODE_PRIVATE)

    private fun hero(level: Int, vararg items: EquippedSlotItem, id: String = "toren", name: String = "Toren") = ForeverCharacter(
        id = id, name = name, region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN, spec = "Enhancement", level = level, averageItemLevel = level,
        equippedItems = items.toList(), sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun item(slot: GearSlot, id: Int, name: String) =
        EquippedSlotItem(slot, id, name, 40, ItemRarity.RARE, stats = CharacterStats(stamina = 5.0))

    private fun boots(id: Int) = item(GearSlot.FEET, id, "Boots of Road $id")
    private val ravager = item(GearSlot.MAIN_HAND, 7717, "Ravager")
    private val chest = item(GearSlot.CHEST, 9001, "Plain Mail")

    /** A phone with Maru on it. */
    private inner class Fireside {
        var store = SharedPreferencesPersonalStore(prefs())
        var nowMs = startMs
        private val gear = mutableMapOf<String, CampfireMemory>()
        lateinit var active: ForeverCharacter
        val key get() = CampfireMemory.key(active)
        val state get() = store.state.value
        val history get() = state.maruGreetingHistory
        var guildmate: GuildLevelUpEvent? = null
        var syncToken: String? = null

        fun import(hero: ForeverCharacter) {
            active = hero
            val before = gear[key]
            val memory = CampfireMemory(hero, before?.latest, nowMs)
            gear[key] = memory
            if (before == null) {
                store.saveCharacterHearthBaseline(CharacterHearthBaseline(key, hero.id, nowMs, hero.level, hero.level))
            }
            store.saveEquipmentTenureRecords(
                EquipmentTenureTracker.observeSnapshot(
                    existing = state.equipmentTenure, hero = hero, previousHero = before?.latest,
                    observedAtEpochMs = nowMs, isInitialBaseline = before == null,
                    previousObservedAtEpochMs = before?.observed ?: 0L
                ).updatedRecords
            )
            val (pages, keepsakes) = HearthCompanion.recordMemoryFromGearDelta(
                memory, SimConfig(), CharacterPlayIntent.AUTO, null, emptyMap()
            )
            store.recordSketchbookMemories(pages)
            store.recordHearthKeepsakes(keepsakes)
        }

        fun learn(profession: String, skill: Int) {
            val outcome = HearthCompanion.observeProfessions(
                active, listOf(CharacterProfessionEntry(profession, skill)),
                state.characterHearthBaselines[key], state.hearthKeepsakes, nowMs
            )
            store.saveCharacterHearthBaseline(outcome.updatedBaseline)
            store.recordSketchbookMemories(outcome.newMemories)
            store.recordHearthKeepsakes(outcome.newKeepsakes)
        }

        /** Closes the app, waits, and opens it again in a new process. */
        fun comeBackAfter(ms: Long) {
            store.pauseMaruVisit(nowMs)
            nowMs += ms
            store = SharedPreferencesPersonalStore(prefs())
            store.resumeMaruVisit(nowMs)
        }

        fun familiarity(hero: ForeverCharacter = active) = MaruFamiliarity.of(
            hero, state.characterHearthBaselines[CampfireMemory.key(hero)], state.sketchbookMemories,
            state.hearthKeepsakes.values.toList(), state.equipmentTenure.values, history, nowMs
        )

        fun look(): MaruMoment {
            store.resumeMaruVisit(nowMs)
            val visit = history.visit!!
            val memory = gear.getValue(key)
            val baseline = state.characterHearthBaselines[key]
            val keepsakes = state.hearthKeepsakes.values.toList()
            val evaluations = memory.evaluateMentionWorthyChanges(SimConfig())
            val (arrivals, _) = MaruVisitDirector.collectArrivals(state.acknowledgedArrivalKeys) { acked ->
                HearthCompanion.evaluateArrival(
                    activeHero = active, gearMemory = memory, summary = null, baseline = baseline,
                    perItemEvaluations = evaluations, levelGain = memory.levelGain,
                    recentMemories = state.sketchbookMemories, keepsakes = keepsakes,
                    acknowledgedArrivalKeys = acked, marketItems = emptyMap(),
                    lastAppOpenEpochMs = visit.previousEndedAtEpochMs, nowMs = nowMs
                )
            }
            val notes = LivingCompanionEngine.evaluate(
                LivingCompanionInput(
                    activeHero = active, baseline = baseline, gearMemory = memory, levelGain = memory.levelGain,
                    sketchbookMemories = state.sketchbookMemories, hearthKeepsakes = keepsakes,
                    equipmentTenure = state.equipmentTenure, acknowledgedArrivalKeys = state.acknowledgedArrivalKeys,
                    greetingHistory = history, nowMs = nowMs, visitSeed = "$key|${visit.startedAtEpochMs}"
                )
            )
            val familiarity = familiarity()
            return MaruVisitDirector.decide(
                MaruVisitInput(
                    characterKey = key, arrivals = arrivals, guildmate = guildmate, observations = notes.allObservations,
                    acknowledgedKeys = state.acknowledgedArrivalKeys, familiarity = familiarity, visit = visit,
                    tenure = state.equipmentTenure.values, quietSyncToken = syncToken,
                    quiet = MaruGreetingContext(
                        activeHero = active, hasExistingBaseline = true, memory = history,
                        armoryOutcome = if (syncToken != null) SyncSourceOutcome.SUCCEEDED_UNCHANGED else SyncSourceOutcome.NOT_ATTEMPTED,
                        visitSeed = "$key|visit|${visit.startedAtEpochMs}", sketchbookMemories = state.sketchbookMemories,
                        hearthKeepsakes = keepsakes, baseline = baseline, nowMs = nowMs,
                        previousVisitEpochMs = visit.previousEndedAtEpochMs, ease = familiarity.ease
                    )
                )
            )
        }

        /** Looks at the Campfire long enough to read it. */
        fun read(): MaruMoment = look().also { seen -> seen.record?.let(store::recordMaruPresentation) }

        fun gotIt(moment: MaruMoment) =
            store.acknowledgeHearthArrival(moment.arrival?.arrivalKey ?: moment.observation!!.observationKey)
    }

    private val MaruMoment.words: String?
        get() = arrival?.headline ?: guildmateLine ?: observation?.headline ?: greeting?.text

    @Test
    fun sixWeeksWithoutProgress_staysVariedAndQuiet_andInventsNothing() {
        fire.import(hero(35, ravager, chest, boots(1)))
        val pagesBefore = fire.state.sketchbookMemories
        val said = mutableListOf<MaruMoment>()
        repeat(30) {
            fire.comeBackAfter(33L * hourMs)
            said += fire.read()
        }

        val spoken = said.mapNotNull { it.words }
        assertTrue("silence should win sometimes", said.count { it.isSilent } in 3..12)
        assertTrue("no two silent visits in a row", said.zipWithNext().none { (a, b) -> a.isSilent && b.isSilent })
        assertTrue("no line twice in a row", spoken.zipWithNext().none { (a, b) -> a == b })
        assertTrue("only ${spoken.toSet().size} different lines in ${spoken.size}", spoken.toSet().size >= spoken.size * 3 / 4)
        assertTrue("nothing happened, so nothing is news", said.none { it.arrival != null || it.isCelebration })
        assertTrue("no memory may be cited that doesn't exist", said.none { it.record?.linkedMemoryId != null })
        assertEquals("talking must never become evidence", pagesBefore, fire.state.sketchbookMemories)
        assertTrue(fire.state.hearthKeepsakes.isEmpty())
        assertEquals(MaruEase.NEW_HERE, fire.familiarity().ease)
    }

    @Test
    fun weeksOfProgress_tellEachEventOnce_andGrowFamiliar() {
        fire.import(hero(36, ravager, chest, boots(1)))
        val events = mutableListOf<String>()
        val transcript = mutableListOf<String>()
        val levels = listOf(37, 38, 40, 40, 42, 45, 45, 48, 51, 51, 55, 58, 60, 60, 60, 60, 60, 60)
        levels.forEachIndexed { week, level ->
            fire.comeBackAfter(2L * dayMs)
            val worn = listOf(ravager, chest, boots(1 + week / 4))
            if (level != fire.active.level || worn != fire.active.equippedItems) fire.import(hero(level, *worn.toTypedArray()))
            val moment = fire.read()
            transcript += "$level: ${moment.words}"
            moment.record?.takeIf { it.kind.rank <= MaruPresentationKind.NOTICE.rank }?.let { events += it.eventKey!! }
            if (moment.arrival != null || moment.observation != null) {
                fire.gotIt(moment)
                assertTrue("Got it must not start the next thing: $transcript", fire.look().isSilent)
            }
        }
        assertEquals("told twice: $transcript", events.toSet().size, events.size)
        assertTrue(transcript.toString(), transcript.any { it == "40: Forty. You'll be wanting something faster than feet." })
        assertTrue(transcript.toString(), transcript.any { it == "60: Well. Look at you." })
        assertTrue(fire.familiarity().ease > MaruEase.NEW_HERE)
    }

    @Test
    fun oneSitting_isOneLine_throughRestartsTabsAndRotation() {
        fire.import(hero(35, chest))
        fire.comeBackAfter(dayMs)
        val first = fire.read()
        val recorded = fire.history.presentations
        repeat(5) {
            fire.comeBackAfter(4L * 60_000L)
            assertEquals(first.words, fire.read().words)
        }
        assertEquals("same visit, same record", recorded, fire.history.presentations)
        assertEquals(1, fire.history.presentations.map { it.visitId }.toSet().size)

        fire.comeBackAfter(MaruVisitState.NEW_VISIT_GAP_MS)
        assertNotEquals(first.record?.visitId, fire.read().record?.visitId)
    }

    @Test
    fun levelSixty_waitsUntilAnswered_thenNeverComesBackInOtherWords() {
        fire.import(hero(59, chest))
        fire.comeBackAfter(dayMs)
        fire.import(hero(60, chest))
        fire.guildmate = GuildLevelUpEvent("eu|g", "Elorah Dahna", "elorah", 20, 21, fire.nowMs)
        repeat(3) {
            val moment = fire.read()
            assertEquals("Well. Look at you.", moment.words)
            assertTrue(moment.isCelebration && moment.hasTheFloor)
            assertEquals(HearthKeepsakeKind.LEVEL_60_CREST, moment.arrival?.keepsakeEarned?.kind)
            fire.comeBackAfter(dayMs)
        }
        fire.guildmate = null
        fire.gotIt(fire.read())
        assertTrue(fire.look().isSilent)
        val levelKey = MaruEventKeys.level(fire.key, 60)
        repeat(6) {
            fire.comeBackAfter(dayMs)
            val moment = fire.read()
            assertNotEquals(levelKey, moment.record?.eventKey)
            assertFalse(moment.record?.relatedEventKeys.orEmpty().contains(levelKey))
        }
    }

    @Test
    fun aMilestoneMissedBehindALaterImport_isStillCelebrated() {
        fire.import(hero(39, chest))
        fire.comeBackAfter(dayMs)
        fire.import(hero(40, chest))
        fire.nowMs += hourMs
        fire.import(hero(41, chest))
        val moment = fire.read()
        assertTrue(moment.isCelebration)
        assertEquals(MaruEventKeys.level(fire.key, 40), moment.record?.eventKey)
    }

    @Test
    fun ordinaryNews_expiresAfterTwoVisits_evenUnanswered() {
        fire.import(hero(35, chest))
        fire.comeBackAfter(dayMs)
        fire.import(hero(36, chest))
        val key = MaruEventKeys.level(fire.key, 36)
        val shown = (1..6).map { fire.read().record?.eventKey.also { fire.comeBackAfter(dayMs) } }
        assertEquals(listOf(key, key), shown.take(2))
        assertFalse(key in shown.drop(2))
    }

    @Test
    fun bootsJoke_needsARealPattern_andMovesOn() {
        fire.import(hero(35, chest, boots(1)))
        val lines = (2..6).map { id ->
            fire.comeBackAfter(3L * dayMs)
            fire.import(hero(35, chest, boots(id)))
            fire.read().also(fire::gotIt)
        }
        assertEquals("That one's new.", lines[0].words)
        assertTrue(lines.take(2).none { it.record!!.variantId.startsWith("habit.") })
        assertEquals("We just did this.", lines[2].words)
        assertEquals("Boots. Again.", lines[3].words)
        assertEquals("That's 5 boot changes in my recent pages. I counted.", lines[4].words)

        val other = hero(35, chest, id = "mira", name = "Mira")
        assertTrue("the joke belongs to one character", fire.familiarity(other).habits.isEmpty())
        fire.nowMs += MaruFamiliarity.HABIT_WINDOW_MS + dayMs
        assertNull("old habits are forgotten", fire.familiarity().habitFor(GearSlot.FEET))
    }

    @Test
    fun aQuietHabit_isRemarkedOnOnce_notAgainWithABiggerNumber() {
        fire.import(hero(35, chest, boots(1)))
        (2..4).forEach { id ->
            fire.comeBackAfter(3L * dayMs)
            fire.import(hero(35, chest, boots(id)))
            fire.gotIt(fire.read())
        }
        val remarks = (1..24).mapNotNull {
            fire.comeBackAfter(2L * dayMs)
            fire.read().words?.takeIf { it.startsWith("Same boots for") }
        }
        assertEquals(remarks.toString(), 1, remarks.size)
    }

    @Test
    fun slowBootReplacements_areNotCalledRecent() {
        fire.import(hero(35, chest, boots(1)))
        val last = (2..4).map { id ->
            fire.comeBackAfter(15L * dayMs)
            fire.import(hero(35, chest, boots(id)))
            fire.read().also(fire::gotIt)
        }.last()
        assertEquals("Boots. Again.", last.words)
    }

    @Test
    fun farewellToALongServingWeapon_isToldOnceAsAFarewell() {
        fire.import(hero(35, chest, ravager))
        listOf(38, 41, 44).forEach { level ->
            fire.comeBackAfter(5L * dayMs)
            fire.import(hero(level, chest, ravager))
            fire.gotIt(fire.read())
        }
        fire.comeBackAfter(5L * dayMs)
        fire.import(hero(44, chest, item(GearSlot.MAIN_HAND, 1, "Stoneslayer")))
        val moment = fire.read()
        assertEquals(MaruPresentationKind.FAREWELL, moment.kind)
        assertEquals("What was wrong with the old one?", moment.words)
        fire.gotIt(moment)
        repeat(3) {
            fire.comeBackAfter(dayMs)
            assertNotEquals("the same goodbye must not return as an observation", MaruPresentationKind.FAREWELL, fire.read().kind)
        }
    }

    @Test
    fun mastery_isAMajorMoment_andBaselineSkillIsNot() {
        fire.import(hero(50, chest))
        fire.learn("Alchemy", 290)
        fire.comeBackAfter(dayMs)
        fire.learn("Alchemy", 300)
        val moment = fire.read()
        assertEquals("Right. I suppose you're the expert now.", moment.words)
        assertTrue(moment.isCelebration)
        fire.gotIt(moment)
        assertTrue(fire.look().isSilent)

        fire.import(hero(50, chest, id = "mira", name = "Mira"))
        fire.learn("Herbalism", 300)
        fire.comeBackAfter(dayMs)
        assertFalse("already a master when they met", fire.read().isCelebration)
    }

    @Test
    fun longAbsence_isNoticedOnce_withoutCountingDays() {
        fire.import(hero(35, chest))
        fire.read()
        fire.comeBackAfter(12L * dayMs)
        val moment = fire.read()
        assertEquals("Oh. You're back.", moment.words)
        assertTrue(moment.arrival!!.detail in MaruDialogue.returningGesture.map { it.text })
        fire.gotIt(moment)
        assertTrue(fire.look().isSilent)
        fire.comeBackAfter(hourMs)
        assertNotEquals(MaruPresentationKind.RETURN, fire.read().kind)
    }

    @Test
    fun switchingCharacters_doesNotStartASecondConversation_exceptForACelebration() {
        fire.import(hero(35, chest))
        fire.import(hero(20, chest, id = "mira", name = "Mira"))
        fire.comeBackAfter(dayMs)
        assertNotNull(fire.read().record)
        fire.active = hero(35, chest)
        assertTrue(fire.look().isSilent)

        fire.nowMs += 60_000L
        fire.import(hero(40, chest))
        assertTrue(fire.read().isCelebration)
    }

    @Test
    fun switchingCharacters_showsConfirmedProgressInsteadOfSmallTalk_butNotAfterOtherNews() {
        fire.import(hero(35, chest))
        fire.import(hero(20, chest, id = "mira", name = "Mira"))
        fire.comeBackAfter(dayMs)
        fire.import(hero(36, chest))
        fire.import(hero(21, chest, id = "mira", name = "Mira"))
        fire.import(hero(25, chest, id = "anna", name = "Anna"))
        fire.nowMs += 60_000L
        assertTrue(fire.read().kind.isQuiet)

        fire.nowMs += 60_000L
        fire.active = hero(36, chest)
        assertEquals(MaruEventKeys.level(fire.key, 36), fire.read().record?.eventKey)
        fire.active = hero(21, chest, id = "mira", name = "Mira")
        assertTrue("one piece of news is enough for a visit", fire.look().isSilent)
    }

    @Test
    fun deliberateSync_mayAnswerOnce_andFreshNewsMayFollow() {
        fire.import(hero(35, chest))
        fire.comeBackAfter(dayMs)
        fire.read()
        fire.nowMs += 60_000L
        fire.syncToken = "one"
        val reply = fire.read()
        assertEquals(MaruPresentationKind.SYNC_REPLY, reply.kind)
        fire.syncToken = "two"
        assertEquals(reply.words, fire.read().words)

        fire.nowMs += 60_000L
        fire.syncToken = null
        fire.import(hero(36, chest))
        assertEquals("the player just asked, so this is not succession", MaruEventKeys.level(fire.key, 36), fire.read().record?.eventKey)
    }

    @Test
    fun history_survivesTransfer_remapsWithItsCharacter_andStaysBounded() {
        fire.import(hero(39, chest))
        fire.comeBackAfter(dayMs)
        fire.import(hero(40, chest))
        fire.gotIt(fire.read())
        val sent = decodeMaruGreetingMemoryJson(encodeMaruGreetingMemoryJson(fire.history))
        assertEquals(fire.history.presentations, sent.presentations)

        val here = MaruGreetingMemory(visit = MaruVisitState(5L, 6L))
        val merged = mergeMaruGreetingMemory(here, sent)
        assertTrue(merged.presentations.any { it.isAcknowledged })
        assertEquals("a transfer must not move this phone into another visit", here.visit, merged.visit)
        assertEquals("merging twice changes nothing", merged.presentations, mergeMaruGreetingMemory(merged, sent).presentations)

        val moved = MaruPresentations.remap(sent.presentations) { it.replace("toren|", "toren2|") }
        val level = moved.first { it.isAcknowledged }
        assertTrue(level.characterKey.startsWith("toren2|") && "toren2|" in level.eventKey!!)

        var crowded = MaruGreetingMemory()
        repeat(500) { i ->
            crowded = crowded.recordPresentation(
                MaruPresentationRecord("c", MaruPresentationKind.TAP_REPLY, "line$i", 1L + i, 1L, text = "x".repeat(999))
            ).recordPresentation(MaruPresentationRecord("c", MaruPresentationKind.PROGRESS, "v", 1L + i, 1L, eventKey = "e$i"))
        }
        assertEquals(MaruPresentations.MAX_EVENTS + MaruPresentations.MAX_LINES, crowded.presentations.size)
        assertTrue(crowded.presentations.all { it.text.orEmpty().length <= MaruPresentations.MAX_TEXT_CHARS })
    }

    @Test
    fun acknowledgements_fromBeforeThisHistory_stillCount_andKeepTheirOrder() {
        fire.import(hero(39, chest))
        fire.comeBackAfter(dayMs)
        fire.import(hero(40, chest))
        fire.store.acknowledgeHearthArrival("companion|level|${fire.key}|39->40")
        assertNotEquals("same event under its other old name", MaruEventKeys.level(fire.key, 40), fire.read().record?.eventKey)

        listOf("zebra", "apple", "mango").forEach(fire.store::acknowledgeHearthArrival)
        val restored = SharedPreferencesPersonalStore(prefs()).state.value.acknowledgedArrivalKeys.toList()
        assertEquals(listOf("zebra", "apple", "mango"), restored.takeLast(3))
    }

    private fun MaruMoment.isAboutTheHour() = record?.variantId?.startsWith("routine.") == true

    @Test
    fun aUsualHour_isNoticedNowAndThen_inDifferentWords() {
        fire.import(hero(35, chest))
        val remarks = (1..50).mapNotNull { day ->
            fire.comeBackAfter(dayMs)
            fire.read().takeIf { it.isAboutTheHour() }?.let { day to it.words!! }
        }
        assertTrue("not before there is a routine: $remarks", remarks.first().first > 7)
        assertTrue(remarks.toString(), remarks.size in 2..4)
        assertTrue(remarks.toString(), remarks.zipWithNext().all { (a, b) -> b.first - a.first >= 12 && a.second != b.second })
        assertEquals(50, fire.history.recentVisits.size)
    }

    @Test
    fun aUsualHour_isNotHeldAgainstAnyone() {
        fire.import(hero(35, chest))
        repeat(6) {
            fire.comeBackAfter(dayMs)
            fire.read()
        }
        fire.comeBackAfter(5L * dayMs)
        assertFalse("being back comes first", fire.read().isAboutTheHour())
    }

    @Test
    fun steppingOutForAnHour_needsNoSecondHello_fromAFriend() {
        fire.import(hero(20, chest))
        fire.comeBackAfter(dayMs)
        fire.read()
        fire.comeBackAfter(hourMs)
        assertFalse("he is polite to strangers", fire.read().isSilent)

        listOf(28, 36, 44, 52).forEach { level ->
            fire.comeBackAfter(2L * dayMs)
            fire.import(hero(level, chest))
            fire.gotIt(fire.read())
        }
        assertTrue(fire.familiarity().ease > MaruEase.NEW_HERE)
        fire.comeBackAfter(dayMs)
        fire.read()
        fire.comeBackAfter(hourMs)
        val hello = fire.read()
        fire.comeBackAfter(hourMs)
        val again = fire.read()
        assertTrue("one of two quick returns, not both", hello.isSilent != again.isSilent)

        fire.comeBackAfter(hourMs)
        fire.import(hero(53, chest))
        assertEquals("news is still news", MaruEventKeys.level(fire.key, 53), fire.read().record?.eventKey)
    }

    @Test
    fun visits_areRememberedOnce_acrossRestartsTransfersAndOldSaves() {
        fire.import(hero(35, chest))
        repeat(3) {
            fire.comeBackAfter(dayMs)
            fire.read()
            fire.comeBackAfter(4L * 60_000L)
        }
        val visits = fire.history.recentVisits
        assertEquals(3, visits.size)
        val json = encodeMaruGreetingMemoryJson(fire.history)
        val sent = decodeMaruGreetingMemoryJson(json)
        assertEquals(visits, sent.recentVisits)
        assertEquals(visits, mergeMaruGreetingMemory(fire.history, sent).recentVisits)
        json.remove("recentVisits")
        val old = decodeMaruGreetingMemoryJson(json).recentVisits
        assertTrue("an old save knows when he spoke", old.isNotEmpty() && visits.containsAll(old))

        var years = MaruGreetingMemory()
        repeat(500) { years = years.resumed(startMs + it * dayMs, null) }
        assertEquals(MaruGreetingMemory.MAX_RECENT_VISITS, years.recentVisits.size)
    }

    @Test
    fun whatTheyShare_comesFromTheRecords() {
        fire.import(hero(30, ravager, chest))
        assertNull(fire.familiarity().faithfulItem)
        assertNull(fire.familiarity().levelWhenMet)
        listOf(34, 38, 42).forEach { level ->
            fire.comeBackAfter(5L * dayMs)
            fire.import(hero(level, ravager, item(GearSlot.CHEST, 9000 + level, "Mail $level")))
        }
        assertEquals(MaruFaithfulItem(7717, "Ravager"), fire.familiarity().faithfulItem)
        assertEquals(30, fire.familiarity().levelWhenMet)
        fire.comeBackAfter(dayMs)
        fire.import(hero(42, item(GearSlot.MAIN_HAND, 1, "Stoneslayer"), chest))
        assertNotEquals("no longer worn, no longer mentioned", 7717, fire.familiarity().faithfulItem?.itemId)
    }

    @Test
    fun taps_areAnsweredDifferently_andNeverRunOut() {
        fire.import(hero(35, chest))
        val moment = fire.read()
        fun tap(n: Int, isAsleep: Boolean = true) =
            MaruTapReplies.reply(n, isAsleep, moment, fire.familiarity(), 35, fire.history, 1L).also { reply ->
                fire.nowMs += 1L
                reply.line?.let { fire.store.recordMaruPresentation(MaruTapReplies.record(it, fire.key, 1L, fire.nowMs)) }
            }
        assertEquals("I was sleeping.", tap(1).line?.text)
        assertEquals("Yes. Still here.", tap(2).line?.text)
        assertEquals(MaruTapReaction.IGNORE, tap(3).reaction)
        assertEquals(MaruTapReaction.SLEEPY, tap(4).reaction)
        assertEquals(MaruTapReaction.SETTLE, tap(5).reaction)
        assertNull(tap(6).line)
        val wakings = listOf("I was sleeping.") + (2..MaruDialogue.woken.size).map { tap(1).line!!.text }
        assertEquals("every waking line gets its turn", MaruDialogue.woken.size, wakings.toSet().size)
        assertEquals("taps never use up the visit", moment.words, fire.look().words)
    }

    @Test
    fun dialogue_neverLabelsScoldsOrGushes() {
        val everything = buildList {
            addAll(MaruDialogue.woken + MaruDialogue.wakingUp + MaruDialogue.attending + MaruDialogue.again + MaruDialogue.ignoring)
            addAll(MaruDialogue.conceding + MaruDialogue.settling + MaruDialogue.oldHandsAttending + MaruDialogue.returning)
            addAll(MaruDialogue.levelSixty() + MaruDialogue.levelMilestone(40) + MaruDialogue.levelMilestone(20))
            addAll(MaruDialogue.celebration(60, null, 12) + MaruDialogue.celebration(null, "Alchemy", null))
            addAll(MaruDialogue.gearChange(GearSlot.FEET) + MaruDialogue.gearFarewell("Ravager") + MaruDialogue.level(35, 36))
            addAll(MaruDialogue.quietPhrases(MaruEase.OLD_HANDS).map { MaruLine(it.id, it.text) })
        }
        assertEquals("ids must be unique", everything.size, everything.map { it.id }.toSet().size)
        val banned = listOf("autis", "spectrum", "amazing", "awesome", "proud of you", "keep it up", "great job", "streak", "days in a row", "!")
        everything.forEach { line ->
            assertTrue(line.text, banned.none { it in line.text.lowercase() })
            assertTrue("too long: ${line.text}", line.text.length <= 90)
        }
    }
}
