package com.example.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.example.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

data class UpgradeScanResult(
    val observed: Long,
    val scored: Int,
    val positive: Int,
    val skipReasons: Map<String, Int>,
    val offers: List<UpgradeCandidateResult>,
    val refreshFailed: Boolean,
    val totalListedEligible: Int = scored + skipReasons.values.sum(),
    val profileLabel: String = "",
    val ambiguousRole: Boolean = false,
    val allRankedOffers: List<UpgradeCandidateResult> = offers,
    val unverifiedOffers: List<UpgradeCandidateResult> = emptyList(),
    /** True when a requested refresh made no request, so these are the listings already saved. */
    val refreshSkipped: Boolean = false
)

internal fun comparableSlot(equipped: EquippedSlotItem?, scorer: GearScore? = null) =
    GearUpgradeBrowser.isComparableEquippedSlot(equipped, scorer = scorer)

private val ENCHANT_WORD_REGEX = Regex("""\benchant\b""", RegexOption.IGNORE_CASE)
private val PLACEHOLDER_ITEM_NAME_REGEX = Regex("""^Item\s*#?\d+$""", RegexOption.IGNORE_CASE)

/**
 * Returns true when an item name represents a real verified item rather than a blank field,
 * numeric fallback placeholder (`Item #12345`), or explicitly unverified entry.
 */
fun isVerifiedItemName(name: String?): Boolean {
    val clean = name?.trim().orEmpty()
    if (clean.isBlank()) return false
    if (PLACEHOLDER_ITEM_NAME_REGEX.matches(clean)) return false
    if (clean.equals("Unknown item", ignoreCase = true)) return false
    if (clean.contains("unverified", ignoreCase = true)) return false
    if (clean.contains("placeholder", ignoreCase = true)) return false
    return true
}

/**
 * Shared eligibility guard used by both Gear and Campfire "Find me something".
 * Guarantees positive AH BoE gear upgrades only and strictly excludes enchants and consumables.
 */
fun isEligibleAhGearOffer(
    offer: UpgradeCandidateResult,
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
): Boolean {
    if (offer.item.acquireType != ItemAcquireType.AH_BOE) return false
    if (offer.metricDelta <= 0.0) return false
    val price = offer.ahPriceCopper ?: return false
    if (price <= 0L) return false
    val name = offer.item.name
    val source = offer.item.sourceLocation
    val detail = offer.item.bossOrQuestName
    if (name.startsWith("Formula:", ignoreCase = true) ||
        name.startsWith("Recipe:", ignoreCase = true) ||
        name.startsWith("Scroll of ", ignoreCase = true) ||
        ENCHANT_WORD_REGEX.containsMatchIn(name) ||
        name.contains("Elixir", ignoreCase = true) ||
        name.contains("Flask", ignoreCase = true) ||
        name.contains("Potion", ignoreCase = true) ||
        source.contains("Enchant", ignoreCase = true) ||
        source.contains("Consumable", ignoreCase = true) ||
        detail.contains("Enchant", ignoreCase = true) ||
        detail.contains("Consumable", ignoreCase = true)
    ) {
        return false
    }
    val snap = marketItems[offer.item.itemId]
    if (snap != null && (
            snap.category.contains("Consumable", ignoreCase = true) ||
                snap.category.contains("Enchant", ignoreCase = true)
            )
    ) {
        return false
    }
    return true
}

/**
 * Strict verification guard for primary AH upgrade lists and Campfire "Find me something".
 * Excludes items with placeholder/blank names, missing stats, unverified labels, or
 * non-verified market quote provenance ([QuoteProvenance.PROVIDER_UNVERIFIED] / [QuoteProvenance.UNOBSERVED]).
 * [allowSaved] accepts quotes that are only old, for lists that show each offer's age.
 */
fun isVerifiedAhGearOffer(
    offer: UpgradeCandidateResult,
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    allowSaved: Boolean = false
): Boolean {
    if (!isEligibleAhGearOffer(offer, marketItems)) return false
    if (!isVerifiedItemName(offer.item.name)) return false
    if (offer.isStaleListing && !allowSaved) return false
    if (offer.item.stats == CharacterStats()) return false
    if (offer.item.sourceLocation.contains("unverified", ignoreCase = true) ||
        offer.item.bossOrQuestName.contains("unverified", ignoreCase = true) ||
        offer.longevityLabel.contains("unverified", ignoreCase = true)
    ) {
        return false
    }
    if (!offer.isLiveListedSuffixVariant) {
        val snap = marketItems[offer.item.itemId]
        if (snap != null && (
                snap.provenance != QuoteProvenance.VERIFIED_UNIT_BUYOUT ||
                    (!allowSaved && (snap.isStale || snap.isCarriedForward)) ||
                    snap.isBidOnlyListing ||
                    snap.sourceLabel.startsWith(AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX, ignoreCase = true)
                )
        ) {
            return false
        }
    }
    return true
}

private val auctionOfferComparator: Comparator<UpgradeCandidateResult> =
    compareByDescending<UpgradeCandidateResult> { it.gainPerGold }
        .thenByDescending { it.metricDelta }
        .thenByDescending { !it.isUnverifiedRandomSuffixGuess }
        .thenBy { it.item.itemId }
        .thenBy { it.bonusKey.orEmpty() }

/**
 * Canonical AH gear ranking shared by Gear ("AH upgrades") and Campfire ("Find me something"):
 * filters to verified, eligible AH BoE gear (excluding enchants, consumables, and unverified
 * items/quotes by default), then ranks by highest Maru points per gold, then highest points
 * gained, then stable item ID tie-break.
 */
fun rankAllAuctionOffers(
    offers: List<UpgradeCandidateResult>,
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    includeUnverified: Boolean = false
): List<UpgradeCandidateResult> = offers
    .filter {
        if (includeUnverified) isEligibleAhGearOffer(it, marketItems)
        else isVerifiedAhGearOffer(it, marketItems)
    }
    .sortedWith(auctionOfferComparator)

internal fun rankAuctionOffers(offers: List<UpgradeCandidateResult>) = offers
    .filter { it.metricDelta > 0.0 && (it.ahPriceCopper ?: 0L) > 0L }
    .sortedWith(auctionOfferComparator)
    .take(SimEngine.AH_SHORTLIST_SIZE)

/**
 * Resolves verified, eligible AH gear opportunities for Campfire "Find me something" using the
 * exact same ranking order as Gear, filtered by this character's ignored item IDs.
 * Gear also lists items for the next few levels; with [characterLevel] only wearable ones remain here.
 */
fun filterCampfireGearFinds(
    scan: UpgradeScanResult?,
    ignoredItemIds: Set<Int>,
    marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    characterLevel: Int? = null
): List<UpgradeCandidateResult> {
    if (scan == null) return emptyList()
    val source = if (scan.allRankedOffers.isNotEmpty()) scan.allRankedOffers else scan.offers
    return rankAllAuctionOffers(source, marketItems, includeUnverified = false)
        .filter { it.item.itemId !in ignoredItemIds }
        .filter { characterLevel == null || it.item.requiredLevel <= characterLevel }
}

/** Shortlist for everything that recommends a purchase: only items wearable at [characterLevel]. */
private fun wearableShortlist(ranked: List<UpgradeCandidateResult>, characterLevel: Int) = ranked
    .filter { it.item.requiredLevel <= characterLevel }
    .take(SimEngine.AH_SHORTLIST_SIZE)

/**
 * Evaluates eligible AH BoE gear items from the offline Forever catalog against observed quotes
 * using the exact same [GearScore] and [rankAllAuctionOffers] ranking as [AuctionUpgradeScan].
 * Used as a transparent offline/pre-download fallback when the full KB SQLite scan has not run yet.
 */
