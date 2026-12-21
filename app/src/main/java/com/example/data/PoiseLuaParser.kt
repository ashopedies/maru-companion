package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import java.util.Locale

data class PoiseCharacterBankAttribution(
    val characterKey: String,
    val characterName: String,
    val realm: String?,
    val count: Int
)

data class PoiseAccountBankEntry(
    val itemId: Int,
    val totalCount: Int,
    val byCharacter: Map<String, PoiseCharacterBankAttribution>
)

/**
 * Per-character Poise record.
 *
 * [scale] and [second] spec scales are strictly scoped to this character. [bankItems] can be
 * queried per character or aggregated account-wide with attribution via
 * [PoiseParseResult.accountBankSummary].
 */
data class PoiseCharacterRecord(
    val key: String,
    val name: String,
    val guid: String? = null,
    val realm: String? = null,
    val realmVariants: Set<String> = realm?.let { setOf(it) } ?: emptySet(),
    val classToken: String? = null,
    val wowClass: WowClass? = SavedVariablesIdentity.parseClassOrNull(classToken),
    val scale: String? = null,
    val second: String? = null,
    val bankItems: Map<Int, Int> = emptyMap()
)

data class PoiseProfileSnapshot(
    val characterId: String,
    val scale: String? = null,
    val second: String? = null,
    val weightsByScale: Map<String, Map<String, Double>> = emptyMap(),
    val weightsFromExportFallback: Boolean = false,
    val syncedAtMs: Long = 0L
) {
    fun primaryWeights(): Map<String, Double>? {
        val name = scale?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return findMatchingScaleEntry(name)?.value
    }

    fun secondaryWeights(): Map<String, Double>? {
        val name = second?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return findMatchingScaleEntry(name)?.value
    }

    /**
     * Resolves the active `(scaleName, statWeights)` entry for gear scoring and comparison.
     * - When [scale] is set, only matches [scale] (exact, case-insensitive, or normalized token match)
     *   so an unrelated alt's scale in [weightsByScale] is never applied by mistake.
     * - When [scale] is blank (weights-only import), prefers a match against [preferredSpec], then a
     *   single populated scale, then the first non-empty scale in [weightsByScale].
     */
    fun resolvedPrimaryScaleAndWeights(preferredSpec: String? = null): Pair<String, Map<String, Double>>? {
        if (weightsByScale.isEmpty()) return null
        val explicitScale = scale?.trim()?.takeIf { it.isNotEmpty() }
        if (explicitScale != null) {
            findMatchingScaleEntry(explicitScale)?.let { return it.key to it.value }
            // Poise uses scale = "auto" to mean "follow the character's active spec" rather than a
            // literal scale name. When weights come from PoiseDB.export (e.g. "Enhancement stat weights: ...")
            // or spec-keyed PoiseDB.weights, resolve "auto" against preferredSpec (or a single scale).
            if (explicitScale.equals("auto", ignoreCase = true)) {
                val specHint = preferredSpec?.trim()?.takeIf { it.isNotEmpty() }
                if (specHint != null) {
                    findMatchingScaleEntry(specHint)?.let { return it.key to it.value }
                    return null
                }
                val single = weightsByScale.entries.singleOrNull { it.value.isNotEmpty() }
                if (single != null) return single.key to single.value
            }
            return null
        }
        val specHint = preferredSpec?.trim()?.takeIf { it.isNotEmpty() }
        if (specHint != null) {
            findMatchingScaleEntry(specHint)?.let { return it.key to it.value }
        }
        val single = weightsByScale.entries.singleOrNull { it.value.isNotEmpty() }
        if (single != null) return single.key to single.value
        val firstNonEmpty = weightsByScale.entries.firstOrNull { it.value.isNotEmpty() }
        return firstNonEmpty?.let { it.key to it.value }
    }

    fun activeWeightsFingerprint(preferredSpec: String? = null): String {
        val (scaleName, stats) = resolvedPrimaryScaleAndWeights(preferredSpec) ?: return ""
        val sortedStats = stats.entries
            .filter { it.value.isFinite() }
            .sortedBy { it.key.trim().lowercase(Locale.ROOT) }
            .joinToString(",") { (k, v) ->
                "${k.trim().lowercase(Locale.ROOT)}=${String.format(Locale.US, "%.4f", v)}"
            }
        if (sortedStats.isEmpty()) return ""
        return "${scaleName.trim().lowercase(Locale.ROOT)}:$sortedStats"
    }

    private fun findMatchingScaleEntry(target: String): Map.Entry<String, Map<String, Double>>? {
        val populated = weightsByScale.entries.filter { it.value.isNotEmpty() }
        if (populated.isEmpty()) return null
        populated.firstOrNull { it.key == target }?.let { return it }
        populated.firstOrNull { it.key.equals(target, ignoreCase = true) }?.let { return it }
        val compactTarget = compactScaleKey(target)
        if (compactTarget.isNotEmpty()) {
            populated.firstOrNull { compactScaleKey(it.key) == compactTarget }?.let { return it }
        }
        val targetTokens = scaleTokens(target)
        if (targetTokens.isNotEmpty()) {
            populated.firstOrNull { entry ->
                val keyTokens = scaleTokens(entry.key)
                keyTokens.isNotEmpty() && (
                    keyTokens.all { it in targetTokens } || targetTokens.all { it in keyTokens }
                    )
            }?.let { return it }
        }
        return null
    }

    private fun compactScaleKey(raw: String): String =
        raw.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "")

    private fun scaleTokens(raw: String): Set<String> =
        raw.trim()
            .replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
            .lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
            .map { normalizeScaleToken(it) }
            .toSet()

    private fun normalizeScaleToken(token: String): String = when (token) {
        "enh", "enhance" -> "enhancement"
        "ele", "elem" -> "elemental"
        "resto" -> "restoration"
        "prot" -> "protection"
        "ret" -> "retribution"
        "bm" -> "beastmastery"
        "mm" -> "marksmanship"
        "surv" -> "survival"
        "aff" -> "affliction"
        "demo" -> "demonology"
        "destro" -> "destruction"
        "disc" -> "discipline"
        "sub" -> "subtlety"
        "bal" -> "balance"
        "mut", "assass" -> "assassination"
        else -> token
    }
}

