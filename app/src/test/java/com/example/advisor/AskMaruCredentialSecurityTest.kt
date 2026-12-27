package com.example.advisor

import android.security.keystore.KeyPermanentlyInvalidatedException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.IllegalBlockSizeException
import kotlin.experimental.xor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruCredentialSecurityTest {

    @get:Rule
    val folder = TemporaryFolder()

    /** Reversible stand-in for Keystore that can be told to fail in specific ways. */
    private class FakeCipher : CredentialCipher {
        var encryptFailure: Exception? = null
        var decryptFailure: Exception? = null
        override fun encrypt(plain: ByteArray): SealedCredential {
            encryptFailure?.let { throw it }
            return SealedCredential(ByteArray(12) { 7 }, scramble(plain) + ByteArray(16))
        }
        override fun decrypt(sealed: SealedCredential): ByteArray {
            decryptFailure?.let { throw it }
            return scramble(sealed.ciphertext.copyOf(sealed.ciphertext.size - 16))
        }
        private fun scramble(bytes: ByteArray) = ByteArray(bytes.size) { bytes[it] xor 0x5A }
    }

    private val cipher = FakeCipher()
    private val file: File get() = File(folder.root, "credential.bin")
    private fun store() = AndroidKeystoreCredentialStore(folder.root, "credential.bin", cipher)

    private val malformedKeys = listOf(
        "", "   ", "short", "AIzaSy_has space_1234", "AIzaSy_line\nbreak_1234", "AIzaSy_tab\there_1234",
        "AIzaSy_\u200Bzero_width_1234", "AIzaSy_ünïcode_key_1234", "AIzaSy_\u0000control_1234",
        "\"AIzaSy_quoted_key_1234\"", "AIzaSy_\uD83D\uDD11emoji_1234", "A".repeat(5_000)
    )

    @Test
    fun malformedKeys_areRejectedBeforeStorage_withoutRepeatingThem() {
        for (store in listOf(store(), InMemoryAskMaruCredentialStore())) {
            assertTrue(store.saveKey(FAKE_KEY).isSuccess)
            for (bad in malformedKeys) {
                val failure = store.saveKey(bad).exceptionOrNull()
                assertNotNull("Accepted a malformed key", failure)
                bad.trim().takeIf { it.length >= 5 }?.let { assertFalse(failure.toString().contains(it)) }
            }
            assertEquals("A rejected key must not replace the saved one", CredentialReadResult.Found(FAKE_KEY), store.readKey())
        }
    }

    @Test
    fun wellFormedKeys_areAcceptedAndTrimmed() {
        for (good in listOf(FAKE_KEY, "AQ.Ab8RN6-synthetic_test.key", "abcDEF0123-_.~+/=")) {
            val store = store()
            assertTrue(store.saveKey("  $good\n").isSuccess)
            assertEquals(CredentialReadResult.Found(good), store.readKey())
        }
    }

    @Test
    fun client_refusesMalformedKeysBeforeBuildingARequest() = runTest {
        val gemini = RecordingGemini()
        for (bad in malformedKeys.filter { GeminiApiKeyFormat.normalizeOrNull(it) == null }) {
            val result = gemini.client.testConnection(bad, AdvisorModelConfig.DEFAULT_MODEL_ID)
            assertTrue(result is AdvisorRemoteResult.Failure)
            bad.trim().takeIf { it.length >= 5 }?.let { assertFalse(result.toString().contains(it)) }
        }
        assertEquals(0, gemini.requests.size)
    }

    @Test
    fun malformedStoredCredential_asksForTheKeyAgain_insteadOfCrashing() {
        // As an earlier version could have saved it.
        val sealed = cipher.encrypt("AIzaSy_\u200Bhidden_character_1234".toByteArray())
        file.writeBytes(byteArrayOf(1, 12) + sealed.iv + sealed.ciphertext)
        val store = store()
        assertTrue(store.hasKey())
        assertEquals(CredentialReadResult.Unavailable(AndroidKeystoreCredentialStore.MALFORMED_KEY_MESSAGE), store.readKey())
        assertFalse(store.hasKey())
        assertEquals(CredentialReadResult.Missing, store.readKey())
        assertTrue(store.saveKey(FAKE_KEY).isSuccess)
        assertNull(store.lastError())
    }

    @Test
    fun temporaryFailures_keepTheEncryptedCredential_andRecover() {
        val store = store()
        store.saveKey(FAKE_KEY)
        val saved = file.readBytes()
        val temporary = listOf(
            KeyStoreException("busy"),
            ProviderException("Keystore daemon restarting"),
            UnrecoverableKeyException("not right now"),
            InvalidKeyException("not right now"),
            IllegalBlockSizeException().apply { initCause(KeyStoreException("system error")) },
            IllegalStateException("unexpected")
        )
        for (failure in temporary) {
            cipher.decryptFailure = failure
            assertEquals(
                CredentialReadResult.Unavailable(AndroidKeystoreCredentialStore.TEMPORARY_FAILURE_MESSAGE),
                store.readKey()
            )
            assertTrue("Lost the key after ${failure.javaClass.simpleName}", store.hasKey())
            assertArrayEquals(saved, file.readBytes())
        }
        cipher.decryptFailure = null
        assertEquals(CredentialReadResult.Found(FAKE_KEY), store.readKey())
        assertNull(store.lastError())
    }

    @Test
    fun permanentlyLostKey_isDiscarded_andAskedForAgain() {
        val store = store()
        store.saveKey(FAKE_KEY)
        cipher.decryptFailure = CredentialKeyLostException()
        assertEquals(
            CredentialReadResult.Unavailable(AndroidKeystoreCredentialStore.INVALIDATED_KEY_MESSAGE),
            store.readKey()
        )
        assertFalse(store.hasKey())
        assertFalse(file.exists())
    }

    @Test
    fun onlyProvenKeyLoss_countsAsPermanent() {
        assertTrue(KeyPermanentlyInvalidatedException().isPermanentKeyLoss())
        assertTrue(AEADBadTagException().isPermanentKeyLoss())
        assertTrue(ProviderException(KeyPermanentlyInvalidatedException()).isPermanentKeyLoss())
        assertFalse(KeyStoreException("busy").isPermanentKeyLoss())
        assertFalse(InvalidKeyException("busy").isPermanentKeyLoss())
        assertFalse(UnrecoverableKeyException("busy").isPermanentKeyLoss())
        assertFalse(IllegalBlockSizeException().isPermanentKeyLoss())
    }

    @Test
    fun failedReplacement_keepsThePreviousCredential() {
        val store = store()
        store.saveKey(FAKE_KEY)
        cipher.encryptFailure = ProviderException("boom")
        val failure = store.saveKey("AIzaSy_REPLACEMENT_KEY_54321").exceptionOrNull()
        assertEquals(AndroidKeystoreCredentialStore.SAVE_ERROR_MESSAGE, failure?.message)
        assertTrue(store.hasKey())
        assertEquals(CredentialReadResult.Found(FAKE_KEY), store.readKey())

        cipher.encryptFailure = null
        assertTrue(store.saveKey("AIzaSy_REPLACEMENT_KEY_54321").isSuccess)
        assertEquals(CredentialReadResult.Found("AIzaSy_REPLACEMENT_KEY_54321"), store.readKey())
        assertEquals("No temporary copies left behind", listOf("credential.bin"), folder.root.list()!!.toList())
    }

    @Test
    fun damagedFile_isReportedAndClearedSafely() {
        file.writeBytes(ByteArray(64) { 9 })
        val store = store()
        assertEquals(CredentialReadResult.Unavailable(AndroidKeystoreCredentialStore.UNREADABLE_KEY_MESSAGE), store.readKey())
        assertFalse(store.hasKey())
    }

    @Test
    fun credential_isNeverPrintable() {
        val found = CredentialReadResult.Found(FAKE_KEY)
        assertFalse(found.toString().contains(FAKE_KEY))
        assertFalse("$found".contains("SYNTHETIC"))
        store().saveKey(FAKE_KEY)
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(FAKE_KEY))
    }
}
