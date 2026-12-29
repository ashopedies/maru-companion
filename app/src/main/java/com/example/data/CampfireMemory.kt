package com.example.data

import com.example.domain.*
import java.util.Locale

enum class CampfireDestinationKind {
    NONE,
    VIEW_GEAR,
    VIEW_CRAFT,
    VIEW_GOLD
}

/**
 * Exact resolved item replacement pairing an [incoming] equipped item with the TRUE [outgoing]
 * item it replaced. For paired slots (rings and trinkets), retained items are matched across
 * the pair first so `[A, B] -> [B, C]` always resolves as `C` replacing `A` (never `B`),
 * `[A, B] -> [B, A]` resolves to zero changes, and `[A, A] -> [A, C]` preserves duplicate counts.
 */
data class ResolvedGearChange(
    val incoming: EquippedSlotItem,
    val outgoing: EquippedSlotItem?
)

/**
 * Explicit list of temporary riding, fishing and trade tools whose equip or unequip transitions must
 * not surface as mention-worthy Campfire "That one's new" highlights or Sketchbook gear milestones,
 * and never count as replacing ordinary equipment.
 *
 * Uses item IDs first (each present in `wow_classic_item_icons.tsv`), with a normalized item name
 * fallback when `itemId` is absent.
 */
object NonMilestoneUtilityItems {
    private val itemNamesById: Map<Int, String> = mapOf(
        11122 to "carrot on a stick",
        // Fishing
        6256 to "fishing pole",
        6365 to "strong fishing pole",
        6366 to "darkwood fishing pole",
        6367 to "big iron fishing pole",
        12225 to "blump family fishing pole",
        19022 to "nat pagle's extreme angler fc-5000",
        19970 to "arcanite fishing pole",
        19969 to "nat pagle's extreme anglin' boots",
        19972 to "lucky fishing hat",
        // Trade tools that sit in a weapon slot
        2901 to "mining pick",
        5956 to "blacksmith hammer",
        6219 to "arclight spanner",
        7005 to "skinning knife"
    )
    private val normalizedNames: Set<String> = itemNamesById.values.toSet()

    private val WHITESPACE_REGEX = Regex("\\s+")

