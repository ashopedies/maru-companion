package com.example.data

import androidx.compose.runtime.Immutable
import com.example.advisor.AskMaruIntent
import com.example.advisor.CompanionReflectionPrompt
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CraftGoldOpportunity
import com.example.domain.EquippedSlotItem
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WatchedItemStatus
import java.util.Locale

/**
 * Evidence provenance preserved across all Living Companion observations and memories.
 * Matches the honesty contract used by PersonalJourneySummary and GuildChronicle.
 */
enum class CompanionEvidenceKind {
    BASELINE_OBSERVED,
    CONFIRMED_PROGRESSION,
    DISCOVERED_LATER
}

enum class CompanionObservationKind {
    LEVEL_MILESTONE,
    LONG_SERVING_RETIRED,
    RECENT_GEAR_SWAP,
    GUILDMATE_PROGRESS,
    PROFESSION_MILESTONE,
    LONG_SERVING_ACTIVE,
    JOURNEY_MEMORY,
    KEEPSAKE_REFLECTION
}

enum class CompanionAmbientMood {
    QUIET_RESTING,
    ATTENTIVE,
    WARM_MILESTONE,
    SLEEPY_WAKE
}

enum class CompanionChoiceId {
    WHAT_NOTICED,
    REMEMBER_ANYTHING,
    WHAT_TODAY,
    TELL_ME_MORE,
    SHOW_PAGE,
    SHOW_KEEPSAKE,
    REFLECT_WITH_GEMINI
}

enum class CompanionReflectionTopic(
    val label: String,
    val intentHint: AskMaruIntent
) {
    MILESTONE("Milestone reflection", AskMaruIntent.PERSONAL_MEMORY),
    MEMORY_RECALL("Verified memory reflection", AskMaruIntent.PERSONAL_MEMORY),
    EQUIPMENT_FAREWELL("Equipment farewell", AskMaruIntent.PERSONAL_MEMORY),
    WHAT_TODAY("Today's focus reflection", AskMaruIntent.COMBINED),
    JOURNEY("Journey reflection", AskMaruIntent.PERSONAL_MEMORY)
}

@Immutable
data class LivingCompanionObservation(
    val id: String,
    val observationKey: String,
    val kind: CompanionObservationKind,
    val evidenceKind: CompanionEvidenceKind,
    val headline: String,
    val followUpDetail: String? = null,
    val priority: Int = 0,
    val linkedMemoryId: String? = null,
    val linkedKeepsakeId: String? = null,
    val linkedItemId: Int? = null,
    val linkedTenureKey: String? = null,
    val reflectionTopic: CompanionReflectionTopic = CompanionReflectionTopic.JOURNEY,
    /** The event this is about, shared with every other way Maru could bring it up. See [MaruEventKeys]. */
    val eventKey: String = observationKey,
    val presentationKind: MaruPresentationKind = MaruPresentationKind.CALLBACK,
    /** When the event was noted, or 0 for a standing fact. */
    val observedAtEpochMs: Long = 0L
)

@Immutable
data class CompanionInteractionChoice(
    val id: CompanionChoiceId,
    val label: String,
    val usesGemini: Boolean = false,
    val linkedMemoryId: String? = null,
    val linkedKeepsakeId: String? = null,
    val reflectionTopic: CompanionReflectionTopic? = null
)

sealed interface CompanionSuggestionAction {
    data class OpenItemSheet(val itemId: Int, val itemName: String) : CompanionSuggestionAction
    data object OpenGearTab : CompanionSuggestionAction
    data class OpenGoldSegment(val segment: MakeGoldSegment) : CompanionSuggestionAction
    data class OpenCraft(val recipeId: Int, val recipeName: String, val isTransmute: Boolean) : CompanionSuggestionAction
    data class OpenWatchItem(val itemId: Int?) : CompanionSuggestionAction
    data object OpenAttuneBreakdown : CompanionSuggestionAction
    data object OpenGuildTab : CompanionSuggestionAction
    data object OpenSketchbook : CompanionSuggestionAction
}

@Immutable
data class CompanionTodaySuggestion(
    val id: String,
    val title: String,
    val whyRelevant: String,
    val actionLabel: String,
    val action: CompanionSuggestionAction,
    val caveat: String? = null
)

@Immutable
data class CompanionSnapshot(
    val characterKey: String?,
    val unsolicitedObservation: LivingCompanionObservation?,
    val allObservations: List<LivingCompanionObservation>,
    val recallableMemories: List<LivingCompanionObservation>,
    val quietLine: String,
    val isQuietVisit: Boolean,
    val ambientMood: CompanionAmbientMood,
    val defaultChoices: List<CompanionInteractionChoice>,
    val todaySuggestions: List<CompanionTodaySuggestion>,
    val todayIntroLine: String,
    /** What "What have you noticed?" opens first: something he has not mentioned yet, if there is anything. */
    val nextToNotice: LivingCompanionObservation? = null,
    val isCelebration: Boolean = false
)

data class LivingCompanionInput(
    val activeHero: ForeverCharacter?,
    val baseline: CharacterHearthBaseline? = null,
    val gearMemory: CampfireMemory? = null,
    val levelGain: Pair<Int, Int>? = null,
    val sketchbookMemories: List<SketchbookMemoryRecord> = emptyList(),
    val hearthKeepsakes: List<HearthKeepsakeRecord> = emptyList(),
    val equipmentTenure: Map<String, EquipmentTenureRecord> = emptyMap(),
    val guildSelection: ActiveGuildSelection? = null,
    val guildChronicle: GuildChronicleState = GuildChronicleState(),
    val activeProfessions: List<CharacterProfessionEntry> = emptyList(),
    val campfireGearFinds: List<UpgradeCandidateResult> = emptyList(),
    val craftGoldOpportunities: List<CraftGoldOpportunity> = emptyList(),
    val farmGoldOpportunities: List<FarmGoldOpportunity> = emptyList(),
    val watchStatuses: List<WatchedItemStatus> = emptyList(),
    val marketRadarSummary: MarketAlertSummary = MarketAlertSummary(),
    val marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    val attuneEvaluation: AttuneCampfireEvaluation = AttuneCampfireEvaluation.Hidden,
    /** Newest known age of the loaded auction data, for quotes that carry no timestamp of their own. */
    val marketObservedAtMs: Long? = null,
    /** When the upgrade scan behind [campfireGearFinds] saw its prices. */
    val gearScanObservedAtMs: Long? = null,
    /** False while another region, ruleset or faction's auction house is loaded than this hero's. */
    val isMarketForHero: Boolean = true,
    /** Coin last seen on this character, when an addon import supplied it. */
    val characterMoneyCopper: Long? = null,
    val acknowledgedArrivalKeys: Set<String> = emptySet(),
    val greetingHistory: MaruGreetingMemory = MaruGreetingMemory(),
    val isQuietSleepMode: Boolean = true,
    val hasActiveArrivalCelebration: Boolean = false,
    val isOffline: Boolean = false,
    val isAiEnhancedReady: Boolean = false,
    val nowMs: Long = 0L,
    val visitSeed: String = ""
)

