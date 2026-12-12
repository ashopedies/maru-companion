package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNetworkCapabilities
import com.example.data.ForeverArmoryLinkClient
import com.example.data.FollowedGuildRecord
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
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
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GuildScreenAndJourneyTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class FakeRepo(
        initialCharacters: List<ForeverCharacter>,
        activeCharacterId: String?
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(initialCharacters)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeCharacterId)
        )

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())

        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefsFlow.value = UserPreferences(
                "local",
                "local",
                region.code,
                ruleset.apiName,
                faction.name,
                activeCharacterId ?: prefsFlow.value?.activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "char_${charsFlow.value.size + 1}" }
            charsFlow.update { list -> list.filterNot { it.id == id } + character.copy(id = id) }
            return Result.success(id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            charsFlow.update { list -> list.filterNot { it.id == characterId } }
            return Result.success(Unit)
        }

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

    private val fixedNowMs = 1_796_562_000_000L

    private fun drugShaman() = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 47,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun witaPriest() = ForeverCharacter(
        id = "armory_eu_wita_pargur",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 16,
        averageItemLevel = 15,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun drugProfile(guildName: String? = "People Centered Violence") = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
        locale = "en-us",
        characterId = "armory_eu_drug_freeyth",
        cachedCharacter = drugShaman(),
        guildName = guildName,
        lastSuccessfulImportMs = fixedNowMs - 600_000L
    )

    private fun witaProfile(guildName: String? = null) = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita-pargur"),
        locale = "en-us",
        characterId = "armory_eu_wita_pargur",
        cachedCharacter = witaPriest(),
        guildName = guildName,
        lastSuccessfulImportMs = fixedNowMs - 600_000L
    )

    private fun peopleCenteredViolenceSnapshot(
        observedMs: Long = fixedNowMs - 14 * 60_000L,
        extraMembers: Boolean = false
    ): GuildSnapshot {
        val base = listOf(
            GuildRosterMemberSnapshot(
                characterSlug = "drug-freeyth",
                name = "Drug Freeyth",
                level = 52,
                wowClass = WowClass.SHAMAN,
                rankId = 0,
                rankName = "Guild Master",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "gloria-lewiz",
                name = "Gloria Lewiz",
                level = 60,
                wowClass = WowClass.WARLOCK,
                rankId = 1,
                rankName = "Officer",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "gloria-lewiz")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "mira-storm",
                name = "Mira Storm",
                level = 54,
                wowClass = WowClass.DRUID,
                rankId = 2,
                rankName = "Raider",
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "mira-storm")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "elorah-dahna",
                name = "Elorah Dahna",
                level = 1,
                wowClass = WowClass.SHAMAN,
                rankId = 3,
                rankName = "Initiate",
                armoryUrl = null
            )
        )
        val extras = if (extraMembers) {
            listOf(
                GuildRosterMemberSnapshot("torgar-iron", "Torgar Iron", 50, WowClass.WARRIOR, 2, "Raider", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "torgar-iron")),
                GuildRosterMemberSnapshot("sable-quill", "Sable Quill", 49, WowClass.PRIEST, 2, "Raider", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "sable-quill")),
                GuildRosterMemberSnapshot("korga-axe", "Korga Axe", 48, WowClass.HUNTER, 2, "Member", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "korga-axe")),
                GuildRosterMemberSnapshot("vesper-shade", "Vesper Shade", 44, WowClass.ROGUE, 2, "Member", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "vesper-shade")),
                GuildRosterMemberSnapshot("bram-ash", "Bram Ash", 37, WowClass.MAGE, 3, "Member", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "bram-ash")),
                GuildRosterMemberSnapshot("nora-moss", "Nora Moss", 29, WowClass.DRUID, 3, "Member", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "nora-moss")),
                GuildRosterMemberSnapshot("zara-spark", "Zara Spark", 21, WowClass.MAGE, 3, "Initiate", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "zara-spark")),
                GuildRosterMemberSnapshot("bren-oak", "Bren Oak", 14, WowClass.WARRIOR, 3, "Initiate", armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "bren-oak"))
            )
        } else emptyList()
        val all = base + extras
        return GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = all.size,
            members = all,
            observedAtEpochMs = observedMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true,
            checkedMemberCount = all.size
        )
    }

    private fun quietGuildRecord(extraMembers: Boolean = false): FollowedGuildRecord {
        val snap1 = peopleCenteredViolenceSnapshot(fixedNowMs - 2 * 3_600_000L, extraMembers)
        val snap2 = peopleCenteredViolenceSnapshot(fixedNowMs - 14 * 60_000L, extraMembers)
        return GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2)
    }

    @Test
    fun guild_selection_prefers_verified_region_and_slug_and_never_silently_falls_back() {
        val drug = drugShaman()
        val wita = witaPriest()
        val euPcv = quietGuildRecord()
        val usPcvSnap = peopleCenteredViolenceSnapshot().copy(
            guildKey = GuildLedger.guildKey(WowRegion.US, "people-centered-violence"),
            region = WowRegion.US
        )
        val usPcv = GuildLedger.recordSync(null, usPcvSnap)

        // 1. Drug (EU <People Centered Violence>) resolves EU record, never US record
        val drugSel = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = drug,
            savedArmoryProfile = drugProfile(),
            followedGuilds = listOf(usPcv, euPcv)
        )
        assertEquals(euPcv.guildKey, drugSel.resolvedGuild?.guildKey)
        assertFalse(drugSel.isManuallySelected)

        // 2. If only US record is followed, Drug EU must NOT silently cross-region match
        val crossRegionSel = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = drug,
            savedArmoryProfile = drugProfile(),
            followedGuilds = listOf(usPcv)
        )
        assertNull(crossRegionSel.resolvedGuild)
        assertTrue(crossRegionSel.needsFollowVerifiedGuild)
        assertTrue(crossRegionSel.hasOtherFollowedGuilds)

        // 3. Wita (no verified guild) must NOT silently inherit Drug's followed guild via firstOrNull()
        val witaSel = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = wita,
            savedArmoryProfile = witaProfile(null),
            followedGuilds = listOf(euPcv)
        )
        assertNull(witaSel.resolvedGuild)
        assertTrue(witaSel.hasOtherFollowedGuilds)
        assertNull(GuildLedger.campfireGuildRowSummary(witaSel, isOffline = false, nowMs = fixedNowMs))

        // 4. Wita with explicit manual selection resolves EU record AND labels it manually selected,
        // while Campfire still hides the card when the guild has 0 recent changes
        val witaManual = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = wita,
            savedArmoryProfile = witaProfile(null),
            followedGuilds = listOf(euPcv),
            manualSelectedGuildKey = euPcv.guildKey
        )
        assertEquals(euPcv.guildKey, witaManual.resolvedGuild?.guildKey)
        assertTrue(witaManual.isManuallySelected)
        assertNull(GuildLedger.campfireGuildRowSummary(witaManual, isOffline = false, nowMs = fixedNowMs))

        // 5. When recent dated guild changes exist (< 7 days), Campfire summary surfaces them with relative age
        val changedSnap = peopleCenteredViolenceSnapshot(fixedNowMs - 2 * 3_600_000L).let { snap ->
            snap.copy(
                members = snap.members.map {
                    if (it.normalizedSlug == "drug-freeyth") it.copy(level = 53) else it
                }
            )
        }
        val changedGuild = GuildLedger.recordSync(euPcv, changedSnap)
        val witaManualChanged = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = wita,
            savedArmoryProfile = witaProfile(null),
            followedGuilds = listOf(changedGuild),
            manualSelectedGuildKey = changedGuild.guildKey
        )
        val witaManualRow = GuildLedger.campfireGuildRowSummary(witaManualChanged, isOffline = false, nowMs = fixedNowMs)
        assertNotNull(witaManualRow)
        assertEquals("People Centered Violence", witaManualRow!!.title)
        assertTrue(witaManualRow.subtitle.contains("Drug Freeyth reached Lv 53"))
        assertEquals("2h ago", witaManualRow.ageLabel)
        assertTrue(witaManualRow.isManuallySelected)
    }

    @Test
    fun partial_roster_preserves_complete_baseline_across_repeated_partial_syncs_and_never_promotes_lv1() {
        val complete = peopleCenteredViolenceSnapshot(fixedNowMs - 7_200_000L)
        val baseline = GuildLedger.recordSync(null, complete)

        val partial1 = GuildSnapshot(
            guildKey = complete.guildKey,
            slug = complete.slug,
            name = complete.name,
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                complete.members[0], // Drug Lv 52
                complete.members[3]  // Elorah Lv 1
            ),
            observedAtEpochMs = fixedNowMs - 3_600_000L,
            guildUrl = complete.guildUrl,
            isComplete = false,
            checkedMemberCount = 2
        )
        val afterPartial1 = GuildLedger.recordSync(baseline, partial1)
        val afterPartial2 = GuildLedger.recordSync(
            afterPartial1,
            partial1.copy(observedAtEpochMs = fixedNowMs - 600_000L)
        )

        // Complete baseline preserved even after TWO consecutive partial syncs
        assertEquals(4, afterPartial2.lastCompleteSnapshot?.members?.size)
        assertEquals(4, afterPartial2.latest?.members?.size)
        assertEquals(2, afterPartial2.latest?.checkedMemberCount)
        assertTrue(afterPartial2.latest!!.isPartialRoster)
        assertTrue("Partial syncs must never fabricate departures", afterPartial2.lastMilestones.isEmpty())

        // Campfire stays hidden when partial syncs produce zero guild changes (never shows duplicate Last checked row)
        val sel = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = drugShaman(),
            savedArmoryProfile = drugProfile(),
            followedGuilds = listOf(afterPartial2)
        )
        assertNull(GuildLedger.campfireGuildRowSummary(sel, isOffline = false, nowMs = fixedNowMs))

        // ±5 level filter on partial 2-of-4 snapshot (Drug Lv 52 + Elorah Lv 1) must NEVER promote Elorah Lv 1
        val filtered = GuildLedger.filterGuildRoster(
            snapshot = partial1,
            query = "",
            nearLevelOnly = true,
            activeLevel = 52,
            activeCharacterName = "Drug Freeyth",
            activeCharacterSlug = "drug-freeyth"
        )
        assertTrue("Distant Lv 1 must never be promoted as a nearby leveling match", filtered.members.isEmpty())
    }

    @Test
    fun full_phone_journey_drug_campfire_to_guild_search_inspect_back_twice_and_wita_switch() {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)

        val drug = drugShaman()
        val wita = witaPriest()
        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugProfile())
        store.saveArmoryProfile(witaProfile(null))
        store.saveFollowedGuild(quietGuildRecord(extraMembers = true))

        var guildFetchCalls = 0
        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            armoryLinkClient = ForeverArmoryLinkClient(htmlFetcher = { error("Should not fetch for Elorah (no public URL)") }),
            clockMillis = { fixedNowMs },
            autoFetchOnInit = false,
            guildFetcher = { _, _, _ ->
                guildFetchCalls += 1
                GuildFetchResult.Failure("Offline in test", "offline")
            }
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        // 1. Bottom bar has 4 destinations: Campfire, Gold, Gear, Guild
        composeRule.onNodeWithTag("nav_tab_campfire").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_make_gold").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_sim").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed()

        // 2. Campfire hides the guild card completely when there are 0 recent guild changes (no duplicate nav row)
        composeRule.onAllNodesWithTag("campfire_guild_btn").assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_snapshot_guild").assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_guild_entry_row").assertCountEquals(0)

        // 3. Tap Guild bottom nav tab -> opens dedicated Guild screen without triggering any scan
        composeRule.onNodeWithTag("nav_tab_guild").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)
        assertEquals("Opening Guild must NOT trigger a sync", 0, guildFetchCalls)
        composeRule.onNodeWithTag("guild_header_name").assertTextContains("People Centered Violence")
        composeRule.onAllNodesWithTag("guild_manual_badge").assertCountEquals(0)

        // 3b. Scroll down to bottom of 12-member roster, inspect Elorah, press Back -> scroll stays at bottom
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("elorah-dahna")
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guildmate_readonly_sheet").assertIsDisplayed()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertNull(vm.uiState.value.inspectedGuildmate)
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").assertIsDisplayed()

        // Scroll back to search bar, search for "Elorah", inspect, and verify Back twice
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_roster_search_input").performTextInput("Elorah")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").performClick()
        composeRule.waitForIdle()
        assertEquals("elorah-dahna", vm.uiState.value.inspectedGuildmate?.member?.normalizedSlug)
        composeRule.onNodeWithTag("guildmate_readonly_sheet").assertIsDisplayed()

        // 5. Back #1 -> dismisses read-only sheet, preserves Guild screen & search query, triggers 0 scans
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertNull(vm.uiState.value.inspectedGuildmate)
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)
        composeRule.onNodeWithTag("guild_roster_search_input").assertTextContains("Elorah")
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").assertIsDisplayed()
        assertEquals("Returning from profile must NOT trigger a sync", 0, guildFetchCalls)

        // 6. Refresh failure leaves cached roster usable
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_refresh_details_btn").performClick()
        composeRule.waitForIdle()
        assertEquals(1, guildFetchCalls)
        composeRule.onNodeWithTag("guild_refresh_inline_error").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_sync_error")
        composeRule.onNodeWithTag("guild_sync_error").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("elorah-dahna")
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna").assertIsDisplayed()

        // 7. Back #2 -> returns to Campfire (and reopening Guild triggers 0 additional scans)
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        assertEquals(MaruTab.CAMPFIRE, vm.uiState.value.selectedTab)
        composeRule.onNodeWithTag("nav_tab_guild").performClick()
        composeRule.waitForIdle()
        assertEquals("Reopening Guild must NOT trigger another scan", 1, guildFetchCalls)

        // Return to Campfire and switch to Wita (no verified guild)
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        vm.selectCharacter(wita.id)
        composeRule.waitForIdle()

        // 8. Wita must NOT silently inherit Drug's guild on Campfire or Guild
        composeRule.onAllNodesWithTag("campfire_guild_entry_row").assertCountEquals(0)
        composeRule.onNodeWithTag("nav_tab_guild").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_selection_required_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_choose_option_people-centered-violence").performClick()
        composeRule.waitForIdle()

        // 9. Manually selected guild is explicitly labeled on the Guild screen
        composeRule.onNodeWithTag("guild_header_name").assertTextContains("People Centered Violence")
        composeRule.onNodeWithTag("guild_manual_badge").assertIsDisplayed()
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        // Still quiet (0 changes), so Campfire stays clean and calm
        composeRule.onAllNodesWithTag("campfire_guild_entry_row").assertCountEquals(0)
    }

    @Test
    fun render_two_360dp_phone_width_screens_campfire_and_quiet_guild() {
        // Simulate online device connectivity for clean quiet-day renders
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)

        val renderNow = System.currentTimeMillis()
        val snap1 = peopleCenteredViolenceSnapshot(renderNow - 2 * 3_600_000L, extraMembers = true)
        val snap2 = peopleCenteredViolenceSnapshot(renderNow - 14 * 60_000L, extraMembers = true)
        val quietGuild = GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2)

        val drug = drugShaman()
        val wita = witaPriest()
        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugProfile().copy(lastSuccessfulImportMs = renderNow - 600_000L))
        store.saveArmoryProfile(witaProfile(null).copy(lastSuccessfulImportMs = renderNow - 600_000L))
        store.saveFollowedGuild(quietGuild)

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { renderNow },
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        val outDir = File("build/reports/guild_renders").apply { mkdirs() }

        // Render 1: Quieter Campfire with NO redundant guild row on a quiet day
        composeRule.onAllNodesWithTag("campfire_guild_entry_row").assertCountEquals(0)
        captureActivityPng(File(outDir, "campfire_single_guild_row_360dp.png"))

        // Render 2: Dedicated Guild screen on a quiet day (header, refresh, search, ±5 filter, cached roster)
        composeRule.onNodeWithTag("nav_tab_guild").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_header_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_roster_search_input").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_near_level_filter_chip").assertIsDisplayed()
        captureActivityPng(File(outDir, "guild_screen_quiet_day_360dp.png"))
    }

    private fun captureActivityPng(outFile: File) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        val decor = composeRule.activity.window.decorView
        val width = decor.width.coerceAtLeast(1)
        val height = decor.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        composeRule.runOnUiThread {
            decor.draw(canvas)
        }
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        assertTrue("Expected non-empty render at ${outFile.absolutePath}", outFile.exists() && outFile.length() > 1000L)
    }

    @Test
    fun campfire_guild_changes_card_shows_dated_changes_navigates_and_hides_after_7_days() {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)

        val currentNow = System.currentTimeMillis()
        val snap1 = peopleCenteredViolenceSnapshot(currentNow - 5 * 3_600_000L)
        val snap2 = snap1.copy(
            observedAtEpochMs = currentNow - 2 * 3_600_000L,
            members = snap1.members.map {
                if (it.normalizedSlug == "drug-freeyth") it.copy(level = 53) else it
            }
        )
        // Subsequent quiet sync at -10m must keep the 2h-old milestones intact
        val snap3Quiet = snap2.copy(observedAtEpochMs = currentNow - 10 * 60_000L)
        val guildWithChange = GuildLedger.recordSync(
            GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2),
            snap3Quiet
        )

        val drug = drugShaman()
        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugProfile().copy(lastSuccessfulImportMs = currentNow - 600_000L))
        store.saveFollowedGuild(guildWithChange)

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { currentNow },
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_title", useUnmergedTree = true).assertTextContains("People Centered Violence")
        composeRule.onNodeWithTag("campfire_guild_entry_subtitle", useUnmergedTree = true)
            .assertTextContains("Drug Freeyth reached Lv 53", substring = true)
        composeRule.onNodeWithTag("campfire_guild_entry_age", useUnmergedTree = true)
            .assertTextContains("2h ago", substring = true)

        // Tapping the dated guild changes row navigates straight to Guild tab
        composeRule.onNodeWithTag("campfire_guild_entry_row").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)

        // Verify expiration after 7 days hides the Campfire summary cleanly
        val expiredNow = guildWithChange.milestonesObservedAtEpochMs()!! + GuildLedger.MILESTONE_EXPIRY_MS + 60_000L
        assertNull(
            GuildLedger.campfireGuildRowSummary(
                selection = GuildLedger.resolveActiveGuildSelection(drug, drugProfile(), listOf(guildWithChange)),
                isOffline = false,
                nowMs = expiredNow
            )
        )
    }
}
