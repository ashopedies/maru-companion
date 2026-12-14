package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireSync
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SyncSourceOutcome
import com.example.data.UpgradeScanResult
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.domain.CharacterSourceType
import com.example.domain.DealScore
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.deriveCampfireConnectivityStatus
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.isDeviceOfflineNow
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class CampfireConnectivityStatusTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val baseNowMs = 1_770_000_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun setDeviceConnectivity(online: Boolean) {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        if (online) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)
        } else {
            shadowCm.setNetworkCapabilities(cm.activeNetwork, null)
        }
    }

    private fun drugHero(): ForeverCharacter = ForeverCharacter(
        id = "hero_drug",
        name = "Drug",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 42,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun deriveCampfireConnectivityStatus_neverReportsDeviceOfflineWhenOnline_despiteCachedMarketOrPastAhFailure() {
        val status = deriveCampfireConnectivityStatus(
            deviceOffline = false,
            isOfflineOverride = null,
            isLiveMarketApi = false,
            marketLastSyncedMs = baseNowMs - 60_000L,
            ahUpgradeScanRefreshFailed = true,
            lastSyncCheckedMs = baseNowMs - 120_000L,
            lastSyncHadMarketFailure = true,
            lastSyncHadArmoryFailure = false
        )

        assertFalse(status.isDeviceOffline)
        assertTrue(status.isMarketCachedOrStale)
        assertFalse(status.ahSupersededAfterSyncFailure)
    }

    @Test
    fun deriveCampfireConnectivityStatus_marksAhFailureSuperseded_onlyWhenLiveAhSyncIsNewerAndArmorySucceeded() {
        val superseded = deriveCampfireConnectivityStatus(
            deviceOffline = false,
            isOfflineOverride = null,
            isLiveMarketApi = true,
            marketLastSyncedMs = baseNowMs - 10_000L,
            ahUpgradeScanRefreshFailed = false,
            lastSyncCheckedMs = baseNowMs - 120_000L,
            lastSyncHadMarketFailure = true,
            lastSyncHadArmoryFailure = false
        )
        assertFalse(superseded.isDeviceOffline)
        assertFalse(superseded.isMarketCachedOrStale)
        assertTrue(superseded.ahSupersededAfterSyncFailure)

        val blockedByArmoryFailure = deriveCampfireConnectivityStatus(
            deviceOffline = false,
            isOfflineOverride = null,
            isLiveMarketApi = true,
            marketLastSyncedMs = baseNowMs - 10_000L,
            ahUpgradeScanRefreshFailed = false,
            lastSyncCheckedMs = baseNowMs - 120_000L,
            lastSyncHadMarketFailure = true,
            lastSyncHadArmoryFailure = true
        )
        assertFalse(blockedByArmoryFailure.ahSupersededAfterSyncFailure)

        val blockedByOlderMarket = deriveCampfireConnectivityStatus(
            deviceOffline = false,
            isOfflineOverride = null,
            isLiveMarketApi = true,
            marketLastSyncedMs = baseNowMs - 200_000L,
            ahUpgradeScanRefreshFailed = false,
            lastSyncCheckedMs = baseNowMs - 120_000L,
            lastSyncHadMarketFailure = true,
            lastSyncHadArmoryFailure = false
        )
        assertFalse(blockedByOlderMarket.ahSupersededAfterSyncFailure)
    }

    @Test
    fun deriveCampfireConnectivityStatus_respectsTrueOfflineAndOverride() {
        val realOffline = deriveCampfireConnectivityStatus(
            deviceOffline = true,
            isOfflineOverride = null,
            isLiveMarketApi = false,
            marketLastSyncedMs = 0L,
            ahUpgradeScanRefreshFailed = false,
            lastSyncCheckedMs = 0L,
            lastSyncHadMarketFailure = false,
            lastSyncHadArmoryFailure = false
        )
        assertTrue(realOffline.isDeviceOffline)
        assertTrue(realOffline.isMarketCachedOrStale)
        assertFalse(realOffline.ahSupersededAfterSyncFailure)

        val forcedOffline = deriveCampfireConnectivityStatus(
            deviceOffline = false,
            isOfflineOverride = true,
            isLiveMarketApi = true,
            marketLastSyncedMs = baseNowMs,
            ahUpgradeScanRefreshFailed = false,
            lastSyncCheckedMs = baseNowMs - 10_000L,
            lastSyncHadMarketFailure = true,
            lastSyncHadArmoryFailure = false
        )
        assertTrue(forcedOffline.isDeviceOffline)
        assertTrue(forcedOffline.isMarketCachedOrStale)
        assertFalse(forcedOffline.ahSupersededAfterSyncFailure)
    }

    @Test
    fun campfireScreen_doesNotShowOfflineBadgeWhenOnlineWithCachedQuotesAndPastAhFailure_andClearsFailureNoteAfterGoldAhSync() {
        setDeviceConnectivity(online = true)
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(isDeviceOfflineNow(context))

        val hero = drugHero()
        val syncTs = baseNowMs - 15 * 60_000L
        val guildSlug = "people-centered-violence"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val guildSnap = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 0,
            members = emptyList(),
            observedAtEpochMs = syncTs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug),
            isComplete = true
        )
        val guildRecord = FollowedGuildRecord(
            guildKey = guildKey,
            slug = guildSlug,
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = guildSnap.guildUrl,
            followedAtEpochMs = syncTs - 60_000L,
            baseline = guildSnap,
            latest = guildSnap,
            lastCheckedAtEpochMs = syncTs
        )

        var uiState by mutableStateOf(
            MaruUiState(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                activeCharacter = hero,
                characters = listOf(hero),
                isLiveMarketApi = false,
                marketLastSyncedMs = baseNowMs - 10 * 60_000L,
                marketSourceSummary = "Offline cached snapshot (EU Horde Normal)",
                ahUpgradeScan = UpgradeScanResult(
                    observed = baseNowMs - 10 * 60_000L,
                    scored = 0,
                    positive = 0,
                    skipReasons = emptyMap(),
                    offers = emptyList(),
                    refreshFailed = true
                ),
                savedArmoryProfile = SavedArmoryProfileRecord(
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
                    locale = "en-us",
                    characterId = hero.id,
                    cachedCharacter = hero,
                    guildName = "People Centered Violence",
                    lastSuccessfulImportMs = syncTs
                ),
                followedGuilds = listOf(guildRecord),
                sessionSummary = CampfireSync(
                    gear = hero,
                    previousGear = hero,
                    gearObserved = syncTs,
                    checked = syncTs,
                    marketTime = syncTs,
                    lines = listOf("AH failed (timeout)", "Saved baseline ready"),
                    marketOutcome = SyncSourceOutcome.FAILED,
                    armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED
                )
            )
        )

        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = uiState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = baseNowMs
                )
            }
        }

        // Device has internet -> no Offline badge anywhere, header freshness stays normal, failure note only before Gold sync.
        composeRule.onAllNodesWithTag("campfire_offline_badge", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_guild_offline_badge", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_header_sync_status").assertIsDisplayed()
        val headerText = composeRule.onNodeWithTag("campfire_header_sync_status")
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString(" ") { it.text }
        assertFalse("Unexpected Offline prefix in header: $headerText", headerText.contains("Offline ·"))

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_accomplish_quiet"))
        composeRule.onNodeWithTag("campfire_accomplish_quiet").assertIsDisplayed()
        composeRule.onNodeWithText("AH failed (timeout)").assertIsDisplayed()

        // Switch to "Find me something" -> Scan AH remains available because device is online.
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_find_something_btn"))
        composeRule.onNodeWithTag("campfire_find_something_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_find_scan_btn"))
        composeRule.onNodeWithTag("campfire_find_scan_btn").assertIsDisplayed()

        // Simulate a live AH sync completing in the Gold tab -> outdated AH failure note clears.
        uiState = uiState.copy(
            isLiveMarketApi = true,
            marketLastSyncedMs = baseNowMs - 1_000L,
            marketSourceSummary = "AHledger live (EU Horde Normal)"
        )
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_accomplish_btn"))
        composeRule.onNodeWithTag("campfire_accomplish_btn").performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("campfire_offline_badge", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_accomplish_quiet"))
        composeRule.onNodeWithTag("campfire_accomplish_quiet").assertIsDisplayed()
        composeRule.onNodeWithText("AH failed (timeout)").assertDoesNotExist()
    }

    @Test
    fun campfireScreen_showsOfflineBadgeWithoutOverrideWhenNetworkIsTrulyLost() {
        setDeviceConnectivity(online = false)
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(isDeviceOfflineNow(context))

        val hero = drugHero()
        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = MaruUiState(
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        activeCharacter = hero,
                        characters = listOf(hero),
                        isLiveMarketApi = false,
                        marketLastSyncedMs = baseNowMs - 60_000L
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.onNodeWithTag("campfire_offline_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_header_sync_status").assertTextContains("Offline ·", substring = true)
    }

    @Test
    fun maruViewModel_onConnectivityRegained_retriesFailedMarketFetchWhenAutoFetchEnabled() = runTest(testDispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        try {
            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseNowMs })
            repo.ensureOrUpdatePreferences(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, null)
            val store = InMemoryPersonalStore()
            var fetchAttempts = 0

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(),
                personalStore = store,
                cloudBackupManager = null,
                initialSignedInUid = null,
                clockMillis = { baseNowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = true,
                marketLoader = { region, ruleset, faction, _ ->
                    fetchAttempts += 1
                    if (fetchAttempts == 1) {
                        MarketFetchBundle(
                            region = region,
                            ruleset = ruleset,
                            faction = faction,
                            items = emptyMap(),
                            sourceSummary = "Offline cached snapshot",
                            lastSyncedEpochMs = baseNowMs - 60_000L,
                            isLiveApi = false,
                            refreshFailed = true,
                            diagnostics = MarketRefreshDiagnostics(
                                outcome = MarketRefreshOutcome.NETWORK_FAILURE,
                                region = region,
                                ruleset = ruleset,
                                playerSummary = "Network unreachable",
                                technicalDetails = "Simulated offline startup",
                                endpointLabel = "AHledger",
                                attemptedAtEpochMs = baseNowMs
                            )
                        )
                    } else {
                        MarketFetchBundle(
                            region = region,
                            ruleset = ruleset,
                            faction = faction,
                            items = mapOf(
                                13423 to MarketItemSnapshot(
                                    itemId = 13423,
                                    name = "Stonescale Oil",
                                    category = "Alchemy",
                                    rarity = ItemRarity.COMMON,
                                    minBuyoutCopper = 12_500L,
                                    marketAvg7dCopper = 12_000L,
                                    quantity = 10,
                                    volatilityPct = 5.0,
                                    pctVsAvg = 4.2,
                                    dealScore = DealScore.FAIR,
                                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                                    observedRegion = region,
                                    observedRuleset = ruleset,
                                    observedAtEpochMs = baseNowMs,
                                    sourceLabel = "AHledger"
                                )
                            ),
                            sourceSummary = "AHledger live",
                            lastSyncedEpochMs = baseNowMs,
                            isLiveApi = true,
                            refreshFailed = false,
                            diagnostics = MarketRefreshDiagnostics(
                                outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                                region = region,
                                ruleset = ruleset,
                                playerSummary = "Live quotes loaded",
                                technicalDetails = "HTTP 200",
                                endpointLabel = "AHledger",
                                httpStatus = 200,
                                usableQuoteCount = 1,
                                attemptedAtEpochMs = baseNowMs
                            )
                        )
                    }
                }
            )

            val collector = launch { vm.uiState.collect() }
            advanceUntilIdle()

            assertEquals(1, fetchAttempts)
            assertFalse(vm.uiState.value.isLiveMarketApi)
            assertEquals(MarketRefreshOutcome.NETWORK_FAILURE, vm.uiState.value.marketDiagnostics?.outcome)

            vm.onConnectivityRegained()
            advanceUntilIdle()

            assertEquals(2, fetchAttempts)
            assertTrue(vm.uiState.value.isLiveMarketApi)
            assertEquals(MarketRefreshOutcome.VERIFIED_QUOTES, vm.uiState.value.marketDiagnostics?.outcome)
            assertTrue(vm.uiState.value.marketItems.containsKey(13423))

            collector.cancel()
        } finally {
            db.close()
        }
    }
}
