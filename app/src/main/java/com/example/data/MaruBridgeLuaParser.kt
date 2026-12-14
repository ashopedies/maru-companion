package com.example.data

import com.example.domain.CharacterProfessionEntry
import com.example.domain.ForeverCharacter
import com.example.domain.ScannedProfessionRecipes
import com.example.domain.ScannedRecipeReagent
import com.example.domain.ScannedTradeSkillRecipe
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.professionKey

data class MaruBridgeCharacterScan(
    val key: String,
    val name: String,
    val realm: String?,
    val region: WowRegion?,
    val faction: WowFaction?,
    val updatedAtEpochSec: Long,
    val recipesByProfession: Map<String, ScannedProfessionRecipes>,
    val professions: List<CharacterProfessionEntry> = emptyList(),
    val ownedMaterials: Map<Int, Int> = emptyMap(),
    val presentMaterialIds: Set<Int> = emptySet()
) {
    val totalRecipes: Int
        get() = recipesByProfession.values.sumOf { it.entries.size }

    val knownRecipeIds: Set<Int>
        get() = recipesByProfession.values
            .flatMap { it.entries }
            .filter { it.learned && it.craftedItemId > 0 }
            .map { it.craftedItemId }
            .toSet()
}

data class MaruBridgeParseResult(
    val rootTableName: String?,
    val characters: List<MaruBridgeCharacterScan>
) {
    fun bestMatchFor(character: ForeverCharacter?): MaruBridgeCharacterScan? {
        if (characters.isEmpty()) return null
        if (character == null) return characters.firstOrNull()
        val targetName = character.name.substringBefore('-').trim()
        val exactRegion = characters.firstOrNull { scan ->
            scan.name.substringBefore('-').trim().equals(targetName, ignoreCase = true) &&
                (scan.region == null || scan.region == character.region)
        }
        if (exactRegion != null) return exactRegion
        val nameOnly = characters.firstOrNull { scan ->
            scan.name.substringBefore('-').trim().equals(targetName, ignoreCase = true)
        }
        return nameOnly ?: characters.singleOrNull()
    }
}

object MaruBridgeLuaParser {

    fun parse(luaSource: String): MaruBridgeParseResult {
        if (luaSource.isBlank()) return MaruBridgeParseResult(rootTableName = null, characters = emptyList())
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        if (assignments.isEmpty()) return MaruBridgeParseResult(rootTableName = null, characters = emptyList())

        val preferredKey = assignments.keys.firstOrNull { it == "MaruBridgeDB" }
            ?: assignments.keys.firstOrNull { it.contains("MaruBridge", ignoreCase = true) }
            ?: assignments.keys.first()
        val rootTable = assignments[preferredKey] as? LuaValue.Table
            ?: return MaruBridgeParseResult(rootTableName = preferredKey, characters = emptyList())

        val characters = mutableListOf<MaruBridgeCharacterScan>()
        for ((rawKey, rawCharVal) in rootTable.entries()) {
            val charTable = rawCharVal as? LuaValue.Table ?: continue
            val charKey = rawKey.toString()
            val name = charTable.string("name")?.takeIf { it.isNotBlank() }
                ?: charKey.substringBefore('-').takeIf { it.isNotBlank() }
                ?: continue
            val realm = charTable.string("realm")?.takeIf { it.isNotBlank() }
                ?: charKey.substringAfter('-', "").takeIf { it.isNotBlank() }
            val region = charTable.string("region")?.let { rawReg ->
                when (rawReg.trim().uppercase()) {
                    "EU" -> WowRegion.EU
                    "US" -> WowRegion.US
                    else -> null
                }
            }
            val faction = charTable.string("faction")?.let { rawFaction ->
                when {
                    rawFaction.equals("Alliance", ignoreCase = true) -> WowFaction.ALLIANCE
                    rawFaction.equals("Horde", ignoreCase = true) -> WowFaction.HORDE
                    else -> null
                }
            }
            val updatedAt = charTable.long("updatedAt") ?: 0L

            val recipesByProf = linkedMapOf<String, ScannedProfessionRecipes>()
            val recipesTable = charTable.table("recipes")
            if (recipesTable != null) {
                for ((profKeyRaw, profVal) in recipesTable.entries()) {
                    val profTable = profVal as? LuaValue.Table ?: continue
                    val profName = profKeyRaw.toString().trim().takeIf { it.isNotBlank() } ?: continue
                    val parsedProf = parseProfessionRecipes(profName, profTable)
                    recipesByProf[profName] = parsedProf
                }
            }

            val explicitProfessions = parseExplicitProfessions(charTable.table("professions"))
            val derivedProfessions = recipesByProf.values.map { scan ->
                CharacterProfessionEntry(
                    name = scan.profession,
                    skillLevel = scan.skill.coerceIn(1, 300)
                )
            }
            val mergedProfessions = (explicitProfessions + derivedProfessions)
                .associateBy { professionKey(it.name) }
                .values
                .toList()

            val (materials, presentMaterials) = parseMaterials(
                table = charTable.table("materials") ?: charTable.table("items"),
                presentTable = charTable.table("presentMaterials")
            )

            characters += MaruBridgeCharacterScan(
                key = charKey,
                name = name,
                realm = realm,
                region = region,
                faction = faction,
                updatedAtEpochSec = updatedAt,
                recipesByProfession = recipesByProf,
                professions = mergedProfessions,
                ownedMaterials = materials,
                presentMaterialIds = presentMaterials - materials.keys
            )
        }

        return MaruBridgeParseResult(
            rootTableName = preferredKey,
            characters = characters
        )
    }

