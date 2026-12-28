package com.example.domain

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Deterministic Classic / WoW Forever random-enchant suffix parser and item-level stat estimator.
 *
 * Translates explicit `"of the <Suffix>"` / `"of <Stat>"` suffixes (and evaluates candidate Classic
 * rolls for random-enchant green AH items whose base ID omits suffix text) into raw [CharacterStats]
 * calibrated to Classic WoW slot & item-level budgets.
 *
 * Uses Maru's own [GearScore] profiles when ranking candidate rolls; carries no external stat weights.
 */
object RandomSuffixResolver {

    data class ResolvedSuffix(
        val canonicalLabel: String,
        val stats: CharacterStats
    )

    data class FormattedRollBreakdown(
        val bestRollLabel: String,
        val runnerUpLabel: String?
    )

    data class SpecRollEvaluation(
        val topRolls: List<ResolvedSuffix>,
        val bestSlot: GearSlot,
        val bestStats: CharacterStats,
        val bestBeforeStats: CharacterStats,
        val bestBreakdown: List<Pair<String, Double>>,
        val bestGain: Double,
        val confidence: RandomSuffixRollConfidence = RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL,
        val observedSuffixCount: Int = 0
    ) {
        val summaryLine: String
            get() = topRolls.joinToString(", ") { "${it.canonicalLabel} (${formatCompactStats(it.stats)})" }

        fun bestRollLine(): String? {
            val best = topRolls.firstOrNull() ?: return null
            return "${best.canonicalLabel} · ${formatCompactStats(best.stats, separator = ", ")}"
        }

        fun runnerUpRollsLine(maxRunnersUp: Int = 2): String? {
            val runners = topRolls.drop(1).take(maxRunnersUp)
            if (runners.isEmpty()) return null
            return runners.joinToString(" · ") {
                "${it.canonicalLabel} (${formatCompactStats(it.stats, separator = "/")})"
            }
        }

        fun toRollBreakdown(maxRunnersUp: Int = 2): FormattedRollBreakdown? {
            val best = bestRollLine() ?: return null
            return FormattedRollBreakdown(
                bestRollLabel = best,
                runnerUpLabel = runnerUpRollsLine(maxRunnersUp)
            )
        }
    }

    private enum class StatKind {
        STR, AGI, STA, INT, SPI,
        AP, SP, HEAL, MP5,
        DEF, DODGE, BLOCK
    }

    private data class SuffixSpec(
        val canonicalLabel: String,
        val aliases: List<String>,
        val distribution: Map<StatKind, Double>,
        val isDefensive: Boolean = false
    )

