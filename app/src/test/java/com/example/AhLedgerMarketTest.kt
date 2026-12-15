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
    fun ahl1TrailingBlankLinesVaryingColumnsAndIsolatedMalformedRowsCommitValidQuotesAndClearStale() = runBlocking {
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

        // 1. Live 11-column AHL1 rows (both empty trailing :: and populated columns 10-11),
        //    varying optional trailing column counts (4-col & 5-col), and trailing blank lines (\n\n)
        //    all commit cleanly without triggering Unrecognized response or STALE QUOTE.
        now += 70_000L
        val t2Sec = t1Sec + 70L
        val t2Ms = t2Sec * 1000L
        payload = "\nAHL1|forever/normal/horde/eu|$t2Sec|4\n" +
            "13468:140000:130000:800:142000:120000:60000:451300:6542::\n" +
            "13464:43000:41500:190:44000:41000:25000:100000:1200:41600:41500\n" +
            "13463:12000:11500:50\n" +
            "13465:15000:14500:30:14800\n\n  \n"
        val afterVariations = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)

        assertFalse(afterVariations.refreshFailed)
        assertTrue(afterVariations.isLiveApi)
        assertEquals(200, afterVariations.diagnostics.httpStatus)
        assertEquals("AHL1", afterVariations.diagnostics.responseFormatSummary)
        assertEquals(com.example.data.MarketRefreshOutcome.VERIFIED_QUOTES, afterVariations.diagnostics.outcome)
        assertEquals(t2Ms, afterVariations.lastSyncedEpochMs)
        assertEquals(130000L, afterVariations.items.getValue(13468).minBuyoutCopper)
        assertEquals(t2Ms, afterVariations.items.getValue(13468).observedAtEpochMs)
        assertFalse(afterVariations.items.getValue(13468).isStale)
        assertEquals(41500L, afterVariations.items.getValue(13464).minBuyoutCopper)
        assertFalse(afterVariations.items.getValue(13464).isStale)
        assertEquals(11500L, afterVariations.items.getValue(13463).minBuyoutCopper)
        assertFalse(afterVariations.items.getValue(13463).isStale)
        assertEquals(14500L, afterVariations.items.getValue(13465).minBuyoutCopper)
        assertEquals(14800L, afterVariations.items.getValue(13465).marketAvg7dCopper)
        assertFalse(afterVariations.items.getValue(13465).isStale)
        assertFalse(afterVariations.diagnostics.technicalDetails.contains("malformed", ignoreCase = true))

        // 2. Advance past 60s retry window; an isolated truncated row and non-integer row alongside
        //    valid rows skip only the bad rows, commit valid quotes, update timestamp, clear STALE QUOTE,
        //    and record a non-blocking skipped-row count in diagnostics.
        now += 70_000L
        val t3Sec = t2Sec + 70L
        val t3Ms = t3Sec * 1000L
        payload = "AHL1|forever/normal/horde/eu|$t3Sec|3\n" +
            "13468:145000:135000:810:143000:120000:60000:451300:6542:136000:135000\n" +
            "13464:42000:40000\n" +
            "13463:notanumber:11500:50:12000\n\n"
        val afterIsolatedMalformed = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)

        assertFalse(afterIsolatedMalformed.refreshFailed)
        assertTrue(afterIsolatedMalformed.isLiveApi)
        assertEquals(200, afterIsolatedMalformed.diagnostics.httpStatus)
        assertEquals(com.example.data.MarketRefreshOutcome.VERIFIED_QUOTES, afterIsolatedMalformed.diagnostics.outcome)
        assertEquals(t3Ms, afterIsolatedMalformed.lastSyncedEpochMs)
        assertTrue(afterIsolatedMalformed.diagnostics.technicalDetails.contains("Skipped 2 malformed rows"))

        val blackLotus = afterIsolatedMalformed.items.getValue(13468)
        assertEquals(135000L, blackLotus.minBuyoutCopper)
        assertEquals(t3Ms, blackLotus.observedAtEpochMs)
        assertFalse(blackLotus.isStale)

        // Prior valid quote for skipped item 13464 is safely preserved via carry-forward from t2.
        val goldenSansam = afterIsolatedMalformed.items.getValue(13464)
        assertEquals(41500L, goldenSansam.minBuyoutCopper)
        assertEquals(t2Ms, goldenSansam.observedAtEpochMs)

        // Persisted scan reloads cleanly after reopening without losing committed quotes.
        val reopened = AhLedgerMarket(context, http) { now }
        val reloaded = reopened.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, false)
        assertEquals(135000L, reloaded.items.getValue(13468).minBuyoutCopper)
        assertEquals(t3Ms, reloaded.items.getValue(13468).observedAtEpochMs)
        assertFalse(reloaded.items.getValue(13468).isStale)
    }

    @Test
    fun trulyInvalidOrAllMalformedResponsesFallBackSafelyToCachedPricesWithDiagnostics() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE).edit().clear().commit()
        java.io.File(context.filesDir, "auction-scans").deleteRecursively()
        val t1Sec = 1796570085L
        val t1Ms = t1Sec * 1000L
        var now = t1Ms + 1_000L
        val directory = """{"markets":[{"id":"forever.normal.horde.eu","game":"forever","region":"eu","faction":"horde","ruleset":"normal"}]}"""
        var payload = "AHL1|forever/normal/horde/eu|$t1Sec|1\n" +
            "13468:132700:125090:745:138365:112669:60000:451300:6542::"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val body = if (req.url.encodedPath.endsWith("/markets")) directory else payload
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()

        val market = AhLedgerMarket(context, http) { now }
        val initial = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertFalse(initial.refreshFailed)
        assertEquals(125090L, initial.items.getValue(13468).minBuyoutCopper)

        // 1. HTML / non-AHL1 body -> Unrecognized response, retains cached t1 quote marked stale
        now += 70_000L
        payload = "<html><body>502 Bad Gateway</body></html>"
        val afterHtml = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertTrue(afterHtml.refreshFailed)
        assertFalse(afterHtml.isLiveApi)
        assertEquals(com.example.data.MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, afterHtml.diagnostics.outcome)
        assertEquals("Unrecognized response", afterHtml.diagnostics.outcome.label)
        assertEquals(t1Ms, afterHtml.diagnostics.retainedVerifiedAtEpochMs)
        assertEquals(125090L, afterHtml.items.getValue(13468).minBuyoutCopper)
        assertEquals(t1Ms, afterHtml.items.getValue(13468).observedAtEpochMs)
        assertTrue(afterHtml.items.getValue(13468).isStale)

        // 2. Empty body -> Unrecognized response, retains cached t1 quote marked stale
        now += 70_000L
        payload = "   \n\n"
        val afterEmptyBody = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertTrue(afterEmptyBody.refreshFailed)
        assertEquals(com.example.data.MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, afterEmptyBody.diagnostics.outcome)
        assertEquals(125090L, afterEmptyBody.items.getValue(13468).minBuyoutCopper)
        assertTrue(afterEmptyBody.items.getValue(13468).isStale)

        // 3. Valid AHL1 header where ALL rows are malformed -> Unrecognized response, retains cached t1 quote
        now += 70_000L
        payload = "AHL1|forever/normal/horde/eu|${t1Sec + 210L}|2\n" +
            "13468:broken\n" +
            "13464:12.5:10.0:1"
        val afterAllBad = market.load(WowRegion.EU, WowRuleset.Normal, WowFaction.HORDE, true)
        assertTrue(afterAllBad.refreshFailed)
        assertEquals(com.example.data.MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS, afterAllBad.diagnostics.outcome)
        assertEquals("Incomplete price row", afterAllBad.diagnostics.technicalDetails)
        assertEquals(t1Ms, afterAllBad.diagnostics.retainedVerifiedAtEpochMs)
        assertEquals(125090L, afterAllBad.items.getValue(13468).minBuyoutCopper)
        assertTrue(afterAllBad.items.getValue(13468).isStale)
    }
}
