package com.example.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Persisted Umbral Market scan for a single auction house (region + ruleset + faction).
 * Stores both plain items and live random-suffix variant listings verbatim from one scan.
 */
data class UmbralSavedHouseScan(
    val regionCode: String,
    val rulesetCode: String,
    val factionCode: String,
    val setCode: String,
    val houseId: Int,
    val observedAtEpochMs: Long,
    val scannedAtEpochMs: Long,
    val snapshotKey: String,
    val rows: List<HouseListingRow>
)

/**
 * Atomic per-house disk store for Umbral Market scans under `filesDir/umbral-scans/`.
 * Kept completely separate from AHledger's `auction-scans/` directory so sources never mix.
 */
class UmbralScanStore(filesDir: File) {
    private val directory = File(filesDir, "umbral-scans")

    private fun fileFor(houseKey: String): File {
        if (!HOUSE_KEY_REGEX.matches(houseKey)) {
            throw IOException("Invalid Umbral house key: $houseKey")
        }
        return File(directory, "$houseKey.json")
    }

    fun hasSavedScan(houseKey: String): Boolean = runCatching {
        val target = fileFor(houseKey)
        target.isFile && target.length() > 0L
    }.getOrDefault(false)

    fun savedScanModifiedMs(houseKey: String): Long =
        runCatching { fileFor(houseKey).lastModified() }.getOrDefault(0L)

    fun read(houseKey: String): UmbralSavedHouseScan? {
        val target = fileFor(houseKey)
        if (!target.isFile || target.length() <= 0L) return null
        val text = target.readText(StandardCharsets.UTF_8)
        return parseStoredJson(text, houseKey)
    }