    // Classic WoW random-enchant suffix catalog (exact raw stat distributions only).
    private val KNOWN_SUFFIXES: List<SuffixSpec> = listOf(
        // Balanced dual primary stats (1 : 1)
        SuffixSpec("of the Gorilla", listOf("of the gorilla", "of gorilla", "des gorillas"), mapOf(StatKind.STR to 1.0, StatKind.INT to 1.0)),
        SuffixSpec("of the Bear", listOf("of the bear", "of bear", "des bären", "des baeren"), mapOf(StatKind.STR to 1.0, StatKind.STA to 1.0)),
        SuffixSpec("of the Tiger", listOf("of the tiger", "of tiger", "des tigers"), mapOf(StatKind.STR to 1.0, StatKind.AGI to 1.0)),
        SuffixSpec("of the Monkey", listOf("of the monkey", "of monkey", "des affen"), mapOf(StatKind.AGI to 1.0, StatKind.STA to 1.0)),
        SuffixSpec("of the Eagle", listOf("of the eagle", "of eagle", "des adlers"), mapOf(StatKind.INT to 1.0, StatKind.STA to 1.0)),
        SuffixSpec("of the Owl", listOf("of the owl", "of owl", "der eule"), mapOf(StatKind.INT to 1.0, StatKind.SPI to 1.0)),
        SuffixSpec("of the Whale", listOf("of the whale", "of whale", "des wals"), mapOf(StatKind.STA to 1.0, StatKind.SPI to 1.0)),
        SuffixSpec("of the Wolf", listOf("of the wolf", "of wolf", "des wolfs"), mapOf(StatKind.AGI to 1.0, StatKind.SPI to 1.0)),
        SuffixSpec("of the Falcon", listOf("of the falcon", "of falcon", "des falken"), mapOf(StatKind.AGI to 1.0, StatKind.INT to 1.0)),
        SuffixSpec("of the Boar", listOf("of the boar", "of boar", "des ebers"), mapOf(StatKind.STR to 1.0, StatKind.SPI to 1.0)),

        // Single primary stat (~1.46x half of dual primary budget)
        SuffixSpec("of Strength", listOf("of strength", "der stärke", "der staerke"), mapOf(StatKind.STR to 1.46)),
        SuffixSpec("of Agility", listOf("of agility", "der beweglichkeit"), mapOf(StatKind.AGI to 1.46)),
        SuffixSpec("of Stamina", listOf("of stamina", "der ausdauer"), mapOf(StatKind.STA to 1.46)),
        SuffixSpec("of Intellect", listOf("of intellect", "der intelligenz"), mapOf(StatKind.INT to 1.46)),
        SuffixSpec("of Spirit", listOf("of spirit", "der willenskraft"), mapOf(StatKind.SPI to 1.46)),

        // Single / hybrid secondary combat stats
        SuffixSpec("of Power", listOf("of power", "der macht"), mapOf(StatKind.AP to 2.9)),
        SuffixSpec("of Striking", listOf("of striking", "des schlagens"), mapOf(StatKind.STR to 0.5, StatKind.AP to 1.6)),
        SuffixSpec("of Healing", listOf("of healing", "der heilung"), mapOf(StatKind.HEAL to 2.2)),
        SuffixSpec("of Restoration", listOf("of restoration", "der wiederherstellung"), mapOf(StatKind.HEAL to 1.4, StatKind.MP5 to 0.35)),
        SuffixSpec("of Regeneration", listOf("of regeneration", "der regeneration"), mapOf(StatKind.MP5 to 0.55)),
        SuffixSpec("of Concentration", listOf("of concentration", "der konzentration"), mapOf(StatKind.SPI to 0.8, StatKind.MP5 to 0.35)),
        SuffixSpec("of Sorcery", listOf("of sorcery", "der zauberei"), mapOf(StatKind.INT to 0.5, StatKind.SP to 1.15)),
        SuffixSpec("of Nature's Wrath", listOf("of nature's wrath", "of natures wrath", "des naturzorns"), mapOf(StatKind.SP to 1.55)),
        SuffixSpec("of Fiery Wrath", listOf("of fiery wrath", "des feuerzorns"), mapOf(StatKind.SP to 1.55)),
        SuffixSpec("of Frozen Wrath", listOf("of frozen wrath", "des frostzorns"), mapOf(StatKind.SP to 1.55)),
        SuffixSpec("of Shadow Wrath", listOf("of shadow wrath", "des schattenzorns"), mapOf(StatKind.SP to 1.55)),
        SuffixSpec("of Arcane Wrath", listOf("of arcane wrath", "des arkanzorns"), mapOf(StatKind.SP to 1.55)),
        SuffixSpec("of Holy Wrath", listOf("of holy wrath", "des heiligen zorns"), mapOf(StatKind.SP to 1.55)),

        // Tank / defensive suffixes (evaluated when allowDefensiveStats == true)
        SuffixSpec("of Defense", listOf("of defense", "der verteidigung"), mapOf(StatKind.DEF to 0.85), isDefensive = true),
        SuffixSpec("of Eluding", listOf("of eluding", "des ausweichens"), mapOf(StatKind.DODGE to 0.14), isDefensive = true),
        SuffixSpec("of Blocking", listOf("of blocking", "des blockens"), mapOf(StatKind.BLOCK to 0.14), isDefensive = true)
    )

    private val CANDIDATE_ORDER_LABELS = listOf(
        "of the Tiger",
        "of the Gorilla",
        "of the Bear",
        "of the Monkey",
        "of the Eagle",
        "of the Owl",
        "of the Falcon",
        "of the Wolf",
        "of the Boar",
        "of the Whale",
        "of Power",
        "of Healing",
        "of Nature's Wrath",
        "of Sorcery",
        "of Strength",
        "of Agility",
        "of Intellect",
        "of Stamina"
    )