    fun normalizeName(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(WHITESPACE_REGEX, " ")

    fun isUtilityItem(item: EquippedSlotItem?): Boolean =
        item != null && isUtilityItem(item.itemId, item.name)

    fun isUtilityItem(itemId: Int, name: String): Boolean =
        itemId in itemNamesById || normalizeName(name) in normalizedNames

    fun isUtilitySwap(change: ResolvedGearChange): Boolean =
        isUtilityItem(change.incoming) || isUtilityItem(change.outgoing)

    fun isUtilitySwap(page: SketchbookMemoryRecord): Boolean =
        isUtilityItem(page.incomingItem) || isUtilityItem(page.outgoingItem)
}

data class GearChangeRoleVerdict(
    val role: GearScoreRole,
    val roleLabel: String,
    val deltaPoints: Double?,
    val breakdown: List<Pair<String, Double>>,
    val unavailableReason: String?
)

data class GearChangeEvaluation(
    val primaryVerdict: GearChangeRoleVerdict,
    val alternateVerdict: GearChangeRoleVerdict?,
    val unknownRole: Boolean,
    val rolesDisagree: Boolean,
    val talentDisclosure: String?,
    val isUsingPoiseWeights: Boolean = false,
    val scoringContextLabel: String? = null
) {
    /** Names the roles whose weights differ, or null when one role decides the score. */
    val roleNote: String?
        get() = when {
            !unknownRole && !rolesDisagree -> null
            alternateVerdict == null -> "Role note: role not confirmed, scored as ${primaryVerdict.roleLabel}."
            else -> "Role note: ${primaryVerdict.roleLabel} and ${alternateVerdict.roleLabel} weights differ on this piece. Open Compare for both."
        }
}

data class CampfireMemory(
    val latest: ForeverCharacter,
    val previous: ForeverCharacter?,
    val observed: Long,
    val armoryUrl: String? = null,
    val spec: String = EquipmentTenureRules.normalizeSpec(latest.spec),
    val previousSpec: String = EquipmentTenureRules.normalizeSpec(previous?.spec)
) {
    /** True when both check-ins have known concrete specs and the spec changed between them. */
    val isSpecSwap: Boolean
        get() = previous != null && EquipmentTenureRules.isSpecSwap(previousSpec, spec)

    /**
     * Newly equipped items paired with the exact item each replaced.
     * Matches retained items across paired ring/trinket slots first (exact instance, then by
     * `itemId` preserving duplicate counts), and ignores slots absent from [previous] so
     * incomplete snapshots never manufacture false milestones. A weapon that only moved between main
     * hand and off hand isn't newly equipped either. Returns empty on a spec swap.
     */
    fun resolvedChanges(): List<ResolvedGearChange> {
        val old = previous ?: return emptyList()
        if (isSpecSwap) return emptyList()
        val oldItems = old.equippedItems.filter { it.itemId > 0 }
        val newItems = latest.equippedItems.filter { it.itemId > 0 }
        if (oldItems.isEmpty() || newItems.isEmpty()) return emptyList()

        val recordedSlots = oldItems.map { it.slot }.toSet()
        val result = mutableListOf<ResolvedGearChange>()

        val pairedGroups = listOf(
            setOf(GearSlot.FINGER1, GearSlot.FINGER2),
            setOf(GearSlot.TRINKET1, GearSlot.TRINKET2)
        )
        val pairedSlots = pairedGroups.flatten().toSet()

        // 1. Paired slots (rings, trinkets): match retained items across the pair first
        for (pair in pairedGroups) {
            val oldPool = oldItems.filter { it.slot in pair }.toMutableList()
            val newPool = newItems.filter { it.slot in pair && it.slot in recordedSlots }.toMutableList()
            if (oldPool.isEmpty() || newPool.isEmpty()) continue

            // Pass 1: cancel exact-instance matches (same itemId, enchant, and stats)
            val newIterExact = newPool.iterator()
            while (newIterExact.hasNext()) {
                val cand = newIterExact.next()
                val matchIdx = oldPool.indexOfFirst { prev ->
                    prev.itemId == cand.itemId &&
                        prev.enchantName == cand.enchantName &&
                        prev.stats == cand.stats
                }
                if (matchIdx >= 0) {
                    oldPool.removeAt(matchIdx)
                    newIterExact.remove()
                }
            }

            // Pass 2: cancel retained items by itemId (preserving duplicate counts: [A,A] -> [A,C] leaves A -> C)
            val newIterId = newPool.iterator()
            while (newIterId.hasNext()) {
                val cand = newIterId.next()
                val matchIdx = oldPool.indexOfFirst { prev -> prev.itemId == cand.itemId }
                if (matchIdx >= 0) {
                    oldPool.removeAt(matchIdx)
                    newIterId.remove()
                }
            }

            // Pair remaining incoming items with their true outgoing items (prefer same slot, else remaining in pair)
            val remainingOld = oldPool.toMutableList()
            val remainingNew = newPool.sortedBy { it.slot.ordinal }
            for (incoming in remainingNew) {
                val sameSlotIdx = remainingOld.indexOfFirst { it.slot == incoming.slot }
                val outgoing = when {
                    sameSlotIdx >= 0 -> remainingOld.removeAt(sameSlotIdx)
                    remainingOld.isNotEmpty() -> remainingOld.removeAt(0)
                    else -> null
                }
                result += ResolvedGearChange(incoming = incoming, outgoing = outgoing)
            }
        }

        // 2. Non-paired slots: match directly by slot
        val oldBySlot = oldItems.filter { it.slot !in pairedSlots }.associateBy { it.slot }
        val weaponSlots = EquipmentTenureRules.slotFamily(GearSlot.MAIN_HAND)
        fun List<EquippedSlotItem>.heldCount(itemId: Int) = count { it.slot in weaponSlots && it.itemId == itemId }
        for (incoming in newItems.filter { it.slot !in pairedSlots && it.slot in recordedSlots }) {
            val outgoing = oldBySlot[incoming.slot]
            val onlyChangedHands = incoming.slot in weaponSlots &&
                newItems.heldCount(incoming.itemId) <= oldItems.heldCount(incoming.itemId)
            if (outgoing != null && outgoing.itemId != incoming.itemId && !onlyChangedHands) {
                result += ResolvedGearChange(incoming = incoming, outgoing = outgoing)
            }
        }

        return result.sortedBy { if (it.incoming.slot == GearSlot.MAIN_HAND) -1 else it.incoming.slot.ordinal }
    }

    /**
     * Newly equipped items compared against [previous].
     * Uses paired-slot matching so moving the same ring/trinket between slots never manufactures
     * a false gear milestone.
     */
    val changes: List<EquippedSlotItem>
        get() = resolvedChanges().map { it.incoming }

    val levelGain: Pair<Int, Int>?
        get() {
            val old = previous ?: return null
            return if (latest.level > old.level) old.level to latest.level else null
        }

    /**
     * Evaluates a SINGLE [ResolvedGearChange] strictly like-for-like (`change.outgoing` vs `change.incoming`)
     * so a single-item card in a multi-item sync never claims combined points from another slot.
     */
    fun evaluateSingleChange(
        change: ResolvedGearChange,
        config: SimConfig,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        savedProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): GearChangeEvaluation = evaluateChangesList(
        resolved = listOf(change),
        config = config,
        intent = intent,
        savedProfile = savedProfile,
        poisePackage = poisePackage,
        poiseSelection = poiseSelection
    )

    /**
     * Evaluates every confirmed gear change independently so multi-item syncs show each item's
     * own replacement and own relative score delta.
     */
    fun evaluateEachChange(
        config: SimConfig,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        savedProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): List<Pair<ResolvedGearChange, GearChangeEvaluation>> =
        resolvedChanges().map { change ->
            change to evaluateSingleChange(change, config, intent, savedProfile, poisePackage, poiseSelection)
        }

    /**
     * Subset of [resolvedChanges] eligible for Campfire "That one's new" highlights and
     * Sketchbook equipment replacement events. Filters out swaps into or off temporary
     * riding/utility gear without mutating underlying scan history.
     */
    fun mentionWorthyGearChanges(): List<ResolvedGearChange> =
        resolvedChanges().filterNot(NonMilestoneUtilityItems::isUtilitySwap)

    /**
     * Evaluates each mention-worthy gear change independently while excluding temporary
     * riding/utility swaps from Campfire highlight selection.
     */
    fun evaluateMentionWorthyChanges(
        config: SimConfig,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        savedProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): List<Pair<ResolvedGearChange, GearChangeEvaluation>> =
        mentionWorthyGearChanges().map { change ->
            change to evaluateSingleChange(change, config, intent, savedProfile, poisePackage, poiseSelection)
        }

    /**
     * Evaluates confirmed gear changes strictly like-for-like using relative [GearScore] points
     * (never claimed DPS, HPS, or mana saved). Uses [resolvedChanges] so paired ring/trinket swaps
     * compare against the TRUE replaced item, never the shifted retained item.
     */
    fun evaluateGearChanges(
        config: SimConfig,
        intent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
        savedProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): GearChangeEvaluation? {
        if (previous == null) return null
        val resolved = resolvedChanges()
        if (resolved.isEmpty()) return null
        return evaluateChangesList(resolved, config, intent, savedProfile, poisePackage, poiseSelection)
    }

    private fun evaluateChangesList(
        resolved: List<ResolvedGearChange>,
        config: SimConfig,
        intent: CharacterPlayIntent,
        savedProfile: SavedArmoryProfileRecord?,
        poisePackage: PoiseWeightPackage? = null,
        poiseSelection: CharacterPoiseSelection? = null
    ): GearChangeEvaluation {
        val matchingSaved = matchingScoreProfile(latest, savedProfile)
        val talentsAvailable = !matchingSaved?.talentTrees.isNullOrEmpty()
        val ranks = matchingSaved?.talentTrees.orEmpty().flatMap { it.talents }.associate { it.id to it.rank }
        val talentNames = talentNamesOf(matchingSaved)
        val currentHit = matchingSaved?.reportedStats?.hitPct

        val statsMissing = resolved.any { change ->
            val oldItem = change.outgoing
            change.incoming.stats == CharacterStats() || (oldItem != null && oldItem.stats == CharacterStats())
        }
        val oldStats = resolved.fold(CharacterStats()) { acc, change ->
            acc + (change.outgoing?.stats ?: CharacterStats())
        }
        val newStats = resolved.fold(CharacterStats()) { acc, change ->
            acc + change.incoming.stats
        }

        val usingPoise = poisePackage != null && poiseSelection?.usePoiseWeights == true
        val roles = GearScore.resolveRoles(latest, intent)
        val unknownRole = if (usingPoise) false else GearScore.isAmbiguousHybridRole(latest, intent)
        val singleArrivalSlot = resolved.singleOrNull()?.incoming?.slot

        fun scoreRole(role: GearScoreRole, usePoise: Boolean): Pair<GearScore, GearChangeRoleVerdict> {
            val scorer = GearScore.forRole(
                hero = latest,
                config = config,
                role = role,
                ranks = ranks,
                talentsAvailable = talentsAvailable,
                talentNames = talentNames,
                poisePackage = if (usePoise) poisePackage else null,
                poiseSelection = if (usePoise) poiseSelection else null,
                intent = intent,
                hasWandEquipped = characterHasWandEquipped(latest),
                dualWielding = characterIsDualWielding(latest),
                reportedArmor = matchingSaved?.reportedStats?.armor?.takeIf { it > 0 }?.toDouble()
            )
            val label = scorer.poiseContext?.scaleName ?: role.displayLabel(latest.wowClass)
            if (statsMissing) {
                return scorer to GearChangeRoleVerdict(
                    role = scorer.role,
                    roleLabel = label,
                    deltaPoints = null,
                    breakdown = emptyList(),
                    unavailableReason = "Item stat breakdown unavailable in Armory snapshot"
                )
            }
            val singleArrival = resolved.singleOrNull()
            val resolvedOutgoing = singleArrival?.outgoing?.let { GearUpgradeBrowser.resolveEquippedSlot(it) }
            val resolvedIncoming = singleArrival?.incoming?.let { GearUpgradeBrowser.resolveEquippedSlot(it) }
            val breakdown = scorer.compare(
                old = oldStats,
                new = newStats,
                currentHit = currentHit,
                slot = singleArrivalSlot,
                oldSpeed = resolvedOutgoing?.weaponSpeedSec ?: 0.0,
                newSpeed = resolvedIncoming?.weaponSpeedSec ?: 0.0
            )
            if (breakdown == null) {
                return scorer to GearChangeRoleVerdict(
                    role = scorer.role,
                    roleLabel = label,
                    deltaPoints = null,
                    breakdown = emptyList(),
                    unavailableReason = "Current hit % unavailable for hit-cap comparison"
                )
            }
            return scorer to GearChangeRoleVerdict(
                role = scorer.role,
                roleLabel = label,
                deltaPoints = breakdown.sumOf { it.second },
                breakdown = breakdown,
                unavailableReason = null
            )
        }

        val (primaryScorer, primaryVerdict) = scoreRole(roles.first(), usePoise = usingPoise)
        val altRole: GearScoreRole? = if (primaryScorer.isUsingPoiseWeights) {
            null
        } else if (roles.size > 1) {
            roles[1]
        } else {
            GearScore.alternateHybridRole(latest, roles.first(), intent)
        }
        val altVerdict = altRole?.let { scoreRole(it, usePoise = false).second }
        val pDelta = primaryVerdict.deltaPoints
        val aDelta = altVerdict?.deltaPoints
        val disagree = pDelta != null && aDelta != null &&
            ((pDelta > 0.05 && aDelta < -0.05) || (pDelta < -0.05 && aDelta > 0.05))

        val scoringContextLabel = primaryScorer.poiseContext?.let { poise ->
            val versionSuffix = poise.addonVersion.takeIf { it.isNotBlank() }?.let { " v$it" }.orEmpty()
            "Poise$versionSuffix · ${poise.scaleName}"
        } ?: "Built-in · ${primaryVerdict.roleLabel}"

        return GearChangeEvaluation(
            primaryVerdict = primaryVerdict,
            alternateVerdict = altVerdict,
            unknownRole = unknownRole,
            rolesDisagree = disagree,
            talentDisclosure = primaryScorer.talentDisclosure(latest),
            isUsingPoiseWeights = primaryScorer.isUsingPoiseWeights,
            scoringContextLabel = scoringContextLabel
        )
    }

    fun gearDps(config: SimConfig): Double? {
        val before = previous ?: return null
        if (SimEngine.resolveMetricUnit(latest) != "DPS" || changes.isEmpty() ||
            latest.spec.isBlank() || latest.baseStats == CharacterStats() ||
            before.equippedItems.map { it.slot }.toSet() != latest.equippedItems.map { it.slot }.toSet() ||
            (before.equippedItems + latest.equippedItems).any { it.stats == CharacterStats() }
        ) return null
        fun score(hero: ForeverCharacter) = SimEngine.evaluateCombatModel(
            hero,
            SimEngine.aggregateStats(hero, config, null, null),
            config
        )
        return score(latest) - score(latest.copy(equippedItems = before.equippedItems))
    }

    companion object {
        fun key(hero: ForeverCharacter) = listOf(
            hero.id, hero.region.name, hero.ruleset.name,
            hero.faction.name, hero.name.lowercase()
        ).joinToString("|")
    }
}

/**
 * Returns true when [incoming] appears to be a truncated/partial equipment response compared against
 * a previously observed fuller loadout in [previous], so we preserve the reliable baseline across
 * `Full -> Partial -> Full+1` fetches without fabricating or losing milestones.
 */
internal fun isPartialEquipmentSnapshot(
    previous: ForeverCharacter,
    incoming: ForeverCharacter
): Boolean {
    val oldCount = previous.equippedItems.count { it.itemId > 0 }
    val newCount = incoming.equippedItems.count { it.itemId > 0 }
    if (newCount == 0) return true
    if (oldCount >= 6 && newCount < (oldCount + 1) / 2) return true
    return false
}

internal fun Map<String, CampfireMemory>.observe(record: SavedArmoryProfileRecord?): Map<String, CampfireMemory> {
    val hero = record?.cachedCharacter ?: return this
    val time = record.lastSuccessfulImportMs ?: return this
    if (hero.id.isBlank() || hero.equippedItems.none { it.itemId > 0 }) return this
    if (record.missingFields.any { it.contains("Equipment", ignoreCase = true) }) return this
    val key = CampfireMemory.key(hero)
    val old = this[key]
    if (old != null && time <= old.observed) return this
    if (old != null && hero.level < old.latest.level) return this
    if (old != null && isPartialEquipmentSnapshot(old.latest, hero)) return this
    return this + (key to CampfireMemory(hero, old?.latest, time, record.armoryUrl))
}

enum class SyncSourceOutcome {
    NOT_ATTEMPTED,
    SUCCEEDED_CHANGED,
    SUCCEEDED_UNCHANGED,
    FAILED,
    INCOMPLETE,
    STALE_IGNORED,
    BASELINE_SAVED
}

data class CampfireSync(
    val gear: ForeverCharacter? = null,
    val marketTime: Long = 0,
    val margins: Map<String, Long> = emptyMap(),
    val lines: List<String> = emptyList(),
    val checked: Long = 0,
    val gearObserved: Long = 0,
    val marketPool: String? = null,
    val scoringProfileKey: String? = null,
    val hasNewResult: Boolean = false,
    val destinationKind: CampfireDestinationKind = CampfireDestinationKind.NONE,
    val destinationSlot: GearSlot? = null,
    val destinationRecipeId: Int? = null,
    val destinationRecipeName: String? = null,
    val destinationIsTransmute: Boolean = false,
    val destinationRecipeGain: Long? = null,
    val reactionLine: String? = null,
    val previousGear: ForeverCharacter? = null,
    val armoryOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val guildOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val marketOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val luaOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val spec: String = EquipmentTenureRules.normalizeSpec(gear?.spec),
    /** When this sync began. 0 on syncs saved before it was recorded. */
    val startedAt: Long = 0
) {
    /** True when no source failed or came back incomplete. */
    val nothingFailed: Boolean
        get() = listOf(armoryOutcome, guildOutcome, marketOutcome, luaOutcome)
            .none { it == SyncSourceOutcome.FAILED || it == SyncSourceOutcome.INCOMPLETE }
}

/**
 * Profession gains confirmed since the last check began, newest first. Gains are saved while the sync is
 * still running, so they are older than [CampfireSync.checked].
 */
internal fun professionProgressSinceLastCheck(
    memories: List<SketchbookMemoryRecord>,
    characterKey: String?,
    summary: CampfireSync?,
    gearObservedMs: Long
): List<SketchbookMemoryRecord> {
    val checkedMs = summary?.checked ?: 0L
    val sinceMs = if (gearObservedMs > checkedMs) {
        gearObservedMs
    } else {
        summary?.startedAt?.takeIf { it > 0L } ?: checkedMs
    }
    return memories
        .filter {
            it.characterKey == characterKey &&
                (it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                it.observedAtEpochMs >= sinceMs
        }
        .sortedByDescending { it.observedAtEpochMs }
        .distinctBy { it.professionName to it.newSkill }
}

fun formatCraftVerdictComparison(markedGain: Long): String {
    return when {
        markedGain < 0L -> "Selling the materials earns ${formatGoldCompact(kotlin.math.abs(markedGain))} more per batch."
        markedGain > 0L -> "Crafting earns ${formatGoldCompact(markedGain)} more per batch."
        else -> "Crafting and selling materials break even."
    }
}

fun resolveCraftVerdict(summary: CampfireSync?): String? {
    if (summary == null) return null
    if (summary.destinationRecipeGain != null) {
        return formatCraftVerdictComparison(summary.destinationRecipeGain)
    }
    for (line in summary.lines) {
        if (line.startsWith("Selling the materials earns") || line.startsWith("Crafting earns")) {
            return line
        }
    }
    for (line in summary.lines) {
        if (line.contains("beats")) {
            val amountPart = line.substringAfterLast("by ").trim().removeSuffix("/batch").removeSuffix(".")
            val isSelling = line.contains("Sell") || line.contains("selling")
            val cleanAmount = amountPart.trim()
            return if (isSelling) {
                "Selling the materials earns $cleanAmount more per batch."
            } else {
                "Crafting earns $cleanAmount more per batch."
            }
        }
    }
    return summary.lines.firstOrNull { it.contains("more per batch") }
        ?: summary.lines.firstOrNull()
}

internal fun marketPoolKey(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): String =
    "${region.code}|${ruleset.apiName}|${faction.name}"

/**
 * Comparable craft comparison key requiring the same market, recipe, output yield,
 * and owned-vs-purchased reagent treatment before reporting a sell/craft flip.
 */
internal fun CraftGoldOpportunity.comparisonKey(faction: WowFaction? = null): String {
    val market = "${region.code}|${ruleset.apiName}|${faction?.name ?: "*"}"
    val yieldQty = outputPerBatch ?: 0
    val inputs = reagents
        .sortedBy { it.itemId }
        .joinToString(",") { r ->
            val mode = if (r.ownedQty > 0) "owned" else "buy"
            "${r.itemId}:${r.requiredQty}:$mode:${r.buySource}"
        }
    return "$market|${spec.finishedItemId}|y=$yieldQty|$inputs"
}
