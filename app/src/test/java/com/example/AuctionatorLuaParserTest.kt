package com.example

import com.example.data.AuctionatorItemMeta
import com.example.data.AuctionatorLuaParser
import com.example.data.AuctionatorPriceEntry
import com.example.data.AuctionatorPriceMerge
import com.example.data.ContentResolverSavedVariablesReader
import com.example.data.SavedVariablesFormat
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.SavedVariablesReadResult
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.QuoteProvenance
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.formatGoldCompact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.io.StringReader
import java.util.Collections
import java.util.zip.Deflater

class AuctionatorLuaParserTest {

    private val postingHistoryLua = """
        AUCTIONATOR_POSTING_HISTORY = {
            ["__dbversion"] = 1,
            ["3667"] = {
                { price = 12345, quantity = 1, time = 1700000000 },
            },
            ["15243"] = {
                { price = 20000, quantity = 1, time = 1700000000 },
            },
            ["gr:15243:of the Channeler"] = {
                { price = 50000, quantity = 1, time = 1700000100 },
                { price = 45000, quantity = 1, time = 1700000200 },
            },
            ["gr:9969:51"] = {
                { price = 8000, quantity = 2, time = 1700000300 },
            },
        }
    """.trimIndent()

    @Test
    fun `base items and suffix gear keep distinct keys`() {
        val result = AuctionatorLuaParser.parse(postingHistoryLua)

        assertEquals(setOf("3667", "15243", "gr:15243:of the Channeler", "gr:9969:51"), result.prices.keys)
        assertEquals(20000L, result.prices.getValue("15243").unitCopper)
        val suffixed = result.prices.getValue("gr:15243:of the Channeler")
        assertEquals(15243, suffixed.itemId)
        assertEquals("of the Channeler", suffixed.suffix)
        assertEquals(45000L, suffixed.unitCopper)
        assertEquals(1_700_000_200_000L, suffixed.observedAtEpochMs)
        assertEquals("51", result.prices.getValue("gr:9969:51").suffix)
        assertEquals(2, result.suffixVariantCount)

        val book = result.toPriceBook(syncedAtMs = 5L)
        assertEquals(20000L, book.baseEntry(15243)?.unitCopper)
        assertEquals(listOf(45000L), book.suffixEntries(15243).map { it.unitCopper })
        assertEquals(45000L, book.suffixEntry(15243, "OF THE CHANNELER")?.unitCopper)
        assertNull(book.suffixEntry(15243, "of the Bear"))
    }

    @Test
    fun `dbversion metadata and malformed rows are skipped without crashing`() {
        val lua = """
            AUCTIONATOR_POSTING_HISTORY = {
                ["__dbversion"] = 1,
                ["111"] = "oops",
                ["222"] = { price = "abc" },
                ["333"] = {},
                ["444"] = { price = -5 },
                ["555"] = 777,
                ["notAnItem"] = 5,
            }
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(lua)

        assertEquals(setOf("555"), result.prices.keys)
        assertEquals(777L, result.prices.getValue("555").unitCopper)
        assertTrue(result.skippedRows >= 4)
        assertFalse(result.prices.containsKey("__dbversion"))
        assertTrue(AuctionatorLuaParser.parse("AUCTIONATOR_POSTING_HISTORY = { [").prices.isEmpty())
        assertTrue(AuctionatorLuaParser.parse("").prices.isEmpty())
    }

    @Test
    fun `plain price database reads realm faction tables and scan time fallback`() {
        val lua = """
            AUCTIONATOR_SAVEDVARS = { TimeOfLastBrowseScan = 1700000500, TimeOfLastReplicateScan = 1700000400 }
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["Realm_Horde"] = {
                    ["2770"] = { mr = 150 },
                    ["gr:15243:of the Bear"] = 9000,
                    ["g:15243:61"] = { price = 7000, time = 1700000600 },
                },
            }
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(lua)

