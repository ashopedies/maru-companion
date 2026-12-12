package com.example.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import com.example.R
import com.example.ui.theme.maruColors
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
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
import kotlinx.coroutines.launch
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

suspend fun attemptAutoSignIn(context: Context): Boolean {
    if (Firebase.auth.currentUser != null) return true
    val activityContext = context.findActivity() ?: context
    val credentialManager = CredentialManager.create(activityContext)
    val webClientId = resolveDefaultWebClientId(context)
    if (webClientId.isEmpty()) return false
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(webClientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    val googleIdToken = try {
        val result = credentialManager.getCredential(activityContext, request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            GoogleIdTokenCredential.createFrom(credential.data).idToken
        } else {
            return false
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: NoCredentialException) {
        Log.d("Auth", "No previously authorized Google account for silent auto sign-in.")
        return false
    } catch (e: GetCredentialCancellationException) {
        Log.w("Auth", "Silent auto sign-in cancelled before completing.")
        return false
    } catch (e: Exception) {
        Log.w("Auth", "Silent auto sign-in credential step skipped (${e.javaClass.simpleName}).")
        return false
    }

    if (googleIdToken.isBlank()) return false

    return try {
        val firebaseCred = GoogleAuthProvider.getCredential(googleIdToken, null)
        val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
        val user = authResult.user ?: Firebase.auth.currentUser
        user != null && user.uid.isNotBlank()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val failure = classifyFirebaseSignInFailure(e)
        Log.w("Auth", "Silent auto sign-in Firebase step skipped (${failure.errorCode ?: e.javaClass.simpleName}).")
        false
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

@Composable
fun AuthScreen(
    modifier: Modifier = Modifier,
    onSignedIn: (FirebaseUser) -> Unit = {},
    onSignInCompleted: () -> Unit = {},
    initialFailure: SignInFailureUi? = null,
    signInAction: (suspend () -> SignInActionResult)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(false) }
    var failureUi by remember { mutableStateOf(initialFailure) }

    val bgGradient = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.surface,
            MaterialTheme.colorScheme.background
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgGradient)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Hero Tavern Banner featuring cute anime Maru
            Surface(
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(228.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_maru_anime_hero_1796557522390),
                        contentDescription = "Maru the Shiba Inu tavern guide",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.28f),
                                        MaterialTheme.colorScheme.background.copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(20.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "WOW FOREVER COMPANION",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.auth_title),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.auth_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Feature highlights
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.auth_pitch),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    AuthFeatureRow(
                        icon = Icons.Filled.Insights,
                        title = "Dynamic Cap-Aware Sims & Gear Upgrades",
                        subtitle = "Finite-difference stat weights, 1–60 longevity tags, and spell downrank HPM."
                    )
                    AuthFeatureRow(
                        icon = Icons.Filled.Storefront,
                        title = "AH Price History, Crafting Margins & GPH",
                        subtitle = "35-day rolling auction prices, profession cost routes, and craft-vs-buy margins."
                    )
                    AuthFeatureRow(
                        icon = Icons.Filled.Shield,
                        title = "Synced Across Your Devices",
                        subtitle = "Characters, /simc imports, sim profiles, and saved gold plans follow you automatically."
                    )
                }
            }

            // Visible retry or diagnostic status directly above the sign-in button
            failureUi?.let { failure ->
                AuthFailureBanner(
                    failure = failure,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("auth_status_banner")
                )
            }

            // Primary Google Sign-In CTA (Jetpack Credential Manager)
            Button(
                onClick = {
                    if (isLoading) return@Button
                    failureUi = null
                    isLoading = true
                    scope.launch {
                        try {
                            val result = signInAction?.invoke() ?: performInteractiveGoogleSignIn(context)
                            when (result) {
                                is SignInActionResult.Success -> {
                                    result.user?.let(onSignedIn)
                                    onSignInCompleted()
                                }

                                is SignInActionResult.Failure -> {
                                    failureUi = result.failure
                                }
                            }
                        } finally {
                            isLoading = false
                        }
                    }
                },
                enabled = !isLoading,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("google_sign_in_button")
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Signing in with Google…",
                        style = MaterialTheme.typography.titleSmall
                    )
                } else {
                    Text(
                        text = stringResource(R.string.auth_sign_in_google),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = "Sign in with Google to sync your Forever roster, sim profiles, and saved gold plans securely in the cloud.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.maruColors.mutedText,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun AuthFailureBanner(
    failure: SignInFailureUi,
    modifier: Modifier = Modifier
) {
    val containerColor = if (failure.isRetryHint) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.maruColors.alertRedContainer
    }
    val accentColor = if (failure.isRetryHint) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.maruColors.alertRed
    }
    val borderColor = if (failure.isRetryHint) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
    } else {
        MaterialTheme.maruColors.alertRed.copy(alpha = 0.6f)
    }
    val phaseLabel = when (failure.phase) {
        SignInFailurePhase.CREDENTIAL_RETRIEVAL -> if (failure.isRetryHint) null else "Google credential step"
        SignInFailurePhase.FIREBASE_SIGN_IN -> "Firebase sign-in step"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(
                imageVector = if (failure.isRetryHint) Icons.Filled.Info else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp)
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (phaseLabel != null) {
                    Text(
                        text = phaseLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor.copy(alpha = 0.85f),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("auth_status_phase")
                    )
                }
                Text(
                    text = failure.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = accentColor,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("auth_status_title")
                )
                Text(
                    text = failure.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = accentColor,
                    modifier = Modifier.testTag("auth_status_message")
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
