package com.example.data.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthMissingActivityForRecaptchaException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private fun resolveDefaultWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return runCatching { context.getString(resId) }.getOrNull()?.takeIf { it.isNotBlank() }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val activityContext = context as? Activity ?: run {
                onUnauthenticated()
                return@launch
            }
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                withContext(NonCancellable) {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    onNoDeviceAccount: () -> Unit = {}
) {
    val clientId = resolveDefaultWebClientId(context) ?: run {
        onAuthError("Google Sign-In configuration missing: add kingdom-walker-dc2e9 google-services.json with a Web OAuth client.")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val activityContext = context as? Activity
                ?: throw IllegalStateException("Activity context required for Google Sign-In")
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                withContext(NonCancellable) {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                }
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type returned.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "CredentialManager returned NoCredentialException; retrying with GetGoogleIdOption then Web OAuth", e)
            val activityContext = context as? Activity
            if (activityContext != null) {
                try {
                    val allAccountsOption = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(clientId)
                        .build()
                    val fallbackRequest = GetCredentialRequest.Builder()
                        .addCredentialOption(allAccountsOption)
                        .build()
                    val cred = credentialManager.getCredential(activityContext, fallbackRequest).credential
                    if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                        withContext(NonCancellable) {
                            Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                        }
                        onAuthSuccess()
                        return@launch
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (cancelEx: GetCredentialCancellationException) {
                    Log.w("Auth", "Fallback Google Sign-In cancelled: ${cancelEx.message}", cancelEx)
                    onAuthCancelled()
                    return@launch
                } catch (fallbackEx: Exception) {
                    Log.w("Auth", "Fallback GetGoogleIdOption unavailable (${fallbackEx.message}); opening Firebase Web Google OAuth")
                }
            }
            onNoDeviceAccount()
            // Automatically launch Firebase Browser Google OAuth so exported/release APKs
            // (different signing SHA-1) and devices without Play Services accounts still sign in cleanly.
            startGoogleBrowserSignIn(
                context = context,
                onAuthSuccess = onAuthSuccess,
                onAuthError = onAuthError
            )
        } catch (e: Exception) {
            Log.w("Auth", "Native Google Sign-In failed (${e.message}); falling back to Firebase Web Google OAuth for APK compatibility", e)
            startGoogleBrowserSignIn(
                context = context,
                onAuthSuccess = onAuthSuccess,
                onAuthError = { browserErr ->
                    onAuthError(browserErr.ifBlank { e.localizedMessage ?: "Sign-in failed. Please try again." })
                }
            )
        }
    }
}

/**
 * Browser-based Google OAuth sign-in via Firebase Auth for emulators/devices that do not yet have
 * a Google account signed into Android Settings.
 */
fun startGoogleBrowserSignIn(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Unable to open browser sign-in from this screen.")
        return
    }
    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()
    val pending = Firebase.auth.pendingAuthResult
    val task = pending ?: Firebase.auth.startActivityForSignInWithProvider(activity, provider)
    task.addOnSuccessListener {
        onAuthSuccess()
    }.addOnFailureListener { e ->
        Log.e("Auth", "Google Browser OAuth failed", e)
        onAuthError(
            e.localizedMessage
                ?: "Could not complete browser sign-in. Double-check your Google email address or add a Google account in device Settings."
        )
    }
}

/**
 * Opens Android's system Add Google Account flow so users on a fresh emulator or device can sign in
 * with their Google/Gmail account.
 */
fun launchAddGoogleAccountSettings(context: Context): Boolean {
    return try {
        val intent = Intent(Settings.ACTION_ADD_ACCOUNT).apply {
            putExtra(Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google"))
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.w("Auth", "Could not open Add Account screen: ${e.message}")
        false
    }
}

fun openFirebasePhoneAuthConsole(context: Context): Boolean {
    return try {
        val url = "https://console.firebase.google.com/project/kingdom-walker-dc2e9/authentication/providers"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        Log.w("Auth", "Could not open Firebase Console URL: ${e.message}")
        false
    }
}

fun signInWithEmail(
    email: String,
    password: String,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cleanEmail = email.trim()
    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onAuthError("Please enter a valid email address.")
        return
    }
    if (password.length < 6) {
        onAuthError("Password must be at least 6 characters.")
        return
    }
    scope.launch {
        try {
            withContext(NonCancellable) {
                Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            onAuthError("Incorrect email or password. Please check your credentials.")
        } catch (e: FirebaseAuthException) {
            onAuthError(e.localizedMessage ?: "Email sign-in failed (${e.errorCode}).")
        } catch (e: Exception) {
            onAuthError(e.localizedMessage ?: "Could not sign in with email.")
        }
    }
}

fun registerWithEmail(
    fullName: String,
    email: String,
    password: String,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cleanName = fullName.trim()
    val cleanEmail = email.trim()
    if (cleanName.length < 2) {
        onAuthError("Please enter your full name.")
        return
    }
    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onAuthError("Please enter a valid email address.")
        return
    }
    if (password.length < 8) {
        onAuthError("Use a strong password of at least 8 characters.")
        return
    }
    scope.launch {
        try {
            withContext(NonCancellable) {
                val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
                result.user?.updateProfile(
                    userProfileChangeRequest { displayName = cleanName }
                )?.await()
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            onAuthError(e.localizedMessage ?: "Registration failed (${e.errorCode}).")
        } catch (e: Exception) {
            onAuthError(e.localizedMessage ?: "Could not create account.")
        }
    }
}

fun sendEmailPasswordReset(
    email: String,
    scope: CoroutineScope,
    onSent: () -> Unit,
    onError: (String) -> Unit
) {
    val cleanEmail = email.trim()
    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onError("Enter your account email above to receive a password reset link.")
        return
    }
    scope.launch {
        try {
            Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
            onSent()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e.localizedMessage ?: "Could not send password reset email.")
        }
    }
}

