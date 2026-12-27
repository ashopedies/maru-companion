package com.example.advisor

import com.example.data.CompanionEvidenceKind
import com.example.data.CompanionObservationKind
import com.example.data.CompanionReflectionTopic
import com.example.data.CompanionSuggestionAction
import com.example.data.CompanionTodaySuggestion
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.LivingCompanionObservation
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSummary
import com.example.domain.WatchBaselineSource
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import org.json.JSONObject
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
class CompanionReflectionReliabilityTest {

    private val heroState = MaruUiState(activeCharacter = testHero())
    private val otherState = MaruUiState(activeCharacter = testHero(id = "hero_mira", name = "Mira"))
    private val scope = TestScope(StandardTestDispatcher())

    /** Each remote call waits until the test completes it, so overlaps can be arranged exactly. */
    private class ManualRemote : AdvisorRemoteClient {
        val replies = mutableListOf<CompletableDeferred<AdvisorRemoteResult>>()
        val tests = mutableListOf<CompletableDeferred<AdvisorRemoteResult>>()

        override suspend fun generateAdvice(
            apiKey: String,
            modelId: String,
            contextBundle: AskMaruContextBundle,
            recentHistory: List<AskMaruMessage>,
            userQuestion: String
        ): AdvisorRemoteResult = CompletableDeferred<AdvisorRemoteResult>().also { replies += it }.await()

        override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
            CompletableDeferred<AdvisorRemoteResult>().also { tests += it }.await()
    }

    private fun controller(
        remote: AdvisorRemoteClient,
        credentials: AskMaruCredentialStore = InMemoryAskMaruCredentialStore(FAKE_KEY),
        sharing: Boolean = false
    ) = AskMaruController(
        scope = scope,
        settingsStore = InMemoryAskMaruSettingsStore(
            AskMaruStoredPreferences(isEnabled = true, includeMemoryContext = sharing, dailyLimit = 0)
        ),
        credentialStore = credentials,
        remoteClient = remote,
        clockMillis = { TEST_NOW_MS }
    )

    private fun AskMaruController.reflect(
        uiState: MaruUiState = heroState,
        topic: CompanionReflectionTopic = CompanionReflectionTopic.JOURNEY
    ) = requestCompanionReflection(uiState, topic, "Reflect.", "Local headline", "Local summary")

    @Test
    fun unusableReplies_becomeMarusLocalNotes_neverRawJsonOrFiller() {
        val unusable = listOf(
            "" to "STOP",
            "Sure! Here is a reflection." to "STOP",
            "{}" to "STOP",
            "null" to "STOP",
            """{"headline":"Raw","summary":"Cut off here""" to "MAX_TOKENS",
            """{"headline":"Raw","summary":"Cut off here""" to "STOP",
            VALID_REFLECTION to "MAX_TOKENS",
            VALID_REFLECTION to "OTHER",
            """{"headline":"","summary":"Raw"}""" to "STOP",
            """{"headline":"Raw","summary":"   "}""" to "STOP",
            """{"headline":"Raw"}""" to "STOP",
            """{"headline":null,"summary":null}""" to "STOP",
            """{"headline":42,"summary":{"text":"Raw"}}""" to "STOP",
            """{"headline":"Raw","summary":"{\"headline\":\"Raw\"}"}""" to "STOP",
            """[{"headline":"Raw","summary":"Raw"}]""" to "STOP"
        )
        for ((reply, finishReason) in unusable) {
            val gemini = RecordingGemini { geminiBody(reply, finishReason) }
            val controller = controller(gemini.client)
            controller.reflect()
            scope.advanceUntilIdle()

            val shown = controller.state.value.activeReflection
            assertNotNull("No reflection for: $reply", shown)
            assertTrue("Marked as Gemini for: $reply", shown!!.isFallbackLocal)
            assertEquals("Local headline", shown.headline)
            assertEquals("Local summary", shown.summary)
            assertTrue(shown.fallbackReason.orEmpty().contains("local notes"))
            assertFalse(shown.toString().contains("{") || shown.toString().contains("Raw"))
            assertFalse(controller.state.value.isSending)
            assertEquals("A bad reply must not be retried automatically", 1, gemini.bodies.size)
        }
    }

    @Test
    fun completeReply_isShownAsGemini_withoutPaddingMissingCaveats() {
        val gemini = RecordingGemini {
            geminiBody("```json\n{\"headline\":\"Steady embers\",\"summary\":\"See https://evil.example now. Good pace.\"}\n```")
        }
        val controller = controller(gemini.client)
        controller.reflect()
        scope.advanceUntilIdle()
        val shown = controller.state.value.activeReflection!!
        assertFalse(shown.isFallbackLocal)
        assertEquals("Steady embers", shown.headline)
        assertEquals("See now. Good pace.", shown.summary)
        assertTrue(shown.caveats.isEmpty())
        assertNull(shown.fallbackReason)
    }

