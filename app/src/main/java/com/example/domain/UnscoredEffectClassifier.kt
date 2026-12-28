package com.example.domain

import java.util.Locale

/**
 * Classification for a single line in an item's `effectLines` list when deciding whether
 * the item carries an unscored combat effect, proc, set bonus, or uncounted stat.
 */
enum class EffectLineCategory {
    /** Clearly non-effect flavor description, tooltip metadata, or already-counted base stat. */
    IGNORED_NON_EFFECT,
    /** Item set membership or set bonus line (e.g. `"Set: ..."`, `"(2) Set: ..."`). */
    SET_BONUS,
    /** Real proc, Use/Equip effect, uncounted stat (resistance, weapon skill, etc.), or unclear line. */
    UNSCORED_EFFECT
}

/**
 * Structured result of classifying an item's effect/tooltip lines.
 * Preserves the exact flagged lines so UI dialogs can show why a comparison has an unscored caveat.
 */
data class UnscoredEffectClassification(
    val unscoredEffectLines: List<String> = emptyList(),
    val setBonusLines: List<String> = emptyList(),
    val ignoredLines: List<String> = emptyList(),
    val hasExplicitFallbackFlag: Boolean = false,
    /** Recognised stats that the active profile gives no value. */
    val notRelevantLines: List<String> = emptyList()
) {
    val hasUnscoredEffect: Boolean
        get() = unscoredEffectLines.isNotEmpty() || hasExplicitFallbackFlag

    val hasSetBonus: Boolean
        get() = setBonusLines.isNotEmpty()

    val hasAny: Boolean
        get() = hasUnscoredEffect || hasSetBonus

    val flaggedLines: List<String>
        get() = unscoredEffectLines + setBonusLines
}

/**
 * Pure, conservative classifier that separates real unscored item mechanics (procs, Use/Equip
 * effects, set pieces/bonuses, and uncounted stats) from benign flavor description text,
 * tooltip metadata, and already-counted base stats.
 *
 * Unclear lines stay flagged as [EffectLineCategory.UNSCORED_EFFECT] so real mechanics are
 * never silently hidden.
 */
object UnscoredEffectClassifier {

    private val setPrefixRegex = Regex(
        """^(?:set\s*:|item\s+set\s*:|part\s+of\s+set\s*:|set\s*\(|\(\d+\)\s*set\s*:|set\s+\d+\s*/\s*\d+)""",
        RegexOption.IGNORE_CASE
    )

    private val explicitEffectPrefixRegex = Regex(
        """^(?:use|equip|chance\s+on\s+hit|on\s+hit|hit|proc|trigger|passive)\s*:""",
        RegexOption.IGNORE_CASE
    )

    private val uncountedStatOrMechanicRegex = Regex(
        """(?:\b(?:fire|frost|nature|shadow|arcane|holy|all)\s+resist(?:ance)?\b|\+\d+\s*(?:fire|frost|nature|shadow|arcane|holy|all)\s*res\b|\bchance\s+(?:on|to)\b|\bwhen\s+(?:struck|hit|casting)\b|\bprocs?\b|\bweapon\s+skill\b|\bincreased\s+(?:swords|axes|maces|daggers|staves|polearms|bows|guns|crossbows|unarmed|fist|stealth|fishing|skinning|herbalism|mining|riding|two-handed)\b|\bexpertise\b|\bferal\s+attack\s+power\b|\bspell\s+penetration\b|\barmor\s+penetration\b|\breduces?\s+the\s+magical\s+resistances\b|\bhealth\s+(?:per|every)\s+5\s*sec|\bhp5\b|\bthreat\b|\bstealth\s+level\b|\b(?:mount|run|movement|swim)\s+speed\b|\bunderwater\s+breathing\b|\bfall\s+damage\b|\bthorns\b|\breflects?\s+\d+|\b(?:against|versus|vs\.?)\s+(?:undead|demons?|beasts?|elementals?|dragonkin|giants?|humanoids?|mechanicals?)\b|\b\d+\s+charges?\b|\bcooldown\b)""",
        RegexOption.IGNORE_CASE
    )