data class PoiseParseResult(
    val characters: List<PoiseCharacterRecord> = emptyList(),
    val weightsByScale: Map<String, Map<String, Double>> = emptyMap(),
    val exportText: String? = null,
    val exportWeightsByScale: Map<String, Map<String, Double>> = emptyMap(),
    val weightsFromExportFallback: Boolean = false,
    val detectedTopLevelKeys: Set<String> = emptySet(),
    val weightsByCharacter: Map<String, Map<String, Map<String, Double>>> = emptyMap()
) {
    fun resolvedWeightsByScale(): Map<String, Map<String, Double>> {
        if (weightsByScale.isEmpty()) return exportWeightsByScale
        if (exportWeightsByScale.isEmpty()) return weightsByScale
        val merged = linkedMapOf<String, Map<String, Double>>()
        merged.putAll(weightsByScale)
        for ((scaleName, stats) in exportWeightsByScale) {
            val alreadyPresent = merged.keys.any { it.equals(scaleName, ignoreCase = true) }
            if (!alreadyPresent && stats.isNotEmpty()) {
                merged[scaleName] = stats
            }
        }
        return merged
    }

    fun resolvedWeightsFor(character: PoiseCharacterRecord?): Map<String, Map<String, Double>> {
        if (character != null) {
            val charWeights = weightsByCharacter[character.key]
            if (!charWeights.isNullOrEmpty()) return charWeights
        }
        val allWeights = resolvedWeightsByScale()
        val charClass = character?.wowClass ?: return allWeights
        return allWeights.filterKeys { scaleName ->
            val hinted = PoiseLuaParser.inferClassHintFromScale(scaleName)
            hinted == null || hinted == charClass
        }
    }

    fun isExportFallbackFor(character: PoiseCharacterRecord?): Boolean {
        if (character != null && !weightsByCharacter[character.key].isNullOrEmpty()) return false
        if (exportWeightsByScale.isEmpty()) return false
        if (weightsByScale.isEmpty()) return true
        val charScale = character?.scale?.trim()?.takeIf { it.isNotEmpty() }
        if (charScale != null && !charScale.equals("auto", ignoreCase = true)) {
            val inPrimary = weightsByScale.keys.any { it.equals(charScale, ignoreCase = true) }
            if (inPrimary) return false
        }
        return exportWeightsByScale.keys.any { expKey ->
            val hinted = PoiseLuaParser.inferClassHintFromScale(expKey)
            (character?.wowClass == null || hinted == null || hinted == character.wowClass) &&
                weightsByScale.keys.none { it.equals(expKey, ignoreCase = true) }
        }
    }

    /**
     * Character lookup for Poise profiles:
     * 1. Exact normalized character match (`SavedVariablesIdentity.matchesExactCharacter`).
     * 2. Safe first-token + matching-class fallback for multi-word Armory names (e.g. Poise key
     *    `"Drug"` with `SHAMAN` matches `"Drug Freeyth"` `SHAMAN`, never a different class or
     *    unrelated name, and never when multiple Poise entries match ambiguously).
     * 3. Nameless GUID-keyed fallback when class or unique ownership matches.
     */
    fun characterFor(hero: ForeverCharacter): PoiseCharacterRecord? =
        characterFor(hero, totalKnownCharacters = 1)

    fun characterFor(
        hero: ForeverCharacter,
        totalKnownCharacters: Int
    ): PoiseCharacterRecord? {
        val namedMatch = characters.firstOrNull { entry ->
            entry.name.isNotBlank() && SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = hero.name,
                entryClass = entry.wowClass,
                targetClass = hero.wowClass
            )
        }
        if (namedMatch != null) return namedMatch

        matchFirstTokenByClass(targetName = hero.name, targetClass = hero.wowClass)?.let { return it }

        val namelessEntries = characters.filter { it.name.isBlank() }
        if (namelessEntries.isEmpty()) return null

        val classMatched = namelessEntries.filter { it.wowClass == hero.wowClass }
        if (classMatched.size == 1) return classMatched.first()

        val classless = namelessEntries.filter { it.wowClass == null }
        if (classless.size == 1 && characters.size == 1 && totalKnownCharacters <= 1) {
            return classless.first()
        }
        val scaleHinted = classless.filter { entry ->
            PoiseLuaParser.inferClassHintFromScale(entry.scale) == hero.wowClass ||
                PoiseLuaParser.inferClassHintFromScale(entry.second) == hero.wowClass
        }
        if (scaleHinted.size == 1) return scaleHinted.first()

        return null
    }

    /**
     * Produces a concise diagnostic line explaining why a hero did not receive an active Poise
     * scale or stat weights after a successful `PoiseDB` sync.
     */
    fun diagnosticSummaryFor(hero: ForeverCharacter? = null, totalKnownCharacters: Int = 1): String {
        val weights = resolvedWeightsByScale()
        val matched = hero?.let { characterFor(it, totalKnownCharacters = totalKnownCharacters) }
        if (matched != null) {
            val matchedWeights = resolvedWeightsFor(matched)
            return when {
                matched.scale.isNullOrBlank() && matched.second.isNullOrBlank() && matchedWeights.isEmpty() ->
                    "Matched ${matched.name.ifBlank { hero.name }}, but PoiseDB has no scale or weights for them yet."
                matchedWeights.isEmpty() ->
                    "Matched ${matched.name.ifBlank { hero.name }} (${matched.scale ?: matched.second}), but PoiseDB.weights is empty."
                else ->
                    "Matched ${matched.name.ifBlank { hero.name }}, but scale '${matched.scale}' didn't match ${matchedWeights.keys.take(3).joinToString(", ")}."
            }
        }
        val charPreview = characters
            .take(3)
            .map { rec ->
                val label = rec.name.ifBlank { rec.guid?.take(14) ?: "unknown" }
                val cls = rec.wowClass?.name ?: rec.scale ?: rec.second
                if (!cls.isNullOrBlank()) "$label ($cls)" else label
            }
        val extraCharCount = (characters.size - charPreview.size).coerceAtLeast(0)
        val charsPart = if (charPreview.isNotEmpty()) {
            val suffix = if (extraCharCount > 0) " +$extraCharCount more" else ""
            "Found: ${charPreview.joinToString(", ")}$suffix"
        } else {
            val keyPreview = detectedTopLevelKeys.take(4).joinToString(", ")
            if (keyPreview.isNotEmpty()) "No chars found (keys: $keyPreview)" else "No chars found in PoiseDB"
        }
        val scalesPart = if (weights.isNotEmpty()) {
            val scaleList = weights.keys.take(3).joinToString(", ")
            val more = if (weights.size > 3) " +${weights.size - 3}" else ""
            "${weights.size} scale${if (weights.size == 1) "" else "s"}: $scaleList$more"
        } else if (!exportText.isNullOrBlank()) {
            "export text only (no parsed weights)"
        } else {
            "0 weight scales"
        }
        return "$charsPart · $scalesPart"
    }

    fun characterNamed(
        name: String,
        wowClass: WowClass? = null,
        realm: String? = null
    ): PoiseCharacterRecord? {
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val matches = characters.filter { entry ->
            entry.name.isNotBlank() && SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = name,
                entryClass = entry.wowClass,
                targetClass = wowClass
            )
        }
        if (matches.isNotEmpty()) {
            if (matches.size == 1 || normRealm.isEmpty()) return matches.first()
            return matches.firstOrNull { entry ->
                entry.realmVariants.any { SavedVariablesIdentity.normalizeRealmKey(it) == normRealm }
            } ?: matches.first()
        }
        if (wowClass != null) {
            return matchFirstTokenByClass(targetName = name, targetClass = wowClass, realm = realm)
        }
        return null
    }

    private fun matchFirstTokenByClass(
        targetName: String,
        targetClass: WowClass,
        realm: String? = null
    ): PoiseCharacterRecord? {
        val targetTokens = SavedVariablesIdentity.normalizeCharacterName(targetName.substringBefore('-'))
            .split(' ')
            .filter { it.isNotEmpty() }
        if (targetTokens.size < 2) return null
        val targetFirstToken = targetTokens.first()
        val prefixClassMatches = characters.filter { entry ->
            if (entry.name.isBlank() || entry.wowClass != targetClass) return@filter false
            val entryTokens = SavedVariablesIdentity.normalizeCharacterName(entry.name)
                .split(' ')
                .filter { it.isNotEmpty() }
            entryTokens.size == 1 && entryTokens.first() == targetFirstToken
        }
        if (prefixClassMatches.size == 1) return prefixClassMatches.first()
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        if (prefixClassMatches.size > 1 && normRealm.isNotEmpty()) {
            val realmNarrowed = prefixClassMatches.filter { entry ->
                entry.realmVariants.any { SavedVariablesIdentity.normalizeRealmKey(it) == normRealm }
            }
            if (realmNarrowed.size == 1) return realmNarrowed.first()
        }
        return null
    }

    /** Returns populated stat weights from `PoiseDB.weights` for [character]'s primary scale, or null when empty. */
    fun primaryWeightsFor(character: PoiseCharacterRecord): Map<String, Double>? {
        val scaleName = character.scale?.takeIf { it.isNotBlank() } ?: return null
        return weightsByScale[scaleName]
            ?: weightsByScale.entries.firstOrNull { it.key.equals(scaleName, ignoreCase = true) }?.value
    }

    /** Returns populated stat weights from `PoiseDB.weights` for [character]'s secondary scale, or null when empty. */
    fun secondaryWeightsFor(character: PoiseCharacterRecord): Map<String, Double>? {
        val scaleName = character.second?.takeIf { it.isNotBlank() } ?: return null
        return weightsByScale[scaleName]
            ?: weightsByScale.entries.firstOrNull { it.key.equals(scaleName, ignoreCase = true) }?.value
    }

    /** Aggregates optional `bank` item counts across characters with per-character attribution. */
    fun accountBankSummary(): Map<Int, PoiseAccountBankEntry> {
        val perItem = linkedMapOf<Int, MutableMap<String, PoiseCharacterBankAttribution>>()
        for (char in characters) {
            for ((itemId, count) in char.bankItems) {
                if (itemId <= 0 || count <= 0) continue
                perItem.getOrPut(itemId) { linkedMapOf() }[char.key] = PoiseCharacterBankAttribution(
                    characterKey = char.key,
                    characterName = char.name,
                    realm = char.realm,
                    count = count
                )
            }
        }
        return perItem.mapValues { (itemId, byChar) ->
            PoiseAccountBankEntry(
                itemId = itemId,
                totalCount = byChar.values.sumOf { it.count },
                byCharacter = byChar.toMap()
            )
        }
    }
}

