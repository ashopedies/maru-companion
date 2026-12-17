package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ApplicationProvider
import com.example.data.InMemoryPersonalStore
import com.example.data.MaruTransferBundle
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.TrainerSpellsLuaParser
import com.example.data.TransferPreferences
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MakeGoldSegment
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.rankMaterials
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrainerSpellsRecipeScanTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val nowMs = 1_796_570_085_000L

    private fun testAlchemist() = ForeverCharacter(
        id = "char_alch_1",
        name = "Vaelis",
        wowClass = WowClass.MAGE,
        spec = "Frost",
        level = 60,
        averageItemLevel = 60,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun quote(itemId: Int, name: String, copper: Long) =
        ProactiveSynthesizer.unobservedMarketItem(
            itemId = itemId,
            name = name,
            category = "Consumable",
            rarity = ItemRarity.COMMON,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            refreshFailed = false
        ).copy(
            minBuyoutCopper = copper,
            quantity = 12,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = nowMs - 300_000L,
            sourceLabel = "AHledger"
        )

    @Test
    fun makeGoldEngine_prefersLiveScannedReagentsOverStaticCatalogAndTracksPersistence() {
        val luaSnippet = """
            TrainerSpells_Global = {
                ["characters"] = {
                    ["Vaelis-Everlook"] = {
                        ["name"] = "Vaelis",
                        ["realm"] = "Everlook",
                        ["class"] = "MAGE",
                        ["updatedAt"] = 1796570000,
                        ["professions"] = {
                            ["Alchemy"] = {
                                ["skillLevel"] = 300,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [17580] = true,
                                    [994010] = false,
                                },
                            },
                        },
                    },
                },
            }
            TrainerSpells_ProfessionData = {
                ["Alchemy"] = {
                    [17580] = {
                        ["name"] = "Major Rejuvenation Potion",
                        ["itemID"] = 18253,
                        ["reqSkill"] = 300,
                        ["reagents"] = {
                            { ["id"] = 10286, ["name"] = "Heart of the Wild", ["count"] = 3 },
                            { ["id"] = 13464, ["name"] = "Golden Sansam", ["count"] = 2 },
                            { ["id"] = 13463, ["name"] = "Dreamfoil", ["count"] = 2 },
                            { ["id"] = 8925, ["name"] = "Crystal Vial", ["count"] = 1 },
                        },
                    },
                    [994010] = {
                        ["name"] = "Forever Flask of Wisdom",
                        ["itemID"] = 99401,
                        ["reqSkill"] = 300,
                        ["reagents"] = {
                            { ["id"] = 10286, ["name"] = "Heart of the Wild", ["count"] = 2 },
                            { ["id"] = 13463, ["name"] = "Dreamfoil", ["count"] = 3 },
                            { ["id"] = 8925, ["name"] = "Crystal Vial", ["count"] = 1 },
                        },
                    },
                },
            }
        """.trimIndent()

        val parsed = TrainerSpellsLuaParser.parse(luaSnippet)
        val scan = parsed.characters.single()
        val hero = testAlchemist()
        val scannedRecipes = scan.toScannedProfessionRecipes(parsed.spellMetadataById)
        val scannedProfile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = scan.toProfessionEntries(),
            knownRecipeIds = scan.knownCraftedItemIds(parsed.spellMetadataById),
            ownedMaterials = mapOf(10286 to 4),
            scannedRecipes = scannedRecipes
        )

        val market = mapOf(
            18253 to quote(18253, "Major Rejuvenation Potion", 60_000L),
            99401 to quote(99401, "Forever Flask of Wisdom", 120_000L),
            10286 to quote(10286, "Heart of the Wild", 8_000L),
            13464 to quote(13464, "Golden Sansam", 2_000L),
            13463 to quote(13463, "Dreamfoil", 4_000L),
            8925 to quote(8925, "Crystal Vial", 500L)
        )

        val evaluated = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = scannedProfile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = nowMs
        )

        val rejuv = evaluated.first { it.spec.finishedItemId == 18253 }
        assertTrue(rejuv.isScannedFromAddon)
        assertTrue(rejuv.isRecipeConfirmedKnown)
        assertFalse(rejuv.isScannedUnlearned)
        val heartReagent = rejuv.reagents.first { it.itemId == 10286 }
        assertEquals(3, heartReagent.requiredQty)
        assertEquals(36_500L, rejuv.fullMaterialCostCopper)

        val foreverFlask = evaluated.first { it.spec.finishedItemId == 99401 }
        assertTrue(foreverFlask.isScannedFromAddon)
        assertFalse(foreverFlask.isRecipeConfirmedKnown)
        assertTrue(foreverFlask.isScannedUnlearned)
        assertTrue(foreverFlask.shouldShowUnlearnedBadge)
        assertTrue((foreverFlask.estimatedEconomicMarginCopper ?: 0L) > 0L)

        // Persistence round-trip through SharedPreferencesPersonalStore & PhoneTransferCodec
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("trainer_spells_recipe_scan_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val store = SharedPreferencesPersonalStore(prefs)
        store.saveProfessionProfile(scannedProfile)
        val reloaded = SharedPreferencesPersonalStore(prefs).state.value.professionProfiles[hero.id]
        assertNotNull(reloaded)
        assertEquals(2, reloaded!!.scannedRecipes["Alchemy"]?.entries?.size)

        val encoded = PhoneTransferCodec.encodeBundle(
            MaruTransferBundle(
                exportedAtEpochMs = nowMs,
                preferences = TransferPreferences("EU", "Normal", "HORDE", hero.id, nowMs),
                characters = listOf(hero),
                simProfiles = emptyList(),
                personalState = store.state.value
            )
        )
        val decoded = PhoneTransferCodec.decodeBundle(encoded).getOrThrow()
        assertEquals(
            3,
            decoded.personalState.professionProfiles[hero.id]
                ?.scannedRecipes?.get("Alchemy")
                ?.entries?.first { it.craftedItemId == 18253 }
                ?.reagents?.first { it.id == 10286 }?.count
        )
    }

    @Test
    fun materialsAndCraftCards_surfaceUnlearnedBadgeForActiveProfessionOnly() {
        val luaSnippet = """
            TrainerSpells_Global = {
                ["characters"] = {
                    ["Vaelis-Everlook"] = {
                        ["name"] = "Vaelis",
                        ["realm"] = "Everlook",
                        ["class"] = "MAGE",
                        ["professions"] = {
                            ["Alchemy"] = {
                                ["skillLevel"] = 300,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [995550] = false,
                                },
                            },
                            ["Blacksmithing"] = {
                                ["skillLevel"] = 300,
                                ["maxSkillLevel"] = 300,
                                ["recipes"] = {
                                    [996660] = false,
                                },
                            },
                        },
                    },
                },
            }
            TrainerSpells_ProfessionData = {
                ["Alchemy"] = {
                    [995550] = {
                        ["name"] = "Elixir of Forever Power",
                        ["itemID"] = 99555,
                        ["reqSkill"] = 300,
                        ["reagents"] = {
                            { ["id"] = 13463, ["name"] = "Dreamfoil", ["count"] = 1 },
                            { ["id"] = 8925, ["name"] = "Crystal Vial", ["count"] = 1 },
                        },
                    },
                },
                ["Blacksmithing"] = {
                    [996660] = {
                        ["name"] = "Other Profession Blade",
                        ["itemID"] = 99666,
                        ["reqSkill"] = 300,
                        ["reagents"] = {
                            { ["id"] = 13463, ["name"] = "Dreamfoil", ["count"] = 1 },
                        },
                    },
                },
            }
        """.trimIndent()

        val parsed = TrainerSpellsLuaParser.parse(luaSnippet)
        val scan = parsed.characters.single()
        val hero = testAlchemist()
        // Active character ONLY has Alchemy (not Blacksmithing)
        val profile = CharacterProfessionProfile(
            characterId = hero.id,
            professions = listOf(CharacterProfessionEntry("Alchemy", 300)),
            knownRecipeIds = emptySet(),
            ownedMaterials = mapOf(13463 to 2),
            scannedRecipes = scan.toScannedProfessionRecipes(parsed.spellMetadataById)
        )
        val market = mapOf(
            99555 to quote(99555, "Elixir of Forever Power", 80_000L),
            99666 to quote(99666, "Other Profession Blade", 90_000L),
            13463 to quote(13463, "Dreamfoil", 4_000L),
            8925 to quote(8925, "Crystal Vial", 500L)
        )
        val crafts = MakeGoldEngine.evaluateCrafts(
            character = hero,
            profile = profile,
            marketMap = market,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = nowMs
        )
        val eligibleCrafts = crafts.filter { profile.hasProfession(it.spec.profession) }
        assertTrue(eligibleCrafts.any { it.spec.finishedItemId == 99555 })
        assertFalse(eligibleCrafts.any { it.spec.finishedItemId == 99666 })

        val decisions = rankMaterials(
            ids = setOf(13463),
            eligible = eligibleCrafts,
            book = emptyList(),
            profile = profile
        )
        assertEquals(99555, decisions.single().best?.spec?.finishedItemId)

        val state = MaruUiState(
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            activeCharacter = hero,
            activeProfessionProfile = profile,
            marketItems = market,
            craftGoldOpportunities = eligibleCrafts,
            makeGoldFilter = MakeGoldFilterState(segment = MakeGoldSegment.PROFESSIONS)
        )
        composeRule.setContent {
            MaruTheme {
                MakeGoldScreen(
                    uiState = state,
                    onUpdateFilter = {},
                    onRefreshMarket = {},
                    onSaveProfessions = { _, _, _, _ -> },
                    onPinFarm = {},
                    onPinCraft = {},
                    onUnpinPlan = {},
                    onOpenArmory = {},
                    onPickLinkedLuaFiles = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_recipes_lua_button").assertIsDisplayed()
        composeRule.onNodeWithTag("make_gold_list").performScrollToKey("material_13463")
        composeRule.onNodeWithTag("material_unlearned_badge_13463", useUnmergedTree = true).assertIsDisplayed()
    }
}
