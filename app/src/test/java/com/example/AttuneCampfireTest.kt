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
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttuneLuaParser
import com.example.data.AttunePackageDiff
import com.example.data.AttuneSnapshot
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepRefType
import com.example.data.AttuneStepState
import com.example.data.AttuneToonRecord
import com.example.data.AttuneZipImportResult
import com.example.data.AttuneZipImporter
import com.example.data.EvaluatedAttuneStep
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
import com.example.data.decodeAttunePackageJson
import com.example.data.encodeAttunePackageJson
import com.example.data.sha256Hex
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.AttuneImportState
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.CampfireAttuneBreakdownSheet
import com.example.ui.components.CampfireAttuneCard
import com.example.ui.components.SettingsBottomSheet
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
import org.json.JSONObject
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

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

    @Test
    fun breakdownSheet_longTitleAndLongRequiresLabel_stacksRequiresBelowTitle_preservesWidth_andAlignsShortBadges() {
        val longShrineTitle =
            "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law."
        val step1 = AttuneStepDefinition(
            stepKey = "120-10",
            questTitle = "Reach level 48",
            actionSummary = "Reach level 48",
            minLevel = 48,
            stepKind = AttuneStepKind.LEVEL
        )
        val step2 = AttuneStepDefinition(
            stepKey = "120-20",
            questTitle = "Franclorn Forgewright",
            actionSummary = "Talk to Franclorn Forgewright in Blackrock Mountain",
            minLevel = 48,
            prerequisiteStepKeys = listOf("120-10"),
            stepKind = AttuneStepKind.INTERACT,
            zoneName = "Blackrock Mountain"
        )
        val step3 = AttuneStepDefinition(
            stepKey = "120-60",
            questTitle = longShrineTitle,
            actionSummary = "Interact with $longShrineTitle in Blackrock Depths",
            minLevel = 48,
            prerequisiteStepKeys = listOf("120-20"),
            stepKind = AttuneStepKind.CLICK,
            zoneName = "Blackrock Depths"
        )
        val step4 = AttuneStepDefinition(
            stepKey = "120-65",
            questTitle = "Dark Iron Legacy",
            actionSummary = "Complete Dark Iron Legacy in Blackrock Depths",
            minLevel = 48,
            prerequisiteStepKeys = listOf("120-60"),
            stepKind = AttuneStepKind.QUEST,
            zoneName = "Blackrock Depths"
        )
        val chain = AttuneChainDefinition(
            chainId = "120",
            chainName = "Blackrock Depths",
            minLevel = 48,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(step1, step2, step3, step4)
        )
        val evaluation = AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chain,
            nextStep = step2,
            completedCount = 1,
            totalCount = 4,
            surveyEpochMs = 1_797_700_000L * 1000L,
            surveyAgeLabel = "Surveyed 1h ago",
            isStale = false,
            steps = listOf(
                EvaluatedAttuneStep(step1, AttuneStepState.DONE),
                EvaluatedAttuneStep(step2, AttuneStepState.READY_NEXT),
                EvaluatedAttuneStep(step3, AttuneStepState.LOCKED_PREREQ, listOf("Franclorn Forgewright")),
                EvaluatedAttuneStep(step4, AttuneStepState.LOCKED_PREREQ, listOf(longShrineTitle))
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CampfireAttuneBreakdownSheet(
                    evaluation = evaluation,
                    onDismiss = {},
                    onSync = {},
                    busySyncing = false
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_attune_breakdown_sheet").assertIsDisplayed()

        // Short Done / Next step badges remain inline on the right of their title row
        val doneTitleBounds = composeRule.onNodeWithTag("campfire_attune_step_title_120-10")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val doneStatusBounds = composeRule.onNodeWithTag("campfire_attune_step_status_120-10")
            .assertIsDisplayed()
            .assertTextContains("Done")
            .getBoundsInRoot()
        assertTrue(
            "Done badge should stay inline to the right of step title",
            doneStatusBounds.left >= doneTitleBounds.right
        )
        assertTrue(
            "Done badge should align vertically with step title",
            doneStatusBounds.top < doneTitleBounds.bottom
        )

        val nextTitleBounds = composeRule.onNodeWithTag("campfire_attune_step_title_120-20")
            .assertIsDisplayed()
            .getBoundsInRoot()
        val nextStatusBounds = composeRule.onNodeWithTag("campfire_attune_step_status_120-20")
            .assertIsDisplayed()
            .assertTextContains("Next step")
            .getBoundsInRoot()
        assertTrue(
            "Next step badge should stay inline to the right of step title",
            nextStatusBounds.left >= nextTitleBounds.right
        )

        // Step 3 (long title + short prereq): Requires stacks below title; title keeps full width; description is condensed
        val step3TitleNode = composeRule.onNodeWithTag("campfire_attune_step_title_120-60").performScrollTo()
        val step3StatusNode = composeRule.onNodeWithTag("campfire_attune_step_status_120-60").performScrollTo()
        val step3TitleBounds = step3TitleNode.assertIsDisplayed().getBoundsInRoot()
        val step3StatusBounds = step3StatusNode
            .assertIsDisplayed()
            .assertTextContains("Requires Franclorn Forgewright")
            .getBoundsInRoot()
        assertTrue(
            "Requires label must stack below title instead of squeezing it",
            step3StatusBounds.top >= step3TitleBounds.bottom
        )
        assertTrue(
            "Long step title must retain usable width (>= 180.dp), got ${step3TitleBounds.right - step3TitleBounds.left}",
            (step3TitleBounds.right - step3TitleBounds.left) >= 180.dp
        )
        composeRule.onNodeWithTag("campfire_attune_step_desc_120-60")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Interact in Blackrock Depths")

        // Step 4 (depends on long Step 3 title): prereq condensed to "Requires Step 3" and stacked below title without crushing "Dark Iron Legacy"
        val step4TitleNode = composeRule.onNodeWithTag("campfire_attune_step_title_120-65").performScrollTo()
        val step4StatusNode = composeRule.onNodeWithTag("campfire_attune_step_status_120-65").performScrollTo()
        val step4TitleBounds = step4TitleNode.assertIsDisplayed().getBoundsInRoot()
        val step4StatusBounds = step4StatusNode
            .assertIsDisplayed()
            .assertTextContains("Requires Step 3")
            .getBoundsInRoot()
        assertTrue(
            "Requires Step 3 must stack below Step 4 title",
            step4StatusBounds.top >= step4TitleBounds.bottom
        )
        assertTrue(
            "Step 4 title must not collapse into a narrow column (>= 180.dp), got ${step4TitleBounds.right - step4TitleBounds.left}",
            (step4TitleBounds.right - step4TitleBounds.left) >= 180.dp
        )
    }

    @Test
    fun multiCharacterAndMultiDungeon_filtersByLevelFactionClassAndProgress_withUnsyncedFallback() {
        val surveySec = 1_797_700_000L
        val nowMs = (surveySec + 3_600L) * 1000L

        val brdChain = AttuneChainDefinition(
            chainId = "120",
            chainName = "Blackrock Depths Key",
            minLevel = 48,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("120-10", "Reach level 48", "Reach level 48", 48, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition(
                    "120-20",
                    "Franclorn Forgewright",
                    "Talk to Franclorn Forgewright in Blackrock Mountain",
                    48,
                    prerequisiteStepKeys = listOf("120-10"),
                    stepKind = AttuneStepKind.INTERACT
                )
            )
        )
        val mcChain = AttuneChainDefinition(
            chainId = "200",
            chainName = "Molten Core",
            minLevel = 55,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("200-10", "Attunement to the Core", "Accept Attunement to the Core", 55, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition(
                    "200-20",
                    "Core Fragment",
                    "Loot Core Fragment inside Blackrock Depths",
                    55,
                    prerequisiteStepKeys = listOf("200-10"),
                    stepKind = AttuneStepKind.ITEM,
                    refType = AttuneStepRefType.ITEM,
                    refId = 17966
                )
            )
        )
        val onyxiaHordeChain = AttuneChainDefinition(
            chainId = "210",
            chainName = "Onyxia's Lair",
            minLevel = 55,
            factionGate = WowFaction.HORDE,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("210-10", "Warlord's Command", "Accept Warlord's Command in Kargath", 55, factionGate = WowFaction.HORDE, stepKind = AttuneStepKind.QUEST)
            )
        )
        val scarletAllianceChain = AttuneChainDefinition(
            chainId = "220",
            chainName = "Scarlet Monastery Key",
            minLevel = 30,
            factionGate = WowFaction.ALLIANCE,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("220-10", "The Scarlet Key", "Loot The Scarlet Key in Scarlet Monastery", 30, factionGate = WowFaction.ALLIANCE, stepKind = AttuneStepKind.ITEM)
            )
        )
        val priestOnlyChain = AttuneChainDefinition(
            chainId = "230",
            chainName = "Benediction",
            minLevel = 60,
            classGate = WowClass.PRIEST,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("230-10", "The Balance of Light and Shadow", "Complete The Balance of Light and Shadow", 60, classGate = WowClass.PRIEST, stepKind = AttuneStepKind.QUEST)
            )
        )
        val allChains = listOf(brdChain, mcChain, onyxiaHordeChain, scarletAllianceChain, priestOnlyChain)
        val multiPkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Test",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = nowMs,
            contentHash = "multi-test-hash",
            chain = brdChain,
            chains = allChains
        )

        val talan = ForeverCharacter(
            id = "horde_shaman_talan",
            name = "Talan",
            wowClass = WowClass.SHAMAN,
            spec = "Restoration",
            level = 58,
            averageItemLevel = 58,
            faction = WowFaction.HORDE,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val grom = ForeverCharacter(
            id = "horde_warrior_grom",
            name = "Grom",
            wowClass = WowClass.WARRIOR,
            spec = "Protection",
            level = 60,
            averageItemLevel = 62,
            faction = WowFaction.HORDE,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val lyraUnsynced = ForeverCharacter(
            id = "alliance_priest_lyra",
            name = "Lyra",
            wowClass = WowClass.PRIEST,
            spec = "Holy",
            level = 35,
            averageItemLevel = 34,
            faction = WowFaction.ALLIANCE,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val elaraUnsynced = ForeverCharacter(
            id = "alliance_priest_elara",
            name = "Elara",
            wowClass = WowClass.PRIEST,
            spec = "Discipline",
            level = 60,
            averageItemLevel = 63,
            faction = WowFaction.ALLIANCE,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val niraLowLevel = ForeverCharacter(
            id = "horde_mage_nira",
            name = "Nira",
            wowClass = WowClass.MAGE,
            spec = "Frost",
            level = 18,
            averageItemLevel = 18,
            faction = WowFaction.HORDE,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        val snapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Talan",
                    name = "Talan",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.SHAMAN,
                    level = 58,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = setOf("120-10"),
                    nextSteps = setOf("120-20")
                ),
                AttuneToonRecord(
                    tableKey = "Grom",
                    name = "Grom",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.WARRIOR,
                    level = 60,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = setOf("120-10", "120-20", "200-10"),
                    nextSteps = setOf("200-20"),
                    attunedPercentages = mapOf("120" to 100),
                    skippedChains = setOf("210")
                )
            )
        )

        // 1. Planner unit checks across all 5 characters
        val talanEval = AttuneCampfirePlanner.evaluateAll(snapshot, talan, allChains, nowMs)
            as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertTrue(talanEval.hasSyncedProgress)
        assertEquals("120", talanEval.chain.chainId) // In-progress chain ranked first
        assertEquals(setOf("120", "200", "210"), talanEval.allEligibleChains.map { it.chain.chainId }.toSet())

        val gromEval = AttuneCampfirePlanner.evaluateAll(snapshot, grom, allChains, nowMs)
            as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(listOf("200"), gromEval.allEligibleChains.map { it.chain.chainId })
        assertEquals("200-20", gromEval.nextStep.stepKey)

        val lyraEval = AttuneCampfirePlanner.evaluateAll(snapshot, lyraUnsynced, allChains, nowMs)
            as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertFalse("Unsynced character should report hasSyncedProgress = false", lyraEval.hasSyncedProgress)
        assertEquals(listOf("220"), lyraEval.allEligibleChains.map { it.chain.chainId })
        assertEquals("220-10", lyraEval.nextStep.stepKey)

        val elaraEval = AttuneCampfirePlanner.evaluateAll(snapshot, elaraUnsynced, allChains, nowMs)
            as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertFalse(elaraEval.hasSyncedProgress)
        // Lv 30 Scarlet Monastery Key ("220") is grey-XP for Lv 60 Elara and filtered out,
        // while Lv 48-60 endgame chains (BRD, MC, Benediction) remain eligible at cap.
        assertEquals(setOf("120", "200", "230"), elaraEval.allEligibleChains.map { it.chain.chainId }.toSet())
        val elaraBrd = elaraEval.allEligibleChains.first { it.chain.chainId == "120" }
        assertEquals("Lv 60 unsynced character should treat Lv 48 LEVEL step as met", "120-20", elaraBrd.nextStep.stepKey)

        val niraEval = AttuneCampfirePlanner.evaluateAll(snapshot, niraLowLevel, allChains, nowMs)
        assertFalse("Under-leveled unsynced character should hide card", niraEval.shouldShowCampfireCard)
        assertTrue("Expected UnderLeveled evaluation for Lv 18 character, got $niraEval", niraEval is AttuneCampfireEvaluation.UnderLeveled)

        // 2. CampfireScreen UI check: switch characters and switch dungeons via chain chips
        var activeHero by mutableStateOf(talan)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(talan, grom, lyraUnsynced, niraLowLevel),
                        attuneSnapshot = snapshot,
                        attunePackage = multiPkg
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths Key")
        composeRule.onNodeWithTag("campfire_attune_chain_switcher").assertIsDisplayed()

        // Tap Onyxia's Lair chip for Talan (scroll horizontal LazyRow switcher first for narrow viewports)
        composeRule.onNodeWithTag("campfire_attune_chain_switcher")
            .performScrollToNode(hasTestTag("campfire_attune_chain_chip_210"))
        composeRule.onNodeWithTag("campfire_attune_chain_chip_210").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Onyxia's Lair")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertTextContains("Warlord's Command", substring = true)

        // Switch to Grom (BRD done, Onyxia skipped -> Molten Core surfaces directly)
        composeRule.runOnIdle { activeHero = grom }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Molten Core")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertTextContains("Core Fragment", substring = true)

        // Switch to unsynced Lv 35 Alliance Priest Lyra -> Scarlet Monastery fallback card
        composeRule.runOnIdle { activeHero = lyraUnsynced }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Scarlet Monastery Key")
        composeRule.onNodeWithTag("campfire_attune_unsynced_notice")
            .assertIsDisplayed()
            .assertTextContains("No Attune.lua progress synced for Lyra", substring = true)

        // Switch to Lv 18 Nira -> card hidden
        composeRule.runOnIdle { activeHero = niraLowLevel }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()
    }

    private fun sleepingBagTestChain(
        actionSummary: String = "Inspect camp in Westfall",
        verifiedSource: String = "Attune Forever v16001-52",
        minLevel: Int = 48
    ) = AttuneChainDefinition(
        chainId = "10",
        chainName = "Sleeping Bag",
        minLevel = minLevel,
        verifiedSource = verifiedSource,
        steps = listOf(
            AttuneStepDefinition("10-10", "Find the Sleeping Bag", actionSummary, minLevel, stepKind = AttuneStepKind.CLICK),
            AttuneStepDefinition("10-90", "Done", "Chain complete", minLevel, prerequisiteStepKeys = listOf("10-10"), stepKind = AttuneStepKind.END)
        )
    )

    private fun brdKeyTestChain(
        verifiedSource: String = "Attune Forever v16001-52"
    ) = AttuneChainDefinition(
        chainId = "120",
        chainName = "Blackrock Depths Key",
        minLevel = 48,
        verifiedSource = verifiedSource,
        steps = listOf(
            AttuneStepDefinition("120-10", "Dark Iron Legacy", "Talk to Franclorn Forgewright", 48, stepKind = AttuneStepKind.INTERACT),
            AttuneStepDefinition("120-90", "Done", "Chain complete", 48, prerequisiteStepKeys = listOf("120-10"), stepKind = AttuneStepKind.END)
        )
    )

    @Test
    fun perCharacterAttuneSkip_persistsAcrossReloadAndReimports_isolatesCharacters_andRestoresCleanly() {
        val nowMs = 1_700_003_600_000L
        val sleepingBagChain = sleepingBagTestChain()
        val brdChain = brdKeyTestChain()
        val chains = listOf(sleepingBagChain, brdChain)
        val talan = ForeverCharacter(
            id = "char_talan",
            name = "Talan",
            wowClass = WowClass.SHAMAN,
            spec = "Restoration",
            level = 55,
            averageItemLevel = 56,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val grom = ForeverCharacter(
            id = "char_grom",
            name = "Grom",
            wowClass = WowClass.WARRIOR,
            spec = "Fury",
            level = 55,
            averageItemLevel = 58,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "attune_skip_persist_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)

        // Skip Sleeping Bag on Talan only
        store.skipAttuneChain(talan.id, "10")

        // Simulate ZIP re-import and Attune.lua re-sync -> skipped chains must stay intact
        val pkgV2 = AttuneDefinitionPackage(
            addonVersion = "16001-53",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-53.zip",
            importedAtMs = nowMs,
            contentHash = "hash_v2",
            chain = brdChain,
            chains = chains
        )
        store.saveAttunePackage(pkgV2)
        store.saveAttuneSnapshot(
            AttuneSnapshot(
                addonVersion = "16001-53",
                syncedAtMs = nowMs,
                toons = listOf(
                    AttuneToonRecord(
                        tableKey = "Talan",
                        name = "Talan",
                        faction = WowFaction.HORDE,
                        wowClass = WowClass.SHAMAN,
                        level = 55,
                        ownerRaw = 1,
                        surveyEpochSec = (nowMs / 1000L) - 300L
                    )
                )
            )
        )

        // Reload fresh SharedPreferencesPersonalStore instance
        val reloaded = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(setOf("10"), reloaded.state.value.skippedAttuneChainsFor(talan.id))
        assertTrue(reloaded.state.value.skippedAttuneChainsFor(grom.id).isEmpty())

        // Talan no longer sees Sleeping Bag and advances cleanly to BRD Key
        val talanEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = reloaded.state.value.attuneSnapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = reloaded.state.value.skippedAttuneChainsFor(talan.id)
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(listOf("120"), talanEval.allEligibleChains.map { it.chain.chainId })

        // Grom still sees both chains including Sleeping Bag
        val gromEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = reloaded.state.value.attuneSnapshot,
            character = grom,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = reloaded.state.value.skippedAttuneChainsFor(grom.id)
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(setOf("10", "120"), gromEval.allEligibleChains.map { it.chain.chainId }.toSet())

        // Skip BRD Key for Talan too -> AllLocallySkipped fallback surfaces cleanly
        reloaded.skipAttuneChain(talan.id, "120")
        val allSkippedEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = reloaded.state.value.attuneSnapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = reloaded.state.value.skippedAttuneChainsFor(talan.id)
        )
        assertTrue("Expected AllLocallySkipped, got $allSkippedEval", allSkippedEval is AttuneCampfireEvaluation.AllLocallySkipped)
        val skippedState = allSkippedEval as AttuneCampfireEvaluation.AllLocallySkipped
        assertEquals(2, skippedState.skippedCount)
        assertEquals(listOf("Sleeping Bag", "Blackrock Depths Key"), skippedState.skippedChainNames)

        // Restore clears Talan's skipped set and restores both proposals
        reloaded.clearSkippedAttuneChains(talan.id)
        val afterRestoreStore = SharedPreferencesPersonalStore(context, prefsName)
        assertTrue(afterRestoreStore.state.value.skippedAttuneChainsFor(talan.id).isEmpty())
        val restoredEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = afterRestoreStore.state.value.attuneSnapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = afterRestoreStore.state.value.skippedAttuneChainsFor(talan.id)
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(setOf("10", "120"), restoredEval.allEligibleChains.map { it.chain.chainId }.toSet())
    }

    @Test
    fun campfireScreen_skipAttuneChain_advancesProposal_isolatesOtherCharacter_andRestores() {
        val nowMs = 1_700_003_600_000L
        val brdChain = brdKeyTestChain()
        val sleepingBagChain = sleepingBagTestChain()
        val pkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = nowMs,
            contentHash = "hash_skip_ui",
            chain = brdChain,
            chains = listOf(brdChain, sleepingBagChain)
        )
        val talan = ForeverCharacter(
            id = "char_talan",
            name = "Talan",
            wowClass = WowClass.SHAMAN,
            spec = "Restoration",
            level = 55,
            averageItemLevel = 56,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val grom = ForeverCharacter(
            id = "char_grom",
            name = "Grom",
            wowClass = WowClass.WARRIOR,
            spec = "Fury",
            level = 55,
            averageItemLevel = 58,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        var activeHero by mutableStateOf(talan)
        var skippedByChar by mutableStateOf<Map<String, Set<String>>>(emptyMap())

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(talan, grom),
                        attunePackage = pkg,
                        skippedAttuneChainIds = skippedByChar[activeHero.id].orEmpty()
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onSkipAttuneChain = { chainId ->
                        val id = activeHero.id
                        skippedByChar = skippedByChar + (id to (skippedByChar[id].orEmpty() + chainId))
                    },
                    onRestoreSkippedAttuneChains = {
                        skippedByChar = skippedByChar - activeHero.id
                    },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        // Talan initially sees Blackrock Depths Key (closest to Lv 55)
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths Key")

        // Skip Blackrock Depths Key on Talan -> immediately promotes Sleeping Bag
        composeRule.onNodeWithTag("campfire_attune_skip_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Sleeping Bag")
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn")
            .assertIsDisplayed()

        // Switch to Grom -> Grom still sees Blackrock Depths Key unaffected
        composeRule.runOnIdle { activeHero = grom }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths Key")

        // Switch back to Talan and skip Sleeping Bag too -> compact AllLocallySkipped fallback appears
        composeRule.runOnIdle { activeHero = talan }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_skip_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_all_skipped_state")
            .assertIsDisplayed()

        // Tap Restore -> Blackrock Depths Key returns cleanly
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths Key")
    }

    @Test
    fun settingsBottomSheet_restoresSkippedAttuneChains_forActiveCharacter() {
        var restored = false
        val pkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = 1_700_003_600_000L,
            contentHash = "hash_settings_restore",
            chain = sleepingBagTestChain(actionSummary = "Inspect camp")
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Talan",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    attunePackage = pkg,
                    attuneImportState = AttuneImportState.Idle,
                    onImportAttuneZip = {},
                    skippedAttuneChainIds = setOf("10", "120"),
                    onRestoreSkippedAttuneChains = { restored = true }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_attune_skipped_chains_row")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_attune_restore_skipped_btn")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        assertTrue("Expected Settings restore button to invoke callback", restored)
    }

    @Test
    fun skippingTopNonDungeonChain_promotesNextEligibleDungeon_andShowsAllSkippedOnlyWhenNoneRemain() {
        val surveySec = 1_700_000_000L
        val nowMs = (surveySec + 3_600L) * 1000L

        val sleepingBagChain = AttuneChainDefinition(
            chainId = "10",
            chainName = "Sleeping Bag",
            minLevel = 25,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("10-10", "Inspect Westfall Camp", "Inspect camp in Westfall", 25, stepKind = AttuneStepKind.CLICK),
                AttuneStepDefinition(
                    "10-20",
                    "Follow the Trail",
                    "Check the charred note in Barrens",
                    25,
                    prerequisiteStepKeys = listOf("10-10"),
                    stepKind = AttuneStepKind.CLICK
                ),
                AttuneStepDefinition("10-90", "Done", "Chain complete", 25, prerequisiteStepKeys = listOf("10-20"), stepKind = AttuneStepKind.END)
            )
        )
        // Dungeon chain with an unrecorded-but-met LEVEL step and an opposite-faction prerequisite
        // on the shared step to ensure neither suppresses promotion when Sleeping Bag is skipped.
        val brdChain = AttuneChainDefinition(
            chainId = "120",
            chainName = "Blackrock Depths Key",
            minLevel = 48,
            verifiedSource = "Attune Forever v16001-52",
            steps = listOf(
                AttuneStepDefinition("120-10", "Reach level 48", "Reach level 48", 48, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition(
                    "120-15",
                    "Alliance Scout",
                    "Speak with Alliance scout",
                    48,
                    factionGate = WowFaction.ALLIANCE,
                    prerequisiteStepKeys = listOf("120-10"),
                    stepKind = AttuneStepKind.INTERACT
                ),
                AttuneStepDefinition(
                    "120-20",
                    "Franclorn Forgewright",
                    "Talk to Franclorn Forgewright in Blackrock Mountain",
                    48,
                    prerequisiteStepKeys = listOf("120-10", "120-15"),
                    stepKind = AttuneStepKind.INTERACT
                ),
                AttuneStepDefinition("120-90", "Done", "Chain complete", 48, prerequisiteStepKeys = listOf("120-20"), stepKind = AttuneStepKind.END)
            )
        )
        val chains = listOf(sleepingBagChain, brdChain)
        val pkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = nowMs,
            contentHash = "hash_skip_promotion",
            chain = brdChain,
            chains = chains
        )
        val talan = ForeverCharacter(
            id = "char_talan_promo",
            name = "Talan",
            wowClass = WowClass.SHAMAN,
            spec = "Restoration",
            level = 55,
            averageItemLevel = 56,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val snapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Talan",
                    name = "Talan",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.SHAMAN,
                    level = 55,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = setOf("10-10"),
                    nextSteps = setOf("10-20")
                )
            )
        )

        // 1. Planner check: Sleeping Bag ranks #1 initially; skipping it promotes BRD immediately
        val initialEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = emptySet()
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("10", initialEval.chain.chainId)
        assertEquals(listOf("10", "120"), initialEval.allEligibleChains.map { it.chain.chainId })

        val afterSkipSleepingBag = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = setOf("10")
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("120", afterSkipSleepingBag.chain.chainId)
        assertEquals("120-20", afterSkipSleepingBag.nextStep.stepKey)

        val afterSkipBoth = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = talan,
            chains = chains,
            nowMs = nowMs,
            locallySkippedChainIds = setOf("10", "120")
        ) as AttuneCampfireEvaluation.AllLocallySkipped
        assertEquals(2, afterSkipBoth.skippedCount)
        assertEquals(listOf("Sleeping Bag", "Blackrock Depths Key"), afterSkipBoth.skippedChainNames)

        // 2. CampfireScreen UI check: skip Sleeping Bag -> BRD promoted + "1 skipped · Restore";
        // skip BRD too -> AllLocallySkipped + "2 skipped · Restore"
        var skippedIds by mutableStateOf(emptySet<String>())
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = talan.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = talan,
                        characters = listOf(talan),
                        attuneSnapshot = snapshot,
                        attunePackage = pkg,
                        skippedAttuneChainIds = skippedIds
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onSkipAttuneChain = { chainId -> skippedIds = skippedIds + chainId },
                    onRestoreSkippedAttuneChains = { skippedIds = emptySet() },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Sleeping Bag")

        // Skip Sleeping Bag -> Blackrock Depths Key is promoted immediately with "1 skipped · Restore"
        composeRule.onNodeWithTag("campfire_attune_skip_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths Key")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertTextContains("Franclorn Forgewright", substring = true)
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn")
            .assertIsDisplayed()
            .assertTextContains("1 skipped · Restore", substring = true)

        // Skip Blackrock Depths Key too -> AllLocallySkipped state with "2 skipped · Restore"
        composeRule.onNodeWithTag("campfire_attune_skip_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_all_skipped_state")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn")
            .assertIsDisplayed()
            .assertTextContains("2 skipped · Restore", substring = true)

        // Restore brings back Sleeping Bag cleanly
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Sleeping Bag")
    }

    @Test
    fun manyChainsAndDuplicateNames_deduplicatesAndDisambiguatesChips_prioritizesLevelAppropriate_andKeepsCardCompact() {
        val nowMs = 1_774_521_600_000L // 2026-03-26T08:00:00Z
        val drugFreeyth = talanHero(level = 57).copy(
            id = "drug_freeyth_shaman",
            name = "Drug Freeyth",
            spec = "Elemental"
        )

        fun simpleDungeonChain(
            id: String,
            name: String,
            minLevel: Int,
            questTitle: String,
            actionSummary: String
        ): AttuneChainDefinition = AttuneChainDefinition(
            chainId = id,
            chainName = name,
            minLevel = minLevel,
            steps = listOf(
                AttuneStepDefinition(
                    stepKey = "$id-10",
                    questTitle = "Reach level $minLevel",
                    actionSummary = "Reach level $minLevel",
                    minLevel = minLevel,
                    stepKind = AttuneStepKind.LEVEL
                ),
                AttuneStepDefinition(
                    stepKey = "$id-20",
                    questTitle = questTitle,
                    actionSummary = actionSummary,
                    minLevel = minLevel,
                    prerequisiteStepKeys = listOf("$id-10"),
                    stepKind = AttuneStepKind.QUEST
                )
            ),
            verifiedSource = "Attune-Forever-v16001-52.zip"
        )

        // 1. Almost-complete chain (17/18 done): City of Dalaran
        val dalaranSteps = (1..18).map { idx ->
            AttuneStepDefinition(
                stepKey = "300-${idx * 10}",
                questTitle = if (idx == 18) "Return to Archmage Cedric" else "Dalaran Task $idx",
                actionSummary = if (idx == 18) "Turn in final Dalaran report" else "Complete Dalaran task $idx",
                minLevel = 20,
                prerequisiteStepKeys = if (idx == 1) emptyList() else listOf("300-${(idx - 1) * 10}"),
                stepKind = AttuneStepKind.QUEST
            )
        }
        val cityOfDalaran = AttuneChainDefinition(
            chainId = "300",
            chainName = "City of Dalaran",
            minLevel = 20,
            steps = dalaranSteps,
            verifiedSource = "Attune-Forever-v16001-52.zip"
        )

        // 2. Two distinct chains sharing the raw name "Blackrock Depths" + one exact duplicate of 120
        val brdKey = simpleDungeonChain(
            id = "120",
            name = "Blackrock Depths",
            minLevel = 48,
            questTitle = "Dark Iron Legacy",
            actionSummary = "Speak with Franclorn Forgewright for the Shadowforge Key"
        )
        val brdKeyExactDuplicate = brdKey.copy(
            chainId = "120_dup",
            steps = brdKey.steps.map { step ->
                step.copy(
                    stepKey = step.stepKey.replace("120-", "120_dup-"),
                    prerequisiteStepKeys = step.prerequisiteStepKeys.map { it.replace("120-", "120_dup-") }
                )
            }
        )
        val brdMcAttune = simpleDungeonChain(
            id = "125",
            name = "Blackrock Depths",
            minLevel = 55,
            questTitle = "Attunement to the Core",
            actionSummary = "Loot Core Fragment inside Blackrock Depths"
        )

        // 3. Level-appropriate Lv 50-57 endgame dungeons/raids + 2 already-completed chains
        val highLevelChains = listOf(
            simpleDungeonChain("210", "Onyxia's Lair", 55, "Warlord's Command", "Speak with Warlord Goretooth"),
            simpleDungeonChain("220", "Upper Blackrock Spire", 55, "Seal of Ascension", "Collect three gems in LBRS"),
            simpleDungeonChain("230", "Scholomance", 55, "The Skeleton Key", "Complete Plaguelands key quests"),
            simpleDungeonChain("240", "Stratholme", 55, "Key to the City", "Defeat Magistrate Barthilas"),
            simpleDungeonChain("250", "Blackwing Lair", 55, "Blackhand's Command", "Loot Blackhand's Command"),
            simpleDungeonChain("255", "Dire Maul", 50, "Crescent Key", "Chase Pusillin in Dire Maul East")
        )
        val completedByPctChain = simpleDungeonChain(
            id = "200",
            name = "Molten Core",
            minLevel = 55,
            questTitle = "Attunement to the Core",
            actionSummary = "Return Core Fragment to Lothos"
        )
        val completedByStepsChain = simpleDungeonChain(
            id = "260",
            name = "Naxxramas Prep",
            minLevel = 55,
            questTitle = "The Dread Citadel",
            actionSummary = "Speak with Archmage Angela Dosantos"
        )

        // 4. Ten outleveled grey-XP low-level dungeons (with only LEVEL steps marked done in Attune.lua)
        val lowLevelSpecs = listOf(
            Triple("10", "Ragefire Chasm", 13),
            Triple("15", "Wailing Caverns", 15),
            Triple("20", "Blackfathom Deeps", 20),
            Triple("22", "Shadowfang Keep", 22),
            Triple("24", "Razorfen Kraul", 24),
            Triple("28", "Gnomeregan", 28),
            Triple("32", "Scarlet Monastery", 32),
            Triple("35", "Razorfen Downs", 35),
            Triple("38", "Uldaman", 38),
            Triple("45", "The Temple of Atal'Hakkar", 45)
        )
        val lowLevelChains = lowLevelSpecs.map { (id, name, lvl) ->
            simpleDungeonChain(
                id = id,
                name = name,
                minLevel = lvl,
                questTitle = "$name Intro",
                actionSummary = "Enter $name"
            )
        }

        // Seed low-level grey-XP and completed chains alongside active/endgame chains.
        val allSeededChains = lowLevelChains + listOf(
            brdKey,
            brdKeyExactDuplicate,
            brdMcAttune,
            cityOfDalaran,
            completedByPctChain,
            completedByStepsChain
        ) + highLevelChains
        assertEquals(22, allSeededChains.size)

        val pkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = nowMs - 10_000L,
            contentHash = "hash_many_chains",
            chain = cityOfDalaran,
            chains = allSeededChains
        )

        val doneStepKeys = buildSet {
            // 17 of 18 steps done in City of Dalaran (real quest progress -> kept!)
            (1..17).forEach { idx -> add("300-${idx * 10}") }
            // Real Attune.lua marks met LEVEL steps done on every low-level dungeon (NOT real quest progress)
            lowLevelSpecs.forEach { (id, _, _) -> add("$id-10") }
            add("120-10")
            add("120_dup-10")
            add("125-10")
            highLevelChains.forEach { add("${it.chainId}-10") }
            // Completed by steps: all actionable steps done (even without attunedPercentages entry)
            add("260-20")
        }

        val snapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs - 5_000L,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Drug Freeyth",
                    name = "Drug Freeyth",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.SHAMAN,
                    level = 57,
                    ownerRaw = 1,
                    surveyEpochSec = (nowMs - 60_000L) / 1000L,
                    attunedPercentages = mapOf("200" to 100),
                    doneSteps = doneStepKeys,
                    nextSteps = setOf("300-180")
                )
            )
        )

        // 1. Planner checks: completed & grey-XP chains excluded, duplicate dropped, distinct same-named disambiguated
        val evaluation = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = drugFreeyth,
            chains = allSeededChains,
            nowMs = nowMs
        )
        assertTrue(evaluation is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val verified = evaluation as AttuneCampfireEvaluation.VerifiedStepAvailable

        // 22 seeded -> 10 grey-XP excluded, 2 completed excluded, 1 exact duplicate dropped -> 9 eligible chains
        assertEquals(9, verified.allEligibleChains.size)
        val rankedIds = verified.allEligibleChains.map { it.chain.chainId }
        assertFalse("Exact duplicate should be dropped", "120_dup" in rankedIds)
        assertFalse("Completed chain (100% attuned) should be excluded", "200" in rankedIds)
        assertFalse("Completed chain (all steps done) should be excluded", "260" in rankedIds)
        lowLevelSpecs.forEach { (id, name, _) ->
            assertFalse("Grey-XP chain $name should be excluded for Lv 57", id in rankedIds)
        }

        // City of Dalaran (17/18 real progress) ranks #1
        assertEquals("300", verified.chain.chainId)
        assertEquals(17, verified.completedCount)
        assertEquals(18, verified.totalCount)

        // All 8 Lv 48-57 endgame chains follow City of Dalaran
        assertEquals(
            setOf("300", "120", "125", "210", "220", "230", "240", "250", "255"),
            rankedIds.toSet()
        )

        // Disambiguated labels are 100% unique and distinguish both Blackrock Depths chains
        val labels = AttuneCampfirePlanner.disambiguatedChainLabels(verified.allEligibleChains)
        assertEquals(verified.allEligibleChains.size, labels.values.map { it.lowercase() }.toSet().size)
        assertEquals("Blackrock Depths (Key)", labels["120"])
        assertEquals("Blackrock Depths (MC Attune)", labels["125"])

        // 2. Compose UI check: single compact horizontal switcher + More (4) + picker sheet selection
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drugFreeyth.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = drugFreeyth,
                        characters = listOf(drugFreeyth),
                        attuneSnapshot = snapshot,
                        attunePackage = pkg
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))

        val switcherBounds = composeRule.onNodeWithTag("campfire_attune_chain_switcher").getBoundsInRoot()
        val switcherHeight = switcherBounds.bottom - switcherBounds.top
        assertTrue(
            "Expected single-row Attune switcher height < 72.dp, got $switcherHeight",
            switcherHeight < 72.dp
        )

        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertIsDisplayed()
            .assertTextContains("City of Dalaran")
        composeRule.onNodeWithTag("campfire_attune_progress_count")
            .assertIsDisplayed()
            .assertTextContains("17/18 done")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Return to Archmage Cedric", substring = true)

        // Inline chips are capped at 5 + "More (4)" chip
        composeRule.onNodeWithTag("campfire_attune_chain_switcher")
            .performScrollToNode(hasTestTag("campfire_attune_more_chains_btn"))
        composeRule.onNodeWithTag("campfire_attune_more_chains_btn")
            .assertIsDisplayed()
            .assertTextContains("More (4)")
            .performClick()
        composeRule.waitForIdle()

        // Picker sheet shows all 9 eligible chains with disambiguated Blackrock Depths labels
        composeRule.onNodeWithTag("campfire_attune_chain_picker_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_picker_list")
            .performScrollToNode(hasTestTag("campfire_attune_picker_row_120"))
        composeRule.onNodeWithTag("campfire_attune_picker_row_120")
            .assertIsDisplayed()
            .assertTextContains("Blackrock Depths (Key)", substring = true)
            .performClick()
        composeRule.waitForIdle()

        // Selecting from picker updates the active card immediately and pins it into the top bar
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertTextContains("Blackrock Depths (Key)")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertTextContains("Dark Iron Legacy", substring = true)
    }

    @Test
    fun completedAndGreyXpChains_areExcluded_andEmptyFallbackDistinguishesNoXpWorthyVsSkipped() {
        val nowMs = 1_774_521_600_000L
        val surveySec = (nowMs - 120_000L) / 1000L
        val lv57Shaman = talanHero(level = 57).copy(id = "hero_lv57", name = "Drug Freeyth")
        val lv60Shaman = talanHero(level = 60).copy(id = "hero_lv60", name = "Cap Hero")

        val wailingCaverns = AttuneChainDefinition(
            chainId = "15",
            chainName = "Wailing Caverns",
            minLevel = 15,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("15-10", "Reach level 15", "Reach level 15", 15, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition("15-20", "Leaders of the Fang", "Defeat the four Druid Lords", 15, prerequisiteStepKeys = listOf("15-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("15-90", "Done", "Complete", 15, prerequisiteStepKeys = listOf("15-20"), stepKind = AttuneStepKind.END)
            )
        )
        val sunkenTemple = AttuneChainDefinition(
            chainId = "45",
            chainName = "The Temple of Atal'Hakkar",
            minLevel = 45,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("45-10", "Reach level 45", "Reach level 45", 45, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition("45-20", "Into the Temple", "Enter the Temple of Atal'Hakkar", 45, prerequisiteStepKeys = listOf("45-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("45-90", "Done", "Complete", 45, prerequisiteStepKeys = listOf("45-20"), stepKind = AttuneStepKind.END)
            )
        )
        val brdDoneBySteps = AttuneChainDefinition(
            chainId = "120",
            chainName = "Blackrock Depths",
            minLevel = 48,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("120-10", "Reach level 48", "Reach level 48", 48, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition("120-20", "Dark Iron Legacy", "Obtain Shadowforge Key", 48, prerequisiteStepKeys = listOf("120-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("120-90", "Done", "Complete", 48, prerequisiteStepKeys = listOf("120-20"), stepKind = AttuneStepKind.END)
            )
        )
        val mcDoneByLuaBool = AttuneChainDefinition(
            chainId = "200",
            chainName = "Molten Core",
            minLevel = 55,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("200-10", "Attunement to the Core", "Loot Core Fragment", 55, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("200-90", "Done", "Complete", 55, prerequisiteStepKeys = listOf("200-10"), stepKind = AttuneStepKind.END)
            )
        )
        val naxxLv60 = AttuneChainDefinition(
            chainId = "290",
            chainName = "Naxxramas",
            minLevel = 60,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("290-10", "The Dread Citadel", "Attune to Naxxramas", 60, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("290-90", "Done", "Complete", 60, prerequisiteStepKeys = listOf("290-10"), stepKind = AttuneStepKind.END)
            )
        )

        // 1. AttuneLuaParser handles boolean/decimal attuned percentages & positive numeric done timestamps
        val parsed = AttuneLuaParser.parse(
            """
            Attune_DB = {
                ["version"] = "16001-52",
                ["toons"] = {
                    ["Drug Freeyth"] = {
                        ["name"] = "Drug Freeyth",
                        ["class"] = "SHAMAN",
                        ["level"] = "57",
                        ["faction"] = "Horde",
                        ["owner"] = 1,
                        ["survey"] = $surveySec,
                        ["attuned"] = {
                            ["200"] = true,
                        },
                        ["done"] = {
                            ["120-20"] = 1774500000,
                            ["15-10"] = 1,
                            ["45-10"] = 1,
                        },
                        ["next"] = {},
                        ["skip"] = {},
                    },
                },
            }
            """.trimIndent()
        )
        val snapshot = parsed.toSnapshot(syncedAtMs = nowMs)
        val parsedToon = snapshot.toons.single()
        assertEquals(100, parsedToon.attunedPercentages["200"])
        assertTrue("120-20" in parsedToon.doneSteps)

        // 2. Lv 57: BRD completed (met LEVEL + done QUEST), MC completed (attuned = true), WC & ST grey-XP -> NoXpWorthyRemaining
        val chains = listOf(wailingCaverns, sunkenTemple, brdDoneBySteps, mcDoneByLuaBool)
        val evalLv57 = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = lv57Shaman,
            chains = chains,
            nowMs = nowMs
        )
        assertTrue("Expected NoXpWorthyRemaining, got $evalLv57", evalLv57 is AttuneCampfireEvaluation.NoXpWorthyRemaining)
        val noXp = evalLv57 as AttuneCampfireEvaluation.NoXpWorthyRemaining
        assertEquals(2, noXp.outLeveledCount)
        assertEquals(2, noXp.completedCount)

        // 3. Lv 60 cap handling: BRD (48), MC (55), and Naxx (60) all stay eligible at Lv 60 while WC (15) & ST (45) stay excluded
        val evalLv60 = AttuneCampfirePlanner.evaluateAll(
            snapshot = null,
            character = lv60Shaman,
            chains = chains + naxxLv60,
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable at Lv 60, got $evalLv60", evalLv60 is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val lv60Ids = (evalLv60 as AttuneCampfireEvaluation.VerifiedStepAvailable).allEligibleChains.map { it.chain.chainId }.toSet()
        assertEquals(setOf("120", "200", "290"), lv60Ids)

        // 4. CampfireScreen UI distinguishes "No XP-worthy attunements remaining" from "N skipped · Restore"
        val pkg = AttuneDefinitionPackage(
            addonVersion = "16001-52",
            interfaceVersions = listOf("16001"),
            author = "Attune",
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = nowMs,
            contentHash = "hash_no_xp_worthy",
            chain = brdDoneBySteps,
            chains = chains
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = lv57Shaman.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = lv57Shaman,
                        characters = listOf(lv57Shaman),
                        attuneSnapshot = snapshot,
                        attunePackage = pkg,
                        skippedAttuneChainIds = emptySet()
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_no_xp_worthy_state")
            .assertIsDisplayed()
        composeRule.onNodeWithText("No XP-worthy attunements remaining")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_all_skipped_state")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_restore_skipped_btn")
            .assertDoesNotExist()
    }

    @Test
    fun lv57SelectorPool_excludesCompletedAndGreyXpDungeonsWithPartialProgressOrMissingLevelMetadata_whileKeepingActiveDalaran() {
        val nowMs = 1_774_521_600_000L
        val surveySec = (nowMs - 180_000L) / 1000L
        val drugFreeyth = talanHero(level = 57).copy(id = "hero_drug_lv57", name = "Drug Freeyth")
        val lv60Hero = talanHero(level = 60).copy(id = "hero_cap_60", name = "Cap Hero")

        // 1. Wailing Caverns: missing level metadata (minLevel = 1) AND partial old leveling quests in done/next
        val wailingCavernsPartialNoLevel = AttuneChainDefinition(
            chainId = "15",
            chainName = "Wailing Caverns",
            minLevel = 1,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("15-10", "Serpentbloom", "Collect Serpentbloom", 1, zoneName = "Wailing Caverns", stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("15-20", "Deviate Eradication", "Slay Deviate creatures", 1, prerequisiteStepKeys = listOf("15-10"), zoneName = "Wailing Caverns", stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("15-30", "Leaders of the Fang", "Defeat the four Druid Lords", 1, prerequisiteStepKeys = listOf("15-20"), zoneName = "Wailing Caverns", stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("15-90", "Done", "Complete", 1, prerequisiteStepKeys = listOf("15-30"), stepKind = AttuneStepKind.END)
            )
        )

        // 2. The Temple of Atal'Hakkar ("The Temple"): partial old progress AND a Lv 50 late quest step
        val sunkenTemplePartialWithLv50Step = AttuneChainDefinition(
            chainId = "45",
            chainName = "The Temple of Atal'Hakkar",
            minLevel = 45,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("45-10", "Into the Temple", "Speak with Brohann Caskbelly", 45, zoneName = "Swamp of Sorrows", stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("45-20", "Jammal'an the Prophet", "Defeat Jammal'an", 50, prerequisiteStepKeys = listOf("45-10"), zoneName = "The Temple of Atal'Hakkar", stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("45-90", "Done", "Complete", 50, prerequisiteStepKeys = listOf("45-20"), stepKind = AttuneStepKind.END)
            )
        )
        val shortNamedTemple = AttuneChainDefinition(
            chainId = "46",
            chainName = "The Temple",
            minLevel = 1,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("46-10", "The God Hakkar", "Enter the Sunken Temple", 1, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("46-20", "The Essence of Eranikus", "Slay Shade of Eranikus", 50, prerequisiteStepKeys = listOf("46-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("46-90", "Done", "Complete", 50, prerequisiteStepKeys = listOf("46-20"), stepKind = AttuneStepKind.END)
            )
        )

        // 3. Un-leveled non-dungeon chain (minLevel = 1, no dungeon match, low/zero progress):
        // explicitly classified as level-1 (OutLeveled for Lv 6+) instead of silently kept.
        val unleveledBarrensChain = AttuneChainDefinition(
            chainId = "77",
            chainName = "Crossroads Logistics",
            minLevel = 1,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("77-10", "Supply Crate", "Collect crates", 1, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("77-20", "Report to Sergra", "Report back", 1, prerequisiteStepKeys = listOf("77-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("77-30", "Deliver Manifest", "Deliver manifest", 1, prerequisiteStepKeys = listOf("77-20"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("77-40", "Final Signoff", "Turn in signoff", 1, prerequisiteStepKeys = listOf("77-30"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("77-90", "Done", "Complete", 1, prerequisiteStepKeys = listOf("77-40"), stepKind = AttuneStepKind.END)
            )
        )

        // 4. Completed chain (100% / all actionable steps done)
        val completedBrd = AttuneChainDefinition(
            chainId = "120",
            chainName = "Blackrock Depths",
            minLevel = 48,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("120-10", "Dark Iron Legacy", "Obtain Shadowforge Key", 48, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("120-90", "Done", "Complete", 48, prerequisiteStepKeys = listOf("120-10"), stepKind = AttuneStepKind.END)
            )
        )

        // 5. Explicitly active near-completion chain: City of Dalaran (17/18 done)
        val dalaranSteps = (1..18).map { idx ->
            AttuneStepDefinition(
                stepKey = "300-${idx * 10}",
                questTitle = if (idx == 18) "Return to Archmage Cedric" else "Dalaran Task $idx",
                actionSummary = if (idx == 18) "Turn in final Dalaran report" else "Complete Dalaran task $idx",
                minLevel = 1, // Even without level metadata, 17/18 active completion keeps it visible
                prerequisiteStepKeys = if (idx == 1) emptyList() else listOf("300-${(idx - 1) * 10}"),
                stepKind = AttuneStepKind.QUEST
            )
        } + AttuneStepDefinition(
            stepKey = "300-900",
            questTitle = "Done",
            actionSummary = "Complete",
            minLevel = 1,
            prerequisiteStepKeys = listOf("300-180"),
            stepKind = AttuneStepKind.END
        )
        val cityOfDalaran = AttuneChainDefinition(
            chainId = "300",
            chainName = "City of Dalaran",
            minLevel = 1,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = dalaranSteps
        )

        // 6. Eligible Lv 50-55 endgame chains + Lv 60 Temple of Ahn'Qiraj (must NOT match Sunken Temple!)
        val onyxia = AttuneChainDefinition(
            chainId = "210",
            chainName = "Onyxia's Lair",
            minLevel = 50,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("210-10", "Warlord's Command", "Speak with Warlord Goretooth", 50, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("210-90", "Done", "Complete", 50, prerequisiteStepKeys = listOf("210-10"), stepKind = AttuneStepKind.END)
            )
        )
        val bwl = AttuneChainDefinition(
            chainId = "220",
            chainName = "Blackwing Lair",
            minLevel = 55,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("220-10", "Blackhand's Command", "Loot Blackhand's Command", 55, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("220-90", "Done", "Complete", 55, prerequisiteStepKeys = listOf("220-10"), stepKind = AttuneStepKind.END)
            )
        )
        val templeOfAhnQiraj = AttuneChainDefinition(
            chainId = "280",
            chainName = "Temple of Ahn'Qiraj",
            minLevel = 60,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("280-10", "The Scepter of the Shifting Sands", "Begin AQ40 scepter line", 60, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("280-90", "Done", "Complete", 60, prerequisiteStepKeys = listOf("280-10"), stepKind = AttuneStepKind.END)
            )
        )

        val doneSteps = buildSet {
            // Partial old progress in Wailing Caverns (2/3 done) and Sunken Temple (1/2 done)
            add("15-10")
            add("15-20")
            add("45-10")
            add("46-10")
            // Low partial progress in un-leveled chain (1/4 done)
            add("77-10")
            // Completed BRD
            add("120-10")
            // 17/18 done in City of Dalaran
            for (idx in 1..17) add("300-${idx * 10}")
        }
        val snapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Drug Freeyth",
                    name = "Drug Freeyth",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.SHAMAN,
                    level = 57,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = doneSteps,
                    nextSteps = setOf("15-30", "45-20", "46-20", "77-20", "300-180")
                )
            )
        )

        val allChains = listOf(
            wailingCavernsPartialNoLevel,
            sunkenTemplePartialWithLv50Step,
            shortNamedTemple,
            unleveledBarrensChain,
            completedBrd,
            cityOfDalaran,
            onyxia,
            bwl,
            templeOfAhnQiraj
        )

        // Documented no-level-metadata classification check
        val wcClass = AttuneCampfirePlanner.resolveChainLevelInfo(
            wailingCavernsPartialNoLevel,
            wailingCavernsPartialNoLevel.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(15, wcClass.effectiveMinLevel)
        assertEquals(24, wcClass.effectiveMaxLevel)
        assertTrue(wcClass.isKnownClassicLevelingDungeon)
        assertTrue(wcClass.isDungeonChain)
        val unleveledClass = AttuneCampfirePlanner.resolveChainLevelInfo(
            unleveledBarrensChain,
            unleveledBarrensChain.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(1, unleveledClass.effectiveMinLevel)
        assertEquals(1, unleveledClass.effectiveMaxLevel)
        assertFalse(unleveledClass.hasExplicitLevelMetadata)
        assertFalse(unleveledClass.isKnownClassicLevelingDungeon)

        // Planner check for Lv 57 Drug Freeyth: ONLY City of Dalaran (17/18) + Onyxia + BWL survive
        val eval = AttuneCampfirePlanner.evaluateAll(
            snapshot = snapshot,
            character = drugFreeyth,
            chains = allChains,
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable, got $eval", eval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val verified = eval as AttuneCampfireEvaluation.VerifiedStepAvailable
        val eligibleIds = verified.allEligibleChains.map { it.chain.chainId }
        assertEquals(listOf("300", "220", "210"), eligibleIds)
        assertEquals("300", verified.chain.chainId)
        assertEquals(17, verified.completedCount)
        assertEquals(18, verified.totalCount)

        // Temple of Ahn'Qiraj is NOT misclassified as Sunken Temple at Lv 60
        val lv60Eval = AttuneCampfirePlanner.evaluateAll(
            snapshot = null,
            character = lv60Hero,
            chains = listOf(sunkenTemplePartialWithLv50Step, templeOfAhnQiraj),
            nowMs = nowMs
        ) as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(listOf("280"), lv60Eval.allEligibleChains.map { it.chain.chainId })

        // Compose UI check: selector chips exclude WC, The Temple, completed BRD, and un-leveled chain,
        // and a stale selectedChainId pointing to an excluded chain ("15") cannot bypass filtering.
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = drugFreeyth.wowClass, useClassColor = false) {
                CampfireAttuneCard(
                    evaluation = verified,
                    onOpenBreakdown = {},
                    onSync = {},
                    busySyncing = false,
                    selectedChainId = "15",
                    onSelectChain = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertIsDisplayed()
            .assertTextContains("City of Dalaran")
        composeRule.onNodeWithTag("campfire_attune_progress_count")
            .assertIsDisplayed()
            .assertTextContains("17/18 done")
        composeRule.onNodeWithTag("campfire_attune_chain_chip_300").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_chain_switcher")
            .performScrollToNode(hasTestTag("campfire_attune_chain_chip_220"))
        composeRule.onNodeWithTag("campfire_attune_chain_chip_220").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_chain_switcher")
            .performScrollToNode(hasTestTag("campfire_attune_chain_chip_210"))
        composeRule.onNodeWithTag("campfire_attune_chain_chip_210").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_chain_chip_15").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_chain_chip_45").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_chain_chip_46").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_chain_chip_77").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_chain_chip_120").assertDoesNotExist()
    }

    @Test
    fun greyXpDiagnostics_lv57ExcludesAllLowLevelDungeonsEvenWithProgress_andLv20KeepsRfcAndWc() {
        val nowMs = 1_774_521_600_000L
        val surveySec = (nowMs - 120_000L) / 1000L
        val lv57Shaman = talanHero(level = 57).copy(id = "hero_diag_57", name = "Drug Freeyth")
        val lv20Priest = talanHero(level = 20).copy(
            id = "hero_diag_20",
            name = "Wita Pargur",
            wowClass = WowClass.PRIEST,
            spec = "Discipline"
        )

        fun twoStepDungeon(
            id: String,
            name: String,
            minLevel: Int,
            maxLevel: Int? = null,
            groupName: String? = "Dungeons"
        ) = AttuneChainDefinition(
            chainId = id,
            chainName = name,
            minLevel = minLevel,
            maxLevel = maxLevel,
            groupName = groupName,
            verifiedSource = "Attune-Forever-v16001-52.zip",
            steps = listOf(
                AttuneStepDefinition("$id-10", "$name Entry", "Enter $name", minLevel, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("$id-20", "$name Boss", "Defeat final boss in $name", minLevel, prerequisiteStepKeys = listOf("$id-10"), stepKind = AttuneStepKind.KILL),
                AttuneStepDefinition("$id-90", "Done", "Complete", minLevel, prerequisiteStepKeys = listOf("$id-20"), stepKind = AttuneStepKind.END)
            )
        )

        // Pre-endgame Classic & Forever dungeons (including omitted min/max levels and 1-step-left progress!)
        val rfc = twoStepDungeon("10", "Ragefire Chasm", minLevel = 13)
        val wc = twoStepDungeon("15", "Wailing Caverns", minLevel = 1) // Missing level metadata!
        val hallOfThanes = twoStepDungeon("18", "The Hall of Thanes", minLevel = 15, maxLevel = 24)
        val bfd = twoStepDungeon("20", "Blackfathom Deeps", minLevel = 20)
        val rfk = twoStepDungeon("24", "Razorfen Kraul", minLevel = 24)
        val gnomer = twoStepDungeon("26", "Gnomeregan", minLevel = 1) // Missing min/max metadata -> uses 24..33
        val sm = twoStepDungeon("32", "Scarlet Monastery", minLevel = 28)
        val uldaman = twoStepDungeon("38", "Uldaman", minLevel = 35)
        val customLowDungeon = twoStepDungeon("41", "Sunken Vault", minLevel = 22, maxLevel = 30, groupName = "Dungeons")
        // Completed endgame dungeon + active endgame dungeon/raids (Lv 48-60)
        val completedBrd = twoStepDungeon("120", "Blackrock Depths", minLevel = 48, maxLevel = 60)
        val onyxia = twoStepDungeon("210", "Onyxia's Lair", minLevel = 50, maxLevel = 60, groupName = "Raids")
        val moltenCore = twoStepDungeon("220", "Molten Core", minLevel = 55, maxLevel = 60, groupName = "Raids")
        val naxx = twoStepDungeon("290", "Naxxramas", minLevel = 60, maxLevel = 60, groupName = "Raids")

        val chains = listOf(
            rfc, wc, hallOfThanes, bfd, rfk, gnomer, sm, uldaman, customLowDungeon,
            completedBrd, onyxia, moltenCore, naxx
        )

        // Even with 1 of 2 steps done (1 step left!) in low-level dungeons, Lv 57 must NOT exempt them.
        val lv57Snapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Drug Freeyth",
                    name = "Drug Freeyth",
                    faction = WowFaction.HORDE,
                    wowClass = WowClass.SHAMAN,
                    level = 57,
                    ownerRaw = 1,
                    surveyEpochSec = surveySec,
                    doneSteps = setOf("10-10", "15-10", "18-10", "20-10", "24-10", "26-10", "32-10", "38-10", "41-10", "120-10", "120-20"),
                    nextSteps = setOf("10-20", "15-20", "18-20", "20-20", "24-20", "26-20", "32-20", "38-20", "41-20")
                )
            )
        )

        val lv57Diagnostics = AttuneCampfirePlanner.diagnoseAll(
            snapshot = lv57Snapshot,
            character = lv57Shaman,
            chains = chains,
            nowMs = nowMs
        )
        val lv57Included = lv57Diagnostics.filter { it.included }.map { it.chainName }.toSet()
        val lv57Excluded = lv57Diagnostics.filterNot { it.included }.associate { it.chainName to it.reason }

        assertEquals(setOf("Onyxia's Lair", "Molten Core"), lv57Included)
        listOf(
            "Ragefire Chasm",
            "Wailing Caverns",
            "The Hall of Thanes",
            "Blackfathom Deeps",
            "Razorfen Kraul",
            "Gnomeregan",
            "Scarlet Monastery",
            "Uldaman",
            "Sunken Vault"
        ).forEach { lowDungeon ->
            assertTrue(
                "Expected $lowDungeon to be excluded as Grey-XP for Lv 57, got: ${lv57Excluded[lowDungeon]}",
                lv57Excluded[lowDungeon]?.startsWith("Grey-XP") == true
            )
        }
        assertEquals("Completed", lv57Excluded["Blackrock Depths"])
        assertTrue(lv57Excluded["Naxxramas"]?.startsWith("Under-leveled") == true)

        // Lv 20 character: Ragefire Chasm (13..18), Wailing Caverns (15..24), The Hall of Thanes (15..24),
        // and Blackfathom Deeps (20..28) are kept; higher dungeons (Gnomeregan, Razorfen Kraul, SM, Uldaman, raids) are under-leveled.
        val lv20Diagnostics = AttuneCampfirePlanner.diagnoseAll(
            snapshot = null,
            character = lv20Priest,
            chains = chains,
            nowMs = nowMs
        )
        val lv20Included = lv20Diagnostics.filter { it.included }.map { it.chainName }.toSet()
        val lv20Excluded = lv20Diagnostics.filterNot { it.included }.associate { it.chainName to it.reason }

        assertTrue("Expected Ragefire Chasm included at Lv 20, got $lv20Included", "Ragefire Chasm" in lv20Included)
        assertTrue("Expected Wailing Caverns included at Lv 20, got $lv20Included", "Wailing Caverns" in lv20Included)
        assertTrue("Expected Blackfathom Deeps included at Lv 20, got $lv20Included", "Blackfathom Deeps" in lv20Included)
        assertTrue(lv20Excluded["Gnomeregan"]?.startsWith("Under-leveled") == true)
        assertTrue(lv20Excluded["Uldaman"]?.startsWith("Under-leveled") == true)
        assertTrue(lv20Excluded["Onyxia's Lair"]?.startsWith("Under-leveled") == true)

        // Lv 55 character: Molten Core (55..60) & Onyxia's Lair (50..60) are eligible while low-level dungeons stay excluded.
        val lv55Hero = talanHero(level = 55).copy(id = "hero_diag_55", name = "Mid Endgame")
        val lv55Included = AttuneCampfirePlanner.diagnoseAll(
            snapshot = null,
            character = lv55Hero,
            chains = chains,
            nowMs = nowMs
        ).filter { it.included }.map { it.chainName }.toSet()
        assertEquals(setOf("Blackrock Depths", "Onyxia's Lair", "Molten Core"), lv55Included)
    }

    @Test
    fun incidentalTempleOfAtalHakkarLocation_doesNotMisclassifyLbrsOrScepter_acrossLevels45And55To60SyncedAndUnsynced() {
        fun zipEntries(entries: Map<String, String>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                entries.forEach { (path, content) ->
                    zos.putNextEntry(ZipEntry(path))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            return out.toByteArray()
        }

        // Realistic Attune Forever 16001-52 addon structures (no synthetic fields):
        // 1. Lower Blackrock Spire explicitly declares LEVELS = "55-60" and includes an incidental
        //    quest step located in "The Temple of Atal'Hakkar".
        // 2. Scepter of the Shifting Sands (chain 100) has an explicit Reach level 60 step, a
        //    parallel Rep step (Brood of Nozdormu), and an incidental Green Scepter Shard step in
        //    "The Temple of Atal'Hakkar" (no LEVELS field on the chain entry).
        // 3. The Temple of Atal'Hakkar explicitly declares LEVELS = "45-50" and must honor that
        //    verified ceiling instead of clamping to the hardcoded 47 fallback.
        //    A separate no-LEVELS Temple chain verifies the 45..47 fallback remains active.
        val toc = """
            ## Interface: 16001
            ## Title: Attune
            ## Version: 16001-52
            ## SavedVariables: Attune_DB
            Locales\enUS.lua
            AttuneData.lua
        """.trimIndent()
        val enUs = """
            AttuneLang = {}
            AttuneLang["C_45"] = "The Temple of Atal'Hakkar"
            AttuneLang["C_60"] = "Lower Blackrock Spire"
            AttuneLang["C_100"] = "Scepter of the Shifting Sands"
        """.trimIndent()
        val dataLua = """
            Attune_Data = {
                attunes = {
                    {
                        ID = 45,
                        NAME = AttuneLang["C_45"],
                        GROUP = "Dungeons",
                        LEVELS = "45-50",
                        FACTION = "Both",
                        STEPS = {
                            { ID = "45-10", ACTION = "Quest", ID_WOWHEAD = 3446, NAME = "Into the Depths", LOCATION = "Swamp of Sorrows", FOLLOWS = 0 },
                            { ID = "45-20", ACTION = "Kill", ID_WOWHEAD = 5710, NAME = "Jammal'an the Prophet", LOCATION = "The Temple of Atal'Hakkar", FOLLOWS = "10" },
                            { ID = "45-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                        },
                    },
                    {
                        ID = 60,
                        NAME = AttuneLang["C_60"],
                        GROUP = "Dungeons",
                        LEVELS = "55-60",
                        FACTION = "Both",
                        STEPS = {
                            { ID = "60-10", ACTION = "Quest", ID_WOWHEAD = 4701, NAME = "Put Her Down", LOCATION = "Badlands", FOLLOWS = 0 },
                            { ID = "60-20", ACTION = "Quest", ID_WOWHEAD = 4788, NAME = "The Final Tablets", LOCATION = "The Temple of Atal'Hakkar", FOLLOWS = "10" },
                            { ID = "60-30", ACTION = "Kill", ID_WOWHEAD = 9568, NAME = "Overlord Wyrmthalak", LOCATION = "Lower Blackrock Spire", FOLLOWS = "20" },
                            { ID = "60-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "30" },
                        },
                    },
                    {
                        ID = 100,
                        NAME = AttuneLang["C_100"],
                        GROUP = "Raids",
                        FACTION = "Both",
                        STEPS = {
                            { ID = "100-10", ACTION = "Level", ID_WOWHEAD = 60, FOLLOWS = 0 },
                            { ID = "100-15", ACTION = "Rep", ID_WOWHEAD = 910, QTY = 4, FOLLOWS = 0 },
                            { ID = "100-20", ACTION = "Quest", ID_WOWHEAD = 8286, NAME = "What Tomorrow Brings", LOCATION = "Silithus", FOLLOWS = "10" },
                            { ID = "100-30", ACTION = "Quest", ID_WOWHEAD = 8733, NAME = "Eranikus, Tyrant of the Dream", LOCATION = "The Temple of Atal'Hakkar", FOLLOWS = "20" },
                            { ID = "100-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "15&30" },
                        },
                    },
                },
            }
        """.trimIndent()

        val importResult = AttuneZipImporter.importFromBytes(
            zipBytes = zipEntries(
                linkedMapOf(
                    "Attune/Attune.toc" to toc,
                    "Attune/Locales/enUS.lua" to enUs,
                    "Attune/AttuneData.lua" to dataLua
                )
            ),
            sourceFileName = "Attune-Forever-16001-52.zip"
        )
        assertTrue("Expected clean ZIP import, got $importResult", importResult is AttuneZipImportResult.Success)
        val pkg = (importResult as AttuneZipImportResult.Success).pkg
        assertEquals(3, pkg.chainCount)
        assertEquals(0, pkg.totalSkippedChainCount)

        val chainsById = pkg.allChains.associateBy { it.chainId }
        val templeChain = chainsById.getValue("45")
        val lbrsChain = chainsById.getValue("60")
        val scepterChain = chainsById.getValue("100")

        // Importer parses LEVELS = "55-60" on Lower Blackrock Spire and Reach level 60 on Scepter (100)
        assertEquals(55, lbrsChain.minLevel)
        assertEquals(60, lbrsChain.maxLevel)
        assertEquals(60, scepterChain.minLevel)
        assertEquals(60, scepterChain.maxLevel)

        // Planner level classification must NOT be poisoned by incidental Temple of Atal'Hakkar steps
        val lbrsInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            lbrsChain,
            lbrsChain.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(55, lbrsInfo.effectiveMinLevel)
        assertEquals(60, lbrsInfo.effectiveMaxLevel)
        assertFalse(lbrsInfo.isKnownClassicLevelingDungeon)
        assertFalse(lbrsInfo.isDungeonChain)

        val scepterInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            scepterChain,
            scepterChain.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(60, scepterInfo.effectiveMinLevel)
        assertEquals(60, scepterInfo.effectiveMaxLevel)
        assertFalse(scepterInfo.isKnownClassicLevelingDungeon)
        assertFalse(scepterInfo.isDungeonChain)

        // Explicit LEVELS = "45-50" on Temple of Atal'Hakkar takes priority over hardcoded 45..47 fallback
        val templeInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            templeChain,
            templeChain.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(45, templeInfo.effectiveMinLevel)
        assertEquals(50, templeInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.EXPLICIT_RECOMMENDED, templeInfo.maxLevelSource)
        assertFalse(templeInfo.isKnownClassicLevelingDungeon)
        assertFalse(templeInfo.isDungeonChain)

        // When LEVELS is absent (even with a late Lv 50 quest step), the 45..47 fallback bracket still applies
        val templeWithoutLevels = AttuneChainDefinition(
            chainId = "46",
            chainName = "The Temple of Atal'Hakkar",
            minLevel = 45,
            verifiedSource = "Test",
            steps = listOf(
                AttuneStepDefinition("46-10", "Into the Depths", "Into the Depths", 45, stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("46-20", "Jammal'an the Prophet", "Defeat Jammal'an", 50, prerequisiteStepKeys = listOf("46-10"), stepKind = AttuneStepKind.KILL),
                AttuneStepDefinition("46-90", "Done", "Chain complete", 50, prerequisiteStepKeys = listOf("46-20"), stepKind = AttuneStepKind.END)
            )
        )
        val templeFallbackInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            templeWithoutLevels,
            templeWithoutLevels.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(45, templeFallbackInfo.effectiveMinLevel)
        assertEquals(47, templeFallbackInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.FALLBACK_DUNGEON_BRACKET, templeFallbackInfo.maxLevelSource)
        assertTrue(templeFallbackInfo.isKnownClassicLevelingDungeon)
        assertTrue(templeFallbackInfo.isDungeonChain)

        // Fallback dungeon range must NEVER lower an explicit mandatory minimum level even if a
        // chain name itself matches a classic dungeon token alongside a mandatory Lv 60 requirement.
        val heroicTemple = AttuneChainDefinition(
            chainId = "945",
            chainName = "The Temple of Atal'Hakkar",
            minLevel = 60,
            verifiedSource = "Test",
            maxLevel = 60,
            steps = listOf(
                AttuneStepDefinition("945-10", "Reach level 60", "Reach level 60", 60, stepKind = AttuneStepKind.LEVEL),
                AttuneStepDefinition("945-20", "Clear Sanctuary", "Clear Sanctuary", 60, prerequisiteStepKeys = listOf("945-10"), stepKind = AttuneStepKind.QUEST),
                AttuneStepDefinition("945-90", "Done", "Chain complete", 60, prerequisiteStepKeys = listOf("945-20"), stepKind = AttuneStepKind.END)
            )
        )
        val heroicTempleInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            heroicTemple,
            heroicTemple.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(60, heroicTempleInfo.effectiveMinLevel)
        assertEquals(60, heroicTempleInfo.effectiveMaxLevel)
        assertFalse(heroicTempleInfo.isKnownClassicLevelingDungeon)

        val surveySec = 1_700_000_000L
        val nowMs = (surveySec + 1_800L) * 1000L

        fun hordeShamanAt(level: Int) = ForeverCharacter(
            id = "horde_shaman_$level",
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = level,
            averageItemLevel = level,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        fun syncedSnapshotAt(level: Int): AttuneSnapshot = AttuneSnapshot(
            addonVersion = "16001-52",
            syncedAtMs = nowMs,
            toons = listOf(
                AttuneToonRecord(
                    tableKey = "Drug Freeyth",
                    name = "Drug Freeyth",
                    wowClass = WowClass.SHAMAN,
                    faction = WowFaction.HORDE,
                    level = level,
                    surveyEpochSec = surveySec,
                    addonVersion = "16001-52",
                    attunedPercentages = mapOf("45" to 50, "60" to 33, "100" to 25),
                    doneSteps = setOf("45-10", "60-10", "100-15"),
                    nextSteps = setOf("45-20", "60-20", "100-20"),
                    skippedChains = emptySet()
                )
            )
        )

        val testLevels = listOf(45, 55, 56, 57, 58, 59, 60)
        for (synced in listOf(false, true)) {
            for (level in testLevels) {
                val hero = hordeShamanAt(level)
                val snapshot = if (synced) syncedSnapshotAt(level) else null
                val modeLabel = if (synced) "synced" else "unsynced"

                val lbrsEval = AttuneCampfirePlanner.evaluateAll(
                    snapshot = snapshot,
                    character = hero,
                    chains = listOf(lbrsChain),
                    nowMs = nowMs
                )
                val scepterEval = AttuneCampfirePlanner.evaluateAll(
                    snapshot = snapshot,
                    character = hero,
                    chains = listOf(scepterChain),
                    nowMs = nowMs
                )
                val templeEval = AttuneCampfirePlanner.evaluateAll(
                    snapshot = snapshot,
                    character = hero,
                    chains = listOf(templeChain),
                    nowMs = nowMs
                )
                val allEval = AttuneCampfirePlanner.evaluateAll(
                    snapshot = snapshot,
                    character = hero,
                    chains = pkg.allChains,
                    nowMs = nowMs
                )
                val eligibleIds = (allEval as? AttuneCampfireEvaluation.VerifiedStepAvailable)
                    ?.allEligibleChains
                    ?.map { it.chain.chainId }
                    ?.toSet()
                    .orEmpty()

                // Lower Blackrock Spire (LEVELS="55-60"): under-leveled at 45, eligible at 55..60
                if (level < 55) {
                    assertTrue(
                        "Expected LBRS UnderLeveled at Lv $level ($modeLabel), got $lbrsEval",
                        lbrsEval is AttuneCampfireEvaluation.UnderLeveled && lbrsEval.requiredLevel == 55
                    )
                    assertFalse("LBRS should not be eligible at Lv $level ($modeLabel)", "60" in eligibleIds)
                } else {
                    assertTrue(
                        "Expected LBRS VerifiedStepAvailable at Lv $level ($modeLabel), got $lbrsEval",
                        lbrsEval is AttuneCampfireEvaluation.VerifiedStepAvailable
                    )
                    assertTrue("Expected LBRS in eligible selector at Lv $level ($modeLabel), got $eligibleIds", "60" in eligibleIds)
                }

                // Scepter of the Shifting Sands (chain 100, Reach level 60): under-leveled at 45 & 55..59, eligible only at 60
                if (level < 60) {
                    assertTrue(
                        "Expected Scepter UnderLeveled(60) at Lv $level ($modeLabel), got $scepterEval",
                        scepterEval is AttuneCampfireEvaluation.UnderLeveled && scepterEval.requiredLevel == 60
                    )
                    assertFalse("Scepter must NOT appear at Lv $level ($modeLabel), got $eligibleIds", "100" in eligibleIds)
                } else {
                    assertTrue(
                        "Expected Scepter VerifiedStepAvailable at Lv 60 ($modeLabel), got $scepterEval",
                        scepterEval is AttuneCampfireEvaluation.VerifiedStepAvailable
                    )
                    assertTrue("Expected Scepter in eligible selector at Lv 60 ($modeLabel), got $eligibleIds", "100" in eligibleIds)
                }

                // Temple of Atal'Hakkar with explicit LEVELS="45-50": eligible at 45..60 (50 > grey cutoff 47)
                assertTrue(
                    "Expected Temple of Atal'Hakkar (explicit LEVELS=\"45-50\") eligible at Lv $level ($modeLabel), got $templeEval",
                    templeEval is AttuneCampfireEvaluation.VerifiedStepAvailable
                )
                assertTrue("Expected Temple in eligible selector at Lv $level ($modeLabel), got $eligibleIds", "45" in eligibleIds)

                // Temple of Atal'Hakkar WITHOUT explicit LEVELS: fallback 45..47 applies (grey-XP excluded at 57..60)
                val templeFallbackEval = AttuneCampfirePlanner.evaluateAll(
                    snapshot = snapshot,
                    character = hero,
                    chains = listOf(templeWithoutLevels),
                    nowMs = nowMs
                )
                if (level <= 56) {
                    assertTrue(
                        "Expected fallback Temple eligible at Lv $level ($modeLabel), got $templeFallbackEval",
                        templeFallbackEval is AttuneCampfireEvaluation.VerifiedStepAvailable
                    )
                } else {
                    assertTrue(
                        "Expected fallback Temple OutLeveled at Lv $level ($modeLabel), got $templeFallbackEval",
                        templeFallbackEval is AttuneCampfireEvaluation.OutLeveled
                    )
                }
            }
        }
    }

    @Test
    fun explicitForeverDungeonLevels_takePriorityOverFallbackBrackets_whilePreservingFallbackSafetyAndLegacyCompat() {
        fun zipEntries(entries: Map<String, String>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { zos ->
                entries.forEach { (path, content) ->
                    zos.putNextEntry(ZipEntry(path))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
            }
            return out.toByteArray()
        }

        val toc = """
            ## Interface: 16001
            ## Title: Attune
            ## Version: 16001-52
            ## SavedVariables: Attune_DB
            Locales\enUS.lua
            AttuneData.lua
        """.trimIndent()
        val enUs = "AttuneLang = {}"
        val dataLua = """
            Attune_Data = {
                attunes = {
                    { ID = 10, NAME = "The Deadmines", GROUP = "Dungeons", LEVELS = "17-26", FACTION = "Both", STEPS = {
                        { ID = "10-10", ACTION = "Quest", ID_WOWHEAD = 166, NAME = "The Defias Brotherhood", LOCATION = "The Deadmines", FOLLOWS = 0 },
                        { ID = "10-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 20, NAME = "Shadowfang Keep", GROUP = "Dungeons", LEVELS = "20-30", FACTION = "Both", STEPS = {
                        { ID = "20-10", ACTION = "Kill", ID_WOWHEAD = 4275, NAME = "Archmage Arugal", LOCATION = "Shadowfang Keep", FOLLOWS = 0 },
                        { ID = "20-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 30, NAME = "Blackfathom Deeps", GROUP = "Dungeons", LEVELS = "24-32", FACTION = "Both", STEPS = {
                        { ID = "30-10", ACTION = "Kill", ID_WOWHEAD = 4829, NAME = "Aku'mai", LOCATION = "Blackfathom Deeps", FOLLOWS = 0 },
                        { ID = "30-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 40, NAME = "Razorfen Kraul", GROUP = "Dungeons", LEVELS = "29-38", FACTION = "Both", STEPS = {
                        { ID = "40-10", ACTION = "Kill", ID_WOWHEAD = 4421, NAME = "Charlga Razorflank", LOCATION = "Razorfen Kraul", FOLLOWS = 0 },
                        { ID = "40-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 50, NAME = "Gnomeregan", GROUP = "Dungeons", LEVELS = "29-38", FACTION = "Both", STEPS = {
                        { ID = "50-10", ACTION = "Kill", ID_WOWHEAD = 7800, NAME = "Mekgineer Thermaplugg", LOCATION = "Gnomeregan", FOLLOWS = 0 },
                        { ID = "50-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 60, NAME = "Scarlet Monastery", GROUP = "Dungeons", LEVELS = "30-44", FACTION = "Both", STEPS = {
                        { ID = "60-10", ACTION = "Item", ID_WOWHEAD = 7146, NAME = "The Scarlet Key", LOCATION = "Scarlet Monastery", FOLLOWS = 0 },
                        { ID = "60-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 70, NAME = "Razorfen Downs", GROUP = "Dungeons", LEVELS = "37-46", FACTION = "Both", STEPS = {
                        { ID = "70-10", ACTION = "Kill", ID_WOWHEAD = 7358, NAME = "Amnennar the Coldbringer", LOCATION = "Razorfen Downs", FOLLOWS = 0 },
                        { ID = "70-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 80, NAME = "Uldaman", GROUP = "Dungeons", LEVELS = "41-51", FACTION = "Both", STEPS = {
                        { ID = "80-10", ACTION = "Kill", ID_WOWHEAD = 2748, NAME = "Archaedas", LOCATION = "Uldaman", FOLLOWS = 0 },
                        { ID = "80-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    { ID = 90, NAME = "Zul'Farrak", GROUP = "Dungeons", LEVELS = "44-54", FACTION = "Both", STEPS = {
                        { ID = "90-10", ACTION = "Kill", ID_WOWHEAD = 7267, NAME = "Chief Ukorz Sandscalp", LOCATION = "Zul'Farrak", FOLLOWS = 0 },
                        { ID = "90-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    -- Maraudon with LEVELS="46-55" AND an unusually high Lv 60 downstream quest step
                    { ID = 100, NAME = "Maraudon", GROUP = "Dungeons", LEVELS = "46-55", FACTION = "Both", STEPS = {
                        { ID = "100-10", ACTION = "Quest", ID_WOWHEAD = 7044, NAME = "Legends of Maraudon", LOCATION = "Maraudon", FOLLOWS = 0 },
                        { ID = "100-20", ACTION = "Quest", ID_WOWHEAD = 7046, NAME = "The Scepter of Celebras", LOCATION = "Maraudon", LEVEL = 60, FOLLOWS = "10" },
                        { ID = "100-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                    }},
                    -- Gnomeregan missing LEVELS completely -> uses fallback 24..33
                    { ID = 110, NAME = "Gnomeregan", GROUP = "Dungeons", FACTION = "Both", STEPS = {
                        { ID = "110-10", ACTION = "Kill", ID_WOWHEAD = 7800, NAME = "Mekgineer Thermaplugg", LOCATION = "Gnomeregan", FOLLOWS = 0 },
                        { ID = "110-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                    }},
                    -- Blackfathom Deeps with ONLY a single root mandatory level (LEVEL = 24, no range)
                    -- -> must NOT collapse max to 24; uses fallback 24..28
                    { ID = 120, NAME = "Blackfathom Deeps", GROUP = "Dungeons", LEVEL = 24, FACTION = "Both", STEPS = {
                        { ID = "120-10", ACTION = "Level", ID_WOWHEAD = 24, FOLLOWS = 0 },
                        { ID = "120-20", ACTION = "Kill", ID_WOWHEAD = 4829, NAME = "Aku'mai", LOCATION = "Blackfathom Deeps", FOLLOWS = "10" },
                        { ID = "120-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                    }},
                    -- The Temple with NO LEVELS and a late Lv 50 quest step -> fallback 45..47 protects XP bracket
                    { ID = 130, NAME = "The Temple of Atal'Hakkar", GROUP = "Dungeons", FACTION = "Both", STEPS = {
                        { ID = "130-10", ACTION = "Quest", ID_WOWHEAD = 3446, NAME = "Into the Depths", LOCATION = "Swamp of Sorrows", FOLLOWS = 0 },
                        { ID = "130-20", ACTION = "Quest", ID_WOWHEAD = 3447, NAME = "Secret of the Circle", LOCATION = "The Temple of Atal'Hakkar", LEVEL = 50, FOLLOWS = "10" },
                        { ID = "130-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                    }},
                    -- Endgame chain with incidental Maraudon/Temple step -> never reclassified
                    { ID = 140, NAME = "Blackwing Lair", GROUP = "Raids", LEVELS = "55-60", FACTION = "Both", STEPS = {
                        { ID = "140-10", ACTION = "Quest", ID_WOWHEAD = 7761, NAME = "Blackhand's Command", LOCATION = "Maraudon", FOLLOWS = 0 },
                        { ID = "140-20", ACTION = "Quest", ID_WOWHEAD = 7762, NAME = "Orb of Command", LOCATION = "The Temple of Atal'Hakkar", FOLLOWS = "10" },
                        { ID = "140-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                    }},
                },
            }
        """.trimIndent()

        val result = AttuneZipImporter.importFromBytes(
            zipBytes = zipEntries(
                linkedMapOf(
                    "Attune/Attune.toc" to toc,
                    "Attune/Locales/enUS.lua" to enUs,
                    "Attune/AttuneData.lua" to dataLua
                )
            ),
            sourceFileName = "Attune-Forever-16001-52.zip"
        )
        assertTrue("Expected clean import, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg
        val byId = pkg.allChains.associateBy { it.chainId }

        // All 10 audited dungeons honor their explicit Forever LEVELS ranges
        val expectedRanges = listOf(
            Triple("10", 17..26, true),   // The Deadmines
            Triple("20", 20..30, true),   // Shadowfang Keep
            Triple("30", 24..32, true),   // Blackfathom Deeps
            Triple("40", 29..38, true),   // Razorfen Kraul
            Triple("50", 29..38, true),   // Gnomeregan
            Triple("60", 30..44, true),   // Scarlet Monastery
            Triple("70", 37..46, true),   // Razorfen Downs
            Triple("80", 41..51, false),  // Uldaman
            Triple("90", 44..54, false),  // Zul'Farrak
            Triple("100", 46..55, false)  // Maraudon (late Lv 60 quest step must NOT inflate 55 -> 60!)
        )
        for ((id, range, expectPreEndgameDungeon) in expectedRanges) {
            val chain = byId.getValue(id)
            assertEquals("recommendedMinLevel for ${chain.chainName}", range.first, chain.recommendedMinLevel)
            assertEquals("recommendedMaxLevel for ${chain.chainName}", range.last, chain.recommendedMaxLevel)
            val info = AttuneCampfirePlanner.resolveChainLevelInfo(
                chain,
                chain.steps.filter { it.stepKind != AttuneStepKind.END }
            )
            assertEquals("effectiveMinLevel for ${chain.chainName}", range.first, info.effectiveMinLevel)
            assertEquals("effectiveMaxLevel for ${chain.chainName}", range.last, info.effectiveMaxLevel)
            assertEquals(
                "maxLevelSource for ${chain.chainName}",
                AttuneCampfirePlanner.ChainMaxLevelSource.EXPLICIT_RECOMMENDED,
                info.maxLevelSource
            )
            assertFalse("Fallback must not override explicit LEVELS for ${chain.chainName}", info.isKnownClassicLevelingDungeon)
            assertEquals("isDungeonChain for ${chain.chainName}", expectPreEndgameDungeon, info.isDungeonChain)
        }

        // Verify Gnomeregan with missing LEVELS still falls back to 24..33
        val gnomerMissing = byId.getValue("110")
        assertNull(gnomerMissing.recommendedMinLevel)
        assertNull(gnomerMissing.recommendedMaxLevel)
        val gnomerMissingInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            gnomerMissing,
            gnomerMissing.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(24, gnomerMissingInfo.effectiveMinLevel)
        assertEquals(33, gnomerMissingInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.FALLBACK_DUNGEON_BRACKET, gnomerMissingInfo.maxLevelSource)
        assertTrue(gnomerMissingInfo.isKnownClassicLevelingDungeon)
        assertTrue(gnomerMissingInfo.isDungeonChain)

        // Verify BFD with only a single mandatory level (LEVEL=24) uses fallback ceiling 28 (not 24)
        val bfdSingleLevel = byId.getValue("120")
        assertNull(bfdSingleLevel.recommendedMinLevel)
        assertNull(bfdSingleLevel.recommendedMaxLevel)
        val bfdSingleInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            bfdSingleLevel,
            bfdSingleLevel.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(24, bfdSingleInfo.effectiveMinLevel)
        assertEquals(28, bfdSingleInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.FALLBACK_DUNGEON_BRACKET, bfdSingleInfo.maxLevelSource)
        assertTrue(bfdSingleInfo.isDungeonChain)

        // Verify Temple with missing LEVELS and late Lv 50 quest step stays on fallback 45..47
        val templeLateStep = byId.getValue("130")
        assertNull(templeLateStep.recommendedMaxLevel)
        val templeLateInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            templeLateStep,
            templeLateStep.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(45, templeLateInfo.effectiveMinLevel)
        assertEquals(47, templeLateInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.FALLBACK_DUNGEON_BRACKET, templeLateInfo.maxLevelSource)
        assertTrue(templeLateInfo.isDungeonChain)

        // Verify incidental Maraudon/Temple step never reclassifies Blackwing Lair
        val bwl = byId.getValue("140")
        val bwlInfo = AttuneCampfirePlanner.resolveChainLevelInfo(
            bwl,
            bwl.steps.filter { it.stepKind != AttuneStepKind.END }
        )
        assertEquals(55, bwlInfo.effectiveMinLevel)
        assertEquals(60, bwlInfo.effectiveMaxLevel)
        assertEquals(AttuneCampfirePlanner.ChainMaxLevelSource.EXPLICIT_RECOMMENDED, bwlInfo.maxLevelSource)
        assertFalse(bwlInfo.isDungeonChain)

        // Verify grey-XP relevance uses the explicit Forever ranges:
        // Gnomeregan (29-38) stays eligible at Lv 45 (grey cutoff 35) and excluded at Lv 49 (cutoff 39);
        // Maraudon (46-55) stays eligible at Lv 57 (cutoff 47) while Razorfen Downs (37-46) is grey at Lv 57.
        val nowMs = 1_700_000_000_000L
        val lv45Diag = AttuneCampfirePlanner.diagnoseAll(null, talanHero(level = 45), listOf(byId.getValue("50")), nowMs).single()
        assertTrue("Expected Gnomeregan (29-38) eligible at Lv 45, got $lv45Diag", lv45Diag.included)
        val lv49Diag = AttuneCampfirePlanner.diagnoseAll(null, talanHero(level = 49), listOf(byId.getValue("50")), nowMs).single()
        assertFalse("Expected Gnomeregan (29-38) grey-XP at Lv 49, got $lv49Diag", lv49Diag.included)
        val lv57MaraDiag = AttuneCampfirePlanner.diagnoseAll(null, talanHero(level = 57), listOf(byId.getValue("100")), nowMs).single()
        assertTrue("Expected Maraudon (46-55) eligible at Lv 57, got $lv57MaraDiag", lv57MaraDiag.included)
        val lv57RfdDiag = AttuneCampfirePlanner.diagnoseAll(null, talanHero(level = 57), listOf(byId.getValue("70")), nowMs).single()
        assertFalse("Expected Razorfen Downs (37-46) grey-XP at Lv 57, got $lv57RfdDiag", lv57RfdDiag.included)

        // Verify persistence round-trip preserves recommendedMinLevel and recommendedMaxLevel
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_attune_levels_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkg)
        val reloaded = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(reloaded)
        val reloadedMara = reloaded!!.allChains.first { it.chainId == "100" }
        assertEquals(46, reloadedMara.recommendedMinLevel)
        assertEquals(55, reloadedMara.recommendedMaxLevel)

        // Verify backwards compatibility when loading an older persisted package lacking recommended* keys
        val legacyJson = JSONObject(encodeAttunePackageJson(pkg)).apply {
            optJSONObject("chain")?.apply {
                remove("recommendedMinLevel")
                remove("recommendedMaxLevel")
            }
            val chainsArr = getJSONArray("chains")
            for (i in 0 until chainsArr.length()) {
                chainsArr.getJSONObject(i).remove("recommendedMinLevel")
                chainsArr.getJSONObject(i).remove("recommendedMaxLevel")
            }
        }.toString()
        val legacyPkg = decodeAttunePackageJson(legacyJson)
        assertNotNull(legacyPkg)
        val legacyMara = legacyPkg!!.allChains.first { it.chainId == "100" }
        assertNull(legacyMara.recommendedMinLevel)
        assertNull(legacyMara.recommendedMaxLevel)
        assertEquals(46, legacyMara.minLevel)
        // Re-importing the exact same 16001-52 ZIP over a legacy package surfaces the new range metadata
        val diff = AttunePackageDiff.compute(legacyPkg, pkg)
        assertTrue("Expected re-import of same ZIP to detect newly separated recommended range metadata", diff.hasDefinitionChanges)
        assertTrue(diff.updatedChainCount >= 10)
    }

    @Test
    fun isSurveyStale_treatsFutureSkewBeyondFiveMinutesAsStale_andPreservesSevenDayWindow() {
        val baseEpochSec = 1_797_700_000L
        val baseNowMs = baseEpochSec * 1000L
        val record = AttuneToonRecord(
            tableKey = "Talan",
            name = "Talan",
            surveyEpochSec = baseEpochSec,
            addonVersion = "16001-52"
        )
        val snapshot = AttuneSnapshot(
            syncedAtMs = baseNowMs,
            addonVersion = "16001-52",
            toons = listOf(record)
        )

        // Missing or zero survey timestamp stays stale
        val missingSurvey = record.copy(surveyEpochSec = 0L)
        assertTrue(AttuneCampfirePlanner.isSurveyStale(missingSurvey, baseNowMs))
        assertEquals("Survey time unknown", AttuneCampfirePlanner.formatSurveyAge(missingSurvey, baseNowMs))

        // Exactly 5 minutes ahead of device clock is still tolerated (matches formatSurveyAge)
        val fiveMinutesAheadNowMs = baseNowMs - AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS
        assertFalse(AttuneCampfirePlanner.isSurveyStale(record, fiveMinutesAheadNowMs))
        assertTrue(
            "Expected normal survey age at exact 5m skew boundary",
            AttuneCampfirePlanner.formatSurveyAge(record, fiveMinutesAheadNowMs).startsWith("Surveyed ")
        )

        // More than 5 minutes ahead of device clock is treated as unreliable/stale
        val sixMinutesAheadNowMs = baseNowMs - (AttuneCampfirePlanner.MAX_FUTURE_SURVEY_SKEW_MS + 60_000L)
        assertTrue(AttuneCampfirePlanner.isSurveyStale(record, sixMinutesAheadNowMs))
        assertEquals(
            "Survey timestamp ahead of device clock",
            AttuneCampfirePlanner.formatSurveyAge(record, sixMinutesAheadNowMs)
        )
        val futureSkewEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshot,
            character = talanHero(),
            chainDefinition = null,
            nowMs = sixMinutesAheadNowMs
        ) as AttuneCampfireEvaluation.AwaitingVerifiedDefinitions
        assertTrue(futureSkewEval.isStale)
        assertEquals("Survey timestamp ahead of device clock", futureSkewEval.surveyAgeLabel)

        // 7-day freshness window stays intact as an injected clock advances past the boundary
        val exactSevenDaysNowMs = baseNowMs + AttuneCampfirePlanner.DEFAULT_STALE_SURVEY_THRESHOLD_MS
        assertFalse(AttuneCampfirePlanner.isSurveyStale(record, exactSevenDaysNowMs))
        val justPastSevenDaysNowMs = exactSevenDaysNowMs + 1_000L
        assertTrue(AttuneCampfirePlanner.isSurveyStale(record, justPastSevenDaysNowMs))
        assertEquals("Surveyed 7d ago", AttuneCampfirePlanner.formatSurveyAge(record, justPastSevenDaysNowMs))

        val staleEval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshot,
            character = talanHero(),
            chainDefinition = null,
            nowMs = justPastSevenDaysNowMs
        ) as AttuneCampfireEvaluation.AwaitingVerifiedDefinitions
        assertTrue(staleEval.isStale)
        assertEquals("Surveyed 7d ago", staleEval.surveyAgeLabel)
    }
}