fun scoreCatalogAhGearOffers(
    character: ForeverCharacter,
    config: SimConfig,
    saved: SavedArmoryProfileRecord?,
    intent: CharacterPlayIntent,
    marketItems: Map<Int, MarketItemSnapshot>,
    observedFallbackMs: Long = 0L,
    poisePackage: PoiseWeightPackage? = null,
    poiseSelection: CharacterPoiseSelection? = null
): UpgradeScanResult? {
    val matchingSaved = matchingScoreProfile(character, saved)
    val scorer = gearScoreFor(character, config, matchingSaved, intent, poisePackage, poiseSelection)
    val equipment = character.equippedItems.associateBy { it.slot }
    val verifiedOffers = mutableListOf<UpgradeCandidateResult>()
    val unverifiedOffers = mutableListOf<UpgradeCandidateResult>()
    val skipReasons = linkedMapOf<String, Int>()
    fun skip(reason: String) { skipReasons[reason] = (skipReasons[reason] ?: 0) + 1 }
    var scored = 0
    var latestObserved = observedFallbackMs

    ForeverCatalog.gearCatalog
        .asSequence()
        .filter { item ->
            item.acquireType == ItemAcquireType.AH_BOE &&
                item.requiredLevel <= GearUpgradeBrowser.maxListedRequiredLevel(character.level) &&
                character.wowClass in item.suitableClasses &&
                (item.factionOnly == null || item.factionOnly == character.faction) &&
                (item.armorType == null || ClassEquipmentRules.canEquipArmor(
                    character.wowClass,
                    maxOf(character.level, item.requiredLevel),
                    item.armorType
                ))
        }
        .map { GearUpgradeBrowser.withSuitedHitAndCrit(it, scorer) }
        .forEach { rawItem ->
            val snap = marketItems[rawItem.itemId] ?: return@forEach
            val snapName = snap.name.trim()
            val rawName = rawItem.name.trim()
            val snapSplit = RandomSuffixResolver.splitBaseNameAndSuffix(snapName)
            val effectiveName = when {
                rawName.isBlank() -> snapName
                snapSplit != null &&
                    RandomSuffixResolver.splitBaseNameAndSuffix(rawName) == null &&
                    snapSplit.first.equals(rawName, ignoreCase = true) -> snapName
                else -> rawName
            }
            val resolvedSuffix = if (rawItem.stats.copy(armor = 0.0, weaponDps = 0.0) == CharacterStats()) {
                RandomSuffixResolver.resolveExplicitSuffixStats(
                    name = effectiveName,
                    itemLevel = rawItem.itemLevel,
                    slot = rawItem.slot,
                    rarity = rawItem.rarity,
                    allowDefensiveStats = scorer.role == GearScoreRole.TANK
                )
            } else {
                null
            }
            val item = when {
                resolvedSuffix != null -> rawItem.copy(name = effectiveName, stats = rawItem.stats + resolvedSuffix.stats)
                effectiveName.isNotBlank() && effectiveName != rawItem.name -> rawItem.copy(name = effectiveName)
                else -> rawItem
            }
            if (snap.isBidOnlyListing ||
                snap.isStale ||
                snap.isCarriedForward ||
                snap.sourceLabel.startsWith(AhLedgerMarket.AHLEDGER_AVG_SOURCE_PREFIX, ignoreCase = true)
            ) {
                return@forEach
            }
            val price = snap.takeIf { it.hasObservedQuote }?.minBuyoutCopper ?: return@forEach
            if (price <= 0L) return@forEach
            if (snap.observedRegion != null && snap.observedRegion != character.region) return@forEach
            if (snap.observedRuleset != null && snap.observedRuleset != character.ruleset) return@forEach
            if (snap.category.contains("Consumable", ignoreCase = true) ||
                snap.category.contains("Enchant", ignoreCase = true)
            ) return@forEach

            snap.observedAtEpochMs?.let { if (it > latestObserved) latestObserved = it }
            val slots = when (item.slot) {
                GearSlot.FINGER1, GearSlot.FINGER2 -> listOf(GearSlot.FINGER1, GearSlot.FINGER2)
                GearSlot.TRINKET1, GearSlot.TRINKET2 -> listOf(GearSlot.TRINKET1, GearSlot.TRINKET2)
                else -> listOf(item.slot)
            }
            val mainHandTwoHanded = GearUpgradeBrowser.isMainHandTwoHanded(equipment)
            val resolvedOffHand = equipment[GearSlot.OFF_HAND]?.let { GearUpgradeBrowser.resolveEquippedSlot(it, scorer = scorer) }
            val isTwoHand = GearUpgradeBrowser.isTwoHandedWeapon(item)
            val swaps = slots.mapNotNull { slot ->
                if (slot == GearSlot.OFF_HAND && mainHandTwoHanded) return@mapNotNull null
                val worn = equipment[slot]
                if (worn?.itemId == item.itemId) return@mapNotNull null
                if (!comparableSlot(worn, scorer)) return@mapNotNull null
                if (slot == GearSlot.MAIN_HAND && isTwoHand && resolvedOffHand?.isEffectOnlyOrUnknown == true) {
                    return@mapNotNull null
                }
                val resolvedWorn = worn?.let { GearUpgradeBrowser.resolveEquippedSlot(it, scorer = scorer) }
                val before = resolvedWorn?.stats ?: CharacterStats()
                val oldSpeed = resolvedWorn?.weaponSpeedSec ?: 0.0
                val newSpeed = item.weaponSpeedSec ?: 0.0
                val displacedOffHand = if (slot == GearSlot.MAIN_HAND && isTwoHand) resolvedOffHand?.stats else null
                val swap = scorer.explainSwap(
                    old = before,
                    new = item.stats,
                    currentHit = matchingSaved?.reportedStats?.hitPct,
                    slot = slot,
                    oldSpeed = oldSpeed,
                    newSpeed = newSpeed,
                    displacedOffHand = displacedOffHand
                ) ?: return@mapNotNull null
                Triple(slot, Triple(before, oldSpeed, displacedOffHand), swap)
            }
            val best = swaps.maxByOrNull { it.third.totalDeltaPoints } ?: return@forEach
            val swap = best.third
            val gain = swap.totalDeltaPoints
            if (gain <= 0.0) {
                if (snap.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT) scored++
                return@forEach
            }
            val removedOffhandName = if (best.first == GearSlot.MAIN_HAND && isTwoHand) {
                equipment[GearSlot.OFF_HAND]?.let { ItemDisplayResolver.displayName(it, marketItems) }
            } else null
            val notes = buildUpgradeScoreNotes(
                character = character,
                config = config,
                saved = matchingSaved,
                intent = intent,
                scorer = scorer,
                beforeStats = best.second.first,
                afterStats = item.stats,
                breakdown = swap.statBreakdown,
                removedOffhandName = removedOffhandName,
                slot = best.first,
                oldSpeed = best.second.second,
                newSpeed = item.weaponSpeedSec ?: 0.0,
                displacedOffHand = best.second.third
            )
            val worn = equipment[best.first]
            val candidateOffer = UpgradeCandidateResult(
                item = item.copy(slot = best.first),
                currentItemName = worn?.let { ItemDisplayResolver.displayName(it, marketItems) } ?: "Empty slot",
                metricDelta = gain,
                pctGain = swap.gainPercent,
                metricUnit = "pts",
                longevityLabel = notes.joinToString("\n"),
                ahPriceCopper = price,
                copperPerDps = null,
                equippedScore = swap.equippedScore,
                candidateScore = swap.candidateScore
            )
            val isVerifiedQuote = snap.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT
            val isVerifiedItem = isVerifiedItemName(item.name) && item.stats != CharacterStats()
            if (isVerifiedQuote && isVerifiedItem) {
                scored++
                verifiedOffers += candidateOffer
            } else {
                skip(if (!isVerifiedQuote) "Unverified auction quote" else "Unverified item data")
                unverifiedOffers += candidateOffer
            }
        }

    val rankedAll = rankAllAuctionOffers(verifiedOffers, marketItems, includeUnverified = false)
    val rankedUnverified = rankAllAuctionOffers(unverifiedOffers, marketItems, includeUnverified = true)
    if (rankedAll.isEmpty() && rankedUnverified.isEmpty() && scored == 0) return null
    return UpgradeScanResult(
        observed = latestObserved,
        scored = scored,
        positive = rankedAll.size,
        skipReasons = skipReasons,
        offers = wearableShortlist(rankedAll, character.level),
        refreshFailed = false,
        totalListedEligible = scored + skipReasons.values.sum(),
        profileLabel = scorer.profile.displayName,
        ambiguousRole = GearScore.isAmbiguousHybridRole(character, intent),
        allRankedOffers = rankedAll,
        unverifiedOffers = rankedUnverified
    )
}

internal fun matchingScoreProfile(character: ForeverCharacter, profile: SavedArmoryProfileRecord?) =
    profile?.takeIf { saved ->
        saved.characterId == character.id && saved.cachedCharacter?.let { cached ->
            CampfireMemory.key(cached) == CampfireMemory.key(character) && cached.level == character.level &&
                cached.spec == character.spec && cached.equippedItems == character.equippedItems
        } == true
    }

internal fun talentFingerprintOf(saved: SavedArmoryProfileRecord?): String {
    val trees = saved?.talentTrees.orEmpty()
    if (trees.isEmpty()) return ""
    val active = trees.flatMap { it.talents }
        .filter { it.rank > 0 }
        .sortedWith(compareBy<ArmoryTalent>({ it.id }, { it.name.lowercase() }))
        .joinToString(",") { talent ->
            if (talent.id > 0) "${talent.id}:${talent.rank}"
            else "${talent.name.trim().lowercase()}:${talent.rank}"
        }
    return if (active.isEmpty()) "zero" else active
}

