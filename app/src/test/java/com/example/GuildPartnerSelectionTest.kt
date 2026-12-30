package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.ArmoryTalentTree
import com.example.data.CachedGuildMemberProfile
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.IOException

/**
 * Focused regression tests for Guild partner selection through the real UI picker,
 * [MaruViewModel.setGuildPairing], Room-backed [LocalWorkspaceRepository], and
 * [SharedPreferencesPersonalStore].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GuildPartnerSelectionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val guildSlug = "people-centered-violence"
    private val guildName = "People Centered Violence"
    private val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
    private val baseTimeMs = 1_796_700_000_000L

    private data class CharacterIdentity(
        val id: String,
        val name: String,
        val region: WowRegion,
        val wowClass: WowClass,
        val spec: String
    )

    private fun ForeverCharacter.identity(): CharacterIdentity = CharacterIdentity(
        id = id,
        name = name,
        region = region,
        wowClass = wowClass,
        spec = spec
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testFileDb(dbName: String): MaruLocalDatabase =
        Room.databaseBuilder(context, MaruLocalDatabase::class.java, dbName)
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.TRUNCATE)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()

    private fun offlineMarketClient(): SaddlebagAndNewsClient {
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Offline test mode — live network disabled") }
            .build()
        return SaddlebagAndNewsClient(httpClient = failingHttp)
    }

    private fun setOnlineConnectivity(online: Boolean) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val activeNetwork = cm.activeNetwork
        if (online) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowCm.setNetworkCapabilities(activeNetwork, caps)
            if (activeNetwork != null) {
                shadowCm.networkCallbacks.toList().forEach { it.onAvailable(activeNetwork) }
            }
        } else {
            shadowCm.setNetworkCapabilities(activeNetwork, null)
            if (activeNetwork != null) {
                shadowCm.networkCallbacks.toList().forEach { it.onLost(activeNetwork) }
            }
        }
    }

    private fun createViewModel(
        viewModelStore: ViewModelStore,
        repository: LocalWorkspaceRepository,
        personalStore: SharedPreferencesPersonalStore,
        clockMillis: () -> Long,
        guildFetcher: (suspend (WowRegion, String, String?) -> GuildFetchResult)? = null,
        guildProfileFetcher: (suspend (String) -> ArmoryFetchResult)? = null
    ): MaruViewModel = ViewModelProvider(
        viewModelStore,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                repository = repository,
                marketClient = offlineMarketClient(),
                currentUserId = "local",
                personalStore = personalStore,
                clockMillis = clockMillis,
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                guildFetcher = guildFetcher,
                guildProfileFetcher = guildProfileFetcher
            ) as T
        }
    )[MaruViewModel::class.java]

    private fun enhancementShaman(): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 46,
        averageItemLevel = 42,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun savedPersonalAlt(): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_vora_ember",
        name = "Vora Ember",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 34,
        averageItemLevel = 31,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun shamanSavedProfile(importedAtMs: Long): SavedArmoryProfileRecord =
        SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = enhancementShaman().id,
            cachedCharacter = enhancementShaman(),
            guildName = guildName,
            lastSuccessfulImportMs = importedAtMs
        )

    private fun personalAltSavedProfile(importedAtMs: Long): SavedArmoryProfileRecord =
        SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "vora-ember"),
            locale = "en-us",
            characterId = savedPersonalAlt().id,
            cachedCharacter = savedPersonalAlt(),
            guildName = guildName,
            lastSuccessfulImportMs = importedAtMs
        )

    private fun shamanRosterMember(): GuildRosterMemberSnapshot = GuildRosterMemberSnapshot(
        characterSlug = "drug-freeyth",
        name = "Drug Freeyth",
        level = 46,
        wowClass = WowClass.SHAMAN,
        rankId = 0,
        rankName = "Guild Master",
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
    )

    private fun personalAltRosterMember(): GuildRosterMemberSnapshot = GuildRosterMemberSnapshot(
        characterSlug = "vora-ember",
        name = "Vora Ember",
        level = 34,
        wowClass = WowClass.MAGE,
        rankId = 1,
        rankName = "Officer",
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "vora-ember")
    )

    private fun friendsPriestRosterMember(): GuildRosterMemberSnapshot = GuildRosterMemberSnapshot(
        characterSlug = "sable-quill",
        name = "Sable Quill",
        level = 45,
        wowClass = WowClass.PRIEST,
        rankId = 1,
        rankName = "Officer",
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "sable-quill")
    )

    private fun otherGuildmateRosterMember(): GuildRosterMemberSnapshot = GuildRosterMemberSnapshot(
        characterSlug = "kora-heilt",
        name = "Kora Heilt",
        level = 46,
        wowClass = WowClass.SHAMAN,
        rankId = 2,
        rankName = "Member",
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kora-heilt")
    )

    private fun friendsPriestCachedProfile(checkedAtMs: Long): CachedGuildMemberProfile =
        CachedGuildMemberProfile(
            memberKey = GuildPlanning.memberKey(WowRegion.EU, "sable-quill"),
            characterSlug = "sable-quill",
            region = WowRegion.EU,
            name = "Sable Quill",
            level = 45,
            wowClass = WowClass.PRIEST,
            verifiedSpec = "Holy",
            isSpecAmbiguous = false,
            talentsSummary = "Holy (5/31/0)",
            talentTrees = listOf(
                ArmoryTalentTree("discipline", "Discipline", 5, emptyList()),
                ArmoryTalentTree("holy", "Holy", 31, emptyList()),
                ArmoryTalentTree("shadow", "Shadow", 0, emptyList())
            ),
            professions = listOf(
                ArmoryProfessionSnapshot("Tailoring", 215, 225, isPrimary = true)
            ),
            blizzardLastUpdatedIso = "2026-12-08T19:00:00Z",
            lastCheckedAtEpochMs = checkedAtMs,
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "sable-quill"),
            locale = "en-us"
        )

    private fun completeGuildSnapshot(observedAtMs: Long): GuildSnapshot = GuildSnapshot(
        guildKey = guildKey,
        slug = guildSlug,
        name = guildName,
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = 4,
        members = listOf(
            shamanRosterMember(),
            personalAltRosterMember(),
            friendsPriestRosterMember(),
            otherGuildmateRosterMember()
        ),
        observedAtEpochMs = observedAtMs,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug),
        isComplete = true,
        checkedMemberCount = 4
    )

    private fun partialGuildSnapshotOmittingPriest(observedAtMs: Long): GuildSnapshot = GuildSnapshot(
        guildKey = guildKey,
        slug = guildSlug,
        name = guildName,
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = 4,
        members = listOf(
            shamanRosterMember(),
            otherGuildmateRosterMember()
        ),
        observedAtEpochMs = observedAtMs,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug),
        isComplete = false,
        checkedMemberCount = 2
    )

    @Test
    fun choosing_friends_priest_keeps_shaman_active_persists_offline_and_survives_partial_roster_refresh() {
        val dbName = "gp_${System.nanoTime()}.db"
        val prefsName = "gp_prefs_${System.nanoTime()}"
        val shaman = enhancementShaman()
        val personalAlt = savedPersonalAlt()
        val priestSlug = friendsPriestRosterMember().normalizedSlug
        val otherGuildmateSlug = otherGuildmateRosterMember().normalizedSlug
        val priestMemberKey = GuildPlanning.memberKey(WowRegion.EU, priestSlug)
        val shamanPairingKey = GuildPlanning.pairingKey(guildKey, shaman.id)
        val altPairingKey = GuildPlanning.pairingKey(guildKey, personalAlt.id)

        // Expected personal roster order: personalAlt is pinned first so activeCharacter on reopen
        // can ONLY resolve to the Shaman by reading persisted LocalPreferencesEntity.activeCharacterId.
        val expectedPersonalOrder = listOf(personalAlt.identity(), shaman.identity())
        val expectedPersonalSet = expectedPersonalOrder.toSet()

        var currentNow = baseTimeMs
        val sessionSlot = mutableStateOf<Pair<Int, MaruViewModel>?>(null)

        composeRule.setContent {
            sessionSlot.value?.let { (sessionId, vm) ->
                key(sessionId) {
                    MaruCompanionShell(viewModel = vm)
                }
            }
        }

        var db1: MaruLocalDatabase? = null
        var db2: MaruLocalDatabase? = null
        var db3: MaruLocalDatabase? = null
        val vmStore1 = ViewModelStore()
        val vmStore2 = ViewModelStore()
        val vmStore3 = ViewModelStore()

        try {
            // =====================================================================
            // SESSION 1: Seed real Room + SharedPreferences and pick friend's Priest
            // =====================================================================
            setOnlineConnectivity(true)
            db1 = testFileDb(dbName)
            val repo1 = LocalWorkspaceRepository(db1.maruLocalDao(), clockMillis = { currentNow })
            val store1 = SharedPreferencesPersonalStore(context, prefsName)

            runBlocking {
                repo1.saveCharacter(personalAlt).getOrThrow()
                repo1.saveCharacter(shaman).getOrThrow()
                repo1.ensureOrUpdatePreferences(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    activeCharacterId = shaman.id
                ).getOrThrow()
            }
            // Pin personalAlt first in personal character order while Shaman is the active hero.
            store1.setMainCharacter(personalAlt.id, existingOrder = listOf(personalAlt.id, shaman.id))
            store1.saveArmoryProfile(personalAltSavedProfile(importedAtMs = currentNow - 10 * 60_000L))
            store1.saveArmoryProfile(shamanSavedProfile(importedAtMs = currentNow - 5 * 60_000L))
            // Seed friend's Priest cached details (guild roster only — never in Room or savedArmoryProfiles).
            val priestCachedAtMs = currentNow - 8L * 60L * 60L * 1000L // stale (>6h) so partial refresh tests unavailability
            store1.saveCachedGuildMemberProfile(friendsPriestCachedProfile(checkedAtMs = priestCachedAtMs))

            val vm1 = createViewModel(
                viewModelStore = vmStore1,
                repository = repo1,
                personalStore = store1,
                clockMillis = { currentNow },
                guildFetcher = { _, _, _ -> GuildFetchResult.Success(completeGuildSnapshot(currentNow)) }
            )

            // Sync complete 4-member guild roster into SharedPreferencesPersonalStore via real ViewModel path
            vm1.followAndSyncGuild(WowRegion.EU, guildSlug, guildName)
            composeRule.waitUntil(3_000) {
                store1.state.value.followedGuilds[guildKey]?.latest?.members?.size == 4
            }

            sessionSlot.value = 1 to vm1
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm1.uiState.value.activeCharacter?.id == shaman.id && vm1.uiState.value.characters.size == 2
            }

            // Pre-check: Shaman is active, personal alt is listed first, friend's Priest is NOT a personal character
            assertEquals(shaman.identity(), vm1.uiState.value.activeCharacter?.identity())
            assertEquals(expectedPersonalOrder, vm1.uiState.value.characters.map { it.identity() })
            assertTrue(
                "Friend's Priest must live in guild roster only, never in personal characters",
                vm1.uiState.value.characters.none { it.name.equals("Sable Quill", ignoreCase = true) }
            )

            // Open Guild tab and pick friend's Priest through the exact Guild partner picker UI action
            composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals(MaruTab.GUILD, vm1.uiState.value.selectedTab)

            composeRule.onAllNodesWithTag("guild_active_partner_chip").assertCountEquals(0)
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Choose partner").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("guild_pair_picker_title").assertTextContains("Choose a guildmate to play with")
            composeRule.onAllNodesWithTag("guild_pair_option_drug-freeyth").assertCountEquals(0)
            composeRule.onNodeWithTag("guild_pair_option_$priestSlug").assertIsDisplayed().performClick()
            composeRule.waitForIdle()

            // --- Verify 1: Exact Priest selected, Shaman remains active, personal alt identities untouched ---
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Change partner")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()

            val savedPairing = store1.state.value.guildPairings[shamanPairingKey]
            assertNotNull("Expected GuildCharacterPairing persisted for (guild, Shaman)", savedPairing)
            assertEquals(guildKey, savedPairing!!.guildKey)
            assertEquals(shaman.id, savedPairing.activeCharacterId)
            assertEquals(priestSlug, savedPairing.partnerMemberSlug)
            assertNull("Pairing must belong to the Shaman, not the personal alt", store1.state.value.guildPairings[altPairingKey])

            assertEquals(shaman.identity(), vm1.uiState.value.activeCharacter?.identity())
            assertEquals(expectedPersonalOrder, vm1.uiState.value.characters.map { it.identity() })
            runBlocking {
                assertEquals(shaman.id, repo1.observePreferences("local").first()?.activeCharacterId)
                assertEquals(expectedPersonalSet, repo1.observeCharacters("local").first().map { it.identity() }.toSet())
            }

            // Close Session 1 completely (dispose Compose tree, clear ViewModel, close Room DB)
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore1.clear()
            db1.close()
            db1 = null

            // =====================================================================
            // SESSION 2: Reopen Maru offline against the exact same local stores
            // =====================================================================
            setOnlineConnectivity(false)
            currentNow += 15 * 60_000L

            db2 = testFileDb(dbName)
            val repo2 = LocalWorkspaceRepository(db2.maruLocalDao(), clockMillis = { currentNow })
            val store2 = SharedPreferencesPersonalStore(context, prefsName)

            var guildFetchCalls = 0
            var profileFetchCalls = 0
            var allowRefreshNetwork = false

            val vm2 = createViewModel(
                viewModelStore = vmStore2,
                repository = repo2,
                personalStore = store2,
                clockMillis = { currentNow },
                guildFetcher = { _, _, _ ->
                    guildFetchCalls += 1
                    if (!allowRefreshNetwork) {
                        error("Offline reopen must not trigger a live guild fetch")
                    }
                    GuildFetchResult.Success(partialGuildSnapshotOmittingPriest(currentNow))
                },
                guildProfileFetcher = { canonicalUrl ->
                    profileFetchCalls += 1
                    if (!allowRefreshNetwork) {
                        error("Offline reopen must not trigger a live profile fetch: $canonicalUrl")
                    }
                    ArmoryFetchResult.Failure(
                        reason = ArmoryFetchFailureReason.HTTP_ERROR,
                        userMessage = "Armory temporarily unavailable.",
                        technicalDetail = "HTTP 503 for $canonicalUrl",
                        canonicalUrl = canonicalUrl
                    )
                }
            )

            sessionSlot.value = 2 to vm2
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm2.uiState.value.activeCharacter?.id == shaman.id && vm2.uiState.value.characters.size == 2
            }

            // --- Verify 2: Reopened offline state reads persisted Shaman + persisted Priest partner ---
            assertEquals("Offline reopen must make 0 live guild requests", 0, guildFetchCalls)
            assertEquals("Offline reopen must make 0 live profile requests", 0, profileFetchCalls)
            assertEquals(
                "Reopened personal roster should keep personalAlt first to prove activeCharacter came from persisted preferences",
                personalAlt.id,
                vm2.uiState.value.characters.first().id
            )
            assertEquals(shaman.identity(), vm2.uiState.value.activeCharacter?.identity())
            assertEquals(expectedPersonalOrder, vm2.uiState.value.characters.map { it.identity() })

            val reopenedPairing = store2.state.value.guildPairings[shamanPairingKey]
            assertNotNull("Persisted pairing must reload from SharedPreferences on fresh store", reopenedPairing)
            assertEquals(priestSlug, reopenedPairing!!.partnerMemberSlug)
            assertEquals(priestSlug, vm2.uiState.value.guildPairings[shamanPairingKey]?.partnerMemberSlug)

            composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Change partner")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey(priestSlug)
            composeRule.onNodeWithTag("guild_roster_member_$priestSlug").assertIsDisplayed()
            composeRule.onNodeWithTag("guild_roster_member_$priestSlug").assertTextContains("Paired", substring = true)

            // Confirm offline state before bringing connectivity back for the partial refresh
            // (a small guild has only the "Sync guild" button in the header)
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_header")
            composeRule.onNodeWithTag("guild_header_refresh_btn").assertIsNotEnabled()

            // =====================================================================
            // SESSION 2 -> PARTIAL ROSTER REFRESH omitting Priest, including Kora
            // =====================================================================
            setOnlineConnectivity(true)
            allowRefreshNetwork = true
            currentNow += 15 * 60_000L
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("guild_header_refresh_btn")
                .assertIsDisplayed()
                .assertTextContains("Sync guild")
                .performClick()
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                val progress = vm2.uiState.value.guildRefreshByKey[guildKey]
                guildFetchCalls == 1 && progress != null && !progress.isRefreshing
            }
            composeRule.waitForIdle()

            // --- Verify 3: Partial refresh neither silently picks Kora nor records Sable as left ---
            val afterPartialGuild = store2.state.value.followedGuilds[guildKey]
            assertNotNull(afterPartialGuild)
            val partialLatest = afterPartialGuild!!.latest
            assertNotNull(partialLatest)
            assertTrue("Partial roster refresh must be recorded as partial", partialLatest!!.isPartialRoster)
            assertEquals(2, partialLatest.checkedMemberCount)
            assertEquals(4, partialLatest.memberCount)
            assertTrue(
                "Partial roster refresh must NEVER record the omitted Priest as having left",
                afterPartialGuild.lastMilestones.none { it.kind == GuildMilestoneKind.LEFT }
            )
            assertTrue(
                "Cached guild roster must preserve omitted Priest alongside refreshed guildmate",
                partialLatest.members.any { it.normalizedSlug == priestSlug } &&
                    partialLatest.members.any { it.normalizedSlug == otherGuildmateSlug }
            )
            assertEquals(4, afterPartialGuild.lastCompleteSnapshot?.members?.size)

            // Pairing still points strictly to Sable Quill, never silently switched to Kora Heilt
            assertEquals(priestSlug, store2.state.value.guildPairings[shamanPairingKey]?.partnerMemberSlug)
            assertEquals(priestSlug, vm2.uiState.value.guildPairings[shamanPairingKey]?.partnerMemberSlug)
            assertFalse(
                "Partner must not silently switch to the other guildmate present in the partial response",
                store2.state.value.guildPairings[shamanPairingKey]?.partnerMemberSlug == otherGuildmateSlug
            )

            // Cached Priest details remain preserved even when her profile fetch returned HTTP 503
            val preservedPriestProfile = store2.state.value.cachedGuildMemberProfiles[priestMemberKey]
            assertNotNull(preservedPriestProfile)
            assertEquals("Holy", preservedPriestProfile!!.verifiedSpec)
            assertEquals(215, preservedPriestProfile.professions.first { it.name == "Tailoring" }.skillPoints)
            assertEquals(priestCachedAtMs, preservedPriestProfile.lastCheckedAtEpochMs)

            // Guild UI reflects partial coverage notice and still identifies Drug & Sable Quill as the pair
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_observation_status")
            composeRule.onNodeWithTag("guild_partial_notice").assertIsDisplayed()
            composeRule.onNodeWithText("Checked 2 of 4 members.").assertIsDisplayed()
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_selected_pair")
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")
            composeRule.onNodeWithTag("guild_pair_detail", useUnmergedTree = true).assertTextContains("Holy Priest", substring = true)

            // Shaman is still active and personal alt identities are still identical
            assertEquals(shaman.identity(), vm2.uiState.value.activeCharacter?.identity())
            assertEquals(expectedPersonalOrder, vm2.uiState.value.characters.map { it.identity() })

            // Final offline reopen after partial refresh confirms everything persists cleanly to disk
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore2.clear()
            db2.close()
            db2 = null

            setOnlineConnectivity(false)
            db3 = testFileDb(dbName)
            val repo3 = LocalWorkspaceRepository(db3.maruLocalDao(), clockMillis = { currentNow + 60_000L })
            val store3 = SharedPreferencesPersonalStore(context, prefsName)
            val vm3 = createViewModel(
                viewModelStore = vmStore3,
                repository = repo3,
                personalStore = store3,
                clockMillis = { currentNow + 60_000L },
                guildFetcher = { _, _, _ -> error("Offline reopen must not call guildFetcher") },
                guildProfileFetcher = { error("Offline reopen must not call guildProfileFetcher") }
            )
            sessionSlot.value = 3 to vm3
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm3.uiState.value.activeCharacter?.id == shaman.id && vm3.uiState.value.characters.size == 2
            }

            assertEquals(shaman.identity(), vm3.uiState.value.activeCharacter?.identity())
            assertEquals(expectedPersonalOrder, vm3.uiState.value.characters.map { it.identity() })
            assertEquals(priestSlug, store3.state.value.guildPairings[shamanPairingKey]?.partnerMemberSlug)
            assertTrue(
                store3.state.value.followedGuilds[guildKey]?.lastMilestones.orEmpty()
                    .none { it.kind == GuildMilestoneKind.LEFT }
            )
        } finally {
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore1.clear()
            vmStore2.clear()
            vmStore3.clear()
            db1?.close()
            db2?.close()
            db3?.close()
            context.deleteDatabase(dbName)
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun partner_selection_is_scoped_per_active_character_within_the_guild() {
        val dbName = "gp_scope_${System.nanoTime()}.db"
        val prefsName = "gp_scope_prefs_${System.nanoTime()}"
        val shaman = enhancementShaman()
        val personalAlt = savedPersonalAlt()
        val priestSlug = friendsPriestRosterMember().normalizedSlug
        val otherGuildmateSlug = otherGuildmateRosterMember().normalizedSlug
        val shamanPairingKey = GuildPlanning.pairingKey(guildKey, shaman.id)
        val altPairingKey = GuildPlanning.pairingKey(guildKey, personalAlt.id)

        val sessionSlot = mutableStateOf<Pair<Int, MaruViewModel>?>(null)
        composeRule.setContent {
            sessionSlot.value?.let { (sessionId, vm) ->
                key(sessionId) {
                    MaruCompanionShell(viewModel = vm)
                }
            }
        }

        var db1: MaruLocalDatabase? = null
        var db2: MaruLocalDatabase? = null
        val vmStore1 = ViewModelStore()
        val vmStore2 = ViewModelStore()

        try {
            setOnlineConnectivity(false)
            db1 = testFileDb(dbName)
            val repo1 = LocalWorkspaceRepository(db1.maruLocalDao(), clockMillis = { baseTimeMs })
            val store1 = SharedPreferencesPersonalStore(context, prefsName)

            runBlocking {
                repo1.saveCharacter(shaman).getOrThrow()
                repo1.saveCharacter(personalAlt).getOrThrow()
                repo1.ensureOrUpdatePreferences(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    activeCharacterId = shaman.id
                ).getOrThrow()
            }
            store1.saveArmoryProfile(shamanSavedProfile(baseTimeMs - 60_000L))
            store1.saveArmoryProfile(personalAltSavedProfile(baseTimeMs - 60_000L))
            store1.saveFollowedGuild(GuildLedger.recordSync(null, completeGuildSnapshot(baseTimeMs - 60_000L)))

            val vm1 = createViewModel(
                viewModelStore = vmStore1,
                repository = repo1,
                personalStore = store1,
                clockMillis = { baseTimeMs }
            )
            sessionSlot.value = 1 to vm1
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm1.uiState.value.activeCharacter?.id == shaman.id && vm1.uiState.value.characters.size == 2
            }

            // Pick friend's Priest for Shaman via the Guild picker
            composeRule.onNodeWithTag("nav_tab_guild").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_option_$priestSlug").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")

            // Switch active character to saved personal alt -> alt starts with NO partner picked
            vm1.selectCharacter(personalAlt.id)
            composeRule.waitForIdle()
            composeRule.onAllNodesWithTag("guild_active_partner_chip").assertCountEquals(0)

            // Pick a different guildmate for the personal alt -> Shaman's Priest pairing stays intact
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_option_$otherGuildmateSlug").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Kora Heilt")

            // Switch back to Shaman before closing
            vm1.selectCharacter(shaman.id)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")

            // Close and reopen offline against same stores
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore1.clear()
            db1.close()
            db1 = null

            db2 = testFileDb(dbName)
            val repo2 = LocalWorkspaceRepository(db2.maruLocalDao(), clockMillis = { baseTimeMs + 60_000L })
            val store2 = SharedPreferencesPersonalStore(context, prefsName)
            val vm2 = createViewModel(
                viewModelStore = vmStore2,
                repository = repo2,
                personalStore = store2,
                clockMillis = { baseTimeMs + 60_000L }
            )
            sessionSlot.value = 2 to vm2
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm2.uiState.value.activeCharacter?.id == shaman.id && vm2.uiState.value.characters.size == 2
            }

            assertEquals(shaman.identity(), vm2.uiState.value.activeCharacter?.identity())
            assertEquals(priestSlug, store2.state.value.guildPairings[shamanPairingKey]?.partnerMemberSlug)
            assertEquals(otherGuildmateSlug, store2.state.value.guildPairings[altPairingKey]?.partnerMemberSlug)
        } finally {
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore1.clear()
            vmStore2.clear()
            db1?.close()
            db2?.close()
            context.deleteDatabase(dbName)
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @Test
    fun ownedAltsExcludedFromPartnerPicker_evenAfterSwitchingActiveCharacter() {
        val dbName = "guild_partner_exclude_alts_${System.nanoTime()}.db"
        val prefsName = "guild_partner_exclude_alts_prefs_${System.nanoTime()}"
        val shaman = enhancementShaman()
        val altMage = savedPersonalAlt()
        val friendSlug = friendsPriestRosterMember().normalizedSlug
        val shamanSlug = shamanRosterMember().normalizedSlug
        val altSlug = personalAltRosterMember().normalizedSlug

        val sessionSlot = mutableStateOf<Pair<Int, MaruViewModel>?>(null)
        composeRule.setContent {
            sessionSlot.value?.let { (sessionId, activeVm) ->
                key(sessionId) {
                    MaruCompanionShell(viewModel = activeVm)
                }
            }
        }

        val db = testFileDb(dbName)
        val vmStore = ViewModelStore()

        try {
            setOnlineConnectivity(false)
            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { baseTimeMs })
            runBlocking {
                repo.saveCharacter(shaman).getOrThrow()
                repo.saveCharacter(altMage).getOrThrow()
                repo.ensureOrUpdatePreferences(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    activeCharacterId = shaman.id
                ).getOrThrow()
            }

            val store = SharedPreferencesPersonalStore(context, prefsName)
            store.saveArmoryProfile(shamanSavedProfile(baseTimeMs - 60_000L))
            store.saveArmoryProfile(personalAltSavedProfile(baseTimeMs - 60_000L))
            store.saveFollowedGuild(GuildLedger.recordSync(null, completeGuildSnapshot(baseTimeMs - 60_000L)))

            val vm = createViewModel(
                viewModelStore = vmStore,
                repository = repo,
                personalStore = store,
                clockMillis = { baseTimeMs }
            )
            sessionSlot.value = 1 to vm
            composeRule.waitForIdle()
            composeRule.waitUntil(3_000) {
                vm.uiState.value.activeCharacter?.id == shaman.id && vm.uiState.value.characters.size == 2
            }

            // Guard in ViewModel: attempting to pair with own alt is ignored
            vm.setGuildPairing(guildKey, shaman.id, altSlug, "")
            assertNull(store.state.value.guildPairings[GuildPlanning.pairingKey(guildKey, shaman.id)])

            // Open Guild tab and partner picker
            composeRule.onNodeWithTag("nav_tab_guild").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").performClick()
            composeRule.waitForIdle()

            // Neither active character nor owned alt appears; non-owned guildmate remains pairable
            composeRule.onAllNodesWithTag("guild_pair_option_$shamanSlug").assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_pair_option_$altSlug").assertCountEquals(0)
            composeRule.onNodeWithTag("guild_pair_option_$friendSlug").assertIsDisplayed()

            // Dismiss picker
            composeRule.onNodeWithTag("guild_pair_option_$friendSlug").performClick()
            composeRule.waitForIdle()

            // Switch active character to altMage and verify shaman is still excluded
            vm.selectCharacter(altMage.id)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").performClick()
            composeRule.waitForIdle()

            composeRule.onAllNodesWithTag("guild_pair_option_$shamanSlug").assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_pair_option_$altSlug").assertCountEquals(0)
            composeRule.onNodeWithTag("guild_pair_option_$friendSlug").assertIsDisplayed()
        } finally {
            sessionSlot.value = null
            composeRule.waitForIdle()
            vmStore.clear()
            db.close()
            context.deleteDatabase(dbName)
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }
}
