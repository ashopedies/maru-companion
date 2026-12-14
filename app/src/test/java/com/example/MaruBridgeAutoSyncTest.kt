package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruBridgeAutoSyncOutcome
import com.example.data.MaruBridgeDocumentReader
import com.example.data.MaruBridgeDocumentSnapshot
import com.example.data.MaruBridgeLinkMetadata
import com.example.data.MaruBridgeLuaParser
import com.example.data.MaruBridgeReadResult
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.sha256Hex
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.MaruBridgeSyncStatusCard
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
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
class MaruBridgeAutoSyncTest {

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

    private class FakeMaruBridgeReader(
        var persistableSupported: Boolean = true,
        var nextResult: MaruBridgeReadResult
    ) : MaruBridgeDocumentReader {
        var takePermissionCalls: Int = 0
        var readCalls: Int = 0

        override fun takePersistableReadPermission(uriString: String): Boolean {
            takePermissionCalls += 1
            return persistableSupported
        }

        override suspend fun readDocument(uriString: String): MaruBridgeReadResult {
            readCalls += 1
            return nextResult
        }
    }

    private fun testHero() = ForeverCharacter(
        id = "char_vaelis",
        name = "Vaelis",
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 60,
        averageItemLevel = 60,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun luaWithRecipe(
        recipeName: String,
        craftedItemId: Int,
        heartCount: Int = 3
    ): String = """
        MaruBridgeDB = {
            ["Vaelis-Everlook"] = {
                ["name"] = "Vaelis",
                ["realm"] = "Everlook",
                ["region"] = "EU",
                ["faction"] = "Horde",
                ["updatedAt"] = 1796570000,
                ["items"] = {
                    [10286] = $heartCount,
                },
                ["recipes"] = {
                    ["Alchemy"] = {
                        ["skill"] = 300,
                        ["maxSkill"] = 300,
                        ["scannedAt"] = 1796569950,
                        ["learnedCount"] = 1,
                        ["unlearnedCount"] = 0,
                        ["entries"] = {
                            {
                                ["name"] = "$recipeName",
                                ["learned"] = true,
                                ["difficulty"] = "trivial",
                                ["craftedItemId"] = $craftedItemId,
                                ["minMade"] = 1,
                                ["maxMade"] = 1,
                                ["reagents"] = {
                                    { ["id"] = 10286, ["name"] = "Heart of the Wild", ["count"] = 3 },
                                },
                            },
                        },
                    },
                },
            },
        }
    """.trimIndent()

    private fun snapshot(
        lua: String,
        lastModified: Long?,
        displayName: String = "MaruBridge.lua"
    ) = MaruBridgeReadResult.Success(
        MaruBridgeDocumentSnapshot(
            displayName = displayName,
            lastModifiedEpochMs = lastModified,
            content = lua,
            contentSha256 = sha256Hex(lua)
        )
    )

    private fun buildViewModel(
        hero: ForeverCharacter,
        personalStore: InMemoryPersonalStore,
        reader: FakeMaruBridgeReader,
        clockRef: () -> Long,
        onParse: () -> Unit = {}
    ): MaruViewModel {
        // Seed cached armory character so startup auto-sync resolves hero deterministically
        personalStore.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/vaelis",
                locale = "en-us",
                characterId = hero.id,
                cachedCharacter = hero,
                lastSuccessfulImportMs = 1_700_000_000_000L
            )
        )
        return MaruViewModel(
            repository = FakeRepo(hero),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = personalStore,
            clockMillis = clockRef,
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            maruBridgeReader = reader,
            maruBridgeLuaParser = { raw ->
                onParse()
                MaruBridgeLuaParser.parse(raw)
            },
            maruBridgeAutoSyncThrottleMs = 20_000L
        )
    }

    @Test
    fun autoReload_triggersIngestion_whenContentHashOrLastModifiedChanges() = runBlocking {
        val hero = testHero()
        val store = InMemoryPersonalStore()
        var nowMs = 1_796_570_000_000L
        val luaV1 = luaWithRecipe("Major Rejuvenation Potion", craftedItemId = 18253, heartCount = 4)
        val luaV2 = luaWithRecipe("Elixir of the Sages", craftedItemId = 13447, heartCount = 9)
        val reader = FakeMaruBridgeReader(nextResult = snapshot(luaV1, lastModified = 10_000L))
        var parseCount = 0

        val vm = buildViewModel(hero, store, reader, { nowMs }) { parseCount += 1 }
        val uri = "content://com.google.android.apps.docs.storage/document/acc%3D1%3Bdoc%3D42"

        val linkResult = vm.linkAndImportMaruBridgeUriSuspend(uri)
        assertTrue(linkResult.isSuccess)
        assertEquals(1, reader.takePermissionCalls)
        assertEquals(1, parseCount)
        assertEquals(4, store.state.value.professionProfiles[hero.id]?.ownedMaterials?.get(10286))
        assertTrue(18253 in store.state.value.professionProfiles[hero.id]?.knownRecipeIds.orEmpty())

        // Case A: Content changes on Google Drive even though LAST_MODIFIED stayed identical (10_000L)
        nowMs += 30_000L
        reader.nextResult = snapshot(luaV2, lastModified = 10_000L)
        val hashChangeOutcome = vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true)
        assertEquals(MaruBridgeAutoSyncOutcome.UPDATED, hashChangeOutcome)
        assertEquals(2, parseCount)
        assertEquals(9, store.state.value.professionProfiles[hero.id]?.ownedMaterials?.get(10286))
        assertTrue(13447 in store.state.value.professionProfiles[hero.id]?.knownRecipeIds.orEmpty())
        assertEquals(sha256Hex(luaV2), store.state.value.maruBridgeLink?.lastContentSha256)
        assertEquals(nowMs, store.state.value.maruBridgeLink?.lastSyncedAtEpochMs)

        // Case B: LAST_MODIFIED changes -> triggers reload and updates persisted timestamp
        nowMs += 30_000L
        reader.nextResult = snapshot(luaV2, lastModified = 20_000L)
        val modChangeOutcome = vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true)
        assertEquals(MaruBridgeAutoSyncOutcome.UPDATED, modChangeOutcome)
        assertEquals(3, parseCount)
        assertEquals(20_000L, store.state.value.maruBridgeLink?.lastModifiedEpochMs)
    }

    @Test
    fun identicalLastModifiedAndContentHash_skipsRedundantReparsing() = runBlocking {
        val hero = testHero()
        val store = InMemoryPersonalStore()
        var nowMs = 1_796_570_000_000L
        val luaV1 = luaWithRecipe("Major Rejuvenation Potion", craftedItemId = 18253, heartCount = 6)
        val reader = FakeMaruBridgeReader(nextResult = snapshot(luaV1, lastModified = 55_000L))
        var parseCount = 0

        val vm = buildViewModel(hero, store, reader, { nowMs }) { parseCount += 1 }
        val uri = "content://com.android.externalstorage.documents/document/primary%3AMaruBridge.lua"

        assertTrue(vm.linkAndImportMaruBridgeUriSuspend(uri).isSuccess)
        assertEquals(1, parseCount)

        // Advance beyond throttle window with identical lastModified + content hash
        nowMs += 60_000L
        val outcome = vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true)
        assertEquals(MaruBridgeAutoSyncOutcome.UNCHANGED, outcome)
        assertEquals("Parser must not rerun when hash and lastModified are identical", 1, parseCount)
        assertEquals(2, reader.readCalls)

        // Rapid second resume inside 20s throttle window is throttled without reading again
        nowMs += 5_000L
        val throttled = vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true)
        assertEquals(MaruBridgeAutoSyncOutcome.THROTTLED, throttled)
        assertEquals(2, reader.readCalls)

        // Manual "Sync now" (force = true) bypasses throttle but still skips redundant parse if unchanged
        val forced = vm.checkLinkedMaruBridgeAutoSyncSuspend(force = true, silent = false)
        assertEquals(MaruBridgeAutoSyncOutcome.UNCHANGED, forced)
        assertEquals(3, reader.readCalls)
        assertEquals(1, parseCount)
    }

    @Test
    fun missingOrRevokedUri_failsCleanlyWithoutWipingCachedLocalPersonalStore() = runBlocking {
        val hero = testHero()
        val store = InMemoryPersonalStore()
        var nowMs = 1_796_570_000_000L
        val luaV1 = luaWithRecipe("Major Rejuvenation Potion", craftedItemId = 18253, heartCount = 12)
        val reader = FakeMaruBridgeReader(nextResult = snapshot(luaV1, lastModified = 100_000L))

        val vm = buildViewModel(hero, store, reader, { nowMs })
        val uri = "content://com.google.android.apps.docs.storage/document/missing_doc"
        assertTrue(vm.linkAndImportMaruBridgeUriSuspend(uri).isSuccess)

        // Transient offline/unavailable errors (1st and 2nd) should NOT mark needsReselection yet
        reader.nextResult = MaruBridgeReadResult.Unavailable("Google Drive is temporarily offline.")
        nowMs += 30_000L
        assertEquals(MaruBridgeAutoSyncOutcome.FAILED, vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true))
        assertEquals(1, store.state.value.maruBridgeLink?.consecutiveFailures)
        assertFalse(store.state.value.maruBridgeLink?.needsReselection == true)
        assertNull("Silent background failure must not raise an intrusive error banner", vm.uiState.value.errorBanner)

        nowMs += 30_000L
        assertEquals(MaruBridgeAutoSyncOutcome.FAILED, vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true))
        assertEquals(2, store.state.value.maruBridgeLink?.consecutiveFailures)
        assertFalse(store.state.value.maruBridgeLink?.needsReselection == true)

        // 3rd consecutive failure marks file as needing re-selection
        nowMs += 30_000L
        assertEquals(MaruBridgeAutoSyncOutcome.FAILED, vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true))
        assertEquals(3, store.state.value.maruBridgeLink?.consecutiveFailures)
        assertTrue(store.state.value.maruBridgeLink?.needsReselection == true)

        // Existing cached profession profile, recipes, and owned materials remain completely intact
        val cachedProfile = store.state.value.professionProfiles[hero.id]
        assertNotNull(cachedProfile)
        assertEquals(12, cachedProfile?.ownedMaterials?.get(10286))
        assertTrue(18253 in cachedProfile?.knownRecipeIds.orEmpty())

        // Revoked permission also preserves cached data and flags re-selection immediately
        store.saveMaruBridgeLink(store.state.value.maruBridgeLink?.copy(consecutiveFailures = 0, needsReselection = false))
        reader.nextResult = MaruBridgeReadResult.PermissionRevoked("Permission revoked")
        nowMs += 30_000L
        assertEquals(MaruBridgeAutoSyncOutcome.FAILED, vm.checkLinkedMaruBridgeAutoSyncSuspend(force = false, silent = true))
        assertTrue(store.state.value.maruBridgeLink?.needsReselection == true)
        assertEquals(12, store.state.value.professionProfiles[hero.id]?.ownedMaterials?.get(10286))
    }

    @Test
    fun sharedPreferencesStore_roundTripsMaruBridgeLinkMetadata() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_marubridge_link_prefs_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        val expected = MaruBridgeLinkMetadata(
            uriString = "content://com.google.android.apps.docs.storage/document/42",
            displayName = "MaruBridge.lua",
            lastModifiedEpochMs = 1_796_570_000_000L,
            lastContentSha256 = "abcdef1234567890",
            lastSyncedAtEpochMs = 1_796_570_123_000L,
            persistableGrantHeld = true,
            consecutiveFailures = 2,
            needsReselection = false
        )
        store1.saveMaruBridgeLink(expected)

        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(expected, store2.state.value.maruBridgeLink)
    }

    @Test
    fun maruBridgeSyncStatusCard_rendersLinkedAgeAndManualControls() {
        val nowMs = 1_796_570_240_000L
        val link = MaruBridgeLinkMetadata(
            uriString = "content://drive/marubridge",
            displayName = "MaruBridge.lua",
            lastModifiedEpochMs = nowMs - 300_000L,
            lastContentSha256 = "deadbeef",
            lastSyncedAtEpochMs = nowMs - 4 * 60_000L
        )
        var syncNowTapped = 0
        var changeFileTapped = 0

        composeRule.setContent {
            MaruTheme {
                MaruBridgeSyncStatusCard(
                    link = link,
                    isSyncing = false,
                    onSyncNow = { syncNowTapped += 1 },
                    onChangeFile = { changeFileTapped += 1 },
                    nowMs = nowMs
                )
            }
        }

        composeRule.onNodeWithTag("marubridge_sync_status_card").assertIsDisplayed()
        composeRule.onNodeWithText("MaruBridge.lua · Auto-synced 4m ago").assertIsDisplayed()
        composeRule.onNodeWithTag("marubridge_sync_now_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("marubridge_change_file_button").assertIsDisplayed().performClick()
        assertEquals(1, syncNowTapped)
        assertEquals(1, changeFileTapped)
    }

    @Test
    fun makeGoldMaterialsScreen_showsSyncCardWhenLinked() {
        val hero = testHero()
        val nowMs = System.currentTimeMillis()
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS),
            maruBridgeLink = MaruBridgeLinkMetadata(
                uriString = "content://drive/marubridge",
                displayName = "MaruBridge.lua",
                lastSyncedAtEpochMs = nowMs - 120_000L
            )
        )
        var syncClicked = false

        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = uiState,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {},
                    onLinkMaruBridgeUri = {},
                    onSyncLinkedMaruBridgeNow = { syncClicked = true }
                )
            }
        }

        composeRule.onNodeWithTag("marubridge_sync_status_card").assertIsDisplayed()
        composeRule.onNodeWithTag("marubridge_sync_now_button").performClick()
        assertTrue(syncClicked)
    }
}
