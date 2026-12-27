package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import com.example.data.CampfireMemory
import com.example.data.EquipmentTenureNarration
import com.example.data.EquipmentTenureRecord
import com.example.data.EquipmentTenureTracker
import com.example.data.HearthCompanion
import com.example.data.MaruDialogue
import com.example.data.MaruGreetingMemory
import com.example.data.RetirementShelf
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What gets a place on the shelf, and what is said about it. Records come from the real tracker. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class RetirementShelfTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val day = 24L * 3_600_000L
    private val start = 1_796_560_000_000L

    private fun item(slot: GearSlot, id: Int, name: String) = EquippedSlotItem(slot, id, name, 38, ItemRarity.RARE)
    private val chest = item(GearSlot.CHEST, 9002, "Test Tunic")
    private val belt = item(GearSlot.WAIST, 9003, "Test Belt")
    private val ravager = item(GearSlot.MAIN_HAND, 7717, "Ravager")
    private val stoneslayer = item(GearSlot.MAIN_HAND, 10837, "Stoneslayer")
    private val fishingPole = item(GearSlot.MAIN_HAND, 6256, "Fishing Pole")

    private fun hero(level: Int, vararg items: EquippedSlotItem, id: String = "toren", name: String = "Toren") = ForeverCharacter(
        id = id, name = name, region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN, spec = "Enhancement", level = level, averageItemLevel = 38,
        equippedItems = items.toList(), sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    /** Syncs each hero on its day, in order. */
    private fun sync(
        vararg looks: Pair<Int, ForeverCharacter>,
        from: Map<String, EquipmentTenureRecord> = emptyMap()
    ): Map<String, EquipmentTenureRecord> {
        var records = from
        var before: Pair<Int, ForeverCharacter>? = null
        looks.forEach { look ->
            records = EquipmentTenureTracker.observeSnapshot(
                existing = records, hero = look.second, previousHero = before?.second,
                observedAtEpochMs = start + look.first * day, isInitialBaseline = before == null,
                previousObservedAtEpochMs = before?.let { start + it.first * day } ?: 0L
            ).updatedRecords
            before = look
        }
        return records
    }

    private val now = hero(46, chest, stoneslayer)
    private val retired = sync(
        0 to hero(37, chest, ravager), 20 to hero(44, chest, ravager), 23 to hero(45, chest, stoneslayer), 25 to now
    )

    private fun names(records: Map<String, EquipmentTenureRecord>, hero: ForeverCharacter) =
        RetirementShelf.of(records.values, hero).map { it.itemName }

    @Test
    fun longWornGear_getsAPlace_onceASecondLookStillShowsItReplaced() {
        assertEquals(listOf("Ravager"), names(retired, now))
        val once = hero(45, chest, stoneslayer)
        assertEquals(
            "one swap isn't a goodbye", emptyList<String>(),
            names(sync(0 to hero(37, chest, ravager), 20 to hero(44, chest, ravager), 23 to once), once)
        )
    }

    @Test
    fun briefGear_andFishingPoles_getNone() {
        val brief = sync(0 to hero(44, chest, ravager), 2 to hero(44, chest, ravager), 3 to hero(44, chest, stoneslayer), 5 to now)
        assertEquals(emptyList<String>(), names(brief, now))
        val fishing = hero(46, chest, fishingPole)
        val away = sync(0 to hero(37, chest, ravager), 20 to hero(44, chest, ravager), 23 to fishing, 25 to fishing)
        assertEquals("fishing replaces nothing", emptyList<String>(), names(away, fishing))
        val pole = retired.values.first { it.itemId == 7717 }.copy(itemId = 6256, itemName = "Fishing Pole")
        assertTrue(RetirementShelf.of(listOf(pole), now).isEmpty())
    }

    @Test
    fun gearThatComesBack_leavesTheShelf() {
        val back = hero(47, chest, ravager)
        val records = sync(25 to now, 30 to back, from = retired)
        assertEquals(emptyList<String>(), names(records, back))
        assertEquals("even before the records catch up", emptyList<String>(), names(retired, back))
    }

    @Test
    fun theShelf_belongsToOneCharacter() {
        assertEquals(emptyList<String>(), names(retired, hero(46, chest, id = "mira", name = "Mira")))
        assertTrue(RetirementShelf.of(retired.values, null).isEmpty())
    }

    @Test
    fun newestRetirement_comesFirst() {
        val last = hero(52, item(GearSlot.CHEST, 9100, "New Tunic"), item(GearSlot.WAIST, 9101, "New Belt"), stoneslayer)
        val records = sync(
            0 to hero(37, chest, belt, ravager), 20 to hero(44, chest, belt, ravager),
            23 to hero(45, chest, belt, stoneslayer), 30 to hero(50, chest, last.equippedItems[1], stoneslayer),
            35 to hero(51, *last.equippedItems.toTypedArray()), 40 to last
        )
        assertEquals(listOf("Test Tunic", "Test Belt", "Ravager"), names(records, last))
    }

    @Test
    fun wording_claimsOnlyWhatWasSeen() {
        val atBaseline = RetirementShelf.of(retired.values, now).single()
        val first = HearthCompanion.formatHearthShortDate(start)
        val last = HearthCompanion.formatHearthShortDate(start + 20 * day)
        assertEquals("Seen across 20 days · Lv 37 to 44", EquipmentTenureNarration.span(atBaseline))
        assertEquals("Already on when first noted, $first · Last seen on $last", EquipmentTenureNarration.dates(atBaseline))
        assertEquals("First noted $first · Last seen on $last", EquipmentTenureNarration.dates(atBaseline.copy(wasPresentAtBaseline = false)))
        assertTrue(EquipmentTenureNarration.span(atBaseline.copy(returnCount = 1)).endsWith("came off and went back on in between"))
        assertEquals(
            "Stoneslayer was in its place at level 45, and Ravager was still off at 1 later check-in.",
            EquipmentTenureNarration.replacement(atBaseline)
        )
    }

    @Test
    fun maru_speaksSeldom_neverRepeatsSoon_andThenRunsOut() {
        var history = MaruGreetingMemory()
        val said = (0 until 58).mapNotNull { d ->
            val at = start + d * day
            RetirementShelf.line(history, at)?.also {
                history = history.recordPresentation(RetirementShelf.record(it, now, history, at))
                assertNull("not twice in a row", RetirementShelf.line(history, at + 1))
            }?.id
        }
        assertEquals(MaruDialogue.retirementShelf.size, said.size)
        assertEquals(said.size, said.toSet().size)
        assertNotNull(RetirementShelf.line(history, start + 61 * day))
        assertTrue("opening a shelf is not Maru speaking up", history.presentations.none { it.kind.isPrimary })
    }

    // --- In the Sketchbook ---

    private fun show(
        shelf: List<EquipmentTenureRecord>,
        filterByHero: Boolean = true,
        openKeepsakesTab: Boolean = true,
        onOpen: () -> String? = { null }
    ) {
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                MaruSketchbookSheet(
                    memories = emptyList(), activeCharacter = now, marketItems = emptyMap(), marketPoolLabel = "EU Normal · Horde",
                    nowMs = start, reducedMotion = true, onInspectGearSketch = {}, filterByActiveHero = filterByHero,
                    retiredGear = shelf, onOpenRetirementShelf = onOpen, onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()
        if (openKeepsakesTab) {
            composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
            composeRule.waitForIdle()
        }
    }

    private fun scrollTo(key: String) {
        composeRule.onNodeWithTag("sketchbook_lazy_list").performScrollToKey(key)
        composeRule.waitForIdle()
    }

    @Test
    fun theShelf_isOneClosedRow_untilItIsOpened() {
        var opened = 0
        show(RetirementShelf.of(retired.values, now), openKeepsakesTab = false) { opened++; "I don't throw things out." }
        // Not shown on Story (default) or Pages — lives under Keepsakes.
        assertFalse(isShelfListed())
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()

        scrollTo("retirement_shelf")
        composeRule.onAllNodesWithTag("sketchbook_retired_7717").assertCountEquals(0)
        assertEquals(0, opened)

        composeRule.onNodeWithTag("sketchbook_retirement_shelf").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sketchbook_retirement_shelf_line", useUnmergedTree = true).assertTextEquals("I don't throw things out.")
        scrollTo("retired_${retired.values.first { it.itemId == 7717 }.key}")
        composeRule.onNodeWithText("Ravager").assertIsDisplayed()
        composeRule.onNodeWithText("Seen across 20 days · Lv 37 to 44").assertExists()

        scrollTo("retirement_shelf")
        composeRule.onNodeWithTag("sketchbook_retirement_shelf").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("sketchbook_retired_7717").assertCountEquals(0)
        assertEquals("closing says nothing", 1, opened)
    }

    @Test
    fun anEmptyShelf_isNotThere() {
        show(emptyList())
        assertFalse(isShelfListed())
    }

    @Test
    fun theSharedView_hasNoShelf() {
        show(RetirementShelf.of(retired.values, now), filterByHero = false)
        assertFalse(isShelfListed())
    }

    private fun isShelfListed() = runCatching { scrollTo("retirement_shelf") }.isSuccess
}
