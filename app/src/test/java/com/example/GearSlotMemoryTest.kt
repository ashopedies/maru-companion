package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.ConnectivityManager
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireMemory
import com.example.data.GearSlotHistoryResolver
import com.example.data.HearthCompanion
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.data.TransferPreferences
import com.example.data.mergePersonalStateIdempotent
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.SimConfig
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.buildEquippedItemSheetData
import com.example.ui.components.buildImmutableSketchComparisonSheetData
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.screens.ArmoryScreen
import com.example.ui.theme.MaruTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-rGB-w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GearSlotMemoryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var originalLocale: Locale
    private lateinit var originalTimeZone: TimeZone

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        originalTimeZone = TimeZone.getDefault()
        Locale.setDefault(Locale.UK)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
        TimeZone.setDefault(originalTimeZone)
    }

    private fun utcDateMs(year: Int, monthZeroBased: Int, day: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            set(year, monthZeroBased, day, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private val dec1Ms get() = utcDateMs(2026, Calendar.DECEMBER, 1)
    private val dec8Ms get() = utcDateMs(2026, Calendar.DECEMBER, 8)
    private val dec15Ms get() = utcDateMs(2026, Calendar.DECEMBER, 15)
    private val dec18Ms get() = utcDateMs(2026, Calendar.DECEMBER, 18)

    private val greaterMagicWand = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 11288,
        name = "Greater Magic Wand",
        itemLevel = 18,
        rarity = ItemRarity.UNCOMMON,
        stats = CharacterStats(weaponDps = 17.5)
    )

    private val excavationRod = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 5246,
        name = "Excavation Rod",
        itemLevel = 26,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(intellect = 4.0, spirit = 5.0, weaponDps = 27.9)
    )

    private val gravestoneScepter = EquippedSlotItem(
        slot = GearSlot.RANGED,
        itemId = 7001,
        name = "Gravestone Scepter",
        itemLevel = 34,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(intellect = 6.0, spirit = 6.0, spellPower = 7.0, weaponDps = 32.1)
    )

    private val ravagerAxe = EquippedSlotItem(
        slot = GearSlot.MAIN_HAND,
        itemId = 7717,
        name = "Ravager",
        itemLevel = 42,
        rarity = ItemRarity.RARE,
        stats = CharacterStats(strength = 12.0, weaponDps = 35.8)
    )

    private val kangAxe = EquippedSlotItem(
        slot = GearSlot.MAIN_HAND,
        itemId = 2291,
        name = "Kang the Decapitator",
        itemLevel = 49,
        rarity = ItemRarity.EPIC,
        stats = CharacterStats(strength = 18.0, stamina = 12.0, weaponDps = 45.2)
    )

    private fun witaHero(wand: EquippedSlotItem, extra: List<EquippedSlotItem> = emptyList()) = ForeverCharacter(
        id = "wita_pargur",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 28,
        averageItemLevel = 29,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(wand) + extra
    )

    private fun drugHero(weapon: EquippedSlotItem = kangAxe) = ForeverCharacter(
        id = "drug_freeyth",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 49,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(weapon)
    )

    private fun buildWitaMemories(): Pair<List<SketchbookMemoryRecord>, CampfireMemory> {
        val cfg = SimConfig(leveling = true, levelingMode = true)
        val baseline = witaHero(greaterMagicWand)
        val afterFirst = witaHero(excavationRod)
        val afterSecond = witaHero(gravestoneScepter)

        val delta1 = CampfireMemory(latest = afterFirst, previous = baseline, observed = dec8Ms)
        val (mems1, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = delta1,
            config = cfg,
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )

        val delta2 = CampfireMemory(latest = afterSecond, previous = afterFirst, observed = dec15Ms)
        val (mems2, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = delta2,
            config = cfg,
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )

        // Unchanged sync must add zero records.
        val unchanged = CampfireMemory(latest = afterSecond, previous = afterSecond, observed = dec18Ms)
        val (memsUnchanged, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = unchanged,
            config = cfg,
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertTrue("Unchanged sync must produce zero memories", memsUnchanged.isEmpty())

        return (mems2 + mems1) to delta2
    }

    private fun buildDrugMemories(): List<SketchbookMemoryRecord> {
        val cfg = SimConfig(leveling = true, levelingMode = true)
        val delta = CampfireMemory(
            latest = drugHero(kangAxe),
            previous = drugHero(ravagerAxe),
            observed = dec15Ms
        )
        return HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = delta,
            config = cfg,
            intent = CharacterPlayIntent.AUTO,
            savedProfile = null,
            marketItems = emptyMap()
        ).first
    }

    private fun capturePreviewPng(fileName: String) {
        composeRule.waitForIdle()
        var root: File? = File(System.getProperty("user.dir") ?: ".")
        while (root != null && !File(root, "settings.gradle.kts").exists()) {
            root = root.parentFile
        }
        val baseDir = root?.let { File(it, ".aistudio") } ?: File("/app/applet/.aistudio")
        val outDir = File(baseDir, "artifacts/brain/4a75e026-0511-4853-b995-cfe7e140a491/renders")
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
    fun wita_wand_progression_shows_latest_first_expands_earlier_once_and_keeps_drug_separate() {
        val (witaMems, witaLatestDelta) = buildWitaMemories()
        val drugMems = buildDrugMemories()
        val allMems = witaMems + drugMems
        val wita = witaHero(gravestoneScepter)
        val drug = drugHero(kangAxe)

        // Verify character separation at resolver level
        val witaHistory = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = wita,
            slot = GearSlot.RANGED,
            sketchbookMemories = allMems,
            campfireMemory = witaLatestDelta
        )
        assertNotNull(witaHistory)
        assertEquals(2, witaHistory!!.entries.size)
        assertEquals("Excavation Rod → Gravestone Scepter", witaHistory.entries[0].transitionLine)
        assertEquals("First observed 15 December", witaHistory.entries[0].firstObservedLabel(Locale.UK))
        assertEquals("Greater Magic Wand → Excavation Rod", witaHistory.entries[1].transitionLine)
        assertEquals("First observed 8 December", witaHistory.entries[1].firstObservedLabel(Locale.UK))

        val drugWandHistory = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = drug,
            slot = GearSlot.RANGED,
            sketchbookMemories = allMems
        )
        assertNull("Drug Freeyth must never see Wita's wand history", drugWandHistory)

        val drugMainHandHistory = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = drug,
            slot = GearSlot.MAIN_HAND,
            sketchbookMemories = allMems
        )
        assertNotNull(drugMainHandHistory)
        assertEquals(1, drugMainHandHistory!!.entries.size)
        assertEquals("Ravager → Kang the Decapitator", drugMainHandHistory.entries[0].transitionLine)

        // Render Wita's equipped wand sheet directly at 360dp phone width and capture preview
        val sheetData = buildEquippedItemSheetData(
            equipped = gravestoneScepter,
            marketPoolLabel = "EU Normal · Horde",
            nowMs = dec18Ms,
            slotHistory = witaHistory
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalMaruMascot provides MaruMascotContext(activeClass = WowClass.PRIEST, matchClassLook = true)
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MaruItemDetailSheetContent(
                            data = sheetData,
                            showCompare = false,
                            onToggleCompare = {},
                            onClose = {}
                        )
                    }
                }
            }
        }

        // Current item stats & main action come BEFORE Slot history
        val statsBounds = composeRule.onNodeWithTag("item_sheet_base_facts").getUnclippedBoundsInRoot()
        val actionBounds = composeRule.onNodeWithTag("item_sheet_close_button").getUnclippedBoundsInRoot()
        val historyBounds = composeRule.onNodeWithTag("item_sheet_slot_history").getUnclippedBoundsInRoot()
        assertTrue("Current item stats must appear above main action", statsBounds.top < actionBounds.top)
        assertTrue("Current item main action must appear above Slot history", actionBounds.bottom <= historyBounds.top + androidx.compose.ui.unit.Dp(4f))

        // Most recent change shown in one readable line + First observed date
        composeRule.onNodeWithTag("item_sheet_slot_history").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Excavation Rod → Gravestone Scepter").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 15 December").assertIsDisplayed()
        // Earlier change is collapsed initially
        composeRule.onAllNodesWithText("Greater Magic Wand → Excavation Rod").assertCountEquals(0)

        capturePreviewPng("wita_equipped_wand_sheet_360dp.png")

        // Expand in place -> reveals Greater Magic Wand → Excavation Rod exactly once
        composeRule.onNodeWithTag("slot_history_expand_button").performScrollTo().performClick()
        composeRule.onAllNodesWithText("Greater Magic Wand → Excavation Rod").assertCountEquals(1)
        composeRule.onNodeWithText("Greater Magic Wand → Excavation Rod").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("First observed 8 December").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun baseline_only_character_omits_slot_history_and_ah_offer_creates_no_history() {
        val witaBaseline = witaHero(greaterMagicWand)
        val noHistory = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = witaBaseline,
            slot = GearSlot.RANGED,
            sketchbookMemories = emptyList(),
            campfireMemory = CampfireMemory(latest = witaBaseline, previous = null, observed = dec8Ms)
        )
        assertNull("Baseline without observed change must omit Slot history", noHistory)

        // AH offer preview must never carry or create slot history
        val offer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 13064,
                name = "Jaina's Firestarter",
                slot = GearSlot.RANGED,
                itemLevel = 42,
                requiredLevel = 37,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "World drop",
                bossOrQuestName = "World drop",
                suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
                expectedOutscaleLevel = 52,
                stats = CharacterStats(intellect = 5.0, weaponDps = 41.2)
            ),
            currentItemName = "Greater Magic Wand",
            metricDelta = 18.4,
            pctGain = 24.0,
            metricUnit = "pts",
            longevityLabel = "15 levels",
            ahPriceCopper = 85_000L,
            copperPerDps = 4_600L
        )
        val offerSheet = buildUpgradeOfferSheetData(
            offer = offer,
            character = witaBaseline,
            marketPoolLabel = "EU Normal · Horde",
            observedAtEpochMs = dec15Ms,
            profileLabel = "Shadow Priest"
        )
        assertNull("AH offer preview must never attach slot history", offerSheet.slotHistory)

        val baselineSheet = buildEquippedItemSheetData(
            equipped = greaterMagicWand,
            marketPoolLabel = "EU Normal · Horde",
            nowMs = dec15Ms,
            slotHistory = noHistory
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MaruItemDetailSheetContent(
                        data = baselineSheet,
                        showCompare = false,
                        onToggleCompare = {},
                        onClose = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("item_sheet_base_facts").assertIsDisplayed()
        composeRule.onAllNodesWithTag("item_sheet_slot_history").assertCountEquals(0)
    }

    @Test
    fun gap_honesty_paired_slots_repeated_imports_and_older_backups_are_trustworthy() {
        val wita = witaHero(gravestoneScepter)
        val charKey = CampfireMemory.key(wita)

        // 1. Gap honesty: A -> B on Dec 1, C -> D on Dec 15 (must NEVER invent B -> C)
        val wandA = EquippedSlotItem(GearSlot.RANGED, 11287, "Lesser Magic Wand", 10, ItemRarity.UNCOMMON)
        val wandB = greaterMagicWand
        val wandC = excavationRod
        val wandD = gravestoneScepter

        val gapMems = listOf(
            SketchbookMemoryRecord(
                id = "gap_1",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec1Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Wita equipped Greater Magic Wand",
                caption = "",
                incomingItem = wandB,
                outgoingItem = wandA
            ),
            SketchbookMemoryRecord(
                id = "gap_2",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec15Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Wita equipped Gravestone Scepter",
                caption = "",
                incomingItem = wandD,
                outgoingItem = wandC
            )
        )
        val gapHistory = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = wita,
            slot = GearSlot.RANGED,
            sketchbookMemories = gapMems
        )
        assertNotNull(gapHistory)
        assertEquals(2, gapHistory!!.entries.size)
        assertEquals("Excavation Rod → Gravestone Scepter", gapHistory.entries[0].transitionLine)
        assertEquals("Lesser Magic Wand → Greater Magic Wand", gapHistory.entries[1].transitionLine)

        // 2. Paired slots: ring reorder [A, B] -> [B, A] yields ZERO changes; [A, B] -> [B, C] yields A -> C once
        val ringA = EquippedSlotItem(GearSlot.FINGER1, 1001, "Band of the Owl", 24, ItemRarity.UNCOMMON)
        val ringB = EquippedSlotItem(GearSlot.FINGER2, 1002, "Seal of Sylvanas", 28, ItemRarity.RARE)
        val ringAIn2 = ringA.copy(slot = GearSlot.FINGER2)
        val ringBIn1 = ringB.copy(slot = GearSlot.FINGER1)
        val ringCIn2 = EquippedSlotItem(GearSlot.FINGER2, 1003, "Ring of Precision", 33, ItemRarity.RARE)

        val beforeRings = witaHero(gravestoneScepter, listOf(ringA, ringB))
        val reorderedRings = witaHero(gravestoneScepter, listOf(ringBIn1, ringAIn2))
        val replacedRings = witaHero(gravestoneScepter, listOf(ringBIn1, ringCIn2))

        val reorderDelta = CampfireMemory(latest = reorderedRings, previous = beforeRings, observed = dec8Ms)
        assertTrue("Paired ring reorder must emit zero changes", reorderDelta.resolvedChanges().isEmpty())

        // Even if an older/corrupt backup recorded opposite simultaneous ring swaps, resolver cancels them out!
        val legacyOppositeReorder = listOf(
            SketchbookMemoryRecord(
                id = "legacy_r1",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec8Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Reorder 1",
                caption = "",
                incomingItem = ringBIn1,
                outgoingItem = ringA
            ),
            SketchbookMemoryRecord(
                id = "legacy_r2",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec8Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Reorder 2",
                caption = "",
                incomingItem = ringAIn2,
                outgoingItem = ringB
            )
        )
        assertNull(
            "Opposite simultaneous paired-ring records must cancel to no history",
            GearSlotHistoryResolver.resolveForCharacterSlot(wita, GearSlot.FINGER1, legacyOppositeReorder)
        )

        val replaceDelta = CampfireMemory(latest = replacedRings, previous = beforeRings, observed = dec15Ms)
        val (ringMems, _) = HearthCompanion.recordMemoryFromGearDelta(
            gearMemory = replaceDelta,
            config = SimConfig(leveling = true, levelingMode = true),
            intent = CharacterPlayIntent.SOLO_DAMAGE,
            savedProfile = null,
            marketItems = emptyMap()
        )
        assertEquals(1, ringMems.size)
        val ring1Hist = GearSlotHistoryResolver.resolveForCharacterSlot(wita, GearSlot.FINGER1, ringMems)
        val ring2Hist = GearSlotHistoryResolver.resolveForCharacterSlot(wita, GearSlot.FINGER2, ringMems)
        assertEquals(1, ring1Hist!!.entries.size)
        assertEquals(1, ring2Hist!!.entries.size)
        assertEquals("Band of the Owl → Ring of Precision", ring1Hist.entries[0].transitionLine)

        // 3. Repeated backup imports must never duplicate entries
        val (witaMems, witaDelta) = buildWitaMemories()
        val initialPersonal = PersonalLocalState(
            campfire = mapOf(charKey to witaDelta),
            sketchbookMemories = witaMems
        )
        val json = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = dec18Ms,
                preferences = TransferPreferences(
                    defaultRegion = WowRegion.EU.code,
                    defaultRuleset = WowRuleset.Normal.apiName,
                    defaultFaction = WowFaction.HORDE.name,
                    activeCharacterId = wita.id,
                    updatedAtEpochMs = dec18Ms
                ),
                characters = listOf(wita),
                simProfiles = emptyList(),
                personalState = initialPersonal
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(json).getOrThrow()
        val importedOnce = mergePersonalStateIdempotent(initialPersonal, decoded.personalState)
        val importedTwice = mergePersonalStateIdempotent(importedOnce, decoded.personalState)
        assertEquals(2, importedTwice.sketchbookMemories.count { it.kind == SketchbookMemoryKind.GEAR_CHANGE })

        // 4. Older backup with ONLY CampfireMemory (empty sketchbookMemories) + partial fields
        val olderBackupHist = GearSlotHistoryResolver.resolveForCharacterSlot(
            character = wita,
            slot = GearSlot.RANGED,
            sketchbookMemories = emptyList(),
            campfireMemory = witaDelta
        )
        assertNotNull(olderBackupHist)
        assertEquals(1, olderBackupHist!!.entries.size)
        assertEquals("Excavation Rod → Gravestone Scepter", olderBackupHist.entries[0].transitionLine)

        val partialCorruptMems = listOf(
            // Missing incomingItem -> safely ignored
            SketchbookMemoryRecord(
                id = "corrupt_no_incoming",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec8Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Corrupt",
                caption = "",
                incomingItem = null,
                outgoingItem = greaterMagicWand
            ),
            // Missing outgoingItem -> safely shows only what is established ("Equipped Excavation Rod")
            SketchbookMemoryRecord(
                id = "partial_no_outgoing",
                characterId = wita.id,
                characterKey = charKey,
                characterName = wita.name,
                wowClass = WowClass.PRIEST,
                observedAtEpochMs = dec8Ms,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = "Partial",
                caption = "",
                incomingItem = excavationRod,
                outgoingItem = null
            )
        )
        val partialHist = GearSlotHistoryResolver.resolveForCharacterSlot(wita, GearSlot.RANGED, partialCorruptMems)
        assertNotNull(partialHist)
        assertEquals(1, partialHist!!.entries.size)
        assertEquals("Equipped Excavation Rod", partialHist.entries[0].transitionLine)
    }

    @Test
    fun sketchbook_memory_detail_uses_original_character_shows_reaction_below_date_and_expands_slot_history() {
        val (witaMems, witaDelta) = buildWitaMemories()
        val drugMems = buildDrugMemories()
        val allMems = witaMems + drugMems
        val latestWitaSketch = witaMems.first { it.incomingItem?.itemId == gravestoneScepter.itemId }

        // Even while Drug Freeyth is the active character in Gear, opening Wita's sketch resolves Wita's wand history!
        val sketchSheet = buildImmutableSketchComparisonSheetData(
            sketch = latestWitaSketch,
            marketItems = emptyMap(),
            marketPoolLabel = "EU Normal · Horde",
            nowMs = dec18Ms,
            allMemories = allMems,
            campfireMemoryForCharacter = witaDelta
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalMaruMascot provides MaruMascotContext(activeClass = WowClass.SHAMAN, matchClassLook = true)
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        var showCompare by remember { mutableStateOf(true) }
                        MaruItemDetailSheetContent(
                            data = sketchSheet,
                            showCompare = showCompare,
                            onToggleCompare = { showCompare = it },
                            onClose = {}
                        )
                    }
                }
            }
        }

        // Before-and-after names and First observed date visible ABOVE Maru's single dry reaction
        val transitionBounds = composeRule.onNodeWithTag("sketch_detail_transition_line").getUnclippedBoundsInRoot()
        val dateBounds = composeRule.onNodeWithTag("sketch_detail_first_observed").getUnclippedBoundsInRoot()
        val reactionBounds = composeRule.onNodeWithTag("sketch_detail_maru_reaction").getUnclippedBoundsInRoot()
        assertTrue("Transition names must sit above First observed date", transitionBounds.top < dateBounds.top)
        assertTrue("First observed date must sit above Maru's dry reaction", dateBounds.bottom <= reactionBounds.top + androidx.compose.ui.unit.Dp(12f))

        composeRule.onNodeWithText("Excavation Rod → Gravestone Scepter").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 15 December").assertIsDisplayed()
        composeRule.onNodeWithText("The old wand had a good run.").assertIsDisplayed()
        composeRule.onNodeWithTag("sketch_detail_view_slot_history_button").assertIsDisplayed()

        // Expand View slot history in place and capture phone preview!
        composeRule.onNodeWithTag("sketch_detail_view_slot_history_button").performClick()
        composeRule.onNodeWithTag("sketch_detail_slot_history_list").assertIsDisplayed()
        composeRule.onNodeWithText("Greater Magic Wand → Excavation Rod").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 8 December").assertIsDisplayed()
        // Never leaks Drug Freeyth's history
        composeRule.onAllNodesWithText("Ravager → Kang the Decapitator").assertCountEquals(0)

        capturePreviewPng("wita_sketchbook_memory_detail_360dp.png")
    }

    @Test
    fun missing_predecessor_uses_neutral_reaction_without_implying_empty_slot_while_wand_swap_keeps_old_wand_line() {
        val wita = witaHero(excavationRod)
        val charKey = CampfireMemory.key(wita)

        // Direct resolver check for both wands and non-wand gear when predecessor is missing
        assertEquals(
            "That one looks familiar.",
            GearSlotHistoryResolver.dryReactionForGearChange(
                slot = GearSlot.RANGED,
                wowClass = WowClass.PRIEST,
                outgoingItem = null,
                incomingItem = excavationRod
            )
        )
        assertEquals(
            "That one looks familiar.",
            GearSlotHistoryResolver.dryReactionForGearChange(
                slot = GearSlot.MAIN_HAND,
                wowClass = WowClass.SHAMAN,
                outgoingItem = null,
                incomingItem = kangAxe
            )
        )
        assertEquals(
            "The old wand had a good run.",
            GearSlotHistoryResolver.dryReactionForGearChange(
                slot = GearSlot.RANGED,
                wowClass = WowClass.PRIEST,
                outgoingItem = greaterMagicWand,
                incomingItem = excavationRod
            )
        )

        val partialWandMemory = SketchbookMemoryRecord(
            id = "wita_excavation_no_prev",
            characterId = wita.id,
            characterKey = charKey,
            characterName = wita.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = dec8Ms,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Wita equipped Excavation Rod",
            caption = "",
            incomingItem = excavationRod,
            outgoingItem = null
        )
        val recordedWandSwap = SketchbookMemoryRecord(
            id = "wita_wand_swap",
            characterId = wita.id,
            characterKey = charKey,
            characterName = wita.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = dec8Ms,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Greater Magic Wand -> Excavation Rod",
            caption = "",
            incomingItem = excavationRod,
            outgoingItem = greaterMagicWand
        )

        var activeSketch by mutableStateOf(partialWandMemory)
        composeRule.setContent {
            val sheetData = remember(activeSketch) {
                buildImmutableSketchComparisonSheetData(
                    sketch = activeSketch,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = dec18Ms,
                    allMemories = listOf(activeSketch),
                    campfireMemoryForCharacter = null
                )
            }
            MaruTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalMaruMascot provides MaruMascotContext(activeClass = WowClass.PRIEST, matchClassLook = true)
                ) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MaruItemDetailSheetContent(
                            data = sheetData,
                            showCompare = true,
                            onToggleCompare = {},
                            onClose = {}
                        )
                    }
                }
            }
        }

        // Case 1: Excavation Rod with no saved predecessor keeps "Equipped Excavation Rod" + observed date,
        // uses neutral reaction, and never implies the wand slot was empty.
        composeRule.onNodeWithTag("sketch_detail_transition_line").assertIsDisplayed()
        composeRule.onNodeWithText("Equipped Excavation Rod").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 8 December").assertIsDisplayed()
        composeRule.onNodeWithText("That one looks familiar.").assertIsDisplayed()
        composeRule.onAllNodesWithText("A wand at last.", substring = true).assertCountEquals(0)
        composeRule.onAllNodesWithText("empty slot", substring = true, ignoreCase = true).assertCountEquals(0)

        // Case 2: Recorded Greater Magic Wand -> Excavation Rod swap keeps "The old wand had a good run."
        activeSketch = recordedWandSwap
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Greater Magic Wand → Excavation Rod").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 8 December").assertIsDisplayed()
        composeRule.onNodeWithText("The old wand had a good run.").assertIsDisplayed()
    }

    @Test
    fun offline_airplane_mode_opens_saved_slot_history_from_armory_tap() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        Shadows.shadowOf(cm).setActiveNetworkInfo(null)

        val store = SharedPreferencesPersonalStore(context)
        val (witaMems, witaDelta) = buildWitaMemories()
        store.recordSketchbookMemories(witaMems)

        // Reload fresh from SharedPreferences to verify offline persistence
        val reloaded = SharedPreferencesPersonalStore(context).state.value
        val wita = witaHero(gravestoneScepter)
        val uiState = MaruUiState(
            characters = listOf(wita),
            activeCharacter = wita,
            campfireMemory = witaDelta,
            campfireMemoriesByKey = mapOf(CampfireMemory.key(wita) to witaDelta),
            sketchbookMemories = reloaded.sketchbookMemories,
            isLiveMarketApi = false
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CompositionLocalProvider(
                    LocalMaruMascot provides MaruMascotContext(activeClass = WowClass.PRIEST, matchClassLook = true)
                ) {
                    ArmoryScreen(
                        uiState = uiState,
                        onSelectCharacter = {},
                        onDeleteCharacter = {},
                        onPreviewArmoryUrl = {},
                        onConfirmMarket = {},
                        onConfirmSaveArmoryPreview = {},
                        onSaveArmoryLinkOnly = { Result.success(Unit) },
                        onDismissArmoryPreview = {},
                        onRefreshSavedArmory = {},
                        onImportText = {},
                        onUpdateRegionRulesetFaction = { _, _, _ -> },
                        onOpenSimTab = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("armory_lazy_column").performScrollToKey("active_character_sheet")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("armory_gear_slot_ranged").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_sheet_slot_history").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Excavation Rod → Gravestone Scepter").assertIsDisplayed()
        composeRule.onNodeWithText("First observed 15 December").assertIsDisplayed()
    }

    @Test
    fun narrow_phone_with_large_system_text_wraps_long_names_and_keeps_main_action_reachable() {
        val longOld = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 19001,
            name = "Masterwork Enchanted Obsidian Wand of the Frozen Wasteland",
            itemLevel = 48,
            rarity = ItemRarity.RARE,
            stats = CharacterStats(intellect = 6.0, weaponDps = 44.0)
        )
        val longNew = EquippedSlotItem(
            slot = GearSlot.RANGED,
            itemId = 19002,
            name = "Grand Marshal's Spellweaver Stave of Endless Twilight",
            itemLevel = 60,
            rarity = ItemRarity.EPIC,
            stats = CharacterStats(intellect = 14.0, spellPower = 26.0, weaponDps = 62.5)
        )
        val wita = witaHero(longNew)
        val charKey = CampfireMemory.key(wita)
        val mem = SketchbookMemoryRecord(
            id = "long_name_swap",
            characterId = wita.id,
            characterKey = charKey,
            characterName = wita.name,
            wowClass = WowClass.PRIEST,
            observedAtEpochMs = dec15Ms,
            kind = SketchbookMemoryKind.GEAR_CHANGE,
            headline = "Wita equipped long wand",
            caption = "",
            incomingItem = longNew,
            outgoingItem = longOld
        )
        val history = GearSlotHistoryResolver.resolveForCharacterSlot(wita, GearSlot.RANGED, listOf(mem))
        val sheetData = buildEquippedItemSheetData(
            equipped = longNew,
            marketPoolLabel = "EU Normal · Horde",
            nowMs = dec18Ms,
            slotHistory = history
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.4f)
            ) {
                MaruTheme(darkTheme = true) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MaruItemDetailSheetContent(
                            data = sheetData,
                            showCompare = false,
                            onToggleCompare = {},
                            onClose = {}
                        )
                    }
                }
            }
        }

        // Compare layout order at the same scroll position: main action precedes Slot history even at 1.4x fontScale
        val actionNode = composeRule.onNodeWithTag("item_sheet_close_button")
        val historyNode = composeRule.onNodeWithTag("item_sheet_slot_history")
        val actionBounds = actionNode.getUnclippedBoundsInRoot()
        val historyBounds = historyNode.getUnclippedBoundsInRoot()
        assertTrue("Main action must precede Slot history even at 1.4x fontScale", actionBounds.bottom <= historyBounds.top + androidx.compose.ui.unit.Dp(4f))

        actionNode.performScrollTo().assertIsDisplayed()
        historyNode.performScrollTo().assertIsDisplayed()

        // Long names wrap legibly across multiple lines inside the 360dp viewport
        val transitionNode = composeRule.onNode(
            hasText("Masterwork Enchanted Obsidian Wand of the Frozen Wasteland → Grand Marshal's Spellweaver Stave of Endless Twilight") and
                hasAnyAncestor(hasTestTag("item_sheet_slot_history"))
        )
        transitionNode.performScrollTo().assertIsDisplayed()
        val wrappedBounds = transitionNode.getUnclippedBoundsInRoot()
        assertTrue(
            "Long transition text should wrap across multiple lines instead of clipping to a single line",
            (wrappedBounds.bottom - wrappedBounds.top).value >= 56f
        )
    }
}
