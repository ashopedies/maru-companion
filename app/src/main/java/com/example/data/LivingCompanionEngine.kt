package com.example.data

import androidx.compose.runtime.Immutable
import com.example.advisor.AskMaruIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CraftGoldOpportunity
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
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
    val reflectionTopic: CompanionReflectionTopic = CompanionReflectionTopic.JOURNEY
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
    val todayIntroLine: String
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
 * - Maru is male (he/him), warm, observant, dry, and occasionally gently humorous.
 * - Strictly grounded in verified local snapshots, baselines, memories, keepsakes,
 *   equipment tenure, guild roster/chronicle, and existing gear/gold/attune evaluations.
 * - Preserves BASELINE_OBSERVED vs CONFIRMED_PROGRESSION vs DISCOVERED_LATER honesty.
 * - Presents at most one unsolicited observation at a time and allows genuinely quiet visits.
 * - Never makes network requests, never invents stats/prices/drop rates/playtime/history.
 */
object LivingCompanionEngine {

    private const val ONE_DAY_MS: Long = 24L * 3_600_000L
    private const val RECENT_OBSERVATION_WINDOW_MS: Long = 10L * ONE_DAY_MS
    private const val LONG_SERVING_RETIRE_WINDOW_MS: Long = 14L * ONE_DAY_MS

    private val QUIET_SLEEP_LINES = listOf(
        "I was just resting my eyes.",
        "There's room by the fire.",
        "Kettle's still warm. No rush.",
        "Quiet hearth today. That's not a bad thing.",
        "Still here. Just keeping the embers steady."
    )

    private val QUIET_AWAKE_LINES = listOf(
        "There's room by the fire.",
        "Ledger's open if you want a look, or we can just sit a minute.",
        "Quiet road since my last notes. Good time to catch your breath.",
        "Embers are steady. Take your time."
    )

