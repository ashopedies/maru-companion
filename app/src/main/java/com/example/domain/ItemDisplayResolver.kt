package com.example.domain

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolved presentation metadata for an item, strictly separating:
 *  - the canonical base item identity ([itemId], [baseEnglishName])
 *  - the worn/imported instance label ([displayName], [originalImportedName], [randomSuffixNote])
 *
 * Never guesses an [itemId] from text and never invents translations for unverified suffixes.
 */
data class ResolvedItemName(
    val itemId: Int,
    val displayName: String,
    val baseEnglishName: String?,
    val originalImportedName: String?,
    val sourceLocale: String? = null,
    val randomSuffixNote: String? = null,
    val resolvedFromEnglishCatalog: Boolean = false
) {
    /** Non-null when the imported name differs meaningfully from [displayName] (e.g. German Armory import). */
    val importedSubtitle: String?
        get() {
            val orig = originalImportedName?.trim().takeIf { !it.isNullOrBlank() } ?: return null
            if (orig.equals(displayName, ignoreCase = true)) return null
            val loc = sourceLocale?.takeIf { it.isNotBlank() && !it.equals("en-us", ignoreCase = true) }
            return if (loc != null) "Imported as $orig ($loc)" else "Imported as $orig"
        }
}

/**
 * Single shared item-name and spec/class normalization policy used across
 * Campfire, Gear, Armory, AH Upgrades, Gold, Market, shared item sheet, and guildmate views.
 *
 * Works retroactively on already-saved characters on disk by resolving verified English base names
 * dynamically by stable [itemId], without requiring a rescan or changing gear scores.
 */
object ItemDisplayResolver {

    private val bundledCatalogNames: Map<Int, String> by lazy {
        buildMap {
            ForeverCatalog.gearCatalog.forEach { if (it.itemId > 0 && it.name.isNotBlank()) put(it.itemId, it.name.trim()) }
            ForeverCatalog.trackedMarketItems.forEach { if (it.itemId > 0 && it.name.isNotBlank()) putIfAbsent(it.itemId, it.name.trim()) }
            (AlchemyCatalog.recipes + CookingCatalog.recipes).forEach { recipe ->
                if (recipe.finishedItemId > 0 && recipe.name.isNotBlank()) putIfAbsent(recipe.finishedItemId, recipe.name.trim())
            }
        }
    }

    /** Verified English names learned from official `/en-us/` Armory payloads (persisted across restarts). */
    private val armoryEnglishNames = ConcurrentHashMap<Int, String>()

    /** Verified English names loaded lazily from cached `forever-upgrade-items.db` on disk. */
    private val upgradeDbEnglishNames = ConcurrentHashMap<Int, String>()

    @Volatile
    private var upgradeDbLoadedTimestamp: Long = -1L

    private fun cleanBaseEnglishName(rawName: String): String {
        val clean = rawName.trim()
        if (clean.isBlank()) return clean
        return RandomSuffixResolver.splitBaseNameAndSuffix(clean)?.first ?: clean
    }

    /** Registers verified English names (e.g. from canonical `/en-us/` Armory fetch or persisted cache). */
    fun registerEnglishNames(namesById: Map<Int, String>) {
        namesById.forEach { (id, raw) ->
            val clean = cleanBaseEnglishName(raw)
            if (id > 0 && clean.isNotBlank() && !clean.startsWith("Item #")) {
                armoryEnglishNames[id] = clean
            }
        }
    }

    /** Registers verified English names from `forever-upgrade-items.db` (lower precedence than Armory/bundled). */
    fun registerUpgradeDbNames(namesById: Map<Int, String>) {
        namesById.forEach { (id, raw) ->
            val clean = cleanBaseEnglishName(raw)
            if (id > 0 && clean.isNotBlank() && !clean.startsWith("Item #")) {
                upgradeDbEnglishNames.putIfAbsent(id, clean)
            }
        }
    }

    /** Snapshot of verified Armory-learned English names for offline persistence in LocalPersonalStore. */
    fun snapshotPersistedEnglishNames(): Map<Int, String> = armoryEnglishNames.toMap()

    /** Test helper to clear dynamic caches between unit tests. */
    internal fun clearDynamicCachesForTest() {
        armoryEnglishNames.clear()
        upgradeDbEnglishNames.clear()
        upgradeDbLoadedTimestamp = -1L
    }

