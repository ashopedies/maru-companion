package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.UpgradeScanResult
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.buildUpgradeOfferSheetData
import com.example.ui.theme.MaruTheme

/**
 * Clearly labeled sample fixtures exclusively for Android Studio Compose Previews.
 * These are synthetic preview fixtures — never live Blizzard Armory or AHledger responses.
 */
internal object CampfirePreviewSamples {
    const val SAMPLE_NOW_MS = 1_736_000_000_000L

    val sampleShaman = ForeverCharacter(
        id = "sample-shaman-1",
        name = "Torka (Sample)",
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 42,
        averageItemLevel = 44,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.MAIN_HAND,
                itemId = 10823,
                name = "Vanquisher's Sword",
                itemLevel = 42,
                rarity = ItemRarity.RARE,
                enchantName = "Fiery Weapon",
                stats = CharacterStats(attackPower = 28.0, weaponDps = 28.4)
            ),
            EquippedSlotItem(
                slot = GearSlot.BACK,
                itemId = 10776,
                name = "Silky Spider Cape",
                itemLevel = 39,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(agility = 6.0, stamina = 5.0, armor = 28.0)
            )
        ),
        updatedAtEpochMs = SAMPLE_NOW_MS - 35 * 60_000L
    )

    val sampleShamanAxeOffer = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = 13006,
            name = "Mass of McGowan",
            slot = GearSlot.MAIN_HAND,
            itemLevel = 48,
            requiredLevel = 42,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House (BoE)",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN, WowClass.WARRIOR, WowClass.ROGUE),
            expectedOutscaleLevel = 54,
            stats = CharacterStats(strength = 10.0, stamina = 10.0, weaponDps = 36.2)
        ),
        currentItemName = "Vanquisher's Sword",
        metricDelta = 24.6,
        pctGain = 11.4,
        metricUnit = "pts",
        longevityLabel = "Lasts to lvl 54",
        ahPriceCopper = 485_000L,
        copperPerDps = 19_715L
    )

    val sampleShamanSecondaryOffer = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = 13032,
            name = "Stoneshell Guard",
            slot = GearSlot.OFF_HAND,
            itemLevel = 47,
            requiredLevel = 42,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House (BoE)",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.SHAMAN, WowClass.WARRIOR),
            expectedOutscaleLevel = 53,
            stats = CharacterStats(stamina = 12.0, strength = 6.0, armor = 1640.0)
        ),
        currentItemName = "Empty Off Hand",
        metricDelta = 15.2,
        pctGain = 7.1,
        metricUnit = "pts",
        longevityLabel = "Lasts to lvl 53",
        ahPriceCopper = 290_000L,
        copperPerDps = 19_078L
    )

    val samplePriest = ForeverCharacter(
        id = "sample-priest-1",
        name = "Mirael (Sample)",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.ALLIANCE,
        wowClass = WowClass.PRIEST,
        spec = "Shadow",
        level = 24,
        averageItemLevel = 23,
        sourceType = CharacterSourceType.WOWSIMS_IMPORT,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.RANGED,
                itemId = 11288,
                name = "Greater Magic Wand",
                itemLevel = 18,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(weaponDps = 17.5)
            )
        ),
        updatedAtEpochMs = SAMPLE_NOW_MS - 18 * 60_000L
    )

    val samplePriestWandOffer = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = 5246,
            name = "Excavation Rod",
            slot = GearSlot.RANGED,
            itemLevel = 26,
            requiredLevel = 21,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House (BoE)",
            bossOrQuestName = "World Drop",
            suitableClasses = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK),
            expectedOutscaleLevel = 34,
            stats = CharacterStats(intellect = 4.0, spirit = 5.0, weaponDps = 27.9)
        ),
        currentItemName = "Greater Magic Wand",
        metricDelta = 19.4,
        pctGain = 14.8,
        metricUnit = "pts",
        longevityLabel = "Lasts to lvl 34",
        ahPriceCopper = 68_500L,
        copperPerDps = 3_530L
    )

    val sampleGermanLongOffer = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = 14136,
            name = "Verzauberter Runenstoffumhang des unermüdlichen Schamanen",
            slot = GearSlot.BACK,
            itemLevel = 47,
            requiredLevel = 42,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House (BoE)",
            bossOrQuestName = "Tailoring / AH",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 55,
            stats = CharacterStats(agility = 12.0, stamina = 11.0, intellect = 6.0, armor = 44.0)
        ),
        currentItemName = "Silky Spider Cape",
        metricDelta = 18.9,
        pctGain = 8.4,
        metricUnit = "pts",
        longevityLabel = "Lasts to lvl 55",
        ahPriceCopper = 1_245_000L,
        copperPerDps = 65_873L
    )

    private fun sampleMarketQuote(
        itemId: Int,
        name: String,
        priceCopper: Long,
        ageMinutes: Long,
        ruleset: WowRuleset = WowRuleset.PvP
    ): MarketItemSnapshot =
        MarketItemSnapshot(
            itemId = itemId,
            name = name,
            category = "Gear",
            rarity = ItemRarity.RARE,
            minBuyoutCopper = priceCopper,
            marketAvg7dCopper = (priceCopper * 1.15).toLong(),
            quantity = 4,
            volatilityPct = 8.5,
            pctVsAvg = -13.0,
            dealScore = null,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = ruleset,
            observedAtEpochMs = SAMPLE_NOW_MS - ageMinutes * 60_000L,
            sourceLabel = "Sample AHledger fixture"
        )

    fun quietShamanState(): MaruUiState = MaruUiState(
        selectedTab = MaruTab.CAMPFIRE,
        region = WowRegion.EU,
        ruleset = WowRuleset.PvP,
        faction = WowFaction.HORDE,
        characters = listOf(sampleShaman, samplePriest),
        activeCharacter = sampleShaman,
        mainCharacterId = sampleShaman.id,
        marketLastSyncedMs = SAMPLE_NOW_MS - 14 * 60_000L,
        isLiveMarketApi = true,
        sessionSummary = CampfireSync(
            gear = sampleShaman,
            previousGear = sampleShaman,
            checked = SAMPLE_NOW_MS - 14 * 60_000L,
            gearObserved = SAMPLE_NOW_MS - 14 * 60_000L,
            lines = listOf(
                "Quiet camp for Torka (Sample)",
                "No confirmed gear or level changes since last sync."
            )
        ),
        campfireMemory = CampfireMemory(
            latest = sampleShaman,
            previous = sampleShaman,
            observed = SAMPLE_NOW_MS - 14 * 60_000L
        )
    )

    fun shamanAhFindState(): MaruUiState {
        val offers = listOf(sampleShamanAxeOffer, sampleShamanSecondaryOffer)
        val q1 = sampleMarketQuote(13006, "Mass of McGowan", 485_000L, 12)
        val q2 = sampleMarketQuote(13032, "Stoneshell Guard", 290_000L, 12)
        return quietShamanState().copy(
            marketItems = mapOf(q1.itemId to q1, q2.itemId to q2),
            ahUpgradeScan = UpgradeScanResult(
                observed = SAMPLE_NOW_MS - 12 * 60_000L,
                scored = 248,
                positive = 14,
                skipReasons = emptyMap(),
                offers = offers,
                refreshFailed = false,
                profileLabel = "Enhancement (Leveling)",
                allRankedOffers = offers
            ),
            isAhUpgradeScanFromFullIndex = true,
            campfireGearFinds = offers
        )
    }

    fun priestWandState(): MaruUiState {
        val wandQuote = sampleMarketQuote(5246, "Excavation Rod", 68_500L, 9, WowRuleset.Normal)
        val offers = listOf(samplePriestWandOffer)
        return MaruUiState(
            selectedTab = MaruTab.CAMPFIRE,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.ALLIANCE,
            characters = listOf(samplePriest, sampleShaman),
            activeCharacter = samplePriest,
            mainCharacterId = sampleShaman.id,
            marketLastSyncedMs = SAMPLE_NOW_MS - 9 * 60_000L,
            isLiveMarketApi = true,
            marketItems = mapOf(wandQuote.itemId to wandQuote),
            ahUpgradeScan = UpgradeScanResult(
                observed = SAMPLE_NOW_MS - 9 * 60_000L,
                scored = 192,
                positive = 9,
                skipReasons = emptyMap(),
                offers = offers,
                refreshFailed = false,
                profileLabel = "Shadow (Wand leveling)",
                allRankedOffers = offers
            ),
            isAhUpgradeScanFromFullIndex = true,
            campfireGearFinds = offers
        )
    }

    fun offlineState(): MaruUiState = quietShamanState().copy(
        isLiveMarketApi = false,
        marketLastSyncedMs = SAMPLE_NOW_MS - 3 * 3_600_000L,
        marketSourceSummary = "Offline cached snapshot",
        ahUpgradeScan = UpgradeScanResult(
            observed = SAMPLE_NOW_MS - 3 * 3_600_000L,
            scored = 140,
            positive = 6,
            skipReasons = emptyMap(),
            offers = listOf(sampleShamanAxeOffer),
            refreshFailed = true,
            profileLabel = "Enhancement (Cached)",
            allRankedOffers = listOf(sampleShamanAxeOffer)
        ),
        campfireGearFinds = listOf(sampleShamanAxeOffer)
    )

    fun narrowGermanLongState(): MaruUiState {
        val quote = sampleMarketQuote(14136, sampleGermanLongOffer.item.name, 1_245_000L, 22)
        val offers = listOf(sampleGermanLongOffer)
        return shamanAhFindState().copy(
            marketItems = mapOf(quote.itemId to quote),
            ahUpgradeScan = UpgradeScanResult(
                observed = SAMPLE_NOW_MS - 22 * 60_000L,
                scored = 248,
                positive = 11,
                skipReasons = emptyMap(),
                offers = offers,
                refreshFailed = false,
                profileLabel = "Enhancement (Leveling)",
                allRankedOffers = offers
            ),
            campfireGearFinds = offers
        )
    }
}