    private fun parseProfessionRecipes(
        profName: String,
        table: LuaValue.Table
    ): ScannedProfessionRecipes {
        val skill = table.int("skill") ?: 0
        val maxSkill = table.int("maxSkill") ?: 0
        val scannedAt = table.long("scannedAt") ?: 0L
        val rawEntries = table.table("entries")
        val entries = mutableListOf<ScannedTradeSkillRecipe>()
        if (rawEntries != null) {
            for (itemVal in rawEntries.arrayValues()) {
                val entryTable = itemVal as? LuaValue.Table ?: continue
                val recipeName = entryTable.string("name")?.trim().orEmpty()
                if (recipeName.isBlank()) continue
                val difficulty = entryTable.string("difficulty")?.trim()?.lowercase().orEmpty()
                    .ifBlank { if (entryTable.bool("learned") == true) "easy" else "unavailable" }
                val learned = entryTable.bool("learned")
                    ?: (difficulty in setOf("optimal", "medium", "easy", "trivial"))
                val craftedItemId = entryTable.int("craftedItemId")?.coerceAtLeast(0) ?: 0
                val minMade = (entryTable.int("minMade") ?: 1).coerceAtLeast(1)
                val maxMade = (entryTable.int("maxMade") ?: minMade).coerceAtLeast(minMade)
                val reagents = mutableListOf<ScannedRecipeReagent>()
                val reagentsTable = entryTable.table("reagents")
                if (reagentsTable != null) {
                    for (rVal in reagentsTable.arrayValues()) {
                        val rTable = rVal as? LuaValue.Table ?: continue
                        val rId = rTable.int("id")?.coerceAtLeast(0) ?: 0
                        val rName = rTable.string("name")?.trim().orEmpty()
                        val rCount = (rTable.int("count") ?: 1).coerceAtLeast(1)
                        if (rId > 0 || rName.isNotBlank()) {
                            reagents += ScannedRecipeReagent(
                                id = rId,
                                name = rName,
                                count = rCount
                            )
                        }
                    }
                }
                entries += ScannedTradeSkillRecipe(
                    name = recipeName,
                    learned = learned,
                    difficulty = difficulty,
                    craftedItemId = craftedItemId,
                    minMade = minMade,
                    maxMade = maxMade,
                    reagents = reagents
                )
            }
        }
        val learnedCount = table.int("learnedCount") ?: entries.count { it.learned }
        val unlearnedCount = table.int("unlearnedCount") ?: entries.count { !it.learned }
        return ScannedProfessionRecipes(
            profession = profName,
            skill = skill,
            maxSkill = maxSkill,
            scannedAtEpochSec = scannedAt,
            learnedCount = learnedCount,
            unlearnedCount = unlearnedCount,
            entries = entries
        )
    }