internal fun talentNamesOf(saved: SavedArmoryProfileRecord?): Map<String, Int> {
    val trees = saved?.talentTrees.orEmpty()
    if (trees.isEmpty()) return emptyMap()
    return buildMap {
        trees.flatMap { it.talents }.forEach { talent ->
            val key = talent.name.trim()
            if (key.isNotEmpty() && talent.rank > 0) {
                val existing = this[key] ?: 0
                if (talent.rank > existing) put(key, talent.rank)
            }
        }
    }
}

internal fun characterHasWandEquipped(character: ForeverCharacter): Boolean {
    if (character.wowClass !in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)) return false
    val ranged = character.equippedItems.firstOrNull { it.slot == GearSlot.RANGED } ?: return false
    return ranged.itemId > 0 || ranged.stats.weaponDps > 0.0 || ranged.name.contains("wand", ignoreCase = true)
}

internal fun characterIsDualWielding(character: ForeverCharacter): Boolean {
    val offHand = character.equippedItems.firstOrNull { it.slot == GearSlot.OFF_HAND } ?: return false
    return offHand.stats.weaponDps > 0.0 || (offHand.weaponSpeedSec ?: 0.0) > 0.0
}

internal fun gearScoreFor(
    character: ForeverCharacter,
    config: SimConfig,
    saved: SavedArmoryProfileRecord?,
    intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
    poisePackage: PoiseWeightPackage? = null,
    poiseSelection: CharacterPoiseSelection? = null
): GearScore {
    val talentsAvailable = !saved?.talentTrees.isNullOrEmpty()
    val ranks = saved?.talentTrees.orEmpty().flatMap { it.talents }.associate { it.id to it.rank }
    val names = talentNamesOf(saved)
    return GearScore.forCharacter(
        hero = character,
        config = config,
        ranks = ranks,
        intent = intent,
        talentsAvailable = talentsAvailable,
        talentNames = names,
        poisePackage = poisePackage,
        poiseSelection = poiseSelection,
        hasWandEquipped = characterHasWandEquipped(character),
        dualWielding = characterIsDualWielding(character),
        reportedArmor = saved?.reportedStats?.armor?.takeIf { it > 0 }?.toDouble()
    )
}

/**
 * Builds transparent per-item scoring notes, including talent availability vs confirmed-zero
 * disclosure and dual-role notes when hybrid roles diverge.
 */
internal fun buildUpgradeScoreNotes(
    character: ForeverCharacter,
    config: SimConfig,
    saved: SavedArmoryProfileRecord?,
    intent: CharacterPlayIntent,
    scorer: GearScore,
    beforeStats: CharacterStats,
    afterStats: CharacterStats,
    breakdown: List<Pair<String, Double>>,
    removedOffhandName: String? = null,
    slot: GearSlot? = null,
    oldSpeed: Double = 0.0,
    newSpeed: Double = 0.0,
    displacedOffHand: CharacterStats? = null
): List<String> = buildList {
    breakdown.sortedByDescending { kotlin.math.abs(it.second) }.forEach { (name, points) ->
        add("%s %+.2f pts".format(name, points))
    }
    scorer.talentDisclosure(character)?.let { add(it) }
    val altRole = if (scorer.isUsingPoiseWeights) {
        null
    } else {
        GearScore.alternateHybridRole(character, scorer.role, intent)
    }
    if (altRole != null) {
        val talentsAvailable = !saved?.talentTrees.isNullOrEmpty()
        val ranks = saved?.talentTrees.orEmpty().flatMap { it.talents }.associate { it.id to it.rank }
        val names = talentNamesOf(saved)
        val altScorer = GearScore.forRole(character, config, altRole, ranks, talentsAvailable, names)
        val primaryGain = breakdown.sumOf { it.second }
        val altBreakdown = altScorer.compare(beforeStats, afterStats, saved?.reportedStats?.hitPct, slot, oldSpeed, newSpeed, displacedOffHand)
        val altGain = altBreakdown?.sumOf { it.second }
        val primaryLabel = scorer.role.displayLabel(character.wowClass)
        val altLabel = altRole.displayLabel(character.wowClass)
        val unknownRole = GearScore.isAmbiguousHybridRole(character, intent)
        val disagrees = altGain != null &&
            ((primaryGain > 0.05 && altGain < -0.05) || (primaryGain < -0.05 && altGain > 0.05))
        when {
            unknownRole && altGain != null ->
                add("Role ambiguous · %s %+.2f pts · %s %+.2f pts".format(primaryLabel, primaryGain, altLabel, altGain))
            unknownRole ->
                add("Role ambiguous · %s %+.2f pts · %s needs current hit %%".format(primaryLabel, primaryGain, altLabel))
            disagrees ->
                add("Role note · %s scores this %+.2f pts".format(altLabel, altGain))
        }
    }
    if (!removedOffhandName.isNullOrBlank()) {
        add("Also removes $removedOffhandName")
    }
}

private data class FixedGear(
    val stats: CharacterStats,
    val inventory: Int,
    val speed: Double,
    val excluded: String?,
    val explicitSuffixLabel: String? = null,
    val isEstimatedUncommonBakedCandidate: Boolean = false,
    val isBoeWorldDropRandomEnchant: Boolean = false
)

private fun defaultInventoryTypeForSlot(slot: GearSlot): Int = when (slot) {
    GearSlot.HEAD -> 1
    GearSlot.NECK -> 2
    GearSlot.SHOULDERS -> 3
    GearSlot.CHEST -> 5
    GearSlot.WAIST -> 6
    GearSlot.LEGS -> 7
    GearSlot.FEET -> 8
    GearSlot.WRIST -> 9
    GearSlot.HANDS -> 10
    GearSlot.FINGER1, GearSlot.FINGER2 -> 11
    GearSlot.TRINKET1, GearSlot.TRINKET2 -> 12
    GearSlot.BACK -> 16
    GearSlot.MAIN_HAND -> 21
    GearSlot.OFF_HAND -> 14
    GearSlot.RANGED -> 15
}

