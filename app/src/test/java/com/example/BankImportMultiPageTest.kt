package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.screens.BankImport
import com.example.ui.screens.BankScanStepResult
import com.example.ui.screens.decodeBankPages
import com.example.ui.screens.parseBankPage
import com.example.ui.screens.processBankScanInput
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class BankImportMultiPageTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun testCharacter(
        id: String = "char_drug",
        name: String = "Drug"
    ) = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 60,
        averageItemLevel = 55,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun encodeMb2Page(
        page: Int,
        total: Int,
        deltas: List<Int>,
        name: String = "Drug",
        region: String = "EU",
        faction: String = "Horde"
    ): String {
        val encoded = deltas.joinToString(".") { it.toString(36).uppercase() }
        return "MB2|$region|$name|$faction|$page/$total|$encoded"
    }

    @Before
    fun clearBankPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun mb2MultiPage_carriesDeltaAcrossPages_3075Plus5Equals3080() {
        // Page 1 ends at 3075 (100 + 2975 = 3075), Page 2 starts with delta 5 -> 3080
        val page1Raw = encodeMb2Page(page = 1, total = 2, deltas = listOf(100, 2975))
        val page2Raw = encodeMb2Page(page = 2, total = 2, deltas = listOf(5, 10))

        val p1 = parseBankPage(page1Raw)!!
        val p2 = parseBankPage(page2Raw)!!

        // Page 2 alone must not emit delta 5 as item ID 5
        assertTrue(p2.ids.isEmpty())
        assertEquals(listOf(5, 10), p2.tokens)
        assertNull(decodeBankPages(listOf(p1)))

        val decoded = decodeBankPages(listOf(p1, p2))
        assertNotNull(decoded)
        assertEquals(setOf(100, 3075, 3080, 3090), decoded!!.ids)
        assertFalse(5 in decoded.ids)
    }

    @Test
    fun mb2MultiPage_reverseOrderAndRepeatedPage_decodesCleanlyInUiWithoutPartialSave() {
        val page1Raw = encodeMb2Page(page = 1, total = 2, deltas = listOf(100, 2975))
        val page2Raw = encodeMb2Page(page = 2, total = 2, deltas = listOf(5))

        // Queued scan outputs: page 2 first, then page 2 repeated, then page 1
        val scanQueue = ArrayDeque(listOf(page2Raw, page2Raw, page1Raw))
        val savedBatches = mutableListOf<Set<Int>>()
        val hero = testCharacter()

        composeRule.setContent {
            MaruTheme {
                BankImport(
                    character = hero,
                    marked = emptySet(),
                    reagentIdsOverride = setOf(5, 100, 3075, 3080),
                    qrScannerOverride = { onResult -> onResult(scanQueue.removeFirstOrNull()) },
                    onAdd = { additions -> savedBatches.add(additions) }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Open dialog & scan Page 2/2 first (reverse order)
        composeRule.onNodeWithTag("bank_import_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()

        // Must show 1 of 2 pages scanned and NOT save partial results
        composeRule.onNodeWithTag("bank_import_dialog_progress")
            .assertIsDisplayed()
            .assertTextContains("1 of 2 pages scanned.")
        assertTrue(savedBatches.isEmpty())
        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE)
        assertEquals(0L, prefs.getLong(hero.id, 0L))

        // 2. Scan Page 2/2 a second time (repeated page must be harmless)
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bank_import_dialog_progress")
            .assertIsDisplayed()
            .assertTextContains("1 of 2 pages scanned.")
        composeRule.onNodeWithTag("bank_import_dialog_feedback")
            .assertIsDisplayed()
            .assertTextContains("Page 2 already scanned", substring = true)
        assertTrue(savedBatches.isEmpty())
        assertEquals(0L, prefs.getLong(hero.id, 0L))

        // 3. Scan Page 1/2 -> orders 1..2, carries 3075 + 5 -> 3080, saves once
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(setOf(100, 3075, 3080)), savedBatches)
        assertFalse(5 in savedBatches.flatten())
        assertTrue(prefs.getLong(hero.id, 0L) > 0L)
        composeRule.onNodeWithTag("bank_import_feedback")
            .assertIsDisplayed()
            .assertTextContains("2/2 pages", substring = true)
    }

    @Test
    fun leavingHalfwayThrough_neverSavesPartialResults_andReenteringStartsClean() {
        val page1Raw = encodeMb2Page(page = 1, total = 2, deltas = listOf(100, 2975))
        val savedBatches = mutableListOf<Set<Int>>()
        val hero = testCharacter()
        var showBankCard by mutableStateOf(true)

        composeRule.setContent {
            MaruTheme {
                if (showBankCard) {
                    BankImport(
                        character = hero,
                        marked = emptySet(),
                        reagentIdsOverride = setOf(100, 3075, 3080),
                        qrScannerOverride = { onResult -> onResult(page1Raw) },
                        onAdd = { additions -> savedBatches.add(additions) }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Scan only page 1 of 2
        composeRule.onNodeWithTag("bank_import_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("bank_import_dialog_progress")
            .assertTextContains("1 of 2 pages scanned.")
        assertTrue(savedBatches.isEmpty())

        // Leave halfway through (cancel scan and unmount BankImport)
        composeRule.onNodeWithTag("bank_import_cancel_scan_button").performClick()
        composeRule.waitForIdle()
        assertTrue(savedBatches.isEmpty())

        // Scan page 1 again, then leave the screen without cancelling first
        composeRule.onNodeWithTag("bank_import_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_dialog_progress")
            .assertTextContains("1 of 2 pages scanned.")

        showBankCard = false
        composeRule.waitForIdle()

        val prefs = ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE)
        assertTrue(savedBatches.isEmpty())
        assertEquals(0L, prefs.getLong(hero.id, 0L))

        // Re-entering starts fresh with no partial import persisted
        showBankCard = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_open_button").assertIsDisplayed()
        assertTrue(savedBatches.isEmpty())
    }

    @Test
    fun singlePageMb2AndLegacyMb1_preserved() {
        // Single-page MB2
        val singleMb2 = encodeMb2Page(page = 1, total = 1, deltas = listOf(3075, 5))
        val mb2Step = processBankScanInput(emptyList(), singleMb2, "invalid")
        assertTrue(mb2Step is BankScanStepResult.Updated)
        val mb2Complete = (mb2Step as BankScanStepResult.Updated).complete
        assertNotNull(mb2Complete)
        assertEquals(setOf(3075, 3080), mb2Complete!!.ids)

        // Legacy single-page MB1
        val singleMb1 = "MB1|EU|Drug|Horde|1/1|3075,3080"
        val mb1SingleStep = processBankScanInput(emptyList(), singleMb1, "invalid") as BankScanStepResult.Updated
        assertEquals(setOf(3075, 3080), mb1SingleStep.complete!!.ids)

        // Legacy multi-page MB1 (reverse order)
        val mb1Page2 = "MB1|EU|Drug|Horde|2/2|3080,13422"
        val mb1Page1 = "MB1|EU|Drug|Horde|1/2|3075"
        val step1 = processBankScanInput(emptyList(), mb1Page2, "invalid") as BankScanStepResult.Updated
        assertNull(step1.complete)
        assertEquals("1 of 2 pages scanned.", step1.feedbackMessage)

        val step2 = processBankScanInput(step1.rawPages, mb1Page1, "invalid") as BankScanStepResult.Updated
        assertEquals(setOf(3075, 3080, 13422), step2.complete!!.ids)
    }

    @Test
    fun mismatchedPageMidScan_preservesCurrentProgress_andSinglePageMb2ImportsInUi() {
        val page1 = encodeMb2Page(page = 1, total = 2, deltas = listOf(3075))
        val wrongCharPage = encodeMb2Page(page = 2, total = 2, deltas = listOf(5), name = "Otheralt")
        val sameNumDifferentContent = encodeMb2Page(page = 1, total = 2, deltas = listOf(999))

        val step1 = processBankScanInput(emptyList(), page1, "invalid") as BankScanStepResult.Updated
        val rejectedWrongChar = processBankScanInput(step1.rawPages, wrongCharPage, "invalid")
        assertTrue(rejectedWrongChar is BankScanStepResult.Rejected)

        val rejectedDifferentPage1 = processBankScanInput(step1.rawPages, sameNumDifferentContent, "invalid")
        assertTrue(rejectedDifferentPage1 is BankScanStepResult.Rejected)

        // Verify single-page MB2 import works end-to-end in UI
        val singleMb2 = encodeMb2Page(page = 1, total = 1, deltas = listOf(3075, 5))
        val savedBatches = mutableListOf<Set<Int>>()
        composeRule.setContent {
            MaruTheme {
                BankImport(
                    character = testCharacter(),
                    marked = emptySet(),
                    reagentIdsOverride = setOf(3075, 3080),
                    qrScannerOverride = { onResult -> onResult(singleMb2) },
                    onAdd = { savedBatches.add(it) }
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_open_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("bank_import_scan_qr_button").performClick()
        composeRule.waitForIdle()

        assertEquals(listOf(setOf(3075, 3080)), savedBatches)
    }
}