    private val NO_HERO_LINES = listOf(
        "There's room by the fire whenever you want to add a character.",
        "Kettle's on. Add a character in Armory when you'd like me to start keeping notes."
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

        // Pick at most ONE unacknowledged, non-repeated unsolicited observation.
        // If Campfire already has a pending arrival celebration, do not pile a second unsolicited line on top.
        val recentLineIds = input.greetingHistory.recentLineIds.toSet()
        val recentEventKeys = input.greetingHistory.recentEventKeys.toSet()
        val shouldAllowQuietVisit = input.greetingHistory.quietVisitsSinceSilence >=
            MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE

        val unsolicited = if (input.hasActiveArrivalCelebration) {
            null
        } else {
            observations
                .filter { obs ->
                    obs.observationKey !in input.acknowledgedArrivalKeys &&
                        obs.id !in recentLineIds &&
                        obs.observationKey !in recentEventKeys
                }
                .firstOrNull { obs ->
                    // High-priority progression observations break quiet cadence; softer ambient ones allow quiet visits.
                    if (shouldAllowQuietVisit) {
                        obs.priority >= 80
                    } else {
                        true
                    }
                }
        }

        val todaySuggestions = buildTodaySuggestions(input = input, hero = hero)
        val todayIntro = buildTodayIntroLine(shortName = shortName, suggestions = todaySuggestions, isOffline = input.isOffline)

        val quietPool = if (input.isQuietSleepMode) QUIET_SLEEP_LINES else QUIET_AWAKE_LINES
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
            todayIntroLine = todayIntro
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
     */
    fun buildGeminiReflectionPrompt(
        topic: CompanionReflectionTopic,
        focusedObservation: LivingCompanionObservation?,
        hero: ForeverCharacter?,
        todaySuggestions: List<CompanionTodaySuggestion>
    ): String {
        val heroName = hero?.name?.takeIf { it.isNotBlank() } ?: "my character"
        return when (topic) {
            CompanionReflectionTopic.MILESTONE -> buildString {
                append("Give a brief, warm campfire reflection as Maru on $heroName's verified progression milestone. ")
                focusedObservation?.let { append("Focus specifically on this verified observation: ${it.headline}. ") }
                append("Keep it concise, honest about what was witnessed vs baseline, and never invent unverified events.")
            }
            CompanionReflectionTopic.EQUIPMENT_FAREWELL -> buildString {
                append("Give a brief, warm, dryly affectionate farewell as Maru for the retired equipment noted for $heroName. ")
                focusedObservation?.let { append("Verified context: ${it.headline}. ${it.followUpDetail.orEmpty()} ") }
                append("Do not invent drop sources, boss kills, or claim uninterrupted use beyond what is recorded.")
            }
            CompanionReflectionTopic.MEMORY_RECALL -> buildString {
                append("Share a brief fireside reflection as Maru connecting $heroName's verified recorded memories to where they stand now. ")
                focusedObservation?.let { append("Anchor on: ${it.headline}. ") }
                append("Respect BASELINE_OBSERVED vs CONFIRMED_PROGRESSION strictly.")
            }
            CompanionReflectionTopic.WHAT_TODAY -> buildString {
                append("Offer a short, practical campfire reflection as Maru on what $heroName might enjoy focusing on today based strictly on the provided local snapshot. ")
                if (todaySuggestions.isNotEmpty()) {
                    append("Current local highlights: ")
                    append(todaySuggestions.joinToString("; ") { "${it.title} (${it.whyRelevant})" })
                    append(". ")
                }
                append("Do not invent prices, gold per hour, drop rates, or completion times.")
            }
            CompanionReflectionTopic.JOURNEY -> buildString {
                append("Give a brief, grounded fireside reflection as Maru on $heroName's verified journey so far. ")
                focusedObservation?.let { append("Current note: ${it.headline}. ") }
                append("Stay warm, observant, and concise; never invent events outside the provided data.")
            }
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
            val headline = when {
                levelOld < 60 && levelNew >= 60 -> pickVariant(
                    listOf(
                        "Level sixty at last. Pull up a stool—I'll put the kettle on.",
                        "Sixty. Quite a road since I first opened this ledger for $shortName."
                    ),
                    "$seed|lv60"
                )
                delta >= 3 -> "$delta levels since my last notes. You've been busy."
                levelOld < 40 && levelNew >= 40 -> "Level forty. Lighter on your feet now, I hope."
                levelOld < 20 && levelNew >= 20 -> "Level twenty already. Starting to look seasoned."
                delta == 2 -> "Two levels since I last checked the ledger. Good pace."
                else -> pickVariant(
                    listOf(
                        "Level $levelNew is on the page now. Steady going.",
                        "Another notch in the ledger—level $levelNew."
                    ),
                    "$seed|lv|$levelNew"
                )
            }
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
                linkedMemoryId = recentLevelMem?.id,
                reflectionTopic = CompanionReflectionTopic.MILESTONE
            )
        }

        // 2. Confirmed retirement of long-serving equipment
        val recentlyRetired = heroTenure
            .filter { rec ->
                rec.isSignificantRetirement &&
                    rec.confirmedReplacedAtEpochMs != null &&
                    isWithinWindow(rec.confirmedReplacedAtEpochMs, nowMs, LONG_SERVING_RETIRE_WINDOW_MS)
            }
            .sortedByDescending { it.confirmedReplacedAtEpochMs ?: 0L }
            .firstOrNull()
        if (recentlyRetired != null) {
            val oldName = recentlyRetired.itemName
            val newName = recentlyRetired.replacedByItemName
            val slotNoun = slotFriendlyNoun(recentlyRetired.lastSlot)
            val headline = when {
                recentlyRetired.lastSlot == GearSlot.FEET ->
                    "New boots? I was getting rather fond of $oldName."
                newName != null ->
                    pickVariant(
                        listOf(
                            "Goodbye to $oldName—that $slotNoun sat in my notebook for quite a few pages.",
                            "$oldName finally got a rest. Hard to replace a piece I've sketched that many times."
                        ),
                        "$seed|retire|${recentlyRetired.itemId}"
                    )
                else -> "$oldName finally earned a shelf after all those pages."
            }
            val spanPhrase = when {
                recentlyRetired.levelsObservedSpan >= 2 ->
                    "I noted $oldName on $shortName from level ${recentlyRetired.firstObservedLevel} through level ${recentlyRetired.lastObservedLevel}"
                else ->
                    "I noted $oldName across ${recentlyRetired.distinctObservationCount} check-ins"
            }
            val detail = buildString {
                append(spanPhrase)
                if (newName != null) {
                    append(", now replaced by $newName.")
                } else {
                    append(".")
                }
            }
            val linkedMem = heroMemories.firstOrNull { mem ->
                mem.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                    (mem.outgoingItem?.itemId == recentlyRetired.itemId ||
                        mem.incomingItem?.itemId == recentlyRetired.replacedByItemId)
            }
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
                reflectionTopic = CompanionReflectionTopic.EQUIPMENT_FAREWELL
            )
        }

