package com.example.domain

import com.example.data.HearthKeepsakeKind
import java.util.Locale

/**
 * Semantic category of a World of Warcraft icon request so callers and tests can inspect
 * why an icon was resolved without coupling to UI drawables or network loaders.
 */
enum class WowIconCategory {
    CLASS,
    SPEC,
    PROFESSION,
    ATTUNE_CHAIN,
    ATTUNE_STEP,
    ITEM,
    KEEPSAKE_FALLBACK
}

/**
 * Resolution priority order enforced across Maru:
 * 1. [LocalDrawable] — existing hand-painted or local Maru artwork always takes priority.
 * 2. [VerifiedForeverIcon] — verified WoW: Forever-specific icon metadata (e.g., Attune Forever `ICON` or Armory/catalog metadata).
 * 3. [VerifiedClassicIcon] — verified compatible original WoW Classic (1.12 / Forever) icon identifier.
 * 4. [LocalFallback] — existing offline local vector/drawable fallback.
 */
sealed interface WowIconSource {
    data class LocalDrawable(val drawableName: String) : WowIconSource
    data class VerifiedForeverIcon(val iconName: String, val category: WowIconCategory) : WowIconSource
    data class VerifiedClassicIcon(val iconName: String, val category: WowIconCategory) : WowIconSource
    data object LocalFallback : WowIconSource
}

/**
 * Normalized icon resolution output produced by [WowIconResolver].
 */
data class WowIconReference(
    val source: WowIconSource,
    val canonicalIconName: String? = null,
    val isRemoteFetchEligible: Boolean = false
)

/**
 * Replaceable remote icon URL provider abstraction.
 * Keeps external icon delivery decoupled from domain resolution and UI composables.
 */
interface WowIconUrlProvider {
    val providerId: String
    fun buildIconUrl(canonicalIconName: String): String?
}

/**
 * Default provider targeting Blizzard's official public World of Warcraft render CDN
 * (`render.worldofwarcraft.com`, already used by Maru's Armory character avatar loading).
 * Requires no API credentials or backend proxy and serves 56×56 JPEG game icons (~2–4 KB each).
 */
class BlizzardRenderIconUrlProvider(
    region: String = "eu",
    private val sizePx: Int = 56
) : WowIconUrlProvider {
    private val normalizedRegion: String = region.trim().lowercase(Locale.ROOT)
        .takeIf { it in SUPPORTED_REGIONS } ?: "eu"

    override val providerId: String = "blizzard-render-$normalizedRegion-$sizePx"

    override fun buildIconUrl(canonicalIconName: String): String? {
        val safe = WowIconResolver.normalizeIconName(canonicalIconName) ?: return null
        val safeSize = sizePx.takeIf { it in SUPPORTED_SIZES } ?: 56
        val fileDataId = WowIconResolver.extractBlizzardFileDataId(safe)
        if (fileDataId != null) {
            return "https://render.worldofwarcraft.com/forever-$normalizedRegion/icons/$safeSize/$fileDataId.jpg"
        }
        return "https://render.worldofwarcraft.com/$normalizedRegion/icons/$safeSize/$safe.jpg"
    }

    companion object {
        private val SUPPORTED_REGIONS = setOf("eu", "us", "kr", "tw")
        private val SUPPORTED_SIZES = setOf(18, 36, 56)
    }
}

/**
 * Optional replaceable alternative provider for Wowhead's static icon mirror.
 * Kept available for swap-in or testing, while Blizzard's official render CDN remains the default.
 */
class WowheadZamimgIconUrlProvider(
    sizeSegment: String = "large"
) : WowIconUrlProvider {
    private val normalizedSize: String = sizeSegment.trim().lowercase(Locale.ROOT)
        .takeIf { it in SUPPORTED_SIZES } ?: "large"

    override val providerId: String = "wowhead-zamimg-$normalizedSize"

    override fun buildIconUrl(canonicalIconName: String): String? {
        val safe = WowIconResolver.normalizeIconName(canonicalIconName) ?: return null
        if (WowIconResolver.extractBlizzardFileDataId(safe) != null) return null
        return "https://wow.zamimg.com/images/wow/icons/$normalizedSize/$safe.jpg"
    }

    companion object {
        private val SUPPORTED_SIZES = setOf("tiny", "small", "medium", "large")
    }
}

/**
 * Thread-safe bounded LRU negative cache for missing/permanently failing icon keys or URLs
 * (for example HTTP 404/410 from a remote icon provider) so scrolling lists do not repeatedly
 * request nonexistent custom or removed icons.
 */
