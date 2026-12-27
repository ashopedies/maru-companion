package com.example.advisor

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for storing the user's Gemini API key outside of MaruUiState,
 * PersonalLocalState, SharedPreferences, logs, and backups.
 */
interface AskMaruCredentialStore {
    /** True while a saved credential exists, including when Keystore can't unlock it right now. */
    fun hasKey(): Boolean
    fun readKey(): CredentialReadResult
    fun saveKey(rawKey: String): Result<Unit>
    fun clearKey()
    fun lastError(): String?
}

/** The encryption key behind a saved credential is gone for good, so its ciphertext can never be read again. */
internal class CredentialKeyLostException : GeneralSecurityException("Credential encryption key is no longer available")

internal class SealedCredential(val iv: ByteArray, val ciphertext: ByteArray)

/**
 * Encrypts and decrypts the credential. Implementations throw [CredentialKeyLostException] only when
 * the key is permanently unusable; any other exception is treated as temporary and keeps the saved file.
 */
internal interface CredentialCipher {
    fun encrypt(plain: ByteArray): SealedCredential
    fun decrypt(sealed: SealedCredential): ByteArray
}

/**
 * Android Keystore-backed AES-256-GCM credential store writing ciphertext exclusively
 * to `context.noBackupFilesDir`, which Android automatically excludes from Auto Backup
 * and device-to-device transfer. Does not require per-message biometric authentication.
 *
 * The saved file is deleted only when it is proven unusable: damaged, permanently locked, or holding a
 * malformed key. Temporary Keystore or storage failures leave it untouched so a later attempt can succeed.
 */
class AndroidKeystoreCredentialStore internal constructor(
    directory: File,
    fileName: String,
    private val cipher: CredentialCipher
) : AskMaruCredentialStore {

    constructor(
        context: Context,
        keyAlias: String = DEFAULT_KEY_ALIAS,
        fileName: String = DEFAULT_FILE_NAME
    ) : this(
        directory = context.applicationContext.noBackupFilesDir,
        fileName = fileName,
        cipher = KeystoreCredentialCipher(keyAlias)
    )

    private val credentialFile = File(directory, fileName)
    private val tempFile = File(directory, "$fileName.tmp")
    @Volatile
    private var lastErrorMessage: String? = null

    override fun hasKey(): Boolean =
        credentialFile.exists() && credentialFile.length() > MIN_BLOB_BYTES

    override fun readKey(): CredentialReadResult {
        if (!credentialFile.exists()) {
            return CredentialReadResult.Missing
        }
        val blob = try {
            credentialFile.readBytes()
        } catch (_: Exception) {
            return keepAfterTemporaryFailure()
        }
        val sealed = parseBlob(blob)
        if (sealed == null) {
            blob.fill(0)
            return discardUnusable(UNREADABLE_KEY_MESSAGE)
        }
        return try {
            val plainBytes = cipher.decrypt(sealed)
            val stored = try {
                plainBytes.toString(Charsets.UTF_8)
            } finally {
                plainBytes.fill(0)
            }
            val apiKey = GeminiApiKeyFormat.normalizeOrNull(stored)
            if (apiKey == null) {
                discardUnusable(MALFORMED_KEY_MESSAGE)
            } else {
                lastErrorMessage = null
                CredentialReadResult.Found(apiKey)
            }
        } catch (_: CredentialKeyLostException) {
            discardUnusable(INVALIDATED_KEY_MESSAGE)
        } catch (_: Exception) {
            keepAfterTemporaryFailure()
        } finally {
            blob.fill(0)
            sealed.iv.fill(0)
            sealed.ciphertext.fill(0)
        }
    }

    override fun saveKey(rawKey: String): Result<Unit> {
        val apiKey = GeminiApiKeyFormat.normalizeOrNull(rawKey)
            ?: return Result.failure(IllegalArgumentException(GeminiApiKeyFormat.rejectionMessage(rawKey)))
        val plainBytes = apiKey.toByteArray(Charsets.UTF_8)
        return try {
            val sealed = cipher.encrypt(plainBytes)
            val output = byteArrayOf(FORMAT_VERSION, sealed.iv.size.toByte()) + sealed.iv + sealed.ciphertext
            try {
                replaceCredentialFile(output)
            } finally {
                output.fill(0)
                sealed.iv.fill(0)
                sealed.ciphertext.fill(0)
            }
            lastErrorMessage = null
            Result.success(Unit)
        } catch (_: Exception) {
            // The previous credential file, if any, is still in place.
            lastErrorMessage = SAVE_ERROR_MESSAGE
            Result.failure(IllegalStateException(SAVE_ERROR_MESSAGE))
        } finally {
            plainBytes.fill(0)
            runCatching { tempFile.delete() }
        }
    }

    override fun clearKey() {
        deleteFiles()
        lastErrorMessage = null
    }

    override fun lastError(): String? = lastErrorMessage

    private fun parseBlob(blob: ByteArray): SealedCredential? {
        if (blob.size <= MIN_BLOB_BYTES || blob[0] != FORMAT_VERSION) return null
        val ivLength = blob[1].toInt() and 0xFF
        if (ivLength !in 12..16 || blob.size <= 2 + ivLength + 16) return null
        return SealedCredential(
            iv = blob.copyOfRange(2, 2 + ivLength),
            ciphertext = blob.copyOfRange(2 + ivLength, blob.size)
        )
    }

    /** Writes fully to a temp file first. Rename replaces the old credential in one step on Android. */
    private fun replaceCredentialFile(output: ByteArray) {
        credentialFile.parentFile?.mkdirs()
        FileOutputStream(tempFile).use { stream ->
            stream.write(output)
            stream.flush()
            runCatching { stream.fd.sync() }
        }
        if (tempFile.renameTo(credentialFile)) return
        // Some file systems refuse to rename over an existing file: restore the old one if the copy fails.
        val previous = if (credentialFile.exists()) credentialFile.readBytes() else null
        try {
            tempFile.copyTo(credentialFile, overwrite = true)
        } catch (failure: IOException) {
            previous?.let { bytes -> runCatching { credentialFile.writeBytes(bytes) } }
            throw failure
        }
    }

    private fun keepAfterTemporaryFailure(): CredentialReadResult {
        lastErrorMessage = TEMPORARY_FAILURE_MESSAGE
        return CredentialReadResult.Unavailable(TEMPORARY_FAILURE_MESSAGE)
    }

    private fun discardUnusable(message: String): CredentialReadResult {
        deleteFiles()
        lastErrorMessage = message
        return CredentialReadResult.Unavailable(message)
    }

    private fun deleteFiles() {
        runCatching { credentialFile.delete() }
        runCatching { tempFile.delete() }
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "com.example.maru.ask_maru.aes_gcm.v1"
        const val DEFAULT_FILE_NAME = "ask_maru_credential.bin"
        private const val FORMAT_VERSION: Byte = 1
        private const val MIN_BLOB_BYTES = 2 + 12 + 16

        const val INVALIDATED_KEY_MESSAGE =
            "Your saved Gemini API key could not be unlocked on this device. Please enter it again in Ask Maru Settings."
        const val UNREADABLE_KEY_MESSAGE =
            "Your saved Gemini API key file could not be read. Please enter it again in Ask Maru Settings."
        const val MALFORMED_KEY_MESSAGE =
            "Your saved Gemini API key isn't in a usable format. Please enter it again in Ask Maru Settings."
        const val TEMPORARY_FAILURE_MESSAGE =
            "Your saved Gemini API key couldn't be unlocked just now. It's still saved on this device, so try again in a moment."
        const val SAVE_ERROR_MESSAGE =
            "Could not encrypt your Gemini API key using Android Keystore on this device."
    }
}

