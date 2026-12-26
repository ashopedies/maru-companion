package com.example.domain

import android.content.res.AssetManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Compact, versioned local metadata index mapping World of Warcraft Classic / Forever item IDs
 * to canonical verified icon filenames (e.g., `9144 -> "inv_potion_34"`).
 *
 * Design properties:
 * - Zero bundled image files: stores only an indexed text table (`assets/wow_classic_item_icons.tsv`,
 *   ~94 KB compressed in the APK) derived from MIT-licensed open-source item metadata.
 * - Keeps metadata lookup strictly decoupled from image delivery ([WowIconUrlProvider]).
 * - Loaded once on a background dispatcher (or lazily on demand) with zero per-row network calls.
 * - Every loaded icon filename is validated through [WowIconResolver.normalizeIconName].
 */
object WowItemIconCatalog {

    const val ASSET_PATH: String = "wow_classic_item_icons.tsv"

    private val lock = Any()

    @Volatile
    private var loadedIconsByItemId: Map<Int, String> = emptyMap()

    @Volatile
    private var loadedMetadataVersion: Int = 0

    @Volatile
    private var loaded: Boolean = false

    private val _catalogVersionFlow = MutableStateFlow(0)
    val catalogVersionFlow: StateFlow<Int> = _catalogVersionFlow.asStateFlow()

    val isLoaded: Boolean
        get() = loaded

    val metadataVersion: Int
        get() = loadedMetadataVersion

    val entryCount: Int
        get() = loadedIconsByItemId.size

    fun iconsByItemId(): Map<Int, String> = loadedIconsByItemId

    fun iconForItemId(itemId: Int): String? {
        if (itemId <= 0) return null
        return loadedIconsByItemId[itemId]
    }

    /**
     * Ensures the bundled `wow_classic_item_icons.tsv` metadata asset is parsed into memory.
     * Safe to call repeatedly from `Dispatchers.IO` or tests; subsequent calls are O(1) no-ops.
     */
    fun ensureLoaded(assets: AssetManager): Boolean {
        if (loaded) return loadedIconsByItemId.isNotEmpty()
        synchronized(lock) {
            if (loaded) return loadedIconsByItemId.isNotEmpty()
            val parsed = runCatching {
                assets.open(ASSET_PATH).use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        parseIndexedAsset(reader)
                    }
                }
            }.getOrNull()
            if (parsed != null && parsed.items.isNotEmpty()) {
                loadedIconsByItemId = parsed.items
                loadedMetadataVersion = parsed.version
                loaded = true
                _catalogVersionFlow.value = _catalogVersionFlow.value + 1
                return true
            }
            return false
        }
    }

    internal data class ParsedCatalog(
        val version: Int,
        val uniqueIconCount: Int,
        val items: Map<Int, String>
    )

    internal fun parseIndexedAsset(reader: BufferedReader): ParsedCatalog {
        var version = 1
        var section = ""
        val iconTable = ArrayList<String>(2600)
        val byItemId = HashMap<Int, String>(22_000)

        reader.forEachLine { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEachLine
            if (line.startsWith("#")) {
                if (line.startsWith("# version=")) {
                    line.removePrefix("# version=").trim().toIntOrNull()?.let { version = it }
                }
                return@forEachLine
            }
            when (line) {
                "[ICONS]" -> {
                    section = "ICONS"
                    return@forEachLine
                }
                "[ITEMS]" -> {
                    section = "ITEMS"
                    return@forEachLine
                }
            }
            when (section) {
                "ICONS" -> {
                    // Preserve positional indices even if a malformed line were ever encountered.
                    val normalized = WowIconResolver.normalizeIconName(line).orEmpty()
                    iconTable.add(normalized)
                }
                "ITEMS" -> {
                    val tabIdx = line.indexOf('\t')
                    if (tabIdx <= 0 || tabIdx >= line.lastIndex) return@forEachLine
                    val itemId = line.substring(0, tabIdx).toIntOrNull() ?: return@forEachLine
                    if (itemId <= 0) return@forEachLine
                    val second = line.substring(tabIdx + 1)
                    val iconName = second.toIntOrNull()?.let { idx ->
                        iconTable.getOrNull(idx)?.takeIf { it.isNotEmpty() }
                    } ?: WowIconResolver.normalizeIconName(second)
                    if (!iconName.isNullOrEmpty()) {
                        byItemId[itemId] = iconName
                    }
                }
            }
        }
        return ParsedCatalog(
            version = version,
            uniqueIconCount = iconTable.count { it.isNotEmpty() },
            items = byItemId
        )
    }

    /**
     * Test-only helper to clear the in-memory cache between isolated unit tests.
     */
    internal fun resetForTesting() {
        synchronized(lock) {
            loadedIconsByItemId = emptyMap()
            loadedMetadataVersion = 0
            loaded = false
            _catalogVersionFlow.value = _catalogVersionFlow.value + 1
        }
    }
}