@Composable
private fun CampfirePreviewHarness(
    uiState: MaruUiState,
    initialPrompt: CampfirePromptMode? = null,
    isOfflineOverride: Boolean = false
) {
    MaruTheme(
        darkTheme = true,
        useClassColor = false,
        activeClass = uiState.activeCharacter?.wowClass
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            CampfireScreen(
                uiState = uiState,
                onNavigateTab = {},
                onOpenGold = {},
                onPreviewFixInSim = { _, _ -> },
                onInspectMarketItem = {},
                onOpenQuickPriceCheck = {},
                initialPrompt = initialPrompt,
                reducedMotionOverride = true,
                isOfflineOverride = isOfflineOverride,
                nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
            )
        }
    }
}

@Preview(
    name = "Quiet Campfire (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 412,
    heightDp = 892
)
@Composable
fun QuietCampfireSamplePreview() {
    CampfirePreviewHarness(
        uiState = CampfirePreviewSamples.quietShamanState(),
        initialPrompt = null
    )
}

@Preview(
    name = "Shaman AH Find (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 412,
    heightDp = 892
)
@Composable
fun ShamanAhFindSamplePreview() {
    CampfirePreviewHarness(
        uiState = CampfirePreviewSamples.shamanAhFindState(),
        initialPrompt = CampfirePromptMode.FIND_SOMETHING
    )
}

