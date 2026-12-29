package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollToKey
import com.example.data.ArmoryHttpResponse
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GearChangeEvaluation
import com.example.data.GearChangeRoleVerdict
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.SyncSourceOutcome
import com.example.data.decodeCampfireSyncJson
import com.example.data.encodeCampfireSyncJson
import com.example.data.professionProgressSinceLastCheck
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScoreRole
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.screens.CampfirePreviewSamples
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** "Gather Latest" and "What did I accomplish?" must report what really happened. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class HonestCampfireSyncTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val sampleNow = CampfirePreviewSamples.SAMPLE_NOW_MS
    private val sampleHero = CampfirePreviewSamples.sampleShaman

    // Real sync

    private var nowMs = 1_796_560_000_000L
    private val armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/drug-freeyth"
    private var isArmoryUp = true
    private var isGuildUp = true
    private var isMarketUp = true
    private var level = 52
    private var alchemy = 200

    private val hero = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                GearSlot.HEAD, 10033, "Red Mageweave Headband", 48, ItemRarity.RARE,
                stats = CharacterStats(intellect = 14.0)
            )
        )
    )
    private val heroKey = CampfireMemory.key(hero)

    private fun armoryHtml() = """
        <html><body>
        <script id="character-profile-mount-initial-state">
        var characterProfileInitialState = {
          "character": {
            "name": "Drug", "surname": "Freeyth", "level": $level,
            "class": {"enum": "SHAMAN", "id": 7, "name": "SHAMAN", "slug": "shaman"},
            "race": {"enum": "ORC", "name": "Orc"},
            "guild": {"name": "Hearthbound"},
            "faction": {"enum": "HORDE", "name": "Horde"},
            "region": "eu",
            "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
            "lastUpdatedTimestamp": {"epoch": $nowMs},
            "specs": [{"id": "enhancement", "name": "Enhancement", "spentPoints": 26}],
            "professions": {
              "primaries": [{"name": "Alchemy", "tiers": [{"skillPoints": $alchemy, "maxSkillPoints": 300}]}],
              "secondaries": []
            },
            "gear": {
              "head": {
                "id": 10033, "slot": {"type": "HEAD"}, "quality": {"type": "RARE"},
                "name": "Red Mageweave Headband", "stats": [{"type": {"type": "INTELLECT"}, "value": 14}]
              }
            }
          }
        };
        </script>
        </body></html>
    """.trimIndent()

    private fun guildSnapshot() = GuildSnapshot(
        guildKey = GuildLedger.guildKey(WowRegion.EU, "hearthbound"),
        slug = "hearthbound",
        name = "Hearthbound",
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = 1,
        members = listOf(
            GuildRosterMemberSnapshot(characterSlug = "warchief", name = "Warchief", level = 60, wowClass = WowClass.WARRIOR)
        ),
        observedAtEpochMs = nowMs,
        guildUrl = "https://worldofwarcraft.blizzard.com/en-gb/guild/eu/forever/hearthbound"
    )

    private fun marketBundle(): MarketFetchBundle {
        if (!isMarketUp) throw IOException("timeout")
        return MarketFetchBundle(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            items = emptyMap(),
            sourceSummary = "Live AH",
            lastSyncedEpochMs = nowMs,
            isLiveApi = true,
            diagnostics = MarketRefreshDiagnostics(
                outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                playerSummary = "Live AH",
                technicalDetails = "test",
                endpointLabel = "test",
                usableQuoteCount = 0,
                attemptedAtEpochMs = nowMs
            )
        )
    }

    private class FakeRepo(hero: ForeverCharacter) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", hero.id)
        )
        private val chars = MutableStateFlow(listOf(hero))
        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = MutableStateFlow(emptyList())
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> = Result.success(Unit)

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            chars.value = chars.value.filterNot { it.id == character.id } + character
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

    private fun syncTest(body: suspend TestScope.(MaruViewModel, InMemoryPersonalStore) -> Unit) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val store = InMemoryPersonalStore()
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = armoryUrl,
                    locale = "en-gb",
                    characterId = hero.id,
                    cachedCharacter = hero,
                    guildName = "Hearthbound",
                    professions = listOf(ArmoryProfessionSnapshot("Alchemy", 200, 300, isPrimary = true)),
                    lastSuccessfulImportMs = nowMs - 60_000L
                )
            )
            val roster = guildSnapshot()
            store.saveFollowedGuild(
                FollowedGuildRecord(
                    guildKey = roster.guildKey,
                    slug = roster.slug,
                    name = roster.name,
                    region = roster.region,
                    guildUrl = roster.guildUrl,
                    followedAtEpochMs = nowMs - 60_000L,
                    baseline = roster,
                    latest = roster
                )
            )
            val vm = MaruViewModel(
                repository = FakeRepo(hero),
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "local",
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = dispatcher) {
                    if (isArmoryUp) Result.success(ArmoryHttpResponse(200, armoryHtml()))
                    else Result.failure(IOException("timeout"))
                },
                clockMillis = { nowMs },
                tickIntervalMs = 0L,
                autoFetchOnInit = false,
                guildFetcher = { _, _, _ ->
                    // A real sync takes a while, so it ends later than its Armory answer.
                    nowMs += 5_000L
                    if (isGuildUp) GuildFetchResult.Success(guildSnapshot()) else GuildFetchResult.Failure("Offline.", "No network")
                },
                marketLoader = { _, _, _, _ -> marketBundle() }
            )
            val job = backgroundScope.launch { vm.uiState.collect {} }
            advanceUntilIdle()
            body(vm, store)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun TestScope.sync(vm: MaruViewModel): CampfireSync {
        nowMs += 60_000L
        vm.syncAndCompare()
        advanceUntilIdle()
        return vm.uiState.value.sessionSummary!!
    }

    @Test
    fun sync_reportsSuccessOnlyWhenNothingFailed_andNamesAFailedGuildCheck() = syncTest { vm, _ ->
        sync(vm)
        val allGood = sync(vm)
        assertTrue("$allGood", allGood.nothingFailed)
        assertEquals(SyncSourceOutcome.SUCCEEDED_UNCHANGED, allGood.guildOutcome)
        assertTrue(allGood.lines.none { it.contains("failed", ignoreCase = true) })

        isGuildUp = false
        val oneFailed = sync(vm)
        assertFalse(oneFailed.nothingFailed)
        assertEquals(SyncSourceOutcome.SUCCEEDED_UNCHANGED, oneFailed.armoryOutcome)
        assertTrue("${oneFailed.lines}", "Guild check failed · saved roster kept" in oneFailed.lines)

        // A level gain must not hide the failed guild check either.
        level = 53
        val progressAndFailure = sync(vm)
        assertEquals("Level 52 → 53", progressAndFailure.lines.first())
        assertTrue("Guild check failed · saved roster kept" in progressAndFailure.lines)

        isArmoryUp = false
        isMarketUp = false
        val allFailed = sync(vm)
        assertFalse(allFailed.nothingFailed)
        assertTrue("${allFailed.lines}", allFailed.lines.first().startsWith("Refresh failed"))
        assertTrue("Guild check failed · saved roster kept" in allFailed.lines)
    }

    @Test
    fun professionGain_savedDuringTheSync_countsForThatSyncOnly() = syncTest { vm, store ->
        fun gains() = professionProgressSinceLastCheck(
            memories = vm.uiState.value.sketchbookMemories,
            characterKey = heroKey,
            summary = vm.uiState.value.sessionSummary,
            gearObservedMs = store.state.value.campfire[heroKey]?.observed ?: 0L
        ).map { it.oldSkill to it.newSkill }

        sync(vm)
        assertEquals(emptyList<Pair<Int?, Int?>>(), gains())

        alchemy = 212
        val summary = sync(vm)
        assertTrue("The sync ends after the gain was saved", summary.checked > summary.startedAt)
        assertEquals(listOf<Pair<Int?, Int?>>(200 to 212), gains())

        // The start time survives a restart.
        val restored = decodeCampfireSyncJson(encodeCampfireSyncJson(summary) { JSONObject() }) { hero }
        assertEquals(summary.startedAt, restored?.startedAt)

        sync(vm)
        assertEquals("Nothing new next time", emptyList<Pair<Int?, Int?>>(), gains())
    }

    // Button

    private fun outcome(
        armory: SyncSourceOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
        guild: SyncSourceOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
        market: SyncSourceOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED
    ) = CampfireSync(
        gear = sampleHero,
        previousGear = sampleHero,
        checked = sampleNow,
        gearObserved = sampleNow,
        armoryOutcome = armory,
        guildOutcome = guild,
        marketOutcome = market
    )

    private fun showsSuccessAfter(summary: CampfireSync, isOffline: Boolean = false): Boolean {
        var isSyncing by mutableStateOf(true)
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = CampfirePreviewSamples.quietShamanState().copy(
                        sessionSummary = summary,
                        syncKey = if (isSyncing) CampfireMemory.key(sampleHero) else null
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = isOffline,
                    nowMs = sampleNow
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle {
            isSyncing = false
            Snapshot.sendApplyNotifications()
        }
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeByFrame()
        return count(hasTestTag("campfire_sync_icon_done")) > 0
    }

    private fun count(matcher: androidx.compose.ui.test.SemanticsMatcher) =
        composeRule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes().size

    @Test
    fun gatherLatest_allGood_showsSuccess() = assertTrue(showsSuccessAfter(outcome()))

    @Test
    fun gatherLatest_oneFailed_showsNoSuccess() =
        assertFalse(showsSuccessAfter(outcome(guild = SyncSourceOutcome.FAILED)))

    @Test
    fun gatherLatest_allFailed_showsNoSuccess() = assertFalse(
        showsSuccessAfter(outcome(SyncSourceOutcome.FAILED, SyncSourceOutcome.FAILED, SyncSourceOutcome.FAILED))
    )

    @Test
    fun gatherLatest_offline_showsNoSuccess() = assertFalse(showsSuccessAfter(outcome(), isOffline = true))

    // "What did I accomplish?"

    private val cloak = EquippedSlotItem(
        GearSlot.BACK, 13121, "Wing of the Whelpling", 47, ItemRarity.RARE,
        stats = CharacterStats(stamina = 10.0, strength = 8.0)
    )

    private fun gain(oldSkill: Int, newSkill: Int, kind: SketchbookMemoryKind) = SketchbookMemoryRecord(
        id = "$kind|$newSkill",
        characterId = sampleHero.id,
        characterKey = CampfireMemory.key(sampleHero),
        characterName = sampleHero.name,
        wowClass = sampleHero.wowClass,
        observedAtEpochMs = sampleNow - 3_000L,
        kind = kind,
        headline = "Torka progressed in Alchemy",
        caption = "Alchemy $oldSkill → $newSkill",
        professionName = "Alchemy",
        oldSkill = oldSkill,
        newSkill = newSkill
    )

    private fun showAccomplishments(
        latest: ForeverCharacter,
        gains: List<SketchbookMemoryRecord>,
        lines: List<String> = emptyList()
    ) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = CampfirePreviewSamples.quietShamanState().copy(
                        activeCharacter = latest,
                        sessionSummary = outcome().copy(gear = latest, startedAt = sampleNow - 5_000L, lines = lines),
                        campfireMemory = CampfireMemory(latest = latest, previous = sampleHero, observed = sampleNow - 4_000L),
                        sketchbookMemories = gains
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = sampleNow
                )
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.waitForIdle()
    }

    private fun shownSections() = listOf("gear_milestone", "level_milestone", "profession_milestone", "first_sync", "quiet")
        .filter { count(hasTestTag("campfire_accomplish_$it")) > 0 }

    @Test
    fun accomplishments_professionOnly() {
        // The same gain can be saved twice, as a gain and as a crossed milestone.
        showAccomplishments(
            sampleHero,
            listOf(
                gain(214, 226, SketchbookMemoryKind.PROFESSION_GAIN),
                gain(214, 226, SketchbookMemoryKind.PROFESSION_MILESTONE)
            )
        )
        assertEquals(listOf("profession_milestone"), shownSections())
        assertEquals("Shown once", 1, count(hasText("Alchemy 214 → 226", substring = true)))
    }

    @Test
    fun accomplishments_gearLevelAndProfessionTogether_withTheFailedPart() {
        val latest = sampleHero.copy(
            level = sampleHero.level + 1,
            equippedItems = sampleHero.equippedItems.filterNot { it.slot == GearSlot.BACK } + cloak
        )
        showAccomplishments(
            latest,
            listOf(gain(214, 220, SketchbookMemoryKind.PROFESSION_GAIN)),
            lines = listOf("Level up", "Guild check failed · saved roster kept")
        )
        assertEquals(listOf("gear_milestone", "level_milestone", "profession_milestone"), shownSections())
        assertEquals(1, count(hasText("Guild check failed · saved roster kept")))
    }

    @Test
    fun accomplishments_nothingNew() {
        // An older gain belongs to an earlier check.
        showAccomplishments(
            sampleHero,
            listOf(gain(200, 214, SketchbookMemoryKind.PROFESSION_GAIN).copy(observedAtEpochMs = sampleNow - 60_000L))
        )
        assertEquals(listOf("quiet"), shownSections())
    }

    // Role note

    @Test
    fun roleNote_usesTheRealRoleNames() {
        fun verdict(role: GearScoreRole, label: String) = GearChangeRoleVerdict(role, label, 1.0, emptyList(), null)
        val roles = GearScoreRole.entries
        val evaluation = GearChangeEvaluation(
            primaryVerdict = verdict(roles[0], "Tanking"),
            alternateVerdict = verdict(roles[1], "Feral damage"),
            rolesDisagree = true,
            unknownRole = false,
            talentDisclosure = null
        )
        assertEquals(
            "Role note: Tanking and Feral damage weights differ on this piece. Open Compare for both.",
            evaluation.roleNote
        )
        assertNull(evaluation.copy(rolesDisagree = false).roleNote)
    }
}
