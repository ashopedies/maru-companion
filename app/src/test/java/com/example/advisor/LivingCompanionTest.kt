package com.example.advisor

import com.example.data.AttuneCampfireEvaluation
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepState
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionEvidenceKind
import com.example.data.CompanionObservationKind
import com.example.data.CompanionReflectionTopic
import com.example.data.CompanionSuggestionAction
import com.example.data.EquipmentTenureRecord
import com.example.data.EquipmentTenureTracker
import com.example.data.EvaluatedAttuneStep
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.decodeEquipmentTenureMapJson
import com.example.data.encodeEquipmentTenureMapJson
import com.example.data.mergePersonalStateIdempotent
import com.example.domain.CatalogItem
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSummary
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WatchBaselineSource
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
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
class LivingCompanionTest {

    private val dayMs = 24L * 3_600_000L
    private val anchorMs = 1_796_560_000_000L

    private fun makeHero(
        id: String = "hero_toren",
        name: String = "Toren",
        level: Int = 40,
        equipped: List<EquippedSlotItem> = emptyList()
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = level.coerceAtLeast(10),
        equippedItems = equipped,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun slotItem(
        slot: GearSlot,
        itemId: Int,
        name: String,
        enchant: String? = null,
        rarity: ItemRarity = ItemRarity.RARE
    ) = EquippedSlotItem(
        slot = slot,
        itemId = itemId,
        name = name,
        itemLevel = 38,
        rarity = rarity,
        enchantName = enchant
    )

    @Test
    fun equipmentTenure_tracksProgressionAndRetirement_andPreventsFalseRetirements() {
        val weaponA = slotItem(GearSlot.MAIN_HAND, 7717, "Ravager")
        val ringA = slotItem(GearSlot.FINGER1, 10710, "Linken's Boomerang Band")
        val ringB = slotItem(GearSlot.FINGER2, 11824, "Cyclopean Band")
        val trinketA = slotItem(GearSlot.TRINKET1, 11815, "Hand of Justice")
        val trinketB = slotItem(GearSlot.TRINKET2, 13965, "Blackhand's Breadth")

        // 1. Initial baseline observation at Lv 37
        val heroLv37 = makeHero(level = 37, equipped = listOf(weaponA, ringA, ringB, trinketA, trinketB))
        val r1 = EquipmentTenureTracker.observeSnapshot(
            existing = emptyMap(),
            hero = heroLv37,
            observedAtEpochMs = anchorMs - 20L * dayMs,
            isInitialBaseline = true,
            missingFields = emptyList(),
            isPartialSnapshot = false
        )
        assertEquals(5, r1.updatedRecords.size)
        assertTrue(r1.newlyRetiredLongServing.isEmpty())
        val initialWeapon = r1.updatedRecords.values.first { it.itemId == 7717 }
        assertTrue(initialWeapon.wasPresentAtBaseline)
        assertEquals(1, initialWeapon.distinctObservationCount)

        // 2. Repeated identical import at same timestamp/level is idempotent
        val rIdentical = EquipmentTenureTracker.observeSnapshot(
            existing = r1.updatedRecords,
            hero = heroLv37,
            observedAtEpochMs = anchorMs - 20L * dayMs,
            missingFields = emptyList(),
            isPartialSnapshot = false
        )
        assertEquals(1, rIdentical.updatedRecords.values.first { it.itemId == 7717 }.distinctObservationCount)

        // 3. Partial snapshot missing weapon MUST NOT retire weapon
        val rPartial = EquipmentTenureTracker.observeSnapshot(
            existing = r1.updatedRecords,
            hero = makeHero(level = 42, equipped = listOf(ringA, ringB)),
            observedAtEpochMs = anchorMs - 10L * dayMs,
            missingFields = emptyList(),
            isPartialSnapshot = true
        )
        assertFalse(rPartial.updatedRecords.values.first { it.itemId == 7717 }.isRetired)

        // 4. Snapshot without equipment field MUST NOT retire anything
        val rNoEquip = EquipmentTenureTracker.observeSnapshot(
            existing = r1.updatedRecords,
            hero = makeHero(level = 42, equipped = emptyList()),
            observedAtEpochMs = anchorMs - 9L * dayMs,
            missingFields = listOf("Equipment"),
            isPartialSnapshot = false
        )
        assertFalse(rNoEquip.updatedRecords.values.first { it.itemId == 7717 }.isRetired)

        // 5. Reordering paired rings & trinkets + adding enchant to Ravager at Lv 44 -> NO false retirements, tenure advances!
        val weaponAEnchanted = slotItem(GearSlot.MAIN_HAND, 7717, "Ravager", enchant = "Crusader")
        val ringASwapped = ringA.copy(slot = GearSlot.FINGER2)
        val ringBSwapped = ringB.copy(slot = GearSlot.FINGER1)
        val trinketASwapped = trinketA.copy(slot = GearSlot.TRINKET2)
        val trinketBSwapped = trinketB.copy(slot = GearSlot.TRINKET1)
        val heroLv44 = makeHero(
            level = 44,
            equipped = listOf(weaponAEnchanted, ringASwapped, ringBSwapped, trinketASwapped, trinketBSwapped)
        )
        val rSwapped = EquipmentTenureTracker.observeSnapshot(
            existing = r1.updatedRecords,
            hero = heroLv44,
            observedAtEpochMs = anchorMs - 5L * dayMs,
            missingFields = emptyList(),
            isPartialSnapshot = false
        )
        assertTrue("Reordering paired slots or enchanting must never cause false retirements", rSwapped.newlyRetiredLongServing.isEmpty())
        val ravagerLv44 = rSwapped.updatedRecords.values.first { it.itemId == 7717 }
        assertTrue("Ravager observed Lv 37 -> 44 over 15 days should be long-serving active", ravagerLv44.isLongServingActive)
        assertEquals(2, ravagerLv44.distinctObservationCount)
        assertFalse(rSwapped.updatedRecords.values.first { it.itemId == 10710 }.isRetired)
        assertFalse(rSwapped.updatedRecords.values.first { it.itemId == 11815 }.isRetired)

        // 6. Older out-of-order snapshot timestamp MUST NOT overwrite or falsely retire newer state
        val rOlder = EquipmentTenureTracker.observeSnapshot(
            existing = rSwapped.updatedRecords,
            hero = makeHero(level = 36, equipped = listOf(slotItem(GearSlot.MAIN_HAND, 1111, "Old Axe"))),
            observedAtEpochMs = anchorMs - 25L * dayMs,
            missingFields = emptyList(),
            isPartialSnapshot = false
        )
        assertFalse(rOlder.updatedRecords.values.first { it.itemId == 7717 }.isRetired)

        // 7. Confirmed replacement at Lv 46 retires long-serving Ravager cleanly!
        val weaponB = slotItem(GearSlot.MAIN_HAND, 9418, "Stoneslayer")
        val heroLv46 = makeHero(level = 46, equipped = listOf(weaponB, ringASwapped, ringBSwapped, trinketASwapped, trinketBSwapped))
        val rRetired = EquipmentTenureTracker.observeSnapshot(
            existing = rSwapped.updatedRecords,
            hero = heroLv46,
            observedAtEpochMs = anchorMs - 1L * dayMs,
            missingFields = emptyList(),
            isPartialSnapshot = false
        )
        assertEquals(1, rRetired.newlyRetiredLongServing.size)
        val retiredRavager = rRetired.newlyRetiredLongServing.single()
        assertEquals(7717, retiredRavager.itemId)
        assertEquals(9418, retiredRavager.replacedByItemId)
        assertEquals("Stoneslayer", retiredRavager.replacedByItemName)
        assertTrue(retiredRavager.isSignificantRetirement)
    }

    @Test
    fun equipmentTenure_jsonAndPhoneTransferRoundTrip_preservesAndMergesBackwardCompatibly() {
        val rec = EquipmentTenureRecord(
            key = "eu|normal|horde|toren|MAIN_HAND|7717",
            characterKey = "eu|normal|horde|toren",
            characterId = "hero_toren",
            slotGroup = "MAIN_HAND",
            lastSlot = GearSlot.MAIN_HAND,
            itemId = 7717,
            itemName = "Ravager",
            firstObservedLevel = 37,
            lastObservedLevel = 46,
            firstObservedEpochMs = anchorMs - 20L * dayMs,
            lastObservedEpochMs = anchorMs - 1L * dayMs,
            distinctObservationCount = 3,
            confirmedReplacedAtEpochMs = anchorMs - 1L * dayMs,
            replacedAtLevel = 46,
            replacedByItemId = 9418,
            replacedByItemName = "Stoneslayer",
            wasPresentAtBaseline = true
        )

        val encodedJson = encodeEquipmentTenureMapJson(mapOf(rec.key to rec))
        val decodedJson = decodeEquipmentTenureMapJson(encodedJson)
        assertEquals(rec, decodedJson[rec.key])

        val bundle = MaruTransferBundle(
            exportedAtEpochMs = anchorMs,
            preferences = null,
            characters = emptyList(),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(equipmentTenure = mapOf(rec.key to rec))
        )
        val wire = PhoneTransferCodec.encodeBundle(bundle)
        val decodedBundle = PhoneTransferCodec.decodeBundle(wire).getOrThrow()
        assertEquals(rec, decodedBundle.personalState.equipmentTenure[rec.key])

        // Merge prefers richer/retired progress cleanly
        val merged = mergePersonalStateIdempotent(
            current = PersonalLocalState(equipmentTenure = emptyMap()),
            incoming = PersonalLocalState(equipmentTenure = mapOf(rec.key to rec))
        )
        assertEquals(rec, merged.equipmentTenure[rec.key])
    }

    @Test
    fun livingCompanion_prioritizesSingleObservation_respectsAcknowledgement_andAllowsQuietVisits() {
        val hero = makeHero(level = 40)
        val heroKey = CampfireMemory.key(hero)
        val retiredRec = EquipmentTenureRecord(
            key = "$heroKey|MAIN_HAND|7717",
            characterKey = heroKey,
            characterId = hero.id,
            slotGroup = "MAIN_HAND",
            lastSlot = GearSlot.MAIN_HAND,
            itemId = 7717,
            itemName = "Ravager",
            firstObservedLevel = 32,
            lastObservedLevel = 40,
            firstObservedEpochMs = anchorMs - 18L * dayMs,
            lastObservedEpochMs = anchorMs - 1L * dayMs,
            distinctObservationCount = 3,
            confirmedReplacedAtEpochMs = anchorMs - 1L * dayMs,
            replacedAtLevel = 40,
            replacedByItemId = 9418,
            replacedByItemName = "Stoneslayer",
            wasPresentAtBaseline = false
        )

        val snap = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero,
                levelGain = 39 to 40,
                equipmentTenure = mapOf(retiredRec.key to retiredRec),
                isQuietSleepMode = true,
                nowMs = anchorMs,
                visitSeed = "visit_1"
            )
        )

