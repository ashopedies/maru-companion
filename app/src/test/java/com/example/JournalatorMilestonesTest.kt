package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.InMemoryPersonalStore
import com.example.data.JournalatorItemMilestone
import com.example.data.JournalatorStatisticsLuaParser
import com.example.data.JournalatorStatsSnapshot
import com.example.data.LinkedLuaFile
import com.example.data.MaruRepository
import com.example.data.PersonalLocalState
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesDocumentSnapshot
import com.example.data.SavedVariablesFormat
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.SavedVariablesReadResult
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.mergePersonalStateIdempotent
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
import kotlinx.coroutines.flow.collect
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
class JournalatorMilestonesTest {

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

    private class FakeLuaReader(
        private val displayNamesByUri: Map<String, String>,
        private val resultsByUri: Map<String, SavedVariablesReadResult>
    ) : SavedVariablesDocumentReader {
        override fun takePersistableReadPermission(uriString: String): Boolean = true
        override fun releasePersistableReadPermission(uriString: String) = Unit
        override fun resolveDisplayName(uriString: String): String? = displayNamesByUri[uriString]
        override suspend fun readDocument(uriString: String): SavedVariablesReadResult =
            resultsByUri[uriString] ?: SavedVariablesReadResult.Unavailable("Missing test fixture")
    }