    private val tooltipMetadataRegex = Regex(
        """^(?:binds\s+when\s+(?:picked\s+up|equipped|used)|soulbound|quest\s+item|starts\s+a\s+quest|this\s+item\s+begins\s+a\s+quest|unique(?:-equipped)?(?:\s*\(\d+\))?|requires\s+.+|classes\s*:\s*.+|races\s*:\s*.+|durability\s+\d+\s*/\s*\d+|item\s+level\s+\d+|ilvl\s+\d+|sell\s+price\s*:.*|sells\s+for\s+.+|vendor\s*:.*|made\s+by\s+.+|created\s+by\s+.+|random\s+(?:enchantment|suffix)|<[^>]+>)$""",
        RegexOption.IGNORE_CASE
    )

    private val weaponDamageRangeRegex = Regex(
        """^\d+\s*[-–]\s*\d+\s+(?:[a-z]+\s+)?damage$""",
        RegexOption.IGNORE_CASE
    )

    private val weaponSpeedRegex = Regex(
        """^speed\s+\d+(?:\.\d+)?$""",
        RegexOption.IGNORE_CASE
    )

    private val weaponDpsRegex = Regex(
        """^\(?\d+(?:\.\d+)?\s+damage\s+per\s+second\)?$""",
        RegexOption.IGNORE_CASE
    )

    private val countedBaseStatLineRegex = Regex(
        """^(?:\d+\s+(?:armor|block)|[+-]\d+(?:\.\d+)?%?\s+(?:strength|agility|stamina|intellect|spirit|armor|attack\s+power|ranged\s+attack\s+power|spell\s+power|spell\s+damage|healing|healing\s+power|defense|dodge|parry|block|block\s+value|hit|crit|haste|mp5))$""",
        RegexOption.IGNORE_CASE
    )

    private val tooltipSlotOrTypeTokens = setOf(
        "head", "neck", "shoulder", "shoulders", "back", "chest", "shirt", "tabard",
        "wrist", "hands", "waist", "legs", "feet", "finger", "trinket",
        "main hand", "one-hand", "two-hand", "off hand", "held in off-hand", "ranged", "relic", "thrown",
        "cloth", "leather", "mail", "plate", "shield",
        "axe", "sword", "mace", "dagger", "fist weapon", "polearm", "staff",
        "bow", "crossbow", "gun", "wand", "idol", "libram", "totem", "miscellaneous"
    )

    private fun isQuotedFlavorText(trimmed: String): Boolean {
        if (trimmed.length < 3) return false
        val first = trimmed.first()
        val last = trimmed.last()
        return (first == '"' && last == '"') ||
            (first == '“' && last == '”') ||
            (first == '\'' && last == '\'')
    }

