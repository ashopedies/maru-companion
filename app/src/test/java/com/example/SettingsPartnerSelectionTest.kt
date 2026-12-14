package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import com.example.data.FollowedGuildRecord
import com.example.data.GuildCharacterPairing
import com.example.data.GuildLedger
import com.example.data.GuildMemberOwner
import com.example.data.GuildMemberPlanningNote
import com.example.data.GuildPlanning
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.ResolvedGuildMember
import com.example.domain.AppearanceSettings
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.screens.GuildScreen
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
class SettingsPartnerSelectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun candidate(
        name: String,
        slug: String,
        level: Int = 60,
        spec: String = "Shadow",
        wowClass: WowClass = WowClass.PRIEST
    ): ResolvedGuildMember {
        val member = GuildRosterMemberSnapshot(
            characterSlug = slug,
            name = name,
            level = level,
            wowClass = wowClass,
            rankId = 2,
            rankName = "Officer",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, slug)
        )
        return ResolvedGuildMember(
            member = member,
            memberKey = "eu_$slug",
            isOwnActiveCharacter = false,
            hasProfileData = true,
            verifiedSpec = spec,
            isSpecAmbiguous = false,
            specSplitLabel = null,
            inferredRole = null,
            sourceRole = null,
            planningNote = GuildMemberPlanningNote(memberKey = "eu_$slug", owner = GuildMemberOwner.FRIEND),
            professions = emptyList(),
            blizzardLastUpdatedIso = null,
            profileLastCheckedAtEpochMs = System.currentTimeMillis(),
            lastObservedChangeMs = null
        )
    }

    private fun testHero(name: String = "Drug", slug: String = "drug"): ForeverCharacter =
        ForeverCharacter(
            id = "char_$slug",
            name = name,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Elemental",
            level = 60,
            averageItemLevel = 60,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

    private fun testFollowedGuild(
        guildKey: String = "eu_forever-knights",
        members: List<GuildRosterMemberSnapshot>
    ): FollowedGuildRecord {
        val snap = GuildSnapshot(
            guildKey = guildKey,
            slug = "forever-knights",
            name = "Forever Knights",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = System.currentTimeMillis(),
            guildUrl = "https://example.com/guild"
        )
        return FollowedGuildRecord(
            guildKey = guildKey,
            slug = "forever-knights",
            name = "Forever Knights",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = "https://example.com/guild",
            followedAtEpochMs = System.currentTimeMillis(),
            latest = snap
        )
    }

    @Test
    fun settings_displays_partner_picker_row_when_no_partner_selected_and_allows_choosing() {
        val candidate1 = candidate("Sable Quill", "sable-quill")
        val candidate2 = candidate("Kora Heilt", "kora-heilt", level = 58, spec = "Restoration", wowClass = WowClass.SHAMAN)
        var selectedSlug: String? = "UNSET"
        var selectedKey: String? = null
        var selectedCharId: String? = null

        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug",
                    activeCharacterId = "char_drug",
                    activeGuildKey = "eu_forever-knights",
                    activePairing = null,
                    pairedMember = null,
                    partnerCandidates = listOf(candidate1, candidate2),
                    onSetGuildPairing = { gKey, cId, slug, _ ->
                        selectedKey = gKey
                        selectedCharId = cId
                        selectedSlug = slug
                    },
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Header and card are visible with "No partner selected"
        composeRule.onNodeWithTag("settings_partner_header").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_partner_name").performScrollTo().assertTextContains("No partner selected")
        composeRule.onNodeWithTag("settings_partner_change_btn").performScrollTo().assertTextContains("Choose")
        composeRule.onAllNodesWithTag("settings_partner_clear_btn").assertCountEquals(0)

        // 2. Click "Choose" to open bottom sheet picker
        composeRule.onNodeWithTag("settings_partner_change_btn").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_pair_picker_title").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_pair_option_sable-quill").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_pair_option_kora-heilt").assertIsDisplayed()

        // 3. Select Sable Quill
        composeRule.onNodeWithTag("guild_pair_option_sable-quill").performClick()
        composeRule.waitForIdle()

        assertEquals("eu_forever-knights", selectedKey)
        assertEquals("char_drug", selectedCharId)
        assertEquals("sable-quill", selectedSlug)
    }

    @Test
    fun settings_displays_active_partner_with_clear_and_change_options() {
        val candidate1 = candidate("Sable Quill", "sable-quill")
        val candidate2 = candidate("Kora Heilt", "kora-heilt", level = 58, spec = "Restoration", wowClass = WowClass.SHAMAN)
        var cleared = false

        composeRule.setContent {
            MaruTheme {
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug",
                    activeCharacterId = "char_drug",
                    activeGuildKey = "eu_forever-knights",
                    activePairing = GuildCharacterPairing("eu_forever-knights", "char_drug", "sable-quill"),
                    pairedMember = candidate1,
                    partnerCandidates = listOf(candidate1, candidate2),
                    onSetGuildPairing = { _, _, slug, _ ->
                        if (slug == null) cleared = true
                    },
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Partner name and detail are shown
        composeRule.onNodeWithTag("settings_partner_name").performScrollTo().assertTextContains("Sable Quill")
        composeRule.onNodeWithTag("settings_partner_detail", useUnmergedTree = true).performScrollTo().assertTextContains("Lv 60", substring = true)
        composeRule.onNodeWithTag("settings_partner_change_btn").performScrollTo().assertTextContains("Change")
        composeRule.onNodeWithTag("settings_partner_clear_btn").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertTrue("Expected onSetGuildPairing with null partnerSlug when Clear clicked", cleared)
    }

    @Test
    fun guild_screen_decluttered_without_partner_and_has_partner_choice_in_more_menu() {
        val hero = testHero()
        val candidate1 = candidate("Sable Quill", "sable-quill")
        val selfRoster = GuildRosterMemberSnapshot(
            characterSlug = "drug",
            name = "Drug",
            level = 60,
            wowClass = WowClass.SHAMAN,
            rankId = 1,
            rankName = "Guild Master",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug")
        )
        val followedGuild = testFollowedGuild("eu_forever-knights", listOf(selfRoster, candidate1.member))
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            followedGuilds = listOf(followedGuild),
            selectedManualGuildKey = "eu_forever-knights"
        )

        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = uiState,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> },
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Verify large pair card and subtle partner chip are absent
        composeRule.onAllNodesWithTag("guild_pair_card").assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_active_partner_chip").assertCountEquals(0)

        // 2. Verify "Choose partner" is in the overflow menu
        composeRule.onNodeWithTag("guild_header_more_btn").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Choose partner")
    }

    @Test
    fun guild_screen_shows_subtle_partner_chip_when_active_and_tapping_opens_profile() {
        val hero = testHero()
        val candidate1 = candidate("Sable Quill", "sable-quill")
        val selfRoster = GuildRosterMemberSnapshot(
            characterSlug = "drug",
            name = "Drug",
            level = 60,
            wowClass = WowClass.SHAMAN,
            rankId = 1,
            rankName = "Guild Master",
            armoryUrl = GuildLedger.canonicalCharacterUrl(WowRegion.EU, "drug")
        )
        val followedGuild = testFollowedGuild("eu_forever-knights", listOf(selfRoster, candidate1.member))
        val pairing = GuildCharacterPairing("eu_forever-knights", "char_drug", "sable-quill")
        val uiState = MaruUiState(
            activeCharacter = hero,
            characters = listOf(hero),
            followedGuilds = listOf(followedGuild),
            selectedManualGuildKey = "eu_forever-knights",
            guildPairings = mapOf(GuildPlanning.pairingKey("eu_forever-knights", "char_drug") to pairing)
        )

        var inspectedMember: GuildRosterMemberSnapshot? = null
        composeRule.setContent {
            MaruTheme {
                GuildScreen(
                    uiState = uiState,
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { m, _, _ -> inspectedMember = m },
                    onOpenArmory = {}
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Subtle partner chip is shown with partner headline
        composeRule.onNodeWithTag("guild_active_partner_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_pair_headline", useUnmergedTree = true).assertTextContains("Playing with Sable Quill")

        // 2. Tapping the chip directly triggers profile inspection
        composeRule.onNodeWithTag("guild_active_partner_chip").performClick()
        composeRule.waitForIdle()
        assertEquals("Sable Quill", inspectedMember?.name)

        // 3. Overflow menu now reflects "Change partner"
        composeRule.onNodeWithTag("guild_header_more_btn").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_change_partner_menu_item").assertTextContains("Change partner")
    }
}
