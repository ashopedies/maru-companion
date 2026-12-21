package com.example.data

import com.example.domain.PoiseScaleDefinition
import com.example.domain.PoiseScalingRules
import com.example.domain.PoiseSchoolHitRule
import com.example.domain.PoiseTalentWeightRule
import com.example.domain.PoiseWeightPackage
import com.example.domain.WowClass
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

sealed class PoiseZipImportResult {
    data class Success(val pkg: PoiseWeightPackage) : PoiseZipImportResult()
    data class Error(val message: String) : PoiseZipImportResult()
}

/**
 * Pure-data importer for official Poise CurseForge release ZIPs.
 *
 * Locates `Poise.toc`, `Defaults.lua`, and `Scales.lua` (allowing an optional enclosing addon
 * folder), reads entries with strict byte/entry bounds, and parses supported Lua data tables
 * without executing Lua. Fails closed with a clear explanation if the ZIP is malformed or
 * introduces an unsupported rule format Maru cannot interpret safely.
 */
object PoiseZipImporter {
    const val MAX_ZIP_BYTES: Int = 10 * 1024 * 1024 // 10 MB compressed archive limit
    const val MAX_ENTRIES: Int = 256
    const val MAX_TOC_BYTES: Int = 64 * 1024 // 64 KB
    const val MAX_LUA_ENTRY_BYTES: Int = 512 * 1024 // 512 KB per Lua file
    const val MAX_TOTAL_EXTRACTED_BYTES: Int = 2 * 1024 * 1024 // 2 MB cumulative extracted limit

    private const val TOC_FILENAME = "poise.toc"
    private const val DEFAULTS_FILENAME = "defaults.lua"
    private const val SCALES_FILENAME = "scales.lua"

    private val EXPECTED_CLASSES = mapOf(
        "WARRIOR" to WowClass.WARRIOR,
        "ROGUE" to WowClass.ROGUE,
        "HUNTER" to WowClass.HUNTER,
        "MAGE" to WowClass.MAGE,
        "WARLOCK" to WowClass.WARLOCK,
        "PRIEST" to WowClass.PRIEST,
        "PALADIN" to WowClass.PALADIN,
        "SHAMAN" to WowClass.SHAMAN,
        "DRUID" to WowClass.DRUID
    )