/**
 * Initiates real Firebase Phone Number OTP verification via SMS / Play Integrity / reCAPTCHA.
 * Phone Sign-In must be enabled in Firebase Console (kingdom-walker-dc2e9) -> Authentication -> Sign-in method -> Phone.
 */
fun startPhoneOtpVerification(
    context: Context,
    phoneNumberE164: String,
    pendingDisplayName: String?,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    scope: CoroutineScope,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Unable to start phone verification from this screen.")
        return
    }

    val normalized = phoneNumberE164.replace(Regex("[\\s\\-()]"), "")
    if (!normalized.startsWith("+") || normalized.length < 8 || normalized.length > 16) {
        onAuthError("Please enter a valid phone number with country code (e.g. +91 9876543210).")
        return
    }

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            Log.d("Auth", "Phone OTP auto-verified")
            scope.launch {
                signInWithPhoneCredential(
                    credential = credential,
                    pendingDisplayName = pendingDisplayName,
                    onAuthSuccess = onAuthSuccess,
                    onAuthError = onAuthError
                )
            }
        }

        override fun onVerificationFailed(e: FirebaseException) {
            Log.e("Auth", "Firebase Phone OTP verification failed", e)
            val message = when (e) {
                is FirebaseAuthInvalidCredentialsException ->
                    "Invalid phone number format. Include your country code and check digits."
                is FirebaseTooManyRequestsException ->
                    "SMS quota temporarily reached. Please wait or sign in with Google or Email."
                is FirebaseAuthMissingActivityForRecaptchaException ->
                    "reCAPTCHA verification requires an active screen. Please try again."
                else ->
                    e.localizedMessage
                        ?: "Firebase Phone Auth failed. Ensure Phone Sign-In is enabled in kingdom-walker-dc2e9 and SHA-1/SHA-256 are registered."
            }
            onAuthError(message)
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            Log.d("Auth", "Phone OTP code sent successfully")
            onCodeSent(verificationId, token)
        }
    }

    try {
        val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
            .setPhoneNumber(normalized)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    } catch (e: Exception) {
        Log.e("Auth", "PhoneAuthProvider launch failed", e)
        onAuthError(e.localizedMessage ?: "Could not start Firebase Phone OTP verification.")
    }
}

fun verifyPhoneOtpCode(
    verificationId: String,
    smsCode: String,
    pendingDisplayName: String?,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cleanCode = smsCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
        onAuthError("Please enter the full 6-digit OTP code.")
        return
    }
    scope.launch {
        val credential = PhoneAuthProvider.getCredential(verificationId, cleanCode)
        signInWithPhoneCredential(
            credential = credential,
            pendingDisplayName = pendingDisplayName,
            onAuthSuccess = onAuthSuccess,
            onAuthError = onAuthError
        )
    }
}

private suspend fun signInWithPhoneCredential(
    credential: PhoneAuthCredential,
    pendingDisplayName: String?,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    try {
        val result = Firebase.auth.signInWithCredential(credential).await()
        val cleanName = pendingDisplayName?.trim().orEmpty()
        if (cleanName.isNotEmpty() && result.user?.displayName.isNullOrBlank()) {
            try {
                result.user?.updateProfile(
                    userProfileChangeRequest { displayName = cleanName }
                )?.await()
            } catch (e: Exception) {
                Log.w("Auth", "Could not update displayName on phone user: ${e.message}")
            }
        }
        onAuthSuccess()
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        Log.w("Auth", "Invalid OTP code entered", e)
        onAuthError("Incorrect or expired OTP code. Please double-check and try again.")
    } catch (e: Exception) {
        Log.e("Auth", "Phone credential sign-in failed", e)
        onAuthError(e.localizedMessage ?: "OTP verification failed. Please try again.")
    }
}

fun performSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}
