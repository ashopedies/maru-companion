package com.example

import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.MaruGreetingCatalog
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingMemory
import com.example.data.MaruGreetingSelector
import com.example.data.MaruGreetingTrigger
import com.example.data.MaruRemembersEngine
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyncSourceOutcome
import com.example.data.decodeMaruGreetingMemoryJson
import com.example.data.encodeMaruGreetingMemoryJson
import com.example.data.mergeMaruGreetingMemory
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Focused regression tests for Personal Journey, Phase 2: "Maru Remembers".
 * Uses representative characters Drug Freeyth (Shaman) and Wita (Priest).
 */
@RunWith(RobolectricTestRunner::class)
class MaruRemembersPhase2Test {

    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs
    private val nowMs = 1_735_200_000_000L

    private fun makeItem(
        slot: GearSlot,
        itemId: Int,
        name: String,
        rarity: ItemRarity = ItemRarity.RARE,
        itemLevel: Int = 40
    ) = EquippedSlotItem(
        slot = slot,
        itemId = itemId,
        name = name,
        itemLevel = itemLevel,
        rarity = rarity,
        stats = CharacterStats(stamina = 10.0)
    )

    private fun drugHero(
        level: Int = 57,
        equipped: List<EquippedSlotItem> = listOf(
            makeItem(GearSlot.MAIN_HAND, 19103, "Spinal Reaper", ItemRarity.EPIC, 76),
            makeItem(GearSlot.FEET, 16949, "Greaves of Ten Storms", ItemRarity.EPIC, 76),
            makeItem(GearSlot.FINGER1, 18821, "Quick Strike Ring", ItemRarity.EPIC, 67)
        )
    ) = ForeverCharacter(
        id = "char_drug",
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

    private fun witaHero(
        level: Int = 20,
        equipped: List<EquippedSlotItem> = listOf(
            makeItem(GearSlot.RANGED, 11288, "Greater Magic Wand", ItemRarity.UNCOMMON, 18),
            makeItem(GearSlot.BACK, 6314, "Cape of the Brotherhood", ItemRarity.RARE, 22)
        )
    ) = ForeverCharacter(
        id = "char_wita",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = level,
        averageItemLevel = 20,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = equipped
    )

    private fun gearMem(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        outgoing: EquippedSlotItem?,
        incoming: EquippedSlotItem,
        deltaPoints: Double? = 6.0
    ) = SketchbookMemoryRecord(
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
        scoreDeltaPoints = deltaPoints
    )

    private fun levelMem(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        oldLv: Int,
        newLv: Int,
        milestone: Boolean = newLv in setOf(10, 20, 30, 40, 50, 55, 60)
    ) = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = CampfireMemory.key(hero),
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = observedAtMs,
        kind = SketchbookMemoryKind.LEVEL_UP,
        headline = "${hero.name} reached Level $newLv",
        caption = "Level $oldLv → $newLv",
        oldLevel = oldLv,
        newLevel = newLv,
        isMilestoneCrossing = milestone
    )

