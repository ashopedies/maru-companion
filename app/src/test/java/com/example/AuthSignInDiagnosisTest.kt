package com.example

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.NoCredentialException
import com.example.domain.AppearanceSettings
import com.example.domain.WowClass
import com.example.ui.SignInActionResult
import com.example.ui.SignInFailurePhase
import com.example.ui.TwoPhaseSignInOutcome
import com.example.ui.classifyFirebaseSignInFailure
import com.example.ui.classifyGoogleCredentialFailure
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.executeTwoPhaseSignIn
import com.example.ui.sanitizeSafeErrorCode
import com.example.ui.theme.MaruTheme
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AuthSignInDiagnosisTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `picker cancellation produces visible retry hint and never calls Firebase`() = runTest {
        var firebaseCalled = false
        val outcome = executeTwoPhaseSignIn<String>(
            fetchGoogleIdToken = {
                throw GetCredentialCancellationException("User closed account picker for player@example.com")
            },
            signInWithFirebase = {
                firebaseCalled = true
                "uid-should-not-run"
            },
            hasValidSession = { it.isNotBlank() }
        )

        assertFalse(firebaseCalled)
        assertTrue(outcome is TwoPhaseSignInOutcome.Failure)
        val failure = (outcome as TwoPhaseSignInOutcome.Failure).failure
        assertEquals(SignInFailurePhase.CREDENTIAL_RETRIEVAL, failure.phase)
        assertTrue(failure.isRetryHint)
        assertTrue(failure.message.contains("try again", ignoreCase = true))
        assertFalse(failure.message.contains("player@example.com"))
    }

    @Test
    fun `credential retrieval error is distinguished from Firebase sign-in error`() = runTest {
        val credentialOutcome = executeTwoPhaseSignIn<String>(
            fetchGoogleIdToken = {
                throw GetCredentialCustomException(
                    type = "com.google.example.SECRET_TOKEN_eyJhbGciOiJSUzI1NiJ9",
                    errorMessage = "account=player@example.com idToken=eyJhbGciOiJSUzI1NiJ9.aaa.bbb"
                )
            },
            signInWithFirebase = { "uid-123" },
            hasValidSession = { it.isNotBlank() }
        )

        val credFailure = (credentialOutcome as TwoPhaseSignInOutcome.Failure).failure
        assertEquals(SignInFailurePhase.CREDENTIAL_RETRIEVAL, credFailure.phase)
        assertFalse(credFailure.message.contains("player@example.com"))
        assertFalse(credFailure.message.contains("eyJhbGci"))

        val firebaseOutcome = executeTwoPhaseSignIn<String>(
            fetchGoogleIdToken = { "eyJhbGciOiJSUzI1NiJ9.fake.token" },
            signInWithFirebase = {
                throw FirebaseAuthException(
                    "ERROR_INVALID_CREDENTIAL",
                    "Failed for player@example.com with token eyJhbGciOiJSUzI1NiJ9.fake.token"
                )
            },
            hasValidSession = { it.isNotBlank() }
        )

        val fbFailure = (firebaseOutcome as TwoPhaseSignInOutcome.Failure).failure
        assertEquals(SignInFailurePhase.FIREBASE_SIGN_IN, fbFailure.phase)
        assertEquals("ERROR_INVALID_CREDENTIAL", fbFailure.errorCode)
        assertTrue(fbFailure.title.contains("ERROR_INVALID_CREDENTIAL"))
        assertTrue(fbFailure.message.contains("ERROR_INVALID_CREDENTIAL"))
        assertFalse(fbFailure.title.contains("player@example.com"))
        assertFalse(fbFailure.message.contains("player@example.com"))
        assertFalse(fbFailure.message.contains("eyJhbGci"))
    }

    @Test
    fun `error code sanitizer rejects emails and JWT prefixes`() {
        assertEquals("ERROR_INVALID_CREDENTIAL", sanitizeSafeErrorCode("error_invalid_credential"))
        assertNull(sanitizeSafeErrorCode("player@example.com"))
        assertNull(sanitizeSafeErrorCode("eyJhbGciOiJSUzI1NiJ9"))
        assertNull(sanitizeSafeErrorCode("too short with spaces"))
    }

    @Test
    fun `firebase network error and credential no-account error classify cleanly`() {
        val noCred = classifyGoogleCredentialFailure(NoCredentialException("none"))
        assertEquals(SignInFailurePhase.CREDENTIAL_RETRIEVAL, noCred.phase)
        assertEquals("NO_CREDENTIAL", noCred.errorCode)

        val netErr = classifyFirebaseSignInFailure(FirebaseNetworkException("network down"))
        assertEquals(SignInFailurePhase.FIREBASE_SIGN_IN, netErr.phase)
        assertEquals("NETWORK_ERROR", netErr.errorCode)
        assertTrue(netErr.message.contains("NETWORK_ERROR"))
    }

    @Test
    fun `two phase sign-in succeeds when Google token and Firebase session both succeed`() = runTest {
        val outcome = executeTwoPhaseSignIn(
            fetchGoogleIdToken = { "valid-id-token" },
            signInWithFirebase = { "uid-maru-42" },
            hasValidSession = { it.isNotBlank() }
        )

        assertTrue(outcome is TwoPhaseSignInOutcome.Success)
        assertEquals("uid-maru-42", (outcome as TwoPhaseSignInOutcome.Success).session)
    }

    @Test
    fun `settings google backup shows retry hint on picker close, safe error code on Firebase failure, and connects on success`() {
        var attemptCount = 0
        var connectedUid: String? = null

        composeRule.setContent {
            MaruTheme {
                var signedInUid by remember { mutableStateOf<String?>(null) }
                SettingsBottomSheet(
                    appearance = AppearanceSettings(),
                    activeClass = WowClass.SHAMAN,
                    activeCharacterName = "Drug Freeyth",
                    onSetUseClassColor = {},
                    onSetMatchMaruLook = {},
                    onSetDarkTheme = {},
                    onDismiss = {},
                    signedInGoogleUid = signedInUid,
                    onGoogleSignedInForBackup = { uid ->
                        connectedUid = uid
                        signedInUid = uid
                    },
                    signInForBackupAction = {
                        attemptCount += 1
                        when (attemptCount) {
                            1 -> SignInActionResult.Failure(
                                classifyGoogleCredentialFailure(GetCredentialCancellationException("closed"))
                            )
                            2 -> SignInActionResult.Failure(
                                classifyFirebaseSignInFailure(
                                    FirebaseAuthException("ERROR_INVALID_CREDENTIAL", "secret@example.com")
                                )
                            )
                            else -> SignInActionResult.Success(user = null)
                        }
                    }
                )
            }
        }

        composeRule.waitForIdle()

        // Attempt 1: interactive picker closes -> visible retry hint in Settings backup card
        composeRule.onNodeWithTag("settings_backup_with_google_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_backup_error_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("try again", substring = true, ignoreCase = true)

        // Attempt 2: Firebase sign-in fails -> shows safe error code without leaking email
        composeRule.onNodeWithTag("settings_backup_with_google_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_backup_error_text")
            .performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("ERROR_INVALID_CREDENTIAL", substring = true)

        // Attempt 3: Google backup sign-in succeeds -> unlocks backup, restore, and disconnect controls
        composeRule.onNodeWithTag("settings_backup_with_google_button").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("google_connected", connectedUid)
        composeRule.onNodeWithTag("settings_backup_now_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_restore_from_google_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_disconnect_google_button").performScrollTo().assertIsDisplayed()
    }
}
