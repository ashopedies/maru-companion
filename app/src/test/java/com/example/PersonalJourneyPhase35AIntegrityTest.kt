package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CharacterStoryChapterKind
import com.example.data.CharacterStoryMomentKind
import com.example.data.CharacterStoryResolver
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.KeepsakeHistoryOrigin
import com.example.data.PersonalJourneyResolver
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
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
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class PersonalJourneyPhase35AIntegrityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    // Dec 9, 2026 12:00 UTC
    private val dec9Ms = 1_796_817_600_000L
    private val dayMs = 24L * 3_600_000L

    private fun heroDrug(level: Int = 58) = ForeverCharacter(
        id = "hero_drug",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun heroSamsara(level: Int = 20) = ForeverCharacter(
        id = "hero_samsara",
        name = "Samsara Codependent",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.WARLOCK,
        spec = "Affliction",
        level = level,
        averageItemLevel = 19,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun heroWita(level: Int = 20) = ForeverCharacter(
        id = "hero_wita",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = level,
        averageItemLevel = 18,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun heroDebbie(level: Int = 12) = ForeverCharacter(
        id = "hero_debbie",
        name = "Debbie",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = level,
        averageItemLevel = 11,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun gearMemory(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        slot: GearSlot,
        incoming: EquippedSlotItem,
        outgoing: EquippedSlotItem?,
        deltaPoints: Double? = 4.5
    ) = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = CampfireMemory.key(hero),
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = observedAtMs,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "${hero.name} equipped ${incoming.name}",
        caption = outgoing?.let { "Replaced ${it.name}" } ?: "Filled empty ${slot.label} slot",
        incomingItem = incoming,
        outgoingItem = outgoing,
        scoreRoleLabel = "${hero.spec} ${hero.wowClass.displayName}",
        scoreDeltaPoints = deltaPoints
    )

    @Test
    fun drugFreeyth_firstObservedAt52_lateLevel55Baseline_then58_preservesHistoricalHonestyAndChronology() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val dec10Ms = dec9Ms + dayMs
        val dec13Ms = dec9Ms + 4L * dayMs
        val dec14Ms = dec9Ms + 5L * dayMs

        val baseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = dec9Ms,
            firstSeenLevel = 52,
            lastObservedLevel = 58,
            firstSeenProfessionSkills = mapOf("Alchemy" to 215, "Fishing" to 266),
            lastObservedProfessionSkills = mapOf("Alchemy" to 300, "Fishing" to 267)
        )

        val keepsakes = listOf(
            HearthKeepsakeRecord("kd10", HearthKeepsakeKind.LEVEL_10_SIGNPOST, HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            HearthKeepsakeRecord("kd20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            HearthKeepsakeRecord("kd30", HearthKeepsakeKind.LEVEL_30_LANTERN, HearthKeepsakeKind.LEVEL_30_LANTERN.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            HearthKeepsakeRecord("kd40", HearthKeepsakeKind.LEVEL_40_BRIDLE, HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            HearthKeepsakeRecord("kd50", HearthKeepsakeKind.LEVEL_50_ASTROLABE, HearthKeepsakeKind.LEVEL_50_ASTROLABE.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            // Real-world legacy bug case: Level 55 marked isBaselineSighting = true on Dec 10 even though Drug was first met at 52 on Dec 9
            HearthKeepsakeRecord("kd55", HearthKeepsakeKind.LEVEL_55_PENNANT, HearthKeepsakeKind.LEVEL_55_PENNANT.defaultTitle, "Noted at 55", drug.id, drug.name, observedValue = 55, earnedAtEpochMs = dec10Ms, isBaselineSighting = true)
        )

        val memories = listOf(
            gearMemory(
                id = "drug_dec9_ring",
                hero = drug,
                observedAtMs = dec9Ms + 3_600_000L,
                slot = GearSlot.FINGER1,
                incoming = EquippedSlotItem(GearSlot.FINGER1, 17713, "Blackstone Ring", 54, ItemRarity.RARE),
                outgoing = EquippedSlotItem(GearSlot.FINGER1, 11815, "Plain Silver Ring", 48, ItemRarity.UNCOMMON),
                deltaPoints = 8.4
            ),
            SketchbookMemoryRecord(
                id = "drug_dec10_vault",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = dec10Ms + 1_000L,
                kind = SketchbookMemoryKind.BANK_INSIGHT,
                headline = "Drug updated personal vault reagents",
                caption = "35 reagent types scanned"
            ),
            SketchbookMemoryRecord(
                id = "drug_dec10_fish",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = dec10Ms + 2_000L,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 266 → 267",
                professionName = "Fishing",
                oldSkill = 266,
                newSkill = 267,
                isMilestoneCrossing = false
            ),
            SketchbookMemoryRecord(
                id = "drug_dec13_alch",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = dec13Ms,
                kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
                headline = "Drug mastered Alchemy",
                caption = "Alchemy 225 → 300",
                professionName = "Alchemy",
                oldSkill = 225,
                newSkill = 300,
                isMilestoneCrossing = true
            ),
            SketchbookMemoryRecord(
                id = "drug_dec14_lv58",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = dec14Ms,
                kind = SketchbookMemoryKind.LEVEL_UP,
                headline = "Drug reached level 58",
                caption = "Level 55 → 58",
                oldLevel = 55,
                newLevel = 58,
                isMilestoneCrossing = false
            )
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = mapOf(drugKey to baseline),
            memories = memories,
            keepsakes = keepsakes,
            nowMs = dec14Ms + dayMs
        )

        // Chapters stay strictly chronological without pulling Dec 13 Alchemy before Dec 9 gear
        assertEquals(
            listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET, CharacterStoryChapterKind.THE_ROAD_TO_SIXTY),
            timeline.chapters.map { it.kind }
        )

        val firstMetEntries = timeline.chapters[0].entries
        assertEquals(2, firstMetEntries.size)
        assertEquals("First met Drug Freeyth at level 52", firstMetEntries[0].title)
        assertEquals("Already had some road under those boots when we met.", firstMetEntries[0].maruNote)
        assertEquals(CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS, firstMetEntries[1].kind)
        assertEquals("Level 10–50 milestones.", firstMetEntries[1].subtitle)
        assertFalse("Level 55 must NOT be listed as achieved before meeting at level 52", firstMetEntries[1].subtitle.contains("55"))

        val roadChapter = timeline.chapters[1]
        assertEquals("Almost sixty, Drug. I'm sharpening a pencil for the big page.", roadChapter.maruReflection)

        // Vault scan and Fishing 266 -> 267 must be excluded from Story
        val allEntries = timeline.chapters.flatMap { it.entries }
        assertFalse(allEntries.any { it.primaryMemoryId == "drug_dec10_vault" })
        assertFalse(allEntries.any { it.primaryMemoryId == "drug_dec10_fish" })

        // Level 55 late baseline must appear as UNCERTAIN_MILESTONE in THE_ROAD_TO_SIXTY on Dec 10
        val lv55Entry = roadChapter.entries.firstOrNull { it.linkedKeepsake?.id == "kd55" }
        assertNotNull(lv55Entry)
        assertEquals(CharacterStoryMomentKind.UNCERTAIN_MILESTONE, lv55Entry!!.kind)
        assertTrue(lv55Entry.isUncertainDate)
        assertFalse(lv55Entry.isPriorToFirstMeeting)
        assertEquals("Passed level 55", lv55Entry.title)
        assertTrue(lv55Entry.dateLabel.startsWith("Noted "))

        // Strictly monotonic chronological ordering across ALL chapters (regression for Dec 9 -> Dec 10 -> Dec 13 -> Dec 9)
        val timestamps = allEntries.map { it.observedAtEpochMs }
        assertTrue(
            "Story entries across all chapters must be chronologically non-decreasing, got $timestamps",
            timestamps.zipWithNext().all { (a, b) -> a <= b }
        )

        // Going forward: passing previousLevel = 52 when Drug reaches 55 marks LEVEL_55_PENNANT as witnessed (isBaselineSighting = false)
        val newlyEarned = HearthCompanion.evaluateCharacterKeepsakes(
            hero = heroDrug(level = 55),
            existingKeepsakes = keepsakes.filter { it.id != "kd55" }.associateBy { it.id },
            previousLevel = 52,
            nowMs = dec10Ms
        )
        val freshLv55 = newlyEarned.firstOrNull { it.kind == HearthKeepsakeKind.LEVEL_55_PENNANT }
        assertNotNull(freshLv55)
        assertFalse("Crossing 52 -> 55 must record isBaselineSighting = false", freshLv55!!.isBaselineSighting)
    }

    @Test
    fun lateBaselineProfessionAndEpicKeepsakes_classifyAsUncertainNeverPrior() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val baseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = dec9Ms,
            firstSeenLevel = 52,
            lastObservedLevel = 58,
            firstSeenProfessionSkills = mapOf("Alchemy" to 220)
        )
        val lateAlchemy = HearthKeepsakeRecord(
            id = "ks_alch_late",
            kind = HearthKeepsakeKind.PROF_ALCHEMY_300,
            title = HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle,
            story = "Noted Alchemy 300",
            characterId = drug.id,
            characterName = drug.name,
            professionName = "Alchemy",
            observedValue = 300,
            earnedAtEpochMs = dec9Ms + 3L * dayMs,
            isBaselineSighting = true
        )
        val lateEpic = HearthKeepsakeRecord(
            id = "ks_epic_late",
            kind = HearthKeepsakeKind.EPIC_GEAR_TOME,
            title = HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle,
            story = "Noted epic gear",
            characterId = drug.id,
            characterName = drug.name,
            observedValue = 1,
            earnedAtEpochMs = dec9Ms + 4L * dayMs,
            isBaselineSighting = true
        )

        assertEquals(
            KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN,
            CharacterStoryResolver.classifyKeepsakeHistory(lateAlchemy, 52, dec9Ms, baseline)
        )
        assertEquals(
            KeepsakeHistoryOrigin.DISCOVERED_LATER_UNCERTAIN,
            CharacterStoryResolver.classifyKeepsakeHistory(lateEpic, 52, dec9Ms, baseline)
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = mapOf(drugKey to baseline),
            keepsakes = listOf(lateAlchemy, lateEpic),
            nowMs = dec9Ms + 5L * dayMs
        )

        val firstMetEntries = timeline.chapters.first { it.kind == CharacterStoryChapterKind.WHEN_WE_FIRST_MET }.entries
        assertFalse(firstMetEntries.any { it.kind == CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS })

        val uncertainEntries = timeline.chapters.flatMap { it.entries }
            .filter { it.kind == CharacterStoryMomentKind.UNCERTAIN_MILESTONE }
        assertEquals(2, uncertainEntries.size)
        assertTrue(uncertainEntries.all { it.isUncertainDate && !it.isPriorToFirstMeeting })
        assertTrue(uncertainEntries.any { it.title == "Alchemy at 300" })
        assertTrue(uncertainEntries.any { it.title == "Wearing Epic gear" })
    }

    @Test
    fun samsaraCodependent_level11To20_sixItemSwap_collapsesCleanlyExpandsAndOpensExactComparison() {
        val samsara = heroSamsara(level = 20)
        val samKey = CampfireMemory.key(samsara)
        val swapTs = dec9Ms + 4L * dayMs

        val swaps = listOf(
            Triple(GearSlot.CHEST, EquippedSlotItem(GearSlot.CHEST, 2585, "Robe of Power", 22, ItemRarity.RARE, stats = CharacterStats(intellect = 6.0)), EquippedSlotItem(GearSlot.CHEST, 1419, "Worn Cloth Robe", 11, ItemRarity.COMMON)),
            Triple(GearSlot.FEET, EquippedSlotItem(GearSlot.FEET, 4320, "Spidersilk Boots", 20, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 4.0)), EquippedSlotItem(GearSlot.FEET, 1420, "Tattered Sandals", 10, ItemRarity.COMMON)),
            Triple(GearSlot.HANDS, EquippedSlotItem(GearSlot.HANDS, 4319, "Phoenix Gloves", 20, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 3.0)), EquippedSlotItem(GearSlot.HANDS, 1421, "Frayed Gloves", 10, ItemRarity.COMMON)),
            Triple(GearSlot.WAIST, EquippedSlotItem(GearSlot.WAIST, 4329, "Star Belt", 20, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 3.0)), EquippedSlotItem(GearSlot.WAIST, 1422, "Rope Cord", 10, ItemRarity.COMMON)),
            Triple(GearSlot.SHOULDERS, EquippedSlotItem(GearSlot.SHOULDERS, 4197, "Berylline Pads", 21, ItemRarity.RARE, stats = CharacterStats(intellect = 5.0)), EquippedSlotItem(GearSlot.SHOULDERS, 1423, "Linen Mantle", 12, ItemRarity.COMMON)),
            Triple(GearSlot.RANGED, EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 2.0)), EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON))
        ).mapIndexed { idx, (slot, inc, out) ->
            gearMemory(
                id = "sam_swap_${idx + 1}",
                hero = samsara,
                observedAtMs = swapTs + idx * 5_000L,
                slot = slot,
                incoming = inc,
                outgoing = out,
                deltaPoints = (10.0 - idx)
            )
        }
        val lv20Mem = SketchbookMemoryRecord(
            id = "sam_lv20",
            characterId = samsara.id,
            characterKey = samKey,
            characterName = samsara.name,
            wowClass = samsara.wowClass,
            observedAtEpochMs = dec9Ms + 5L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Samsara reached level 20",
            caption = "Level 11 → 20",
            oldLevel = 11,
            newLevel = 20,
            isMilestoneCrossing = true
        )
        val baselines = mapOf(
            samKey to CharacterHearthBaseline(samKey, samsara.id, dec9Ms, 11, 20)
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = samsara,
            filterByActiveHero = true,
            baselines = baselines,
            memories = swaps + lv20Mem,
            nowMs = dec9Ms + 6L * dayMs
        )

        val bundle = timeline.chapters
            .flatMap { it.entries }
            .firstOrNull { it.kind == CharacterStoryMomentKind.SYNC_GEAR_BUNDLE }
        assertNotNull(bundle)
        assertEquals("Fresh kit across 6 slots", bundle!!.title)
        assertEquals(6, bundle.groupedGearMemories.size)
        assertTrue(bundle.subtitle.contains("+4 more"))
        assertFalse("Must not use technical 'Busy gear session' wording", bundle.title.contains("Busy gear session", ignoreCase = true))
        assertFalse("Maru reflection must not repeat the slot count", bundle.maruNote?.contains("6") == true)

        var inspectedSheet: MaruItemSheetData? = null
        var inspectedMem: SketchbookMemoryRecord? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = samsara.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = swaps + lv20Mem,
                    activeCharacter = samsara,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = dec9Ms + 6L * dayMs,
                    reducedMotion = true,
                    onInspectGearSketch = { inspectedSheet = it },
                    onInspectGearSketchMemory = { mem, sheet ->
                        inspectedMem = mem
                        inspectedSheet = sheet
                    },
                    characterHearthBaselines = baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_story_mode_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey(bundle.id)

        // Collapsed by default: individual item rows are hidden until expanded
        composeRule.onAllNodesWithTag("sketchbook_story_bundle_item_sam_swap_5", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_story_bundle_toggle_${bundle.id}", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Inspect all 6 items", substring = true)
            .performClick()
        composeRule.waitForIdle()

        // Expanded: every swapped item is reachable and opens its exact historical comparison
        composeRule.onNodeWithTag("sketchbook_story_bundle_item_sam_swap_5", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertEquals("sam_swap_5", inspectedMem?.id)
        assertNotNull(inspectedSheet)
        assertEquals("Berylline Pads", inspectedSheet!!.swapComparison!!.candidateName)
        assertEquals("Linen Mantle", inspectedSheet!!.swapComparison!!.replacedName)
        assertEquals(6.0, inspectedSheet!!.swapComparison!!.deltaPoints!!, 0.001)

        // Collapsing back hides individual rows cleanly
        composeRule.onNodeWithTag("sketchbook_story_bundle_toggle_${bundle.id}", useUnmergedTree = true)
            .assertTextContains("Hide items", substring = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("sketchbook_story_bundle_item_sam_swap_5", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun wita_firstObservedAt20WithSparseHistory_readsWarmlyWithNoTechnicalCopyOrEmptyChapters() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val baselines = mapOf(
            witaKey to CharacterHearthBaseline(witaKey, wita.id, dec9Ms, 20, 20)
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kw10", HearthKeepsakeKind.LEVEL_10_SIGNPOST, HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle, "Noted at 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = dec9Ms, isBaselineSighting = true),
            HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Noted at 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = dec9Ms, isBaselineSighting = true)
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = baselines,
            memories = emptyList(),
            keepsakes = keepsakes,
            nowMs = dec9Ms + dayMs
        )

        assertEquals(listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET), timeline.chapters.map { it.kind })
        val entries = timeline.chapters.first().entries
        assertEquals(2, entries.size)
        assertEquals("First met Wita at level 20", entries[0].title)
        assertEquals("Shadow Priest", entries[0].subtitle)
        assertEquals("Level 10–20 milestones.", entries[1].subtitle)

        val allCopy = buildString {
            appendLine(timeline.headline)
            appendLine(timeline.introLine)
            timeline.chapters.forEach { ch ->
                appendLine(ch.title)
                appendLine(ch.subtitle)
                appendLine(ch.maruReflection.orEmpty())
                ch.entries.forEach { e ->
                    appendLine(e.title)
                    appendLine(e.subtitle)
                    appendLine(e.maruNote.orEmpty())
                }
            }
        }
        assertFalse(allCopy.contains("First recorded campfire snapshot", ignoreCase = true))
        assertFalse(allCopy.contains("drawn strictly from what Maru has observed", ignoreCase = true))
        assertFalse(allCopy.contains("Baseline", ignoreCase = true))
    }

    @Test
    fun debbie_firstObservedAt12WithSeveralProfessionImprovements_accumulatesGainsAndUsesTradeChapterChronologically() {
        val debbie = heroDebbie(level = 12)
        val debKey = CampfireMemory.key(debbie)
        val baselines = mapOf(
            debKey to CharacterHearthBaseline(
                characterKey = debKey,
                characterId = debbie.id,
                firstSeenEpochMs = dec9Ms,
                firstSeenLevel = 12,
                lastObservedLevel = 12,
                firstSeenProfessionSkills = mapOf("Tailoring" to 12, "Fishing" to 266)
            )
        )
        val memories = listOf(
            SketchbookMemoryRecord("deb_t1", debbie.id, debKey, debbie.name, debbie.wowClass, dec9Ms + dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Tailoring +7", "Tailoring 12 → 19", professionName = "Tailoring", oldSkill = 12, newSkill = 19),
            SketchbookMemoryRecord("deb_fish_tiny", debbie.id, debKey, debbie.name, debbie.wowClass, dec9Ms + dayMs + 5_000L, SketchbookMemoryKind.PROFESSION_GAIN, "Fishing +1", "Fishing 266 → 267", professionName = "Fishing", oldSkill = 266, newSkill = 267),
            SketchbookMemoryRecord("deb_t2", debbie.id, debKey, debbie.name, debbie.wowClass, dec9Ms + 2L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Tailoring +6", "Tailoring 19 → 25", professionName = "Tailoring", oldSkill = 19, newSkill = 25),
            SketchbookMemoryRecord("deb_t3", debbie.id, debKey, debbie.name, debbie.wowClass, dec9Ms + 3L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Tailoring +6", "Tailoring 25 → 31", professionName = "Tailoring", oldSkill = 25, newSkill = 31),
            SketchbookMemoryRecord("deb_t4", debbie.id, debKey, debbie.name, debbie.wowClass, dec9Ms + 4L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Tailoring +7", "Tailoring 31 → 38", professionName = "Tailoring", oldSkill = 31, newSkill = 38)
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = debbie,
            filterByActiveHero = true,
            baselines = baselines,
            memories = memories,
            nowMs = dec9Ms + 5L * dayMs
        )

        assertEquals(
            listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET, CharacterStoryChapterKind.LEARNING_A_TRADE),
            timeline.chapters.map { it.kind }
        )
        val tradeEntries = timeline.chapters[1].entries
        assertEquals(1, tradeEntries.size)
        assertEquals("Tailoring 12 → 38", tradeEntries[0].title)
        assertEquals("Up 26 points across 4 sessions.", tradeEntries[0].subtitle)
        assertEquals("deb_t4", tradeEntries[0].primaryMemoryId)
        assertEquals(4, tradeEntries[0].groupedMemoryIds.size)

        val allTimestamps = timeline.chapters.flatMap { it.entries }.map { it.observedAtEpochMs }
        assertTrue(allTimestamps.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test
    fun routineScansAndTechnicalKeepsakes_excludedFromStory_butPreservedInAllPagesAndArchive() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, dec9Ms, 52, 58)
        )
        val bankScan = SketchbookMemoryRecord(
            id = "drug_vault_scan",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = dec9Ms + 2L * dayMs,
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Drug updated personal vault reagents – 35 reagent types scanned",
            caption = "SavedVariables import synced 35 reagent stacks"
        )
        val friendPaired = SketchbookMemoryRecord(
            id = "drug_friend_paired",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = dec9Ms + dayMs,
            kind = SketchbookMemoryKind.FRIEND_PAIRED,
            headline = "Paired with Wita",
            caption = "Guild companion linked"
        )
        val excludedKeepsakes = listOf(
            HearthKeepsakeKind.FIRST_LUA_IMPORT,
            HearthKeepsakeKind.FULL_KIT_FRESH,
            HearthKeepsakeKind.HEARTH_STREAK_7D,
            HearthKeepsakeKind.FIRST_VERIFIED_AH_DEAL,
            HearthKeepsakeKind.COFFERS_100G,
            HearthKeepsakeKind.CRAFT_TRACKER_FIRST,
            HearthKeepsakeKind.RECIPE_COLLECTOR_10
        ).mapIndexed { idx, kind ->
            HearthKeepsakeRecord(
                id = "ks_excl_$idx",
                kind = kind,
                title = kind.defaultTitle,
                story = kind.unlockRequirement,
                characterId = drug.id,
                characterName = drug.name,
                earnedAtEpochMs = dec9Ms + (idx + 1) * 3_600_000L,
                isBaselineSighting = false
            )
        }

        // Domain curation check
        assertFalse(CharacterStoryResolver.isStoryEligibleMemory(bankScan))
        assertFalse(CharacterStoryResolver.isStoryEligibleMemory(friendPaired))
        assertTrue(excludedKeepsakes.none { CharacterStoryResolver.isStoryEligibleKeepsake(it) })

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(bankScan, friendPaired),
            keepsakes = excludedKeepsakes,
            nowMs = dec9Ms + 3L * dayMs
        )
        assertEquals(listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET), timeline.chapters.map { it.kind })
        assertEquals(1, timeline.totalEntryCount)

        // PersonalJourneySummary recent progression line must also ignore routine bank scans
        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(bankScan),
            keepsakes = excludedKeepsakes,
            nowMs = dec9Ms + 3L * dayMs
        )
        assertFalse(summary.recentProgressionLine?.contains("vault reagents", ignoreCase = true) == true)

        // UI check: excluded in Story mode, still preserved and visible in All pages archive!
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drug.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(bankScan, friendPaired),
                    activeCharacter = drug,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = dec9Ms + 3L * dayMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = excludedKeepsakes,
                    characterHearthBaselines = baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Switch to Story mode -> vault scan absent
        composeRule.onNodeWithTag("sketchbook_story_mode_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("maru_sketchbook_sheet")) and hasText("vault reagents", substring = true, ignoreCase = true),
            useUnmergedTree = true
        ).assertCountEquals(0)

        // Switch to All pages -> vault scan intact in archive!
        composeRule.onNodeWithTag("sketchbook_view_mode_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("index_drug_vault_scan")
        composeRule.onNodeWithTag("sketchbook_index_drug_vault_scan", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("vault reagents", substring = true, ignoreCase = true)
    }

    @Test
    fun professionCuration_omitsIsolatedMinorTick_keepsSteadyRunAndTierCrossings() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, dec9Ms, 52, 58)
        )

        // 1. Isolated +1 Fishing tick alone produces NO empty chapter
        val tinyOnly = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(
                SketchbookMemoryRecord("fish_1", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Fishing +1", "Fishing 266 → 267", professionName = "Fishing", oldSkill = 266, newSkill = 267)
            ),
            nowMs = dec9Ms + 2L * dayMs
        )
        assertEquals(listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET), tinyOnly.chapters.map { it.kind })

        // 2. Single +12 jump, 3 steady sessions totaling +6, and a 225 tier crossing are all curated cleanly
        val mixedMemories = listOf(
            SketchbookMemoryRecord("herb_jump", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Herbalism +12", "Herbalism 100 → 112", professionName = "Herbalism", oldSkill = 100, newSkill = 112),
            SketchbookMemoryRecord("cook_1", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + 2L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Cooking +2", "Cooking 40 → 42", professionName = "Cooking", oldSkill = 40, newSkill = 42),
            SketchbookMemoryRecord("cook_2", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + 3L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Cooking +2", "Cooking 42 → 44", professionName = "Cooking", oldSkill = 42, newSkill = 44),
            SketchbookMemoryRecord("cook_3", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + 4L * dayMs, SketchbookMemoryKind.PROFESSION_GAIN, "Cooking +2", "Cooking 44 → 46", professionName = "Cooking", oldSkill = 44, newSkill = 46),
            SketchbookMemoryRecord("alch_225", drug.id, drugKey, drug.name, drug.wowClass, dec9Ms + 5L * dayMs, SketchbookMemoryKind.PROFESSION_MILESTONE, "Alchemy 225", "Alchemy 220 → 226", professionName = "Alchemy", oldSkill = 220, newSkill = 226, isMilestoneCrossing = true)
        )
        val curated = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = mixedMemories,
            nowMs = dec9Ms + 6L * dayMs
        )
        val profEntries = curated.chapters.flatMap { it.entries }
            .filter { it.kind == CharacterStoryMomentKind.PROFESSION_MILESTONE }
        assertEquals(3, profEntries.size)
        assertTrue(profEntries.any { it.title == "Herbalism 100 → 112" })
        assertTrue(profEntries.any { it.title == "Cooking 40 → 46" && it.subtitle.contains("3 sessions") })
        assertTrue(profEntries.any { it.title == "Alchemy reached 226" && it.isMemorableHighlight })
    }

    @Test
    fun repeatedImportsAndCharacterSeparation_remainDeterministicAndIsolated() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val samsara = heroSamsara(level = 20)
        val samKey = CampfireMemory.key(samsara)

        val drugGear = gearMemory(
            id = "drug_axe_1",
            hero = drug,
            observedAtMs = dec9Ms + dayMs,
            slot = GearSlot.MAIN_HAND,
            incoming = EquippedSlotItem(GearSlot.MAIN_HAND, 19106, "Ice Barbed Spear", 58, ItemRarity.RARE),
            outgoing = EquippedSlotItem(GearSlot.MAIN_HAND, 6975, "Whirlwind Axe", 40, ItemRarity.RARE),
            deltaPoints = 14.0
        )
        val drugGearDuplicateImport = drugGear.copy(id = "drug_axe_1_reimport")
        val samsaraGear = gearMemory(
            id = "sam_wand_1",
            hero = samsara,
            observedAtMs = dec9Ms + 2L * dayMs,
            slot = GearSlot.RANGED,
            incoming = EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON),
            outgoing = null,
            deltaPoints = 5.0
        )

        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, dec9Ms, 52, 58),
            samKey to CharacterHearthBaseline(samKey, samsara.id, dec9Ms, 11, 20)
        )

        val drugTimeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(drugGear, drugGearDuplicateImport, samsaraGear),
            nowMs = dec9Ms + 3L * dayMs
        )
        val drugEntries = drugTimeline.chapters.flatMap { it.entries }
        assertEquals(2, drugEntries.size) // First met + deduplicated Ice Barbed Spear
        assertFalse(drugEntries.any { it.characterId == samsara.id })

        val samTimeline = CharacterStoryResolver.resolve(
            activeCharacter = samsara,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(drugGear, drugGearDuplicateImport, samsaraGear),
            nowMs = dec9Ms + 3L * dayMs
        )
        val samEntries = samTimeline.chapters.flatMap { it.entries }
        assertEquals(2, samEntries.size) // First met + Samsara's wand
        assertFalse(samEntries.any { it.characterId == drug.id })
    }
}
