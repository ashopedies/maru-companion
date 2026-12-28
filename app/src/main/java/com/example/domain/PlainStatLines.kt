package com.example.domain

import java.util.Locale

/** Which kind of attack a scoring profile's single hit and crit values describe. */
internal enum class ScoringAttackStyle { MELEE, RANGED, SPELL }

internal enum class PlainStatKind {
    ATTACK_POWER,
    RANGED_ATTACK_POWER,
    SPELL_DAMAGE_AND_HEALING,
    HEALING,
    MANA_PER_5,
    HEALTH_PER_5,
    PHYSICAL_HIT,
    SPELL_HIT,
    MELEE_CRIT,
    SPELL_CRIT,
    DEFENSE,
    DODGE,
    PARRY,
    BLOCK,
    BLOCK_VALUE
}

/** One unconditional stat read from item text. Percentages are real percentages, never ratings. */
internal data class PlainStatLine(val kind: PlainStatKind, val amount: Double) {

    /**
     * The stat as [CharacterStats] for a profile of the given [style]. Empty when the stat doesn't
     * suit that style (spell crit for melee) or has no [CharacterStats] field (health per 5 sec).
     */
    fun statsFor(style: ScoringAttackStyle): CharacterStats {
        val isSpell = style == ScoringAttackStyle.SPELL
        return when (kind) {
            PlainStatKind.ATTACK_POWER -> CharacterStats(attackPower = amount)
            PlainStatKind.RANGED_ATTACK_POWER ->
                if (style == ScoringAttackStyle.RANGED) CharacterStats(attackPower = amount) else CharacterStats()
            PlainStatKind.SPELL_DAMAGE_AND_HEALING -> CharacterStats(spellPower = amount, healingPower = amount)
            PlainStatKind.HEALING -> CharacterStats(healingPower = amount)
            PlainStatKind.MANA_PER_5 -> CharacterStats(mp5 = amount)
            PlainStatKind.HEALTH_PER_5 -> CharacterStats()
            PlainStatKind.PHYSICAL_HIT -> if (isSpell) CharacterStats() else CharacterStats(hitPct = amount)
            PlainStatKind.SPELL_HIT -> if (isSpell) CharacterStats(hitPct = amount) else CharacterStats()
            PlainStatKind.MELEE_CRIT ->
                if (style == ScoringAttackStyle.MELEE) CharacterStats(critPct = amount) else CharacterStats()
            PlainStatKind.SPELL_CRIT -> if (isSpell) CharacterStats(critPct = amount) else CharacterStats()
            PlainStatKind.DEFENSE -> CharacterStats(defense = amount)
            PlainStatKind.DODGE -> CharacterStats(dodgePct = amount)
            PlainStatKind.PARRY -> CharacterStats(parryPct = amount)
            PlainStatKind.BLOCK -> CharacterStats(blockPct = amount)
            PlainStatKind.BLOCK_VALUE -> CharacterStats(blockValue = amount)
        }
    }
}

/**
 * Reads the unconditional stat lines that Classic rows in `forever-upgrade-items.db` store as text.
 * Only whole-line matches count, so conditional, school-specific, proc, Use and `?` lines are never
 * mistaken for plain stats. Shared by the item catalog and the auction scan.
 */
internal object PlainStatLines {

    private const val NUM = """(\d+(?:\.\d+)?)"""

    private val patterns: List<Pair<PlainStatKind, Regex>> = listOf(
        PlainStatKind.ATTACK_POWER to """equip:\s*\+$NUM attack power\.?""",
        PlainStatKind.RANGED_ATTACK_POWER to """equip:\s*\+$NUM ranged attack power\.?""",
        PlainStatKind.SPELL_DAMAGE_AND_HEALING to
            """equip:\s*increases damage and healing done by magical spells and effects by up to $NUM\.?""",
        PlainStatKind.HEALING to """equip:\s*increases healing done by spells and effects by up to $NUM\.?""",
        PlainStatKind.MANA_PER_5 to """equip:\s*restores $NUM mana (?:per|every) 5 sec\.?""",
        PlainStatKind.HEALTH_PER_5 to """equip:\s*restores $NUM health (?:per|every) 5 sec\.?""",
        PlainStatKind.HEALTH_PER_5 to """hp5 \+$NUM""",
        PlainStatKind.PHYSICAL_HIT to """equip:\s*improves your chance to hit by $NUM%\.?""",
        PlainStatKind.SPELL_HIT to """equip:\s*improves your chance to hit with spells by $NUM%\.?""",
        PlainStatKind.MELEE_CRIT to
            """equip:\s*improves your chance to get a critical strike with melee attacks by $NUM%\.?""",
        PlainStatKind.SPELL_CRIT to
            """equip:\s*improves your chance to get a critical strike with spells by $NUM%\.?""",
        PlainStatKind.DEFENSE to """equip:\s*increased defense \+$NUM\.?""",
        PlainStatKind.DODGE to """equip:\s*increases your chance to dodge an attack by $NUM%\.?""",
        PlainStatKind.PARRY to """equip:\s*increases your chance to parry an attack by $NUM%\.?""",
        PlainStatKind.BLOCK to """equip:\s*increases your chance to block attacks with a shield by $NUM%\.?""",
        PlainStatKind.BLOCK_VALUE to """equip:\s*increases the block value of your shield by $NUM\.?"""
    ).map { (kind, pattern) -> kind to Regex(pattern, RegexOption.IGNORE_CASE) }