    fun slotBudgetScale(inventoryType: Int, slot: GearSlot? = null): Double = when (inventoryType) {
        1, 5, 7, 17, 20 -> 1.00       // Head, Chest, Legs, 2H Weapon, Robe
        3, 6, 8, 10 -> 0.75           // Shoulders, Waist, Feet, Hands
        2, 9, 11, 13, 14, 16, 21, 22, 23 -> 0.5625 // Neck, Wrist, Finger, 1H, Shield, Back, OH
        15, 25, 26 -> 0.42            // Ranged, Thrown, Wand
        else -> when (slot) {
            GearSlot.HEAD, GearSlot.CHEST, GearSlot.LEGS -> 1.00
            GearSlot.SHOULDERS, GearSlot.WAIST, GearSlot.FEET, GearSlot.HANDS -> 0.75
            GearSlot.NECK, GearSlot.WRIST, GearSlot.FINGER1, GearSlot.FINGER2,
            GearSlot.BACK, GearSlot.MAIN_HAND, GearSlot.OFF_HAND -> 0.5625
            GearSlot.TRINKET1, GearSlot.TRINKET2 -> 0.65
            GearSlot.RANGED -> 0.42
            null -> 0.75
        }
    }

    /**
     * Classic item-level dual-primary unit before slot multiplier (calibrated so iLvl 59 Feet yields +13/+13).
     */
    fun baseDualPrimaryUnit(itemLevel: Int, rarity: ItemRarity = ItemRarity.UNCOMMON): Double {
        val effLevel = itemLevel.coerceIn(1, 80)
        val raw = (effLevel - 5).coerceAtLeast(2) * 0.312 + 0.5
        val rarityMultiplier = when (rarity) {
            ItemRarity.RARE -> 1.15
            ItemRarity.EPIC -> 1.25
            else -> 1.0
        }
        return raw * rarityMultiplier
    }

    fun matchSuffixLabel(rawText: String?): String? {
        val lower = rawText?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        val matched = findSuffixSpec(lower) ?: return null
        return matched.canonicalLabel
    }

    /**
     * Matches [rawText] strictly against a single verified suffix alias (no prefix allowed),
     * e.g. `"der Eule"` -> `"of the Owl"` or `"of the Owl"` -> `"of the Owl"`.
     */
    internal fun matchExactSuffixLabel(rawText: String?): String? {
        val lower = rawText?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return KNOWN_SUFFIXES.firstOrNull { spec ->
            spec.aliases.any { alias -> lower == alias }
        }?.canonicalLabel
    }

    /**
     * Splits an explicit suffixed item name (e.g. `"Royal Boots of the Owl"`) into its base item name
     * (`"Royal Boots"`) and canonical suffix label (`"of the Owl"`). Returns `null` for bare base
     * items or unique titles (`"Ring of Saviors"`).
     */
    fun splitBaseNameAndSuffix(name: String?): Pair<String, String>? {
        val trimmed = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val lower = trimmed.lowercase(Locale.ROOT)
        for (spec in KNOWN_SUFFIXES) {
            for (alias in spec.aliases) {
                val needle = " $alias"
                if (lower.endsWith(needle) && trimmed.length > needle.length) {
                    val base = trimmed.substring(0, trimmed.length - needle.length).trim()
                    if (base.isNotEmpty()) {
                        return base to spec.canonicalLabel
                    }
                }
            }
        }
        return null
    }

    /**
     * Indexes observed WoW: Forever suffixes by lowercase base item name from any collection of
     * suffixed item names (AH listings, KB rows, equipped items, or MaruBridge data).
     */
    fun collectObservedSuffixesByBaseName(names: Iterable<String>): Map<String, Set<String>> {
        val grouped = linkedMapOf<String, LinkedHashSet<String>>()
        for (raw in names) {
            val (baseName, suffixLabel) = splitBaseNameAndSuffix(raw) ?: continue
            grouped.getOrPut(baseName.lowercase(Locale.ROOT)) { linkedSetOf() }.add(suffixLabel)
        }
        return grouped
    }

