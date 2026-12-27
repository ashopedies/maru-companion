package com.example.data

import com.example.domain.CraftGoldOpportunity
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DemandStatus
import com.example.domain.DropRateBasis
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldSegment
import com.example.domain.MakeGoldSort
import com.example.domain.MarketAlertKind
import com.example.domain.OpportunityReadiness
import com.example.domain.RandomSuffixRollConfidence
import com.example.domain.formatGoldCompact
import java.util.Locale
import kotlin.math.abs

/**
 * Picks what is worth suggesting under "What shall we do today?".
 *
 * Each category puts forward its best option, chosen from the app's own rankings and eligibility
 * checks, and the options then compete on one scale: how much it matters, how reachable it is for
 * this hero, how sure the data is and how recent. No category has a fixed place in the order.
 *
 * Pure and deterministic: the same input always gives the same list, whatever order the lists arrive in.
 */
internal object CompanionTodayRanker {

    const val MAX_SUGGESTIONS = 3

    /** Modest ideas only fill in when there is little else, so weak evidence means a shorter list. */
    private const val STRONG_SCORE = 50.0
    private const val MINIMUM_SCORE = 40.0
    private const val LIST_SIZE_WITH_MODEST_IDEAS = 2

    private const val MIN_GEAR_GAIN_PERCENT = 1.0
    private const val GEAR_OPTIONS_CONSIDERED = 5
    private const val NEAR_LEVEL_RANGE = 4
    private const val NEAR_SKILL_POINTS = 15
    private const val GUILD_ROSTER_MAX_AGE_MS = 7L * 24L * 3_600_000L
    private val PROFESSION_STEPS = listOf(75, 150, 225, 300)

    private enum class Category { GEAR, ATTUNEMENT, CRAFT, FARM, WATCH, PROFESSION, GUILD }

    private class Candidate(
        val category: Category,
        val suggestion: CompanionTodaySuggestion,
        val itemId: Int? = null,
        significance: Double,
        accessibility: Double,
        confidence: Double,
        freshness: Double
    ) {
        /** Out of 100: significance 50, accessibility 25, confidence 15, freshness 10. */
        val score: Double = significance + accessibility + confidence + freshness
    }

    fun rank(input: LivingCompanionInput, hero: ForeverCharacter): List<CompanionTodaySuggestion> {
        val fromMarket = if (input.isMarketForHero) {
            listOf(bestGear(input, hero), bestCraft(input, hero), bestFarm(input, hero), bestWatch(input))
        } else {
            emptyList()
        }
        val ranked = (fromMarket + listOf(attunement(input, hero), bestProfession(input), nearbyGuildmate(input, hero)))
            .filterNotNull()
            .filter { it.score >= MINIMUM_SCORE }
            .sortedWith(compareByDescending<Candidate> { it.score }.thenBy { it.category.ordinal }.thenBy { it.suggestion.id })
            .distinctBy { it.itemId?.let { id -> "item:$id" } ?: it.suggestion.id }
        val (strong, modest) = ranked.partition { it.score >= STRONG_SCORE }
        val chosen = strong.take(MAX_SUGGESTIONS)
        return (chosen + modest.take((LIST_SIZE_WITH_MODEST_IDEAS - chosen.size).coerceAtLeast(0))).map { it.suggestion }
    }

    // --- Gear -------------------------------------------------------------------------------------

    private fun bestGear(input: LivingCompanionInput, hero: ForeverCharacter): Candidate? =
        input.campfireGearFinds
            .asSequence()
            .filter {
                it.metricDelta > 0.05 && it.pctGain >= MIN_GEAR_GAIN_PERCENT &&
                    !it.isUnverifiedRandomSuffixGuess && it.item.requiredLevel <= hero.level
            }
            .take(GEAR_OPTIONS_CONSIDERED)
            .mapNotNull { find ->
                val price = find.ahPriceCopper?.takeIf { it > 0L }
                val quote = input.marketItems[find.item.itemId]?.takeIf { price == null || it.minBuyoutCopper == price }
                val age = priceAge(
                    observedAtMs = if (quote != null) quote.observedAtEpochMs else input.gearScanObservedAtMs ?: input.marketObservedAtMs,
                    isMarkedStale = quote?.isStale == true,
                    nowMs = input.nowMs
                )
                if (age == PriceAge.EXPIRED) return@mapNotNull null
                val money = input.characterMoneyCopper
                val tooDear = price != null && money != null && price > money
                val name = ItemDisplayResolver.displayOfferName(find, input.marketItems)
                val why = buildString {
                    append("Scores ${"%+.1f".format(Locale.US, find.metricDelta)} ${find.metricUnit} over ")
                    append("${find.currentItemName.ifBlank { "your current ${find.item.slot.label.lowercase(Locale.ROOT)} piece" }} for your setup")
                    append(if (price != null) ", listed at ${formatGoldCompact(price)}." else ".")
                    if (tooDear) append(" That's more than the ${formatGoldCompact(money)} I last saw on you.")
                }
                Candidate(
                    category = Category.GEAR,
                    itemId = find.item.itemId,
                    suggestion = CompanionTodaySuggestion(
                        id = "today_gear_${find.item.itemId}",
                        title = "Check $name",
                        whyRelevant = why,
                        actionLabel = "Inspect item",
                        action = CompanionSuggestionAction.OpenItemSheet(find.item.itemId, name),
                        caveat = priceCaveat(age, input)
                    ),
                    significance = significance(find.pctGain, reference = 5.0),
                    accessibility = if (tooDear) 8.0 else 25.0,
                    confidence = if (find.randomSuffixConfidence == RandomSuffixRollConfidence.CONFIRMED_FIXED_OR_EXPLICIT) 15.0 else 8.0,
                    freshness = age.points
                )
            }
            .firstBest()

