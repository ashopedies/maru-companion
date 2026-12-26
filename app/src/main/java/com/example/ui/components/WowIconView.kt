package com.example.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Size
import com.example.domain.BoundedNegativeIconCache
import com.example.domain.EquippedSlotItem
import com.example.domain.RandomSuffixResolver
import com.example.domain.WowIconResolver
import com.example.domain.WowIconUrlProvider
import com.example.domain.WowheadReagentLookupCacheEntry
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Immutable lookup registry of verified item-ID and base-item-name icon identifiers collected from
 * existing local data sources (cached Wowhead Classic tooltip lookups and Armory/equipped metadata).
 * Never triggers per-row network fetches.
 */
@Immutable
data class VerifiedItemIconRegistry(
    val byItemId: Map<Int, String> = emptyMap(),
    val byBaseName: Map<String, String> = emptyMap()
)

fun buildVerifiedItemIconRegistry(
    wowheadLookups: Map<Int, WowheadReagentLookupCacheEntry> = emptyMap(),
    equippedItems: Iterable<EquippedSlotItem> = emptyList()
): VerifiedItemIconRegistry {
    if (wowheadLookups.isEmpty() && !equippedItems.iterator().hasNext()) {
        return VerifiedItemIconRegistry()
    }
    val byId = LinkedHashMap<Int, String>()
    val byBase = LinkedHashMap<String, String>()

    fun record(itemId: Int?, itemName: String?, rawIcon: String?) {
        val canonical = WowIconResolver.normalizeIconName(rawIcon) ?: return
        if (itemId != null && itemId > 0) {
            byId.putIfAbsent(itemId, canonical)
        }
        val cleanName = itemName?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val lower = cleanName.lowercase(Locale.ROOT)
        byBase.putIfAbsent(lower, canonical)
        val baseOnly = RandomSuffixResolver.splitBaseNameAndSuffix(cleanName)?.first?.trim()?.lowercase(Locale.ROOT)
        if (!baseOnly.isNullOrEmpty()) {
            byBase.putIfAbsent(baseOnly, canonical)
        }
    }

    // Priority: Forever-equipped item metadata first, then cached Classic tooltip lookups.
    for (item in equippedItems) {
        record(item.itemId, item.name, item.iconName)
    }
    for ((itemId, entry) in wowheadLookups) {
        record(itemId, entry.itemName, entry.iconName)
    }
    return VerifiedItemIconRegistry(byItemId = byId, byBaseName = byBase)
}

/**
 * Dedicated Coil [ImageLoader] singleton for WoW icons:
 * - Bounded memory cache (8 MB) sized for 56×56 icons.
 * - Bounded disk cache (15 MB) stored strictly in `context.cacheDir/wow_icon_cache` so Android
 *   manages storage pressure automatically and phone-transfer backups never export icon caches.
 * - Negative LRU cache recording HTTP 404/410 URLs so missing or custom Forever icons are not
 *   re-requested repeatedly on every scroll pass.
 */
object WowIconImageLoader {
    internal const val DISK_CACHE_DIR_NAME = "wow_icon_cache"
    internal const val MAX_MEMORY_CACHE_BYTES = 8 * 1024 * 1024 // 8 MB
    internal const val MAX_DISK_CACHE_BYTES = 15L * 1024L * 1024L // 15 MB

    val negativeCache = BoundedNegativeIconCache(maxEntries = 256)

    @Volatile
    private var instance: ImageLoader? = null

    @Volatile
    private var instanceCacheDirPath: String? = null

    private val okHttpClient: OkHttpClient by lazy {
        val negativeCacheInterceptor = Interceptor { chain ->
            val request = chain.request()
            val urlKey = request.url.toString()
            if (negativeCache.isKnownMissing(urlKey)) {
                return@Interceptor Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(404)
                    .message("Cached Missing WoW Icon")
                    .body("".toResponseBody(null))
                    .build()
            }
            val response = chain.proceed(request)
            if (response.code == 404 || response.code == 410) {
                negativeCache.markMissing(urlKey)
            }
            response
        }
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .addInterceptor(negativeCacheInterceptor)
            .build()
    }

    fun get(context: Context): ImageLoader {
        val appContext = context.applicationContext
        val cacheDirPath = appContext.cacheDir?.absolutePath
        val existing = instance
        if (existing != null && instanceCacheDirPath == cacheDirPath) return existing
        return synchronized(this) {
            val current = instance
            if (current != null && instanceCacheDirPath == cacheDirPath) {
                current
            } else {
                current?.shutdown()
                buildImageLoader(appContext).also {
                    instance = it
                    instanceCacheDirPath = cacheDirPath
                }
            }
        }
    }

