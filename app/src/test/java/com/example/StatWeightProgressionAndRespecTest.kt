package com.example

import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearScoringProfiles
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatWeightProgressionAndRespecTest {

    private fun testHero(
        wowClass: WowClass = WowClass.SHAMAN,
        spec: String = "Enhancement",
        level: Int = 45
    ) = ForeverCharacter(
        id = "hero_${wowClass.name.lowercase()}_$level",
        name = "MaruTest",
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE
    )

    @Test
    fun levelingProgression_transitionsFromLevelingToMaxLevelAndEvolvesWeights() {
        val hero35 = testHero(WowClass.MAGE, "Frost", level = 35)
        val hero60 = testHero(WowClass.MAGE, "Frost", level = 60)

        val profile35 = GearScoringProfiles.resolve(hero35, GearScoreRole.CASTER, leveling = true)
        val profile60 = GearScoringProfiles.resolve(hero60, GearScoreRole.CASTER, leveling = false)

        assertEquals("mage_frost", profile35.id)
        assertEquals("mage_frost", profile60.id)
        assertTrue(
            "Level 35 leveling wand DPS weight (${profile35.wandDpsWeight}) should exceed level 60 endgame wand DPS weight (${profile60.wandDpsWeight})",
            profile35.wandDpsWeight > profile60.wandDpsWeight
        )
        assertTrue(
            "Level 35 leveling stamina weight (${profile35.baseWeights.stamina}) should exceed level 60 endgame stamina weight (${profile60.baseWeights.stamina})",
            profile35.baseWeights.stamina > profile60.baseWeights.stamina
        )
    }

    @Test
    fun level60Respec_and_talentChanges_immediatelyUpdateStatWeights() {
        val shamanHealAt60 = testHero(WowClass.SHAMAN, "Restoration", level = 60)
        val shamanEnhAt60 = testHero(WowClass.SHAMAN, "Enhancement", level = 60)

        val healProfile = GearScoringProfiles.resolve(shamanHealAt60, GearScoreRole.HEALER, leveling = false)
        val enhProfile = GearScoringProfiles.resolve(shamanEnhAt60, GearScoreRole.PHYSICAL, leveling = false)

        assertEquals("shaman_restoration", healProfile.id)
        assertEquals("shaman_enhancement", enhProfile.id)
        assertTrue(healProfile.baseWeights.healingPower > 0.0)
        assertEquals(0.0, healProfile.baseWeights.strength, 1e-6)
        assertTrue(enhProfile.baseWeights.strength > 0.0)

        // Verify talent ranks dynamically scale weights in GearScore
        val config = SimConfig(leveling = false, bossLevelDelta = 3)
        val scZeroTalents = GearScore.forCharacter(
            shamanEnhAt60, config,
            ranks = mapOf(134216 to 0, 134205 to 0, 134202 to 0),
            talentsAvailable = true
        )
        val scFullTalents = GearScore.forCharacter(
            shamanEnhAt60, config,
            ranks = mapOf(134216 to 3, 134205 to 2, 134202 to 5),
            talentsAvailable = true
        )

        val deltaZero = scZeroTalents.compare(CharacterStats(intellect = 20.0), CharacterStats(intellect = 40.0), currentHit = 6.0)!!.sumOf { it.second }
        val deltaFull = scFullTalents.compare(CharacterStats(intellect = 20.0), CharacterStats(intellect = 40.0), currentHit = 6.0)!!.sumOf { it.second }

        assertTrue(
            "Ranked Mental Dexterity + Mental Quickness talents must increase Intellect point value ($deltaFull > $deltaZero)",
            deltaFull > deltaZero
        )
    }
}