    /**
     * Parses an explicit Forever catalog suffix pool column (delimited by `,`, `;`, `|`, or JSON array)
     * into canonical suffix labels. Accepts either `"of the Owl"` or bare `"Owl"` / `"Healing"` tokens
     * inside an explicit suffix-pool field.
     */
    fun parseExplicitSuffixPool(rawPool: String?): Set<String> {
        val clean = rawPool?.trim()?.takeIf { it.isNotEmpty() } ?: return emptySet()
        val tokens = clean
            .removePrefix("[")
            .removeSuffix("]")
            .split(',', ';', '|', '\n')
            .map { it.trim().trim('"', '\'') }
            .filter { it.isNotEmpty() }
        val resolved = linkedSetOf<String>()
        for (token in tokens) {
            val matched = matchSuffixLabel(token)
                ?: matchSuffixLabel("of the $token")
                ?: matchSuffixLabel("of $token")
            if (matched != null) {
                resolved.add(matched)
            }
        }
        return resolved
    }

    private fun findSuffixSpec(lowerText: String): SuffixSpec? {
        // Prefer matching at end of item name ("Nightshade Boots of the Gorilla") or exact suffix text.
        return KNOWN_SUFFIXES.firstOrNull { spec ->
            spec.aliases.any { alias ->
                lowerText == alias || lowerText.endsWith(" $alias")
            }
        }
    }

    /**
     * Resolves explicit Classic random suffix stats from [name] or [explicitSuffix], returning `null`
     * if neither matches a recognized Classic suffix pattern (avoiding false positives on unique titles
     * like `"Ring of Saviors"` or `"Axe of the Deep Woods"`).
     */
    fun resolveExplicitSuffixStats(
        name: String?,
        explicitSuffix: String? = null,
        itemLevel: Int,
        inventoryType: Int = 0,
        slot: GearSlot? = null,
        rarity: ItemRarity = ItemRarity.UNCOMMON,
        allowDefensiveStats: Boolean = false
    ): ResolvedSuffix? {
        val candidates = listOfNotNull(
            explicitSuffix?.trim()?.takeIf { it.isNotEmpty() },
            name?.trim()?.takeIf { it.isNotEmpty() }
        )
        val spec = candidates.firstNotNullOfOrNull { findSuffixSpec(it.lowercase(Locale.ROOT)) }
            ?: return null
        if (spec.isDefensive && !allowDefensiveStats) return null
        val effectiveIlvl = itemLevel.takeIf { it > 0 } ?: 10
        val stats = buildStatsForSpec(spec, effectiveIlvl, inventoryType, slot, rarity)
        if (stats == CharacterStats()) return null
        return ResolvedSuffix(canonicalLabel = spec.canonicalLabel, stats = stats)
    }

    private fun buildStatsForSpec(
        spec: SuffixSpec,
        itemLevel: Int,
        inventoryType: Int,
        slot: GearSlot?,
        rarity: ItemRarity
    ): CharacterStats {
        val unit = baseDualPrimaryUnit(itemLevel, rarity) * slotBudgetScale(inventoryType, slot)
        fun amount(kind: StatKind): Double {
            val weight = spec.distribution[kind] ?: return 0.0
            val scaled = (unit * weight).roundToInt().toDouble()
            return scaled.coerceAtLeast(1.0)
        }
        return CharacterStats(
            strength = amount(StatKind.STR),
            agility = amount(StatKind.AGI),
            stamina = amount(StatKind.STA),
            intellect = amount(StatKind.INT),
            spirit = amount(StatKind.SPI),
            attackPower = amount(StatKind.AP),
            spellPower = amount(StatKind.SP),
            healingPower = amount(StatKind.HEAL),
            mp5 = amount(StatKind.MP5),
            defense = amount(StatKind.DEF),
            dodgePct = amount(StatKind.DODGE),
            blockPct = amount(StatKind.BLOCK)
        )
    }

