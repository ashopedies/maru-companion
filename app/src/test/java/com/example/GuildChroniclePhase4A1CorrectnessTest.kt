package com.example

import com.example.data.ArmoryHttpResponse
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.CachedGuildMemberProfile
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleMemberState
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.GuildFetchResult
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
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
import com.example.ui.MaruViewModel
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuildChroniclePhase4A1CorrectnessTest {

    private val dayMs = 24L * 60L * 60L * 1000L
    private val hourMs = 60L * 60L * 1000L
    private val t0 = 1_760_000_000_000L

    private val guildSlug = "people-centered-violence"
    private val guildName = "People Centered Violence"
    private val euGuildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)

    private fun member(
        slug: String,
        name: String,
        level: Int,
        wowClass: WowClass? = WowClass.SHAMAN,
        rankId: Int = 2,
        armoryUrl: String? = GuildLedger.canonicalCharacterUrl(WowRegion.EU, slug)
    ) = GuildRosterMemberSnapshot(
        characterSlug = slug,
        name = name,
        level = level,
        wowClass = wowClass,
        rankId = rankId,
        armoryUrl = armoryUrl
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
        faction: WowFaction = WowFaction.HORDE
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = region,
        ruleset = ruleset,
        faction = faction,
        wowClass = wowClass,
        spec = "Enhancement",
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
        guild: String? = guildName,
        classEnum: String = "SHAMAN",
        classSlug: String = "shaman",
        className: String = "Shaman",
        epochMs: Long = t0,
        alchemySkill: Int? = null
    ): String {
        val guildJson = if (guild == null) "null" else """{"name": "$guild"}"""
        val primaries = if (alchemySkill != null) {
            """{"name": "Alchemy", "tiers": [{"skillPoints": $alchemySkill, "maxSkillPoints": 300}]}"""
        } else ""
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
                "guild": $guildJson,
                "region": "eu",
                "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
                "lastUpdatedTimestamp": {"epoch": $epochMs, "iso8601": "2026-12-06T10:47:37Z"},
                "specs": [{"id": "enhancement", "name": "Enhancement", "spentPoints": 26}],
                "professions": { "primaries": [$primaries], "secondaries": [] },
                "stats": { "overview": [{"enum": "HEALTH", "value": {"type": "WHOLE", "value": 2212}}], "groups": [] },
                "gear": {
                  "head": {"id": 10033, "slot": {"type": "HEAD"}, "quality": {"type": "UNCOMMON"}, "name": "Test Helm", "armor": {"value": 51}}
                }
              }
            };
            </script>
            </body></html>
        """.trimIndent()
    }

    // ---------- 1. Roster chronology ----------

    @Test
    fun staleCompleteSnapshotAfterJoin_doesNotFabricateDepartureOrOverwriteCompleteState() {
        val sT1 = snapshot(t0, listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)))
        val sT2 = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST),
                member("alice", "Alice", 42, WowClass.MAGE)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2)
        val afterJoin = state.guild(euGuildKey)!!
        assertEquals(setOf("gloria-lewiz", "alice"), afterJoin.lastCompleteMemberSlugs)
        assertEquals(t0 + dayMs, afterJoin.lastCompleteObservedAtMs)
        assertTrue(afterJoin.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterJoin.members["alice"]!!.joinCount)
        assertEquals(0, afterJoin.members["alice"]!!.leaveCount)

        // Replay older T1 complete snapshot
        val afterStale = GuildChronicle.observeRosterSnapshot(state, sT1).guild(euGuildKey)!!
        assertEquals(afterJoin.events, afterStale.events)
        assertEquals(setOf("gloria-lewiz", "alice"), afterStale.lastCompleteMemberSlugs)
        assertEquals(t0 + dayMs, afterStale.lastCompleteObservedAtMs)
        assertTrue(afterStale.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterStale.members["alice"]!!.joinCount)
        assertEquals(0, afterStale.members["alice"]!!.leaveCount)
        assertTrue(afterStale.events.none { it.kind == GuildChronicleEventKind.MEMBER_LEFT })
    }

    @Test
    fun staleCompleteSnapshotAfterDeparture_doesNotFabricateRejoinOrFlipMembership() {
        val sT1 = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST),
                member("alice", "Alice", 42, WowClass.MAGE)
            )
        )
        val sT2 = snapshot(t0 + dayMs, listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)))

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2)
        val afterLeave = state.guild(euGuildKey)!!
        assertFalse(afterLeave.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterLeave.members["alice"]!!.leaveCount)
        assertEquals(0, afterLeave.members["alice"]!!.joinCount)
        assertEquals(t0 + dayMs, afterLeave.members["alice"]!!.lastLeftEpochMs)

        val afterStale = GuildChronicle.observeRosterSnapshot(state, sT1).guild(euGuildKey)!!
        assertEquals(afterLeave.events, afterStale.events)
        assertEquals(setOf("gloria-lewiz"), afterStale.lastCompleteMemberSlugs)
        assertEquals(t0 + dayMs, afterStale.lastCompleteObservedAtMs)
        assertFalse(afterStale.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterStale.members["alice"]!!.leaveCount)
        assertEquals(0, afterStale.members["alice"]!!.joinCount)
        assertTrue(afterStale.events.none { it.kind == GuildChronicleEventKind.MEMBER_JOINED })
        assertEquals(50, afterStale.members["gloria-lewiz"]!!.highestObservedLevel)
    }

    @Test
    fun repeatedIdenticalAndEqualTimestampConflictingCompleteSnapshots_areConservativeAndIdempotent() {
        val sT1 = snapshot(t0, listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)))
        val sT2Alice = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST),
                member("alice", "Alice", 40, WowClass.MAGE)
            )
        )
        val sT2BobConflict = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST),
                member("bob", "Bob", 35, WowClass.WARRIOR)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2Alice)
        val snapshotBefore = state
        // Repeated identical observation
        state = GuildChronicle.observeRosterSnapshot(state, sT2Alice)
        assertEquals(snapshotBefore, state)

        // Equal-timestamp conflicting complete snapshot
        val afterConflict = GuildChronicle.observeRosterSnapshot(state, sT2BobConflict).guild(euGuildKey)!!
        assertEquals(setOf("gloria-lewiz", "alice"), afterConflict.lastCompleteMemberSlugs)
        assertEquals(t0 + dayMs, afterConflict.lastCompleteObservedAtMs)
        assertTrue(afterConflict.members["alice"]!!.isCurrentlyInRoster)
        assertFalse(afterConflict.members["bob"]!!.isCurrentlyInRoster)
        assertTrue(afterConflict.events.none { it.kind == GuildChronicleEventKind.MEMBER_LEFT })
        assertTrue(afterConflict.events.none { it.kind == GuildChronicleEventKind.MEMBER_JOINED && it.characterSlug == "bob" })
    }

    @Test
    fun staleSnapshotWithUnseenMember_marksMemberInactiveConservatively() {
        val sT2 = snapshot(t0 + dayMs, listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)))
        val sT1WithFormer = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST),
                member("former", "Former", 40, WowClass.ROGUE)
            )
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT2)
        state = GuildChronicle.observeRosterSnapshot(state, sT1WithFormer)
        val rec = state.guild(euGuildKey)!!
        assertEquals(setOf("gloria-lewiz"), rec.lastCompleteMemberSlugs)
        assertEquals(t0 + dayMs, rec.lastCompleteObservedAtMs)
        assertFalse(rec.members["former"]!!.isCurrentlyInRoster)
        assertTrue(rec.events.none { it.kind == GuildChronicleEventKind.MEMBER_JOINED || it.kind == GuildChronicleEventKind.MEMBER_LEFT })
    }

    @Test
    fun rejoinAfterDeparture_worksAndReplayOfDepartureDoesNotReDepart_andDoesNotAttributeAbsenceProgression() {
        val sT1 = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("alice", "Alice", 40, WowClass.MAGE)
            )
        )
        val sT2Left = snapshot(t0 + dayMs, listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)))
        val sT3Rejoin = snapshot(
            t0 + 2 * dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("alice", "Alice", 50, WowClass.MAGE)
            )
        )
        val sT4Progress = snapshot(
            t0 + 3 * dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("alice", "Alice", 51, WowClass.MAGE)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2Left)
        state = GuildChronicle.observeRosterSnapshot(state, sT3Rejoin)

        val afterRejoin = state.guild(euGuildKey)!!
        assertTrue(afterRejoin.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterRejoin.members["alice"]!!.leaveCount)
        assertEquals(1, afterRejoin.members["alice"]!!.joinCount)
        assertEquals(50, afterRejoin.members["alice"]!!.highestObservedLevel)
        assertTrue(afterRejoin.events.any { it.kind == GuildChronicleEventKind.MEMBER_LEFT && it.characterSlug == "alice" })
        assertTrue(afterRejoin.events.any { it.kind == GuildChronicleEventKind.MEMBER_JOINED && it.characterSlug == "alice" })
        // Progression from 40 -> 50 happened during confirmed absence: NOT attributed as continuous guild progression
        assertTrue(afterRejoin.events.none {
            it.characterSlug == "alice" &&
                (it.kind == GuildChronicleEventKind.LEVEL_MILESTONE || it.kind == GuildChronicleEventKind.LEVEL_PROGRESSION)
        })

        // Replaying the T2 departure snapshot does NOT re-depart Alice
        val afterReplayT2 = GuildChronicle.observeRosterSnapshot(state, sT2Left).guild(euGuildKey)!!
        assertTrue(afterReplayT2.members["alice"]!!.isCurrentlyInRoster)
        assertEquals(1, afterReplayT2.members["alice"]!!.leaveCount)
        assertEquals(t0 + 2 * dayMs, afterReplayT2.lastCompleteObservedAtMs)

        // Progression AFTER rejoin IS attributed normally (50 -> 51)
        val afterT4 = GuildChronicle.observeRosterSnapshot(state, sT4Progress).guild(euGuildKey)!!
        assertTrue(afterT4.events.any {
            it.characterSlug == "alice" &&
                it.kind == GuildChronicleEventKind.LEVEL_PROGRESSION &&
                it.fromLevel == 50 &&
                it.toLevel == 51
        })
    }

    @Test
    fun partialAndUnknownLevelRosters_remainProtectedWithChronologyGuards() {
        val full1 = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("alice", "Alice", 40, WowClass.MAGE)
            )
        )
        val partial = snapshot(
            t0 + hourMs,
            listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)),
            memberCount = 2,
            isComplete = false,
            checkedMemberCount = 1
        )
        val unknown = snapshot(
            t0 + 2 * hourMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 0, WowClass.PRIEST),
                member("alice", "Alice", 40, WowClass.MAGE)
            )
        )
        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), full1)
        state = GuildChronicle.observeRosterSnapshot(state, partial)
        state = GuildChronicle.observeRosterSnapshot(state, unknown)
        val rec = state.guild(euGuildKey)!!
        assertEquals(50, rec.members["gloria-lewiz"]!!.highestObservedLevel)
        assertTrue(rec.members["alice"]!!.isCurrentlyInRoster)
        assertTrue(rec.events.none { it.kind == GuildChronicleEventKind.MEMBER_LEFT })
    }

    // ---------- 2. Former members & attribution eligibility ----------

    @Test
    fun formerMemberWithMissingGuildInfo_armoryCampfireAndTrainerSpellsLua_blockedWhilePersonalDataPreserved() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val drug = hero("armory_eu_drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN)
            val store = InMemoryPersonalStore()
            val sT1 = snapshot(
                t0,
                listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)
                )
            )
            // Pre-departure milestone for Drug
            val sT15 = snapshot(
                t0 + hourMs,
                listOf(
                    member("drug-freeyth", "Drug Freeyth", 59, WowClass.SHAMAN),
                    member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST)
                )
            )
            // Drug confirmed left at T2
            val sT2Left = snapshot(
                t0 + dayMs,
                listOf(member("gloria-lewiz", "Gloria Lewiz", 49, WowClass.PRIEST))
            )

            val followed = GuildLedger.recordSync(
                GuildLedger.recordSync(GuildLedger.recordSync(null, sT1), sT15),
                sT2Left
            )
            store.saveFollowedGuild(followed)
            store.recordGuildRosterObservation(sT1)
            store.recordGuildRosterObservation(sT15)
            store.recordGuildRosterObservation(sT2Left)
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                    locale = "en-us",
                    characterId = drug.id,
                    cachedCharacter = drug.copy(level = 59),
                    guildName = null, // missing guild metadata
                    lastSuccessfulImportMs = t0 + hourMs
                )
            )

            var now = t0 + 2 * dayMs
            val fakeArmoryClient = ForeverArmoryLinkClient(
                clockMillis = { now },
                ioDispatcher = dispatcher,
                htmlFetcher = {
                    Result.success(
                        ArmoryHttpResponse(
                            200,
                            armoryHtml(
                                firstName = "Drug",
                                surname = "Freeyth",
                                level = 60,
                                guild = null,
                                epochMs = now,
                                alchemySkill = 300
                            )
                        )
                    )
                }
            )
            val repo = Phase4A1FakeRepo(listOf(drug.copy(level = 59)), drug.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = offlineMarketClient(),
                personalStore = store,
                armoryLinkClient = fakeArmoryClient,
                autoFetchOnInit = false,
                clockMillis = { now },
                tickIntervalMs = 0L
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // Armory refresh + Campfire sync with missing guild metadata
            vm.refreshSavedArmoryProfile()
            advanceUntilIdle()
            now += hourMs
            vm.syncAndCompare()
            advanceUntilIdle()

            // TrainerSpells Lua import with missing guild metadata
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
            assertTrue(vm.importSavedVariablesLua(lua).isSuccess)
            advanceUntilIdle()

            val chronicle = store.state.value.guildChronicle.guild(euGuildKey)!!
            // Pre-departure history preserved
            assertTrue(chronicle.events.any { it.characterSlug == "drug-freeyth" && it.toLevel == 59 })
            assertTrue(chronicle.events.any { it.characterSlug == "drug-freeyth" && it.kind == GuildChronicleEventKind.MEMBER_LEFT })
            // Post-departure progression NOT attributed to former guild
            assertFalse(chronicle.members["drug-freeyth"]!!.isCurrentlyInRoster)
            assertEquals(59, chronicle.members["drug-freeyth"]!!.highestObservedLevel)
            assertTrue(chronicle.events.none { it.characterSlug == "drug-freeyth" && it.milestoneLevel == 60 })
            assertTrue(chronicle.events.none { it.characterSlug == "drug-freeyth" && it.kind == GuildChronicleEventKind.PROFESSION_MASTERY })
            // Personal progression preserved independently
            assertEquals(60, store.state.value.savedArmoryProfiles.values.first().cachedCharacter?.level)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun targetedGuildProfileRefreshWithExplicitOtherGuild_blocksGuildAttribution() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val drug = hero("char_drug", "Drug Freeyth", 58)
            val store = InMemoryPersonalStore()
            val sT1 = snapshot(
                t0,
                listOf(
                    member("drug-freeyth", "Drug Freeyth", 58, WowClass.SHAMAN),
                    member("alice", "Alice", 49, WowClass.MAGE)
                )
            )
            store.saveFollowedGuild(GuildLedger.recordSync(null, sT1))
            store.recordGuildRosterObservation(sT1)

            val now = t0 + dayMs
            val fakeArmoryClient = ForeverArmoryLinkClient(
                clockMillis = { now },
                ioDispatcher = dispatcher,
                htmlFetcher = { parsed ->
                    val html = if (parsed.characterSlug == "alice") {
                        armoryHtml(
                            firstName = "Alice",
                            surname = "",
                            level = 50,
                            guild = "Completely Different Guild",
                            classEnum = "MAGE",
                            classSlug = "mage",
                            className = "Mage",
                            epochMs = now,
                            alchemySkill = 300
                        )
                    } else {
                        armoryHtml(
                            firstName = "Drug",
                            surname = "Freeyth",
                            level = 59,
                            guild = guildName,
                            epochMs = now
                        )
                    }
                    Result.success(ArmoryHttpResponse(200, html))
                }
            )
            val repo = Phase4A1FakeRepo(listOf(drug), drug.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = offlineMarketClient(),
                personalStore = store,
                armoryLinkClient = fakeArmoryClient,
                autoFetchOnInit = false,
                clockMillis = { now },
                tickIntervalMs = 0L,
                guildFetcher = { _, _, _ -> GuildFetchResult.Success(sT1) }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            vm.refreshGuildMemberProfiles(euGuildKey, forceAll = true)
            advanceUntilIdle()

            val chronicle = store.state.value.guildChronicle.guild(euGuildKey)!!
            assertEquals(59, chronicle.members["drug-freeyth"]!!.highestObservedLevel)
            assertEquals(49, chronicle.members["alice"]!!.highestObservedLevel)
            assertTrue(chronicle.events.none { it.characterSlug == "alice" && it.milestoneLevel == 50 })
            assertTrue(chronicle.events.none { it.characterSlug == "alice" && it.kind == GuildChronicleEventKind.PROFESSION_MASTERY })
            val followed = store.state.value.followedGuilds[euGuildKey]!!
            assertEquals(59, followed.latest!!.members.first { it.normalizedSlug == "drug-freeyth" }.level)
            assertEquals(49, followed.latest!!.members.first { it.normalizedSlug == "alice" }.level)
            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun eligibilityHelper_baselineAloneBlocked_currentMissingGuildAllowed_absenceWindowBlocked() {
        val base = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("baseline-only", "Baseline Only", 40, WowClass.ROGUE)
            )
        )
        val latestWithoutBaselineOnly = snapshot(
            t0 + dayMs,
            listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST))
        )
        val followed = GuildLedger.recordSync(GuildLedger.recordSync(null, base), latestWithoutBaselineOnly)

        // Baseline alone (without chronicle or latest membership) MUST NOT allow attribution
        assertFalse(
            GuildChronicle.isEligibleForGuildAttribution(
                guild = followed,
                chronicleRecord = null,
                characterSlug = "baseline-only",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                observedGuildName = null,
                observedAtEpochMs = t0 + 2 * dayMs
            )
        )

        // Current member with missing guild metadata IS allowed
        assertTrue(
            GuildChronicle.isEligibleForGuildAttribution(
                guild = followed,
                chronicleRecord = null,
                characterSlug = "gloria-lewiz",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                observedGuildName = null,
                observedAtEpochMs = t0 + 2 * dayMs
            )
        )

        // Observation inside known absence window [T2, T3) is blocked; at/after T3 is allowed
        val sT3Rejoin = snapshot(
            t0 + 3 * dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("baseline-only", "Baseline Only", 45, WowClass.ROGUE)
            )
        )
        var chron = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), base)
        chron = GuildChronicle.observeRosterSnapshot(chron, latestWithoutBaselineOnly)
        chron = GuildChronicle.observeRosterSnapshot(chron, sT3Rejoin)
        val rejoinedGuild = GuildLedger.recordSync(followed, sT3Rejoin)

        assertFalse(
            GuildChronicle.isEligibleForGuildAttribution(
                guild = rejoinedGuild,
                chronicleRecord = chron.guild(euGuildKey),
                characterSlug = "baseline-only",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                observedGuildName = guildName,
                observedAtEpochMs = t0 + 2 * dayMs
            )
        )
        assertTrue(
            GuildChronicle.isEligibleForGuildAttribution(
                guild = rejoinedGuild,
                chronicleRecord = chron.guild(euGuildKey),
                characterSlug = "baseline-only",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                observedGuildName = guildName,
                observedAtEpochMs = t0 + 4 * dayMs
            )
        )

        // Direct observeMemberProfile also blocks inside known absence window
        val beforeAbsentObs = chron
        val afterAbsentObs = GuildChronicle.observeMemberProfile(
            state = chron,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "baseline-only",
            characterName = "Baseline Only",
            verifiedLevel = 44,
            observedAtEpochMs = t0 + 2 * dayMs
        )
        assertEquals(beforeAbsentObs, afterAbsentObs)
    }

    @Test
    fun legacyRecovery_skipsDepartedCachedMemberAndOtherGuildSavedArmoryProfile() {
        val base = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST),
                member("former", "Former", 40, WowClass.ROGUE)
            )
        )
        val latest = snapshot(t0 + dayMs, listOf(member("gloria-lewiz", "Gloria Lewiz", 50, WowClass.PRIEST)))
        val followed = GuildLedger.recordSync(GuildLedger.recordSync(null, base), latest)

        val recovered = GuildChronicle.recoverFromLegacyState(
            currentChronicle = GuildChronicleState(),
            followedGuilds = mapOf(euGuildKey to followed),
            cachedMemberProfiles = mapOf(
                "EU|former" to CachedGuildMemberProfile(
                    memberKey = "EU|former",
                    region = WowRegion.EU,
                    characterSlug = "former",
                    name = "Former",
                    professions = listOf(ArmoryProfessionSnapshot("Alchemy", 300, 300, true)),
                    lastCheckedAtEpochMs = t0 + 2 * dayMs
                )
            ),
            savedArmoryProfiles = mapOf(
                "gloria" to SavedArmoryProfileRecord(
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "gloria-lewiz"),
                    locale = "en-us",
                    characterId = "char_g",
                    cachedCharacter = hero("char_g", "Gloria Lewiz", 50, WowClass.PRIEST),
                    guildName = "Another Guild",
                    professions = listOf(ArmoryProfessionSnapshot("Tailoring", 300, 300, true)),
                    lastSuccessfulImportMs = t0 + 2 * dayMs
                )
            )
        ).guild(euGuildKey)!!

        assertTrue(recovered.events.none { it.kind == GuildChronicleEventKind.PROFESSION_MASTERY })
    }

    // ---------- 3. Level 60 evidence, merges, serialization & Guild Hall wording ----------

    @Test
    fun gloria59To60WithNewlyDiscoveredAliceAt60_isAmbiguousAndNeverAwardsExclusiveFirst() {
        val sT1 = snapshot(t0, listOf(member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST)))
        val sT2 = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 60, WowClass.PRIEST),
                member("alice", "Alice", 60, WowClass.MAGE)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2)
        val rec = state.guild(euGuildKey)!!

        assertTrue(rec.firstRecordedLevel60Ambiguous)
        assertNull(rec.firstRecordedLevel60Slug)
        assertNull(rec.firstRecordedLevel60Name)
        assertNull(rec.firstRecordedLevel60ObservedAtMs)
        assertNull(GuildChronicle.firstRecordedLevel60Event(rec))
        assertTrue(rec.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })

        val gloria60 = rec.events.single { it.characterSlug == "gloria-lewiz" && it.milestoneLevel == 60 }
        assertEquals(GuildChronicleEventKind.LEVEL_60_ACHIEVED, gloria60.kind)
        assertEquals(GuildChronicleEvidenceKind.DISCOVERED_LATER, gloria60.evidence)
        assertEquals(59, gloria60.fromLevel)

        val alice60 = rec.events.single { it.characterSlug == "alice" && it.milestoneLevel == 60 }
        assertEquals(GuildChronicleEventKind.LEVEL_60_ACHIEVED, alice60.kind)
        assertEquals(GuildChronicleEvidenceKind.BASELINE_OBSERVED, alice60.evidence)

        val hallState = GuildHallSceneResolver.resolve(
            guild = GuildLedger.recordSync(GuildLedger.recordSync(null, sT1), sT2),
            resolvedMembers = emptyList(),
            nowMs = t0 + 2 * dayMs,
            guildChronicle = rec
        )
        val trailblazer = hallState.achievements.first { it.id == GuildHallAchievementId.LEVEL_60_TRAILBLAZER }
        assertTrue(trailblazer.isUnlocked)
        assertFalse(trailblazer.detailText.contains("Gloria", ignoreCase = true))
        assertFalse(trailblazer.detailText.contains("first Level 60 recorded", ignoreCase = true))
        assertTrue(trailblazer.detailText.contains("unconfirmed", ignoreCase = true))
    }

    @Test
    fun confirmed59To60WithPreviouslyUnknownLevelMemberNowAt60_isAmbiguous() {
        val sT1 = snapshot(
            t0,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST),
                member("bob", "Bob", 0, WowClass.WARRIOR) // unknown level
            )
        )
        val sT2 = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 60, WowClass.PRIEST),
                member("bob", "Bob", 60, WowClass.WARRIOR)
            )
        )

        var state = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        state = GuildChronicle.observeRosterSnapshot(state, sT2)
        val rec = state.guild(euGuildKey)!!

        assertTrue(rec.firstRecordedLevel60Ambiguous)
        assertNull(rec.firstRecordedLevel60Slug)
        assertNull(GuildChronicle.firstRecordedLevel60Event(rec))
        assertTrue(rec.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        assertEquals(2, rec.events.count { it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED })
    }

    @Test
    fun unreliableTimestamp_blocksExclusiveFirst60InRosterAndProfilePaths() {
        val sT1 = snapshot(t0, listOf(member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST)))
        var rosterState = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1)
        rosterState = GuildChronicle.observeRosterSnapshot(
            rosterState,
            snapshot(0L, listOf(member("gloria-lewiz", "Gloria Lewiz", 60, WowClass.PRIEST)))
        )
        val rosterRec = rosterState.guild(euGuildKey)!!
        assertTrue(rosterRec.firstRecordedLevel60Ambiguous)
        assertNull(rosterRec.firstRecordedLevel60Slug)
        assertTrue(rosterRec.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        assertTrue(rosterRec.events.any { it.characterSlug == "gloria-lewiz" && it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED })

        // Unknown-level member observed at 60 via observeMemberProfile sets ambiguous flag
        val sUnknown = snapshot(t0, listOf(member("alice", "Alice", 0, WowClass.MAGE)))
        var profState = GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sUnknown)
        profState = GuildChronicle.observeMemberProfile(
            state = profState,
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            characterSlug = "alice",
            characterName = "Alice",
            verifiedLevel = 60,
            observedAtEpochMs = t0 + hourMs
        )
        val profRec = profState.guild(euGuildKey)!!
        assertTrue(profRec.firstRecordedLevel60Ambiguous)
        assertNull(profRec.firstRecordedLevel60Slug)
        assertTrue(profRec.events.any {
            it.characterSlug == "alice" &&
                it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED &&
                it.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED
        })
    }

    @Test
    fun bidirectionalAndRepeatedMerges_areDeterministicIdempotentAndNeverResurrectInvalidFirst60() {
        fun makeRecord(
            events: List<GuildChronicleEvent>,
            members: Map<String, GuildChronicleMemberState>,
            first60Slug: String? = null,
            first60Name: String? = null,
            first60At: Long? = null,
            ambiguous: Boolean = false,
            lastCompleteSlugs: Set<String> = emptySet(),
            lastCompleteAt: Long? = null
        ) = GuildChronicleGuildRecord(
            guildKey = euGuildKey,
            slug = guildSlug,
            name = guildName,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            firstObservedEpochMs = t0,
            lastObservedEpochMs = t0 + 3 * dayMs,
            hadLevel60AtFirstObservation = false,
            firstRecordedLevel60Slug = first60Slug,
            firstRecordedLevel60Name = first60Name,
            firstRecordedLevel60ObservedAtMs = first60At,
            firstRecordedLevel60Ambiguous = ambiguous,
            lastCompleteMemberSlugs = lastCompleteSlugs,
            lastCompleteObservedAtMs = lastCompleteAt,
            members = members,
            events = events
        )

        fun first60Ev(slug: String, name: String, ts: Long, fromLv: Int = 59) = GuildChronicleEvent(
            id = GuildChronicle.level60EventId(euGuildKey, slug),
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            kind = GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60,
            evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
            source = GuildChronicleObservationSource.GUILD_ROSTER,
            observedAtEpochMs = ts,
            characterSlug = slug,
            characterName = name,
            fromLevel = fromLv,
            toLevel = 60,
            milestoneLevel = 60,
            headline = "$name reached Level 60",
            detail = "First level 60 recorded by Maru · Lv $fromLv → 60"
        )

        fun baseline60Ev(slug: String, name: String, ts: Long) = GuildChronicleEvent(
            id = GuildChronicle.level60EventId(euGuildKey, slug),
            guildKey = euGuildKey,
            guildName = guildName,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
            evidence = GuildChronicleEvidenceKind.BASELINE_OBSERVED,
            source = GuildChronicleObservationSource.GUILD_ROSTER,
            observedAtEpochMs = ts,
            characterSlug = slug,
            characterName = name,
            toLevel = 60,
            milestoneLevel = 60,
            headline = "$name already at Level 60",
            detail = "Already Level 60 when first observed"
        )

        // A) Contradictory FIRST_RECORDED_LEVEL_60 at SAME timestamp -> both demoted, ambiguous in BOTH orders
        val tieA = makeRecord(
            events = listOf(first60Ev("gloria-lewiz", "Gloria Lewiz", t0 + dayMs)),
            members = emptyMap(),
            first60Slug = "gloria-lewiz",
            first60Name = "Gloria Lewiz",
            first60At = t0 + dayMs
        )
        val tieB = makeRecord(
            events = listOf(first60Ev("alice", "Alice", t0 + dayMs)),
            members = emptyMap(),
            first60Slug = "alice",
            first60Name = "Alice",
            first60At = t0 + dayMs
        )
        val tieAB = GuildChronicle.mergeGuildRecords(tieA, tieB)
        val tieBA = GuildChronicle.mergeGuildRecords(tieB, tieA)
        assertEquals(tieAB, tieBA)
        assertTrue(tieAB.firstRecordedLevel60Ambiguous)
        assertNull(tieAB.firstRecordedLevel60Slug)
        assertTrue(tieAB.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        assertEquals(2, tieAB.events.count { it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED })
        // Idempotent on repeated merges
        assertEquals(tieAB, GuildChronicle.mergeGuildRecords(tieAB, tieA))
        assertEquals(tieAB, GuildChronicle.mergeGuildRecords(tieAB, tieB))

        // B) Earlier FIRST_RECORDED_LEVEL_60(T1) vs later FIRST_RECORDED_LEVEL_60(T2) -> earlier wins in BOTH orders
        val early = makeRecord(
            events = listOf(first60Ev("drug-freeyth", "Drug Freeyth", t0 + dayMs)),
            members = emptyMap(),
            first60Slug = "drug-freeyth",
            first60Name = "Drug Freeyth",
            first60At = t0 + dayMs
        )
        val late = makeRecord(
            events = listOf(first60Ev("gloria-lewiz", "Gloria Lewiz", t0 + 2 * dayMs)),
            members = emptyMap(),
            first60Slug = "gloria-lewiz",
            first60Name = "Gloria Lewiz",
            first60At = t0 + 2 * dayMs
        )
        val earlyLate = GuildChronicle.mergeGuildRecords(early, late)
        val lateEarly = GuildChronicle.mergeGuildRecords(late, early)
        assertEquals(earlyLate, lateEarly)
        assertFalse(earlyLate.firstRecordedLevel60Ambiguous)
        assertEquals("drug-freeyth", earlyLate.firstRecordedLevel60Slug)
        assertEquals(1, earlyLate.events.count { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        assertEquals(
            GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
            earlyLate.events.single { it.characterSlug == "gloria-lewiz" }.evidence
        )

        // C) FIRST_RECORDED_LEVEL_60(T2) merged with BASELINE_OBSERVED(T2) -> demoted & ambiguous
        val claimed = makeRecord(
            events = listOf(first60Ev("gloria-lewiz", "Gloria Lewiz", t0 + dayMs)),
            members = emptyMap(),
            first60Slug = "gloria-lewiz",
            first60Name = "Gloria Lewiz",
            first60At = t0 + dayMs
        )
        val withBaseline = makeRecord(
            events = listOf(baseline60Ev("alice", "Alice", t0 + dayMs)),
            members = emptyMap()
        )
        val cb = GuildChronicle.mergeGuildRecords(claimed, withBaseline)
        val bc = GuildChronicle.mergeGuildRecords(withBaseline, claimed)
        assertEquals(cb, bc)
        assertTrue(cb.firstRecordedLevel60Ambiguous)
        assertNull(cb.firstRecordedLevel60Slug)
        assertTrue(cb.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })

        // D) Sticky ambiguity cannot be overwritten by clean backup
        val ambig = makeRecord(
            events = listOf(first60Ev("gloria-lewiz", "Gloria Lewiz", t0 + dayMs)),
            members = emptyMap(),
            ambiguous = true
        )
        val sticky = GuildChronicle.mergeGuildRecords(ambig, claimed)
        assertTrue(sticky.firstRecordedLevel60Ambiguous)
        assertNull(sticky.firstRecordedLevel60Slug)
        assertTrue(sticky.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })

        // E) DISCOVERED_LATER event is never resurrected as FIRST_RECORDED_LEVEL_60
        val discoveredOnly = makeRecord(
            events = listOf(
                first60Ev("gloria-lewiz", "Gloria Lewiz", t0 + dayMs).copy(
                    kind = GuildChronicleEventKind.LEVEL_60_ACHIEVED,
                    evidence = GuildChronicleEvidenceKind.DISCOVERED_LATER
                )
            ),
            members = emptyMap(),
            ambiguous = false
        )
        val reMerged = GuildChronicle.mergeGuildRecords(discoveredOnly, discoveredOnly)
        assertNull(reMerged.firstRecordedLevel60Slug)
        assertTrue(reMerged.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })

        // F) Departed member on one device (lastLeft = T2) wins over stale profile timestamp (T3, lastLeft = null)
        val departedRec = makeRecord(
            events = emptyList(),
            members = mapOf(
                "alice" to GuildChronicleMemberState(
                    characterSlug = "alice",
                    characterName = "Alice",
                    firstSeenEpochMs = t0,
                    lastObservedEpochMs = t0 + dayMs,
                    isCurrentlyInRoster = false,
                    lastLeftEpochMs = t0 + dayMs,
                    leaveCount = 1
                )
            ),
            lastCompleteSlugs = setOf("gloria-lewiz"),
            lastCompleteAt = t0 + dayMs
        )
        val staleActiveRec = makeRecord(
            events = emptyList(),
            members = mapOf(
                "alice" to GuildChronicleMemberState(
                    characterSlug = "alice",
                    characterName = "Alice",
                    firstSeenEpochMs = t0,
                    lastObservedEpochMs = t0 + 2 * dayMs,
                    isCurrentlyInRoster = true
                )
            )
        )
        assertFalse(GuildChronicle.mergeGuildRecords(departedRec, staleActiveRec).members["alice"]!!.isCurrentlyInRoster)
        assertFalse(GuildChronicle.mergeGuildRecords(staleActiveRec, departedRec).members["alice"]!!.isCurrentlyInRoster)
    }

    @Test
    fun transferCodecRoundTrip_reconcilesCorruptedContradictoryFirst60AndPreservesAmbiguity() {
        val sT1 = snapshot(t0, listOf(member("gloria-lewiz", "Gloria Lewiz", 59, WowClass.PRIEST)))
        val sT2 = snapshot(
            t0 + dayMs,
            listOf(
                member("gloria-lewiz", "Gloria Lewiz", 60, WowClass.PRIEST),
                member("alice", "Alice", 60, WowClass.MAGE)
            )
        )
        val state = GuildChronicle.observeRosterSnapshot(
            GuildChronicle.observeRosterSnapshot(GuildChronicleState(), sT1),
            sT2
        )
        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = t0 + 2 * dayMs,
                preferences = null,
                characters = emptyList(),
                simProfiles = emptyList(),
                personalState = PersonalLocalState(guildChronicle = state)
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        val rec = decoded.personalState.guildChronicle.guild(euGuildKey)!!
        assertTrue(rec.firstRecordedLevel60Ambiguous)
        assertNull(rec.firstRecordedLevel60Slug)

        // Inject a corrupted JSON record claiming Gloria was FIRST_RECORDED_LEVEL_60 alongside Alice BASELINE_OBSERVED at same T2
        val root = JSONObject(encoded)
        val guildJson = root.getJSONObject("personalState")
            .getJSONObject("guildChronicle")
            .getJSONObject("guilds")
            .getJSONObject(euGuildKey)
        guildJson.put("firstRecordedLevel60Ambiguous", false)
        guildJson.put("firstRecordedLevel60Slug", "gloria-lewiz")
        guildJson.put("firstRecordedLevel60Name", "Gloria Lewiz")
        guildJson.put("firstRecordedLevel60ObservedAtMs", t0 + dayMs)
        val eventsArr = guildJson.getJSONArray("events")
        for (i in 0 until eventsArr.length()) {
            val ev = eventsArr.getJSONObject(i)
            if (ev.optString("characterSlug") == "gloria-lewiz" && ev.optInt("milestoneLevel") == 60) {
                ev.put("kind", GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60.name)
                ev.put("evidence", GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION.name)
            }
        }
        val repaired = PhoneTransferCodec.decodeBundle(root.toString()).getOrThrow()
            .personalState.guildChronicle.guild(euGuildKey)!!
        assertTrue(repaired.firstRecordedLevel60Ambiguous)
        assertNull(repaired.firstRecordedLevel60Slug)
        assertNull(GuildChronicle.firstRecordedLevel60Event(repaired))
        assertTrue(repaired.events.none { it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 })
        assertEquals(2, repaired.events.count { it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED })
    }
}

private class Phase4A1FakeRepo(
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
