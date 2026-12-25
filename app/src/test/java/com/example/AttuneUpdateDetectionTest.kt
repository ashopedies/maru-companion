package com.example

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttunePackageDiff
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepDiffKind
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepRefType
import com.example.data.AttuneZipImportResult
import com.example.data.AttuneZipImporter
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesDocumentSnapshot
import com.example.data.SavedVariablesReadResult
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.canonicalAttuneDefinitionsString
import com.example.data.decodeAttunePackageJson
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
import com.example.ui.AttuneImportState
import com.example.ui.MaruViewModel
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class AttuneUpdateDetectionTest {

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
        id: String = "char_sample_shaman",
        name: String = "SampleShaman"
    ) = ForeverCharacter(
        id = id,
        name = name,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 57,
        averageItemLevel = 56,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun briefAttuneLua(
        surveyEpochSec: Long = 1_700_000_000L,
        doneEntries: List<String> = listOf("120-10"),
        nextEntries: List<String> = listOf("120-20")
    ): String {
        val doneLua = doneEntries.joinToString("\n") { """["$it"] = 1,""" }
        val nextLua = nextEntries.joinToString("\n") { """["$it"] = 1,""" }
        return """
            Attune_DB = {
                ["version"] = "16001-52",
                ["toons"] = {
                    ["SampleShaman"] = {
                        ["name"] = "SampleShaman",
                        ["class"] = "SHAMAN",
                        ["faction"] = "Horde",
                        ["level"] = "57",
                        ["owner"] = 1,
                        ["survey"] = $surveyEpochSec,
                        ["version"] = "16001-52",
                        ["attuned"] = { ["120"] = 12 },
                        ["done"] = {
                            $doneLua
                        },
                        ["next"] = {
                            $nextLua
                        },
                    },
                },
            }
        """.trimIndent()
    }

    private fun buildForeverZip(
        version: String = "16001-52",
        interfaceHeader: String = "16001",
        brdChainFirst: Boolean = true,
        extraComment: String = "",
        extraWhitespace: String = "",
        brdLevels: String = "48-60",
        brdGroup: String = "Dungeon",
        step12020Note: String = "Speak with Franclorn while dead.",
        extraBrdStepLua: String = "",
        includeExtraChain130: Boolean = false
    ): ByteArray {
        val toc = """
            ## Interface: $interfaceHeader
            ## Title: |cFF00FF00Attune|r
            ## Author: Cixi
            ## Version: $version
            ## SavedVariables: Attune_DB
            Locales\enUS.lua
            AttuneData.lua
            AttuneQuestGivers.lua
        """.trimIndent()

        val enUs = """
            local Lang = {}
            Lang["C_120"] = "Blackrock Depths Key"
            Lang["C_130"] = "Molten Core Attunement"
            Lang["N1_8888"] = "Franclorn Forgewright"
            Lang["Q1_3801"] = "Dark Iron Legacy"
            Lang["Q1_7848"] = "Attunement to the Core"
        """.trimIndent()

        val chain120 = """
            {
                ID = "120",
                NAME = Lang["C_120"] or "Blackrock Depths Key",
                GROUP = "$brdGroup",
                LEVELS = "$brdLevels",
                FACTION = "Both",
            }
        """.trimIndent()

        val chain130 = """
            {
                ID = "130",
                NAME = Lang["C_130"] or "Molten Core Attunement",
                GROUP = "Raid",
                LEVELS = "55-60",
                FACTION = "Both",
            }
        """.trimIndent()

        val chainsBlock = when {
            includeExtraChain130 && brdChainFirst -> "$chain120,\n$chain130,"
            includeExtraChain130 && !brdChainFirst -> "$chain130,\n$chain120,"
            else -> "$chain120,"
        }

        val extraChain130Steps = if (includeExtraChain130) {
            """
                { ID = "130-10", ATTUNE = "130", ACTION = "Level", LEVEL = 55 },
                { ID = "130-20", ATTUNE = "130", ACTION = "Quest", QUEST = 7848, ZONE = "Blackrock Mountain", PREREQ = "130-10" },
                { ID = "130-30", ATTUNE = "130", ACTION = "End", PREREQ = "130-20" },
            """.trimIndent()
        } else {
            ""
        }

        val dataLua = """
            $extraComment
            Attune_Data = {
                attunes = {
                    $extraWhitespace
                    $chainsBlock
                },
                steps = {
                    { ID = "120-10", ATTUNE = "120", ACTION = "Level", LEVEL = 48 },
                    { ID = "120-20", ATTUNE = "120", ACTION = "Interact", NPC = 8888, ZONE = "Blackrock Mountain", PREREQ = "120-10", NOTE = "$step12020Note" },
                    { ID = "120-30", ATTUNE = "120", ACTION = "Quest", QUEST = 3801, ZONE = "Blackrock Mountain", PREREQ = "120-20" },
                    $extraBrdStepLua
                    { ID = "120-70", ATTUNE = "120", ACTION = "End", PREREQ = "120-30" },
                    $extraChain130Steps
                },
            }
        """.trimIndent()

        val questGivers = """
            Attune_QuestGivers = {
                [3801] = { NAME = "Franclorn Forgewright", ZONE = "Blackrock Mountain" },
                [7848] = { NAME = "Lothos Riftwaker", ZONE = "Blackrock Mountain" },
            }
        """.trimIndent()

        return buildZipBytes(
            linkedMapOf(
                "Attune/Attune.toc" to toc,
                "Attune/Locales/enUS.lua" to enUs,
                "Attune/AttuneData.lua" to dataLua,
                "Attune/AttuneQuestGivers.lua" to questGivers
            )
        )
    }

    private fun baseStep(
        stepKey: String = "120-20",
        questTitle: String = "Franclorn Forgewright",
        actionSummary: String = "Talk to Franclorn Forgewright",
        minLevel: Int = 48,
        questId: Int? = 3801,
        giverHint: String? = "Franclorn Forgewright",
        factionGate: WowFaction? = null,
        prerequisiteStepKeys: List<String> = listOf("120-10"),
        stepKind: AttuneStepKind? = AttuneStepKind.INTERACT,
        refType: AttuneStepRefType? = AttuneStepRefType.NPC,
        refId: Int? = 8888,
        zoneName: String? = "Blackrock Mountain",
        classGate: WowClass? = null,
        allowedClasses: Set<WowClass> = emptySet(),
        directions: String? = "Die inside Blackrock Mountain and speak with the ghost."
    ) = AttuneStepDefinition(
        stepKey = stepKey,
        questTitle = questTitle,
        actionSummary = actionSummary,
        minLevel = minLevel,
        questId = questId,
        giverHint = giverHint,
        factionGate = factionGate,
        prerequisiteStepKeys = prerequisiteStepKeys,
        stepKind = stepKind,
        refType = refType,
        refId = refId,
        zoneName = zoneName,
        classGate = classGate,
        allowedClasses = allowedClasses,
        directions = directions
    )

    private fun baseChain(
        chainId: String = "120",
        chainName: String = "Blackrock Depths Key",
        minLevel: Int = 48,
        maxLevel: Int? = 60,
        recommendedMinLevel: Int? = 50,
        recommendedMaxLevel: Int? = 58,
        groupName: String? = "Dungeon",
        factionGate: WowFaction? = null,
        classGate: WowClass? = null,
        allowedClasses: Set<WowClass> = emptySet(),
        verifiedSource: String = "Attune Forever v16001-52",
        steps: List<AttuneStepDefinition> = listOf(
            baseStep(
                stepKey = "120-10",
                questTitle = "Level 48",
                actionSummary = "Reach level 48",
                questId = null,
                giverHint = null,
                prerequisiteStepKeys = emptyList(),
                stepKind = AttuneStepKind.LEVEL,
                refType = AttuneStepRefType.LEVEL,
                refId = 48,
                zoneName = null,
                directions = null
            ),
            baseStep(),
            baseStep(
                stepKey = "120-70",
                questTitle = "Attuned",
                actionSummary = "Attunement complete",
                questId = null,
                giverHint = null,
                prerequisiteStepKeys = listOf("120-20"),
                stepKind = AttuneStepKind.END,
                refType = AttuneStepRefType.TERMINAL,
                refId = null,
                zoneName = null,
                directions = null
            )
        )
    ) = AttuneChainDefinition(
        chainId = chainId,
        chainName = chainName,
        minLevel = minLevel,
        factionGate = factionGate,
        verifiedSource = verifiedSource,
        steps = steps,
        classGate = classGate,
        allowedClasses = allowedClasses,
        maxLevel = maxLevel,
        groupName = groupName,
        recommendedMinLevel = recommendedMinLevel,
        recommendedMaxLevel = recommendedMaxLevel
    )

    private fun pkg(
        version: String = "16001-52",
        chains: List<AttuneChainDefinition> = listOf(baseChain()),
        sourceFileName: String = "Attune-$version.zip",
        importedAtMs: Long = 1_700_000_000_000L
    ): AttuneDefinitionPackage = AttuneDefinitionPackage(
        addonVersion = version,
        interfaceVersions = listOf("16001"),
        sourceFileName = sourceFileName,
        importedAtMs = importedAtMs,
        contentHash = sha256Hex(canonicalAttuneDefinitionsString(chains)),
        chain = chains.first(),
        chains = chains
    )

    @Test
    fun identicalZipImportedTwice_producesIdenticalHash_quietConfirmation_andSkipsOverwrite() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            var nowMs = 1_700_000_000_000L
            val store = InMemoryPersonalStore()
            val hero = sampleShaman()
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            val zip = buildForeverZip(version = "16001-52")
            vm.previewAttuneZipImport(zip, "Attune-Forever-first.zip")
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            val initialSaved = store.state.value.attunePackage
            assertNotNull(initialSaved)
            assertEquals(1_700_000_000_000L, initialSaved!!.importedAtMs)
            assertEquals("Attune-Forever-first.zip", initialSaved.sourceFileName)

            // Reimport exact same ZIP later with a different filename and timestamp
            nowMs = 1_700_000_500_000L
            vm.previewAttuneZipImport(zip, "Attune-Forever-duplicate(1).zip")
            advanceUntilIdle()

            val pending = vm.uiState.value.pendingAttuneImport
            assertNotNull(pending)
            assertEquals(initialSaved.contentHash, pending!!.incomingPackage.contentHash)
            assertTrue(pending.diff.isIdenticalReimport)
            assertFalse(pending.diff.hasDefinitionChanges)
            assertFalse(pending.diff.versionChanged)

            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            // Stored package was not unnecessarily overwritten
            val afterSaved = store.state.value.attunePackage
            assertEquals(initialSaved, afterSaved)
            val state = vm.uiState.value.attuneImportState
            assertTrue(state is AttuneImportState.Success)
            assertTrue((state as AttuneImportState.Success).summary.contains("already up to date", ignoreCase = true))

            collectJob.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun sameVersionWithCorrectedDefinitions_isDetectedAndAllowsReimport() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            var nowMs = 1_700_000_000_000L
            val store = InMemoryPersonalStore()
            val hero = sampleShaman()
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero), hero.id),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            vm.previewAttuneZipImport(
                buildForeverZip(version = "16001-52", step12020Note = "Old vague hint."),
                "Attune-16001-52.zip"
            )
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()
            val firstHash = store.state.value.attunePackage!!.contentHash

            nowMs = 1_700_000_900_000L
            vm.previewAttuneZipImport(
                buildForeverZip(version = "16001-52", step12020Note = "Use the corridor above Ring of Law."),
                "Attune-16001-52-fixed.zip"
            )
            advanceUntilIdle()

            val pending = vm.uiState.value.pendingAttuneImport
            assertNotNull(pending)
            val diff = pending!!.diff
            assertTrue(diff.isSameVersionReimport)
            assertTrue(diff.hasDefinitionChanges)
            assertFalse(diff.isIdenticalReimport)
            assertFalse(diff.versionChanged)
            assertNotEquals(firstHash, pending.incomingPackage.contentHash)
            assertEquals("1 dungeon definition improved", diff.compactCountsSummary)

            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            assertEquals(
                "Use the corridor above Ring of Law.",
                store.state.value.attunePackage?.chain?.steps?.first { it.stepKey == "120-20" }?.directions
            )
            assertEquals(1_700_000_900_000L, store.state.value.attunePackage?.importedAtMs)

            collectJob.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun newVersionWithIdenticalGameplayDefinitions_hasSameHashAndNoDefinitionChanges() {
        val v52 = AttuneZipImporter.importFromBytes(
            buildForeverZip(
                version = "16001-52",
                includeExtraChain130 = true,
                brdChainFirst = true,
                extraComment = "-- release notes header",
                extraWhitespace = ""
            ),
            sourceFileName = "Attune-16001-52.zip",
            importedAtMs = 100L
        ) as AttuneZipImportResult.Success

        val v53 = AttuneZipImporter.importFromBytes(
            buildForeverZip(
                version = "16001-53",
                includeExtraChain130 = true,
                brdChainFirst = false,
                extraComment = "--[[ reformatted Lua comments\n     and different chain order ]]",
                extraWhitespace = "\n    \n"
            ),
            sourceFileName = "Attune-16001-53-renamed.zip",
            importedAtMs = 999_999L
        ) as AttuneZipImportResult.Success

        assertEquals(v52.pkg.contentHash, v53.pkg.contentHash)

        val diff = AttunePackageDiff.compute(v52.pkg, v53.pkg)
        assertTrue(diff.versionChanged)
        assertFalse(diff.hasDefinitionChanges)
        assertFalse(diff.isIdenticalReimport)
        assertEquals("", diff.compactCountsSummary)
        assertTrue(diff.chainChanges.isEmpty())
        assertTrue(diff.stepChanges.isEmpty())
    }

    @Test
    fun chainMetadataChanges_recommendedMaxLevel_and_groupName_areDetectedAndChangeHash() {
        val base = pkg()

        val recMaxChanged = pkg(chains = listOf(baseChain(recommendedMaxLevel = 60)))
        val recDiff = AttunePackageDiff.compute(base, recMaxChanged)
        assertTrue(recDiff.hasDefinitionChanges)
        assertEquals(1, recDiff.updatedChainCount)
        assertNotEquals(base.contentHash, recMaxChanged.contentHash)
        assertTrue(recDiff.chainChanges.single().summary.contains("recommended"))
        assertTrue(recDiff.chainChanges.single().summary.contains("Lv 50–60"))

        val groupChanged = pkg(chains = listOf(baseChain(groupName = "Raid Attunement")))
        val groupDiff = AttunePackageDiff.compute(base, groupChanged)
        assertTrue(groupDiff.hasDefinitionChanges)
        assertEquals(1, groupDiff.updatedChainCount)
        assertNotEquals(base.contentHash, groupChanged.contentHash)
        assertTrue(groupDiff.chainChanges.single().summary.contains("category"))
        assertTrue(groupDiff.chainChanges.single().summary.contains("Raid Attunement"))
    }

    @Test
    fun stepDirections_giver_zone_and_refTypeChanges_areDetectedAndChangeHash() {
        val base = pkg()

        val directionsChanged = pkg(
            chains = listOf(
                baseChain(
                    steps = listOf(
                        baseStep(
                            stepKey = "120-10", questTitle = "Level 48", actionSummary = "Reach level 48",
                            questId = null, giverHint = null, prerequisiteStepKeys = emptyList(),
                            stepKind = AttuneStepKind.LEVEL, refType = AttuneStepRefType.LEVEL, refId = 48,
                            zoneName = null, directions = null
                        ),
                        baseStep(directions = "Go west from the Ring of Law corridor."),
                        baseStep(
                            stepKey = "120-70", questTitle = "Attuned", actionSummary = "Attunement complete",
                            questId = null, giverHint = null, prerequisiteStepKeys = listOf("120-20"),
                            stepKind = AttuneStepKind.END, refType = AttuneStepRefType.TERMINAL, refId = null,
                            zoneName = null, directions = null
                        )
                    )
                )
            )
        )
        val dirDiff = AttunePackageDiff.compute(base, directionsChanged)
        assertTrue(dirDiff.hasDefinitionChanges)
        assertNotEquals(base.contentHash, directionsChanged.contentHash)
        assertEquals(1, dirDiff.stepChanges.size)
        assertTrue(dirDiff.stepChanges.single().summary.contains("directions updated"))

        // Same numeric refId (8888), different refType (NPC -> REPUTATION) + giver + zone
        val repChanged = pkg(
            chains = listOf(
                baseChain(
                    steps = listOf(
                        baseStep(
                            stepKey = "120-10", questTitle = "Level 48", actionSummary = "Reach level 48",
                            questId = null, giverHint = null, prerequisiteStepKeys = emptyList(),
                            stepKind = AttuneStepKind.LEVEL, refType = AttuneStepRefType.LEVEL, refId = 48,
                            zoneName = null, directions = null
                        ),
                        baseStep(
                            stepKind = AttuneStepKind.REP,
                            refType = AttuneStepRefType.REPUTATION,
                            refId = 8888,
                            giverHint = "Quartermaster",
                            zoneName = "Blackrock Depths"
                        ),
                        baseStep(
                            stepKey = "120-70", questTitle = "Attuned", actionSummary = "Attunement complete",
                            questId = null, giverHint = null, prerequisiteStepKeys = listOf("120-20"),
                            stepKind = AttuneStepKind.END, refType = AttuneStepRefType.TERMINAL, refId = null,
                            zoneName = null, directions = null
                        )
                    )
                )
            )
        )
        val repDiff = AttunePackageDiff.compute(base, repChanged)
        assertTrue(repDiff.hasDefinitionChanges)
        assertNotEquals(base.contentHash, repChanged.contentHash)
        val summary = repDiff.stepChanges.single().summary
        assertTrue(summary.contains("reputation #8888"))
        assertTrue(summary.contains("giver"))
        assertTrue(summary.contains("location"))
    }

    @Test
    fun factionAndClassRestrictions_areDetected_andUnorderedClassSetReorderingIsNoOp() {
        val base = pkg(
            chains = listOf(
                baseChain(
                    allowedClasses = linkedSetOf(WowClass.PRIEST, WowClass.SHAMAN)
                )
            )
        )

        val reorderedClasses = pkg(
            chains = listOf(
                baseChain(
                    allowedClasses = linkedSetOf(WowClass.SHAMAN, WowClass.PRIEST)
                )
            )
        )
        assertEquals(base.contentHash, reorderedClasses.contentHash)
        assertFalse(AttunePackageDiff.compute(base, reorderedClasses).hasDefinitionChanges)

        val factionChanged = pkg(
            chains = listOf(
                baseChain(
                    factionGate = WowFaction.HORDE,
                    allowedClasses = linkedSetOf(WowClass.PRIEST, WowClass.SHAMAN)
                )
            )
        )
        val fDiff = AttunePackageDiff.compute(base, factionChanged)
        assertTrue(fDiff.hasDefinitionChanges)
        assertNotEquals(base.contentHash, factionChanged.contentHash)
        assertTrue(fDiff.chainChanges.single().summary.contains("faction"))

        val stepClassChanged = pkg(
            chains = listOf(
                baseChain(
                    allowedClasses = linkedSetOf(WowClass.PRIEST, WowClass.SHAMAN),
                    steps = listOf(
                        baseStep(
                            stepKey = "120-10", questTitle = "Level 48", actionSummary = "Reach level 48",
                            questId = null, giverHint = null, prerequisiteStepKeys = emptyList(),
                            stepKind = AttuneStepKind.LEVEL, refType = AttuneStepRefType.LEVEL, refId = 48,
                            zoneName = null, directions = null
                        ),
                        baseStep(classGate = WowClass.SHAMAN),
                        baseStep(
                            stepKey = "120-70", questTitle = "Attuned", actionSummary = "Attunement complete",
                            questId = null, giverHint = null, prerequisiteStepKeys = listOf("120-20"),
                            stepKind = AttuneStepKind.END, refType = AttuneStepRefType.TERMINAL, refId = null,
                            zoneName = null, directions = null
                        )
                    )
                )
            )
        )
        val cDiff = AttunePackageDiff.compute(base, stepClassChanged)
        assertTrue(cDiff.hasDefinitionChanges)
        assertNotEquals(base.contentHash, stepClassChanged.contentHash)
        assertTrue(cDiff.stepChanges.single().summary.contains("classes"))
    }

    @Test
    fun prerequisiteChanges_detectRealEdits_ignoreSetReordering_andDetectStepOrderChange() {
        val stepA = baseStep(
            stepKey = "120-10", questTitle = "Level 48", actionSummary = "Reach level 48",
            questId = null, giverHint = null, prerequisiteStepKeys = emptyList(),
            stepKind = AttuneStepKind.LEVEL, refType = AttuneStepRefType.LEVEL, refId = 48,
            zoneName = null, directions = null
        )
        val stepB = baseStep(stepKey = "120-15", prerequisiteStepKeys = listOf("120-10"), actionSummary = "Side prep")
        val stepC = baseStep(stepKey = "120-20", prerequisiteStepKeys = listOf("120-10", "120-15"))
        val end = baseStep(
            stepKey = "120-70", questTitle = "Attuned", actionSummary = "Attunement complete",
            questId = null, giverHint = null, prerequisiteStepKeys = listOf("120-20"),
            stepKind = AttuneStepKind.END, refType = AttuneStepRefType.TERMINAL, refId = null,
            zoneName = null, directions = null
        )

        val base = pkg(chains = listOf(baseChain(steps = listOf(stepA, stepB, stepC, end))))

        // Reordered prerequisite list is semantically identical
        val reorderedPrereqs = pkg(
            chains = listOf(
                baseChain(
                    steps = listOf(
                        stepA,
                        stepB,
                        stepC.copy(prerequisiteStepKeys = listOf("120-15", "120-10")),
                        end
                    )
                )
            )
        )
        assertEquals(base.contentHash, reorderedPrereqs.contentHash)
        assertFalse(AttunePackageDiff.compute(base, reorderedPrereqs).hasDefinitionChanges)

        // Real prerequisite change is detected
        val changedPrereq = pkg(
            chains = listOf(
                baseChain(
                    steps = listOf(
                        stepA,
                        stepB,
                        stepC.copy(prerequisiteStepKeys = listOf("120-15")),
                        end
                    )
                )
            )
        )
        assertNotEquals(base.contentHash, changedPrereq.contentHash)
        val prereqDiff = AttunePackageDiff.compute(base, changedPrereq)
        assertTrue(prereqDiff.hasDefinitionChanges)
        assertTrue(prereqDiff.stepChanges.single().summary.contains("prereq"))

        // Reordering steps within the chain IS detected
        val reorderedSteps = pkg(chains = listOf(baseChain(steps = listOf(stepA, stepC, stepB, end))))
        assertNotEquals(base.contentHash, reorderedSteps.contentHash)
        val orderDiff = AttunePackageDiff.compute(base, reorderedSteps)
        assertTrue(orderDiff.hasDefinitionChanges)
        assertEquals(1, orderDiff.updatedChainCount)
        assertTrue(orderDiff.chainChanges.single().summary.contains("step order updated"))
    }

    @Test
    fun addedRemovedAndUpdatedChains_produceConciseSummaryCounts() {
        val brdV1 = baseChain(chainId = "120", chainName = "Blackrock Depths Key")
        val oldRemoved = baseChain(chainId = "125", chainName = "Old Deprecated Chain")
        val brdV2 = baseChain(chainId = "120", chainName = "Blackrock Depths Key", maxLevel = 58)
        val mcAdded = baseChain(chainId = "130", chainName = "Molten Core Attunement")

        val diff = AttunePackageDiff.compute(
            previous = pkg(version = "16001-52", chains = listOf(brdV1, oldRemoved)),
            incoming = pkg(version = "16001-53", chains = listOf(brdV2, mcAdded))
        )

        assertTrue(diff.hasDefinitionChanges)
        assertEquals(listOf("Molten Core Attunement"), diff.addedChainNames)
        assertEquals(listOf("Old Deprecated Chain"), diff.removedChainNames)
        assertEquals(1, diff.updatedChainCount)
        assertEquals("1 new chain · 1 updated · 1 removed", diff.compactCountsSummary)
    }

    @Test
    fun failedImport_preservesWorkingPackage_progress_linkedFiles_andSkippedChains() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "attune_update_detection_preserve_test"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val nowMs = 1_700_000_000_000L
            val surveySec = 1_699_990_000L
            val store = SharedPreferencesPersonalStore(context, prefsName)
            val hero = sampleShaman(id = "char_shaman", name = "SampleShaman")
            val alt = sampleShaman(id = "char_alt", name = "AltPriest").copy(wowClass = WowClass.PRIEST)
            val uriAttune = "content://com.example.docs/Attune.lua"
            val lua = briefAttuneLua(surveyEpochSec = surveySec, doneEntries = listOf("120-10"), nextEntries = listOf("120-20"))
            val reader = FakeDocumentReader(
                displayNamesByUri = mapOf(uriAttune to "Attune.lua"),
                resultsByUri = mutableMapOf(
                    uriAttune to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Attune.lua", 2048L, lua, sha256Hex(lua))
                    )
                )
            )
            val vm = MaruViewModel(
                repository = FakeRepo(listOf(hero, alt), hero.id),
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
            store.skipAttuneChain(hero.id, "120")
            store.skipAttuneChain(alt.id, "130")

            // Import working package v16001-52
            vm.previewAttuneZipImport(buildForeverZip(version = "16001-52"), "Attune-16001-52.zip")
            advanceUntilIdle()
            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            val workingPkg = store.state.value.attunePackage
            val workingLinked = store.state.value.linkedLuaFiles
            val workingSnapshot = store.state.value.attuneSnapshot
            assertNotNull(workingPkg)

            // Failed imports (corrupt bytes and TBC 20400 interface) must not alter anything
            vm.previewAttuneZipImport("not a zip".toByteArray(), "broken.zip")
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportState is AttuneImportState.Error)
            assertEquals(workingPkg, store.state.value.attunePackage)

            vm.previewAttuneZipImport(
                buildForeverZip(version = "20400-1", interfaceHeader = "20400"),
                "Attune-TBC.zip"
            )
            advanceUntilIdle()
            assertTrue(vm.uiState.value.attuneImportState is AttuneImportState.Error)
            assertEquals(workingPkg, store.state.value.attunePackage)

            // Valid update adding a new step (120-25) and new chain (130)
            val extraStep = """{ ID = "120-25", ATTUNE = "120", ACTION = "Click", CLICK = 3, ZONE = "Blackrock Depths", PREREQ = "120-20" },"""
            vm.previewAttuneZipImport(
                buildForeverZip(
                    version = "16001-53",
                    extraBrdStepLua = extraStep,
                    includeExtraChain130 = true
                ),
                "Attune-16001-53.zip"
            )
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.pendingAttuneImport)
            assertEquals(listOf("Molten Core Attunement"), vm.uiState.value.pendingAttuneImport!!.diff.addedChainNames)
            assertEquals(
                listOf("120-25" to AttuneStepDiffKind.ADDED),
                vm.uiState.value.pendingAttuneImport!!.diff.stepChanges.map { it.stepKey to it.changeKind }
            )

            vm.confirmPendingAttuneImport()
            advanceUntilIdle()

            // Verify progress, linked file, survey timestamp, and both characters' skipped chains survive
            assertEquals("16001-53", store.state.value.attunePackage?.addonVersion)
            assertEquals(workingLinked, store.state.value.linkedLuaFiles)
            assertEquals(workingSnapshot, store.state.value.attuneSnapshot)
            assertEquals(surveySec, store.state.value.attuneSnapshot?.toons?.single()?.surveyEpochSec)
            assertEquals(setOf("120"), store.state.value.skippedAttuneChainsFor(hero.id))
            assertEquals(setOf("130"), store.state.value.skippedAttuneChainsFor(alt.id))
            // New quest step 120-25 must NOT be auto-marked completed
            val doneSteps = store.state.value.attuneSnapshot?.toons?.single()?.doneSteps.orEmpty()
            assertFalse("120-25" in doneSteps)
            assertTrue("120-10" in doneSteps)

            collectJob.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun legacyStoredPackageJson_decodesGracefully_andComparesAccuratelyAgainstNewPackage() {
        val legacyJson = """
            {
              "addonVersion": "16001-50",
              "interfaceVersions": ["16001"],
              "author": "Cixi",
              "sourceFileName": "Attune-old.zip",
              "importedAtMs": 1000,
              "contentHash": "legacy-old-hash-format",
              "chain": {
                "chainId": "120",
                "chainName": "Blackrock Depths Key",
                "minLevel": 48,
                "steps": [
                  {
                    "stepKey": "120-10",
                    "questTitle": "Level 48",
                    "actionSummary": "Reach level 48",
                    "minLevel": 48,
                    "prerequisiteStepKeys": []
                  },
                  {
                    "stepKey": "120-20",
                    "questTitle": "Franclorn Forgewright",
                    "actionSummary": "Talk to Franclorn Forgewright",
                    "minLevel": 48,
                    "questId": 3801,
                    "prerequisiteStepKeys": ["120-10"]
                  },
                  {
                    "stepKey": "120-70",
                    "questTitle": "Attuned",
                    "actionSummary": "Attunement complete",
                    "minLevel": 48,
                    "prerequisiteStepKeys": ["120-20"],
                    "stepKind": "END"
                  }
                ]
              }
            }
        """.trimIndent()

        val decoded = decodeAttunePackageJson(legacyJson)
        assertNotNull(decoded)
        assertEquals("16001-50", decoded!!.addonVersion)
        assertNull(decoded.chain.maxLevel)
        assertNull(decoded.chain.recommendedMinLevel)
        assertNull(decoded.chain.recommendedMaxLevel)
        assertNull(decoded.chain.groupName)

        // Compare legacy decoded package with a modern package — must diff semantically, never trust legacy hash
        val modern = pkg(version = "16001-52")
        val diff = AttunePackageDiff.compute(decoded, modern)
        assertTrue(diff.versionChanged)
        assertTrue(diff.hasDefinitionChanges)
        assertTrue(diff.chainChanges.isNotEmpty())
        assertTrue(diff.stepChanges.isNotEmpty())
    }
}
