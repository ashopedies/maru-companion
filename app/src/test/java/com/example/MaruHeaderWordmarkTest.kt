package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterSourceType
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.ResetTimerInfo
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
import com.example.domain.MaruFontChoice
import com.example.ui.components.MaruHeaderBrandLockup
import com.example.ui.components.MaruWordmarkGraphic
import com.example.ui.theme.BarlowSemiCondensedFontFamily
import com.example.ui.theme.MaruTheme
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h220dp-xxhdpi")
class MaruHeaderWordmarkTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun drugShaman(): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_drug_freeyth",
        name = "Drug Freeyth",
        level = 52,
        averageItemLevel = 47,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun witaPriest(): ForeverCharacter = ForeverCharacter(
        id = "armory_eu_wita_pargur",
        name = "Wita Pargur",
        level = 20,
        averageItemLevel = 19,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun sampleResetTimers(): List<ResetTimerInfo> = listOf(
        ResetTimerInfo(
            title = "Weekly Raid Reset",
            subtitle = "EU",
            remainingMillis = 13L * 3_600_000L + 42L * 60_000L
        )
    )

    private class HeaderFakeRepo(
        characters: List<ForeverCharacter>,
        activeId: String
    ) : MaruRepository {
        private val charsFlow = MutableStateFlow(characters)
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

    private fun renderOutputDir(): File {
        val configured = System.getProperty("maru.render.dir")?.trim().orEmpty()
        val dir = if (configured.isNotEmpty()) {
            File(configured)
        } else {
            File(System.getProperty("user.dir"), "build/reports/maru-header-renders")
        }
        dir.mkdirs()
        return dir
    }

    private fun captureHeaderPng(fileName: String) {
        try {
            composeRule.waitForIdle()
            if (!shouldCaptureRenders()) return
            val outDir = renderOutputDir()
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
        } catch (_: Exception) {
            // Non-fatal if screenshot directory is unavailable
        }
    }

    @Test
    fun render_header_snapshots_360dp_and_verify_invariance_and_touch_targets() {
        val drug = drugShaman()
        val wita = witaPriest()
        val prefix = System.getProperty("maru.render.prefix")?.trim().takeUnless { it.isNullOrEmpty() } ?: "after"

        var activeChar by mutableStateOf(drug)
        var fontScale by mutableFloatStateOf(1.0f)
        var showCloseup by mutableStateOf(false)

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = fontScale),
                LocalMaruMascot provides MaruMascotContext(activeChar.wowClass, matchClassLook = true)
            ) {
                MaruTheme(
                    darkTheme = true,
                    useClassColor = true,
                    activeClass = activeChar.wowClass
                ) {
                    if (showCloseup) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surface)
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            MaruWordmarkGraphic(height = 96.dp)
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(vertical = 12.dp)
                        ) {
                            MaruTopCommandBar(
                                uiState = MaruUiState(
                                    characters = listOf(drug, wita),
                                    activeCharacter = activeChar,
                                    mainCharacterId = drug.id,
                                    region = WowRegion.EU,
                                    ruleset = WowRuleset.Normal,
                                    faction = WowFaction.HORDE,
                                    resetTimers = sampleResetTimers(),
                                    appearance = AppearanceSettings(
                                        useClassColor = true,
                                        matchMaruClassLook = true,
                                        darkTheme = true,
                                        showResetTimers = true
                                    )
                                ),
                                onSelectCharacter = { id ->
                                    activeChar = if (id == wita.id) wita else drug
                                },
                                onOpenArmory = {},
                                onAddAlt = {},
                                onOpenSettings = {}
                            )
                        }
                    }
                }
            }
        }

        // 1. Shaman (Drug Freeyth) at 360dp, 1.0x -> integrated Shiba-eared "Maru" wordmark lockup, no separate side emblem or framed avatar
        composeRule.onNodeWithTag("top_bar_maru_avatar", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_emblem", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_lockup").assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_accent_rule", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasText("Drug Freeyth · Lv 52 Shaman") and hasAnyAncestor(hasTestTag("top_bar_character_selector")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val shamanWordmarkBounds = composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).getBoundsInRoot()
        captureHeaderPng("${prefix}_shaman_360dp.png")

        // 2. Priest (Wita Pargur) at 360dp, 1.0x -> selector updates, wordmark stays identical in size and position
        composeRule.runOnIdle { activeChar = wita }
        composeRule.waitForIdle()
        composeRule.onNode(
            hasText("Wita Pargur · Lv 20 Priest") and hasAnyAncestor(hasTestTag("top_bar_character_selector")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        val priestWordmarkBounds = composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("Wordmark width must stay identical across character switch", abs(shamanWordmarkBounds.width.value - priestWordmarkBounds.width.value) < 0.5f)
        assertTrue("Wordmark height must stay identical across character switch", abs(shamanWordmarkBounds.height.value - priestWordmarkBounds.height.value) < 0.5f)
        assertTrue("Wordmark left edge must stay identical across character switch", abs(shamanWordmarkBounds.left.value - priestWordmarkBounds.left.value) < 0.5f)
        assertTrue("Wordmark top edge must stay identical across character switch", abs(shamanWordmarkBounds.top.value - priestWordmarkBounds.top.value) < 0.5f)
        captureHeaderPng("${prefix}_priest_360dp.png")

        // 3. Large system text (1.3x) on Shaman at 360dp -> actions keep >= 48dp touch targets & stay within 360dp width
        composeRule.runOnIdle {
            activeChar = drug
            fontScale = 1.3f
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("top_market_picker_button", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_quick_price_button", useUnmergedTree = true).assertDoesNotExist()
        val settingsBounds = composeRule.onNodeWithTag("open_settings_button").getBoundsInRoot()
        val selectorBounds = composeRule.onNodeWithTag("top_bar_character_selector").getBoundsInRoot()
        assertTrue("Settings touch target must be >= 48dp", settingsBounds.width >= 47.5.dp && settingsBounds.height >= 47.5.dp)
        assertTrue("Settings button must fit inside 360dp viewport", settingsBounds.right <= 360.5.dp)
        assertTrue("Character selector touch target must be >= 48dp", selectorBounds.height >= 47.5.dp)
        captureHeaderPng("${prefix}_large_text_360dp.png")

        // 4. Zoomed wordmark detail inspection
        composeRule.runOnIdle {
            fontScale = 1.0f
            showCloseup = true
        }
        captureHeaderPng("${prefix}_wordmark_closeup.png")
    }

    @Test
    fun brand_lockup_has_single_unified_talkback_label_and_no_duplicate_announcements() {
        val drug = drugShaman()
        composeRule.setContent {
            MaruTheme(darkTheme = true, useClassColor = false, activeClass = WowClass.SHAMAN) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    MaruTopCommandBar(
                        uiState = MaruUiState(
                            characters = listOf(drug),
                            activeCharacter = drug,
                            region = WowRegion.EU,
                            ruleset = WowRuleset.Normal,
                            faction = WowFaction.HORDE
                        ),
                        onSelectCharacter = {},
                        onOpenArmory = {},
                        onAddAlt = {},
                        onOpenSettings = {}
                    )
                }
            }
        }

        val matchingNodes = composeRule.onAllNodes(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Maru, a WoW Forever companion")
            )
        ).fetchSemanticsNodes()
        assertEquals("Exactly one merged TalkBack node should announce the brand lockup", 1, matchingNodes.size)

        val lockupNode = composeRule.onNodeWithTag("top_bar_brand_lockup").fetchSemanticsNode()
        assertEquals(
            listOf("Maru, a WoW Forever companion"),
            lockupNode.config.getOrNull(SemanticsProperties.ContentDescription)
        )
        assertNull(
            "Merged brand lockup must not also expose subtitle Text semantics (prevents duplicate TalkBack speech)",
            lockupNode.config.getOrNull(SemanticsProperties.Text)
        )
    }

    @Test
    fun shared_header_stays_consistent_across_campfire_gold_and_gear_tabs() {
        val drug = drugShaman()
        val wita = witaPriest()
        val vm = MaruViewModel(
            repository = HeaderFakeRepo(listOf(drug, wita), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            currentUserId = "local",
            personalStore = InMemoryPersonalStore(),
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }

        val assertHeaderPresent = {
            composeRule.onNodeWithTag("top_bar_maru_avatar", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("top_bar_brand_emblem", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("top_bar_brand_lockup").assertIsDisplayed()
            composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("top_bar_brand_accent_rule", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("top_bar_character_selector").assertIsDisplayed()
            composeRule.onNodeWithTag("top_market_picker_button", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("top_quick_price_button", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("open_settings_button").assertIsDisplayed()
        }

        // Campfire
        assertHeaderPresent()

        // Gold
        composeRule.onNodeWithTag("nav_tab_make_gold").performClick()
        composeRule.waitForIdle()
        assertHeaderPresent()

        // Gear
        composeRule.onNodeWithTag("nav_tab_sim").performClick()
        composeRule.waitForIdle()
        assertHeaderPresent()
    }

    @Test
    fun brand_wordmark_uses_active_app_typography_and_matches_subtitle_family() {
        var capturedHeadlineFamily: Any? = null
        var capturedSubtitleFamily: Any? = null

        composeRule.setContent {
            MaruTheme(darkTheme = true, fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED, activeClass = WowClass.SHAMAN) {
                capturedHeadlineFamily = MaterialTheme.typography.headlineSmall.fontFamily
                capturedSubtitleFamily = MaterialTheme.typography.bodySmall.fontFamily
                MaruHeaderBrandLockup()
            }
        }
        composeRule.waitForIdle()

        assertEquals(BarlowSemiCondensedFontFamily, capturedHeadlineFamily)
        assertEquals(BarlowSemiCondensedFontFamily, capturedSubtitleFamily)

        composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_accent_rule", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).assertIsDisplayed()
        val lockupBounds = composeRule.onNodeWithTag("top_bar_brand_lockup").getBoundsInRoot()
        val wordmarkBounds = composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).getBoundsInRoot()
        val subtitleBounds = composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).getBoundsInRoot()
        assertTrue("Wordmark and lockup left edges should align", abs(wordmarkBounds.left.value - lockupBounds.left.value) < 1f)
        assertTrue("Subtitle should sit to the right of the wordmark and divider", subtitleBounds.left > wordmarkBounds.right)
        assertTrue("Subtitle should be vertically centered with the wordmark", abs((subtitleBounds.top.value + subtitleBounds.height.value / 2f) - (wordmarkBounds.top.value + wordmarkBounds.height.value / 2f)) < 8f)
    }
}
