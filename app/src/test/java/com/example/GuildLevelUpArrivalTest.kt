package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.CachedGuildMemberProfile
import com.example.data.FollowedGuildRecord
import com.example.data.GuildCharacterPairing
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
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
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.guildObservationStatusItemIndex
import com.example.ui.theme.MaruTheme
import java.io.File
import java.io.FileOutputStream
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
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class GuildLevelUpArrivalTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val guildSlug = "dahna-and-friends"
    private val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
    private val t0 = 1_700_000_000_000L

    private val hero = ForeverCharacter(
        id = "maru_hero",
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
    private val heroProfile = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
        locale = "en-us",
        characterId = hero.id,
        cachedCharacter = hero,
        guildName = "Dahna And Friends"
    )

    private fun member(slug: String, name: String, level: Int, cls: WowClass = WowClass.DRUID) =
        GuildRosterMemberSnapshot(slug, name, level, cls, 1, "Member")

    private fun snapshot(
        at: Long,
        elorah: Int,
        memberCount: Int = 3,
        extra: List<GuildRosterMemberSnapshot> = emptyList(),
        omitElorah: Boolean = false
    ) = GuildSnapshot(
        guildKey = guildKey,
        slug = guildSlug,
        name = "Dahna And Friends",
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = memberCount,
        members = buildList {
            add(member("drug", "Drug", 42, WowClass.SHAMAN))
            if (!omitElorah) add(member("elorah-dahna", "Elorah Dahna", elorah))
            addAll(extra)
        },
        observedAtEpochMs = at,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
    )

    private fun record(vararg snaps: GuildSnapshot): FollowedGuildRecord =
        snaps.fold(null as FollowedGuildRecord?) { acc, s -> GuildLedger.recordSync(acc, s) }!!

    private fun selection(rec: FollowedGuildRecord) = GuildLedger.resolveActiveGuildSelection(
        activeCharacter = hero,
        savedArmoryProfile = heroProfile,
        followedGuilds = listOf(rec),
        fallbackRegion = WowRegion.EU,
        manualSelectedGuildKey = null
    )

    private fun uiState(
        rec: FollowedGuildRecord,
        acked: Set<String> = emptySet(),
        lastSeen: String? = null
    ) = MaruUiState(
        activeCharacter = hero,
        characters = listOf(hero),
        savedArmoryProfile = heroProfile,
        followedGuilds = listOf(rec),
        acknowledgedArrivalKeys = acked,
        lastSeenGuildEventKey = lastSeen
    )

    private fun newVm(
        store: SharedPreferencesPersonalStore,
        fetch: () -> GuildSnapshot?
    ) = MaruViewModel(
        repository = FakeRepo(),
        marketClient = SaddlebagAndNewsClient(),
        personalStore = store,
        autoFetchOnInit = false,
        clockMillis = { t0 + 10_000L },
        guildFetcher = { _, _, _ ->
            fetch()?.let { GuildFetchResult.Success(it) } ?: GuildFetchResult.Failure("Offline.", "No network")
        }
    )

    private fun syncGuild(vm: MaruViewModel, store: SharedPreferencesPersonalStore, expectedSyncCount: Int) {
        vm.followAndSyncGuild(WowRegion.EU, guildSlug, "Dahna And Friends")
        composeRule.waitUntil(5_000) { store.state.value.followedGuilds[guildKey]?.syncCount == expectedSyncCount }
    }

    private fun prefsName() = "guild_levelup_${System.nanoTime()}"

    // ---------- pure ledger rules ----------

    @Test
    fun first_snapshot_missing_level_and_omitted_partial_member_cannot_invent_a_level_up() {
        val now = t0 + 60_000L
        // First snapshot at Lv 21 only establishes a baseline.
        val first = record(snapshot(t0, 21))
        assertNull(GuildLedger.latestGuildmateLevelUp(first, now, "Drug"))

        // Missing level (0) never counts, either as the before or the after observation.
        val missingAfter = record(snapshot(t0, 20), snapshot(t0 + 1_000, 0))
        assertNull(GuildLedger.latestGuildmateLevelUp(missingAfter, now, "Drug"))
        val missingBefore = record(snapshot(t0, 0), snapshot(t0 + 1_000, 21))
        assertNull(GuildLedger.latestGuildmateLevelUp(missingBefore, now, "Drug"))

        // Partial roster that omits Elorah can't invent anything (her cached Lv 20 is preserved).
        val base = record(snapshot(t0, 20, memberCount = 3, extra = listOf(member("pal", "Pal", 30))))
        val partial = GuildLedger.recordSync(
            base,
            snapshot(t0 + 1_000, 20, memberCount = 3, extra = listOf(member("pal", "Pal", 31)), omitElorah = true)
                .copy(isComplete = false, checkedMemberCount = 2)
        )
        val partialEvent = GuildLedger.latestGuildmateLevelUp(partial, now, "Drug")
        assertEquals("Pal", partialEvent?.memberName)
        assertEquals(30, partialEvent?.fromLevel)
        assertEquals(31, partialEvent?.toLevel)
        assertTrue(partial.latest!!.members.any { it.normalizedSlug == "elorah-dahna" && it.level == 20 })

        // A valid known→known increase for a member actually present in a partial roster still counts.
        val partialPresent = GuildLedger.recordSync(
            base,
            snapshot(t0 + 1_000, 21, memberCount = 3).copy(isComplete = false, checkedMemberCount = 2)
        )
        val event = GuildLedger.latestGuildmateLevelUp(partialPresent, now, "Drug")
        assertEquals("Elorah Dahna · 20 → 21", event?.activityLine)
    }

    @Test
    fun own_character_level_up_is_not_a_guild_moment() {
        val rec = record(snapshot(t0, 20), snapshot(t0 + 1_000, 20).let { s ->
            s.copy(members = s.members.map { if (it.normalizedSlug == "drug") it.copy(level = 43) else it })
        })
        assertNull(GuildLedger.latestGuildmateLevelUp(rec, t0 + 60_000L, "Drug"))
        assertNotNull(GuildLedger.latestGuildmateLevelUp(rec, t0 + 60_000L, "Someone Else"))
    }

    // ---------- the exact player flow ----------

    @Test
    fun guild_refresh_surfaces_level_up_near_top_and_guild_visit_leaves_campfire_pending() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SharedPreferencesPersonalStore(context, prefsName())
        var fetched: GuildSnapshot? = snapshot(t0, 20)
        val vm = newVm(store) { fetched }
        syncGuild(vm, store, 1)
        assertTrue(store.state.value.followedGuilds[guildKey]!!.lastMilestones.isEmpty())

        fetched = snapshot(t0 + 5_000, 21)
        syncGuild(vm, store, 2)
        val rec = store.state.value.followedGuilds[guildKey]!!
        val event = GuildLedger.latestGuildmateLevelUp(rec, t0 + 60_000L, "Drug")!!
        assertEquals("Elorah Dahna · 20 → 21", event.activityLine)

        // Visiting Guild marks the shared "seen" key but must not consume the Campfire reaction.
        store.markGuildEventSeen(GuildLedger.latestGuildEventKey(rec, t0 + 60_000L)!!)
        assertEquals(
            event.arrivalKey,
            GuildLedger.pendingGuildLevelUpArrival(selection(rec), "Drug", store.state.value.acknowledgedArrivalKeys, t0 + 60_000L)?.arrivalKey
        )

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = uiState(rec),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.onNodeWithTag("guild_latest_level_up").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_latest_level_up").assertTextEquals("Elorah Dahna · 20 → 21")
        // Single level-up must not be duplicated in the artwork badge or in a second Confirmed changes card below
        composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
            .assert(SemanticsMatcher("distinct hall status") { node ->
                val text = node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                    ?.joinToString(" ") { it.text }.orEmpty()
                !text.contains("level-up", ignoreCase = true)
            })
        composeRule.onAllNodesWithTag("guild_milestones_section").assertCountEquals(0)
        val header = composeRule.onNodeWithTag("guild_header_card").getUnclippedBoundsInRoot()
        val row = composeRule.onNodeWithTag("guild_latest_level_up").getUnclippedBoundsInRoot()
        assertTrue("level-up sits below the header", row.top >= header.bottom)
        assertTrue("and high on a phone screen", row.bottom.value < 520f)
        composeRule.onAllNodesWithTag("guild_pair_card").assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_active_partner_chip").assertCountEquals(0)
        capture("guild_levelup_360dp.png")
    }

    @Test
    fun unchanged_campfire_sync_then_offline_reopen_reacts_once_and_never_replays() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefs = prefsName()
        val store1 = SharedPreferencesPersonalStore(context, prefs)
        var fetched: GuildSnapshot? = snapshot(t0, 20)
        val vm1 = newVm(store1) { fetched }
        syncGuild(vm1, store1, 1)
        fetched = snapshot(t0 + 5_000, 21)
        syncGuild(vm1, store1, 2) // discovered on Guild
        val discovered = store1.state.value.followedGuilds[guildKey]!!
        store1.markGuildEventSeen(GuildLedger.latestGuildEventKey(discovered, t0 + 60_000L)!!)

        // Later unchanged sync (e.g. Campfire Sync All) keeps the pending event.
        fetched = snapshot(t0 + 8_000, 21)
        syncGuild(vm1, store1, 3)
        val afterUnchanged = store1.state.value.followedGuilds[guildKey]!!
        assertEquals(discovered.lastMilestones, afterUnchanged.lastMilestones)
        assertTrue(store1.state.value.acknowledgedArrivalKeys.isEmpty())

        // Leave Guild, restart the app, open directly on Campfire offline.
        val store2 = SharedPreferencesPersonalStore(context, prefs)
        val reopened = store2.state.value.followedGuilds[guildKey]!!
        val key = GuildLedger.latestGuildmateLevelUp(reopened, t0 + 60_000L, "Drug")!!.arrivalKey
        var state by mutableStateOf(uiState(reopened, store2.state.value.acknowledgedArrivalKeys, store2.state.value.lastSeenGuildEventKey))
        var acknowledgeCalls = 0
        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = state,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onAcknowledgeArrival = {
                        acknowledgeCalls++
                        store2.acknowledgeHearthArrival(it)
                        state = state.copy(acknowledgedArrivalKeys = store2.state.value.acknowledgedArrivalKeys)
                    },
                    isOfflineOverride = true,
                    reducedMotionOverride = true,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_guild_moment").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_moment_line", useUnmergedTree = true).assertTextEquals("Elorah reached Lv 21. Word travels.")
        composeRule.onNodeWithTag("campfire_guild_moment_detail", useUnmergedTree = true).assertTextEquals("Elorah Dahna · Lv 20 → 21")
        assertEquals("acknowledged exactly once", 1, acknowledgeCalls)
        assertTrue(key in store2.state.value.acknowledgedArrivalKeys)
        capture("campfire_guild_moment_360dp.png")

        // Reopening Campfire after acknowledgement: activity stays on Guild, no replay.
        val store3 = SharedPreferencesPersonalStore(context, prefs)
        val later = store3.state.value.followedGuilds[guildKey]!!
        assertNull(GuildLedger.pendingGuildLevelUpArrival(selection(later), "Drug", store3.state.value.acknowledgedArrivalKeys, t0 + 120_000L))
        assertNotNull(GuildLedger.latestGuildmateLevelUp(later, t0 + 120_000L, "Drug"))
    }

    @Test
    fun campfire_after_acknowledgement_shows_no_guild_moment() {
        val rec = record(snapshot(t0, 20), snapshot(t0 + 5_000, 21))
        val key = GuildLedger.latestGuildmateLevelUp(rec, t0 + 60_000L, "Drug")!!.arrivalKey
        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = uiState(rec, acked = setOf(key)),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    isOfflineOverride = true,
                    reducedMotionOverride = true,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("campfire_guild_moment").assertCountEquals(0)
    }

    @Test
    fun levelUpShortcut_withMultipleEventsAndOffscreenActivity_landsDirectlyOnObservationStatus() {
        val extraBefore = listOf(
            member("bram", "Bram", 34, WowClass.WARRIOR),
            member("mira", "Mira", 48, WowClass.PRIEST),
            member("torin", "Torin", 52, WowClass.HUNTER),
            member("sable", "Sable", 44, WowClass.ROGUE),
            member("orin", "Orin", 55, WowClass.MAGE),
            member("kela", "Kela", 41, WowClass.WARLOCK),
            member("fenn", "Fenn", 39, WowClass.PALADIN),
            member("talia", "Talia", 50, WowClass.SHAMAN)
        )
        val extraAfter = extraBefore.map { m ->
            if (m.normalizedSlug == "bram") m.copy(level = 35) else m
        }
        val rec = record(
            snapshot(t0, elorah = 20, memberCount = 10, extra = extraBefore),
            snapshot(t0 + 5_000L, elorah = 21, memberCount = 10, extra = extraAfter)
        )
        assertTrue(
            "Fixture must contain >1 milestone so shortcut promises recent guild activity",
            rec.recentMilestones(t0 + 60_000L).size > 1
        )

        // A full set of guild professions makes the card below the roster tall.
        val cachedProfiles = listOf(
            "elorah-dahna" to listOf("Alchemy" to 225, "Herbalism" to 240),
            "bram" to listOf("Blacksmithing" to 215, "Mining" to 230),
            "mira" to listOf("Enchanting" to 275, "Tailoring" to 260),
            "torin" to listOf("Engineering" to 280, "Leatherworking" to 245),
            "sable" to listOf("Skinning" to 300, "Alchemy" to 210),
            "orin" to listOf("Alchemy" to 290, "Tailoring" to 295),
            "kela" to listOf("Alchemy" to 260, "Enchanting" to 250),
            "fenn" to listOf("Alchemy" to 205, "Blacksmithing" to 240),
            "talia" to listOf("Alchemy" to 270, "Leatherworking" to 275)
        ).associate { (slug, profs) ->
            val key = GuildPlanning.memberKey(WowRegion.EU, slug)
            val m = rec.latest!!.members.first { it.normalizedSlug == slug }
            key to CachedGuildMemberProfile(
                memberKey = key,
                characterSlug = slug,
                region = WowRegion.EU,
                name = m.name,
                level = m.level,
                wowClass = m.wowClass,
                professions = profs.map { (pName, skill) ->
                    ArmoryProfessionSnapshot(
                        name = pName,
                        skillPoints = skill,
                        maxSkillPoints = 300,
                        isPrimary = true
                    )
                },
                lastCheckedAtEpochMs = t0 + 10_000L
            )
        }

        val inspectedMembers = mutableListOf<String>()
        val stateWithTallProfessions = uiState(rec).copy(
            cachedGuildMemberProfiles = cachedProfiles,
            guildSyncError = "Showing cached roster while Armory is unreachable."
        )

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = stateWithTallProfessions,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { member, _, _ -> inspectedMembers.add(member.name) },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.waitForIdle()

        // Expanding Alchemy below the roster must not disturb the shortcut.
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_prof_row_alchemy").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToIndex(0)

        // User taps the level-up shortcut (no direct LazyColumn scrolling in the test).
        composeRule.onNodeWithTag("guild_latest_level_up").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Must land directly on the confirmed recent guild activity section without opening a profile.
        val listTop = composeRule.onNodeWithTag("guild_screen_list").getUnclippedBoundsInRoot().top
        val landedTop = composeRule.onNodeWithTag("guild_observation_status").getUnclippedBoundsInRoot().top
        assertEquals((listTop + 8.dp).value, landedTop.value, 1f)
        composeRule.onNodeWithTag("guild_observation_status").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_milestones_section").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_milestones_header").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_milestone_0").assertIsDisplayed()
        assertEquals("Multi-event shortcut should scroll to activity, not open a member profile", 0, inspectedMembers.size)
    }

    private fun longRosterRecord(): FollowedGuildRecord {
        val before = (1..8).map { member("mate-$it", "Mate $it", 30 + it) }
        val after = before.map { if (it.normalizedSlug == "mate-1") it.copy(level = it.level + 1) else it }
        return record(
            snapshot(t0, elorah = 20, memberCount = 10, extra = before),
            snapshot(t0 + 5_000L, elorah = 21, memberCount = 10, extra = after)
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h3000dp-xhdpi")
    fun professions_sitBetweenTheMemberListAndTheFooter_alsoWhenTheSearchIsEmpty() {
        val rec = longRosterRecord()
        var query by mutableStateOf("")
        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = uiState(rec),
                    searchQuery = query,
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.waitForIdle()
        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()

        val professions = bounds("guild_professions_section")
        assertTrue(bounds("guild_milestones_section").bottom <= bounds("guild_roster_header").top)
        rec.latest!!.members.forEach {
            assertTrue(it.name, bounds("guild_roster_member_${it.normalizedSlug}").bottom <= professions.top)
        }
        assertTrue(professions.bottom <= bounds("guild_online_caveat").top)

        query = "nobody by this name"
        composeRule.waitForIdle()
        val filtered = bounds("guild_professions_section")
        assertTrue(bounds("guild_search_empty").bottom <= filtered.top)
        assertTrue(filtered.bottom <= bounds("guild_online_caveat").top)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun levelUpShortcut_landsOnConfirmedChanges_withAndWithoutPartnerAndSyncError() {
        val rec = longRosterRecord()
        val pairing = GuildCharacterPairing(guildKey, hero.id, "mate-2", "", t0)
        val pairings = mapOf(GuildPlanning.pairingKey(guildKey, hero.id) to pairing)
        var state by mutableStateOf(uiState(rec))
        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = state,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = t0 + 60_000L
                )
            }
        }
        for (hasPartner in listOf(false, true)) {
            for (hasError in listOf(false, true)) {
                val case = "partner=$hasPartner error=$hasError"
                state = uiState(rec).copy(
                    guildPairings = if (hasPartner) pairings else emptyMap(),
                    guildSyncError = if (hasError) "Showing cached roster." else null
                )
                composeRule.waitForIdle()
                fun assertAtTop(how: String) {
                    val listTop = composeRule.onNodeWithTag("guild_screen_list").getUnclippedBoundsInRoot().top
                    val landedTop = composeRule.onNodeWithTag("guild_observation_status").getUnclippedBoundsInRoot().top
                    assertEquals(" ", (listTop + 8.dp).value, landedTop.value, 1f)
                }

                // The computed index must be the confirmed changes, for when they are not composed yet.
                composeRule.onNodeWithTag("guild_screen_list").performScrollToIndex(
                    guildObservationStatusItemIndex(hasError, hasPartner, hasLatestLevelUp = true)
                )
                assertAtTop("by index")

                composeRule.onNodeWithTag("guild_screen_list").performScrollToIndex(0)
                composeRule.onNodeWithTag("guild_latest_level_up").performClick()
                composeRule.waitForIdle()

                assertAtTop("by tap")
            }
        }
    }

    @Test
    fun levelUpShortcut_withSingleEvent_preservesDirectProfileInspection() {
        val rec = record(snapshot(t0, 20), snapshot(t0 + 5_000L, 21))
        assertEquals(1, rec.recentMilestones(t0 + 60_000L).size)
        val inspectedMembers = mutableListOf<String>()

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = uiState(rec),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { member, _, _ -> inspectedMembers.add(member.name) },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = t0 + 60_000L
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_latest_level_up").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(listOf("Elorah Dahna"), inspectedMembers)
    }

    private fun capture(name: String) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        val dir = File("build/guild-levelup-renders").apply { mkdirs() }
        composeRule.runOnUiThread {
            val root: View = composeRule.activity.window.decorView.rootView
            val bitmap = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            FileOutputStream(File(dir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}

private class FakeRepo : MaruRepository {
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
