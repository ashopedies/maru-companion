package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.CloudBackupAndMigrationManager
import com.example.data.CloudBackupMetadata
import com.example.data.CloudBackupResult
import com.example.data.CloudSyncBackend
import com.example.data.CloudUserSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.LocalWorkspaceSnapshot
import com.example.data.local.MaruLocalDatabase
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WatchSourceKind
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.theme.MaruTheme
import com.google.firebase.Timestamp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.Date

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalFirstAndMigrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun testInMemoryDb(): MaruLocalDatabase =
        Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()

    private fun testFileDb(dbName: String): MaruLocalDatabase =
        Room.databaseBuilder(context, MaruLocalDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun offlineMarketClient(): SaddlebagAndNewsClient {
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Airplane mode — offline") }
            .build()
        return SaddlebagAndNewsClient(httpClient = failingHttp)
    }

    @Test
    fun `fresh install in airplane mode persists character and pinned farm plan across close and reopen`() = runTest(testDispatcher) {
        // Short file name avoids exceeding Windows MAX_PATH inside Robolectric's temp dataDir
        val dbName = "p.db"
        val prefsName = "p_prefs"
        val baseTime = 1_770_000_000_000L

        // --- SESSION 1: Fresh install in airplane mode (no Google account, all network calls fail) ---
        val db1 = testFileDb(dbName)
        val repo1 = LocalWorkspaceRepository(db1.maruLocalDao(), clockMillis = { baseTime })
        val store1 = SharedPreferencesPersonalStore(context, prefsName)

        val vm1 = MaruViewModel(
            repository = repo1,
            marketClient = offlineMarketClient(),
            personalStore = store1,
            cloudBackupManager = null,
            initialSignedInUid = null,
            clockMillis = { baseTime },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        // Create a character offline
        vm1.createLocalCharacter(
            name = "Drug Freeyth",
            wowClass = WowClass.SHAMAN,
            level = 51,
            spec = "Enhancement"
        )
        // Pin a sourced farm plan offline (replaces removed manual run logging)
        val earthFarm = MakeGoldEngine.evaluateFarms(
            character = null,
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        ).first { it.spec.primaryItemId == 7067 }
        vm1.pinFarmOpportunity(earthFarm)
        advanceUntilIdle()

        // Confirm written to Room & SharedPreferences before closing
        assertEquals(1, repo1.observeCharacters("local").first().size)
        assertEquals(1, store1.state.value.watchedItems.size)

        // Close Room database to simulate full app close / process kill
        db1.close()

        // --- SESSION 2: Reopen app still in airplane mode ---
        val db2 = testFileDb(dbName)
        val repo2 = LocalWorkspaceRepository(db2.maruLocalDao(), clockMillis = { baseTime + 300_000L })
        val store2 = SharedPreferencesPersonalStore(context, prefsName)

        val reopenedChars = repo2.observeCharacters("local").first()
        val reopenedWatched = store2.state.value.watchedItems

        assertEquals(1, reopenedChars.size)
        assertEquals("Drug Freeyth", reopenedChars.first().name)
        assertEquals(WowClass.SHAMAN, reopenedChars.first().wowClass)
        assertEquals(51, reopenedChars.first().level)

        assertEquals(1, reopenedWatched.size)
        assertEquals("Elemental Earth", reopenedWatched.first().itemName)
        assertEquals(7067, reopenedWatched.first().itemId)
        assertEquals(WatchSourceKind.FARM, reopenedWatched.first().sourceKind)

        db2.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `upgrade from signed-in user copies cloud records without duplicates, preserves newer local edits, and never deletes cloud`() = runTest(testDispatcher) {
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        var now = 1_770_100_000_000L
        val localRepo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { now })
        val personalStore = InMemoryPersonalStore()

        val cloudTs = 1_770_050_000_000L
        val fakeCloud = FakeCloudSyncBackend(
            snapshot = CloudUserSnapshot(
                preferences = UserPreferences(
                    id = "uid-upgrade-1",
                    userId = "uid-upgrade-1",
                    defaultRegion = "EU",
                    defaultRuleset = "Normal",
                    defaultFaction = "HORDE",
                    activeCharacterId = "char_eu_freeyth",
                    updatedAt = Timestamp(Date(cloudTs))
                ),
                characters = listOf(
                    ForeverCharacter(
                        id = "char_eu_freeyth",
                        name = "Drug Freeyth",
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        wowClass = WowClass.SHAMAN,
                        spec = "Enhancement",
                        level = 51,
                        averageItemLevel = 0,
                        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
                        updatedAtEpochMs = cloudTs
                    )
                ),
                simProfiles = listOf(
                    SimProfileDoc(
                        id = "sim_eu_freeyth_1",
                        userId = "uid-upgrade-1",
                        characterId = "char_eu_freeyth",
                        label = "Enhancement Patchwerk",
                        fightStyle = "PATCHWERK",
                        fightDurationSec = 180L,
                        lastSimulatedDps = 342.5,
                        updatedAt = Timestamp(Date(cloudTs))
                    )
                )
            )
        )

        val manager = CloudBackupAndMigrationManager(
            localRepository = localRepo,
            cloudBackend = fakeCloud,
            personalStore = personalStore,
            clockMillis = { now }
        )

        // 1. Initial migration copies all cloud records into local Room DB
        val report1 = manager.migrateFromCloudIfSignedIn("uid-upgrade-1").getOrThrow()
        assertEquals(1, report1.importedCharacters)
        assertEquals(1, report1.importedSimProfiles)
        assertTrue(report1.adoptedPreferences)
        assertEquals(0, fakeCloud.deleteCalls)

        // 2. Make newer local edits (level 52)
        now = 1_770_200_000_000L
        localRepo.saveCharacter(
            ForeverCharacter(
                id = "char_eu_freeyth",
                name = "Drug Freeyth",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.SHAMAN,
                spec = "Restoration",
                level = 52,
                averageItemLevel = 0,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY,
                updatedAtEpochMs = now
            )
        )

        // 3. Repeat migration twice -> zero duplicates AND newer local edits MUST NOT be overwritten
        val report2 = manager.migrateFromCloudIfSignedIn("uid-upgrade-1").getOrThrow()
        val report3 = manager.migrateFromCloudIfSignedIn("uid-upgrade-1").getOrThrow()
        assertEquals(0, report2.importedCharacters)
        assertTrue(report2.keptNewerLocalCount >= 1)
        assertEquals(0, report3.totalImported)

        val chars = localRepo.observeCharacters("local").first()
        val sims = localRepo.observeSimProfiles("local").first()

        assertEquals(1, chars.size)
        assertEquals(52, chars.first().level)
        assertEquals("Restoration", chars.first().spec)

        assertEquals(1, sims.size)
        // Cloud records were never deleted
        assertEquals(1, fakeCloud.snapshot.characters.size)
        assertEquals(0, fakeCloud.deleteCalls)

        db.close()
    }

    @Test
    fun `offline first launch retries migration automatically when connectivity returns and backup uploads local edits`() = runTest(testDispatcher) {
        val db = testInMemoryDb()
        var now = 1_770_300_000_000L
        val localRepo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { now })
        val personalStore = InMemoryPersonalStore()

        val fakeCloud = FakeCloudSyncBackend(
            snapshot = CloudUserSnapshot(
                characters = listOf(
                    ForeverCharacter(
                        id = "char_eu_cloudhero",
                        name = "Cloudhero",
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        wowClass = WowClass.WARRIOR,
                        spec = "Fury",
                        level = 60,
                        averageItemLevel = 66,
                        sourceType = CharacterSourceType.SIMC_IMPORT,
                        updatedAtEpochMs = now - 50_000L
                    )
                )
            ),
            isOffline = true
        )

        val manager = CloudBackupAndMigrationManager(
            localRepository = localRepo,
            cloudBackend = fakeCloud,
            personalStore = personalStore,
            clockMillis = { now }
        )

        val vm = MaruViewModel(
            repository = localRepo,
            marketClient = offlineMarketClient(),
            personalStore = personalStore,
            cloudBackupManager = manager,
            initialSignedInUid = "uid-offline-retry",
            clockMillis = { now },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        advanceUntilIdle()

        // First launch was offline -> marked pending, user stays signed in, app still works locally
        assertEquals("uid-offline-retry", personalStore.state.value.cloudBackup.pendingMigrationUid)
        vm.createLocalCharacter("Offlinealt", WowClass.MAGE, 34, "Frost")
        advanceUntilIdle()
        assertEquals(1, localRepo.observeCharacters("local").first().size)

        // Connectivity returns -> automatic retry copies Cloudhero alongside Offlinealt
        fakeCloud.isOffline = false
        now += 10_000L
        vm.onConnectivityRegained()
        advanceUntilIdle()

        assertNull(personalStore.state.value.cloudBackup.pendingMigrationUid)
        assertEquals("uid-offline-retry", personalStore.state.value.cloudBackup.lastMigratedUid)
        val mergedChars = localRepo.observeCharacters("local").first()
        assertEquals(2, mergedChars.size)
        assertTrue(mergedChars.any { it.name == "Cloudhero" })
        assertTrue(mergedChars.any { it.name == "Offlinealt" })

        // User taps "Back up now" -> uploads both local heroes to cloud and records backup timestamp
        now += 15_000L
        vm.backupNowToCloud()
        advanceUntilIdle()

        assertEquals(2, fakeCloud.lastUploadedSnapshot?.characters?.size)
        assertNotNull(personalStore.state.value.cloudBackup.lastBackupEpochMs)

        db.close()
    }

    @Test
    fun newerRemoteEditPreventsGuardedWrite() {
        val baseline = mapOf("label" to "before", "updatedAt" to 1L)
        val updated = mapOf("label" to "changed on another device", "updatedAt" to 2L)
        assertTrue(runCatching { com.example.data.requireBackupBaseline(updated, baseline) }.isFailure)
        com.example.data.requireBackupBaseline(baseline, baseline)
    }

    @Test
    fun failedPrereadPreventsUploadEvenWhenWritesAreAvailable() = runTest(testDispatcher) {
        val db = testInMemoryDb()
        try {
            val store = InMemoryPersonalStore()
            store.updateCloudBackupMetadata { it.copy(lastBackupEpochMs = 123L) }
            var uploads = 0
            val backend = object : CloudSyncBackend {
                override suspend fun fetchCloudSnapshot(uid: String): CloudUserSnapshot =
                    throw IOException("Read unavailable")

                override suspend fun uploadLocalBackup(uid: String, snapshot: LocalWorkspaceSnapshot,
                    baseline: CloudUserSnapshot): CloudBackupResult {
                    uploads++
                    return CloudBackupResult()
                }
            }
            val manager = CloudBackupAndMigrationManager(LocalWorkspaceRepository(db.maruLocalDao()), backend, store)
            assertTrue(manager.backupLocalToCloud("user1").isFailure)
            assertEquals(0, uploads)
            assertEquals(123L, store.state.value.cloudBackup.lastBackupEpochMs)
        } finally {
            db.close()
        }
    }

    @Test
    fun `fresh workspace opens directly without Google sign-in prompt and Settings shows benefit-labeled optional backup`() {
        val db = testInMemoryDb()
        val localRepo = LocalWorkspaceRepository(db.maruLocalDao())
        val vm = MaruViewModel(
            repository = localRepo,
            marketClient = offlineMarketClient(),
            personalStore = InMemoryPersonalStore(),
            cloudBackupManager = null,
            initialSignedInUid = null,
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruTheme {
                MaruCompanionShell(viewModel = vm)
            }
        }
        composeRule.waitForIdle()

        // Opens directly into personal workspace: no startup Google Sign-In button, no top-bar Sign Out button
        assertTrue(composeRule.onAllNodesWithTag("google_sign_in_button").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("sign_out_button").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithTag("open_settings_button").assertIsDisplayed()

        // Open Settings -> shows benefit-labeled "Back up with Google"
        composeRule.onNodeWithTag("open_settings_button").performClick()
        testDispatcher.scheduler.advanceUntilIdle()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_backup_with_google_button").performScrollTo().assertIsDisplayed()

        db.close()
    }

    @Test
    fun `Settings sheet shows Back up now and Restore when already signed in`() {
        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug Freeyth",
                    signedInGoogleUid = "uid-signed-in",
                    cloudBackupMetadata = CloudBackupMetadata(
                        lastBackupEpochMs = System.currentTimeMillis() - 120_000L
                    ),
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_backup_now_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_restore_from_google_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_disconnect_google_button").performScrollTo().assertIsDisplayed()
    }
}

private class FakeCloudSyncBackend(
    var snapshot: CloudUserSnapshot,
    var isOffline: Boolean = false
) : CloudSyncBackend {
    var deleteCalls: Int = 0
    var lastUploadedSnapshot: LocalWorkspaceSnapshot? = null

    override suspend fun fetchCloudSnapshot(uid: String): CloudUserSnapshot {
        if (isOffline) throw IOException("Network unavailable")
        return snapshot
    }

    override suspend fun uploadLocalBackup(uid: String, snapshot: LocalWorkspaceSnapshot, baseline: CloudUserSnapshot): CloudBackupResult {
        if (isOffline) throw IOException("Network unavailable")
        lastUploadedSnapshot = snapshot
        return CloudBackupResult(
            backedUpCharacters = snapshot.characters.size,
            backedUpSimProfiles = snapshot.simProfiles.size
        )
    }
}