    private fun parseExplicitProfessions(table: LuaValue.Table?): List<CharacterProfessionEntry> {
        if (table == null) return emptyList()
        val out = mutableListOf<CharacterProfessionEntry>()
        for ((k, v) in table.entries()) {
            when (v) {
                is LuaValue.Num -> {
                    val name = k.toString().trim()
                    if (name.isNotBlank()) {
                        out += CharacterProfessionEntry(name, v.value.toInt().coerceIn(1, 300))
                    }
                }
                is LuaValue.Table -> {
                    val name = v.string("name")?.takeIf { it.isNotBlank() } ?: k.toString().takeIf { it.isNotBlank() }
                    val skill = v.int("skill") ?: v.int("skillLevel") ?: 1
                    if (!name.isNullOrBlank()) {
                        out += CharacterProfessionEntry(name, skill.coerceIn(1, 300))
                    }
                }
                else -> Unit
            }
        }
        return out
    }

    private fun parseMaterials(
        table: LuaValue.Table?,
        presentTable: LuaValue.Table? = null
    ): Pair<Map<Int, Int>, Set<Int>> {
        val exact = linkedMapOf<Int, Int>()
        val present = linkedSetOf<Int>()
        if (table != null) {
            for ((k, v) in table.entries()) {
                val keyId = when (k) {
                    is LuaKey.NumKey -> k.value.toInt()
                    is LuaKey.StrKey -> k.value.toIntOrNull() ?: 0
                }
                when (v) {
                    is LuaValue.Num -> {
                        if (keyId > 0 && v.value.toInt() > 0) {
                            exact[keyId] = v.value.toInt()
                        } else if (v.value.toInt() > 0) {
                            present += v.value.toInt()
                        }
                    }
                    is LuaValue.Bool -> {
                        if (v.value && keyId > 0) {
                            present += keyId
                        }
                    }
                    else -> Unit
                }
            }
        }
        if (presentTable != null) {
            for ((k, v) in presentTable.entries()) {
                val keyId = when (k) {
                    is LuaKey.NumKey -> k.value.toInt()
                    is LuaKey.StrKey -> k.value.toIntOrNull() ?: 0
                }
                when (v) {
                    is LuaValue.Bool -> if (v.value && keyId > 0) present += keyId
                    is LuaValue.Num -> {
                        val id = if (keyId > 0 && v.value.toInt() == 1) keyId else v.value.toInt()
                        if (id > 0) present += id
                    }
                    else -> Unit
                }
            }
        }
        return exact to (present - exact.keys)
    }
}

private sealed interface LuaKey {
    data class StrKey(val value: String) : LuaKey {
        override fun toString(): String = value
    }

    data class NumKey(val value: Long) : LuaKey {
        override fun toString(): String = value.toString()
    }
}

private sealed interface LuaValue {
    data class Str(val value: String) : LuaValue
    data class Num(val value: Double) : LuaValue
    data class Bool(val value: Boolean) : LuaValue
    object Nil : LuaValue
    class Table(
        private val map: LinkedHashMap<LuaKey, LuaValue>,
        private val array: List<LuaValue>
    ) : LuaValue {
        fun entries(): Set<Map.Entry<LuaKey, LuaValue>> = map.entries
        fun arrayValues(): List<LuaValue> = array
        fun get(key: String): LuaValue? = map[LuaKey.StrKey(key)]
        fun string(key: String): String? = (get(key) as? Str)?.value
        fun bool(key: String): Boolean? = (get(key) as? Bool)?.value
        fun int(key: String): Int? = (get(key) as? Num)?.value?.toInt()
        fun long(key: String): Long? = (get(key) as? Num)?.value?.toLong()
        fun table(key: String): Table? = get(key) as? Table
    }
}