@Preview(
    name = "Priest Wand Find (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 412,
    heightDp = 892
)
@Composable
fun PriestWandFindSamplePreview() {
    CampfirePreviewHarness(
        uiState = CampfirePreviewSamples.priestWandState(),
        initialPrompt = CampfirePromptMode.FIND_SOMETHING
    )
}

@Preview(
    name = "Offline Campfire (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 412,
    heightDp = 892
)
@Composable
fun OfflineCampfireSamplePreview() {
    CampfirePreviewHarness(
        uiState = CampfirePreviewSamples.offlineState(),
        initialPrompt = null,
        isOfflineOverride = true
    )
}

@Preview(
    name = "Narrow German Large Text (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 320,
    heightDp = 1280,
    fontScale = 1.45f
)
@Composable
fun NarrowGermanLargeTextSamplePreview() {
    CampfirePreviewHarness(
        uiState = CampfirePreviewSamples.narrowGermanLongState(),
        initialPrompt = CampfirePromptMode.FIND_SOMETHING
    )
}

@Preview(
    name = "Offline Item Sheet (Sample)",
    showBackground = true,
    backgroundColor = 0xFF14110E,
    widthDp = 412,
    heightDp = 820
)
@Composable
fun OfflineItemSheetSamplePreview() {
    val sheetData = buildUpgradeOfferSheetData(
        offer = CampfirePreviewSamples.sampleShamanAxeOffer,
        character = CampfirePreviewSamples.sampleShaman,
        marketPoolLabel = "EU PvP Horde",
        observedAtEpochMs = CampfirePreviewSamples.SAMPLE_NOW_MS - 12 * 60_000L,
        profileLabel = "Enhancement (Leveling)",
        isOfflineOrCached = false,
        nowMs = CampfirePreviewSamples.SAMPLE_NOW_MS
    )
    MaruTheme(
        darkTheme = true,
        useClassColor = false,
        activeClass = WowClass.SHAMAN
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            MaruItemDetailSheetContent(
                data = sheetData,
                showCompare = false,
                onToggleCompare = {},
                onClose = {}
            )
        }
    }
}
