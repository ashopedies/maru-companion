package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.Icon
import androidx.core.view.WindowCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.AttuneChainDefinition
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttunePackageDiff
import com.example.data.AttuneStepDefinition
import com.example.data.AttuneStepKind
import com.example.data.AttuneStepRefType
import com.example.data.AttuneZipImportResult
import com.example.data.AttuneZipImporter
import com.example.data.HearthKeepsakeKind
import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.TransferPreferences
import com.example.data.WowheadReagentLookupClient
import com.example.data.canonicalAttuneDefinitionsString
import com.example.data.decodeAttunePackageJson
import com.example.data.encodeAttunePackageJson
import com.example.data.sha256Hex
import com.example.domain.BlizzardRenderIconUrlProvider
import com.example.domain.BoundedNegativeIconCache
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowIconCategory
import com.example.domain.WowIconResolver
import com.example.domain.WowIconSource
import com.example.domain.WowIconUrlProvider
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.WowheadReagentLookupCacheEntry
import com.example.domain.WowheadZamimgIconUrlProvider
import com.example.ui.components.HearthItemIcon
import com.example.ui.components.LocalVerifiedItemIcons
import com.example.ui.components.LocalWowIconOfflineMode
import com.example.ui.components.SketchbookKeepsakeAsset
import com.example.ui.components.VerifiedItemIconRegistry
import com.example.ui.components.WowIconBadge
import com.example.ui.components.WowIconImageLoader
import com.example.ui.components.buildVerifiedItemIconRegistry
import com.example.ui.components.itemCategoryIcon
import com.example.ui.components.resolveHearthKeepsakeAsset
import com.example.ui.components.resolveSketchbookKeepsakeAsset
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.room.Room
import coil.ImageLoader
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import com.example.data.ForeverArmoryLinkClient
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.domain.CharacterStats
import com.example.domain.WowItemIconCatalog
import com.example.ui.components.BaseItemFacts
import com.example.ui.components.ItemSwapComparison
import com.example.ui.components.LocalWowIconImageLoader
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.MaruItemSheetData
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xxhdpi")
class WowIconSystemTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun normalizeIconName_handlesWowPathsSlashesCasingAndExtensions() {
        assertEquals("inv_misc_bag_08", WowIconResolver.normalizeIconName("""Interface\Icons\INV_Misc_Bag_08"""))
        assertEquals("inv_misc_bag_08", WowIconResolver.normalizeIconName("interface/icons/INV_Misc_Bag_08.BLP"))
        assertEquals("spell_nature_healingtouch", WowIconResolver.normalizeIconName("Spell_Nature_HealingTouch.tga"))
        assertEquals("inv_trinket_naxxramas06", WowIconResolver.normalizeIconName("  INV_Trinket_Naxxramas06.jpg  "))
        assertEquals("trade_alchemy", WowIconResolver.normalizeIconName("icons/trade_alchemy.png"))
        assertEquals("classicon_shaman", WowIconResolver.normalizeIconName("classicon_shaman.webp"))
    }

    @Test
    fun normalizeIconName_rejectsInvalidPathsUrlsAndNumericIds() {
        assertNull(WowIconResolver.normalizeIconName(null))
        assertNull(WowIconResolver.normalizeIconName(""))
        assertNull(WowIconResolver.normalizeIconName("   "))
        // Must never treat numeric item IDs, display IDs, or FileDataIDs as icon filenames
        assertNull(WowIconResolver.normalizeIconName("134400"))
        assertNull(WowIconResolver.normalizeIconName("19019"))
        assertNull(WowIconResolver.normalizeIconName("0"))
        // Must reject traversal, URLs, query strings, and spaces
        assertNull(WowIconResolver.normalizeIconName("../inv_misc_bag_08"))
        assertNull(WowIconResolver.normalizeIconName("Interface\\Icons\\..\\secret"))
        assertNull(WowIconResolver.normalizeIconName("https://render.worldofwarcraft.com/eu/icons/56/inv_misc_bag_08.jpg"))
        assertNull(WowIconResolver.normalizeIconName("inv_misc_bag_08?size=large"))
        assertNull(WowIconResolver.normalizeIconName("inv misc bag 08"))
        assertNull(WowIconResolver.normalizeIconName("inv_misc_bag_08#frag"))
    }

    @Test
    fun remoteUrlBuilder_supportsDefaultAndReplaceableProvidersSafely() {
        val defaultUrl = WowIconResolver.buildRemoteUrl("""Interface\Icons\INV_Misc_Bag_08.blp""")
        assertEquals(
            "https://render.worldofwarcraft.com/eu/icons/56/inv_misc_bag_08.jpg",
            defaultUrl
        )
        assertNull(WowIconResolver.buildRemoteUrl("134400"))

        val usProvider = BlizzardRenderIconUrlProvider(region = "us", sizePx = 36)
        assertEquals(
            "https://render.worldofwarcraft.com/us/icons/36/trade_alchemy.jpg",
            WowIconResolver.buildRemoteUrl("Trade_Alchemy", usProvider)
        )

        val altProvider = WowheadZamimgIconUrlProvider(sizeSegment = "medium")
        assertEquals(
            "https://wow.zamimg.com/images/wow/icons/medium/trade_alchemy.jpg",
            WowIconResolver.buildRemoteUrl("trade_alchemy", altProvider)
        )

        val customProvider = object : WowIconUrlProvider {
            override val providerId: String = "custom-test"
            override fun buildIconUrl(canonicalIconName: String): String = "https://cdn.example.test/$canonicalIconName.webp"
        }
        assertEquals(
            "https://cdn.example.test/inv_sword_04.webp",
            WowIconResolver.buildRemoteUrl("INV_Sword_04", customProvider)
        )
    }

    @Test
    fun resolveWithPriority_enforcesLocalArtworkOverForeverOverClassicOverFallback() {
        val localWins = WowIconResolver.resolveWithPriority(
            localDrawableName = "keepsake_thumb_level_20_satchel",
            foreverIconRaw = "inv_misc_bag_08",
            classicFallbackIconRaw = "inv_misc_bag_07",
            category = WowIconCategory.KEEPSAKE_FALLBACK
        )
        assertTrue(localWins.source is WowIconSource.LocalDrawable)
        assertFalse(localWins.isRemoteFetchEligible)

        val foreverWins = WowIconResolver.resolveWithPriority(
            localDrawableName = null,
            foreverIconRaw = """Interface\Icons\INV_Trinket_Naxxramas06""",
            classicFallbackIconRaw = "inv_misc_bag_07",
            category = WowIconCategory.ATTUNE_CHAIN
        )
        assertEquals(
            WowIconSource.VerifiedForeverIcon("inv_trinket_naxxramas06", WowIconCategory.ATTUNE_CHAIN),
            foreverWins.source
        )
        assertTrue(foreverWins.isRemoteFetchEligible)

        val classicWins = WowIconResolver.resolveWithPriority(
            localDrawableName = null,
            foreverIconRaw = "134400", // invalid numeric ID falls through cleanly
            classicFallbackIconRaw = "trade_herbalism",
            category = WowIconCategory.PROFESSION
        )
        assertEquals(
            WowIconSource.VerifiedClassicIcon("trade_herbalism", WowIconCategory.PROFESSION),
            classicWins.source
        )

        val fallback = WowIconResolver.resolveWithPriority(
            localDrawableName = null,
            foreverIconRaw = null,
            classicFallbackIconRaw = null,
            category = WowIconCategory.ITEM
        )
        assertEquals(WowIconSource.LocalFallback, fallback.source)
        assertFalse(fallback.isRemoteFetchEligible)
    }

    @Test
    fun boundedNegativeCache_recordsMissingIconsAndEvictsOldestEntries() {
        val cache = BoundedNegativeIconCache(maxEntries = 2)
        cache.markMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_a.jpg", 100L)
        cache.markMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_b.jpg", 200L)
        assertTrue(cache.isKnownMissing("HTTPS://RENDER.WORLDOFWARCRAFT.COM/EU/ICONS/56/CUSTOM_FOREVER_A.JPG"))
        assertEquals(2, cache.size())

        // Touching A makes B the least recently used; adding C evicts B while keeping A and C.
        cache.markMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_c.jpg", 300L)
        assertEquals(2, cache.size())
        assertTrue(cache.isKnownMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_a.jpg"))
        assertFalse(cache.isKnownMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_b.jpg"))
        assertTrue(cache.isKnownMissing("https://render.worldofwarcraft.com/eu/icons/56/custom_forever_c.jpg"))
    }

    @Test
    fun classProfessionAndSpecMappings_coverAllClassicClassesProfessionsAndSpecs() {
        // All 9 Classic classes
        assertEquals(9, WowClass.entries.size)
        val classIcons = WowClass.entries.map { WowIconResolver.resolveClassIcon(it).canonicalIconName }
        assertTrue(classIcons.all { it != null && it.startsWith("classicon_") })
        assertEquals(9, classIcons.toSet().size)

        // All 12 primary + secondary professions (English + German localized aliases)
        val professions = listOf(
            "Alchemy" to "trade_alchemy",
            "Alchemie" to "trade_alchemy",
            "Herbalism" to "trade_herbalism",
            "Kräuterkunde" to "trade_herbalism",
            "Mining" to "trade_mining",
            "Bergbau" to "trade_mining",
            "Blacksmithing" to "trade_blacksmithing",
            "Engineering" to "trade_engineering",
            "Leatherworking" to "trade_leatherworking",
            "Skinning" to "inv_misc_pelt_wolf_01",
            "Tailoring" to "trade_tailoring",
            "Enchanting" to "trade_engraving",
            "Cooking" to "inv_misc_food_15",
            "Fishing" to "trade_fishing",
            "First Aid" to "spell_holy_sealofsacrifice",
            "Erste Hilfe" to "spell_holy_sealofsacrifice"
        )
        professions.forEach { (label, expectedIcon) ->
            assertEquals("Expected $expectedIcon for $label", expectedIcon, WowIconResolver.professionIconName(label))
        }
        assertNull(WowIconResolver.professionIconName("Unknown Craft"))

        // All 27 specs defined on WowClass.entries
        WowClass.entries.forEach { wowClass ->
            wowClass.specs.forEach { spec ->
                val icon = WowIconResolver.specIconName(wowClass, spec)
                assertNotNull("Missing spec icon for ${wowClass.displayName} $spec", icon)
            }
        }
        assertNull(WowIconResolver.specIconName(WowClass.SHAMAN, "Unknown"))
    }

    @Test
    fun resolveItemIcon_supportsVerifiedIdLookupRandomSuffixInheritanceAndSafeFallback() {
        val registry = buildVerifiedItemIconRegistry(
            wowheadLookups = mapOf(
                13444 to WowheadReagentLookupCacheEntry(
                    itemId = 13444,
                    itemName = "Major Mana Potion",
                    iconName = "inv_potion_76",
                    checkedAtEpochMs = 1_700_000_000_000L
                ),
                10234 to WowheadReagentLookupCacheEntry(
                    itemId = 10234,
                    itemName = "Nightshade Boots",
                    iconName = "inv_boots_05",
                    checkedAtEpochMs = 1_700_000_000_000L
                )
            ),
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 16842,
                    name = "Earthfury Helmet",
                    itemLevel = 66,
                    rarity = ItemRarity.EPIC,
                    iconName = "inv_helmet_09"
                )
            )
        )

        // Direct itemId lookup
        val potion = WowIconResolver.resolveItemIcon(
            itemId = 13444,
            itemName = "Major Mana Potion",
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        assertEquals("inv_potion_76", potion.canonicalIconName)

        // Random-suffix item inherits base item's verified icon without changing identity
        val suffixedBoots = WowIconResolver.resolveItemIcon(
            itemId = null,
            itemName = "Nightshade Boots of the Owl",
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        assertEquals("inv_boots_05", suffixedBoots.canonicalIconName)

        // Explicit Forever-equipped icon wins over fallback
        val helm = WowIconResolver.resolveItemIcon(
            itemId = 16842,
            itemName = "Earthfury Helmet",
            explicitIconRaw = "Interface\\Icons\\INV_Helmet_09.blp",
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        assertEquals(WowIconSource.VerifiedForeverIcon("inv_helmet_09", WowIconCategory.ITEM), helm.source)

        // Unmapped Forever item gracefully returns LocalFallback (never guessed)
        val unmapped = WowIconResolver.resolveItemIcon(
            itemId = 999991,
            itemName = "Custom Forever Relic",
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        assertEquals(WowIconSource.LocalFallback, unmapped.source)
        assertNull(unmapped.canonicalIconName)
    }

    @Test
    fun wowheadTooltipParser_capturesIconAndPersistsThroughPersonalStore() {
        val json = """
            {
              "name": "Dreamfoil",
              "icon": "INV_Misc_Herb_DreamFoil",
              "tooltip": "<table><tr><td>Reagent for <a href=\"/classic/item=13444\">Major Mana Potion</a></td></tr></table>"
            }
        """.trimIndent()
        val parsed = WowheadReagentLookupClient.parseTooltipResponse(
            itemId = 13463,
            jsonBody = json,
            nowMs = 1_700_000_000_000L
        )
        assertNotNull(parsed)
        assertEquals("Dreamfoil", parsed!!.itemName)
        assertEquals("inv_misc_herb_dreamfoil", parsed.iconName)
        assertEquals(1, parsed.recipes.size)

        val prefsName = "wow_icon_reagent_store_test"
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit()
        val store1 = SharedPreferencesPersonalStore(context, prefsName)
        store1.saveWowheadReagentLookups(mapOf(13463 to parsed))

        val store2 = SharedPreferencesPersonalStore(context, prefsName)
        val restored = store2.state.value.wowheadReagentLookups[13463]
        assertNotNull(restored)
        assertEquals("inv_misc_herb_dreamfoil", restored!!.iconName)
        assertEquals("Dreamfoil", restored.itemName)
    }

    @Test
    fun attuneZipImport_preservesNormalizedIcons_toleratesInvalidIcons_andSupportsDiffAndTransfer() {
        val luaWithIcons = """
            Attune_Data = {
              attunes = {
                {
                  ID = "120",
                  NAME = "Blackrock Depths Key",
                  GROUP = "Dungeon",
                  LEVELS = "48-60",
                  ICON = "Interface\\Icons\\INV_Misc_Key_08",
                  FACTION = "Both",
                  steps = {
                    {
                      ID = "120-10",
                      ACTION = "Level",
                      LEVEL = 48,
                      TITLE = "Level 48"
                    },
                    {
                      ID = "120-20",
                      ACTION = "End",
                      PREREQ = { "120-10" }
                    }
                  }
                },
                {
                  ID = "60",
                  NAME = "Naxxramas",
                  GROUP = "Raids",
                  LEVELS = "60",
                  ICON = "Interface\\Icons\\INV_Trinket_Naxxramas06.blp",
                  FACTION = "Both",
                  MIN_LEVEL = 60,
                  steps = {
                    {
                      ID = "60-10",
                      ACTION = "Quest",
                      QUEST = 9121,
                      TITLE = "The Dread Citadel - Naxxramas",
                      ICON = "Interface\\Icons\\INV_Scroll_03",
                      MIN_LEVEL = 60
                    },
                    {
                      ID = "60-20",
                      ACTION = "Item",
                      ITEM = 22520,
                      TITLE = "Arcane Crystal",
                      ICON = "134400",
                      PREREQ = { "60-10" }
                    },
                    {
                      ID = "60-30",
                      ACTION = "End",
                      PREREQ = { "60-20" }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val zipBytes = buildMinimalAttuneZip(version = "16001-52", dataLua = luaWithIcons)
        val imported = AttuneZipImporter.importFromBytes(zipBytes, "Attune-Forever-v16001-52.zip", 1_700_000_000_000L)
        assertTrue("Expected success, got $imported", imported is AttuneZipImportResult.Success)
        val pkgWithIcons = (imported as AttuneZipImportResult.Success).pkg
        val chain = pkgWithIcons.allChains.first { it.chainId == "60" }
        assertEquals("inv_trinket_naxxramas06", chain.iconName)
        assertEquals("inv_scroll_03", chain.steps.first { it.stepKey == "60-10" }.iconName)
        // Numeric/invalid step ICON must be ignored cleanly without dropping the step or chain
        assertNull(chain.steps.first { it.stepKey == "60-20" }.iconName)

        // Same-version reimport from legacy icon-less definitions detects newly populated icons
        val chainsWithoutIcons = pkgWithIcons.allChains.map { c ->
            c.copy(iconName = null, steps = c.steps.map { it.copy(iconName = null) })
        }
        val legacyPkg = pkgWithIcons.copy(
            chain = chainsWithoutIcons.first { it.chainId == pkgWithIcons.chain.chainId },
            chains = chainsWithoutIcons,
            contentHash = sha256Hex(canonicalAttuneDefinitionsString(chainsWithoutIcons))
        )
        assertNotEquals(
            canonicalAttuneDefinitionsString(legacyPkg.allChains),
            canonicalAttuneDefinitionsString(pkgWithIcons.allChains)
        )
        val diff = AttunePackageDiff.compute(previous = legacyPkg, incoming = pkgWithIcons)
        assertTrue(diff.isSameVersionReimport)
        assertTrue(diff.hasDefinitionChanges)

        // Persistence JSON round-trip preserves icons
        val encodedPkg = encodeAttunePackageJson(pkgWithIcons)
        val decodedPkg = decodeAttunePackageJson(encodedPkg)
        assertNotNull(decodedPkg)
        val decodedNaxx = decodedPkg!!.allChains.first { it.chainId == "60" }
        assertEquals("inv_trinket_naxxramas06", decodedNaxx.iconName)
        assertEquals("inv_scroll_03", decodedNaxx.steps.first { it.stepKey == "60-10" }.iconName)

        // PhoneTransferCodec round-trip preserves Attune icons and excludes icon disk cache directories
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug Freeyth",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 60,
            averageItemLevel = 62,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY,
            equippedItems = listOf(
                EquippedSlotItem(
                    slot = GearSlot.HEAD,
                    itemId = 16842,
                    name = "Earthfury Helmet",
                    itemLevel = 66,
                    rarity = ItemRarity.EPIC,
                    iconName = "inv_helmet_09"
                )
            )
        )
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = 1_700_000_000_000L,
            preferences = TransferPreferences("EU", "Normal", "HORDE", hero.id, 1_700_000_000_000L),
            characters = listOf(hero),
            simProfiles = emptyList(),
            personalState = PersonalLocalState(attunePackage = pkgWithIcons)
        )
        val transferJson = PhoneTransferCodec.encodeBundle(bundle)
        assertFalse(transferJson.contains(WowIconImageLoader.DISK_CACHE_DIR_NAME))
        val restoredBundle = PhoneTransferCodec.decodeBundle(transferJson).getOrThrow()
        assertEquals(
            "inv_trinket_naxxramas06",
            restoredBundle.personalState.attunePackage?.allChains?.first { it.chainId == "60" }?.iconName
        )
        assertEquals("inv_helmet_09", restoredBundle.characters.first().equippedItems.first().iconName)

        // Legacy JSON lacking iconName fields still decodes cleanly
        val legacyJsonWithoutIcons = """
            {
              "addonVersion": "16001-52",
              "interfaceVersions": [11500],
              "author": "Attune",
              "sourceFileName": "legacy.zip",
              "importedAtMs": 1000,
              "contentHash": "old-hash",
              "chain": {
                "chainId": "60",
                "chainName": "Naxxramas",
                "minLevel": 60,
                "steps": [
                  {
                    "stepKey": "60-10",
                    "questTitle": "The Dread Citadel",
                    "actionSummary": "Complete quest",
                    "minLevel": 60,
                    "prerequisiteStepKeys": []
                  }
                ]
              }
            }
        """.trimIndent()
        val decodedLegacy = decodeAttunePackageJson(legacyJsonWithoutIcons)
        assertNotNull(decodedLegacy)
        assertNull(decodedLegacy!!.chain.iconName)
        assertNull(decodedLegacy.chain.steps.first().iconName)
    }

    @Test
    fun keepsakeArtworkPriority_keepsPaintedAssetsFirstAndProvidesValidWowFallbacks() {
        // Painted WebP keepsakes and reused overlays must never be downgraded to WoW icon fallbacks
        assertTrue(resolveSketchbookKeepsakeAsset(context, HearthKeepsakeKind.LEVEL_20_SATCHEL) is SketchbookKeepsakeAsset.StandaloneIllustration)
        assertTrue(resolveSketchbookKeepsakeAsset(context, HearthKeepsakeKind.LEVEL_40_BRIDLE) is SketchbookKeepsakeAsset.CroppedOverlay)

        // All 18 unillustrated keepsakes resolve to ThematicFallbackIcon carrying a verified Classic WoW icon name
        val fallbacks = HearthKeepsakeKind.entries.mapNotNull { kind ->
            val asset = resolveSketchbookKeepsakeAsset(context, kind)
            (asset as? SketchbookKeepsakeAsset.ThematicFallbackIcon)?.let { kind to it }
        }
        assertEquals(18, fallbacks.size)
        fallbacks.forEach { (kind, asset) ->
            val normalized = WowIconResolver.normalizeIconName(asset.wowIconName)
            assertNotNull("Expected valid Classic WoW fallback icon for $kind", normalized)
            assertEquals(normalized, asset.wowIconName)
            // Never auto-placed into Campfire Hearth painting
            assertNull(resolveHearthKeepsakeAsset(context, kind))
        }
    }

    @Test
    fun composeOfflineMode_rendersCleanLocalFallbackWithoutBrokenPlaceholder() {
        composeRule.setContent {
            MaruTheme {
                CompositionLocalProvider(
                    LocalWowIconOfflineMode provides true,
                    LocalVerifiedItemIcons provides VerifiedItemIconRegistry(
                        byItemId = mapOf(13444 to "inv_potion_76"),
                        byBaseName = mapOf("major mana potion" to "inv_potion_76")
                    )
                ) {
                    WowIconBadge(
                        iconName = "inv_trinket_naxxramas06",
                        size = 32.dp,
                        fallback = {
                            Icon(
                                imageVector = Icons.Rounded.Explore,
                                contentDescription = "Fallback dungeon icon",
                                modifier = Modifier.testTag("offline_wow_icon_fallback")
                            )
                        }
                    )
                    HearthItemIcon(
                        slot = null,
                        rarity = ItemRarity.COMMON,
                        itemName = "Major Mana Potion",
                        category = "Consumable",
                        itemId = 13444,
                        modifier = Modifier.testTag("offline_hearth_item_icon")
                    )
                }
            }
        }

        composeRule.onNodeWithTag("offline_wow_icon_fallback", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("offline_hearth_item_icon", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun bundledItemIconCatalog_resolvesRepresentativeGoldAndGearItemsAndAchievesHighCatalogCoverage() {
        WowItemIconCatalog.resetForTesting()
        assertTrue(WowItemIconCatalog.ensureLoaded(context.assets))
        assertTrue(WowItemIconCatalog.isLoaded)
        assertTrue("Expected >20,000 verified items, got ${WowItemIconCatalog.entryCount}", WowItemIconCatalog.entryCount >= 20_000)
        assertEquals(2, WowItemIconCatalog.metadataVersion)

        val expectedGoldAndGear = mapOf(
            9144 to "inv_potion_34",                      // Wildvine Potion
            8153 to "inv_misc_herb_03",                   // Wildvine
            3821 to "inv_misc_herb_15",                   // Goldthorn
            3820 to "inv_misc_herb_11",                   // Stranglekelp
            8949 to "inv_potion_93",                      // Elixir of Agility
            2447 to "inv_misc_flower_02",                 // Peacebloom
            765 to "inv_misc_herb_10",                    // Silverleaf
            249274 to "inv_herbalism_70_nightmaredreamleaf", // Stranglevine (Forever)
            15063 to "inv_gauntlets_26",                  // Devilsaur Gauntlets
            19121 to "inv_misc_cape_17",                  // Deep Woodlands Cloak
            16842 to "inv_helmet_09"                      // Earthfury Helmet
        )

        val registry = buildVerifiedItemIconRegistry(
            catalogIconsByItemId = WowItemIconCatalog.iconsByItemId()
        )
        expectedGoldAndGear.forEach { (itemId, expectedIcon) ->
            assertEquals("Catalog mismatch for item #$itemId", expectedIcon, WowItemIconCatalog.iconForItemId(itemId))
            val resolved = WowIconResolver.resolveItemIcon(
                itemId = itemId,
                verifiedIconsByItemId = registry.byItemId,
                verifiedIconsByBaseName = registry.byBaseName
            )
            assertEquals(expectedIcon, resolved.canonicalIconName)
            assertEquals(
                "https://render.worldofwarcraft.com/eu/icons/56/$expectedIcon.jpg",
                WowIconResolver.buildRemoteUrl(resolved.canonicalIconName)
            )
        }

        // Random-suffix item inherits base item's verified icon via catalog-indexed base names
        val suffixed = WowIconResolver.resolveItemIcon(
            itemId = null,
            itemName = "Devilsaur Gauntlets of the Monkey",
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        assertEquals("inv_gauntlets_26", suffixed.canonicalIconName)

        // Verify actual coverage across bundled profession_recipes.tsv and forever_drop_rates.tsv
        val recipeItemIds = linkedSetOf<Int>()
        context.assets.open("profession_recipes.tsv").use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                lines.drop(1).forEach { raw ->
                    val parts = raw.trim().split('\t')
                    if (parts.size >= 7) {
                        parts[4].toIntOrNull()?.takeIf { it > 0 }?.let(recipeItemIds::add)
                        parts[6].split(',').forEach { pair ->
                            pair.substringBefore(':').toIntOrNull()?.takeIf { it > 0 }?.let(recipeItemIds::add)
                        }
                    }
                }
            }
        }
        val mappedRecipes = recipeItemIds.count { WowItemIconCatalog.iconForItemId(it) != null }
        assertTrue(
            "Expected >=90% coverage of profession_recipes.tsv, got $mappedRecipes/${recipeItemIds.size}",
            mappedRecipes.toDouble() / recipeItemIds.size.coerceAtLeast(1) >= 0.90
        )

        val dropItemIds = linkedSetOf<Int>()
        context.assets.open("forever_drop_rates.tsv").use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                lines.forEach { raw ->
                    val first = raw.trim().substringBefore('\t')
                    first.toIntOrNull()?.takeIf { it > 0 }?.let(dropItemIds::add)
                }
            }
        }
        val mappedDrops = dropItemIds.count { WowItemIconCatalog.iconForItemId(it) != null }
        assertTrue(
            "Expected >=90% coverage of forever_drop_rates.tsv, got $mappedDrops/${dropItemIds.size}",
            mappedDrops.toDouble() / dropItemIds.size.coerceAtLeast(1) >= 0.90
        )
    }

    @Test
    fun armoryMediaContentAssets_parsesStringAndVerifiedForeverFileDataIdTokensSafely() {
        val client = ForeverArmoryLinkClient()

        // Real Blizzard Forever Armory nested media.content.assets with FileDataID URL
        val foreverArmoryItem = JSONObject(
            """
            {
              "media": {
                "content": {
                  "assets": [
                    {
                      "key": "icon",
                      "value": "https://render.worldofwarcraft.com/forever-eu/icons/56/133769.jpg"
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )
        val fdidToken = client.extractArmoryItemIconName(foreverArmoryItem)
        assertEquals("fdid_133769", fdidToken)
        assertEquals(
            "https://render.worldofwarcraft.com/forever-eu/icons/56/133769.jpg",
            WowIconResolver.buildRemoteUrl(fdidToken)
        )
        assertNull(WowIconResolver.buildRemoteUrl(fdidToken, WowheadZamimgIconUrlProvider()))

        // Standard string icon URL inside media.content.assets
        val namedArmoryItem = JSONObject(
            """
            {
              "media": {
                "content": {
                  "assets": [
                    {
                      "key": "icon",
                      "value": "https://render.worldofwarcraft.com/eu/icons/56/inv_helmet_09.jpg"
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )
        assertEquals("inv_helmet_09", client.extractArmoryItemIconName(namedArmoryItem))

        // Untrusted numeric URL or raw numeric ID must still be rejected
        val untrustedNumeric = JSONObject(
            """
            {
              "media": {
                "content": {
                  "assets": [
                    {
                      "key": "icon",
                      "value": "https://untrusted.example/icons/56/133769.jpg"
                    }
                  ]
                }
              }
            }
            """.trimIndent()
        )
        assertNull(client.extractArmoryItemIconName(untrustedNumeric))
        assertNull(WowIconResolver.normalizeIconName("133769"))
    }

    @Test
    fun roomLocalWorkspaceRepository_persistsAndRestoresEquippedItemIconName() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { 1_700_000_000_000L })
            val hero = ForeverCharacter(
                id = "drug_freeyth_eu",
                name = "Drug Freeyth",
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                wowClass = WowClass.SHAMAN,
                spec = "Enhancement",
                level = 60,
                averageItemLevel = 62,
                sourceType = CharacterSourceType.BLIZZARD_ARMORY,
                equippedItems = listOf(
                    EquippedSlotItem(
                        slot = GearSlot.HEAD,
                        itemId = 16842,
                        name = "Earthfury Helmet",
                        itemLevel = 66,
                        rarity = ItemRarity.EPIC,
                        iconName = "inv_helmet_09"
                    ),
                    EquippedSlotItem(
                        slot = GearSlot.HANDS,
                        itemId = 15063,
                        name = "Devilsaur Gauntlets",
                        itemLevel = 58,
                        rarity = ItemRarity.RARE,
                        iconName = "fdid_133769"
                    )
                )
            )
            assertTrue(repo.saveCharacter(hero).isSuccess)
            val restored = repo.observeCharacters("local").first().single()
            assertEquals("inv_helmet_09", restored.equippedItems.first { it.slot == GearSlot.HEAD }.iconName)
            assertEquals("fdid_133769", restored.equippedItems.first { it.slot == GearSlot.HANDS }.iconName)
        } finally {
            db.close()
        }
    }

    @Test
    fun composeGoldAndGearIcons_renderVerifiedBlizzardUrlsEndToEndFromCatalog() {
        assertTrue(WowItemIconCatalog.ensureLoaded(context.assets))
        val registry = buildVerifiedItemIconRegistry(
            catalogIconsByItemId = WowItemIconCatalog.iconsByItemId()
        )
        val requestedUrls = mutableListOf<String>()
        val fakeImageLoader = ImageLoader.Builder(context)
            .components {
                add(
                    Interceptor { chain ->
                        requestedUrls += chain.request.data.toString()
                        SuccessResult(
                            drawable = ColorDrawable(Color.rgb(92, 160, 88)),
                            request = chain.request,
                            dataSource = DataSource.MEMORY
                        )
                    }
                )
            }
            .build()

        val swapSheetData = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 15063,
                name = "Devilsaur Gauntlets",
                slot = GearSlot.HANDS,
                rarity = ItemRarity.RARE,
                categoryLabel = "Armor · Hands",
                itemLevel = 58,
                requiredLevel = 53,
                sourceLabel = "Auction House",
                stats = CharacterStats(stamina = 9.0, attackPower = 28.0, critPct = 1.0)
            ),
            equippedInstance = null,
            marketQuote = null,
            swapComparison = ItemSwapComparison(
                slot = GearSlot.HANDS,
                candidateName = "Devilsaur Gauntlets",
                candidateRarity = ItemRarity.RARE,
                candidateItemLevel = 58,
                candidateStats = CharacterStats(stamina = 9.0, attackPower = 28.0, critPct = 1.0),
                replacedName = "Deep Woodlands Cloak",
                replacedRarity = ItemRarity.RARE,
                replacedItemLevel = 57,
                replacedStats = CharacterStats(stamina = 8.0),
                candidateItemId = 15063,
                replacedItemId = 19121,
                profileLabel = "Enhancement",
                deltaPoints = 14.5,
                gainPerGold = 0.25,
                priceCopper = 580_000L,
                marketPoolLabel = "EU Normal · Horde",
                quoteAgeLabel = "5m ago",
                scoreNotes = listOf("+28 AP, +1% crit")
            )
        )

        composeRule.setContent {
            MaruTheme {
                CompositionLocalProvider(
                    LocalWowIconOfflineMode provides false,
                    LocalWowIconImageLoader provides fakeImageLoader,
                    LocalVerifiedItemIcons provides registry
                ) {
                    HearthItemIcon(
                        slot = null,
                        rarity = ItemRarity.COMMON,
                        itemName = "Wildvine Potion",
                        category = "Consumable",
                        itemId = 9144,
                        iconTestTag = "resolved_icon_9144"
                    )
                    HearthItemIcon(
                        slot = null,
                        rarity = ItemRarity.COMMON,
                        itemName = "Wildvine",
                        category = "Trade Goods",
                        itemId = 8153,
                        iconTestTag = "resolved_icon_8153"
                    )
                    HearthItemIcon(
                        slot = GearSlot.HANDS,
                        rarity = ItemRarity.RARE,
                        itemName = "Devilsaur Gauntlets",
                        itemId = 15063,
                        iconTestTag = "resolved_icon_15063"
                    )
                    MaruItemDetailSheetContent(
                        data = swapSheetData,
                        showCompare = true,
                        onToggleCompare = {},
                        onClose = {}
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("resolved_icon_9144", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("resolved_icon_8153", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("resolved_icon_15063", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(
            "Expected Wildvine Potion URL, got $requestedUrls",
            "https://render.worldofwarcraft.com/eu/icons/56/inv_potion_34.jpg" in requestedUrls
        )
        assertTrue(
            "Expected Wildvine URL, got $requestedUrls",
            "https://render.worldofwarcraft.com/eu/icons/56/inv_misc_herb_03.jpg" in requestedUrls
        )
        assertTrue(
            "Expected Devilsaur Gauntlets URL, got $requestedUrls",
            "https://render.worldofwarcraft.com/eu/icons/56/inv_gauntlets_26.jpg" in requestedUrls
        )
        assertTrue(
            "Expected replaced item Deep Woodlands Cloak URL in swap comparison, got $requestedUrls",
            "https://render.worldofwarcraft.com/eu/icons/56/inv_misc_cape_17.jpg" in requestedUrls
        )
    }

    @Test
    fun wowheadTooltipParser_supportsForeverItemLinks() {
        val json = """
            {
              "name": "Stranglevine",
              "icon": "inv_herbalism_70_nightmaredreamleaf",
              "tooltip": "<table><tr><td>Reagent for <a href=\"/forever/item=252100\">Viridian Dye</a></td></tr></table>"
            }
        """.trimIndent()
        val parsed = WowheadReagentLookupClient.parseTooltipResponse(
            itemId = 249274,
            jsonBody = json,
            nowMs = 1_700_000_000_000L
        )
        assertNotNull(parsed)
        assertEquals("Stranglevine", parsed!!.itemName)
        assertEquals("inv_herbalism_70_nightmaredreamleaf", parsed.iconName)
        assertEquals(1, parsed.recipes.size)
        assertEquals(252100, parsed.recipes.first().craftedItemId)
    }

    @Test
    fun categoryFallbackIcons_useMeaningfulDomainIconsInsteadOfGenericBoxOrHanger() {
        assertEquals(Icons.Filled.LocalFlorist, itemCategoryIcon(null, "Stranglevine", "Trade Goods"))
        assertEquals(Icons.Filled.SetMeal, itemCategoryIcon(null, "Stonescale Eel", "Trade Goods"))
        assertEquals(Icons.Filled.Science, itemCategoryIcon(null, "Wildvine Potion", "Consumable"))
        assertEquals(Icons.Filled.Texture, itemCategoryIcon(null, "Runecloth", "Trade Goods"))
        assertEquals(Icons.Filled.Palette, itemCategoryIcon(null, "Viridian Dye", "Trade Goods"))
        assertEquals(Icons.Filled.Landscape, itemCategoryIcon(null, "Pyrite Ore", "Trade Goods"))
        assertEquals(Icons.Filled.Gavel, itemCategoryIcon(GearSlot.MAIN_HAND, "Hand of Edward the Odd"))
        val legsFallback = itemCategoryIcon(GearSlot.LEGS, "Pristine Scorpid Leggings")
        assertNotEquals("Leg armor should not use generic coat hanger fallback", Icons.Filled.Checkroom, legsFallback)
        assertEquals("MaruTrousersFallback", legsFallback.name)
    }

    @Test
    fun maruTheme_syncsSystemBarIconPolarityWithInAppDarkAndLightModes() {
        val darkThemeState = androidx.compose.runtime.mutableStateOf(true)
        composeRule.setContent {
            MaruTheme(darkTheme = darkThemeState.value) {}
        }
        composeRule.waitForIdle()
        val controller = WindowCompat.getInsetsController(
            composeRule.activity.window,
            composeRule.activity.window.decorView
        )
        assertFalse("Dark theme must request light status bar icons", controller.isAppearanceLightStatusBars)
        assertFalse("Dark theme must request light navigation bar icons", controller.isAppearanceLightNavigationBars)

        composeRule.runOnIdle { darkThemeState.value = false }
        composeRule.waitForIdle()
        assertTrue("Light theme must request dark status bar icons", controller.isAppearanceLightStatusBars)
        assertTrue("Light theme must request dark navigation bar icons", controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun expandedSheetHeadline_hidesEmptySlotPercentAndShowsRealSwapPercent() {
        val emptySlotSheet = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 13385,
                name = "Tome of Knowledge",
                slot = GearSlot.OFF_HAND,
                rarity = ItemRarity.RARE,
                categoryLabel = "Off Hand",
                itemLevel = 61,
                requiredLevel = 56,
                sourceLabel = "Stratholme Live",
                stats = CharacterStats(stamina = 8.0, intellect = 8.0, strength = 8.0, agility = 8.0, spirit = 8.0)
            ),
            equippedInstance = null,
            marketQuote = null,
            swapComparison = ItemSwapComparison(
                slot = GearSlot.OFF_HAND,
                candidateName = "Tome of Knowledge",
                candidateRarity = ItemRarity.RARE,
                candidateItemLevel = 61,
                candidateStats = CharacterStats(stamina = 8.0, intellect = 8.0),
                replacedName = "Empty Off Hand slot",
                replacedRarity = null,
                replacedItemLevel = null,
                replacedStats = null,
                profileLabel = "Enhancement",
                deltaPoints = 18.7,
                gainPercent = 100.0,
                equippedScore = 0.0,
                candidateScore = 18.7,
                gainPerGold = null,
                priceCopper = null,
                marketPoolLabel = "EU Normal",
                quoteAgeLabel = "12.5% drop",
                scoreNotes = emptyList()
            )
        )
        val realSwapSheet = emptySlotSheet.copy(
            baseItem = emptySlotSheet.baseItem.copy(itemId = 18821, name = "Quick Strike Ring", slot = GearSlot.FINGER1, rarity = ItemRarity.EPIC),
            swapComparison = emptySlotSheet.swapComparison!!.copy(
                slot = GearSlot.FINGER1,
                candidateName = "Quick Strike Ring",
                candidateRarity = ItemRarity.EPIC,
                replacedName = "Bloodsport Band",
                replacedRarity = ItemRarity.RARE,
                equippedScore = 11.9,
                candidateScore = 32.8,
                deltaPoints = 20.9,
                gainPercent = 175.6
            )
        )
        val activeSheet = androidx.compose.runtime.mutableStateOf(emptySlotSheet)
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = activeSheet.value,
                    showCompare = true,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(
            androidx.compose.ui.test.hasTestTag("compare_score_headline") and
                androidx.compose.ui.test.hasText("+18.70 pts · Empty slot"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(
                androidx.compose.ui.test.hasTestTag("compare_score_headline") and
                    androidx.compose.ui.test.hasText("%", substring = true),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        )

        composeRule.runOnIdle { activeSheet.value = realSwapSheet }
        composeRule.waitForIdle()
        composeRule.onNode(
            androidx.compose.ui.test.hasTestTag("compare_score_headline") and
                androidx.compose.ui.test.hasText("+20.90 pts (+176%)"),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    private fun buildMinimalAttuneZip(version: String, dataLua: String): ByteArray {
        val toc = """
            ## Interface: 16001
            ## Title: Attune
            ## Version: $version
            ## Author: Attune Forever
            ## SavedVariables: Attune_DB
            AttuneData.lua
        """.trimIndent()
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("Attune/Attune.toc"))
            zos.write(toc.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("Attune/AttuneData.lua"))
            zos.write(dataLua.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }
}