private class LuaTableReader(private val src: String) {
    private var pos = 0

    fun parseTopLevelAssignments(): Map<String, LuaValue> {
        val result = linkedMapOf<String, LuaValue>()
        skipWhitespaceAndComments()
        while (pos < src.length) {
            if (peekStartsWith("local ") || peekStartsWith("local\t")) {
                pos += 5
                skipWhitespaceAndComments()
            }
            val ident = readIdentifierOrNull()
            if (ident == null) {
                pos++
                skipWhitespaceAndComments()
                continue
            }
            skipWhitespaceAndComments()
            if (pos < src.length && src[pos] == '=') {
                pos++
                skipWhitespaceAndComments()
                val value = readValue()
                result[ident] = value
            }
            skipWhitespaceAndComments()
            if (pos < src.length && (src[pos] == ';' || src[pos] == ',')) {
                pos++
                skipWhitespaceAndComments()
            }
        }
        return result
    }

    private fun readValue(): LuaValue {
        skipWhitespaceAndComments()
        if (pos >= src.length) return LuaValue.Nil
        val ch = src[pos]
        return when {
            ch == '{' -> readTable()
            ch == '"' || ch == '\'' -> LuaValue.Str(readQuotedString())
            ch == '[' && (peekLongBracketLevel() >= 0) -> LuaValue.Str(readLongString())
            ch.isDigit() || (ch == '-' && pos + 1 < src.length && (src[pos + 1].isDigit() || src[pos + 1] == '.')) ->
                readNumber()
            else -> {
                val ident = readIdentifierOrNull()
                when (ident) {
                    "true" -> LuaValue.Bool(true)
                    "false" -> LuaValue.Bool(false)
                    "nil", null -> LuaValue.Nil
                    else -> LuaValue.Str(ident)
                }
            }
        }
    }

    private fun readTable(): LuaValue.Table {
        pos++ // '{'
        val map = linkedMapOf<LuaKey, LuaValue>()
        val array = mutableListOf<LuaValue>()
        var nextArrayIndex = 1L

        while (pos < src.length) {
            skipWhitespaceAndComments()
            if (pos >= src.length) break
            if (src[pos] == '}') {
                pos++
                break
            }

            if (src[pos] == '[' && peekLongBracketLevel() < 0) {
                // [key] = value
                pos++ // '['
                skipWhitespaceAndComments()
                val rawKey = readValue()
                skipWhitespaceAndComments()
                if (pos < src.length && src[pos] == ']') pos++
                skipWhitespaceAndComments()
                if (pos < src.length && src[pos] == '=') pos++
                val value = readValue()
                val luaKey = when (rawKey) {
                    is LuaValue.Str -> LuaKey.StrKey(rawKey.value)
                    is LuaValue.Num -> {
                        val idx = rawKey.value.toLong()
                        if (idx == nextArrayIndex) {
                            array += value
                            nextArrayIndex++
                        }
                        LuaKey.NumKey(idx)
                    }
                    else -> LuaKey.StrKey(rawKey.toString())
                }
                if (value != LuaValue.Nil) {
                    map[luaKey] = value
                }
            } else {
                val savedPos = pos
                val ident = readIdentifierOrNull()
                if (ident != null) {
                    skipWhitespaceAndComments()
                    if (pos < src.length && src[pos] == '=') {
                        pos++ // '='
                        val value = readValue()
                        if (value != LuaValue.Nil) {
                            map[LuaKey.StrKey(ident)] = value
                        }
                    } else {
                        pos = savedPos
                        val value = readValue()
                        array += value
                        if (value != LuaValue.Nil) {
                            map[LuaKey.NumKey(nextArrayIndex)] = value
                        }
                        nextArrayIndex++
                    }
                } else {
                    val value = readValue()
                    array += value
                    if (value != LuaValue.Nil) {
                        map[LuaKey.NumKey(nextArrayIndex)] = value
                    }
                    nextArrayIndex++
                }
            }

            skipWhitespaceAndComments()
            if (pos < src.length && (src[pos] == ',' || src[pos] == ';')) {
                pos++
            }
        }
        return LuaValue.Table(map, array)
    }