/**
 * Parser for WoW: Forever **Poise** SavedVariables (`PoiseDB`).
 *
 * Safely handles empty `weights = {}`, empty/missing `bank`, GUID-keyed `chars[guid]` entries,
 * and optional `export` text while keeping character spec scales (`scale`, `second`) strictly
 * isolated per character.
 */
object PoiseLuaParser {

    private val WOW_PLAYER_GUID_REGEX = Regex("""^(?:Player-\d+-[0-9A-Za-f]+|0x[0-9A-Fa-f]{6,})$""", RegexOption.IGNORE_CASE)
    private val POISE_V1_EXPORT_REGEX = Regex("""^\s*PoiseV\d+\s*:\s*([^:=]+?)\s*:""", RegexOption.IGNORE_CASE)
    private val CHARACTER_FIELD_KEYS = setOf(
        "name", "charname", "character", "charactername", "playername", "player", "fullname", "unitname",
        "class", "classname", "classtoken", "classfile", "englishclass", "classid",
        "scale", "primaryscale", "activescale", "specscale", "currentscale", "selectedscale", "selected",
        "active", "current", "mainscale", "primaryspec", "activespec", "spec", "primary",
        "second", "secondary", "secondaryscale", "secondscale", "altscale", "offscale", "secondaryspec",
        "secondspec", "altspec", "alt", "offspec",
        "bank", "weights", "scales", "customscales"
    )
    private val SHAMAN_ABBREV_REGEX = Regex("""\b(?:enh|ele|elem)\b""")

