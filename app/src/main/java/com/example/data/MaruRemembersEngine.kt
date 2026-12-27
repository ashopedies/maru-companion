package com.example.data

import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.WowClass
import java.util.Locale

/**
 * Offline reminiscence engine ("Maru Remembers") for quiet Campfire visits.
 *
 * Generates warm, understated, grounded memories strictly from verified historical records
 * belonging to the active character. Baseline sightings (milestones already completed before
 * Maru first met the character) are never described as events Maru witnessed.
 */
object MaruRemembersEngine {

    private const val ONE_HOUR_MS: Long = 3_600_000L
    private const val ONE_DAY_MS: Long = 24L * ONE_HOUR_MS
    private const val MULTI_GEAR_WINDOW_MS: Long = 12L * ONE_HOUR_MS
    private const val RECENT_MEMORY_WINDOW_MS: Long = 3L * ONE_DAY_MS
    private const val OLDER_MEMORY_WINDOW_MS: Long = 14L * ONE_DAY_MS
    private const val LONG_VISIT_GAP_MS: Long = 18L * ONE_HOUR_MS
    private const val MULTI_DAY_VISIT_GAP_MS: Long = 3L * ONE_DAY_MS
    private const val LONG_ABSENCE_VISIT_GAP_MS: Long = 14L * ONE_DAY_MS
    internal const val MEMORY_IDEA_PREFIX = "memory."
    /** Levels gained in the notes before he may talk about a long way. */
    private const val LONG_WAY_LEVELS = 10
    private const val MEMORY_IDEA_COOLDOWN_WINDOW = 6
    private const val MEMORY_EVENT_COOLDOWN_WINDOW = 6