    /**
     * Narrows speculative fallback suffixes ONLY when the base item itself already carries explicit
     * WoW: Forever secondary stats (e.g. a caster base item with +Int/+SP or a physical base item with
     * +Str/+Agi). Never applies hardcoded generic Classic 1.12 armor-class bans.
     */
    private fun filterFallbackSpecsByBaseStats(
        specs: List<SuffixSpec>,
        baseStats: CharacterStats
    ): List<SuffixSpec> {
        val hasPhysical = baseStats.strength > 0.0 || baseStats.agility > 0.0 || baseStats.attackPower > 0.0
        val hasCaster = baseStats.intellect > 0.0 || baseStats.spirit > 0.0 ||
            baseStats.spellPower > 0.0 || baseStats.healingPower > 0.0 || baseStats.mp5 > 0.0
        val hasTank = baseStats.defense > 0.0 || baseStats.dodgePct > 0.0 ||
            baseStats.parryPct > 0.0 || baseStats.blockPct > 0.0 || baseStats.blockValue > 0.0
        val familyCount = listOf(hasPhysical, hasCaster, hasTank).count { it }
        if (familyCount != 1) return specs

        val allowedKinds: Set<StatKind> = when {
            hasCaster -> setOf(
                StatKind.INT, StatKind.SPI, StatKind.SP, StatKind.HEAL, StatKind.MP5, StatKind.STA
            )
            hasPhysical -> setOf(
                StatKind.STR, StatKind.AGI, StatKind.AP, StatKind.STA, StatKind.SPI
            )
            else -> setOf(
                StatKind.DEF, StatKind.DODGE, StatKind.BLOCK, StatKind.STA, StatKind.STR, StatKind.AGI
            )
        }
        val narrowed = specs.filter { spec ->
            spec.distribution.keys.all { it in allowedKinds }
        }
        return if (narrowed.isNotEmpty()) narrowed else specs
    }

    /**
     * Evaluates random-enchant suffixes for a base AH item that has no suffix attached in the AH feed.
     *
     * - When [observedForeverSuffixes] is non-empty (suffixes actually seen in WoW: Forever AH scans,
     *   Forever KB/catalog entries, or character/MaruBridge data), evaluates **strictly** those
     *   confirmed suffixes and marks the evaluation [RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL].
     * - When [observedForeverSuffixes] is empty, evaluates speculative fallback rolls (narrowed only
     *   by the item's own Forever [baseStats] profile when present — never by hardcoded Classic 1.12
     *   armor-class bans) and marks the evaluation [RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL].
     */
    internal fun evaluateBestSpecRolls(
        itemLevel: Int,
        inventoryType: Int,
        rarity: ItemRarity,
        baseStats: CharacterStats,
        usableSlots: List<GearSlot>,
        equippedBefore: Map<GearSlot, Pair<CharacterStats, Double>>,
        scorer: GearScore,
        currentHit: Double?,
        newSpeed: Double = 0.0,
        observedForeverSuffixes: Set<String> = emptySet()
    ): SpecRollEvaluation? {
        if (usableSlots.isEmpty()) return null
        val effectiveIlvl = itemLevel.takeIf { it > 0 } ?: 10
        val allowDefense = scorer.role == GearScoreRole.TANK
        val normalizedObserved = observedForeverSuffixes
            .mapNotNull { matchSuffixLabel(it) }
            .toSet()
        val hasObservedPool = normalizedObserved.isNotEmpty()
        val candidateSpecs = if (hasObservedPool) {
            KNOWN_SUFFIXES.filter { spec ->
                spec.canonicalLabel in normalizedObserved && (!spec.isDefensive || allowDefense)
            }
        } else {
            val baseCandidates = KNOWN_SUFFIXES.filter { spec ->
                (!spec.isDefensive || allowDefense) &&
                    (spec.canonicalLabel in CANDIDATE_ORDER_LABELS || (allowDefense && spec.isDefensive))
            }
            filterFallbackSpecsByBaseStats(baseCandidates, baseStats)
        }
        if (candidateSpecs.isEmpty()) return null
        var bestSlot = usableSlots.first()
        var bestRoll: ResolvedSuffix? = null
        var bestCombinedStats = baseStats
        var bestBeforeStats = CharacterStats()
        var bestBreakdown: List<Pair<String, Double>> = emptyList()
        var bestGain = Double.NEGATIVE_INFINITY

        val perRollBest = mutableListOf<Pair<ResolvedSuffix, Double>>()
        for (spec in candidateSpecs) {
            val suffixStats = buildStatsForSpec(spec, effectiveIlvl, inventoryType, usableSlots.first(), rarity)
            if (suffixStats == CharacterStats()) continue
            var topRollGain = Double.NEGATIVE_INFINITY
            for (slot in usableSlots) {
                val perSlotStats = if (slot == usableSlots.first()) suffixStats else {
                    buildStatsForSpec(spec, effectiveIlvl, inventoryType, slot, rarity)
                }
                val combined = baseStats + perSlotStats
                val (beforeStats, oldSpeed) = equippedBefore[slot] ?: (CharacterStats() to 0.0)
                val changes = scorer.compare(
                    old = beforeStats,
                    new = combined,
                    currentHit = currentHit,
                    slot = slot,
                    oldSpeed = oldSpeed,
                    newSpeed = newSpeed
                ) ?: continue
                val gain = changes.sumOf { it.second }
                if (gain > topRollGain) topRollGain = gain
                if (gain > bestGain) {
                    bestGain = gain
                    bestSlot = slot
                    bestRoll = ResolvedSuffix(spec.canonicalLabel, perSlotStats)
                    bestCombinedStats = combined
                    bestBeforeStats = beforeStats
                    bestBreakdown = changes
                }
            }
            if (topRollGain > 0.05) {
                perRollBest += ResolvedSuffix(spec.canonicalLabel, suffixStats) to topRollGain
            }
        }
        if (bestRoll == null || bestGain <= 0.05) return null
        val topRolls = perRollBest
            .sortedWith(
                compareByDescending<Pair<ResolvedSuffix, Double>> { it.second }
                    .thenByDescending { it.first.canonicalLabel == bestRoll.canonicalLabel }
            )
            .take(3)
            .map { it.first }
        return SpecRollEvaluation(
            topRolls = if (topRolls.isNotEmpty()) topRolls else listOf(bestRoll),
            bestSlot = bestSlot,
            bestStats = bestCombinedStats,
            bestBeforeStats = bestBeforeStats,
            bestBreakdown = bestBreakdown,
            bestGain = bestGain,
            confidence = if (hasObservedPool) {
                RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL
            } else {
                RandomSuffixRollConfidence.UNVERIFIED_THEORETICAL
            },
            observedSuffixCount = normalizedObserved.size
        )
    }

