package com.example.advisor

import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionEvidenceKind
import com.example.data.CompanionObservationKind
import com.example.data.EquipmentTenureRecord
import com.example.data.EquipmentTenureRules
import com.example.data.EquipmentTenureTracker
import com.example.data.EquipmentTenureUpdateResult
import com.example.data.GearSlotHistoryResolver
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.MaruGreetingContext
import com.example.data.MaruRemembersEngine
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.decodeCampfireSyncJson
import com.example.data.decodeEquipmentTenureMapJson
import com.example.data.encodeCampfireSyncJson
import com.example.data.encodeEquipmentTenureMapJson
import com.example.data.encodeEquipmentTenureRecordJson
import com.example.data.evidenceKind
import com.example.data.mergePersonalStateIdempotent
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
import org.json.JSONObject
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

    // --- Dual spec preparation ----------------------------------------------------------------------

    private fun heroWithSpec(
        spec: String,
        level: Int,
        vararg extra: EquippedSlotItem,
        id: String = "hero_toren",
        name: String = "Toren",
        wowClass: WowClass = WowClass.SHAMAN
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = armor + extra
    )

    private fun heroWithGear(
        spec: String,
        level: Int,
        items: List<EquippedSlotItem>,
        id: String = "hero_toren",
        name: String = "Toren"
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = level,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = items
    )

    private fun encodeTestChar(c: ForeverCharacter): JSONObject = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .put("spec", c.spec)
        .put("level", c.level)

    private fun decodeTestChar(obj: JSONObject): ForeverCharacter = ForeverCharacter(
        id = obj.optString("id"),
        name = obj.optString("name"),
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = obj.optString("spec"),
        level = obj.optInt("level", 1),
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = emptyList()
    )

    @Test
    fun specSwapAndSwapBack_retiresNothingAndEmitsNoChangesMilestonesOrMaruLines() {
        val oldAxe = item(GearSlot.MAIN_HAND, 7700, "Old Axe")
        val lokamir = EquippedSlotItem(GearSlot.MAIN_HAND, 19360, "Lok'amir il Romathis", 83, ItemRarity.EPIC)

        // Start with a previously retired Enhancement weapon so we can verify swap check-ins never confirm it.
        val enhOld = heroWithSpec("Enhancement", 44, oldAxe)
        val enh1 = heroWithSpec("Enhancement", 50, ravager)
        val seed0 = observe(emptyMap(), enhOld, null, now - 30 * day).updatedRecords
        val enhBase = observe(seed0, enh1, enhOld, now - 20 * day, now - 30 * day).updatedRecords
        val enhMature = observe(enhBase, enh1, enh1, now - 20 * day + 6 * hour, now - 20 * day).updatedRecords
        assertEquals(0, enhMature.of(7700).laterReplacementCheckIns)
        assertEquals("Enhancement", enhMature.of(7717).spec)

        // Swap to Restoration carrying an Epic weapon.
        val resto = heroWithSpec("Restoration", 50, lokamir)
        val swap = observe(enhMature, resto, enh1, now - 3 * day, now - 5 * day)
        assertTrue(swap.newlyRetiredLongServing.isEmpty())
        assertTrue(swap.unpairedArrivals.isEmpty())
        assertFalse(swap.updatedRecords.of(7717).isRetired)
        assertEquals("Enhancement", swap.updatedRecords.of(7717).spec)
        assertEquals(0, swap.updatedRecords.of(7717).returnCount)
        assertEquals("Restoration", swap.updatedRecords.of(19360).spec)
        assertEquals(0, swap.updatedRecords.of(7700).laterReplacementCheckIns)

        val swapMemory = CampfireMemory(resto, enh1, now - 3 * day)
        assertTrue(swapMemory.isSpecSwap)
        assertTrue(swapMemory.resolvedChanges().isEmpty())
        assertTrue(swapMemory.mentionWorthyGearChanges().isEmpty())
        assertNull(GearSlotHistoryResolver.resolveForCharacterSlot(resto, GearSlot.MAIN_HAND, emptyList(), swapMemory))

        val (swapMemories, swapKeepsakes) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = swapMemory,
            config = SimConfig(),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap(),
            unpairedArrivals = swap.unpairedArrivals
        )
        assertTrue(swapMemories.isEmpty())
        assertTrue(swapKeepsakes.none { it.kind == HearthKeepsakeKind.EPIC_GEAR_TOME })
        assertTrue(
            HearthCompanion.evaluateCharacterKeepsakes(
                hero = resto,
                previousLevel = enh1.level,
                previousEquippedItems = null,
                nowMs = now - 3 * day,
                allowGearMilestones = false
            ).none { it.kind == HearthKeepsakeKind.EPIC_GEAR_TOME }
        )

        val swapCompanion = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = resto,
                gearMemory = swapMemory,
                equipmentTenure = swap.updatedRecords,
                nowMs = now - 3 * day
            )
        )
        assertTrue(swapCompanion.allObservations.none {
            it.kind == CompanionObservationKind.RECENT_GEAR_SWAP ||
                it.kind == CompanionObservationKind.LONG_SERVING_RETIRED
        })

        // Swap back to Enhancement.
        val back = observe(swap.updatedRecords, enh1, resto, now - day, now - 3 * day)
        assertTrue(back.newlyRetiredLongServing.isEmpty())
        assertTrue(back.unpairedArrivals.isEmpty())
        assertFalse(back.updatedRecords.of(7717).isRetired)
        assertEquals(0, back.updatedRecords.of(7717).returnCount)
        assertEquals("Enhancement", back.updatedRecords.of(7717).spec)
        assertFalse(back.updatedRecords.of(19360).isRetired)
        assertEquals("Restoration", back.updatedRecords.of(19360).spec)
        assertEquals(0, back.updatedRecords.of(7700).laterReplacementCheckIns)

        val backMemory = CampfireMemory(enh1, resto, now - day)
        assertTrue(backMemory.isSpecSwap)
        assertTrue(backMemory.resolvedChanges().isEmpty())

        // A subsequent Enhancement check-in now confirms the earlier Enhancement retirement.
        val laterEnh = observe(back.updatedRecords, enh1, enh1, now, now - day)
        assertEquals(1, laterEnh.updatedRecords.of(7700).laterReplacementCheckIns)
    }

    @Test
    fun legacyDataWithoutSpec_andHybrid_behaveAsToday_andUnknownNeverOverwritesKnownSpec() {
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, EquipmentTenureRules.normalizeSpec(null))
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, EquipmentTenureRules.normalizeSpec(""))
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, EquipmentTenureRules.normalizeSpec("Adventurer"))
        assertFalse(EquipmentTenureRules.isKnownSpec(EquipmentTenureRules.UNKNOWN_SPEC))
        assertFalse(EquipmentTenureRules.isKnownSpec("Hybrid"))

        val legacyTenureJson = """{"$key|HEAD|9001":{"key":"$key|HEAD|9001","characterKey":"$key","characterId":"hero_toren",
            "slotGroup":"HEAD","lastSlot":"HEAD","itemId":9001,"itemName":"Test Helm","firstObservedLevel":40,
            "lastObservedLevel":44,"firstObservedEpochMs":${now - 9 * day},"lastObservedEpochMs":${now - day},
            "distinctObservationCount":3,"wasPresentAtBaseline":true}}"""
        val legacyRec = decodeEquipmentTenureMapJson(legacyTenureJson).values.single()
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, legacyRec.spec)

        // Legacy CampfireSync JSON without spec and with blank hero spec decodes to unknown.
        val blankHero = heroWithSpec("", 50, ravager)
        val legacySyncJson = JSONObject()
            .put("gear", encodeTestChar(blankHero))
            .put("checked", now - day)
            .put("gearObserved", now - day)
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, decodeCampfireSyncJson(legacySyncJson, ::decodeTestChar).spec)

        // Legacy PhoneTransfer campfire entry without spec/previousSpec decodes to unknown.
        val oldBundleJson = JSONObject()
            .put("format", PhoneTransferCodec.FORMAT_ID)
            .put("schemaVersion", 3)
            .put("exportedAtEpochMs", now)
            .put("preferences", JSONObject.NULL)
            .put("characters", org.json.JSONArray())
            .put("simProfiles", org.json.JSONArray())
            .put(
                "personalState",
                JSONObject().put(
                    "campfire",
                    JSONObject().put(
                        key,
                        JSONObject()
                            .put("latest", JSONObject()
                                .put("id", blankHero.id)
                                .put("name", blankHero.name)
                                .put("region", blankHero.region.code)
                                .put("ruleset", blankHero.ruleset.apiName)
                                .put("faction", blankHero.faction.name)
                                .put("wowClass", blankHero.wowClass.name)
                                .put("spec", "")
                                .put("level", blankHero.level))
                            .put("previous", JSONObject.NULL)
                            .put("observed", now - day)
                            .put("armoryUrl", JSONObject.NULL)
                    )
                )
            )
        val decodedLegacyCampfire = PhoneTransferCodec.decodeBundle(oldBundleJson.toString())
            .getOrThrow().personalState.campfire.getValue(key)
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, decodedLegacyCampfire.spec)
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, decodedLegacyCampfire.previousSpec)

        // Unknown -> Restoration behaves exactly as today (replacement IS recorded).
        val resto = heroWithSpec("Restoration", 50, stoneslayer)
        val unknownStart = observe(emptyMap(), heroWithSpec("", 50, ravager), null, now - 5 * day).updatedRecords
        assertEquals(EquipmentTenureRules.UNKNOWN_SPEC, unknownStart.of(7717).spec)
        val fromUnknown = observe(unknownStart, resto, heroWithSpec("", 50, ravager), now - 2 * day, now - 5 * day)
        assertTrue(fromUnknown.updatedRecords.of(7717).isRetired)
        assertEquals(10837, fromUnknown.updatedRecords.of(7717).replacedByItemId)
        assertFalse(CampfireMemory(resto, heroWithSpec("", 50, ravager), now - 2 * day).isSpecSwap)
        assertEquals(listOf(10837), CampfireMemory(resto, heroWithSpec("", 50, ravager), now - 2 * day).resolvedChanges().map { it.incoming.itemId })

        // Hybrid <-> concrete spec behaves as today (not treated as a dual-spec swap).
        val hybrid = heroWithSpec("Hybrid", 50, stoneslayer)
        val enhStart = observe(emptyMap(), heroWithSpec("Enhancement", 50, ravager), null, now - 5 * day).updatedRecords
        val toHybrid = observe(enhStart, hybrid, heroWithSpec("Enhancement", 50, ravager), now - 2 * day, now - 5 * day)
        assertTrue(toHybrid.updatedRecords.of(7717).isRetired)
        assertFalse(CampfireMemory(hybrid, heroWithSpec("Enhancement", 50, ravager), now - 2 * day).isSpecSwap)
        assertEquals(listOf(10837), CampfireMemory(hybrid, heroWithSpec("Enhancement", 50, ravager), now - 2 * day).resolvedChanges().map { it.incoming.itemId })

        // An unknown sighting never overwrites a known spec.
        val unknownLater = observe(enhStart, heroWithSpec("", 50, ravager), heroWithSpec("Enhancement", 50, ravager), now, now - 5 * day)
        assertEquals("Enhancement", unknownLater.updatedRecords.of(7717).spec)
    }

    @Test
    fun realUpgradeWithinOneSpec_recordsSpecRetiresOldAndConfirmsLater() {
        val enh1 = heroWithSpec("Enhancement", 50, ravager)
        val enh2 = heroWithSpec("Enhancement", 50, stoneslayer)
        val start = observe(emptyMap(), enh1, null, now - 5 * day).updatedRecords
        val upgraded = observe(start, enh2, enh1, now - 2 * day, now - 5 * day)

        assertTrue(upgraded.updatedRecords.of(7717).isRetired)
        assertEquals("Enhancement", upgraded.updatedRecords.of(7717).spec)
        assertEquals(10837, upgraded.updatedRecords.of(7717).replacedByItemId)
        assertEquals("Enhancement", upgraded.updatedRecords.of(10837).spec)

        val mem = CampfireMemory(enh2, enh1, now - 2 * day)
        assertFalse(mem.isSpecSwap)
        assertEquals(listOf(7717 to 10837), mem.resolvedChanges().map { it.outgoing?.itemId to it.incoming.itemId })

        val confirmed = observe(upgraded.updatedRecords, enh2, enh2, now, now - 2 * day)
        assertTrue(confirmed.updatedRecords.of(7717).isRetirementConfirmed)
    }

    @Test
    fun realUpgradeRightAfterSpecSwap_comparesAgainstPostSwapSpecOnlyAndIsNotCountedTwice() {
        val oldChest = item(GearSlot.CHEST, 9002, "Old Tunic")
        val newChest = item(GearSlot.CHEST, 9102, "New Tunic")
        val lokamir = item(GearSlot.MAIN_HAND, 19360, "Lok'amir il Romathis")
        val aurastone = item(GearSlot.MAIN_HAND, 17103, "Azuresong Mageblade")
        val restArmor = armor.filterNot { it.slot == GearSlot.CHEST }

        val t1 = now - 6 * day
        val t2 = now - 4 * day
        val t3 = now - 2 * day
        val t4 = now

        val snap1 = heroWithGear("Enhancement", 50, restArmor + oldChest + ravager)
        val snap2 = heroWithGear("Restoration", 50, restArmor + oldChest + lokamir)
        val snap3 = heroWithGear("Restoration", 50, restArmor + newChest + aurastone)

        val r1 = observe(emptyMap(), snap1, null, t1).updatedRecords
        val r2 = observe(r1, snap2, snap1, t2, t1)
        assertTrue(r2.newlyRetiredLongServing.isEmpty())
        assertEquals("Restoration", r2.updatedRecords.of(9002).spec)
        assertEquals("Restoration", r2.updatedRecords.of(19360).spec)
        assertEquals("Enhancement", r2.updatedRecords.of(7717).spec)
        assertFalse(r2.updatedRecords.of(7717).isRetired)

        // Check-in #3: upgrade in Restoration right after swapping.
        val r3 = observe(r2.updatedRecords, snap3, snap2, t3, t2)
        val upgradeMem = CampfireMemory(snap3, snap2, t3)
        assertFalse(upgradeMem.isSpecSwap)
        assertEquals(
            setOf(19360 to 17103, 9002 to 9102),
            upgradeMem.resolvedChanges().map { it.outgoing?.itemId to it.incoming.itemId }.toSet()
        )
        assertTrue(r3.updatedRecords.of(19360).isRetired)
        assertEquals(17103, r3.updatedRecords.of(19360).replacedByItemId)
        assertTrue(r3.updatedRecords.of(9002).isRetired)
        assertEquals(9102, r3.updatedRecords.of(9002).replacedByItemId)
        // Enhancement weapon stays untouched and unretired.
        assertFalse(r3.updatedRecords.of(7717).isRetired)
        assertEquals("Enhancement", r3.updatedRecords.of(7717).spec)
        assertEquals(0, r3.updatedRecords.of(7717).laterReplacementCheckIns)

        // Check-in #4: repeat Restoration snapshot confirms retirements without counting the upgrade twice.
        val r4 = observe(r3.updatedRecords, snap3, snap3, t4, t3)
        assertTrue(CampfireMemory(snap3, snap3, t4).resolvedChanges().isEmpty())
        assertTrue(r4.updatedRecords.of(19360).isRetirementConfirmed)
        assertTrue(r4.updatedRecords.of(9002).isRetirementConfirmed)
        assertFalse(r4.updatedRecords.of(7717).isRetired)
        assertEquals(0, r4.updatedRecords.of(7717).laterReplacementCheckIns)
    }

    @Test
    fun specPersistsThroughBackupMerge_andCharactersStayIsolated() {
        val enh = heroWithSpec("Enhancement", 50, ravager)
        val resto = heroWithSpec("Restoration", 50, stoneslayer)
        val alt = heroWithSpec("Arms", 50, ravager, id = "hero_alt", name = "Bram", wowClass = WowClass.WARRIOR)
        val altKey = CampfireMemory.key(alt)

        val tenure = observe(emptyMap(), enh, null, now - 4 * day).updatedRecords
        val altTenure = observe(tenure, alt, null, now - 4 * day).updatedRecords
        val mem = CampfireMemory(resto, enh, now - 2 * day)
        val sync = CampfireSync(gear = resto, previousGear = null, checked = now - 2 * day, gearObserved = now - 2 * day)

        // Tenure map JSON round trip.
        val decodedTenure = decodeEquipmentTenureMapJson(encodeEquipmentTenureMapJson(altTenure))
        assertEquals("Enhancement", decodedTenure.values.single { it.characterKey == key && it.itemId == 7717 }.spec)
        assertEquals("Arms", decodedTenure.values.single { it.characterKey == altKey && it.itemId == 7717 }.spec)

        // CampfireSync JSON round trip.
        val decodedSync = decodeCampfireSyncJson(encodeCampfireSyncJson(sync, ::encodeTestChar), ::decodeTestChar)
        assertEquals("Restoration", decodedSync.spec)

        // PhoneTransferCodec full bundle round trip.
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = now,
            preferences = null,
            characters = listOf(resto, alt),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(
                equipmentTenure = altTenure,
                campfire = mapOf(key to mem),
                syncs = mapOf(key to sync)
            )
        )
        val decodedState = PhoneTransferCodec.decodeBundle(PhoneTransferCodec.encodeBundle(bundle)).getOrThrow().personalState
        assertEquals("Enhancement", decodedState.equipmentTenure.values.single { it.characterKey == key && it.itemId == 7717 }.spec)
        assertEquals("Arms", decodedState.equipmentTenure.values.single { it.characterKey == altKey && it.itemId == 7717 }.spec)
        assertEquals("Restoration", decodedState.campfire.getValue(key).spec)
        assertEquals("Enhancement", decodedState.campfire.getValue(key).previousSpec)
        assertEquals("Restoration", decodedState.syncs.getValue(key).spec)

        // Merge keeps known spec over unknown (both directions) and prefers known spec on timestamp ties.
        val baseRec = tenure.of(7717)
        val olderUnknown = mapOf(baseRec.key to baseRec.copy(spec = "unknown", lastObservedEpochMs = now - 10 * day))
        val newerKnown = mapOf(baseRec.key to baseRec.copy(spec = "Restoration", lastObservedEpochMs = now - day))
        val newerUnknown = mapOf(baseRec.key to baseRec.copy(spec = "unknown", lastObservedEpochMs = now))
        assertEquals("Enhancement", EquipmentTenureTracker.mergeRecords(tenure, olderUnknown).of(7717).spec)
        assertEquals("Enhancement", EquipmentTenureTracker.mergeRecords(olderUnknown, tenure).of(7717).spec)
        assertEquals("Restoration", EquipmentTenureTracker.mergeRecords(tenure, newerKnown).of(7717).spec)
        assertEquals("Enhancement", EquipmentTenureTracker.mergeRecords(tenure, newerUnknown).of(7717).spec)

        val unknownMem = mem.copy(spec = "unknown", previousSpec = "unknown")
        val unknownSync = sync.copy(spec = "unknown")
        val mergedState = mergePersonalStateIdempotent(
            current = PersonalLocalState(campfire = mapOf(key to unknownMem), syncs = mapOf(key to unknownSync)),
            incoming = PersonalLocalState(campfire = mapOf(key to mem), syncs = mapOf(key to sync))
        )
        assertEquals("Restoration", mergedState.campfire.getValue(key).spec)
        assertEquals("Enhancement", mergedState.campfire.getValue(key).previousSpec)
        assertEquals("Restoration", mergedState.syncs.getValue(key).spec)

        // Character isolation: Toren swapping spec never touches Bram's tenure records or spec.
        val afterTorenSwap = observe(altTenure, resto, enh, now, now - 4 * day).updatedRecords
        assertEquals("Arms", afterTorenSwap.values.single { it.characterKey == altKey && it.itemId == 7717 }.spec)
        assertFalse(afterTorenSwap.values.single { it.characterKey == altKey && it.itemId == 7717 }.isRetired)
    }

    private val lokamir = item(GearSlot.MAIN_HAND, 19360, "Lok'amir il Romathis")

    private fun specsOf(record: EquipmentTenureRecord): Map<String, Long> {
        val specs = encodeEquipmentTenureRecordJson(record).optJSONObject("specLastWornEpochMs") ?: return emptyMap()
        return specs.keys().asSequence().associateWith { specs.getLong(it) }
    }

    @Test
    fun itemWornInTwoSpecs_remembersBothAndCanRetireInEither() {
        val newChest = item(GearSlot.CHEST, 9102, "New Tunic")
        val otherArmor = armor.filterNot { it.slot == GearSlot.CHEST }
        val enh = heroWithSpec("Enhancement", 50, ravager)
        val resto = heroWithSpec("Restoration", 50, lokamir)
        val enhUpgraded = heroWithGear("Enhancement", 50, otherArmor + newChest + ravager)

        val r1 = observe(emptyMap(), enh, null, now - 25 * day).updatedRecords
        val r2 = observe(r1, resto, enh, now - 10 * day, now - 25 * day).updatedRecords
        assertEquals(mapOf("Enhancement" to now - 25 * day, "Restoration" to now - 10 * day), specsOf(r2.of(9002)))
        assertEquals(mapOf("Enhancement" to now - 25 * day), specsOf(r2.of(7717)))
        assertEquals(r2, decodeEquipmentTenureMapJson(encodeEquipmentTenureMapJson(r2)))

        // The check-in that swaps specs still retires nothing.
        val r3 = observe(r2, enhUpgraded, resto, now - 4 * day, now - 10 * day).updatedRecords
        assertFalse(r3.of(9002).isRetired)

        // The shared chest was last seen in Restoration, but Enhancement wore it too and has replaced it.
        val r4 = observe(r3, enhUpgraded, enhUpgraded, now - 2 * day, now - 4 * day)
        assertEquals(9102, r4.updatedRecords.of(9002).replacedByItemId)
        assertEquals(listOf(9002), r4.newlyRetiredLongServing.map { it.itemId })
        // Restoration's own weapon was never part of the Enhancement set.
        assertFalse(r4.updatedRecords.of(19360).isRetired)

        val r5 = observe(r4.updatedRecords, enhUpgraded, enhUpgraded, now, now - 2 * day).updatedRecords
        assertTrue(r5.of(9002).isRetirementConfirmed)
        assertFalse(r5.of(19360).isRetired)
    }

    @Test
    fun specUnusedForAMonth_noLongerProtectsItsGear() {
        val ringA = item(GearSlot.FINGER1, 501, "Shared Ring")
        val ringB = item(GearSlot.FINGER2, 502, "Healing Ring")
        val ringC = item(GearSlot.FINGER1, 503, "Fighting Ring")
        val enh = heroWithSpec("Enhancement", 50, ravager, ringC, ringA.copy(slot = GearSlot.FINGER2))
        val resto = heroWithSpec("Restoration", 50, lokamir, ringA, ringB)

        val r1 = observe(emptyMap(), enh, null, now - 50 * day).updatedRecords
        val r2 = observe(r1, resto, enh, now - 45 * day, now - 50 * day).updatedRecords
        val r3 = observe(r2, enh, resto, now - 40 * day, now - 45 * day).updatedRecords

        // Twenty-five days without Restoration: its set is still only resting.
        val r4 = observe(r3, enh, enh, now - 20 * day, now - 40 * day).updatedRecords
        assertTrue(r4.values.none { it.isRetired })

        // Forty-five days: what sits in those slots has taken over, even though it isn't new.
        val r5 = observe(r4, enh, enh, now, now - 20 * day).updatedRecords
        assertEquals(7717, r5.of(19360).replacedByItemId)
        assertEquals("the ring worn beside it is not its replacement", 503, r5.of(502).replacedByItemId)
        assertEquals(setOf(19360, 502), r5.values.filter { it.isRetired }.map { it.itemId }.toSet())
        val r6 = observe(r5, enh, enh, now + day, now).updatedRecords
        assertTrue(r6.of(19360).isRetirementConfirmed)

        // Going back to Restoration simply puts it on again.
        val r7 = observe(r6, resto, enh, now + 2 * day, now + day).updatedRecords
        assertFalse(r7.of(19360).isRetired)
        assertEquals(1, r7.of(19360).returnCount)
    }

    @Test
    fun recordsSavedWithOnlyOneSpec_loadAndKeepThatSpecWhenWornInAnother() {
        fun saved(itemId: Int, slot: String, name: String, spec: String, lastSeen: Long) =
            """"$key|$slot|$itemId":{"key":"$key|$slot|$itemId","characterKey":"$key","characterId":"hero_toren",
            "slotGroup":"$slot","lastSlot":"$slot","itemId":$itemId,"itemName":"$name","firstObservedLevel":44,
            "lastObservedLevel":50,"firstObservedEpochMs":${now - 60 * day},"lastObservedEpochMs":$lastSeen,
            "distinctObservationCount":3,"wasPresentAtBaseline":true,"spec":"$spec"}"""
        val old = decodeEquipmentTenureMapJson(
            "{" + saved(9001, "HEAD", "Test Helm", "Enhancement", now - 3 * day) + "," +
                saved(9101, "CHEST", "Healing Robe", "Restoration", now - 50 * day) + "}"
        )
        assertEquals(setOf(9001, 9101), old.values.map { it.itemId }.toSet())
        assertEquals(old, decodeEquipmentTenureMapJson(encodeEquipmentTenureMapJson(old)))

        val enh = heroWithSpec("Enhancement", 50, ravager)
        val resto = heroWithSpec("Restoration", 50, lokamir)
        // An old record of a spec that has long been dropped is let go too.
        val inEnh = observe(old, enh, enh, now - 2 * day, now - 3 * day).updatedRecords
        assertEquals(9002, inEnh.of(9101).replacedByItemId)

        val inResto = observe(old, resto, enh, now, now - 3 * day).updatedRecords
        assertEquals(mapOf("Enhancement" to now - 3 * day, "Restoration" to now), specsOf(inResto.of(9001)))
        // Merging a backup keeps every spec either side knew about.
        val merged = EquipmentTenureTracker.mergeRecords(old, inResto)
        assertEquals(setOf("Enhancement", "Restoration"), specsOf(merged.of(9001)).keys)
    }
}
