package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryHttpResponse
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.CachedGuildMemberProfile
import com.example.data.CloudBackupAndMigrationManager
import com.example.data.CloudBackupResult
import com.example.data.CloudSyncBackend
import com.example.data.CloudUserSnapshot
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.GuildFetchResult
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildLedger
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.encodeFollowedGuildRecord
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.LocalWorkspaceSnapshot
import com.example.data.local.MaruLocalDatabase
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
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.theme.MaruTheme
import androidx.room.Room
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.json.JSONObject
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
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GuildChroniclePhase4ATest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val createdPrefsNames = mutableListOf<String>()

    private val dayMs = 24L * 60L * 60L * 1000L
    private val hourMs = 60L * 60L * 1000L
    private val t0 = 1_760_000_000_000L

    private val guildSlug = "people-centered-violence"
    private val guildName = "People Centered Violence"
    private val euGuildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)

    @After
    fun cleanUpTestArchives() {
        createdPrefsNames.forEach { prefsName ->
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
            File(context.filesDir, "maru_guild_chronicle_$prefsName.json").delete()
            File(context.filesDir, "maru_sketchbook_$prefsName.json").delete()
        }
        createdPrefsNames.clear()
    }

    private fun newPrefsStore(prefix: String = "chronicle_p4a"): Pair<String, SharedPreferencesPersonalStore> {
        val prefsName = "${prefix}_${UUID.randomUUID()}"
        createdPrefsNames += prefsName
        return prefsName to SharedPreferencesPersonalStore(context, prefsName)
    }

    private fun member(
        slug: String,
        name: String,
        level: Int,
        wowClass: WowClass? = WowClass.SHAMAN,
        rankId: Int = 2,
        isOnline: Boolean? = null,
        armoryUrl: String? = GuildLedger.canonicalCharacterUrl(WowRegion.EU, slug)
    ) = GuildRosterMemberSnapshot(
        characterSlug = slug,
        name = name,
        level = level,
        wowClass = wowClass,
        rankId = rankId,
        armoryUrl = armoryUrl,
        isOnline = isOnline
    )

    private fun snapshot(
        observedAtMs: Long,
        members: List<GuildRosterMemberSnapshot>,
        guildKey: String = euGuildKey,
        slug: String = guildSlug,
        name: String = guildName,
        region: WowRegion = WowRegion.EU,
        faction: WowFaction? = WowFaction.HORDE,
        ruleset: WowRuleset? = WowRuleset.Normal,
        memberCount: Int = members.size,
        isComplete: Boolean = members.isNotEmpty() && members.size >= memberCount,
        checkedMemberCount: Int = members.size
    ) = GuildSnapshot(
        guildKey = guildKey,
        slug = slug,
        name = name,
        region = region,
        faction = faction,
        ruleset = ruleset,
        memberCount = memberCount,
        members = members,
        observedAtEpochMs = observedAtMs,
        guildUrl = GuildLedger.canonicalGuildUrl(region, slug),
        isComplete = isComplete,
        checkedMemberCount = checkedMemberCount
    )

    private fun hero(
        id: String,
        name: String,
        level: Int,
        wowClass: WowClass = WowClass.SHAMAN,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.Normal,
        faction: WowFaction = WowFaction.HORDE,
        spec: String = "Enhancement"
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = region,
        ruleset = ruleset,
        faction = faction,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun offlineMarketClient(): SaddlebagAndNewsClient {
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Offline test client") }
            .build()
        return SaddlebagAndNewsClient(httpClient = failingHttp)
    }

    private fun armoryHtml(
        firstName: String,
        surname: String,
        level: Int,
        guild: String = guildName,
        classEnum: String = "SHAMAN",
        classSlug: String = "shaman",
        className: String = "Schamane",
        region: String = "eu",
        rulesetName: String = "Normal",
        epochMs: Long = t0,
        alchemySkill: Int? = null,
        herbalismSkill: Int? = null,
        includeProfessions: Boolean = true
    ): String {
        val primaries = buildList {
            if (includeProfessions && alchemySkill != null) {
                add("""{"name": "Alchemy", "tiers": [{"skillPoints": $alchemySkill, "maxSkillPoints": 300}]}""")
            }
            if (includeProfessions && herbalismSkill != null) {
                add("""{"name": "Herbalism", "tiers": [{"skillPoints": $herbalismSkill, "maxSkillPoints": 300}]}""")
            }
        }.joinToString(",")
        return """
            <!doctype html>
            <html><body>
            <script id="character-profile-mount-initial-state">
            var characterProfileInitialState = {
              "character": {
                "name": "$firstName",
                "surname": "$surname",
                "level": $level,
                "class": {"enum": "$classEnum", "id": 7, "name": "$className", "slug": "$classSlug"},
                "race": {"enum": "ORC", "name": "Orc"},
                "faction": {"enum": "HORDE", "name": "Horde"},
                "guild": {"name": "$guild"},
                "region": "$region",
                "ruleset": {"name": "$rulesetName", "rulesetId": 2, "slug": "${rulesetName.lowercase()}"},
                "lastUpdatedTimestamp": {"epoch": $epochMs, "iso8601": "2026-12-06T10:47:37Z"},
                "specs": [{"id": "enhancement", "name": "Enhancement", "spentPoints": 26}],
                "professions": {
                  "primaries": [$primaries],
                  "secondaries": []
                },
                "stats": {
                  "overview": [{"enum": "HEALTH", "value": {"type": "WHOLE", "value": 2212}}],
                  "groups": []
                },
                "gear": {
                  "head": {"id": 10033, "slot": {"type": "HEAD"}, "quality": {"type": "UNCOMMON"}, "name": "Test Helm", "armor": {"value": 51}},
                  "weapon": {"id": 17730, "slot": {"type": "MAIN_HAND"}, "quality": {"type": "RARE"}, "name": "Test Axe", "weapon": {"dps": {"value": 45.0}}}
                }
              }
            };
            </script>
            </body></html>
        """.trimIndent()
    }

    // 1. Initial high-level guild roster imports without fabricated progression
    @Test
    fun initialHighLevelRosterImport_doesNotFabricateProgressionOrFirst60() {
        val snap = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 47, WowClass.PRIEST),
                member("veteran", "Veteran", 60, WowClass.WARRIOR)
            )
        )
        val state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), snap)
        val guildRec = state.guild(euGuildKey)!!

        assertTrue(guildRec.hadLevel60AtFirstObservation)
        assertNull(guildRec.firstRecordedLevel60Slug)
        assertEquals(2, guildRec.events.size) // GUILD_FIRST_OBSERVED + Veteran baseline LEVEL_60_ACHIEVED

        assertTrue(guildRec.events.any {
            it.kind == GuildChronicleEventKind.GUILD_FIRST_OBSERVED &&
                it.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED
        })
        assertTrue(guildRec.events.any {
            it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED &&
                it.characterSlug == "veteran" &&
                it.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED &&
                it.detail.contains("Already Level 60", ignoreCase = true)
        })
        assertTrue(guildRec.events.none { it.kind == GuildChronicleEventKind.LEVEL_MILESTONE })
        assertTrue(guildRec.events.none { it.kind == GuildChronicleEventKind.LEVEL_PROGRESSION })
        assertTrue(guildRec.events.none { it.kind == GuildChronicleEventKind.MEMBER_JOINED })
        assertTrue(guildRec.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })

        val followed = GuildLedger.recordSync(null, snap)
        val hallState = GuildHallSceneResolver.resolve(
            guild = followed,
            resolvedMembers = emptyList(),
            nowMs = t0 + hourMs,
            activeCharacterName = "Drug Freeyth",
            guildChronicle = guildRec
        )
        assertFalse(hallState.hasLedgerBookmark)
        val byId = hallState.achievements.associateBy { it.id }
        assertTrue(byId.getValue(GuildHallAchievementId.FIRST_LEDGER_SYNC).isUnlocked)
        assertFalse(byId.getValue(GuildHallAchievementId.FIRST_MILESTONE).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.LEVEL_60_TRAILBLAZER).isUnlocked)
    }

    // 2. Gloria progressing through a level milestone (exact vs crossed between scans)
    @Test
    fun gloriaLevelMilestone_distinguishesConfirmedExactVsDiscoveredLater() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST))
        )
        val hit50 = snapshot(
            observedAtMs = t0 + dayMs,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST))
        )
        val s1 = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        val s2 = GuildChronicle.observeRosterSnapshot(s1, hit50)
        val ev50 = s2.guild(euGuildKey)!!.events.single { it.kind == GuildChronicleEventKind.LEVEL_MILESTONE }
        assertEquals(50, ev50.milestoneLevel)
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, ev50.evidence)
        assertEquals(49, ev50.fromLevel)
        assertEquals(50, ev50.toLevel)
        assertEquals("Gloria Lewiz reached Level 50", ev50.headline)

        // Separate timeline: 48 -> 52 crosses 50 without claiming exact date
        val base48 = snapshot(
            observedAtMs = t0,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 48, WowClass.PRIEST))
        )
        val jump52 = snapshot(
            observedAtMs = t0 + 3 * dayMs,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 52, WowClass.PRIEST))
        )
        val j1 = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base48)
        val j2 = GuildChronicle.observeRosterSnapshot(j1, jump52)
        val crossed = j2.guild(euGuildKey)!!.events.single { it.kind == GuildChronicleEventKind.LEVEL_MILESTONE }
        assertEquals(50, crossed.milestoneLevel)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, crossed.evidence)
        assertEquals("Gloria Lewiz crossed Level 50", crossed.headline)
        assertTrue(crossed.detail.contains("exact date unknown", ignoreCase = true))
    }

    // 3. Drug Freeyth 58 -> 60 first recorded by Maru, then Gloria 59 -> 60, plus simultaneous 60s
    @Test
    fun firstLevel60RecordedByMaru_andSubsequentAndSimultaneousLevel60Honesty() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST)
            )
        )
        val drug60 = snapshot(
            observedAtMs = t0 + dayMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 60, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST)
            )
        )
        val both60 = snapshot(
            observedAtMs = t0 + 2 * dayMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 60, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 60, WowClass.PRIEST)
            )
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        state = GuildChronicle.observeRosterSnapshot(state, drug60)
        state = GuildChronicle.observeRosterSnapshot(state, both60)
        val guildRec = state.guild(euGuildKey)!!

        assertEquals("drug-freeyth", guildRec.firstRecordedLevel60Slug)
        val firstEv = guildRec.events.single { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 }
        assertEquals("drug-freeyth", firstEv.characterSlug)
        assertTrue(firstEv.detail.contains("First level 60 recorded by Maru"))

        val secondEv = guildRec.events.single { it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED }
        assertEquals("gloria-lewiz", secondEv.characterSlug)
        assertFalse(secondEv.detail.contains("First level 60"))

        val hallState = GuildHallSceneResolver.resolve(
            guild = GuildLedger.recordSync(GuildLedger.recordSync(null, base), both60),
            resolvedMembers = emptyList(),
            nowMs = t0 + 3 * dayMs,
            guildChronicle = guildRec
        )
        val trailblazer = hallState.achievements.first { it.id == GuildHallAchievementId.LEVEL_60_TRAILBLAZER }
        assertTrue(trailblazer.isUnlocked)
        assertTrue(trailblazer.detailText.contains("Drug Freeyth was the first Level 60 recorded by Maru"))

        // Simultaneous jump to 60 by two members: never falsely picks one as sole first
        var simState = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        simState = GuildChronicle.observeRosterSnapshot(simState, both60)
        val simRec = simState.guild(euGuildKey)!!
        assertTrue(simRec.firstRecordedLevel60Ambiguous)
        assertNull(simRec.firstRecordedLevel60Slug)
        assertTrue(simRec.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        val sim60Events = simRec.events.filter { it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED }
        assertEquals(2, sim60Events.size)
        assertTrue(sim60Events.all { it.evidence == GuildChronicleEvidenceKind.DISCOVERED_LATER })
    }

    // 4. Multiple own characters within the same guild & separation from personal Sketchbook
    @Test
    fun multipleOwnCharactersAndActiveSwitch_preserveSeparateGuildAndSketchbookHistory() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val drug = hero("char_drug", "Drug Freeyth", 58, WowClass.SHAMAN)
            val wita = hero("char_wita", "Wita", 29, WowClass.PRIEST, spec = "Shadow")
            val drugAlt = hero("char_drug_alt", "Drug Alt", 19, WowClass.WARRIOR, spec = "Arms")

            val store = InMemoryPersonalStore()
            val base = snapshot(
                observedAtMs = t0,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("wita", "Wita", 29, WowClass.PRIEST),
                    member("drug-alt", "Drug Alt", 19, WowClass.WARRIOR)
                )
            )
            val progressed = snapshot(
                observedAtMs = t0 + dayMs,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("wita", "Wita", 30, WowClass.PRIEST),
                    member("drug-alt", "Drug Alt", 20, WowClass.WARRIOR)
                )
            )
            store.saveFollowedGuild(GuildLedger.recordSync(GuildLedger.recordSync(null, base), progressed))
            store.recordGuildRosterObservation(base, GuildChronicleObservationSource.GUILD_ROSTER)
            store.recordGuildRosterObservation(progressed, GuildChronicleObservationSource.GUILD_ROSTER)
            store.recordSketchbookMemories(
                listOf(
                    SketchbookMemoryRecord(
                        id = "sketch_personal_only",
                        characterId = drug.id,
                        characterKey = "EU|Normal|HORDE|drug freeyth",
                        characterName = drug.name,
                        wowClass = WowClass.SHAMAN,
                        observedAtEpochMs = t0 + dayMs,
                        kind = SketchbookMemoryKind.LEVEL_UP,
                        headline = "Personal memory",
                        caption = "Only in Sketchbook",
                        oldLevel = 57,
                        newLevel = 58
                    )
                )
            )

            val repo = Phase4AFakeRepo(listOf(drug, wita, drugAlt), drug.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = offlineMarketClient(),
                personalStore = store,
                autoFetchOnInit = false,
                clockMillis = { t0 + dayMs + hourMs },
                tickIntervalMs = 0L
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            val initialEvents = vm.uiState.value.guildChronicle.guild(euGuildKey)!!.events
            assertEquals(3, initialEvents.size) // first observed + Wita 30 + Drug Alt 20
            assertEquals(1, vm.uiState.value.sketchbookMemories.size)

            vm.selectCharacter(wita.id)
            runCurrent()
            assertEquals(initialEvents, vm.uiState.value.guildChronicle.guild(euGuildKey)!!.events)

            vm.selectCharacter(drugAlt.id)
            runCurrent()
            assertEquals(initialEvents, vm.uiState.value.guildChronicle.guild(euGuildKey)!!.events)

            // Personal sketchbook stays completely separate from guild chronicle
            assertTrue(vm.uiState.value.guildChronicle.guild(euGuildKey)!!.events.none { it.id == "sketch_personal_only" })
            assertEquals(1, vm.uiState.value.sketchbookMemories.size)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 5. Progress discovered through different tabs without double-counting
    @Test
    fun progressAcrossCampfireArmoryGuildAndTrainerSpellsLua_recordsOnceWithoutDoubleCounting() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val drug = hero("armory_eu_drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN)
            val store = InMemoryPersonalStore()
            var now = t0
            var armoryLevel = 58
            var armoryAlchemy = 220

            val initialSnap = snapshot(
                observedAtMs = now,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)
                )
            )
            val initialGuild = GuildLedger.recordSync(null, initialSnap)
            store.saveFollowedGuild(initialGuild)
            store.recordGuildRosterObservation(initialSnap, GuildChronicleObservationSource.GUILD_ROSTER)

            val fakeArmoryClient = ForeverArmoryLinkClient(
                clockMillis = { now },
                ioDispatcher = dispatcher,
                htmlFetcher = { parsed ->
                    val html = if (parsed.characterSlug == "gloria-lewiz") {
                        armoryHtml(
                            firstName = "Gloria",
                            surname = "Lewiz",
                            level = 50,
                            classEnum = "PRIEST",
                            classSlug = "priest",
                            className = "Priester",
                            epochMs = now,
                            alchemySkill = 225
                        )
                    } else {
                        armoryHtml(
                            firstName = "Drug",
                            surname = "Freeyth",
                            level = armoryLevel,
                            epochMs = now,
                            alchemySkill = armoryAlchemy
                        )
                    }
                    Result.success(ArmoryHttpResponse(200, html))
                }
            )
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                    locale = "en-us",
                    characterId = drug.id,
                    cachedCharacter = drug,
                    guildName = guildName,
                    lastSuccessfulImportMs = now
                )
            )

            var guildSnapToReturn = initialSnap
            val repo = Phase4AFakeRepo(listOf(drug), drug.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = offlineMarketClient(),
                personalStore = store,
                armoryLinkClient = fakeArmoryClient,
                autoFetchOnInit = false,
                clockMillis = { now },
                tickIntervalMs = 0L,
                guildFetcher = { _, _, _ -> GuildFetchResult.Success(guildSnapToReturn) }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // A) Armory refresh discovers Drug 58 -> 59 & Alchemy 220 baseline
            now += hourMs
            armoryLevel = 59
            armoryAlchemy = 220
            vm.refreshSavedArmoryProfile()
            advanceUntilIdle()

            // B) Campfire sync discovers Drug 59 -> 60 & Alchemy 220 -> 225, while guild roster still lags at 58
            now += hourMs
            armoryLevel = 60
            armoryAlchemy = 225
            vm.syncAndCompare()
            advanceUntilIdle()

            // C) Guild inspect discovers Gloria 49 -> 50
            now += hourMs
            vm.inspectGuildmate(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST), guildName, WowRegion.EU)
            advanceUntilIdle()

            // D) Guild roster catches up with both Drug 60 and Gloria 50 -> ZERO duplicate events!
            now += hourMs
            guildSnapToReturn = snapshot(
                observedAtMs = now,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 60, WowClass.SHAMAN),
                    member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)
                )
            )
            vm.syncFollowedGuild(euGuildKey)
            advanceUntilIdle()

            // E) TrainerSpells Lua reports Drug Alchemy 300/300
            now += hourMs
            val lua = """
                TrainerSpells_Global = {
                    ["characters"] = {
                        ["Drug Freeyth-Normal"] = {
                            ["name"] = "Drug Freeyth",
                            ["realm"] = "Normal",
                            ["class"] = "SHAMAN",
                            ["updatedAt"] = ${now / 1000L},
                            ["professions"] = {
                                ["Alchemy"] = {
                                    ["skillLevel"] = 300,
                                    ["maxSkillLevel"] = 300,
                                    ["recipes"] = { [17580] = true },
                                },
                            },
                        },
                    },
                }
            """.trimIndent()
            val luaResult = vm.importSavedVariablesLua(lua)
            assertTrue("Expected TrainerSpells import success, got $luaResult", luaResult.isSuccess)
            advanceUntilIdle()

            val chronicle = store.state.value.guildChronicle.guild(euGuildKey)!!
            val drug60Events = chronicle.events.filter { it.characterSlug == "drug-freeyth" && it.milestoneLevel == 60 }
            assertEquals(1, drug60Events.size)
            assertEquals(GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60, drug60Events.single().kind)
            assertEquals(GuildChronicleObservationSource.CAMPFIRE_SYNC, drug60Events.single().source)

            val gloria50Events = chronicle.events.filter { it.characterSlug == "gloria-lewiz" && it.milestoneLevel == 50 }
            assertEquals(1, gloria50Events.size)
            assertEquals(GuildChronicleObservationSource.GUILD_PROFILE, gloria50Events.single().source)

            val drugAlch225 = chronicle.events.filter {
                it.characterSlug == "drug-freeyth" &&
                    it.kind == GuildChronicleEventKind.PROFESSION_MILESTONE &&
                    it.milestoneSkill == 225
            }
            assertEquals(1, drugAlch225.size)

            val drugAlch300 = chronicle.events.filter {
                it.characterSlug == "drug-freeyth" &&
                    it.kind == GuildChronicleEventKind.PROFESSION_MASTERY &&
                    it.professionName == "Alchemy"
            }
            assertEquals(1, drugAlch300.size)
            assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, drugAlch300.single().evidence)
            assertEquals(GuildChronicleObservationSource.TRAINER_SPELLS_LUA, drugAlch300.single().source)

            // Armory preview save path also propagates verified progress
            now += hourMs
            val altSnap = snapshot(
                observedAtMs = now,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 60, WowClass.SHAMAN),
                    member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                    member("wita", "Wita", 19, WowClass.PRIEST)
                )
            )
            store.recordGuildRosterObservation(altSnap, GuildChronicleObservationSource.GUILD_ROSTER)
            val witaClient = ForeverArmoryLinkClient(
                clockMillis = { now + hourMs },
                ioDispatcher = dispatcher,
                htmlFetcher = {
                    Result.success(
                        ArmoryHttpResponse(
                            200,
                            armoryHtml(
                                firstName = "Wita",
                                surname = "",
                                level = 20,
                                classEnum = "PRIEST",
                                classSlug = "priest",
                                className = "Priester",
                                epochMs = now + hourMs,
                                alchemySkill = 75
                            )
                        )
                    )
                }
            )
            val vm2 = MaruViewModel(
                repository = repo,
                marketClient = offlineMarketClient(),
                personalStore = store,
                armoryLinkClient = witaClient,
                autoFetchOnInit = false,
                clockMillis = { now + hourMs },
                tickIntervalMs = 0L
            )
            val job2 = backgroundScope.launch { vm2.uiState.collect() }
            runCurrent()
            vm2.previewArmoryUrl(GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita"))
            advanceUntilIdle()
            vm2.confirmSaveArmoryPreview()
            advanceUntilIdle()
            assertTrue(
                store.state.value.guildChronicle.guild(euGuildKey)!!.events.any {
                    it.characterSlug == "wita" &&
                        it.milestoneLevel == 20 &&
                        it.source == GuildChronicleObservationSource.ARMORY_PROFILE
                }
            )
            job2.cancel()
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // 6. Repeated observations, routine refreshes, online changes, and lagging roster scans
    @Test
    fun repeatedIdenticalOnlineAndLaggingObservations_doNotDuplicateOrRegress() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST, isOnline = false))
        )
        val leveled = snapshot(
            observedAtMs = t0 + hourMs,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST, isOnline = true))
        )
        val onlineFlipAndRank = snapshot(
            observedAtMs = t0 + 2 * hourMs,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST, rankId = 1, isOnline = false))
        )
        val lagging = snapshot(
            observedAtMs = t0 + 3 * hourMs,
            members = listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST, isOnline = true))
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        state = GuildChronicle.observeRosterSnapshot(state, leveled)
        val countAfterLevel = state.totalEventCount
        val originalTs = state.guild(euGuildKey)!!.events.first { it.milestoneLevel == 50 }.observedAtEpochMs

        state = GuildChronicle.observeRosterSnapshot(state, leveled)
        state = GuildChronicle.observeRosterSnapshot(state, onlineFlipAndRank)
        state = GuildChronicle.observeRosterSnapshot(state, lagging)

        assertEquals(countAfterLevel, state.totalEventCount)
        assertEquals(50, state.guild(euGuildKey)!!.members["gloria-lewiz"]!!.highestObservedLevel)
        assertEquals(originalTs, state.guild(euGuildKey)!!.events.first { it.milestoneLevel == 50 }.observedAtEpochMs)
    }

    // 7. Multiple level thresholds crossed between scans
    @Test
    fun multipleLevelThresholdsCrossed_recordsCrossedMilestonesWithoutFabricatingEarlierOnes() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(member("wita", "Wita", 18, WowClass.PRIEST))
        )
        val later = snapshot(
            observedAtMs = t0 + 14 * dayMs,
            members = listOf(member("wita", "Wita", 42, WowClass.PRIEST))
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        state = GuildChronicle.observeRosterSnapshot(state, later)
        val events = state.guild(euGuildKey)!!.events

        val milestones = events.filter { it.kind == GuildChronicleEventKind.LEVEL_MILESTONE }.sortedBy { it.milestoneLevel }
        assertEquals(listOf(20, 30, 40), milestones.map { it.milestoneLevel })
        assertTrue(milestones.all { it.evidence == GuildChronicleEvidenceKind.DISCOVERED_LATER })
        assertTrue(events.none { it.milestoneLevel == 10 })
        assertTrue(events.any {
            it.kind == GuildChronicleEventKind.LEVEL_PROGRESSION &&
                it.fromLevel == 18 &&
                it.toLevel == 42
        })
    }

    // 8. Profession improvements, mastery, missing data safety, and DE/EN normalization
    @Test
    fun professionMilestonesMasteryMissingDataAndLocaleNormalization() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                member("veteran", "Veteran", 60, WowClass.WARRIOR)
            )
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)

        // Baseline 300/300 -> BASELINE_OBSERVED
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "veteran",
            characterName = "Veteran",
            professions = listOf(ArmoryProfessionSnapshot("Blacksmithing", 300, 300, true)),
            observedAtEpochMs = t0 + hourMs
        )
        val vetMastery = state.guild(euGuildKey)!!.events.single {
            it.characterSlug == "veteran" && it.kind == GuildChronicleEventKind.PROFESSION_MASTERY
        }
        assertEquals(GuildChronicleEvidenceKind.BASELINE_OBSERVED, vetMastery.evidence)

        // Baseline 140 -> no fabricated 75
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemie", 140, 225, true)),
            observedAtEpochMs = t0 + hourMs
        )
        assertTrue(state.guild(euGuildKey)!!.events.none {
            it.characterSlug == "drug-freeyth" && it.kind == GuildChronicleEventKind.PROFESSION_MILESTONE
        })

        // 140 -> 160 (German -> English canonicalized) crosses 150
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemy", 160, 225, true)),
            observedAtEpochMs = t0 + 2 * hourMs
        )
        val m150 = state.guild(euGuildKey)!!.events.single { it.milestoneSkill == 150 }
        assertEquals("Alchemy", m150.professionName)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, m150.evidence)

        // 160 -> 225 hits 225 exactly
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemy", 225, 300, true)),
            observedAtEpochMs = t0 + 3 * hourMs
        )
        val m225 = state.guild(euGuildKey)!!.events.single { it.milestoneSkill == 225 }
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, m225.evidence)

        // 225 -> 260 ordinary progression
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemy", 260, 300, true)),
            observedAtEpochMs = t0 + 4 * hourMs
        )
        assertTrue(state.guild(euGuildKey)!!.events.any {
            it.kind == GuildChronicleEventKind.PROFESSION_PROGRESSION &&
                it.fromSkill == 225 &&
                it.toSkill == 260
        })

        // 260 -> 300 confirmed mastery
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemie", 300, 300, true)),
            observedAtEpochMs = t0 + 5 * hourMs
        )
        val drugMastery = state.guild(euGuildKey)!!.events.filter {
            it.characterSlug == "drug-freeyth" && it.kind == GuildChronicleEventKind.PROFESSION_MASTERY
        }
        assertEquals(1, drugMastery.size)
        assertEquals(GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION, drugMastery.single().evidence)

        // Missing/empty professions on a later refresh never erase or lower progress
        val beforeMissing = state
        state = GuildChronicle.observeMemberProfile(
            state = state,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = emptyList(),
            observedAtEpochMs = t0 + 6 * hourMs
        )
        assertEquals(beforeMissing, state)
        assertEquals(
            300,
            state.guild(euGuildKey)!!.members["drug-freeyth"]!!.highestObservedProfessionSkills["alchemy"]
        )
    }

    // 9. Incomplete, partial, unknown-level, or empty scans never infer departures or joins
    @Test
    fun partialAndUnknownLevelRosters_doNotInferDeparturesOrJoins_completeDiffsDo() {
        val full1 = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 55),
                member("gloria-lewiz", "Gloria Lewiz", 48, WowClass.PRIEST),
                member("wita", "Wita", 25, WowClass.PRIEST)
            )
        )
        val partial = snapshot(
            observedAtMs = t0 + hourMs,
            members = listOf(member("drug-freeyth", "Drug Freeyth", 55)),
            memberCount = 3,
            isComplete = false,
            checkedMemberCount = 1
        )
        val empty = snapshot(observedAtMs = t0 + 2 * hourMs, members = emptyList(), memberCount = 3, isComplete = false)
        val unknownLevel = snapshot(
            observedAtMs = t0 + 3 * hourMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 0),
                member("gloria-lewiz", "Gloria Lewiz", 48, WowClass.PRIEST),
                member("wita", "Wita", 25, WowClass.PRIEST)
            )
        )
        val full2 = snapshot(
            observedAtMs = t0 + 4 * hourMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 55),
                member("gloria-lewiz", "Gloria Lewiz", 48, WowClass.PRIEST),
                member("new-friend", "New Friend", 12, WowClass.MAGE)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), full1)
        state = GuildChronicle.observeRosterSnapshot(state, partial)
        state = GuildChronicle.observeRosterSnapshot(state, empty)
        state = GuildChronicle.observeRosterSnapshot(state, unknownLevel)
        assertTrue(state.guild(euGuildKey)!!.events.none {
            it.kind == GuildChronicleEventKind.MEMBER_LEFT || it.kind == GuildChronicleEventKind.MEMBER_JOINED
        })
        assertEquals(55, state.guild(euGuildKey)!!.members["drug-freeyth"]!!.highestObservedLevel)

        // Complete -> complete records Wita leaving and New Friend joining
        state = GuildChronicle.observeRosterSnapshot(state, full2)
        val events = state.guild(euGuildKey)!!.events
        assertTrue(events.any { it.kind == GuildChronicleEventKind.MEMBER_LEFT && it.characterSlug == "wita" })
        assertTrue(events.any { it.kind == GuildChronicleEventKind.MEMBER_JOINED && it.characterSlug == "new-friend" })
    }

    // 10. Separate guild and character identities
    @Test
    fun separateRegionsRulesetsAndSimilarCharacterNames_remainStrictlyIndependent() {
        val usKey = GuildLedger.guildKey(WowRegion.US, guildSlug)
        val euPvpSlug = "$guildSlug-pvp"
        val euPvpKey = GuildLedger.guildKey(WowRegion.EU, euPvpSlug)

        val euNormal = snapshot(
            observedAtMs = t0,
            guildKey = euGuildKey,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                member("drug", "Drug", 22, WowClass.WARRIOR)
            )
        )
        val usNormal = snapshot(
            observedAtMs = t0,
            guildKey = usKey,
            region = WowRegion.US,
            ruleset = WowRuleset.Normal,
            members = listOf(member("drug-freeyth", "Drug Freeyth", 10, WowClass.SHAMAN))
        )
        val euPvp = snapshot(
            observedAtMs = t0,
            guildKey = euPvpKey,
            slug = euPvpSlug,
            name = "$guildName PvP",
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            members = listOf(member("drug-freeyth", "Drug Freeyth", 35, WowClass.SHAMAN))
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), euNormal)
        state = GuildChronicle.observeRosterSnapshot(state, usNormal)
        state = GuildChronicle.observeRosterSnapshot(state, euPvp)

        // Update only "drug" in EU Normal -> "drug-freeyth" and other guilds unaffected
        state = GuildChronicle.observeRosterSnapshot(
            state,
            euNormal.copy(
                observedAtEpochMs = t0 + dayMs,
                members = listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("drug", "Drug", 23, WowClass.WARRIOR)
                )
            )
        )
        assertEquals(3, state.guilds.size)
        assertEquals(58, state.guild(euGuildKey)!!.members["drug-freeyth"]!!.highestObservedLevel)
        assertEquals(23, state.guild(euGuildKey)!!.members["drug"]!!.highestObservedLevel)
        assertEquals(10, state.guild(usKey)!!.members["drug-freeyth"]!!.highestObservedLevel)
        assertEquals(35, state.guild(euPvpKey)!!.members["drug-freeyth"]!!.highestObservedLevel)
        assertEquals(1, state.guild(usKey)!!.events.size)
        assertEquals(1, state.guild(euPvpKey)!!.events.size)
    }

    // 11. Expired temporary celebrations with preserved permanent history & Ledger Sheet UI
    @Test
    fun expiredCelebrations_keepBookmarkAndPermanentAchievementsWithoutReplaying_andSeparateHistoryInLedger() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)
            )
        )
        val progressed = snapshot(
            observedAtMs = t0 + dayMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 60, WowClass.SHAMAN),
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)
            )
        )
        var chronicle = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        chronicle = GuildChronicle.observeRosterSnapshot(chronicle, progressed)
        chronicle = GuildChronicle.observeMemberProfile(
            state = chronicle,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "drug-freeyth",
            characterName = "Drug Freeyth",
            professions = listOf(ArmoryProfessionSnapshot("Alchemy", 300, 300, true)),
            observedAtEpochMs = t0 + dayMs + hourMs
        )

        // 30 days later: temporary 7-day milestones are completely pruned & 24h Campfire expired
        val nowMs = t0 + 30L * dayMs
        val prunedFollowed = GuildLedger.recordSync(
            GuildLedger.recordSync(null, base),
            progressed.copy(observedAtEpochMs = nowMs)
        ).copy(lastMilestones = emptyList(), lastMilestonesObservedAtEpochMs = null)

        val selection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = hero("char_drug", "Drug Freeyth", 60),
            savedArmoryProfile = SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = "char_drug",
                cachedCharacter = hero("char_drug", "Drug Freeyth", 60),
                guildName = guildName,
                lastSuccessfulImportMs = nowMs
            ),
            followedGuilds = listOf(prunedFollowed)
        )
        // Campfire row summary expires completely
        assertNull(GuildLedger.campfireGuildRowSummary(selection, isOffline = false, nowMs = nowMs))

        val guildRec = chronicle.guild(euGuildKey)!!
        val hallState = GuildHallSceneResolver.resolve(
            guild = prunedFollowed,
            resolvedMembers = emptyList(), // even if current profile refresh omitted professions
            nowMs = nowMs,
            activeCharacterName = "Drug Freeyth",
            acknowledgedArrivalKeys = emptySet(),
            guildChronicle = guildRec
        )
        assertTrue(hallState.hasLedgerBookmark)
        assertFalse(hallState.isFreshLevelUpForCelebration)
        assertFalse(hallState.hasPendingLevelUpCelebration)

        val byId = hallState.achievements.associateBy { it.id }
        assertTrue(byId.getValue(GuildHallAchievementId.FIRST_MILESTONE).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.LEVEL_60_TRAILBLAZER).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.MASTER_CRAFTER).isUnlocked)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = hallState,
                    reducedMotion = true,
                    nowMs = nowMs
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_trophy_pill").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_ledger_entries_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Recent Ledger Entries").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_history_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Permanent Guild History").assertIsDisplayed()
        composeRule.onNodeWithText("Gloria Lewiz reached Level 50").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Drug Freeyth reached Level 60").performScrollTo().assertIsDisplayed()
    }

    // 12. Persistence, legacy migration, Phone Transfer v4, v1/v3 restore, and CloudBackup non-interference
    @Test
    fun persistenceLegacyMigrationTransferV4AndCloudBackup_workIdempotently() = runTest {
        val (prefsName, store) = newPrefsStore("legacy_and_transfer")
        val legacyBase = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 58),
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)
            )
        )
        val legacyLatest = snapshot(
            observedAtMs = t0 + 10 * dayMs,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 60),
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)
            )
        )
        val legacyFollowed = FollowedGuildRecord(
            guildKey = euGuildKey,
            slug = guildSlug,
            name = guildName,
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = legacyBase.guildUrl,
            followedAtEpochMs = t0,
            baseline = legacyBase,
            latest = legacyLatest,
            lastCheckedAtEpochMs = t0 + 10 * dayMs,
            syncCount = 2,
            lastMilestones = listOf(
                GuildMilestone(
                    kind = GuildMilestoneKind.LEVEL_UP,
                    headline = "Gloria Lewiz reached Lv 50 (+1)",
                    detail = "Up from Lv 49 · Priest",
                    characterSlug = "gloria-lewiz",
                    memberName = "Gloria Lewiz",
                    fromLevel = 49,
                    toLevel = 50,
                    detectedAtMillis = t0 + 2 * dayMs
                )
            ),
            lastMilestonesObservedAtEpochMs = t0 + 2 * dayMs
        )
        // Seed legacy SharedPreferences without guildChronicle archive file
        val rawPrefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        rawPrefs.edit()
            .putString("guild.followed.v1.$euGuildKey", encodeFollowedGuildRecord(legacyFollowed).toString())
            .commit()

        val migratedStore = SharedPreferencesPersonalStore(context, prefsName)
        val expectedArchive = File(context.filesDir, "maru_guild_chronicle_$prefsName.json")
        assertTrue("Expected archive file ${expectedArchive.absolutePath}", expectedArchive.isFile)
        val recovered = migratedStore.state.value.guildChronicle.guild(euGuildKey)!!
        assertTrue(recovered.events.any { it.kind == GuildChronicleEventKind.GUILD_FIRST_OBSERVED })
        assertTrue(recovered.events.any { it.characterSlug == "gloria-lewiz" && it.milestoneLevel == 50 })
        assertTrue(recovered.events.any { it.characterSlug == "drug-freeyth" && it.milestoneLevel == 60 })

        // Cold reload preserves archive identically
        val reloaded = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(recovered.events.size, reloaded.state.value.guildChronicle.guild(euGuildKey)!!.events.size)

        // Phone Transfer v4 encode/decode + double-import idempotency + two-device merge
        val bundle = MaruTransferBundle(
            schemaVersion = PhoneTransferCodec.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = t0 + 12 * dayMs,
            preferences = null,
            characters = listOf(hero("char_drug", "Drug Freeyth", 60)),
            simProfiles = emptyList(),
            personalState = reloaded.state.value
        )
        assertEquals(4, bundle.schemaVersion)
        val jsonV4 = PhoneTransferCodec.encodeBundle(bundle)
        val decodedV4 = PhoneTransferCodec.decodeBundle(jsonV4).getOrThrow()
        assertEquals(recovered.events.size, decodedV4.personalState.guildChronicle.guild(euGuildKey)!!.events.size)

        val (_, dstStore) = newPrefsStore("transfer_dst")
        dstStore.mergeTransferPersonalState(decodedV4.personalState, nowMs = t0 + 13 * dayMs)
        val afterFirst = dstStore.state.value.guildChronicle.totalEventCount
        dstStore.mergeTransferPersonalState(decodedV4.personalState, nowMs = t0 + 14 * dayMs)
        assertEquals(afterFirst, dstStore.state.value.guildChronicle.totalEventCount)

        // Legacy v3 backup without guildChronicle still decodes and recovers from followedGuilds on merge
        val v3Obj = JSONObject(jsonV4)
        v3Obj.put("schemaVersion", 3)
        v3Obj.getJSONObject("personalState").remove("guildChronicle")
        val decodedV3 = PhoneTransferCodec.decodeBundle(v3Obj.toString()).getOrThrow()
        assertTrue(decodedV3.personalState.guildChronicle.guilds.isEmpty())
        val (_, legacyDst) = newPrefsStore("transfer_v3_dst")
        legacyDst.mergeTransferPersonalState(decodedV3.personalState, nowMs = t0 + 15 * dayMs)
        assertTrue(legacyDst.state.value.guildChronicle.guild(euGuildKey)!!.events.isNotEmpty())

        // CloudBackupAndMigrationManager preserves local guildChronicle untouched
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val localRepo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { t0 + 16 * dayMs })
            val manager = CloudBackupAndMigrationManager(
                localRepository = localRepo,
                cloudBackend = object : CloudSyncBackend {
                    override suspend fun fetchCloudSnapshot(uid: String) = CloudUserSnapshot()
                    override suspend fun uploadLocalBackup(
                        uid: String,
                        snapshot: LocalWorkspaceSnapshot,
                        baseline: CloudUserSnapshot
                    ) = CloudBackupResult(backedUpCharacters = snapshot.characters.size)
                },
                personalStore = dstStore,
                clockMillis = { t0 + 16 * dayMs }
            )
            assertTrue(manager.backupLocalToCloud("uid-test").isSuccess)
            assertEquals(afterFirst, dstStore.state.value.guildChronicle.totalEventCount)
        } finally {
            db.close()
        }
        assertNotNull(store.state.value.guildChronicle)
    }

    // 13. Large historical collections (500+ events), zero truncation, grouping, and Ledger pagination
    @Test
    fun largeHistoricalCollection_preservesAllEventsGroupsConsecutiveAndPaginatesInLedger() {
        val base = snapshot(
            observedAtMs = t0,
            members = listOf(
                member("drug-freeyth", "Drug Freeyth", 1),
                member("gloria-lewiz", "Gloria Lewiz", 1, WowClass.PRIEST)
            )
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        var ts = t0
        // Generate > 500 events across consecutive profession gains for each member
        for (i in 0 until 260) {
            ts += hourMs
            val profSkill = 1 + i
            state = GuildChronicle.observeMemberProfile(
                state = state,
                guildKey = euGuildKey,
                guildName = guildName,
                region = WowRegion.EU,
                characterSlug = "drug-freeyth",
                characterName = "Drug Freeyth",
                professions = listOf(ArmoryProfessionSnapshot("Alchemy", profSkill, 300, true)),
                observedAtEpochMs = ts
            )
        }
        for (i in 0 until 260) {
            ts += hourMs
            val profSkill = 1 + i
            state = GuildChronicle.observeMemberProfile(
                state = state,
                guildKey = euGuildKey,
                guildName = guildName,
                region = WowRegion.EU,
                characterSlug = "gloria-lewiz",
                characterName = "Gloria Lewiz",
                professions = listOf(ArmoryProfessionSnapshot("Tailoring", profSkill, 300, true)),
                observedAtEpochMs = ts
            )
        }
        val total = state.guild(euGuildKey)!!.events.size
        assertTrue("Expected >500 events, got $total", total > 500)

        // Round-trip through JSON codec with zero truncation
        val decoded = PhoneTransferCodec.decodeBundle(
            PhoneTransferCodec.encodeBundle(
                MaruTransferBundle(
                    exportedAtEpochMs = ts,
                    preferences = null,
                    characters = emptyList(),
                    simProfiles = emptyList(),
                    personalState = PersonalLocalState(guildChronicle = state)
                )
            )
        ).getOrThrow()
        assertEquals(total, decoded.personalState.guildChronicle.guild(euGuildKey)!!.events.size)

        // Grouping collapses consecutive ordinary progressions cleanly
        val grouped = GuildChronicle.buildDisplayEntries(decoded.personalState.guildChronicle.guild(euGuildKey)!!)
        assertTrue("Grouped list (${grouped.size}) should be smaller than raw ($total)", grouped.size < total)
        assertTrue("Expected collapsed entries with underlyingEventCount > 1", grouped.any { it.underlyingEventCount > 1 })

        // Separate dataset with > 20 non-collapsible display entries (e.g. 25 members joining) tests pagination
        val joinBase = snapshot(
            observedAtMs = t0,
            members = listOf(member("lead", "Lead", 60))
        )
        var joinState = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), joinBase)
        val roster = mutableListOf(member("lead", "Lead", 60))
        for (idx in 1..25) {
            roster += member("member-$idx", "Member $idx", 10 + idx)
            joinState = GuildChronicle.observeRosterSnapshot(
                joinState,
                snapshot(observedAtMs = t0 + idx * dayMs, members = roster.toList())
            )
        }
        val joinFollowed = GuildLedger.recordSync(null, snapshot(t0 + 26 * dayMs, roster))
        val sceneState = GuildHallSceneResolver.resolve(
            guild = joinFollowed,
            resolvedMembers = emptyList(),
            nowMs = t0 + 27 * dayMs,
            guildChronicle = joinState.guild(euGuildKey)
        )
        assertTrue(sceneState.ledgerSummary.permanentHistoryEntries.size > 20)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(sceneState = sceneState, reducedMotion = true, nowMs = t0 + 27 * dayMs)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_trophy_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_ledger_history_show_more").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_history_show_more").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("guild_ledger_history_show_more").assertCountEquals(0)
    }

    // 14. Zero additional automatic scans or network requests on startup/tab/char switches
    @Test
    fun startupTabSwitchAndCharacterSwitch_triggerZeroAutomaticScansOrNetworkRequests() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var guildFetchCalls = 0
            var guildProfileCalls = 0
            var armoryFetchCalls = 0
            var marketFetchCalls = 0

            val drug = hero("char_drug", "Drug Freeyth", 58)
            val wita = hero("char_wita", "Wita", 30, WowClass.PRIEST)
            val store = InMemoryPersonalStore()
            val snap = snapshot(t0, listOf(member("drug-freeyth", "Drug Freeyth", 58), member("wita", "Wita", 30)))
            store.saveFollowedGuild(GuildLedger.recordSync(null, snap))
            store.recordGuildRosterObservation(snap)

            val vm = MaruViewModel(
                repository = Phase4AFakeRepo(listOf(drug, wita), drug.id),
                marketClient = offlineMarketClient(),
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(ioDispatcher = dispatcher) {
                    armoryFetchCalls++
                    Result.failure(IOException("Should not run"))
                },
                autoFetchOnInit = false,
                clockMillis = { t0 + hourMs },
                tickIntervalMs = 0L,
                guildFetcher = { _, _, _ ->
                    guildFetchCalls++
                    GuildFetchResult.Failure("nope", "nope")
                },
                guildProfileFetcher = {
                    guildProfileCalls++
                    error("Should not run")
                },
                marketLoader = { _, _, _, _ ->
                    marketFetchCalls++
                    error("Should not run")
                }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()
            vm.selectTab(MaruTab.GUILD)
            runCurrent()
            vm.selectCharacter(wita.id)
            runCurrent()
            vm.selectTab(MaruTab.ARMORY)
            runCurrent()
            vm.selectTab(MaruTab.CAMPFIRE)
            advanceUntilIdle()

            assertEquals(0, guildFetchCalls)
            assertEquals(0, guildProfileCalls)
            assertEquals(0, armoryFetchCalls)
            assertEquals(0, marketFetchCalls)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }
}

private class Phase4AFakeRepo(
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
        prefsFlow.value = UserPreferences("local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId)
        return Result.success(Unit)
    }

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
