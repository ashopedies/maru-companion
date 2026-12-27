package com.example

import com.example.data.ActiveGuildSelection
import com.example.data.CampfireMemory
import com.example.data.CharacterHearthBaseline
import com.example.data.CompanionObservationKind
import com.example.data.FollowedGuildRecord
import com.example.data.GuildLedger
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.GuildSnapshot
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.LivingCompanionEngine
import com.example.data.LivingCompanionInput
import com.example.data.MaruGreetingContext
import com.example.data.MaruRemembersEngine
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterSourceType
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.controllers.levelGainReaction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Maru may only say what his notes show. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MaruFactualWordingTest {

    private val day = 24L * 3_600_000L
    private val now = 1_796_560_000_000L

    private fun hero(level: Int) = ForeverCharacter(
        id = "toren", name = "Toren", region = WowRegion.EU, ruleset = WowRuleset.Normal, faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN, spec = "Enhancement", level = level, averageItemLevel = 40,
        equippedItems = emptyList(), sourceType = CharacterSourceType.BLIZZARD_ARMORY
    )

    private fun page(kind: SketchbookMemoryKind, daysAgo: Int, headline: String = "Toren did a thing") = SketchbookMemoryRecord(
        id = "$kind-$daysAgo", characterId = "toren", characterKey = CampfireMemory.key(hero(1)), characterName = "Toren",
        wowClass = WowClass.SHAMAN, observedAtEpochMs = now - daysAgo * day, kind = kind, headline = headline, caption = "Noted"
    )

    private fun levels(daysAgo: Int, from: Int, to: Int) =
        page(SketchbookMemoryKind.LEVEL_UP, daysAgo).copy(oldLevel = from, newLevel = to)

    private fun skill(kind: SketchbookMemoryKind, from: Int?, to: Int) = page(kind, 1).copy(
        professionName = "Alchemy", oldSkill = from, newSkill = to, isMilestoneCrossing = kind == SketchbookMemoryKind.PROFESSION_MILESTONE
    )

    private fun keepsake(kind: HearthKeepsakeKind, profession: String? = null) = HearthKeepsakeRecord(
        id = "ks-$kind", kind = kind, title = kind.defaultTitle, story = "Noted", characterId = "toren", characterName = "Toren",
        professionName = profession, earnedAtEpochMs = now - day, isBaselineSighting = false
    )

    private fun remembered(
        level: Int,
        pages: List<SketchbookMemoryRecord> = emptyList(),
        keepsakes: List<HearthKeepsakeRecord> = emptyList(),
        metAt: Int? = null
    ): List<String> {
        val hero = hero(level)
        return MaruRemembersEngine.buildCandidates(
            MaruGreetingContext(
                activeHero = hero, sketchbookMemories = pages, hearthKeepsakes = keepsakes, nowMs = now,
                previousVisitEpochMs = now - 5 * day,
                baseline = metAt?.let { CharacterHearthBaseline(CampfireMemory.key(hero), hero.id, now - 40 * day, it, level) }
            ),
            hero
        ).map { it.text }
    }

    private fun professionArrival(to: Int, keepsakes: List<HearthKeepsakeRecord>) = HearthCompanion.evaluateArrival(
        activeHero = hero(40), gearMemory = null, summary = null,
        baseline = CharacterHearthBaseline(CampfireMemory.key(hero(40)), "toren", now - 9 * day, 40, 40),
        perItemEvaluations = emptyList(), levelGain = null,
        recentMemories = listOf(skill(SketchbookMemoryKind.PROFESSION_MILESTONE, to - 5, to)), keepsakes = keepsakes,
        acknowledgedArrivalKeys = emptySet(), marketItems = emptyMap(), lastAppOpenEpochMs = null, nowMs = now
    ).detail.orEmpty()

    @Test
    fun theMantel_isMentionedOnlyWithAKeepsake() {
        assertFalse(professionArrival(225, emptyList()).contains("mantel"))
        assertTrue(professionArrival(300, listOf(keepsake(HearthKeepsakeKind.PROF_ALCHEMY_300, "Alchemy"))).contains("mantel"))
    }

    @Test
    fun levelReaction_countsTheLevels() {
        assertEquals("One level higher than last visit.", levelGainReaction(1))
        assertEquals("4 levels higher than last visit.", levelGainReaction(4))
    }

    @Test
    fun aGuildmateFirstSeenNearSixty_isASighting_notProgress() {
        val key = GuildLedger.guildKey(WowRegion.EU, "iron-hearth")
        val roster = GuildSnapshot(
            guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU, memberCount = 1,
            members = listOf(GuildRosterMemberSnapshot("mina", "Mina", 58, WowClass.MAGE)), observedAtEpochMs = now,
            guildUrl = "", isComplete = true, checkedMemberCount = 1
        )
        val guild = FollowedGuildRecord(
            guildKey = key, slug = "iron-hearth", name = "Iron Hearth", region = WowRegion.EU, guildUrl = "",
            followedAtEpochMs = now, latest = roster, lastCheckedAtEpochMs = now, syncCount = 1
        )
        val said = LivingCompanionEngine.evaluate(
            LivingCompanionInput(
                activeHero = hero(40), nowMs = now,
                guildSelection = ActiveGuildSelection("Iron Hearth", WowRegion.EU, key, guild, false, false)
            )
        ).allObservations.single { it.kind == CompanionObservationKind.GUILDMATE_PROGRESS }.headline
        assertEquals("Mina's at level 58 on the roster. Not far off sixty.", said)
    }

    @Test
    fun aLongWay_needsALongClimb() {
        val short = remembered(level = 42, metAt = 40)
        assertTrue(short.toString(), "Toren was level 40 on my first page." in short)
        assertFalse(short.any { "long way" in it })
        assertTrue(remembered(level = 50, metAt = 40).any { "come a long way since level 40" in it })
    }

    @Test
    fun thisFar_needsLevelsSeenSinceTheEarliestGearPage() {
        val axe = page(SketchbookMemoryKind.GEAR_CHANGE, 20).copy(
            incomingItem = EquippedSlotItem(GearSlot.MAIN_HAND, 6975, "Whirlwind Axe", itemLevel = 40, rarity = ItemRarity.RARE)
        )
        val thin = remembered(level = 57, pages = listOf(axe, levels(30, 40, 56), levels(5, 56, 57)))
        assertTrue(thin.toString(), "Whirlwind Axe is still in my book, Toren—sixty is right around the bend." in thin)
        assertFalse(thin.any { "this far" in it })
        assertTrue(remembered(level = 57, pages = listOf(axe, levels(5, 44, 57))).any { "come this far since Whirlwind Axe" in it })
    }

    @Test
    fun almostSixty_doesNotInventAnEarlierCrest() {
        val said = remembered(level = 57, keepsakes = listOf(keepsake(HearthKeepsakeKind.LEVEL_40_BRIDLE)))
        assertTrue(said.toString(), said.any { it.endsWith("on the mantel for a crest.") })
    }

    @Test
    fun professionGains_sayOnlyTheNumbersOnRecord() {
        assertTrue(
            "Alchemy went from 180 to 200 in my notes. I supervised." in
                remembered(40, listOf(skill(SketchbookMemoryKind.PROFESSION_GAIN, 180, 200)))
        )
        assertTrue("Alchemy was at 200 when I noted it." in remembered(40, listOf(skill(SketchbookMemoryKind.PROFESSION_GAIN, null, 200))))
    }

    @Test
    fun recalledHeadlines_standAsTheirOwnSentence() {
        val pages = listOf(
            page(SketchbookMemoryKind.LEVEL_UP, 1, "Toren reached Level 40"),
            page(SketchbookMemoryKind.GEAR_CHANGE, 2, "Toren equipped something"),
            page(SketchbookMemoryKind.PROFESSION_GAIN, 3, "Toren progressed in Alchemy"),
            page(SketchbookMemoryKind.BANK_INSIGHT, 4, "Toren sorted the bank")
        )
        val recalled = LivingCompanionEngine.evaluate(LivingCompanionInput(activeHero = hero(40), sketchbookMemories = pages, nowMs = now))
            .recallableMemories.map { it.headline }
        assertEquals(
            listOf(
                "Toren reached Level 40. I've still got the page.", "Toren equipped something. I kept the page.",
                "Toren progressed in Alchemy. I've still got the page.", "Toren sorted the bank. It's in the ledger."
            ),
            recalled
        )
    }
}
