package com.example.advisor

import com.example.data.CampfireMemory
import com.example.data.EquipmentTenureRecord
import com.example.data.GuildChronicleEvent
import com.example.data.GuildChronicleEventKind
import com.example.data.GuildChronicleEvidenceKind
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.gearScoreFor
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
class MaruDreamsTest {

    private val anchorMs = 1_796_560_000_000L
    private val dayMs = 24L * 60L * 60L * 1000L
    private val validTestKey = "AIzaSy_MARU_DREAM_TEST_KEY_0123456789"

    private fun makeShaman(
        id: String = "char_toren",
        name: String = "Toren",
        level: Int = 38,
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.HANDS,
                itemId = 99001,
                name = "Worn Leather Gloves",
                itemLevel = 25,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(intellect = 2.0, stamina = 2.0)
            )
        )
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = level,
        averageItemLevel = 34,
        equippedItems = equipped,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private class FakeDreamClient(
        private val onDream: suspend (
            apiKey: String,
            modelId: String,
            dreamPrompt: MaruDreamPrompt,
            memorySharingAllowed: Boolean
        ) -> AdvisorRemoteResult
    ) : AdvisorRemoteClient {
        var dreamCalls = 0
        val capturedPrompts = mutableListOf<MaruDreamPrompt>()
        val capturedConsentFlags = mutableListOf<Boolean>()
        val capturedApiKeys = mutableListOf<String>()

        override suspend fun generateAdvice(
            apiKey: String,
            modelId: String,
            contextBundle: AskMaruContextBundle,
            recentHistory: List<AskMaruMessage>,
            userQuestion: String
        ): AdvisorRemoteResult = AdvisorRemoteResult.Failure(AskMaruErrorKind.PROVIDER_ERROR, "unused")

        override suspend fun generateDream(
            apiKey: String,
            modelId: String,
            dreamPrompt: MaruDreamPrompt,
            memorySharingAllowed: Boolean
        ): AdvisorRemoteResult {
            dreamCalls++
            capturedPrompts.add(dreamPrompt)
            capturedConsentFlags.add(memorySharingAllowed)
            capturedApiKeys.add(apiKey)
            return onDream(apiKey, modelId, dreamPrompt, memorySharingAllowed)
        }

        override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
            AdvisorRemoteResult.Success("OK")
    }

    @Test
    fun dreamPayload_enforcesConsentAtConstruction_andNeverIncludesGuildmatesOrLootStats() {
        val prompt = MaruDreamPrompt(
            characterName = "Toren",
            characterClass = "Shaman",
            characterSpec = "Restoration",
            characterLevel = 38,
            memorySnippet = "Reached level 38",
            lootItemName = "Gauntlets of Divinity",
            lootDungeonName = "Scarlet Monastery Cathedral"
        )

        val offPayload = AskMaruPromptAndPersonality.buildDreamContents(prompt, memorySharingAllowed = false).toString()
        assertFalse("Memory snippet must be withheld when memory sharing is off", offPayload.contains("Reached level 38"))
        assertFalse("verifiedMemory key must be absent when memory sharing is off", offPayload.contains("verifiedMemory"))
        assertTrue("Loot itemName must be present", offPayload.contains("Gauntlets of Divinity"))
        assertTrue("Loot dungeonName must be present", offPayload.contains("Scarlet Monastery Cathedral"))

        // Parse JSON inside <DREAM_CONTEXT> to confirm ONLY itemName and dungeonName are inside lootHint
        val onText = AskMaruPromptAndPersonality.buildDreamContents(prompt, memorySharingAllowed = true)
            .getJSONObject(0)
            .getJSONArray("parts")
            .getJSONObject(0)
            .getString("text")
        val jsonBody = onText.substringAfter("<DREAM_CONTEXT>").substringBefore("</DREAM_CONTEXT>").trim()
        val parsed = JSONObject(jsonBody)
        assertEquals("Reached level 38", parsed.getString("verifiedMemory"))
        val lootHint = parsed.getJSONObject("lootHint")
        assertEquals(2, lootHint.length())
        assertEquals("Gauntlets of Divinity", lootHint.getString("itemName"))
        assertEquals("Scarlet Monastery Cathedral", lootHint.getString("dungeonName"))
        assertFalse("No boss name in lootHint", lootHint.has("boss") || lootHint.has("bossName"))
        assertFalse("No stats in lootHint", lootHint.has("stats") || lootHint.has("dropRate"))
    }

    @Test
    fun memoryExtraction_isActiveCharacterOnly_andNeverLeaksGuildmateNamesOrFriendPairs() {
        val heroA = makeShaman(id = "char_a", name = "Toren")
        val heroB = makeShaman(id = "char_b", name = "Mira")
        val guildmateName = "SecretGuildmateX"
        val uiState = MaruUiState(
            activeCharacter = heroA,
            characters = listOf(heroA, heroB),
            sketchbookMemories = listOf(
                SketchbookMemoryRecord(
                    id = "m_other",
                    characterId = heroB.id,
                    characterKey = CampfireMemory.key(heroB),
                    characterName = heroB.name,
                    wowClass = heroB.wowClass,
                    observedAtEpochMs = anchorMs - 1_000L,
                    kind = SketchbookMemoryKind.LEVEL_UP,
                    headline = "Mira reached Lv 55",
                    caption = "Other character memory",
                    oldLevel = 54,
                    newLevel = 55
                ),
                SketchbookMemoryRecord(
                    id = "m_friend",
                    characterId = heroA.id,
                    characterKey = CampfireMemory.key(heroA),
                    characterName = heroA.name,
                    wowClass = heroA.wowClass,
                    observedAtEpochMs = anchorMs - 2_000L,
                    kind = SketchbookMemoryKind.FRIEND_PAIRED,
                    headline = "Paired with $guildmateName",
                    caption = "$guildmateName joined the campfire"
                ),
                SketchbookMemoryRecord(
                    id = "m_own",
                    characterId = heroA.id,
                    characterKey = CampfireMemory.key(heroA),
                    characterName = heroA.name,
                    wowClass = heroA.wowClass,
                    observedAtEpochMs = anchorMs - 3_000L,
                    kind = SketchbookMemoryKind.LEVEL_UP,
                    headline = "Toren reached Lv 38",
                    caption = "Verified own level",
                    oldLevel = 37,
                    newLevel = 38
                )
            ),
            guildChronicle = GuildChronicleState(
                guilds = mapOf(
                    "eu|test-guild" to GuildChronicleGuildRecord(
                        guildKey = "eu|test-guild",
                        slug = "test-guild",
                        name = "Campfire Pack",
                        region = WowRegion.EU,
                        firstObservedEpochMs = anchorMs - 10 * dayMs,
                        lastObservedEpochMs = anchorMs,
                        events = listOf(
                            GuildChronicleEvent(
                                id = "ev1",
                                guildKey = "eu|test-guild",
                                guildName = "Campfire Pack",
                                region = WowRegion.EU,
                                kind = GuildChronicleEventKind.LEVEL_MILESTONE,
                                evidence = GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION,
                                source = GuildChronicleObservationSource.GUILD_ROSTER,
                                observedAtEpochMs = anchorMs - 500L,
                                characterName = guildmateName,
                                headline = "$guildmateName reached Lv 60",
                                detail = "Guild note"
                            )
                        )
                    )
                )
            )
        )

        for (seed in 0L..10L) {
            val snippet = MaruDreamSelector.extractActiveCharacterMemorySnippet(uiState, selectionSeed = seed)
            assertEquals("Reached level 38", snippet)
            assertFalse("Guildmate name must never appear", snippet!!.contains(guildmateName))
            assertFalse("Other character memory must never appear", snippet.contains("55") || snippet.contains("Mira"))
        }
    }

    @Test
    fun memorySnippet_saysStillWearing_onlyForGearThatIsEquippedNow() {
        val hero = makeShaman()
        val heroKey = CampfireMemory.key(hero)
        fun longServing(slot: GearSlot, itemId: Int, name: String, lastSeenMs: Long) = EquipmentTenureRecord(
            key = "$heroKey|${slot.name}|$itemId",
            characterKey = heroKey,
            characterId = hero.id,
            slotGroup = slot.name,
            lastSlot = slot,
            itemId = itemId,
            itemName = name,
            firstObservedLevel = 30,
            lastObservedLevel = 38,
            firstObservedEpochMs = anchorMs - 40 * dayMs,
            lastObservedEpochMs = lastSeenMs,
            distinctObservationCount = 4
        )
        // Three unequipped pieces seen more recently must not crowd out the one he really has on.
        val stowed = listOf(
            longServing(GearSlot.HEAD, 99101, "Stowed Helm", anchorMs - dayMs),
            longServing(GearSlot.CHEST, 99102, "Stowed Tunic", anchorMs - dayMs),
            longServing(GearSlot.LEGS, 99103, "Stowed Leggings", anchorMs - dayMs)
        )
        val worn = longServing(GearSlot.HANDS, 99001, "Worn Leather Gloves", anchorMs - 2 * dayMs)
        assertTrue((stowed + worn).all { it.isLongServingActive })

        fun snippets(records: List<EquipmentTenureRecord>) = (0L..10L).map { seed ->
            MaruDreamSelector.extractActiveCharacterMemorySnippet(
                MaruUiState(activeCharacter = hero, equipmentTenure = records.associateBy { it.key }),
                selectionSeed = seed
            )
        }.toSet()

        assertEquals(setOf<String?>(null), snippets(stowed))
        assertEquals(setOf<String?>("Still wearing long-serving Worn Leather Gloves"), snippets(stowed + worn))
    }

    @Test
    fun lootDreamSelector_onlyPicksQualifyingDungeonUpgradesWithinTwoLevels_andRespectsCooldown() {
        val hero = makeShaman(level = 38)
        val scorer = gearScoreFor(character = hero, config = SimConfig(), saved = null)

        val validNow = CatalogItem(
            itemId = 5001,
            name = "Whitemane's Spare Mittens",
            slot = GearSlot.HANDS,
            itemLevel = 42,
            requiredLevel = 38,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.DUNGEON,
            sourceLocation = "Scarlet Monastery Cathedral",
            bossOrQuestName = "High Inquisitor Whitemane",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 52,
            stats = CharacterStats(intellect = 10.0, healingPower = 24.0, stamina = 6.0),
            armorType = ArmorType.CLOTH
        )
        val validPlusTwo = validNow.copy(
            itemId = 5002,
            name = "Cathedral Ritual Gloves",
            requiredLevel = 40,
            stats = CharacterStats(intellect = 9.0, healingPower = 20.0, stamina = 5.0)
        )
        val tooHighLevel = validNow.copy(itemId = 5003, name = "Too High Gloves", requiredLevel = 41)
        val raidItem = validNow.copy(
            itemId = 5004,
            name = "Raid Gloves",
            acquireType = ItemAcquireType.RAID,
            sourceLocation = "Zul'Gurub"
        )
        val auctionItem = validNow.copy(
            itemId = 5005,
            name = "Auction World Gloves",
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "World drop"
        )
        val questItem = validNow.copy(
            itemId = 5006,
            name = "Dungeon Quest Gloves",
            acquireType = ItemAcquireType.QUEST,
            dungeonQuest = true
        )
        val dungeonQuestMarkedDungeon = validNow.copy(
            itemId = 5007,
            name = "Flagged Quest Gloves",
            dungeonQuest = true
        )
        val craftedItem = validNow.copy(
            itemId = 5008,
            name = "Crafted Gloves",
            acquireType = ItemAcquireType.CRAFTED,
            sourceLocation = "Tailoring"
        )
        val wrongClassPlate = validNow.copy(
            itemId = 5009,
            name = "Warrior Plate Gauntlets",
            suitableClasses = setOf(WowClass.WARRIOR),
            armorType = ArmorType.PLATE
        )
        val downgrade = validNow.copy(
            itemId = 5010,
            name = "Worse Cloth Gloves",
            stats = CharacterStats(intellect = 1.0)
        )
        val wrongFaction = validNow.copy(
            itemId = 5011,
            name = "Alliance Only Gloves",
            factionOnly = WowFaction.ALLIANCE
        )

        val catalog = listOf(
            validNow,
            validPlusTwo,
            tooHighLevel,
            raidItem,
            auctionItem,
            questItem,
            dungeonQuestMarkedDungeon,
            craftedItem,
            wrongClassPlate,
            downgrade,
            wrongFaction
        )

        val eligible = MaruDreamSelector.findEligibleLootCandidates(
            character = hero,
            scorer = scorer,
            catalog = catalog
        )
        assertEquals(setOf(5001, 5002), eligible.map { it.itemId }.toSet())

        // Excluding item 5001 picks item 5002; excluding both returns null -> falls back to normal dream
        val second = MaruDreamSelector.selectLootCandidate(
            character = hero,
            scorer = scorer,
            recentlyDreamedItemIds = setOf(5001),
            catalog = catalog
        )
        assertEquals(5002, second?.itemId)

        val noneLeft = MaruDreamSelector.selectLootCandidate(
            character = hero,
            scorer = scorer,
            recentlyDreamedItemIds = setOf(5001, 5002),
            catalog = catalog
        )
        assertNull("When nothing qualifies, loot selector must return null for a normal dream", noneLeft)
    }

    @Test
    fun controller_enforcesSleepOnly_oneRequestPerTap_dailyLimit_localFallback_andNoSaveOnSwitch() = runTest {
        var now = anchorMs
        var online = true
        val gate = CompletableDeferred<AdvisorRemoteResult>()
        var useGate = false
        var failNext = false
        val client = FakeDreamClient { _, _, _, _ ->
            if (useGate) {
                gate.await()
            } else if (failNext) {
                AdvisorRemoteResult.Failure(AskMaruErrorKind.PROVIDER_ERROR, "500")
            } else {
                AdvisorRemoteResult.Success(
                    rawText = """{"dream":"He is dreaming of refusing to move off a warm sack of flour while someone waves bacon three steps away."}""",
                    finishReason = "STOP"
                )
            }
        }
        val settings = InMemoryAskMaruSettingsStore(
            AskMaruStoredPreferences(isEnabled = true, dailyLimit = 15, includeMemoryContext = false)
        )
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = AskMaruController(
            scope = scope,
            settingsStore = settings,
            credentialStore = InMemoryAskMaruCredentialStore(validTestKey),
            remoteClient = client,
            clockMillis = { now },
            isOnlineProvider = { online },
            lootDreamDecider = { false }
        )

        val heroA = makeShaman(id = "char_a", name = "Toren")
        val heroB = makeShaman(id = "char_b", name = "Mira")
        val stateA = MaruUiState(activeCharacter = heroA, characters = listOf(heroA, heroB))
        val stateB = MaruUiState(activeCharacter = heroB, characters = listOf(heroA, heroB))

        // 1. Awake -> zero requests
        controller.requestMaruDream(stateA, isAsleep = false)
        scope.advanceUntilIdle()
        assertEquals(0, client.dreamCalls)
        assertNull(controller.state.value.activeDream)

        // 2. While in-flight, a second tap does NOT fire a duplicate request; stopping cancels it
        useGate = true
        controller.requestMaruDream(stateA, isAsleep = true)
        assertTrue(controller.state.value.isDreamSending)
        scope.runCurrent()
        assertEquals(1, client.dreamCalls)
        controller.requestMaruDream(stateA, isAsleep = true)
        scope.runCurrent()
        assertEquals(1, client.dreamCalls)
        controller.stopMaruDream()
        gate.complete(AdvisorRemoteResult.Success("""{"dream":"Late dream that must be discarded."}""", "STOP"))
        scope.advanceUntilIdle()
        assertEquals(1, client.dreamCalls)
        assertFalse(controller.state.value.isDreamSending)
        assertNull("Cancelled dream must not appear later", controller.state.value.activeDream)

        // 3. Normal sleeping dream succeeds, never contains API key, and disappears on character switch (not restored!)
        useGate = false
        controller.requestMaruDream(stateA, isAsleep = true)
        scope.advanceUntilIdle()
        val dream = controller.state.value.activeDream
        assertNotNull(dream)
        assertFalse(dream!!.isLocalFallback)
        assertFalse(dream.text.contains(validTestKey))
        assertFalse(controller.state.value.toString().contains(validTestKey))

        controller.syncSessionAndKnowledge(stateB)
        assertNull("Dream must disappear when character changes", controller.state.value.activeDream)
        controller.syncSessionAndKnowledge(stateA)
        assertNull("Dream must never be saved or restored when switching back", controller.state.value.activeDream)

        // 4. Failure -> honest local fallback line (never fake dream or loot card)
        failNext = true
        controller.requestMaruDream(stateA, isAsleep = true)
        scope.advanceUntilIdle()
        val errDream = controller.state.value.activeDream
        assertNotNull(errDream)
        assertTrue(errDream!!.isLocalFallback)
        assertNull(errDream.loot)

        // 5. Offline -> zero remote calls, honest local line
        val callsBeforeOffline = client.dreamCalls
        online = false
        controller.requestMaruDream(stateA, isAsleep = true)
        assertEquals(callsBeforeOffline, client.dreamCalls)
        assertTrue(controller.state.value.activeDream?.isLocalFallback == true)

        // 6. Daily limit reached -> zero remote calls, honest local line
        online = true
        failNext = false
        val limitStore = InMemoryAskMaruSettingsStore(
            AskMaruStoredPreferences(
                isEnabled = true,
                dailyLimit = 15,
                dailyRequestCount = 15,
                dailyDateUtc = SharedPreferencesAskMaruSettingsStore.formatUtcDate(now)
            )
        )
        val limitedController = AskMaruController(
            scope = scope,
            settingsStore = limitStore,
            credentialStore = InMemoryAskMaruCredentialStore(validTestKey),
            remoteClient = client,
            clockMillis = { now },
            isOnlineProvider = { true },
            lootDreamDecider = { false }
        )
        val callsBeforeLimit = client.dreamCalls
        limitedController.requestMaruDream(stateA, isAsleep = true)
        scope.advanceUntilIdle()
        assertEquals(callsBeforeLimit, client.dreamCalls)
        assertTrue(limitedController.state.value.activeDream?.isLocalFallback == true)
    }

    @Test
    fun controller_lootDreamCadenceAndMultiDayNonRepeat_workWithRealCatalog() = runTest {
        var now = anchorMs
        var attempt = 0
        val client = FakeDreamClient { _, _, prompt, _ ->
            val body = if (prompt.hasLootHint) {
                "He is dreaming of sitting on ${prompt.safeLootItemName} inside ${prompt.safeLootDungeonName} and refusing to budge."
            } else {
                "He is dreaming of a dry biscuit hidden behind the hearth logs."
            }
            AdvisorRemoteResult.Success("""{"dream":"$body"}""", "STOP")
        }
        val settings = InMemoryAskMaruSettingsStore(
            AskMaruStoredPreferences(isEnabled = true, dailyLimit = 30)
        )
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = AskMaruController(
            scope = scope,
            settingsStore = settings,
            credentialStore = InMemoryAskMaruCredentialStore(validTestKey),
            remoteClient = client,
            clockMillis = { now },
            isOnlineProvider = { true },
            // 1 dream in 3 requests a loot dream
            lootDreamDecider = { (attempt++ % 3) == 0 }
        )

        // Level 38 Restoration Shaman wearing weak gloves -> qualifies for SM Cathedral dungeon drops in ForeverCatalog
        val hero = makeShaman(level = 38)
        val uiState = MaruUiState(activeCharacter = hero, characters = listOf(hero))

        // Attempt 0 -> loot dream
        controller.requestMaruDream(uiState, isAsleep = true)
        scope.advanceUntilIdle()
        val firstLoot = controller.state.value.activeDream?.loot
        assertNotNull("1st of 3 dreams should attach a qualifying dungeon drop", firstLoot)
        assertEquals(ItemAcquireType.DUNGEON, firstLoot!!.offer.item.acquireType)
        assertTrue(firstLoot.offer.item.requiredLevel <= hero.level + 2)

        // Attempts 1 & 2 -> normal dreams (no loot)
        controller.requestMaruDream(uiState, isAsleep = true)
        scope.advanceUntilIdle()
        assertNull(controller.state.value.activeDream?.loot)

        controller.requestMaruDream(uiState, isAsleep = true)
        scope.advanceUntilIdle()
        assertNull(controller.state.value.activeDream?.loot)

        // Attempt 3 (1 day later, within 5-day cooldown) -> MUST NOT repeat firstLoot.itemId!
        now += dayMs
        controller.requestMaruDream(uiState, isAsleep = true)
        scope.advanceUntilIdle()
        val secondLoot = controller.state.value.activeDream?.loot
        if (secondLoot != null) {
            assertTrue(
                "Same item must not repeat within cooldown window",
                secondLoot.itemId != firstLoot.itemId
            )
        }
        assertTrue(
            "Cooldown store must remember firstLoot within 5 days",
            firstLoot.itemId in settings.recentLootDreamItemIds(hero.id, nowMs = now)
        )

        // After cooldown expires (6 days later), firstLoot is eligible again
        val afterCooldown = anchorMs + 6 * dayMs
        assertFalse(
            "Cooldown must expire after 5 days",
            firstLoot.itemId in settings.recentLootDreamItemIds(hero.id, nowMs = afterCooldown)
        )
    }

    @Test
    fun dreamValidator_rejectsTruncatedOrMalformedReplies_andClientDisablesRetries() {
        assertNull(
            AskMaruResponseValidator.validateDream(
                rawText = """{"dream":"Cut off mid-sentence"}""",
                finishReason = "MAX_TOKENS"
            )
        )
        assertNull(AskMaruResponseValidator.validateDream("not json at all", "STOP"))
        assertNull(AskMaruResponseValidator.validateDream("""{"dream":""}""", "STOP"))
        assertEquals(
            "He is dreaming of stealing a warm sock.",
            AskMaruResponseValidator.validateDream(
                rawText = """{"dream":"He is dreaming of stealing a warm sock."}""",
                finishReason = "STOP"
            )
        )
        assertFalse(
            "Gemini client must never retry failed dream requests automatically",
            GeminiAdvisorClient.createDefaultClient().retryOnConnectionFailure
        )
    }
}
