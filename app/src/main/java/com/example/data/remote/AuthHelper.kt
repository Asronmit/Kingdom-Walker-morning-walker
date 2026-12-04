package com.example.data.remote

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.security.MessageDigest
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
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthMissingActivityForRecaptchaException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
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
    val appCtx = context.applicationContext
    val localPrefs = LocalPreferences(appCtx)

    if (Firebase.auth.currentUser != null) {
        scope.launch {
            runCatching { localPrefs.setOnboardingCompleted(true) }
        }
        onAuthSuccess()
        return
    }

    scope.launch {
        try {
            // Brief check in case FirebaseAuth is finishing cold-start restoration from disk
            if (Firebase.auth.currentUser != null) {
                runCatching { localPrefs.setOnboardingCompleted(true) }
                onAuthSuccess()
                return@launch
            }

            val savedSession = runCatching { localPrefs.getSavedAuthSessionOnce() }.getOrNull()

            // 1. If the user previously logged in on this device with Email & Password and hasn't signed out,
            // automatically sign them back in without asking them to log in again.
            if (savedSession != null &&
                savedSession.autoLoginEnabled &&
                savedSession.email.isNotBlank() &&
                savedSession.password.length >= 6
            ) {
                try {
                    withContext(NonCancellable) {
                        Firebase.auth.signInWithEmailAndPassword(
                            savedSession.email.trim(),
                            savedSession.password
                        ).await()
                    }
                    onAuthSuccess()
                    return@launch
                } catch (e: Exception) {
                    Log.w("Auth", "Silent email auto-sign-in failed: ${e.message}")
                }
            }

            // 2. If user explicitly signed out (autoLoginEnabled == false and authMethod is blank after sign-out),
            // do not force silent Google sign-in until they tap a login button.
            if (savedSession != null && !savedSession.autoLoginEnabled) {
                onUnauthenticated()
                return@launch
            }

            // 3. Silent Google CredentialManager auto-sign-in for authorized Google accounts on device
            val clientId = resolveDefaultWebClientId(context) ?: run {
                onUnauthenticated()
                return@launch
            }
            val activityContext = context as? Activity ?: run {
                onUnauthenticated()
                return@launch
            }
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(clientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val cred = credentialManager.getCredential(activityContext, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCred.idToken
                withContext(NonCancellable) {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    runCatching { localPrefs.saveGoogleAuthSession(googleCred.id) }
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
    onNoDeviceAccount: () -> Unit = {},
    onSha1Mismatch: (String?) -> Unit = {}
) {
    val localPrefs = LocalPreferences(context.applicationContext)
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
                val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                val token = googleCred.idToken
                withContext(NonCancellable) {
                    Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                    runCatching { localPrefs.saveGoogleAuthSession(googleCred.id) }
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
                        val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                        val token = googleCred.idToken
                        withContext(NonCancellable) {
                            Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                            runCatching { localPrefs.saveGoogleAuthSession(googleCred.id) }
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
                onAuthError = onAuthError,
                onSha1Mismatch = onSha1Mismatch
            )
        } catch (e: Exception) {
            Log.w("Auth", "Native Google Sign-In failed (${e.message}); falling back to Firebase Web Google OAuth for APK compatibility", e)
            startGoogleBrowserSignIn(
                context = context,
                onAuthSuccess = onAuthSuccess,
                onAuthError = { browserErr ->
                    onAuthError(browserErr.ifBlank { e.localizedMessage ?: "Sign-in failed. Please try again." })
                },
                onSha1Mismatch = onSha1Mismatch
            )
        }
    }
}

@Suppress("DEPRECATION")
fun getAppSigningSha1(context: Context): String? {
    return runCatching {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            info.signingInfo?.apkContentsSigners
        } else {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            info.signatures
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return null
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrNull()
}

/**
 * Browser-based Google OAuth sign-in via Firebase Auth for emulators/devices that do not yet have
 * a Google account signed into Android Settings.
 */
fun startGoogleBrowserSignIn(
    context: Context,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    onSha1Mismatch: (String?) -> Unit = {}
) {
    val activity = context as? Activity
    if (activity == null) {
        onAuthError("Unable to open browser sign-in from this screen.")
        return
    }
    val localPrefs = LocalPreferences(context.applicationContext)
    val provider = OAuthProvider.newBuilder("google.com")
        .addCustomParameter("prompt", "select_account")
        .build()
    val pending = Firebase.auth.pendingAuthResult
    val task = pending ?: Firebase.auth.startActivityForSignInWithProvider(activity, provider)
    task.addOnSuccessListener { result ->
        kotlinx.coroutines.MainScope().launch {
            runCatching { localPrefs.saveGoogleAuthSession(result?.user?.email) }
        }
        onAuthSuccess()
    }.addOnFailureListener { e ->
        val raw = e.localizedMessage.orEmpty()
        val isCertHashError = raw.contains("certificate hash", ignoreCase = true) ||
            raw.contains("INVALID_CERT_HASH", ignoreCase = true) ||
            (e as? FirebaseAuthException)?.errorCode?.contains("CERT_HASH", ignoreCase = true) == true
        if (isCertHashError) {
            Log.w("Auth", "Google OAuth requires SHA-1 registration in Firebase Console (INVALID_CERT_HASH)")
            val sha1 = getAppSigningSha1(context)
            onSha1Mismatch(sha1)
            val shaNote = if (sha1 != null) " Add this build's SHA-1 ($sha1) in Firebase Console → kingdom-walker-dc2e9 → Project Settings → Android App → Add fingerprint, or tap Use Email below." else " Add this build's SHA-1 fingerprint in Firebase Console → kingdom-walker-dc2e9 → Project Settings → Android App, or tap Use Email below."
            onAuthError("Google Sign-In blocked by Firebase: this preview APK's signing SHA-1 is not registered yet.$shaNote")
        } else {
            Log.e("Auth", "Google Browser OAuth failed", e)
            onAuthError(
                raw.ifBlank {
                    "Could not complete browser sign-in. Try the Email tab or add a Google account in device Settings."
                }
            )
        }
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

private fun mapEmailAuthError(e: Exception, isRegister: Boolean): String {
    val isExpectedUserError = e is FirebaseAuthInvalidCredentialsException ||
        e is FirebaseAuthWeakPasswordException ||
        e is FirebaseAuthUserCollisionException ||
        e is FirebaseAuthInvalidUserException ||
        e is FirebaseTooManyRequestsException
    if (isExpectedUserError) {
        Log.w("Auth", "Email ${if (isRegister) "registration" else "sign-in"} rejected: ${e.localizedMessage}")
    } else {
        Log.e("Auth", "Email ${if (isRegister) "registration" else "sign-in"} failed", e)
    }
    val raw = e.localizedMessage.orEmpty()
    if (raw.contains("CONFIGURATION_NOT_FOUND", ignoreCase = true)) {
        return "Firebase Authentication is not enabled yet for kingdom-walker-dc2e9. Open Firebase Console → Authentication → Get Started and enable Email/Password."
    }
    if (raw.contains("API_KEY_ANDROID_APP_BLOCKED", ignoreCase = true) || raw.contains("requests from this Android client application", ignoreCase = true)) {
        return "This build's SHA-1 certificate is not authorized on your Firebase API key. Add the APK's SHA-1 in Firebase Console → Project Settings."
    }
    return when (e) {
        is FirebaseAuthWeakPasswordException ->
            e.reason ?: "Password is too weak. Use at least 6 characters."
        is FirebaseAuthUserCollisionException ->
            "An account with this email already exists. Switch to Login above or use Forgot Password."
        is FirebaseAuthInvalidUserException ->
            when (e.errorCode) {
                "ERROR_USER_DISABLED" -> "This account has been disabled."
                else -> "No account found with this email. Switch to Register above to create one."
            }
        is FirebaseAuthInvalidCredentialsException ->
            when (e.errorCode) {
                "ERROR_INVALID_EMAIL" -> "Please enter a valid email address."
                else -> "Incorrect email or password. If you are new, switch to Register above."
            }
        is FirebaseNetworkException ->
            "Network error. Check your internet connection and try again."
        is FirebaseTooManyRequestsException ->
            "Too many failed attempts — Firebase temporarily paused sign-in from this device. Wait a few minutes, or tap Forgot password / Register below."
        is FirebaseAuthException ->
            when (e.errorCode) {
                "ERROR_OPERATION_NOT_ALLOWED" ->
                    "Email/Password sign-in is disabled in Firebase Console. Enable it in kingdom-walker-dc2e9 → Authentication → Sign-in method → Email/Password."
                "ERROR_INTERNAL_ERROR" ->
                    "Firebase Auth returned an internal error. Verify Email/Password is enabled in kingdom-walker-dc2e9 and your internet connection is active. ($raw)"
                else -> raw.ifBlank { "Authentication failed (${e.errorCode})." }
            }
        else -> raw.ifBlank {
            if (isRegister) "Could not create account. Please try again."
            else "Could not sign in with email. Please try again."
        }
    }
}

fun signInWithEmail(
    context: Context,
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
    val localPrefs = LocalPreferences(context.applicationContext)
    scope.launch {
        try {
            withContext(NonCancellable) {
                Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
                runCatching { localPrefs.saveEmailAuthSession(cleanEmail, password) }
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onAuthError(mapEmailAuthError(e, isRegister = false))
        }
    }
}

/**
 * Holds user-entered registration name and kingdom/territory name across the Firebase Auth
 * state transition so AuthStateListener never falls back to "Walker" or the email prefix.
 */
object PendingRegistrationData {
    @Volatile
    var fullName: String? = null
        private set

    @Volatile
    var kingdomName: String? = null
        private set

    fun set(fullName: String?, kingdomName: String?) {
        this.fullName = fullName?.trim()?.takeIf { it.isNotBlank() }
        this.kingdomName = kingdomName?.trim()?.takeIf { it.isNotBlank() }
    }

    fun clear() {
        fullName = null
        kingdomName = null
    }
}

fun registerWithEmail(
    context: Context,
    fullName: String,
    kingdomName: String = "",
    email: String,
    password: String,
    scope: CoroutineScope,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val cleanName = fullName.trim()
    val cleanKingdomRaw = kingdomName.trim()
    val cleanEmail = email.trim()
    if (cleanName.length < 2) {
        onAuthError("Please enter your full name (at least 2 characters).")
        return
    }
    if (cleanKingdomRaw.isNotEmpty() && cleanKingdomRaw.length < 2) {
        onAuthError("Kingdom / Territory name must be at least 2 characters.")
        return
    }
    if (!android.util.Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        onAuthError("Please enter a valid email address.")
        return
    }
    if (password.length < 6) {
        onAuthError("Password must be at least 6 characters.")
        return
    }
    val resolvedKingdom = cleanKingdomRaw.ifBlank { "${cleanName.substringBefore(" ")}'s Kingdom" }
    val localPrefs = LocalPreferences(context.applicationContext)
    // Store BEFORE createUserWithEmailAndPassword so AuthStateListener immediately receives the exact entered name & territory
    PendingRegistrationData.set(cleanName, resolvedKingdom)
    scope.launch {
        try {
            withContext(NonCancellable) {
                val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
                runCatching {
                    result.user?.updateProfile(
                        userProfileChangeRequest { displayName = cleanName }
                    )?.await()
                }.onFailure { err ->
                    Log.w("Auth", "Could not set displayName after email signup: ${err.message}")
                }
                runCatching { localPrefs.saveEmailAuthSession(cleanEmail, password) }
            }
            onAuthSuccess()
        } catch (e: CancellationException) {
            PendingRegistrationData.clear()
            throw e
        } catch (e: Exception) {
            PendingRegistrationData.clear()
            onAuthError(mapEmailAuthError(e, isRegister = true))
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
    pendingKingdomName: String? = null,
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
                    context = context,
                    credential = credential,
                    pendingDisplayName = pendingDisplayName,
                    pendingKingdomName = pendingKingdomName,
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
    context: Context,
    verificationId: String,
    smsCode: String,
    pendingDisplayName: String?,
    pendingKingdomName: String? = null,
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
            context = context,
            credential = credential,
            pendingDisplayName = pendingDisplayName,
            pendingKingdomName = pendingKingdomName,
            onAuthSuccess = onAuthSuccess,
            onAuthError = onAuthError
        )
    }
}

private suspend fun signInWithPhoneCredential(
    context: Context,
    credential: PhoneAuthCredential,
    pendingDisplayName: String?,
    pendingKingdomName: String? = null,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val localPrefs = LocalPreferences(context.applicationContext)
    val cleanName = pendingDisplayName?.trim().orEmpty()
    val cleanKingdom = pendingKingdomName?.trim().orEmpty()
    if (cleanName.isNotEmpty()) {
        val resolvedKingdom = cleanKingdom.ifBlank { "${cleanName.substringBefore(" ")}'s Kingdom" }
        PendingRegistrationData.set(cleanName, resolvedKingdom)
    }
    try {
        val result = Firebase.auth.signInWithCredential(credential).await()
        if (cleanName.isNotEmpty() && result.user?.displayName.isNullOrBlank()) {
            try {
                result.user?.updateProfile(
                    userProfileChangeRequest { displayName = cleanName }
                )?.await()
            } catch (e: Exception) {
                Log.w("Auth", "Could not update displayName on phone user: ${e.message}")
            }
        }
        runCatching { localPrefs.savePhoneAuthSession() }
        onAuthSuccess()
    } catch (e: CancellationException) {
        PendingRegistrationData.clear()
        throw e
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        PendingRegistrationData.clear()
        Log.w("Auth", "Invalid OTP code entered", e)
        onAuthError("Incorrect or expired OTP code. Please double-check and try again.")
    } catch (e: Exception) {
        PendingRegistrationData.clear()
        Log.e("Auth", "Phone credential sign-in failed", e)
        onAuthError(e.localizedMessage ?: "OTP verification failed. Please try again.")
    }
}

fun performSignOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    context: Context? = null,
    onSignOutComplete: () -> Unit = {}
) {
    PendingRegistrationData.clear()
    scope.launch {
        withContext(NonCancellable) {
            try {
                if (context != null) {
                    runCatching { LocalPreferences(context.applicationContext).clearSavedAuthSession() }
                }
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
