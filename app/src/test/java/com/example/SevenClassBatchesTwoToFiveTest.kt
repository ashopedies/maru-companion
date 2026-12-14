package com.example.domain

import com.example.data.CampfireMemory
import com.example.data.HearthCompanion
import com.example.ui.components.specMicroIconSpec
import com.example.ui.screens.resolveCampfireHeroAlignment
import androidx.compose.ui.BiasAlignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SevenClassBatchesTwoToFiveTest {

    private fun hero(
        wowClass: WowClass,
        spec: String,
        level: Int = 60,
        equipped: List<EquippedSlotItem> = emptyList(),
        stats: CharacterStats = CharacterStats(stamina = 150.0, armor = 4200.0, defense = 80.0)
    ) = ForeverCharacter(
        id = "test_${wowClass.name.lowercase()}_${spec.lowercase()}_$level",
        name = "Hero${wowClass.displayName}",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.ALLIANCE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = equipped,
        baseStats = stats
    )

    @Test
    fun tankCapsUseLevelingVsLv60BossDefenseAndCompactTwoMetrics() {
        val lvl42ProtWar = hero(WowClass.WARRIOR, "Protection", level = 42)
        val lvlCaps = SimEngine.computeStatCaps(
            character = lvl42ProtWar,
            stats = CharacterStats(defense = 10.0, armor = 2800.0, hitPct = 3.0),
            config = SimConfig(bossLevelDelta = 2, leveling = true)
        )
        val defLvl = lvlCaps.first { it.label.startsWith("Defense") }
        assertEquals("Defense", defLvl.label)
        assertEquals(42 * 5.0 + 15.0, defLvl.capPct, 0.01)
        assertTrue(defLvl.isRawNumber)
        assertEquals(2, lvlCaps.count { it.showInCollapsed })
        assertTrue(lvlCaps.any { it.label == "Melee Hit Cap" && !it.showInCollapsed })

        val lv60ProtWar = hero(WowClass.WARRIOR, "Protection", level = 60)
        val bossCaps = SimEngine.computeStatCaps(
            character = lv60ProtWar,
            stats = CharacterStats(defense = 140.0, armor = 6500.0, dodgePct = 10.0, parryPct = 10.0, blockPct = 15.0, hitPct = 6.0),
            config = SimConfig(bossLevelDelta = 3, leveling = false)
        )
        val defBoss = bossCaps.first { it.label.startsWith("Defense") }
        assertEquals("Defense (vs Lv 63)", defBoss.label)
        assertEquals(440.0, defBoss.capPct, 0.01)
        assertFalse(defBoss.isUnderCap)
        assertEquals(2, bossCaps.count { it.showInCollapsed })
        assertEquals(listOf("Defense (vs Lv 63)", "Avoidance"), bossCaps.filter { it.showInCollapsed }.map { it.label })
        assertEquals("Tank Defense & Threat Caps", GearUpgradeBrowser.simCapSummaryTitle(bossCaps))

        val bearDruid = hero(WowClass.DRUID, "Feral", level = 60)
        val bearCaps = SimEngine.computeStatCaps(
            character = bearDruid,
            stats = CharacterStats(armor = 5200.0, defense = 80.0, hitPct = 5.0),
            config = SimConfig(bossLevelDelta = 3, leveling = false),
            intent = CharacterPlayIntent.TANK
        )
        assertEquals(listOf("Defense (vs Lv 63)", "Mitigation"), bearCaps.filter { it.showInCollapsed }.map { it.label })

        val protPal = hero(WowClass.PALADIN, "Protection", level = 60)
        val palCaps = SimEngine.computeStatCaps(
            character = protPal,
            stats = CharacterStats(armor = 6200.0, defense = 110.0, hitPct = 4.0),
            config = SimConfig(bossLevelDelta = 3, leveling = false)
        )
        assertEquals(2, palCaps.count { it.showInCollapsed })
        assertTrue(palCaps.any { it.label == "Spell Hit (Judgements)" && !it.showInCollapsed })
    }

    @Test
    fun meleeCritLabeledExplicitlyAndDruidDownrankFiltersByRole() {
        val rogue = hero(WowClass.ROGUE, "Combat", level = 60)
        val rogueCaps = SimEngine.computeStatCaps(
            character = rogue,
            stats = CharacterStats(agility = 290.0, critPct = 10.0, hitPct = 9.0),
            config = SimConfig(bossLevelDelta = 3)
        )
        val critCap = rogueCaps.first { it.label == "Melee Crit" }
        assertEquals(20.0, critCap.currentPct, 0.05)

        val retPal = hero(WowClass.PALADIN, "Retribution", level = 60)
        val retCaps = SimEngine.computeStatCaps(
            character = retPal,
            stats = CharacterStats(agility = 100.0, critPct = 10.0, hitPct = 5.0),
            config = SimConfig(bossLevelDelta = 3)
        )
        assertTrue(retCaps.any { it.label == "Spell Hit (Judgements)" })
        assertTrue(retCaps.any { it.label == "Melee Crit" })

        val restoDruid = hero(WowClass.DRUID, "Restoration", level = 60)
        val restoSpells = SimEngine.computeDownrankTable(restoDruid, CharacterStats(healingPower = 400.0))
        assertTrue(restoSpells.any { it.spellName == "Healing Touch" })
        assertTrue(restoSpells.any { it.spellName == "Rejuvenation" })
        assertFalse(restoSpells.any { it.spellName == "Wrath" || it.spellName == "Starfire" })

        val balanceDruid = hero(WowClass.DRUID, "Balance", level = 60)
        val balanceSpells = SimEngine.computeDownrankTable(balanceDruid, CharacterStats(spellPower = 350.0))
        assertTrue(balanceSpells.any { it.spellName == "Wrath" })
        assertTrue(balanceSpells.any { it.spellName == "Starfire" })
        assertFalse(balanceSpells.any { it.spellName == "Healing Touch" })

        val feralDruid = hero(WowClass.DRUID, "Feral", level = 60)
        assertTrue(SimEngine.computeDownrankTable(feralDruid, CharacterStats()).isEmpty())
    }

    @Test
    fun progressiveLevelingScalingUpdatesNonShamanPriestClassesWithoutTouchingShamanBaseline() {
        val lvl25War = hero(WowClass.WARRIOR, "Arms", level = 25)
        val lvl45War = hero(WowClass.WARRIOR, "Arms", level = 45)
        val lvl60War = hero(WowClass.WARRIOR, "Arms", level = 60)

        val p25 = GearScoringProfiles.resolve(lvl25War, GearScoreRole.PHYSICAL, leveling = true)
        val p45 = GearScoringProfiles.resolve(lvl45War, GearScoreRole.PHYSICAL, leveling = true)
        val p60 = GearScoringProfiles.resolve(lvl60War, GearScoreRole.PHYSICAL, leveling = false)

        assertTrue(p25.baseWeights.hitPct < p45.baseWeights.hitPct)
        assertTrue(p45.baseWeights.hitPct < p60.baseWeights.hitPct)
        assertTrue(p25.baseWeights.stamina > p45.baseWeights.stamina)

        // Tank marginal weights & raw stat deltas expose defensive stats
        val protScorer = GearScore.forCharacter(hero(WowClass.WARRIOR, "Protection", 60), SimConfig(), emptyMap())
        val marginalNames = protScorer.marginalWeights(currentHit = 4.0).map { it.first }
        assertTrue("Defense" in marginalNames)
        assertTrue("Dodge" in marginalNames)
        assertTrue("Parry" in marginalNames)
        val rawDeltas = computeRawStatDeltaLines(
            old = CharacterStats(),
            new = CharacterStats(defense = 10.0, dodgePct = 2.0, blockValue = 30.0)
        )
        assertTrue(rawDeltas.any { it.contains("Defense") })
        assertTrue(rawDeltas.any { it.contains("Dodge") })
        assertTrue(rawDeltas.any { it.contains("Block Value") })
    }

    @Test
    fun quietTalentDisclosuresOnlySurfaceWhenRankPositiveAndTalentsScaleHitAndCrit() {
        val frostMage = hero(WowClass.MAGE, "Frost", level = 60)
        val noTalents = GearScore.forCharacter(frostMage, SimConfig(bossLevelDelta = 3), emptyMap(), talentsAvailable = false)
        assertNull(noTalents.activeTalentDisclosure(frostMage))
        assertNotNull(noTalents.talentDisclosure(frostMage))

        val zeroTalents = GearScore.forCharacter(frostMage, SimConfig(bossLevelDelta = 3), emptyMap(), talentsAvailable = true)
        assertNull(zeroTalents.activeTalentDisclosure(frostMage))
        assertTrue(zeroTalents.talentDisclosure(frostMage).orEmpty().contains("confirmed"))

        val activeMage = GearScore.forCharacter(
            hero = frostMage,
            config = SimConfig(bossLevelDelta = 3),
            ranks = emptyMap(),
            talentsAvailable = true,
            talentNames = mapOf("Elemental Precision" to 3, "Ice Shards" to 5)
        )
        assertEquals(10.0, activeMage.hitCap, 0.01)
        val activeLine = activeMage.activeTalentDisclosure(frostMage)
        assertNotNull(activeLine)
        assertTrue(activeLine!!.contains("Elemental Precision 3/3"))
        assertTrue(activeLine.contains("Ice Shards 5/5"))

        val baseCritVal = zeroTalents.compare(CharacterStats(), CharacterStats(critPct = 1.0), currentHit = 0.0)!!.sumOf { it.second }
        val activeCritVal = activeMage.compare(CharacterStats(), CharacterStats(critPct = 1.0), currentHit = 0.0)!!.sumOf { it.second }
        assertTrue(activeCritVal > baseCritVal)

        val rogue = hero(WowClass.ROGUE, "Combat", level = 60)
        val activeRogue = GearScore.forCharacter(
            hero = rogue,
            config = SimConfig(bossLevelDelta = 3),
            ranks = emptyMap(),
            talentsAvailable = true,
            talentNames = mapOf("Precision" to 5, "Weapon Expertise" to 2)
        )
        assertEquals(4.0, activeRogue.hitCap, 0.01)
        assertTrue(activeRogue.activeTalentDisclosure(rogue).orEmpty().contains("Precision 5/5"))
    }

    @Test
    fun armorTransitionSoonLevelAndWeaponSpeedPropagationWorkInWhatIfAndBrowser() {
        val lvl39War = hero(
            WowClass.WARRIOR,
            "Arms",
            level = 39,
            equipped = listOf(
                EquippedSlotItem(
                    slot = GearSlot.MAIN_HAND,
                    itemId = 90001,
                    name = "Fast 2H",
                    itemLevel = 38,
                    rarity = ItemRarity.RARE,
                    stats = CharacterStats(weaponDps = 32.0),
                    weaponSpeedSec = 2.6
                )
            )
        )
        val plateHelmLv40 = CatalogItem(
            itemId = 90010,
            name = "Plate Battlehelm",
            slot = GearSlot.HEAD,
            itemLevel = 45,
            requiredLevel = 40,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Scarlet Monastery",
            bossOrQuestName = "Herod",
            suitableClasses = setOf(WowClass.WARRIOR, WowClass.PALADIN),
            expectedOutscaleLevel = 52,
            stats = CharacterStats(strength = 14.0, stamina = 12.0, armor = 380.0),
            armorType = ArmorType.PLATE
        )
        val slow2h = CatalogItem(
            itemId = 90011,
            name = "Slow Ravager",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 42,
            requiredLevel = 39,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Scarlet Monastery",
            bossOrQuestName = "Herod",
            suitableClasses = setOf(WowClass.WARRIOR),
            expectedOutscaleLevel = 50,
            stats = CharacterStats(weaponDps = 32.0),
            weaponType = WeaponType.TWO_HAND_AXE,
            weaponSpeedSec = 3.6,
            isTwoHanded = true
        )
        val scorer = GearScore.forCharacter(lvl39War, SimConfig(leveling = true), emptyMap())
        val browserEntries = GearUpgradeBrowser.buildDungeonCatalogEntries(
            character = lvl39War,
            scorer = scorer,
            currentHit = 0.0,
            maxSoonLevels = 3,
            catalog = listOf(plateHelmLv40, slow2h)
        )
        assertTrue("Lv 39 Warrior should see soon Lv 40 Plate item", browserEntries.any { it.offer.item.itemId == plateHelmLv40.itemId })
        val slowEntry = browserEntries.firstOrNull { it.offer.item.itemId == slow2h.itemId }
        assertNotNull("Same DPS but slower 2H must score as upgrade via slowMainHandFactor", slowEntry)
        assertTrue(slowEntry!!.displayedDelta > 10.0)

        // What-If must filter out invalid plate for Mage even if suitableClasses accidentally listed it
        val mage = hero(WowClass.MAGE, "Frost", level = 60)
        val rogueThrown = CatalogItem(
            itemId = 90012,
            name = "Deadly Throwing Star",
            slot = GearSlot.RANGED,
            itemLevel = 55,
            requiredLevel = 50,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Test",
            bossOrQuestName = "Test",
            suitableClasses = setOf(WowClass.ROGUE, WowClass.MAGE),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(agility = 5.0)
        )
        assertEquals(GearEquipmentSubtype.THROWN, ClassEquipmentRules.resolveWeaponSubtype(rogueThrown))
        val mageWhatIf = filterWhatIfSlotCandidates(
            character = mage,
            slot = GearSlot.RANGED,
            scorer = GearScore.forCharacter(mage, SimConfig(), emptyMap()),
            currentHit = 0.0,
            catalog = listOf(rogueThrown)
        )
        assertTrue("Mage What-If must reject Thrown weapon", mageWhatIf.isEmpty())
    }

    @Test
    fun craftingStaplesCoverAllFiveNonAlchemyProfessionsWithZeroDuplicatesAndMatchTsv() {
        val specs = MakeGoldEngine.defaultCraftSpecs
        assertEquals("defaultCraftSpecs must have zero duplicate finishedItemIds", specs.size, specs.map { it.finishedItemId }.toSet().size)

        val byProf = specs.groupBy { it.profession }
        for (prof in listOf("Enchanting", "Blacksmithing", "Tailoring", "Leatherworking", "Engineering")) {
            val count = byProf[prof].orEmpty().size
            assertTrue("$prof should have at least 6 staples (got $count)", count >= 6)
        }

        // Cross-check every added staple against app/src/main/assets/profession_recipes.tsv when available
        val tsvFile = listOf(
            File("src/main/assets/profession_recipes.tsv"),
            File("app/src/main/assets/profession_recipes.tsv")
        ).firstOrNull { it.exists() }
        if (tsvFile != null) {
            val tsvByFinishedId = tsvFile.readLines().drop(1).mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 7) return@mapNotNull null
                val outId = parts[4].toIntOrNull() ?: return@mapNotNull null
                val outQty = parts[5].toIntOrNull() ?: 1
                val reagents = parts[6].split(',').mapNotNull { token ->
                    val kv = token.split(':')
                    if (kv.size == 2) kv[0].toIntOrNull()?.let { id -> kv[1].toIntOrNull()?.let { q -> id to q } } else null
                }
                Triple(parts[1], outId, outQty to reagents)
            }.groupBy { it.second }

            val curatedIds = listOf(
                20748, 20747, 20746, 12810, 11287, 11288,
                12404, 12643, 12644, 12645, 7969, 15872, 16206,
                14048, 14046, 14342, 14155, 19682, 19683, 19684,
                15062, 15564, 15407, 18510, 15088, 4265,
                10646, 18641, 15993, 4390, 10548, 15997, 18283
            )
            curatedIds.forEach { id ->
                val spec = specs.firstOrNull { it.finishedItemId == id }
                assertNotNull("Curated staple $id missing from defaultCraftSpecs", spec)
                val matches = tsvByFinishedId[id].orEmpty()
                assertTrue("Curated staple $id missing from profession_recipes.tsv", matches.isNotEmpty())
                val matched = matches.any { (prof, _, pair) ->
                    prof.equals(spec!!.profession, ignoreCase = true) &&
                        pair.first == spec.confirmedOutputQuantity &&
                        pair.second.toSet() == spec.reagents.toSet()
                }
                assertTrue("Curated staple $id (${spec!!.name}) reagents/qty mismatch vs TSV", matched)
            }
        }
    }

    @Test
    fun allTwentySevenSpecsHaveExplicitMicroIconsAndNeutralCampfireFraming() {
        val all27 = WowClass.entries.flatMap { cls -> cls.specs.map { cls to it } }
        assertEquals(27, all27.size)
        all27.forEach { (cls, spec) ->
            val iconSpec = specMicroIconSpec(spec, cls)
            assertTrue(
                "${cls.displayName} $spec should have descriptive contentDescription (got ${iconSpec.contentDescription})",
                iconSpec.contentDescription.contains(spec.substringBefore(" "), ignoreCase = true) ||
                    iconSpec.contentDescription.endsWith("spec")
            )
        }

        // Campfire hero alignment preserves Shaman/Priest and frames the other 7 classes consistently
        assertEquals(BiasAlignment(0.24f, -0.82f), resolveCampfireHeroAlignment(WowClass.SHAMAN, true))
        assertEquals(BiasAlignment(0.04f, -0.82f), resolveCampfireHeroAlignment(WowClass.PRIEST, true))
        for (cls in listOf(WowClass.WARRIOR, WowClass.PALADIN, WowClass.HUNTER, WowClass.ROGUE, WowClass.MAGE, WowClass.WARLOCK, WowClass.DRUID)) {
            assertEquals(BiasAlignment(0f, -0.82f), resolveCampfireHeroAlignment(cls, true))
        }

        // Neutral wand milestone copy (no hardcoded gendered pronoun)
        val oldWand = EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 13, ItemRarity.UNCOMMON, stats = CharacterStats(weaponDps = 11.3))
        val newWand = EquippedSlotItem(GearSlot.RANGED, 11288, "Greater Magic Wand", 18, ItemRarity.UNCOMMON, stats = CharacterStats(weaponDps = 17.5))
        val priestBefore = hero(WowClass.PRIEST, "Shadow", level = 18, equipped = listOf(oldWand))
        val priestAfter = priestBefore.copy(equippedItems = listOf(newWand))
        val memory = CampfireMemory(
            latest = priestAfter,
            previous = priestBefore,
            observed = 1_700_000_000_000L
        )
        val (memories, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memory,
            config = SimConfig(leveling = true),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertTrue(memories.isNotEmpty())
        assertFalse(memories.first().headline.contains(" her ", ignoreCase = true))
        assertTrue(memories.first().headline.contains("replaced a wand", ignoreCase = true))
    }
}
