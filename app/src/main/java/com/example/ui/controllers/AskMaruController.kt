package com.example.ui.controllers

import com.example.advisor.AdvisorModelConfig
import com.example.advisor.AdvisorRemoteClient
import com.example.advisor.AdvisorRemoteResult
import com.example.advisor.AskMaruContextBuilder
import com.example.advisor.AskMaruCredentialStore
import com.example.advisor.AskMaruErrorKind
import com.example.advisor.AskMaruFocusContext
import com.example.advisor.AskMaruIntent
import com.example.advisor.AskMaruMessage
import com.example.advisor.AskMaruMessageRole
import com.example.advisor.AskMaruResponseValidator
import com.example.advisor.AskMaruSessionKey
import com.example.advisor.AskMaruSettingsStore
import com.example.advisor.AskMaruUiState
import com.example.advisor.MaruDream
import com.example.advisor.MaruDreamFallbackLines
import com.example.advisor.MaruDreamPrompt
import com.example.advisor.MaruDreamSelector
import com.example.advisor.ReflectionFallbackText
import com.example.advisor.CompanionAiReflection
import com.example.advisor.CompanionReflectionPrompt
import com.example.advisor.CredentialReadResult
import com.example.data.CompanionReflectionTopic
import com.example.ui.MaruUiState
import kotlinx.coroutines.CancellationException
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * Focused controller managing Ask Maru settings, Keystore-backed credentials,
 * character-specific IN-MEMORY conversation history (bounded LRU), local daily request limits,
 * cancellation/staleness protection, and contextual draft preparation.
 *
 * Guarantees:
 * - Zero network requests unless the user explicitly sends a question or taps Test connection.
 * - Zero plaintext API keys exposed through [state].
 * - Cancels in-flight requests and discards late responses whenever disabled, switched, stopped,
 *   cleared, or when credentials change.
 */
