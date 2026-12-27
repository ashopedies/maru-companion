package com.example.domain

import kotlin.math.max
import kotlin.math.min

enum class UpgradeActivity(val label: String) {
    SOLO("Solo now"), DUNGEON("Running a dungeon"), BUY("Buy within budget"), WORLD("World drops")
}

data class SimConfig(
    val fightStyle: FightStyle = FightStyle.PATCHWERK,
    val fightDurationSec: Int = 180,
    val bossLevelDelta: Int = 3, // +3 = Level 63 Raid Boss
    val buffFlags: Set<String> = setOf("FOOD", "ELIXIR"),
    val upgradeActivity: UpgradeActivity = UpgradeActivity.SOLO,
    val dungeon: String? = null,
    val budgetGold: Int = 1,
    val leveling: Boolean = false,
    val levelingMode: Boolean? = null
)

val UpgradeCandidateResult.gainPerGold: Double?
    get() = ahPriceCopper?.takeIf { it > 0 }?.let { metricDelta * 10_000.0 / it }

object SimEngine {
    const val AH_SHORTLIST_SIZE = 5

    val availableBuffs: List<Pair<String, String>> = listOf(
        "FLASK" to "Raid Flask",
        "ELIXIR" to "Mongoose / Arcane Elixir",
        "FOOD" to "Raid Food Buff",
        "WORLD" to "Rallying Cry / World Buff",
        "OIL" to "Weapon Oil / Stone"
    )

    fun simulate(
        character: ForeverCharacter,
        config: SimConfig,
        marketMap: Map<Int, MarketItemSnapshot> = emptyMap(),
        whatIfSlot: GearSlot? = null,
        whatIfItem: CatalogItem? = null,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): SimResult {
        val baseTotalStats = aggregateStats(character, config, null, null, intent)
        val metricUnit = resolveMetricUnit(character, intent)
        val baselineScore = evaluateCombatModel(character, baseTotalStats, config, intent)

        val activeStats = if (whatIfSlot != null && whatIfItem != null) {
            aggregateStats(character, config, whatIfSlot, whatIfItem, intent)
        } else {
            baseTotalStats
        }
        val activeScore = evaluateCombatModel(character, activeStats, config, intent)

        // Dynamic Stat Weights via finite-difference marginal perturbation on ACTIVE stats
        val weights = computeDynamicStatWeights(character, activeStats, config, activeScore, intent)
        val caps = computeStatCaps(character, activeStats, config, intent = intent)

        // Next 10 Level-Aware Upgrades (1-60 + Endgame) with longevity tags & BoE AH Gold/DPS
        val nextTen = computeNextTenUpgrades(
            character = character,
            config = config,
            baselineScore = baselineScore,
            metricUnit = metricUnit,
            marketMap = marketMap,
            intent = intent
        )

        return SimResult(
            primaryScore = activeScore,
            metricUnit = metricUnit,
            totalStats = activeStats,
            statCaps = caps,
            dynamicWeights = weights,
            nextTenUpgrades = nextTen,
            whatIfLabel = if (whatIfSlot != null && whatIfItem != null) "${whatIfSlot.shortLabel}: ${whatIfItem.name}" else null,
            whatIfDelta = if (whatIfSlot != null && whatIfItem != null) activeScore - baselineScore else 0.0
        )
    }

    fun computeDownrankTable(
        character: ForeverCharacter,
        currentStats: CharacterStats,
        whatIfStats: CharacterStats? = null,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): List<DownrankSpellRow> {
        val classSpells = ForeverCatalog.spellRankCatalog.filter {
            it.wowClass == character.wowClass && it.learnedLevel <= character.level
        }
        val primaryRole = GearScore.resolveRoles(character, intent).firstOrNull()
        val learnedSpells = when (character.wowClass) {
            WowClass.DRUID -> when (primaryRole) {
                GearScoreRole.HEALER -> classSpells.filter { it.isHealing }
                GearScoreRole.CASTER -> classSpells.filter { !it.isHealing }
                else -> emptyList()
            }
            WowClass.PALADIN -> when (primaryRole) {
                GearScoreRole.HEALER -> classSpells.filter { it.isHealing }
                else -> emptyList()
            }
            else -> classSpells
        }
        if (learnedSpells.isEmpty()) return emptyList()

        fun computeOutputs(spell: SpellRankSpec, stats: CharacterStats): Pair<Double, Double> {
            val baseCoeff = (spell.castTimeSec.coerceIn(1.5, 3.5)) / 3.5
            val sub20Penalty = if (spell.learnedLevel < 20) {
                (1.0 - (20 - spell.learnedLevel) * 0.0375).coerceAtLeast(0.0)
            } else {
                1.0
            }
            val downrankPenalty = if (character.level > 0) {
                ((spell.learnedLevel + 11.0) / character.level.toDouble()).coerceIn(0.0, 1.0)
            } else {
                1.0
            }
            val effectiveCoeff = baseCoeff * sub20Penalty * downrankPenalty
            val bonusPower = if (spell.isHealing) {
                maxOf(stats.healingPower, stats.spellPower)
            } else {
                stats.spellPower
            }
            val avg = spell.baseAvg + bonusPower * effectiveCoeff
            val opm = avg / spell.manaCost.coerceAtLeast(1)
            return avg to opm
        }

        val rawRows = learnedSpells.map { spell ->
            val (avg, opm) = computeOutputs(spell, currentStats)
            val ops = avg / spell.castTimeSec.coerceAtLeast(0.1)
            val whatIfOpm = whatIfStats?.let { computeOutputs(spell, it).second }

            DownrankSpellRow(
                spellName = spell.spellName,
                rank = spell.rank,
                manaCost = spell.manaCost,
                castTimeSec = spell.castTimeSec,
                avgOutput = avg,
                outputPerMana = opm,
                outputPerSec = ops,
                isBestEfficiency = false,
                learnedLevel = spell.learnedLevel,
                whatIfOutputPerMana = whatIfOpm,
                isMaxRank = false
            )
        }

        val bySpell = rawRows.groupBy { it.spellName }
        val bestPerSpell = bySpell.mapValues { (_, rows) ->
            rows.maxWithOrNull(
                compareBy<DownrankSpellRow> { it.outputPerMana }
                    .thenBy { it.rank }
            )?.rank
        }
        val maxPerSpell = bySpell.mapValues { (_, rows) ->
            rows.maxOfOrNull { it.rank }
        }

        return rawRows.map { row ->
            row.copy(
                isBestEfficiency = bestPerSpell[row.spellName] == row.rank,
                isMaxRank = maxPerSpell[row.spellName] == row.rank
            )
        }
    }