    @Test
    fun longServingEquipment_recognizesVerifiedTenure_andIsolatedSwapNeverInfersOwnership() {
        val oldAxe = makeItem(GearSlot.MAIN_HAND, 6975, "Whirlwind Axe", ItemRarity.RARE, 40)
        val newAxe = makeItem(GearSlot.MAIN_HAND, 19103, "Spinal Reaper", ItemRarity.EPIC, 76)
        val oldBoots = makeItem(GearSlot.FEET, 13070, "Sapphiron's Boots", ItemRarity.RARE, 45)
        val newBoots = makeItem(GearSlot.FEET, 16949, "Greaves of Ten Storms", ItemRarity.EPIC, 76)
        val oldRing = makeItem(GearSlot.FINGER1, 10710, "Dragonclaw Ring", ItemRarity.RARE, 38)
        val newRing = makeItem(GearSlot.FINGER1, 18821, "Quick Strike Ring", ItemRarity.EPIC, 67)
        val starterAxe = makeItem(GearSlot.MAIN_HAND, 2488, "Glinting Axe", ItemRarity.UNCOMMON, 20)

        val drug = drugHero(level = 57, equipped = listOf(newAxe, newBoots, newRing))

        // Verified multi-week history for oldAxe (seen 22d earlier) and oldBoots (seen 10d earlier with extra observation)
        val axeEquippedMem = gearMem("mem_axe_in", drug, nowMs - 24L * dayMs, starterAxe, oldAxe)
        val lvGainMem = levelMem("mem_lv_45_51", drug, nowMs - 14L * dayMs, 45, 51, milestone = false)
        val bootsEquippedMem = gearMem("mem_boots_in", drug, nowMs - 12L * dayMs, null, oldBoots)
        val interveningRingMem = gearMem("mem_ring_mid", drug, nowMs - 8L * dayMs, oldRing, newRing)
        val axeReplacedMem = gearMem("mem_axe_out", drug, nowMs - 2L * dayMs, oldAxe, newAxe)
        val bootsReplacedMem = gearMem("mem_boots_out", drug, nowMs - 1L * dayMs, oldBoots, newBoots)

        val allMems = listOf(
            axeEquippedMem,
            lvGainMem,
            bootsEquippedMem,
            interveningRingMem,
            axeReplacedMem,
            bootsReplacedMem
        )

        val axeTenure = MaruRemembersEngine.analyzeEquipmentTenure(axeReplacedMem, oldAxe, allMems)
        assertTrue(axeTenure.isMemorableLongServing)
        assertEquals(6, axeTenure.levelsGainedDuring)

        val bootsTenure = MaruRemembersEngine.analyzeEquipmentTenure(bootsReplacedMem, oldBoots, allMems)
        assertTrue(bootsTenure.isMemorableLongServing)
        assertTrue(bootsTenure.priorObservationCount >= 2)

        // Isolated swap (oldRing had NO prior observation where it was equipped!) must NOT claim long tenure
        val isolatedRingTenure = MaruRemembersEngine.analyzeEquipmentTenure(interveningRingMem, oldRing, allMems)
        assertNull(isolatedRingTenure.firstSeenMs)
        assertFalse(isolatedRingTenure.isMemorableLongServing)

        val candidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = drug,
                sketchbookMemories = allMems,
                nowMs = nowMs,
                visitSeed = "tenure-check"
            ),
            drug
        )

        val axeTexts = candidates.filter { it.linkedMemoryId == axeReplacedMem.id }.map { it.text }
        assertTrue(
            "Expected long-serving weapon reaction in: $axeTexts",
            axeTexts.any { it.contains("Whirlwind Axe") && it.contains("sketches") }
        )

        val bootsTexts = candidates.filter { it.linkedMemoryId == bootsReplacedMem.id }.map { it.text }
        assertTrue(
            "Expected long-serving boots reaction in: $bootsTexts",
            bootsTexts.any { it.contains("Those Sapphiron's Boots appeared in quite a few of my sketches.") }
        )

        // Replaced axe and replaced boots must NEVER be described as still equipped
        val replacedTexts = candidates
            .filter { it.linkedMemoryId == axeEquippedMem.id || it.linkedMemoryId == bootsEquippedMem.id }
            .map { it.text }
        assertFalse(replacedTexts.any { it.contains("still carries", ignoreCase = true) })
        assertFalse(replacedTexts.any { it.contains("still carrying", ignoreCase = true) })
        assertFalse(replacedTexts.any { it.contains("has held down", ignoreCase = true) })

        // Isolated ring replacement must NEVER claim "quite a few of my sketches" or "every scratch"
        val ringTexts = candidates.filter { it.linkedMemoryId == interveningRingMem.id }.map { it.text }
        assertFalse(ringTexts.any { it.contains("every scratch", ignoreCase = true) })
        assertFalse(ringTexts.any { it.contains("quite a few", ignoreCase = true) })
    }

    @Test
    fun witaRepeatWandSwaps_andEqualWarmthForLevel20_plusDrugApproachingAndAt60() {
        val wand1 = makeItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", ItemRarity.UNCOMMON, 10)
        val wand2 = makeItem(GearSlot.RANGED, 11288, "Greater Magic Wand", ItemRarity.UNCOMMON, 18)
        val wand3 = makeItem(GearSlot.RANGED, 15283, "Lunar Wand", ItemRarity.RARE, 28)
        val wita = witaHero(level = 20, equipped = listOf(wand3))

        val witaMems = listOf(
            gearMem("w_wand_1", wita, nowMs - 20L * dayMs, wand1, wand2),
            gearMem("w_wand_2", wita, nowMs - 4L * dayMs, wand2, wand3),
            levelMem("w_lv_20", wita, nowMs - 2L * dayMs, 19, 20, milestone = true)
        )
        val witaCandidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(activeHero = wita, sketchbookMemories = witaMems, nowMs = nowMs),
            wita
        )

        assertTrue(
            witaCandidates.any { it.text == "Another wand, Wita? I'll need a bigger page." }
        )
        assertTrue(
            "Level 20 should get warm milestone phrasing",
            witaCandidates.any { it.text.contains("Twenty was worth a proper page, Wita") }
        )
        // Replaced wand2 must never use present-tense loyalty phrasing
        val oldWandTexts = witaCandidates.filter { it.linkedMemoryId == "w_wand_1" }.map { it.text }
        assertFalse(oldWandTexts.any { it.contains("has been a loyal wand") })

        // Drug Freeyth approaching 60 (lv 57 with verified history)
        val drug57 = drugHero(level = 57)
        val earliestAxe = makeItem(GearSlot.MAIN_HAND, 6975, "Whirlwind Axe", ItemRarity.RARE, 40)
        val drugMems = listOf(
            gearMem("d_axe_early", drug57, nowMs - 30L * dayMs, null, earliestAxe)
        )
        val approachCandidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(activeHero = drug57, sketchbookMemories = drugMems, nowMs = nowMs),
            drug57
        )
        assertTrue(
            "Approaching-60 character should link present anticipation to earliest verified observation",
            approachCandidates.any {
                it.linkedMemoryId == "d_axe_early" &&
                    it.text.contains("Whirlwind Axe") &&
                    it.text.contains("sixty is right around the bend")
            }
        )

        // Drug Freeyth at level 60 receives retrospective anchored in earliest verified memory (never invented lv 1)
        val drug60 = drugHero(level = 60)
        val retroCandidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(activeHero = drug60, sketchbookMemories = drugMems, nowMs = nowMs),
            drug60
        )
        assertTrue(
            retroCandidates.any {
                it.ideaGroup.startsWith("memory.retro.60.") &&
                    it.linkedMemoryId == "d_axe_early" &&
                    it.text.contains("Whirlwind Axe") &&
                    it.text.contains("sixty")
            }
        )
    }

    @Test
    fun sparseHistory_baselineOnly_andMissingEquipment_produceZeroInventedMemories() {
        val drug = drugHero(level = 57, equipped = emptyList())
        val drugKey = CampfireMemory.key(drug)
        val baseline = CharacterHearthBaseline(drugKey, drug.id, nowMs - 20L * dayMs, 57, 57)
        val baselineOnlyKs = listOf(
            HearthKeepsakeRecord(
                id = HearthCompanion.keepsakeId(HearthKeepsakeKind.LEVEL_55_PENNANT, drugKey),
                kind = HearthKeepsakeKind.LEVEL_55_PENNANT,
                title = HearthKeepsakeKind.LEVEL_55_PENNANT.defaultTitle,
                story = "Already 55 when Maru met Drug Freeyth.",
                characterId = drug.id,
                characterName = drug.name,
                earnedAtEpochMs = nowMs - 20L * dayMs,
                isBaselineSighting = true
            )
        )
        val ctx = MaruGreetingContext(
            activeHero = drug,
            hasExistingBaseline = true,
            baseline = baseline,
            sketchbookMemories = emptyList(),
            hearthKeepsakes = baselineOnlyKs,
            nowMs = nowMs,
            previousVisitEpochMs = nowMs - 20L * dayMs,
            visitSeed = "baseline-sparse"
        )
        // Must NEVER invent horizon-60, retrospective, return-page, or keepsake memories without verified history
        assertTrue(MaruRemembersEngine.buildCandidates(ctx, drug).isEmpty())
        assertNull(MaruRemembersEngine.selectQuietMemoryIfEligible(ctx, forceMemoryCadence = true))

        // Falls back cleanly to a warm zero-guilt absence ambient line
        val fallback = MaruGreetingSelector.selectQuietVisit(ctx)
        assertEquals(MaruGreetingTrigger.QUIET_AMBIENT, fallback.trigger)
        assertFalse(fallback.isSilence)
        assertNull(fallback.linkedMemoryId)
        assertNull(fallback.linkedKeepsakeId)
    }

    @Test
    fun absenceReturns_overnightMultiDayAndLong_areWarmZeroGuilt_andPreserveSilenceCadence() {
        // Verify ambient catalog contracts remain strictly intact (20/12 and 13/10)
        assertEquals(20, MaruGreetingCatalog.ambientLines.size)
        assertEquals(13, MaruGreetingCatalog.unchangedSyncLines.size)

        val drug = drugHero(level = 57)
        val oldMem = levelMem("d_lv40", drug, nowMs - 25L * dayMs, 39, 40, milestone = true)

        val overnightAmbient = MaruGreetingSelector.selectQuietAmbient(
            MaruGreetingContext(
                activeHero = drug,
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 20L * hourMs,
                visitSeed = "overnight-return"
            )
        )
        assertEquals(MaruGreetingTrigger.QUIET_AMBIENT, overnightAmbient.trigger)
        assertTrue(
            "Expected overnight absence-return line, got ${overnightAmbient.lineId}",
            overnightAmbient.lineId!!.startsWith("ambient.return.")
        )

        val longAmbient = MaruGreetingSelector.selectQuietAmbient(
            MaruGreetingContext(
                activeHero = drug,
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 21L * dayMs,
                visitSeed = "long-return"
            )
        )
        assertEquals("return_long", longAmbient.ideaGroup)
        assertFalse(longAmbient.text!!.contains("stopped playing", ignoreCase = true))
        assertFalse(longAmbient.text!!.contains("where have you been", ignoreCase = true))

        // Memory-resurfacing return variant appears when saved memories exist
        val returnCandidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = drug,
                sketchbookMemories = listOf(oldMem),
                nowMs = nowMs,
                previousVisitEpochMs = nowMs - 5L * dayMs,
                visitSeed = "mem-return"
            ),
            drug
        )
        assertTrue(
            returnCandidates.any {
                it.linkedMemoryId == oldMem.id &&
                    it.text == "I found an older page in the Sketchbook while you were away."
            }
        )
        assertTrue(
            returnCandidates.any {
                it.linkedMemoryId == oldMem.id &&
                    it.text.contains("Ah, there you are. I've kept your spot warm")
            }
        )

        // Silence cadence is preserved even on a long absence
        val silentCtx = MaruGreetingContext(
            activeHero = drug,
            sketchbookMemories = listOf(oldMem),
            memory = MaruGreetingMemory(quietVisitsSinceSilence = MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE),
            nowMs = nowMs,
            previousVisitEpochMs = nowMs - 20L * dayMs,
            visitSeed = "silence-after-return"
        )
        val silentSel = MaruGreetingSelector.selectQuietVisit(silentCtx)
        assertTrue(silentSel.isSilence)
        assertNull(silentSel.text)
    }

    @Test
    fun eventCooldown_preventsRewordingSameSwap_persistsJson_andIsolatesCharactersAndSharedKeepsakes() {
        val drug = drugHero(level = 57)
        val wita = witaHero(level = 20)
        val axeA = makeItem(GearSlot.MAIN_HAND, 19103, "Spinal Reaper", ItemRarity.EPIC, 76)
        val ringB = makeItem(GearSlot.FINGER1, 18821, "Quick Strike Ring", ItemRarity.EPIC, 67)
        val swapA = gearMem("mem_swap_a", drug, nowMs - 2L * dayMs, null, axeA, deltaPoints = 15.0)
        val swapB = gearMem("mem_swap_b", drug, nowMs - 4L * dayMs, null, ringB, deltaPoints = 4.0)

        // Canonical event key unifies gear_day cluster & individual swap memory
        val dayBucket = swapA.observedAtEpochMs / dayMs
        assertEquals(
            "mem:mem_swap_a",
            MaruRemembersEngine.canonicalEventKeyForLineId("mem.gear_day.$dayBucket.mem_swap_a.v1")
        )
        assertEquals(
            "mem:mem_swap_a",
            MaruRemembersEngine.canonicalEventKeyForLineId("mem.weapon.mem_swap_a.v1")
        )

        // Recording the gear_day cluster line automatically cools down mem_swap_a
        val afterCluster = MaruGreetingMemory().recordShown(
            lineId = "mem.gear_day.$dayBucket.mem_swap_a.v1",
            ideaGroup = "memory.gear_day.$dayBucket",
            isSilence = false,
            epochMs = nowMs
        )
        assertTrue("mem:mem_swap_a" in afterCluster.recentEventKeys)

        val nextSel = MaruRemembersEngine.selectQuietMemoryIfEligible(
            MaruGreetingContext(
                activeHero = drug,
                sketchbookMemories = listOf(swapA, swapB),
                memory = afterCluster,
                nowMs = nowMs + hourMs,
                visitSeed = "after-cluster"
            ),
            forceMemoryCadence = true
        )
        assertNotNull(nextSel)
        assertNotEquals(
            "Maru must not immediately reword the same underlying swapA event",
            "mem_swap_a",
            nextSel!!.linkedMemoryId
        )

        // JSON encode/decode and merge preserve recentEventKeys
        val decoded = decodeMaruGreetingMemoryJson(encodeMaruGreetingMemoryJson(afterCluster))
        assertEquals(afterCluster.recentEventKeys, decoded.recentEventKeys)
        val merged = mergeMaruGreetingMemory(
            afterCluster,
            MaruGreetingMemory(recentEventKeys = listOf("mem:mem_swap_b"))
        )
        assertTrue("mem:mem_swap_a" in merged.recentEventKeys)
        assertTrue("mem:mem_swap_b" in merged.recentEventKeys)

        // Shared Hearth keepsake stays neutral and never attributes to Wita or Drug Freeyth
        val sharedLuaKs = HearthKeepsakeRecord(
            id = HearthCompanion.keepsakeId(HearthKeepsakeKind.FIRST_LUA_IMPORT, HearthCompanion.SHARED_HEARTH_OWNER_ID),
            kind = HearthKeepsakeKind.FIRST_LUA_IMPORT,
            title = HearthKeepsakeKind.FIRST_LUA_IMPORT.defaultTitle,
            story = "First addon import recorded for the Shared Hearth.",
            characterId = HearthCompanion.SHARED_HEARTH_OWNER_ID,
            characterName = HearthCompanion.SHARED_HEARTH_OWNER_NAME,
            earnedAtEpochMs = nowMs - 5L * dayMs,
            isBaselineSighting = false
        )
        val witaMem = levelMem("w_lv_20", wita, nowMs - 2L * dayMs, 19, 20, milestone = true)
        val witaCandidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = wita,
                sketchbookMemories = listOf(witaMem),
                hearthKeepsakes = listOf(sharedLuaKs),
                nowMs = nowMs
            ),
            wita
        )
        val sharedCand = witaCandidates.firstOrNull { it.linkedKeepsakeId == sharedLuaKs.id }
        assertNotNull(sharedCand)
        assertTrue(sharedCand!!.text.contains("Shared Hearth"))
        assertFalse(sharedCand.text.contains("Wita"))
        assertFalse(sharedCand.text.contains("Drug"))

        // Sync error takes precedence over reminiscence
        assertNull(
            MaruRemembersEngine.selectQuietMemoryIfEligible(
                MaruGreetingContext(
                    activeHero = drug,
                    armoryOutcome = SyncSourceOutcome.FAILED,
                    sketchbookMemories = listOf(swapA),
                    nowMs = nowMs,
                    visitSeed = "err-visit"
                ),
                forceMemoryCadence = true
            )
        )

        // Deterministic stability across recompositions with the same visitSeed
        val stableCtx = MaruGreetingContext(
            activeHero = wita,
            sketchbookMemories = listOf(witaMem),
            hearthKeepsakes = listOf(sharedLuaKs),
            nowMs = nowMs,
            visitSeed = "stable-recomp-seed"
        )
        val sel1 = MaruRemembersEngine.selectQuietMemoryIfEligible(stableCtx, forceMemoryCadence = true)
        val sel2 = MaruRemembersEngine.selectQuietMemoryIfEligible(stableCtx, forceMemoryCadence = true)
        assertEquals(sel1, sel2)
    }
}
