package com.example.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Plain-language recommendation verdict derived strictly from verified comparison data.
 * Never invents combat performance or item mechanics when data is missing or incomplete.
 */
enum class GearComparisonVerdict(val label: String) {
    UPGRADE("Upgrade"),
    SMALL_GAIN("Small gain"),
    SIDEGRADE("Sidegrade"),
    DOWNGRADE("Downgrade"),
    CANT_TELL("Can't tell")
}

/**
 * How trustworthy the current comparison conclusion is based on available item/character data.
 */
enum class GearComparisonReliability(val label: String) {
    HIGH("Reliable"),
    MODERATE("Compare with care"),
    LOW("Incomplete data")
}

/**
 * Relevance tier of a stat trade-off row for the active specialization.
 */
enum class GearStatRelevance {
    PRIMARY,
    SECONDARY,
    UNWEIGHTED
}

/**
 * A single stat change or missing-data indicator in a gear comparison,
 * prioritized by relevance to the active specialization.
 */
data class GearStatTradeOffRow(
    val statName: String,
    val rawDeltaText: String,
    val weightedPoints: Double? = null,
    val isGain: Boolean = false,
    val isLoss: Boolean = false,
    val isMissingData: Boolean = false,
    val relevance: GearStatRelevance = GearStatRelevance.PRIMARY,
    val detailNote: String? = null
)

/**
 * Compact chip label shown on Gear cards when a comparison involves an unscored effect/proc/stat
 * or an item set bonus.
 */
enum class UnscoredEffectChipKind(val label: String) {
    EFFECT("Effect not scored"),
    SET_BONUS("Set bonus not scored")
}

/**
 * Identifies a single item involved in an unscored-effect or set-bonus comparison warning.
 */
data class UnscoredEffectAffectedItem(
    val roleLabel: String,
    val itemName: String,
    val effectLines: List<String> = emptyList(),
    val setBonusLines: List<String> = emptyList()
) {
    val flaggedLines: List<String>
        get() = effectLines + setBonusLines
}

/** A stat line left out of the warning because the active profile gives it no value. */
data class NotRelevantEffectLine(val itemName: String, val line: String)

/**
 * Structured detail backing the tappable `"Effect not scored"` / `"Set bonus not scored"` chip
 * on Gear upgrade cards so tapping opens the full explanation and names the affected item(s).
 */
data class UnscoredEffectWarningDetail(
    val chipKind: UnscoredEffectChipKind,
    val explanation: String,
    val affectedItems: List<UnscoredEffectAffectedItem>,
    /** True when only worn gear has the unscored effect, not the candidate. */
    val isOnlyWornEffect: Boolean = false,
    val notRelevantLines: List<NotRelevantEffectLine> = emptyList()
) {
    val chipLabel: String
        get() = if (chipKind == UnscoredEffectChipKind.EFFECT && isOnlyWornEffect) {
            WORN_EFFECT_CHIP_LABEL
        } else {
            chipKind.label
        }

    companion object {
        const val WORN_EFFECT_CHIP_LABEL = "Worn item: effect not scored"
    }
}

/**
 * Transparent, human-readable comparison assessment built exclusively from verified
 * [GearScore], [GearUpgradeBrowser.UnifiedGearSwapEvaluation], and equipped/candidate item metadata.
 * Shared across Companion and Journey product flavors.
 */
data class GearComparisonAssessment(
    val verdict: GearComparisonVerdict,
    val reliability: GearComparisonReliability,
    val explanation: String,
    val compactCardHint: String? = null,
    val caveats: List<String> = emptyList(),
    val pairedSlotNote: String? = null,
    val tradeOffRows: List<GearStatTradeOffRow> = emptyList(),
    val filteredWeightedContributions: List<Pair<String, Double>> = emptyList(),
    val isEmptySlot: Boolean = false,
    val hasMissingCriticalData: Boolean = false,
    val canTrustScore: Boolean = true,
    val unscoredEffectWarning: UnscoredEffectWarningDetail? = null
)

internal object GearComparisonAssessor {

    private const val DISPLAY_NOISE_FLOOR_PTS = 0.05
    private const val SMALL_GAIN_MAX_ABS_PTS = 1.5
    private const val SMALL_GAIN_MAX_REL_PCT = 3.0
    private const val SMALL_GAIN_MAX_REL_PTS = 5.0
    private const val SIDEGRADE_MAX_REL_PCT = 5.0
    private const val SIDEGRADE_MAX_ABS_PTS = 5.0
    private const val SIDEGRADE_MIN_TRADE_PTS = 1.0
    private const val SIDEGRADE_MIN_OPPOSING_RATIO = 0.35
    private const val SIGNIFICANT_UNWEIGHTED_ARMOR_DELTA = 150.0

    private enum class StatBucket(val phrase: String) {
        DAMAGE("damage"),
        HEALING("healing"),
        SUSTAIN("mana sustain"),
        SURVIVABILITY("survivability"),
        WEAPON("weapon damage"),
        STATS("stats")
    }

