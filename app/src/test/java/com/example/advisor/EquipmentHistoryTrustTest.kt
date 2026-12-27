package com.example.advisor

import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionEvidenceKind
import com.example.data.CompanionObservationKind
import com.example.data.EquipmentTenureRecord
import com.example.data.EquipmentTenureTracker
import com.example.data.EquipmentTenureUpdateResult
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.HearthCompanion
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.MaruGreetingContext
import com.example.data.MaruRemembersEngine
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.decodeEquipmentTenureMapJson
import com.example.data.encodeEquipmentTenureMapJson
import com.example.data.evidenceKind
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Equipment history must say what the snapshots show, and nothing more. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EquipmentHistoryTrustTest {

    private val hour = 3_600_000L
    private val day = 24L * hour
    private val now = 1_796_560_000_000L

    private fun item(slot: GearSlot, id: Int, name: String) = EquippedSlotItem(slot, id, name, 38, ItemRarity.RARE)

    private val armor = listOf(
        item(GearSlot.HEAD, 9001, "Test Helm"),
        item(GearSlot.CHEST, 9002, "Test Tunic"),
        item(GearSlot.WAIST, 9003, "Test Belt"),
        item(GearSlot.LEGS, 9004, "Test Leggings"),
        item(GearSlot.WRIST, 9005, "Test Bracers"),
        item(GearSlot.BACK, 9006, "Test Cloak")
    )
    private val ravager = item(GearSlot.MAIN_HAND, 7717, "Ravager")
    private val stoneslayer = item(GearSlot.MAIN_HAND, 10837, "Stoneslayer")
    private val fishingPole = item(GearSlot.MAIN_HAND, 6256, "Fishing Pole")
    private val carrot = item(GearSlot.TRINKET1, 11122, "Carrot on a Stick")

    private fun hero(level: Int, vararg extra: EquippedSlotItem) = ForeverCharacter(
        id = "hero_toren",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = armor + extra
    )

    private val key = CampfireMemory.key(hero(40))

    private fun observe(
        existing: Map<String, EquipmentTenureRecord>,
        hero: ForeverCharacter,
        previous: ForeverCharacter?,
        at: Long,
        previousAt: Long = 0L,
        memories: List<SketchbookMemoryRecord> = emptyList(),
        sourceUpdatedAt: Long? = null
    ): EquipmentTenureUpdateResult = EquipmentTenureTracker.observeSnapshot(
        existing = existing,
        hero = hero,
        previousHero = previous,
        observedAtEpochMs = at,
        isInitialBaseline = previous == null,
        previousObservedAtEpochMs = previousAt,
        sketchbookMemories = memories,
        sourceUpdatedAtEpochMs = sourceUpdatedAt
    )

    private fun Map<String, EquipmentTenureRecord>.of(itemId: Int) = values.single { it.itemId == itemId }

    /** [extra] seen at level 44 twenty days ago and again at level 50 five days ago. */
    private fun longServing(vararg extra: EquippedSlotItem): Map<String, EquipmentTenureRecord> {
        val first = observe(emptyMap(), hero(44, *extra), null, now - 20 * day)
        return observe(first.updatedRecords, hero(50, *extra), hero(44, *extra), now - 5 * day, now - 20 * day).updatedRecords
    }

    private fun page(
        incoming: EquippedSlotItem?,
        outgoing: EquippedSlotItem?,
        at: Long,
        points: Double? = null,
        id: String = "page_${incoming?.itemId}_${outgoing?.itemId}_$at"
    ) = SketchbookMemoryRecord(
        id = id,
        characterId = "hero_toren",
        characterKey = key,
        characterName = "Toren",
        wowClass = WowClass.SHAMAN,
        observedAtEpochMs = at,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "Toren changed gear",
        caption = "caption",
        incomingItem = incoming,
        outgoingItem = outgoing,
        scoreDeltaPoints = points
    )

    private fun levelPage(from: Int?, to: Int, at: Long) = SketchbookMemoryRecord(
        id = "level_$to",
        characterId = "hero_toren",
        characterKey = key,
        characterName = "Toren",
        wowClass = WowClass.SHAMAN,
        observedAtEpochMs = at,
        kind = SketchbookMemoryKind.LEVEL_UP,
        headline = "Toren reached level $to",
        caption = "caption",
        oldLevel = from,
        newLevel = to
    )

    // --- Temporary utility gear ---------------------------------------------------------------------

    @Test
    fun fishingPoleAndCarrot_neverRetireOrdinaryGearOrTriggerAFarewell() {
        val mark = item(GearSlot.TRINKET1, 17774, "Mark of the Chosen")
        val fishing = hero(50, fishingPole, carrot)
        val result = observe(longServing(ravager, mark), fishing, hero(50, ravager, mark), now - day, now - 5 * day)

        assertTrue(result.newlyRetiredLongServing.isEmpty())
        assertTrue(result.unpairedArrivals.isEmpty())
        assertFalse(result.updatedRecords.of(7717).isRetired)
        assertFalse(result.updatedRecords.of(17774).isRetired)
        assertTrue("Utility gear gets no history", result.updatedRecords.values.none { it.itemId == 6256 || it.itemId == 11122 })
        assertTrue(CampfireMemory(fishing, hero(50, ravager, mark), now).mentionWorthyGearChanges().isEmpty())

        val snapshot = LivingCompanionEngine.evaluate(
            LivingCompanionInput(activeHero = fishing, equipmentTenure = result.updatedRecords, nowMs = now)
        )
        assertTrue(snapshot.allObservations.none { it.kind == CompanionObservationKind.LONG_SERVING_RETIRED })

        val back = observe(result.updatedRecords, hero(50, ravager, mark), fishing, now, now - day)
        assertEquals("Fishing isn't a replacement to return from", 0, back.updatedRecords.of(7717).returnCount)
        assertEquals(now - 20 * day, back.updatedRecords.of(7717).firstObservedEpochMs)
    }

    @Test
    fun everyKnownFishingPoleIsRecognisedById() {
        listOf(6256, 6365, 6366, 6367, 12225, 19022, 19970).forEach { poleId ->
            val pole = item(GearSlot.MAIN_HAND, poleId, "Angelrute")
            val result = observe(longServing(ravager), hero(50, pole), hero(50, ravager), now, now - 5 * day)
            assertFalse("pole $poleId", result.updatedRecords.of(7717).isRetired)
        }
    }

    @Test
    fun recordsRetiredByAFishingPoleInAnEarlierVersion_areRepaired() {
        val old = longServing(ravager).mapValues { (_, rec) ->
            if (rec.itemId != 7717) rec else rec.copy(
                confirmedReplacedAtEpochMs = now - 4 * day,
                replacedAtLevel = 50,
                replacedByItemId = 6256,
                replacedByItemName = "Fishing Pole"
            )
        }
        val result = observe(old, hero(50, fishingPole), hero(50, fishingPole), now, now - day)
        assertFalse(result.updatedRecords.of(7717).isRetired)
    }

    // --- Moving between slots -----------------------------------------------------------------------

    @Test
    fun weaponMovedToOffHand_keepsOneHistoryAndIsNotRetired() {
        val offHandRavager = ravager.copy(slot = GearSlot.OFF_HAND)
        val now2 = hero(50, stoneslayer, offHandRavager)
        val result = observe(longServing(ravager), now2, hero(50, ravager), now, now - 5 * day)

        assertTrue(result.newlyRetiredLongServing.isEmpty())
        val record = result.updatedRecords.of(7717)
        assertFalse(record.isRetired)
        assertEquals(GearSlot.OFF_HAND, record.lastSlot)
        assertEquals(44, record.firstObservedLevel)
        assertEquals(now - 20 * day, record.firstObservedEpochMs)
    }

    @Test
    fun swappingMainHandAndOffHand_isNotANewItem() {
        val axe = item(GearSlot.OFF_HAND, 5555, "Off-hand Axe")
        val before = hero(50, ravager, axe)
        val after = hero(50, axe.copy(slot = GearSlot.MAIN_HAND), ravager.copy(slot = GearSlot.OFF_HAND))
        assertTrue(CampfireMemory(after, before, now).resolvedChanges().isEmpty())
        // A second copy of the same weapon is a real arrival.
        val twin = hero(50, ravager, ravager.copy(slot = GearSlot.OFF_HAND))
        assertEquals(listOf(7717), CampfireMemory(twin, before, now).resolvedChanges().map { it.incoming.itemId })
    }

    @Test
    fun mainHandAndOffHandRecordsFromAnEarlierVersion_areJoined() {
        val main = longServing(ravager).of(7717).copy(key = "$key|MAIN_HAND|7717", slotGroup = "MAIN_HAND")
        val off = main.copy(
            key = "$key|OFF_HAND|7717", slotGroup = "OFF_HAND", lastSlot = GearSlot.OFF_HAND,
            firstObservedEpochMs = now - 2 * day, lastObservedEpochMs = now - 2 * day, firstObservedLevel = 50
        )
        val retiredMain = main.copy(confirmedReplacedAtEpochMs = now - 2 * day, replacedByItemId = 10837)
        val old = mapOf(retiredMain.key to retiredMain, off.key to off)
        val both = hero(50, stoneslayer, ravager.copy(slot = GearSlot.OFF_HAND))

        val record = observe(old, both, both, now, now - 2 * day).updatedRecords.of(7717)
        assertFalse(record.isRetired)
        assertEquals(44, record.firstObservedLevel)
        assertEquals(now - 20 * day, record.firstObservedEpochMs)
    }

    @Test
    fun ringsAndTrinkets_canSwapSlots_andASlidingRingStillShowsTheRealReplacement() {
        val a = item(GearSlot.FINGER1, 101, "Ring A")
        val b = item(GearSlot.FINGER2, 102, "Ring B")
        val start = longServing(a, b)
        val swapped = hero(50, b.copy(slot = GearSlot.FINGER1), a.copy(slot = GearSlot.FINGER2))
        assertTrue(observe(start, swapped, hero(50, a, b), now, now - 5 * day).updatedRecords.values.none { it.isRetired })

        val slid = hero(50, b.copy(slot = GearSlot.FINGER1), item(GearSlot.FINGER2, 103, "Ring C"))
        val result = observe(start, slid, hero(50, a, b), now, now - 5 * day)
        assertEquals(listOf(101), result.updatedRecords.values.filter { it.isRetired }.map { it.itemId })
        assertEquals(103, result.updatedRecords.of(101).replacedByItemId)
    }

    // --- Empty slots --------------------------------------------------------------------------------

    @Test
    fun removingAnItem_withoutAReplacement_isNotARetirement() {
        val result = observe(longServing(ravager), hero(50), hero(50, ravager), now, now - 5 * day)
        assertFalse(result.updatedRecords.of(7717).isRetired)
    }

    @Test
    fun itemEnteringAnEmptySlot_isTrackedAndGetsAFirstNotedPage() {
        val gloves = item(GearSlot.HANDS, 601, "First Gloves")
        val before = hero(50, ravager)
        val after = hero(50, ravager, gloves)
        val result = observe(longServing(ravager), after, before, now, now - 5 * day)

        assertEquals(listOf(601), result.unpairedArrivals.map { it.itemId })
        assertFalse(result.updatedRecords.of(601).wasPresentAtBaseline)
        assertTrue(result.updatedRecords.values.none { it.isRetired })

        val (pages, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = CampfireMemory(after, before, now),
            config = SimConfig(),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap(),
            unpairedArrivals = result.unpairedArrivals
        )
        val page = pages.single { it.kind == SketchbookMemoryKind.GEAR_CHANGE }
        assertNull(page.outgoingItem)
        assertNull("Nothing to compare it with, so no score", page.scoreDeltaPoints)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, page.evidenceKind)

        val seen = LivingCompanionEngine.evaluate(
            LivingCompanionInput(activeHero = after, sketchbookMemories = pages, equipmentTenure = result.updatedRecords, nowMs = now)
        ).allObservations.first { it.kind == CompanionObservationKind.RECENT_GEAR_SWAP }
        assertEquals(CompanionEvidenceKind.DISCOVERED_LATER, seen.evidenceKind)
        assertTrue(seen.followUpDetail.orEmpty().contains("First noted First Gloves"))
    }

    @Test
    fun manySlotsFillingAtOnce_meansTheOldSnapshotWasThin() {
        val filled = hero(
            50,
            item(GearSlot.HANDS, 601, "Gloves"), item(GearSlot.FEET, 602, "Boots"), item(GearSlot.SHOULDERS, 603, "Shoulders")
        )
        assertTrue(observe(longServing(), filled, hero(50), now, now - 5 * day).unpairedArrivals.isEmpty())
    }

    // --- Existing characters moving to this history -------------------------------------------------

    @Test
    fun firstSyncAfterUpdating_keepsTheReplacedItemWithItsRealDate() {
        val result = observe(emptyMap(), hero(52, stoneslayer), hero(50, ravager), now, previousAt = now - 6 * day)

        val old = result.updatedRecords.of(7717)
        assertTrue(old.wasPresentAtBaseline)
        assertEquals(50, old.firstObservedLevel)
        assertEquals(now - 6 * day, old.firstObservedEpochMs)
        assertEquals(10837, old.replacedByItemId)
        assertTrue("One known sighting is not a long history", result.newlyRetiredLongServing.isEmpty())

        val fresh = result.updatedRecords.of(10837)
        assertFalse(fresh.wasPresentAtBaseline)
        assertEquals(now, fresh.firstObservedEpochMs)
    }

    @Test
    fun firstSyncAfterUpdating_marksWornGearAsAlreadyThere() {
        val dated = observe(emptyMap(), hero(50, ravager), hero(50, ravager), now, previousAt = now - 6 * day).updatedRecords.of(7717)
        assertTrue(dated.wasPresentAtBaseline)
        assertEquals(now - 6 * day, dated.firstObservedEpochMs)
        // Without a date for the earlier snapshot, none is made up.
        val undated = observe(emptyMap(), hero(50, ravager), hero(50, ravager), now).updatedRecords.of(7717)
        assertTrue(undated.wasPresentAtBaseline)
        assertEquals(now, undated.firstObservedEpochMs)
    }

    @Test
    fun firstSyncAfterUpdating_usesTheSketchbookPageThatShowsTheArrival() {
        val memories = listOf(
            levelPage(40, 41, now - 30 * day),
            page(incoming = ravager, outgoing = item(GearSlot.MAIN_HAND, 1, "Old Mace"), at = now - 28 * day)
        )
        val record = observe(emptyMap(), hero(52, stoneslayer), hero(50, ravager), now, now - 6 * day, memories)
            .updatedRecords.of(7717)
        assertFalse(record.wasPresentAtBaseline)
        assertEquals(now - 28 * day, record.firstObservedEpochMs)
        assertEquals(41, record.firstObservedLevel)
        assertEquals(2, record.distinctObservationCount)
        assertTrue(record.isSignificantRetirement)
    }

    @Test
    fun recordsWrittenBeforeTheNewFields_stillLoad() {
        val legacy = """{"$key|HEAD|9001":{"key":"$key|HEAD|9001","characterKey":"$key","characterId":"hero_toren",
            "slotGroup":"HEAD","lastSlot":"HEAD","itemId":9001,"itemName":"Test Helm","firstObservedLevel":40,
            "lastObservedLevel":44,"firstObservedEpochMs":${now - 9 * day},"lastObservedEpochMs":${now - day},
            "distinctObservationCount":3,"wasPresentAtBaseline":true}}"""
        val record = decodeEquipmentTenureMapJson(legacy).values.single()
        assertEquals(3, record.distinctObservationCount)
        assertEquals(0, record.laterReplacementCheckIns)
        assertNull(record.lastCheckInEpochMs)

        val current = observe(mapOf(record.key to record), hero(45), hero(44), now, now - day).updatedRecords
        assertEquals(current, decodeEquipmentTenureMapJson(encodeEquipmentTenureMapJson(current)))
    }

    // --- Repeated imports ---------------------------------------------------------------------------

    @Test
    fun repeatedImports_doNotInflateSignificance() {
        var records = observe(emptyMap(), hero(44, ravager), null, now - 20 * day).updatedRecords
        repeat(10) { i ->
            records = observe(records, hero(44, ravager), hero(44, ravager), now - 20 * day + (i + 1) * 60_000L).updatedRecords
        }
        assertEquals(1, records.of(7717).distinctObservationCount)

        // Checking in every hour for a day is one or two visits, not twenty-four.
        repeat(24) { i ->
            records = observe(records, hero(44, ravager), hero(44, ravager), now - 19 * day + i * hour).updatedRecords
        }
        assertTrue(records.of(7717).distinctObservationCount <= 4)
    }

    @Test
    fun anUnchangedBlizzardProfile_isNotANewSighting() {
        val stamp = now - 21 * day
        val first = observe(emptyMap(), hero(44, ravager), null, now - 20 * day, sourceUpdatedAt = stamp).updatedRecords
        val again = observe(first, hero(44, ravager), hero(44, ravager), now, now - 20 * day, sourceUpdatedAt = stamp)
        assertEquals(first, again.updatedRecords)
        assertFalse(again.updatedRecords.of(7717).isLongServingActive)
    }

    // --- Temporary swaps, returning items and confirmed replacements ---------------------------------

    @Test
    fun oneReplacement_isNotDescribedAsPermanent_untilALaterCheckIn() {
        val swapped = hero(50, stoneslayer)
        val once = observe(longServing(ravager), swapped, hero(50, ravager), now - 2 * day, now - 5 * day)
        assertEquals(listOf(7717), once.newlyRetiredLongServing.map { it.itemId })
        assertFalse(once.updatedRecords.of(7717).isRetirementConfirmed)

        fun farewell(records: Map<String, EquipmentTenureRecord>) = LivingCompanionEngine.evaluate(
            LivingCompanionInput(activeHero = swapped, equipmentTenure = records, nowMs = now)
        ).allObservations.first { it.kind == CompanionObservationKind.LONG_SERVING_RETIRED }

        farewell(once.updatedRecords).let {
            assertEquals("Stoneslayer where Ravager used to be? I'll keep the old page open for now.", it.headline)
            assertTrue(it.followUpDetail.orEmpty().contains("One swap isn't a goodbye"))
        }

        // The same visit again proves nothing; another day does.
        val sameVisit = observe(once.updatedRecords, swapped, swapped, now - 2 * day + hour, now - 2 * day)
        assertFalse(sameVisit.updatedRecords.of(7717).isRetirementConfirmed)
        val later = observe(sameVisit.updatedRecords, swapped, swapped, now - hour, now - 2 * day)
        assertTrue(later.updatedRecords.of(7717).isRetirementConfirmed)
        assertTrue(later.newlyRetiredLongServing.isEmpty())
        assertTrue(farewell(later.updatedRecords).followUpDetail.orEmpty().contains("still off at 1 later check-in"))
    }

    @Test
    fun reEquippingAnItem_reopensItsPageAndKeepsItsHistory() {
        val swapped = hero(50, stoneslayer)
        val away = observe(longServing(ravager), swapped, hero(50, ravager), now - 2 * day, now - 5 * day).updatedRecords
        val back = observe(away, hero(50, ravager), swapped, now, now - 2 * day)

        val record = back.updatedRecords.of(7717)
        assertFalse(record.isRetired)
        assertEquals(1, record.returnCount)
        assertEquals(44, record.firstObservedLevel)
        assertTrue(back.unpairedArrivals.isEmpty())

        val snapshot = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero(50, ravager),
                gearMemory = CampfireMemory(hero(50, ravager), swapped, now),
                equipmentTenure = back.updatedRecords,
                nowMs = now
            )
        )
        assertTrue(snapshot.allObservations.none { it.kind == CompanionObservationKind.LONG_SERVING_RETIRED })
        assertEquals(
            "Back to Ravager, then. I never closed its page.",
            snapshot.allObservations.first { it.kind == CompanionObservationKind.RECENT_GEAR_SWAP }.headline
        )
        val active = snapshot.allObservations.first { it.kind == CompanionObservationKind.LONG_SERVING_ACTIVE }
        assertTrue(active.followUpDetail.orEmpty().contains("came off and went back on"))
    }

    @Test
    fun olderBackup_doesNotUndoAReplacement_andNewerSightingDoes() {
        val base = longServing(ravager)
        val replaced = observe(base, hero(50, stoneslayer), hero(50, ravager), now - 2 * day, now - 5 * day).updatedRecords
        assertTrue(EquipmentTenureTracker.mergeRecords(replaced, base).of(7717).isRetired)
        assertTrue(EquipmentTenureTracker.mergeRecords(base, replaced).of(7717).isRetired)

        val back = observe(replaced, hero(50, ravager), hero(50, stoneslayer), now, now - 2 * day).updatedRecords
        assertFalse(EquipmentTenureTracker.mergeRecords(replaced, back).of(7717).isRetired)
    }

    // --- Score attribution --------------------------------------------------------------------------

    @Test
    fun swapScore_comesOnlyFromThatExactReplacement() {
        val oldGloves = item(GearSlot.HANDS, 600, "Old Gloves")
        val newGloves = item(GearSlot.HANDS, 601, "New Gloves")
        val legsPage = page(item(GearSlot.LEGS, 701, "Epic Legs"), item(GearSlot.LEGS, 700, "Old Legs"), now - day, 38.0)
        fun swap(vararg pages: SketchbookMemoryRecord) = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero(50, newGloves),
                gearMemory = CampfireMemory(hero(50, newGloves), hero(50, oldGloves), now - hour),
                sketchbookMemories = pages.toList(),
                nowMs = now
            )
        ).allObservations.first { it.kind == CompanionObservationKind.RECENT_GEAR_SWAP }

        swap(legsPage).let {
            assertFalse(it.followUpDetail.orEmpty().contains("38"))
            assertNull(it.linkedMemoryId)
        }
        val glovesPage = page(newGloves, oldGloves, now - hour, 4.5)
        swap(legsPage, glovesPage).let {
            assertTrue(it.followUpDetail.orEmpty().contains("+4.5"))
            assertEquals(glovesPage.id, it.linkedMemoryId)
        }
        // Same new item over a different old one is a different replacement.
        assertFalse(swap(page(newGloves, item(GearSlot.HANDS, 599, "Older Gloves"), now - day, 22.0)).followUpDetail.orEmpty().contains("22"))
    }

    // --- Evidence and wording -----------------------------------------------------------------------

    @Test
    fun sketchbookPages_areClassifiedByWhatTheyRecord() {
        fun prof(old: Int?, new: Int) = levelPage(null, 1, now).copy(
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE, newLevel = null, oldSkill = old, newSkill = new
        )
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, levelPage(40, 44, now).evidenceKind)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, levelPage(null, 44, now).evidenceKind)
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, prof(210, 225).evidenceKind)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, prof(null, 225).evidenceKind)
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, page(stoneslayer, ravager, now).evidenceKind)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, page(stoneslayer, null, now).evidenceKind)
        listOf(SketchbookMemoryKind.BANK_INSIGHT, SketchbookMemoryKind.FRIEND_PAIRED).forEach { kind ->
            assertEquals(GuildChronicleEvidenceKind.BASELINE_OBSERVED, levelPage(1, 2, now).copy(kind = kind).evidenceKind)
        }
    }

    @Test
    fun geminiContext_keepsEvidenceApart_andDoesNotCallOneSwapARetirement() {
        val swapped = hero(50, stoneslayer)
        val once = observe(longServing(ravager), swapped, hero(50, ravager), now - 2 * day, now - 5 * day).updatedRecords
        fun context(records: Map<String, EquipmentTenureRecord>) = AskMaruContextBuilder.build(
            MaruUiState(
                activeCharacter = swapped,
                equipmentTenure = records,
                sketchbookMemories = listOf(levelPage(49, 50, now - 3 * day), page(stoneslayer, null, now - 2 * day))
            ),
            "What do you remember about my journey and my old weapon?",
            AskMaruFocusContext(intentHint = AskMaruIntent.PERSONAL_MEMORY),
            includeMemoryContext = true,
            nowMs = now
        ).contextJson

        val first = context(once)
        assertTrue(first.contains("CONFIRMED_PROGRESSION"))
        assertTrue(first.contains("DISCOVERED_LATER"))
        assertTrue(first.contains("REPLACED_AT_ONE_CHECK_IN_MAY_BE_TEMPORARY"))
        val later = observe(once, swapped, swapped, now, now - 2 * day).updatedRecords
        assertTrue(context(later).contains("REPLACED_AND_STILL_OFF_AT_LATER_CHECK_IN"))
    }

    @Test
    fun localLines_neverClaimMaruSawEverything() {
        val swapped = hero(50, stoneslayer)
        val records = observe(longServing(ravager), swapped, hero(50, ravager), now - 2 * day, now - 5 * day).updatedRecords
        val snapshot = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = swapped,
                equipmentTenure = records,
                baseline = CharacterHearthBaseline(key, "hero_toren", now - 60 * day, 30, 50),
                sketchbookMemories = listOf(levelPage(44, 50, now - 5 * day), page(stoneslayer, ravager, now - 2 * day, 9.0)),
                nowMs = now
            )
        )
        val lines = (snapshot.allObservations + snapshot.recallableMemories).flatMap { listOf(it.headline, it.followUpDetail.orEmpty()) }
        assertTrue(lines.isNotEmpty())
        listOf("observed directly", "the whole way", "every step", "since you first sat down", "Everything between").forEach { claim ->
            assertTrue(claim, lines.none { it.contains(claim, ignoreCase = true) })
        }
        assertTrue(lines.any { it.contains("Ravager was already on Toren when I first noted it at level 44") })
    }

    @Test
    fun sketchbookReminiscing_ignoresFishingPoles_andWeaponsThatAreBackInHand() {
        val fishedPages = listOf(page(fishingPole, ravager, now - 2 * day), page(ravager, fishingPole, now - day))
        assertTrue(maruLines(hero(50, ravager), fishedPages).none { it.contains("that old Ravager", ignoreCase = true) || "Fishing Pole" in it })

        val moved = hero(50, stoneslayer, ravager.copy(slot = GearSlot.OFF_HAND))
        assertTrue(maruLines(moved, listOf(page(stoneslayer, ravager, now - day))).none { it.contains("that old Ravager", ignoreCase = true) })
    }

    private fun maruLines(hero: ForeverCharacter, pages: List<SketchbookMemoryRecord>): List<String> =
        MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(activeHero = hero, sketchbookMemories = pages, nowMs = now, visitSeed = "trust"),
            hero
        ).map { it.text }
}