    fun aggregateStats(
        character: ForeverCharacter,
        config: SimConfig,
        overrideSlot: GearSlot?,
        overrideItem: CatalogItem?,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): CharacterStats {
        val levelScale = character.level / 60.0
        val classBaseline = when (character.wowClass) {
            WowClass.WARRIOR -> CharacterStats(
                strength = 95.0 * levelScale, agility = 65.0 * levelScale, stamina = 90.0 * levelScale,
                attackPower = 140.0 * levelScale, critPct = 5.0, weaponDps = 28.0 * levelScale, armor = 1800.0 * levelScale
            )
            WowClass.ROGUE -> CharacterStats(
                strength = 60.0 * levelScale, agility = 105.0 * levelScale, stamina = 75.0 * levelScale,
                attackPower = 125.0 * levelScale, critPct = 6.5, weaponDps = 26.0 * levelScale, armor = 950.0 * levelScale
            )
            WowClass.HUNTER -> CharacterStats(
                agility = 110.0 * levelScale, stamina = 80.0 * levelScale, intellect = 65.0 * levelScale,
                attackPower = 135.0 * levelScale, critPct = 5.5, weaponDps = 27.0 * levelScale, armor = 1100.0 * levelScale
            )
            WowClass.MAGE -> CharacterStats(
                intellect = 115.0 * levelScale, spirit = 95.0 * levelScale, stamina = 65.0 * levelScale,
                spellPower = 45.0 * levelScale, critPct = 6.0
            )
            WowClass.WARLOCK -> CharacterStats(
                intellect = 105.0 * levelScale, stamina = 80.0 * levelScale, spirit = 85.0 * levelScale,
                spellPower = 50.0 * levelScale, critPct = 5.0
            )
            WowClass.PRIEST -> CharacterStats(
                intellect = 110.0 * levelScale, spirit = 115.0 * levelScale, stamina = 70.0 * levelScale,
                spellPower = 35.0 * levelScale, healingPower = 55.0 * levelScale, critPct = 5.0, mp5 = 12.0 * levelScale
            )
            WowClass.PALADIN -> CharacterStats(
                strength = 85.0 * levelScale, intellect = 85.0 * levelScale, stamina = 90.0 * levelScale,
                healingPower = 40.0 * levelScale, attackPower = 90.0 * levelScale, critPct = 5.0, weaponDps = 24.0 * levelScale, armor = 1600.0 * levelScale
            )
            WowClass.SHAMAN -> CharacterStats(
                strength = 75.0 * levelScale, intellect = 95.0 * levelScale, spirit = 90.0 * levelScale, stamina = 85.0 * levelScale,
                spellPower = 40.0 * levelScale, healingPower = 50.0 * levelScale, attackPower = 85.0 * levelScale, critPct = 5.0, weaponDps = 24.0 * levelScale
            )
            WowClass.DRUID -> CharacterStats(
                strength = 70.0 * levelScale, agility = 85.0 * levelScale, intellect = 95.0 * levelScale, spirit = 95.0 * levelScale, stamina = 85.0 * levelScale,
                attackPower = 100.0 * levelScale, spellPower = 40.0 * levelScale, healingPower = 50.0 * levelScale, critPct = 5.5, weaponDps = 24.0 * levelScale
            )
        }

        var total = if (character.sourceType == CharacterSourceType.BLIZZARD_ARMORY) {
            character.baseStats
        } else {
            classBaseline + character.baseStats
        }
        val effectiveItems = character.equippedItems.associateBy { it.slot }.toMutableMap()
        if (overrideSlot != null && overrideItem != null) {
            if (overrideSlot == GearSlot.MAIN_HAND && GearUpgradeBrowser.isTwoHandedWeapon(overrideItem)) {
                effectiveItems.remove(GearSlot.OFF_HAND)
            }
            effectiveItems[overrideSlot] = EquippedSlotItem(
                slot = overrideSlot,
                itemId = overrideItem.itemId,
                name = overrideItem.name,
                itemLevel = overrideItem.itemLevel,
                rarity = overrideItem.rarity,
                enchantName = effectiveItems[overrideSlot]?.enchantName,
                stats = overrideItem.stats,
                weaponSpeedSec = overrideItem.weaponSpeedSec
            )
        }
        effectiveItems.values.forEach { slotItem ->
            total += slotItem.stats
        }

        // Apply toggled raid buffs & consumables
        val isTank = isTankSpec(character, intent)
        val isCasterOrHealer = isHealerSpec(character, intent) || isCasterSpec(character, intent)
        if ("FLASK" in config.buffFlags) {
            total += when {
                isTank -> CharacterStats(stamina = 120.0, armor = 250.0)
                isCasterOrHealer -> CharacterStats(spellPower = 150.0, healingPower = 150.0)
                else -> CharacterStats(stamina = 40.0, attackPower = 60.0)
            }
        }
        if ("ELIXIR" in config.buffFlags) {
            total += when {
                isTank -> CharacterStats(agility = 25.0, stamina = 25.0, armor = 450.0)
                isCasterOrHealer -> CharacterStats(spellPower = 35.0, healingPower = 35.0, mp5 = 12.0)
                else -> CharacterStats(agility = 25.0, critPct = 2.0)
            }
        }
        if ("FOOD" in config.buffFlags) {
            total += when {
                isTank -> CharacterStats(stamina = 12.0, strength = 12.0)
                isCasterOrHealer -> CharacterStats(mp5 = 8.0, spirit = 10.0)
                else -> CharacterStats(agility = 10.0, strength = 10.0)
            }
        }
        if ("WORLD" in config.buffFlags) {
            total += CharacterStats(attackPower = 140.0, critPct = 5.0, spellPower = 40.0)
        }
        if ("OIL" in config.buffFlags) {
            total += when {
                isTank -> CharacterStats(stamina = 12.0, armor = 150.0)
                isCasterOrHealer -> CharacterStats(spellPower = 36.0, healingPower = 36.0, critPct = 1.0)
                else -> CharacterStats(critPct = 2.0, attackPower = 18.0)
            }
        }

        return total
    }

