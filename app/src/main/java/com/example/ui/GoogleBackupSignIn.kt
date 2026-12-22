package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialCustomException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

enum class SignInFailurePhase {
    CREDENTIAL_RETRIEVAL,
    FIREBASE_SIGN_IN
}

data class SignInFailureUi(
    val phase: SignInFailurePhase,
    val title: String,
    val message: String,
    val errorCode: String? = null,
    val isRetryHint: Boolean = false
)

sealed interface SignInActionResult {
    data class Success(val user: FirebaseUser? = null) : SignInActionResult
    data class Failure(val failure: SignInFailureUi) : SignInActionResult
}

internal sealed interface TwoPhaseSignInOutcome<out T> {
    data class Success<T>(val session: T) : TwoPhaseSignInOutcome<T>
    data class Failure(val failure: SignInFailureUi) : TwoPhaseSignInOutcome<Nothing>
}

internal class MissingWebClientIdException : Exception("Missing default_web_client_id")
internal class UnexpectedCredentialTypeException : Exception("Unexpected Google credential type")

private val SAFE_ERROR_CODE_REGEX = Regex("^[A-Z0-9_\\-]{3,64}$")

internal fun sanitizeSafeErrorCode(raw: String?): String? {
    val normalized = raw?.trim()?.uppercase() ?: return null
    if (!SAFE_ERROR_CODE_REGEX.matches(normalized)) return null
    // Guard against accidentally surfacing a base64 JWT prefix or token-like string.
    if (normalized.startsWith("EYJ")) return null
    return normalized
}

internal fun classifyGoogleCredentialFailure(error: Throwable): SignInFailureUi = when (error) {
    is GetCredentialCancellationException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Sign-in didn't finish",
        message = "Google sign-in closed before completing. Tap Sign in with Google to try again.",
        errorCode = "PICKER_CLOSED",
        isRetryHint = true
    )

    is NoCredentialException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "No Google account returned",
        message = "Google couldn't return an eligible account on this device. Tap Sign in with Google to try again.",
        errorCode = "NO_CREDENTIAL"
    )

    is GetCredentialInterruptedException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google sign-in interrupted",
        message = "Google sign-in was interrupted before finishing. Tap Sign in with Google to try again.",
        errorCode = "CREDENTIAL_INTERRUPTED"
    )

    is GetCredentialProviderConfigurationException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google sign-in unavailable",
        message = "Google Play services credential provider isn't ready on this device. Update Play services and try again.",
        errorCode = "PROVIDER_CONFIGURATION"
    )

    is GetCredentialUnsupportedException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google sign-in unsupported",
        message = "Credential Manager sign-in isn't supported on this device.",
        errorCode = "CREDENTIAL_UNSUPPORTED"
    )

    is MissingWebClientIdException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google sign-in configuration missing",
        message = "This build is missing its Google web client configuration (MISSING_WEB_CLIENT_ID).",
        errorCode = "MISSING_WEB_CLIENT_ID"
    )

    is UnexpectedCredentialTypeException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Unexpected Google credential",
        message = "Google returned an unexpected credential type. Tap Sign in with Google to try again.",
        errorCode = "UNEXPECTED_CREDENTIAL_TYPE"
    )

    is GoogleIdTokenParsingException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google credential step failed",
        message = "Google returned a credential Maru couldn't read. Please try again.",
        errorCode = "INVALID_GOOGLE_TOKEN_PAYLOAD"
    )

    is GetCredentialCustomException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google credential step failed",
        message = "Google didn't return a sign-in credential (GOOGLE_CREDENTIAL_ERROR). Please try again.",
        errorCode = "GOOGLE_CREDENTIAL_ERROR"
    )

    is GetCredentialException -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google credential step failed",
        message = "Couldn't retrieve a Google sign-in credential. Please try again.",
        errorCode = "GOOGLE_CREDENTIAL_FAILED"
    )

    else -> SignInFailureUi(
        phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
        title = "Google credential step failed",
        message = "Couldn't retrieve a Google sign-in credential. Please try again.",
        errorCode = "GOOGLE_CREDENTIAL_FAILED"
    )
}