        // 3. Recent confirmed gear swap (boots, weapon, wand, or notable upgrade)
        val recentSwap = input.gearMemory?.mentionWorthyGearChanges()?.firstOrNull()
        val recentGearMem = heroMemories.firstOrNull { mem ->
            mem.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                mem.incomingItem != null &&
                isWithinWindow(mem.observedAtEpochMs, nowMs, RECENT_OBSERVATION_WINDOW_MS)
        }
        val swapIncoming = recentSwap?.incoming ?: recentGearMem?.incomingItem
        val swapOutgoing = recentSwap?.outgoing ?: recentGearMem?.outgoingItem
        if (swapIncoming != null && swapOutgoing?.itemId != recentlyRetired?.itemId) {
            val inName = ItemDisplayResolver.displayName(swapIncoming, input.marketItems)
            val outName = swapOutgoing?.let { ItemDisplayResolver.displayName(it, input.marketItems) }
            val headline = when (swapIncoming.slot) {
                GearSlot.FEET -> "New boots? I was getting rather fond of the old ones."
                GearSlot.MAIN_HAND, GearSlot.OFF_HAND -> pickVariant(
                    listOf(
                        "New steel in hand—$inName looks right at home.",
                        "Swapped in $inName, I see. Let me update the page."
                    ),
                    "$seed|swap|${swapIncoming.itemId}"
                )
                GearSlot.RANGED -> "A fresh ranged piece in $inName. Tidy swap."
                else -> if (outName != null) {
                    "Spotted $inName taking over from $outName. Clean change."
                } else {
                    "Spotted $inName equipped on $shortName. Noted it down."
                }
            }
            val detail = buildString {
                if (outName != null) {
                    append("Replaced $outName with $inName in the ${swapIncoming.slot.label.lowercase(Locale.ROOT)} slot.")
                } else {
                    append("Observed $inName in the ${swapIncoming.slot.label.lowercase(Locale.ROOT)} slot.")
                }
                recentGearMem?.scoreDeltaPoints?.takeIf { it > 0.05 }?.let { pts ->
                    append(" Scored ${"%+.1f".format(pts)} pts at the time of observation.")
                }
            }
            list += LivingCompanionObservation(
                id = "comp.gear.$charKey.${swapIncoming.itemId}.${swapOutgoing?.itemId ?: 0}",
                observationKey = "companion|gear|$charKey|${swapIncoming.itemId}|${swapOutgoing?.itemId ?: 0}",
                kind = CompanionObservationKind.RECENT_GEAR_SWAP,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = headline,
                followUpDetail = detail,
                priority = 84,
                linkedMemoryId = recentGearMem?.id,
                linkedItemId = swapIncoming.itemId,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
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
                    toLv != null && toLv >= 60 -> "$mateName hit sixty. Worth a nod next time you cross paths."
                    toLv != null && toLv in 56..59 -> "$mateName's getting rather close to sixty."
                    toLv != null -> "$mateName's up to level $toLv in ${resolvedGuild.name}. Good to see movement in the hall."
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
                    reflectionTopic = CompanionReflectionTopic.JOURNEY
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
                        headline = "$mateName's getting rather close to sixty.",
                        followUpDetail = "Spotted $mateName at level ${nearSixtyMate.level} in ${resolvedGuild.name}'s roster.",
                        priority = 64,
                        reflectionTopic = CompanionReflectionTopic.JOURNEY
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
            list += LivingCompanionObservation(
                id = "comp.prof.$charKey.${recentProfMem.id}",
                observationKey = "companion|prof|${recentProfMem.id}",
                kind = CompanionObservationKind.PROFESSION_MILESTONE,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = "${recentProfMem.headline}. Hands are getting steadier.",
                followUpDetail = recentProfMem.caption.ifBlank { "Recorded in $shortName's Sketchbook." },
                priority = 76,
                linkedMemoryId = recentProfMem.id,
                reflectionTopic = CompanionReflectionTopic.MILESTONE
            )
        }

        // 6. Currently equipped long-serving item (honest notebook phrasing, never claiming uninterrupted use)
        val topActiveLongServing = heroTenure
            .filter { it.isLongServingActive }
            .sortedWith(
                compareByDescending<EquipmentTenureRecord> {
                    it.lastSlot == GearSlot.MAIN_HAND || it.lastSlot == GearSlot.RANGED
                }
                    .thenByDescending { it.levelsObservedSpan }
                    .thenByDescending { it.durationObservedMs }
            )
            .firstOrNull()
        if (topActiveLongServing != null) {
            val noun = slotFriendlyNoun(topActiveLongServing.lastSlot)
            val headline = when {
                topActiveLongServing.lastSlot == GearSlot.MAIN_HAND || topActiveLongServing.lastSlot == GearSlot.OFF_HAND ->
                    "That ${topActiveLongServing.itemName} has been in my notebook for quite a few pages."
                topActiveLongServing.levelsObservedSpan >= EquipmentTenureTracker.MIN_LONG_SERVING_LEVEL_SPAN ->
                    "Your ${topActiveLongServing.itemName} has been in my notes since level ${topActiveLongServing.firstObservedLevel}."
                else ->
                    "That $noun—${topActiveLongServing.itemName}—has turned up across quite a few pages now."
            }
            val detail = if (topActiveLongServing.levelsObservedSpan >= 2) {
                "Observed on $shortName from level ${topActiveLongServing.firstObservedLevel} up to level ${topActiveLongServing.lastObservedLevel} across ${topActiveLongServing.distinctObservationCount} check-ins."
            } else {
                val days = (topActiveLongServing.durationObservedMs / ONE_DAY_MS).coerceAtLeast(1L)
                "Observed on $shortName across $days days and ${topActiveLongServing.distinctObservationCount} check-ins."
            }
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
                headline = "From level ${baseline.firstSeenLevel} when I opened this ledger to level ${hero.level} now—$climbed levels on the page.",
                followUpDetail = "Everything between those covers was observed directly after your first check-in.",
                priority = 56,
                linkedMemoryId = heroMemories.firstOrNull()?.id,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
            )
        }

