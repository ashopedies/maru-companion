package com.example.advisor

import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.TimeUnit

internal const val TEST_NOW_MS = 1_796_560_000_000L
internal const val FAKE_KEY = "AIzaSy_SYNTHETIC_TEST_KEY_0001"

internal fun testHero(id: String = "hero_toren", name: String = "Toren") = ForeverCharacter(
    id = id,
    name = name,
    region = WowRegion.EU,
    ruleset = WowRuleset.Normal,
    faction = WowFaction.HORDE,
    wowClass = WowClass.SHAMAN,
    spec = "Enhancement",
    level = 42,
    averageItemLevel = 40,
    sourceType = CharacterSourceType.BLIZZARD_ARMORY
)

internal fun geminiBody(text: String, finishReason: String? = "STOP"): String =
    JSONObject()
        .put(
            "candidates",
            JSONArray().put(
                JSONObject()
                    .put("finishReason", finishReason)
                    .put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text))))
            )
        )
        .toString()

internal const val VALID_REFLECTION =
    """{"headline":"Steady embers","summary":"You have been keeping a good pace.","caveats":[]}"""
internal const val VALID_CHAT_ANSWER =
    """{"headline":"Steady embers","summary":"You have been keeping a good pace.","recommendations":[],"itemIds":[],"caveats":[],"followUpPrompts":[]}"""

/**
 * The real [GeminiAdvisorClient] with an interceptor that records each complete outgoing request and
 * answers it locally. Nothing reaches the network, and calls run on the calling thread.
 */
internal class RecordingGemini(var respondWith: () -> String = { geminiBody(VALID_CHAT_ANSWER) }) {
    val requests = mutableListOf<Request>()
    val bodies = mutableListOf<String>()

    val client = GeminiAdvisorClient(
        httpClient = OkHttpClient.Builder()
            .dispatcher(Dispatcher(SameThreadExecutor()))
            .addInterceptor { chain ->
                val request = chain.request()
                requests += request
                bodies += Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("Synthetic")
                    .body(respondWith().toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
    )

    /** URL, headers and body of every request, as one searchable text. */
    fun everythingSent(): String =
        requests.joinToString("\n") { "${it.url}\n${it.headers}" } + "\n" + bodies.joinToString("\n")

    private class SameThreadExecutor : AbstractExecutorService() {
        override fun execute(command: Runnable) = command.run()
        override fun shutdown() = Unit
        override fun shutdownNow(): MutableList<Runnable> = mutableListOf()
        override fun isShutdown() = false
        override fun isTerminated() = false
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = true
    }
}
