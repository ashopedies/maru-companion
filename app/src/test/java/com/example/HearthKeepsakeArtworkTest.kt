package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.components.HearthKeepsakeAsset
import com.example.ui.components.MaruSketchbookSheet
import com.example.ui.components.SketchbookKeepsakeAsset
import com.example.ui.components.resolveHearthKeepsakeAsset
import com.example.ui.components.resolveSketchbookKeepsakeAsset
import com.example.ui.components.sketchbookThumbnailDrawableName
import com.example.ui.components.thematicFallbackIconFor
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h780dp-xxhdpi")
class HearthKeepsakeArtworkTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    private val drugShaman = ForeverCharacter(
        id = "drug_id",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 57,
        averageItemLevel = 54,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private val witaPriest = ForeverCharacter(
        id = "wita_id",
        name = "Wita",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 20,
        averageItemLevel = 18,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun resolveSketchbookKeepsakeAsset_selectsAllElevenStandaloneIllustrations() {
        val expectedStandaloneKinds = listOf(
            // 8 previously existing standalone WebPs
            HearthKeepsakeKind.LEVEL_10_SIGNPOST,
            HearthKeepsakeKind.LEVEL_20_SATCHEL,
            HearthKeepsakeKind.LEVEL_30_LANTERN,
            HearthKeepsakeKind.LEVEL_50_ASTROLABE,
            HearthKeepsakeKind.LEVEL_55_PENNANT,
            HearthKeepsakeKind.PROF_HERBALISM_300,
            HearthKeepsakeKind.CRAFT_TRACKER_FIRST,
            HearthKeepsakeKind.EPIC_GEAR_TOME,
            // 3 newly generated standalone WebPs
            HearthKeepsakeKind.COFFERS_100G,
            HearthKeepsakeKind.PROF_SKILL_150,
            HearthKeepsakeKind.RECIPE_COLLECTOR_10
        )
        expectedStandaloneKinds.forEach { kind ->
            val asset = resolveSketchbookKeepsakeAsset(context, kind)
            assertTrue(
                "Expected StandaloneIllustration for $kind (${kind.sketchbookThumbnailDrawableName}), got $asset",
                asset is SketchbookKeepsakeAsset.StandaloneIllustration && asset.drawableRes != 0
            )
            // Crucial safety check: Sketchbook-only keepsake_thumb_* assets must NEVER be placed
            // automatically into the Campfire room environment.
            assertNull(
                "Campfire room resolver must remain null for Sketchbook-only thumbnail $kind",
                resolveHearthKeepsakeAsset(context, kind)
            )
        }
    }

    @Test
    fun resolveSketchbookKeepsakeAsset_reusesAllFourPaintedOverlaysWithValidCrops() {
        val expectedOverlayMap = mapOf(
            HearthKeepsakeKind.LEVEL_40_BRIDLE to R.drawable.overlay_keepsake_mount,
            HearthKeepsakeKind.LEVEL_60_CREST to R.drawable.overlay_keepsake_level60,
            HearthKeepsakeKind.PROF_ALCHEMY_300 to R.drawable.overlay_keepsake_alchemy,
            HearthKeepsakeKind.HEARTH_STREAK_7D to R.drawable.overlay_keepsake_mug
        )
        expectedOverlayMap.forEach { (kind, expectedRes) ->
            val asset = resolveSketchbookKeepsakeAsset(context, kind)
            assertTrue("Expected CroppedOverlay for $kind, got $asset", asset is SketchbookKeepsakeAsset.CroppedOverlay)
            val cropped = asset as SketchbookKeepsakeAsset.CroppedOverlay
            assertEquals("Unexpected drawableRes for $kind", expectedRes, cropped.drawableRes)
            assertTrue("Crop width must be in (0,1] for $kind", cropped.crop.width > 0f && cropped.crop.width <= 1f)
            assertTrue("Crop height must be in (0,1] for $kind", cropped.crop.height > 0f && cropped.crop.height <= 1f)
            assertTrue("Crop right edge <= 1f for $kind", cropped.crop.left + cropped.crop.width <= 1.001f)
            assertTrue("Crop bottom edge <= 1f for $kind", cropped.crop.top + cropped.crop.height <= 1.001f)
        }

        // Campfire room resolver preserves the 3 verified room overlays and does NOT place mug in the room.
        assertTrue(resolveHearthKeepsakeAsset(context, HearthKeepsakeKind.LEVEL_40_BRIDLE) is HearthKeepsakeAsset.FullCanvasOverlay)
        assertTrue(resolveHearthKeepsakeAsset(context, HearthKeepsakeKind.LEVEL_60_CREST) is HearthKeepsakeAsset.FullCanvasOverlay)
        assertTrue(resolveHearthKeepsakeAsset(context, HearthKeepsakeKind.PROF_ALCHEMY_300) is HearthKeepsakeAsset.FullCanvasOverlay)
        assertNull(
            "overlay_keepsake_mug reuse must be Sketchbook-only and never auto-placed in Campfire room",
            resolveHearthKeepsakeAsset(context, HearthKeepsakeKind.HEARTH_STREAK_7D)
        )
    }

    @Test
    fun resolveSketchbookKeepsakeAsset_usesDistinctThematicFallbacksForRemainingMissingArt() {
        val fallbackKinds = HearthKeepsakeKind.entries.filter { kind ->
            resolveSketchbookKeepsakeAsset(context, kind) is SketchbookKeepsakeAsset.ThematicFallbackIcon
        }
        assertEquals("Expected 18 remaining fallback keepsakes (33 total - 11 standalone - 4 reused)", 18, fallbackKinds.size)

        // Every fallback keepsake must have a distinct thematic icon (no repeated generic trophy/lock).
        val distinctIcons = fallbackKinds.map { thematicFallbackIconFor(it) }.toSet()
        assertEquals(
            "Every missing keepsake should have its own distinct thematic fallback icon",
            fallbackKinds.size,
            distinctIcons.size
        )
    }

    @Test
    fun sketchbookKeepsakes_renderUnlockedLockedHiddenAndOwnershipCorrectly() {
        val nowMs = 1_770_000_000_000L
        val witaLevel20 = HearthKeepsakeRecord(
            id = "ks_wita_lv20",
            characterId = witaPriest.id,
            characterName = witaPriest.name,
            kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
            title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
            story = "Maru was there when Wita reached level 20.",
            earnedAtEpochMs = nowMs - 86_400_000L,
            isBaselineSighting = false,
            observedValue = 20
        )
        val drugLevel50 = HearthKeepsakeRecord(
            id = "ks_drug_lv50",
            characterId = drugShaman.id,
            characterName = drugShaman.name,
            kind = HearthKeepsakeKind.LEVEL_50_ASTROLABE,
            title = HearthKeepsakeKind.LEVEL_50_ASTROLABE.defaultTitle,
            story = "Already achieved when Maru met Drug Freeyth at level 57.",
            earnedAtEpochMs = nowMs - 5 * 86_400_000L,
            isBaselineSighting = true,
            observedValue = 57
        )
        val drugRetiredSuffix = HearthKeepsakeRecord(
            id = "ks_drug_suffix",
            characterId = drugShaman.id,
            characterName = drugShaman.name,
            kind = HearthKeepsakeKind.SUFFIX_SCAVENGER,
            title = HearthKeepsakeKind.SUFFIX_SCAVENGER.defaultTitle,
            story = "Spotted an 'of Healing' upgrade on the Auction House.",
            earnedAtEpochMs = nowMs - 10 * 86_400_000L,
            isBaselineSighting = false
        )

        composeRule.setContent {
            MaruTheme {
                MaruSketchbookSheet(
                    memories = emptyList(),
                    activeCharacter = witaPriest,
                    marketItems = emptyMap(),
                    marketPoolLabel = "EU Normal · Horde",
                    nowMs = nowMs,
                    reducedMotion = true,
                    onInspectGearSketch = {},
                    keepsakes = listOf(witaLevel20, drugLevel50, drugRetiredSuffix),
                    unseenKeepsakeIds = setOf(witaLevel20.id),
                    onDismiss = {}
                )
            }
        }

        // Keepsakes now live under the dedicated Keepsakes tab.
        composeRule.onNodeWithTag("sketchbook_tab_keepsakes").performClick()
        composeRule.waitForIdle()

        // Wita is active hero by default: her unlocked Level 20 Satchel renders new artwork + "New" pill.
        composeRule.onNodeWithTag("sketchbook_lazy_list")
            .performScrollToNode(hasTestTag("sketchbook_keepsake_ks_wita_lv20"))
        composeRule.onNodeWithTag("sketchbook_keepsake_artwork_level_20_satchel", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("sketchbook_keepsake_new_ks_wita_lv20", useUnmergedTree = true)
            .assertIsDisplayed()

        // Tapping unlocked illustrated keepsake opens HearthKeepsakeStoryDialog with larger artwork showcase.
        composeRule.onNodeWithTag("sketchbook_keepsake_ks_wita_lv20").performClick()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_artwork", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_story", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_dialog_close", useUnmergedTree = true)
            .performClick()

        // Ownership isolation: Drug's Level 50 keepsake must still appear LOCKED under Wita's filter,
        // yet retain its understated illustrated preview.
        composeRule.onNodeWithTag("sketchbook_lazy_list")
            .performScrollToNode(hasTestTag("sketchbook_keepsake_slot_level_50_astrolabe"))
        composeRule.onNodeWithTag("sketchbook_keepsake_artwork_level_50_astrolabe", useUnmergedTree = true)
            .assertIsDisplayed()

        // Retired/hidden achievement SUFFIX_SCAVENGER is hidden under Wita (who hasn't earned it)...
        composeRule.onNodeWithTag("sketchbook_keepsake_slot_suffix_scavenger", useUnmergedTree = true)
            .assertDoesNotExist()

        // ...but switching to "All characters" preserves Drug's previously earned retired keepsake!
        composeRule.onNodeWithTag("sketchbook_lazy_list")
            .performScrollToNode(hasTestTag("sketchbook_filter_all"))
        composeRule.onNodeWithTag("sketchbook_filter_all").performClick()
        composeRule.onNodeWithTag("sketchbook_lazy_list")
            .performScrollToNode(hasTestTag("sketchbook_keepsake_ks_drug_suffix"))
        composeRule.onNodeWithTag("sketchbook_keepsake_fallback_suffix_scavenger", useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithText("Appraiser's Brass Loupe", useUnmergedTree = true)
            .assertIsDisplayed()
    }
}
