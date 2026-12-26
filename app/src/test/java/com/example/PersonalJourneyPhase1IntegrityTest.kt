package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireMemory
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeOwnershipScope
import com.example.data.HearthKeepsakeRecord
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruGreetingContext
import com.example.data.MaruRemembersEngine
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.decodeSketchbookMemoryJson
import com.example.data.encodeSketchbookMemories
import com.example.data.encodeSketchbookMemoryJson
import com.example.data.isPartialEquipmentSnapshot
import com.example.data.mergeSketchbookMemories
import com.example.data.remapPersonalStateCharacterIds
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.selectRepresentativeKeepsakesByKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Focused regression suite for Personal Journey, Phase 1: Memory preservation and integrity.
 * Covers multi-year memory retention (>120 pages), durable file storage + legacy prefs migration,
 * deterministic deduplication across syncs/transfers, factual accuracy in MaruRemembersEngine,
 * incomplete-snapshot safety, immutable Poise historical scoring, and account-shared vs
 * character-owned keepsake separation using representative characters Drug Freeyth and Wita.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PersonalJourneyPhase1IntegrityTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val dayMs = 24L * 60L * 60L * 1000L
    private val baseEpochMs = 1_704_067_200_000L // 2024-01-01T00:00:00Z

    private fun makeItem(
        slot: GearSlot,
        itemId: Int,
        name: String,
        rarity: ItemRarity,
        itemLevel: Int,
        stats: CharacterStats = CharacterStats()
    ) = EquippedSlotItem(
        slot = slot,
        itemId = itemId,
        name = name,
        itemLevel = itemLevel,
        rarity = rarity,
        stats = stats
    )

    private fun makeDrug(
        id: String = "char_drug",
        level: Int = 57,
        equipped: List<EquippedSlotItem> = listOf(
            makeItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 19103,
                name = "Spinal Reaper",
                rarity = ItemRarity.EPIC,
                itemLevel = 76,
                stats = CharacterStats(strength = 20.0, stamina = 15.0, weaponDps = 70.0)
            ),
            makeItem(
                slot = GearSlot.FINGER1,
                itemId = 18821,
                name = "Quick Strike Ring",
                rarity = ItemRarity.EPIC,
                itemLevel = 67,
                stats = CharacterStats(strength = 5.0, stamina = 8.0, attackPower = 30.0)
            )
        )
    ) = ForeverCharacter(
        id = id,
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = equipped
    )

    private fun makeWita(
        id: String = "char_wita",
        level: Int = 28,
        equipped: List<EquippedSlotItem> = listOf(
            makeItem(
                slot = GearSlot.RANGED,
                itemId = 11288,
                name = "Greater Magic Wand",
                rarity = ItemRarity.UNCOMMON,
                itemLevel = 18,
                stats = CharacterStats(weaponDps = 17.5)
            ),
            makeItem(
                slot = GearSlot.CHEST,
                itemId = 6324,
                name = "Robes of Arugal",
                rarity = ItemRarity.RARE,
                itemLevel = 29,
                stats = CharacterStats(intellect = 9.0, spirit = 10.0, stamina = 3.0)
            )
        )
    ) = ForeverCharacter(
        id = id,
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = level,
        averageItemLevel = 24,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = equipped
    )

    private fun makeGearMemory(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        outgoing: EquippedSlotItem?,
        incoming: EquippedSlotItem,
        deltaPoints: Double? = 6.5,
        scoringContextLabel: String? = "Built-in · Enhancement"
    ): SketchbookMemoryRecord = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = CampfireMemory.key(hero),
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = observedAtMs,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "${hero.name} equipped ${incoming.name}",
        caption = if (outgoing != null) "Replaced ${outgoing.name}" else "Observed equipped",
        incomingItem = incoming,
        outgoingItem = outgoing,
        scoreRoleLabel = hero.spec,
        scoreDeltaPoints = deltaPoints,
        statBreakdown = listOf("Intellect" to 4.5, "Spirit" to 2.0),
        scoringContextLabel = scoringContextLabel
    )

    @Test
    fun moreThan120MemoriesAcrossCharacters_preservedAcrossLegacyMigrationReloadAndPhoneTransfer() {
        val drug = makeDrug()
        val wita = makeWita()

        val memories = buildList {
            // 85 dated memories for Drug Freeyth spanning 2+ years
            for (i in 0 until 85) {
                val ts = baseEpochMs + i * 9L * dayMs
                val incoming = makeItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 10_000 + i,
                    name = "Drug Axe #$i",
                    rarity = ItemRarity.RARE,
                    itemLevel = 40 + (i % 25),
                    stats = CharacterStats(strength = 10.0 + i)
                )
                val outgoing = makeItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 9_000 + i,
                    name = "Old Drug Axe #$i",
                    rarity = ItemRarity.UNCOMMON,
                    itemLevel = 35 + (i % 20),
                    stats = CharacterStats(strength = 5.0 + i)
                )
                add(makeGearMemory("mem_drug_$i", drug, ts, outgoing, incoming))
            }
            // 75 dated memories for Wita spanning 2+ years (160 total > legacy 120 cap)
            for (i in 0 until 75) {
                val ts = baseEpochMs + 2L * dayMs + i * 10L * dayMs
                val incoming = makeItem(
                    slot = GearSlot.RANGED,
                    itemId = 20_000 + i,
                    name = "Wita Wand #$i",
                    rarity = ItemRarity.UNCOMMON,
                    itemLevel = 15 + (i % 35),
                    stats = CharacterStats(weaponDps = 12.0 + i)
                )
                val outgoing = makeItem(
                    slot = GearSlot.RANGED,
                    itemId = 19_000 + i,
                    name = "Old Wita Wand #$i",
                    rarity = ItemRarity.COMMON,
                    itemLevel = 10 + (i % 30),
                    stats = CharacterStats(weaponDps = 8.0 + i)
                )
                add(makeGearMemory("mem_wita_$i", wita, ts, outgoing, incoming))
            }
        }
        assertEquals(160, memories.size)

        // 1. Direct mergeSketchbookMemories must keep ALL 160 memories including the earliest entries
        val mergedDirect = mergeSketchbookMemories(memories.take(100), memories.drop(100))
        assertEquals(160, mergedDirect.size)
        assertTrue(mergedDirect.any { it.id == "mem_drug_0" && it.observedAtEpochMs == baseEpochMs })
        assertTrue(mergedDirect.any { it.id == "mem_wita_0" && it.observedAtEpochMs == baseEpochMs + 2L * dayMs })

        // 2. Simulate legacy SharedPreferences payload (first 130 entries) -> automatic migration to file archive
        val prefsName = "test_personal_journey_${UUID.randomUUID()}"
        val rawPrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        rawPrefs.edit()
            .putString("hearth_sketchbook_memories_json", encodeSketchbookMemories(memories.take(130)))
            .commit()

        val migratedStore = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(130, migratedStore.state.value.sketchbookMemories.size)
        // Legacy prefs key should be cleaned up once atomically migrated to the durable archive file
        assertFalse(rawPrefs.contains("hearth_sketchbook_memories_json"))
        val expectedArchive = File(context.filesDir, "maru_sketchbook_$prefsName.json")
        assertTrue("Expected durable archive file at ${expectedArchive.absolutePath}", expectedArchive.isFile)

        // Add the remaining 30 memories (total 160), >60 hearthVisitDays, and >220 arrival acks + keepsake_seen
        migratedStore.recordSketchbookMemories(memories.drop(130))
        migratedStore.acknowledgeHearthArrival("keepsake_seen|keepsake|level_20_satchel|char_wita")
        for (k in 0 until 230) {
            migratedStore.acknowledgeHearthArrival("transient_arrival_$k")
        }
        for (d in 0 until 95) {
            migratedStore.markAppOpened(baseEpochMs + d * dayMs)
        }

        // 3. Cold reload into a fresh SharedPreferencesPersonalStore instance
        val reloadedStore = SharedPreferencesPersonalStore(context, prefsName)
        val reloadedState = reloadedStore.state.value
        assertEquals(160, reloadedState.sketchbookMemories.size)
        assertEquals(85, reloadedState.sketchbookMemories.count { it.characterId == drug.id })
        assertEquals(75, reloadedState.sketchbookMemories.count { it.characterId == wita.id })
        assertTrue(reloadedState.sketchbookMemories.any { it.id == "mem_drug_0" })
        assertTrue(reloadedState.sketchbookMemories.any { it.id == "mem_wita_0" })
        assertEquals(95, reloadedState.hearthVisitDays.size)
        assertTrue(
            "keepsake_seen keys must never be evicted by transient arrival acknowledgements",
            "keepsake_seen|keepsake|level_20_satchel|char_wita" in reloadedState.acknowledgedArrivalKeys
        )

        // 4. PhoneTransferCodec encode/decode + mergeTransferPersonalState round-trip preserves all 160 pages
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = baseEpochMs + 400L * dayMs,
            preferences = null,
            characters = listOf(drug, wita),
            simProfiles = emptyList(),
            personalState = reloadedState
        )
        val encodedJson = PhoneTransferCodec.encodeBundle(bundle)
        val decoded = PhoneTransferCodec.decodeBundle(encodedJson).getOrThrow()
        assertEquals(160, decoded.personalState.sketchbookMemories.size)
        assertEquals(95, decoded.personalState.hearthVisitDays.size)

        val targetPrefsName = "test_personal_journey_target_${UUID.randomUUID()}"
        val targetStore = SharedPreferencesPersonalStore(context, targetPrefsName)
        targetStore.mergeTransferPersonalState(decoded.personalState, nowMs = baseEpochMs + 401L * dayMs)
        val targetReloaded = SharedPreferencesPersonalStore(context, targetPrefsName)
        assertEquals(160, targetReloaded.state.value.sketchbookMemories.size)
        assertTrue(targetReloaded.state.value.sketchbookMemories.any { it.id == "mem_drug_0" })
        assertTrue(targetReloaded.state.value.sketchbookMemories.any { it.id == "mem_wita_0" })
        assertEquals(95, targetReloaded.state.value.hearthVisitDays.size)
        assertTrue("keepsake_seen|keepsake|level_20_satchel|char_wita" in targetReloaded.state.value.acknowledgedArrivalKeys)

        // Clean up test archive files
        expectedArchive.delete()
        File(context.filesDir, "maru_sketchbook_$targetPrefsName.json").delete()
    }

    @Test
    fun duplicateSyncsBackupMergesAndIdRemaps_deduplicateDeterministicallyKeepingEarliestTimestamp() {
        val wita = makeWita()
        val charKey = CampfireMemory.key(wita)
        val oldWand = makeItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", ItemRarity.UNCOMMON, 10)
        val newWand = makeItem(GearSlot.RANGED, 11288, "Greater Magic Wand", ItemRarity.UNCOMMON, 18)

        val originalTs = baseEpochMs + 10L * dayMs
        val laterDuplicateTs = baseEpochMs + 50L * dayMs

        val gearOriginal = makeGearMemory("sketch|gear|orig", wita, originalTs, oldWand, newWand)
        val gearSameIdLater = gearOriginal.copy(observedAtEpochMs = laterDuplicateTs)
        val gearDifferentIdSameSemantic = gearOriginal.copy(id = "sketch|gear|reimport_same_ts")

        val levelOriginal = SketchbookMemoryRecord(
            id = "sketch|level|$charKey|20",
            characterId = wita.id,
            characterKey = charKey,
            characterName = wita.name,
            wowClass = wita.wowClass,
            observedAtEpochMs = originalTs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Wita reached Level 20",
            caption = "Level 19 → 20",
            oldLevel = 19,
            newLevel = 20,
            isMilestoneCrossing = true
        )
        val levelRemappedDuplicate = levelOriginal.copy(
            id = "sketch|level|other_device_id|20",
            observedAtEpochMs = laterDuplicateTs
        )

        val profOriginal = SketchbookMemoryRecord(
            id = "sketch|prof|orig|300",
            characterId = wita.id,
            characterKey = charKey,
            characterName = wita.name,
            wowClass = wita.wowClass,
            observedAtEpochMs = originalTs,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Wita mastered Tailoring",
            caption = "Tailoring 299 → 300",
            professionName = "Tailoring",
            oldSkill = 299,
            newSkill = 300,
            isMilestoneCrossing = true
        )
        val profDuplicate = profOriginal.copy(
            id = "sketch|prof|backup_import|300",
            observedAtEpochMs = laterDuplicateTs
        )

        val store = InMemoryPersonalStore()
        store.recordSketchbookMemories(listOf(gearOriginal, levelOriginal, profOriginal))
        // Repeated sync / backup merge with reversed order and later timestamps
        store.recordSketchbookMemories(
            listOf(gearSameIdLater, gearDifferentIdSameSemantic, levelRemappedDuplicate, profDuplicate)
        )

        val finalMemories = store.state.value.sketchbookMemories
        assertEquals(3, finalMemories.size)
        assertEquals(originalTs, finalMemories.first { it.kind == SketchbookMemoryKind.GEAR_CHANGE }.observedAtEpochMs)
        assertEquals(originalTs, finalMemories.first { it.kind == SketchbookMemoryKind.LEVEL_UP }.observedAtEpochMs)
        assertEquals(originalTs, finalMemories.first { it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE }.observedAtEpochMs)

        // Remapping a foreign phone's character ID merges cleanly into Wita without duplicates
        val foreignState = PersonalLocalState(
            sketchbookMemories = listOf(
                levelOriginal.copy(
                    id = "sketch|level|foreign_wita|20",
                    characterId = "foreign_wita",
                    characterKey = charKey.replace(wita.id, "foreign_wita"),
                    observedAtEpochMs = laterDuplicateTs
                )
            )
        )
        val remapped = remapPersonalStateCharacterIds(foreignState, mapOf("foreign_wita" to wita.id))
        store.mergeTransferPersonalState(remapped, nowMs = laterDuplicateTs)
        assertEquals(3, store.state.value.sketchbookMemories.size)
    }

    @Test
    fun maruRemembers_neverDescribesReplacedOrUncertainItemsAsCurrentlyEquipped_andDistinguishesFirstObserved() {
        val nowMs = baseEpochMs + 120L * dayMs
        val oldWand = makeItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", ItemRarity.UNCOMMON, 10)
        val midWand = makeItem(GearSlot.RANGED, 11288, "Greater Magic Wand", ItemRarity.UNCOMMON, 18)
        val currentWand = makeItem(GearSlot.RANGED, 15283, "Lunar Wand", ItemRarity.RARE, 40)

        val oldRing = makeItem(GearSlot.FINGER1, 6414, "Seal of Sylvanas", ItemRarity.RARE, 28)
        val replacedRing = makeItem(GearSlot.FINGER1, 10710, "Dragonclaw Ring", ItemRarity.RARE, 38)
        val currentRing = makeItem(GearSlot.FINGER1, 17713, "Blackstone Ring", ItemRarity.RARE, 54)

        val witaNow = makeWita(
            level = 46,
            equipped = listOf(currentWand, currentRing)
        )

        val firstWandMem = makeGearMemory(
            id = "mem_wita_first_wand",
            hero = witaNow,
            observedAtMs = nowMs - 40L * dayMs,
            outgoing = oldWand,
            incoming = midWand,
            deltaPoints = 8.0
        )
        val secondWandMem = makeGearMemory(
            id = "mem_wita_second_wand",
            hero = witaNow,
            observedAtMs = nowMs - 20L * dayMs,
            outgoing = midWand,
            incoming = currentWand,
            deltaPoints = 12.0
        )
        val replacedRingMem = makeGearMemory(
            id = "mem_wita_replaced_ring",
            hero = witaNow,
            observedAtMs = nowMs - 30L * dayMs,
            outgoing = oldRing,
            incoming = replacedRing,
            deltaPoints = 5.0
        )
        val currentRingMem = makeGearMemory(
            id = "mem_wita_current_ring",
            hero = witaNow,
            observedAtMs = nowMs - 16L * dayMs,
            outgoing = replacedRing,
            incoming = currentRing,
            deltaPoints = 7.0
        )
        // Add 12 extra newer chest swaps so firstWandMem is outside namedGearMemories.take(10)
        val extraNewerSwaps = (1..12).map { idx ->
            makeGearMemory(
                id = "mem_wita_extra_$idx",
                hero = witaNow,
                observedAtMs = nowMs - (15 - idx) * dayMs,
                outgoing = makeItem(GearSlot.CHEST, 30000 + idx, "Old Chest $idx", ItemRarity.UNCOMMON, 30),
                incoming = makeItem(GearSlot.CHEST, 31000 + idx, "New Chest $idx", ItemRarity.RARE, 35)
            )
        }
        val allGearMems = listOf(firstWandMem, secondWandMem, replacedRingMem, currentRingMem) + extraNewerSwaps

        // Verification helper checks
        assertFalse(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaNow, firstWandMem, allGearMems))
        assertTrue(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaNow, secondWandMem, allGearMems))
        assertFalse(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaNow, replacedRingMem, allGearMems))
        assertTrue(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaNow, currentRingMem, allGearMems))

        // Empty/uncertain equipment snapshot must NEVER verify an item as currently equipped
        val witaWithoutEquipment = witaNow.copy(equippedItems = emptyList())
        assertFalse(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaWithoutEquipment, secondWandMem, allGearMems))
        assertFalse(MaruRemembersEngine.isItemVerifiedCurrentlyEquipped(witaWithoutEquipment, currentRingMem, allGearMems))

        val epicKeepsake = HearthKeepsakeRecord(
            id = HearthCompanion.keepsakeId(HearthKeepsakeKind.EPIC_GEAR_TOME, CampfireMemory.key(witaNow)),
            kind = HearthKeepsakeKind.EPIC_GEAR_TOME,
            title = HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle,
            story = "Maru first observed Wita equipping an Epic relic.",
            characterId = witaNow.id,
            characterName = witaNow.name,
            earnedAtEpochMs = nowMs - 5L * dayMs,
            isBaselineSighting = false
        )

        // Build candidates on a multi-day return
        val candidates = MaruRemembersEngine.buildCandidates(
            ctx = MaruGreetingContext(
                activeHero = witaNow,
                sketchbookMemories = allGearMems,
                hearthKeepsakes = listOf(epicKeepsake),
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 4L * dayMs
            ),
            hero = witaNow
        )

        // 1. Earliest wand remains eligible even with >10 newer swaps, uses observed phrasing & past tense
        val firstWandTexts = candidates.filter { it.linkedMemoryId == firstWandMem.id }.map { it.text }
        assertTrue("Expected earliest wand memory to remain eligible", firstWandTexts.isNotEmpty())
        assertTrue(firstWandTexts.any { it.contains("first wand upgrade we saw") })
        assertTrue(firstWandTexts.any { it.contains("was a loyal wand") })
        assertFalse(firstWandTexts.any { it.contains("has been a loyal wand") })
        assertFalse(firstWandTexts.any { it.contains("Wita's first wand upgrade?") })

        // 2. Currently equipped wand MAY use present tense ("has been a loyal wand")
        val currentWandCandidates = MaruRemembersEngine.buildCandidates(
            ctx = MaruGreetingContext(
                activeHero = witaNow,
                sketchbookMemories = listOf(firstWandMem, secondWandMem),
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 4L * dayMs
            ),
            hero = witaNow
        )
        val currentWandTexts = currentWandCandidates.filter { it.linkedMemoryId == secondWandMem.id }.map { it.text }
        assertTrue(currentWandTexts.any { it.contains("has been a loyal wand") })

        // 3. Replaced ring NEVER claims "still carries" / "still carrying" / "has held down"
        val replacedRingCandidates = MaruRemembersEngine.buildCandidates(
            ctx = MaruGreetingContext(
                activeHero = witaNow,
                sketchbookMemories = listOf(replacedRingMem, currentRingMem),
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 4L * dayMs
            ),
            hero = witaNow
        )
        val replacedRingTexts = replacedRingCandidates.filter { it.linkedMemoryId == replacedRingMem.id }.map { it.text }
        assertTrue(replacedRingTexts.isNotEmpty())
        assertFalse(replacedRingTexts.any { it.contains("still carries", ignoreCase = true) })
        assertFalse(replacedRingTexts.any { it.contains("still carrying", ignoreCase = true) })
        assertFalse(replacedRingTexts.any { it.contains("has held down", ignoreCase = true) })

        // Currently equipped ring MAY use "still carries" on multi-day return
        val currentRingTexts = replacedRingCandidates.filter { it.linkedMemoryId == currentRingMem.id }.map { it.text }
        assertTrue(currentRingTexts.any { it.contains("still carries") })

        // 4. Uncertain/empty equipment snapshot NEVER claims "still carries" even for the newest ring
        val uncertainCandidates = MaruRemembersEngine.buildCandidates(
            ctx = MaruGreetingContext(
                activeHero = witaWithoutEquipment,
                sketchbookMemories = listOf(currentRingMem),
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 4L * dayMs
            ),
            hero = witaWithoutEquipment
        )
        val uncertainTexts = uncertainCandidates.filter { it.linkedMemoryId == currentRingMem.id }.map { it.text }
        assertTrue(uncertainTexts.isNotEmpty())
        assertFalse(uncertainTexts.any { it.contains("still carries", ignoreCase = true) })
        assertFalse(uncertainTexts.any { it.contains("still carrying", ignoreCase = true) })
        assertFalse(uncertainTexts.any { it.contains("has held down", ignoreCase = true) })

        // 5. Epic relic keepsake uses observed phrasing
        val epicTexts = candidates.filter { it.linkedKeepsakeId == epicKeepsake.id }.map { it.text }
        assertTrue(epicTexts.any { it.contains("first purple relic we saw") })
    }

    @Test
    fun incompleteSnapshotsAndBaselineOnlyImports_neverManufactureFabricatedGearUpgrades() {
        val fullHero = makeDrug(
            equipped = listOf(
                makeItem(GearSlot.HEAD, 1001, "Helm", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.NECK, 1002, "Neck", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.SHOULDERS, 1003, "Shoulders", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.CHEST, 1004, "Chest", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.WAIST, 1005, "Belt", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.LEGS, 1006, "Legs", ItemRarity.RARE, 50, CharacterStats(stamina = 10.0)),
                makeItem(GearSlot.MAIN_HAND, 1007, "Axe", ItemRarity.RARE, 50, CharacterStats(strength = 15.0))
            )
        )
        val partialIncoming = fullHero.copy(
            equippedItems = listOf(
                makeItem(GearSlot.MAIN_HAND, 2007, "Epic Axe", ItemRarity.EPIC, 65, CharacterStats(strength = 25.0))
            )
        )
        val emptyEquipmentHero = fullHero.copy(equippedItems = emptyList())
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)

        // Partial equipment snapshot detector flags both empty and collapsed snapshots
        assertTrue(isPartialEquipmentSnapshot(fullHero, partialIncoming))
        assertTrue(isPartialEquipmentSnapshot(fullHero, emptyEquipmentHero))

        // Baseline-only (previous == null) produces zero memories and zero keepsakes
        val (baselineMems, baselineKs) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = CampfireMemory(fullHero, null, baseEpochMs),
            config = config,
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertTrue(baselineMems.isEmpty())
        assertTrue(baselineKs.isEmpty())

        // Empty prior equipment snapshot produces zero gear memories AND zero false EPIC_GEAR_TOME crossings
        val (emptyPriorMems, emptyPriorKs) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = CampfireMemory(partialIncoming, emptyEquipmentHero, baseEpochMs + dayMs),
            config = config,
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertTrue(emptyPriorMems.isEmpty())
        assertTrue(emptyPriorKs.isEmpty())

        // Missing item stats records scoreDeltaPoints == null honestly instead of fabricating points
        val priorNoStats = makeWita(
            equipped = listOf(
                makeItem(GearSlot.CHEST, 6001, "Old Tunic", ItemRarity.UNCOMMON, 20, CharacterStats())
            )
        )
        val newNoStats = makeWita(
            equipped = listOf(
                makeItem(GearSlot.CHEST, 6002, "New Tunic", ItemRarity.RARE, 25, CharacterStats())
            )
        )
        val (missingStatMems, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = CampfireMemory(newNoStats, priorNoStats, baseEpochMs + 2L * dayMs),
            config = config,
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertEquals(1, missingStatMems.size)
        assertNull(missingStatMems.single().scoreDeltaPoints)
        assertTrue(missingStatMems.single().caption.contains("score unavailable"))
    }

    @Test
    fun activePoiseWeightsUsedWhenRecordingGearDelta_andHistoricalScoreRemainsImmutableAfterWeightChanges() {
        val oldChest = makeItem(
            slot = GearSlot.CHEST,
            itemId = 6320,
            name = "Apprentice Robe",
            rarity = ItemRarity.UNCOMMON,
            itemLevel = 22,
            stats = CharacterStats(intellect = 4.0, spirit = 10.0, stamina = 4.0)
        )
        val newChest = makeItem(
            slot = GearSlot.CHEST,
            itemId = 6324,
            name = "Robes of Arugal",
            rarity = ItemRarity.RARE,
            itemLevel = 29,
            stats = CharacterStats(intellect = 14.0, spirit = 2.0, stamina = 4.0)
        )
        val witaOld = makeWita(level = 28, equipped = listOf(oldChest))
        val witaNew = makeWita(level = 28, equipped = listOf(newChest))
        val memory = CampfireMemory(witaNew, witaOld, baseEpochMs + 20L * dayMs)
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)

        val poisePkgV1 = PoiseWeightPackage(
            addonVersion = "1.4.2",
            defaultsRevision = 1,
            scalesByClass = mapOf(
                WowClass.PRIEST to listOf(
                    PoiseScaleDefinition(
                        wowClass = WowClass.PRIEST,
                        key = "PRIEST_CUSTOM_INT",
                        name = "Wita Int Focus",
                        tab = 3,
                        leveling = true,
                        spell = true,
                        weights = mapOf(
                            "INTELLECT" to 5.0,
                            "SPIRIT" to 0.5,
                            "STAMINA" to 0.2
                        )
                    )
                )
            )
        )
        val selection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "PRIEST_CUSTOM_INT")

        // Compare Poise-enabled recording vs built-in recording
        val (poiseMemories, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memory,
            config = config,
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap(),
            poisePackage = poisePkgV1,
            poiseSelection = selection
        )
        val (builtInMemories, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memory,
            config = config,
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap(),
            poisePackage = null,
            poiseSelection = null
        )

        assertEquals(1, poiseMemories.size)
        val savedPoiseMem = poiseMemories.single()
        val builtInMem = builtInMemories.single()

        val expectedPoiseDelta = GearScore.forRole(
            hero = witaNew,
            config = config,
            role = GearScoreRole.CASTER,
            ranks = emptyMap(),
            talentsAvailable = false,
            poisePackage = poisePkgV1,
            poiseSelection = selection,
            intent = CharacterPlayIntent.SOLO_DAMAGE
        ).compare(oldChest.stats, newChest.stats, currentHit = null, slot = GearSlot.CHEST)!!.sumOf { it.second }

        assertNotNull(savedPoiseMem.scoreDeltaPoints)
        assertEquals(expectedPoiseDelta, savedPoiseMem.scoreDeltaPoints!!, 0.01)
        assertNotEquals(builtInMem.scoreDeltaPoints!!, savedPoiseMem.scoreDeltaPoints!!, 0.5)
        assertEquals("Wita Int Focus", savedPoiseMem.scoreRoleLabel)
        assertEquals("Poise v1.4.2 · Wita Int Focus", savedPoiseMem.scoringContextLabel)
        assertTrue(builtInMem.scoringContextLabel!!.startsWith("Built-in · "))

        // Verify JSON serialization round-trip preserves scoringContextLabel
        val roundTripped = decodeSketchbookMemoryJson(encodeSketchbookMemoryJson(savedPoiseMem))
        assertEquals(savedPoiseMem.scoringContextLabel, roundTripped.scoringContextLabel)
        assertEquals(savedPoiseMem.scoreDeltaPoints!!, roundTripped.scoreDeltaPoints!!, 0.001)

        // Persist in SharedPreferencesPersonalStore, then change Poise weights drastically & switch intent
        val prefsName = "test_poise_immutability_${UUID.randomUUID()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.savePoisePackage(poisePkgV1)
        store.setCharacterPoiseSelection(witaNew.id, selection)
        store.recordSketchbookMemories(poiseMemories)

        val poisePkgV2 = PoiseWeightPackage(
            addonVersion = "2.0.0",
            defaultsRevision = 2,
            scalesByClass = mapOf(
                WowClass.PRIEST to listOf(
                    PoiseScaleDefinition(
                        wowClass = WowClass.PRIEST,
                        key = "PRIEST_CUSTOM_INT",
                        name = "Wita Spirit Shift",
                        tab = 1,
                        leveling = false,
                        spell = true,
                        weights = mapOf(
                            "INTELLECT" to 0.2,
                            "SPIRIT" to 6.0,
                            "STAMINA" to 0.2
                        )
                    )
                )
            )
        )
        store.savePoisePackage(poisePkgV2)
        store.setPlayIntent(witaNew.id, CharacterPlayIntent.HEALING)

        // Reload store and verify the historical memory remained 100% immutable!
        val reloaded = SharedPreferencesPersonalStore(context, prefsName)
        val historical = reloaded.state.value.sketchbookMemories.single()
        assertEquals(expectedPoiseDelta, historical.scoreDeltaPoints!!, 0.01)
        assertEquals("Wita Int Focus", historical.scoreRoleLabel)
        assertEquals("Poise v1.4.2 · Wita Int Focus", historical.scoringContextLabel)
        assertEquals(savedPoiseMem.statBreakdown, historical.statBreakdown)

        File(context.filesDir, "maru_sketchbook_$prefsName.json").delete()
    }

    @Test
    fun sharedHearthKeepsakes_notAttributedToSingleCharacterOrDuplicatedOnSwitch_andLegacyRecordsPreserved() {
        val drug = makeDrug(level = 57)
        val wita = makeWita(level = 28)
        val nowMs = baseEpochMs + 30L * dayMs
        val sevenVisitDays = (0 until 7).map { offset ->
            HearthCompanion.formatUtcDayStamp(nowMs - offset * dayMs)
        }.toSet()

        val sharedKinds = setOf(
            HearthKeepsakeKind.FIRST_LUA_IMPORT,
            HearthKeepsakeKind.FULL_KIT_FRESH,
            HearthKeepsakeKind.HEARTH_STREAK_7D
        )
        sharedKinds.forEach { kind ->
            assertEquals(HearthKeepsakeOwnershipScope.ACCOUNT_SHARED, kind.ownershipScope)
        }
        assertEquals(HearthKeepsakeOwnershipScope.CHARACTER, HearthKeepsakeKind.LEVEL_20_SATCHEL.ownershipScope)
        assertEquals(HearthKeepsakeOwnershipScope.CHARACTER, HearthKeepsakeKind.EPIC_GEAR_TOME.ownershipScope)

        val sharedContext = HearthKeepsakeEvalContext(
            knownRecipeCount = 12,
            hasProfitableCraftVerdict = false,
            verifiedAhDealCount = 0,
            characterGoldCopper = 150L * 10_000L,
            hasSuccessfulLuaImport = true,
            lastCharacterSyncMs = nowMs - 60_000L,
            lastGuildSyncMs = nowMs - 120_000L,
            lastLuaSyncMs = nowMs - 180_000L,
            lastAhSyncMs = nowMs - 240_000L,
            hearthVisitDays = sevenVisitDays
        )

        val store = InMemoryPersonalStore()

        // 1. Evaluate while Drug Freeyth is active
        val earnedWithDrug = HearthCompanion.evaluateCharacterKeepsakes(
            hero = drug,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            existingKeepsakes = store.state.value.hearthKeepsakes,
            nowMs = nowMs,
            context = sharedContext
        )
        store.recordHearthKeepsakes(earnedWithDrug)

        // Shared keepsakes MUST belong to SHARED_HEARTH_OWNER_ID, NOT Drug Freeyth
        sharedKinds.forEach { kind ->
            val records = store.state.value.hearthKeepsakes.values.filter { it.kind == kind }
            assertEquals("Expected single shared keepsake for $kind", 1, records.size)
            assertEquals(HearthCompanion.SHARED_HEARTH_OWNER_ID, records.single().characterId)
            assertEquals(HearthCompanion.SHARED_HEARTH_OWNER_NAME, records.single().characterName)
            assertTrue(records.single().isSharedHearthOwner)
            assertFalse("Shared keepsake story must not stamp Drug's name", records.single().story.contains("Drug"))
        }

        // Character-specific keepsakes belong strictly to Drug Freeyth
        val drugLevel55 = store.state.value.hearthKeepsakes.values.single { it.kind == HearthKeepsakeKind.LEVEL_55_PENNANT }
        assertEquals(drug.id, drugLevel55.characterId)
        val drugAlchemy = store.state.value.hearthKeepsakes.values.single { it.kind == HearthKeepsakeKind.PROF_ALCHEMY_300 }
        assertEquals(drug.id, drugAlchemy.characterId)

        // 2. Switch to Wita and evaluate with the same shared Hearth activity (visit days, Lua, fresh syncs)
        val witaContext = sharedContext.copy(knownRecipeCount = 0, characterGoldCopper = 2L * 10_000L)
        val earnedWithWita = HearthCompanion.evaluateCharacterKeepsakes(
            hero = wita,
            professions = listOf(CharacterProfessionEntry("Tailoring", 160)),
            existingKeepsakes = store.state.value.hearthKeepsakes,
            nowMs = nowMs + 60_000L,
            context = witaContext
        )
        store.recordHearthKeepsakes(earnedWithWita)

        // ZERO shared keepsakes duplicated or attributed onto Wita!
        assertFalse(earnedWithWita.any { it.kind in sharedKinds })
        sharedKinds.forEach { kind ->
            val records = store.state.value.hearthKeepsakes.values.filter { it.kind == kind }
            assertEquals("Switching to Wita must not duplicate $kind", 1, records.size)
            assertEquals(HearthCompanion.SHARED_HEARTH_OWNER_ID, records.single().characterId)
        }

        // Drug Freeyth's and Wita's character-filtered keepsakes stay cleanly isolated
        val allKs = store.state.value.hearthKeepsakes.values.toList()
        val drugOnly = selectRepresentativeKeepsakesByKind(allKs, drug.id, filterByActiveHero = true)
        val witaOnly = selectRepresentativeKeepsakesByKind(allKs, wita.id, filterByActiveHero = true)
        assertTrue(HearthKeepsakeKind.PROF_ALCHEMY_300 in drugOnly)
        assertFalse(HearthKeepsakeKind.PROF_ALCHEMY_300 in witaOnly)
        assertTrue(HearthKeepsakeKind.LEVEL_20_SATCHEL in witaOnly)
        assertFalse(HearthKeepsakeKind.LEVEL_55_PENNANT in witaOnly)
        // Shared keepsakes do NOT inflate either hero's personal character-owned keepsake map
        sharedKinds.forEach { kind ->
            assertFalse(kind in drugOnly)
            assertFalse(kind in witaOnly)
        }

        // 3. Backward compatibility: legacy save with HEARTH_STREAK_7D stamped on Drug Freeyth is preserved untouched
        val legacyStreak = HearthKeepsakeRecord(
            id = HearthCompanion.keepsakeId(HearthKeepsakeKind.HEARTH_STREAK_7D, CampfireMemory.key(drug)),
            kind = HearthKeepsakeKind.HEARTH_STREAK_7D,
            title = HearthKeepsakeKind.HEARTH_STREAK_7D.defaultTitle,
            story = "Visited the Hearth 7 days in a row by Jan 7, 2024.",
            characterId = drug.id,
            characterName = drug.name,
            observedValue = 7,
            earnedAtEpochMs = baseEpochMs + 7L * dayMs,
            isBaselineSighting = true
        )
        val legacyStore = InMemoryPersonalStore()
        legacyStore.recordHearthKeepsakes(listOf(legacyStreak))

        // Re-evaluating for Wita must NOT delete, reassign, or duplicate the legacy streak record
        val afterWitaOnLegacy = HearthCompanion.evaluateCharacterKeepsakes(
            hero = wita,
            existingKeepsakes = legacyStore.state.value.hearthKeepsakes,
            nowMs = nowMs,
            context = HearthKeepsakeEvalContext(hearthVisitDays = sevenVisitDays)
        )
        legacyStore.recordHearthKeepsakes(afterWitaOnLegacy)

        val streakRecords = legacyStore.state.value.hearthKeepsakes.values
            .filter { it.kind == HearthKeepsakeKind.HEARTH_STREAK_7D }
        assertEquals(1, streakRecords.size)
        assertEquals(legacyStreak.id, streakRecords.single().id)
        assertEquals(drug.id, streakRecords.single().characterId)
        assertEquals(legacyStreak.earnedAtEpochMs, streakRecords.single().earnedAtEpochMs)
    }
}
