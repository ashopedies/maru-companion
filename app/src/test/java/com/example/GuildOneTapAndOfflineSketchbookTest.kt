package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryHttpResponse
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.ArmoryProfilePreview
import com.example.data.ArmoryReportedStats
import com.example.data.ArmoryTalent
import com.example.data.ArmoryTalentTree
import com.example.data.CachedGuildMemberProfile
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmorySearchAndGuildClient
import com.example.data.GuildCharacterPairing
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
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
import com.example.data.TransferPreferences
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.GuildRosterRefreshProgress
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GuildOneTapAndOfflineSketchbookTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val fixedNowMs = 1_796_650_000_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeRepo(
        initialChars: List<ForeverCharacter>,
        activeId: String? = initialChars.firstOrNull()?.id
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(initialChars)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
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

    private fun setOnlineConnectivity(online: Boolean) {
        val cm = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        if (online) {
            val caps = ShadowNetworkCapabilities.newInstance()
            Shadows.shadowOf(caps).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowCm.setNetworkCapabilities(cm.activeNetwork, caps)
        } else {
            shadowCm.setNetworkCapabilities(cm.activeNetwork, null)
        }
    }

    private fun captureUiPng(fileName: String, waitIdle: Boolean = true, includeDialogs: Boolean = false) {
        if (waitIdle) composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        var root: File? = File(System.getProperty("user.dir") ?: ".")
        while (root != null && !File(root, "settings.gradle.kts").exists()) {
            root = root.parentFile
        }
        val baseDir = root?.let { File(it, ".aistudio") }
            ?: File("/app/applet/.aistudio")
        val outDir = File(baseDir, "artifacts/brain/5bba8f1d-922e-455a-b6de-40ccd0a36fdc/renders")
        outDir.mkdirs()
        composeRule.runOnUiThread {
            val baseDecor: View = composeRule.activity.window.decorView
            val width = baseDecor.width.coerceAtLeast(1)
            val height = baseDecor.height.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            baseDecor.draw(canvas)
            if (includeDialogs && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                val windowViews = android.view.inspector.WindowInspector.getGlobalWindowViews()
                windowViews.filter { it !== baseDecor }.forEach { dialogView ->
                    canvas.save()
                    val loc = IntArray(2)
                    dialogView.getLocationOnScreen(loc)
                    canvas.translate(loc[0].toFloat(), loc[1].toFloat())
                    dialogView.draw(canvas)
                    canvas.restore()
                }
            }
            FileOutputStream(File(outDir, fileName)).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            assertTrue(File(outDir, fileName).length() > 1_000L)
            bitmap.recycle()
        }
    }

    private fun drugHero() = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 54,
        averageItemLevel = 42,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun witaHero(wand: EquippedSlotItem? = midWand()) = ForeverCharacter(
        id = "armory_eu_wita_pargur",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 31,
        averageItemLevel = 31,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOfNotNull(wand)
    )

    private fun oldWand() = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 11288,
        name = "Greater Magic Wand",
        itemLevel = 18,
        rarity = ItemRarity.UNCOMMON,
        stats = CharacterStats(weaponDps = 17.5)
    )

    private fun midWand() = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 5246,
        name = "Excavation Rod",
        itemLevel = 26,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(intellect = 4.0, spirit = 5.0, weaponDps = 27.9)
    )

    private fun koraHero(spec: String = "Wiederherstellung") = ForeverCharacter(
        id = "armory_eu_kora_heilt",
        name = "Kora Heilt",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = 48,
        averageItemLevel = 40,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun drugSavedProfile() = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
        locale = "en-us",
        characterId = "armory_eu_drug_freeyth",
        cachedCharacter = drugHero(),
        guildName = "People Centered Violence",
        professions = listOf(
            ArmoryProfessionSnapshot("Alchemy", 225, 300, isPrimary = true),
            ArmoryProfessionSnapshot("Herbalism", 240, 300, isPrimary = true)
        ),
        talentTrees = listOf(
            ArmoryTalentTree("enhancement", "Enhancement", 31, listOf(ArmoryTalent(1, "Flurry", 5))),
            ArmoryTalentTree("restoration", "Restoration", 6, emptyList())
        ),
        lastSuccessfulImportMs = fixedNowMs - 600_000L
    )

    private fun witaSavedProfile() = SavedArmoryProfileRecord(
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita-pargur"),
        locale = "en-us",
        characterId = "armory_eu_wita_pargur",
        cachedCharacter = witaHero(),
        guildName = "People Centered Violence",
        professions = listOf(
            ArmoryProfessionSnapshot("Alchemy", 140, 225, isPrimary = true),
            ArmoryProfessionSnapshot("Tailoring", 175, 0, isPrimary = true)
        ),
        talentTrees = listOf(
            ArmoryTalentTree("discipline", "Discipline", 5, emptyList()),
            ArmoryTalentTree("shadow", "Shadow", 22, emptyList())
        ),
        lastSuccessfulImportMs = fixedNowMs - 600_000L
    )

    private fun fourMemberSnapshot(observedAt: Long = fixedNowMs - 1_800_000L) = GuildSnapshot(
        guildKey = "eu:people-centered-violence",
        slug = "people-centered-violence",
        name = "People Centered Violence",
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        memberCount = 4,
        members = listOf(
            GuildRosterMemberSnapshot(
                characterSlug = "drug-freeyth",
                name = "Drug Freeyth",
                level = 54,
                wowClass = WowClass.SHAMAN,
                rankId = 0,
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "kora-heilt",
                name = "Kora Heilt",
                level = 48,
                wowClass = WowClass.SHAMAN,
                rankId = 1,
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "kora-heilt")
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "elorah-dahna",
                name = "Elorah Dahna",
                level = 0, // Unverified level -> "Level unknown" (never fabricate 1)
                wowClass = WowClass.DRUID,
                rankId = 2,
                rosterSpecName = "Protection",
                rosterRoleRaw = "TANK", // Explicit Armory-reported role!
                armoryUrl = null
            ),
            GuildRosterMemberSnapshot(
                characterSlug = "tali-novice",
                name = "Tali Novice",
                level = 29,
                wowClass = WowClass.PRIEST,
                rankId = 2,
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "tali-novice")
            )
        ),
        observedAtEpochMs = observedAt,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence")
    )

    private fun staleTaliCachedProfile() = CachedGuildMemberProfile(
        memberKey = GuildPlanning.memberKey(WowRegion.EU, "tali-novice"),
        characterSlug = "tali-novice",
        region = WowRegion.EU,
        name = "Tali Novice",
        level = 29,
        wowClass = WowClass.PRIEST,
        verifiedSpec = "Shadow",
        talentTrees = listOf(
            ArmoryTalentTree("discipline", "Discipline", 10, emptyList()),
            ArmoryTalentTree("holy", "Holy", 10, emptyList()), // Ambiguous split -> "Role unknown"
            ArmoryTalentTree("shadow", "Shadow", 0, emptyList())
        ),
        professions = listOf(ArmoryProfessionSnapshot("Enchanting", 0, 0, isPrimary = true)), // Skill 0 -> "Skill unknown"
        armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "tali-novice"),
        lastCheckedAtEpochMs = fixedNowMs - 8 * 3_600_000L
    )

    private fun secondGuildRecord() = FollowedGuildRecord(
        guildKey = "eu:second-warband",
        slug = "second-warband",
        name = "Second Warband",
        region = WowRegion.EU,
        faction = WowFaction.HORDE,
        ruleset = WowRuleset.Normal,
        guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "second-warband"),
        followedAtEpochMs = fixedNowMs - 7_200_000L,
        latest = GuildSnapshot(
            guildKey = "eu:second-warband",
            slug = "second-warband",
            name = "Second Warband",
            region = WowRegion.EU,
            memberCount = 1,
            members = listOf(
                GuildRosterMemberSnapshot(
                    characterSlug = "baku-tank",
                    name = "Baku Tank",
                    level = 60,
                    wowClass = WowClass.WARRIOR,
                    rankId = 0,
                    rosterSpecName = "Protection",
                    rosterRoleRaw = "TANK",
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "baku-tank")
                )
            ),
            observedAtEpochMs = fixedNowMs - 3_600_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "second-warband")
        ),
        syncCount = 1
    )

    @Test
    fun one_tap_refresh_dedups_requests_persists_partial_success_marks_cached_age_and_isolates_guilds() = runTest(testDispatcher) {
        setOnlineConnectivity(true)
        val drug = drugHero()
        val wita = witaHero()
        val guild1 = FollowedGuildRecord(
            guildKey = "eu:people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            followedAtEpochMs = fixedNowMs - 7_200_000L,
            latest = fourMemberSnapshot(),
            syncCount = 1
        )
        val guild2 = secondGuildRecord()

        val store = InMemoryPersonalStore()
        store.setPlayIntent(drug.id, CharacterPlayIntent.SOLO_DAMAGE)
        store.saveArmoryProfile(drugSavedProfile())
        store.saveArmoryProfile(witaSavedProfile())
        store.saveFollowedGuild(guild1)
        store.saveFollowedGuild(guild2)
        store.saveCachedGuildMemberProfile(staleTaliCachedProfile())

        val koraGate = CompletableDeferred<Unit>()
        val taliGate = CompletableDeferred<Unit>()
        val koraCalls = AtomicInteger(0)
        val taliCalls = AtomicInteger(0)

        val viewModelStore = androidx.lifecycle.ViewModelStore()
        val vm = androidx.lifecycle.ViewModelProvider(
            viewModelStore,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    MaruViewModel(
                        repository = FakeRepo(listOf(drug, wita), drug.id),
                        marketClient = SaddlebagAndNewsClient(),
                        personalStore = store,
                        clockMillis = { fixedNowMs },
                        tickIntervalMs = 0L,
                        autoFetchOnInit = false,
                        guildFetcher = { _, slug, _ ->
                            if (slug == "people-centered-violence") {
                                GuildFetchResult.Success(fourMemberSnapshot(fixedNowMs))
                            } else {
                                GuildFetchResult.Success(guild2.latest!!)
                            }
                        },
                        guildProfileFetcher = { canonicalUrl ->
                            when {
                                canonicalUrl.endsWith("/kora-heilt") -> {
                                    koraCalls.incrementAndGet()
                                    koraGate.await()
                                    ArmoryFetchResult.Success(
                                        preview = ArmoryProfilePreview(
                                            armoryUrl = canonicalUrl,
                                            locale = "de-de",
                                            character = koraHero(),
                                            localizedClassName = "Schamane",
                                            raceName = "Tauren",
                                            guildName = "People Centered Violence",
                                            professions = listOf(
                                                ArmoryProfessionSnapshot("Alchemy", 265, 300, isPrimary = true),
                                                ArmoryProfessionSnapshot("Herbalism", 280, 300, isPrimary = true)
                                            ),
                                            reportedStats = ArmoryReportedStats(),
                                            missingFields = emptyList(),
                                            blizzardLastUpdatedIso = "2026-12-09T03:00:00Z",
                                            fetchedAtEpochMs = fixedNowMs,
                                            talentTrees = listOf(
                                                ArmoryTalentTree("elemental-combat", "Elemental Combat", 0, emptyList()),
                                                ArmoryTalentTree("enhancement", "Enhancement", 5, emptyList()),
                                                ArmoryTalentTree("restoration", "Wiederherstellung", 31, emptyList())
                                            )
                                        )
                                    )
                                }

                                canonicalUrl.endsWith("/tali-novice") -> {
                                    taliCalls.incrementAndGet()
                                    taliGate.await()
                                    ArmoryFetchResult.Failure(
                                        reason = ArmoryFetchFailureReason.HTTP_ERROR,
                                        userMessage = "Armory returned HTTP 500.",
                                        technicalDetail = "HTTP 500",
                                        canonicalUrl = canonicalUrl
                                    )
                                }

                                else -> error("Fresh own profile should be reused without network fetch: $canonicalUrl")
                            }
                        }
                    ) as T
            }
        )[MaruViewModel::class.java]

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        try {
            advanceUntilIdle()

        // 1. Trigger in-flight refresh AND concurrent inspectGuildmate on Kora's canonical URL -> must dedup!
        vm.refreshRosterDetails(guild1.guildKey)
        vm.inspectGuildmate(
            member = fourMemberSnapshot().members.first { it.normalizedSlug == "kora-heilt" },
            guildName = guild1.name,
            region = WowRegion.EU
        )

        val midRefresh = vm.uiState.value.guildRefreshByKey[guild1.guildKey]
        assertNotNull(midRefresh)
        assertTrue(midRefresh!!.isRefreshing)
        assertEquals(2, midRefresh.totalCount)
        assertNull(vm.uiState.value.guildRefreshByKey[guild2.guildKey])

        // Switch manual guild to guild2 mid-flight -> guild2 stays completely isolated
        vm.selectManualGuild(guild2.guildKey)
        assertNull(vm.uiState.value.guildRefreshByKey[guild2.guildKey])
        assertNull(vm.uiState.value.guildProfileRefreshStatus)
        vm.selectManualGuild(null)

        // Complete Kora first (updated immediately in store even while Tali is still pending)
        koraGate.complete(Unit)
        advanceUntilIdle()
        assertEquals("Concurrent inspectGuildmate + refreshRosterDetails must share ONE request", 1, koraCalls.get())
        assertEquals(
            "Kora's Alchemy 265 should persist immediately before Tali finishes",
            265,
            store.state.value.cachedGuildMemberProfiles[GuildPlanning.memberKey(WowRegion.EU, "kora-heilt")]
                ?.professions?.first { it.name == "Alchemy" }?.skillPoints
        )

        // Complete Tali with HTTP 500 -> summary reports 1 updated · 1 unavailable, cached Tali preserved!
        taliGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, taliCalls.get())
        val doneRefresh = vm.uiState.value.guildRefreshByKey[guild1.guildKey]
        assertNotNull(doneRefresh)
        assertFalse(doneRefresh!!.isRefreshing)
        assertEquals("1 profile updated · 1 unavailable.", doneRefresh.statusSummary)
        assertTrue(GuildPlanning.memberKey(WowRegion.EU, "tali-novice") in doneRefresh.unavailableMemberKeys)
        assertEquals("Shadow", store.state.value.cachedGuildMemberProfiles[GuildPlanning.memberKey(WowRegion.EU, "tali-novice")]?.verifiedSpec)

        // Dismiss Kora sheet before composing GuildScreen cleanly
        vm.dismissGuildmateInspection()

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GuildScreen(
                        uiState = vm.uiState.value,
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
                        nowMs = fixedNowMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // No competing refresh buttons exist
        composeRule.onAllNodesWithTag("guild_refresh_button").assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_refresh_profiles_btn").assertCountEquals(0)

        // Our professions has highest Alchemy = 265/300 (from Kora!) and unverified Enchanting shows "Skill unknown"
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_prof_skill_alchemy", useUnmergedTree = true).assertTextContains("265/300")
        composeRule.onNodeWithTag("guild_prof_row_enchanting").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_prof_holder_enchanting_tali-novice")
            .assertTextContains("Skill unknown", substring = true)

        // Scroll to roster controls -> result summary + row honesty labels. This guild is small enough for
        // "Sync guild" to refresh the profiles too, so it has no second button.
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onAllNodesWithTag("guild_refresh_details_btn").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_profile_refresh_status").assertTextContains("1 profile updated · 1 unavailable.")

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("kora-heilt")
        composeRule.onNodeWithTag("guild_roster_member_kora-heilt")
            .assertTextContains("Likely healer", substring = true)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("elorah-dahna")
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna")
            .assertTextContains("Tank (Armory)", substring = true)
        composeRule.onNodeWithTag("guild_roster_member_elorah-dahna")
            .assertTextContains("Level unknown", substring = true)

        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("tali-novice")
        composeRule.onNodeWithTag("guild_roster_member_tali-novice")
            .assertTextContains("Role unknown", substring = true)
        composeRule.onNodeWithTag("guild_member_meta_tali-novice", useUnmergedTree = true)
            .assertTextContains("Cached 8h ago", substring = true)

        // Gear play intents remain completely untouched
            assertEquals(CharacterPlayIntent.SOLO_DAMAGE, store.state.value.playIntentFor(drug.id))
            assertEquals(CharacterPlayIntent.AUTO, store.state.value.playIntentFor(wita.id))
        } finally {
            job.cancel()
            viewModelStore.clear()
        }
    }

    @Test
    fun html_pagination_fallback_merges_partial_graphql_roster_and_keeps_show_roles_false() = runTest(testDispatcher) {
        val page1Html = """
            <div class="Character">
              <a href="/en-gb/forever/eu/armory/character/kora-heilt">Kora Heilt</a>
            </div>
        """.trimIndent()
        val page2Html = """
            <div class="Character">
              <a href="/en-gb/forever/eu/armory/character/tali-novice">
                <span>Tali Novice</span>
                <span>Level 29</span>
              </a>
            </div>
            <div class="Character">
              <a href="/en-gb/forever/eu/armory/character/elorah-dahna">
                <span>Elorah Dahna</span>
                <span>Level 44</span>
              </a>
            </div>
        """.trimIndent()

        var graphqlRosterBodySeen = ""
        val client = ForeverArmorySearchAndGuildClient(
            clockMillis = { fixedNowMs },
            ioDispatcher = testDispatcher,
            rawGetFetcher = { url ->
                val html = if (url.contains("page=2")) page2Html else page1Html
                Result.success(ArmoryHttpResponse(200, html))
            },
            graphqlPostFetcher = { _, body ->
                if (body.contains("GetEssentialGuildData")) {
                    Result.success(
                        ArmoryHttpResponse(
                            200,
                            """{"data":{"Guild":{"id":1,"name":"People Centered Violence","faction":{"type":"HORDE","enum":"HORDE","name":"Horde"},"ruleset":{"name":"Normal"},"memberCount":4}}}"""
                        )
                    )
                } else {
                    graphqlRosterBodySeen = body
                    Result.success(
                        ArmoryHttpResponse(
                            200,
                            """
                            {"data":{"Guild":{"id":1,"roster":[
                              {"character":{"id":10,"name":"Drug Freeyth","level":54,"class":{"name":"Shaman","id":7},"spec":{"name":"Enhancement","role":{"enum":"DAMAGE"}},"url":"/en-gb/forever/eu/armory/character/drug-freeyth"},"rank":{"rankId":0,"name":"Guild Master"}},
                              {"character":{"id":11,"name":"Kora Heilt","level":48,"class":{"name":"Shaman","id":7},"spec":null,"url":"/en-gb/forever/eu/armory/character/kora-heilt"},"rank":{"rankId":1,"name":"Officer"}}
                            ]}}}
                            """.trimIndent()
                        )
                    )
                }
            }
        )

        val result = client.fetchGuildSnapshot(
            region = WowRegion.EU,
            guildSlug = "people-centered-violence",
            fallbackName = "People Centered Violence"
        )

        assertTrue(result is GuildFetchResult.Success)
        val snap = (result as GuildFetchResult.Success).snapshot
        // Never send showRoles = true in GetGuildRoster
        assertTrue(graphqlRosterBodySeen.contains("\"showRoles\":false"))
        assertEquals(4, snap.members.size)
        assertTrue(snap.isComplete)
        assertEquals("DAMAGE", snap.members.first { it.normalizedSlug == "drug-freeyth" }.rosterRoleRaw)
        assertTrue(snap.members.any { it.normalizedSlug == "tali-novice" && it.level == 29 })
        assertTrue(snap.members.any { it.normalizedSlug == "elorah-dahna" && it.level == 44 })
    }

    @Test
    fun partner_selection_per_character_persists_offline_and_legacy_backup_shows_zero_note_ui() {
        setOnlineConnectivity(false)
        val drug = drugHero()
        val wita = witaHero()
        val guild = FollowedGuildRecord(
            guildKey = "eu:people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            followedAtEpochMs = fixedNowMs - 7_200_000L,
            latest = fourMemberSnapshot(),
            syncCount = 2
        )
        val prefsName = "partner_select_persist_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(composeRule.activity, prefsName)
        store1.setPlayIntent(drug.id, CharacterPlayIntent.SOLO_DAMAGE)
        store1.saveArmoryProfile(drugSavedProfile())
        store1.saveArmoryProfile(witaSavedProfile())
        store1.saveFollowedGuild(guild)
        store1.saveGuildCharacterPairing(
            GuildCharacterPairing(
                guildKey = guild.guildKey,
                activeCharacterId = wita.id,
                partnerMemberSlug = null,
                nextPlayNote = "Legacy note from backup",
                updatedAtEpochMs = fixedNowMs - 10_000L
            )
        )

        val legacyJson = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = fixedNowMs,
                preferences = TransferPreferences("EU", "Normal", "HORDE", wita.id, fixedNowMs),
                characters = listOf(drug, wita),
                simProfiles = emptyList(),
                personalState = PersonalLocalState(
                    guildPairings = mapOf(
                        GuildPlanning.pairingKey(guild.guildKey, wita.id) to GuildCharacterPairing(
                            guildKey = guild.guildKey,
                            activeCharacterId = wita.id,
                            partnerMemberSlug = "kora-heilt",
                            nextPlayNote = "Legacy dungeon note",
                            updatedAtEpochMs = fixedNowMs
                        )
                    )
                )
            )
        )
        assertTrue(legacyJson.contains("Legacy dungeon note"))
        val decodedLegacy = PhoneTransferCodec.decodeBundle(legacyJson)
        assertTrue(decodedLegacy.isSuccess)
        assertEquals(
            "Legacy dungeon note",
            decodedLegacy.getOrThrow().personalState.guildPairings.values.first().nextPlayNote
        )

        val viewModelStore = androidx.lifecycle.ViewModelStore()
        val vm1 = androidx.lifecycle.ViewModelProvider(
            viewModelStore,
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                    MaruViewModel(
                        repository = FakeRepo(listOf(drug, wita), wita.id),
                        marketClient = SaddlebagAndNewsClient(),
                        personalStore = store1,
                        clockMillis = { fixedNowMs },
                        tickIntervalMs = 0L,
                        autoFetchOnInit = false
                    ) as T
            }
        )[MaruViewModel::class.java]

        try {
            composeRule.setContent {
                MaruCompanionShell(viewModel = vm1)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("nav_tab_guild").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Choose partner").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Choose a guildmate to play with").assertIsDisplayed()
            composeRule.onNodeWithTag("guild_pair_option_kora-heilt").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Kora Heilt")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Change partner")
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
            composeRule.onNodeWithTag("guild_professions_section").assertIsDisplayed()
            composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_header")

            // Zero "Next time we play" UI anywhere
            composeRule.onAllNodesWithTag("guild_next_play_note_display").assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_next_play_note_edit_btn").assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_next_play_note_input").assertCountEquals(0)
            composeRule.onAllNodesWithText("Next time we play", substring = true).assertCountEquals(0)

            // Switch to Drug -> Drug has his own independent pairing
            vm1.selectCharacter(drug.id)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_header_more_btn").performClick()
            composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Choose partner").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("Choose a guildmate to play with").assertIsDisplayed()
            composeRule.onNodeWithTag("guild_pair_option_tali-novice").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Tali Novice")
        } finally {
            viewModelStore.clear()
        }

        // Simulate full app restart with SharedPreferencesPersonalStore -> both independent pairings survive offline
        val store2 = SharedPreferencesPersonalStore(composeRule.activity, prefsName)
        assertEquals(
            "kora-heilt",
            store2.state.value.guildPairings[GuildPlanning.pairingKey(guild.guildKey, wita.id)]?.partnerMemberSlug
        )
        assertEquals(
            "tali-novice",
            store2.state.value.guildPairings[GuildPlanning.pairingKey(guild.guildKey, drug.id)]?.partnerMemberSlug
        )
        assertEquals(CharacterPlayIntent.SOLO_DAMAGE, store2.state.value.playIntentFor(drug.id))
    }

    @Test
    fun offline_quiet_visit_opens_paged_sketchbook_for_wita_preserves_page_after_detail_and_switches_hero() {
        setOnlineConnectivity(false)
        val wita = witaHero(midWand())
        val drug = drugHero()
        val witaKey = CampfireMemory.key(wita)
        val drugKey = CampfireMemory.key(drug)

        val witaWandMemory = SketchbookMemoryRecord(
            id = "sketch_wita_wand",
            characterId = wita.id,
            characterKey = witaKey,
            characterName = wita.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = fixedNowMs - 2 * 86_400_000L,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Wita finally replaced her wand",
            caption = "Swapped Greater Magic Wand for Excavation Rod.",
            incomingItem = midWand(),
            outgoingItem = oldWand(),
            scoreRoleLabel = "Shadow leveling",
            scoreDeltaPoints = 14.35,
            statBreakdown = listOf("Weapon DPS" to 10.4, "Intellect" to 2.2, "Spirit" to 1.75)
        )
        val witaMissingScoreMemory = SketchbookMemoryRecord(
            id = "sketch_wita_missing_score",
            characterId = wita.id,
            characterKey = witaKey,
            characterName = wita.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = fixedNowMs - 4 * 86_400_000L,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Earlier cloak swap",
            caption = "Observed when Maru first saw Wita.",
            incomingItem = EquippedSlotItem(GearSlot.BACK, 1400, "Scribe's Cloak", 20, ItemRarity.UNCOMMON, stats = CharacterStats(spirit = 2.0)),
            outgoingItem = null,
            scoreDeltaPoints = null
        )
        val drugAlchemyMemory = SketchbookMemoryRecord(
            id = "sketch_drug_alchemy",
            characterId = drug.id,
            characterKey = drugKey,
            characterName = drug.name,
            wowClass = WowClass.SHAMAN,
            observedAtEpochMs = fixedNowMs - 86_400_000L,
            kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
            headline = "Drug crossed Artisan Alchemy",
            caption = "224 → 226 Alchemy by the forge.",
            professionName = "Alchemy",
            oldSkill = 224,
            newSkill = 226,
            isMilestoneCrossing = true
        )

        val baseState = MaruUiState(
            activeCharacter = wita,
            characters = listOf(wita, drug),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = mapOf(
                witaKey to CharacterHearthBaseline(witaKey, wita.id, fixedNowMs - 5 * 86_400_000L, 29, 31),
                drugKey to CharacterHearthBaseline(drugKey, drug.id, fixedNowMs - 5 * 86_400_000L, 54, 54)
            ),
            sketchbookMemories = listOf(drugAlchemyMemory, witaWandMemory, witaMissingScoreMemory)
        )

        val currentHero = mutableStateOf(wita)

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                val hero = currentHero.value
                MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(hero.wowClass, true)) {
                        CampfireScreen(
                            uiState = baseState.copy(activeCharacter = hero),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = true,
                            isOfflineOverride = true,
                            nowMs = fixedNowMs
                        )
                    }
                }
            }

            // 1. Offline Wita opens to quiet sleeping Maru + caption-free sleep -> peek -> sleep
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_offline_badge", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_arrival_greeting", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeBy(300L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()

            // 2. Re-enable autoAdvance cleanly for ModalBottomSheet transitions -> Wita's Sketchbook opens on Story
            //    newest-first with no Prev/Next pager and no Pages tab.
            composeRule.mainClock.autoAdvance = true
            composeRule.onNodeWithTag("campfire_sketchbook_btn").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
            composeRule.onAllNodesWithTag("sketchbook_tab_pages").assertCountEquals(0)
            composeRule.onNodeWithTag("sketchbook_story_sort_toggle").assertTextContains("Newest first", substring = true)
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${witaWandMemory.id}").assertIsDisplayed()

            captureUiPng("07_sketchbook_wand_page_360dp.png", includeDialogs = true)

            // 3. Second card in Story (missing scoreDeltaPoints) -> tapping the card opens the comparison sheet
            //    with the full "Score unavailable" notice.
            composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_${witaMissingScoreMemory.id}")
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${witaMissingScoreMemory.id}").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNode(
                hasText("Score unavailable", substring = true) and hasAnyAncestor(hasTestTag("item_sheet_compare_view")),
                useUnmergedTree = true
            ).performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()

            // Tap wand card directly -> inspect wand comparison (preserving +14.35 pts) -> dismiss -> returns straight to Story!
            composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_${witaWandMemory.id}")
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${witaWandMemory.id}").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("compare_score_headline", useUnmergedTree = true)
                .assertTextContains("+14.35 pts", substring = true)
            composeRule.onAllNodes(hasText("Excavation Rod", substring = true), useUnmergedTree = true).onFirst().assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
            composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${witaWandMemory.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("close_sketchbook_sheet").performClick()
            composeRule.waitForIdle()

            // 4. Switch active character to Drug -> Story shows Drug's memory, then "All characters" shows all 5 Story entries (3 memories + 2 baselines)
            composeRule.runOnUiThread { currentHero.value = drug }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("campfire_sketchbook_btn").performScrollTo().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("sketchbook_tab_story").assertIsSelected()
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${drugAlchemyMemory.id}").assertIsDisplayed()
            composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("sketchbook_tab_story", useUnmergedTree = true)
                .assert(hasAnyDescendant(hasText("5")))
            composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("story_mem_${witaWandMemory.id}")
            composeRule.onNodeWithTag("sketchbook_story_entry_story_mem_${witaWandMemory.id}").assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun render_360dp_guild_refresh_in_progress_and_partial_result_previews() {
        val drug = drugHero()
        val wita = witaHero()
        val guild = FollowedGuildRecord(
            guildKey = "eu:people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            followedAtEpochMs = fixedNowMs - 7_200_000L,
            latest = fourMemberSnapshot(),
            syncCount = 2
        )
        val koraCached = CachedGuildMemberProfile(
            memberKey = GuildPlanning.memberKey(WowRegion.EU, "kora-heilt"),
            characterSlug = "kora-heilt",
            region = WowRegion.EU,
            name = "Kora Heilt",
            level = 48,
            wowClass = WowClass.SHAMAN,
            verifiedSpec = "Restoration",
            professions = listOf(ArmoryProfessionSnapshot("Alchemy", 265, 300, isPrimary = true)),
            lastCheckedAtEpochMs = fixedNowMs - 60_000L
        )
        val pairings = mapOf(
            GuildPlanning.pairingKey(guild.guildKey, wita.id) to GuildCharacterPairing(
                guildKey = guild.guildKey,
                activeCharacterId = wita.id,
                partnerMemberSlug = "kora-heilt",
                nextPlayNote = "",
                updatedAtEpochMs = fixedNowMs
            )
        )
        val inProgressUiState = MaruUiState(
            selectedTab = MaruTab.GUILD,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characters = listOf(wita, drug),
            activeCharacter = wita,
            savedArmoryProfile = witaSavedProfile(),
            savedArmoryProfiles = mapOf(drug.id to drugSavedProfile(), wita.id to witaSavedProfile()),
            followedGuilds = listOf(guild),
            guildPairings = pairings,
            cachedGuildMemberProfiles = mapOf(
                GuildPlanning.memberKey(WowRegion.EU, "kora-heilt") to koraCached,
                GuildPlanning.memberKey(WowRegion.EU, "tali-novice") to staleTaliCachedProfile()
            ),
            guildRefreshByKey = mapOf(
                guild.guildKey to GuildRosterRefreshProgress(
                    isRefreshing = true,
                    checkedCount = 1,
                    totalCount = 4
                )
            )
        )

        val screenState = mutableStateOf(inProgressUiState)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    GuildScreen(
                        uiState = screenState.value,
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
                        nowMs = fixedNowMs
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Kora Heilt")
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_our_professions")
        composeRule.onNodeWithTag("guild_professions_section").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_profile_refresh_status").assertTextContains("Checking 2 of 4…")
        composeRule.waitForIdle()
        captureUiPng("05_guild_refresh_in_progress_360dp.png")

        val partialUiState = inProgressUiState.copy(
            guildRefreshByKey = mapOf(
                guild.guildKey to GuildRosterRefreshProgress(
                    isRefreshing = false,
                    checkedCount = 2,
                    totalCount = 2,
                    statusSummary = "1 profile updated · 1 unavailable.",
                    unavailableMemberKeys = setOf(GuildPlanning.memberKey(WowRegion.EU, "tali-novice"))
                )
            )
        )
        composeRule.mainClock.autoAdvance = true
        composeRule.runOnUiThread { screenState.value = partialUiState }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_profile_refresh_status").assertTextContains("1 profile updated · 1 unavailable.")
        captureUiPng("06_guild_partial_result_360dp.png")
    }
}