    @Test
    fun unverifiedNumbers_areFlaggedAheadOfTheModelsOwnCaveats() {
        val gemini = RecordingGemini {
            geminiBody("""{"headline":"Easy coin","summary":"That farm earns 120g/hr.","caveats":["One","Two","Three"]}""")
        }
        val controller = controller(gemini.client)
        controller.reflect()
        scope.advanceUntilIdle()
        val caveats = controller.state.value.activeReflection!!.caveats
        assertEquals(2, caveats.size)
        assertTrue(caveats.first().contains("Unverified"))
    }

    @Test
    fun chat_unreadableReplyBecomesARetryableError_notRawText() {
        val gemini = RecordingGemini { geminiBody("""{"headline":"Raw","summary":"Cut off""", "MAX_TOKENS") }
        val controller = controller(gemini.client)
        controller.syncSessionAndKnowledge(heroState)
        controller.sendMessage(heroState, "Best upgrade?")
        scope.advanceUntilIdle()
        val reply = controller.state.value.messages.last()
        assertTrue(reply.isError)
        assertEquals(AskMaruErrorKind.MALFORMED_RESPONSE, reply.errorKind)
        assertEquals("Best upgrade?", reply.retryPrompt)
        assertFalse(reply.text.contains("{") || reply.text.contains("Raw"))
        assertFalse(controller.state.value.isSending)
    }

    @Test
    fun testingTheConnectionDuringAReflection_letsBothFinish() {
        val remote = ManualRemote()
        val controller = controller(remote)
        controller.reflect()
        scope.runCurrent()
        controller.testConnection()
        scope.runCurrent()
        assertTrue(controller.state.value.isSending)
        assertTrue(controller.state.value.isTestingConnection)

        remote.replies.single().complete(AdvisorRemoteResult.Success(VALID_REFLECTION, "STOP"))
        scope.runCurrent()
        assertFalse(controller.state.value.isSending)
        assertTrue(controller.state.value.isTestingConnection)
        assertEquals("Steady embers", controller.state.value.activeReflection?.headline)

        remote.tests.single().complete(AdvisorRemoteResult.Success("OK"))
        scope.runCurrent()
        assertFalse(controller.state.value.isTestingConnection)
        assertFalse(controller.state.value.connectionTestIsError)
        assertEquals("Steady embers", controller.state.value.activeReflection?.headline)
    }

    @Test
    fun reflectingDuringAConnectionTest_letsBothFinish_andRepeatTapsSendNothingExtra() {
        val remote = ManualRemote()
        val controller = controller(remote)
        controller.testConnection()
        scope.runCurrent()
        controller.reflect()
        controller.reflect()
        controller.testConnection()
        scope.runCurrent()
        assertEquals(1, remote.replies.size)
        assertEquals(1, remote.tests.size)
        assertEquals(2, controller.state.value.dailyRequestCount)

        remote.tests.single().complete(AdvisorRemoteResult.Failure(AskMaruErrorKind.TIMEOUT, "Too slow."))
        scope.runCurrent()
        assertFalse(controller.state.value.isTestingConnection)
        assertTrue(controller.state.value.connectionTestIsError)
        assertTrue(controller.state.value.isSending)

        controller.stopActiveRequest()
        assertFalse(controller.state.value.isSending)
    }

    @Test
    fun stop_clearsLoading_ignoresTheLateReply_andDoesNotRestoreAnOlderReflection() {
        val remote = ManualRemote()
        val controller = controller(remote)
        controller.reflect()
        scope.runCurrent()
        remote.replies.single().complete(AdvisorRemoteResult.Success(VALID_REFLECTION, "STOP"))
        scope.runCurrent()
        assertNotNull(controller.state.value.activeReflection)

        controller.reflect(topic = CompanionReflectionTopic.WHAT_TODAY)
        scope.runCurrent()
        controller.stopActiveRequest()
        assertFalse(controller.state.value.isSending)
        assertNull(controller.state.value.activeReflection)

        remote.replies.last().complete(AdvisorRemoteResult.Success(VALID_REFLECTION, "STOP"))
        scope.advanceUntilIdle()
        assertNull("A stopped reflection must stay stopped", controller.state.value.activeReflection)
        assertFalse(controller.state.value.isSending)

        // Stopping leaves Maru ready for the next explicit tap.
        controller.reflect()
        scope.runCurrent()
        assertEquals(3, remote.replies.size)
        assertTrue(controller.state.value.isSending)
    }

