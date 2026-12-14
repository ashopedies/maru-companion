package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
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
import com.example.data.FollowedGuildRecord
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallTimeAmbience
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
import com.example.ui.components.LocalReducedMotion
import com.example.ui.screens.GuildScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private fun member(
        name: String,
        level: Int,
        wowClass: WowClass?,
        rankId: Int = 3,
        avgIlvl: Int? = null,
        lastSeenMs: Long? = null,
        armoryUrl: String? = "https://worldofwarcraft.blizzard.com/en-gb/character/eu/forever/${name.lowercase()}"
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
        lastCheckedMs: Long = baseNowMs - 2 * 60 * 60_000L, // 2h ago -> Quiet by default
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
            .assert(stateDescriptionContains("reactions:1|target:anchor_0"))

        composeRule.onNodeWithTag("guild_hall_crew_shiba_1", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(stateDescriptionContains("reactions:2|target:anchor_1"))

        composeRule.onNodeWithTag("guild_hall_crew_shiba_2", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_hearth_shiba_0", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_hearth_hotspot", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_lantern_hotspot", useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(stateDescriptionContains("reactions:8|target:scene"))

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
            .assert(stateDescriptionContains("reducedMotion:true"))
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
            .assert(stateDescriptionContains("reactions:1|target:anchor_0|reducedMotion:true"))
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
}
