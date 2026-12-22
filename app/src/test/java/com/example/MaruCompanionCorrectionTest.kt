package com.example

import android.content.Context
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.ArmoryHttpResponse
import com.example.data.ForeverArmorySearchAndGuildClient
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.DealScore
import com.example.domain.DemandAssessment
import com.example.domain.DemandStatus
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.MarketItemSnapshot
import com.example.domain.OpportunityReadiness
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.GuildmateInspectionState
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.GuildmateReadOnlySheetContent
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.CampfirePromptMode
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MaruCompanionCorrectionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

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

    private fun witaPriest() = ForeverCharacter(
        id = "wita_priest",
        name = "Wita Pargur",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.PRIEST,
        spec = "Schatten",
        level = 20,
        averageItemLevel = 19,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 4315,
                name = "Reinforced Woolen Cowl",
                rarity = ItemRarity.UNCOMMON,
                itemLevel = 18,
                stats = CharacterStats(intellect = 3.0, spirit = 2.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 15242,
                name = "Gnarled Staff",
                rarity = ItemRarity.UNCOMMON,
                itemLevel = 17,
                stats = CharacterStats(intellect = 4.0, spirit = 3.0)
            )
        )
    )

    private fun drugShaman() = ForeverCharacter(
        id = "drug_shaman",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Verstärkung",
        level = 52,
        averageItemLevel = 47,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 17705,
                name = "Thrash Blade",
                rarity = ItemRarity.RARE,
                itemLevel = 50,
                stats = CharacterStats(agility = 6.0, strength = 6.0, attackPower = 18.0)
            )
        )
    )

    private fun frostyMage() = ForeverCharacter(
        id = "frosty_mage",
        name = "Frosty",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 44,
        averageItemLevel = 41,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT
    )

    private fun samplePeopleCenteredViolenceSnapshot(nowMs: Long = 1_796_560_000_000L): GuildSnapshot =
        GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot(
                    characterSlug = "drug-freeyth",
                    name = "Drug Freeyth",
                    level = 52,
                    wowClass = WowClass.SHAMAN,
                    rankId = 0,
                    rankName = null,
                    raceName = "Tauren",
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth")
                ),
                GuildRosterMemberSnapshot(
                    characterSlug = "gloria-lewiz",
                    name = "Gloria Lewiz",
                    level = 41,
                    wowClass = WowClass.HUNTER,
                    rankId = 1,
                    rankName = null,
                    raceName = "Orc",
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "gloria-lewiz")
                ),
                GuildRosterMemberSnapshot(
                    characterSlug = "wita-pargur",
                    name = "Wita Pargur",
                    level = 20,
                    wowClass = WowClass.PRIEST,
                    rankId = 1,
                    rankName = null,
                    raceName = "Undead",
                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "wita-pargur")
                ),
                GuildRosterMemberSnapshot(
                    characterSlug = "elorah-dahna",
                    name = "Elorah Dahna",
                    level = 1,
                    wowClass = WowClass.SHAMAN,
                    rankId = 1,
                    rankName = null,
                    raceName = "Troll",
                    armoryUrl = null
                )
            ),
            observedAtEpochMs = nowMs,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = true
        )

    private fun sampleCraftOpp(): CraftGoldOpportunity {
        val spec = MakeGoldEngine.defaultCraftSpecs.first()
        return CraftGoldOpportunity(
            spec = spec,
            readiness = OpportunityReadiness.READY_NOW,
            readinessReason = "Ready now",
            crossProfessionNote = null,
            demand = DemandAssessment(DemandStatus.HIGH_DEMAND, "Active EU Normal listings"),
            outputPerBatch = 1,
            finishedUnitBuyoutCopper = 45_000L,
            grossProceedsCopper = 45_000L,
            ahFeeCopper = 2_250L,
            estimatedNetProceedsCopper = 42_750L,
            fullMaterialCostCopper = 20_000L,
            cashOutlayNowCopper = 20_000L,
            estimatedEconomicMarginCopper = 22_750L,
            priceBasisLabel = "Live EU Normal Horde AH",
            pricingStatusNote = null,
            reagents = emptyList(),
            sourceLabel = "EU Normal AH",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            isStale = false,
            listingCount = 14,
            calculationSummary = "Sell 4g 50s - 5% AH fee - 2g mats",
            markedGain = 22_750L
        )
    }

    private fun sampleMarketSnap(itemId: Int, name: String, buyout: Long, avg7d: Long): MarketItemSnapshot =
        MarketItemSnapshot(
            itemId = itemId,
            name = name,
            category = "Gear",
            rarity = ItemRarity.RARE,
            minBuyoutCopper = buyout,
            marketAvg7dCopper = avg7d,
            quantity = 6,
            volatilityPct = 8.4,
            pctVsAvg = ((buyout - avg7d).toDouble() / avg7d) * 100.0,
            dealScore = DealScore.GOOD_BUY,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = 1_796_560_000_000L,
            sourceLabel = "EU Normal AH"
        )

    private fun captureUiPng(fileName: String) {
        try {
            composeRule.waitForIdle()
            if (!shouldCaptureRenders()) return
            val outDir = File(System.getProperty("user.dir"), ".aistudio/artifacts/brain/c7368797-080f-45d8-95cb-3d8598976fb0/renders")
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
        } catch (e: Exception) {
            // Non-fatal if artifact output directory is not writable in CI
        }
    }

    @Test
    fun campfire_priest_uses_dedicated_wide_scene_clean_title_and_zero_duplicate_reaction() {
        val wita = witaPriest()
        assertTrue(
            "Priest must have dedicated wide Campfire scene",
            MaruMascotResolver.hasDedicatedWideScene(MaruMascotScene.CAMPFIRE_HERO, WowClass.PRIEST, true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_priest,
            MaruMascotResolver.resolveDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.PRIEST, true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_priest_blink,
            MaruMascotResolver.resolveBlinkDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.PRIEST, true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_shaman_blink,
            MaruMascotResolver.resolveBlinkDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.SHAMAN, true)
        )
        assertEquals(
            R.drawable.img_maru_campfire_original_blink,
            MaruMascotResolver.resolveBlinkDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.PRIEST, false)
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(activeCharacter = wita, characters = listOf(wita)),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        nowMs = 1_796_560_000_000L
                    )
                }
            }
        }

        // Single wide Priest scene (NOT the fallback backdrop + pasted portrait)
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_dogfree_hearth_backdrop", useUnmergedTree = true).assertDoesNotExist()
        // Clean title on readable surface below artwork, without "at the Hearth", with localized spec
        composeRule.onNodeWithText("Wita Pargur").assertIsDisplayed()
        composeRule.onNodeWithText("at the Hearth", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Shadow", substring = true).assertIsDisplayed()
        // No old Ear flick pill or duplicate reaction text
        composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Ear flick", substring = true, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun campfire_normal_motion_blink_does_not_queue_and_character_switch_resets_state() {
        var currentHero by mutableStateOf(witaPriest())
        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true, activeClass = currentHero.wowClass, useClassColor = false) {
                    CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(currentHero.wowClass, true)) {
                        CampfireScreen(
                            uiState = MaruUiState(activeCharacter = currentHero, characters = listOf(witaPriest(), drugShaman())),
                            onNavigateTab = {},
                            onOpenGold = {},
                            onPreviewFixInSim = { _, _ -> },
                            onInspectMarketItem = {},
                            onOpenQuickPriceCheck = {},
                            reducedMotionOverride = false,
                            nowMs = 1_796_560_000_000L
                        )
                    }
                }
            }

            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru watching by the hearth")
            )

            // Tap once -> immediately enters blink frame
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(40L)
            composeRule.onNodeWithTag("campfire_maru_blink_frame", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru blinking")
            )

            // Rapid second tap during blink must NOT queue another blink or show any text pill
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(320L) // well past 240ms single blink
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_blink_frame", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru watching by the hearth")
            )
            composeRule.onNodeWithTag("campfire_maru_reaction", useUnmergedTree = true).assertDoesNotExist()

            // Tap again and immediately switch character mid-blink -> new character opens cleanly un-stuck
            composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
            composeRule.mainClock.advanceTimeBy(30L)
            composeRule.onNodeWithTag("campfire_maru_blink_frame", useUnmergedTree = true).assertIsDisplayed()
            currentHero = drugShaman()
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithTag("campfire_maru_blink_frame", useUnmergedTree = true).assertDoesNotExist()
            composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru watching by the hearth")
            )
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun campfire_mage_uses_dedicated_wide_scene_and_reduced_motion_highlight() {
        val mage = frostyMage()
        assertTrue(MaruMascotResolver.hasDedicatedWideScene(MaruMascotScene.CAMPFIRE_HERO, WowClass.MAGE, true))
        assertEquals(
            R.drawable.img_maru_campfire_mage,
            MaruMascotResolver.resolveDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.MAGE, true)
        )
        assertNull(MaruMascotResolver.resolveBlinkDrawableRes(MaruMascotScene.CAMPFIRE_HERO, WowClass.MAGE, true))

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.MAGE, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.MAGE, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(activeCharacter = mage, characters = listOf(mage)),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        nowMs = 1_796_560_000_000L
                    )
                }
            }
        }

        composeRule.onNodeWithTag("campfire_dogfree_hearth_backdrop", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Frosty").assertIsDisplayed()
        // Reduced-motion tap toggles static hearth highlight cleanly without darkening or sticking
        composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
        composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru static hearth highlight active")
        )
        composeRule.onNodeWithTag("campfire_maru_tap_target").performClick()
        composeRule.onNodeWithTag("campfire_maru_tap_target").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Maru watching by the hearth")
        )
    }

    @Test
    fun shell_header_has_fixed_maru_brand_single_character_selector_no_double_plus_and_gear_tab_label() {
        val drug = drugShaman()
        val wita = witaPriest()
        val repo = FakeRepo(listOf(drug, wita), drug.id)
        val vm = MaruViewModel(
            repository = repo,
            marketClient = SaddlebagAndNewsClient(),
            currentUserId = "local",
            personalStore = InMemoryPersonalStore(),
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }

        // Integrated Shiba-eared "Maru" wordmark lockup distinct from character selector
        composeRule.onNodeWithTag("top_bar_maru_avatar", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_emblem", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_bar_brand_lockup").assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_wordmark", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_accent_rule", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_brand_subtitle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ContentDescription,
                listOf("Maru, a WoW Forever companion")
            )
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("top_bar_character_selector").assertIsDisplayed()
        composeRule.onNodeWithTag("top_market_picker_button", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("top_quick_price_button", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("open_settings_button").assertIsDisplayed()
        // Bottom nav retains exact tab labels while using custom Shiba icons
        composeRule.onNode(
            hasText("Campfire") and hasAnyAncestor(hasTestTag("nav_tab_campfire")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Gold") and hasAnyAncestor(hasTestTag("nav_tab_make_gold")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Gear") and hasAnyAncestor(hasTestTag("nav_tab_sim")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasText("Guild") and hasAnyAncestor(hasTestTag("nav_tab_guild")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertEquals("Gear", MaruTab.SIM.label)

        // Open compact character selector -> shows alts and "Add alt" (never "+ + Alt")
        composeRule.onNodeWithTag("top_bar_character_selector").performClick()
        composeRule.onNodeWithTag("alt_pill_${drug.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("alt_pill_${wita.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("alt_bar_add_button").assertIsDisplayed()
        composeRule.onNodeWithText("Add alt", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            "Header/selector must never render duplicated '+ + Alt' label",
            composeRule.onAllNodesWithText("+ + Alt", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun gear_screen_maru_companion_explains_what_if_and_updates_live_on_priest_role_toggle() {
        val wita = witaPriest()
        val upgradeItem = com.example.domain.CatalogItem(
            itemId = 4322,
            name = "Enchanter's Cowl",
            slot = GearSlot.HEAD,
            rarity = ItemRarity.UNCOMMON,
            itemLevel = 24,
            requiredLevel = 19,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Tailoring / AH BoE",
            stats = CharacterStats(intellect = 7.0, spirit = 5.0, spellPower = 6.0, healingPower = 11.0),
            suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 32
        )

        val candidate = UpgradeCandidateResult(
            item = upgradeItem,
            currentItemName = "Verstärkte Wollkapuze",
            metricDelta = 14.5,
            pctGain = 9.4,
            metricUnit = "EP",
            longevityLabel = "Lv 20–32",
            ahPriceCopper = 42_000L,
            copperPerDps = 2_896L
        )
        val scan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 12,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(candidate),
            refreshFailed = false,
            profileLabel = "Shadow Priest (Solo)"
        )
        val marketMap = mapOf(upgradeItem.itemId to sampleMarketSnap(upgradeItem.itemId, upgradeItem.name, 42_000L, 55_000L))
        val simResult = SimEngine.simulate(wita, SimConfig(FightStyle.PATCHWERK), marketMap)
        var activeIntent by mutableStateOf(CharacterPlayIntent.SOLO_DAMAGE)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                    SimScreen(
                        uiState = MaruUiState(
                            activeCharacter = wita,
                            characters = listOf(wita),
                            simResult = simResult,
                            activePlayIntent = activeIntent,
                            ahUpgradeScan = scan,
                            marketItems = marketMap
                        ),
                        onOpenArmory = {},
                        onSetPlayIntent = { activeIntent = it },
                        onScanAhUpgrades = {}
                    )
                }
            }
        }

        // Direct-entry Gear AH upgrades -> tapping anywhere on card opens comparison sheet directly without repeated "Why?" pills
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_${upgradeItem.itemId}"))
        assertTrue(
            "Per-row 'Why this upgrade?' pill must be removed",
            composeRule.onAllNodes(hasTestTag("gear_upgrade_maru_why_${upgradeItem.itemId}"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("gear_upgrade_card_${upgradeItem.itemId}").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_raw_stat_deltas", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("compare_weighted_contributions", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodes(
            hasText("Solo", substring = true) and hasAnyAncestor(hasTestTag("item_sheet_compare_view")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()

        // Switch Priest role live to Healing -> comparison sheet updates live to Healing profile!
        activeIntent = CharacterPlayIntent.HEALING
        composeRule.waitForIdle()
        composeRule.onAllNodes(
            hasText("Healing", substring = true) and hasAnyAncestor(hasTestTag("item_sheet_compare_view")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()
    }

    @Test
    fun gear_screen_streamlined_layout_toggles_leveling_and_moves_downrank_star_to_rank_9() {
        val shamanLv56 = drugShaman().copy(
            level = 56,
            spec = "Restoration",
            baseStats = CharacterStats(healingPower = 120.0, intellect = 210.0)
        )
        val staffItem = CatalogItem(
            itemId = 13006,
            name = "Mass of McGowan",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 57,
            requiredLevel = 52,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "World Drop",
            stats = CharacterStats(intellect = 10.0, stamina = 10.0, spirit = 8.0, healingPower = 24.0),
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60
        )
        val upgradeCandidate = UpgradeCandidateResult(
            item = staffItem,
            currentItemName = "Empty Main Hand slot",
            metricDelta = 30.0,
            pctGain = 10.0,
            metricUnit = "pts",
            longevityLabel = "Lv 52–60",
            ahPriceCopper = 80_000L,
            copperPerDps = 2_667L
        )
        val scan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 12,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(upgradeCandidate),
            refreshFailed = false,
            profileLabel = "Restoration Shaman"
        )
        val marketMap = mapOf(staffItem.itemId to sampleMarketSnap(staffItem.itemId, staffItem.name, 80_000L, 95_000L))
        var simConfig by mutableStateOf(SimConfig(FightStyle.PATCHWERK, leveling = true, levelingMode = true))
        val downrankRows = SimEngine.computeDownrankTable(shamanLv56, shamanLv56.baseStats)

        composeRule.setContent {
            val simResult = SimEngine.simulate(shamanLv56, simConfig, marketMap)
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    SimScreen(
                        uiState = MaruUiState(
                            activeCharacter = shamanLv56,
                            characters = listOf(shamanLv56),
                            simConfig = simConfig,
                            simResult = simResult,
                            downrankRows = downrankRows,
                            ahUpgradeScan = scan,
                            marketItems = marketMap
                        ),
                        onOpenArmory = {},
                        onSetLeveling = { lvl ->
                            simConfig = simConfig.copy(
                                leveling = lvl,
                                levelingMode = lvl,
                                bossLevelDelta = if (lvl) 0 else 3
                            )
                        },
                        onScanAhUpgrades = {}
                    )
                }
            }
        }

        // Unused sections must be completely gone
        listOf("Damage priority", "Talent path reference", "What-If Slot Preview", "Encounter & Buffs").forEach { removed ->
            assertTrue(
                "Removed section '$removed' should not exist",
                composeRule.onAllNodes(hasText(removed, substring = true), useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
            )
        }

        // 1 & 2. Cap-Aware Summary + Active Leveling vs. Endgame Toggle
        composeRule.onNodeWithTag("gear_mode_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("gear_mode_leveling").assertIsSelected()
        composeRule.onNodeWithTag("gear_cap_summary").assertIsDisplayed()

        // 3. AH Upgrades prominent with Leveling mode and Pawn % badge (AH tab defaults to Best value)
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_${staffItem.itemId}"))
        composeRule.onNodeWithTag("gear_upgrade_card_${staffItem.itemId}").assertIsDisplayed()
        composeRule.onAllNodes(
            hasText("+10%") and hasAnyAncestor(hasTestTag("gear_upgrade_card_${staffItem.itemId}")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()
        val rawPtsBadgeMatcher = SemanticsMatcher("has +X.XX pts badge") { node ->
            val texts = if (node.config.contains(SemanticsProperties.Text)) {
                node.config[SemanticsProperties.Text]
            } else {
                emptyList()
            }
            texts.any { Regex("""[+-]\d+(\.\d+)?\s+pts\b""").containsMatchIn(it.text) }
        }
        assertTrue(
            "AH upgrade card should not display raw +pts badge",
            composeRule.onAllNodes(
                rawPtsBadgeMatcher and hasAnyAncestor(hasTestTag("gear_upgrade_card_${staffItem.itemId}")),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )

        // Toggle to Endgame -> Weights & Upgrades switch to Endgame profile immediately
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_mode_toggle"))
        composeRule.onNodeWithTag("gear_mode_endgame").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("gear_mode_endgame").assertIsSelected()

        // 4. AH Gear Weights visible directly with Endgame active
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_weights_card"))
        composeRule.onNodeWithTag("gear_weights_card").assertIsDisplayed()
        composeRule.onAllNodes(
            hasText("Endgame", substring = true) and hasAnyAncestor(hasTestTag("gear_weights_card")),
            useUnmergedTree = true
        ).onFirst().assertIsDisplayed()

        // 5. Downrank Helper shows Rank 9 optimal without redundant star badges
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("downrank_best_Healing Wave"))
        composeRule.onNodeWithTag("downrank_best_Healing Wave", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(
            hasText("Optimal: Rank 9") and hasAnyAncestor(hasTestTag("downrank_best_Healing Wave")),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("downrank_max_Healing Wave", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("downrank_toggle_ranks_Healing Wave"))
        composeRule.onNodeWithTag("downrank_toggle_ranks_Healing Wave", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("downrank_row_Healing Wave_R9"))
        composeRule.onNodeWithTag("downrank_row_Healing Wave_R9", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            "Downrank star badges must be removed",
            composeRule.onAllNodes(hasTestTag("downrank_star_Healing Wave_R9"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty() &&
                composeRule.onAllNodes(hasTestTag("downrank_star_Healing Wave_R8"), useUnmergedTree = true)
                    .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun gold_and_market_screens_have_discoverable_maru_companion_matching_live_numbers() {
        val drug = drugShaman()
        val craftOpp = sampleCraftOpp()
        var filterState by mutableStateOf(MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS))
        var quickCheckOpened = false

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    MakeGoldScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            makeGoldFilter = filterState,
                            craftGoldOpportunities = listOf(craftOpp),
                            activeProfessionProfile = CharacterProfessionProfile(
                                characterId = drug.id,
                                professions = listOf(CharacterProfessionEntry(craftOpp.spec.profession, 300))
                            ),
                            marketLastSyncedMs = 1_796_560_000_000L
                        ),
                        onUpdateFilter = { reducer -> filterState = reducer(filterState) },
                        onRefreshMarket = {},
                        onSaveProfessions = { _, _, _, _ -> },
                        onPinFarm = {},
                        onPinCraft = {},
                        onUnpinPlan = {},
                        onOpenArmory = {},
                        onOpenQuickPriceCheck = { quickCheckOpened = true }
                    )
                }
            }
        }

        // Direct-entry empty Materials state is quiet (no empty-state mascot action)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("gold_materials_empty"))
        composeRule.onNodeWithTag("gold_materials_empty").assertIsDisplayed()
        assertTrue(
            "Empty materials must not show repeated Check a material mascot action",
            composeRule.onAllNodes(hasTestTag("gold_empty_maru_check"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )

        // Switch to Craft segment -> no per-card "Why craft?" pill; tapping the item opens recipe breakdown sheet
        filterState = MakeGoldFilterState(segment = MakeGoldSegment.CRAFT)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("craft_item_sheet_${craftOpp.spec.finishedItemId}"))
        assertTrue(
            "Per-row 'Why craft?' pill must be removed",
            composeRule.onAllNodes(hasTestTag("gold_craft_maru_why_${craftOpp.spec.finishedItemId}"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("craft_item_sheet_${craftOpp.spec.finishedItemId}").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("item_sheet_recipe_context", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("item_sheet_recipe_math_${craftOpp.spec.finishedItemId}", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun market_screen_opens_sheet_without_repeated_why_pills() {
        val drug = drugShaman()
        val item = ForeverCatalog.gearCatalog.first()
        val snapshot = sampleMarketSnap(item.itemId, item.name, 15_000L, 22_000L)
        var inspectedId: Int? = null
        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    AuctionsScreen(
                        uiState = MaruUiState(
                            activeCharacter = drug,
                            characters = listOf(drug),
                            marketItems = mapOf(item.itemId to snapshot),
                            marketLastSyncedMs = 1_796_560_000_000L
                        ),
                        onRefreshMarket = {},
                        onInspectMarketItem = { inspectedId = it }
                    )
                }
            }
        }
        assertTrue(
            "Market rows must not show repeated 'Why this price?' pill",
            composeRule.onAllNodes(hasTestTag("market_maru_why_${item.itemId}"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("market_item_card_${item.itemId}").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(item.itemId, inspectedId)
    }

    @Test
    fun guild_replay_people_centered_violence_loads_all_4_members_with_canonical_urls_and_null_for_elorah() = runTest {
        // Exact replay of live Blizzard GraphQL responses for People Centered Violence (EU Normal Horde)
        val essentialJson = """
            {
              "data": {
                "Guild": {
                  "name": "People Centered Violence",
                  "memberCount": 4,
                  "faction": { "enum": "HORDE", "name": "Horde" },
                  "ruleset": { "name": "Normal" }
                }
              }
            }
        """.trimIndent()
        val rosterJson = """
            {
              "data": {
                "Guild": {
                  "roster": [
                    {
                      "character": {
                        "_id": "eu-drug-freeyth",
                        "name": "Drug Freeyth",
                        "level": 52,
                        "url": "/en_us/character/eu/drug-freeyth",
                        "class": { "enum": "SHAMAN", "name": "Shaman" },
                        "race": { "name": "Tauren" },
                        "faction": { "enum": "HORDE" },
                        "isOutdated": false
                      },
                      "rank": { "id": 0, "name": null }
                    },
                    {
                      "character": {
                        "_id": "eu-gloria-lewiz",
                        "name": "Gloria Lewiz",
                        "level": 41,
                        "url": "/en_us/character/eu/gloria-lewiz",
                        "class": { "enum": "HUNTER", "name": "Hunter" },
                        "race": { "name": "Orc" },
                        "faction": { "enum": "HORDE" },
                        "isOutdated": false
                      },
                      "rank": { "id": 1, "name": null }
                    },
                    {
                      "character": {
                        "_id": "eu-wita-pargur",
                        "name": "Wita Pargur",
                        "level": 20,
                        "url": "/en_us/character/eu/wita-pargur",
                        "class": { "enum": "PRIEST", "name": "Priest" },
                        "race": { "name": "Undead" },
                        "faction": { "enum": "HORDE" },
                        "isOutdated": false
                      },
                      "rank": { "id": 1, "name": null }
                    },
                    {
                      "character": {
                        "_id": "eu-elorah-dahna",
                        "name": "Elorah Dahna",
                        "level": 1,
                        "url": null,
                        "class": { "enum": "SHAMAN", "name": "Shaman" },
                        "race": { "name": "Troll" },
                        "faction": { "enum": "HORDE" },
                        "isOutdated": false
                      },
                      "rank": { "id": 1, "name": null }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val client = ForeverArmorySearchAndGuildClient(
            clockMillis = { 1_796_560_000_000L },
            graphqlPostFetcher = { _, body ->
                when {
                    body.contains("GetEssentialGuildData") -> Result.success(ArmoryHttpResponse(200, essentialJson))
                    body.contains("GetGuildRoster") -> Result.success(ArmoryHttpResponse(200, rosterJson))
                    else -> Result.success(ArmoryHttpResponse(404, "{}"))
                }
            }
        )

        val result = client.fetchGuildSnapshot(WowRegion.EU, "people-centered-violence")
        assertTrue("Guild fetch should succeed", result is GuildFetchResult.Success)
        val snap = (result as GuildFetchResult.Success).snapshot

        assertEquals(4, snap.memberCount)
        assertTrue("All 4 members must load without collapsing on 'eu' region token", snap.isComplete)
        assertFalse(snap.isPartialRoster)
        assertEquals(
            listOf("drug-freeyth", "gloria-lewiz", "wita-pargur", "elorah-dahna"),
            snap.members.map { it.normalizedSlug }
        )

        val bySlug = snap.members.associateBy { it.normalizedSlug }
        assertEquals(
            "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/drug-freeyth",
            bySlug["drug-freeyth"]?.armoryUrl
        )
        assertEquals(
            "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/gloria-lewiz",
            bySlug["gloria-lewiz"]?.armoryUrl
        )
        assertEquals(
            "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/wita-pargur",
            bySlug["wita-pargur"]?.armoryUrl
        )
        assertNull(
            "Elorah Dahna has url:null in Blizzard GraphQL and must NOT get a broken guessed profile URL",
            bySlug["elorah-dahna"]?.armoryUrl
        )
    }

    @Test
    fun guild_missing_level_and_rank_never_fabricate_level_1_or_rank_0_and_partial_roster_is_honest() = runTest {
        val essentialJson = """{"data":{"Guild":{"name":"People Centered Violence","memberCount":4,"faction":{"enum":"HORDE"},"ruleset":{"name":"Normal"}}}}"""
        val partialJson = """
            {
              "data": {
                "Guild": {
                  "roster": [
                    {
                      "character": {
                        "_id": "eu-drug-freeyth",
                        "name": "Drug Freeyth",
                        "level": 52,
                        "url": "/en_us/character/eu/drug-freeyth",
                        "class": { "enum": "SHAMAN" }
                      },
                      "rank": { "id": 0, "name": null }
                    },
                    {
                      "character": {
                        "_id": "eu-mystery-alt",
                        "name": "Mystery Alt",
                        "level": null,
                        "url": null,
                        "class": { "enum": "MAGE" }
                      },
                      "rank": null
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val client = ForeverArmorySearchAndGuildClient(
            clockMillis = { 1_796_560_000_000L },
            graphqlPostFetcher = { _, body ->
                if (body.contains("GetEssentialGuildData")) Result.success(ArmoryHttpResponse(200, essentialJson))
                else Result.success(ArmoryHttpResponse(200, partialJson))
            }
        )
        val snap = (client.fetchGuildSnapshot(WowRegion.EU, "people-centered-violence") as GuildFetchResult.Success).snapshot
        val mystery = snap.members.first { it.normalizedSlug == "mystery-alt" }

        assertEquals(0, mystery.level)
        assertFalse(mystery.hasVerifiedLevel)
        assertEquals("Level unknown", mystery.displayLevel)
        assertEquals(-1, mystery.rankId)
        assertNull("Missing rank must stay null, never default to Guild Master", mystery.displayRank)
        assertTrue(snap.isPartialRoster)

        // Verify SharedPreferences persistence also preserves unknown level=0 / rankId=-1 cleanly
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsName = "test_guild_unknown_${System.nanoTime()}"
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        val record = GuildLedger.recordSync(null, snap)
        store1.saveFollowedGuild(record)
        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val restoredMystery = store2.state.value.followedGuilds.values.single().latest!!.members.first { it.normalizedSlug == "mystery-alt" }
        assertEquals(0, restoredMystery.level)
        assertEquals(-1, restoredMystery.rankId)
        assertNull(restoredMystery.displayRank)

        // Verify partial roster preserves last complete snapshot & never infers departures from missing rows
        val fullSnap = samplePeopleCenteredViolenceSnapshot(1_796_550_000_000L)
        val fullRec = GuildLedger.recordSync(null, fullSnap)
        val afterPartial = GuildLedger.recordSync(fullRec, snap.copy(observedAtEpochMs = 1_796_560_000_000L))
        assertTrue("Partial sync must NOT emit false LEFT departures", afterPartial.lastMilestones.none { it.kind.name == "LEFT" })
        assertTrue("Last complete snapshot must remain preserved", afterPartial.latest!!.members.size >= 4)

        // Verify partial-roster UI copy for 2 of 4 members with verified levels and no nearby match
        val twoOfFourVerified = GuildSnapshot(
            guildKey = GuildLedger.guildKey(WowRegion.EU, "people-centered-violence"),
            slug = "people-centered-violence",
            name = "People Centered Violence",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = 4,
            members = listOf(
                GuildRosterMemberSnapshot("drug-freeyth", "Drug Freeyth", 52, WowClass.SHAMAN, 0, null),
                GuildRosterMemberSnapshot("elorah-dahna", "Elorah Dahna", 1, WowClass.SHAMAN, 1, null, armoryUrl = null)
            ),
            observedAtEpochMs = 1_796_560_000_000L,
            guildUrl = GuildLedger.canonicalGuildUrl(WowRegion.EU, "people-centered-violence"),
            isComplete = false
        )
        val partialRecord = GuildLedger.recordSync(
            GuildLedger.recordSync(null, twoOfFourVerified),
            twoOfFourVerified.copy(observedAtEpochMs = 1_796_561_000_000L)
        )
        val drug = drugShaman()
        val drugProfile = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "People Centered Violence"
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                com.example.ui.screens.GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = drug,
                        characters = listOf(drug),
                        savedArmoryProfile = drugProfile,
                        followedGuilds = listOf(partialRecord)
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = true,
                    onNearLevelOnlyChange = {},
                    onBack = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    nowMs = 1_796_562_000_000L
                )
            }
        }
        composeRule.onNodeWithText("Checked 2 of 4 members.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("No changes among the members checked.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list").performScrollToKey("guild_roster_empty")
        composeRule.onNodeWithText("No nearby match among the members checked.", substring = true).assertIsDisplayed()
    }

    @Test
    fun inspect_guildmate_without_public_armory_url_shows_calm_roster_sheet_without_http_500() {
        val drug = drugShaman()
        val snap = samplePeopleCenteredViolenceSnapshot()
        val elorah = snap.members.first { it.normalizedSlug == "elorah-dahna" }
        var fetcherCalled = false

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            personalStore = InMemoryPersonalStore(),
            armoryLinkClient = com.example.data.ForeverArmoryLinkClient(
                htmlFetcher = { _ ->
                    fetcherCalled = true
                    error("Should NOT make network call when armoryUrl is null")
                }
            ),
            autoFetchOnInit = false
        )

        var observedState: GuildmateInspectionState? = null
        composeRule.setContent {
            val uiState by vm.uiState.collectAsState()
            observedState = uiState.inspectedGuildmate
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                uiState.inspectedGuildmate?.let { state ->
                    GuildmateReadOnlySheetContent(
                        state = state,
                        marketItems = emptyMap(),
                        alreadySavedAsCharacter = false,
                        onAddAsMyCharacter = {},
                        onDismiss = {}
                    )
                }
            }
        }

        vm.inspectGuildmate(elorah, snap.name, snap.region)
        composeRule.waitUntil(3_000L) { observedState != null }
        val state = observedState
        assertNotNull(state)
        assertFalse("Must NOT call network for null armoryUrl", fetcherCalled)
        assertFalse(state!!.isLoading)
        assertNull("Must NOT report an HTTP 500 error", state.errorMessage)
        assertNotNull("Should provide calm profileUnavailableNote", state.profileUnavailableNote)

        composeRule.onNodeWithTag("guildmate_sheet_unavailable").assertIsDisplayed()
        composeRule.onNodeWithText("Public Armory profile not published").assertIsDisplayed()
        composeRule.onNodeWithText("500", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("guildmate_sheet_add_button").assertDoesNotExist()
    }

    @Test
    fun render_360dp_and_1_3x_verification_screenshots() {
        val wita = witaPriest()
        val drug = drugShaman()
        val mage = frostyMage()
        val guildSnap = samplePeopleCenteredViolenceSnapshot()
        val guildRec = GuildLedger.recordSync(
            GuildLedger.recordSync(null, guildSnap),
            guildSnap.copy(observedAtEpochMs = 1_796_561_000_000L)
        )
        val craftOpp = sampleCraftOpp()

        val upgradeItem = com.example.domain.CatalogItem(
            itemId = 4322,
            name = "Enchanter's Cowl",
            slot = GearSlot.HEAD,
            rarity = ItemRarity.UNCOMMON,
            itemLevel = 24,
            requiredLevel = 19,
            acquireType = com.example.domain.ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Tailoring / AH BoE",
            stats = CharacterStats(intellect = 7.0, spirit = 5.0, spellPower = 6.0, healingPower = 11.0),
            suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 32
        )
        val ahScan = UpgradeScanResult(
            observed = 1_796_560_000_000L,
            scored = 12,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(
                UpgradeCandidateResult(
                    item = upgradeItem,
                    currentItemName = "Reinforced Woolen Cowl",
                    metricDelta = 14.5,
                    pctGain = 9.4,
                    metricUnit = "EP",
                    longevityLabel = "Lv 20–32",
                    ahPriceCopper = 42_000L,
                    copperPerDps = 2_896L
                )
            ),
            refreshFailed = false,
            profileLabel = "Shadow Priest (Solo)"
        )
        val marketMap = mapOf(upgradeItem.itemId to sampleMarketSnap(upgradeItem.itemId, upgradeItem.name, 42_000L, 55_000L))

        var screenId by mutableStateOf("wita_shell")
        var fontScaleOverride by mutableStateOf(1.0f)

        val witaStore = InMemoryPersonalStore().apply {
            updateAppearance {
                com.example.domain.AppearanceSettings(
                    useClassColor = false,
                    matchMaruClassLook = true,
                    darkTheme = true,
                    showResetTimers = true
                )
            }
            saveFollowedGuild(guildRec)
        }
        val witaVm = MaruViewModel(
            repository = FakeRepo(listOf(drug, wita), wita.id),
            marketClient = SaddlebagAndNewsClient(),
            currentUserId = "local",
            personalStore = witaStore,
            autoFetchOnInit = false
        )

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = fontScaleOverride)) {
                when (screenId) {
                    "wita_shell" -> MaruCompanionShell(viewModel = witaVm)
                    "wita_open" -> MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                CampfireScreen(
                                    uiState = MaruUiState(activeCharacter = wita, characters = listOf(drug, wita), followedGuilds = listOf(guildRec)),
                                    onNavigateTab = {}, onOpenGold = {}, onPreviewFixInSim = { _, _ -> }, onInspectMarketItem = {}, onOpenQuickPriceCheck = {},
                                    initialBlinkPreview = false, nowMs = 1_796_560_000_000L
                                )
                            }
                        }
                    }
                    "wita_blink" -> MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                CampfireScreen(
                                    uiState = MaruUiState(activeCharacter = wita, characters = listOf(drug, wita), followedGuilds = listOf(guildRec)),
                                    onNavigateTab = {}, onOpenGold = {}, onPreviewFixInSim = { _, _ -> }, onInspectMarketItem = {}, onOpenQuickPriceCheck = {},
                                    initialBlinkPreview = true, reducedMotionOverride = true, nowMs = 1_796_560_000_000L
                                )
                            }
                        }
                    }
                    "drug_open" -> MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                CampfireScreen(
                                    uiState = MaruUiState(activeCharacter = drug, characters = listOf(drug, wita), followedGuilds = listOf(guildRec)),
                                    onNavigateTab = {}, onOpenGold = {}, onPreviewFixInSim = { _, _ -> }, onInspectMarketItem = {}, onOpenQuickPriceCheck = {},
                                    initialBlinkPreview = false, nowMs = 1_796_560_000_000L
                                )
                            }
                        }
                    }
                    "drug_blink" -> MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                CampfireScreen(
                                    uiState = MaruUiState(activeCharacter = drug, characters = listOf(drug, wita), followedGuilds = listOf(guildRec)),
                                    onNavigateTab = {}, onOpenGold = {}, onPreviewFixInSim = { _, _ -> }, onInspectMarketItem = {}, onOpenQuickPriceCheck = {},
                                    initialBlinkPreview = true, reducedMotionOverride = true, nowMs = 1_796_560_000_000L
                                )
                            }
                        }
                    }
                    "mage_fallback" -> MaruTheme(darkTheme = true, activeClass = WowClass.MAGE, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.MAGE, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                CampfireScreen(
                                    uiState = MaruUiState(activeCharacter = mage, characters = listOf(mage)),
                                    onNavigateTab = {}, onOpenGold = {}, onPreviewFixInSim = { _, _ -> }, onInspectMarketItem = {}, onOpenQuickPriceCheck = {},
                                    nowMs = 1_796_560_000_000L
                                )
                            }
                        }
                    }
                    "gear_why" -> MaruTheme(darkTheme = true, activeClass = WowClass.PRIEST, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.PRIEST, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                SimScreen(
                                    uiState = MaruUiState(
                                        activeCharacter = wita,
                                        characters = listOf(wita),
                                        simResult = SimEngine.simulate(wita, SimConfig(FightStyle.PATCHWERK), marketMap),
                                        activePlayIntent = CharacterPlayIntent.SOLO_DAMAGE,
                                        ahUpgradeScan = ahScan,
                                        marketItems = marketMap
                                    ),
                                    onOpenArmory = {}, onScanAhUpgrades = {}
                                )
                            }
                        }
                    }
                    "gold_why" -> MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                MakeGoldScreen(
                                    uiState = MaruUiState(
                                        activeCharacter = drug,
                                        characters = listOf(drug),
                                        makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.CRAFT),
                                        craftGoldOpportunities = listOf(craftOpp),
                                        activeProfessionProfile = CharacterProfessionProfile(
                                            characterId = drug.id,
                                            professions = listOf(CharacterProfessionEntry(craftOpp.spec.profession, 300))
                                        ),
                                        marketLastSyncedMs = 1_796_560_000_000L
                                    ),
                                    onUpdateFilter = {}, onRefreshMarket = {}, onSaveProfessions = { _, _, _, _ -> },
                                    onPinFarm = {}, onPinCraft = {}, onUnpinPlan = {}, onOpenArmory = {}
                                )
                            }
                        }
                    }
                    "guild_4of4" -> MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                        CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                val drugProfile = com.example.data.SavedArmoryProfileRecord(
                                    armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
                                    locale = "en-us",
                                    characterId = drug.id,
                                    cachedCharacter = drug,
                                    guildName = guildRec.name
                                )
                                com.example.ui.screens.GuildScreen(
                                    uiState = MaruUiState(
                                        activeCharacter = drug,
                                        characters = listOf(drug, wita),
                                        savedArmoryProfile = drugProfile,
                                        followedGuilds = listOf(guildRec)
                                    ),
                                    searchQuery = "",
                                    onSearchQueryChange = {},
                                    nearLevelOnly = false,
                                    onNearLevelOnlyChange = {},
                                    onBack = {},
                                    onFollowGuild = { _, _, _ -> },
                                    onSyncGuild = {},
                                    onSelectManualGuild = {},
                                    onInspectGuildmate = { _, _, _ -> },
                                    onOpenArmory = {},
                                    nowMs = 1_796_562_000_000L
                                )
                            }
                        }
                    }
                    "elorah_sheet" -> MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).padding(top = 12.dp)) {
                            GuildmateReadOnlySheetContent(
                                state = GuildmateInspectionState(
                                    member = guildSnap.members.last(),
                                    guildName = guildSnap.name,
                                    region = guildSnap.region,
                                    isLoading = false,
                                    profileUnavailableNote = "Blizzard has not published a public Forever Armory profile for Elorah Dahna yet (common for newly created or level 1 characters). Showing the guild roster details instead."
                                ),
                                marketItems = emptyMap(),
                                alreadySavedAsCharacter = false,
                                onAddAsMyCharacter = {},
                                onDismiss = {}
                            )
                        }
                    }
                }
            }
        }

        // 1. Wita full shell (compact header + Priest Campfire + "Gear" nav)
        screenId = "wita_shell"
        fontScaleOverride = 1.0f
        captureUiPng("01_shell_wita_priest_360dp.png")

        // 2. Wita open eyes vs blink frame
        screenId = "wita_open"
        captureUiPng("02_campfire_wita_open_360dp.png")
        screenId = "wita_blink"
        captureUiPng("03_campfire_wita_blink_360dp.png")

        // 3. Drug open eyes vs blink frame
        screenId = "drug_open"
        captureUiPng("04_campfire_drug_open_360dp.png")
        screenId = "drug_blink"
        captureUiPng("05_campfire_drug_blink_360dp.png")

        // 4. Fallback Mage single-dog hearth
        screenId = "mage_fallback"
        captureUiPng("06_campfire_mage_fallback_360dp.png")

        // 5. Wita shell at 1.3x font scale
        screenId = "wita_shell"
        fontScaleOverride = 1.3f
        captureUiPng("07_shell_wita_1_3x_font_360dp.png")

        // 6. Gear tab 1-tap comparison sheet (no repeated "Why?" pill)
        fontScaleOverride = 1.0f
        screenId = "gear_why"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_${upgradeItem.itemId}"))
        composeRule.onNodeWithTag("gear_upgrade_card_${upgradeItem.itemId}").performClick()
        composeRule.onNodeWithTag("item_sheet_compare_view", useUnmergedTree = true).assertIsDisplayed()
        captureUiPng("08_gear_maru_why_upgrade_360dp.png")
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performScrollTo().performClick()

        // 7. Gold tab Craft recipe breakdown sheet (no repeated "Why?" pill)
        screenId = "gold_why"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("make_gold_list").performScrollToNode(hasTestTag("craft_item_sheet_${craftOpp.spec.finishedItemId}"))
        composeRule.onNodeWithTag("craft_item_sheet_${craftOpp.spec.finishedItemId}").performClick()
        composeRule.onNodeWithTag("item_sheet_recipe_context", useUnmergedTree = true).assertIsDisplayed()
        captureUiPng("09_gold_maru_why_craft_360dp.png")
        composeRule.onNodeWithTag("item_sheet_close_button", useUnmergedTree = true).performScrollTo().performClick()

        // 8. Guild 4 of 4 panel + Elorah Dahna calm read-only sheet
        screenId = "guild_4of4"
        composeRule.waitForIdle()
        captureUiPng("10_campfire_guild_4of4_360dp.png")

        screenId = "elorah_sheet"
        captureUiPng("11_guildmate_elorah_sheet_360dp.png")
    }

    @Test
    fun campfire_sync_all_triggers_full_pipeline_and_tapping_guild_alert_clears_it_to_caught_up_pill() {
        val nowMs = 1_796_562_000_000L
        val drug = drugShaman()
        val drugProfile = com.example.data.SavedArmoryProfileRecord(
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug-freeyth"),
            locale = "en-us",
            characterId = drug.id,
            cachedCharacter = drug,
            guildName = "People Centered Violence",
            lastSuccessfulImportMs = nowMs - 3_600_000L
        )
        val guildSnap1 = samplePeopleCenteredViolenceSnapshot(nowMs - 7_200_000L)
        val guildSnap2 = guildSnap1.copy(
            memberCount = guildSnap1.memberCount + 1,
            members = guildSnap1.members + GuildRosterMemberSnapshot(
                "borack-zwiback",
                "Borack Zwiback",
                14,
                WowClass.WARRIOR,
                1,
                null
            ),
            observedAtEpochMs = nowMs - 1_800_000L
        )
        val guildRec = GuildLedger.recordSync(GuildLedger.recordSync(null, guildSnap1), guildSnap2)

        val store = InMemoryPersonalStore().apply {
            saveArmoryProfile(drugProfile)
            saveFollowedGuild(guildRec)
        }

        var armoryCalls = 0
        var guildCalls = 0
        var marketCalls = 0

        val vm = MaruViewModel(
            repository = FakeRepo(listOf(drug), drug.id),
            marketClient = SaddlebagAndNewsClient(),
            currentUserId = "local",
            personalStore = store,
            armoryLinkClient = com.example.data.ForeverArmoryLinkClient(
                ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined,
                htmlFetcher = {
                    armoryCalls += 1
                    Result.failure(IllegalStateException("offline test stub"))
                }
            ),
            guildFetcher = { _, _, _ ->
                guildCalls += 1
                GuildFetchResult.Success(guildSnap2.copy(observedAtEpochMs = nowMs))
            },
            marketLoader = { region, ruleset, faction, _ ->
                marketCalls += 1
                com.example.data.MarketFetchBundle(
                    region = region,
                    ruleset = ruleset,
                    items = emptyMap(),
                    sourceSummary = "Live AH",
                    lastSyncedEpochMs = nowMs,
                    isLiveApi = true,
                    diagnostics = com.example.data.MarketRefreshDiagnostics(
                        outcome = com.example.data.MarketRefreshOutcome.VERIFIED_QUOTES,
                        region = region,
                        ruleset = ruleset,
                        playerSummary = "Live AH synced",
                        technicalDetails = "test stub",
                        endpointLabel = "test",
                        attemptedAtEpochMs = nowMs
                    ),
                    faction = faction
                )
            },
            clockMillis = { nowMs },
            tickIntervalMs = 0L,
            autoFetchOnInit = false
        )

        composeRule.setContent {
            MaruCompanionShell(viewModel = vm)
        }

        // 1. Above-the-fold Sync All is visible without scrolling and runs Character + Guild + AH sync
        composeRule.onNodeWithTag("campfire_header_sync_all").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals("Character Armory sync should run", 1, armoryCalls)
        assertEquals("Guild roster sync should run", 1, guildCalls)
        assertEquals("Auction House sync should run", 1, marketCalls)
        assertNull("Sync should finish cleanly", vm.uiState.value.syncKey)

        // 2. Unread guild join alert is shown; tapping it marks it seen and navigates to Guild
        composeRule.onNodeWithTag("campfire_list").performScrollToNode(hasTestTag("campfire_guild_entry_row"))
        composeRule.onNodeWithTag("campfire_guild_entry_row").assertIsDisplayed()
        composeRule.onNodeWithText("People Centered Violence", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Borack Zwiback", substring = true, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_guild_entry_row").performClick()
        composeRule.waitForIdle()
        assertEquals(MaruTab.GUILD, vm.uiState.value.selectedTab)
        assertNotNull(vm.uiState.value.lastSeenGuildEventKey)

        // 3. Returning to Campfire collapses the seen alert into the compact "All caught up" pill
        composeRule.onNodeWithTag("nav_tab_campfire").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_list").performScrollToNode(hasTestTag("campfire_guild_caught_up_pill"))
        composeRule.onNodeWithTag("campfire_guild_caught_up_pill").assertIsDisplayed()
        composeRule.onNodeWithText("People Centered Violence", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("All caught up", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            "Stale join alert must not remain after viewing",
            composeRule.onAllNodes(hasTestTag("campfire_guild_entry_row"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
    }
}
