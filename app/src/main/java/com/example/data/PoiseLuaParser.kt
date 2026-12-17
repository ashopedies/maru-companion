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
        return weightsByScale[name]
            ?: weightsByScale.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }

    fun secondaryWeights(): Map<String, Double>? {
        val name = second?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return weightsByScale[name]
            ?: weightsByScale.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
    }
}

data class PoiseParseResult(
    val characters: List<PoiseCharacterRecord> = emptyList(),
    val weightsByScale: Map<String, Map<String, Double>> = emptyMap(),
    val exportText: String? = null,
    val exportWeightsByScale: Map<String, Map<String, Double>> = emptyMap(),
    val weightsFromExportFallback: Boolean = false
) {
    fun resolvedWeightsByScale(): Map<String, Map<String, Double>> =
        if (weightsByScale.isNotEmpty()) weightsByScale else exportWeightsByScale

    /**
     * Exact normalized character lookup (never substring/prefix matching).
     * `"Drug"` never matches `"Drug Freeyth"`; `"Wita"` never matches `"Wita Pargur"`.
     */
    fun characterFor(hero: ForeverCharacter): PoiseCharacterRecord? =
        characters.firstOrNull { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = hero.name,
                entryClass = entry.wowClass,
                targetClass = hero.wowClass
            )
        }

    fun characterNamed(
        name: String,
        wowClass: WowClass? = null,
        realm: String? = null
    ): PoiseCharacterRecord? {
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val matches = characters.filter { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = name,
                entryClass = entry.wowClass,
                targetClass = wowClass
            )
        }
        if (matches.size <= 1 || normRealm.isEmpty()) return matches.firstOrNull()
        return matches.firstOrNull { entry ->
            entry.realmVariants.any { SavedVariablesIdentity.normalizeRealmKey(it) == normRealm }
        } ?: matches.firstOrNull()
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
 * Safely handles empty `weights = {}`, empty/missing `bank`, and optional `export` text while
 * keeping character spec scales (`scale`, `second`) strictly isolated per character.
 */
object PoiseLuaParser {

    fun parse(luaSource: String): PoiseParseResult {
        if (luaSource.isBlank()) return PoiseParseResult()
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): PoiseParseResult {
        val root = assignments["PoiseDB"] as? LuaValue.Table ?: return PoiseParseResult()

        val mergedChars = linkedMapOf<String, PoiseCharacterRecord>()
        val charsTable = root.table("chars") ?: root.table("characters") ?: root.table("Chars")
        if (charsTable != null && !charsTable.isEmpty()) {
            for ((rawKey, rawVal) in charsTable.entries()) {
                val charTable = rawVal as? LuaValue.Table ?: continue
                val parsed = parseCharacter(rawKey.toString(), charTable) ?: continue
                mergeCharacter(mergedChars, parsed)
            }
        }

        val parsedWeights = parseWeights(root.table("weights"))
        val exportText = parseExport(root.get("export"))
        val fallbackScale = mergedChars.values.firstNotNullOfOrNull { it.scale }
        val exportFallbackWeights = if (parsedWeights.isEmpty() && !exportText.isNullOrBlank()) {
            parseWeightsFromExportText(exportText, fallbackScale)
        } else {
            emptyMap()
        }

        return PoiseParseResult(
            characters = mergedChars.values.toList(),
            weightsByScale = parsedWeights,
            exportText = exportText,
            exportWeightsByScale = exportFallbackWeights,
            weightsFromExportFallback = parsedWeights.isEmpty() && exportFallbackWeights.isNotEmpty()
        )
    }

    private fun parseCharacter(
        rawKey: String,
        charTable: LuaValue.Table
    ): PoiseCharacterRecord? {
        val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(rawKey)
        val name = charTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: keyName.takeIf { it.isNotBlank() }
            ?: return null
        val realmVariants = linkedSetOf<String>().apply {
            charTable.string("realm")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            keyRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val canonicalRealm = SavedVariablesIdentity.pickCanonicalRealm(name, realmVariants)
        val classToken = SavedVariablesIdentity.normalizeClassToken(
            charTable.string("class") ?: charTable.string("className")
        )
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(charTable.int("classId"))
        val scale = charTable.string("scale")?.trim()?.takeIf { it.isNotEmpty() }
        val second = charTable.string("second")?.trim()?.takeIf { it.isNotEmpty() }
        val bankItems = parseBank(charTable.table("bank"))

        return PoiseCharacterRecord(
            key = buildKey(name, canonicalRealm, classToken ?: wowClass?.name),
            name = name,
            realm = canonicalRealm,
            realmVariants = realmVariants,
            classToken = classToken ?: wowClass?.name,
            wowClass = wowClass,
            scale = scale,
            second = second,
            bankItems = bankItems
        )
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
            val statSource = scaleTable.table("stats") ?: scaleTable.table("weights") ?: scaleTable
            val statMap = linkedMapOf<String, Double>()
            for ((statKey, statVal) in statSource.entries()) {
                val statName = statKey.toString().trim().takeIf { it.isNotEmpty() } ?: continue
                val weight = statVal.asDoubleOrNull() ?: continue
                statMap[statName] = weight
            }
            if (statMap.isNotEmpty()) {
                out[scaleName] = statMap
            }
        }
        return out
    }

