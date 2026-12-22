package com.example

import com.example.data.ArmoryReportedStats
import com.example.data.ArmoryTalent
import com.example.data.ArmoryTalentTree
import com.example.data.CampfireMemory
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.PoiseZipImportResult
import com.example.data.PoiseZipImporter
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.decodePoisePackageJson
import com.example.data.decodePoiseSelectionsJson
import com.example.data.encodePoisePackageJson
import com.example.data.encodePoiseSelectionsJson
import com.example.data.gearScoreFor
import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DealScore
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.PoiseScaleDiffKind
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelStore
import com.example.data.UpgradeScanResult
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.PoiseImportState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.maruSwitchColors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@OptIn(ExperimentalCoroutinesApi::class)
class PoiseZipImportTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class FakeMultiCharRepo(
        initialCharacters: List<ForeverCharacter>,
        activeCharacterId: String
    ) : MaruRepository {
        private val prefs = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeCharacterId)
        )
        private val chars = MutableStateFlow(initialCharacters)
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
            prefs.update {
                (it ?: UserPreferences("local", "local")).copy(
                    defaultRegion = region.code,
                    defaultRuleset = ruleset.apiName,
                    defaultFaction = faction.name,
                    activeCharacterId = activeCharacterId ?: it?.activeCharacterId
                )
            }
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            chars.update { list -> list.filterNot { it.id == character.id } + character }
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> = Result.success(Unit)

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

    private fun buildZipBytes(entries: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (path, content) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun syntheticToc(version: String = "1.12.1"): String = """
        ## Interface: 16001
        ## Title: |cff33ff99Poise|r
        ## Notes: Synthetic test Poise package
        ## Author: Test Author
        ## Version: $version
        ## SavedVariables: PoiseDB
        ## Category: Equipment

        Core.lua
        Stats.lua
        Defaults.lua
        Scales.lua
        Upgrades.lua
    """.trimIndent()

    private fun syntheticDefaultsLua(
        revision: Int = 4,
        shamanEnhancementInt: Double = 0.5,
        shamanEnhancementSpellDamage: Double = 0.1,
        priestShadowSpellDamage: Double = 1.0,
        priestShadowCrit: Double = 10.0,
        extraBody: String = ""
    ): String = """
        local _, ns = ...

        ns.defaultsRevision = $revision

        ns.defaultScales = {
            SHAMAN = {
                {
                    key = "ELEMENTAL",
                    name = "Elemental",
                    tab = 1,
                    weights = {
                        SPELL_DAMAGE = 1,
                        HIT = 11,
                        CRIT = 11,
                        HASTE = 10,
                        INTELLECT = 0.65,
                        SPIRIT = 0.1,
                        MP5 = 0.8,
                        STAMINA = 0.15,
                    },
                },
                {
                    key = "ENHANCEMENT",
                    name = "Enhancement",
                    tab = 2,
                    leveling = true,
                    swing = 2.6,
                    weights = {
                        STRENGTH = 1,
                        AGILITY = 0.6,
                        ATTACK_POWER = 0.5,
                        INTELLECT = $shamanEnhancementInt,
                        SPIRIT = 0.1,
                        SPELL_DAMAGE = $shamanEnhancementSpellDamage,
                        MP5 = 0.3,
                        HIT = 10,
                        CRIT = 9.2,
                        EXPERTISE = 9.2,
                        WEAPON_SKILL = 2.3,
                        HASTE = 6.1,
                        MELEE_DPS = 4.6,
                        MELEE_HIT = 0.55,
                        STAMINA = 0.15,
                    },
                },
                {
                    key = "RESTORATION",
                    name = "Restoration",
                    tab = 3,
                    weights = {
                        HEALING = 1,
                        SPELL_DAMAGE = 0.1,
                        INTELLECT = 0.8,
                        SPIRIT = 0.35,
                        MP5 = 2.8,
                        CRIT = 6.5,
                        HASTE = 5,
                        STAMINA = 0.1,
                    },
                },
            },
            PRIEST = {
                {
                    key = "DISCIPLINE",
                    name = "Discipline",
                    tab = 1,
                    weights = {
                        HEALING = 1,
                        SPELL_DAMAGE = 0.15,
                        INTELLECT = 0.85,
                        SPIRIT = 0.65,
                        MP5 = 2.4,
                        CRIT = 6,
                        HASTE = 5,
                        STAMINA = 0.1,
                    },
                },
                {
                    key = "HOLY",
                    name = "Holy",
                    tab = 2,
                    weights = {
                        HEALING = 1,
                        SPELL_DAMAGE = 0.15,
                        INTELLECT = 0.8,
                        SPIRIT = 0.75,
                        MP5 = 2.6,
                        CRIT = 6,
                        HASTE = 5,
                        STAMINA = 0.1,
                    },
                },
                {
                    key = "SHADOW",
                    name = "Shadow",
                    tab = 3,
                    leveling = true,
                    weights = {
                        SPELL_DAMAGE = $priestShadowSpellDamage,
                        SHADOW_DAMAGE = 0.9,
                        HIT = 11,
                        CRIT = $priestShadowCrit,
                        HASTE = 9,
                        INTELLECT = 0.65,
                        SPIRIT = 0.35,
                        MP5 = 0.8,
                        STAMINA = 0.15,
                        RANGED_DPS = 1,
                    },
                },
                {
                    key = "SMITE",
                    name = "Smite",
                    match = "smite",
                    weights = {
                        SPELL_DAMAGE = 1,
                        HOLY_DAMAGE = 0.9,
                        HIT = 11,
                        CRIT = 10,
                        HASTE = 9,
                        INTELLECT = 0.65,
                        SPIRIT = 0.3,
                        MP5 = 0.8,
                        STAMINA = 0.15,
                    },
                },
            },
        }

        for _, scales in pairs(ns.defaultScales) do
            for _, scale in ipairs(scales) do
                if scale.weights.ARMOR == nil then
                    scale.weights.ARMOR = 0.01
                end
                scale.spell = scale.weights.SPELL_DAMAGE == 1 or scale.weights.HEALING == 1
                if scale.spell and scale.weights.MELEE_DPS == nil then
                    scale.weights.MELEE_DPS = 1
                end
            end
        end

        ns.talentWeights = {
            SHAMAN = {
                { talent = "mental dexterity", ranks = 3, add = { ENHANCEMENT = { INTELLECT = 0.35 } } },
                { talent = "mental quickness", ranks = 2, add = { ENHANCEMENT = { SPELL_DAMAGE = 0.25 } } },
            },
            PRIEST = {
                { talent = "spiritual guidance", ranks = 5, add = {
                    DISCIPLINE = { SPIRIT = 0.25 },
                    HOLY = { SPIRIT = 0.25 },
                    SHADOW = { SPIRIT = 0.25 },
                    SMITE = { SPIRIT = 0.25 },
                } },
                { talent = "mental strength", ranks = 5, add = {
                    DISCIPLINE = { INTELLECT = 0.1 },
                    HOLY = { INTELLECT = 0.1 },
                } },
            },
        }
        $extraBody
    """.trimIndent()

    private fun syntheticScalesLua(
        spellHitCap60: Double = 17.0,
        spellHitCapLvl: Double = 4.0,
        physicalHitCap60: Double = 8.0,
        physicalHitCapLvl: Double = 6.0,
        overrideHitCapBody: String? = null
    ): String {
        val hitCapFunc = overrideHitCapBody ?: """
            function Scales:HitCap()
                local sixty = UnitLevel("player") >= 60
                if self:HitKind() == "spell" then
                    return sixty and $spellHitCap60 or $spellHitCapLvl
                end
                return sixty and $physicalHitCap60 or $physicalHitCapLvl
            end
        """.trimIndent()

        return """
            local _, ns = ...
            local Scales = {}
            ns.Scales = Scales

            local LEVEL_SCALED = {
                HIT = true,
                CRIT = true,
                EXPERTISE = true,
                HASTE = true,
                WEAPON_SKILL = true,
                DEFENSE = true,
                DODGE = true,
                PARRY = true,
                BLOCK = true,
            }

            local MELEE_UNTIL = 20
            local WAND_LEVELLING = 2.5

            local DUAL_WIELD_BEYOND = 0.4
            local TANK_HEALTH = 6000
            local TANK_ARMOR = 6000
            local TANK_HEALTH_MAX = 2
            local HEALTH_PER_STAMINA = 15

            local SCHOOL_HIT = {
                PRIEST = { SHADOW = { talent = "shadow focus", perRank = 1, share = 1 } },
                MAGE = { ARCANE = { talent = "arcane focus", perRank = 1, share = 0.6 } },
            }

            $hitCapFunc
        """.trimIndent()
    }

    private fun buildValidPoiseZip(
        version: String = "1.12.1",
        revision: Int = 4,
        shamanEnhancementInt: Double = 0.5,
        shamanEnhancementSpellDamage: Double = 0.1,
        priestShadowSpellDamage: Double = 1.0,
        priestShadowCrit: Double = 10.0,
        enclosingFolder: String = "Poise/"
    ): ByteArray = buildZipBytes(
        mapOf(
            "${enclosingFolder}Poise.toc" to syntheticToc(version),
            "${enclosingFolder}Defaults.lua" to syntheticDefaultsLua(
                revision = revision,
                shamanEnhancementInt = shamanEnhancementInt,
                shamanEnhancementSpellDamage = shamanEnhancementSpellDamage,
                priestShadowSpellDamage = priestShadowSpellDamage,
                priestShadowCrit = priestShadowCrit
            ),
            "${enclosingFolder}Scales.lua" to syntheticScalesLua()
        )
    )

    private fun makeShaman(
        id: String = "char_shaman",
        level: Int = 60,
        spec: String = "Enhancement",
        equippedItems: List<EquippedSlotItem> = emptyList()
    ): ForeverCharacter = ForeverCharacter(
        id = id,
        name = "Thrallmar",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = spec,
        level = level,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equippedItems
    )

    private fun makePriest(
        id: String = "char_priest",
        level: Int = 60,
        spec: String = "Shadow",
        equippedItems: List<EquippedSlotItem> = emptyList()
    ): ForeverCharacter = ForeverCharacter(
        id = id,
        name = "Benedicta",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = spec,
        level = level,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equippedItems
    )

    @Test
    fun validPoiseZipImport_parsesTocVersionRevisionScalesTalentsAndScalingRules() {
        val zipBytes = buildValidPoiseZip(version = "1.12.1", revision = 4, enclosingFolder = "Poise/")
        val result = PoiseZipImporter.importFromBytes(
            zipBytes = zipBytes,
            sourceFileName = "Poise-1.12.1.zip",
            importedAtMs = 1_700_000_000_000L
        )
        assertTrue("Expected success, got $result", result is PoiseZipImportResult.Success)
        val pkg = (result as PoiseZipImportResult.Success).pkg

        assertEquals("1.12.1", pkg.addonVersion)
        assertEquals("16001", pkg.interfaceVersion)
        assertEquals(4, pkg.defaultsRevision)
        assertEquals(listOf("Core.lua", "Stats.lua", "Defaults.lua", "Scales.lua", "Upgrades.lua"), pkg.tocFileOrder)

        // Verify Shaman and Priest scales + post-loop static baselines (ARMOR = 0.01, spell MELEE_DPS = 1)
        val shamanScales = pkg.scalesFor(WowClass.SHAMAN)
        assertEquals(listOf("ELEMENTAL", "ENHANCEMENT", "RESTORATION"), shamanScales.map { it.key })
        val enh = pkg.findScale(WowClass.SHAMAN, "ENHANCEMENT")!!
        assertEquals(0.01, enh.weights["ARMOR"]!!, 1e-6)
        assertFalse(enh.spell)

        val priestScales = pkg.scalesFor(WowClass.PRIEST)
        assertEquals(listOf("DISCIPLINE", "HOLY", "SHADOW", "SMITE"), priestScales.map { it.key })
        val shadow = pkg.findScale(WowClass.PRIEST, "SHADOW")!!
        assertTrue(shadow.spell)
        assertEquals(1.0, shadow.weights["MELEE_DPS"]!!, 1e-6)

        // Verify talent rules and scaling rules
        assertEquals(2, pkg.talentWeightsByClass[WowClass.SHAMAN].orEmpty().size)
        assertEquals(2, pkg.talentWeightsByClass[WowClass.PRIEST].orEmpty().size)
        assertEquals(17.0, pkg.scalingRules.spellHitCap60, 1e-6)
        assertEquals(4.0, pkg.scalingRules.spellHitCapLeveling, 1e-6)
        assertEquals(8.0, pkg.scalingRules.physicalHitCap60, 1e-6)
        assertEquals(6.0, pkg.scalingRules.physicalHitCapLeveling, 1e-6)
        assertTrue(pkg.scalingRules.schoolHitRules.any { it.wowClass == WowClass.PRIEST && it.scaleKey == "SHADOW" && it.talent == "shadow focus" })

        // Verify local JSON persistence round-trip
        val encoded = encodePoisePackageJson(pkg)
        val decoded = decodePoisePackageJson(encoded)
        assertNotNull(decoded)
        assertEquals(pkg.addonVersion, decoded!!.addonVersion)
        assertEquals(pkg.defaultsRevision, decoded.defaultsRevision)
        assertEquals(pkg.totalScaleCount, decoded.totalScaleCount)
        assertEquals(pkg.scalingRules, decoded.scalingRules)

        val selections = mapOf("char_shaman" to CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENHANCEMENT"))
        assertEquals(selections, decodePoiseSelectionsJson(encodePoiseSelectionsJson(selections)))
    }

    @Test
    fun poiseScoring_appliesShamanTalentsAndLevelScalingStrictlyOnce_noDoubleApplication() {
        val pkg = (PoiseZipImporter.importFromBytes(buildValidPoiseZip()) as PoiseZipImportResult.Success).pkg
        val shaman60 = makeShaman(level = 60, spec = "Enhancement")
        val savedWithTalents = SavedArmoryProfileRecord(
            armoryUrl = "https://example.com/shaman",
            locale = "en-gb",
            characterId = shaman60.id,
            cachedCharacter = shaman60,
            lastSuccessfulImportMs = 1_700_000_000_000L,
            reportedStats = ArmoryReportedStats(hitPct = 5.0),
            talentTrees = listOf(
                ArmoryTalentTree(
                    id = "enhancement",
                    name = "Enhancement",
                    spent = 5,
                    talents = listOf(
                        ArmoryTalent(id = 1, name = "Mental Dexterity", rank = 3),
                        ArmoryTalent(id = 2, name = "Mental Quickness", rank = 2)
                    )
                )
            )
        )

        val scorer60 = gearScoreFor(
            character = shaman60,
            config = SimConfig(leveling = false, levelingMode = false),
            saved = savedWithTalents,
            intent = CharacterPlayIntent.AUTO,
            poisePackage = pkg,
            poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENHANCEMENT")
        )
        assertTrue(scorer60.isUsingPoiseWeights)

        // Base INTELLECT = 0.5 + Mental Dexterity (3/3) = 0.35 -> 0.85 exact (NOT doubled with Maru's native formula!)
        val intRing = CharacterStats(intellect = 10.0)
        val intDelta = scorer60.compare(CharacterStats(), intRing, currentHit = 5.0, slot = GearSlot.FINGER1)!!.sumOf { it.second }
        assertEquals(8.5, intDelta, 1e-4)

        // Base SPELL_DAMAGE = 0.1 + Mental Quickness (2/2) = 0.25 -> 0.35 exact
        val spRing = CharacterStats(spellPower = 10.0)
        val spDelta = scorer60.compare(CharacterStats(), spRing, currentHit = 5.0, slot = GearSlot.FINGER1)!!.sumOf { it.second }
        assertEquals(3.5, spDelta, 1e-4)

        // Level 30 Enhancement: LEVEL_SCALED multiplies HIT (10 * 30/60 = 5.0) once, physical hit cap = 6%
        val shaman30 = makeShaman(level = 30, spec = "Enhancement")
        val scorer30 = gearScoreFor(
            character = shaman30,
            config = SimConfig(leveling = true, levelingMode = true),
            saved = null,
            intent = CharacterPlayIntent.AUTO,
            poisePackage = pkg,
            poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENHANCEMENT")
        )
        // Going from 5% hit -> 7% hit with 6% cap yields 1% effective hit * 5.0 = 5.0 pts
        val hitDeltaLvl30 = scorer30.compare(CharacterStats(), CharacterStats(hitPct = 2.0), currentHit = 5.0, slot = GearSlot.FINGER1)!!.sumOf { it.second }
        assertEquals(5.0, hitDeltaLvl30, 1e-4)
    }

    @Test
    fun poiseScoring_appliesPriestTalentsWandScalingAndShadowFocusOnce() {
        val pkg = (PoiseZipImporter.importFromBytes(buildValidPoiseZip()) as PoiseZipImportResult.Success).pkg

        // 1) Holy Priest Lv 60 with Spiritual Guidance 5/5 (+0.25 Spirit) + Mental Strength 5/5 (+0.10 Int)
        val holyPriest = makePriest(id = "char_holy", level = 60, spec = "Holy")
        val holySaved = SavedArmoryProfileRecord(
            armoryUrl = "https://example.com/holy",
            locale = "en-gb",
            characterId = holyPriest.id,
            cachedCharacter = holyPriest,
            lastSuccessfulImportMs = 1_700_000_000_000L,
            talentTrees = listOf(
                ArmoryTalentTree(
                    id = "holy",
                    name = "Holy",
                    spent = 10,
                    talents = listOf(
                        ArmoryTalent(id = 10, name = "Spiritual Guidance", rank = 5),
                        ArmoryTalent(id = 11, name = "Mental Strength", rank = 5)
                    )
                )
            )
        )
        val holyScorer = gearScoreFor(
            character = holyPriest,
            config = SimConfig(leveling = false, levelingMode = false),
            saved = holySaved,
            intent = CharacterPlayIntent.AUTO,
            poisePackage = pkg,
            poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "HOLY")
        )
        // Base HOLY Spirit = 0.75 + 0.25 = 1.00; Base Int = 0.80 + 0.10 = 0.90 (applied strictly once)
        assertEquals(10.0, holyScorer.compare(CharacterStats(), CharacterStats(spirit = 10.0), currentHit = null, slot = GearSlot.FINGER1)!!.sumOf { it.second }, 1e-4)
        assertEquals(9.0, holyScorer.compare(CharacterStats(), CharacterStats(intellect = 10.0), currentHit = null, slot = GearSlot.FINGER1)!!.sumOf { it.second }, 1e-4)

        // 2) Leveling Shadow Priest Lv 20 with wand equipped + Shadow Focus 3/5 (3% shadow hit, cap 4% while leveling)
        val wandEquipped = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 5208,
            name = "Smoldering Wand",
            itemLevel = 15,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(weaponDps = 18.0)
        )
        val shadowPriest20 = makePriest(id = "char_shadow20", level = 20, spec = "Shadow", equippedItems = listOf(wandEquipped))
        val shadowSaved = SavedArmoryProfileRecord(
            armoryUrl = "https://example.com/shadow20",
            locale = "en-gb",
            characterId = shadowPriest20.id,
            cachedCharacter = shadowPriest20,
            lastSuccessfulImportMs = 1_700_000_000_000L,
            reportedStats = ArmoryReportedStats(hitPct = 0.0),
            talentTrees = listOf(
                ArmoryTalentTree(
                    id = "shadow",
                    name = "Shadow",
                    spent = 3,
                    talents = listOf(ArmoryTalent(id = 20, name = "Shadow Focus", rank = 3))
                )
            )
        )
        val shadowScorer20 = gearScoreFor(
            character = shadowPriest20,
            config = SimConfig(leveling = true, levelingMode = true),
            saved = shadowSaved,
            intent = CharacterPlayIntent.AUTO,
            poisePackage = pkg,
            poiseSelection = CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "SHADOW")
        )
        // Wand DPS at Lv 20: WAND_LEVELLING = 2.5 * base RANGED_DPS (1.0) = 2.5 per DPS
        val wandDelta = shadowScorer20.compare(CharacterStats(weaponDps = 18.0), CharacterStats(weaponDps = 22.0), currentHit = 0.0, slot = GearSlot.RANGED)!!.sumOf { it.second }
        assertEquals(10.0, wandDelta, 1e-4)

        // Caster melee DPS drops to 0 when wand is equipped
        val staffMeleeDelta = shadowScorer20.compare(CharacterStats(weaponDps = 10.0), CharacterStats(weaponDps = 20.0), currentHit = 0.0, slot = GearSlot.MAIN_HAND)!!.sumOf { it.second }
        assertEquals(0.0, staffMeleeDelta, 1e-4)

        // Spell HIT at Lv 20: base 11 * (20/60)^2 = 11/9. With Shadow Focus 3% and leveling cap 4%,
        // adding +2% hit from base 0% yields only 1% effective hit (3->4%), NOT 2%!
        val hitDelta = shadowScorer20.compare(CharacterStats(), CharacterStats(hitPct = 2.0), currentHit = 0.0, slot = GearSlot.FINGER1)!!.sumOf { it.second }
        assertEquals(11.0 / 9.0, hitDelta, 1e-4)
    }

    @Test
    fun balanceUpdateZip_showsChangedScales_preservesSelections_andUpdatesGearAndCampfireTogether() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val shaman = makeShaman(id = "char_shaman", level = 45, spec = "Enhancement")
            val priest = makePriest(id = "char_priest", level = 45, spec = "Shadow")
            val repo = FakeMultiCharRepo(listOf(shaman, priest), activeCharacterId = shaman.id)
            val store = InMemoryPersonalStore()

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                autoFetchOnInit = false,
                tickIntervalMs = 0L,
                clockMillis = { 1_700_000_000_000L }
            )
            vmStore.put("vm", vm)
            val collector = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            runCurrent()

            // 1. Import initial Poise v1.12.1 (rev 4) and confirm
            val v1Zip = buildValidPoiseZip(
                version = "1.12.1",
                revision = 4,
                shamanEnhancementInt = 0.5,
                priestShadowSpellDamage = 1.0
            )
            vm.previewPoiseZipImport(v1Zip, "Poise-1.12.1.zip")
            runCurrent()
            assertNotNull(vm.uiState.value.pendingPoiseImport)
            assertEquals("1.12.1", vm.uiState.value.pendingPoiseImport!!.diff.incomingVersion)
            vm.confirmPendingPoiseImport()
            runCurrent()

            // Enable Poise weights for BOTH Shaman and Priest with explicit scales
            vm.setUsePoiseWeights(shaman.id, true)
            vm.setPoiseScaleKey(shaman.id, "ENHANCEMENT")
            vm.setUsePoiseWeights(priest.id, true)
            vm.setPoiseScaleKey(priest.id, "SHADOW")
            runCurrent()

            val v1Pkg = vm.uiState.value.poisePackage!!
            val v1ShamanScorer = gearScoreFor(
                character = shaman,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = v1Pkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            val intScoreV1 = v1ShamanScorer.compare(CharacterStats(), CharacterStats(intellect = 20.0), currentHit = null, slot = GearSlot.FINGER1)!!.sumOf { it.second }
            assertEquals(10.0, intScoreV1, 1e-4)

            // 2. Import newer Poise v1.13.0 (rev 5) with balance changes to Shaman Enhancement + Priest Shadow
            val v2Zip = buildValidPoiseZip(
                version = "1.13.0",
                revision = 5,
                shamanEnhancementInt = 1.25,
                priestShadowSpellDamage = 1.35
            )
            vm.previewPoiseZipImport(v2Zip, "Poise-1.13.0.zip")
            runCurrent()

            val pendingUpdate = vm.uiState.value.pendingPoiseImport
            assertNotNull(pendingUpdate)
            assertEquals("1.12.1", pendingUpdate!!.diff.previousVersion)
            assertEquals("1.13.0", pendingUpdate.diff.incomingVersion)
            assertEquals(4, pendingUpdate.diff.previousDefaultsRevision)
            assertEquals(5, pendingUpdate.diff.incomingDefaultsRevision)
            assertTrue(
                pendingUpdate.diff.changedScales.any {
                    it.wowClass == WowClass.SHAMAN && it.scaleKey == "ENHANCEMENT" && it.changeKind == PoiseScaleDiffKind.UPDATED
                }
            )
            assertTrue(
                pendingUpdate.diff.changedScales.any {
                    it.wowClass == WowClass.PRIEST && it.scaleKey == "SHADOW" && it.changeKind == PoiseScaleDiffKind.UPDATED
                }
            )

            // Confirm update -> selections MUST stay preserved, weights MUST update immediately
            vm.confirmPendingPoiseImport()
            runCurrent()

            assertNull(vm.uiState.value.pendingPoiseImport)
            assertEquals("1.13.0", vm.uiState.value.poisePackage?.addonVersion)
            assertEquals(5, vm.uiState.value.poisePackage?.defaultsRevision)
            assertEquals(
                CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "ENHANCEMENT"),
                store.state.value.poiseSelectionFor(shaman.id)
            )
            assertEquals(
                CharacterPoiseSelection(usePoiseWeights = true, selectedScaleKey = "SHADOW"),
                store.state.value.poiseSelectionFor(priest.id)
            )

            // Gear and Campfire resolve the exact same Poise scorer and updated Intellect weight (20 * 1.25 = 25.0)
            val v2Pkg = vm.uiState.value.poisePackage!!
            val gearScorer = gearScoreFor(
                character = shaman,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = v2Pkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            val campfireScorer = gearScoreFor(
                character = shaman,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = v2Pkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            assertEquals(gearScorer.profile.id, campfireScorer.profile.id)
            val intScoreV2 = gearScorer.compare(CharacterStats(), CharacterStats(intellect = 20.0), currentHit = null, slot = GearSlot.FINGER1)!!.sumOf { it.second }
            assertEquals(25.0, intScoreV2, 1e-4)
            assertNotEquals(intScoreV1, intScoreV2, 1e-4)

            // Verify shared AH catalog scoring & CampfireMemory gear evaluation both use the updated Poise weights
            val testMarket = mapOf(
                13103 to MarketItemSnapshot(
                    itemId = 13103,
                    name = "Pads of the Venom Spider",
                    category = "Armor",
                    rarity = ItemRarity.RARE,
                    minBuyoutCopper = 50_000L,
                    marketAvg7dCopper = 50_000L,
                    quantity = 2,
                    volatilityPct = 5.0,
                    pctVsAvg = 0.0,
                    dealScore = DealScore.FAIR,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    sourceLabel = "AHLedger live",
                    marketValueCopper = 50_000L,
                    marketMedianCopper = 50_000L
                )
            )
            val ahScanV1 = scoreCatalogAhGearOffers(
                character = shaman,
                config = vm.uiState.value.simConfig,
                saved = null,
                intent = CharacterPlayIntent.AUTO,
                marketItems = testMarket,
                poisePackage = v1Pkg,
                poiseSelection = store.state.value.poiseSelectionFor(shaman.id)
            )
            val ahScanV2 = scoreCatalogAhGearOffers(
                character = shaman,
                config = vm.uiState.value.simConfig,
                saved = null,
                intent = CharacterPlayIntent.AUTO,
                marketItems = testMarket,
                poisePackage = v2Pkg,
                poiseSelection = store.state.value.poiseSelectionFor(shaman.id)
            )
            assertNotNull(ahScanV1)
            assertNotNull(ahScanV2)
            assertTrue(ahScanV1!!.profileLabel.contains("Enhancement"))
            assertTrue(ahScanV2!!.profileLabel.contains("Enhancement"))

            val beforeHero = shaman.copy(
                equippedItems = listOf(
                    EquippedSlotItem(GearSlot.FINGER1, 1, "Old Ring", 35, ItemRarity.UNCOMMON, stats = CharacterStats(intellect = 2.0))
                )
            )
            val afterHero = shaman.copy(
                equippedItems = listOf(
                    EquippedSlotItem(GearSlot.FINGER1, 2, "New Ring", 45, ItemRarity.RARE, stats = CharacterStats(intellect = 12.0))
                )
            )
            val eval = CampfireMemory(latest = afterHero, previous = beforeHero, observed = 1_700_000_000_000L)
                .evaluateEachChange(
                    config = vm.uiState.value.simConfig,
                    intent = CharacterPlayIntent.AUTO,
                    savedProfile = null,
                    poisePackage = v2Pkg,
                    poiseSelection = store.state.value.poiseSelectionFor(shaman.id)
                )
            assertEquals(1, eval.size)
            assertEquals(12.5, eval.first().second.primaryVerdict.deltaPoints!!, 1e-4)

            collector.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun rejectedImports_returnClearErrors_andPreserveLastWorkingPoiseProfileAndSelections() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val shaman = makeShaman(id = "char_shaman", level = 60, spec = "Enhancement")
            val repo = FakeMultiCharRepo(listOf(shaman), activeCharacterId = shaman.id)
            val store = InMemoryPersonalStore()
            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                autoFetchOnInit = false,
                tickIntervalMs = 0L,
                clockMillis = { 1_700_000_000_000L }
            )
            vmStore.put("vm", vm)
            val collector = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            runCurrent()

            // Establish a working v1.12.1 profile + active selection
            vm.previewPoiseZipImport(buildValidPoiseZip(version = "1.12.1", revision = 4), "Poise-1.12.1.zip")
            runCurrent()
            vm.confirmPendingPoiseImport()
            vm.setUsePoiseWeights(shaman.id, true)
            vm.setPoiseScaleKey(shaman.id, "ENHANCEMENT")
            runCurrent()

            val workingPkg = vm.uiState.value.poisePackage!!
            val workingSel = vm.uiState.value.activePoiseSelection

            // 1. Non-ZIP file
            vm.previewPoiseZipImport("not a zip archive".toByteArray(), "bad.txt")
            runCurrent()
            assertNotNull(vm.uiState.value.poiseImportError)
            assertNull(vm.uiState.value.pendingPoiseImport)
            assertEquals(workingPkg, vm.uiState.value.poisePackage)
            assertEquals(workingSel, vm.uiState.value.activePoiseSelection)

            // 2. Missing Defaults.lua
            val missingDefaults = buildZipBytes(
                mapOf(
                    "Poise/Poise.toc" to syntheticToc("1.14.0"),
                    "Poise/Scales.lua" to syntheticScalesLua()
                )
            )
            assertTrue(PoiseZipImporter.importFromBytes(missingDefaults) is PoiseZipImportResult.Error)

            // 3. Path traversal entry
            val traversalZip = buildZipBytes(
                mapOf(
                    "../Poise.toc" to syntheticToc("1.14.0"),
                    "Poise/Defaults.lua" to syntheticDefaultsLua(),
                    "Poise/Scales.lua" to syntheticScalesLua()
                )
            )
            assertTrue(PoiseZipImporter.importFromBytes(traversalZip) is PoiseZipImportResult.Error)

            // 4. Unsupported dynamic Lua call inside weights table
            val dynamicWeightsZip = buildZipBytes(
                mapOf(
                    "Poise/Poise.toc" to syntheticToc("1.14.0"),
                    "Poise/Defaults.lua" to syntheticDefaultsLua().replace("STRENGTH = 1,", "STRENGTH = ComputeDynamicWeight(),") ,
                    "Poise/Scales.lua" to syntheticScalesLua()
                )
            )
            vm.previewPoiseZipImport(dynamicWeightsZip, "Poise-dynamic.zip")
            runCurrent()
            assertNotNull(vm.uiState.value.poiseImportError)
            assertNull(vm.uiState.value.pendingPoiseImport)
            assertEquals(workingPkg, vm.uiState.value.poisePackage)
            assertEquals(workingSel, vm.uiState.value.activePoiseSelection)

            // 5. Unknown field in ns.talentWeights
            val unknownTalentFieldZip = buildZipBytes(
                mapOf(
                    "Poise/Poise.toc" to syntheticToc("1.14.0"),
                    "Poise/Defaults.lua" to syntheticDefaultsLua().replace(
                        """ranks = 3, add = { ENHANCEMENT = { INTELLECT = 0.35 } }""",
                        """ranks = 3, multiply = 1.5, add = { ENHANCEMENT = { INTELLECT = 0.35 } }"""
                    ),
                    "Poise/Scales.lua" to syntheticScalesLua()
                )
            )
            assertTrue(PoiseZipImporter.importFromBytes(unknownTalentFieldZip) is PoiseZipImportResult.Error)

            // 6. Rewritten uninterpretable HitCap() in Scales.lua
            val rewrittenHitCapZip = buildZipBytes(
                mapOf(
                    "Poise/Poise.toc" to syntheticToc("1.14.0"),
                    "Poise/Defaults.lua" to syntheticDefaultsLua(),
                    "Poise/Scales.lua" to syntheticScalesLua(
                        overrideHitCapBody = """
                            function Scales:HitCap()
                                return self:CustomFormula(UnitLevel("player"))
                            end
                        """.trimIndent()
                    )
                )
            )
            vm.previewPoiseZipImport(rewrittenHitCapZip, "Poise-rewritten-hitcap.zip")
            runCurrent()
            assertNotNull(vm.uiState.value.poiseImportError)
            assertNull(vm.uiState.value.pendingPoiseImport)
            assertEquals("1.12.1", vm.uiState.value.poisePackage?.addonVersion)
            assertEquals(workingSel, vm.uiState.value.activePoiseSelection)

            collector.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun poiseZipImport_loadingStateTransitionsCleanly_throughReadingParsingRecalculatingAndSuccess() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val shaman = makeShaman(id = "char_shaman", level = 52, spec = "Enhancement")
            val repo = FakeMultiCharRepo(listOf(shaman), activeCharacterId = shaman.id)
            val store = InMemoryPersonalStore()
            val scanDeferred = CompletableDeferred<UpgradeScanResult?>()

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                autoFetchOnInit = false,
                tickIntervalMs = 0L,
                clockMillis = { 1_700_000_000_000L },
                upgradeScanRunner = { _, _, _, _, _ -> scanDeferred.await() }
            )
            vmStore.put("vm", vm)
            val collector = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            runCurrent()

            assertEquals(PoiseImportState.Idle, vm.uiState.value.poiseImportState)
            assertFalse(vm.uiState.value.isImportingPoiseZip)

            // 1. Document picker starts reading ZIP -> immediately shows Importing state
            vm.beginPoiseZipImport("Importing Poise ZIP…")
            runCurrent()
            assertTrue(vm.uiState.value.isImportingPoiseZip)
            assertEquals(
                PoiseImportState.Importing("Importing Poise ZIP…"),
                vm.uiState.value.poiseImportState
            )

            // 2. Preview parsed -> returns to Idle while confirmation dialog is open
            val validZip = buildValidPoiseZip(version = "1.12.1", revision = 4)
            vm.previewPoiseZipImport(validZip, "Poise-1.12.1.zip")
            runCurrent()
            assertFalse(vm.uiState.value.isImportingPoiseZip)
            assertEquals(PoiseImportState.Idle, vm.uiState.value.poiseImportState)
            assertNotNull(vm.uiState.value.pendingPoiseImport)

            // 3. Confirm import -> stays in Importing while recalculating AH upgrades
            vm.confirmPendingPoiseImport()
            runCurrent()
            assertTrue(vm.uiState.value.isImportingPoiseZip)
            assertEquals(
                PoiseImportState.Importing("Parsing scales & recalculating…"),
                vm.uiState.value.poiseImportState
            )
            assertNull(vm.uiState.value.pendingPoiseImport)

            // 4. Recalculation completes -> transitions to Success and clears isImportingPoiseZip
            scanDeferred.complete(null)
            runCurrent()
            assertFalse(vm.uiState.value.isImportingPoiseZip)
            val expectedSummary = "Imported Poise v1.12.1 · Defaults rev 4"
            assertEquals(PoiseImportState.Success(expectedSummary), vm.uiState.value.poiseImportState)
            assertEquals(expectedSummary, vm.uiState.value.poiseImportStatus)

            // Dismissing confirmation returns to Idle
            vm.clearPoiseImportStatus()
            runCurrent()
            assertEquals(PoiseImportState.Idle, vm.uiState.value.poiseImportState)
            assertNull(vm.uiState.value.poiseImportStatus)

            // 5. Failed import transitions Importing -> Error while preserving working v1.12.1 profile
            vm.beginPoiseZipImport("Importing Poise ZIP…")
            runCurrent()
            assertTrue(vm.uiState.value.isImportingPoiseZip)
            vm.previewPoiseZipImport("corrupt-bytes".toByteArray(), "bad.zip")
            runCurrent()
            assertFalse(vm.uiState.value.isImportingPoiseZip)
            assertTrue(vm.uiState.value.poiseImportState is PoiseImportState.Error)
            assertNotNull(vm.uiState.value.poiseImportError)
            assertEquals("1.12.1", vm.uiState.value.poisePackage?.addonVersion)

            vm.clearPoiseImportError()
            runCurrent()
            assertEquals(PoiseImportState.Idle, vm.uiState.value.poiseImportState)
            assertNull(vm.uiState.value.poiseImportError)

            collector.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun gearScreenPoiseCard_disablesControlsWhileImporting_showsProgressAndConfirmation_andUsesDistinctDarkSwitchColors() {
        val shaman = makeShaman(id = "char_shaman", level = 52, spec = "Enhancement")
        val simConfig = SimConfig(leveling = true, levelingMode = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(shaman, simConfig, emptyMap())
        val imported = (PoiseZipImporter.importFromBytes(
            buildValidPoiseZip(version = "1.12.1", revision = 4),
            sourceFileName = "Poise-1.12.1.zip"
        ) as PoiseZipImportResult.Success).pkg

        val listState = LazyListState()
        var importState by mutableStateOf<PoiseImportState>(PoiseImportState.Idle)
        var isBusy by mutableStateOf(false)
        var capturedDarkSwitchColors: androidx.compose.material3.SwitchColors? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                capturedDarkSwitchColors = maruSwitchColors()
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = shaman,
                                characters = listOf(shaman),
                                simConfig = simConfig,
                                simResult = simResult,
                                poisePackage = imported,
                                activePoiseSelection = CharacterPoiseSelection(
                                    usePoiseWeights = false,
                                    selectedScaleKey = null
                                ),
                                poiseImportState = importState,
                                poiseImportStatus = (importState as? PoiseImportState.Success)?.summary,
                                isImportingPoiseZip = isBusy
                            ),
                            listState = listState,
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            onImportPoiseZip = {},
                            onSetUsePoiseWeights = {},
                            onSetPoiseScaleKey = {},
                            onClearPoiseImportStatus = { importState = PoiseImportState.Idle }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Dark-mode Switch colors must keep thumb distinct from track in enabled & disabled states
        val darkColors = capturedDarkSwitchColors!!
        assertNotEquals(darkColors.checkedThumbColor, darkColors.checkedTrackColor)
        assertNotEquals(darkColors.uncheckedThumbColor, darkColors.uncheckedTrackColor)
        assertNotEquals(darkColors.checkedTrackColor, darkColors.uncheckedTrackColor)
        assertNotEquals(darkColors.disabledCheckedThumbColor, darkColors.disabledCheckedTrackColor)
        assertNotEquals(darkColors.disabledUncheckedThumbColor, darkColors.disabledUncheckedTrackColor)

        // Scroll to How gear is scored card while Idle
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithTag("gear_poise_controls", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_switch_poise_weights").assertIsEnabled()
        composeRule.onNodeWithTag("gear_import_poise_zip").assertIsEnabled()
        composeRule.onNodeWithTag("gear_poise_importing_indicator", useUnmergedTree = true).assertDoesNotExist()

        // Transition to Importing: freeze clock so indeterminate CircularProgressIndicator stays deterministic
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.runOnIdle {
                isBusy = true
                importState = PoiseImportState.Importing("Importing Poise ZIP…")
            }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("gear_poise_importing_indicator", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithText("Importing Poise ZIP…", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("gear_switch_poise_weights").assertIsNotEnabled()
            composeRule.onNodeWithTag("gear_import_poise_zip").assertIsNotEnabled()

            // Transition to Success: progress hides, confirmation shows, and controls re-enable
            composeRule.runOnIdle {
                isBusy = false
                importState = PoiseImportState.Success("Imported Poise v1.12.1 · Defaults rev 4")
            }
            composeRule.waitForIdle()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.waitForIdle()
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("gear_poise_importing_indicator", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("gear_poise_import_success", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Imported Poise v1.12.1 · Defaults rev 4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("gear_switch_poise_weights").assertIsEnabled()
        composeRule.onNodeWithTag("gear_import_poise_zip").assertIsEnabled()
    }

    @Test
    fun characterSwitch_withImportedPoiseZip_preservesPerCharacterToggle_supportsPriestScales_andGuardsMissingClasses() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            val drugFreeyth = makeShaman(id = "char_drug_freeyth", level = 52, spec = "Enhancement")
                .copy(name = "Drug Freeyth")
            val witaPargur = makePriest(id = "char_wita_pargur", level = 20, spec = "Shadow")
                .copy(name = "Wita Pargur")
            val repo = FakeMultiCharRepo(listOf(drugFreeyth, witaPargur), activeCharacterId = drugFreeyth.id)
            val store = InMemoryPersonalStore()

            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                personalStore = store,
                autoFetchOnInit = false,
                tickIntervalMs = 0L,
                clockMillis = { 1_700_000_000_000L }
            )
            vmStore.put("vm", vm)
            val collector = backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
            runCurrent()

            // Import Poise v1.12.1 (Defaults rev 4) and enable for Drug Freeyth only
            vm.previewPoiseZipImport(buildValidPoiseZip(version = "1.12.1", revision = 4), "Poise-1.12.1.zip")
            runCurrent()
            vm.confirmPendingPoiseImport()
            runCurrent()
            vm.setUsePoiseWeights(drugFreeyth.id, true)
            runCurrent()

            val importedPkg = vm.uiState.value.poisePackage!!
            // Verify PRIEST scales are present in Poise v1.12.1 rev 4
            val priestScales = importedPkg.scalesFor(WowClass.PRIEST)
            assertEquals(listOf("DISCIPLINE", "HOLY", "SHADOW", "SMITE"), priestScales.map { it.key })

            // Drug Freeyth has Poise ON
            assertEquals(drugFreeyth.id, vm.uiState.value.activeCharacter?.id)
            assertTrue(vm.uiState.value.activePoiseSelection.usePoiseWeights)
            val drugScorer = gearScoreFor(
                character = drugFreeyth,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = importedPkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            assertTrue(drugScorer.isUsingPoiseWeights)
            assertEquals("ENHANCEMENT", drugScorer.poiseContext?.scaleKey)

            // Switch to Wita Pargur (Lv 20 Priest) -> per-character toggle starts OFF (Maru weights)
            vm.selectCharacter(witaPargur.id)
            runCurrent()
            assertEquals(witaPargur.id, vm.uiState.value.activeCharacter?.id)
            assertFalse(vm.uiState.value.activePoiseSelection.usePoiseWeights)
            val witaMaruScorer = gearScoreFor(
                character = witaPargur,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = importedPkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            assertFalse(witaMaruScorer.isUsingPoiseWeights)
            assertEquals(9.0, witaMaruScorer.profile.baseWeights.critPct, 1e-4)
            assertEquals(8.0, witaMaruScorer.profile.baseWeights.hastePct, 1e-4)
            assertEquals(2.8, witaMaruScorer.profile.wandDpsWeight, 1e-4)

            // Enable Poise weights for Wita Pargur -> switches cleanly to Poise Lv 20 Shadow weights
            vm.setUsePoiseWeights(witaPargur.id, true)
            runCurrent()
            assertTrue(vm.uiState.value.activePoiseSelection.usePoiseWeights)
            val witaPoiseScorer = gearScoreFor(
                character = witaPargur,
                config = vm.uiState.value.simConfig,
                saved = vm.uiState.value.savedArmoryProfile,
                intent = vm.uiState.value.activePlayIntent,
                poisePackage = importedPkg,
                poiseSelection = vm.uiState.value.activePoiseSelection
            )
            assertTrue(witaPoiseScorer.isUsingPoiseWeights)
            assertEquals("SHADOW", witaPoiseScorer.poiseContext?.scaleKey)
            assertEquals(10.0 / 9.0, witaPoiseScorer.profile.baseWeights.critPct, 1e-4)
            assertEquals(1.0, witaPoiseScorer.profile.baseWeights.hastePct, 1e-4)
            assertEquals(2.5, witaPoiseScorer.profile.wandDpsWeight, 1e-4)

            // Switching Drug Freeyth <-> Wita Pargur preserves each character's own toggle independently
            vm.setUsePoiseWeights(drugFreeyth.id, false)
            vm.selectCharacter(drugFreeyth.id)
            runCurrent()
            assertFalse(vm.uiState.value.activePoiseSelection.usePoiseWeights)

            vm.selectCharacter(witaPargur.id)
            runCurrent()
            assertTrue(vm.uiState.value.activePoiseSelection.usePoiseWeights)

            // Guard: if imported package lacks scales for a class, enabling Poise for that character stays false
            val packageMissingPriest = importedPkg.copy(
                scalesByClass = importedPkg.scalesByClass - WowClass.PRIEST
            )
            store.savePoisePackage(packageMissingPriest)
            runCurrent()
            vm.setUsePoiseWeights(witaPargur.id, true)
            runCurrent()
            assertFalse(vm.uiState.value.activePoiseSelection.usePoiseWeights)

            collector.cancel()
        } finally {
            vmStore.clear()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun characterSwitchOnGearScreen_updatesPoiseToggleStatusActiveScorerAndWeights() {
        val drugFreeyth = makeShaman(id = "char_drug_freeyth", level = 52, spec = "Enhancement")
            .copy(name = "Drug Freeyth")
        val witaPargur = makePriest(id = "char_wita_pargur", level = 20, spec = "Shadow")
            .copy(name = "Wita Pargur")
        val fullPkg = (PoiseZipImporter.importFromBytes(
            buildValidPoiseZip(version = "1.12.1", revision = 4),
            sourceFileName = "Poise-1.12.1.zip"
        ) as PoiseZipImportResult.Success).pkg

        val listState = LazyListState()
        var activeHero by mutableStateOf(drugFreeyth)
        var poisePkg by mutableStateOf(fullPkg)
        var selections by mutableStateOf(
            mapOf(drugFreeyth.id to CharacterPoiseSelection(usePoiseWeights = true))
        )
        var capturedColors: androidx.compose.material3.SwitchColors? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = activeHero.wowClass, useClassColor = false) {
                capturedColors = maruSwitchColors()
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(activeHero.wowClass, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        val activeSel = selections[activeHero.id] ?: CharacterPoiseSelection()
                        val activeConfig = SimConfig(
                            leveling = activeHero.level < 60,
                            levelingMode = activeHero.level < 60,
                            bossLevelDelta = if (activeHero.level < 60) 0 else 3
                        )
                        val activeSimResult = SimEngine.simulate(activeHero, activeConfig, emptyMap())
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = activeHero,
                                characters = listOf(drugFreeyth, witaPargur),
                                simConfig = activeConfig,
                                simResult = activeSimResult,
                                poisePackage = poisePkg,
                                activePoiseSelection = activeSel
                            ),
                            listState = listState,
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            onImportPoiseZip = {},
                            onSetUsePoiseWeights = { enabled ->
                                selections = selections + (activeHero.id to activeSel.copy(usePoiseWeights = enabled))
                            },
                            onSetPoiseScaleKey = { key ->
                                selections = selections + (activeHero.id to activeSel.copy(usePoiseWeights = true, selectedScaleKey = key))
                            }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Verify Switch contrast for all 4 states (enabled/disabled × checked/unchecked)
        val colors = capturedColors!!
        assertNotEquals(colors.checkedThumbColor, colors.checkedTrackColor)
        assertNotEquals(colors.uncheckedThumbColor, colors.uncheckedTrackColor)
        assertNotEquals(colors.disabledCheckedThumbColor, colors.disabledCheckedTrackColor)
        assertNotEquals(colors.disabledUncheckedThumbColor, colors.disabledUncheckedTrackColor)

        val maruPriestCritPts = "${"%.2f".format(9.0)} pts"
        val maruPriestWandPts = "${"%.2f".format(2.8)} pts"
        val poisePriestCritPts = "${"%.2f".format(10.0 / 9.0)} pts"
        val poisePriestWandPts = "${"%.2f".format(2.5)} pts"

        // 1. Drug Freeyth starts with Poise ON
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithTag("gear_switch_poise_weights")
            .assertIsEnabled()
            .assertIsOn()
        composeRule.onNodeWithTag("gear_poise_status_caption", useUnmergedTree = true)
            .assertTextContains("On for Drug Freeyth", substring = true)
        composeRule.onNodeWithTag("gear_active_scorer_footer", useUnmergedTree = true)
            .assertTextContains("Active scorer: Poise weights v1.12.1 (rev 4)", substring = true)

        // 2. Switch to Wita Pargur (Lv 20 Priest) -> toggle is enabled & OFF with Maru Priest weights
        composeRule.runOnIdle { activeHero = witaPargur }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithTag("gear_switch_poise_weights")
            .assertIsEnabled()
            .assertIsOff()
        composeRule.onNodeWithTag("gear_poise_status_caption", useUnmergedTree = true)
            .assertTextContains("Off for Wita Pargur (per-character)", substring = true)
        composeRule.onNodeWithTag("gear_active_scorer_footer", useUnmergedTree = true)
            .assertTextContains("Active scorer: Maru Forever stat weight model", substring = true)
        composeRule.onNode(
            hasText(maruPriestCritPts) and hasAnyAncestor(hasTestTag("gear_weight_row_Crit")),
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNode(
            hasText(maruPriestWandPts) and hasAnyAncestor(hasTestTag("gear_weight_row_Wand DPS")),
            useUnmergedTree = true
        ).assertExists()

        // 3. Tap Poise switch ON for Wita Pargur -> active scorer, caption & rendered weights switch to Poise Shadow
        composeRule.onNodeWithTag("gear_switch_poise_weights").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_switch_poise_weights")
            .assertIsEnabled()
            .assertIsOn()
        composeRule.onNodeWithTag("gear_poise_status_caption", useUnmergedTree = true)
            .assertTextContains("On for Wita Pargur · Shadow (Auto)", substring = true)
        composeRule.onNodeWithTag("gear_active_scorer_footer", useUnmergedTree = true)
            .assertTextContains("Active scorer: Poise weights v1.12.1 (rev 4) · Shadow", substring = true)
        composeRule.onNode(
            hasText(poisePriestCritPts) and hasAnyAncestor(hasTestTag("gear_weight_row_Crit")),
            useUnmergedTree = true
        ).assertExists()
        composeRule.onNode(
            hasText(poisePriestWandPts) and hasAnyAncestor(hasTestTag("gear_weight_row_Wand DPS")),
            useUnmergedTree = true
        ).assertExists()

        // 4. If imported package lacks Priest scales -> toggle disables cleanly with explicit reason & Maru weights
        composeRule.runOnIdle {
            poisePkg = fullPkg.copy(scalesByClass = fullPkg.scalesByClass - WowClass.PRIEST)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_switch_poise_weights")
            .assertIsNotEnabled()
            .assertIsOff()
        composeRule.onNodeWithTag("gear_poise_status_caption", useUnmergedTree = true)
            .assertTextContains("Unavailable for Priest", substring = true)
        composeRule.onNodeWithTag("gear_active_scorer_footer", useUnmergedTree = true)
            .assertTextContains("Active scorer: Maru Forever stat weight model", substring = true)
        composeRule.onNode(
            hasText(maruPriestCritPts) and hasAnyAncestor(hasTestTag("gear_weight_row_Crit")),
            useUnmergedTree = true
        ).assertExists()
    }
}
