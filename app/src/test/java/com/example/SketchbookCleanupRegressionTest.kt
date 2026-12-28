package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CharacterStoryMomentKind
import com.example.data.CharacterStoryResolver
import com.example.data.EquipmentTenureTracker
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.PersonalJourneyResolver
import com.example.data.RetirementShelf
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
import com.example.data.orderStoryChapters
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.displayedUnlockedKeepsakesByKind
import com.example.ui.components.visibleSketchbookMemories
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

/**
 * Focused regression tests for the cleaned-up Maru's Sketchbook:
 * 1. Two clear tabs (Story default, Keepsakes; Pages removed) with the retirement shelf under Keepsakes.
 * 2. Story defaults to Newest first, toggles to Oldest first, opens gear comparison with all moved details preserved, and keeps every memory entry visible.
 * 3. Utility swaps (Carrot on a Stick, Fishing Pole) hidden in every list and count without deleting stored records.
 * 4. Maru portrait only on "When we first met", compact level-up rows with level badges, and no "View memory".
 * 5. One-line Story summary replacing the large journey card.
 * 6. Exact count parity across buttons, filter chips, tabs, and Keepsakes headers.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class SketchbookCleanupRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_766_188_800_000L
    private val dayMs = 24L * 3_600_000L

    private fun hero(
        id: String = "hero_toren",
        name: String = "Toren",
        wowClass: WowClass = WowClass.SHAMAN,
        level: Int = 59,
        equippedItems: List<EquippedSlotItem> = emptyList()
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 56,
        equippedItems = equippedItems,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun gearMemory(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        slot: GearSlot,
        incoming: EquippedSlotItem,
        outgoing: EquippedSlotItem?,
        deltaPoints: Double? = 6.5,
        scoringContextLabel: String? = null,
        alternateRoleLabel: String? = null,
        alternateDeltaPoints: Double? = null
    ) = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = CampfireMemory.key(hero),
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = observedAtMs,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "Equipped ${incoming.name}",
        caption = outgoing?.let { "Replaced ${it.name}" } ?: "New ${slot.label} item",
        outgoingItem = outgoing,
        incomingItem = incoming,
        scoreRoleLabel = "Enhancement Shaman",
        scoreDeltaPoints = deltaPoints,
        scoringContextLabel = scoringContextLabel,
        alternateRoleLabel = alternateRoleLabel,
        alternateDeltaPoints = alternateDeltaPoints,
        statBreakdown = listOf("Strength" to 4.2, "Stamina" to 2.3)
    )

    @Test
    fun storyOpensFirst_threeTabsPresent_andRetirementShelfLivesUnderKeepsakesOnly() {
        val chest = EquippedSlotItem(GearSlot.CHEST, 9002, "Mail Hauberk", 45, ItemRarity.RARE)
        val ravager = EquippedSlotItem(GearSlot.MAIN_HAND, 7717, "Ravager", 40, ItemRarity.RARE)
        val stoneslayer = EquippedSlotItem(GearSlot.MAIN_HAND, 10837, "Stoneslayer", 46, ItemRarity.RARE)
        val activeHero = hero(level = 59, equippedItems = listOf(chest, stoneslayer))

        var records = EquipmentTenureTracker.observeSnapshot(
            existing = emptyMap(),
            hero = hero(level = 42, equippedItems = listOf(chest, ravager)),
            previousHero = null,
            observedAtEpochMs = anchorMs - 25L * dayMs,
            isInitialBaseline = true,
            previousObservedAtEpochMs = 0L
        ).updatedRecords
        records = EquipmentTenureTracker.observeSnapshot(
            existing = records,
            hero = hero(level = 52, equippedItems = listOf(chest, ravager)),
            previousHero = hero(level = 42, equippedItems = listOf(chest, ravager)),
            observedAtEpochMs = anchorMs - 6L * dayMs,
            isInitialBaseline = false,
            previousObservedAtEpochMs = anchorMs - 25L * dayMs
        ).updatedRecords
        records = EquipmentTenureTracker.observeSnapshot(
            existing = records,
            hero = hero(level = 58, equippedItems = listOf(chest, stoneslayer)),
            previousHero = hero(level = 52, equippedItems = listOf(chest, ravager)),
            observedAtEpochMs = anchorMs - 3L * dayMs,
            isInitialBaseline = false,
            previousObservedAtEpochMs = anchorMs - 6L * dayMs
        ).updatedRecords
        records = EquipmentTenureTracker.observeSnapshot(
            existing = records,
            hero = activeHero,
            previousHero = hero(level = 58, equippedItems = listOf(chest, stoneslayer)),
            observedAtEpochMs = anchorMs - dayMs,
            isInitialBaseline = false,
            previousObservedAtEpochMs = anchorMs - 3L * dayMs
        ).updatedRecords
        val shelf = RetirementShelf.of(records.values, activeHero)
        assertEquals(listOf("Ravager"), shelf.map { it.itemName })

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = emptyList(),
                    activeCharacter = activeHero,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    retiredGear = shelf,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Two clear tabs; Story opens first and Pages is removed
        composeRule.onNodeWithTag("sketchbook_tab_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsDisplayed().assertIsSelected()
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertIsDisplayed()

        // Retirement shelf is NOT on Story
        composeRule.onAllNodesWithTag("sketchbook_retirement_shelf").assertCountEquals(0)

        // Retirement shelf lives under Keepsakes
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_retirement_shelf").assertIsDisplayed()
    }

    @Test
    fun pagesTab_isNewestFirstListWithoutPager_opensGearComparison_andPreservesAllRemovedViewDetails() {
        val toren = hero(level = 59)
        val torenKey = CampfireMemory.key(toren)
        val olderBankMem = SketchbookMemoryRecord(
            id = "bank_insight_1",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 4L * dayMs,
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Bank herbs ready to brew",
            caption = "Materials checked against AH",
            recipeName = "Elixir of the Mongoose",
            recipeGainCopper = 42_500L
        )
        val friendMem = SketchbookMemoryRecord(
            id = "friend_paired_1",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.FRIEND_PAIRED,
            headline = "First hearth pairing",
            caption = "Maru settled by the fire"
        )
        val newestGearMem = gearMemory(
            id = "gear_newest",
            hero = toren,
            observedAtMs = anchorMs - dayMs,
            slot = GearSlot.MAIN_HAND,
            incoming = EquippedSlotItem(
                GearSlot.MAIN_HAND,
                19106,
                "Ice Barbed Spear",
                58,
                ItemRarity.RARE,
                stats = CharacterStats(strength = 13.0, agility = 21.0)
            ),
            outgoing = EquippedSlotItem(
                GearSlot.MAIN_HAND,
                6975,
                "Whirlwind Axe",
                40,
                ItemRarity.RARE,
                stats = CharacterStats(strength = 15.0)
            ),
            deltaPoints = 18.5,
            scoringContextLabel = "Enhancement Melee",
            alternateRoleLabel = "Restoration",
            alternateDeltaPoints = -2.4
        )

        var inspectedSheet: MaruItemSheetData? = null
        var inspectedMemId: String? = null
        var savedScroll: Pair<Int, Int>? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = toren.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    // Intentionally out of order to verify newest-first sorting
                    memories = listOf(olderBankMem, newestGearMem, friendMem),
                    activeCharacter = toren,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = { inspectedSheet = it },
                    onInspectGearSketchMemory = { mem, data ->
                        inspectedMemId = mem.id
                        inspectedSheet = data
                    },
                    onSaveScrollPosition = { index, offset -> savedScroll = index to offset },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)

        // No Prev/Next pager controls
        composeRule.onAllNodesWithTag("sketchbook_prev_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_next_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_page_indicator", useUnmergedTree = true).assertCountEquals(0)

        // Default is Newest first
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle")
            .assertIsDisplayed()
            .assertTextContains("Newest first", substring = true)
        val newestTop = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_gear_newest").getUnclippedBoundsInRoot().top
        val friendTop = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_friend_paired_1").getUnclippedBoundsInRoot().top
        val bankTop = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_bank_insight_1").getUnclippedBoundsInRoot().top
        assertTrue("Expected newest gear entry above older friend entry", newestTop < friendTop)
        assertTrue("Expected friend entry above oldest bank insight entry", friendTop < bankTop)

        // Toggling to Oldest first reverses Story order
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle")
            .assertTextContains("Oldest first", substring = true)
        val bankTopOldest = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_bank_insight_1").getUnclippedBoundsInRoot().top
        val friendTopOldest = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_friend_paired_1").getUnclippedBoundsInRoot().top
        val newestTopOldest = composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_gear_newest").getUnclippedBoundsInRoot().top
        assertTrue("Expected oldest bank entry above friend entry in Oldest first mode", bankTopOldest < friendTopOldest)
        assertTrue("Expected friend entry above newest gear entry in Oldest first mode", friendTopOldest < newestTopOldest)

        // Toggle back to Newest first
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle")
            .assertTextContains("Newest first", substring = true)

        // Tapping gear row opens comparison and saves scroll position + all Pages score/context/breakdown details
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_gear_newest")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_gear_newest").performClick()
        composeRule.waitForIdle()
        assertEquals("gear_newest", inspectedMemId)
        assertNotNull(inspectedSheet)
        assertNotNull(savedScroll)
        val swap = inspectedSheet!!.swapComparison!!
        assertEquals("Enhancement Shaman", swap.profileLabel)
        assertEquals(18.5, swap.deltaPoints!!, 0.001)
        val assumptions = swap.scoringAssumptions.orEmpty()
        assertTrue(assumptions.contains("Enhancement Melee"))
        assertTrue(assumptions.contains("Restoration"))
        assertTrue(assumptions.contains("-2.40 pts"))
        assertTrue(swap.weightedContributions.contains("Strength" to 4.2))
        assertTrue(swap.weightedContributions.contains("Stamina" to 2.3))
        assertTrue(swap.rawStatDeltas.isNotEmpty())

        // FRIEND_PAIRED and BANK_INSIGHT details remain reachable in Story
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_friend_paired_1")
        composeRule.onNodeWithText("Companion pairing for Toren", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_bank_insight_1")
        composeRule.onNodeWithText("Elixir of the Mongoose", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun utilitySwaps_areHiddenFromAllListsResolversAndCounts_withoutDeletingStoredRecords() {
        val toren = hero(level = 59)
        val torenKey = CampfireMemory.key(toren)
        val carrotSwap = gearMemory(
            id = "util_carrot",
            hero = toren,
            observedAtMs = anchorMs - 3L * dayMs,
            slot = GearSlot.TRINKET1,
            incoming = EquippedSlotItem(GearSlot.TRINKET1, 11122, "Carrot on a Stick", 45, ItemRarity.UNCOMMON),
            outgoing = EquippedSlotItem(GearSlot.TRINKET1, 17774, "Mark of the Chosen", 45, ItemRarity.RARE)
        )
        val fishingSwap = gearMemory(
            id = "util_fishing",
            hero = toren,
            observedAtMs = anchorMs - 2L * dayMs,
            slot = GearSlot.MAIN_HAND,
            incoming = EquippedSlotItem(GearSlot.MAIN_HAND, 6256, "Fishing Pole", 1, ItemRarity.COMMON),
            outgoing = EquippedSlotItem(GearSlot.MAIN_HAND, 19106, "Ice Barbed Spear", 58, ItemRarity.RARE)
        )
        val realGear = gearMemory(
            id = "real_ring",
            hero = toren,
            observedAtMs = anchorMs - dayMs,
            slot = GearSlot.FINGER1,
            incoming = EquippedSlotItem(GearSlot.FINGER1, 17713, "Blackstone Ring", 54, ItemRarity.RARE),
            outgoing = EquippedSlotItem(GearSlot.FINGER1, 11815, "Plain Silver Ring", 48, ItemRarity.UNCOMMON)
        )
        val storedMemories = listOf(carrotSwap, fishingSwap, realGear)

        // Pure helpers & resolvers exclude utility swaps without mutating storedMemories
        val visible = visibleSketchbookMemories(storedMemories, toren.id, filterByActiveHero = true)
        assertEquals(listOf("real_ring"), visible.map { it.id })
        assertEquals("Stored records must not be deleted", 3, storedMemories.size)

        val journey = PersonalJourneyResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            memories = storedMemories,
            nowMs = anchorMs
        )
        assertEquals(1, journey.equipmentChangesCount)

        val story = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            baselines = mapOf(torenKey to CharacterHearthBaseline(torenKey, toren.id, anchorMs - 10L * dayMs, 56, 59)),
            memories = storedMemories,
            nowMs = anchorMs
        )
        val storyIds = story.chapters.flatMap { it.entries }.mapNotNull { it.primaryMemoryId }
        assertTrue("real_ring" in storyIds)
        assertFalse("util_carrot" in storyIds)
        assertFalse("util_fishing" in storyIds)

        // UI hides utility swaps in Story, Pages, filter chips, and tab counts
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = toren.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = storedMemories,
                    activeCharacter = toren,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    characterHearthBaselines = mapOf(
                        torenKey to CharacterHearthBaseline(torenKey, toren.id, anchorMs - 10L * dayMs, 56, 59)
                    ),
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_filter_hero").assertTextContains("Toren (1)", substring = true)
        composeRule.onNodeWithTag("sketchbook_filter_all").assertTextContains("All characters (1)", substring = true)
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_tab_story").assertTextContains("2", substring = true) // first snapshot + real ring
        composeRule.onAllNodesWithText("Carrot on a Stick", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Fishing Pole", substring = true, useUnmergedTree = true).assertCountEquals(0)

        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_real_ring")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_real_ring").assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_story_entry_story_mem_util_carrot").assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_story_entry_story_mem_util_fishing").assertCountEquals(0)
        assertEquals(3, storedMemories.size)
    }

    @Test
    fun portraitAppearsOnlyOnWhenWeFirstMet_levelUpsUseCompactNumberBadge_andViewMemoryIsRemoved() {
        val toren = hero(level = 59)
        val torenKey = CampfireMemory.key(toren)
        val baselines = mapOf(
            torenKey to CharacterHearthBaseline(
                characterKey = torenKey,
                characterId = toren.id,
                firstSeenEpochMs = anchorMs - 18L * dayMs,
                firstSeenLevel = 52,
                lastObservedLevel = 59
            )
        )
        val levelUpMem = SketchbookMemoryRecord(
            id = "lv_59",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Toren reached level 59",
            caption = "Level 58 → 59",
            oldLevel = 58,
            newLevel = 59
        )
        val profMem = SketchbookMemoryRecord(
            id = "prof_alch_275",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - dayMs,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Alchemy 275",
            caption = "Alchemy 270 → 275",
            professionName = "Alchemy",
            oldSkill = 270,
            newSkill = 275,
            isMilestoneCrossing = true
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            baselines = baselines,
            memories = listOf(levelUpMem, profMem),
            nowMs = anchorMs
        )
        val firstMetEntry = timeline.chapters.flatMap { it.entries }
            .first { it.kind == CharacterStoryMomentKind.FIRST_SNAPSHOT }
        val levelEntry = timeline.chapters.flatMap { it.entries }
            .first { it.primaryMemoryId == "lv_59" }
        assertEquals(59, levelEntry.levelNumber)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = toren.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(levelUpMem, profMem),
                    activeCharacter = toren,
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

        // One-line Story summary replaces large journey card
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Level 52 → 59 · 19 days together")
        composeRule.onAllNodesWithTag("sketchbook_journey_story_lead", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_journey_expand_toggle", useUnmergedTree = true).assertCountEquals(0)

        // Portrait ONLY on "When we first met"
        composeRule.onNodeWithTag("sketchbook_story_portrait_${firstMetEntry.id}", useUnmergedTree = true)
            .assertIsDisplayed()

        // Level-up entry uses compact level number badge, NO portrait, NO "View memory"
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey(levelEntry.id)
        composeRule.onNodeWithTag("sketchbook_story_level_badge_${levelEntry.id}", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("59")))
        composeRule.onAllNodesWithTag("sketchbook_story_portrait_${levelEntry.id}", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("View memory", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun storySummaryLine_formatsLevelingEndgameAndAllCharactersConciseLines() {
        val levelingHero = hero(id = "hero_lv", name = "Toren", level = 59)
        val levelingKey = CampfireMemory.key(levelingHero)
        val levelingSummary = PersonalJourneyResolver.resolve(
            activeCharacter = levelingHero,
            filterByActiveHero = true,
            baselines = mapOf(
                levelingKey to CharacterHearthBaseline(levelingKey, levelingHero.id, anchorMs - 18L * dayMs, 52, 59)
            ),
            nowMs = anchorMs
        )
        assertEquals(
            "Level 52 → 59 · 19 days together",
            PersonalJourneyResolver.formatStorySummaryLine(levelingSummary, levelingHero)
        )

        val endgameHero = hero(id = "hero_60", name = "Kael", level = 60)
        val endgameKey = CampfireMemory.key(endgameHero)
        val endgameSummary = PersonalJourneyResolver.resolve(
            activeCharacter = endgameHero,
            filterByActiveHero = true,
            baselines = mapOf(
                endgameKey to CharacterHearthBaseline(endgameKey, endgameHero.id, anchorMs - 18L * dayMs, 60, 60)
            ),
            nowMs = anchorMs
        )
        assertEquals(
            "Level 60 · 19 days together",
            PersonalJourneyResolver.formatStorySummaryLine(endgameSummary, endgameHero)
        )

        val allSummary = PersonalJourneyResolver.resolve(
            activeCharacter = levelingHero,
            filterByActiveHero = false,
            baselines = mapOf(
                levelingKey to CharacterHearthBaseline(levelingKey, levelingHero.id, anchorMs - 18L * dayMs, 52, 59),
                endgameKey to CharacterHearthBaseline(endgameKey, endgameHero.id, anchorMs - 5L * dayMs, 60, 60)
            ),
            nowMs = anchorMs
        )
        assertEquals(
            "2 characters · 19 days together",
            PersonalJourneyResolver.formatStorySummaryLine(allSummary, levelingHero)
        )
    }

    @Test
    fun countsMatchExactlyAcrossCampfireEntryHelpersFilterChipsTabsAndKeepsakesHeader() {
        val toren = hero(id = "hero_toren", name = "Toren", wowClass = WowClass.SHAMAN, level = 59)
        val wita = hero(id = "hero_wita", name = "Wita", wowClass = WowClass.PRIEST, level = 24)
        val torenKey = CampfireMemory.key(toren)
        val witaKey = CampfireMemory.key(wita)

        val memories = listOf(
            // Visible Toren memory (1)
            gearMemory(
                id = "toren_ring",
                hero = toren,
                observedAtMs = anchorMs - 2L * dayMs,
                slot = GearSlot.FINGER1,
                incoming = EquippedSlotItem(GearSlot.FINGER1, 17713, "Blackstone Ring", 54, ItemRarity.RARE),
                outgoing = null
            ),
            // Hidden Toren utility swap (0)
            gearMemory(
                id = "toren_carrot",
                hero = toren,
                observedAtMs = anchorMs - dayMs,
                slot = GearSlot.TRINKET1,
                incoming = EquippedSlotItem(GearSlot.TRINKET1, 11122, "Carrot on a Stick", 45, ItemRarity.UNCOMMON),
                outgoing = null
            ),
            // Visible Wita memory (1)
            SketchbookMemoryRecord(
                id = "wita_lv24",
                characterId = wita.id,
                characterKey = witaKey,
                characterName = wita.name,
                wowClass = wita.wowClass,
                observedAtEpochMs = anchorMs - 3L * dayMs,
                kind = SketchbookMemoryKind.LEVEL_UP,
                headline = "Wita reached level 24",
                caption = "Level 23 → 24",
                oldLevel = 23,
                newLevel = 24
            )
        )
        val keepsakes = listOf(
            // Both characters earned LEVEL_10_SIGNPOST (counts once in All, once in Toren)
            HearthKeepsakeRecord(
                id = "ks_toren_10",
                kind = HearthKeepsakeKind.LEVEL_10_SIGNPOST,
                title = HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle,
                story = "Toren reached 10",
                characterId = toren.id,
                characterName = toren.name,
                observedValue = 10,
                earnedAtEpochMs = anchorMs - 15L * dayMs
            ),
            HearthKeepsakeRecord(
                id = "ks_wita_10",
                kind = HearthKeepsakeKind.LEVEL_10_SIGNPOST,
                title = HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle,
                story = "Wita reached 10",
                characterId = wita.id,
                characterName = wita.name,
                observedValue = 10,
                earnedAtEpochMs = anchorMs - 10L * dayMs
            ),
            // Wita-only keepsake
            HearthKeepsakeRecord(
                id = "ks_wita_20",
                kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
                title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
                story = "Wita reached 20",
                characterId = wita.id,
                characterName = wita.name,
                observedValue = 20,
                earnedAtEpochMs = anchorMs - 5L * dayMs
            ),
            // Shared Hearth account keepsake (appears in both Toren and All)
            HearthKeepsakeRecord(
                id = "ks_shared_lua",
                kind = HearthKeepsakeKind.FIRST_LUA_IMPORT,
                title = HearthKeepsakeKind.FIRST_LUA_IMPORT.defaultTitle,
                story = "First Lua import",
                characterId = HearthCompanion.SHARED_HEARTH_OWNER_ID,
                characterName = "Shared Hearth",
                earnedAtEpochMs = anchorMs - 12L * dayMs
            )
        )

        // Campfire entry helpers match Sketchbook hero & all counts exactly
        val heroVisiblePages = visibleSketchbookMemories(memories, toren.id, filterByActiveHero = true)
        val heroUnlocked = displayedUnlockedKeepsakesByKind(keepsakes, toren.id, filterByActiveHero = true)
        val allVisiblePages = visibleSketchbookMemories(memories, toren.id, filterByActiveHero = false)
        val allUnlocked = displayedUnlockedKeepsakesByKind(keepsakes, toren.id, filterByActiveHero = false)

        assertEquals(1, heroVisiblePages.size)
        assertEquals(2, heroUnlocked.size) // LEVEL_10_SIGNPOST + FIRST_LUA_IMPORT
        assertEquals(2, allVisiblePages.size)
        assertEquals(3, allUnlocked.size) // LEVEL_10_SIGNPOST + LEVEL_20_SATCHEL + FIRST_LUA_IMPORT

        val heroTotalKinds = HearthKeepsakeKind.visibleEntries(heroUnlocked.keys).size
        val allTotalKinds = HearthKeepsakeKind.visibleEntries(allUnlocked.keys).size
        val heroStoryCount = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            baselines = mapOf(torenKey to CharacterHearthBaseline(torenKey, toren.id, anchorMs - 18L * dayMs, 52, 59)),
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs
        ).totalEntryCount

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = toren.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = memories,
                    activeCharacter = toren,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = keepsakes,
                    characterHearthBaselines = mapOf(
                        torenKey to CharacterHearthBaseline(torenKey, toren.id, anchorMs - 18L * dayMs, 52, 59)
                    ),
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        val allStoryCount = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = false,
            baselines = mapOf(torenKey to CharacterHearthBaseline(torenKey, toren.id, anchorMs - 18L * dayMs, 52, 59)),
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs
        ).totalEntryCount

        // Hero filter: 1 visible page + 2 unlocked keepsakes = 3
        composeRule.onNodeWithTag("sketchbook_filter_hero").assertTextContains("Toren (3)", substring = true)
        // All filter: 2 visible pages + 3 unique unlocked keepsakes = 5
        composeRule.onNodeWithTag("sketchbook_filter_all").assertTextContains("All characters (5)", substring = true)
        // Tab counts match listed entries exactly
        composeRule.onNodeWithTag("sketchbook_tab_story").assertTextContains(heroStoryCount.toString(), substring = true)
        composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertTextContains("2/$heroTotalKinds", substring = true)

        // Keepsakes section header matches tab count
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2 / $heroTotalKinds unlocked")))

        // Switch to All characters: Story tab -> allStoryCount, Keepsakes tab & header -> 3/allTotalKinds
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertTextContains(allStoryCount.toString(), substring = true)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertTextContains("3/$allTotalKinds", substring = true)
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("3 / $allTotalKinds unlocked")))
    }

    @Test
    fun storySortOrder_persistsViaCallback_andOrderStoryChaptersReversesChaptersAndEntries() {
        val toren = hero(level = 59)
        val torenKey = CampfireMemory.key(toren)
        val olderLevel = SketchbookMemoryRecord(
            id = "lv_30",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 10L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Toren reached 30",
            caption = "Level 29 → 30",
            oldLevel = 29,
            newLevel = 30
        )
        val newerProf = SketchbookMemoryRecord(
            id = "prof_alch_150",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - dayMs,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Alchemy 150",
            caption = "Alchemy 145 → 150",
            professionName = "Alchemy",
            oldSkill = 145,
            newSkill = 150,
            isMilestoneCrossing = true
        )
        val resolved = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            memories = listOf(olderLevel, newerProf),
            nowMs = anchorMs
        )
        val oldestOrdered = orderStoryChapters(resolved.chapters, newestFirst = false)
        val newestOrdered = orderStoryChapters(resolved.chapters, newestFirst = true)
        val oldestFirstMemoryId = oldestOrdered.asSequence()
            .flatMap { it.entries.asSequence() }
            .firstNotNullOf { it.primaryMemoryId }
        val newestFirstMemoryId = newestOrdered.asSequence()
            .flatMap { it.entries.asSequence() }
            .firstNotNullOf { it.primaryMemoryId }
        assertEquals("lv_30", oldestFirstMemoryId)
        assertEquals("prof_alch_150", newestFirstMemoryId)

        val savedValues = mutableListOf<Boolean>()
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = toren.wowClass, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = listOf(olderLevel, newerProf),
                    activeCharacter = toren,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    savedSortNewestFirst = false,
                    onSavedSortNewestFirstChange = { savedValues += it },
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_story_sort_toggle")
            .assertTextContains("Oldest first", substring = true)
            .performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(true), savedValues)
    }

    @Test
    fun story_preservesEveryEntryKindAndDetail_includingBankInsightLegacyGearIncompleteLevelAndFriend() {
        val toren = hero(level = 59)
        val torenKey = CampfireMemory.key(toren)
        val bankWithGain = SketchbookMemoryRecord(
            id = "bank_gain",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 6L * dayMs,
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Alchemy stock ready",
            caption = "Checked against AH",
            recipeName = "Elixir of the Mongoose",
            recipeGainCopper = 42_500L
        )
        val bankNoGain = SketchbookMemoryRecord(
            id = "bank_nogain",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 5L * dayMs,
            kind = SketchbookMemoryKind.BANK_INSIGHT,
            headline = "Bank reagents updated",
            caption = "SavedVariables scan",
            recipeName = "Major Healing Potion"
        )
        val legacyGearNoIncoming = SketchbookMemoryRecord(
            id = "legacy_gear_raw",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 4L * dayMs,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Historical weapon note",
            caption = "Imported without item payload",
            scoreRoleLabel = "Enhancement",
            scoreDeltaPoints = 5.25,
            scoringContextLabel = "Enhancement Melee",
            alternateRoleLabel = "Restoration",
            alternateDeltaPoints = -1.5,
            statBreakdown = listOf("Strength" to 3.0, "Agility" to 2.25)
        )
        val incompleteLevel = SketchbookMemoryRecord(
            id = "incomplete_lv",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 3L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Reached level 58",
            caption = "Observed at login",
            oldLevel = null,
            newLevel = 58
        )
        val profTierWithRecipe = SketchbookMemoryRecord(
            id = "prof_tier_recipe",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Alchemy 275",
            caption = "Alchemy 270 → 275",
            professionName = "Alchemy",
            oldSkill = 270,
            newSkill = 275,
            recipeName = "Flask of the Titans",
            isMilestoneCrossing = true
        )
        val friendMem = SketchbookMemoryRecord(
            id = "friend_1",
            characterId = toren.id,
            characterKey = torenKey,
            characterName = toren.name,
            wowClass = toren.wowClass,
            observedAtEpochMs = anchorMs - dayMs,
            kind = SketchbookMemoryKind.FRIEND_PAIRED,
            headline = "Paired with friend",
            caption = "Shared hearth"
        )

        val timeline = CharacterStoryResolver.resolve(
            activeCharacter = toren,
            filterByActiveHero = true,
            memories = listOf(bankWithGain, bankNoGain, legacyGearNoIncoming, incompleteLevel, profTierWithRecipe, friendMem),
            nowMs = anchorMs
        )
        val entriesByMemId = timeline.chapters.flatMap { it.entries }.associateBy { it.primaryMemoryId }

        val bankGainEntry = entriesByMemId["bank_gain"]!!
        assertTrue(bankGainEntry.subtitle.contains("Elixir of the Mongoose"))
        assertTrue(bankGainEntry.subtitle.contains("vs selling materials"))

        val bankNoGainEntry = entriesByMemId["bank_nogain"]!!
        assertTrue(bankNoGainEntry.subtitle.contains("Around Major Healing Potion"))

        val legacyGearEntry = entriesByMemId["legacy_gear_raw"]!!
        assertTrue(legacyGearEntry.subtitle.contains("Enhancement: +5.25 pts"))
        assertTrue(legacyGearEntry.subtitle.contains("Scored with Enhancement Melee"))
        assertTrue(legacyGearEntry.subtitle.contains("Restoration: -1.50 pts"))
        assertTrue(legacyGearEntry.subtitle.contains("Strength +3.0"))

        val incompleteLvEntry = entriesByMemId["incomplete_lv"]!!
        assertEquals("Reached level 58", incompleteLvEntry.title)
        assertEquals(58, incompleteLvEntry.levelNumber)

        val profEntry = entriesByMemId["prof_tier_recipe"]!!
        assertTrue(profEntry.subtitle.contains("Flask of the Titans"))

        val friendEntry = entriesByMemId["friend_1"]!!
        assertTrue(friendEntry.subtitle.contains("Companion pairing for Toren"))
    }
}
