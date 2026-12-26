package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.formatRelativeAge
import java.util.Locale

/**
 * Prerequisite evaluation mode for an [AttuneStepDefinition]'s [prerequisiteStepKeys].
 * - [ALL]: Every listed prerequisite must be satisfied (`AND` semantics; default for linear chains).
 * - [ANY]: Any single listed prerequisite satisfies the gate (`OR` semantics; alternative branches).
 */
enum class AttunePrerequisiteMode {
    ALL,
    ANY
}

/**
 * Single verified step in a World of Warcraft: Forever Attune chain.
 *
 * All fields must come from verified Forever Attune addon definitions — never guessed from
 * SavedVariables numeric step keys alone.
 */
data class AttuneStepDefinition(
    val stepKey: String,
    val questTitle: String,
    val actionSummary: String,
    val minLevel: Int,
    val questId: Int? = null,
    val giverHint: String? = null,
    val factionGate: WowFaction? = null,
    val prerequisiteStepKeys: List<String> = emptyList(),
    val stepKind: AttuneStepKind? = null,
    val refType: AttuneStepRefType? = null,
    val refId: Int? = null,
    val zoneName: String? = null,
    val classGate: WowClass? = null,
    val allowedClasses: Set<WowClass> = emptySet(),
    val directions: String? = null,
    val prerequisiteMode: AttunePrerequisiteMode = AttunePrerequisiteMode.ALL,
    val isOrChoice: Boolean = false,
    val stage: Int? = null
) {
    fun matchesClass(wowClass: WowClass): Boolean =
        (classGate == null || classGate == wowClass) &&
            (allowedClasses.isEmpty() || wowClass in allowedClasses)
}

/**
 * Verified Forever Attune chain definition used by [AttuneCampfirePlanner].
 */
data class AttuneChainDefinition(
    val chainId: String,
    val chainName: String,
    val minLevel: Int,
    val factionGate: WowFaction? = null,
    val verifiedSource: String,
    val steps: List<AttuneStepDefinition>,
    val classGate: WowClass? = null,
    val allowedClasses: Set<WowClass> = emptySet(),
    val maxLevel: Int? = null,
    val groupName: String? = null,
    val recommendedMinLevel: Int? = null,
    val recommendedMaxLevel: Int? = null
) {
    fun matchesClass(wowClass: WowClass): Boolean =
        (classGate == null || classGate == wowClass) &&
            (allowedClasses.isEmpty() || wowClass in allowedClasses)
}

/**
 * Per-chain diagnostic snapshot returned by [AttuneCampfirePlanner.diagnoseAll] to inspect exact
 * included vs. excluded chains, resolved level ranges, and grey-XP/completion decisions.
 */
data class AttuneChainDiagnostic(
    val chainId: String,
    val chainName: String,
    val effectiveMinLevel: Int,
    val effectiveMaxLevel: Int,
    val isDungeonChain: Boolean,
    val included: Boolean,
    val reason: String
)

/**
 * Registry of verified Forever Attune definitions bundled in Maru.
 *
 * Intentionally `null` until Forever's Attune addon data file (e.g. `Attune_Data.lua` or the data
 * Lua file(s) declared in `Attune.toc`) is attached and verified against `Attune_DB` version
 * `16001-52`. SavedVariables (`Attune.lua`) only stores numeric IDs and never supplies quest
 * titles, level/faction gates, or prerequisite edges.
 */
object AttuneForeverCatalog {
    val verifiedChain: AttuneChainDefinition? = null
}

sealed interface AttuneCharacterMatch {
    data class Matched(val record: AttuneToonRecord) : AttuneCharacterMatch
    data class Ambiguous(val reason: String, val candidateCount: Int) : AttuneCharacterMatch
    object NotFound : AttuneCharacterMatch
}

enum class AttuneStepState {
    DONE,
    READY_NEXT,
    LOCKED_PREREQ,
    LOCKED_LEVEL
}

data class EvaluatedAttuneStep(
    val step: AttuneStepDefinition,
    val state: AttuneStepState,
    val missingPrereqTitles: List<String> = emptyList(),
    val prerequisiteMode: AttunePrerequisiteMode = step.prerequisiteMode,
    val isAlternativePath: Boolean = false,
    val pathQualifier: String? = null,
    val isReputationGoal: Boolean = false,
    val isRecommended: Boolean = false
)

sealed interface AttuneCampfireEvaluation {
    val shouldShowCampfireCard: Boolean

    object Hidden : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    data class AmbiguousMatch(
        val characterName: String,
        val reason: String
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true
    }

    data class AwaitingVerifiedDefinitions(
        val characterName: String,
        val surveyAgeLabel: String,
        val surveyEpochMs: Long?,
        val isStale: Boolean,
        val completedStepCount: Int,
        val trackedChainCount: Int,
        val addonVersion: String?
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true
    }

    data class VerifiedStepAvailable(
        val chain: AttuneChainDefinition,
        val nextStep: AttuneStepDefinition,
        val steps: List<EvaluatedAttuneStep>,
        val completedCount: Int,
        val totalCount: Int,
        val surveyAgeLabel: String,
        val surveyEpochMs: Long?,
        val isStale: Boolean,
        val otherChains: List<VerifiedStepAvailable> = emptyList(),
        val hasSyncedProgress: Boolean = true,
        val characterName: String = "",
        val characterLevel: Int = 0,
        val hasAlternativePaths: Boolean = false,
        val alternativePathCount: Int = 0,
        val readyAlternativeCount: Int = 0,
        val readyRepGoalCount: Int = 0,
        val hasVerifiedLowerCostHigherRep: Boolean = false,
        val recommendationHeadline: String? = null,
        val recommendationNote: String? = null
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true

        val allEligibleChains: List<VerifiedStepAvailable>
            get() = listOf(this) + otherChains
    }

    data class Completed(val chainName: String) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    data class UnderLeveled(
        val chainName: String,
        val requiredLevel: Int,
        val characterLevel: Int
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    data class OutLeveled(
        val chainName: String,
        val chainLevel: Int,
        val characterLevel: Int
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    /**
     * All non-completed chains for the active character are grey-XP / out-leveled and none are
     * currently locally skipped. Shown distinctly from [AllLocallySkipped].
     */
    data class NoXpWorthyRemaining(
        val characterName: String,
        val characterLevel: Int,
        val outLeveledCount: Int,
        val completedCount: Int = 0
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true
    }

    data class Skipped(val chainName: String) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    /**
     * All otherwise eligible Attune chains for the active character were skipped locally in Maru.
     * Kept visible as a compact card so the user can restore them in one tap.
     */
    data class AllLocallySkipped(
        val skippedCount: Int,
        val skippedChainNames: List<String> = emptyList()
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true
    }

    data class FactionMismatch(val chainName: String) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }

    data class NoVerifiedReadyStep(
        val chainName: String,
        val reason: String
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
    }
}

/**
 * Pure Kotlin matcher and verified multi-chain evaluator for Attune on Campfire.
 *
 * Enforces:
 * - Strict exact character matching with ambiguity withholding (since `Attune.lua` lacks realm/region).
 * - Prerequisite, level, faction, class, and skip verification (a raw `next` key alone is never sufficient).
 * - Stale-survey framing so old records are never shown as current actions.
 * - Multi-dungeon / multi-character filtering with an honest fallback when a character has no synced
 *   `Attune.lua` record yet.
 * - Hiding completed and under-leveled chains on Campfire.
 */
object AttuneCampfirePlanner {

    const val DEFAULT_STALE_SURVEY_THRESHOLD_MS: Long = 7L * 24L * 60L * 60L * 1000L

    fun surveyEpochMs(record: AttuneToonRecord): Long? =
        record.surveyEpochSec.takeIf { it > 0L }?.times(1000L)

    fun isSurveyStale(
        record: AttuneToonRecord,
        nowMs: Long,
        staleThresholdMs: Long = DEFAULT_STALE_SURVEY_THRESHOLD_MS
    ): Boolean {
        val surveyMs = surveyEpochMs(record) ?: return true
        val ageMs = nowMs - surveyMs
        return ageMs > staleThresholdMs
    }

    fun formatSurveyAge(record: AttuneToonRecord, nowMs: Long): String {
        val surveyMs = surveyEpochMs(record) ?: return "Survey time unknown"
        if (surveyMs > nowMs + 5L * 60L * 1000L) {
            return "Survey timestamp ahead of device clock"
        }
        return "Surveyed ${formatRelativeAge(surveyMs, nowMs)}"
    }

    fun matchCharacter(
        snapshot: AttuneSnapshot?,
        character: ForeverCharacter?
    ): AttuneCharacterMatch {
        if (snapshot == null || !snapshot.hasUsableData || character == null) {
            return AttuneCharacterMatch.NotFound
        }
        val (targetBaseName, targetRealm) = SavedVariablesIdentity.splitCharacterRealmKey(character.name)
        val targetNorm = SavedVariablesIdentity.normalizeCharacterName(targetBaseName)
        if (targetNorm.isEmpty()) return AttuneCharacterMatch.NotFound

        val nameMatches = snapshot.toons.filter { toon ->
            val keyName = SavedVariablesIdentity.splitCharacterRealmKey(toon.tableKey).first
            SavedVariablesIdentity.normalizeCharacterName(toon.name) == targetNorm ||
                SavedVariablesIdentity.normalizeCharacterName(keyName) == targetNorm ||
                SavedVariablesIdentity.normalizeCharacterName(toon.tableKey) == targetNorm
        }
        if (nameMatches.isEmpty()) return AttuneCharacterMatch.NotFound

        val targetRealmNorm = SavedVariablesIdentity.normalizeRealmKey(targetRealm)
        val compatible = nameMatches.filter { toon ->
            val classOk = toon.wowClass == null || toon.wowClass == character.wowClass
            val factionOk = toon.faction == null || toon.faction == character.faction
            val regionOk = toon.region == null || toon.region == character.region
            val toonRealmNorm = SavedVariablesIdentity.normalizeRealmKey(toon.realm)
            val realmOk = toonRealmNorm.isEmpty() || targetRealmNorm.isEmpty() || toonRealmNorm == targetRealmNorm
            classOk && factionOk && regionOk && realmOk
        }

        if (compatible.isEmpty()) {
            val sample = nameMatches.first()
            val mismatchBits = buildList {
                if (sample.wowClass != null && sample.wowClass != character.wowClass) {
                    add("class ${sample.wowClass.displayName} vs ${character.wowClass.displayName}")
                }
                if (sample.faction != null && sample.faction != character.faction) {
                    add("faction ${sample.faction.label} vs ${character.faction.label}")
                }
                if (sample.region != null && sample.region != character.region) {
                    add("region ${sample.region.name} vs ${character.region.name}")
                }
                val sampleRealmNorm = SavedVariablesIdentity.normalizeRealmKey(sample.realm)
                if (sampleRealmNorm.isNotEmpty() && targetRealmNorm.isNotEmpty() && sampleRealmNorm != targetRealmNorm) {
                    add("realm ${sample.realm} vs $targetRealm")
                }
            }.joinToString(", ")
            val detail = if (mismatchBits.isNotEmpty()) " ($mismatchBits)" else ""
            return AttuneCharacterMatch.Ambiguous(
                reason = "Attune.lua has a same-name record for ${character.name} with different traits$detail.",
                candidateCount = nameMatches.size
            )
        }

        if (nameMatches.size > 1) {
            val explicitOwners = compatible.filter { it.isExplicitOwner }
            if (explicitOwners.size == 1 && compatible.size == 1) {
                return AttuneCharacterMatch.Matched(explicitOwners.first())
            }
            if (explicitOwners.size == 1 && compatible.size == nameMatches.size) {
                return AttuneCharacterMatch.Matched(explicitOwners.first())
            }
            return AttuneCharacterMatch.Ambiguous(
                reason = "Multiple Attune.lua entries share the name ${character.name} without a unique owner/realm match.",
                candidateCount = nameMatches.size
            )
        }

        val only = compatible.first()
        if (only.isSurveyedNonOwner) {
            return AttuneCharacterMatch.Ambiguous(
                reason = "The Attune.lua record for ${character.name} is marked as a surveyed guildmate (owner = 0), not your character.",
                candidateCount = 1
            )
        }

        return AttuneCharacterMatch.Matched(only)
    }

