package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttuneSnapshot
import com.example.data.AttuneToonRecord
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.MaruTransferBundle
import com.example.data.PersonalJourneyResolver
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.mergePersonalStateIdempotent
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
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class PersonalJourneySummaryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val anchorMs = 1_766_188_800_000L
    private val dayMs = 24L * 3_600_000L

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

    private fun gearMem(
        id: String,
        hero: ForeverCharacter,
        observedAtMs: Long,
        slot: GearSlot,
        incomingId: Int,
        incomingName: String,
        outgoingId: Int,
        deltaPoints: Double?
    ) = SketchbookMemoryRecord(
        id = id,
        characterId = hero.id,
        characterKey = CampfireMemory.key(hero),
        characterName = hero.name,
        wowClass = hero.wowClass,
        observedAtEpochMs = observedAtMs,
        kind = SketchbookMemoryKind.GEAR_CHANGE,
        headline = "${hero.name} equipped $incomingName",
        caption = "Replaced prior item",
        incomingItem = EquippedSlotItem(slot, incomingId, incomingName, 20, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 4.0)),
        outgoingItem = EquippedSlotItem(slot, outgoingId, "Old Item", 12, ItemRarity.COMMON, stats = CharacterStats(intellect = 1.0)),
        scoreRoleLabel = "Shadow Priest",
        scoreDeltaPoints = deltaPoints
    )

    @Test
    fun newlyImportedHighLevelCharacter_neverClaimsPreImportLevelsOrFakeGearUpgrades() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val baseline = CharacterHearthBaseline(
            characterKey = drugKey,
            characterId = drug.id,
            firstSeenEpochMs = anchorMs - 2L * dayMs,
            firstSeenLevel = 57,
            lastObservedLevel = 57
        )
        val baselineKeepsakes = listOf(
            HearthKeepsakeKind.LEVEL_10_SIGNPOST,
            HearthKeepsakeKind.LEVEL_20_SATCHEL,
            HearthKeepsakeKind.LEVEL_30_LANTERN,
            HearthKeepsakeKind.LEVEL_40_BRIDLE,
            HearthKeepsakeKind.LEVEL_50_ASTROLABE
        ).mapIndexed { idx, kind ->
            HearthKeepsakeRecord(
                id = "ks_drug_$idx",
                kind = kind,
                title = kind.defaultTitle,
                story = "Maru noted Drug Freeyth at Level 57.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 57,
                earnedAtEpochMs = anchorMs - 2L * dayMs,
                isBaselineSighting = true
            )
        }

        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = drug,
            filterByActiveHero = true,
            baselines = mapOf(drugKey to baseline),
            memories = emptyList(),
            keepsakes = baselineKeepsakes,
            nowMs = anchorMs
        )

        assertFalse(summary.isQuietNewJourney)
        assertEquals(57, summary.firstRecordedLevel)
        assertEquals(57, summary.currentLevel)
        assertEquals("Must NOT claim 56 levels gained on initial import", 0, summary.levelsGained)
        assertEquals("Baseline gear snapshot must count as 0 changes", 0, summary.equipmentChangesCount)
        assertEquals("Baseline profession snapshot must count as 0 improvements", 0, summary.professionImprovementEventsCount)
        assertEquals(5, summary.keepsakesUnlockedCount)
        assertEquals(0, summary.observedKeepsakesCount)
        assertEquals(5, summary.baselineKeepsakesCount)
        assertTrue(summary.levelLine!!.contains("Level 57"))
        assertTrue(summary.compactHighlights.any { it.contains("5 keepsakes noted on import") })
    }

    @Test
    fun witaLevel20_accuratelyDistinguishesConfirmedUpgradesProfessionsAndBaselineVsObserved() {
        val wita = heroWitaLv20()
        val witaKey = CampfireMemory.key(wita)
        val baseline = CharacterHearthBaseline(
            characterKey = witaKey,
            characterId = wita.id,
            firstSeenEpochMs = anchorMs - 23L * dayMs,
            firstSeenLevel = 12,
            lastObservedLevel = 20
        )
        val memories = listOf(
            // Confirmed upgrade (+4.2 pts)
            gearMem("g1", wita, anchorMs - 15L * dayMs, GearSlot.RANGED, 11288, "Greater Magic Wand", 11287, 4.2),
            // Sidegrade / swap (-0.5 pts -> counts as equipment change, NOT confirmed upgrade)
            gearMem("g2", wita, anchorMs - 10L * dayMs, GearSlot.CHEST, 2585, "Robe of Power", 2580, -0.5),
            // Profession improvement + milestone crossing
            SketchbookMemoryRecord(
                id = "p1",
                characterId = wita.id,
                characterKey = witaKey,
                characterName = wita.name,
                wowClass = wita.wowClass,
                observedAtEpochMs = anchorMs - 12L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_GAIN,
                headline = "Wita progressed in Tailoring",
                caption = "Tailoring 55 → 68",
                professionName = "Tailoring",
                oldSkill = 55,
                newSkill = 68,
                isMilestoneCrossing = false
            ),
            SketchbookMemoryRecord(
                id = "p2",
                characterId = wita.id,
                characterKey = witaKey,
                characterName = wita.name,
                wowClass = wita.wowClass,
                observedAtEpochMs = anchorMs - 6L * dayMs,
                kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
                headline = "Wita crossed Tailoring 75",
                caption = "Tailoring 68 → 76 · Confirmed milestone",
                professionName = "Tailoring",
                oldSkill = 68,
                newSkill = 76,
                isMilestoneCrossing = true
            )
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kw10", HearthKeepsakeKind.LEVEL_10_SIGNPOST, HearthKeepsakeKind.LEVEL_10_SIGNPOST.defaultTitle, "Noted at 12", wita.id, wita.name, observedValue = 12, earnedAtEpochMs = anchorMs - 23L * dayMs, isBaselineSighting = true),
            HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = anchorMs - 1L * dayMs, isBaselineSighting = false)
        )

        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = mapOf(witaKey to baseline),
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs
        )

        assertEquals("Wita's Journey", summary.title)
        assertEquals(12, summary.firstRecordedLevel)
        assertEquals(20, summary.currentLevel)
        assertEquals(8, summary.levelsGained)
        assertEquals("Level 12 → 20 (+8)", summary.levelLine)
        assertEquals(2, summary.equipmentChangesCount)
        assertEquals(1, summary.confirmedUpgradesCount)
        assertEquals(2, summary.professionImprovementEventsCount)
        assertEquals(1, summary.professionMilestoneCrossingsCount)
        assertEquals(2, summary.keepsakesUnlockedCount)
        assertEquals(1, summary.observedKeepsakesCount)
        assertEquals(1, summary.baselineKeepsakesCount)
        assertEquals(24, summary.calendarDaysTracked)
        assertEquals("Travelling together for 24 days", summary.travellingLine)
    }

    @Test
    fun duplicateSyncsAndBackupRestoration_neverDuplicateCounts() {
        val wita = heroWitaLv20()
        val witaKey = CampfireMemory.key(wita)
        val mem1 = gearMem("g1", wita, anchorMs - 5L * dayMs, GearSlot.RANGED, 11288, "Greater Magic Wand", 11287, 4.2)
        // Duplicate semantic event with different id (e.g. from a duplicate sync or backup re-import)
        val mem1Dup = mem1.copy(id = "g1_restored_dup")
        val ks = HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = anchorMs - 2L * dayMs, isBaselineSighting = false)

        val original = PersonalLocalState(
            characterHearthBaselines = mapOf(
                witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 10L * dayMs, 15, 20)
            ),
            sketchbookMemories = listOf(mem1),
            hearthKeepsakes = mapOf(ks.id to ks)
        )
        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = anchorMs,
                preferences = null,
                characters = listOf(wita),
                simProfiles = emptyList(),
                personalState = original
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        val restored = mergePersonalStateIdempotent(original, decoded.personalState)

        val summary = PersonalJourneyResolver.resolve(
            activeCharacter = wita,
            filterByActiveHero = true,
            baselines = restored.characterHearthBaselines,
            memories = restored.sketchbookMemories + mem1Dup,
            keepsakes = restored.hearthKeepsakes.values.toList(),
            nowMs = anchorMs
        )

        assertEquals("Duplicate sync & backup restore must count as 1 gear change", 1, summary.equipmentChangesCount)
        assertEquals(1, summary.confirmedUpgradesCount)
        assertEquals(1, summary.keepsakesUnlockedCount)
    }

    @Test
    fun emptyNewCharacter_showsWelcomingQuietState_andSwitchingBetweenDrugAndWitaUpdatesImmediately() {
        val drug = heroDrugLv57()
        val drugKey = CampfireMemory.key(drug)
        val wita = heroWitaLv20()
        val witaKey = CampfireMemory.key(wita)
        val brandNewAlt = ForeverCharacter(
            id = "hero_new",
            name = "Milo",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.WARRIOR,
            spec = "Arms",
            level = 5,
            averageItemLevel = 5,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(drugKey, drug.id, anchorMs - 20L * dayMs, 52, 57),
            witaKey to CharacterHearthBaseline(witaKey, wita.id, anchorMs - 10L * dayMs, 12, 20)
        )
        val memories = listOf(
            gearMem("g_wita", wita, anchorMs - 4L * dayMs, GearSlot.RANGED, 11288, "Greater Magic Wand", 11287, 4.2)
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kd50", HearthKeepsakeKind.LEVEL_50_ASTROLABE, HearthKeepsakeKind.LEVEL_50_ASTROLABE.defaultTitle, "Noted at 52", drug.id, drug.name, observedValue = 52, earnedAtEpochMs = anchorMs - 20L * dayMs, isBaselineSighting = true),
            HearthKeepsakeRecord("kw20", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20", wita.id, wita.name, observedValue = 20, earnedAtEpochMs = anchorMs - 2L * dayMs, isBaselineSighting = false)
        )

        var activeHero by mutableStateOf<ForeverCharacter>(brandNewAlt)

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

        // Brand-new character with no history -> welcoming quiet state, no zero-value dashboard clutter
        composeRule.onNodeWithTag("sketchbook_journey_quiet_state", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_journey_title", useUnmergedTree = true)
            .assertTextContains("Milo's Journey")
        composeRule.onAllNodesWithTag("sketchbook_journey_highlights", useUnmergedTree = true)
            .assertCountEquals(0)

        // Switch to Drug Freeyth -> immediately shows Drug's personal journey (52 -> 57)
        composeRule.runOnUiThread { activeHero = drug }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_journey_title", useUnmergedTree = true)
            .assertTextContains("Drug Freeyth's Journey")
        composeRule.onNodeWithTag("sketchbook_journey_level_line", useUnmergedTree = true)
            .assertTextContains("Level 52 → 57 (+5)")

        // Switch to Wita -> immediately shows Wita's personal journey (12 -> 20) + expands details on tap
        composeRule.runOnUiThread { activeHero = wita }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_journey_title", useUnmergedTree = true)
            .assertTextContains("Wita's Journey")
        composeRule.onNodeWithTag("sketchbook_journey_level_line", useUnmergedTree = true)
            .assertTextContains("Level 12 → 20 (+8)")

        composeRule.onNodeWithTag("sketchbook_journey_expand_toggle", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_journey_expanded_details", useUnmergedTree = true).assertIsDisplayed()

        // Switch filter to All characters -> clearly separates shared collection from active character
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_journey_title", useUnmergedTree = true)
            .assertTextContains("All characters")
        composeRule.onNodeWithTag("sketchbook_journey_active_hero_note", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Wita", substring = true)
    }

    @Test
    fun level60EndgameHero_adaptsPresentation_omitsLevelBar_andShowsVerifiedEndgameProgress() {
        val drug60 = heroDrugLv57().copy(level = 60, averageItemLevel = 62)
        val drugKey = CampfireMemory.key(drug60)
        val wita20 = heroWitaLv20()
        val witaKey = CampfireMemory.key(wita20)

        val baselines = mapOf(
            drugKey to CharacterHearthBaseline(
                characterKey = drugKey,
                characterId = drug60.id,
                firstSeenEpochMs = anchorMs - 30L * dayMs,
                firstSeenLevel = 60,
                lastObservedLevel = 60,
                lastObservedProfessionSkills = mapOf("Alchemy" to 300, "Herbalism" to 300)
            ),
            witaKey to CharacterHearthBaseline(
                characterKey = witaKey,
                characterId = wita20.id,
                firstSeenEpochMs = anchorMs - 10L * dayMs,
                firstSeenLevel = 12,
                lastObservedLevel = 20
            )
        )
        val memories = listOf(
            gearMem("g_drug_epic", drug60, anchorMs - 12L * dayMs, GearSlot.MAIN_HAND, 17105, "Aurastone Hammer", 11923, 9.4)
        )
        val keepsakes = listOf(
            HearthKeepsakeRecord("kd60", HearthKeepsakeKind.LEVEL_60_CREST, HearthKeepsakeKind.LEVEL_60_CREST.defaultTitle, "Met at 60", drug60.id, drug60.name, observedValue = 60, earnedAtEpochMs = anchorMs - 30L * dayMs, isBaselineSighting = true),
            HearthKeepsakeRecord("kd_epic", HearthKeepsakeKind.EPIC_GEAR_TOME, HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle, "First purple relic", drug60.id, drug60.name, observedValue = 1, earnedAtEpochMs = anchorMs - 12L * dayMs, isBaselineSighting = false)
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
                    surveyEpochSec = (anchorMs - 2L * dayMs) / 1000L,
                    attunedPercentages = mapOf("1" to 100, "2" to 100, "60" to 40)
                )
            ),
            syncedAtMs = anchorMs - 2L * dayMs
        )
        val mcChain = AttuneChainDefinition("1", "Molten Core", 55, null, "test", emptyList())
        val onyChain = AttuneChainDefinition("2", "Onyxia's Lair", 55, null, "test", emptyList())
        val attunePackage = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("11505"),
            chain = mcChain,
            chains = listOf(mcChain, onyChain)
        )
        val drugProfessions = listOf(
            CharacterProfessionEntry("Alchemy", 300),
            CharacterProfessionEntry("Herbalism", 300)
        )

        val summary60 = PersonalJourneyResolver.resolve(
            activeCharacter = drug60,
            filterByActiveHero = true,
            baselines = baselines,
            memories = memories,
            keepsakes = keepsakes,
            nowMs = anchorMs,
            professions = drugProfessions,
            attuneSnapshot = attuneSnapshot,
            attunePackage = attunePackage
        )

        assertTrue(summary60.isMaxLevelEndgame)
        assertEquals(0, summary60.levelsGained)
        assertNull(summary60.levelProgressFraction)
        assertEquals("Level 60 · Endgame adventures", summary60.levelLine)
        assertEquals(listOf("Alchemy", "Herbalism"), summary60.masteredProfessions)
        assertEquals(2, summary60.completedAttunementsCount)
        assertEquals(listOf("Molten Core", "Onyxia's Lair"), summary60.completedAttunementNames)
        assertTrue(summary60.firstRecordedAdventure!!.contains("Aurastone Hammer"))
        assertTrue(summary60.compactHighlights.any { it.contains("1 confirmed gear upgrade") })
        assertTrue(summary60.compactHighlights.any { it.contains("2 professions mastered") })
        assertTrue(summary60.compactHighlights.any { it.contains("2 attunements completed") })

        // UI verification: Level 60 omits leveling bar while displaying illustrated header;
        // switching to Lv 20 Wita reveals the restrained developing-journey level bar.
        var activeHero by mutableStateOf(drug60)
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
                    activeProfessions = if (activeHero.id == drug60.id) drugProfessions else emptyList(),
                    attuneSnapshot = attuneSnapshot,
                    attunePackage = attunePackage,
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sketchbook_journey_header_portrait", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_journey_level_line", useUnmergedTree = true)
            .assertTextContains("Level 60 · Endgame adventures")
        composeRule.onAllNodesWithTag("sketchbook_journey_level_bar", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("sketchbook_journey_highlights", useUnmergedTree = true)
            .assertTextContains("2 attunements completed", substring = true)

        composeRule.runOnUiThread { activeHero = wita20 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_journey_level_bar", useUnmergedTree = true).assertIsDisplayed()
    }
}