    /**
     * Lazily warms verified English item names from the locally cached `forever-upgrade-items.db`
     * without blocking the UI thread or performing any network call.
     */
    fun warmFromUpgradeDb(context: Context) {
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        if (!dbFile.isFile || dbFile.length() <= 0L) return
        val modified = dbFile.lastModified()
        if (modified == upgradeDbLoadedTimestamp && upgradeDbEnglishNames.isNotEmpty()) return
        runCatching {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT id, name FROM items WHERE name IS NOT NULL AND length(trim(name)) > 0", null).use { c ->
                    while (c.moveToNext()) {
                        val id = c.getInt(0)
                        val name = cleanBaseEnglishName(c.getString(1).orEmpty())
                        if (id > 0 && name.isNotBlank()) {
                            upgradeDbEnglishNames[id] = name
                        }
                    }
                }
            }
            upgradeDbLoadedTimestamp = modified
        }
    }

    /** Looks up the verified English base name for [itemId] without guessing from text. */
    fun verifiedEnglishBaseName(
        itemId: Int,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): String? {
        if (itemId <= 0) return null
        armoryEnglishNames[itemId]?.let { return it }
        bundledCatalogNames[itemId]?.let { return it }
        upgradeDbEnglishNames[itemId]?.let { return it }
        marketItems[itemId]?.name?.trim()
            ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
            ?.let { return it }
        return null
    }

    /**
     * Resolves an item's display name cleanly using verified English base-item identity by [itemId],
     * while preserving random-enchant suffixes and falling back gracefully to [rawName] when no
     * verified English name is available.
     */
    fun resolve(
        itemId: Int,
        rawName: String?,
        sourceLocale: String? = null,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap()
    ): ResolvedItemName {
        val imported = rawName?.trim().orEmpty()
        val baseEnglish = verifiedEnglishBaseName(itemId, marketItems)

        if (baseEnglish == null) {
            val fallback = imported.ifBlank { if (itemId > 0) "Item #$itemId" else "Unknown item" }
            return ResolvedItemName(
                itemId = itemId,
                displayName = fallback,
                baseEnglishName = null,
                originalImportedName = imported.takeIf { it.isNotBlank() },
                sourceLocale = sourceLocale,
                resolvedFromEnglishCatalog = false
            )
        }

        val baseSplit = RandomSuffixResolver.splitBaseNameAndSuffix(baseEnglish)
        val effectiveBase = baseSplit?.first ?: baseEnglish

        if (imported.isBlank() || imported.equals(baseEnglish, ignoreCase = true)) {
            return ResolvedItemName(
                itemId = itemId,
                displayName = baseEnglish,
                baseEnglishName = effectiveBase,
                originalImportedName = imported.takeIf { it.isNotBlank() },
                sourceLocale = sourceLocale,
                randomSuffixNote = baseSplit?.second,
                resolvedFromEnglishCatalog = true
            )
        }

        if (baseSplit != null && imported.equals(effectiveBase, ignoreCase = true)) {
            return ResolvedItemName(
                itemId = itemId,
                displayName = effectiveBase,
                baseEnglishName = effectiveBase,
                originalImportedName = imported,
                sourceLocale = sourceLocale,
                resolvedFromEnglishCatalog = true
            )
        }

        // Preserve English random-enchant suffix directly when the worn name extends the English base name
        // (e.g. "Ivory Wand of Healing" with base "Ivory Wand", or when baseEnglish carried another suffix).
        if (imported.startsWith("$effectiveBase ", ignoreCase = true)) {
            val suffix = imported.substring(effectiveBase.length).trim()
            return ResolvedItemName(
                itemId = itemId,
                displayName = "$effectiveBase $suffix",
                baseEnglishName = effectiveBase,
                originalImportedName = imported,
                sourceLocale = sourceLocale,
                randomSuffixNote = suffix,
                resolvedFromEnglishCatalog = true
            )
        }

        // Preserve localized random-enchant suffix (e.g. German "des Bären", "der Heilung")
        // without inventing an unverified translation or dropping the suffix!
        val localizedSuffix = extractLocalizedRandomSuffix(imported, effectiveBase)
        if (localizedSuffix != null) {
            return ResolvedItemName(
                itemId = itemId,
                displayName = "$effectiveBase ($localizedSuffix)",
                baseEnglishName = effectiveBase,
                originalImportedName = imported,
                sourceLocale = sourceLocale,
                randomSuffixNote = localizedSuffix,
                resolvedFromEnglishCatalog = true
            )
        }

        // Clean localized fixed-stat item (e.g. "Geläuterter Ring" id=270081 -> "Purified Ring").
        return ResolvedItemName(
            itemId = itemId,
            displayName = baseEnglish,
            baseEnglishName = effectiveBase,
            originalImportedName = imported,
            sourceLocale = sourceLocale,
            resolvedFromEnglishCatalog = true
        )
    }

    fun displayName(
        itemId: Int,
        rawName: String?,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        sourceLocale: String? = null
    ): String = resolve(itemId, rawName, sourceLocale, marketItems).displayName

    fun displayName(
        item: EquippedSlotItem,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        sourceLocale: String? = null
    ): String = resolve(item.itemId, item.name, sourceLocale, marketItems).displayName

    /**
     * Resolves an upgrade offer's display title, preserving any valid random-enchant affix on
     * [offer], appending the evaluated roll suffix on random-suffix estimates, or recovering an
     * observed affix from [marketItems] for confirmed non-estimate offers while keeping localized
     * base-name resolution intact.
     */
    fun displayOfferName(
        offer: UpgradeCandidateResult,
        marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
        sourceLocale: String? = null
    ): String {
        val raw = offer.item.name.trim()
        val resolvedInfo = resolve(
            itemId = offer.item.itemId,
            rawName = raw,
            sourceLocale = sourceLocale,
            marketItems = marketItems
        )
        val resolved = resolvedInfo.displayName
        if (offer.isRandomSuffixRollEstimate) {
            if (resolvedInfo.randomSuffixNote == null &&
                RandomSuffixResolver.splitBaseNameAndSuffix(resolved) == null &&
                !resolved.startsWith("Item #")
            ) {
                val rollSuffix = offer.evaluatedSuffixLabel?.trim()?.takeIf { it.isNotEmpty() }
                    ?: RandomSuffixResolver.parseTopRollsBreakdown(offer.longevityLabel)
                        ?.bestRollLabel
                        ?.substringBefore(" · ")
                        ?.substringBefore(" (")
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                if (rollSuffix != null && !resolved.endsWith(rollSuffix, ignoreCase = true)) {
                    return "$resolved $rollSuffix"
                }
            }
            return resolved
        }
        if (RandomSuffixResolver.splitBaseNameAndSuffix(resolved) == null) {
            val snapName = marketItems[offer.item.itemId]?.name?.trim()
            if (!snapName.isNullOrBlank()) {
                val snapSplit = RandomSuffixResolver.splitBaseNameAndSuffix(snapName)
                if (snapSplit != null && (
                        resolved.isBlank() ||
                            resolved.startsWith("Item #") ||
                            snapSplit.first.equals(resolved, ignoreCase = true)
                        )
                ) {
                    return resolve(
                        itemId = offer.item.itemId,
                        rawName = snapName,
                        sourceLocale = sourceLocale,
                        marketItems = marketItems
                    ).displayName
                }
            }
        }
        return resolved
    }

    private val germanRandomSuffixRegex = Regex(
        """\s+((?:des|der|von)\s+(?:Bären|Affen|Adlers|Eule|Wals|Tigers|Falken|Gorillas|Wolfs|Ebers|Ausdauer|Geistes|Intelligenz|Beweglichkeit|Stärke|Heilung|Zauberschadens|Zaubermacht|Schattenzorns|Naturzorns|Feuerzorns|Frostzorns|Arkanzorns|Verteidigung|Kraft|Regeneration|Elfen|Propheten|Banditen|Gladiators|Champions|Hexenmeisters|Zauberers|Soldaten)[\p{L}\s'-]*)$""",
        RegexOption.IGNORE_CASE
    )

    private val englishRandomSuffixRegex = Regex(
        """\s+(of\s+(?:the\s+(?:Bear|Monkey|Eagle|Owl|Whale|Tiger|Falcon|Gorilla|Wolf|Boar|Bandit|Champion|Prophet|Invoker|Elder|Physician|Sorcerer|Soldier|Vision|Sun)|Bear|Monkey|Eagle|Owl|Whale|Tiger|Falcon|Gorilla|Wolf|Boar|Stamina|Spirit|Intellect|Agility|Strength|Healing|Restoration|Concentration|Shadow\s+Wrath|Nature(?:'s)?\s+Wrath|Fiery\s+Wrath|Frozen\s+Wrath|Arcane\s+Wrath|Holy\s+Wrath|(?:Fire|Frost|Nature|Shadow|Arcane)\s+Resistance|Resistance|Defense|Protection|Power|Striking|Sorcery|Regeneration|Blocking|Eluding|Marksmanship|Retribution|Precision))$""",
        RegexOption.IGNORE_CASE
    )

    internal fun extractLocalizedRandomSuffix(importedName: String, baseEnglishName: String): String? {
        // If the English base name itself already contains "of ..." (e.g. "Ring of Saviors"),
        // do not mistake the item's own title for a random suffix.
        val baseHasOf = baseEnglishName.contains(" of ", ignoreCase = true)
        germanRandomSuffixRegex.find(importedName)?.groupValues?.getOrNull(1)?.trim()?.let { suffix ->
            if (!baseHasOf) return suffix
        }
        if (!baseHasOf) {
            englishRandomSuffixRegex.find(importedName)?.groupValues?.getOrNull(1)?.trim()?.let { suffix ->
                return suffix
            }
            RandomSuffixResolver.splitBaseNameAndSuffix(importedName)?.second?.let { suffix ->
                return suffix
            }
        }
        return null
    }

    /**
     * Canonicalizes WoW Classic / Forever specialization names across English and German
     * (and Blizzard tree slugs like `elemental-combat`) so scoring, role detection, and
     * talent checks work identically regardless of Armory import locale — including on
     * already-saved characters without requiring a rescan.
     */
    fun canonicalSpecName(rawOrId: String?, fallbackName: String = ""): String {
        val candidates = listOfNotNull(
            rawOrId?.trim()?.takeIf { it.isNotBlank() },
            fallbackName.trim().takeIf { it.isNotBlank() }
        )
        for (raw in candidates) {
            val lower = raw.lowercase(Locale.ROOT)
                .replace("ä", "ae")
                .replace("ö", "oe")
                .replace("ü", "ue")
                .replace("ß", "ss")
            when {
                lower.contains("feral") || lower.contains("wilder kampf") ->
                    return "Feral"
                lower == "elemental-combat" || lower.contains("elemental") || lower.contains("elementarkampf") || lower.contains("elementar") ->
                    return "Elemental"
                lower.contains("enhancement") || lower.contains("verstaerkung") || lower.contains("verstärkung") ->
                    return "Enhancement"
                lower.contains("restoration") || lower.contains("resto") || lower.contains("wiederherstellung") ->
                    return "Restoration"
                lower.contains("shadow") || lower.contains("schatten") ->
                    return "Shadow"
                lower.contains("holy") || lower.contains("heilig") ->
                    return "Holy"
                lower.contains("discipline") || lower.contains("disc") || lower.contains("disziplin") ->
                    return "Discipline"
                lower.contains("protection") || lower.contains("prot") || lower.contains("schutz") ->
                    return "Protection"
                lower.contains("arms") || lower.contains("waffen") ->
                    return "Arms"
                lower.contains("fury") || lower.contains("furor") ->
                    return "Fury"
                lower.contains("arcane") || lower.contains("arkan") ->
                    return "Arcane"
                lower.contains("fire") || lower.contains("feuer") ->
                    return "Fire"
                lower.contains("frost") ->
                    return "Frost"
                lower.contains("assassination") || lower.contains("meucheln") ->
                    return "Assassination"
                (lower.contains("combat") || lower.contains("kampf")) && !lower.contains("wilder") && !lower.contains("elementar") && !lower.contains("feral") ->
                    return "Combat"
                lower.contains("subtlety") || lower.contains("taeuschung") || lower.contains("täuschung") ->
                    return "Subtlety"
                lower.contains("beast-mastery") || lower.contains("beast mastery") || lower.contains("beastmastery") || lower.contains("tierherrschaft") ->
                    return "Beast Mastery"
                lower.contains("marksmanship") || lower.contains("treffsicherheit") ->
                    return "Marksmanship"
                lower.contains("survival") || lower.contains("ueberleben") || lower.contains("überleben") ->
                    return "Survival"
                lower.contains("affliction") || lower.contains("gebrechen") ->
                    return "Affliction"
                lower.contains("demonology") || lower.contains("daemonologie") || lower.contains("dämonologie") ->
                    return "Demonology"
                lower.contains("destruction") || lower.contains("zerstoerung") || lower.contains("zerstörung") ->
                    return "Destruction"
                lower.contains("retribution") || lower.contains("vergeltung") ->
                    return "Retribution"
                lower.contains("balance") || lower.contains("gleichgewicht") ->
                    return "Balance"
            }
        }
        return fallbackName.trim().ifBlank { rawOrId?.trim().orEmpty().ifBlank { "Unknown" } }
    }

    /** Maps English and German WoW class labels to [WowClass]. */
    fun canonicalWowClass(raw: String?): WowClass? {
        val lower = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
        return when {
            lower == "shaman" || lower == "schamane" || lower == "schamanin" -> WowClass.SHAMAN
            lower == "priest" || lower == "priester" || lower == "priesterin" -> WowClass.PRIEST
            lower == "warrior" || lower == "krieger" || lower == "kriegerin" -> WowClass.WARRIOR
            lower == "mage" || lower == "magier" || lower == "magierin" -> WowClass.MAGE
            lower == "rogue" || lower == "schurke" || lower == "schurkin" -> WowClass.ROGUE
            lower == "hunter" || lower == "jäger" || lower == "jaeger" || lower == "jägerin" -> WowClass.HUNTER
            lower == "warlock" || lower == "hexenmeister" || lower == "hexenmeisterin" -> WowClass.WARLOCK
            lower == "paladin" -> WowClass.PALADIN
            lower == "druid" || lower == "druide" || lower == "druidin" -> WowClass.DRUID
            else -> WowClass.entries.firstOrNull {
                it.name.equals(lower, ignoreCase = true) || it.displayName.equals(lower, ignoreCase = true)
            }
        }
    }
}
