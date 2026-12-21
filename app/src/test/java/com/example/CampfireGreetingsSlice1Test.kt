package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryHttpResponse
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.MaruGreetingCatalog
import com.example.data.MaruGreetingContext
import com.example.data.MaruGreetingSelector
import com.example.data.MaruGreetingTrigger
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SyncSourceOutcome
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.CampfirePinnedGreeting
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.CampfireScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CampfireGreetingsSlice1Test {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val baseEpochMs = 1_760_000_000_000L // Fixed clock anchor
    private val hourMs = 3_600_000L
    private val dayMs = 24L * hourMs

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun drugHero(): ForeverCharacter = ForeverCharacter(
        id = "hero_drug",
        name = "Drug",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 42,
        averageItemLevel = 38,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 10758,
                name = "X'caliboar",
                itemLevel = 39,
                rarity = ItemRarity.RARE
            )
        )
    )

    private fun witaHero(): ForeverCharacter = ForeverCharacter(
        id = "hero_wita",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 27,
        averageItemLevel = 26,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 4368,
                name = "Flying Tiger Goggles",
                itemLevel = 20,
                rarity = ItemRarity.UNCOMMON
            ),
            EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 5246,
                name = "Excavation Rod",
                itemLevel = 26,
                rarity = ItemRarity.UNCOMMON
            )
        )
    )

    private fun buildWitaArmoryHtml(epochMs: Long): String = """
        <html><body>
        <script id="character-profile-mount-initial-state">
        var characterProfileInitialState = {
          "character": {
            "name": "Wita",
            "surname": "",
            "level": 27,
            "class": {"enum": "PRIEST", "id": 5, "name": "Priest", "slug": "priest"},
            "race": {"enum": "UNDEAD", "name": "Undead"},
            "faction": {"enum": "HORDE", "name": "Horde"},
            "region": "eu",
            "ruleset": {"name": "Normal", "rulesetId": 2, "slug": "normal"},
            "lastUpdatedTimestamp": {"epoch": $epochMs},
            "specs": [{"id": "shadow", "name": "Shadow", "spentPoints": 18}],
            "gear": {
              "head": {
                "id": 4368,
                "slot": {"type": "HEAD"},
                "quality": {"type": "UNCOMMON"},
                "name": "Flying Tiger Goggles",
                "stats": [{"type": {"type": "STAMINA"}, "value": 4}]
              },
              "ranged": {
                "id": 5246,
                "slot": {"type": "RANGED"},
                "quality": {"type": "UNCOMMON"},
                "name": "Excavation Rod",
                "stats": []
              }
            }
          }
        };
        </script>
        </body></html>
    """.trimIndent()

    @Test
    fun catalog_hasTwentyAmbientLinesAcrossTwelveDistinctIdeas_andThirteenUnchangedSyncLines() {
        val ambient = MaruGreetingCatalog.ambientLines
        assertEquals(20, ambient.size)
        assertEquals(20, ambient.map { it.id }.toSet().size)
        assertEquals(20, ambient.map { it.text }.toSet().size)
        val ambientIdeas = ambient.map { it.ideaGroup }.toSet()
        assertTrue("Expected at least 10 genuinely distinct ambient ideas, got ${ambientIdeas.size}", ambientIdeas.size >= 10)
        assertEquals(12, ambientIdeas.size)

        val unchanged = MaruGreetingCatalog.unchangedSyncLines
        assertEquals(13, unchanged.size)
        assertEquals(13, unchanged.map { it.id }.toSet().size)
        assertEquals(13, unchanged.map { it.text }.toSet().size)
        assertEquals(10, unchanged.map { it.ideaGroup }.toSet().size)

        val armoryUnchanged = unchanged.filterNot { it.id.startsWith("sync.lua.") }
        assertEquals(8, armoryUnchanged.size)
        assertEquals(5, armoryUnchanged.map { it.ideaGroup }.toSet().size)

        val luaUnchanged = unchanged.filter { it.id.startsWith("sync.lua.") }
        assertEquals(5, luaUnchanged.size)
        assertEquals(5, luaUnchanged.map { it.ideaGroup }.toSet().size)
    }

    @Test
    fun sevenDay_fourteenOrdinaryQuietVisits_withAltSwitchAndRestart_hasNoExactRepeats_distinctConsecutiveIdeas_andPersistsMemory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("maru_slice1_seven_day_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val drug = drugHero()
        val wita = witaHero()
        var store = SharedPreferencesPersonalStore(prefs)

        // Seed an earlier sync timestamp so we can prove ordinary app visits do NOT alter sync timestamps.
        val initialSyncTime = baseEpochMs - 6L * hourMs
        val drugKey = CampfireMemory.key(drug)
        store.saveCampfireSync(
            drugKey,
            CampfireSync(
                gear = drug,
                checked = initialSyncTime,
                gearObserved = initialSyncTime,
                marketTime = initialSyncTime,
                lines = listOf("No changes since last sync"),
                armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED
            )
        )

        val spokenLineIds = mutableListOf<String>()
        val spokenIdeas = mutableListOf<String>()
        var silenceCount = 0
        var consecutiveSilences = 0
        val transcript = mutableListOf<String>()

        // 7 days x 2 ordinary quiet visits/day = 14 visits
        // Days 1-3 (Visits 1-6): Drug | App restart before Day 4 Morning | Days 4-7 (Visits 7-14): Wita
        for (visitIndex in 0 until 14) {
            val day = (visitIndex / 2) + 1
            val isMorning = visitIndex % 2 == 0
            val slotLabel = if (isMorning) "AM" else "PM"
            val visitTimeMs = baseEpochMs + (day - 1) * dayMs + if (isMorning) 0L else 9L * hourMs

            var marker = ""
            if (visitIndex == 6) {
                // Simulate full app restart mid-week (Day 4 Morning) + switch from Drug to Wita
                val beforeRestart = store.state.value.maruGreetingHistory
                store = SharedPreferencesPersonalStore(prefs)
                val afterRestart = store.state.value.maruGreetingHistory
                assertEquals("Recent line IDs must survive app restart", beforeRestart.recentLineIds, afterRestart.recentLineIds)
                assertEquals("Recent idea groups must survive app restart", beforeRestart.recentIdeaGroups, afterRestart.recentIdeaGroups)
                assertEquals("Quiet visits since silence must survive app restart", beforeRestart.quietVisitsSinceSilence, afterRestart.quietVisitsSinceSilence)
                marker = " [APP RESTART + ALT SWITCH Drug -> Wita]"
            }

            val hero = if (visitIndex < 6) drug else wita
            store.markAppOpened(visitTimeMs)

            val memorySnapshot = store.state.value.maruGreetingHistory
            val selection = MaruGreetingSelector.selectQuietAmbient(
                MaruGreetingContext(
                    activeHero = hero,
                    armoryOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
                    hasExistingBaseline = true,
                    memory = memorySnapshot,
                    visitSeed = "${CampfireMemory.key(hero)}|visit|$visitTimeMs"
                )
            )

            // Record visibility on Campfire
            store.recordMaruGreeting(
                lineId = selection.lineId,
                ideaGroup = selection.ideaGroup,
                isSilence = selection.isSilence,
                epochMs = visitTimeMs,
                countsTowardAmbientSilence = true
            )

            if (selection.isSilence) {
                silenceCount += 1
                consecutiveSilences += 1
                assertTrue("Must never produce two silent visits back-to-back", consecutiveSilences <= 1)
                transcript += "Visit %02d | Day %d %s | %-4s | (silence / ear-lift pose)%s".format(
                    visitIndex + 1, day, slotLabel, hero.name, marker
                )
            } else {
                consecutiveSilences = 0
                val id = requireNotNull(selection.lineId)
                val idea = requireNotNull(selection.ideaGroup)
                val text = requireNotNull(selection.text)
                if (spokenIdeas.isNotEmpty()) {
                    assertNotEquals(
                        "Consecutive spoken visits must use different ideas (visit ${visitIndex + 1}: $idea vs ${spokenIdeas.last()})",
                        spokenIdeas.last(),
                        idea
                    )
                }
                spokenLineIds += id
                spokenIdeas += idea
                transcript += "Visit %02d | Day %d %s | %-4s | [%s] \"%s\"%s".format(
                    visitIndex + 1, day, slotLabel, hero.name, idea, text, marker
                )
            }
        }

        // Print the exact 14-visit transcript for human inspection
        println("=== SLICE 1 SEVEN-DAY 14-VISIT TRANSCRIPT ===")
        transcript.forEach { println(it) }
        println("=== END TRANSCRIPT ===")

        // Assert zero exact repeats across all spoken visits
        assertEquals(
            "All spoken lines across 14 quiet visits over 7 days must have zero exact repeats",
            spokenLineIds.size,
            spokenLineIds.toSet().size
        )
        assertTrue("Expected at least 10 spoken visits in 14 visits", spokenLineIds.size >= 10)
        assertTrue("Expected at least 2 natural silent/ear-lift visits in 14 visits", silenceCount >= 2)

        // Ordinary app visits must remain strictly separate from sync timestamps
        val finalState = store.state.value
        assertEquals(initialSyncTime, finalState.syncs[drugKey]?.checked)
        assertEquals(initialSyncTime, finalState.syncs[drugKey]?.gearObserved)
        assertEquals(initialSyncTime, finalState.syncs[drugKey]?.marketTime)
        assertTrue(
            "lastAppOpenEpochMs should advance independently of sync timestamps",
            (finalState.lastAppOpenEpochMs ?: 0L) > initialSyncTime + 6L * dayMs
        )
        assertTrue("Quiet visits must not consume or add acknowledgedArrivalKeys", finalState.acknowledgedArrivalKeys.isEmpty())
        assertNull("Quiet visits must not alter lastSeenGuildEventKey", finalState.lastSeenGuildEventKey)
        assertTrue("Quiet visits must not create Sketchbook memories", finalState.sketchbookMemories.isEmpty())
    }

    @Test
    fun unchangedWandSync_vsFailedArmorySync_onlyVerifiedUnchangedProducesWandRemark_andDeliberateSyncReplacesOnce() = runTest(testDispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("maru_slice1_wand_sync_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()

        val wita = witaHero()
        val witaKey = CampfireMemory.key(wita)
        val witaUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita")
        var nowMs = baseEpochMs
        var armoryResult: Result<ArmoryHttpResponse> = Result.failure(RuntimeException("Armory offline"))

        val store = SharedPreferencesPersonalStore(prefs)
        // Existing baseline for Wita so a subsequent unchanged sync is a genuine comparison
        store.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = witaUrl,
                locale = "en-us",
                characterId = wita.id,
                cachedCharacter = wita,
                lastSuccessfulImportMs = nowMs - 2L * hourMs
            )
        )
        store.saveCharacterHearthBaseline(
            CharacterHearthBaseline(
                characterKey = witaKey,
                characterId = wita.id,
                firstSeenEpochMs = nowMs - 2L * dayMs,
                firstSeenLevel = wita.level,
                lastObservedLevel = wita.level
            )
        )
        store.saveCampfireSync(
            witaKey,
            CampfireSync(
                gear = wita,
                checked = nowMs - 2L * hourMs,
                gearObserved = nowMs - 2L * hourMs,
                lines = listOf("Baseline saved · Lv 27 Wita"),
                armoryOutcome = SyncSourceOutcome.BASELINE_SAVED
            )
        )

        val repo = Slice1FakeRepo(characters = listOf(wita), activeId = wita.id)
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(ioDispatcher = testDispatcher),
            currentUserId = "local",
            personalStore = store,
            armoryLinkClient = ForeverArmoryLinkClient(
                clockMillis = { nowMs },
                ioDispatcher = testDispatcher
            ) { armoryResult },
            clockMillis = { nowMs },
            autoFetchOnInit = false
        )
        val collectorJob = backgroundScope.launch { vm.uiState.collect() }
        runCurrent()

        // 1. Failed Armory sync: MUST NOT emit deliberate quiet sync token or produce wand remark
        nowMs += 10L * 60_000L
        vm.syncAndCompare()
        runCurrent()

        val failedSummary = vm.uiState.value.sessionSummary
        assertNotNull(failedSummary)
        assertEquals(SyncSourceOutcome.FAILED, failedSummary!!.armoryOutcome)
        assertNull("Failed Armory sync must never emit a quiet-sync replacement token", vm.uiState.value.deliberateQuietSyncToken)
        assertNull(
            "Failed Armory sync must never produce an unchanged wand/gear remark",
            MaruGreetingSelector.selectUnchangedArmorySync(
                MaruGreetingContext(
                    activeHero = wita,
                    armoryOutcome = failedSummary.armoryOutcome,
                    hasExistingBaseline = true,
                    memory = vm.uiState.value.maruGreetingHistory,
                    visitSeed = "failed-check"
                )
            )
        )
        // Missing baseline also cannot claim unchanged gear
        assertNull(
            "Missing baseline must never produce an unchanged wand/gear remark",
            MaruGreetingSelector.selectUnchangedArmorySync(
                MaruGreetingContext(
                    activeHero = wita,
                    armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                    hasExistingBaseline = false,
                    memory = vm.uiState.value.maruGreetingHistory,
                    visitSeed = "missing-baseline"
                )
            )
        )

        // 2. Successful unchanged Armory sync with verified Excavation Rod wand
        nowMs += 10L * 60_000L
        armoryResult = Result.success(ArmoryHttpResponse(200, buildWitaArmoryHtml(nowMs)))
        vm.syncAndCompare()
        runCurrent()

        val okSummary = vm.uiState.value.sessionSummary
        assertNotNull(okSummary)
        assertEquals(SyncSourceOutcome.SUCCEEDED_UNCHANGED, okSummary!!.armoryOutcome)
        assertFalse(okSummary.hasNewResult)
        val syncToken = vm.uiState.value.deliberateQuietSyncToken
        assertNotNull("Verified unchanged Armory sync should emit a one-shot quiet-sync token", syncToken)

        val wandSelection = MaruGreetingSelector.selectUnchangedArmorySync(
            MaruGreetingContext(
                activeHero = wita,
                armoryOutcome = okSummary.armoryOutcome,
                hasExistingBaseline = true,
                memory = vm.uiState.value.maruGreetingHistory,
                visitSeed = "verified-wand-sync"
            )
        )
        assertNotNull(wandSelection)
        assertEquals("sync.wand.respectable", wandSelection!!.lineId)
        assertEquals("Same wand. Still respectable.", wandSelection.text)

        // 3. UI check: Campfire starts on ambient welcome, deliberate unchanged sync replaces it ONCE with the wand remark,
        //    and a second deliberate sync token in the same visit does NOT replace it again.
        var renderedState by mutableStateOf(
            MaruUiState(
                activeCharacter = wita,
                characters = listOf(wita),
                characterHearthBaselines = store.state.value.characterHearthBaselines,
                campfireMemory = CampfireMemory(wita, null, nowMs - 2L * hourMs, witaUrl),
                sessionSummary = failedSummary,
                maruGreetingHistory = store.state.value.maruGreetingHistory,
                lastAppOpenEpochMs = nowMs - hourMs,
                previousSessionOpenEpochMs = nowMs - hourMs
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    CampfireScreen(
                        uiState = renderedState,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onPinCampfireGreeting = { pin ->
                            renderedState = renderedState.copy(pinnedCampfireGreeting = pin)
                        },
                        onRecordMaruGreeting = { pin, ts ->
                            store.recordMaruGreeting(
                                lineId = pin.selection.lineId,
                                ideaGroup = pin.selection.ideaGroup,
                                isSilence = pin.selection.isSilence,
                                epochMs = ts,
                                countsTowardAmbientSilence = pin.selection.trigger == MaruGreetingTrigger.QUIET_AMBIENT
                            )
                        },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = nowMs
                    )
                }
            }
        }
        composeRule.waitForIdle()
        // Initial visit after failed Armory sync shows an ambient line (NOT the wand sync remark)
        composeRule.onNodeWithTag("campfire_quiet_greeting", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_header_sync_status", useUnmergedTree = true).assertIsDisplayed()
        assertFalse(
            "Failed Armory sync must not show wand remark",
            renderedState.pinnedCampfireGreeting?.selection?.lineId == "sync.wand.respectable"
        )

        // Deliberate unchanged wand sync arrives -> replaces ambient welcome ONCE with "Same wand. Still respectable."
        composeRule.runOnUiThread {
            renderedState = renderedState.copy(
                sessionSummary = okSummary,
                deliberateQuietSyncToken = syncToken,
                maruGreetingHistory = store.state.value.maruGreetingHistory
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Same wand. Still respectable.")

        // A second deliberate sync token in the SAME visit must NOT replace the already-replaced greeting a second time
        composeRule.runOnUiThread {
            renderedState = renderedState.copy(
                deliberateQuietSyncToken = "$witaKey|${nowMs + 30_000L}|99",
                maruGreetingHistory = store.state.value.maruGreetingHistory
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true)
            .assertTextEquals("Same wand. Still respectable.")

        collectorJob.cancel()
    }

    @Test
    fun pendingGuildLevelUp_takesPrecedenceOverAmbientGreeting_andIsNeverConsumed() {
        val drug = drugHero()
        val drugKey = CampfireMemory.key(drug)
        val guildSlug = "dahna-and-friends"
        val guildKey = GuildLedger.guildKey(WowRegion.EU, guildSlug)
        val guildProfile = SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "Dahna And Friends"
        )

        val snap1 = GuildSnapshot(
            guildKey = guildKey,
            slug = guildSlug,
            name = "Dahna And Friends",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 42, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("elorah-dahna", "Elorah Dahna", 20, WowClass.DRUID, 1, "Member")
            ),
            observedAtEpochMs = baseEpochMs - hourMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, guildSlug)
        )
        val snap2 = snap1.copy(
            members = listOf(
                GuildRosterMemberSnapshot("drug", "Drug", 42, WowClass.SHAMAN, 1, "Member"),
                GuildRosterMemberSnapshot("elorah-dahna", "Elorah Dahna", 21, WowClass.DRUID, 1, "Member")
            ),
            observedAtEpochMs = baseEpochMs
        )
        val guildRecord: FollowedGuildRecord = GuildLedger.recordSync(GuildLedger.recordSync(null, snap1), snap2)

        var recordedGreetings = 0
        val acknowledgedKeys = mutableListOf<String>()

        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            savedArmoryProfile = guildProfile,
            followedGuilds = listOf(guildRecord),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(
                    characterKey = drugKey,
                    characterId = drug.id,
                    firstSeenEpochMs = baseEpochMs - 2L * dayMs,
                    firstSeenLevel = drug.level,
                    lastObservedLevel = drug.level
                )
            ),
            campfireMemory = CampfireMemory(drug, null, baseEpochMs - hourMs, guildProfile.armoryUrl),
            lastAppOpenEpochMs = baseEpochMs - hourMs,
            previousSessionOpenEpochMs = baseEpochMs - hourMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = { acknowledgedKeys += it },
                        onRecordMaruGreeting = { _, _ -> recordedGreetings += 1 },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = baseEpochMs + 60_000L
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Before visiting Campfire with the guild moment, an ambient greeting on another hero
        //    (or recording quiet greetings) MUST NEVER consume Elorah's pending guild level-up.
        val pendingEvent = GuildLedger.latestGuildmateLevelUp(
            guild = guildRecord,
            nowMs = baseEpochMs + 60_000L,
            activeCharacterName = drug.name
        )
        assertNotNull(pendingEvent)
        val pendingKey = pendingEvent!!.arrivalKey
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("maru_slice1_guild_prec_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = SharedPreferencesPersonalStore(prefs)
        store.saveFollowedGuild(guildRecord)
        val witaAmbient = MaruGreetingSelector.selectQuietAmbient(
            MaruGreetingContext(activeHero = witaHero(), memory = store.state.value.maruGreetingHistory, visitSeed = "wita-quiet")
        )
        store.recordMaruGreeting(witaAmbient.lineId, witaAmbient.ideaGroup, witaAmbient.isSilence, baseEpochMs + 30_000L)
        assertFalse(
            "An ambient greeting must never consume a pending guildmate level-up",
            pendingKey in store.state.value.acknowledgedArrivalKeys
        )

        // 2. On Drug's Campfire where Elorah's level-up is pending, guild news takes precedence
        //    over ambient chatter and no ambient quiet greeting is displayed or recorded.
        composeRule.onNodeWithTag("campfire_guild_moment").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_moment_detail", useUnmergedTree = true)
            .assertTextEquals("Elorah Dahna · Lv 20 → 21")
        composeRule.onNodeWithTag("campfire_guild_moment_line", useUnmergedTree = true)
            .assertTextContains("Elorah reached Lv 21", substring = true)
        composeRule.onAllNodesWithTag("campfire_quiet_greeting", useUnmergedTree = true).assertCountEquals(0)
        assertEquals(0, recordedGreetings)
        // Existing guild acknowledgment behavior is preserved when the guild moment itself is shown
        assertEquals(listOf(pendingKey), acknowledgedKeys)
    }

    @Test
    fun quietVisit_pinsAcrossRecompositionAndTabSwitch_recordsOnceWhenVisible_andRendersPhonePreview() {
        val drug = drugHero()
        val drugKey = CampfireMemory.key(drug)
        val nowMs = baseEpochMs + 2L * hourMs

        var showCampfire by mutableStateOf(true)
        var recompositionNonce by mutableStateOf(0)
        var pinnedInVm by mutableStateOf<CampfirePinnedGreeting?>(null)
        val recordedKeys = mutableListOf<String>()

        fun currentState() = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            characterHearthBaselines = mapOf(
                drugKey to CharacterHearthBaseline(
                    characterKey = drugKey,
                    characterId = drug.id,
                    firstSeenEpochMs = baseEpochMs - 2L * dayMs,
                    firstSeenLevel = drug.level,
                    lastObservedLevel = drug.level
                )
            ),
            campfireMemory = CampfireMemory(drug, null, nowMs - 2L * hourMs, null),
            sessionSummary = CampfireSync(
                gear = drug,
                checked = nowMs - 2L * hourMs,
                gearObserved = nowMs - 2L * hourMs,
                lines = listOf("No changes since last sync"),
                armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED
            ),
            pinnedCampfireGreeting = pinnedInVm,
            lastAppOpenEpochMs = nowMs - hourMs,
            previousSessionOpenEpochMs = nowMs - hourMs,
            statusMessage = "tick-$recompositionNonce"
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    if (showCampfire) {
                        CampfireScreen(
                            uiState = currentState(),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            onPinCampfireGreeting = { pin -> pinnedInVm = pin },
                            onRecordMaruGreeting = { pin, _ ->
                                if (pin.recordKey !in recordedKeys) {
                                    recordedKeys += pin.recordKey
                                }
                            },
                            reducedMotionOverride = true,
                            isOfflineOverride = false,
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        val initialText = requireNotNull(pinnedInVm?.selection?.text)
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_header_sync_status", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_greeting", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true).assertTextEquals(initialText)
        assertEquals(1, recordedKeys.size)

        // Capture 360dp phone-width quiet-visit preview when -PcaptureRenders=true is passed
        capturePreviewPng("01_campfire_quiet_visit_360dp.png")

        // Trigger recomposition -> greeting stays pinned and does not double-record
        composeRule.runOnUiThread { recompositionNonce += 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true).assertTextEquals(initialText)
        assertEquals(1, recordedKeys.size)

        // Simulate switching tabs away from Campfire and returning -> greeting stays pinned and does not double-record
        composeRule.runOnUiThread { showCampfire = false }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { showCampfire = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_quiet_greeting_text", useUnmergedTree = true).assertTextEquals(initialText)
        assertEquals(1, recordedKeys.size)
    }

    @Test
    fun quietLuaSync_selectsGroundedLuaReaction_andPreservesFailedGuardrail() {
        val drug = drugHero()
        val missingBaseline = MaruGreetingSelector.selectUnchangedArmorySync(
            MaruGreetingContext(
                activeHero = drug,
                armoryOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
                luaOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                hasExistingLuaBaseline = false,
                hasSyncedSyndicator = true,
                syndicatorMoneyCopper = 123_456L,
                visitSeed = "lua-no-baseline"
            )
        )
        assertNull("Missing Lua baseline must not produce quiet Lua reaction", missingBaseline)

        val luaSelection = MaruGreetingSelector.selectUnchangedArmorySync(
            MaruGreetingContext(
                activeHero = drug,
                armoryOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
                luaOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                hasExistingLuaBaseline = true,
                hasSyncedSyndicator = true,
                syndicatorMoneyCopper = 123_456L,
                syndicatorMailItemCount = 0,
                hasSyncedTrainerSpells = true,
                visitSeed = "lua-purse-check"
            )
        )
        assertNotNull(luaSelection)
        assertEquals("sync.lua.syndicator_purse", luaSelection!!.lineId)
        assertTrue(luaSelection.text!!.contains("in the purse."))

        val wita = witaHero()
        val wandStillWinsFirst = MaruGreetingSelector.selectUnchangedArmorySync(
            MaruGreetingContext(
                activeHero = wita,
                armoryOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                hasExistingBaseline = true,
                luaOutcome = SyncSourceOutcome.SUCCEEDED_UNCHANGED,
                hasExistingLuaBaseline = true,
                hasSyncedSyndicator = true,
                syndicatorMoneyCopper = 123_456L,
                visitSeed = "wita-armory-and-lua"
            )
        )
        assertEquals("sync.wand.respectable", wandStillWinsFirst?.lineId)
    }

    private fun capturePreviewPng(fileName: String) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        val dir = File("build/campfire-greetings-renders").apply { mkdirs() }
        composeRule.runOnUiThread {
            val root: View = composeRule.activity.window.decorView.rootView
            val bitmap = Bitmap.createBitmap(
                root.width.coerceAtLeast(1),
                root.height.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            root.draw(Canvas(bitmap))
            FileOutputStream(File(dir, fileName)).use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
}

private class Slice1FakeRepo(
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
