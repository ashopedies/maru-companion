package com.example.advisor

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.example.data.CompanionReflectionTopic
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruClientAndLifecycleTest {

    private val heroOne = ForeverCharacter(
        id = "hero_1",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 58,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private val heroTwo = ForeverCharacter(
        id = "hero_2",
        name = "Mira",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 54,
        averageItemLevel = 49,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun defaultOkHttpClient_disablesRedirects_andHasNoLoggingInterceptor() {
        val client = GeminiAdvisorClient.createDefaultClient()
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        assertTrue(client.interceptors.none { it::class.java.name.contains("Logging", ignoreCase = true) })
    }

    @Test
    fun defaultOkHttpClient_disablesConnectionFailureRetries() {
        val client = GeminiAdvisorClient.createDefaultClient()
        assertFalse(client.retryOnConnectionFailure)
    }

    @Test
    fun geminiClient_sendsApiKeyInHeaderNotUrl_andMapsHttpErrorsSafely() = runTest {
        val secretKey = "AIzaSy_HEADER_ONLY_TEST_KEY_12345"
        var capturedUrl = ""
        var capturedHeader: String? = null
        var statusCodeToReturn = 200
        var bodyToReturn = """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"{\"headline\":\"Hi\",\"summary\":\"Ready.\",\"recommendations\":[],\"itemIds\":[],\"caveats\":[],\"followUpPrompts\":[]}"}]}}]}"""

        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addInterceptor { chain ->
                val req = chain.request()
                capturedUrl = req.url.toString()
                capturedHeader = req.header(GeminiAdvisorClient.HEADER_API_KEY)
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCodeToReturn)
                    .message("Mock")
                    .body(bodyToReturn.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val advisor = GeminiAdvisorClient(httpClient = client)
        val ok = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID)
        assertTrue(ok is AdvisorRemoteResult.Success)
        assertEquals(secretKey, capturedHeader)
        assertFalse("API key must never appear in URL", capturedUrl.contains(secretKey))
        assertFalse("URL must not use ?key=", capturedUrl.contains("key="))

        // 401 invalid key
        statusCodeToReturn = 401
        bodyToReturn = """{"error":{"message":"invalid $secretKey"}}"""
        val err401 = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID) as AdvisorRemoteResult.Failure
        assertEquals(AskMaruErrorKind.INVALID_API_KEY, err401.kind)
        assertFalse("Error message must never echo API key", err401.userMessage.contains(secretKey))

        // 404 model unavailable
        statusCodeToReturn = 404
        bodyToReturn = """{"error":{"message":"not found"}}"""
        val err404 = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID) as AdvisorRemoteResult.Failure
        assertEquals(AskMaruErrorKind.MODEL_UNAVAILABLE, err404.kind)

        // 429 rate limited
        statusCodeToReturn = 429
        val err429 = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID) as AdvisorRemoteResult.Failure
        assertEquals(AskMaruErrorKind.RATE_LIMITED, err429.kind)

        // 503 provider error
        statusCodeToReturn = 503
        val err503 = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID) as AdvisorRemoteResult.Failure
        assertEquals(AskMaruErrorKind.PROVIDER_ERROR, err503.kind)

        // SAFETY block
        statusCodeToReturn = 200
        bodyToReturn = """{"candidates":[{"finishReason":"SAFETY"}]}"""
        val safety = advisor.testConnection(secretKey, AdvisorModelConfig.DEFAULT_MODEL_ID) as AdvisorRemoteResult.Failure
        assertEquals(AskMaruErrorKind.BLOCKED_OR_EMPTY, safety.kind)
    }

    @Test
    fun controller_cancelsAndDiscardsLateResponseOnCharacterSwitchAndDisable() = runTest {
        val deferredReply = CompletableDeferred<AdvisorRemoteResult>()
        val fakeRemote = object : AdvisorRemoteClient {
            override suspend fun generateAdvice(
                apiKey: String,
                modelId: String,
                contextBundle: AskMaruContextBundle,
                recentHistory: List<AskMaruMessage>,
                userQuestion: String
            ): AdvisorRemoteResult = deferredReply.await()

            override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
                AdvisorRemoteResult.Success("OK")
        }

        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)
        val controller = AskMaruController(
            scope = scope,
            settingsStore = InMemoryAskMaruSettingsStore(AskMaruStoredPreferences(isEnabled = true)),
            credentialStore = InMemoryAskMaruCredentialStore("AIzaSy_LIFECYCLE_TEST_KEY_123"),
            remoteClient = fakeRemote
        )

        val stateOne = MaruUiState(activeCharacter = heroOne)
        val stateTwo = MaruUiState(activeCharacter = heroTwo)

        controller.syncSessionAndKnowledge(stateOne)
        controller.sendMessage(stateOne, "Best upgrade?")
        assertTrue(controller.state.value.isSending)

        // Switch character before response arrives -> active request cancelled & late reply discarded
        controller.syncSessionAndKnowledge(stateTwo)
        assertFalse(controller.state.value.isSending)
        assertTrue(controller.state.value.messages.isEmpty())

        deferredReply.complete(
            AdvisorRemoteResult.Success(
                rawText = """{"headline":"Late reply","summary":"Should be discarded","recommendations":[],"itemIds":[],"caveats":[],"followUpPrompts":[]}"""
            )
        )
        scope.advanceUntilIdle()

        assertTrue("Late reply must not appear on heroTwo session", controller.state.value.messages.isEmpty())

        // Switch back to heroOne -> only original user question exists, no stale reply
        controller.syncSessionAndKnowledge(stateOne)
        assertEquals(1, controller.state.value.messages.size)
        assertEquals(AskMaruMessageRole.USER, controller.state.value.messages.first().role)

        // Character deletion wipes that character's session cleanly
        controller.onCharacterDeleted(heroOne.id)
        assertTrue(controller.state.value.messages.isEmpty())
        assertNull(controller.state.value.focusContext)
    }

    @Test
    fun controller_enforcesLocalDailyLimit_beforeCallingRemote() = runTest {
        var calls = 0
        val fakeRemote = object : AdvisorRemoteClient {
            override suspend fun generateAdvice(
                apiKey: String,
                modelId: String,
                contextBundle: AskMaruContextBundle,
                recentHistory: List<AskMaruMessage>,
                userQuestion: String
            ): AdvisorRemoteResult {
                calls++
                return AdvisorRemoteResult.Success("{\"headline\":\"OK\",\"summary\":\"OK\",\"recommendations\":[],\"itemIds\":[],\"caveats\":[],\"followUpPrompts\":[]}")
            }

            override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult {
                calls++
                return AdvisorRemoteResult.Success("OK")
            }
        }

        val fixedNow = 1_767_225_600_000L
        val settings = InMemoryAskMaruSettingsStore(
            AskMaruStoredPreferences(
                isEnabled = true,
                dailyLimit = 15,
                dailyRequestCount = 15,
                dailyDateUtc = SharedPreferencesAskMaruSettingsStore.formatUtcDate(fixedNow)
            )
        )
        val controller = AskMaruController(
            scope = TestScope(StandardTestDispatcher(testScheduler)),
            settingsStore = settings,
            credentialStore = InMemoryAskMaruCredentialStore("AIzaSy_LIMIT_TEST_KEY_123"),
            remoteClient = fakeRemote,
            clockMillis = { fixedNow }
        )

        val state = MaruUiState(activeCharacter = heroOne)
        controller.syncSessionAndKnowledge(state)
        controller.sendMessage(state, "One more question")
        assertEquals(0, calls)
        assertEquals(AskMaruErrorKind.LOCAL_DAILY_LIMIT, controller.state.value.lastErrorKind)

        controller.testConnection()
        assertEquals(0, calls)
        assertTrue(controller.state.value.connectionTestIsError)
    }

    private class LifecycleFakeRepo(
        initialChars: List<ForeverCharacter>,
        activeId: String
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(initialChars)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(
            UserPreferences(
                id = "local",
                userId = "local",
                defaultRegion = "EU",
                defaultRuleset = "Normal",
                defaultFaction = "HORDE",
                activeCharacterId = activeId
            )
        )

        val characterSubscriberCount: Int
            get() = charsFlow.subscriptionCount.value

        val preferencesSubscriberCount: Int
            get() = prefsFlow.subscriptionCount.value

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefsFlow.value = UserPreferences(
                id = "local",
                userId = "local",
                defaultRegion = region.code,
                defaultRuleset = ruleset.apiName,
                defaultFaction = faction.name,
                activeCharacterId = activeCharacterId
            )
            return Result.success(Unit)
        }

        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            charsFlow.value = charsFlow.value.filterNot { it.id == character.id } + character
            return Result.success(character.id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            charsFlow.value = charsFlow.value.filterNot { it.id == characterId }
            return Result.success(Unit)
        }

        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())
        override suspend fun saveSimProfile(
            characterId: String,
            label: String,
            fightStyle: FightStyle,
            fightDurationSec: Int,
            buffFlags: List<String>,
            simulatedDps: Double,
            overrideSlot: String?,
            overrideItemId: Int?
        ): Result<Unit> = Result.success(Unit)
    }

    @Test
    fun viewModel_disabledAskMaru_releasesUiStateAndStopsResetTimersWhenUnsubscribed() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            runTest(dispatcher) {
                try {
                    val baseEpochMs = 1_767_225_600_000L
                    val clockCalls = AtomicInteger(0)
                    val repo = LifecycleFakeRepo(listOf(heroOne, heroTwo), activeId = heroOne.id)
                    val marketClient = SaddlebagAndNewsClient(
                        clockMillis = { baseEpochMs + testScheduler.currentTime },
                        ioDispatcher = dispatcher,
                        saddlebagFetcher = { _, _, _ -> Result.failure(IOException("unused")) }
                    )
                    val vm = ViewModelProvider(
                        vmStore,
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                                repository = repo,
                                marketClient = marketClient,
                                currentUserId = "local",
                                clockMillis = {
                                    clockCalls.incrementAndGet()
                                    baseEpochMs + testScheduler.currentTime
                                },
                                autoFetchOnInit = false
                            ) as T
                        }
                    )[MaruViewModel::class.java]

                    // Without any external collector, upstream flows must remain unsubscribed.
                    runCurrent()
                    assertEquals(0, repo.characterSubscriberCount)
                    assertEquals(0, repo.preferencesSubscriberCount)
                    assertFalse(vm.uiState.value.askMaru.isEnabled)

                    val collectJob = backgroundScope.launch { vm.uiState.collect() }
                    runCurrent()
                    assertTrue(repo.characterSubscriberCount > 0)
                    assertTrue(repo.preferencesSubscriberCount > 0)
                    assertEquals(heroOne.id, vm.uiState.value.activeCharacter?.id)
                    assertTrue(vm.resetTimers.value.isNotEmpty())
                    assertNull(vm.uiState.value.askMaru.knowledgeSummary)

                    // Confirm reset timers actually tick while externally subscribed (default 30s interval).
                    val initialRemaining = vm.resetTimers.value.first().remainingMillis
                    val callsBeforeTicks = clockCalls.get()
                    advanceTimeBy(60_000L)
                    runCurrent()
                    assertEquals(initialRemaining - 60_000L, vm.resetTimers.value.first().remainingMillis)
                    assertTrue(
                        "Expected reset timer ticks to invoke clock while subscribed",
                        clockCalls.get() > callsBeforeTicks
                    )

                    // Cancel external collector and advance past all 3 nested WhileSubscribed(5000) shutdown delays:
                    // uiState (5s) -> resetTimers (5s) -> preferencesFlow (5s) = 15s total.
                    collectJob.cancel()
                    runCurrent()
                    advanceTimeBy(20_000L)
                    runCurrent()
                    assertEquals(0, repo.characterSubscriberCount)
                    assertEquals(0, repo.preferencesSubscriberCount)

                    val callsAfterShutdown = clockCalls.get()
                    val remainingAtShutdown = vm.resetTimers.value.first().remainingMillis

                    // Advance multiple default 30s reset tick intervals BEFORE vmStore.clear().
                    advanceTimeBy(120_000L)
                    runCurrent()
                    assertEquals(
                        "resetTimers must stop ticking once external uiState collectors cancel",
                        callsAfterShutdown,
                        clockCalls.get()
                    )
                    assertEquals(
                        "resetTimers countdown must stop advancing once shut down",
                        remainingAtShutdown,
                        vm.resetTimers.value.first().remainingMillis
                    )
                } finally {
                    vmStore.clear()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModel_enabledAskMaru_cancelsInFlightOnCharacterSwitch_refreshesKnowledge_andShutsDown() {
        val dispatcher = StandardTestDispatcher()
        Dispatchers.setMain(dispatcher)
        val vmStore = ViewModelStore()
        try {
            runTest(dispatcher) {
                try {
                    val remoteCallCount = AtomicInteger(0)
                    val deferredReply = CompletableDeferred<AdvisorRemoteResult>()
                    val fakeRemote = object : AdvisorRemoteClient {
                        override suspend fun generateAdvice(
                            apiKey: String,
                            modelId: String,
                            contextBundle: AskMaruContextBundle,
                            recentHistory: List<AskMaruMessage>,
                            userQuestion: String
                        ): AdvisorRemoteResult {
                            remoteCallCount.incrementAndGet()
                            return deferredReply.await()
                        }

                        override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
                            AdvisorRemoteResult.Success("OK")
                    }

                    val baseEpochMs = 1_767_225_600_000L
                    val clockCalls = AtomicInteger(0)
                    val repo = LifecycleFakeRepo(listOf(heroOne, heroTwo), activeId = heroOne.id)
                    val marketClient = SaddlebagAndNewsClient(
                        clockMillis = { baseEpochMs + testScheduler.currentTime },
                        ioDispatcher = dispatcher,
                        saddlebagFetcher = { _, _, _ -> Result.failure(IOException("unused")) }
                    )
                    val vm = ViewModelProvider(
                        vmStore,
                        object : ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST")
                            override fun <T : ViewModel> create(modelClass: Class<T>): T = MaruViewModel(
                                repository = repo,
                                marketClient = marketClient,
                                currentUserId = "local",
                                clockMillis = {
                                    clockCalls.incrementAndGet()
                                    baseEpochMs + testScheduler.currentTime
                                },
                                autoFetchOnInit = false,
                                askMaruSettingsStore = InMemoryAskMaruSettingsStore(AskMaruStoredPreferences(isEnabled = true)),
                                askMaruCredentialStore = InMemoryAskMaruCredentialStore("AIzaSy_VM_LIFECYCLE_TEST_KEY"),
                                advisorClient = fakeRemote
                            ) as T
                        }
                    )[MaruViewModel::class.java]

                    // Without any external collector, upstream flows must remain unsubscribed even when enabled.
                    runCurrent()
                    assertEquals(0, repo.characterSubscriberCount)
                    assertEquals(0, repo.preferencesSubscriberCount)
                    assertEquals("Startup must make zero automatic Gemini calls", 0, remoteCallCount.get())

                    val collectJob = backgroundScope.launch { vm.uiState.collect() }
                    runCurrent()
                    assertTrue(repo.characterSubscriberCount > 0)
                    assertTrue(repo.preferencesSubscriberCount > 0)
                    assertEquals(heroOne.id, vm.uiState.value.askMaru.activeSessionKey?.characterId)
                    assertNotNull(vm.uiState.value.askMaru.knowledgeSummary)
                    assertTrue(vm.uiState.value.askMaru.knowledgeSummary!!.characterLabel.contains(heroOne.name))
                    assertEquals("Subscribing to uiState must make zero automatic Gemini calls", 0, remoteCallCount.get())

                    // Start explicit user-initiated Campfire reflection on heroOne
                    vm.requestCompanionReflection(
                        topic = CompanionReflectionTopic.JOURNEY,
                        prompt = "Reflect briefly on Toren's recent check-ins.",
                        localFallbackHeadline = "Local fallback",
                        localFallbackSummary = "Local fallback summary"
                    )
                    runCurrent()
                    assertEquals(1, remoteCallCount.get())
                    assertTrue(vm.uiState.value.askMaru.isSending)

                    // Switch active character -> cancels request, isolates reflection, updates knowledgeSummary
                    vm.selectCharacter(heroTwo.id)
                    runCurrent()
                    assertEquals(heroTwo.id, vm.uiState.value.askMaru.activeSessionKey?.characterId)
                    assertFalse(vm.uiState.value.askMaru.isSending)
                    assertNull(vm.uiState.value.askMaru.activeReflection)
                    assertTrue(vm.uiState.value.askMaru.knowledgeSummary!!.characterLabel.contains(heroTwo.name))
                    assertEquals("Character switch must not trigger Gemini calls", 1, remoteCallCount.get())

                    // Late reply from heroOne must be discarded cleanly
                    deferredReply.complete(
                        AdvisorRemoteResult.Success(
                            rawText = """{"headline":"Late","summary":"Discard me","recommendations":[],"itemIds":[],"caveats":[],"followUpPrompts":[]}"""
                        )
                    )
                    runCurrent()
                    assertNull(vm.uiState.value.askMaru.activeReflection)

                    // Switch back -> late reflection was never stored on heroOne either
                    vm.selectCharacter(heroOne.id)
                    runCurrent()
                    assertNull(vm.uiState.value.askMaru.activeReflection)

                    // Confirm reset timers actually tick while subscribed with AI-enhanced Maru enabled.
                    val initialRemaining = vm.resetTimers.value.first().remainingMillis
                    val callsBeforeTicks = clockCalls.get()
                    advanceTimeBy(60_000L)
                    runCurrent()
                    assertEquals(initialRemaining - 60_000L, vm.resetTimers.value.first().remainingMillis)
                    assertTrue(
                        "Expected reset timer ticks to invoke clock while subscribed",
                        clockCalls.get() > callsBeforeTicks
                    )

                    // Unsubscribing cleanly shuts down upstream flows and resetTimers across all 3 nested
                    // WhileSubscribed(5000) layers (5s uiState + 5s resetTimers + 5s preferencesFlow = 15s).
                    collectJob.cancel()
                    runCurrent()
                    advanceTimeBy(20_000L)
                    runCurrent()
                    assertEquals(0, repo.characterSubscriberCount)
                    assertEquals(0, repo.preferencesSubscriberCount)

                    val callsAfterShutdown = clockCalls.get()
                    val remainingAtShutdown = vm.resetTimers.value.first().remainingMillis
                    advanceTimeBy(120_000L)
                    runCurrent()
                    assertEquals(
                        "resetTimers must stop ticking after unsubscribe even when Ask Maru is enabled",
                        callsAfterShutdown,
                        clockCalls.get()
                    )
                    assertEquals(
                        "resetTimers countdown must stop advancing once shut down",
                        remainingAtShutdown,
                        vm.resetTimers.value.first().remainingMillis
                    )
                } finally {
                    vmStore.clear()
                }
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
