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
 * 1. Three clear tabs (Story default, Pages, Keepsakes) with the retirement shelf under Keepsakes.
 * 2. Newest-first Pages list without Prev/Next pager, direct tap-to-compare, and preserved details.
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

        // Three clear tabs; Story opens first
        composeRule.onNodeWithTag("sketchbook_tab_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_tab_pages").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertIsDisplayed()

        // Retirement shelf is NOT on Story or Pages
        composeRule.onAllNodesWithTag("sketchbook_retirement_shelf").assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_tab_pages").performClick()
        composeRule.waitForIdle()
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
        composeRule.onNodeWithTag("sketchbook_tab_pages").performClick()
        composeRule.waitForIdle()

        // No Prev/Next pager controls
        composeRule.onAllNodesWithTag("sketchbook_prev_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_next_page_btn", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_page_indicator", useUnmergedTree = true).assertCountEquals(0)

        // Newest-first ordering verified by vertical position
        val newestTop = composeRule.onNodeWithTag("sketchbook_memory_gear_newest").getUnclippedBoundsInRoot().top
        val friendTop = composeRule.onNodeWithTag("sketchbook_memory_friend_paired_1").getUnclippedBoundsInRoot().top
        assertTrue("Expected newest gear entry above older friend entry", newestTop < friendTop)

        // Details previously only in single-page view remain visible on the row and in comparison
        composeRule.onNodeWithTag("sketchbook_page_score_delta_gear_newest", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("+18.5", substring = true)
        composeRule.onNodeWithTag("sketchbook_page_scoring_context_gear_newest", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Enhancement Melee", substring = true)
        composeRule.onNodeWithText("Restoration: -2.40 pts", useUnmergedTree = true).assertIsDisplayed()

        // Tapping gear row opens comparison and saves scroll position + assumptions
        composeRule.onNodeWithTag("sketchbook_memory_gear_newest").performClick()
        composeRule.waitForIdle()
        assertEquals("gear_newest", inspectedMemId)
        assertNotNull(inspectedSheet)
        assertNotNull(savedScroll)
        val assumptions = inspectedSheet!!.swapComparison!!.scoringAssumptions.orEmpty()
        assertTrue(assumptions.contains("Enhancement Melee"))
        assertTrue(assumptions.contains("Restoration"))

        // FRIEND_PAIRED and BANK_INSIGHT details remain reachable in Pages
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("page_friend_paired_1")
        composeRule.onNodeWithText("Companion pairing for Toren", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("page_bank_insight_1")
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
        composeRule.onNodeWithTag("sketchbook_tab_pages").assertTextContains("1", substring = true)
        composeRule.onAllNodesWithText("Carrot on a Stick", substring = true, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Fishing Pole", substring = true, useUnmergedTree = true).assertCountEquals(0)

        composeRule.onNodeWithTag("sketchbook_tab_pages").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_memory_real_ring").assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_memory_util_carrot").assertCountEquals(0)
        composeRule.onAllNodesWithTag("sketchbook_memory_util_fishing").assertCountEquals(0)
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

        // Pages tab also renders compact level badge for level-up row
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_tab_pages").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_page_level_badge_lv_59", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasAnyDescendant(hasText("59")))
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

        // Hero filter: 1 visible page + 2 unlocked keepsakes = 3
        composeRule.onNodeWithTag("sketchbook_filter_hero").assertTextContains("Toren (3)", substring = true)
        // All filter: 2 visible pages + 3 unique unlocked keepsakes = 5
        composeRule.onNodeWithTag("sketchbook_filter_all").assertTextContains("All characters (5)", substring = true)
        // Tab counts match listed entries exactly
        composeRule.onNodeWithTag("sketchbook_tab_story").assertTextContains(heroStoryCount.toString(), substring = true)
        composeRule.onNodeWithTag("sketchbook_tab_pages").assertTextContains("1", substring = true)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertTextContains("2/$heroTotalKinds", substring = true)

        // Keepsakes section header matches tab count
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2 / $heroTotalKinds unlocked")))

        // Switch to All characters: Pages tab -> 2, Keepsakes tab & header -> 3/allTotalKinds
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_tab_pages").assertTextContains("2", substring = true)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").assertTextContains("3/$allTotalKinds", substring = true)
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("3 / $allTotalKinds unlocked")))
    }
}
