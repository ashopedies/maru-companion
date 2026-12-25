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
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.ActiveGuildSelection
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.FollowedGuildRecord
import com.example.data.GuildAnchorPropTier
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallActivityReason
import com.example.data.GuildHallActivityState
import com.example.data.GuildHallMood
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallTimeAmbience
import com.example.data.GuildLedger
import com.example.data.GuildMilestone
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanningRole
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildShibaCoat
import com.example.data.GuildShibaPosture
import com.example.data.GuildSixtyMilestoneTier
import com.example.data.GuildSnapshot
import com.example.data.ResolvedGuildMember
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
import com.example.ui.components.GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME
import com.example.ui.components.GUILD_HALL_EVENT_AWAKE_STATUS_CAPTION
import com.example.ui.components.GUILD_HALL_IDLE_DRAWABLE_NAME
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.components.GuildHallSemantics
import com.example.ui.components.HearthAmbientStyle
import com.example.ui.components.LocalMotionDurationScale
import com.example.ui.components.LocalReducedMotion
import com.example.ui.components.isAnimatorDurationScaleDisabled
import com.example.ui.components.resolveGuildHallSceneDrawableRes
import com.example.ui.components.resolveHearthAmbientParticles
import com.example.ui.components.resolveOptionalGuildPropDrawableRes
import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.runBlocking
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

        // Simplified cohesive scene artwork + HearthAmbientOverlay stack is present
        composeRule.onNodeWithTag("guild_hall_scene_artwork", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_ambient_overlay", useUnmergedTree = true).assertIsDisplayed()

        // Scene artwork container is generous and readable (>= 150.dp tall)
        val artBounds = composeRule.onNodeWithTag("guild_hall_artwork_container").getUnclippedBoundsInRoot()
        val artHeightDp = artBounds.bottom.value - artBounds.top.value
        assertTrue("Expected spacious scene >= 150dp, got ${artHeightDp}dp", artHeightDp >= 150f)

        composeRule.onNodeWithTag("guild_hall_sixty_tier_badge").assertTextContains("Raid Core · 5 Lv 60")
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").assertIsDisplayed()

        // Tapping anchor plaques or the scene surface triggers ONLY calm in-scene reactions
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:1|target:anchor_0"))

        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:2|target:anchor_1"))

        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:4|target:scene"))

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
            .assert(diagnosticsContains("reducedMotion:true|ambientActive:false"))
        composeRule.onNodeWithTag("guild_hall_state_quiet", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_scene_artwork", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_ambient_overlay", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
            .assertTextContains("Quiet Hall", substring = true)
        composeRule.onAllNodesWithTag("guild_hall_sixty_tier_badge").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").assertIsDisplayed()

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
        // Strictly capped at 3 featured anchor plaques even when roster triples
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").assertIsDisplayed()
        composeRule.onAllNodesWithTag("guild_hall_anchor_slot_3").assertCountEquals(0)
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
        // Slot 2 is absent in this 2-member guild, yet the ledger acknowledgement & bookmark still appear
        composeRule.onAllNodesWithTag("guild_hall_anchor_slot_2").assertCountEquals(0)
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
    fun guildHallScene_plaqueAndSurfaceTapsHighlightWithoutShiftingArtworkOrQueuing() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63)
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

            val restBounds = composeRule.onNodeWithTag("guild_hall_scene_artwork", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()

            // Rapidly tap anchor plaque 0: highlights cleanly, artwork stays completely grounded, and never queues
            repeat(4) {
                composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
                composeRule.mainClock.advanceTimeBy(40L)
            }
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.onNodeWithTag("guild_hall_anchor_slot_0")
                .assert(stateDescriptionContains("highlighted"))
            val tapBounds = composeRule.onNodeWithTag("guild_hall_scene_artwork", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals("Guild Hall artwork top must stay fixed on tap", restBounds.top.value, tapBounds.top.value, 0.01f)
            assertEquals("Guild Hall artwork bottom must stay fixed on tap", restBounds.bottom.value, tapBounds.bottom.value, 0.01f)
            assertEquals("Guild Hall artwork left must stay fixed on tap", restBounds.left.value, tapBounds.left.value, 0.01f)

            // After the single replaced ~380ms hold completes, plaque settles back to steady without queuing
            composeRule.mainClock.advanceTimeBy(320L)
            composeRule.onNodeWithTag("guild_hall_anchor_slot_0")
                .assert(stateDescriptionContains("steady"))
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
    fun guildHallScene_mapsIdleAndEventAwakeMoodsToUnifiedDrawables() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64)
        )
        val activeState = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 2 * 60_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        val quietState = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 18 * 3_600_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        val emptyState = GuildHallSceneResolver.resolve(
            guild = null,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        // Explicit Guild Hall drawable keys are separate from Campfire drawables
        assertEquals("guild_hall_idle", GUILD_HALL_IDLE_DRAWABLE_NAME)
        assertEquals("guild_hall_event_awake", GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME)

        val campfireDrawables = setOf(
            R.drawable.img_maru_campfire_hearth_bg,
            R.drawable.img_maru_campfire_quiet_sleep,
            R.drawable.img_maru_campfire_quiet_peek
        )
        assertEquals(R.drawable.guild_hall_idle, resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.IDLE))
        assertEquals(R.drawable.guild_hall_event_awake, resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.EVENT_AWAKE))
        assertEquals(R.drawable.guild_hall_idle, resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.IDLE))
        assertEquals(R.drawable.guild_hall_event_awake, resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.EVENT_AWAKE))
        assertEquals(R.drawable.guild_hall_idle, resolveGuildHallSceneDrawableRes(emptyState))
        assertFalse(resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.IDLE) in campfireDrawables)
        assertFalse(resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.EVENT_AWAKE) in campfireDrawables)

        // Fallback safety when neither custom frame is present: both moods lock to the same base drawable
        val missingResolver: (String) -> Int = { 0 }
        assertEquals(R.drawable.img_maru_guild_hall_active, resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.IDLE, missingResolver))
        assertEquals(R.drawable.img_maru_guild_hall_active, resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.EVENT_AWAKE, missingResolver))
        assertEquals(R.drawable.img_maru_guild_hall_quiet, resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.IDLE, missingResolver))
        assertEquals(R.drawable.img_maru_guild_hall_quiet, resolveGuildHallSceneDrawableRes(quietState, GuildHallMood.EVENT_AWAKE, missingResolver))

        // When only guild_hall_idle is present, EVENT_AWAKE stays locked to guild_hall_idle (subtle glow shift only)
        val idleOnlyResolver: (String) -> Int = { name ->
            if (name == "guild_hall_idle") R.drawable.guild_hall_idle else 0
        }
        assertEquals(
            R.drawable.guild_hall_idle,
            resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.IDLE, idleOnlyResolver)
        )
        assertEquals(
            R.drawable.guild_hall_idle,
            resolveGuildHallSceneDrawableRes(activeState, GuildHallMood.EVENT_AWAKE, idleOnlyResolver)
        )

        // Verify both 4-Shiba Guild Hall drawables resolve by resource name and decode at matching 16:9 dimensions
        val context = composeRule.activity
        assertEquals(
            R.drawable.guild_hall_idle,
            context.resources.getIdentifier(GUILD_HALL_IDLE_DRAWABLE_NAME, "drawable", context.packageName)
        )
        assertEquals(
            R.drawable.guild_hall_event_awake,
            context.resources.getIdentifier(GUILD_HALL_EVENT_AWAKE_DRAWABLE_NAME, "drawable", context.packageName)
        )
        val opts = android.graphics.BitmapFactory.Options().apply { inScaled = false }
        val idleBmp = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.guild_hall_idle, opts)
        val awakeBmp = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.guild_hall_event_awake, opts)
        assertNotNull("Failed to decode guild_hall_idle", idleBmp)
        assertNotNull("Failed to decode guild_hall_event_awake", awakeBmp)
        assertTrue("guild_hall_idle should have positive dimensions", idleBmp!!.width > 0 && idleBmp.height > 0)
        assertEquals("IDLE and EVENT_AWAKE frames must share exact width for seamless Crossfade", idleBmp.width, awakeBmp!!.width)
        assertEquals("IDLE and EVENT_AWAKE frames must share exact height for seamless Crossfade", idleBmp.height, awakeBmp.height)
    }

    @Test
    fun guildHallScene_usesUnifiedSceneWithoutCutoutsOrFloatingHotspotsAndWakesOnBackgroundTap() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Drug", 54, WowClass.SHAMAN, rankId = 2, avgIlvl = 52),
            member("Vex", 60, WowClass.ROGUE, rankId = 3, avgIlvl = 62)
        )
        val quietState = GuildHallSceneResolver.resolve(
            guild = guildRecord(roster, lastCheckedMs = baseNowMs - 18 * 3_600_000L),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )

        composeRule.mainClock.autoAdvance = false
        try {
            composeRule.setContent {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(sceneState = quietState, reducedMotion = false)
                }
            }
            composeRule.mainClock.advanceTimeByFrame()

            // No cutout sprites, per-dog clickable hitboxes, or floating hotspot circles obstruct the painting
            composeRule.onAllNodesWithTag("guild_hall_war_table", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_scene_hearth_shiba", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_scene_member_0", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_scene_member_1", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_scene_member_2", useUnmergedTree = true).assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_achievement_props_overlay", useUnmergedTree = true).assertCountEquals(0)
            GuildHallAchievementId.entries.forEach { id ->
                composeRule.onAllNodesWithTag("guild_hall_prop_${id.name.lowercase()}", useUnmergedTree = true)
                    .assertCountEquals(0)
            }

            // Starts calmly in IDLE with quiet status pill
            composeRule.onNodeWithTag("guild_hall_mood_idle", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
                .assertTextContains("Quiet Hall", substring = true)
            composeRule.onNodeWithTag("guild_hall_scene_card")
                .assert(diagnosticsContains("mood:idle"))

            // Tapping the background scene transitions smoothly to EVENT_AWAKE for ~2s with a clear pill cue, then settles to IDLE
            composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()
            composeRule.mainClock.advanceTimeBy(120L)
            composeRule.onNodeWithTag("guild_hall_mood_event_awake", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
                .assertTextContains(GUILD_HALL_EVENT_AWAKE_STATUS_CAPTION)
            composeRule.onNodeWithTag("guild_hall_scene_card")
                .assert(diagnosticsContains("reactions:1|target:scene"))
                .assert(diagnosticsContains("mood:event_awake"))

            composeRule.mainClock.advanceTimeBy(2_050L)
            composeRule.onNodeWithTag("guild_hall_mood_idle", useUnmergedTree = true).assertIsDisplayed()
            composeRule.onNodeWithTag("guild_hall_status_text", useUnmergedTree = true)
                .assertTextContains("Quiet Hall", substring = true)
            composeRule.onNodeWithTag("guild_hall_scene_card")
                .assert(diagnosticsContains("mood:idle"))
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test
    fun guildHallScene_trophyPillShowsUnlockedCountAndOpensAchievementsBreakdownSheet() {
        val drug = member("Drug", 56, WowClass.SHAMAN, rankId = 0, avgIlvl = 54)
        val gloria = member("Gloria", 45, WowClass.HUNTER, rankId = 1, avgIlvl = 44)
        val wita = member("Wita", 20, WowClass.PRIEST, rankId = 2, avgIlvl = 22)
        val tusk = member("Tusk", 18, WowClass.WARRIOR, rankId = 3, avgIlvl = 18)
        val bramble = member("Bramble", 12, WowClass.DRUID, rankId = 4, avgIlvl = 12)
        val resolvedMembers = listOf(
            ResolvedGuildMember(
                member = drug,
                memberKey = "eu:drug",
                isOwnActiveCharacter = true,
                hasProfileData = true,
                verifiedSpec = "Enhancement",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.TANK,
                planningNote = null,
                professions = listOf(
                    ArmoryProfessionSnapshot("Alchemy", 300, 300, isPrimary = true),
                    ArmoryProfessionSnapshot("Herbalism", 300, 300, isPrimary = true)
                ),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = gloria,
                memberKey = "eu:gloria",
                isOwnActiveCharacter = false,
                hasProfileData = true,
                verifiedSpec = "Beast Mastery",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.DAMAGE,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Skinning", 240, 300, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = wita,
                memberKey = "eu:wita",
                isOwnActiveCharacter = false,
                hasProfileData = true,
                verifiedSpec = "Holy",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.HEALER,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Tailoring", 125, 150, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = tusk,
                memberKey = "eu:tusk",
                isOwnActiveCharacter = false,
                hasProfileData = true,
                verifiedSpec = "Arms",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.TANK,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Mining", 75, 150, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = bramble,
                memberKey = "eu:bramble",
                isOwnActiveCharacter = false,
                hasProfileData = false,
                verifiedSpec = null,
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = null,
                planningNote = null,
                professions = emptyList(),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = null,
                lastObservedChangeMs = null
            )
        )
        val levelUpMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Gloria reached Lv 45 (+1)",
            detail = "Up from Lv 44 · Hunter",
            characterSlug = "gloria",
            memberName = "Gloria",
            fromLevel = 44,
            toLevel = 45,
            detectedAtMillis = baseNowMs - 3 * 24 * 60 * 60_000L
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(
                members = listOf(drug, gloria, wita, tusk, bramble),
                lastCheckedMs = baseNowMs - 5 * 60_000L,
                milestones = listOf(levelUpMilestone)
            ),
            resolvedMembers = resolvedMembers,
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )

        // All 12 guild milestones resolve with 5 unlocked (incl. Core at Lv 20) + 7 locked
        assertEquals(GuildHallAchievementId.entries.size, state.achievements.size)
        assertEquals(12, state.achievements.size)
        assertEquals(5, state.unlockedAchievementCount)
        val byId = state.achievements.associateBy { it.id }

        assertTrue(byId.getValue(GuildHallAchievementId.FIRST_LEDGER_SYNC).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.FOUNDING_PACK).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.MASTER_CRAFTER).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.FIRST_MILESTONE).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.CORE_LEVEL_20).isUnlocked)
        assertEquals("3 / 3 at Lv 20+", byId.getValue(GuildHallAchievementId.CORE_LEVEL_20).progressLabel)

        val core40 = byId.getValue(GuildHallAchievementId.CORE_LEVEL_40)
        assertFalse(core40.isUnlocked)
        assertEquals("2 / 3 at Lv 40+", core40.progressLabel)
        assertEquals("Drug Lv 56 · Gloria Lv 45 · Wita Lv 20", core40.progressDetail)

        val trailblazer = byId.getValue(GuildHallAchievementId.LEVEL_60_TRAILBLAZER)
        assertFalse(trailblazer.isUnlocked)
        assertEquals("Top Lv 56 / 60", trailblazer.progressLabel)
        assertEquals("Closest: Drug (Lv 56 / 60)", trailblazer.progressDetail)

        val core60 = byId.getValue(GuildHallAchievementId.CORE_LEVEL_60)
        assertFalse(core60.isUnlocked)
        assertEquals("0 / 3 at Lv 60+", core60.progressLabel)

        val fullRoster = byId.getValue(GuildHallAchievementId.FULL_ROSTER_SYNCED)
        assertFalse(fullRoster.isUnlocked)
        assertEquals("4 / 5 profiles synced", fullRoster.progressLabel)
        assertEquals("Pending professions: Bramble", fullRoster.progressDetail)

        val century = byId.getValue(GuildHallAchievementId.GUILD_CENTURY)
        assertFalse(century.isUnlocked)
        assertEquals("121 / 150 combined levels", century.progressLabel)
        assertEquals("Drug 56 + Gloria 45 + Wita 20", century.progressDetail)

        val coffers = byId.getValue(GuildHallAchievementId.HEALTHY_COFFERS)
        assertFalse(coffers.isUnlocked)
        assertTrue(coffers.isFutureMilestone)
        assertEquals("Locked · Upcoming", coffers.statusLabel)

        val artisan = byId.getValue(GuildHallAchievementId.ARTISAN_GUILD)
        assertFalse(artisan.isUnlocked)
        assertEquals("2 / 9 primary at 300", artisan.progressLabel)
        assertEquals("At 300/300: Alchemy, Herbalism", artisan.progressDetail)

        // Every achievement carries a diegetic guild_prop_* asset name & bounded room anchor
        state.achievements.forEach { achievement ->
            assertTrue(
                "Expected guild_prop_* drawableName for ${achievement.id}",
                achievement.drawableName?.startsWith("guild_prop_") == true
            )
            assertTrue(achievement.anchorX in 0f..1f)
            assertTrue(achievement.anchorY in 0f..1f)
        }

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(sceneState = state, reducedMotion = true)
            }
        }
        composeRule.waitForIdle()

        // Zero floating circular hotspot badges or diegetic prop placeholders render when guild_prop_* drawables are absent
        composeRule.onAllNodesWithTag("guild_hall_achievement_props_overlay", useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_hall_diegetic_props_layer", useUnmergedTree = true).assertCountEquals(0)
        GuildHallAchievementId.entries.forEach { id ->
            composeRule.onAllNodesWithTag("guild_hall_prop_${id.name.lowercase()}", useUnmergedTree = true)
                .assertCountEquals(0)
            composeRule.onAllNodesWithTag("guild_hall_diegetic_prop_${id.name.lowercase()}", useUnmergedTree = true)
                .assertCountEquals(0)
        }

        // Single compact ledger pill shows unlocked/total count and opens the Guild Ledger sheet
        val ledgerPill = composeRule.onNodeWithTag("guild_hall_trophy_pill")
        ledgerPill.assertIsDisplayed()
        ledgerPill.assertTextContains("5/12")
        ledgerPill.assertContentDescriptionContains("Guild Ledger", substring = true)
        ledgerPill.performClick()
        composeRule.waitForIdle()

        // 1. Header & Snapshot
        composeRule.onNodeWithTag("guild_hall_achievements_sheet").assertIsDisplayed()
        composeRule.onNodeWithText("Guild Ledger").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_snapshot_card").assertIsDisplayed()
        composeRule.onNodeWithText("Iron Hearth").assertIsDisplayed()
        composeRule.onNodeWithText("EU · Horde · Normal · 5 members").assertIsDisplayed()
        composeRule.onNodeWithText("5 / 12 unlocked").assertIsDisplayed()
        composeRule.onAllNodesWithText("Unlocked").assertCountEquals(5)
        composeRule.onAllNodesWithText("Locked").assertCountEquals(6)
        composeRule.onAllNodesWithText("Locked · Upcoming").assertCountEquals(1)

        // 2. Unlocked Milestones (Chronicle)
        composeRule.onNodeWithTag("guild_ledger_chronicle_section")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Chronicle · Unlocked Milestones").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_achievement_row_master_crafter")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Master Crafter").assertIsDisplayed()
        composeRule.onNodeWithText("2 at 300/300").assertIsDisplayed()
        composeRule.onNodeWithText("led by Drug's Alchemy", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_core_level_20")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Core at Lv 20").assertIsDisplayed()
        composeRule.onNodeWithText("3 / 3 at Lv 20+").assertIsDisplayed()

        // 3. Upcoming Goals (Next Pages) with live progress bars & breakdowns
        composeRule.onNodeWithTag("guild_ledger_next_pages_section")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Next Pages · Upcoming Goals").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_achievement_row_core_level_40")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Core at Lv 40").assertIsDisplayed()
        composeRule.onNodeWithText("2 / 3 at Lv 40+").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_core_level_40").assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_level_60_trailblazer")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Top Lv 56 / 60").assertIsDisplayed()
        composeRule.onNodeWithText("Closest: Drug (Lv 56 / 60)").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_level_60_trailblazer").assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_core_level_60")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("0 / 3 at Lv 60+").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_core_level_60").assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_full_roster_synced")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("4 / 5 profiles synced").assertIsDisplayed()
        composeRule.onNodeWithText("Pending professions: Bramble").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_full_roster_synced").assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_guild_century")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("121 / 150 combined levels").assertIsDisplayed()
        composeRule.onNodeWithText("Drug 56 + Gloria 45 + Wita 20").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_guild_century").assertIsDisplayed()

        composeRule.onNodeWithTag("guild_hall_achievement_row_artisan_guild")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("At 300/300: Alchemy, Herbalism").assertIsDisplayed()
        composeRule.onNodeWithTag("guild_ledger_progress_artisan_guild").assertIsDisplayed()

        // 4. Recent Ledger Entries (living timeline of milestones, professions & syncs)
        composeRule.onNodeWithTag("guild_ledger_entries_section")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Recent Ledger Entries").assertIsDisplayed()
        composeRule.onNodeWithText("Gloria · 44 → 45")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Drug · Alchemy 300/300")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Guild ledger synced")
            .performScrollTo()
            .assertIsDisplayed()

        // Dismissing returns cleanly without triggering the background scene surface reaction
        composeRule.onNodeWithTag("guild_hall_achievements_sheet_close").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("guild_hall_achievements_sheet").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:0"))
    }

    @Test
    fun guildHallScene_highLevelProgressionAndOptInDiegeticPropsRenderOnlyWhenUnlockedAndPresent() {
        val korga = member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67)
        val wita = member("Wita", 56, WowClass.PRIEST, rankId = 1, avgIlvl = 58)
        val drug = member("Drug", 54, WowClass.SHAMAN, rankId = 2, avgIlvl = 52)
        val resolvedMembers = listOf(
            ResolvedGuildMember(
                member = korga,
                memberKey = "eu:korga",
                isOwnActiveCharacter = false,
                hasProfileData = true,
                verifiedSpec = "Protection",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.TANK,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Blacksmithing", 285, 300, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = wita,
                memberKey = "eu:wita",
                isOwnActiveCharacter = false,
                hasProfileData = true,
                verifiedSpec = "Holy",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.HEALER,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Alchemy", 300, 300, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            ),
            ResolvedGuildMember(
                member = drug,
                memberKey = "eu:drug",
                isOwnActiveCharacter = true,
                hasProfileData = true,
                verifiedSpec = "Enhancement",
                isSpecAmbiguous = false,
                specSplitLabel = null,
                inferredRole = GuildPlanningRole.DAMAGE,
                planningNote = null,
                professions = listOf(ArmoryProfessionSnapshot("Herbalism", 300, 300, isPrimary = true)),
                blizzardLastUpdatedIso = null,
                profileLastCheckedAtEpochMs = baseNowMs,
                lastObservedChangeMs = null
            )
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guildRecord(
                members = listOf(korga, wita, drug),
                lastCheckedMs = baseNowMs - 5 * 60_000L
            ),
            resolvedMembers = resolvedMembers,
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        val byId = state.achievements.associateBy { it.id }

        // Core at Lv 20, Core at Lv 40, Level 60 Trailblazer, Full Roster Synced, and Guild Century all unlock live
        assertTrue(byId.getValue(GuildHallAchievementId.CORE_LEVEL_20).isUnlocked)
        assertTrue(byId.getValue(GuildHallAchievementId.CORE_LEVEL_40).isUnlocked)
        assertEquals("3 / 3 at Lv 40+", byId.getValue(GuildHallAchievementId.CORE_LEVEL_40).progressLabel)
        assertTrue(byId.getValue(GuildHallAchievementId.LEVEL_60_TRAILBLAZER).isUnlocked)
        assertEquals("1 Lv 60", byId.getValue(GuildHallAchievementId.LEVEL_60_TRAILBLAZER).progressLabel)
        assertTrue(byId.getValue(GuildHallAchievementId.FULL_ROSTER_SYNCED).isUnlocked)
        assertEquals("3 / 3 profiles synced", byId.getValue(GuildHallAchievementId.FULL_ROSTER_SYNCED).progressLabel)
        assertTrue(byId.getValue(GuildHallAchievementId.GUILD_CENTURY).isUnlocked)
        assertEquals("170 / 150 combined levels", byId.getValue(GuildHallAchievementId.GUILD_CENTURY).progressLabel)

        // Core at Lv 60 remains locked at 1/3 until all 3 core members hit 60
        assertFalse(byId.getValue(GuildHallAchievementId.CORE_LEVEL_60).isUnlocked)
        assertEquals("1 / 3 at Lv 60+", byId.getValue(GuildHallAchievementId.CORE_LEVEL_60).progressLabel)

        // All-60 core unlocks Core at Lv 60 cleanly
        val allSixtyState = GuildHallSceneResolver.resolve(
            guild = guildRecord(
                members = listOf(
                    korga,
                    member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
                    member("Drug", 60, WowClass.SHAMAN, rankId = 2, avgIlvl = 63)
                ),
                lastCheckedMs = baseNowMs - 5 * 60_000L
            ),
            resolvedMembers = emptyList(),
            nowMs = baseNowMs
        )
        assertTrue(
            allSixtyState.achievements.first { it.id == GuildHallAchievementId.CORE_LEVEL_60 }.isUnlocked
        )

        // Helper returns 0 cleanly for null, blank, or missing drawables
        assertEquals(0, resolveOptionalGuildPropDrawableRes(null) { R.drawable.guild_hall_idle })
        assertEquals(0, resolveOptionalGuildPropDrawableRes("   ") { R.drawable.guild_hall_idle })
        assertEquals(0, resolveOptionalGuildPropDrawableRes("guild_prop_missing") { 0 })

        // Opt-in diegetic prop layer renders ONLY unlocked achievements whose drawable exists
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    reducedMotion = true,
                    propDrawableResolver = { name ->
                        when (name) {
                            // Unlocked achievement -> MUST render purely visually
                            GuildHallAchievementId.CORE_LEVEL_40.drawableName -> R.drawable.guild_hall_idle
                            // Locked achievement -> MUST NOT render even though drawable exists
                            GuildHallAchievementId.CORE_LEVEL_60.drawableName -> R.drawable.guild_hall_idle
                            else -> 0
                        }
                    }
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guild_hall_diegetic_props_layer", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guild_hall_diegetic_prop_core_level_40", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag("guild_hall_diegetic_prop_core_level_60", useUnmergedTree = true)
            .assertCountEquals(0)
        composeRule.onAllNodesWithTag("guild_hall_diegetic_prop_first_ledger_sync", useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun hearthAmbientOverlay_suppressesParticlesUnderReducedMotionForBothStyles() {
        for (style in HearthAmbientStyle.entries) {
            val activeParticles = resolveHearthAmbientParticles(
                style = style,
                phase = 0.35f,
                reducedMotion = false
            )
            assertTrue("Expected subtle ambient particles for $style when motion is enabled", activeParticles.isNotEmpty())

            val reducedParticles = resolveHearthAmbientParticles(
                style = style,
                phase = 0.35f,
                reducedMotion = true
            )
            assertTrue("Expected zero ambient particles for $style when reducedMotion is enabled", reducedParticles.isEmpty())
        }
    }

    @Test
    fun guildHallTap_respectsLocalMotionDurationScaleAndAndroidAnimatorSetting() {
        val roster = listOf(
            member("Korga", 60, WowClass.WARRIOR, rankId = 0, avgIlvl = 67),
            member("Wita", 60, WowClass.PRIEST, rankId = 1, avgIlvl = 64),
            member("Mirella", 60, WowClass.MAGE, rankId = 2, avgIlvl = 63)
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

        // Tap each anchor plaque and the scene surface in reduced-motion mode — all register calmly
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").performClick()
        composeRule.onNodeWithTag("guild_hall_anchor_slot_2").performClick()
        composeRule.onNodeWithTag("guild_hall_scene_surface", useUnmergedTree = true).performClick()

        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reactions:4|target:scene|reducedMotion:true"))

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
    fun freshLevelUp_whileSceneInvisible_remainsUnacknowledged_untilMadeVisible() {
        val roster = listOf(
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
            detectedAtMillis = baseNowMs - 30 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 30 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        assertTrue(state.hasPendingLevelUpCelebration)

        var visible by mutableStateOf(false)
        val ackCalls = mutableListOf<String>()

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    isSceneVisible = visible,
                    nowMs = baseNowMs,
                    onMarkLevelUpSeen = { ackCalls += it }
                )
            }
        }
        composeRule.waitForIdle()

        // 1. Fresh level-up arriving while scene is invisible remains unacknowledged
        assertTrue("Event must remain unacknowledged while scene is invisible", ackCalls.isEmpty())
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:false|bookmark:true|levelUpCelebrations:0"))

        // 2. Making the scene visible triggers exactly one acknowledgement
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()

        assertEquals("Exactly one acknowledgement must fire when scene becomes visible", 1, ackCalls.size)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:true|bookmark:true|levelUpCelebrations:1"))

        // 3. Scrolling away and returning does not replay it
        composeRule.runOnIdle { visible = false }
        composeRule.waitForIdle()
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()

        assertEquals("Scrolling away and returning must not replay celebration", 1, ackCalls.size)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("levelUpCelebrations:1"))
    }

    @Test
    fun freshLevelUp_inGuildScreen_whileScrolledAway_remainsUnacknowledged_untilScrolledToArtwork() {
        val roster = (1..15).map { i ->
            member("Member$i", 50 + (i % 10), if (i % 2 == 0) WowClass.WARRIOR else WowClass.PRIEST)
        }
        val freshMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Member1 reached Lv 52 (+1)",
            detail = "Up from Lv 51",
            characterSlug = "member1",
            memberName = "Member1",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 15 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 15 * 60_000L,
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
        val ackCalls = mutableListOf<String>()
        val listState = LazyListState(firstVisibleItemIndex = 5)

        composeRule.setContent {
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
                    onAcknowledgeGuildHallEvent = { ackCalls += it },
                    listState = listState,
                    nowMs = baseNowMs
                )
            }
        }
        composeRule.waitForIdle()

        // When scrolled down in the list, header is not visible, event remains unacknowledged
        assertTrue("Scrolled-away GuildScreen must not acknowledge celebration", ackCalls.isEmpty())

        // Scroll back to the top where Guild Hall artwork is visible
        composeRule.runOnIdle {
            runBlocking {
                listState.scrollToItem(0)
            }
        }
        composeRule.waitForIdle()

        assertEquals("Scrolling back to top must trigger exactly one acknowledgement", 1, ackCalls.size)

        // Scrolling down and back again does not duplicate
        composeRule.runOnIdle {
            runBlocking {
                listState.scrollToItem(5)
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            runBlocking {
                listState.scrollToItem(0)
            }
        }
        composeRule.waitForIdle()

        assertEquals("Re-scrolling must not duplicate acknowledgement", 1, ackCalls.size)
    }

    @Test
    fun freshLevelUp_arrivingInBackground_remainsPendingUntilForegroundVisibility() {
        val roster = listOf(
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
            detectedAtMillis = baseNowMs - 10 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 10 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        val ackCalls = mutableListOf<String>()
        var lifecycleActive by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    isSceneVisible = true,
                    isLifecycleActiveOverride = lifecycleActive,
                    nowMs = baseNowMs,
                    onMarkLevelUpSeen = { ackCalls += it }
                )
            }
        }
        composeRule.waitForIdle()

        // Background state: pending event is preserved without premature acknowledgement
        assertTrue("Event must remain pending while app is in background", ackCalls.isEmpty())
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:false|bookmark:true|levelUpCelebrations:0"))

        // Resume to foreground
        composeRule.runOnIdle { lifecycleActive = true }
        composeRule.waitForIdle()

        assertEquals("Foreground resumption must trigger celebration acknowledgement", 1, ackCalls.size)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("ambientActive:true|bookmark:true|levelUpCelebrations:1"))
    }

    @Test
    fun reducedMotionUser_remainsUnacknowledgedWhenInvisible_andAcknowledgesOnceWhenVisibleWithoutAnimation() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 55, WowClass.PRIEST, rankId = 1, avgIlvl = 51)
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
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        val ackCalls = mutableListOf<String>()
        var visible by mutableStateOf(false)

        composeRule.setContent {
            CompositionLocalProvider(LocalReducedMotion provides true) {
                MaruTheme(darkTheme = true) {
                    GuildHallSceneCard(
                        sceneState = state,
                        reducedMotion = true,
                        isSceneVisible = visible,
                        nowMs = baseNowMs,
                        onMarkLevelUpSeen = { ackCalls += it }
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // Invisible under reduced motion: no acknowledgement
        assertTrue("Invisible reduced-motion scene must not acknowledge", ackCalls.isEmpty())

        // Make visible under reduced motion: exactly 1 acknowledgement, 0 celebration animations (settled static state)
        composeRule.runOnIdle { visible = true }
        composeRule.waitForIdle()

        assertEquals("Visible reduced-motion scene must acknowledge once", 1, ackCalls.size)
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("reducedMotion:true|ambientActive:false|bookmark:true|levelUpCelebrations:0"))
    }

    @Test
    fun expiredEvent_whileInvisible_doesNotTriggerDelayedCelebrationWhenVisible() {
        val roster = listOf(
            member("Drug", 54, WowClass.SHAMAN, rankId = 0, avgIlvl = 52),
            member("Wita", 52, WowClass.PRIEST, rankId = 1, avgIlvl = 48)
        )
        // 25 hours old: outside 24h celebration window
        val expiredMilestone = GuildMilestone(
            kind = GuildMilestoneKind.LEVEL_UP,
            headline = "Wita reached Lv 52 (+1)",
            detail = "Up from Lv 51 · Priest",
            characterSlug = "wita",
            memberName = "Wita",
            fromLevel = 51,
            toLevel = 52,
            detectedAtMillis = baseNowMs - 25L * 3600_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 25L * 3600_000L,
            milestones = listOf(expiredMilestone)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        assertFalse("Expired event must not have pending celebration", state.hasPendingLevelUpCelebration)
        assertTrue("Expired event still supplies settled bookmark in stored history", state.hasLedgerBookmark)

        val ackCalls = mutableListOf<String>()

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    isSceneVisible = true,
                    nowMs = baseNowMs,
                    onMarkLevelUpSeen = { ackCalls += it }
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue("Expired event must not trigger delayed celebration or acknowledgement", ackCalls.isEmpty())
        composeRule.onNodeWithTag("guild_hall_scene_card")
            .assert(diagnosticsContains("levelUpCelebrations:0"))
        composeRule.onNodeWithTag("guild_hall_ledger_bookmark", useUnmergedTree = true)
            .assertIsDisplayed()
            .assert(stateDescriptionContains("settled"))
    }

    @Test
    fun recompositionAndRotation_doesNotDuplicateAcknowledgement() {
        val roster = listOf(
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
            detectedAtMillis = baseNowMs - 10 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 10 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        val ackCalls = mutableListOf<String>()
        var recomposeTrigger by mutableStateOf(0)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                recomposeTrigger.let { /* observe */ }
                GuildHallSceneCard(
                    sceneState = state,
                    isSceneVisible = true,
                    nowMs = baseNowMs,
                    onMarkLevelUpSeen = { ackCalls += it }
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, ackCalls.size)

        // Trigger multiple recompositions
        composeRule.runOnIdle { recomposeTrigger += 1 }
        composeRule.waitForIdle()
        composeRule.runOnIdle { recomposeTrigger += 1 }
        composeRule.waitForIdle()

        assertEquals("Recomposition must never duplicate celebration acknowledgement", 1, ackCalls.size)
    }

    @Test
    fun inactiveGuildTab_preservesPendingCelebrationUntilTabBecomesActive() {
        val roster = listOf(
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
            detectedAtMillis = baseNowMs - 15 * 60_000L
        )
        val guild = guildRecord(
            members = roster,
            lastCheckedMs = baseNowMs - 15 * 60_000L,
            milestones = listOf(freshMilestone)
        )
        val state = GuildHallSceneResolver.resolve(
            guild = guild,
            resolvedMembers = emptyList(),
            nowMs = baseNowMs,
            activeCharacterName = "Drug"
        )
        val ackCalls = mutableListOf<String>()
        var tabActive by mutableStateOf(false)

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildHallSceneCard(
                    sceneState = state,
                    isSceneVisible = true,
                    isTabActive = tabActive,
                    nowMs = baseNowMs,
                    onMarkLevelUpSeen = { ackCalls += it }
                )
            }
        }
        composeRule.waitForIdle()

        assertTrue("Inactive tab must preserve celebration unacknowledged", ackCalls.isEmpty())

        // Switch to Guild tab
        composeRule.runOnIdle { tabActive = true }
        composeRule.waitForIdle()

        assertEquals("Activating Guild tab must trigger celebration acknowledgement", 1, ackCalls.size)
    }
}