/** AES-256-GCM through Android Keystore, mapping only permanent key loss to [CredentialKeyLostException]. */
internal class KeystoreCredentialCipher(private val keyAlias: String) : CredentialCipher {

    override fun encrypt(plain: ByteArray): SealedCredential =
        try {
            encryptWith(getOrCreateSecretKey(), plain)
        } catch (failure: Exception) {
            if (!failure.isPermanentKeyLoss()) throw failure
            // Nothing sealed by this key can be opened again, so replacing it loses nothing.
            openKeyStore().deleteEntry(keyAlias)
            encryptWith(getOrCreateSecretKey(), plain)
        }

    override fun decrypt(sealed: SealedCredential): ByteArray =
        try {
            val secretKey = loadExistingSecretKey() ?: throw CredentialKeyLostException()
            Cipher.getInstance(AES_GCM_TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, sealed.iv))
                doFinal(sealed.ciphertext)
            }
        } catch (failure: Exception) {
            if (failure.isPermanentKeyLoss()) throw CredentialKeyLostException()
            throw failure
        }

    private fun encryptWith(secretKey: SecretKey, plain: ByteArray): SealedCredential {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val ciphertext = cipher.doFinal(plain)
        return SealedCredential(iv = cipher.iv, ciphertext = ciphertext)
    }

    private fun openKeyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    /** Null only when Keystore confirms the alias doesn't exist. An unreadable existing key throws instead. */
    private fun loadExistingSecretKey(): SecretKey? {
        val keyStore = openKeyStore()
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        if (keyStore.containsAlias(keyAlias)) throw GeneralSecurityException("Keystore key is temporarily unavailable")
        return null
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

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}

/** True for a missing or invalidated key, or ciphertext that the current key did not produce. */
internal fun Throwable.isPermanentKeyLoss(): Boolean =
    generateSequence(this) { it.cause }.take(8).any {
        it is CredentialKeyLostException ||
            it is KeyPermanentlyInvalidatedException ||
            it is AEADBadTagException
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

    /** The key is gone for good and has to be entered again. */
    fun simulateCorruption(message: String = AndroidKeystoreCredentialStore.INVALIDATED_KEY_MESSAGE) {
        storedKey = null
        simulatedError = message
    }

    /** Keystore can't unlock the key right now, but it is still saved. */
    fun simulateTemporaryFailure(message: String = AndroidKeystoreCredentialStore.TEMPORARY_FAILURE_MESSAGE) {
        simulatedError = message
    }

    fun endTemporaryFailure() {
        simulatedError = null
    }

    override fun hasKey(): Boolean = storedKey != null

    override fun readKey(): CredentialReadResult {
        simulatedError?.let { return CredentialReadResult.Unavailable(it) }
        val key = storedKey ?: return CredentialReadResult.Missing
        return CredentialReadResult.Found(key)
    }

    override fun saveKey(rawKey: String): Result<Unit> {
        storedKey = GeminiApiKeyFormat.normalizeOrNull(rawKey)
            ?: return Result.failure(IllegalArgumentException(GeminiApiKeyFormat.rejectionMessage(rawKey)))
        simulatedError = null
        return Result.success(Unit)
    }

    override fun clearKey() {
        storedKey = null
        simulatedError = null
    }

    override fun lastError(): String? = simulatedError
}