    private fun readQuotedString(): String {
        val quote = src[pos++]
        val sb = StringBuilder()
        while (pos < src.length) {
            val ch = src[pos++]
            if (ch == quote) break
            if (ch == '\\' && pos < src.length) {
                val esc = src[pos++]
                when (esc) {
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    'a' -> sb.append('\u0007')
                    'b' -> sb.append('\b')
                    'f' -> sb.append('\u000C')
                    'v' -> sb.append('\u000B')
                    '\\', '"', '\'' -> sb.append(esc)
                    '\n', '\r' -> sb.append(esc)
                    in '0'..'9' -> {
                        var num = esc - '0'
                        var digits = 1
                        while (digits < 3 && pos < src.length && src[pos] in '0'..'9') {
                            num = num * 10 + (src[pos++] - '0')
                            digits++
                        }
                        sb.append(num.toChar())
                    }
                    else -> sb.append(esc)
                }
            } else {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun peekLongBracketLevel(): Int {
        if (pos >= src.length || src[pos] != '[') return -1
        var idx = pos + 1
        var eqCount = 0
        while (idx < src.length && src[idx] == '=') {
            eqCount++
            idx++
        }
        return if (idx < src.length && src[idx] == '[') eqCount else -1
    }

    private fun readLongString(): String {
        val level = peekLongBracketLevel()
        if (level < 0) return ""
        pos += 2 + level
        if (pos < src.length && src[pos] == '\r') pos++
        if (pos < src.length && src[pos] == '\n') pos++
        val closing = "]" + "=".repeat(level) + "]"
        val endIdx = src.indexOf(closing, pos)
        return if (endIdx < 0) {
            val rest = src.substring(pos)
            pos = src.length
            rest
        } else {
            val content = src.substring(pos, endIdx)
            pos = endIdx + closing.length
            content
        }
    }

    private fun readNumber(): LuaValue.Num {
        val start = pos
        if (src[pos] == '-') pos++
        if (pos + 1 < src.length && src[pos] == '0' && (src[pos + 1] == 'x' || src[pos + 1] == 'X')) {
            pos += 2
            while (pos < src.length && src[pos] in "0123456789abcdefABCDEF") pos++
            val hexVal = src.substring(start, pos).removePrefix("0x").removePrefix("0X").toLongOrNull(16) ?: 0L
            return LuaValue.Num(hexVal.toDouble())
        }
        while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
        if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
            pos++
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
            while (pos < src.length && src[pos].isDigit()) pos++
        }
        val num = src.substring(start, pos).toDoubleOrNull() ?: 0.0
        return LuaValue.Num(num)
    }

    private fun readIdentifierOrNull(): String? {
        if (pos >= src.length) return null
        val first = src[pos]
        if (!first.isLetter() && first != '_') return null
        val start = pos
        pos++
        while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) {
            pos++
        }
        return src.substring(start, pos)
    }

    private fun peekStartsWith(prefix: String): Boolean = src.startsWith(prefix, pos)

    private fun skipWhitespaceAndComments() {
        while (pos < src.length) {
            val ch = src[pos]
            when {
                ch.isWhitespace() -> pos++
                ch == '-' && pos + 1 < src.length && src[pos + 1] == '-' -> {
                    pos += 2
                    val level = peekLongBracketLevel()
                    if (level >= 0) {
                        readLongString()
                    } else {
                        while (pos < src.length && src[pos] != '\n') pos++
                    }
                }
                else -> return
            }
        }
    }
}