    /**
     * Parses either `"Best roll: ..."` / `"Also good: ..."` or legacy `"Top rolls: ..."` notes from
     * [longevityLabel] into a cleanly highlighted #1 roll and up to [maxRunnersUp] runner-ups.
     */
    fun parseTopRollsBreakdown(
        longevityLabel: String,
        maxRunnersUp: Int = 2
    ): FormattedRollBreakdown? {
        val lines = longevityLabel.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val explicitBest = lines.firstNotNullOfOrNull { line ->
            when {
                line.startsWith("Best roll:") -> line.removePrefix("Best roll:").trim()
                line.startsWith("Possible roll:") -> line.removePrefix("Possible roll:").trim()
                else -> null
            }?.takeIf { it.isNotEmpty() }
        }
        if (explicitBest != null) {
            val explicitRunners = lines.firstOrNull { it.startsWith("Also good:") }
                ?.removePrefix("Also good:")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            return FormattedRollBreakdown(
                bestRollLabel = explicitBest,
                runnerUpLabel = explicitRunners
            )
        }
        val legacyLine = lines.firstOrNull { it.startsWith("Top rolls:") }
            ?.removePrefix("Top rolls:")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val entries = splitTopRollEntries(legacyLine)
        val first = entries.firstOrNull() ?: return null
        val bestFormatted = formatEntry(first, useBulletWithCommas = true)
        val runnerUps = entries.drop(1).take(maxRunnersUp)
        val runnerUpText = if (runnerUps.isEmpty()) null else {
            runnerUps.joinToString(" · ") { formatEntry(it, useBulletWithCommas = false) }
        }
        return FormattedRollBreakdown(
            bestRollLabel = bestFormatted,
            runnerUpLabel = runnerUpText
        )
    }