    private fun isWowPlayerGuid(raw: String): Boolean = WOW_PLAYER_GUID_REGEX.matches(raw.trim())

    internal fun inferClassHintFromScale(rawScale: String?): WowClass? {
        val text = rawScale?.trim()
            ?.replace(Regex("(?<=[a-z])(?=[A-Z])"), " ")
            ?.lowercase(Locale.ROOT)
            ?.replace(Regex("[^a-z0-9]+"), " ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return when {
            "shaman" in text || "enhancement" in text || "elemental" in text || SHAMAN_ABBREV_REGEX.containsMatchIn(text) -> WowClass.SHAMAN
            "priest" in text || "discipline" in text || "shadow" in text -> WowClass.PRIEST
            "warrior" in text || "fury" in text || "arms" in text -> WowClass.WARRIOR
            "paladin" in text || "retribution" in text -> WowClass.PALADIN
            "hunter" in text || "beast mastery" in text || "marksmanship" in text || "survival" in text -> WowClass.HUNTER
            "rogue" in text || "assassination" in text || "subtlety" in text || "combat" in text -> WowClass.ROGUE
            "mage" in text || "arcane" in text || "frost" in text || "fire" in text -> WowClass.MAGE
            "warlock" in text || "affliction" in text || "demonology" in text || "destruction" in text -> WowClass.WARLOCK
            "druid" in text || "feral" in text || "balance" in text -> WowClass.DRUID
            else -> null
        }
    }

