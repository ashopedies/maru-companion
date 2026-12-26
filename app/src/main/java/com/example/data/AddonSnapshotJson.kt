package com.example.data

import com.example.domain.PersistedSourceFreshness
import com.example.domain.WowClass
import org.json.JSONArray
import org.json.JSONObject

// Addon snapshot (SavedVariables-derived) JSON codecs. Shared by SharedPreferencesPersonalStore and PhoneTransferCodec
// so that phone transfer reuses exactly the same validated serialization as local persistence.

internal fun encodeSourceFreshnessJson(entries: Map<String, PersistedSourceFreshness>): String {
    val root = JSONObject()
    entries.values.forEach { entry ->
        if (entry.scopeKey.isBlank() || entry.sourceId.isBlank()) return@forEach
        root.put(
            entry.scopeKey,
            JSONObject()
                .put("sourceId", entry.sourceId)
                .put("lastSyncedAtMs", entry.lastSyncedAtMs ?: JSONObject.NULL)
                .put("dataObservedAtMs", entry.dataObservedAtMs ?: JSONObject.NULL)
                .put("scoringProfileKey", entry.scoringProfileKey ?: JSONObject.NULL)
                .put("sourceModifiedAtMs", entry.sourceModifiedAtMs ?: JSONObject.NULL)
                .put("marketObservedAtMs", entry.marketObservedAtMs ?: JSONObject.NULL)
                .put("itemDbModifiedAtMs", entry.itemDbModifiedAtMs ?: JSONObject.NULL)
        )
    }
    return root.toString()
}

internal fun decodeSourceFreshnessJson(raw: String?): Map<String, PersistedSourceFreshness> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = JSONObject(raw)
        val out = LinkedHashMap<String, PersistedSourceFreshness>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val scopeKey = keys.next().trim()
            if (scopeKey.isBlank()) continue
            val obj = root.optJSONObject(scopeKey) ?: continue
            val sourceId = obj.optString("sourceId").trim().takeIf { it.isNotBlank() && it != "null" } ?: continue
            fun optPositiveLong(name: String): Long? =
                if (!obj.has(name) || obj.isNull(name)) null
                else obj.optLong(name, 0L).takeIf { it > 0L }
            fun optCleanString(name: String): String? =
                if (!obj.has(name) || obj.isNull(name)) null
                else obj.optString(name).trim().takeIf { it.isNotBlank() && it != "null" }
            out[scopeKey] = PersistedSourceFreshness(
                scopeKey = scopeKey,
                sourceId = sourceId,
                lastSyncedAtMs = optPositiveLong("lastSyncedAtMs"),
                dataObservedAtMs = optPositiveLong("dataObservedAtMs"),
                scoringProfileKey = optCleanString("scoringProfileKey"),
                sourceModifiedAtMs = optPositiveLong("sourceModifiedAtMs"),
                marketObservedAtMs = optPositiveLong("marketObservedAtMs"),
                itemDbModifiedAtMs = optPositiveLong("itemDbModifiedAtMs")
            )
        }
        out
    }.getOrDefault(emptyMap())
}

internal fun encodeLinkedLuaFilesJson(files: List<LinkedLuaFile>): String {
    val arr = JSONArray()
    files.forEach { file ->
        if (file.uriString.isBlank()) return@forEach
        arr.put(
            JSONObject()
                .put("uriString", file.uriString)
                .put("displayName", file.displayName)
                .put("detectedKind", file.detectedKind ?: JSONObject.NULL)
                .put("lastSyncedAtMs", file.lastSyncedAtMs ?: JSONObject.NULL)
                .put("lastError", file.lastError ?: JSONObject.NULL)
                .put("syncNote", file.syncNote ?: JSONObject.NULL)
                .put("lastSyncedSourceModifiedMs", file.lastSyncedSourceModifiedMs ?: JSONObject.NULL)
                .put("lastSyncedContentSha256", file.lastSyncedContentSha256 ?: JSONObject.NULL)
        )
    }
    return arr.toString()
}