    private fun buildImageLoader(appContext: Context): ImageLoader {
        return ImageLoader.Builder(appContext)
            .okHttpClient(okHttpClient)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizeBytes(MAX_MEMORY_CACHE_BYTES)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, DISK_CACHE_DIR_NAME))
                    .maxSizeBytes(MAX_DISK_CACHE_BYTES)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }
}

val LocalVerifiedItemIcons = staticCompositionLocalOf { VerifiedItemIconRegistry() }
val LocalWowIconOfflineMode = compositionLocalOf { false }
val LocalWowIconUrlProvider = staticCompositionLocalOf<WowIconUrlProvider> { WowIconResolver.defaultUrlProvider }
val LocalWowIconImageLoader = staticCompositionLocalOf<ImageLoader?> { null }

internal fun isNetworkAvailableForIcons(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)

/**
 * Reusable World of Warcraft game-icon frame for Maru's warm dark-fantasy UI.
 *
 * - Renders the real WoW icon when cached or successfully fetched from the active [WowIconUrlProvider].
 * - Immediately displays [fallback] while loading, when offline & uncached, when [iconName] is
 *   missing/invalid, or when the remote icon returns 404 (zero broken placeholders or layout jumps).
 * - Preserves aspect ratio (`ContentScale.Crop` inside a subtle rounded frame with restrained border).
 * - TalkBack-safe: keep [contentDescription] `null` whenever an adjacent text label already names
 *   the class, profession, dungeon, or item.
 */
@Composable
fun WowIconBadge(
    iconName: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    borderColor: Color? = Color(0x52D6A259),
    borderWidth: Dp = 1.dp,
    backgroundColor: Color = Color(0xFF1A1410),
    contentDescription: String? = null,
    colorFilter: ColorFilter? = null,
    iconAlpha: Float = 1f,
    iconTestTag: String? = null,
    fallback: @Composable () -> Unit
) {
    val context = LocalContext.current
    val provider = LocalWowIconUrlProvider.current
    val explicitOffline = LocalWowIconOfflineMode.current
    val customLoader = LocalWowIconImageLoader.current

    val canonicalName = remember(iconName) { WowIconResolver.normalizeIconName(iconName) }
    val remoteUrl = remember(canonicalName, provider) {
        canonicalName?.let { provider.buildIconUrl(it) }
    }
    val isKnownMissing = remoteUrl != null && WowIconImageLoader.negativeCache.isKnownMissing(remoteUrl)
    val shape = RoundedCornerShape(cornerRadius)

    val frameModifier = modifier
        .size(size)
        .clip(shape)
        .background(backgroundColor)
        .then(
            if (borderColor != null && borderWidth > 0.dp) {
                Modifier.border(borderWidth, borderColor, shape)
            } else {
                Modifier
            }
        )

    if (remoteUrl == null || isKnownMissing) {
        Box(
            modifier = frameModifier,
            contentAlignment = Alignment.Center
        ) {
            fallback()
        }
        return
    }

    val offline = explicitOffline || !isNetworkAvailableForIcons(context)
    val appContext = remember(context) { context.applicationContext }
    val imageLoader = remember(appContext, customLoader) {
        customLoader ?: WowIconImageLoader.get(appContext)
    }
    // Use applicationContext so Coil resolves GlobalLifecycle rather than the host Activity's
    // LifecycleRegistry: AsyncImagePainter already cancels requests in onForgotten(), and this
    // avoids Activity retention plus off-main-thread removeObserver crashes when tests install
    // UnconfinedTestDispatcher as Dispatchers.Main.
    val request = remember(appContext, remoteUrl, offline) {
        ImageRequest.Builder(appContext)
            .data(remoteUrl)
            .size(Size(112, 112))
            .memoryCacheKey("wow_icon_$canonicalName")
            .diskCacheKey("wow_icon_$canonicalName")
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(if (offline) CachePolicy.READ_ONLY else CachePolicy.ENABLED)
            .networkCachePolicy(if (offline) CachePolicy.DISABLED else CachePolicy.ENABLED)
            .build()
    }
    val painter = rememberAsyncImagePainter(
        model = request,
        imageLoader = imageLoader
    )

    Box(
        modifier = frameModifier,
        contentAlignment = Alignment.Center
    ) {
        if (painter.state is AsyncImagePainter.State.Success) {
            Image(
                painter = painter,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(iconAlpha)
                    .then(if (iconTestTag != null) Modifier.testTag(iconTestTag) else Modifier)
            )
        } else {
            fallback()
        }
    }
}