    fun parse(rawLine: String): PlainStatLine? {
        val line = rawLine.trim()
        return patterns.firstNotNullOfOrNull { (kind, regex) ->
            regex.matchEntire(line)?.groupValues?.get(1)?.toDoubleOrNull()?.let { PlainStatLine(kind, it) }
        }
    }

    /** Fills only the stats that [numeric] doesn't already have, so nothing is counted twice. */
    fun addMissing(numeric: CharacterStats, lines: Collection<String>, style: ScoringAttackStyle): CharacterStats {
        val fromText = lines.mapNotNull { parse(it) }.fold(CharacterStats()) { acc, stat -> acc + stat.statsFor(style) }
        return GearUpgradeBrowser.mergeMissingFixedStats(numeric, fromText)
    }

    /**
     * False when the row's text may describe one sampled random enchant instead of a fixed bonus:
     * names or columns with a random suffix, and estimated uncommon world drops.
     */
    fun areFixed(
        rawName: String,
        suffixColumn: String,
        quality: Int,
        isEstimated: Boolean,
        bonding: String,
        sourceSummary: String
    ): Boolean {
        if (suffixColumn.isNotBlank() || RandomSuffixResolver.splitBaseNameAndSuffix(rawName) != null) return false
        val isRandomEnchantDrop = quality == 2 && isEstimated &&
            bonding.trim().equals("Binds when equipped", ignoreCase = true) &&
            sourceSummary.trim().lowercase(Locale.ROOT).startsWith("world drop:")
        return !isRandomEnchantDrop
    }

    /**
     * Drops hit and crit from curated [stats] when the item's text shows they are the kind this
     * [scorer] can't use, e.g. a caster staff's spell crit under a melee profile.
     */
    fun withoutUnsuitedHitAndCrit(
        stats: CharacterStats,
        details: UpgradeDbItemDetails?,
        scorer: GearScore
    ): CharacterStats {
        if (details == null || (stats.hitPct == 0.0 && stats.critPct == 0.0)) return stats
        val parsed = details.effectLines.mapNotNull { parse(it) }
        val suited = parsed.fold(CharacterStats()) { acc, stat -> acc + stat.statsFor(scorer.attackStyle) }
        val hasHitText = parsed.any { it.kind == PlainStatKind.PHYSICAL_HIT || it.kind == PlainStatKind.SPELL_HIT }
        val hasCritText = parsed.any { it.kind == PlainStatKind.MELEE_CRIT || it.kind == PlainStatKind.SPELL_CRIT }
        return stats.copy(
            hitPct = if (hasHitText && suited.hitPct == 0.0 && details.stats.hitPct == 0.0) 0.0 else stats.hitPct,
            critPct = if (hasCritText && suited.critPct == 0.0 && details.stats.critPct == 0.0) 0.0 else stats.critPct
        )
    }
}

/**
 * Decides whether a recognised stat line matters for [scorer] and is already part of the score.
 *
 * @param countedStats the item's stats used for scoring, or null when real Armory stats are the
 * truth and already cover every stat the score can use.
 */
internal class PlainStatScoring(
    private val scorer: GearScore,
    private val countedStats: CharacterStats?
) {
    enum class Outcome { COUNTED, NOT_RELEVANT, NOT_SCORED }

    fun outcomeFor(stat: PlainStatLine): Outcome {
        // No score has a field for health per 5 sec, and only tanks care about it.
        if (stat.kind == PlainStatKind.HEALTH_PER_5) {
            return if (scorer.role == GearScoreRole.TANK) Outcome.NOT_SCORED else Outcome.NOT_RELEVANT
        }
        val stats = stat.statsFor(scorer.attackStyle)
        return when {
            !scorer.valuesDifference(CharacterStats(), stats) -> Outcome.NOT_RELEVANT
            countedStats == null -> Outcome.COUNTED
            scorer.valuesDifference(
                countedStats,
                GearUpgradeBrowser.mergeMissingFixedStats(countedStats, stats)
            ) -> Outcome.NOT_SCORED
            else -> Outcome.COUNTED
        }
    }
}