/** Reads a row's gear facts. Plain stats stored as text only count when [textStatStyle] is given. */
private fun Cursor.fixedGear(
    characterClass: WowClass,
    allowDefensiveStats: Boolean = false,
    textStatStyle: ScoringAttackStyle? = null
): FixedGear {
    fun n(key: String) = getDouble(getColumnIndexOrThrow(key))
    fun optN(key: String): Double? {
        val idx = getColumnIndex(key)
        return if (idx >= 0 && !isNull(idx)) getDouble(idx) else null
    }
    fun optText(key: String): String {
        val idx = getColumnIndex(key)
        return if (idx >= 0 && !isNull(idx)) getString(idx).orEmpty() else ""
    }
    fun text(key: String) = getString(getColumnIndexOrThrow(key)).orEmpty()
    val inventory = n("inventory_type").toInt()
    val subclass = text("subclass")
    val hunter = characterClass == WowClass.HUNTER
    val wandUser = characterClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)
    val ranged = inventory in listOf(15, 25, 26)
    val isWand = subclass.equals("Wand", ignoreCase = true) || (wandUser && inventory == 26)
    val meleeWeapon = inventory in listOf(13, 17, 21, 22)
    val dpsVal = n("dps")
    val extractedWeaponDps = when {
        hunter -> if (ranged) dpsVal else 0.0
        wandUser -> if (isWand) dpsVal else 0.0
        else -> if (meleeWeapon) dpsVal else 0.0
    }
    val feralAp = if (characterClass == WowClass.DRUID) (optN("feral_attack_power") ?: 0.0) else 0.0
    val damage = maxOf(n("spell_damage"), n("spell_power"))
    val baseStats = CharacterStats(
        strength = n("strength"), agility = n("agility"), stamina = n("stamina"),
        intellect = n("intellect"), spirit = n("spirit"),
        attackPower = n("attack_power") + (if (hunter) n("ranged_attack_power") else 0.0) + feralAp,
        spellPower = damage,
        healingPower = maxOf(n("healing"), n("spell_power")), mp5 = n("mp5"),
        armor = n("armor") + n("bonus_armor"),
        hitPct = n("hit") / 10.0, critPct = n("crit") / 14.0, hastePct = n("haste") / 10.0,
        weaponDps = extractedWeaponDps,
        defense = if (allowDefensiveStats) n("defense") else 0.0,
        dodgePct = if (allowDefensiveStats) n("dodge") else 0.0,
        parryPct = if (allowDefensiveStats) n("parry") else 0.0,
        blockPct = if (allowDefensiveStats) n("block") else 0.0,
        blockValue = if (allowDefensiveStats) n("block_value") else 0.0
    )
    val qualityInt = n("quality").toInt()
    val estimatedInt = optN("estimated")?.toInt() ?: 0
    val itemRarity = when (qualityInt) {
        3 -> ItemRarity.RARE
        4 -> ItemRarity.EPIC
        else -> ItemRarity.UNCOMMON
    }
    val rawName = optText("name")
    val rawSuffixCol = optText("suffix").ifBlank { optText("random_suffix") }.trim()
    val hasExplicitNameSuffix = RandomSuffixResolver.splitBaseNameAndSuffix(rawName) != null
    val baseNoSecondaryStats = baseStats.copy(armor = 0.0, weaponDps = 0.0) == CharacterStats()
    val explicitSuffix = if (baseNoSecondaryStats && qualityInt >= 2) {
        RandomSuffixResolver.resolveExplicitSuffixStats(
            name = rawName,
            explicitSuffix = rawSuffixCol,
            itemLevel = optN("item_level")?.toInt() ?: 0,
            inventoryType = inventory,
            rarity = itemRarity,
            allowDefensiveStats = allowDefensiveStats
        )
    } else {
        null
    }
    val explicitSuffixLabel = explicitSuffix?.canonicalLabel
        ?: rawSuffixCol.takeIf { it.isNotEmpty() }?.let {
            RandomSuffixResolver.matchSuffixLabel(it) ?: it
        }
    val numericStats = if (explicitSuffix != null) baseStats + explicitSuffix.stats else baseStats
    val hasFixedStatText = PlainStatLines.areFixed(
        rawName = rawName,
        suffixColumn = rawSuffixCol,
        quality = qualityInt,
        isEstimated = estimatedInt == 1,
        bonding = optText("bonding"),
        sourceSummary = optText("source_summary")
    )
    val stats = if (textStatStyle != null && hasFixedStatText) {
        PlainStatLines.addMissing(
            numeric = numericStats,
            lines = ItemDisplayResolver.parseUpgradeDbEffectLines(
                effects = text("effects"),
                otherStats = text("other_stats"),
                description = optText("description"),
                spellDescription = optText("spell_description"),
                useEffect = optText("use_effect"),
                tooltip = optText("tooltip")
            ),
            style = textStatStyle
        )
    } else {
        numericStats
    }
    val effectText = ItemDisplayResolver.parseUpgradeDbEffectLines(
        effects = text("effects"),
        otherStats = text("other_stats")
    )
    val hasOnlyPlainStatText = textStatStyle != null && hasFixedStatText && effectText.isNotEmpty() &&
        text("item_set").isBlank() && effectText.all { PlainStatLines.parse(it) != null }
    val noSecondaryStats = stats.copy(armor = 0.0, weaponDps = 0.0) == CharacterStats()
    val isScorableFixedWand = isWand && extractedWeaponDps > 0.0 && n("dps_approx") == 0.0
    val explicitUnverified = optN("unverified")?.let { it != 0.0 } == true ||
        optN("verified")?.let { it == 0.0 } == true ||
        optN("is_verified")?.let { it == 0.0 } == true
    val unscoredStatCols = if (allowDefensiveStats) {
        listOf("expertise", "fire_res", "frost_res", "nature_res", "shadow_res", "arcane_res")
    } else {
        listOf(
            "defense", "dodge", "parry", "block", "block_value", "expertise",
            "fire_res", "frost_res", "nature_res", "shadow_res", "arcane_res"
        )
    }
    val unreliableReason = GearDataSafety.unreliableRowReason(
        hasApproximateDps = n("dps_approx") != 0.0,
        weaponDps = stats.weaponDps,
        isHidden = n("hidden") != 0.0,
        isJunk = n("junk") != 0.0,
        isUnverified = explicitUnverified
    )
    val reason = when {
        unreliableReason != null -> unreliableReason
        !hasOnlyPlainStatText &&
            (text("effects").isNotBlank() || text("other_stats").isNotBlank() || text("item_set").isNotBlank()) ->
            "Unscored effect, stat or set bonus"
        unscoredStatCols.any { n(it) != 0.0 } -> "Unscored defensive or specialty stat"
        // Its fixed text is known but worth nothing here, so it isn't a random-suffix item.
        hasOnlyPlainStatText && !isScorableFixedWand && noSecondaryStats -> "No scorable fixed bonus"
        !isScorableFixedWand && GearDataSafety.isMissingRandomSuffix(qualityInt, stats) ->
            GearDataSafety.RANDOM_SUFFIX
        !isScorableFixedWand && noSecondaryStats && n("quality") <= 1.0 && stats.weaponDps == 0.0 ->
            "Unverified / common item without stats"
        !isScorableFixedWand && noSecondaryStats && (n("quality") > 2.0 || stats == CharacterStats()) ->
            "No scorable fixed bonus"
        else -> null
    }
    val hasNonSuffixStats = n("hit") != 0.0 ||
        n("crit") != 0.0 ||
        n("haste") != 0.0 ||
        n("parry") != 0.0 ||
        n("block_value") != 0.0 ||
        n("expertise") != 0.0 ||
        n("bonus_armor") != 0.0 ||
        n("ranged_attack_power") != 0.0 ||
        (optN("feral_attack_power") ?: 0.0) != 0.0 ||
        n("fire_res") != 0.0 ||
        n("frost_res") != 0.0 ||
        n("nature_res") != 0.0 ||
        n("shadow_res") != 0.0 ||
        n("arcane_res") != 0.0
    val hasPureSuffixStats = !noSecondaryStats &&
        !hasNonSuffixStats &&
        text("effects").isBlank() &&
        text("other_stats").isBlank() &&
        text("item_set").isBlank()
    val isEstimatedUncommonBakedCandidate = reason == null &&
        qualityInt == 2 &&
        estimatedInt == 1 &&
        explicitSuffixLabel == null &&
        !hasExplicitNameSuffix &&
        !isScorableFixedWand &&
        hasPureSuffixStats
    val bonding = optText("bonding").trim()
    val sourceSegments = optText("source_summary")
        .split('|')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val isBoeWorldDropSource = bonding.equals("Binds when equipped", ignoreCase = true) &&
        sourceSegments.firstOrNull()?.startsWith("World drop:", ignoreCase = true) == true &&
        sourceSegments.none { segment ->
            segment.startsWith("Drop:", ignoreCase = true) ||
                segment.startsWith("Quest:", ignoreCase = true)
        }
    val isBoeWorldDropRandomEnchant = isEstimatedUncommonBakedCandidate && isBoeWorldDropSource
    return FixedGear(
        stats = stats,
        inventory = inventory,
        speed = n("speed"),
        excluded = reason,
        explicitSuffixLabel = explicitSuffixLabel,
        isEstimatedUncommonBakedCandidate = isEstimatedUncommonBakedCandidate,
        isBoeWorldDropRandomEnchant = isBoeWorldDropRandomEnchant
    )
}

