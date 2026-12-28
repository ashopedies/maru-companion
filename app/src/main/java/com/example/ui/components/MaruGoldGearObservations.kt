package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.MaterialVerdictObservation
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.GearMaruCallout
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketPriceSourceId
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatGoldCompact
import com.example.domain.gainPerGold
import com.example.ui.screens.MaterialDecision
import com.example.ui.screens.MaterialVerdict
import com.example.ui.theme.maruColors
import java.util.Locale
import kotlin.math.abs

@DrawableRes
internal fun resolveObservationBadgeDrawableRes(
    activeClass: WowClass?,
    matchClassLook: Boolean
): Int = when {
    matchClassLook && activeClass == WowClass.WARRIOR -> R.drawable.img_maru_merchant_warrior_1796561418038
    matchClassLook && activeClass == WowClass.MAGE -> R.drawable.img_maru_merchant_mage_1796561426886
    else -> R.drawable.img_maru_anime_merchant_1796557522819
}

internal data class MaruSingleObservation(
    val id: String,
    val message: String,
    val targetItemId: Int? = null,
    val targetRecipeId: Int? = null,
    val testTag: String
)

private data class CraftVerdictKey(
    val finishedItemId: Int,
    val observedAtEpochMs: Long,
    val basis: String = "MARKED_MATERIAL_PER_CRAFT"
)

/**
 * Counts unique profitable crafting verdicts across My Materials rows so multiple materials
 * feeding the same recipe and market snapshot count as one craft verdict rather than N.
 */
internal fun countDistinctMaterialCrafts(decisions: List<MaterialDecision>): Int =
    decisions
        .filter {
            !it.isKnownVendorOrCoal &&
                !MakeGoldEngine.isVendorSourcedItem(it.id) &&
                it.verdict == MaterialVerdict.KEEP &&
                it.best != null &&
                (it.best.markedGain ?: 0L) > 0L
        }
        .map { decision ->
            val best = requireNotNull(decision.best)
            CraftVerdictKey(
                finishedItemId = best.spec.finishedItemId,
                observedAtEpochMs = best.observedAtEpochMs ?: 0L
            )
        }
        .distinct()
        .size

/**
 * Resolves at most ONE compact, data-backed Maru observation for My Materials:
 * 1) A verified scan-to-scan verdict flip (requiring 2 comparable scans with `KEEP <-> SELL`).
 * 2) Two or more listed materials sharing the exact same profitable craft verdict (count once,
 *    clearly framed per marked batch without implying the player can craft multiple times).
 * Returns null (quiet state) when nothing cross-item or cross-scan adds value.
 */
