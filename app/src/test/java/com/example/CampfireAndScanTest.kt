package com.example

import com.example.data.*
import com.example.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CampfireAndScanTest {
    private val ring = EquippedSlotItem(GearSlot.FINGER1, 1, "Old ring", 40, ItemRarity.UNCOMMON)
    private val hero = ForeverCharacter("drug", "Drug Freeyth", WowRegion.EU, WowRuleset.Normal,
        WowFaction.HORDE, WowClass.SHAMAN, "Enhancement", 52, 45, CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(ring))

    @Test fun emptyRingCanBeScoredButUnknownEquippedRingCannot() {
        assertTrue(comparableSlot(null))
        assertFalse(comparableSlot(ring))
        assertTrue(comparableSlot(ring.copy(stats = CharacterStats(strength = 3.0))))
    }

    @Test fun fiveOffersRankByValueThenGainWithoutPriceCap() {
        fun offer(id: Int, price: Long, gain: Double) = UpgradeCandidateResult(
            ForeverCatalog.gearCatalog.first().copy(itemId = id), "", gain, 0.0, "DPS", "", price, null)
        val rows = listOf(offer(1,1000000,200.0), offer(2,10000,2.0), offer(3,10000,4.0),
            offer(4,10000,1.0), offer(5,10000,0.5), offer(6,10000,0.1))
        assertEquals(listOf(3,1,2,4,5), rankAuctionOffers(rows).map { it.item.itemId })
    }

    @Test fun gearStoryNeedsTwoObservationsAndStaysCharacterScoped() {
        fun record(c: ForeverCharacter, time: Long) = SavedArmoryProfileRecord("url","en",
            c.id, c, lastSuccessfulImportMs = time)
        val key = CampfireMemory.key(hero)
        val first = emptyMap<String, CampfireMemory>().observe(record(hero,1))
        assertTrue(first.getValue(key).changes.isEmpty())
        val next = hero.copy(equippedItems = listOf(ring.copy(itemId = 2, name = "New ring")))
        val second = first.observe(record(next,2))
        assertEquals("New ring", second.getValue(key).changes.single().name)
        assertNull(second.getValue(key).gearDps(SimConfig()))
        assertEquals(second, second.observe(record(hero,1)))
        val alt = next.copy(id = "alt", name = "Other")
        assertTrue(second.observe(record(alt,3)).getValue(CampfireMemory.key(alt)).changes.isEmpty())
        assertTrue(second.observe(record(next,4)).getValue(key).changes.isEmpty())
    }
}