        // At most one unsolicited observation; level milestone (40) outranks retirement
        val firstObs = snap.unsolicitedObservation
        assertNotNull(firstObs)
        assertEquals(CompanionObservationKind.LEVEL_MILESTONE, firstObs!!.kind)
        assertEquals(CompanionEvidenceKind.CONFIRMED_PROGRESSION, firstObs.evidenceKind)
        assertFalse(snap.isQuietVisit)

        // Once acknowledged, level milestone does NOT repeat -> next highest unacknowledged surfaces
        val snapAfterAck1 = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero,
                levelGain = 39 to 40,
                equipmentTenure = mapOf(retiredRec.key to retiredRec),
                acknowledgedArrivalKeys = setOf(firstObs.observationKey),
                isQuietSleepMode = true,
                nowMs = anchorMs,
                visitSeed = "visit_2"
            )
        )
        assertNotNull(snapAfterAck1.unsolicitedObservation)
        assertEquals(CompanionObservationKind.LONG_SERVING_RETIRED, snapAfterAck1.unsolicitedObservation!!.kind)

        // Acknowledge both -> visit becomes genuinely quiet!
        val ackKeys = setOf(firstObs.observationKey, snapAfterAck1.unsolicitedObservation!!.observationKey)
        val quietSnap = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero,
                levelGain = 39 to 40,
                equipmentTenure = mapOf(retiredRec.key to retiredRec),
                acknowledgedArrivalKeys = ackKeys,
                isQuietSleepMode = true,
                nowMs = anchorMs,
                visitSeed = "visit_3"
            )
        )
        assertNull(quietSnap.unsolicitedObservation)
        assertTrue(quietSnap.isQuietVisit)
        assertTrue(quietSnap.quietLine.isNotBlank())
    }

    @Test
    fun livingCompanion_isolatesCharactersStrictly_andPreservesBaselineHonesty() {
        val heroA = makeHero(id = "hero_a", name = "Toren", level = 60)
        val heroB = makeHero(id = "hero_b", name = "Mira", level = 24)
        val keyA = CampfireMemory.key(heroA)

        val memA = SketchbookMemoryRecord(
            id = "mem_a",
            characterId = heroA.id,
            characterKey = keyA,
            characterName = heroA.name,
            wowClass = heroA.wowClass,
            observedAtEpochMs = anchorMs - 2L * dayMs,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Toren reached Lv 60",
            caption = "Huge moment"
        )
        val baselineKeepsakeA = HearthKeepsakeRecord(
            id = "ks_base_a",
            kind = HearthKeepsakeKind.LEVEL_60_CREST,
            title = "Level 60 Crest",
            story = "Already 60 when first imported.",
            characterId = heroA.id,
            characterName = heroA.name,
            earnedAtEpochMs = anchorMs - 20L * dayMs,
            isBaselineSighting = true
        )

        // Hero B must NEVER see Hero A's memories or keepsakes
        val snapB = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = heroB,
                sketchbookMemories = listOf(memA),
                hearthKeepsakes = listOf(baselineKeepsakeA),
                nowMs = anchorMs
            )
        )
        assertTrue("Character B must never inherit Character A's memories", snapB.recallableMemories.isEmpty())
        assertNull(snapB.unsolicitedObservation)

        // Hero A's baseline keepsake preserves BASELINE_OBSERVED evidence honestly
        val snapA = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = heroA,
                hearthKeepsakes = listOf(baselineKeepsakeA),
                nowMs = anchorMs
            )
        )
        val recalledKs = snapA.recallableMemories.firstOrNull { it.linkedKeepsakeId == baselineKeepsakeA.id }
        assertNotNull(recalledKs)
        assertEquals(CompanionEvidenceKind.BASELINE_OBSERVED, recalledKs!!.evidenceKind)
    }

    @Test
    fun livingCompanion_whatShallWeDoToday_usesGroundedSignalsAndNeverInventsRates() {
        val hero = makeHero(level = 58)
        val upgradeItem = CatalogItem(
            itemId = 13168,
            name = "Plate of the Shaman King",
            slot = GearSlot.CHEST,
            itemLevel = 62,
            requiredLevel = 57,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "BoE",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(strength = 18.0, stamina = 20.0)
        )
        val upgrade = UpgradeCandidateResult(
            item = upgradeItem,
            currentItemName = "Old Tunic",
            metricDelta = 14.5,
            pctGain = 6.2,
            metricUnit = "pts",
            longevityLabel = "Lasts to 60",
            ahPriceCopper = 450_000L,
            copperPerDps = 31_034L
        )
        val mcStep = AttuneStepDefinition(
            stepKey = "mc_1",
            questTitle = "Attunement to the Core",
            actionSummary = "Loot Core Fragment inside Blackrock Depths",
            minLevel = 55
        )
        val mcChain = AttuneChainDefinition(
            chainId = "mc",
            chainName = "Molten Core",
            minLevel = 55,
            verifiedSource = "test",
            steps = listOf(mcStep)
        )
        val attuneEval = AttuneCampfireEvaluation.VerifiedStepAvailable(
            chain = mcChain,
            nextStep = mcStep,
            steps = listOf(EvaluatedAttuneStep(step = mcStep, state = AttuneStepState.READY_NEXT)),
            completedCount = 0,
            totalCount = 1,
            surveyAgeLabel = "2h ago",
            surveyEpochMs = anchorMs - 2L * 3_600_000L,
            isStale = false
        )
        val watchAlert = MarketAlertSummary(
            alerts = listOf(
                MarketAlert(
                    itemId = 13444,
                    itemName = "Major Mana Potion",
                    kind = MarketAlertKind.SNIPE,
                    currentBuyoutCopper = 21_000L,
                    baselineCopper = 30_000L,
                    ratioVsBaseline = 0.70,
                    deltaCopper = -9_000L,
                    sampleCount = 14,
                    baselineSource = WatchBaselineSource.SEVEN_DAY_MEDIAN
                )
            )
        )

        val snap = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero,
                campfireGearFinds = listOf(upgrade),
                attuneEvaluation = attuneEval,
                marketRadarSummary = watchAlert,
                activeProfessions = listOf(CharacterProfessionEntry("Alchemy", 265)),
                isOffline = true,
                nowMs = anchorMs
            )
        )

        assertEquals(3, snap.todaySuggestions.size)
        assertTrue(snap.todaySuggestions[0].action is CompanionSuggestionAction.OpenItemSheet)
        assertEquals(CompanionSuggestionAction.OpenAttuneBreakdown, snap.todaySuggestions[1].action)
        assertTrue(snap.todaySuggestions[2].action is CompanionSuggestionAction.OpenWatchItem)
        // Offline caveat is honest; zero invented gold/hr or DPS claims
        assertTrue(snap.todaySuggestions[0].caveat?.contains("Offline", ignoreCase = true) == true)
        assertTrue(snap.todaySuggestions.none { it.whyRelevant.contains("g/hr", ignoreCase = true) })
    }

    @Test
    fun optionalGeminiReflection_fallsBackGracefullyWhenOfflineOrLimitedOrProviderFails() = runTest {
        var online = false
        var remoteCalls = 0
        val failingRemote = object : AdvisorRemoteClient {
            override suspend fun generateAdvice(
                apiKey: String,
                modelId: String,
                contextBundle: AskMaruContextBundle,
                recentHistory: List<AskMaruMessage>,
                userQuestion: String
            ): AdvisorRemoteResult {
                remoteCalls++
                return AdvisorRemoteResult.Failure(AskMaruErrorKind.PROVIDER_ERROR, "Gemini temporarily unavailable.")
            }

            override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult =
                AdvisorRemoteResult.Success("OK")
        }

        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val controller = AskMaruController(
            scope = scope,
            settingsStore = InMemoryAskMaruSettingsStore(AskMaruStoredPreferences(isEnabled = true)),
            credentialStore = InMemoryAskMaruCredentialStore("AIzaSy_FALLBACK_TEST_KEY"),
            remoteClient = failingRemote,
            clockMillis = { anchorMs },
            isOnlineProvider = { online }
        )

        val state = MaruUiState(activeCharacter = makeHero())

        // 1. Offline -> zero remote calls, graceful local fallback reflection
        controller.requestCompanionReflection(
            uiState = state,
            topic = CompanionReflectionTopic.JOURNEY,
            prompt = "Reflect on Toren.",
            localFallbackHeadline = "Quiet fireside note",
            localFallbackSummary = "Local note ready offline."
        )
        assertEquals(0, remoteCalls)
        val offlineRef = controller.state.value.activeReflection
        assertNotNull(offlineRef)
        assertTrue(offlineRef!!.isFallbackLocal)
        assertEquals("Quiet fireside note", offlineRef.headline)

        // 2. Online but provider returns error -> graceful local fallback reflection
        online = true
        controller.requestCompanionReflection(
            uiState = state,
            topic = CompanionReflectionTopic.EQUIPMENT_FAREWELL,
            prompt = "Farewell Ravager.",
            localFallbackHeadline = "Ravager served well",
            localFallbackSummary = "Seen across your recorded check-ins."
        )
        scope.advanceUntilIdle()
        assertEquals(1, remoteCalls)
        val errFallback = controller.state.value.activeReflection
        assertNotNull(errFallback)
        assertTrue(errFallback!!.isFallbackLocal)
        assertEquals("Ravager served well", errFallback.headline)
        assertTrue(errFallback.fallbackReason?.contains("local notes", ignoreCase = true) == true)

        // 3. Dismiss clears transient reflection cleanly
        controller.dismissCompanionReflection()
        assertNull(controller.state.value.activeReflection)
    }
}
