package com.example.data

import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import java.util.Locale

internal sealed interface LuaKey {
    data class StrKey(val value: String) : LuaKey {
        override fun toString(): String = value
    }

    data class NumKey(val value: Long) : LuaKey {
        override fun toString(): String = value.toString()
    }
}

internal sealed interface LuaValue {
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
        fun isEmpty(): Boolean = map.isEmpty() && array.isEmpty()
        fun get(key: String): LuaValue? = map[LuaKey.StrKey(key)]
        fun get(index: Long): LuaValue? = map[LuaKey.NumKey(index)]
        fun string(key: String): String? = (get(key) as? Str)?.value
        fun bool(key: String): Boolean? = (get(key) as? Bool)?.value
        fun int(key: String): Int? = get(key)?.asIntOrNull()
        fun long(key: String): Long? = get(key)?.asLongOrNull()
        fun double(key: String): Double? = get(key)?.asDoubleOrNull()
        fun table(key: String): Table? = get(key) as? Table
    }
}

internal fun LuaValue.asStringOrNull(): String? = when (this) {
    is LuaValue.Str -> value
    is LuaValue.Num -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
    is LuaValue.Bool -> value.toString()
    else -> null
}

internal fun LuaValue.asDoubleOrNull(): Double? = when (this) {
    is LuaValue.Num -> value
    is LuaValue.Str -> value.trim().toDoubleOrNull()
    else -> null
}

internal fun LuaValue.asLongOrNull(): Long? = when (this) {
    is LuaValue.Num -> value.toLong()
    is LuaValue.Str -> value.trim().toLongOrNull()
    else -> null
}

internal fun LuaValue.asIntOrNull(): Int? = when (this) {
    is LuaValue.Num -> value.toInt()
    is LuaValue.Str -> value.trim().toIntOrNull()
    else -> null
}

internal fun LuaKey.asIntOrNull(): Int? = when (this) {
    is LuaKey.NumKey -> value.toInt()
    is LuaKey.StrKey -> value.trim().toIntOrNull()
}

internal class LuaTableReader(private val src: String) {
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
            ch.isDigit() ||
                (ch == '.' && pos + 1 < src.length && src[pos + 1].isDigit()) ||
                (ch == '-' && pos + 1 < src.length && (src[pos + 1].isDigit() || src[pos + 1] == '.')) ->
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
        var closed = false

