package com.example.data

import com.example.domain.ForeverCatalog
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.ProactiveSynthesizer
import com.example.domain.QuoteProvenance
import com.example.domain.ResetTimerInfo
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

enum class MarketRefreshOutcome(val label: String) {
    VERIFIED_QUOTES("Observed quotes"),
    PROVIDER_UNSUPPORTED("Pricing unavailable"),
    NETWORK_FAILURE("Network error"),
    PROVIDER_HTTP_ERROR("Provider HTTP error"),
    EMPTY_ZERO_QUOTES("Zero quotes returned"),
    UNRECOGNIZED_FORMAT_OR_UNITS("Unrecognized response")
}

data class MarketRefreshDiagnostics(
    val outcome: MarketRefreshOutcome,
    val region: WowRegion,
    val ruleset: WowRuleset,
    val playerSummary: String,
    val technicalDetails: String,
    val endpointLabel: String,
    val httpStatus: Int? = null,
    val responseFormatSummary: String? = null,
    val usableQuoteCount: Int = 0,
    val attemptedAtEpochMs: Long,
    val retainedVerifiedAtEpochMs: Long? = null
)

class MarketHttpException(
    val statusCode: Int,
    val responseSnippet: String = "",
    message: String = "Provider HTTP $statusCode"
) : IOException(message)

data class MarketFetchBundle(
    val region: WowRegion,
    val ruleset: WowRuleset,
    val items: Map<Int, MarketItemSnapshot>,
    val sourceSummary: String,
    val lastSyncedEpochMs: Long,
    val isLiveApi: Boolean,
    val refreshFailed: Boolean = false,
    val diagnostics: MarketRefreshDiagnostics,
    val faction: WowFaction? = null,
    val isFreshFeedObservation: Boolean? = null,
    val snapshotKey: String? = null,
    val sourceId: MarketPriceSourceId? = null,
    /** True when a requested refresh made no request because the source's cooldown is still running. */
    val refreshSkipped: Boolean = false
)

private enum class ParseStatus {
    PARSED_QUOTES,
    ZERO_QUOTES,
    UNRECOGNIZED_FORMAT_OR_UNITS
}

private data class ParsedPricePayload(
    val status: ParseStatus,
    val quotes: Map<Int, Triple<Long, Long?, Int?>>,
    val formatSummary: String,
    val detailNote: String
)

class SaddlebagAndNewsClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val providerQuoteProvenance: QuoteProvenance = QuoteProvenance.PROVIDER_UNVERIFIED,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val saddlebagFetcher: (suspend (WowRegion, WowRuleset, List<Int>) -> Result<String>)? = null,
) {
    // In-memory retention of the last verified observations per (region, ruleset)
    private val retainedVerifiedQuotes =
        ConcurrentHashMap<Pair<WowRegion, WowRuleset>, MutableMap<Int, MarketItemSnapshot>>()

    /**
     * Fetches WoW: Forever AH pricing for the selected (region, ruleset) pool.
     *
     * Live audit finding (Saddlebag Exchange OpenAPI + live probes):
     * - `/api/wow/forever/itemdata` is an item metadata endpoint (returns HTTP 400 on pricing params).
     * - Every `/api/wow/forever/` auction pricing endpoint (`/listings`, `/bulk-listings`, `/marketshare`)
     *   requires `discord_consent` plus a faction-specific `auctionHouseId`, and returns decimal gold.
     * - `/api/wow/forever/megaitemnames` is a regional TSM average (`desiredPrice`), NOT per-ruleset unit buyout.
     *
     * Therefore, when no verified provider fetcher is supplied, Maru honestly reports
     * `"${region.code} ${ruleset.apiName} pricing unavailable"` (e.g. `"EU Normal pricing unavailable"`)
     * rather than fabricating estimates, substituting another ruleset, or issuing a broken HTTP 400 call.
     */
    suspend fun fetchMarketSnapshot(
        region: WowRegion,
        ruleset: WowRuleset
    ): MarketFetchBundle = withContext(ioDispatcher) {
        val nowMs = clockMillis()
        val poolLabel = "${region.code} ${ruleset.apiName}"
        val poolKey = region to ruleset
        val priorVerifiedForPool = retainedVerifiedQuotes[poolKey].orEmpty()
        val earliestPriorObservedMs = priorVerifiedForPool.values
            .mapNotNull { it.observedAtEpochMs }
            .minOrNull()

        val livePriceMap = mutableMapOf<Int, Triple<Long, Long?, Int?>>()
        var refreshFailed = false
        var outcome: MarketRefreshOutcome
        var httpStatus: Int? = null
        var formatSummary: String? = null
        var technicalDetail: String
        val endpointLabel: String

        val itemIds = ForeverCatalog.trackedMarketItems.map { it.itemId }

        if (saddlebagFetcher == null) {
            // Unauthenticated per-unit buyout pricing for WoW: Forever pools is unavailable on Saddlebag Exchange.
            refreshFailed = true
            outcome = MarketRefreshOutcome.PROVIDER_UNSUPPORTED
            endpointLabel = "Saddlebag Exchange WoW: Forever API"
            formatSummary = "No unauthenticated per-unit buyout endpoint"
            technicalDetail = buildString {
                append("Verified against Saddlebag Exchange OpenAPI & live probes for $poolLabel:\n")
                append("• POST /api/wow/forever/itemdata returns HTTP 400 (metadata-only endpoint, not AH buyouts).\n")
                append("• /api/wow/forever/listings, /bulk-listings, and /marketshare require discord_consent plus a faction-specific auctionHouseId.\n")
                append("• Maru does not substitute other rulesets, Classic/Retail prices, regional TSM averages, or generated estimates.")
            }
        } else {
            endpointLabel = "Configured Forever AH provider ($poolLabel)"
            val fetchResult = saddlebagFetcher.invoke(region, ruleset, itemIds)
            if (fetchResult.isFailure) {
                refreshFailed = true
                val err = fetchResult.exceptionOrNull()
                val parsedHttpCode = (err as? MarketHttpException)?.statusCode
                    ?: extractHttpStatusFromMessage(err?.message)
                if (parsedHttpCode != null) {
                    outcome = MarketRefreshOutcome.PROVIDER_HTTP_ERROR
                    httpStatus = parsedHttpCode
                    formatSummary = "HTTP $parsedHttpCode error response"
                    val snippet = (err as? MarketHttpException)?.responseSnippet?.takeIf { it.isNotBlank() }
                    technicalDetail = buildString {
                        append("Provider returned HTTP $parsedHttpCode for $poolLabel.")
                        if (snippet != null) append("\nResponse excerpt: ${sanitizeDiagnosticsText(snippet)}")
                    }
                } else {
                    outcome = MarketRefreshOutcome.NETWORK_FAILURE
                    formatSummary = "No HTTP response"
                    technicalDetail = "Network request failed for $poolLabel: ${err?.javaClass?.simpleName ?: "Error"} (${sanitizeDiagnosticsText(err?.message ?: "connection failed")})."
                }
            } else {
                httpStatus = 200
                val raw = fetchResult.getOrDefault("")
                val parsed = parseSaddlebagItemData(raw)
                formatSummary = parsed.formatSummary
                when (parsed.status) {
                    ParseStatus.PARSED_QUOTES -> {
                        livePriceMap.putAll(parsed.quotes)
                        outcome = MarketRefreshOutcome.VERIFIED_QUOTES
                        technicalDetail = "${parsed.detailNote} Pool: $poolLabel. Provenance: ${providerQuoteProvenance.name}."
                    }
                    ParseStatus.ZERO_QUOTES -> {
                        outcome = MarketRefreshOutcome.EMPTY_ZERO_QUOTES
                        technicalDetail = "HTTP 200 received for $poolLabel with valid JSON (${parsed.formatSummary}), but 0 tracked items had a usable per-unit buyout quote. ${parsed.detailNote}"
                    }
                    ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS -> {
                        refreshFailed = true
                        outcome = MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS
                        technicalDetail = "HTTP 200 received for $poolLabel, but payload format or price units were unrecognized (${parsed.formatSummary}). ${parsed.detailNote}"
                    }
                }
            }
        }

        val updatedVerifiedForPool = priorVerifiedForPool.toMutableMap()
        val shouldRetainStale = refreshFailed || outcome == MarketRefreshOutcome.EMPTY_ZERO_QUOTES

        val snapshots = ForeverCatalog.trackedMarketItems.associate { entry ->
            val live = livePriceMap[entry.itemId]
            val snapshot = when {
                live != null -> {
                    val fresh = ProactiveSynthesizer.buildMarketAnalytics(
                        itemId = entry.itemId,
                        name = entry.name,
                        category = entry.category,
                        rarity = entry.rarity,
                        currentCopper = live.first,
                        avg7dCopper = live.second,
                        quantity = live.third,
                        provenance = providerQuoteProvenance,
                        region = region,
                        ruleset = ruleset,
                        observedAtEpochMs = nowMs,
                        isStale = false,
                        sourceLabel = "Saddlebag ($poolLabel)"
                    )
                    if (providerQuoteProvenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT) {
                        updatedVerifiedForPool[entry.itemId] = fresh
                    }
                    fresh
                }

                shouldRetainStale && priorVerifiedForPool[entry.itemId] != null -> {
                    val prior = priorVerifiedForPool.getValue(entry.itemId)
                    prior.copy(
                        isStale = true,
                        dealScore = null,
                        sourceLabel = "${prior.sourceLabel.substringBefore(" · Stale")} · Stale (refresh failed)"
                    )
                }

                else -> ProactiveSynthesizer.unobservedMarketItem(
                    itemId = entry.itemId,
                    name = entry.name,
                    category = entry.category,
                    rarity = entry.rarity,
                    region = region,
                    ruleset = ruleset,
                    refreshFailed = refreshFailed
                )
            }
            entry.itemId to snapshot
        }

        if (updatedVerifiedForPool.isNotEmpty()) {
            retainedVerifiedQuotes[poolKey] = updatedVerifiedForPool
        }

        val usedLiveNetwork = !refreshFailed && livePriceMap.isNotEmpty()
        val hasRetainedStale = snapshots.values.any { it.isStale }

        val playerSummary = when (outcome) {
            MarketRefreshOutcome.VERIFIED_QUOTES ->
                "${livePriceMap.size} observed quote${if (livePriceMap.size == 1) "" else "s"} · $poolLabel"
            MarketRefreshOutcome.PROVIDER_UNSUPPORTED ->
                if (hasRetainedStale) {
                    "$poolLabel pricing unavailable — showing prior stale quotes"
                } else {
                    "$poolLabel pricing unavailable"
                }
            MarketRefreshOutcome.NETWORK_FAILURE ->
                if (hasRetainedStale) {
                    "Network error — showing stale quotes · $poolLabel"
                } else {
                    "Network error — could not reach AH provider · $poolLabel"
                }
            MarketRefreshOutcome.PROVIDER_HTTP_ERROR ->
                if (hasRetainedStale) {
                    "Provider HTTP ${httpStatus ?: ""} error — showing stale quotes · $poolLabel".replace("  ", " ")
                } else {
                    "Provider HTTP ${httpStatus ?: ""} error · $poolLabel".replace("  ", " ")
                }
            MarketRefreshOutcome.EMPTY_ZERO_QUOTES ->
                if (hasRetainedStale) {
                    "No new quotes returned — showing stale quotes · $poolLabel"
                } else {
                    "No quotes returned for $poolLabel"
                }
            MarketRefreshOutcome.UNRECOGNIZED_FORMAT_OR_UNITS ->
                if (hasRetainedStale) {
                    "Unrecognized price data — showing stale quotes · $poolLabel"
                } else {
                    "Unrecognized AH price format or units · $poolLabel"
                }
        }

        val diagnostics = MarketRefreshDiagnostics(
            outcome = outcome,
            region = region,
            ruleset = ruleset,
            playerSummary = playerSummary,
            technicalDetails = technicalDetail,
            endpointLabel = endpointLabel,
            httpStatus = httpStatus,
            responseFormatSummary = formatSummary,
            usableQuoteCount = livePriceMap.size,
            attemptedAtEpochMs = nowMs,
            retainedVerifiedAtEpochMs = if (hasRetainedStale) earliestPriorObservedMs else null
        )

        MarketFetchBundle(
            region = region,
            ruleset = ruleset,
            items = snapshots,
            sourceSummary = playerSummary,
            lastSyncedEpochMs = nowMs,
            isLiveApi = usedLiveNetwork,
            refreshFailed = refreshFailed,
            diagnostics = diagnostics,
            isFreshFeedObservation = usedLiveNetwork,
            snapshotKey = if (usedLiveNetwork) "sb_$nowMs" else null
        )
    }

    private fun parseSaddlebagItemData(raw: String): ParsedPricePayload {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) {
            return ParsedPricePayload(
                status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                quotes = emptyMap(),
                formatSummary = "Empty response body",
                detailNote = "Provider returned an empty HTTP 200 body."
            )
        }

        val target = mutableMapOf<Int, Triple<Long, Long?, Int?>>()
        var sawUnrecognizedUnits = false
        var sawKnownContainer = false
        var sawAnyEntries = false

        try {
            when {
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    if (root.has("exception") || root.has("error")) {
                        return ParsedPricePayload(
                            status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                            quotes = emptyMap(),
                            formatSummary = "JSON error object",
                            detailNote = "Provider JSON contained error/exception keys."
                        )
                    }
                    val dataArr = root.optJSONArray("data") ?: root.optJSONArray("items")
                    if (dataArr != null) {
                        sawKnownContainer = true
                        sawAnyEntries = dataArr.length() > 0
                        sawUnrecognizedUnits = parseArrayItems(dataArr, target)
                    } else {
                        val keys = root.keys()
                        var numericKeys = 0
                        while (keys.hasNext()) {
                            val key = keys.next()
                            val id = key.toIntOrNull() ?: continue
                            val obj = root.optJSONObject(key) ?: continue
                            numericKeys++
                            sawAnyEntries = true
                            val extracted = extractPriceTuple(obj)
                            if (extracted.unrecognizedUnit) sawUnrecognizedUnits = true
                            extracted.tuple?.let { target[id] = it }
                        }
                        sawKnownContainer = numericKeys > 0 || root.length() == 0
                    }
                }

                trimmed.startsWith("[") -> {
                    sawKnownContainer = true
                    val arr = JSONArray(trimmed)
                    sawAnyEntries = arr.length() > 0
                    sawUnrecognizedUnits = parseArrayItems(arr, target)
                }

                else -> {
                    val formatHint = if (trimmed.startsWith("<")) "HTML/XML document" else "Non-JSON text"
                    return ParsedPricePayload(
                        status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                        quotes = emptyMap(),
                        formatSummary = formatHint,
                        detailNote = "Expected JSON pricing payload, received $formatHint."
                    )
                }
            }
        } catch (e: JSONException) {
            return ParsedPricePayload(
                status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                quotes = emptyMap(),
                formatSummary = "Malformed JSON",
                detailNote = "JSON parse error: ${sanitizeDiagnosticsText(e.message ?: "invalid syntax")}."
            )
        }

        if (target.isNotEmpty()) {
            return ParsedPricePayload(
                status = ParseStatus.PARSED_QUOTES,
                quotes = target,
                formatSummary = "JSON (${target.size} integer-copper unit buyouts)",
                detailNote = "Parsed ${target.size} usable per-unit buyout quote(s)."
            )
        }
        if (sawUnrecognizedUnits) {
            return ParsedPricePayload(
                status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                quotes = emptyMap(),
                formatSummary = "JSON with non-integer / decimal price units",
                detailNote = "Price field used fractional/non-copper units without a verified unit-buyout contract."
            )
        }
        if (!sawKnownContainer) {
            return ParsedPricePayload(
                status = ParseStatus.UNRECOGNIZED_FORMAT_OR_UNITS,
                quotes = emptyMap(),
                formatSummary = "Unrecognized JSON object schema",
                detailNote = "JSON did not contain a recognized 'data'/'items' array or item-ID map."
            )
        }
        return ParsedPricePayload(
            status = ParseStatus.ZERO_QUOTES,
            quotes = emptyMap(),
            formatSummary = if (sawAnyEntries) "JSON with 0 usable minPrice quotes" else "Empty JSON array/object",
            detailNote = if (sawAnyEntries) {
                "Entries lacked an explicit positive integer-copper 'minPrice' / 'min_price' unit buyout field."
            } else {
                "Provider returned an empty list of listings."
            }
        )
    }

    private fun parseArrayItems(
        arr: JSONArray,
        target: MutableMap<Int, Triple<Long, Long?, Int?>>
    ): Boolean {
        var sawUnrecognizedUnits = false
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("itemID", obj.optInt("item_id", obj.optInt("id", 0)))
            if (id <= 0) continue
            val extracted = extractPriceTuple(obj)
            if (extracted.unrecognizedUnit) sawUnrecognizedUnits = true
            extracted.tuple?.let { target[id] = it }
        }
        return sawUnrecognizedUnits
    }

    private data class PriceExtractOutcome(
        val tuple: Triple<Long, Long?, Int?>? = null,
        val unrecognizedUnit: Boolean = false
    )

    /**
     * Extracts explicit integer-copper minimum buyout fields only (`minPrice` / `min_price`).
     * - Rejects non-integer decimal numbers (such as Saddlebag's 4-decimal gold floats like `12.3456`)
     *   as unrecognized units rather than silently misinterpreting gold as copper.
     * - Deliberately does NOT fall back to `currentMarketValue`, `desiredPrice`, or fabricated averages.
     */
    private fun extractPriceTuple(obj: JSONObject): PriceExtractOutcome {
        val rawPriceAny: Any? = when {
            obj.has("minPrice") && !obj.isNull("minPrice") -> obj.get("minPrice")
            obj.has("min_price") && !obj.isNull("min_price") -> obj.get("min_price")
            else -> return PriceExtractOutcome(null, unrecognizedUnit = false)
        }
        val minPrice = parseStrictPositiveCopperLong(rawPriceAny)
            ?: return PriceExtractOutcome(null, unrecognizedUnit = true)

        val avgAny: Any? = when {
            obj.has("historicPrice") && !obj.isNull("historicPrice") -> obj.get("historicPrice")
            obj.has("avgPrice") && !obj.isNull("avgPrice") -> obj.get("avgPrice")
            else -> null
        }
        val avg = avgAny?.let(::parseStrictPositiveCopperLong)
        val qty = when {
            obj.has("quantity") && !obj.isNull("quantity") -> obj.optInt("quantity", 0).takeIf { it > 0 }
            obj.has("itemQuantity") && !obj.isNull("itemQuantity") -> obj.optInt("itemQuantity", 0).takeIf { it > 0 }
            else -> null
        }
        return PriceExtractOutcome(Triple(minPrice, avg, qty), unrecognizedUnit = false)
    }

    private fun parseStrictPositiveCopperLong(raw: Any?): Long? = when (raw) {
        is Int -> raw.toLong().takeIf { it > 0L }
        is Long -> raw.takeIf { it > 0L }
        is Double -> if (raw > 0.0 && raw == kotlin.math.floor(raw)) raw.toLong() else null
        is Float -> if (raw > 0f && raw == kotlin.math.floor(raw.toDouble()).toFloat()) raw.toLong() else null
        else -> null
    }

    private fun extractHttpStatusFromMessage(message: String?): Int? {
        if (message.isNullOrBlank()) return null
        val match = Regex("""HTTP\s+(\d{3})""", RegexOption.IGNORE_CASE).find(message) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 400..599 }
    }

    private fun sanitizeDiagnosticsText(raw: String): String {
        // Strip any bearer tokens / auth strings / excessive length before exposing to diagnostics UI
        return raw
            .replace(Regex("""(?i)(bearer|token|authorization|apikey|api_key|secret|password)\s*[:=]\s*\S+"""), "$1=[redacted]")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(220)
    }

    /**
     * Calculates live UTC-aligned countdown timers for US and EU WoW Forever resets.
     */
    fun computeResetTimers(region: WowRegion, nowEpochMs: Long = clockMillis()): List<ResetTimerInfo> {
        val utc = TimeZone.getTimeZone("UTC")
        val weeklyTargetDay = if (region == WowRegion.US) Calendar.TUESDAY else Calendar.WEDNESDAY
        val weeklyTargetHour = if (region == WowRegion.US) 15 else 4
        val weeklyMillis = millisUntilNextWeekly(nowEpochMs, weeklyTargetDay, weeklyTargetHour, utc)
        val dailyMillis = millisUntilNextDaily(nowEpochMs, weeklyTargetHour, utc)

        val anchorMs = if (region == WowRegion.US) 1704207600000L else 1704254400000L
        val cycle3d = 3L * 24L * 3600L * 1000L
        val elapsed = ((nowEpochMs - anchorMs) % cycle3d + cycle3d) % cycle3d
        val threeDayMillis = cycle3d - elapsed

        return listOf(
            ResetTimerInfo(
                title = "Weekly Raid Reset",
                subtitle = if (region == WowRegion.US) "Tue 15:00 UTC · MC / BWL" else "Wed 04:00 UTC · MC / BWL",
                remainingMillis = weeklyMillis
            ),
            ResetTimerInfo(
                title = "3-Day Raid Lockout",
                subtitle = "Onyxia / Zul'Gurub Cycle",
                remainingMillis = threeDayMillis
            ),
            ResetTimerInfo(
                title = "Daily Quests & Cooldowns",
                subtitle = if (region == WowRegion.US) "Daily 15:00 UTC" else "Daily 04:00 UTC",
                remainingMillis = dailyMillis
            )
        )
    }

    private fun millisUntilNextWeekly(
        nowMs: Long,
        targetDayOfWeek: Int,
        targetHourUtc: Int,
        utc: TimeZone
    ): Long {
        val cal = Calendar.getInstance(utc).apply {
            timeInMillis = nowMs
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, targetHourUtc)
            var diff = targetDayOfWeek - get(Calendar.DAY_OF_WEEK)
            if (diff < 0 || (diff == 0 && timeInMillis <= nowMs)) {
                diff += 7
            }
            add(Calendar.DAY_OF_YEAR, diff)
        }
        return (cal.timeInMillis - nowMs).coerceAtLeast(0L)
    }

    private fun millisUntilNextDaily(
        nowMs: Long,
        targetHourUtc: Int,
        utc: TimeZone
    ): Long {
        val cal = Calendar.getInstance(utc).apply {
            timeInMillis = nowMs
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            set(Calendar.HOUR_OF_DAY, targetHourUtc)
            if (timeInMillis <= nowMs) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return (cal.timeInMillis - nowMs).coerceAtLeast(0L)
    }
}
