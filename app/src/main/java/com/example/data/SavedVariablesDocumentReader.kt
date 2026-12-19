package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.SequenceInputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Device-local metadata for any linked WoW: Forever SavedVariables `.lua` file
 * (`Syndicator.lua`, `TrainerSpells.lua`, `Poise.lua`, `Journalator_Statistics.lua`,
 * `Auctionator.lua`).
 */
data class LinkedLuaFile(
    val uriString: String,
    val displayName: String,
    val detectedKind: String? = null,
    val lastSyncedAtMs: Long? = null,
    val lastError: String? = null,
    val syncNote: String? = null
)

data class SavedVariablesDocumentSnapshot(
    val displayName: String,
    val lastModifiedEpochMs: Long?,
    val content: String,
    val contentSha256: String,
    val preParsedAuctionator: AuctionatorParseResult? = null
)

sealed interface SavedVariablesReadResult {
    data class Success(val snapshot: SavedVariablesDocumentSnapshot) : SavedVariablesReadResult
    data class PermissionRevoked(val reason: String) : SavedVariablesReadResult
    data class Unavailable(val reason: String) : SavedVariablesReadResult
}

interface SavedVariablesDocumentReader {
    /**
     * Attempts to persist read access for [uriString] across app restarts. Returns true if the
     * provider accepted the persistable grant, false if unsupported or denied (non-fatal).
     */
    fun takePersistableReadPermission(uriString: String): Boolean

    /**
     * Releases a previously persisted read permission for [uriString], ignoring any provider errors.
     */
    fun releasePersistableReadPermission(uriString: String) {}

    /**
     * Resolves a human-readable filename for [uriString] (e.g. via `OpenableColumns.DISPLAY_NAME`).
     */
    fun resolveDisplayName(uriString: String): String? = null

    /**
     * Queries display metadata and reads the UTF-8 contents of [uriString] along with its
     * SHA-256 content hash. Never throws; errors are mapped to [SavedVariablesReadResult].
     */
    suspend fun readDocument(uriString: String): SavedVariablesReadResult
}

private fun digestBytesToHex(digest: ByteArray): String {
    val hex = StringBuilder(digest.size * 2)
    for (b in digest) {
        val v = b.toInt() and 0xFF
        hex.append("0123456789abcdef"[v ushr 4])
        hex.append("0123456789abcdef"[v and 0x0F])
    }
    return hex.toString()
}

fun sha256Hex(bytes: ByteArray): String =
    digestBytesToHex(MessageDigest.getInstance("SHA-256").digest(bytes))

fun sha256Hex(text: String): String = sha256Hex(text.toByteArray(Charsets.UTF_8))

private class FileSizeLimitExceededException(val limitBytes: Int) : IOException(
    "Stream exceeded $limitBytes byte limit."
)

private class LimitedHashingInputStream(
    input: InputStream,
    private val maxBytes: Int
) : FilterInputStream(input) {

    private val digest = MessageDigest.getInstance("SHA-256")
    var totalBytes: Long = 0L
        private set

    override fun read(): Int {
        val value = `in`.read()
        if (value >= 0) {
            totalBytes += 1L
            if (totalBytes > maxBytes) throw FileSizeLimitExceededException(maxBytes)
            digest.update(value.toByte())
        }
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = `in`.read(b, off, len)
        if (count > 0) {
            totalBytes += count.toLong()
            if (totalBytes > maxBytes) throw FileSizeLimitExceededException(maxBytes)
            digest.update(b, off, count)
        }
        return count
    }

    fun drainRemaining() {
        val drainBuf = ByteArray(DEFAULT_BUFFER_SIZE)
        while (read(drainBuf, 0, drainBuf.size) >= 0) {
            // Drain unread trailing bytes so SHA-256 and maxBytes cover the full stream.
        }
    }

    fun digestHex(): String = digestBytesToHex(digest.digest())
}

