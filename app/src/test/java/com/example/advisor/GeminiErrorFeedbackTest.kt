package com.example.advisor

import com.example.data.CompanionReflectionTopic
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiErrorFeedbackTest {

    private fun fail(code: Int, body: String, modelId: String): AdvisorRemoteResult.Failure {
        var result: AdvisorRemoteResult.Failure? = null
        runTest {
            val client = GeminiAdvisorClient(
                httpClient = OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(code)
                            .message("Synthetic")
                            .body(body.toResponseBody("application/json".toMediaType()))
                            .build()
                    }
                    .build()
            )
            result = client.testConnection(FAKE_KEY, modelId) as AdvisorRemoteResult.Failure
        }
        return result!!
    }

    @Test
    fun http403_withoutKeySignal_isPermissionDenied_notInvalidKey() {
        val f = fail(403, """{"error":{"status":"PERMISSION_DENIED","message":"API not enabled"}}""", AdvisorModelConfig.DEFAULT_MODEL_ID)
        assertEquals(AskMaruErrorKind.PERMISSION_DENIED, f.kind)
        assertEquals(403, f.httpCode)
        assertFalse(f.userMessage.contains("rejected this API key"))
    }

    @Test
    fun http403_withKeySignal_andHttp401_areInvalidKey() {
        val body = """{"error":{"details":[{"reason":"API_KEY_INVALID"}]}}"""
        assertEquals(AskMaruErrorKind.INVALID_API_KEY, fail(403, body, AdvisorModelConfig.DEFAULT_MODEL_ID).kind)
        assertEquals(AskMaruErrorKind.INVALID_API_KEY, fail(401, "{}", AdvisorModelConfig.DEFAULT_MODEL_ID).kind)
    }

    @Test
    fun http429_suggestsFlashLiteOnlyWhenNotAlreadySelected() {
        val onHelium = fail(429, "{}", AdvisorModelConfig.DEFAULT_MODEL_ID)
        assertEquals(AskMaruErrorKind.RATE_LIMITED, onHelium.kind)
        assertTrue(onHelium.userMessage.contains("Flash-Lite"))

        val onLite = fail(429, "{}", AdvisorModelConfig.LIGHTWEIGHT_MODEL_ID)
        assertEquals(AskMaruErrorKind.RATE_LIMITED, onLite.kind)
        assertTrue(onLite.userMessage.contains("Flash-Lite")) // names the model in use
        assertFalse(onLite.userMessage.contains("try Gemini", ignoreCase = true))
        assertFalse(onLite.userMessage.contains("Settings"))
    }

    @Test
    fun http503_isFriendly_withoutHttpDetail_butKeepsCode() {
        val f = fail(503, "{}", AdvisorModelConfig.DEFAULT_MODEL_ID)
        assertEquals(AskMaruErrorKind.PROVIDER_ERROR, f.kind)
        assertEquals(503, f.httpCode)
        assertFalse(f.userMessage.contains("HTTP"))
        assertFalse(f.userMessage.contains("503"))
        assertFalse(fail(418, "{}", AdvisorModelConfig.DEFAULT_MODEL_ID).userMessage.contains("418"))
    }

    @Test
    fun errorMessages_neverEchoApiKey() {
        for (code in listOf(400, 401, 403, 404, 429, 500, 503)) {
            val f = fail(code, """{"error":{"message":"bad $FAKE_KEY"}}""", AdvisorModelConfig.DEFAULT_MODEL_ID)
            assertFalse(f.userMessage.contains(FAKE_KEY))
            assertFalse(ReflectionFallbackText.reason(f).contains(FAKE_KEY))
            assertFalse(ReflectionFallbackText.diagnostic(f).contains(FAKE_KEY))
        }
    }

    @Test
    fun reflectionFailure_showsLabelledLocalNotes_withDiagnosticOnlyInState() {
        val scope = TestScope(StandardTestDispatcher())
        val remote = object : AdvisorRemoteClient {
            override suspend fun generateAdvice(
                apiKey: String,
                modelId: String,
                contextBundle: AskMaruContextBundle,
                recentHistory: List<AskMaruMessage>,
                userQuestion: String
            ): AdvisorRemoteResult = AdvisorRemoteResult.Failure(
                AskMaruErrorKind.PROVIDER_ERROR, "Gemini is busy right now. Try again in a moment.", 503
            )

            override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
                AdvisorRemoteResult.Failure(AskMaruErrorKind.PROVIDER_ERROR, "x", 503)
        }
        val controller = AskMaruController(
            scope = scope,
            settingsStore = InMemoryAskMaruSettingsStore(AskMaruStoredPreferences(isEnabled = true, dailyLimit = 0)),
            credentialStore = InMemoryAskMaruCredentialStore(FAKE_KEY),
            remoteClient = remote,
            clockMillis = { TEST_NOW_MS }
        )
        controller.requestCompanionReflection(
            MaruUiState(activeCharacter = testHero()),
            CompanionReflectionTopic.JOURNEY,
            "Reflect.",
            "Local headline",
            "Local summary"
        )
        scope.advanceUntilIdle()

        val shown = controller.state.value.activeReflection
        assertNotNull(shown)
        assertTrue(shown!!.isFallbackLocal)
        assertEquals("Local headline", shown.headline)
        assertEquals(
            "Gemini is busy right now. Try again in a moment. Showing Maru's local notes instead.",
            shown.fallbackReason
        )
        assertFalse(shown.fallbackReason.orEmpty().contains("HTTP"))
        assertTrue(controller.state.value.lastErrorMessage.orEmpty().contains("HTTP 503"))
        assertNull(shown.modelShortBadge)
    }

    @Test
    fun reflectionReason_isNotRepeated_andAvoidsQuestionWording() {
        val already = AdvisorRemoteResult.Failure(AskMaruErrorKind.TIMEOUT, "Slow. Showing Maru's local notes instead.")
        assertEquals("Slow. Showing Maru's local notes instead.", ReflectionFallbackText.reason(already))
        val blocked = AdvisorRemoteResult.Failure(AskMaruErrorKind.BLOCKED_OR_EMPTY, "Try rephrasing it.")
        assertEquals(
            "Gemini couldn't finish this reflection. Showing Maru's local notes instead.",
            ReflectionFallbackText.reason(blocked)
        )
    }
}
