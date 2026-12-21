package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.InMemoryPersonalStore
import com.example.data.LinkedLuaFile
import com.example.data.MaruRepository
import com.example.data.PersonalLocalState
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesDocumentSnapshot
import com.example.data.SavedVariablesReadResult
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SyncSourceOutcome
import com.example.data.mergePersonalStateIdempotent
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
import com.example.ui.MaruViewModel
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class LinkedLuaSyncTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeRepo(hero: ForeverCharacter) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", hero.id)
        )
        private val chars = MutableStateFlow(listOf(hero))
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

    private class MultiFileFakeReader(
        private val displayNamesByUri: Map<String, String>,
        private val resultsByUri: MutableMap<String, SavedVariablesReadResult>
    ) : SavedVariablesDocumentReader {
        val takenUris = mutableListOf<String>()
        val releasedUris = mutableListOf<String>()

        override fun takePersistableReadPermission(uriString: String): Boolean {
            takenUris += uriString
            return true
        }

        override fun releasePersistableReadPermission(uriString: String) {
            releasedUris += uriString
        }

        override fun resolveDisplayName(uriString: String): String? = displayNamesByUri[uriString]

        override suspend fun readDocument(uriString: String): SavedVariablesReadResult =
            resultsByUri[uriString] ?: SavedVariablesReadResult.Unavailable("Linked file could not be opened.")
    }

    private fun drugHero() = ForeverCharacter(
        id = "char_drug_freeyth",
        name = "Drug Freeyth",
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 62,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun syndicatorLua(): String = """
        SYNDICATOR_DATA = {
            ["Version"] = 2,
            ["Characters"] = {
                ["Drug Freeyth-Freeyth"] = {
                    ["details"] = {
                        ["character"] = "Drug Freeyth",
                        ["realm"] = "Freeyth",
                        ["className"] = "SHAMAN",
                        ["faction"] = "Horde",
                    },
                    ["money"] = 123456,
                    ["bags"] = {
                        {
                            {
                                ["itemID"] = 13463,
                                ["itemCount"] = 12,
                                ["itemLink"] = "|cff1eff00|Hitem:13463:0:0:0:0:0:0:0:60|h[Dreamfoil]|h|r",
                            },
                            {},
                        },
                    },
                    ["characterBank"] = {
                        {
                            {
                                ["itemID"] = 13468,
                                ["itemCount"] = 4,
                                ["itemLink"] = "|cffffffff|Hitem:13468:0:0:0:0:0:0:0:60|h[Black Lotus]|h|r",
                            },
                        },
                    },
                    ["bankTabs"] = {
                        {
                            ["slots"] = {
                                {
                                    ["itemID"] = 13463,
                                    ["itemCount"] = 3,
                                },
                                {},
                            },
                        },
                    },
                    ["mail"] = {
                        {
                            {
                                ["itemID"] = 13463,
                                ["itemCount"] = 5,
                            },
                        },
                    },
                    ["equipped"] = {},
                },
                ["Drug-Freeyth"] = {
                    ["details"] = {
                        ["character"] = "Drug",
                        ["realm"] = "Freeyth",
                        ["className"] = "WARRIOR",
                    },
                    ["money"] = 999999,
                    ["bags"] = {
                        {
                            {
                                ["itemID"] = 13463,
                                ["itemCount"] = 99,
                            },
                        },
                    },
                },
            },
        }
    """.trimIndent()

    private fun trainerSpellsLua(): String = """
        TrainerSpells_Global = {
            ["characters"] = {
                ["Drug Freeyth-Freeyth"] = {
                    ["name"] = "Drug Freeyth",
                    ["realm"] = "Freeyth",
                    ["class"] = "SHAMAN",
                    ["updatedAt"] = 1796600100,
                    ["professions"] = {
                        ["Alchemy"] = {
                            ["skillLevel"] = 300,
                            ["maxSkillLevel"] = 300,
                            ["recipes"] = {
                                [17559] = true,
                            },
                        },
                    },
                },
            },
        }
        TrainerSpells_ProfessionData = {
            ["Alchemy"] = {
                [17559] = {
                    ["name"] = "Elixir of the Mongoose",
                    ["itemID"] = 13452,
                    ["reqSkill"] = 280,
                },
            },
        }
    """.trimIndent()

    @Test
    fun linkedLuaFiles_addDeduplicateUpdateRemove_andStayDeviceLocal() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_linked_lua_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(context, prefsName)

        val uriSyndicator = "content://com.android.providers.downloads/document/101"
        val uriTrainer = "content://com.android.providers.downloads/document/102"

        store.upsertLinkedLuaFiles(
            listOf(
                LinkedLuaFile(uriString = uriSyndicator, displayName = "Syndicator.lua"),
                LinkedLuaFile(uriString = uriSyndicator, displayName = "Syndicator.lua"),
                LinkedLuaFile(uriString = uriTrainer, displayName = "TrainerSpells.lua")
            )
        )
        assertEquals(2, store.state.value.linkedLuaFiles.size)

        store.updateLinkedLuaFile(uriSyndicator) { cur ->
            cur.copy(detectedKind = "Syndicator", lastSyncedAtMs = 1_796_600_500_000L, lastError = null)
        }
        store.updateLinkedLuaFile(uriTrainer) { cur ->
            cur.copy(lastError = "Access expired — re-select file")
        }

        // Reopen SharedPreferencesPersonalStore to verify persistence across restarts
        val reopened = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(2, reopened.state.value.linkedLuaFiles.size)
        val first = reopened.state.value.linkedLuaFiles[0]
        assertEquals("Syndicator.lua", first.displayName)
        assertEquals("Syndicator", first.detectedKind)
        assertEquals(1_796_600_500_000L, first.lastSyncedAtMs)
        assertNull(first.lastError)
        assertEquals("Access expired — re-select file", reopened.state.value.linkedLuaFiles[1].lastError)

        // Device-local isolation: merging incoming personal state from another phone never overwrites URIs
        val remoteState = PersonalLocalState(
            linkedLuaFiles = listOf(
                LinkedLuaFile(uriString = "content://other-phone/doc/999", displayName = "OtherPhone.lua")
            )
        )
        val merged = mergePersonalStateIdempotent(reopened.state.value, remoteState)
        assertEquals(reopened.state.value.linkedLuaFiles, merged.linkedLuaFiles)

        reopened.removeLinkedLuaFile(uriTrainer)
        assertEquals(1, reopened.state.value.linkedLuaFiles.size)
        assertEquals(uriSyndicator, reopened.state.value.linkedLuaFiles.single().uriString)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun syncAllLinkedLuaFiles_routesSupportedFormats_andReportsPartialErrorsGracefully() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            val hero = drugHero()
            val store = InMemoryPersonalStore()
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/drug-freeyth",
                    locale = "en-us",
                    characterId = hero.id,
                    cachedCharacter = hero,
                    lastSuccessfulImportMs = 1_700_000_000_000L
                )
            )

            val uriSyn = "content://drive/doc/syndicator"
            val uriTrn = "content://drive/doc/trainerspells"

            val reader = MultiFileFakeReader(
                displayNamesByUri = mapOf(
                    uriSyn to "Syndicator.lua",
                    uriTrn to "TrainerSpells.lua"
                ),
                resultsByUri = mutableMapOf(
                    uriSyn to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Syndicator.lua", 10_000L, syndicatorLua(), sha256Hex(syndicatorLua()))
                    ),
                    uriTrn to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("TrainerSpells.lua", 20_000L, trainerSpellsLua(), sha256Hex(trainerSpellsLua()))
                    )
                )
            )

            var nowMs = 1_796_601_000_000L
            val vm = MaruViewModel(
                repository = FakeRepo(hero),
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

            val initialResult = vm.linkAndSyncLuaUrisSuspend(listOf(uriSyn, uriTrn))
            advanceUntilIdle()
            assertTrue(initialResult.isSuccess)
            val initialMsg = initialResult.getOrThrow()
            assertTrue("Expected Synced 2/2 summary, got: $initialMsg", initialMsg.startsWith("Synced 2/2 Lua files"))
            assertEquals("Synced 2/2 Lua files", vm.uiState.value.linkedLuaSyncSummary)

            assertEquals(listOf(uriSyn, uriTrn), reader.takenUris)
            val linked = store.state.value.linkedLuaFiles
            assertEquals(2, linked.size)
            assertEquals("Syndicator", linked[0].detectedKind)
            assertEquals("TrainerSpells", linked[1].detectedKind)
            linked.forEach { entry ->
                assertEquals(nowMs, entry.lastSyncedAtMs)
                assertNull(entry.lastError)
            }

            val profile = store.state.value.professionProfiles[hero.id]
            assertNotNull(profile)
            // Strict per-character stock: 12 bags + 3 bankTabs + 5 mail = 20 (never picks up alt "Drug"'s 99)
            assertEquals(20, profile!!.ownedMaterials[13463])
            assertEquals(4, profile.ownedMaterials[13468])
            assertTrue(13452 in profile.knownRecipeIds)
            assertEquals(300, profile.skillFor("Alchemy"))

            val syndicatorSnapshot = store.state.value.syndicatorSnapshots[hero.id]
            assertNotNull(syndicatorSnapshot)
            assertEquals(123456L, syndicatorSnapshot!!.moneyCopper)
            assertEquals(2, syndicatorSnapshot.distinctItemCount)
            val dreamfoilStock = syndicatorSnapshot.stockFor(13463)!!
            assertEquals(12, dreamfoilStock.bags)
            assertEquals(3, dreamfoilStock.bank)
            assertEquals(5, dreamfoilStock.mail)
            assertEquals(20, dreamfoilStock.total)

            // Simulate one unreadable file while the other remains readable
            nowMs += 60_000L
            readerResultsRevoke(reader, uriTrn)
            val partialResult = vm.syncAllLinkedLuaFilesSuspend()
            advanceUntilIdle()
            assertTrue(partialResult.isSuccess)
            val partialMsg = partialResult.getOrThrow()
            assertEquals("Synced 1/2 Lua files · 1 needs attention", partialMsg)

            val afterPartial = store.state.value.linkedLuaFiles
            assertEquals(nowMs, afterPartial[0].lastSyncedAtMs)
            assertNull(afterPartial[0].lastError)
            assertEquals("Access expired — re-select file", afterPartial[1].lastError)

            // Removing a file releases persistable URI permission, deletes only that row, and refreshes summary
            vm.removeLinkedLuaFile(uriTrn)
            advanceUntilIdle()
            assertEquals(listOf(uriTrn), reader.releasedUris)
            assertEquals(listOf(uriSyn), store.state.value.linkedLuaFiles.map { it.uriString })
            assertEquals("Synced 1/1 Lua file", vm.uiState.value.linkedLuaSyncSummary)

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun readerResultsRevoke(reader: MultiFileFakeReader, uri: String) {
        val field = MultiFileFakeReader::class.java.getDeclaredField("resultsByUri")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val map = field.get(reader) as MutableMap<String, SavedVariablesReadResult>
        map[uri] = SavedVariablesReadResult.PermissionRevoked("SecurityException: Permission Denial")
    }

    @Test
    fun settingsBottomSheet_rendersLuaSyncFilesSection_buttonsBadgesAndRemove() {
        val removedUris = mutableListOf<String>()
        var syncAllClicks = 0
        val files = listOf(
            LinkedLuaFile(
                uriString = "content://doc/syn",
                displayName = "Syndicator.lua",
                detectedKind = "Syndicator",
                lastSyncedAtMs = 1_796_600_940_000L
            ),
            LinkedLuaFile(
                uriString = "content://doc/trn",
                displayName = "TrainerSpells.lua",
                detectedKind = "TrainerSpells",
                lastSyncedAtMs = 1_796_600_000_000L,
                lastError = "Access expired — re-select file"
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug Freeyth",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    linkedLuaFiles = files,
                    isSyncingLinkedLuaFiles = false,
                    linkedLuaSyncSummary = "Synced 1/2 Lua files · 1 needs attention",
                    onPickLinkedLuaFiles = {},
                    onSyncAllLinkedLuaFiles = { syncAllClicks += 1 },
                    onRemoveLinkedLuaFile = { removedUris += it }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Lua Sync Files")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_linked_lua_helper_note")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_linked_lua_pick_button")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_linked_lua_sync_all_button")
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        assertEquals(1, syncAllClicks)

        composeRule.onNodeWithText("Syndicator.lua · Syndicator")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Access expired — re-select file")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings_linked_lua_remove_1")
            .performScrollTo()
            .performClick()
        assertEquals(listOf("content://doc/trn"), removedUris)
    }

    @Test
    fun settingsBottomSheet_disablesSyncAllButton_whenNoLuaFilesLinked() {
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug Freeyth",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    linkedLuaFiles = emptyList(),
                    isSyncingLinkedLuaFiles = false,
                    onPickLinkedLuaFiles = {},
                    onSyncAllLinkedLuaFiles = {},
                    onRemoveLinkedLuaFile = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_linked_lua_sync_all_button")
            .performScrollTo()
            .assertIsNotEnabled()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun campfireSyncAll_syncsLinkedLuaFiles_detectsTrainerSpellsAndSyndicatorChanges_andEmitsQuietLuaToken() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            val hero = drugHero()
            val store = InMemoryPersonalStore()
            val uriSyn = "content://drive/doc/syndicator"
            val uriTrn = "content://drive/doc/trainerspells"
            val initialTrainerLua = trainerSpellsLua().replace("[\"skillLevel\"] = 300,", "[\"skillLevel\"] = 290,")

            val resultsMap = mutableMapOf<String, SavedVariablesReadResult>(
                uriSyn to SavedVariablesReadResult.Success(
                    SavedVariablesDocumentSnapshot("Syndicator.lua", 10_000L, syndicatorLua(), sha256Hex(syndicatorLua()))
                ),
                uriTrn to SavedVariablesReadResult.Success(
                    SavedVariablesDocumentSnapshot("TrainerSpells.lua", 20_000L, initialTrainerLua, sha256Hex(initialTrainerLua))
                )
            )
            val reader = MultiFileFakeReader(
                displayNamesByUri = mapOf(uriSyn to "Syndicator.lua", uriTrn to "TrainerSpells.lua"),
                resultsByUri = resultsMap
            )
            store.upsertLinkedLuaFiles(
                listOf(
                    LinkedLuaFile(uriString = uriSyn, displayName = "Syndicator.lua"),
                    LinkedLuaFile(uriString = uriTrn, displayName = "TrainerSpells.lua")
                )
            )

            var nowMs = 1_796_601_000_000L
            val vm = MaruViewModel(
                repository = FakeRepo(hero),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                savedVariablesReader = reader
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            runCurrent()

            // 1. First Campfire Sync All saves Lua baseline without inventing deltas
            vm.syncAndCompare()
            runCurrent()
            val baselineSummary = vm.uiState.value.sessionSummary!!
            assertEquals(SyncSourceOutcome.BASELINE_SAVED, baselineSummary.luaOutcome)
            assertFalse(baselineSummary.hasNewResult)
            assertEquals(290, store.state.value.professionProfiles[hero.id]?.skillFor("Alchemy"))
            assertNull(vm.uiState.value.deliberateQuietSyncToken)

            // 2. Second Campfire Sync All with unchanged Lua -> SUCCEEDED_UNCHANGED + emits quiet-sync token
            nowMs += 60_000L
            vm.syncAndCompare()
            runCurrent()
            val unchangedSummary = vm.uiState.value.sessionSummary!!
            assertEquals(SyncSourceOutcome.SUCCEEDED_UNCHANGED, unchangedSummary.luaOutcome)
            assertFalse(unchangedSummary.hasNewResult)
            assertNotNull(vm.uiState.value.deliberateQuietSyncToken)

            // 3. TrainerSpells non-milestone profession skill-up -> SUCCEEDED_CHANGED + VIEW_GOLD + LUA_PROGRESS arrival
            nowMs += 60_000L
            val updatedTrainer = trainerSpellsLua().replace("[\"skillLevel\"] = 300,", "[\"skillLevel\"] = 295,")
            resultsMap[uriTrn] = SavedVariablesReadResult.Success(
                SavedVariablesDocumentSnapshot("TrainerSpells.lua", 20_500L, updatedTrainer, sha256Hex(updatedTrainer))
            )
            vm.syncAndCompare()
            runCurrent()
            val profSummary = vm.uiState.value.sessionSummary!!
            assertEquals(SyncSourceOutcome.SUCCEEDED_CHANGED, profSummary.luaOutcome)
            assertTrue(profSummary.hasNewResult)
            assertEquals(CampfireDestinationKind.VIEW_GOLD, profSummary.destinationKind)
            assertEquals("Steady hands at the workbench.", profSummary.reactionLine)
            assertTrue(profSummary.lines.first().contains("Alchemy 290 → 295"))

            val profVerdict = HearthCompanion.evaluateArrival(
                activeHero = hero,
                gearMemory = null,
                summary = profSummary,
                baseline = store.state.value.characterHearthBaselines[CampfireMemory.key(hero)],
                perItemEvaluations = emptyList(),
                levelGain = null,
                recentMemories = store.state.value.sketchbookMemories,
                keepsakes = store.state.value.hearthKeepsakes.values.toList(),
                acknowledgedArrivalKeys = store.state.value.acknowledgedArrivalKeys,
                marketItems = emptyMap(),
                lastAppOpenEpochMs = nowMs - 60_000L,
                nowMs = nowMs
            )
            assertEquals(HearthArrivalKind.LUA_PROGRESS, profVerdict.kind)
            assertEquals(HearthDogPose.ATTENTIVE_CLASS, profVerdict.dogPose)
            assertEquals("Steady hands at the workbench.", profVerdict.headline)

            // 4. Syndicator mailbox arrival -> SUCCEEDED_CHANGED + VIEW_GOLD reaction
            nowMs += 60_000L
            val updatedSyndicator = syndicatorLua().replace("[\"itemCount\"] = 5,", "[\"itemCount\"] = 9,")
            resultsMap[uriSyn] = SavedVariablesReadResult.Success(
                SavedVariablesDocumentSnapshot("Syndicator.lua", 10_500L, updatedSyndicator, sha256Hex(updatedSyndicator))
            )
            vm.syncAndCompare()
            runCurrent()
            val mailSummary = vm.uiState.value.sessionSummary!!
            assertEquals(SyncSourceOutcome.SUCCEEDED_CHANGED, mailSummary.luaOutcome)
            assertTrue(mailSummary.hasNewResult)
            assertEquals(CampfireDestinationKind.VIEW_GOLD, mailSummary.destinationKind)
            assertEquals("Something landed in your mailbox.", mailSummary.reactionLine)
            assertTrue(mailSummary.lines.first().contains("Mailbox: +4 Dreamfoil"))

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