    /**
     * Formats the Gear card's best/possible roll pill without repeating the evaluated suffix name
     * when [itemTitle] already includes it (e.g. `"Royal Boots of the Gorilla"` ->
     * `"Possible roll: +10 Str, +10 Int"` instead of `"Possible roll: of the Gorilla · +10 Str, +10 Int"`).
     * When [itemTitle] does not include the suffix, keeps the suffix name in the pill.
     */
    fun formatBestRollPillLabel(
        itemTitle: String,
        bestRollLabel: String,
        isUnverifiedRoll: Boolean
    ): String {
        val prefix = if (isUnverifiedRoll) "Possible roll (not confirmed on AH)" else "Best roll"
        val cleanRoll = bestRollLabel.trim()
        if (cleanRoll.isEmpty()) return prefix

        val bulletIdx = cleanRoll.indexOf(" · ")
        val suffixPart: String
        val statsPart: String?
        if (bulletIdx > 0) {
            suffixPart = cleanRoll.substring(0, bulletIdx).trim()
            statsPart = cleanRoll.substring(bulletIdx + 3).trim().takeIf { it.isNotEmpty() }
        } else {
            val openIdx = cleanRoll.indexOf('(')
            val closeIdx = cleanRoll.lastIndexOf(')')
            if (openIdx > 0 && closeIdx > openIdx) {
                suffixPart = cleanRoll.substring(0, openIdx).trim()
                statsPart = cleanRoll.substring(openIdx + 1, closeIdx).trim().takeIf { it.isNotEmpty() }
            } else {
                suffixPart = cleanRoll
                statsPart = null
            }
        }

        val titleIncludesSuffix = if (suffixPart.isEmpty()) {
            false
        } else {
            val matchIdx = itemTitle.indexOf(suffixPart, ignoreCase = true)
            if (matchIdx < 0) {
                false
            } else {
                val beforeOk = matchIdx == 0 || !itemTitle[matchIdx - 1].isLetterOrDigit()
                val afterIdx = matchIdx + suffixPart.length
                val afterOk = afterIdx == itemTitle.length || !itemTitle[afterIdx].isLetterOrDigit()
                beforeOk && afterOk
            }
        }

        return if (titleIncludesSuffix) {
            if (statsPart != null) "$prefix: $statsPart" else prefix
        } else {
            "$prefix: $cleanRoll"
        }
    }

    private fun splitTopRollEntries(raw: String): List<String> {
        val result = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in raw.indices) {
            when (raw[i]) {
                '(' -> depth++
                ')' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    val part = raw.substring(start, i).trim()
                    if (part.isNotEmpty()) result += part
                    start = i + 1
                }
            }
        }
        val tail = raw.substring(start).trim()
        if (tail.isNotEmpty()) result += tail
        return result
    }

    private fun formatEntry(entry: String, useBulletWithCommas: Boolean): String {
        val openIdx = entry.indexOf('(')
        val closeIdx = entry.lastIndexOf(')')
        if (openIdx <= 0 || closeIdx <= openIdx) return entry.trim()
        val suffixName = entry.substring(0, openIdx).trim()
        val statsRaw = entry.substring(openIdx + 1, closeIdx).trim()
        val statParts = statsRaw.split('/').map { it.trim() }.filter { it.isNotEmpty() }
        return if (useBulletWithCommas) {
            "$suffixName · ${statParts.joinToString(", ")}"
        } else {
            "$suffixName (${statParts.joinToString("/")})"
        }
    }

    fun formatCompactStats(stats: CharacterStats, separator: String = " / "): String = buildList {
        if (stats.strength > 0.0) add("+${stats.strength.roundToInt()} Str")
        if (stats.agility > 0.0) add("+${stats.agility.roundToInt()} Agi")
        if (stats.stamina > 0.0) add("+${stats.stamina.roundToInt()} Sta")
        if (stats.intellect > 0.0) add("+${stats.intellect.roundToInt()} Int")
        if (stats.spirit > 0.0) add("+${stats.spirit.roundToInt()} Spi")
        if (stats.attackPower > 0.0) add("+${stats.attackPower.roundToInt()} AP")
        if (stats.spellPower > 0.0) add("+${stats.spellPower.roundToInt()} SP")
        if (stats.healingPower > 0.0) add("+${stats.healingPower.roundToInt()} Heal")
        if (stats.mp5 > 0.0) add("+${stats.mp5.roundToInt()} MP5")
        if (stats.defense > 0.0) add("+${stats.defense.roundToInt()} Def")
        if (stats.dodgePct > 0.0) add("+${stats.dodgePct.roundToInt()}% Dodge")
        if (stats.blockPct > 0.0) add("+${stats.blockPct.roundToInt()}% Block")
    }.joinToString(separator)
}
