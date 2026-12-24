package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.formatRelativeAge
import java.util.Locale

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
    val allowedClasses: Set<WowClass> = emptySet()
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
    val allowedClasses: Set<WowClass> = emptySet()
) {
    fun matchesClass(wowClass: WowClass): Boolean =
        (classGate == null || classGate == wowClass) &&
            (allowedClasses.isEmpty() || wowClass in allowedClasses)
}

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
        val isStale: Boolean,
        val otherChains: List<VerifiedStepAvailable> = emptyList(),
        val hasSyncedProgress: Boolean = true,
        val characterName: String = "",
        val characterLevel: Int = 0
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
        if (effectiveLevel < chainDefinition.minLevel) {
            return AttuneCampfireEvaluation.UnderLeveled(
                chainName = chainDefinition.chainName,
                requiredLevel = chainDefinition.minLevel,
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

        // Also treat the chain as completed when every actionable step is done (including met LEVEL
        // gates) or when a terminal END step's prerequisites are all satisfied.
        val allEffectiveActionableDone = actionableSteps.all { it.stepKey in effectiveDoneSteps }
        val terminalPrereqsSatisfied = terminalSteps.any { terminal ->
            val relevantPrereqs = terminal.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            relevantPrereqs.isNotEmpty() && relevantPrereqs.all { it in effectiveDoneSteps }
        }
        if (allEffectiveActionableDone || terminalPrereqsSatisfied) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        // Exclude grey-XP / out-leveled chains consistently across the selector pool. Known Classic
        // leveling dungeons (e.g. Wailing Caverns, The Temple of Atal'Hakkar) are excluded once
        // out-leveled even when old leveling quests remain in `Attune.lua`'s `done` table, while
        // explicitly active near-completion non-dungeon chains (e.g. City of Dalaran 17/18 done)
        // stay visible so the player can finish them.
        val levelInfo = resolveChainLevelInfo(chainDefinition, actionableSteps)
        if (isChainGreyXp(levelInfo.effectiveLevel, effectiveLevel) &&
            !shouldPreserveInProgressGreyXpChain(levelInfo, actionableSteps, record)
        ) {
            return AttuneCampfireEvaluation.OutLeveled(
                chainName = chainDefinition.chainName,
                chainLevel = levelInfo.effectiveLevel,
                characterLevel = effectiveLevel
            )
        }

        val titleByStepKey = actionableSteps.associate { it.stepKey to it.questTitle }
        val evaluatedSteps = actionableSteps.map { step ->
            val relevantPrereqs = step.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            when {
                step.stepKey in effectiveDoneSteps ->
                    EvaluatedAttuneStep(step = step, state = AttuneStepState.DONE)

                relevantPrereqs.any { prereq -> prereq !in effectiveDoneSteps } -> {
                    val missingTitles = relevantPrereqs
                        .filter { it !in effectiveDoneSteps }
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

        val completedCount = evaluatedSteps.count { it.state == AttuneStepState.DONE }
        if (evaluatedSteps.isNotEmpty() && completedCount >= evaluatedSteps.size) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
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

        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chainDefinition,
            nextStep = readyStep.step,
            steps = evaluatedSteps,
            completedCount = completedCount,
            totalCount = evaluatedSteps.size,
            surveyAgeLabel = surveyAgeLabel,
            surveyEpochMs = surveyMs,
            isStale = stale,
            hasSyncedProgress = true,
            characterName = character.name,
            characterLevel = effectiveLevel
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

        if (effectiveLevel < chainDefinition.minLevel) {
            return AttuneCampfireEvaluation.UnderLeveled(
                chainName = chainDefinition.chainName,
                requiredLevel = chainDefinition.minLevel,
                characterLevel = effectiveLevel
            )
        }

        val levelInfo = resolveChainLevelInfo(chainDefinition, actionableSteps)
        if (isChainGreyXp(levelInfo.effectiveLevel, effectiveLevel)) {
            return AttuneCampfireEvaluation.OutLeveled(
                chainName = chainDefinition.chainName,
                chainLevel = levelInfo.effectiveLevel,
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

        val titleByStepKey = actionableSteps.associate { it.stepKey to it.questTitle }
        val evaluatedSteps = actionableSteps.map { step ->
            val relevantPrereqs = step.prerequisiteStepKeys.filterNot { it in excludedChainStepKeys }
            when {
                step.stepKey in metLevelStepKeys ->
                    EvaluatedAttuneStep(step = step, state = AttuneStepState.DONE)

                relevantPrereqs.any { prereq -> prereq !in metLevelStepKeys } -> {
                    val missingTitles = relevantPrereqs
                        .filter { it !in metLevelStepKeys }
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

        val readyStep = evaluatedSteps.firstOrNull { it.state == AttuneStepState.READY_NEXT }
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
        if (evaluatedSteps.isNotEmpty() && completedCount >= evaluatedSteps.size) {
            return AttuneCampfireEvaluation.Completed(chainDefinition.chainName)
        }

        return AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = chainDefinition,
            nextStep = readyStep.step,
            steps = evaluatedSteps,
            completedCount = completedCount,
            totalCount = evaluatedSteps.size,
            surveyAgeLabel = "No Attune.lua progress synced yet",
            surveyEpochMs = null,
            isStale = false,
            hasSyncedProgress = false,
            characterName = character.name,
            characterLevel = effectiveLevel
        )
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
     * Known pre-endgame Classic leveling dungeons and their representative level brackets (all
     * strictly below [DEFAULT_ENDGAME_MIN_LEVEL] = 48). Used to:
     * 1. Classify chains whose `AttuneData.lua` entry lacks numeric level metadata (`minLevel <= 1`),
     * 2. Anchor pre-endgame dungeons like The Temple of Atal'Hakkar even if a late quest step has a
     *    higher level, and
     * 3. Prevent stale partial leveling quests in `Attune.lua` from resurrecting out-leveled
     *    dungeons on high-level characters.
     */
    private val KNOWN_CLASSIC_LEVELING_DUNGEON_LEVELS: List<Pair<String, Int>> = listOf(
        "ragefire chasm" to 13,
        "wailing caverns" to 15,
        "deadmines" to 15,
        "shadowfang keep" to 18,
        "blackfathom deeps" to 20,
        "stockade" to 22,
        "gnomeregan" to 24,
        "razorfen kraul" to 24,
        "scarlet monastery" to 34,
        "razorfen downs" to 35,
        "uldaman" to 38,
        "maraudon" to 42,
        "zul'farrak" to 44,
        "zul farrak" to 44,
        "zulfarrak" to 44,
        "temple of atal'hakkar" to 45,
        "atal'hakkar" to 45,
        "sunken temple" to 45
    )

    internal data class ChainLevelClassification(
        val effectiveLevel: Int,
        val hasExplicitLevelMetadata: Boolean,
        val isKnownClassicLevelingDungeon: Boolean
    )

    private fun normalizeDungeonLookupText(raw: String): String =
        raw.trim()
            .lowercase(Locale.ROOT)
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace('`', '\'')
            .replace(Regex("""\s+"""), " ")

    private fun matchKnownClassicLevelingDungeonLevel(
        chainName: String,
        zoneNames: List<String>
    ): Int? {
        fun matchSingle(raw: String): Int? {
            val norm = normalizeDungeonLookupText(raw)
            if (norm.isEmpty()) return null
            // Never misclassify Temple of Ahn'Qiraj (AQ40) as Sunken Temple.
            if (norm.contains("ahn'qiraj") || norm.contains("ahn qiraj")) return null
            if (norm == "the temple" || norm == "temple") return 45
            return KNOWN_CLASSIC_LEVELING_DUNGEON_LEVELS
                .firstOrNull { (token, _) -> norm.contains(token) }
                ?.second
        }

        matchSingle(chainName)?.let { return it }
        for (zone in zoneNames) {
            matchSingle(zone)?.let { return it }
        }
        return null
    }

    /**
     * Resolves a chain's effective level bracket for grey-XP filtering:
     * - Prefers explicit `chainDefinition.minLevel` (`> 1`), or the lowest explicit step level (`> 1`)
     *   if the chain header lacks a level (never inflating a dungeon bracket via a lone late quest).
     * - Matches known pre-endgame Classic leveling dungeons by chain/zone name so missing level
     *   metadata or a late quest step cannot leak them into endgame proposals.
     * - **No-level-metadata policy:** chains with no explicit numeric level (`<= 1` on chain and all
     *   steps) and no known Classic dungeon match are classified as level `1` (`hasExplicitLevelMetadata = false`),
     *   which is treated as grey-XP (`OutLeveled`) for characters Lv 6+ unless actively near
     *   completion in `Attune.lua` — rather than silently keeping every un-leveled low-level chain.
     */
    internal fun resolveChainLevelInfo(
        chainDefinition: AttuneChainDefinition,
        actionableSteps: List<AttuneStepDefinition>
    ): ChainLevelClassification {
        val explicitLevel = chainDefinition.minLevel.takeIf { it > 1 }
            ?: actionableSteps.map { it.minLevel }.filter { it > 1 }.minOrNull()
        val knownDungeonLevel = matchKnownClassicLevelingDungeonLevel(
            chainName = chainDefinition.chainName,
            zoneNames = actionableSteps.mapNotNull { it.zoneName }
        )
        val effectiveLevel = when {
            knownDungeonLevel != null && explicitLevel != null ->
                explicitLevel.coerceAtMost(knownDungeonLevel)
            knownDungeonLevel != null -> knownDungeonLevel
            explicitLevel != null -> explicitLevel
            else -> 1
        }
        return ChainLevelClassification(
            effectiveLevel = effectiveLevel,
            hasExplicitLevelMetadata = explicitLevel != null,
            isKnownClassicLevelingDungeon = knownDungeonLevel != null
        )
    }

    private fun shouldPreserveInProgressGreyXpChain(
        levelInfo: ChainLevelClassification,
        actionableSteps: List<AttuneStepDefinition>,
        record: AttuneToonRecord
    ): Boolean {
        // Known Classic leveling dungeons (e.g. Wailing Caverns, Sunken Temple) are always
        // filtered out once grey-XP, even if old leveling quests exist in `record.doneSteps`.
        if (levelInfo.isKnownClassicLevelingDungeon) return false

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
        // Keep active, nearly finished non-dungeon chains (e.g. City of Dalaran 17/18 done or a
        // 1-step-left quest line) without keeping abandoned/low-progress old leveling chains.
        return nonLevelRemaining <= 1 ||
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