        while (pos < src.length) {
            skipWhitespaceAndComments()
            if (pos >= src.length) break
            if (src[pos] == '}') {
                pos++
                closed = true
                break
            }

            if (src[pos] == '[' && peekLongBracketLevel() < 0) {
                // [key] = value
                pos++ // '['
                skipWhitespaceAndComments()
                val rawKey = readValue()
                skipWhitespaceAndComments()
                if (pos >= src.length || src[pos] != ']') {
                    throw IllegalArgumentException("Malformed Lua table key: missing ']' at $pos")
                }
                pos++
                skipWhitespaceAndComments()
                if (pos >= src.length || src[pos] != '=') {
                    throw IllegalArgumentException("Malformed Lua table entry: missing '=' at $pos")
                }
                pos++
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
        if (!closed) {
            throw IllegalArgumentException("Unterminated Lua table at $pos")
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
        val negative = src[pos] == '-'
        if (negative) pos++
        if (pos + 1 < src.length && src[pos] == '0' && (src[pos + 1] == 'x' || src[pos + 1] == 'X')) {
            pos += 2
            val hexStart = pos
            while (pos < src.length && src[pos] in "0123456789abcdefABCDEF") pos++
            val hexVal = src.substring(hexStart, pos).toLongOrNull(16) ?: 0L
            return LuaValue.Num(if (negative) -hexVal.toDouble() else hexVal.toDouble())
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

data class ParsedWowItemLink(
    val itemId: Int,
    val itemName: String? = null,
    val enchantId: Int? = null,
    val suffixId: Int? = null,
    val uniqueId: Long? = null,
    val colorHex: String? = null
)

/**
 * Strict character identity, realm normalization, and WoW: Forever itemLink helpers shared by
 * SavedVariables parsers.
 *
 * Character identity ALWAYS uses exact case-insensitive character names (preserving spaces inside
 * WoW: Forever multi-word names like `"Drug Freeyth"` or `"Wita Pargur"`) — never substring or
 * prefix matching.
 */
object SavedVariablesIdentity {

    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]""")
    private val ITEM_LINK_PAYLOAD_REGEX = Regex("""\|Hitem:([^|]+)""", RegexOption.IGNORE_CASE)
    private val ITEM_LINK_NAME_REGEX = Regex("""\|h\[([^\]]+)\]\|h""")
    private val ITEM_LINK_COLOR_REGEX = Regex("""\|c([0-9a-fA-F]{8})""")

    fun normalizeCharacterName(raw: String?): String =
        raw?.trim()
            ?.replace(MULTI_SPACE_REGEX, " ")
            ?.lowercase(Locale.ROOT)
            .orEmpty()

    fun normalizeRealmKey(raw: String?): String =
        raw?.trim()
            ?.lowercase(Locale.ROOT)
            ?.replace(NON_ALNUM_REGEX, "")
            .orEmpty()

    fun normalizeClassToken(raw: String?): String? {
        val cleaned = raw?.trim()
            ?.uppercase(Locale.ROOT)
            ?.filter { it in 'A'..'Z' }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        return cleaned
    }

    fun parseClassOrNull(raw: String?): WowClass? = when (normalizeClassToken(raw)) {
        "WARRIOR" -> WowClass.WARRIOR
        "PALADIN" -> WowClass.PALADIN
        "HUNTER" -> WowClass.HUNTER
        "ROGUE" -> WowClass.ROGUE
        "PRIEST" -> WowClass.PRIEST
        "SHAMAN" -> WowClass.SHAMAN
        "MAGE" -> WowClass.MAGE
        "WARLOCK" -> WowClass.WARLOCK
        "DRUID" -> WowClass.DRUID
        else -> null
    }

    fun parseClassIdOrNull(classId: Int?): WowClass? = when (classId) {
        1 -> WowClass.WARRIOR
        2 -> WowClass.PALADIN
        3 -> WowClass.HUNTER
        4 -> WowClass.ROGUE
        5 -> WowClass.PRIEST
        7 -> WowClass.SHAMAN
        8 -> WowClass.MAGE
        9 -> WowClass.WARLOCK
        11 -> WowClass.DRUID
        else -> null
    }

    fun parseFactionOrNull(raw: String?): WowFaction? = when {
        raw.equals("Alliance", ignoreCase = true) -> WowFaction.ALLIANCE
        raw.equals("Horde", ignoreCase = true) -> WowFaction.HORDE
        else -> null
    }

    fun parseRegionOrNull(raw: String?): WowRegion? = when (raw?.trim()?.uppercase(Locale.ROOT)) {
        "EU" -> WowRegion.EU
        "US" -> WowRegion.US
        else -> null
    }

    /**
     * Splits a SavedVariables `"Character Name-Realm Name"` key on the first `'-'`.
     */
    fun splitCharacterRealmKey(rawKey: String): Pair<String, String?> {
        val trimmed = rawKey.trim()
        val dashIdx = trimmed.indexOf('-')
        return if (dashIdx > 0) {
            val name = trimmed.substring(0, dashIdx).trim()
            val realm = trimmed.substring(dashIdx + 1).trim().takeIf { it.isNotEmpty() }
            name to realm
        } else {
            trimmed to null
        }
    }

    /**
     * Strict exact-identity character matcher. Never matches substrings or prefixes
     * (`"Drug"` != `"Drug Freeyth"`, `"Wita"` != `"Wita Pargur"`).
     */
    fun matchesExactCharacter(
        entryName: String,
        targetName: String,
        entryClass: WowClass? = null,
        targetClass: WowClass? = null,
        entryRegion: WowRegion? = null,
        targetRegion: WowRegion? = null,
        entryFaction: WowFaction? = null,
        targetFaction: WowFaction? = null
    ): Boolean {
        val normEntry = normalizeCharacterName(entryName)
        val normTarget = normalizeCharacterName(targetName.substringBefore('-'))
        if (normEntry.isEmpty() || normEntry != normTarget) return false
        if (entryClass != null && targetClass != null && entryClass != targetClass) return false
        if (entryRegion != null && targetRegion != null && entryRegion != targetRegion) return false
        if (entryFaction != null && targetFaction != null && entryFaction != targetFaction) return false
        return true
    }

    /**
     * Selects the cleanest canonical realm display name from a set of observed realm-string variants
     * for the same character (e.g., preferring `"CAMWOW EU5 Realm 7 PvE"` over a surname echo like
     * `"Freeyth"` for `"Drug Freeyth"`).
     */
    fun pickCanonicalRealm(
        characterName: String,
        realms: Collection<String>
    ): String? {
        val nonBlank = realms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (nonBlank.isEmpty()) return null
        val nameWords = normalizeCharacterName(characterName)
            .split(' ')
            .filter { it.isNotEmpty() }
            .toSet()
        return nonBlank.maxWithOrNull(
            compareBy<String> { candidate ->
                val norm = normalizeRealmKey(candidate)
                if (norm.isNotEmpty() && candidate.lowercase(Locale.ROOT) !in nameWords) 1 else 0
            }
                .thenBy { if (it.contains(' ')) 1 else 0 }
                .thenBy { it.length }
        )
    }

    /**
     * Safely parses WoW Classic and WoW: Forever multi-colon itemLinks into itemId, itemName,
     * enchantId, signed suffixId, uniqueId, and colorHex.
     */
    fun parseWowItemLink(itemLink: String?): ParsedWowItemLink? {
        val raw = itemLink?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val payload = ITEM_LINK_PAYLOAD_REGEX.find(raw)?.groupValues?.getOrNull(1) ?: return null
        val parts = payload.split(':')
        val itemId = parts.firstOrNull()?.trim()?.toIntOrNull()?.takeIf { it > 0 } ?: return null
        val enchantId = parts.getOrNull(1)?.trim()?.toIntOrNull()?.takeIf { it != 0 }
        val suffixId = parts.getOrNull(6)?.trim()?.toIntOrNull()?.takeIf { it != 0 }
        val uniqueId = parts.getOrNull(7)?.trim()?.toLongOrNull()?.takeIf { it != 0L }
        val itemName = ITEM_LINK_NAME_REGEX.find(raw)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val colorHex = ITEM_LINK_COLOR_REGEX.find(raw)?.groupValues?.getOrNull(1)
        return ParsedWowItemLink(
            itemId = itemId,
            itemName = itemName,
            enchantId = enchantId,
            suffixId = suffixId,
            uniqueId = uniqueId,
            colorHex = colorHex
        )
    }
}