class BoundedNegativeIconCache(
    private val maxEntries: Int = 256
) {
    private val lock = Any()
    private val entries = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > maxEntries.coerceAtLeast(1)
        }
    }

    fun markMissing(key: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = key.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return
        synchronized(lock) {
            entries[clean] = nowMs
        }
    }

    fun isKnownMissing(key: String): Boolean {
        val clean = key.trim().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return false
        synchronized(lock) {
            // Use get() rather than containsKey() so LinkedHashMap(accessOrder = true) updates LRU order.
            return entries[clean] != null
        }
    }

    fun size(): Int = synchronized(lock) { entries.size }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
    }
}

/**
 * Centralized World of Warcraft icon normalization and deterministic mapping layer for Maru.
 *
 * Design invariants:
 * - Pure domain logic: zero network calls, zero Android UI dependencies.
 * - Never treats numeric item IDs, display IDs, or FileDataIDs as icon filenames.
 * - Always respects resolution priority: local Maru art > verified Forever icon > verified Classic icon > local fallback.
 * - Never invents unverified item-to-icon mappings; unmapped items cleanly return [WowIconSource.LocalFallback].
 */
object WowIconResolver {

    val defaultUrlProvider: WowIconUrlProvider = BlizzardRenderIconUrlProvider(region = "eu", sizePx = 56)

    private val SAFE_ICON_NAME_REGEX = Regex("^[a-z][a-z0-9_-]{1,79}$")
    private val KNOWN_EXTENSIONS = listOf(".blp", ".tga", ".jpg", ".jpeg", ".png", ".webp")
    private val NUMERIC_ONLY_REGEX = Regex("^[0-9]+$")

    /**
     * Normalizes a raw WoW icon path or identifier such as:
     * - `Interface\Icons\INV_Misc_Bag_08` -> `inv_misc_bag_08`
     * - `interface/icons/Spell_Nature_HealingTouch.blp` -> `spell_nature_healingtouch`
     * - `INV_Trinket_Naxxramas06.JPG` -> `inv_trinket_naxxramas06`
     *
     * Rejects blank strings, URLs, path traversal (`..`), spaces, numeric IDs (item IDs,
     * display IDs, or FileDataIDs), and invalid characters so callers never build unsafe URLs
     * or confuse numeric IDs with icon names.
     */
    fun normalizeIconName(raw: String?): String? {
        val trimmed = raw?.trim()?.trim('"', '\'') ?: return null
        if (trimmed.isEmpty()) return null
        val lowerRaw = trimmed.lowercase(Locale.ROOT)
        if (lowerRaw.contains("://") || lowerRaw.contains("..") || lowerRaw.contains('?') || lowerRaw.contains('#')) {
            return null
        }
        val unified = trimmed.replace('\\', '/')
        val segments = unified.split('/')
        if (segments.any { it == ".." }) return null
        val lastSegment = segments.lastOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (lastSegment.any { it.isWhitespace() }) return null

        var candidate = lastSegment.lowercase(Locale.ROOT)
        for (ext in KNOWN_EXTENSIONS) {
            if (candidate.endsWith(ext)) {
                candidate = candidate.removeSuffix(ext)
                break
            }
        }
        if (candidate.isEmpty()) return null
        if (NUMERIC_ONLY_REGEX.matches(candidate)) return null
        if (!SAFE_ICON_NAME_REGEX.matches(candidate)) return null
        return candidate
    }

    private val BLIZZARD_RENDER_FDID_URL_REGEX = Regex(
        """^https://render\.worldofwarcraft\.com/(?:forever-)?(?:eu|us|kr|tw)/icons/(?:18|36|56)/([0-9]{4,9})\.(?:jpg|jpeg|png|webp)(?:\?.*)?$""",
        RegexOption.IGNORE_CASE
    )
    private val FDID_TOKEN_REGEX = Regex("""^fdid_([0-9]{4,9})$""")

