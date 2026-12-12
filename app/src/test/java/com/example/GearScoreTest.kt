package com.example

import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.*
import org.junit.Assert.*
import org.junit.Test

class GearScoreTest {
    private val base = ForeverCharacter("test", "Test", WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE,
        WowClass.SHAMAN, "Enhancement", 52, 45, CharacterSourceType.BLIZZARD_ARMORY)
    private val zero = CharacterStats()
    private fun score(hero: ForeverCharacter = base, ranks: Map<Int,Int> = emptyMap()) =
        GearScore.forCharacter(hero, SimConfig(bossLevelDelta=0), ranks)

    @Test fun intellectIncludesOnlyInvestedTalentConversions() {
        fun gain(ranks: Map<Int,Int>) = score(ranks=ranks).compare(zero, CharacterStats(intellect=10.0), null)!!.sumOf { it.second }
        assertEquals(3.5, gain(emptyMap()), 0.0001)
        assertEquals(5.15, gain(mapOf(134216 to 1)), 0.0001)
        assertEquals(9.55, gain(mapOf(134216 to 3, 134205 to 2)), 0.0001)
    }

    @Test fun hitUsesRemainingCapAndUnknownHitDoesNotBecomeZero() {
        val new = CharacterStats(hitPct=2.0)
        assertNull(score().compare(zero, new, null))
        assertEquals(13.0, score().compare(zero, new, 4.0)!!.sumOf { it.second }, 0.0001)
        assertTrue(score().compare(zero, new, 5.0)!!.isEmpty())
    }

    @Test fun everySelectableSpecHasPositiveUsefulWeights() {
        for (cls in WowClass.entries) for (spec in cls.specs) {
            val hero = base.copy(wowClass=cls, spec=spec)
            val gear = CharacterStats(agility=2.0, strength=2.0, spellPower=2.0, healingPower=2.0)
            assertTrue("$cls $spec", score(hero).compare(zero, gear, null)!!.sumOf { it.second } > 0)
        }
    }

    @Test fun hunterAndPriestTalentIdsAreClassScoped() {
        val ranks = mapOf(134473 to 5, 135383 to 5)
        val hunter = base.copy(wowClass=WowClass.HUNTER, spec="Marksmanship")
        val priest = base.copy(wowClass=WowClass.PRIEST, spec="Holy")
        fun diff(hero: ForeverCharacter, stat: CharacterStats) =
            score(hero,ranks).compare(zero,stat,null)!!.sumOf { it.second } -
                score(hero).compare(zero,stat,null)!!.sumOf { it.second }
        assertEquals(5.0, diff(hunter,CharacterStats(intellect=10.0)), 0.0001)
        assertEquals(2.7, diff(priest,CharacterStats(spirit=10.0)), 0.0001)
        assertEquals(0.0, diff(base,CharacterStats(intellect=10.0)), 0.0001)
    }

    @Test fun pawnPercentageGainAndEmptySlotSafety() {
        // Normal positive upgrade: (112 - 100) / 100 * 100 = +12%
        val pct = GearScore.computeGainPercent(equippedScore = 100.0, candidateScore = 112.0)
        assertEquals(12.0, pct, 0.0001)
        assertEquals("+12%", GearScore.formatGainPercentBadge(pct))

        // Fractional < 10% formatting keeps one decimal when non-integer, integer when whole
        assertEquals("+4.5%", GearScore.formatGainPercentBadge(4.5))
        assertEquals("+5%", GearScore.formatGainPercentBadge(5.0))
        assertEquals("+0%", GearScore.formatGainPercentBadge(0.01))
        assertEquals("-8.5%", GearScore.formatGainPercentBadge(-8.5))
        assertEquals("-15%", GearScore.formatGainPercentBadge(-15.0))

        // Empty slot safety (equippedScore <= 0.0 -> +100% rather than dividing by zero)
        val emptyPct = GearScore.computeGainPercent(equippedScore = 0.0, candidateScore = 24.5)
        assertEquals(100.0, emptyPct, 0.0001)
        assertEquals("+100%", GearScore.formatGainPercentBadge(emptyPct))

        // explainSwap populates equippedScore, candidateScore, and gainPercent
        val oldGear = CharacterStats(strength = 10.0)
        val newGear = CharacterStats(strength = 15.0)
        val swap = score().explainSwap(oldGear, newGear, currentHit = 0.0, slot = GearSlot.CHEST)!!
        assertTrue(swap.equippedScore > 0.0)
        assertTrue(swap.candidateScore > swap.equippedScore)
        assertEquals(50.0, swap.gainPercent, 0.01)
        assertEquals("+50%", GearScore.formatGainPercentBadge(swap.gainPercent))

        val emptySwap = score().explainSwap(CharacterStats(), newGear, currentHit = 0.0, slot = GearSlot.FINGER1)!!
        assertEquals(0.0, emptySwap.equippedScore, 0.0001)
        assertTrue(emptySwap.candidateScore > 0.0)
        assertEquals(100.0, emptySwap.gainPercent, 0.0001)

        // scoreCatalogAhGearOffers propagates equippedScore, candidateScore, and pctGain
        val ahBoeItem = ForeverCatalog.gearCatalog.first {
            it.acquireType == ItemAcquireType.AH_BOE && WowClass.SHAMAN in it.suitableClasses && it.requiredLevel <= 52
        }
        val market = mapOf(
            ahBoeItem.itemId to MarketItemSnapshot(
                itemId = ahBoeItem.itemId,
                name = ahBoeItem.name,
                category = "Gear",
                rarity = ahBoeItem.rarity,
                minBuyoutCopper = 50_000L,
                marketAvg7dCopper = 55_000L,
                quantity = 2,
                volatilityPct = 5.0,
                pctVsAvg = -9.0,
                dealScore = null,
                provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                observedRegion = WowRegion.EU,
                observedRuleset = WowRuleset.Normal,
                observedAtEpochMs = 1_796_560_000_000L,
                sourceLabel = "AHledger"
            )
        )
        val scan = scoreCatalogAhGearOffers(
            character = base,
            config = SimConfig(leveling = true, bossLevelDelta = 0),
            saved = null,
            intent = CharacterPlayIntent.AUTO,
            marketItems = market,
            observedFallbackMs = 1_796_560_000_000L
        )
        assertNotNull(scan)
        val offer = scan!!.offers.first()
        assertEquals(0.0, offer.equippedScore, 0.0001)
        assertTrue(offer.candidateScore > 0.0)
        assertEquals(100.0, offer.gainPercent, 0.0001)
    }
}
