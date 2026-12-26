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
     * Queries `https://nether.wowhead.com/forever/tooltip/item/<itemId>` on [Dispatchers.IO],
     * falling back once to `/classic/tooltip/item/<itemId>` on HTTP 404 so both WoW: Forever
     * custom items and legacy Classic items resolve cleanly.
     * Returns a [WowheadReagentLookupCacheEntry] (with an empty [WowheadReagentLookupCacheEntry.recipes]
     * list for negative caching when the item has no crafting links or returns 404).
     * Returns `null` only on transient I/O errors so offline scans can retry later.
     */
    suspend fun fetchTooltip(itemId: Int): WowheadReagentLookupCacheEntry? {
        if (itemId <= 0) return null
        return withContext(Dispatchers.IO) {
            val primary = executeTooltipRequest(
                url = "https://nether.wowhead.com/forever/tooltip/item/$itemId",
                itemId = itemId
            )
            when (primary) {
                is TooltipFetchResult.Found -> primary.entry
                TooltipFetchResult.NotFound -> {
                    when (
                        val fallback = executeTooltipRequest(
                            url = "https://nether.wowhead.com/classic/tooltip/item/$itemId",
                            itemId = itemId
                        )
                    ) {
                        is TooltipFetchResult.Found -> fallback.entry
                        TooltipFetchResult.NotFound -> WowheadReagentLookupCacheEntry(
                            itemId = itemId,
                            itemName = null,
                            recipes = emptyList(),
                            checkedAtEpochMs = clockMillis()
                        )
                        TooltipFetchResult.TransientFailure -> null
                    }
                }
                TooltipFetchResult.TransientFailure -> null
            }
        }
    }

    private fun executeTooltipRequest(url: String, itemId: Int): TooltipFetchResult {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MaruWowForever/1.0")
            .get()
            .build()
        return try {
            httpClient.newCall(request).execute().use { response ->
                val nowMs = clockMillis()
                if (response.code == 404) {
                    return TooltipFetchResult.NotFound
                }
                if (!response.isSuccessful) return TooltipFetchResult.TransientFailure
                val body = response.body?.string()?.takeIf { it.isNotBlank() }
                    ?: return TooltipFetchResult.Found(
                        WowheadReagentLookupCacheEntry(
                            itemId = itemId,
                            itemName = null,
                            recipes = emptyList(),
                            checkedAtEpochMs = nowMs
                        )
                    )
                val parsed = parseTooltipResponse(itemId = itemId, jsonBody = body, nowMs = nowMs)
                    ?: return TooltipFetchResult.TransientFailure
                TooltipFetchResult.Found(parsed)
            }
        } catch (_: IOException) {
            TooltipFetchResult.TransientFailure
        } catch (_: Exception) {
            TooltipFetchResult.TransientFailure
        }
    }

    private sealed interface TooltipFetchResult {
        data class Found(val entry: WowheadReagentLookupCacheEntry) : TooltipFetchResult
        data object NotFound : TooltipFetchResult
        data object TransientFailure : TooltipFetchResult
    }

    companion object {
        private val itemLinkRegex = Regex(
            """<a\s+[^>]*href=["'][^"']*/(?:(?:classic|forever)/)?item=(\d+)[^"']*["'][^>]*>([^<]+)</a>""",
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