    /**
     * Extracts a canonical icon token from a Blizzard Armory icon asset URL or filename.
     * - Standard string icon filenames (`.../inv_helmet_09.jpg`) normalize to `"inv_helmet_09"`.
     * - Verified Blizzard Forever render FileDataID URLs
     *   (`https://render.worldofwarcraft.com/forever-eu/icons/56/133769.jpg`) are encoded as an
     *   explicitly namespaced token (`"fdid_133769"`), preserving [normalizeIconName]'s guarantee
     *   that raw numeric item IDs or display IDs are never mistaken for icon filenames.
     */
    fun parseBlizzardRenderAssetIconToken(rawUrlOrFile: String?): String? {
        val trimmed = rawUrlOrFile?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val fileSegment = trimmed.substringAfterLast('/').substringBefore('?')
        normalizeIconName(fileSegment)?.let { return it }
        val match = BLIZZARD_RENDER_FDID_URL_REGEX.matchEntire(trimmed) ?: return null
        val digits = match.groupValues[1]
        return "fdid_$digits"
    }

    internal fun extractBlizzardFileDataId(canonicalIconName: String): String? =
        FDID_TOKEN_REGEX.matchEntire(canonicalIconName)?.groupValues?.getOrNull(1)

    /**
     * Builds a safe remote icon URL for [rawOrCanonicalIcon] via [provider], returning `null`
     * if the icon identifier is missing or invalid.
     */
    fun buildRemoteUrl(
        rawOrCanonicalIcon: String?,
        provider: WowIconUrlProvider = defaultUrlProvider
    ): String? {
        val normalized = normalizeIconName(rawOrCanonicalIcon) ?: return null
        return provider.buildIconUrl(normalized)
    }

    /**
     * Applies Maru's strict resolution priority:
     * 1. Existing local Maru drawable artwork ([localDrawableName])
     * 2. Verified Forever-specific icon identifier ([foreverIconRaw])
     * 3. Verified Classic 1.12 compatible icon identifier ([classicFallbackIconRaw])
     * 4. Local fallback ([WowIconSource.LocalFallback])
     */
    fun resolveWithPriority(
        localDrawableName: String? = null,
        foreverIconRaw: String? = null,
        classicFallbackIconRaw: String? = null,
        category: WowIconCategory
    ): WowIconReference {
        val local = localDrawableName?.trim()?.takeIf { it.isNotEmpty() }
        if (local != null) {
            return WowIconReference(
                source = WowIconSource.LocalDrawable(local),
                canonicalIconName = null,
                isRemoteFetchEligible = false
            )
        }
        val forever = normalizeIconName(foreverIconRaw)
        if (forever != null) {
            return WowIconReference(
                source = WowIconSource.VerifiedForeverIcon(forever, category),
                canonicalIconName = forever,
                isRemoteFetchEligible = true
            )
        }
        val classic = normalizeIconName(classicFallbackIconRaw)
        if (classic != null) {
            return WowIconReference(
                source = WowIconSource.VerifiedClassicIcon(classic, category),
                canonicalIconName = classic,
                isRemoteFetchEligible = true
            )
        }
        return WowIconReference(
            source = WowIconSource.LocalFallback,
            canonicalIconName = null,
            isRemoteFetchEligible = false
        )
    }

    /**
     * Verified original WoW Classic / Forever class crest icons for all 9 playable classes.
     */
    fun resolveClassIcon(wowClass: WowClass): WowIconReference {
        val iconName = CLASS_ICON_BY_CLASS[wowClass]
        return resolveWithPriority(
            classicFallbackIconRaw = iconName,
            category = WowIconCategory.CLASS
        )
    }

    fun classIconName(wowClass: WowClass): String = CLASS_ICON_BY_CLASS.getValue(wowClass)

    /**
     * Verified original WoW Classic 1.12 specialization icons for all 27 playable talent trees.
     * Returns `null` when [specName] is blank or unrecognized so callers can cleanly fall back
     * to [resolveClassIcon] without guessing.
     */
    fun resolveSpecIcon(wowClass: WowClass, specName: String?): WowIconReference? {
        val normalizedSpec = normalizeSpecKey(specName) ?: return null
        val iconName = SPEC_ICON_BY_CLASS_AND_KEY[wowClass]?.get(normalizedSpec) ?: return null
        return resolveWithPriority(
            classicFallbackIconRaw = iconName,
            category = WowIconCategory.SPEC
        )
    }

    fun specIconName(wowClass: WowClass, specName: String?): String? =
        resolveSpecIcon(wowClass, specName)?.canonicalIconName

    /**
     * Verified original WoW Classic / Forever profession icons for all 12 primary and secondary
     * professions (English and German names normalized through [professionKey]).
     */
    fun resolveProfessionIcon(professionName: String?): WowIconReference? {
        val raw = professionName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val key = professionKey(raw)
        val iconName = PROFESSION_ICON_BY_KEY[key] ?: return null
        return resolveWithPriority(
            classicFallbackIconRaw = iconName,
            category = WowIconCategory.PROFESSION
        )
    }

