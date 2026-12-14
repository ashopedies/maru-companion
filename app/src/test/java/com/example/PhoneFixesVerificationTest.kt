package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.LedgerScanStore
import com.example.data.UpgradeScanResult
import com.example.data.filterCampfireGearFinds
import com.example.data.isVerifiedAhGearOffer
import com.example.data.rankAllAuctionOffers
import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.filterWhatIfSlotCandidates
import com.example.ui.MaruUiState
import com.example.ui.screens.CampfirePreviewSamples
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class PhoneFixesVerificationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun guild_membersNearLevel_sorts_strictly_by_closest_level_excluding_self_and_low_level_alts() {
        val snapshot = GuildSnapshot(
            guildKey = "eu:people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            memberCount = 7,
            members = listOf(
                // Unsorted roster order with low-level alts first
                GuildRosterMemberSnapshot(characterSlug = "bankalt", name = "Bankalt", level = 5, wowClass = WowClass.WARRIOR),
                GuildRosterMemberSnapshot(characterSlug = "tinyalt", name = "Tinyalt", level = 12, wowClass = WowClass.ROGUE),
                GuildRosterMemberSnapshot(characterSlug = "drug-freeyth", name = "Drug Freeyth", level = 52, wowClass = WowClass.SHAMAN),
                GuildRosterMemberSnapshot(characterSlug = "zara", name = "Zara", level = 50, wowClass = WowClass.PRIEST),
                GuildRosterMemberSnapshot(characterSlug = "bram", name = "Bram", level = 54, wowClass = WowClass.WARRIOR),
                GuildRosterMemberSnapshot(characterSlug = "alden", name = "Alden", level = 52, wowClass = WowClass.MAGE),
                GuildRosterMemberSnapshot(characterSlug = "cora", name = "Cora", level = 60, wowClass = WowClass.DRUID)
            ),
            observedAtEpochMs = 1_736_000_000_000L,
            guildUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/guild/people-centered-violence"
        )

        val (near, withinWindow) = GuildLedger.membersNearLevel(
            snapshot = snapshot,
            activeLevel = 52,
            activeCharacterName = "Drug Freeyth",
            activeCharacterSlug = "drug-freeyth",
            window = 5,
            limit = 5
        )

        assertTrue("Members exist within ±5 levels", withinWindow)
        // Expected order: Alden (52, dist 0), Bram (54, dist 2, higher tie-break), Zara (50, dist 2)
        // Self (Drug Freeyth) excluded; low-level alts (5, 12) and Lv 60 (dist 8) excluded.
        assertEquals(listOf("Alden", "Bram", "Zara"), near.map { it.name })
    }

    @Test
    fun guild_membersNearLevel_fallback_sorts_by_distance_and_labels_closest_in_guild() {
        val guildUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/guild/people-centered-violence"
        val snapshot = GuildSnapshot(
            guildKey = "eu:people-centered-violence",
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot(characterSlug = "lowbie", name = "Lowbie", level = 10, wowClass = WowClass.HUNTER),
                GuildRosterMemberSnapshot(characterSlug = "drug-freeyth", name = "Drug Freeyth", level = 48, wowClass = WowClass.SHAMAN),
                GuildRosterMemberSnapshot(characterSlug = "midalt", name = "Midalt", level = 22, wowClass = WowClass.MAGE),
                GuildRosterMemberSnapshot(characterSlug = "capra", name = "Capra", level = 60, wowClass = WowClass.PRIEST)
            ),
            observedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS,
            guildUrl = guildUrl
        )

        val (closest, withinWindow) = GuildLedger.membersNearLevel(
            snapshot = snapshot,
            activeLevel = 48,
            activeCharacterName = "Drug Freeyth",
            activeCharacterSlug = "drug-freeyth",
            window = 5,
            limit = 5
        )

        assertFalse("No guildmate is within ±5 levels of Lv 48", withinWindow)
        // Sorted strictly by abs(level - 48): Capra (12), Midalt (26), Lowbie (38)
        assertEquals(listOf("Capra", "Midalt", "Lowbie"), closest.map { it.name })

        val shaman48 = CampfirePreviewSamples.sampleShaman.copy(
            name = "Drug Freeyth",
            level = 48
        )
        val guildRecord = FollowedGuildRecord(
            guildKey = snapshot.guildKey,
            slug = snapshot.slug,
            name = snapshot.name,
            region = WowRegion.EU,
            guildUrl = guildUrl,
            followedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS,
            latest = snapshot,
            lastCheckedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS,
            syncCount = 1
        )

        val verifiedProfile = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = shaman48.id,
            cachedCharacter = shaman48,
            guildName = guildRecord.name
        )

        composeRule.setContent {
            MaruTheme {
                com.example.ui.screens.GuildScreen(
                    uiState = MaruUiState(
                        characters = listOf(shaman48),
                        activeCharacter = shaman48,
                        savedArmoryProfile = verifiedProfile,
                        followedGuilds = listOf(guildRecord)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = true,
                    onNearLevelOnlyChange = {},
                    onBack = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onNodeWithTag("guild_near_level_empty").assertIsDisplayed()
        composeRule.onNodeWithText("No guildmates within ±5 verified levels of Lv 48.", substring = true).assertIsDisplayed()
    }

    @Test
    fun campfire_initial_load_populates_hearth_snapshot_card_without_tapping() {
        val shaman = CampfirePreviewSamples.sampleShaman
        val verifiedOffer = UpgradeCandidateResult(
            item = CatalogItem(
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
            ),
            currentItemName = "Old Hammer",
            metricDelta = 28.4,
            pctGain = 8.0,
            metricUnit = "pts",
            longevityLabel = "Weapon DPS +28.40 pts",
            ahPriceCopper = 450_000L,
            copperPerDps = null
        )
        val scan = UpgradeScanResult(
            observed = CampfirePreviewSamples.SAMPLE_NOW_MS,
            scored = 12,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(verifiedOffer),
            refreshFailed = false,
            allRankedOffers = listOf(verifiedOffer)
        )

        composeRule.setContent {
            MaruTheme {
                CampfireScreen(
                    uiState = MaruUiState(
                        characters = listOf(shaman),
                        activeCharacter = shaman,
                        ahUpgradeScan = scan,
                        campfireGearFinds = listOf(verifiedOffer)
                    ),
                    onNavigateTab = {},
                    onOpenGold = {},
                    onPreviewFixInSim = { _, _ -> },
                    onInspectMarketItem = {},
                    onOpenQuickPriceCheck = {},
                    initialPrompt = null,
                    nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
                )
            }
        }

        composeRule.onAllNodesWithTag("campfire_guild_entry_row").assertCountEquals(0)
        composeRule.onNode(hasScrollAction()).performScrollToKey("campfire_revealed_panel")
        composeRule.onNodeWithTag("campfire_hearth_snapshot").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_snapshot_top_find").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_snapshot_top_find_badge", useUnmergedTree = true).assertIsDisplayed()
        val expectedPctBadge = GearScore.formatGainPercentBadge(
            GearScore.forCharacter(shaman, SimConfig(leveling = true), emptyMap())
                .explainSwap(
                    old = shaman.equippedItems.first { it.slot == GearSlot.MAIN_HAND }.stats,
                    new = verifiedOffer.item.stats,
                    currentHit = shaman.baseStats.hitPct,
                    slot = GearSlot.MAIN_HAND
                )!!.gainPercent
        )
        composeRule.onNodeWithText(expectedPctBadge, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_snapshot_accomplishments").assertIsDisplayed()
        composeRule.onNodeWithText("Mass of McGowan").assertIsDisplayed()
    }

    @Test
    fun whatIfSlotCandidates_enforces_level_window_tags_soon_and_drops_obsolete_low_level_items() {
        val shaman35 = ForeverCharacter(
            id = "shaman-35",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 35,
            averageItemLevel = 36,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 5000,
                    name = "Worn Axe",
                    itemLevel = 36,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(strength = 6.0, weaponDps = 26.0)
                )
            )
        )
        val scorer = GearScore.forCharacter(
            hero = shaman35,
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            ranks = emptyMap(),
            intent = CharacterPlayIntent.AUTO,
            talentsAvailable = false
        )

        val syntheticCatalog = listOf(
            // 1. Way above level (Req Lv 60) -> MUST be excluded
            CatalogItem(
                itemId = 6001, name = "Endgame Raid Hammer", slot = GearSlot.MAIN_HAND,
                itemLevel = 65, requiredLevel = 60, rarity = ItemRarity.EPIC,
                acquireType = ItemAcquireType.RAID, sourceLocation = "Raid", bossOrQuestName = "Boss",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
                stats = CharacterStats(strength = 20.0, weaponDps = 60.0)
            ),
            // 2. +3 levels above (Req Lv 38) -> MUST be excluded (beyond +2 Soon cap)
            CatalogItem(
                itemId = 6002, name = "Too Far Axe", slot = GearSlot.MAIN_HAND,
                itemLevel = 43, requiredLevel = 38, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "Dungeon", bossOrQuestName = "Boss",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 45,
                stats = CharacterStats(strength = 12.0, weaponDps = 34.0)
            ),
            // 3. +2 levels above (Req Lv 37) -> MUST be included and tagged isSoon = true
            CatalogItem(
                itemId = 6003, name = "Soon Mace", slot = GearSlot.MAIN_HAND,
                itemLevel = 42, requiredLevel = 37, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "SM", bossOrQuestName = "Herod",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 44,
                stats = CharacterStats(strength = 11.0, weaponDps = 33.0)
            ),
            // 4. Equippable now (Req Lv 34) -> MUST be included with isSoon = false, ahead of Soon
            CatalogItem(
                itemId = 6004, name = "Current Hammer", slot = GearSlot.MAIN_HAND,
                itemLevel = 39, requiredLevel = 34, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.DUNGEON, sourceLocation = "RFK", bossOrQuestName = "Charlga",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 42,
                stats = CharacterStats(strength = 9.0, weaponDps = 30.0)
            ),
            // 5. Obsolete low-level non-upgrade (Req Lv 10, ilvl 15, weaker) -> MUST be dropped
            CatalogItem(
                itemId = 6005, name = "Starter Club", slot = GearSlot.MAIN_HAND,
                itemLevel = 15, requiredLevel = 10, rarity = ItemRarity.UNCOMMON,
                acquireType = ItemAcquireType.QUEST, sourceLocation = "Barrens", bossOrQuestName = "Quest",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 18,
                stats = CharacterStats(strength = 2.0, weaponDps = 11.0)
            ),
            // 6. Low-level outlier that IS a genuine score upgrade over worn gear -> MUST be kept
            CatalogItem(
                itemId = 6006, name = "Twink Relic Mace", slot = GearSlot.MAIN_HAND,
                itemLevel = 22, requiredLevel = 19, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE, sourceLocation = "AH", bossOrQuestName = "World Drop",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 40,
                stats = CharacterStats(strength = 15.0, weaponDps = 31.0)
            ),
            // 7. Wrong faction (Alliance-only) -> MUST be excluded
            CatalogItem(
                itemId = 6007, name = "Alliance Hammer", slot = GearSlot.MAIN_HAND,
                itemLevel = 38, requiredLevel = 34, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.QUEST, sourceLocation = "Stormwind", bossOrQuestName = "Quest",
                suitableClasses = setOf(WowClass.SHAMAN), factionOnly = WowFaction.ALLIANCE,
                expectedOutscaleLevel = 42, stats = CharacterStats(strength = 12.0, weaponDps = 32.0)
            )
        )

        val results = filterWhatIfSlotCandidates(
            character = shaman35,
            slot = GearSlot.MAIN_HAND,
            scorer = scorer,
            currentHit = null,
            maxSoonLevels = 2,
            lowLevelBuffer = 12,
            catalog = syntheticCatalog
        )

        val ids = results.map { it.item.itemId }
        assertFalse("Lv 60 item must be excluded", 6001 in ids)
        assertFalse("Lv 38 (+3) item must be excluded", 6002 in ids)
        assertFalse("Obsolete low-level non-upgrade must be excluded", 6005 in ids)
        assertFalse("Opposite faction item must be excluded", 6007 in ids)

        assertTrue("Current-level item included", 6004 in ids)
        assertTrue("Low-level genuine upgrade retained", 6006 in ids)
        assertTrue("+2 Soon item included", 6003 in ids)

        // Equippable-now items come before Soon items
        val soonEntry = results.first { it.item.itemId == 6003 }
        assertTrue("Lv 37 item should be flagged Soon", soonEntry.isSoon)
        assertEquals(6003, results.last().item.itemId)
        assertTrue("Earlier entries should be equippable now", results.dropLast(1).all { !it.isSoon })
    }

    @Test
    fun unverified_items_and_quotes_are_excluded_from_default_ah_upgrades_and_campfire_finds() {
        val verifiedOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 13006, name = "Mass of McGowan", slot = GearSlot.MAIN_HAND,
                itemLevel = 57, requiredLevel = 52, rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE, sourceLocation = "Auction House", bossOrQuestName = "World Drop",
                suitableClasses = setOf(WowClass.SHAMAN), expectedOutscaleLevel = 60,
                stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 41.2)
            ),
            currentItemName = "Old Mace", metricDelta = 24.0, pctGain = 5.0, metricUnit = "pts",
            longevityLabel = "Weapon DPS +24.00 pts", ahPriceCopper = 200_000L, copperPerDps = null
        )
        val unverifiedQuoteOffer = verifiedOffer.copy(
            item = verifiedOffer.item.copy(itemId = 13007, name = "Unverified Quote Mace"),
            metricDelta = 50.0,
            ahPriceCopper = 50_000L
        )
        val placeholderNameOffer = verifiedOffer.copy(
            item = verifiedOffer.item.copy(itemId = 270081, name = "Item #270081"),
            metricDelta = 60.0,
            ahPriceCopper = 50_000L
        )
        val emptyStatsOffer = verifiedOffer.copy(
            item = verifiedOffer.item.copy(itemId = 270082, name = "Empty Stat Ring", stats = CharacterStats()),
            metricDelta = 40.0,
            ahPriceCopper = 50_000L
        )

        val marketItems = mapOf(
            13006 to MarketItemSnapshot(
                itemId = 13006, name = "Mass of McGowan", category = "Weapons", rarity = ItemRarity.RARE,
                minBuyoutCopper = 200_000L, marketAvg7dCopper = 220_000L, quantity = 3,
                volatilityPct = 5.0, pctVsAvg = -9.0, dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS, sourceLabel = "AHledger"
            ),
            13007 to MarketItemSnapshot(
                itemId = 13007, name = "Unverified Quote Mace", category = "Weapons", rarity = ItemRarity.RARE,
                minBuyoutCopper = 50_000L, marketAvg7dCopper = null, quantity = 1,
                volatilityPct = null, pctVsAvg = null, dealScore = null,
                provenance = QuoteProvenance.PROVIDER_UNVERIFIED,
                observedRegion = WowRegion.EU, observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS, sourceLabel = "Provider"
            )
        )

        assertTrue(isVerifiedAhGearOffer(verifiedOffer, marketItems))
        assertFalse(isVerifiedAhGearOffer(unverifiedQuoteOffer, marketItems))
        assertFalse(isVerifiedAhGearOffer(placeholderNameOffer, marketItems))
        assertFalse(isVerifiedAhGearOffer(emptyStatsOffer, marketItems))

        val ranked = rankAllAuctionOffers(
            listOf(verifiedOffer, unverifiedQuoteOffer, placeholderNameOffer, emptyStatsOffer),
            marketItems
        )
        assertEquals(listOf(13006), ranked.map { it.item.itemId })

        val scan = UpgradeScanResult(
            observed = CampfirePreviewSamples.SAMPLE_NOW_MS,
            scored = 4,
            positive = 4,
            skipReasons = emptyMap(),
            offers = listOf(verifiedOffer, unverifiedQuoteOffer, placeholderNameOffer, emptyStatsOffer),
            refreshFailed = false,
            allRankedOffers = listOf(verifiedOffer, unverifiedQuoteOffer, placeholderNameOffer, emptyStatsOffer)
        )
        val campfireFinds = filterCampfireGearFinds(scan, emptySet(), marketItems)
        assertEquals(listOf(13006), campfireFinds.map { it.item.itemId })

        // Verify scoreCatalogAhGearOffers puts PROVIDER_UNVERIFIED into unverifiedOffers, not offers
        val ahBoeItem = ForeverCatalog.gearCatalog.first {
            it.acquireType == ItemAcquireType.AH_BOE && WowClass.SHAMAN in it.suitableClasses
        }
        val shaman60 = CampfirePreviewSamples.sampleShaman.copy(level = 60, equippedItems = emptyList())
        val unverifiedCatalogSnap = MarketItemSnapshot(
            itemId = ahBoeItem.itemId,
            name = ahBoeItem.name,
            category = "Gear",
            rarity = ahBoeItem.rarity,
            minBuyoutCopper = 100_000L,
            marketAvg7dCopper = null,
            quantity = 2,
            volatilityPct = null,
            pctVsAvg = null,
            dealScore = null,
            provenance = QuoteProvenance.PROVIDER_UNVERIFIED,
            observedRegion = shaman60.region,
            observedRuleset = shaman60.ruleset,
            observedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS,
            sourceLabel = "Unverified provider"
        )
        val catalogScan = scoreCatalogAhGearOffers(
            character = shaman60,
            config = SimConfig(leveling = false, bossLevelDelta = 0),
            saved = null,
            intent = CharacterPlayIntent.AUTO,
            marketItems = mapOf(ahBoeItem.itemId to unverifiedCatalogSnap),
            observedFallbackMs = CampfirePreviewSamples.SAMPLE_NOW_MS
        )
        assertNotNull(catalogScan)
        assertTrue("Unverified quote must not enter default offers", catalogScan!!.offers.isEmpty())
        assertEquals(listOf(ahBoeItem.itemId), catalogScan.unverifiedOffers.map { it.item.itemId })
        assertEquals(1, catalogScan.skipReasons["Unverified auction quote"])
    }

    @Test
    fun sqlite_auction_upgrade_scan_skips_unverified_names_estimated_flags_and_common_statless_items() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        dbFile.delete()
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
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Mail', 40)")
            // 1. Verified stat-backed mail chest
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, armor) VALUES (70001, 'Verified Mail Hauberk', 3, 'Rare', 48, 43, 'Armor', 'Mail', 5, 'chest', 14, 12, 320)")
            // 2. Missing/blank name in SQLite (unverified item name)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, armor) VALUES (70002, '', 3, 'Rare', 50, 45, 'Armor', 'Mail', 5, 'chest', 22, 18, 350)")
            // 3. Hidden / unverified DB flag row
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, hidden) VALUES (70003, 'Hidden Hauberk', 3, 'Rare', 50, 45, 'Armor', 'Mail', 5, 'chest', 25, 1)")
            // 4. Common white mail armor with zero secondary stats (only armor)
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor) VALUES (70004, 'Plain Vendor Mail', 1, 'Common', 45, 40, 'Armor', 'Mail', 5, 'chest', 280)")
            // 5. Classic DB2 baseline row marked estimated=1 with real secondary stats
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, strength, stamina, estimated) VALUES (70005, 'Classic Estimated Hauberk', 3, 'Rare', 49, 44, 'Armor', 'Mail', 5, 'chest', 12, 10, 1)")
        }

        val pool = "forever.normal.horde.eu"
        val store = LedgerScanStore(context.filesDir)
        val nowMs = System.currentTimeMillis()
        val observedSec = (nowMs - 300_000L) / 1000L
        val ahlPayload = buildString {
            appendLine("AHL1|forever/normal/horde/eu|$observedSec|5")
            appendLine("70001:50000:50000:2:::::")
            appendLine("70002:10000:10000:2:::::")
            appendLine("70003:10000:10000:2:::::")
            appendLine("70004:5000:5000:2:::::")
            appendLine("70005:40000:40000:2:::::")
        }
        store.save(pool, ahlPayload, nowMs)

        val shaman = ForeverCharacter(
            id = "shaman_sql_scan",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 48,
            averageItemLevel = 40,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = emptyList()
        )

        val result = AuctionUpgradeScan(context).run(
            character = shaman,
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            refresh = false
        )

        assertNotNull(result)
        assertEquals(
            setOf("Verified Mail Hauberk", "Classic Estimated Hauberk"),
            result!!.offers.map { it.item.name }.toSet()
        )
        assertEquals(1, result.skipReasons["Unverified item name"])
        assertEquals(1, result.skipReasons["Unverified item data"])
        assertEquals(1, result.skipReasons["Unverified / common item without stats"])
    }
}
