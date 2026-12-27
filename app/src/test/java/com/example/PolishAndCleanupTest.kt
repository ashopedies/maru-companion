package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import com.example.data.SharedPreferencesPersonalStore
import com.example.domain.AppearanceSettings
import com.example.domain.CatalogCraftRecipe
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPricePoint
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.ResetTimerInfo
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PolishAndCleanupTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun testPriest(level: Int = 24): ForeverCharacter = ForeverCharacter(
        id = "priest_mirael",
        name = "Mirael",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.ALLIANCE,
        wowClass = WowClass.PRIEST,
        spec = "Discipline",
        level = level,
        averageItemLevel = 22,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        baseStats = CharacterStats(intellect = 60.0, spirit = 65.0),
        equippedItems = emptyList()
    )

    @Test
    fun priestWand_scoresAndExplainsDifferentlyUnderSoloVsHealing() {
        val priest = testPriest(level = 24)
        val gravestone = ForeverCatalog.gearCatalog.first { it.itemId == 7001 } // 29.0 Wand DPS, +5 SP
        val marli = ForeverCatalog.gearCatalog.first { it.itemId == 19927 }     // 52.0 Wand DPS, +5 Int, +5 Spi, +11 SP, +11 Heal, +6 MP5

        val soloScorer = GearScore.forCharacter(priest, SimConfig(), emptyMap(), CharacterPlayIntent.SOLO_DAMAGE)
        val healScorer = GearScore.forCharacter(priest, SimConfig(), emptyMap(), CharacterPlayIntent.HEALING)

        val gravestoneSolo = soloScorer.explainSwap(CharacterStats(), gravestone.stats, currentHit = 0.0, slot = GearSlot.RANGED)
        val gravestoneHeal = healScorer.explainSwap(CharacterStats(), gravestone.stats, currentHit = 0.0, slot = GearSlot.RANGED)

        assertNotNull(gravestoneSolo)
        assertNotNull(gravestoneHeal)
        // Solo leveling Priest weights Wand DPS at 2.8x => 29.0 * 2.8 = 81.2 + 5.0 * 1.0 = 86.2
        assertEquals(86.2, gravestoneSolo!!.totalDeltaPoints, 0.05)
        assertNull(gravestoneSolo.ignoredWandDpsDelta)
        assertTrue(gravestoneSolo.summaryLine.contains("Wand DPS"))

        // Healing Priest weights Wand DPS at 0.00x => only 5.0 * 0.25 = 1.25 from Spell Power
        assertEquals(1.25, gravestoneHeal!!.totalDeltaPoints, 0.05)
        assertEquals(29.0, gravestoneHeal.ignoredWandDpsDelta!!, 0.01)
        assertTrue(
            "Expected Healing explanation to state Wand DPS is ignored: ${gravestoneHeal.summaryLine}",
            gravestoneHeal.summaryLine.contains("Wand DPS (+29.0) ignored") &&
                gravestoneHeal.summaryLine.contains("Priest · Healing & Sustain")
        )

        // Mar'li's Touch still scores strongly under Healing due to Int/Spirit/Healing/MP5, while noting Wand DPS is ignored
        val marliHeal = healScorer.explainSwap(CharacterStats(), marli.stats, currentHit = 0.0, slot = GearSlot.RANGED)
        assertNotNull(marliHeal)
        assertTrue("Healing wand stats should score > 30 pts, got ${marliHeal!!.totalDeltaPoints}", marliHeal.totalDeltaPoints > 30.0)
        assertEquals(52.0, marliHeal.ignoredWandDpsDelta!!, 0.01)
        assertTrue(marliHeal.summaryLine.contains("Wand DPS (+52.0) ignored"))
    }

    @Test
    fun vendorVial_contributesToCraftAndSynthesizerRecipeCost() {
        val now = System.currentTimeMillis()
        assertEquals(500L, MakeGoldEngine.vendorPriceFor(8925)) // Crystal Vial = 5s

        fun snap(id: Int, name: String, buyout: Long, avg7d: Long? = null, series: List<Long> = emptyList()) =
            MarketItemSnapshot(
                itemId = id,
                name = name,
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = buyout,
                marketAvg7dCopper = avg7d,
                quantity = 25,
                volatilityPct = 5.0,
                pctVsAvg = avg7d?.let { ((buyout - it).toDouble() / it.toDouble()) * 100.0 },
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = now,
                isStale = false,
                priceSeries7d = series.mapIndexed { idx, p ->
                    MarketPricePoint(label = "D$idx", dayLabel = "D$idx", priceCopper = p, movingAvgCopper = avg7d ?: p, quantity = 10)
                },
                sourceLabel = "AHledger"
            )

        // Note: Crystal Vial (8925) is intentionally ABSENT from AH marketMap!
        val marketMap = mapOf(
            13452 to snap(13452, "Elixir of the Mongoose", 55000L, avg7d = 60000L, series = listOf(62000L, 58000L, 55000L)),
            13465 to snap(13465, "Mountain Silversage", 10000L),
            13466 to snap(13466, "Plaguebloom", 12000L)
        )

        val alchemist = testPriest(level = 55)
        val profile = CharacterProfessionProfile(
            characterId = alchemist.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300))
        )

        val crafts = MakeGoldEngine.evaluateCrafts(
            character = alchemist,
            profile = profile,
            marketMap = marketMap,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val mongoose = crafts.first { it.spec.finishedItemId == 13452 }
        val crystalVial = mongoose.reagents.first { it.itemId == 8925 }
        assertEquals("Vendor", crystalVial.buySource)
        assertEquals(500L, crystalVial.unitBuyoutCopper)
        assertEquals(500L, crystalVial.fullOpportunityCostCopper)
        // 2x 10000 + 2x 12000 + 1x 500 = 44500c
        assertEquals(44500L, mongoose.fullMaterialCostCopper)
        // Gross 55000 - 5% fee (2750) = 52250 net; 52250 - 44500 = +7750c
        assertEquals(7750L, mongoose.estimatedEconomicMarginCopper)

        // 7d trend fields populated from finishedSnap
        assertEquals(60000L, mongoose.marketAvg7dCopper)
        assertEquals(listOf(62000L, 58000L, 55000L), mongoose.priceHistoryCopper)
        assertNotNull(mongoose.pctVsAvg)

        // ProactiveSynthesizer also includes the 500c vendor vial without an AH listing
        val margins = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = marketMap,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            recipes = listOf(
                CatalogCraftRecipe(
                    finishedItemId = 13452,
                    name = "Elixir of the Mongoose",
                    profession = "Alchemy",
                    reagents = listOf(13465 to 2, 13466 to 2, 8925 to 1),
                    confirmedOutputQuantity = 1
                )
            )
        )
        assertEquals(1, margins.size)
        assertEquals(44500L, margins.first().batchCraftCostCopper)
        assertEquals(10500L, margins.first().savingsCopper)
        assertTrue(margins.first().reagentSummary.contains("(Vendor)"))

        // Unified Item Sheet surfaces the NPC vendor price for Crystal Vial even with zero AH quotes
        val vialSheet = buildUnifiedItemSheetData(
            itemId = 8925,
            uiState = MaruUiState(region = WowRegion.EU, ruleset = WowRuleset.Normal, marketItems = marketMap),
            fallbackName = "Crystal Vial"
        )
        assertEquals(500L, vialSheet.marketQuote?.vendorPriceCopper)
    }

    @Test
    fun disablingResetTimers_removesCampfireTimerAndHeaderCountdown_andPersists() {
        val context = RuntimeEnvironment.getApplication()
        val store = SharedPreferencesPersonalStore(context)
        store.updateAppearance { it.copy(showResetTimers = false) }
        val reloadedStore = SharedPreferencesPersonalStore(context)
        assertFalse(
            "showResetTimers=false must persist across store reload",
            reloadedStore.state.value.appearance.showResetTimers
        )

        val priest = testPriest(level = 24)
        val timers = listOf(
            ResetTimerInfo(
                title = "Weekly Raid Reset",
                subtitle = "EU",
                remainingMillis = 123_456_000L
            )
        )
        var showTimers by mutableStateOf(true)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                val state = MaruUiState(
                    characters = listOf(priest),
                    activeCharacter = priest,
                    resetTimers = timers,
                    appearance = AppearanceSettings(showResetTimers = showTimers)
                )
                Column {
                    MaruTopCommandBar(
                        uiState = state,
                        onSelectCharacter = {},
                        onOpenArmory = {},
                        onAddAlt = {},
                        onOpenSettings = {}
                    )
                    CampfireScreen(
                        uiState = state,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true
                    )
                }
            }
        }

        // Enabled: header countdown is visible; duplicate Campfire footer reset card is removed
        composeRule.onNodeWithTag("top_bar_reset_countdown").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_reset_timer").assertDoesNotExist()

        // Disabled: header countdown disappears
        composeRule.runOnIdle { showTimers = false }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("top_bar_reset_countdown").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_reset_timer").assertDoesNotExist()
    }

    @Test
    fun customShibaNavIconsAndSettingsRealmSelectorWorkCleanly() {
        var region by mutableStateOf(WowRegion.EU)
        var ruleset by mutableStateOf(WowRuleset.Normal)
        var faction by mutableStateOf(WowFaction.HORDE)
        var settingsOpen by mutableStateOf(true)

        // Custom 24dp Shiba-themed ImageVectors replace generic Material icons
        val expectedIcons = mapOf(
            com.example.ui.MaruTab.CAMPFIRE to com.example.ui.components.MaruNavIcons.Campfire,
            com.example.ui.MaruTab.MAKE_GOLD to com.example.ui.components.MaruNavIcons.Gold,
            com.example.ui.MaruTab.SIM to com.example.ui.components.MaruNavIcons.Gear,
            com.example.ui.MaruTab.GUILD to com.example.ui.components.MaruNavIcons.Guild
        )
        expectedIcons.forEach { (tab, expectedVector) ->
            assertEquals(expectedVector, tab.icon())
        }

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                if (settingsOpen) {
                    com.example.ui.components.SettingsBottomSheet(
                        appearance = AppearanceSettings(),
                        activeClass = WowClass.SHAMAN,
                        activeCharacterName = "Drug Freeyth",
                        region = region,
                        ruleset = ruleset,
                        faction = faction,
                        onUpdateRegionRulesetFaction = { r, rs, f ->
                            region = r
                            ruleset = rs
                            faction = f
                        },
                        onSetUseClassColor = {},
                        onSetMatchMaruLook = {},
                        onSetDarkTheme = {},
                        onDismiss = { settingsOpen = false }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("settings_realm_selector").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_realm_summary").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_region_chip_US").performClick()
        composeRule.onNodeWithTag("settings_ruleset_chip_PvP").performClick()
        composeRule.onNodeWithTag("settings_faction_chip_ALLIANCE").performClick()
        composeRule.waitForIdle()

        assertEquals(WowRegion.US, region)
        assertEquals(WowRuleset.PvP, ruleset)
        assertEquals(WowFaction.ALLIANCE, faction)
    }

    @Test
    fun campfireBottomSyncBarDisplaysRealScopeTimestampAndActiveStepFeedback() {
        val nowMs = 1_796_560_000_000L
        val shaman = ForeverCharacter(
            id = "drug_shaman",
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
        val armoryRecord = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/eu/drug-freeyth",
            locale = "en-us",
            characterId = shaman.id,
            cachedCharacter = shaman,
            lastSuccessfulImportMs = nowMs - 2L * 3_600_000L
        )
        var linkedArmory by mutableStateOf<com.example.data.SavedArmoryProfileRecord?>(armoryRecord)
        var syncingKey by mutableStateOf<String?>(null)
        var activeSyncStep by mutableStateOf<String?>(null)
        var syncClicks = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = MaruUiState(
                        characters = listOf(shaman),
                        activeCharacter = shaman,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        savedArmoryProfile = linkedArmory,
                        marketLastSyncedMs = nowMs - 2L * 3_600_000L,
                        syncKey = syncingKey,
                        activeSyncStep = activeSyncStep,
                        resetTimers = listOf(
                            ResetTimerInfo("Weekly Raid Reset", "EU", 7_200_000L)
                        )
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onSync = { syncClicks += 1 },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }

        // 1. Armory linked -> single upper-header Gather Latest control & scope/age status; no redundant bottom sync footer
        composeRule.onNodeWithTag("campfire_header_sync_all").assertIsDisplayed()
        composeRule.onAllNodesWithText("Gather Latest", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNodeWithTag("campfire_header_sync_status").assertIsDisplayed()
        composeRule.onNodeWithText("Character & AH · Synced 2h ago", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_footer_sync", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_footer_market_summary", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_footer_sync_status", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
        assertEquals(1, syncClicks)

        // 2. While syncing -> header shows active sync progress
        composeRule.runOnIdle {
            syncingKey = com.example.data.CampfireMemory.key(shaman)
            activeSyncStep = "Syncing Character…"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_header_sync_status").assertIsDisplayed()
        composeRule.onNodeWithText("Syncing Character…", useUnmergedTree = true).assertIsDisplayed()

        // 3. No Armory link -> header scope accurately reflects AH only
        composeRule.runOnIdle {
            syncingKey = null
            activeSyncStep = null
            linkedArmory = null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("AH · Synced 2h ago", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun signatureAddonBrandLockupDisplaysUnframedCrestAndTaglineWithoutAvatarFrame() {
        val shaman = ForeverCharacter(
            id = "drug_shaman",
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
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN) {
                MaruTopCommandBar(
                    uiState = MaruUiState(
                        characters = listOf(shaman),
                        activeCharacter = shaman,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE
                    ),
                    onSelectCharacter = {},
                    onOpenArmory = {},
                    onAddAlt = {},
                    onOpenSettings = {}
                )
            }
        }

        composeRule.onNodeWithTag("top_bar_maru_avatar", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_emblem", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_lockup").assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_accent_rule", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("open_settings_button").assertIsDisplayed()
    }

    @Test
    fun campfireHeaderSyncAllIsAboveTheFoldWithoutScrollingAndShowsFullScopeFeedback() {
        val nowMs = 1_796_560_000_000L
        val shaman = ForeverCharacter(
            id = "drug_shaman",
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
        val linkedArmory = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/drug-freeyth",
            locale = "en-us",
            characterId = shaman.id,
            cachedCharacter = shaman,
            guildName = "People Centered Violence",
            lastSuccessfulImportMs = nowMs - 2L * 3_600_000L
        )
        val guildSnap = com.example.data.GuildSnapshot(
            guildKey = com.example.data.GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                com.example.data.GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 0, null),
                com.example.data.GuildRosterMemberSnapshot("gloria-lewiz", "Gloria Lewiz", 41, WowClass.HUNTER, 1, null)
            ),
            observedAtEpochMs = nowMs - 2L * 3_600_000L,
            guildUrl = com.example.data.GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true
        )
        val followedGuild = com.example.data.GuildLedger.recordSync(null, guildSnap)
        var syncingKey by mutableStateOf<String?>(null)
        var activeSyncStep by mutableStateOf<String?>(null)
        var syncClicks = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CampfireScreen(
                    uiState = MaruUiState(
                        characters = listOf(shaman),
                        activeCharacter = shaman,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        savedArmoryProfile = linkedArmory,
                        followedGuilds = listOf(followedGuild),
                        marketLastSyncedMs = nowMs - 2L * 3_600_000L,
                        syncKey = syncingKey,
                        activeSyncStep = activeSyncStep
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    onSync = { syncClicks += 1 },
                    reducedMotionOverride = true,
                    isOfflineOverride = false,
                    nowMs = nowMs
                )
            }
        }

        // Above the fold (zero scrolling): Single Gather Latest button & scope + freshness status are immediately visible and clickable
        composeRule.onNodeWithTag("campfire_header_sync_all").assertIsDisplayed()
        composeRule.onAllNodesWithText("Gather Latest", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithTag("campfire_footer_sync", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_header_sync_status").assertIsDisplayed()
        composeRule.onNodeWithText("Character, Guild & AH · Synced 2h ago", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
        assertEquals(1, syncClicks)

        // While syncing -> header shows live Character, Guild & AH progress feedback without scrolling
        composeRule.runOnIdle {
            syncingKey = com.example.data.CampfireMemory.key(shaman)
            activeSyncStep = "Syncing Guild…"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_header_sync_status").assertIsDisplayed()
        composeRule.onNodeWithText("Syncing Guild…", useUnmergedTree = true).assertIsDisplayed()

        // Header returns to Character, Guild & AH scope & relative age once idle; no redundant footer sync bar
        composeRule.runOnIdle {
            syncingKey = null
            activeSyncStep = null
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Character, Guild & AH · Synced 2h ago", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_footer_sync", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun campfireNoChangeSyncKeepsMaruAsleepAndTapTriggersStateSpecificAnimations() {
        val nowMs = 1_796_560_000_000L
        val warrior = ForeverCharacter(
            id = "warrior_grom",
            name = "Grom",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.WARRIOR,
            spec = "Arms",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val charKey = com.example.data.CampfireMemory.key(warrior)
        val baseline = com.example.data.CharacterHearthBaseline(
            characterKey = charKey,
            characterId = warrior.id,
            firstSeenEpochMs = nowMs - 86_400_000L,
            firstSeenLevel = 54,
            lastObservedLevel = 54
        )
        var summary by mutableStateOf<com.example.data.CampfireSync?>(null)
        var latestNewUpgradeMs by mutableStateOf<Long?>(null)

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.WARRIOR) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.example.ui.components.LocalMaruMascot provides
                            com.example.ui.components.MaruMascotContext(WowClass.WARRIOR, true)
                    ) {
                        CampfireScreen(
                            uiState = MaruUiState(
                                characters = listOf(warrior),
                                activeCharacter = warrior,
                                region = WowRegion.EU,
                                ruleset = WowRuleset.Normal,
                                faction = WowFaction.HORDE,
                                characterHearthBaselines = mapOf(charKey to baseline),
                                sessionSummary = summary,
                                latestNewAhUpgradeMs = latestNewUpgradeMs
                            ),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            onSync = {
                                summary = com.example.data.CampfireSync(
                                    checked = nowMs,
                                    hasNewResult = false,
                                    lines = listOf("No changes since last sync")
                                )
                            },
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = nowMs
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeByFrame()
            // 1. Sleeping initially; no-change Sync All keeps Maru asleep
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)

            // 2. Tap while sleeping -> triggers ~1.6s sleepy blink/peek animation without waking Maru
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)

            composeRule.mainClock.advanceTimeBy(1_760L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertCountEquals(0)

            // 3. When real progress wakes Maru (newly found AH upgrade), tapping triggers ~800ms awake reaction and stays awake
            // (the room darkens for 250ms before the painting changes)
            composeRule.runOnIdle { latestNewUpgradeMs = nowMs }
            composeRule.mainClock.advanceTimeBy(400L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()

            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

            composeRule.mainClock.advanceTimeBy(800L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onAllNodesWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun ownedCharacterMatch_excludesOwnAltsCaseInsensitivelyByRegion() {
        val owned = listOf(
            testPriest(level = 24),
            ForeverCharacter(
                id = "alt_shaman",
                name = "Shoopie",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.SHAMAN,
                spec = "Restoration",
                level = 42,
                averageItemLevel = 45,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY
            )
        )

        assertTrue(
            com.example.data.GuildPlanning.isOwnedCharacterMatch(
                memberName = "mirael",
                memberSlug = "mirael",
                guildRegion = WowRegion.EU,
                ownedCharacters = owned
            )
        )
        assertTrue(
            com.example.data.GuildPlanning.isOwnedCharacterMatch(
                memberName = "SHOOPIE",
                memberSlug = "shoopie",
                guildRegion = WowRegion.EU,
                ownedCharacters = owned
            )
        )
        assertFalse(
            com.example.data.GuildPlanning.isOwnedCharacterMatch(
                memberName = "Shoopie",
                memberSlug = "shoopie",
                guildRegion = WowRegion.US,
                ownedCharacters = owned
            )
        )
        assertFalse(
            com.example.data.GuildPlanning.isOwnedCharacterMatch(
                memberName = "Sable Quill",
                memberSlug = "sable-quill",
                guildRegion = WowRegion.EU,
                ownedCharacters = owned
            )
        )
    }
}