    fun parse(luaSource: String): PoiseParseResult {
        if (luaSource.isBlank()) return PoiseParseResult()
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): PoiseParseResult {
        val root = (assignments["PoiseDB"] as? LuaValue.Table)
            ?: (assignments.entries.firstOrNull { it.key.equals("PoiseDB", ignoreCase = true) }?.value as? LuaValue.Table)
            ?: return PoiseParseResult()

        val topLevelKeys = root.entries().map { it.key.toString() }.toSet()
        val mergedChars = linkedMapOf<String, PoiseCharacterRecord>()
        val weightsByChar = linkedMapOf<String, Map<String, Map<String, Double>>>()

        val charsTables = listOfNotNull(
            root.firstTable("chars", "characters", "char", "perChar", "perCharacter", "charScales"),
            root.firstTable("global")?.firstTable("chars", "characters", "char", "perChar", "perCharacter", "charScales")
        )
        for (charsTable in charsTables) {
            if (charsTable.isEmpty()) continue
            for ((rawKey, rawVal) in charsTable.entries()) {
                val entryTable = rawVal as? LuaValue.Table ?: continue
                collectCharacterEntries(
                    rawKey = rawKey.toString(),
                    entryTable = entryTable,
                    inheritedRealm = null,
                    mergedChars = mergedChars,
                    weightsByChar = weightsByChar,
                    depth = 0
                )
            }
        }

        val profilesTable = root.firstTable("profiles")
        val profileKeysTable = root.firstTable("profileKeys")
        if (profileKeysTable != null && !profileKeysTable.isEmpty()) {
            for ((rawKey, rawVal) in profileKeysTable.entries()) {
                val rawStr = extractScaleString(rawVal) ?: continue
                val profileObj = profilesTable?.firstTable(rawStr)
                val scale = if (profileObj != null) {
                    profileObj.firstScaleString(
                        "scale", "primaryScale", "activeScale", "specScale", "currentScale",
                        "selectedScale", "selected", "active", "current", "mainScale",
                        "primarySpec", "activeSpec", "spec", "primary"
                    ) ?: rawStr
                } else {
                    rawStr
                }
                val second = profileObj?.firstScaleString(
                    "second", "secondary", "secondaryScale", "secondScale",
                    "altScale", "offScale", "secondarySpec", "secondSpec", "altSpec", "alt", "offspec"
                )
                val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(rawKey.toString())
                if (keyName.isBlank() || isWowPlayerGuid(rawKey.toString())) continue
                val realmVariants = keyRealm?.let { setOf(it) } ?: emptySet()
                val canonicalRealm = SavedVariablesIdentity.pickCanonicalRealm(keyName, realmVariants)
                val charKey = mergeCharacter(
                    mergedChars,
                    PoiseCharacterRecord(
                        key = buildKey(keyName, canonicalRealm, null, null),
                        name = keyName,
                        realm = canonicalRealm,
                        realmVariants = realmVariants,
                        scale = scale,
                        second = second
                    )
                )
                val profileWeights = parseWeights(profileObj?.firstTable("weights", "scales", "customScales", "statWeights"))
                if (profileWeights.isNotEmpty()) {
                    weightsByChar[charKey] = profileWeights
                }
            }
        }

        val rootScale = root.firstScaleString(
            "scale", "activeScale", "primaryScale", "specScale", "currentScale", "selectedScale", "selected", "active", "current"
        )
        val rootSecond = root.firstScaleString(
            "second", "secondary", "secondaryScale", "secondScale", "altScale", "offScale", "secondarySpec", "secondSpec", "altSpec"
        )
        if (mergedChars.size == 1 && (rootScale != null || rootSecond != null)) {
            val onlyKey = mergedChars.keys.first()
            val only = mergedChars.getValue(onlyKey)
            if (only.scale == null || only.second == null) {
                mergedChars[onlyKey] = only.copy(
                    scale = only.scale ?: rootScale,
                    second = only.second ?: rootSecond
                )
            }
        } else if (mergedChars.isEmpty() && (rootScale != null || rootSecond != null)) {
            mergedChars["__root__"] = PoiseCharacterRecord(
                key = "__root__",
                name = "",
                guid = "__root__",
                scale = rootScale,
                second = rootSecond
            )
        }

        val weightsTable = root.firstTable("weights", "scales", "customScales", "statWeights")
            ?: root.firstTable("global")?.firstTable("weights", "scales", "customScales", "statWeights")
            ?: profilesTable?.entries()?.firstNotNullOfOrNull { (_, v) ->
                (v as? LuaValue.Table)?.firstTable("weights", "scales", "customScales", "statWeights")
            }
        val parsedWeights = parseWeights(weightsTable)
        val exportText = parseExport(root.firstValue("export"))
        val fallbackScale = mergedChars.values.firstNotNullOfOrNull { it.scale } ?: rootScale
        val exportFallbackWeights = if (!exportText.isNullOrBlank()) {
            parseWeightsFromExportText(exportText, fallbackScale)
        } else {
            emptyMap()
        }
        val usedExportFallback = exportFallbackWeights.isNotEmpty() && (
            parsedWeights.isEmpty() ||
                exportFallbackWeights.keys.any { expKey ->
                    parsedWeights.keys.none { it.equals(expKey, ignoreCase = true) }
                }
            )

        return PoiseParseResult(
            characters = mergedChars.values.toList(),
            weightsByScale = parsedWeights,
            exportText = exportText,
            exportWeightsByScale = exportFallbackWeights,
            weightsFromExportFallback = usedExportFallback,
            detectedTopLevelKeys = topLevelKeys,
            weightsByCharacter = weightsByChar
        )
    }

    private fun isCharacterRecordTable(table: LuaValue.Table): Boolean =
        table.entries().any { (k, _) -> k.toString().lowercase(Locale.ROOT) in CHARACTER_FIELD_KEYS }

