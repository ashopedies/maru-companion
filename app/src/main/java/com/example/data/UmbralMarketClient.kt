package com.example.data

import android.content.Context
import com.example.domain.ForeverCatalog
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Umbral Market WoW: Forever public API client (`https://umbralmarket.com/api/forever/v1`).
 *
 * Enforces all Umbral Market API rules:
 * - At most 1 `/items` request per auction house per hour (persisted across restarts).
 * - Never mixes auction houses, rulesets, or factions.
 * - Honors HTTP 429 `Retry-After` (integer seconds or HTTP-date).
 * - Sends an explicit app `User-Agent` header (OkHttp handles gzip transparently).
 * - On error, rate limit, or cooldown, returns Umbral's last saved scan with its age and never
 *   falls back to another price source.
 */
class UmbralMarketClient(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(25, TimeUnit.SECONDS)
        .build(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val baseUrl: String = DEFAULT_BASE_URL
) : MarketPriceSource {

    override val sourceId: MarketPriceSourceId = MarketPriceSourceId.UMBRAL

    private val scans = UmbralScanStore(context.filesDir)
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val locks = ConcurrentHashMap<String, Mutex>()

    private data class ResolvedHouse(
        val regionCode: String,
        val rulesetCode: String,
        val factionCode: String,
        val setCode: String,
        val houseId: Int
    )

    private data class CarriedQuote(
        val minBuyoutCopper: Long,
        val quantity: Int?,
        val observedAtEpochMs: Long
    )

    private data class HouseFetchResult(
        val scan: UmbralSavedHouseScan?,
        val outcome: MarketRefreshOutcome,
        val failure: String?,
        val httpStatus: Int?,
        val fetchedFreshPayload: Boolean,
        val rateLimitedOrCooldown: Boolean,
        val nowMs: Long,
        /** When the hourly cooldown answered instead of the server: the time of the last real request. */
        val skippedSinceFetchMs: Long? = null
    )

    private fun rulesetApiCode(ruleset: WowRuleset): String? = when (ruleset) {
        WowRuleset.Normal -> "normal"
        WowRuleset.PvP -> "pvp"
        WowRuleset.RP -> "rp"
        WowRuleset.RP_PvP -> "rppvp"
        WowRuleset.Hardcore -> null
    }

    private fun houseKey(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): String {
        val rulesetPart = rulesetApiCode(ruleset) ?: ruleset.apiName.lowercase(Locale.ROOT).replace("-", "")
        return "${region.code.lowercase(Locale.ROOT)}.$rulesetPart.${faction.name.lowercase(Locale.ROOT)}"
    }

    override fun hasSavedScan(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Boolean {
        if (rulesetApiCode(ruleset) == null) return false
        return scans.hasSavedScan(houseKey(region, ruleset, faction))
    }

    override fun savedScanModifiedMs(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Long =
        scans.savedScanModifiedMs(houseKey(region, ruleset, faction))

    override fun nextRefreshAllowedAtMs(region: WowRegion, ruleset: WowRuleset, faction: WowFaction): Long? {
        val key = houseKey(region, ruleset, faction)
        val now = clockMillis()
        val lastFetch = prefs.getLong("last_fetch.$key", 0L)
        val cooldownEnd = if (lastFetch in 1L..now) lastFetch + MIN_POLL_INTERVAL_MS else 0L
        return maxOf(prefs.getLong("blocked.$key", 0L), cooldownEnd).takeIf { it > now }
    }

    override suspend fun load(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        refresh: Boolean
    ): MarketFetchBundle = withContext(ioDispatcher) {
        val key = houseKey(region, ruleset, faction)
        locks.getOrPut(key) { Mutex() }.withLock {
            val result = fetchOrReadHouseLocked(region, ruleset, faction, key, refresh)
            buildMarketFetchBundle(region, ruleset, faction, key, refresh, result)
        }
    }

    override suspend fun loadHouseListings(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        refresh: Boolean
    ): HouseListingsSnapshot? = withContext(ioDispatcher) {
        val key = houseKey(region, ruleset, faction)
        locks.getOrPut(key) { Mutex() }.withLock {
            val result = fetchOrReadHouseLocked(region, ruleset, faction, key, refresh)
            val scan = result.scan ?: return@withLock if (refresh) {
                HouseListingsSnapshot(
                    sourceId = MarketPriceSourceId.UMBRAL,
                    region = region,
                    ruleset = ruleset,
                    faction = faction,
                    observedAtEpochMs = 0L,
                    scannedAtEpochMs = 0L,
                    listings = emptyList(),
                    refreshFailed = true,
                    failureReason = result.failure ?: "Umbral Market unavailable"
                )
            } else {
                null
            }
            HouseListingsSnapshot(
                sourceId = MarketPriceSourceId.UMBRAL,
                region = region,
                ruleset = ruleset,
                faction = faction,
                observedAtEpochMs = scan.observedAtEpochMs,
                scannedAtEpochMs = scan.scannedAtEpochMs,
                listings = scan.rows,
                refreshFailed = result.failure != null,
                failureReason = result.failure,
                isStale = result.failure != null ||
                    (result.nowMs - scan.observedAtEpochMs) > TimeUnit.DAYS.toMillis(1),
                refreshSkipped = result.skippedSinceFetchMs != null
            )
        }
    }

    private fun fetchOrReadHouseLocked(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        houseKey: String,
        refresh: Boolean
    ): HouseFetchResult {
        val now = clockMillis()
        val rulesetCode = rulesetApiCode(ruleset)
        if (rulesetCode == null) {
            return HouseFetchResult(
                scan = null,
                outcome = MarketRefreshOutcome.PROVIDER_UNSUPPORTED,
                failure = "Umbral Market does not list ${ruleset.apiName} auction houses.",
                httpStatus = null,
                fetchedFreshPayload = false,
                rateLimitedOrCooldown = false,
                nowMs = now
            )
        }

        val last = runCatching { scans.read(houseKey) }.getOrNull()
        if (!refresh) {
            return HouseFetchResult(
                scan = last,
                outcome = if (last != null) MarketRefreshOutcome.VERIFIED_QUOTES else MarketRefreshOutcome.EMPTY_ZERO_QUOTES,
                failure = null,
                httpStatus = null,
                fetchedFreshPayload = false,
                rateLimitedOrCooldown = false,
                nowMs = now
            )
        }

        val blockedUntil = prefs.getLong("blocked.$houseKey", 0L)
        if (now < blockedUntil) {
            val waitMins = ((blockedUntil - now) / 60_000L).coerceAtLeast(1L)
            return HouseFetchResult(
                scan = last,
                outcome = MarketRefreshOutcome.PROVIDER_HTTP_ERROR,
                failure = "Umbral Market rate limit active (wait ~${waitMins}m).",
                httpStatus = 429,
                fetchedFreshPayload = false,
                rateLimitedOrCooldown = true,
                nowMs = now
            )
        }

        val lastFetch = prefs.getLong("last_fetch.$houseKey", 0L)
        if (lastFetch > 0L && now >= lastFetch && (now - lastFetch) < MIN_POLL_INTERVAL_MS) {
            return HouseFetchResult(
                scan = last,
                outcome = if (last != null) MarketRefreshOutcome.VERIFIED_QUOTES else MarketRefreshOutcome.EMPTY_ZERO_QUOTES,
                failure = if (last == null) "Umbral Market hourly cooldown active." else null,
                httpStatus = 304,
                fetchedFreshPayload = false,
                rateLimitedOrCooldown = true,
                nowMs = now,
                skippedSinceFetchMs = lastFetch
            )
        }

        var httpStatus: Int? = null
        return try {
            val regionCode = region.code.lowercase(Locale.ROOT)
            val factionCode = faction.name.lowercase(Locale.ROOT)
            val house = resolveHouseLocked(regionCode, rulesetCode, factionCode, houseKey, now)
                ?: return HouseFetchResult(
                    scan = last,
                    outcome = MarketRefreshOutcome.PROVIDER_UNSUPPORTED,
                    failure = "No Umbral Market house found for ${region.code} ${ruleset.apiName} · ${faction.label}.",
                    httpStatus = httpStatus,
                    fetchedFreshPayload = false,
                    rateLimitedOrCooldown = false,
                    nowMs = now
                )

            val url = "${baseUrl.trimEnd('/')}/items?region=${house.regionCode}&set=${house.setCode}&faction=${house.factionCode}"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .build()

            client.newCall(req).execute().use { res ->
                httpStatus = res.code
                if (res.code == 429) {
                    val retryMs = parseRetryAfterMs(res.header("Retry-After"), now)
                    prefs.edit().putLong("blocked.$houseKey", now + retryMs).apply()
                    throw MarketHttpException(429, message = "Umbral Market rate limit (HTTP 429)")
                }
                if (!res.isSuccessful) {
                    throw MarketHttpException(res.code, message = "Umbral Market HTTP ${res.code}")
                }
                val rawBody = res.body?.string().orEmpty()
                // Record the hourly fetch before parsing so even a malformed answer counts toward <= 1 req/house/hour.
                prefs.edit().putLong("last_fetch.$houseKey", now).apply()
                val parsed = parseItemsPayload(rawBody, house)
                val hasUsableBuyout = parsed.rows.any { (it.minBuyoutCopper ?: 0L) > 0L && it.quantity > 0 }

                if (last != null && !hasUsableBuyout) {
                    HouseFetchResult(
                        scan = last,
                        outcome = MarketRefreshOutcome.EMPTY_ZERO_QUOTES,
                        failure = null,
                        httpStatus = res.code,
                        fetchedFreshPayload = false,
                        rateLimitedOrCooldown = false,
                        nowMs = now
                    )
                } else {
                    val saved = if (last != null && parsed.observedAtEpochMs < last.observedAtEpochMs) {
                        // Never replace a newer saved scan with an older one.
                        last
                    } else {
                        scans.save(houseKey, parsed, now)
                    }
                    updateCarriedForwardLocked(houseKey, previous = last, current = saved, nowMs = now)
                    val isNewerScan = last == null || saved.observedAtEpochMs >= last.observedAtEpochMs
                    HouseFetchResult(
                        scan = saved,
                        outcome = if (hasUsableBuyout) MarketRefreshOutcome.VERIFIED_QUOTES else MarketRefreshOutcome.EMPTY_ZERO_QUOTES,
                        failure = null,
                        httpStatus = res.code,
                        fetchedFreshPayload = isNewerScan && hasUsableBuyout,
                        rateLimitedOrCooldown = false,
                        nowMs = now
                    )
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val statusFromEx = (e as? MarketHttpException)?.statusCode ?: httpStatus
            val outcome = when {
                statusFromEx != null && statusFromEx !in 200..299 -> MarketRefreshOutcome.PROVIDER_HTTP_ERROR
                e is IOException -> MarketRefreshOutcome.NETWORK_FAILURE
                else -> MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS
            }
            HouseFetchResult(
                scan = last,
                outcome = outcome,
                failure = e.message ?: "Umbral Market unavailable",
                httpStatus = statusFromEx,
                fetchedFreshPayload = false,
                rateLimitedOrCooldown = statusFromEx == 429,
                nowMs = now
            )
        }
    }

    private fun resolveHouseLocked(
        regionCode: String,
        rulesetCode: String,
        factionCode: String,
        houseKey: String,
        nowMs: Long
    ): ResolvedHouse? {
        val cachedSet = prefs.getString("house_set.$houseKey", null)?.trim().orEmpty()
        val cachedHouseId = prefs.getInt("house_id.$houseKey", 0)
        val cachedAt = prefs.getLong("house_ts.$houseKey", 0L)
        if (cachedSet.isNotEmpty() && cachedHouseId > 0 && cachedAt > 0L && (nowMs - cachedAt) < HOUSES_CACHE_TTL_MS) {
            return ResolvedHouse(regionCode, rulesetCode, factionCode, cachedSet, cachedHouseId)
        }

        val regionCacheRaw = prefs.getString("houses_json.$regionCode", null)
        val regionCacheTs = prefs.getLong("houses_json_ts.$regionCode", 0L)
        if (!regionCacheRaw.isNullOrBlank() && regionCacheTs > 0L && (nowMs - regionCacheTs) < HOUSES_CACHE_TTL_MS) {
            val fromRegionCache = parseHouseFromDirectory(regionCacheRaw, regionCode, rulesetCode, factionCode)
            if (fromRegionCache != null) {
                prefs.edit()
                    .putString("house_set.$houseKey", fromRegionCache.setCode)
                    .putInt("house_id.$houseKey", fromRegionCache.houseId)
                    .putLong("house_ts.$houseKey", nowMs)
                    .apply()
                return fromRegionCache
            }
        }

        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/houses?region=$regionCode")
            .header("User-Agent", USER_AGENT)
            .build()

        client.newCall(req).execute().use { res ->
            if (res.code == 429) {
                val retryMs = parseRetryAfterMs(res.header("Retry-After"), nowMs)
                prefs.edit().putLong("blocked.$houseKey", nowMs + retryMs).apply()
                throw MarketHttpException(429, message = "Umbral Market rate limit (HTTP 429)")
            }
            if (!res.isSuccessful) {
                throw MarketHttpException(res.code, message = "Umbral houses directory HTTP ${res.code}")
            }
            val body = res.body?.string().orEmpty()
            val resolved = parseHouseFromDirectory(body, regionCode, rulesetCode, factionCode)
            prefs.edit()
                .putString("houses_json.$regionCode", body)
                .putLong("houses_json_ts.$regionCode", nowMs)
                .apply()
            if (resolved != null) {
                prefs.edit()
                    .putString("house_set.$houseKey", resolved.setCode)
                    .putInt("house_id.$houseKey", resolved.houseId)
                    .putLong("house_ts.$houseKey", nowMs)
                    .apply()
            }
            return resolved
        }
    }

    private fun parseHouseFromDirectory(
        rawJson: String,
        regionCode: String,
        rulesetCode: String,
        factionCode: String
    ): ResolvedHouse? {
        val root = JSONObject(rawJson)
        val sets = root.optJSONArray("sets") ?: return null
        for (i in 0 until sets.length()) {
            val entry = sets.optJSONObject(i) ?: continue
            if (entry.optBoolean("empty", false)) continue
            val entryRuleset = entry.optString("ruleset", "")
                .lowercase(Locale.ROOT)
                .replace("-", "")
                .replace("_", "")
            val normalizedWanted = rulesetCode.lowercase(Locale.ROOT).replace("-", "").replace("_", "")
            if (entryRuleset != normalizedWanted) continue
            val setCode = entry.optString("set", "").trim()
            if (setCode.isEmpty()) continue
            val houses = entry.optJSONObject("houses") ?: continue
            val houseId = houses.optInt(factionCode, 0)
            if (houseId > 0) {
                return ResolvedHouse(
                    regionCode = regionCode,
                    rulesetCode = rulesetCode,
                    factionCode = factionCode,
                    setCode = setCode,
                    houseId = houseId
                )
            }
        }
        return null
    }

    private fun parseItemsPayload(rawJson: String, expectedHouse: ResolvedHouse): UmbralSavedHouseScan {
        val root = JSONObject(rawJson)
        val actualRegion = root.optString("region", "").trim().lowercase(Locale.ROOT)
        val actualFaction = root.optString("faction", "").trim().lowercase(Locale.ROOT)
        val actualSet = root.optString("set", "").trim()
        val actualHouseId = root.optInt("house", 0)

        if (actualRegion.isNotEmpty() && actualRegion != expectedHouse.regionCode) {
            throw IllegalArgumentException("Umbral region mismatch: expected ${expectedHouse.regionCode}, got $actualRegion")
        }
        if (actualFaction.isNotEmpty() && actualFaction != expectedHouse.factionCode) {
            throw IllegalArgumentException("Umbral faction mismatch: expected ${expectedHouse.factionCode}, got $actualFaction")
        }
        if (actualHouseId > 0 && expectedHouse.houseId > 0 && actualHouseId != expectedHouse.houseId) {
            throw IllegalArgumentException("Umbral house mismatch: expected ${expectedHouse.houseId}, got $actualHouseId")
        }

        val tsSec = root.optLong("ts", 0L)
        val scannedSec = root.optLong("scanned", 0L)
        val scannedMs = if (scannedSec > 0L) scannedSec * 1_000L else 0L
        val tsMs = if (tsSec > 0L) tsSec * 1_000L else 0L
        val observedMs = scannedMs.takeIf { it > 0L } ?: tsMs
        if (observedMs <= 0L) {
            throw IllegalArgumentException("Missing Umbral scan timestamp")
        }

        val fieldsArray = root.optJSONArray("fields")
            ?: throw IllegalArgumentException("Missing Umbral fields header")
        val fieldIndex = HashMap<String, Int>(fieldsArray.length())
        for (i in 0 until fieldsArray.length()) {
            val fieldName = fieldsArray.optString(i, "").trim()
            if (fieldName.isNotEmpty()) {
                fieldIndex[fieldName] = i
            }
        }

        val idIdx = fieldIndex["id"] ?: throw IllegalArgumentException("Missing Umbral id column")
        val bkeyIdx = fieldIndex["bkey"] ?: -1
        val sfxIdx = fieldIndex["sfx"] ?: -1
        val nameIdx = fieldIndex["name"] ?: -1
        val qualityIdx = fieldIndex["q"] ?: -1
        val iconIdx = fieldIndex["icon"] ?: -1
        val ilvlIdx = fieldIndex["ilvl"] ?: -1
        val reqIdx = fieldIndex["req"] ?: -1
        val minpIdx = fieldIndex["minp"] ?: -1
        val mktIdx = fieldIndex["mkt"] ?: -1
        val medIdx = fieldIndex["med"] ?: -1
        val qtyIdx = fieldIndex["qty"] ?: -1
        val nIdx = fieldIndex["n"] ?: -1
        val invIdx = fieldIndex["inv"] ?: -1
        val soldIdx = fieldIndex["sold_per_day"] ?: -1
        val saleRateIdx = fieldIndex["sale_rate"] ?: -1
        val avgSaleIdx = fieldIndex["avg_sale"] ?: -1

        val rowsArray = root.optJSONArray("rows") ?: JSONArray()
        val parsedRows = ArrayList<HouseListingRow>(rowsArray.length())
        for (i in 0 until rowsArray.length()) {
            val row = rowsArray.optJSONArray(i) ?: continue
            val itemId = row.optInt(idIdx, 0)
            if (itemId <= 0) continue

            val bkey = if (bkeyIdx >= 0 && !row.isNull(bkeyIdx)) row.optString(bkeyIdx, "").trim() else ""
            val sfx = if (sfxIdx >= 0 && !row.isNull(sfxIdx)) row.optString(sfxIdx, "").trim() else ""
            val name = if (nameIdx >= 0 && !row.isNull(nameIdx)) row.optString(nameIdx, "").trim() else ""
            val minp = row.optPositiveLongAt(minpIdx)
            val mkt = row.optPositiveLongAt(mktIdx)
            val med = row.optPositiveLongAt(medIdx)
            val qty = if (qtyIdx >= 0 && !row.isNull(qtyIdx)) row.optInt(qtyIdx, 0).coerceAtLeast(0) else 0
            val auctionCount = row.optNonNegativeIntAt(nIdx)
            val ilvl = row.optNonNegativeIntAt(ilvlIdx)
            val req = row.optNonNegativeIntAt(reqIdx)
            val quality = row.optNonNegativeIntAt(qualityIdx)
            val inv = row.optNonNegativeIntAt(invIdx)
            val icon = if (iconIdx >= 0 && !row.isNull(iconIdx)) row.optString(iconIdx, "").trim().takeIf { it.isNotEmpty() } else null
            val soldPerDay = row.optNonNegativeDoubleAt(soldIdx)
            val saleRate = row.optNonNegativeDoubleAt(saleRateIdx)
            val avgSale = row.optPositiveLongAt(avgSaleIdx)

            parsedRows.add(
                HouseListingRow(
                    itemId = itemId,
                    bonusKey = bkey,
                    suffixName = sfx,
                    name = name,
                    minBuyoutCopper = if (qty > 0) minp else null,
                    marketValueCopper = mkt,
                    medianCopper = med,
                    avg7dCopper = null,
                    quantity = qty,
                    auctionCount = auctionCount,
                    isBidOnly = false,
                    itemLevel = ilvl,
                    requiredLevel = req,
                    quality = quality,
                    inventoryType = inv,
                    iconName = icon,
                    soldPerDay = soldPerDay,
                    saleRate = saleRate,
                    avgSaleCopper = avgSale
                )
            )
        }

        val resolvedHouseId = if (actualHouseId > 0) actualHouseId else expectedHouse.houseId
        val resolvedSet = actualSet.ifEmpty { expectedHouse.setCode }
        val snapshotKey = computeSnapshotKey(
            raw = rawJson,
            houseId = resolvedHouseId,
            observedMs = observedMs
        )
        return UmbralSavedHouseScan(
            regionCode = expectedHouse.regionCode,
            rulesetCode = expectedHouse.rulesetCode,
            factionCode = expectedHouse.factionCode,
            setCode = resolvedSet,
            houseId = resolvedHouseId,
            observedAtEpochMs = observedMs,
            scannedAtEpochMs = scannedMs.takeIf { it > 0L } ?: observedMs,
            snapshotKey = snapshotKey,
            rows = parsedRows
        )
    }

    private fun buildMarketFetchBundle(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        houseKey: String,
        refresh: Boolean,
        result: HouseFetchResult
    ): MarketFetchBundle {
        val now = result.nowMs
        val scanData = result.scan
        val scanEpochMs = scanData?.observedAtEpochMs ?: 0L
        val failure = result.failure
        val stale = failure != null || scanEpochMs <= 0L || (now - scanEpochMs) > TimeUnit.DAYS.toMillis(1)
        val dateText = if (scanEpochMs > 0L) DateFormat.getDateTimeInstance().format(Date(scanEpochMs)) else null
        val ageText = if (scanEpochMs > 0L) MakeGoldEngine.formatLastSeenAge(scanEpochMs, now) else null
        val houseLabel = "${region.code} ${ruleset.apiName} · ${faction.label}"

        val summary = when {
            failure != null && ageText != null ->
                "$houseLabel · Umbral unavailable · saved scan $ageText"
            failure != null ->
                "$houseLabel · Umbral Market unavailable"
            scanData == null ->
                "$houseLabel · awaiting Umbral scan"
            result.rateLimitedOrCooldown && dateText != null ->
                "$houseLabel · Umbral saved scan $dateText"
            (!refresh || stale) && dateText != null ->
                "$houseLabel · Umbral saved scan $dateText"
            dateText != null ->
                "$houseLabel · Umbral scanned $dateText"
            else ->
                "$houseLabel · Umbral Market"
        }

        val carriedQuotes = readCarriedForwardLocked(houseKey, now)
        // Strictly index ONLY plain (non-suffix) rows for base-item Gold/Watchlist/History snapshots.
        val plainRowsById = LinkedHashMap<Int, HouseListingRow>()
        scanData?.rows?.forEach { row ->
            if (!row.isSuffixVariant && row.itemId > 0) {
                val existing = plainRowsById[row.itemId]
                if (existing == null || ((existing.minBuyoutCopper ?: Long.MAX_VALUE) > (row.minBuyoutCopper ?: Long.MAX_VALUE))) {
                    plainRowsById[row.itemId] = row
                }
            }
        }

        val trackedById = ForeverCatalog.trackedMarketItems.associateBy { it.itemId }
        val craftOutputNames = MakeGoldEngine.craftSpecs().associate { it.finishedItemId to it.name }
        val allIds = LinkedHashSet<Int>(trackedById.size + plainRowsById.size + carriedQuotes.size).apply {
            ForeverCatalog.trackedMarketItems.forEach { if (it.itemId > 0) add(it.itemId) }
            plainRowsById.forEach { (id, row) ->
                if (id > 0 && (row.minBuyoutCopper != null || row.marketValueCopper != null || row.medianCopper != null)) {
                    add(id)
                }
            }
            carriedQuotes.keys.forEach { if (it > 0) add(it) }
        }

        val items = LinkedHashMap<Int, MarketItemSnapshot>(allIds.size)
        for (itemId in allIds) {
            val catalogItem = trackedById[itemId]
            val row = plainRowsById[itemId]
            val itemName = catalogItem?.name
                ?: craftOutputNames[itemId]
                ?: row?.name?.takeIf { it.isNotBlank() }
                ?: ItemDisplayResolver.verifiedEnglishBaseName(itemId)
                ?: "Item #$itemId"
            val itemCategory = catalogItem?.category ?: "Trade Goods"
            val itemRarity = catalogItem?.rarity ?: rarityFromQuality(row?.quality)
            val observedInCurrentScan = row?.minBuyoutCopper != null && row.minBuyoutCopper > 0L && row.quantity > 0
            val carried = if (!observedInCurrentScan) carriedQuotes[itemId] else null

            val resolvedMin = when {
                observedInCurrentScan -> row!!.minBuyoutCopper
                carried != null -> carried.minBuyoutCopper
                else -> null
            }
            val resolvedQty = when {
                observedInCurrentScan -> row!!.quantity
                carried != null -> carried.quantity
                row != null -> row.quantity
                else -> null
            }
            val itemObservedMs = when {
                observedInCurrentScan -> scanEpochMs
                carried != null -> carried.observedAtEpochMs
                else -> scanEpochMs
            }
            val itemStale = when {
                observedInCurrentScan -> stale
                carried != null -> true
                else -> stale
            }
            val sourceLabel = when {
                observedInCurrentScan -> "Umbral Market · $summary"
                carried != null -> "Umbral cached (${MakeGoldEngine.formatLastSeenAge(itemObservedMs, now)})"
                else -> "Umbral Market · $summary"
            }

            val empty = ProactiveSynthesizer.unobservedMarketItem(
                itemId = itemId,
                name = itemName,
                category = itemCategory,
                rarity = itemRarity,
                region = region,
                ruleset = ruleset
            )

            items[itemId] = if (resolvedMin == null) {
                val unobservedLabel = if (dateText == null) sourceLabel else "$sourceLabel · no listed buyout"
                empty.copy(
                    marketAvg7dCopper = null,
                    quantity = resolvedQty,
                    observedRegion = region,
                    observedRuleset = ruleset,
                    observedAtEpochMs = scanEpochMs.takeIf { it > 0L },
                    isStale = itemStale,
                    sourceLabel = unobservedLabel,
                    marketValueCopper = row?.marketValueCopper,
                    marketMedianCopper = row?.medianCopper,
                    sourceId = MarketPriceSourceId.UMBRAL
                )
            } else {
                empty.copy(
                    minBuyoutCopper = resolvedMin,
                    marketAvg7dCopper = null,
                    quantity = resolvedQty,
                    provenance = QuoteProvenance.VERIFIED_UNIT_BUYOUT,
                    observedAtEpochMs = itemObservedMs,
                    observedRegion = region,
                    observedRuleset = ruleset,
                    isStale = itemStale,
                    isCarriedForward = !observedInCurrentScan,
                    sourceLabel = sourceLabel,
                    marketValueCopper = row?.marketValueCopper,
                    marketMedianCopper = row?.medianCopper,
                    sourceId = MarketPriceSourceId.UMBRAL
                )
            }
        }

        val usableCount = items.values.count { it.hasObservedQuote }
        val finalOutcome = when {
            result.outcome != MarketRefreshOutcome.VERIFIED_QUOTES -> result.outcome
            failure == null && usableCount == 0 -> MarketRefreshOutcome.EMPTY_ZERO_QUOTES
            else -> MarketRefreshOutcome.VERIFIED_QUOTES
        }
        val retainedAt = if ((failure != null || finalOutcome == MarketRefreshOutcome.EMPTY_ZERO_QUOTES) && scanEpochMs > 0L) {
            scanEpochMs
        } else {
            null
        }
        val houseDetail = scanData?.let { "set ${it.setCode} · house #${it.houseId}" } ?: houseKey
        return MarketFetchBundle(
            region = region,
            ruleset = ruleset,
            items = items,
            sourceSummary = summary,
            lastSyncedEpochMs = scanEpochMs,
            isLiveApi = usableCount > 0 && !stale,
            refreshFailed = failure != null,
            diagnostics = MarketRefreshDiagnostics(
                outcome = finalOutcome,
                region = region,
                ruleset = ruleset,
                playerSummary = summary,
                technicalDetails = failure ?: "$summary ($houseDetail)",
                endpointLabel = "Umbral Market · $houseKey",
                httpStatus = result.httpStatus,
                responseFormatSummary = "Umbral v1 JSON",
                usableQuoteCount = usableCount,
                attemptedAtEpochMs = result.skippedSinceFetchMs ?: now,
                retainedVerifiedAtEpochMs = retainedAt
            ),
            faction = faction,
            isFreshFeedObservation = result.fetchedFreshPayload && failure == null && usableCount > 0,
            snapshotKey = scanData?.snapshotKey,
            sourceId = MarketPriceSourceId.UMBRAL,
            refreshSkipped = result.skippedSinceFetchMs != null
        )
    }

    private fun readCarriedForwardLocked(houseKey: String, nowMs: Long): MutableMap<Int, CarriedQuote> {
        val raw = prefs.getString("carried.$houseKey", null) ?: return mutableMapOf()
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
                if (min > 0L && obs > 0L && (nowMs - obs) <= CARRIED_FORWARD_TTL_MS) {
                    result[itemId] = CarriedQuote(min, qty, obs)
                }
            }
        }
        return result
    }

    private fun updateCarriedForwardLocked(
        houseKey: String,
        previous: UmbralSavedHouseScan?,
        current: UmbralSavedHouseScan,
        nowMs: Long
    ) {
        val carried = readCarriedForwardLocked(houseKey, nowMs)
        val currentPlainWithBuyout = current.rows
            .asSequence()
            .filter { !it.isSuffixVariant && (it.minBuyoutCopper ?: 0L) > 0L && it.quantity > 0 }
            .map { it.itemId }
            .toHashSet()

        if (previous != null && (nowMs - previous.observedAtEpochMs) <= CARRIED_FORWARD_TTL_MS) {
            previous.rows.forEach { priorRow ->
                if (!priorRow.isSuffixVariant) {
                    val priorMin = priorRow.minBuyoutCopper
                    if (priorMin != null && priorMin > 0L && priorRow.quantity > 0 && priorRow.itemId !in currentPlainWithBuyout) {
                        carried[priorRow.itemId] = CarriedQuote(
                            minBuyoutCopper = priorMin,
                            quantity = priorRow.quantity,
                            observedAtEpochMs = previous.observedAtEpochMs
                        )
                    }
                }
            }
        }
        currentPlainWithBuyout.forEach { carried.remove(it) }

        if (carried.isEmpty()) {
            prefs.edit().remove("carried.$houseKey").apply()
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
        prefs.edit().putString("carried.$houseKey", obj.toString()).apply()
    }

    private fun computeSnapshotKey(raw: String, houseId: Int, observedMs: Long): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        val shortHash = digest.take(8).joinToString("") { "%02x".format(it) }
        return "umbral_${houseId}_${observedMs}_$shortHash"
    }

    private fun rarityFromQuality(quality: Int?): ItemRarity = when (quality) {
        2 -> ItemRarity.UNCOMMON
        3 -> ItemRarity.RARE
        4 -> ItemRarity.EPIC
        5 -> ItemRarity.LEGENDARY
        else -> ItemRarity.COMMON
    }

    private fun JSONArray.optPositiveLongAt(index: Int): Long? {
        if (index < 0 || index >= length() || isNull(index)) return null
        val value = optLong(index, -1L)
        return value.takeIf { it > 0L }
    }

    private fun JSONArray.optNonNegativeIntAt(index: Int): Int? {
        if (index < 0 || index >= length() || isNull(index)) return null
        val value = optInt(index, -1)
        return value.takeIf { it >= 0 }
    }

    private fun JSONArray.optNonNegativeDoubleAt(index: Int): Double? {
        if (index < 0 || index >= length() || isNull(index)) return null
        val value = optDouble(index, Double.NaN)
        return value.takeIf { it.isFinite() && it >= 0.0 }
    }

    companion object {
        const val DEFAULT_BASE_URL: String = "https://umbralmarket.com/api/forever/v1"
        const val USER_AGENT: String = "MaruCompanion/1.0 (Android; WoW Forever Companion)"
        const val PREFS_NAME: String = "umbral_market_v1"
        const val MIN_POLL_INTERVAL_MS: Long = 3_600_000L // Strictly <= 1 request per house per hour
        private val HOUSES_CACHE_TTL_MS: Long = TimeUnit.HOURS.toMillis(24)
        private val CARRIED_FORWARD_TTL_MS: Long = TimeUnit.DAYS.toMillis(7)
        private const val MIN_RETRY_AFTER_SEC: Long = 60L
        private const val MAX_RETRY_AFTER_SEC: Long = 86_400L
        private const val DEFAULT_RETRY_AFTER_SEC: Long = 3_600L

        /**
         * Parses HTTP 429 `Retry-After` as either integer delta-seconds or an RFC-1123 HTTP-date.
         */
        fun parseRetryAfterMs(headerValue: String?, nowMs: Long): Long {
            val clean = headerValue?.trim().orEmpty()
            if (clean.isEmpty()) return DEFAULT_RETRY_AFTER_SEC * 1_000L
            clean.toLongOrNull()?.let { seconds ->
                return seconds.coerceIn(MIN_RETRY_AFTER_SEC, MAX_RETRY_AFTER_SEC) * 1_000L
            }
            val parsedDateMs = runCatching {
                SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("GMT")
                }.parse(clean)?.time
            }.getOrNull()
            if (parsedDateMs != null) {
                val deltaSec = ((parsedDateMs - nowMs) / 1_000L)
                    .coerceIn(MIN_RETRY_AFTER_SEC, MAX_RETRY_AFTER_SEC)
                return deltaSec * 1_000L
            }
            return DEFAULT_RETRY_AFTER_SEC * 1_000L
        }
    }
}