internal fun decodeLinkedLuaFilesJson(raw: String?): List<LinkedLuaFile> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val list = ArrayList<LinkedLuaFile>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val uri = obj.optString("uriString").trim().takeIf { it.isNotBlank() && it != "null" } ?: continue
            val display = obj.optString("displayName").trim()
                .takeIf { it.isNotBlank() && it != "null" }
                ?: "SavedVariables.lua"
            val kind = if (obj.isNull("detectedKind")) null
            else obj.optString("detectedKind").trim().takeIf { it.isNotBlank() && it != "null" }
            val syncedAt = if (obj.isNull("lastSyncedAtMs")) null
            else obj.optLong("lastSyncedAtMs", 0L).takeIf { it > 0L }
            val error = if (obj.isNull("lastError")) null
            else obj.optString("lastError").trim().takeIf { it.isNotBlank() && it != "null" }
            val syncNote = if (!obj.has("syncNote") || obj.isNull("syncNote")) null
            else obj.optString("syncNote").trim().takeIf { it.isNotBlank() && it != "null" }
            val sourceMod = if (!obj.has("lastSyncedSourceModifiedMs") || obj.isNull("lastSyncedSourceModifiedMs")) null
            else obj.optLong("lastSyncedSourceModifiedMs", 0L).takeIf { it > 0L }
            val sha = if (!obj.has("lastSyncedContentSha256") || obj.isNull("lastSyncedContentSha256")) null
            else obj.optString("lastSyncedContentSha256").trim().takeIf { it.isNotBlank() && it != "null" }
            list += LinkedLuaFile(
                uriString = uri,
                displayName = display,
                detectedKind = kind,
                lastSyncedAtMs = syncedAt,
                lastError = error,
                syncNote = syncNote,
                lastSyncedSourceModifiedMs = sourceMod,
                lastSyncedContentSha256 = sha
            )
        }
        normalizeLinkedLuaFiles(list)
    }.getOrDefault(emptyList())
}

internal fun encodeSyndicatorSnapshotsJson(map: Map<String, SyndicatorCharacterSnapshot>): String {
    val root = JSONObject()
    map.values.forEach { snap ->
        if (snap.characterId.isBlank()) return@forEach
        fun Map<Int, Int>.toJson(): JSONObject = JSONObject().apply {
            forEach { (id, qty) -> if (id > 0 && qty > 0) put(id.toString(), qty) }
        }
        val snapObj = JSONObject()
            .put("characterId", snap.characterId)
            .put("bags", snap.bagsByItemId.toJson())
            .put("bank", snap.bankByItemId.toJson())
            .put("mail", snap.mailByItemId.toJson())
            .put("moneyCopper", snap.moneyCopper)
            .put("syncedAtMs", snap.syncedAtMs)
        if (snap.observedItemNames.isNotEmpty()) {
            snapObj.put("observedItemNames", JSONArray(snap.observedItemNames))
        }
        root.put(snap.characterId, snapObj)
    }
    return root.toString()
}