    fun evaluate(
        snapshot: AttuneSnapshot?,
        character: ForeverCharacter?,
        chainDefinition: AttuneChainDefinition? = AttuneForeverCatalog.verifiedChain,
        nowMs: Long,
        staleThresholdMs: Long = DEFAULT_STALE_SURVEY_THRESHOLD_MS
    ): AttuneCampfireEvaluation {
        if (snapshot == null || !snapshot.hasUsableData || character == null) {
            return AttuneCampfireEvaluation.Hidden
        }

        val record = when (val match = matchCharacter(snapshot, character)) {
            AttuneCharacterMatch.NotFound -> return AttuneCampfireEvaluation.Hidden
            is AttuneCharacterMatch.Ambiguous -> return AttuneCampfireEvaluation.AmbiguousMatch(
                characterName = character.name,
                reason = match.reason
            )
            is AttuneCharacterMatch.Matched -> match.record
        }

        val surveyMs = surveyEpochMs(record)
        val surveyAgeLabel = formatSurveyAge(record, nowMs)
        val stale = isSurveyStale(record, nowMs, staleThresholdMs)

        if (chainDefinition == null) {
            return AttuneCampfireEvaluation.AwaitingVerifiedDefinitions(
                characterName = character.name,
                surveyAgeLabel = surveyAgeLabel,
                surveyEpochMs = surveyMs,
                isStale = stale,
                completedStepCount = record.doneSteps.size,
                trackedChainCount = record.attunedPercentages.count { it.value > 0 },
                addonVersion = record.addonVersion.ifBlank { snapshot.addonVersion }
            )
        }

        return evaluateSingleChainForSyncedRecord(
            record = record,
            character = character,
            chainDefinition = chainDefinition,
            surveyAgeLabel = surveyAgeLabel,
            surveyMs = surveyMs,
            stale = stale
        )
    }

    /**
     * Evaluates all verified chains in [chains] for [character], supporting every character on the
     * roster across levels, classes, and factions:
     * - When [character] matches an owned `Attune.lua` record, evaluates every chain against their
     *   synced completion/skip progress and ranks in-progress and level-appropriate dungeons first.
     * - When [character] has an ambiguous `Attune.lua` match (e.g. surveyed guildmate or trait
     *   conflict), withholds recommendations cleanly.
     * - When [character] has no synced `Attune.lua` record yet (or no `Attune.lua` is linked) but
     *   verified [chains] are imported, surfaces eligible starting dungeons for their level, class,
     *   and faction with `hasSyncedProgress = false` so Campfire stays helpful on alts.
     */
    fun evaluateAll(
        snapshot: AttuneSnapshot?,
        character: ForeverCharacter?,
        chains: List<AttuneChainDefinition>,
        nowMs: Long,
        staleThresholdMs: Long = DEFAULT_STALE_SURVEY_THRESHOLD_MS,
        locallySkippedChainIds: Set<String> = emptySet()
    ): AttuneCampfireEvaluation {
        if (character == null) return AttuneCampfireEvaluation.Hidden

        val uniqueChains = chains.distinctBy { it.chainId.trim() }
        val normalizedLocallySkipped = locallySkippedChainIds
            .mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            .toSet()
        // Filter locally skipped chains from the full candidate pool FIRST — before evaluating,
        // ranking, or selecting the active proposal.
        val candidateChains = if (normalizedLocallySkipped.isEmpty()) {
            uniqueChains
        } else {
            uniqueChains.filterNot { it.chainId.trim() in normalizedLocallySkipped }
        }

        val hasSnapshot = snapshot != null && snapshot.hasUsableData
        if (hasSnapshot) {
            when (val match = matchCharacter(snapshot, character)) {
                is AttuneCharacterMatch.Ambiguous -> {
                    return AttuneCampfireEvaluation.AmbiguousMatch(
                        characterName = character.name,
                        reason = match.reason
                    )
                }
                is AttuneCharacterMatch.Matched -> {
                    val record = match.record
                    val surveyMs = surveyEpochMs(record)
                    val surveyAgeLabel = formatSurveyAge(record, nowMs)
                    val stale = isSurveyStale(record, nowMs, staleThresholdMs)

                    if (uniqueChains.isEmpty()) {
                        return AttuneCampfireEvaluation.AwaitingVerifiedDefinitions(
                            characterName = character.name,
                            surveyAgeLabel = surveyAgeLabel,
                            surveyEpochMs = surveyMs,
                            isStale = stale,
                            completedStepCount = record.doneSteps.size,
                            trackedChainCount = record.attunedPercentages.count { it.value > 0 },
                            addonVersion = record.addonVersion.ifBlank { snapshot!!.addonVersion }
                        )
                    }

                    val perChain = candidateChains.mapIndexed { idx, chain ->
                        idx to evaluateSingleChainForSyncedRecord(
                            record = record,
                            character = character,
                            chainDefinition = chain,
                            surveyAgeLabel = surveyAgeLabel,
                            surveyMs = surveyMs,
                            stale = stale
                        )
                    }
                    val ready = perChain.mapNotNull { (idx, eval) ->
                        (eval as? AttuneCampfireEvaluation.VerifiedStepAvailable)
                            ?.takeUnless { it.totalCount > 0 && it.completedCount >= it.totalCount }
                            ?.let { idx to it }
                    }
                    val effectiveLevel = character.level.takeIf { it > 0 } ?: record.level
                    if (ready.isNotEmpty()) {
                        val ranked = deduplicateIdenticalEvaluations(rankEligibleChains(ready, record, effectiveLevel))
                        val primary = ranked.first()
                        return primary.copy(otherChains = ranked.drop(1))
                    }
                    // Only surface AllLocallySkipped when zero eligible unskipped chains remain.
                    val locallySkippedNames = if (normalizedLocallySkipped.isNotEmpty()) {
                        uniqueChains.filter { it.chainId.trim() in normalizedLocallySkipped }
                            .filter { chain ->
                                val skippedEval = evaluateSingleChainForSyncedRecord(
                                    record = record,
                                    character = character,
                                    chainDefinition = chain,
                                    surveyAgeLabel = surveyAgeLabel,
                                    surveyMs = surveyMs,
                                    stale = stale
                                )
                                skippedEval is AttuneCampfireEvaluation.VerifiedStepAvailable &&
                                    !(skippedEval.totalCount > 0 && skippedEval.completedCount >= skippedEval.totalCount)
                            }
                            .map { it.chainName }
                    } else {
                        emptyList()
                    }
                    if (locallySkippedNames.isNotEmpty()) {
                        return AttuneCampfireEvaluation.AllLocallySkipped(
                            skippedCount = locallySkippedNames.size,
                            skippedChainNames = locallySkippedNames
                        )
                    }
                    return summarizeNoReadyChains(
                        evaluations = perChain.map { it.second },
                        characterName = character.name,
                        characterLevel = effectiveLevel
                    )
                }
                AttuneCharacterMatch.NotFound -> {
                    // Fall through to unsynced fallback below if verified chains are imported.
                }
            }
        }

        if (uniqueChains.isEmpty()) {
            return AttuneCampfireEvaluation.Hidden
        }

        // Unsynced-character fallback: show eligible starting chains for this character's level,
        // faction, and class with an explicit "no synced progress yet" state.
        val effectiveLevel = character.level.coerceAtLeast(1)
        val perChain = candidateChains.mapIndexed { idx, chain ->
            idx to evaluateSingleChainUnsynced(
                character = character,
                effectiveLevel = effectiveLevel,
                chainDefinition = chain
            )
        }
        val ready = perChain.mapNotNull { (idx, eval) ->
            (eval as? AttuneCampfireEvaluation.VerifiedStepAvailable)
                ?.takeUnless { it.totalCount > 0 && it.completedCount >= it.totalCount }
                ?.let { idx to it }
        }
        if (ready.isNotEmpty()) {
            val ranked = deduplicateIdenticalEvaluations(
                rankEligibleChains(ready, record = null, effectiveLevel = effectiveLevel)
            )
            val primary = ranked.first()
            return primary.copy(otherChains = ranked.drop(1))
        }
        // Only surface AllLocallySkipped when zero eligible unskipped chains remain.
        val locallySkippedNames = if (normalizedLocallySkipped.isNotEmpty()) {
            uniqueChains.filter { it.chainId.trim() in normalizedLocallySkipped }
                .filter { chain ->
                    val skippedEval = evaluateSingleChainUnsynced(
                        character = character,
                        effectiveLevel = effectiveLevel,
                        chainDefinition = chain
                    )
                    skippedEval is AttuneCampfireEvaluation.VerifiedStepAvailable &&
                        !(skippedEval.totalCount > 0 && skippedEval.completedCount >= skippedEval.totalCount)
                }
                .map { it.chainName }
        } else {
            emptyList()
        }
        if (locallySkippedNames.isNotEmpty()) {
            return AttuneCampfireEvaluation.AllLocallySkipped(
                skippedCount = locallySkippedNames.size,
                skippedChainNames = locallySkippedNames
            )
        }
        return summarizeNoReadyChains(
            evaluations = perChain.map { it.second },
            characterName = character.name,
            characterLevel = effectiveLevel
        )
    }