    private fun collectCharacterEntries(
        rawKey: String,
        entryTable: LuaValue.Table,
        inheritedRealm: String?,
        mergedChars: MutableMap<String, PoiseCharacterRecord>,
        weightsByChar: MutableMap<String, Map<String, Map<String, Double>>>,
        depth: Int
    ) {
        if (entryTable.isEmpty()) return
        if (isCharacterRecordTable(entryTable) || depth >= 2) {
            val parsed = parseCharacter(rawKey, entryTable, inheritedRealm) ?: return
            val mergedKey = mergeCharacter(mergedChars, parsed)
            val charWeights = parseWeights(entryTable.firstTable("weights", "scales", "customScales", "statWeights"))
            if (charWeights.isNotEmpty()) {
                weightsByChar[mergedKey] = charWeights
            }
            return
        }
        // Nested Realm -> Character (or Faction -> Realm -> Character) structure
        val childRealm = rawKey.trim().takeIf { it.isNotEmpty() && !isWowPlayerGuid(it) } ?: inheritedRealm
        for ((subKey, subVal) in entryTable.entries()) {
            val subTable = subVal as? LuaValue.Table ?: continue
            collectCharacterEntries(
                rawKey = subKey.toString(),
                entryTable = subTable,
                inheritedRealm = childRealm,
                mergedChars = mergedChars,
                weightsByChar = weightsByChar,
                depth = depth + 1
            )
        }
    }