    private fun testHero() = ForeverCharacter(
        id = "char_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 42,
        averageItemLevel = 44,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun sampleJournalatorStatsLua(): String = """
        JOURNALATOR_STATISTICS = {
            ["RealmConversion"] = {
                ["CAMWOW EU5 Realm 7 PvE"] = "PvE",
            },
            ["Items"] = {
                ["PvE"] = {
                    ["3575"] = {
                        ["maxSold"] = 4500,
                        ["totalSold"] = {
                            ["value"] = 180000,
                            ["count"] = 60,
                        },
                        ["totalBought"] = {
                            ["value"] = 20000,
                            ["count"] = 10,
                        },
                        ["successes"] = 18,
                        ["failures"] = 2,
                        ["lastSold"] = 1796600111,
                        ["lastBought"] = 1796599000,
                    },
                    ["4234"] = {
                        ["maxSold"] = 1900,
                        ["totalSold"] = {
                            ["value"] = 52000,
                            ["count"] = 35,
                        },
                        ["totalBought"] = {},
                        ["successes"] = 15,
                        ["failures"] = 0,
                        ["lastSold"] = 1796600222,
                    },
                    ["Arcane Crystal"] = {
                        ["maxSold"] = 285000,
                        ["totalSold"] = {
                            ["value"] = 570000,
                            ["count"] = 2,
                        },
                        ["successes"] = 2,
                        ["failures"] = 0,
                        ["lastSold"] = 1796600333,
                    },
                },
                [""] = {
                    ["3575"] = {
                        ["maxSold"] = 5100,
                        ["totalSold"] = {
                            ["value"] = 40000,
                            ["count"] = 20,
                        },
                        ["totalBought"] = {
                            ["value"] = 15000,
                            ["count"] = 5,
                        },
                        ["successes"] = 4,
                        ["failures"] = 0,
                    },
                    ["Empty Optional Row"] = {
                        ["totalSold"] = {},
                        ["totalBought"] = {},
                    },
                },
            },
        }
    """.trimIndent()

    @Test
    fun parser_aggregatesPvEAndEmptyRealmBuckets_numericItemIds_andZeroFailureCleanSheet() {
        val parsed = JournalatorStatisticsLuaParser.parse(sampleJournalatorStatsLua())

        assertFalse(parsed.ignoredArchiveDetected)
        assertEquals(listOf("PvE"), parsed.realmBuckets)
        assertEquals(2, parsed.totalRealmBucketCount)
        assertEquals("PvE", parsed.realmConversion["CAMWOW EU5 Realm 7 PvE"])
        // 3575 merged across "PvE" and "", plus 4234 and Arcane Crystal; Empty Optional Row skipped
        assertEquals(3, parsed.items.size)

        val snapshot = parsed.toSnapshot(
            syncedAtMs = 1_796_601_000_000L,
            verifiedNamesById = mapOf(4234 to "Heavy Leather")
        )

        assertTrue(snapshot.hasAnyActivity)
        assertEquals(842_000L, snapshot.totalGrossSoldCopper) // 180000 + 52000 + 570000 + 40000
        assertEquals(117L, snapshot.totalUnitsSold) // 60 + 35 + 2 + 20
        assertEquals(35_000L, snapshot.totalSpentCopper) // 20000 + 15000
        assertEquals(15L, snapshot.totalUnitsBought) // 10 + 5
        assertEquals(3, snapshot.distinctTrackedItems)

        // Biggest single sale trophy: Arcane Crystal at 28g 50s (285,000c)
        val biggest = snapshot.biggestSingleSale
        assertNotNull(biggest)
        assertEquals("Arcane Crystal", biggest!!.itemName)
        assertEquals(285_000L, biggest.copperValue)

        // Top-volume staple: 3575 ("Iron Bar" via bundled catalog), merged 60 + 20 = 80 units, 22 successes
        val staple = snapshot.topVolumeStaple
        assertNotNull(staple)
        assertEquals(3575, staple!!.itemId)
        assertEquals("Iron Bar", staple.itemName)
        assertEquals(80L, staple.unitCount)
        assertEquals(22L, staple.successes)

        // Clean-sheet reliability: Iron Bar has 22 successes but 2 failures, so Heavy Leather (15 / 0) wins over Arcane Crystal (2 / 0)
        val clean = snapshot.cleanSheetHighlight
        assertNotNull(clean)
        assertEquals(4234, clean!!.itemId)
        assertEquals("Heavy Leather", clean.itemName)
        assertEquals(15L, clean.successes)
        assertEquals(0L, clean.failures)
    }

    @Test
    fun parser_andRouter_safelyIgnoreJournalatorArchiveWithoutCrashing() {
        val journalatorArchiveLua = """
            JOURNALATOR_CONFIG = {
                ["default_tab"] = 1,
                ["debug"] = false,
            }
            JOURNALATOR_ARCHIVE = {
                ["Version"] = 1,
                ["Store"] = {
                    ["1796500000"] = "\001\002\255encoded^compressed~blob[[broken\"stuff",
                },
            }
        """.trimIndent()

        val parsed = JournalatorStatisticsLuaParser.parse(journalatorArchiveLua)
        assertTrue(parsed.ignoredArchiveDetected)
        assertTrue(parsed.items.isEmpty())
        assertFalse(parsed.toSnapshot().hasAnyActivity)

        assertEquals(SavedVariablesFormat.UNKNOWN, SavedVariablesImportRouter.detectFormat(journalatorArchiveLua))
        val routed = SavedVariablesImportRouter.parse(journalatorArchiveLua)
        assertTrue(routed is SavedVariablesImportResult.Unsupported)
        val unsupported = routed as SavedVariablesImportResult.Unsupported
        assertTrue(unsupported.isIgnoredJournalatorArchive)
        assertFalse(unsupported.isLegacyMaruBridge)

        // Meanwhile Journalator_Statistics.lua routes cleanly
        val statsLua = sampleJournalatorStatsLua()
        assertEquals(SavedVariablesFormat.JOURNALATOR_STATISTICS, SavedVariablesImportRouter.detectFormat(statsLua))
        assertTrue(SavedVariablesImportRouter.parse(statsLua) is SavedVariablesImportResult.JournalatorStatistics)
    }

    @Test
    fun personalStore_persistsJournalatorSnapshotLocally_andTransferPreservesSafUris() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_journalator_store_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(ctx, prefsName)

        val uri = "content://drive/doc/journalator_stats"
        store.upsertLinkedLuaFiles(
            listOf(
                LinkedLuaFile(
                    uriString = uri,
                    displayName = "Journalator_Statistics.lua",
                    detectedKind = "Journalator",
                    lastSyncedAtMs = 1_796_601_000_000L
                )
            )
        )
        val snap = JournalatorStatisticsLuaParser.parse(sampleJournalatorStatsLua())
            .toSnapshot(
                syncedAtMs = 1_796_601_000_000L,
                verifiedNamesById = mapOf(4234 to "Heavy Leather")
            )
        store.saveJournalatorStatsSnapshot(snap)

        val reloaded = SharedPreferencesPersonalStore(ctx, prefsName)
        val persisted = reloaded.state.value.journalatorStatsSnapshot
        assertNotNull(persisted)
        assertEquals(snap.totalGrossSoldCopper, persisted!!.totalGrossSoldCopper)
        assertEquals(snap.totalUnitsSold, persisted.totalUnitsSold)
        assertEquals(snap.totalSpentCopper, persisted.totalSpentCopper)
        assertEquals(snap.totalUnitsBought, persisted.totalUnitsBought)
        assertEquals("Arcane Crystal", persisted.biggestSingleSale?.itemName)
        assertEquals("Iron Bar", persisted.topVolumeStaple?.itemName)
        assertEquals("Heavy Leather", persisted.cleanSheetHighlight?.itemName)

        // Cross-device transfer merge must leave device-local SAF URIs and device-local Journalator snapshot untouched
        val merged = mergePersonalStateIdempotent(
            current = reloaded.state.value,
            incoming = PersonalLocalState(
                linkedLuaFiles = listOf(
                    LinkedLuaFile(uriString = "content://other_phone/doc/other", displayName = "Other.lua")
                ),
                journalatorStatsSnapshot = null
            )
        )
        assertEquals(listOf(uri), merged.linkedLuaFiles.map { it.uriString })
        assertEquals(snap.totalGrossSoldCopper, merged.journalatorStatsSnapshot?.totalGrossSoldCopper)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun syncAllLinkedLuaFiles_routesJournalatorStatistics_andIncludesUpdatedSummary() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = androidx.lifecycle.ViewModelStore()
        try {
            val hero = testHero()
            val store = InMemoryPersonalStore()
            store.saveVerifiedEnglishItemNames(mapOf(4234 to "Heavy Leather"))

            val statsUri = "content://drive/doc/journalator_stats"
            val archiveUri = "content://drive/doc/journalator_archive"
            val statsLua = sampleJournalatorStatsLua()
            val archiveLua = """JOURNALATOR_ARCHIVE = { ["Store"] = { "compressed_blob" } }"""

            val reader = FakeLuaReader(
                displayNamesByUri = mapOf(
                    statsUri to "Journalator_Statistics.lua",
                    archiveUri to "Journalator.lua"
                ),
                resultsByUri = mapOf(
                    statsUri to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Journalator_Statistics.lua", 100L, statsLua, sha256Hex(statsLua))
                    ),
                    archiveUri to SavedVariablesReadResult.Success(
                        SavedVariablesDocumentSnapshot("Journalator.lua", 200L, archiveLua, sha256Hex(archiveLua))
                    )
                )
            )

            val vm = MaruViewModel(
                repository = FakeRepo(hero),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                clockMillis = { 1_796_601_500_000L },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                savedVariablesReader = reader
            )
            vmStore.put("vm", vm)
            val collectJob = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            advanceUntilIdle()

            val linkStats = vm.linkAndSyncLuaUrisSuspend(listOf(statsUri))
            advanceUntilIdle()
            assertTrue(linkStats.isSuccess)
            val summary = linkStats.getOrThrow()
            assertTrue("Expected Journalator summary in sync result, got: $summary", summary.contains("Journalator:"))
            assertTrue("Expected gross sold figure in sync result, got: $summary", summary.contains("84g"))

            val syncedFile = store.state.value.linkedLuaFiles.single()
            assertEquals("Journalator", syncedFile.detectedKind)
            assertNull(syncedFile.lastError)
            assertNotNull(vm.uiState.value.journalatorStatsSnapshot)
            assertEquals(842_000L, vm.uiState.value.journalatorStatsSnapshot?.totalGrossSoldCopper)

            // Linking Journalator.lua archive alongside reports an actionable skip message without crashing
            val linkArchive = vm.linkAndSyncLuaUrisSuspend(listOf(archiveUri))
            advanceUntilIdle()
            assertTrue(linkArchive.isFailure)
            val archiveRow = store.state.value.linkedLuaFiles.first { it.uriString == archiveUri }
            assertTrue(archiveRow.lastError.orEmpty().contains("Journalator_Statistics.lua"))

            collectJob.cancel()
            vmStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun campfireScreen_rendersPopulatedHearthAndLedgerMilestonesCard() {
        val hero = testHero()
        var inspectedItemId: Int? = null
        val snapshot = JournalatorStatsSnapshot(
            totalGrossSoldCopper = 842_000L, // 84g 20s
            totalUnitsSold = 117L,
            totalSpentCopper = 35_000L, // 3g 50s
            totalUnitsBought = 15L,
            distinctTrackedItems = 3,
            realmBuckets = listOf("PvE"),
            biggestSingleSale = JournalatorItemMilestone(
                itemKey = "Arcane Crystal",
                itemId = 12363,
                itemName = "Arcane Crystal",
                copperValue = 285_000L,
                unitCount = 2L,
                successes = 2L,
                failures = 0L
            ),
            topVolumeStaple = JournalatorItemMilestone(
                itemKey = "3575",
                itemId = 3575,
                itemName = "Iron Bar",
                copperValue = 220_000L,
                unitCount = 80L,
                successes = 22L,
                failures = 2L
            ),
            cleanSheetHighlight = JournalatorItemMilestone(
                itemKey = "4234",
                itemId = 4234,
                itemName = "Heavy Leather",
                copperValue = 52_000L,
                unitCount = 35L,
                successes = 15L,
                failures = 0L
            ),
            syncedAtMs = 1_796_600_700_000L
        )
        val state = MaruUiState(
            characters = listOf(hero),
            activeCharacter = hero,
            linkedLuaFiles = listOf(
                LinkedLuaFile(
                    uriString = "content://drive/doc/journalator_stats",
                    displayName = "Journalator_Statistics.lua",
                    detectedKind = "Journalator",
                    lastSyncedAtMs = 1_796_600_700_000L
                )
            ),
            journalatorStatsSnapshot = snapshot
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = state,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = { inspectedItemId = it },
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = 1_796_601_000_000L
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_ledger_milestones_card"))
        composeRule.onNodeWithTag("campfire_ledger_milestones_card").assertIsDisplayed()
        composeRule.onNodeWithText("Hearth & Ledger Milestones").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_volume_sold").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_volume_bought").assertIsDisplayed()
        composeRule.onNodeWithText("117 units sold").assertIsDisplayed()
        composeRule.onNodeWithText("15 units bought").assertIsDisplayed()

        composeRule.onNodeWithTag("campfire_milestones_biggest_sale").assertIsDisplayed()
        composeRule.onNodeWithText("Arcane Crystal").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_top_staple").assertIsDisplayed()
        composeRule.onNodeWithText("Iron Bar").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_clean_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Heavy Leather").assertIsDisplayed()
        composeRule.onNodeWithText("15 / 0").assertIsDisplayed()

        // Touch target >= 48dp and tapping opens item inspection
        val stapleBounds = composeRule.onNodeWithTag("campfire_milestones_top_staple").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected milestone row height >= 48dp, got ${stapleBounds.bottom - stapleBounds.top}",
            (stapleBounds.bottom - stapleBounds.top) >= 48.dp
        )
        composeRule.onNodeWithTag("campfire_milestones_top_staple").performClick()
        assertEquals(3575, inspectedItemId)
    }

    @Test
    fun campfireScreen_rendersUnlinkedZeroStateWithAccessibleLinkPrompt() {
        val hero = testHero()
        var linkClicks = 0
        val state = MaruUiState(
            characters = listOf(hero),
            activeCharacter = hero,
            linkedLuaFiles = emptyList(),
            journalatorStatsSnapshot = null
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CampfireScreen(
                    uiState = state,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onLinkLuaFiles = { linkClicks += 1 },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = 1_796_601_000_000L
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_ledger_milestones_card"))
        composeRule.onNodeWithTag("campfire_ledger_milestones_card").assertIsDisplayed()
        composeRule.onNodeWithText("Hearth & Ledger Milestones").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_zero_state").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_milestones_link_btn").assertIsDisplayed()

        val linkBtnBounds = composeRule.onNodeWithTag("campfire_milestones_link_btn").getUnclippedBoundsInRoot()
        assertTrue(
            "Expected link button height >= 48dp, got ${linkBtnBounds.bottom - linkBtnBounds.top}",
            (linkBtnBounds.bottom - linkBtnBounds.top) >= 48.dp
        )
        composeRule.onNodeWithTag("campfire_milestones_link_btn").performClick()
        assertEquals(1, linkClicks)
    }
}
