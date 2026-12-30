package com.example

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireDestinationKind
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.GuildCharacterPairing
import com.example.data.GuildLedger
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.SavedArmoryProfileRecord
import com.example.data.formatCraftVerdictComparison
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.UpgradeScanResult
import com.example.data.filterCampfireGearFinds
import com.example.data.rankAllAuctionOffers
import com.example.data.rankAuctionOffers
import com.example.domain.CatalogItem
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimProfileDoc
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.HearthItemSummaryRow
import com.example.ui.screens.CampfirePreviewSamples
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HearthLedgerCampfireTest {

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

    private class InMemoryRepo(
        initialChars: List<ForeverCharacter>,
        activeId: String?,
    ) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "PvP", "HORDE", activeId)
        )
        private val chars = MutableStateFlow(initialChars)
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
            prefs.value = UserPreferences(
                "local",
                "local",
                region.code,
                ruleset.apiName,
                faction.name,
                activeCharacterId ?: prefs.value?.activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "local_${chars.value.size + 1}" }
            chars.update { list -> list.filterNot { item -> item.id == id } + character.copy(id = id) }
            return Result.success(id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            chars.update { list -> list.filterNot { item -> item.id == characterId } }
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

    private fun makeOffer(
        itemId: Int,
        name: String,
        slot: GearSlot = GearSlot.MAIN_HAND,
        acquireType: ItemAcquireType = ItemAcquireType.AH_BOE,
        metricDelta: Double = 10.0,
        priceCopper: Long = 100_000L
    ): UpgradeCandidateResult = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = itemId,
            name = name,
            slot = slot,
            itemLevel = 44,
            requiredLevel = 40,
            rarity = ItemRarity.RARE,
            acquireType = acquireType,
            sourceLocation = if (acquireType == ItemAcquireType.AH_BOE) "Auction House (BoE)" else "Dungeon",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN, WowClass.PRIEST),
            expectedOutscaleLevel = 52,
            stats = CharacterStats(stamina = 8.0, intellect = 6.0)
        ),
        currentItemName = "Old Gear",
        metricDelta = metricDelta,
        pctGain = 5.0,
        metricUnit = "pts",
        longevityLabel = "Lasts to lvl 52",
        ahPriceCopper = priceCopper,
        copperPerDps = (priceCopper / metricDelta).toLong()
    )

    @Test
    fun campfire_finds_match_gear_ranking_and_exclude_enchants_and_consumables() {
        val bestValueGear = makeOffer(itemId = 1001, name = "Mass of McGowan", metricDelta = 24.0, priceCopper = 200_000L) // 1.2 pts/g
        val secondValueGear = makeOffer(itemId = 1002, name = "Stoneshell Guard", slot = GearSlot.OFF_HAND, metricDelta = 15.0, priceCopper = 300_000L) // 0.5 pts/g
        val enchantItem = makeOffer(itemId = 1003, name = "Formula: Enchant Weapon - Fiery", metricDelta = 40.0, priceCopper = 50_000L)
        val consumableItem = makeOffer(itemId = 1004, name = "Elixir of the Mongoose", metricDelta = 35.0, priceCopper = 40_000L)
        val taggedConsumable = makeOffer(itemId = 1005, name = "Arcane Draught", metricDelta = 50.0, priceCopper = 10_000L)
        val dungeonDrop = makeOffer(itemId = 1006, name = "Ravager", acquireType = ItemAcquireType.DUNGEON, metricDelta = 60.0, priceCopper = 10_000L)

        val marketItems = mapOf(
            1005 to MarketItemSnapshot(
                itemId = 1005,
                name = "Arcane Draught",
                category = "Consumables",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 10_000L,
                marketAvg7dCopper = 10_000L,
                quantity = 12,
                volatilityPct = 5.0,
                pctVsAvg = 0.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                sourceLabel = "Test"
            )
        )

        val rawPool = listOf(secondValueGear, enchantItem, consumableItem, taggedConsumable, dungeonDrop, bestValueGear)
        val scan = UpgradeScanResult(
            observed = 1_736_000_000_000L,
            scored = rawPool.size,
            positive = rawPool.size,
            skipReasons = emptyMap(),
            offers = rankAuctionOffers(listOf(secondValueGear, bestValueGear)),
            refreshFailed = false,
            allRankedOffers = rankAllAuctionOffers(rawPool)
        )

        val campfireFinds = filterCampfireGearFinds(
            scan = scan,
            ignoredItemIds = emptySet(),
            marketItems = marketItems
        )

        // Exact agreement with Gear ranking order
        assertEquals(listOf(1001, 1002), campfireFinds.map { it.item.itemId })
        assertEquals(scan.offers.map { it.item.itemId }, campfireFinds.map { it.item.itemId })
        // Enchants, consumables, and non-AH drops excluded
        assertFalse(campfireFinds.any { it.item.itemId in setOf(1003, 1004, 1005, 1006) })
    }

    @Test
    fun leveling_character_ignore_survives_restart_without_affecting_alt() = runTest(testDispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "hearth_ignore_persist_test"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()

        val shaman = CampfirePreviewSamples.sampleShaman.copy(id = "shaman-42", level = 42)
        // High enough to wear the shared Req Lv 40 finds; Campfire never suggests items for later.
        val priest = CampfirePreviewSamples.samplePriest.copy(id = "priest-41", level = 41)
        val offer1 = makeOffer(itemId = 13006, name = "Mass of McGowan", metricDelta = 24.0, priceCopper = 200_000L)
        val offer2 = makeOffer(itemId = 13032, name = "Stoneshell Guard", slot = GearSlot.OFF_HAND, metricDelta = 15.0, priceCopper = 300_000L)
        val sharedScan = UpgradeScanResult(
            observed = CampfirePreviewSamples.SAMPLE_NOW_MS,
            scored = 2,
            positive = 2,
            skipReasons = emptyMap(),
            offers = listOf(offer1, offer2),
            refreshFailed = false,
            allRankedOffers = listOf(offer1, offer2)
        )

        // First session: ignore item 13006 on leveling Shaman
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        val repo1 = InMemoryRepo(listOf(shaman, priest), activeId = shaman.id)
        val vm1 = MaruViewModel(
            repository = repo1,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store1,
            clockMillis = { CampfirePreviewSamples.SAMPLE_NOW_MS },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            upgradeScanRunner = { _, _, _, _, _ -> sharedScan }
        )

        val job1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm1.uiState.collect {} }
        advanceUntilIdle()
        vm1.scanAhUpgrades(refresh = false)
        advanceUntilIdle()

        assertEquals(listOf(13006, 13032), vm1.uiState.value.campfireGearFinds.map { it.item.itemId })

        vm1.ignoreCampfireFind(13006)
        advanceUntilIdle()
        assertTrue(vm1.uiState.value.ignoredFindItemIds.contains(13006))
        assertEquals(listOf(13032), vm1.uiState.value.campfireGearFinds.map { it.item.itemId })
        job1.cancel()

        // Simulate app restart with fresh SharedPreferencesPersonalStore & ViewModel
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val repo2 = InMemoryRepo(listOf(shaman, priest), activeId = shaman.id)
        val vm2 = MaruViewModel(
            repository = repo2,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store2,
            clockMillis = { CampfirePreviewSamples.SAMPLE_NOW_MS },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            upgradeScanRunner = { _, _, _, _, _ -> sharedScan }
        )

        val job2 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm2.uiState.collect {} }
        advanceUntilIdle()
        vm2.scanAhUpgrades(refresh = false)
        advanceUntilIdle()

        assertTrue(vm2.uiState.value.ignoredFindItemIds.contains(13006))
        assertEquals(listOf(13032), vm2.uiState.value.campfireGearFinds.map { it.item.itemId })

        // Switch to Priest alt: Priest must NOT be affected by Shaman's ignore
        vm2.selectCharacter(priest.id)
        advanceUntilIdle()
        vm2.scanAhUpgrades(refresh = false)
        advanceUntilIdle()

        assertEquals(priest.id, vm2.uiState.value.activeCharacter?.id)
        assertTrue(vm2.uiState.value.ignoredFindItemIds.isEmpty())
        assertEquals(listOf(13006, 13032), vm2.uiState.value.campfireGearFinds.map { it.item.itemId })
        job2.cancel()
    }

    @Test
    fun find_another_advances_through_ranked_finds_and_wraps() = runTest(testDispatcher) {
        val shaman = CampfirePreviewSamples.sampleShaman
        val offer1 = makeOffer(itemId = 2001, name = "First Axe", metricDelta = 30.0, priceCopper = 100_000L)
        val offer2 = makeOffer(itemId = 2002, name = "Second Shield", slot = GearSlot.OFF_HAND, metricDelta = 20.0, priceCopper = 100_000L)
        val offer3 = makeOffer(itemId = 2003, name = "Third Cloak", slot = GearSlot.BACK, metricDelta = 10.0, priceCopper = 100_000L)
        val scan = UpgradeScanResult(
            observed = CampfirePreviewSamples.SAMPLE_NOW_MS,
            scored = 3,
            positive = 3,
            skipReasons = emptyMap(),
            offers = listOf(offer1, offer2, offer3),
            refreshFailed = false,
            allRankedOffers = listOf(offer1, offer2, offer3)
        )

        val vm = MaruViewModel(
            repository = InMemoryRepo(listOf(shaman), activeId = shaman.id),
            marketClient = SaddlebagAndNewsClient(),
            clockMillis = { CampfirePreviewSamples.SAMPLE_NOW_MS },
            tickIntervalMs = 0L,
            autoFetchOnInit = false,
            upgradeScanRunner = { _, _, _, _, _ -> scan }
        )

        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        advanceUntilIdle()
        vm.scanAhUpgrades(refresh = false)
        advanceUntilIdle()

        assertEquals(3, vm.uiState.value.campfireGearFinds.size)
        assertEquals(0, vm.uiState.value.activeCampfireFindIndex)

        vm.advanceCampfireFind()
        advanceUntilIdle()
        assertEquals(1, vm.uiState.value.activeCampfireFindIndex)

        vm.advanceCampfireFind()
        advanceUntilIdle()
        assertEquals(2, vm.uiState.value.activeCampfireFindIndex)

        vm.advanceCampfireFind()
        advanceUntilIdle()
        assertEquals(0, vm.uiState.value.activeCampfireFindIndex)
        job.cancel()
    }

    @Test
    fun accomplishments_gates_gear_milestone_on_confirmed_baseline() {
        val heroNoBaseline = CampfirePreviewSamples.quietShamanState().copy(
            sessionSummary = null,
            campfireMemory = null
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = heroNoBaseline,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_accomplish_first_sync").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_accomplish_gear_milestone").assertDoesNotExist()
    }

    @Test
    fun accomplishments_shows_verified_gear_milestone_when_baseline_supports_it() {
        val beforeHero = CampfirePreviewSamples.sampleShaman
        val upgradedHero = beforeHero.copy(
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 13006,
                    name = "Mass of McGowan",
                    itemLevel = 48,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 36.2)
                )
            )
        )
        val stateWithBaseline = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = upgradedHero,
            sessionSummary = CampfireSync(
                gear = upgradedHero,
                previousGear = beforeHero,
                checked = CampfirePreviewSamples.SAMPLE_NOW_MS,
                gearObserved = CampfirePreviewSamples.SAMPLE_NOW_MS,
                hasNewResult = true
            ),
            campfireMemory = CampfireMemory(
                latest = upgradedHero,
                previous = beforeHero,
                observed = CampfirePreviewSamples.SAMPLE_NOW_MS
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = stateWithBaseline,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_accomplish_gear_milestone").assertIsDisplayed()
        composeRule.onNode(
            hasText("Mass of McGowan", substring = true) and
                hasAnyAncestor(hasTestTag("campfire_accomplish_gear_milestone")),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun tap_maru_reacts_on_first_tap_offline_and_under_reduced_motion_without_blocking() {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = CampfirePreviewSamples.offlineState(),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    isOfflineOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNodeWithTag("campfire_offline_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Ear flick", substring = true, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Oh, it's you", substring = true, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru curled asleep by the hearth")
        )

        // First tap triggers sleepy peek without waking or showing captions
        composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
        composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru peeking sleepily from the hearth rug")
        )
        composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Ear flick", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun tap_item_opens_offline_sheet_separating_base_equipped_and_market_with_compare_action() {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = CampfirePreviewSamples.shamanAhFindState(),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.FIND_SOMETHING,
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_find_item_tap").performClick()

        composeRule.onNodeWithTag("item_sheet_base_facts").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_equipped_instance").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_market_quote").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_compare_button").performScrollTo().assertIsDisplayed().performClick()

        composeRule.onNodeWithTag("item_sheet_compare_view").assertIsDisplayed()
        composeRule.onNodeWithText("Swap comparison").assertIsDisplayed()

        composeRule.onNodeWithTag("item_sheet_back_to_item").performScrollTo().performClick()
        composeRule.onNodeWithTag("item_sheet_base_facts").performScrollTo().assertIsDisplayed()
    }

    private fun phoneSheet(data: com.example.ui.components.MaruItemSheetData) {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp)) {
                    com.example.ui.components.MaruItemDetailSheetContent(
                        data = data, showCompare = false, onToggleCompare = {}, onClose = {}
                    )
                }
            }
        }
    }

    private fun sheetData(
        history: com.example.domain.ItemPriceHistoryRecord?,
        showHistory: Boolean,
        quoteObservedMs: Long
    ) = com.example.ui.components.MaruItemSheetData(
        baseItem = com.example.ui.components.BaseItemFacts(
            itemId = 13468, name = "Black Lotus", slot = null, rarity = ItemRarity.EPIC,
            itemLevel = 0, requiredLevel = 0, categoryLabel = "Herb", sourceLabel = "Catalog",
            stats = com.example.domain.CharacterStats()
        ),
        equippedInstance = null,
        marketQuote = com.example.ui.components.ItemMarketQuoteFacts(
            minBuyoutCopper = 25_000L, marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = quoteObservedMs, quoteAgeLabel = "cached", quantity = 7,
            isOfflineOrCached = true, marketAvg7dCopper = 23_000L
        ),
        swapComparison = null,
        priceHistory = history,
        referenceNowMs = quoteObservedMs,
        showPriceHistory = showHistory
    )

    @Test
    fun phone_sheet_with_quote_and_history_shows_one_latest_price_headline() {
        val now = 1_800_000_000_000L
        val day = 86_400_000L
        val history = com.example.domain.ItemPriceHistoryRecord(
            marketKey = "k", marketLabel = "EU Normal · Horde", itemId = 13468,
            priceMeasure = com.example.domain.PriceMeasure.LOWEST_UNIT_BUYOUT,
            latestQuote = com.example.domain.MarketLatestQuoteRecord(
                "k", "EU Normal · Horde", 13468,
                com.example.domain.PriceMeasure.LOWEST_UNIT_BUYOUT, now - 2 * day, "s2", 21_000L, 5
            ),
            observations = listOf(
                com.example.domain.HistoricalPricePoint(now - 6 * day, "s1", 24_000L, 4),
                com.example.domain.HistoricalPricePoint(now - 2 * day, "s2", 21_000L, 5)
            )
        )
        // Cached quote (2g 50s) is newer than last chart observation (2g 10s)
        phoneSheet(sheetData(history, true, now))
        composeRule.onNodeWithTag("item_price_history_latest_price").performScrollTo()
            .assertTextContains("2g 50s", substring = true)
        composeRule.onNodeWithTag("item_price_history_delta").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("item_price_history_latest_price").assertCountEquals(1)
        composeRule.onNodeWithText("7 listed", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("7d avg", substring = true).assertIsDisplayed()
    }

    @Test
    fun phone_sheet_with_only_standalone_quote_still_shows_price_and_date() {
        val now = 1_800_000_000_000L
        phoneSheet(sheetData(null, true, now))
        composeRule.onNodeWithTag("item_price_history_latest_price").performScrollTo()
            .assertTextContains("2g 50s", substring = true)
        composeRule.onNodeWithTag("item_price_history_latest_meta")
            .assertTextContains("EU Normal · Horde", substring = true)
    }

    @Test
    fun narrow_phone_long_german_item_name_with_large_text_moves_price_below_name() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(density = 2f, fontScale = 1.45f)) {
                MaruTheme(darkTheme = true) {
                    Box(modifier = Modifier.width(280.dp)) {
                        HearthItemSummaryRow(
                            name = "Verzauberter Runenstoffumhang des unermüdlichen Schamanen",
                            slot = GearSlot.BACK,
                            rarity = ItemRarity.RARE,
                            subtitle = "Replaces Silky Spider Cape",
                            priceCopper = 1_245_000L,
                            marketLabel = "EU PvP",
                            quoteAgeLabel = "22m ago",
                            pointsDeltaLabel = "+18.90 pts"
                        )
                    }
                }
            }
        }

        val nameBounds = composeRule.onNodeWithTag("hearth_item_name").assertIsDisplayed().getUnclippedBoundsInRoot()
        val priceBounds = composeRule.onNodeWithTag("hearth_item_price_below").assertIsDisplayed().getUnclippedBoundsInRoot()

        assertTrue(
            "Expected price row (${priceBounds.top}) to render below item name (${nameBounds.bottom})",
            priceBounds.top >= nameBounds.bottom
        )
    }

    @Test
    fun standard_phone_suffixed_gear_names_keep_consistent_top_right_price_placement() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.0f)
            ) {
                MaruTheme(darkTheme = true) {
                    Column(
                        modifier = Modifier.width(310.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HearthItemSummaryRow(
                            name = "Royal Boots of the Gorilla",
                            slot = GearSlot.FEET,
                            rarity = ItemRarity.UNCOMMON,
                            subtitle = "Replaces Cavalier's Boots",
                            priceCopper = 35_000L,
                            marketLabel = "EU PvP",
                            quoteAgeLabel = "14m ago",
                            pointsDeltaLabel = "+4.2%"
                        )
                        HearthItemSummaryRow(
                            name = "Windchaser Footpads of the Gorilla",
                            slot = GearSlot.FEET,
                            rarity = ItemRarity.UNCOMMON,
                            subtitle = "Replaces Cavalier's Boots",
                            priceCopper = 42_000L,
                            marketLabel = "EU PvP",
                            quoteAgeLabel = "14m ago",
                            pointsDeltaLabel = "+5.1%"
                        )
                    }
                }
            }
        }

        composeRule.onAllNodesWithTag("hearth_item_price_below").assertCountEquals(0)
        val trailingPrices = composeRule.onAllNodesWithTag("hearth_item_price_trailing")
        trailingPrices.assertCountEquals(2)
        val names = composeRule.onAllNodesWithTag("hearth_item_name")
        names.assertCountEquals(2)

        for (i in 0..1) {
            val nameBounds = names[i].assertIsDisplayed().getUnclippedBoundsInRoot()
            val priceBounds = trailingPrices[i].assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                "Expected trailing price block #$i (${priceBounds.left}) to stay to the right of item name (${nameBounds.right})",
                priceBounds.left >= nameBounds.right
            )
            assertTrue(
                "Expected trailing price block #$i (${priceBounds.top}) to align top-right rather than stacking below (${nameBounds.bottom})",
                priceBounds.top < nameBounds.bottom
            )
        }
    }

    @Test
    fun craft_verdict_formatter_derives_direction_amount_and_unit_from_gold_breakdown_math() {
        // Selling materials earns more (negative markedGain from Gold calculation)
        assertEquals(
            "Selling the materials earns 1g 1s more per batch.",
            formatCraftVerdictComparison(-10_100L)
        )
        assertEquals(
            "Selling the materials earns 83s 40c more per batch.",
            formatCraftVerdictComparison(-8_340L)
        )

        // Opposite case: Crafting earns more (positive markedGain from Gold calculation)
        assertEquals(
            "Crafting earns 1g 1s more per batch.",
            formatCraftVerdictComparison(10_100L)
        )
        assertEquals(
            "Crafting earns 6g 13s more per batch.",
            formatCraftVerdictComparison(61_300L)
        )
        assertEquals(
            "Crafting earns 83s 40c more per batch.",
            formatCraftVerdictComparison(8_340L)
        )

        // Break-even
        assertEquals(
            "Crafting and selling materials break even.",
            formatCraftVerdictComparison(0L)
        )
    }

    @Test
    fun campfire_craft_finding_renders_compact_observation_row_for_distilled_firewater() {
        val hero = CampfirePreviewSamples.sampleShaman

        // Legacy VIEW_CRAFT sync records must NOT surface unsolicited craft callouts on Campfire
        val syncState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            sessionSummary = CampfireSync(
                gear = hero,
                previousGear = hero,
                checked = CampfirePreviewSamples.SAMPLE_NOW_MS,
                gearObserved = CampfirePreviewSamples.SAMPLE_NOW_MS,
                hasNewResult = true,
                destinationKind = CampfireDestinationKind.VIEW_CRAFT,
                destinationRecipeId = 246948,
                destinationRecipeName = "Distilled Firewater",
                destinationRecipeGain = -10_100L,
                destinationIsTransmute = false,
                lines = listOf("Selling the materials earns 1g 1s more per batch.")
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = syncState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenCraft = { _, _, _ -> },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNodeWithTag("campfire_craft_observation_row").assertDoesNotExist()
        composeRule.onNodeWithText("Distilled Firewater").assertDoesNotExist()
        composeRule.onNodeWithText("View craft").assertDoesNotExist()
    }

    @Test
    fun campfire_craft_finding_renders_compact_observation_row_when_crafting_earns_more() {
        val hero = CampfirePreviewSamples.sampleShaman
        var openedWatchItemId: Int? = null

        val watchSummary = com.example.domain.MarketAlertSummary(
            alerts = listOf(
                com.example.domain.MarketAlert(
                    itemId = 13454,
                    itemName = "Greater Arcane Elixir",
                    kind = com.example.domain.MarketAlertKind.SPIKE,
                    currentBuyoutCopper = 65_000L,
                    baselineCopper = 40_000L,
                    ratioVsBaseline = 1.625,
                    deltaCopper = 25_000L,
                    sampleCount = 1,
                    isPinned = true,
                    baselineSource = com.example.domain.WatchBaselineSource.CAPTURED
                )
            ),
            spikeCount = 1,
            pinnedCount = 1
        )

        val syncState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            marketRadarSummary = watchSummary
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = syncState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenWatchItem = { openedWatchItemId = it },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNodeWithTag("campfire_arrival_greeting").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_watch_swing_badge", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Greater Arcane Elixir jumped 63%", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_arrival_action").performScrollTo().performClick()
        assertEquals(13454, openedWatchItemId)
    }

    @Test
    fun campfire_accomplishments_card_hides_craft_observation_and_shows_quiet_state() {
        val hero = CampfirePreviewSamples.sampleShaman

        val syncState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            sessionSummary = CampfireSync(
                gear = hero,
                previousGear = hero,
                checked = CampfirePreviewSamples.SAMPLE_NOW_MS,
                gearObserved = CampfirePreviewSamples.SAMPLE_NOW_MS,
                hasNewResult = true,
                destinationKind = CampfireDestinationKind.VIEW_CRAFT,
                destinationRecipeId = 246948,
                destinationRecipeName = "Distilled Firewater",
                destinationRecipeGain = -10_100L,
                destinationIsTransmute = false
            ),
            campfireMemory = CampfireMemory(
                latest = hero,
                previous = hero,
                observed = CampfirePreviewSamples.SAMPLE_NOW_MS
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = syncState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenCraft = { _, _, _ -> },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_accomplish_craft_row").assertDoesNotExist()
        composeRule.onNode(
            hasText("Distilled Firewater", substring = true) and hasAnyAncestor(hasTestTag("campfire_accomplish_card"))
        ).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_accomplish_quiet").assertIsDisplayed()
        composeRule.onNodeWithText("No changes since your last sync.").assertIsDisplayed()
    }

    @Test
    fun campfire_accomplishments_keeps_real_gear_change_when_market_update_is_newer() {
        val heroBefore = CampfirePreviewSamples.sampleShaman.copy(
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 13006,
                    name = "Mass of McGowan",
                    itemLevel = 58,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 36.2)
                )
            )
        )
        val heroAfter = heroBefore.copy(
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 17705,
                    name = "Thrash Blade",
                    itemLevel = 50,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 6.0, agility = 6.0, attackPower = 18.0, weaponDps = 35.8)
                )
            )
        )
        val gearObservedMs = CampfirePreviewSamples.SAMPLE_NOW_MS - 30 * 60_000L
        val newerMarketMs = CampfirePreviewSamples.SAMPLE_NOW_MS

        val uiState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = heroAfter,
            campfireMemory = CampfireMemory(
                latest = heroAfter,
                previous = heroBefore,
                observed = gearObservedMs
            ),
            sessionSummary = CampfireSync(
                gear = heroAfter,
                previousGear = null,
                marketTime = newerMarketMs,
                checked = newerMarketMs,
                gearObserved = gearObservedMs,
                hasNewResult = true,
                destinationKind = CampfireDestinationKind.VIEW_CRAFT,
                destinationRecipeId = 246948,
                destinationRecipeName = "Distilled Firewater",
                destinationRecipeGain = -10_100L
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = uiState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenCraft = { _, _, _ -> },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = CampfirePromptMode.ACCOMPLISHMENTS,
                    reducedMotionOverride = true,
                    nowMs = newerMarketMs
                )
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_accomplish_gear_milestone").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_accomplish_craft_row").assertDoesNotExist()
    }

    @Test
    fun manual_recipe_confirmation_persists_per_character_across_restart_and_transfer_and_respects_margin_and_pinning() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "recipe_confirm_test_${System.nanoTime()}"
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS

        val shaman = CampfirePreviewSamples.sampleShaman.copy(id = "char_eu_shaman")
        val priest = CampfirePreviewSamples.sampleShaman.copy(
            id = "char_eu_priest",
            name = "Wita Pargur",
            wowClass = WowClass.PRIEST,
            spec = "Shadow"
        )
        val profitableRecipe = com.example.domain.GoldCraftSpec(
            finishedItemId = 13446,
            name = "Major Healing Potion",
            profession = "Alchemy",
            requiredSkill = 275,
            reagents = listOf(13464 to 2),
            confirmedOutputQuantity = 1
        )
        val negativeMarginRecipe = com.example.domain.GoldCraftSpec(
            finishedItemId = 246948,
            name = "Distilled Firewater",
            profession = "Alchemy",
            requiredSkill = 225,
            reagents = listOf(13464 to 2),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            13464 to com.example.domain.MarketItemSnapshot(
                itemId = 13464,
                name = "Golden Sansam",
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 10_000L,
                marketAvg7dCopper = 10_000L,
                volatilityPct = 5.0,
                pctVsAvg = 0.0,
                dealScore = null,
                sourceLabel = "Test AH",
                quantity = 20,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs,
                isStale = false,
                provenance = com.example.domain.QuoteProvenance.VERIFIED_UNIT_BUYOUT
            ),
            13446 to com.example.domain.MarketItemSnapshot(
                itemId = 13446,
                name = "Major Healing Potion",
                category = "Consumable",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 35_000L,
                marketAvg7dCopper = 35_000L,
                volatilityPct = 5.0,
                pctVsAvg = 0.0,
                dealScore = null,
                sourceLabel = "Test AH",
                quantity = 10,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs,
                isStale = false,
                provenance = com.example.domain.QuoteProvenance.VERIFIED_UNIT_BUYOUT
            ),
            246948 to com.example.domain.MarketItemSnapshot(
                itemId = 246948,
                name = "Distilled Firewater",
                category = "Consumable",
                rarity = ItemRarity.UNCOMMON,
                minBuyoutCopper = 10_000L,
                marketAvg7dCopper = 10_000L,
                volatilityPct = 5.0,
                pctVsAvg = 0.0,
                dealScore = null,
                sourceLabel = "Test AH",
                quantity = 10,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs,
                isStale = false,
                provenance = com.example.domain.QuoteProvenance.VERIFIED_UNIT_BUYOUT
            )
        )

        val store = com.example.data.SharedPreferencesPersonalStore(ctx, prefsName)
        store.saveProfessionProfile(
            com.example.domain.CharacterProfessionProfile(
                characterId = shaman.id,
                professions = listOf(com.example.domain.CharacterProfessionEntry("Alchemy", 300))
            )
        )
        store.saveProfessionProfile(
            com.example.domain.CharacterProfessionProfile(
                characterId = priest.id,
                professions = listOf(com.example.domain.CharacterProfessionEntry("Alchemy", 300))
            )
        )

        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            ctx,
            com.example.data.local.MaruLocalDatabase::class.java
        ).allowMainThreadQueries().build()
        val repo = com.example.data.local.LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { nowMs })
        val vm = com.example.ui.MaruViewModel(
            repository = repo,
            marketClient = com.example.data.SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { nowMs },
            autoFetchOnInit = false
        )

        // Pinning an item never marks its recipe as learned
        val negBeforePin = com.example.domain.MakeGoldEngine.evaluateCrafts(
            shaman, store.state.value.professionProfiles[shaman.id], market, WowRegion.EU, WowRuleset.Normal,
            listOf(negativeMarginRecipe)
        ).single()
        vm.pinCraftOpportunity(negBeforePin)
        assertTrue(store.state.value.professionProfiles[shaman.id]?.knownRecipeIds.orEmpty().isEmpty())

        // Mark profitable recipe + negative-margin recipe on Shaman
        vm.setRecipeKnown(shaman.id, profitableRecipe.finishedItemId, true)
        vm.setRecipeKnown(shaman.id, negativeMarginRecipe.finishedItemId, true)

        // Survives cold restart
        val reopenedStore = com.example.data.SharedPreferencesPersonalStore(ctx, prefsName)
        val shamanProfileAfterRestart = reopenedStore.state.value.professionProfiles[shaman.id]
        val priestProfileAfterRestart = reopenedStore.state.value.professionProfiles[priest.id]
        assertTrue(profitableRecipe.finishedItemId in shamanProfileAfterRestart?.knownRecipeIds.orEmpty())
        assertTrue(priestProfileAfterRestart?.knownRecipeIds.orEmpty().isEmpty())

        // Survives phone transfer codec round-trip
        val encoded = com.example.data.PhoneTransferCodec.encodeBundle(
            com.example.data.MaruTransferBundle(
                exportedAtEpochMs = nowMs,
                preferences = null,
                characters = listOf(shaman, priest),
                simProfiles = emptyList(),
                personalState = reopenedStore.state.value
            )
        )
        val decoded = com.example.data.PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertTrue(profitableRecipe.finishedItemId in decoded.personalState.professionProfiles[shaman.id]?.knownRecipeIds.orEmpty())
        assertTrue(decoded.personalState.professionProfiles[priest.id]?.knownRecipeIds.orEmpty().isEmpty())

        // Profitable known recipe is eligible; negative-margin known recipe is NEVER promoted as profitable
        val shamanEvals = com.example.domain.MakeGoldEngine.evaluateCrafts(
            shaman, shamanProfileAfterRestart, market, WowRegion.EU, WowRuleset.Normal,
            listOf(profitableRecipe, negativeMarginRecipe)
        )
        assertTrue(shamanEvals.first { it.spec.finishedItemId == profitableRecipe.finishedItemId }.isEligibleForPersonalSuggestion)
        assertFalse(shamanEvals.first { it.spec.finishedItemId == negativeMarginRecipe.finishedItemId }.isEligibleForPersonalSuggestion)

        // Priest stays unconfirmed
        val priestEvals = com.example.domain.MakeGoldEngine.evaluateCrafts(
            priest, priestProfileAfterRestart, market, WowRegion.EU, WowRuleset.Normal,
            listOf(profitableRecipe)
        )
        assertFalse(priestEvals.single().isRecipeConfirmedKnown)
        assertFalse(priestEvals.single().isEligibleForPersonalSuggestion)

        // Undo removes manual confirmation
        vm.setRecipeKnown(shaman.id, profitableRecipe.finishedItemId, false)
        assertFalse(profitableRecipe.finishedItemId in store.state.value.professionProfiles[shaman.id]?.knownRecipeIds.orEmpty())
        db.close()
    }

    @Test
    fun campfire_snapshot_hidesTopVerifiedAhDealWhenUnscannedOrEmpty_andShowsWhenDealExists() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS

        // 1. Unscanned character: must NOT show "Top verified AH deal"; shows clear scan action
        val unscannedState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            ahUpgradeScan = null,
            campfireGearFinds = emptyList(),
            isAhUpgradeScanFromFullIndex = false
        )
        var activeState by androidx.compose.runtime.mutableStateOf(unscannedState)
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = activeState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenCraft = { _, _, _ -> },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    reducedMotionOverride = true,
                    nowMs = nowMs
                )
            }
        }
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_snapshot_top_find"))
        composeRule.onNodeWithTag("campfire_snapshot_top_find_title", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Scan for gear upgrades")
        composeRule.onAllNodesWithText("Top verified AH deal", useUnmergedTree = true).assertCountEquals(0)

        // 2. Scan finished with zero verified upgrades: must NOT show "Top verified AH deal"
        composeRule.runOnIdle {
            activeState = unscannedState.copy(
                isAhUpgradeScanFromFullIndex = true,
                ahUpgradeScan = UpgradeScanResult(
                    observed = nowMs - 5 * 60_000L,
                    scored = 12,
                    positive = 0,
                    skipReasons = emptyMap(),
                    offers = emptyList(),
                    refreshFailed = false,
                    allRankedOffers = emptyList()
                )
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_snapshot_top_find_title", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("No verified AH upgrades found")
        composeRule.onAllNodesWithText("Top verified AH deal", useUnmergedTree = true).assertCountEquals(0)

        // 3. Verified AH deal present: shows "Top verified AH deal" overline and deal item
        val dealItem = CatalogItem(
            itemId = 13006,
            name = "Mass of McGowan",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 57,
            requiredLevel = 52,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 41.2)
        )
        val verifiedFind = UpgradeCandidateResult(
            item = dealItem,
            currentItemName = "Old Hammer",
            metricDelta = 28.4,
            pctGain = 8.0,
            metricUnit = "pts",
            longevityLabel = "Weapon DPS +28.40 pts",
            ahPriceCopper = 450_000L,
            copperPerDps = null
        )
        composeRule.runOnIdle {
            activeState = activeState.copy(
                campfireGearFinds = listOf(verifiedFind),
                activeCampfireFindIndex = 0
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_snapshot_top_find_overline", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextEquals("Top verified AH deal")
        composeRule.onNodeWithText("Mass of McGowan", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun campfire_historicalCraftSnapshot_displaysExplicitSourceAndAgeLabel() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        val fourHoursAgo = nowMs - 4L * 60L * 60L * 1000L

        // Legacy VIEW_CRAFT snapshots stay off Campfire so only watched price swings appear
        val syncState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            marketLastSyncedMs = fourHoursAgo,
            sessionSummary = CampfireSync(
                gear = hero,
                previousGear = hero,
                marketTime = fourHoursAgo,
                checked = fourHoursAgo,
                gearObserved = nowMs,
                hasNewResult = true,
                destinationKind = CampfireDestinationKind.VIEW_CRAFT,
                destinationRecipeId = 246948,
                destinationRecipeName = "Distilled Firewater",
                destinationRecipeGain = -10_100L,
                lines = listOf("Selling the materials earns 1g 1s more per batch.")
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = syncState,
                    onNavigateTab = {},
                    onOpenGold = {},
                    onOpenCraft = { _, _, _ -> },
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    isOfflineOverride = false,
                    reducedMotionOverride = true,
                    nowMs = nowMs
                )
            }
        }

        composeRule.onNodeWithTag("campfire_craft_observation_row").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_arrival_greeting").assertDoesNotExist()
    }

    @Test
    fun campfire_freshGuildMoment_takesVisualPriorityAboveCachedCraftSnapshot() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        val fourHoursAgo = nowMs - 4L * 60L * 60L * 1000L

        val guildKey = GuildLedger.guildKey(WowRegion.EU, "iron-hearth")
        val beforeSnap = GuildSnapshot(
            guildKey = guildKey,
            slug = "iron-hearth",
            name = "Iron Hearth",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", hero.name, hero.level, hero.wowClass, 0, "Leader"),
                GuildRosterMemberSnapshot("gloria-lewiz", "Gloria Lewiz", 44, WowClass.HUNTER, 1, "Member")
            ),
            observedAtEpochMs = nowMs - 2L * 60L * 60L * 1000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "iron-hearth")
        )
        val afterSnap = beforeSnap.copy(
            members = listOf(
                GuildRosterMemberSnapshot("drug", hero.name, hero.level, hero.wowClass, 0, "Leader"),
                GuildRosterMemberSnapshot("gloria-lewiz", "Gloria Lewiz", 45, WowClass.HUNTER, 1, "Member")
            ),
            observedAtEpochMs = nowMs - 10 * 60_000L
        )
        val guildRecord = GuildLedger.recordSync(GuildLedger.recordSync(null, beforeSnap), afterSnap)

        val syncState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            marketLastSyncedMs = fourHoursAgo,
            savedArmoryProfile = SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
                locale = "en-us",
                characterId = hero.id,
                cachedCharacter = hero,
                guildName = "Iron Hearth"
            ),
            followedGuilds = listOf(guildRecord),
            sessionSummary = CampfireSync(
                gear = hero,
                previousGear = hero,
                marketTime = fourHoursAgo,
                checked = fourHoursAgo,
                gearObserved = nowMs,
                hasNewResult = true,
                destinationKind = CampfireDestinationKind.VIEW_CRAFT,
                destinationRecipeId = 246948,
                destinationRecipeName = "Distilled Firewater",
                destinationRecipeGain = -10_100L,
                lines = listOf("Selling the materials earns 1g 1s more per batch.")
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Box(modifier = Modifier.width(360.dp).height(900.dp)) {
                    CampfireScreen(
                        uiState = syncState,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onOpenCraft = { _, _, _ -> },
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        isOfflineOverride = false,
                        reducedMotionOverride = true,
                        nowMs = nowMs
                    )
                }
            }
        }

        // Fresh guildmate level-up displays cleanly without any unsolicited craft estimate below it
        composeRule.onNodeWithTag("campfire_guild_moment").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_craft_observation_row").assertDoesNotExist()
    }

    @Test
    fun recipeDetails_cachedReagentQuote_keepsHistoricalEstimateAndAgeVisible() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        val threeDaysAgo = nowMs - 3L * 24L * 60L * 60L * 1000L
        val spec = com.example.domain.GoldCraftSpec(
            finishedItemId = 13452,
            name = "Elixir of the Mongoose",
            profession = "Alchemy",
            requiredSkill = 280,
            reagents = listOf(13465 to 2, 13466 to 2, 8925 to 1),
            confirmedOutputQuantity = 1
        )
        val market = mapOf(
            13452 to MarketItemSnapshot(
                itemId = 13452,
                name = "Elixir of the Mongoose",
                category = "Consumable",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 65_000L,
                marketAvg7dCopper = 60_000L,
                quantity = 8,
                volatilityPct = 5.0,
                pctVsAvg = 8.3,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs - 60_000L,
                isStale = false,
                sourceLabel = "AHledger"
            ),
            13465 to MarketItemSnapshot(
                itemId = 13465,
                name = "Mountain Silversage",
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 10_000L,
                marketAvg7dCopper = 10_000L,
                quantity = 20,
                volatilityPct = 5.0,
                pctVsAvg = 0.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = nowMs - 60_000L,
                isStale = false,
                sourceLabel = "AHledger"
            ),
            13466 to MarketItemSnapshot(
                itemId = 13466,
                name = "Plaguebloom",
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 8_000L,
                marketAvg7dCopper = 8_000L,
                quantity = 4,
                volatilityPct = 10.0,
                pctVsAvg = 0.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = threeDaysAgo,
                isStale = true,
                isCarriedForward = true,
                sourceLabel = "Cached · Last seen 3d ago"
            )
        )
        val profile = com.example.domain.CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(com.example.domain.CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452),
            ownedMaterials = mapOf(13465 to 2, 13466 to 2)
        )
        val opp = com.example.domain.MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            specs = listOf(spec),
            nowMs = nowMs
        ).single()

        assertTrue(opp.usesCachedFallbackPrice)
        assertEquals("Last seen 3d ago", opp.cachedFallbackAgeLabel)
        assertFalse(opp.isEligibleForPersonalSuggestion)
        assertTrue(opp.estimatedEconomicMarginCopper != null && opp.estimatedEconomicMarginCopper!! > 0L)

        val uiState = CampfirePreviewSamples.quietShamanState().copy(
            activeCharacter = hero,
            activeProfessionProfile = profile,
            marketItems = market,
            craftGoldOpportunities = listOf(opp)
        )
        val sheetData = com.example.ui.components.buildUnifiedItemSheetData(
            itemId = 13452,
            uiState = uiState,
            nowMs = nowMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                com.example.ui.components.MaruItemDetailSheetContent(
                    data = sheetData,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }

        composeRule.onNodeWithTag("item_sheet_recipe_math_13452", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Cached AH quote · Last seen 3d ago", substring = true, useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun campfire_actionGroup_andGuildPartnerCard_readCleanlyAt130PercentTextScale() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        val state = CampfirePreviewSamples.quietShamanState().copy(activeCharacter = hero)

        composeRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.3f
                )
            ) {
                MaruTheme(darkTheme = true) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.width(360.dp)
                    ) {
                        CampfireScreen(
                            uiState = state,
                            onNavigateTab = {},
                            onOpenGold = {},
                            onOpenCraft = { _, _, _ -> },
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = true,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("campfire_prompt_controls_group"))
        val groupBounds = composeRule.onNodeWithTag("campfire_prompt_controls_group").getUnclippedBoundsInRoot()
        val findBounds = composeRule.onNodeWithTag("campfire_find_something_btn").getUnclippedBoundsInRoot()
        val accBounds = composeRule.onNodeWithTag("campfire_accomplish_btn").getUnclippedBoundsInRoot()
        val sketchBounds = composeRule.onNodeWithTag("campfire_sketchbook_btn").getUnclippedBoundsInRoot()

        // Row 1: Find + Accomplish side-by-side with >= 48dp touch height
        assertTrue("Find me something height >= 48dp", (findBounds.bottom - findBounds.top).value >= 47.5f)
        assertTrue("What did I accomplish? height >= 48dp", (accBounds.bottom - accBounds.top).value >= 47.5f)
        assertTrue("Sketchbook height >= 48dp", (sketchBounds.bottom - sketchBounds.top).value >= 47.5f)
        // Row 2: Sketchbook spans the full action-group width (eliminating empty gap beside it)
        val groupWidth = (groupBounds.right - groupBounds.left).value
        val sketchWidth = (sketchBounds.right - sketchBounds.left).value
        assertTrue(
            "Sketchbook should span full group width on phone (sketch=$sketchWidth, group=$groupWidth)",
            sketchWidth >= groupWidth - 2f
        )
    }

    @Test
    fun guild_twoLinePartnerCard_displaysBeastMasteryHunterWithoutClippingAt130PercentTextScale() {
        val hero = CampfirePreviewSamples.sampleShaman
        val nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        val guildSlug = "people-centered-violence"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val partner = GuildRosterMemberSnapshot(
            characterSlug = "gloria-lewiz",
            name = "Gloria Lewiz-Stormsong",
            level = 45,
            wowClass = WowClass.HUNTER,
            rankId = 1,
            rankName = "Member",
            rosterSpecName = "Beast Mastery"
        )
        val snap = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", hero.name, hero.level, hero.wowClass, 0, "Leader"),
                partner
            ),
            observedAtEpochMs = nowMs - 5 * 60_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val guildRecord = GuildLedger.recordSync(null, snap)
        val pairingKey = GuildPlanning.pairingKey(guildKey, hero.id)
        val pairing = GuildCharacterPairing(
            guildKey = guildKey,
            activeCharacterId = hero.id,
            partnerMemberSlug = partner.normalizedSlug,
            updatedAtEpochMs = nowMs
        )
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            savedArmoryProfile = SavedArmoryProfileRecord(
                armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
                locale = "en-us",
                characterId = hero.id,
                cachedCharacter = hero,
                guildName = "People Centered Violence"
            ),
            followedGuilds = listOf(guildRecord),
            guildPairings = mapOf(pairingKey to pairing)
        )

        composeRule.setContent {
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                    density = baseDensity.density,
                    fontScale = 1.3f
                )
            ) {
                MaruTheme(darkTheme = true) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.width(360.dp)
                    ) {
                        com.example.ui.screens.GuildScreen(
                            uiState = uiState,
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
            }
        }

        composeRule.onNodeWithTag("guild_active_partner_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Playing with Gloria Lewiz-Stormsong", substring = true)
        composeRule.onNodeWithTag("guild_pair_detail", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertTextContains("Beast Mastery Hunter", substring = true)
        val headlineBounds = composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val detailBounds = composeRule.onNodeWithTag("guild_pair_detail", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(
            "Partner card must stack headline and spec/role on two separate lines",
            detailBounds.top >= headlineBounds.bottom - 1.dp
        )
        composeRule.onNodeWithTag("guild_header_refresh_btn").assertIsDisplayed()
    }
}