    // --- Crafting ---------------------------------------------------------------------------------

    private enum class CraftStep { CRAFT_NOW, NEEDS_MATERIALS, NEEDS_RECIPE }

    private fun bestCraft(input: LivingCompanionInput, hero: ForeverCharacter): Candidate? {
        val options = MakeGoldEngine.sortCraftOpportunitiesForGain(
            input.craftGoldOpportunities.filter { opp ->
                opp.region == hero.region && opp.ruleset == hero.ruleset &&
                    opp.readiness == OpportunityReadiness.READY_NOW &&
                    // Within one percent of break-even isn't an opportunity.
                    (opp.estimatedEconomicMarginCopper ?: 0L) > opp.closeThreshold
            }
        ).mapNotNull { opp ->
            craftPriceAge(opp, input).takeIf { it != PriceAge.EXPIRED }?.let { opp to it }
        }
        // A recipe the hero is known to have beats any margin on one that isn't, and current prices beat old ones.
        val bestGroup = options.groupBy { (opp, age) ->
            (if (opp.isRecipeConfirmedKnown) 0 else 2) + (if (age == PriceAge.OLD || opp.usesCachedFallbackPrice) 1 else 0)
        }.minByOrNull { it.key }?.value.orEmpty()
        return bestGroup.asSequence().map { (opp, age) -> craftCandidate(opp, age, input, hero) }.firstBest()
    }

    private fun craftCandidate(
        opp: CraftGoldOpportunity,
        age: PriceAge,
        input: LivingCompanionInput,
        hero: ForeverCharacter
    ): Candidate {
        val margin = opp.estimatedEconomicMarginCopper ?: 0L
        val outlay = opp.cashOutlayNowCopper ?: 0L
        val money = input.characterMoneyCopper
        val toBuy = opp.reagents.filter { it.toBuyQty > 0 }
        val step = when {
            !opp.isRecipeConfirmedKnown -> CraftStep.NEEDS_RECIPE
            toBuy.none { it.buySource != "Vendor" } && opp.reagents.isNotEmpty() -> CraftStep.CRAFT_NOW
            else -> CraftStep.NEEDS_MATERIALS
        }
        val tooDear = money != null && outlay > money
        val name = opp.spec.name
        val estimate = "At last-seen asking prices a batch leaves about ${formatGoldCompact(margin)} est. margin, " +
            "after the ${(opp.spec.ahFeeRate * 100).toInt()}% AH cut and the full cost of materials."
        val status = when (step) {
            CraftStep.CRAFT_NOW -> if (toBuy.isEmpty()) {
                "You know the recipe and have the materials for a batch."
            } else {
                "You know the recipe and only need ${toBuy.joinToString(" and ") { it.itemName }} from a vendor."
            }
            CraftStep.NEEDS_MATERIALS -> {
                val stillNeeded = toBuy.filter { it.buySource != "Vendor" }
                val shown = stillNeeded.take(2).joinToString(", ") { "${it.toBuyQty}x ${it.itemName}" }
                val more = if (stillNeeded.size > 2) " and ${stillNeeded.size - 2} more" else ""
                "You know the recipe but still need $shown$more, about ${formatGoldCompact(outlay)} to buy."
            }
            CraftStep.NEEDS_RECIPE -> if (opp.isScannedUnlearned) {
                "Your ${opp.spec.profession} is high enough, but the recipe wasn't learned at your last scan."
            } else {
                "Your ${opp.spec.profession} is high enough, but I can't tell whether ${firstWord(hero.name)} knows the recipe."
            }
        }
        val caveats = listOfNotNull(
            priceCaveat(age, input),
            opp.priceBasisLabel.takeIf { opp.usesCachedFallbackPrice },
            opp.thinSupplyWarning,
            "It's on a cooldown I can't see.".takeIf { opp.spec.cooldownMinutes != null },
            "That's more than the ${formatGoldCompact(money ?: 0L)} I last saw on you.".takeIf { tooDear }
        )
        return Candidate(
            category = Category.CRAFT,
            itemId = opp.spec.finishedItemId,
            suggestion = CompanionTodaySuggestion(
                id = "today_craft_${opp.spec.finishedItemId}",
                title = when (step) {
                    CraftStep.CRAFT_NOW -> "Craft $name"
                    CraftStep.NEEDS_MATERIALS -> "Gather materials for $name"
                    CraftStep.NEEDS_RECIPE -> if (opp.isScannedUnlearned) "Look into learning $name" else "Check if you know $name"
                },
                whyRelevant = "$status $estimate",
                actionLabel = "Open craft",
                action = CompanionSuggestionAction.OpenCraft(
                    recipeId = opp.spec.finishedItemId,
                    recipeName = name,
                    isTransmute = opp.spec.cooldownMinutes != null
                ),
                caveat = caveats.joinToString(" ").ifBlank { null }
            ),
            significance = significance(margin.toDouble(), goldReference(hero)),
            accessibility = when {
                step == CraftStep.CRAFT_NOW -> 25.0
                step == CraftStep.NEEDS_RECIPE -> 4.0
                tooDear -> 6.0
                else -> 18.0
            },
            confidence = (if (!opp.isRecipeConfirmedKnown || opp.usesCachedFallbackPrice) 6.0 else 15.0) -
                (if (opp.thinSupplyWarning != null) 4.0 else 0.0) -
                (if (opp.demand.status == DemandStatus.LOW_DEMAND) 5.0 else 0.0),
            freshness = age.points
        )
    }

