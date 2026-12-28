package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingMemory
import com.example.data.MaruGreetingSelection
import com.example.data.MaruGreetingSelector
import com.example.data.MaruGreetingTrigger
import com.example.data.MaruRemembersEngine
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyncSourceOutcome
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
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class MaruRemembersTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_766_188_800_000L
    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs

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

    private fun witaWandMemory(wita: ForeverCharacter): SketchbookMemoryRecord = SketchbookMemoryRecord(
        id = "mem_wita_wand_1",
        characterId = wita.id,
        characterKey = CampfireMemory.key(wita),
        characterName = wita.name,
        wowClass = wita.wowClass,
        observedAtEpochMs = anchorMs - 10L * dayMs,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "Wita finally replaced a wand",
        caption = "Replaced Lesser Magic Wand · +4.2 pts",
        incomingItem = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 11288,
            name = "Greater Magic Wand",
            itemLevel = 18,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(weaponDps = 17.5)
        ),
        outgoingItem = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 11287,
            name = "Lesser Magic Wand",
            itemLevel = 10,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(weaponDps = 11.3)
        ),
        scoreRoleLabel = "Shadow Priest",
        scoreDeltaPoints = 4.2,
        statBreakdown = listOf("Weapon DPS" to 4.2)
    )

    private fun drugAlchemyMemory(drug: ForeverCharacter): SketchbookMemoryRecord = SketchbookMemoryRecord(
        id = "mem_drug_alch_225",
        characterId = drug.id,
        characterKey = CampfireMemory.key(drug),
        characterName = drug.name,
        wowClass = drug.wowClass,
        observedAtEpochMs = anchorMs - 16L * dayMs,
        kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
        headline = "Drug crossed Alchemy 225",
        caption = "Alchemy 220 → 226 · Confirmed milestone",
        professionName = "Alchemy",
        oldSkill = 220,
        newSkill = 226,
        isMilestoneCrossing = true
    )

    private fun drugLevel40Memory(drug: ForeverCharacter): SketchbookMemoryRecord = SketchbookMemoryRecord(
        id = "mem_drug_lv40",
        characterId = drug.id,
        characterKey = CampfireMemory.key(drug),
        characterName = drug.name,
        wowClass = drug.wowClass,
        observedAtEpochMs = anchorMs - 20L * dayMs,
        kind = SketchbookMemoryKind.LEVEL_UP,
        headline = "Drug reached Level 40",
        caption = "Level 39 → 40",
        oldLevel = 39,
        newLevel = 40,
        isMilestoneCrossing = true
    )

    @Test
    fun quietVisit_withHistoricalMemories_generatesGroundedCharacterSpecificReminiscence() {
        val wita = heroWitaLv20()
        val drug = heroDrugLv57()
        val memories = listOf(witaWandMemory(wita), drugAlchemyMemory(drug), drugLevel40Memory(drug))

        val witaSelection = MaruRemembersEngine.selectQuietMemoryIfEligible(
            MaruGreetingContext(
                activeHero = wita,
                hasExistingBaseline = true,
                sketchbookMemories = memories,
                nowMs = anchorMs,
                visitSeed = "wita-visit-1"
            ),
            forceMemoryCadence = true
        )
        assertNotNull(witaSelection)
        assertEquals(MaruGreetingTrigger.QUIET_MEMORY, witaSelection!!.trigger)
        assertEquals("mem_wita_wand_1", witaSelection.linkedMemoryId)
        assertTrue(
            "Wita's reminiscence must stay grounded in Wita's wand memory: ${witaSelection.text}",
            witaSelection.text!!.contains("Wita") || witaSelection.text!!.contains("Wand")
        )
        assertFalse("Wita must never receive Drug's Alchemy memory", witaSelection.text!!.contains("Alchemy"))

        val drugSelection = MaruRemembersEngine.selectQuietMemoryIfEligible(
            MaruGreetingContext(
                activeHero = drug,
                hasExistingBaseline = true,
                sketchbookMemories = memories,
                nowMs = anchorMs,
                visitSeed = "drug-visit-1"
            ),
            forceMemoryCadence = true
        )
        assertNotNull(drugSelection)
        assertTrue(
            "Drug's reminiscence must link only to Drug's memories",
            drugSelection!!.linkedMemoryId in setOf("mem_drug_alch_225", "mem_drug_lv40")
        )
        assertFalse("Drug must never receive Wita's wand memory", drugSelection.text!!.contains("Wita"))
    }

    @Test
    fun baselineObservationsOnly_neverBecomeInventedWitnessedMemories() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val baselineOnlyKeepsakes = listOf(
            HearthKeepsakeRecord(
                id = "ks_drug_40",
                kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
                title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 2L * dayMs,
                isBaselineSighting = true
            ),
            HearthKeepsakeRecord(
                id = "ks_drug_50",
                kind = HearthKeepsakeKind.LEVEL_50_ASTROLABE,
                title = HearthKeepsakeKind.LEVEL_50_ASTROLABE.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 2L * dayMs,
                isBaselineSighting = true
            )
        )
        val baseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = anchorMs - 2L * dayMs,
            firstSeenLevel = 57,
            lastObservedLevel = 57
        )

        val candidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = drug,
                hasExistingBaseline = true,
                sketchbookMemories = emptyList(),
                hearthKeepsakes = baselineOnlyKeepsakes,
                baseline = baseline,
                nowMs = anchorMs,
                visitSeed = "baseline-check"
            ),
            drug
        )
        assertTrue("Baseline-only sightings must produce zero invented memory candidates, got $candidates", candidates.isEmpty())

        val visitSelection = MaruGreetingSelector.selectQuietVisit(
            MaruGreetingContext(
                activeHero = drug,
                hasExistingBaseline = true,
                sketchbookMemories = emptyList(),
                hearthKeepsakes = baselineOnlyKeepsakes,
                baseline = baseline,
                nowMs = anchorMs,
                visitSeed = "baseline-visit"
            )
        )
        assertEquals(MaruGreetingTrigger.QUIET_AMBIENT, visitSelection.trigger)
        assertNull(visitSelection.linkedMemoryId)
        assertNull(visitSelection.linkedKeepsakeId)
    }

    @Test
    fun noAvailableMemories_fallsBackToQuietAmbientWithoutInventingAnything() {
        val wita = heroWitaLv20()
        val memSel = MaruRemembersEngine.selectQuietMemoryIfEligible(
            MaruGreetingContext(
                activeHero = wita,
                hasExistingBaseline = true,
                sketchbookMemories = emptyList(),
                hearthKeepsakes = emptyList(),
                nowMs = anchorMs,
                visitSeed = "empty-memories"
            ),
            forceMemoryCadence = true
        )
        assertNull(memSel)

        val fallback = MaruGreetingSelector.selectQuietVisit(
            MaruGreetingContext(
                activeHero = wita,
                hasExistingBaseline = true,
                nowMs = anchorMs,
                visitSeed = "empty-memories"
            )
        )
        assertEquals(MaruGreetingTrigger.QUIET_AMBIENT, fallback.trigger)
        assertFalse(fallback.hasInteractiveDetail)
    }

    @Test
    fun avoidsRepeatingSameMemoryOrConsecutiveReminiscences_andPreservesQuietMoments() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val memories = listOf(drugAlchemyMemory(drug), drugLevel40Memory(drug))
        val baseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = anchorMs - 30L * dayMs,
            firstSeenLevel = 52,
            lastObservedLevel = 57
        )

        var greetingMem = MaruGreetingMemory()
        var previousTrigger: MaruGreetingTrigger? = null
        var memoryCount = 0
        var ambientCount = 0
        var silenceCount = 0
        val seenMemoryLineIds = mutableListOf<String>()

        for (i in 0 until 16) {
            val ts = anchorMs + i * 12L * hourMs
            val sel = MaruGreetingSelector.selectQuietVisit(
                MaruGreetingContext(
                    activeHero = drug,
                    hasExistingBaseline = true,
                    sketchbookMemories = memories,
                    baseline = baseline,
                    memory = greetingMem,
                    nowMs = ts,
                    previousVisitEpochMs = ts - 12L * hourMs,
                    visitSeed = "$drugKey|visit|$i|$ts"
                )
            )
            if (sel.trigger == MaruGreetingTrigger.QUIET_MEMORY) {
                assertNotEquals(
                    "Reminiscences must not occur on two consecutive quiet visits",
                    MaruGreetingTrigger.QUIET_MEMORY,
                    previousTrigger
                )
                memoryCount++
                seenMemoryLineIds += requireNotNull(sel.lineId)
            } else if (sel.isSilence) {
                silenceCount++
            } else {
                ambientCount++
            }
            if (!sel.isSilence) {
                previousTrigger = sel.trigger
            }
            greetingMem = greetingMem.recordShown(
                lineId = sel.lineId,
                ideaGroup = sel.ideaGroup,
                isSilence = sel.isSilence,
                epochMs = ts,
                countsTowardAmbientSilence = sel.trigger == MaruGreetingTrigger.QUIET_AMBIENT ||
                    sel.trigger == MaruGreetingTrigger.QUIET_MEMORY
            )
        }

        assertTrue("Expected at least one memory reminiscence across 16 quiet visits", memoryCount >= 1)
        assertTrue("Expected Maru to still enjoy ordinary ambient moments", ambientCount >= 3)
        assertTrue("Expected Maru to still enjoy silent quiet naps", silenceCount >= 2)
        assertEquals(
            "Memory sentences should not repeat while unseen variants remain",
            seenMemoryLineIds.size,
            seenMemoryLineIds.toSet().size
        )
    }

    @Test
    fun syncError_preventsReminiscence_andGuildOrArrivalTakesPrecedence() {
        val drug = heroDrugLv57()
        val memories = listOf(drugAlchemyMemory(drug))
        val failedSyncSel = MaruRemembersEngine.selectQuietMemoryIfEligible(
            MaruGreetingContext(
                activeHero = drug,
                armoryOutcome = SyncSourceOutcome.FAILED,
                hasExistingBaseline = true,
                sketchbookMemories = memories,
                nowMs = anchorMs,
                visitSeed = "sync-err"
            ),
            forceMemoryCadence = true
        )
        assertNull("Sync errors must block memory reminiscence", failedSyncSel)

        // Higher-priority guild celebration takes precedence over quiet memories on CampfireScreen
        val drugKey = CampfireMemory.key(drug)
        val guildSlug = "dahna-and-friends"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val guildProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "Dahna And Friends"
        )
        val snap1 = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "Dahna And Friends",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug Freeyth", 57, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("wita", "Wita", 19, WowClass.PRIEST, 1, "Member")
            ),
            observedAtEpochMs = anchorMs - hourMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val snap2 = snap1.copy(
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug Freeyth", 57, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("wita", "Wita", 20, WowClass.PRIEST, 1, "Member")
            ),
            observedAtEpochMs = anchorMs
        )
        val guildRecord: FollowedGuildRecord = GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2)

        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            savedArmoryProfile = guildProfile,
            followedGuilds = listOf(guildRecord),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 10L * dayMs, 52, 57)
            ),
            sketchbookMemories = memories,
            campfireMemory = CampfireMemory(drug, null, anchorMs - hourMs)
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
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
        composeRule.onAllNodesWithTag("campfire_quiet_memory_tap", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_quiet_greeting", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun tappingGearMemory_opensImmutableComparisonDetail_andStaysStableAcrossRecomposition() {
        val wita = heroWitaLv20()
        val witaKey = CampfireMemory.key(wita)
        val wandMem = witaWandMemory(wita)
        val pinnedMemory = CampfirePinnedGreeting(
            characterKey = witaKey,
            selection = MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_MEMORY,
                lineId = "mem.wand.${wandMem.id}.v1",
                ideaGroup = "memory.wand.${wandMem.id}",
                text = "Remember Wita's first wand upgrade?",
                isSilence = false,
                linkedMemoryId = wandMem.id
            ),
            recordKey = "$witaKey|QUIET_MEMORY|$anchorMs|mem.wand.${wandMem.id}.v1|"
        )

        var renderedState by mutableStateOf(
            MaruUiState(
                activeCharacter = wita,
                characters = listOf(wita),
                characterHearthBaselines = mapOf(
                    witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 14L * dayMs, 12, 20)
                ),
                campfireMemory = CampfireMemory(wita, null, anchorMs - 3L * hourMs),
                sketchbookMemories = listOf(wandMem),
                pinnedCampfireGreeting = pinnedMemory,
                lastAppOpenEpochMs = anchorMs - hourMs,
                previousSessionOpenEpochMs = anchorMs - hourMs
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    CampfireScreen(
                        uiState = renderedState,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onPinCampfireGreeting = { pin ->
                            renderedState = renderedState.copy(pinnedCampfireGreeting = pin)
                        },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Remember Wita's first wand upgrade?")

        // Ordinary state recomposition must not change the displayed reminiscence
        composeRule.runOnUiThread {
            renderedState = renderedState.copy(marketHistoryRevision = renderedState.marketHistoryRevision + 1L)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Remember Wita's first wand upgrade?")

        // Tapping the memory reaction opens the exact original wand comparison detail
        composeRule.onNodeWithTag("campfire_quiet_memory_tap", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketch_detail_transition_line", useUnmergedTree = true).assertIsDisplayed()

        // Closing returns cleanly to Campfire with Wita still active
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_active_character_title", useUnmergedTree = true)
            .assertTextEquals("Wita")
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Remember Wita's first wand upgrade?")
    }

    @Test
    fun tappingProfessionMemory_opensSketchbookOnExactPage_andUnlinkedAmbientIsNotMemoryTappable() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val alchMem = drugAlchemyMemory(drug)
        val lv40Mem = drugLevel40Memory(drug)
        val pinnedProfMemory = CampfirePinnedGreeting(
            characterKey = drugKey,
            selection = MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_MEMORY,
                lineId = "mem.prof.${alchMem.id}.v1",
                ideaGroup = "memory.prof.alchemy",
                text = "Alchemy has been quite a journey.",
                isSilence = false,
                linkedMemoryId = alchMem.id
            ),
            recordKey = "$drugKey|QUIET_MEMORY|$anchorMs|mem.prof.${alchMem.id}.v1|"
        )

        var renderedState by mutableStateOf(
            MaruUiState(
                activeCharacter = drug,
                characters = listOf(drug),
                characterHearthBaselines = mapOf(
                    drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 30L * dayMs, 38, 57)
                ),
                campfireMemory = CampfireMemory(drug, null, anchorMs - 3L * hourMs),
                sketchbookMemories = listOf(lv40Mem, alchMem),
                acknowledgedArrivalKeys = setOf("prof_milestone|${alchMem.id}"),
                pinnedCampfireGreeting = pinnedProfMemory,
                lastAppOpenEpochMs = anchorMs - hourMs,
                previousSessionOpenEpochMs = anchorMs - hourMs
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = renderedState,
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
        composeRule.onNodeWithTag("campfire_quiet_memory_tap", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maru_sketchbook_sheet", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_story", useUnmergedTree = true).assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${alchMem.id}", useUnmergedTree = true).assertIsDisplayed()

        // Close sketchbook -> back on Campfire
        composeRule.onNodeWithTag("close_sketchbook_sheet", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()

        // Switch to an unlinked ambient greeting -> text must NOT have memory tap affordance
        composeRule.runOnUiThread {
            renderedState = renderedState.copy(
                pinnedCampfireGreeting = CampfirePinnedGreeting(
                    characterKey = drugKey,
                    selection = MaruGreetingSelection(
                        trigger = MaruGreetingTrigger.QUIET_AMBIENT,
                        lineId = "ambient.hearth.pine_knot",
                        ideaGroup = "hearth_fire",
                        text = "Pine knot popped. Nearly moved.",
                        isSilence = false
                    ),
                    recordKey = "$drugKey|QUIET_AMBIENT|$anchorMs|ambient.hearth.pine_knot|"
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Pine knot popped. Nearly moved.")
        composeRule.onAllNodesWithTag("campfire_quiet_memory_tap", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun multiEquipmentDay_profession300Mastery_unifiedMilestoneCooldown_andMultiDayWarmth() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val sameDayBaseMs = anchorMs - 6L * dayMs

        val gearSwap1 = SketchbookMemoryRecord(
            id = "mem_drug_gear_a",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = sameDayBaseMs,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Drug equipped Elemental Raiment",
            caption = "Replaced old mail",
            incomingItem = EquippedSlotItem(GearSlot.CHEST, 16666, "Vest of Elements", 63, ItemRarity.RARE, stats = CharacterStats(intellect = 15.0)),
            outgoingItem = EquippedSlotItem(GearSlot.CHEST, 12001, "Worn Mail", 48, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 5.0)),
            scoreDeltaPoints = 6.5
        )
        val gearSwap2 = SketchbookMemoryRecord(
            id = "mem_drug_gear_b",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = sameDayBaseMs + 2L * hourMs,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Drug equipped Pauldrons of Elements",
            caption = "Replaced old shoulders",
            incomingItem = EquippedSlotItem(GearSlot.SHOULDERS, 16669, "Pauldrons of Elements", 60, ItemRarity.RARE, stats = CharacterStats(intellect = 10.0)),
            outgoingItem = EquippedSlotItem(GearSlot.SHOULDERS, 12002, "Old Mantle", 45, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 3.0)),
            scoreDeltaPoints = 4.0
        )
        val alch300 = SketchbookMemoryRecord(
            id = "mem_drug_alch_300",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = anchorMs - 9L * dayMs,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Drug reached Alchemy 300",
            caption = "Alchemy 295 → 300 · Mastered",
            professionName = "Alchemy",
            oldSkill = 295,
            newSkill = 300,
            isMilestoneCrossing = true
        )
        val lv40Mem = drugLevel40Memory(drug)
        val lv40Keepsake = HearthKeepsakeRecord(
            id = "ks_drug_lv40_obs",
            kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
            title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
            story = "Observed Drug reaching level 40.",
            characterId = drug.id,
            characterName = drug.name,
            observedValue = 40,
            earnedAtEpochMs = anchorMs - 20L * dayMs,
            isBaselineSighting = false
        )
        val baseline = CharacterHearthBaseline(drugKey, drug.id, anchorMs - 30L * dayMs, 38, 57)

        val candidates = MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = drug,
                hasExistingBaseline = true,
                sketchbookMemories = listOf(gearSwap1, gearSwap2, alch300, lv40Mem),
                hearthKeepsakes = listOf(lv40Keepsake),
                baseline = baseline,
                nowMs = anchorMs,
                previousVisitEpochMs = anchorMs - 5L * dayMs,
                visitSeed = "multi-check"
            ),
            drug
        )

        // 1. Multi-equipment-day cluster links to the best upgrade of that day
        val multiGearCandidate = candidates.firstOrNull { it.ideaGroup.startsWith("memory.gear_day.") }
        assertNotNull("Expected multi-equipment-day candidate for 2 swaps within 12h", multiGearCandidate)
        assertEquals("mem_drug_gear_a", multiGearCandidate!!.linkedMemoryId)

        // 2. Profession 300 uses mastery phrasing
        assertTrue(
            "Expected profession mastery phrasing for 300 Alchemy",
            candidates.any { it.ideaGroup == "memory.prof.alchemy" && it.text.contains("mastered Alchemy") }
        )

        // 3. Level 40 memory and observed Level 40 keepsake share unified milestone ideaGroup
        // (Exclude the separate mem.climb.* summary, which links to the latest level-up memory for tap-through.)
        val lv40MemIdeas = candidates
            .filter { it.linkedMemoryId == lv40Mem.id && it.lineId.startsWith("mem.level.") }
            .map { it.ideaGroup }
            .toSet()
        val lv40KsIdeas = candidates
            .filter { it.linkedKeepsakeId == lv40Keepsake.id }
            .map { it.ideaGroup }
            .toSet()
        assertEquals(setOf("memory.milestone.level.40"), lv40MemIdeas)
        assertEquals(lv40MemIdeas, lv40KsIdeas)

        // 4. Multi-day absence (>= 3 days) produces warm welcome-back variants with zero guilt
        assertTrue(
            "Expected warm multi-day return variant",
            candidates.any { it.text.contains("Welcome back by the embers") }
        )
    }

    @Test
    fun tappingRememberedKeepsake_opensStoryDialog_andAllowsOpeningSketchbook() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val purseKeepsake = HearthKeepsakeRecord(
            id = "ks_drug_100g",
            kind = HearthKeepsakeKind.COFFERS_100G,
            title = HearthKeepsakeKind.COFFERS_100G.defaultTitle,
            story = "Observed Drug Freeyth filling a 100g purse.",
            characterId = drug.id,
            characterName = drug.name,
            observedValue = 100,
            earnedAtEpochMs = anchorMs - 4L * dayMs,
            isBaselineSighting = false
        )
        val pinnedKeepsakeMemory = CampfirePinnedGreeting(
            characterKey = drugKey,
            selection = MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_MEMORY,
                lineId = "mem.keepsake.${purseKeepsake.id}",
                ideaGroup = "memory.keepsake.coffers_100g",
                text = "Still remember filling that stitched purse of 100 gold together.",
                isSilence = false,
                linkedKeepsakeId = purseKeepsake.id
            ),
            recordKey = "$drugKey|QUIET_MEMORY|$anchorMs|mem.keepsake.${purseKeepsake.id}|"
        )

        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 14L * dayMs, 52, 57)
            ),
            campfireMemory = CampfireMemory(drug, null, anchorMs - 3L * hourMs),
            hearthKeepsakes = mapOf(purseKeepsake.id to purseKeepsake),
            pinnedCampfireGreeting = pinnedKeepsakeMemory,
            lastAppOpenEpochMs = anchorMs - hourMs,
            previousSessionOpenEpochMs = anchorMs - hourMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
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

        // Tap remembered keepsake line -> opens HearthKeepsakeStoryDialog with illustrated art + Open Sketchbook action
        composeRule.onNodeWithTag("campfire_quiet_memory_tap", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_artwork", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_open_sketchbook", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        // Natural shared companion flow into the active character's Sketchbook Story tab
        composeRule.onNodeWithTag("maru_sketchbook_sheet", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_story_summary_line", useUnmergedTree = true).assertIsDisplayed()
    }
}