class ContentResolverSavedVariablesReader(
    private val appContext: Context
) : SavedVariablesDocumentReader {

    override fun takePersistableReadPermission(uriString: String): Boolean {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        return try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        } catch (_: SecurityException) {
            // Some third-party providers grant read access without supporting persistable grants.
            false
        } catch (_: Throwable) {
            false
        }
    }

    override fun releasePersistableReadPermission(uriString: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        try {
            appContext.contentResolver.releasePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {
            // Best-effort cleanup; ignore providers that do not track persistable grants.
        }
    }

    override fun resolveDisplayName(uriString: String): String? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val queried = runCatching {
            appContext.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        cursor.getString(idx)?.trim()?.takeIf { it.isNotBlank() }
                    } else null
                } else null
            }
        }.getOrNull()
        return queried
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
    }

    override suspend fun readDocument(uriString: String): SavedVariablesReadResult =
        withContext(Dispatchers.IO) {
            val uri = runCatching { Uri.parse(uriString) }.getOrNull()
                ?: return@withContext SavedVariablesReadResult.Unavailable("Invalid file URI.")
            val resolver = appContext.contentResolver

            var displayName: String? = null
            var lastModified: Long? = null

            try {
                resolver.query(
                    uri,
                    arrayOf(
                        OpenableColumns.DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)?.trim()?.takeIf { it.isNotBlank() }
                        }
                        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                            lastModified = cursor.getLong(modIdx).takeIf { it > 0L }
                        }
                    }
                }
            } catch (sec: SecurityException) {
                return@withContext SavedVariablesReadResult.PermissionRevoked(
                    sec.localizedMessage ?: "Permission to read the linked file was revoked."
                )
            } catch (_: Throwable) {
                // Metadata projection may be unsupported on some document providers; still try stream read.
            }

            try {
                val inputStream = resolver.openInputStream(uri)
                    ?: return@withContext SavedVariablesReadResult.Unavailable("Linked file could not be opened.")
                val resolvedName = displayName
                    ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_DISPLAY_NAME
                readStreamToSnapshot(
                    inputStream = inputStream,
                    resolvedName = resolvedName,
                    lastModifiedEpochMs = lastModified
                )
            } catch (sec: SecurityException) {
                SavedVariablesReadResult.PermissionRevoked(
                    sec.localizedMessage ?: "Permission to read the linked file was revoked."
                )
            } catch (io: IOException) {
                SavedVariablesReadResult.Unavailable(
                    io.localizedMessage ?: "Linked file is currently unreachable."
                )
            } catch (t: Throwable) {
                SavedVariablesReadResult.Unavailable(
                    t.localizedMessage ?: "Could not read linked file."
                )
            }
        }

    companion object {
        private const val DEFAULT_DISPLAY_NAME = "SavedVariables.lua"
        private const val HEADER_PEEK_BYTES = 8 * 1024

        const val MAX_LUA_FILE_BYTES = 5 * 1024 * 1024
        const val MAX_AUCTIONATOR_LUA_FILE_BYTES = 30 * 1024 * 1024

        internal const val MAX_LUA_FILE_LIMIT_ERROR =
            "Selected file exceeds the 5 MB limit for SavedVariables .lua files."
        internal const val MAX_AUCTIONATOR_LUA_FILE_LIMIT_ERROR =
            "Selected Auctionator.lua file exceeds the 30 MB limit."

        private val AUCTIONATOR_HEADER_REGEX = Regex(
            """(?m)^\s*(?:local\s+)?AUCTIONATOR_[A-Z0-9_]+\s*="""
        )
        private val OTHER_SUPPORTED_HEADER_REGEX = Regex(
            """(?m)^\s*(?:local\s+)?(SYNDICATOR_DATA|SYNDICATOR_SUMMARIES|TrainerSpells_Global|TrainerSpells_Data|TrainerSpells_ProfessionData|PoiseDB|JOURNALATOR_STATISTICS)\s*="""
        )

        internal fun isAuctionatorFileName(displayName: String?): Boolean {
            val baseName = displayName
                ?.substringAfterLast('/')
                ?.substringAfterLast('\\')
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?: return false
            return baseName == "auctionator.lua" ||
                (baseName.startsWith("auctionator") && baseName.endsWith(".lua"))
        }

        internal fun readStreamToSnapshot(
            inputStream: InputStream,
            resolvedName: String,
            lastModifiedEpochMs: Long?
        ): SavedVariablesReadResult {
            return inputStream.use { stream ->
                val headBuf = ByteArray(HEADER_PEEK_BYTES)
                var headLen = 0
                while (headLen < headBuf.size) {
                    val read = stream.read(headBuf, headLen, headBuf.size - headLen)
                    if (read <= 0) break
                    headLen += read
                }
                val headText = String(headBuf, 0, headLen, Charsets.UTF_8)
                val hasOtherSupportedHeader = OTHER_SUPPORTED_HEADER_REGEX.containsMatchIn(headText)
                val hasAuctionatorHeader = AUCTIONATOR_HEADER_REGEX.containsMatchIn(headText)
                val useAuctionatorStream = !hasOtherSupportedHeader &&
                    (hasAuctionatorHeader || isAuctionatorFileName(resolvedName))

                if (useAuctionatorStream) {
                    val combined = SequenceInputStream(ByteArrayInputStream(headBuf, 0, headLen), stream)
                    val limited = LimitedHashingInputStream(combined, MAX_AUCTIONATOR_LUA_FILE_BYTES)
                    val outcome = try {
                        AuctionatorLuaParser.parseStreamWithMeta(InputStreamReader(limited, Charsets.UTF_8))
                    } catch (_: FileSizeLimitExceededException) {
                        return SavedVariablesReadResult.Unavailable(MAX_AUCTIONATOR_LUA_FILE_LIMIT_ERROR)
                    }
                    try {
                        limited.drainRemaining()
                    } catch (_: FileSizeLimitExceededException) {
                        return SavedVariablesReadResult.Unavailable(MAX_AUCTIONATOR_LUA_FILE_LIMIT_ERROR)
                    }
                    val sha256 = limited.digestHex()
                    return if (outcome.recognizedAuctionatorKey || limited.totalBytes > HEADER_PEEK_BYTES) {
                        SavedVariablesReadResult.Success(
                            SavedVariablesDocumentSnapshot(
                                displayName = resolvedName,
                                lastModifiedEpochMs = lastModifiedEpochMs,
                                content = "",
                                contentSha256 = sha256,
                                preParsedAuctionator = outcome.result
                            )
                        )
                    } else {
                        SavedVariablesReadResult.Success(
                            SavedVariablesDocumentSnapshot(
                                displayName = resolvedName,
                                lastModifiedEpochMs = lastModifiedEpochMs,
                                content = headText,
                                contentSha256 = sha256
                            )
                        )
                    }
                }

                val out = ByteArrayOutputStream(headLen)
                out.write(headBuf, 0, headLen)
                val buf = ByteArray(DEFAULT_BUFFER_SIZE)
                var total = headLen
                while (true) {
                    val read = stream.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_LUA_FILE_BYTES) {
                        return SavedVariablesReadResult.Unavailable(MAX_LUA_FILE_LIMIT_ERROR)
                    }
                    out.write(buf, 0, read)
                }
                val bytes = out.toByteArray()
                SavedVariablesReadResult.Success(
                    SavedVariablesDocumentSnapshot(
                        displayName = resolvedName,
                        lastModifiedEpochMs = lastModifiedEpochMs,
                        content = bytes.toString(Charsets.UTF_8),
                        contentSha256 = sha256Hex(bytes)
                    )
                )
            }
        }
    }
}
