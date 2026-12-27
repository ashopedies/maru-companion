package com.example.advisor

import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionReflectionTopic
import com.example.data.CompanionSuggestionAction
import com.example.data.CompanionTodaySuggestion
import com.example.data.EquipmentTenureRecord
import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.GearSlot
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Inspects the complete requests that would leave the device, using synthetic data and a fake key. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruOutgoingPayloadTest {

    private val dayMs = 24L * 3_600_000L
    private val hero = testHero()
    private val heroKey = CampfireMemory.key(hero)

    /** Text that exists only in local memories, gear history, keepsakes or guild notes. */
    private val privateMarkers = listOf(
        "Zzmemory", "Zzcaption", "Zzkeepsake", "Zzstory", "Zzretiredaxe", "Zznewsword", "Zzguildhall", "Zzguildmate"
    )

    private val memories = listOf(
        SketchbookMemoryRecord(
            id = "mem_level",
            characterId = hero.id,
            characterKey = heroKey,
            characterName = hero.name,
            wowClass = hero.wowClass,
            observedAtEpochMs = TEST_NOW_MS - 2L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Zzmemory reached Lv 40",
            caption = "Zzcaption by the fire",
            oldLevel = 39,
            newLevel = 40
        ),
        SketchbookMemoryRecord(
            id = "mem_old",
            characterId = hero.id,
            characterKey = heroKey,
            characterName = hero.name,
            wowClass = hero.wowClass,
            observedAtEpochMs = TEST_NOW_MS - 40L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Zzmemory reached Lv 30",
            caption = "Zzcaption long ago",
            oldLevel = 29,
            newLevel = 30
        )
    )
    private val keepsake = HearthKeepsakeRecord(
        id = "ks_1",
        kind = HearthKeepsakeKind.LEVEL_60_CREST,
        title = "Zzkeepsake crest",
        story = "Zzstory of the crest",
        characterId = hero.id,
        characterName = hero.name,
        earnedAtEpochMs = TEST_NOW_MS - 30L * dayMs
    )
    private val retiredAxe = EquipmentTenureRecord(
        key = "$heroKey|MAIN_HAND|7717",
        characterKey = heroKey,
        characterId = hero.id,
        slotGroup = "MAIN_HAND",
        lastSlot = GearSlot.MAIN_HAND,
        itemId = 7717,
        itemName = "Zzretiredaxe",
        firstObservedLevel = 20,
        lastObservedLevel = 41,
        firstObservedEpochMs = TEST_NOW_MS - 60L * dayMs,
        lastObservedEpochMs = TEST_NOW_MS - 2L * dayMs,
        distinctObservationCount = 8,
        confirmedReplacedAtEpochMs = TEST_NOW_MS - dayMs,
        replacedByItemId = 7718,
        replacedByItemName = "Zznewsword"
    )
    private val chronicle = GuildChronicleState(
        guilds = mapOf(
            "eu|zz" to GuildChronicleGuildRecord(
                guildKey = "eu|zz",
                slug = "zz",
                name = "Zzguildhall",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                firstObservedEpochMs = 1_000L,
                lastObservedEpochMs = 2_500L,
                events = listOf(
                    GuildChronicleEvent(
                        id = "ge_1",
                        guildKey = "eu|zz",
                        guildName = "Zzguildhall",
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        faction = WowFaction.HORDE,
                        kind = GuildChronicleEventKind.GUILD_FIRST_OBSERVED,
                        evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                        source = GuildChronicleObservationSource.GUILD_ROSTER,
                        observedAtEpochMs = 2_500L,
                        headline = "Zzguildmate reached 60",
                        detail = "Zzguildmate progress"
                    )
                )
            )
        )
    )
    private val uiState = MaruUiState(
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        activeCharacter = hero,
        savedArmoryProfile = SavedArmoryProfileRecord(
            armoryUrl = "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/toren",
            locale = "en-gb",
            characterId = hero.id,
            cachedCharacter = hero,
            guildName = "Zzguildhall"
        ),
        sketchbookMemories = memories,
        hearthKeepsakes = mapOf(keepsake.id to keepsake),
        equipmentTenure = mapOf(retiredAxe.key to retiredAxe),
        guildChronicle = chronicle
    )
    private val snapshot = LivingCompanionEngine.evaluate(
        LivingCompanionInput(
            activeHero = hero,
            baseline = CharacterHearthBaseline(heroKey, hero.id, TEST_NOW_MS - 60L * dayMs, 20, 20),
            sketchbookMemories = memories,
            hearthKeepsakes = listOf(keepsake),
            equipmentTenure = mapOf(retiredAxe.key to retiredAxe),
            guildChronicle = chronicle,
            nowMs = TEST_NOW_MS
        )
    )
    private val guildSuggestion = CompanionTodaySuggestion(
        id = "today_guild_zz",
        title = "Check in on Zzguildhall",
        whyRelevant = "Zzguildmate reached level 60 recently.",
        actionLabel = "Open Guild",
        action = CompanionSuggestionAction.OpenGuildTab
    )

    private fun controller(gemini: RecordingGemini, scope: TestScope, sharing: Boolean, limit: Int = 0) =
        AskMaruController(
            scope = scope,
            settingsStore = InMemoryAskMaruSettingsStore(
                AskMaruStoredPreferences(isEnabled = true, includeMemoryContext = sharing, dailyLimit = limit)
            ),
            credentialStore = InMemoryAskMaruCredentialStore(FAKE_KEY),
            remoteClient = gemini.client,
            clockMillis = { TEST_NOW_MS }
        )

    /** Reflects on every topic with every observation Maru has, exactly as the Campfire tray does. */
    private fun reflectOnEverything(controller: AskMaruController, scope: TestScope): Int {
        val observations = snapshot.allObservations + snapshot.recallableMemories
        assertTrue("Synthetic data must produce observations", observations.isNotEmpty())
        var sent = 0
        for (topic in CompanionReflectionTopic.entries) {
            for (observation in observations) {
                val prompt = LivingCompanionEngine.buildGeminiReflectionPrompt(
                    topic = topic,
                    focusedObservation = observation,
                    hero = hero,
                    todaySuggestions = listOf(guildSuggestion) + snapshot.todaySuggestions
                )
                val (headline, summary) = LivingCompanionEngine.buildLocalReflection(topic, observation, snapshot)
                controller.requestCompanionReflection(uiState, topic, prompt, headline, summary)
                scope.advanceUntilIdle()
                sent++
            }
        }
        return sent
    }

    @Test
    fun sharingOff_noReflectionPayloadContainsAnyMemoryGearHistoryKeepsakeOrGuildText() {
        val gemini = RecordingGemini { geminiBody(VALID_REFLECTION) }
        val scope = TestScope(StandardTestDispatcher())
        val sent = reflectOnEverything(controller(gemini, scope, sharing = false), scope)

        assertEquals("Exactly one request per explicit tap", sent, gemini.bodies.size)
        val everything = gemini.everythingSent()
        for (marker in privateMarkers) {
            assertFalse("$marker left the device with sharing off", everything.contains(marker, ignoreCase = true))
        }
        for (observation in snapshot.allObservations + snapshot.recallableMemories) {
            assertFalse(everything.contains(observation.headline))
            observation.followUpDetail?.takeIf { it.isNotBlank() }?.let { assertFalse(everything.contains(it)) }
        }
        assertFalse(everything.contains("Local notes:\n"))
        assertFalse(everything.contains("\\\"${AskMaruContextBuilder.PERSONAL_MEMORY_KEY}\\\""))
    }

    @Test
    fun sharingOn_reflectionPayloadCarriesTheNotesThePlayerOptedIntoSharing() {
        val gemini = RecordingGemini { geminiBody(VALID_REFLECTION) }
        val scope = TestScope(StandardTestDispatcher())
        reflectOnEverything(controller(gemini, scope, sharing = true), scope)

        val everything = gemini.everythingSent()
        for (marker in listOf("Zzmemory", "Zzkeepsake", "Zzretiredaxe", "Zzguildhall", "Zzguildmate")) {
            assertTrue("$marker should be shared after opting in", everything.contains(marker))
        }
        // Gear words in a farewell must not steer the request away from the gear history it is about.
        val farewell = gemini.bodies.first { it.contains("short, dry farewell") }
        assertTrue(farewell.contains("longServingEquipment"))
    }

    @Test
    fun turningSharingOff_keepsEarlierMemoryBasedConversationOutOfLaterRequests() {
        val gemini = RecordingGemini {
            geminiBody(VALID_CHAT_ANSWER.replace("You have been keeping a good pace.", "Zzmemory was a fine day."))
        }
        val scope = TestScope(StandardTestDispatcher())
        val controller = controller(gemini, scope, sharing = true)
        controller.syncSessionAndKnowledge(uiState)
        controller.sendMessage(uiState, "Catch me up on my recent journey milestones")
        scope.advanceUntilIdle()
        assertTrue(gemini.bodies.last().contains("Zzmemory"))

        controller.setIncludeMemoryContext(false, uiState)
        controller.sendMessage(uiState, "Which slot needs attention?")
        scope.advanceUntilIdle()

        assertEquals(2, gemini.bodies.size)
        val afterOptOut = gemini.bodies.last()
        assertTrue(afterOptOut.contains("Which slot needs attention?"))
        for (marker in privateMarkers) {
            assertFalse("$marker was resent through history", afterOptOut.contains(marker))
        }
        // The conversation itself stays on the device.
        assertTrue(controller.state.value.messages.any { it.text.contains("Zzmemory") })
    }

    @Test
    fun finalPayload_dropsMemoriesFromABundleThatCarriesNoConsent() {
        val consented = AskMaruContextBuilder.build(
            uiState = uiState,
            question = "Catch me up on my recent journey milestones",
            includeMemoryContext = true,
            nowMs = TEST_NOW_MS
        )
        assertTrue(consented.contextJson.contains("Zzmemory"))
        val withoutConsent = consented.copy(memorySharingAllowed = false)
        val reflection = CompanionReflectionPrompt(CompanionReflectionTopic.JOURNEY, "Anchor on Zzmemory.")

        val payloads = listOf(
            AskMaruPromptAndPersonality.buildUserContents(withoutConsent, emptyList(), "Hello"),
            AskMaruPromptAndPersonality.buildReflectionContents(withoutConsent, reflection)
        ).map { it.toString() }
        for (payload in payloads) {
            for (marker in privateMarkers) assertFalse(payload.contains(marker))
            assertTrue("Non-memory context is still sent", payload.contains(hero.name))
        }
    }

    @Test
    fun memoryShortcutFocus_isIgnoredWithSharingOff() {
        val focus = AskMaruFocusContext(itemId = 7717, label = "Zzmemory page", memoryId = "mem_level")
        val off = AskMaruContextBuilder.build(uiState, "Tell me more", focus, false, TEST_NOW_MS)
        val on = AskMaruContextBuilder.build(uiState, "Tell me more", focus, true, TEST_NOW_MS)
        assertFalse(off.contextJson.contains("Zzmemory"))
        assertTrue(on.contextJson.contains("Zzmemory page"))
    }

    @Test
    fun reflectionRequest_usesOnlyDisplayedFields_andLeavesRoomForThinking() {
        val gemini = RecordingGemini { geminiBody(VALID_REFLECTION) }
        val scope = TestScope(StandardTestDispatcher())
        val controller = controller(gemini, scope, sharing = false)
        for (model in AdvisorModelConfig.models) {
            controller.setModel(model.id)
            controller.requestCompanionReflection(uiState, CompanionReflectionTopic.JOURNEY, "x", "h", "s")
            scope.advanceUntilIdle()
            val config = JSONObject(gemini.bodies.last()).getJSONObject("generationConfig")
            val fields = config.getJSONObject("responseSchema").getJSONObject("properties").keys().asSequence().toSet()
            assertEquals(setOf("headline", "summary", "caveats"), fields)
            assertTrue(config.getInt("maxOutputTokens") >= 1_024)
            assertEquals("MINIMAL", config.getJSONObject("thinkingConfig").getString("thinkingLevel"))
            assertFalse("thinkingBudget can't be combined with thinkingLevel", config.toString().contains("thinkingBudget"))
        }
    }

    @Test
    fun apiKey_isSentOnlyInItsHeader() {
        val gemini = RecordingGemini { geminiBody(VALID_REFLECTION) }
        val scope = TestScope(StandardTestDispatcher())
        val controller = controller(gemini, scope, sharing = true)
        controller.requestCompanionReflection(uiState, CompanionReflectionTopic.JOURNEY, "x", "h", "s")
        scope.advanceUntilIdle()
        val request = gemini.requests.single()
        assertEquals(FAKE_KEY, request.header(GeminiAdvisorClient.HEADER_API_KEY))
        assertFalse(request.url.toString().contains(FAKE_KEY))
        assertFalse(gemini.bodies.single().contains(FAKE_KEY))
    }
}
