package com.example.advisor

import androidx.compose.runtime.Immutable
import com.example.domain.ItemRarity
import com.example.domain.UpgradeCandidateResult

/**
 * Centralized Gemini model metadata for Ask Maru.
 * Update model IDs and per-model capability flags here rather than scattering strings.
 * Deprecated `gemini-2.5-flash` is intentionally excluded.
 */
@Immutable
data class AdvisorModelOption(
    val id: String,
    val displayName: String,
    val shortBadge: String,
    val description: String,
    val supportsThinkingConfig: Boolean,
    val defaultThinkingLevel: String? = null,
    val testThinkingLevel: String? = null,
    val supportsResponseSchema: Boolean = true,
    /** Ceiling, not a target. Thinking tokens count toward it, so it has to leave room for both. */
    val maxOutputTokens: Int = 2_048,
    /** Reflections are two or three sentences, so they think less and need far less room. */
    val reflectionThinkingLevel: String? = null,
    val reflectionMaxOutputTokens: Int = 1_024
)

object AdvisorModelConfig {
    const val GEMINI_API_HOST = "generativelanguage.googleapis.com"
    const val GEMINI_API_VERSION = "v1beta"
    const val GOOGLE_AI_STUDIO_API_KEY_URL = "https://aistudio.google.com/apikey"

    const val DEFAULT_MODEL_ID = "gemini-helium"
    const val LIGHTWEIGHT_MODEL_ID = "gemini-3.5-flash-lite"

    val models: List<AdvisorModelOption> = listOf(
        AdvisorModelOption(
            id = DEFAULT_MODEL_ID,
            displayName = "Gemini Helium",
            shortBadge = "Helium",
            description = "Balanced reasoning and speed for gear, crafting, and combined advice.",
            supportsThinkingConfig = true,
            defaultThinkingLevel = "LOW",
            testThinkingLevel = "MINIMAL",
            supportsResponseSchema = true,
            reflectionThinkingLevel = "MINIMAL"
        ),
        AdvisorModelOption(
            id = LIGHTWEIGHT_MODEL_ID,
            displayName = "Gemini 3.5 Flash-Lite",
            shortBadge = "Flash-Lite",
            description = "Lighter and faster replies to help stretch daily free-tier limits.",
            supportsThinkingConfig = true,
            defaultThinkingLevel = "MINIMAL",
            testThinkingLevel = "MINIMAL",
            supportsResponseSchema = true,
            reflectionThinkingLevel = "MINIMAL"
        )
    )

    fun resolve(modelId: String?): AdvisorModelOption =
        models.firstOrNull { it.id == modelId } ?: models.first()

    fun endpointUrl(modelId: String): String {
        val option = resolve(modelId)
        return "https://$GEMINI_API_HOST/$GEMINI_API_VERSION/models/${option.id}:generateContent"
    }
}

enum class AskMaruDailyLimitOption(val limit: Int, val label: String) {
    LIMIT_15(15, "15"),
    LIMIT_30(30, "30"),
    LIMIT_50(50, "50"),
    OFF(0, "Off");

    companion object {
        const val DEFAULT_LIMIT = 30

        fun fromRaw(raw: Int): AskMaruDailyLimitOption =
            entries.firstOrNull { it.limit == raw } ?: LIMIT_30
    }
}

enum class AskMaruIntent(val label: String) {
    GEAR("Gear"),
    CRAFTING("Crafting"),
    GOLD_MARKET("Gold & Market"),
    FARMING("Farming"),
    COMBINED("Combined"),
    PERSONAL_MEMORY("Journey & Memory"),
    CASUAL("Tavern Chat")
}

@Immutable
data class AskMaruSessionKey(
    val characterId: String,
    val regionCode: String,
    val rulesetName: String,
    val factionName: String
) {
    val storageKey: String
        get() = "$characterId|$regionCode|$rulesetName|$factionName"

    companion object {
        const val NO_CHARACTER_ID = "_no_character_"
    }
}

enum class AskMaruMessageRole {
    USER,
    MARU
}

