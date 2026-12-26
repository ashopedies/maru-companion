package com.example

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldSegment
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruViewModel
import com.example.ui.components.HearthItemCatalogIndex
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.ArmoryScreen
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class UnifiedItemJourneyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun offlineMarketClient(): SaddlebagAndNewsClient {
        val failingHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Airplane mode — offline") }
            .build()
        return SaddlebagAndNewsClient(httpClient = failingHttp)
    }

    private fun createViewModel(
        viewModelStore: ViewModelStore,
        hero: ForeverCharacter
    ): MaruViewModel = ViewModelProvider(
        viewModelStore,
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                repository = LocalRepo(hero),
                marketClient = offlineMarketClient(),
                tickIntervalMs = 0L,
                autoFetchOnInit = true,
                marketLoader = cachedOfflineMarketLoader()
            ) as T
        }
    )[MaruViewModel::class.java]

    private class LocalRepo(hero: ForeverCharacter) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", hero.id)
        )
        private val chars = MutableStateFlow(listOf(hero))
        private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> = Result.success(Unit)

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

    private fun offlineHero(): ForeverCharacter = ForeverCharacter(
        id = "hero-offline-1",
        name = "Torka",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 60,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.HANDS,
                itemId = 15063,
                name = "Devilsaur Gauntlets",
                itemLevel = 58,
                rarity = ItemRarity.RARE,
                enchantName = "+7 Agility",
                stats = CharacterStats(stamina = 9.0, attackPower = 28.0, critPct = 1.0, armor = 103.0)
            )
        )
    )

    private fun cachedOfflineMarketLoader(): suspend (WowRegion, WowRuleset, WowFaction, Boolean) -> com.example.data.MarketFetchBundle =
        { region, ruleset, faction, _ ->
            val now = System.currentTimeMillis()
            val observedAt = now - 35 * 60_000L
            val items = com.example.domain.ForeverCatalog.trackedMarketItems.associate { entry ->
                val price = entry.baselineCopper.coerceAtLeast(15_000L)
                entry.itemId to com.example.domain.MarketItemSnapshot(
                    itemId = entry.itemId,
                    name = entry.name,
                    category = entry.category,
                    rarity = entry.rarity,
                    minBuyoutCopper = price,
                    marketAvg7dCopper = (price * 105L) / 100L,
                    quantity = entry.baselineQty.coerceAtLeast(12),
                    volatilityPct = 8.0,
                    pctVsAvg = -4.8,
                    dealScore = com.example.domain.DealScore.GOOD_BUY,
                    provenance = com.example.domain.QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedRegion = region,
                    observedRuleset = ruleset,
                    observedAtEpochMs = observedAt,
                    isStale = false,
                    sourceLabel = "Cached offline AH snapshot"
                )
            }
            com.example.data.MarketFetchBundle(
                region = region,
                ruleset = ruleset,
                items = items,
                sourceSummary = "Offline cached snapshot (${region.code} ${ruleset.apiName} ${faction.label})",
                lastSyncedEpochMs = observedAt,
                isLiveApi = false,
                refreshFailed = true,
                diagnostics = com.example.data.MarketRefreshDiagnostics(
                    outcome = com.example.data.MarketRefreshOutcome.NETWORK_FAILURE,
                    region = region,
                    ruleset = ruleset,
                    playerSummary = "Offline mode — using cached prices",
                    technicalDetails = "Airplane mode test fixture",
                    endpointLabel = "offline://cache",
                    usableQuoteCount = items.size,
                    attemptedAtEpochMs = now,
                    retainedVerifiedAtEpochMs = observedAt
                )
            )
        }

    @Test
    fun same_item_resolves_identical_base_identity_across_market_farm_craft_and_armory_offline() = runTest(testDispatcher) {
        val hero = offlineHero()
        val vmStore = ViewModelStore()
        try {
            val vm = createViewModel(vmStore, hero)
            val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            advanceUntilIdle()

            vm.saveCharacterProfessions(
                characterId = hero.id,
                professions = listOf(
                    CharacterProfessionEntry("Alchemy", 300),
                    CharacterProfessionEntry("Leatherworking", 300)
                ),
                knownRecipeIds = setOf(13457, 15063),
                ownedMaterials = mapOf(7067 to 4)
            )
            advanceUntilIdle()

            val state = vm.uiState.value

            // Elemental Earth (7067): appears in Market, Farms (Badlands), Crafting (GFPP reagent), and Materials
            val marketEarth = buildUnifiedItemSheetData(itemId = 7067, uiState = state, isOffline = true)
            val baseEarth = HearthItemCatalogIndex.resolveBaseItemFacts(itemId = 7067)
            assertEquals("Elemental Earth", marketEarth.baseItem.name)
            assertEquals(baseEarth, marketEarth.baseItem)
            assertNotNull("Expected farm context for Elemental Earth", marketEarth.farmContext)
            assertNotNull("Expected recipe context for Elemental Earth", marketEarth.recipeContext)
            assertTrue(marketEarth.recipeContext!!.recipes.any { it.reagents.any { r -> r.itemId == 7067 } })

            // Devilsaur Gauntlets (15063): worn in Armory AND exists in Market/Catalog
            val armoryGloves = buildUnifiedItemSheetData(itemId = 15063, uiState = state, isOffline = true)
            assertEquals("Devilsaur Gauntlets", armoryGloves.baseItem.name)
            assertEquals(GearSlot.HANDS, armoryGloves.baseItem.slot)
            assertEquals(ItemRarity.RARE, armoryGloves.baseItem.rarity)
            assertNotNull("Expected equipped instance for worn Devilsaur Gauntlets", armoryGloves.equippedInstance)
            assertEquals("+7 Agility", armoryGloves.equippedInstance?.equippedItem?.enchantName)
            job.cancel()
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun opening_and_dismissing_item_sheet_preserves_list_scroll_position_offline() {
        val hero = offlineHero()
        val vmStore = ViewModelStore()
        try {
            val vm = createViewModel(vmStore, hero)
            val farmListState = LazyListState()

            composeRule.setContent {
                val state by vm.uiState.collectAsState()
                MaruTheme(darkTheme = true) {
                    MakeGoldScreen(
                        uiState = state,
                        marketListState = farmListState,
                        onUpdateFilter = vm::updateMakeGoldFilter,
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {},
                        onInspectMarketItem = vm::inspectMarketItem
                    )
                    state.inspectingMarketItemId?.let { id ->
                        MaruItemDetailSheet(
                            data = buildUnifiedItemSheetData(
                                itemId = id,
                                uiState = state,
                                isOffline = true
                            ),
                            onDismiss = { vm.inspectMarketItem(null) }
                        )
                    }
                }
            }
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.activeCharacter != null && vm.uiState.value.marketItems.containsKey(7067)
            }
            vm.saveCharacterProfessions(
                characterId = hero.id,
                professions = listOf(
                    CharacterProfessionEntry("Mining", 300),
                    CharacterProfessionEntry("Alchemy", 300)
                ),
                knownRecipeIds = setOf(13458),
                ownedMaterials = mapOf(7067 to 2)
            )
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.farmGoldOpportunities.any { it.spec.farmId == "farm_badlands_earth" }
            }
            vm.updateMakeGoldFilter {
                it.copy(
                    segment = MakeGoldSegment.MARKET,
                    marketCategory = "Farmable",
                    searchQuery = ""
                )
            }
            composeRule.waitForIdle()

            // Scroll to Elemental Earth in Market -> Farmable, open unified item sheet, dismiss, verify position preserved
            composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(7067)
            composeRule.waitForIdle()
            val scrollIndexBefore = farmListState.firstVisibleItemIndex

            composeRule.onNodeWithTag("market_item_card_7067").performClick()
            composeRule.waitForIdle()

            composeRule.onNode(
                hasText("Elemental Earth") and hasAnyAncestor(hasTestTag("maru_offline_item_sheet")),
                useUnmergedTree = true
            ).assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_farm_context").performScrollTo().assertIsDisplayed()
            composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

            // Close sheet and confirm list stays at exact same scroll index
            composeRule.onNodeWithTag("item_sheet_close_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(scrollIndexBefore, farmListState.firstVisibleItemIndex)
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun market_list_preserves_scroll_position_when_opening_unified_sheet_offline() {
        val hero = offlineHero()
        val vmStore = ViewModelStore()
        try {
            val vm = createViewModel(vmStore, hero)
            val marketListState = LazyListState()

            composeRule.setContent {
                val state by vm.uiState.collectAsState()
                MaruTheme(darkTheme = true) {
                    AuctionsScreen(
                        uiState = state,
                        onRefreshMarket = {},
                        onInspectMarketItem = vm::inspectMarketItem,
                        listState = marketListState
                    )
                    state.inspectingMarketItemId?.let { id ->
                        MaruItemDetailSheet(
                            data = buildUnifiedItemSheetData(
                                itemId = id,
                                uiState = state,
                                isOffline = true
                            ),
                            onDismiss = { vm.inspectMarketItem(null) }
                        )
                    }
                }
            }
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.marketItems.containsKey(7067)
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("market_lazy_column").performScrollToKey(7067)
            composeRule.waitForIdle()
            val scrollBefore = marketListState.firstVisibleItemIndex

            composeRule.onNodeWithTag("market_item_card_7067").performClick()
            composeRule.waitForIdle()

            composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("item_sheet_market_quote").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("item_price_history_section").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true).performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithTag("item_sheet_close_button").performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(scrollBefore, marketListState.firstVisibleItemIndex)
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun armory_equipped_item_opens_unified_sheet_with_base_equipped_and_market_facts_offline() {
        val hero = offlineHero()
        val vmStore = ViewModelStore()
        try {
            val vm = createViewModel(vmStore, hero)
            val armoryListState = LazyListState()

            composeRule.setContent {
                val state by vm.uiState.collectAsState()
                MaruTheme(darkTheme = true) {
                    ArmoryScreen(
                        uiState = state,
                        onSelectCharacter = {},
                        onDeleteCharacter = {},
                        onPreviewArmoryUrl = {},
                        onConfirmSaveArmoryPreview = {},
                        onSaveArmoryLinkOnly = { Result.success(Unit) },
                        onDismissArmoryPreview = {},
                        onRefreshSavedArmory = {},
                        onImportText = {},
                        onUpdateRegionRulesetFaction = { _, _, _ -> },
                        onOpenSimTab = {},
                        listState = armoryListState
                    )
                }
            }
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.activeCharacter != null && vm.uiState.value.marketItems.isNotEmpty()
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("armory_lazy_column").performScrollToKey("active_character_sheet")
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("armory_gear_slot_hands").performScrollTo().performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("item_sheet_base_facts").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_equipped_instance").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_market_quote").performScrollTo().assertIsDisplayed()
            composeRule.onNode(
                hasText("Enchant: +7 Agility", substring = true) and
                    hasAnyAncestor(hasTestTag("item_sheet_equipped_instance")),
                useUnmergedTree = true
            ).assertIsDisplayed()
        } finally {
            vmStore.clear()
        }
    }

    @Test
    fun crafting_reagent_tap_opens_unified_item_sheet_offline() {
        val hero = offlineHero()
        val vmStore = ViewModelStore()
        try {
            val vm = createViewModel(vmStore, hero)
            val craftListState = LazyListState()

            composeRule.setContent {
                val state by vm.uiState.collectAsState()
                MaruTheme(darkTheme = true) {
                    MakeGoldScreen(
                        uiState = state,
                        listState = craftListState,
                        onUpdateFilter = vm::updateMakeGoldFilter,
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {},
                        onInspectMarketItem = vm::inspectMarketItem
                    )
                    state.inspectingMarketItemId?.let { id ->
                        MaruItemDetailSheet(
                            data = buildUnifiedItemSheetData(
                                itemId = id,
                                uiState = state,
                                isOffline = true
                            ),
                            onDismiss = { vm.inspectMarketItem(null) }
                        )
                    }
                }
            }
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.activeCharacter != null && vm.uiState.value.marketItems.containsKey(7067)
            }
            vm.saveCharacterProfessions(
                characterId = hero.id,
                professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
                knownRecipeIds = setOf(13458),
                ownedMaterials = mapOf(7067 to 2)
            )
            vm.updateMakeGoldFilter { it.copy(segment = MakeGoldSegment.CRAFT, searchQuery = "Greater Nature Protection") }
            composeRule.waitUntil(3_000L) {
                vm.uiState.value.craftGoldOpportunities.any { it.spec.finishedItemId == 13458 }
            }
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("make_gold_list").performScrollToKey(13458)
            composeRule.waitForIdle()
            // Expand the craft card so its reagent rows become visible, then tap Elemental Earth
            composeRule.onNodeWithTag("craft_card_13458").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("craft_reagent_tap_7067").performScrollTo().performClick()
            composeRule.waitUntil(3_000L) { vm.uiState.value.inspectingMarketItemId == 7067 }
            composeRule.waitForIdle()

            composeRule.onNode(
                hasText("Elemental Earth") and hasAnyAncestor(hasTestTag("maru_offline_item_sheet")),
                useUnmergedTree = true
            ).assertIsDisplayed()
            composeRule.onNodeWithTag("item_sheet_recipe_context").performScrollTo().assertIsDisplayed()
            composeRule.onAllNodesWithTag("item_sheet_base_facts", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("item_sheet_item_id_footer", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        } finally {
            vmStore.clear()
        }
    }
}
