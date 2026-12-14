package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.data.CloudBackupMetadata
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketLatestQuoteRecord
import com.example.domain.MaruFontChoice
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.domain.marketHistoryLabel
import com.example.ui.MaruUiState
import com.example.ui.components.MaruItemDetailSheet
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.buildUnifiedItemSheetData
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

private fun renderArtifactDirs(): List<File> {
    val preferred = listOf(
        File("/app/applet/.aistudio/artifacts/brain/5bba8f1d-922e-455a-b6de-40ccd0a36fdc/renders"),
        File("/.aistudio/artifacts/brain/5bba8f1d-922e-455a-b6de-40ccd0a36fdc/renders")
    ).filter { dir ->
        (dir.exists() || dir.mkdirs()) && dir.canWrite()
    }
    if (preferred.isNotEmpty()) return preferred
    val fallback = File(System.getProperty("user.dir"), "build/reports/ah-price-history-renders")
    if (!fallback.exists()) fallback.mkdirs()
    return listOf(fallback)
}

internal fun captureWindowPng(
    composeRule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, ComponentActivity>,
    fileName: String
) {
    composeRule.waitForIdle()
    if (!shouldCaptureRenders()) return
    val decor: View = composeRule.activity.window.decorView
    val bitmap = Bitmap.createBitmap(
        decor.width.coerceAtLeast(1),
        decor.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    )
    val canvas = Canvas(bitmap)
    val decorLoc = IntArray(2)
    decor.getLocationOnScreen(decorLoc)
    val windowViews = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.view.inspector.WindowInspector.getGlobalWindowViews()
        } else {
            listOf(decor)
        }
    }.getOrDefault(listOf(decor)).ifEmpty { listOf(decor) }
    windowViews.filter { it.visibility == View.VISIBLE && it.width > 0 && it.height > 0 }.forEach { root ->
        val loc = IntArray(2)
        root.getLocationOnScreen(loc)
        canvas.save()
        canvas.translate((loc[0] - decorLoc[0]).toFloat(), (loc[1] - decorLoc[1]).toFloat())
        root.draw(canvas)
        canvas.restore()
    }
    renderArtifactDirs().forEach { dir ->
        FileOutputStream(File(dir, fileName)).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
    }
    bitmap.recycle()
}

internal fun buildRenderTestPriceHistory(nowMs: Long): Pair<MaruUiState, ItemPriceHistoryRecord> {
    val dayMs = 86_400_000L
    val marketKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
    val marketLabel = marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE)
    val hero = ForeverCharacter(
        id = "char_drug",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 52,
        averageItemLevel = 49,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )
    val marketItems = mapOf(
        13468 to MarketItemSnapshot(
            itemId = 13468,
            name = "Black Lotus",
            category = "Trade Goods",
            rarity = ItemRarity.UNCOMMON,
            minBuyoutCopper = 21_000L,
            marketAvg7dCopper = 22_000L,
            quantity = 12,
            volatilityPct = 8.0,
            pctVsAvg = -4.5,
            dealScore = null,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = nowMs,
            sourceLabel = "AHledger"
        )
    )
    val history = ItemPriceHistoryRecord(
        marketKey = marketKey,
        marketLabel = marketLabel,
        itemId = 13468,
        priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
        latestQuote = MarketLatestQuoteRecord(
            marketKey = marketKey,
            marketLabel = marketLabel,
            itemId = 13468,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            observedAtEpochMs = nowMs,
            snapshotKey = "snap-render-3",
            unitPriceCopper = 21_000L,
            listedQuantity = 12
        ),
        observations = listOf(
            HistoricalPricePoint(nowMs - 10L * dayMs, "snap-render-1", 20_000L, 8),
            HistoricalPricePoint(nowMs - 4L * dayMs, "snap-render-2", 24_000L, 14),
            HistoricalPricePoint(nowMs, "snap-render-3", 21_000L, 12)
        )
    )
    val uiState = MaruUiState(
        activeCharacter = hero,
        characters = listOf(hero),
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        marketItems = marketItems,
        marketLastSyncedMs = nowMs
    )
    return uiState to history
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class AhPriceHistoryRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun render_360dp_itemDetail_defaultAndBarlow_and_settingsFontPicker() {
        val nowMs = 1_800_000_000_000L
        val (uiState, history) = buildRenderTestPriceHistory(nowMs)
        var mode by mutableStateOf(0) // 0=Default font sheet, 1=Barlow font sheet, 2=Settings picker
        var fontChoice by mutableStateOf(MaruFontChoice.DEFAULT)

        composeRule.setContent {
            MaruTheme(
                darkTheme = true,
                useClassColor = false,
                activeClass = WowClass.SHAMAN,
                fontChoice = fontChoice
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (mode == 2) {
                        SettingsBottomSheet(
                            appearance = AppearanceSettings(
                                darkTheme = true,
                                fontChoice = fontChoice
                            ),
                            activeClass = WowClass.SHAMAN,
                            activeCharacterName = "Drug Freeyth",
                            onSetUseClassColor = {},
                            onSetMatchMaruLook = {},
                            onSetDarkTheme = {},
                            onSetAppFontChoice = { fontChoice = it },
                            onDismiss = {},
                            cloudBackupMetadata = CloudBackupMetadata()
                        )
                    } else {
                        val sheetData = buildUnifiedItemSheetData(
                            itemId = 13468,
                            uiState = uiState,
                            isOffline = false,
                            priceHistory = history,
                            showPriceHistory = true,
                            nowMs = nowMs
                        )
                        MaruItemDetailSheet(
                            data = sheetData,
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Default font at 360dp
        composeRule.onNodeWithTag("item_price_history_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("item_price_history_delta").assertTextContains("▼ -30s (-12.5%)", substring = true)
        captureWindowPng(composeRule, "08_item_price_history_default_360dp.png")

        // 2. Barlow Semi Condensed at 360dp
        fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED
        mode = 1
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_section").performScrollTo().assertIsDisplayed()
        captureWindowPng(composeRule, "09_item_price_history_barlow_360dp.png")

        // 3. Settings -> Appearance -> App font picker at 360dp
        mode = 2
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_font_picker").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_font_barlow").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_font_expressway").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_font_barlow").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruFontChoice.BARLOW_SEMI_CONDENSED, fontChoice)
        captureWindowPng(composeRule, "10_settings_font_picker_360dp.png")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w320dp-h720dp-xhdpi", fontScale = 1.5f)
class AhPriceHistoryNarrowFontScaleRenderTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun render_320dp_150pct_itemDetail_barlow() {
        val nowMs = 1_800_000_000_000L
        val (uiState, history) = buildRenderTestPriceHistory(nowMs)

        composeRule.setContent {
            MaruTheme(
                darkTheme = true,
                useClassColor = false,
                activeClass = WowClass.SHAMAN,
                fontChoice = MaruFontChoice.BARLOW_SEMI_CONDENSED
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val sheetData = buildUnifiedItemSheetData(
                        itemId = 13468,
                        uiState = uiState,
                        isOffline = false,
                        priceHistory = history,
                        showPriceHistory = true,
                        nowMs = nowMs
                    )
                    MaruItemDetailSheet(
                        data = sheetData,
                        onDismiss = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("item_price_history_section").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("price_history_period_1w").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("item_price_history_delta").assertTextContains("▼ -30s (-12.5%)", substring = true)
        captureWindowPng(composeRule, "11_item_price_history_320dp_150pct.png")
    }
}
