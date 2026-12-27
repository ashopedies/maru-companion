package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.FollowedGuildRecord
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleState
import com.example.data.GuildFamiliarity
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.GuildStories
import com.example.domain.WowClass
import com.example.domain.WowRegion
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.theme.MaruTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Hall's one-line footer on a 360dp phone, with the longest name and profession the game allows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GuildHallFooterFitTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val day = 24L * 3_600_000L
    private val start = 1_796_560_000_000L
    private val key = GuildLedger.guildKey(WowRegion.EU, "iron-hearth")
    private val name = "Thorinmaster"
    private val slug = name.lowercase()

    private fun snapshot(onDay: Int, level: Int): GuildSnapshot {
        val members = listOf(GuildRosterMemberSnapshot(slug, name, level, WowClass.WARRIOR)) +
            (100..226).map { GuildRosterMemberSnapshot("m$it", "M$it", 20, WowClass.MAGE) }
        return GuildSnapshot(
            guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU,
            memberCount = members.size, members = members, observedAtEpochMs = start + onDay * day,
            guildUrl = "", isComplete = true, checkedMemberCount = members.size
        )
    }

    private fun GuildChronicleState.roster(onDay: Int, level: Int) = GuildChronicle.observeRosterSnapshot(this, snapshot(onDay, level))

    private fun GuildChronicleState.skill(onDay: Int, points: Int) = GuildChronicle.observeMemberProfile(
        state = this, guildKey = key, guildName = "Iron Hearth", region = WowRegion.EU, characterSlug = slug, characterName = name,
        professions = listOf(ArmoryProfessionSnapshot("Leatherworking", points, 300, true)), observedAtEpochMs = start + onDay * day
    )

    private fun footerLines(): Set<String> {
        val first = GuildChronicleState().roster(0, 58)
        val histories = listOf(
            first, first.roster(5, 60), first.skill(1, 300), first.skill(1, 180).skill(9, 260), first.skill(1, 225).skill(20, 240).skill(85, 300)
        ).map { it.guild(key)!! }
        // The notes left when only the crossed milestone is on record.
        val unseen = histories.map { record -> record.copy(events = record.events.filterNot { it.id.startsWith("prof_prog") }) }
        return (histories + unseen).flatMap { record ->
            (1..110).flatMap { onDay ->
                val now = start + onDay * day
                listOfNotNull(GuildFamiliarity.hallLine(record, null, null, now), GuildStories.storyFor(record, null, null, now)?.line)
            } + listOfNotNull(GuildFamiliarity.plaqueFact(record, slug, name), GuildFamiliarity.plaqueFact(record, "nobody", name))
        }.toSet()
    }

    @Test
    fun everyKindOfFooterLine_fitsANarrowPhone() {
        val lines = footerLines()
        listOf("First Lv 60 in", "First page", "In Maru's ledger", "date unknown", "mastered", "on record", "Nothing in", "across", "First 60 I've").forEach { kind ->
            assertTrue("no line with '$kind' in $lines", lines.any { kind in it })
        }
        val scene = GuildHallSceneResolver.resolve(
            guild = FollowedGuildRecord(
                guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU, guildUrl = "",
                followedAtEpochMs = start, latest = snapshot(0, 58), lastCheckedAtEpochMs = start, syncCount = 1
            ),
            resolvedMembers = emptyList(), nowMs = start + day
        )
        var shown by mutableStateOf(lines.first())
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                // The Guild screen's own side padding.
                Box(Modifier.padding(horizontal = 16.dp)) {
                    GuildHallSceneCard(sceneState = scene.copy(familiarLine = shown), reducedMotion = true, nowMs = start + day)
                }
            }
        }
        val clipped = lines.filter { line ->
            shown = line
            Snapshot.sendApplyNotifications()
            composeRule.mainClock.advanceTimeBy(100)
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithTag("guild_hall_familiar_line")
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(line, layouts.single().layoutInput.text.text)
            layouts.single().isLineEllipsized(0)
        }
        assertEquals(emptyList<String>(), clipped)
    }
}