class AskMaruController(
    private val scope: CoroutineScope,
    private val settingsStore: AskMaruSettingsStore,
    private val credentialStore: AskMaruCredentialStore,
    private val remoteClient: AdvisorRemoteClient,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val isOnlineProvider: () -> Boolean = { true },
    private val lootDreamDecider: () -> Boolean = { Random.nextInt(3) == 0 }
) {
    // Counted separately, so testing the connection never disowns a reflection/dream in progress or the reverse.
    private val requestGeneration = AtomicLong(0L)
    private val dreamGeneration = AtomicLong(0L)
    private val testGeneration = AtomicLong(0L)
    private val messageIdCounter = AtomicLong(0L)
    private val settingsNonceCounter = AtomicLong(0L)
    private val dreamSeedCounter = AtomicLong(0L)

    // Bounded character/realm/ruleset/faction scoped IN-MEMORY history & transient reflections only.
    // Dreams are never stored here or anywhere else: they vanish on wake or character switch.
    private val sessionsLock = Any()
    private val sessions = LinkedHashMap<String, MutableList<AskMaruMessage>>()
    private val reflectionsBySession = LinkedHashMap<String, CompanionAiReflection>()
    private var activeJob: Job? = null
    private var dreamJob: Job? = null
    private var testJob: Job? = null

    private val _state = MutableStateFlow(buildInitialState())
    val state: StateFlow<AskMaruUiState> = _state.asStateFlow()

    private fun buildInitialState(): AskMaruUiState {
        val prefs = settingsStore.load(clockMillis())
        return AskMaruUiState(
            isEnabled = prefs.isEnabled,
            hasApiKey = credentialStore.hasKey(),
            credentialError = credentialStore.lastError(),
            selectedModelId = prefs.selectedModelId,
            dailyRequestCount = prefs.dailyRequestCount,
            dailyLimit = prefs.dailyLimit,
            dailyDateUtc = prefs.dailyDateUtc,
            includeMemoryContext = prefs.includeMemoryContext,
            isOffline = !safeIsOnline()
        )
    }

    /**
     * Read-only snapshot of stored in-memory messages for pure state projection.
     */
    fun messagesForSession(sessionKey: AskMaruSessionKey): List<AskMaruMessage> =
        synchronized(sessionsLock) {
            sessions[sessionKey.storageKey]?.toList().orEmpty()
        }

    /**
     * Read-only snapshot of the transient in-memory Campfire reflection for a session.
     * Reflections are never persisted to disk, backups, or authoritative history.
     */
    fun reflectionForSession(sessionKey: AskMaruSessionKey): CompanionAiReflection? =
        synchronized(sessionsLock) {
            reflectionsBySession[sessionKey.storageKey]
        }

    private fun hasAnyTransientContentLocked(): Boolean =
        sessions.values.any { it.isNotEmpty() } || reflectionsBySession.isNotEmpty()

    /**
     * Event-driven session transition handler used by MaruViewModel's lifecycle-aware side flow.
     * Cancels in-flight requests and swaps in-memory session state on character/realm change
     * without building context summaries or running when disabled.
     */
    fun onSessionKeyChanged(nextKey: AskMaruSessionKey) {
        val current = _state.value
        if (!current.isEnabled) return
        val previousKey = current.activeSessionKey
        if (previousKey == nextKey) return
        if (previousKey != null) {
            cancelActiveRequest(reasonMessage = null)
            cancelActiveDream(clearDream = true)
        }
        val prefs = settingsStore.load(clockMillis())
        val (currentMessages, currentReflection, hasAnySaved) = synchronized(sessionsLock) {
            Triple(
                sessions[nextKey.storageKey]?.toList().orEmpty(),
                reflectionsBySession[nextKey.storageKey],
                hasAnyTransientContentLocked()
            )
        }
        _state.update { state ->
            if (!state.isEnabled) {
                state
            } else {
                state.copy(
                    activeSessionKey = nextKey,
                    messages = currentMessages,
                    activeReflection = currentReflection,
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc,
                    isOffline = !safeIsOnline(),
                    hasAnySavedMessages = hasAnySaved,
                    focusContext = if (previousKey != null) null else state.focusContext
                )
            }
        }
    }

    fun syncSessionAndKnowledge(uiState: MaruUiState) {
        val nextKey = AskMaruSessionKey(
            characterId = uiState.activeCharacter?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
            regionCode = uiState.region.name,
            rulesetName = uiState.ruleset.name,
            factionName = uiState.faction.name
        )
        val previousKey = _state.value.activeSessionKey
        if (previousKey != null && previousKey != nextKey) {
            cancelActiveRequest(reasonMessage = null)
            cancelActiveDream(clearDream = true)
        }
        val prefs = settingsStore.load(clockMillis())
        val (currentMessages, currentReflection, hasAnySaved) = synchronized(sessionsLock) {
            Triple(
                sessions[nextKey.storageKey]?.toList().orEmpty(),
                reflectionsBySession[nextKey.storageKey],
                hasAnyTransientContentLocked()
            )
        }
        val knowledge = if (prefs.isEnabled) {
            AskMaruContextBuilder.buildKnowledgeSummary(
                uiState = uiState,
                includeMemoryContext = prefs.includeMemoryContext,
                nowMs = clockMillis()
            )
        } else {
            null
        }
        _state.update { current ->
            current.copy(
                activeSessionKey = nextKey,
                messages = currentMessages,
                activeReflection = currentReflection,
                dailyRequestCount = prefs.dailyRequestCount,
                dailyDateUtc = prefs.dailyDateUtc,
                isOffline = !safeIsOnline(),
                knowledgeSummary = knowledge,
                hasAnySavedMessages = hasAnySaved,
                focusContext = if (previousKey != null && previousKey != nextKey) null else current.focusContext
            )
        }
    }

    fun setEnabled(enabled: Boolean, currentUiState: MaruUiState? = null) {
        settingsStore.setEnabled(enabled)
        if (!enabled) {
            cancelActiveRequest(reasonMessage = null)
            cancelActiveDream(clearDream = true)
            cancelTestRequest()
            _state.update {
                it.copy(
                    isEnabled = false,
                    isSending = false,
                    isDreamSending = false,
                    isTestingConnection = false,
                    activeReflection = null,
                    activeDream = null,
                    lastErrorKind = null,
                    lastErrorMessage = null,
                    focusContext = null,
                    connectionTestMessage = null,
                    connectionTestIsError = false,
                    knowledgeSummary = null
                )
            }
        } else {
            val prefs = settingsStore.load(clockMillis())
            val knowledge = currentUiState?.let {
                AskMaruContextBuilder.buildKnowledgeSummary(
                    uiState = it,
                    includeMemoryContext = prefs.includeMemoryContext,
                    nowMs = clockMillis()
                )
            }
            _state.update {
                it.copy(
                    isEnabled = true,
                    hasApiKey = credentialStore.hasKey(),
                    credentialError = credentialStore.lastError(),
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc,
                    isOffline = !safeIsOnline(),
                    knowledgeSummary = knowledge
                )
            }
        }
    }

    fun saveApiKey(rawKey: String): Result<Unit> {
        // Cancel any in-flight request using a previous key so late results cannot mix.
        cancelActiveRequest(reasonMessage = null)
        cancelActiveDream(clearDream = true)
        cancelTestRequest()
        val result = credentialStore.saveKey(rawKey)
        if (result.isSuccess) {
            _state.update {
                it.copy(
                    hasApiKey = true,
                    credentialError = null,
                    lastErrorKind = null,
                    lastErrorMessage = null,
                    connectionTestMessage = "API key saved encrypted on this device.",
                    connectionTestIsError = false
                )
            }
        } else {
            _state.update {
                it.copy(
                    hasApiKey = credentialStore.hasKey(),
                    credentialError = result.exceptionOrNull()?.message ?: "Could not save API key.",
                    connectionTestMessage = null,
                    connectionTestIsError = false
                )
            }
        }
        return result
    }

    fun removeApiKey() {
        cancelActiveRequest(reasonMessage = null)
        cancelActiveDream(clearDream = true)
        cancelTestRequest()
        credentialStore.clearKey()
        _state.update {
            it.copy(
                hasApiKey = false,
                credentialError = null,
                isSending = false,
                isDreamSending = false,
                isTestingConnection = false,
                activeReflection = null,
                activeDream = null,
                connectionTestMessage = "API key removed from this device.",
                connectionTestIsError = false
            )
        }
    }

    fun setModel(modelId: String) {
        val resolved = AdvisorModelConfig.resolve(modelId).id
        // A test result for the previous model would be misleading here.
        cancelTestRequest()
        settingsStore.setSelectedModelId(resolved)
        // Intentionally NEVER resets dailyRequestCount.
        _state.update {
            it.copy(
                selectedModelId = resolved,
                connectionTestMessage = null,
                connectionTestIsError = false
            )
        }
    }

    fun setDailyLimit(limit: Int) {
        settingsStore.setDailyLimit(limit)
        val prefs = settingsStore.load(clockMillis())
        _state.update {
            it.copy(
                dailyLimit = prefs.dailyLimit,
                dailyRequestCount = prefs.dailyRequestCount,
                dailyDateUtc = prefs.dailyDateUtc
            )
        }
    }

    fun setIncludeMemoryContext(include: Boolean, currentUiState: MaruUiState? = null) {
        settingsStore.setIncludeMemoryContext(include)
        if (!include && _state.value.includeMemoryContext) {
            if (_state.value.isSending) {
                cancelActiveRequest(reasonMessage = "Stopped because Personal Memory sharing was turned off.")
            }
            if (_state.value.isDreamSending) {
                cancelActiveDream(clearDream = true)
            }
        }
        val knowledge = if (_state.value.isEnabled && currentUiState != null) {
            AskMaruContextBuilder.buildKnowledgeSummary(
                uiState = currentUiState,
                includeMemoryContext = include,
                nowMs = clockMillis()
            )
        } else {
            _state.value.knowledgeSummary
        }
        _state.update {
            it.copy(
                includeMemoryContext = include,
                knowledgeSummary = knowledge
            )
        }
    }

    fun clearConnectionStatus() {
        _state.update {
            it.copy(connectionTestMessage = null, connectionTestIsError = false)
        }
    }

    fun updateDraft(text: String) {
        _state.update { it.copy(draftText = text.take(MAX_DRAFT_CHARS)) }
    }

    fun clearFocusContext() {
        _state.update { it.copy(focusContext = null) }
    }

    fun requestOpenSettings() {
        _state.update { it.copy(openSettingsRequestNonce = settingsNonceCounter.incrementAndGet()) }
    }

    fun consumeOpenSettingsRequest() {
        _state.update { it.copy(openSettingsRequestNonce = 0L) }
    }

    /**
     * Prefills an editable contextual question without ever sending a Gemini request automatically.
     */
    fun prepareContextualPrompt(
        prompt: String,
        focus: AskMaruFocusContext? = null
    ) {
        if (!_state.value.isEnabled) return
        _state.update {
            it.copy(
                draftText = prompt.trim().take(MAX_DRAFT_CHARS),
                focusContext = focus,
                lastErrorKind = null,
                lastErrorMessage = null
            )
        }
    }

    fun testConnection() {
        val current = _state.value
        if (!current.isEnabled) {
            _state.update {
                it.copy(
                    connectionTestMessage = "Turn on AI-enhanced Maru before testing the connection.",
                    connectionTestIsError = true
                )
            }
            return
        }
        if (current.isTestingConnection) return
        if (!safeIsOnline()) {
            _state.update {
                it.copy(
                    isOffline = true,
                    connectionTestMessage = "You appear to be offline. Connect to the internet to test Gemini.",
                    connectionTestIsError = true
                )
            }
            return
        }
        val prefs = settingsStore.load(clockMillis())
        if (prefs.dailyLimit > 0 && prefs.dailyRequestCount >= prefs.dailyLimit) {
            _state.update {
                it.copy(
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc,
                    connectionTestMessage = "Local daily limit reached (${prefs.dailyRequestCount}/${prefs.dailyLimit}). Adjust it above to test.",
                    connectionTestIsError = true
                )
            }
            return
        }
        val keyResult = readCredential()
        val apiKey = when (keyResult) {
            is CredentialReadResult.Found -> keyResult.apiKey
            CredentialReadResult.Missing -> {
                _state.update {
                    it.copy(
                        connectionTestMessage = "Save a Gemini API key first.",
                        connectionTestIsError = true
                    )
                }
                return
            }
            is CredentialReadResult.Unavailable -> {
                _state.update {
                    it.copy(
                        connectionTestMessage = keyResult.userMessage,
                        connectionTestIsError = true
                    )
                }
                return
            }
        }

        cancelTestRequest()
        val gen = testGeneration.incrementAndGet()
        val (dateUtc, nextCount) = settingsStore.incrementDailyRequestCount(clockMillis())
        _state.update {
            it.copy(
                isTestingConnection = true,
                isOffline = false,
                dailyRequestCount = nextCount,
                dailyDateUtc = dateUtc,
                connectionTestMessage = "Testing ${AdvisorModelConfig.resolve(prefs.selectedModelId).displayName}…",
                connectionTestIsError = false
            )
        }

        testJob = scope.launch {
            try {
                val result = callRemote {
                    remoteClient.testConnection(apiKey = apiKey, modelId = prefs.selectedModelId)
                }
                if (testGeneration.get() != gen || !_state.value.isEnabled) return@launch
                when (result) {
                    is AdvisorRemoteResult.Success -> _state.update {
                        it.copy(
                            isTestingConnection = false,
                            connectionTestMessage = "Connected to ${AdvisorModelConfig.resolve(prefs.selectedModelId).displayName}.",
                            connectionTestIsError = false
                        )
                    }
                    is AdvisorRemoteResult.Failure -> _state.update {
                        it.copy(
                            isTestingConnection = false,
                            connectionTestMessage = result.userMessage,
                            connectionTestIsError = true
                        )
                    }
                }
            } finally {
                // Only still true if the test ended without publishing a result.
                if (testGeneration.get() == gen) {
                    _state.update {
                        if (it.isTestingConnection) it.copy(isTestingConnection = false, connectionTestMessage = null) else it
                    }
                }
            }
        }
    }

    /** Turns unexpected client exceptions into a plain failure. The exception text is never shown or logged. */
    private suspend fun callRemote(call: suspend () -> AdvisorRemoteResult): AdvisorRemoteResult =
        try {
            call()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.PROVIDER_ERROR,
                userMessage = "Couldn't complete the request to Google Gemini. Please try again."
            )
        }

    /** However a request ended, its loading indicator must not outlive it. */
    private fun finishSending(generation: Long) {
        if (requestGeneration.get() != generation) return
        _state.update { if (it.isSending) it.copy(isSending = false) else it }
    }

    /** A temporary Keystore failure keeps the key marked as saved, so the player isn't asked to enter it again. */
    private fun readCredential(): CredentialReadResult {
        val result = credentialStore.readKey()
        _state.update {
            it.copy(
                hasApiKey = credentialStore.hasKey(),
                credentialError = credentialStore.lastError()
            )
        }
        return result
    }

    /**
     * Explicit, user-initiated Campfire reflection powered by Gemini.
     * Never runs automatically. Falls back gracefully to local deterministic copy whenever
     * offline, disabled, unconfigured, rate-limited, or if Gemini returns an error.
     * Generated reflections are transient (in-memory only) and never stored as authoritative history.
     *
     * [prompt] may quote local memories. It is sent only while memory sharing is on; otherwise Gemini
     * gets wording based on [topic] alone (see [CompanionReflectionPrompt]).
     */
    fun requestCompanionReflection(
        uiState: MaruUiState,
        topic: CompanionReflectionTopic,
        prompt: String,
        localFallbackHeadline: String,
        localFallbackSummary: String,
        focus: AskMaruFocusContext? = null
    ) {
        val current = _state.value
        val sessionKey = AskMaruSessionKey(
            characterId = uiState.activeCharacter?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
            regionCode = uiState.region.name,
            rulesetName = uiState.ruleset.name,
            factionName = uiState.faction.name
        )

        fun publishLocalFallback(kind: AskMaruErrorKind, reason: String, diagnostic: String? = null) {
            val fallback = CompanionAiReflection(
                id = nextMessageId("rf"),
                topicLabel = topic.label,
                headline = localFallbackHeadline,
                summary = localFallbackSummary,
                timestampMs = clockMillis(),
                isFallbackLocal = true,
                fallbackReason = reason
            )
            storeReflection(sessionKey, fallback)
            _state.update {
                it.copy(
                    activeSessionKey = sessionKey,
                    activeReflection = fallback,
                    isSending = false,
                    lastErrorKind = kind,
                    lastErrorMessage = diagnostic?.let { d -> "$reason [$d]" } ?: reason,
                    hasAnySavedMessages = true
                )
            }
        }

        if (!current.isEnabled) {
            publishLocalFallback(
                kind = AskMaruErrorKind.FEATURE_DISABLED,
                reason = "AI-enhanced Maru is turned off — showing local fireside notes."
            )
            return
        }
        if (current.isSending) return

        val reflectionPrompt = CompanionReflectionPrompt(topic = topic, notedPrompt = prompt.trim())

        if (!safeIsOnline()) {
            _state.update { it.copy(isOffline = true) }
            publishLocalFallback(
                kind = AskMaruErrorKind.OFFLINE,
                reason = "You're offline — Maru shared his local fireside notes instead."
            )
            return
        }

        val prefs = settingsStore.load(clockMillis())
        if (prefs.dailyLimit > 0 && prefs.dailyRequestCount >= prefs.dailyLimit) {
            val reason = "Local daily Gemini limit reached (${prefs.dailyRequestCount}/${prefs.dailyLimit}) — showing local notes."
            _state.update {
                it.copy(
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc
                )
            }
            publishLocalFallback(AskMaruErrorKind.LOCAL_DAILY_LIMIT, reason)
            return
        }

        val keyResult = readCredential()
        val apiKey = when (keyResult) {
            is CredentialReadResult.Found -> keyResult.apiKey
            CredentialReadResult.Missing -> {
                publishLocalFallback(
                    kind = AskMaruErrorKind.MISSING_API_KEY,
                    reason = "Add a Gemini API key in AI-enhanced Maru Settings for optional reflections."
                )
                return
            }
            is CredentialReadResult.Unavailable -> {
                publishLocalFallback(AskMaruErrorKind.KEYSTORE_UNAVAILABLE, keyResult.userMessage)
                return
            }
        }

        val effectiveFocus = focus ?: AskMaruFocusContext(
            intentHint = topic.intentHint,
            originLabel = "campfire_reflection"
        )
        // Without memories, a memory topic falls back to the gear the character is wearing now.
        val reflectionIntent = topic.intentHint.takeUnless {
            it == AskMaruIntent.PERSONAL_MEMORY && !prefs.includeMemoryContext
        } ?: AskMaruIntent.GEAR
        val contextBundle = AskMaruContextBuilder.build(
            uiState = uiState,
            question = "",
            focusContext = effectiveFocus,
            includeMemoryContext = prefs.includeMemoryContext,
            nowMs = clockMillis(),
            fixedIntent = reflectionIntent
        )

        cancelActiveRequest(reasonMessage = null)
        val gen = requestGeneration.incrementAndGet()
        val modelOption = AdvisorModelConfig.resolve(prefs.selectedModelId)
        val (dateUtc, nextCount) = settingsStore.incrementDailyRequestCount(clockMillis())
        // Otherwise stopping this request would bring back the previous topic's reflection.
        synchronized(sessionsLock) { reflectionsBySession.remove(sessionKey.storageKey) }

        _state.update {
            it.copy(
                activeSessionKey = sessionKey,
                activeReflection = null,
                isSending = true,
                isOffline = false,
                dailyRequestCount = nextCount,
                dailyDateUtc = dateUtc,
                lastErrorKind = null,
                lastErrorMessage = null,
                knowledgeSummary = contextBundle.knowledgeSummary
            )
        }

        activeJob = scope.launch {
            try {
                val result = callRemote {
                    remoteClient.generateReflection(
                        apiKey = apiKey,
                        modelId = modelOption.id,
                        contextBundle = contextBundle,
                        reflection = reflectionPrompt
                    )
                }
                if (requestGeneration.get() != gen || !_state.value.isEnabled) return@launch
                if (_state.value.activeSessionKey != sessionKey) return@launch

                when (result) {
                    is AdvisorRemoteResult.Success -> {
                        val validated = AskMaruResponseValidator.validateReflection(
                            rawText = result.rawText,
                            contextBundle = contextBundle,
                            finishReason = result.finishReason
                        )
                        if (validated == null) {
                            publishLocalFallback(
                                kind = AskMaruErrorKind.MALFORMED_RESPONSE,
                                reason = "Gemini's reply came back incomplete. Showing Maru's local notes instead."
                            )
                            return@launch
                        }
                        val reflection = CompanionAiReflection(
                            id = nextMessageId("r"),
                            topicLabel = topic.label,
                            headline = validated.headline,
                            summary = validated.summary,
                            caveats = validated.caveats,
                            modelShortBadge = modelOption.shortBadge,
                            timestampMs = clockMillis(),
                            isFallbackLocal = false
                        )
                        storeReflection(sessionKey, reflection)
                        _state.update {
                            it.copy(
                                isSending = false,
                                activeReflection = reflection,
                                lastErrorKind = null,
                                lastErrorMessage = null,
                                hasAnySavedMessages = true
                            )
                        }
                    }
                    // Stopped on purpose, so there is nothing to explain or replace.
                    is AdvisorRemoteResult.Failure -> if (result.kind != AskMaruErrorKind.CANCELLED) {
                        publishLocalFallback(
                            kind = result.kind,
                            reason = ReflectionFallbackText.reason(result),
                            diagnostic = ReflectionFallbackText.diagnostic(result)
                        )
                    }
                }
            } finally {
                finishSending(gen)
            }
        }
    }

    fun dismissCompanionReflection() {
        cancelActiveRequest(reasonMessage = null)
        val key = _state.value.activeSessionKey
        val hasAnySaved = synchronized(sessionsLock) {
            if (key != null) {
                reflectionsBySession.remove(key.storageKey)
            }
            hasAnyTransientContentLocked()
        }
        _state.update {
            it.copy(
                activeReflection = null,
                lastErrorKind = null,
                lastErrorMessage = null,
                hasAnySavedMessages = hasAnySaved
            )
        }
    }

    /**
     * Explicit, single-request sleeping dream powered by Gemini.
     * - Only runs when [isAsleep] is true and AI-enhanced Maru is enabled.
     * - Never runs automatically or retries on failure.
     * - Never saves or persists the dream text; clearing it on wake or character switch.
     * - Roughly one dream in three attempts to weave in a qualifying dungeon drop chosen locally.
     */
    fun requestMaruDream(
        uiState: MaruUiState,
        isAsleep: Boolean
    ) {
        if (!isAsleep) return
        val hero = uiState.activeCharacter ?: return
        val current = _state.value
        if (!current.isEnabled) return
        if (current.isDreamSending) return

        val nowMs = clockMillis()
        val seed = dreamSeedCounter.incrementAndGet()
        val sessionKey = AskMaruSessionKey(
            characterId = hero.id,
            regionCode = uiState.region.name,
            rulesetName = uiState.ruleset.name,
            factionName = uiState.faction.name
        )

        fun publishLocalLine() {
            val fallback = MaruDream(
                id = nextMessageId("df"),
                text = MaruDreamFallbackLines.pick(seed),
                loot = null,
                isLocalFallback = true,
                timestampMs = clockMillis()
            )
            _state.update {
                it.copy(
                    activeSessionKey = sessionKey,
                    activeDream = fallback,
                    isDreamSending = false
                )
            }
        }

        if (!safeIsOnline()) {
            _state.update { it.copy(isOffline = true) }
            publishLocalLine()
            return
        }

        val prefs = settingsStore.load(nowMs)
        if (prefs.dailyLimit > 0 && prefs.dailyRequestCount >= prefs.dailyLimit) {
            _state.update {
                it.copy(
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc
                )
            }
            publishLocalLine()
            return
        }

        val keyResult = readCredential()
        val apiKey = when (keyResult) {
            is CredentialReadResult.Found -> keyResult.apiKey
            CredentialReadResult.Missing, is CredentialReadResult.Unavailable -> {
                publishLocalLine()
                return
            }
        }

        val memorySnippet = if (prefs.includeMemoryContext) {
            MaruDreamSelector.extractActiveCharacterMemorySnippet(uiState, selectionSeed = seed)
        } else {
            null
        }
        val shouldTryLoot = runCatching { lootDreamDecider() }.getOrDefault(false)
        val lootSuggestion = if (shouldTryLoot) {
            val recentIds = settingsStore.recentLootDreamItemIds(
                characterId = hero.id,
                nowMs = nowMs,
                cooldownMs = MaruDreamSelector.LOOT_DREAM_COOLDOWN_MS
            )
            MaruDreamSelector.selectLootCandidate(
                uiState = uiState,
                recentlyDreamedItemIds = recentIds,
                selectionSeed = seed
            )
        } else {
            null
        }

        val dreamPrompt = MaruDreamPrompt(
            characterName = hero.name,
            characterClass = hero.wowClass.displayName,
            characterSpec = hero.spec,
            characterLevel = hero.level,
            memorySnippet = memorySnippet,
            lootItemName = lootSuggestion?.itemName,
            lootDungeonName = lootSuggestion?.dungeonName
        )

        cancelActiveDream(clearDream = true)
        val gen = dreamGeneration.incrementAndGet()
        val modelOption = AdvisorModelConfig.resolve(prefs.selectedModelId)
        val (dateUtc, nextCount) = settingsStore.incrementDailyRequestCount(nowMs)

        _state.update {
            it.copy(
                activeSessionKey = sessionKey,
                activeDream = null,
                isDreamSending = true,
                isOffline = false,
                dailyRequestCount = nextCount,
                dailyDateUtc = dateUtc
            )
        }

        dreamJob = scope.launch {
            try {
                val result = callRemote {
                    remoteClient.generateDream(
                        apiKey = apiKey,
                        modelId = modelOption.id,
                        dreamPrompt = dreamPrompt,
                        memorySharingAllowed = prefs.includeMemoryContext
                    )
                }
                if (dreamGeneration.get() != gen || !_state.value.isEnabled) return@launch
                if (_state.value.activeSessionKey != sessionKey) return@launch

                when (result) {
                    is AdvisorRemoteResult.Success -> {
                        val dreamText = AskMaruResponseValidator.validateDream(
                            rawText = result.rawText,
                            finishReason = result.finishReason
                        )
                        if (dreamText == null) {
                            publishLocalLine()
                            return@launch
                        }
                        if (lootSuggestion != null) {
                            settingsStore.recordLootDreamItem(
                                characterId = hero.id,
                                itemId = lootSuggestion.itemId,
                                nowMs = clockMillis()
                            )
                        }
                        _state.update {
                            it.copy(
                                isDreamSending = false,
                                activeDream = MaruDream(
                                    id = nextMessageId("d"),
                                    text = dreamText,
                                    loot = lootSuggestion,
                                    modelShortBadge = modelOption.shortBadge,
                                    isLocalFallback = false,
                                    timestampMs = clockMillis()
                                )
                            )
                        }
                    }
                    is AdvisorRemoteResult.Failure -> if (result.kind != AskMaruErrorKind.CANCELLED) {
                        publishLocalLine()
                    }
                }
            } finally {
                if (dreamGeneration.get() == gen) {
                    _state.update { if (it.isDreamSending) it.copy(isDreamSending = false) else it }
                }
            }
        }
    }

    fun stopMaruDream() {
        cancelActiveDream(clearDream = true)
    }

    fun dismissMaruDream() {
        cancelActiveDream(clearDream = true)
    }

    fun sendMessage(
        uiState: MaruUiState,
        rawPrompt: String? = null
    ) {
        val current = _state.value
        if (!current.isEnabled) return

        val question = (rawPrompt ?: current.draftText).trim()
        if (question.isBlank() || current.isSending) return

        val sessionKey = AskMaruSessionKey(
            characterId = uiState.activeCharacter?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
            regionCode = uiState.region.name,
            rulesetName = uiState.ruleset.name,
            factionName = uiState.faction.name
        )

        val userMessage = AskMaruMessage(
            id = nextMessageId("u"),
            role = AskMaruMessageRole.USER,
            text = question,
            timestampMs = clockMillis(),
            sentWithMemorySharing = settingsStore.load(clockMillis()).includeMemoryContext
        )
        appendMessage(sessionKey, userMessage)

        val online = safeIsOnline()
        if (!online) {
            appendErrorReply(
                sessionKey = sessionKey,
                kind = AskMaruErrorKind.OFFLINE,
                message = "You're offline right now. Your local gear, gold, and market cards still work—try sending again when connected.",
                retryPrompt = question
            )
            _state.update {
                it.copy(
                    draftText = "",
                    isOffline = true,
                    lastErrorKind = AskMaruErrorKind.OFFLINE,
                    lastErrorMessage = "Offline"
                )
            }
            return
        }

        val prefs = settingsStore.load(clockMillis())
        if (prefs.dailyLimit > 0 && prefs.dailyRequestCount >= prefs.dailyLimit) {
            val msg = "You've hit your local daily limit (${prefs.dailyRequestCount}/${prefs.dailyLimit}). Adjust it in Ask Maru Settings or wait until tomorrow (UTC)."
            appendErrorReply(
                sessionKey = sessionKey,
                kind = AskMaruErrorKind.LOCAL_DAILY_LIMIT,
                message = msg,
                retryPrompt = question
            )
            _state.update {
                it.copy(
                    draftText = "",
                    dailyRequestCount = prefs.dailyRequestCount,
                    dailyDateUtc = prefs.dailyDateUtc,
                    lastErrorKind = AskMaruErrorKind.LOCAL_DAILY_LIMIT,
                    lastErrorMessage = msg
                )
            }
            return
        }

        val keyResult = readCredential()
        val apiKey = when (keyResult) {
            is CredentialReadResult.Found -> keyResult.apiKey
            CredentialReadResult.Missing -> {
                val msg = "Add your Gemini API key in Ask Maru Settings to send questions."
                appendErrorReply(sessionKey, AskMaruErrorKind.MISSING_API_KEY, msg, question)
                _state.update {
                    it.copy(
                        draftText = "",
                        lastErrorKind = AskMaruErrorKind.MISSING_API_KEY,
                        lastErrorMessage = msg
                    )
                }
                return
            }
            is CredentialReadResult.Unavailable -> {
                appendErrorReply(sessionKey, AskMaruErrorKind.KEYSTORE_UNAVAILABLE, keyResult.userMessage, question)
                _state.update {
                    it.copy(
                        draftText = "",
                        lastErrorKind = AskMaruErrorKind.KEYSTORE_UNAVAILABLE,
                        lastErrorMessage = keyResult.userMessage
                    )
                }
                return
            }
        }

        val focus = current.focusContext
        val historySnapshot = synchronized(sessionsLock) {
            sessions[sessionKey.storageKey]
                ?.dropLast(1) // Exclude the just-appended user message from prior turns.
                .orEmpty()
        }
        val contextBundle = AskMaruContextBuilder.build(
            uiState = uiState,
            question = question,
            focusContext = focus,
            includeMemoryContext = prefs.includeMemoryContext,
            nowMs = clockMillis()
        )

        cancelActiveRequest(reasonMessage = null)
        val gen = requestGeneration.incrementAndGet()
        val modelOption = AdvisorModelConfig.resolve(prefs.selectedModelId)
        val (dateUtc, nextCount) = settingsStore.incrementDailyRequestCount(clockMillis())
        val (sessionMessages, hasAnySaved) = synchronized(sessionsLock) {
            sessions[sessionKey.storageKey]?.toList().orEmpty() to sessions.values.any { list -> list.isNotEmpty() }
        }

        _state.update {
            it.copy(
                activeSessionKey = sessionKey,
                messages = sessionMessages,
                draftText = "",
                focusContext = null,
                isSending = true,
                isOffline = false,
                dailyRequestCount = nextCount,
                dailyDateUtc = dateUtc,
                lastErrorKind = null,
                lastErrorMessage = null,
                knowledgeSummary = contextBundle.knowledgeSummary,
                hasAnySavedMessages = hasAnySaved
            )
        }

        activeJob = scope.launch {
            try {
                val result = callRemote {
                    remoteClient.generateAdvice(
                        apiKey = apiKey,
                        modelId = modelOption.id,
                        contextBundle = contextBundle,
                        recentHistory = historySnapshot,
                        userQuestion = question
                    )
                }
                if (requestGeneration.get() != gen || !_state.value.isEnabled) return@launch
                if (_state.value.activeSessionKey != sessionKey) return@launch

                when (result) {
                    is AdvisorRemoteResult.Success -> {
                        val validated = AskMaruResponseValidator.validateOrNull(
                            rawText = result.rawText,
                            contextBundle = contextBundle,
                            finishReason = result.finishReason
                        )
                        if (validated == null) {
                            publishSendError(
                                sessionKey = sessionKey,
                                kind = AskMaruErrorKind.MALFORMED_RESPONSE,
                                message = "Gemini's reply came back incomplete, so Maru set it aside. Try asking again.",
                                retryPrompt = question
                            )
                            return@launch
                        }
                        val maruMessage = AskMaruMessage(
                            id = nextMessageId("m"),
                            role = AskMaruMessageRole.MARU,
                            text = validated.summary,
                            answer = validated,
                            timestampMs = clockMillis(),
                            modelShortBadge = modelOption.shortBadge,
                            intent = contextBundle.intent,
                            sentWithMemorySharing = contextBundle.memorySharingAllowed
                        )
                        appendMessage(sessionKey, maruMessage)
                        val updatedMessages = messagesForSession(sessionKey)
                        _state.update {
                            it.copy(
                                isSending = false,
                                messages = updatedMessages,
                                lastErrorKind = null,
                                lastErrorMessage = null,
                                hasAnySavedMessages = true
                            )
                        }
                    }
                    is AdvisorRemoteResult.Failure -> if (result.kind != AskMaruErrorKind.CANCELLED) {
                        publishSendError(sessionKey, result.kind, result.userMessage, question)
                    }
                }
            } finally {
                finishSending(gen)
            }
        }
    }

    private fun publishSendError(
        sessionKey: AskMaruSessionKey,
        kind: AskMaruErrorKind,
        message: String,
        retryPrompt: String
    ) {
        appendErrorReply(sessionKey, kind, message, retryPrompt)
        val (updatedMessages, hasAnySaved) = synchronized(sessionsLock) {
            sessions[sessionKey.storageKey]?.toList().orEmpty() to sessions.values.any { list -> list.isNotEmpty() }
        }
        _state.update {
            it.copy(
                isSending = false,
                messages = updatedMessages,
                lastErrorKind = kind,
                lastErrorMessage = message,
                hasAnySavedMessages = hasAnySaved
            )
        }
    }

    fun retryLastError(uiState: MaruUiState, retryPrompt: String) {
        if (retryPrompt.isBlank()) return
        sendMessage(uiState = uiState, rawPrompt = retryPrompt)
    }

    fun stopActiveRequest() {
        cancelActiveRequest(reasonMessage = "Stopped waiting for Maru's reply.")
    }

    fun clearActiveSession() {
        cancelActiveRequest(reasonMessage = null)
        cancelActiveDream(clearDream = true)
        val key = _state.value.activeSessionKey ?: return
        val hasAnySaved = synchronized(sessionsLock) {
            sessions.remove(key.storageKey)
            reflectionsBySession.remove(key.storageKey)
            hasAnyTransientContentLocked()
        }
        _state.update {
            it.copy(
                messages = emptyList(),
                activeReflection = null,
                activeDream = null,
                lastErrorKind = null,
                lastErrorMessage = null,
                focusContext = null,
                hasAnySavedMessages = hasAnySaved
            )
        }
    }

    fun clearAllSessions() {
        cancelActiveRequest(reasonMessage = null)
        cancelActiveDream(clearDream = true)
        synchronized(sessionsLock) {
            sessions.clear()
            reflectionsBySession.clear()
        }
        _state.update {
            it.copy(
                messages = emptyList(),
                activeReflection = null,
                activeDream = null,
                lastErrorKind = null,
                lastErrorMessage = null,
                focusContext = null,
                hasAnySavedMessages = false
            )
        }
    }

    fun onCharacterDeleted(characterId: String) {
        val prefix = "$characterId|"
        val removedActive = _state.value.activeSessionKey?.characterId == characterId
        if (removedActive) {
            cancelActiveRequest(reasonMessage = null)
            cancelActiveDream(clearDream = true)
        }
        val hasAnySaved = synchronized(sessionsLock) {
            val keysToRemove = sessions.keys.filter { it.startsWith(prefix) }
            keysToRemove.forEach { sessions.remove(it) }
            val reflectionKeysToRemove = reflectionsBySession.keys.filter { it.startsWith(prefix) }
            reflectionKeysToRemove.forEach { reflectionsBySession.remove(it) }
            hasAnyTransientContentLocked()
        }
        _state.update {
            it.copy(
                messages = if (removedActive) emptyList() else it.messages,
                activeReflection = if (removedActive) null else it.activeReflection,
                activeDream = if (removedActive) null else it.activeDream,
                focusContext = if (removedActive) null else it.focusContext,
                hasAnySavedMessages = hasAnySaved
            )
        }
    }

    fun cancelAll() {
        cancelActiveRequest(reasonMessage = null)
        cancelActiveDream(clearDream = true)
        cancelTestRequest()
    }

    private fun cancelActiveRequest(reasonMessage: String?) {
        requestGeneration.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        _state.update {
            if (it.isSending || reasonMessage != null) {
                it.copy(
                    isSending = false,
                    lastErrorKind = if (reasonMessage != null) AskMaruErrorKind.CANCELLED else it.lastErrorKind,
                    lastErrorMessage = reasonMessage ?: it.lastErrorMessage
                )
            } else {
                it
            }
        }
    }

    private fun cancelActiveDream(clearDream: Boolean) {
        dreamGeneration.incrementAndGet()
        dreamJob?.cancel()
        dreamJob = null
        _state.update {
            if (it.isDreamSending || (clearDream && it.activeDream != null)) {
                it.copy(
                    isDreamSending = false,
                    activeDream = if (clearDream) null else it.activeDream
                )
            } else {
                it
            }
        }
    }

    private fun cancelTestRequest() {
        testGeneration.incrementAndGet()
        testJob?.cancel()
        testJob = null
        _state.update { it.copy(isTestingConnection = false) }
    }

    private fun appendErrorReply(
        sessionKey: AskMaruSessionKey,
        kind: AskMaruErrorKind,
        message: String,
        retryPrompt: String
    ) {
        appendMessage(
            sessionKey,
            AskMaruMessage(
                id = nextMessageId("e"),
                role = AskMaruMessageRole.MARU,
                text = message,
                errorKind = kind,
                errorMessage = message,
                retryPrompt = retryPrompt,
                timestampMs = clockMillis(),
                isError = true
            )
        )
        if (_state.value.activeSessionKey == sessionKey) {
            val updatedMessages = messagesForSession(sessionKey)
            _state.update {
                it.copy(
                    messages = updatedMessages,
                    hasAnySavedMessages = true
                )
            }
        }
    }

    private fun storeReflection(sessionKey: AskMaruSessionKey, reflection: CompanionAiReflection) {
        val key = sessionKey.storageKey
        synchronized(sessionsLock) {
            reflectionsBySession.remove(key)
            reflectionsBySession[key] = reflection
            while (reflectionsBySession.size > MAX_SESSIONS) {
                val oldest = reflectionsBySession.keys.firstOrNull() ?: break
                reflectionsBySession.remove(oldest)
            }
        }
    }

    private fun appendMessage(sessionKey: AskMaruSessionKey, message: AskMaruMessage) {
        val key = sessionKey.storageKey
        synchronized(sessionsLock) {
            val list = sessions.remove(key) ?: mutableListOf()
            list.add(message)
            while (list.size > MAX_MESSAGES_PER_SESSION) {
                list.removeAt(0)
            }
            sessions[key] = list
            while (sessions.size > MAX_SESSIONS) {
                val oldest = sessions.keys.firstOrNull() ?: break
                sessions.remove(oldest)
            }
        }
    }

    private fun nextMessageId(prefix: String): String =
        "${prefix}_${clockMillis()}_${messageIdCounter.incrementAndGet()}"

    private fun safeIsOnline(): Boolean =
        runCatching { isOnlineProvider() }.getOrDefault(true)

    companion object {
        const val MAX_MESSAGES_PER_SESSION = 24
        const val MAX_SESSIONS = 12
        const val MAX_DRAFT_CHARS = 600
    }
}
