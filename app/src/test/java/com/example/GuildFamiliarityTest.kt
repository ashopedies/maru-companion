package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.FollowedGuildRecord
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildChronicleState
import com.example.data.GuildFamiliarity
import com.example.data.GuildHallAchievementId
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildLedger
import com.example.data.GuildLevelUpEvent
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSkillGain
import com.example.data.GuildSnapshot
import com.example.data.HearthCompanion
import com.example.domain.WowClass
import com.example.domain.WowRegion
import com.example.ui.GuildmateInspectionState
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.components.GuildmateReadOnlySheetContent
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What Maru's guild ledger may say. Every history here is written by the real Chronicle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GuildFamiliarityTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val day = 24L * 3_600_000L
    private val start = 1_796_560_000_000L
    private val key = GuildLedger.guildKey(WowRegion.EU, "iron-hearth")
    private fun date(onDay: Int) = HearthCompanion.formatHearthShortDate(start + onDay * day)

    private fun member(name: String, level: Int, wowClass: WowClass = WowClass.WARRIOR) =
        GuildRosterMemberSnapshot(characterSlug = name.lowercase(), name = name, level = level, wowClass = wowClass)

    private fun snapshot(onDay: Int, members: List<GuildRosterMemberSnapshot>, complete: Boolean = true) = GuildSnapshot(
        guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU,
        memberCount = if (complete) members.size else members.size + 5, members = members,
        observedAtEpochMs = start + onDay * day, guildUrl = "", isComplete = complete, checkedMemberCount = members.size
    )

    private fun GuildChronicleState.roster(onDay: Int, vararg members: GuildRosterMemberSnapshot, complete: Boolean = true) =
        GuildChronicle.observeRosterSnapshot(this, snapshot(onDay, members.toList(), complete))

    private fun GuildChronicleState.skill(onDay: Int, name: String, profession: String, points: Int) =
        GuildChronicle.observeMemberProfile(
            state = this, guildKey = key, guildName = "Iron Hearth", region = WowRegion.EU,
            characterSlug = name.lowercase(), characterName = name,
            professions = listOf(ArmoryProfessionSnapshot(profession, points, 300, true)), observedAtEpochMs = start + onDay * day
        )

    private val GuildChronicleState.record: GuildChronicleGuildRecord get() = guild(key)!!
    private fun line(state: GuildChronicleState, onDay: Int, self: String? = null, shown: GuildLevelUpEvent? = null) =
        GuildFamiliarity.hallLine(state.record, self, shown, start + onDay * day)
    private fun fact(state: GuildChronicleState, name: String) = GuildFamiliarity.plaqueFact(state.record, name.lowercase(), name)

    private val thorin = member("Thorin", 60)
    private val baseline = GuildChronicleState().roster(0, thorin, member("Mina", 41), member("Lyra", 30))

    // --- The quiet line ---

    @Test
    fun baselineOnly_saysWhatWasNoted_andClaimsNoProgress() {
        assertEquals("First page ${date(0)} · 3 members noted. Room for more.", line(baseline, 1))
        assertNull(GuildFamiliarity.hallLine(null, null, null, start))
    }

    @Test
    fun aRecentGain_isMentioned_forAWeek_thenTheTotalTakesOver() {
        val state = baseline.skill(1, "Mina", "Alchemy", 180).skill(3, "Mina", "Alchemy", 200)
            .roster(3, thorin, member("Mina", 43), member("Lyra", 30))
        val shown = GuildLevelUpEvent(key, "Mina", "mina", 41, 43, start + 3 * day)
        assertEquals("the strip below already says the level", "Mina · Alchemy 180 → 200", line(state, 4, shown = shown))
        val total = "In Maru's ledger since ${date(0)} · 2 levels gained"
        assertEquals("your own character isn't news", total, line(state, 4, self = "Mina"))
        assertEquals(total, line(state, 20))
    }

    @Test
    fun aMilestoneCrossedUnseen_keepsItsUnknownDate() {
        val state = baseline.skill(1, "Mina", "Alchemy", 180).skill(9, "Mina", "Alchemy", 260)
        val crossed = state.record.copy(events = state.record.events.filterNot { it.id.startsWith("prof_prog") })
        assertEquals("Mina crossed Alchemy 225 · exact date unknown", GuildFamiliarity.hallLine(crossed, null, null, start + 10 * day))
        assertEquals("the exact reading is preferred", "Mina · Alchemy 180 → 260", line(state, 10))
    }

    @Test
    fun theFirstSixty_isNamedOnlyWhenItWasSeen() {
        val seen = GuildChronicleState().roster(0, member("Thorin", 58), member("Mina", 41)).roster(5, thorin, member("Mina", 41))
        val lines = setOf(line(seen, 20), line(seen, 21))
        assertEquals(setOf("First Lv 60 in the ledger: Thorin, ${date(5)}", "In Maru's ledger since ${date(0)} · 2 levels gained"), lines)
        assertFalse(line(baseline, 20)!!.contains("Lv 60"))
    }

    // --- Members ---

    @Test
    fun plaqueFacts_sayOnlyWhatIsOnRecord() {
        val state = baseline.skill(1, "Lyra", "Herbalism", 300).roster(9, thorin, member("Mina", 52), member("Lyra", 30))
        assertEquals("Mina · Lv 41 → 52 · noted since ${date(0)}", fact(state, "Mina"))
        assertEquals("Lyra · Herbalism 300 on record · noted since ${date(0)}", fact(state, "Lyra"))
        assertEquals("Thorin · first level on record 60 · noted since ${date(0)}", fact(state, "Thorin"))
        assertEquals("Nothing in the ledger on Korga yet. I'll get to it.", fact(state, "Korga"))
        assertNull(GuildFamiliarity.plaqueFact(null, "mina", "Mina"))
    }

    @Test
    fun gainsAcrossAnAbsence_areNeverShown() {
        val lyra = member("Lyra", 30)
        val away = baseline.skill(1, "Mina", "Alchemy", 180).roster(2, thorin, member("Mina", 43), lyra).roster(4, thorin, lyra)
        // Back with an unknown level, so both the next level and the next skill reading reach across the gap.
        val back = away.roster(20, thorin, member("Mina", 0), lyra)
            .roster(21, thorin, member("Mina", 50), lyra).skill(21, "Mina", "Alchemy", 265)
        val history = GuildFamiliarity.memberHistory(back.record, "mina")!!
        assertTrue(history.isBackOnRoster)
        assertNull(history.levelsSeen)
        assertTrue(history.skillsSeen.isEmpty())
        assertTrue("the stored history does hold them", back.record.events.any { it.toLevel == 50 && it.fromLevel == 43 })
        assertTrue(history.entries.none { it.observedAtEpochMs == start + 21 * day })
        assertTrue("the earlier stay is still there", history.entries.any { it.title == "Mina reached Lv 43" })
        assertFalse(line(back, 22)!!.contains("Mina"))

        val later = back.roster(23, thorin, member("Mina", 52), lyra).skill(23, "Mina", "Alchemy", 270)
        val next = GuildFamiliarity.memberHistory(later.record, "mina")!!
        assertEquals("seen on both ends since the return", 50 to 52, next.levelsSeen)
        assertEquals(listOf(GuildSkillGain("Alchemy", 265, 270)), next.skillsSeen)
    }

    @Test
    fun aPartialRosterDuringAnAbsence_provesNothing() {
        val state = baseline.roster(2, thorin, member("Lyra", 30)).roster(5, member("Mina", 45), complete = false)
        val history = GuildFamiliarity.memberHistory(state.record, "mina")!!
        assertNull(history.levelsSeen)
        assertFalse(history.isBackOnRoster)
    }

    @Test
    fun aMember_getsAtMostFiveEntries_ofTheirOwn() {
        var state = baseline
        listOf(75, 90, 150, 160, 225, 240, 300).forEachIndexed { i, points ->
            state = state.skill(i + 1, "Mina", "Alchemy", points).skill(i + 1, "Lyra", "Mining", points)
        }
        val entries = GuildFamiliarity.memberHistory(state.record, "Mina")!!.entries
        assertEquals(5, entries.size)
        assertTrue(entries.all { it.title.startsWith("Mina") })
    }

    // --- The plaques ---

    private val crew = listOf(
        thorin, member("Korga", 60, WowClass.MAGE), member("Wita", 60, WowClass.PRIEST), member("Lyra", 12, WowClass.DRUID)
    )

    private fun scene(partner: String? = null, chronicle: GuildChronicleGuildRecord? = null) = GuildHallSceneResolver.resolve(
        guild = FollowedGuildRecord(
            guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU, guildUrl = "",
            followedAtEpochMs = start, latest = snapshot(0, crew), lastCheckedAtEpochMs = start, syncCount = 1
        ),
        resolvedMembers = emptyList(), nowMs = start + day, guildChronicle = chronicle, pairedMemberSlug = partner
    )

    @Test
    fun aPairedPartner_getsASeat_withoutTakingBackAnAchievement() {
        val names = scene().anchors.map { it.shortName }
        assertFalse("Lyra" in names)
        val seated = scene(partner = "Lyra")
        assertEquals(listOf(names.first(), "Lyra"), seated.anchors.map { it.shortName }.take(2))
        assertEquals(3, seated.anchors.map { it.member.normalizedSlug }.toSet().size)
        assertTrue(seated.achievements.single { it.id == GuildHallAchievementId.CORE_LEVEL_60 }.isUnlocked)
        assertEquals("already at the table", names.toSet(), scene(partner = names.last()).anchors.map { it.shortName }.toSet())
    }

    @Test
    fun aPartnerWhoIsNotOnTheRoster_getsNone() {
        val usual = scene().anchors.map { it.shortName }
        assertEquals(usual, scene(partner = "stranger").anchors.map { it.shortName })
        val left = GuildChronicleState().roster(0, *crew.toTypedArray()).roster(1, *crew.dropLast(1).toTypedArray())
        assertEquals(usual, scene(partner = "lyra", chronicle = left.record).anchors.map { it.shortName })
    }

    private fun tapsShowFacts(reducedMotion: Boolean) {
        val state = scene(chronicle = GuildChronicleState().roster(0, *crew.toTypedArray()).record)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaruTheme(darkTheme = true) { GuildHallSceneCard(sceneState = state, reducedMotion = reducedMotion, nowMs = start + day) }
        }
        composeRule.mainClock.advanceTimeBy(500)
        val line = composeRule.onNodeWithTag("guild_hall_familiar_line")
        line.assertIsDisplayed().assertTextEquals(state.familiarLine!!)
        composeRule.onNodeWithTag("guild_hall_anchor_slot_0").performClick()
        composeRule.mainClock.advanceTimeBy(100)
        line.assertTextEquals(state.anchors[0].familiarFact!!)
        composeRule.mainClock.advanceTimeBy(2_500)
        composeRule.onNodeWithTag("guild_hall_anchor_slot_1").performClick()
        composeRule.mainClock.advanceTimeBy(3_000)
        line.assertTextEquals(state.anchors[1].familiarFact!!)
        composeRule.mainClock.advanceTimeBy(1_500)
        line.assertTextEquals(state.familiarLine!!)
    }

    @Test
    fun aPlaqueTap_showsItsFact_andTheNewestTapWins() = tapsShowFacts(reducedMotion = false)

    @Test
    fun aPlaqueTap_worksWithReducedMotion() = tapsShowFacts(reducedMotion = true)

    // --- The guildmate sheet ---

    private fun showSheet(record: GuildChronicleGuildRecord?, guildName: String = "Iron Hearth") {
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                Surface(Modifier.width(360.dp)) {
                    GuildmateReadOnlySheetContent(
                        state = GuildmateInspectionState(member = member("Mina", 52), guildName = guildName, region = WowRegion.EU),
                        marketItems = emptyMap(), alreadySavedAsCharacter = false, onAddAsMyCharacter = {}, onDismiss = {},
                        guildChronicle = record, nowMs = start + 30 * day
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    fun theSheet_showsAReturnNeutrally() {
        val lyra = member("Lyra", 30)
        showSheet(baseline.roster(4, thorin, lyra).roster(20, thorin, member("Mina", 50), lyra).roster(22, thorin, member("Mina", 52), lyra).record)
        composeRule.onNodeWithTag("guildmate_sheet_ledger").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("guildmate_ledger_first_noted").assertTextEquals("First noted ${date(0)} · First level on record: 41")
        composeRule.onNodeWithTag("guildmate_ledger_rejoined").assertTextEquals("Back on the roster, noted ${date(20)}")
        composeRule.onNodeWithTag("guildmate_ledger_gains").assertTextEquals("Seen since the return: Lv 50 → 52")
        composeRule.onNodeWithText("Mina reached Lv 52").assertExists()
    }

    @Test
    fun theSheet_marksWhatWasAlreadyThere() {
        showSheet(baseline.skill(0, "Mina", "Alchemy", 300).record)
        composeRule.onNodeWithTag("guildmate_ledger_gains").assertTextEquals("No gains noted yet")
        composeRule.onNodeWithText("Noted ${date(0)} · Observed at first record").assertExists()
    }

    @Test
    fun theSheet_showsNothingFromAnotherGuild() {
        showSheet(baseline.record, guildName = "Other Guild")
        composeRule.onAllNodesWithTag("guildmate_sheet_ledger").assertCountEquals(0)
    }
}