    private fun parseCharacter(
        rawKey: String,
        charTable: LuaValue.Table,
        inheritedRealm: String? = null
    ): PoiseCharacterRecord? {
        val trimmedKey = rawKey.trim()
        val keyIsGuid = isWowPlayerGuid(trimmedKey)
        val explicitNameRaw = charTable.firstString(
            "name", "charName", "character", "characterName", "playerName", "player", "fullName", "unitName"
        )
        val (splitExplicitName, splitExplicitRealm) = if (explicitNameRaw != null && explicitNameRaw.contains('-')) {
            SavedVariablesIdentity.splitCharacterRealmKey(explicitNameRaw)
        } else {
            explicitNameRaw to null
        }
        val (keyName, keyRealm) = if (keyIsGuid) "" to null else SavedVariablesIdentity.splitCharacterRealmKey(trimmedKey)

        val name = splitExplicitName?.trim()?.takeIf { it.isNotEmpty() }
            ?: keyName.takeIf { it.isNotBlank() }
            ?: ""

        val realmVariants = linkedSetOf<String>().apply {
            charTable.firstString("realm", "realmName", "server")?.let { add(it) }
            splitExplicitRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
            keyRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
            inheritedRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val canonicalRealm = if (name.isNotBlank()) SavedVariablesIdentity.pickCanonicalRealm(name, realmVariants) else realmVariants.firstOrNull()
        val classToken = SavedVariablesIdentity.normalizeClassToken(
            charTable.firstString("class", "className", "classToken", "classFile", "englishClass")
        )
        val classIdVal = charTable.firstInt("classId", "classID", "class")
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(classIdVal)
        val scale = charTable.firstScaleString(
            "scale", "primaryScale", "activeScale", "specScale", "currentScale",
            "selectedScale", "selected", "active", "current", "mainScale",
            "primarySpec", "activeSpec", "spec", "primary"
        )
        val second = charTable.firstScaleString(
            "second", "secondary", "secondaryScale", "secondScale",
            "altScale", "offScale", "secondarySpec", "secondSpec", "altSpec", "alt", "offspec"
        )
        val bankItems = parseBank(charTable.firstTable("bank"))

        if (name.isBlank() && (!keyIsGuid || (scale == null && second == null && bankItems.isEmpty()))) {
            return null
        }

        val guid = trimmedKey.takeIf { keyIsGuid }
        return PoiseCharacterRecord(
            key = buildKey(name, canonicalRealm, classToken ?: wowClass?.name, guid),
            name = name,
            guid = guid,
            realm = canonicalRealm,
            realmVariants = realmVariants,
            classToken = classToken ?: wowClass?.name,
            wowClass = wowClass,
            scale = scale,
            second = second,
            bankItems = bankItems
        )
    }

    private fun LuaValue.Table.firstValue(vararg keys: String): LuaValue? {
        for (k in keys) {
            get(k)?.let { return it }
        }
        for (k in keys) {
            entries().firstOrNull { (entryKey, _) ->
                entryKey.toString().equals(k, ignoreCase = true)
            }?.value?.let { return it }
        }
        return null
    }

    private fun LuaValue.Table.firstString(vararg keys: String): String? =
        (firstValue(*keys) as? LuaValue.Str)?.value?.trim()?.takeIf { it.isNotEmpty() }

    private fun LuaValue.Table.firstInt(vararg keys: String): Int? =
        firstValue(*keys)?.asIntOrNull()

    private fun LuaValue.Table.firstTable(vararg keys: String): LuaValue.Table? =
        firstValue(*keys) as? LuaValue.Table

    private fun LuaValue.Table.firstScaleString(vararg keys: String): String? =
        extractScaleString(firstValue(*keys))

    private fun extractScaleString(value: LuaValue?): String? = when (value) {
        is LuaValue.Str -> value.value.trim().takeIf { it.isNotEmpty() }
        is LuaValue.Table -> value.firstString("name", "scale", "label", "title", "id")
        else -> null
    }

    private fun parseBank(bankTable: LuaValue.Table?): Map<Int, Int> {
        if (bankTable == null || bankTable.isEmpty()) return emptyMap()
        val counts = linkedMapOf<Int, Int>()
        for ((k, v) in bankTable.entries()) {
            val keyId = k.asIntOrNull()
            when (v) {
                is LuaValue.Num -> {
                    val qty = v.value.toInt()
                    if (keyId != null && keyId > 0 && qty > 0) {
                        counts[keyId] = (counts[keyId] ?: 0) + qty
                    }
                }
                is LuaValue.Table -> {
                    if (v.isEmpty()) continue
                    val parsedLink = SavedVariablesIdentity.parseWowItemLink(v.string("itemLink"))
                    val itemId = v.int("itemID")
                        ?: v.int("itemId")
                        ?: v.int("id")
                        ?: parsedLink?.itemId
                        ?: keyId
                        ?: 0
                    val qty = (v.int("itemCount") ?: v.int("count") ?: 1)
                    if (itemId > 0 && qty > 0) {
                        counts[itemId] = (counts[itemId] ?: 0) + qty
                    }
                }
                else -> Unit
            }
        }
        return counts
    }

    private fun parseWeights(weightsTable: LuaValue.Table?): Map<String, Map<String, Double>> {
        if (weightsTable == null || weightsTable.isEmpty()) return emptyMap()
        val out = linkedMapOf<String, Map<String, Double>>()
        for ((scaleKey, scaleVal) in weightsTable.entries()) {
            val scaleName = scaleKey.toString().trim().takeIf { it.isNotEmpty() } ?: continue
            val scaleTable = scaleVal as? LuaValue.Table ?: continue
            if (scaleTable.isEmpty()) continue
            val explicitSource = scaleTable.firstTable("stats", "weights", "values", "statWeights")
            if (explicitSource != null) {
                val statMap = extractNumericStatMap(explicitSource)
                if (statMap.isNotEmpty()) out[scaleName] = statMap
                continue
            }
            // Handle class-nested weights tables, e.g. weights["SHAMAN"]["Enhancement"] = { Strength = 1.9 }
            // even if sibling numeric metadata (e.g. version = 2) exists alongside nested scale tables.
            val nestedOut = linkedMapOf<String, Map<String, Double>>()
            for ((innerKey, innerVal) in scaleTable.entries()) {
                val innerName = innerKey.toString().trim().takeIf { it.isNotEmpty() } ?: continue
                val innerTable = innerVal as? LuaValue.Table ?: continue
                val innerSource = innerTable.firstTable("stats", "weights", "values", "statWeights") ?: innerTable
                val innerStats = extractNumericStatMap(innerSource)
                if (innerStats.isNotEmpty()) {
                    nestedOut[innerName] = innerStats
                }
            }
            if (nestedOut.isNotEmpty()) {
                out.putAll(nestedOut)
            } else {
                val statMap = extractNumericStatMap(scaleTable)
                if (statMap.isNotEmpty()) out[scaleName] = statMap
            }
        }
        return out
    }

    private fun extractNumericStatMap(source: LuaValue.Table): Map<String, Double> {
        val statMap = linkedMapOf<String, Double>()
        for ((statKey, statVal) in source.entries()) {
            val statName = statKey.toString().trim().takeIf { it.isNotEmpty() } ?: continue
            val weight = statVal.asDoubleOrNull() ?: continue
            statMap[statName] = weight
        }
        return statMap
    }

    private fun parseExport(exportVal: LuaValue?, depth: Int = 0): String? = when (exportVal) {
        is LuaValue.Str -> exportVal.value.trim().takeIf { it.isNotEmpty() }
        is LuaValue.Table -> {
            if (depth > 3) {
                null
            } else {
                val lines = exportVal.entries()
                    .mapNotNull { (_, v) -> parseExport(v, depth + 1) }
                lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
            }
        }
        else -> null
    }

    private val PAWN_EXPORT_REGEX = Regex("""\(\s*Pawn\s*:\s*v\d+\s*:\s*"([^"]+)"\s*:\s*([^)]+)\)""", RegexOption.IGNORE_CASE)
    private val POISE_STAT_WEIGHTS_LINE_REGEX = Regex(
        """^\s*[-*•]?\s*([A-Za-z][A-Za-z0-9 _/\-()]*?)\s+stat\s+weights\s*:\s*(.+?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val POISE_UNNAMED_STAT_WEIGHTS_LINE_REGEX = Regex(
        """^\s*[-*•]?\s*stat\s+weights\s*:\s*(.+?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val STAT_WEIGHT_TOKEN_REGEX = Regex("""([A-Za-z][A-Za-z0-9_+%/\- ]*?)\s*[:=]\s*(-?\d+(?:\.\d+)?)""")
    private val COMPACT_EQ_PAIR_REGEX = Regex("""([A-Za-z][A-Za-z0-9_+%/\-]*)\s*=\s*(-?\d+(?:\.\d+)?)""")
    private val SPACE_SEPARATED_WEIGHT_REGEX = Regex("""^([A-Za-z][A-Za-z0-9_+%/\- ]*?)\s+(-?\d+(?:\.\d+)?)$""")

    private fun parseWeightsFromExportText(
        exportText: String,
        fallbackScaleName: String?
    ): Map<String, Map<String, Double>> {
        val out = linkedMapOf<String, Map<String, Double>>()
        val pawnMatches = PAWN_EXPORT_REGEX.findAll(exportText).toList()
        if (pawnMatches.isNotEmpty()) {
            for (match in pawnMatches) {
                val scaleName = match.groupValues[1].trim()
                val body = match.groupValues[2]
                val stats = parseStatTokens(body)
                if (scaleName.isNotEmpty() && stats.isNotEmpty()) {
                    out[scaleName] = stats
                }
            }
            if (out.isNotEmpty()) return out
        }

        // Real PoiseDB.export format: "<ScaleName> stat weights: Strength 1, Agility 0.6, Hit % 10, ..."
        exportText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            val namedMatch = POISE_STAT_WEIGHTS_LINE_REGEX.find(line)
            if (namedMatch != null) {
                val scaleName = namedMatch.groupValues[1].trim()
                val body = namedMatch.groupValues[2].trim()
                val stats = parseStatTokens(body, allowSpaceSeparated = true)
                if (scaleName.isNotEmpty() && stats.isNotEmpty()) {
                    out[scaleName] = stats
                }
                return@forEach
            }
            val unnamedMatch = POISE_UNNAMED_STAT_WEIGHTS_LINE_REGEX.find(line)
            if (unnamedMatch != null) {
                val scaleName = fallbackScaleName?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
                val body = unnamedMatch.groupValues[1].trim()
                val stats = parseStatTokens(body, allowSpaceSeparated = true)
                if (stats.isNotEmpty()) {
                    out[scaleName] = stats
                }
            }
        }
        if (out.isNotEmpty()) return out

        val scaleName = fallbackScaleName?.trim()?.takeIf { it.isNotEmpty() }
            ?: POISE_V1_EXPORT_REGEX.find(exportText)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return emptyMap()
        val stats = parseStatTokens(exportText)
        if (stats.isNotEmpty()) {
            out[scaleName] = stats
        }
        return out
    }

    private fun parseStatTokens(
        raw: String,
        allowSpaceSeparated: Boolean = false
    ): Map<String, Double> {
        val statMap = linkedMapOf<String, Double>()
        raw.split(',', ';', '\n').forEach { segment ->
            val pieces = if (segment.contains('=')) segment.split(':') else listOf(segment)
            pieces.forEach { piece ->
                val trimmed = piece.trim().trimEnd('.')
                if (trimmed.isEmpty()) return@forEach
                val matches = when {
                    trimmed.count { it == '=' } > 1 -> COMPACT_EQ_PAIR_REGEX.findAll(trimmed).toList()
                    trimmed.contains(':') || trimmed.contains('=') -> listOfNotNull(STAT_WEIGHT_TOKEN_REGEX.find(trimmed))
                    allowSpaceSeparated -> listOfNotNull(SPACE_SEPARATED_WEIGHT_REGEX.find(trimmed))
                    else -> emptyList()
                }
                matches.forEach { m ->
                    val key = m.groupValues[1].trim()
                    val value = m.groupValues[2].toDoubleOrNull() ?: return@forEach
                    if (key.isNotEmpty() && !key.equals("Class", ignoreCase = true) && !key.equals("Spec", ignoreCase = true)) {
                        statMap[key] = value
                    }
                }
            }
        }
        return statMap
    }

    private fun buildKey(
        name: String,
        realm: String?,
        classToken: String?,
        guid: String? = null
    ): String {
        val normName = SavedVariablesIdentity.normalizeCharacterName(name)
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val normClass = SavedVariablesIdentity.normalizeClassToken(classToken).orEmpty().lowercase(Locale.ROOT)
        return if (normName.isNotEmpty()) {
            listOf(normName, normRealm, normClass).joinToString("|")
        } else {
            "guid|${guid.orEmpty().lowercase(Locale.ROOT)}"
        }
    }

    private fun mergeCharacter(
        target: MutableMap<String, PoiseCharacterRecord>,
        incoming: PoiseCharacterRecord
    ): String {
        val normName = SavedVariablesIdentity.normalizeCharacterName(incoming.name)
        val incomingRealms = incoming.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
        val matchKey = target.entries.firstOrNull { (_, existing) ->
            if (normName.isEmpty() || existing.name.isBlank()) {
                return@firstOrNull existing.guid != null && existing.guid == incoming.guid
            }
            if (SavedVariablesIdentity.normalizeCharacterName(existing.name) != normName) return@firstOrNull false
            if (existing.wowClass != null && incoming.wowClass != null && existing.wowClass != incoming.wowClass) return@firstOrNull false
            val existingRealms = existing.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
            incomingRealms.isEmpty() || existingRealms.isEmpty() || incomingRealms.any { it in existingRealms }
        }?.key

        if (matchKey == null) {
            target[incoming.key] = incoming
            return incoming.key
        }
        val prev = target.getValue(matchKey)
        val allRealms = prev.realmVariants + incoming.realmVariants
        val bestRealm = if (prev.name.isNotBlank()) {
            SavedVariablesIdentity.pickCanonicalRealm(prev.name, allRealms) ?: prev.realm ?: incoming.realm
        } else {
            allRealms.firstOrNull() ?: prev.realm ?: incoming.realm
        }
        target[matchKey] = prev.copy(
            guid = prev.guid ?: incoming.guid,
            realm = bestRealm,
            realmVariants = allRealms,
            classToken = prev.classToken ?: incoming.classToken,
            wowClass = prev.wowClass ?: incoming.wowClass,
            scale = incoming.scale ?: prev.scale,
            second = incoming.second ?: prev.second,
            bankItems = if (incoming.bankItems.isNotEmpty()) incoming.bankItems else prev.bankItems
        )
        return matchKey
    }
}
