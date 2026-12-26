package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.domain.*
import com.example.ui.MaruViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/**
 * End-to-end verification of multi-class Campfire memory, per-character Armory storage migration,
 * observation-vs-interpretation safeguards, synthetic Priest multi-role handling, concurrent
 * character switching, monotonicity, and offline restart.
 *
 * NOTE: The Priest character ("Testpriest Fixture") used in these unit tests is a SYNTHETIC
 * test fixture — not a live Armory capture.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class CampfireMemoryAndMultiClassTest {

    private val shamanUrl =
        "https://worldofwarcraft.blizzard.com/de-de/forever/eu/armory/character/drug-freeyth"
    private val syntheticPriestUrl =
        "https://worldofwarcraft.blizzard.com/en-gb/forever/eu/armory/character/testpriest-fixture"

    private fun shamanHero(
        level: Int = 52,
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 10033,
                name = "Red Mageweave Headband",
                itemLevel = 48,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(intellect = 14.0, stamina = 8.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.FINGER1,
                itemId = 17713,
                name = "Blackstone Ring",
                itemLevel = 54,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(stamina = 6.0, attackPower = 20.0, hitPct = 1.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.FINGER2,
                itemId = 12543,
                name = "Songstone of Ironforge",
                itemLevel = 55,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(intellect = 7.0, spirit = 7.0)
            )
        )
    ) = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 50,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    /** Clearly labeled SYNTHETIC Priest fixture for multi-class / unknown-role tests. */
    private fun syntheticPriestHero(
        spec: String = "",
        level: Int = 46,
        equipped: List<EquippedSlotItem> = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 10041,
                name = "Dreamweave Circlet",
                itemLevel = 50,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(intellect = 10.0, spirit = 12.0, spellPower = 21.0)
            )
        )
    ) = ForeverCharacter(
        id = "armory_eu_testpriest_fixture",
        name = "Testpriest Fixture",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = spec,
        level = level,
        averageItemLevel = 46,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = equipped
    )

    // =========================================================================
    // 1. Legacy single-profile migration preserves history & creates no false event
    // =========================================================================

    @Test
    fun legacySingleArmoryProfileMigratesToCharacterScopedStoreWithoutManufacturingNewGear() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "maru_migration_test_${System.nanoTime()}"
        val prefs = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val shaman = shamanHero(level = 52)
        val shamanKey = CampfireMemory.key(shaman)
        val legacyProfile = SavedArmoryProfileRecord(
            armoryUrl = shamanUrl,
            locale = "de-de",
            characterId = shaman.id,
            cachedCharacter = shaman,
            lastSuccessfulImportMs = 1_796_555_000_000L
        )

        // Seed existing campfire.v1 history and session.v1 summary plus legacy saved_armory_profile_json
        val seededStore = SharedPreferencesPersonalStore(prefs)
        val existingSync = CampfireSync(
            gear = shaman,
            marketTime = 1_796_554_900_000L,
            margins = mapOf("EU|Normal|HORDE|13445|y=1|13463:2:buy:AH" to 5_000L),
            lines = listOf("First snapshot saved"),
            checked = 1_796_555_000_000L
        )
        seededStore.saveCampfireSync(shamanKey, existingSync)
        seededStore.saveArmoryProfile(legacyProfile)
        // Simulate pre-upgrade prefs: legacy global key present, v2 per-character key absent
        val legacyJson = JSONObject().apply {
            put("armoryUrl", legacyProfile.armoryUrl)
            put("locale", legacyProfile.locale)
            put("characterId", legacyProfile.characterId)
            put("lastSuccessfulImportMs", legacyProfile.lastSuccessfulImportMs)
            put("cachedCharacter", JSONObject().apply {
                put("id", shaman.id)
                put("name", shaman.name)
                put("region", shaman.region.name)
                put("ruleset", shaman.ruleset.name)
                put("faction", shaman.faction.name)
                put("wowClass", shaman.wowClass.name)
                put("spec", shaman.spec)
                put("level", shaman.level)
                put("averageItemLevel", shaman.averageItemLevel)
                put("sourceType", shaman.sourceType.name)
            })
        }.toString()
        prefs.edit()
            .remove("armory.profile.v2.$shamanKey")
            .putString("saved_armory_profile_json", legacyJson)
            .commit()

        // Reopen store to trigger migration
        val migratedStore = SharedPreferencesPersonalStore(prefs)
        val state = migratedStore.state.value

        assertEquals(shamanUrl, state.armoryProfileFor(shaman)?.armoryUrl)
        assertEquals(existingSync.lines, state.syncs[shamanKey]?.lines)
        assertEquals(1_796_555_000_000L, state.campfire[shamanKey]?.observed)
        assertTrue(
            "Migration must never manufacture a false new gear event",
            state.campfire[shamanKey]?.changes.orEmpty().isEmpty()
        )
        // Legacy profile stays isolated to Shaman and does NOT bleed onto synthetic Priest
        assertNull(state.armoryProfileFor(syntheticPriestHero()))
    }

    // =========================================================================
    // 2. Ring slot swap, incomplete Armory response, and scoring profile change
    //    must NEVER manufacture a false gear milestone
    // =========================================================================

    @Test
    fun ringSwapIncompleteResponseAndPlayIntentChangeAwardZeroGearMilestones() {
        val baseShaman = shamanHero()
        val ring1 = baseShaman.equippedItems.first { it.slot == GearSlot.FINGER1 }
        val ring2 = baseShaman.equippedItems.first { it.slot == GearSlot.FINGER2 }
        val swappedRings = baseShaman.copy(
            equippedItems = baseShaman.equippedItems.map { item ->
                when (item.slot) {
                    GearSlot.FINGER1 -> ring2.copy(slot = GearSlot.FINGER1)
                    GearSlot.FINGER2 -> ring1.copy(slot = GearSlot.FINGER2)
                    else -> item
                }
            }
        )

        val key = CampfireMemory.key(baseShaman)
        val rec1 = SavedArmoryProfileRecord(shamanUrl, "de-de", baseShaman.id, baseShaman, lastSuccessfulImportMs = 1_000L)
        val rec2 = SavedArmoryProfileRecord(shamanUrl, "de-de", baseShaman.id, swappedRings, lastSuccessfulImportMs = 2_000L)
        val observedSwap = emptyMap<String, CampfireMemory>().observe(rec1).observe(rec2)
        assertTrue(
            "Moving identical rings between FINGER1 and FINGER2 must yield zero gear changes",
            observedSwap.getValue(key).changes.isEmpty()
        )

        // Incomplete Armory response (missing Equipment) must not overwrite baseline or create milestone
        val incomplete = SavedArmoryProfileRecord(
            armoryUrl = shamanUrl,
            locale = "de-de",
            characterId = baseShaman.id,
            cachedCharacter = baseShaman.copy(equippedItems = emptyList()),
            missingFields = listOf("Equipment"),
            lastSuccessfulImportMs = 3_000L
        )
        val afterIncomplete = observedSwap.observe(incomplete)
        assertEquals(2_000L, afterIncomplete.getValue(key).observed)
        assertTrue(afterIncomplete.getValue(key).changes.isEmpty())

        // Scoring profile switch via ViewModel must not manufacture a gear milestone
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            Dispatchers.setMain(dispatcher)
            try {
                val store = InMemoryPersonalStore()
                val priest = syntheticPriestHero(spec = "")
                val priestKey = CampfireMemory.key(priest)
                store.saveCampfireSync(
                    priestKey,
                    CampfireSync(
                        gear = priest,
                        lines = listOf("No changes since last sync"),
                        checked = 5_000L,
                        hasNewResult = false,
                        scoringProfileKey = GearScore.scoringProfileKey(priest, SimConfig(), CharacterPlayIntent.AUTO)
                    )
                )
                val repo = MultiClassFakeRepo(characters = listOf(priest), activeId = priest.id)
                val vm = MaruViewModel(
                    repository = repo,
                    marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                    currentUserId = "local",
                    personalStore = store,
                    autoFetchOnInit = false
                )
                val job = backgroundScope.launch { vm.uiState.collect() }
                runCurrent()
                vm.setPlayIntent(priest.id, CharacterPlayIntent.HEALING)
                runCurrent()
                val afterIntentSwitch = store.state.value.syncs[priestKey]!!
                assertFalse(afterIntentSwitch.hasNewResult)
                assertEquals(CampfireDestinationKind.NONE, afterIntentSwitch.destinationKind)
                assertEquals(
                    GearScore.scoringProfileKey(priest, vm.uiState.value.simConfig, CharacterPlayIntent.HEALING),
                    afterIntentSwitch.scoringProfileKey
                )
                job.cancel()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }

    // =========================================================================
    // 3. Synthetic Priest: unknown role dual verdicts, role disagreement,
    //    missing stats still names item, and talent unavailable vs confirmed 0
    // =========================================================================

    @Test
    fun syntheticPriestUnknownRoleDisagreesCleanlyAndMissingStatsStillNamesItem() {
        val oldHead = EquippedSlotItem(
            slot = GearSlot.HEAD,
            itemId = 10041,
            name = "Dreamweave Circlet",
            itemLevel = 50,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 10.0, spellPower = 24.0)
        )
        val spiritHealingHead = EquippedSlotItem(
            slot = GearSlot.HEAD,
            itemId = 13102,
            name = "Cassandra's Grace",
            itemLevel = 47,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 8.0, spirit = 16.0, healingPower = 35.0)
        )
        val priestBefore = syntheticPriestHero(spec = "", equipped = listOf(oldHead))
        val priestAfter = syntheticPriestHero(spec = "", equipped = listOf(spiritHealingHead))

        val memory = CampfireMemory(latest = priestAfter, previous = priestBefore, observed = 2_000L)
        val eval = memory.evaluateGearChanges(
            config = SimConfig(bossLevelDelta = 0),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null
        )
        assertNotNull(eval)
        assertTrue("Unknown-role Priest should be flagged", eval!!.unknownRole)
        assertTrue("Healing (+) and Solo damage (-) should disagree", eval.rolesDisagree)
        assertTrue("Healing verdict should be positive", (eval.primaryVerdict.deltaPoints ?: 0.0) > 0.0)
        assertTrue("Solo damage verdict should be negative", (eval.alternateVerdict?.deltaPoints ?: 0.0) < 0.0)
        assertTrue(
            "Empty talent trees must disclose unavailable talents, not 0/5",
            eval.talentDisclosure!!.contains("Talent ranks unavailable", ignoreCase = true)
        )

        // Confirmed 0/5 Spiritual Guidance vs 5/5 Spiritual Guidance
        val zeroTalentProfile = SavedArmoryProfileRecord(
            armoryUrl = syntheticPriestUrl,
            locale = "en-gb",
            characterId = priestAfter.id,
            cachedCharacter = priestAfter,
            talentTrees = listOf(
                ArmoryTalentTree("holy", "Holy", 15, listOf(ArmoryTalent(135383, "Spiritual Guidance", 0)))
            ),
            lastSuccessfulImportMs = 2_000L
        )
        val evalZero = memory.evaluateGearChanges(SimConfig(), CharacterPlayIntent.AUTO, zeroTalentProfile)!!
        assertTrue(
            "Populated tree with 0 points must say 0/5 (confirmed), got: ${evalZero.talentDisclosure}",
            evalZero.talentDisclosure!!.contains("0/5 (confirmed)", ignoreCase = true)
        )

        val maxedTalentProfile = zeroTalentProfile.copy(
            talentTrees = listOf(
                ArmoryTalentTree("holy", "Holy", 30, listOf(ArmoryTalent(135383, "Spiritual Guidance", 5)))
            )
        )
        val evalMax = memory.evaluateGearChanges(SimConfig(), CharacterPlayIntent.AUTO, maxedTalentProfile)!!
        assertTrue(evalMax.talentDisclosure!!.contains("5/5"))
        assertTrue(
            "5/5 Spiritual Guidance must increase relative Spirit score for Healing",
            evalMax.primaryVerdict.deltaPoints!! > evalZero.primaryVerdict.deltaPoints!!
        )

        // Missing item stats: item is still confirmed & named, score honestly marked unavailable
        val missingStatsHead = spiritHealingHead.copy(itemId = 18727, name = "Crimson Felt Hat", stats = CharacterStats())
        val missingMem = CampfireMemory(
            latest = syntheticPriestHero(spec = "", equipped = listOf(missingStatsHead)),
            previous = priestBefore,
            observed = 3_000L
        )
        assertEquals("Crimson Felt Hat", missingMem.changes.single().name)
        val missingEval = missingMem.evaluateGearChanges(SimConfig(), CharacterPlayIntent.AUTO, null)!!
        assertNull(missingEval.primaryVerdict.deltaPoints)
        assertNotNull(missingEval.primaryVerdict.unavailableReason)
    }

    @Test
    fun shamanAndHunterTalentDisclosureDistinguishesUnavailableFromConfirmedZero() {
        val shaman = shamanHero()
        val unavail = GearScore.forCharacter(shaman, SimConfig(), emptyMap(), talentsAvailable = false)
            .talentDisclosure(shaman)!!
        val confirmedZero = GearScore.forCharacter(shaman, SimConfig(), mapOf(134216 to 0, 134205 to 0), talentsAvailable = true)
            .talentDisclosure(shaman)!!
        assertTrue(unavail.contains("Talent ranks unavailable"))
        assertTrue(confirmedZero.contains("0/3") && confirmedZero.contains("confirmed", ignoreCase = true))

        val hunter = shaman.copy(wowClass = WowClass.HUNTER, spec = "Marksmanship")
        val hunterUnavail = GearScore.forCharacter(hunter, SimConfig(), emptyMap(), talentsAvailable = false)
            .talentDisclosure(hunter)!!
        val hunterZero = GearScore.forCharacter(hunter, SimConfig(), mapOf(134473 to 0), talentsAvailable = true)
            .talentDisclosure(hunter)!!
        assertTrue(hunterUnavail.contains("Talent ranks unavailable"))
        assertTrue(hunterZero.contains("0/5 (confirmed)", ignoreCase = true))
    }

    // =========================================================================
    // 4. Full sync lifecycle: first sync -> unchanged repeat -> level 52->53 ->
    //    real gear swap -> partial failure (no replayed reaction)
    // =========================================================================

    @Test
    fun syncLifecycleFirstBaselineUnchangedRepeatLevelGainGearSwapAndHonestPartialFailure() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var nowMs = 1_796_560_000_000L
            var armoryResult: Result<ArmoryHttpResponse> = Result.success(
                ArmoryHttpResponse(200, buildArmoryHtml("Drug", "Freeyth", "SHAMAN", "Enhancement", 52, 10033, "Red Mageweave Headband", 14, 0, 0, 0, 1_796_559_000_000L))
            )
            var marketBundleResult: () -> MarketFetchBundle = {
                MarketFetchBundle(
                    region = WowRegion.EU,
                    ruleset = WowRuleset.Normal,
                    items = mapOf(
                        13445 to MarketItemSnapshot(
                            itemId = 13445,
                            name = "Elixir of Superior Defense",
                            category = "Consumable",
                            rarity = ItemRarity.COMMON,
                            minBuyoutCopper = 12_000L,
                            marketAvg7dCopper = 12_000L,
                            quantity = 10,
                            volatilityPct = 5.0,
                            pctVsAvg = 0.0,
                            dealScore = DealScore.FAIR,
                            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                            observedRegion = WowRegion.EU,
                            observedRuleset = WowRuleset.Normal,
                            observedAtEpochMs = nowMs,
                            sourceLabel = "AHledger"
                        )
                    ),
                    sourceSummary = "Live AH",
                    lastSyncedEpochMs = nowMs,
                    isLiveApi = true,
                    diagnostics = MarketRefreshDiagnostics(
                        outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                        region = WowRegion.EU,
                        ruleset = WowRuleset.Normal,
                        playerSummary = "Live AH",
                        technicalDetails = "test",
                        endpointLabel = "test",
                        usableQuoteCount = 1,
                        attemptedAtEpochMs = nowMs
                    )
                )
            }

            val shaman = shamanHero(level = 52)
            val store = InMemoryPersonalStore()
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(shamanUrl, "de-de", shaman.id, shaman, lastSuccessfulImportMs = 1_796_559_000_000L)
            )
            val repo = MultiClassFakeRepo(characters = listOf(shaman), activeId = shaman.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "local",
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = dispatcher) { armoryResult },
                clockMillis = { nowMs },
                autoFetchOnInit = false,
                marketLoader = { _, _, _, _ -> marketBundleResult() }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // A) First sync saves first price snapshot cleanly without manufacturing a false gear event
            vm.syncAndCompare()
            runCurrent()
            val first = vm.uiState.value.sessionSummary!!
            assertTrue(
                "Expected baseline line, got: ${first.lines}",
                first.lines.first().startsWith("Baseline saved") || first.lines.first() == "First price snapshot saved"
            )
            assertFalse(first.hasNewResult)
            assertNull(first.reactionLine)
            assertEquals(CampfireDestinationKind.NONE, first.destinationKind)

            // B) Repeated identical sync is quiet
            nowMs += 60_000L
            vm.syncAndCompare()
            runCurrent()
            val repeat = vm.uiState.value.sessionSummary!!
            assertEquals("No changes since last sync", repeat.lines.first())
            assertFalse(repeat.hasNewResult)
            assertNull(repeat.reactionLine)
            assertEquals(CampfireDestinationKind.NONE, repeat.destinationKind)

            // C) Level gain 52 -> 53: plain observation, no invented spell ranks or gear unlocks
            nowMs += 60_000L
            armoryResult = Result.success(
                ArmoryHttpResponse(200, buildArmoryHtml("Drug", "Freeyth", "SHAMAN", "Enhancement", 53, 10033, "Red Mageweave Headband", 14, 0, 0, 0, nowMs))
            )
            vm.syncAndCompare()
            runCurrent()
            val levelUp = vm.uiState.value.sessionSummary!!
            assertEquals("Level 52 → 53", levelUp.lines.first())
            assertTrue(levelUp.hasNewResult)
            assertNotNull(levelUp.reactionLine)
            assertFalse(
                "Must not fabricate spell ranks on level gain",
                levelUp.lines.joinToString(" ").contains("rank", ignoreCase = true)
            )

            // D) Real single-slot gear swap: names new item, reports relative gear pts (not DPS), sets VIEW_GEAR
            nowMs += 60_000L
            armoryResult = Result.success(
                ArmoryHttpResponse(200, buildArmoryHtml("Drug", "Freeyth", "SHAMAN", "Enhancement", 53, 13404, "Mask of the Unforgiven", 0, 0, 0, 24, nowMs, agility = 12))
            )
            vm.syncAndCompare()
            runCurrent()
            val swapped = vm.uiState.value.sessionSummary!!
            assertTrue(swapped.lines.first().contains("Mask of the Unforgiven"))
            assertTrue(swapped.lines.first().contains("pts"))
            assertFalse("Must not turn gear score into claimed DPS", swapped.lines.joinToString(" ").contains("DPS"))
            assertTrue(swapped.hasNewResult)
            assertEquals(CampfireDestinationKind.VIEW_GEAR, swapped.destinationKind)
            assertEquals(GearSlot.HEAD, swapped.destinationSlot)
            assertNotNull(swapped.reactionLine)

            // E) Partial failure (Armory down, AH succeeds): honest failure with saved data age, NO replayed reaction
            nowMs += 180_000L
            armoryResult = Result.failure(IOException("timeout"))
            vm.syncAndCompare()
            runCurrent()
            val partial = vm.uiState.value.sessionSummary!!
            assertFalse("Failed refresh must not keep attentive state", partial.hasNewResult)
            assertNull("Failed refresh must never replay yesterday's reaction", partial.reactionLine)
            assertTrue(partial.lines.joinToString(" ").contains("Armory failed", ignoreCase = true))
            assertTrue(partial.lines.joinToString(" ").contains("saved gear", ignoreCase = true))

            job.cancel()
        } finally {
            Dispatchers.resetMain()
        }
    }

    // =========================================================================
    // 5. Sell/craft flip requires identical comparability key (market+recipe+yield+owned/buy)
    // =========================================================================

    @Test
    fun craftComparisonKeyEnforcesMarketRecipeYieldAndOwnedVsBuyComparability() {
        val recipe = GoldCraftSpec(
            finishedItemId = 13445,
            name = "Elixir of Superior Defense",
            profession = "Alchemy",
            requiredSkill = 265,
            reagents = listOf(13463 to 2),
            confirmedOutputQuantity = 1
        )
        fun opp(region: WowRegion = WowRegion.EU, yieldQty: Int = 1, owned: Int = 0) = CraftGoldOpportunity(
            spec = recipe,
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Ready",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.MODERATE_DEMAND, "Steady", "7d"),
            outputPerBatch = yieldQty,
            finishedUnitBuyoutCopper = 3000L,
            grossProceedsCopper = 3000L * yieldQty,
            ahFeeCopper = 150L * yieldQty,
            estimatedNetProceedsCopper = 2850L * yieldQty,
            fullMaterialCostCopper = 2000L,
            cashOutlayNowCopper = (2 - owned) * 1000L,
            estimatedEconomicMarginCopper = 850L,
            priceBasisLabel = "Live AH",
            pricingStatusNote = null,
            reagents = listOf(
                CraftReagentBreakdown(
                    itemId = 13463,
                    itemName = "Dreamfoil",
                    requiredQty = 2,
                    ownedQty = owned,
                    toBuyQty = 2 - owned,
                    unitBuyoutCopper = 1000L,
                    fullOpportunityCostCopper = 2000L,
                    cashOutlayCopper = (2 - owned) * 1000L,
                    buySource = if (owned > 0) "Owned" else "AH"
                )
            ),
            sourceLabel = "AHledger",
            region = region,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1000L,
            isStale = false,
            listingCount = 20,
            calculationSummary = "test"
        )

        val baseKey = opp().comparisonKey(WowFaction.HORDE)
        assertEquals(baseKey, opp().comparisonKey(WowFaction.HORDE))
        assertNotEquals("Different faction must not compare as flip", baseKey, opp().comparisonKey(WowFaction.ALLIANCE))
        assertNotEquals("Different yield must not compare as flip", baseKey, opp(yieldQty = 2).comparisonKey(WowFaction.HORDE))
        assertNotEquals("Owned vs purchased reagent change must not compare as flip", baseKey, opp(owned = 1).comparisonKey(WowFaction.HORDE))
    }

    // =========================================================================
    // 6. In-flight Shaman refresh switched to Priest + monotonicity + offline restart
    // =========================================================================

    @Test
    fun inFlightShamanSwitchToPriestPreservesIsolationMonotonicityAndOfflineRestart() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            val ctx = ApplicationProvider.getApplicationContext<Context>()
            val prefsName = "maru_inflight_test_${System.nanoTime()}"
            ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
            val store = SharedPreferencesPersonalStore(ctx, prefsName)

            val shaman = shamanHero(level = 52)
            val priest = syntheticPriestHero(spec = "", level = 46)
            val shamanKey = CampfireMemory.key(shaman)
            val priestKey = CampfireMemory.key(priest)

            store.saveArmoryProfile(SavedArmoryProfileRecord(shamanUrl, "de-de", shaman.id, shaman, lastSuccessfulImportMs = 1_796_560_000_000L))
            store.saveArmoryProfile(SavedArmoryProfileRecord(syntheticPriestUrl, "en-gb", priest.id, priest, lastSuccessfulImportMs = 1_796_560_000_000L))
            store.saveCampfireSync(shamanKey, CampfireSync(gear = shaman, lines = listOf("First snapshot saved"), checked = 1_796_560_000_000L, gearObserved = 1_796_560_000_000L))
            store.saveCampfireSync(priestKey, CampfireSync(gear = priest, lines = listOf("First snapshot saved"), checked = 1_796_560_000_000L, gearObserved = 1_796_560_000_000L))

            var nowMs = 1_796_560_120_000L
            val shamanDeferred = CompletableDeferred<Result<ArmoryHttpResponse>>()

            val repo = MultiClassFakeRepo(characters = listOf(shaman, priest), activeId = shaman.id)
            val vm = MaruViewModel(
                repository = repo,
                marketClient = SaddlebagAndNewsClient(ioDispatcher = dispatcher),
                currentUserId = "local",
                personalStore = store,
                armoryLinkClient = ForeverArmoryLinkClient(clockMillis = { nowMs }, ioDispatcher = dispatcher) { parsed ->
                    if (parsed.characterSlug == "drug-freeyth") {
                        shamanDeferred.await()
                    } else {
                        Result.success(
                            ArmoryHttpResponse(200, buildArmoryHtml("Testpriest", "Fixture", "PRIEST", "", 46, 10041, "Dreamweave Circlet", 10, 12, 21, 0, nowMs))
                        )
                    }
                },
                clockMillis = { nowMs },
                autoFetchOnInit = false,
                marketLoader = { region, ruleset, _, _ ->
                    MarketFetchBundle(
                        region = region,
                        ruleset = ruleset,
                        items = emptyMap(),
                        sourceSummary = "Live AH",
                        lastSyncedEpochMs = nowMs,
                        isLiveApi = true,
                        diagnostics = MarketRefreshDiagnostics(
                            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
                            region = region,
                            ruleset = ruleset,
                            playerSummary = "Live AH",
                            technicalDetails = "test",
                            endpointLabel = "test",
                            usableQuoteCount = 0,
                            attemptedAtEpochMs = nowMs
                        )
                    )
                }
            )
            val job = backgroundScope.launch { vm.uiState.collect() }
            runCurrent()

            // Start Shaman refresh (suspends on shamanDeferred)
            vm.syncAndCompare()
            runCurrent()
            assertEquals(shamanKey, vm.uiState.value.syncKey)

            // Switch to synthetic Priest while Shaman refresh is still in flight
            vm.selectCharacter(priest.id)
            runCurrent()
            assertEquals(priest.id, vm.uiState.value.activeCharacter?.id)
            assertEquals(syntheticPriestUrl, vm.uiState.value.savedArmoryProfile?.armoryUrl)
            assertNull("Priest must not show Shaman's spinner", vm.uiState.value.syncKey)

            // Now complete Shaman's deferred refresh with level 52 -> 53
            shamanDeferred.complete(
                Result.success(
                    ArmoryHttpResponse(200, buildArmoryHtml("Drug", "Freeyth", "SHAMAN", "Enhancement", 53, 10033, "Red Mageweave Headband", 14, 0, 0, 0, nowMs))
                )
            )
            runCurrent()

            // Verify Priest screen and saved record stayed 100% Priest
            assertEquals(priest.id, vm.uiState.value.activeCharacter?.id)
            assertEquals("First snapshot saved", vm.uiState.value.sessionSummary?.lines?.first())
            assertEquals(46, store.state.value.armoryProfileFor(priest)?.cachedCharacter?.level)

            // Verify Shaman's saved record completed cleanly in the background
            assertEquals("Level 52 → 53", store.state.value.syncs[shamanKey]?.lines?.first())
            assertEquals(53, store.state.value.armoryProfileFor(shaman)?.cachedCharacter?.level)

            // Monotonicity: an older timestamped observation must NOT overwrite Shaman's newer level-53 state
            store.saveArmoryProfile(
                SavedArmoryProfileRecord(shamanUrl, "de-de", shaman.id, shaman.copy(level = 51), lastSuccessfulImportMs = 1_796_550_000_000L)
            )
            assertEquals(53, store.state.value.armoryProfileFor(shaman)?.cachedCharacter?.level)
            store.saveCampfireSync(
                shamanKey,
                CampfireSync(gear = shaman, lines = listOf("Stale summary"), checked = 1_796_550_000_000L)
            )
            assertEquals("Level 52 → 53", store.state.value.syncs[shamanKey]?.lines?.first())

            job.cancel()

            // Offline restart: reload SharedPreferencesPersonalStore with zero network
            val reopenedStore = SharedPreferencesPersonalStore(ctx, prefsName)
            assertEquals(53, reopenedStore.state.value.armoryProfileFor(shaman)?.cachedCharacter?.level)
            assertEquals("Level 52 → 53", reopenedStore.state.value.syncs[shamanKey]?.lines?.first())
            assertEquals(46, reopenedStore.state.value.armoryProfileFor(priest)?.cachedCharacter?.level)
            assertEquals("First snapshot saved", reopenedStore.state.value.syncs[priestKey]?.lines?.first())
        } finally {
            Dispatchers.resetMain()
        }
    }

    // =========================================================================
    // 5. Temporary riding/utility gear swaps (Carrot on a Stick) suppression
    // =========================================================================

    @Test
    fun utilityGearSwapToCarrotOnAStickSuppressesCampfireAndSketchbookWhilePreservingScanHistory() {
        val nowMs = 1_796_600_000_000L
        val jewel = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 19949,
            name = "Jewel of the Guard Captain",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(stamina = 10.0)
        )
        val carrot = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 11122,
            name = "Carrot on a Stick",
            itemLevel = 45,
            rarity = ItemRarity.UNCOMMON
        )
        val carrotNameFallback = carrot.copy(itemId = 0, name = "  carrot  on A stick ")
        val priorHero = shamanHero(level = 58, equipped = listOf(jewel))
        val carrotHero = shamanHero(level = 58, equipped = listOf(carrot))
        val fallbackHero = shamanHero(level = 58, equipped = listOf(carrotNameFallback))
        val key = CampfireMemory.key(priorHero)

        val baselineRec = SavedArmoryProfileRecord(shamanUrl, "de-de", priorHero.id, priorHero, lastSuccessfulImportMs = nowMs - 3_600_000L)
        val carrotRec = SavedArmoryProfileRecord(shamanUrl, "de-de", carrotHero.id, carrotHero, lastSuccessfulImportMs = nowMs)
        val observedMap = emptyMap<String, CampfireMemory>().observe(baselineRec).observe(carrotRec)
        val memory = observedMap.getValue(key)

        // Underlying scan history retains Carrot on a Stick and the raw diff without mutation
        assertEquals("Underlying scan latest item must retain Carrot on a Stick", 11122, memory.latest.equippedItems.single().itemId)
        assertEquals("Raw resolvedChanges retains structural diff for history", 1, memory.resolvedChanges().size)

        // Highlight / event layer suppresses both verified ID and normalized-name fallback
        assertTrue("mentionWorthyGearChanges must suppress Carrot on a Stick swap", memory.mentionWorthyGearChanges().isEmpty())
        assertTrue("evaluateMentionWorthyChanges must suppress Carrot on a Stick swap", memory.evaluateMentionWorthyChanges(SimConfig()).isEmpty())
        val fallbackMem = CampfireMemory(latest = fallbackHero, previous = priorHero, observed = nowMs)
        assertTrue("Name fallback must suppress Carrot on a Stick when itemId is missing", fallbackMem.mentionWorthyGearChanges().isEmpty())

        val (sketchMems, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memory,
            config = SimConfig(),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = carrotRec,
            marketItems = emptyMap()
        )
        assertTrue("Sketchbook GEAR_CHANGE must not be created for Carrot on a Stick", sketchMems.isEmpty())

        // Even if unfiltered perItemEvaluations or a legacy gear CampfireSync is passed, evaluateArrival must not surface "That one's new."
        val unfilteredEvals = memory.evaluateEachChange(SimConfig(), CharacterPlayIntent.AUTO, carrotRec)
        val legacyCarrotSync = CampfireSync(
            gear = carrotHero,
            previousGear = priorHero,
            lines = listOf("Trinket 1 · Carrot on a Stick · score unavailable"),
            checked = nowMs,
            gearObserved = nowMs,
            hasNewResult = true,
            destinationKind = CampfireDestinationKind.VIEW_GEAR,
            destinationSlot = GearSlot.TRINKET1
        )
        val arrival = HearthCompanion.evaluateArrival(
            activeHero = carrotHero,
            gearMemory = memory,
            summary = legacyCarrotSync,
            baseline = CharacterHearthBaseline(key, carrotHero.id, nowMs - 3_600_000L, 58, 58),
            perItemEvaluations = unfilteredEvals,
            levelGain = null,
            recentMemories = emptyList(),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = nowMs - 3_600_000L,
            nowMs = nowMs + 60_000L
        )
        assertNotEquals("Campfire must not show CONFIRMED_GEAR ('That one's new.') for Carrot on a Stick", HearthArrivalKind.CONFIRMED_GEAR, arrival.kind)
        assertEquals(HearthArrivalKind.QUIET_SLEEP, arrival.kind)
        assertEquals("Suppressed utility swap must not trigger or hold active awake window", HearthDogPose.QUIET_SLEEP, arrival.dogPose)
    }

    @Test
    fun utilityGearSwapOffCarrotOnAStickToRegularTrinketIsSuppressedWhileCoOccurringRealUpgradeRemains() {
        val nowMs = 1_796_700_000_000L
        val carrot = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 11122,
            name = "Carrot on a Stick",
            itemLevel = 45,
            rarity = ItemRarity.UNCOMMON
        )
        val jewel = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 19949,
            name = "Jewel of the Guard Captain",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(stamina = 10.0, spellPower = 11.0)
        )
        val oldHead = EquippedSlotItem(
            slot = GearSlot.HEAD,
            itemId = 10033,
            name = "Red Mageweave Headband",
            itemLevel = 48,
            rarity = ItemRarity.UNCOMMON,
            stats = CharacterStats(intellect = 14.0, stamina = 8.0)
        )
        val newHead = EquippedSlotItem(
            slot = GearSlot.HEAD,
            itemId = 13102,
            name = "Cassandra's Grace",
            itemLevel = 47,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 8.0, spirit = 16.0, healingPower = 35.0)
        )

        val carrotHero = shamanHero(level = 58, equipped = listOf(carrot, oldHead))
        val backToJewelHero = shamanHero(level = 58, equipped = listOf(jewel, oldHead))
        val memoryBack = CampfireMemory(latest = backToJewelHero, previous = carrotHero, observed = nowMs)

        // Swapping back off Carrot on a Stick -> Jewel of the Guard Captain is suppressed
        assertTrue("mentionWorthyGearChanges must suppress swapping back off Carrot on a Stick", memoryBack.mentionWorthyGearChanges().isEmpty())
        val (backMems, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memoryBack,
            config = SimConfig(),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertTrue("Sketchbook GEAR_CHANGE must be suppressed when swapping back from Carrot on a Stick", backMems.isEmpty())

        val arrivalBack = HearthCompanion.evaluateArrival(
            activeHero = backToJewelHero,
            gearMemory = memoryBack,
            summary = null,
            baseline = CharacterHearthBaseline(CampfireMemory.key(backToJewelHero), backToJewelHero.id, nowMs - 3_600_000L, 58, 58),
            perItemEvaluations = memoryBack.evaluateEachChange(SimConfig(), CharacterPlayIntent.AUTO, null),
            levelGain = null,
            recentMemories = emptyList(),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = nowMs - 3_600_000L,
            nowMs = nowMs + 60_000L
        )
        assertNotEquals("Swapping off Carrot on a Stick must not trigger 'That one's new.'", HearthArrivalKind.CONFIRMED_GEAR, arrivalBack.kind)

        // If a real armor upgrade happens in the same sync as swapping off Carrot, only the real upgrade surfaces
        val mixedHero = shamanHero(level = 58, equipped = listOf(jewel, newHead))
        val mixedMemory = CampfireMemory(latest = mixedHero, previous = carrotHero, observed = nowMs + 10_000L)
        val mentionWorthy = mixedMemory.mentionWorthyGearChanges()
        assertEquals("Only the non-utility slot swap should remain mention-worthy", listOf(newHead.itemId), mentionWorthy.map { it.incoming.itemId })

        val mixedArrival = HearthCompanion.evaluateArrival(
            activeHero = mixedHero,
            gearMemory = mixedMemory,
            summary = null,
            baseline = CharacterHearthBaseline(CampfireMemory.key(mixedHero), mixedHero.id, nowMs - 3_600_000L, 58, 58),
            perItemEvaluations = mixedMemory.evaluateMentionWorthyChanges(SimConfig(), CharacterPlayIntent.AUTO, null),
            levelGain = null,
            recentMemories = emptyList(),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = nowMs - 3_600_000L,
            nowMs = nowMs + 70_000L
        )
        assertEquals(HearthArrivalKind.CONFIRMED_GEAR, mixedArrival.kind)
        assertEquals("That one's new.", mixedArrival.headline)
        assertEquals(newHead.itemId, mixedArrival.gearChange?.incoming?.itemId)
    }

    @Test
    fun regularCombatTrinketReplacementStillTriggersCampfireAndSketchbookHighlight() {
        val nowMs = 1_796_800_000_000L
        val jewel = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 19949,
            name = "Jewel of the Guard Captain",
            itemLevel = 55,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(stamina = 10.0)
        )
        val breadth = EquippedSlotItem(
            slot = GearSlot.TRINKET1,
            itemId = 13965,
            name = "Blackhand's Breadth",
            itemLevel = 63,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(critPct = 2.0)
        )
        val beforeHero = shamanHero(level = 60, equipped = listOf(jewel))
        val afterHero = shamanHero(level = 60, equipped = listOf(breadth))
        val memory = CampfireMemory(latest = afterHero, previous = beforeHero, observed = nowMs)

        val mentionWorthy = memory.mentionWorthyGearChanges()
        assertEquals("Regular combat trinket swap must remain mention-worthy", 1, mentionWorthy.size)
        assertEquals(breadth.itemId, mentionWorthy.single().incoming.itemId)
        assertEquals(jewel.itemId, mentionWorthy.single().outgoing?.itemId)

        val (mems, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = memory,
            config = SimConfig(),
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertEquals("Regular combat trinket swap must still record Sketchbook GEAR_CHANGE", 1, mems.size)

        val evals = memory.evaluateMentionWorthyChanges(SimConfig(), CharacterPlayIntent.AUTO, null)
        val arrival = HearthCompanion.evaluateArrival(
            activeHero = afterHero,
            gearMemory = memory,
            summary = null,
            baseline = CharacterHearthBaseline(CampfireMemory.key(afterHero), afterHero.id, nowMs - 3_600_000L, 60, 60),
            perItemEvaluations = evals,
            levelGain = null,
            recentMemories = mems,
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = emptySet(),
            marketItems = emptyMap(),
            lastAppOpenEpochMs = nowMs - 3_600_000L,
            nowMs = nowMs + 60_000L
        )
        assertEquals(HearthArrivalKind.CONFIRMED_GEAR, arrival.kind)
        assertEquals("That one's new.", arrival.headline)
        assertTrue(
            "Detail must describe replacing Jewel of the Guard Captain with Blackhand's Breadth, got: ${arrival.detail}",
            arrival.detail?.contains("Drug replaced Jewel of the Guard Captain with Blackhand's Breadth") == true
        )
    }

    private fun buildArmoryHtml(
        name: String,
        surname: String,
        classEnum: String,
        specName: String,
        level: Int,
        headItemId: Int,
        headName: String,
        intellect: Int,
        spirit: Int,
        spellPower: Int,
        attackPower: Int,
        epochMs: Long,
        agility: Int = 0
    ): String {
        val specsJson = if (specName.isBlank()) "[]" else """[{"id":"${specName.lowercase()}","name":"$specName","spentPoints":26}]"""
        val statsEntries = buildList {
            if (intellect > 0) add("""{"type":{"type":"INTELLECT"},"value":$intellect}""")
            if (spirit > 0) add("""{"type":{"type":"SPIRIT"},"value":$spirit}""")
            if (spellPower > 0) add("""{"type":{"type":"SPELL_POWER"},"value":$spellPower}""")
            if (attackPower > 0) add("""{"type":{"type":"ATTACK_POWER"},"value":$attackPower}""")
            if (agility > 0) add("""{"type":{"type":"AGILITY"},"value":$agility}""")
        }.joinToString(",")
        return """
            <html><body>
            <script id="character-profile-mount-initial-state">
            var characterProfileInitialState = {
              "character": {
                "name": "$name",
                "surname": "$surname",
                "level": $level,
                "class": {"enum": "$classEnum", "id": 7, "name": "$classEnum", "slug": "${classEnum.lowercase()}"},
                "race": {"enum": "ORC", "name": "Orc"},
                "faction": {"enum": "HORDE", "name": "Horde"},
                "region": "eu",
                "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
                "lastUpdatedTimestamp": {"epoch": $epochMs},
                "specs": $specsJson,
                "gear": {
                  "head": {
                    "id": $headItemId,
                    "slot": {"type": "HEAD"},
                    "quality": {"type": "RARE"},
                    "name": "$headName",
                    "stats": [$statsEntries]
                  }
                }
              }
            };
            </script>
            </body></html>
        """.trimIndent()
    }
}

private class MultiClassFakeRepo(
    characters: List<ForeverCharacter>,
    activeId: String?
) : MaruRepository {
    private val prefs = MutableStateFlow<UserPreferences?>(
        UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
    )
    private val chars = MutableStateFlow(characters)
    private val sims = MutableStateFlow<List<SimProfileDoc>>(emptyList())

    override fun observePreferences(userId: String): Flow<UserPreferences?> = prefs
    override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = chars
    override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = sims
    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        prefs.value = UserPreferences("local", "local", region.code, ruleset.apiName, faction.name, activeCharacterId)
        return Result.success(Unit)
    }

    override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
        chars.value = chars.value.filterNot { it.id == character.id } + character
        return Result.success(character.id)
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        chars.value = chars.value.filterNot { it.id == characterId }
        return Result.success(Unit)
    }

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
