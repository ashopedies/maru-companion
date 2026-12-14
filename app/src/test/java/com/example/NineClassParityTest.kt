package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.data.ArmoryFetchResult
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.ParsedArmoryUrl
import com.example.domain.ArmorType
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.ClassEquipmentRules
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.GearScoreRole
import com.example.domain.GearScoringProfiles
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.SimConfig
import com.example.domain.WeaponType
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.wowClassBorderAccent
import com.example.ui.theme.wowClassTagColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class NineClassParityTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleHero(
        wowClass: WowClass,
        spec: String = ClassEquipmentRules.defaultLevelingSpec(wowClass),
        level: Int = 60,
        name: String = "Hero${wowClass.displayName}"
    ) = ForeverCharacter(
        id = "hero_${wowClass.name.lowercase()}_$level",
        name = name,
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = wowClass,
        spec = spec,
        level = level,
        averageItemLevel = level,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    @Test
    fun allNineClassesResolveDedicatedCampfireArtworkPortraitsAndOfficialColors() {
        val expectedCampfire = mapOf(
            WowClass.WARRIOR to R.drawable.img_maru_campfire_warrior,
            WowClass.PALADIN to R.drawable.img_maru_campfire_paladin,
            WowClass.HUNTER to R.drawable.img_maru_campfire_hunter,
            WowClass.ROGUE to R.drawable.img_maru_campfire_rogue,
            WowClass.PRIEST to R.drawable.img_maru_campfire_priest,
            WowClass.SHAMAN to R.drawable.img_maru_campfire_shaman,
            WowClass.MAGE to R.drawable.img_maru_campfire_mage,
            WowClass.WARLOCK to R.drawable.img_maru_campfire_warlock,
            WowClass.DRUID to R.drawable.img_maru_campfire_druid
        )
        val expectedPortraits = mapOf(
            WowClass.WARRIOR to R.drawable.maru_portrait_warrior,
            WowClass.PALADIN to R.drawable.maru_portrait_paladin,
            WowClass.HUNTER to R.drawable.maru_portrait_hunter,
            WowClass.ROGUE to R.drawable.maru_portrait_rogue,
            WowClass.PRIEST to R.drawable.maru_portrait_priest,
            WowClass.SHAMAN to R.drawable.maru_portrait_shaman,
            WowClass.MAGE to R.drawable.maru_portrait_mage,
            WowClass.WARLOCK to R.drawable.maru_portrait_warlock,
            WowClass.DRUID to R.drawable.maru_portrait_druid
        )
        val expectedColors = mapOf(
            WowClass.WARRIOR to Color(0xFFC79C6E),
            WowClass.PALADIN to Color(0xFFF58CBA),
            WowClass.HUNTER to Color(0xFFABD473),
            WowClass.ROGUE to Color(0xFFFFF569),
            WowClass.PRIEST to Color(0xFFFFFFFF),
            WowClass.SHAMAN to Color(0xFF0070DD),
            WowClass.MAGE to Color(0xFF69CCF0),
            WowClass.WARLOCK to Color(0xFF9482C9),
            WowClass.DRUID to Color(0xFFFF7D0A)
        )

        assertEquals(9, WowClass.entries.size)
        assertEquals(9, expectedCampfire.values.toSet().size)
        assertEquals(9, expectedPortraits.values.toSet().size)

        WowClass.entries.forEach { wowClass ->
            assertTrue(
                "Expected dedicated wide scene for $wowClass",
                MaruMascotResolver.hasDedicatedWideScene(MaruMascotScene.CAMPFIRE_HERO, wowClass, true)
            )
            assertEquals(
                expectedCampfire.getValue(wowClass),
                MaruMascotResolver.resolveDrawableRes(MaruMascotScene.CAMPFIRE_HERO, wowClass, true)
            )
            assertEquals(
                expectedCampfire.getValue(wowClass),
                MaruMascotResolver.campfireClassDrawableRes(wowClass)
            )
            assertEquals(
                expectedPortraits.getValue(wowClass),
                MaruMascotResolver.portraitDrawableRes(wowClass)
            )
            assertEquals(
                expectedPortraits.getValue(wowClass),
                MaruMascotResolver.resolveDrawableRes(MaruMascotScene.AVATAR, wowClass, true)
            )
            assertEquals(expectedColors.getValue(wowClass), wowClass.color)
            assertEquals(expectedColors.getValue(wowClass), wowClassBorderAccent(wowClass, darkSurface = true))
            val (_, darkContent, _) = wowClassTagColors(wowClass, darkSurface = true)
            assertEquals(expectedColors.getValue(wowClass), darkContent)
            // Priest stays visible on light surfaces via contrast-safe slate trim
            if (wowClass == WowClass.PRIEST) {
                assertNotEquals(Color.White, wowClassBorderAccent(wowClass, darkSurface = false))
            }
        }
    }

    @Test
    fun campfireRendersDedicatedClassSceneAndCrossfadesQuietSleepWithGatedOverlays() {
        val nowMs = 1_796_560_000_000L
        val warrior = sampleHero(WowClass.WARRIOR, spec = "Arms", level = 45, name = "Grommash")
        val charKey = CampfireMemory.key(warrior)
        val keepsakes = mapOf(
            "level_40_bridle" to HearthKeepsakeRecord(
                id = "level_40_bridle",
                kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
                title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                story = "Grommash reached Level 40 and hung his braided bridle on the hearth pillar.",
                characterId = warrior.id,
                characterName = warrior.name,
                observedValue = 40,
                earnedAtEpochMs = nowMs - 86_400_000L
            )
        )
        // First visit (no baseline yet) shows attentive Warrior scene; existing baseline + quiet recent visit shows Quiet Sleep
        val baseline = CharacterHearthBaseline(
            characterKey = charKey,
            characterId = warrior.id,
            firstSeenEpochMs = nowMs - 7 * 86_400_000L,
            firstSeenLevel = 45,
            lastObservedLevel = 45
        )
        var showQuietVisit by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.WARRIOR, useClassColor = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.WARRIOR, true)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = warrior,
                            characters = listOf(warrior),
                            hearthKeepsakes = keepsakes,
                            characterHearthBaselines = if (showQuietVisit) mapOf(charKey to baseline) else emptyMap(),
                            previousSessionOpenEpochMs = if (showQuietVisit) nowMs - 3_600_000L else null
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        nowMs = nowMs
                    )
                }
            }
        }

        // Active Warrior class pose: dedicated art displayed, no Quiet Sleep keepsake or left-hearth overlays
        composeRule.onNodeWithTag("campfire_hero_card").assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_class_maru_art", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_dogfree_hearth_backdrop", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_quiet_class_overlay_warrior", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_quiet_class_hearth_glow_warrior", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_level_40_bridle", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertDoesNotExist()

        // Switch to Quiet Sleep visit: unchanged sleeping base + class glow + left-hearth class overlay + room keepsake overlay
        showQuietVisit = true
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_class_hearth_glow_warrior", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_class_overlay_warrior", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("campfire_quiet_keepsake_overlay_level_40_bridle", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("hearth_keepsake_shelf", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun quietSleepResolvesAndRendersAllNineLeftHearthClassOverlaysWithoutAlteringBaseArt() {
        assertEquals(R.drawable.img_maru_campfire_quiet_sleep, MaruMascotResolver.quietSleepDrawableRes())
        assertEquals(R.drawable.img_maru_campfire_quiet_peek, MaruMascotResolver.quietPeekDrawableRes())

        val expectedSleepOverlays = mapOf(
            WowClass.WARRIOR to R.drawable.overlay_sleep_class_warrior,
            WowClass.PALADIN to R.drawable.overlay_sleep_class_paladin,
            WowClass.HUNTER to R.drawable.overlay_sleep_class_hunter,
            WowClass.ROGUE to R.drawable.overlay_sleep_class_rogue,
            WowClass.PRIEST to R.drawable.overlay_sleep_class_priest,
            WowClass.SHAMAN to R.drawable.overlay_sleep_class_shaman,
            WowClass.MAGE to R.drawable.overlay_sleep_class_mage,
            WowClass.WARLOCK to R.drawable.overlay_sleep_class_warlock,
            WowClass.DRUID to R.drawable.overlay_sleep_class_druid
        )
        assertEquals(9, expectedSleepOverlays.values.toSet().size)
        WowClass.entries.forEach { wowClass ->
            assertEquals(
                expectedSleepOverlays.getValue(wowClass),
                MaruMascotResolver.quietSleepClassOverlayRes(wowClass)
            )
        }

        val nowMs = 1_796_560_000_000L
        val allHeroes = WowClass.entries.associateWith { wowClass ->
            sampleHero(wowClass, level = 50, name = "Sleep${wowClass.displayName}")
        }
        val allBaselines = allHeroes.values.associate { hero ->
            val key = CampfireMemory.key(hero)
            key to CharacterHearthBaseline(
                characterKey = key,
                characterId = hero.id,
                firstSeenEpochMs = nowMs - 7 * 86_400_000L,
                firstSeenLevel = hero.level,
                lastObservedLevel = hero.level
            )
        }
        var activeClass by mutableStateOf(WowClass.WARRIOR)

        composeRule.setContent {
            val hero = allHeroes.getValue(activeClass)
            MaruTheme(darkTheme = true, activeClass = activeClass, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(activeClass, false)) {
                    CampfireScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = allHeroes.values.toList(),
                            characterHearthBaselines = allBaselines,
                            previousSessionOpenEpochMs = nowMs - 3_600_000L
                        ),
                        onNavigateTab = {},
                        onOpenGold = {},
                        onPreviewFixInSim = { _, _ -> },
                        onInspectMarketItem = {},
                        onOpenQuickPriceCheck = {},
                        reducedMotionOverride = true,
                        nowMs = nowMs
                    )
                }
            }
        }

        WowClass.entries.forEach { wowClass ->
            activeClass = wowClass
            composeRule.waitForIdle()
            val slug = wowClass.name.lowercase()
            composeRule.onNodeWithTag("campfire_maru_quiet_sleep", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_quiet_class_hearth_glow_$slug", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("campfire_quiet_class_overlay_$slug", useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test
    fun guildRosterDisplaysClassTagsForAllRepresentedClasses() {
        val nowMs = 1_796_560_000_000L
        val guildName = "People Centered Violence"
        val guildKey = "eu:people-centered-violence"
        val activeHero = sampleHero(WowClass.WARRIOR, spec = "Arms", level = 60, name = "Aegis")
        val members = listOf(
            GuildRosterMemberSnapshot(characterSlug = "aegis", name = "Aegis", level = 60, wowClass = WowClass.WARRIOR, rosterSpecName = "Arms"),
            GuildRosterMemberSnapshot(characterSlug = "uther", name = "Uther", level = 60, wowClass = WowClass.PALADIN, rosterSpecName = "Holy"),
            GuildRosterMemberSnapshot(characterSlug = "sylva", name = "Sylva", level = 55, wowClass = WowClass.HUNTER, rosterSpecName = "Marksmanship"),
            GuildRosterMemberSnapshot(characterSlug = "valeera", name = "Valeera", level = 60, wowClass = WowClass.ROGUE, rosterSpecName = "Combat")
        )
        val snapshot = GuildSnapshot(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = guildName,
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = nowMs - 60_000L,
            guildUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/guild/people-centered-violence"
        )
        val followed = FollowedGuildRecord(
            guildKey = guildKey,
            slug = "people-centered-violence",
            name = guildName,
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = snapshot.guildUrl,
            followedAtEpochMs = nowMs - 3_600_000L,
            baseline = snapshot,
            latest = snapshot,
            lastCheckedAtEpochMs = nowMs - 60_000L,
            syncCount = 1
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.WARRIOR) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = activeHero,
                        characters = listOf(activeHero),
                        followedGuilds = listOf(followed),
                        selectedManualGuildKey = guildKey
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {},
                    nowMs = nowMs
                )
            }
        }

        composeRule.onNodeWithTag("guild_screen_list")
            .performScrollToNode(hasTestTag("guild_roster_member_aegis"))
        composeRule.onNodeWithTag("guild_member_class_tag_aegis", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Warrior", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_screen_list")
            .performScrollToNode(hasTestTag("guild_roster_member_uther"))
        composeRule.onNodeWithTag("guild_member_class_tag_uther", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Paladin", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun armoryHtmlParsingSupportsAllNineClassesFeralCombatAndUnspecdFallback() {
        val client = ForeverArmoryLinkClient(clockMillis = { 1_796_560_000_000L })

        data class ArmoryCase(
            val wowClass: WowClass,
            val classJson: String,
            val treeName: String,
            val treePoints: Int,
            val expectedSpec: String,
            val level: Int = 60
        )

        val cases = listOf(
            ArmoryCase(WowClass.WARRIOR, """{"enum":"WARRIOR","name":"Warrior"}""", "Arms", 31, "Arms"),
            ArmoryCase(WowClass.PALADIN, """{"enum":"PALADIN","name":"Paladin"}""", "Protection", 31, "Protection"),
            ArmoryCase(WowClass.HUNTER, """{"slug":"hunter","name":"Hunter"}""", "Beast Mastery", 31, "Beast Mastery"),
            ArmoryCase(WowClass.ROGUE, """{"name":"Schurke"}""", "Subtlety", 31, "Subtlety"),
            ArmoryCase(WowClass.PRIEST, """{"id":5}""", "Discipline", 31, "Discipline"),
            ArmoryCase(WowClass.SHAMAN, """{"enum":"SHAMAN","name":"Shaman"}""", "Elemental", 31, "Elemental"),
            ArmoryCase(WowClass.MAGE, """{"name":"Magier"}""", "Fire", 31, "Fire"),
            ArmoryCase(WowClass.WARLOCK, """{"id":9,"name":"Hexenmeister"}""", "Destruction", 31, "Destruction"),
            ArmoryCase(WowClass.DRUID, """{"enum":"DRUID","name":"Druid"}""", "Feral Combat", 31, "Feral")
        )

        cases.forEach { tc ->
            val slug = "test-${tc.wowClass.name.lowercase()}"
            val parsedUrl = ParsedArmoryUrl(
                canonicalUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/$slug",
                locale = "en-us",
                region = WowRegion.EU,
                characterSlug = slug
            )
            val html = """
                <html><script>
                var characterProfileInitialState = {
                  "character": {
                    "name": "${tc.wowClass.displayName}hero",
                    "level": ${tc.level},
                    "class": ${tc.classJson},
                    "faction": {"enum": "HORDE"},
                    "region": "eu",
                    "ruleset": {"slug": "normal", "name": "Normal"},
                    "specs": [
                      {"name": "${tc.treeName}", "spentPoints": ${tc.treePoints}}
                    ]
                  }
                };
                </script></html>
            """.trimIndent()

            val result = client.parseArmoryHtml(html, parsedUrl)
            assertTrue("Expected success parsing ${tc.wowClass}: $result", result is ArmoryFetchResult.Success)
            val preview = (result as ArmoryFetchResult.Success).preview
            assertEquals(tc.wowClass, preview.character.wowClass)
            assertEquals(tc.expectedSpec, preview.character.spec)
        }

        // Verify Feral Combat canonicalization never collides with Rogue Combat
        assertEquals("Feral", ItemDisplayResolver.canonicalSpecName("Feral Combat"))
        assertEquals("Feral", ItemDisplayResolver.canonicalSpecName("feral-combat"))
        assertEquals("Combat", ItemDisplayResolver.canonicalSpecName("Combat"))

        // Low-level / unspec'd characters (0 spent talent points) fall back cleanly to default leveling spec
        WowClass.entries.forEach { wowClass ->
            val slug = "lowbie-${wowClass.name.lowercase()}"
            val parsedUrl = ParsedArmoryUrl(
                canonicalUrl = "https://worldofwarcraft.blizzard.com/en-us/forever/eu/armory/character/$slug",
                locale = "en-us",
                region = WowRegion.EU,
                characterSlug = slug
            )
            val html = """
                <html><script>
                var characterProfileInitialState = {
                  "character": {
                    "name": "Lowbie",
                    "level": 8,
                    "class": {"enum": "${wowClass.name}"},
                    "faction": {"enum": "ALLIANCE"},
                    "region": "eu",
                    "ruleset": {"slug": "normal", "name": "Normal"},
                    "specs": []
                  }
                };
                </script></html>
            """.trimIndent()
            val result = client.parseArmoryHtml(html, parsedUrl) as ArmoryFetchResult.Success
            assertEquals(
                ClassEquipmentRules.defaultLevelingSpec(wowClass),
                result.preview.character.spec
            )
        }
    }

    @Test
    fun armorProficiencyGatingRespectsClassAndLevel40Threshold() {
        // Pure Cloth classes: Cloth only at all levels
        listOf(WowClass.MAGE, WowClass.PRIEST, WowClass.WARLOCK).forEach { cls ->
            assertEquals(ArmorType.CLOTH, ClassEquipmentRules.highestArmorProficiency(cls, 20))
            assertEquals(ArmorType.CLOTH, ClassEquipmentRules.highestArmorProficiency(cls, 60))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.CLOTH))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.LEATHER))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.MAIL))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.PLATE))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.SHIELD))
        }

        // Leather-capped classes: Rogue & Druid
        listOf(WowClass.ROGUE, WowClass.DRUID).forEach { cls ->
            assertEquals(ArmorType.LEATHER, ClassEquipmentRules.highestArmorProficiency(cls, 39))
            assertEquals(ArmorType.LEATHER, ClassEquipmentRules.highestArmorProficiency(cls, 60))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 39, ArmorType.LEATHER))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.MAIL))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.PLATE))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.SHIELD))
        }

        // Leather 1-39 -> Mail 40+ classes: Hunter & Shaman
        listOf(WowClass.HUNTER, WowClass.SHAMAN).forEach { cls ->
            assertEquals(ArmorType.LEATHER, ClassEquipmentRules.highestArmorProficiency(cls, 39))
            assertEquals(ArmorType.MAIL, ClassEquipmentRules.highestArmorProficiency(cls, 40))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 39, ArmorType.MAIL))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 40, ArmorType.MAIL))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 60, ArmorType.PLATE))
        }
        assertTrue(ClassEquipmentRules.canEquipArmor(WowClass.SHAMAN, 20, ArmorType.SHIELD))
        assertFalse(ClassEquipmentRules.canEquipArmor(WowClass.HUNTER, 60, ArmorType.SHIELD))

        // Mail 1-39 -> Plate 40+ classes: Warrior & Paladin
        listOf(WowClass.WARRIOR, WowClass.PALADIN).forEach { cls ->
            assertEquals(ArmorType.MAIL, ClassEquipmentRules.highestArmorProficiency(cls, 39))
            assertEquals(ArmorType.PLATE, ClassEquipmentRules.highestArmorProficiency(cls, 40))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 39, ArmorType.MAIL))
            assertFalse(ClassEquipmentRules.canEquipArmor(cls, 39, ArmorType.PLATE))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 40, ArmorType.PLATE))
            assertTrue(ClassEquipmentRules.canEquipArmor(cls, 10, ArmorType.SHIELD))
        }
    }

    @Test
    fun weaponShieldWandAndOffHandProficiencyRulesEnforcedForAllClasses() {
        // Wands strictly for Mage, Priest, Warlock
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.MAGE, WeaponType.WAND))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.PRIEST, WeaponType.WAND))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.WARLOCK, WeaponType.WAND))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.WARRIOR, WeaponType.WAND))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.DRUID, WeaponType.WAND))

        // Swords & Axes vs Druids/Priests/Paladins
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.MAGE, WeaponType.ONE_HAND_SWORD))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.PRIEST, WeaponType.ONE_HAND_SWORD))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.DRUID, WeaponType.ONE_HAND_SWORD))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.DRUID, WeaponType.TWO_HAND_AXE))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.DRUID, WeaponType.TWO_HAND_MACE))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.DRUID, WeaponType.STAFF))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.PALADIN, WeaponType.BOW))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.PALADIN, WeaponType.TWO_HAND_SWORD))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.HUNTER, WeaponType.BOW))
        assertTrue(ClassEquipmentRules.canEquipWeapon(WowClass.ROGUE, WeaponType.DAGGER))
        assertFalse(ClassEquipmentRules.canEquipWeapon(WowClass.ROGUE, WeaponType.TWO_HAND_SWORD))

        // Dual wield and off-hand gating (no off-hand when main-hand is 2H)
        assertTrue(ClassEquipmentRules.canEquipOffHand(WowClass.ROGUE, 10, WeaponType.DAGGER))
        assertFalse(ClassEquipmentRules.canEquipOffHand(WowClass.ROGUE, 9, WeaponType.DAGGER))
        assertTrue(ClassEquipmentRules.canEquipOffHand(WowClass.WARRIOR, 20, WeaponType.ONE_HAND_SWORD))
        assertFalse(ClassEquipmentRules.canEquipOffHand(WowClass.WARRIOR, 19, WeaponType.ONE_HAND_SWORD))
        assertFalse(ClassEquipmentRules.canEquipOffHand(WowClass.WARRIOR, 60, WeaponType.SHIELD, mainHandIsTwoHanded = true))
        assertTrue(ClassEquipmentRules.canEquipOffHand(WowClass.WARRIOR, 60, WeaponType.SHIELD, mainHandIsTwoHanded = false))
        assertFalse(ClassEquipmentRules.canEquipOffHand(WowClass.SHAMAN, 60, WeaponType.ONE_HAND_AXE))
        assertTrue(ClassEquipmentRules.canEquipOffHand(WowClass.SHAMAN, 60, WeaponType.SHIELD))
        assertTrue(ClassEquipmentRules.canEquipOffHand(WowClass.MAGE, 60, WeaponType.HELD_IN_OFF_HAND))
    }

    @Test
    fun allTwentySevenSpecsProduceDistinctCalibratedProfilesAndRoleAppropriateScoring() {
        val seenProfileIds = mutableSetOf<String>()
        val sim = SimConfig(bossLevelDelta = 0)
        val zero = CharacterStats()

        // Verify all 27 specs across all 9 classes resolve to valid profiles
        var totalSpecs = 0
        WowClass.entries.forEach { wowClass ->
            assertEquals(3, wowClass.specs.size)
            wowClass.specs.forEach { spec ->
                totalSpecs++
                val hero60 = sampleHero(wowClass, spec = spec, level = 60)
                val role = GearScore.resolveRoles(hero60).first()
                val profile = GearScoringProfiles.resolve(hero60, role)
                seenProfileIds += profile.id
                assertTrue("Profile id blank for $wowClass/$spec", profile.id.isNotBlank())
                assertTrue("Assumptions blank for $wowClass/$spec", profile.assumptionsNote.isNotBlank())
            }
        }
        assertEquals(27, totalSpecs)
        // At least 25 unique profile IDs (Holy & Discipline Priest share preserved priest_healing ID)
        assertTrue("Expected >= 25 distinct spec profile IDs, got ${seenProfileIds.size}", seenProfileIds.size >= 25)

        // Preserved Shaman & Priest baselines remain intact
        assertEquals("shaman_enhancement", GearScoringProfiles.resolve(sampleHero(WowClass.SHAMAN, "Enhancement"), GearScoreRole.PHYSICAL).id)
        assertEquals("shaman_elemental", GearScoringProfiles.resolve(sampleHero(WowClass.SHAMAN, "Elemental"), GearScoreRole.CASTER).id)
        assertEquals("shaman_restoration", GearScoringProfiles.resolve(sampleHero(WowClass.SHAMAN, "Restoration"), GearScoreRole.HEALER).id)
        assertEquals("priest_healing", GearScoringProfiles.resolve(sampleHero(WowClass.PRIEST, "Holy"), GearScoreRole.HEALER).id)
        assertEquals("priest_shadow", GearScoringProfiles.resolve(sampleHero(WowClass.PRIEST, "Shadow"), GearScoreRole.CASTER).id)

        // Arms Warrior: values higher weapon DPS and slower top-end 2H speed over faster same-DPS weapon
        val armsWarrior = sampleHero(WowClass.WARRIOR, "Arms", level = 60)
        val armsScore = GearScore.forCharacter(armsWarrior, sim, emptyMap())
        val equalDpsWeapon = CharacterStats(weaponDps = 50.0)
        val slowGain = armsScore.compare(
            old = equalDpsWeapon,
            new = equalDpsWeapon,
            currentHit = null,
            slot = GearSlot.MAIN_HAND,
            oldSpeed = 2.0,
            newSpeed = 3.6
        )!!.sumOf { it.second }
        assertTrue("Arms Warrior should prefer slower 2H weapon at equal DPS (gain=$slowGain)", slowGain > 0.0)

        // Protection Warrior: prefers Stamina + Armor tank piece over pure spell power piece
        val protWarrior = sampleHero(WowClass.WARRIOR, "Protection", level = 60)
        val protScore = GearScore.forCharacter(protWarrior, sim, emptyMap())
        val tankChest = CharacterStats(stamina = 22.0, armor = 650.0, strength = 10.0)
        val casterChest = CharacterStats(intellect = 20.0, spellPower = 35.0)
        val tankVsCaster = protScore.compare(casterChest, tankChest, null)!!.sumOf { it.second }
        assertTrue("Prot Warrior should strongly prefer tank stats over spell power (delta=$tankVsCaster)", tankVsCaster > 50.0)

        // Marksmanship Hunter: values slow high-DPS bow/crossbow and Agility/AP
        val mmHunter = sampleHero(WowClass.HUNTER, "Marksmanship", level = 60)
        val hunterScore = GearScore.forCharacter(mmHunter, sim, emptyMap())
        val equalBow = CharacterStats(weaponDps = 45.0, agility = 10.0)
        val bowDelta = hunterScore.compare(
            old = equalBow,
            new = equalBow,
            currentHit = null,
            slot = GearSlot.RANGED,
            oldSpeed = 2.0,
            newSpeed = 3.3
        )!!.sumOf { it.second }
        assertTrue("Hunter should prefer slower ranged weapon at equal DPS (delta=$bowDelta)", bowDelta > 0.0)

        // Leveling (<60) vs Level 60 balance: Mage leveling values Stamina & Wand DPS significantly more than at 60
        val levelingMage = sampleHero(WowClass.MAGE, "Frost", level = 32)
        val endgameMage = sampleHero(WowClass.MAGE, "Frost", level = 60)
        val wandUpgrade = CharacterStats(weaponDps = 25.0, stamina = 8.0)
        val lvlWandPoints = GearScore.forCharacter(levelingMage, sim, emptyMap())
            .compare(zero, wandUpgrade, null, slot = GearSlot.RANGED)!!.sumOf { it.second }
        val endWandPoints = GearScore.forCharacter(endgameMage, sim, emptyMap())
            .compare(zero, wandUpgrade, null, slot = GearSlot.RANGED)!!.sumOf { it.second }
        assertTrue(
            "Leveling Mage should weight wand DPS + Stamina higher than level 60 Mage ($lvlWandPoints vs $endWandPoints)",
            lvlWandPoints > endWandPoints
        )

        // Feral Druid: values Strength, Agility, Stamina, Feral AP, and Bonus Armor over Spell Power
        val feralDruid = sampleHero(WowClass.DRUID, "Feral", level = 60)
        val feralScore = GearScore.forCharacter(feralDruid, sim, emptyMap())
        val feralStaff = CharacterStats(strength = 18.0, agility = 16.0, stamina = 20.0, attackPower = 120.0, armor = 200.0)
        val healerStaff = CharacterStats(intellect = 18.0, spirit = 16.0, healingPower = 60.0)
        val feralDelta = feralScore.compare(healerStaff, feralStaff, null)!!.sumOf { it.second }
        assertTrue("Feral Druid should strongly prefer Feral AP/Str/Agi/Stam over healing staff (delta=$feralDelta)", feralDelta > 50.0)

        // Holy Paladin: prefers Healing Power + Int + Crit over Strength melee gear
        val holyPally = sampleHero(WowClass.PALADIN, "Holy", level = 60)
        val holyScore = GearScore.forCharacter(holyPally, sim, emptyMap())
        val healPlate = CharacterStats(intellect = 20.0, healingPower = 44.0, critPct = 1.0, mp5 = 6.0)
        val retPlate = CharacterStats(strength = 22.0, agility = 12.0, stamina = 14.0)
        val holyDelta = holyScore.compare(retPlate, healPlate, null)!!.sumOf { it.second }
        assertTrue("Holy Paladin should strongly prefer healing gear over Str melee gear (delta=$holyDelta)", holyDelta > 50.0)
    }
}