        val featuredKeepsake = heroKeepsakes.firstOrNull { !it.isBaselineSighting } ?: heroKeepsakes.firstOrNull()
        if (featuredKeepsake != null) {
            val isBaseline = featuredKeepsake.isBaselineSighting
            val headline = if (isBaseline) {
                "I've kept the ${featuredKeepsake.title} on the mantel since you first sat down here."
            } else {
                "Still fond of that ${featuredKeepsake.title} on the mantel."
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
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL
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
            .filter { it.isSignificantRetirement }
            .sortedByDescending { it.confirmedReplacedAtEpochMs ?: 0L }
            .take(2)
            .forEach { rec ->
                val linkedMem = heroMemories.firstOrNull { mem ->
                    mem.kind == SketchbookMemoryKind.GEAR_CHANGE &&
                        (mem.outgoingItem?.itemId == rec.itemId || mem.incomingItem?.itemId == rec.replacedByItemId)
                }
                recalls += LivingCompanionObservation(
                    id = "recall.retire.$charKey.${rec.itemId}",
                    observationKey = "recall|retire|$charKey|${rec.itemId}",
                    kind = CompanionObservationKind.LONG_SERVING_RETIRED,
                    evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                    headline = "Remember ${rec.itemName}? I had it in $shortName's notes from level ${rec.firstObservedLevel} to ${rec.lastObservedLevel}.",
                    followUpDetail = rec.replacedByItemName?.let { "Eventually gave way to $it." }
                        ?: "Retired after a long stretch in the ledger.",
                    priority = 90,
                    linkedMemoryId = linkedMem?.id,
                    linkedItemId = rec.replacedByItemId,
                    linkedTenureKey = rec.key,
                    reflectionTopic = CompanionReflectionTopic.EQUIPMENT_FAREWELL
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
                        "Still remember noting down: ${mem.headline}."
                    }
                }
                SketchbookMemoryKind.GEAR_CHANGE -> {
                    val inName = mem.incomingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                    val outName = mem.outgoingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                    when {
                        inName != null && outName != null -> "That swap from $outName to $inName is still tucked in my sketchbook."
                        inName != null -> "Still have the sketch of $shortName picking up $inName."
                        else -> "I kept a page for ${mem.headline}."
                    }
                }
                SketchbookMemoryKind.PROFESSION_MILESTONE,
                SketchbookMemoryKind.PROFESSION_GAIN -> "Still remember noting down ${mem.headline}."
                SketchbookMemoryKind.BANK_INSIGHT -> "I kept a ledger note on ${mem.headline}."
                SketchbookMemoryKind.FRIEND_PAIRED -> "Good company in the book—${mem.headline}."
            }
            recalls += LivingCompanionObservation(
                id = "recall.mem.${mem.id}",
                observationKey = "recall|mem|${mem.id}",
                kind = CompanionObservationKind.JOURNEY_MEMORY,
                evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
                headline = headline,
                followUpDetail = mem.caption.takeIf { it.isNotBlank() },
                priority = 80 - idx,
                linkedMemoryId = mem.id,
                linkedItemId = mem.incomingItem?.itemId,
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL
            )
        }

