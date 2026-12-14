package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.domain.*
import com.example.ui.MaruViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class CharacterLevelReconciliationTest {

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
        level = 53,
        averageItemLevel = 45,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private val altHero = ForeverCharacter(
        id = "maru_alt",
        name = "DrugAlt",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.WARRIOR,
        spec = "Arms",
        level = 30,
        averageItemLevel = 28,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun guildSnapshot(at: Long, drugLevel: Int) = GuildSnapshot(
        guildKey = guildKey,
        slug = guildSlug,
        name = "Dahna And Friends",
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = 2,
        members = listOf(
            GuildRosterMemberSnapshot("drug", "Drug", drugLevel, WowClass.SHAMAN, 1, "Member"),
            GuildRosterMemberSnapshot("drugalt", "DrugAlt", 30, WowClass.WARRIOR, 2, "Member")
        ),
        observedAtEpochMs = at,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
    )

    @Test
    fun guildLevelUpUpdatesEffectiveLevelAndAccomplishmentBeforeArmorySync() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val store = SharedPreferencesPersonalStore(context, "level_recon_test_${System.nanoTime()}")
            
            // Record initial guild snapshot at Lv 53
            val snap1 = guildSnapshot(t0, 53)
            val rec1 = GuildLedger.recordSync(null, snap1)
            store.saveFollowedGuild(rec1!!)

            val repo = LevelReconFakeRepo(characters = listOf(hero, altHero), activeId = hero.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "local",
                personalStore = store,
                autoFetchOnInit = false,
                clockMillis = { t0 + 10_000L }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            assertEquals(53, vm.uiState.value.activeCharacter?.level)

            // Now guild sync reports Drug reached Lv 54
            val snap2 = guildSnapshot(t0 + 5_000L, 54)
            val rec2 = GuildLedger.recordSync(rec1, snap2)
            store.saveFollowedGuild(rec2!!)
            runCurrent()

            // Effective level in top switcher / activeCharacter must be 54 immediately before any Armory sync
            assertEquals(54, vm.uiState.value.activeCharacter?.level)

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun nonRegressionWhenOlderArmorySnapshotArrives() {
        val profile = SavedArmoryProfileRecord(
            armoryUrl = "https://...",
            locale = "en-us",
            characterId = hero.id,
            cachedCharacter = hero.copy(level = 53),
            lastSuccessfulImportMs = t0
        )
        val snapshotLv54 = guildSnapshot(t0 + 10_000L, 54)
        val rec = GuildLedger.recordSync(null, snapshotLv54)!!

        val reconciled = GuildLedger.reconcileCharacterLevel(hero, listOf(rec), mapOf(hero.id to profile))
        assertEquals("Should respect higher observed level 54 from guild snapshot", 54, reconciled)
    }

    @Test
    fun matchingCharacterNameAndRealmScopingPreventsAltsFromOverwritingWrongLevel() {
        val altHero = altHero.copy(name = "DrugAlt")
        val snapshot = guildSnapshot(t0, 54) // Drug is 54, DrugAlt is 30
        val rec = GuildLedger.recordSync(null, snapshot)!!

        val recAltLevel = GuildLedger.reconcileCharacterLevel(altHero, listOf(rec), emptyMap())
        assertEquals("DrugAlt must remain at its own level 30, not take Drug's level 54", 30, recAltLevel)
    }
}

private class LevelReconFakeRepo(
    characters: List<ForeverCharacter>,
    activeId: String?
) : MaruRepository {
    private val prefs = MutableStateFlow<UserPreferences?>(
        UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
    )
    private val chars = MutableStateFlow(characters)
    private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

    override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
    override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
    override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims
    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        prefs.value = UserPreferences("local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId)
        return Result.success(Unit)
    }

    override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
        chars.value = chars.value.filterNot { it.id == character.id } + character
        return Result.success(character.id)
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        chars.value = chars.value.filterNot { it.id == characterId }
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