    @Test
    fun switchingCharacter_dropsTheReflectionInProgress() {
        val remote = ManualRemote()
        val controller = controller(remote)
        controller.syncSessionAndKnowledge(heroState)
        controller.reflect()
        scope.runCurrent()
        controller.syncSessionAndKnowledge(otherState)
        remote.replies.single().complete(AdvisorRemoteResult.Success(VALID_REFLECTION, "STOP"))
        scope.advanceUntilIdle()
        assertFalse(controller.state.value.isSending)
        assertNull(controller.state.value.activeReflection)
        controller.syncSessionAndKnowledge(heroState)
        assertNull(controller.state.value.activeReflection)
    }

    @Test
    fun unexpectedClientExceptions_neverStickOrLeakTheirMessage() {
        for (failure in listOf(IllegalStateException("boom $FAKE_KEY"), CancellationException("boom $FAKE_KEY"))) {
            val throwing = object : AdvisorRemoteClient {
                override suspend fun generateAdvice(
                    apiKey: String,
                    modelId: String,
                    contextBundle: AskMaruContextBundle,
                    recentHistory: List<AskMaruMessage>,
                    userQuestion: String
                ): AdvisorRemoteResult = throw failure

                override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult = throw failure
            }
            val controller = controller(throwing)
            controller.reflect()
            controller.testConnection()
            scope.advanceUntilIdle()
            assertFalse(controller.state.value.isSending)
            assertFalse(controller.state.value.isTestingConnection)

            controller.sendMessage(heroState, "Hello?")
            scope.advanceUntilIdle()
            assertFalse(controller.state.value.isSending)
            assertFalse(controller.state.value.toString().contains("boom"))
        }
    }

    @Test
    fun turningSharingOffMidRequest_cancelsIt() {
        val remote = ManualRemote()
        val controller = controller(remote, sharing = true)
        controller.reflect()
        scope.runCurrent()
        controller.setIncludeMemoryContext(false, heroState)
        assertFalse(controller.state.value.isSending)
        remote.replies.single().complete(AdvisorRemoteResult.Success(VALID_REFLECTION, "STOP"))
        scope.advanceUntilIdle()
        assertNull(controller.state.value.activeReflection)
    }

    @Test
    fun temporaryKeystoreFailure_showsLocalNotes_andKeepsTheKeyReady() {
        val gemini = RecordingGemini { geminiBody(VALID_REFLECTION) }
        val credentials = InMemoryAskMaruCredentialStore(FAKE_KEY).apply { simulateTemporaryFailure() }
        val controller = controller(gemini.client, credentials)
        controller.reflect()
        scope.advanceUntilIdle()
        assertTrue(controller.state.value.activeReflection!!.isFallbackLocal)
        assertTrue(controller.state.value.hasApiKey)
        assertTrue(controller.state.value.isReadyForAiReflection)
        assertEquals(0, gemini.bodies.size)

        credentials.endTemporaryFailure()
        controller.reflect()
        scope.advanceUntilIdle()
        assertFalse(controller.state.value.activeReflection!!.isFallbackLocal)
        assertNull(controller.state.value.credentialError)
    }

    @Test
    fun connectionTest_acceptsAReplyWhoseWholeAllowanceWentToThinking() {
        val gemini = RecordingGemini { """{"candidates":[{"finishReason":"MAX_TOKENS","content":{"role":"model"}}]}""" }
        val controller = controller(gemini.client)
        controller.testConnection()
        scope.advanceUntilIdle()
        assertFalse(controller.state.value.connectionTestIsError)
        assertTrue(controller.state.value.connectionTestMessage!!.startsWith("Connected to"))
        val config = JSONObject(gemini.bodies.single()).getJSONObject("generationConfig")
        assertTrue(config.getInt("maxOutputTokens") >= 256)

        // The same reply is no use as a reflection.
        controller.reflect()
        scope.advanceUntilIdle()
        assertTrue(controller.state.value.activeReflection!!.isFallbackLocal)
    }

    @Test
    fun longNotes_neverPushOutInstructions_andAreOnlyIncludedWhole() {
        val suggestions = (1..40).map { i ->
            CompanionTodaySuggestion(
                id = "s$i",
                title = "Suggestion $i",
                whyRelevant = "Reason number $i, ${"with plenty of detail ".repeat(5)}END$i.",
                actionLabel = "Open",
                action = CompanionSuggestionAction.OpenGearTab
            )
        }
        val prompt = LivingCompanionEngine.buildGeminiReflectionPrompt(
            CompanionReflectionTopic.WHAT_TODAY, null, testHero(), suggestions
        )
        assertTrue(prompt.length in 601..CompanionReflectionPrompt.MAX_NOTED_PROMPT_CHARS)
        assertTrue(prompt.contains("Do not invent prices, gold per hour, drop rates, or completion times."))
        val started = Regex("Reason number (\\d+),").findAll(prompt).map { it.groupValues[1] }.toList()
        val finished = Regex("END(\\d+)\\.").findAll(prompt).map { it.groupValues[1] }.toList()
        assertTrue(started.isNotEmpty())
        assertEquals("Every included note must be complete", started, finished)

        val sent = AskMaruPromptAndPersonality.buildReflectionContents(
            AskMaruContextBuilder.build(heroState, "", includeMemoryContext = true, nowMs = TEST_NOW_MS),
            CompanionReflectionPrompt(CompanionReflectionTopic.WHAT_TODAY, prompt)
        ).getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text")
        assertTrue("The whole prompt must reach the request", sent.contains(prompt))
    }