    /** A margin is only as current as the oldest quote in it. */
    private fun craftPriceAge(opp: CraftGoldOpportunity, input: LivingCompanionInput): PriceAge {
        val quotes = (listOf(opp.spec.finishedItemId) + opp.reagents.filter { it.buySource != "Vendor" }.map { it.itemId })
            .mapNotNull { input.marketItems[it] }
        return priceAge(
            observedAtMs = (quotes.map { it.observedAtEpochMs } + opp.observedAtEpochMs).filterNotNull().minOrNull(),
            isMarkedStale = opp.isStale || quotes.any { it.isStale },
            nowMs = input.nowMs
        )
    }

    // --- Farming ----------------------------------------------------------------------------------

    private fun bestFarm(input: LivingCompanionInput, hero: ForeverCharacter): Candidate? =
        MakeGoldEngine.sortFarmOpportunities(
            input.farmGoldOpportunities.filter { farm ->
                val minLevel = farm.spec.minLevel
                farm.region == hero.region && farm.ruleset == hero.ruleset &&
                    farm.readiness == OpportunityReadiness.READY_NOW &&
                    minLevel != null && hero.level >= minLevel
            },
            MakeGoldSort.READINESS
        ).asSequence().mapNotNull { farmCandidate(it, input, hero) }.firstBest()