enum class AskMaruErrorKind {
    FEATURE_DISABLED,
    MISSING_API_KEY,
    KEYSTORE_UNAVAILABLE,
    OFFLINE,
    INVALID_API_KEY,
    PERMISSION_DENIED,
    MODEL_UNAVAILABLE,
    RATE_LIMITED,
    LOCAL_DAILY_LIMIT,
    BAD_REQUEST,
    PROVIDER_ERROR,
    TIMEOUT,
    CANCELLED,
    BLOCKED_OR_EMPTY,
    MALFORMED_RESPONSE
}

@Immutable
data class AskMaruKnownSource(
    val label: String,
    val detail: String,
    val isAvailable: Boolean,
    val isStale: Boolean = false
)

@Immutable
data class AskMaruKnowledgeSummary(
    val characterLabel: String,
    val realmLabel: String,
    val sources: List<AskMaruKnownSource> = emptyList(),
    val stalenessWarnings: List<String> = emptyList()
) {
    val compactCountLabel: String
        get() {
            val available = sources.count { it.isAvailable }
            return "$available/${sources.size} sources ready"
        }
}

/**
 * Verified local item snapshot attached to a single request bundle.
 * Used both to build grounded context and to hydrate/verify response item chips.
 */
@Immutable
data class AskMaruVerifiedItemEvidence(
    val itemId: Int,
    val name: String,
    val rarity: ItemRarity = ItemRarity.COMMON,
    val slotOrCategory: String = "",
    val unitBuyoutCopper: Long? = null,
    val avg7dCopper: Long? = null,
    val scoreDeltaPoints: Double? = null,
    val scoreGainPct: Double? = null,
    val craftMarginCopper: Long? = null,
    val cashOutlayCopper: Long? = null,
    val dropChancePct: Double? = null,
    val sourceNote: String? = null,
    val isStale: Boolean = false,
    val badgeText: String? = null
)

@Immutable
data class AskMaruItemRef(
    val itemId: Int,
    val name: String,
    val rarity: ItemRarity,
    val localBadge: String? = null,
    val isStale: Boolean = false
)

@Immutable
data class AskMaruRecommendation(
    val title: String,
    val detail: String,
    val itemRef: AskMaruItemRef? = null
)

@Immutable
data class AskMaruValidatedAnswer(
    val headline: String,
    val summary: String,
    val recommendations: List<AskMaruRecommendation> = emptyList(),
    val itemRefs: List<AskMaruItemRef> = emptyList(),
    val caveats: List<String> = emptyList(),
    val followUpPrompts: List<String> = emptyList(),
    val unverifiedClaimsFlagged: Int = 0,
    val isTruncated: Boolean = false
)

@Immutable
data class AskMaruMessage(
    val id: String,
    val role: AskMaruMessageRole,
    val text: String,
    val answer: AskMaruValidatedAnswer? = null,
    val errorKind: AskMaruErrorKind? = null,
    val errorMessage: String? = null,
    val retryPrompt: String? = null,
    val timestampMs: Long = 0L,
    val modelShortBadge: String? = null,
    val intent: AskMaruIntent? = null,
    val isError: Boolean = false,
    /** Written while memory sharing was on, so it may repeat memories and can't be resent once sharing is off. */
    val sentWithMemorySharing: Boolean = false
)

@Immutable
data class AskMaruFocusContext(
    val itemId: Int? = null,
    val label: String? = null,
    val intentHint: AskMaruIntent? = null,
    val memoryId: String? = null,
    val originLabel: String? = null
)

/**
 * Bounded numerical evidence collected from the exact local snapshot sent to Gemini.
 * Used by [AskMaruResponseValidator] to reject or flag unsupported fabricated figures.
 */
data class AskMaruNumberEvidence(
    val allowedCopperValues: Set<Long> = emptySet(),
    val allowedPercentValues: Set<Double> = emptySet(),
    val allowedScalarValues: Set<Double> = emptySet(),
    val allowDropRatePercent: Boolean = false,
    val allowDpsClaims: Boolean = false,
    val allowGoldPerHourClaims: Boolean = false
)

