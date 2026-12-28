package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttuneSnapshot
import com.example.data.AttuneToonRecord
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CharacterStoryChapterKind
import com.example.data.CharacterStoryMomentKind
import com.example.data.CharacterStoryResolver
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.PersonalJourneyResolver
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterProfessionEntry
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
import com.example.ui.components.formatSketchbookMemoryPresentation
import com.example.ui.components.keepsakeEarnedMetaLine
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class PersonalJourneyPhase3StoryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_766_188_800_000L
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
        averageItemLevel = if (level >= 60) 62 else 55,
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
        averageItemLevel = 19,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun gearMemory(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        slot: GearSlot,
        incoming: EquippedSlotItem,
        outgoing: EquippedSlotItem?,
        roleLabel: String = "Shadow Priest",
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
        scoreRoleLabel = roleLabel,
        scoreDeltaPoints = deltaPoints
    )

    @Test
    fun newlyImportedHighLevelCharacter_storySeparatesPriorAchievements_omitsEmptyChapters_andNeverUsesBaselineWord() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val firstSeenMs = anchorMs - 2L * dayMs
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(
                characterKey = drugKey,
                characterId = drug.id,
                firstSeenEpochMs = firstSeenMs,
                firstSeenLevel = 58,
                lastObservedLevel = 58
            )
        )
        val priorKeepsakes = listOf(
            HearthKeepsakeRecord("kd10", HearthKeepsakeKind.LEVEL_10_SIGNPOST, HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle, "Noted at 58", drug.id, drug.name, observedValue = 58, earnedAtEpochMs = firstSeenMs, isBaselineSighting = true),
            HearthKeepsakeRecord("kd40", HearthKeepsakeKind.LEVEL_40_BRIDLE, HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle, "Noted at 58", drug.id, drug.name, observedValue = 58, earnedAtEpochMs = firstSeenMs, isBaselineSighting = true),
            HearthKeepsakeRecord("kd55", HearthKeepsakeKind.LEVEL_55_PENNANT, HearthKeepsakeKind.LEVEL_55_PENNANT.defaultTitle, "Noted at 58", drug.id, drug.name, observedValue = 58, earnedAtEpochMs = firstSeenMs, isBaselineSighting = true)
        )

        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = emptyList(),
            keepsakes = priorKeepsakes,
            nowMs = anchorMs
        )
        assertFalse(summary.isQuietNewJourney)
        assertNotNull(summary.storyLead)
        assertTrue(summary.storyLead!!.contains("58"))
        assertNotNull(summary.earliestObservationLine)
        assertNull("Must not invent a Maru reflection with zero witnessed events", summary.maruReflection)

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = emptyList(),
            keepsakes = priorKeepsakes,
            nowMs = anchorMs
        )

        assertEquals(listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET), timeline.chapters.map { it.kind })
        val entries = timeline.chapters.first().entries
        assertEquals(2, entries.size)
        assertEquals(CharacterStoryMomentKind.FIRST_SNAPSHOT, entries[0].kind)
        assertTrue(entries[0].title.contains("level 58"))
        assertEquals(CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS, entries[1].kind)
        assertTrue(entries[1].isPriorToFirstMeeting)
        assertTrue(entries[1].subtitle.contains("Level 10"))

        val allStoryText = buildString {
            appendLine(timeline.headline)
            appendLine(timeline.introLine)
            timeline.chapters.forEach { ch ->
                appendLine(ch.title)
                appendLine(ch.subtitle)
                appendLine(ch.maruReflection.orEmpty())
                ch.entries.forEach { e ->
                    appendLine(e.title)
                    appendLine(e.subtitle)
                    appendLine(e.dateLabel)
                    appendLine(e.maruNote.orEmpty())
                }
            }
        }
        assertFalse("Visible story copy must never contain 'Baseline'", allStoryText.contains("Baseline", ignoreCase = true))

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drug.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = emptyList(),
                    activeCharacter = drug,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = priorKeepsakes,
                    characterHearthBaselines = baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_story_chapter_when_we_first_met", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_story_chapter_beyond_sixty", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("maru_sketchbook_sheet")) and hasText("Baseline", substring = true, ignoreCase = true),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    @Test
    fun level20PriestWita_getsEqualStoryWarmth_earlyChapters_wandReaction_andMergedMilestoneKeepsake() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val baselines = mapOf(
            witaKey to CharacterHearthBaseline(
                characterKey = witaKey,
                characterId = wita.id,
                firstSeenEpochMs = anchorMs - 20L * dayMs,
                firstSeenLevel = 12,
                lastObservedLevel = 20
            )
        )
        val wand1 = EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 2.0))
        val wand0 = EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON)
        val wand2 = EquippedSlotItem(GearSlot.RANGED, 5246, "Excavation Rod", 22, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 4.0))

        val memories = listOf(
            gearMemory("wita_wand_1", wita, anchorMs - 14L * dayMs, GearSlot.RANGED, wand1, wand0, deltaPoints = 4.2),
            SketchbookMemoryRecord(
                id = "wita_tailor_75",
                characterId = wita.id,
                characterKey = witaKey,
                characterName = wita.name,
                wowClass = wita.wowClass,
                observedAtEpochMs = anchorMs - 10L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
                headline = "Wita crossed Tailoring 75",
                caption = "Tailoring 65 → 76",
                professionName = "Tailoring",
                oldSkill = 65,
                newSkill = 76,
                isMilestoneCrossing = true
            ),
            gearMemory("wita_wand_2", wita, anchorMs - 6L * dayMs, GearSlot.RANGED, wand2, wand1, deltaPoints = 6.8),
            SketchbookMemoryRecord(
                id = "wita_lv20",
                characterId = wita.id,
                characterKey = witaKey,
                characterName = wita.name,
                wowClass = wita.wowClass,
                observedAtEpochMs = anchorMs - 2L * dayMs,
                kind = SketchbookMemoryKind.LEVEL_UP,
                headline = "Wita reached level 20",
                caption = "Level 19 → 20",
                oldLevel = 19,
                newLevel = 20,
                isMilestoneCrossing = true
            )
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = anchorMs - 2L * dayMs, isBaselineSighting = false)
        )

        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = baselines,
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs
        )
        assertNotNull(summary.storyLead)
        assertTrue(summary.storyLead!!.contains("Wita"))
        assertNotNull(summary.recentProgressionLine)

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = baselines,
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs
        )

        assertEquals(
            listOf(
                CharacterStoryChapterKind.WHEN_WE_FIRST_MET,
                CharacterStoryChapterKind.FINDING_YOUR_FOOTING,
                CharacterStoryChapterKind.LEARNING_A_TRADE
            ),
            timeline.chapters.map { it.kind }
        )
        val footingEntries = timeline.chapters.first { it.kind == CharacterStoryChapterKind.FINDING_YOUR_FOOTING }.entries
        val secondWand = footingEntries.first { it.primaryMemoryId == "wita_wand_2" }
        assertTrue(secondWand.maruNote?.contains("Another wand, Wita?") == true)

        // Observed Lv 20 keepsake must merge onto the Lv 20 level-up entry (no duplicate Lv 20 card)
        val lv20Entries = footingEntries.filter { it.title.contains("20") || it.linkedKeepsake?.id == "kw20" }
        assertEquals(1, lv20Entries.size)
        assertEquals("kw20", lv20Entries.first().linkedKeepsake?.id)
    }

    @Test
    fun level58ShamanLongServingGear_andLevel60VerifiedAttunements_buildAccurateChaptersWithoutInventingDates() {
        val drug58 = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug58)
        val whirlwindAxe = EquippedSlotItem(GearSlot.MAIN_HAND, 6975, "Whirlwind Axe", 40, ItemRarity.RARE, stats = CharacterStats(strength = 15.0))
        val iceBarbedSpear = EquippedSlotItem(GearSlot.MAIN_HAND, 19106, "Ice Barbed Spear", 58, ItemRarity.RARE, stats = CharacterStats(strength = 13.0, agility = 21.0))
        val oldRing = EquippedSlotItem(GearSlot.FINGER1, 11815, "Plain Silver Ring", 52, ItemRarity.UNCOMMON)
        val newRing = EquippedSlotItem(GearSlot.FINGER1, 17713, "Blackstone Ring", 54, ItemRarity.RARE)

        val baselines58 = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug58.id, anchorMs - 40L * dayMs, 42, 58)
        )
        val memories58 = listOf(
            // Equipped Whirlwind Axe 38 days ago
            gearMemory("drug_equip_ww", drug58, anchorMs - 38L * dayMs, GearSlot.MAIN_HAND, whirlwindAxe, null, roleLabel = "Enhancement", deltaPoints = 14.0),
            // Intermediate independent observations + level climb while carrying Whirlwind Axe
            SketchbookMemoryRecord("drug_lv50", drug58.id, drugKey, drug58.name, drug58.wowClass, anchorMs - 25L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Reached 50", "Level 49 → 50", oldLevel = 49, newLevel = 50, isMilestoneCrossing = true),
            SketchbookMemoryRecord("drug_lv55", drug58.id, drugKey, drug58.name, drug58.wowClass, anchorMs - 14L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Reached 55", "Level 54 → 55", oldLevel = 54, newLevel = 55, isMilestoneCrossing = true),
            // Isolated single-snapshot ring swap (must NOT be called long-serving)
            gearMemory("drug_ring_iso", drug58, anchorMs - 10L * dayMs, GearSlot.FINGER1, newRing, oldRing, roleLabel = "Enhancement", deltaPoints = 7.0),
            // Retiring long-serving Whirlwind Axe after 35 days & 6+ levels
            gearMemory("drug_retire_ww", drug58, anchorMs - 3L * dayMs, GearSlot.MAIN_HAND, iceBarbedSpear, whirlwindAxe, roleLabel = "Enhancement", deltaPoints = 18.5)
        )

        val timeline58 = CharacterStoryResolver.resolve(
            activeCharacter = drug58,
            filterByActiveHero = true,
            baselines = baselines58,
            memories = memories58,
            nowMs = anchorMs
        )
        assertEquals(
            listOf(CharacterStoryChapterKind.WHEN_WE_FIRST_MET, CharacterStoryChapterKind.THE_ROAD_TO_SIXTY),
            timeline58.chapters.map { it.kind }
        )
        val roadEntries = timeline58.chapters.first { it.kind == CharacterStoryChapterKind.THE_ROAD_TO_SIXTY }.entries
        val retiredAxe = roadEntries.first { it.primaryMemoryId == "drug_retire_ww" }
        assertEquals(CharacterStoryMomentKind.LONG_SERVING_GEAR, retiredAxe.kind)
        assertTrue(retiredAxe.maruNote?.contains("Whirlwind Axe") == true)

        val isolatedRing = roadEntries.first { it.primaryMemoryId == "drug_ring_iso" }
        assertEquals(CharacterStoryMomentKind.GEAR_REPLACEMENT, isolatedRing.kind)
        assertNull(isolatedRing.maruNote)

        // Level 60 with verified Attune completions (Molten Core + Onyxia's Lair)
        val drug60 = heroDrug(level = 60)
        val mcChain = AttuneChainDefinition("1", "Molten Core", 55, null, "test", emptyList())
        val onyChain = AttuneChainDefinition("2", "Onyxia's Lair", 55, null, "test", emptyList())
        val attunePackage = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("11505"),
            chain = mcChain,
            chains = listOf(mcChain, onyChain)
        )
        val attuneSnapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Drug Freeyth",
                    name = "Drug Freeyth",
                    wowClass = WowClass.SHAMAN,
                    level = 60,
                    faction = WowFaction.HORDE,
                    region = WowRegion.EU,
                    ownerRaw = 1,
                    surveyEpochSec = (anchorMs - dayMs) / 1000L,
                    attunedPercentages = mapOf("1" to 100, "2" to 100, "60" to 35)
                )
            ),
            syncedAtMs = anchorMs - dayMs
        )
        val timeline60 = CharacterStoryResolver.resolve(
            activeCharacter = drug60,
            filterByActiveHero = true,
            baselines = mapOf(drugKey to CharacterHearthBaseline(drugKey, drug60.id, anchorMs - 30L * dayMs, 60, 60)),
            memories = listOf(
                gearMemory(
                    "drug_epic",
                    drug60,
                    anchorMs - 4L * dayMs,
                    GearSlot.MAIN_HAND,
                    EquippedSlotItem(GearSlot.MAIN_HAND, 17105, "Aurastone Hammer", 66, ItemRarity.EPIC),
                    iceBarbedSpear,
                    roleLabel = "Restoration",
                    deltaPoints = 22.0
                )
            ),
            attuneSnapshot = attuneSnapshot,
            attunePackage = attunePackage,
            nowMs = anchorMs
        )
        val beyondChapter = timeline60.chapters.first { it.kind == CharacterStoryChapterKind.BEYOND_SIXTY }
        val attuneEntry = beyondChapter.entries.first { it.kind == CharacterStoryMomentKind.ATTUNEMENT_COMPLETED }
        assertEquals(listOf("Molten Core", "Onyxia's Lair"), attuneEntry.attunementNames)
        assertTrue(attuneEntry.dateLabel.startsWith("Verified via Attune"))
    }

    @Test
    fun chronologicalOrdering_sameSyncGearBundle_andDuplicateImports_stayCleanAndDeterministic() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val syncTs = anchorMs - 5L * dayMs

        val helm = EquippedSlotItem(GearSlot.HEAD, 4373, "Shadow Goggles", 24, ItemRarity.UNCOMMON)
        val chest = EquippedSlotItem(GearSlot.CHEST, 2585, "Robe of Power", 24, ItemRarity.UNCOMMON)
        val boots = EquippedSlotItem(GearSlot.FEET, 4320, "Spidersilk Boots", 22, ItemRarity.UNCOMMON)

        val memHelm = gearMemory("sync_helm", wita, syncTs, GearSlot.HEAD, helm, null, deltaPoints = 5.0)
        val memChest = gearMemory("sync_chest", wita, syncTs + 45_000L, GearSlot.CHEST, chest, null, deltaPoints = 7.2)
        // Duplicate semantic record from repeated backup import (different id, same timestamp/item)
        val memChestDuplicate = memChest.copy(id = "sync_chest_dup_reimport")
        val earlierBoots = gearMemory("early_boots", wita, anchorMs - 12L * dayMs, GearSlot.FEET, boots, null, deltaPoints = 3.0)

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = mapOf(witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 18L * dayMs, 14, 20)),
            // Deliberately unsorted input + duplicate record
            memories = listOf(memChestDuplicate, memChest, earlierBoots, memHelm),
            nowMs = anchorMs
        )

        val footing = timeline.chapters.first { it.kind == CharacterStoryChapterKind.FINDING_YOUR_FOOTING }.entries
        assertEquals(2, footing.size)
        // Chronological order: Day -12 boots strictly before Day -5 gear session bundle
        assertEquals("early_boots", footing[0].primaryMemoryId)
        assertEquals(CharacterStoryMomentKind.SYNC_GEAR_BUNDLE, footing[1].kind)
        assertEquals(2, footing[1].groupedGearMemories.size)
        assertTrue(footing[0].observedAtEpochMs < footing[1].observedAtEpochMs)
    }

    @Test
    fun historicalEquipmentComparisonFromStoryMode_staysAccurateAfterLaterReplacements() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val wand0 = EquippedSlotItem(GearSlot.RANGED, 5069, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 1.0))
        val wand1 = EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 3.0))
        val wand2 = EquippedSlotItem(GearSlot.RANGED, 5246, "Excavation Rod", 22, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 5.0))

        val earlierWandMem = gearMemory("mem_wand_day5", wita, anchorMs - 15L * dayMs, GearSlot.RANGED, wand1, wand0, deltaPoints = 4.5)
        val laterWandMem = gearMemory("mem_wand_day18", wita, anchorMs - 2L * dayMs, GearSlot.RANGED, wand2, wand1, deltaPoints = 8.0)

        var inspectedSheet: MaruItemSheetData? = null
        var inspectedMem: SketchbookMemoryRecord? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(laterWandMem, earlierWandMem),
                    activeCharacter = wita,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = { inspectedSheet = it },
                    onInspectGearSketchMemory = { mem, data ->
                        inspectedMem = mem
                        inspectedSheet = data
                    },
                    characterHearthBaselines = mapOf(
                        witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 18L * dayMs, 14, 20)
                    ),
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_mem_wand_day5")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_mem_wand_day5").performClick()
        composeRule.waitForIdle()

        assertEquals("mem_wand_day5", inspectedMem?.id)
        assertNotNull(inspectedSheet)
        assertEquals("Greater Magic Wand", inspectedSheet!!.swapComparison!!.candidateName)
        assertEquals("Lesser Magic Wand", inspectedSheet!!.swapComparison!!.replacedName)
        assertEquals(4.5, inspectedSheet!!.swapComparison!!.deltaPoints!!, 0.001)
    }

    @Test
    fun characterSwitching_allCharactersMode_andNavigationBetweenStorySinglePageAndKeepsakes_workCleanly() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)

        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 20L * dayMs, 55, 58),
            witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 15L * dayMs, 14, 20)
        )
        val memories = listOf(
            SketchbookMemoryRecord("m_drug_58", drug.id, drugKey, drug.name, drug.wowClass, anchorMs - 4L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Drug reached 58", "Level 57 → 58", oldLevel = 57, newLevel = 58),
            SketchbookMemoryRecord("m_wita_tailor", wita.id, witaKey, wita.name, wita.wowClass, anchorMs - 3L * dayMs, SketchbookMemoryKind.PROFESSION_MILESTONE, "Tailoring 75", "Tailoring 65 → 76", professionName = "Tailoring", oldSkill = 65, newSkill = 76, isMilestoneCrossing = true)
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = anchorMs - 1L * dayMs, isBaselineSighting = false)
        )

        var activeHero by mutableStateOf(wita)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = memories,
                    activeCharacter = activeHero,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = keepsakes,
                    characterHearthBaselines = baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Story opens first for Wita: shows Wita's Tailoring & Lv 20 keepsake, never Drug's Lv 58
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_story_entry_story_mem_m_drug_58", useUnmergedTree = true)
            .assertCountEquals(0)

        // Tap Wita's keepsake entry in Story mode -> opens HearthKeepsakeStoryDialog
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_ks_kw20")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_ks_kw20").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // Non-gear entries in Story no longer show redundant "View memory"; Story lists the entry directly and Pages is removed
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_m_wita_tailor")
        composeRule.onAllNodesWithText("View memory", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_m_wita_tailor", useUnmergedTree = true).assertIsDisplayed()

        // Switch to All Characters in Story tab -> shows both Wita and Drug Freeyth
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.onNodeWithTag("sketchbook_tab_story").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_m_drug_58")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_m_drug_58")
            .assert(hasAnyDescendant(hasText("Drug Freeyth", substring = true)))

        // Switch active character to Drug Freeyth
        composeRule.runOnUiThread { activeHero = drug }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_filter_hero").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_m_drug_58")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_m_drug_58").assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_story_entry_story_mem_m_wita_tailor", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun largeHistoricalArchive_paginatesStorySmoothly_andEmptyHeroShowsWelcomingState() {
        val drug = heroDrug(level = 60)
        val drugKey = CampfireMemory.key(drug)
        val largeMemories = (1..125).map { idx ->
            gearMemory(
                id = "archive_gear_$idx",
                hero = drug,
                observedAtMs = anchorMs - (130L - idx) * dayMs,
                slot = GearSlot.MAIN_HAND,
                incoming = EquippedSlotItem(GearSlot.MAIN_HAND, 20_000 + idx, "Chronicle Mace #$idx", 60, ItemRarity.RARE),
                outgoing = null,
                roleLabel = "Enhancement",
                deltaPoints = 1.5
            )
        }
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 140L * dayMs, 60, 60)
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = largeMemories,
            nowMs = anchorMs
        )
        // All 125 memories + 1 first snapshot are preserved (zero destructive trimming)
        assertEquals(126, timeline.totalEntryCount)

        var showEmptyHero by mutableStateOf(false)
        val emptyAlt = ForeverCharacter(
            id = "hero_empty",
            name = "Milo",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.WARRIOR,
            spec = "Arms",
            level = 4,
            averageItemLevel = 4,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        composeRule.setContent {
            val active = if (showEmptyHero) emptyAlt else drug
            MaruTheme(darkTheme = true, activeClass = active.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = if (showEmptyHero) emptyList() else largeMemories,
                    activeCharacter = active,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    characterHearthBaselines = if (showEmptyHero) emptyMap() else baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_story_load_more")
        composeRule.onNodeWithTag("sketchbook_story_load_more_btn")
            .assertIsDisplayed()
            .assertTextContains("102 remaining", substring = true)
        composeRule.onNodeWithTag("sketchbook_story_load_more_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_story_load_more")
        composeRule.onNodeWithTag("sketchbook_story_load_more_btn")
            .assertTextContains("78 remaining", substring = true)

        composeRule.runOnUiThread { showEmptyHero = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToIndex(0)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_empty", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
    }

    @Test
    fun narrowPhoneAndLargeFontScale_renderExpandedIntroAndStoryBundleCleanly() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val syncTs = anchorMs - 3L * dayMs
        val mem1 = gearMemory(
            "narrow_wand",
            wita,
            syncTs,
            GearSlot.RANGED,
            EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON),
            EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON),
            deltaPoints = 5.5
        )
        val mem2 = gearMemory(
            "narrow_robe",
            wita,
            syncTs + 30_000L,
            GearSlot.CHEST,
            EquippedSlotItem(GearSlot.CHEST, 2585, "Robe of Power", 22, ItemRarity.RARE),
            null,
            deltaPoints = 9.0
        )
        val baselines = mapOf(
            witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 14L * dayMs, 14, 20)
        )
        var openedFromBundle: String? = null

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.4f)
            ) {
                MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                    Box(modifier = Modifier.width(320.dp)) {
                        MaruSketchbookSheet(
                            memories = listOf(mem1, mem2),
                            activeCharacter = wita,
                            marketItems = emptyMap(),
                            marketPoolLabel = "EU Normal · Horde",
                            nowMs = anchorMs,
                            reducedMotion = true,
                            onInspectGearSketch = {},
                            onInspectGearSketchMemory = { mem, _ -> openedFromBundle = mem.id },
                            characterHearthBaselines = baselines,
                            activeProfessions = listOf(CharacterProfessionEntry("Tailoring", 125)),
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Story opens first with one-line summary (no large journey card) at 320dp + 1.4x font scale
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_journey_expand_toggle", useUnmergedTree = true).assertCountEquals(0)

        // Verify bundle is collapsed with toggle, expand it, then tap an individual item
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_sync_gear_narrow_robe")
        composeRule.onAllNodesWithTag("sketchbook_story_bundle_item_narrow_wand", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_story_bundle_toggle_story_sync_gear_narrow_robe", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_bundle_item_narrow_wand", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        assertEquals("narrow_wand", openedFromBundle)
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("maru_sketchbook_sheet")) and hasText("Baseline", substring = true, ignoreCase = true),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    @Test
    fun pagesTab_rendersSimpleNewestFirstList_withoutPagerControls() {
        val wita = heroWita(level = 20)
        val mem1 = gearMemory(
            "single_mem_1",
            wita,
            anchorMs - 2L * dayMs,
            GearSlot.TRINKET1,
            EquippedSlotItem(GearSlot.TRINKET1, 19949, "Jewel of the Guard Captain", 55, ItemRarity.RARE),
            EquippedSlotItem(GearSlot.TRINKET1, 17774, "Mark of the Chosen", 45, ItemRarity.RARE),
            deltaPoints = null
        )
        val mem2 = gearMemory(
            "single_mem_2",
            wita,
            anchorMs - dayMs,
            GearSlot.FEET,
            EquippedSlotItem(GearSlot.FEET, 4320, "Spidersilk Boots", 22, ItemRarity.UNCOMMON),
            null,
            deltaPoints = 3.0
        )

        var listState by mutableStateOf<List<SketchbookMemoryRecord>>(emptyList())

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listState,
                    activeCharacter = wita,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)

        // Empty collection: empty card and no pager controls
        composeRule.onNodeWithTag("sketchbook_story_empty", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_prev_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_next_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_page_indicator", useUnmergedTree = true).assertCountEquals(0)

        // Single memory: shown directly in Story, still no pager controls
        composeRule.runOnUiThread { listState = listOf(mem1) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_single_mem_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_prev_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_next_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_page_indicator", useUnmergedTree = true).assertCountEquals(0)

        // Multiple memories: both shown in Story (newest first by default), toggleable to oldest first, no Prev/Next controls
        composeRule.runOnUiThread { listState = listOf(mem1, mem2) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle").assertTextContains("Newest first", substring = true)
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_single_mem_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_single_mem_1")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_single_mem_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_prev_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_next_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_page_indicator", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun professionAndUnavailableScoreGear_avoidDuplication_andPreserveDetailedScoreLimitation() {
        val wita = heroWita(level = 20)
        val witaKey = CampfireMemory.key(wita)
        val profMem = SketchbookMemoryRecord(
            id = "prof_tailor_166",
            characterId = wita.id,
            characterKey = witaKey,
            characterName = wita.name,
            wowClass = wita.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.PROFESSION_GAIN,
            headline = "Wita progressed in Tailoring",
            caption = "Tailoring 160 → 166",
            professionName = "Tailoring",
            oldSkill = 160,
            newSkill = 166
        )
        val trinketMem = gearMemory(
            id = "trinket_no_score",
            hero = wita,
            observedAtMs = anchorMs - dayMs,
            slot = GearSlot.TRINKET1,
            incoming = EquippedSlotItem(GearSlot.TRINKET1, 19949, "Jewel of the Guard Captain", 55, ItemRarity.RARE),
            outgoing = EquippedSlotItem(GearSlot.TRINKET1, 17774, "Mark of the Chosen", 45, ItemRarity.RARE),
            deltaPoints = null
        ).copy(caption = "Replaced Mark of the Chosen · score unavailable")

        val profPresentation = formatSketchbookMemoryPresentation(profMem, emptyMap())
        assertNull(profPresentation.headline)
        assertNull(profPresentation.subtitle)
        assertEquals("Tailoring 160 → 166", profPresentation.progressionText)

        val gearPresentation = formatSketchbookMemoryPresentation(trinketMem, emptyMap())
        assertEquals("A change of trinkets", gearPresentation.headline)
        assertEquals("Mark of the Chosen", gearPresentation.gearOutgoingName)
        assertEquals("Jewel of the Guard Captain", gearPresentation.gearIncomingName)
        assertFalse(gearPresentation.showGearDelta)

        var inspectedSheet: MaruItemSheetData? = null
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(trinketMem, profMem),
                    activeCharacter = wita,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = { inspectedSheet = it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()

        // Gear row in Story shows clean heading, transition, and no technical warning
        composeRule.onNodeWithText("A change of trinkets", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Compare equipment", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("score unavailable", substring = true, ignoreCase = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("score breakdown unavailable", substring = true, ignoreCase = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Replaced Mark of the Chosen", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)

        // Tapping the gear row opens detailed comparison and preserves missing score (never invents a delta)
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_trinket_no_score").performClick()
        composeRule.waitForIdle()
        assertNotNull(inspectedSheet)
        assertNull(inspectedSheet!!.swapComparison!!.deltaPoints)

        // Profession row in Story shows progression cleanly without duplicating the headline
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_prof_tailor_166")
        composeRule.onNodeWithText("Progress in Tailoring", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("160 → 166 (+6)", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("progressed in Tailoring", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun keepsakes_singleCount_noRedundantUnlockedPill_preservesA11yAndNewFlag_andCharacterIdentity() {
        val wita = heroWita(level = 20)
        val drug = heroDrug(level = 58)
        val ksSeen = HearthKeepsakeRecord(
            id = "ks_seen_10",
            kind = HearthKeepsakeKind.LEVEL_10_SIGNPOST,
            title = HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle,
            story = "Reached 10",
            characterId = wita.id,
            characterName = wita.name,
            observedValue = 10,
            earnedAtEpochMs = anchorMs - 10L * dayMs,
            isBaselineSighting = false
        )
        val ksNew = HearthKeepsakeRecord(
            id = "ks_new_20",
            kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
            title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
            story = "Reached 20",
            characterId = wita.id,
            characterName = wita.name,
            observedValue = 20,
            earnedAtEpochMs = anchorMs - dayMs,
            isBaselineSighting = false
        )
        val drugMem = gearMemory(
            "drug_only_mem",
            drug,
            anchorMs - 2L * dayMs,
            GearSlot.FEET,
            EquippedSlotItem(GearSlot.FEET, 4320, "Spidersilk Boots", 22, ItemRarity.UNCOMMON),
            null
        )

        assertNull(keepsakeEarnedMetaLine(ksSeen))

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(drugMem),
                    activeCharacter = wita,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = listOf(ksSeen, ksNew),
                    unseenKeepsakeIds = setOf(ksNew.id),
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Keepsakes tab shows unlock count consistently, without repeating "Unlocked" badge text
        val totalKinds = HearthKeepsakeKind.activeEntries.size
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("2 / $totalKinds keepsakes", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_${ksSeen.id}")
        composeRule.onNodeWithTag("sketchbook_keepsake_${ksSeen.id}")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Unlocked"))
        composeRule.onAllNodesWithText("Unlocked", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_${ksNew.id}")
        composeRule.onNodeWithTag("sketchbook_keepsake_new_${ksNew.id}", useUnmergedTree = true).assertIsDisplayed()

        // Switch to All Characters mode in Story tab: character identity appears on Drug's memory card
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.onNodeWithTag("sketchbook_tab_story").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_drug_only_mem")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_drug_only_mem", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("Drug Freeyth", substring = true)))
    }

    @Test
    fun longCharacterNameAndLongItemName_renderCleanlyOnNarrowPhoneWithLargeFont() {
        val longHero = ForeverCharacter(
            id = "hero_long",
            name = "Alexandrina Dawnstrider",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 58,
            averageItemLevel = 54,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val syncTs = anchorMs - 2L * dayMs
        val m1 = gearMemory(
            "long_item_1",
            longHero,
            syncTs,
            GearSlot.TRINKET1,
            EquippedSlotItem(GearSlot.TRINKET1, 19949, "Insignia of the Enchanted Stormward Keeper", 58, ItemRarity.RARE),
            EquippedSlotItem(GearSlot.TRINKET1, 17774, "Mark of the Chosen", 45, ItemRarity.RARE),
            deltaPoints = null
        )
        val m2 = gearMemory(
            "long_item_2",
            longHero,
            syncTs + 20_000L,
            GearSlot.HEAD,
            EquippedSlotItem(GearSlot.HEAD, 12587, "Eye of Flame of the Endless Horizon", 56, ItemRarity.EPIC),
            null,
            deltaPoints = 8.4
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = longHero,
            filterByActiveHero = true,
            memories = listOf(m1, m2),
            nowMs = anchorMs
        )
        val bundleEntry = timeline.chapters
            .flatMap { it.entries }
            .first { it.kind == CharacterStoryMomentKind.SYNC_GEAR_BUNDLE }
        assertEquals("Helm & trinket swap", bundleEntry.title)
        assertFalse(bundleEntry.title.contains("A new look for", ignoreCase = true))
        assertEquals("", bundleEntry.subtitle)
        assertEquals("Epic find for the helm slot.", bundleEntry.maruNote)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.4f)
            ) {
                MaruTheme(darkTheme = true, activeClass = longHero.wowClass, useClassColor = false) {
                    Box(modifier = Modifier.width(320.dp)) {
                        MaruSketchbookSheet(
                            memories = listOf(m1, m2),
                            activeCharacter = longHero,
                            marketItems = emptyMap(),
                            marketPoolLabel = "EU Normal · Horde",
                            nowMs = anchorMs,
                            reducedMotion = true,
                            onInspectGearSketch = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_filter_hero", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey(bundleEntry.id)
        composeRule.onNodeWithText("Helm & trinket swap", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_story_milestone_tag_${bundleEntry.id}", useUnmergedTree = true)
            .assertTextContains("Epic")
        composeRule.onNodeWithTag("sketchbook_story_bundle_toggle_${bundleEntry.id}", useUnmergedTree = true)
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Insignia of the Enchanted Stormward Keeper", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun vaultReagentScanEntries_areExcludedFromStoryChapters_whileRemainingInAllPages() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 10L * dayMs, 57, 58)
        )
        val bankInsightMem = SketchbookMemoryRecord(
            id = "vault_scan_1",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Drug Freeyth updated personal vault reagents",
            caption = "Bank scan refreshed 14 stacks"
        )
        val legacyVaultMem = SketchbookMemoryRecord(
            id = "vault_scan_legacy",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - dayMs,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Updated personal vault reagents",
            caption = "SavedVariables import"
        )
        val realLevelMem = SketchbookMemoryRecord(
            id = "drug_lv58_real",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - 3L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Drug Freeyth reached Level 58",
            caption = "Level 57 → 58",
            oldLevel = 57,
            newLevel = 58
        )
        val allMemories = listOf(bankInsightMem, legacyVaultMem, realLevelMem)

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = allMemories,
            nowMs = anchorMs
        )
        val storyEntries = timeline.chapters.flatMap { it.entries }
        val vaultBankEntry = storyEntries.first { it.primaryMemoryId == "vault_scan_1" }
        val vaultLegacyEntry = storyEntries.first { it.primaryMemoryId == "vault_scan_legacy" }
        assertEquals(CharacterStoryMomentKind.MEMORY_PAGE, vaultBankEntry.kind)
        assertFalse(vaultBankEntry.isMemorableHighlight)
        assertEquals(CharacterStoryMomentKind.MEMORY_PAGE, vaultLegacyEntry.kind)
        assertFalse(vaultLegacyEntry.isMemorableHighlight)
        assertTrue(storyEntries.any { it.primaryMemoryId == "drug_lv58_real" })

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drug.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = allMemories,
                    activeCharacter = drug,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    characterHearthBaselines = baselines,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        // Pages is removed; both vault scan entries remain reachable in Story
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_vault_scan_1")
        composeRule.onNodeWithText("Drug Freeyth updated personal vault reagents", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_vault_scan_legacy")
        composeRule.onNodeWithText("Updated personal vault reagents", useUnmergedTree = true)
            .assertIsDisplayed()
    }

    @Test
    fun professionNoiseTicks_areSuppressed_whileTierCrossingsSessionsAndRecipesAppear() {
        val drug = heroDrug(level = 58)
        val drugKey = CampfireMemory.key(drug)
        val hourMs = 3_600_000L

        val memories = listOf(
            // Single-point tick: must be suppressed
            SketchbookMemoryRecord(
                id = "fish_266_267",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 10L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 266 → 267",
                professionName = "Fishing",
                oldSkill = 266,
                newSkill = 267,
                isMilestoneCrossing = false
            ),
            // Tiny two-tick sequence totaling +2: must also be suppressed
            SketchbookMemoryRecord(
                id = "fish_267_268",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 8L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 267 → 268",
                professionName = "Fishing",
                oldSkill = 267,
                newSkill = 268
            ),
            SketchbookMemoryRecord(
                id = "fish_268_269",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 8L * dayMs + 20 * 60_000L,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 268 → 269",
                professionName = "Fishing",
                oldSkill = 268,
                newSkill = 269
            ),
            // Tier crossing 274 -> 275 even without isMilestoneCrossing flag: must appear
            SketchbookMemoryRecord(
                id = "fish_274_275",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 6L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 274 → 275",
                professionName = "Fishing",
                oldSkill = 274,
                newSkill = 275,
                isMilestoneCrossing = false
            ),
            // Tier crossing 299 -> 300 even without isMilestoneCrossing flag: must appear as Mastery
            SketchbookMemoryRecord(
                id = "fish_299_300",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 2L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Fishing",
                caption = "Fishing 299 → 300",
                professionName = "Fishing",
                oldSkill = 299,
                newSkill = 300,
                isMilestoneCrossing = false
            ),
            // Grouped multi-point session totaling +8: must surface as one session card
            SketchbookMemoryRecord(
                id = "cook_180_182",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 5L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Cooking",
                caption = "Cooking 180 → 182",
                professionName = "Cooking",
                oldSkill = 180,
                newSkill = 182
            ),
            SketchbookMemoryRecord(
                id = "cook_182_185",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 5L * dayMs + hourMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Cooking",
                caption = "Cooking 182 → 185",
                professionName = "Cooking",
                oldSkill = 182,
                newSkill = 185
            ),
            SketchbookMemoryRecord(
                id = "cook_185_188",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 5L * dayMs + 2 * hourMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Drug progressed in Cooking",
                caption = "Cooking 185 → 188",
                professionName = "Cooking",
                oldSkill = 185,
                newSkill = 188
            ),
            // Notable newly learned recipe on a 1-point tick: must appear
            SketchbookMemoryRecord(
                id = "alch_recipe_mongoose",
                characterId = drug.id,
                characterKey = drugKey,
                characterName = drug.name,
                wowClass = drug.wowClass,
                observedAtEpochMs = anchorMs - 3L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Learned Elixir of the Mongoose",
                caption = "Alchemy 215 → 216",
                professionName = "Alchemy",
                oldSkill = 215,
                newSkill = 216,
                recipeName = "Elixir of the Mongoose"
            )
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            memories = memories,
            nowMs = anchorMs
        )
        val tradeEntries = timeline.chapters
            .first { it.kind == CharacterStoryChapterKind.LEARNING_A_TRADE }
            .entries

        val singleTick = tradeEntries.first { it.primaryMemoryId == "fish_266_267" }
        assertEquals(CharacterStoryMomentKind.MEMORY_PAGE, singleTick.kind)
        assertFalse(singleTick.isMemorableHighlight)
        assertEquals("266 → 267 (+1)", singleTick.subtitle)

        val smallSession = tradeEntries.first { it.groupedMemoryIds == listOf("fish_267_268", "fish_268_269") }
        assertEquals(CharacterStoryMomentKind.MEMORY_PAGE, smallSession.kind)
        assertFalse(smallSession.isMemorableHighlight)
        assertEquals("Fishing session", smallSession.title)
        assertEquals("267 → 269 (+2) · 2 updates", smallSession.subtitle)

        val tier275 = tradeEntries.first { it.primaryMemoryId == "fish_274_275" }
        assertEquals(CharacterStoryMomentKind.PROFESSION_MILESTONE, tier275.kind)
        assertEquals("Reached Fishing 275", tier275.title)
        assertEquals("25 points shy of 300 in Fishing.", tier275.maruNote)

        val tier300 = tradeEntries.first { it.primaryMemoryId == "fish_299_300" }
        assertEquals(CharacterStoryMomentKind.PROFESSION_MILESTONE, tier300.kind)
        assertEquals("Mastered Fishing", tier300.title)

        val cookSession = tradeEntries.first { it.professionName == "Cooking" }
        assertEquals("Cooking session", cookSession.title)
        assertEquals("180 → 188 (+8) · 3 updates", cookSession.subtitle)
        assertEquals(3, cookSession.groupedMemoryIds.size)

        val recipeEntry = tradeEntries.first { it.primaryMemoryId == "alch_recipe_mongoose" }
        assertEquals("Learned Elixir of the Mongoose", recipeEntry.title)
        assertEquals(CharacterStoryMomentKind.PROFESSION_MILESTONE, recipeEntry.kind)
    }

    @Test
    fun equipmentSwapBundleTitles_andLevelUpCopy_useGroundedSpecificsInsteadOfGenericText() {
        val wita = heroWita(level = 20)
        val syncShort = anchorMs - 10L * dayMs
        val shortBundle = listOf(
            gearMemory(
                "short_wand",
                wita,
                syncShort,
                GearSlot.RANGED,
                EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON),
                EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON),
                deltaPoints = 4.0
            ),
            gearMemory(
                "short_robe",
                wita,
                syncShort + 25_000L,
                GearSlot.CHEST,
                EquippedSlotItem(GearSlot.CHEST, 2585, "Robe of Power", 22, ItemRarity.RARE),
                null,
                deltaPoints = 9.0
            )
        )
        val witaTimeline = CharacterStoryResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            memories = shortBundle,
            nowMs = anchorMs
        )
        val witaBundle = witaTimeline.chapters.flatMap { it.entries }
            .first { it.kind == CharacterStoryMomentKind.SYNC_GEAR_BUNDLE }
        assertEquals("Robe of Power & wand", witaBundle.title)
        assertEquals("Chest · Wand", witaBundle.subtitle)
        assertFalse(witaBundle.title.contains("A new look for", ignoreCase = true))

        // Same-slot pair bundle with long names
        val drug = heroDrug(level = 59)
        val drugKey = CampfireMemory.key(drug)
        val syncRings = anchorMs - 6L * dayMs
        val ringBundle = listOf(
            gearMemory(
                "ring_1",
                drug,
                syncRings,
                GearSlot.FINGER1,
                EquippedSlotItem(GearSlot.FINGER1, 17713, "Blackstone Ring of the Steadfast Guardian", 54, ItemRarity.RARE),
                EquippedSlotItem(GearSlot.FINGER1, 11815, "Plain Silver Ring", 48, ItemRarity.UNCOMMON),
                deltaPoints = 5.0
            ),
            gearMemory(
                "ring_2",
                drug,
                syncRings + 20_000L,
                GearSlot.FINGER2,
                EquippedSlotItem(GearSlot.FINGER2, 13098, "Painweaver Band of the Forgotten Horizon", 56, ItemRarity.RARE),
                null,
                deltaPoints = 6.0
            )
        )
        // Level-up progression with verified baseline + elapsed times + approaching 60
        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 14L * dayMs, 56, 59)
        )
        val levelMems = listOf(
            SketchbookMemoryRecord("lv57", drug.id, drugKey, drug.name, drug.wowClass, anchorMs - 10L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Drug reached 57", "Level 56 → 57", oldLevel = 56, newLevel = 57),
            SketchbookMemoryRecord("lv58", drug.id, drugKey, drug.name, drug.wowClass, anchorMs - 8L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Drug reached 58", "Level 57 → 58", oldLevel = 57, newLevel = 58),
            SketchbookMemoryRecord("lv59", drug.id, drugKey, drug.name, drug.wowClass, anchorMs - 3L * dayMs, SketchbookMemoryKind.LEVEL_UP, "Drug reached 59", "Level 58 → 59", oldLevel = 58, newLevel = 59)
        )
        val drugTimeline = CharacterStoryResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = baselines,
            memories = ringBundle + levelMems,
            nowMs = anchorMs
        )
        val road = drugTimeline.chapters.first { it.kind == CharacterStoryChapterKind.THE_ROAD_TO_SIXTY }.entries
        val ringEntry = road.first { it.kind == CharacterStoryMomentKind.SYNC_GEAR_BUNDLE }
        assertEquals("Updated ring slots", ringEntry.title)
        assertFalse(ringEntry.title.contains("A new look for", ignoreCase = true))

        val lv57 = road.first { it.primaryMemoryId == "lv57" }
        val lv58 = road.first { it.primaryMemoryId == "lv58" }
        val lv59 = road.first { it.primaryMemoryId == "lv59" }
        assertEquals("4 days since Lv 56 · 3 levels from 60", lv57.subtitle)
        assertEquals("2 days since Lv 57 · 2 levels from 60", lv58.subtitle)
        assertEquals("One step from sixty", lv59.title)
        assertEquals("5 days since Lv 58", lv59.subtitle)
        assertEquals("One last stretch to sixty, Drug.", lv59.maruNote)
        // Level titles are varied instead of repeating identical phrasing
        assertEquals(3, listOf(lv57.title, lv58.title, lv59.title).distinct().size)
    }
}