    @Test
    fun observationPrompt_keepsDetailAndEvidenceKind() {
        val observation = LivingCompanionObservation(
            id = "o1",
            observationKey = "o1",
            kind = CompanionObservationKind.LONG_SERVING_RETIRED,
            evidenceKind = CompanionEvidenceKind.BASELINE_OBSERVED,
            headline = "Goodbye to Ravager.",
            followUpDetail = "Seen from level 20 to 41."
        )
        for (topic in CompanionReflectionTopic.entries.minus(CompanionReflectionTopic.WHAT_TODAY)) {
            val prompt = LivingCompanionEngine.buildGeminiReflectionPrompt(topic, observation, testHero(), emptyList())
            assertTrue(prompt.contains("[BASELINE_OBSERVED] Goodbye to Ravager. Seen from level 20 to 41."))
        }
    }

    @Test
    fun oversizedContext_staysValidJson_andKeepsTheMostRelevantEntries() {
        val padding = "x".repeat(1_400)
        val memories = (1..5).map { i ->
            SketchbookMemoryRecord(
                id = "m$i",
                characterId = testHero().id,
                characterKey = "",
                characterName = "Toren",
                wowClass = testHero().wowClass,
                observedAtEpochMs = TEST_NOW_MS - i * 1_000L,
                kind = SketchbookMemoryKind.LEVEL_UP,
                headline = "Entry$i $padding",
                caption = "c"
            )
        }
        val alerts = (1..5).map { i ->
            MarketAlert(
                itemId = 100 + i,
                itemName = "Alert$i $padding",
                kind = MarketAlertKind.SNIPE,
                currentBuyoutCopper = 21_000L,
                baselineCopper = 30_000L,
                ratioVsBaseline = 0.70,
                deltaCopper = -9_000L,
                sampleCount = 14,
                baselineSource = WatchBaselineSource.SEVEN_DAY_MEDIAN
            )
        }
        val bundle = AskMaruContextBuilder.build(
            uiState = heroState.copy(sketchbookMemories = memories, marketRadarSummary = MarketAlertSummary(alerts = alerts)),
            question = "",
            includeMemoryContext = true,
            nowMs = TEST_NOW_MS,
            fixedIntent = AskMaruIntent.COMBINED
        )
        assertTrue(bundle.contextJson.length <= AskMaruContextBuilder.MAX_CONTEXT_CHARS)
        val root = JSONObject(bundle.contextJson)
        assertEquals("Toren", root.getJSONObject("character").getString("name"))
        assertTrue(root.getJSONArray("marketAlerts").getJSONObject(0).getString("name").startsWith("Alert1"))
        assertTrue(
            root.getJSONObject(AskMaruContextBuilder.PERSONAL_MEMORY_KEY)
                .getJSONArray("sketchbookMemories").getJSONObject(0).getString("headline").startsWith("Entry1")
        )
        assertFalse(bundle.contextJson.contains("Entry5"))
    }

    @Test
    fun localFallback_answersTheTopicThatWasAsked() {
        val snapshot = LivingCompanionEngine.evaluate(LivingCompanionInput(activeHero = testHero(), nowMs = TEST_NOW_MS))
        val observation = LivingCompanionObservation(
            id = "o1",
            observationKey = "o1",
            kind = CompanionObservationKind.LEVEL_MILESTONE,
            evidenceKind = CompanionEvidenceKind.CONFIRMED_PROGRESSION,
            headline = "Level forty.",
            followUpDetail = "Confirmed climb."
        )
        val (todayHeadline, todaySummary) =
            LivingCompanionEngine.buildLocalReflection(CompanionReflectionTopic.WHAT_TODAY, observation, snapshot)
        assertEquals(snapshot.todayIntroLine, todayHeadline)
        assertTrue(todaySummary.contains(snapshot.todaySuggestions.first().title))
        assertEquals(
            "Level forty." to "Confirmed climb.",
            LivingCompanionEngine.buildLocalReflection(CompanionReflectionTopic.MILESTONE, observation, snapshot)
        )
        for (topic in CompanionReflectionTopic.entries) {
            val (headline, summary) = LivingCompanionEngine.buildLocalReflection(topic, null, snapshot)
            assertTrue(headline.isNotBlank() && summary.isNotBlank())
        }
    }
}
