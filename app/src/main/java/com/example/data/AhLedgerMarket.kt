package com.example.data

import android.content.Context
import com.example.domain.ForeverCatalog
import com.example.domain.MarketPriceSourceId
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.TimeUnit

class AhLedgerMarket(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis
) : MarketPriceSource {
    override val sourceId: MarketPriceSourceId = MarketPriceSourceId.AHLEDGER

    private val scans = LedgerScanStore(context.filesDir)
    private val cache = context.getSharedPreferences("ahledger_tables_v1", Context.MODE_PRIVATE)
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private fun key(region: WowRegion, ruleset: WowRuleset, faction: WowFaction) =
        "forever." + ruleset.apiName.lowercase().replace("-", "") + "." +
            faction.name.lowercase() + "." + region.code.lowercase()

    override fun hasSavedScan(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Boolean =
        scans.hasSavedScan(key(region, ruleset, faction))

    override fun savedScanModifiedMs(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Long =
        scans.savedScanModifiedMs(key(region, ruleset, faction))

    private fun rememberBackoff(market: String, now: Long, retryAfter: String?) {
        val seconds = retryAfter?.toLongOrNull()?.coerceIn(60, 86_400) ?: 3_600
        cache.edit().putLong("blocked.$market", now + seconds * 1_000).apply()
    }

    private data class CarriedQuote(
        val minBuyoutCopper: Long,
        val quantity: Int?,
        val observedAtEpochMs: Long
    )

    private fun readCarriedForward(market: String, now: Long): MutableMap<Int, CarriedQuote> {
        val raw = cache.getString("carried.$market", null) ?: return mutableMapOf()
        val result = mutableMapOf<Int, CarriedQuote>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val keyStr = keys.next()
                val itemId = keyStr.toIntOrNull() ?: continue
                val entry = obj.optJSONObject(keyStr) ?: continue
                val min = entry.optLong("m", -1L)
                val obs = entry.optLong("t", 0L)
                val qty = if (entry.has("q") && !entry.isNull("q")) entry.optInt("q") else null
                if (min > 0L && obs > 0L && (now - obs) <= CARRIED_FORWARD_TTL_MS) {
                    result[itemId] = CarriedQuote(min, qty, obs)
                }
            }
        }
        return result
    }

    private fun writeCarriedForward(market: String, carried: Map<Int, CarriedQuote>) {
        if (carried.isEmpty()) {
            cache.edit().remove("carried.$market").apply()
            return
        }
        val obj = JSONObject()
        carried.forEach { (itemId, quote) ->
            val entry = JSONObject()
                .put("m", quote.minBuyoutCopper)
                .put("t", quote.observedAtEpochMs)
            if (quote.quantity != null) entry.put("q", quote.quantity)
            obj.put(itemId.toString(), entry)
        }
        cache.edit().putString("carried.$market", obj.toString()).apply()
    }

    override suspend fun load(region: WowRegion, ruleset: WowRuleset, faction: WowFaction, refresh: Boolean): MarketFetchBundle =
        withContext(ioDispatcher) {
            val market = key(region, ruleset, faction)
            locks.getOrPut(market) { Mutex() }.withLock {
                val now = clockMillis()
                val last = runCatching { scans.read(market) }.getOrNull()
                    ?: cache.getString(market, null)?.let { raw ->
                        runCatching {
                            scans.save(market, raw, now).also { cache.edit().remove(market).apply() }
                        }.getOrNull()
                    }
                val carriedQuotes = readCarriedForward(market, now)
                var table = last
                var failure: String? = null
                var status: Int? = null
                var fetchedFreshPayload = false
                var skippedRowCount = 0
                var snapshotFingerprint: String? = null
                var outcome = MarketRefreshOutcome.VERIFIED_QUOTES
                fun request(path: String) = Request.Builder().url("https://api.ahledger.com/v1/$path")
                if (refresh && now < cache.getLong("blocked.$market", 0)) {
                    failure = "Provider rate limit. Try again later."
                    outcome = MarketRefreshOutcome.PROVIDER_HTTP_ERROR
                    status = 429
                } else if (refresh && now >= cache.getLong("retry.$market", 0)) {
                    try {
                        val list = request("markets").build()
                        client.newCall(list).execute().use { res ->
                            status = res.code
                            if (!res.isSuccessful) {
                                if (res.code == 429) rememberBackoff(market, now, res.header("Retry-After"))
                                throw IOException("Market directory HTTP ${res.code}")
                            }
                            val markets = JSONObject(res.body?.string().orEmpty()).getJSONArray("markets")
                            require((0 until markets.length()).any { i ->
                                val m = markets.getJSONObject(i)
                                m.optString("id").equals(market, true) &&
                                    m.optString("game").equals("forever", true) &&
                                    m.optString("region").equals(region.code, true) &&
                                    m.optString("faction").equals(faction.name, true) &&
                                    m.optString("ruleset").replace("-", "").equals(market.split('.')[1], true)
                            }) { "Market absent from AHledger directory" }
                        }
                        val req = request("pricetable/$market")
                        if (last != null) cache.getString("etag.$market", null)?.let { req.header("If-None-Match", it) }
                        client.newCall(req.build()).execute().use { res ->
                            status = res.code
                            if (res.code == 429) {
                                rememberBackoff(market, now, res.header("Retry-After"))
                            }
                            if (res.code != 304 || last == null) {
                                if (!res.isSuccessful) throw IOException("Price table HTTP ${res.code}")
                                val raw = res.body?.string().orEmpty()
                                val parsed = LedgerTable.parse(raw, market)
                                val hasUsable = parsed.rows.values.any { it.minimum != null }
                                if (last != null && !hasUsable) {
                                    outcome = MarketRefreshOutcome.EMPTY_ZERO_QUOTES
                                } else {
                                    scans.save(market, raw, now)
                                    val etag = res.header("ETag")
                                    cache.edit().putString("etag.$market", etag).apply()
                                    if (last != null) {
                                        last.rows.forEach { (itemId, priorRow) ->
                                            val priorMin = priorRow.minimum
                                            if (priorMin != null && parsed.rows[itemId]?.minimum == null &&
                                                (now - last.observed) <= CARRIED_FORWARD_TTL_MS
                                            ) {
                                                carriedQuotes[itemId] = CarriedQuote(
                                                    minBuyoutCopper = priorMin,
                                                    quantity = priorRow.quantity,
                                                    observedAtEpochMs = last.observed
                                                )
                                            }
                                        }
                                    }
                                    parsed.rows.forEach { (itemId, freshRow) ->
                                        if (freshRow.minimum != null) {
                                            carriedQuotes.remove(itemId)
                                        }
                                    }
                                    writeCarriedForward(market, carriedQuotes)
                                    table = parsed
                                    skippedRowCount = parsed.skippedRows
                                    if (skippedRowCount > 0) {
                                        runCatching {
                                            android.util.Log.w(
                                                "AhLedgerMarket",
                                                "AHL1 $market: skipped $skippedRowCount malformed row(s), committed ${parsed.rows.size} row(s)"
                                            )
                                        }
                                    }
                                    fetchedFreshPayload = true
                                    snapshotFingerprint = computeSnapshotKey(raw, etag, parsed.observed)
                                }
                            }
                            cache.edit().putLong("retry.$market", now + 60_000).apply()
                        }
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        failure = e.message ?: "Provider unavailable"
                        outcome = when (e) {
                            is IOException -> if (status != null && (status ?: 0) !in 200..299) MarketRefreshOutcome.PROVIDER_HTTP_ERROR else MarketRefreshOutcome.NETWORK_FAILURE
                            else -> MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS
                        }
                    }
                } else if (refresh && last == null) {
                    failure = "Provider retry interval active"
                    outcome = MarketRefreshOutcome.PROVIDER_HTTP_ERROR
                }
                val data = table
                val scan = data?.observed ?: 0
                val stale = failure != null || now - scan > TimeUnit.DAYS.toMillis(1)
                val date = if (scan > 0) DateFormat.getDateTimeInstance().format(Date(scan)) else null
                val label = "${region.code} ${ruleset.apiName} · ${faction.label}"
                val summary = when {
                    failure != null && date != null -> "$label · saved scan $date · refresh failed"
                    failure != null -> "$label · provider unavailable"
                    data == null -> "$label · awaiting scan"
                    scan == 0L -> "$label · market never scanned"
                    (!refresh || stale) -> "$label · saved scan $date"
                    else -> "$label · scanned $date"
                }
                val trackedById = ForeverCatalog.trackedMarketItems.associateBy { it.itemId }
                val craftOutputNames = com.example.domain.MakeGoldEngine.craftSpecs()
                    .associate { it.finishedItemId to it.name }
                val allIds = LinkedHashSet<Int>(trackedById.size + (data?.rows?.size ?: 0) + carriedQuotes.size).apply {
                    ForeverCatalog.trackedMarketItems.forEach { if (it.itemId > 0) add(it.itemId) }
                    data?.rows?.forEach { (id, row) ->
                        if (id > 0 && (row.minimum != null || row.isBidOnly || row.rollingReference() != null)) add(id)
                    }
                    carriedQuotes.keys.forEach { if (it > 0) add(it) }
                }
                val items = LinkedHashMap<Int, com.example.domain.MarketItemSnapshot>(allIds.size)
                for (itemId in allIds) {
                    val catalogItem = trackedById[itemId]
                    val itemName = catalogItem?.name
                        ?: craftOutputNames[itemId]
                        ?: com.example.domain.ItemDisplayResolver.verifiedEnglishBaseName(itemId)
                        ?: "Item #$itemId"
                    val itemCategory = catalogItem?.category ?: "Trade Goods"
                    val itemRarity = catalogItem?.rarity ?: com.example.domain.ItemRarity.COMMON
                    val currentRow = data?.rows?.get(itemId)
                    val observedInCurrentScan = currentRow?.minimum != null && !currentRow.isBidOnly
                    val carried = if (!observedInCurrentScan) carriedQuotes[itemId] else null
                    val rollingRef = if (!observedInCurrentScan && carried == null && currentRow?.isBidOnly != true) {
                        currentRow?.rollingReference()
                    } else {
                        null
                    }
                    val currentScanHasNoBuyout = currentRow != null && !observedInCurrentScan
                    val resolvedMin = when {
                        observedInCurrentScan -> currentRow!!.minimum
                        carried != null -> carried.minBuyoutCopper
                        else -> null
                    }
                    val resolvedQty = when {
                        observedInCurrentScan -> currentRow!!.quantity
                        currentRow?.isBidOnly == true -> currentRow.quantity
                        carried != null -> carried.quantity
                        rollingRef != null -> currentRow?.quantity ?: 0
                        else -> null
                    }
                    val itemScan = when {
                        observedInCurrentScan -> scan
                        carried != null -> carried.observedAtEpochMs
                        else -> scan
                    }
                    val itemStale = when {
                        observedInCurrentScan -> stale
                        carried != null -> currentScanHasNoBuyout || failure != null || now - itemScan > TimeUnit.DAYS.toMillis(1)
                        rollingRef != null -> true
                        else -> stale
                    }
                    val resolvedBidCopper = if (!observedInCurrentScan && currentRow?.isBidOnly == true) {
                        currentRow.bidCopper
                    } else {
                        null
                    }
                    val source = when {
                        observedInCurrentScan -> "AHledger · $summary"
                        carried != null && currentRow?.isBidOnly == true ->
                            "Cached buyout (${com.example.domain.MakeGoldEngine.formatLastSeenAge(itemScan, now)}) · bid only now"
                        carried != null && itemStale ->
                            "Cached · ${com.example.domain.MakeGoldEngine.formatLastSeenAge(itemScan, now)}"
                        currentRow?.isBidOnly == true -> "AHledger (bid only · no buyout) · $summary"
                        rollingRef != null -> AHLEDGER_AVG_SOURCE_LABEL
                        else -> "AHledger · $summary"
                    }
                    val empty = ProactiveSynthesizer.unobservedMarketItem(
                        itemId, itemName, itemCategory, itemRarity, region, ruleset, failure != null
                    )
                    items[itemId] = if (resolvedMin == null) {
                        val unobservedLabel = when {
                            currentRow?.isBidOnly == true -> source
                            rollingRef != null -> source
                            date == null -> source
                            else -> "$source · no listed buyout"
                        }
                        empty.copy(
                            marketAvg7dCopper = currentRow?.avg7d ?: rollingRef,
                            quantity = resolvedQty,
                            observedRegion = region,
                            observedRuleset = ruleset,
                            observedAtEpochMs = scan.takeIf { it > 0L },
                            isStale = itemStale,
                            sourceLabel = unobservedLabel,
                            bidCopper = resolvedBidCopper,
                            marketValueCopper = currentRow?.marketValue,
                            sourceId = MarketPriceSourceId.AHLEDGER
                        )
                    } else {
                        empty.copy(
                            minBuyoutCopper = resolvedMin,
                            marketAvg7dCopper = currentRow?.avg7d,
                            quantity = resolvedQty,
                            provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                            observedAtEpochMs = itemScan,
                            observedRegion = region,
                            observedRuleset = ruleset,
                            isStale = itemStale,
                            isCarriedForward = !observedInCurrentScan,
                            sourceLabel = source,
                            bidCopper = resolvedBidCopper,
                            marketValueCopper = currentRow?.marketValue,
                            sourceId = MarketPriceSourceId.AHLEDGER
                        )
                    }
                }
                val count = items.values.count {
                    it.hasObservedQuote && !it.sourceLabel.startsWith(AHLEDGER_AVG_SOURCE_PREFIX)
                }
                if (failure == null && count == 0) outcome = MarketRefreshOutcome.EMPTY_ZERO_QUOTES
                val isFresh = fetchedFreshPayload && failure == null && count > 0
                val technicalDetails = when {
                    failure != null -> failure
                    skippedRowCount > 0 ->
                        "$summary · Skipped $skippedRowCount malformed ${if (skippedRowCount == 1) "row" else "rows"}"
                    else -> summary
                }
                val retainedAt = if ((failure != null || outcome == MarketRefreshOutcome.EMPTY_ZERO_QUOTES) && scan > 0L) {
                    scan
                } else {
                    null
                }
                MarketFetchBundle(
                    region = region,
                    ruleset = ruleset,
                    items = items,
                    sourceSummary = summary,
                    lastSyncedEpochMs = scan,
                    isLiveApi = count > 0 && !stale,
                    refreshFailed = failure != null,
                    diagnostics = MarketRefreshDiagnostics(
                        outcome = outcome,
                        region = region,
                        ruleset = ruleset,
                        playerSummary = summary,
                        technicalDetails = technicalDetails,
                        endpointLabel = "AHledger · $market",
                        httpStatus = status,
                        responseFormatSummary = "AHL1",
                        usableQuoteCount = count,
                        attemptedAtEpochMs = now,
                        retainedVerifiedAtEpochMs = retainedAt
                    ),
                    faction = faction,
                    isFreshFeedObservation = isFresh,
                    snapshotKey = snapshotFingerprint,
                    sourceId = MarketPriceSourceId.AHLEDGER
                )
            }
        }

    override suspend fun loadHouseListings(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        refresh: Boolean
    ): HouseListingsSnapshot? = withContext(ioDispatcher) {
        val market = key(region, ruleset, faction)
        val bundle = if (refresh) load(region, ruleset, faction, refresh = true) else null
        val table = runCatching { scans.read(market) }.getOrNull()
        if (table == null) {
            return@withContext if (refresh) {
                HouseListingsSnapshot(
                    sourceId = MarketPriceSourceId.AHLEDGER,
                    region = region,
                    ruleset = ruleset,
                    faction = faction,
                    observedAtEpochMs = 0L,
                    listings = emptyList(),
                    refreshFailed = true,
                    failureReason = bundle?.diagnostics?.technicalDetails ?: "No AHledger snapshot"
                )
            } else {
                null
            }
        }
        val rows = table.rows.map { (itemId, row) ->
            HouseListingRow(
                itemId = itemId,
                minBuyoutCopper = row.minimum,
                bidCopper = row.bidCopper,
                marketValueCopper = row.marketValue,
                avg7dCopper = row.avg7d,
                quantity = row.quantity ?: 0,
                isBidOnly = row.isBidOnly
            )
        }
        HouseListingsSnapshot(
            sourceId = MarketPriceSourceId.AHLEDGER,
            region = region,
            ruleset = ruleset,
            faction = faction,
            observedAtEpochMs = table.observed,
            listings = rows,
            refreshFailed = bundle?.refreshFailed == true,
            failureReason = if (bundle?.refreshFailed == true) bundle.diagnostics.technicalDetails else null
        )
    }

    private fun computeSnapshotKey(raw: String, etag: String?, observedMs: Long): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val shortHash = digest.take(8).joinToString("") { "%02x".format(it) }
        val cleanEtag = etag?.trim()?.take(24).orEmpty()
        return if (cleanEtag.isNotBlank()) "ahl_${observedMs}_${shortHash}_$cleanEtag" else "ahl_${observedMs}_$shortHash"
    }

    companion object {
        const val AHLEDGER_AVG_SOURCE_PREFIX: String = "AHledger avg"
        const val AHLEDGER_AVG_SOURCE_LABEL: String = "AHledger avg · No active listings"
        private val CARRIED_FORWARD_TTL_MS = TimeUnit.DAYS.toMillis(7)
    }
}
