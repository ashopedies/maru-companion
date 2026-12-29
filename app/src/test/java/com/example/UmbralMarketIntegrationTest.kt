package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AuctionUpgradeScan
import com.example.data.MarketRefreshDiagnostics
import com.example.data.MarketRefreshOutcome
import com.example.data.UmbralMarketClient
import com.example.data.UpgradeScanResult
import com.example.data.filterCampfireGearFinds
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MarketPriceObservationInput
import com.example.data.local.MaruLocalDatabase
import com.example.data.local.RoomMarketHistoryStore
import com.example.domain.ArmorType
import com.example.domain.CatalogItem
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearMarketComparison
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeSourceFilter
import com.example.domain.HistoricalPricePoint
import com.example.domain.ItemAcquireType
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.PriceMeasure
import com.example.domain.QuoteProvenance
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.gainPerGold
import com.example.domain.isUmbralHistoryKey
import com.example.domain.marketHistoryKey
import com.example.domain.marketHistoryLabel
import com.example.ui.MaruUiState
import com.example.ui.components.BaseItemFacts
import com.example.ui.components.ItemMarketQuoteFacts
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.MaruItemDetailSheetContent
import com.example.ui.components.MaruItemSheetData
import com.example.ui.components.MaruMascotContext
import com.example.ui.screens.AuctionsScreen
import com.example.ui.screens.SimScreen
import com.example.ui.theme.MaruTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h780dp-xhdpi")
class UmbralMarketIntegrationTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun cleanupUmbralAndDbFiles() {
        File(appContext.filesDir, "umbral-scans").deleteRecursively()
        File(appContext.filesDir, "auction-scans").deleteRecursively()
        File(appContext.filesDir, "forever-upgrade-items.db").delete()
        File(appContext.filesDir, "forever-upgrade-items.db-journal").delete()
        appContext.getSharedPreferences("umbral_market_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Before
    fun setUp() {
        cleanupUmbralAndDbFiles()
    }

    @After
    fun tearDown() {
        cleanupUmbralAndDbFiles()
    }

    private fun jsonResponse(
        request: Request,
        code: Int = 200,
        body: String = "{}",
        headers: Map<String, String> = emptyMap()
    ): Response {
        val builder = Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code == 200) "OK" else "HTTP $code")
            .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
        headers.forEach { (k, v) -> builder.header(k, v) }
        return builder.build()
    }

    private val euHousesJson = """
        {
          "region": "eu",
          "sets": [
            {
              "set": "eu-normal",
              "ruleset": "normal",
              "empty": false,
              "houses": {
                "horde": 114,
                "alliance": 113
              }
            }
          ]
        }
    """.trimIndent()

    private fun euHordeItemsJson(tsSeconds: Long, tigerBuyout: Long = 40_000L): String = """
        {
          "region": "eu",
          "set": "eu-normal",
          "faction": "horde",
          "house": 114,
          "ts": $tsSeconds,
          "scanned": $tsSeconds,
          "fields": ["id", "bkey", "sfx", "name", "q", "minp", "mkt", "med", "qty"],
          "rows": [
            [13468, "", "", "Black Lotus", 2, 650000, 700000, 680000, 9],
            [10222, "", "", "Nightshade Boots", 2, 15000, 20000, 18000, 1],
            [10222, "12718", "of the Tiger", "Nightshade Boots of the Tiger", 2, $tigerBuyout, 55000, 50000, 3],
            [10222, "12719", "of the Monkey", "Nightshade Boots of the Monkey", 2, 120000, 130000, 125000, 2],
            [10222, "99999", "of Unrecognized Mythic Power", "Nightshade Boots of Unrecognized Mythic Power", 2, 10000, 10000, 10000, 1]
          ]
        }
    """.trimIndent()

    private fun euAllianceItemsJson(tsSeconds: Long): String = """
        {
          "region": "eu",
          "set": "eu-normal",
          "faction": "alliance",
          "house": 113,
          "ts": $tsSeconds,
          "scanned": $tsSeconds,
          "fields": ["id", "bkey", "sfx", "name", "q", "minp", "mkt", "med", "qty"],
          "rows": [
            [13468, "", "", "Black Lotus", 2, 990000, 995000, 990000, 4]
          ]
        }
    """.trimIndent()

    private fun testShaman(): ForeverCharacter = ForeverCharacter(
        id = "umbral_test_shaman",
        name = "Toren",
        region = WowRegion.EU,
        ruleset = WowRuleset.Normal,
        faction = WowFaction.HORDE,
        wowClass = WowClass.SHAMAN,
        spec = "Enhancement",
        level = 58,
        averageItemLevel = 47,
        sourceType = CharacterSourceType.BLIZZARD_ARMORY,
        equippedItems = listOf(
            EquippedSlotItem(
                slot = GearSlot.FEET,
                itemId = 61920,
                name = "Southsea Mojo Boots",
                itemLevel = 47,
                rarity = ItemRarity.UNCOMMON,
                stats = CharacterStats(stamina = 5.0, spirit = 10.0, armor = 85.0)
            )
        )
    )

    @Test
    fun umbralClient_sendsUserAgent_parsesPlainAndSuffixListings_andRejectsHardcoreWithoutFallback() = runBlocking {
        var nowMs = 1_796_600_000_000L
        val tsSec = (nowMs - 120_000L) / 1000L
        val observedRequests = mutableListOf<Request>()

        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                observedRequests += req
                val path = req.url.encodedPath
                when {
                    path.endsWith("/houses") -> jsonResponse(req, 200, euHousesJson)
                    path.endsWith("/items") && req.url.queryParameter("faction") == "horde" ->
                        jsonResponse(req, 200, euHordeItemsJson(tsSec))
                    else -> jsonResponse(req, 404, "{}")
                }
            }
            .build()

        val client = UmbralMarketClient(
            context = appContext,
            client = http,
            ioDispatcher = Dispatchers.Unconfined,
            clockMillis = { nowMs }
        )

        val bundle = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertTrue(bundle.isLiveApi)
        assertEquals(MarketPriceSourceId.UMBRAL, bundle.sourceId)
        assertEquals(tsSec * 1000L, bundle.lastSyncedEpochMs)

        // Verify User-Agent naming this app and no manual Accept-Encoding override
        assertTrue(observedRequests.isNotEmpty())
        observedRequests.forEach { req ->
            val ua = req.header("User-Agent").orEmpty()
            assertTrue("Expected MaruCompanion User-Agent, got '$ua'", ua.startsWith("MaruCompanion/"))
            assertNull("OkHttp must manage gzip automatically without manual Accept-Encoding", req.header("Accept-Encoding"))
        }

        // Plain-item bundle must contain plain buyout for Black Lotus and plain row for 10222 (never overwritten by suffix rows), with honest null 7d avg
        val lotus = bundle.items[13468]
        assertNotNull(lotus)
        assertEquals(650_000L, lotus?.minBuyoutCopper)
        assertNull("Umbral has no 7d average — marketAvg7dCopper must remain null", lotus?.marketAvg7dCopper)
        assertEquals(MarketPriceSourceId.UMBRAL, lotus?.sourceId)
        assertTrue(lotus?.sourceLabel.orEmpty().startsWith("Umbral Market"))
        assertEquals(15_000L, bundle.items[10222]?.minBuyoutCopper)

        // Full house listings snapshot exposes plain + suffix variant rows individually
        val snapshot = client.loadHouseListings(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = false)
        assertNotNull(snapshot)
        assertEquals(MarketPriceSourceId.UMBRAL, snapshot?.sourceId)
        val suffixRows = snapshot!!.listings.filter { it.itemId == 10222 && it.isSuffixVariant }
        assertEquals(3, suffixRows.size)
        assertEquals(40_000L, suffixRows.first { it.bonusKey == "12718" }.minBuyoutCopper)
        assertEquals("of the Tiger", suffixRows.first { it.bonusKey == "12718" }.suffixName)

        // Hardcore ruleset is unsupported -> zero network calls, zero fallback to AHledger
        val countBeforeHardcore = observedRequests.size
        val hcBundle = client.load(WowRegion.EU, WowRuleset.Hardcore, WowFaction.HORDE, refresh = true)
        assertEquals(countBeforeHardcore, observedRequests.size)
        assertFalse(hcBundle.isLiveApi)
        assertEquals(MarketRefreshOutcome.PROVIDER_UNSUPPORTED, hcBundle.diagnostics.outcome)
        assertTrue("Hardcore bundle must have zero observed quotes", hcBundle.items.values.none { it.hasObservedQuote })
    }

    @Test
    fun umbralClient_enforcesHourlyPerHouseCooldownAcrossRestarts_andIsolatesFactions() = runBlocking {
        var nowMs = 1_796_600_000_000L
        var hordeItemCalls = 0
        var allianceItemCalls = 0

        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/houses") -> jsonResponse(req, 200, euHousesJson)
                    path.endsWith("/items") && req.url.queryParameter("faction") == "horde" -> {
                        hordeItemCalls += 1
                        jsonResponse(req, 200, euHordeItemsJson((nowMs - 60_000L) / 1000L, tigerBuyout = 40_000L + hordeItemCalls * 1_000L))
                    }
                    path.endsWith("/items") && req.url.queryParameter("faction") == "alliance" -> {
                        allianceItemCalls += 1
                        jsonResponse(req, 200, euAllianceItemsJson((nowMs - 60_000L) / 1000L))
                    }
                    else -> jsonResponse(req, 404, "{}")
                }
            }
            .build()

        val client1 = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        val firstHorde = client1.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(1, hordeItemCalls)
        assertEquals(650_000L, firstHorde.items[13468]?.minBuyoutCopper)

        // 20 minutes later, even with a freshly instantiated client, Horde MUST NOT hit /items again
        nowMs += 20 * 60_000L
        val client2 = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        val secondHorde = client2.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals("Hourly rate limit per house must persist across client instances", 1, hordeItemCalls)
        assertEquals(firstHorde.lastSyncedEpochMs, secondHorde.lastSyncedEpochMs)
        assertEquals(650_000L, secondHorde.items[13468]?.minBuyoutCopper)

        // Alliance on the same region/ruleset is a separate auction house and MUST NOT be blocked or mixed with Horde
        val alliance = client2.load(WowRegion.EU, WowRuleset.Normal, WowFaction.ALLIANCE, refresh = true)
        assertEquals(1, allianceItemCalls)
        assertEquals(990_000L, alliance.items[13468]?.minBuyoutCopper)
        assertEquals(650_000L, client2.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = false).items[13468]?.minBuyoutCopper)

        // After 61 minutes from the original Horde request, Horde is allowed to poll again
        nowMs += 41 * 60_000L
        val thirdHorde = client2.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(2, hordeItemCalls)
        assertTrue(thirdHorde.isLiveApi)
    }

    @Test
    fun umbralClient_honors429RetryAfterAndReturnsSavedUmbralScanOnFailureWithoutAhledgerFallback() = runBlocking {
        // Verify both delta-seconds and RFC-1123 HTTP-date Retry-After parsing
        val baseNow = 1_796_600_000_000L
        assertEquals(900_000L, UmbralMarketClient.parseRetryAfterMs("900", baseNow))
        assertTrue(
            UmbralMarketClient.parseRetryAfterMs("Tue, 29 Dec 2026 00:00:00 GMT", 1_798_498_800_000L) > 0L
        )

        // Plant a decoy AHledger .ahl file to prove Umbral NEVER silently falls back to AHledger
        val ahledgerDir = File(appContext.filesDir, "auction-scans").apply { mkdirs() }
        File(ahledgerDir, "forever.normal.horde.eu.ahl").writeText("AHL1\n13468\t111111\t1\n")

        var nowMs = baseNow
        var mode = "OK"
        var itemRequestCount = 0

        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                when {
                    path.endsWith("/houses") -> jsonResponse(req, 200, euHousesJson)
                    path.endsWith("/items") -> {
                        itemRequestCount += 1
                        when (mode) {
                            "OK" -> jsonResponse(req, 200, euHordeItemsJson((nowMs - 60_000L) / 1000L))
                            "429" -> jsonResponse(req, 429, """{"error":"rate_limited"}""", mapOf("Retry-After" to "1800"))
                            else -> throw IOException("Simulated Umbral outage")
                        }
                    }
                    else -> jsonResponse(req, 404, "{}")
                }
            }
            .build()

        val client = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        val initial = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(1, itemRequestCount)
        assertEquals(650_000L, initial.items[13468]?.minBuyoutCopper)

        // Advance past 1-hour poll window and trigger HTTP 429 with Retry-After: 1800s (30m)
        nowMs += 65 * 60_000L
        mode = "429"
        val rateLimited = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(2, itemRequestCount)
        assertFalse(rateLimited.isLiveApi)
        assertEquals(MarketPriceSourceId.UMBRAL, rateLimited.sourceId)
        assertEquals(initial.lastSyncedEpochMs, rateLimited.lastSyncedEpochMs)
        assertEquals(650_000L, rateLimited.items[13468]?.minBuyoutCopper)

        // 10 minutes later (still inside Retry-After 30m window) -> must NOT hit network
        nowMs += 10 * 60_000L
        client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals("Must respect Retry-After window without sending another request", 2, itemRequestCount)

        // 25 minutes later (past Retry-After 30m window) -> network error returns last saved Umbral scan (never AHledger)
        nowMs += 25 * 60_000L
        mode = "IO_ERROR"
        val offline = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(3, itemRequestCount)
        assertFalse(offline.isLiveApi)
        assertEquals(MarketRefreshOutcome.NETWORK_FAILURE, offline.diagnostics.outcome)
        assertEquals(initial.lastSyncedEpochMs, offline.lastSyncedEpochMs)
        assertEquals(650_000L, offline.items[13468]?.minBuyoutCopper)
    }

    @Test
    fun savedUmbralScan_offline_keepsCraftProfitsWithAge_andNeverUsesAhledger() = runBlocking {
        var nowMs = 1_796_600_000_000L
        val scannedAtMs = nowMs - 60_000L
        val craftIds = MakeGoldEngine.craftSpecs()
            .flatMap { spec -> spec.reagents.map { it.first } + spec.finishedItemId }
            .filter { it > 0 }
            .distinct()
        val itemsJson = """
            {"region":"eu","set":"eu-normal","faction":"horde","house":114,
             "ts":${scannedAtMs / 1000L},"scanned":${scannedAtMs / 1000L},
             "fields":["id","bkey","sfx","name","q","minp","mkt","med","qty"],
             "rows":[${craftIds.joinToString(",") { "[$it,\"\",\"\",\"Item $it\",1,1000,1000,1000,50]" }}]}
        """.trimIndent()
        // A valid AHledger scan on disk for both factions: any fallback would surface its 7g 77s 77c price.
        val ahledgerDir = File(appContext.filesDir, "auction-scans").apply { mkdirs() }
        listOf("horde", "alliance").forEach { faction ->
            File(ahledgerDir, "forever.normal.$faction.eu.ahl").writeText(
                "AHL1|forever/normal/$faction/eu|${nowMs / 1000L}|${craftIds.size}\n" +
                    craftIds.joinToString("\n") { "$it:77777:77777:50:77777" } + "\n"
            )
        }
        var online = true
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                when {
                    !online -> throw IOException("offline")
                    req.url.encodedPath.endsWith("/houses") -> jsonResponse(req, 200, euHousesJson)
                    else -> jsonResponse(req, 200, itemsJson)
                }
            }
            .build()
        val client = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        fun crafts(items: Map<Int, MarketItemSnapshot>) = MakeGoldEngine.evaluateCrafts(
            null, null, items, WowRegion.EU, WowRuleset.Normal, nowMs = nowMs
        ).filter { it.estimatedEconomicMarginCopper != null }

        val fresh = crafts(client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true).items)
        assertTrue(fresh.isNotEmpty())
        assertTrue(fresh.all { it.cachedFallbackAgeLabel == null })

        // Refresh fails two hours later: same profits, now labelled with the age of the saved scan.
        online = false
        nowMs += 2 * 3_600_000L
        val failedRefresh = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertTrue(failedRefresh.refreshFailed)
        val offline = crafts(failedRefresh.items)
        assertEquals(fresh.map { it.spec.finishedItemId }, offline.map { it.spec.finishedItemId })
        assertEquals(
            fresh.map { it.estimatedEconomicMarginCopper },
            offline.map { it.estimatedEconomicMarginCopper }
        )
        assertEquals(setOf("Last seen 2h ago"), offline.map { it.cachedFallbackAgeLabel }.toSet())

        // Opening the app two days later without any refresh still works, with its age.
        nowMs += 46 * 3_600_000L
        val reopened = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = false)
        val twoDays = crafts(reopened.items)
        assertEquals(fresh.size, twoDays.size)
        assertEquals(setOf("Last seen 2d ago"), twoDays.map { it.cachedFallbackAgeLabel }.toSet())
        assertTrue((failedRefresh.items + reopened.items).values.none { it.minBuyoutCopper == 77_777L })

        // No saved Umbral scan for Alliance: no prices, even though an AHledger scan exists.
        val alliance = client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.ALLIANCE, refresh = true)
        assertTrue(alliance.items.values.none { it.hasObservedQuote })
        assertTrue(crafts(alliance.items).isEmpty())
    }

    @Test
    fun malformedUmbralResponse_countsTowardHourlyLimit() = runBlocking {
        var nowMs = 1_796_600_000_000L
        var itemCalls = 0
        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.encodedPath.endsWith("/houses")) {
                    jsonResponse(req, 200, euHousesJson)
                } else {
                    itemCalls += 1
                    jsonResponse(req, 200, """{"region":"eu","faction":"horde","house":114}""")
                }
            }
            .build()
        val client = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        assertTrue(client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true).refreshFailed)
        nowMs += 5 * 60_000L
        client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals("A malformed answer must not be downloaded again within the hour", 1, itemCalls)
        nowMs += 56 * 60_000L
        client.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, refresh = true)
        assertEquals(2, itemCalls)
    }

    @Test
    fun historySeparation_andExportGuard_neverMixOrExportUmbralPrices() = runBlocking {
        val nowMs = 1_796_600_000_000L
        val legacyKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, MarketPriceSourceId.AHLEDGER)
        val umbralKey = marketHistoryKey(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, MarketPriceSourceId.UMBRAL)
        assertEquals("eu|normal|horde", legacyKey)
        assertEquals("umbral|eu|normal|horde", umbralKey)
        assertFalse(isUmbralHistoryKey(legacyKey))
        assertTrue(isUmbralHistoryKey(umbralKey))
        assertTrue(marketHistoryLabel(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, MarketPriceSourceId.UMBRAL).contains("Umbral Market"))

        // GearMarketComparison refuses to compare an Umbral offer against legacy AHledger history
        val offer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 1447,
                name = "Ring of Saviors",
                slot = GearSlot.FINGER1,
                itemLevel = 56,
                requiredLevel = 51,
                rarity = ItemRarity.RARE,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "World Drop",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 61,
                stats = CharacterStats(strength = 8.0, stamina = 12.0)
            ),
            currentItemName = "Old Ring",
            metricDelta = 12.0,
            pctGain = 20.0,
            metricUnit = "pts",
            longevityLabel = "",
            ahPriceCopper = 40_000L,
            copperPerDps = null
        )
        val legacyHistory = ItemPriceHistoryRecord(
            marketKey = legacyKey,
            marketLabel = "EU Normal · Horde",
            itemId = 1447,
            priceMeasure = PriceMeasure.LOWEST_UNIT_BUYOUT,
            latestQuote = null,
            observations = (1..8).map { day ->
                HistoricalPricePoint(
                    observedAtEpochMs = nowMs - day * 86_400_000L,
                    snapshotKey = "ahl-$day",
                    unitPriceCopper = 60_000L,
                    listedQuantity = 2
                )
            }
        )
        assertNull(
            "Umbral offer comparison must reject legacy AHledger history",
            GearMarketComparison.evaluateForOffer(
                offer = offer,
                region = WowRegion.EU,
                ruleset = WowRuleset.Normal,
                faction = WowFaction.HORDE,
                marketItem = null,
                history = legacyHistory,
                currentObservedAtMs = nowMs,
                nowMs = nowMs,
                sourceId = MarketPriceSourceId.UMBRAL
            )
        )
        val umbralHistory = legacyHistory.copy(marketKey = umbralKey, marketLabel = "EU Normal · Horde · Umbral Market")
        val umbralCmp = GearMarketComparison.evaluateForOffer(
            offer = offer,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            faction = WowFaction.HORDE,
            marketItem = null,
            history = umbralHistory,
            currentObservedAtMs = nowMs,
            nowMs = nowMs,
            sourceId = MarketPriceSourceId.UMBRAL
        )
        assertNotNull("Umbral offer comparison should succeed with matching Umbral history", umbralCmp)

        // Room exportMarketHistory() must exclude all Umbral observations and latest quotes while preserving legacy rows
        val db = Room.inMemoryDatabaseBuilder(appContext, MaruLocalDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor(Runnable::run)
            .setTransactionExecutor(Runnable::run)
            .build()
        try {
            val historyStore = RoomMarketHistoryStore(db.maruLocalDao(), Dispatchers.Unconfined)
            historyStore.recordSnapshotAndPrune(
                marketKey = legacyKey,
                marketLabel = "EU Normal · Horde",
                snapshotKey = "legacy-snap-1",
                observations = listOf(MarketPriceObservationInput(13468, nowMs - 3_600_000L, 620_000L, 5)),
                retentionNowMs = nowMs
            )
            historyStore.recordSnapshotAndPrune(
                marketKey = umbralKey,
                marketLabel = "EU Normal · Horde · Umbral Market",
                snapshotKey = "umbral-snap-1",
                observations = listOf(MarketPriceObservationInput(13468, nowMs, 650_000L, 9)),
                retentionNowMs = nowMs
            )

            val repo = LocalWorkspaceRepository(db.maruLocalDao(), clockMillis = { nowMs })
            val exported = repo.exportMarketHistory()
            assertEquals(1, exported.observations.size)
            assertEquals(legacyKey, exported.observations.single().marketKey)
            assertEquals(1, exported.latestQuotes.size)
            assertEquals(legacyKey, exported.latestQuotes.single().marketKey)
            assertTrue(exported.observations.none { isUmbralHistoryKey(it.marketKey) })
            assertTrue(exported.latestQuotes.none { isUmbralHistoryKey(it.marketKey) })
        } finally {
            db.close()
        }
    }

    @Test
    fun auctionUpgradeScan_withUmbralSource_scoresLiveSuffixVariantsIndividuallyAndOmitsUnverifiedGuesses() = runBlocking {
        var nowMs = 1_796_600_000_000L
        val tsSec = (nowMs - 60_000L) / 1000L
        val dbFile = File(appContext.filesDir, "forever-upgrade-items.db")
        SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
            db.execSQL("CREATE TABLE proficiency (class TEXT, subclass TEXT)")
            db.execSQL("CREATE TABLE armor_proficiency (class TEXT, armor TEXT, from_level INTEGER)")
            db.execSQL(
                """
                CREATE TABLE items (
                    id INTEGER PRIMARY KEY, name TEXT, quality INTEGER, quality_name TEXT DEFAULT 'Uncommon',
                    item_level INTEGER, required_level INTEGER,
                    item_class TEXT, subclass TEXT, inventory_type INTEGER, class_mask INTEGER,
                    slot TEXT DEFAULT '', is_unique INTEGER DEFAULT 0, required_reputation TEXT DEFAULT '',
                    strength REAL DEFAULT 0, agility REAL DEFAULT 0, stamina REAL DEFAULT 0,
                    intellect REAL DEFAULT 0, spirit REAL DEFAULT 0, attack_power REAL DEFAULT 0,
                    ranged_attack_power REAL DEFAULT 0, spell_damage REAL DEFAULT 0, spell_power REAL DEFAULT 0,
                    healing REAL DEFAULT 0, mp5 REAL DEFAULT 0, armor REAL DEFAULT 0, bonus_armor REAL DEFAULT 0,
                    hit REAL DEFAULT 0, crit REAL DEFAULT 0, haste REAL DEFAULT 0, dps REAL DEFAULT 0,
                    dps_approx REAL DEFAULT 0, speed REAL DEFAULT 0, estimated REAL DEFAULT 0,
                    hidden REAL DEFAULT 0, junk REAL DEFAULT 0, effects TEXT DEFAULT '',
                    other_stats TEXT DEFAULT '', item_set TEXT DEFAULT '',
                    defense REAL DEFAULT 0, dodge REAL DEFAULT 0, parry REAL DEFAULT 0,
                    block REAL DEFAULT 0, block_value REAL DEFAULT 0, expertise REAL DEFAULT 0,
                    fire_res REAL DEFAULT 0, frost_res REAL DEFAULT 0, nature_res REAL DEFAULT 0,
                    shadow_res REAL DEFAULT 0, arcane_res REAL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Cloth', 1)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Leather', 1)")
            db.execSQL("INSERT INTO armor_proficiency VALUES ('Shaman', 'Mail', 40)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, stamina, spirit, armor) VALUES (61920, 'Southsea Mojo Boots', 2, 'Uncommon', 47, 42, 'Armor', 'Leather', 8, 'Feet', 5, 10, 85)")
            db.execSQL("INSERT INTO items (id, name, quality, quality_name, item_level, required_level, item_class, subclass, inventory_type, slot, armor, estimated) VALUES (10222, 'Nightshade Boots', 2, 'Uncommon', 59, 54, 'Armor', 'Leather', 8, 'Feet', 105, 1)")
        }

        val http = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                when {
                    req.url.encodedPath.endsWith("/houses") -> jsonResponse(req, 200, euHousesJson)
                    req.url.encodedPath.endsWith("/items") -> jsonResponse(req, 200, euHordeItemsJson(tsSec))
                    else -> jsonResponse(req, 404, "{}")
                }
            }
            .build()

        val umbralClient = UmbralMarketClient(appContext, http, Dispatchers.Unconfined, clockMillis = { nowMs })
        val scanner = AuctionUpgradeScan(appContext, umbralClient)
        val result = scanner.run(
            character = testShaman(),
            config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0),
            refresh = true
        )!!

        val bootsOffers = result.allRankedOffers.filter { it.item.itemId == 10222 }
        assertEquals("Both recognized live suffix variants must be scored individually", 2, bootsOffers.size)
        val tiger = bootsOffers.firstOrNull { it.bonusKey == "12718" }
        val monkey = bootsOffers.firstOrNull { it.bonusKey == "12719" }
        assertNotNull(tiger)
        assertNotNull(monkey)
        assertEquals("Nightshade Boots of the Tiger", tiger?.item?.name)
        assertEquals(40_000L, tiger?.ahPriceCopper)
        assertEquals(3, tiger?.listedQuantity)
        assertTrue(tiger!!.isEstimatedSuffixStats)
        assertTrue(tiger.isLiveListedSuffixVariant)
        assertFalse(tiger.isRandomSuffixRollEstimate)
        assertNotNull("Live suffix offer must compute pts/gold from exact buyout", tiger.gainPerGold)
        assertEquals("10222_12718", tiger.offerIdentityKey)
        assertEquals("10222_12719", monkey?.offerIdentityKey)
        assertEquals(120_000L, monkey?.ahPriceCopper)
        assertTrue(
            "Umbral scans must not emit speculative unverified random-suffix guesses",
            result.unverifiedOffers.isEmpty()
        )

        assertTrue(tiger.longevityLabel.contains("live AH price"))
        assertTrue(filterCampfireGearFinds(result, emptySet()).any { it.bonusKey == "12718" })

        // A day-old saved scan still lists the offers, but no longer as verified live prices.
        nowMs += 25 * 3_600_000L
        val savedScan = scanner.run(
            character = testShaman(),
            config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0),
            refresh = false
        )!!
        val savedTiger = savedScan.allRankedOffers.single { it.bonusKey == "12718" }
        assertEquals(40_000L, savedTiger.ahPriceCopper)
        assertFalse(savedTiger.longevityLabel.contains("live AH price"))
        assertTrue(savedTiger.longevityLabel.contains("saved AH price"))
        assertTrue(filterCampfireGearFinds(savedScan, emptySet()).none { it.bonusKey == "12718" })
    }

    @Test
    fun uiAttribution_itemUrls_andLiveSuffixCardInGearAhTab() {
        assertEquals(
            "https://umbralmarket.com/forever/item/10222",
            MarketPriceSourceId.UMBRAL.itemUrl(10222, "Nightshade Boots of the Tiger")
        )
        assertEquals("Data by Umbral Market", MarketPriceSourceId.UMBRAL.attributionLabel)
        assertEquals("https://umbralmarket.com/forever", MarketPriceSourceId.UMBRAL.attributionUrl)
        assertFalse(GearUpgradeSourceFilter.entries.any { it.name == "SUFFIX" })

        val nowMs = 1_796_600_000_000L
        val shaman = testShaman()
        val liveSuffixOffer = UpgradeCandidateResult(
            item = CatalogItem(
                itemId = 10222,
                name = "Nightshade Boots of the Tiger",
                slot = GearSlot.FEET,
                itemLevel = 59,
                requiredLevel = 54,
                rarity = ItemRarity.UNCOMMON,
                acquireType = ItemAcquireType.AH_BOE,
                sourceLocation = "Auction House",
                bossOrQuestName = "World Drop",
                suitableClasses = setOf(WowClass.SHAMAN),
                expectedOutscaleLevel = 60,
                armorType = ArmorType.LEATHER,
                stats = CharacterStats(armor = 105.0, strength = 11.0, agility = 11.0)
            ),
            currentItemName = "Southsea Mojo Boots",
            metricDelta = 19.5,
            pctGain = 32.0,
            metricUnit = "pts",
            longevityLabel = "Estimated suffix stats · live AH price",
            ahPriceCopper = 40_000L,
            copperPerDps = null,
            isRandomSuffixRollEstimate = false,
            evaluatedSuffixLabel = "of the Tiger",
            bonusKey = "12718",
            isEstimatedSuffixStats = true,
            listedQuantity = 3
        )
        val scan = UpgradeScanResult(
            observed = nowMs,
            scored = 1,
            positive = 1,
            skipReasons = emptyMap(),
            offers = listOf(liveSuffixOffer),
            refreshFailed = false,
            allRankedOffers = listOf(liveSuffixOffer),
            profileLabel = "Enhancement · Melee + Shocks"
        )
        val config = SimConfig(FightStyle.PATCHWERK, levelingMode = true, leveling = true, bossLevelDelta = 0)
        val simResult = SimEngine.simulate(shaman, config, emptyMap())

        composeRule.setContent {
            MaruTheme(darkTheme = true, activeClass = WowClass.SHAMAN, useClassColor = false) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        SimScreen(
                            uiState = MaruUiState(
                                activeCharacter = shaman,
                                characters = listOf(shaman),
                                simConfig = config,
                                simResult = simResult,
                                ahUpgradeScan = scan,
                                marketSourceId = MarketPriceSourceId.UMBRAL
                            ),
                            listState = LazyListState(),
                            onOpenArmory = {},
                            onScanAhUpgrades = {},
                            nowMs = nowMs
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_ah"))
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("market_source_attribution"))
        // Attribution visible on the Gear AH tab
        composeRule.onNode(
            hasTestTag("market_source_attribution") and hasText("Data by Umbral Market", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()

        // AH tab: live suffix variant displays real price, pts / gold, and Estimated stats badge
        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_source_toggle"))
        assertTrue(
            composeRule.onAllNodes(hasTestTag("gear_source_suffix"), useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        )
        composeRule.onNodeWithTag("gear_source_ah").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sim_lazy_column").performScrollToNode(hasTestTag("gear_upgrade_card_10222"))
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_10222")) and hasText("Nightshade Boots of the Tiger"),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("gear_upgrade_card_10222")) and hasText("pts / gold", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("gear_estimated_stats_10222") and hasText("Estimated stats"),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun auctionsAndItemSheet_displayUmbralMarketAttribution() {
        val nowMs = 1_796_600_000_000L
        val lotus = MarketItemSnapshot(
            itemId = 13468,
            name = "Black Lotus",
            category = "Herb",
            rarity = ItemRarity.UNCOMMON,
            minBuyoutCopper = 650_000L,
            marketAvg7dCopper = null,
            quantity = 9,
            volatilityPct = null,
            pctVsAvg = null,
            dealScore = null,
            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
            observedRegion = WowRegion.EU,
            observedRuleset = WowRuleset.Normal,
            observedAtEpochMs = nowMs,
            sourceLabel = "Umbral Market",
            sourceId = MarketPriceSourceId.UMBRAL
        )
        val diag = MarketRefreshDiagnostics(
            outcome = MarketRefreshOutcome.VERIFIED_QUOTES,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            playerSummary = "Data by Umbral Market",
            technicalDetails = "ok",
            endpointLabel = "umbralmarket.com",
            httpStatus = 200,
            responseFormatSummary = "json",
            usableQuoteCount = 1,
            attemptedAtEpochMs = nowMs,
            retainedVerifiedAtEpochMs = nowMs
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                CompositionLocalProvider(LocalMaruMascot provides MaruMascotContext(WowClass.SHAMAN, true)) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AuctionsScreen(
                            uiState = MaruUiState(
                                marketItems = mapOf(13468 to lotus),
                                marketDiagnostics = diag,
                                marketSourceId = MarketPriceSourceId.UMBRAL,
                                marketLastSyncedMs = nowMs
                            ),
                            onRefreshMarket = {},
                            onInspectMarketItem = {},
                            listState = LazyListState()
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(
            hasTestTag("market_diagnostics_summary") and hasText("Data by Umbral Market", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }

    @Test
    fun itemDetailSheet_displaysUmbralMarketAttribution() {
        val nowMs = 1_796_600_000_000L
        val data = MaruItemSheetData(
            baseItem = BaseItemFacts(
                itemId = 13468,
                name = "Black Lotus",
                slot = null,
                rarity = ItemRarity.UNCOMMON,
                itemLevel = 60,
                requiredLevel = 0,
                categoryLabel = "Herb",
                sourceLabel = "Herbalism",
                stats = CharacterStats()
            ),
            equippedInstance = null,
            marketQuote = ItemMarketQuoteFacts(
                minBuyoutCopper = 650_000L,
                marketPoolLabel = "EU Normal · Horde",
                observedAtEpochMs = nowMs,
                quoteAgeLabel = "1m ago",
                quantity = 9,
                sourceLabel = "Umbral Market",
                sourceId = MarketPriceSourceId.UMBRAL
            ),
            swapComparison = null
        )

        composeRule.setContent {
            MaruTheme(darkTheme = true) {
                MaruItemDetailSheetContent(
                    data = data,
                    showCompare = false,
                    onToggleCompare = {},
                    onClose = {}
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNode(
            hasTestTag("market_source_attribution") and hasText("Data by Umbral Market", substring = true),
            useUnmergedTree = true
        ).assertIsDisplayed()
    }
}
