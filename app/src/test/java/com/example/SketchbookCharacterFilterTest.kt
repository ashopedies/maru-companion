package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.example.data.CampfireMemory
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.formatKeepsakeStoryText
import com.example.ui.components.keepsakeUnlockTriggerLabel
import com.example.ui.components.selectRepresentativeKeepsakesByKind
import com.example.ui.screens.CampfireScreen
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
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class SketchbookCharacterFilterTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_766_188_800_000L // Dec 2026 anchor

    private fun heroDrugLv57() = ForeverCharacter(
        id = "hero_drug",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 57,
        averageItemLevel = 54,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun heroWitaLv20() = ForeverCharacter(
        id = "hero_wita",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 20,
        averageItemLevel = 18,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun twoCharacterKeepsakes(drug: ForeverCharacter, wita: ForeverCharacter): Map<String, HearthKeepsakeRecord> =
        linkedMapOf(
            "ks_drug_10" to HearthKeepsakeRecord(
                id = "ks_drug_10",
                kind = HearthKeepsakeKind.LEVEL_10_SIGNPOST,
                title = HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 10_000L,
                isBaselineSighting = true
            ),
            "ks_drug_20" to HearthKeepsakeRecord(
                id = "ks_drug_20",
                kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
                title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 9_000L,
                isBaselineSighting = true
            ),
            "ks_drug_30" to HearthKeepsakeRecord(
                id = "ks_drug_30",
                kind = HearthKeepsakeKind.LEVEL_30_LANTERN,
                title = HearthKeepsakeKind.LEVEL_30_LANTERN.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 8_000L,
                isBaselineSighting = true
            ),
            "ks_drug_40" to HearthKeepsakeRecord(
                id = "ks_drug_40",
                kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
                title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 7_000L,
                isBaselineSighting = true
            ),
            "ks_drug_50" to HearthKeepsakeRecord(
                id = "ks_drug_50",
                kind = HearthKeepsakeKind.LEVEL_50_ASTROLABE,
                title = HearthKeepsakeKind.LEVEL_50_ASTROLABE.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 6_000L,
                isBaselineSighting = true
            ),
            "ks_wita_10" to HearthKeepsakeRecord(
                id = "ks_wita_10",
                kind = HearthKeepsakeKind.LEVEL_10_SIGNPOST,
                title = HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle,
                story = "Wita reached Level 10 (9 → 10) on Dec 20, 2026.",
                characterId = wita.id,
                characterName = wita.name,
                observedValue = 10,
                earnedAtEpochMs = anchorMs - 5_000L,
                isBaselineSighting = false
            ),
            "ks_wita_20" to HearthKeepsakeRecord(
                id = "ks_wita_20",
                kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
                title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
                story = "Wita reached Level 20 (19 → 20) on Dec 20, 2026.",
                characterId = wita.id,
                characterName = wita.name,
                observedValue = 20,
                earnedAtEpochMs = anchorMs - 4_000L,
                isBaselineSighting = false
            ),
            // Legacy record with unknown/blank character ownership must never be attributed to an active hero
            "ks_legacy_unknown" to HearthKeepsakeRecord(
                id = "ks_legacy_unknown",
                kind = HearthKeepsakeKind.LEVEL_55_PENNANT,
                title = HearthKeepsakeKind.LEVEL_55_PENNANT.defaultTitle,
                story = "Legacy pennant recorded before character ownership tracking.",
                characterId = "",
                characterName = "",
                observedValue = 55,
                earnedAtEpochMs = anchorMs - 20_000L,
                isBaselineSighting = true
            )
        )

    @Test
    fun selectRepresentativeKeepsakesByKind_prefersActiveHero_handlesDuplicatesAndBlankOwners() {
        val drug = heroDrugLv57()
        val wita = heroWitaLv20()
        val allRecords = twoCharacterKeepsakes(drug, wita).values.toList()

        // Character-specific mode for Wita: strictly 10 & 20 owned by Wita (never Drug's, never blank-owner legacy)
        val witaOnly = selectRepresentativeKeepsakesByKind(
            keepsakes = allRecords,
            activeCharacterId = wita.id,
            filterByActiveHero = true
        )
        assertEquals(setOf(HearthKeepsakeKind.LEVEL_10_SIGNPOST, HearthKeepsakeKind.LEVEL_20_SATCHEL), witaOnly.keys)
        assertEquals("ks_wita_10", witaOnly[HearthKeepsakeKind.LEVEL_10_SIGNPOST]?.id)
        assertEquals("ks_wita_20", witaOnly[HearthKeepsakeKind.LEVEL_20_SATCHEL]?.id)

        // All characters mode while viewing Wita: unique count = 6, shared kinds prefer Wita (not last-wins Drug)
        val combinedForWita = selectRepresentativeKeepsakesByKind(
            keepsakes = allRecords,
            activeCharacterId = wita.id,
            filterByActiveHero = false
        )
        assertEquals(6, combinedForWita.size)
        assertEquals("ks_wita_10", combinedForWita[HearthKeepsakeKind.LEVEL_10_SIGNPOST]?.id)
        assertEquals("ks_wita_20", combinedForWita[HearthKeepsakeKind.LEVEL_20_SATCHEL]?.id)
        assertEquals("ks_drug_40", combinedForWita[HearthKeepsakeKind.LEVEL_40_BRIDLE]?.id)
        assertEquals("ks_legacy_unknown", combinedForWita[HearthKeepsakeKind.LEVEL_55_PENNANT]?.id)

        // All characters mode while viewing Drug: shared kinds prefer Drug over Wita
        val combinedForDrug = selectRepresentativeKeepsakesByKind(
            keepsakes = allRecords,
            activeCharacterId = drug.id,
            filterByActiveHero = false
        )
        assertEquals(6, combinedForDrug.size)
        assertEquals("ks_drug_10", combinedForDrug[HearthKeepsakeKind.LEVEL_10_SIGNPOST]?.id)
        assertEquals("ks_drug_20", combinedForDrug[HearthKeepsakeKind.LEVEL_20_SATCHEL]?.id)

        // All characters mode with no active hero: confirmed crossing (Wita) deterministically beats baseline (Drug)
        val combinedNoHero = selectRepresentativeKeepsakesByKind(
            keepsakes = allRecords,
            activeCharacterId = null,
            filterByActiveHero = false
        )
        assertEquals(6, combinedNoHero.size)
        assertEquals("ks_wita_20", combinedNoHero[HearthKeepsakeKind.LEVEL_20_SATCHEL]?.id)
    }

    @Test
    fun formatKeepsakeStoryText_usesHonestNaturalCopy_withoutInventingDatesOrBaselineJargon() {
        val drug = heroDrugLv57()
        val baselineLv30 = HearthKeepsakeRecord(
            id = "ks_drug_30",
            kind = HearthKeepsakeKind.LEVEL_30_LANTERN,
            title = HearthKeepsakeKind.LEVEL_30_LANTERN.defaultTitle,
            story = "Maru noted Drug Freeyth at Level 57 on Dec 19, 2026.",
            characterId = drug.id,
            characterName = drug.name,
            observedValue = 57,
            earnedAtEpochMs = anchorMs,
            isBaselineSighting = true
        )
        val crossingLv30 = baselineLv30.copy(
            id = "ks_drug_30_cross",
            observedValue = 30,
            isBaselineSighting = false
        )
        val baselineProf = HearthKeepsakeRecord(
            id = "ks_drug_prof",
            kind = HearthKeepsakeKind.PROF_ALCHEMY_300,
            title = HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle,
            story = "Maru first saw Drug Freeyth at Alchemy 300/300 on Dec 19, 2026.",
            characterId = drug.id,
            characterName = drug.name,
            professionName = "Alchemy",
            observedValue = 300,
            earnedAtEpochMs = anchorMs,
            isBaselineSighting = true
        )

        assertEquals(
            "Already achieved when Maru met Drug Freeyth at level 57.",
            formatKeepsakeStoryText(baselineLv30, includeCharacterName = true)
        )
        assertEquals(
            "Already achieved when Maru first saw you at level 57.",
            formatKeepsakeStoryText(baselineLv30, includeCharacterName = false)
        )
        assertEquals(
            "Maru was there when Drug Freeyth reached level 30.",
            formatKeepsakeStoryText(crossingLv30, includeCharacterName = true)
        )
        assertEquals(
            "Maru was there for level 30.",
            formatKeepsakeStoryText(crossingLv30, includeCharacterName = false)
        )
        assertEquals(
            "Maru first saw Drug Freeyth at Alchemy 300/300.",
            formatKeepsakeStoryText(baselineProf, includeCharacterName = true)
        )
        assertFalse(keepsakeUnlockTriggerLabel(baselineLv30).contains("Baseline", ignoreCase = true))
        assertTrue(keepsakeUnlockTriggerLabel(baselineLv30).startsWith("Already earned"))
        assertTrue(keepsakeUnlockTriggerLabel(crossingLv30).startsWith("Unlocked"))
    }

    @Test
    fun twoCharacterSketchbook_defaultsToActiveCharacter_switchesCleanly_andProtectsUnseenState() {
        val drug = heroDrugLv57()
        val wita = heroWitaLv20()
        val keepsakes = twoCharacterKeepsakes(drug, wita)
        val totalActive = HearthKeepsakeKind.activeEntries.size

        var currentHero by mutableStateOf(wita)
        var acknowledged by mutableStateOf(emptySet<String>())

        composeRule.setContent {
            val hero = currentHero
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(hero.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(drug, wita),
                            region = WowRegion.EU,
                            ruleset = WowRuleset.Normal,
                            faction = WowFaction.HORDE,
                            campfireMemory = CampfireMemory(hero, null, anchorMs - 60_000L, null),
                            hearthKeepsakes = keepsakes,
                            acknowledgedArrivalKeys = acknowledged
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = { key -> acknowledged = acknowledged + key },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Campfire button & pill for Lv 20 Wita match Wita's 2/32 keepsakes (not Drug's 5/32 or combined 6/32)
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_prompt_controls")
        composeRule.onNodeWithText("Sketchbook (2)", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_sketchbook_keepsake_pill", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2/$totalActive")))
        composeRule.onNodeWithTag("campfire_sketchbook_new_badge", useUnmergedTree = true).assertIsDisplayed()

        // 2. Opening Sketchbook defaults to Wita with active hero chip first and "All characters" renamed
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_filter_hero").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_filter_all").assertIsNotSelected()
        composeRule.onNodeWithTag("sketchbook_filter_all", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("All characters (6)")))
        composeRule.onAllNodesWithText("All hearth", substring = true, useUnmergedTree = true).assertCountEquals(0)

        // Hero chip appears before "All characters" chip
        val heroLeft = composeRule.onNodeWithTag("sketchbook_filter_hero").fetchSemanticsNode().boundsInRoot.left
        val allLeft = composeRule.onNodeWithTag("sketchbook_filter_all").fetchSemanticsNode().boundsInRoot.left
        assertTrue("Active character filter chip must come before All characters", heroLeft < allLeft)

        // Level milestones show 2 / 7 for Wita and Lv 30/40/50 remain locked on the Keepsakes tab
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_level_milestones")
        composeRule.onNodeWithTag("sketchbook_keepsake_category_level_milestones", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("2 / 7")))
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_slot_level_30_lantern")
        composeRule.onNodeWithTag("sketchbook_keepsake_slot_level_30_lantern", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_slot_level_40_bridle")
        composeRule.onNodeWithTag("sketchbook_keepsake_slot_level_40_bridle", useUnmergedTree = true).assertIsDisplayed()
        // Reuses existing overlay_keepsake_mount artwork thumbnail even on locked slot
        composeRule.onNodeWithTag("sketchbook_keepsake_artwork_level_40_bridle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_slot_level_50_astrolabe")
        composeRule.onNodeWithTag("sketchbook_keepsake_slot_level_50_astrolabe", useUnmergedTree = true).assertIsDisplayed()

        // 3. Switch to "All characters": sees 6 unique keepsakes (5/7 + blank-owner Lv 55 = 6/7), prefers Wita for shared Lv 20, shows Drug for Lv 40
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("hearth_table_keepsakes_header")
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("6 / $totalActive unlocked")))
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_ks_wita_20")
        composeRule.onNodeWithTag("sketchbook_keepsake_ks_wita_20", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_keepsake_ks_wita_20", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_placement", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Also earned by", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_other_ks_drug_20", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(hasText("Already achieved when Maru met Drug Freeyth at level 57."))
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // Dismissing keepsake dialog preserves "All characters" filter
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("sketchbook_filter_controls")
        composeRule.onNodeWithTag("sketchbook_filter_all").assertIsSelected()

        // Opening Drug's Lv 40 bridle in All characters mode does NOT clear Drug's unseen flag
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_ks_drug_40")
        composeRule.onNodeWithTag("sketchbook_keepsake_ks_drug_40", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodes(
            hasAnyAncestor(isDialog()) and hasText("Baseline", substring = true, ignoreCase = true),
            useUnmergedTree = true
        ).assertCountEquals(0)
        composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("maru_sketchbook_sheet")) and hasText("Baseline", substring = true, ignoreCase = true),
            useUnmergedTree = true
        ).assertCountEquals(0)
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // 4. Close Wita's Sketchbook: marks only Wita's keepsakes seen, never Drug's
        composeRule.onNodeWithTag("close_sketchbook_sheet").performClick()
        composeRule.waitForIdle()
        assertTrue("keepsake_seen|ks_wita_10" in acknowledged)
        assertTrue("keepsake_seen|ks_wita_20" in acknowledged)
        assertFalse("keepsake_seen|ks_drug_30" in acknowledged)
        assertFalse("keepsake_seen|ks_drug_40" in acknowledged)

        // 5. Switch active character to Drug: Campfire shows Drug's 5/32 + New badge, Sketchbook defaults to Drug (5/7)
        composeRule.runOnUiThread { currentHero = drug }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_prompt_controls")
        composeRule.onNodeWithText("Sketchbook (5)", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_sketchbook_keepsake_pill", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("5/$totalActive")))
        composeRule.onNodeWithTag("campfire_sketchbook_new_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_filter_hero").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_level_milestones")
        composeRule.onNodeWithTag("sketchbook_keepsake_category_level_milestones", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("5 / 7")))
    }

    @Test
    fun sketchbook_preservesAllCharactersFilter_whenInspectingGearMemoryAndReturning() {
        val drug = heroDrugLv57()
        val wita = heroWitaLv20()
        val incomingWand = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 5246,
            name = "Excavation Rod",
            itemLevel = 22,
            rarity = ItemRarity.UNCOMMON
        )
        val witaGearMemory = SketchbookMemoryRecord(
            id = "mem_wita_wand",
            characterId = wita.id,
            characterKey = CampfireMemory.key(wita),
            characterName = wita.name,
            wowClass = wita.wowClass,
            observedAtEpochMs = anchorMs - 3_000L,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "New wand equipped",
            caption = "Picked up Excavation Rod.",
            incomingItem = incomingWand,
            scoreRoleLabel = "Shadow",
            scoreDeltaPoints = 12.5
        )
        val drugLevelMemory = SketchbookMemoryRecord(
            id = "mem_drug_level",
            characterId = drug.id,
            characterKey = CampfireMemory.key(drug),
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - 1_000L,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Reached Level 57",
            caption = "Closer to the summit.",
            oldLevel = 56,
            newLevel = 57
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = wita.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(wita.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = wita,
                            characters = listOf(drug, wita),
                            campfireMemory = CampfireMemory(wita, null, anchorMs - 60_000L, null),
                            sketchbookMemories = listOf(witaGearMemory, drugLevelMemory)
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_prompt_controls")
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_filter_hero").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_filter_all").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_mem_wita_wand")
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_mem_wita_wand").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_filter_all").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
    }

    @Test
    fun existingTwoCharacterSave_roundTripsWithoutDuplicatingOrReassigningKeepsakes() {
        val drug = heroDrugLv57()
        val wita = heroWitaLv20()
        val keepsakes = twoCharacterKeepsakes(drug, wita)

        val bundle = MaruTransferBundle(
            exportedAtEpochMs = anchorMs,
            preferences = null,
            characters = listOf(drug, wita),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(hearthKeepsakes = keepsakes)
        )
        val encoded = PhoneTransferCodec.encodeBundle(bundle)
        val restored = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()

        assertEquals(keepsakes.size, restored.personalState.hearthKeepsakes.size)
        keepsakes.forEach { (id, original) ->
            val roundTripped = restored.personalState.hearthKeepsakes[id]
            assertNotNull(roundTripped)
            assertEquals(original.kind, roundTripped!!.kind)
            assertEquals(original.characterId, roundTripped.characterId)
            assertEquals(original.characterName, roundTripped.characterName)
            assertEquals(original.earnedAtEpochMs, roundTripped.earnedAtEpochMs)
            assertEquals(original.isBaselineSighting, roundTripped.isBaselineSighting)
            assertEquals(original.observedValue, roundTripped.observedValue)
        }
    }

    @Test
    fun sketchbook_withNoActiveCharacter_showsAllCharactersCollectionGracefully() {
        val drug = heroDrugLv57()
        val wita = heroWitaLv20()
        val keepsakes = twoCharacterKeepsakes(drug, wita).values.toList()

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = emptyList(),
                    activeCharacter = null,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = anchorMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = keepsakes,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("maru_sketchbook_sheet", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("All characters", substring = true)))
        composeRule.onAllNodesWithTag("sketchbook_filter_hero", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("6 / ${HearthKeepsakeKind.activeEntries.size} unlocked")))
    }
}