        assertEquals(8, result.dbVersion)
        assertFalse(result.serializedPriceDatabaseDetected)
        assertEquals(1_700_000_500_000L, result.lastScanEpochMs)
        assertEquals(150L, result.prices.getValue("2770").unitCopper)
        assertEquals(1_700_000_500_000L, result.prices.getValue("2770").observedAtEpochMs)
        assertEquals("of the Bear", result.prices.getValue("gr:15243:of the Bear").suffix)
        val itemLevel = result.prices.getValue("g:15243:61")
        assertEquals(61, itemLevel.itemLevel)
        assertFalse(itemLevel.isBaseItem)
        assertEquals(1_700_000_600_000L, itemLevel.observedAtEpochMs)
        assertEquals(1, result.itemLevelVariantCount)
    }

    @Test
    fun `price database extracts item-string, pair, alt g, trailing ilvl, and legacy named suffix keys`() {
        val lua = """
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["Realm_Horde"] = {
                    ["4083:1195"] = { m = 12000, time = 1700000100 },
                    ["item:10222:0:0:0:0:0:-12:54"] = { m = 24000, time = 1700000200 },
                    ["g:10279:of the Gorilla"] = { m = 31000, time = 1700000300 },
                    ["g:10280:-15"] = { m = 19000, time = 1700000400 },
                    ["gr:12446:of the Gorilla:55"] = { m = 52000, time = 1700000500 },
                    ["Blackforge Gauntlets of the Gorilla"] = { mr = 45000, id = "4083:1195:0", time = 1700000600 },
                },
            }
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(lua)

        assertEquals(45_000L, result.prices.getValue("gr:4083:1195").unitCopper)
        assertEquals("1195", result.prices.getValue("gr:4083:1195").suffix)
        assertEquals("of the Gorilla", result.suffixIdLabels["1195"])
        assertEquals(24_000L, result.prices.getValue("gr:10222:-12").unitCopper)
        assertEquals("-12", result.prices.getValue("gr:10222:-12").suffix)
        assertEquals(31_000L, result.prices.getValue("g:10279:of the Gorilla").unitCopper)
        assertEquals("of the Gorilla", result.prices.getValue("g:10279:of the Gorilla").suffix)
        assertEquals(19_000L, result.prices.getValue("g:10280:-15").unitCopper)
        assertEquals("-15", result.prices.getValue("g:10280:-15").suffix)
        val trailingIlvl = result.prices.getValue("gr:12446:of the Gorilla:55")
        assertEquals("of the Gorilla", trailingIlvl.suffix)
        assertEquals(55, trailingIlvl.itemLevel)
    }

    @Test
    fun `serialized price database is flagged and posting history is still used`() {
        val lua = """
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                "1!'E15115\x0fAa",
                ["serialized"] = true,
            }
            $postingHistoryLua
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(lua)

        assertTrue(result.serializedPriceDatabaseDetected)
        assertEquals(8, result.dbVersion)
        assertTrue(result.prices.containsKey("gr:9969:51"))
        assertTrue(result.diagnosticSummary().contains("not readable"))

        val onlyBlob = AuctionatorLuaParser.parse(
            """AUCTIONATOR_PRICE_DATABASE = { ["__dbversion"] = 8, "abc", ["serialized"] = true }"""
        )
        assertTrue(onlyBlob.serializedPriceDatabaseDetected)
        assertTrue(onlyBlob.prices.isEmpty())
    }

    @Test
    fun `router detects auctionator files`() {
        assertEquals(SavedVariablesFormat.AUCTIONATOR, SavedVariablesImportRouter.detectFormat(postingHistoryLua))
        val routed = SavedVariablesImportRouter.parse(postingHistoryLua)
        assertTrue(routed is SavedVariablesImportResult.Auctionator)
        assertEquals(4, (routed as SavedVariablesImportResult.Auctionator).data.prices.size)
        assertEquals("Auctionator", routed.format.displayName)
    }

    @Test
    fun `copper values convert to gold accurately`() {
        val result = AuctionatorLuaParser.parse(postingHistoryLua)
        assertEquals("1g 23s", formatGoldCompact(result.prices.getValue("3667").unitCopper))
        assertEquals("1s 50c", formatGoldCompact(150L))
    }

    private fun snapshot(
        itemId: Int,
        minBuyout: Long?,
        provenance: QuoteProvenance,
        label: String,
        avg: Long? = null,
        stale: Boolean = false
    ) = MarketItemSnapshot(
        itemId = itemId,
        name = "Item $itemId",
        category = "Trade Goods",
        rarity = ItemRarity.COMMON,
        minBuyoutCopper = minBuyout,
        marketAvg7dCopper = avg,
        quantity = null,
        volatilityPct = null,
        pctVsAvg = null,
        dealScore = null,
        provenance = provenance,
        isStale = stale,
        sourceLabel = label
    )

    @Test
    fun `merge keeps AHLedger quotes and only fills gaps`() {
        val book = AuctionatorLuaParser.parse(
            """
            AUCTIONATOR_POSTING_HISTORY = {
                ["2770"] = { { price = 150, time = 1700000000 } },
                ["2771"] = { { price = 250, time = 1700000000 } },
                ["2772"] = { { price = 900, time = 1700000000 } },
                ["2773"] = { { price = 700, time = 1700000000 } },
                ["2774"] = { { price = 600, time = 1700000000 } },
                ["gr:15243:of the Bear"] = { { price = 9000, time = 1700000000 } },
            }
            """.trimIndent()
        ).toPriceBook(syncedAtMs = 1L)

        val ahLedger = mapOf(
            // Valid AHLedger quote, even stale: must be preserved byte-for-byte.
            2770 to snapshot(2770, 500L, QuoteProvenance.VERIFIED_UNIT_BUYOUT, "AHledger · 1h ago", stale = true),
            // Unobserved: Auctionator fills.
            2771 to snapshot(2771, null, QuoteProvenance.UNOBSERVED, "No quote"),
            // AHLedger average only: Auctionator fills the buyout but keeps the average.
            2774 to snapshot(2774, null, QuoteProvenance.UNOBSERVED, "AHledger avg 5s", avg = 777L)
        )

        val merged = AuctionatorPriceMerge.fillMarketGaps(
            ahLedgerItems = ahLedger,
            book = book,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = 1_700_000_000_000L + 3_600_000L,
            metaFor = { id -> if (id == 2772) AuctionatorItemMeta("Known Herb", "Herb", ItemRarity.COMMON) else null }
        )

        assertSame(ahLedger.getValue(2770), merged.getValue(2770))
        assertEquals(500L, merged.getValue(2770).minBuyoutCopper)

        val filled = merged.getValue(2771)
        assertEquals(250L, filled.minBuyoutCopper)
        assertTrue(filled.hasObservedQuote)
        assertTrue(filled.sourceLabel.startsWith("Auctionator"))
        assertFalse(filled.sourceLabel.startsWith("AHledger"))
        assertEquals(AuctionatorPriceEntry.SOURCE_NAME, "Auctionator")

        val averaged = merged.getValue(2774)
        assertEquals(600L, averaged.minBuyoutCopper)
        assertEquals(777L, averaged.marketAvg7dCopper)

        val brandNew = merged.getValue(2772)
        assertEquals("Known Herb", brandNew.name)
        assertEquals(900L, brandNew.minBuyoutCopper)

        assertNull(merged[2773])
        // Suffix variants never leak into (or collapse onto) the base item snapshot.
        assertNull(merged[15243])
        assertNotNull(book.suffixEntry(15243, "of the Bear"))
    }

    @Test
    fun `merge without a price book returns AHLedger items unchanged`() {
        val items = mapOf(1 to snapshot(1, 100L, QuoteProvenance.VERIFIED_UNIT_BUYOUT, "AHledger"))
        val merged = AuctionatorPriceMerge.fillMarketGaps(
            ahLedgerItems = items,
            book = null,
            region = WowRegion.EU,
            ruleset = WowRuleset.Normal,
            nowMs = 0L
        )
        assertSame(items, merged)
    }

    @Test
    fun `streaming reader parses legacy id entries and out-of-order savedvars scan time`() {
        val lua = """
            AUCTIONATOR_CONFIG = {
                ["nested"] = { ["a"] = "ignored", ["b"] = { 1, 2, 3 } },
            }
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["Realm_Horde"] = {
                    ["Copper Ore"] = { mr = 150, id = "2770:0:0" },
                    ["gr:15243:of the Bear"] = 9000,
                },
            }
            AUCTIONATOR_SAVEDVARS = {
                true,
                TimeOfLastBrowseScan = 1700000900,
            }
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(StringReader(lua))

        assertEquals(8, result.dbVersion)
        assertEquals(1_700_000_900_000L, result.lastScanEpochMs)
        assertEquals(150L, result.prices.getValue("2770").unitCopper)
        assertEquals(1_700_000_900_000L, result.prices.getValue("2770").observedAtEpochMs)
        assertEquals(9000L, result.prices.getValue("gr:15243:of the Bear").unitCopper)
        assertEquals(1_700_000_900_000L, result.prices.getValue("gr:15243:of the Bear").observedAtEpochMs)
    }

    @Test
    fun `document reader accepts Auctionator lua over 5 MB via streaming`() {
        val sixMbBlobBytes = 6 * 1024 * 1024
        val prefix = "AUCTIONATOR_PRICE_DATABASE = {\n  [\"__dbversion\"] = 8,\n  \"".toByteArray(Charsets.UTF_8)
        val suffix = "\",\n  [\"serialized\"] = true,\n}\n$postingHistoryLua\n".toByteArray(Charsets.UTF_8)
        val stream = SequenceInputStream(
            Collections.enumeration(
                listOf(
                    ByteArrayInputStream(prefix),
                    RepeatingAsciiStream('A'.code, sixMbBlobBytes.toLong()),
                    ByteArrayInputStream(suffix)
                )
            )
        )

        val outcome = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = stream,
            resolvedName = "Auctionator.lua",
            lastModifiedEpochMs = 123_456L
        )

        assertTrue(outcome is SavedVariablesReadResult.Success)
        val snap = (outcome as SavedVariablesReadResult.Success).snapshot
        assertEquals("Auctionator.lua", snap.displayName)
        assertEquals(123_456L, snap.lastModifiedEpochMs)
        // Stream-parsed Auctionator files should not materialize a multi-MB content String.
        assertEquals("", snap.content)
        assertEquals(64, snap.contentSha256.length)
        val parsed = snap.preParsedAuctionator
        assertNotNull(parsed)
        assertTrue(parsed!!.serializedPriceDatabaseDetected)
        assertEquals(8, parsed.dbVersion)
        assertEquals(45000L, parsed.prices.getValue("gr:15243:of the Channeler").unitCopper)
        assertEquals(8000L, parsed.prices.getValue("gr:9969:51").unitCopper)
    }

    @Test
    fun `document reader accepts over 5 MB Auctionator lua even when filename is opaque`() {
        val sixMbPadding = 6 * 1024 * 1024
        val prefix = "AUCTIONATOR_CONFIG = { [\"blob\"] = \"".toByteArray(Charsets.UTF_8)
        val suffix = "\" }\n$postingHistoryLua\n".toByteArray(Charsets.UTF_8)
        val stream = SequenceInputStream(
            Collections.enumeration(
                listOf(
                    ByteArrayInputStream(prefix),
                    RepeatingAsciiStream('x'.code, sixMbPadding.toLong()),
                    ByteArrayInputStream(suffix)
                )
            )
        )

        val outcome = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = stream,
            resolvedName = "document:9912",
            lastModifiedEpochMs = null
        )

        assertTrue(outcome is SavedVariablesReadResult.Success)
        val snap = (outcome as SavedVariablesReadResult.Success).snapshot
        assertEquals("", snap.content)
        assertEquals(4, snap.preParsedAuctionator?.prices?.size)
    }

    @Test
    fun `document reader still rejects non-Auctionator files over 5 MB`() {
        val overFiveMb = (ContentResolverSavedVariablesReader.MAX_LUA_FILE_BYTES + 64 * 1024).toLong()
        val prefix = "SYNDICATOR_DATA = {\n  [\"blob\"] = \"".toByteArray(Charsets.UTF_8)
        val suffix = "\"\n}\n".toByteArray(Charsets.UTF_8)
        val stream = SequenceInputStream(
            Collections.enumeration(
                listOf(
                    ByteArrayInputStream(prefix),
                    RepeatingAsciiStream('z'.code, overFiveMb),
                    ByteArrayInputStream(suffix)
                )
            )
        )

        val outcome = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = stream,
            resolvedName = "Syndicator.lua",
            lastModifiedEpochMs = null
        )

        assertTrue(outcome is SavedVariablesReadResult.Unavailable)
        assertEquals(
            ContentResolverSavedVariablesReader.MAX_LUA_FILE_LIMIT_ERROR,
            (outcome as SavedVariablesReadResult.Unavailable).reason
        )
    }

    @Test
    fun `document reader rejects Auctionator lua over 30 MB`() {
        val overThirtyMb = (ContentResolverSavedVariablesReader.MAX_AUCTIONATOR_LUA_FILE_BYTES + 64 * 1024).toLong()
        val prefix = "AUCTIONATOR_PRICE_DATABASE = {\n  \"".toByteArray(Charsets.UTF_8)
        val suffix = "\",\n  [\"serialized\"] = true,\n}\n".toByteArray(Charsets.UTF_8)
        val stream = SequenceInputStream(
            Collections.enumeration(
                listOf(
                    ByteArrayInputStream(prefix),
                    RepeatingAsciiStream('B'.code, overThirtyMb),
                    ByteArrayInputStream(suffix)
                )
            )
        )

        val outcome = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = stream,
            resolvedName = "Auctionator.lua",
            lastModifiedEpochMs = null
        )

        assertTrue(outcome is SavedVariablesReadResult.Unavailable)
        assertEquals(
            ContentResolverSavedVariablesReader.MAX_AUCTIONATOR_LUA_FILE_LIMIT_ERROR,
            (outcome as SavedVariablesReadResult.Unavailable).reason
        )
    }

    private class RepeatingAsciiStream(
        private val byteVal: Int,
        private var remaining: Long
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            remaining--
            return byteVal
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toWrite = minOf(len.toLong(), remaining).toInt()
            b.fill(byteVal.toByte(), off, off + toWrite)
            remaining -= toWrite
            return toWrite
        }
    }

    @Test
    fun `serialized CBOR price database decodes base and random-suffix entries with day timestamps`() {
        val day2180 = 2180L
        val expectedDay2180Ms = (AuctionatorLuaParser.SCAN_DAY_0_EPOCH_SECONDS + day2180 * 86_400L) * 1000L

        val cborBytes = buildTestCborMap(
            "EU Normal_Horde" to buildTestCborMap(
                "4083" to buildTestCborMap(
                    "m" to cborUint(11_000L),
                    "h" to buildTestCborMap("2180" to cborUint(12_000L)),
                    "l" to buildTestCborMap("2180" to cborUint(11_000L)),
                    "a" to buildTestCborMap("2180" to cborUint(2L))
                ),
                "gr:4083:of the Gorilla" to buildTestCborMap(
                    "m" to cborUint(45_000L),
                    "h" to buildTestCborMap("2180" to cborUint(45_000L)),
                    "l" to buildTestCborMap("2180" to cborUint(45_000L)),
                    "a" to buildTestCborMap("2180" to cborUint(1L))
                ),
                // Missing scalar `m`: should fall back to latest day in `l` and parse German UTF-8 suffix.
                "gr:10279:des Gorillas" to buildTestCborMap(
                    "l" to buildTestCborMap("2179" to cborUint(32_000L), "2180" to cborUint(34_000L)),
                    "h" to buildTestCborMap("2180" to cborUint(38_000L))
                ),
                useByteStrings = true
            ),
            useByteStrings = false
        )

        // 1. Raw binary bytes split across positional chunks inside AUCTIONATOR_PRICE_DATABASE with serialized = true.
        val splitAt = cborBytes.size / 2
        val rawLuaStream = ByteArrayOutputStream().apply {
            write("AUCTIONATOR_PRICE_DATABASE = {\n  [\"__dbversion\"] = 8,\n  \"".toByteArray(Charsets.ISO_8859_1))
            write(luaEscapeRawBytes(cborBytes.copyOfRange(0, splitAt)))
            write("\",\n  \"".toByteArray(Charsets.ISO_8859_1))
            write(luaEscapeRawBytes(cborBytes.copyOfRange(splitAt, cborBytes.size)))
            write("\",\n  [\"serialized\"] = true,\n}\n".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()

        val outcome = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = ByteArrayInputStream(rawLuaStream),
            resolvedName = "Auctionator.lua",
            lastModifiedEpochMs = 999L
        )
        assertTrue(outcome is SavedVariablesReadResult.Success)
        val parsed = (outcome as SavedVariablesReadResult.Success).snapshot.preParsedAuctionator!!
        assertFalse(parsed.serializedPriceDatabaseDetected)
        assertEquals(8, parsed.dbVersion)
        assertEquals(11_000L, parsed.prices.getValue("4083").unitCopper)
        assertEquals(expectedDay2180Ms, parsed.prices.getValue("4083").observedAtEpochMs)
        assertEquals(45_000L, parsed.prices.getValue("gr:4083:of the Gorilla").unitCopper)
        assertEquals("of the Gorilla", parsed.prices.getValue("gr:4083:of the Gorilla").suffix)
        assertEquals(expectedDay2180Ms, parsed.prices.getValue("gr:4083:of the Gorilla").observedAtEpochMs)
        assertEquals(34_000L, parsed.prices.getValue("gr:10279:des Gorillas").unitCopper)
        assertEquals("des Gorillas", parsed.prices.getValue("gr:10279:des Gorillas").suffix)
        assertEquals(expectedDay2180Ms, parsed.prices.getValue("gr:10279:des Gorillas").observedAtEpochMs)

        // 2. Per-realm zlib-compressed + Base64-encoded CBOR payload.
        val deflated = zlibCompress(cborBytes)
        val base64 = encodeTestBase64(deflated)
        val realmEncodedLua = """
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["EU Normal_Horde"] = "$base64",
                ["serialized"] = true,
            }
        """.trimIndent()
        val parsedB64 = AuctionatorLuaParser.parse(realmEncodedLua)
        assertFalse(parsedB64.serializedPriceDatabaseDetected)
        assertEquals(45_000L, parsedB64.prices.getValue("gr:4083:of the Gorilla").unitCopper)
        assertEquals(34_000L, parsedB64.prices.getValue("gr:10279:des Gorillas").unitCopper)
    }

    @Test
    fun `plain v8 price database reads day-indexed l and h tables and AUCTIONATOR_LAST_SCAN_TIME`() {
        val day2180Ms = (AuctionatorLuaParser.SCAN_DAY_0_EPOCH_SECONDS + 2180L * 86_400L) * 1000L
        val lua = """
            AUCTIONATOR_LAST_SCAN_TIME = 1766000000
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["EU Normal_Horde"] = {
                    ["gr:4083:of the Gorilla"] = {
                        m = 45000,
                        h = { ["2180"] = 48000 },
                        l = { ["2180"] = 45000 },
                        a = { ["2180"] = 1 },
                    },
                    ["gr:12446:of the Gorilla"] = {
                        l = { ["2179"] = 50000, ["2180"] = 52000 },
                        h = { ["2180"] = 55000 },
                    },
                    ["2770"] = { m = 150 },
                },
            }
        """.trimIndent()

        val result = AuctionatorLuaParser.parse(lua)

        assertFalse(result.serializedPriceDatabaseDetected)
        assertEquals(1_766_000_000_000L, result.lastScanEpochMs)
        assertEquals(45_000L, result.prices.getValue("gr:4083:of the Gorilla").unitCopper)
        assertEquals(day2180Ms, result.prices.getValue("gr:4083:of the Gorilla").observedAtEpochMs)
        assertEquals(52_000L, result.prices.getValue("gr:12446:of the Gorilla").unitCopper)
        assertEquals(day2180Ms, result.prices.getValue("gr:12446:of the Gorilla").observedAtEpochMs)
        assertEquals(150L, result.prices.getValue("2770").unitCopper)
        assertEquals(1_766_000_000_000L, result.prices.getValue("2770").observedAtEpochMs)
    }

    @Test
    fun `packed v8 PvE Horde single-string CBOR decodes gr suffixId keys and flags undecodable blobs`() {
        val day2210 = 2210L
        val expectedDay2210Ms = (AuctionatorLuaParser.SCAN_DAY_0_EPOCH_SECONDS + day2210 * 86_400L) * 1000L

        // Exact real v8 layout: 0xA4 ('¤') 4-entry map with 0x41 byte-string keys Aa, Ah, Am, Al.
        fun packedV8Entry(minCopper: Long, highCopper: Long, lowCopper: Long, available: Long): ByteArray =
            buildTestCborMap(
                "a" to buildTestCborMap(day2210.toString() to cborUint(available), useByteStrings = true),
                "h" to buildTestCborMap(day2210.toString() to cborUint(highCopper), useByteStrings = true),
                "m" to cborUint(minCopper),
                "l" to buildTestCborMap(day2210.toString() to cborUint(lowCopper), useByteStrings = true),
                useByteStrings = true
            )

        val pveHordeCbor = buildTestCborMap(
            "4083" to packedV8Entry(minCopper = 10_000L, highCopper = 12_000L, lowCopper = 10_000L, available = 3L),
            "gr:4083:946" to packedV8Entry(minCopper = 45_000L, highCopper = 49_000L, lowCopper = 45_000L, available = 1L),
            "gr:10279:946" to packedV8Entry(minCopper = 34_000L, highCopper = 36_000L, lowCopper = 34_000L, available = 2L),
            useByteStrings = true
        )
        // Confirm the binary fixture contains the exact ¤Aa / Ah / Am / Al byte markers.
        val latin1Preview = String(pveHordeCbor, Charsets.ISO_8859_1)
        assertTrue(latin1Preview.contains("\u00A4Aa"))
        assertTrue(latin1Preview.contains("Ah"))
        assertTrue(latin1Preview.contains("Am"))
        assertTrue(latin1Preview.contains("Al"))

        // 1. Real single-string ["PvE Horde"] = "<raw CBOR>" without requiring ["serialized"] = true.
        val luaBytes = ByteArrayOutputStream().apply {
            write("AUCTIONATOR_PRICE_DATABASE = {\n  [\"__dbversion\"] = 8,\n  [\"PvE Horde\"] = \"".toByteArray(Charsets.ISO_8859_1))
            write(luaEscapeRawBytes(pveHordeCbor))
            write("\",\n}\n".toByteArray(Charsets.ISO_8859_1))
        }.toByteArray()

        val read = ContentResolverSavedVariablesReader.readStreamToSnapshot(
            inputStream = ByteArrayInputStream(luaBytes),
            resolvedName = "Auctionator.lua",
            lastModifiedEpochMs = 1_766_000_000_000L
        )
        assertTrue(read is SavedVariablesReadResult.Success)
        val parsed = (read as SavedVariablesReadResult.Success).snapshot.preParsedAuctionator!!
        assertFalse(parsed.serializedPriceDatabaseDetected)
        assertEquals(8, parsed.dbVersion)
        assertEquals(10_000L, parsed.prices.getValue("4083").unitCopper)
        assertEquals(45_000L, parsed.prices.getValue("gr:4083:946").unitCopper)
        assertEquals("946", parsed.prices.getValue("gr:4083:946").suffix)
        assertEquals(expectedDay2210Ms, parsed.prices.getValue("gr:4083:946").observedAtEpochMs)
        assertEquals(34_000L, parsed.prices.getValue("gr:10279:946").unitCopper)
        assertEquals(2, parsed.unmappedNumericSuffixCount)
        assertTrue(parsed.diagnosticSummary().contains("numeric suffix ID(s)"))

        // 2. UTF-8 re-encoded Latin-1 bytes (0xC2 0xA4 for '¤') also decode cleanly.
        val utf8ReencodedLua = ByteArrayOutputStream().apply {
            val escaped = String(luaEscapeRawBytes(pveHordeCbor), Charsets.ISO_8859_1)
            write("AUCTIONATOR_PRICE_DATABASE = {\n  [\"__dbversion\"] = 8,\n  [\"PvE Horde\"] = \"".toByteArray(Charsets.UTF_8))
            write(escaped.toByteArray(Charsets.UTF_8))
            write("\",\n}\n".toByteArray(Charsets.UTF_8))
        }.toByteArray()
        val parsedUtf8 = AuctionatorLuaParser.parse(ByteArrayInputStream(utf8ReencodedLua))
        assertFalse(parsedUtf8.serializedPriceDatabaseDetected)
        assertEquals(45_000L, parsedUtf8.prices.getValue("gr:4083:946").unitCopper)

        // 3. Undecodable packed v8 ["PvE Horde"] string without ["serialized"] = true still flags honestly.
        val corruptLua = """
            AUCTIONATOR_PRICE_DATABASE = {
                ["__dbversion"] = 8,
                ["PvE Horde"] = "corrupt-not-cbor-payload",
            }
        """.trimIndent()
        val corruptParsed = AuctionatorLuaParser.parse(corruptLua)
        assertTrue(corruptParsed.serializedPriceDatabaseDetected)
        assertTrue(corruptParsed.prices.isEmpty())
        assertTrue(corruptParsed.diagnosticSummary().contains("not readable"))
    }

    private fun cborHeader(major: Int, value: Long): ByteArray {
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

    private fun cborUint(value: Long): ByteArray = cborHeader(0, value)

    private fun cborStr(text: String, asByteString: Boolean = false): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(raw.size + 5)
        out.write(cborHeader(if (asByteString) 2 else 3, raw.size.toLong()))
        out.write(raw)
        return out.toByteArray()
    }

    private fun buildTestCborMap(
        vararg pairs: Pair<String, ByteArray>,
        useByteStrings: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(cborHeader(5, pairs.size.toLong()))
        for ((k, v) in pairs) {
            out.write(cborStr(k, asByteString = useByteStrings))
            out.write(v)
        }
        return out.toByteArray()
    }

    private fun luaEscapeRawBytes(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(bytes.size * 2)
        for (raw in bytes) {
            val b = raw.toInt() and 0xFF
            when (b) {
                '\\'.code -> out.write("\\\\".toByteArray(Charsets.ISO_8859_1))
                '"'.code -> out.write("\\\"".toByteArray(Charsets.ISO_8859_1))
                '\n'.code -> out.write("\\n".toByteArray(Charsets.ISO_8859_1))
                '\r'.code -> out.write("\\r".toByteArray(Charsets.ISO_8859_1))
                in 0x00..0x1F, 0x7F -> out.write(String.format("\\%03d", b).toByteArray(Charsets.ISO_8859_1))
                else -> out.write(b) // Leave raw 0x80..0xFF bytes unescaped to exercise raw-byte InputStream preservation.
            }
        }
        return out.toByteArray()
    }

    private fun zlibCompress(input: ByteArray): ByteArray {
        val deflater = Deflater()
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(input.size)
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun encodeTestBase64(input: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val has1 = i + 1 < input.size
            val has2 = i + 2 < input.size
            val b1 = if (has1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) input[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple ushr 18) and 0x3F])
            sb.append(alphabet[(triple ushr 12) and 0x3F])
            sb.append(if (has1) alphabet[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (has2) alphabet[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }
}
