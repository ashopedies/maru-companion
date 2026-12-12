package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.FollowedGuildRecord
import com.example.ui.components.SettingsBottomSheet
import com.example.data.SharedPreferencesPersonalStore
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DemandStatus
import com.example.domain.DropRateBasis
import com.example.domain.FarmDropObservation
import com.example.domain.FarmRunLog
import com.example.domain.FarmSourceKind
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.GoldPlanKind
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MakeGoldSort
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.PinnedGoldPlan
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SalesEvidence
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.buildMaruColorScheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MakeGoldAndAppearanceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun verifiedQuote(
        itemId: Int,
        name: String,
        unitBuyoutCopper: Long,
        quantity: Int = 40,
        region: WowRegion = WowRegion.EU,
        ruleset: WowRuleset = WowRuleset.PvP,
        observedAtMs: Long = 1_700_000_000_000L,
        isStale: Boolean = false,
        salesEvidence: SalesEvidence? = null
    ): MarketItemSnapshot = ProactiveSynthesizer.buildMarketAnalytics(
        itemId = itemId,
        name = name,
        category = "Consumables",
        rarity = ItemRarity.COMMON,
        currentCopper = unitBuyoutCopper,
        avg7dCopper = unitBuyoutCopper,
        quantity = quantity,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        region = region,
        ruleset = ruleset,
        observedAtEpochMs = observedAtMs,
        isStale = isStale,
        sourceLabel = "Test Fixture"
    ).copy(salesEvidence = salesEvidence)

    private fun warriorHero() = ForeverCharacter(
        id = "char_war",
        name = "Marublade",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.WARRIOR,
        spec = "Fury",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.SIMC_IMPORT,
        baseStats = CharacterStats(strength = 120.0)
    )

    private fun mageHero() = ForeverCharacter(
        id = "char_mage",
        name = "Marufrost",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 60,
        averageItemLevel = 56,
        sourceType = CharacterSourceType.SIMC_IMPORT,
        baseStats = CharacterStats(intellect = 140.0)
    )

    // Acceptance 1: Switching characters changes eligible farms and crafts based on saved professions/skills/recipes
    @Test
    fun switchingCharactersUpdatesEligibleFarmsAndCraftsAndCrossProfessionSynergy() {
        val war = warriorHero()
        val mage = mageHero()
        val warProfile = CharacterProfessionProfile(
            characterId = war.id,
            professions = listOf(CharacterProfessionEntry("Mining", 300), CharacterProfessionEntry("Blacksmithing", 300)),
            knownRecipeIds = setOf(18262) // Elemental Sharpening Stone
        )
        val mageProfile = CharacterProfessionProfile(
            characterId = mage.id,
            professions = listOf(CharacterProfessionEntry("Herbalism", 300), CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = setOf(13452) // Elixir of the Mongoose
        )

        val warFarms = MakeGoldEngine.evaluateFarms(war, warProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)
        val mageFarms = MakeGoldEngine.evaluateFarms(mage, mageProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)

        assertEquals(OpportunityReadiness.READY_NOW, warFarms.first { it.spec.farmId == "farm_epl_mining" }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, warFarms.first { it.spec.farmId == "farm_winterspring_herbs" }.readiness)

        assertEquals(OpportunityReadiness.READY_NOW, mageFarms.first { it.spec.farmId == "farm_winterspring_herbs" }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, mageFarms.first { it.spec.farmId == "farm_epl_mining" }.readiness)

        val warCrafts = MakeGoldEngine.evaluateCrafts(war, warProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)
        val mageCrafts = MakeGoldEngine.evaluateCrafts(mage, mageProfile, emptyMap(), WowRegion.EU, WowRuleset.PvP)

        assertEquals(OpportunityReadiness.READY_NOW, warCrafts.first { it.spec.finishedItemId == 18262 }.readiness)
        assertEquals(OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL, warCrafts.first { it.spec.finishedItemId == 13452 }.readiness)

        val mageMongoose = mageCrafts.first { it.spec.finishedItemId == 13452 }
        assertEquals(OpportunityReadiness.READY_NOW, mageMongoose.readiness)
        assertNotNull("Mage Herbalism should be detected as supplying Alchemy reagents", mageMongoose.crossProfessionNote)
        assertTrue(mageMongoose.crossProfessionNote!!.contains("Herbalism"))
    }

    // Acceptance 2: Expensive item with many listings and NO sales evidence never receives "High demand"
    @Test
    fun expensiveHighListingItemWithoutSalesEvidenceShowsDemandUnknown() {
        val expensiveListedOnly = verifiedQuote(
            itemId = 13512,
            name = "Flask of Supreme Power",
            unitBuyoutCopper = 1_900_000L,
            quantity = 450,
            salesEvidence = null
        )
        val unknown = MakeGoldEngine.assessDemand(expensiveListedOnly, WowRegion.EU, WowRuleset.PvP)
        assertEquals(DemandStatus.DEMAND_UNKNOWN, unknown.status)
        assertTrue(unknown.evidenceSummary.contains("Demand unknown"))

        val withSales = expensiveListedOnly.copy(
            salesEvidence = SalesEvidence(soldUnitsObserved = 60, observationWindowHours = 24, sourceLabel = "Observed Sales Fixture")
        )
        val high = MakeGoldEngine.assessDemand(withSales, WowRegion.EU, WowRuleset.PvP)
        assertEquals(DemandStatus.HIGH_DEMAND, high.status)
        assertTrue(high.evidenceSummary.contains("60 sold / 24h"))
    }

    // Acceptance 3: Batch yield=2 compares both outputs against 1 batch of materials;
    // owned materials reduce cash outlay without inflating economic margin, accounting for AH fee.
    @Test
    fun craftBatchYieldTwoAndOwnedMaterialsReduceCashOutlayWithoutInflatingMargin() {
        val spec = GoldCraftSpec(
            finishedItemId = 99010,
            name = "Batch Elixir",
            profession = "Alchemy",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            reagents = listOf(99011 to 3), // 3 x 50c = 150c total material value
            confirmedOutputQuantity = 2,   // yields 2 x 100c = 200c gross -> 5% AH fee (10c) -> 190c net proceeds
            ahFeeRate = 0.05
        )
        val market = mapOf(
            99010 to verifiedQuote(99010, "Batch Elixir", 100L),
            99011 to verifiedQuote(99011, "Batch Herb", 50L)
        )
        val noOwnedProfile = CharacterProfessionProfile(
            characterId = "char_mage",
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = emptyMap()
        )
        val ownedTwoProfile = noOwnedProfile.copy(ownedMaterials = mapOf(99011 to 2))

        val withoutOwned = MakeGoldEngine.evaluateCrafts(mageHero(), noOwnedProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        val withOwned = MakeGoldEngine.evaluateCrafts(mageHero(), ownedTwoProfile, market, WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()

        // Gross = 200c, 5% AH fee = 10c, net proceeds = 190c, full material cost = 150c -> economic margin = +40c in BOTH cases
        assertEquals(200L, withoutOwned.grossProceedsCopper)
        assertEquals(10L, withoutOwned.ahFeeCopper)
        assertEquals(190L, withoutOwned.estimatedNetProceedsCopper)
        assertEquals(150L, withoutOwned.fullMaterialCostCopper)
        assertEquals(150L, withoutOwned.cashOutlayNowCopper)
        assertEquals(40L, withoutOwned.estimatedEconomicMarginCopper)

        // A positive legacy count marks the herb as available for one hypothetical batch.
        assertEquals(0L, withOwned.cashOutlayNowCopper)
        assertEquals(48L, withOwned.markedGain)
        assertEquals(150L, withOwned.fullMaterialCostCopper)
        assertEquals(40L, withOwned.estimatedEconomicMarginCopper)
        // Selling the materials nets 142c after the same assumed auction fee.
        val staleMarket = market + (99011 to market.getValue(99011).copy(isStale = true))
        val stale = MakeGoldEngine.evaluateCrafts(mageHero(), ownedTwoProfile, staleMarket,
            WowRegion.EU, WowRuleset.PvP, listOf(spec)).single()
        assertEquals(null, stale.markedGain)
    }

    @Test
    fun markedHerbComparisonIncludesPurchasedVialAndBothAuctionFees() {
        val spec = GoldCraftSpec(99010, "Test elixir", "Alchemy", 50, true,
            reagents = listOf(99011 to 2, 3371 to 1), confirmedOutputQuantity = 1)
        val market = mapOf(99010 to verifiedQuote(99010, "Elixir", 100),
            99011 to verifiedQuote(99011, "Herb", 40))
        val profile = CharacterProfessionProfile("char_mage",
            listOf(CharacterProfessionEntry("Alchemy", 50)), ownedMaterials = mapOf(99011 to 1))
        val craft = MakeGoldEngine.evaluateCrafts(mageHero(), profile, market, WowRegion.EU,
            WowRuleset.PvP, listOf(spec)).single()
        assertEquals(OpportunityReadiness.READY_NOW, craft.readiness)
        assertEquals(11L, craft.estimatedEconomicMarginCopper)
        assertEquals(15L, craft.markedGain)
        assertEquals("Vendor", craft.reagents.last().buySource)
    }

    // Acceptance 4: End-to-end sourced farm card for Elemental Earth (7067), ruleset isolation,
    // separation of drop chance / EU Normal price / demand, and offline pinned plan + cached drop persistence.
    @Test
    fun elementalEarthEndToEndSourcedFarmRulesetIsolationAndOfflineCaching() {
        MakeGoldEngine.clearForeverDropRatesForTest()
        // 1) When AH provider is down (emptyMap) and drop-rate TSV is absent, Elemental Earth still provides actionable location & link
        val offlineFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val earthOffline = offlineFarms.first { it.spec.primaryItemId == 7067 }
        assertEquals("Elemental Earth", earthOffline.spec.primaryItemName)
        assertEquals("Rock Elemental / Rumbling Exile", earthOffline.dropObservation.sourceName)
        assertEquals(FarmSourceKind.CREATURE_DROP, earthOffline.spec.sourceKind)
        assertEquals("Badlands / Arathi Highlands", earthOffline.dropObservation.zone)
        assertEquals("WoW: Forever", earthOffline.dropObservation.gameVersionLabel)
        assertEquals(DropRateBasis.FOREVER_UNKNOWN, earthOffline.dropObservation.basis)
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropChanceSummary(earthOffline.dropObservation))
        assertEquals("https://www.wowhead.com/forever/item=7067#dropped-by", earthOffline.dropObservation.sourceReferenceUrl)
        assertNull(earthOffline.verifiedUnitBuyoutCopper)
        assertEquals("EU Normal price unavailable", earthOffline.priceStatusLabel)
        assertEquals(DemandStatus.DEMAND_UNKNOWN, earthOffline.demand.status)

        // 2) Verified EU Normal quote populates ONLY Auction Price (never substitutes another ruleset or gold/hr)
        val euNormalQuote = verifiedQuote(
            itemId = 7067,
            name = "Elemental Earth",
            unitBuyoutCopper = 42_000L,
            quantity = 18,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val euNormalFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = mapOf(7067 to euNormalQuote),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val earthEuNormal = euNormalFarms.first { it.spec.primaryItemId == 7067 }
        assertEquals(42_000L, earthEuNormal.verifiedUnitBuyoutCopper)
        assertTrue(earthEuNormal.priceStatusLabel.contains("Current EU Normal:"))
        assertEquals(DropRateBasis.FOREVER_UNKNOWN, earthEuNormal.dropObservation.basis)

        // Switching to EU PvP -> EU Normal quote MUST NOT leak into EU PvP
        val euPvpFarms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = mapOf(7067 to euNormalQuote),
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP
        )
        val earthEuPvp = euPvpFarms.first { it.spec.primaryItemId == 7067 }
        assertNull(earthEuPvp.verifiedUnitBuyoutCopper)
        assertEquals("EU PvP price unavailable", earthEuPvp.priceStatusLabel)

        // 3) Classic Era fallback rows are explicitly labeled and excluded from Forever-based drop-rate rankings
        val classicEraFallback = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_felwood_satyrs",
            itemId = 14256,
            sourceName = "Jadefire Satyr",
            zone = "Felwood",
            rawVersionOrRowLabel = "Jadefire Satyr (Classic Era)",
            rawDropChancePct = 14.2,
            rawSampleSize = 4820,
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=14256#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        val classicEarthFallback = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_badlands_earth",
            itemId = 7067,
            sourceName = "Rock Elemental",
            zone = "Badlands",
            rawVersionOrRowLabel = "Rock Elemental (Classic Era)",
            rawDropChancePct = 18.0,
            rawSampleSize = 9000,
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        val foreverObserved = MakeGoldEngine.classifyDropObservation(
            farmId = "farm_badlands_earth",
            itemId = 7067,
            sourceName = "Rock Elemental",
            zone = "Badlands",
            rawVersionOrRowLabel = "WoW: Forever",
            rawDropChancePct = 9.5,
            rawSampleSize = 640,
            sourceReferenceName = "Verified Forever Dataset",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by",
            cachedAtEpochMs = 1_700_000_000_000L
        )
        assertEquals(DropRateBasis.CLASSIC_ERA_FALLBACK, classicEraFallback.basis)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, foreverObserved.basis)
        assertEquals("~14.2% Classic est.", MakeGoldEngine.formatDropChanceSummary(classicEraFallback))
        assertEquals("~9.5% drop (640 kills)", MakeGoldEngine.formatDropChanceSummary(foreverObserved))
        assertEquals("~9.5% Forever drop", MakeGoldEngine.formatDropRateBadge(foreverObserved))

        val preferred = MakeGoldEngine.selectPreferredDropObservation(
            spec = earthOffline.spec,
            candidates = listOf(classicEarthFallback, foreverObserved)
        )
        assertEquals(DropRateBasis.FOREVER_OBSERVED, preferred.basis)

        val evaluatedMixed = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            cachedDropObservations = mapOf(
                "farm_felwood_satyrs" to classicEraFallback,
                "farm_badlands_earth" to foreverObserved
            )
        )
        val rankedByForever = MakeGoldEngine.sortFarmOpportunities(evaluatedMixed, MakeGoldSort.FOREVER_DROP_RATE)
        // Even though Classic Era fallback has 14.2% > 9.5%, Forever-observed (9.5%) MUST rank first!
        assertEquals("farm_badlands_earth", rankedByForever.first().spec.farmId)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, rankedByForever.first().dropObservation.basis)

        // 4) Verified drop observation cache & pinned plan persist offline across simulated restart
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_pin_and_drop_cache_${System.nanoTime()}"
        val storeBefore = SharedPreferencesPersonalStore(ctx, prefsName)
        storeBefore.saveFarmDropObservations(listOf(foreverObserved))
        storeBefore.pinGoldPlan(
            PinnedGoldPlan(
                id = "farm_badlands_earth_EU_Normal",
                characterId = "char_war",
                characterName = "Marublade",
                kind = GoldPlanKind.FARM,
                title = "Elemental Earth",
                subtitle = "Rock Elemental / Rumbling Exile · Badlands / Arathi Highlands",
                targetItemId = 7067,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "Rock Elemental · 9.5% (n=640) · EU Normal price unavailable",
                calculationBreakdown = earthOffline.calculationSummary,
                sourceLabel = "Wowhead Forever",
                observedAtEpochMs = 1_700_000_000_000L,
                pinnedAtEpochMs = 1_700_000_001_000L
            )
        )
        val storeAfterRestart = SharedPreferencesPersonalStore(ctx, prefsName)
        assertEquals(1, storeAfterRestart.state.value.pinnedPlans.size)
        val restoredDrop = storeAfterRestart.state.value.cachedFarmDrops["farm_badlands_earth"]
        assertNotNull(restoredDrop)
        assertEquals(DropRateBasis.FOREVER_OBSERVED, restoredDrop?.basis)
        assertEquals(9.5, restoredDrop?.dropChancePct ?: 0.0, 0.001)
        assertEquals(640, restoredDrop?.sampleSize)
    }

    @Test
    fun makeGoldFarmingUiRemovesManualLogRunAndDisplaysSourcedElementalEarthCardWhenAhDown() {
        val farms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = warriorHero(),
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.FARM),
            farmGoldOpportunities = farms
        )

        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Manual "Log run" and duration chips (15m/30m/60m) must be gone
        assertTrue(composeRule.onAllNodesWithText("Log run", ignoreCase = true).fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithTag("session_chip_30").fetchSemanticsNodes().isEmpty())

        // Sourced Elemental Earth card is immediately usable even when AH provider is down
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("farm_badlands_earth")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("farm_card_farm_badlands_earth").assertIsDisplayed()
        composeRule.onNodeWithText("Elemental Earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Zone: Badlands / Arathi Highlands", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("farm_drop_rate_farm_badlands_earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("farm_price_farm_badlands_earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("farm_demand_farm_badlands_earth", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("view_drop_table_farm_badlands_earth").assertExists()
    }

    // Acceptance 5: Upgrading from a version with legacy Discord SharedPreferences keys preserves
    // appearance settings, character professions, farm logs, and pinned plans with zero data loss.
    @Test
    fun legacyDiscordPrefsIgnoredWithoutLosingUserDataOnUpgrade() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_upgrade_no_discord_${System.nanoTime()}"
        val rawPrefs = ctx.getSharedPreferences(prefsName, android.content.Context.MODE_PRIVATE)

        // Seed store with real user data + legacy Discord shortcut keys from an earlier build
        val storeBefore = SharedPreferencesPersonalStore(rawPrefs)
        storeBefore.updateAppearance {
            it.copy(useClassColor = true, matchMaruClassLook = true, darkTheme = false)
        }
        storeBefore.saveProfessionProfile(
            CharacterProfessionProfile(
                characterId = "char_war",
                professions = listOf(CharacterProfessionEntry("Mining", 300), CharacterProfessionEntry("Blacksmithing", 285)),
                knownRecipeIds = setOf(18262),
                ownedMaterials = mapOf(12359 to 14)
            )
        )
        storeBefore.addFarmRunLog(
            FarmRunLog("run_1", "farm_epl_mining", "char_war", 30, mapOf(12359 to 8), 1_700_000_000_000L)
        )
        storeBefore.pinGoldPlan(
            PinnedGoldPlan(
                id = "plan_upgrade_1",
                characterId = "char_war",
                characterName = "Marublade",
                kind = GoldPlanKind.FARM,
                title = "Rich Thorium Route",
                subtitle = "Eastern Plaguelands",
                targetItemId = 12359,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                summaryLine = "Asking 2g",
                calculationBreakdown = "Observed",
                sourceLabel = "Test",
                observedAtEpochMs = 1_700_000_000_000L,
                pinnedAtEpochMs = 1_700_000_001_000L
            )
        )
        rawPrefs.edit()
            .putBoolean("discord_chat_enabled", true)
            .putString("discord_channel_url", "https://discord.com/channels/123456789012345678/987654321098765432")
            .putString("discord_channel_label", "#raiding")
            .putString("discord_server_id", "123456789012345678")
            .putString("discord_channel_id", "987654321098765432")
            .commit()

        // Reopen store after upgrade (Discord removed) -> all user data survives intact
        val storeAfterUpgrade = SharedPreferencesPersonalStore(rawPrefs)
        val loaded = storeAfterUpgrade.state.value
        assertTrue(loaded.appearance.useClassColor)
        assertTrue(loaded.appearance.matchMaruClassLook)
        assertFalse(loaded.appearance.darkTheme)
        assertEquals(300, loaded.professionProfiles["char_war"]?.skillFor("Mining"))
        assertEquals(setOf(18262), loaded.professionProfiles["char_war"]?.knownRecipeIds)
        assertEquals(14, loaded.professionProfiles["char_war"]?.ownedMaterials?.get(12359))
        assertEquals(1, loaded.farmRunLogs.size)
        assertEquals(1, loaded.pinnedPlans.size)
        assertEquals("plan_upgrade_1", loaded.pinnedPlans.first().id)
    }

    // Acceptance 6 & 7: Independent Appearance toggles, Warrior -> Mage artwork swap, Merchant scene preservation,
    // Light & Dark mode class colors, fallback when class lacks art or no character, and persistence after restart.
    @Test
    fun appearanceSwitchesAreIndependentPersistAcrossRestartSupportLightDarkAndFallback() {
        val defaultDark = buildMaruColorScheme(darkTheme = true, useClassColor = false, activeClass = WowClass.WARRIOR)
        val defaultLight = buildMaruColorScheme(darkTheme = false, useClassColor = false, activeClass = WowClass.WARRIOR)

        // 1) Only class artwork enabled -> Warrior to Mage changes actual drawable (both Portrait & Merchant), UI accent unchanged
        val warArt = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.WARRIOR, matchClassLook = true)
        val mageArt = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.MAGE, matchClassLook = true)
        val warMerchant = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.WARRIOR, matchClassLook = true)
        val mageMerchant = MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.MAGE, matchClassLook = true)
        val origAvatar = MaruMascotResolver.originalDrawableRes(MaruMascotScene.AVATAR)
        val origMerchant = MaruMascotResolver.originalDrawableRes(MaruMascotScene.MERCHANT)

        assertNotEquals(origAvatar, warArt)
        assertNotEquals(origAvatar, mageArt)
        assertNotEquals(warArt, mageArt)
        assertNotEquals(origMerchant, warMerchant)
        assertNotEquals(origMerchant, mageMerchant)
        assertNotEquals(warMerchant, mageMerchant)
        assertEquals(defaultDark.primary, buildMaruColorScheme(true, useClassColor = false, activeClass = WowClass.MAGE).primary)

        // 2) Only class colors enabled -> UI accent changes for Warrior vs Mage in BOTH dark & light mode, Maru stays original
        val warDark = buildMaruColorScheme(darkTheme = true, useClassColor = true, activeClass = WowClass.WARRIOR)
        val mageDark = buildMaruColorScheme(darkTheme = true, useClassColor = true, activeClass = WowClass.MAGE)
        val warLight = buildMaruColorScheme(darkTheme = false, useClassColor = true, activeClass = WowClass.WARRIOR)
        val mageLight = buildMaruColorScheme(darkTheme = false, useClassColor = true, activeClass = WowClass.MAGE)

        assertNotEquals(defaultDark.primary, mageDark.primary)
        assertNotEquals(warDark.primary, mageDark.primary)
        assertNotEquals(defaultLight.primary, mageLight.primary)
        assertNotEquals(warLight.primary, mageLight.primary)
        // Semantic error color is preserved untouched!
        assertEquals(defaultDark.error, mageDark.error)
        assertEquals(defaultLight.error, mageLight.error)
        // Original Maru stays unchanged when matchClassLook = false
        assertEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.MAGE, matchClassLook = false))

        // 3) Fallback when no active character OR class lacks finished artwork (e.g. Priest, Druid)
        assertEquals(defaultDark.primary, buildMaruColorScheme(true, useClassColor = true, activeClass = null).primary)
        assertEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, null, matchClassLook = true))
        assertNotEquals(origAvatar, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, WowClass.PRIEST, matchClassLook = true))
        assertNotEquals(origMerchant, MaruMascotResolver.resolveDrawableRes(MaruMascotScene.MERCHANT, WowClass.ROGUE, matchClassLook = true))

        // 4) Persistence after restart via SharedPreferencesPersonalStore
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_appearance_restart_${System.nanoTime()}"
        val before = SharedPreferencesPersonalStore(ctx, prefsName)
        assertFalse(before.state.value.appearance.useClassColor)
        assertFalse(before.state.value.appearance.matchMaruClassLook)
        assertTrue(before.state.value.appearance.darkTheme)

        before.updateAppearance { it.copy(useClassColor = true, matchMaruClassLook = true, darkTheme = false) }
        val after = SharedPreferencesPersonalStore(ctx, prefsName)
        assertTrue(after.state.value.appearance.useClassColor)
        assertTrue(after.state.value.appearance.matchMaruClassLook)
        assertFalse(after.state.value.appearance.darkTheme)
    }

    @Test
    fun `multi-profession TSV catalog resolves standard Classic reagents and merges with Alchemy and Cooking`() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.loadTsvRecipesFromLines(lines)
        }
        assertTrue(MakeGoldEngine.isTsvCatalogLoaded())

        // Runecloth (14047) -> Tailoring / Engineering / First Aid
        val runeclothRecipes = MakeGoldEngine.recipesForReagent(14047)
        assertTrue("Expected Runecloth recipes", runeclothRecipes.isNotEmpty())
        assertTrue(runeclothRecipes.any { it.profession == "Tailoring" })

        // Thorium Bar (12359) -> Blacksmithing / Engineering / Alchemy
        val thoriumRecipes = MakeGoldEngine.recipesForReagent(12359)
        assertTrue("Expected Thorium Bar recipes", thoriumRecipes.isNotEmpty())
        assertTrue(thoriumRecipes.any { it.profession == "Blacksmithing" })

        // Illusion Dust (16204) -> Enchanting
        val illusionDustRecipes = MakeGoldEngine.recipesForReagent(16204)
        assertTrue("Expected Illusion Dust recipes", illusionDustRecipes.isNotEmpty())
        assertTrue(illusionDustRecipes.any { it.profession == "Enchanting" })

        // Rugged Leather (8170) -> Leatherworking
        val ruggedLeatherRecipes = MakeGoldEngine.recipesForReagent(8170)
        assertTrue("Expected Rugged Leather recipes", ruggedLeatherRecipes.isNotEmpty())
        assertTrue(ruggedLeatherRecipes.any { it.profession == "Leatherworking" })

        // Stonescale Eel (13422) -> Alchemy (Stonescale Oil)
        val stonescaleRecipes = MakeGoldEngine.recipesForReagent(13422)
        assertTrue("Expected Stonescale Eel recipes", stonescaleRecipes.any { it.finishedItemId == 13423 })
    }

    @Test
    fun `wowhead tooltip fallback parses Reagent for links and persists negative cache`() {
        val positiveJson = """
            {
              "name": "Mystery Reagent",
              "tooltip": "<table><tr><td>Reagent for: <a href=\"/classic/item=12360/arcanite-bar\">Arcanite Bar</a></td></tr></table>"
            }
        """.trimIndent()
        val parsed = com.example.data.WowheadReagentLookupClient.parseTooltipResponse(99901, positiveJson, nowMs = 1000L)
        assertNotNull(parsed)
        assertEquals("Mystery Reagent", parsed!!.itemName)
        assertEquals(1, parsed.recipes.size)
        assertEquals(12360, parsed.recipes.first().craftedItemId)
        assertEquals("Arcanite Bar", parsed.recipes.first().craftedName)

        val negativeJson = """{"name": "Hearthstone", "tooltip": "<table><tr><td>Binds when picked up</td></tr></table>"}"""
        val negativeParsed = com.example.data.WowheadReagentLookupClient.parseTooltipResponse(6948, negativeJson, nowMs = 2000L)
        assertNotNull(negativeParsed)
        assertTrue(negativeParsed!!.recipes.isEmpty())

        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val prefsName = "maru_test_wowhead_cache_${System.nanoTime()}"
        val store = SharedPreferencesPersonalStore(ctx, prefsName)
        store.saveWowheadReagentLookups(mapOf(99901 to parsed, 6948 to negativeParsed))

        val reloaded = SharedPreferencesPersonalStore(ctx, prefsName)
        assertEquals(1, reloaded.state.value.wowheadReagentLookups[99901]?.recipes?.size)
        assertTrue(reloaded.state.value.wowheadReagentLookups[6948]?.recipes?.isEmpty() == true)
        assertEquals(2000L, reloaded.state.value.wowheadReagentLookups[6948]?.checkedAtEpochMs)
    }

    @Test
    fun `materialStatusLabel distinguishes Needs AH quote from No crafting recipe`() {
        val stonescaleSpec = GoldCraftSpec(
            finishedItemId = 13423,
            name = "Stonescale Oil",
            profession = "Alchemy",
            requiredSkill = 250,
            reagents = listOf(13422 to 1, 3372 to 1),
            confirmedOutputQuantity = 2
        )
        val unpricedOpp = MakeGoldEngine.evaluateCrafts(
            character = warriorHero(),
            profile = CharacterProfessionProfile("char_war", listOf(CharacterProfessionEntry("Alchemy", 300)), ownedMaterials = mapOf(13422 to 1)),
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            specs = listOf(stonescaleSpec)
        ).first()

        val needsQuote = com.example.ui.screens.MaterialDecision(
            id = 13422,
            name = "Stonescale Eel",
            recipes = listOf(unpricedOpp),
            best = unpricedOpp,
            verdict = com.example.ui.screens.MaterialVerdict.UNKNOWN,
            unpriced = emptyList()
        )
        assertEquals(
            "Stonescale Oil · Needs AH quote",
            com.example.ui.screens.materialStatusLabel(needsQuote, showVerdict = false)
        )

        val noRecipe = com.example.ui.screens.MaterialDecision(
            id = 6948,
            name = "Hearthstone",
            recipes = emptyList(),
            best = null,
            verdict = com.example.ui.screens.MaterialVerdict.UNKNOWN,
            unpriced = emptyList()
        )
        assertEquals(
            "No crafting recipe",
            com.example.ui.screens.materialStatusLabel(noRecipe, showVerdict = false)
        )
    }

    @Test
    fun foreverDropRatesTsvLoadsRealDropDataAndFormatsAllThreeStates() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        ctx.assets.open("forever_drop_rates.tsv").bufferedReader().useLines { lines ->
            MakeGoldEngine.loadForeverDropRatesFromLines(lines)
        }
        assertTrue(MakeGoldEngine.isForeverDropRatesLoaded())

        val farms = MakeGoldEngine.evaluateFarms(
            character = warriorHero(),
            profile = null,
            marketMap = emptyMap(),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal
        )
        val orb = farms.first { it.spec.primaryItemId == 12811 }
        assertTrue("Expected Righteous Orb to resolve crowdsourced Forever drop data", orb.isForeverVerified)
        assertNotNull(orb.dropChancePct)
        assertTrue((orb.dropChancePct ?: 0.0) > 0.0)
        assertTrue((orb.sampleKills ?: 0) > 0)
        assertTrue(MakeGoldEngine.formatDropChanceSummary(orb.dropObservation).contains("kills)"))
        assertTrue(MakeGoldEngine.formatDropRateBadge(orb.dropObservation).endsWith("Forever drop"))

        val earth = farms.first { it.spec.primaryItemId == 7067 }
        assertTrue("Expected Elemental Earth to resolve crowdsourced Forever drop data", earth.isForeverVerified)
        assertTrue((earth.sampleKills ?: 0) > 0)

        val arcaneCrystal = farms.first { it.spec.primaryItemId == 12363 }
        assertEquals(DropRateBasis.CLASSIC_ERA_FALLBACK, arcaneCrystal.dropObservation.basis)
        assertFalse(arcaneCrystal.isForeverVerified)
        assertTrue(MakeGoldEngine.formatDropChanceSummary(arcaneCrystal.dropObservation).endsWith("Classic est."))

        // Verify exact copy for all three formatting states
        val foreverSample = FarmDropObservation(
            farmId = "farm_sample_forever",
            itemId = 12811,
            sourceName = "Crimson Conjuror",
            zone = "Stratholme Live",
            basis = DropRateBasis.FOREVER_OBSERVED,
            dropChancePct = 4.2,
            sampleSize = 1420,
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=12811#dropped-by"
        )
        assertEquals("~4.2% drop (1,420 kills)", MakeGoldEngine.formatDropChanceSummary(foreverSample))
        assertEquals("~4.2% Forever drop", MakeGoldEngine.formatDropRateBadge(foreverSample))

        val classicSample = foreverSample.copy(
            basis = DropRateBasis.CLASSIC_ERA_FALLBACK,
            dropChancePct = 3.5,
            sampleSize = null
        )
        assertEquals("~3.5% Classic est.", MakeGoldEngine.formatDropChanceSummary(classicSample))
        assertEquals("~3.5% Classic est.", MakeGoldEngine.formatDropRateBadge(classicSample))

        val unknownSample = foreverSample.copy(
            basis = DropRateBasis.FOREVER_UNKNOWN,
            dropChancePct = null,
            sampleSize = null
        )
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropChanceSummary(unknownSample))
        assertEquals("Drop rate unrecorded", MakeGoldEngine.formatDropRateBadge(unknownSample))

        // Render Farm tab UI and verify badge + attribution footer
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = warriorHero(),
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.FARM),
            farmGoldOpportunities = listOf(orb, arcaneCrystal)
        )
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("farm_strat_orbs")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("farm_drop_badge_farm_strat_orbs", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("farm_drop_data_attribution")
        composeRule.waitForIdle()
        composeRule.onNodeWithText(MakeGoldEngine.DROP_DATA_ATTRIBUTION, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun myMaterials_compactImportBankAction_opensDialogWithBothImportOptions() {
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            activeCharacter = warriorHero(),
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS)
        )
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Verify compact action row and empty state line exist
        composeRule.onNodeWithText("Import bank").assertIsDisplayed()
        composeRule.onNodeWithText("Export bags & bank with /marubank").assertIsDisplayed()

        // Tap Import bank to open dialog
        composeRule.onNodeWithText("Import bank").performClick()
        composeRule.waitForIdle()

        // Verify dialog offers both actions
        composeRule.onNodeWithText("Scan bank QR").assertIsDisplayed()
        composeRule.onNodeWithText("Read QR from photo").assertIsDisplayed()
    }

    @Test
    fun settings_manageGuilds_displaysFollowedGuildsAndAddAnotherGuild() {
        val followed = FollowedGuildRecord(
            guildKey = "eu_ironbound-vanguard",
            slug = "ironbound-vanguard",
            name = "Ironbound Vanguard",
            region = WowRegion.EU,
            guildUrl = "https://armory.turtle-wow.org/guild/ironbound-vanguard",
            followedAtEpochMs = 1700000000000L
        )
        var searchedQuery: String? = null
        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = com.example.domain.AppearanceSettings(),
                    activeClass = null,
                    activeCharacterName = "Krom",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    followedGuilds = listOf(followed),
                    activeGuildKey = followed.guildKey,
                    onSearchGuilds = { _, query -> searchedQuery = query }
                )
            }
        }
        composeRule.waitForIdle()

        // Verify Manage Guilds header and followed guild item with active badge
        composeRule.onNodeWithTag("settings_manage_guilds_header", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings_guild_item_ironbound-vanguard", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings_active_guild_badge", useUnmergedTree = true).assertExists()

        // Verify "Add another guild" action
        composeRule.onNodeWithTag("settings_add_another_guild_btn").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_add_another_guild_btn").performClick()
        composeRule.waitForIdle()

        // Verify search input and search button are now revealed
        composeRule.onNodeWithTag("settings_guild_search_input", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_guild_search_btn", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }
}