    fun professionIconName(professionName: String?): String? =
        resolveProfessionIcon(professionName)?.canonicalIconName

    /**
     * Resolves an Attune Forever chain or step `ICON` path from `AttuneData.lua`.
     * Never fails or throws on missing/custom/invalid values; falls back cleanly to [WowIconSource.LocalFallback].
     */
    fun resolveAttuneIcon(rawIcon: String?, isChain: Boolean): WowIconReference =
        resolveWithPriority(
            foreverIconRaw = rawIcon,
            category = if (isChain) WowIconCategory.ATTUNE_CHAIN else WowIconCategory.ATTUNE_STEP
        )

    /**
     * Resolves an equipment, consumable, or material item icon strictly from verified sources:
     * 1. Explicit Forever item icon metadata ([explicitIconRaw]), if present (e.g., Armory/catalog).
     * 2. Verified icon keyed by exact [itemId] (e.g., cached Wowhead Classic tooltip response or catalog).
     * 3. Random-suffix base-item inheritance: strips verified Classic suffixes (`"of the Owl"`,
     *    `"of Healing"`, etc.) via [RandomSuffixResolver.splitBaseNameAndSuffix] and checks
     *    [verifiedIconsByBaseName] for the base item's verified icon (or exact lowercase item name).
     * 4. [WowIconSource.LocalFallback] (existing local category/slot icon in `HearthItemIcon`).
     *
     * Never changes item identity, stats, pricing, or scoring.
     */
    fun resolveItemIcon(
        itemId: Int? = null,
        itemName: String? = null,
        explicitIconRaw: String? = null,
        verifiedIconsByItemId: Map<Int, String> = emptyMap(),
        verifiedIconsByBaseName: Map<String, String> = emptyMap()
    ): WowIconReference {
        val explicit = normalizeIconName(explicitIconRaw)
        if (explicit != null) {
            return WowIconReference(
                source = WowIconSource.VerifiedForeverIcon(explicit, WowIconCategory.ITEM),
                canonicalIconName = explicit,
                isRemoteFetchEligible = true
            )
        }
        val byId = itemId?.takeIf { it > 0 }?.let { verifiedIconsByItemId[it] }?.let(::normalizeIconName)
        if (byId != null) {
            return WowIconReference(
                source = WowIconSource.VerifiedClassicIcon(byId, WowIconCategory.ITEM),
                canonicalIconName = byId,
                isRemoteFetchEligible = true
            )
        }
        val cleanName = itemName?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName != null && verifiedIconsByBaseName.isNotEmpty()) {
            val exact = verifiedIconsByBaseName[cleanName.lowercase(Locale.ROOT)]?.let(::normalizeIconName)
            if (exact != null) {
                return WowIconReference(
                    source = WowIconSource.VerifiedClassicIcon(exact, WowIconCategory.ITEM),
                    canonicalIconName = exact,
                    isRemoteFetchEligible = true
                )
            }
            val split = RandomSuffixResolver.splitBaseNameAndSuffix(cleanName)
            val baseKey = split?.first?.trim()?.lowercase(Locale.ROOT)
            val inherited = baseKey?.let { verifiedIconsByBaseName[it] }?.let(::normalizeIconName)
            if (inherited != null) {
                return WowIconReference(
                    source = WowIconSource.VerifiedClassicIcon(inherited, WowIconCategory.ITEM),
                    canonicalIconName = inherited,
                    isRemoteFetchEligible = true
                )
            }
        }
        return WowIconReference(
            source = WowIconSource.LocalFallback,
            canonicalIconName = null,
            isRemoteFetchEligible = false
        )
    }

    /**
     * Curated, verified Classic 1.12 icon names used ONLY as a Sketchbook fallback tier AFTER
     * custom hand-painted WebP keepsakes (`keepsake_thumb_<id>.webp` / `keepsake_<id>.webp`)
     * and reused painted room overlays (`overlay_keepsake_*.webp`).
     *
     * Every mapped icon is a thematic Classic profession, travel, parchment, or coin emblem—never
     * a specific raid drop or misleading acquired item.
     */
    fun keepsakeFallbackIconName(kind: HearthKeepsakeKind): String = KEEPSAKE_FALLBACK_ICONS.getValue(kind)

    fun resolveKeepsakeIcon(
        kind: HearthKeepsakeKind,
        hasLocalPaintedArtwork: Boolean,
        localDrawableName: String? = null
    ): WowIconReference = resolveWithPriority(
        localDrawableName = if (hasLocalPaintedArtwork) {
            localDrawableName ?: "keepsake_thumb_${kind.spriteDrawableName.removePrefix("keepsake_")}"
        } else {
            null
        },
        classicFallbackIconRaw = keepsakeFallbackIconName(kind),
        category = WowIconCategory.KEEPSAKE_FALLBACK
    )

    private fun normalizeSpecKey(raw: String?): String? {
        val clean = raw?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
        return when (clean) {
            // Arms / Fury / Protection (Warrior)
            "waffen", "arms" -> "arms"
            "furor", "fury" -> "fury"
            "schutz", "protection", "prot" -> "protection"
            // Mage
            "arkan", "arcane" -> "arcane"
            "feuer", "fire" -> "fire"
            "frost" -> "frost"
            // Rogue
            "meucheln", "assassination", "assasin" -> "assassination"
            "kampf", "combat" -> "combat"
            "täuschung", "tauschung", "subtlety", "sub" -> "subtlety"
            // Priest
            "disziplin", "discipline", "disc" -> "discipline"
            "heilig", "holy" -> "holy"
            "schatten", "shadow" -> "shadow"
            // Hunter
            "tierherrschaft", "beast mastery", "bm" -> "beast mastery"
            "treffsicherheit", "marksmanship", "mm" -> "marksmanship"
            "überleben", "uberleben", "survival", "surv" -> "survival"
            // Warlock
            "gebrechen", "affliction", "affli" -> "affliction"
            "dämonologie", "damonologie", "demonology", "demo" -> "demonology"
            "zerstörung", "zerstorung", "destruction", "destro" -> "destruction"
            // Paladin
            "vergeltung", "retribution", "ret" -> "retribution"
            // Shaman
            "elementar", "elemental", "ele" -> "elemental"
            "verstärkung", "verstarkung", "enhancement", "enh" -> "enhancement"
            "wiederherstellung", "restoration", "resto" -> "restoration"
            // Druid
            "gleichgewicht", "balance", "boomkin", "moonkin" -> "balance"
            "wilder kampf", "feral", "feral combat", "cat", "bear" -> "feral"
            else -> clean
        }
    }

    private val CLASS_ICON_BY_CLASS: Map<WowClass, String> = mapOf(
        WowClass.WARRIOR to "classicon_warrior",
        WowClass.PALADIN to "classicon_paladin",
        WowClass.HUNTER to "classicon_hunter",
        WowClass.ROGUE to "classicon_rogue",
        WowClass.PRIEST to "classicon_priest",
        WowClass.SHAMAN to "classicon_shaman",
        WowClass.MAGE to "classicon_mage",
        WowClass.WARLOCK to "classicon_warlock",
        WowClass.DRUID to "classicon_druid"
    )

    private val PROFESSION_ICON_BY_KEY: Map<String, String> = mapOf(
        // Primary professions (9)
        "alchemy" to "trade_alchemy",
        "herbalism" to "trade_herbalism",
        "mining" to "trade_mining",
        "blacksmithing" to "trade_blacksmithing",
        "engineering" to "trade_engineering",
        "leatherworking" to "trade_leatherworking",
        "skinning" to "inv_misc_pelt_wolf_01",
        "tailoring" to "trade_tailoring",
        "enchanting" to "trade_engraving",
        // Secondary professions (3)
        "cooking" to "inv_misc_food_15",
        "fishing" to "trade_fishing",
        "first aid" to "spell_holy_sealofsacrifice"
    )

    private val SPEC_ICON_BY_CLASS_AND_KEY: Map<WowClass, Map<String, String>> = mapOf(
        WowClass.WARRIOR to mapOf(
            "arms" to "ability_warrior_savageblow",
            "fury" to "ability_warrior_innerrage",
            "protection" to "ability_warrior_defensivestance"
        ),
        WowClass.MAGE to mapOf(
            "arcane" to "spell_holy_magicalsentry",
            "fire" to "spell_fire_firebolt02",
            "frost" to "spell_frost_frostbolt02"
        ),
        WowClass.ROGUE to mapOf(
            "assassination" to "ability_rogue_eviscerate",
            "combat" to "ability_backstab",
            "subtlety" to "ability_stealth"
        ),
        WowClass.PRIEST to mapOf(
            "discipline" to "spell_holy_wordfortitude",
            "holy" to "spell_holy_holybolt",
            "shadow" to "spell_shadow_shadowwordpain"
        ),
        WowClass.HUNTER to mapOf(
            "beast mastery" to "ability_hunter_beasttaming",
            "marksmanship" to "ability_marksmanship",
            "survival" to "ability_hunter_swiftstrike"
        ),
        WowClass.WARLOCK to mapOf(
            "affliction" to "spell_shadow_deathcoil",
            "demonology" to "spell_shadow_summonimp",
            "destruction" to "spell_fire_rainoffire"
        ),
        WowClass.PALADIN to mapOf(
            "holy" to "spell_holy_holybolt",
            "protection" to "spell_holy_devotionaura",
            "retribution" to "spell_holy_auraoflight"
        ),
        WowClass.SHAMAN to mapOf(
            "elemental" to "spell_nature_lightning",
            "enhancement" to "spell_nature_lightningshield",
            "restoration" to "spell_nature_healingwavegreater"
        ),
        WowClass.DRUID to mapOf(
            "balance" to "spell_nature_starfall",
            "feral" to "ability_racial_bearform",
            "restoration" to "spell_nature_healingtouch"
        )
    )

    private val KEEPSAKE_FALLBACK_ICONS: Map<HearthKeepsakeKind, String> = mapOf(
        HearthKeepsakeKind.LEVEL_10_SIGNPOST to "inv_misc_map_01",
        HearthKeepsakeKind.LEVEL_20_SATCHEL to "inv_misc_bag_08",
        HearthKeepsakeKind.LEVEL_30_LANTERN to "inv_misc_lantern_01",
        HearthKeepsakeKind.LEVEL_40_BRIDLE to "ability_mount_ridinghorse",
        HearthKeepsakeKind.LEVEL_50_ASTROLABE to "inv_misc_spyglass_02",
        HearthKeepsakeKind.LEVEL_55_PENNANT to "inv_banner_02",
        HearthKeepsakeKind.LEVEL_60_CREST to "inv_crown_01",
        HearthKeepsakeKind.PROF_SKILL_150 to "inv_misc_note_01",
        HearthKeepsakeKind.PROF_SKILL_225 to "inv_scroll_03",
        HearthKeepsakeKind.PROF_DUAL_300 to "inv_misc_book_09",
        HearthKeepsakeKind.RECIPE_COLLECTOR_10 to "inv_scroll_06",
        HearthKeepsakeKind.CRAFT_TRACKER_FIRST to "inv_misc_scales_01",
        HearthKeepsakeKind.PROF_ALCHEMY_300 to "trade_alchemy",
        HearthKeepsakeKind.PROF_HERBALISM_300 to "trade_herbalism",
        HearthKeepsakeKind.PROF_MINING_300 to "trade_mining",
        HearthKeepsakeKind.PROF_BLACKSMITHING_300 to "trade_blacksmithing",
        HearthKeepsakeKind.PROF_ENGINEERING_300 to "trade_engineering",
        HearthKeepsakeKind.PROF_ENCHANTING_300 to "trade_engraving",
        HearthKeepsakeKind.PROF_TAILORING_300 to "trade_tailoring",
        HearthKeepsakeKind.PROF_LEATHERWORKING_300 to "trade_leatherworking",
        HearthKeepsakeKind.PROF_SKINNING_300 to "inv_misc_pelt_wolf_01",
        HearthKeepsakeKind.PROF_COOKING_300 to "inv_misc_food_15",
        HearthKeepsakeKind.PROF_FISHING_300 to "trade_fishing",
        HearthKeepsakeKind.PROF_FIRST_AID_300 to "spell_holy_sealofsacrifice",
        HearthKeepsakeKind.EPIC_GEAR_TOME to "inv_misc_book_07",
        HearthKeepsakeKind.FIRST_VERIFIED_AH_DEAL to "inv_misc_coin_02",
        HearthKeepsakeKind.COFFERS_100G to "inv_misc_coin_01",
        HearthKeepsakeKind.COFFERS_500G to "inv_misc_coin_06",
        HearthKeepsakeKind.COFFERS_1000G to "inv_box_01",
        HearthKeepsakeKind.SUFFIX_SCAVENGER to "inv_misc_spyglass_03",
        HearthKeepsakeKind.FIRST_LUA_IMPORT to "inv_letter_15",
        HearthKeepsakeKind.FULL_KIT_FRESH to "inv_misc_pocketwatch_01",
        HearthKeepsakeKind.HEARTH_STREAK_7D to "inv_misc_rune_01"
    )
}