internal fun classifyFirebaseSignInFailure(error: Throwable): SignInFailureUi = when (error) {
    is FirebaseAuthException -> {
        val safeCode = sanitizeSafeErrorCode(error.errorCode)
        val suffix = safeCode?.let { " ($it)" }.orEmpty()
        SignInFailureUi(
            phase = SignInFailurePhase.FIREBASE_SIGN_IN,
            title = "Firebase sign-in failed$suffix",
            message = "Google returned your account, but Firebase sign-in failed$suffix. Please try again.",
            errorCode = safeCode
        )
    }

    is FirebaseNetworkException -> SignInFailureUi(
        phase = SignInFailurePhase.FIREBASE_SIGN_IN,
        title = "Firebase sign-in failed (NETWORK_ERROR)",
        message = "Google returned your account, but Firebase couldn't reach the network (NETWORK_ERROR). Check your connection and try again.",
        errorCode = "NETWORK_ERROR"
    )

    is FirebaseTooManyRequestsException -> SignInFailureUi(
        phase = SignInFailurePhase.FIREBASE_SIGN_IN,
        title = "Firebase sign-in failed (TOO_MANY_REQUESTS)",
        message = "Too many Firebase sign-in attempts (TOO_MANY_REQUESTS). Wait a moment and try again.",
        errorCode = "TOO_MANY_REQUESTS"
    )

    is FirebaseException -> SignInFailureUi(
        phase = SignInFailurePhase.FIREBASE_SIGN_IN,
        title = "Firebase sign-in failed (FIREBASE_ERROR)",
        message = "Google returned your account, but Firebase sign-in failed (FIREBASE_ERROR). Please try again.",
        errorCode = "FIREBASE_ERROR"
    )

    else -> SignInFailureUi(
        phase = SignInFailurePhase.FIREBASE_SIGN_IN,
        title = "Firebase sign-in failed",
        message = "Google returned your account, but Firebase sign-in couldn't complete. Please try again.",
        errorCode = null
    )
}

internal suspend fun <T> executeTwoPhaseSignIn(
    fetchGoogleIdToken: suspend () -> String,
    signInWithFirebase: suspend (String) -> T?,
    hasValidSession: (T) -> Boolean
): TwoPhaseSignInOutcome<T> {
    val googleIdToken = try {
        fetchGoogleIdToken()
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Interactive Google Sign-In picker closed before completing.")
        return TwoPhaseSignInOutcome.Failure(classifyGoogleCredentialFailure(e))
    } catch (e: Exception) {
        val failure = classifyGoogleCredentialFailure(e)
        Log.w("Auth", "Google credential retrieval failed (${failure.errorCode ?: e.javaClass.simpleName}).")
        return TwoPhaseSignInOutcome.Failure(failure)
    }

    if (googleIdToken.isBlank()) {
        Log.w("Auth", "Google credential retrieval returned an empty ID token.")
        return TwoPhaseSignInOutcome.Failure(
            SignInFailureUi(
                phase = SignInFailurePhase.CREDENTIAL_RETRIEVAL,
                title = "Google credential step failed",
                message = "Google didn't return a usable sign-in credential. Please try again.",
                errorCode = "EMPTY_GOOGLE_ID_TOKEN"
            )
        )
    }

    val session = try {
        signInWithFirebase(googleIdToken)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val failure = classifyFirebaseSignInFailure(e)
        Log.w("Auth", "Firebase sign-in failed (${failure.errorCode ?: e.javaClass.simpleName}).")
        return TwoPhaseSignInOutcome.Failure(failure)
    }

    if (session == null || !hasValidSession(session)) {
        Log.w("Auth", "Firebase sign-in returned no active user session.")
        return TwoPhaseSignInOutcome.Failure(
            SignInFailureUi(
                phase = SignInFailurePhase.FIREBASE_SIGN_IN,
                title = "Firebase sign-in incomplete",
                message = "Firebase sign-in didn't return an active session. Please try again.",
                errorCode = "NO_ACTIVE_SESSION"
            )
        )
    }

    return TwoPhaseSignInOutcome.Success(session)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun resolveDefaultWebClientId(context: Context): String {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    return if (resId != 0) context.getString(resId).trim() else ""
}

private suspend fun retrieveInteractiveGoogleIdToken(context: Context): String {
    val activityContext = context.findActivity() ?: context
    val credentialManager = CredentialManager.create(activityContext)
    val webClientId = resolveDefaultWebClientId(context)
    if (webClientId.isEmpty()) {
        throw MissingWebClientIdException()
    }
    val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(webClientId)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInWithGoogleOption)
        .build()
    val result = credentialManager.getCredential(activityContext, request)
    val credential = result.credential
    if (credential is CustomCredential &&
        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
    ) {
        val googleToken = GoogleIdTokenCredential.createFrom(credential.data)
        return googleToken.idToken
    }
    throw UnexpectedCredentialTypeException()
}

suspend fun performInteractiveGoogleSignIn(context: Context): SignInActionResult {
    return when (
        val outcome = executeTwoPhaseSignIn(
            fetchGoogleIdToken = { retrieveInteractiveGoogleIdToken(context) },
            signInWithFirebase = { idToken ->
                val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
                val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
                authResult.user ?: Firebase.auth.currentUser
            },
            hasValidSession = { user -> user.uid.isNotBlank() }
        )
    ) {
        is TwoPhaseSignInOutcome.Success -> SignInActionResult.Success(outcome.session)
        is TwoPhaseSignInOutcome.Failure -> SignInActionResult.Failure(outcome.failure)
    }
}

suspend fun signOutUser(context: Context) {
    withContext(NonCancellable) {
        runCatching {
            val credentialManager = CredentialManager.create(context)
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }.onFailure { err ->
            Log.w("Auth", "Credential state clear warning (${err.javaClass.simpleName}).")
        }
        Firebase.auth.signOut()
    }
}