internal fun resolveGoldMaterialsObservation(
    decisions: List<MaterialDecision>,
    verdictMemory: Map<String, MaterialVerdictObservation>,
    characterId: String?,
    region: WowRegion,
    ruleset: WowRuleset,
    faction: WowFaction,
    sourceId: MarketPriceSourceId = MarketPriceSourceId.AHLEDGER
): MaruSingleObservation? {
    val nonVendorDecisions = decisions.filterNot {
        it.isKnownVendorOrCoal || MakeGoldEngine.isVendorSourcedItem(it.id)
    }
    if (nonVendorDecisions.isEmpty()) return null

    // 1. Scan-to-scan verdict flip (strictly verified across 2 comparable timestamps)
    if (!characterId.isNullOrBlank()) {
        val definitive = setOf(MaterialVerdict.KEEP.name, MaterialVerdict.SELL.name)
        val flipped = nonVendorDecisions
            .mapNotNull { decision ->
                if (decision.verdict.name !in definitive) return@mapNotNull null
                val key = MaterialVerdictObservation.key(characterId, region, ruleset, faction, decision.id)
                val obs = verdictMemory[key]?.takeIf { it.isFrom(sourceId) } ?: return@mapNotNull null
                val prevVerdict = obs.previousVerdictName ?: return@mapNotNull null
                val prevTs = obs.previousObservedAtEpochMs ?: return@mapNotNull null
                if (prevVerdict !in definitive || obs.verdictName !in definitive) return@mapNotNull null
                if (obs.observedAtEpochMs <= prevTs) return@mapNotNull null
                if (obs.verdictName != decision.verdict.name || prevVerdict == obs.verdictName) return@mapNotNull null
                decision to obs
            }
            .maxByOrNull { (decision, _) -> abs(decision.best?.markedGain ?: 0L) }

        if (flipped != null) {
            val (decision, obs) = flipped
            val gain = decision.best?.markedGain
            val recipeName = decision.best?.spec?.name ?: obs.bestRecipeName
            val msg = if (obs.verdictName == MaterialVerdict.KEEP.name) {
                buildString {
                    append("${decision.name} switched from sell raw to craft")
                    if (!recipeName.isNullOrBlank()) append(" ($recipeName")
                    if (gain != null && gain > 0L) {
                        append(if (!recipeName.isNullOrBlank()) " · " else " (")
                        append("+${formatGoldCompact(gain)}/craft")
                    }
                    if (!recipeName.isNullOrBlank() || (gain != null && gain > 0L)) append(")")
                    append(".")
                }
            } else {
                buildString {
                    append("${decision.name} switched from craft to sell raw")
                    if (gain != null && gain < 0L) {
                        append(" (${formatGoldCompact(abs(gain))} below raw value)")
                    }
                    append(".")
                }
            }
            return MaruSingleObservation(
                id = "gold_flip_${decision.id}",
                message = msg,
                targetItemId = decision.id,
                targetRecipeId = decision.best?.spec?.finishedItemId,
                testTag = "gold_single_maru_observation"
            )
        }
    }

    // 2. Shared recipe deduplication across 2+ listed materials
    val sharedGroup = nonVendorDecisions
        .filter { it.verdict == MaterialVerdict.KEEP && it.best != null && (it.best.markedGain ?: 0L) > 0L }
        .groupBy { decision ->
            val best = requireNotNull(decision.best)
            CraftVerdictKey(
                finishedItemId = best.spec.finishedItemId,
                observedAtEpochMs = best.observedAtEpochMs ?: 0L
            )
        }
        .values
        .filter { it.size >= 2 }
        .maxByOrNull { group -> group.first().best?.markedGain ?: 0L }

    if (sharedGroup != null) {
        val sortedGroup = sharedGroup.sortedBy { it.name.lowercase(Locale.ROOT) }
        val leadBest = requireNotNull(sortedGroup.first().best)
        val gainText = formatGoldCompact(requireNotNull(leadBest.markedGain))
        val namesSummary = when (sortedGroup.size) {
            2 -> "${sortedGroup[0].name} and ${sortedGroup[1].name} both feed"
            else -> "${sortedGroup[0].name}, ${sortedGroup[1].name} (+${sortedGroup.size - 2} more) feed"
        }
        return MaruSingleObservation(
            id = "gold_shared_${leadBest.spec.finishedItemId}",
            message = "$namesSummary ${leadBest.spec.name} — 1 craft verdict (+$gainText per marked batch).",
            targetItemId = sortedGroup.first().id,
            targetRecipeId = leadBest.spec.finishedItemId,
            testTag = "gold_single_maru_observation"
        )
    }

    return null
}

/**
 * Resolves at most ONE AH Upgrade trade-off observation when the best pts/gold item differs
 * meaningfully (>= 0.5 pts) from the highest total point gain item. Returns null when the top
 * value option is already the biggest upgrade or fewer than 2 verified positive upgrades exist.
 */