    private val WAND_CLASSES = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)
    private val MILESTONE_LEVELS = setOf(10, 20, 30, 40, 50, 55, 60)

    internal data class MemoryCandidate(
        val lineId: String,
        val ideaGroup: String,
        val text: String,
        val linkedMemoryId: String? = null,
        val linkedKeepsakeId: String? = null,
        val observedAtEpochMs: Long = 0L,
        val priorityWeight: Int = 0,
        val eventKey: String? = null,
        val isResurfacing: Boolean = false
    )

    /** Tenure read from Sketchbook pages, judged by the same [EquipmentTenureRules] as [EquipmentTenureRecord]. */
    internal data class EquipmentTenure(
        val firstSeenMs: Long?,
        val spanMs: Long,
        val priorObservationCount: Int,
        val levelsGainedDuring: Int,
        val professionsGainedDuring: Int
    ) {
        val isMemorableLongServing: Boolean
            get() = firstSeenMs != null && EquipmentTenureRules.isMeaningful(
                // The page that shows it being replaced is a sighting too.
                sightings = priorObservationCount + 1,
                levelSpan = levelsGainedDuring,
                durationMs = spanMs
            )
    }

    private enum class AbsenceBucket {
        NONE,
        OVERNIGHT,
        MULTI_DAY,
        LONG_ABSENCE
    }

    private enum class EventAgeBucket {
        RECENT,
        WHILE_BACK,
        LONG_AGO
    }

    /**
     * Derives a canonical underlying event key from a [MaruRemembersEngine] line ID so callers
     * (including existing persisted saves and UI screens) automatically prevent discussing the
     * same underlying event back-to-back under slightly different phrasing or idea groups.
     * Returns `null` for non-memory lines so ambient remarks do not flush memory event cooldowns.
     */
    internal fun canonicalEventKeyForLineId(lineId: String?): String? {
        if (lineId.isNullOrBlank() || !lineId.startsWith("mem.")) return null
        return when {
            lineId.startsWith("mem.gear_day.") -> {
                val afterDay = lineId.removePrefix("mem.gear_day.").substringAfter('.', "")
                afterDay.substringBeforeLast('.', "").takeIf { it.isNotBlank() }?.let { "mem:$it" }
            }
            lineId.startsWith("mem.wand.") -> extractMemEventKey(lineId, "mem.wand.")
            lineId.startsWith("mem.staff.") -> extractMemEventKey(lineId, "mem.staff.")
            lineId.startsWith("mem.weapon.") -> extractMemEventKey(lineId, "mem.weapon.")
            lineId.startsWith("mem.gear.") -> extractMemEventKey(lineId, "mem.gear.")
            lineId.startsWith("mem.level.") -> extractMemEventKey(lineId, "mem.level.")
            lineId.startsWith("mem.prof.") -> extractMemEventKey(lineId, "mem.prof.")
            lineId.startsWith("mem.return_page.") -> extractMemEventKey(lineId, "mem.return_page.")
            lineId.startsWith("mem.sketchbook_habit.") -> extractMemEventKey(lineId, "mem.sketchbook_habit.")
            lineId.startsWith("mem.shared_keepsake.") ->
                lineId.removePrefix("mem.shared_keepsake.").takeIf { it.isNotBlank() }?.let { "ks:$it" }
            lineId.startsWith("mem.keepsake.") ->
                lineId.removePrefix("mem.keepsake.").removeSuffix(".shiba").takeIf { it.isNotBlank() }?.let { "ks:$it" }
            lineId.startsWith("mem.horizon.60.") ->
                lineId.removePrefix("mem.horizon.60.").substringBeforeLast('.', "").takeIf { it.isNotBlank() }?.let { "horizon:60:$it" }
            lineId.startsWith("mem.retro.60.") ->
                lineId.removePrefix("mem.retro.60.").substringBeforeLast('.', "").takeIf { it.isNotBlank() }?.let { "retro:60:$it" }
            lineId.startsWith("mem.climb.") ->
                lineId.removePrefix("mem.climb.").substringBefore('.', "").takeIf { it.isNotBlank() }?.let { "climb:$it" }
            lineId.startsWith("mem.collection.") ->
                lineId.removePrefix("mem.collection.").substringBefore('.', "").takeIf { it.isNotBlank() }?.let { "collection:$it" }
            else -> null
        }
    }

    private fun extractMemEventKey(lineId: String, prefix: String): String? =
        lineId.removePrefix(prefix).substringBeforeLast('.', "").takeIf { it.isNotBlank() }?.let { "mem:$it" }

    /**
     * Evaluates whether Maru should share a grounded historical memory during a quiet Campfire
     * visit. Returns `null` when:
     * - no active hero or no verified historical memories exist,
     * - an active sync error is present (errors take precedence over nostalgia),
     * - Maru is due for a quiet silent nap,
     * - the immediately preceding spoken visit was already a reminiscence (keeps memories
     *   occasional and avoids consecutive nostalgia), or
     * - the deterministic cadence roll prefers a quiet ambient remark instead.
     *
     * Pass [forceMemoryCadence] = true in targeted tests that specifically exercise candidate
     * generation and non-repetition without waiting on the ambient/memory interleaving cadence.
     */
    fun selectQuietMemoryIfEligible(
        ctx: MaruGreetingContext,
        forceMemoryCadence: Boolean = false
    ): MaruGreetingSelection? {
        val hero = ctx.activeHero ?: return null
        if (ctx.hasSyncError ||
            ctx.armoryOutcome == SyncSourceOutcome.FAILED ||
            ctx.armoryOutcome == SyncSourceOutcome.INCOMPLETE ||
            ctx.luaOutcome == SyncSourceOutcome.FAILED
        ) {
            return null
        }
        if (ctx.memory.quietVisitsSinceSilence >= MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE) {
            return null
        }
        // Never reminisce twice in a row so memories stay occasional and fresh.
        if (!forceMemoryCadence && ctx.memory.recentIdeaGroups.lastOrNull()?.startsWith(MEMORY_IDEA_PREFIX) == true) {
            return null
        }

        val candidates = buildCandidates(ctx, hero).filterNot { isWithheld(it, ctx) }
        if (candidates.isEmpty()) return null

        if (!forceMemoryCadence && !shouldReminisceThisVisit(ctx)) {
            return null
        }

        val visitGapMs = ctx.previousVisitEpochMs
            ?.takeIf { it > 0L && ctx.nowMs > it }
            ?.let { ctx.nowMs - it }
            ?: 0L
        val preferResurfacing = visitGapMs >= MULTI_DAY_VISIT_GAP_MS || hero.level >= 55
        val picked = pickCandidate(
            candidates = candidates,
            memory = ctx.memory,
            seed = ctx.visitSeed,
            preferResurfacing = preferResurfacing
        ) ?: return null
        return MaruGreetingSelection(
            trigger = MaruGreetingTrigger.QUIET_MEMORY,
            lineId = picked.lineId,
            ideaGroup = picked.ideaGroup,
            text = picked.text,
            isSilence = false,
            suggestEarPeek = false,
            linkedMemoryId = picked.linkedMemoryId,
            linkedKeepsakeId = picked.linkedKeepsakeId
        )
    }

    /** Skips events that are still waiting to be told properly, or that he only just mentioned. */
    private fun isWithheld(candidate: MemoryCandidate, ctx: MaruGreetingContext): Boolean {
        if (ctx.withheldEventKeys.isEmpty()) return false
        val page = candidate.linkedMemoryId?.let { id -> ctx.sketchbookMemories.firstOrNull { it.id == id } }
        val keepsake = candidate.linkedKeepsakeId?.let { id -> ctx.hearthKeepsakes.firstOrNull { it.id == id } }
        val characterKey = ctx.activeHero?.let(CampfireMemory::key).orEmpty()
        return (page != null && MaruEventKeys.memory(page) in ctx.withheldEventKeys) ||
            (keepsake != null && MaruEventKeys.keepsake(characterKey, keepsake) in ctx.withheldEventKeys)
    }

    internal fun shouldReminisceThisVisit(ctx: MaruGreetingContext): Boolean {
        val visitGapMs = ctx.previousVisitEpochMs
            ?.takeIf { it > 0L && ctx.nowMs > it }
            ?.let { ctx.nowMs - it }
            ?: 0L
        val hash = (ctx.visitSeed.hashCode() and 0x7fffffff) % 100
        // Slightly warmer nostalgia odds after several days away (~60%) or an overnight gap (~55%),
        // otherwise ~40% of eligible non-consecutive quiet visits.
        val threshold = when {
            visitGapMs >= MULTI_DAY_VISIT_GAP_MS -> 60
            visitGapMs >= LONG_VISIT_GAP_MS -> 55
            else -> 40
        }
        return hash < threshold
    }

    internal fun buildCandidates(
        ctx: MaruGreetingContext,
        hero: ForeverCharacter
    ): List<MemoryCandidate> {
        val charKey = CampfireMemory.key(hero)
        val shortName = firstWordName(hero.name)
        val nowMs = ctx.nowMs
        val visitGapMs = ctx.previousVisitEpochMs
            ?.takeIf { it > 0L && nowMs > it }
            ?.let { nowMs - it }
            ?: 0L
        val absence = resolveAbsenceBucket(visitGapMs)
        val isReturningAfterGap = absence != AbsenceBucket.NONE
        val isMultiDayReturn = absence == AbsenceBucket.MULTI_DAY || absence == AbsenceBucket.LONG_ABSENCE
        val isLongAbsence = absence == AbsenceBucket.LONG_ABSENCE
        val approaching60 = hero.level in 55..59
        val isMaxLevel = hero.level >= 60

        val heroMemories = ctx.sketchbookMemories
            .filter { mem ->
                (mem.characterId == hero.id || (mem.characterKey.isNotBlank() && mem.characterKey == charKey)) &&
                    mem.observedAtEpochMs > 0L &&
                    (nowMs <= 0L || mem.observedAtEpochMs <= nowMs + 60_000L)
            }
            .distinctBy { it.id }
            .sortedByDescending { it.observedAtEpochMs }

        val heroKeepsakes = ctx.hearthKeepsakes
            .filter { ks -> ks.characterId == hero.id && ks.earnedAtEpochMs > 0L }
            .distinctBy { it.kind }

        val observedKeepsakes = heroKeepsakes.filterNot { it.isBaselineSighting }

        val result = mutableListOf<MemoryCandidate>()

        // 1. Wand & weapon & general gear memories (strictly from saved GEAR_CHANGE records)
        val wandMemories = heroMemories.filter { mem ->
            mem.kind == SketchbookMemoryKind.GEAR_CHANGE && isWandMemory(mem, hero)
        }
        val firstWandId = wandMemories.minByOrNull { it.observedAtEpochMs }?.id

        val gearMemories = heroMemories.filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE }
        // Older pages may still record a fishing pole or riding trinket; those aren't worth reminiscing about.
        val namedGearMemories = gearMemories.filterNot(NonMilestoneUtilityItems::isUtilitySwap).mapNotNull { mem ->
            val incoming = mem.incomingItem ?: return@mapNotNull null
            val incomingName = ItemDisplayResolver.displayName(incoming, ctx.marketItems)
                .takeIf { it.isNotBlank() && !it.startsWith("Item #") }
                ?: return@mapNotNull null
            Triple(mem, incoming, incomingName)
        }

        // 1a. Multi-equipment-day cluster (>= 2 distinct gear swaps within 12 hours)
        val busiestGearCluster = findRecentMultiGearCluster(namedGearMemories)
        if (busiestGearCluster != null && busiestGearCluster.size >= 2) {
            val anchorTriple = busiestGearCluster
                .maxWithOrNull(
                    compareBy<Triple<SketchbookMemoryRecord, com.example.domain.EquippedSlotItem, String>> {
                        it.first.scoreDeltaPoints ?: Double.NEGATIVE_INFINITY
                    }.thenBy { it.first.observedAtEpochMs }
                )
                ?: busiestGearCluster.first()
            val (anchorMem, _, anchorName) = anchorTriple
            val dayBucket = anchorMem.observedAtEpochMs / ONE_DAY_MS
            val idea = "${MEMORY_IDEA_PREFIX}gear_day.$dayBucket"
            val variants = listOf(
                "v1" to "That was quite a day for new equipment—${busiestGearCluster.size} swaps for $shortName.",
                "v2" to "Still remember that busy gear day when $shortName picked up $anchorName."
            )
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.gear_day.$dayBucket.${anchorMem.id}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = anchorMem.id,
                    observedAtEpochMs = anchorMem.observedAtEpochMs,
                    priorityWeight = 3,
                    eventKey = "mem:${anchorMem.id}"
                )
            }
        }

        val featuredGearMemories = buildList {
            addAll(namedGearMemories.take(10))
            if (firstWandId != null && none { it.first.id == firstWandId }) {
                namedGearMemories.firstOrNull { it.first.id == firstWandId }?.let { add(it) }
            }
            val topLongServing = namedGearMemories
                .firstOrNull { (mem, _, _) ->
                    val out = mem.outgoingItem ?: return@firstOrNull false
                    analyzeEquipmentTenure(mem, out, heroMemories).isMemorableLongServing
                }
            if (topLongServing != null && none { it.first.id == topLongServing.first.id }) {
                add(topLongServing)
            }
        }

        featuredGearMemories.forEach { (mem, incoming, incomingName) ->
            // An item that is being worn again isn't gone, so don't reminisce about it.
            val outgoingItem = mem.outgoingItem?.takeUnless { out ->
                hero.equippedItems.any { it.slot in matchingSlotsFor(out.slot) && itemsMatch(it, out) }
            }
            val outgoingName = outgoingItem
                ?.let { ItemDisplayResolver.displayName(it, ctx.marketItems) }
                ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
            val tenure = if (outgoingItem != null) {
                analyzeEquipmentTenure(mem, outgoingItem, heroMemories)
            } else {
                EquipmentTenure(null, 0L, 0, 0, 0)
            }
            val age = resolveAgeBucket(mem.observedAtEpochMs, nowMs)
            val isWand = isWandMemory(mem, hero)
            val isFirstWand = isWand && mem.id == firstWandId
            val isWeapon = incoming.slot == GearSlot.MAIN_HAND || incoming.slot == GearSlot.OFF_HAND
            val isStaff = outgoingName?.contains("staff", ignoreCase = true) == true ||
                incomingName.contains("staff", ignoreCase = true)
            val isPositiveUpgrade = (mem.scoreDeltaPoints ?: 0.0) > 0.05
            val isCurrentlyEquipped = isItemVerifiedCurrentlyEquipped(hero, mem, gearMemories)
            val memEventKey = "mem:${mem.id}"

            when {
                isWand -> {
                    val idea = "${MEMORY_IDEA_PREFIX}wand.${mem.id}"
                    val variants = buildList {
                        if (isFirstWand && isPositiveUpgrade) {
                            add("v1" to "Remember the first wand upgrade we saw for $shortName?")
                        }
                        if (outgoingName != null) {
                            add("v2" to "I still have that old $outgoingName on the page before $incomingName.")
                        }
                        add(
                            "v3" to when (age) {
                                EventAgeBucket.LONG_AGO -> if (isCurrentlyEquipped) {
                                    "$incomingName has been a loyal wand for $shortName."
                                } else {
                                    "$incomingName was a loyal wand for $shortName."
                                }
                                EventAgeBucket.WHILE_BACK -> "Remember picking up $incomingName for $shortName?"
                                EventAgeBucket.RECENT -> if (isCurrentlyEquipped) {
                                    "$shortName's $incomingName. I've stopped sniffing it. I know it now."
                                } else {
                                    "$incomingName didn't last with $shortName. I'd only just drawn it."
                                }
                            }
                        )
                        if (wandMemories.size >= 2 && !isFirstWand) {
                            add("v4" to "Another wand, $shortName? I'll need a bigger page.")
                        }
                        if (outgoingName != null && tenure.isMemorableLongServing) {
                            add(
                                "v5" to longServingReplacementText(
                                    slot = incoming.slot,
                                    outgoingName = outgoingName,
                                    incomingName = incomingName,
                                    shortName = shortName,
                                    tenure = tenure
                                )
                            )
                        }
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.wand.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = if (tenure.isMemorableLongServing) 4 else 3,
                            eventKey = memEventKey,
                            isResurfacing = age == EventAgeBucket.LONG_AGO
                        )
                    }
                }

                isStaff && outgoingName != null -> {
                    val idea = "${MEMORY_IDEA_PREFIX}staff.${mem.id}"
                    val variants = buildList {
                        add("v1" to "That old $outgoingName still has its page.")
                        add(
                            "v2" to when (age) {
                                EventAgeBucket.LONG_AGO -> if (isPositiveUpgrade) {
                                    "$shortName traded $outgoingName for $incomingName a while back. It took me a week to agree."
                                } else {
                                    "$shortName traded $outgoingName for $incomingName a while back."
                                }
                                else -> "Remember swapping $outgoingName for $incomingName?"
                            }
                        )
                        if (tenure.isMemorableLongServing) {
                            add(
                                "v3" to longServingReplacementText(
                                    slot = incoming.slot,
                                    outgoingName = outgoingName,
                                    incomingName = incomingName,
                                    shortName = shortName,
                                    tenure = tenure
                                )
                            )
                        }
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.staff.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = if (tenure.isMemorableLongServing) 3 else 2,
                            eventKey = memEventKey,
                            isResurfacing = age == EventAgeBucket.LONG_AGO
                        )
                    }
                }

                isWeapon -> {
                    val idea = "${MEMORY_IDEA_PREFIX}weapon.${mem.id}"
                    val variants = buildList {
                        if (outgoingName != null) {
                            add("v1" to "$outgoingName served $shortName well before $incomingName.")
                        }
                        add(
                            "v2" to when {
                                isMultiDayReturn -> "You're back. I was looking at the $incomingName page. It passed the time."
                                age == EventAgeBucket.LONG_AGO && isCurrentlyEquipped ->
                                    "$incomingName has seen plenty of road with $shortName."
                                age == EventAgeBucket.LONG_AGO ->
                                    "$incomingName saw plenty of road with $shortName."
                                else -> "I've come round to $incomingName. Don't tell it."
                            }
                        )
                        if (outgoingName != null && tenure.isMemorableLongServing) {
                            add(
                                "v3" to longServingReplacementText(
                                    slot = incoming.slot,
                                    outgoingName = outgoingName,
                                    incomingName = incomingName,
                                    shortName = shortName,
                                    tenure = tenure
                                )
                            )
                        }
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.weapon.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = if (tenure.isMemorableLongServing) 3 else 2,
                            eventKey = memEventKey,
                            isResurfacing = age == EventAgeBucket.LONG_AGO
                        )
                    }
                }

                else -> {
                    val idea = "${MEMORY_IDEA_PREFIX}gear.${mem.id}"
                    val slotName = incoming.slot.label.lowercase(Locale.ROOT)
                    val variants = buildList {
                        if (outgoingName != null && isPositiveUpgrade) {
                            add("v1" to "$outgoingName went, $incomingName came. I wrote it down and went back to sleep.")
                        }
                        add(
                            "v2" to when {
                                isMultiDayReturn && isCurrentlyEquipped ->
                                    "Still $incomingName, I see. Good. $shortName still carries it well."
                                isMultiDayReturn ->
                                    "Nice to see you back—still remember when $shortName picked up $incomingName."
                                isReturningAfterGap && isCurrentlyEquipped ->
                                    "Good to see $shortName still carrying $incomingName."
                                isReturningAfterGap ->
                                    "Good to see you—remember when $shortName picked up $incomingName?"
                                age == EventAgeBucket.LONG_AGO && isCurrentlyEquipped ->
                                    "Still $incomingName in that $slotName slot. I approve of things that stay put."
                                age == EventAgeBucket.LONG_AGO ->
                                    "$incomingName held down that $slotName slot nicely for a while."
                                else -> "Remember when $shortName picked up $incomingName?"
                            }
                        )
                        if (outgoingName != null && tenure.isMemorableLongServing) {
                            add(
                                "v3" to longServingReplacementText(
                                    slot = incoming.slot,
                                    outgoingName = outgoingName,
                                    incomingName = incomingName,
                                    shortName = shortName,
                                    tenure = tenure
                                )
                            )
                        }
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.gear.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = if (tenure.isMemorableLongServing) 3 else 1,
                            eventKey = memEventKey,
                            isResurfacing = age == EventAgeBucket.LONG_AGO
                        )
                    }
                }
            }
        }

        // 2. Observed level-up memories (strictly witnessed LEVEL_UP records)
        val levelMemories = heroMemories.filter {
            it.kind == SketchbookMemoryKind.LEVEL_UP && (it.newLevel ?: 0) > (it.oldLevel ?: 0)
        }
        levelMemories.take(6).forEach { mem ->
            val newLv = mem.newLevel ?: return@forEach
            val oldLv = mem.oldLevel ?: return@forEach
            val age = resolveAgeBucket(mem.observedAtEpochMs, nowMs)
            val isMilestone = mem.isMilestoneCrossing || newLv in MILESTONE_LEVELS
            // Unify milestone level ideaGroup with the matching level keepsake so the same level
            // milestone is not reminisced back-to-back under two separate record types.
            val idea = if (isMilestone) {
                milestoneLevelIdeaGroup(newLv)
            } else {
                "${MEMORY_IDEA_PREFIX}level.${mem.id}"
            }
            val variants = buildList {
                if (isMilestone) {
                    when (newLv) {
                        60 -> add("v1" to "Sixty looked good on $shortName that day.")
                        20 -> add("v1" to "Twenty was worth a proper page, $shortName.")
                        10, 30 -> add("v1" to "Level $newLv earned its own page for $shortName.")
                        else -> add("v1" to "I still remember that trip to level $newLv.")
                    }
                    if (hero.level > newLv) {
                        add("v2" to "Level $newLv feels like a few campfires ago for $shortName.")
                    }
                } else {
                    add(
                        "v1" to when (age) {
                            EventAgeBucket.LONG_AGO -> "Still remember $shortName crossing level $newLv."
                            EventAgeBucket.WHILE_BACK -> "Remember $shortName climbing from $oldLv to $newLv?"
                            EventAgeBucket.RECENT -> "Level $newLv settled in nicely for $shortName."
                        }
                    )
                }
            }
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.level.${mem.id}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = mem.id,
                    observedAtEpochMs = mem.observedAtEpochMs,
                    priorityWeight = if (isMilestone) 3 else 2,
                    eventKey = "mem:${mem.id}",
                    isResurfacing = age == EventAgeBucket.LONG_AGO
                )
            }
        }

        // 3. Verified level climb since Maru first met this character (never fabricated from level 1!)
        val baseline = ctx.baseline?.takeIf {
            it.characterId == hero.id || it.characterKey == charKey
        }
        val hasVerifiedLevelClimb = baseline != null && baseline.firstSeenLevel > 0 && hero.level >= baseline.firstSeenLevel + 2
        if (hasVerifiedLevelClimb && baseline != null) {
            val startLv = baseline.firstSeenLevel
            val linkedLatestLevelMem = levelMemories.firstOrNull()?.id
            val idea = "${MEMORY_IDEA_PREFIX}climb.$charKey"
            val variants = buildList {
                val isLongWay = hero.level - startLv >= LONG_WAY_LEVELS
                add(
                    "v1" to if (isLongWay) {
                        "$shortName has come a long way since level $startLv."
                    } else {
                        "$shortName was level $startLv on my first page."
                    }
                )
                when {
                    isMaxLevel ->
                        add("v2" to "Level $startLv to 60. I have the first page and the last one. The middle was all you.")
                    approaching60 ->
                        add("v2" to "From level $startLv to ${hero.level}—sixty is right around the bend.")
                    else ->
                        add("v2" to "Level $startLv to ${hero.level}. I've used up a fair bit of pencil on you.")
                }
                if (isMultiDayReturn) {
                    add(
                        "v3" to if (isLongWay) {
                            "Welcome back by the embers. $shortName has come a long way since level $startLv."
                        } else {
                            "Welcome back by the embers. $shortName was level $startLv on my first page."
                        }
                    )
                }
            }
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.climb.$charKey.$startLv.${hero.level}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = linkedLatestLevelMem,
                    observedAtEpochMs = baseline.firstSeenEpochMs,
                    priorityWeight = 2,
                    eventKey = "climb:$charKey"
                )
            }
        }

        // 4. Profession milestones and observed gains (strictly witnessed memories)
        val profMemories = heroMemories.filter {
            (it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                !it.professionName.isNullOrBlank()
        }
        profMemories.groupBy { it.professionName!!.lowercase(Locale.ROOT) }.values.forEach { group ->
            val best = group.firstOrNull { (it.newSkill ?: 0) >= 300 }
                ?: group.firstOrNull { it.isMilestoneCrossing }
                ?: group.first()
            val prof = best.professionName ?: return@forEach
            val newSkill = best.newSkill
            val isMastered = (newSkill ?: 0) >= 300
            val idea = "${MEMORY_IDEA_PREFIX}prof.${prof.lowercase(Locale.ROOT)}"
            val variants = buildList {
                if (isMastered) {
                    add("v1" to "I still remember when $shortName mastered $prof.")
                    add("v2" to "300 $prof. $shortName does finish things. Occasionally.")
                } else {
                    add("v1" to "I could find that $prof page by smell.")
                    if (newSkill != null && best.isMilestoneCrossing) {
                        add("v2" to "Still remember $shortName crossing $prof $newSkill.")
                    } else if (newSkill != null) {
                        val before = best.oldSkill?.takeIf { it < newSkill }
                        add(
                            "v2" to if (before != null) {
                                "$prof went from $before to $newSkill in my notes. I supervised."
                            } else {
                                "$prof was at $newSkill when I noted it."
                            }
                        )
                    }
                }
            }
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.prof.${best.id}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = best.id,
                    observedAtEpochMs = best.observedAtEpochMs,
                    priorityWeight = if (isMastered || best.isMilestoneCrossing) 3 else 2,
                    eventKey = "mem:${best.id}"
                )
            }
        }

        // 5. Observed keepsakes (STRICTLY !isBaselineSighting — never treat a baseline sighting as witnessed!)
        observedKeepsakes.sortedByDescending { it.earnedAtEpochMs }.take(4).forEach { ks ->
            val idea = keepsakeIdeaGroup(ks)
            val ksEventKey = "ks:${ks.id}"
            val text = when {
                ks.kind == HearthKeepsakeKind.LEVEL_40_BRIDLE ->
                    "I still remember that trip to level 40."
                ks.kind == HearthKeepsakeKind.LEVEL_20_SATCHEL ->
                    "Remember packing $shortName's satchel at level 20?"
                ks.kind == HearthKeepsakeKind.LEVEL_10_SIGNPOST ->
                    "Still fond of that level 10 signpost for $shortName."
                ks.kind == HearthKeepsakeKind.LEVEL_30_LANTERN ->
                    "That level 30 lantern still gives the hearth a nice glow."
                ks.kind == HearthKeepsakeKind.LEVEL_60_CREST && isMultiDayReturn ->
                    "Good to see you back—that level 60 crest still gleams on the mantel."
                ks.kind == HearthKeepsakeKind.LEVEL_60_CREST ->
                    "That level 60 crest is still up there. I look at it when you're out."
                ks.kind == HearthKeepsakeKind.EPIC_GEAR_TOME ->
                    "Still remember the first purple relic we saw $shortName equip."
                ks.kind == HearthKeepsakeKind.COFFERS_100G ||
                    ks.kind == HearthKeepsakeKind.COFFERS_500G ||
                    ks.kind == HearthKeepsakeKind.COFFERS_1000G ->
                    "Still remember filling that ${ks.title.lowercase(Locale.ROOT)} together."
                ks.professionName != null ->
                    "That ${ks.professionName} keepsake still looks right at home here."
                else ->
                    "I moved the ${ks.title.lowercase(Locale.ROOT)}. Then I moved it back."
            }
            result += MemoryCandidate(
                lineId = "mem.keepsake.${ks.id}",
                ideaGroup = idea,
                text = text,
                linkedKeepsakeId = ks.id,
                observedAtEpochMs = ks.earnedAtEpochMs,
                priorityWeight = 2,
                eventKey = ksEventKey
            )
            // Occasional understated Shiba observation tied to the same real keepsake & ideaGroup
            val shibaText = if (ks.professionName != null) {
                "Left the ${ks.professionName} keepsake alone. You're welcome."
            } else {
                "Napped near that ${ks.title.lowercase(Locale.ROOT)} earlier. Looked important."
            }
            result += MemoryCandidate(
                lineId = "mem.keepsake.${ks.id}.shiba",
                ideaGroup = idea,
                text = shibaText,
                linkedKeepsakeId = ks.id,
                observedAtEpochMs = ks.earnedAtEpochMs,
                priorityWeight = 1,
                eventKey = ksEventKey
            )
        }

        // 6. Collection warmth when Maru has genuinely witnessed multiple keepsakes together
        if (observedKeepsakes.size >= 3) {
            val newestObserved = observedKeepsakes.maxByOrNull { it.earnedAtEpochMs }
            val idea = "${MEMORY_IDEA_PREFIX}collection.$charKey"
            val variants = listOf(
                "v1" to "That mantel's getting full. I'm not dusting it.",
                "v2" to "${observedKeepsakes.size} keepsakes up there. I know which one squeaks."
            )
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.collection.$charKey.${observedKeepsakes.size}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedKeepsakeId = newestObserved?.id,
                    observedAtEpochMs = newestObserved?.earnedAtEpochMs ?: 0L,
                    priorityWeight = 1,
                    eventKey = "collection:$charKey"
                )
            }
        }

        // 7. Past-to-present connections (strictly gated on real witnessed history!)
        val hasVerifiedHistory = heroMemories.isNotEmpty() || observedKeepsakes.isNotEmpty() || hasVerifiedLevelClimb
        val earliestMem = heroMemories.minByOrNull { it.observedAtEpochMs }
        val earliestGearTriple = namedGearMemories.minByOrNull { it.first.observedAtEpochMs }
        val earliestAnchorLabel = earliestGearTriple?.third
            ?: earliestMem?.let { memoryShortLabel(it, ctx.marketItems) }

        if (hasVerifiedHistory && approaching60) {
            val idea = "${MEMORY_IDEA_PREFIX}horizon.60.$charKey"
            val eventKey = "horizon:60:$charKey"
            val anchorMem = earliestGearTriple?.first ?: earliestMem
            val anchorKs = observedKeepsakes.maxByOrNull { it.earnedAtEpochMs }
            // Levels seen gained after the earliest gear page; an old item alone doesn't show any distance.
            val levelsSinceEarliestGear = earliestGearTriple?.first?.observedAtEpochMs?.let { since ->
                levelMemories.filter { it.observedAtEpochMs > since }.mapNotNull { it.oldLevel }.minOrNull()
                    ?.let { hero.level - it }
            } ?: 0
            val text = when {
                earliestGearTriple != null && levelsSinceEarliestGear >= LONG_WAY_LEVELS ->
                    "Hard to believe we've come this far since ${earliestGearTriple.third}—sixty is right around the bend."
                earliestGearTriple != null ->
                    "${earliestGearTriple.third} is still in my book, $shortName—sixty is right around the bend."
                earliestMem != null ->
                    "Almost sixty, $shortName. I'm sharpening a pencil for the big page."
                else ->
                    "Almost sixty, $shortName. Making room on the mantel for a crest."
            }
            result += MemoryCandidate(
                lineId = "mem.horizon.60.$charKey.v1",
                ideaGroup = idea,
                text = text,
                linkedMemoryId = anchorMem?.id,
                linkedKeepsakeId = if (anchorMem == null) anchorKs?.id else null,
                observedAtEpochMs = anchorMem?.observedAtEpochMs ?: anchorKs?.earnedAtEpochMs ?: 0L,
                priorityWeight = 2,
                eventKey = eventKey,
                isResurfacing = true
            )
        }

        if (hasVerifiedHistory && isMaxLevel && earliestAnchorLabel != null && earliestMem != null) {
            val idea = "${MEMORY_IDEA_PREFIX}retro.60.$charKey"
            val eventKey = "retro:60:$charKey"
            val variants = listOf(
                "v1" to "From $earliestAnchorLabel all the way to sixty—I'm glad I kept the early pages.",
                "v2" to "Sixty suits $shortName. Every now and then I flip back to $earliestAnchorLabel."
            )
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.retro.60.$charKey.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = earliestMem.id,
                    observedAtEpochMs = earliestMem.observedAtEpochMs,
                    priorityWeight = 2,
                    eventKey = eventKey,
                    isResurfacing = true
                )
            }
        }

        // 8. Resurfacing an older saved page on returns after an absence (zero guilt!)
        if (isReturningAfterGap && heroMemories.isNotEmpty()) {
            val resurfaced = heroMemories
                .sortedBy { it.observedAtEpochMs }
                .firstOrNull { resolveAgeBucket(it.observedAtEpochMs, nowMs) == EventAgeBucket.LONG_AGO }
                ?: heroMemories
                    .sortedBy { it.observedAtEpochMs }
                    .firstOrNull { resolveAgeBucket(it.observedAtEpochMs, nowMs) == EventAgeBucket.WHILE_BACK }
                ?: earliestMem
            if (resurfaced != null) {
                val label = memoryShortLabel(resurfaced, ctx.marketItems)
                val idea = "${MEMORY_IDEA_PREFIX}return_page.${resurfaced.id}"
                val eventKey = "mem:${resurfaced.id}"
                result += MemoryCandidate(
                    lineId = "mem.return_page.${resurfaced.id}.v1",
                    ideaGroup = idea,
                    text = "I found an older page in the Sketchbook while you were away.",
                    linkedMemoryId = resurfaced.id,
                    observedAtEpochMs = resurfaced.observedAtEpochMs,
                    priorityWeight = 3,
                    eventKey = eventKey,
                    isResurfacing = true
                )
                if (isMultiDayReturn && label != null) {
                    val returnText = if (isLongAbsence) {
                        "Been leafing through older pages while you were away. $label was worth stopping at."
                    } else {
                        "Ah, there you are. I've kept your spot warm—was just looking back at $shortName's $label."
                    }
                    result += MemoryCandidate(
                        lineId = "mem.return_page.${resurfaced.id}.v2",
                        ideaGroup = idea,
                        text = returnText,
                        linkedMemoryId = resurfaced.id,
                        observedAtEpochMs = resurfaced.observedAtEpochMs,
                        priorityWeight = 3,
                        eventKey = eventKey,
                        isResurfacing = true
                    )
                }
            }
        }

        // 9. Quiet Sketchbook habit reflection (only when hero has >= 2 saved memories so single-memory heroes stay on-topic)
        if (heroMemories.size >= 2 && earliestMem != null) {
            result += MemoryCandidate(
                lineId = "mem.sketchbook_habit.${earliestMem.id}.v1",
                ideaGroup = "${MEMORY_IDEA_PREFIX}sketchbook_habit.$charKey",
                text = "Kept $shortName's Sketchbook flat by the fire—the older pages stay crisp that way.",
                linkedMemoryId = earliestMem.id,
                observedAtEpochMs = earliestMem.observedAtEpochMs,
                priorityWeight = 1,
                eventKey = "mem:${earliestMem.id}"
            )
        }

        // 10. Optional shared Hearth keepsake note (strictly neutral Hearth-wide wording, never attributed to hero.name)
        if (hasVerifiedHistory) {
            val sharedKs = ctx.hearthKeepsakes
                .filter { it.isSharedHearthOwner && !it.isBaselineSighting && it.earnedAtEpochMs > 0L }
                .maxByOrNull { it.earnedAtEpochMs }
            if (sharedKs != null) {
                result += MemoryCandidate(
                    lineId = "mem.shared_keepsake.${sharedKs.id}",
                    ideaGroup = "${MEMORY_IDEA_PREFIX}shared.${sharedKs.kind.name.lowercase(Locale.ROOT)}",
                    text = "Shared Hearth mantel's holding up nicely—still got that ${sharedKs.title.lowercase(Locale.ROOT)}.",
                    linkedKeepsakeId = sharedKs.id,
                    observedAtEpochMs = sharedKs.earnedAtEpochMs,
                    priorityWeight = 1,
                    eventKey = "ks:${sharedKs.id}"
                )
            }
        }

        return result
    }

    private fun milestoneLevelIdeaGroup(level: Int): String =
        "${MEMORY_IDEA_PREFIX}milestone.level.$level"

    private fun keepsakeIdeaGroup(ks: HearthKeepsakeRecord): String = when (ks.kind) {
        HearthKeepsakeKind.LEVEL_10_SIGNPOST -> milestoneLevelIdeaGroup(10)
        HearthKeepsakeKind.LEVEL_20_SATCHEL -> milestoneLevelIdeaGroup(20)
        HearthKeepsakeKind.LEVEL_30_LANTERN -> milestoneLevelIdeaGroup(30)
        HearthKeepsakeKind.LEVEL_40_BRIDLE -> milestoneLevelIdeaGroup(40)
        HearthKeepsakeKind.LEVEL_50_ASTROLABE -> milestoneLevelIdeaGroup(50)
        HearthKeepsakeKind.LEVEL_55_PENNANT -> milestoneLevelIdeaGroup(55)
        HearthKeepsakeKind.LEVEL_60_CREST -> milestoneLevelIdeaGroup(60)
        else -> if (!ks.professionName.isNullOrBlank() && ks.kind.name.endsWith("_300")) {
            "${MEMORY_IDEA_PREFIX}prof.${ks.professionName.lowercase(Locale.ROOT)}"
        } else {
            "${MEMORY_IDEA_PREFIX}keepsake.${ks.kind.name.lowercase(Locale.ROOT)}"
        }
    }

    private fun findRecentMultiGearCluster(
        namedGearMemories: List<Triple<SketchbookMemoryRecord, com.example.domain.EquippedSlotItem, String>>
    ): List<Triple<SketchbookMemoryRecord, com.example.domain.EquippedSlotItem, String>>? {
        if (namedGearMemories.size < 2) return null
        for (i in namedGearMemories.indices) {
            val headTs = namedGearMemories[i].first.observedAtEpochMs
            val cluster = mutableListOf<Triple<SketchbookMemoryRecord, com.example.domain.EquippedSlotItem, String>>()
            val seenSwaps = hashSetOf<String>()
            for (j in i until namedGearMemories.size) {
                val entry = namedGearMemories[j]
                if (headTs - entry.first.observedAtEpochMs > MULTI_GEAR_WINDOW_MS) break
                val swapSig = "${entry.second.slot.name}|${entry.second.itemId}"
                if (seenSwaps.add(swapSig)) {
                    cluster += entry
                }
            }
            if (cluster.size >= 2) {
                return cluster
            }
        }
        return null
    }

    private fun pickCandidate(
        candidates: List<MemoryCandidate>,
        memory: MaruGreetingMemory,
        seed: String,
        preferResurfacing: Boolean = false
    ): MemoryCandidate? {
        if (candidates.isEmpty()) return null
        val recentLines = memory.recentLineIds.toSet()
        val spacedIdeas = memory.recentIdeaGroups.takeLast(MEMORY_IDEA_COOLDOWN_WINDOW).toSet()
        val lastIdea = memory.recentIdeaGroups.lastOrNull()
        val spacedEvents = memory.recentEventKeys.takeLast(MEMORY_EVENT_COOLDOWN_WINDOW).toSet()
        val lastEvent = memory.recentEventKeys.lastOrNull()

        fun eventKeysFor(cand: MemoryCandidate): Sequence<String> = sequence {
            cand.eventKey?.takeIf { it.isNotBlank() }?.let { yield(it) }
            cand.linkedMemoryId?.takeIf { it.isNotBlank() }?.let { yield("mem:$it") }
            cand.linkedKeepsakeId?.takeIf { it.isNotBlank() }?.let { yield("ks:$it") }
        }

        fun eventAllowed(cand: MemoryCandidate, blocked: Set<String>): Boolean =
            eventKeysFor(cand).none { it in blocked }

        fun eventNotLast(cand: MemoryCandidate): Boolean =
            lastEvent == null || eventKeysFor(cand).none { it == lastEvent }

        // Tier 1: Unseen line, idea outside cooldown window, AND underlying event outside cooldown window
        val tier1 = candidates.filter {
            it.lineId !in recentLines &&
                it.ideaGroup !in spacedIdeas &&
                eventAllowed(it, spacedEvents)
        }
        if (tier1.isNotEmpty()) {
            // Gently prefer resurfaced/older-page memories on meaningful returns or late-journey visits.
            val resurfacedTier1 = if (preferResurfacing) tier1.filter { it.isResurfacing } else emptyList()
            val pickPool = if (resurfacedTier1.isNotEmpty()) resurfacedTier1 else tier1
            return deterministicPick(pickPool, seed)
        }

        // Tier 2: Unseen line, different idea AND different underlying event from immediately previous spoken memory
        val tier2 = candidates.filter {
            it.lineId !in recentLines &&
                it.ideaGroup != lastIdea &&
                eventNotLast(it)
        }
        if (tier2.isNotEmpty()) {
            return deterministicPick(tier2, seed)
        }

        // Tier 3: Least-recently-used line with different idea AND different underlying event from last spoken memory
        val tier3 = candidates
            .filter { it.ideaGroup != lastIdea && eventNotLast(it) }
            .sortedWith(
                compareBy<MemoryCandidate> { memory.lastShownEpochByLineId[it.lineId] ?: 0L }
                    .thenByDescending { it.priorityWeight }
                    .thenBy { it.lineId }
            )
        if (tier3.isNotEmpty()) {
            val oldestTs = memory.lastShownEpochByLineId[tier3.first().lineId] ?: 0L
            val oldestTie = tier3.filter { (memory.lastShownEpochByLineId[it.lineId] ?: 0L) == oldestTs }
            return deterministicPick(oldestTie, seed)
        }

        // If only a single underlying memory event exists and it was just discussed, stay quiet instead of rewording it.
        return null
    }

    private fun deterministicPick(candidates: List<MemoryCandidate>, seed: String): MemoryCandidate {
        if (candidates.size == 1) return candidates.first()
        val ordered = candidates.sortedBy { it.lineId }
        val hash = seed.hashCode() and 0x7fffffff
        return ordered[hash % ordered.size]
    }

    private fun isWandMemory(mem: SketchbookMemoryRecord, hero: ForeverCharacter): Boolean {
        val incoming = mem.incomingItem ?: return false
        if (incoming.slot != GearSlot.RANGED) return false
        return hero.wowClass in WAND_CLASSES ||
            incoming.name.contains("wand", ignoreCase = true) ||
            mem.headline.contains("wand", ignoreCase = true)
    }

    private fun resolveAbsenceBucket(visitGapMs: Long): AbsenceBucket = when {
        visitGapMs >= LONG_ABSENCE_VISIT_GAP_MS -> AbsenceBucket.LONG_ABSENCE
        visitGapMs >= MULTI_DAY_VISIT_GAP_MS -> AbsenceBucket.MULTI_DAY
        visitGapMs >= LONG_VISIT_GAP_MS -> AbsenceBucket.OVERNIGHT
        else -> AbsenceBucket.NONE
    }

    private fun resolveAgeBucket(observedAtMs: Long, nowMs: Long): EventAgeBucket {
        if (observedAtMs <= 0L || nowMs <= observedAtMs) return EventAgeBucket.RECENT
        val ageMs = nowMs - observedAtMs
        return when {
            ageMs >= OLDER_MEMORY_WINDOW_MS -> EventAgeBucket.LONG_AGO
            ageMs >= RECENT_MEMORY_WINDOW_MS -> EventAgeBucket.WHILE_BACK
            else -> EventAgeBucket.RECENT
        }
    }

    /**
     * Computes verified tenure strictly from earlier saved observations for [replacementMem].
     * Never infers continuous ownership before the earliest verified observation or from an
     * isolated single swap snapshot.
     */
    internal fun analyzeEquipmentTenure(
        replacementMem: SketchbookMemoryRecord,
        outgoingItem: EquippedSlotItem,
        heroMemories: List<SketchbookMemoryRecord>
    ): EquipmentTenure {
        val slotGroup = matchingSlotsFor(outgoingItem.slot)
        val earlierGear = heroMemories
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.observedAtEpochMs < replacementMem.observedAtEpochMs }
            .filterNot(NonMilestoneUtilityItems::isUtilitySwap)
            .sortedBy { it.observedAtEpochMs }

        var firstSeenMs: Long? = null
        var priorObsCount = 0
        for (earlier in earlierGear) {
            val eIn = earlier.incomingItem
            val eOut = earlier.outgoingItem
            val equippedOutgoing = eIn != null && eIn.slot in slotGroup && itemsMatch(eIn, outgoingItem)
            val replacedOutgoing = (eOut != null && eOut.slot in slotGroup && itemsMatch(eOut, outgoingItem)) ||
                (!EquipmentTenureRules.hasEqualSlots(outgoingItem.slot) &&
                    eIn != null && eIn.slot == outgoingItem.slot && !itemsMatch(eIn, outgoingItem))

            if (equippedOutgoing && firstSeenMs == null) {
                firstSeenMs = earlier.observedAtEpochMs
                priorObsCount = 1
            } else if (firstSeenMs != null) {
                if (replacedOutgoing) {
                    // Restart tracking from any subsequent verified re-equip; never invent continuous span across gaps.
                    firstSeenMs = null
                    priorObsCount = 0
                } else {
                    priorObsCount++
                }
            }
        }

        val verifiedStartMs = firstSeenMs ?: return EquipmentTenure(null, 0L, 0, 0, 0)
        val spanMs = (replacementMem.observedAtEpochMs - verifiedStartMs).coerceAtLeast(0L)

        val levelMemsInSpan = heroMemories.filter {
            it.kind == SketchbookMemoryKind.LEVEL_UP &&
                it.observedAtEpochMs > verifiedStartMs &&
                it.observedAtEpochMs <= replacementMem.observedAtEpochMs &&
                (it.newLevel ?: 0) > (it.oldLevel ?: 0)
        }
        val levelsGained = if (levelMemsInSpan.isNotEmpty()) {
            val minOld = levelMemsInSpan.mapNotNull { it.oldLevel }.minOrNull()
            val maxNew = levelMemsInSpan.mapNotNull { it.newLevel }.maxOrNull()
            if (minOld != null && maxNew != null) {
                (maxNew - minOld).coerceAtLeast(0)
            } else {
                0
            }
        } else {
            0
        }

        val professionsGained = heroMemories
            .filter {
                (it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                    it.observedAtEpochMs > verifiedStartMs &&
                    it.observedAtEpochMs <= replacementMem.observedAtEpochMs &&
                    !it.professionName.isNullOrBlank()
            }
            .map { it.professionName!!.lowercase(Locale.ROOT) }
            .distinct()
            .size

        return EquipmentTenure(
            firstSeenMs = verifiedStartMs,
            spanMs = spanMs,
            priorObservationCount = priorObsCount,
            levelsGainedDuring = levelsGained,
            professionsGainedDuring = professionsGained
        )
    }

    private fun longServingReplacementText(
        slot: GearSlot,
        outgoingName: String,
        incomingName: String,
        shortName: String,
        tenure: EquipmentTenure
    ): String {
        val lower = outgoingName.lowercase(Locale.ROOT)
        val isAxeOrMeleeWeapon = slot == GearSlot.MAIN_HAND || slot == GearSlot.OFF_HAND ||
            lower.contains("axe") || lower.contains("sword") || lower.contains("mace") ||
            lower.contains("blade") || lower.contains("hammer") || lower.contains("dagger") ||
            lower.contains("halberd") || lower.contains("reaper") || lower.contains("cleaver")
        return when {
            slot == GearSlot.FEET ->
                "Those $outgoingName appeared in quite a few of my sketches."
            isAxeOrMeleeWeapon && tenure.levelsGainedDuring >= 5 ->
                "$outgoingName stayed in $shortName's sketches through quite a few levels before $incomingName."
            isAxeOrMeleeWeapon ->
                "I was getting rather good at drawing that old $outgoingName."
            slot == GearSlot.BACK ->
                "$outgoingName hung in quite a few sketches before $incomingName."
            slot == GearSlot.FINGER1 || slot == GearSlot.FINGER2 ||
                slot == GearSlot.TRINKET1 || slot == GearSlot.TRINKET2 ||
                slot == GearSlot.NECK ->
                "I'd almost memorized every scratch on $outgoingName before $incomingName."
            tenure.levelsGainedDuring >= 5 ->
                "$outgoingName stayed in my sketches through quite a few levels before $incomingName."
            else ->
                "$outgoingName made it into plenty of sketches before $incomingName."
        }
    }

    private fun memoryShortLabel(
        mem: SketchbookMemoryRecord,
        marketItems: Map<Int, com.example.domain.MarketItemSnapshot>
    ): String? = when (mem.kind) {
        SketchbookMemoryKind.GEAR_CHANGE -> mem.incomingItem
            ?.let { ItemDisplayResolver.displayName(it, marketItems) }
            ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
        SketchbookMemoryKind.LEVEL_UP -> mem.newLevel?.let { "level $it" }
        SketchbookMemoryKind.PROFESSION_MILESTONE, SketchbookMemoryKind.PROFESSION_GAIN ->
            mem.professionName?.takeIf { it.isNotBlank() }?.let { prof ->
                if ((mem.newSkill ?: 0) >= 300) "$prof mastery" else prof
            }
        SketchbookMemoryKind.BANK_INSIGHT, SketchbookMemoryKind.FRIEND_PAIRED ->
            mem.headline.takeIf { it.isNotBlank() }
    }

    /**
     * Returns true ONLY when the latest trustworthy equipment snapshot on [hero] confirms that
     * [memory.incomingItem] is still equipped in a matching slot AND no newer [SketchbookMemoryKind.GEAR_CHANGE]
     * record for this character replaced it without a subsequent re-equip.
     * Returns false for replaced items, empty/uncertain snapshots, or missing item identity.
     */
    internal fun isItemVerifiedCurrentlyEquipped(
        hero: ForeverCharacter,
        memory: SketchbookMemoryRecord,
        heroGearMemories: List<SketchbookMemoryRecord>
    ): Boolean {
        val incoming = memory.incomingItem ?: return false
        val hasTrustworthyIncomingId = incoming.itemId > 0
        val normalizedIncomingName = incoming.name.trim().lowercase(Locale.ROOT)
        if (!hasTrustworthyIncomingId && normalizedIncomingName.isBlank()) return false

        val trustworthyEquipped = hero.equippedItems.filter { it.itemId > 0 || it.name.isNotBlank() }
        if (trustworthyEquipped.isEmpty()) return false

        val candidateSlots = matchingSlotsFor(incoming.slot)
        val currentlyInSlot = trustworthyEquipped.any { equipped ->
            equipped.slot in candidateSlots && itemsMatch(equipped, incoming)
        }
        if (!currentlyInSlot) return false

        val newerGear = heroGearMemories
            .filter { it.kind == SketchbookMemoryKind.GEAR_CHANGE && it.observedAtEpochMs > memory.observedAtEpochMs }
            .sortedBy { it.observedAtEpochMs }
        var replaced = false
        for (later in newerGear) {
            val laterIn = later.incomingItem
            val laterOut = later.outgoingItem
            if (laterIn != null && laterIn.slot in candidateSlots && itemsMatch(laterIn, incoming)) {
                replaced = false
            } else if (laterOut != null && laterOut.slot in candidateSlots && itemsMatch(laterOut, incoming)) {
                replaced = true
            } else if (
                !EquipmentTenureRules.hasEqualSlots(incoming.slot) &&
                laterIn != null &&
                laterIn.slot == incoming.slot &&
                !itemsMatch(laterIn, incoming)
            ) {
                replaced = true
            }
        }
        return !replaced
    }

    private fun matchingSlotsFor(slot: GearSlot): Set<GearSlot> = EquipmentTenureRules.slotFamily(slot)

    private fun itemsMatch(a: EquippedSlotItem, b: EquippedSlotItem): Boolean {
        if (a.itemId > 0 && b.itemId > 0) return a.itemId == b.itemId
        val nameA = a.name.trim().lowercase(Locale.ROOT)
        val nameB = b.name.trim().lowercase(Locale.ROOT)
        return nameA.isNotBlank() && nameA == nameB
    }

    private fun firstWordName(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "Hero" } }
}