    /**
     * Evaluates every chain in [chains] for [character] and returns a structured diagnostic list
     * showing each chain's resolved level range (`effectiveMinLevel..effectiveMaxLevel`), whether
     * it was included or excluded, and the exact reason.
     */
    fun diagnoseAll(
        snapshot: AttuneSnapshot?,
        character: ForeverCharacter,
        chains: List<AttuneChainDefinition>,
        nowMs: Long,
        staleThresholdMs: Long = DEFAULT_STALE_SURVEY_THRESHOLD_MS,
        locallySkippedChainIds: Set<String> = emptySet()
    ): List<AttuneChainDiagnostic> {
        val uniqueChains = chains.distinctBy { it.chainId.trim() }
        val normalizedLocallySkipped = locallySkippedChainIds
            .mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            .toSet()

        val matchedRecord = if (snapshot != null && snapshot.hasUsableData) {
            (matchCharacter(snapshot, character) as? AttuneCharacterMatch.Matched)?.record
        } else {
            null
        }
        val surveyMs = matchedRecord?.let { surveyEpochMs(it) }
        val surveyAgeLabel = matchedRecord?.let { formatSurveyAge(it, nowMs) } ?: "No Attune.lua progress synced yet"
        val stale = matchedRecord?.let { isSurveyStale(it, nowMs, staleThresholdMs) } ?: false
        val effectiveLevel = if (matchedRecord != null) {
            character.level.takeIf { it > 0 } ?: matchedRecord.level.coerceAtLeast(1)
        } else {
            character.level.coerceAtLeast(1)
        }
        val greyCutoff = greyXpThresholdLevel(effectiveLevel)

        return uniqueChains.map { chain ->
            val applicableActionable = chain.steps.filter { step ->
                step.stepKind != AttuneStepKind.END &&
                    (step.factionGate == null || step.factionGate == character.faction) &&
                    step.matchesClass(character.wowClass)
            }
            val levelInfo = resolveChainLevelInfo(chain, applicableActionable)
            if (chain.chainId.trim() in normalizedLocallySkipped) {
                return@map AttuneChainDiagnostic(
                    chainId = chain.chainId,
                    chainName = chain.chainName,
                    effectiveMinLevel = levelInfo.effectiveMinLevel,
                    effectiveMaxLevel = levelInfo.effectiveMaxLevel,
                    isDungeonChain = levelInfo.isDungeonChain,
                    included = false,
                    reason = "Locally skipped"
                )
            }
            val eval = if (matchedRecord != null) {
                evaluateSingleChainForSyncedRecord(
                    record = matchedRecord,
                    character = character,
                    chainDefinition = chain,
                    surveyAgeLabel = surveyAgeLabel,
                    surveyMs = surveyMs,
                    stale = stale
                )
            } else {
                evaluateSingleChainUnsynced(
                    character = character,
                    effectiveLevel = effectiveLevel,
                    chainDefinition = chain
                )
            }
            val included = eval is AttuneCampfireEvaluation.VerifiedStepAvailable &&
                !(eval.totalCount > 0 && eval.completedCount >= eval.totalCount)
            val reason = when (eval) {
                is AttuneCampfireEvaluation.VerifiedStepAvailable ->
                    if (included) "Included (Lv ${levelInfo.effectiveMinLevel}..${levelInfo.effectiveMaxLevel}, next: ${eval.nextStep.questTitle})"
                    else "Completed (${eval.completedCount}/${eval.totalCount})"
                is AttuneCampfireEvaluation.OutLeveled ->
                    "Grey-XP (Lv ${levelInfo.effectiveMinLevel}..${levelInfo.effectiveMaxLevel} <= cutoff $greyCutoff for Lv $effectiveLevel)"
                is AttuneCampfireEvaluation.Completed -> "Completed"
                is AttuneCampfireEvaluation.UnderLeveled ->
                    "Under-leveled (requires Lv ${eval.requiredLevel}, hero Lv ${eval.characterLevel})"
                is AttuneCampfireEvaluation.Skipped -> "Skipped in Attune.lua"
                is AttuneCampfireEvaluation.FactionMismatch -> "Faction mismatch"
                is AttuneCampfireEvaluation.NoVerifiedReadyStep -> eval.reason
                else -> eval::class.simpleName ?: "Excluded"
            }
            AttuneChainDiagnostic(
                chainId = chain.chainId,
                chainName = chain.chainName,
                effectiveMinLevel = levelInfo.effectiveMinLevel,
                effectiveMaxLevel = levelInfo.effectiveMaxLevel,
                isDungeonChain = levelInfo.isDungeonChain,
                included = included,
                reason = reason
            )
        }
    }

    private fun evaluateSingleChainForSyncedRecord(
        record: AttuneToonRecord,
        character: ForeverCharacter,
        chainDefinition: AttuneChainDefinition,
        surveyAgeLabel: String,
        surveyMs: Long?,
        stale: Boolean
    ): AttuneCampfireEvaluation {
        if (chainDefinition.factionGate != null && chainDefinition.factionGate != character.faction) {
            return AttuneCampfireEvaluation.FactionMismatch(chainDefinition.chainName)
        }
        if (!chainDefinition.matchesClass(character.wowClass)) {
            val allowedLabel = if (chainDefinition.allowedClasses.isNotEmpty()) {
                chainDefinition.allowedClasses.joinToString("/") { it.displayName }
            } else {
                chainDefinition.classGate?.displayName ?: "another class"
            }
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "${chainDefinition.chainName} is specific to $allowedLabel."
            )
        }

        val normalizedChainId = chainDefinition.chainId.trim()
        if (normalizedChainId in record.skippedChains ||
            record.skippedChains.any { it.trim() == normalizedChainId }
        ) {
            return AttuneCampfireEvaluation.Skipped(chainDefinition.chainName)
        }

        val applicableSteps = chainDefinition.steps.filter { step ->
            (step.factionGate == null || step.factionGate == character.faction) &&
                step.matchesClass(character.wowClass)
        }
        if (applicableSteps.isEmpty()) {
            return AttuneCampfireEvaluation.FactionMismatch(chainDefinition.chainName)
        }

        val terminalSteps = applicableSteps.filter { it.stepKind == AttuneStepKind.END }
        val actionableSteps = applicableSteps.filter { it.stepKind != AttuneStepKind.END }
        if (actionableSteps.isEmpty()) {
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "No actionable steps defined for ${chainDefinition.chainName}."
            )
        }

        val reportedPct = record.attunedPercentages[normalizedChainId]
            ?: record.attunedPercentages.entries.firstOrNull { it.key.trim() == normalizedChainId }?.value
        val terminalDone = terminalSteps.any { it.stepKey in record.doneSteps }
        val allRawActionableDone = actionableSteps.all { it.stepKey in record.doneSteps }
        if ((reportedPct != null && reportedPct >= 100) || terminalDone || allRawActionableDone) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        val effectiveLevel = character.level.takeIf { it > 0 } ?: record.level
        val levelInfo = resolveChainLevelInfo(chainDefinition, actionableSteps)
        if (effectiveLevel < levelInfo.effectiveMinLevel) {
            return AttuneCampfireEvaluation.UnderLeveled(
                chainName = chainDefinition.chainName,
                requiredLevel = levelInfo.effectiveMinLevel,
                characterLevel = effectiveLevel
            )
        }

        val actionableStepKeys = actionableSteps.mapTo(mutableSetOf()) { it.stepKey }
        // Prerequisites belonging to opposite-faction/opposite-class steps of this chain do not
        // gate this character; unknown external prerequisites remain strictly enforced.
        val excludedChainStepKeys = chainDefinition.steps
            .mapTo(mutableSetOf()) { it.stepKey }
            .apply { removeAll(actionableStepKeys) }

        // Treat objectively met LEVEL gates as done even if the last Attune.lua survey predates
        // a recent level-up or has not populated that chain yet.
        val metLevelStepKeys = actionableSteps
            .filter { it.stepKind == AttuneStepKind.LEVEL && effectiveLevel >= it.minLevel }
            .mapTo(mutableSetOf()) { it.stepKey }
        val effectiveDoneSteps = if (metLevelStepKeys.isEmpty()) {
            record.doneSteps
        } else {
            record.doneSteps + metLevelStepKeys
        }

        // Also treat the chain as completed when a terminal END step's prerequisites are satisfied
        // (ALL for AND steps, ANY for OR steps). For linear chains with no alternative branches,
        // completing every actionable step also marks the chain done. For branching chains, rep
        // steps alone never satisfy a terminal END step that requires completing a quest branch.
        val hasAlternativePaths = detectHasAlternativePaths(terminalSteps, actionableSteps)
        val alternativeBranchKeys = computeAlternativeBranchKeys(terminalSteps, actionableSteps)
        val alternativePathCount = countAlternativePaths(terminalSteps, actionableSteps)
        val allEffectiveActionableDone = !hasAlternativePaths &&
            actionableSteps.all { it.stepKey in effectiveDoneSteps }
        val terminalPrereqsSatisfied = terminalSteps.any { terminal ->
            val relevantPrereqs = terminal.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            relevantPrereqs.isNotEmpty() && arePrereqsSatisfied(terminal, relevantPrereqs, effectiveDoneSteps)
        }
        if (allEffectiveActionableDone || terminalPrereqsSatisfied) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        // Enforce strict grey-XP ceiling filtering across the selector pool. Pre-endgame leveling
        // dungeons (whether Classic or Forever, and even with partial old quest progress in
        // `Attune.lua`) are always excluded once their effective ceiling is grey-XP for the hero.
        if (isChainGreyXp(levelInfo.effectiveMaxLevel, effectiveLevel) &&
            !shouldPreserveInProgressGreyXpChain(levelInfo, actionableSteps, record)
        ) {
            return AttuneCampfireEvaluation.OutLeveled(
                chainName = chainDefinition.chainName,
                chainLevel = levelInfo.effectiveMaxLevel,
                characterLevel = effectiveLevel
            )
        }

        val pathQualifiersByKey = computePathQualifiers(actionableSteps, alternativeBranchKeys)
        val titleByStepKey = actionableSteps.associate { step ->
            val qualifier = pathQualifiersByKey[step.stepKey]
            step.stepKey to if (qualifier != null) "${step.questTitle} ($qualifier)" else step.questTitle
        }
        val evaluatedSteps = actionableSteps.map { step ->
            val relevantPrereqs = step.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            val isAlt = step.stepKey in alternativeBranchKeys
            val qualifier = pathQualifiersByKey[step.stepKey]
            when {
                step.stepKey in effectiveDoneSteps ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.DONE,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )

                !arePrereqsSatisfied(step, relevantPrereqs, effectiveDoneSteps) -> {
                    val missingTitles = relevantPrereqs
                        .filter { it !in effectiveDoneSteps }
                        .map { key -> titleByStepKey[key] ?: "Step $key" }
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.LOCKED_PREREQ,
                        missingPrereqTitles = missingTitles,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )
                }

