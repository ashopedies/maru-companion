package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryCharacterSearchCandidate
import com.example.data.ArmoryCharacterSearchResult
import com.example.data.ArmoryGuildSearchResult
import com.example.data.ForeverArmorySearchAndGuildClient
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildMilestoneKind
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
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
import com.example.ui.screens.ArmoryScreen
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp-xxhdpi")
class ArmorySearchAndGuildTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun live_eu_armory_search_for_ambiguous_name_Drug_includes_Drug_Freeyth_and_multiple_matches() = runTest {
        val client = ForeverArmorySearchAndGuildClient()
        val result = client.searchCharacters(WowRegion.EU, "Drug")
        assertTrue("Expected live search success, got $result", result is ArmoryCharacterSearchResult.Success)
        val candidates = (result as ArmoryCharacterSearchResult.Success).candidates
        assertTrue("Expected multiple ambiguous candidates for 'Drug', got ${candidates.size}", candidates.size >= 5)
        val drugFreeyth = candidates.firstOrNull { it.slug == "drug-freeyth" }
        assertNotNull("Expected Drug Freeyth among EU search results for 'Drug'", drugFreeyth)
        println("CANDIDATE=$drugFreeyth")
        assertEquals(WowClass.SHAMAN, drugFreeyth?.wowClass)
        assertEquals(WowRuleset.Normal, drugFreeyth?.ruleset)
    }

    @Test
    fun live_eu_guild_search_and_roster_fetch_for_People_Centered_Violence() = runTest {
        val client = ForeverArmorySearchAndGuildClient()
        val search = client.searchGuilds(WowRegion.EU, "People Centered Violence")
        assertTrue("Expected live guild search success, got $search", search is ArmoryGuildSearchResult.Success)
        val guilds = (search as ArmoryGuildSearchResult.Success).candidates
        val pcv = guilds.firstOrNull { it.slug == "people-centered-violence" }
        assertNotNull("Expected People Centered Violence in guild search results", pcv)
        assertEquals(WowFaction.HORDE, pcv?.faction)

        val snapshotRes = client.fetchGuildSnapshot(WowRegion.EU, "people-centered-violence", "People Centered Violence")
        assertTrue("Expected live guild snapshot success, got $snapshotRes", snapshotRes is GuildFetchResult.Success)
        val snap = (snapshotRes as GuildFetchResult.Success).snapshot
        println("GUILD_SNAP=${snap.name} count=${snap.memberCount} members=${snap.members}")
        assertEquals("People Centered Violence", snap.name)
        assertTrue("Expected memberCount > 0, got ${snap.memberCount}", snap.memberCount > 0)
        assertTrue("Expected roster members > 0, got ${snap.members.size}", snap.members.size > 0)
        assertTrue(
            "Expected Drug Freeyth in People Centered Violence roster, got ${snap.members.map { it.characterSlug }}",
            snap.members.any { it.normalizedSlug == "drug-freeyth" || it.name.contains("Drug", ignoreCase = true) }
        )
    }

    @Test
    fun guild_baseline_and_identical_second_sync_generate_zero_milestones() {
        val snap1 = GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("torka-storm", "Torka Storm", 60, WowClass.PRIEST, 0, "Guild Master")
            ),
            observedAtEpochMs = 1_000_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
        )

        // First sync establishes baseline with 0 milestones
        val baselineRec = GuildLedger.recordSync(null, snap1)
        assertTrue(baselineRec.hasBaseline)
        assertEquals(1, baselineRec.syncCount)
        assertTrue("First sync must produce 0 milestones", baselineRec.lastMilestones.isEmpty())

        // Second identical sync (even with shuffled roster order and newer timestamp) generates ZERO milestones
        val snap2Identical = snap1.copy(
            members = snap1.members.reversed(),
            observedAtEpochMs = 2_000_000L
        )
        val afterSecondSync = GuildLedger.recordSync(baselineRec, snap2Identical)
        assertEquals(2, afterSecondSync.syncCount)
        assertTrue("Identical second sync must produce ZERO milestones", afterSecondSync.lastMilestones.isEmpty())

        // Third sync with real level-up + new member produces verifiable milestones
        val snap3Changed = snap1.copy(
            memberCount = 3,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 53, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("torka-storm", "Torka Storm", 60, WowClass.PRIEST, 0, "Guild Master"),
                GuildRosterMemberSnapshot("mirael-dawn", "Mirael Dawn", 24, WowClass.MAGE, 2, "Initiate")
            ),
            observedAtEpochMs = 3_000_000L
        )
        val afterThirdSync = GuildLedger.recordSync(afterSecondSync, snap3Changed)
        assertEquals(2, afterThirdSync.lastMilestones.size)
        assertEquals(3_000_000L, afterThirdSync.lastMilestonesObservedAtEpochMs)
        assertTrue(afterThirdSync.lastMilestones.any { it.kind == GuildMilestoneKind.LEVEL_UP && it.headline.contains("Drug Freeyth") })
        assertTrue(afterThirdSync.lastMilestones.any { it.kind == GuildMilestoneKind.JOINED && it.headline.contains("Mirael Dawn") })

        // Fourth sync identical to third -> preserves recent milestones and original observed timestamp
        val afterFourthIdentical = GuildLedger.recordSync(afterThirdSync, snap3Changed.copy(observedAtEpochMs = 4_000_000L))
        assertEquals(2, afterFourthIdentical.lastMilestones.size)
        assertEquals(3_000_000L, afterFourthIdentical.lastMilestonesObservedAtEpochMs)

        // Fifth sync after > 7 days with zero changes -> expires stale milestones cleanly
        val afterEightDays = GuildLedger.recordSync(
            afterFourthIdentical,
            snap3Changed.copy(observedAtEpochMs = 3_000_000L + GuildLedger.MILESTONE_EXPIRY_MS + 60_000L)
        )
        assertTrue("Milestones older than 7 days must expire on subsequent sync", afterEightDays.lastMilestones.isEmpty())
        assertNull(afterEightDays.lastMilestonesObservedAtEpochMs)
    }

    @Test
    fun followed_guild_persists_offline_across_restart_and_identical_second_sync_stays_quiet() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "test_guild_prefs_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        var clock = 1_700_000_000_000L

        val baseSnapshot = GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug", 42, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("grum-iron", "Grum", 60, WowClass.WARRIOR, 0, "Guild Master")
            ),
            observedAtEpochMs = clock,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
        )

        var goOffline = false
        val vm1 = MaruViewModel(
            repository = GuildTestRepo(),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store1,
            autoFetchOnInit = false,
            clockMillis = { clock },
            guildFetcher = { _, _, _ ->
                if (goOffline) GuildFetchResult.Failure("Offline.", "No network")
                else GuildFetchResult.Success(baseSnapshot.copy(observedAtEpochMs = clock))
            }
        )

        // 1. First sync establishes baseline
        vm1.followAndSyncGuild(WowRegion.EU, "people-centered-violence", "People Centered Violence")
        composeRule.waitUntil(3_000) { store1.state.value.followedGuilds.isNotEmpty() }
        val afterFirst = store1.state.value.followedGuilds.values.single()
        assertEquals(1, afterFirst.syncCount)
        assertTrue(afterFirst.lastMilestones.isEmpty())
        assertEquals(4, afterFirst.latest?.memberCount)

        // 2. Simulate full app restart while offline (fresh SharedPreferencesPersonalStore + ViewModel)
        goOffline = true
        clock += 120_000L
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val restored = store2.state.value.followedGuilds.values.singleOrNull()
        assertNotNull("Followed guild must survive app restart offline", restored)
        assertEquals("People Centered Violence", restored?.name)
        assertEquals(4, restored?.latest?.memberCount)
        assertEquals(2, restored?.latest?.members?.size)

        val vmOffline = MaruViewModel(
            repository = GuildTestRepo(),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store2,
            autoFetchOnInit = false,
            clockMillis = { clock },
            guildFetcher = { _, _, _ -> GuildFetchResult.Failure("Offline.", "No network") }
        )
        vmOffline.syncFollowedGuild(restored!!.guildKey)
        // Baseline must stay preserved on offline sync failure
        composeRule.waitForIdle()
        val stillSaved = store2.state.value.followedGuilds.values.single()
        assertEquals(1, stillSaved.syncCount)
        assertEquals(4, stillSaved.latest?.memberCount)

        // 3. Come back online and perform an identical 2nd sync -> ZERO milestones!
        goOffline = false
        clock += 120_000L
        val vmOnline = MaruViewModel(
            repository = GuildTestRepo(),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store2,
            autoFetchOnInit = false,
            clockMillis = { clock },
            guildFetcher = { _, _, _ -> GuildFetchResult.Success(baseSnapshot.copy(observedAtEpochMs = clock)) }
        )
        vmOnline.syncFollowedGuild(restored.guildKey)
        composeRule.waitUntil(3_000) { store2.state.value.followedGuilds.values.single().syncCount == 2 }
        val afterSecond = store2.state.value.followedGuilds.values.single()
        assertEquals(2, afterSecond.syncCount)
        assertTrue("Second identical sync must produce ZERO milestones", afterSecond.lastMilestones.isEmpty())

        // 4. Verify dedicated Guild screen displays the quiet partial state honestly offline
        val hero = ForeverCharacter(
            id = "drug_id",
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
        val verifiedProfile = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = hero.id,
            cachedCharacter = hero,
            guildName = afterSecond.name
        )
        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        savedArmoryProfile = verifiedProfile,
                        followedGuilds = listOf(afterSecond)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onBack = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = true,
                    nowMs = clock + 60_000L
                )
            }
        }
        composeRule.onNodeWithTag("guild_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_header_name").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_quiet_state").assertIsDisplayed()
        composeRule.onNodeWithText("No changes among the members checked.", substring = true).assertIsDisplayed()
    }

    @Test
    fun armory_ambiguous_name_search_displays_all_candidates_and_selects_target() {
        var previewedUrl: String? = null
        val candidates = listOf(
            ArmoryCharacterSearchCandidate(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                slug = "drug-freeyth",
                name = "Drug Freeyth",
                region = WowRegion.EU,
                level = 42,
                wowClass = WowClass.SHAMAN,
                ruleset = WowRuleset.Normal
            ),
            ArmoryCharacterSearchCandidate(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drugdealer-pvp"),
                slug = "drugdealer-pvp",
                name = "Drugdealer",
                region = WowRegion.EU,
                level = 60,
                wowClass = WowClass.ROGUE,
                ruleset = WowRuleset.PvP
            )
        )

        composeRule.setContent {
            MaruTheme {
                ArmoryScreen(
                    uiState = MaruUiState(
                        region = WowRegion.EU,
                        armorySearchRegion = WowRegion.EU,
                        armorySearchQuery = "Drug",
                        armorySearchResults = candidates,
                        armorySearchHasRun = true
                    ),
                    onSelectCharacter = {},
                    onDeleteCharacter = {},
                    onPreviewArmoryUrl = { previewedUrl = it },
                    onConfirmSaveArmoryPreview = {},
                    onSaveArmoryLinkOnly = { Result.success(Unit) },
                    onDismissArmoryPreview = {},
                    onRefreshSavedArmory = {},
                    onImportText = {},
                    onUpdateRegionRulesetFaction = { _, _, _ -> },
                    onOpenSimTab = {}
                )
            }
        }

        composeRule.onNodeWithTag("armory_search_results_list").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_search_result_drug-freeyth").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_search_result_drugdealer-pvp").assertIsDisplayed()
        composeRule.onNodeWithTag("armory_search_result_drug-freeyth").performClick()
        assertEquals(GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"), previewedUrl)
    }
}

private class GuildTestRepo : MaruRepository {
    override fun observePreferences(userId: String) = kotlinx.coroutines.flow.flowOf<UserPreferences?>(null)
    override fun observeCharacters(userId: String) = kotlinx.coroutines.flow.flowOf<List<ForeverCharacter>>(emptyList())
    override fun observeSimProfiles(userId: String) = kotlinx.coroutines.flow.flowOf<List<SimProfileDoc>>(emptyList())
    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ) = Result.success(Unit)
    override suspend fun saveCharacter(character: ForeverCharacter) = Result.success(character.id.ifBlank { "id" })
    override suspend fun deleteCharacter(characterId: String) = Result.success(Unit)
    override suspend fun saveSimProfile(
        characterId: String,
        label: String,
        fightStyle: FightStyle,
        fightDurationSec: Int,
        buffFlags: List<String>,
        simulatedDps: Double,
        overrideSlot: String?,
        overrideItemId: Int?
    ) = Result.success(Unit)
}