/**
 * Deterministic, offline-first Living Companion engine for Maru at the Campfire.
 *
 * Principles:
 * - Maru is male (he/him), observant, dry and particular, and fond of the player without announcing it.
 * - Strictly grounded in verified local snapshots, baselines, memories, keepsakes,
 *   equipment tenure, guild roster/chronicle, and existing gear/gold/attune evaluations.
 * - Preserves BASELINE_OBSERVED vs CONFIRMED_PROGRESSION vs DISCOVERED_LATER honesty.
 * - Supplies observations; [MaruVisitDirector] decides whether any of them is said without being asked.
 * - Never makes network requests, never invents stats/prices/drop rates/playtime/history.
 */
object LivingCompanionEngine {

    private const val LOCAL_NOTES_HEADER = "\nLocal notes:"
    private const val ONE_DAY_MS: Long = 24L * 3_600_000L
    private const val RECENT_OBSERVATION_WINDOW_MS: Long = 10L * ONE_DAY_MS
    private const val LONG_SERVING_RETIRE_WINDOW_MS: Long = 14L * ONE_DAY_MS

    private val NO_HERO_LINES = listOf(
        "Add a character in Armory and I'll start a page. Until then, I'm napping.",
        "Nobody in the book yet. Add a character in Armory whenever you like."
    )

    fun evaluate(input: LivingCompanionInput): CompanionSnapshot {
        val hero = input.activeHero
        if (hero == null) {
            val quietLine = pickVariant(NO_HERO_LINES, input.visitSeed.ifBlank { "no_hero" })
            return CompanionSnapshot(
                characterKey = null,
                unsolicitedObservation = null,
                allObservations = emptyList(),
                recallableMemories = emptyList(),
                quietLine = quietLine,
                isQuietVisit = true,
                ambientMood = CompanionAmbientMood.QUIET_RESTING,
                defaultChoices = emptyList(),
                todaySuggestions = emptyList(),
                todayIntroLine = "Add a character first and I'll have something solid to suggest."
            )
        }

        val charKey = CampfireMemory.key(hero)
        val shortName = firstWordName(hero.name)
        val seed = input.visitSeed.ifBlank { "$charKey|${hero.level}|${input.nowMs / ONE_DAY_MS}" }

        // Strict character isolation for memories, keepsakes, and equipment tenure.
        val heroMemories = input.sketchbookMemories
            .filter { mem ->
                mem.characterId == hero.id || (mem.characterKey.isNotBlank() && mem.characterKey == charKey)
            }
            .distinctBy { it.id }
            .sortedByDescending { it.observedAtEpochMs }

        val heroKeepsakes = input.hearthKeepsakes
            .filter { ks -> ks.characterId == hero.id }
            .distinctBy { it.kind }
            .sortedByDescending { it.earnedAtEpochMs }

        val heroTenure = input.equipmentTenure.values
            .filter { it.characterKey == charKey }

        val observations = buildObservations(
            input = input,
            hero = hero,
            charKey = charKey,
            shortName = shortName,
            heroMemories = heroMemories,
            heroKeepsakes = heroKeepsakes,
            heroTenure = heroTenure,
            seed = seed
        )

        val recallable = buildRecallableMemories(
            hero = hero,
            shortName = shortName,
            baseline = input.baseline,
            heroMemories = heroMemories,
            heroKeepsakes = heroKeepsakes,
            heroTenure = heroTenure,
            marketItems = input.marketItems,
            seed = seed
        )

        // The strongest thing he has not told yet. At the Campfire, [CompanionSnapshot.forMoment] replaces
        // this with whatever [MaruVisitDirector] chose for the visit.
        val shouldAllowQuietVisit = input.greetingHistory.quietVisitsSinceSilence >=
            MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE
        val untold = MaruVisitDirector.untold(
            observations, charKey, input.acknowledgedArrivalKeys, input.greetingHistory, input.nowMs
        )
        val unsolicited = if (input.hasActiveArrivalCelebration) {
            null
        } else {
            untold.firstOrNull { !shouldAllowQuietVisit || it.presentationKind.rank <= MaruPresentationKind.NOTICE.rank }
        }

        val rankedSuggestions = CompanionTodayRanker.rank(input = input, hero = hero)
        val todaySuggestions = rankedSuggestions.ifEmpty { buildFallbackSuggestions(input = input, hero = hero) }
        val todayIntro = buildTodayIntroLine(
            shortName = shortName,
            suggestions = todaySuggestions,
            hasStrongLead = rankedSuggestions.isNotEmpty(),
            isOffline = input.isOffline
        )

        val quietPool = if (input.isQuietSleepMode) MaruDialogue.restingTray else MaruDialogue.awakeTray
        val quietLine = pickVariant(quietPool, seed)
        val isQuietVisit = unsolicited == null && !input.hasActiveArrivalCelebration

        val ambientMood = when {
            input.hasActiveArrivalCelebration ||
                unsolicited?.kind == CompanionObservationKind.LEVEL_MILESTONE ||
                unsolicited?.kind == CompanionObservationKind.LONG_SERVING_RETIRED -> CompanionAmbientMood.WARM_MILESTONE
            unsolicited != null -> CompanionAmbientMood.ATTENTIVE
            input.isQuietSleepMode -> CompanionAmbientMood.QUIET_RESTING
            else -> CompanionAmbientMood.ATTENTIVE
        }

        val defaultChoices = buildContextualChoices(
            unsolicited = unsolicited,
            hasAnyObservations = observations.isNotEmpty(),
            hasRecallableMemories = recallable.isNotEmpty(),
            hasActiveHero = true,
            isAiEnhancedReady = input.isAiEnhancedReady
        )

        return CompanionSnapshot(
            characterKey = charKey,
            unsolicitedObservation = unsolicited,
            allObservations = observations,
            recallableMemories = recallable,
            quietLine = quietLine,
            isQuietVisit = isQuietVisit,
            ambientMood = ambientMood,
            defaultChoices = defaultChoices,
            todaySuggestions = todaySuggestions,
            todayIntroLine = todayIntro,
            nextToNotice = untold.firstOrNull() ?: observations.firstOrNull()
        )
    }

