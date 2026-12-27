package com.example.advisor

import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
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
}