    private fun parseExport(exportVal: LuaValue?): String? = when (exportVal) {
        is LuaValue.Str -> exportVal.value.trim().takeIf { it.isNotEmpty() }
        is LuaValue.Table -> {
            val lines = exportVal.entries()
                .mapNotNull { (_, v) -> (v as? LuaValue.Str)?.value?.trim()?.takeIf { it.isNotEmpty() } }
            lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
        }
        else -> null
    }

    private val PAWN_EXPORT_REGEX = Regex("""\(\s*Pawn\s*:\s*v\d+\s*:\s*"([^"]+)"\s*:\s*([^)]+)\)""", RegexOption.IGNORE_CASE)
    private val STAT_WEIGHT_TOKEN_REGEX = Regex("""([A-Za-z][A-Za-z0-9_+ ]*?)\s*[:=]\s*(-?\d+(?:\.\d+)?)""")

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

        val scaleName = fallbackScaleName?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyMap()
        val stats = parseStatTokens(exportText)
        if (stats.isNotEmpty()) {
            out[scaleName] = stats
        }
        return out
    }

    private fun parseStatTokens(raw: String): Map<String, Double> {
        val statMap = linkedMapOf<String, Double>()
        raw.split(',', ';', '\n').forEach { segment ->
            val pieces = if (segment.contains('=')) segment.split(':') else listOf(segment)
            pieces.forEach { piece ->
                val trimmed = piece.trim()
                if (trimmed.isEmpty()) return@forEach
                val m = STAT_WEIGHT_TOKEN_REGEX.find(trimmed) ?: return@forEach
                val key = m.groupValues[1].trim()
                val value = m.groupValues[2].toDoubleOrNull() ?: return@forEach
                if (key.isNotEmpty() && !key.equals("Class", ignoreCase = true) && !key.equals("Spec", ignoreCase = true)) {
                    statMap[key] = value
                }
            }
        }
        return statMap
    }

    private fun buildKey(name: String, realm: String?, classToken: String?): String {
        val normName = SavedVariablesIdentity.normalizeCharacterName(name)
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val normClass = SavedVariablesIdentity.normalizeClassToken(classToken).orEmpty().lowercase(Locale.ROOT)
        return listOf(normName, normRealm, normClass).joinToString("|")
    }

    private fun mergeCharacter(
        target: MutableMap<String, PoiseCharacterRecord>,
        incoming: PoiseCharacterRecord
    ) {
        val normName = SavedVariablesIdentity.normalizeCharacterName(incoming.name)
        val incomingRealms = incoming.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
        val matchKey = target.entries.firstOrNull { (_, existing) ->
            if (SavedVariablesIdentity.normalizeCharacterName(existing.name) != normName) return@firstOrNull false
            if (existing.wowClass != null && incoming.wowClass != null && existing.wowClass != incoming.wowClass) return@firstOrNull false
            val existingRealms = existing.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
            incomingRealms.isEmpty() || existingRealms.isEmpty() || incomingRealms.any { it in existingRealms }
        }?.key

        if (matchKey == null) {
            target[incoming.key] = incoming
            return
        }
        val prev = target.getValue(matchKey)
        val allRealms = prev.realmVariants + incoming.realmVariants
        val bestRealm = SavedVariablesIdentity.pickCanonicalRealm(prev.name, allRealms) ?: prev.realm ?: incoming.realm
        target[matchKey] = prev.copy(
            realm = bestRealm,
            realmVariants = allRealms,
            classToken = prev.classToken ?: incoming.classToken,
            wowClass = prev.wowClass ?: incoming.wowClass,
            scale = incoming.scale ?: prev.scale,
            second = incoming.second ?: prev.second,
            bankItems = if (incoming.bankItems.isNotEmpty()) incoming.bankItems else prev.bankItems
        )
    }
}