        // Keepsakes (honest baseline vs earned)
        heroKeepsakes.take(2).forEachIndexed { idx, ks ->
            val headline = if (ks.isBaselineSighting) {
                "That ${ks.title} on the mantel was already yours when we first met—still glad to keep it dusted."
            } else {
                "Every time I glance at the ${ks.title} on the mantel, it brings that page right back."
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
                reflectionTopic = CompanionReflectionTopic.MEMORY_RECALL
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
                followUpDetail = "Quiet miles still count.",
                priority = 60,
                linkedMemoryId = heroMemories.lastOrNull()?.id,
                reflectionTopic = CompanionReflectionTopic.JOURNEY
            )
        }

        // Rotate deterministically by seed slightly while keeping top priority first.
        return recalls.distinctBy { it.observationKey }
    }

    private fun buildTodaySuggestions(
        input: LivingCompanionInput,
        hero: ForeverCharacter
    ): List<CompanionTodaySuggestion> {
        val suggestions = mutableListOf<CompanionTodaySuggestion>()

        // 1. Verified AH gear upgrade candidate (no invented DPS or prices)
        val topUpgrade = input.campfireGearFinds.firstOrNull { it.metricDelta > 0.05 }
        if (topUpgrade != null) {
            val itemName = ItemDisplayResolver.displayOfferName(topUpgrade, input.marketItems)
            val priceText = topUpgrade.ahPriceCopper?.takeIf { it > 0L }?.let { formatCopperCompact(it) }
            val why = buildString {
                append("${topUpgrade.item.slot.label} scored ${"%+.1f".format(topUpgrade.metricDelta)} ${topUpgrade.metricUnit} for your current setup")
                if (priceText != null) append(" at $priceText on the last scan.") else append(".")
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_gear_${topUpgrade.item.itemId}",
                title = "Check $itemName",
                whyRelevant = why,
                actionLabel = "Inspect item",
                action = CompanionSuggestionAction.OpenItemSheet(topUpgrade.item.itemId, itemName),
                caveat = if (input.isOffline) "Offline — using your last saved scan." else null
            )
        }

        // 2. Verified Attune next step (when available and actionable)
        val attune = input.attuneEvaluation
        if (attune is AttuneCampfireEvaluation.VerifiedStepAvailable) {
            val why = buildString {
                append("${attune.chain.chainName}: ${attune.nextStep.questTitle} (${attune.completedCount}/${attune.totalCount} steps done).")
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_attune_${attune.chain.chainId}",
                title = "Continue ${attune.chain.chainName}",
                whyRelevant = why,
                actionLabel = "Open steps",
                action = CompanionSuggestionAction.OpenAttuneBreakdown,
                caveat = if (attune.isStale) "Survey is stale (${attune.surveyAgeLabel}); re-sync Attune.lua if you've progressed." else null
            )
        }

        // 3. Watched item market alert
        val topAlert = input.marketRadarSummary.alerts.firstOrNull()
        if (topAlert != null && suggestions.size < 3) {
            val priceNow = formatCopperCompact(topAlert.currentBuyoutCopper)
            val alertKindText = when (topAlert.kind) {
                MarketAlertKind.UNDERPRICED_SNIPE -> "Dip spotted at $priceNow (${"%+.0f".format(topAlert.pctVsBaseline)}% ${topAlert.baselineSource.shortLabel})."
                MarketAlertKind.OVERPRICED_SPIKE -> "Spike spotted at $priceNow (${"%+.0f".format(topAlert.pctVsBaseline)}% ${topAlert.baselineSource.shortLabel})."
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_watch_${topAlert.itemId}",
                title = "Check watched ${topAlert.itemName}",
                whyRelevant = alertKindText,
                actionLabel = "View watch",
                action = CompanionSuggestionAction.OpenWatchItem(topAlert.itemId),
                caveat = if (input.isOffline) "Based on cached market quotes." else null
            )
        }

        // 4. Verified profitable craft matching active character
        val topCraft = input.craftGoldOpportunities
            .firstOrNull { (it.estimatedEconomicMarginCopper ?: 0L) > 0L && it.readiness == OpportunityReadiness.READY_NOW }
            ?: input.craftGoldOpportunities.firstOrNull { (it.estimatedEconomicMarginCopper ?: 0L) > 0L }
        if (topCraft != null && suggestions.size < 3) {
            val marginCopper = topCraft.estimatedEconomicMarginCopper ?: 0L
            val margin = formatCopperCompact(marginCopper)
            val ownedMatchCount = topCraft.reagents.count { it.ownedQty > 0 }
            val ownedNote = if (ownedMatchCount > 0) {
                " You already have $ownedMatchCount of the materials in your snapshot."
            } else {
                ""
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_craft_${topCraft.spec.finishedItemId}",
                title = "Look at ${topCraft.spec.name}",
                whyRelevant = "Last market snapshot showed $margin est. margin (${topCraft.spec.profession}).$ownedNote",
                actionLabel = "Open craft",
                action = CompanionSuggestionAction.OpenCraft(
                    recipeId = topCraft.spec.finishedItemId,
                    recipeName = topCraft.spec.name,
                    isTransmute = topCraft.spec.cooldownMinutes != null
                ),
                caveat = if (input.isOffline) "Prices are from your last cached AH scan." else null
            )
        }

        // 5. Verified farm opportunity (strictly verified zone/drop observation, zero invented gold/hr)
        val topFarm = input.farmGoldOpportunities.firstOrNull()
        if (topFarm != null && suggestions.size < 3) {
            val zone = topFarm.dropObservation.zone.ifBlank { topFarm.dropObservation.sourceName }
            val why = if (zone.isNotBlank()) {
                "${topFarm.spec.primaryItemName} drops in $zone (verified against your current market snapshot)."
            } else {
                "${topFarm.spec.primaryItemName} is tracked in your local farm snapshot."
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_farm_${topFarm.spec.primaryItemId}",
                title = "Consider ${topFarm.spec.primaryItemName}",
                whyRelevant = why,
                actionLabel = "Inspect item",
                action = CompanionSuggestionAction.OpenItemSheet(
                    itemId = topFarm.spec.primaryItemId,
                    itemName = topFarm.spec.primaryItemName
                )
            )
        }

        // 6. Profession progression check when under 300
        val levelingProf = input.activeProfessions
            .firstOrNull { it.skillLevel in 1..299 }
        if (levelingProf != null && suggestions.size < 3) {
            suggestions += CompanionTodaySuggestion(
                id = "today_prof_${levelingProf.name.lowercase(Locale.ROOT)}",
                title = "Work on ${levelingProf.name}",
                whyRelevant = "Currently at ${levelingProf.skillLevel}/300—check recipe costs before buying mats.",
                actionLabel = "Open Gold",
                action = CompanionSuggestionAction.OpenGoldSegment(MakeGoldSegment.PROFESSIONS)
            )
        }

        // 7. Guild check-in if followed guild has near-level or active members
        val guild = input.guildSelection?.resolvedGuild
        if (guild != null && suggestions.size < 3) {
            val nearPeer = guild.latest?.members.orEmpty()
                .firstOrNull { !it.name.equals(hero.name, ignoreCase = true) && kotlin.math.abs(it.level - hero.level) <= 4 }
            val why = if (nearPeer != null) {
                "${nearPeer.name} (Lv ${nearPeer.level}) is right around your level in ${guild.name}."
            } else {
                "See how ${guild.name}'s roster has been moving since your last check."
            }
            suggestions += CompanionTodaySuggestion(
                id = "today_guild_${guild.guildKey}",
                title = "Check in on ${guild.name}",
                whyRelevant = why,
                actionLabel = "Open Guild",
                action = CompanionSuggestionAction.OpenGuildTab
            )
        }

        // 8. Honest fallback if very little local data is present yet
        if (suggestions.isEmpty()) {
            suggestions += CompanionTodaySuggestion(
                id = "today_gear_review",
                title = "Review ${firstWordName(hero.name)}'s gear",
                whyRelevant = "Check your current slots and scan AH upgrades whenever you're ready.",
                actionLabel = "Open Gear",
                action = CompanionSuggestionAction.OpenGearTab
            )
            if (input.sketchbookMemories.isNotEmpty() || input.hearthKeepsakes.isNotEmpty()) {
                suggestions += CompanionTodaySuggestion(
                    id = "today_sketchbook",
                    title = "Flip through the Sketchbook",
                    whyRelevant = "All your recorded pages and keepsakes are ready offline.",
                    actionLabel = "Open Sketchbook",
                    action = CompanionSuggestionAction.OpenSketchbook
                )
            }
        }

        return suggestions.take(3)
    }

    private fun buildTodayIntroLine(
        shortName: String,
        suggestions: List<CompanionTodaySuggestion>,
        isOffline: Boolean
    ): String = when {
        suggestions.isEmpty() -> "Nothing urgent on the board for $shortName. Take the road you fancy."
        isOffline -> "Here's what stood out from my last saved notes while we're offline:"
        suggestions.size == 1 -> "One thing caught my eye for $shortName today:"
        else -> "A couple of sensible ideas from $shortName's ledger today:"
    }

    private fun slotFriendlyNoun(slot: GearSlot): String = when (slot) {
        GearSlot.MAIN_HAND -> "weapon"
        GearSlot.OFF_HAND -> "off-hand"
        GearSlot.RANGED -> "ranged piece"
        GearSlot.FEET -> "pair of boots"
        GearSlot.HANDS -> "pair of gloves"
        GearSlot.FINGER_1, GearSlot.FINGER_2 -> "ring"
        GearSlot.TRINKET_1, GearSlot.TRINKET_2 -> "trinket"
        GearSlot.BACK -> "cloak"
        GearSlot.HEAD -> "helm"
        else -> slot.label.lowercase(Locale.ROOT)
    }

    private fun isWithinWindow(observedMs: Long, nowMs: Long, windowMs: Long): Boolean {
        if (observedMs <= 0L) return false
        if (nowMs <= 0L) return true
        return observedMs <= nowMs + 60_000L && (nowMs - observedMs) <= windowMs
    }

    private fun firstWordName(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "friend" } }

    private fun formatCopperCompact(copper: Long): String {
        val absVal = kotlin.math.abs(copper)
        val sign = if (copper < 0L) "-" else ""
        val gold = absVal / 10_000L
        val silver = (absVal % 10_000L) / 100L
        val remCopper = absVal % 100L
        return when {
            gold > 0L && silver > 0L -> "$sign${gold}g ${silver}s"
            gold > 0L -> "$sign${gold}g"
            silver > 0L -> "$sign${silver}s"
            else -> "$sign${remCopper}c"
        }
    }

    private fun pickVariant(options: List<String>, seed: String): String {
        if (options.isEmpty()) return ""
        val idx = (seed.hashCode() and 0x7fffffff) % options.size
        return options[idx]
    }
}
