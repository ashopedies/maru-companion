package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.domain.SimProfileDoc
import com.example.data.UmbralMarketClient
import com.example.data.UpgradeScanResult
import com.example.domain.UserPreferences
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseWeightPackage
import com.example.domain.SimEngine
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.KNOWN_AH_ITEMS_ONLY_TEXT
import com.example.ui.LOADING_SAVED_AUCTIONS_TEXT
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.screens.CampfirePreviewSamples
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

private typealias ScanRunner = suspend (Boolean) -> UpgradeScanResult?

/** The full AH upgrade list must come back from saved data after an app restart, without any network. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearSavedAuctionsRestoreTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = StandardTestDispatcher()
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbFile get() = File(context.filesDir, "forever-upgrade-items.db")
    private val vmStore = ViewModelStore()

    private val firstSessionMs = 1_796_600_000_000L
    private var nowMs = firstSessionMs
    private var isNetworkAllowed = false
    private var networkCalls = 0
    private var listingCalls = 0
    private var listedPrice = 40_000L
    private var extraListedIds = emptySet<Int>()

    private val shaman = hero("char_shaman", "Toren", WowClass.SHAMAN, "Enhancement")
    private val priest = hero("char_priest", "Wita", WowClass.PRIEST, "Holy")
    private val gearScope = DataFreshnessPolicy.gearScanScopeKey(
        shaman.id, shaman.region, shaman.ruleset, shaman.faction
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        deleteSavedData()
    }

    @After
    fun tearDown() {
        vmStore.clear()
        deleteSavedData()
        Dispatchers.resetMain()
    }

    private fun deleteSavedData() {
        File(context.filesDir, "umbral-scans").deleteRecursively()
        dbFile.delete()
        File(dbFile.path + "-journal").delete()
        context.getSharedPreferences("umbral_market_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun hero(id: String, name: String, wowClass: WowClass, spec: String) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = 58,
        averageItemLevel = 30,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.FEET,
                itemId = 61920,
                name = "Worn Boots",
                itemLevel = 30,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(stamina = 1.0, armor = 20.0)
            )
        )
    )

    private class FakeRepo(chars: List<ForeverCharacter>, activeId: String) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )
        val characters = MutableStateFlow(chars)

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = characters
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = MutableStateFlow(emptyList())
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefs.value = UserPreferences(
                "local", "local", region.code, ruleset.apiName, faction.name,
                activeCharacterId ?: prefs.value?.activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            characters.update { list -> list.filterNot { it.id == character.id } + character }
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

    private fun writeItemDatabase() {
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Rare',
                    item_level INTEGER, required_level INTEGER,
                    item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                    slot TEXT DEFAULT '', is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
                    strength REAL DEFAULT 0, agility REAL DEFAULT 0, stamina REAL DEFAULT 0,
                    intellect REAL DEFAULT 0, spirit REAL DEFAULT 0, attack_power REAL DEFAULT 0,
                    ranged_attack_power REAL DEFAULT 0, spell_damage REAL DEFAULT 0, spell_power REAL DEFAULT 0,
                    healing REAL DEFAULT 0, mp5 REAL DEFAULT 0, armor REAL DEFAULT 0, bonus_armor REAL DEFAULT 0,
                    hit REAL DEFAULT 0, crit REAL DEFAULT 0, haste REAL DEFAULT 0, dps REAL DEFAULT 0,
                    dps_approx REAL DEFAULT 0, speed REAL DEFAULT 0, estimated REAL DEFAULT 0,
                    hidden REAL DEFAULT 0, junk REAL DEFAULT 0, effects TEXT DEFAULT '',
                    other_stats TEXT DEFAULT '', item_set TEXT DEFAULT '',
                    defense REAL DEFAULT 0, dodge REAL DEFAULT 0, parry REAL DEFAULT 0,
                    block REAL DEFAULT 0, block_value REAL DEFAULT 0, expertise REAL DEFAULT 0,
                    fire_res REAL DEFAULT 0, frost_res REAL DEFAULT 0, nature_res REAL DEFAULT 0,
                    shadow_res REAL DEFAULT 0, arcane_res REAL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Mail', 40), ('Priest', 'Cloth', 1)")
            fun insert(id: Int, name: String, subclass: String, inventory: Int, slot: String, stat: String) = db.execSQL(
                "INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, " +
                    "inventory_type, slot, stamina, armor, $stat) " +
                    "VALUES ($id, '$name', 3, 55, 50, 'Armor', '$subclass', $inventory, '$slot', 10, 200, 25)"
            )
            insert(70001, "Stormforged Boots", "Mail", 8, "Feet", "strength")
            insert(70002, "Stormforged Gloves", "Mail", 10, "Hands", "strength")
            insert(70003, "Stormforged Belt", "Mail", 6, "Waist", "strength")
            insert(70011, "Hallowed Slippers", "Cloth", 8, "Feet", "intellect")
            insert(70012, "Hallowed Gloves", "Cloth", 10, "Hands", "intellect")
        }
    }

    private val shamanItems = setOf(70001, 70002, 70003)
    private val priestItems = setOf(70011, 70012)

    private fun market(): UmbralMarketClient {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            networkCalls += 1
            if (!isNetworkAllowed) throw IOException("Network is off in this test")
            val ts = (nowMs - 60_000L) / 1000L
            val body = if (chain.request().url.encodedPath.endsWith("/houses")) {
                """{"region":"eu","sets":[{"set":"eu-normal","ruleset":"normal","empty":false,"houses":{"horde":114}}]}"""
            } else {
                listingCalls += 1
                // 13103 is one of the few items the built-in catalog knows.
                val rows = (shamanItems + priestItems + 13103 + extraListedIds).joinToString(",") {
                    """[$it,"","","Listed item $it",3,$listedPrice,60000,55000,2]"""
                }
                """{"region":"eu","set":"eu-normal","faction":"horde","house":114,"ts":$ts,"scanned":$ts,
                    "fields":["id","bkey","sfx","name","q","minp","mkt","med","qty"],"rows":[$rows]}"""
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        return UmbralMarketClient(context, http, Dispatchers.Unconfined, clockMillis = { nowMs })
    }

    private suspend fun saveListings() {
        isNetworkAllowed = true
        market().load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        isNetworkAllowed = false
        networkCalls = 0
    }

    private var vmCount = 0

    private fun startApp(
        store: InMemoryPersonalStore = InMemoryPersonalStore(),
        repo: FakeRepo = FakeRepo(listOf(shaman, priest), shaman.id),
        runner: ScanRunner? = null
    ): MaruViewModel {
        val source = market()
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            priceSource = source,
            upgradeScanner = AuctionUpgradeScan(context, source),
            upgradeScanRunner = runner?.let { run -> { _, _, refresh, _, _ -> run(refresh) } }
        )
        vmStore.put("vm${vmCount++}", vm)
        return vm
    }

    private fun TestScope.show(vm: MaruViewModel) = backgroundScope.launch(testDispatcher) { vm.uiState.collect {} }

    /** The real scanner works on an IO thread, so let both it and the test clock move on. */
    private fun TestScope.settle(vm: MaruViewModel, what: String, condition: (MaruUiState) -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000L
        while (System.nanoTime() < deadline) {
            advanceUntilIdle()
            if (condition(vm.uiState.value)) return
            Thread.sleep(5)
        }
        val s = vm.uiState.value
        throw AssertionError(
            "Timed out waiting for $what: scan=${s.ahUpgradeScan?.allRankedOffers?.map { it.item.itemId }}, " +
                "market=${s.marketItems[13103]}, restoring=${s.isRestoringAhUpgrades}, failed=${s.hasSavedAhRestoreFailed}, key=${s.savedAhRestoreKey}"
        )
    }

    private fun MaruUiState.listedIds() = ahUpgradeScan?.allRankedOffers.orEmpty().map { it.item.itemId }.toSet()

    private fun sampleScan() = UpgradeScanResult(
        observed = firstSessionMs,
        scored = 3,
        positive = 0,
        skipReasons = emptyMap(),
        offers = emptyList(),
        refreshFailed = false
    )

    @Test
    fun restart_withMatchingPersistedFreshness_restoresFullListOffline_andIsNotNews() = runTest(testDispatcher) {
        writeItemDatabase()
        val store = InMemoryPersonalStore()

        // First session: a real manual scan that persists matching freshness.
        isNetworkAllowed = true
        val first = startApp(store)
        val firstJob = show(first)
        settle(first, "first session") { it.activeCharacter?.id == shaman.id && it.currentGearScoringProfileKey != null }
        first.scanAhUpgrades(refresh = true)
        settle(first, "manual scan") { it.listedIds() == shamanItems && !it.isScanningAhUpgrades }
        firstJob.cancel()
        advanceUntilIdle()

        isNetworkAllowed = false
        networkCalls = 0
        nowMs += 3 * 3_600_000L
        val before = store.state.value
        assertNotNull(before.sourceFreshness[gearScope]?.scoringProfileKey)

        // Restart: same phone data, empty memory.
        val vm = startApp(store)
        show(vm)
        settle(vm, "restored full list") { it.listedIds() == shamanItems }
        advanceUntilIdle()

        val ui = vm.uiState.value
        assertEquals(before.sourceFreshness[gearScope]?.scoringProfileKey, ui.currentGearScoringProfileKey)
        assertTrue(ui.isAhUpgradeScanFromFullIndex)
        assertEquals("Campfire shares the full list", shamanItems, ui.campfireGearFinds.map { it.item.itemId }.toSet())
        assertEquals("Prices keep their real age", firstSessionMs - 60_000L, ui.ahUpgradeScan?.observed)
        assertEquals("No network", 0, networkCalls)

        val after = store.state.value
        assertEquals("Last-checked times stay put", before.sourceFreshness, after.sourceFreshness)
        assertNull("Nothing is new, so nothing wakes Maru", ui.latestNewAhUpgradeMs)
        assertEquals(before.sketchbookMemories, after.sketchbookMemories)
        assertEquals(before.hearthKeepsakes, after.hearthKeepsakes)
        assertEquals(before.equipmentTenure, after.equipmentTenure)
        assertEquals(before.campfire, after.campfire)
        assertEquals(before.syncs, after.syncs)
    }

    /** Umbral allows one request per hour. A click before that asks nothing, so it must not look like a check. */
    @Test
    fun refreshClicks_duringTheHourlyCooldown_neitherRequestNorMoveTheCheckedTime() = runTest(testDispatcher) {
        writeItemDatabase()
        isNetworkAllowed = true
        val store = InMemoryPersonalStore()
        val vm = startApp(store)
        show(vm)
        val marketScope = DataFreshnessPolicy.ahMarketScopeKey(shaman.region, shaman.ruleset, shaman.faction)
        fun checkedTimes() = listOf(
            vm.uiState.value.marketLastCheckedAtMs,
            store.state.value.sourceFreshness[marketScope]?.lastSyncedAtMs,
            store.state.value.sourceFreshness[gearScope]?.lastSyncedAtMs
        )
        fun clickEveryRefresh() {
            vm.refreshMarketAndNews()
            settle(vm, "market refresh") { !it.isRefreshingMarket }
            vm.scanAhUpgrades(refresh = true)
            settle(vm, "gear refresh") { !it.isScanningAhUpgrades && it.ahUpgradeScan != null }
            vm.syncAndCompare()
            settle(vm, "Campfire sync") { it.syncKey == null && it.sessionSummary?.checked == nowMs }
        }
        settle(vm, "active character") { it.activeCharacter?.id == shaman.id }

        clickEveryRefresh()
        assertEquals("One request serves all three screens", 1, listingCalls)
        val firstChecked = checkedTimes()
        assertEquals(listOf(nowMs, nowMs, nowMs), firstChecked)

        listOf(35 to "Next update in 25m", 59 to "Next update in 1m").forEach { (minutes, nextUpdate) ->
            nowMs = firstSessionMs + minutes * 60_000L
            clickEveryRefresh()
            assertEquals("No request at $minutes minutes", 1, listingCalls)
            assertEquals("Checked times at $minutes minutes", firstChecked, checkedTimes())
            assertEquals(firstSessionMs + 60 * 60_000L, vm.uiState.value.marketNextUpdateAtMs)
            val market = DataFreshnessPolicy.evaluate(
                source = FreshnessSource.AH_MARKET,
                nowMs = nowMs,
                lastSyncedAtMs = vm.uiState.value.marketLastCheckedAtMs,
                dataObservedAtMs = vm.uiState.value.marketLastCheckedAtMs
            )
            assertEquals(DataFreshnessTier.FRESH, market.tier)
            assertEquals(
                nextUpdate,
                market.withNextUpdate(vm.uiState.value.marketNextUpdateAtMs, nowMs).secondaryLabel
            )
        }

        nowMs = firstSessionMs + 61 * 60_000L
        clickEveryRefresh()
        assertEquals("Exactly one new request at 61 minutes", 2, listingCalls)
        assertEquals(listOf(nowMs, nowMs, nowMs), checkedTimes())
    }

    @Test
    fun missingDatabaseOrListings_fallsBackWithoutEndlessLoading() = runTest(testDispatcher) {
        // Listings but no database: the few known items, marked as such.
        saveListings()
        val noDatabase = startApp()
        val job = show(noDatabase)
        settle(noDatabase, "known items fallback") { it.isAhUpgradeKnownItemsOnly }
        val ui = noDatabase.uiState.value
        assertEquals(setOf(13103), ui.listedIds())
        assertFalse(ui.isAhUpgradeScanFromFullIndex)
        assertFalse(ui.isRestoringAhUpgrades)
        assertFalse(ui.isScanningAhUpgrades)
        job.cancel()

        // Database but no listings: nothing to show and nothing loading.
        deleteSavedData()
        writeItemDatabase()
        val noListings = startApp()
        show(noListings)
        settle(noListings, "active character") { it.currentGearScoringProfileKey != null }
        assertFalse(noListings.uiState.value.isRestoringAhUpgrades)
        assertFalse(noListings.uiState.value.isAhUpgradeScanFromFullIndex)
        assertEquals(0, networkCalls)
    }

    @Test
    fun failedRestore_runsOnce_thenManualRefreshStillWorks() = runTest(testDispatcher) {
        writeItemDatabase()
        saveListings()
        var offlineRuns = 0
        var refreshRuns = 0
        val vm = startApp(runner = { refresh ->
            if (refresh) refreshRuns++ else { offlineRuns++; throw IOException("Broken saved data") }
            sampleScan()
        })
        show(vm)
        settle(vm, "failed rebuild") { it.hasSavedAhRestoreFailed }
        assertTrue("Falls back once the full list cannot be built", vm.uiState.value.isAhUpgradeKnownItemsOnly)

        // Unrelated changes and a trip to the other character must not retry the same rebuild.
        vm.setEnchantReminders(false)
        advanceUntilIdle()
        vm.selectCharacter(priest.id)
        settle(vm, "priest's own failure") { it.activeCharacter?.id == priest.id && it.hasSavedAhRestoreFailed }
        vm.selectCharacter(shaman.id)
        settle(vm, "shaman again") { it.activeCharacter?.id == shaman.id && it.hasSavedAhRestoreFailed }
        assertEquals("One attempt per character", 2, offlineRuns)

        vm.scanAhUpgrades(refresh = true)
        settle(vm, "manual refresh") { it.hasExactGearScanForCurrentScoring }
        assertEquals(1, refreshRuns)
        assertEquals(2, offlineRuns)
    }

    @Test
    fun switchingCharactersAndGear_alwaysLeadsToTheRightFullList() = runTest(testDispatcher) {
        writeItemDatabase()
        saveListings()
        val repo = FakeRepo(listOf(shaman, priest), shaman.id)
        val vm = startApp(repo = repo)
        val wrongLists = mutableListOf<String>()
        backgroundScope.launch(testDispatcher) {
            vm.uiState.collect { ui ->
                val allowed = if (ui.activeCharacter?.id == priest.id) priestItems else shamanItems
                if (!allowed.containsAll(ui.listedIds())) wrongLists += "${ui.activeCharacter?.name}: ${ui.listedIds()}"
            }
        }
        settle(vm, "shaman list") { it.activeCharacter?.id == shaman.id && it.listedIds() == shamanItems }
        vm.selectCharacter(priest.id)
        settle(vm, "priest list") { it.activeCharacter?.id == priest.id && it.listedIds() == priestItems }
        vm.selectCharacter(shaman.id)
        settle(vm, "shaman list again") { it.activeCharacter?.id == shaman.id && it.listedIds() == shamanItems }

        val keyBefore = vm.uiState.value.currentGearScoringProfileKey
        repo.saveCharacter(shaman.copy(equippedItems = shaman.equippedItems.map { it.copy(itemId = 61921) }))
        settle(vm, "list for the new gear") {
            it.currentGearScoringProfileKey != keyBefore && it.hasExactGearScanForCurrentScoring
        }
        vm.setPlayIntent(shaman.id, CharacterPlayIntent.HEALING)
        settle(vm, "list for the new role") {
            it.activePlayIntent == CharacterPlayIntent.HEALING && it.hasExactGearScanForCurrentScoring
        }
        assertEquals(emptyList<String>(), wrongLists)
        assertEquals(0, networkCalls)
    }

    @Test
    fun itemsWearableSoon_areListedInGearOnly_andRescoredAfterALevelUp() = runTest(testDispatcher) {
        writeItemDatabase()
        SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            fun insert(id: Int, requiredLevel: Int, inventory: Int, slot: String) = db.execSQL(
                "INSERT INTO items (id, name, quality, item_level, required_level, item_class, subclass, " +
                    "inventory_type, slot, stamina, armor, strength) " +
                    "VALUES ($id, 'Listed $id', 4, 70, $requiredLevel, 'Armor', 'Mail', $inventory, '$slot', 30, 400, 60)"
            )
            insert(70060, 60, 8, "Feet")
            insert(70061, 61, 10, "Hands") // above the highest level a character can reach
        }
        extraListedIds = setOf(70060, 70061)
        saveListings()
        val atLevel59 = shaman.copy(level = 59)
        val repo = FakeRepo(listOf(atLevel59), atLevel59.id)
        val vm = startApp(repo = repo)
        show(vm)

        settle(vm, "list at level 59") { it.activeCharacter?.level == 59 && 70060 in it.listedIds() }
        val before = vm.uiState.value
        assertEquals(60, before.ahUpgradeScan!!.allRankedOffers.single { it.item.itemId == 70060 }.item.requiredLevel)
        assertFalse(70061 in before.listedIds())
        assertTrue(before.campfireGearFinds.isNotEmpty())
        assertFalse(before.campfireGearFinds.any { it.item.itemId == 70060 })
        assertFalse(before.ahUpgradeScan!!.offers.any { it.item.itemId == 70060 })

        repo.saveCharacter(atLevel59.copy(level = 60))
        settle(vm, "list at level 60") { ui ->
            ui.activeCharacter?.level == 60 && ui.hasExactGearScanForCurrentScoring &&
                ui.ahUpgradeScan!!.offers.any { it.item.itemId == 70060 }
        }
        assertTrue(vm.uiState.value.campfireGearFinds.any { it.item.itemId == 70060 })
        assertFalse(70061 in vm.uiState.value.listedIds())
        assertEquals("Rescored from saved auctions", 0, networkCalls)
    }

    @Test
    fun switchingPoiseWeights_rebuildsTheFullListAndKeepsCheckTimes() = runTest(testDispatcher) {
        writeItemDatabase()
        saveListings()
        val store = InMemoryPersonalStore()
        store.savePoisePackage(
            PoiseWeightPackage(
                addonVersion = "1.0",
                defaultsRevision = 1,
                scalesByClass = mapOf(
                    WowClass.SHAMAN to listOf(
                        PoiseScaleDefinition(WowClass.SHAMAN, "ENH", "Enhancement", 2, weights = mapOf("STRENGTH" to 2.0))
                    )
                )
            )
        )
        store.setCharacterPoiseSelection(shaman.id, CharacterPoiseSelection(usePoiseWeights = false))
        val checkedMs = firstSessionMs - 30_000L
        store.recordSourceFreshness(
            PersistedSourceFreshness(
                scopeKey = gearScope,
                sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
                lastSyncedAtMs = checkedMs,
                dataObservedAtMs = firstSessionMs - 60_000L,
                scoringProfileKey = "older"
            )
        )
        nowMs += 3_600_000L
        val vm = startApp(store)
        show(vm)
        settle(vm, "restored list") { it.hasExactGearScanForCurrentScoring }

        for (enabled in listOf(true, false, true)) {
            vm.setUsePoiseWeights(shaman.id, enabled)
            settle(vm, "list with Poise=$enabled") {
                it.activePoiseSelection.usePoiseWeights == enabled &&
                    it.hasExactGearScanForCurrentScoring && it.listedIds() == shamanItems
            }
        }
        advanceUntilIdle()
        assertEquals(checkedMs, store.state.value.sourceFreshness[gearScope]?.lastSyncedAtMs)
        assertNull(vm.uiState.value.latestNewAhUpgradeMs)
        assertEquals(0, networkCalls)
    }

    @Test
    fun openingCampfireAndGearQuickly_runsOneScan_andManualRefreshWins() = runTest(testDispatcher) {
        writeItemDatabase()
        saveListings()
        var offlineRuns = 0
        var refreshRuns = 0
        val offlineGate = CompletableDeferred<Unit>()
        val refreshGate = CompletableDeferred<Unit>()
        val vm = startApp(runner = { refresh ->
            if (refresh) {
                refreshRuns++
                refreshGate.await()
            } else {
                offlineRuns++
                offlineGate.await()
            }
            sampleScan()
        })
        show(vm)
        settle(vm, "running rebuild") { offlineRuns == 1 }
        assertTrue(vm.uiState.value.isRestoringAhUpgrades)
        assertNull("No tiny list while loading", vm.uiState.value.ahUpgradeScan)

        vm.scanAhUpgrades(refresh = false)
        vm.scanAhUpgrades(refresh = false)
        advanceUntilIdle()
        assertEquals(1, offlineRuns)

        // A manual refresh replaces the rebuild, and an offline request cannot push it aside.
        vm.scanAhUpgrades(refresh = true)
        settle(vm, "manual refresh running") { it.isScanningAhUpgrades }
        assertFalse(vm.uiState.value.isRestoringAhUpgrades)
        vm.scanAhUpgrades(refresh = false)
        vm.selectCharacter(priest.id)
        settle(vm, "priest waiting") { it.activeCharacter?.id == priest.id }
        advanceUntilIdle()
        assertEquals("Waits for the manual refresh", 1, offlineRuns)

        refreshGate.complete(Unit)
        offlineGate.complete(Unit)
        settle(vm, "priest list after the refresh") { it.hasExactGearScanForCurrentScoring }
        assertEquals(1, refreshRuns)
        assertEquals(2, offlineRuns)
    }

    @Test
    fun newerSavedListings_updateTheRestoredList() = runTest(testDispatcher) {
        writeItemDatabase()
        saveListings()
        val vm = startApp()
        show(vm)
        settle(vm, "restored list") { it.listedIds() == shamanItems }

        nowMs += 2 * 3_600_000L
        listedPrice = 30_000L
        isNetworkAllowed = true
        vm.refreshMarketAndNews()
        settle(vm, "list with the new prices") { ui ->
            ui.ahUpgradeScan?.allRankedOffers.orEmpty().let { it.isNotEmpty() && it.all { o -> o.ahPriceCopper == 30_000L } }
        }
        assertNull(vm.uiState.value.latestNewAhUpgradeMs)
    }

    @Test
    fun gearTab_showsLoadingLineThenFallbackNote_andKeepsRefreshAvailable() {
        val refreshes = mutableListOf<Boolean>()
        val base = CampfirePreviewSamples.shamanAhFindState()
        val hero = base.activeCharacter!!
        val withSim = base.copy(simResult = SimEngine.simulate(hero, base.simConfig, emptyMap()))
        var state by mutableStateOf(
            withSim.copy(ahUpgradeScan = null, campfireGearFinds = emptyList(), isRestoringAhUpgrades = true)
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                SimScreen(
                    uiState = state,
                    listState = LazyListState(),
                    onOpenArmory = {},
                    onScanAhUpgrades = { refreshes += it },
                    currentEpochDay = 20_500L
                )
            }
        }
        val list = composeRule.onNodeWithTag("sim_lazy_column")
        list.performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        list.performScrollToNode(hasTestTag("gear_saved_auctions_note"))
        composeRule.onNodeWithTag("gear_saved_auctions_note").assertTextEquals(LOADING_SAVED_AUCTIONS_TEXT)
        composeRule.onNodeWithTag("ah_upgrade_scan_button").assertIsEnabled()

        composeRule.runOnIdle {
            state = withSim.copy(isAhUpgradeScanFromFullIndex = false, isAhUpgradeKnownItemsOnly = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_saved_auctions_note").assertTextEquals(KNOWN_AH_ITEMS_ONLY_TEXT)
        composeRule.onNodeWithTag("ah_upgrade_scan_button").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertTrue(refreshes.isNotEmpty()) }
    }

    @Test
    fun campfire_neverPresentsKnownItemsAsTheTopVerifiedDeal() {
        val full = CampfirePreviewSamples.shamanAhFindState()
        var state by mutableStateOf(full.copy(isAhUpgradeScanFromFullIndex = false, isAhUpgradeKnownItemsOnly = true))
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = state,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_snapshot_top_find"))
        composeRule.onAllNodesWithText("Top verified AH deal", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_snapshot_known_items_note", useUnmergedTree = true)
            .assertTextEquals(KNOWN_AH_ITEMS_ONLY_TEXT)

        composeRule.runOnIdle {
            state = full.copy(ahUpgradeScan = null, campfireGearFinds = emptyList(), isRestoringAhUpgrades = true)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_snapshot_top_find_title", useUnmergedTree = true)
            .assertTextEquals(LOADING_SAVED_AUCTIONS_TEXT)
    }
}
