package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneCampfirePlanner
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttuneLuaParser
import com.example.data.AttunePackageDiff
import com.example.data.AttuneSkipReasonBucket
import com.example.data.AttuneSnapshot
import com.example.data.AttuneStepDiffKind
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepRefType
import com.example.data.AttuneStepState
import com.example.data.AttuneZipImportResult
import com.example.data.AttuneZipImporter
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesDocumentSnapshot
import com.example.data.SavedVariablesImportRouter
import com.example.data.SavedVariablesReadResult
import com.example.data.SharedPreferencesPersonalStore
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
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalCoroutinesApi::class)
class AttuneZipImportTest {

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

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun sampleShaman(
        level: Int = 57,
        realmName: String? = null,
        region: WowRegion = WowRegion.EU
    ) = ForeverCharacter(
        id = "char_sample_shaman",
        name = if (realmName.isNullOrBlank()) "SampleShaman" else "SampleShaman-$realmName",
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = level,
        averageItemLevel = 56,
        region = region,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun briefAttuneSavedVariablesLua(
        surveyEpochSec: Long = 1_700_000_000L,
        doneEntries: List<String> = listOf("120-10"),
        nextEntries: List<String> = listOf("120-20", "120-40"),
        attunedPct: Int = 12,
        skippedChains: List<String> = emptyList(),
        owner: Int = 1,
        realmField: String? = null,
        regionField: String? = null,
        tableKey: String = "SampleShaman"
    ): String {
        val doneLua = doneEntries.joinToString("\n") { """["$it"] = 1,""" }
        val nextLua = nextEntries.joinToString("\n") { """["$it"] = 1,""" }
        val skipLua = skippedChains.joinToString("\n") { """["$it"] = true,""" }
        val realmLine = realmField?.let { """["realm"] = "$it",""" }.orEmpty()
        val regionLine = regionField?.let { """["region"] = "$it",""" }.orEmpty()
        return """
            Attune_DB = {
                ["version"] = "16001-52",
                ["toons"] = {
                    ["$tableKey"] = {
                        ["name"] = "SampleShaman",
                        ["class"] = "SHAMAN",
                        ["faction"] = "Horde",
                        ["level"] = "57",
                        ["owner"] = $owner,
                        $realmLine
                        $regionLine
                        ["survey"] = $surveyEpochSec,
                        ["version"] = "16001-52",
                        ["attuned"] = { ["120"] = $attunedPct },
                        ["done"] = {
                            $doneLua
                        },
                        ["next"] = {
                            $nextLua
                        },
                        ["skip"] = {
                            $skipLua
                        },
                    },
                },
            }
        """.trimIndent()
    }

    private fun syntheticForeverAttuneZip(
        version: String = "16001-52",
        interfaceHeader: String = "16001",
        step12020ActionTextOverride: String? = null,
        extraStep12020Fields: String = "",
        step12020KindOverride: String = "Interact",
        includeEndStep: Boolean = true,
        cycle12020To12030: Boolean = false,
        listLocaleInToc: Boolean = true,
        includeLocaleFile: Boolean = true
    ): ByteArray {
        val localeTocLine = if (listLocaleInToc) "Locales\\enUS.lua\n            " else ""
        val toc = """
            ## Interface: $interfaceHeader
            ## Title: |cFF00FF00Attune|r
            ## Author: Cixi
            ## Version: $version
            ## SavedVariables: Attune_DB
            ${localeTocLine}AttuneData.lua
            AttuneQuestGivers.lua
        """.trimIndent()

        val enUs = """
            local Lang = {}
            Lang["C_120"] = "Blackrock Depths Key"
            Lang["N1_8888"] = "Franclorn Forgewright"
            Lang["N1_9056"] = "Fineous Darkvire"
            Lang["Q1_3801"] = "Dark Iron Legacy"
            Lang["Q1_3802"] = "Dark Iron Legacy"
            Lang["O1_3"] = "Shrine of Thaurissan"
        """.trimIndent()

        val actionTextLine = step12020ActionTextOverride?.let { """ACTION_TEXT = "$it",""" }.orEmpty()
        val prereq12020 = if (cycle12020To12030) """"120-30"""" else """"120-10""""
        val endStepBlock = if (includeEndStep) {
            """
                { ID = "120-70", ATTUNE = "120", ACTION = "End", PREREQ = "120-65" },
            """.trimIndent()
        } else {
            ""
        }

        val dataLua = """
            Attune_Data = {
                attunes = {
                    -- Disabled older definition should stay disabled:
                    -- { ID = "120", NAME = "Commented Out BRD", FACTION = "Horde" },
                    --[[
                    { ID = "120", NAME = "Block Commented BRD", FACTION = "Alliance" },
                    ]]
                    {
                        ID = "120",
                        NAME = Lang["C_120"] or "Blackrock Depths Key",
                        FACTION = "Both",
                        MIN_LEVEL = 48,
                    },
                },
                steps = {
                    { ID = "120-10", ATTUNE = "120", ACTION = "Level", LEVEL = 48 },
                    -- { ID = "120-15", ATTUNE = "120", ACTION = "Kill", NPC = 99999, PREREQ = "120-10" },
                    --[[
                    { ID = "120-18", ATTUNE = "120", ACTION = "Quest", QUEST = 99998, PREREQ = "120-10" },
                    ]]
                    {
                        ID = "120-20",
                        ATTUNE = "120",
                        ACTION = "$step12020KindOverride",
                        NPC = 8888,
                        ZONE = "Blackrock Mountain",
                        PREREQ = $prereq12020,
                        $actionTextLine
                        $extraStep12020Fields
                    },
                    { ID = "120-30", ATTUNE = "120", ACTION = "Quest", QUEST = 3801, ZONE = "Blackrock Mountain", PREREQ = "120-20" },
                    { ID = "120-40", ATTUNE = "120", ACTION = "Pick Up", QUEST = 3802, ZONE = "Blackrock Mountain", PREREQ = "120-30" },
                    { ID = "120-50", ATTUNE = "120", ACTION = "Kill", NPC = 9056, ZONE = "Blackrock Depths", PREREQ = "120-40" },
                    { ID = "120-60", ATTUNE = "120", ACTION = "Click", CLICK = 3, ZONE = "Blackrock Depths", PREREQ = "120-50" },
                    { ID = "120-65", ATTUNE = "120", ACTION = "Turn In", QUEST = 3802, PREREQ = "120-60" },
                    $endStepBlock
                },
            }
        """.trimIndent()

        val questGivers = """
            Attune_QuestGivers = {
                [3801] = { NAME = "Franclorn Forgewright", ZONE = "Blackrock Mountain" },
                [3802] = { NAME = "Franclorn Forgewright", ZONE = "Blackrock Mountain" },
            }
        """.trimIndent()

        val entries = linkedMapOf(
            "Attune/Attune.toc" to toc,
            "Attune/AttuneData.lua" to dataLua,
            "Attune/AttuneQuestGivers.lua" to questGivers,
            "__MACOSX/Attune/._Attune.toc" to "junk"
        )
        if (includeLocaleFile) {
            entries["Attune/Locales/enUS.lua"] = enUs
        }
        return buildZipBytes(entries)
    }

    @Test
    fun tocOmittingLocalesEnUs_succeedsWithNonFatalWarning_andStillRejectsInvalidArchives() {
        // 1. Official-style ZIP where Attune.toc omits Locales/enUS.lua (e.g., loaded via XML)
        val xmlStyleResult = AttuneZipImporter.importFromBytes(
            zipBytes = syntheticForeverAttuneZip(
                version = "16001-52",
                listLocaleInToc = false,
                includeLocaleFile = true
            ),
            sourceFileName = "Attune-Forever-v16001-52.zip"
        )
        assertTrue(
            "Expected import to succeed when Attune.toc omits Locales/enUS.lua, got $xmlStyleResult",
            xmlStyleResult is AttuneZipImportResult.Success
        )
        val xmlStylePkg = (xmlStyleResult as AttuneZipImportResult.Success).pkg
        assertEquals("16001-52", xmlStylePkg.addonVersion)
        assertEquals("Blackrock Depths Key", xmlStylePkg.chain.chainName)
        assertEquals(8, xmlStylePkg.chain.steps.size)
        assertEquals(
            "Talk to Franclorn Forgewright",
            xmlStylePkg.chain.steps.first { it.stepKey == "120-20" }.actionSummary
        )
        assertTrue(
            "Expected non-fatal warning noting omitted Locales/enUS.lua entry in Attune.toc",
            xmlStylePkg.warnings.any { it.contains("Locales/enUS.lua") && it.contains("Attune.toc") }
        )

        // 2. Warnings persist across SharedPreferencesPersonalStore reload
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_attune_warnings_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(xmlStylePkg)
        val restored = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(restored)
        assertEquals(xmlStylePkg.warnings, restored!!.warnings)

        // 3. ZIP omitting Locales/enUS.lua both from .toc and archive still imports with fallback warnings
        val inlineOnlyResult = AttuneZipImporter.importFromBytes(
            zipBytes = syntheticForeverAttuneZip(
                version = "16001-52",
                listLocaleInToc = false,
                includeLocaleFile = false
            ),
            sourceFileName = "Attune-inline-only.zip"
        )
        assertTrue(
            "Expected self-contained ZIP without Locales/enUS.lua to succeed with warnings, got $inlineOnlyResult",
            inlineOnlyResult is AttuneZipImportResult.Success
        )
        val inlinePkg = (inlineOnlyResult as AttuneZipImportResult.Success).pkg
        assertEquals("Blackrock Depths Key", inlinePkg.chain.chainName)
        assertTrue(inlinePkg.warnings.size >= 2)
        assertTrue(inlinePkg.warnings.any { it.contains("not found in the ZIP") })

        // 4. Genuinely invalid archives remain rejected
        val missingToc = buildZipBytes(mapOf("Attune/AttuneData.lua" to "Attune_Data = {}"))
        assertTrue(AttuneZipImporter.importFromBytes(missingToc) is AttuneZipImportResult.Error)

        val missingData = buildZipBytes(
            mapOf(
                "Attune/Attune.toc" to """
                    ## Interface: 16001
                    ## Title: Attune
                    ## Version: 16001-52
                    ## SavedVariables: Attune_DB
                    AttuneData.lua
                """.trimIndent()
            )
        )
        assertTrue(AttuneZipImporter.importFromBytes(missingData) is AttuneZipImportResult.Error)

        assertTrue(AttuneZipImporter.importFromBytes("corrupt".toByteArray()) is AttuneZipImportResult.Error)

        val noUsableDefinitions = buildZipBytes(
            mapOf(
                "Attune/Attune.toc" to """
                    ## Interface: 16001
                    ## Title: Attune
                    ## Version: 16001-52
                    ## SavedVariables: Attune_DB
                    AttuneData.lua
                """.trimIndent(),
                "Attune/AttuneData.lua" to "Attune_Data = { attunes = {}, steps = {} }"
            )
        )
        assertTrue(AttuneZipImporter.importFromBytes(noUsableDefinitions) is AttuneZipImportResult.Error)
    }

    @Test
    fun bracketedKeysAndIndexedLookups_inAttuneData_parseCleanly_andRejectMalformedLuaPreservingWorkingSnapshot() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val toc = """
                ## Interface: 16001
                ## Title: Attune
                ## Version: 16001-53
                ## SavedVariables: Attune_DB
                Locales\enUS.lua
                AttuneData.lua
            """.trimIndent()

            val enUs = """
                local Lang = {}
                Lang["C_120"] = "Blackrock Depths Key"
                Lang["KEY_FACTION"] = "FACTION"
                Lang["BRD_NOTE"] = "Key chain"
                Lang["N1_8888"] = "Franclorn Forgewright"
                Lang["N1_9056"] = "Fineous Darkvire"
                Lang["Q1_3801"] = "Dark Iron Legacy"
                Lang["Q1_3802"] = "Dark Iron Legacy"
                Lang["O1_3"] = "Shrine of Thaurissan"
            """.trimIndent()

            val bracketedDataLua = """
                local NOTE_KEY = "BRD_NOTE"
                Attune_Data = {}
                Attune_Data["attunes"] = {
                    [120] = {
                        ["ID"] = "120",
                        ["NAME"] = ns.L["C_120"] or "Blackrock Depths Key",
                        [Lang["KEY_FACTION"]] = 'Both',
                        ['MIN_LEVEL'] = 48;
                        ["GROUP"] = Attune_GROUPS[1],
                        ["ZONE_REF"] = Z[1453],
                        ["NOTE"] = L[NOTE_KEY],
                        ["NESTED_LOCALE"] = Lang.C_120,
                        ["CHAINED"] = Lang["C_120"][1],
                        ["META" .. "_KEY"] = {
                            [-1] = { ["TAG"] = "classic", };
                        },
                    },
                }
                Attune_Data['steps'] = {
                    [1] = { ["ID"] = "120-10", ["ATTUNE"] = "120", ['ACTION'] = 'Level', ["LEVEL"] = 48, },
                    [2] = { ["ID"] = "120-20", ["ATTUNE"] = "120", ["ACTION"] = "Interact", ["NPC"] = 8888, ["ZONE"] = "Blackrock Mountain", ["PREREQ"] = "120-10", },
                    [3] = { ["ID"] = "120-30", ["ATTUNE"] = "120", ["ACTION"] = "Quest", ["QUEST"] = 3801, ["ZONE"] = "Blackrock Mountain", ["PREREQ"] = "120-20", },
                    [4] = { ["ID"] = "120-40", ["ATTUNE"] = "120", ["ACTION"] = "Pick Up", ["QUEST"] = 3802, ["ZONE"] = "Blackrock Mountain", ["PREREQ"] = "120-30", },
                    [5] = { ["ID"] = "120-50", ["ATTUNE"] = "120", ["ACTION"] = "Kill", ["NPC"] = 9056, ["ZONE"] = "Blackrock Depths", ["PREREQ"] = "120-40", },
                    [6] = { ["ID"] = "120-60", ["ATTUNE"] = "120", ["ACTION"] = "Click", ["CLICK"] = 3, ["ZONE"] = "Blackrock Depths", ["PREREQ"] = "120-50", },
                    [7] = { ["ID"] = "120-65", ["ATTUNE"] = "120", ["ACTION"] = "Turn In", ["QUEST"] = 3802, ["PREREQ"] = "120-60", },
                    ["120-70"] = { ["ID"] = "120-70", ["ATTUNE"] = "120", ["ACTION"] = "End", ["PREREQ"] = "120-65"; },
                }
            """.trimIndent()

            fun zipWithData(dataLua: String): ByteArray = buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to toc,
                    "Attune/Locales/enUS.lua" to enUs,
                    "Attune/AttuneData.lua" to dataLua
                )
            )

            // 1. Valid bracketed numeric/string keys + indexed lookup values + nested tables + trailing ,/;
            val validResult = AttuneZipImporter.importFromBytes(
                zipBytes = zipWithData(bracketedDataLua),
                sourceFileName = "Attune-bracketed-16001-53.zip"
            )
            assertTrue(
                "Expected bracketed keys and indexed lookups to parse cleanly, got $validResult",
                validResult is AttuneZipImportResult.Success
            )
            val pkg = (validResult as AttuneZipImportResult.Success).pkg
            assertEquals("16001-53", pkg.addonVersion)
            assertEquals("120", pkg.chain.chainId)
            assertEquals("Blackrock Depths Key", pkg.chain.chainName)
            assertNull(pkg.chain.factionGate)
            assertEquals(8, pkg.chain.steps.size)
            assertEquals(7, pkg.actionableStepCount)

            // 2. Establish working package + linked progress snapshot in ViewModel
            val hero = sampleShaman(level = 57)
            val store = InMemoryPersonalStore()
            val surveySec = 1_700_000_000L
            val nowMs = (surveySec + 3_600L) * 1000L
            val uriAttune = "content://drive/doc/attune_bracketed_test"
            val savedVarsLua = briefAttuneSavedVariablesLua(surveyEpochSec = surveySec)
            val reader = FakeDocumentReader(
                displayNamesByUri = mapOf(uriAttune to "Attune.lua"),
                resultsByUri = mutableMapOf(
                    uriAttune to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Attune.lua", 2048L, savedVarsLua, sha256Hex(savedVarsLua))
                    )
                )
            )
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                savedVariablesReader = reader
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            assertTrue(vm.linkAndSyncLuaUrisSuspend(listOf(uriAttune)).isSuccess)
            advanceUntilIdle()
            val workingSnapshot = store.state.value.attuneSnapshot
            assertNotNull(workingSnapshot)

            vm.previewAttuneZipImport(syntheticForeverAttuneZip(version = "16001-52"), "Attune-16001-52.zip")
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()
            val workingPkg = vm.uiState.value.attunePackage
            assertNotNull(workingPkg)
            assertEquals("16001-52", workingPkg!!.addonVersion)

            // 3. Strictly reject genuinely malformed Lua while preserving working package & snapshot
            val malformedCases = listOf(
                "unclosed brace" to """Attune_Data.attunes = { [120] = { ["NAME"] = "BRD", }""",
                "missing equals" to """Attune_Data.attunes = { [120] { ["NAME"] = "BRD" } }""",
                "missing closing bracket" to """Attune_Data.attunes = { [120 = { ["NAME"] = "BRD" } }""",
                "truncated quoted string" to """Attune_Data.attunes = { [120] = { ["NAME"] = "unterminated""",
                "unclosed long string" to """Attune_Data.attunes = { [120] = { ["NAME"] = [[unterminated""",
                "missing comma between entries" to """Attune_Data.attunes = { ["a"] = 1 ["b"] = 2 }""",
                "call expression after index" to """Attune_Data.attunes = { [120] = { ["NAME"] = Foo["bar"]() } }"""
            )
            for ((label, badLua) in malformedCases) {
                vm.previewAttuneZipImport(zipWithData(badLua), "bad-$label.zip")
                advanceUntilIdle()
                assertNull("Malformed case '$label' must not produce preview", vm.uiState.value.pendingAttuneImport)
                assertNotNull("Malformed case '$label' must surface error", vm.uiState.value.attuneImportError)
                assertEquals("Working package must stay intact for '$label'", workingPkg, vm.uiState.value.attunePackage)
                assertEquals("Linked snapshot must stay intact for '$label'", workingSnapshot, store.state.value.attuneSnapshot)
                assertEquals(surveySec, store.state.value.attuneSnapshot?.toons?.single()?.surveyEpochSec)
            }

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun forever1600152ArchiveFormat_readsIdWowheadFollowsAndAttuneLang_andPreservesLastGoodDefinitionsOnFailure() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val toc = """
                ## Interface: 16001
                ## Title: Attune
                ## Author: Cixi
                ## Version: 16001-52
                ## SavedVariables: Attune_DB
                Locales\enUS.lua
                AttuneData.lua
            """.trimIndent()

            val enUs = """
                AttuneLang = {}
                AttuneLang["C_120"] = "Blackrock Depths Key"
                AttuneLang["Blackrock Mountain"] = true
                AttuneLang["Blackrock Depths"] = true
                AttuneLang["N1_8888"] = "Franclorn Forgewright"
                AttuneLang["N1_9056"] = "Fineous Darkvire"
                AttuneLang["Q1_3801"] = "Dark Iron Legacy"
                AttuneLang["Q1_3802"] = "Dark Iron Legacy"
                AttuneLang["O1_3"] = "Shrine of Thaurissan"
            """.trimIndent()

            fun buildArchive(
                stepsLua: String,
                version: String = "16001-52"
            ): ByteArray = buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to toc.replace("16001-52", version),
                    "Attune/Locales/enUS.lua" to enUs,
                    "Attune/AttuneData.lua" to """
                        Attune_Data = {}
                        Attune_Data.attunes = {
                            {
                                ID = 120,
                                NAME = AttuneLang["C_120"],
                                FACTION = "Both",
                            },
                        }
                        Attune_Data.steps = {
                            $stepsLua
                        }
                    """.trimIndent()
                )
            )

            val realStyleSteps = """
                [101] = { ID_ATTUNE = 120, ID_STEP = 10, ACTION = "Level", ID_WOWHEAD = 48, FOLLOWS = 0 },
                [102] = { ID_ATTUNE = 120, ID_STEP = 20, ACTION = "Interact", ID_WOWHEAD = 8888, FOLLOWS = 10, LOCATION = AttuneLang["Blackrock Mountain"] },
                [103] = { ID_ATTUNE = 120, ID_STEP = 30, ACTION = "Quest", ID_WOWHEAD = 3801, FOLLOWS = "20", LOCATION = AttuneLang["Blackrock Mountain"] },
                [104] = { ID_ATTUNE = 120, ID_STEP = 40, ACTION = "Pick Up", ID_WOWHEAD = 3802, FOLLOWS = 30, LOCATION = AttuneLang["Blackrock Mountain"] },
                [105] = { ID_ATTUNE = 120, ID_STEP = 50, ACTION = "Kill", ID_WOWHEAD = 9056, FOLLOWS = 40, LOCATION = AttuneLang["Blackrock Depths"] },
                [106] = { ID_ATTUNE = 120, ID_STEP = 60, ACTION = "Click", ID_WOWHEAD = 3, FOLLOWS = "50", LOCATION = AttuneLang["Blackrock Depths"], NAME = AttuneLang["O1_3"] },
                [107] = { ID_ATTUNE = 120, ID_STEP = 65, ACTION = "Turn In", ID_WOWHEAD = 3802, FOLLOWS = 60 },
                [108] = { ID_ATTUNE = 120, ID_STEP = 70, ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = 65 },
            """.trimIndent()

            val result = AttuneZipImporter.importFromBytes(
                zipBytes = buildArchive(realStyleSteps),
                sourceFileName = "Attune-Forever-v16001-52.zip"
            )
            assertTrue("Expected Forever 16001-52 archive to parse cleanly, got $result", result is AttuneZipImportResult.Success)
            val pkg = (result as AttuneZipImportResult.Success).pkg
            assertEquals("16001-52", pkg.addonVersion)
            assertEquals("Blackrock Depths Key", pkg.chain.chainName)
            assertEquals(48, pkg.chain.minLevel)
            assertNull(pkg.chain.factionGate)
            assertEquals(8, pkg.chain.steps.size)
            assertEquals(7, pkg.actionableStepCount)

            val byKey = pkg.chain.steps.associateBy { it.stepKey }
            assertEquals(
                listOf("120-10", "120-20", "120-30", "120-40", "120-50", "120-60", "120-65", "120-70"),
                pkg.chain.steps.map { it.stepKey }
            )

            // 120-10: Level 48, FOLLOWS = 0 -> no prerequisite
            val s10 = byKey.getValue("120-10")
            assertEquals(AttuneStepKind.LEVEL, s10.stepKind)
            assertEquals(AttuneStepRefType.LEVEL, s10.refType)
            assertEquals(48, s10.refId)
            assertEquals(48, s10.minLevel)
            assertTrue(s10.prerequisiteStepKeys.isEmpty())
            assertEquals("Reach level 48", s10.actionSummary)

            // 120-20: Interact NPC 8888, FOLLOWS = 10 -> depends on 120-10
            val s20 = byKey.getValue("120-20")
            assertEquals(AttuneStepKind.INTERACT, s20.stepKind)
            assertEquals(AttuneStepRefType.NPC, s20.refType)
            assertEquals(8888, s20.refId)
            assertEquals(listOf("120-10"), s20.prerequisiteStepKeys)
            assertEquals(48, s20.minLevel)
            assertEquals("Blackrock Mountain", s20.zoneName)
            assertEquals("Talk to Franclorn Forgewright", s20.actionSummary)

            // 120-30 / 120-40 / 120-65: distinct quest IDs 3801 and 3802
            val s30 = byKey.getValue("120-30")
            assertEquals(AttuneStepKind.QUEST, s30.stepKind)
            assertEquals(3801, s30.questId)
            assertEquals(listOf("120-20"), s30.prerequisiteStepKeys)
            assertEquals("Complete Dark Iron Legacy", s30.actionSummary)

            val s40 = byKey.getValue("120-40")
            assertEquals(AttuneStepKind.PICK_UP, s40.stepKind)
            assertEquals(3802, s40.questId)
            assertEquals(listOf("120-30"), s40.prerequisiteStepKeys)
            assertEquals("Pick up Dark Iron Legacy", s40.actionSummary)

            // 120-50: Kill NPC 9056
            val s50 = byKey.getValue("120-50")
            assertEquals(AttuneStepKind.KILL, s50.stepKind)
            assertEquals(AttuneStepRefType.NPC, s50.refType)
            assertEquals(9056, s50.refId)
            assertEquals(listOf("120-40"), s50.prerequisiteStepKeys)
            assertEquals("Defeat Fineous Darkvire", s50.actionSummary)

            // 120-60: Click reference 3 with resolved AttuneLang label "Shrine of Thaurissan"
            val s60 = byKey.getValue("120-60")
            assertEquals(AttuneStepKind.CLICK, s60.stepKind)
            assertEquals(AttuneStepRefType.REFERENCE, s60.refType)
            assertEquals(3, s60.refId)
            assertEquals(listOf("120-50"), s60.prerequisiteStepKeys)
            assertEquals("Blackrock Depths", s60.zoneName)
            assertEquals("Shrine of Thaurissan", s60.questTitle)
            assertEquals("Interact with the Shrine of Thaurissan", s60.actionSummary)

            // 120-65 & 120-70
            val s65 = byKey.getValue("120-65")
            assertEquals(AttuneStepKind.TURN_IN, s65.stepKind)
            assertEquals(3802, s65.questId)
            assertEquals(listOf("120-60"), s65.prerequisiteStepKeys)
            assertEquals("Turn in Dark Iron Legacy", s65.actionSummary)

            val s70 = byKey.getValue("120-70")
            assertEquals(AttuneStepKind.END, s70.stepKind)
            assertEquals(AttuneStepRefType.TERMINAL, s70.refType)
            assertNull(s70.refId)
            assertEquals(listOf("120-65"), s70.prerequisiteStepKeys)
            assertEquals("Chain complete", s70.actionSummary)

            // Ensure no unresolved AttuneLang[...] leaked into any visible label
            pkg.chain.steps.forEach { step ->
                assertFalse("Unresolved AttuneLang in title of ${step.stepKey}: ${step.questTitle}", step.questTitle.contains("AttuneLang"))
                assertFalse("Unresolved AttuneLang in summary of ${step.stepKey}: ${step.actionSummary}", step.actionSummary.contains("AttuneLang"))
                assertFalse("Unresolved AttuneLang in zone of ${step.stepKey}: ${step.zoneName}", step.zoneName.orEmpty().contains("AttuneLang"))
            }

            // FOLLOWS with `&` requires all listed chain-local steps (and ignores `0`)
            val multiPrereqSteps = realStyleSteps
                .replace("""FOLLOWS = "20"""", """FOLLOWS = "10&20"""")
                .replace("""FOLLOWS = 10""", """FOLLOWS = "0&10"""")
            val multiResult = AttuneZipImporter.importFromBytes(buildArchive(multiPrereqSteps, version = "16001-53"))
            assertTrue("Expected FOLLOWS='10&20' to parse cleanly, got $multiResult", multiResult is AttuneZipImportResult.Success)
            val multiByKey = (multiResult as AttuneZipImportResult.Success).pkg.chain.steps.associateBy { it.stepKey }
            assertEquals(listOf("120-10"), multiByKey.getValue("120-20").prerequisiteStepKeys)
            assertEquals(listOf("120-10", "120-20"), multiByKey.getValue("120-30").prerequisiteStepKeys)

            // Failed subsequent imports preserve the last good 16001-52 definitions
            val hero = sampleShaman(level = 57)
            val store = InMemoryPersonalStore()
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { 1_700_003_600_000L },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            vm.previewAttuneZipImport(buildArchive(realStyleSteps, version = "16001-52"), "Attune-Forever-v16001-52.zip")
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()
            val goodPkg = vm.uiState.value.attunePackage
            assertNotNull(goodPkg)
            assertEquals("16001-52", goodPkg!!.addonVersion)

            val badCases = listOf(
                "unsupported mixed AND/OR FOLLOWS" to realStyleSteps.replace("""FOLLOWS = "20"""", """FOLLOWS = "10&20|30""""),
                "missing ID_WOWHEAD on Quest" to realStyleSteps.replace("""ID_WOWHEAD = 3801,""", ""),
                "invalid negative FOLLOWS" to realStyleSteps.replace("""FOLLOWS = 10,""", """FOLLOWS = -1,""")
            )
            for ((label, badSteps) in badCases) {
                vm.previewAttuneZipImport(buildArchive(badSteps, version = "16001-54"), "bad-$label.zip")
                advanceUntilIdle()
                assertNull("'$label' must not produce preview", vm.uiState.value.pendingAttuneImport)
                assertNotNull("'$label' must report error", vm.uiState.value.attuneImportError)
                assertEquals("Last good definitions must stay intact for '$label'", goodPkg, vm.uiState.value.attunePackage)
            }

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun validForever16001Zip_parsesBrdChain120_preservesQuestIds3801And3802_ignoresComments_andEvaluatesBriefFixture() {
        val result = AttuneZipImporter.importFromBytes(
            zipBytes = syntheticForeverAttuneZip(),
            sourceFileName = "Attune-Forever-v16001-52.zip",
            importedAtMs = 1_700_003_600_000L
        )
        assertTrue("Expected successful Forever 16001 import, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg

        assertEquals("16001-52", pkg.addonVersion)
        assertEquals(listOf("16001"), pkg.interfaceVersions)
        assertEquals("120", pkg.chain.chainId)
        assertEquals("Blackrock Depths Key", pkg.chain.chainName)
        assertEquals(48, pkg.chain.minLevel)
        assertNull("BRD Key chain is open to both factions", pkg.chain.factionGate)
        assertEquals(8, pkg.chain.steps.size)
        assertEquals(7, pkg.actionableStepCount)

        // Commented-out steps 120-15 and 120-18 must stay disabled
        val keys = pkg.chain.steps.map { it.stepKey }
        assertEquals(
            listOf("120-10", "120-20", "120-30", "120-40", "120-50", "120-60", "120-65", "120-70"),
            keys
        )

        val stepByKey = pkg.chain.steps.associateBy { it.stepKey }
        assertEquals(AttuneStepKind.LEVEL, stepByKey.getValue("120-10").stepKind)
        assertEquals("Reach level 48", stepByKey.getValue("120-10").actionSummary)
        assertEquals(emptyList<String>(), stepByKey.getValue("120-10").prerequisiteStepKeys)

        assertEquals(AttuneStepKind.INTERACT, stepByKey.getValue("120-20").stepKind)
        assertEquals(AttuneStepRefType.NPC, stepByKey.getValue("120-20").refType)
        assertEquals(8888, stepByKey.getValue("120-20").refId)
        assertEquals("Talk to Franclorn Forgewright", stepByKey.getValue("120-20").actionSummary)
        assertEquals(listOf("120-10"), stepByKey.getValue("120-20").prerequisiteStepKeys)

        // Distinct quest IDs 3801 and 3802 preserved despite identical English title "Dark Iron Legacy"
        assertEquals(AttuneStepKind.QUEST, stepByKey.getValue("120-30").stepKind)
        assertEquals(3801, stepByKey.getValue("120-30").questId)
        assertEquals("Complete Dark Iron Legacy", stepByKey.getValue("120-30").actionSummary)

        assertEquals(AttuneStepKind.PICK_UP, stepByKey.getValue("120-40").stepKind)
        assertEquals(3802, stepByKey.getValue("120-40").questId)
        assertEquals("Pick up Dark Iron Legacy", stepByKey.getValue("120-40").actionSummary)

        assertEquals(AttuneStepKind.KILL, stepByKey.getValue("120-50").stepKind)
        assertEquals(9056, stepByKey.getValue("120-50").refId)
        assertEquals("Defeat Fineous Darkvire", stepByKey.getValue("120-50").actionSummary)

        assertEquals(AttuneStepKind.CLICK, stepByKey.getValue("120-60").stepKind)
        assertEquals(AttuneStepRefType.REFERENCE, stepByKey.getValue("120-60").refType)
        assertEquals(3, stepByKey.getValue("120-60").refId)
        assertEquals("Interact with the Shrine of Thaurissan", stepByKey.getValue("120-60").actionSummary)

        assertEquals(AttuneStepKind.TURN_IN, stepByKey.getValue("120-65").stepKind)
        assertEquals(3802, stepByKey.getValue("120-65").questId)
        assertEquals("Turn in Dark Iron Legacy", stepByKey.getValue("120-65").actionSummary)

        assertEquals(AttuneStepKind.END, stepByKey.getValue("120-70").stepKind)
        assertEquals("Chain complete", stepByKey.getValue("120-70").actionSummary)

        // Evaluate against brief's exact synthetic fixture + unfamiliar keys
        val surveySec = 1_700_000_000L
        val nowMs = (surveySec + 3_600L) * 1000L // 1h after survey
        val parsedSv = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                doneEntries = listOf("120-10", "400-10"),
                nextEntries = listOf("120-20", "120-40", "120-999"),
                attunedPct = 12
            )
        )
        val snapshot = parsedSv.toSnapshot(syncedAtMs = nowMs)
        val eval = AttuneCampfirePlanner.evaluate(
            snapshot = snapshot,
            character = sampleShaman(level = 57),
            chainDefinition = pkg.chain,
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable, got $eval", eval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val available = eval as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertFalse(available.isStale)
        assertEquals("120-20", available.nextStep.stepKey)
        assertEquals("Talk to Franclorn Forgewright", available.nextStep.actionSummary)
        assertEquals(1, available.completedCount)
        assertEquals(7, available.totalCount)
        assertEquals(
            AttuneStepState.LOCKED_PREREQ,
            available.steps.first { it.step.stepKey == "120-40" }.state
        )

        // Completing 120-65 (or terminal 120-70) completes chain without ever suggesting "Chain complete"
        val doneAllActionable = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                doneEntries = listOf("120-10", "120-20", "120-30", "120-40", "120-50", "120-60", "120-65"),
                nextEntries = listOf("120-70"),
                attunedPct = 95
            )
        ).toSnapshot(nowMs)
        val completedEval = AttuneCampfirePlanner.evaluate(
            snapshot = doneAllActionable,
            character = sampleShaman(level = 57),
            chainDefinition = pkg.chain,
            nowMs = nowMs
        )
        assertTrue("Expected Completed, got $completedEval", completedEval is AttuneCampfireEvaluation.Completed)
        assertFalse(completedEval.shouldShowCampfireCard)
    }

    @Test
    fun importingNewerSupportedZip_showsDiff_updatesCampfireCard_andPreservesLinkedProgressAndSurveyTimestamp() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val prefsName = "test_attune_zip_update_${System.nanoTime()}"
            val store = SharedPreferencesPersonalStore(context, prefsName)
            val hero = sampleShaman(level = 57)
            val uriAttune = "content://drive/doc/attune_brd"
            val surveySec = 1_700_000_000L
            val nowMs = (surveySec + 7_200L) * 1000L // 2h after survey
            val initialLua = briefAttuneSavedVariablesLua(surveyEpochSec = surveySec)

            val reader = FakeDocumentReader(
                displayNamesByUri = mapOf(uriAttune to "Attune.lua"),
                resultsByUri = mutableMapOf(
                    uriAttune to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Attune.lua", 4096L, initialLua, sha256Hex(initialLua))
                    )
                )
            )

            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                savedVariablesReader = reader
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            // 1. Link & sync Attune.lua first
            assertTrue(vm.linkAndSyncLuaUrisSuspend(listOf(uriAttune)).isSuccess)
            advanceUntilIdle()
            val originalLinkedFiles = store.state.value.linkedLuaFiles
            val originalSnapshot = store.state.value.attuneSnapshot
            assertNotNull(originalSnapshot)
            assertEquals(surveySec, originalSnapshot!!.toons.single().surveyEpochSec)

            // 2. Import Forever ZIP v16001-52
            vm.previewAttuneZipImport(
                zipBytes = syntheticForeverAttuneZip(version = "16001-52"),
                sourceFileName = "Attune-Forever-v16001-52.zip"
            )
            advanceUntilIdle()
            val firstPending = vm.uiState.value.pendingAttuneImport
            assertNotNull(firstPending)
            assertNull(firstPending!!.diff.previousVersion)
            assertEquals("16001-52", firstPending.diff.incomingVersion)

            vm.confirmPendingAttuneImport()
            advanceUntilIdle()
            assertEquals("16001-52", vm.uiState.value.attunePackage?.addonVersion)
            assertEquals(originalLinkedFiles, store.state.value.linkedLuaFiles)
            assertEquals(originalSnapshot, store.state.value.attuneSnapshot)

            // 3. Import newer Forever ZIP v16001-53 with updated 120-20 wording
            val updatedAction = "Speak with Franclorn Forgewright while dead in Blackrock Mountain"
            vm.previewAttuneZipImport(
                zipBytes = syntheticForeverAttuneZip(
                    version = "16001-53",
                    step12020ActionTextOverride = updatedAction
                ),
                sourceFileName = "Attune-Forever-v16001-53.zip"
            )
            advanceUntilIdle()

            val updatePending = vm.uiState.value.pendingAttuneImport
            assertNotNull(updatePending)
            assertEquals("16001-52", updatePending!!.diff.previousVersion)
            assertEquals("16001-53", updatePending.diff.incomingVersion)
            assertTrue(updatePending.diff.hasDefinitionChanges)
            assertEquals(
                listOf("120-20" to AttuneStepDiffKind.UPDATED),
                updatePending.diff.stepChanges.map { it.stepKey to it.changeKind }
            )

            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            // Verify definitions updated while linked files, progress snapshot, survey timestamp, and active character stayed intact
            assertEquals("16001-53", vm.uiState.value.attunePackage?.addonVersion)
            assertEquals(hero.id, vm.uiState.value.activeCharacter?.id)
            assertEquals(originalLinkedFiles, store.state.value.linkedLuaFiles)
            assertEquals(originalSnapshot, store.state.value.attuneSnapshot)
            assertEquals(surveySec, store.state.value.attuneSnapshot?.toons?.single()?.surveyEpochSec)

            val recomputed = AttuneCampfirePlanner.evaluate(
                snapshot = vm.uiState.value.attuneSnapshot,
                character = vm.uiState.value.activeCharacter,
                chainDefinition = vm.uiState.value.attunePackage?.chain,
                nowMs = nowMs
            )
            assertTrue(recomputed is AttuneCampfireEvaluation.VerifiedStepAvailable)
            assertEquals(updatedAction, (recomputed as AttuneCampfireEvaluation.VerifiedStepAvailable).nextStep.actionSummary)

            // Verify SharedPreferences persistence round-trips validated AttuneDefinitionPackage cleanly
            val reopened = SharedPreferencesPersonalStore(context, prefsName)
            val restoredPkg = reopened.state.value.attunePackage
            assertNotNull(restoredPkg)
            assertEquals("16001-53", restoredPkg!!.addonVersion)
            assertEquals(updatedAction, restoredPkg.chain.steps.first { it.stepKey == "120-20" }.actionSummary)

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun rejectedZips_20400Port_malformed_unsafePath_unsupportedKindOrGating_preserveWorkingDefinition() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val hero = sampleShaman(level = 57)
            val store = InMemoryPersonalStore()
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { 1_700_003_600_000L },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            // Establish working 16001-52 definitions first
            vm.previewAttuneZipImport(syntheticForeverAttuneZip(version = "16001-52"), "Attune-Forever-v16001-52.zip")
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()
            val workingPkg = vm.uiState.value.attunePackage
            assertNotNull(workingPkg)
            assertEquals("16001-52", workingPkg!!.addonVersion)

            // 1. Reject 20400 TBC port explicitly
            vm.previewAttuneZipImport(
                syntheticForeverAttuneZip(version = "20400-10", interfaceHeader = "20400"),
                "Attune-TBC-20400.zip"
            )
            advanceUntilIdle()
            assertNull(vm.uiState.value.pendingAttuneImport)
            assertTrue(
                "Expected clear 20400 rejection message, got: ${vm.uiState.value.attuneImportError}",
                vm.uiState.value.attuneImportError?.contains("20400") == true
            )
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 2. Reject non-ZIP / malformed bytes
            vm.previewAttuneZipImport("not a zip archive".toByteArray(), "corrupt.zip")
            advanceUntilIdle()
            assertNull(vm.uiState.value.pendingAttuneImport)
            assertNotNull(vm.uiState.value.attuneImportError)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 3. Reject path traversal ZIP entry
            val unsafeZip = buildZipBytes(mapOf("../evil.lua" to "return {}"))
            vm.previewAttuneZipImport(unsafeZip, "unsafe.zip")
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportError?.contains("unsafe entry path", ignoreCase = true) == true)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 4. Reject unsupported step kind
            vm.previewAttuneZipImport(
                syntheticForeverAttuneZip(version = "16001-54", step12020KindOverride = "Achievement"),
                "Attune-unsupported-kind.zip"
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportError?.contains("Unsupported step kind", ignoreCase = true) == true)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 5. Reject unsupported gating field (REPUTATION)
            vm.previewAttuneZipImport(
                syntheticForeverAttuneZip(version = "16001-55", extraStep12020Fields = """REPUTATION = "Revered","""),
                "Attune-unsupported-gate.zip"
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportError?.contains("Unsupported gating field", ignoreCase = true) == true)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 6. Reject missing terminal End step
            vm.previewAttuneZipImport(
                syntheticForeverAttuneZip(version = "16001-56", includeEndStep = false),
                "Attune-no-end.zip"
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportError?.contains("terminal End step", ignoreCase = true) == true)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            // 7. Reject prerequisite cycle
            vm.previewAttuneZipImport(
                syntheticForeverAttuneZip(version = "16001-57", cycle12020To12030 = true),
                "Attune-cycle.zip"
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportError?.contains("cycle", ignoreCase = true) == true)
            assertEquals(workingPkg, vm.uiState.value.attunePackage)

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun invalidLuaRefresh_onLinkedAttuneFile_parsesOnceAndPreservesLastGoodSnapshot() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val hero = sampleShaman(level = 57)
            val store = InMemoryPersonalStore()
            val uriAttune = "content://drive/doc/attune_invalid_lua"
            val surveySec = 1_700_000_000L
            val nowMs = (surveySec + 3_600L) * 1000L
            val validLua = briefAttuneSavedVariablesLua(surveyEpochSec = surveySec)

            val reader = FakeDocumentReader(
                displayNamesByUri = mapOf(uriAttune to "Attune.lua"),
                resultsByUri = mutableMapOf(
                    uriAttune to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Attune.lua", 2048L, validLua, sha256Hex(validLua))
                    )
                )
            )
            var parseCalls = 0
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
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

            assertTrue(vm.linkAndSyncLuaUrisSuspend(listOf(uriAttune)).isSuccess)
            advanceUntilIdle()
            assertEquals(1, parseCalls)
            val goodSnapshot = store.state.value.attuneSnapshot
            assertNotNull(goodSnapshot)

            // Refresh with syntactically invalid Lua -> parsed once, fails cleanly, keeps last good snapshot
            val brokenLua = """Attune_DB = { ["toons"] = { ["SampleShaman"] = { [broken """
            reader.resultsByUri[uriAttune] = SavedVariablesReadResult.Success(
                SavedVariablesDocumentSnapshot("Attune.lua", 64L, brokenLua, sha256Hex(brokenLua))
            )
            val failedSync = vm.syncAllLinkedLuaFilesSuspend()
            advanceUntilIdle()
            assertTrue(failedSync.isFailure)
            assertEquals("Invalid Lua file must still be parsed at most once per sync", 2, parseCalls)
            assertEquals(goodSnapshot, store.state.value.attuneSnapshot)
            assertEquals(surveySec, store.state.value.attuneSnapshot?.toons?.single()?.surveyEpochSec)

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun identityMatching_respectsRealmAndRegionWhenPresent_andWithholdsOnConflict() {
        val pkg = (AttuneZipImporter.importFromBytes(syntheticForeverAttuneZip()) as AttuneZipImportResult.Success).pkg
        val surveySec = 1_700_000_000L
        val nowMs = (surveySec + 3_600L) * 1000L

        val matchingRealmSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                tableKey = "SampleShaman-Everlook",
                realmField = "Everlook",
                regionField = "EU"
            )
        ).toSnapshot(nowMs)

        val matchedEval = AttuneCampfirePlanner.evaluate(
            snapshot = matchingRealmSnapshot,
            character = sampleShaman(level = 57, realmName = "Everlook", region = WowRegion.EU),
            chainDefinition = pkg.chain,
            nowMs = nowMs
        )
        assertTrue(matchedEval is AttuneCampfireEvaluation.VerifiedStepAvailable)

        val wrongRealmEval = AttuneCampfirePlanner.evaluate(
            snapshot = matchingRealmSnapshot,
            character = sampleShaman(level = 57, realmName = "Pyrewood Village", region = WowRegion.EU),
            chainDefinition = pkg.chain,
            nowMs = nowMs
        )
        assertTrue("Realm conflict must withhold recommendation", wrongRealmEval is AttuneCampfireEvaluation.AmbiguousMatch)

        val wrongRegionEval = AttuneCampfirePlanner.evaluate(
            snapshot = matchingRealmSnapshot,
            character = sampleShaman(level = 57, realmName = "Everlook", region = WowRegion.US),
            chainDefinition = pkg.chain,
            nowMs = nowMs
        )
        assertTrue("Region conflict must withhold recommendation", wrongRegionEval is AttuneCampfireEvaluation.AmbiguousMatch)
    }

    @Test
    fun settingsBottomSheet_rendersAttuneZipSection_updatesSummary_andShowsErrorKeepingWorkingVersion() {
        val pkg52 = (AttuneZipImporter.importFromBytes(
            zipBytes = syntheticForeverAttuneZip(version = "16001-52"),
            sourceFileName = "Attune-Forever-v16001-52.zip"
        ) as AttuneZipImportResult.Success).pkg

        var currentPkg by mutableStateOf<AttuneDefinitionPackage?>(null)
        var currentError by mutableStateOf<String?>(null)
        var importClicks = 0

        var clearedErrors = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "SampleShaman",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    attunePackage = currentPkg,
                    attuneImportState = AttuneImportState.Idle,
                    attuneImportError = currentError,
                    onImportAttuneZip = { importClicks += 1 },
                    onClearAttuneImportError = {
                        clearedErrors += 1
                        currentError = null
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_import_attune_zip")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Import Attune ZIP")
            .performClick()
        assertEquals(1, importClicks)

        // Apply imported v16001-52 and simulate a subsequent rejected update error
        composeRule.runOnIdle {
            currentPkg = pkg52
            currentError = "Unsupported Attune variant: this ZIP targets Interface 20400."
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_attune_imported_summary")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Attune v16001-52 · Blackrock Depths Key (7 steps)", substring = true)
        composeRule.onNodeWithTag("settings_import_attune_zip")
            .assertTextContains("Import Attune ZIP (Update)")
        composeRule.onNodeWithTag("settings_attune_import_error")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("20400", substring = true) and
                hasAnyAncestor(hasTestTag("settings_attune_import_error")),
            useUnmergedTree = true
        )
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("Keeping your last working Attune v16001-52 definitions active.", substring = true) and
                hasAnyAncestor(hasTestTag("settings_attune_import_error")),
            useUnmergedTree = true
        )
            .performScrollTo()
            .assertIsDisplayed()

        // Error banner remains dismissible without clearing the working summary
        composeRule.onNode(
            hasText("Dismiss") and hasAnyAncestor(hasTestTag("settings_attune_import_error")),
            useUnmergedTree = false
        )
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertEquals(1, clearedErrors)
        composeRule.onNodeWithTag("settings_attune_import_error").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_attune_imported_summary")
            .assertIsDisplayed()
            .assertTextContains("Attune v16001-52 · Blackrock Depths Key (7 steps)", substring = true)
    }

    @Test
    fun campfireScreen_withImportedAttunePackage_rendersBrdKeyCard_recomputesOnUpdate_andSuppressesInvalidStates() {
        val pkg52 = (AttuneZipImporter.importFromBytes(
            syntheticForeverAttuneZip(version = "16001-52"),
            sourceFileName = "Attune-Forever-v16001-52.zip"
        ) as AttuneZipImportResult.Success).pkg
        val updatedText = "Speak with Franclorn Forgewright at the Blackrock anvil"
        val pkg53 = (AttuneZipImporter.importFromBytes(
            syntheticForeverAttuneZip(version = "16001-53", step12020ActionTextOverride = updatedText),
            sourceFileName = "Attune-Forever-v16001-53.zip"
        ) as AttuneZipImportResult.Success).pkg

        val surveySec = 1_700_000_000L
        val freshNowMs = (surveySec + 7_200L) * 1000L // 2h ago
        val staleNowMs = (surveySec + 10L * 24L * 3600L) * 1000L // 10d ago

        val freshSnapshot = AttuneLuaParser.parse(briefAttuneSavedVariablesLua(surveyEpochSec = surveySec))
            .toSnapshot(freshNowMs)
        val skippedSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(surveyEpochSec = surveySec, skippedChains = listOf("120"))
        ).toSnapshot(freshNowMs)
        val completedSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                doneEntries = listOf("120-10", "120-20", "120-30", "120-40", "120-50", "120-60", "120-65"),
                nextEntries = emptyList(),
                attunedPct = 100
            )
        ).toSnapshot(freshNowMs)
        val ambiguousSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(surveyEpochSec = surveySec, owner = 0)
        ).toSnapshot(freshNowMs)

        var activeHero by mutableStateOf(sampleShaman(level = 57))
        var activePkg by mutableStateOf<AttuneDefinitionPackage?>(pkg52)
        var activeSnapshot by mutableStateOf<AttuneSnapshot?>(freshSnapshot)
        var clockMs by mutableStateOf(freshNowMs)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CampfireScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(activeHero),
                        attuneSnapshot = activeSnapshot,
                        attunePackage = activePkg
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = clockMs
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Fresh verified step from imported v16001-52 ZIP suggests talking to Franclorn
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_chain_name")
            .assertIsDisplayed()
            .assertTextContains("Blackrock Depths Key")
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Next: Talk to Franclorn Forgewright")
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 2h ago")

        // 2. Newer supported ZIP v16001-53 recomputes the Campfire card without touching linked progress
        composeRule.runOnIdle { activePkg = pkg53 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_next_action")
            .assertIsDisplayed()
            .assertTextContains("Next: $updatedText")
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 2h ago")

        // 3. Stale data suppresses current suggestion
        composeRule.runOnIdle { clockMs = staleNowMs }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_next_action").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_attune_stale_notice").assertIsDisplayed()

        // 4. Skipped chain hides suggestion
        composeRule.runOnIdle {
            clockMs = freshNowMs
            activeSnapshot = skippedSnapshot
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()

        // 5. Complete chain hides suggestion
        composeRule.runOnIdle { activeSnapshot = completedSnapshot }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()

        // 6. Under-level character (Lv 47 < 48) hides suggestion
        composeRule.runOnIdle {
            activeSnapshot = freshSnapshot
            activeHero = sampleShaman(level = 47)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_attune_card").assertDoesNotExist()

        // 7. Ambiguous data suppresses current suggestion
        composeRule.runOnIdle {
            activeHero = sampleShaman(level = 57)
            activeSnapshot = ambiguousSnapshot
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_ambiguous_status").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_attune_next_action").assertDoesNotExist()
    }

    @Test
    fun multiChainForeverZip_importsAllSupportedChains_skipsUnsupportedWithWarning_persistsAndComputesMultiChainDiff() {
        fun buildMultiChainZip(version: String, extraChainLua: String = ""): ByteArray {
            val toc = """
                ## Interface: 16001
                ## Title: |cFF00FF00Attune|r
                ## Author: Cixi
                ## Version: $version
                ## SavedVariables: Attune_DB
                Locales\enUS.lua
                AttuneData.lua
            """.trimIndent()
            val enUs = """
                local Lang = {}
                Lang["C_120"] = "Blackrock Depths Key"
                Lang["N1_8888"] = "Franclorn Forgewright"
            """.trimIndent()
            val dataLua = """
                Attune_Data = {
                    attunes = {
                        {
                            ID = 120,
                            NAME = "Blackrock Depths Key",
                            MIN_LEVEL = 48,
                            STEPS = {
                                { ID = "120-10", TYPE = "Level", ID_WOWHEAD = 48, NAME = "Reach level 48", LEVEL = 48, FOLLOWS = 0 },
                                { ID = "120-20", TYPE = "Interact", ID_WOWHEAD = 8888, NAME = "Franclorn Forgewright", LOCATION = "Blackrock Mountain", LEVEL = 48, FOLLOWS = "10" },
                                { ID = "120-90", TYPE = "End", NAME = "Key Complete", FOLLOWS = "20" },
                            },
                        },
                        {
                            ID = 200,
                            NAME = "Molten Core",
                            MIN_LEVEL = 55,
                            STEPS = {
                                { ID = "200-10", TYPE = "Quest", ID_WOWHEAD = 7848, NAME = "Attunement to the Core", LOCATION = "Blackrock Mountain", LEVEL = 55, FOLLOWS = 0 },
                                { ID = "200-20", TYPE = "Item", ID_WOWHEAD = 17966, NAME = "Core Fragment", LOCATION = "Blackrock Depths", LEVEL = 55, FOLLOWS = "10" },
                                { ID = "200-90", TYPE = "End", NAME = "Attuned", FOLLOWS = "20" },
                            },
                        },
                        {
                            ID = 210,
                            NAME = "Benediction",
                            MIN_LEVEL = 60,
                            FACTION = "Alliance",
                            CLASS = "Priest",
                            STEPS = {
                                { ID = "210-10", TYPE = "Quest", ID_WOWHEAD = 7622, NAME = "The Balance of Light and Shadow", LOCATION = "Eastern Plaguelands", LEVEL = 60, FOLLOWS = 0 },
                                { ID = "210-90", TYPE = "End", NAME = "Complete", FOLLOWS = "10" },
                            },
                        },
                        {
                            ID = 999,
                            NAME = "Unsupported Rep Chain",
                            MIN_LEVEL = 60,
                            REPUTATION = "Hydraxian Waterlords",
                            STEPS = {
                                { ID = "999-10", TYPE = "Quest", ID_WOWHEAD = 6804, NAME = "Poisoned Water", LEVEL = 60, FOLLOWS = 0 },
                                { ID = "999-90", TYPE = "End", NAME = "Done", FOLLOWS = "10" },
                            },
                        },
                        $extraChainLua
                    },
                }
            """.trimIndent()
            return buildZipBytes(
                linkedMapOf(
                    "Attune/Attune.toc" to toc,
                    "Attune/Locales/enUS.lua" to enUs,
                    "Attune/AttuneData.lua" to dataLua
                )
            )
        }

        val scarletChainLua = """
            {
                ID = 220,
                NAME = "Scarlet Monastery Key",
                MIN_LEVEL = 30,
                STEPS = {
                    { ID = "220-10", TYPE = "Item", ID_WOWHEAD = 7146, NAME = "The Scarlet Key", LOCATION = "Scarlet Monastery", LEVEL = 30, FOLLOWS = 0 },
                    { ID = "220-90", TYPE = "End", NAME = "Done", FOLLOWS = "10" },
                },
            },
        """.trimIndent()

        val zipV1 = buildMultiChainZip(version = "16001-52")
        val zipV2 = buildMultiChainZip(version = "16001-53", extraChainLua = scarletChainLua)

        val resV1 = AttuneZipImporter.importFromBytes(zipV1, sourceFileName = "Attune-Forever-v16001-52.zip")
        assertTrue("Expected multi-chain import success, got $resV1", resV1 is AttuneZipImportResult.Success)
        val pkgV1 = (resV1 as AttuneZipImportResult.Success).pkg

        assertEquals(3, pkgV1.chainCount)
        assertEquals("120", pkgV1.chain.chainId)
        assertEquals(listOf("120", "200", "210"), pkgV1.allChains.map { it.chainId })
        assertTrue(
            "Expected non-fatal warning about skipped unsupported chain",
            pkgV1.warnings.any { it.contains("Skipped 1 unsupported chain", ignoreCase = true) }
        )

        val mcChain = pkgV1.allChains.first { it.chainId == "200" }
        val itemStep = mcChain.steps.first { it.stepKey == "200-20" }
        assertEquals(AttuneStepKind.ITEM, itemStep.stepKind)
        assertEquals(AttuneStepRefType.ITEM, itemStep.refType)
        assertEquals(17966, itemStep.refId)

        val priestChain = pkgV1.allChains.first { it.chainId == "210" }
        assertEquals(WowFaction.ALLIANCE, priestChain.factionGate)
        assertEquals(WowClass.PRIEST, priestChain.classGate)

        // SharedPreferences persistence round-trip preserves all chains and classGate
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "attune_multi_chain_test_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkgV1)
        val reloaded = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(reloaded)
        assertEquals(3, reloaded!!.chainCount)
        assertEquals(listOf("120", "200", "210"), reloaded.allChains.map { it.chainId })
        assertEquals(WowClass.PRIEST, reloaded.allChains.first { it.chainId == "210" }.classGate)

        // Multi-chain diff detects newly added chain in v16001-53
        val resV2 = AttuneZipImporter.importFromBytes(zipV2, sourceFileName = "Attune-Forever-v16001-53.zip")
        assertTrue("Expected v2 multi-chain import success, got $resV2", resV2 is AttuneZipImportResult.Success)
        val pkgV2 = (resV2 as AttuneZipImportResult.Success).pkg
        assertEquals(4, pkgV2.chainCount)

        val diff = AttunePackageDiff.compute(pkgV1, pkgV2)
        assertTrue(diff.hasDefinitionChanges)
        assertEquals(listOf("Scarlet Monastery Key"), diff.addedChainNames)
        assertTrue(diff.removedChainNames.isEmpty())
    }

    @Test
    fun importer_supportsMultiEndTravelAttuneMultiClassAndZeroRefSteps_andCategorizesSkippedChains() {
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
            AttuneLang["C_ONYXIA"] = "Onyxia's Lair"
            AttuneLang["C_CLASS_QUEST"] = "Plate Tank Trial"
            AttuneLang["C_CASTER_TRIAL"] = "Arcane Conduit"
        """.trimIndent()
        val dataLua = """
            Attune_Data = {
                attunes = {
                    {
                        ID = 150,
                        NAME = AttuneLang["C_ONYXIA"],
                        MIN_LEVEL = 50,
                        STEPS = {
                            { ID = "150-10", TYPE = "Travel", NAME = "Enter Blackrock Spire", LOCATION = "Blackrock Mountain", LEVEL = 50, FOLLOWS = 0 },
                            { ID = "150-15", TYPE = "Click", NAME = "Deprecated Obelisk", DISABLED = true, FOLLOWS = "10" },
                            { ID = "150-20", TYPE = "Click", ID_WOWHEAD = 0, NAME = "Touch the Drakefire Medallion", LOCATION = "Dustwallow Marsh", LEVEL = 55, FOLLOWS = "10&15" },
                            { ID = "150-30", TYPE = "Get", ID_WOWHEAD = 16309, NAME = "Drakefire Amulet", LEVEL = 60, FOLLOWS = "20" },
                            { ID = "150-40", TYPE = "Attune", NAME = "Attuned to Onyxia's Lair", LEVEL = 60, FOLLOWS = "30" },
                            { ID = "150-80", TYPE = "End", FACTION = "Alliance", NAME = "Done (Alliance)", FOLLOWS = "40" },
                            { ID = "150-90", TYPE = "End", FACTION = "Horde", NAME = "Done (Horde)", FOLLOWS = "40" },
                        },
                    },
                    {
                        ID = 160,
                        NAME = AttuneLang["C_CLASS_QUEST"],
                        MIN_LEVEL = 45,
                        CLASS = "Warrior, Paladin",
                        STEPS = {
                            { ID = "160-10", TYPE = "Objective", NAME = "Forge the Tempered Crest", LOCATION = "Searing Gorge", LEVEL = 45, FOLLOWS = 0 },
                            { ID = "160-90", TYPE = "End", NAME = "Done", FOLLOWS = "10" },
                        },
                    },
                    {
                        ID = 170,
                        NAME = AttuneLang["C_CASTER_TRIAL"],
                        MIN_LEVEL = 52,
                        CLASS = { "Mage", "Priest" },
                        STEPS = {
                            { ID = "170-10", TYPE = "Interact", ID_WOWHEAD = 0, NAME = "Speak with Archmage Xylem", LOCATION = "Azshara", LEVEL = 52, FOLLOWS = 0 },
                            { ID = "170-90", TYPE = "End", NAME = "Done", FOLLOWS = "10" },
                        },
                    },
                    -- Intentionally unsupported chains that should be categorized in skippedChainBreakdown
                    {
                        ID = 901,
                        NAME = "Hydraxian Rep",
                        MIN_LEVEL = 60,
                        REPUTATION = "Hydraxian Waterlords",
                        STEPS = {
                            { ID = "901-10", TYPE = "Quest", ID_WOWHEAD = 6804, NAME = "Poisoned Water", LEVEL = 60, FOLLOWS = 0 },
                            { ID = "901-90", TYPE = "End", NAME = "Done", FOLLOWS = "10" },
                        },
                    },
                    {
                        ID = 902,
                        NAME = "Branching Key",
                        MIN_LEVEL = 50,
                        STEPS = {
                            { ID = "902-10", TYPE = "Quest", ID_WOWHEAD = 1001, NAME = "Path A", LEVEL = 50, FOLLOWS = 0 },
                            { ID = "902-20", TYPE = "Quest", ID_WOWHEAD = 1002, NAME = "Path B", LEVEL = 50, FOLLOWS = 0 },
                            { ID = "902-30", TYPE = "Quest", ID_WOWHEAD = 1003, NAME = "Merge", LEVEL = 50, FOLLOWS = "10&20|30" },
                            { ID = "902-90", TYPE = "End", NAME = "Done", FOLLOWS = "30" },
                        },
                    },
                    {
                        ID = 903,
                        NAME = "Open Ended Stub",
                        MIN_LEVEL = 40,
                        STEPS = {
                            { ID = "903-10", TYPE = "Quest", ID_WOWHEAD = 2001, NAME = "Stub Step", LEVEL = 40, FOLLOWS = 0 },
                        },
                    },
                },
            }
        """.trimIndent()

        val zipBytes = buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to toc,
                "Attune/Locales/enUS.lua" to enUs,
                "Attune/AttuneData.lua" to dataLua
            )
        )
        val result = AttuneZipImporter.importFromBytes(zipBytes, sourceFileName = "Attune-Forever-v16001-52.zip")
        assertTrue("Expected import success, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg

        // All 3 valid chains imported (multi-End, Travel/Attune/Get/zero-ref/disabled-step, multi-class string & table)
        assertEquals(3, pkg.chainCount)
        assertEquals(listOf("150", "160", "170"), pkg.allChains.map { it.chainId })

        val onyxia = pkg.allChains.first { it.chainId == "150" }
        assertEquals(2, onyxia.steps.count { it.stepKind == AttuneStepKind.END })
        val clickStep = onyxia.steps.first { it.stepKey == "150-20" }
        assertEquals(AttuneStepKind.CLICK, clickStep.stepKind)
        assertEquals(listOf("150-10"), clickStep.prerequisiteStepKeys)
        assertEquals(AttuneStepKind.TRAVEL, onyxia.steps.first { it.stepKey == "150-10" }.stepKind)
        assertEquals(AttuneStepKind.ITEM, onyxia.steps.first { it.stepKey == "150-30" }.stepKind)
        assertEquals(AttuneStepKind.ATTUNE, onyxia.steps.first { it.stepKey == "150-40" }.stepKind)

        val plateChain = pkg.allChains.first { it.chainId == "160" }
        assertEquals(setOf(WowClass.WARRIOR, WowClass.PALADIN), plateChain.allowedClasses)
        assertNull(plateChain.classGate)
        assertTrue(plateChain.matchesClass(WowClass.WARRIOR))
        assertTrue(plateChain.matchesClass(WowClass.PALADIN))
        assertFalse(plateChain.matchesClass(WowClass.HUNTER))

        val casterChain = pkg.allChains.first { it.chainId == "170" }
        assertEquals(setOf(WowClass.MAGE, WowClass.PRIEST), casterChain.allowedClasses)
        assertTrue(casterChain.matchesClass(WowClass.PRIEST))
        assertFalse(casterChain.matchesClass(WowClass.SHAMAN))

        // Planner respects multi-class chains
        val warriorEval = AttuneCampfirePlanner.evaluateAll(
            snapshot = null,
            character = ForeverCharacter(
                id = "war1",
                name = "Brox-Nordanaar",
                wowClass = WowClass.WARRIOR,
                spec = "Protection",
                level = 50,
                averageItemLevel = 50,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY
            ),
            chains = pkg.allChains,
            nowMs = 1_700_003_600_000L
        )
        assertTrue(warriorEval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val warriorChainIds = (warriorEval as AttuneCampfireEvaluation.VerifiedStepAvailable)
            .allEligibleChains
            .map { it.chain.chainId }
        assertTrue("Warrior should see multi-class Plate Tank Trial", "160" in warriorChainIds)
        assertFalse("Warrior should not see Mage/Priest chain", "170" in warriorChainIds)

        // Skipped chains are categorized by reason with counts & sample names
        assertEquals(3, pkg.totalSkippedChainCount)
        assertTrue(pkg.skippedChainBreakdown.any { it.reasonLabel == "Reputation gating" && it.count == 1 && "Hydraxian Rep" in it.sampleChains })
        assertTrue(pkg.skippedChainBreakdown.any { it.reasonLabel == "OR prerequisite branches" && it.count == 1 && "Branching Key" in it.sampleChains })
        assertTrue(pkg.skippedChainBreakdown.any { it.reasonLabel == "Missing terminal End step" && it.count == 1 && "Open Ended Stub" in it.sampleChains })
        assertTrue(
            pkg.warnings.any { it.contains("Skipped 3 unsupported chains", ignoreCase = true) && it.contains("Reputation gating") }
        )

        // Persistence round-trip preserves allowedClasses and skippedChainBreakdown
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "attune_audit_breakdown_test_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkg)
        val reloaded = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(reloaded)
        assertEquals(setOf(WowClass.WARRIOR, WowClass.PALADIN), reloaded!!.allChains.first { it.chainId == "160" }.allowedClasses)
        assertEquals(3, reloaded.totalSkippedChainCount)
        assertEquals(pkg.skippedChainBreakdown, reloaded.skippedChainBreakdown)
    }

    @Test
    fun settingsBottomSheet_expandsSkippedChainBreakdown_whenToggleTapped() {
        val basePkg = (AttuneZipImporter.importFromBytes(
            syntheticForeverAttuneZip(version = "16001-52"),
            sourceFileName = "Attune-Forever-v16001-52.zip"
        ) as AttuneZipImportResult.Success).pkg
        val pkgWithBreakdown = basePkg.copy(
            warnings = listOf("Skipped 3 unsupported chains from AttuneData.lua (2 Reputation gating, 1 OR prerequisite branches)."),
            skippedChainBreakdown = listOf(
                AttuneSkipReasonBucket("Reputation gating", 2, listOf("Hydraxian Waterlords", "Timbermaw Hold")),
                AttuneSkipReasonBucket("OR prerequisite branches", 1, listOf("Branching Key"))
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.HUNTER, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.HUNTER,
                    activeCharacterName = "SampleHunter",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    attunePackage = pkgWithBreakdown,
                    attuneImportState = AttuneImportState.Idle,
                    onImportAttuneZip = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_attune_skipped_breakdown").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_attune_skipped_toggle")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Show skipped chain breakdown (3)", substring = true)
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_attune_skipped_breakdown")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNode(
            hasText("Reputation gating: 2", substring = true) and
                hasAnyAncestor(hasTestTag("settings_attune_skipped_breakdown")),
            useUnmergedTree = true
        )
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun importer_ignoresSpacerSteps_relinksPrerequisites_andImportsRepChainsCleanly() {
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
            AttuneLang["C_10"] = "Ragefire Chasm"
            AttuneLang["C_20"] = "Wailing Caverns"
            AttuneLang["C_900"] = "Naxxramas"
        """.trimIndent()
        val dataLua = """
            Attune_Data = {
                attunes = {
                    {
                        ID = 10,
                        NAME = AttuneLang["C_10"],
                        FACTION = "Horde",
                        STEPS = {
                            { ID = "10-5", ACTION = "Spacer", ID_WOWHEAD = 0, FOLLOWS = 0 },
                            { ID = "10-10", ACTION = "Level", ID_WOWHEAD = 13, FOLLOWS = "5" },
                            { ID = "10-15", ACTION = "Spacer", ID_WOWHEAD = 0, FOLLOWS = "10" },
                            { ID = "10-20", ACTION = "Quest", ID_WOWHEAD = 5726, NAME = "Hidden Enemies", LOCATION = "Orgrimmar", FOLLOWS = "15" },
                            { ID = "10-25", ACTION = "Spacer", ID_WOWHEAD = 0, FOLLOWS = "20" },
                            { ID = "10-26", ACTION = "Spacer", ID_WOWHEAD = 0, FOLLOWS = "25" },
                            { ID = "10-30", ACTION = "Kill", ID_WOWHEAD = 11520, NAME = "Taragaman the Hungerer", LOCATION = "Ragefire Chasm", FOLLOWS = "26" },
                            { ACTION = "Spacer" },
                            { ID = "10-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "30" },
                        },
                    },
                    {
                        ID = 20,
                        NAME = AttuneLang["C_20"],
                        FACTION = "Both",
                        STEPS = {
                            { ID = "20-10", ACTION = "Level", ID_WOWHEAD = 15, FOLLOWS = 0 },
                            { ID = "20-15", ACTION = "Spacer", ID_WOWHEAD = 0, FOLLOWS = 0 },
                            { ID = "20-20", ACTION = "Interact", ID_WOWHEAD = 5768, NAME = "Naralex's Disciple", LOCATION = "The Barrens", FOLLOWS = "10&15" },
                            { ID = "20-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "20" },
                        },
                    },
                    {
                        ID = 900,
                        NAME = AttuneLang["C_900"],
                        FACTION = "Both",
                        MIN_LEVEL = 60,
                        STEPS = {
                            { ID_ATTUNE = "900", ID = "10", TYPE = "Rep", STEP = AttuneLang["Honored with"].." "..AttuneLang["Argent Dawn"], LOCATION = "529", ID_WOWHEAD = "9000", FOLLOWS = "0", STAGE = "60" },
                            { ID_ATTUNE = "900", ID = "90", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "10" },
                        },
                    },
                },
            }
        """.trimIndent()

        val zipBytes = buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to toc,
                "Attune/Locales/enUS.lua" to enUs,
                "Attune/AttuneData.lua" to dataLua
            )
        )
        val result = AttuneZipImporter.importFromBytes(zipBytes, sourceFileName = "Attune-Forever-v16001-52.zip")
        assertTrue("Expected import success, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg

        // All 3 chains (both Spacer-bearing dungeon chains + Naxxramas with 'Rep') import with 0 skipped.
        assertEquals(3, pkg.chainCount)
        assertEquals(listOf("10", "20", "900"), pkg.allChains.map { it.chainId })
        assertEquals(0, pkg.totalSkippedChainCount)
        assertTrue(pkg.skippedChainBreakdown.isEmpty())

        // Naxxramas 'Rep' step parses cleanly and formats as "Reach <standing> with <faction>"
        val naxx = pkg.allChains.first { it.chainId == "900" }
        val repStep = naxx.steps.first { it.stepKey == "900-10" }
        assertEquals(AttuneStepKind.REP, repStep.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, repStep.refType)
        assertEquals(529, repStep.refId)
        assertEquals("Reach Honored with Argent Dawn", repStep.questTitle)
        assertEquals("Reach Honored with Argent Dawn", repStep.actionSummary)

        // Ragefire Chasm: all 5 Spacer entries omitted, real steps kept in order, prereqs relinked across spacers
        val rfc = pkg.allChains.first { it.chainId == "10" }
        assertEquals("Ragefire Chasm", rfc.chainName)
        assertEquals(13, rfc.minLevel)
        assertEquals(listOf("10-10", "10-20", "10-30", "10-90"), rfc.steps.map { it.stepKey })
        val rfcByKey = rfc.steps.associateBy { it.stepKey }
        assertTrue("Root spacer prereq 10-5 should be dropped cleanly", rfcByKey.getValue("10-10").prerequisiteStepKeys.isEmpty())
        assertEquals("Prereq should relink across single spacer 10-15 -> 10-10", listOf("10-10"), rfcByKey.getValue("10-20").prerequisiteStepKeys)
        assertEquals("Prereq should relink across chained spacers 10-26 -> 10-25 -> 10-20", listOf("10-20"), rfcByKey.getValue("10-30").prerequisiteStepKeys)
        assertEquals(listOf("10-30"), rfcByKey.getValue("10-90").prerequisiteStepKeys)

        // Wailing Caverns: standalone spacer prereq 20-15 dropped while preserving real prereq 20-10
        val wc = pkg.allChains.first { it.chainId == "20" }
        assertEquals(listOf("20-10", "20-20", "20-90"), wc.steps.map { it.stepKey })
        assertEquals(listOf("20-10"), wc.steps.first { it.stepKey == "20-20" }.prerequisiteStepKeys)

        // Lv 20 Alliance Priest (e.g. Wita Pargur) immediately receives Wailing Caverns as an eligible proposal
        val lv20Priest = ForeverCharacter(
            id = "priest_wita",
            name = "Wita Pargur",
            wowClass = WowClass.PRIEST,
            spec = "Discipline",
            level = 20,
            averageItemLevel = 20,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val eval = AttuneCampfirePlanner.evaluateAll(
            snapshot = null,
            character = lv20Priest,
            chains = pkg.allChains,
            nowMs = 1_700_003_600_000L
        )
        assertTrue("Expected VerifiedStepAvailable for Lv 20 Priest, got $eval", eval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val available = eval as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("20", available.chain.chainId)
        assertEquals("20-20", available.nextStep.stepKey)
    }

    @Test
    fun importer_parsesActualForeverRepRecords_ignoresOffset_neverEmitsFaction9000_andSupportsSameZipReimport() {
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
            AttuneLang["C_80"] = "Aqual Quintessence"
            AttuneLang["C_100"] = "Scepter of the Shifting Sands"
            AttuneLang["C_405"] = "Timbermaw Hold (North)"
            AttuneLang["C_406"] = "Timbermaw Hold (South)"
            AttuneLang["C_904"] = "Blackmaw Hold"
            AttuneLang["C_906"] = "Unknown Faction Rep"
            AttuneLang["C_907"] = "Unresolved Rep"
            AttuneLang["Honored with"] = "Honored with"
            AttuneLang["Neutral with"] = "Neutral with"
            AttuneLang["Hydraxian Waterlords"] = "Hydraxian Waterlords"
            AttuneLang["Brood of Nozdormu"] = "Brood of Nozdormu"
            AttuneLang["Timbermaw Hold"] = "Timbermaw Hold"
            AttuneLang["F_1520"] = "Blackmaw Clan"
        """.trimIndent()
        val dataLua = """
            Attune_Data = {
                attunes = {
                    {
                        ID = 80,
                        NAME = AttuneLang["C_80"],
                        FACTION = "Both",
                        LEVELS = "55-60",
                        STEPS = {
                            { ID_ATTUNE = "80", ID = "80", TYPE = "Rep", STEP = AttuneLang["Honored with"].." "..AttuneLang["Hydraxian Waterlords"], LOCATION = "749", ID_WOWHEAD = "9000", FOLLOWS = "0", STAGE = "60" },
                            { ID_ATTUNE = "80", ID = "85", TYPE = "Interact", ID_WOWHEAD = 13278, NAME = "Duke Hydraxis", LOCATION = "Azshara", FOLLOWS = "0" },
                            { ID_ATTUNE = "80", ID = "90", TYPE = "Quest", ID_WOWHEAD = 6804, NAME = "Poisoned Water", LOCATION = "Azshara", FOLLOWS = "80" },
                            { ID_ATTUNE = "80", ID = "99", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "85&90" },
                        },
                    },
                    {
                        ID = 100,
                        NAME = AttuneLang["C_100"],
                        FACTION = "Both",
                        STEPS = {
                            { ID_ATTUNE = "100", ID = "10", TYPE = "Level", ID_WOWHEAD = "60", FOLLOWS = "0" },
                            { ID_ATTUNE = "100", ID = "80", TYPE = "Rep", STEP = AttuneLang["Neutral with"].." "..AttuneLang["Brood of Nozdormu"], LOCATION = "910", ID_WOWHEAD = "0", OFFSET = 42000, FOLLOWS = "0" },
                            { ID_ATTUNE = "100", ID = "99", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "10&80" },
                        },
                    },
                    {
                        ID = 405,
                        NAME = AttuneLang["C_405"],
                        FACTION = "Both",
                        LEVELS = "50-60",
                        STEPS = {
                            { ID_ATTUNE = "405", ID = "780", TYPE = "Rep", STEP = AttuneLang["Neutral with"].." "..AttuneLang["Timbermaw Hold"], LOCATION = "576", ID_WOWHEAD = "0", OFFSET = 3000, FOLLOWS = "0" },
                            { ID_ATTUNE = "405", ID = "999", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "780" },
                        },
                    },
                    {
                        ID = 406,
                        NAME = AttuneLang["C_406"],
                        FACTION = "Both",
                        LEVELS = "50-60",
                        STEPS = {
                            { ID_ATTUNE = "406", ID = "825", TYPE = "Rep", STEP = AttuneLang["Neutral with"].." "..AttuneLang["Timbermaw Hold"], LOCATION = "576", ID_WOWHEAD = "0", OFFSET = 3000, FOLLOWS = "0" },
                            { ID_ATTUNE = "406", ID = "999", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "825" },
                        },
                    },
                    -- Legacy/explicit fallback compatibility (explicit FACTION_ID + LEVEL = 6 standing)
                    {
                        ID = 904,
                        NAME = AttuneLang["C_904"],
                        FACTION = "Both",
                        MIN_LEVEL = 58,
                        STEPS = {
                            { ID = "904-10", ACTION = "Rep", FACTION_ID = 1520, LEVEL = 6, FOLLOWS = 0 },
                            { ID = "904-90", ACTION = "End", ID_WOWHEAD = 0, FOLLOWS = "10" },
                        },
                    },
                    -- Unknown faction with valid threshold must stay honest (no synthetic "Faction #...")
                    {
                        ID = 906,
                        NAME = AttuneLang["C_906"],
                        FACTION = "Both",
                        MIN_LEVEL = 60,
                        STEPS = {
                            { ID_ATTUNE = "906", ID = "10", TYPE = "Rep", LOCATION = "1999", ID_WOWHEAD = "9000", FOLLOWS = "0" },
                            { ID_ATTUNE = "906", ID = "90", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "10" },
                        },
                    },
                    -- Unresolved faction and non-threshold numeric ID_WOWHEAD must use honest generic fallback
                    {
                        ID = 907,
                        NAME = AttuneLang["C_907"],
                        FACTION = "Both",
                        MIN_LEVEL = 60,
                        STEPS = {
                            { ID_ATTUNE = "907", ID = "10", TYPE = "Rep", LOCATION = "1999", ID_WOWHEAD = "12345", FOLLOWS = "0" },
                            { ID_ATTUNE = "907", ID = "90", TYPE = "End", ID_WOWHEAD = "0", FOLLOWS = "10" },
                        },
                    },
                },
            }
        """.trimIndent()

        val zipBytes = buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to toc,
                "Attune/Locales/enUS.lua" to enUs,
                "Attune/AttuneData.lua" to dataLua
            )
        )
        val result = AttuneZipImporter.importFromBytes(zipBytes, sourceFileName = "Attune-Forever-16001-52.zip")
        assertTrue("Expected import success, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg

        assertEquals(7, pkg.chainCount)
        assertEquals(0, pkg.totalSkippedChainCount)
        assertTrue(pkg.skippedChainBreakdown.isEmpty())
        assertTrue(pkg.warnings.isEmpty())

        val byId = pkg.allChains.associateBy { it.chainId }

        // 1. Chain 80, step 80: LOCATION="749", ID_WOWHEAD="9000" -> Reach Honored with Hydraxian Waterlords
        val aqual80 = byId.getValue("80").steps.first { it.stepKey == "80-80" }
        assertEquals(AttuneStepKind.REP, aqual80.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, aqual80.refType)
        assertEquals(749, aqual80.refId)
        assertNull("Numeric faction LOCATION must not leak into zoneName", aqual80.zoneName)
        assertNull("Numeric faction LOCATION must not leak into giverHint", aqual80.giverHint)
        assertEquals("Reach Honored with Hydraxian Waterlords", aqual80.questTitle)
        assertEquals("Reach Honored with Hydraxian Waterlords", aqual80.actionSummary)
        assertFalse("Must never interpret threshold 9000 as Faction #9000", aqual80.actionSummary.contains("Faction #9000"))
        assertFalse("Must never show raw threshold 9000 in title", aqual80.questTitle.contains("9000"))

        // 2. Chain 100, step 80: LOCATION="910", ID_WOWHEAD="0", OFFSET=42000 -> Reach Neutral with Brood of Nozdormu
        val scepter80 = byId.getValue("100").steps.first { it.stepKey == "100-80" }
        assertEquals(AttuneStepKind.REP, scepter80.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, scepter80.refType)
        assertEquals(910, scepter80.refId)
        assertNull(scepter80.zoneName)
        assertNull(scepter80.giverHint)
        assertEquals("Reach Neutral with Brood of Nozdormu", scepter80.actionSummary)
        assertFalse("OFFSET=42000 must not be confused with Exalted", scepter80.actionSummary.contains("Exalted", ignoreCase = true))

        // 3. Chain 405, step 780: LOCATION="576", ID_WOWHEAD="0", OFFSET=3000 -> Reach Neutral with Timbermaw Hold
        val timbermaw780 = byId.getValue("405").steps.first { it.stepKey == "405-780" }
        assertEquals(AttuneStepKind.REP, timbermaw780.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, timbermaw780.refType)
        assertEquals(576, timbermaw780.refId)
        assertNull(timbermaw780.zoneName)
        assertNull(timbermaw780.giverHint)
        assertEquals("Reach Neutral with Timbermaw Hold", timbermaw780.actionSummary)
        assertFalse("OFFSET=3000 must not be confused with Friendly", timbermaw780.actionSummary.contains("Friendly", ignoreCase = true))

        // 4. Chain 406, step 825: LOCATION="576", ID_WOWHEAD="0", OFFSET=3000 -> Reach Neutral with Timbermaw Hold
        val timbermaw825 = byId.getValue("406").steps.first { it.stepKey == "406-825" }
        assertEquals(AttuneStepKind.REP, timbermaw825.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, timbermaw825.refType)
        assertEquals(576, timbermaw825.refId)
        assertNull(timbermaw825.zoneName)
        assertNull(timbermaw825.giverHint)
        assertEquals("Reach Neutral with Timbermaw Hold", timbermaw825.actionSummary)

        // Legacy explicit FACTION_ID + LEVEL=6 continues to work without poisoning chain maxLevel
        val blackmawChain = byId.getValue("904")
        val blackmawRep = blackmawChain.steps.first { it.stepKey == "904-10" }
        assertEquals(1520, blackmawRep.refId)
        assertEquals("Reach Honored with Blackmaw Clan", blackmawRep.actionSummary)
        assertEquals(58, blackmawChain.minLevel)
        assertTrue(blackmawChain.maxLevel == null || blackmawChain.maxLevel!! >= 58)

        // Honest fallbacks: never emit "Faction #9000" or numeric IDs when faction/standing cannot be resolved
        val unknownFactionRep = byId.getValue("906").steps.first { it.stepKey == "906-10" }
        assertEquals("Reach Honored reputation", unknownFactionRep.actionSummary)
        assertFalse(unknownFactionRep.actionSummary.contains("Faction #"))
        assertFalse(unknownFactionRep.actionSummary.contains("9000"))

        val unresolvedRep = byId.getValue("907").steps.first { it.stepKey == "907-10" }
        assertEquals("Reach required reputation", unresolvedRep.actionSummary)
        assertFalse(unresolvedRep.actionSummary.contains("12345"))
        assertFalse(unresolvedRep.actionSummary.contains("1999"))

        // Persistence round-trip preserves corrected REP metadata
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_attune_rep_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkg)
        val reloaded = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(reloaded)
        val reloadedAqual80 = reloaded!!.allChains.first { it.chainId == "80" }.steps.first { it.stepKey == "80-80" }
        assertEquals(AttuneStepKind.REP, reloadedAqual80.stepKind)
        assertEquals(AttuneStepRefType.REPUTATION, reloadedAqual80.refType)
        assertEquals(749, reloadedAqual80.refId)
        assertNull(reloadedAqual80.zoneName)
        assertNull(reloadedAqual80.giverHint)
        assertEquals("Reach Honored with Hydraxian Waterlords", reloadedAqual80.actionSummary)

        // Re-importing the exact same 16001-52 ZIP over a previously broken package detects the
        // corrected refId & summary and preserves synced progress, skipped chains, and linked files.
        val brokenOldAqual = pkg.allChains.first { it.chainId == "80" }.let { chain ->
            chain.copy(
                steps = chain.steps.map { step ->
                    if (step.stepKey == "80-80") {
                        step.copy(
                            refId = 9000,
                            questTitle = "Reach Honored with Faction #9000",
                            actionSummary = "Reach Honored with Faction #9000",
                            zoneName = "749",
                            giverHint = "749"
                        )
                    } else {
                        step
                    }
                }
            )
        }
        val oldBrokenPkg = pkg.copy(
            chains = pkg.allChains.map { if (it.chainId == "80") brokenOldAqual else it }
        )
        val reimportDiff = AttunePackageDiff.compute(oldBrokenPkg, pkg)
        assertTrue("Re-importing same 16001-52 ZIP should surface corrected Rep definition diff", reimportDiff.hasDefinitionChanges)
        assertTrue(reimportDiff.stepChanges.any { it.stepKey == "80-80" && it.summary.contains("9000 → 749") })

        // Planner evaluation: pending vs. completed Rep step using verified Attune.lua progress
        val surveySec = 1_700_000_000L
        val nowMs = (surveySec + 1_800L) * 1000L
        val hero60 = sampleShaman(level = 60)
        val pendingSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                doneEntries = emptyList(),
                nextEntries = listOf("80-80", "80-85"),
                attunedPct = 0
            )
        ).toSnapshot(syncedAtMs = nowMs)

        val pendingEval = AttuneCampfirePlanner.evaluate(
            snapshot = pendingSnapshot,
            character = hero60,
            chainDefinition = byId.getValue("80"),
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable when Rep step is pending, got $pendingEval", pendingEval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val pendingAvail = pendingEval as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals("80-80", pendingAvail.nextStep.stepKey)
        assertEquals("Reach Honored with Hydraxian Waterlords", pendingAvail.nextStep.actionSummary)
        assertEquals(AttuneStepState.READY_NEXT, pendingAvail.steps.first { it.step.stepKey == "80-80" }.state)
        assertEquals(AttuneStepState.READY_NEXT, pendingAvail.steps.first { it.step.stepKey == "80-85" }.state)
        assertEquals(AttuneStepState.LOCKED_PREREQ, pendingAvail.steps.first { it.step.stepKey == "80-90" }.state)

        val repDoneSnapshot = AttuneLuaParser.parse(
            briefAttuneSavedVariablesLua(
                surveyEpochSec = surveySec,
                doneEntries = listOf("80-80"),
                nextEntries = listOf("80-85", "80-90"),
                attunedPct = 33
            )
        ).toSnapshot(syncedAtMs = nowMs)

        val repDoneEval = AttuneCampfirePlanner.evaluate(
            snapshot = repDoneSnapshot,
            character = hero60,
            chainDefinition = byId.getValue("80"),
            nowMs = nowMs
        )
        assertTrue("Expected VerifiedStepAvailable after Rep step is done, got $repDoneEval", repDoneEval is AttuneCampfireEvaluation.VerifiedStepAvailable)
        val repDoneAvail = repDoneEval as AttuneCampfireEvaluation.VerifiedStepAvailable
        assertEquals(AttuneStepState.DONE, repDoneAvail.steps.first { it.step.stepKey == "80-80" }.state)
        assertEquals(AttuneStepState.READY_NEXT, repDoneAvail.steps.first { it.step.stepKey == "80-90" }.state)
    }

    @Test
    fun importer_resolvesConciseEntityTitlesAndDirections_forAuthenticBrdAndGeneralAddonStructures() {
        // 1. Authentic BRD chain 120, step 60 from official Attune Forever 16001-52 addon
        //    {ID_ATTUNE="120",ID="60",TYPE="Click",STEP=AttuneLang["Shrine of Thaurissan"],
        //     LOCATION=AttuneLang["Blackrock Depths"],ID_WOWHEAD="3",FOLLOWS="50",STAGE="60",MARKER="dungeon"}
        //    Locales/enUS.lua has O1_3 = "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law."
        val toc = """
            ## Interface: 16001, 11403
            ## Title: Attune
            ## Notes: Attunement and progression tracking
            ## Version: 16001-52
            ## Author: Celess
            ## SavedVariables: Attune_DB
            Locales/enUS.lua
            AttuneData.lua
        """.trimIndent()

        val enUs = """
            AttuneLang = {}
            AttuneLang["Shrine of Thaurissan"] = "Shrine of Thaurissan"
            AttuneLang["Blackrock Depths"] = "Blackrock Depths"
            AttuneLang["Blackrock Mountain"] = "Blackrock Mountain"
            AttuneLang["O1_3"] = "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law."
            AttuneLang["Q1_7622"] = "Dark Iron Legacy"
            AttuneLang["N1_13278"] = "Overmaster Pyron"
            AttuneLang["The True Masters"] = "The True Masters: The Search for Highlord Bolvar Fordragon"
            AttuneLang["Honored with"] = "Honored with"
            AttuneLang["Hydraxian Waterlords"] = "Hydraxian Waterlords"
        """.trimIndent()

        val dataLua = """
            Attune_Data = {}
            Attune_Data.attunes = {
                {
                    ID = "120",
                    NAME = "Blackrock Depths Key",
                    LEVELS = "48-60",
                    FACTION = "Both"
                },
                {
                    ID = "150",
                    NAME = "Onyxia's Lair Pre-Quest",
                    LEVELS = "54-60",
                    FACTION = "Alliance"
                },
                {
                    ID = "80",
                    NAME = "Aqual Quintessence",
                    LEVELS = "55-60",
                    FACTION = "Both"
                }
            }
            Attune_Data.steps = {
                -- 1. BRD 120-60 authentic addon structure
                { ID_ATTUNE = "120", ID = "10", TYPE = "Level", ID_WOWHEAD = "48", FOLLOWS = "0" },
                { ID_ATTUNE = "120", ID = "50", TYPE = "Kill", STEP = AttuneLang["N1_13278"], ID_WOWHEAD = "13278", LOCATION = AttuneLang["Blackrock Depths"], FOLLOWS = "10" },
                { ID_ATTUNE = "120", ID = "60", TYPE = "Click", STEP = AttuneLang["Shrine of Thaurissan"], LOCATION = AttuneLang["Blackrock Depths"], ID_WOWHEAD = "3", FOLLOWS = "50", STAGE = "60", MARKER = "dungeon" },
                { ID_ATTUNE = "120", ID = "70", TYPE = "End", FOLLOWS = "60" },

                -- 2. Empty/omitted STEP resolves entity via quest/NPC lookup
                { ID_ATTUNE = "150", ID = "10", TYPE = "Quest", ID_WOWHEAD = "7622", FOLLOWS = "0" },
                -- 3. Legitimate long quest name (>= 45 chars) is not truncated
                { ID_ATTUNE = "150", ID = "20", TYPE = "Quest", STEP = AttuneLang["The True Masters"], ID_WOWHEAD = "7623", FOLLOWS = "10" },
                -- 4. Action verb deduplication: raw text starting with action verbs
                { ID_ATTUNE = "150", ID = "30", TYPE = "Interact", STEP = "Talk to Marshal Windsor", ID_WOWHEAD = "9016", LOCATION = AttuneLang["Blackrock Depths"], FOLLOWS = "20" },
                { ID_ATTUNE = "150", ID = "40", TYPE = "End", FOLLOWS = "30" },

                -- 5. Localized requirements: Level and Reputation
                { ID_ATTUNE = "80", ID = "10", TYPE = "Level", ID_WOWHEAD = "60", FOLLOWS = "0" },
                { ID_ATTUNE = "80", ID = "80", TYPE = "Rep", STEP = AttuneLang["Honored with"] .. " " .. AttuneLang["Hydraxian Waterlords"], LOCATION = "749", ID_WOWHEAD = "9000", FOLLOWS = "10", STAGE = "60" },
                -- 6. Missing localization key fallback
                { ID_ATTUNE = "80", ID = "85", TYPE = "Click", STEP = AttuneLang["UNLOCALIZED_OBJECT_KEY"], ID_WOWHEAD = "999", FOLLOWS = "80" },
                { ID_ATTUNE = "80", ID = "90", TYPE = "End", FOLLOWS = "85" }
            }
        """.trimIndent()

        val zipBytes = buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to toc,
                "Attune/Locales/enUS.lua" to enUs,
                "Attune/AttuneData.lua" to dataLua
            )
        )

        val result = AttuneZipImporter.importFromBytes(zipBytes, "Attune-Forever-v16001-52.zip")
        assertTrue("Expected authentic structure to import cleanly, got $result", result is AttuneZipImportResult.Success)
        val pkg = (result as AttuneZipImportResult.Success).pkg
        val byId = pkg.allChains.associateBy { it.chainId }

        // 1. BRD 120-60: Title is concise entity name, not direction string; directions preserved; no redundant zone
        val brd = byId.getValue("120")
        val brdStep60 = brd.steps.first { it.stepKey == "120-60" }
        assertEquals("Shrine of Thaurissan", brdStep60.questTitle)
        assertEquals("Interact with the Shrine of Thaurissan", brdStep60.actionSummary)
        assertEquals("Blackrock Depths", brdStep60.zoneName)
        assertEquals(
            "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law.",
            brdStep60.directions
        )
        assertFalse(
            "Action summary must not repeat location",
            brdStep60.actionSummary.contains("Blackrock Depths")
        )
        assertFalse(
            "Quest title must not be overwritten by direction text",
            brdStep60.questTitle.contains("corridor", ignoreCase = true)
        )

        // 2. Empty/omitted STEP resolves concise title via lookup
        val ony = byId.getValue("150")
        val onyStep10 = ony.steps.first { it.stepKey == "150-10" }
        assertEquals("Dark Iron Legacy", onyStep10.questTitle)
        assertEquals("Complete Dark Iron Legacy", onyStep10.actionSummary)
        assertFalse(
            "Must not append raw database IDs like (quest 7622)",
            onyStep10.actionSummary.contains("(quest")
        )

        // 3. Legitimate long quest name (>= 45 chars) is not truncated or clobbered
        val onyStep20 = ony.steps.first { it.stepKey == "150-20" }
        assertEquals(
            "The True Masters: The Search for Highlord Bolvar Fordragon",
            onyStep20.questTitle
        )
        assertEquals(
            "Complete The True Masters: The Search for Highlord Bolvar Fordragon",
            onyStep20.actionSummary
        )

        // 4. Action verb deduplication: "Talk to Marshal Windsor" must not become "Talk to Talk to..."
        val onyStep30 = ony.steps.first { it.stepKey == "150-30" }
        assertEquals("Marshal Windsor", onyStep30.questTitle)
        assertEquals("Talk to Marshal Windsor", onyStep30.actionSummary)
        assertFalse(
            "Must never duplicate action prefix",
            onyStep30.actionSummary.contains("Talk to Talk to", ignoreCase = true) ||
                onyStep30.actionSummary.contains("Talk to Speak with", ignoreCase = true)
        )

        // 5. Localized requirements: Level and Reputation
        val aqual = byId.getValue("80")
        val aqualStep10 = aqual.steps.first { it.stepKey == "80-10" }
        assertEquals("Reach level 60", aqualStep10.questTitle)
        assertEquals("Reach level 60", aqualStep10.actionSummary)

        val aqualStep80 = aqual.steps.first { it.stepKey == "80-80" }
        assertEquals("Reach Honored with Hydraxian Waterlords", aqualStep80.questTitle)
        assertEquals("Reach Honored with Hydraxian Waterlords", aqualStep80.actionSummary)
        assertEquals(749, aqualStep80.refId)
        assertEquals(AttuneStepRefType.REPUTATION, aqualStep80.refType)

        // 6. Missing localization key falls back safely without raw Lua expression or crash
        val aqualStep85 = aqual.steps.first { it.stepKey == "80-85" }
        assertEquals("UNLOCALIZED_OBJECT_KEY", aqualStep85.questTitle)
        assertEquals("Interact with the UNLOCALIZED_OBJECT_KEY", aqualStep85.actionSummary)
        assertFalse(
            "Must not expose raw Lua syntax",
            aqualStep85.questTitle.contains("AttuneLang") || aqualStep85.actionSummary.contains("AttuneLang")
        )

        // 7. Persistence round-trip preserves directions and concise titles
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_attune_titles_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)
        store.saveAttunePackage(pkg)

        val reloaded = SharedPreferencesPersonalStore(context, prefsName).state.value.attunePackage
        assertNotNull(reloaded)
        val reloadedStep60 = reloaded!!.allChains.first { it.chainId == "120" }.steps.first { it.stepKey == "120-60" }
        assertEquals("Shrine of Thaurissan", reloadedStep60.questTitle)
        assertEquals("Interact with the Shrine of Thaurissan", reloadedStep60.actionSummary)
        assertEquals(
            "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law.",
            reloadedStep60.directions
        )

        // 8. Re-import diff over broken old package detects corrected title, action, and directions
        val brokenOldBrd = brd.copy(
            steps = brd.steps.map { step ->
                if (step.stepKey == "120-60") {
                    step.copy(
                        questTitle = "The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law.",
                        actionSummary = "Interact with The shrine is located at the end of a corridor that starts from the upper level of the Ring of Law. in Blackrock Depths",
                        directions = null
                    )
                } else {
                    step
                }
            }
        )
        val oldBrokenPkg = pkg.copy(
            chains = pkg.allChains.map { if (it.chainId == "120") brokenOldBrd else it }
        )
        val reimportDiff = AttunePackageDiff.compute(oldBrokenPkg, pkg)
        assertTrue("Re-importing should detect title and direction updates", reimportDiff.hasDefinitionChanges)
        val step60Diff = reimportDiff.stepChanges.firstOrNull { it.stepKey == "120-60" }
        assertNotNull(step60Diff)
        assertTrue(
            "Diff must mention corrected title",
            step60Diff!!.summary.contains("title") && step60Diff.summary.contains("Shrine of Thaurissan")
        )
        assertTrue(
            "Diff must mention directions updated",
            step60Diff.summary.contains("directions updated")
        )
    }
}


