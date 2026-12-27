package com.example.advisor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.MaruBottomBar
import com.example.MaruSideRail
import com.example.domain.ItemRarity
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.screens.AskMaruScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruNavigationAndUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bottomBarAndSideRail_hideAskMaruWhenDisabled_andShowFifthTabWhenEnabled() {
        var enabled by mutableStateOf(false)
        var selectedTab by mutableStateOf(MaruTab.CAMPFIRE)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it },
                    askMaruEnabled = enabled
                )
            }
        }

        // Disabled: exact 4-tab layout
        composeRule.onNodeWithTag("nav_tab_ask_maru").assertDoesNotExist()
        composeRule.onNodeWithTag("nav_tab_campfire").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed()

        // Enabled: 5th tab appears
        enabled = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("nav_tab_ask_maru").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_ask_maru").performClick()
        assertEquals(MaruTab.ASK_MARU, selectedTab)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h740dp-mdpi")
    fun narrowScreen_shortensLabelToMaru_whilePreservingAskMaruAccessibilityLabel() {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruBottomBar(
                    selectedTab = MaruTab.ASK_MARU,
                    onSelectTab = {},
                    askMaruEnabled = true
                )
            }
        }

        val node = composeRule.onNodeWithTag("nav_tab_ask_maru").fetchSemanticsNode()
        val texts = node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }
        val descriptions = node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
        assertEquals(listOf("Maru"), texts)
        assertTrue("Full Ask Maru accessibility label must be preserved: $descriptions", descriptions.contains("Ask Maru"))
    }

    @Test
    fun sideRail_showsFifthTabWhenEnabled() {
        composeRule.setContent {
            MaruTheme(darkTheme = false) {
                MaruSideRail(
                    selectedTab = MaruTab.ASK_MARU,
                    onSelectTab = {},
                    askMaruEnabled = true
                )
            }
        }
        composeRule.onNodeWithTag("rail_tab_ask_maru").assertIsDisplayed()
    }

    @Test
    fun askMaruScreen_setupState_showsSettingsCtaWhenNoKey() {
        var openedSettings = false
        val state = MaruUiState(
            askMaru = AskMaruUiState(isEnabled = true, hasApiKey = false)
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                AskMaruScreen(
                    uiState = state,
                    onDraftChange = {},
                    onSendMessage = {},
                    onStopRequest = {},
                    onRetryMessage = {},
                    onClearConversation = {},
                    onClearFocus = {},
                    onOpenSettings = { openedSettings = true },
                    onInspectMarketItem = {}
                )
            }
        }
        composeRule.onNodeWithTag("ask_maru_setup_state").assertIsDisplayed()
        composeRule.onNodeWithTag("ask_maru_open_settings_cta").performClick()
        assertTrue(openedSettings)
    }

    @Test
    fun askMaruScreen_activeChat_expandsWhatMaruKnows_clicksVerifiedChip_andConfirmsClear() {
        var inspectedItemId: Int? = null
        var cleared = false
        val state = MaruUiState(
            askMaru = AskMaruUiState(
                isEnabled = true,
                hasApiKey = true,
                knowledgeSummary = AskMaruKnowledgeSummary(
                    characterLabel = "Toren · Lv 60 Shaman",
                    realmLabel = "Europe · Normal · Horde",
                    sources = listOf(
                        AskMaruKnownSource("Market Snapshot", "12 items · 10m ago", isAvailable = true)
                    )
                ),
                messages = listOf(
                    AskMaruMessage(
                        id = "u1",
                        role = AskMaruMessageRole.USER,
                        text = "What craft looks clean?"
                    ),
                    AskMaruMessage(
                        id = "m1",
                        role = AskMaruMessageRole.MARU,
                        text = "Major Mana Potion looks solid.",
                        answer = AskMaruValidatedAnswer(
                            headline = "Major Mana Potion leads today",
                            summary = "Clean margin against current local prices.",
                            itemRefs = listOf(
                                AskMaruItemRef(
                                    itemId = 13444,
                                    name = "Major Mana Potion",
                                    rarity = ItemRarity.COMMON,
                                    localBadge = "3g"
                                )
                            )
                        ),
                        modelShortBadge = "Helium"
                    )
                )
            )
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                AskMaruScreen(
                    uiState = state,
                    onDraftChange = {},
                    onSendMessage = {},
                    onStopRequest = {},
                    onRetryMessage = {},
                    onClearConversation = { cleared = true },
                    onClearFocus = {},
                    onOpenSettings = {},
                    onInspectMarketItem = { inspectedItemId = it }
                )
            }
        }

        // Expand What Maru knows
        composeRule.onNodeWithTag("what_maru_knows_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("ask_maru_knowledge_toggle").performClick()
        composeRule.onNodeWithTag("what_maru_knows_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Market Snapshot").assertIsDisplayed()

        // The panel is height-capped, so the conversation must stay reachable underneath it.
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ask_maru_message_list").assertIsDisplayed()

        // Scroll the verified chip into view, then click it for real (no direct callback invocation).
        composeRule.onNodeWithTag("ask_maru_message_list")
            .performScrollToNode(hasTestTag("ask_maru_item_chip_13444"))
        composeRule.waitForIdle()
        val chip = composeRule.onNodeWithTag("ask_maru_item_chip_13444")
        chip.assertIsDisplayed()
        chip.assertHasClickAction()
        chip.performClick()
        composeRule.runOnIdle { assertEquals(13444, inspectedItemId) }

        // Clear confirmation dialog
        composeRule.onNodeWithTag("ask_maru_clear_button").performClick()
        composeRule.onNodeWithTag("ask_maru_clear_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("ask_maru_confirm_clear").performClick()
        assertTrue(cleared)
    }
}
