package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.data.ArmoryProfessionSnapshot
import com.example.domain.CharacterSourceType
import com.example.data.FollowedGuildRecord
import com.example.domain.ForeverCharacter
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildChronicleState
import com.example.data.GuildLedger
import com.example.data.GuildLevelUpEvent
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.GuildStories
import com.example.data.GuildStory
import com.example.data.HearthCompanion
import com.example.data.SavedArmoryProfileRecord
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.screens.GuildScreen
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

/** When the Hall tells a story, and what it may say. Every history here is written by the real Chronicle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GuildStoriesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val day = 24L * 3_600_000L

    /** Day 0 opens a round: stories are told on days 10-12, 20-22 and so on. */
    private val start = 2_079L * GuildStories.ROUND_MS
    private val key = GuildLedger.guildKey(WowRegion.EU, "iron-hearth")
    private val utc = TimeZone.getTimeZone("UTC")
    private fun date(onDay: Int) = HearthCompanion.formatHearthShortDate(start + onDay * day)

    private fun member(name: String, level: Int) =
        GuildRosterMemberSnapshot(characterSlug = name.lowercase(), name = name, level = level, wowClass = WowClass.WARRIOR)

    private fun snapshot(atMs: Long, members: List<GuildRosterMemberSnapshot>, complete: Boolean = true) = GuildSnapshot(
        guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU,
        memberCount = if (complete) members.size else members.size + 5, members = members,
        observedAtEpochMs = atMs, guildUrl = "", isComplete = complete, checkedMemberCount = members.size
    )

    private fun GuildChronicleState.roster(onDay: Int, vararg members: GuildRosterMemberSnapshot, complete: Boolean = true) =
        GuildChronicle.observeRosterSnapshot(this, snapshot(start + onDay * day, members.toList(), complete))

    private fun GuildChronicleState.skill(onDay: Int, name: String, profession: String, points: Int) =
        GuildChronicle.observeMemberProfile(
            state = this, guildKey = key, guildName = "Iron Hearth", region = WowRegion.EU,
            characterSlug = name.lowercase(), characterName = name,
            professions = listOf(ArmoryProfessionSnapshot(profession, points, 300, true)), observedAtEpochMs = start + onDay * day
        )

    private fun story(state: GuildChronicleState, onDay: Int, self: String? = null, shown: GuildLevelUpEvent? = null) =
        GuildStories.storyFor(state.guild(key), self, shown, start + onDay * day, utc)

    /** Every day a story is told in the first 300 days, by its line. */
    private fun told(state: GuildChronicleState, self: String? = null): Map<String, List<Int>> =
        (0..300).mapNotNull { onDay -> story(state, onDay, self)?.let { it.line to onDay } }.groupBy({ it.first }, { it.second })

    private val lyra = member("Lyra", 30)
    private val empty = GuildChronicleState()
    private val firstSixty = empty.roster(0, member("Thorin", 52), lyra).roster(5, member("Thorin", 60), lyra)
    private val sixtyLine = "First 60 I've recorded: Thorin, up from Lv 52."

    // --- The first 60 ---

    @Test
    fun theFirstSixty_isToldInOneShortWindow_andNeverAgain() {
        assertEquals(mapOf(sixtyLine to listOf(10, 11, 12)), told(firstSixty))
        assertEquals(GuildStory(sixtyLine, "Noted ${date(5)}."), story(firstSixty, 10))
        assertEquals("your own counts too", setOf(sixtyLine), told(firstSixty, self = "Thorin").keys)
    }

    @Test
    fun aSixtyNobodySawHappen_isNoStory() {
        assertTrue("already 60", told(empty.roster(0, member("Thorin", 60), lyra).roster(5, member("Thorin", 60), lyra)).isEmpty())
        assertTrue("arrived at 60", told(empty.roster(0, lyra).roster(5, lyra, member("Thorin", 60))).isEmpty())
        val together = empty.roster(0, member("Thorin", 58), member("Mina", 58)).roster(5, member("Thorin", 60), member("Mina", 60))
        assertTrue("two at once", told(together).isEmpty())
        val absent = empty.roster(0, member("Thorin", 52), lyra).roster(2, lyra).roster(5, member("Thorin", 60), lyra)
        assertTrue("reached while away", told(absent).keys.none { "60" in it })
    }

    @Test
    fun aMomentTheStripIsShowing_isNotToldTwice() {
        val shown = GuildLevelUpEvent(key, "Thorin", "thorin", 52, 60, start + 5 * day)
        assertNull(story(firstSixty, 10, shown = shown))
        assertNotNull(story(firstSixty, 10, shown = shown.copy(memberName = "Lyra", characterSlug = "lyra")))
    }

    @Test
    fun migratedEntries_haveNoCertainDate_soNoStory() {
        val record = firstSixty.guild(key)!!
        val migrated = record.copy(events = record.events.map { it.copy(source = GuildChronicleObservationSource.LEGACY_MIGRATION) })
        assertNull(GuildStories.storyFor(migrated, null, null, start + 10 * day, utc))
    }

    // --- Progress over weeks ---

    @Test
    fun aClimb_isToldInChapters_thatNeverOverlap() {
        var state = empty.roster(0, member("Mina", 41), lyra)
        listOf(1 to 43, 12 to 46, 25 to 52, 35 to 55, 48 to 58, 57 to 59).forEach { (onDay, level) ->
            state = state.roster(onDay, member("Mina", level), lyra)
        }
        assertEquals(
            mapOf(
                "Mina, Lv 41 to 52 across 3 weeks of notes." to listOf(30, 31, 32),
                "Mina, Lv 52 to 59 across 3 weeks of notes." to listOf(60, 61, 62)
            ),
            told(state)
        )
        assertEquals("First gain noted ${date(1)}, the latest of these ${date(25)}.", story(state, 30)!!.dates)
        assertTrue("your own character isn't a guildmate", told(state, self = "Mina").isEmpty())
    }

    @Test
    fun aProfession_canBeAClimbToo() {
        val state = empty.roster(0, member("Mina", 60), lyra)
            .skill(1, "Mina", "Alchemy", 150).skill(2, "Mina", "Alchemy", 170).skill(28, "Mina", "Alchemy", 240)
        assertEquals(setOf("Mina, Alchemy 150 to 240 across 3 weeks of notes."), told(state).keys)
    }

    @Test
    fun oneLateReading_isNoProgressOverWeeks() {
        assertTrue(told(empty.roster(0, member("Mina", 41), lyra).roster(40, member("Mina", 52), lyra)).isEmpty())
    }

    @Test
    fun aClimb_neverReachesAcrossAnAbsence() {
        val state = empty.roster(0, member("Mina", 41), lyra).roster(1, member("Mina", 43), lyra).roster(3, lyra)
            .roster(5, member("Mina", 0), lyra).roster(34, member("Mina", 50), lyra).roster(36, member("Mina", 51), lyra)
        assertEquals(setOf("Mina is back on the roster. I kept the page."), told(state).keys)
    }

    // --- A return ---

    @Test
    fun aReturn_isToldOnce_withoutTheAbsence() {
        val back = empty.roster(0, member("Mina", 41), lyra).roster(2, lyra).roster(14, member("Mina", 41), lyra)
        assertEquals(mapOf("Mina is back on the roster. I kept the page." to listOf(20, 21, 22)), told(back))
        assertEquals("Noted ${date(14)}.", story(back, 20)!!.dates)

        val goneAgain = back.roster(17, lyra)
        assertTrue("not on the roster now", told(goneAgain).isEmpty())
        assertTrue("later returns stay quiet", told(goneAgain.roster(33, member("Mina", 41), lyra)).isEmpty())
    }

    @Test
    fun aNewcomer_orAPartialRoster_isNoReturn() {
        assertTrue(told(empty.roster(0, lyra).roster(4, lyra, member("Mina", 41))).isEmpty())
        val partial = empty.roster(0, member("Mina", 41), lyra).roster(2, lyra, complete = false).roster(4, member("Mina", 41), lyra)
        assertTrue(told(partial).isEmpty())
    }

    @Test
    fun atMostOneStory_perRound() {
        val state = firstSixty.roster(6, member("Thorin", 60)).roster(8, member("Thorin", 60), lyra)
        assertEquals(mapOf(sixtyLine to listOf(10, 11, 12)), told(state))
    }

    // --- The anniversary ---

    private fun at(year: Int, month: Int, dayOfMonth: Int, hour: Int = 18): Long =
        Calendar.getInstance(utc).apply { clear(); set(year, month, dayOfMonth, hour, 0) }.timeInMillis

    private fun anniversaryLine(firstPage: Long, now: Long): String? =
        GuildStories.storyFor(
            GuildChronicle.observeRosterSnapshot(empty, snapshot(firstPage, listOf(lyra))).guild(key), null, null, now, utc
        )?.line

    @Test
    fun theAnniversary_countsFromMarusFirstPage() {
        val first = at(2026, Calendar.MARCH, 12)
        val oneYear = "One year since my first page on this guild."
        assertNull(anniversaryLine(first, at(2027, Calendar.MARCH, 11, 23)))
        assertEquals("from the morning on", oneYear, anniversaryLine(first, at(2027, Calendar.MARCH, 12, 1)))
        assertEquals(oneYear, anniversaryLine(first, at(2027, Calendar.MARCH, 14)))
        assertNull(anniversaryLine(first, at(2027, Calendar.MARCH, 15)))
        assertNull("not on the first day", anniversaryLine(first, at(2026, Calendar.MARCH, 13)))
        assertEquals("2 years since my first page on this guild.", anniversaryLine(first, at(2028, Calendar.MARCH, 12)))
    }

    @Test
    fun theAnniversary_survivesNewYear_andLeapDays() {
        assertEquals(
            "One year since my first page on this guild.",
            anniversaryLine(at(2026, Calendar.DECEMBER, 31), at(2028, Calendar.JANUARY, 1))
        )
        assertNotNull(anniversaryLine(at(2028, Calendar.FEBRUARY, 29), at(2029, Calendar.FEBRUARY, 28)))
    }

    // --- In the Hall ---

    @Test
    fun theHall_tellsIt_onlyForTheActiveCharactersGuild() {
        val hero = ForeverCharacter(
            id = "drug_id", name = "Drug", region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
            wowClass = WowClass.SHAMAN, spec = "Enhancement", level = 54, averageItemLevel = 52,
            sourceType = CharacterSourceType.BLIZZARD_ARMORY
        )
        val now = start + 10 * day
        val guild = FollowedGuildRecord(
            guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU, guildUrl = "",
            followedAtEpochMs = start, latest = snapshot(start + 5 * day, listOf(member("Thorin", 60), lyra)),
            lastCheckedAtEpochMs = start + 5 * day, syncCount = 2
        )
        var ownGuild by mutableStateOf("Iron Hearth")
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                GuildScreen(
                    uiState = MaruUiState(
                        activeCharacter = hero, characters = listOf(hero), followedGuilds = listOf(guild),
                        selectedManualGuildKey = key, guildChronicle = firstSixty,
                        savedArmoryProfile = SavedArmoryProfileRecord(characterId = hero.id, armoryUrl = "", locale = "en-us", guildName = ownGuild)
                    ),
                    searchQuery = "", onSearchQueryChange = {}, nearLevelOnly = false, onNearLevelOnlyChange = {},
                    onFollowGuild = { _, _, _ -> }, onSyncGuild = {}, onSelectManualGuild = {},
                    onInspectGuildmate = { _, _, _ -> }, onOpenArmory = {}, isOfflineOverride = true, nowMs = now
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_hall_familiar_line").assertTextEquals(sixtyLine)
        composeRule.onNodeWithTag("guild_hall_trophy_pill").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guild_ledger_story").performScrollTo().assertIsDisplayed()
            .assertTextEquals("$sixtyLine Noted ${date(5)}.")

        ownGuild = "Other Guild"
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("guild_ledger_story").assertCountEquals(0)
        composeRule.onNodeWithTag("guild_hall_familiar_line").assertExists()
        assertTrue(composeRule.onAllNodesWithTag("guild_hall_familiar_line").fetchSemanticsNodes().none { sixtyLine in it.config.toString() })
    }
}
