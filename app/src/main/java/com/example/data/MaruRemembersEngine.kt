package com.example.data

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
    private const val RECENT_MEMORY_WINDOW_MS: Long = 3L * ONE_DAY_MS
    private const val OLDER_MEMORY_WINDOW_MS: Long = 14L * ONE_DAY_MS
    private const val LONG_VISIT_GAP_MS: Long = 18L * ONE_HOUR_MS
    private const val MEMORY_IDEA_PREFIX = "memory."
    private const val MEMORY_IDEA_COOLDOWN_WINDOW = 6

    private val WAND_CLASSES = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)
    private val MILESTONE_LEVELS = setOf(10, 20, 30, 40, 50, 55, 60)

    internal data class MemoryCandidate(
        val lineId: String,
        val ideaGroup: String,
        val text: String,
        val linkedMemoryId: String? = null,
        val linkedKeepsakeId: String? = null,
        val observedAtEpochMs: Long = 0L,
        val priorityWeight: Int = 0
    )

    private enum class EventAgeBucket {
        RECENT,
        WHILE_BACK,
        LONG_AGO
    }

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

        val candidates = buildCandidates(ctx, hero)
        if (candidates.isEmpty()) return null

        if (!forceMemoryCadence && !shouldReminisceThisVisit(ctx)) {
            return null
        }

        val picked = pickCandidate(candidates, ctx.memory, ctx.visitSeed) ?: return null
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

    internal fun shouldReminisceThisVisit(ctx: MaruGreetingContext): Boolean {
        val visitGapMs = ctx.previousVisitEpochMs
            ?.takeIf { it > 0L && ctx.nowMs > it }
            ?.let { ctx.nowMs - it }
            ?: 0L
        val hash = (ctx.visitSeed.hashCode() and 0x7fffffff) % 100
        // Slightly warmer nostalgia odds when returning after an evening/day away (~55%),
        // otherwise ~40% of eligible non-consecutive quiet visits.
        val threshold = if (visitGapMs >= LONG_VISIT_GAP_MS) 55 else 40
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
        val isReturningAfterGap = visitGapMs >= LONG_VISIT_GAP_MS
        val approaching60 = hero.level in 55..59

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
        gearMemories.take(10).forEach { mem ->
            val incoming = mem.incomingItem ?: return@forEach
            val incomingName = ItemDisplayResolver.displayName(incoming, ctx.marketItems)
                .takeIf { it.isNotBlank() && !it.startsWith("Item #") }
                ?: return@forEach
            val outgoingName = mem.outgoingItem
                ?.let { ItemDisplayResolver.displayName(it, ctx.marketItems) }
                ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
            val age = resolveAgeBucket(mem.observedAtEpochMs, nowMs)
            val isWand = isWandMemory(mem, hero)
            val isFirstWand = isWand && mem.id == firstWandId
            val isWeapon = incoming.slot == GearSlot.MAIN_HAND || incoming.slot == GearSlot.OFF_HAND
            val isStaff = outgoingName?.contains("staff", ignoreCase = true) == true ||
                incomingName.contains("staff", ignoreCase = true)
            val isPositiveUpgrade = (mem.scoreDeltaPoints ?: 0.0) > 0.05

            when {
                isWand -> {
                    val idea = "${MEMORY_IDEA_PREFIX}wand.${mem.id}"
                    val variants = buildList {
                        if (isFirstWand && isPositiveUpgrade) {
                            add("v1" to "Remember $shortName's first wand upgrade?")
                        }
                        if (outgoingName != null) {
                            add("v2" to "That old $outgoingName earned its rest before $incomingName.")
                        }
                        add(
                            "v3" to when (age) {
                                EventAgeBucket.LONG_AGO -> "$incomingName has been a loyal wand for $shortName."
                                EventAgeBucket.WHILE_BACK -> "Remember picking up $incomingName for $shortName?"
                                EventAgeBucket.RECENT -> "$shortName's new $incomingName was a tidy swap."
                            }
                        )
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.wand.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = 3
                        )
                    }
                }

                isStaff && outgoingName != null -> {
                    val idea = "${MEMORY_IDEA_PREFIX}staff.${mem.id}"
                    val variants = listOf(
                        "v1" to "That old $outgoingName served us well.",
                        "v2" to when (age) {
                            EventAgeBucket.LONG_AGO -> "$shortName traded $outgoingName for $incomingName a while back—good call."
                            else -> "Remember swapping $outgoingName for $incomingName?"
                        }
                    )
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.staff.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = 2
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
                            "v2" to when (age) {
                                EventAgeBucket.LONG_AGO -> "$incomingName has seen plenty of road with $shortName."
                                else -> "Still fond of that swap to $incomingName."
                            }
                        )
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.weapon.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = 2
                        )
                    }
                }

                else -> {
                    val idea = "${MEMORY_IDEA_PREFIX}gear.${mem.id}"
                    val slotName = incoming.slot.label.lowercase(Locale.ROOT)
                    val variants = buildList {
                        if (outgoingName != null && isPositiveUpgrade) {
                            add("v1" to "Swapping $outgoingName for $incomingName was a nice find.")
                        }
                        add(
                            "v2" to when {
                                isReturningAfterGap -> "Good to see $shortName still carrying $incomingName."
                                age == EventAgeBucket.LONG_AGO -> "$incomingName has held down that $slotName slot nicely."
                                else -> "Remember when $shortName picked up $incomingName?"
                            }
                        )
                    }
                    variants.forEach { (suffix, text) ->
                        result += MemoryCandidate(
                            lineId = "mem.gear.${mem.id}.$suffix",
                            ideaGroup = idea,
                            text = text,
                            linkedMemoryId = mem.id,
                            observedAtEpochMs = mem.observedAtEpochMs,
                            priorityWeight = 1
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
            val idea = "${MEMORY_IDEA_PREFIX}level.${mem.id}"
            val variants = buildList {
                if (isMilestone) {
                    add("v1" to "I still remember that trip to level $newLv.")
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
                    priorityWeight = if (isMilestone) 3 else 2
                )
            }
        }

        // 3. Verified level climb since Maru first met this character (never fabricated from level 1!)
        val baseline = ctx.baseline?.takeIf {
            it.characterId == hero.id || it.characterKey == charKey
        }
        if (baseline != null && baseline.firstSeenLevel > 0 && hero.level >= baseline.firstSeenLevel + 2) {
            val startLv = baseline.firstSeenLevel
            val linkedLatestLevelMem = levelMemories.firstOrNull()?.id
            val idea = "${MEMORY_IDEA_PREFIX}climb.$charKey"
            val variants = buildList {
                add("v1" to "$shortName has come a long way since level $startLv.")
                if (approaching60) {
                    add("v2" to "From level $startLv to ${hero.level}—sixty is right around the bend.")
                } else {
                    add("v2" to "Level $startLv to ${hero.level} together. Not a bad trail.")
                }
            }
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.climb.$charKey.$startLv.${hero.level}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = linkedLatestLevelMem,
                    observedAtEpochMs = baseline.firstSeenEpochMs,
                    priorityWeight = 2
                )
            }
        }

        // 4. Profession milestones and observed gains (strictly witnessed memories)
        val profMemories = heroMemories.filter {
            (it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE || it.kind == SketchbookMemoryKind.PROFESSION_GAIN) &&
                !it.professionName.isNullOrBlank()
        }
        profMemories.groupBy { it.professionName!!.lowercase(Locale.ROOT) }.values.forEach { group ->
            val best = group.firstOrNull { it.isMilestoneCrossing } ?: group.first()
            val prof = best.professionName ?: return@forEach
            val newSkill = best.newSkill
            val idea = "${MEMORY_IDEA_PREFIX}prof.${prof.lowercase(Locale.ROOT)}"
            val variants = buildList {
                add("v1" to "$prof has been quite a journey.")
                if (newSkill != null && best.isMilestoneCrossing) {
                    add("v2" to "Still remember $shortName crossing $prof $newSkill.")
                } else if (newSkill != null) {
                    add("v2" to "$shortName's $prof bench has come along nicely since ${best.oldSkill ?: newSkill}.")
                }
            }
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.prof.${best.id}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedMemoryId = best.id,
                    observedAtEpochMs = best.observedAtEpochMs,
                    priorityWeight = if (best.isMilestoneCrossing) 3 else 2
                )
            }
        }

        // 5. Observed keepsakes (STRICTLY !isBaselineSighting — never treat a baseline sighting as witnessed!)
        observedKeepsakes.sortedByDescending { it.earnedAtEpochMs }.take(4).forEach { ks ->
            val idea = "${MEMORY_IDEA_PREFIX}keepsake.${ks.kind.name.lowercase(Locale.ROOT)}"
            val text = when {
                ks.kind == HearthKeepsakeKind.LEVEL_40_BRIDLE ->
                    "I still remember that trip to level 40."
                ks.kind == HearthKeepsakeKind.LEVEL_20_SATCHEL ->
                    "Remember packing $shortName's satchel at level 20?"
                ks.kind == HearthKeepsakeKind.LEVEL_60_CREST ->
                    "Still proud of that level 60 crest on the mantel."
                ks.kind == HearthKeepsakeKind.EPIC_GEAR_TOME ->
                    "Still remember $shortName's first purple relic."
                ks.professionName != null ->
                    "That ${ks.professionName} keepsake still looks right at home here."
                else ->
                    "Still fond of the ${ks.title.lowercase(Locale.ROOT)} we earned."
            }
            result += MemoryCandidate(
                lineId = "mem.keepsake.${ks.id}",
                ideaGroup = idea,
                text = text,
                linkedKeepsakeId = ks.id,
                observedAtEpochMs = ks.earnedAtEpochMs,
                priorityWeight = 2
            )
        }

        // 6. Collection warmth when Maru has genuinely witnessed multiple keepsakes together
        if (observedKeepsakes.size >= 3) {
            val newestObserved = observedKeepsakes.maxByOrNull { it.earnedAtEpochMs }
            val idea = "${MEMORY_IDEA_PREFIX}collection.$charKey"
            val variants = listOf(
                "v1" to "We've collected quite a few treasures together.",
                "v2" to "Mantel's getting cozy with ${observedKeepsakes.size} keepsakes we earned together."
            )
            variants.forEach { (suffix, text) ->
                result += MemoryCandidate(
                    lineId = "mem.collection.$charKey.${observedKeepsakes.size}.$suffix",
                    ideaGroup = idea,
                    text = text,
                    linkedKeepsakeId = newestObserved?.id,
                    observedAtEpochMs = newestObserved?.earnedAtEpochMs ?: 0L,
                    priorityWeight = 1
                )
            }
        }

        return result
    }

    private fun pickCandidate(
        candidates: List<MemoryCandidate>,
        memory: MaruGreetingMemory,
        seed: String
    ): MemoryCandidate? {
        if (candidates.isEmpty()) return null
        val recentLines = memory.recentLineIds.toSet()
        val spacedIdeas = memory.recentIdeaGroups.takeLast(MEMORY_IDEA_COOLDOWN_WINDOW).toSet()
        val lastIdea = memory.recentIdeaGroups.lastOrNull()

        // Tier 1: Unseen line AND idea outside cooldown window
        val tier1 = candidates.filter { it.lineId !in recentLines && it.ideaGroup !in spacedIdeas }
        if (tier1.isNotEmpty()) {
            return deterministicPick(tier1, seed)
        }

        // Tier 2: Unseen line AND different idea from immediately previous spoken visit
        val tier2 = candidates.filter { it.lineId !in recentLines && it.ideaGroup != lastIdea }
        if (tier2.isNotEmpty()) {
            return deterministicPick(tier2, seed)
        }

        // Tier 3: Least-recently-used line with a different idea from immediately previous spoken visit
        val tier3 = candidates
            .filter { it.ideaGroup != lastIdea }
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

        // If only a single memory idea exists and it was just shown, avoid repeating it consecutively.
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

    private fun resolveAgeBucket(observedAtMs: Long, nowMs: Long): EventAgeBucket {
        if (observedAtMs <= 0L || nowMs <= observedAtMs) return EventAgeBucket.RECENT
        val ageMs = nowMs - observedAtMs
        return when {
            ageMs >= OLDER_MEMORY_WINDOW_MS -> EventAgeBucket.LONG_AGO
            ageMs >= RECENT_MEMORY_WINDOW_MS -> EventAgeBucket.WHILE_BACK
            else -> EventAgeBucket.RECENT
        }
    }

    private fun firstWordName(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "Hero" } }
}
