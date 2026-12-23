package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowFaction
import com.example.domain.formatRelativeAge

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
    val zoneName: String? = null
)

/**
 * Verified Forever Attune chain definition used by [AttuneCampfirePlanner].
 */
data class AttuneChainDefinition(
    val chainId: String,
    val chainName: String,
    val minLevel: Int,
    val factionGate: WowFaction? = null,
    val verifiedSource: String,
    val steps: List<AttuneStepDefinition>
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
    val missingPrereqTitles: List<String> = emptyList()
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
        val isStale: Boolean
    ) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = true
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

    data class Skipped(val chainName: String) : AttuneCampfireEvaluation {
        override val shouldShowCampfireCard: Boolean = false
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
 * Pure Kotlin matcher and verified single-chain evaluator for Attune on Campfire.
 *
 * Enforces:
 * - Strict exact character matching with ambiguity withholding (since `Attune.lua` lacks realm/region).
 * - Prerequisite, level, faction, and skip verification (a raw `next` key alone is never sufficient).
 * - Stale-survey framing so old records are never shown as current actions.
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

        if (chainDefinition.factionGate != null && chainDefinition.factionGate != character.faction) {
            return AttuneCampfireEvaluation.FactionMismatch(chainDefinition.chainName)
        }

        if (chainDefinition.chainId in record.skippedChains) {
            return AttuneCampfireEvaluation.Skipped(chainDefinition.chainName)
        }

        val applicableSteps = chainDefinition.steps.filter { step ->
            step.factionGate == null || step.factionGate == character.faction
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

        val reportedPct = record.attunedPercentages[chainDefinition.chainId]
        val terminalDone = terminalSteps.any { it.stepKey in record.doneSteps }
        val allActionableDone = actionableSteps.all { it.stepKey in record.doneSteps }
        if (reportedPct == 100 || terminalDone || allActionableDone) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        val effectiveLevel = character.level.takeIf { it > 0 } ?: record.level
        if (effectiveLevel < chainDefinition.minLevel) {
            return AttuneCampfireEvaluation.UnderLeveled(
                chainName = chainDefinition.chainName,
                requiredLevel = chainDefinition.minLevel,
                characterLevel = effectiveLevel
            )
        }

        val titleByStepKey = actionableSteps.associate { it.stepKey to it.questTitle }
        val evaluatedSteps = actionableSteps.map { step ->
            when {
                step.stepKey in record.doneSteps ->
                    EvaluatedAttuneStep(step = step, state = AttuneStepState.DONE)

                step.prerequisiteStepKeys.any { prereq -> prereq !in record.doneSteps } -> {
                    val missingTitles = step.prerequisiteStepKeys
                        .filter { it !in record.doneSteps }
                        .map { key -> titleByStepKey[key] ?: "Step $key" }
                    EvaluatedAttuneStep(
                        step = step,
                        state = AttuneStepState.LOCKED_PREREQ,
                        missingPrereqTitles = missingTitles
                    )
                }

                effectiveLevel < step.minLevel ->
                    EvaluatedAttuneStep(step = step, state = AttuneStepState.LOCKED_LEVEL)

                else ->
                    EvaluatedAttuneStep(step = step, state = AttuneStepState.READY_NEXT)
            }
        }

        // Confirm next candidates against verified eligibility and prerequisites; unfamiliar keys are ignored.
        val readySteps = evaluatedSteps.filter { it.state == AttuneStepState.READY_NEXT }
        val readyStep = readySteps.firstOrNull { it.step.stepKey in record.nextSteps }
            ?: readySteps.firstOrNull()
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

        val completedCount = evaluatedSteps.count { it.state == AttuneStepState.DONE }
        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chainDefinition,
            nextStep = readyStep.step,
            steps = evaluatedSteps,
            completedCount = completedCount,
            totalCount = evaluatedSteps.size,
            surveyAgeLabel = surveyAgeLabel,
            surveyEpochMs = surveyMs,
            isStale = stale
        )
    }
}