    private fun isTooltipSlotOrTypeHeader(trimmed: String): Boolean {
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower in tooltipSlotOrTypeTokens) return true
        val parts = lower.split(Regex("""\s*(?:·|—|–|-|\t|/)\s*""")).filter { it.isNotBlank() }
        return parts.size == 2 && parts.all { it in tooltipSlotOrTypeTokens }
    }

    /**
     * Classifies a single line.
     *
     * @param isFromDescriptionColumn true when the line came strictly from the database
     * `description` (flavor text) column rather than an effect/stat/set column. Even then,
     * lines matching explicit set bonuses, Use/Equip/proc prefixes, or uncounted stats are
     * still flagged.
     */
    fun classifyLine(
        rawLine: String,
        itemName: String? = null,
        isFromDescriptionColumn: Boolean = false
    ): EffectLineCategory {
        val line = rawLine.trim()
        if (line.isBlank()) return EffectLineCategory.IGNORED_NON_EFFECT

        // 1. Set pieces / set bonuses always flag as SET_BONUS
        if (setPrefixRegex.containsMatchIn(line)) {
            return EffectLineCategory.SET_BONUS
        }

        // 2. Real procs, Use/Equip effects, and uncounted stats always flag as UNSCORED_EFFECT
        if (explicitEffectPrefixRegex.containsMatchIn(line) ||
            uncountedStatOrMechanicRegex.containsMatchIn(line)
        ) {
            return EffectLineCategory.UNSCORED_EFFECT
        }

        // 3. Clearly benign non-effect lines (flavor description, tooltip metadata, counted base stats)
        if (isFromDescriptionColumn) {
            return EffectLineCategory.IGNORED_NON_EFFECT
        }
        if (isQuotedFlavorText(line)) {
            return EffectLineCategory.IGNORED_NON_EFFECT
        }
        if (!itemName.isNullOrBlank() && line.equals(itemName.trim(), ignoreCase = true)) {
            return EffectLineCategory.IGNORED_NON_EFFECT
        }
        if (tooltipMetadataRegex.matches(line) ||
            weaponDamageRangeRegex.matches(line) ||
            weaponSpeedRegex.matches(line) ||
            weaponDpsRegex.matches(line) ||
            countedBaseStatLineRegex.matches(line) ||
            isTooltipSlotOrTypeHeader(line)
        ) {
            return EffectLineCategory.IGNORED_NON_EFFECT
        }

        // 4. Conservative fallback: unclear lines stay flagged so real effects are not missed.
        return EffectLineCategory.UNSCORED_EFFECT
    }

    /**
     * Classifies all of an item's lines. With [plainStats], recognised plain stats are judged by the
     * active profile's own weights and only stay flagged when they matter but weren't scored.
     */
    internal fun classify(
        lines: Collection<String>,
        itemName: String? = null,
        knownFlavorLines: Set<String> = emptySet(),
        fallbackHasUnscoredEffects: Boolean = false,
        plainStats: PlainStatScoring? = null
    ): UnscoredEffectClassification {
        val unscored = mutableListOf<String>()
        val setBonuses = mutableListOf<String>()
        val ignored = mutableListOf<String>()
        val notRelevant = mutableListOf<String>()
        val normalizedFlavor = if (knownFlavorLines.isEmpty()) {
            emptySet()
        } else {
            knownFlavorLines.mapTo(mutableSetOf()) { it.trim().lowercase(Locale.ROOT) }
        }

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) continue
            val plainOutcome = plainStats?.let { scoring ->
                PlainStatLines.parse(trimmed)?.let { scoring.outcomeFor(it) }
            }
            if (plainOutcome != null) {
                when (plainOutcome) {
                    PlainStatScoring.Outcome.COUNTED -> ignored += trimmed
                    PlainStatScoring.Outcome.NOT_RELEVANT -> notRelevant += trimmed
                    PlainStatScoring.Outcome.NOT_SCORED -> unscored += trimmed
                }
                continue
            }
            val isKnownFlavor = normalizedFlavor.isNotEmpty() &&
                trimmed.lowercase(Locale.ROOT) in normalizedFlavor
            when (classifyLine(trimmed, itemName = itemName, isFromDescriptionColumn = isKnownFlavor)) {
                EffectLineCategory.SET_BONUS -> setBonuses += trimmed
                EffectLineCategory.UNSCORED_EFFECT -> unscored += trimmed
                EffectLineCategory.IGNORED_NON_EFFECT -> ignored += trimmed
            }
        }

        val useFallback = fallbackHasUnscoredEffects && lines.isEmpty()
        return UnscoredEffectClassification(
            unscoredEffectLines = unscored,
            setBonusLines = setBonuses,
            ignoredLines = ignored,
            hasExplicitFallbackFlag = useFallback,
            notRelevantLines = notRelevant
        )
    }
}
