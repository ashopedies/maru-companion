package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AhLedgerMarket
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AhLedgerMarketTest {
    @Test
    fun scanSurvivesReopenMalformedRefreshAndMarketSwitch() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
        val observed = 1796570085000L
        var now = observed + 1000
        val header = "AHL1|forever/normal/horde/eu|1796570085|1"
        var payload = "$header\n13468:132700:125090:745:138365:112669:60000:451300:6542"
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val market = AhLedgerMarket(context, http) { now }
        suspend fun read(reader: AhLedgerMarket, refresh: Boolean, faction: WowFaction = WowFaction.HORDE) =
            reader.load(WowRegion.EU, WowRuleset.Normal, faction, refresh).items.getValue(13468)
        assertEquals(125090L, read(market, true).minBuyoutCopper)
        val reopened = AhLedgerMarket(context, http) { now }
        assertEquals(observed, read(reopened, false).observedAtEpochMs)
        assertNull(read(reopened, false, WowFaction.ALLIANCE).minBuyoutCopper)
        now += 120000
        val offlineHttp = OkHttpClient.Builder().addInterceptor { throw java.io.IOException("Airplane mode") }.build()
        val offline = AhLedgerMarket(context, offlineHttp) { now }
        val afterRestart = read(offline, true)
        assertEquals(125090L, afterRestart.minBuyoutCopper)
        assertEquals(observed, afterRestart.observedAtEpochMs)
        assertTrue(afterRestart.isStale)
        now += 120000
        payload = header
        val retained = read(reopened, true)
        assertEquals(125090L, retained.minBuyoutCopper)
        assertEquals(observed, retained.observedAtEpochMs)
        assertTrue(retained.isStale)
    }

    @Test
    fun partialAndEmptyRefreshPreservesPriorQuotesAndTimestamps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
        val t1 = 1796570085000L
        var now = t1 + 1_000L
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        var payload = "AHL1|forever/normal/horde/eu|1796570085|2\n" +
            "13468:132700:125090:745:138365:112669:60000:451300:6542\n" +
            "13464:42000:40000:200:45000:39000:25000:100000:1200"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val market = AhLedgerMarket(context, http) { now }
        val initial = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertEquals(125090L, initial.items.getValue(13468).minBuyoutCopper)
        assertEquals(40000L, initial.items.getValue(13464).minBuyoutCopper)

        // Advance past retry window; server returns empty 0-row table -> must NOT wipe prior quotes
        now += 70_000L
        payload = "AHL1|forever/normal/horde/eu|1796570155|0"
        val afterEmpty = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertEquals(125090L, afterEmpty.items.getValue(13468).minBuyoutCopper)
        assertEquals(t1, afterEmpty.items.getValue(13468).observedAtEpochMs)
        assertEquals(40000L, afterEmpty.items.getValue(13464).minBuyoutCopper)
        assertEquals(t1, afterEmpty.items.getValue(13464).observedAtEpochMs)

        // Advance past retry window; server returns partial table (only 13468 updated, 13464 omitted)
        now += 70_000L
        val t2Sec = 1796570225L
        val t2 = t2Sec * 1000L
        payload = "AHL1|forever/normal/horde/eu|$t2Sec|1\n" +
            "13468:140000:130000:800:142000:120000:60000:451300:6542"
        val afterPartial = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertEquals(130000L, afterPartial.items.getValue(13468).minBuyoutCopper)
        assertEquals(t2, afterPartial.items.getValue(13468).observedAtEpochMs)
        assertFalse(afterPartial.items.getValue(13468).isStale)
        assertEquals(40000L, afterPartial.items.getValue(13464).minBuyoutCopper)
        assertEquals(t1, afterPartial.items.getValue(13464).observedAtEpochMs)
        assertFalse(afterPartial.items.getValue(13464).isStale)
    }

    @Test
    fun http200WithIncompleteOrTrailingBlankRowReportsUnrecognizedResponseAndMarksCachedQuotesStale() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
        val t1Sec = 1796570085L
        val t1Ms = t1Sec * 1000L
        var now = t1Ms + 1_000L
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        var payload = "AHL1|forever/normal/horde/eu|$t1Sec|2\n" +
            "13468:132700:125090:745:138365:112669:60000:451300:6542\n" +
            "13464:42000:40000:200:45000:39000:25000:100000:1200"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val market = AhLedgerMarket(context, http) { now }
        val initial = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertFalse(initial.refreshFailed)
        assertFalse(initial.items.getValue(13468).isStale)

        // Advance past 60s retry window; server returns HTTP 200 with one valid row and one truncated row (3 fields instead of 9).
        now += 70_000L
        val t2Sec = t1Sec + 70L
        payload = "AHL1|forever/normal/horde/eu|$t2Sec|2\n" +
            "13468:140000:130000:800:142000:120000:60000:451300:6542\n" +
            "13464:42000:40000"
        val afterTruncated = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)

        assertTrue(afterTruncated.refreshFailed)
        assertEquals(200, afterTruncated.diagnostics.httpStatus)
        assertEquals("AHL1", afterTruncated.diagnostics.responseFormatSummary)
        assertEquals(com.example.data.MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, afterTruncated.diagnostics.outcome)
        assertEquals("Unrecognized response", afterTruncated.diagnostics.outcome.label)
        assertEquals("Incomplete price row", afterTruncated.diagnostics.technicalDetails)
        assertTrue(afterTruncated.diagnostics.usableQuoteCount > 0)

        // Cached quotes are retained from t1, not updated to t2, and marked stale (STALE QUOTE).
        val blackLotus = afterTruncated.items.getValue(13468)
        assertEquals(125090L, blackLotus.minBuyoutCopper)
        assertEquals(t1Ms, blackLotus.observedAtEpochMs)
        assertTrue(blackLotus.isStale)

        // Advance past retry window again; a trailing blank line (\n\n) also triggers "Incomplete price row".
        now += 70_000L
        payload = "AHL1|forever/normal/horde/eu|${t2Sec + 70L}|1\n" +
            "13468:140000:130000:800:142000:120000:60000:451300:6542\n\n"
        val afterBlankLine = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertTrue(afterBlankLine.refreshFailed)
        assertEquals(200, afterBlankLine.diagnostics.httpStatus)
        assertEquals("Unrecognized response", afterBlankLine.diagnostics.outcome.label)
        assertEquals("Incomplete price row", afterBlankLine.diagnostics.technicalDetails)
        assertTrue(afterBlankLine.items.getValue(13468).isStale)
    }
}
