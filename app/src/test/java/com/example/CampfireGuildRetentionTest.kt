package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneSnapshot
import com.example.data.AttuneToonRecord
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildLedger
import com.example.data.GuildMilestoneKind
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
import com.example.ui.components.GuildHallSemantics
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class CampfireGuildRetentionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val hourMs = 3_600_000L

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
        ): Result<Unit> = Result.success(Unit)

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "char_${charsFlow.value.size + 1}" }
            charsFlow.update { list -> list.filterNot { it.id == id } + character.copy(id = id) }
            return Result.success(id)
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

    private fun member(slug: String, name: String, level: Int, wowClass: WowClass) =
        GuildRosterMemberSnapshot(
            characterSlug = slug,
            name = name,
            level = level,
            wowClass = wowClass,
            rankId = 2,
            rankName = "Raider",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, slug)
        )

    private fun guildSnap(observedAtMs: Long, members: List<GuildRosterMemberSnapshot>) =
        GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = observedAtMs
        )

    private fun selectionFor(record: com.example.data.FollowedGuildRecord) =
        GuildLedger.resolveActiveGuildSelection(
            activeCharacter = drugShaman(),
            savedArmoryProfile = SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = "armory_eu_drug_freeyth",
                cachedCharacter = drugShaman(),
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = record.lastCheckedAtEpochMs ?: 0L
            ),
            followedGuilds = listOf(record)
        )

    @Test
    fun campfireRetention_hidesJoinsAfter8HoursAndLevelUpsAfter24Hours_whilePreservingGuildTab() {
        val nowMs = 1_796_600_000_000L
        val drug = member("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN)
        val kael = member("kael-arrow", "Kael Arrow", 43, WowClass.HUNTER)
        val oldJoiner = member("vex-shadow", "Vex Shadow", 10, WowClass.WARLOCK)
        val recentJoiner = member("mira-dawn", "Mira Dawn", 18, WowClass.PRIEST)

        // Baseline -> 25h old level-up -> 9h old join -> 2h old join
        val baseline = guildSnap(nowMs - 48L * hourMs, listOf(drug, kael))
        val levelUp25h = guildSnap(nowMs - 25L * hourMs, listOf(drug, kael.copy(level = 44)))
        val join9h = guildSnap(nowMs - 9L * hourMs, listOf(drug, kael.copy(level = 44), oldJoiner))
        val join2h = guildSnap(nowMs - 2L * hourMs, listOf(drug, kael.copy(level = 44), oldJoiner, recentJoiner))

        var rec = GuildLedger.recordSync(null, baseline)
        rec = GuildLedger.recordSync(rec, levelUp25h)
        rec = GuildLedger.recordSync(rec, join9h)
        rec = GuildLedger.recordSync(rec, join2h)

        // Guild tab still retains all 3 events (25h level-up, 9h join, 2h join)
        val guildFeed = rec.recentMilestones(nowMs)
        assertEquals(3, guildFeed.size)

        // Campfire excludes the 9h join (> 8h) and 25h level-up (> 24h), keeping only the 2h join
        val campfireFeed = rec.campfireRecentMilestones(nowMs)
        assertEquals(1, campfireFeed.size)
        assertEquals(GuildMilestoneKind.JOINED, campfireFeed.single().kind)
        assertEquals("mira-dawn", campfireFeed.single().characterSlug)

        val summary = GuildLedger.campfireGuildRowSummary(selectionFor(rec), isOffline = false, nowMs = nowMs)
        assertNotNull(summary)
        assertEquals(1, summary!!.eventLines.size)
        assertTrue(summary.subtitle.contains("Mira Dawn joined"))
        assertEquals("2h ago", summary.ageLabel)
        assertNotNull(GuildLedger.latestGuildEventKey(rec, nowMs))

        // At 8h + 1ms after the recent join, Campfire drops it automatically too
        val after8hNow = (nowMs - 2L * hourMs) + GuildLedger.CAMPFIRE_JOIN_EXPIRY_MS + 1L
        assertTrue(rec.campfireRecentMilestones(after8hNow).isEmpty())
        assertNull(GuildLedger.campfireGuildRowSummary(selectionFor(rec), isOffline = false, nowMs = after8hNow))
        assertNull(GuildLedger.latestGuildEventKey(rec, after8hNow))
        // Still preserved on the Guild tab (only ~10h old)
        assertEquals(3, rec.recentMilestones(after8hNow).size)

        // Level-up at 23h stays visible on Campfire, then hides once > 24h
        val recentLevelRec = GuildLedger.recordSync(
            GuildLedger.recordSync(null, baseline),
            guildSnap(nowMs - 23L * hourMs, listOf(drug, kael.copy(level = 44)))
        )
        assertEquals(1, recentLevelRec.campfireRecentMilestones(nowMs).size)
        assertNotNull(
            GuildLedger.latestGuildmateLevelUp(
                guild = recentLevelRec,
                nowMs = nowMs,
                activeCharacterName = "Drug Freeyth",
                maxAgeMs = GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
            )
        )
        val after24hNow = (nowMs - 23L * hourMs) + GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS + 1L
        assertTrue(recentLevelRec.campfireRecentMilestones(after24hNow).isEmpty())
        assertNull(
            GuildLedger.latestGuildmateLevelUp(
                guild = recentLevelRec,
                nowMs = after24hNow,
                activeCharacterName = "Drug Freeyth",
                maxAgeMs = GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
            )
        )
        // Guild tab still shows the 24h+1ms level-up
        assertEquals(1, recentLevelRec.recentMilestones(after24hNow).size)
    }

    @Test
    fun campfireUi_excludesJoinOlderThan8Hours_keeps2HourJoin_andHasNoClearButton() {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)

        val currentNow = System.currentTimeMillis()
        val drug = drugShaman()
        val drugMember = member("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN)
        val expiredJoiner = member("vex-shadow", "Vex Shadow", 10, WowClass.WARLOCK)
        val recentJoiner = member("mira-dawn", "Mira Dawn", 18, WowClass.PRIEST)

        val snap0 = guildSnap(currentNow - 24L * hourMs, listOf(drugMember))
        val snapOldJoin = guildSnap(currentNow - 9L * hourMs, listOf(drugMember, expiredJoiner))
        val snapRecentJoin = guildSnap(currentNow - 2L * hourMs, listOf(drugMember, expiredJoiner, recentJoiner))

        var rec = GuildLedger.recordSync(null, snap0)
        rec = GuildLedger.recordSync(rec, snapOldJoin)
        rec = GuildLedger.recordSync(rec, snapRecentJoin)

        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = drug.id,
                cachedCharacter = drug,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = currentNow - 15L * 60_000L
            )
        )
        store.saveFollowedGuild(rec)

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

        // Campfire shows the 2h-old join and hides the 9h-old join automatically, with no Clear button
        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_subtitle", useUnmergedTree = true)
            .assertTextContains("Mira Dawn joined People Centered Violence", substring = true)
        composeRule.onNodeWithTag("campfire_guild_entry_age", useUnmergedTree = true)
            .assertTextEquals("2h ago")
        composeRule.onAllNodesWithTag("campfire_guild_event_row_1", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Vex Shadow", substring = true, useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithText("Clear", substring = false, useUnmergedTree = true)
            .assertCountEquals(0)

        // Guild tab still retains BOTH the 2h-old and 9h-old joins
        composeRule.onNodeWithTag("campfire_guild_entry_row").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_observation_status")
        composeRule.onNodeWithTag("guild_milestones_header")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("Confirmed changes")
        composeRule.onNodeWithTag("guild_milestone_detail_0", useUnmergedTree = true)
            .assertTextEquals("Lv 18 Priest · Observed 2h ago")
        composeRule.onNodeWithTag("guild_milestone_1")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("guild_milestone_detail_1", useUnmergedTree = true)
            .assertTextEquals("Lv 10 Warlock · Observed 9h ago")
    }

    @Test
    fun backgroundResume_advancesClock_expires24hGuildCelebration_updatesAges_andPreservesBookmark() {
        val t0 = 1_797_700_000_000L
        val eventTime = t0 + 1 * hourMs
        var currentNow = eventTime + 23 * hourMs

        val drug = ForeverCharacter(
            id = "drug_resume",
            name = "Drug",
            level = 54,
            wowClass = WowClass.SHAMAN,
            faction = WowFaction.HORDE,
            region = WowRegion.EU,
            ruleset = WowRuleset.FOREVER,
            sourceType = CharacterSourceType.ARMORY_LINKED,
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
        )
        val snapBefore = GuildSnapshot(
            region = WowRegion.EU,
            guildSlug = "people-centered-violence",
            guildName = "People Centered Violence",
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            members = listOf(
                GuildRosterMemberSnapshot(
                    name = "Drug",
                    slug = "drug-freeyth",
                    level = 54,
                    wowClass = WowClass.SHAMAN,
                    rankName = "Officer",
                    rankId = 1
                ),
                GuildRosterMemberSnapshot(
                    name = "Wita",
                    slug = "wita",
                    level = 51,
                    wowClass = WowClass.PRIEST,
                    rankName = "Member",
                    rankId = 2
                )
            ),
            fetchedAtMillis = t0
        )
        val snapLevelUp = snapBefore.copy(
            members = listOf(
                snapBefore.members[0],
                snapBefore.members[1].copy(level = 52)
            ),
            fetchedAtMillis = eventTime
        )
        var guild = GuildLedger.recordSync(null, snapBefore)
        guild = GuildLedger.recordSync(guild, snapLevelUp)

        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = drug.id,
                cachedCharacter = drug,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = eventTime
            )
        )
        store.saveFollowedGuild(guild)
        val surveySec = (currentNow - 23 * hourMs) / 1000L
        store.saveAttuneSnapshot(
            AttuneSnapshot(
                syncedAtMs = t0,
                addonVersion = "16001-52",
                toons = listOf(
                    AttuneToonRecord(
                        tableKey = "Drug",
                        name = "Drug",
                        wowClass = WowClass.SHAMAN,
                        faction = WowFaction.HORDE,
                        region = WowRegion.EU,
                        realm = "Freeyth",
                        surveyEpochSec = surveySec,
                        addonVersion = "16001-52"
                    )
                )
            )
        )

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { currentNow },
            autoFetchOnInit = false
        )

        // Start paused/backgrounded while the level-up is 23h old, then open Maru
        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        // 1. Before backgrounding (23h old): Campfire surfaces the fresh guild level-up & 24h age
        composeRule.onNodeWithTag("campfire_guild_moment").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_age", useUnmergedTree = true)
            .assertTextEquals("23h ago")
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 23h ago", substring = true)

        // 2. Background for 3 hours (event is now 26h old, past the 24h celebration window)
        composeRule.runOnIdle {
            val registry = composeRule.activity.lifecycle as? LifecycleRegistry
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            currentNow += 3 * hourMs
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()

        // Campfire drops the now-expired 26h-old level-up and refreshes Attune survey age without any sync/network call
        composeRule.onAllNodesWithTag("campfire_guild_moment", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_guild_entry_row", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_list")
            .performScrollToNode(hasTestTag("campfire_attune_card"))
        composeRule.onNodeWithTag("campfire_attune_survey_age")
            .assertTextContains("Surveyed 1d ago", substring = true)

        // 3. Open Guild tab: historical ledger bookmark stays preserved, age updates to 1d ago,
        // and no 24h celebration fires on the stale event.
        composeRule.runOnIdle { vm.selectTab(MaruTab.GUILD) }
        composeRule.waitForIdle()

        val diagnosticsMatcher = SemanticsMatcher("guildHallDiagnostics contains bookmark:true|levelUpCelebrations:0") { node ->
            val diag = node.config.getOrElseNullable(GuildHallSemantics.diagnostics) { null } ?: return@SemanticsMatcher false
            diag.contains("bookmark:true") && diag.contains("levelUpCelebrations:0")
        }
        composeRule.onNodeWithTag("guild_hall_scene_card").assert(diagnosticsMatcher)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_observation_status")
        composeRule.onNodeWithTag("guild_milestone_detail_0", useUnmergedTree = true)
            .assertTextContains("Observed 1d ago", substring = true)

        // Verify the historical event was never marked seen as a celebrated 24h event
        val sceneState26h = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = currentNow,
            activeCharacterName = drug.name
        )
        assertFalse(sceneState26h.isFreshLevelUpForCelebration)
        assertTrue(sceneState26h.hasLedgerBookmark)
        assertFalse(
            sceneState26h.levelUpSeenKey in vm.uiState.value.acknowledgedArrivalKeys
        )
    }

    @Test
    fun guildTab_backgroundedAt23h_resumedAt26h_doesNotCelebrateAndPreservesBookmark() {
        val t0 = 1_797_700_000_000L
        val eventTime = t0 + 1 * hourMs
        var currentNow = eventTime + 23 * hourMs

        val drug = ForeverCharacter(
            id = "drug_guild_resume",
            name = "Drug",
            level = 54,
            wowClass = WowClass.SHAMAN,
            faction = WowFaction.HORDE,
            region = WowRegion.EU,
            ruleset = WowRuleset.FOREVER,
            sourceType = CharacterSourceType.ARMORY_LINKED,
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
        )
        val snapBefore = GuildSnapshot(
            region = WowRegion.EU,
            guildSlug = "people-centered-violence",
            guildName = "People Centered Violence",
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            members = listOf(
                GuildRosterMemberSnapshot(
                    name = "Drug",
                    slug = "drug-freeyth",
                    level = 54,
                    wowClass = WowClass.SHAMAN,
                    rankName = "Officer",
                    rankId = 1
                ),
                GuildRosterMemberSnapshot(
                    name = "Wita",
                    slug = "wita",
                    level = 51,
                    wowClass = WowClass.PRIEST,
                    rankName = "Member",
                    rankId = 2
                )
            ),
            fetchedAtMillis = t0
        )
        val snapLevelUp = snapBefore.copy(
            members = listOf(
                snapBefore.members[0],
                snapBefore.members[1].copy(level = 52)
            ),
            fetchedAtMillis = eventTime
        )
        var guild = GuildLedger.recordSync(null, snapBefore)
        guild = GuildLedger.recordSync(guild, snapLevelUp)

        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = drug.id,
                cachedCharacter = drug,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = eventTime
            )
        )
        store.saveFollowedGuild(guild)

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { currentNow },
            autoFetchOnInit = false
        )

        // Move lifecycle to STOPPED before switching to Guild so the 23h-old level-up is not yet celebrated
        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            val registry = composeRule.activity.lifecycle as? LifecycleRegistry
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            vm.selectTab(MaruTab.GUILD)
        }
        composeRule.waitForIdle()

        // Advance clock by 3h while backgrounded (now 26h old), then return to foreground
        composeRule.runOnIdle {
            currentNow += 3 * hourMs
            val registry = composeRule.activity.lifecycle as? LifecycleRegistry
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_START)
            registry?.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        }
        composeRule.waitForIdle()

        val diagnosticsMatcher = SemanticsMatcher("guildHallDiagnostics contains bookmark:true|levelUpCelebrations:0") { node ->
            val diag = node.config.getOrElseNullable(GuildHallSemantics.diagnostics) { null } ?: return@SemanticsMatcher false
            diag.contains("bookmark:true") && diag.contains("levelUpCelebrations:0")
        }
        composeRule.onNodeWithTag("guild_hall_scene_card").assert(diagnosticsMatcher)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_observation_status")
        composeRule.onNodeWithTag("guild_milestone_detail_0", useUnmergedTree = true)
            .assertTextContains("Observed 1d ago", substring = true)
    }
}
