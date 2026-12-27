package com.example.advisor

import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
}
