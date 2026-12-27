package com.example.advisor

import com.example.data.FollowedGuildRecord
import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.JournalatorCharacterStats
import com.example.data.JournalatorItemMilestone
import com.example.data.JournalatorStatsSnapshot
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruContextAndValidationTest {

    private val testHero = ForeverCharacter(
        id = "hero_alpha",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun intentRouter_classifiesCoreDomainsAndCombinedQueries() {
        assertEquals(AskMaruIntent.GEAR, AskMaruIntentRouter.classify("What is my best AH gear upgrade?"))
        assertEquals(AskMaruIntent.CRAFTING, AskMaruIntentRouter.classify("Which alchemy craft has the best margin?"))
        assertEquals(AskMaruIntent.FARMING, AskMaruIntentRouter.classify("Where should I farm herbs today?"))
        assertEquals(AskMaruIntent.GOLD_MARKET, AskMaruIntentRouter.classify("Any snipe alerts on my watched market items?"))
        assertEquals(AskMaruIntent.PERSONAL_MEMORY, AskMaruIntentRouter.classify("Catch me up on my recent journey milestones"))
        assertEquals(AskMaruIntent.COMBINED, AskMaruIntentRouter.classify("Should I buy a weapon upgrade or craft for gold first?"))
        assertEquals(AskMaruIntent.CASUAL, AskMaruIntentRouter.classify("Hey Maru"))
    }

    @Test
    fun contextBuilder_enforcesPayloadBudgetCap_andIsolatesActiveCharacterAndRealm() {
        val hugeMarket = (1..250).associateWith { id ->
            MarketItemSnapshot(
                itemId = id,
                name = "Very Long Market Item Name Number $id For Budget Testing",
                category = "Trade Goods",
                rarity = ItemRarity.COMMON,
                minBuyoutCopper = 12_500L + id,
                marketAvg7dCopper = 15_000L,
                quantity = 25,
                volatilityPct = 10.0,
                pctVsAvg = -15.0,
                dealScore = null,
                sourceLabel = "Test"
            )
        }
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            activeCharacter = testHero,
            marketItems = hugeMarket,
            marketLastSyncedMs = 1_000L
        )

        val bundle = AskMaruContextBuilder.build(
            uiState = state,
            question = "What should I check in the market?",
            includeMemoryContext = false,
            nowMs = 10L * 60L * 60L * 1000L // 10 hours later -> stale market warning
        )

        assertTrue(bundle.approxCharCount <= AskMaruContextBuilder.MAX_CONTEXT_CHARS)
        assertTrue(bundle.stalenessWarnings.isNotEmpty())
        assertFalse(bundle.memoryIncluded)
    }

    @Test
    fun contextBuilder_gatesMemoryContextByPermission_andPreservesEvidenceKinds() {
        val otherHeroMemory = SketchbookMemoryRecord(
            id = "m_other",
            characterId = "hero_other",
            characterKey = "eu|normal|horde|other",
            characterName = "Other",
            wowClass = WowClass.MAGE,
            observedAtEpochMs = 1000L,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Other hero hit 40",
            caption = "Should never leak"
        )
        val ownMemory = SketchbookMemoryRecord(
            id = "m_own",
            characterId = testHero.id,
            characterKey = "eu|normal|horde|toren",
            characterName = testHero.name,
            wowClass = testHero.wowClass,
            observedAtEpochMs = 2000L,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Toren hit 60",
            caption = "Observed live"
        )
        val baselineKeepsake = HearthKeepsakeRecord(
            id = "ks_base",
            kind = HearthKeepsakeKind.LEVEL_60_CREST,
            title = "Level 60 Crest",
            story = "Already 60 at import",
            characterId = testHero.id,
            characterName = testHero.name,
            earnedAtEpochMs = 1500L,
            isBaselineSighting = true
        )
        val guildEvent = GuildChronicleEvent(
            id = "ge_1",
            guildKey = "eu|hearth",
            guildName = "Hearth Keep",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            kind = GuildChronicleEventKind.GUILD_FIRST_OBSERVED,
            evidence = GuildChronicleEvidenceKind.DISCOVERED_LATER,
            source = GuildChronicleObservationSource.GUILD_ROSTER,
            observedAtEpochMs = 2500L,
            headline = "Roster spotted later",
            detail = "Observed after initial sync"
        )
        val ownTenure = com.example.data.EquipmentTenureRecord(
            key = "eu|normal|horde|toren|MAIN_HAND|18803",
            characterKey = "eu|normal|horde|toren",
            characterId = testHero.id,
            slotGroup = "MAIN_HAND",
            lastSlot = com.example.domain.GearSlot.MAIN_HAND,
            itemId = 18803,
            itemName = "Finkle's Lava Dredger",
            firstObservedLevel = 52,
            lastObservedLevel = 60,
            firstObservedEpochMs = 1_000L,
            lastObservedEpochMs = 2_000L,
            distinctObservationCount = 4,
            wasPresentAtBaseline = false
        )
        val foreignTenure = com.example.data.EquipmentTenureRecord(
            key = "eu|normal|horde|other|MAIN_HAND|19019",
            characterKey = "eu|normal|horde|other",
            characterId = "hero_other",
            slotGroup = "MAIN_HAND",
            lastSlot = com.example.domain.GearSlot.MAIN_HAND,
            itemId = 19019,
            itemName = "Foreign Secret Blade",
            firstObservedLevel = 50,
            lastObservedLevel = 60,
            firstObservedEpochMs = 1_000L,
            lastObservedEpochMs = 2_000L,
            distinctObservationCount = 5
        )
        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            activeCharacter = testHero,
            savedArmoryProfile = SavedArmoryProfileRecord(
                armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/toren",
                locale = "en-gb",
                characterId = testHero.id,
                cachedCharacter = testHero,
                guildName = "Hearth Keep"
            ),
            sketchbookMemories = listOf(otherHeroMemory, ownMemory),
            hearthKeepsakes = mapOf(baselineKeepsake.id to baselineKeepsake),
            equipmentTenure = mapOf(ownTenure.key to ownTenure, foreignTenure.key to foreignTenure),
            guildChronicle = GuildChronicleState(
                guilds = mapOf(
                    "eu|hearth" to GuildChronicleGuildRecord(
                        guildKey = "eu|hearth",
                        slug = "hearth",
                        name = "Hearth Keep",
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        firstObservedEpochMs = 1000L,
                        lastObservedEpochMs = 2500L,
                        events = listOf(guildEvent)
                    )
                )
            )
        )

        val offBundle = AskMaruContextBuilder.build(
            uiState = state,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = false
        )
        assertFalse(offBundle.memoryIncluded)
        assertFalse(offBundle.contextJson.contains("Toren hit 60"))
        assertFalse(offBundle.contextJson.contains("Should never leak"))
        assertFalse(offBundle.contextJson.contains("Finkle's Lava Dredger"))

        val onBundle = AskMaruContextBuilder.build(
            uiState = state,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true
        )
        assertTrue(onBundle.memoryIncluded)
        assertTrue(onBundle.contextJson.contains("Toren hit 60"))
        assertTrue(onBundle.contextJson.contains("Finkle's Lava Dredger"))
        assertFalse(onBundle.contextJson.contains("Foreign Secret Blade"))
        assertFalse(onBundle.contextJson.contains("Should never leak"))
        assertTrue(onBundle.contextJson.contains("BASELINE_OBSERVED"))
        assertTrue(onBundle.contextJson.contains("CONFIRMED_PROGRESSION"))
        assertTrue(onBundle.contextJson.contains("DISCOVERED_LATER"))
    }

    @Test
    fun responseValidator_stripsUnknownItemIdsUrls_andFlagsFabricatedNumbers() {
        val bundle = AskMaruContextBundle(
            sessionKey = AskMaruSessionKey("hero_alpha", "EU", "Normal", "HORDE"),
            intent = AskMaruIntent.CRAFTING,
            contextJson = "{}",
            allowedItemIds = setOf(13444),
            itemEvidenceById = mapOf(
                13444 to AskMaruVerifiedItemEvidence(
                    itemId = 13444,
                    name = "Major Mana Potion",
                    rarity = ItemRarity.COMMON,
                    unitBuyoutCopper = 30_000L, // 3g
                    badgeText = "3g"
                )
            ),
            numberEvidence = AskMaruNumberEvidence(
                allowedCopperValues = setOf(30_000L),
                allowedPercentValues = setOf(12.0),
                allowDropRatePercent = false,
                allowDpsClaims = false,
                allowGoldPerHourClaims = false
            ),
            stalenessWarnings = listOf("Market prices are 8h old."),
            knowledgeSummary = AskMaruKnowledgeSummary("Toren", "Europe · Normal · Horde"),
            memoryIncluded = false,
            approxCharCount = 2
        )

        val rawJson = """
            ```json
            {
              "headline": "Major Mana looks steady",
              "summary": "Check https://evil.example/guide — it earns 120g/hr with a 99g profit and 25% drop rate and +45 DPS.",
              "recommendations": [
                {"title": "Craft Major Mana", "detail": "Listed at 3g.", "itemId": 13444},
                {"title": "Fake Item", "detail": "Try this.", "itemId": 999999}
              ],
              "itemIds": [13444, 999999],
              "caveats": [],
              "followUpPrompts": ["Check alchemy mats"]
            }
            ```
        """.trimIndent()

        val answer = AskMaruResponseValidator.validate(rawJson, bundle, finishReason = "MAX_TOKENS")

        // Only locally verified item ID survives, hydrated with local name
        assertEquals(listOf(13444), answer.itemRefs.map { it.itemId })
        assertEquals("Major Mana Potion", answer.itemRefs.first().name)
        assertEquals(13444, answer.recommendations[0].itemRef?.itemId)
        assertEquals(null, answer.recommendations[1].itemRef)

        // URLs are stripped
        assertFalse(answer.summary.contains("https://"))
        assertFalse(answer.summary.contains("evil.example"))

        // Strengthened numeric audit catches fabricated g/hr, gold margin, drop rate, and DPS
        assertTrue("Expected unsupported numeric figures to be flagged", answer.unverifiedClaimsFlagged >= 3)
        assertTrue(answer.isTruncated)
        assertTrue(answer.caveats.any { it.contains("Unverified", ignoreCase = true) })
        assertTrue(answer.caveats.any { it.contains("cut short", ignoreCase = true) })
    }

    @Test
    fun contextBuilder_scopesGuildEventsToActiveCharactersOwnGuild_andIgnoresManuallyBrowsedGuild() {
        val heroTwo = ForeverCharacter(
            id = "hero_beta",
            name = "Mira",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.MAGE,
            spec = "Frost",
            level = 54,
            averageItemLevel = 49,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val unguildedHero = ForeverCharacter(
            id = "hero_solo",
            name = "Bram",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.WARRIOR,
            spec = "Arms",
            level = 41,
            averageItemLevel = 38,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val profileOne = SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/toren",
            locale = "en-gb",
            characterId = testHero.id,
            cachedCharacter = testHero,
            guildName = "Iron Hearth"
        )
        val profileTwo = SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/mira",
            locale = "en-gb",
            characterId = heroTwo.id,
            cachedCharacter = heroTwo,
            guildName = "Ember Watch"
        )
        val unguildedProfile = SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/bram",
            locale = "en-gb",
            characterId = unguildedHero.id,
            cachedCharacter = unguildedHero,
            guildName = null
        )

        fun guildEvent(id: String, guildKey: String, guildName: String, headline: String, ts: Long) =
            GuildChronicleEvent(
                id = id,
                guildKey = guildKey,
                guildName = guildName,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                kind = GuildChronicleEventKind.LEVEL_MILESTONE,
                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                source = GuildChronicleObservationSource.GUILD_ROSTER,
                observedAtEpochMs = ts,
                headline = headline,
                detail = headline
            )

        val chronicle = GuildChronicleState(
            guilds = mapOf(
                "eu|iron-hearth" to GuildChronicleGuildRecord(
                    guildKey = "eu|iron-hearth",
                    slug = "iron-hearth",
                    name = "Iron Hearth",
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    firstObservedEpochMs = 1_000L,
                    lastObservedEpochMs = 4_000L,
                    events = listOf(
                        guildEvent("ih_1", "eu|iron-hearth", "Iron Hearth", "Borin reached Lv 50", 3_000L),
                        guildEvent("ih_2", "eu|iron-hearth", "Iron Hearth", "Kora reached Lv 60", 4_000L)
                    )
                ),
                "eu|ember-watch" to GuildChronicleGuildRecord(
                    guildKey = "eu|ember-watch",
                    slug = "ember-watch",
                    name = "Ember Watch",
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    faction = WowFaction.HORDE,
                    firstObservedEpochMs = 1_000L,
                    lastObservedEpochMs = 5_000L,
                    events = listOf(
                        guildEvent("ew_1", "eu|ember-watch", "Ember Watch", "Vex reached Lv 40", 2_000L),
                        guildEvent("ew_2", "eu|ember-watch", "Ember Watch", "Sola reached Lv 55", 3_500L),
                        guildEvent("ew_3", "eu|ember-watch", "Ember Watch", "Dax reached Lv 60", 5_000L)
                    )
                )
            )
        )
        val followed = listOf(
            FollowedGuildRecord(
                guildKey = "eu|iron-hearth",
                slug = "iron-hearth",
                name = "Iron Hearth",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                guildUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/guild/iron-hearth",
                followedAtEpochMs = 1_000L
            ),
            FollowedGuildRecord(
                guildKey = "eu|ember-watch",
                slug = "ember-watch",
                name = "Ember Watch",
                region = WowRegion.EU,
                faction = WowFaction.HORDE,
                ruleset = WowRuleset.Normal,
                guildUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/guild/ember-watch",
                followedAtEpochMs = 1_000L
            )
        )
        val allProfiles = mapOf(
            testHero.id to profileOne,
            heroTwo.id to profileTwo,
            unguildedHero.id to unguildedProfile
        )

        // Hero 1 is in Iron Hearth while manually browsing Ember Watch -> only Iron Hearth's 2 notes count.
        val heroOneBrowsingOther = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            activeCharacter = testHero,
            savedArmoryProfile = profileOne,
            savedArmoryProfiles = allProfiles,
            followedGuilds = followed,
            selectedManualGuildKey = "eu|ember-watch",
            guildChronicle = chronicle
        )
        val bundleOne = AskMaruContextBuilder.build(
            uiState = heroOneBrowsingOther,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true,
            nowMs = 10_000L
        )
        val guildArrOne = JSONObject(bundleOne.contextJson)
            .getJSONObject(AskMaruContextBuilder.PERSONAL_MEMORY_KEY)
            .getJSONArray("guildChronicle")
        assertEquals(2, guildArrOne.length())
        assertTrue(bundleOne.contextJson.contains("Iron Hearth"))
        assertTrue(bundleOne.contextJson.contains("Kora reached Lv 60"))
        assertFalse(bundleOne.contextJson.contains("Ember Watch"))
        assertFalse(bundleOne.contextJson.contains("Dax reached Lv 60"))
        val memoryDetailOne = bundleOne.knowledgeSummary.sources.first { it.label == "Journey & Memories" }.detail
        assertTrue("Expected 2 guild notes for Iron Hearth, got: $memoryDetailOne", memoryDetailOne.contains("2 guild notes"))

        // Hero 2 is in Ember Watch while manually browsing Iron Hearth (even with stale savedArmoryProfile) -> only Ember Watch's 3 notes count.
        val heroTwoBrowsingFirst = heroOneBrowsingOther.copy(
            activeCharacter = heroTwo,
            savedArmoryProfile = profileOne, // stale profile from heroOne must not leak
            selectedManualGuildKey = "eu|iron-hearth"
        )
        val bundleTwo = AskMaruContextBuilder.build(
            uiState = heroTwoBrowsingFirst,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true,
            nowMs = 10_000L
        )
        val guildArrTwo = JSONObject(bundleTwo.contextJson)
            .getJSONObject(AskMaruContextBuilder.PERSONAL_MEMORY_KEY)
            .getJSONArray("guildChronicle")
        assertEquals(3, guildArrTwo.length())
        assertTrue(bundleTwo.contextJson.contains("Ember Watch"))
        assertTrue(bundleTwo.contextJson.contains("Dax reached Lv 60"))
        assertFalse(bundleTwo.contextJson.contains("Iron Hearth"))
        assertFalse(bundleTwo.contextJson.contains("Kora reached Lv 60"))
        val memoryDetailTwo = bundleTwo.knowledgeSummary.sources.first { it.label == "Journey & Memories" }.detail
        assertTrue("Expected 3 guild notes for Ember Watch, got: $memoryDetailTwo", memoryDetailTwo.contains("3 guild notes"))

        // Unguilded character manually browsing Iron Hearth -> zero guild events sent and 0 guild notes shown.
        val unguildedBrowsing = heroOneBrowsingOther.copy(
            activeCharacter = unguildedHero,
            savedArmoryProfile = unguildedProfile,
            selectedManualGuildKey = "eu|iron-hearth"
        )
        val bundleUnguilded = AskMaruContextBuilder.build(
            uiState = unguildedBrowsing,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true,
            nowMs = 10_000L
        )
        val pmUnguilded = JSONObject(bundleUnguilded.contextJson).optJSONObject(AskMaruContextBuilder.PERSONAL_MEMORY_KEY)
        assertFalse(pmUnguilded?.has("guildChronicle") == true)
        assertFalse(bundleUnguilded.contextJson.contains("Iron Hearth"))
        assertFalse(bundleUnguilded.contextJson.contains("Ember Watch"))
        val memoryDetailUnguilded = bundleUnguilded.knowledgeSummary.sources.first { it.label == "Journey & Memories" }.detail
        assertTrue("Expected 0 guild notes for unguilded hero, got: $memoryDetailUnguilded", memoryDetailUnguilded.contains("0 guild notes"))

        // Unknown guild (no active character or no armory profile) -> zero guild events sent and 0 guild notes shown.
        val unknownGuildState = heroOneBrowsingOther.copy(
            activeCharacter = unguildedHero,
            savedArmoryProfile = null,
            savedArmoryProfiles = emptyMap(),
            selectedManualGuildKey = "eu|ember-watch"
        )
        val bundleUnknown = AskMaruContextBuilder.build(
            uiState = unknownGuildState,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true,
            nowMs = 10_000L
        )
        assertFalse(
            JSONObject(bundleUnknown.contextJson)
                .optJSONObject(AskMaruContextBuilder.PERSONAL_MEMORY_KEY)
                ?.has("guildChronicle") == true
        )
        val memoryDetailUnknown = bundleUnknown.knowledgeSummary.sources.first { it.label == "Journey & Memories" }.detail
        assertTrue("Expected 0 guild notes when guild is unknown, got: $memoryDetailUnknown", memoryDetailUnknown.contains("0 guild notes"))
    }

    @Test
    fun contextBuilder_sendsJournalatorStatsOnlyForActiveCharacter_neverAccountWideFallback() {
        val heroTwo = ForeverCharacter(
            id = "hero_beta",
            name = "Mira",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.MAGE,
            spec = "Frost",
            level = 54,
            averageItemLevel = 49,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val attributedSnapshot = JournalatorStatsSnapshot(
            totalGrossSoldCopper = 9_990_000L,
            totalUnitsSold = 999L,
            totalSpentCopper = 4_440_000L,
            totalUnitsBought = 444L,
            biggestSingleSale = JournalatorItemMilestone("acc_big", 1001, "Account Wide Relic", copperValue = 3_330_000L),
            topVolumeStaple = JournalatorItemMilestone("acc_top", 1002, "Account Wide Herb", unitCount = 500L),
            syncedAtMs = 5_000L,
            characterStats = listOf(
                JournalatorCharacterStats(
                    characterKey = "eu-toren",
                    characterName = "Toren",
                    wowClass = WowClass.SHAMAN,
                    totalGrossSoldCopper = 420_000L,
                    totalUnitsSold = 17L,
                    totalSpentCopper = 85_000L,
                    totalUnitsBought = 6L,
                    biggestSingleSale = JournalatorItemMilestone("t_big", 2001, "Toren's Flask", copperValue = 120_000L),
                    topVolumeStaple = JournalatorItemMilestone("t_top", 2002, "Toren's Ore", unitCount = 12L)
                )
            )
        )

        // Matched active character receives only their own per-character Journalator stats.
        val matchedBundle = AskMaruContextBuilder.build(
            uiState = MaruUiState(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                activeCharacter = testHero,
                journalatorStatsSnapshot = attributedSnapshot
            ),
            question = "Any market alerts or AH history trends?",
            nowMs = 10_000L
        )
        val matchedRoot = JSONObject(matchedBundle.contextJson)
        assertTrue(matchedRoot.has("journalatorStats"))
        val matchedStats = matchedRoot.getJSONObject("journalatorStats")
        assertEquals(420_000L, matchedStats.getLong("grossSoldCopper"))
        assertEquals(17L, matchedStats.getLong("unitsSold"))
        assertEquals(85_000L, matchedStats.getLong("spentCopper"))
        assertEquals(6L, matchedStats.getLong("unitsBought"))
        assertTrue(matchedStats.getString("biggestSale").contains("Toren's Flask"))
        assertTrue(matchedStats.getString("topVolumeItem").contains("Toren's Ore"))
        assertFalse(matchedBundle.contextJson.contains("Account Wide Relic"))
        assertFalse(matchedBundle.contextJson.contains("9990000"))
        val matchedSource = matchedBundle.knowledgeSummary.sources.first { it.label == "AH History" }
        assertTrue(matchedSource.isAvailable)
        assertTrue(matchedSource.detail.contains("17 sold"))

        // Different character with no Journalator match receives no journalatorStats (never account-wide or Toren's).
        val unmatchedBundle = AskMaruContextBuilder.build(
            uiState = MaruUiState(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                activeCharacter = heroTwo,
                journalatorStatsSnapshot = attributedSnapshot
            ),
            question = "Any market alerts or AH history trends?",
            nowMs = 10_000L
        )
        assertFalse(JSONObject(unmatchedBundle.contextJson).has("journalatorStats"))
        assertFalse(unmatchedBundle.contextJson.contains("Account Wide Relic"))
        assertFalse(unmatchedBundle.contextJson.contains("Toren's Flask"))
        assertFalse(unmatchedBundle.numberEvidence.allowedCopperValues.contains(9_990_000L))
        assertFalse(unmatchedBundle.numberEvidence.allowedCopperValues.contains(420_000L))
        assertFalse(unmatchedBundle.knowledgeSummary.sources.first { it.label == "AH History" }.isAvailable)

        // Account-wide-only snapshot (empty characterStats) sends no journalatorStats even for Toren.
        val accountOnlySnapshot = attributedSnapshot.copy(characterStats = emptyList())
        val accountOnlyBundle = AskMaruContextBuilder.build(
            uiState = MaruUiState(
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                activeCharacter = testHero,
                journalatorStatsSnapshot = accountOnlySnapshot
            ),
            question = "Any market alerts or AH history trends?",
            nowMs = 10_000L
        )
        assertFalse(JSONObject(accountOnlyBundle.contextJson).has("journalatorStats"))
        assertFalse(accountOnlyBundle.contextJson.contains("Account Wide Relic"))
        assertFalse(accountOnlyBundle.knowledgeSummary.sources.first { it.label == "AH History" }.isAvailable)
    }
}
