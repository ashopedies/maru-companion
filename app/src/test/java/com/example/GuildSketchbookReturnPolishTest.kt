package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryHttpResponse
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.ArmoryProfilePreview
import com.example.data.ArmoryReportedStats
import com.example.data.CachedGuildMemberProfile
import com.example.data.CampfireMemory
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.InMemoryPersonalStore
import com.example.data.LinkedLuaFile
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesReadResult
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyndicatorCharacterSnapshot
import com.example.data.TrainerSpellsLuaParser
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketRadarPreferences
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.MarketRadarCard
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.buildImmutableSketchComparisonSheetData
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.ArmoryScreen
import com.example.ui.screens.CampfirePreviewSamples
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.Dispatchers
import org.junit.After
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

/** One guild refresh, own characters, witnessed milestones, character errors and coming back to the app. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GuildSketchbookReturnPolishTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nowMs = 1_796_600_000_000L
    private val minute = 60_000L
    private val guildKey = GuildLedger.guildKey(WowRegion.EU, "hearth-guild")
    private val vmStore = ViewModelStore()

    @After
    fun tearDown() = vmStore.clear()

    private class FakeRepo(characters: List<ForeverCharacter>) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", characters.first().id)
        )
        private val chars = MutableStateFlow(characters)

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = MutableStateFlow(emptyList())
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefs.update { it?.copy(activeCharacterId = activeCharacterId ?: it.activeCharacterId) }
            return Result.success(Unit)
        }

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

    private fun hero(id: String, name: String, spec: String = "Enhancement") = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = 58,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private val drug = hero("char_drug", "Drug Freeyth")
    private val toren = hero("char_toren", "Toren Vale")

    private fun armoryUrl(slug: String) = GuildLedger.canonicalCharacterUrl(WowRegion.EU, slug)

    private fun savedProfile(hero: ForeverCharacter, slug: String, vararg professions: ArmoryProfessionSnapshot) =
        SavedArmoryProfileRecord(
            armoryUrl = armoryUrl(slug),
            locale = "en-us",
            characterId = hero.id,
            cachedCharacter = hero,
            professions = professions.toList(),
            lastSuccessfulImportMs = nowMs - 30 * minute
        )

    /** Runs with a main dispatcher that starts coroutines at once, like the app does. */
    private fun vmTest(body: suspend TestScope.() -> Unit) = runTest {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        try {
            body()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.show(vm: MaruViewModel): MaruViewModel {
        vmStore.put("vm", vm)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        advanceUntilIdle()
        return vm
    }

    // ---- Guild: one refresh -------------------------------------------------------------------

    private fun member(slug: String) = GuildRosterMemberSnapshot(
        characterSlug = slug,
        name = slug.split("-").joinToString(" ") { it.replaceFirstChar(Char::uppercase) },
        level = 50,
        wowClass = WowClass.WARRIOR,
        rankName = "Member",
        armoryUrl = armoryUrl(slug)
    )

    private fun guildOf(members: List<GuildRosterMemberSnapshot>): FollowedGuildRecord {
        val snapshot = GuildSnapshot(
            guildKey = guildKey,
            slug = "hearth-guild",
            name = "Hearth Guild",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = nowMs - 60 * minute,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "hearth-guild"),
            isComplete = true,
            checkedMemberCount = members.size
        )
        return FollowedGuildRecord(
            guildKey = guildKey,
            slug = snapshot.slug,
            name = snapshot.name,
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = snapshot.guildUrl,
            followedAtEpochMs = nowMs - 600 * minute,
            baseline = snapshot,
            latest = snapshot,
            lastCompleteSnapshot = snapshot,
            lastCheckedAtEpochMs = nowMs - 60 * minute,
            syncCount = 1
        )
    }

    private fun checkedProfile(slug: String, ageMs: Long) = CachedGuildMemberProfile(
        memberKey = GuildPlanning.memberKey(WowRegion.EU, slug),
        characterSlug = slug,
        region = WowRegion.EU,
        name = slug,
        level = 50,
        wowClass = WowClass.WARRIOR,
        verifiedSpec = "Fury",
        professions = listOf(ArmoryProfessionSnapshot("Mining", 200, 225, isPrimary = true)),
        lastCheckedAtEpochMs = nowMs - ageMs,
        armoryUrl = armoryUrl(slug)
    )

    private fun freshPreview(url: String) = ArmoryFetchResult.Success(
        ArmoryProfilePreview(
            armoryUrl = url,
            locale = "en-us",
            character = hero("fetched", url.substringAfterLast('/')).copy(wowClass = WowClass.WARRIOR, spec = "Arms"),
            localizedClassName = "Warrior",
            raceName = "Orc",
            guildName = "Hearth Guild",
            professions = listOf(ArmoryProfessionSnapshot("Mining", 210, 225, isPrimary = true)),
            reportedStats = ArmoryReportedStats(),
            missingFields = emptyList(),
            blizzardLastUpdatedIso = null,
            fetchedAtEpochMs = nowMs
        )
    )

    private inner class GuildCase(memberCount: Int) {
        val slugs = (1..memberCount).map { "mate-${'a' + it - 1}" }
        val guild = guildOf(slugs.map(::member))
        val store = InMemoryPersonalStore().apply {
            saveFollowedGuild(guild)
            // One was checked 5 minutes ago, one 11 minutes ago; the others never.
            saveCachedGuildMemberProfile(checkedProfile(slugs[0], 5 * minute))
            saveCachedGuildMemberProfile(checkedProfile(slugs[1], 11 * minute))
        }
        var rosterCalls = 0
        val profileCalls = mutableListOf<String>()
        var isOffline = false
        var failingSlug: String? = null
        var profileGate: CompletableDeferred<Unit>? = null

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug)),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            guildFetcher = { _, _, _ ->
                rosterCalls += 1
                if (isOffline) {
                    GuildFetchResult.Failure("No connection.", "offline")
                } else {
                    GuildFetchResult.Success(guild.latest!!.copy(observedAtEpochMs = nowMs))
                }
            },
            guildProfileFetcher = { url ->
                val slug = url.substringAfterLast('/')
                profileCalls += slug
                profileGate?.await()
                if (slug == failingSlug) {
                    ArmoryFetchResult.Failure(ArmoryFetchFailureReason.HTTP_ERROR, "Unavailable.", "HTTP 503", url)
                } else {
                    freshPreview(url)
                }
            }
        )

        fun specOf(slug: String) =
            store.state.value.cachedGuildMemberProfiles[GuildPlanning.memberKey(WowRegion.EU, slug)]?.verifiedSpec

        val progress get() = vm.uiState.value.guildRefreshByKey[guildKey]
    }

    @Test
    fun syncGuild_smallGuild_refreshesRosterAndProfilesOlderThanTenMinutes() = vmTest {
        val case = GuildCase(memberCount = 5)
        show(case.vm)
        assertEquals("Nothing is refreshed without a tap", 0, case.rosterCalls + case.profileCalls.size)

        case.vm.syncFollowedGuild(guildKey)
        advanceUntilIdle()

        assertEquals(1, case.rosterCalls)
        assertEquals(case.slugs.drop(1).toSet(), case.profileCalls.toSet())
        assertEquals("One request per member", 4, case.profileCalls.size)
        assertEquals("Fury", case.specOf(case.slugs[0]))
        assertEquals("Arms", case.specOf(case.slugs[1]))
        assertFalse(case.progress!!.isRefreshing)
    }

    @Test
    fun syncGuild_elevenMembers_refreshesOnlyTheRoster() = vmTest {
        val case = GuildCase(memberCount = 11)
        show(case.vm)
        case.vm.syncFollowedGuild(guildKey)
        advanceUntilIdle()
        assertEquals(1, case.rosterCalls)
        assertEquals(emptyList<String>(), case.profileCalls)
    }

    @Test
    fun syncGuild_oneFailedProfile_keepsItsSavedDataAndUpdatesTheRest() = vmTest {
        val case = GuildCase(memberCount = 5)
        case.failingSlug = case.slugs[1]
        show(case.vm)
        case.vm.syncFollowedGuild(guildKey)
        advanceUntilIdle()

        assertEquals("Fury", case.specOf(case.slugs[1]))
        case.slugs.drop(2).forEach { assertEquals("Arms", case.specOf(it)) }
        assertEquals("3 profiles updated · 1 unavailable.", case.progress!!.statusSummary)
        assertEquals(
            setOf(GuildPlanning.memberKey(WowRegion.EU, case.slugs[1])),
            case.progress!!.unavailableMemberKeys
        )
    }

    @Test
    fun syncGuild_offline_asksForNoProfilesAndKeepsTheSavedGuild() = vmTest {
        val case = GuildCase(memberCount = 5)
        case.isOffline = true
        show(case.vm)
        case.vm.syncFollowedGuild(guildKey)
        advanceUntilIdle()

        assertEquals(1, case.rosterCalls)
        assertEquals(emptyList<String>(), case.profileCalls)
        assertEquals(case.slugs, case.store.state.value.followedGuilds[guildKey]!!.latest!!.members.map { it.normalizedSlug })
        assertEquals("Fury", case.specOf(case.slugs[1]))
        assertNull(case.vm.uiState.value.syncingGuildKey)
    }

    @Test
    fun syncGuild_twoQuickTaps_runOneRefresh() = vmTest {
        val case = GuildCase(memberCount = 5)
        case.profileGate = CompletableDeferred()
        show(case.vm)
        case.vm.syncFollowedGuild(guildKey)
        case.vm.syncFollowedGuild(guildKey)
        assertTrue(case.progress!!.isRefreshing)
        case.vm.syncFollowedGuild(guildKey)
        case.profileGate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, case.rosterCalls)
        assertEquals(4, case.profileCalls.size)
        assertEquals(case.profileCalls.distinct(), case.profileCalls)
    }

    private fun showGuild(guild: FollowedGuildRecord, cached: List<CachedGuildMemberProfile> = emptyList()) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = drug,
                        characters = listOf(drug),
                        followedGuilds = listOf(guild),
                        selectedManualGuildKey = guild.guildKey,
                        cachedGuildMemberProfiles = cached.associateBy { it.memberKey }
                    ),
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
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun guildScreen_smallGuild_hasOneRefreshButtonAndPointsUpToIt() {
        showGuild(guildOf((1..5).map { member("mate-${'a' + it}") }))
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onAllNodesWithTag("guild_refresh_details_btn").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_professions_empty").assertTextContains("Tap Sync guild above", substring = true)
    }

    @Test
    fun guildScreen_largeGuild_keepsTheSecondButtonAndCountsMembersNotAlts() {
        showGuild(
            guildOf((1..11).map { member("mate-${'a' + it}") }),
            cached = listOf(checkedProfile("mate-b", minute), checkedProfile("mate-c", minute))
        )
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onAllNodesWithTag("guild_refresh_details_btn").assertCountEquals(1)
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onAllNodesWithText("2 members", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("2 alts", useUnmergedTree = true).assertCountEquals(0)
    }

    // ---- Guild: my own characters -------------------------------------------------------------

    @Test
    fun inspectingMyOwnCharacterOffline_showsMySavedArmoryAndLuaData() = vmTest {
        val ownMember = member("drug-freeyth").copy(wowClass = WowClass.SHAMAN, armoryUrl = null)
        val store = InMemoryPersonalStore().apply {
            saveFollowedGuild(guildOf(listOf(ownMember)))
            saveArmoryProfile(savedProfile(drug, "drug-freeyth", ArmoryProfessionSnapshot("Alchemy", 225, 300, true)))
            saveProfessionProfile(
                CharacterProfessionProfile(
                    characterId = drug.id,
                    professions = listOf(CharacterProfessionEntry("Alchemy", 240), CharacterProfessionEntry("Fishing", 80))
                )
            )
        }
        val vm = show(
            MaruViewModel(
                repository = FakeRepo(listOf(drug)),
                marketClient = SaddlebagAndNewsClient(),
                personalStore = store,
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                guildProfileFetcher = {
                    ArmoryFetchResult.Failure(ArmoryFetchFailureReason.HTTP_ERROR, "No connection.", "offline", it)
                }
            )
        )
        // Both without a public link and with a request that fails.
        listOf(ownMember, ownMember.copy(armoryUrl = armoryUrl("drug-freeyth"))).forEach { shown ->
            vm.inspectGuildmate(shown, "Hearth Guild", WowRegion.EU)
            advanceUntilIdle()
            val profile = vm.uiState.value.inspectedGuildmate!!.cachedProfile
            assertNotNull(profile)
            assertEquals("Enhancement", profile!!.verifiedSpec)
            assertEquals(240, profile.professions.single { it.name == "Alchemy" }.skillPoints)
            assertEquals(300, profile.professions.single { it.name == "Alchemy" }.maxSkillPoints)
            assertEquals(80, profile.professions.single { it.name == "Fishing" }.skillPoints)
            vm.dismissGuildmateInspection()
        }
        assertTrue("Shown only, never saved as a guild check", store.state.value.cachedGuildMemberProfiles.isEmpty())
    }

    @Test
    fun mergedProfessions_keepTheHigherSkillAndNeverInventAMaximum() {
        fun merged(armorySkill: Int, armoryMax: Int, manualSkill: Int) = GuildPlanning.resolveGuildMembers(
            guild = guildOf(listOf(member("drug-freeyth"))),
            activeCharacterId = drug.id,
            activeCharacterName = drug.name,
            activeCharacterSlug = "drug-freeyth",
            savedArmoryProfiles = mapOf(
                drug.id to savedProfile(
                    drug, "drug-freeyth", ArmoryProfessionSnapshot("Alchemy", armorySkill, armoryMax, isPrimary = true)
                )
            ),
            professionProfiles = mapOf(
                drug.id to CharacterProfessionProfile(drug.id, listOf(CharacterProfessionEntry("Alchemy", manualSkill)))
            ),
            cachedMemberProfiles = emptyMap(),
            planningNotes = emptyMap()
        ).single().professions.single().let { it.skillPoints to it.maxSkillPoints }

        assertEquals(240 to 300, merged(armorySkill = 225, armoryMax = 300, manualSkill = 240))
        assertEquals("225 is no longer the maximum", 240 to 0, merged(armorySkill = 210, armoryMax = 225, manualSkill = 240))
        assertEquals(225 to 300, merged(armorySkill = 225, armoryMax = 300, manualSkill = 200))
    }

    @Test
    fun pairWith_isOnlyForOtherPlayers() {
        val owned = listOf(drug)
        assertFalse(GuildPlanning.canPairWith(member("drug-freeyth"), WowRegion.EU, owned))
        assertTrue(GuildPlanning.canPairWith(member("mate-a"), WowRegion.EU, owned))
    }

    // ---- Sketchbook ---------------------------------------------------------------------------

    private val emptyBefore = HearthKeepsakeEvalContext()
    private val reachedNow = HearthKeepsakeEvalContext(
        knownRecipeCount = 12,
        hasProfitableCraftVerdict = true,
        verifiedAhDealCount = 1,
        characterGoldCopper = 150L * 10_000L,
        hasSuccessfulLuaImport = true
    )

    private fun milestones(
        context: HearthKeepsakeEvalContext,
        previous: HearthKeepsakeEvalContext?,
        existing: Map<String, HearthKeepsakeRecord> = emptyMap()
    ) = HearthCompanion.evaluateCharacterKeepsakes(
        hero = drug.copy(level = 5),
        existingKeepsakes = existing,
        nowMs = nowMs,
        context = context,
        previousContext = previous
    ).associateBy { it.kind }

    @Test
    fun milestonesMaruSaw_areWitnessed_andOldTotalsStayFirstSightings() {
        val goldKind = HearthKeepsakeKind.entries.first { it.name.startsWith("COFFERS") && it.name.contains("100") }
        val seen = milestones(reachedNow, emptyBefore.copy(knownRecipeCount = 9, characterGoldCopper = 90L * 10_000L))
        listOf(
            HearthKeepsakeKind.CRAFT_TRACKER_FIRST,
            HearthKeepsakeKind.FIRST_VERIFIED_AH_DEAL,
            HearthKeepsakeKind.FIRST_LUA_IMPORT,
            HearthKeepsakeKind.RECIPE_COLLECTOR_10,
            goldKind
        ).forEach { assertFalse("$it was witnessed", seen.getValue(it).isBaselineSighting) }

        // No earlier state, gold unknown before, a recipe scan that only now revealed old recipes, earlier Lua use.
        val notSeen = listOf(
            milestones(reachedNow, previous = null),
            milestones(
                reachedNow.copy(scannedProfessions = setOf("Alchemy"), hasLuaHistory = true),
                emptyBefore.copy(hasLuaHistory = true)
            )
        )
        notSeen.forEach { found ->
            listOf(HearthKeepsakeKind.FIRST_LUA_IMPORT, HearthKeepsakeKind.RECIPE_COLLECTOR_10, goldKind)
                .forEach { assertTrue("$it was not witnessed", found.getValue(it).isBaselineSighting) }
        }
    }

    @Test
    fun milestonesSavedByAnOlderVersion_stayExactlyAsTheyWere() {
        val store = InMemoryPersonalStore()
        val old = milestones(reachedNow, previous = null).values.map {
            it.copy(isBaselineSighting = true, story = "Old story", earnedAtEpochMs = nowMs - 900_000 * minute)
        }
        store.recordHearthKeepsakes(old)
        val before = store.state.value.hearthKeepsakes

        val afterUpdate = milestones(reachedNow, emptyBefore, existing = before).values.toList()
        store.recordHearthKeepsakes(afterUpdate)

        assertEquals(emptyList<HearthKeepsakeRecord>(), afterUpdate)
        assertEquals(before, store.state.value.hearthKeepsakes)
    }

    private val syndicatorLua = """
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
                    ["bags"] = { { { ["itemID"] = 13463, ["itemCount"] = 12 } } },
                },
            },
        }
    """.trimIndent()

    @Test
    fun firstLuaImport_isWitnessed_onlyWhenThereWasNoneBefore() = vmTest {
        val fresh = InMemoryPersonalStore().apply { saveArmoryProfile(savedProfile(drug, "drug-freeyth")) }
        val earlier = InMemoryPersonalStore().apply {
            saveArmoryProfile(savedProfile(drug, "drug-freeyth"))
            upsertLinkedLuaFiles(listOf(LinkedLuaFile("content://old", "Old.lua", lastSyncedAtMs = nowMs - 5_000 * minute)))
        }
        listOf(fresh, earlier).forEach { store ->
            val vm = show(
                MaruViewModel(
                    repository = FakeRepo(listOf(drug)),
                    marketClient = SaddlebagAndNewsClient(),
                    personalStore = store,
                    clockMillis = { nowMs },
                    tickIntervalMs = 0L
                )
            )
            assertTrue(vm.importSavedVariablesLua(syndicatorLua).isSuccess)
            advanceUntilIdle()
        }
        fun witnessed(store: InMemoryPersonalStore) = store.state.value.hearthKeepsakes.values
            .filter { it.kind == HearthKeepsakeKind.FIRST_LUA_IMPORT && !it.isBaselineSighting }
        assertEquals(1, witnessed(fresh).size)
        assertEquals(0, witnessed(earlier).size)
    }

    @Test
    fun historicalItemSheet_saysEquippedOnlyForAnItemWornNow() {
        val axe = EquippedSlotItem(GearSlot.MAIN_HAND, 12784, "Arcanite Reaper", 63, ItemRarity.EPIC)
        val memory = SketchbookMemoryRecord(
            id = "m1",
            characterId = drug.id,
            characterKey = CampfireMemory.key(drug),
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = nowMs - 9_000 * minute,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Arcanite Reaper",
            caption = "",
            incomingItem = axe
        )
        fun instance(worn: List<EquippedSlotItem>) = buildImmutableSketchComparisonSheetData(
            sketch = memory,
            marketItems = emptyMap(),
            marketPoolLabel = "EU Normal · Horde",
            nowMs = nowMs,
            characters = listOf(drug.copy(equippedItems = worn))
        ).equippedInstance!!

        assertTrue(instance(listOf(axe)).isViewingEquippedItem)
        assertFalse(instance(listOf(axe.copy(itemId = 17182, name = "Sulfuras"))).isViewingEquippedItem)
        assertFalse(instance(emptyList()).isViewingEquippedItem)
    }

    // ---- Characters ---------------------------------------------------------------------------

    @Test
    fun armoryErrors_doNotFollowMeToAnotherCharacter() = vmTest {
        var gate = CompletableDeferred<Unit>()
        val store = InMemoryPersonalStore().apply {
            saveArmoryProfile(savedProfile(drug, "drug-freeyth"))
            saveArmoryProfile(savedProfile(toren, "toren-vale"))
        }
        val vm = show(
            MaruViewModel(
                repository = FakeRepo(listOf(drug, toren)),
                marketClient = SaddlebagAndNewsClient(),
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(
                    ioDispatcher = UnconfinedTestDispatcher(testScheduler),
                    htmlFetcher = {
                        gate.await()
                        Result.success(ArmoryHttpResponse(503, ""))
                    }
                ),
                clockMillis = { nowMs },
                tickIntervalMs = 0L
            )
        )
        assertEquals(drug.id, vm.uiState.value.activeCharacter?.id)

        gate.complete(Unit)
        vm.refreshSavedArmoryProfile()
        vm.previewArmoryUrl(armoryUrl("drug-freeyth"))
        advanceUntilIdle()
        assertNotNull("The error shows for its own character", vm.uiState.value.armoryRefreshError)
        assertNotNull(vm.uiState.value.armoryPreviewError)
        vm.selectCharacter(toren.id)
        advanceUntilIdle()
        assertNull(vm.uiState.value.armoryRefreshError)
        assertNull(vm.uiState.value.armoryPreviewError)

        // Now the answer arrives after switching.
        gate = CompletableDeferred()
        vm.refreshSavedArmoryProfile()
        vm.previewArmoryUrl(armoryUrl("toren-vale"))
        vm.selectCharacter(drug.id)
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(drug.id, vm.uiState.value.activeCharacter?.id)
        assertNull(vm.uiState.value.armoryRefreshError)
        assertNull(vm.uiState.value.armoryPreviewError)
        assertFalse(vm.uiState.value.isRefreshingSavedArmory)
        assertFalse(vm.uiState.value.isPreviewingArmoryUrl)
    }

    @Test
    fun deletingACharacter_asksFirstAndSaysWhatIsRemoved() {
        val deleted = mutableListOf<String>()
        composeRule.setContent {
            MaruTheme {
                ArmoryScreen(
                    uiState = MaruUiState(characters = listOf(drug, toren), activeCharacter = drug),
                    onSelectCharacter = {},
                    onDeleteCharacter = { deleted += it },
                    onPreviewArmoryUrl = {},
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
        fun tapDelete() {
            composeRule.onNodeWithTag("armory_lazy_column").performScrollToNode(hasTestTag("delete_char_${toren.id}"))
            composeRule.onNodeWithTag("delete_char_${toren.id}").performClick()
        }
        tapDelete()
        assertEquals(emptyList<String>(), deleted)
        composeRule.onAllNodesWithText("saved Armory profile", substring = true).assertCountEquals(1)
        composeRule.onNodeWithTag("delete_char_cancel_btn").performClick()
        assertEquals(emptyList<String>(), deleted)
        tapDelete()
        composeRule.onNodeWithTag("delete_char_confirm_btn").performClick()
        assertEquals(listOf(toren.id), deleted)
    }

    // ---- Coming back to the app ---------------------------------------------------------------

    private class CountingReader : SavedVariablesDocumentReader {
        var dateChecks = 0
        var reads = 0
        override fun takePersistableReadPermission(uriString: String) = true
        override suspend fun queryLastModifiedEpochMs(uriString: String): Long {
            dateChecks += 1
            return 1_796_600_000_000L
        }

        override suspend fun readDocument(uriString: String): SavedVariablesReadResult {
            reads += 1
            return SavedVariablesReadResult.Unavailable("Not expected in this test.")
        }
    }

    private fun linkedFileVm(reader: CountingReader) = MaruViewModel(
        repository = FakeRepo(listOf(drug)),
        marketClient = SaddlebagAndNewsClient(),
        personalStore = InMemoryPersonalStore().apply {
            upsertLinkedLuaFiles(
                listOf(LinkedLuaFile("content://doc/1", "Syndicator.lua", lastSyncedAtMs = nowMs - 100 * minute))
            )
        },
        clockMillis = { nowMs },
        tickIntervalMs = 0L,
        savedVariablesReader = reader
    )

    @Test
    fun returningToTheApp_checksLuaFileDatesWithoutImporting() = vmTest {
        val reader = CountingReader()
        val vm = show(linkedFileVm(reader))
        assertEquals(0, reader.dateChecks)
        vm.resumeMaruVisit()
        advanceUntilIdle()
        assertEquals(1, reader.dateChecks)
        assertEquals(mapOf("content://doc/1" to nowMs), vm.uiState.value.linkedLuaSourceModifiedMsByUri)
        assertEquals(0, reader.reads)
    }

    @Test
    fun openingCampfire_checksLuaFileDatesWithoutImporting() {
        val reader = CountingReader()
        val vm = linkedFileVm(reader)
        vmStore.put("vm", vm)
        composeRule.setContent { MaruCompanionShell(viewModel = vm) }
        composeRule.waitForIdle()
        composeRule.runOnIdle { vm.selectTab(MaruTab.GUILD) }
        composeRule.waitForIdle()
        val checksBefore = reader.dateChecks
        composeRule.runOnIdle { vm.selectTab(MaruTab.CAMPFIRE) }
        composeRule.waitForIdle()
        assertEquals(checksBefore + 1, reader.dateChecks)
        assertEquals(0, reader.reads)
    }

    @Test
    fun goldAndGearAges_moveOnWithoutAnyOtherChange() {
        var isGold by mutableStateOf(true)
        var savedAt by mutableStateOf(0L)
        val gear = CampfirePreviewSamples.shamanAhFindState().let {
            it.copy(simResult = SimEngine.simulate(it.activeCharacter!!, it.simConfig, emptyMap()))
        }
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                if (isGold) {
                    MakeGoldScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS),
                            activeSyndicatorSnapshot = SyndicatorCharacterSnapshot(drug.id, syncedAtMs = savedAt)
                        ),
                        onUpdateFilter = {},
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {}
                    )
                } else {
                    SimScreen(
                        uiState = gear.copy(ahUpgradeScan = gear.ahUpgradeScan!!.copy(observed = savedAt)),
                        listState = LazyListState(),
                        onOpenArmory = {},
                        onScanAhUpgrades = {},
                        currentEpochDay = 20_500L
                    )
                }
            }
        }

        fun assertAgeMovesOn(list: String, tag: String?, label: (String) -> String) {
            composeRule.waitForIdle()
            // Set after the screen read its clock, so the first label is always "just now".
            composeRule.runOnIdle { savedAt = System.currentTimeMillis() - 57_000L }
            composeRule.waitForIdle()
            tag?.let { composeRule.onNodeWithTag(list).performScrollToNode(hasTestTag(it)) }
            fun count(age: String) =
                composeRule.onAllNodesWithText(label(age), substring = true, useUnmergedTree = true)
                    .fetchSemanticsNodes().size
            assertTrue("just now is shown first", count("just now") > 0)
            Thread.sleep((savedAt + 60_500L - System.currentTimeMillis()).coerceAtLeast(0L))
            composeRule.mainClock.advanceTimeBy(61_000L)
            composeRule.waitForIdle()
            assertTrue("one minute later the age has moved on", count("1m ago") > 0)
            assertEquals(0, count("just now"))
        }
        assertAgeMovesOn("make_gold_list", null) { "Synced $it" }
        composeRule.runOnIdle { isGold = false }
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        assertAgeMovesOn("sim_lazy_column", "gear_upgrade_meta_header") { "AH $it" }
    }

    // ---- Small fixes --------------------------------------------------------------------------

    @Test
    fun undo_isOfferedOnlyForRecipesIMarkedMyself() {
        val trainerSpells = """
            TrainerSpells_Global = { ["characters"] = { ["Drug Freeyth-Freeyth"] = {
                ["name"] = "Drug Freeyth", ["realm"] = "Freeyth", ["class"] = "SHAMAN", ["updatedAt"] = 1796600000,
                ["professions"] = { ["Alchemy"] = {
                    ["skillLevel"] = 300, ["maxSkillLevel"] = 300, ["recipes"] = { [995550] = true },
                } },
            } } }
            TrainerSpells_ProfessionData = { ["Alchemy"] = { [995550] = {
                ["name"] = "Elixir of Tests", ["itemID"] = 99555, ["reqSkill"] = 280,
                ["reagents"] = { { ["id"] = 13463, ["name"] = "Dreamfoil", ["count"] = 1 } },
            } } }
        """.trimIndent()
        val parsed = TrainerSpellsLuaParser.parse(trainerSpells)
        val scanned = CharacterProfessionProfile(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            scannedRecipes = parsed.characters.single().toScannedProfessionRecipes(parsed.spellMetadataById)
        )
        // Built-in recipe (Elixir of the Mongoose) that only the user marked.
        val profile = scanned.copy(knownRecipeIds = setOf(13452))
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = drug,
            profile = profile,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = nowMs
        )
        fun sheetFor(id: Int) = buildUnifiedItemSheetData(
            itemId = id,
            uiState = MaruUiState(
                activeCharacter = drug,
                characters = listOf(drug),
                activeProfessionProfile = profile,
                craftGoldOpportunities = crafts
            ),
            focusCraft = crafts.first { it.spec.finishedItemId == id },
            onToggleKnownRecipe = { _, _ -> }
        )
        var shownId by mutableStateOf(99555)
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                key(shownId) {
                    MaruItemDetailSheetContent(
                        data = sheetFor(shownId),
                        showCompare = false,
                        onToggleCompare = {},
                        onClose = {}
                    )
                }
            }
        }
        composeRule.onAllNodesWithTag("known_by_label_99555", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithTag("undo_known_recipe_btn_99555", useUnmergedTree = true).assertCountEquals(0)
        composeRule.runOnIdle { shownId = 13452 }
        composeRule.onAllNodesWithTag("undo_known_recipe_btn_13452", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun settings_sayWhatTheBackupAndPhoneTransferContain() {
        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = drug.name,
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.onAllNodesWithText("Umbral price history is not included", substring = true).assertCountEquals(1)
        composeRule.onAllNodesWithText("Saved gold plans are not part of that backup", substring = true)
            .assertCountEquals(1)
    }

    @Test
    fun marketRadar_watchButtonSaysWhatItDoes() {
        fun alert(id: Int, name: String, pinned: Boolean) = MarketAlert(
            itemId = id,
            itemName = name,
            kind = MarketAlertKind.SNIPE,
            currentBuyoutCopper = 420_000L,
            baselineCopper = 520_000L,
            ratioVsBaseline = 0.8,
            deltaCopper = -100_000L,
            sampleCount = 8,
            isPinned = pinned
        )
        composeRule.setContent {
            MaruTheme {
                MarketRadarCard(
                    summary = MarketAlertSummary(
                        sensitivity = MarketAlertSensitivity.BALANCED,
                        alerts = listOf(alert(13468, "Black Lotus", true), alert(12811, "Righteous Orb", false)),
                        snipeCount = 2,
                        spikeCount = 0,
                        snoozedCount = 0
                    ),
                    preferences = MarketRadarPreferences(pinnedItemIds = setOf(13468)),
                    onInspectItem = {},
                    onSelectSensitivity = {},
                    onTogglePin = {},
                    onSnoozeItem = {},
                    onClearSnoozes = {}
                )
            }
        }
        composeRule.onNodeWithContentDescription("Stop watching Black Lotus").assertExists()
        composeRule.onNodeWithContentDescription("Watch Righteous Orb").assertExists()
        composeRule.onAllNodesWithContentDescription("Pin", substring = true).assertCountEquals(0)
    }
}
