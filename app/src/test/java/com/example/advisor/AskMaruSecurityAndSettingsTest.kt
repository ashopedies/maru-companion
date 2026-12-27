package com.example.advisor

import com.example.data.MaruTransferBundle
import com.example.data.PersonalLocalState
import com.example.data.PhoneTransferCodec
import com.example.ui.MaruUiState
import com.example.ui.controllers.AskMaruController
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AskMaruSecurityAndSettingsTest {

    private class CountingFakeRemoteClient : AdvisorRemoteClient {
        var generateCalls = 0
        var testCalls = 0

        override suspend fun generateAdvice(
            apiKey: String,
            modelId: String,
            contextBundle: AskMaruContextBundle,
            recentHistory: List<AskMaruMessage>,
            userQuestion: String
        ): AdvisorRemoteResult {
            generateCalls++
            return AdvisorRemoteResult.Success(
                rawText = """{"headline":"OK","summary":"Test reply.","recommendations":[],"itemIds":[],"caveats":[],"followUpPrompts":[]}"""
            )
        }

        override suspend fun testConnection(apiKey: String, modelId: String): AdvisorRemoteResult {
            testCalls++
            return AdvisorRemoteResult.Success(rawText = "OK")
        }
    }

    @Test
    fun defaults_featureDisabled_heliumSelected_limit30_memoryOff() {
        val prefs = InMemoryAskMaruSettingsStore().load(nowMs = 1_760_000_000_000L)
        assertFalse(prefs.isEnabled)
        assertEquals(AdvisorModelConfig.DEFAULT_MODEL_ID, prefs.selectedModelId)
        assertEquals("gemini-helium", prefs.selectedModelId)
        assertEquals(30, prefs.dailyLimit)
        assertEquals(0, prefs.dailyRequestCount)
        assertFalse(prefs.includeMemoryContext)
        assertFalse(AdvisorModelConfig.models.any { it.id.contains("2.5-flash") })
    }

    @Test
    fun credentialStore_saveReplaceDeleteAndCorruptionRecovery_neverExposesPlaintextInUiState() {
        val testSecret = "AIzaSy_DO_NOT_LEAK_TEST_KEY_98765"
        val replacementSecret = "AIzaSy_REPLACEMENT_KEY_54321"
        val settings = InMemoryAskMaruSettingsStore()
        val creds = InMemoryAskMaruCredentialStore()
        val remote = CountingFakeRemoteClient()
        val scope = TestScope(StandardTestDispatcher())
        val controller = AskMaruController(
            scope = scope,
            settingsStore = settings,
            credentialStore = creds,
            remoteClient = remote
        )

        controller.setEnabled(true)
        assertTrue(controller.saveApiKey(testSecret).isSuccess)
        assertTrue(controller.state.value.hasApiKey)
        assertFalse(controller.state.value.toString().contains(testSecret))
        assertFalse(MaruUiState(askMaru = controller.state.value).toString().contains(testSecret))

        // Replace key
        assertTrue(controller.saveApiKey(replacementSecret).isSuccess)
        assertEquals(CredentialReadResult.Found(replacementSecret), creds.readKey())
        assertFalse(controller.state.value.toString().contains(replacementSecret))

        // Simulate Keystore invalidation / corruption
        creds.simulateCorruption()
        controller.syncSessionAndKnowledge(MaruUiState())
        controller.testConnection()
        assertFalse(controller.state.value.hasApiKey)
        assertTrue(controller.state.value.credentialError != null)

        // Delete clears cleanly
        controller.removeApiKey()
        assertFalse(controller.state.value.hasApiKey)
        assertNull(controller.state.value.credentialError)
        assertEquals(0, remote.generateCalls)
        assertEquals(0, remote.testCalls)
    }

    @Test
    fun dailyQuota_utcRollover_andModelSwitchDoesNotResetCounter() {
        val day1Ms = 1_767_225_600_000L // 2026-01-01T00:00:00Z
        val day2Ms = day1Ms + 24L * 60L * 60L * 1000L
        val store = InMemoryAskMaruSettingsStore()

        val (_, count1) = store.incrementDailyRequestCount(day1Ms)
        assertEquals(1, count1)
        val (_, count2) = store.incrementDailyRequestCount(day1Ms)
        assertEquals(2, count2)

        // Changing models must never reset daily counter
        store.setSelectedModelId(AdvisorModelConfig.LIGHTWEIGHT_MODEL_ID)
        val afterSwitch = store.load(day1Ms)
        assertEquals(AdvisorModelConfig.LIGHTWEIGHT_MODEL_ID, afterSwitch.selectedModelId)
        assertEquals(2, afterSwitch.dailyRequestCount)

        // Next UTC day rolls over cleanly to 0
        val nextDay = store.load(day2Ms)
        assertEquals(0, nextDay.dailyRequestCount)
    }

    @Test
    fun phoneTransferCodec_doesNotExportAskMaruSecretsOrSettings() {
        val bundle = MaruTransferBundle(
            exportedAtEpochMs = 1_767_225_600_000L,
            preferences = null,
            characters = emptyList(),
            simProfiles = emptyList(),
            personalState = PersonalLocalState()
        )
        val encoded = PhoneTransferCodec.encodeBundle(bundle)
        assertFalse(encoded.contains("gemini", ignoreCase = true))
        assertFalse(encoded.contains("ask_maru", ignoreCase = true))
        assertFalse(encoded.contains("apiKey", ignoreCase = true))
        assertFalse(encoded.contains("AIzaSy", ignoreCase = true))
    }

    @Test
    fun backupXmlRules_excludeAskMaruPrefs_andHaveNoInvalidNoBackupDomain() {
        val backupXml = resolveResXml("backup_rules.xml")
        val extractionXml = resolveResXml("data_extraction_rules.xml")

        assertTrue(backupXml.contains("maru_ask_maru_local_prefs.xml"))
        assertFalse("backup_rules.xml must not contain invalid domain=\"no_backup\"", backupXml.contains("domain=\"no_backup\""))

        assertTrue(extractionXml.contains("maru_ask_maru_local_prefs.xml"))
        assertFalse("data_extraction_rules.xml must not contain invalid domain=\"no_backup\"", extractionXml.contains("domain=\"no_backup\""))
        assertEquals(
            "Both cloud-backup and device-transfer must exclude maru_ask_maru_local_prefs.xml",
            2,
            Regex("""maru_ask_maru_local_prefs\.xml""").findAll(extractionXml).count()
        )
    }

    @Test
    fun contextualPrefillAndSync_makeZeroAutomaticNetworkCalls() {
        val remote = CountingFakeRemoteClient()
        val scope = TestScope(StandardTestDispatcher())
        val controller = AskMaruController(
            scope = scope,
            settingsStore = InMemoryAskMaruSettingsStore(),
            credentialStore = InMemoryAskMaruCredentialStore("AIzaSy_FAKE_KEY_FOR_ZERO_CALL_TEST"),
            remoteClient = remote
        )

        controller.setEnabled(true)
        controller.syncSessionAndKnowledge(MaruUiState())
        controller.prepareContextualPrompt(
            prompt = "Should I craft this?",
            focus = AskMaruFocusContext(itemId = 1234, label = "Test Flask", intentHint = AskMaruIntent.CRAFTING)
        )
        assertEquals("Should I craft this?", controller.state.value.draftText)
        assertEquals(0, remote.generateCalls)
        assertEquals(0, remote.testCalls)
    }

    private fun resolveResXml(name: String): String {
        val candidates = listOf(
            File("src/main/res/xml/$name"),
            File("app/src/main/res/xml/$name")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $name in test working directory ${File(".").absolutePath}")
        return file.readText()
    }
}