    fun evaluateCombatModel(
        character: ForeverCharacter,
        stats: CharacterStats,
        config: SimConfig,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): Double {
        val cleaveFactor = when (config.fightStyle) {
            FightStyle.PATCHWERK -> 1.0
            FightStyle.CLEAVE -> 1.38
            FightStyle.DUNGEON -> 1.72
        }
        val levelNorm = (character.level / 60.0).coerceIn(0.25, 1.0)

        // Healer HPS Model
        if (isHealerSpec(character, intent)) {
            val effCrit = (stats.critPct + stats.intellect / 59.5).coerceIn(0.0, 55.0)
            val baseHps = (260.0 * levelNorm) + stats.healingPower * 0.44 + stats.spellPower * 0.14
            val sustainFactor = 1.0 + min(0.28, (stats.mp5 * 0.0045 + stats.spirit * 0.0012 + stats.intellect * 0.0008))
            val critMult = 1.0 + (effCrit / 100.0) * 0.5
            val hasteMult = 1.0 + (stats.hastePct / 100.0)
            return (baseHps * critMult * hasteMult * sustainFactor).coerceAtLeast(25.0)
        }

        // Tank EHP/Threat Score
        if (isTankSpec(character, intent)) {
            val isBear = character.wowClass == WowClass.DRUID
            val isPaladinTank = character.wowClass == WowClass.PALADIN
            val effectiveArmor = if (isBear) stats.armor * 2.25 else stats.armor
            val armorConst = 400.0 + 85.0 * (character.level + config.bossLevelDelta)
            val armorMit = (effectiveArmor / (effectiveArmor + armorConst)).coerceIn(0.10, 0.75)
            val hp = 1800.0 * levelNorm + stats.stamina * (if (isBear) 12.0 else 10.0)
            val defAvoidPct = stats.defense * (if (isBear) 0.08 else 0.12)
            val agiDodgePct = stats.agility / 20.0
            val blockAvoidPct = if (isBear) 0.0 else stats.blockPct * 0.45
            val totalAvoidPct = (5.0 + stats.dodgePct + (if (isBear) 0.0 else 5.0 + stats.parryPct) +
                blockAvoidPct + defAvoidPct + agiDodgePct).coerceIn(5.0, 68.0)
            val avoidanceFactor = 1.0 / (1.0 - (totalAvoidPct / 100.0) * 0.55)
            val blockValueMit = if (isBear) 0.0 else stats.blockValue * 0.45
            val ehp = (hp / (1.0 - armorMit)) * avoidanceFactor + blockValueMit
            val threatBonus = if (isPaladinTank) {
                evaluatePhysicalDps(character, stats, config, cleaveFactor) * 0.35 +
                    stats.spellPower * 0.42 + stats.intellect * 0.12 + stats.mp5 * 0.55
            } else {
                evaluatePhysicalDps(character, stats, config, cleaveFactor) * 0.60
            }
            return (ehp * 0.12) + threatBonus
        }

        // Caster DPS Model (Spell Hit Cap = 16% vs +3 boss, 6% vs same-level)
        if (isCasterSpec(character, intent)) {
            val hitCap = if (config.bossLevelDelta >= 3) 16.0 else 6.0
            val baseMiss = if (config.bossLevelDelta >= 3) 17.0 else 6.0
            val effectiveHit = min(stats.hitPct, hitCap)
            val hitChance = ((100.0 - baseMiss + effectiveHit).coerceIn(75.0, 99.0)) / 100.0
            val effCrit = (stats.critPct + stats.intellect / 59.5).coerceIn(0.0, 65.0)
            val critBonus = if (character.wowClass == WowClass.MAGE || character.wowClass == WowClass.WARLOCK) 1.0 else 0.5
            val critMult = 1.0 + (effCrit / 100.0) * critBonus
            val hasteMult = 1.0 + (stats.hastePct / 100.0)
            val baseSpellDps = (210.0 * levelNorm) + stats.spellPower * 0.46 + stats.intellect * 0.14
            return (baseSpellDps * hitChance * critMult * hasteMult * cleaveFactor).coerceAtLeast(30.0)
        }

        // Physical Melee / Ranged DPS Model
        return evaluatePhysicalDps(character, stats, config, cleaveFactor)
    }