internal fun decodeSyndicatorSnapshotsJson(raw: String?): Map<String, SyndicatorCharacterSnapshot> {
    if (raw.isNullOrBlank()) return emptyMap()
    return runCatching {
        val root = JSONObject(raw)
        val out = LinkedHashMap<String, SyndicatorCharacterSnapshot>()
        fun JSONObject?.toIntMap(): Map<Int, Int> {
            if (this == null) return emptyMap()
            val res = LinkedHashMap<Int, Int>()
            keys().forEach { k ->
                val id = k.toIntOrNull()
                val qty = optInt(k, 0)
                if (id != null && id > 0 && qty > 0) res[id] = qty
            }
            return res
        }
        root.keys().forEach { key ->
            val obj = root.optJSONObject(key) ?: return@forEach
            val charId = obj.optString("characterId").ifBlank { key }.takeIf { it.isNotBlank() } ?: return@forEach
            val namesArr = obj.optJSONArray("observedItemNames")
            val observedNames = if (namesArr != null) {
                buildList {
                    for (i in 0 until namesArr.length()) {
                        val name = namesArr.optString(i).trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }.distinct()
            } else {
                emptyList()
            }
            out[charId] = SyndicatorCharacterSnapshot(
                characterId = charId,
                bagsByItemId = obj.optJSONObject("bags").toIntMap(),
                bankByItemId = obj.optJSONObject("bank").toIntMap(),
                mailByItemId = obj.optJSONObject("mail").toIntMap(),
                moneyCopper = obj.optLong("moneyCopper", 0L).coerceAtLeast(0L),
                syncedAtMs = obj.optLong("syncedAtMs", 0L).coerceAtLeast(0L),
                observedItemNames = observedNames
            )
        }
        out
    }.getOrDefault(emptyMap())
}

internal fun encodeJournalatorMilestoneJson(milestone: JournalatorItemMilestone): JSONObject =
    JSONObject()
        .put("itemKey", milestone.itemKey)
        .put("itemId", milestone.itemId ?: JSONObject.NULL)
        .put("itemName", milestone.itemName)
        .put("copperValue", milestone.copperValue)
        .put("unitCount", milestone.unitCount)
        .put("successes", milestone.successes)
        .put("failures", milestone.failures)

internal fun decodeJournalatorMilestoneJson(obj: JSONObject?): JournalatorItemMilestone? {
    if (obj == null) return null
    val itemName = obj.optString("itemName").trim().takeIf { it.isNotEmpty() && it != "null" } ?: return null
    val itemKey = obj.optString("itemKey").trim().ifBlank { itemName }
    val itemId = if (!obj.has("itemId") || obj.isNull("itemId")) {
        null
    } else {
        obj.optInt("itemId", 0).takeIf { it > 0 }
    }
    return JournalatorItemMilestone(
        itemKey = itemKey,
        itemId = itemId,
        itemName = itemName,
        copperValue = obj.optLong("copperValue", 0L).coerceAtLeast(0L),
        unitCount = obj.optLong("unitCount", 0L).coerceAtLeast(0L),
        successes = obj.optLong("successes", 0L).coerceAtLeast(0L),
        failures = obj.optLong("failures", 0L).coerceAtLeast(0L)
    )
}

internal fun encodeJournalatorCharacterStatsJson(entry: JournalatorCharacterStats): JSONObject {
    val bucketsArr = JSONArray()
    entry.realmBuckets.filter { it.isNotBlank() }.distinct().forEach { bucketsArr.put(it) }
    return JSONObject()
        .put("characterKey", entry.characterKey)
        .put("characterName", entry.characterName)
        .put("realm", entry.realm ?: JSONObject.NULL)
        .put("characterGuid", entry.characterGuid ?: JSONObject.NULL)
        .put("wowClass", entry.wowClass?.name ?: JSONObject.NULL)
        .put("totalGrossSoldCopper", entry.totalGrossSoldCopper)
        .put("totalUnitsSold", entry.totalUnitsSold)
        .put("totalSpentCopper", entry.totalSpentCopper)
        .put("totalUnitsBought", entry.totalUnitsBought)
        .put("distinctTrackedItems", entry.distinctTrackedItems)
        .put("realmBuckets", bucketsArr)
        .put("biggestSingleSale", entry.biggestSingleSale?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
        .put("topVolumeStaple", entry.topVolumeStaple?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
        .put("cleanSheetHighlight", entry.cleanSheetHighlight?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
}

internal fun decodeJournalatorCharacterStatsJson(obj: JSONObject?): JournalatorCharacterStats? {
    if (obj == null) return null
    val characterName = obj.optString("characterName").trim()
        .takeIf { it.isNotEmpty() && it != "null" } ?: return null
    val characterKey = obj.optString("characterKey").trim()
        .takeIf { it.isNotEmpty() && it != "null" } ?: characterName
    val realm = obj.optString("realm").trim().takeIf { it.isNotEmpty() && it != "null" }
    val characterGuid = obj.optString("characterGuid").trim().takeIf { it.isNotEmpty() && it != "null" }
    val wowClass = obj.optString("wowClass").trim()
        .takeIf { it.isNotEmpty() && it != "null" }
        ?.let { rawClass -> WowClass.entries.firstOrNull { it.name.equals(rawClass, ignoreCase = true) } }
    val buckets = buildList {
        obj.optJSONArray("realmBuckets")?.let { arr ->
            for (i in 0 until arr.length()) {
                val b = arr.optString(i).trim()
                if (b.isNotEmpty() && b != "null") add(b)
            }
        }
    }.distinct()
    return JournalatorCharacterStats(
        characterKey = characterKey,
        characterName = characterName,
        realm = realm,
        characterGuid = characterGuid,
        wowClass = wowClass,
        totalGrossSoldCopper = obj.optLong("totalGrossSoldCopper", 0L).coerceAtLeast(0L),
        totalUnitsSold = obj.optLong("totalUnitsSold", 0L).coerceAtLeast(0L),
        totalSpentCopper = obj.optLong("totalSpentCopper", 0L).coerceAtLeast(0L),
        totalUnitsBought = obj.optLong("totalUnitsBought", 0L).coerceAtLeast(0L),
        distinctTrackedItems = obj.optInt("distinctTrackedItems", 0).coerceAtLeast(0),
        realmBuckets = buckets,
        biggestSingleSale = decodeJournalatorMilestoneJson(obj.optJSONObject("biggestSingleSale")),
        topVolumeStaple = decodeJournalatorMilestoneJson(obj.optJSONObject("topVolumeStaple")),
        cleanSheetHighlight = decodeJournalatorMilestoneJson(obj.optJSONObject("cleanSheetHighlight"))
    )
}

internal fun encodeJournalatorStatsSnapshotJson(snapshot: JournalatorStatsSnapshot): String {
    val bucketsArr = JSONArray()
    snapshot.realmBuckets.filter { it.isNotBlank() }.distinct().forEach { bucketsArr.put(it) }
    val charsArr = JSONArray()
    snapshot.characterStats.forEach { entry ->
        charsArr.put(encodeJournalatorCharacterStatsJson(entry))
    }
    return JSONObject()
        .put("totalGrossSoldCopper", snapshot.totalGrossSoldCopper)
        .put("totalUnitsSold", snapshot.totalUnitsSold)
        .put("totalSpentCopper", snapshot.totalSpentCopper)
        .put("totalUnitsBought", snapshot.totalUnitsBought)
        .put("distinctTrackedItems", snapshot.distinctTrackedItems)
        .put("realmBuckets", bucketsArr)
        .put("biggestSingleSale", snapshot.biggestSingleSale?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
        .put("topVolumeStaple", snapshot.topVolumeStaple?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
        .put("cleanSheetHighlight", snapshot.cleanSheetHighlight?.let(::encodeJournalatorMilestoneJson) ?: JSONObject.NULL)
        .put("syncedAtMs", snapshot.syncedAtMs)
        .put("characterStats", charsArr)
        .put("unattributedItemCount", snapshot.unattributedItemCount)
        .toString()
}

internal fun decodeJournalatorStatsSnapshotJson(raw: String?): JournalatorStatsSnapshot? {
    if (raw.isNullOrBlank()) return null
    return runCatching {
        val obj = JSONObject(raw)
        val buckets = buildList {
            obj.optJSONArray("realmBuckets")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val b = arr.optString(i).trim()
                    if (b.isNotEmpty() && b != "null") add(b)
                }
            }
        }.distinct()
        val characterStats = buildList {
            obj.optJSONArray("characterStats")?.let { arr ->
                for (i in 0 until arr.length()) {
                    decodeJournalatorCharacterStatsJson(arr.optJSONObject(i))?.let { add(it) }
                }
            }
        }
        JournalatorStatsSnapshot(
            totalGrossSoldCopper = obj.optLong("totalGrossSoldCopper", 0L).coerceAtLeast(0L),
            totalUnitsSold = obj.optLong("totalUnitsSold", 0L).coerceAtLeast(0L),
            totalSpentCopper = obj.optLong("totalSpentCopper", 0L).coerceAtLeast(0L),
            totalUnitsBought = obj.optLong("totalUnitsBought", 0L).coerceAtLeast(0L),
            distinctTrackedItems = obj.optInt("distinctTrackedItems", 0).coerceAtLeast(0),
            realmBuckets = buckets,
            biggestSingleSale = decodeJournalatorMilestoneJson(obj.optJSONObject("biggestSingleSale")),
            topVolumeStaple = decodeJournalatorMilestoneJson(obj.optJSONObject("topVolumeStaple")),
            cleanSheetHighlight = decodeJournalatorMilestoneJson(obj.optJSONObject("cleanSheetHighlight")),
            syncedAtMs = obj.optLong("syncedAtMs", 0L).coerceAtLeast(0L),
            characterStats = characterStats,
            unattributedItemCount = obj.optInt("unattributedItemCount", 0).coerceAtLeast(0)
        )
    }.getOrNull()
}

/** Relink hints carry only a file name, detected kind and last-sync time — never a URI or path. */
internal fun encodeLuaRelinkHintsJson(hints: List<LinkedLuaRelinkHint>): String {
    val arr = JSONArray()
    hints.forEach { hint ->
        if (hint.displayName.isBlank()) return@forEach
        arr.put(
            JSONObject()
                .put("displayName", hint.displayName)
                .put("detectedKind", hint.detectedKind ?: JSONObject.NULL)
                .put("lastSyncedAtMs", hint.lastSyncedAtMs ?: JSONObject.NULL)
        )
    }
    return arr.toString()
}

internal fun decodeLuaRelinkHintsJson(raw: String?): List<LinkedLuaRelinkHint> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching { decodeLuaRelinkHintsArray(JSONArray(raw)) }.getOrDefault(emptyList())
}

internal fun decodeLuaRelinkHintsArray(arr: JSONArray?): List<LinkedLuaRelinkHint> {
    if (arr == null) return emptyList()
    val out = LinkedHashMap<String, LinkedLuaRelinkHint>()
    for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val name = obj.optString("displayName").trim().takeIf { it.isNotBlank() && it != "null" } ?: continue
        val kind = if (obj.isNull("detectedKind")) null
        else obj.optString("detectedKind").trim().takeIf { it.isNotBlank() && it != "null" }
        val synced = if (obj.isNull("lastSyncedAtMs")) null
        else obj.optLong("lastSyncedAtMs", 0L).takeIf { it > 0L }
        out.putIfAbsent(name.lowercase(), LinkedLuaRelinkHint(name, kind, synced))
    }
    return out.values.toList()
}