    internal fun assess(
        offer: UpgradeCandidateResult,
        eval: GearUpgradeBrowser.UnifiedGearSwapEvaluation,
        scorer: GearScore?,
        equipped: EquippedSlotItem?,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>? = null,
        currentHit: Double? = null,
        character: ForeverCharacter? = null,
        playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        candidateStatsOverride: CharacterStats? = null,
        candidateEffectLines: List<String> = emptyList(),
        candidateWeaponSpeedOverride: Double? = null
    ): GearComparisonAssessment {
        val item = offer.item
        val slot = item.slot
        val candidateStats = candidateStatsOverride ?: item.stats
        val candidateDb = ItemDisplayResolver.upgradeDbItemDetails(item.itemId)
        val effectiveCandidateEffects = candidateEffectLines.ifEmpty { candidateDb?.effectLines.orEmpty() }
        val candidateEffectClassification = UnscoredEffectClassifier.classify(
            lines = effectiveCandidateEffects,
            itemName = candidateDb?.name?.takeIf { it.isNotBlank() } ?: item.name,
            knownFlavorLines = candidateDb?.flavorDescriptionLines.orEmpty(),
            fallbackHasUnscoredEffects = candidateDb?.hasUnscoredEffects == true,
            plainStats = scorer?.let { PlainStatScoring(it, countedStats = candidateStats) }
        )
        val candidateHasUnscoredEffects = candidateEffectClassification.hasAny
        val candidateSpeed = candidateWeaponSpeedOverride?.takeIf { it > 0.0 }
            ?: eval.candidateWeaponSpeedSec.takeIf { it > 0.0 }
            ?: item.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: candidateDb?.weaponSpeedSec?.takeIf { it > 0.0 }
            ?: 0.0

        val resolvedEquipped = eval.resolvedEquipped ?: equipped?.let { GearUpgradeBrowser.resolveEquippedSlot(it, scorer = scorer) }
        val resolvedOffHand = eval.resolvedOffHand
        val isEmptySlot = equipped == null &&
            (offer.currentItemName.contains("empty", ignoreCase = true) ||
                (!eval.isSyntheticFixture && eval.equippedScore <= 0.0))

        val equippedStats = resolvedEquipped?.stats ?: CharacterStats()
        val combinedOldStats = eval.combinedReplacedStats ?: equippedStats
        val oldSpeed = resolvedEquipped?.weaponSpeedSec ?: 0.0

        val slotWeaponWeight = scorer?.weaponDpsWeightForSlot(slot) ?: 0.0
        val candidateIsOffHandNonWeapon = slot == GearSlot.OFF_HAND && (
            item.weaponType == WeaponType.SHIELD ||
                item.weaponType == WeaponType.HELD_IN_OFF_HAND ||
                item.armorType == ArmorType.SHIELD ||
                candidateDb?.inventoryType == 14 ||
                candidateDb?.inventoryType == 23
            )
        val equippedIsOffHandNonWeapon = slot == GearSlot.OFF_HAND && (
            resolvedEquipped?.isShield == true ||
                resolvedEquipped?.inventoryType == 14 ||
                resolvedEquipped?.inventoryType == 23
            )
        val candidateIsActiveWeapon = slotWeaponWeight > 0.0 &&
            (slot == GearSlot.MAIN_HAND || slot == GearSlot.RANGED || (slot == GearSlot.OFF_HAND && !candidateIsOffHandNonWeapon))
        val equippedIsActiveWeapon = slotWeaponWeight > 0.0 &&
            equipped != null &&
            (slot == GearSlot.MAIN_HAND || slot == GearSlot.RANGED || (slot == GearSlot.OFF_HAND && !equippedIsOffHandNonWeapon))

        val missingEquippedWeaponDps = equippedIsActiveWeapon &&
            equippedStats.weaponDps <= DISPLAY_NOISE_FLOOR_PTS &&
            candidateStats.weaponDps > DISPLAY_NOISE_FLOOR_PTS
        val missingCandidateWeaponDps = candidateIsActiveWeapon &&
            !eval.isSyntheticFixture &&
            candidateStats.weaponDps <= DISPLAY_NOISE_FLOOR_PTS &&
            equipped != null &&
            equippedStats.weaponDps > DISPLAY_NOISE_FLOOR_PTS

        val pairedSlotNote = buildPairedSlotNote(
            slot = slot,
            equippedBySlot = equippedBySlot,
            scorer = scorer,
            currentHit = currentHit
        )

        val caveats = mutableListOf<String>()
        var reliability = GearComparisonReliability.HIGH

        fun downgradeReliability(target: GearComparisonReliability) {
            if (target.ordinal > reliability.ordinal) {
                reliability = target
            }
        }

        // Enchanted equipped item vs unenchanted candidate
        val equippedEnchant = equipped?.enchantName?.trim()?.takeIf { it.isNotEmpty() }
        val displacedOffHandEnchant = if (eval.isTwoHandSwap) {
            resolvedOffHand?.equipped?.enchantName?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        if (equippedEnchant != null && displacedOffHandEnchant != null) {
            caveats += "Equipped items are enchanted ($equippedEnchant, $displacedOffHandEnchant); candidate is unenchanted."
            downgradeReliability(GearComparisonReliability.MODERATE)
        } else if (equippedEnchant != null) {
            caveats += "Equipped item has $equippedEnchant; candidate is unenchanted."
            downgradeReliability(GearComparisonReliability.MODERATE)
        } else if (displacedOffHandEnchant != null) {
            caveats += "Unequipped off-hand has $displacedOffHandEnchant; candidate is unenchanted."
            downgradeReliability(GearComparisonReliability.MODERATE)
        }

        // Unscored procs, effects, uncounted stats, or set bonuses
        val equippedClassification = resolvedEquipped?.unscoredEffectClassification ?: UnscoredEffectClassification()
        val offHandClassification = if (eval.isTwoHandSwap) {
            resolvedOffHand?.unscoredEffectClassification ?: UnscoredEffectClassification()
        } else {
            UnscoredEffectClassification()
        }
        val equippedHasAnyUnscored = equippedClassification.hasAny
        val offHandHasAnyUnscored = eval.isTwoHandSwap && offHandClassification.hasAny
        val candidateDisplayName = ItemDisplayResolver.displayOfferName(offer)
        val equippedDisplayName = equipped?.let { ItemDisplayResolver.displayName(it) }
            ?: offer.currentItemName.takeIf { it.isNotBlank() }
            ?: "Equipped item"
        val offHandDisplayName = eval.removedOffhandName?.takeIf { it.isNotBlank() }
            ?: resolvedOffHand?.equipped?.let { ItemDisplayResolver.displayName(it) }
            ?: "Unequipped off-hand"

        val affectedUnscoredItems = buildList {
            if (candidateHasUnscoredEffects) {
                add(
                    UnscoredEffectAffectedItem(
                        roleLabel = "Candidate",
                        itemName = candidateDisplayName,
                        effectLines = candidateEffectClassification.unscoredEffectLines,
                        setBonusLines = candidateEffectClassification.setBonusLines
                    )
                )
            }
            if (equippedHasAnyUnscored) {
                add(
                    UnscoredEffectAffectedItem(
                        roleLabel = "Equipped",
                        itemName = equippedDisplayName,
                        effectLines = equippedClassification.unscoredEffectLines,
                        setBonusLines = equippedClassification.setBonusLines
                    )
                )
            }
            if (offHandHasAnyUnscored) {
                add(
                    UnscoredEffectAffectedItem(
                        roleLabel = "Unequipped off-hand",
                        itemName = offHandDisplayName,
                        effectLines = offHandClassification.unscoredEffectLines,
                        setBonusLines = offHandClassification.setBonusLines
                    )
                )
            }
        }
        val anyFlaggedUnscoredEffect =
            candidateEffectClassification.hasUnscoredEffect ||
                equippedClassification.hasUnscoredEffect ||
                (eval.isTwoHandSwap && offHandClassification.hasUnscoredEffect)
        val anyFlaggedSetBonus =
            candidateEffectClassification.hasSetBonus ||
                equippedClassification.hasSetBonus ||
                (eval.isTwoHandSwap && offHandClassification.hasSetBonus)

        val unscoredEffectWarning: UnscoredEffectWarningDetail? = if (affectedUnscoredItems.isNotEmpty()) {
            val chipKind = if (anyFlaggedUnscoredEffect) {
                UnscoredEffectChipKind.EFFECT
            } else {
                UnscoredEffectChipKind.SET_BONUS
            }
            val warningExplanation = when {
                affectedUnscoredItems.size == 1 -> {
                    val only = affectedUnscoredItems.single()
                    when {
                        chipKind == UnscoredEffectChipKind.SET_BONUS ->
                            "${only.roleLabel} (${only.itemName}) is part of an item set. Set bonuses are not included in the score."
                        anyFlaggedSetBonus ->
                            "${only.roleLabel} (${only.itemName}) has an unscored effect and set bonus not included in the score."
                        else ->
                            "${only.roleLabel} (${only.itemName}) has an unscored effect, proc, or stat not included in the score."
                    }
                }
                chipKind == UnscoredEffectChipKind.SET_BONUS -> {
                    val itemList = affectedUnscoredItems.joinToString(" and ") { "${it.roleLabel} (${it.itemName})" }
                    "$itemList are part of item sets. Set bonuses are not included in the score."
                }
                else -> {
                    val itemList = affectedUnscoredItems.joinToString(" and ") { "${it.roleLabel} (${it.itemName})" }
                    "$itemList have unscored effects, procs, or set bonuses not included in the score."
                }
            }
            UnscoredEffectWarningDetail(
                chipKind = chipKind,
                explanation = warningExplanation,
                affectedItems = affectedUnscoredItems,
                isOnlyWornEffect = !candidateEffectClassification.hasUnscoredEffect,
                notRelevantLines = listOf(
                    candidateDisplayName to candidateEffectClassification,
                    equippedDisplayName to equippedClassification,
                    offHandDisplayName to offHandClassification
                ).flatMap { (itemName, classification) ->
                    classification.notRelevantLines.map { NotRelevantEffectLine(itemName, it) }
                }
            )
        } else {
            null
        }

        val equippedHasEffects = equippedHasAnyUnscored && !eval.equippedUnknown
        val offHandHasEffects = offHandHasAnyUnscored && !eval.offHandUnknownFor2H
        val unscoredCaveat: String? = when {
            candidateHasUnscoredEffects && !eval.candidateUnknown && (equippedHasEffects || offHandHasEffects) ->
                if (anyFlaggedUnscoredEffect) {
                    "Both items have unscored effects, procs, or set bonuses not included in the score."
                } else {
                    "Both items are part of item sets; set bonuses are not included in the score."
                }
            candidateHasUnscoredEffects && !eval.candidateUnknown ->
                if (candidateEffectClassification.hasUnscoredEffect) {
                    "Candidate has an unscored effect, proc, or set bonus not included in the score."
                } else {
                    "Candidate is part of an item set; set bonuses are not included in the score."
                }
            equippedHasEffects ->
                if (equippedClassification.hasUnscoredEffect) {
                    "Equipped item has an unscored effect, proc, or set bonus not included in the score."
                } else {
                    "Equipped item is part of an item set; set bonuses are not included in the score."
                }
            offHandHasEffects ->
                if (offHandClassification.hasUnscoredEffect) {
                    "Unequipped off-hand has an unscored effect or set bonus not included in the score."
                } else {
                    "Unequipped off-hand is part of an item set; set bonuses are not included in the score."
                }
            else -> null
        }
        if (unscoredCaveat != null) {
            caveats += unscoredCaveat
            downgradeReliability(GearComparisonReliability.MODERATE)
        }

        // Missing weapon speed on slow-weapon specs
        val usesWeaponSpeed = scorer?.usesWeaponSpeedForSlot(slot) == true
        val missingEquippedSpeed = usesWeaponSpeed &&
            equipped != null &&
            equippedStats.weaponDps > DISPLAY_NOISE_FLOOR_PTS &&
            oldSpeed <= 0.0
        val missingCandidateSpeed = usesWeaponSpeed &&
            candidateStats.weaponDps > DISPLAY_NOISE_FLOOR_PTS &&
            candidateSpeed <= 0.0
        if (missingEquippedSpeed || missingCandidateSpeed) {
            val which = when {
                missingEquippedSpeed && missingCandidateSpeed -> "both weapons"
                missingEquippedSpeed -> "your equipped weapon"
                else -> "the candidate weapon"
            }
            caveats += "Weapon speed is missing for $which — swing-speed bonus was not scored."
            downgradeReliability(GearComparisonReliability.MODERATE)
        }

        // Shields & defensive equipment checks
        val candidateIsShield = item.armorType == ArmorType.SHIELD ||
            item.weaponType == WeaponType.SHIELD ||
            candidateDb?.inventoryType == 14
        val equippedIsShield = resolvedEquipped?.isShield == true
        val displacedOffHandIsShield = eval.isTwoHandSwap && resolvedOffHand?.isShield == true
        if (scorer?.role == GearScoreRole.TANK) {
            val equippedShieldIncomplete = (equippedIsShield &&
                (equippedStats.armor <= 0.0 || (equippedStats.blockValue <= 0.0 && equippedStats.blockPct <= 0.0))) ||
                (displacedOffHandIsShield && resolvedOffHand != null &&
                    (resolvedOffHand.stats.armor <= 0.0 || (resolvedOffHand.stats.blockValue <= 0.0 && resolvedOffHand.stats.blockPct <= 0.0)))
            val candidateShieldIncomplete = candidateIsShield &&
                (candidateStats.armor <= 0.0 || (candidateStats.blockValue <= 0.0 && candidateStats.blockPct <= 0.0))
            if (equippedShieldIncomplete || candidateShieldIncomplete) {
                caveats += "Shield defensive stats (armor or block) may be incomplete."
                downgradeReliability(GearComparisonReliability.MODERATE)
            }
        } else {
            val armorDelta = candidateStats.armor - combinedOldStats.armor
            if ((equippedIsShield || displacedOffHandIsShield) && armorDelta <= -SIGNIFICANT_UNWEIGHTED_ARMOR_DELTA) {
                val lostArmor = abs(armorDelta).toInt()
                val shieldName = if (displacedOffHandIsShield) {
                    eval.removedOffhandName ?: "your shield"
                } else {
                    equipped?.let { ItemDisplayResolver.displayName(it) } ?: "your shield"
                }
                caveats += "Drops $shieldName (-$lostArmor Armor; survivability impact is lightly weighted for this spec)."
            }
        }

        // 2H swap off-hand note (if not already noted by shield caveat)
        val removedOffhand = eval.removedOffhandName?.trim()?.takeIf { it.isNotEmpty() }
        if (eval.isTwoHandSwap && removedOffhand != null &&
            caveats.none { it.contains(removedOffhand, ignoreCase = true) }
        ) {
            caveats += "Also unequips $removedOffhand (off-hand stats are deducted)."
        }

        // Random suffix roll caveats
        if (offer.isUnverifiedRandomSuffixGuess) {
            caveats += "Unverified random-suffix estimate — verify the exact suffix in-game."
            downgradeReliability(GearComparisonReliability.LOW)
        } else if (offer.isRandomSuffixRollEstimate) {
            caveats += "Estimated from observed random-suffix rolls — check the exact AH listing."
            downgradeReliability(GearComparisonReliability.MODERATE)
        }

        // Ambiguous hybrid role
        if (character != null && scorer?.isUsingPoiseWeights != true &&
            GearScore.isAmbiguousHybridRole(character, playIntent)
        ) {
            caveats += "Spec role is ambiguous — scored as ${scorer?.profile?.displayName ?: "default"}."
            downgradeReliability(GearComparisonReliability.MODERATE)
        }

        // Check hard "Can't tell" conditions first (missing / incompatible / unscorable data)
        val cantTellReason: String? = when {
            eval.mainHandTwoHandedForOh ->
                "Can't tell — equipping an off-hand requires replacing your two-handed weapon."
            eval.offHandUnknownFor2H ->
                "Can't tell — your equipped off-hand has unscored effects or missing stats."
            eval.equippedUnknown -> {
                if (resolvedEquipped?.hasUnscoredEffects == true) {
                    "Can't tell — your equipped item relies on an unscored effect or set bonus."
                } else {
                    "Can't tell — important item information is missing for your equipped slot."
                }
            }
            eval.candidateUnknown -> {
                if (candidateHasUnscoredEffects) {
                    "Can't tell — this item relies on an unscored effect or set bonus."
                } else {
                    "Can't tell — important item information is missing."
                }
            }
            eval.missingHitForCap ->
                "Can't tell — current Hit% is unavailable for a Hit-dependent comparison."
            missingEquippedWeaponDps ->
                "Can't tell — weapon DPS is missing for your equipped weapon."
            missingCandidateWeaponDps ->
                "Can't tell — weapon DPS is missing for this candidate weapon."
            scorer == null && !eval.isSyntheticFixture &&
                abs(eval.deltaPoints) < DISPLAY_NOISE_FLOOR_PTS &&
                eval.equippedScore <= 0.0 &&
                eval.candidateScore <= 0.0 ->
                "Can't tell — scoring data is unavailable for this comparison."
            else -> null
        }

        val rawBreakdown = eval.liveExplanation?.statBreakdown.orEmpty()
        val filteredWeighted = rawBreakdown.filter { abs(it.second) >= DISPLAY_NOISE_FLOOR_PTS }

        val displacedOffHandWeaponDps = if (eval.isTwoHandSwap && resolvedOffHand != null && !resolvedOffHand.isEffectOnlyOrUnknown) {
            resolvedOffHand.stats.weaponDps
        } else {
            0.0
        }
        val tradeOffRows = buildTradeOffRows(
            oldStats = combinedOldStats,
            oldMainHandWeaponDps = equippedStats.weaponDps,
            displacedOffHandWeaponDps = displacedOffHandWeaponDps,
            newStats = candidateStats,
            slot = slot,
            scorer = scorer,
            breakdown = rawBreakdown,
            oldSpeed = oldSpeed,
            newSpeed = candidateSpeed,
            usesWeaponSpeed = usesWeaponSpeed,
            missingEquippedSpeed = missingEquippedSpeed,
            missingCandidateSpeed = missingCandidateSpeed,
            missingEquippedWeaponDps = missingEquippedWeaponDps,
            missingCandidateWeaponDps = missingCandidateWeaponDps,
            missingHitForCap = eval.missingHitForCap,
            equippedUnknown = eval.equippedUnknown,
            candidateUnknown = eval.candidateUnknown,
            offHandUnknownFor2H = eval.offHandUnknownFor2H,
            ignoredWandDpsDelta = eval.liveExplanation?.ignoredWandDpsDelta
        )

        if (cantTellReason != null) {
            val isCantTellDrivenByUnscored = unscoredEffectWarning != null && (
                (eval.equippedUnknown && equippedHasAnyUnscored) ||
                    (eval.candidateUnknown && candidateHasUnscoredEffects) ||
                    (eval.offHandUnknownFor2H && offHandHasAnyUnscored)
                )
            return GearComparisonAssessment(
                verdict = GearComparisonVerdict.CANT_TELL,
                reliability = GearComparisonReliability.LOW,
                explanation = cantTellReason,
                compactCardHint = if (isCantTellDrivenByUnscored) null else cantTellReason,
                caveats = caveats.distinct(),
                pairedSlotNote = pairedSlotNote,
                tradeOffRows = tradeOffRows,
                filteredWeightedContributions = emptyList(),
                isEmptySlot = isEmptySlot,
                hasMissingCriticalData = true,
                canTrustScore = false,
                unscoredEffectWarning = unscoredEffectWarning
            )
        }

        // Scorable comparison: classify into Upgrade, Small gain, Sidegrade, or Downgrade
        val delta = eval.deltaPoints
        val equippedScore = eval.equippedScore
        val gainPercent = eval.gainPercent
        val role = scorer?.role ?: GearScoreRole.PHYSICAL

        val gains = filteredWeighted.filter { it.second > 0.0 }
        val losses = filteredWeighted.filter { it.second < 0.0 }
        val positivePts = gains.sumOf { it.second }
        val negativePts = losses.sumOf { abs(it.second) }
        val largerSide = max(positivePts, negativePts)
        val smallerSide = min(positivePts, negativePts)
        val hasMeaningfulTradeOff = positivePts >= SIDEGRADE_MIN_TRADE_PTS &&
            negativePts >= SIDEGRADE_MIN_TRADE_PTS &&
            largerSide > 0.0 &&
            (smallerSide / largerSide) >= SIDEGRADE_MIN_OPPOSING_RATIO

        val isCloseRelative = equippedScore > 0.0 &&
            abs(gainPercent) < SIDEGRADE_MAX_REL_PCT &&
            abs(delta) < SIDEGRADE_MAX_ABS_PTS

        val verdict = when {
            isEmptySlot && delta >= DISPLAY_NOISE_FLOOR_PTS -> GearComparisonVerdict.UPGRADE
            abs(delta) < DISPLAY_NOISE_FLOOR_PTS -> GearComparisonVerdict.SIDEGRADE
            !isEmptySlot && hasMeaningfulTradeOff && isCloseRelative -> GearComparisonVerdict.SIDEGRADE
            delta < -DISPLAY_NOISE_FLOOR_PTS -> GearComparisonVerdict.DOWNGRADE
            !isEmptySlot && (
                delta < SMALL_GAIN_MAX_ABS_PTS ||
                    (equippedScore > 0.0 && gainPercent < SMALL_GAIN_MAX_REL_PCT && delta < SMALL_GAIN_MAX_REL_PTS)
                ) -> GearComparisonVerdict.SMALL_GAIN
            else -> GearComparisonVerdict.UPGRADE
        }

        val isSoon = character != null && item.requiredLevel > character.level
        val explanation = buildConciseExplanation(
            verdict = verdict,
            isEmptySlot = isEmptySlot,
            slot = slot,
            role = role,
            gains = gains,
            losses = losses,
            hasMeaningfulTradeOff = hasMeaningfulTradeOff,
            isTwoHandSwap = eval.isTwoHandSwap && !eval.removedOffhandName.isNullOrBlank(),
            ignoredWandDpsDelta = eval.liveExplanation?.ignoredWandDpsDelta,
            profileName = scorer?.profile?.displayName,
            isSoon = isSoon,
            requiredLevel = item.requiredLevel
        )

        val nonUnscoredCaveats = if (unscoredCaveat != null) {
            caveats.filterNot { it == unscoredCaveat }
        } else {
            caveats
        }
        val compactCardHint = buildCompactCardHint(
            verdict = verdict,
            explanation = explanation,
            caveats = nonUnscoredCaveats,
            equippedEnchant = equippedEnchant,
            displacedOffHandEnchant = displacedOffHandEnchant,
            removedOffhandName = eval.removedOffhandName,
            isRandomEstimate = offer.isRandomSuffixRollEstimate
        )

        return GearComparisonAssessment(
            verdict = verdict,
            reliability = reliability,
            explanation = explanation,
            compactCardHint = compactCardHint,
            caveats = caveats.distinct(),
            pairedSlotNote = pairedSlotNote,
            tradeOffRows = tradeOffRows,
            filteredWeightedContributions = filteredWeighted,
            isEmptySlot = isEmptySlot,
            hasMissingCriticalData = false,
            canTrustScore = true,
            unscoredEffectWarning = unscoredEffectWarning
        )
    }

    private fun buildCompactCardHint(
        verdict: GearComparisonVerdict,
        explanation: String,
        caveats: List<String>,
        equippedEnchant: String?,
        displacedOffHandEnchant: String?,
        removedOffhandName: String?,
        isRandomEstimate: Boolean
    ): String? = when {
        verdict == GearComparisonVerdict.CANT_TELL -> explanation
        verdict == GearComparisonVerdict.SIDEGRADE -> explanation
        verdict == GearComparisonVerdict.SMALL_GAIN -> {
            if (equippedEnchant != null) {
                "Small gain · equipped has $equippedEnchant"
            } else {
                explanation
            }
        }
        equippedEnchant != null -> "Equipped has $equippedEnchant · candidate unenchanted"
        displacedOffHandEnchant != null -> "Removes enchanted off-hand ($displacedOffHandEnchant)"
        !removedOffhandName.isNullOrBlank() -> "Also removes $removedOffhandName"
        !isRandomEstimate && caveats.isNotEmpty() -> caveats.first()
        else -> null
    }

    private fun buildPairedSlotNote(
        slot: GearSlot,
        equippedBySlot: Map<GearSlot, EquippedSlotItem>?,
        scorer: GearScore?,
        currentHit: Double?
    ): String? {
        if (equippedBySlot == null) return null
        val (otherSlot, kindLabel) = when (slot) {
            GearSlot.FINGER1 -> GearSlot.FINGER2 to "ring"
            GearSlot.FINGER2 -> GearSlot.FINGER1 to "ring"
            GearSlot.TRINKET1 -> GearSlot.TRINKET2 to "trinket"
            GearSlot.TRINKET2 -> GearSlot.TRINKET1 to "trinket"
            else -> return null
        }
        val chosenItem = equippedBySlot[slot]
        val otherItem = equippedBySlot[otherSlot]
        if (chosenItem == null) {
            return "${slot.label} is empty — fills the open $kindLabel slot."
        }
        if (otherItem == null) {
            return "Compared against ${slot.label} (${otherSlot.label} is empty)."
        }
        val resolvedOther = GearUpgradeBrowser.resolveEquippedSlot(otherItem, scorer = scorer)
        if (resolvedOther.isEffectOnlyOrUnknown) {
            val otherName = ItemDisplayResolver.displayName(otherItem)
            return "${otherSlot.label} ($otherName) has unscored effects — compared against ${slot.label}."
        }
        if (scorer != null) {
            val resolvedChosen = GearUpgradeBrowser.resolveEquippedSlot(chosenItem, scorer = scorer)
            val chosenScore = scorer.scoreItem(resolvedChosen.stats, currentHit, slot, resolvedChosen.weaponSpeedSec)
            val otherScore = scorer.scoreItem(resolvedOther.stats, currentHit, otherSlot, resolvedOther.weaponSpeedSec)
            if (otherScore > chosenScore + DISPLAY_NOISE_FLOOR_PTS) {
                return "Compared against your weaker $kindLabel slot (${slot.label})."
            }
        }
        return null
    }

    private fun statBucket(statName: String, role: GearScoreRole): StatBucket {
        val lower = statName.lowercase(Locale.ROOT)
        return when {
            lower.contains("stamina") ||
                lower.contains("armor") ||
                lower.contains("defense") ||
                lower.contains("dodge") ||
                lower.contains("parry") ||
                lower.contains("block") -> StatBucket.SURVIVABILITY

            lower.contains("healing") -> StatBucket.HEALING

            lower.contains("mp5") || lower.contains("spirit") -> StatBucket.SUSTAIN

            lower.contains("intellect") -> when (role) {
                GearScoreRole.HEALER -> StatBucket.SUSTAIN
                GearScoreRole.CASTER -> StatBucket.SUSTAIN
                else -> StatBucket.STATS
            }

            lower.contains("weapon dps") ||
                lower.contains("off-hand dps") ||
                lower.contains("ranged dps") ||
                lower.contains("wand dps") ||
                lower.contains("main-hand hit") ||
                lower.contains("ranged shot") -> StatBucket.WEAPON

            lower.contains("strength") ||
                lower.contains("agility") ||
                lower.contains("attack power") ||
                lower.contains("spell damage") ||
                lower.contains("hit") ||
                lower.contains("crit") ||
                lower.contains("haste") -> when (role) {
                GearScoreRole.HEALER -> StatBucket.HEALING
                else -> StatBucket.DAMAGE
            }

            else -> StatBucket.STATS
        }
    }

    private fun dominantBucket(
        entries: List<Pair<String, Double>>,
        role: GearScoreRole
    ): StatBucket? {
        if (entries.isEmpty()) return null
        return entries
            .groupBy { statBucket(it.first, role) }
            .maxByOrNull { (_, list) -> list.sumOf { abs(it.second) } }
            ?.key
    }

    private fun buildConciseExplanation(
        verdict: GearComparisonVerdict,
        isEmptySlot: Boolean,
        slot: GearSlot,
        role: GearScoreRole,
        gains: List<Pair<String, Double>>,
        losses: List<Pair<String, Double>>,
        hasMeaningfulTradeOff: Boolean,
        isTwoHandSwap: Boolean,
        ignoredWandDpsDelta: Double?,
        profileName: String?,
        isSoon: Boolean,
        requiredLevel: Int
    ): String {
        val soonSuffix = if (isSoon && requiredLevel > 0) " (usable at Lv $requiredLevel)" else ""
        val gainBucket = dominantBucket(gains, role)
        val lossBucket = dominantBucket(losses, role)

        return when (verdict) {
            GearComparisonVerdict.UPGRADE -> {
                val base = when {
                    isEmptySlot -> "Upgrade — fills an empty ${slot.label} slot with relevant stats."
                    hasMeaningfulTradeOff && gainBucket != null && lossBucket != null && gainBucket != lossBucket ->
                        "Upgrade — more ${gainBucket.phrase}, trading away some ${lossBucket.phrase}."
                    gainBucket == StatBucket.WEAPON ->
                        "Upgrade — stronger weapon damage for your specialization."
                    gainBucket == StatBucket.HEALING ->
                        "Upgrade — stronger healing stats for your specialization."
                    gainBucket == StatBucket.SURVIVABILITY ->
                        "Upgrade — stronger survivability for your specialization."
                    else ->
                        "Upgrade — more relevant stats for your specialization."
                }
                if (soonSuffix.isNotEmpty()) base.removeSuffix(".") + "$soonSuffix." else base
            }

            GearComparisonVerdict.SMALL_GAIN -> {
                val base = "Small gain — unlikely to make a noticeable difference."
                if (soonSuffix.isNotEmpty()) base.removeSuffix(".") + "$soonSuffix." else base
            }

            GearComparisonVerdict.SIDEGRADE -> {
                when {
                    gainBucket != null && lossBucket != null && gainBucket != lossBucket ->
                        "Sidegrade — trades ${lossBucket.phrase} for ${gainBucket.phrase}."
                    gains.isNotEmpty() && losses.isNotEmpty() -> {
                        val topGainStat = cleanStatDisplayName(gains.first().first)
                        val topLossStat = cleanStatDisplayName(losses.first().first)
                        if (!topGainStat.equals(topLossStat, ignoreCase = true)) {
                            "Sidegrade — trades $topLossStat for $topGainStat with similar overall value."
                        } else {
                            "Sidegrade — similar value for your specialization."
                        }
                    }
                    ignoredWandDpsDelta != null -> {
                        val prof = profileName ?: "this profile"
                        "Sidegrade — wand DPS is ignored under $prof."
                    }
                    else -> "Sidegrade — no meaningful difference for your specialization."
                }
            }

            GearComparisonVerdict.DOWNGRADE -> {
                when {
                    isTwoHandSwap && losses.any { it.first.contains("Off-hand", ignoreCase = true) } ->
                        "Downgrade — loses too much off-hand value when switching to two-handed."
                    gainBucket != null && lossBucket != null && gainBucket != lossBucket ->
                        "Downgrade — loses ${lossBucket.phrase} without enough ${gainBucket.phrase} to make up for it."
                    lossBucket == StatBucket.WEAPON ->
                        "Downgrade — weaker weapon damage for your specialization."
                    lossBucket == StatBucket.SURVIVABILITY ->
                        "Downgrade — loses important survivability for your specialization."
                    lossBucket == StatBucket.HEALING ->
                        "Downgrade — loses healing output for your specialization."
                    else ->
                        "Downgrade — fewer relevant stats for your specialization."
                }
            }

            GearComparisonVerdict.CANT_TELL ->
                "Can't tell — important item information is missing."
        }
    }

    private fun cleanStatDisplayName(rawLabel: String): String =
        rawLabel.substringBefore(" (cap").trim()

    private fun buildTradeOffRows(
        oldStats: CharacterStats,
        oldMainHandWeaponDps: Double,
        displacedOffHandWeaponDps: Double,
        newStats: CharacterStats,
        slot: GearSlot,
        scorer: GearScore?,
        breakdown: List<Pair<String, Double>>,
        oldSpeed: Double,
        newSpeed: Double,
        usesWeaponSpeed: Boolean,
        missingEquippedSpeed: Boolean,
        missingCandidateSpeed: Boolean,
        missingEquippedWeaponDps: Boolean,
        missingCandidateWeaponDps: Boolean,
        missingHitForCap: Boolean,
        equippedUnknown: Boolean,
        candidateUnknown: Boolean,
        offHandUnknownFor2H: Boolean,
        ignoredWandDpsDelta: Double?
    ): List<GearStatTradeOffRow> {
        val rows = mutableListOf<GearStatTradeOffRow>()
        val weightedByKey = breakdown.associate { (label, pts) ->
            cleanStatDisplayName(label).lowercase(Locale.ROOT) to pts
        }

        // 1. Explicit missing-data rows (never disguised as 0)
        if (equippedUnknown) {
            rows += GearStatTradeOffRow(
                statName = "Equipped item stats",
                rawDeltaText = "Missing / unscored",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY
            )
        }
        if (candidateUnknown) {
            rows += GearStatTradeOffRow(
                statName = "Candidate item stats",
                rawDeltaText = "Missing / unscored",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY
            )
        }
        if (offHandUnknownFor2H) {
            rows += GearStatTradeOffRow(
                statName = "Equipped off-hand stats",
                rawDeltaText = "Missing / unscored",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY
            )
        }
        if (missingHitForCap) {
            rows += GearStatTradeOffRow(
                statName = "Current Hit%",
                rawDeltaText = "Unavailable",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY,
                detailNote = "Needed for Hit cap check"
            )
        }
        if (missingEquippedWeaponDps) {
            rows += GearStatTradeOffRow(
                statName = if (slot == GearSlot.RANGED) "Ranged / Wand DPS" else "Weapon DPS",
                rawDeltaText = "Missing on equipped",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY
            )
        } else if (missingCandidateWeaponDps) {
            rows += GearStatTradeOffRow(
                statName = if (slot == GearSlot.RANGED) "Ranged / Wand DPS" else "Weapon DPS",
                rawDeltaText = "Missing on candidate",
                isMissingData = true,
                relevance = GearStatRelevance.PRIMARY
            )
        }
        if (missingEquippedSpeed || missingCandidateSpeed) {
            rows += GearStatTradeOffRow(
                statName = "Weapon speed",
                rawDeltaText = when {
                    missingEquippedSpeed && missingCandidateSpeed -> "Missing on both"
                    missingEquippedSpeed -> "Missing on equipped"
                    else -> "Missing on candidate"
                },
                isMissingData = true,
                relevance = GearStatRelevance.SECONDARY,
                detailNote = "Swing-speed bonus skipped"
            )
        }

        fun formatSignedNumber(delta: Double, isPercent: Boolean = false, unitSuffix: String = ""): String {
            if (isPercent) {
                return "${"%+.1f".format(Locale.US, delta)}%"
            }
            val rounded = round(delta)
            val base = if (abs(delta - rounded) < 0.05) {
                "%+d".format(Locale.US, rounded.toInt())
            } else {
                "%+.1f".format(Locale.US, delta)
            }
            return if (unitSuffix.isNotEmpty()) "$base $unitSuffix" else base
        }

        fun addStatRow(
            displayName: String,
            delta: Double,
            weightKeys: List<String>,
            isPercent: Boolean = false,
            unitSuffix: String = "",
            detailNote: String? = null
        ) {
            if (abs(delta) < DISPLAY_NOISE_FLOOR_PTS) return
            val matchedPts = weightKeys.firstNotNullOfOrNull { key -> weightedByKey[key] }
            val meaningfulPts = matchedPts?.takeIf { abs(it) >= DISPLAY_NOISE_FLOOR_PTS }
            val relevance = when {
                meaningfulPts != null -> GearStatRelevance.PRIMARY
                matchedPts != null -> GearStatRelevance.SECONDARY
                displayName == "Armor" && abs(delta) >= SIGNIFICANT_UNWEIGHTED_ARMOR_DELTA -> GearStatRelevance.SECONDARY
                else -> GearStatRelevance.UNWEIGHTED
            }
            val effectiveNote = detailNote ?: if (relevance == GearStatRelevance.UNWEIGHTED && scorer != null) {
                "Unweighted for ${scorer.profile.displayName}"
            } else {
                null
            }
            rows += GearStatTradeOffRow(
                statName = displayName,
                rawDeltaText = formatSignedNumber(delta, isPercent = isPercent, unitSuffix = unitSuffix),
                weightedPoints = meaningfulPts,
                isGain = delta > 0.0,
                isLoss = delta < 0.0,
                isMissingData = false,
                relevance = relevance,
                detailNote = effectiveNote
            )
        }

        // Weapon DPS (skip raw delta if we already emitted a missing weapon DPS row so missing isn't shown as +45 DPS from 0)
        if (!missingEquippedWeaponDps && !missingCandidateWeaponDps) {
            val weaponDpsDelta = newStats.weaponDps - oldMainHandWeaponDps
            val weaponLabel = when {
                slot == GearSlot.RANGED && (scorer?.profile?.wandDpsWeight ?: 0.0) > 0.0 -> "Wand DPS"
                slot == GearSlot.RANGED && scorer?.profile?.id?.startsWith("hunter_") == true -> "Ranged DPS"
                slot == GearSlot.RANGED -> "Wand / Ranged DPS"
                slot == GearSlot.OFF_HAND -> "Off-hand DPS"
                else -> "Weapon DPS"
            }
            val wandNote = if (ignoredWandDpsDelta != null && slot == GearSlot.RANGED) {
                "Ignored under ${scorer?.profile?.displayName ?: "this profile"}"
            } else null
            addStatRow(
                displayName = weaponLabel,
                delta = weaponDpsDelta,
                weightKeys = listOf("weapon dps", "wand dps", "ranged dps", "off-hand dps"),
                unitSuffix = "DPS",
                detailNote = wandNote
            )
            if (displacedOffHandWeaponDps >= DISPLAY_NOISE_FLOOR_PTS) {
                addStatRow(
                    displayName = "Off-hand DPS",
                    delta = -displacedOffHandWeaponDps,
                    weightKeys = listOf("off-hand dps"),
                    unitSuffix = "DPS",
                    detailNote = "Unequipped off-hand weapon"
                )
            }
        }

        // Weapon speed transition row (when both speeds are known and differ meaningfully)
        if (oldSpeed > 0.0 && newSpeed > 0.0 && abs(newSpeed - oldSpeed) >= 0.05) {
            val speedHitPts = weightedByKey["main-hand hit damage"] ?: weightedByKey["ranged shot damage"]
            val speedText = "${String.format(Locale.US, "%.2f", oldSpeed)}s → ${String.format(Locale.US, "%.2f", newSpeed)}s"
            val isSlower = newSpeed > oldSpeed
            rows += GearStatTradeOffRow(
                statName = "Weapon speed",
                rawDeltaText = speedText,
                weightedPoints = speedHitPts?.takeIf { abs(it) >= DISPLAY_NOISE_FLOOR_PTS },
                isGain = usesWeaponSpeed && isSlower,
                isLoss = usesWeaponSpeed && !isSlower,
                isMissingData = false,
                relevance = if (usesWeaponSpeed) GearStatRelevance.PRIMARY else GearStatRelevance.SECONDARY,
                detailNote = if (usesWeaponSpeed) {
                    if (isSlower) "Slower swings hit harder" else "Faster swings hit softer"
                } else null
            )
        }

        addStatRow("Strength", newStats.strength - oldStats.strength, listOf("strength"))
        addStatRow("Agility", newStats.agility - oldStats.agility, listOf("agility"))
        addStatRow("Stamina", newStats.stamina - oldStats.stamina, listOf("stamina"))
        addStatRow("Intellect", newStats.intellect - oldStats.intellect, listOf("intellect"))
        addStatRow("Spirit", newStats.spirit - oldStats.spirit, listOf("spirit"))
        addStatRow("Attack Power", newStats.attackPower - oldStats.attackPower, listOf("attack power"))
        addStatRow("Spell Power", newStats.spellPower - oldStats.spellPower, listOf("spell damage", "spell power"))
        addStatRow("Healing Power", newStats.healingPower - oldStats.healingPower, listOf("healing", "healing power"))
        addStatRow("Hit", newStats.hitPct - oldStats.hitPct, listOf("hit"), isPercent = true)
        addStatRow("Crit", newStats.critPct - oldStats.critPct, listOf("crit"), isPercent = true)
        addStatRow("Haste", newStats.hastePct - oldStats.hastePct, listOf("haste"), isPercent = true)
        addStatRow("MP5", newStats.mp5 - oldStats.mp5, listOf("mp5"))
        addStatRow("Armor", newStats.armor - oldStats.armor, listOf("armor"))
        addStatRow("Defense", newStats.defense - oldStats.defense, listOf("defense"))
        addStatRow("Dodge", newStats.dodgePct - oldStats.dodgePct, listOf("dodge"), isPercent = true)
        addStatRow("Parry", newStats.parryPct - oldStats.parryPct, listOf("parry"), isPercent = true)
        addStatRow("Block", newStats.blockPct - oldStats.blockPct, listOf("block"), isPercent = true)
        addStatRow("Block Value", newStats.blockValue - oldStats.blockValue, listOf("block value"))

        // Sort: missing critical data first -> PRIMARY by |weightedPoints| desc -> SECONDARY -> UNWEIGHTED
        return rows.sortedWith(
            compareByDescending<GearStatTradeOffRow> { it.isMissingData }
                .thenBy { it.relevance.ordinal }
                .thenByDescending { abs(it.weightedPoints ?: 0.0) }
                .thenBy { it.statName }
        )
    }
}