    private fun evaluatePhysicalDps(
        character: ForeverCharacter,
        stats: CharacterStats,
        config: SimConfig,
        cleaveFactor: Double
    ): Double {
        val levelNorm = (character.level / 60.0).coerceIn(0.25, 1.0)
        val hitCap = if (config.bossLevelDelta >= 3) 9.0 else 5.0
        val totalAp = stats.attackPower + when (character.wowClass) {
            WowClass.WARRIOR, WowClass.PALADIN -> stats.strength * 2.0
            WowClass.ROGUE, WowClass.DRUID -> stats.strength * 1.0 + stats.agility * 1.0
            WowClass.HUNTER -> stats.agility * 2.0
            else -> stats.strength * 1.5
        }
        val agiPerCrit = when (character.wowClass) {
            WowClass.ROGUE -> 29.0
            WowClass.HUNTER -> 53.0
            else -> 20.0
        }
        val effCrit = (stats.critPct + stats.agility / agiPerCrit).coerceIn(0.0, 58.0)

        // Yellow hit cap steeply rewarded up to 9%, gentle white-hit benefit above 9% for dual-wield
        val yellowHit = min(stats.hitPct, hitCap)
        val overCapHit = max(0.0, stats.hitPct - hitCap)
        val hitMult = (1.0 - (hitCap - yellowHit) * 0.021) * (1.0 + min(overCapHit, 8.0) * 0.0045)
        val critMult = 1.0 + (effCrit / 100.0) * 1.05
        val hasteMult = 1.0 + (stats.hastePct / 100.0)
        val armorMitigation = if (config.bossLevelDelta >= 3) 0.78 else 0.86

        val basePhysical = (120.0 * levelNorm) + (stats.weaponDps * 3.1) + (totalAp / 14.0) * 2.65
        return (basePhysical * hitMult * critMult * hasteMult * armorMitigation * cleaveFactor).coerceAtLeast(35.0)
    }

    private fun computeDynamicStatWeights(
        character: ForeverCharacter,
        stats: CharacterStats,
        config: SimConfig,
        baseline: Double,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): List<StatWeightEntry> {
        val probes: List<Triple<String, String, CharacterStats>> = when {
            isHealerSpec(character, intent) -> listOf(
                Triple("Healing Power", "Heal", CharacterStats(healingPower = 10.0)),
                Triple("Intellect", "Int", CharacterStats(intellect = 10.0)),
                Triple("Spell Crit %", "Crit", CharacterStats(critPct = 1.0)),
                Triple("Mana per 5s", "MP5", CharacterStats(mp5 = 5.0)),
                Triple("Spirit", "Spi", CharacterStats(spirit = 10.0))
            )
            isCasterSpec(character, intent) -> listOf(
                Triple("Spell Hit %", "Hit", CharacterStats(hitPct = 1.0)),
                Triple("Spell Crit %", "Crit", CharacterStats(critPct = 1.0)),
                Triple("Spell Power", "SP", CharacterStats(spellPower = 10.0)),
                Triple("Spell Haste %", "Hst", CharacterStats(hastePct = 1.0)),
                Triple("Intellect", "Int", CharacterStats(intellect = 10.0))
            )
            isTankSpec(character, intent) -> when (character.wowClass) {
                WowClass.DRUID -> listOf(
                    Triple("Stamina", "Sta", CharacterStats(stamina = 10.0)),
                    Triple("Armor", "Arm", CharacterStats(armor = 100.0)),
                    Triple("Agility", "Agi", CharacterStats(agility = 10.0)),
                    Triple("Defense", "Def", CharacterStats(defense = 5.0)),
                    Triple("Dodge %", "Ddg", CharacterStats(dodgePct = 1.0)),
                    Triple("Hit %", "Hit", CharacterStats(hitPct = 1.0))
                )
                WowClass.PALADIN -> listOf(
                    Triple("Stamina", "Sta", CharacterStats(stamina = 10.0)),
                    Triple("Defense", "Def", CharacterStats(defense = 5.0)),
                    Triple("Dodge %", "Ddg", CharacterStats(dodgePct = 1.0)),
                    Triple("Block %", "Blk", CharacterStats(blockPct = 1.0)),
                    Triple("Spell Power", "SP", CharacterStats(spellPower = 10.0)),
                    Triple("Armor", "Arm", CharacterStats(armor = 100.0))
                )
                else -> listOf(
                    Triple("Stamina", "Sta", CharacterStats(stamina = 10.0)),
                    Triple("Defense", "Def", CharacterStats(defense = 5.0)),
                    Triple("Dodge %", "Ddg", CharacterStats(dodgePct = 1.0)),
                    Triple("Parry %", "Par", CharacterStats(parryPct = 1.0)),
                    Triple("Armor", "Arm", CharacterStats(armor = 100.0)),
                    Triple("Hit %", "Hit", CharacterStats(hitPct = 1.0))
                )
            }
            else -> listOf(
                Triple("Hit %", "Hit", CharacterStats(hitPct = 1.0)),
                Triple("Crit %", "Crit", CharacterStats(critPct = 1.0)),
                Triple("Haste %", "Hst", CharacterStats(hastePct = 1.0)),
                Triple("Strength", "Str", CharacterStats(strength = 10.0)),
                Triple("Agility", "Agi", CharacterStats(agility = 10.0)),
                Triple("Attack Power", "AP", CharacterStats(attackPower = 20.0))
            )
        }

        val deltas = probes.map { (name, short, deltaStats) ->
            val divisor = when (short) {
                "Hit", "Crit", "Hst", "Ddg", "Par", "Blk" -> 1.0
                "MP5", "Def" -> 5.0
                "AP" -> 20.0
                "Arm" -> 100.0
                else -> 10.0
            }
            val newScore = evaluateCombatModel(character, stats + deltaStats, config, intent)
            val perPoint = max(0.0, (newScore - baseline) / divisor)
            Triple(name, short, perPoint)
        }

        val anchor = deltas.firstOrNull { it.second in setOf("AP", "SP", "Heal", "Sta") }?.third?.takeIf { it > 0.001 } ?: 1.0
        return deltas.map { (name, short, perPoint) ->
            StatWeightEntry(
                statName = name,
                shortCode = short,
                dpsPerPoint = perPoint,
                normalizedEp = perPoint / anchor
            )
        }.sortedByDescending { it.dpsPerPoint }
    }

