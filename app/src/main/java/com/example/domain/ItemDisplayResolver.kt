package com.example.domain

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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
data class UpgradeDbItemDetails(
    val itemId: Int,
    val name: String,
    val rarity: ItemRarity? = null,
    val slot: GearSlot? = null,
    val itemLevel: Int = 0,
    val requiredLevel: Int = 0,
    val itemClass: String = "",
    val subclass: String = "",
    val bonding: String = "",
    val sourceSummary: String = "",
    val effectLines: List<String> = emptyList(),
    val stats: CharacterStats = CharacterStats(),
    val weaponSpeedSec: Double? = null,
    val inventoryType: Int = 0,
    val isTwoHanded: Boolean = false,
    val isEstimatedRandomEnchant: Boolean = false,
    val hasUnscoredEffects: Boolean = false,
    val flavorDescriptionLines: Set<String> = emptySet(),
    /** The part of [stats]' attack power that only applies to ranged attacks. */
    val rangedAttackPower: Double = 0.0,
    /** True when the row holds old Classic data (`estimated=1`) that may differ in Forever. */
    val isClassicEstimate: Boolean = false,
    /** False when stat text may come from a sampled random enchant, see [PlainStatLines.areFixed]. */
    val hasFixedStatText: Boolean = true,
    /** Which classes may use the item, see [ClassEquipmentRules.classesForMask]. */
    val classMask: Int? = null,
    /** Why the row's data can't be trusted, see [GearDataSafety]. Null when it can. */
    val unreliableReason: String? = null
) {
    /** Stats from the numeric columns that suit [style]. */
    internal fun numericStatsFor(style: ScoringAttackStyle): CharacterStats =
        if (style == ScoringAttackStyle.RANGED || rangedAttackPower == 0.0) {
            stats
        } else {
            stats.copy(attackPower = stats.attackPower - rangedAttackPower)
        }

    /** [numericStatsFor] plus plain stats that the row only stores as text. */
    internal fun scoringStatsFor(style: ScoringAttackStyle): CharacterStats =
        if (hasFixedStatText) {
            PlainStatLines.addMissing(numericStatsFor(style), effectLines, style)
        } else {
            numericStatsFor(style)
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

    /** Static item facts and effect/tooltip lines loaded lazily from cached `forever-upgrade-items.db`. */
    private val upgradeDbDetails = ConcurrentHashMap<Int, UpgradeDbItemDetails>()

    @Volatile
    private var upgradeDbLoadedTimestamp: Long = -1L

    private val _upgradeDbRevision = MutableStateFlow(0)

    /** Goes up whenever the loaded item database details change. */
    val upgradeDbRevision: StateFlow<Int> = _upgradeDbRevision.asStateFlow()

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

    /** Registers static offline item details (stats, effects, requirements) from `forever-upgrade-items.db`. */
    fun registerUpgradeDbDetails(detailsById: Map<Int, UpgradeDbItemDetails>) {
        detailsById.forEach { (id, details) ->
            if (id > 0) {
                upgradeDbDetails[id] = details
            }
        }
        _upgradeDbRevision.update { it + 1 }
    }

    /** Looks up offline DB item facts/effects cached for [itemId], if loaded from `forever-upgrade-items.db`. */
    fun upgradeDbItemDetails(itemId: Int): UpgradeDbItemDetails? =
        if (itemId > 0) upgradeDbDetails[itemId] else null

    fun hasUpgradeDbItemDetails(): Boolean = upgradeDbDetails.isNotEmpty()

    /** Copy of all loaded item database details. Large, so keep it off the main thread. */
    internal fun allUpgradeDbItemDetails(): List<UpgradeDbItemDetails> = upgradeDbDetails.values.toList()

    /** Snapshot of verified Armory-learned English names for offline persistence in LocalPersonalStore. */
    fun snapshotPersistedEnglishNames(): Map<Int, String> = armoryEnglishNames.toMap()

    /** Test helper to clear dynamic caches between unit tests. */
    internal fun clearDynamicCachesForTest() {
        armoryEnglishNames.clear()
        upgradeDbEnglishNames.clear()
        upgradeDbDetails.clear()
        upgradeDbLoadedTimestamp = -1L
        _upgradeDbRevision.update { it + 1 }
    }

    internal fun parseUpgradeDbEffectLines(
        effects: String = "",
        otherStats: String = "",
        itemSet: String = "",
        description: String = "",
        spellDescription: String = "",
        useEffect: String = "",
        tooltip: String = ""
    ): List<String> {
        val out = LinkedHashSet<String>()
        fun addSegments(raw: String) {
            if (raw.isBlank()) return
            SpellPlaceholderText.clean(raw).split('\n', '\r', '|').forEach { part ->
                val cleaned = part.trim()
                if (cleaned.isNotBlank()) out.add(cleaned)
            }
        }
        addSegments(useEffect)
        addSegments(effects)
        addSegments(spellDescription)
        addSegments(description)
        addSegments(tooltip)
        addSegments(otherStats)
        val trimmedSet = SpellPlaceholderText.clean(itemSet).trim()
        if (trimmedSet.isNotBlank()) {
            out.add(if (trimmedSet.startsWith("Set:", ignoreCase = true)) trimmedSet else "Set: $trimmedSet")
        }
        return out.toList()
    }

    private fun slotFromUpgradeDb(inventoryType: Int, rawSlot: String): GearSlot? = when (inventoryType) {
        1 -> GearSlot.HEAD
        2 -> GearSlot.NECK
        3 -> GearSlot.SHOULDERS
        5, 20 -> GearSlot.CHEST
        6 -> GearSlot.WAIST
        7 -> GearSlot.LEGS
        8 -> GearSlot.FEET
        9 -> GearSlot.WRIST
        10 -> GearSlot.HANDS
        11 -> GearSlot.FINGER1
        12 -> GearSlot.TRINKET1
        13, 17, 21 -> GearSlot.MAIN_HAND
        14, 22, 23 -> GearSlot.OFF_HAND
        15, 25, 26, 28 -> GearSlot.RANGED
        16 -> GearSlot.BACK
        else -> rawSlot.trim().takeIf { it.isNotEmpty() }?.let { token ->
            GearSlot.entries.firstOrNull { it.name.equals(token, ignoreCase = true) }
        }
    }

    private fun rarityFromUpgradeDb(qualityInt: Int?, qualityName: String): ItemRarity? {
        val trimmed = qualityName.trim()
        if (trimmed.isNotEmpty()) {
            when {
                trimmed.equals("Poor", ignoreCase = true) || trimmed.equals("Common", ignoreCase = true) -> return ItemRarity.COMMON
                trimmed.equals("Uncommon", ignoreCase = true) -> return ItemRarity.UNCOMMON
                trimmed.equals("Rare", ignoreCase = true) -> return ItemRarity.RARE
                trimmed.equals("Epic", ignoreCase = true) -> return ItemRarity.EPIC
                trimmed.equals("Legendary", ignoreCase = true) -> return ItemRarity.LEGENDARY
            }
        }
        return when (qualityInt) {
            0, 1 -> ItemRarity.COMMON
            2 -> ItemRarity.UNCOMMON
            3 -> ItemRarity.RARE
            4 -> ItemRarity.EPIC
            5 -> ItemRarity.LEGENDARY
            else -> null
        }
    }

    /**
     * Lazily warms verified English item names and static item details/effects from the locally
     * cached `forever-upgrade-items.db` without blocking the UI thread or performing any network call.
     */
    fun warmFromUpgradeDb(context: Context) {
        val dbFile = File(context.filesDir, "forever-upgrade-items.db")
        if (!dbFile.isFile || dbFile.length() <= 0L) return
        val modified = dbFile.lastModified()
        if (modified == upgradeDbLoadedTimestamp && upgradeDbEnglishNames.isNotEmpty()) return
        runCatching {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val availableCols = linkedSetOf<String>()
                db.rawQuery("PRAGMA table_info(items)", null).use { pragma ->
                    val colNameIdx = pragma.getColumnIndex("name")
                    while (pragma.moveToNext()) {
                        if (colNameIdx >= 0 && !pragma.isNull(colNameIdx)) {
                            availableCols += pragma.getString(colNameIdx).lowercase(Locale.ROOT)
                        }
                    }
                }
                if ("id" !in availableCols || "name" !in availableCols) return@use
                val candidateCols = listOf(
                    "id", "name", "quality", "quality_name", "item_level", "required_level",
                    "item_class", "subclass", "inventory_type", "slot", "bonding", "source_summary",
                    "effects", "other_stats", "item_set",
                    "description", "spell_description", "use_effect", "tooltip",
                    "strength", "agility", "stamina", "intellect", "spirit",
                    "attack_power", "ranged_attack_power", "spell_damage", "spell_power",
                    "healing", "mp5", "armor", "bonus_armor", "hit", "crit", "haste",
                    "dps", "speed", "defense", "dodge", "parry", "block", "block_value",
                    "estimated", "suffix", "random_suffix", "feral_attack_power",
                    "class_mask", "hidden", "junk", "dps_approx", "unverified", "verified", "is_verified",
                    "fire_res", "frost_res", "nature_res", "shadow_res", "arcane_res", "expertise"
                ).filter { it in availableCols }

                db.rawQuery(
                    "SELECT ${candidateCols.joinToString(", ")} FROM items WHERE name IS NOT NULL AND length(trim(name)) > 0",
                    null
                ).use { c ->
                    val colIdx = candidateCols.associateWith { c.getColumnIndex(it) }
                    fun text(col: String): String {
                        val idx = colIdx[col] ?: -1
                        return if (idx >= 0 && !c.isNull(idx)) c.getString(idx).orEmpty().trim() else ""
                    }
                    fun num(col: String): Double {
                        val idx = colIdx[col] ?: -1
                        return if (idx >= 0 && !c.isNull(idx)) c.getDouble(idx) else 0.0
                    }
                    fun intOrNull(col: String): Int? {
                        val idx = colIdx[col] ?: -1
                        return if (idx >= 0 && !c.isNull(idx)) c.getInt(idx) else null
                    }
                    while (c.moveToNext()) {
                        val id = intOrNull("id") ?: continue
                        val name = cleanBaseEnglishName(text("name"))
                        if (id <= 0 || name.isBlank()) continue
                        upgradeDbEnglishNames[id] = name

                        val qualityInt = intOrNull("quality")
                        val rarity = rarityFromUpgradeDb(qualityInt, text("quality_name"))
                        val invType = intOrNull("inventory_type") ?: 0
                        val slot = slotFromUpgradeDb(invType, text("slot"))
                        val itemLevel = (intOrNull("item_level") ?: 0).coerceAtLeast(0)
                        val requiredLevel = (intOrNull("required_level") ?: 0).coerceAtLeast(0)
                        val itemClass = text("item_class")
                        val subclass = text("subclass")
                        val bonding = text("bonding")
                        val sourceSummary = text("source_summary")
                        val rawEffects = text("effects")
                        val rawOtherStats = text("other_stats")
                        val rawItemSet = text("item_set")
                        val rawDescription = text("description")
                        val rawSpellDescription = text("spell_description")
                        val rawUseEffect = text("use_effect")
                        val rawTooltip = text("tooltip")
                        val effectLines = parseUpgradeDbEffectLines(
                            effects = rawEffects,
                            otherStats = rawOtherStats,
                            itemSet = rawItemSet,
                            description = rawDescription,
                            spellDescription = rawSpellDescription,
                            useEffect = rawUseEffect,
                            tooltip = rawTooltip
                        )
                        val speed = num("speed").takeIf { it > 0.0 }
                        val stats = CharacterStats(
                            strength = num("strength"),
                            agility = num("agility"),
                            stamina = num("stamina"),
                            intellect = num("intellect"),
                            spirit = num("spirit"),
                            attackPower = num("attack_power") + num("ranged_attack_power"),
                            spellPower = maxOf(num("spell_damage"), num("spell_power")),
                            healingPower = maxOf(num("healing"), num("spell_power")),
                            mp5 = num("mp5"),
                            armor = num("armor") + num("bonus_armor"),
                            hitPct = num("hit") / 10.0,
                            critPct = num("crit") / 14.0,
                            hastePct = num("haste") / 10.0,
                            weaponDps = num("dps"),
                            defense = num("defense"),
                            dodgePct = num("dodge"),
                            parryPct = num("parry"),
                            blockPct = num("block"),
                            blockValue = num("block_value")
                        )
                        val nonDescriptionEffectSegments = buildSet {
                            listOf(rawUseEffect, rawEffects, rawSpellDescription, rawTooltip, rawOtherStats, rawItemSet)
                                .forEach { col ->
                                    if (col.isNotBlank()) {
                                        SpellPlaceholderText.clean(col).split('\n', '\r', '|').forEach { part ->
                                            val cleaned = part.trim()
                                            if (cleaned.isNotBlank()) add(cleaned.lowercase(Locale.ROOT))
                                        }
                                    }
                                }
                        }
                        val flavorDescriptionLines = if (rawDescription.isBlank()) {
                            emptySet()
                        } else {
                            SpellPlaceholderText.clean(rawDescription).split('\n', '\r', '|')
                                .map { it.trim() }
                                .filter { it.isNotBlank() && it.lowercase(Locale.ROOT) !in nonDescriptionEffectSegments }
                                .toSet()
                        }
                        val effectClassification = UnscoredEffectClassifier.classify(
                            lines = effectLines,
                            itemName = name,
                            knownFlavorLines = flavorDescriptionLines
                        )
                        val hasRawEffectColumn = rawEffects.isNotBlank() ||
                            rawOtherStats.isNotBlank() ||
                            rawItemSet.isNotBlank()
                        val hasUnscoredEffects = effectClassification.hasAny
                        val estimatedInt = intOrNull("estimated") ?: 0
                        val rawSuffix = text("suffix").ifBlank { text("random_suffix") }
                        val hasExplicitSuffix = rawSuffix.isNotBlank() ||
                            RandomSuffixResolver.splitBaseNameAndSuffix(name) != null
                        val hasNonSuffixStats = num("hit") != 0.0 ||
                            num("crit") != 0.0 ||
                            num("haste") != 0.0 ||
                            num("parry") != 0.0 ||
                            num("block_value") != 0.0 ||
                            num("expertise") != 0.0 ||
                            num("bonus_armor") != 0.0 ||
                            num("ranged_attack_power") != 0.0 ||
                            num("feral_attack_power") != 0.0 ||
                            num("fire_res") != 0.0 ||
                            num("frost_res") != 0.0 ||
                            num("nature_res") != 0.0 ||
                            num("shadow_res") != 0.0 ||
                            num("arcane_res") != 0.0
                        val noSecondaryStats = stats.copy(armor = 0.0, weaponDps = 0.0) == CharacterStats()
                        val sourceSegments = sourceSummary.split('|').map { it.trim() }.filter { it.isNotEmpty() }
                        val isBoeWorldDrop = bonding.equals("Binds when equipped", ignoreCase = true) &&
                            sourceSegments.firstOrNull()?.startsWith("World drop:", ignoreCase = true) == true &&
                            sourceSegments.none { it.startsWith("Drop:", ignoreCase = true) || it.startsWith("Quest:", ignoreCase = true) }
                        val isEstimatedRandomEnchant = qualityInt == 2 &&
                            estimatedInt == 1 &&
                            !hasExplicitSuffix &&
                            !hasRawEffectColumn &&
                            !hasNonSuffixStats &&
                            !noSecondaryStats &&
                            isBoeWorldDrop
                        if (effectLines.isNotEmpty() ||
                            stats != CharacterStats() ||
                            itemLevel > 0 ||
                            requiredLevel > 0 ||
                            rarity != null ||
                            slot != null ||
                            itemClass.isNotEmpty() ||
                            subclass.isNotEmpty() ||
                            bonding.isNotEmpty() ||
                            sourceSummary.isNotEmpty() ||
                            speed != null ||
                            invType > 0
                        ) {
                            upgradeDbDetails[id] = UpgradeDbItemDetails(
                                itemId = id,
                                name = name,
                                rarity = rarity,
                                slot = slot,
                                itemLevel = itemLevel,
                                requiredLevel = requiredLevel,
                                itemClass = itemClass,
                                subclass = subclass,
                                bonding = bonding,
                                sourceSummary = sourceSummary,
                                effectLines = effectLines,
                                stats = stats,
                                weaponSpeedSec = speed,
                                inventoryType = invType,
                                isTwoHanded = invType == 17,
                                isEstimatedRandomEnchant = isEstimatedRandomEnchant,
                                hasUnscoredEffects = hasUnscoredEffects,
                                flavorDescriptionLines = flavorDescriptionLines,
                                rangedAttackPower = num("ranged_attack_power"),
                                isClassicEstimate = estimatedInt == 1,
                                hasFixedStatText = PlainStatLines.areFixed(
                                    rawName = text("name"),
                                    suffixColumn = rawSuffix,
                                    quality = qualityInt ?: 0,
                                    isEstimated = estimatedInt == 1,
                                    bonding = bonding,
                                    sourceSummary = sourceSummary
                                ),
                                classMask = intOrNull("class_mask"),
                                unreliableReason = GearDataSafety.unreliableRowReason(
                                    hasApproximateDps = num("dps_approx") != 0.0,
                                    weaponDps = stats.weaponDps,
                                    isHidden = num("hidden") != 0.0,
                                    isJunk = num("junk") != 0.0,
                                    isUnverified = num("unverified") != 0.0 ||
                                        intOrNull("verified") == 0 ||
                                        intOrNull("is_verified") == 0
                                )
                            )
                        }
                    }
                }
            }
            upgradeDbLoadedTimestamp = modified
            _upgradeDbRevision.update { it + 1 }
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
            if (imported.isBlank()) {
                val fallback = if (itemId > 0) "Item #$itemId" else "Unknown item"
                return ResolvedItemName(
                    itemId = itemId,
                    displayName = fallback,
                    baseEnglishName = null,
                    originalImportedName = null,
                    sourceLocale = sourceLocale,
                    resolvedFromEnglishCatalog = false
                )
            }
            val paren = unwrapParenthesizedSuffix(imported)
            val exactParenSuffix = paren?.let { RandomSuffixResolver.matchExactSuffixLabel(it.second) }
            if (paren != null && exactParenSuffix != null) {
                val cleanBase = normalizeBaseWithoutTrailingSuffix(paren.first, exactParenSuffix)
                return ResolvedItemName(
                    itemId = itemId,
                    displayName = "$cleanBase $exactParenSuffix",
                    baseEnglishName = null,
                    originalImportedName = imported,
                    sourceLocale = sourceLocale,
                    randomSuffixNote = exactParenSuffix,
                    resolvedFromEnglishCatalog = false
                )
            }
            return ResolvedItemName(
                itemId = itemId,
                displayName = imported,
                baseEnglishName = null,
                originalImportedName = imported,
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
        // Also canonicalize recognized German, parenthesized, or duplicated trailing suffixes
        // (e.g. "Merc Sword (der Eule)" -> "Merc Sword of the Owl").
        if (imported.startsWith("$effectiveBase ", ignoreCase = true)) {
            val rawSuffix = imported.substring(effectiveBase.length).trim()
            val canonicalSuffix = canonicalizeTrailingSuffixChain(rawSuffix)
            val resolvedSuffix = canonicalSuffix ?: rawSuffix
            val cleanBase = if (canonicalSuffix != null) {
                normalizeBaseWithoutTrailingSuffix(effectiveBase, canonicalSuffix)
            } else {
                effectiveBase
            }
            return ResolvedItemName(
                itemId = itemId,
                displayName = "$cleanBase $resolvedSuffix",
                baseEnglishName = cleanBase,
                originalImportedName = imported,
                sourceLocale = sourceLocale,
                randomSuffixNote = resolvedSuffix,
                resolvedFromEnglishCatalog = true
            )
        }

        // Translate verified localized random-enchant suffixes using RandomSuffixResolver
        // (e.g. German "der Eule" -> "of the Owl", "der Heilung" -> "of Healing").
        // Preserve unverified localized suffixes safely in parentheses without inventing translations.
        val localizedSuffix = extractLocalizedRandomSuffix(imported, effectiveBase)
        if (localizedSuffix != null) {
            val canonicalSuffix = RandomSuffixResolver.matchExactSuffixLabel(localizedSuffix)
            if (canonicalSuffix != null) {
                val cleanBase = normalizeBaseWithoutTrailingSuffix(effectiveBase, canonicalSuffix)
                return ResolvedItemName(
                    itemId = itemId,
                    displayName = "$cleanBase $canonicalSuffix",
                    baseEnglishName = cleanBase,
                    originalImportedName = imported,
                    sourceLocale = sourceLocale,
                    randomSuffixNote = canonicalSuffix,
                    resolvedFromEnglishCatalog = true
                )
            }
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

    private val trailingParenthesizedSuffixRegex = Regex("""^(.*\S)\s+\(([^()]+)\)$""")

    private val germanRandomSuffixBody =
        """(?:des|der|von)\s+(?:Bären|Affen|Adlers|Eule|Wals|Tigers|Falken|Gorillas|Wolfs|Ebers|Ausdauer|Geistes|Intelligenz|Beweglichkeit|Stärke|Heilung|Zauberschadens|Zaubermacht|Schattenzorns|Naturzorns|Feuerzorns|Frostzorns|Arkanzorns|Verteidigung|Kraft|Regeneration|Elfen|Propheten|Banditen|Gladiators|Champions|Hexenmeisters|Zauberers|Soldaten)[\p{L}\s'-]*"""

    private val germanRandomSuffixRegex = Regex("""\s+($germanRandomSuffixBody)$""", RegexOption.IGNORE_CASE)
    private val exactGermanRandomSuffixRegex = Regex("""^($germanRandomSuffixBody)$""", RegexOption.IGNORE_CASE)

    private val englishRandomSuffixBody =
        """of\s+(?:the\s+(?:Bear|Monkey|Eagle|Owl|Whale|Tiger|Falcon|Gorilla|Wolf|Boar|Bandit|Champion|Prophet|Invoker|Elder|Physician|Sorcerer|Soldier|Vision|Sun)|Bear|Monkey|Eagle|Owl|Whale|Tiger|Falcon|Gorilla|Wolf|Boar|Stamina|Spirit|Intellect|Agility|Strength|Healing|Restoration|Concentration|Shadow\s+Wrath|Nature(?:'s)?\s+Wrath|Fiery\s+Wrath|Frozen\s+Wrath|Arcane\s+Wrath|Holy\s+Wrath|(?:Fire|Frost|Nature|Shadow|Arcane)\s+Resistance|Resistance|Defense|Protection|Power|Striking|Sorcery|Regeneration|Blocking|Eluding|Marksmanship|Retribution|Precision)"""

    private val englishRandomSuffixRegex = Regex("""\s+($englishRandomSuffixBody)$""", RegexOption.IGNORE_CASE)
    private val exactEnglishRandomSuffixRegex = Regex("""^($englishRandomSuffixBody)$""", RegexOption.IGNORE_CASE)

    private fun unwrapParenthesizedSuffix(rawName: String): Pair<String, String>? {
        val match = trailingParenthesizedSuffixRegex.matchEntire(rawName.trim()) ?: return null
        val basePart = match.groupValues[1].trim()
        val inner = match.groupValues[2].trim()
        if (basePart.isBlank() || inner.isBlank()) return null
        return basePart to inner
    }

    /**
     * Strips any repeated trailing occurrence of the same verified suffix (e.g.
     * `"Merc Sword of the Owl"` or `"Merc Sword (der Eule)"` when [canonicalSuffix] is `"of the Owl"`).
     */
    private fun normalizeBaseWithoutTrailingSuffix(base: String, canonicalSuffix: String): String {
        var current = base.trim()
        while (true) {
            val paren = unwrapParenthesizedSuffix(current)
            if (paren != null) {
                val innerCanonical = RandomSuffixResolver.matchExactSuffixLabel(paren.second)
                if (innerCanonical != null && innerCanonical.equals(canonicalSuffix, ignoreCase = true)) {
                    current = paren.first
                    continue
                }
            }
            val split = RandomSuffixResolver.splitBaseNameAndSuffix(current)
            if (split != null && split.second.equals(canonicalSuffix, ignoreCase = true)) {
                current = split.first
                continue
            }
            break
        }
        return current
    }

    /**
     * Normalizes a trailing suffix segment (bare, parenthesized, or repeated identical verified
     * suffixes like `"(der Eule)"`, `"der Eule"`, `"of the Owl of the Owl"`, or `"of the Owl (der Eule)"`)
     * to its single canonical English suffix via [RandomSuffixResolver].
     * Returns `null` for unknown suffixes or mixed distinct suffixes so they are preserved untouched.
     */
    private fun canonicalizeTrailingSuffixChain(rawSuffix: String): String? {
        var remaining = rawSuffix.trim()
        if (remaining.isBlank()) return null

        val unwrapped = if (
            remaining.startsWith("(") &&
            remaining.endsWith(")") &&
            remaining.length > 2 &&
            !remaining.substring(1, remaining.length - 1).contains('(') &&
            !remaining.substring(1, remaining.length - 1).contains(')')
        ) {
            remaining.substring(1, remaining.length - 1).trim()
        } else {
            remaining
        }

        RandomSuffixResolver.matchExactSuffixLabel(unwrapped)?.let { return it }

        var canonical: String? = null
        while (remaining.isNotBlank()) {
            val paren = unwrapParenthesizedSuffix(remaining)
            if (paren != null) {
                val innerCanonical = RandomSuffixResolver.matchExactSuffixLabel(paren.second)
                if (innerCanonical != null) {
                    if (canonical == null) {
                        canonical = innerCanonical
                        remaining = paren.first
                        continue
                    } else if (innerCanonical.equals(canonical, ignoreCase = true)) {
                        remaining = paren.first
                        continue
                    } else {
                        return null
                    }
                }
            }
            val split = RandomSuffixResolver.splitBaseNameAndSuffix(remaining)
            if (split != null) {
                val nextCanonical = split.second
                if (canonical == null) {
                    canonical = nextCanonical
                    remaining = split.first
                    continue
                } else if (nextCanonical.equals(canonical, ignoreCase = true)) {
                    remaining = split.first
                    continue
                } else {
                    return null
                }
            }
            val exactRemaining = RandomSuffixResolver.matchExactSuffixLabel(remaining)
            if (canonical != null && exactRemaining != null && exactRemaining.equals(canonical, ignoreCase = true)) {
                return canonical
            }
            return null
        }
        return canonical
    }

    internal fun extractLocalizedRandomSuffix(importedName: String, baseEnglishName: String): String? {
        // If the English base name itself already contains "of ..." (e.g. "Ring of Saviors"),
        // do not mistake the item's own title for a random suffix.
        val baseHasOf = baseEnglishName.contains(" of ", ignoreCase = true)
        if (!baseHasOf) {
            unwrapParenthesizedSuffix(importedName)?.let { (_, inner) ->
                if (RandomSuffixResolver.matchExactSuffixLabel(inner) != null) return inner
                if (exactGermanRandomSuffixRegex.matches(inner)) return inner
                if (exactEnglishRandomSuffixRegex.matches(inner)) return inner
            }
            germanRandomSuffixRegex.find(importedName)?.groupValues?.getOrNull(1)?.trim()?.let { suffix ->
                return suffix
            }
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
