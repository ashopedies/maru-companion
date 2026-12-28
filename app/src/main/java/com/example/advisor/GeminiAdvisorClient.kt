package com.example.advisor

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

interface AdvisorRemoteClient {
    suspend fun generateAdvice(
        apiKey: String,
        modelId: String,
        contextBundle: AskMaruContextBundle,
        recentHistory: List<AskMaruMessage>,
        userQuestion: String
    ): AdvisorRemoteResult

    /** One Campfire reflection. Memory-derived wording is included only if the bundle carries consent. */
    suspend fun generateReflection(
        apiKey: String,
        modelId: String,
        contextBundle: AskMaruContextBundle,
        reflection: CompanionReflectionPrompt
    ): AdvisorRemoteResult = generateAdvice(
        apiKey = apiKey,
        modelId = modelId,
        contextBundle = contextBundle,
        recentHistory = emptyList(),
        userQuestion = reflection.textFor(contextBundle.memorySharingAllowed)
    )

    /** One sleeping Campfire dream. Memory snippet is gated at payload construction. */
    suspend fun generateDream(
        apiKey: String,
        modelId: String,
        dreamPrompt: MaruDreamPrompt,
        memorySharingAllowed: Boolean
    ): AdvisorRemoteResult = AdvisorRemoteResult.Failure(
        kind = AskMaruErrorKind.PROVIDER_ERROR,
        userMessage = "Dreams are not supported by this client."
    )

    suspend fun testConnection(
        apiKey: String,
        modelId: String
    ): AdvisorRemoteResult
}

/**
 * Direct HTTPS REST client for Google Gemini (`generativelanguage.googleapis.com`).
 *
 * Security & privacy safeguards:
 * - Dedicated [OkHttpClient] with NO logging interceptor and redirects disabled.
 * - API key sent exclusively in the `x-goog-api-key` header (never in URL query parameters).
 * - Strict HTTPS host validation before sending any request.
 * - Refuses a malformed key before building a request, so no exception text can quote it.
 * - Never includes API keys, raw headers, or stack traces in returned error messages.
 * - Cancels the in-flight OkHttp [Call] immediately when the coroutine is cancelled.
 */