internal fun resolveAhUpgradeTradeoffObservation(
    offers: List<UpgradeCandidateResult>,
    scorer: GearScore,
    equippedBySlot: Map<GearSlot, EquippedSlotItem>,
    currentHit: Double?
): MaruSingleObservation? {
    if (offers.size < 2) return null
    data class EvaluatedOffer(
        val offer: UpgradeCandidateResult,
        val delta: Double,
        val priceCopper: Long,
        val ptsPerGold: Double
    )
    val evaluated = offers.mapNotNull { offer ->
        val price = offer.ahPriceCopper?.takeIf { it > 0L } ?: return@mapNotNull null
        val eval = com.example.domain.GearUpgradeBrowser.evaluateOffer(
            offer = offer,
            scorer = scorer,
            equipped = equippedBySlot[offer.item.slot],
            currentHit = currentHit,
            equippedBySlot = equippedBySlot
        )
        if (!com.example.domain.GearUpgradeBrowser.isPositiveUpgrade(eval.deltaPoints, eval.gainPercent)) {
            return@mapNotNull null
        }
        val ppg = eval.ptsPerGold ?: (eval.deltaPoints / (price / 10_000.0))
        EvaluatedOffer(offer, eval.deltaPoints, price, ppg)
    }
    if (evaluated.size < 2) return null

    val bestValue = evaluated.maxByOrNull { it.ptsPerGold } ?: return null
    val bestGain = evaluated.maxByOrNull { it.delta } ?: return null
    if (bestValue.offer.item.itemId == bestGain.offer.item.itemId) return null
    if (bestGain.delta - bestValue.delta < 0.5) return null

    val ppgLabel = if (bestValue.ptsPerGold < 0.01) {
        "<0.01"
    } else {
        String.format(Locale.US, "%.2f", bestValue.ptsPerGold)
    }
    val gainLabel = String.format(Locale.US, "+%.1f", bestGain.delta)
    val bestValueName = ItemDisplayResolver.displayOfferName(bestValue.offer)
    val bestGainName = ItemDisplayResolver.displayOfferName(bestGain.offer)
    return MaruSingleObservation(
        id = "ah_tradeoff_${bestValue.offer.item.itemId}_${bestGain.offer.item.itemId}",
        message = "$bestValueName leads value ($ppgLabel pts/g for ${formatGoldCompact(bestValue.priceCopper)}), while $bestGainName gives the largest gain ($gainLabel pts at ${formatGoldCompact(bestGain.priceCopper)}).",
        targetItemId = bestGain.offer.item.itemId,
        testTag = "gear_single_maru_observation"
    )
}

@Composable
internal fun MaruSingleObservationCard(
    observation: MaruSingleObservation,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val mascot = LocalMaruMascot.current
    val badgeRes = resolveObservationBadgeDrawableRes(
        activeClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    Surface(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag(observation.testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .border(1.25.dp, MaterialTheme.maruColors.coinGold.copy(alpha = 0.72f), CircleShape)
                    .testTag("observation_merchant_badge")
            ) {
                Image(
                    painter = painterResource(badgeRes),
                    contentDescription = "Quartermaster tip",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = observation.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Inspect",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun GearTopMaruCalloutBanner(
    callout: GearMaruCallout,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mascot = LocalMaruMascot.current
    val badgeRes = resolveObservationBadgeDrawableRes(
        activeClass = mascot.activeClass,
        matchClassLook = mascot.matchClassLook
    )
    val accentBorderColor = when (callout) {
        is GearMaruCallout.PowerJump -> MaterialTheme.maruColors.coinGold.copy(alpha = 0.55f)
        is GearMaruCallout.LaggingSlot -> if (callout.isExtremeRelic) {
            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.65f)
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
        }
    }
    val actionContentDescription = when (callout) {
        is GearMaruCallout.PowerJump -> "Inspect ${callout.itemName}"
        is GearMaruCallout.LaggingSlot -> "Filter ${callout.slotLabel} upgrades"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, accentBorderColor),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("gear_top_maru_callout")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .border(1.25.dp, MaterialTheme.maruColors.coinGold.copy(alpha = 0.75f), CircleShape)
                    .testTag("observation_merchant_badge")
            ) {
                Image(
                    painter = painterResource(badgeRes),
                    contentDescription = "Maru gear callout",
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Text(
                text = callout.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("gear_top_maru_callout_text")
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = actionContentDescription,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

