package com.example.advisor

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for storing the user's Gemini API key outside of MaruUiState,
 * PersonalLocalState, SharedPreferences, logs, and backups.
 */
interface AskMaruCredentialStore {
    fun hasKey(): Boolean
    fun readKey(): CredentialReadResult
    fun saveKey(rawKey: String): Result<Unit>
    fun clearKey()
    fun lastError(): String?
}

/**
 * Android Keystore-backed AES-256-GCM credential store writing ciphertext exclusively
 * to `context.noBackupFilesDir`, which Android automatically excludes from Auto Backup
 * and device-to-device transfer. Does not require per-message biometric authentication.
 */
class AndroidKeystoreCredentialStore(
    context: Context,
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
    fileName: String = DEFAULT_FILE_NAME
) : AskMaruCredentialStore {

    private val credentialFile = File(context.applicationContext.noBackupFilesDir, fileName)
    private val tempFile = File(context.applicationContext.noBackupFilesDir, "$fileName.tmp")
    @Volatile
    private var lastErrorMessage: String? = null

    override fun hasKey(): Boolean {
        if (!credentialFile.exists() || credentialFile.length() <= MIN_BLOB_BYTES) return false
        return lastErrorMessage == null
    }

    override fun readKey(): CredentialReadResult {
        if (!credentialFile.exists()) {
            return CredentialReadResult.Missing
        }
        val blob = runCatching { credentialFile.readBytes() }.getOrElse {
            lastErrorMessage = UNREADABLE_KEY_MESSAGE
            return CredentialReadResult.Unavailable(UNREADABLE_KEY_MESSAGE)
        }
        if (blob.size <= MIN_BLOB_BYTES || blob[0] != FORMAT_VERSION) {
            clearKeyInternal(keepError = UNREADABLE_KEY_MESSAGE)
            return CredentialReadResult.Unavailable(UNREADABLE_KEY_MESSAGE)
        }
        val ivLength = blob[1].toInt() and 0xFF
        if (ivLength !in 12..16 || blob.size <= 2 + ivLength + 16) {
            clearKeyInternal(keepError = UNREADABLE_KEY_MESSAGE)
            return CredentialReadResult.Unavailable(UNREADABLE_KEY_MESSAGE)
        }
        val iv = blob.copyOfRange(2, 2 + ivLength)
        val ciphertext = blob.copyOfRange(2 + ivLength, blob.size)
        return try {
            val secretKey = loadExistingSecretKey()
                ?: run {
                    clearKeyInternal(keepError = INVALIDATED_KEY_MESSAGE)
                    return CredentialReadResult.Unavailable(INVALIDATED_KEY_MESSAGE)
                }
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(ciphertext)
            try {
                val decoded = plainBytes.toString(Charsets.UTF_8).trim()
                if (decoded.isBlank()) {
                    clearKeyInternal(keepError = null)
                    CredentialReadResult.Missing
                } else {
                    lastErrorMessage = null
                    CredentialReadResult.Found(decoded)
                }
            } finally {
                plainBytes.fill(0)
            }
        } catch (_: GeneralSecurityException) {
            clearKeyInternal(keepError = INVALIDATED_KEY_MESSAGE)
            CredentialReadResult.Unavailable(INVALIDATED_KEY_MESSAGE)
        } catch (_: Exception) {
            clearKeyInternal(keepError = UNREADABLE_KEY_MESSAGE)
            CredentialReadResult.Unavailable(UNREADABLE_KEY_MESSAGE)
        } finally {
            blob.fill(0)
            iv.fill(0)
            ciphertext.fill(0)
        }
    }

    override fun saveKey(rawKey: String): Result<Unit> {
        val cleaned = rawKey.trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a Gemini API key before saving."))
        }
        if (cleaned.length < MIN_KEY_LENGTH || cleaned.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("That doesn't look like a valid Gemini API key."))
        }
        val plainBytes = cleaned.toByteArray(Charsets.UTF_8)
        return try {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plainBytes)

            val output = ByteArray(2 + iv.size + ciphertext.size)
            output[0] = FORMAT_VERSION
            output[1] = iv.size.toByte()
            System.arraycopy(iv, 0, output, 2, iv.size)
            System.arraycopy(ciphertext, 0, output, 2 + iv.size, ciphertext.size)

            try {
                credentialFile.parentFile?.mkdirs()
                FileOutputStream(tempFile).use { stream ->
                    stream.write(output)
                    stream.flush()
                    runCatching { stream.fd.sync() }
                }
                if (credentialFile.exists()) {
                    credentialFile.delete()
                }
                if (!tempFile.renameTo(credentialFile)) {
                    tempFile.copyTo(credentialFile, overwrite = true)
                    tempFile.delete()
                }
                lastErrorMessage = null
                Result.success(Unit)
            } finally {
                output.fill(0)
                iv.fill(0)
                ciphertext.fill(0)
            }
        } catch (_: GeneralSecurityException) {
            lastErrorMessage = SAVE_ERROR_MESSAGE
            Result.failure(IllegalStateException(SAVE_ERROR_MESSAGE))
        } catch (_: Exception) {
            lastErrorMessage = SAVE_ERROR_MESSAGE
            Result.failure(IllegalStateException(SAVE_ERROR_MESSAGE))
        } finally {
            plainBytes.fill(0)
            runCatching { if (tempFile.exists()) tempFile.delete() }
        }
    }

    override fun clearKey() {
        clearKeyInternal(keepError = null)
    }

    override fun lastError(): String? = lastErrorMessage

    private fun clearKeyInternal(keepError: String?) {
        runCatching { if (credentialFile.exists()) credentialFile.delete() }
        runCatching { if (tempFile.exists()) tempFile.delete() }
        lastErrorMessage = keepError
    }

    private fun loadExistingSecretKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(keyAlias, null) as? SecretKey
    }

    private fun getOrCreateSecretKey(): SecretKey {
        loadExistingSecretKey()?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "com.example.maru.ask_maru.aes_gcm.v1"
        const val DEFAULT_FILE_NAME = "ask_maru_credential.bin"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val FORMAT_VERSION: Byte = 1
        private const val MIN_BLOB_BYTES = 2 + 12 + 16
        private const val MIN_KEY_LENGTH = 10

        const val INVALIDATED_KEY_MESSAGE =
            "Your saved Gemini API key could not be unlocked on this device. Please enter it again in Ask Maru Settings."
        const val UNREADABLE_KEY_MESSAGE =
            "Your saved Gemini API key file could not be read. Please enter it again in Ask Maru Settings."
        const val SAVE_ERROR_MESSAGE =
            "Could not encrypt your Gemini API key using Android Keystore on this device."
    }
}