class GeminiAdvisorClient(
    private val httpClient: OkHttpClient = createDefaultClient(),
    private val endpointOverride: ((String) -> String)? = null,
    private val enforceOfficialHost: Boolean = true
) : AdvisorRemoteClient {

    override suspend fun generateAdvice(
        apiKey: String,
        modelId: String,
        contextBundle: AskMaruContextBundle,
        recentHistory: List<AskMaruMessage>,
        userQuestion: String
    ): AdvisorRemoteResult {
        val model = AdvisorModelConfig.resolve(modelId)
        val payload = structuredPayload(
            systemInstruction = AskMaruPromptAndPersonality.systemInstruction,
            contents = AskMaruPromptAndPersonality.buildUserContents(
                contextBundle = contextBundle,
                recentHistory = recentHistory,
                userQuestion = userQuestion
            ),
            responseSchema = AskMaruPromptAndPersonality.buildResponseSchema(),
            maxOutputTokens = model.maxOutputTokens,
            thinkingLevel = model.defaultThinkingLevel.takeIf { model.supportsThinkingConfig }
        )
        return executeRequest(apiKey = apiKey, modelId = model.id, bodyJson = payload)
    }

    override suspend fun generateReflection(
        apiKey: String,
        modelId: String,
        contextBundle: AskMaruContextBundle,
        reflection: CompanionReflectionPrompt
    ): AdvisorRemoteResult {
        val model = AdvisorModelConfig.resolve(modelId)
        val payload = structuredPayload(
            systemInstruction = AskMaruPromptAndPersonality.reflectionSystemInstruction,
            contents = AskMaruPromptAndPersonality.buildReflectionContents(contextBundle, reflection),
            responseSchema = AskMaruPromptAndPersonality.buildReflectionSchema(),
            maxOutputTokens = model.reflectionMaxOutputTokens,
            thinkingLevel = model.reflectionThinkingLevel.takeIf { model.supportsThinkingConfig }
        )
        return executeRequest(apiKey = apiKey, modelId = model.id, bodyJson = payload)
    }

    override suspend fun generateDream(
        apiKey: String,
        modelId: String,
        dreamPrompt: MaruDreamPrompt,
        memorySharingAllowed: Boolean
    ): AdvisorRemoteResult {
        val model = AdvisorModelConfig.resolve(modelId)
        val payload = structuredPayload(
            systemInstruction = AskMaruPromptAndPersonality.dreamSystemInstruction,
            contents = AskMaruPromptAndPersonality.buildDreamContents(
                dreamPrompt = dreamPrompt,
                memorySharingAllowed = memorySharingAllowed
            ),
            responseSchema = AskMaruPromptAndPersonality.buildDreamSchema(),
            maxOutputTokens = model.reflectionMaxOutputTokens,
            thinkingLevel = model.reflectionThinkingLevel.takeIf { model.supportsThinkingConfig },
            temperature = DREAM_TEMPERATURE
        )
        return executeRequest(apiKey = apiKey, modelId = model.id, bodyJson = payload)
    }

    private fun structuredPayload(
        systemInstruction: String,
        contents: JSONArray,
        responseSchema: JSONObject,
        maxOutputTokens: Int,
        thinkingLevel: String?,
        temperature: Double = 0.35
    ): JSONObject {
        val generationConfig = JSONObject()
            .put("temperature", temperature)
            .put("maxOutputTokens", maxOutputTokens)
            .put("responseMimeType", "application/json")
            .put("responseSchema", responseSchema)
        if (!thinkingLevel.isNullOrBlank()) {
            generationConfig.put("thinkingConfig", JSONObject().put("thinkingLevel", thinkingLevel))
        }
        return JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
            )
            .put("contents", contents)
            .put("generationConfig", generationConfig)
    }

    override suspend fun testConnection(
        apiKey: String,
        modelId: String
    ): AdvisorRemoteResult {
        val model = AdvisorModelConfig.resolve(modelId)
        val generationConfig = JSONObject()
            .put("temperature", 0.0)
            .put("maxOutputTokens", CONNECTION_TEST_MAX_OUTPUT_TOKENS)

        if (model.supportsThinkingConfig && !model.testThinkingLevel.isNullOrBlank()) {
            generationConfig.put(
                "thinkingConfig",
                JSONObject().put("thinkingLevel", model.testThinkingLevel)
            )
        }

        val payload = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK.")))
                )
            )
            .put("generationConfig", generationConfig)

        return executeRequest(
            apiKey = apiKey,
            modelId = model.id,
            bodyJson = payload,
            acceptTokenLimitWithoutText = true
        )
    }

    private suspend fun executeRequest(
        apiKey: String,
        modelId: String,
        bodyJson: JSONObject,
        acceptTokenLimitWithoutText: Boolean = false
    ): AdvisorRemoteResult {
        if (apiKey.isBlank()) {
            return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.MISSING_API_KEY,
                userMessage = "Add your Gemini API key in Ask Maru Settings first."
            )
        }
        val cleanedKey = GeminiApiKeyFormat.normalizeOrNull(apiKey)
            ?: return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.INVALID_API_KEY,
                userMessage = "Your saved Gemini API key isn't in a usable format. Enter it again in Ask Maru Settings."
            )

        val rawUrl = endpointOverride?.invoke(modelId) ?: AdvisorModelConfig.endpointUrl(modelId)
        val parsedUrl = rawUrl.toHttpUrlOrNull()
        if (parsedUrl == null ||
            (enforceOfficialHost && (!parsedUrl.isHttps || parsedUrl.host != AdvisorModelConfig.GEMINI_API_HOST))
        ) {
            return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.BAD_REQUEST,
                userMessage = "Blocked an unexpected Gemini endpoint address."
            )
        }

        val request = Request.Builder()
            .url(parsedUrl)
            .header(HEADER_API_KEY, cleanedKey)
            .header("Content-Type", JSON_CONTENT_TYPE)
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isActive) return
                    val failure = when {
                        call.isCanceled() -> AdvisorRemoteResult.Failure(
                            kind = AskMaruErrorKind.CANCELLED,
                            userMessage = "Stopped waiting for Maru's reply."
                        )
                        e is SocketTimeoutException -> AdvisorRemoteResult.Failure(
                            kind = AskMaruErrorKind.TIMEOUT,
                            userMessage = "Gemini took too long to answer. Try again in a moment."
                        )
                        e is UnknownHostException -> AdvisorRemoteResult.Failure(
                            kind = AskMaruErrorKind.OFFLINE,
                            userMessage = "Couldn't reach Google Gemini. Check your connection and try again."
                        )
                        else -> AdvisorRemoteResult.Failure(
                            kind = AskMaruErrorKind.PROVIDER_ERROR,
                            userMessage = "Couldn't complete the request to Google Gemini. Please try again."
                        )
                    }
                    continuation.resume(failure)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!continuation.isActive) return
                        val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                        if (!resp.isSuccessful) {
                            continuation.resume(mapHttpError(resp.code, rawBody, modelId))
                            return
                        }
                        continuation.resume(parseSuccessBody(rawBody, acceptTokenLimitWithoutText))
                    }
                }
            })
        }
    }

    private fun mapHttpError(
        code: Int,
        rawBody: String,
        modelId: String
    ): AdvisorRemoteResult.Failure {
        val modelLabel = AdvisorModelConfig.resolve(modelId).displayName
        val normalizedBody = rawBody.lowercase()
        return when (code) {
            401 -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.INVALID_API_KEY,
                userMessage = "Google Gemini rejected this API key. Check it in Ask Maru Settings.",
                httpCode = code
            )
            // 403 is usually a project, region or API-enablement restriction, not a bad key.
            403 -> if (looksLikeKeyProblem(normalizedBody)) {
                AdvisorRemoteResult.Failure(
                    kind = AskMaruErrorKind.INVALID_API_KEY,
                    userMessage = "Google Gemini rejected this API key. Check it in Ask Maru Settings.",
                    httpCode = code
                )
            } else {
                AdvisorRemoteResult.Failure(
                    kind = AskMaruErrorKind.PERMISSION_DENIED,
                    userMessage = "Google Gemini denied access for this key or project. Check that the Gemini API is enabled and available for your account or region.",
                    httpCode = code
                )
            }
            404 -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.MODEL_UNAVAILABLE,
                userMessage = "$modelLabel isn't available for this Google project right now. Try switching models in Ask Maru Settings.",
                httpCode = code
            )
            429 -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.RATE_LIMITED,
                userMessage = rateLimitMessage(modelId, modelLabel),
                httpCode = code
            )
            400 -> {
                if (looksLikeKeyProblem(normalizedBody)) {
                    AdvisorRemoteResult.Failure(
                        kind = AskMaruErrorKind.INVALID_API_KEY,
                        userMessage = "That Gemini API key isn't valid. Double-check it in Ask Maru Settings.",
                        httpCode = code
                    )
                } else {
                    AdvisorRemoteResult.Failure(
                        kind = AskMaruErrorKind.BAD_REQUEST,
                        userMessage = "Gemini couldn't accept that request format. Try switching models or shortening your question.",
                        httpCode = code
                    )
                }
            }
            503 -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.PROVIDER_ERROR,
                userMessage = "Gemini is busy right now. Try again in a moment.",
                httpCode = code
            )
            in 500..599 -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.PROVIDER_ERROR,
                userMessage = "Gemini hit a temporary problem. Try again shortly.",
                httpCode = code
            )
            else -> AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.PROVIDER_ERROR,
                userMessage = "Gemini sent an unexpected response. Try again later.",
                httpCode = code
            )
        }
    }

    private fun looksLikeKeyProblem(normalizedBody: String): Boolean =
        normalizedBody.contains("api_key_invalid") ||
            normalizedBody.contains("api key not valid") ||
            normalizedBody.contains("api key expired") ||
            normalizedBody.contains("api_key_expired")

    private fun rateLimitMessage(modelId: String, modelLabel: String): String =
        if (modelId == AdvisorModelConfig.LIGHTWEIGHT_MODEL_ID) {
            "$modelLabel has reached its rate limit or daily quota. Wait a while, or check your quota in Google AI Studio."
        } else {
            "$modelLabel has reached its rate limit or daily quota. Wait a bit, or try Gemini 3.5 Flash-Lite in Ask Maru Settings."
        }

    private fun parseSuccessBody(rawBody: String, acceptTokenLimitWithoutText: Boolean): AdvisorRemoteResult {
        val root = runCatching { JSONObject(rawBody) }.getOrNull()
            ?: return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.MALFORMED_RESPONSE,
                userMessage = "Gemini sent back a response Maru couldn't read."
            )

        val promptFeedback = root.optJSONObject("promptFeedback")
        if (promptFeedback?.optString("blockReason").orEmpty().isNotBlank()) {
            return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.BLOCKED_OR_EMPTY,
                userMessage = "That prompt was blocked before Gemini could answer. Try rephrasing it."
            )
        }

        val candidates = root.optJSONArray("candidates")
        val first = candidates?.optJSONObject(0)
            ?: return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.BLOCKED_OR_EMPTY,
                userMessage = "Gemini didn't return an answer for that question. Try rephrasing it."
            )

        val finishReason = first.optString("finishReason").takeIf { it.isNotBlank() }
        if (finishReason.equals("SAFETY", ignoreCase = true) ||
            finishReason.equals("RECITATION", ignoreCase = true) ||
            finishReason.equals("PROHIBITED_CONTENT", ignoreCase = true)
        ) {
            return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.BLOCKED_OR_EMPTY,
                userMessage = "Gemini paused on that reply for safety filtering. Try asking another way."
            )
        }

        val parts = first.optJSONObject("content")?.optJSONArray("parts")
        val textBuilder = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                val t = part.optString("text", "")
                if (t.isNotEmpty()) textBuilder.append(t)
            }
        }
        val text = textBuilder.toString().trim()
        if (text.isBlank() && finishReason.equals("MAX_TOKENS", ignoreCase = true)) {
            // Thinking used the whole allowance. The key and model still worked, which is all a test asks.
            return if (acceptTokenLimitWithoutText) {
                AdvisorRemoteResult.Success(rawText = "", finishReason = finishReason)
            } else {
                AdvisorRemoteResult.Failure(
                    kind = AskMaruErrorKind.MALFORMED_RESPONSE,
                    userMessage = "Gemini ran out of room before finishing that reply."
                )
            }
        }
        if (text.isBlank()) {
            return AdvisorRemoteResult.Failure(
                kind = AskMaruErrorKind.BLOCKED_OR_EMPTY,
                userMessage = "Gemini sent an empty reply. Try asking again."
            )
        }
        return AdvisorRemoteResult.Success(rawText = text, finishReason = finishReason)
    }

    companion object {
        const val HEADER_API_KEY = "x-goog-api-key"
        private const val CONNECTION_TEST_MAX_OUTPUT_TOKENS = 256
        private const val DREAM_TEMPERATURE = 0.7
        private const val JSON_CONTENT_TYPE = "application/json; charset=utf-8"
        private val JSON_MEDIA_TYPE = JSON_CONTENT_TYPE.toMediaType()

        fun createDefaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(15, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .callTimeout(45, TimeUnit.SECONDS)
                .build()
    }
}
