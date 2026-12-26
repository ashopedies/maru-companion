package com.example.data

import com.example.domain.WowIconResolver
import com.example.domain.WowheadReagentLookupCacheEntry
import com.example.domain.WowheadReagentRecipeRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class WowheadReagentLookupClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val clockMillis: () -> Long = System::currentTimeMillis
) {
    /**
     * Queries `https://nether.wowhead.com/classic/tooltip/item/<itemId>` on [Dispatchers.IO].
     * Returns a [WowheadReagentLookupCacheEntry] (with an empty [WowheadReagentLookupCacheEntry.recipes]
     * list for negative caching when the item has no crafting links or returns 404).
     * Returns `null` only on transient I/O errors so offline scans can retry later.
     */
    suspend fun fetchTooltip(itemId: Int): WowheadReagentLookupCacheEntry? {
        if (itemId <= 0) return null
        return withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url("https://nether.wowhead.com/classic/tooltip/item/$itemId")
                .header("User-Agent", "MaruWowForever/1.0")
                .get()
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    val nowMs = clockMillis()
                    if (response.code == 404) {
                        return@withContext WowheadReagentLookupCacheEntry(
                            itemId = itemId,
                            itemName = null,
                            recipes = emptyList(),
                            checkedAtEpochMs = nowMs
                        )
                    }
                    if (!response.isSuccessful) return@withContext null
                    val body = response.body?.string()?.takeIf { it.isNotBlank() }
                        ?: return@withContext WowheadReagentLookupCacheEntry(
                            itemId = itemId,
                            itemName = null,
                            recipes = emptyList(),
                            checkedAtEpochMs = nowMs
                        )
                    parseTooltipResponse(itemId = itemId, jsonBody = body, nowMs = nowMs)
                }
            } catch (_: IOException) {
                null
            } catch (_: Exception) {
                null
            }
        }
    }

    companion object {
        private val itemLinkRegex = Regex(
            """<a\s+[^>]*href=["'][^"']*/(?:classic/)?item=(\d+)[^"']*["'][^>]*>([^<]+)</a>""",
            RegexOption.IGNORE_CASE
        )

        fun parseTooltipResponse(
            itemId: Int,
            jsonBody: String,
            nowMs: Long = System.currentTimeMillis()
        ): WowheadReagentLookupCacheEntry? {
            if (itemId <= 0 || jsonBody.isBlank()) return null
            val obj = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return null
            val itemName = obj.optString("name").trim().takeIf { it.isNotBlank() }
            val iconName = WowIconResolver.normalizeIconName(obj.optString("icon"))
            val tooltip = obj.optString("tooltip")

            val searchRegion = when {
                tooltip.contains("Reagent for", ignoreCase = true) -> {
                    val idx = tooltip.indexOf("Reagent for", ignoreCase = true)
                    tooltip.substring(idx)
                }
                tooltip.contains("Creates", ignoreCase = true) || tooltip.contains("Create ", ignoreCase = true) -> tooltip
                else -> ""
            }

            val refs = if (searchRegion.isNotEmpty()) {
                itemLinkRegex.findAll(searchRegion)
                    .mapNotNull { match ->
                        val craftedId = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                        val craftedName = decodeBasicHtml(match.groupValues[2].trim())
                        if (craftedId > 0 && craftedId != itemId && craftedName.isNotBlank()) {
                            WowheadReagentRecipeRef(craftedItemId = craftedId, craftedName = craftedName)
                        } else {
                            null
                        }
                    }
                    .distinctBy { it.craftedItemId }
                    .toList()
            } else {
                emptyList()
            }

            return WowheadReagentLookupCacheEntry(
                itemId = itemId,
                itemName = itemName,
                iconName = iconName,
                recipes = refs,
                checkedAtEpochMs = nowMs
            )
        }

        private fun decodeBasicHtml(text: String): String = text
            .replace("&amp;", "&")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
