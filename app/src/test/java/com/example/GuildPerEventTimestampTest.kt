package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.GuildLedger
import com.example.data.GuildMilestoneKind
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.mergePersonalStateIdempotent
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
class GuildPerEventTimestampTest {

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

    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs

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

    private fun baseMembers(): List<GuildRosterMemberSnapshot> = listOf(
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
            characterSlug = "kael-arrow",
            name = "Kael Arrow",
            level = 43,
            wowClass = WowClass.HUNTER,
            rankId = 2,
            rankName = "Raider",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kael-arrow")
        ),
        GuildRosterMemberSnapshot(
            characterSlug = "mira-storm",
            name = "Mira Storm",
            level = 54,
            wowClass = WowClass.DRUID,
            rankId = 2,
            rankName = "Raider",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "mira-storm")
        )
    )

    private fun guildSnapshot(
        observedAtMs: Long,
        members: List<GuildRosterMemberSnapshot>
    ) = GuildSnapshot(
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

    private fun buildTwoEventGuildRecord(nowMs: Long): Triple<com.example.data.FollowedGuildRecord, Long, Long> {
        val baselineAt = nowMs - 5L * dayMs
        val joinDetectedAt = nowMs - 2L * dayMs
        val levelUpDetectedAt = nowMs - 3L * hourMs
        val quietSyncAt = nowMs - 10L * 60_000L

        val vexWarlock = GuildRosterMemberSnapshot(
            characterSlug = "vex-shadow",
            name = "Vex Shadow",
            level = 10,
            wowClass = WowClass.WARLOCK,
            rankId = 4,
            rankName = "Initiate",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "vex-shadow")
        )

        val snap0 = guildSnapshot(baselineAt, baseMembers())
        val snap1Join = guildSnapshot(joinDetectedAt, baseMembers() + vexWarlock)
        val snap2LevelUp = guildSnapshot(
            levelUpDetectedAt,
            (baseMembers() + vexWarlock).map { m ->
                if (m.normalizedSlug == "kael-arrow") m.copy(level = 44) else m
            }
        )
        val snap3Quiet = snap2LevelUp.copy(observedAtEpochMs = quietSyncAt)

        val afterBaseline = GuildLedger.recordSync(null, snap0)
        val afterJoin = GuildLedger.recordSync(afterBaseline, snap1Join)
        val afterLevelUp = GuildLedger.recordSync(afterJoin, snap2LevelUp)
        val afterQuiet = GuildLedger.recordSync(afterLevelUp, snap3Quiet)
        return Triple(afterQuiet, joinDetectedAt, levelUpDetectedAt)
    }

    @Test
    fun guildLedger_preservesDistinctDetectedAtMillisAcrossSyncsDedupAndIndividualExpiry() {
        val nowMs = 1_796_562_000_000L
        val (record, joinDetectedAt, levelUpDetectedAt) = buildTwoEventGuildRecord(nowMs)

        val milestones = record.recentMilestones(nowMs)
        assertEquals("Both unexpired events must be retained newest-first", 2, milestones.size)

        val levelMilestone = milestones[0]
        val joinMilestone = milestones[1]
        assertEquals(GuildMilestoneKind.LEVEL_UP, levelMilestone.kind)
        assertEquals("kael-arrow", levelMilestone.characterSlug)
        assertEquals(levelUpDetectedAt, levelMilestone.detectedAtMillis)

        assertEquals(GuildMilestoneKind.JOINED, joinMilestone.kind)
        assertEquals("vex-shadow", joinMilestone.characterSlug)
        assertEquals(joinDetectedAt, joinMilestone.detectedAtMillis)

        // Stable deduplication keys match (guildKey, character, eventType, targetValue)
        assertEquals(
            "${record.guildKey}|kael-arrow|LEVEL:44",
            GuildLedger.milestoneEventKey(record.guildKey, levelMilestone)
        )
        assertEquals(
            "${record.guildKey}|vex-shadow|JOIN:${record.guildKey}",
            GuildLedger.milestoneEventKey(record.guildKey, joinMilestone)
        )

        // Merging duplicate events stamped with a later sync time must keep original timestamps
        val laterSyncMs = nowMs - 60_000L
        val replayed = GuildLedger.mergeMilestones(
            guildKey = record.guildKey,
            existing = record.lastMilestones,
            existingFallbackObservedAt = record.lastMilestonesObservedAtEpochMs,
            incoming = listOf(
                levelMilestone.copy(detectedAtMillis = laterSyncMs),
                joinMilestone.copy(detectedAtMillis = laterSyncMs)
            ),
            incomingFallbackObservedAt = laterSyncMs,
            nowMs = nowMs
        )
        assertEquals(2, replayed.size)
        assertEquals(levelUpDetectedAt, replayed.first { it.kind == GuildMilestoneKind.LEVEL_UP }.detectedAtMillis)
        assertEquals(joinDetectedAt, replayed.first { it.kind == GuildMilestoneKind.JOINED }.detectedAtMillis)

        // Armory inspection of an unrelated member preserves existing events' original timestamps
        val armoryCheckAt = nowMs - 5L * 60_000L
        val afterArmory = GuildLedger.recordMemberArmoryLevelUpdate(
            existing = record,
            characterSlug = "mira-storm",
            verifiedLevel = 55,
            observedAtEpochMs = armoryCheckAt,
            wowClass = WowClass.DRUID,
            memberName = "Mira Storm"
        )
        assertEquals(3, afterArmory.lastMilestones.size)
        assertEquals(armoryCheckAt, afterArmory.lastMilestones.first { it.characterSlug == "mira-storm" }.detectedAtMillis)
        assertEquals(levelUpDetectedAt, afterArmory.lastMilestones.first { it.characterSlug == "kael-arrow" }.detectedAtMillis)
        assertEquals(joinDetectedAt, afterArmory.lastMilestones.first { it.characterSlug == "vex-shadow" }.detectedAtMillis)

        // Individual expiry: once the 2d-old join exceeds 7 days, only the join expires while the 3h-old level-up remains
        val afterJoinExpiredNow = joinDetectedAt + GuildLedger.MILESTONE_EXPIRY_MS + 60_000L
        val remaining = record.recentMilestones(afterJoinExpiredNow)
        assertEquals(1, remaining.size)
        assertEquals("kael-arrow", remaining.single().characterSlug)
        assertEquals(levelUpDetectedAt, remaining.single().detectedAtMillis)
    }

    @Test
    fun personalStore_persistsAndMergesPerEventDetectedAtMillisAcrossReloads() {
        val nowMs = 1_796_562_000_000L
        val (record, joinDetectedAt, levelUpDetectedAt) = buildTwoEventGuildRecord(nowMs)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "guild_per_event_timestamp_test_prefs"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val writerStore = SharedPreferencesPersonalStore(context, prefsName)
        writerStore.saveFollowedGuild(record)

        val reloadedStore = SharedPreferencesPersonalStore(context, prefsName)
        val reloaded = reloadedStore.state.value.followedGuilds[record.guildKey]
        assertNotNull(reloaded)
        val reloadedLevel = reloaded!!.lastMilestones.first { it.kind == GuildMilestoneKind.LEVEL_UP }
        val reloadedJoin = reloaded.lastMilestones.first { it.kind == GuildMilestoneKind.JOINED }
        assertEquals(levelUpDetectedAt, reloadedLevel.detectedAtMillis)
        assertEquals(joinDetectedAt, reloadedJoin.detectedAtMillis)

        // Merging a newer state whose duplicate events carry a newer timestamp keeps the earliest detectedAtMillis
        val newerSyncMs = nowMs - 2L * 60_000L
        val primaryWithNewerTs = record.copy(
            lastCheckedAtEpochMs = newerSyncMs,
            lastMilestones = record.lastMilestones.map { it.copy(detectedAtMillis = newerSyncMs) },
            lastMilestonesObservedAtEpochMs = newerSyncMs
        )
        val merged = mergePersonalStateIdempotent(
            current = reloadedStore.state.value,
            incoming = reloadedStore.state.value.copy(
                followedGuilds = mapOf(record.guildKey to primaryWithNewerTs)
            )
        )
        val mergedGuild = merged.followedGuilds[record.guildKey]!!
        assertEquals(
            levelUpDetectedAt,
            mergedGuild.lastMilestones.first { it.kind == GuildMilestoneKind.LEVEL_UP }.detectedAtMillis
        )
        assertEquals(
            joinDetectedAt,
            mergedGuild.lastMilestones.first { it.kind == GuildMilestoneKind.JOINED }.detectedAtMillis
        )
    }

    @Test
    fun guildScreenAndCampfire_showIndependentPerEventTimestampsWithCleanHeaders() {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val caps = ShadowNetworkCapabilities.newInstance()
        Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)

        val currentNow = System.currentTimeMillis()
        val (guildRecord, _, _) = buildTwoEventGuildRecord(currentNow)
        val drug = drugShaman()
        val drugProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "People Centered Violence",
            lastSuccessfulImportMs = currentNow - 15L * 60_000L
        )

        val store = InMemoryPersonalStore()
        store.saveArmoryProfile(drugProfile)
        store.saveFollowedGuild(guildRecord)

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

        // Campfire: outer header shows guild title only (no shared relative age), each event row carries its own age
        composeRule.onNodeWithTag("campfire_guild_entry_row").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_title", useUnmergedTree = true)
            .assertTextEquals("People Centered Violence")
        val headerSemanticsText = composeRule
            .onNodeWithTag("campfire_guild_entry_header", useUnmergedTree = true)
            .fetchSemanticsNode()
            .children
            .mapNotNull { child ->
                child.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }
                    ?.joinToString(" ") { it.text }
            }
            .joinToString(" ")
        assertFalse("Campfire guild header must not carry shared 3h ago time", headerSemanticsText.contains("3h ago"))
        assertFalse("Campfire guild header must not carry shared 2d ago time", headerSemanticsText.contains("2d ago"))

        composeRule.onNodeWithTag("campfire_guild_event_row_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_subtitle", useUnmergedTree = true)
            .assertTextContains("Kael Arrow reached Lv 44", substring = true)
        composeRule.onNodeWithTag("campfire_guild_entry_age", useUnmergedTree = true)
            .assertTextEquals("3h ago")

        // The 2d-old join (> 8h) expires automatically from Campfire while remaining visible on Guild
        composeRule.onAllNodesWithTag("campfire_guild_event_row_1", useUnmergedTree = true)
            .assertCountEquals(0)

        // Navigate to Guild tab and verify clean "CONFIRMED CHANGES" header + per-event Observed timestamps
        composeRule.onNodeWithTag("campfire_guild_entry_row").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_observation_status")
        composeRule.onNodeWithTag("guild_milestones_header")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("Confirmed changes")

        composeRule.onNodeWithTag("guild_milestone_detail_0", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextEquals("Up from Lv 43 · Hunter · Observed 3h ago")

        composeRule.onNodeWithTag("guild_milestone_1")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("guild_milestone_detail_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Lv 10 Warlock · Observed 2d ago")
        assertTrue(guildRecord.lastMilestones.mapNotNull { it.detectedAtMillis }.distinct().size == 2)
    }
}