    /**
     * The same snapshot, with [moment] as the only thing Maru has said unprompted.
     * While a celebration is open there is no routine advice next to it; it returns once he is answered.
     */
    fun forMoment(snapshot: CompanionSnapshot, moment: MaruMoment, isAiEnhancedReady: Boolean): CompanionSnapshot {
        if (snapshot.characterKey == null) return snapshot
        // A celebration on the arrival card is also in his notes; use the same words for it there.
        val said = moment.observation ?: moment.arrival?.takeIf { moment.isCelebration }?.let { arrival ->
            snapshot.allObservations.firstOrNull { it.eventKey == moment.record?.eventKey }
                ?.let { it.copy(headline = arrival.headline ?: it.headline) }
        }
        val choices = buildContextualChoices(
            unsolicited = said,
            hasAnyObservations = snapshot.allObservations.isNotEmpty(),
            hasRecallableMemories = snapshot.recallableMemories.isNotEmpty(),
            hasActiveHero = true,
            isAiEnhancedReady = isAiEnhancedReady
        )
        return snapshot.copy(
            unsolicitedObservation = said,
            allObservations = if (said == null) snapshot.allObservations else {
                snapshot.allObservations.map { if (it.observationKey == said.observationKey) said else it }
            },
            isCelebration = moment.hasTheFloor,
            isQuietVisit = moment.isSilent,
            ambientMood = when {
                moment.isCelebration || moment.kind == MaruPresentationKind.FAREWELL -> CompanionAmbientMood.WARM_MILESTONE
                said != null || moment.arrival != null -> CompanionAmbientMood.ATTENTIVE
                else -> snapshot.ambientMood
            },
            defaultChoices = if (!moment.hasTheFloor) choices else {
                choices.filterNot { it.id == CompanionChoiceId.WHAT_TODAY || it.id == CompanionChoiceId.WHAT_NOTICED }
                    .map { if (it.usesGemini) it.copy(reflectionTopic = CompanionReflectionTopic.MILESTONE) else it }
            }
        )
    }

    /**
     * Builds 2–3 contextual choices shown when the player interacts with Maru at the Campfire.
     * Keeps the interaction focused and natural (no permanent composer or cluttered dashboard).
     */
    fun buildContextualChoices(
        unsolicited: LivingCompanionObservation?,
        hasAnyObservations: Boolean,
        hasRecallableMemories: Boolean,
        hasActiveHero: Boolean,
        isAiEnhancedReady: Boolean
    ): List<CompanionInteractionChoice> {
        if (!hasActiveHero) return emptyList()
        val choices = mutableListOf<CompanionInteractionChoice>()

        if (unsolicited != null && !unsolicited.followUpDetail.isNullOrBlank()) {
            choices += CompanionInteractionChoice(
                id = CompanionChoiceId.TELL_ME_MORE,
                label = "Tell me more."
            )
        } else if (hasAnyObservations) {
            choices += CompanionInteractionChoice(
                id = CompanionChoiceId.WHAT_NOTICED,
                label = "What have you noticed?"
            )
        }

        if (unsolicited?.linkedMemoryId != null) {
            choices += CompanionInteractionChoice(
                id = CompanionChoiceId.SHOW_PAGE,
                label = "Show me that page.",
                linkedMemoryId = unsolicited.linkedMemoryId
            )
        } else if (unsolicited?.linkedKeepsakeId != null) {
            choices += CompanionInteractionChoice(
                id = CompanionChoiceId.SHOW_KEEPSAKE,
                label = "Show me that keepsake.",
                linkedKeepsakeId = unsolicited.linkedKeepsakeId
            )
        } else if (hasRecallableMemories) {
            choices += CompanionInteractionChoice(
                id = CompanionChoiceId.REMEMBER_ANYTHING,
                label = "Remember anything interesting?"
            )
        }

        choices += CompanionInteractionChoice(
            id = CompanionChoiceId.WHAT_TODAY,
            label = "What shall we do today?"
        )

        // Keep core local choices to at most 3.
        val coreChoices = choices.distinctBy { it.id }.take(3).toMutableList()

        // Optional explicit AI-enhanced choice is only shown when enabled + key configured,
        // and clearly communicates that Gemini will be used.
        if (isAiEnhancedReady) {
            val topic = unsolicited?.reflectionTopic ?: CompanionReflectionTopic.JOURNEY
            coreChoices += CompanionInteractionChoice(
                id = CompanionChoiceId.REFLECT_WITH_GEMINI,
                label = "Reflect with Gemini",
                usesGemini = true,
                reflectionTopic = topic
            )
        }
        return coreChoices
    }

    /**
     * Builds a grounded user-initiated prompt for an explicit Gemini reflection without
     * ever running automatically or fabricating facts.
     *
     * The text quotes local observations, so it is memory-derived: callers must send it through
     * [com.example.advisor.CompanionReflectionPrompt], which withholds it while memory sharing is off.
     * Instructions come first and notes are only ever added whole, so nothing is cut mid-sentence.
     */
    fun buildGeminiReflectionPrompt(
        topic: CompanionReflectionTopic,
        focusedObservation: LivingCompanionObservation?,
        hero: ForeverCharacter?,
        todaySuggestions: List<CompanionTodaySuggestion>
    ): String {
        val heroName = hero?.name?.takeIf { it.isNotBlank() } ?: "my character"
        val instructions = when (topic) {
            CompanionReflectionTopic.MILESTONE ->
                "As Maru, give a short personal reflection on $heroName's verified progression milestone. The snark can wait for this one. " +
                    "Keep it concise, honest about what was witnessed vs baseline, and never invent unverified events."
            CompanionReflectionTopic.EQUIPMENT_FAREWELL ->
                "As Maru, give a short, dry farewell to the replaced equipment noted for $heroName, from a dog who had just got used to it. " +
                    "Do not invent drop sources, boss kills, or claim uninterrupted use beyond what is recorded. " +
                    "If the notes only show it replaced once, treat that as possibly temporary."
            CompanionReflectionTopic.MEMORY_RECALL ->
                "As Maru, share a short personal remark connecting $heroName's verified recorded memories to where they stand now. " +
                    "Respect BASELINE_OBSERVED vs CONFIRMED_PROGRESSION strictly."
            CompanionReflectionTopic.WHAT_TODAY ->
                "As Maru, say briefly and practically what $heroName might enjoy focusing on today, based strictly on the provided local snapshot. " +
                    "Do not invent prices, gold per hour, drop rates, or completion times."
            CompanionReflectionTopic.JOURNEY ->
                "As Maru, give a short personal reflection on $heroName's verified journey so far, not a summary of it. " +
                    "Stay dry, observant and quietly fond; never invent events outside the provided data."
        }
        val notes = if (topic == CompanionReflectionTopic.WHAT_TODAY) {
            todaySuggestions.map { suggestion ->
                listOfNotNull("${suggestion.title}: ${suggestion.whyRelevant}", suggestion.caveat).joinToString(" ")
            }
        } else {
            listOfNotNull(
                focusedObservation?.let { obs ->
                    listOfNotNull("[${obs.evidenceKind.name}]", obs.headline, obs.followUpDetail).joinToString(" ")
                }
            )
        }
        return buildString {
            append(instructions)
            for (note in notes) {
                val line = "\n- ${note.trim()}"
                val header = if (contains(LOCAL_NOTES_HEADER)) "" else LOCAL_NOTES_HEADER
                if (length + header.length + line.length > CompanionReflectionPrompt.MAX_NOTED_PROMPT_CHARS) break
                append(header).append(line)
            }
        }
    }