    private fun farmCandidate(farm: FarmGoldOpportunity, input: LivingCompanionInput, hero: ForeverCharacter): Candidate? {
        val quoted = farm.verifiedUnitBuyoutCopper ?: farm.staleUnitBuyoutCopper
        val age = quoted?.let { priceAge(farm.observedAtEpochMs, farm.verifiedUnitBuyoutCopper == null, input.nowMs) }
            ?.takeIf { it != PriceAge.EXPIRED }
        val price = quoted?.takeIf { age != null }
        // With no price and no craft waiting for it, there is nothing personal to say about a farm.
        if (price == null && farm.crossProfessionNote == null) return null
        val drop = farm.dropObservation
        val place = drop.zone.ifBlank { farm.spec.location }
        val source = drop.sourceName.ifBlank { farm.spec.sourceName }
        val why = buildString {
            append("A level ${farm.spec.minLevel}+ route within ${firstWord(hero.name)}'s reach: ")
            append("${listOf(source, place).filter { it.isNotBlank() }.joinToString(", ")}.")
            if (farm.isForeverVerified) append(" Recorded in Forever: ${MakeGoldEngine.formatDropChanceSummary(drop)}.")
            farm.crossProfessionNote?.let { append(" $it.") }
            append(if (price != null) " Last seen at ${formatGoldCompact(price)} each." else " I have no current price for it.")
        }
        return Candidate(
            category = Category.FARM,
            itemId = farm.spec.primaryItemId,
            suggestion = CompanionTodaySuggestion(
                id = "today_farm_${farm.spec.primaryItemId}",
                title = "Farm ${farm.spec.primaryItemName}",
                whyRelevant = why,
                actionLabel = "Inspect item",
                action = CompanionSuggestionAction.OpenItemSheet(farm.spec.primaryItemId, farm.spec.primaryItemName),
                caveat = listOfNotNull(
                    age?.let { priceCaveat(it, input) },
                    "The drop rate here is unconfirmed for Forever.".takeIf { !farm.isForeverVerified && !farm.spec.isGathering }
                ).joinToString(" ").ifBlank { null }
            ),
            significance = (price?.let { significance(it.toDouble(), goldReference(hero) / 2.0) } ?: 6.0) +
                (if (farm.crossProfessionNote != null) 6.0 else 0.0),
            accessibility = 20.0,
            confidence = when {
                farm.isForeverVerified -> 15.0
                farm.spec.isGathering -> 10.0
                drop.basis == DropRateBasis.CLASSIC_ERA_FALLBACK -> 8.0
                else -> 3.0
            },
            freshness = age?.points ?: 0.0
        )
    }

    // --- Watch list, attunement, professions, guild -------------------------------------------------

    private fun bestWatch(input: LivingCompanionInput): Candidate? =
        input.marketRadarSummary.alerts.asSequence().mapNotNull { alert ->
            val age = priceAge(alert.observedAtEpochMs, isMarkedStale = false, nowMs = input.nowMs)
            if (age == PriceAge.EXPIRED) return@mapNotNull null
            val change = "${"%.0f".format(Locale.US, abs(alert.pctVsBaseline))}%"
            val price = formatGoldCompact(alert.currentBuyoutCopper)
            Candidate(
                category = Category.WATCH,
                itemId = alert.itemId,
                suggestion = CompanionTodaySuggestion(
                    id = "today_watch_${alert.itemId}",
                    title = "Check watched ${alert.itemName}",
                    whyRelevant = when (alert.kind) {
                        MarketAlertKind.SNIPE -> "You're watching this one: $change lower at $price (${alert.baselineSource.shortLabel})."
                        MarketAlertKind.SPIKE -> "You're watching this one: $change higher at $price (${alert.baselineSource.shortLabel})."
                    },
                    actionLabel = "View watch",
                    action = CompanionSuggestionAction.OpenWatchItem(alert.itemId),
                    caveat = priceCaveat(age, input)
                ),
                significance = 10.0 + significance(abs(alert.pctVsBaseline), reference = 30.0) / 2.0,
                accessibility = 15.0,
                confidence = 15.0,
                freshness = age.points
            )
        }.firstBest()

    private fun attunement(input: LivingCompanionInput, hero: ForeverCharacter): Candidate? {
        val attune = input.attuneEvaluation as? AttuneCampfireEvaluation.VerifiedStepAvailable ?: return null
        if (attune.nextStep.minLevel > hero.level) return null
        val progress = if (attune.totalCount > 0) attune.completedCount.toDouble() / attune.totalCount else 0.0
        return Candidate(
            category = Category.ATTUNEMENT,
            suggestion = CompanionTodaySuggestion(
                id = "today_attune_${attune.chain.chainId}",
                title = "Continue ${attune.chain.chainName}",
                whyRelevant = "Next up: ${attune.nextStep.questTitle}. ${attune.completedCount} of ${attune.totalCount} steps were done at your last survey.",
                actionLabel = "Open steps",
                action = CompanionSuggestionAction.OpenAttuneBreakdown,
                caveat = if (attune.isStale) {
                    "Survey is stale (${attune.surveyAgeLabel}); re-sync Attune.lua if you've progressed."
                } else {
                    null
                }
            ),
            significance = 20.0 + 20.0 * progress.coerceIn(0.0, 1.0),
            accessibility = 20.0,
            confidence = if (attune.isStale) 8.0 else 15.0,
            freshness = if (attune.isStale) 2.0 else 10.0
        )
    }