/**
 * Deterministic in-memory credential store for offline unit and Compose tests.
 * Never persists anything to disk or logs credentials.
 */
class InMemoryAskMaruCredentialStore(
    initialKey: String? = null
) : AskMaruCredentialStore {

    private var storedKey: String? = initialKey?.trim()?.takeIf { it.isNotBlank() }
    private var simulatedError: String? = null

    fun simulateCorruption(message: String = AndroidKeystoreCredentialStore.INVALIDATED_KEY_MESSAGE) {
        storedKey = null
        simulatedError = message
    }

    override fun hasKey(): Boolean = storedKey != null && simulatedError == null

    override fun readKey(): CredentialReadResult {
        simulatedError?.let { return CredentialReadResult.Unavailable(it) }
        val key = storedKey ?: return CredentialReadResult.Missing
        return CredentialReadResult.Found(key)
    }

    override fun saveKey(rawKey: String): Result<Unit> {
        val cleaned = rawKey.trim()
        if (cleaned.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter a Gemini API key before saving."))
        }
        if (cleaned.length < 10 || cleaned.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("That doesn't look like a valid Gemini API key."))
        }
        storedKey = cleaned
        simulatedError = null
        return Result.success(Unit)
    }

    override fun clearKey() {
        storedKey = null
        simulatedError = null
    }

    override fun lastError(): String? = simulatedError
}