    /** Maru's own headline and note for a topic, shown whenever Gemini can't answer or answers badly. */
    fun buildLocalReflection(
        topic: CompanionReflectionTopic,
        focusedObservation: LivingCompanionObservation?,
        snapshot: CompanionSnapshot
    ): Pair<String, String> {
        val suggestions = snapshot.todaySuggestions.take(2)
        return when {
            topic == CompanionReflectionTopic.WHAT_TODAY && suggestions.isNotEmpty() ->
                snapshot.todayIntroLine to suggestions.joinToString("\n") { "${it.title}: ${it.whyRelevant}" }
            focusedObservation != null ->
                focusedObservation.headline to (focusedObservation.followUpDetail?.takeIf { it.isNotBlank() } ?: snapshot.quietLine)
            else ->
                snapshot.todayIntroLine to (suggestions.firstOrNull()?.whyRelevant ?: snapshot.quietLine)
        }
    }

    private fun buildObservations(
        input: LivingCompanionInput,
        hero: ForeverCharacter,
        charKey: String,
        shortName: String,
        heroMemories: List<SketchbookMemoryRecord>,
        heroKeepsakes: List<HearthKeepsakeRecord>,
        heroTenure: List<EquipmentTenureRecord>,
        seed: String
    ): List<LivingCompanionObservation> {
        val list = mutableListOf<LivingCompanionObservation>()
        val nowMs = input.nowMs

        // 1. Confirmed level jump or milestone
        val activeLevelGain = input.levelGain?.takeIf { it.second > it.first }
        val recentLevelMem = heroMemories.firstOrNull { mem ->
            mem.kind == SketchbookMemoryKind.LEVEL_UP &&
                mem.oldLevel != null &&
                mem.newLevel != null &&
                mem.newLevel > mem.oldLevel &&
                isWithinWindow(mem.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
        }
        val levelOld = activeLevelGain?.first ?: recentLevelMem?.oldLevel
        val levelNew = activeLevelGain?.second ?: recentLevelMem?.newLevel
        if (levelOld != null && levelNew != null && levelNew > levelOld) {
            val delta = levelNew - levelOld
            val milestone = crossedMilestone(levelOld, levelNew)
            val headline = MaruDialogue.pick(
                when (milestone) {
                    60 -> MaruDialogue.levelSixty()
                    null -> MaruDialogue.level(levelOld, levelNew)
                    else -> MaruDialogue.levelMilestone(milestone)
                },
                input.greetingHistory,
                seed
            ).text
            val baselineStart = input.baseline?.firstSeenLevel
            val detail = buildString {
                append("Confirmed climb from level $levelOld to $levelNew.")
                if (baselineStart != null && baselineStart < levelNew) {
                    append(" That's ${levelNew - baselineStart} levels since I first started taking notes at level $baselineStart.")
                }
            }
            list += LivingCompanionObservation(
                id = "comp.level.$charKey.$levelOld.$levelNew",
                observationKey = "companion|level|$charKey|$levelOld->$levelNew",
                kind = CompanionObservationKind.LEVEL_MILESTONE,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = headline,
                followUpDetail = detail,
                priority = if (levelNew == 60 || delta >= 3 || levelNew == 40) 96 else 82,
                linkedMemoryId = recentLevelMem?.takeIf { it.newLevel == levelNew }?.id,
                reflectionTopic = CompanionReflectionTopic.MILESTONE,
                eventKey = MaruEventKeys.level(charKey, levelNew),
                presentationKind = if (milestone != null) MaruPresentationKind.MAJOR_MILESTONE else MaruPresentationKind.PROGRESS,
                observedAtEpochMs = recentLevelMem?.takeIf { it.newLevel == levelNew }?.observedAtEpochMs
                    ?: input.gearMemory?.observed ?: 0L
            )
        }

        // 1b. A milestone that a later level-up has already moved past, but that he may not have got to mention.
        heroMemories.firstOrNull { mem ->
            mem.kind == SketchbookMemoryKind.LEVEL_UP &&
                mem.evidenceKind == GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION &&
                mem.newLevel != levelNew &&
                crossedMilestone(mem.oldLevel ?: 0, mem.newLevel ?: 0) != null && mem.oldLevel != null &&
                isWithinWindow(mem.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
        }?.let { page ->
            val milestone = crossedMilestone(page.oldLevel!!, page.newLevel!!)!!
            list += LivingCompanionObservation(
                id = "comp.level.$charKey.${page.oldLevel}.${page.newLevel}",
                observationKey = "companion|level|$charKey|${page.oldLevel}->${page.newLevel}",
                kind = CompanionObservationKind.LEVEL_MILESTONE,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = MaruDialogue.pick(
                    if (milestone == 60) MaruDialogue.levelSixty() else MaruDialogue.levelMilestone(milestone),
                    input.greetingHistory,
                    seed
                ).text,
                followUpDetail = "Confirmed climb from level ${page.oldLevel} to ${page.newLevel}.",
                priority = 95,
                linkedMemoryId = page.id,
                reflectionTopic = CompanionReflectionTopic.MILESTONE,
                eventKey = MaruEventKeys.level(charKey, page.newLevel),
                presentationKind = MaruPresentationKind.MAJOR_MILESTONE,
                observedAtEpochMs = page.observedAtEpochMs
            )
        }

        // 2. Confirmed retirement of long-serving equipment
        val recentlyRetired = heroTenure
            .filter { rec ->
                rec.isSignificantRetirement &&
                    rec.confirmedReplacedAtEpochMs != null &&
                    !isWorn(hero, rec.itemId, rec.lastSlot) &&
                    isWithinWindow(rec.confirmedReplacedAtEpochMs, nowMs, LONG_SERVING_RETIRE_WINDOW_MS)
            }
            .sortedByDescending { it.confirmedReplacedAtEpochMs ?: 0L }
            .firstOrNull()
        if (recentlyRetired != null) {
            val oldName = recentlyRetired.itemName
            val newName = recentlyRetired.replacedByItemName
            val isConfirmed = recentlyRetired.isRetirementConfirmed
            val headline = when {
                recentlyRetired.lastSlot == GearSlot.FEET && !isConfirmed ->
                    "What was wrong with $oldName? I'd just got used to them."
                isConfirmed ->
                    pickVariant(
                        listOf(
                            "I think that's $oldName retired. I'm keeping its page. You weren't using it.",
                            "$oldName is still off. I've stopped waiting for it. I still look up."
                        ),
                        "$seed|retire|${recentlyRetired.itemId}"
                    )
                newName != null -> "$newName where $oldName used to be? I'll keep the old page open for now."
                else -> "$oldName wasn't on at my last look."
            }
            val detail = EquipmentTenureNarration.sightings(recentlyRetired, shortName) + " " +
                EquipmentTenureNarration.replacement(recentlyRetired)
            val linkedMem = findReplacementPage(heroMemories, recentlyRetired)
            list += LivingCompanionObservation(
                id = "comp.retire.$charKey.${recentlyRetired.itemId}.${recentlyRetired.replacedByItemId ?: 0}",
                observationKey = "companion|retire|$charKey|${recentlyRetired.itemId}|${recentlyRetired.replacedByItemId ?: 0}",
                kind = CompanionObservationKind.LONG_SERVING_RETIRED,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = headline,
                followUpDetail = detail,
                priority = 92,
                linkedMemoryId = linkedMem?.id,
                linkedItemId = recentlyRetired.replacedByItemId,
                linkedTenureKey = recentlyRetired.key,
                reflectionTopic = CompanionReflectionTopic.EQUIPMENT_FAREWELL,
                eventKey = MaruEventKeys.retirement(
                    charKey, recentlyRetired.itemId, recentlyRetired.confirmedReplacedAtEpochMs ?: 0L
                ),
                presentationKind = MaruPresentationKind.FAREWELL,
                observedAtEpochMs = recentlyRetired.confirmedReplacedAtEpochMs ?: 0L
            )
        }

        // 3. Recent confirmed gear swap (boots, weapon, wand, or notable upgrade)
        val recentSwap = input.gearMemory
            ?.takeIf { it.observed <= 0L || isWithinWindow(it.observed, nowMs, RECENT_OBSERVATION_WINDOW_MS) }
            ?.mentionWorthyGearChanges()
            ?.firstOrNull()
        val recentGearPages = heroMemories.filter { mem ->
            mem.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                mem.incomingItem != null &&
                !NonMilestoneUtilityItems.isUtilitySwap(mem) &&
                isWithinWindow(mem.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
        }
        // The page (and its score) must describe this exact replacement, not whichever change was noted last.
        val recentGearMem = if (recentSwap != null) {
            recentGearPages.firstOrNull { mem ->
                mem.incomingItem?.itemId == recentSwap.incoming.itemId &&
                    mem.outgoingItem?.itemId == recentSwap.outgoing?.itemId &&
                    mem.incomingItem.slot in EquipmentTenureRules.slotFamily(recentSwap.incoming.slot)
            }
        } else {
            recentGearPages.firstOrNull { mem ->
                mem.incomingItem != null &&
                    (hero.equippedItems.isEmpty() || isWorn(hero, mem.incomingItem.itemId, mem.incomingItem.slot))
            }
        }
        val swapIncoming = recentSwap?.incoming ?: recentGearMem?.incomingItem
        val swapOutgoing = if (recentSwap != null) recentSwap.outgoing else recentGearMem?.outgoingItem
        val isAlreadyToldAsRetirement = recentlyRetired != null && swapOutgoing?.itemId == recentlyRetired.itemId
        if (swapIncoming != null && !isAlreadyToldAsRetirement) {
            val inName = ItemDisplayResolver.displayName(swapIncoming, input.marketItems)
            val outName = swapOutgoing?.let { ItemDisplayResolver.displayName(it, input.marketItems) }
            fun tenureOf(item: EquippedSlotItem?) = heroTenure.firstOrNull { rec ->
                item != null && rec.itemId == item.itemId && rec.lastSlot in EquipmentTenureRules.slotFamily(item.slot)
            }
            val cameBack = (tenureOf(swapIncoming)?.returnCount ?: 0) > 0
            val headline = if (cameBack) "Back to $inName, then. I never closed its page." else when (swapIncoming.slot) {
                GearSlot.FEET -> if (tenureOf(swapOutgoing)?.hasMeaningfulTenure == true) {
                    "New boots. What was wrong with the old ones?"
                } else {
                    "New boots, I see. $inName."
                }
                GearSlot.MAIN_HAND, GearSlot.OFF_HAND -> pickVariant(
                    listOf(
                        "$inName, is it. Point it away from the rug.",
                        "$inName now. I'll have to draw it. Hold still."
                    ),
                    "$seed|swap|${swapIncoming.itemId}"
                )
                GearSlot.RANGED -> "$inName. Not near the fire, please."
                else -> if (outName != null) {
                    "$inName instead of $outName. I noticed."
                } else {
                    "$inName. That wasn't there before."
                }
            }
            val detail = buildString {
                if (outName != null) {
                    append("$inName was where $outName used to be: ${swapIncoming.slot.label.lowercase(Locale.ROOT)} slot.")
                } else {
                    append("First noted $inName in the ${swapIncoming.slot.label.lowercase(Locale.ROOT)} slot. I had nothing there to compare it with.")
                }
                recentGearMem?.scoreDeltaPoints?.takeIf { it > 0.05 }?.let { pts ->
                    append(" That swap scored ${"%+.1f".format(pts)} pts when I noted it.")
                }
            }
            list += LivingCompanionObservation(
                id = "comp.gear.$charKey.${swapIncoming.itemId}.${swapOutgoing?.itemId ?: 0}",
                observationKey = "companion|gear|$charKey|${swapIncoming.itemId}|${swapOutgoing?.itemId ?: 0}",
                kind = CompanionObservationKind.RECENT_GEAR_SWAP,
                evidenceKind = if (swapOutgoing != null) {
                    CompanionEvidenceKind.CONFIRMED_PROGRESSION
                } else {
                    CompanionEvidenceKind.DISCOVERED_LATER
                },
                headline = headline,
                followUpDetail = detail,
                priority = 84,
                linkedMemoryId = recentGearMem?.id,
                linkedItemId = swapIncoming.itemId,
                reflectionTopic = CompanionReflectionTopic.JOURNEY,
                eventKey = MaruEventKeys.gear(charKey, recentGearMem?.observedAtEpochMs ?: input.gearMemory?.observed ?: 0L),
                presentationKind = MaruPresentationKind.PROGRESS,
                observedAtEpochMs = recentGearMem?.observedAtEpochMs ?: input.gearMemory?.observed ?: 0L
            )
        }

        // 4. Guildmate progress (confirmed level-up or guildmate getting close to 60)
        val resolvedGuild = input.guildSelection?.resolvedGuild
        if (resolvedGuild != null) {
            val chronicleEvents = input.guildChronicle.guilds[resolvedGuild.guildKey]?.events.orEmpty()
            val recentConfirmedGuildEvent = chronicleEvents
                .filter { ev ->
                    ev.evidence == GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION &&
                        !ev.characterName.orEmpty().equals(hero.name, ignoreCase = true) &&
                        isWithinWindow(ev.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
                }
                .maxByOrNull { it.observedAtEpochMs }

            if (recentConfirmedGuildEvent != null) {
                val mateName = firstWordName(recentConfirmedGuildEvent.characterName.orEmpty().ifBlank { "A guildmate" })
                val toLv = recentConfirmedGuildEvent.toLevel
                val headline = when {
                    toLv != null && toLv >= 60 -> "$mateName hit sixty. You could say something nice. I won't."
                    toLv != null && toLv in 56..59 -> "$mateName's getting rather close to sixty."
                    toLv != null -> "$mateName's level $toLv now. Somebody in ${resolvedGuild.name} is awake."
                    else -> "${recentConfirmedGuildEvent.headline} in ${resolvedGuild.name}."
                }
                list += LivingCompanionObservation(
                    id = "comp.guild.${resolvedGuild.guildKey}.${recentConfirmedGuildEvent.id}",
                    observationKey = "companion|guild|${resolvedGuild.guildKey}|${recentConfirmedGuildEvent.id}",
                    kind = CompanionObservationKind.GUILDMATE_PROGRESS,
                    evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                    headline = headline,
                    followUpDetail = recentConfirmedGuildEvent.detail.ifBlank {
                        "Observed in ${resolvedGuild.name}'s guild ledger."
                    },
                    priority = if (toLv != null && toLv >= 56) 80 else 72,
                    reflectionTopic = CompanionReflectionTopic.JOURNEY,
                    eventKey = if (toLv != null && !recentConfirmedGuildEvent.characterSlug.isNullOrBlank()) {
                        MaruEventKeys.guildLevel(resolvedGuild.guildKey, recentConfirmedGuildEvent.characterSlug, toLv)
                    } else {
                        "${MaruEventKeys.GUILD_PREFIX}${resolvedGuild.guildKey}|${recentConfirmedGuildEvent.id}"
                    },
                    presentationKind = MaruPresentationKind.GUILD,
                    observedAtEpochMs = recentConfirmedGuildEvent.observedAtEpochMs
                )
            } else {
                // Roster-observed guildmate approaching 60 (explicitly BASELINE_OBSERVED / roster sighting—never claiming we saw them level!)
                val nearSixtyMate = resolvedGuild.latest?.members.orEmpty()
                    .filter { m ->
                        !m.name.equals(hero.name, ignoreCase = true) &&
                            m.level in 57..59
                    }
                    .sortedWith(compareByDescending<GuildRosterMemberSnapshot> { it.level }.thenBy { it.name })
                    .firstOrNull()
                if (nearSixtyMate != null) {
                    val mateName = firstWordName(nearSixtyMate.name)
                    list += LivingCompanionObservation(
                        id = "comp.guild.near60.${resolvedGuild.guildKey}.${nearSixtyMate.characterSlug}.${nearSixtyMate.level}",
                        observationKey = "companion|guild_near60|${resolvedGuild.guildKey}|${nearSixtyMate.characterSlug}|${nearSixtyMate.level}",
                        kind = CompanionObservationKind.GUILDMATE_PROGRESS,
                        evidenceKind = CompanionEvidenceKind.BASELINE_OBSERVED,
                        headline = "$mateName's at level ${nearSixtyMate.level} on the roster. Not far off sixty.",
                        followUpDetail = "Spotted $mateName at level ${nearSixtyMate.level} in ${resolvedGuild.name}'s roster.",
                        priority = 64,
                        reflectionTopic = CompanionReflectionTopic.JOURNEY,
                        eventKey = MaruEventKeys.guildLevel(resolvedGuild.guildKey, nearSixtyMate.characterSlug, nearSixtyMate.level),
                        presentationKind = MaruPresentationKind.GUILD
                    )
                }
            }
        }

        // 5. Recent confirmed profession milestone
        val recentProfMem = heroMemories.firstOrNull { mem ->
            mem.kind == SketchbookMemoryKind.PROFESSION_MILESTONE &&
                isWithinWindow(mem.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
        }
        if (recentProfMem != null) {
            val profession = recentProfMem.professionName?.takeIf { it.isNotBlank() }
            val tier = MaruEventKeys.professionTier(recentProfMem)
            val wasSeenHappening = companionEvidence(recentProfMem) == CompanionEvidenceKind.CONFIRMED_PROGRESSION
            list += LivingCompanionObservation(
                id = "comp.prof.$charKey.${recentProfMem.id}",
                observationKey = "companion|prof|${recentProfMem.id}",
                kind = CompanionObservationKind.PROFESSION_MILESTONE,
                evidenceKind = companionEvidence(recentProfMem),
                headline = when {
                    profession == null || !wasSeenHappening -> "${recentProfMem.headline}. It's in the book."
                    tier >= 300 -> MaruDialogue.pick(MaruDialogue.mastery(profession), input.greetingHistory, seed).text
                    else -> MaruDialogue.pick(MaruDialogue.professionStep(profession, tier), input.greetingHistory, seed).text
                },
                followUpDetail = recentProfMem.caption.ifBlank { "Recorded in $shortName's Sketchbook." },
                priority = 76,
                linkedMemoryId = recentProfMem.id,
                reflectionTopic = CompanionReflectionTopic.MILESTONE,
                eventKey = MaruEventKeys.memory(recentProfMem),
                presentationKind = when {
                    !wasSeenHappening -> MaruPresentationKind.CALLBACK
                    tier >= 300 -> MaruPresentationKind.MAJOR_MILESTONE
                    else -> MaruPresentationKind.PROGRESS
                },
                observedAtEpochMs = recentProfMem.observedAtEpochMs
            )
        }

        // 6. Currently equipped long-serving item (honest notebook phrasing, never claiming uninterrupted use)
        val topActiveLongServing = heroTenure
            .filter { it.isLongServingActive && (hero.equippedItems.isEmpty() || isWorn(hero, it.itemId, it.lastSlot)) }
            .sortedWith(
                compareByDescending<EquipmentTenureRecord> {
                    it.lastSlot == GearSlot.MAIN_HAND || it.lastSlot == GearSlot.RANGED
                }
                    .thenByDescending { it.levelsObservedSpan }
                    .thenByDescending { it.durationObservedMs }
            )
            .firstOrNull()
        if (topActiveLongServing != null) {
            val headline = if (topActiveLongServing.levelsObservedSpan >= EquipmentTenureRules.MODERATE_LEVEL_SPAN) {
                "Your ${topActiveLongServing.itemName} has been in my notes since level ${topActiveLongServing.firstObservedLevel}."
            } else {
                "That ${topActiveLongServing.itemName} keeps turning up. ${topActiveLongServing.distinctObservationCount} check-ins so far."
            }
            val detail = EquipmentTenureNarration.sightings(topActiveLongServing, shortName)
            list += LivingCompanionObservation(
                id = "comp.longserving.$charKey.${topActiveLongServing.itemId}.${topActiveLongServing.lastObservedLevel}",
                observationKey = "companion|longserving|$charKey|${topActiveLongServing.itemId}",
                kind = CompanionObservationKind.LONG_SERVING_ACTIVE,
                evidenceKind = if (topActiveLongServing.wasPresentAtBaseline) {
                    CompanionEvidenceKind.BASELINE_OBSERVED
                } else {
                    CompanionEvidenceKind.CONFIRMED_PROGRESSION
                },
                headline = headline,
                followUpDetail = detail,
                priority = 68,
                linkedItemId = topActiveLongServing.itemId,
                linkedTenureKey = topActiveLongServing.key,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
            )
        }

        // 7. Connection between earlier milestone and current progress / keepsake
        val baseline = input.baseline
        if (baseline != null && hero.level - baseline.firstSeenLevel >= 5) {
            val climbed = hero.level - baseline.firstSeenLevel
            list += LivingCompanionObservation(
                id = "comp.arc.$charKey.${baseline.firstSeenLevel}.${hero.level}",
                observationKey = "companion|arc|$charKey|${baseline.firstSeenLevel}|${hero.level / 5}",
                kind = CompanionObservationKind.JOURNEY_MEMORY,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = "You were level ${baseline.firstSeenLevel} on my first page. That's $climbed levels of me writing things down.",
                followUpDetail = "I only see you at check-ins, so the road in between is yours to tell.",
                priority = 56,
                linkedMemoryId = heroMemories.firstOrNull { it.kind == SketchbookMemoryKind.LEVEL_UP }?.id,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
            )
        }

        val featuredKeepsake = heroKeepsakes.firstOrNull { !it.isBaselineSighting } ?: heroKeepsakes.firstOrNull()
        if (featuredKeepsake != null) {
            val isBaseline = featuredKeepsake.isBaselineSighting
            val headline = if (isBaseline) {
                "The ${featuredKeepsake.title} on the mantel was already yours when I first noted it."
            } else {
                "I sleep facing the ${featuredKeepsake.title}. No particular reason."
            }
            list += LivingCompanionObservation(
                id = "comp.keepsake.$charKey.${featuredKeepsake.kind.name}",
                observationKey = "companion|keepsake|${featuredKeepsake.id}",
                kind = CompanionObservationKind.KEEPSAKE_REFLECTION,
                evidenceKind = if (isBaseline) {
                    CompanionEvidenceKind.BASELINE_OBSERVED
                } else {
                    CompanionEvidenceKind.CONFIRMED_PROGRESSION
                },
                headline = headline,
                followUpDetail = featuredKeepsake.story,
                priority = if (isBaseline) 46 else 54,
                linkedKeepsakeId = featuredKeepsake.id,
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL,
                eventKey = MaruEventKeys.keepsake(charKey, featuredKeepsake)
            )
        }

        return list.sortedByDescending { it.priority }
    }

    private fun buildRecallableMemories(
        hero: ForeverCharacter,
        shortName: String,
        baseline: CharacterHearthBaseline?,
        heroMemories: List<SketchbookMemoryRecord>,
        heroKeepsakes: List<HearthKeepsakeRecord>,
        heroTenure: List<EquipmentTenureRecord>,
        marketItems: Map<Int, MarketItemSnapshot>,
        seed: String
    ): List<LivingCompanionObservation> {
        val recalls = mutableListOf<LivingCompanionObservation>()
        val charKey = CampfireMemory.key(hero)

        // Retired long-serving equipment memories
        heroTenure
            .filter { it.isSignificantRetirement && !isWorn(hero, it.itemId, it.lastSlot) }
            .sortedByDescending { it.confirmedReplacedAtEpochMs ?: 0L }
            .take(2)
            .forEach { rec ->
                val linkedMem = findReplacementPage(heroMemories, rec)
                recalls += LivingCompanionObservation(
                    id = "recall.retire.$charKey.${rec.itemId}",
                    observationKey = "recall|retire|$charKey|${rec.itemId}",
                    kind = CompanionObservationKind.LONG_SERVING_RETIRED,
                    evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                    headline = if (rec.levelsObservedSpan > 0) {
                        "Remember ${rec.itemName}? It's in $shortName's notes at level ${rec.firstObservedLevel} and again at ${rec.lastObservedLevel}."
                    } else {
                        "Remember ${rec.itemName}? It turned up at ${rec.distinctObservationCount} of my check-ins with $shortName."
                    },
                    followUpDetail = EquipmentTenureNarration.replacement(rec),
                    priority = 90,
                    linkedMemoryId = linkedMem?.id,
                    linkedItemId = rec.replacedByItemId,
                    linkedTenureKey = rec.key,
                    reflectionTopic = CompanionReflectionTopic.EQUIPMENT_FAREWELL,
                    eventKey = MaruEventKeys.retirement(charKey, rec.itemId, rec.confirmedReplacedAtEpochMs ?: 0L)
                )
            }

        // Confirmed Sketchbook memories
        heroMemories.take(4).forEachIndexed { idx, mem ->
            val headline = when (mem.kind) {
                SketchbookMemoryKind.LEVEL_UP -> {
                    val lv = mem.newLevel
                    if (lv != null && mem.oldLevel != null) {
                        "I've still got the page from when $shortName stepped up from level ${mem.oldLevel} to $lv."
                    } else {
                        "${mem.headline}. I've still got the page."
                    }
                }
                SketchbookMemoryKind.GEAR_CHANGE -> {
                    val inName = mem.incomingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                    val outName = mem.outgoingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                    when {
                        inName != null && outName != null -> "That swap from $outName to $inName is still tucked in my sketchbook."
                        inName != null -> "Still have the page where I first noted $inName on $shortName."
                        else -> "${mem.headline}. I kept the page."
                    }
                }
                SketchbookMemoryKind.PROFESSION_MILESTONE,
                SketchbookMemoryKind.PROFESSION_GAIN -> "${mem.headline}. I've still got the page."
                SketchbookMemoryKind.BANK_INSIGHT -> "${mem.headline}. It's in the ledger."
                SketchbookMemoryKind.FRIEND_PAIRED -> "${mem.headline}. I approve. Cautiously."
            }
            recalls += LivingCompanionObservation(
                id = "recall.mem.${mem.id}",
                observationKey = "recall|mem|${mem.id}",
                kind = CompanionObservationKind.JOURNEY_MEMORY,
                evidenceKind = companionEvidence(mem),
                headline = headline,
                followUpDetail = mem.caption.takeIf { it.isNotBlank() },
                priority = 80 - idx,
                linkedMemoryId = mem.id,
                linkedItemId = mem.incomingItem?.itemId,
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL,
                eventKey = MaruEventKeys.memory(mem)
            )
        }

        // Keepsakes (honest baseline vs earned)
        heroKeepsakes.take(2).forEachIndexed { idx, ks ->
            val headline = if (ks.isBaselineSighting) {
                "That ${ks.title} on the mantel was already yours when I first noted it. I just sleep under it."
            } else {
                "The ${ks.title}. It's slightly crooked. I've left it."
            }
            recalls += LivingCompanionObservation(
                id = "recall.ks.${ks.id}",
                observationKey = "recall|ks|${ks.id}",
                kind = CompanionObservationKind.KEEPSAKE_REFLECTION,
                evidenceKind = if (ks.isBaselineSighting) {
                    CompanionEvidenceKind.BASELINE_OBSERVED
                } else {
                    CompanionEvidenceKind.CONFIRMED_PROGRESSION
                },
                headline = headline,
                followUpDetail = ks.story,
                priority = 70 - idx,
                linkedKeepsakeId = ks.id,
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL,
                eventKey = MaruEventKeys.keepsake(charKey, ks)
            )
        }

        // Earlier baseline to current level bridge
        if (baseline != null && hero.level > baseline.firstSeenLevel && recalls.none { it.kind == CompanionObservationKind.LEVEL_MILESTONE }) {
            recalls += LivingCompanionObservation(
                id = "recall.arc.$charKey.${baseline.firstSeenLevel}.${hero.level}",
                observationKey = "recall|arc|$charKey|${baseline.firstSeenLevel}|${hero.level}",
                kind = CompanionObservationKind.JOURNEY_MEMORY,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = "Opened $shortName's ledger at level ${baseline.firstSeenLevel}. Sitting at level ${hero.level} now.",
                followUpDetail = "I only wrote down what I saw. You did the walking.",
                priority = 60,
                linkedMemoryId = heroMemories.lastOrNull { it.kind == SketchbookMemoryKind.LEVEL_UP }?.id,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
            )
        }

        // Rotate deterministically by seed slightly while keeping top priority first.
        return recalls.distinctBy { it.observationKey }
    }

    /** Quiet, honest options for when nothing in the current data is worth recommending. */
    private fun buildFallbackSuggestions(
        input: LivingCompanionInput,
        hero: ForeverCharacter
    ): List<CompanionTodaySuggestion> = buildList {
        add(
            CompanionTodaySuggestion(
                id = "today_gear_review",
                title = "Review ${firstWordName(hero.name)}'s gear",
                whyRelevant = "Check your current slots and scan AH upgrades whenever you're ready.",
                actionLabel = "Open Gear",
                action = CompanionSuggestionAction.OpenGearTab
            )
        )
        if (input.sketchbookMemories.isNotEmpty() || input.hearthKeepsakes.isNotEmpty()) {
            add(
                CompanionTodaySuggestion(
                    id = "today_sketchbook",
                    title = "Flip through the Sketchbook",
                    whyRelevant = "All your recorded pages and keepsakes are ready offline.",
                    actionLabel = "Open Sketchbook",
                    action = CompanionSuggestionAction.OpenSketchbook
                )
            )
        }
    }

    private fun buildTodayIntroLine(
        shortName: String,
        suggestions: List<CompanionTodaySuggestion>,
        hasStrongLead: Boolean,
        isOffline: Boolean
    ): String = when {
        suggestions.isEmpty() -> "Nothing urgent for $shortName. We could just sit here."
        !hasStrongLead -> "Nothing in my notes stands out for $shortName today. If you must do something:"
        isOffline -> "We're offline, so this is from my last saved notes:"
        suggestions.size == 1 -> "One thing for $shortName today. I'd take it:"
        else -> "A couple of sensible ideas for $shortName. I'll wait here:"
    }

    /** The highest of the three big levels passed on the way, if any. */
    internal fun crossedMilestone(from: Int, to: Int): Int? = listOf(60, 40, 20).firstOrNull { from < it && to >= it }

    private fun isWorn(hero: ForeverCharacter, itemId: Int, slot: GearSlot): Boolean =
        hero.equippedItems.any { it.itemId == itemId && it.slot in EquipmentTenureRules.slotFamily(slot) }

    /** The Sketchbook page for this exact replacement, if there is one. */
    private fun findReplacementPage(memories: List<SketchbookMemoryRecord>, record: EquipmentTenureRecord): SketchbookMemoryRecord? =
        memories.firstOrNull { mem ->
            mem.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                mem.outgoingItem?.itemId == record.itemId &&
                mem.incomingItem?.itemId == record.replacedByItemId
        }

    private fun companionEvidence(memory: SketchbookMemoryRecord): CompanionEvidenceKind = when (memory.evidenceKind) {
        GuildChronicleEvidenceKind.BASELINE_OBSERVED -> CompanionEvidenceKind.BASELINE_OBSERVED
        GuildChronicleEvidenceKind.DISCOVERED_LATER -> CompanionEvidenceKind.DISCOVERED_LATER
        GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION -> CompanionEvidenceKind.CONFIRMED_PROGRESSION
    }

    private fun isWithinWindow(observedMs: Long, nowMs: Long, windowMs: Long): Boolean {
        if (observedMs <= 0L) return false
        if (nowMs <= 0L) return true
        return observedMs <= nowMs + 60_000L && (nowMs - observedMs) <= windowMs
    }

    private fun firstWordName(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "friend" } }

    private fun pickVariant(options: List<String>, seed: String): String {
        if (options.isEmpty()) return ""
        val idx = (seed.hashCode() and 0x7fffffff) % options.size
        return options[idx]
    }
}
