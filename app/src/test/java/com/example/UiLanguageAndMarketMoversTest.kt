package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import com.example.data.FollowedGuildRecord
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanningRole
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftReagentBreakdown
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.DropRateBasis
import com.example.domain.FarmDropObservation
import com.example.domain.FarmGoldOpportunity
import com.example.domain.FarmSourceKind
import com.example.domain.ForeverCharacter
import com.example.domain.GoldCraftSpec
import com.example.domain.GoldFarmSpec
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.RecipeStatus
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.computeMarketMovers
import com.example.domain.deriveCraftRecipeStatus
import com.example.domain.deriveFarmRecipeStatus
import com.example.domain.deriveRecipeStatus
import com.example.domain.formatCompactAge
import com.example.ui.MaruUiState
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class UiLanguageAndMarketMoversTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun deriveRecipeStatus_distinguishesLearnedUnlearnedAndSkillRequired() {
        assertEquals(
            RecipeStatus.Learned,
            deriveRecipeStatus(isKnown = true, requiredSkill = 275, currentSkill = 200, hasProfession = true)
        )
        assertEquals(
            RecipeStatus.Unlearned,
            deriveRecipeStatus(isKnown = false, requiredSkill = 275, currentSkill = 300, hasProfession = true)
        )
        assertEquals(
            RecipeStatus.SkillRequired(275),
            deriveRecipeStatus(isKnown = false, requiredSkill = 275, currentSkill = 240, hasProfession = true)
        )
        assertEquals(
            RecipeStatus.SkillRequired(300),
            deriveRecipeStatus(isKnown = false, requiredSkill = 300, currentSkill = null, hasProfession = false)
        )
    }

    @Test
    fun deriveFarmAndCraftRecipeStatus_respectProfessionSkillAndKnownState() {
        val profile = CharacterProfessionProfile(
            characterId = "hero-1",
            professions = listOf(
                CharacterProfessionEntry("Alchemy", 260),
                CharacterProfessionEntry("Herbalism", 250)
            )
        )
        val skillGatedCraft = CraftGoldOpportunity(
            spec = GoldCraftSpec(
                finishedItemId = 13444,
                name = "Major Mana Potion",
                profession = "Alchemy",
                requiredSkill = 295,
                reagents = emptyList(),
                confirmedOutputQuantity = 1
            ),
            readiness = OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL,
            readinessReason = "Needs Alchemy 295",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "Moderate"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 40_000L,
            grossProceedsCopper = 40_000L,
            ahFeeCopper = 2_000L,
            estimatedNetProceedsCopper = 38_000L,
            fullMaterialCostCopper = 20_000L,
            cashOutlayNowCopper = 20_000L,
            estimatedEconomicMarginCopper = 18_000L,
            priceBasisLabel = "Current buyout",
            pricingStatusNote = null,
            reagents = emptyList(),
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1_000_000L,
            isStale = false,
            listingCount = 12,
            calculationSummary = "",
            isRecipeConfirmedKnown = false,
            isScannedUnlearned = true
        )
        assertEquals(
            RecipeStatus.SkillRequired(295),
            deriveCraftRecipeStatus(skillGatedCraft, profile)
        )

        val unlearnedFarm = FarmGoldOpportunity(
            spec = GoldFarmSpec(
                farmId = "farm_silversage",
                title = "Mountain Silversage",
                primaryItemId = 13465,
                primaryItemName = "Mountain Silversage",
                sourceName = "Mountain Silversage Node",
                sourceKind = FarmSourceKind.HERBALISM_NODE,
                location = "Winterspring",
                minLevel = 55,
                requiredProfession = "Herbalism",
                requiredSkill = 280,
                isGathering = true,
                trackedDropIds = listOf(13465),
                notes = ""
            ),
            dropObservation = FarmDropObservation(
                farmId = "farm_silversage",
                itemId = 13465,
                sourceName = "Mountain Silversage Node",
                zone = "Winterspring",
                basis = DropRateBasis.CLASSIC_ERA_FALLBACK,
                dropChancePct = 100.0,
                sourceReferenceUrl = "https://www.wowhead.com/forever/item=13465#gathered-from-object"
            ),
            readiness = OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL,
            readinessReason = "Needs Herbalism 280",
            fitReason = "",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "High"),
            verifiedUnitBuyoutCopper = 15_000L,
            staleUnitBuyoutCopper = null,
            priceStatusLabel = "Current buyout",
            listingCount = 18,
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1_000_000L,
            isStale = false,
            calculationSummary = ""
        )
        assertEquals(
            RecipeStatus.SkillRequired(280),
            deriveFarmRecipeStatus(unlearnedFarm, profile)
        )
    }

    @Test
    fun computeMarketMovers_ranksTop3WinnersAndLosersAndFiltersNoise() {
        val now = 1_750_000_000_000L
        val items = listOf(
            // Valid winners (listedCount >= 2, avg7d >= 50c)
            marketSnapshot(1, "Black Lotus", buyout = 550_000L, avg7d = 400_000L, qty = 5, now = now),       // +37.5%
            marketSnapshot(2, "Plaguebloom", buyout = 26_000L, avg7d = 20_000L, qty = 18, now = now),        // +30.0%
            marketSnapshot(3, "Dreamfoil", buyout = 11_500L, avg7d = 10_000L, qty = 42, now = now),          // +15.0%
            marketSnapshot(4, "Sungrass", buyout = 5_200L, avg7d = 5_000L, qty = 20, now = now),             // +4.0% (4th, excluded)
            // Valid losers
            marketSnapshot(5, "Golden Sansam", buyout = 4_000L, avg7d = 8_000L, qty = 14, now = now),        // -50.0%
            marketSnapshot(6, "Mountain Silversage", buyout = 14_000L, avg7d = 20_000L, qty = 9, now = now), // -30.0%
            marketSnapshot(7, "Gromsblood", buyout = 8_000L, avg7d = 10_000L, qty = 6, now = now),           // -20.0%
            marketSnapshot(8, "Fadeleaf", buyout = 4_500L, avg7d = 5_000L, qty = 10, now = now),             // -10.0% (4th, excluded)
            // Noise: single listing (qty = 1) must be excluded even with +200% spike
            marketSnapshot(9, "Single Listing Spike", buyout = 300_000L, avg7d = 100_000L, qty = 1, now = now),
            // Noise: 7d avg < 50c must be excluded even with +500% spike
            marketSnapshot(10, "Dust Value Herb", buyout = 240L, avg7d = 40L, qty = 25, now = now),
            // Noise: stale quote excluded
            marketSnapshot(11, "Stale Item", buyout = 500_000L, avg7d = 100_000L, qty = 10, now = now, isStale = true),
            // Noise: bid-only listing excluded
            marketSnapshot(12, "Bid Only Item", buyout = 500_000L, avg7d = 100_000L, qty = 10, now = now, bidOnly = true)
        )

        val movers = computeMarketMovers(items)
        assertEquals(listOf(1, 2, 3), movers.winners.map { it.itemId })
        assertEquals(listOf(5, 6, 7), movers.losers.map { it.itemId })
        assertTrue(movers.winners.first().pctVsAvg > 37.0)
        assertTrue(movers.losers.first().pctVsAvg < -49.0)
    }

    @Test
    fun formatCompactAge_formatsMinutesHoursAndDays() {
        val now = 1_750_000_000_000L
        assertEquals("now", formatCompactAge(now - 20_000L, now))
        assertEquals("24m", formatCompactAge(now - 24 * 60_000L, now))
        assertEquals("3h", formatCompactAge(now - 3 * 3_600_000L, now))
        assertEquals("2d", formatCompactAge(now - 2 * 86_400_000L, now))
    }

    @Test
    fun auctionsScreen_displaysMarketMoversAndTapPopulatesSearch() {
        val now = System.currentTimeMillis()
        val market = mapOf(
            13468 to marketSnapshot(13468, "Black Lotus", buyout = 600_000L, avg7d = 400_000L, qty = 5, now = now),
            13465 to marketSnapshot(13465, "Mountain Silversage", buyout = 12_000L, avg7d = 20_000L, qty = 12, now = now)
        )
        val uiState = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItems = market,
            // Movers need a 7-day average, which only AHledger reports.
            marketSourceId = com.example.domain.MarketPriceSourceId.AHLEDGER
        )

        composeRule.setContent {
            MaruTheme {
                AuctionsScreen(
                    uiState = uiState,
                    onRefreshMarket = {},
                    onInspectMarketItem = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_movers_card").assertIsDisplayed()
        composeRule.onNodeWithTag("market_mover_13468").assertIsDisplayed()
        composeRule.onNodeWithTag("market_mover_13465").assertIsDisplayed()

        // Tap a mover -> populates search bar with that item's name
        composeRule.onNodeWithTag("market_mover_13468").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("market_search_input").assertTextContains("Black Lotus")
    }

    @Test
    fun guildScreen_rendersMilestoneTrophyRoleAndRankAndPresenceIcons() {
        val now = System.currentTimeMillis()
        val gm = GuildRosterMemberSnapshot(
            characterSlug = "warchief",
            name = "Warchief",
            level = 60,
            wowClass = WowClass.WARRIOR,
            rankId = 0,
            rankName = "Guild Master",
            rosterRoleRaw = "TANK",
            isOnline = true,
            zoneName = "Orgrimmar"
        )
        val offlineHealer = GuildRosterMemberSnapshot(
            characterSlug = "mendora",
            name = "Mendora",
            level = 58,
            wowClass = WowClass.PRIEST,
            rankId = 1,
            rankName = "Officer",
            rosterRoleRaw = "HEALER",
            isOnline = false,
            lastSeenEpochMs = now - 2 * 86_400_000L
        )
        val snap = GuildSnapshot(
            guildKey = "eu:forever:hearthbound",
            slug = "hearthbound",
            name = "Hearthbound",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(gm, offlineHealer),
            observedAtEpochMs = now - 60_000L,
            guildUrl = "https://worldofwarcraft.blizzard.com/en-gb/guild/eu/forever/hearthbound"
        )
        val milestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Mendora reached Lv 58",
            detail = "Priest · +1 level",
            characterSlug = "mendora",
            memberName = "Mendora",
            fromLevel = 57,
            toLevel = 58,
            detectedAtMillis = now - 10 * 60_000L
        )
        val followed = FollowedGuildRecord(
            guildKey = snap.guildKey,
            slug = snap.slug,
            name = snap.name,
            region = WowRegion.EU,
            guildUrl = snap.guildUrl,
            followedAtEpochMs = now - 86_400_000L,
            baseline = snap,
            latest = snap,
            syncCount = 2,
            lastMilestones = listOf(milestone),
            lastMilestonesObservedAtEpochMs = now - 10 * 60_000L,
            lastCheckedAtEpochMs = now - 60_000L
        )
        val uiState = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            followedGuilds = listOf(followed),
            selectedManualGuildKey = followed.guildKey
        )

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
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
                    nowMs = now
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_latest_level_up_trophy", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_controls")
        composeRule.onNodeWithTag("guild_role_filter_${GuildPlanningRole.TANK.name.lowercase()}").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("warchief")
        composeRule.onNodeWithTag("guild_member_rank_icon_warchief", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_member_online_warchief", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("mendora")
        composeRule.onNodeWithTag("guild_member_offline_mendora", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun makeGoldMaterials_showsFilterChipsAndFiltersUnlearned() {
        val now = System.currentTimeMillis()
        val hero = ForeverCharacter(
            id = "shaman-1",
            name = "Marushaman",
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 60,
            averageItemLevel = 60,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            ownedMaterials = mapOf(13463 to 10, 13465 to 10)
        )
        val market = mapOf(
            13463 to marketSnapshot(13463, "Dreamfoil", buyout = 10_000L, avg7d = 10_000L, qty = 20, now = now),
            13465 to marketSnapshot(13465, "Mountain Silversage", buyout = 15_000L, avg7d = 15_000L, qty = 20, now = now),
            13444 to marketSnapshot(13444, "Major Mana Potion", buyout = 60_000L, avg7d = 55_000L, qty = 15, now = now),
            13452 to marketSnapshot(13452, "Elixir of the Mongoose", buyout = 90_000L, avg7d = 85_000L, qty = 12, now = now)
        )
        val learnedCraft = CraftGoldOpportunity(
            spec = GoldCraftSpec(13444, "Major Mana Potion", "Alchemy", 295, false, null, listOf(13463 to 2), 1),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Learned",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "High"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 60_000L,
            grossProceedsCopper = 60_000L,
            ahFeeCopper = 3_000L,
            estimatedNetProceedsCopper = 57_000L,
            fullMaterialCostCopper = 20_000L,
            cashOutlayNowCopper = 0L,
            estimatedEconomicMarginCopper = 37_000L,
            priceBasisLabel = "Current buyout",
            pricingStatusNote = null,
            reagents = listOf(
                CraftReagentBreakdown(13463, "Dreamfoil", 2, 10, 0, 10_000L, 20_000L, 0L, null, "AH", auctionUnit = 10_000L)
            ),
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = now,
            isStale = false,
            listingCount = 15,
            calculationSummary = "",
            markedGain = 37_000L,
            isRecipeConfirmedKnown = true,
            isScannedUnlearned = false
        )
        val unlearnedCraft = CraftGoldOpportunity(
            spec = GoldCraftSpec(13452, "Elixir of the Mongoose", "Alchemy", 280, true, null, listOf(13465 to 2), 1),
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Unlearned",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "High"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 90_000L,
            grossProceedsCopper = 90_000L,
            ahFeeCopper = 4_500L,
            estimatedNetProceedsCopper = 85_500L,
            fullMaterialCostCopper = 30_000L,
            cashOutlayNowCopper = 0L,
            estimatedEconomicMarginCopper = 55_500L,
            priceBasisLabel = "Current buyout",
            pricingStatusNote = null,
            reagents = listOf(
                CraftReagentBreakdown(13465, "Mountain Silversage", 2, 10, 0, 15_000L, 30_000L, 0L, null, "AH", auctionUnit = 15_000L)
            ),
            sourceLabel = "AHledger",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = now,
            isStale = false,
            listingCount = 12,
            calculationSummary = "",
            markedGain = 55_500L,
            isRecipeConfirmedKnown = false,
            isScannedUnlearned = true
        )

        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            activeCharacter = hero,
            activeProfessionProfile = profile,
            marketItems = market,
            craftGoldOpportunities = listOf(learnedCraft, unlearnedCraft),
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
        composeRule.onNodeWithTag("material_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("material_filter_learned").assertIsDisplayed()
        composeRule.onNodeWithTag("material_filter_unlearned").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_13463")
        composeRule.onNodeWithTag("material_learned_badge_13463", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_13465")
        composeRule.onNodeWithTag("material_unlearned_badge_13465", useUnmergedTree = true).assertIsDisplayed()

        // Filter to Unlearned only -> Mountain Silversage remains, Dreamfoil is filtered out
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_actions")
        composeRule.onNodeWithTag("material_filter_unlearned").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_13465")
        composeRule.onNodeWithTag("material_row_13465").assertIsDisplayed()
        composeRule.onNodeWithTag("material_row_13463").assertDoesNotExist()
    }

    private fun marketSnapshot(
        itemId: Int,
        name: String,
        buyout: Long,
        avg7d: Long,
        qty: Int,
        now: Long,
        isStale: Boolean = false,
        bidOnly: Boolean = false
    ): MarketItemSnapshot = ProactiveSynthesizer.unobservedMarketItem(
        itemId = itemId,
        name = name,
        category = "Herb",
        rarity = ItemRarity.COMMON,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        refreshFailed = false
    ).copy(
        minBuyoutCopper = if (bidOnly) null else buyout,
        bidCopper = if (bidOnly) buyout else null,
        marketAvg7dCopper = avg7d,
        quantity = qty,
        provenance = if (bidOnly) QuoteProvenance.UNOBSERVED else QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = now - 60_000L,
        isStale = isStale,
        sourceLabel = "AHledger"
    )
}