class AuctionUpgradeScan(
    private val context: Context,
    private val priceSource: MarketPriceSource = AhLedgerMarket(context)
) {
    companion object {
        const val CLASSIFICATION_VERSION = 5
        private val downloadLock = Mutex()
        private val http = OkHttpClient.Builder().callTimeout(90, TimeUnit.SECONDS).build()
    }

    internal fun databaseLastModifiedMillis(): Long =
        File(context.filesDir, "forever-upgrade-items.db").takeIf { it.exists() }?.lastModified() ?: 0L

    internal fun hasCachedDatabase(): Boolean =
        File(context.filesDir, "forever-upgrade-items.db").let { it.isFile && it.length() > 0L }

    internal fun poolKey(character: ForeverCharacter): String = listOf(
        "forever",
        character.ruleset.apiName.lowercase().replace("-", ""),
        character.faction.name.lowercase(),
        character.region.code.lowercase()
    ).joinToString(".")

    internal fun hasCachedMarketSnapshot(character: ForeverCharacter): Boolean =
        priceSource.hasSavedScan(character.region, character.ruleset, character.faction)

    internal fun savedListingsModifiedMs(character: ForeverCharacter): Long =
        priceSource.savedScanModifiedMs(character.region, character.ruleset, character.faction)

    internal suspend fun database(refresh: Boolean): File = downloadLock.withLock {
        val file = File(context.filesDir, "forever-upgrade-items.db")
        if (file.exists() && (!refresh || System.currentTimeMillis() - file.lastModified() < FreshnessSource.ITEM_DATABASE.freshThresholdMs)) return@withLock file
        if (!refresh) throw IOException("Tap Scan to download item stats.")
        val temp = File.createTempFile("item-data-", ".db", context.filesDir)
        try {
            val request = Request.Builder().url("https://gblaku.github.io/wow-forever-kb/wow_forever.db").build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("Item database HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty item database")
                temp.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
            }
            SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT items.id FROM items, armor_proficiency, proficiency LIMIT 1", null).use {
                    if (!it.moveToFirst()) throw IOException("Empty item index")
                }
            }
            if (!temp.renameTo(file)) throw IOException("Could not save item database")
        } catch (e: Exception) {
            if (!file.exists()) throw e
        } finally {
            temp.delete()
        }
        file
    }

    suspend fun run(
        character: ForeverCharacter,
        config: SimConfig,
        refresh: Boolean,
        profile: SavedArmoryProfileRecord? = null,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        observedItemNames: Collection<String> = emptyList(),
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): UpgradeScanResult? =
        withContext(Dispatchers.IO) {
            val snapshot = priceSource.loadHouseListings(character.region, character.ruleset, character.faction, refresh)
                ?: if (refresh) throw IOException("No auction snapshot") else return@withContext null
            if (!snapshot.hasListings) {
                if (refresh) throw IOException(snapshot.failureReason ?: "No auction snapshot")
                return@withContext null
            }
            val listingsByItemId = snapshot.listingsByItemId
            val file = database(refresh)
            ItemDisplayResolver.warmFromUpgradeDb(context)
            val sql = """
                SELECT i.* FROM items i WHERE COALESCE(required_level, 0) <= CAST(? AS INTEGER) AND inventory_type IN
                (1,2,3,5,6,7,8,9,10,11,12,13,14,15,16,17,20,21,22,23,25,26,28)
                AND (class_mask IS NULL OR class_mask IN (0,-1) OR (class_mask & ?) != 0)
                AND ((item_class='Weapon' COLLATE NOCASE AND EXISTS (SELECT 1 FROM proficiency p WHERE p.class=? AND p.subclass=i.subclass))
                OR (item_class='Armor' COLLATE NOCASE AND (i.inventory_type = 28 OR EXISTS (SELECT 1 FROM armor_proficiency a WHERE a.class=? AND a.armor=i.subclass AND a.from_level <= MAX(CAST(? AS INTEGER), COALESCE(i.required_level, 0))))))
            """.trimIndent()
            val level = character.level.toString()
            val maxRequiredLevel = GearUpgradeBrowser.maxListedRequiredLevel(character.level).toString()
            val cls = character.wowClass.displayName
            val equipment = character.equippedItems.associateBy { it.slot }
            val saved = matchingScoreProfile(character, profile)
            val scorer = gearScoreFor(character, config, saved, intent, poisePackage, poiseSelection)
            val ambiguousRole = if (scorer.isUsingPoiseWeights) false else GearScore.isAmbiguousHybridRole(character, intent)
            val offers = mutableListOf<UpgradeCandidateResult>()
            val randomSuffixEstimates = mutableListOf<UpgradeCandidateResult>()
            var scored = 0
            var listedEligible = 0
            val skipped = linkedMapOf<String, Int>()
            fun skip(reason: String) { skipped[reason] = (skipped[reason] ?: 0) + 1 }
            val allowDefensiveStats = scorer.role == GearScoreRole.TANK
            val externalObservedByBase = RandomSuffixResolver.collectObservedSuffixesByBaseName(
                buildList {
                    addAll(observedItemNames)
                    character.equippedItems.forEach { if (it.name.isNotBlank()) add(it.name) }
                    ForeverCatalog.gearCatalog.forEach { if (it.name.isNotBlank()) add(it.name) }
                }
            )
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val observedAhSuffixesByBase = linkedMapOf<String, LinkedHashSet<String>>()
                val catalogSuffixesByBase = linkedMapOf<String, LinkedHashSet<String>>()
                val catalogSuffixPoolById = linkedMapOf<Int, LinkedHashSet<String>>()
                runCatching {
                    val itemColumns = linkedSetOf<String>()
                    db.rawQuery("PRAGMA table_info(items)", null).use { pragma ->
                        val colNameIdx = pragma.getColumnIndex("name")
                        while (pragma.moveToNext()) {
                            if (colNameIdx >= 0 && !pragma.isNull(colNameIdx)) {
                                itemColumns += pragma.getString(colNameIdx).lowercase(Locale.ROOT)
                            }
                        }
                    }
                    val suffixCol = listOf("suffix", "random_suffix").firstOrNull { it in itemColumns }
                    val poolCols = listOf(
                        "random_suffixes",
                        "allowed_suffixes",
                        "suffix_pool",
                        "random_enchants",
                        "possible_suffixes"
                    ).filter { it in itemColumns }
                    val selectCols = buildList {
                        add("id")
                        add("name")
                        if (suffixCol != null) add(suffixCol)
                        addAll(poolCols)
                    }
                    db.rawQuery("SELECT ${selectCols.joinToString(", ")} FROM items WHERE quality >= 2", null).use { sc ->
                        val idIdx = sc.getColumnIndex("id")
                        val nameIdx = sc.getColumnIndex("name")
                        val suffixIdx = suffixCol?.let { sc.getColumnIndex(it) } ?: -1
                        val poolIdxs = poolCols.map { sc.getColumnIndex(it) }.filter { it >= 0 }
                        while (sc.moveToNext()) {
                            val rowId = if (idIdx >= 0 && !sc.isNull(idIdx)) sc.getInt(idIdx) else continue
                            val rowName = if (nameIdx >= 0 && !sc.isNull(nameIdx)) sc.getString(nameIdx).orEmpty().trim() else ""
                            val inLiveAh = listingsByItemId.containsKey(rowId)
                            for (pIdx in poolIdxs) {
                                if (!sc.isNull(pIdx)) {
                                    val parsedPool = RandomSuffixResolver.parseExplicitSuffixPool(sc.getString(pIdx))
                                    if (parsedPool.isNotEmpty()) {
                                        catalogSuffixPoolById.getOrPut(rowId) { linkedSetOf() }.addAll(parsedPool)
                                    }
                                }
                            }
                            val explicitRowSuffix = if (suffixIdx >= 0 && !sc.isNull(suffixIdx)) {
                                RandomSuffixResolver.matchSuffixLabel(sc.getString(suffixIdx))
                            } else null
                            val split = RandomSuffixResolver.splitBaseNameAndSuffix(rowName)
                            val baseKey = when {
                                split != null -> split.first.lowercase(Locale.ROOT)
                                explicitRowSuffix != null && rowName.isNotBlank() -> rowName.lowercase(Locale.ROOT)
                                else -> null
                            }
                            val resolvedSuffixLabel = split?.second ?: explicitRowSuffix
                            if (baseKey != null && resolvedSuffixLabel != null) {
                                catalogSuffixesByBase.getOrPut(baseKey) { linkedSetOf() }.add(resolvedSuffixLabel)
                                if (inLiveAh) {
                                    observedAhSuffixesByBase.getOrPut(baseKey) { linkedSetOf() }.add(resolvedSuffixLabel)
                                }
                            }
                        }
                    }
                }
                val worn = equipment.mapValues { (slot, equipped) ->
                    // Read equipped DB row with allowDefensiveStats = true so defensive stats on a non-tank's
                    // worn gear are preserved (weighted 0.0 for non-tanks) instead of marking the slot excluded.
                    // Classic stat text only fills in for worn gear that has no Armory stats at all.
                    val wornTextStatStyle = scorer.attackStyle.takeIf {
                        equipped.stats == CharacterStats() &&
                            RandomSuffixResolver.splitBaseNameAndSuffix(equipped.name) == null
                    }
                    val dbGear = db.rawQuery("SELECT * FROM items WHERE id=?", arrayOf(equipped.itemId.toString())).use {
                        if (it.moveToFirst()) {
                            it.fixedGear(character.wowClass, allowDefensiveStats = true, textStatStyle = wornTextStatStyle)
                        } else {
                            null
                        }
                    }
                    val hasRandomSuffix = RandomSuffixResolver.splitBaseNameAndSuffix(equipped.name) != null ||
                        (dbGear?.let { !it.explicitSuffixLabel.isNullOrBlank() || it.isBoeWorldDropRandomEnchant } == true)
                    val dbHasUnscoredEffect = dbGear?.excluded == "Unscored effect, stat or set bonus"
                    if (equipped.stats != CharacterStats()) {
                        val recoveredStats = if (dbGear != null && !hasRandomSuffix && !dbGear.isEstimatedUncommonBakedCandidate) {
                            GearUpgradeBrowser.mergeMissingFixedStats(equipped.stats, dbGear.stats)
                        } else if (dbGear != null) {
                            equipped.stats.copy(
                                armor = if (equipped.stats.armor != 0.0) equipped.stats.armor else dbGear.stats.armor,
                                weaponDps = if (equipped.stats.weaponDps != 0.0) equipped.stats.weaponDps else dbGear.stats.weaponDps
                            )
                        } else {
                            equipped.stats
                        }
                        val recoveredSpeed = equipped.weaponSpeedSec?.takeIf { it > 0.0 }
                            ?: dbGear?.speed?.takeIf { it > 0.0 }
                            ?: 0.0
                        FixedGear(
                            stats = recoveredStats,
                            inventory = dbGear?.inventory ?: defaultInventoryTypeForSlot(slot),
                            speed = recoveredSpeed,
                            excluded = if (dbHasUnscoredEffect && slot in setOf(GearSlot.TRINKET1, GearSlot.TRINKET2) && equipped.stats == CharacterStats()) {
                                dbGear.excluded
                            } else null
                        )
                    } else {
                        dbGear
                    }
                }
                val classBit = ClassEquipmentRules.classMaskBit(character.wowClass).toString()
                db.rawQuery(sql, arrayOf(maxRequiredLevel, classBit, cls, cls, level)).use { c ->
                    fun number(k: String) = c.getDouble(c.getColumnIndexOrThrow(k))
                    fun str(k: String) = c.getString(c.getColumnIndexOrThrow(k)).orEmpty()
                    while (c.moveToNext()) {
                        val id = number("id").toInt()
                        val rawListings = listingsByItemId[id] ?: continue
                        val buyableListings = rawListings.filter { listing ->
                            !listing.isBidOnly && (listing.minBuyoutCopper ?: 0L) > 0L && listing.quantity != 0
                        }
                        if (buyableListings.isEmpty()) continue
                        val liveSuffixListings = buyableListings.filter { it.isSuffixVariant }
                        val plainRow = buyableListings.firstOrNull { !it.isSuffixVariant }
                        val inv = number("inventory_type").toInt()
                        val slots = when (inv) {
                            11 -> listOf(GearSlot.FINGER1, GearSlot.FINGER2)
                            12 -> listOf(GearSlot.TRINKET1, GearSlot.TRINKET2)
                            13 -> listOf(GearSlot.MAIN_HAND, GearSlot.OFF_HAND)
                            17, 21 -> listOf(GearSlot.MAIN_HAND)
                            14, 22, 23 -> listOf(GearSlot.OFF_HAND)
                            15, 25, 26, 28 -> listOf(GearSlot.RANGED)
                            3 -> listOf(GearSlot.SHOULDERS)
                            16 -> listOf(GearSlot.BACK)
                            20 -> listOf(GearSlot.CHEST)
                            else -> {
                                val rawSlot = str("slot").trim()
                                val parsed = GearSlot.entries.firstOrNull { it.name.equals(rawSlot, ignoreCase = true) }
                                if (parsed != null) listOf(parsed) else emptyList()
                            }
                        }
                        if (number("is_unique") != 0.0 && equipment.values.any { it.itemId == id }) continue
                        listedEligible++
                        if (slots.isEmpty()) { skip("Unverified slot data"); continue }
                        val rawDbName = str("name").trim()
                        val resolvedInfo = if (rawDbName.isNotBlank()) {
                            ItemDisplayResolver.resolve(id, rawDbName)
                        } else {
                            null
                        }
                        val resolvedName = resolvedInfo?.displayName?.trim().orEmpty().ifBlank {
                            ItemDisplayResolver.verifiedEnglishBaseName(id).orEmpty()
                        }
                        if (!isVerifiedItemName(resolvedName)) {
                            skip("Unverified item name")
                            continue
                        }
                        val candidate = c.fixedGear(character.wowClass, allowDefensiveStats, scorer.attackStyle)
                        val displayItemName = candidate.explicitSuffixLabel?.let { suffix ->
                            when {
                                resolvedName.endsWith(suffix, ignoreCase = true) -> resolvedName
                                resolvedInfo?.randomSuffixNote != null && resolvedInfo.baseEnglishName != null ->
                                    "${resolvedInfo.baseEnglishName} $suffix"
                                resolvedInfo?.randomSuffixNote != null -> resolvedName
                                else -> "$resolvedName $suffix"
                            }
                        } ?: resolvedName
                        val itemClass = str("item_class")
                        val subclass = str("subclass")
                        val armorType = if (itemClass.equals("Armor", ignoreCase = true)) {
                            ArmorType.fromSubclass(subclass)
                        } else null
                        val weaponType = if (itemClass.equals("Weapon", ignoreCase = true) || inv in listOf(14, 23)) {
                            WeaponType.fromSubclass(subclass, inv)
                        } else null
                        val relicMatchesClass = if (inv == 28) {
                            val subLower = subclass.lowercase()
                            val nameLower = resolvedName.lowercase()
                            when (character.wowClass) {
                                WowClass.PALADIN -> subLower.contains("libram") || nameLower.contains("libram")
                                WowClass.DRUID -> subLower.contains("idol") || nameLower.contains("idol")
                                WowClass.SHAMAN -> subLower.contains("totem") || nameLower.contains("totem")
                                else -> false
                            }
                        } else true
                        val mainHandIsTwoHanded = worn[GearSlot.MAIN_HAND]?.inventory == 17
                        val requiredLevel = number("required_level").toInt()
                        val equipCheckLevel = maxOf(character.level, requiredLevel)
                        val canEquipAsOffHandWeapon = weaponType != null &&
                            ClassEquipmentRules.canEquipOffHand(character.wowClass, equipCheckLevel, weaponType, mainHandIsTwoHanded)
                        val equipReason = when {
                            str("required_reputation").isNotBlank() -> "Reputation requirement"
                            inv == 28 && !relicMatchesClass -> "Class relic unsupported for class"
                            armorType != null && !ClassEquipmentRules.canEquipArmor(character.wowClass, equipCheckLevel, armorType) ->
                                "Armor proficiency requires higher level or different class"
                            weaponType != null && !ClassEquipmentRules.canEquipWeapon(character.wowClass, weaponType) ->
                                "Weapon proficiency unsupported for class"
                            inv == 22 && !canEquipAsOffHandWeapon ->
                                "Off-hand weapon proficiency unverified"
                            inv in listOf(14, 23) && equipment[GearSlot.MAIN_HAND] != null &&
                                worn[GearSlot.MAIN_HAND]?.inventory !in listOf(13, 21) -> "Main-hand configuration"
                            else -> null
                        }
                        val usable = slots.filter { slot ->
                            (inv != 13 || slot != GearSlot.OFF_HAND || canEquipAsOffHandWeapon) &&
                                equipment[slot]?.itemId != id &&
                                (equipment[slot] == null || worn[slot]?.let { it.excluded == null } == true)
                        }
                        val offHandBlocked = inv == 17 && equipment[GearSlot.OFF_HAND] != null &&
                            worn[GearSlot.OFF_HAND]?.let { it.excluded == null } != true

                        val baseKey = resolvedName.trim().lowercase(Locale.ROOT)
                        val itemLevel = number("item_level").toInt()
                        val itemRarity = ItemRarity.fromRaw(str("quality_name"))

                        // Score every live random-suffix variant listing individually with its real AH price
                        // and estimated Classic/Forever suffix stats (never guessing unlisted suffixes).
                        if (liveSuffixListings.isNotEmpty()) {
                            if (equipReason != null) {
                                repeat(liveSuffixListings.size) { skip(equipReason) }
                            } else if (candidate.excluded != null && candidate.excluded != "Random suffix / unfixed stats") {
                                repeat(liveSuffixListings.size) { skip(candidate.excluded) }
                            } else if (usable.isEmpty() || offHandBlocked) {
                                repeat(liveSuffixListings.size) { skip("Equipped item has unknown bonuses") }
                            } else {
                                val baseStatsForSuffix = if (
                                    candidate.isEstimatedUncommonBakedCandidate ||
                                    candidate.excluded == "Random suffix / unfixed stats"
                                ) {
                                    CharacterStats(
                                        armor = candidate.stats.armor,
                                        weaponDps = candidate.stats.weaponDps
                                    )
                                } else {
                                    candidate.stats
                                }
                                val cleanBaseName = resolvedInfo?.baseEnglishName?.takeIf { it.isNotBlank() } ?: resolvedName
                                for (listing in liveSuffixListings) {
                                    val listingPrice = listing.minBuyoutCopper ?: continue
                                    val resolvedSuffix = RandomSuffixResolver.resolveExplicitSuffixStats(
                                        name = listing.name.takeIf { it.isNotBlank() },
                                        explicitSuffix = listing.suffixName,
                                        itemLevel = itemLevel,
                                        inventoryType = inv,
                                        rarity = itemRarity,
                                        allowDefensiveStats = allowDefensiveStats
                                    )
                                    if (resolvedSuffix == null) {
                                        skip("Unverified random suffix stats")
                                        continue
                                    }
                                    val variantStats = baseStatsForSuffix + resolvedSuffix.stats
                                    val swaps = usable.mapNotNull { slot ->
                                        val previous = worn[slot]
                                        val off = if (inv == 17) worn[GearSlot.OFF_HAND] else null
                                        val before = previous?.stats ?: CharacterStats()
                                        val oldSpeed = previous?.speed ?: 0.0
                                        val displacedOffHand = off?.stats
                                        val swap = scorer.explainSwap(
                                            old = before,
                                            new = variantStats,
                                            currentHit = saved?.reportedStats?.hitPct,
                                            slot = slot,
                                            oldSpeed = oldSpeed,
                                            newSpeed = candidate.speed,
                                            displacedOffHand = displacedOffHand
                                        ) ?: return@mapNotNull null
                                        Triple(slot, Triple(before, oldSpeed, displacedOffHand), swap)
                                    }
                                    val best = swaps.maxByOrNull { it.third.totalDeltaPoints }
                                    if (best == null) {
                                        skip("Current hit unavailable for cap comparison")
                                        continue
                                    }
                                    scored++
                                    val swap = best.third
                                    val gain = swap.totalDeltaPoints
                                    if (!GearUpgradeBrowser.isPositiveUpgrade(gain, swap.gainPercent)) continue
                                    val slot = best.first
                                    val variantDisplayName = if (
                                        cleanBaseName.endsWith(resolvedSuffix.canonicalLabel, ignoreCase = true)
                                    ) {
                                        cleanBaseName
                                    } else {
                                        "$cleanBaseName ${resolvedSuffix.canonicalLabel}"
                                    }
                                    val notes = buildUpgradeScoreNotes(
                                        character = character,
                                        config = config,
                                        saved = saved,
                                        intent = intent,
                                        scorer = scorer,
                                        beforeStats = best.second.first,
                                        afterStats = variantStats,
                                        breakdown = swap.statBreakdown,
                                        removedOffhandName = if (inv == 17) equipment[GearSlot.OFF_HAND]?.let { ItemDisplayResolver.displayName(it) } else null,
                                        slot = slot,
                                        oldSpeed = best.second.second,
                                        newSpeed = candidate.speed,
                                        displacedOffHand = best.second.third
                                    )
                                    val extraNotes = buildList {
                                        add("Estimated suffix stats · ${if (snapshot.isStale) "saved" else "live"} AH price")
                                        if (listing.quantity in 1..2) {
                                            add("Thin AH supply (${listing.quantity} listed)")
                                        }
                                    }
                                    val variantBonusKey = listing.bonusKey.trim().ifEmpty {
                                        resolvedSuffix.canonicalLabel
                                            .lowercase(Locale.ROOT)
                                            .replace(Regex("[^a-z0-9]+"), "_")
                                            .trim('_')
                                    }
                                    val variantItem = CatalogItem(
                                        itemId = id,
                                        name = variantDisplayName,
                                        slot = slot,
                                        itemLevel = itemLevel,
                                        requiredLevel = requiredLevel,
                                        rarity = itemRarity,
                                        acquireType = ItemAcquireType.AH_BOE,
                                        sourceLocation = "Auction House",
                                        bossOrQuestName = "${if (snapshot.isStale) "Saved" else "Live"} AH suffix · estimated stats",
                                        suitableClasses = setOf(character.wowClass),
                                        expectedOutscaleLevel = character.level,
                                        stats = variantStats,
                                        weaponType = weaponType,
                                        armorType = armorType,
                                        weaponSpeedSec = candidate.speed.takeIf { it > 0.0 },
                                        isTwoHanded = inv == 17 || weaponType?.isTwoHanded == true
                                    )
                                    offers += UpgradeCandidateResult(
                                        item = variantItem,
                                        currentItemName = equipment[slot]?.let { ItemDisplayResolver.displayName(it) } ?: "Empty slot",
                                        metricDelta = gain,
                                        pctGain = swap.gainPercent,
                                        metricUnit = "pts",
                                        longevityLabel = (notes + extraNotes).joinToString("\n"),
                                        ahPriceCopper = listingPrice,
                                        copperPerDps = null,
                                        equippedScore = swap.equippedScore,
                                        candidateScore = swap.candidateScore,
                                        isRandomSuffixRollEstimate = false,
                                        randomSuffixConfidence = RandomSuffixRollConfidence.CONFIRMED_FIXED_OR_EXPLICIT,
                                        evaluatedSuffixLabel = resolvedSuffix.canonicalLabel,
                                        baseMarketCopper = listing.marketValueCopper,
                                        baseMedianCopper = listing.medianCopper,
                                        baseAvg7dCopper = listing.avg7dCopper,
                                        bonusKey = variantBonusKey,
                                        isEstimatedSuffixStats = true,
                                        listedQuantity = listing.quantity.takeIf { it > 0 }
                                    )
                                }
                            }
                        }

                        val row = plainRow ?: continue
                        val price = row.minBuyoutCopper ?: continue

                        val hasObservedSuffixForBase =
                            !catalogSuffixPoolById[id].isNullOrEmpty() ||
                            !observedAhSuffixesByBase[baseKey].isNullOrEmpty() ||
                            !catalogSuffixesByBase[baseKey].isNullOrEmpty() ||
                            !externalObservedByBase[baseKey].isNullOrEmpty()
                        val isBakedRandomEnchantRow = candidate.isEstimatedUncommonBakedCandidate &&
                            (hasObservedSuffixForBase || candidate.isBoeWorldDropRandomEnchant)
                        val effectiveExcluded = candidate.excluded
                            ?: if (isBakedRandomEnchantRow) "Random suffix / unfixed stats" else null

                        if (effectiveExcluded != null || equipReason != null) {
                            val skipReason = equipReason ?: effectiveExcluded!!
                            skip(skipReason)
                            if (snapshot.sourceId != MarketPriceSourceId.UMBRAL &&
                                equipReason == null &&
                                effectiveExcluded == "Random suffix / unfixed stats" &&
                                usable.isNotEmpty() &&
                                !offHandBlocked
                            ) {
                                val equippedBefore = usable.associateWith { slot ->
                                    val previous = worn[slot]
                                    val off = if (inv == 17) worn[GearSlot.OFF_HAND] else null
                                    Triple(
                                        previous?.stats ?: CharacterStats(),
                                        previous?.speed ?: 0.0,
                                        off?.stats
                                    )
                                }
                                val observedAhForBase = observedAhSuffixesByBase[baseKey].orEmpty()
                                val observedPool = linkedSetOf<String>().apply {
                                    catalogSuffixPoolById[id]?.let { addAll(it) }
                                    addAll(observedAhForBase)
                                    catalogSuffixesByBase[baseKey]?.let { addAll(it) }
                                    externalObservedByBase[baseKey]?.let { addAll(it) }
                                }
                                val evalBaseStats = if (isBakedRandomEnchantRow) {
                                    CharacterStats(
                                        armor = candidate.stats.armor,
                                        weaponDps = candidate.stats.weaponDps
                                    )
                                } else {
                                    candidate.stats
                                }
                                val eval = RandomSuffixResolver.evaluateBestSpecRolls(
                                    itemLevel = number("item_level").toInt(),
                                    inventoryType = inv,
                                    rarity = itemRarity,
                                    baseStats = evalBaseStats,
                                    usableSlots = usable,
                                    equippedBefore = equippedBefore.mapValues { (_, t) ->
                                        val ohDpsRatio = scorer.poiseContext?.let { ctx ->
                                            val mhWeight = scorer.profile.baseWeights.weaponDps
                                            if (mhWeight > 0.0) ctx.offhandDpsWeight / mhWeight else 0.0
                                        } ?: 0.5
                                        val weightedOh = t.third?.let { it.copy(weaponDps = it.weaponDps * ohDpsRatio) } ?: CharacterStats()
                                        (t.first + weightedOh) to t.second
                                    },
                                    scorer = scorer,
                                    currentHit = saved?.reportedStats?.hitPct,
                                    newSpeed = candidate.speed,
                                    observedForeverSuffixes = observedPool
                                )
                                if (eval != null) {
                                    val slot = eval.bestSlot
                                    val (oldMhStats, oldSpeed, displacedOffHand) = equippedBefore[slot]
                                        ?: Triple(CharacterStats(), 0.0, null)
                                    val swap = scorer.explainSwap(
                                        old = oldMhStats,
                                        new = eval.bestStats,
                                        currentHit = saved?.reportedStats?.hitPct,
                                        slot = slot,
                                        oldSpeed = oldSpeed,
                                        newSpeed = candidate.speed,
                                        displacedOffHand = displacedOffHand
                                    )
                                    val resolvedGain = swap?.totalDeltaPoints ?: eval.bestGain
                                    val equippedScore = swap?.equippedScore ?: 0.0
                                    val candidateScore = swap?.candidateScore ?: (equippedScore + resolvedGain).coerceAtLeast(0.0)
                                    val gainPercent = swap?.gainPercent
                                        ?: GearScore.computeGainPercent(equippedScore, candidateScore)
                                    if (GearUpgradeBrowser.isPositiveUpgrade(resolvedGain, gainPercent)) {
                                        val isObservedPool = eval.confidence == RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL
                                        val baseNotes = buildUpgradeScoreNotes(
                                            character = character,
                                            config = config,
                                            saved = saved,
                                            intent = intent,
                                            scorer = scorer,
                                            beforeStats = oldMhStats,
                                            afterStats = eval.bestStats,
                                            breakdown = swap?.statBreakdown ?: eval.bestBreakdown,
                                            removedOffhandName = if (inv == 17) equipment[GearSlot.OFF_HAND]?.let { ItemDisplayResolver.displayName(it) } else null,
                                            slot = slot,
                                            oldSpeed = oldSpeed,
                                            newSpeed = candidate.speed,
                                            displacedOffHand = displacedOffHand
                                        )
                                        val extraNotes = buildList {
                                            if (isObservedPool) {
                                                val sourceLead = if (observedAhForBase.isNotEmpty()) {
                                                    "Observed on Forever AH"
                                                } else {
                                                    "Forever catalog suffix pool"
                                                }
                                                add("$sourceLead · verify suffix before buying")
                                                eval.bestRollLine()?.let { add("Best roll: $it") }
                                            } else {
                                                add("Unverified roll · suffix not yet observed on Forever AH")
                                                eval.bestRollLine()?.let { add("Possible roll: $it") }
                                            }
                                            eval.runnerUpRollsLine()?.let { add("Also good: $it") }
                                            if (row.quantity in 1..2) add("Thin AH supply (${row.quantity} listed)")
                                        }
                                        val rollItem = CatalogItem(
                                            itemId = id,
                                            name = displayItemName,
                                            slot = slot,
                                            itemLevel = number("item_level").toInt(),
                                            requiredLevel = number("required_level").toInt(),
                                            rarity = itemRarity,
                                            acquireType = ItemAcquireType.AH_BOE,
                                            sourceLocation = "Auction House",
                                            bossOrQuestName = if (isObservedPool) {
                                                "Random suffix roll · check AH"
                                            } else {
                                                "Unverified roll · suffix not confirmed on Forever AH"
                                            },
                                            suitableClasses = setOf(character.wowClass),
                                            expectedOutscaleLevel = character.level,
                                            stats = eval.bestStats,
                                            weaponType = weaponType,
                                            armorType = armorType,
                                            weaponSpeedSec = candidate.speed.takeIf { it > 0.0 },
                                            isTwoHanded = inv == 17 || weaponType?.isTwoHanded == true
                                        )
                                        randomSuffixEstimates += UpgradeCandidateResult(
                                            item = rollItem,
                                            currentItemName = equipment[slot]?.let { ItemDisplayResolver.displayName(it) } ?: "Empty slot",
                                            metricDelta = resolvedGain,
                                            pctGain = gainPercent,
                                            metricUnit = "pts",
                                            longevityLabel = (baseNotes + extraNotes).joinToString("\n"),
                                            ahPriceCopper = price,
                                            copperPerDps = null,
                                            equippedScore = equippedScore,
                                            candidateScore = candidateScore,
                                            isRandomSuffixRollEstimate = true,
                                            randomSuffixConfidence = eval.confidence,
                                            evaluatedSuffixLabel = eval.topRolls.firstOrNull()?.canonicalLabel,
                                            baseMarketCopper = row.marketValueCopper,
                                            baseMedianCopper = row.medianCopper,
                                            baseAvg7dCopper = row.avg7dCopper
                                        )
                                    }
                                }
                            }
                            continue
                        }

                        if (usable.isEmpty() || offHandBlocked) {
                            skip("Equipped item has unknown bonuses"); continue
                        }
                        val stats = candidate.stats
                        val item = CatalogItem(
                            itemId = id,
                            name = displayItemName,
                            slot = usable.first(),
                            itemLevel = number("item_level").toInt(),
                            requiredLevel = number("required_level").toInt(),
                            rarity = ItemRarity.fromRaw(str("quality_name")),
                            acquireType = ItemAcquireType.AH_BOE,
                            sourceLocation = "Auction House",
                            bossOrQuestName = "Auction snapshot",
                            suitableClasses = setOf(character.wowClass),
                            expectedOutscaleLevel = character.level,
                            stats = stats,
                            weaponType = weaponType,
                            armorType = armorType,
                            weaponSpeedSec = candidate.speed.takeIf { it > 0.0 },
                            isTwoHanded = inv == 17 || weaponType?.isTwoHanded == true
                        )
                        val swaps = usable.mapNotNull { slot ->
                            val previous = worn[slot]
                            val off = if (inv == 17) worn[GearSlot.OFF_HAND] else null
                            val before = previous?.stats ?: CharacterStats()
                            val oldSpeed = previous?.speed ?: 0.0
                            val displacedOffHand = off?.stats
                            val swap = scorer.explainSwap(
                                old = before,
                                new = stats,
                                currentHit = saved?.reportedStats?.hitPct,
                                slot = slot,
                                oldSpeed = oldSpeed,
                                newSpeed = candidate.speed,
                                displacedOffHand = displacedOffHand
                            ) ?: return@mapNotNull null
                            Triple(slot, Triple(before, oldSpeed, displacedOffHand), swap)
                        }
                        val best = swaps.maxByOrNull { swap -> swap.third.totalDeltaPoints }
                        if (best == null) { skip("Current hit unavailable for cap comparison"); continue }
                        scored++
                        val swap = best.third
                        val gain = swap.totalDeltaPoints
                        if (gain <= 0.0) continue
                        val notes = buildUpgradeScoreNotes(
                            character = character,
                            config = config,
                            saved = saved,
                            intent = intent,
                            scorer = scorer,
                            beforeStats = best.second.first,
                            afterStats = stats,
                            breakdown = swap.statBreakdown,
                            removedOffhandName = if (inv == 17) equipment[GearSlot.OFF_HAND]?.let { ItemDisplayResolver.displayName(it) } else null,
                            slot = best.first,
                            oldSpeed = best.second.second,
                            newSpeed = candidate.speed,
                            displacedOffHand = best.second.third
                        )
                        val slot = best.first
                        val allNotes = if (row.quantity in 1..2) {
                            notes + "Thin AH supply (${row.quantity} listed)"
                        } else {
                            notes
                        }
                        offers += UpgradeCandidateResult(
                            item = item.copy(slot = slot),
                            currentItemName = equipment[slot]?.let { ItemDisplayResolver.displayName(it) } ?: "Empty slot",
                            metricDelta = gain,
                            pctGain = swap.gainPercent,
                            metricUnit = "pts",
                            longevityLabel = allNotes.joinToString("\n"),
                            ahPriceCopper = price,
                            copperPerDps = null,
                            equippedScore = swap.equippedScore,
                            candidateScore = swap.candidateScore,
                            baseMarketCopper = row.marketValueCopper,
                            baseMedianCopper = row.medianCopper,
                            baseAvg7dCopper = row.avg7dCopper,
                            listedQuantity = row.quantity.takeIf { it > 0 }
                        )
                    }
                }
            }
            // Marked after ranking so saved suffix offers stay in the scan but no longer count as verified.
            val rankedAll = rankAllAuctionOffers(offers).map {
                if (snapshot.isStale && it.isLiveListedSuffixVariant) it.copy(isStaleListing = true) else it
            }
            val rankedRandomEstimates = rankAllAuctionOffers(randomSuffixEstimates, includeUnverified = true)
            UpgradeScanResult(
                observed = snapshot.observedAtEpochMs,
                scored = scored,
                positive = rankedAll.size,
                skipReasons = skipped,
                offers = wearableShortlist(rankedAll, character.level),
                refreshFailed = snapshot.refreshFailed,
                totalListedEligible = listedEligible,
                profileLabel = scorer.profile.displayName,
                ambiguousRole = ambiguousRole,
                allRankedOffers = rankedAll,
                unverifiedOffers = rankedRandomEstimates,
                refreshSkipped = snapshot.refreshSkipped
            )
        }
}
