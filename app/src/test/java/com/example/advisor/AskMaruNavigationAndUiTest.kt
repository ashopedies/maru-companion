package com.example.advisor

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.MaruBottomBar
import com.example.MaruSideRail
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.CampfireScreen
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

    private val testHero = ForeverCharacter(
        id = "hero_campfire",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Restoration",
        level = 42,
        averageItemLevel = 40,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun bottomBarAndSideRail_keepPermanentFourTabs_andNeverShowAskMaruTab() {
        var selectedTab by mutableStateOf(MaruTab.CAMPFIRE)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruBottomBar(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it }
                )
            }
        }

        composeRule.onNodeWithTag("nav_tab_campfire").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_make_gold").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_sim").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_guild").assertIsDisplayed()
        composeRule.onAllNodesWithTag("nav_tab_ask_maru").fetchSemanticsNodes().let { nodes ->
            assertEquals("Obsolete Ask Maru tab must never exist", 0, nodes.size)
        }

        composeRule.onNodeWithTag("nav_tab_guild").performClick()
        assertEquals(MaruTab.GUILD, selectedTab)
    }

    @Test
    fun sideRail_rendersExactFourPrimaryTabs() {
        var selectedTab by mutableStateOf(MaruTab.CAMPFIRE)
        composeRule.setContent {
            MaruTheme(darkTheme = false) {
                MaruSideRail(
                    selectedTab = selectedTab,
                    onSelectTab = { selectedTab = it }
                )
            }
        }

        composeRule.onNodeWithTag("rail_tab_campfire").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tab_make_gold").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tab_sim").assertIsDisplayed()
        composeRule.onNodeWithTag("rail_tab_guild").assertIsDisplayed()
        composeRule.onAllNodesWithTag("rail_tab_ask_maru").fetchSemanticsNodes().let { nodes ->
            assertEquals("Obsolete Ask Maru rail item must never exist", 0, nodes.size)
        }
    }

    @Test
    fun legacyAskMaruRoutes_redirectSafelyToCampfire() {
        assertEquals(MaruTab.CAMPFIRE, MaruTab.fromRouteOrDefault("ask_maru"))
        assertEquals(MaruTab.CAMPFIRE, MaruTab.fromRouteOrDefault("ASK_MARU"))
        assertEquals(MaruTab.CAMPFIRE, MaruTab.fromRouteOrDefault("unknown_route"))
        assertEquals(MaruTab.CAMPFIRE, MaruTab.fromRouteOrDefault(null))
        assertEquals(MaruTab.MAKE_GOLD, MaruTab.fromRouteOrDefault("make_gold"))
        assertEquals(MaruTab.SIM, MaruTab.fromRouteOrDefault("sim"))
        assertEquals(MaruTab.GUILD, MaruTab.fromRouteOrDefault("guild"))
    }

    @Test
    @Config(qualifiers = "w412dp-h915dp-xxhdpi")
    fun campfireTapMaru_opensContextualChoices_whatToday_andOptionalExplicitGeminiChoice() {
        val anchorMs = 1_796_560_000_000L
        val heroKey = CampfireMemory.key(testHero)
        val memory = SketchbookMemoryRecord(
            id = "mem_lv40",
            characterId = testHero.id,
            characterKey = heroKey,
            characterName = testHero.name,
            wowClass = testHero.wowClass,
            observedAtEpochMs = anchorMs - 14L * 24L * 3_600_000L,
            kind = SketchbookMemoryKind.LEVEL_UP,
            headline = "Toren reached Lv 40",
            caption = "First mount milestone recorded by the fire.",
            oldLevel = 39,
            newLevel = 40
        )

        var dreamRequests = 0
        var lastDreamAsleep: Boolean? = null
        var aiEnabled by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = testHero.wowClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(testHero.wowClass, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = testHero,
                            characters = listOf(testHero),
                            characterHearthBaselines = mapOf(
                                heroKey to CharacterHearthBaseline(heroKey, testHero.id, anchorMs - 10L * 24L * 3_600_000L, 35, 34)
                            ),
                            campfireMemory = CampfireMemory(testHero, null, anchorMs - 3_600_000L),
                            sketchbookMemories = listOf(memory),
                            askMaru = AskMaruUiState(
                                isEnabled = aiEnabled,
                                hasApiKey = aiEnabled
                            )
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        isOfflineOverride = false,
                        nowMs = anchorMs,
                        onRequestMaruDream = { isAsleep ->
                            dreamRequests++
                            lastDreamAsleep = isAsleep
                        }
                    )
                }
            }
        }

        // Before tapping Maru, fireside tray is closed (quiet visit respected)
        composeRule.onNodeWithTag("campfire_companion_tray").assertDoesNotExist()
        // AI-enhanced Maru is OFF -> dream trigger must NOT be shown
        composeRule.onNodeWithTag("campfire_maru_dream_trigger").assertDoesNotExist()

        // Tap Maru -> opens lightweight fireside speech bubble + contextual choices (never Reflect with Gemini)
        composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_companion_tray").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_speech_bubble").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_choice_what_today").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_companion_choice_reflect_with_gemini").assertDoesNotExist()

        // Tapping "What shall we do today?" shows grounded local suggestions
        composeRule.onNodeWithTag("campfire_companion_choice_what_today").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_companion_today_list").assertIsDisplayed()

        // Turn on AI-enhanced Maru with saved key -> quiet dream trigger appears while asleep, zero auto calls
        aiEnabled = true
        composeRule.waitForIdle()
        assertEquals("Enabling AI-enhanced Maru must not trigger automatic requests", 0, dreamRequests)
        composeRule.onNodeWithTag("campfire_companion_choice_reflect_with_gemini").assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_maru_dream_trigger").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_maru_dream_trigger").performClick()
        composeRule.waitForIdle()
        assertEquals("Explicit tap must trigger one dream request", 1, dreamRequests)
        assertEquals(true, lastDreamAsleep)
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertExists()
    }
}