    fun computeStatCaps(
        character: ForeverCharacter,
        stats: CharacterStats,
        config: SimConfig,
        roleOverride: GearScoreRole? = null,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        reportedHitPct: Double? = null,
        reportedCritPct: Double? = null,
        reportedArmor: Double? = null,
        reportedDodgePct: Double? = null,
        reportedParryPct: Double? = null,
        reportedBlockPct: Double? = null,
        isArmorySource: Boolean = character.sourceType == CharacterSourceType.BLIZZARD_ARMORY
    ): List<StatCapStatus> {
        val effectiveRole = roleOverride ?: GearScore.resolveRoles(character, intent).firstOrNull()
        val isBossTarget = config.bossLevelDelta >= 3

        fun buildHitCap(
            label: String,
            capPct: Double,
            underSuffix: String = "under cap",
            overSuffix: String = "over cap",
            cappedLabel: String = "Capped",
            underThreshold: Double = 0.25,
            overThreshold: Double = -1.5,
            showInCollapsed: Boolean = true
        ): StatCapStatus {
            if (isArmorySource && reportedHitPct == null) {
                return if (stats.hitPct > 0.0) {
                    StatCapStatus(
                        label = label,
                        currentPct = stats.hitPct,
                        capPct = capPct,
                        statusText = "${"%.1f".format(stats.hitPct)}% from gear (Armory hit unknown)",
                        isUnderCap = false,
                        isOverCap = false,
                        showInCollapsed = showInCollapsed,
                        isUnavailable = false,
                        sourceLabel = "Gear only"
                    )
                } else {
                    StatCapStatus(
                        label = label,
                        currentPct = 0.0,
                        capPct = capPct,
                        statusText = "Unavailable from Armory",
                        isUnderCap = false,
                        isOverCap = false,
                        showInCollapsed = showInCollapsed,
                        isUnavailable = true,
                        sourceLabel = "Unavailable"
                    )
                }
            }
            val effectiveHit = if (isArmorySource) reportedHitPct!! else stats.hitPct
            val hitDelta = capPct - effectiveHit
            return StatCapStatus(
                label = label,
                currentPct = effectiveHit,
                capPct = capPct,
                statusText = when {
                    hitDelta > underThreshold -> "${"%.1f".format(hitDelta)}% $underSuffix"
                    hitDelta < overThreshold -> "${"%.1f".format(-hitDelta)}% $overSuffix"
                    else -> cappedLabel
                },
                isUnderCap = hitDelta > underThreshold,
                isOverCap = hitDelta < overThreshold,
                showInCollapsed = showInCollapsed,
                sourceLabel = if (isArmorySource) "Armory" else null
            )
        }

        fun resolveCrit(estimated: Double, suffix: String): Triple<Double, String, String?> = when {
            isArmorySource && reportedCritPct != null -> Triple(
                reportedCritPct,
                "${"%.1f".format(reportedCritPct)}% (Armory total)",
                "Armory"
            )
            isArmorySource -> Triple(
                estimated,
                "${"%.1f".format(estimated)}% est. (Armory crit unknown)",
                "Estimate"
            )
            else -> Triple(estimated, "${"%.1f".format(estimated)}% $suffix", null)
        }

        if (effectiveRole == GearScoreRole.HEALER || (roleOverride == null && isHealerSpec(character, intent))) {
            val estimatedCrit = stats.critPct + stats.intellect / 59.5
            val critPct = if (isArmorySource && reportedCritPct != null) reportedCritPct else estimatedCrit
            val critSource = when {
                isArmorySource && reportedCritPct != null -> "Armory"
                isArmorySource -> "Estimate"
                else -> null
            }
            return listOf(
                StatCapStatus(
                    label = "Spell Crit Target",
                    currentPct = critPct,
                    capPct = 20.0,
                    statusText = if (critPct < 15.0) "Build Crit/Int" else "Healthy",
                    isUnderCap = critPct < 15.0,
                    isOverCap = false,
                    sourceLabel = critSource
                ),
                StatCapStatus(
                    label = "MP5 Sustain Goal",
                    currentPct = stats.mp5,
                    capPct = 65.0,
                    statusText = if (stats.mp5 < 45.0) "Low Sustain" else "Raid Ready",
                    isUnderCap = stats.mp5 < 45.0,
                    isOverCap = false,
                    isRawNumber = true,
                    sourceLabel = if (isArmorySource) "Gear only" else null
                )
            )
        }

        if (effectiveRole == GearScoreRole.TANK || (roleOverride == null && isTankSpec(character, intent))) {
            val isLv60Boss = character.level >= 60 && isBossTarget
            val baseDefense = character.level * 5.0
            val currentDefense = baseDefense + stats.defense
            val defenseCap = if (isLv60Boss) 440.0 else baseDefense + 15.0
            val defDelta = defenseCap - currentDefense
            val defLabel = if (isLv60Boss) "Defense (vs Lv 63)" else "Defense"
            val isBear = character.wowClass == WowClass.DRUID
            val hitCap = if (isBossTarget) 9.0 else 5.0

            val tankCaps = mutableListOf(
                StatCapStatus(
                    label = defLabel,
                    currentPct = currentDefense,
                    capPct = defenseCap,
                    statusText = when {
                        defDelta > 0.5 -> "${"%.0f".format(defDelta)} under cap"
                        else -> if (isLv60Boss) "Uncrittable" else "Capped"
                    },
                    isUnderCap = defDelta > 0.5,
                    isOverCap = false,
                    isRawNumber = true,
                    showInCollapsed = true,
                    sourceLabel = if (isArmorySource) "Gear only" else null
                )
            )

            if (isBear) {
                val baseArmor = if (isArmorySource && reportedArmor != null) reportedArmor else stats.armor
                val effectiveArmor = baseArmor * 2.25
                val armorConst = 400.0 + 85.0 * (character.level + config.bossLevelDelta)
                val armorMitPct = ((effectiveArmor / (effectiveArmor + armorConst)) * 100.0).coerceIn(0.0, 75.0)
                tankCaps += StatCapStatus(
                    label = "Mitigation",
                    currentPct = armorMitPct,
                    capPct = 75.0,
                    statusText = "${"%.1f".format(armorMitPct)}% armor mit.",
                    isUnderCap = armorMitPct < 55.0,
                    isOverCap = false,
                    isRawNumber = false,
                    showInCollapsed = true,
                    sourceLabel = if (isArmorySource && reportedArmor != null) "Armory" else if (isArmorySource) "Gear only" else null
                )
            } else {
                val hasReportedAvoid = isArmorySource &&
                    (reportedDodgePct != null || reportedParryPct != null || reportedBlockPct != null)
                val avoidancePct = if (hasReportedAvoid) {
                    (5.0 + (reportedDodgePct ?: 0.0) + (reportedParryPct ?: 0.0) + (reportedBlockPct ?: 0.0))
                        .coerceIn(0.0, 102.4)
                } else {
                    (5.0 + 5.0 + 5.0 + stats.dodgePct + stats.parryPct + stats.blockPct +
                        stats.defense * 0.12 + stats.agility / 20.0).coerceIn(0.0, 102.4)
                }
                tankCaps += StatCapStatus(
                    label = "Avoidance",
                    currentPct = avoidancePct,
                    capPct = 102.4,
                    statusText = "${"%.1f".format(avoidancePct)}% avoid+block",
                    isUnderCap = avoidancePct < 40.0,
                    isOverCap = false,
                    isRawNumber = false,
                    showInCollapsed = true,
                    sourceLabel = if (hasReportedAvoid) "Armory" else if (isArmorySource) "Estimate" else null
                )
            }

            tankCaps += buildHitCap(
                label = "Melee Hit Cap",
                capPct = hitCap,
                underSuffix = "under threat cap",
                overSuffix = "over yellow cap",
                cappedLabel = "Threat Capped",
                underThreshold = 0.25,
                overThreshold = -1.5,
                showInCollapsed = false
            )

            if (character.wowClass == WowClass.PALADIN) {
                val spellHitCap = if (isBossTarget) 16.0 else 6.0
                tankCaps += buildHitCap(
                    label = "Spell Hit (Judgements)",
                    capPct = spellHitCap,
                    underSuffix = "under cap",
                    overSuffix = "over cap",
                    cappedLabel = "Capped",
                    underThreshold = 0.5,
                    overThreshold = -999.0,
                    showInCollapsed = false
                )
            }
            return tankCaps
        }

        if (effectiveRole == GearScoreRole.CASTER || (roleOverride == null && isCasterSpec(character, intent))) {
            val hitCap = if (isBossTarget) 16.0 else 6.0
            val (effCrit, critText, critSource) = resolveCrit(stats.critPct + stats.intellect / 59.5, "eff. crit")
            val list = mutableListOf(
                buildHitCap(
                    label = "Spell Hit Cap",
                    capPct = hitCap,
                    underSuffix = "under cap",
                    overSuffix = "over cap",
                    cappedLabel = "Capped",
                    underThreshold = 0.5,
                    overThreshold = -0.5
                ),
                StatCapStatus(
                    label = "Spell Crit",
                    currentPct = effCrit,
                    capPct = 35.0,
                    statusText = critText,
                    isUnderCap = false,
                    isOverCap = false,
                    sourceLabel = critSource
                )
            )
            if (character.wowClass in setOf(WowClass.SHAMAN, WowClass.DRUID)) {
                list += StatCapStatus(
                    label = "MP5 Sustain",
                    currentPct = stats.mp5,
                    capPct = 40.0,
                    statusText = if (stats.mp5 < 20.0) "Build MP5" else "Steady",
                    isUnderCap = stats.mp5 < 20.0,
                    isOverCap = false,
                    isRawNumber = true,
                    sourceLabel = if (isArmorySource) "Gear only" else null
                )
            }
            return list
        }

        val hitCap = if (isBossTarget) 9.0 else 5.0

        if (character.wowClass == WowClass.HUNTER) {
            val (rangedCrit, critText, critSource) = resolveCrit(stats.critPct + stats.agility / 53.0, "eff. crit")
            return listOf(
                buildHitCap(
                    label = "Ranged Hit Cap",
                    capPct = hitCap,
                    underSuffix = "under cap",
                    overSuffix = "over cap",
                    cappedLabel = "Hit Capped",
                    underThreshold = 0.25,
                    overThreshold = -1.0
                ),
                StatCapStatus(
                    label = "Ranged Crit",
                    currentPct = rangedCrit,
                    capPct = 35.0,
                    statusText = critText,
                    isUnderCap = false,
                    isOverCap = false,
                    sourceLabel = critSource
                )
            )
        }

        val agiPerCrit = when (character.wowClass) {
            WowClass.ROGUE -> 29.0
            WowClass.HUNTER -> 53.0
            else -> 20.0
        }
        val (critTotal, critText, critSource) = resolveCrit(stats.critPct + stats.agility / agiPerCrit, "eff. melee crit")
        val isHybridMelee = character.wowClass in setOf(WowClass.SHAMAN, WowClass.PALADIN) &&
            effectiveRole == GearScoreRole.PHYSICAL
        val caps = mutableListOf(
            buildHitCap(
                label = "Melee Hit Cap",
                capPct = hitCap,
                underSuffix = "under cap",
                overSuffix = "over yellow cap",
                cappedLabel = "Yellow Capped",
                underThreshold = 0.25,
                overThreshold = -1.5
            )
        )
        if (isHybridMelee) {
            val spellHitCap = if (isBossTarget) 16.0 else 6.0
            val spellHitLabel = if (character.wowClass == WowClass.PALADIN) {
                "Spell Hit (Judgements)"
            } else {
                "Spell Hit (Shocks/Spells)"
            }
            caps += buildHitCap(
                label = spellHitLabel,
                capPct = spellHitCap,
                underSuffix = "under cap",
                overSuffix = "over cap",
                cappedLabel = "Capped",
                underThreshold = 0.5,
                overThreshold = -999.0
            )
        }
        caps += StatCapStatus(
            label = "Melee Crit",
            currentPct = critTotal,
            capPct = 40.0,
            statusText = critText,
            isUnderCap = false,
            isOverCap = false,
            sourceLabel = critSource
        )
        return caps
    }

