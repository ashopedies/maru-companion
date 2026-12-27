package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.CharacterHearthBaseline
import com.example.data.HearthArrivalKind
import com.example.data.HearthCompanion
import com.example.data.HearthDogPose
import com.example.data.HearthKeepsakeCategory
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
@Config(qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HearthCompanionRedesignTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeRepo(
        initialChars: List<ForeverCharacter>,
        activeId: String? = initialChars.firstOrNull()?.id
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(initialChars)
        private val prefsFlow = MutableStateFlow<UserPreferences?>(
            UserPreferences("local", "local", "EU", "Normal", "HORDE", activeId)
        )

        override fun observePreferences(userId: String): Flow<UserPreferences?> = prefsFlow
        override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = charsFlow
        override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flowOf(emptyList())

        override suspend fun ensureOrUpdatePreferences(
            region: WowRegion,
            ruleset: WowRuleset,
            faction: WowFaction,
            activeCharacterId: String?
        ): Result<Unit> {
            prefsFlow.value = UserPreferences(
                "local",
                "local",
                region.code,
                ruleset.apiName,
                faction.name,
                activeCharacterId ?: prefsFlow.value?.activeCharacterId
            )
            return Result.success(Unit)
        }

        override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
            val id = character.id.ifBlank { "char_${charsFlow.value.size + 1}" }
            charsFlow.update { list -> list.filterNot { it.id == id } + character.copy(id = id) }
            return Result.success(id)
        }

        override suspend fun deleteCharacter(characterId: String): Result<Unit> {
            charsFlow.update { list -> list.filterNot { it.id == characterId } }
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

    private fun drugHero(level: Int = 52) = ForeverCharacter(
        id = "drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = level,
        averageItemLevel = 47,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 17705,
                name = "Thrash Blade",
                itemLevel = 50,
                rarity = ItemRarity.RARE,
                stats = CharacterStats(strength = 6.0, agility = 6.0, attackPower = 18.0, weaponDps = 35.8)
            )
        )
    )

    private fun witaHero(wand: EquippedSlotItem) = ForeverCharacter(
        id = "wita_pargur",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 24,
        averageItemLevel = 23,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(wand)
    )

    private val oldWand = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 11288,
        name = "Greater Magic Wand",
        itemLevel = 18,
        rarity = ItemRarity.UNCOMMON,
        stats = CharacterStats(weaponDps = 17.5)
    )

    private val midWand = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 5246,
        name = "Excavation Rod",
        itemLevel = 26,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(intellect = 4.0, spirit = 5.0, weaponDps = 27.9)
    )

    private val thirdWand = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 7001,
        name = "Gravestone Scepter",
        itemLevel = 34,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(intellect = 6.0, spirit = 6.0, spellPower = 7.0, weaponDps = 32.1)
    )

    private val sampleNowMs = 1_796_560_000_000L

    private fun captureUiPng(fileName: String) {
        composeRule.waitForIdle()
        if (!shouldCaptureRenders()) return
        var root: File? = File(System.getProperty("user.dir") ?: ".")
        while (root != null && !File(root, "settings.gradle.kts").exists()) {
            root = root.parentFile
        }
        val baseDir = root?.let { File(it, ".aistudio") }
            ?: File("/app/applet/.aistudio")
        val outDir = File(baseDir, "artifacts/brain/5bba8f1d-922e-455a-b6de-40ccd0a36fdc/renders")
        outDir.mkdirs()
        val decor: View = composeRule.activity.window.decorView
        val width = decor.width.coerceAtLeast(1)
        val height = decor.height.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        decor.draw(canvas)
        FileOutputStream(File(outDir, fileName)).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
    }

    @Test
    fun quiet_visit_sleeping_to_peek_to_sleeping_is_caption_free_never_queues_and_renders_360dp() {
        val drug = drugHero()
        val charKey = CampfireMemory.key(drug)
        val quietState = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = mapOf(
                charKey to CharacterHearthBaseline(
                    characterKey = charKey,
                    characterId = drug.id,
                    firstSeenEpochMs = sampleNowMs - 86_400_000L,
                    firstSeenLevel = 52,
                    lastObservedLevel = 52
                )
            )
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                        CampfireScreen(
                            uiState = quietState,
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = sampleNowMs
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru curled asleep by the hearth")
            )
            // Strictly caption-free quiet sleep
            composeRule.onNodeWithText("Oh, it's you", substring = true, useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithText("Ear flick", substring = true, useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("campfire_arrival_greeting", useUnmergedTree = true).assertDoesNotExist()
            captureUiPng("01_hearth_quiet_sleeping_360dp.png")

            // Tap sleeping Maru -> triggers ~1.6s sleepy blink/peek reaction WITHOUT waking Maru or showing captions
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru peeking sleepily from the hearth rug")
            )
            composeRule.onNodeWithText("Oh, it's you", substring = true, useUnmergedTree = true).assertDoesNotExist()

            // Rapid second tap during sleepy peek must not queue or wake; settles cleanly back into Quiet Sleep after ~1.6s
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(1_760L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru curled asleep by the hearth")
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun alchemy_300_first_sight_records_honest_baseline_while_299_to_300_earns_confirmed_mastery_keepsake() = runTest(testDispatcher) {
        val drug = drugHero()
        val store = InMemoryPersonalStore()
        val repo = FakeRepo(listOf(drug), drug.id)
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store,
            clockMillis = { sampleNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val job = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        advanceUntilIdle()

        // Case A: First sight at Alchemy 300 -> honest baseline keepsake, zero celebration greeting
        vm.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = emptySet(),
            ownedMaterials = emptyMap()
        )
        advanceUntilIdle()

        val afterBaseline = vm.uiState.value
        val alchemyKeepsake = afterBaseline.hearthKeepsakes.values.single { it.kind == HearthKeepsakeKind.PROF_ALCHEMY_300 }
        assertTrue(alchemyKeepsake.isBaselineSighting)
        assertTrue(
            "Expected honest first-seen story, got: ${alchemyKeepsake.story}",
            alchemyKeepsake.story.contains("Maru first saw Drug Freeyth at Alchemy 300")
        )
        assertFalse(afterBaseline.sketchbookMemories.any { it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE })
        // Level 52 character also unlocks baseline Level 20 & Level 40 keepsakes, never Level 60
        assertTrue(afterBaseline.hearthKeepsakes.values.any { it.kind == HearthKeepsakeKind.LEVEL_20_SATCHEL && it.isBaselineSighting })
        assertTrue(afterBaseline.hearthKeepsakes.values.any { it.kind == HearthKeepsakeKind.LEVEL_40_BRIDLE && it.isBaselineSighting })
        assertFalse(afterBaseline.hearthKeepsakes.values.any { it.kind == HearthKeepsakeKind.LEVEL_60_CREST })

        val quietAfterBaseline = HearthCompanion.evaluateArrival(
            activeHero = drug,
            gearMemory = null,
            summary = null,
            baseline = afterBaseline.characterHearthBaselines[CampfireMemory.key(drug)],
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = afterBaseline.sketchbookMemories,
            keepsakes = afterBaseline.hearthKeepsakes.values.toList(),
            acknowledgedArrivalKeys = afterBaseline.acknowledgedArrivalKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = sampleNowMs,
            nowMs = sampleNowMs
        )
        assertEquals(HearthArrivalKind.QUIET_SLEEP, quietAfterBaseline.kind)
        assertEquals(HearthDogPose.QUIET_SLEEP, quietAfterBaseline.dogPose)

        // Case B: Drug B starts at 299 (below 300 -> zero Alchemy keepsake) then crosses to 300 -> confirmed mastery keepsake + greeting
        val storeCross = InMemoryPersonalStore()
        val repoCross = FakeRepo(listOf(drug), drug.id)
        val vmCross = MaruViewModel(
            repository = repoCross,
            marketClient = SaddlebagAndNewsClient(),
            personalStore = storeCross,
            clockMillis = { sampleNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val jobCross = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vmCross.uiState.collect {} }
        advanceUntilIdle()

        vmCross.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 299)),
            knownRecipeIds = emptySet(),
            ownedMaterials = emptyMap()
        )
        advanceUntilIdle()
        assertFalse(vmCross.uiState.value.hearthKeepsakes.values.any { it.kind == HearthKeepsakeKind.PROF_ALCHEMY_300 })

        vmCross.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = emptySet(),
            ownedMaterials = emptyMap()
        )
        advanceUntilIdle()

        val crossingState = vmCross.uiState.value
        val crossingKs = crossingState.hearthKeepsakes.values.single { it.kind == HearthKeepsakeKind.PROF_ALCHEMY_300 }
        assertFalse(crossingKs.isBaselineSighting)
        assertTrue(crossingKs.story.contains("mastered Alchemy 300/300"))
        assertTrue(crossingState.sketchbookMemories.any { it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE && it.isMilestoneCrossing })

        val milestoneArrival = HearthCompanion.evaluateArrival(
            activeHero = drug,
            gearMemory = null,
            summary = null,
            baseline = crossingState.characterHearthBaselines[CampfireMemory.key(drug)],
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = crossingState.sketchbookMemories,
            keepsakes = crossingState.hearthKeepsakes.values.toList(),
            acknowledgedArrivalKeys = crossingState.acknowledgedArrivalKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = sampleNowMs,
            nowMs = sampleNowMs
        )
        assertEquals(HearthArrivalKind.PROFESSION_MILESTONE, milestoneArrival.kind)
        assertNotNull(milestoneArrival.keepsakeEarned)
        assertEquals(HearthKeepsakeKind.PROF_ALCHEMY_300, milestoneArrival.keepsakeEarned?.kind)

        // Render Visit 4: Drug Freeyth with confirmed Alchemy 300 keepsake greeting
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = crossingState,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = vmCross::acknowledgeHearthArrival,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }
        composeRule.onNodeWithTag("campfire_arrival_greeting").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_arrival_keepsake_pill").assertIsDisplayed()
        composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)
        captureUiPng("04_hearth_drug_alchemy_keepsake_360dp.png")

        job.cancel()
        jobCross.cancel()
    }

    @Test
    fun wita_wand_sketchbook_entry_is_immutable_after_subsequent_wand_upgrades() {
        val witaOld = witaHero(oldWand)
        val witaMid = witaHero(midWand)
        val firstMemory = CampfireMemory(
            latest = witaMid,
            previous = witaOld,
            observed = sampleNowMs - 7 * 86_400_000L
        )
        val (firstSketches, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = firstMemory,
            config = SimConfig(leveling = true),
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )
        val wandSketch = firstSketches.single { it.kind == SketchbookMemoryKind.GEAR_CHANGE }
        assertEquals("Greater Magic Wand", wandSketch.outgoingItem?.name)
        assertEquals("Excavation Rod", wandSketch.incomingItem?.name)

        // Later, Wita equips a 3rd wand (Gravestone Scepter)
        val witaThird = witaHero(thirdWand)
        val secondMemory = CampfireMemory(
            latest = witaThird,
            previous = witaMid,
            observed = sampleNowMs
        )
        val (laterSketches, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = secondMemory,
            config = SimConfig(leveling = true),
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )

        val charKey = CampfireMemory.key(witaThird)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = witaThird,
                            characters = listOf(witaThird),
                            region = WowRegion.EU,
                            ruleset = WowRuleset.Normal,
                            faction = WowFaction.HORDE,
                            sessionSummary = CampfireSync(
                                gear = witaMid,
                                previousGear = witaOld,
                                checked = sampleNowMs,
                                gearObserved = sampleNowMs,
                                hasNewResult = true
                            ),
                            campfireMemory = firstMemory,
                            characterHearthBaselines = mapOf(
                                charKey to CharacterHearthBaseline(charKey, witaThird.id, sampleNowMs - 7 * 86_400_000L, 24, 24)
                            ),
                            sketchbookMemories = laterSketches + firstSketches
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        // Capture Visit 3 (Wita wand upgrade greeting at 360dp)
        composeRule.onNodeWithTag("campfire_arrival_greeting").assertIsDisplayed()
        composeRule.onNodeWithText("That one's new.").assertIsDisplayed()
        captureUiPng("03_hearth_wita_gear_upgrade_360dp.png")

        // Open Sketchbook -> switch to Pages (newest-first list) and tap the earlier wand sketch directly
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performScrollTo().performClick()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_pages").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("page_${wandSketch.id}")
        composeRule.onNodeWithTag("sketchbook_memory_${wandSketch.id}").performClick()

        // Verify exact historical items & score delta (NOT Gravestone Scepter!)
        composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodes(hasText("Excavation Rod", substring = true), useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onAllNodes(hasText("Greater Magic Wand", substring = true), useUnmergedTree = true).onFirst().assertIsDisplayed()
        composeRule.onNodeWithTag("compare_raw_stat_deltas", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_weighted_contributions", useUnmergedTree = true).assertIsDisplayed()

        // Dismiss detail sheet -> returns straight back to Pages tab with the exact same wand sketch visible
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_pages").assertIsSelected()
        composeRule.onNodeWithTag("sketchbook_memory_${wandSketch.id}").assertIsDisplayed()
    }

    @Test
    fun bank_hash_deduplicates_identical_qr_imports_and_transfer_codec_preserves_hearth_ledger() = runTest(testDispatcher) {
        val drug = drugHero()
        val wita = witaHero(oldWand)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "hearth_redesign_persist_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        val vm1 = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store1,
            clockMillis = { sampleNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val job1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm1.uiState.collect {} }
        advanceUntilIdle()

        val drugKey = CampfireMemory.key(drug)

        // Bank import #1 (3x Black Lotus) — records hash baseline without emitting unsolicited BANK_INSIGHT
        vm1.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 224)),
            knownRecipeIds = emptySet(),
            ownedMaterials = mapOf(13468 to 3, 13467 to 10)
        )
        advanceUntilIdle()
        val firstBankHash = vm1.uiState.value.characterHearthBaselines[drugKey]?.lastBankImportHash
        assertNotNull(firstBankHash)
        assertEquals(0, vm1.uiState.value.sketchbookMemories.count { it.kind == SketchbookMemoryKind.BANK_INSIGHT })

        // Bank import #2 with IDENTICAL material map keeps the exact same hash
        vm1.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 224)),
            knownRecipeIds = emptySet(),
            ownedMaterials = mapOf(13467 to 10, 13468 to 3)
        )
        advanceUntilIdle()
        assertEquals(firstBankHash, vm1.uiState.value.characterHearthBaselines[drugKey]?.lastBankImportHash)
        assertEquals(0, vm1.uiState.value.sketchbookMemories.count { it.kind == SketchbookMemoryKind.BANK_INSIGHT })

        // Bank import #3 with NEW quantities updates the bank hash while keeping Campfire quiet
        vm1.saveCharacterProfessions(
            characterId = drug.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 224)),
            knownRecipeIds = emptySet(),
            ownedMaterials = mapOf(13467 to 12, 13468 to 4)
        )
        advanceUntilIdle()
        val secondBankHash = vm1.uiState.value.characterHearthBaselines[drugKey]?.lastBankImportHash
        assertNotNull(secondBankHash)
        assertFalse(firstBankHash == secondBankHash)
        assertEquals(0, vm1.uiState.value.sketchbookMemories.count { it.kind == SketchbookMemoryKind.BANK_INSIGHT })

        val quietAfterBank = HearthCompanion.evaluateArrival(
            activeHero = drug,
            gearMemory = null,
            summary = null,
            baseline = vm1.uiState.value.characterHearthBaselines[drugKey],
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = vm1.uiState.value.sketchbookMemories,
            keepsakes = vm1.uiState.value.hearthKeepsakes.values.toList(),
            acknowledgedArrivalKeys = vm1.uiState.value.acknowledgedArrivalKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = sampleNowMs,
            nowMs = sampleNowMs
        )
        assertEquals(HearthArrivalKind.QUIET_SLEEP, quietAfterBank.kind)

        // Watched item price swing triggers WATCH_PRICE_SWING arrival; acknowledging returns to QUIET_SLEEP
        val watchSummary = com.example.domain.MarketAlertSummary(
            alerts = listOf(
                com.example.domain.MarketAlert(
                    itemId = 13468,
                    itemName = "Black Lotus",
                    kind = com.example.domain.MarketAlertKind.SNIPE,
                    currentBuyoutCopper = 700_000L,
                    baselineCopper = 1_000_000L,
                    ratioVsBaseline = 0.70,
                    deltaCopper = -300_000L,
                    sampleCount = 1,
                    isPinned = true,
                    baselineSource = com.example.domain.WatchBaselineSource.CAPTURED
                )
            ),
            snipeCount = 1,
            pinnedCount = 1
        )
        val verdict = HearthCompanion.evaluateArrival(
            activeHero = drug,
            gearMemory = null,
            summary = null,
            baseline = vm1.uiState.value.characterHearthBaselines[drugKey],
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = vm1.uiState.value.sketchbookMemories,
            keepsakes = vm1.uiState.value.hearthKeepsakes.values.toList(),
            acknowledgedArrivalKeys = vm1.uiState.value.acknowledgedArrivalKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = sampleNowMs,
            nowMs = sampleNowMs,
            watchAlertSummary = watchSummary
        )
        assertEquals(HearthArrivalKind.WATCH_PRICE_SWING, verdict.kind)
        assertNotNull(verdict.arrivalKey)
        vm1.acknowledgeHearthArrival(verdict.arrivalKey!!)
        advanceUntilIdle()

        val afterAck = HearthCompanion.evaluateArrival(
            activeHero = drug,
            gearMemory = null,
            summary = null,
            baseline = vm1.uiState.value.characterHearthBaselines[drugKey],
            perItemEvaluations = emptyList(),
            levelGain = null,
            recentMemories = vm1.uiState.value.sketchbookMemories,
            keepsakes = vm1.uiState.value.hearthKeepsakes.values.toList(),
            acknowledgedArrivalKeys = vm1.uiState.value.acknowledgedArrivalKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = sampleNowMs,
            nowMs = sampleNowMs,
            watchAlertSummary = watchSummary
        )
        assertEquals(HearthArrivalKind.QUIET_SLEEP, afterAck.kind)

        // Verify PhoneTransferCodec preserves hearth baselines, sketchbook memories, and acknowledged keys
        val json = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = sampleNowMs,
                preferences = null,
                characters = listOf(drug, wita),
                simProfiles = emptyList(),
                personalState = store1.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(json).getOrThrow()
        assertEquals(store1.state.value.characterHearthBaselines, decoded.personalState.characterHearthBaselines)
        assertEquals(store1.state.value.sketchbookMemories.size, decoded.personalState.sketchbookMemories.size)
        assertEquals(store1.state.value.acknowledgedArrivalKeys, decoded.personalState.acknowledgedArrivalKeys)

        // Verify guild pairing does NOT create any non-progression keepsakes
        val keepsakeCountBeforePair = vm1.uiState.value.hearthKeepsakes.size
        vm1.setGuildPairing(
            guildKey = "eu|people-centered-violence",
            activeCharacterId = wita.id,
            partnerMemberSlug = "gloria-lewiz",
            nextPlayNote = "Deadmines tonight"
        )
        advanceUntilIdle()
        assertEquals(keepsakeCountBeforePair, vm1.uiState.value.hearthKeepsakes.size)

        job1.cancel()
    }

    @Test
    fun keepsakes_grounded_on_fallback_portrait_clickable_and_ambient_respects_reduced_motion() {
        val mage = ForeverCharacter(
            id = "mage_fallback",
            name = "Aeloria",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            wowClass = WowClass.MAGE,
            spec = "Frost",
            level = 60,
            averageItemLevel = 60,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val charKey = CampfireMemory.key(mage)
        val keepsakes = HearthKeepsakeKind.entries.mapIndexed { idx, kind ->
            val id = "k_$idx"
            id to HearthKeepsakeRecord(
                id = id,
                kind = kind,
                title = kind.defaultTitle,
                story = "Unlocked ${kind.defaultTitle} for ${mage.name}.",
                characterId = mage.id,
                characterName = mage.name,
                professionName = kind.professionCanonicalName,
                earnedAtEpochMs = sampleNowMs - 86_400_000L - (idx * 1_000L)
            )
        }.toMap()
        val state = MaruUiState(
            activeCharacter = mage,
            characters = listOf(mage),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            characterHearthBaselines = mapOf(
                charKey to CharacterHearthBaseline(charKey, mage.id, sampleNowMs - 86_400_000L, 60, 60)
            ),
            hearthKeepsakes = keepsakes
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = WowClass.MAGE, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.MAGE, true)) {
                        CampfireScreen(
                            uiState = state,
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = sampleNowMs
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_ambient_effects_active", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_ambient_effects_frozen", useUnmergedTree = true).assertCountEquals(0)

            composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)
            assertEquals(33, HearthKeepsakeKind.entries.size)
            val kindsWithPaintedRaster = setOf(
                HearthKeepsakeKind.LEVEL_40_BRIDLE,
                HearthKeepsakeKind.LEVEL_60_CREST,
                HearthKeepsakeKind.PROF_ALCHEMY_300
            )
            HearthKeepsakeKind.entries.forEach { kind ->
                composeRule.onAllNodesWithTag("hearth_keepsake_${kind.name.lowercase()}", useUnmergedTree = true).assertCountEquals(0)
                if (kind in kindsWithPaintedRaster) {
                    composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true).assertIsDisplayed()
                } else {
                    // Milestones without a painted WebP sprite leave the Hearth painting clean (zero flat icons/placeholders)
                    composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true).assertCountEquals(0)
                }
            }
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun ambient_effects_freeze_when_reduced_motion_is_enabled() {
        val drug = drugHero()
        val charKey = CampfireMemory.key(drug)
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = mapOf(
                charKey to CharacterHearthBaseline(charKey, drug.id, sampleNowMs - 86_400_000L, 52, 52)
            )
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
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        composeRule.onNodeWithTag("campfire_ambient_effects_frozen", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_ambient_effects_active", useUnmergedTree = true).assertCountEquals(0)
        // Hidden cleanly when hearthKeepsakes is empty
        composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun keepsake_shelf_buttons_are_omitted_while_room_overlays_stay_inside_artwork_and_clear_of_maru() {
        val drug = drugHero()
        val charKey = CampfireMemory.key(drug)
        val keepsakes = HearthKeepsakeKind.entries.mapIndexed { idx, kind ->
            val id = "k_$idx"
            id to HearthKeepsakeRecord(id, kind, kind.defaultTitle, "Story $idx", drug.id, drug.name, earnedAtEpochMs = idx + 1L)
        }.toMap()
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = mapOf(
                charKey to CharacterHearthBaseline(charKey, drug.id, sampleNowMs - 86_400_000L, 52, 52)
            ),
            hearthKeepsakes = keepsakes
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
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        val heroBounds = composeRule.onNodeWithTag("campfire_maru_tap_target", useUnmergedTree = true).getBoundsInRoot()
        val titleBounds = composeRule.onNodeWithTag("campfire_active_character_title", useUnmergedTree = true).assertIsDisplayed().getBoundsInRoot()

        assertTrue("Character title must sit directly below hero artwork", titleBounds.top >= heroBounds.bottom)
        composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)

        val kindsWithPaintedRaster = setOf(
            HearthKeepsakeKind.LEVEL_40_BRIDLE,
            HearthKeepsakeKind.LEVEL_60_CREST,
            HearthKeepsakeKind.PROF_ALCHEMY_300
        )
        HearthKeepsakeKind.entries.forEach { kind ->
            composeRule.onAllNodesWithTag("hearth_keepsake_${kind.name.lowercase()}", useUnmergedTree = true).assertCountEquals(0)
            if (kind in kindsWithPaintedRaster) {
                val bounds = composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .getBoundsInRoot()
                assertEquals(heroBounds, bounds)
            } else {
                composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true)
                    .assertCountEquals(0)
            }

            // Every anchor stays clear of Maru's curled body on the woven rug (x: 0.36..0.53, y: 0.52..0.73)
            val overlapsMaruBody = kind.xFraction in 0.36f..0.53f && kind.yFraction in 0.52f..0.73f
            assertFalse("${kind.name} anchor (${kind.xFraction}, ${kind.yFraction}) must not cover sleeping Maru", overlapsMaruBody)
            assertTrue("${kind.name} must declare keepsake_ sprite name", kind.spriteDrawableName.startsWith("keepsake_"))
        }
    }

    @Test
    fun quiet_sleep_room_overlays_render_only_unlocked_painted_rasters_across_sleep_and_peek() {
        val drug = drugHero()
        val charKey = CampfireMemory.key(drug)
        val unlockedSubset = mapOf(
            "k1" to HearthKeepsakeRecord("k1", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached Level 20.", drug.id, drug.name, earnedAtEpochMs = 1L),
            "k2" to HearthKeepsakeRecord("k2", HearthKeepsakeKind.LEVEL_40_BRIDLE, HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle, "Reached Level 40.", drug.id, drug.name, earnedAtEpochMs = 2L),
            "k3" to HearthKeepsakeRecord("k3", HearthKeepsakeKind.PROF_ALCHEMY_300, HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle, "Mastered Alchemy 300/300.", drug.id, drug.name, earnedAtEpochMs = 3L)
        )
        val state = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = mapOf(
                charKey to CharacterHearthBaseline(charKey, drug.id, sampleNowMs - 86_400_000L, 52, 52)
            ),
            hearthKeepsakes = unlockedSubset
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
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        // Quiet Sleep base scene is active
        val heroBounds = composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true)
            .assertIsDisplayed()
            .getBoundsInRoot()

        // Unlocked keepsakes with existing painted WebP rasters render aligned 1:1 with the Quiet Sleep painting
        val bridleBounds = composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_level_40_bridle", useUnmergedTree = true)
            .assertIsDisplayed()
            .getBoundsInRoot()
        val alchemyBounds = composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_prof_alchemy_300", useUnmergedTree = true)
            .assertIsDisplayed()
            .getBoundsInRoot()
        assertEquals(heroBounds, bridleBounds)
        assertEquals(heroBounds, alchemyBounds)

        // Unlocked keepsake WITHOUT a painted WebP sprite yet (Level 20 satchel) renders ZERO placeholder on the painting
        composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_level_20_satchel", useUnmergedTree = true).assertCountEquals(0)
        // Locked keepsakes do NOT render overlays
        composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_level_60_crest", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_epic_gear_tome", useUnmergedTree = true).assertCountEquals(0)

        // Tap sleeping Maru -> enters sleepy peek without waking; unlocked painted rasters remain visible
        composeRule.onNodeWithTag("campfire_maru_tap_target", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_maru_quiet_peek", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_sleep_blink_effect", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_level_40_bridle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_prof_alchemy_300", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_level_20_satchel", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_level_60_crest", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun anchored_webp_sprites_scale_proportionally_inside_exact_aspect_ratio_hearth_box() {
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                androidx.compose.foundation.layout.Box(
                    modifier = androidx.compose.ui.Modifier
                        .size(width = 340.dp, height = 190.dp)
                        .testTag("hearth_sprite_stage")
                ) {
                    com.example.ui.components.HearthRoomKeepsakeOverlay(
                        unlockedKinds = HearthKeepsakeKind.entries.toSet(),
                        ambientPhaseState = null,
                        reducedMotion = true,
                        assetResolver = { _, _ ->
                            com.example.ui.components.HearthKeepsakeAsset.AnchoredSprite(
                                com.example.R.drawable.overlay_keepsake_alchemy
                            )
                        }
                    )
                }
            }
        }

        val stageBounds = composeRule.onNodeWithTag("hearth_sprite_stage").getBoundsInRoot()
        HearthKeepsakeKind.entries.forEach { kind ->
            val bounds = composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true)
                .assertIsDisplayed()
                .getBoundsInRoot()
            assertTrue("${kind.name} sprite center X within stage", ((bounds.left + bounds.right) / 2f) in stageBounds.left..stageBounds.right)
            assertTrue("${kind.name} sprite center Y within stage", ((bounds.top + bounds.bottom) / 2f) in stageBounds.top..stageBounds.bottom)
        }
    }

    @Test
    fun active_class_reaction_poses_omit_quiet_sleep_overlays_while_keeping_keepsake_shelf_omitted() {
        val drug = drugHero()
        val wita = witaHero(oldWand)
        val allKeepsakes = mapOf(
            "k1" to HearthKeepsakeRecord("k1", HearthKeepsakeKind.LEVEL_20_SATCHEL, HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle, "Reached 20.", drug.id, drug.name, earnedAtEpochMs = 1L),
            "k2" to HearthKeepsakeRecord("k2", HearthKeepsakeKind.PROF_ALCHEMY_300, HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle, "Mastered Alchemy 300.", drug.id, drug.name, earnedAtEpochMs = 2L),
            "k3" to HearthKeepsakeRecord("k3", HearthKeepsakeKind.LEVEL_40_BRIDLE, HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle, "Rode out at 40.", drug.id, drug.name, earnedAtEpochMs = 3L),
            "k4" to HearthKeepsakeRecord("k4", HearthKeepsakeKind.EPIC_GEAR_TOME, HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle, "Equipped first Epic.", drug.id, drug.name, earnedAtEpochMs = 4L)
        )
        // First meeting (no baseline) triggers active class reaction pose (Shaman / Priest) instead of Quiet Sleep
        var activeHeroState by mutableStateOf(drug)
        val baseState = MaruUiState(
            activeCharacter = drug,
            characters = listOf(drug, wita),
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            characterHearthBaselines = emptyMap(),
            hearthKeepsakes = allKeepsakes
        )

        composeRule.setContent {
            val hero = activeHeroState
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(hero.wowClass, true)) {
                    CampfireScreen(
                        uiState = baseState.copy(activeCharacter = hero),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        // 1. Shaman active class reaction pose: zero Quiet Sleep keepsake overlays and zero shelf buttons
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)
        HearthKeepsakeKind.entries.forEach { kind ->
            composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true)
                .assertCountEquals(0)
        }

        // 2. Switch to Priest active class reaction pose: still zero Quiet Sleep keepsake overlays and zero shelf buttons
        composeRule.runOnIdle { activeHeroState = wita }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertCountEquals(0)
        HearthKeepsakeKind.entries.forEach { kind ->
            composeRule.onAllNodesWithTag("campfire_quiet_keepsake_overlay_${kind.name.lowercase()}", useUnmergedTree = true)
                .assertCountEquals(0)
        }
    }

    @Test
    fun unlocked_and_locked_keepsakes_group_into_three_categories_in_sketchbook_with_new_badges() {
        val drug = drugHero()
        val charKey = CampfireMemory.key(drug)
        val levelSketch = com.example.data.SketchbookMemoryRecord(
            id = "sketch_lv52",
            characterId = drug.id,
            characterKey = charKey,
            characterName = drug.name,
            wowClass = drug.wowClass,
            observedAtEpochMs = sampleNowMs - 3_600_000L,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Drug reached Level 52",
            caption = "Level 51 → 52",
            oldLevel = 51,
            newLevel = 52
        )
        val keepsakes = mapOf(
            "k1" to HearthKeepsakeRecord(
                id = "k1",
                kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
                title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
                story = "Drug Freeyth reached Level 20 on Dec 8.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 20,
                earnedAtEpochMs = sampleNowMs - 5_000L
            ),
            "k2" to HearthKeepsakeRecord(
                id = "k2",
                kind = HearthKeepsakeKind.PROF_ALCHEMY_300,
                title = HearthKeepsakeKind.PROF_ALCHEMY_300.defaultTitle,
                story = "Drug Freeyth mastered Alchemy 300/300 (299 → 300).",
                characterId = drug.id,
                characterName = drug.name,
                professionName = "Alchemy",
                observedValue = 300,
                earnedAtEpochMs = sampleNowMs - 4_000L
            ),
            "k3" to HearthKeepsakeRecord(
                id = "k3",
                kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
                title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                story = "Drug Freeyth reached Level 40.",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 40,
                earnedAtEpochMs = sampleNowMs - 3_000L
            ),
            "k4" to HearthKeepsakeRecord(
                id = "k4",
                kind = HearthKeepsakeKind.EPIC_GEAR_TOME,
                title = HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle,
                story = "Drug Freeyth equipped first Epic relic (Staff of Dominance).",
                characterId = drug.id,
                characterName = drug.name,
                observedValue = 66,
                earnedAtEpochMs = sampleNowMs - 2_000L
            )
        )
        var acknowledged by mutableStateOf(emptySet<String>())

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            region = WowRegion.EU,
                            ruleset = WowRuleset.Normal,
                            faction = WowFaction.HORDE,
                            characterHearthBaselines = mapOf(
                                charKey to CharacterHearthBaseline(charKey, drug.id, sampleNowMs - 86_400_000L, 52, 52)
                            ),
                            sketchbookMemories = listOf(levelSketch),
                            hearthKeepsakes = keepsakes,
                            acknowledgedArrivalKeys = acknowledged
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = { key -> acknowledged = acknowledged + key },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        // Badge count includes 1 sketchbook note + 4 unlocked keepsakes = 5, plus subtle "New" badge
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performScrollTo()
        composeRule.onNodeWithText("Sketchbook (5)", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_sketchbook_new_badge", useUnmergedTree = true).assertIsDisplayed()

        // Open Sketchbook -> switch to Keepsakes tab to inspect Hearth Keepsakes section & all 5 category headers
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("hearth_table_keepsakes_header")
        composeRule.onNodeWithTag("sketchbook_keepsakes_section", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Hearth Keepsakes", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("4 / ${HearthKeepsakeKind.activeEntries.size} unlocked", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_keepsake_slot_suffix_scavenger", useUnmergedTree = true).assertCountEquals(0)

        // Category 1: Level Milestones (10 – 60)
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_level_milestones")
        composeRule.onNodeWithText(HearthKeepsakeCategory.LEVEL_MILESTONES.displayTitle, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k1")
        composeRule.onNodeWithTag("sketchbook_keepsake_k1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_keepsake_new_k1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Maru was there for level 20.", substring = true, useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k3")
        composeRule.onNodeWithTag("sketchbook_keepsake_k3", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Maru was there for level 40.", substring = true, useUnmergedTree = true).assertIsDisplayed()

        // Locked Level 60 keepsake is visible in the catalog with live progress
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_slot_level_60_crest")
        composeRule.onNodeWithTag("sketchbook_keepsake_slot_level_60_crest", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_keepsake_progress_level_60_crest", useUnmergedTree = true).assertIsDisplayed()

        // Category 2: Professions & Crafting
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_profession_mastery")
        composeRule.onNodeWithText(HearthKeepsakeCategory.PROFESSION_MASTERY.displayTitle, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k2")
        composeRule.onNodeWithTag("sketchbook_keepsake_k2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Alchemy 300/300", useUnmergedTree = true).assertIsDisplayed()

        // Category 3: Epic Gear
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_epic_gear")
        composeRule.onNodeWithText(HearthKeepsakeCategory.EPIC_GEAR.displayTitle, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k4")
        composeRule.onNodeWithTag("sketchbook_keepsake_k4", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("equipped first Epic relic", substring = true, useUnmergedTree = true).assertIsDisplayed()

        // Categories 4 & 5: Economy & Auction House + Habits & Hearth Syncs
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_economy_ah")
        composeRule.onNodeWithText(HearthKeepsakeCategory.ECONOMY_AH.displayTitle, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_habits_syncs")
        composeRule.onNodeWithText(HearthKeepsakeCategory.HABITS_SYNCS.displayTitle, useUnmergedTree = true).assertIsDisplayed()

        // Tapping an unlocked keepsake opens its story dialog cleanly
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k1")
        composeRule.onNodeWithTag("sketchbook_keepsake_k1", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true).performClick()

        // Closing Sketchbook clears the unseen "New" badges
        composeRule.onNodeWithTag("close_sketchbook_sheet").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("campfire_sketchbook_new_badge", useUnmergedTree = true).assertCountEquals(0)

        // Re-opening Sketchbook keeps keepsakes listed without "New" badges
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_k1")
        composeRule.onNodeWithTag("sketchbook_keepsake_k1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("sketchbook_keepsake_new_k1", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("close_sketchbook_sheet").performClick()
    }

    @Test
    fun milestone_keepsakes_evaluate_all_16_rules_persist_across_partial_syncs_and_drop_legacy_clutter() {
        val epicStaff = com.example.domain.EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 18842,
            name = "Staff of Dominance",
            rarity = com.example.domain.ItemRarity.EPIC,
            itemLevel = 70
        )
        val fullHero = drugHero().copy(
            level = 60,
            equippedItems = listOf(epicStaff)
        )
        val all12Professions = listOf(
            "Alchemy", "Herbalism", "Mining", "Blacksmithing",
            "Engineering", "Enchanting", "Tailoring", "Leatherworking",
            "Skinning", "Cooking", "Fishing", "First Aid"
        ).map { CharacterProfessionEntry(it, 300) }

        val sevenConsecutiveDays = (0L..6L).map { offsetDays ->
            HearthCompanion.formatUtcDayStamp(sampleNowMs - offsetDays * 86_400_000L)
        }.toSet()
        val fullContext = HearthKeepsakeEvalContext(
            knownRecipeCount = 12,
            hasProfitableCraftVerdict = true,
            verifiedAhDealCount = 2,
            characterGoldCopper = 1_250L * 10_000L,
            hasSuccessfulLuaImport = true,
            lastCharacterSyncMs = sampleNowMs - 60_000L,
            lastGuildSyncMs = sampleNowMs - 120_000L,
            lastLuaSyncMs = sampleNowMs - 180_000L,
            lastAhSyncMs = sampleNowMs - 240_000L,
            hearthVisitDays = sevenConsecutiveDays
        )

        // Evaluate all active rules from a single full sync + context (retired SUFFIX_SCAVENGER is never newly unlocked)
        val earned = HearthCompanion.evaluateCharacterKeepsakes(
            hero = fullHero,
            professions = all12Professions,
            existingKeepsakes = emptyMap(),
            previousLevel = 59,
            previousEquippedItems = emptyList(),
            previousProfessionSkills = all12Professions.associate { it.name to 299 },
            nowMs = sampleNowMs,
            context = fullContext
        )
        assertEquals(HearthKeepsakeKind.activeEntries.size, earned.size)
        assertEquals(HearthKeepsakeKind.activeEntries.toSet(), earned.map { it.kind }.toSet())
        assertFalse(earned.any { it.kind == HearthKeepsakeKind.SUFFIX_SCAVENGER })
        assertFalse(earned.first { it.kind == HearthKeepsakeKind.LEVEL_60_CREST }.isBaselineSighting)
        assertFalse(earned.first { it.kind == HearthKeepsakeKind.EPIC_GEAR_TOME }.isBaselineSighting)
        assertFalse(earned.first { it.kind == HearthKeepsakeKind.PROF_ENGINEERING_300 }.isBaselineSighting)

        // Partial sync omitting professions, epic items, and context must NEVER remove already-unlocked keepsakes
        val store = InMemoryPersonalStore()
        store.recordHearthKeepsakes(earned)
        val partialHero = fullHero.copy(equippedItems = emptyList())
        val afterPartial = HearthCompanion.evaluateCharacterKeepsakes(
            hero = partialHero,
            professions = emptyList(),
            existingKeepsakes = store.state.value.hearthKeepsakes,
            nowMs = sampleNowMs + 60_000L
        )
        assertTrue(afterPartial.isEmpty())
        assertEquals(HearthKeepsakeKind.activeEntries.size, store.state.value.hearthKeepsakes.size)

        // Strict painter's z-order: BACKGROUND -> MIDGROUND -> FOREGROUND
        val orderedLayers = HearthKeepsakeKind.painterOrdered.map { it.layer.ordinal }
        assertEquals(orderedLayers.sorted(), orderedLayers)

        // Legacy clutter JSON (FRIEND_PAIRED_MUG, ALCHEMY_225_VIAL) is cleanly dropped; legacy level keepsakes migrate
        val droppedMug = com.example.data.decodeHearthKeepsakeJson(
            org.json.JSONObject().apply {
                put("id", "old_mug")
                put("kind", "FRIEND_PAIRED_MUG")
                put("title", "Two Mugs")
                put("story", "Old mug")
                put("characterId", fullHero.id)
                put("characterName", fullHero.name)
                put("earnedAtEpochMs", sampleNowMs)
            }
        )
        assertEquals(null, droppedMug)

        val migrated40 = com.example.data.decodeHearthKeepsakeJson(
            org.json.JSONObject().apply {
                put("id", "old_40")
                put("kind", "MOUNT_40_CREST")
                put("title", "Old Crest")
                put("story", "Reached 40")
                put("characterId", fullHero.id)
                put("characterName", fullHero.name)
                put("earnedAtEpochMs", sampleNowMs)
            }
        )
        assertEquals(HearthKeepsakeKind.LEVEL_40_BRIDLE, migrated40?.kind)
    }

    @Test
    fun guild_news_alert_persists_seen_key_clears_on_guild_tab_visit_and_reappears_on_newer_event() = runTest(testDispatcher) {
        val drug = drugHero()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "guild_seen_alert_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        val guildKey = com.example.data.GuildLedger.guildKey(WowRegion.EU, "people-centered-violence")
        val baseSnap = com.example.data.GuildSnapshot(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 2,
            members = listOf(
                com.example.data.GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 0, null),
                com.example.data.GuildRosterMemberSnapshot("gloria-lewiz", "Gloria Lewiz", 41, WowClass.HUNTER, 1, null)
            ),
            observedAtEpochMs = sampleNowMs - 7_200_000L,
            guildUrl = com.example.data.GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true
        )
        val joinSnap = baseSnap.copy(
            memberCount = 3,
            members = baseSnap.members + com.example.data.GuildRosterMemberSnapshot(
                "borack-zwiback",
                "Borack Zwiback",
                12,
                WowClass.WARRIOR,
                1,
                null
            ),
            observedAtEpochMs = sampleNowMs - 3_600_000L
        )
        val initialRec = com.example.data.GuildLedger.recordSync(
            com.example.data.GuildLedger.recordSync(null, baseSnap),
            joinSnap
        )
        store1.saveArmoryProfile(
            com.example.data.SavedArmoryProfileRecord(
                armoryUrl = com.example.data.GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                locale = "en-us",
                characterId = drug.id,
                cachedCharacter = drug,
                guildName = "People Centered Violence",
                lastSuccessfulImportMs = sampleNowMs - 7_200_000L
            )
        )
        store1.saveFollowedGuild(initialRec)

        val firstEventKey = com.example.data.GuildLedger.latestGuildEventKey(initialRec, sampleNowMs)
        assertNotNull(firstEventKey)

        val vm1 = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = store1,
            clockMillis = { sampleNowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )
        val job1 = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm1.uiState.collect {} }
        advanceUntilIdle()

        var renderedState by mutableStateOf(vm1.uiState.value)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = renderedState,
                        onNavigateTab = { vm1.selectTab(it) },
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onMarkGuildEventSeen = vm1::markGuildEventSeen,
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }

        // 1. Unseen join alert displays full guild name and join copy on Campfire
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_guild_entry")
        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithText("People Centered Violence", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Borack Zwiback", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_guild_caught_up_pill", useUnmergedTree = true).assertCountEquals(0)

        // 2. Visiting the Guild tab marks the active guild event as seen and persists across reload + transfer codec
        vm1.selectTab(com.example.ui.MaruTab.GUILD)
        advanceUntilIdle()
        assertEquals(firstEventKey, vm1.uiState.value.lastSeenGuildEventKey)

        val reloadedStore = SharedPreferencesPersonalStore(context, prefsName)
        assertEquals(firstEventKey, reloadedStore.state.value.lastSeenGuildEventKey)

        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = sampleNowMs,
                preferences = null,
                characters = listOf(drug),
                simProfiles = emptyList(),
                personalState = reloadedStore.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertEquals(firstEventKey, decoded.personalState.lastSeenGuildEventKey)

        // 3. Returning to Campfire shows the compact "All caught up" pill with full guild name and hides stale join text
        composeRule.runOnIdle { renderedState = vm1.uiState.value }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("campfire_guild_entry_row", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_guild_entry")
        composeRule.onNodeWithTag("campfire_guild_caught_up_pill").assertIsDisplayed()
        composeRule.onNodeWithText("People Centered Violence", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Synced 1h ago", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithText("Borack Zwiback", substring = true, useUnmergedTree = true).assertCountEquals(0)

        // 4. When a newer guild event arrives, the unread alert reappears cleanly
        val newerJoinSnap = joinSnap.copy(
            memberCount = 4,
            members = joinSnap.members + com.example.data.GuildRosterMemberSnapshot(
                "kragor-bloodhoof",
                "Kragor Bloodhoof",
                18,
                WowClass.DRUID,
                1,
                null
            ),
            observedAtEpochMs = sampleNowMs - 600_000L
        )
        val updatedRec = com.example.data.GuildLedger.recordSync(initialRec, newerJoinSnap)
        store1.saveFollowedGuild(updatedRec)
        advanceUntilIdle()

        composeRule.runOnIdle { renderedState = vm1.uiState.value }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_guild_entry")
        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithText("Kragor Bloodhoof", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_guild_caught_up_pill", useUnmergedTree = true).assertCountEquals(0)

        job1.cancel()
    }

    @Test
    fun gear_change_and_sync_keep_maru_awake_through_acknowledgement_and_sleep_after_extended_idle() {
        val drugPrior = drugHero(level = 52)
        val newStaff = EquippedSlotItem(
            slot = GearSlot.MAIN_HAND,
            itemId = 18842,
            name = "Staff of Dominance",
            itemLevel = 70,
            rarity = ItemRarity.EPIC,
            stats = CharacterStats(intellect = 16.0, stamina = 16.0, spellPower = 40.0, critPct = 1.0)
        )
        val drugLatest = drugPrior.copy(
            equippedItems = drugPrior.equippedItems.filterNot { it.slot == GearSlot.MAIN_HAND } + newStaff
        )
        val charKey = CampfireMemory.key(drugLatest)
        val eventTimeMs = sampleNowMs
        val gearMemory = CampfireMemory(
            latest = drugLatest,
            previous = drugPrior,
            observed = eventTimeMs
        )
        val evals = gearMemory.evaluateEachChange(SimConfig(), CharacterPlayIntent.AUTO, null)
        val baseline = CharacterHearthBaseline(
            characterKey = charKey,
            characterId = drugLatest.id,
            firstSeenEpochMs = eventTimeMs - 7 * 86_400_000L,
            firstSeenLevel = 50,
            lastObservedLevel = 52
        )

        var acknowledgedKeys by mutableStateOf(emptySet<String>())
        var currentNowMs by mutableStateOf(eventTimeMs)

        composeRule.setContent {
            val state = MaruUiState(
                activeCharacter = drugLatest,
                characters = listOf(drugLatest),
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                campfireMemory = gearMemory,
                sessionSummary = CampfireSync(checked = eventTimeMs),
                characterHearthBaselines = mapOf(charKey to baseline),
                acknowledgedArrivalKeys = acknowledgedKeys
            )
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onAcknowledgeArrival = { key -> acknowledgedKeys = acknowledgedKeys + key },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = currentNowMs
                    )
                }
            }
        }

        // 1. Only one Gather Latest sync control on CampfireScreen
        composeRule.onAllNodesWithText("Gather Latest", useUnmergedTree = true).assertCountEquals(1)
        composeRule.onAllNodesWithTag("campfire_footer_sync", useUnmergedTree = true).assertCountEquals(0)

        // 2. New gear arrival -> active class scene is shown with greeting
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_arrival_greeting", useUnmergedTree = true).assertIsDisplayed()

        // 3. Acknowledge arrival ("Got it") AND open "What did I accomplish?" -> Maru stays awake in class scene!
        composeRule.onNodeWithTag("campfire_arrival_dismiss").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("campfire_arrival_greeting", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

        composeRule.onNodeWithTag("campfire_accomplish_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

        // 4. 60 minutes later -> still awake in active class scene (not snapping back to quiet_sleep)
        composeRule.runOnIdle { currentNowMs = eventTimeMs + 60L * 60_000L }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

        // 5. Extended idle (> 2 hours with no recent activity/sync) -> evaluateArrival returns QUIET_SLEEP pose
        val afterExtendedIdle = HearthCompanion.evaluateArrival(
            activeHero = drugLatest,
            gearMemory = gearMemory,
            summary = CampfireSync(checked = eventTimeMs),
            baseline = baseline,
            perItemEvaluations = evals,
            levelGain = null,
            recentMemories = emptyList(),
            keepsakes = emptyList(),
            acknowledgedArrivalKeys = acknowledgedKeys,
            marketItems = emptyMap(),
            lastAppOpenEpochMs = eventTimeMs,
            nowMs = eventTimeMs + HearthCompanion.EXTENDED_IDLE_SLEEP_MS + 60_000L,
            lastSyncObservedMs = eventTimeMs
        )
        assertEquals(HearthArrivalKind.QUIET_SLEEP, afterExtendedIdle.kind)
        assertEquals(HearthDogPose.QUIET_SLEEP, afterExtendedIdle.dogPose)
    }

    @Test
    fun no_change_sync_all_keeps_sleeping_maru_asleep_while_new_progress_wakes_for_60_minutes() {
        val drug = drugHero(level = 52)
        val charKey = CampfireMemory.key(drug)
        val baseline = CharacterHearthBaseline(
            characterKey = charKey,
            characterId = drug.id,
            firstSeenEpochMs = sampleNowMs - 7 * 86_400_000L,
            firstSeenLevel = 52,
            lastObservedLevel = 52
        )
        var summary by mutableStateOf<CampfireSync?>(null)
        var marketSyncedAt by mutableStateOf(sampleNowMs - 3 * 3_600_000L)
        var newUpgradeAt by mutableStateOf<Long?>(null)
        var currentNowMs by mutableStateOf(sampleNowMs)

        composeRule.setContent {
            val state = MaruUiState(
                activeCharacter = drug,
                characters = listOf(drug),
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                characterHearthBaselines = mapOf(charKey to baseline),
                sessionSummary = summary,
                marketLastSyncedMs = marketSyncedAt,
                latestNewAhUpgradeMs = newUpgradeAt
            )
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    CampfireScreen(
                        uiState = state,
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        onSync = {
                            // Simulate Sync All finishing with zero new changes
                            summary = CampfireSync(
                                checked = currentNowMs,
                                hasNewResult = false,
                                lines = listOf("No changes since last sync")
                            )
                            marketSyncedAt = currentNowMs
                        },
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = currentNowMs
                    )
                }
            }
        }

        // 1. Maru starts asleep in Quiet Sleep
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)

        // 2. Tap Sync All with zero new changes -> Maru stays in Quiet Sleep!
        composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)

        // 3. Newly found AH upgrade starts the 60-minute awake window -> active class scene appears
        composeRule.runOnIdle { newUpgradeAt = currentNowMs }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

        // 4. Another no-change Sync All 30m later must NOT extend the 60-minute awake window past t + 60m
        composeRule.runOnIdle { currentNowMs = sampleNowMs + 30L * 60_000L }
        composeRule.onNodeWithTag("campfire_header_sync_all").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()

        // 5. At t + 61m (> ACTIVE_EVENT_AWAKE_WINDOW_MS from actual progress), Maru settles back to Quiet Sleep
        composeRule.runOnIdle { currentNowMs = sampleNowMs + HearthCompanion.ACTIVE_EVENT_AWAKE_WINDOW_MS + 60_000L }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("campfire_class_maru_art", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun tapping_awake_maru_triggers_hearth_spark_reaction_preserving_blink_and_active_class_scene() {
        val wita = witaHero(oldWand)
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                // First meeting (no baseline) renders awake active Priest Campfire scene (which has dedicated blink frame)
                MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                        CampfireScreen(
                            uiState = MaruUiState(
                                activeCharacter = wita,
                                characters = listOf(wita),
                                region = WowRegion.EU,
                                ruleset = WowRuleset.Normal,
                                faction = WowFaction.HORDE
                            ),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = false,
                            isOfflineOverride = false,
                            nowMs = sampleNowMs
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertCountEquals(0)

            // Tap awake Maru -> triggers both existing blink frame AND ~720ms atmospheric hearth/totem light pulse while staying awake
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(48L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_blink_frame", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)

            // After blink ends (~320ms), active class art is back while warm hearth light bloom is still fading smoothly
            composeRule.mainClock.advanceTimeBy(320L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertIsDisplayed()

            // After ~720ms total, hearth light bloom finishes and Maru remains cleanly in his active class scene
            composeRule.mainClock.advanceTimeBy(520L)
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onAllNodesWithTag("campfire_awake_tap_effect", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertCountEquals(0)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun campfire_tap_motion_keeps_scene_grounded_and_respects_reduced_motion() {
        val rest = com.example.ui.screens.computeCampfireTapMotion(
            progress = 0f,
            isLongPressPet = false,
            isQuietSleepMode = false,
            reducedMotion = false
        )
        assertEquals(1f, rest.scale, 0.0001f)
        assertEquals(0f, rest.rotationDeg, 0.0001f)
        assertEquals(0f, rest.translationYDp, 0.0001f)
        assertEquals(0f, rest.lightEnvelope, 0.0001f)

        val peak = com.example.ui.screens.computeCampfireTapMotion(
            progress = 0.42f,
            isLongPressPet = false,
            isQuietSleepMode = false,
            reducedMotion = false
        )
        assertEquals("Tavern illustration must remain grounded with zero zoom shake", 1f, peak.scale, 0.0001f)
        assertEquals("Tavern illustration must remain steady with zero rotation wobble", 0f, peak.rotationDeg, 0.0001f)
        assertEquals(0f, peak.translationYDp, 0.0001f)
        assertTrue("Expected warm hearth light envelope to peak smoothly", peak.lightEnvelope > 0.85f)

        val petPeak = com.example.ui.screens.computeCampfireTapMotion(
            progress = 0.42f,
            isLongPressPet = true,
            isQuietSleepMode = false,
            reducedMotion = false
        )
        assertEquals(1f, petPeak.scale, 0.0001f)
        assertEquals(0f, petPeak.rotationDeg, 0.0001f)
        assertTrue("Long press pet should lift hearth glow warmly", petPeak.lightEnvelope >= peak.lightEnvelope)

        val end = com.example.ui.screens.computeCampfireTapMotion(
            progress = 1f,
            isLongPressPet = false,
            isQuietSleepMode = false,
            reducedMotion = false
        )
        assertEquals(1f, end.scale, 0.0001f)
        assertEquals(0f, end.rotationDeg, 0.0001f)
        assertEquals(0f, end.lightEnvelope, 0.0001f)

        val reduced = com.example.ui.screens.computeCampfireTapMotion(
            progress = 0.42f,
            isLongPressPet = false,
            isQuietSleepMode = false,
            reducedMotion = true
        )
        assertEquals(1f, reduced.scale, 0.0001f)
        assertEquals(0f, reduced.rotationDeg, 0.0001f)
        assertEquals(0f, reduced.translationYDp, 0.0001f)
        assertTrue("Reduced motion keeps a calm static glow envelope", reduced.lightEnvelope > 0f)
    }

    @Test
    fun expanded_keepsakes_compute_live_progress_streaks_and_persist_visit_days() {
        val hero = drugHero().copy(level = 45)
        val professions = listOf(
            CharacterProfessionEntry("Alchemy", 300),
            CharacterProfessionEntry("Herbalism", 240)
        )
        val dayMs = 86_400_000L
        val fourDayRun = setOf(
            HearthCompanion.formatUtcDayStamp(sampleNowMs - 3 * dayMs),
            HearthCompanion.formatUtcDayStamp(sampleNowMs - 2 * dayMs),
            HearthCompanion.formatUtcDayStamp(sampleNowMs - 1 * dayMs),
            HearthCompanion.formatUtcDayStamp(sampleNowMs)
        )
        val context = HearthKeepsakeEvalContext(
            knownRecipeCount = 4,
            hasProfitableCraftVerdict = false,
            verifiedAhDealCount = 0,
            characterGoldCopper = 250L * 10_000L,
            hasSuccessfulLuaImport = true,
            lastCharacterSyncMs = sampleNowMs - 60_000L,
            lastGuildSyncMs = null,
            lastLuaSyncMs = sampleNowMs - 120_000L,
            lastAhSyncMs = sampleNowMs - 180_000L,
            hearthVisitDays = fourDayRun
        )

        assertEquals("Lv 45 / 50", HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.LEVEL_50_ASTROLABE, hero, professions, context, nowMs = sampleNowMs).label)
        assertEquals("1 / 2 primary at 300", HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.PROF_DUAL_300, hero, professions, context, nowMs = sampleNowMs).label)
        assertEquals("4 / 10 recipes", HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.RECIPE_COLLECTOR_10, hero, professions, context, nowMs = sampleNowMs).label)
        assertEquals("250g / 500g", HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.COFFERS_500G, hero, professions, context, nowMs = sampleNowMs).label)

        val fullKitProgress = HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.FULL_KIT_FRESH, hero, professions, context, nowMs = sampleNowMs)
        assertEquals("3 / 4 fresh (<24h)", fullKitProgress.label)
        assertEquals("Waiting on: Guild", fullKitProgress.detail)

        assertTrue(HearthKeepsakeKind.SUFFIX_SCAVENGER.isRetired)
        assertFalse(HearthKeepsakeKind.SUFFIX_SCAVENGER in HearthKeepsakeKind.activeEntries)
        assertFalse(HearthKeepsakeKind.SUFFIX_SCAVENGER in HearthKeepsakeKind.visibleEntries(emptySet()))
        assertTrue(
            HearthKeepsakeKind.SUFFIX_SCAVENGER in HearthKeepsakeKind.visibleEntries(
                setOf(HearthKeepsakeKind.SUFFIX_SCAVENGER)
            )
        )
        val suffixProgress = HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.SUFFIX_SCAVENGER, hero, professions, context, nowMs = sampleNowMs)
        assertFalse(suffixProgress.isFutureGoal)
        assertEquals("Retired", suffixProgress.label)

        val streakProgress = HearthCompanion.resolveKeepsakeProgress(HearthKeepsakeKind.HEARTH_STREAK_7D, hero, professions, context, nowMs = sampleNowMs)
        assertEquals(4, streakProgress.current)
        assertEquals("4 / 7 days", streakProgress.label)

        // Streak calculation ignores gaps and same-day duplicates
        val gappedDays = setOf("2026-12-01", "2026-12-02", "2026-12-05", "2026-12-06", "2026-12-07")
        assertEquals(3, HearthCompanion.computeMaxHearthVisitStreakDays(gappedDays))

        // SharedPreferences + PhoneTransferCodec preserve hearthVisitDays across reload & transfer
        val appContext = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "hearth_visit_days_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(appContext, prefsName)
        store1.markAppOpened(sampleNowMs - 2 * dayMs)
        store1.markAppOpened(sampleNowMs - 2 * dayMs + 3_600_000L) // same UTC day -> no duplicate
        store1.markAppOpened(sampleNowMs - dayMs)
        store1.markAppOpened(sampleNowMs)
        assertEquals(3, store1.state.value.hearthVisitDays.size)

        val reloaded = SharedPreferencesPersonalStore(appContext, prefsName)
        assertEquals(store1.state.value.hearthVisitDays, reloaded.state.value.hearthVisitDays)

        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = sampleNowMs,
                preferences = null,
                characters = listOf(hero),
                simProfiles = emptyList(),
                personalState = reloaded.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertEquals(reloaded.state.value.hearthVisitDays, decoded.personalState.hearthVisitDays)
    }

    @Test
    fun retired_suffix_scavenger_hidden_for_new_workspace_and_preserved_for_existing_earned_and_restored_backups() {
        val hero = drugHero()
        val legacyRecord = HearthKeepsakeRecord(
            id = "ks_legacy_suffix",
            kind = HearthKeepsakeKind.SUFFIX_SCAVENGER,
            title = HearthKeepsakeKind.SUFFIX_SCAVENGER.defaultTitle,
            story = "Matched a rare random-suffix listing before Auctionator sync retired.",
            characterId = hero.id,
            characterName = hero.name,
            earnedAtEpochMs = sampleNowMs - 86_400_000L
        )

        // 1. Existing stored identifier ("SUFFIX_SCAVENGER") survives backup encode/decode round-trip
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = sampleNowMs,
            preferences = null,
            characters = listOf(hero),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(
                hearthKeepsakes = mapOf(legacyRecord.id to legacyRecord)
            )
        )
        val encoded = PhoneTransferCodec.encodeBundle(bundle)
        assertTrue(encoded.contains("\"SUFFIX_SCAVENGER\""))
        val restored = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        val restoredRecord = restored.personalState.hearthKeepsakes[legacyRecord.id]
        assertNotNull(restoredRecord)
        assertEquals(HearthKeepsakeKind.SUFFIX_SCAVENGER, restoredRecord!!.kind)
        assertEquals(legacyRecord.story, restoredRecord.story)

        // 2. New workspace hides retired SUFFIX_SCAVENGER from active keepsake list and totals;
        //    existing/restored workspace displays the earned record in the Sketchbook.
        val includeLegacy = mutableStateOf(false)
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = hero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(hero.wowClass, true)) {
                    val activeKeepsakes = if (includeLegacy.value) {
                        mapOf(restoredRecord.id to restoredRecord)
                    } else {
                        emptyMap()
                    }
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            campfireMemory = CampfireMemory(hero, null, sampleNowMs - 60_000L, null),
                            hearthKeepsakes = activeKeepsakes
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = sampleNowMs
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // New workspace: pill shows 0/32 (active count only) and Sketchbook hides Suffix Scavenger
        composeRule.onNodeWithTag("campfire_list").performScrollToKey("campfire_prompt_controls")
        composeRule.onNodeWithTag("campfire_sketchbook_keepsake_pill", useUnmergedTree = true)
            .assert(hasAnyDescendant(hasText("0/${HearthKeepsakeKind.activeEntries.size}")))
        composeRule.onNodeWithTag("campfire_sketchbook_btn").performClick()
        composeRule.onNodeWithTag("maru_sketchbook_sheet").assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("hearth_table_keepsakes_header")
        composeRule.onNodeWithText("0 / ${HearthKeepsakeKind.activeEntries.size} unlocked", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_category_economy_ah")
        composeRule.onAllNodesWithTag("sketchbook_keepsake_slot_suffix_scavenger", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("Auctionator", substring = true, useUnmergedTree = true).assertCountEquals(0)

        // Restored/existing workspace: earned Suffix Scavenger record renders and opens its story dialog
        includeLegacy.value = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey("keepsake_${restoredRecord.id}")
        composeRule.onNodeWithTag("sketchbook_keepsake_${restoredRecord.id}", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Appraiser's Brass Loupe", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Matched a rare random-suffix listing", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_keepsake_${restoredRecord.id}", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true).performClick()
    }
}
