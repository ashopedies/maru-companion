package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneForeverCatalog
import com.example.data.AttuneLuaParser
import com.example.data.AttuneSnapshot
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneToonRecord
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesDocumentSnapshot
import com.example.data.SavedVariablesFormat
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.SavedVariablesReadResult
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.sha256Hex
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
@Config(sdk = [34])
class AttuneCampfireTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeRepo(
        initialCharacters: List<ForeverCharacter>,
        activeId: String
    ) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )
        private val chars = MutableStateFlow(initialCharacters)
        private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> = Result.success(Unit)

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            chars.update { list -> list.filterNot { it.id == character.id } + character }
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> = Result.success(Unit)
        override suspend fun saveSimProfile(
            characterId: String,
            label: String,
            fightStyle: FightStyle,
            fightDurationSec: Int,
            buffFlags: List<String>,
            simulatedDps: Double,
            overrideSlot: String?,
            overrideItemId: Int?
        ): Result<Unit> = Result.success(Unit)
    }

    private class FakeDocumentReader(
        private val displayNamesByUri: Map<String, String>,
        val resultsByUri: MutableMap<String, SavedVariablesReadResult>
    ) : SavedVariablesDocumentReader {
        override fun takePersistableReadPermission(uriString: String): Boolean = true
        override fun releasePersistableReadPermission(uriString: String) = Unit
        override fun resolveDisplayName(uriString: String): String? = displayNamesByUri[uriString]
        override suspend fun readDocument(uriString: String): SavedVariablesReadResult =
            resultsByUri[uriString] ?: SavedVariablesReadResult.Unavailable("Linked file could not be opened.")
    }

    private fun syntheticChain(): AttuneChainDefinition = AttuneChainDefinition(
        chainId = "900",
        chainName = "Synthetic Spire Attunement",
        minLevel = 55,
        factionGate = WowFaction.HORDE,
        verifiedSource = "Synthetic Test Fixture",
        steps = listOf(
            AttuneStepDefinition(
                stepKey = "900-10",
                questTitle = "Ember Seal Inquiry",
                actionSummary = "Speak with the Ember Quartermaster in Kargath",
                minLevel = 55,
                questId = 90010,
                giverHint = "Badlands · Kargath"
            ),
            AttuneStepDefinition(
                stepKey = "900-20",
                questTitle = "Forging the Spire Key",
                actionSummary = "Recover the Cinder Core from the Lower Spire",
                minLevel = 55,
                questId = 90020,
                giverHint = "Blackrock Mountain",
                prerequisiteStepKeys = listOf("900-10")
            ),
            AttuneStepDefinition(
                stepKey = "900-30",
                questTitle = "Seal of the Spire",
                actionSummary = "Return the tempered key to the Warlord",
                minLevel = 56,
                questId = 90030,
                giverHint = "Badlands · Kargath",
                prerequisiteStepKeys = listOf("900-20")
            )
        )
    )

    private fun talanHero(level: Int = 57) = ForeverCharacter(
        id = "char_talan",
        name = "Talan",
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = level,
        averageItemLevel = 58,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun niraHero(level: Int = 20) = ForeverCharacter(
        id = "char_nira",
        name = "Nira",
        wowClass = WowClass.PRIEST,
        spec = "Discipline",
        level = level,
        averageItemLevel = 22,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun bramHero() = ForeverCharacter(
        id = "char_bram",
        name = "Bram",
        wowClass = WowClass.HUNTER,
        spec = "Beast Mastery",
        level = 58,
        averageItemLevel = 55,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun syntheticAttuneLua(
        talanSurveyEpochSec: Long = 1_797_700_000L,
        talanDone: List<String> = listOf("900-10"),
        talanNext: List<String> = listOf("900-20"),
        talanPct: Int = 33
    ): String {
        val doneEntries = talanDone.joinToString("\n") { """["$it"] = 1,""" }
        val nextEntries = talanNext.joinToString("\n") { """["$it"] = 1,""" }
        return """
            Attune_DB = {
                ["version"] = "16001-52",
                ["websiteUrl"] = "https://wowhead.com/forever",
                ["toons"] = {
                    ["Talan"] = {
                        ["name"] = "Talan",
                        ["guild"] = "Hearthstone Friends",
                        ["class"] = "SHAMAN",
                        ["level"] = "57",
                        ["faction"] = "Horde",
                        ["race"] = "Tauren",
                        ["owner"] = 1,
                        ["survey"] = $talanSurveyEpochSec,
                        ["version"] = "16001-52",
                        ["attuned"] = {
                            ["900"] = $talanPct,
                        },
                        ["done"] = {
                            $doneEntries
                        },
                        ["next"] = {
                            $nextEntries
                        },
                        ["skip"] = {
                            ["166"] = true,
                        },
                    },
                    ["Nira"] = {
                        ["name"] = "Nira",
                        ["guild"] = "Hearthstone Friends",
                        ["class"] = "PRIEST",
                        ["level"] = "20",
                        ["faction"] = "Horde",
                        ["race"] = "Troll",
                        ["owner"] = 1,
                        ["survey"] = $talanSurveyEpochSec,
                        ["version"] = "16001-52",
                        ["attuned"] = {
                            ["900"] = 0,
                        },
                        ["done"] = {},
                        ["next"] = {
                            ["900-10"] = 1,
                        },
                        ["skip"] = {},
                    },
                    ["Bram"] = {
                        ["name"] = "Bram",
                        ["guild"] = "Hearthstone Friends",
                        ["class"] = "HUNTER",
                        ["level"] = "58",
                        ["faction"] = "Horde",
                        ["race"] = "Orc",
                        ["owner"] = 0,
                        ["survey"] = $talanSurveyEpochSec,
                        ["version"] = "16001-52",
                        ["attuned"] = {
                            ["900"] = 0,
                        },
                        ["done"] = {},
                        ["next"] = {
                            ["900-10"] = 1,
                        },
                        ["skip"] = {},
                    },
                },
            }
        """.trimIndent()
    }

    @Test
    fun router_detectsAttune_andParsesCharacterIdentityLevelsStepsAndSurvey() {
        val raw = syntheticAttuneLua()
        val routed = SavedVariablesImportRouter.parse(raw)

        assertTrue("Expected Attune result, got $routed", routed is SavedVariablesImportResult.Attune)
        val parsed = (routed as SavedVariablesImportResult.Attune).data
        assertEquals(SavedVariablesFormat.ATTUNE, routed.format)
        assertTrue(parsed.isRecognized)
        assertEquals("16001-52", parsed.addonVersion)
        assertEquals(3, parsed.toons.size)

        val talan = parsed.toons.first { it.name == "Talan" }
        assertEquals(57, talan.level)
        assertEquals(WowClass.SHAMAN, talan.wowClass)
        assertEquals(WowFaction.HORDE, talan.faction)
        assertTrue(talan.isExplicitOwner)
        assertFalse(talan.isSurveyedNonOwner)
        assertEquals(1_797_700_000L, talan.surveyEpochSec)
        assertEquals(setOf("900-10"), talan.doneSteps)
        assertEquals(setOf("900-20"), talan.nextSteps)
        assertEquals(setOf("166"), talan.skippedChains)
        assertEquals(33, talan.attunedPercentages["900"])

        val bram = parsed.toons.first { it.name == "Bram" }
        assertTrue(bram.isSurveyedNonOwner)
        assertFalse(bram.isExplicitOwner)
    }

    @Test
    fun personalStore_persistsAttuneSnapshotAcrossRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_attune_snapshot_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)

        val parsed = AttuneLuaParser.parse(syntheticAttuneLua())
        val snapshot = AttuneSnapshot(
            syncedAtMs = 1_797_707_200_000L,
            addonVersion = parsed.addonVersion,
            toons = parsed.toons
        )
        store.saveAttuneSnapshot(snapshot)

        val reopened = SharedPreferencesPersonalStore(context, prefsName)
        val restored = reopened.state.value.attuneSnapshot
        assertNotNull(restored)
        assertEquals(snapshot.syncedAtMs, restored!!.syncedAtMs)
        assertEquals("16001-52", restored.addonVersion)
        assertEquals(3, restored.toons.size)
        val restoredTalan = restored.toons.first { it.name == "Talan" }
        assertEquals(57, restoredTalan.level)
        assertEquals(setOf("900-10"), restoredTalan.doneSteps)
        assertEquals(setOf("900-20"), restoredTalan.nextSteps)
        assertEquals(setOf("166"), restoredTalan.skippedChains)
        assertEquals(33, restoredTalan.attunedPercentages["900"])
        assertEquals(1_797_700_000L, restoredTalan.surveyEpochSec)
        assertEquals(1, restoredTalan.ownerRaw)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun linkedLuaSync_parsesAttuneOncePerSync_andPreservesLastUsableSnapshotWhenRefreshFails() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            val talan = talanHero()
            val store = InMemoryPersonalStore()
            val uriAttune = "content://drive/doc/attune"
            val surveySec = 1_797_700_000L
            val nowMs = (surveySec + 7_200L) * 1000L // 2h after survey
            val initialLua = syntheticAttuneLua(talanSurveyEpochSec = surveySec)

            val reader = FakeDocumentReader(
                displayNamesByUri = mapOf(uriAttune to "Attune.lua"),
                resultsByUri = mutableMapOf(
                    uriAttune to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Attune.lua", 12_000L, initialLua, sha256Hex(initialLua))
                    )
                )
            )

            var parseCalls = 0
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(talan), talan.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                savedVariablesReader = reader,
                savedVariablesParser = { raw ->
                    parseCalls += 1
                    SavedVariablesImportRouter.parse(raw)
                }
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            // 1. Initial link + sync parses Attune.lua exactly once and records survey age in syncNote
            val firstSync = vm.linkAndSyncLuaUrisSuspend(listOf(uriAttune))
            advanceUntilIdle()
            assertTrue(firstSync.isSuccess)
            assertEquals("Attune.lua must be parsed once per sync", 1, parseCalls)

            val linkedEntry = store.state.value.linkedLuaFiles.single()
            assertEquals("Attune", linkedEntry.detectedKind)
            assertNull(linkedEntry.lastError)
            assertTrue(
                "Expected survey age in syncNote, got: ${linkedEntry.syncNote}",
                linkedEntry.syncNote?.contains("Surveyed 2h ago") == true
            )

            val savedSnapshot = store.state.value.attuneSnapshot
            assertNotNull(savedSnapshot)
            assertEquals(3, savedSnapshot!!.toons.size)
            assertEquals(savedSnapshot, vm.uiState.value.attuneSnapshot)

            // 2. Refresh fails with unreadable file -> error recorded, last usable snapshot preserved
            reader.resultsByUri[uriAttune] = SavedVariablesReadResult.Unavailable("File temporarily offline")
            val unavailableSync = vm.syncAllLinkedLuaFilesSuspend()
            advanceUntilIdle()
            assertTrue(unavailableSync.isFailure)
            assertEquals(1, parseCalls)
            assertEquals(savedSnapshot, store.state.value.attuneSnapshot)
            assertNotNull(store.state.value.linkedLuaFiles.single().lastError)

            // 3. Refresh returns empty/broken Attune_DB -> parsed once, fails cleanly, last usable snapshot preserved
            val emptyAttune = """Attune_DB = { ["toons"] = {} }"""
            reader.resultsByUri[uriAttune] = SavedVariablesReadResult.Success(
                SavedVariablesDocumentSnapshot("Attune.lua", 100L, emptyAttune, sha256Hex(emptyAttune))
            )
            val emptySync = vm.syncAllLinkedLuaFilesSuspend()
            advanceUntilIdle()
            assertTrue(emptySync.isFailure)
            assertEquals(2, parseCalls)
            assertEquals(savedSnapshot, store.state.value.attuneSnapshot)
            assertTrue(
                store.state.value.linkedLuaFiles.single().lastError?.contains("Kept last saved Attune snapshot") == true
            )

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun planner_rejectsRawNextKeyWithoutVerifiedPrerequisites_andRespectsSkipAndFaction() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 3_600L) * 1000L
        val hero = talanHero(level = 58)

        // Chain where the only step requires external prerequisite "899-99" which is NOT in doneSteps,
        // even though "900-10" IS present in Attune's raw next table.
        val prereqGatedChain = AttuneChainDefinition(
            chainId = "900",
            chainName = "Gated Chain",
            minLevel = 55,
            factionGate = WowFaction.HORDE,
            verifiedSource = "Synthetic Test Fixture",
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "900-10",
                    questTitle = "Locked Step",
                    actionSummary = "Requires uncompleted external prerequisite",
                    minLevel = 55,
                    prerequisiteStepKeys = listOf("899-99")
                )
            )
        )

        val snapshotWithRawNextOnly = AttuneSnapshot(
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Talan",
                    name = "Talan",
                    wowClass = WowClass.SHAMAN,
                    level = 58,
                    faction = WowFaction.HORDE,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = emptySet(),
                    nextSteps = setOf("900-10")
                )
            )
        )

        val rawNextEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshotWithRawNextOnly,
            character = hero,
            chainDefinition = prereqGatedChain,
            nowMs = nowMs
        )
        assertTrue("Raw next key without met prerequisites must not qualify", rawNextEval is AttuneCampfireEvaluation.NoVerifiedReadyStep)
        assertFalse(rawNextEval.shouldShowCampfireCard)

        // Skipped chain is hidden
        val skippedSnapshot = snapshotWithRawNextOnly.copy(
            toons = listOf(snapshotWithRawNextOnly.toons.first().copy(skippedChains = setOf("900")))
        )
        val skippedEval = AttuneCampfirePlanner.evaluate(
            snapshot = skippedSnapshot,
            character = hero,
            chainDefinition = syntheticChain(),
            nowMs = nowMs
        )
        assertTrue(skippedEval is AttuneCampfireEvaluation.Skipped)
        assertFalse(skippedEval.shouldShowCampfireCard)

        // Faction mismatch is hidden
        val allianceHero = hero.copy(faction = WowFaction.ALLIANCE)
        val allianceSnapshot = snapshotWithRawNextOnly.copy(
            toons = listOf(snapshotWithRawNextOnly.toons.first().copy(faction = WowFaction.ALLIANCE))
        )
        val factionEval = AttuneCampfirePlanner.evaluate(
            snapshot = allianceSnapshot,
            character = allianceHero,
            chainDefinition = syntheticChain(),
            nowMs = nowMs
        )
        assertTrue(factionEval is AttuneCampfireEvaluation.FactionMismatch)
        assertFalse(factionEval.shouldShowCampfireCard)
    }

    @Test
    fun planner_withholdsRecommendation_onAmbiguousMatches() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 3_600L) * 1000L
        val talan = talanHero()

        // 1. Same name, different class
        val classMismatch = AttuneSnapshot(
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Talan",
                    name = "Talan",
                    wowClass = WowClass.WARRIOR,
                    level = 60,
                    faction = WowFaction.HORDE,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec
                )
            )
        )
        assertTrue(
            AttuneCampfirePlanner.evaluate(classMismatch, talan, syntheticChain(), nowMs)
                is AttuneCampfireEvaluation.AmbiguousMatch
        )

        // 2. Duplicate same-name entries
        val duplicateNames = AttuneSnapshot(
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord("Talan", "Talan", wowClass = WowClass.SHAMAN, level = 57, faction = WowFaction.HORDE, ownerRaw = 1, surveyEpochSec = surveySec),
                AttuneToonRecord("talan", "talan", wowClass = WowClass.SHAMAN, level = 60, faction = WowFaction.HORDE, ownerRaw = 1, surveyEpochSec = surveySec)
            )
        )
        assertTrue(
            AttuneCampfirePlanner.evaluate(duplicateNames, talan, syntheticChain(), nowMs)
                is AttuneCampfireEvaluation.AmbiguousMatch
        )

        // 3. Surveyed non-owner guildmate record (owner = 0)
        val nonOwner = AttuneSnapshot(
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord("Bram", "Bram", wowClass = WowClass.HUNTER, level = 58, faction = WowFaction.HORDE, ownerRaw = 0, surveyEpochSec = surveySec)
            )
        )
        assertTrue(
            AttuneCampfirePlanner.evaluate(nonOwner, bramHero(), syntheticChain(), nowMs)
                is AttuneCampfireEvaluation.AmbiguousMatch
        )
    }

    @Test
    fun campfireScreen_verifiedNextStep_showsCompactCard_andOpensBreakdownOneTapAway() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 7_200L) * 1000L // 2h ago (fresh)
        val parsed = AttuneLuaParser.parse(syntheticAttuneLua(talanSurveyEpochSec = surveySec))
        val snapshot = AttuneSnapshot(syncedAtMs = nowMs, addonVersion = parsed.addonVersion, toons = parsed.toons)
        val uiState = MaruUiState(
            activeCharacter = talanHero(),
            characters = listOf(talanHero(), niraHero()),
            attuneSnapshot = snapshot
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CampfireScreen(
                    uiState = uiState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs,
                    attuneChainDefinition = syntheticChain()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))

        composeRule.onNodeWithTag("campfire_attune_card").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertIsDisplayed()
            .assertTextContains("Synthetic Spire Attunement")
        composeRule.onNodeWithTag("campfire_attune_progress_count")
            .assertTextContains("1/3 done")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Next: Forging the Spire Key", substring = true)
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 2h ago")

        // One tap opens quest breakdown sheet
        composeRule.onNodeWithTag("campfire_attune_open_breakdown").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_attune_breakdown_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_step_status_900-10").assertTextContains("Done")
        composeRule.onNodeWithTag("campfire_attune_step_status_900-20").assertTextContains("Next step")
        composeRule.onNodeWithTag("campfire_attune_step_status_900-30").assertTextContains("Requires Forging the Spire Key")
    }

    @Test
    fun campfireScreen_completedChain_andUnderLeveledCharacter_hideCard() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 3_600L) * 1000L
        val completedLua = syntheticAttuneLua(
            talanSurveyEpochSec = surveySec,
            talanDone = listOf("900-10", "900-20", "900-30"),
            talanNext = emptyList(),
            talanPct = 100
        )
        val parsed = AttuneLuaParser.parse(completedLua)
        val snapshot = AttuneSnapshot(syncedAtMs = nowMs, addonVersion = parsed.addonVersion, toons = parsed.toons)

        var activeHero by mutableStateOf(talanHero(level = 60))

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(talanHero(level = 60), niraHero(level = 20)),
                        attuneSnapshot = snapshot
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs,
                    attuneChainDefinition = syntheticChain()
                )
            }
        }
        composeRule.waitForIdle()

        // Completed chain is hidden for Talan
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()

        // Under-leveled Nira (Lv 20, even with raw 900-10 in nextSteps) also hides the card
        composeRule.runOnIdle {
            activeHero = niraHero(level = 20)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()
    }

    @Test
    fun campfireScreen_staleSurvey_doesNotPresentCurrentAction_andShowsLastKnownStepWhenOpened() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 12L * 24L * 3600L) * 1000L // 12 days old (> 7d threshold)
        val parsed = AttuneLuaParser.parse(syntheticAttuneLua(talanSurveyEpochSec = surveySec))
        val snapshot = AttuneSnapshot(syncedAtMs = nowMs, addonVersion = parsed.addonVersion, toons = parsed.toons)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = talanHero(),
                        characters = listOf(talanHero()),
                        attuneSnapshot = snapshot
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs,
                    attuneChainDefinition = syntheticChain()
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))

        composeRule.onNodeWithTag("campfire_attune_card").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Stale · Surveyed 12d ago")
        composeRule.onNodeWithTag("campfire_attune_stale_notice").assertIsDisplayed()
        // Current-action line must NOT be displayed when stale
        composeRule.onNodeWithTag("campfire_attune_next_action").assertDoesNotExist()

        // Opening breakdown displays it explicitly as Last known step
        composeRule.onNodeWithTag("campfire_attune_open_breakdown").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_attune_sheet_stale_banner").assertIsDisplayed()
        composeRule.onNodeWithText("Last known step (stale survey)").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_sheet_last_known_step")
            .assertTextContains("Last known step: Forging the Spire Key", substring = true)
        composeRule.onNodeWithTag("campfire_attune_step_status_900-20")
            .assertTextContains("Last known step")
    }

    @Test
    fun campfireScreen_switchingCharacters_updatesVerifiedHiddenAndAmbiguousStates() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 3_600L) * 1000L
        val parsed = AttuneLuaParser.parse(syntheticAttuneLua(talanSurveyEpochSec = surveySec))
        val snapshot = AttuneSnapshot(syncedAtMs = nowMs, addonVersion = parsed.addonVersion, toons = parsed.toons)

        val talan = talanHero(level = 57)
        val nira = niraHero(level = 20)
        val bram = bramHero()
        var activeHero by mutableStateOf(talan)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(talan, nira, bram),
                        attuneSnapshot = snapshot
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs,
                    attuneChainDefinition = syntheticChain()
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Talan -> verified next step visible
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Forging the Spire Key", substring = true)

        // 2. Switch to Nira (Lv 20 under-leveled) -> card hidden
        composeRule.runOnIdle { activeHero = nira }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()

        // 3. Switch to Bram (owner = 0 surveyed guildmate) -> ambiguous status shown, no action
        composeRule.runOnIdle { activeHero = bram }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_ambiguous_status")
            .assertIsDisplayed()
            .assertTextContains("Attune match ambiguous")
        composeRule.onNodeWithTag("campfire_attune_next_action").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_open_breakdown").assertDoesNotExist()

        // 4. Switch back to Talan -> verified next step returns
        composeRule.runOnIdle { activeHero = talan }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Forging the Spire Key", substring = true)
    }

    @Test
    fun campfireScreen_defaultCatalogWithoutAddonDefinitions_showsHonestAwaitingDefinitionsCard() {
        assertNull(
            "Default AttuneForeverCatalog.verifiedChain must stay null until Forever addon definitions are verified",
            AttuneForeverCatalog.verifiedChain
        )
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 1_800L) * 1000L // 30m ago
        val parsed = AttuneLuaParser.parse(syntheticAttuneLua(talanSurveyEpochSec = surveySec))
        val snapshot = AttuneSnapshot(syncedAtMs = nowMs, addonVersion = parsed.addonVersion, toons = parsed.toons)
        var importShortcutClicks = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = talanHero(),
                        characters = listOf(talanHero()),
                        attuneSnapshot = snapshot
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onImportAttuneZip = { importShortcutClicks += 1 },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))

        composeRule.onNodeWithTag("campfire_attune_awaiting_title")
            .assertIsDisplayed()
            .assertTextContains("Attune linked · Talan")
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 30m ago")
        composeRule.onNodeWithTag("campfire_attune_awaiting_definitions")
            .assertIsDisplayed()
            .assertTextContains("Import the Attune Forever ZIP in Settings", substring = true)
        composeRule.onNodeWithTag("campfire_attune_next_action").assertDoesNotExist()

        // Opening Attune status before the first successful ZIP import offers an Import Attune ZIP shortcut
        composeRule.onNodeWithTag("campfire_attune_open_status").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_attune_status_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_import_zip_shortcut")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, importShortcutClicks)
    }
}