    fun importFromBytes(
        zipBytes: ByteArray,
        sourceFileName: String = "",
        importedAtMs: Long = 0L
    ): PoiseZipImportResult {
        if (zipBytes.isEmpty()) {
            return PoiseZipImportResult.Error("The selected file is empty.")
        }
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return PoiseZipImportResult.Error("The selected ZIP exceeds the 10 MB safety limit.")
        }
        // Standard ZIP local-file / empty-archive magic check ("PK\x03\x04" or "PK\x05\x06")
        val looksLikeZip = zipBytes.size >= 4 &&
            zipBytes[0] == 0x50.toByte() &&
            zipBytes[1] == 0x4B.toByte()
        if (!looksLikeZip) {
            return PoiseZipImportResult.Error("The selected file is not a valid ZIP archive. Choose the original Poise CurseForge ZIP.")
        }
        return importFromStream(
            inputStream = ByteArrayInputStream(zipBytes),
            sourceFileName = sourceFileName,
            importedAtMs = importedAtMs
        )
    }

    fun importFromStream(
        inputStream: InputStream,
        sourceFileName: String = "",
        importedAtMs: Long = 0L
    ): PoiseZipImportResult {
        val tocCandidates = linkedMapOf<String, String>()
        val defaultsCandidates = linkedMapOf<String, String>()
        val scalesCandidates = linkedMapOf<String, String>()
        var entryCount = 0
        var totalExtractedBytes = 0

        try {
            ZipInputStream(inputStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > MAX_ENTRIES) {
                        return PoiseZipImportResult.Error("ZIP archive contains too many entries (limit $MAX_ENTRIES).")
                    }
                    val rawName = entry.name.orEmpty()
                    val normalizedPath = sanitizeZipPath(rawName)
                        ?: return PoiseZipImportResult.Error("ZIP archive contains an unsafe entry path ('$rawName').")
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    val baseName = normalizedPath.substringAfterLast('/').lowercase(Locale.ROOT)
                    val entryLimit = when (baseName) {
                        TOC_FILENAME -> MAX_TOC_BYTES
                        DEFAULTS_FILENAME, SCALES_FILENAME -> MAX_LUA_ENTRY_BYTES
                        else -> null
                    }
                    if (entryLimit != null) {
                        val remainingTotal = MAX_TOTAL_EXTRACTED_BYTES - totalExtractedBytes
                        if (remainingTotal <= 0) {
                            return PoiseZipImportResult.Error("ZIP extracted content exceeds the 2 MB safety limit.")
                        }
                        val readLimit = minOf(entryLimit, remainingTotal)
                        val bytes = readBoundedBytes(zis, readLimit)
                            ?: return PoiseZipImportResult.Error(
                                "Entry '$normalizedPath' exceeds the maximum allowed size (${entryLimit / 1024} KB)."
                            )
                        totalExtractedBytes += bytes.size
                        val text = stripUtf8Bom(bytes.toString(Charsets.UTF_8))
                        when (baseName) {
                            TOC_FILENAME -> tocCandidates[normalizedPath] = text
                            DEFAULTS_FILENAME -> defaultsCandidates[normalizedPath] = text
                            SCALES_FILENAME -> scalesCandidates[normalizedPath] = text
                        }
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return PoiseZipImportResult.Error(
                "Could not read Poise ZIP archive: ${e.localizedMessage ?: "malformed ZIP stream"}."
            )
        }

        if (tocCandidates.isEmpty()) {
            return PoiseZipImportResult.Error("Missing Poise.toc in the selected ZIP. Choose an official Poise addon release ZIP.")
        }
        val selectedTocEntry = selectSingleRootEntry(tocCandidates, "Poise.toc")
            ?: return PoiseZipImportResult.Error("Found multiple conflicting Poise.toc files in the ZIP archive.")
        val rootPrefix = selectedTocEntry.first.substringBeforeLast('/', missingDelimiterValue = "")

        val defaultsPath = resolveCompanionEntry(defaultsCandidates, rootPrefix, "Defaults.lua")
            ?: return PoiseZipImportResult.Error("Missing Defaults.lua alongside Poise.toc in the selected ZIP.")
        val scalesPath = resolveCompanionEntry(scalesCandidates, rootPrefix, "Scales.lua")
            ?: return PoiseZipImportResult.Error("Missing Scales.lua alongside Poise.toc in the selected ZIP.")

        val tocText = selectedTocEntry.second
        val defaultsText = defaultsCandidates.getValue(defaultsPath)
        val scalesText = scalesCandidates.getValue(scalesPath)

        val tocMeta = parseToc(tocText)
            ?: return PoiseZipImportResult.Error("Poise.toc is malformed or missing required Poise metadata (Title / Version).")
        val lowerOrder = tocMeta.fileOrder.map { it.replace('\\', '/').lowercase(Locale.ROOT) }
        val defaultsIdx = lowerOrder.indexOf(DEFAULTS_FILENAME)
        val scalesIdx = lowerOrder.indexOf(SCALES_FILENAME)
        if (defaultsIdx < 0 || scalesIdx < 0) {
            return PoiseZipImportResult.Error("Poise.toc does not list both Defaults.lua and Scales.lua.")
        }
        if (defaultsIdx > scalesIdx) {
            return PoiseZipImportResult.Error("Poise.toc load order is unsupported (Defaults.lua must load before Scales.lua).")
        }

        val parsedDefaults = parseDefaultsLua(defaultsText)
        val defaultsData = when (parsedDefaults) {
            is ParseOutcome.Failure -> return PoiseZipImportResult.Error("Could not parse Defaults.lua: ${parsedDefaults.reason}")
            is ParseOutcome.Ok -> parsedDefaults.value
        }

        val parsedScales = parseScalesLua(scalesText)
        val scalingRules = when (parsedScales) {
            is ParseOutcome.Failure -> return PoiseZipImportResult.Error("Could not parse Scales.lua: ${parsedScales.reason}")
            is ParseOutcome.Ok -> parsedScales.value
        }

        val hashInput = buildString {
            append(tocMeta.version).append('\n')
            append(defaultsData.revision).append('\n')
            append(defaultsText).append('\n')
            append(scalesText)
        }
        val contentHash = computeSha256Hex(hashInput)

        return PoiseZipImportResult.Success(
            PoiseWeightPackage(
                addonVersion = tocMeta.version,
                interfaceVersion = tocMeta.interfaceVersion,
                author = tocMeta.author,
                defaultsRevision = defaultsData.revision,
                importedAtMs = importedAtMs,
                sourceFileName = sourceFileName.trim(),
                tocFileOrder = tocMeta.fileOrder,
                scalesByClass = defaultsData.scalesByClass,
                talentWeightsByClass = defaultsData.talentWeightsByClass,
                scalingRules = scalingRules,
                contentHash = contentHash
            )
        )
    }

    private fun sanitizeZipPath(rawName: String): String? {
        val normalized = rawName.replace('\\', '/').trim()
        if (normalized.isEmpty()) return null
        if (normalized.startsWith("/") || normalized.contains(':')) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." || it == "." }) return null
        return segments.joinToString("/")
    }

    private fun selectSingleRootEntry(
        candidates: Map<String, String>,
        fileName: String
    ): Pair<String, String>? {
        if (candidates.size == 1) {
            val single = candidates.entries.first()
            return single.key to single.value
        }
        // Ignore macOS __MACOSX metadata duplicates if present
        val filtered = candidates.entries.filterNot { (path, _) ->
            path.startsWith("__MACOSX/", ignoreCase = true) ||
                path.substringAfterLast('/').startsWith("._")
        }
        return if (filtered.size == 1) {
            filtered.first().let { it.key to it.value }
        } else {
            null
        }
    }

    private fun resolveCompanionEntry(
        candidates: Map<String, String>,
        rootPrefix: String,
        expectedFileName: String
    ): String? {
        val expectedPath = if (rootPrefix.isEmpty()) expectedFileName else "$rootPrefix/$expectedFileName"
        candidates.keys.firstOrNull { it.equals(expectedPath, ignoreCase = true) }?.let { return it }
        val filtered = candidates.keys.filterNot { path ->
            path.startsWith("__MACOSX/", ignoreCase = true) ||
                path.substringAfterLast('/').startsWith("._")
        }
        return filtered.singleOrNull()
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun stripUtf8Bom(text: String): String =
        if (text.startsWith("\uFEFF")) text.substring(1) else text

    private fun computeSha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    // -------------------------------------------------------------------------
    // Poise.toc parser
    // -------------------------------------------------------------------------

    private data class TocMeta(
        val title: String,
        val version: String,
        val interfaceVersion: String,
        val author: String,
        val fileOrder: List<String>
    )

    private fun parseToc(text: String): TocMeta? {
        var title = ""
        var version = ""
        var interfaceVersion = ""
        var author = ""
        val files = mutableListOf<String>()
        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("##")) {
                val body = line.removePrefix("##").trim()
                val colonIdx = body.indexOf(':')
                if (colonIdx > 0) {
                    val key = body.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
                    val value = body.substring(colonIdx + 1).trim()
                    when (key) {
                        "title" -> title = stripWowColorCodes(value)
                        "version" -> version = value
                        "interface" -> interfaceVersion = value
                        "author" -> author = value
                    }
                }
            } else if (!line.startsWith("#")) {
                files += line
            }
        }
        if (!title.contains("Poise", ignoreCase = true)) return null
        if (version.isBlank()) return null
        return TocMeta(
            title = title,
            version = version,
            interfaceVersion = interfaceVersion,
            author = author,
            fileOrder = files
        )
    }

    private fun stripWowColorCodes(raw: String): String =
        raw.replace(Regex("""\|c[0-9a-fA-F]{8}"""), "").replace("|r", "").trim()

    // -------------------------------------------------------------------------
    // Safe pure-data Lua tokenizer & parser (no execution)
    // -------------------------------------------------------------------------

    private sealed class ParseOutcome<out T> {
        data class Ok<T>(val value: T) : ParseOutcome<T>()
        data class Failure(val reason: String) : ParseOutcome<Nothing>()
    }

    private data class ParsedDefaultsData(
        val revision: Int,
        val scalesByClass: Map<WowClass, List<PoiseScaleDefinition>>,
        val talentWeightsByClass: Map<WowClass, List<PoiseTalentWeightRule>>
    )

    private sealed class LuaDataValue {
        data class Num(val value: Double) : LuaDataValue()
        data class Str(val value: String) : LuaDataValue()
        data class Bool(val value: Boolean) : LuaDataValue()
        data object Nil : LuaDataValue()
        data class Table(
            val arrayItems: List<LuaDataValue>,
            val mapEntries: Map<String, LuaDataValue>
        ) : LuaDataValue()
    }

    private enum class TokKind {
        IDENT,
        NUMBER,
        STRING,
        LBRACE,
        RBRACE,
        LBRACKET,
        RBRACKET,
        LPAREN,
        RPAREN,
        EQUALS,
        COMMA,
        SEMICOLON,
        COLON,
        DOT,
        CONCAT,
        MINUS,
        PLUS,
        EOF
    }

    private data class Tok(val kind: TokKind, val text: String, val line: Int)

    private class LuaDataTokenizer(private val src: String) {
        private var pos = 0
        private var line = 1

        fun tokenize(): List<Tok> {
            val out = mutableListOf<Tok>()
            val n = src.length
            while (pos < n) {
                val c = src[pos]
                when {
                    c == '\n' -> { line++; pos++ }
                    c.isWhitespace() -> pos++
                    c == '-' && peek(1) == '-' -> skipComment()
                    c == '"' || c == '\'' -> out += readQuotedString(c)
                    c == '[' && (peek(1) == '[' || peek(1) == '=') -> {
                        val longStr = tryReadLongString()
                        if (longStr != null) {
                            out += longStr
                        } else {
                            out += Tok(TokKind.LBRACKET, "[", line)
                            pos++
                        }
                    }
                    c.isDigit() || (c == '.' && peek(1)?.isDigit() == true) -> out += readNumber()
                    c.isLetter() || c == '_' -> out += readIdent()
                    c == '{' -> { out += Tok(TokKind.LBRACE, "{", line); pos++ }
                    c == '}' -> { out += Tok(TokKind.RBRACE, "}", line); pos++ }
                    c == '[' -> { out += Tok(TokKind.LBRACKET, "[", line); pos++ }
                    c == ']' -> { out += Tok(TokKind.RBRACKET, "]", line); pos++ }
                    c == '(' -> { out += Tok(TokKind.LPAREN, "(", line); pos++ }
                    c == ')' -> { out += Tok(TokKind.RPAREN, ")", line); pos++ }
                    c == '=' -> { out += Tok(TokKind.EQUALS, "=", line); pos++ }
                    c == ',' -> { out += Tok(TokKind.COMMA, ",", line); pos++ }
                    c == ';' -> { out += Tok(TokKind.SEMICOLON, ";", line); pos++ }
                    c == ':' -> { out += Tok(TokKind.COLON, ":", line); pos++ }
                    c == '.' && peek(1) == '.' -> { out += Tok(TokKind.CONCAT, "..", line); pos += 2 }
                    c == '.' -> { out += Tok(TokKind.DOT, ".", line); pos++ }
                    c == '-' -> { out += Tok(TokKind.MINUS, "-", line); pos++ }
                    c == '+' -> { out += Tok(TokKind.PLUS, "+", line); pos++ }
                    else -> {
                        // Other punctuation outside parsed data blocks (operators in skipped statements)
                        out += Tok(TokKind.IDENT, c.toString(), line)
                        pos++
                    }
                }
            }
            out += Tok(TokKind.EOF, "", line)
            return out
        }

        private fun peek(offset: Int): Char? = src.getOrNull(pos + offset)

        private fun skipComment() {
            pos += 2 // skip --
            if (pos < src.length && src[pos] == '[') {
                val eqCount = countLongBracketEquals(pos)
                if (eqCount >= 0) {
                    pos += eqCount + 2
                    val closeSeq = "]" + "=".repeat(eqCount) + "]"
                    val closeIdx = src.indexOf(closeSeq, pos)
                    if (closeIdx >= 0) {
                        for (k in pos until closeIdx) {
                            if (src[k] == '\n') line++
                        }
                        pos = closeIdx + closeSeq.length
                        return
                    } else {
                        pos = src.length
                        return
                    }
                }
            }
            while (pos < src.length && src[pos] != '\n') pos++
        }

        private fun countLongBracketEquals(start: Int): Int {
            if (src.getOrNull(start) != '[') return -1
            var i = start + 1
            var count = 0
            while (i < src.length && src[i] == '=') {
                count++
                i++
            }
            return if (src.getOrNull(i) == '[') count else -1
        }

        private fun tryReadLongString(): Tok? {
            val startLine = line
            val eqCount = countLongBracketEquals(pos)
            if (eqCount < 0) return null
            pos += eqCount + 2
            if (src.getOrNull(pos) == '\n') {
                line++
                pos++
            }
            val closeSeq = "]" + "=".repeat(eqCount) + "]"
            val closeIdx = src.indexOf(closeSeq, pos)
            if (closeIdx < 0) {
                val content = src.substring(pos)
                pos = src.length
                return Tok(TokKind.STRING, content, startLine)
            }
            val content = src.substring(pos, closeIdx)
            for (ch in content) if (ch == '\n') line++
            pos = closeIdx + closeSeq.length
            return Tok(TokKind.STRING, content, startLine)
        }

        private fun readQuotedString(quote: Char): Tok {
            val startLine = line
            pos++ // opening quote
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == quote) return Tok(TokKind.STRING, sb.toString(), startLine)
                if (c == '\n') {
                    line++
                    sb.append(c)
                } else if (c == '\\' && pos < src.length) {
                    val esc = src[pos++]
                    when (esc) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '\'' -> sb.append('\'')
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return Tok(TokKind.STRING, sb.toString(), startLine)
        }

        private fun readNumber(): Tok {
            val startLine = line
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            return Tok(TokKind.NUMBER, src.substring(start, pos), startLine)
        }

        private fun readIdent(): Tok {
            val startLine = line
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            return Tok(TokKind.IDENT, src.substring(start, pos), startLine)
        }
    }

    private class LuaDataParser(
        private val tokens: List<Tok>,
        private val stringConsts: Map<String, String> = emptyMap(),
        private val numberConsts: Map<String, Double> = emptyMap()
    ) {
        var index = 0

        fun peek(offset: Int = 0): Tok = tokens.getOrElse(index + offset) { tokens.last() }

        fun next(): Tok {
            val t = peek()
            if (index < tokens.lastIndex) index++
            return t
        }

        fun parseValue(depth: Int = 0): ParseOutcome<LuaDataValue> {
            if (depth > 24) return ParseOutcome.Failure("Lua data nesting exceeds safe depth limit.")
            val t = peek()
            return when (t.kind) {
                TokKind.LBRACE -> parseTable(depth + 1)
                TokKind.STRING -> parseStringOrConcat()
                TokKind.NUMBER, TokKind.MINUS, TokKind.PLUS -> parseNumberExpr()
                TokKind.IDENT -> {
                    when (t.text) {
                        "true" -> { next(); ParseOutcome.Ok(LuaDataValue.Bool(true)) }
                        "false" -> { next(); ParseOutcome.Ok(LuaDataValue.Bool(false)) }
                        "nil" -> { next(); ParseOutcome.Ok(LuaDataValue.Nil) }
                        "function" -> ParseOutcome.Failure("Unsupported Lua function expression at line ${t.line}.")
                        else -> {
                            // Allow resolved local string/number constants (e.g. `GUIDES .. "..."`)
                            if (t.text in stringConsts) {
                                parseStringOrConcat()
                            } else if (t.text in numberConsts) {
                                next()
                                if (peek().kind == TokKind.LPAREN) {
                                    ParseOutcome.Failure("Unsupported function call '${t.text}(...)' at line ${t.line}.")
                                } else {
                                    ParseOutcome.Ok(LuaDataValue.Num(numberConsts.getValue(t.text)))
                                }
                            } else {
                                ParseOutcome.Failure("Unsupported Lua expression '${t.text}' at line ${t.line}.")
                            }
                        }
                    }
                }
                else -> ParseOutcome.Failure("Unexpected token '${t.text}' at line ${t.line}.")
            }
        }

        private fun parseNumberExpr(): ParseOutcome<LuaDataValue> {
            var sign = 1.0
            while (peek().kind == TokKind.MINUS || peek().kind == TokKind.PLUS) {
                if (next().kind == TokKind.MINUS) sign = -sign
            }
            val numTok = peek()
            if (numTok.kind != TokKind.NUMBER) {
                return ParseOutcome.Failure("Expected number at line ${numTok.line}, found '${numTok.text}'.")
            }
            next()
            val parsed = numTok.text.toDoubleOrNull()
                ?: return ParseOutcome.Failure("Invalid number '${numTok.text}' at line ${numTok.line}.")
            // Reject unsupported arithmetic operators inside static weight values
            val after = peek()
            if (after.kind == TokKind.IDENT && after.text in setOf("*", "/", "%", "^")) {
                return ParseOutcome.Failure("Unsupported arithmetic expression at line ${after.line}.")
            }
            return ParseOutcome.Ok(LuaDataValue.Num(sign * parsed))
        }

        private fun parseStringOrConcat(): ParseOutcome<LuaDataValue> {
            val sb = StringBuilder()
            while (true) {
                val t = peek()
                when {
                    t.kind == TokKind.STRING -> {
                        next()
                        sb.append(t.text)
                    }
                    t.kind == TokKind.IDENT && t.text in stringConsts -> {
                        next()
                        sb.append(stringConsts.getValue(t.text))
                    }
                    else -> return ParseOutcome.Failure("Expected string literal or string constant at line ${t.line}.")
                }
                if (peek().kind == TokKind.CONCAT) {
                    next()
                } else {
                    break
                }
            }
            return ParseOutcome.Ok(LuaDataValue.Str(sb.toString()))
        }

        private fun parseTable(depth: Int): ParseOutcome<LuaDataValue> {
            if (next().kind != TokKind.LBRACE) {
                return ParseOutcome.Failure("Expected '{' at line ${peek().line}.")
            }
            val arrayItems = mutableListOf<LuaDataValue>()
            val mapEntries = linkedMapOf<String, LuaDataValue>()

            while (peek().kind != TokKind.RBRACE && peek().kind != TokKind.EOF) {
                val t = peek()
                if (t.kind == TokKind.LBRACKET) {
                    next()
                    val keyTok = next()
                    val key = when (keyTok.kind) {
                        TokKind.STRING, TokKind.NUMBER, TokKind.IDENT -> keyTok.text
                        else -> return ParseOutcome.Failure("Unsupported table key '${keyTok.text}' at line ${keyTok.line}.")
                    }
                    if (next().kind != TokKind.RBRACKET) {
                        return ParseOutcome.Failure("Expected ']' after table key '$key' at line ${keyTok.line}.")
                    }
                    if (next().kind != TokKind.EQUALS) {
                        return ParseOutcome.Failure("Expected '=' after table key '$key' at line ${keyTok.line}.")
                    }
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    mapEntries[key] = value
                } else if (t.kind == TokKind.IDENT && peek(1).kind == TokKind.EQUALS) {
                    val key = next().text
                    next() // '='
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    mapEntries[key] = value
                } else {
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    arrayItems += value
                }

                if (peek().kind == TokKind.COMMA || peek().kind == TokKind.SEMICOLON) {
                    next()
                } else if (peek().kind != TokKind.RBRACE) {
                    return ParseOutcome.Failure("Expected ',' or '}' in Lua table at line ${peek().line}, found '${peek().text}'.")
                }
            }

            if (next().kind != TokKind.RBRACE) {
                return ParseOutcome.Failure("Unclosed Lua table starting near line ${peek().line}.")
            }
            return ParseOutcome.Ok(LuaDataValue.Table(arrayItems, mapEntries))
        }
    }

    // -------------------------------------------------------------------------
    // Defaults.lua parser
    // -------------------------------------------------------------------------

    private fun parseDefaultsLua(text: String): ParseOutcome<ParsedDefaultsData> {
        val tokens = LuaDataTokenizer(text).tokenize()

        // Pass 1: Collect simple top-level local string constants (e.g. `local GUIDES = "..."`)
        val stringConsts = linkedMapOf<String, String>()
        var i = 0
        while (i < tokens.size - 3) {
            if (tokens[i].kind == TokKind.IDENT && tokens[i].text == "local" &&
                tokens[i + 1].kind == TokKind.IDENT &&
                tokens[i + 2].kind == TokKind.EQUALS &&
                tokens[i + 3].kind == TokKind.STRING
            ) {
                val p = LuaDataParser(tokens, stringConsts)
                p.index = i + 3
                val parsed = p.parseValue()
                if (parsed is ParseOutcome.Ok && parsed.value is LuaDataValue.Str) {
                    stringConsts[tokens[i + 1].text] = parsed.value.value
                }
            }
            i++
        }

        // Pass 2: Extract `ns.defaultsRevision`, `ns.defaultScales`, and `ns.talentWeights`
        var revision: Int? = null
        var defaultScalesTable: LuaDataValue.Table? = null
        var talentWeightsTable: LuaDataValue.Table? = null

        var idx = 0
        while (idx < tokens.size - 3) {
            if (tokens[idx].kind == TokKind.IDENT && tokens[idx].text == "ns" &&
                tokens[idx + 1].kind == TokKind.DOT &&
                tokens[idx + 2].kind == TokKind.IDENT &&
                tokens[idx + 3].kind == TokKind.EQUALS
            ) {
                val field = tokens[idx + 2].text
                if (field == "defaultsRevision" || field == "defaultScales" || field == "talentWeights") {
                    val p = LuaDataParser(tokens, stringConsts)
                    p.index = idx + 4
                    val parsed = when (val res = p.parseValue()) {
                        is ParseOutcome.Failure -> return ParseOutcome.Failure("In ns.$field: ${res.reason}")
                        is ParseOutcome.Ok -> res.value
                    }
                    when (field) {
                        "defaultsRevision" -> {
                            val num = (parsed as? LuaDataValue.Num)?.value
                                ?: return ParseOutcome.Failure("ns.defaultsRevision must be a positive integer.")
                            if (num < 1.0 || num != kotlin.math.floor(num)) {
                                return ParseOutcome.Failure("ns.defaultsRevision ($num) is not a valid integer.")
                            }
                            revision = num.toInt()
                        }
                        "defaultScales" -> {
                            defaultScalesTable = parsed as? LuaDataValue.Table
                                ?: return ParseOutcome.Failure("ns.defaultScales must be a Lua table.")
                        }
                        "talentWeights" -> {
                            talentWeightsTable = parsed as? LuaDataValue.Table
                                ?: return ParseOutcome.Failure("ns.talentWeights must be a Lua table.")
                        }
                    }
                    idx = p.index
                    continue
                }
            }
            idx++
        }

        val resolvedRevision = revision
            ?: return ParseOutcome.Failure("Missing ns.defaultsRevision in Defaults.lua.")
        val rawScales = defaultScalesTable
            ?: return ParseOutcome.Failure("Missing ns.defaultScales table in Defaults.lua.")
        if (rawScales.mapEntries.isEmpty()) {
            return ParseOutcome.Failure("ns.defaultScales is empty.")
        }

        val scalesByClass = linkedMapOf<WowClass, List<PoiseScaleDefinition>>()
        for ((classKey, classVal) in rawScales.mapEntries) {
            val wowClass = EXPECTED_CLASSES[classKey.uppercase(Locale.ROOT)]
                ?: return ParseOutcome.Failure("Unsupported class key '$classKey' in ns.defaultScales.")
            val scaleListTable = classVal as? LuaDataValue.Table
                ?: return ParseOutcome.Failure("Expected list of scales for $classKey in ns.defaultScales.")
            if (scaleListTable.arrayItems.isEmpty()) {
                return ParseOutcome.Failure("Class $classKey has no scales in ns.defaultScales.")
            }

            val parsedList = mutableListOf<PoiseScaleDefinition>()
            for (item in scaleListTable.arrayItems) {
                val tbl = item as? LuaDataValue.Table
                    ?: return ParseOutcome.Failure("Malformed scale entry under $classKey.")
                val key = (tbl.mapEntries["key"] as? LuaDataValue.Str)?.value?.trim().orEmpty()
                val name = (tbl.mapEntries["name"] as? LuaDataValue.Str)?.value?.trim().orEmpty()
                if (key.isEmpty() || name.isEmpty()) {
                    return ParseOutcome.Failure("Scale under $classKey is missing required 'key' or 'name'.")
                }
                val weightsTbl = tbl.mapEntries["weights"] as? LuaDataValue.Table
                    ?: return ParseOutcome.Failure("Scale $classKey.$key is missing 'weights' table.")
                val weights = linkedMapOf<String, Double>()
                for ((statKey, statVal) in weightsTbl.mapEntries) {
                    val num = (statVal as? LuaDataValue.Num)?.value
                        ?: return ParseOutcome.Failure("Unsupported non-numeric weight for $classKey.$key.$statKey.")
                    if (!num.isFinite()) {
                        return ParseOutcome.Failure("Non-finite weight for $classKey.$key.$statKey.")
                    }
                    weights[statKey.uppercase(Locale.ROOT)] = num
                }

                // Apply verified Defaults.lua static baselines (lines 382-391 of Defaults.lua)
                if (!weights.containsKey("ARMOR")) {
                    weights["ARMOR"] = 0.01
                }
                val isSpell = weights["SPELL_DAMAGE"] == 1.0 || weights["HEALING"] == 1.0
                if (isSpell && !weights.containsKey("MELEE_DPS")) {
                    weights["MELEE_DPS"] = 1.0
                }
                if ((wowClass == WowClass.WARRIOR || wowClass == WowClass.ROGUE) && !weights.containsKey("RANGED_DPS")) {
                    weights["RANGED_DPS"] = 0.2
                }

                val tab = (tbl.mapEntries["tab"] as? LuaDataValue.Num)?.value?.toInt()
                val match = (tbl.mapEntries["match"] as? LuaDataValue.Str)?.value?.trim()?.takeIf { it.isNotEmpty() }
                val leveling = (tbl.mapEntries["leveling"] as? LuaDataValue.Bool)?.value == true
                val tank = (tbl.mapEntries["tank"] as? LuaDataValue.Bool)?.value == true
                val swing = (tbl.mapEntries["swing"] as? LuaDataValue.Num)?.value
                val note = (tbl.mapEntries["note"] as? LuaDataValue.Str)?.value?.trim().orEmpty()

                parsedList += PoiseScaleDefinition(
                    wowClass = wowClass,
                    key = key,
                    name = name,
                    tab = tab,
                    match = match,
                    leveling = leveling,
                    tank = tank,
                    swing = swing,
                    spell = isSpell,
                    note = note,
                    weights = weights
                )
            }
            scalesByClass[wowClass] = parsedList
        }

        val talentWeightsByClass = linkedMapOf<WowClass, List<PoiseTalentWeightRule>>()
        if (talentWeightsTable != null) {
            for ((classKey, classVal) in talentWeightsTable.mapEntries) {
                val wowClass = EXPECTED_CLASSES[classKey.uppercase(Locale.ROOT)]
                    ?: return ParseOutcome.Failure("Unsupported class key '$classKey' in ns.talentWeights.")
                val ruleListTbl = classVal as? LuaDataValue.Table
                    ?: return ParseOutcome.Failure("Expected list of talent rules for $classKey in ns.talentWeights.")
                val rules = mutableListOf<PoiseTalentWeightRule>()
                for (entry in ruleListTbl.arrayItems) {
                    val tbl = entry as? LuaDataValue.Table
                        ?: return ParseOutcome.Failure("Malformed talent rule under $classKey.")
                    val talent = (tbl.mapEntries["talent"] as? LuaDataValue.Str)?.value?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val ranksNum = (tbl.mapEntries["ranks"] as? LuaDataValue.Num)?.value
                    val addTbl = tbl.mapEntries["add"] as? LuaDataValue.Table
                    if (talent.isEmpty() || ranksNum == null || ranksNum < 1.0 || addTbl == null) {
                        return ParseOutcome.Failure("Unsupported talentWeights rule structure under $classKey (requires talent, ranks, add).")
                    }
                    // Reject unknown extra keys in talent rules that could change semantics
                    val unknownKeys = tbl.mapEntries.keys - setOf("talent", "ranks", "add")
                    if (unknownKeys.isNotEmpty()) {
                        return ParseOutcome.Failure(
                            "Talent rule '$talent' introduces unsupported rule field(s): ${unknownKeys.joinToString(", ")}."
                        )
                    }
                    val addByScale = linkedMapOf<String, Map<String, Double>>()
                    for ((scaleKey, statsVal) in addTbl.mapEntries) {
                        val statsTbl = statsVal as? LuaDataValue.Table
                            ?: return ParseOutcome.Failure("Expected stat table for talent '$talent' on scale '$scaleKey'.")
                        val statMap = linkedMapOf<String, Double>()
                        for ((statKey, amtVal) in statsTbl.mapEntries) {
                            val num = (amtVal as? LuaDataValue.Num)?.value
                                ?: return ParseOutcome.Failure("Unsupported non-numeric talent weight for '$talent'.$scaleKey.$statKey.")
                            if (!num.isFinite()) {
                                return ParseOutcome.Failure("Non-finite talent weight for '$talent'.$scaleKey.$statKey.")
                            }
                            statMap[statKey.uppercase(Locale.ROOT)] = num
                        }
                        addByScale[scaleKey] = statMap
                    }
                    rules += PoiseTalentWeightRule(
                        wowClass = wowClass,
                        talent = talent,
                        ranks = ranksNum.toInt(),
                        addByScaleKey = addByScale
                    )
                }
                talentWeightsByClass[wowClass] = rules
            }
        }

        return ParseOutcome.Ok(
            ParsedDefaultsData(
                revision = resolvedRevision,
                scalesByClass = scalesByClass,
                talentWeightsByClass = talentWeightsByClass
            )
        )
    }

    // -------------------------------------------------------------------------
    // Scales.lua constant & table verification parser
    // -------------------------------------------------------------------------

    private val SCALAR_CONST_REGEX = Regex("""(?m)^\s*local\s+([A-Z0-9_]+)\s*=\s*([0-9]+(?:\.[0-9]+)?)""")
    private val TANK_PAIR_REGEX = Regex("""(?m)^\s*local\s+TANK_HEALTH\s*,\s*TANK_ARMOR\s*=\s*([0-9]+(?:\.[0-9]+)?)\s*,\s*([0-9]+(?:\.[0-9]+)?)""")

    private fun extractHitCapPairs(tokens: List<Tok>): List<Pair<Double, Double>>? {
        // Locate `function Scales : HitCap ( )`
        var start = -1
        for (i in 0 until tokens.size - 5) {
            if (tokens[i].kind == TokKind.IDENT && tokens[i].text == "function" &&
                tokens[i + 1].kind == TokKind.IDENT && tokens[i + 1].text == "Scales" &&
                tokens[i + 2].kind == TokKind.COLON &&
                tokens[i + 3].kind == TokKind.IDENT && tokens[i + 3].text == "HitCap" &&
                tokens[i + 4].kind == TokKind.LPAREN &&
                tokens[i + 5].kind == TokKind.RPAREN
            ) {
                start = i + 6
                break
            }
        }
        if (start < 0) return null

        val pairs = mutableListOf<Pair<Double, Double>>()
        var depth = 1
        var i = start
        while (i < tokens.size && depth > 0) {
            val tok = tokens[i]
            if (tok.kind == TokKind.IDENT) {
                when (tok.text) {
                    "if", "for", "while", "function" -> depth++
                    "end" -> {
                        depth--
                        if (depth == 0) break
                    }
                    "return" -> {
                        // Expect `return sixty and <n60> or <nLvl>`
                        if (i + 5 < tokens.size &&
                            tokens[i + 1].kind == TokKind.IDENT && tokens[i + 1].text == "sixty" &&
                            tokens[i + 2].kind == TokKind.IDENT && tokens[i + 2].text == "and" &&
                            tokens[i + 3].kind == TokKind.NUMBER &&
                            tokens[i + 4].kind == TokKind.IDENT && tokens[i + 4].text == "or" &&
                            tokens[i + 5].kind == TokKind.NUMBER
                        ) {
                            val cap60 = tokens[i + 3].text.toDoubleOrNull()
                            val capLvl = tokens[i + 5].text.toDoubleOrNull()
                            if (cap60 != null && capLvl != null) {
                                pairs += cap60 to capLvl
                            }
                        }
                    }
                }
            }
            i++
        }
        return pairs
    }

    private fun parseScalesLua(text: String): ParseOutcome<PoiseScalingRules> {
        val tokens = LuaDataTokenizer(text).tokenize()

        var levelScaledTable: LuaDataValue.Table? = null
        var schoolHitTable: LuaDataValue.Table? = null

        var i = 0
        while (i < tokens.size - 3) {
            if (tokens[i].kind == TokKind.IDENT && tokens[i].text == "local" &&
                tokens[i + 1].kind == TokKind.IDENT &&
                tokens[i + 2].kind == TokKind.EQUALS &&
                tokens[i + 3].kind == TokKind.LBRACE
            ) {
                val varName = tokens[i + 1].text
                if (varName == "LEVEL_SCALED" || varName == "SCHOOL_HIT") {
                    val p = LuaDataParser(tokens)
                    p.index = i + 3
                    val parsed = when (val res = p.parseValue()) {
                        is ParseOutcome.Failure -> return ParseOutcome.Failure("In $varName: ${res.reason}")
                        is ParseOutcome.Ok -> res.value
                    }
                    val tbl = parsed as? LuaDataValue.Table
                        ?: return ParseOutcome.Failure("$varName must be a Lua table.")
                    if (varName == "LEVEL_SCALED") levelScaledTable = tbl
                    if (varName == "SCHOOL_HIT") schoolHitTable = tbl
                    i = p.index
                    continue
                }
            }
            i++
        }

        val rawLevelScaled = levelScaledTable
            ?: return ParseOutcome.Failure("Missing LEVEL_SCALED table in Scales.lua.")
        val levelScaledStats = linkedSetOf<String>()
        for ((statKey, flagVal) in rawLevelScaled.mapEntries) {
            val bool = (flagVal as? LuaDataValue.Bool)?.value
                ?: return ParseOutcome.Failure("Unsupported LEVEL_SCALED entry '$statKey' in Scales.lua.")
            if (bool) levelScaledStats += statKey.uppercase(Locale.ROOT)
        }
        if (levelScaledStats.isEmpty()) {
            return ParseOutcome.Failure("LEVEL_SCALED table in Scales.lua is empty.")
        }

        val schoolHitRules = mutableListOf<PoiseSchoolHitRule>()
        if (schoolHitTable != null) {
            for ((classKey, classVal) in schoolHitTable.mapEntries) {
                val wowClass = EXPECTED_CLASSES[classKey.uppercase(Locale.ROOT)]
                    ?: return ParseOutcome.Failure("Unsupported class '$classKey' in SCHOOL_HIT.")
                val scaleMap = classVal as? LuaDataValue.Table
                    ?: return ParseOutcome.Failure("Expected scale table for $classKey in SCHOOL_HIT.")
                for ((scaleKey, ruleVal) in scaleMap.mapEntries) {
                    val ruleTbl = ruleVal as? LuaDataValue.Table
                        ?: return ParseOutcome.Failure("Expected rule table for SCHOOL_HIT.$classKey.$scaleKey.")
                    val talent = (ruleTbl.mapEntries["talent"] as? LuaDataValue.Str)?.value?.trim()?.lowercase(Locale.ROOT).orEmpty()
                    val perRank = (ruleTbl.mapEntries["perRank"] as? LuaDataValue.Num)?.value
                    val share = (ruleTbl.mapEntries["share"] as? LuaDataValue.Num)?.value
                    val unknownKeys = ruleTbl.mapEntries.keys - setOf("talent", "perRank", "share")
                    if (talent.isEmpty() || perRank == null || share == null || unknownKeys.isNotEmpty()) {
                        return ParseOutcome.Failure("Unsupported SCHOOL_HIT rule format for $classKey.$scaleKey.")
                    }
                    schoolHitRules += PoiseSchoolHitRule(
                        wowClass = wowClass,
                        scaleKey = scaleKey,
                        talent = talent,
                        perRank = perRank,
                        share = share
                    )
                }
            }
        }

        val scalars = linkedMapOf<String, Double>()
        SCALAR_CONST_REGEX.findAll(text).forEach { m ->
            val v = m.groupValues[2].toDoubleOrNull()
            if (v != null) scalars[m.groupValues[1]] = v
        }
        val tankMatch = TANK_PAIR_REGEX.find(text)
        val tankHealth = tankMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
            ?: scalars["TANK_HEALTH"]
            ?: 6000.0
        val tankArmor = tankMatch?.groupValues?.getOrNull(2)?.toDoubleOrNull()
            ?: scalars["TANK_ARMOR"]
            ?: 6000.0

        val hitPairs = extractHitCapPairs(tokens)
            ?: return ParseOutcome.Failure("Missing Scales:HitCap() definition in Scales.lua.")
        if (hitPairs.size < 2) {
            return ParseOutcome.Failure("Scales:HitCap() uses a new hit-cap formula that Maru cannot interpret safely.")
        }
        val (spellCap60, spellCapLeveling) = hitPairs[0]
        val (physCap60, physCapLeveling) = hitPairs[1]

        return ParseOutcome.Ok(
            PoiseScalingRules(
                levelScaledStats = levelScaledStats,
                meleeUntilLevel = scalars["MELEE_UNTIL"]?.toInt()?.coerceIn(2, 60) ?: 20,
                wandLevelingMultiplier = scalars["WAND_LEVELLING"] ?: 2.5,
                spellHitCap60 = spellCap60,
                spellHitCapLeveling = spellCapLeveling,
                physicalHitCap60 = physCap60,
                physicalHitCapLeveling = physCapLeveling,
                dualWieldBeyond = scalars["DUAL_WIELD_BEYOND"] ?: 0.4,
                tankHealthRef = tankHealth,
                tankArmorRef = tankArmor,
                tankHealthMaxMult = scalars["TANK_HEALTH_MAX"] ?: 2.0,
                healthPerStamina = scalars["HEALTH_PER_STAMINA"] ?: 15.0,
                schoolHitRules = schoolHitRules
            )
        )
    }
}