    fun auctionUpgrades(
        character: ForeverCharacter,
        config: SimConfig,
        market: Map<Int, MarketItemSnapshot>,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): List<UpgradeCandidateResult> {
        val baseline = evaluateCombatModel(character, aggregateStats(character, config, null, null, intent), config, intent)
        return computeNextTenUpgrades(
            character = character,
            config = config,
            baselineScore = baseline,
            metricUnit = resolveMetricUnit(character, intent),
            marketMap = market,
            auctionOnly = true,
            intent = intent
        )
    }

    private fun computeNextTenUpgrades(
        character: ForeverCharacter,
        config: SimConfig,
        baselineScore: Double,
        metricUnit: String,
        marketMap: Map<Int, MarketItemSnapshot>,
        auctionOnly: Boolean = false,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): List<UpgradeCandidateResult> {
        val equippedBySlot = character.equippedItems.associateBy { it.slot }
        val maxReqLevel = character.level

        fun affordable(item: CatalogItem): Boolean {
            val quote = marketMap[item.itemId] ?: return false
            return item.acquireType == ItemAcquireType.AH_BOE &&
                quote.isFreshVerifiedUnitBuyoutFor(character.region, character.ruleset) &&
                (quote.minBuyoutCopper ?: 0L) in 1L..(10_000L * config.budgetGold)
        }
        val ranking = if (auctionOnly) {
            compareByDescending<UpgradeCandidateResult> { it.gainPerGold }
                .thenByDescending { it.metricDelta }.thenBy { it.item.itemId }
        } else compareByDescending<UpgradeCandidateResult> { it.metricDelta }
        return ForeverCatalog.gearCatalog
            .asSequence()
            .filter { item ->
                character.wowClass in item.suitableClasses &&
                    item.requiredLevel <= maxReqLevel &&
                    (item.factionOnly == null || item.factionOnly == character.faction) &&
                    equippedBySlot[item.slot]?.itemId != item.itemId
            }
            .filter { item ->
                if (auctionOnly) item.acquireType == ItemAcquireType.AH_BOE &&
                    marketMap[item.itemId]?.isFreshVerifiedUnitBuyoutFor(character.region, character.ruleset) == true
                else if (!config.leveling) true
                else when (config.upgradeActivity) {
                    UpgradeActivity.SOLO -> item.acquireType == ItemAcquireType.QUEST &&
                        item.outdoorQuest
                    UpgradeActivity.WORLD -> item.acquireType == ItemAcquireType.AH_BOE &&
                        (item.sourceLocation == "World drop" || item.bossOrQuestName == "World BoE Drop")
                    UpgradeActivity.DUNGEON -> (config.dungeon == null || item.sourceLocation == config.dungeon) &&
                        (item.acquireType == ItemAcquireType.DUNGEON || item.dungeonQuest)
                    UpgradeActivity.BUY -> affordable(item)
                }
            }
            .filter { item ->
                val pair = when (item.slot) {
                    GearSlot.FINGER1 -> GearSlot.FINGER2
                    GearSlot.TRINKET1 -> GearSlot.TRINKET2
                    else -> null
                }
                pair == null || equippedBySlot[pair]?.itemId != item.itemId
            }
            .map { item ->
                val alternate = when (item.slot) {
                    GearSlot.FINGER1 -> GearSlot.FINGER2
                    GearSlot.TRINKET1 -> GearSlot.TRINKET2
                    else -> null
                }
                val candidate = if (alternate != null &&
                    evaluateCombatModel(character, aggregateStats(character, config, alternate, item, intent), config, intent) >
                    evaluateCombatModel(character, aggregateStats(character, config, item.slot, item, intent), config, intent)) {
                    item.copy(slot = alternate)
                } else item
                val swappedStats = aggregateStats(character, config, candidate.slot, candidate, intent)
                val swappedScore = evaluateCombatModel(character, swappedStats, config, intent)
                val delta = swappedScore - baselineScore
                val pctGain = if (baselineScore > 0.0) (delta / baselineScore) * 100.0 else 0.0
                val currentName = equippedBySlot[candidate.slot]?.let {
                    ItemDisplayResolver.displayName(it, marketMap)
                } ?: "Empty Slot"

                val longevity = when {
                    candidate.expectedOutscaleLevel >= 65 -> "Phase BiS"
                    candidate.expectedOutscaleLevel >= 62 -> "Pre-Raid BiS"
                    else -> {
                        val span = (candidate.expectedOutscaleLevel - character.level).coerceAtLeast(3)
                        "Lasts ~$span lvls"
                    }
                }

                val ahPrice = if (candidate.acquireType == ItemAcquireType.AH_BOE) {
                    marketMap[candidate.itemId]
                        ?.takeIf { it.isFreshVerifiedUnitBuyoutFor(character.region, character.ruleset) }
                        ?.minBuyoutCopper
                } else null
                val copperPerDps = if (ahPrice != null && delta > 0.5) (ahPrice / delta).toLong() else null

                UpgradeCandidateResult(
                    item = candidate,
                    currentItemName = currentName,
                    metricDelta = delta,
                    pctGain = pctGain,
                    metricUnit = metricUnit,
                    longevityLabel = longevity,
                    ahPriceCopper = ahPrice,
                    copperPerDps = copperPerDps
                )
            }
            .filter { it.metricDelta >= 0.05 }
            .sortedWith(ranking)
            .take(if (auctionOnly) AH_SHORTLIST_SIZE else 10)
            .toList()
    }

