package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.ActiveGuildSelection
import com.example.data.FollowedGuildRecord
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallTimeAmbience
import com.example.data.GuildLedger
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildShibaCoat
import com.example.data.GuildShibaPosture
import com.example.data.GuildSixtyMilestoneTier
import com.example.data.GuildSnapshot
import com.example.domain.CharacterSourceType
import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import android.provider.Settings
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.components.GuildHallSemantics
import com.example.ui.components.LocalMotionDurationScale
import com.example.ui.components.LocalReducedMotion
import com.example.ui.components.isAnimatorDurationScaleDisabled
import com.example.ui.components.resolveGuildHallShibaTapTransform
import com.example.ui.screens.GuildScreen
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
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GuildHallSceneTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val guildKey = "eu|iron-hearth"
    private val baseNowMs = 1_797_170_000_000L

    private fun stateDescriptionContains(expectedSubstring: String): SemanticsMatcher =
        SemanticsMatcher("StateDescription contains '$expectedSubstring'") { node ->
            val value = node.config.getOrElseNullable(SemanticsProperties.StateDescription) { null }
            value?.contains(expectedSubstring) == true
        }

    /**
     * Reads the Guild Hall card's raw diagnostics off the test-only [GuildHallSemantics.diagnostics] key.
     * These pipe-delimited debug values are deliberately NOT exposed via stateDescription,
     * so a screen reader never speaks them. Only this matcher knows they exist.
     */
    private fun diagnosticsContains(expectedSubstring: String): SemanticsMatcher =
        SemanticsMatcher("GuildHall diagnostics contains '$expectedSubstring'") { node ->
            val value = node.config.getOrElseNullable(GuildHallSemantics.diagnostics) { null }
            value?.contains(expectedSubstring) == true
        }

    private fun member(
        name: String,
        level: Int,
        wowClass: WowClass?,
        rankId: Int = 3,
        avgIlvl: Int? = null,
        lastSeenMs: Long? = null,
        armoryUrl: String? = "https://worldofwarcraft.blizzard.com/en-gb/character/eu/forever/${name.lowercase()}",
    ) = GuildRosterMemberSnapshot(
        characterSlug = name.lowercase().replace(" ", "-"),
        name = name,
        level = level,
        wowClass = wowClass,
        rankId = rankId,
        armoryUrl = armoryUrl,
        averageItemLevel = avgIlvl,
        lastSeenEpochMs = lastSeenMs
    )

    private fun guildRecord(
        members: List<GuildRosterMemberSnapshot>,
        previousMembers: List<GuildRosterMemberSnapshot>? = null,
        lastCheckedMs: Long = baseNowMs - (2 * 60 * 60_000L), // 2h ago -> Quiet by default
        syncCount: Int = 2,
        milestones: List<GuildMilestone> = emptyList()
    ): FollowedGuildRecord {
        val latest = GuildSnapshot(
            guildKey = guildKey,
            slug = "iron-hearth",
            name = "Iron Hearth",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            memberCount = members.size,
            members = members,
            observedAtEpochMs = lastCheckedMs,
            guildUrl = "https://worldofwarcraft.blizzard.com/en-gb/guild/eu/forever/iron-hearth"
        )
        val prev = previousMembers?.let {
            latest.copy(
                memberCount = it.size,
                members = it,
                observedAtEpochMs = lastCheckedMs - 60 * 60_000L
            )
        }
        return FollowedGuildRecord(
            guildKey = guildKey,
            slug = "iron-hearth",
            name = "Iron Hearth",
            region = WowRegion.EU,
            faction = WowFaction.HORDE,
            ruleset = WowRuleset.Normal,
            guildUrl = latest.guildUrl,
            followedAtEpochMs = baseNowMs - 7 * 24 * 60 * 60_000L,
            baseline = prev ?: latest,
            latest = latest,
            previous = prev,
            lastCheckedAtEpochMs = lastCheckedMs,
            syncCount = syncCount,
            lastMilestones = milestones,
            lastMilestonesObservedAtEpochMs = milestones.maxOfOrNull { it.detectedAtMillis ?: 0L }
        )
    }

    @Test
    fun level60TieBreakers_followExactFiveTierDeterministicOrder() {
        // All 5 candidates are Level 60 Warriors to isolate tie-breakers 2..5
        val recentLevel60 = member("Zara", level = 60, wowClass = WowClass.WARRIOR, rankId = 4, avgIlvl = 58)
        val highGearOfficer = member("Bram", level = 60, wowClass = WowClass.WARRIOR, rankId = 2, avgIlvl = 68)
        val gmLowerGear = member("Aelric", level = 60, wowClass = WowClass.WARRIOR, rankId = 0, avgIlvl = 62)
        val officerSameGear = member("Cedric", level = 60, wowClass = WowClass.WARRIOR, rankId = 1, avgIlvl = 62)
        val alphaTie = member("Alden", level = 60, wowClass = WowClass.WARRIOR, rankId = 1, avgIlvl = 62)

        val previous = listOf(
            recentLevel60.copy(level = 59), // Zara crossed 59 -> 60 (sync delta = +1)
            highGearOfficer,
            gmLowerGear,
            officerSameGear,
            alphaTie
        )
        val milestone = GuildMilestone(
            kind = GuildMilestoneKind.HIT_MAX_LEVEL,
            headline = "Zara hit Lv 60",
            detail = "59 → 60",
            characterSlug = "zara",
            memberName = "Zara",
            fromLevel = 59,
            toLevel = 60,
            detectedAtMillis = baseNowMs - 30 * 60_000L
        )

        val guild = guildRecord(
            members = listOf(officerSameGear, alphaTie, gmLowerGear, highGearOfficer, recentLevel60),
            previousMembers = previous,
            milestones = listOf(milestone)
        )

        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        // Slot 1: Zara wins on recent sync delta + milestone activity despite lower gear/rank
        // Slot 2: Bram wins on highest gear progression (iLvl 68)
        // Slot 3: Aelric wins on guild rank (Rank 0 GM beats Rank 1 at equal iLvl 62)
        assertEquals(3, state.anchors.size)
        assertEquals("Zara", state.anchors[0].member.name)
        assertEquals("Bram", state.anchors[1].member.name)
        assertEquals("Aelric", state.anchors[2].member.name)
        assertTrue(state.anchors.all { it.propTier == GuildAnchorPropTier.ENDGAME_60 })

        // Verify deterministic name tie-break when level, activity, gear, and rank are identical
        val nameTieGuild = guildRecord(
            members = listOf(
                member("Zephyr", 60, WowClass.MAGE, rankId = 2, avgIlvl = 60),
                member("Aurelia", 60, WowClass.MAGE, rankId = 2, avgIlvl = 60),
                member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 60),
                member("Bastian", 60, WowClass.MAGE, rankId = 2, avgIlvl = 60)
            )
        )
        val nameTieState = GuildHallSceneResolver.resolve(nameTieGuild, emptyList(), nowMs = baseNowMs)
        assertEquals(listOf("Aurelia", "Bastian", "Mirella"), nameTieState.anchors.map { it.member.name })
    }

    @Test
    fun distinctClassSelection_picksThreeDistinctClassesAmongTwentyLevel60s() {
        val members = buildList {
            for (i in 1..8) {
                add(member("Warrior$i", level = 60, wowClass = WowClass.WARRIOR, rankId = 0, avgIlvl = 75 - i))
            }
            for (i in 1..6) {
                add(member("Priest$i", level = 60, wowClass = WowClass.PRIEST, rankId = 1, avgIlvl = 66 - i))
            }
            for (i in 1..6) {
                add(member("Shaman$i", level = 60, wowClass = WowClass.SHAMAN, rankId = 2, avgIlvl = 63 - i))
            }
            for (i in 1..4) {
                add(member("Mage$i", level = 60, wowClass = WowClass.MAGE, rankId = 3, avgIlvl = 60 - i))
            }
        }

        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(members),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        assertEquals(3, state.anchors.size)
        assertEquals(24, state.maxLevelCount)
        assertEquals(GuildSixtyMilestoneTier.WAR_HOST, state.sixtyTier)

        // Slot 1 = #1 overall (Warrior1); Slots 2 & 3 = top distinct classes (Priest1, Shaman1)
        assertEquals("Warrior1", state.anchors[0].member.name)
        assertEquals(WowClass.WARRIOR, state.anchors[0].wowClass)
        assertEquals("Warlord's Blade", state.anchors[0].propName)

        assertEquals("Priest1", state.anchors[1].member.name)
        assertEquals(WowClass.PRIEST, state.anchors[1].wowClass)
        assertEquals("Benediction Halo", state.anchors[1].propName)

        assertEquals("Shaman1", state.anchors[2].member.name)
        assertEquals(WowClass.SHAMAN, state.anchors[2].wowClass)
        assertEquals("Stormcall Totem", state.anchors[2].propName)

        assertEquals(3, state.anchors.mapNotNull { it.wowClass }.toSet().size)
    }

    @Test
    fun distinctCoatsAndNonPosingActivities_assignedAcrossFullPack() {
        val members = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Drug", 54, WowClass.SHAMAN, rankId = 2, avgIlvl = 52),
            member("Vex", 60, WowClass.ROGUE, rankId = 3, avgIlvl = 62)
        )

        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(members),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        assertEquals(3, state.anchors.size)
        assertEquals(1, state.backgroundShibas.size)
        assertEquals(4, state.totalShibaCount)

        // Every visible Shiba wears a distinct painterly coat matching its rendered artwork
        val allCoats = state.anchors.map { it.coat } + state.backgroundShibas.map { it.coat }
        assertEquals(4, allCoats.toSet().size)
        assertEquals(
            listOf(
                GuildShibaCoat.RED_ORANGE,
                GuildShibaCoat.BLACK_AND_TAN,
                GuildShibaCoat.CREAM_WHITE
            ),
            state.anchors.map { it.coat }
        )
        assertEquals(GuildShibaCoat.SESAME, state.backgroundShibas.single().coat)

        // Every visible Shiba is absorbed in an in-world activity rather than posing at the camera
        assertEquals(
            listOf(
                GuildShibaPosture.STUDYING_WAR_MAP,
                GuildShibaPosture.TENDING_CLASS_GEAR,
                GuildShibaPosture.WRITING_BY_LANTERN
            ),
            state.anchors.map { it.posture }
        )
        assertEquals(GuildShibaPosture.CURLED_BY_HEARTH, state.backgroundShibas.single().posture)
        assertTrue(state.anchors.none { it.posture.isPosingForCamera })
        assertFalse(state.backgroundShibas.single().posture.isPosingForCamera)
    }

    @Test
    fun rosterScaling3x_staysStrictlyBoundedTo3AnchorsAndMapsSixtyMilestoneTiers() {
        val classes = WowClass.entries
        fun rosterOfSize(total: Int, sixtyCount: Int): List<GuildRosterMemberSnapshot> =
            (0 until total).map { idx ->
                val isSixty = idx < sixtyCount
                member(
                    name = "Hero${idx.toString().padStart(3, '0')}",
                    level = if (isSixty) 60 else (30 + (idx % 28)),
                    wowClass = classes[idx % classes.size],
                    rankId = idx % 5,
                    avgIlvl = if (isSixty) 60 + (idx % 10) else 35 + (idx % 15)
                )
            }

        val tier0 = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(12, 0)), emptyList(), nowMs = baseNowMs)
        val tier1 = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(18, 3)), emptyList(), nowMs = baseNowMs)
        val tier2 = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(36, 9)), emptyList(), nowMs = baseNowMs)
        val tier3 = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(90, 27)), emptyList(), nowMs = baseNowMs)

        assertEquals(GuildSixtyMilestoneTier.NONE, tier0.sixtyTier)
        assertEquals(GuildSixtyMilestoneTier.VANGUARD, tier1.sixtyTier)
        assertEquals(GuildSixtyMilestoneTier.RAID_CORE, tier2.sixtyTier)
        assertEquals(GuildSixtyMilestoneTier.WAR_HOST, tier3.sixtyTier)

        // Strictly bounded to 3 prominent class anchors + at most 1 background hearth Shiba (max 4 total)
        assertEquals(3, tier0.anchors.size)
        assertEquals(3, tier1.anchors.size)
        assertEquals(3, tier2.anchors.size)
        assertEquals(3, tier3.anchors.size)
        assertEquals(1, GuildHallSceneResolver.MAX_BACKGROUND_HEARTH_SHIBAS)
        assertEquals(1, tier0.backgroundHearthSeats.size)
        assertEquals(1, tier3.backgroundShibas.size)
        assertTrue(tier3.totalShibaCount <= 4)

        // Small rosters (1-3) add 0 background hearth Shibas; rosters of 4+ add at most 1
        val tinyRoster = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(3, 0)), emptyList(), nowMs = baseNowMs)
        val mediumRoster = GuildHallSceneResolver.resolve(guildRecord(rosterOfSize(5, 0)), emptyList(), nowMs = baseNowMs)
        assertEquals(0, tinyRoster.backgroundShibas.size)
        assertEquals(1, mediumRoster.backgroundShibas.size)

        // Leveling tier (<60) uses leveling prop names
        assertTrue(tier0.anchors.all { it.propTier == GuildAnchorPropTier.LEVELING })
    }

    @Test
    fun quietVsActiveHallState_andTimeOfDayAmbienceReflectActivityAndSyncAge() {
        val members = listOf(
            member("Thrallia", 54, WowClass.SHAMAN, rankId = 0),
            member("Wita", 52, WowClass.PRIEST, rankId = 1)
        )

        val quietState = GuildHallSceneResolver.resolve(
            guild = guildRecord(members, lastCheckedMs = baseNowMs - 3 * 60 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        assertEquals(GuildHallActivityState.QUIET, quietState.activityState)
        assertEquals(GuildHallActivityReason.QUIET, quietState.activityReason)

        val freshSyncState = GuildHallSceneResolver.resolve(
            guild = guildRecord(members, lastCheckedMs = baseNowMs - 5 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        assertEquals(GuildHallActivityState.ACTIVE, freshSyncState.activityState)
        assertEquals(GuildHallActivityReason.RECENT_SYNC, freshSyncState.activityReason)
        assertTrue(freshSyncState.ambientWarmth > quietState.ambientWarmth)

        val levelUpMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 52",
            detail = "51 → 52",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 4 * 60 * 60_000L
        )
        val levelUpState = GuildHallSceneResolver.resolve(
            guild = guildRecord(
                members = members,
                lastCheckedMs = baseNowMs - 3 * 60 * 60_000L,
                milestones = listOf(levelUpMilestone)
            ),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        assertEquals(GuildHallActivityState.ACTIVE, levelUpState.activityState)
        assertEquals(GuildHallActivityReason.LEVEL_UP, levelUpState.activityReason)

        val utc = TimeZone.getTimeZone("UTC")
        val lateNightMs = Calendar.getInstance(utc).apply { set(2026, Calendar.DECEMBER, 13, 23, 30, 0) }.timeInMillis
        val eveningMs = Calendar.getInstance(utc).apply { set(2026, Calendar.DECEMBER, 13, 19, 0, 0) }.timeInMillis

        assertEquals(GuildHallTimeAmbience.LATE_NIGHT, GuildHallSceneResolver.resolveTimeAmbience(lateNightMs, utc))
        assertEquals(GuildHallTimeAmbience.DUSK_EVENING, GuildHallSceneResolver.resolveTimeAmbience(eveningMs, utc))

        val nightQuiet = GuildHallSceneResolver.resolve(
            guild = guildRecord(members, lastCheckedMs = lateNightMs - 10 * 60 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = lateNightMs,
            timeZone = utc
        )
        val eveningActive = GuildHallSceneResolver.resolve(
            guild = guildRecord(members, lastCheckedMs = eveningMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = eveningMs,
            timeZone = utc
        )
        assertTrue(nightQuiet.twilightCoolness > eveningActive.twilightCoolness)
        assertTrue(eveningActive.ambientWarmth > nightQuiet.ambientWarmth)
    }

    @Test
    fun guildScreen_rendersLayeredBusyShibaSceneWithTactileOnlyReactionsAndNoCharacterLinks() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Tali", 60, WowClass.WARRIOR, rankId = 1, avgIlvl = 65),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Drug", 54, WowClass.SHAMAN, rankId = 2, avgIlvl = 52),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63),
            member("Vex", 60, WowClass.ROGUE, rankId = 3, avgIlvl = 62)
        )
        val activeGuild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 2 * 60_000L // Active Hall via recent sync
        )
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val inspected = mutableListOf<String>()

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        followedGuilds = listOf(activeGuild),
                        selectedManualGuildKey = guildKey
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    nearLevelOnly = false,
                    onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> },
                    onSyncGuild = {},
                    onSelectManualGuild = {},
                    onInspectGuildmate = { m, _, _ -> inspected += m.name },
                    onOpenArmory = {},
                    isOfflineOverride = false,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_scene_card").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_state_active", useUnmergedTree = true).assertIsDisplayed()

        // Multi-layered scene stack is present
        composeRule.onNodeWithTag("guild_hall_layer_backdrop", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_layer_room_lighting", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_layer_hearth_shiba", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_layer_midground_scene", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_layer_atmosphere_foreground", useUnmergedTree = true).assertIsDisplayed()

        // Scene artwork container is generous and readable (>= 150.dp tall)
        val artBounds = composeRule.onNodeWithTag("guild_hall_artwork_container").getUnclippedBoundsInRoot()
        val artHeightDp = artBounds.bottom.value - artBounds.top.value
        assertTrue("Expected spacious scene >= 150dp, got ${artHeightDp}dp", artHeightDp >= 150f)

        composeRule.onNodeWithTag("guild_hall_sixty_tier_badge").assertTextContains("Raid Core · 5 Lv 60")
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").assertIsDisplayed()

        // Prominent class-matched busy Shibas (with distinct coats & in-world activities) + 1 resting hearth Shiba
        composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Korga, Lv 60 Warrior", substring = true)
            .assertContentDescriptionContains("studying the war map", substring = true)
        composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Wita, Lv 60 Priest", substring = true)
            .assertContentDescriptionContains("tending class gear", substring = true)
        composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Mirella, Lv 60 Mage", substring = true)
            .assertContentDescriptionContains("jotting ledger notes", substring = true)
        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("curled up peacefully", substring = true)
        composeRule.onAllNodesWithTag("guild_hall_hearth_shiba_1", useUnmergedTree = true).assertCountEquals(0)

        // Tapping any dog, hearth, lantern, legend plaque, or scene surface triggers ONLY in-scene tactile reactions
        composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:1|target:anchor_0"))

        composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:2|target:anchor_1"))

        composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_hearth_hotspot", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_lantern_hotspot", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:8|target:scene"))

        // Critical: zero WoW character links or inspection sheets opened by tapping the scene or plaques
        assertTrue("Expected zero character inspect callbacks from Guild Hall scene, got $inspected", inspected.isEmpty())
    }

    @Test
    fun guildScreen_rendersQuietHallStateWithReducedMotionAndNoSixtyBadge() {
        val roster = listOf(
            member("Drug", 42, WowClass.SHAMAN, rankId = 0, avgIlvl = 40),
            member("Kora", 39, WowClass.PRIEST, rankId = 1, avgIlvl = 37),
            member("Tali", 35, WowClass.MAGE, rankId = 2, avgIlvl = 32)
        )
        val quietGuild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 18 * 3_600_000L, // 18h stale -> Quiet Hall
            milestones = emptyList()
        )
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 42,
            averageItemLevel = 40,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val inspected = mutableListOf<String>()

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                MaruTheme(darkTheme = true) {
                    GuildScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            followedGuilds = listOf(quietGuild),
                            selectedManualGuildKey = guildKey
                        ),
                        searchQuery = "",
                        onSearchQueryChange = {},
                        nearLevelOnly = false,
                        onNearLevelOnlyChange = {},
                        onFollowGuild = { _, _, _ -> },
                        onSyncGuild = {},
                        onSelectManualGuild = {},
                        onInspectGuildmate = { m, _, _ -> inspected += m.name },
                        onOpenArmory = {},
                        isOfflineOverride = false,
                        nowMs = baseNowMs
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assertIsDisplayed()
            .assert(diagnosticsContains("reducedMotion:true"))
        composeRule.onNodeWithTag("guild_hall_state_quiet", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
            .assertTextContains("Quiet Hall", substring = true)
        composeRule.onAllNodesWithTag("guild_hall_sixty_tier_badge").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").assertIsDisplayed()

        // 3-member roster renders 3 prominent class Shibas and 0 background hearth Shibas
        composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Drug, Lv 42 Shaman", substring = true)
            .performClick()
        composeRule.onAllNodesWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_hall_layer_hearth_shiba", useUnmergedTree = true).assertCountEquals(0)

        // Calm reduced-motion tap reaction registers without opening character profile
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:1|target:anchor_0|reducedMotion:true"))
        assertTrue(inspected.isEmpty())
    }

    @Test
    fun guildScreen_capsMultiShibaPackAtThreeProminentAndOneHearthEvenWhenRosterTriples() {
        val classes = WowClass.entries
        val largeRoster = (0 until 45).map { idx ->
            member(
                name = "Guildie${idx.toString().padStart(2, '0')}",
                level = if (idx < 15) 60 else 45,
                wowClass = classes[idx % classes.size],
                rankId = idx % 4,
                avgIlvl = if (idx < 15) 70 - (idx % 10) else 45
            )
        }
        val bigGuild = guildRecord(
            members = largeRoster,
            lastCheckedMs = baseNowMs - 2 * 60_000L
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        followedGuilds = listOf(bigGuild),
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
                    isOfflineOverride = false,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.waitForIdle()
        // Strictly capped at 3 prominent class Shibas + 1 subtle background hearth Shiba
        composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("guild_hall_crew_shiba_3", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("guild_hall_hearth_shiba_1", useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun freshConfirmedLevelUp_celebratesOnceAtLedgerEvenWithoutScribeOrVisibleDog() {
        // Small 2-member guild (no slot 2 scribe visible) where guildmate friend leveled up
        val twoMemberRoster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 52, WowClass.PRIEST, rankId = 1, avgIlvl = 48)
        )
        val freshMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 52 (+1)",
            detail = "Up from Lv 51 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 2 * 60 * 60_000L // 2h ago (fresh within 24h)
        )
        val guild = guildRecord(
            members = twoMemberRoster,
            lastCheckedMs = baseNowMs - 2 * 60 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        // Also verify resolver handles a leveled-up guildmate who is NOT one of the 3 visible dogs
        val fiveMemberRoster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 68),
            member("Mirella", 60, WowClass.MAGE, rankId = 1, avgIlvl = 65),
            member("Drug", 54, WowClass.SHAMAN, rankId = 2, avgIlvl = 52),
            member("Vex", 45, WowClass.ROGUE, rankId = 3, avgIlvl = 40),
            member("Pip", 29, WowClass.HUNTER, rankId = 4, avgIlvl = 24)
        )
        val offTableLevelUp = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Pip reached Lv 29 (+1)",
            detail = "Up from Lv 28 · Hunter",
            characterSlug = "pip",
            memberName = "Pip",
            fromLevel = 28,
            toLevel = 29,
            detectedAtMillis = baseNowMs - 45 * 60_000L
        )
        val offTableState = GuildHallSceneResolver.resolve(
            guild = guildRecord(fiveMemberRoster, milestones = listOf(offTableLevelUp)),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        assertTrue(offTableState.anchors.none { it.member.name == "Pip" })
        assertTrue(offTableState.hasLedgerBookmark)
        assertTrue(offTableState.hasPendingLevelUpCelebration)
        assertEquals("Pip", offTableState.latestConfirmedLevelUp?.memberName)

        var acknowledgedKeys by mutableStateOf(emptySet<String>())
        val ackCalls = mutableListOf<String>()

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        followedGuilds = listOf(guild),
                        selectedManualGuildKey = guildKey,
                        acknowledgedArrivalKeys = acknowledgedKeys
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
                    onAcknowledgeGuildHallEvent = { key ->
                        ackCalls += key
                        acknowledgedKeys += key
                    },
                    isOfflineOverride = false,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.waitForIdle()
        // Scribe slot 2 is absent in this 2-member guild, yet the ledger reaction & bookmark still appear
        composeRule.onAllNodesWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertContentDescriptionContains("Wita", substring = true)
            .assertContentDescriptionContains("Lv 51 → 52", substring = true)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("bookmark:true|levelUpCelebrations:1"))

        val expectedEvent = GuildLedger.latestGuildmateLevelUp(guild, baseNowMs, "Drug")
        assertNotNull(expectedEvent)
        val expectedHallKey = GuildHallSceneResolver.guildHallLevelUpSeenKey(expectedEvent!!)
        assertEquals(listOf(expectedHallKey), ackCalls)
        assertTrue(expectedHallKey in acknowledgedKeys)
    }

    @Test
    fun levelUpDetectedOnCampfireFirst_stillCelebratesOnceInGuildHallWithoutCrossConsuming() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 53, WowClass.PRIEST, rankId = 1, avgIlvl = 49)
        )
        val milestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 53 (+1)",
            detail = "Up from Lv 52 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 52,
            toLevel = 53,
            detectedAtMillis = baseNowMs - 3 * 60 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 3 * 60 * 60_000L,
            milestones = listOf(milestone)
        )
        val event = GuildLedger.latestGuildmateLevelUp(guild, baseNowMs, "Drug")!!

        // Campfire already saw and acknowledged event.arrivalKey first
        val campfireAcknowledged = setOf(event.arrivalKey)
        val hallStateAfterCampfire = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug",
            acknowledgedArrivalKeys = campfireAcknowledged
        )
        assertTrue(hallStateAfterCampfire.hasLedgerBookmark)
        assertTrue(hallStateAfterCampfire.hasPendingLevelUpCelebration)

        // Conversely, acknowledging the Guild Hall key does NOT consume Campfire's pending arrival
        val guildHallOnlyAcknowledged = setOf(GuildHallSceneResolver.guildHallLevelUpSeenKey(event))
        val selection = ActiveGuildSelection(
            verifiedGuildName = guild.name,
            verifiedGuildRegion = guild.region,
            verifiedGuildKey = guild.guildKey,
            resolvedGuild = guild,
            isManuallySelected = false,
            hasOtherFollowedGuilds = false
        )
        assertNotNull(
            GuildLedger.pendingGuildLevelUpArrival(
                selection = selection,
                activeCharacterName = "Drug",
                acknowledgedArrivalKeys = guildHallOnlyAcknowledged,
                nowMs = baseNowMs
            )
        )

        var keys by mutableStateOf(campfireAcknowledged)
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero,
                        characters = listOf(hero),
                        followedGuilds = listOf(guild),
                        selectedManualGuildKey = guildKey,
                        acknowledgedArrivalKeys = keys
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
                    onAcknowledgeGuildHallEvent = { k -> keys += k },
                    isOfflineOverride = false,
                    nowMs = baseNowMs
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("bookmark:true|levelUpCelebrations:1"))
        assertTrue(GuildHallSceneResolver.guildHallLevelUpSeenKey(event) in keys)
    }

    @Test
    fun repeatVisitAndIdenticalSync_doNotReplayAndKeepBookmarkFromCachedData() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 52, WowClass.PRIEST, rankId = 1, avgIlvl = 48),
            member("Korga", 60, WowClass.WARRIOR, rankId = 2, avgIlvl = 64)
        )
        val milestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 52 (+1)",
            detail = "Up from Lv 51 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 60 * 60_000L
        )
        val initialGuild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 60 * 60_000L,
            milestones = listOf(milestone)
        )
        // Sync identical data again — should keep original milestone timestamp and emit zero new celebrations
        val syncedIdenticalGuild = GuildLedger.recordSync(
            existing = initialGuild,
            incoming = initialGuild.latest!!.copy(observedAtEpochMs = baseNowMs)
        )
        val event = GuildLedger.latestGuildmateLevelUp(syncedIdenticalGuild, baseNowMs, "Drug")!!
        val seenKey = GuildHallSceneResolver.guildHallLevelUpSeenKey(event)
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )

        var showGuild by mutableStateOf(value = true)
        var ackKeys by mutableStateOf(setOf(seenKey))
        var ackCount = 0

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                if (showGuild) {
                    GuildScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            followedGuilds = listOf(syncedIdenticalGuild),
                            selectedManualGuildKey = guildKey,
                            acknowledgedArrivalKeys = ackKeys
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
                        onAcknowledgeGuildHallEvent = { k ->
                            ackCount += 1
                            ackKeys += k
                        },
                        isOfflineOverride = true, // verify cached bookmark works offline
                        nowMs = baseNowMs
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(stateDescriptionContains("settled"))
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("bookmark:true|levelUpCelebrations:0"))
        assertEquals(0, ackCount)

        // Close and reopen the Guild tab — still no replay, bookmark persists from cached data
        composeRule.runOnIdle { showGuild = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { showGuild = true }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(stateDescriptionContains("settled"))
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("bookmark:true|levelUpCelebrations:0"))
        assertEquals(0, ackCount)
    }

    @Test
    fun olderHistoryLevelUp_suppliesBookmarkWithoutRetrospectiveCelebration() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 52, WowClass.PRIEST, rankId = 1, avgIlvl = 48)
        )
        // 3 days old: outside 24h celebration window, still inside 7-day stored history
        val olderMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 52 (+1)",
            detail = "Up from Lv 51 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 3L * 24L * 60L * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 4 * 60 * 60_000L,
            milestones = listOf(olderMilestone)
        )

        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug",
            acknowledgedArrivalKeys = emptySet() // first launch after updating
        )
        assertTrue(state.hasLedgerBookmark)
        assertFalse(state.isFreshLevelUpForCelebration)
        assertFalse(state.hasPendingLevelUpCelebration)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(sceneState = state)
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(stateDescriptionContains("settled"))
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("bookmark:true|levelUpCelebrations:0"))
    }

    @Test
    fun freshLevelUp_underReducedMotion_showsFinishedBookmarkImmediatelyWithoutCelebrationAnimation() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 55, WowClass.PRIEST, rankId = 1, avgIlvl = 51),
            member("Korga", 60, WowClass.WARRIOR, rankId = 2, avgIlvl = 64)
        )
        val freshMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 55 (+1)",
            detail = "Up from Lv 54 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 54,
            toLevel = 55,
            detectedAtMillis = baseNowMs - 20 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 20 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val hero = ForeverCharacter(
            id = "drug_id",
            name = "Drug",
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN,
            spec = "Enhancement",
            level = 54,
            averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val markedKeys = mutableListOf<String>()

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                MaruTheme(darkTheme = true) {
                    GuildScreen(
                        uiState = MaruUiState(
                            activeCharacter = hero,
                            characters = listOf(hero),
                            followedGuilds = listOf(guild),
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
                        onAcknowledgeGuildHallEvent = { markedKeys += it },
                        isOfflineOverride = false,
                        nowMs = baseNowMs
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(stateDescriptionContains("settled"))
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reducedMotion:true|ambientActive:false|bookmark:true|levelUpCelebrations:0"))
        assertEquals(1, markedKeys.size)
    }

    @Test
    fun allFourShibasReactDistinctlyOnTap_withFixedBoundsAndNoQueuing() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63),
            member("Pip", 50, WowClass.HUNTER, rankId = 3, avgIlvl = 45)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(sceneState = state, reducedMotion = false)
                }
            }
            composeRule.mainClock.advanceTimeByFrame()

            // 1. Orange map-reader (slot 0): looks up & turns near ear cleanly, keeps bounds/paws fixed, never queues
            val mapRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            repeat(4) {
                composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true).performClick()
                composeRule.mainClock.advanceTimeBy(40L)
            }
            composeRule.mainClock.advanceTimeBy(160L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:peak"))
            val mapTapBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Map-reader bottom must stay fixed on tap", mapRestBounds.bottom.value, mapTapBounds.bottom.value, 0.01f)
            assertEquals("Map-reader top must stay fixed on tap", mapRestBounds.top.value, mapTapBounds.top.value, 0.01f)
            assertEquals("Map-reader left must stay fixed on tap", mapRestBounds.left.value, mapTapBounds.left.value, 0.01f)
            // After the single replaced hold duration finishes (~380ms from last tap), it settles cleanly without queuing
            composeRule.mainClock.advanceTimeBy(260L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:rest"))

            // 2. Black-and-tan bench dog (slot 1): gives one short tail wag, keeps seated body & bench fixed, never queues
            val benchRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_1", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            repeat(4) {
                composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).performClick()
                composeRule.mainClock.advanceTimeBy(40L)
            }
            composeRule.mainClock.advanceTimeBy(140L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:peak"))
            val benchTapBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_1", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Bench dog bottom must stay fixed on tap", benchRestBounds.bottom.value, benchTapBounds.bottom.value, 0.01f)
            assertEquals("Bench dog top must stay fixed on tap", benchRestBounds.top.value, benchTapBounds.top.value, 0.01f)
            composeRule.mainClock.advanceTimeBy(240L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:rest"))

            // 3. White scribe (slot 2): paw visibly initiates Stroke 1 while quill/ink animate & face/body stay steady
            val scribeRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val scribePawRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2_paw", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            repeat(3) {
                composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).performClick()
                composeRule.mainClock.advanceTimeBy(30L)
            }
            composeRule.mainClock.advanceTimeBy(180L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:peak|writing:true"))
            val scribeWritingBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val scribePawWritingBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2_paw", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Scribe face/body must stay steady while writing", scribeRestBounds.top.value, scribeWritingBounds.top.value, 0.01f)
            assertEquals("Scribe base must stay steady while writing", scribeRestBounds.bottom.value, scribeWritingBounds.bottom.value, 0.01f)
            assertEquals("Scribe foreground paw layer must stay pixel-aligned", scribePawRestBounds.top.value, scribePawWritingBounds.top.value, 0.01f)
            assertEquals("Scribe foreground paw layer must stay pixel-aligned", scribePawRestBounds.left.value, scribePawWritingBounds.left.value, 0.01f)
            composeRule.mainClock.advanceTimeBy(900L)
            composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:rest|writing:false"))

            // 4. Sleeping hearth dog keeps its gentle ear-flick animation and repeated taps never queue
            val hearthRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_hearth", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            repeat(5) {
                composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).performClick()
                composeRule.mainClock.advanceTimeBy(30L)
            }
            composeRule.mainClock.advanceTimeBy(150L)
            composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:peak|embers:true"))
            val hearthPeakBounds = composeRule.onNodeWithTag("guild_hall_sprite_hearth", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Hearth dog contact point must stay fixed at ear flick", hearthRestBounds.bottom.value, hearthPeakBounds.bottom.value, 0.01f)
            assertEquals("Hearth dog left must stay fixed at ear flick", hearthRestBounds.left.value, hearthPeakBounds.left.value, 0.01f)

            composeRule.mainClock.advanceTimeBy(290L)
            composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true)
                .assert(stateDescriptionContains("pose:rest|embers:false"))
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun levelUpActivity_artworkBadgeShowsDistinctHallAmbienceNotDuplicateNews() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Gloria Lewiz", 45, WowClass.HUNTER, rankId = 1, avgIlvl = 42)
        )
        val guild = guildRecord(
            roster,
            lastCheckedMs = baseNowMs - 3 * 60_000L,
            milestones = listOf(
                GuildMilestone(
                    kind = GuildMilestoneKind.LEVEL_UP,
                    headline = "Gloria Lewiz reached Lv 45 (+1)",
                    detail = "Up from Lv 44 · Hunter",
                    characterSlug = "gloria-lewiz",
                    memberName = "Gloria Lewiz",
                    fromLevel = 44,
                    toLevel = 45,
                    detectedAtMillis = baseNowMs - 5 * 60_000L
                )
            )
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            timeZone = TimeZone.getTimeZone("UTC")
        )
        assertEquals(GuildHallActivityState.ACTIVE, state.activityState)
        assertEquals(GuildHallActivityReason.LEVEL_UP, state.activityReason)
        assertFalse(
            "Artwork status badge must not duplicate the level-up row text",
            state.statusCaption.contains("level-up", ignoreCase = true)
        )
        assertTrue(
            "Artwork status badge should show distinct hall ambience",
            state.statusCaption == "Active Hall · ${state.timeAmbience.label}"
        )
    }

    @Test
    fun guildHallScene_pausesAmbientAnimationWhenOffScreen() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        var visible by mutableStateOf(true)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    reducedMotion = false,
                    isSceneVisible = visible
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:true"))

        composeRule.runOnIdle { visible = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:false"))
    }

    @Test
    fun shibaTapTransform_preservesUniformProportionsAndGroundedBaseAcrossEntireCurve() {
        val testProgressSteps = listOf(0.0f, 0.15f, 0.35f, 0.5f, 0.72f, 0.88f, 1.0f)
        val peakFlags = listOf(false, true)
        val reducedMotionFlags = listOf(false, true)

        for (progress in testProgressSteps) {
            for (isPeak in peakFlags) {
                for (isReduced in reducedMotionFlags) {
                    val transform = resolveGuildHallShibaTapTransform(
                        pulseProgress = progress,
                        isPeakPose = isPeak,
                        reducedMotion = isReduced
                    )

                    // 1. Proportions must remain strictly uniform (scaleX == scaleY == 1.0f) with zero snout/head distortion
                    assertTrue(
                        "Expected uniform scale at progress=$progress, peak=$isPeak, reduced=$isReduced",
                        transform.isUniformScale
                    )
                    assertEquals(
                        "scaleX and scaleY must match exactly to prevent snout warping",
                        transform.scaleX,
                        transform.scaleY,
                        0.0001f
                    )
                    assertEquals("scaleX must remain strictly 1.0f (no expansion or compression)", 1.0f, transform.scaleX, 0.0001f)
                    assertEquals("scaleY must remain strictly 1.0f (no expansion or compression)", 1.0f, transform.scaleY, 0.0001f)

                    // 2. Base/paws must remain grounded (pivotY = 1.0f, pivotX = 0.5f)
                    assertTrue(
                        "Expected grounded paws anchor at progress=$progress, peak=$isPeak, reduced=$isReduced",
                        transform.isGroundedAtPaws
                    )
                    assertEquals(0.5f, transform.pivotX, 0.0001f)
                    assertEquals(1.0f, transform.pivotY, 0.0001f)

                    // 3. Zero shear or rotation distortion across the entire curve
                    assertEquals(0f, transform.rotationZ, 0.0001f)
                    assertEquals(0f, transform.shearX, 0.0001f)
                    assertEquals(0f, transform.shearY, 0.0001f)
                    assertTrue(transform.isUndistorted)
                    assertTrue("Base transform must remain strictly fixed across all frames", transform.isFixedBase)
                }
            }
        }
    }

    @Test
    fun allStations_keepBaseTransformAndBoundsFixedOnTap() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63),
            member("Pip", 50, WowClass.HUNTER, rankId = 3, avgIlvl = 45)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(sceneState = state, reducedMotion = false)
                }
            }
            composeRule.mainClock.advanceTimeByFrame()

            // Station 1: Bench Dog (Slot 1)
            val benchRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_1", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).performClick()
            composeRule.mainClock.advanceTimeBy(180L)
            val benchPeakBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_1", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Bench dog paws/base must not move", benchRestBounds.bottom.value, benchPeakBounds.bottom.value, 0.01f)
            assertEquals("Bench dog left must not move", benchRestBounds.left.value, benchPeakBounds.left.value, 0.01f)
            composeRule.mainClock.advanceTimeBy(300L)

            // Station 2: Scribe (Slot 2)
            val scribeRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).performClick()
            composeRule.mainClock.advanceTimeBy(180L)
            val scribePeakBounds = composeRule.onNodeWithTag("guild_hall_sprite_slot_2", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Scribe base must not move", scribeRestBounds.bottom.value, scribePeakBounds.bottom.value, 0.01f)
            assertEquals("Scribe left must not move", scribeRestBounds.left.value, scribePeakBounds.left.value, 0.01f)
            composeRule.mainClock.advanceTimeBy(300L)

            // Station 3: Curled Hearth Dog
            val hearthRestBounds = composeRule.onNodeWithTag("guild_hall_sprite_hearth", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).performClick()
            composeRule.mainClock.advanceTimeBy(150L)
            val hearthFlickBounds = composeRule.onNodeWithTag("guild_hall_sprite_hearth", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Hearth dog body/rug base must not move", hearthRestBounds.bottom.value, hearthFlickBounds.bottom.value, 0.01f)
            assertEquals("Hearth dog left must not move", hearthRestBounds.left.value, hearthFlickBounds.left.value, 0.01f)
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun guildHallTap_respectsLocalMotionDurationScaleAndAndroidAnimatorSetting() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63),
            member("Pip", 50, WowClass.HUNTER, rankId = 3, avgIlvl = 45)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        // Verify LocalMotionDurationScale <= 0f suppresses animations and enters reduced motion mode
        composeRule.setContent {
            CompositionLocalProvider(LocalMotionDurationScale provides 0f) {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(sceneState = state)
                }
            }
        }
        composeRule.waitForIdle()

        // Card reflects reduced motion and paused ambient animation
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reducedMotion:true|ambientActive:false"))

        // Tap each of the Shiba stations in reduced-motion mode — all reactions fire reliably without distortion
        composeRule.onNodeWithTag("guild_hall_crew_shiba_0", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true)
            .assert(stateDescriptionContains("reacted"))
            .assert(stateDescriptionContains("embers:false"))
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:4"))

        // Verify Android system animator duration scale detection
        val context = composeRule.activity
        try {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
            assertTrue("Expected system animator disabled when ANIMATOR_DURATION_SCALE is 0f", isAnimatorDurationScaleDisabled(context))

            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            assertFalse("Expected system animator enabled when ANIMATOR_DURATION_SCALE is 1f", isAnimatorDurationScaleDisabled(context))
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun returningFromAndroidSettings_updatesReducedMotionOnResume() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        val context = composeRule.activity
        try {
            // 1. Initial launch with animations enabled
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

            composeRule.setContent {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(sceneState = state)
                }
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("guild_hall_scene_card")
                .assert(diagnosticsContains("reducedMotion:false|ambientActive:true"))

            // 2. User backgrounded Maru, went to Android Settings -> Developer Options -> turned animation off
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

            // 3. User backgrounds Maru (ON_PAUSE) and returns from Settings (ON_RESUME)
            composeRule.runOnIdle {
                val lifecycleRegistry = composeRule.activity.lifecycle as? LifecycleRegistry
                lifecycleRegistry?.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                lifecycleRegistry?.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
            }
            composeRule.waitForIdle()

            // 4. Scene card immediately picks up reduced motion and freezes ambient animations
            composeRule.onNodeWithTag("guild_hall_scene_card")
                .assert(diagnosticsContains("reducedMotion:true|ambientActive:false"))
        } finally {
            Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
    }

    @Test
    fun foregroundGuildDrawables_haveTransparentAlphaAndQuietHallRendersWithoutTintBoxes() {
        val context = composeRule.activity
        val drawables = listOf(
            "guild_hall_war_table" to R.drawable.guild_hall_war_table,
            "guild_shiba_map_study" to R.drawable.guild_shiba_map_study,
            "guild_shiba_map_study_peak" to R.drawable.guild_shiba_map_study_peak,
            "guild_shiba_bench_tending" to R.drawable.guild_shiba_bench_tending,
            "guild_shiba_bench_tending_peak" to R.drawable.guild_shiba_bench_tending_peak,
            "guild_shiba_lantern_scribe" to R.drawable.guild_shiba_lantern_scribe,
            "guild_shiba_lantern_scribe_peak" to R.drawable.guild_shiba_lantern_scribe_peak,
            "guild_shiba_lantern_scribe_paw_rest" to R.drawable.guild_shiba_lantern_scribe_paw_rest,
            "guild_shiba_lantern_scribe_paw_peak" to R.drawable.guild_shiba_lantern_scribe_paw_peak,
            "guild_shiba_hearth_curled" to R.drawable.guild_shiba_hearth_curled,
            "guild_shiba_hearth_curled_peak" to R.drawable.guild_shiba_hearth_curled_peak,
        )
        val opts = android.graphics.BitmapFactory.Options().apply { inScaled = false }
        drawables.forEach { (name, resId) ->
            val bmp = android.graphics.BitmapFactory.decodeResource(context.resources, resId, opts)
            assertNotNull("Failed to decode $name", bmp)
            val w = bmp!!.width
            val h = bmp.height
            assertTrue("$name must have an alpha channel", bmp.hasAlpha())
            val cornerAlphas = listOf(
                android.graphics.Color.alpha(bmp.getPixel(0, 0)),
                android.graphics.Color.alpha(bmp.getPixel(w - 1, 0)),
                android.graphics.Color.alpha(bmp.getPixel(0, h - 1)),
                android.graphics.Color.alpha(bmp.getPixel(w - 1, h - 1)),
            )
            assertEquals("$name corner pixels must have alpha == 0", listOf(0, 0, 0, 0), cornerAlphas)
        }

        // Render Quiet Hall and confirm Modulate tinting leaves transparent areas dark (no #D6CCC0 / #CFC5B8 boxes)
        val roster = listOf(
            member("Drug", 56, WowClass.SHAMAN, rankId = 1),
            member("Gloria", 45, WowClass.HUNTER, rankId = 2),
            member("Wita", 20, WowClass.PRIEST, rankId = 3),
            member("Tor", 18, WowClass.MAGE, rankId = 4),
        )
        val quietState = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - (2 * 60 * 60_000L)),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
        )
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(sceneState = quietState, reducedMotion = true)
            }
        }
        composeRule.waitForIdle()

        val bounds = composeRule.onNodeWithTag("guild_hall_artwork_container", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val decor = composeRule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(
            decor.width.coerceAtLeast(1),
            decor.height.coerceAtLeast(1),
            android.graphics.Bitmap.Config.ARGB_8888,
        )
        val canvas = android.graphics.Canvas(bitmap)
        composeRule.runOnUiThread {
            decor.draw(canvas)
        }
        val density = composeRule.density.density
        val leftPx = bounds.left.value * density
        val topPx = bounds.top.value * density
        val widthPx = (bounds.right.value - bounds.left.value) * density
        val heightPx = (bounds.bottom.value - bounds.top.value) * density

        fun pixelLuma(fx: Float, fy: Float): Int {
            val px = (leftPx + widthPx * fx).toInt().coerceIn(0, bitmap.width - 1)
            val py = (topPx + heightPx * fy).toInt().coerceIn(0, bitmap.height - 1)
            val argb = bitmap.getPixel(px, py)
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            return (r + g + b) / 3
        }

        // Sample points inside sprite bounding boxes that must stay transparent over the dark tavern room
        val samplePoints = listOf(
            "bench_topLeft" to (0.14f to 0.56f),
            "map_topLeft" to (0.56f to 0.39f),
            "scribe_paw_box" to (0.92f to 0.54f),
        )
        samplePoints.forEach { (label, coords) ->
            val luma = pixelLuma(coords.first, coords.second)
            assertTrue(
                "Expected dark tavern background at $label (not opaque grey tint box), got luma=$luma",
                luma < 90,
            )
        }
    }
}