                effectiveLevel < step.minLevel ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.LOCKED_LEVEL,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )

                else ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.READY_NEXT,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )
            }
        }

        val completedCount = evaluatedSteps.count { it.state == AttuneStepState.DONE }
        if (!hasAlternativePaths && evaluatedSteps.isNotEmpty() && completedCount >= evaluatedSteps.size) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        val finalized = finalizeAlternativeRecommendations(
            evaluatedSteps = evaluatedSteps,
            actionableSteps = actionableSteps,
            terminalSteps = terminalSteps,
            preferredKeys = record.nextSteps,
            hasAlternativePaths = hasAlternativePaths
        )
        val readyStep = finalized.selectedStep
        if (readyStep == null) {
            val levelLockedStep = evaluatedSteps.firstOrNull { it.state == AttuneStepState.LOCKED_LEVEL }
            if (levelLockedStep != null) {
                return AttuneCampfireEvaluation.UnderLeveled(
                    chainName = chainDefinition.chainName,
                    requiredLevel = levelLockedStep.step.minLevel,
                    characterLevel = effectiveLevel
                )
            }
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "No step in ${chainDefinition.chainName} has all verified prerequisites completed."
            )
        }

        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chainDefinition,
            nextStep = readyStep.step,
            steps = finalized.steps,
            completedCount = completedCount,
            totalCount = finalized.steps.size,
            surveyAgeLabel = surveyAgeLabel,
            surveyEpochMs = surveyMs,
            isStale = stale,
            hasSyncedProgress = true,
            characterName = character.name,
            characterLevel = effectiveLevel,
            hasAlternativePaths = hasAlternativePaths,
            alternativePathCount = alternativePathCount,
            readyAlternativeCount = finalized.readyAlternativeCount,
            readyRepGoalCount = finalized.readyRepGoalCount,
            hasVerifiedLowerCostHigherRep = finalized.hasVerifiedLowerCostHigherRep,
            recommendationHeadline = finalized.recommendationHeadline,
            recommendationNote = finalized.recommendationNote
        )
    }

    private fun evaluateSingleChainUnsynced(
        character: ForeverCharacter,
        effectiveLevel: Int,
        chainDefinition: AttuneChainDefinition
    ): AttuneCampfireEvaluation {
        if (chainDefinition.factionGate != null && chainDefinition.factionGate != character.faction) {
            return AttuneCampfireEvaluation.FactionMismatch(chainDefinition.chainName)
        }
        if (!chainDefinition.matchesClass(character.wowClass)) {
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "${chainDefinition.chainName} is not available for ${character.wowClass.displayName}."
            )
        }

        val applicableSteps = chainDefinition.steps.filter { step ->
            (step.factionGate == null || step.factionGate == character.faction) &&
                step.matchesClass(character.wowClass)
        }
        if (applicableSteps.isEmpty()) {
            return AttuneCampfireEvaluation.FactionMismatch(chainDefinition.chainName)
        }

        val actionableSteps = applicableSteps.filter { it.stepKind != AttuneStepKind.END }
        if (actionableSteps.isEmpty()) {
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "No actionable steps defined for ${chainDefinition.chainName}."
            )
        }

        val levelInfo = resolveChainLevelInfo(chainDefinition, actionableSteps)
        if (effectiveLevel < levelInfo.effectiveMinLevel) {
            return AttuneCampfireEvaluation.UnderLeveled(
                chainName = chainDefinition.chainName,
                requiredLevel = levelInfo.effectiveMinLevel,
                characterLevel = effectiveLevel
            )
        }

        if (isChainGreyXp(levelInfo.effectiveMaxLevel, effectiveLevel)) {
            return AttuneCampfireEvaluation.OutLeveled(
                chainName = chainDefinition.chainName,
                chainLevel = levelInfo.effectiveMaxLevel,
                characterLevel = effectiveLevel
            )
        }

        val actionableStepKeys = actionableSteps.mapTo(mutableSetOf()) { it.stepKey }
        val excludedChainStepKeys = chainDefinition.steps
            .mapTo(mutableSetOf()) { it.stepKey }
            .apply { removeAll(actionableStepKeys) }

        // In unsynced fallback mode we never claim quest/kill progress, only objectively met LEVEL gates
        // so Lv 57 characters see the first real action step instead of "Reach level 48".
        val metLevelStepKeys = actionableSteps
            .filter { it.stepKind == AttuneStepKind.LEVEL && effectiveLevel >= it.minLevel }
            .mapTo(mutableSetOf()) { it.stepKey }

        val terminalSteps = applicableSteps.filter { it.stepKind == AttuneStepKind.END }
        val hasAlternativePaths = detectHasAlternativePaths(terminalSteps, actionableSteps)
        val alternativeBranchKeys = computeAlternativeBranchKeys(terminalSteps, actionableSteps)
        val alternativePathCount = countAlternativePaths(terminalSteps, actionableSteps)
        val pathQualifiersByKey = computePathQualifiers(actionableSteps, alternativeBranchKeys)
        val titleByStepKey = actionableSteps.associate { step ->
            val qualifier = pathQualifiersByKey[step.stepKey]
            step.stepKey to if (qualifier != null) "${step.questTitle} ($qualifier)" else step.questTitle
        }
        val evaluatedSteps = actionableSteps.map { step ->
            val relevantPrereqs = step.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            val isAlt = step.stepKey in alternativeBranchKeys
            val qualifier = pathQualifiersByKey[step.stepKey]
            when {
                step.stepKey in metLevelStepKeys ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.DONE,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )

                !arePrereqsSatisfied(step, relevantPrereqs, metLevelStepKeys) -> {
                    val missingTitles = relevantPrereqs
                        .filter { it !in metLevelStepKeys }
                        .map { key -> titleByStepKey[key] ?: "Step $key" }
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.LOCKED_PREREQ,
                        missingPrereqTitles = missingTitles,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )
                }

                effectiveLevel < step.minLevel ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.LOCKED_LEVEL,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )

                else ->
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.READY_NEXT,
                        prerequisiteMode = step.prerequisiteMode,
                        isAlternativePath = isAlt,
                        pathQualifier = qualifier
                    )
            }
        }

        val finalized = finalizeAlternativeRecommendations(
            evaluatedSteps = evaluatedSteps,
            actionableSteps = actionableSteps,
            terminalSteps = terminalSteps,
            preferredKeys = emptySet(),
            hasAlternativePaths = hasAlternativePaths
        )
        val readyStep = finalized.selectedStep
        if (readyStep == null) {
            val levelLockedStep = evaluatedSteps.firstOrNull { it.state == AttuneStepState.LOCKED_LEVEL }
            if (levelLockedStep != null) {
                return AttuneCampfireEvaluation.UnderLeveled(
                    chainName = chainDefinition.chainName,
                    requiredLevel = levelLockedStep.step.minLevel,
                    characterLevel = effectiveLevel
                )
            }
            return AttuneCampfireEvaluation.NoVerifiedReadyStep(
                chainName = chainDefinition.chainName,
                reason = "No starting step is ready for ${character.name} in ${chainDefinition.chainName}."
            )
        }

        val completedCount = evaluatedSteps.count { it.state == AttuneStepState.DONE }
        if (!hasAlternativePaths && evaluatedSteps.isNotEmpty() && completedCount >= evaluatedSteps.size) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chainDefinition,
            nextStep = readyStep.step,
            steps = finalized.steps,
            completedCount = completedCount,
            totalCount = finalized.steps.size,
            surveyAgeLabel = "No Attune.lua progress synced yet",
            surveyEpochMs = null,
            isStale = false,
            hasSyncedProgress = false,
            characterName = character.name,
            characterLevel = effectiveLevel,
            hasAlternativePaths = hasAlternativePaths,
            alternativePathCount = alternativePathCount,
            readyAlternativeCount = finalized.readyAlternativeCount,
            readyRepGoalCount = finalized.readyRepGoalCount,
            hasVerifiedLowerCostHigherRep = finalized.hasVerifiedLowerCostHigherRep,
            recommendationHeadline = finalized.recommendationHeadline,
            recommendationNote = finalized.recommendationNote
        )
    }

    private fun arePrereqsSatisfied(
        step: AttuneStepDefinition,
        relevantPrereqs: List<String>,
        doneSet: Set<String>
    ): Boolean {
        if (relevantPrereqs.isEmpty()) return true
        return when (step.prerequisiteMode) {
            AttunePrerequisiteMode.ANY -> relevantPrereqs.any { it in doneSet }
            AttunePrerequisiteMode.ALL -> relevantPrereqs.all { it in doneSet }
        }
    }

    private fun detectHasAlternativePaths(
        terminalSteps: List<AttuneStepDefinition>,
        actionableSteps: List<AttuneStepDefinition>
    ): Boolean = terminalSteps.any {
        it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1
    } || actionableSteps.any {
        it.isOrChoice || (it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1)
    }

    private fun countAlternativePaths(
        terminalSteps: List<AttuneStepDefinition>,
        actionableSteps: List<AttuneStepDefinition>
    ): Int {
        val terminalAny = terminalSteps.firstOrNull {
            it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1
        }
        if (terminalAny != null) {
            return terminalAny.prerequisiteStepKeys.distinct().size
        }
        val orChoiceCount = actionableSteps.count { it.isOrChoice }
        if (orChoiceCount > 1) return orChoiceCount
        val mergeAny = actionableSteps.firstOrNull {
            it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1
        }
        return mergeAny?.prerequisiteStepKeys?.distinct()?.size ?: 0
    }

    private fun computeAlternativeBranchKeys(
        terminalSteps: List<AttuneStepDefinition>,
        actionableSteps: List<AttuneStepDefinition>
    ): Set<String> {
        val stepByKey = actionableSteps.associateBy { it.stepKey }
        val result = linkedSetOf<String>()
        val anyGates = (terminalSteps + actionableSteps).filter {
            it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1
        }
        val sharedRootCandidates = mutableMapOf<String, Int>()
        val branchEntries = anyGates.flatMap { it.prerequisiteStepKeys }.distinct()
        if (branchEntries.isNotEmpty()) {
            // Walk upstream from each ANY branch entry; steps exclusive to fewer than all branches
            // belong to an alternative path (while shared roots like "Reach level 60" do not).
            val perBranchAncestors = branchEntries.map { entry ->
                val visited = linkedSetOf<String>()
                fun walk(k: String) {
                    if (!visited.add(k)) return
                    val step = stepByKey[k] ?: return
                    for (p in step.prerequisiteStepKeys) {
                        walk(p)
                    }
                }
                walk(entry)
                visited
            }
            perBranchAncestors.forEach { set ->
                set.forEach { key -> sharedRootCandidates[key] = (sharedRootCandidates[key] ?: 0) + 1 }
            }
            val branchCount = perBranchAncestors.size
            sharedRootCandidates.forEach { (key, count) ->
                if (count < branchCount) {
                    result += key
                }
            }
        }
        actionableSteps.forEach { if (it.isOrChoice) result += it.stepKey }
        return result
    }

    private val STANDING_QUALIFIER_WORDS = listOf(
        "Exalted", "Revered", "Honored", "Friendly", "Neutral"
    )

    private fun extractStandingQualifier(step: AttuneStepDefinition): String? {
        val text = "${step.questTitle} ${step.actionSummary}"
        return STANDING_QUALIFIER_WORDS.firstOrNull { word ->
            Regex("""\b$word\b""", RegexOption.IGNORE_CASE).containsMatchIn(text)
        }
    }

    private fun computePathQualifiers(
        actionableSteps: List<AttuneStepDefinition>,
        alternativeBranchKeys: Set<String>
    ): Map<String, String> {
        val stepByKey = actionableSteps.associateBy { it.stepKey }
        val groupedByTitle = actionableSteps.groupBy { it.questTitle.trim().lowercase(Locale.ROOT) }
        val qualifiers = mutableMapOf<String, String>()
        for ((_, group) in groupedByTitle) {
            if (group.size < 2) continue
            val candidateQualifiers = group.associate { step ->
                val repStanding = step.prerequisiteStepKeys
                    .mapNotNull { stepByKey[it] }
                    .firstOrNull { it.stepKind == AttuneStepKind.REP }
                    ?.let(::extractStandingQualifier)
                val fallback = step.directions
                    ?.let { dir ->
                        STANDING_QUALIFIER_WORDS.firstOrNull { word ->
                            Regex("""\b$word\b""", RegexOption.IGNORE_CASE).containsMatchIn(dir)
                        }
                    }
                    ?: step.zoneName?.takeIf { it.isNotBlank() && group.map { g -> g.zoneName }.distinct().size > 1 }
                    ?: step.questId?.let { "Quest #$it" }
                step.stepKey to (repStanding ?: fallback)
            }
            val usedLabels = candidateQualifiers.values.filterNotNull()
            if (usedLabels.size == group.size && usedLabels.distinct().size == usedLabels.size) {
                candidateQualifiers.forEach { (k, v) -> if (v != null) qualifiers[k] = v }
            } else {
                group.forEach { step ->
                    val label = candidateQualifiers[step.stepKey] ?: step.questId?.let { "Quest #$it" }
                    if (label != null && (step.stepKey in alternativeBranchKeys || group.size > 1)) {
                        qualifiers[step.stepKey] = label
                    }
                }
            }
        }
        return qualifiers
    }

    private val STANDING_RANK_BY_WORD = mapOf(
        "hated" to 1,
        "hostile" to 2,
        "unfriendly" to 3,
        "neutral" to 4,
        "friendly" to 5,
        "honored" to 6,
        "honoured" to 6,
        "revered" to 7,
        "exalted" to 8
    )

    private val EXPLICIT_NO_COST_REGEX = Regex(
        """\b(?:no\s+(?:material\s+|gold\s+|item\s+)?cost|no\s+materials?(?:\s+or\s+gold)?\s+(?:needed|required)|no\s+charge|at\s+no\s+cost|free\s+of\s+charge|for\s+free|free\s+at\b|0\s*(?:g|gold))\b|^\s*free[.!]?\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val GOLD_COST_REGEX = Regex("""\b(\d+)\s*(?:g|gold)\b""", RegexOption.IGNORE_CASE)

    private val MATERIAL_QTY_REGEX = Regex(
        """\b(\d{1,3})\s*x?\s+(?!gold\b|silver\b|copper\b|g\b|s\b|c\b|level\b|lv\b|min\b|minute|hour|day|week|player|man|slot|rep\b|reputation\b|point|yard|sec\b|second)([A-Z][A-Za-z'-]+(?:\s+[A-Za-z'-]+){0,3})"""
    )

    private val MATERIAL_PREFIX_EXCLUSIONS = Regex(
        """(?:level|lv|quest|stage|step|rank|tier|#)\s*$""",
        RegexOption.IGNORE_CASE
    )

    private val REP_WITH_FACTION_REGEX = Regex(
        """\bwith\s+([A-Za-z0-9' -]+)""",
        RegexOption.IGNORE_CASE
    )

    private data class VerifiedCostEvidence(
        val explicitlyNoCost: Boolean,
        val goldCost: Int?,
        val itemCountSum: Int?
    )

    private data class RepTierInfo(
        val step: AttuneStepDefinition,
        val repStep: AttuneStepDefinition,
        val factionKey: String,
        val factionDisplayName: String?,
        val standingLabel: String,
        val standingRank: Int,
        val cost: VerifiedCostEvidence
    )

    private data class FinalizedRecommendations(
        val steps: List<EvaluatedAttuneStep>,
        val selectedStep: EvaluatedAttuneStep?,
        val readyAlternativeCount: Int,
        val readyRepGoalCount: Int,
        val hasVerifiedLowerCostHigherRep: Boolean,
        val recommendationHeadline: String?,
        val recommendationNote: String?
    )

    private fun extractStandingRank(step: AttuneStepDefinition): Int? {
        val label = extractStandingQualifier(step) ?: return null
        return STANDING_RANK_BY_WORD[label.lowercase(Locale.ROOT)]
    }

    private fun extractRepFactionDisplayName(step: AttuneStepDefinition): String? {
        val fromSummary = REP_WITH_FACTION_REGEX.find(step.actionSummary)?.groupValues?.getOrNull(1)
        val fromTitle = REP_WITH_FACTION_REGEX.find(step.questTitle)?.groupValues?.getOrNull(1)
        val candidate = (fromSummary ?: fromTitle)
            ?.trim()
            ?.removePrefix("the ")
            ?.removePrefix("The ")
            ?.trim()
            ?.trimEnd('.', ',', ';', ':', ')')
            ?.takeIf { it.isNotBlank() }
        if (candidate != null) return candidate
        return step.zoneName?.trim()?.takeIf { it.isNotBlank() && it.toIntOrNull() == null }
    }

    private fun extractRepFactionKey(step: AttuneStepDefinition): String? {
        val id = step.refId?.takeIf { it > 0 }
        if (id != null) return "id:$id"
        return extractRepFactionDisplayName(step)?.let { "name:${it.lowercase(Locale.ROOT)}" }
    }

    private fun extractVerifiedCostEvidence(step: AttuneStepDefinition): VerifiedCostEvidence {
        val text = listOfNotNull(step.directions, step.actionSummary)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(". ")
        if (text.isEmpty()) return VerifiedCostEvidence(explicitlyNoCost = false, goldCost = null, itemCountSum = null)

        val noCost = EXPLICIT_NO_COST_REGEX.containsMatchIn(text)
        val goldCost = if (noCost) {
            0
        } else {
            GOLD_COST_REGEX.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        }
        val itemCountSum = if (noCost) {
            0
        } else {
            val counts = MATERIAL_QTY_REGEX.findAll(text).mapNotNull { match ->
                val prefix = text.substring(0, match.range.first)
                if (MATERIAL_PREFIX_EXCLUSIONS.containsMatchIn(prefix)) return@mapNotNull null
                match.groupValues[1].toIntOrNull()?.takeIf { it > 0 }
            }.toList()
            counts.takeIf { it.isNotEmpty() }?.sum()
        }
        return VerifiedCostEvidence(
            explicitlyNoCost = noCost,
            goldCost = goldCost,
            itemCountSum = itemCountSum
        )
    }

    private fun isStrictlyCheaperThan(candidate: VerifiedCostEvidence, baseline: VerifiedCostEvidence): Boolean = when {
        candidate.explicitlyNoCost && !baseline.explicitlyNoCost -> true
        candidate.goldCost != null && baseline.goldCost != null && candidate.goldCost < baseline.goldCost -> true
        candidate.itemCountSum != null && baseline.itemCountSum != null && candidate.itemCountSum < baseline.itemCountSum -> true
        else -> false
    }

    private fun detectRepTieredAlternatives(
        terminalSteps: List<AttuneStepDefinition>,
        actionableSteps: List<AttuneStepDefinition>
    ): Pair<Map<String, RepTierInfo>, Boolean> {
        val stepByKey = actionableSteps.associateBy { it.stepKey }
        val anyGates = (terminalSteps + actionableSteps).filter {
            it.prerequisiteMode == AttunePrerequisiteMode.ANY && it.prerequisiteStepKeys.size > 1
        }
        for (gate in anyGates) {
            val branchSteps = gate.prerequisiteStepKeys.distinct().mapNotNull { stepByKey[it] }
            if (branchSteps.size < 2 || branchSteps.any { it.stepKind == AttuneStepKind.REP }) continue

            val tiers = branchSteps.mapNotNull { branchStep ->
                val repPrereqs = branchStep.prerequisiteStepKeys
                    .mapNotNull { stepByKey[it] }
                    .filter { it.stepKind == AttuneStepKind.REP }
                val repStep = repPrereqs.singleOrNull() ?: return@mapNotNull null
                val factionKey = extractRepFactionKey(repStep) ?: return@mapNotNull null
                val standingLabel = extractStandingQualifier(repStep) ?: return@mapNotNull null
                val standingRank = STANDING_RANK_BY_WORD[standingLabel.lowercase(Locale.ROOT)] ?: return@mapNotNull null
                RepTierInfo(
                    step = branchStep,
                    repStep = repStep,
                    factionKey = factionKey,
                    factionDisplayName = extractRepFactionDisplayName(repStep),
                    standingLabel = standingLabel,
                    standingRank = standingRank,
                    cost = extractVerifiedCostEvidence(branchStep)
                )
            }
            if (tiers.size != branchSteps.size) continue
            if (tiers.map { it.factionKey }.distinct().size != 1) continue
            if (tiers.map { it.standingRank }.distinct().size != tiers.size) continue

            val sortedByRank = tiers.sortedBy { it.standingRank }
            var hasVerifiedLowerCostHigherTier = false
            var hasContradictoryHigherCost = false
            for (i in sortedByRank.indices) {
                for (j in i + 1 until sortedByRank.size) {
                    val lower = sortedByRank[i]
                    val higher = sortedByRank[j]
                    if (isStrictlyCheaperThan(higher.cost, lower.cost)) {
                        hasVerifiedLowerCostHigherTier = true
                    }
                    if (isStrictlyCheaperThan(lower.cost, higher.cost)) {
                        hasContradictoryHigherCost = true
                    }
                }
            }
            val verifiedCostLadder = hasVerifiedLowerCostHigherTier && !hasContradictoryHigherCost
            return tiers.associateBy { it.step.stepKey } to verifiedCostLadder
        }
        return emptyMap<String, RepTierInfo>() to false
    }

    private fun finalizeAlternativeRecommendations(
        evaluatedSteps: List<EvaluatedAttuneStep>,
        actionableSteps: List<AttuneStepDefinition>,
        terminalSteps: List<AttuneStepDefinition>,
        preferredKeys: Set<String>,
        hasAlternativePaths: Boolean
    ): FinalizedRecommendations {
        val (repTiersByKey, hasVerifiedCostLadder) = if (hasAlternativePaths) {
            detectRepTieredAlternatives(terminalSteps, actionableSteps)
        } else {
            emptyMap<String, RepTierInfo>() to false
        }

        val readySteps = evaluatedSteps.filter { it.state == AttuneStepState.READY_NEXT }
        val selectedStep = selectPreferredReadyStep(
            readySteps = readySteps,
            preferredKeys = preferredKeys,
            hasAlternativePaths = hasAlternativePaths,
            repTiersByKey = repTiersByKey,
            hasVerifiedRepCostLadder = hasVerifiedCostLadder
        )

        val readyAlternativeCount = if (hasAlternativePaths) {
            readySteps.count { it.isAlternativePath && it.step.stepKind != AttuneStepKind.REP }
        } else {
            0
        }
        val readyRepGoalCount = if (hasAlternativePaths) {
            readySteps.count { it.isAlternativePath && it.step.stepKind == AttuneStepKind.REP }
        } else {
            0
        }

        val readyNonRepKeys = readySteps
            .filter { it.step.stepKind != AttuneStepKind.REP }
            .mapTo(mutableSetOf()) { it.step.stepKey }

        var headline: String? = null
        var note: String? = null
        if (hasAlternativePaths && selectedStep != null) {
            if (readyNonRepKeys.isEmpty() && readyRepGoalCount > 0) {
                val factionName = repTiersByKey.values.firstNotNullOfOrNull { it.factionDisplayName }
                    ?: readySteps
                        .filter { it.step.stepKind == AttuneStepKind.REP }
                        .firstNotNullOfOrNull { extractRepFactionDisplayName(it.step) }
                headline = if (!factionName.isNullOrBlank()) {
                    "Check your $factionName reputation"
                } else {
                    "Check your reputation standing"
                }
                if (hasVerifiedCostLadder) {
                    note = "Higher reputation can reduce attunement costs."
                }
            } else if (hasVerifiedCostLadder) {
                val chosenTier = repTiersByKey[selectedStep.step.stepKey]
                if (chosenTier != null) {
                    val costSuffix = if (chosenTier.cost.explicitlyNoCost) " · No cost" else ""
                    headline = "${chosenTier.standingLabel} attunement available$costSuffix"
                    val hasCheaperHigherGoal = repTiersByKey.values.any { other ->
                        other.standingRank > chosenTier.standingRank &&
                            other.step.stepKey !in readyNonRepKeys &&
                            isStrictlyCheaperThan(other.cost, chosenTier.cost)
                    }
                    if (hasCheaperHigherGoal) {
                        note = "Higher reputation can reduce attunement costs."
                    }
                }
            }
        }

        val annotatedSteps = evaluatedSteps.map { eval ->
            val isRepGoal = hasAlternativePaths &&
                eval.state == AttuneStepState.READY_NEXT &&
                eval.step.stepKind == AttuneStepKind.REP
            val isRecommended = hasAlternativePaths &&
                selectedStep != null &&
                eval.state == AttuneStepState.READY_NEXT &&
                eval.step.stepKey == selectedStep.step.stepKey &&
                eval.step.stepKind != AttuneStepKind.REP
            eval.copy(
                isReputationGoal = isRepGoal,
                isRecommended = isRecommended
            )
        }

        val annotatedSelected = selectedStep?.let { sel ->
            annotatedSteps.firstOrNull { it.step.stepKey == sel.step.stepKey } ?: sel
        }

        return FinalizedRecommendations(
            steps = annotatedSteps,
            selectedStep = annotatedSelected,
            readyAlternativeCount = readyAlternativeCount,
            readyRepGoalCount = readyRepGoalCount,
            hasVerifiedLowerCostHigherRep = hasVerifiedCostLadder,
            recommendationHeadline = headline,
            recommendationNote = note
        )
    }

    private fun selectPreferredReadyStep(
        readySteps: List<EvaluatedAttuneStep>,
        preferredKeys: Set<String>,
        hasAlternativePaths: Boolean,
        repTiersByKey: Map<String, RepTierInfo>,
        hasVerifiedRepCostLadder: Boolean
    ): EvaluatedAttuneStep? {
        if (readySteps.isEmpty()) return null
        val readyNonRep = readySteps.filter { it.step.stepKind != AttuneStepKind.REP }

        // For verified same-faction cumulative reputation ladders (e.g. Naxxramas Honored/Revered/Exalted
        // with verified decreasing costs), prefer the most favorable satisfied quest tier.
        // Multiple SavedVariables `next` keys only list available steps and never prove branch choice.
        if (hasVerifiedRepCostLadder && readyNonRep.isNotEmpty()) {
            val tieredReady = readyNonRep.mapNotNull { eval ->
                repTiersByKey[eval.step.stepKey]?.let { eval to it }
            }
            if (tieredReady.isNotEmpty()) {
                return tieredReady.maxWithOrNull(
                    compareBy<Pair<EvaluatedAttuneStep, RepTierInfo>>(
                        { it.second.cost.explicitlyNoCost },
                        { -(it.second.cost.goldCost ?: Int.MAX_VALUE) },
                        { it.second.standingRank }
                    )
                )?.first
            }
        }

        // When reputation is unknown on a rep-based branching chain (only REP goals are ready),
        // point to the lowest achievable standing first rather than jumping straight to Exalted.
        if (hasAlternativePaths && readyNonRep.isEmpty() && repTiersByKey.isNotEmpty()) {
            val repGoals = readySteps.mapNotNull { eval ->
                if (eval.step.stepKind != AttuneStepKind.REP) return@mapNotNull null
                val rank = extractStandingRank(eval.step) ?: return@mapNotNull null
                eval to rank
            }
            if (repGoals.isNotEmpty()) {
                return repGoals.minByOrNull { it.second }?.first
            }
        }

        val preferred = readySteps.filter { it.step.stepKey in preferredKeys }
        if (preferred.isNotEmpty()) {
            if (hasAlternativePaths) {
                val preferredNonRep = preferred.filter { it.step.stepKind != AttuneStepKind.REP }
                if (preferredNonRep.size == 1) return preferredNonRep.single()
                if (preferredNonRep.isEmpty() && readyNonRep.isNotEmpty()) return readyNonRep.first()
                if (preferred.size == 1 && readyNonRep.isEmpty()) return preferred.single()
                // Multiple ambiguous `next` keys must not be treated as a chosen branch.
            } else {
                return preferred.first()
            }
        }
        if (hasAlternativePaths && readyNonRep.isNotEmpty()) {
            return readyNonRep.first()
        }
        return readySteps.first()
    }

    private const val LEVEL_APPROPRIATE_DELTA = 12
    const val CLASSIC_MAX_LEVEL: Int = 60
    const val DEFAULT_ENDGAME_MIN_LEVEL: Int = 48

    /**
     * Classic WoW grey-XP quest/dungeon cutoff for a character at [characterLevel].
     *
     * Returns the highest chain level considered trivial (grey XP):
     * - Lv 1–5: `0` (nothing is trivial)
     * - Lv 6–39: `characterLevel - (characterLevel / 10) - 5`
     * - Lv 40–59: `characterLevel - 10`, capped at `endgameMinLevel - 1` (47) so Lv 48+ endgame
     *   dungeons/attunements (BRD, UBRS, Scholo, Strat, Onyxia, MC, BWL, Naxx) remain eligible.
     * - Lv 60+ (level cap): `endgameMinLevel - 1` (47), excluding low-level leveling dungeons while
     *   preserving all cap-level/endgame raids and attunements.
     */
    fun greyXpThresholdLevel(
        characterLevel: Int,
        endgameMinLevel: Int = DEFAULT_ENDGAME_MIN_LEVEL,
        maxLevel: Int = CLASSIC_MAX_LEVEL
    ): Int {
        val level = characterLevel.coerceAtLeast(1)
        val capCutoff = (endgameMinLevel - 1).coerceAtLeast(0)
        if (level >= maxLevel) return capCutoff
        val rawCutoff = when {
            level <= 5 -> 0
            level <= 39 -> (level - (level / 10) - 5).coerceAtLeast(0)
            else -> (level - 10).coerceAtLeast(0)
        }
        return rawCutoff.coerceAtMost(capCutoff)
    }

    private const val ACTIVE_GREY_XP_NEAR_COMPLETE_RATIO: Double = 0.75

    /**
     * Verified pre-endgame Classic & Forever leveling dungeon ranges (`minLevel..maxLevel` ceiling),
     * all strictly below [DEFAULT_ENDGAME_MIN_LEVEL] = 48.
     *
     * Using each dungeon's realistic XP ceiling (e.g. Ragefire Chasm `13..18`, Wailing Caverns
     * `15..24`, The Temple of Atal'Hakkar `45..47`):
     * - Keeps leveling dungeons eligible at their intended brackets (e.g. RFC & WC for a Lv 20 hero
     *   whose grey cutoff is 13; Scarlet Monastery `28..42` for a Lv 35 hero whose cutoff is 27).
     * - Strictly excludes every pre-endgame leveling dungeon at Lv 57–60 (cutoff 47), even if
     *   `AttuneData.lua` omits `maxLevel`, has a late quest step, or has old leveling progress in
     *   `Attune.lua`.
     * - Preserves all Lv 48–60 endgame dungeons and raids (BRD, Dire Maul, Scholo, Strat, UBRS,
     *   Onyxia, MC, BWL, ZG, AQ20/40, Naxx) at Lv 55–60.
     */
    private val KNOWN_CLASSIC_LEVELING_DUNGEON_RANGES: List<Pair<String, IntRange>> = listOf(
        "ragefire chasm" to 13..18,
        "ragefire" to 13..18,
        "wailing caverns" to 15..24,
        "deadmines" to 15..23,
        "dead mines" to 15..23,
        "the hall of thanes" to 15..24,
        "hall of thanes" to 15..24,
        "ruins of lordaeron" to 15..24,
        "shadowfang keep" to 18..26,
        "shadowfang" to 18..26,
        "blackfathom deeps" to 20..28,
        "blackfathom" to 20..28,
        "stockade" to 22..28,
        "gnomeregan" to 24..33,
        "gnomer" to 24..33,
        "razorfen kraul" to 24..33,
        "dragonmaw retreat" to 24..32,
        "scarlet monastery" to 28..42,
        "scarlet graveyard" to 28..34,
        "scarlet library" to 30..38,
        "scarlet armory" to 32..40,
        "scarlet cathedral" to 35..42,
        "sm: graveyard" to 28..34,
        "sm: library" to 30..38,
        "sm: armory" to 32..40,
        "sm: cathedral" to 35..42,
        "crescent grove" to 32..38,
        "razorfen downs" to 33..42,
        "uldaman" to 35..44,
        "stormwrought ruins" to 35..42,
        "maraudon" to 40..46,
        "zul'farrak" to 42..46,
        "zul farrak" to 42..46,
        "zulfarrak" to 42..46,
        "gilneas city" to 42..47,
        "temple of atal'hakkar" to 45..47,
        "atal'hakkar" to 45..47,
        "sunken temple" to 45..47
    )

    private val GENERIC_PRE_ENDGAME_DUNGEON_KEYWORDS: List<String> = listOf(
        "dungeon",
        "caverns",
        "chasm",
        "keep",
        "deeps",
        "stockade",
        "kraul",
        "downs",
        "monastery",
        "temple",
        "ruins of ",
        "hall of ",
        "crypt",
        "grove",
        "retreat"
    )

    internal enum class ChainMaxLevelSource {
        EXPLICIT_RECOMMENDED,
        FALLBACK_DUNGEON_BRACKET,
        MANDATORY_MIN,
        LEGACY_CHAIN_MAX,
        STEP_LEVEL,
        NONE
    }

    internal data class ChainLevelClassification(
        val effectiveMinLevel: Int,
        val effectiveMaxLevel: Int,
        val hasExplicitLevelMetadata: Boolean,
        val isKnownClassicLevelingDungeon: Boolean,
        val isDungeonChain: Boolean,
        val maxLevelSource: ChainMaxLevelSource = ChainMaxLevelSource.NONE
    ) {
        /** Backwards-compatible alias for the chain's resolved level ceiling used in grey-XP checks. */
        val effectiveLevel: Int
            get() = effectiveMaxLevel
    }

    private fun normalizeDungeonLookupText(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace('`', '\'')
            .replace(Regex("""\s+"""), " ")

    private fun matchKnownClassicLevelingDungeonRange(chainName: String): IntRange? {
        val norm = normalizeDungeonLookupText(chainName)
        if (norm.isEmpty()) return null
        // Never misclassify Temple of Ahn'Qiraj (AQ40) or Scarlet Enclave raid as leveling dungeons.
        if (norm.contains("ahn'qiraj") || norm.contains("ahn qiraj") || norm.contains("enclave")) {
            return null
        }
        if (norm == "the temple" || norm == "temple") return 45..47
        return KNOWN_CLASSIC_LEVELING_DUNGEON_RANGES
            .firstOrNull { (token, _) -> norm.contains(token) }
            ?.second
    }

    private fun isPreEndgameDungeonByMetadata(
        chainDefinition: AttuneChainDefinition,
        effectiveMaxLevel: Int,
        knownDungeonRange: IntRange?
    ): Boolean {
        if (effectiveMaxLevel >= DEFAULT_ENDGAME_MIN_LEVEL) return false
        if (knownDungeonRange != null) return true
        val normGroup = chainDefinition.groupName?.let(::normalizeDungeonLookupText).orEmpty()
        if (normGroup.isNotEmpty() &&
            !normGroup.contains("raid") &&
            (normGroup.contains("dungeon") || normGroup.contains("instance") || normGroup.contains("5-man") || normGroup.contains("5 man"))
        ) {
            return true
        }
        val normName = normalizeDungeonLookupText(chainDefinition.chainName)
        if (normName.contains("ahn'qiraj") || normName.contains("ahn qiraj") || normName.contains("dalaran")) {
            return false
        }
        return GENERIC_PRE_ENDGAME_DUNGEON_KEYWORDS.any { token -> normName.contains(token) }
    }

    /**
     * Resolves a chain's effective level floor (`effectiveMinLevel`) and ceiling (`effectiveMaxLevel`)
     * for under-level and grey-XP filtering using strict metadata origin priority:
     * 1. Mandatory character level (`chainDefinition.minLevel > 1` or root `LEVEL` gate) sets the
     *    floor and is never lowered by a fallback dungeon bracket.
     * 2. Explicit verified recommended range metadata (`recommendedMinLevel` / `recommendedMaxLevel`
     *    from addon `LEVELS="min-max"`, `MAX_LEVEL`, or `RECOMMENDED_LEVEL`) takes priority over
     *    hardcoded fallback dungeon brackets AND is never inflated by late individual quest steps.
     * 3. Hardcoded Classic/Forever leveling dungeon brackets match by `chainName` ONLY (never by
     *    incidental quest step `zoneName`), apply only when explicit recommended range metadata is
     *    absent and `mandatoryMinLevel <= range.last`, and prevent late quest steps (e.g. a Lv 50
     *    finale step in an un-leveled dungeon chain) from overriding the fallback bracket.
     * 4. Individual step levels / legacy combined `maxLevel` apply only when neither explicit
     *    recommended range metadata nor an eligible fallback dungeon bracket applies.
     * 5. **No-level-metadata policy:** chains with no explicit numeric level (`<= 1` on chain and all
     *    steps) and no known Classic dungeon match are classified as `1..1`
     *    (`hasExplicitLevelMetadata = false`), which is strictly excluded (`OutLeveled`) for
     *    characters Lv 6+ rather than silently kept.
     */
    internal fun resolveChainLevelInfo(
        chainDefinition: AttuneChainDefinition,
        actionableSteps: List<AttuneStepDefinition>
    ): ChainLevelClassification {
        val explicitStepLevels = actionableSteps.map { it.minLevel }.filter { it > 1 }
        val rootLevelGate = actionableSteps
            .filter { it.stepKind == AttuneStepKind.LEVEL && it.prerequisiteStepKeys.isEmpty() }
            .map { it.minLevel }
            .filter { it > 1 }
            .maxOrNull()
        val mandatoryMinLevel = listOfNotNull(
            chainDefinition.minLevel.takeIf { it > 1 },
            rootLevelGate
        ).maxOrNull()
        val explicitRecommendedMin = chainDefinition.recommendedMinLevel?.takeIf { it > 1 }
        val explicitRecommendedMax = chainDefinition.recommendedMaxLevel?.takeIf { it > 1 }
        val explicitMinLevel = mandatoryMinLevel ?: explicitRecommendedMin ?: explicitStepLevels.minOrNull()
        val legacyOrStepMaxLevel = listOfNotNull(
            chainDefinition.maxLevel?.takeIf { it > 1 },
            explicitStepLevels.maxOrNull(),
            explicitMinLevel
        ).maxOrNull()

        val matchedKnownDungeonRange = matchKnownClassicLevelingDungeonRange(chainDefinition.chainName)
        // A known dungeon name match remains relevant for pre-endgame dungeon identification as
        // long as no mandatory minimum level exceeds the classic leveling bracket ceiling.
        val eligibleKnownDungeonRange = matchedKnownDungeonRange?.takeIf { range ->
            mandatoryMinLevel == null || mandatoryMinLevel <= range.last
        }
        // Only apply the hardcoded fallback bracket when explicit verified recommended range
        // metadata is unavailable. Legacy combined `maxLevel` alone does not suppress the fallback
        // because older packages mixed late quest step levels into `maxLevel`.
        val fallbackDungeonRange = eligibleKnownDungeonRange?.takeIf {
            explicitRecommendedMax == null
        }

        val effectiveMinLevel = when {
            mandatoryMinLevel != null -> mandatoryMinLevel
            explicitRecommendedMin != null -> explicitRecommendedMin
            fallbackDungeonRange != null -> fallbackDungeonRange.first
            explicitMinLevel != null -> explicitMinLevel
            else -> 1
        }
        val (effectiveMaxLevel, maxLevelSource) = when {
            explicitRecommendedMax != null ->
                maxOf(explicitRecommendedMax, effectiveMinLevel) to ChainMaxLevelSource.EXPLICIT_RECOMMENDED
            fallbackDungeonRange != null ->
                fallbackDungeonRange.last to ChainMaxLevelSource.FALLBACK_DUNGEON_BRACKET
            legacyOrStepMaxLevel != null -> {
                val resolvedMax = maxOf(legacyOrStepMaxLevel, effectiveMinLevel)
                val source = when {
                    mandatoryMinLevel != null && resolvedMax == mandatoryMinLevel ->
                        ChainMaxLevelSource.MANDATORY_MIN
                    chainDefinition.maxLevel?.takeIf { it > 1 } != null ->
                        ChainMaxLevelSource.LEGACY_CHAIN_MAX
                    else -> ChainMaxLevelSource.STEP_LEVEL
                }
                resolvedMax to source
            }
            else -> 1 to ChainMaxLevelSource.NONE
        }
        val isDungeonChain = isPreEndgameDungeonByMetadata(
            chainDefinition = chainDefinition,
            effectiveMaxLevel = effectiveMaxLevel,
            knownDungeonRange = eligibleKnownDungeonRange
        )
        return ChainLevelClassification(
            effectiveMinLevel = effectiveMinLevel,
            effectiveMaxLevel = effectiveMaxLevel,
            hasExplicitLevelMetadata = explicitMinLevel != null ||
                explicitRecommendedMin != null ||
                explicitRecommendedMax != null ||
                chainDefinition.maxLevel?.let { it > 1 } == true,
            isKnownClassicLevelingDungeon = fallbackDungeonRange != null,
            isDungeonChain = isDungeonChain,
            maxLevelSource = maxLevelSource
        )
    }

    private fun shouldPreserveInProgressGreyXpChain(
        levelInfo: ChainLevelClassification,
        actionableSteps: List<AttuneStepDefinition>,
        record: AttuneToonRecord
    ): Boolean {
        // Strict XP-relevance rule for dungeons: NEVER exempt trivial low-level dungeons from
        // grey-XP filtering just because old leveling progress exists in `record.doneSteps`.
        if (levelInfo.isDungeonChain || levelInfo.isKnownClassicLevelingDungeon) return false

        val nonLevelSteps = actionableSteps.filter { it.stepKind != AttuneStepKind.LEVEL }
        if (nonLevelSteps.isEmpty()) return false
        val nonLevelDone = nonLevelSteps.count { it.stepKey in record.doneSteps }
        if (nonLevelDone == 0) return false

        val nonLevelRemaining = nonLevelSteps.size - nonLevelDone
        if (nonLevelRemaining <= 0) return false

        val completionRatio = nonLevelDone.toDouble() / nonLevelSteps.size.toDouble()
        val hasActiveNextHint = nonLevelSteps.any { step ->
            step.stepKey !in record.doneSteps && step.stepKey in record.nextSteps
        }
        // Only preserve explicitly active, nearly-complete non-dungeon chains (e.g. City of Dalaran
        // 17/18 done or an active 1-step-left non-dungeon quest line with an explicit `next` hint).
        return (nonLevelRemaining <= 1 && (nonLevelDone >= 2 || hasActiveNextHint)) ||
            (completionRatio >= ACTIVE_GREY_XP_NEAR_COMPLETE_RATIO && hasActiveNextHint)
    }

    fun isChainGreyXp(
        chainLevel: Int,
        characterLevel: Int,
        endgameMinLevel: Int = DEFAULT_ENDGAME_MIN_LEVEL,
        maxLevel: Int = CLASSIC_MAX_LEVEL
    ): Boolean = chainLevel <= greyXpThresholdLevel(characterLevel, endgameMinLevel, maxLevel)

    /**
     * Produces unique, concise display labels for [chains] so distinct chains that share the same
     * raw name in `AttuneData.lua` (e.g. two separate "Blackrock Depths" chains for the Shadowforge
     * Key vs. dungeon/raid attunement) never render duplicate identical chips.
     */
    fun disambiguatedChainLabels(
        chains: List<AttuneCampfireEvaluation.VerifiedStepAvailable>
    ): Map<String, String> {
        if (chains.isEmpty()) return emptyMap()
        val result = linkedMapOf<String, String>()
        val groups = chains.groupBy { it.chain.chainName.trim().lowercase(Locale.ROOT) }
        for ((_, group) in groups) {
            if (group.size == 1) {
                val single = group.single()
                result[single.chain.chainId] = single.chain.chainName.trim()
                continue
            }

            val distinctFactions = group.mapNotNull { it.chain.factionGate }.toSet().size > 1
            val distinctClasses = group.map { it.chain.classGate to it.chain.allowedClasses }.toSet().size > 1
            val distinctLevels = group.map { it.chain.minLevel }.toSet().size > 1
            val baseTags = group.map { eval ->
                inferChainDisambiguatorTag(
                    eval = eval,
                    distinctFactions = distinctFactions,
                    distinctClasses = distinctClasses,
                    distinctLevels = distinctLevels
                )
            }
            val anyTaggedAsKeyOrAttune = baseTags.any { it != null }
            val provisional = group.mapIndexed { idx, eval ->
                val baseName = eval.chain.chainName.trim()
                val tag = baseTags[idx] ?: when {
                    distinctLevels -> "Lv ${eval.chain.minLevel}+"
                    anyTaggedAsKeyOrAttune -> "Quests"
                    else -> null
                }
                if (tag != null) "$baseName ($tag)" else baseName
            }

            val labelCounts = provisional.groupingBy { it.lowercase(Locale.ROOT) }.eachCount()
            val usedLabels = mutableSetOf<String>()
            group.forEachIndexed { idx, eval ->
                val baseName = eval.chain.chainName.trim()
                var candidate = provisional[idx]
                if ((labelCounts[candidate.lowercase(Locale.ROOT)] ?: 0) > 1 ||
                    candidate.lowercase(Locale.ROOT) in usedLabels
                ) {
                    val levelCandidate = "$baseName (Lv ${eval.chain.minLevel}+)"
                    candidate = if (distinctLevels && levelCandidate.lowercase(Locale.ROOT) !in usedLabels) {
                        levelCandidate
                    } else {
                        var suffix = idx + 1
                        var numbered = "$baseName (#$suffix)"
                        while (numbered.lowercase(Locale.ROOT) in usedLabels) {
                            suffix += 1
                            numbered = "$baseName (#$suffix)"
                        }
                        numbered
                    }
                }
                usedLabels += candidate.lowercase(Locale.ROOT)
                result[eval.chain.chainId] = candidate
            }
        }
        return result
    }

    private fun inferChainDisambiguatorTag(
        eval: AttuneCampfireEvaluation.VerifiedStepAvailable,
        distinctFactions: Boolean,
        distinctClasses: Boolean,
        distinctLevels: Boolean
    ): String? {
        val chain = eval.chain
        if (distinctFactions && chain.factionGate != null) {
            return chain.factionGate.label
        }
        if (distinctClasses) {
            val classLabel = when {
                chain.allowedClasses.isNotEmpty() -> chain.allowedClasses.joinToString("/") { it.displayName }
                chain.classGate != null -> chain.classGate.displayName
                else -> null
            }
            if (classLabel != null) return classLabel
        }
        val corpus = buildString {
            chain.steps.forEach { step ->
                append(step.questTitle).append(' ')
                append(step.actionSummary).append(' ')
            }
        }.lowercase(Locale.ROOT)
        return when {
            chain.chainId.trim() == AttuneZipImporter.SUPPORTED_CHAIN_ID ||
                corpus.contains("shadowforge key") ||
                corpus.contains("dark iron legacy") ||
                corpus.contains("franclorn forgewright") ||
                corpus.contains("skeleton key") ||
                corpus.contains("scarlet key") ||
                corpus.contains("crescent key") ||
                corpus.contains("workshop key") ||
                corpus.contains("key to the city") ||
                corpus.contains("mallet of zul'farrak") ||
                corpus.contains("scepter of celebras") ||
                corpus.contains("seal of ascension") ||
                Regex("""\bkey\b""").containsMatchIn(corpus) -> "Key"
            corpus.contains("attunement to the core") ||
                corpus.contains("core fragment") ||
                corpus.contains("molten core") -> "MC Attune"
            corpus.contains("onyxia") ||
                corpus.contains("marshal windsor") ||
                corpus.contains("jail break") ||
                corpus.contains("drakefire") -> "Onyxia"
            corpus.contains("blackhand's command") ||
                corpus.contains("blackwing") -> "BWL Attune"
            distinctLevels -> "Lv ${chain.minLevel}+"
            else -> null
        }
    }

    private fun deduplicateIdenticalEvaluations(
        ranked: List<AttuneCampfireEvaluation.VerifiedStepAvailable>
    ): List<AttuneCampfireEvaluation.VerifiedStepAvailable> {
        if (ranked.size <= 1) return ranked
        val seenIds = mutableSetOf<String>()
        val seenSignatures = mutableSetOf<String>()
        return ranked.filter { eval ->
            val idKey = eval.chain.chainId.trim()
            if (!seenIds.add(idKey)) return@filter false
            val stepSig = eval.steps.joinToString("|") { evaluated ->
                "${evaluated.step.stepKind?.name.orEmpty()}:${evaluated.step.questTitle.trim().lowercase(Locale.ROOT)}"
            }
            val contentSig = "${eval.chain.chainName.trim().lowercase(Locale.ROOT)}::$stepSig"
            seenSignatures.add(contentSig)
        }
    }

    private fun rankEligibleChains(
        ready: List<Pair<Int, AttuneCampfireEvaluation.VerifiedStepAvailable>>,
        record: AttuneToonRecord?,
        effectiveLevel: Int
    ): List<AttuneCampfireEvaluation.VerifiedStepAvailable> {
        fun nonLevelProgress(eval: AttuneCampfireEvaluation.VerifiedStepAvailable): Pair<Int, Double> {
            val nonLevelSteps = eval.steps.filter { it.step.stepKind != AttuneStepKind.LEVEL }
            val nonLevelDone = nonLevelSteps.count { it.state == AttuneStepState.DONE }
            val ratio = if (nonLevelSteps.isNotEmpty()) {
                nonLevelDone.toDouble() / nonLevelSteps.size.toDouble()
            } else {
                0.0
            }
            return nonLevelDone to ratio
        }

        fun levelDelta(eval: AttuneCampfireEvaluation.VerifiedStepAvailable): Int =
            (effectiveLevel - eval.chain.minLevel).coerceAtLeast(0)

        fun priorityTier(eval: AttuneCampfireEvaluation.VerifiedStepAvailable): Int {
            val (nonLevelDone, nonLevelRatio) = nonLevelProgress(eval)
            val isLevelAppropriate = levelDelta(eval) <= LEVEL_APPROPRIATE_DELTA
            return when {
                nonLevelDone > 0 && (isLevelAppropriate || nonLevelRatio >= 0.5) -> 3
                nonLevelDone > 0 -> 2
                isLevelAppropriate -> 1
                else -> 0
            }
        }

        return ready.sortedWith(
            compareByDescending<Pair<Int, AttuneCampfireEvaluation.VerifiedStepAvailable>> { (_, eval) ->
                priorityTier(eval)
            }.thenByDescending { (_, eval) ->
                // Within active chains, surface almost-done chains (e.g. 17/18) first;
                // unstarted chains have ratio 0.0 so short low-level chains never jump ahead
                // because of a lone LEVEL gate.
                nonLevelProgress(eval).second
            }.thenByDescending { (_, eval) ->
                // For level-appropriate unstarted chains, prefer synced Attune.lua progress/next hints.
                if (record != null && eval.steps.any { it.step.stepKey in record.doneSteps }) 1 else 0
            }.thenByDescending { (_, eval) ->
                if (record != null && eval.nextStep.stepKey in record.nextSteps) 1 else 0
            }.thenBy { (_, eval) ->
                // Closest eligible dungeon bracket to the character's current level.
                levelDelta(eval)
            }.thenByDescending { (_, eval) ->
                eval.chain.minLevel
            }.thenBy { (idx, _) ->
                idx
            }
        ).map { it.second }
    }

    private fun summarizeNoReadyChains(
        evaluations: List<AttuneCampfireEvaluation>,
        characterName: String = "",
        characterLevel: Int = 0
    ): AttuneCampfireEvaluation {
        if (evaluations.size == 1) return evaluations.single()
        val outLeveledCount = evaluations.count { it is AttuneCampfireEvaluation.OutLeveled }
        val completedCount = evaluations.count { it is AttuneCampfireEvaluation.Completed }
        if (outLeveledCount > 0) {
            return AttuneCampfireEvaluation.NoXpWorthyRemaining(
                characterName = characterName,
                characterLevel = characterLevel,
                outLeveledCount = outLeveledCount,
                completedCount = completedCount
            )
        }
        evaluations.firstOrNull { it is AttuneCampfireEvaluation.Completed }?.let { return it }
        evaluations.filterIsInstance<AttuneCampfireEvaluation.UnderLeveled>()
            .minByOrNull { it.requiredLevel }
            ?.let { return it }
        evaluations.firstOrNull { it is AttuneCampfireEvaluation.Skipped }?.let { return it }
        evaluations.firstOrNull { it is AttuneCampfireEvaluation.FactionMismatch }?.let { return it }
        return evaluations.firstOrNull() ?: AttuneCampfireEvaluation.Hidden
    }
}
