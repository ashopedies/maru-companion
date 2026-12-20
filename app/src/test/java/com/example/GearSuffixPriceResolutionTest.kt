package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import com.example.data.AuctionatorLuaParser
import com.example.data.AuctionatorPriceBook
import com.example.data.AuctionatorPriceEntry
import com.example.data.ContentResolverSavedVariablesReader
import com.example.data.GearPriceMatchPrecision
import com.example.data.GearPriceResolver
import com.example.data.GearPriceSource
import com.example.data.SavedVariablesReadResult
import com.example.data.UpgradeScanResult
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemAcquireType
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.RandomSuffixRollConfidence
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.SimScreen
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class GearSuffixPriceResolutionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val nowMs = 1_796_600_000_000L
    private val minuteMs = 60_000L
    private val hourMs = 60L * minuteMs
    private val dayMs = 24L * hourMs

    private fun testShaman(): ForeverCharacter = ForeverCharacter(
        id = "drug_freeyth_lv54",
        name = "Drug Freeyth",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 54,
        averageItemLevel = 54,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.FEET,
                itemId = 61920,
                name = "Southsea Mojo Boots",
                itemLevel = 47,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(armor = 85.0, stamina = 5.0, spirit = 10.0)
            ),
            EquippedSlotItem(
                slot = GearSlot.HEAD,
                itemId = 61921,
                name = "Worn Leather Cap",
                itemLevel = 45,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(armor = 90.0, stamina = 4.0)
            )
        )
    )

    private fun suffixBootsOffer(
        itemId: Int = 10222,
        ahPriceCopper: Long = 10_000L
    ): UpgradeCandidateResult = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = itemId,
            name = "Nightshade Boots",
            slot = GearSlot.FEET,
            itemLevel = 59,
            requiredLevel = 54,
            rarity = ItemRarity.UNCOMMON,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Random suffix roll · check AH",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(armor = 110.0, strength = 14.0, intellect = 14.0),
            armorType = ArmorType.LEATHER
        ),
        currentItemName = "Southsea Mojo Boots",
        metricDelta = 12.2,
        pctGain = 18.0,
        metricUnit = "pts",
        longevityLabel = "Strength +7.00 pts\nIntellect +5.20 pts\nObserved on Forever AH · verify suffix before buying\nBest roll: of the Gorilla (+12.2 pts · +14 Str / +14 Int)",
        ahPriceCopper = ahPriceCopper,
        copperPerDps = null,
        equippedScore = 67.8,
        candidateScore = 80.0,
        isRandomSuffixRollEstimate = true,
        randomSuffixConfidence = RandomSuffixRollConfidence.OBSERVED_FOREVER_POOL,
        evaluatedSuffixLabel = "of the Gorilla"
    )

    private fun baseHelmOffer(
        itemId: Int = 70001,
        ahPriceCopper: Long = 50_000L
    ): UpgradeCandidateResult = UpgradeCandidateResult(
        item = CatalogItem(
            itemId = itemId,
            name = "Helm of Valor",
            slot = GearSlot.HEAD,
            itemLevel = 58,
            requiredLevel = 54,
            rarity = ItemRarity.RARE,
            acquireType = ItemAcquireType.AH_BOE,
            sourceLocation = "Auction House",
            bossOrQuestName = "Auction snapshot",
            suitableClasses = setOf(WowClass.SHAMAN),
            expectedOutscaleLevel = 60,
            stats = CharacterStats(armor = 240.0, strength = 15.0, stamina = 16.0, agility = 9.0),
            armorType = ArmorType.MAIL
        ),
        currentItemName = "Worn Leather Cap",
        metricDelta = 16.0,
        pctGain = 22.0,
        metricUnit = "pts",
        longevityLabel = "Strength +10.00 pts\nAgility +6.00 pts",
        ahPriceCopper = ahPriceCopper,
        copperPerDps = null,
        equippedScore = 72.0,
        candidateScore = 88.0,
        isRandomSuffixRollEstimate = false
    )

    private fun ahLedgerSnapshot(
        itemId: Int,
        name: String,
        copper: Long,
        observedAtMs: Long
    ) = MarketItemSnapshot(
        itemId = itemId,
        name = name,
        category = "Armor",
        rarity = ItemRarity.UNCOMMON,
        minBuyoutCopper = copper,
        marketAvg7dCopper = copper,
        quantity = 2,
        volatilityPct = 5.0,
        pctVsAvg = 0.0,
        dealScore = null,
        provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
        observedRegion = WowRegion.EU,
        observedRuleset = WowRuleset.Normal,
        observedAtEpochMs = observedAtMs,
        sourceLabel = "AHledger"
    )

    @Test
    fun `suffix green prefers exact Auctionator suffix price while base item keeps AHLedger`() {
        val market = mapOf(
            10222 to ahLedgerSnapshot(10222, "Nightshade Boots", 10_000L, nowMs - 30L * minuteMs),
            70001 to ahLedgerSnapshot(70001, "Helm of Valor", 50_000L, nowMs - 30L * minuteMs)
        )
        val book = AuctionatorPriceBook(
            entries = mapOf(
                "gr:10222:of the Gorilla" to AuctionatorPriceEntry(
                    key = "gr:10222:of the Gorilla",
                    itemId = 10222,
                    unitCopper = 25_000L,
                    suffix = "of the Gorilla",
                    observedAtEpochMs = nowMs - 2L * hourMs,
                    origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE
                ),
                "70001" to AuctionatorPriceEntry(
                    key = "70001",
                    itemId = 70001,
                    unitCopper = 40_000L,
                    observedAtEpochMs = nowMs - 10L * minuteMs,
                    origin = AuctionatorPriceEntry.ORIGIN_PRICE_DATABASE
                )
            ),
            syncedAtMs = nowMs - 5L * minuteMs
        )

        val suffixResolved = GearPriceResolver.resolve(
            offer = suffixBootsOffer(),
            marketItems = market,
            scanObservedMs = nowMs - 30L * minuteMs,
            auctionatorBook = book
        )
        assertNotNull(suffixResolved)
        assertEquals(GearPriceSource.AUCTIONATOR, suffixResolved!!.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, suffixResolved.precision)
        assertEquals(25_000L, suffixResolved.copper)
        assertEquals("Auctionator · suffix · 2h ago", suffixResolved.formatMetaLabel(nowMs))
        assertEquals("2h ago", suffixResolved.formatPriceColumnAge(nowMs))

        val baseResolved = GearPriceResolver.resolve(
            offer = baseHelmOffer(),
            marketItems = market,
            scanObservedMs = nowMs - 30L * minuteMs,
            auctionatorBook = book
        )
        assertNotNull(baseResolved)
        assertEquals(GearPriceSource.AHLEDGER, baseResolved!!.source)
        assertEquals(GearPriceMatchPrecision.BASE, baseResolved.precision)
        assertEquals(50_000L, baseResolved.copper)
        assertEquals("AHLedger · 30m ago", baseResolved.formatMetaLabel(nowMs))
    }

    @Test
    fun `exact-suffix AHLedger price takes precedence over exact-suffix Auctionator price`() {
        val market = mapOf(
            10222 to ahLedgerSnapshot(10222, "Nightshade Boots of the Gorilla", 18_000L, nowMs - hourMs)
        )
        val book = AuctionatorPriceBook(
            entries = mapOf(
                "gr:10222:of the Gorilla" to AuctionatorPriceEntry(
                    key = "gr:10222:of the Gorilla",
                    itemId = 10222,
                    unitCopper = 25_000L,
                    suffix = "of the Gorilla",
                    observedAtEpochMs = nowMs - 15L * minuteMs
                )
            ),
            syncedAtMs = nowMs
        )

        val resolved = GearPriceResolver.resolve(
            offer = suffixBootsOffer(ahPriceCopper = 18_000L),
            marketItems = market,
            scanObservedMs = nowMs - hourMs,
            auctionatorBook = book,
            ahLedgerHasExactSuffixPrice = true
        )
        assertNotNull(resolved)
        assertEquals(GearPriceSource.AHLEDGER, resolved!!.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, resolved.precision)
        assertEquals(18_000L, resolved.copper)
        assertEquals("AHLedger · suffix · 1h ago", resolved.formatMetaLabel(nowMs))
    }

    @Test
    fun `different suffix in Auctionator falls back to base AHLedger price labeled as base`() {
        val market = mapOf(
            10222 to ahLedgerSnapshot(10222, "Nightshade Boots", 10_000L, nowMs - hourMs)
        )
        val book = AuctionatorPriceBook(
            entries = mapOf(
                "gr:10222:of the Tiger" to AuctionatorPriceEntry(
                    key = "gr:10222:of the Tiger",
                    itemId = 10222,
                    unitCopper = 35_000L,
                    suffix = "of the Tiger",
                    observedAtEpochMs = nowMs - 15L * minuteMs
                )
            ),
            syncedAtMs = nowMs
        )

        val resolved = GearPriceResolver.resolve(
            offer = suffixBootsOffer(),
            marketItems = market,
            scanObservedMs = nowMs - hourMs,
            auctionatorBook = book
        )
        assertNotNull(resolved)
        assertEquals(GearPriceSource.AHLEDGER, resolved!!.source)
        assertEquals(GearPriceMatchPrecision.BASE, resolved.precision)
        assertEquals(10_000L, resolved.copper)
        assertEquals("AHLedger · base · 1h ago", resolved.formatMetaLabel(nowMs))
    }

    @Test
    fun `missing Auctionator timestamp renders age unknown instead of global scan age`() {
        val book = AuctionatorPriceBook(
            entries = mapOf(
                "gr:10222:of the Gorilla" to AuctionatorPriceEntry(
                    key = "gr:10222:of the Gorilla",
                    itemId = 10222,
                    unitCopper = 22_000L,
                    suffix = "of the Gorilla",
                    observedAtEpochMs = null
                )
            ),
            syncedAtMs = nowMs - 10L * minuteMs
        )

        val resolved = GearPriceResolver.resolve(
            offer = suffixBootsOffer(),
            marketItems = mapOf(10222 to ahLedgerSnapshot(10222, "Nightshade Boots", 10_000L, nowMs - 30L * minuteMs)),
            scanObservedMs = nowMs - 30L * minuteMs,
            auctionatorBook = book
        )
        assertNotNull(resolved)
        assertEquals(GearPriceSource.AUCTIONATOR, resolved!!.source)
        assertEquals("Auctionator · suffix · age unknown", resolved.formatMetaLabel(nowMs))
        assertEquals("age unknown", resolved.formatPriceColumnAge(nowMs))
    }

    @Test
    fun `Gear screen renders Auctionator source, suffix precision, and entry age on suffix row while base keeps AHLedger`() {
        val hero = testShaman()
        val boots = suffixBootsOffer(itemId = 10222, ahPriceCopper = 10_000L)
        val helm = baseHelmOffer(itemId = 70001, ahPriceCopper = 50_000L)
        val untimedBoots = suffixBootsOffer(itemId = 10223, ahPriceCopper = 12_000L).copy(
            item = boots.item.copy(itemId = 10223, name = "Bandit Boots"),
            evaluatedSuffixLabel = "of the Tiger"
        )
        val market = mapOf(
            10222 to ahLedgerSnapshot(10222, "Nightshade Boots", 10_000L, nowMs - 30L * minuteMs),
            10223 to ahLedgerSnapshot(10223, "Bandit Boots", 12_000L, nowMs - 30L * minuteMs),
            70001 to ahLedgerSnapshot(70001, "Helm of Valor", 50_000L, nowMs - 30L * minuteMs)
        )
        val book = AuctionatorPriceBook(
            entries = mapOf(
                "gr:10222:of the Gorilla" to AuctionatorPriceEntry(
                    key = "gr:10222:of the Gorilla",
                    itemId = 10222,
                    unitCopper = 25_000L,
                    suffix = "of the Gorilla",
                    observedAtEpochMs = nowMs - 3L * dayMs
                ),
                "gr:10223:of the Tiger" to AuctionatorPriceEntry(
                    key = "gr:10223:of the Tiger",
                    itemId = 10223,
                    unitCopper = 30_000L,
                    suffix = "of the Tiger",
                    observedAtEpochMs = null
                ),
                "70001" to AuctionatorPriceEntry(
                    key = "70001",
                    itemId = 70001,
                    unitCopper = 40_000L,
                    observedAtEpochMs = nowMs - 10L * minuteMs
                )
            ),
            syncedAtMs = nowMs - 5L * minuteMs
        )
        val scan = UpgradeScanResult(
            observed = nowMs - 30L * minuteMs,
            scored = 1,
            positive = 1,
            skipReasons = mapOf("Random suffix / unfixed stats" to 2),
            offers = listOf(helm),
            refreshFailed = false,
            allRankedOffers = listOf(helm),
            unverifiedOffers = listOf(boots, untimedBoots),
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, market)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market,
                                auctionatorPriceBook = book,
                                isLiveMarketApi = true
                            ),
                            listState = LazyListState(),
                            nowMs = nowMs,
                            onOpenArmory = {},
                            onScanAhUpgrades = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Suffix item with Auctionator timestamp renders Auctionator · suffix · 3d ago (not global 30m scan time).
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNode(
            hasTestTag("gear_price_source_meta_10222") and hasText("Auctionator · suffix · 3d ago"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Suffix item without Auctionator timestamp renders Auctionator · suffix · age unknown.
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10223"))
        composeRule.onNode(
            hasTestTag("gear_price_source_meta_10223") and hasText("Auctionator · suffix · age unknown"),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // Base item stays on AHLedger with its 30m ago timestamp.
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_70001"))
        composeRule.onNode(
            hasTestTag("gear_price_source_meta_70001") and hasText("AHLedger · 30m ago"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_70001")) and hasText("AHLedger · 30m ago"),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun `real AUCTIONATOR_PRICE_DATABASE suffix key shapes resolve to Auctionator suffix with entry age`() {
        val twoHoursAgoSec = (nowMs - 2L * hourMs) / 1000L
        val threeDaysAgoSec = (nowMs - 3L * dayMs) / 1000L
        val lua = """
            AUCTIONATOR_SAVEDVARS = { TimeOfLastBrowseScan = $threeDaysAgoSec }
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["Realm_Horde"] = {
                    ["4083"] = { m = 10000, time = $twoHoursAgoSec },
                    ["Blackforge Gauntlets of the Gorilla"] = { mr = 45000, id = "4083:1195:0", time = $twoHoursAgoSec },
                    ["gr:10279:Gorilla"] = { m = 34000, time = $twoHoursAgoSec },
                    ["g:12446:of the Gorilla:55"] = { m = 52000, time = $twoHoursAgoSec },
                    ["gr:10222:1195"] = { m = 28000, time = $twoHoursAgoSec },
                    ["|cff1eff00|Hitem:4084:0:0:0:0:0:-18:0:54|h[Heavy Gauntlets of the Gorilla]|h|r"] = { m = 39000, time = $twoHoursAgoSec },
                    ["gr:10223:-18"] = { m = 29000 },
                    ["gr:9999:777"] = { m = 15000, time = $twoHoursAgoSec },
                    ["70001"] = { m = 40000, time = $twoHoursAgoSec },
                },
            }
        """.trimIndent()

        val parsed = AuctionatorLuaParser.parse(lua)
        assertEquals("of the Gorilla", parsed.suffixIdLabels["1195"])
        assertEquals("of the Gorilla", parsed.suffixIdLabels["-18"])
        val book = parsed.toPriceBook(syncedAtMs = nowMs)

        val market = mapOf(
            4083 to ahLedgerSnapshot(4083, "Blackforge Gauntlets", 10_000L, nowMs - 15L * minuteMs),
            10279 to ahLedgerSnapshot(10279, "Bonelink Gauntlets", 11_000L, nowMs - 15L * minuteMs),
            12446 to ahLedgerSnapshot(12446, "Elegant Circlet", 12_000L, nowMs - 15L * minuteMs),
            10222 to ahLedgerSnapshot(10222, "Nightshade Boots", 9_000L, nowMs - 15L * minuteMs),
            10223 to ahLedgerSnapshot(10223, "Bandit Boots", 9_500L, nowMs - 15L * minuteMs),
            9999 to ahLedgerSnapshot(9999, "Mystery Boots", 8_000L, nowMs - 15L * minuteMs),
            70001 to ahLedgerSnapshot(70001, "Helm of Valor", 50_000L, nowMs - 15L * minuteMs)
        )

        fun suffixOffer(id: Int, name: String) = suffixBootsOffer(itemId = id, ahPriceCopper = market.getValue(id).minBuyoutCopper!!).copy(
            item = suffixBootsOffer().item.copy(itemId = id, name = name),
            evaluatedSuffixLabel = "of the Gorilla"
        )

        // Legacy named entry ["Blackforge Gauntlets of the Gorilla"] = { mr = 45000, id = "4083:1195:0" }
        val legacyResolved = GearPriceResolver.resolve(
            offer = suffixOffer(4083, "Blackforge Gauntlets"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, legacyResolved.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, legacyResolved.precision)
        assertEquals(45_000L, legacyResolved.copper)
        assertEquals("Auctionator · suffix · 2h ago", legacyResolved.formatMetaLabel(nowMs))

        // Bare suffix token gr:10279:Gorilla
        val bareResolved = GearPriceResolver.resolve(
            offer = suffixOffer(10279, "Bonelink Gauntlets"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, bareResolved.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, bareResolved.precision)
        assertEquals(34_000L, bareResolved.copper)
        assertEquals("Auctionator · suffix · 2h ago", bareResolved.formatMetaLabel(nowMs))

        // g: prefix with text suffix and trailing :ilvl modifier
        val gResolved = GearPriceResolver.resolve(
            offer = suffixOffer(12446, "Elegant Circlet"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, gResolved.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, gResolved.precision)
        assertEquals(52_000L, gResolved.copper)
        assertEquals("Auctionator · suffix · 2h ago", gResolved.formatMetaLabel(nowMs))

        // Numeric suffixId resolved via observed legacy mapping (1195 -> "of the Gorilla")
        val numericResolved = GearPriceResolver.resolve(
            offer = suffixOffer(10222, "Nightshade Boots"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, numericResolved.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, numericResolved.precision)
        assertEquals(28_000L, numericResolved.copper)
        assertEquals("Auctionator · suffix · 2h ago", numericResolved.formatMetaLabel(nowMs))

        // Negative numeric suffixId resolved via observed itemLink mapping (-18 -> "of the Gorilla") with scan-time fallback
        val negativeNumericResolved = GearPriceResolver.resolve(
            offer = suffixOffer(10223, "Bandit Boots"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, negativeNumericResolved.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, negativeNumericResolved.precision)
        assertEquals(29_000L, negativeNumericResolved.copper)
        assertEquals("Auctionator · suffix · 3d ago", negativeNumericResolved.formatMetaLabel(nowMs))

        // Unmapped numeric suffixId never guesses: falls back to AHLedger · base with diagnostic reason.
        val unmappedResolved = GearPriceResolver.resolve(
            offer = suffixOffer(9999, "Mystery Boots"),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AHLEDGER, unmappedResolved.source)
        assertEquals(GearPriceMatchPrecision.BASE, unmappedResolved.precision)
        assertEquals("AHLedger · base · 15m ago", unmappedResolved.formatMetaLabel(nowMs))
        assertEquals(
            "unmapped_numeric_suffix_id:gr:9999:777",
            GearPriceResolver.diagnoseSuffixMiss(book, 9999, "of the Gorilla")
        )

        // Base (non-suffix) item keeps AHLedger > Auctionator.
        val baseResolved = GearPriceResolver.resolve(
            offer = baseHelmOffer(70001, 50_000L),
            marketItems = market,
            scanObservedMs = nowMs - 15L * minuteMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AHLEDGER, baseResolved.source)
        assertEquals(50_000L, baseResolved.copper)
        assertEquals("AHLedger · 15m ago", baseResolved.formatMetaLabel(nowMs))
    }

    @Test
    fun `serialized CBOR AUCTIONATOR_PRICE_DATABASE resolves Blackforge Bonelink and Elegant Gorilla greens to Auctionator suffix`() {
        val scanDay = ((nowMs - 2L * dayMs) / 1000L - AuctionatorLuaParser.SCAN_DAY_0_EPOCH_SECONDS) / 86_400L
        val expectedObservedMs = (AuctionatorLuaParser.SCAN_DAY_0_EPOCH_SECONDS + scanDay * 86_400L) * 1000L
        val testNowMs = expectedObservedMs + 2L * dayMs

        fun cborHeader(major: Int, value: Long): ByteArray {
            val out = ByteArrayOutputStream(9)
            val prefix = major shl 5
            when {
                value < 24L -> out.write(prefix or value.toInt())
                value <= 0xFFL -> {
                    out.write(prefix or 24)
                    out.write(value.toInt())
                }
                value <= 0xFFFFL -> {
                    out.write(prefix or 25)
                    out.write((value ushr 8).toInt() and 0xFF)
                    out.write(value.toInt() and 0xFF)
                }
                else -> {
                    out.write(prefix or 26)
                    out.write((value ushr 24).toInt() and 0xFF)
                    out.write((value ushr 16).toInt() and 0xFF)
                    out.write((value ushr 8).toInt() and 0xFF)
                    out.write(value.toInt() and 0xFF)
                }
            }
            return out.toByteArray()
        }

        fun cborUint(v: Long): ByteArray = cborHeader(0, v)
        fun cborStr(s: String): ByteArray {
            val raw = s.toByteArray(Charsets.UTF_8)
            return ByteArrayOutputStream(raw.size + 5).apply {
                write(cborHeader(3, raw.size.toLong()))
                write(raw)
            }.toByteArray()
        }

        fun cborMap(vararg pairs: Pair<String, ByteArray>): ByteArray =
            ByteArrayOutputStream().apply {
                write(cborHeader(5, pairs.size.toLong()))
                for ((k, v) in pairs) {
                    write(cborStr(k))
                    write(v)
                }
            }.toByteArray()

        val dayKey = scanDay.toString()
        val cborPayload = cborMap(
            "EU Normal_Horde" to cborMap(
                "4083" to cborMap("m" to cborUint(10_000L), "l" to cborMap(dayKey to cborUint(10_000L))),
                "gr:4083:of the Gorilla" to cborMap(
                    "m" to cborUint(45_000L),
                    "h" to cborMap(dayKey to cborUint(45_000L)),
                    "l" to cborMap(dayKey to cborUint(45_000L))
                ),
                "gr:10279:des Gorillas" to cborMap(
                    "m" to cborUint(34_000L),
                    "l" to cborMap(dayKey to cborUint(34_000L))
                ),
                "gr:12446:of the Gorilla" to cborMap(
                    "l" to cborMap(dayKey to cborUint(52_000L)),
                    "h" to cborMap(dayKey to cborUint(56_000L))
                ),
                "70001" to cborMap("m" to cborUint(40_000L), "l" to cborMap(dayKey to cborUint(40_000L)))
            )
        )

        val escapedCbor = ByteArrayOutputStream(cborPayload.size * 2).apply {
            for (raw in cborPayload) {
                val b = raw.toInt() and 0xFF
                when (b) {
                    '\\'.code -> write("\\\\".toByteArray(Charsets.ISO_8859_1))
                    '"'.code -> write("\\\"".toByteArray(Charsets.ISO_8859_1))
                    '\n'.code -> write("\\n".toByteArray(Charsets.ISO_8859_1))
                    '\r'.code -> write("\\r".toByteArray(Charsets.ISO_8859_1))
                    in 0x00..0x1F, 0x7F -> write(String.format("\\%03d", b).toByteArray(Charsets.ISO_8859_1))
                    else -> write(b)
                }
            }
        }.toByteArray()

        val luaBytes = ByteArrayOutputStream().apply {
            write("AUCTIONATOR_PRICE_DATABASE = {\n  [\"__dbversion\"] = 8,\n  \"".toByteArray(Charsets.ISO_8859_1))
            write(escapedCbor)
            write("\",\n  [\"serialized\"] = true,\n}\n".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()

        val read = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = ByteArrayInputStream(luaBytes),
            resolvedName = "Auctionator.lua",
            lastModifiedEpochMs = testNowMs
        )
        assertTrue(read is SavedVariablesReadResult.Success)
        val parsed = (read as SavedVariablesReadResult.Success).snapshot.preParsedAuctionator!!
        assertFalse(parsed.serializedPriceDatabaseDetected)
        val book = parsed.toPriceBook(syncedAtMs = testNowMs)

        val ahObservedMs = testNowMs - 58L * minuteMs
        val market = mapOf(
            4083 to ahLedgerSnapshot(4083, "Blackforge Gauntlets", 10_000L, ahObservedMs),
            10279 to ahLedgerSnapshot(10279, "Bonelink Gauntlets", 11_000L, ahObservedMs),
            12446 to ahLedgerSnapshot(12446, "Elegant Circlet", 12_000L, ahObservedMs),
            70001 to ahLedgerSnapshot(70001, "Helm of Valor", 50_000L, ahObservedMs)
        )

        fun suffixOffer(id: Int, name: String) = suffixBootsOffer(itemId = id, ahPriceCopper = market.getValue(id).minBuyoutCopper!!).copy(
            item = suffixBootsOffer().item.copy(itemId = id, name = name),
            evaluatedSuffixLabel = "of the Gorilla"
        )

        val blackforge = GearPriceResolver.resolve(
            offer = suffixOffer(4083, "Blackforge Gauntlets"),
            displayItemName = "Blackforge Gauntlets of the Gorilla",
            marketItems = market,
            scanObservedMs = ahObservedMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, blackforge.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, blackforge.precision)
        assertEquals(45_000L, blackforge.copper)
        assertEquals("Auctionator · suffix · 2d ago", blackforge.formatMetaLabel(testNowMs))

        val bonelink = GearPriceResolver.resolve(
            offer = suffixOffer(10279, "Bonelink Gauntlets"),
            displayItemName = "Bonelink Gauntlets of the Gorilla",
            marketItems = market,
            scanObservedMs = ahObservedMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, bonelink.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, bonelink.precision)
        assertEquals(34_000L, bonelink.copper)
        assertEquals("Auctionator · suffix · 2d ago", bonelink.formatMetaLabel(testNowMs))

        val elegant = GearPriceResolver.resolve(
            offer = suffixOffer(12446, "Elegant Circlet"),
            displayItemName = "Elegant Circlet of the Gorilla",
            marketItems = market,
            scanObservedMs = ahObservedMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AUCTIONATOR, elegant.source)
        assertEquals(GearPriceMatchPrecision.SUFFIX, elegant.precision)
        assertEquals(52_000L, elegant.copper)
        assertEquals("Auctionator · suffix · 2d ago", elegant.formatMetaLabel(testNowMs))

        val helm = GearPriceResolver.resolve(
            offer = baseHelmOffer(70001, 50_000L),
            marketItems = market,
            scanObservedMs = ahObservedMs,
            auctionatorBook = book
        )!!
        assertEquals(GearPriceSource.AHLEDGER, helm.source)
        assertEquals(50_000L, helm.copper)
        assertEquals("AHLedger · 58m ago", helm.formatMetaLabel(testNowMs))
    }

    @Test
    fun `gear tab shows honest diagnostic note when packed v8 PvE Horde has unmapped numeric suffix IDs or undecodable blob`() {
        val hero = sampleShaman()
        val boots = suffixBootsOffer(itemId = 4083, ahPriceCopper = 10_000L).copy(
            item = suffixBootsOffer().item.copy(itemId = 4083, name = "Blackforge Gauntlets"),
            evaluatedSuffixLabel = "of the Gorilla"
        )
        val market = mapOf(
            4083 to ahLedgerSnapshot(4083, "Blackforge Gauntlets", 10_000L, nowMs - 58L * minuteMs)
        )
        val numericOnlyBook = AuctionatorPriceBook(
            entries = mapOf(
                "gr:4083:946" to AuctionatorPriceEntry(
                    key = "gr:4083:946",
                    itemId = 4083,
                    unitCopper = 45_000L,
                    suffix = "946",
                    observedAtEpochMs = nowMs - 2L * dayMs
                )
            ),
            syncedAtMs = nowMs - 5L * minuteMs,
            serializedPriceDatabaseDetected = false
        )
        val scan = UpgradeScanResult(
            observed = nowMs - 58L * minuteMs,
            scored = 0,
            positive = 0,
            skipReasons = mapOf("Random suffix / unfixed stats" to 1),
            offers = emptyList(),
            refreshFailed = false,
            allRankedOffers = emptyList(),
            unverifiedOffers = listOf(boots),
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(hero, config, market)

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = hero,
                                characters = listOf(hero),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketItems = market,
                                auctionatorPriceBook = numericOnlyBook,
                                isLiveMarketApi = true
                            ),
                            listState = LazyListState(),
                            nowMs = nowMs,
                            onOpenArmory = {},
                            onScanAhUpgrades = {}
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(
            hasTestTag("gear_auctionator_suffix_diagnostic") and
                hasText("numeric gr: suffix IDs", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_4083"))
        composeRule.onNode(
            hasTestTag("gear_price_source_meta_4083") and hasText("AHLedger · base · 58m ago"),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }
}