data class AskMaruContextBundle(
    val sessionKey: AskMaruSessionKey,
    val intent: AskMaruIntent,
    val contextJson: String,
    val allowedItemIds: Set<Int>,
    val itemEvidenceById: Map<Int, AskMaruVerifiedItemEvidence>,
    val numberEvidence: AskMaruNumberEvidence,
    val stalenessWarnings: List<String>,
    val knowledgeSummary: AskMaruKnowledgeSummary,
    val memoryIncluded: Boolean,
    val approxCharCount: Int,
    val focusContext: AskMaruFocusContext? = null,
    /** The player's memory-sharing choice for this one request. Payload construction refuses memories without it. */
    val memorySharingAllowed: Boolean = false
)

@Immutable
data class CompanionAiReflection(
    val id: String,
    val topicLabel: String,
    val headline: String,
    val summary: String,
    val caveats: List<String> = emptyList(),
    val modelShortBadge: String? = null,
    val timestampMs: Long = 0L,
    val isFallbackLocal: Boolean = false,
    val fallbackReason: String? = null
)

@Immutable
data class MaruDreamLootSuggestion(
    val offer: UpgradeCandidateResult,
    val itemId: Int,
    val itemName: String,
    val dungeonName: String,
    val bossName: String = "",
    val isClassicEstimate: Boolean = true
)

@Immutable
data class MaruDream(
    val id: String,
    val text: String,
    val loot: MaruDreamLootSuggestion? = null,
    val modelShortBadge: String? = null,
    val isLocalFallback: Boolean = false,
    val timestampMs: Long = 0L
)

/**
 * Safe, non-secret AI-enhanced Maru UI state carried inside [com.example.ui.MaruUiState].
 * Never stores plaintext API keys, key prefixes/suffixes, or encrypted bytes.
 */
@Immutable
data class AskMaruUiState(
    val isEnabled: Boolean = false,
    val hasApiKey: Boolean = false,
    val credentialError: String? = null,
    val selectedModelId: String = AdvisorModelConfig.DEFAULT_MODEL_ID,
    val dailyRequestCount: Int = 0,
    val dailyLimit: Int = AskMaruDailyLimitOption.DEFAULT_LIMIT,
    val dailyDateUtc: String = "",
    val includeMemoryContext: Boolean = false,
    val activeSessionKey: AskMaruSessionKey? = null,
    val messages: List<AskMaruMessage> = emptyList(),
    val activeReflection: CompanionAiReflection? = null,
    val activeDream: MaruDream? = null,
    val draftText: String = "",
    val focusContext: AskMaruFocusContext? = null,
    val isSending: Boolean = false,
    val isDreamSending: Boolean = false,
    val isTestingConnection: Boolean = false,
    val connectionTestMessage: String? = null,
    val connectionTestIsError: Boolean = false,
    val lastErrorKind: AskMaruErrorKind? = null,
    val lastErrorMessage: String? = null,
    val isOffline: Boolean = false,
    val knowledgeSummary: AskMaruKnowledgeSummary? = null,
    val hasAnySavedMessages: Boolean = false,
    val openSettingsRequestNonce: Long = 0L
) {
    val activeModel: AdvisorModelOption
        get() = AdvisorModelConfig.resolve(selectedModelId)

    val isReadyToChat: Boolean
        get() = isEnabled && hasApiKey

    val isReadyForAiReflection: Boolean
        get() = isEnabled && hasApiKey

    val isReadyForDreams: Boolean
        get() = isEnabled && hasApiKey

    val isDailyLimitReached: Boolean
        get() = dailyLimit > 0 && dailyRequestCount >= dailyLimit

    val dailyUsageLabel: String
        get() = if (dailyLimit > 0) {
            "$dailyRequestCount / $dailyLimit today"
        } else {
            "$dailyRequestCount today (no local cap)"
        }
}

sealed class CredentialReadResult {
    data class Found(val apiKey: String) : CredentialReadResult() {
        override fun toString(): String = "Found(apiKey=redacted)"
    }
    data object Missing : CredentialReadResult()
    data class Unavailable(val userMessage: String) : CredentialReadResult()
}

sealed class AdvisorRemoteResult {
    data class Success(
        val rawText: String,
        val finishReason: String? = null
    ) : AdvisorRemoteResult()

    data class Failure(
        val kind: AskMaruErrorKind,
        val userMessage: String,
        val httpCode: Int? = null
    ) : AdvisorRemoteResult()
}