    fun resolveMetricUnit(
        character: ForeverCharacter,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): String {
        return when {
            isHealerSpec(character, intent) -> "HPS"
            isTankSpec(character, intent) -> "EHP"
            else -> "DPS"
        }
    }

    fun isTankSpec(
        character: ForeverCharacter,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): Boolean {
        if (intent != CharacterPlayIntent.AUTO) {
            return GearScore.resolveRoles(character, intent).firstOrNull() == GearScoreRole.TANK
        }
        val raw = character.spec
        val canonical = ItemDisplayResolver.canonicalSpecName(raw)
        return canonical.contains("Prot", ignoreCase = true) ||
            canonical.contains("Bear", ignoreCase = true) ||
            canonical.contains("Guardian", ignoreCase = true) ||
            raw.contains("Prot", ignoreCase = true) ||
            raw.contains("Bear", ignoreCase = true) ||
            raw.contains("Guardian", ignoreCase = true) ||
            raw.contains("Tank", ignoreCase = true)
    }

    fun isHealerSpec(
        character: ForeverCharacter,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): Boolean {
        if (intent != CharacterPlayIntent.AUTO) {
            return GearScore.resolveRoles(character, intent).firstOrNull() == GearScoreRole.HEALER
        }
        val canonical = ItemDisplayResolver.canonicalSpecName(character.spec)
        return canonical.contains("Holy", ignoreCase = true) ||
            canonical.contains("Resto", ignoreCase = true) ||
            canonical.contains("Disc", ignoreCase = true)
    }

    fun isCasterSpec(
        character: ForeverCharacter,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO
    ): Boolean {
        if (intent != CharacterPlayIntent.AUTO) {
            return GearScore.resolveRoles(character, intent).firstOrNull() == GearScoreRole.CASTER
        }
        val canonical = ItemDisplayResolver.canonicalSpecName(character.spec)
        return character.wowClass in setOf(WowClass.MAGE, WowClass.WARLOCK) ||
            canonical.contains("Shadow", ignoreCase = true) ||
            canonical.contains("Elemental", ignoreCase = true) ||
            canonical.contains("Balance", ignoreCase = true)
    }
}
