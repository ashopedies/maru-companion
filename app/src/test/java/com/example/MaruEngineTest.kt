package com.example

import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ImportExportCodec
import com.example.domain.ItemRarity
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MaruEngineTest {

    private fun sampleMarket() = ForeverCatalog.trackedMarketItems.associate { entry ->
        entry.itemId to ProactiveSynthesizer.buildMarketAnalytics(
            itemId = entry.itemId,
            name = entry.name,
            category = entry.category,
            rarity = entry.rarity,
            currentCopper = entry.baselineCopper,
            avg7dCopper = (entry.baselineCopper * 1.08).toLong(),
            quantity = entry.baselineQty,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            region = WowRegion.EU,
            ruleset = WowRuleset.PvP,
            observedAtEpochMs = 1_700_000_000_000L,
            sourceLabel = "Test"
        )
    }

    @Test
    fun auctionUpgradesRankFreshOffersByGainPerGoldRegardlessOfBudget() {
        val hero = ForeverCharacter(id = "ah", name = "Buyer", region = WowRegion.EU, ruleset = WowRuleset.PvP,
            faction = WowFaction.HORDE, wowClass = WowClass.WARRIOR, spec = "Fury",
            level = 60, averageItemLevel = 30, sourceType = CharacterSourceType.SIMC_IMPORT)
        val source = sampleMarket()
        val quotes = mapOf(
            15063 to source.getValue(15063).copy(minBuyoutCopper = 500L, isStale = false),
            15062 to source.getValue(15062).copy(minBuyoutCopper = 10000L, isStale = false),
            12640 to source.getValue(12640).copy(minBuyoutCopper = 10001L, isStale = false),
            14551 to source.getValue(14551).copy(minBuyoutCopper = 1L, isStale = true))
        for (leveling in listOf(false, true)) {
            val config = SimConfig(leveling = leveling, budgetGold = 1)
            val offers = SimEngine.auctionUpgrades(hero, config.copy(budgetGold = 0), quotes)
            assertEquals(setOf(15063, 15062, 12640), offers.map { it.item.itemId }.toSet())
            val ratios = offers.map { it.metricDelta * 10_000.0 / requireNotNull(it.ahPriceCopper) }
            assertEquals(ratios.sortedDescending(), ratios)
            assertTrue(offers.size <= 5)
            assertTrue(SimEngine.auctionUpgrades(hero.copy(region = WowRegion.US), config, quotes).isEmpty())
        }
    }

    @Test
    fun hitWeightDropsSharplyOnceAboveRaidYellowCap() {
        val underCapChar = ForeverCharacter(
            id = "w1", name = "UnderCap", region = WowRegion.EU, ruleset = WowRuleset.PvP,
            faction = WowFaction.HORDE, wowClass = WowClass.WARRIOR, spec = "Fury",
            level = 60, averageItemLevel = 58, sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(hitPct = 3.0)
        )
        val overCapChar = underCapChar.copy(
            id = "w2", name = "OverCap", baseStats = CharacterStats(hitPct = 11.0)
        )
        val config = SimConfig(bossLevelDelta = 3)
        val underSim = SimEngine.simulate(underCapChar, config, emptyMap())
        val overSim = SimEngine.simulate(overCapChar, config, emptyMap())

        val underHitWeight = underSim.dynamicWeights.first { it.shortCode == "Hit" }.dpsPerPoint
        val overHitWeight = overSim.dynamicWeights.first { it.shortCode == "Hit" }.dpsPerPoint

        assertTrue("Under-cap Hit weight ($underHitWeight) should exceed over-cap ($overHitWeight)", underHitWeight > overHitWeight * 2.5)
    }

    @Test
    fun nextTenUpgradesRespectCharacterLevelAndLongevity() {
        val level38Warrior = ForeverCharacter(
            id = "lvl38", name = "MaruJr", region = WowRegion.EU, ruleset = WowRuleset.PvP,
            faction = WowFaction.HORDE, wowClass = WowClass.WARRIOR, spec = "Arms",
            level = 38, averageItemLevel = 34, sourceType = CharacterSourceType.SIMC_IMPORT,
            equippedItems = listOf(
                EquippedSlotItem(GearSlot.MAIN_HAND, 1001, "Worn Greataxe", 32, ItemRarity.UNCOMMON, stats = CharacterStats(weaponDps = 22.0))
            )
        )
        val sim = SimEngine.simulate(level38Warrior, SimConfig(bossLevelDelta = 0), sampleMarket())
        assertTrue("Should propose leveling upgrades", sim.nextTenUpgrades.isNotEmpty())
        assertTrue("No level 60 epics should leak into level 38 upgrade list", sim.nextTenUpgrades.all { it.item.requiredLevel <= 42 })
        assertTrue("Longevity labels should be populated", sim.nextTenUpgrades.all { it.longevityLabel.isNotBlank() })
    }

    @Test
    fun level51ShamanHasOfflineSoloOptionsAndDungeonOptionsBeforeSelectingADungeon() {
        val hero = ForeverCharacter(id = "solo", name = "Shaman", region = WowRegion.EU,
            ruleset = WowRuleset.Normal, faction = WowFaction.HORDE, wowClass = WowClass.SHAMAN,
            spec = "Elemental", level = 51, averageItemLevel = 40, sourceType = CharacterSourceType.SIMC_IMPORT)
        val config = SimConfig(leveling = true)
        val solo = SimEngine.simulate(hero, config, emptyMap()).nextTenUpgrades
        assertTrue(solo.any { it.item.itemId == 275043 })
        assertTrue(solo.all { it.item.outdoorQuest && it.metricDelta > 0 })
        val dungeon = SimEngine.simulate(hero, config.copy(upgradeActivity = com.example.domain.UpgradeActivity.DUNGEON), emptyMap())
        assertTrue(dungeon.nextTenUpgrades.isNotEmpty())
    }

    @Test
    fun everyCookingRecipeHasMarketIdsAndABatchYield() {
        val recipes = com.example.domain.MakeGoldEngine.defaultCraftSpecs.filter { it.profession == "Cooking" }
        val ids = ForeverCatalog.trackedMarketItems.map { it.itemId }.toSet()
        assertEquals(132, recipes.map { it.finishedItemId }.distinct().size)
        assertTrue(recipes.all { it.finishedItemId in ids && (it.confirmedOutputQuantity ?: 0) > 0 &&
            it.reagents.isNotEmpty() && it.reagents.all { (id, qty) -> id in ids && qty > 0 } })
        assertEquals(5, recipes.single { it.finishedItemId == 21023 }.confirmedOutputQuantity)
    }

    @Test
    fun downrankTableHighlightsMostManaEfficientSpellRank() {
        val shaman = ForeverCharacter(
            id = "sham1", name = "TotemMaru", region = WowRegion.EU, ruleset = WowRuleset.PvP,
            faction = WowFaction.HORDE, wowClass = WowClass.SHAMAN, spec = "Restoration",
            level = 60, averageItemLevel = 60, sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(healingPower = 480.0, intellect = 260.0)
        )
        val rows = SimEngine.computeDownrankTable(shaman, shaman.baseStats)
        assertTrue("Shaman should have downrank rows", rows.isNotEmpty())
        assertTrue("At least one Healing Wave rank should be flagged best HPM", rows.any { it.spellName == "Healing Wave" && it.isBestEfficiency })
        val hwRows = rows.filter { it.spellName == "Healing Wave" }
        assertEquals(1, hwRows.count { it.isMaxRank })
        assertTrue(hwRows.single { it.isMaxRank }.rank == 10)
    }

    @Test
    fun healingWaveRank9TakesStarFromRank8WhenLearnedAndHigherHpm() {
        val lv56Shaman = ForeverCharacter(
            id = "sham56", name = "ShamanLv56", region = WowRegion.EU, ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE, wowClass = WowClass.SHAMAN, spec = "Restoration",
            level = 56, averageItemLevel = 54, sourceType = CharacterSourceType.SIMC_IMPORT,
            baseStats = CharacterStats(healingPower = 120.0, intellect = 210.0)
        )
        val hwRows = SimEngine.computeDownrankTable(lv56Shaman, lv56Shaman.baseStats)
            .filter { it.spellName == "Healing Wave" }

        // Rank 10 (Lv 60) must not be present at Lv 56; Rank 9 (Lv 56) is learned max rank.
        assertTrue(hwRows.none { it.rank == 10 })
        val rank8 = hwRows.single { it.rank == 8 }
        val rank9 = hwRows.single { it.rank == 9 }
        assertTrue(
            "Expected Healing Wave R9 HPM (${rank9.outputPerMana}) > R8 HPM (${rank8.outputPerMana})",
            rank9.outputPerMana > rank8.outputPerMana
        )
        assertTrue("Star must move cleanly to Rank 9", rank9.isBestEfficiency)
        assertTrue("Rank 8 must not keep sticky star", !rank8.isBestEfficiency)
        assertTrue("Rank 9 should also be marked max learned rank at Lv 56", rank9.isMaxRank)

        // At Lv 60 with very high +Healing, downranking to Rank 8 overtakes Rank 10 and earns the star dynamically.
        val raidShaman = lv56Shaman.copy(
            id = "sham60high",
            level = 60,
            baseStats = CharacterStats(healingPower = 850.0, intellect = 300.0)
        )
        val raidHw = SimEngine.computeDownrankTable(raidShaman, raidShaman.baseStats)
            .filter { it.spellName == "Healing Wave" }
        val bestRaid = raidHw.single { it.isBestEfficiency }
        val maxRaid = raidHw.single { it.isMaxRank }
        assertEquals(10, maxRaid.rank)
        assertTrue(
            "High +Healing should downrank below max rank (best=${bestRaid.rank}, max=${maxRaid.rank})",
            bestRaid.rank < maxRaid.rank
        )
        assertTrue(bestRaid.outputPerMana > maxRaid.outputPerMana)
    }

    @Test
    fun poiseStatWeightsCoverAllNineClassesAndRecalculateOnLevelingToggle() {
        val classesAndSpecs = listOf(
            WowClass.WARRIOR to "Fury",
            WowClass.MAGE to "Fire",
            WowClass.ROGUE to "Combat",
            WowClass.HUNTER to "Marksmanship",
            WowClass.WARLOCK to "Destruction",
            WowClass.PALADIN to "Holy",
            WowClass.DRUID to "Restoration",
            WowClass.SHAMAN to "Elemental",
            WowClass.PRIEST to "Shadow"
        )
        for ((wowClass, spec) in classesAndSpecs) {
            val hero = ForeverCharacter(
                id = "poise_${wowClass.name}",
                name = "Test${wowClass.displayName}",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = if (wowClass == WowClass.PALADIN) WowFaction.ALLIANCE else WowFaction.HORDE,
                wowClass = wowClass,
                spec = spec,
                level = 60,
                averageItemLevel = 60,
                sourceType = CharacterSourceType.SIMC_IMPORT
            )
            val endgame = com.example.domain.GearScore.forCharacter(
                hero = hero,
                config = SimConfig(levelingMode = false, leveling = false),
                ranks = emptyMap()
            )
            val leveling = com.example.domain.GearScore.forCharacter(
                hero = hero,
                config = SimConfig(levelingMode = true, leveling = true),
                ranks = emptyMap()
            )
            assertTrue("${wowClass.displayName} should have marginal weights", endgame.marginalWeights(0.0).isNotEmpty())
            assertTrue(
                "${wowClass.displayName} leveling vs endgame weights or profile should differ cleanly",
                endgame.profile.id != leveling.profile.id ||
                    endgame.marginalWeights(0.0) != leveling.marginalWeights(0.0)
            )
        }
    }

    @Test
    fun dualImportParsesBothSimcAndWoWSimsJson() {
        val simcResult = ImportExportCodec.parseCharacterImport(
            ImportExportCodec.sampleSimcPreset(),
            WowRegion.EU,
            WowRuleset.PvP,
            WowFaction.HORDE
        )
        assertTrue("Sample /simc preset should parse", simcResult.isSuccess)
        val hero = simcResult.getOrThrow()
        assertEquals("Marublade", hero.name)
        assertTrue(hero.equippedItems.size >= 8)

        val exportedJson = ImportExportCodec.exportToWoWSimsJson(hero)
        val reimported = ImportExportCodec.parseCharacterImport(
            exportedJson,
            WowRegion.EU,
            WowRuleset.PvP,
            WowFaction.HORDE
        )
        assertTrue("Exported WoWSims JSON should round-trip cleanly", reimported.isSuccess)
        assertEquals("Marublade", reimported.getOrThrow().name)
    }

    @Test
    fun professionCostAndBuyWindowHeatmapAreValid() {
        val market = sampleMarket()
        val profCost = ProactiveSynthesizer.computeProfessionCost("Engineering", 1, 300, market, WowRegion.EU, WowRuleset.PvP)
        assertTrue("Engineering 1-300 should require reagents", profCost.reagents.isNotEmpty())
        assertTrue("Total cost should be positive", (profCost.totalCostCopper ?: 0L) > 0L)

        val lotus = market.getValue(13468)
        assertEquals(7, lotus.buyWindowMatrix.size)
        assertTrue(lotus.buyWindowMatrix.all { it.size == 6 })
        assertEquals(14, lotus.priceSeries7d.size)
    }
}