    private fun bestProfession(input: LivingCompanionInput): Candidate? {
        val (profession, step) = input.activeProfessions
            .mapNotNull { prof -> PROFESSION_STEPS.firstOrNull { it > prof.skillLevel }?.takeIf { prof.skillLevel > 0 }?.let { prof to it } }
            .minWithOrNull(compareBy({ (prof, step) -> step - prof.skillLevel }, { (prof, _) -> prof.name }))
            ?: return null
        val pointsLeft = step - profession.skillLevel
        return Candidate(
            category = Category.PROFESSION,
            suggestion = CompanionTodaySuggestion(
                id = "today_prof_${profession.name.lowercase(Locale.ROOT)}",
                title = "Work on ${profession.name}",
                whyRelevant = "It was at ${profession.skillLevel} when I last looked, $pointsLeft ${if (pointsLeft == 1) "point" else "points"} short of $step.",
                actionLabel = "Open Gold",
                action = CompanionSuggestionAction.OpenGoldSegment(MakeGoldSegment.PROFESSIONS)
            ),
            significance = if (pointsLeft <= NEAR_SKILL_POINTS) 14.0 else 8.0,
            accessibility = 15.0,
            confidence = 15.0,
            freshness = 3.0
        )
    }

    private fun nearbyGuildmate(input: LivingCompanionInput, hero: ForeverCharacter): Candidate? {
        val guild = input.guildSelection?.resolvedGuild ?: return null
        val roster = guild.latest ?: return null
        val ageMs = input.nowMs - roster.observedAtEpochMs
        if (input.nowMs > 0L && ageMs > GUILD_ROSTER_MAX_AGE_MS) return null
        val peer = roster.members
            .filter { !it.name.equals(hero.name, ignoreCase = true) && it.hasVerifiedLevel && abs(it.level - hero.level) <= NEAR_LEVEL_RANGE }
            .minWithOrNull(compareBy({ abs(it.level - hero.level) }, { it.name }))
            ?: return null
        val seen = DataFreshnessPolicy.formatFreshnessAge(roster.observedAtEpochMs, input.nowMs)?.let { ", read $it" }.orEmpty()
        return Candidate(
            category = Category.GUILD,
            suggestion = CompanionTodaySuggestion(
                id = "today_guild_${guild.guildKey}",
                title = "Check in on ${guild.name}",
                whyRelevant = "${peer.name} was level ${peer.level} on the last roster$seen. That's close to your ${hero.level}.",
                actionLabel = "Open Guild",
                action = CompanionSuggestionAction.OpenGuildTab
            ),
            significance = 12.0,
            accessibility = 15.0,
            confidence = 10.0,
            freshness = if (ageMs <= FreshnessSource.GUILD_ROSTER.staleThresholdMs) 8.0 else 3.0
        )
    }

    // --- Shared scales ------------------------------------------------------------------------------

    /** How far a quote can be trusted by age alone. Being online says nothing about when it was seen. */
    private enum class PriceAge(val points: Double) { CURRENT(10.0), RECENT(8.0), UNKNOWN(4.0), OLD(2.0), EXPIRED(0.0) }

    private fun priceAge(observedAtMs: Long?, isMarkedStale: Boolean, nowMs: Long): PriceAge {
        val ageMs = observedAtMs?.takeIf { it > 0L && nowMs > 0L }?.let { (nowMs - it).coerceAtLeast(0L) }
        return when {
            ageMs == null -> if (isMarkedStale) PriceAge.OLD else PriceAge.UNKNOWN
            ageMs > MakeGoldEngine.CACHED_FALLBACK_MAX_AGE_MS -> PriceAge.EXPIRED
            isMarkedStale || ageMs > FreshnessSource.AH_MARKET.staleThresholdMs -> PriceAge.OLD
            ageMs > FreshnessSource.AH_MARKET.freshThresholdMs -> PriceAge.RECENT
            else -> PriceAge.CURRENT
        }
    }

    private fun priceCaveat(age: PriceAge, input: LivingCompanionInput): String? {
        val note = when (age) {
            PriceAge.OLD -> "These prices are old. Re-sync the AH before you spend."
            PriceAge.UNKNOWN -> "I can't tell how old that price is."
            else -> null
        }
        return listOfNotNull("Offline — using your last saved scan.".takeIf { input.isOffline }, note).joinToString(" ").ifBlank { null }
    }

    /** Grows with [value] but never past 50, so one huge number can't drown out everything else. */
    private fun significance(value: Double, reference: Double): Double =
        if (value <= 0.0) 0.0 else 50.0 * value / (value + reference)

    /** Twenty silver per level: a rough sense of what counts as real money at this point in the journey. */
    private fun goldReference(hero: ForeverCharacter): Double = 2_000.0 * hero.level.coerceAtLeast(1)

    /** Highest score, keeping the app's own order between equals. */
    private fun Sequence<Candidate>.firstBest(): Candidate? = maxByOrNull { it.score }

    private fun firstWord(name: String): String = name.trim().substringBefore(' ').ifBlank { "your hero" }
}