    /**
     * Atomically writes [scan] to disk. Rejects future timestamps and refuses to overwrite
     * a newer valid saved scan with an older observation.
     */
    fun save(houseKey: String, scan: UmbralSavedHouseScan, nowMs: Long): UmbralSavedHouseScan {
        if (scan.observedAtEpochMs <= 0L) {
            throw IOException("Invalid Umbral scan timestamp")
        }
        if (scan.observedAtEpochMs > nowMs + MAX_FUTURE_SKEW_MS) {
            throw IOException("Future Umbral scan timestamp")
        }
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Cannot create Umbral scan directory")
        }
        val previous = runCatching { read(houseKey) }.getOrNull()
        if (previous != null && scan.observedAtEpochMs < previous.observedAtEpochMs) {
            throw IOException("Older Umbral scan received")
        }
        val payload = serializeStoredJson(scan)
        val target = fileFor(houseKey)
        val staging = File.createTempFile("umbral-", ".tmp", directory)
        try {
            FileOutputStream(staging).use { stream ->
                stream.write(payload.toByteArray(StandardCharsets.UTF_8))
                stream.fd.sync()
            }
            if (!staging.renameTo(target)) {
                if (target.exists() && !target.delete()) {
                    throw IOException("Could not replace saved Umbral scan")
                }
                if (!staging.renameTo(target)) {
                    throw IOException("Could not move saved Umbral scan into place")
                }
            }
            return scan
        } finally {
            if (staging.exists()) {
                staging.delete()
            }
        }
    }

    private fun serializeStoredJson(scan: UmbralSavedHouseScan): String {
        val rowsArray = JSONArray()
        for (row in scan.rows) {
            val arr = JSONArray()
                .put(row.itemId)
                .put(row.bonusKey)
                .put(row.suffixName)
                .put(row.name)
                .put(row.minBuyoutCopper ?: JSONObject.NULL)
                .put(row.marketValueCopper ?: JSONObject.NULL)
                .put(row.medianCopper ?: JSONObject.NULL)
                .put(row.quantity)
                .put(row.auctionCount ?: JSONObject.NULL)
                .put(row.itemLevel ?: JSONObject.NULL)
                .put(row.requiredLevel ?: JSONObject.NULL)
                .put(row.quality ?: JSONObject.NULL)
                .put(row.inventoryType ?: JSONObject.NULL)
                .put(row.iconName ?: JSONObject.NULL)
                .put(row.soldPerDay ?: JSONObject.NULL)
                .put(row.saleRate ?: JSONObject.NULL)
                .put(row.avgSaleCopper ?: JSONObject.NULL)
            rowsArray.put(arr)
        }
        return JSONObject()
            .put("version", SCHEMA_VERSION)
            .put("region", scan.regionCode)
            .put("ruleset", scan.rulesetCode)
            .put("faction", scan.factionCode)
            .put("set", scan.setCode)
            .put("houseId", scan.houseId)
            .put("observedAtEpochMs", scan.observedAtEpochMs)
            .put("scannedAtEpochMs", scan.scannedAtEpochMs)
            .put("snapshotKey", scan.snapshotKey)
            .put("rows", rowsArray)
            .toString()
    }

    private fun parseStoredJson(text: String, expectedHouseKey: String): UmbralSavedHouseScan {
        val root = JSONObject(text)
        val version = root.optInt("version", 0)
        if (version != SCHEMA_VERSION) {
            throw IOException("Unsupported Umbral scan version: $version")
        }
        val regionCode = root.optString("region", "").lowercase()
        val rulesetCode = root.optString("ruleset", "").lowercase()
        val factionCode = root.optString("faction", "").lowercase()
        val actualKey = "$regionCode.$rulesetCode.$factionCode"
        if (!actualKey.equals(expectedHouseKey, ignoreCase = true)) {
            throw IOException("Umbral scan house mismatch: expected $expectedHouseKey, found $actualKey")
        }
        val setCode = root.optString("set", "")
        val houseId = root.optInt("houseId", 0)
        val observedAtEpochMs = root.optLong("observedAtEpochMs", 0L)
        val scannedAtEpochMs = root.optLong("scannedAtEpochMs", observedAtEpochMs)
        val snapshotKey = root.optString("snapshotKey", "")
        if (observedAtEpochMs <= 0L) {
            throw IOException("Missing Umbral scan timestamp")
        }
        val rowsArray = root.optJSONArray("rows") ?: JSONArray()
        val rows = ArrayList<HouseListingRow>(rowsArray.length())
        for (i in 0 until rowsArray.length()) {
            val arr = rowsArray.optJSONArray(i) ?: continue
            val itemId = arr.optInt(0, 0)
            if (itemId <= 0) continue
            val bonusKey = arr.optString(1, "")
            val suffixName = arr.optString(2, "")
            val name = arr.optString(3, "")
            val minp = arr.optNullablePositiveLong(4)
            val mkt = arr.optNullablePositiveLong(5)
            val med = arr.optNullablePositiveLong(6)
            val qty = arr.optInt(7, 0).coerceAtLeast(0)
            val auctionCount = arr.optNullableNonNegativeInt(8)
            val itemLevel = arr.optNullableNonNegativeInt(9)
            val requiredLevel = arr.optNullableNonNegativeInt(10)
            val quality = arr.optNullableNonNegativeInt(11)
            val inventoryType = arr.optNullableNonNegativeInt(12)
            val iconName = arr.optNullableString(13)
            val soldPerDay = arr.optNullableDouble(14)
            val saleRate = arr.optNullableDouble(15)
            val avgSaleCopper = arr.optNullablePositiveLong(16)
            rows.add(
                HouseListingRow(
                    itemId = itemId,
                    bonusKey = bonusKey,
                    suffixName = suffixName,
                    name = name,
                    minBuyoutCopper = minp,
                    marketValueCopper = mkt,
                    medianCopper = med,
                    quantity = qty,
                    auctionCount = auctionCount,
                    itemLevel = itemLevel,
                    requiredLevel = requiredLevel,
                    quality = quality,
                    inventoryType = inventoryType,
                    iconName = iconName,
                    soldPerDay = soldPerDay,
                    saleRate = saleRate,
                    avgSaleCopper = avgSaleCopper
                )
            )
        }
        return UmbralSavedHouseScan(
            regionCode = regionCode,
            rulesetCode = rulesetCode,
            factionCode = factionCode,
            setCode = setCode,
            houseId = houseId,
            observedAtEpochMs = observedAtEpochMs,
            scannedAtEpochMs = scannedAtEpochMs,
            snapshotKey = snapshotKey,
            rows = rows
        )
    }

    private fun JSONArray.optNullablePositiveLong(index: Int): Long? {
        if (index >= length() || isNull(index)) return null
        val value = optLong(index, -1L)
        return value.takeIf { it > 0L }
    }

    private fun JSONArray.optNullableNonNegativeInt(index: Int): Int? {
        if (index >= length() || isNull(index)) return null
        val value = optInt(index, -1)
        return value.takeIf { it >= 0 }
    }

    private fun JSONArray.optNullableString(index: Int): String? {
        if (index >= length() || isNull(index)) return null
        return optString(index, "").trim().takeIf { it.isNotEmpty() }
    }

    private fun JSONArray.optNullableDouble(index: Int): Double? {
        if (index >= length() || isNull(index)) return null
        val value = optDouble(index, Double.NaN)
        return value.takeIf { it.isFinite() && it >= 0.0 }
    }

    companion object {
        private const val SCHEMA_VERSION = 1
        private const val MAX_FUTURE_SKEW_MS = 300_000L
        private val HOUSE_KEY_REGEX = Regex("^[a-z0-9_]+\\.[a-z0-9_]+\\.[a-z0-9_]+$")
    }
}
