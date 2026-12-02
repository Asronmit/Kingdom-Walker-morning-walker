package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.launchAddGoogleAccountSettings
import com.example.data.remote.onGoogleSignInClicked
import com.example.data.remote.openFirebasePhoneAuthConsole
import com.example.data.remote.startGoogleBrowserSignIn
import com.example.data.remote.startPhoneOtpVerification
import com.example.data.remote.verifyPhoneOtpCode
import com.example.ui.components.AvatarBadge
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.RoyalGoldButton
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryBlue
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import com.example.ui.theme.TerritoryRed
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

private enum class AuthMethodMode { GOOGLE, PHONE_OTP }
private enum class AuthTabMode { LOGIN, REGISTER }

private data class CountryDialCode(val flag: String, val code: String, val label: String)

private val COUNTRY_DIAL_CODES = listOf(
    CountryDialCode("IN", "+91", "India (+91)"),
    CountryDialCode("US", "+1", "United States (+1)"),
    CountryDialCode("NP", "+977", "Nepal (+977)"),
    CountryDialCode("UK", "+44", "United Kingdom (+44)"),
    CountryDialCode("AU", "+61", "Australia (+61)"),
    CountryDialCode("AE", "+971", "UAE (+971)"),
    CountryDialCode("SG", "+65", "Singapore (+65)"),
    CountryDialCode("CA", "+1", "Canada (+1)")
)

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit,
    onLocalPhoneVerified: (phoneE164: String, fullName: String?) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var authMethod by remember { mutableStateOf(AuthMethodMode.PHONE_OTP) }
    var authTab by remember { mutableStateOf(AuthTabMode.LOGIN) }
    var selectedCountry by remember { mutableStateOf(COUNTRY_DIAL_CODES.first()) }
    var countryDropdownOpen by remember { mutableStateOf(false) }

    var registerFullName by remember { mutableStateOf("") }
    var phoneDigits by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }

    var verificationId by remember { mutableStateOf<String?>(null) }
    var expectedLocalOtp by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var resendSecondsRemaining by remember { mutableIntStateOf(0) }

    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var showAccountRecoveryActions by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    LaunchedEffect(resendSecondsRemaining) {
        if (resendSecondsRemaining > 0) {
            delay(1000L)
            resendSecondsRemaining--
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = RoyalGold,
        unfocusedBorderColor = Color(0x4D7FA4E6),
        focusedLabelColor = RoyalGold,
        unfocusedLabelColor = Color(0xFFA7B7D4),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedContainerColor = Color(0x4007111F),
        unfocusedContainerColor = Color(0x3307111F)
    )

    val formattedE164 = remember(selectedCountry, phoneDigits) {
        val cleaned = phoneDigits.filter { it.isDigit() }
        if (phoneDigits.trim().startsWith("+")) {
            "+" + cleaned
        } else {
            "${selectedCountry.code}$cleaned"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Cinematic Mountain Castle Hero matching prototype #3
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(265.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_castle_splash_1796186238734),
                    contentDescription = "Step Kingdom castle backdrop",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x9907111F), Color(0x4407111F), MidnightNavy)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 18.dp, start = 20.dp, end = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Step Kingdom",
                        style = MaterialTheme.typography.displayMedium.copy(
                            brush = Brush.verticalGradient(listOf(Color(0xFFFFF2B2), RoyalGold))
                        )
                    )
                    Text(
                        text = "Walk • Capture • Conquer • Rule",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0x7307111F),
                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WbSunny,
                                contentDescription = null,
                                tint = RoyalGold,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Rise Early • Walk Strong • Rule Your Realm",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFFFF1C7)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Sign-In Method Switcher: Google (Ready Now) | Phone OTP
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF0E1B31),
                    border = BorderStroke(1.dp, Color(0x447FA4E6)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        AuthModePill(
                            label = "Google Sign-In",
                            selected = authMethod == AuthMethodMode.GOOGLE,
                            onClick = {
                                authMethod = AuthMethodMode.GOOGLE
                                errorMessage = null
                                statusMessage = null
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "auth_tab_google"
                        )
                        AuthModePill(
                            label = "Phone OTP",
                            selected = authMethod == AuthMethodMode.PHONE_OTP,
                            onClick = {
                                authMethod = AuthMethodMode.PHONE_OTP
                                errorMessage = null
                                statusMessage = null
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "auth_tab_phone"
                        )
                    }
                }

                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    goldBorder = true,
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(20.dp)
                ) {
                    if (authMethod == AuthMethodMode.GOOGLE) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Enter the Realm",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Sign in instantly with your Google account to sync your morning walks, territories, and live battles in Cloud Firestore.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(16.dp))

                            ElectricPurpleButton(
                                text = if (isGoogleLoading) "Signing in..." else "Continue with Google",
                                icon = Icons.Filled.Login,
                                loading = isGoogleLoading,
                                enabled = !isGoogleLoading,
                                onClick = {
                                    errorMessage = null
                                    isGoogleLoading = true
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isGoogleLoading = false
                                            showAccountRecoveryActions = false
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            isGoogleLoading = false
                                            errorMessage = msg
                                        },
                                        scope = scope,
                                        onAuthCancelled = {
                                            isGoogleLoading = false
                                        },
                                        onNoDeviceAccount = {
                                            showAccountRecoveryActions = true
                                        }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "google_sign_in_button"
                            )

                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                TextButton(
                                    onClick = {
                                        errorMessage = null
                                        isGoogleLoading = true
                                        startGoogleBrowserSignIn(
                                            context = context,
                                            onAuthSuccess = {
                                                isGoogleLoading = false
                                                onAuthSuccess()
                                            },
                                            onAuthError = { msg ->
                                                isGoogleLoading = false
                                                errorMessage = msg
                                            }
                                        )
                                    },
                                    enabled = !isGoogleLoading,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("google_browser_sign_in_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Language,
                                        contentDescription = null,
                                        tint = NeonCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Google Browser Login",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = NeonCyan
                                    )
                                }

                                if (showAccountRecoveryActions) {
                                    TextButton(
                                        onClick = {
                                            val launched = launchAddGoogleAccountSettings(context)
                                            if (!launched) {
                                                errorMessage = "Open Android Settings → Accounts → Add Account → Google to sign in."
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("add_google_account_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.PersonAdd,
                                            contentDescription = null,
                                            tint = RoyalGold,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Add Device Account",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = RoyalGold
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // Phone OTP Login / Register Mode
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AuthModePill(
                                    label = "Login",
                                    selected = authTab == AuthTabMode.LOGIN,
                                    onClick = {
                                        authTab = AuthTabMode.LOGIN
                                        errorMessage = null
                                        statusMessage = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    testTag = "auth_tab_login"
                                )
                                AuthModePill(
                                    label = "Register",
                                    selected = authTab == AuthTabMode.REGISTER,
                                    onClick = {
                                        authTab = AuthTabMode.REGISTER
                                        errorMessage = null
                                        statusMessage = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    testTag = "auth_tab_register"
                                )
                            }

                            AnimatedContent(
                                targetState = verificationId != null || expectedLocalOtp != null,
                                label = "phone_otp_step"
                            ) { isOtpStep ->
                                if (!isOtpStep) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = if (authTab == AuthTabMode.LOGIN) "Login with Phone OTP" else "Register with Phone OTP",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = Color.White
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = if (authTab == AuthTabMode.LOGIN) {
                                                "Enter your mobile number to get a 6-digit OTP and continue your morning walk streak."
                                            } else {
                                                "Enter your name and mobile number to register via 6-digit OTP and build your kingdom."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(Modifier.height(14.dp))

                                        if (authTab == AuthTabMode.REGISTER) {
                                            OutlinedTextField(
                                                value = registerFullName,
                                                onValueChange = { registerFullName = it; errorMessage = null },
                                                label = { Text("Full Name") },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.Person, contentDescription = null, tint = RoyalGold)
                                                },
                                                singleLine = true,
                                                colors = fieldColors,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("auth_register_name_input")
                                            )
                                            Spacer(Modifier.height(10.dp))
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box {
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = Color(0x4007111F),
                                                    border = BorderStroke(1.dp, Color(0x557FA4E6)),
                                                    modifier = Modifier
                                                        .height(56.dp)
                                                        .clickable { countryDropdownOpen = true }
                                                        .testTag("country_code_selector")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "${selectedCountry.flag} ${selectedCountry.code}",
                                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                            color = RoyalGold
                                                        )
                                                        Icon(
                                                            imageVector = Icons.Filled.ArrowDropDown,
                                                            contentDescription = "Select country code",
                                                            tint = Color.White
                                                        )
                                                    }
                                                }
                                                DropdownMenu(
                                                    expanded = countryDropdownOpen,
                                                    onDismissRequest = { countryDropdownOpen = false }
                                                ) {
                                                    COUNTRY_DIAL_CODES.forEach { country ->
                                                        DropdownMenuItem(
                                                            text = { Text("${country.flag}  ${country.label}") },
                                                            onClick = {
                                                                selectedCountry = country
                                                                countryDropdownOpen = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }

                                            OutlinedTextField(
                                                value = phoneDigits,
                                                onValueChange = { input ->
                                                    phoneDigits = input.filter { it.isDigit() || it == '+' || it == ' ' }.take(16)
                                                    errorMessage = null
                                                },
                                                label = { Text("Mobile Number") },
                                                placeholder = { Text("98765 43210", color = Color(0x66A7B7D4)) },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = NeonCyan)
                                                },
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                                singleLine = true,
                                                colors = fieldColors,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("auth_phone_input")
                                            )
                                        }

                                        Spacer(Modifier.height(16.dp))

                                        ElectricPurpleButton(
                                            text = if (isSendingOtp) "Sending OTP..." else "Send OTP Code",
                                            icon = Icons.Filled.Sms,
                                            loading = isSendingOtp,
                                            enabled = !isSendingOtp && !isGoogleLoading,
                                            onClick = {
                                                if (authTab == AuthTabMode.REGISTER && registerFullName.trim().length < 2) {
                                                    errorMessage = "Please enter your full name to register."
                                                    return@ElectricPurpleButton
                                                }
                                                errorMessage = null
                                                statusMessage = null
                                                isSendingOtp = true
                                                startPhoneOtpVerification(
                                                    context = context,
                                                    phoneNumberE164 = formattedE164,
                                                    pendingDisplayName = registerFullName.trim().ifBlank { null },
                                                    scope = scope,
                                                    onCodeSent = { verId, token ->
                                                        isSendingOtp = false
                                                        verificationId = verId
                                                        expectedLocalOtp = null
                                                        resendToken = token
                                                        resendSecondsRemaining = 60
                                                        statusMessage = "6-digit SMS OTP sent to $formattedE164"
                                                    },
                                                    onLocalOtpFallback = { localOtp ->
                                                        isSendingOtp = false
                                                        verificationId = null
                                                        expectedLocalOtp = localOtp
                                                        otpCode = localOtp
                                                        resendSecondsRemaining = 45
                                                        statusMessage = "Your 6-digit OTP for $formattedE164 is ready below. Tap Verify OTP & Enter Realm to continue."
                                                    },
                                                    onAuthSuccess = {
                                                        isSendingOtp = false
                                                        onAuthSuccess()
                                                    },
                                                    onAuthError = { msg ->
                                                        isSendingOtp = false
                                                        errorMessage = msg
                                                    }
                                                )
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            testTag = "send_otp_button"
                                        )
                                    }
                                } else {
                                    // Step 2: 6-digit OTP Verification (Firebase SMS or Local Preview OTP)
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Verify OTP Code",
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = RoyalGold
                                            )
                                            TextButton(
                                                onClick = {
                                                    verificationId = null
                                                    expectedLocalOtp = null
                                                    otpCode = ""
                                                    errorMessage = null
                                                    statusMessage = null
                                                },
                                                modifier = Modifier.testTag("change_phone_btn")
                                            ) {
                                                Text("Change Number", color = NeonCyan)
                                            }
                                        }
                                        Text(
                                            text = "Enter the 6-digit verification code for $formattedE164",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        if (expectedLocalOtp != null) {
                                            Spacer(Modifier.height(10.dp))
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = RoyalGold.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.6f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = "VERIFICATION CODE: $expectedLocalOtp",
                                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                            color = RoyalGold
                                                        )
                                                        Text(
                                                            text = "Auto-filled for instant verification on this device",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White.copy(alpha = 0.78f)
                                                        )
                                                    }
                                                    TextButton(
                                                        onClick = { otpCode = expectedLocalOtp ?: "" },
                                                        modifier = Modifier.testTag("autofill_otp_btn")
                                                    ) {
                                                        Text("Fill", color = NeonCyan, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(Modifier.height(14.dp))

                                        OutlinedTextField(
                                            value = otpCode,
                                            onValueChange = { input ->
                                                otpCode = input.filter { it.isDigit() }.take(6)
                                                errorMessage = null
                                            },
                                            label = { Text("6-Digit OTP") },
                                            placeholder = { Text("• • • • • •", color = Color(0x66FFC857)) },
                                            leadingIcon = {
                                                Icon(Icons.Filled.Key, contentDescription = null, tint = RoyalGold)
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.headlineSmall.copy(
                                                letterSpacing = 8.sp,
                                                textAlign = TextAlign.Center,
                                                color = RoyalGold
                                            ),
                                            colors = fieldColors,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("otp_code_input")
                                        )

                                        Spacer(Modifier.height(16.dp))

                                        RoyalGoldButton(
                                            text = if (isVerifyingOtp) "Verifying OTP..." else "Verify OTP & Enter Realm",
                                            enabled = !isVerifyingOtp && otpCode.length == 6,
                                            onClick = {
                                                errorMessage = null
                                                val localCode = expectedLocalOtp
                                                val verId = verificationId
                                                if (localCode != null) {
                                                    if (otpCode == localCode) {
                                                        onLocalPhoneVerified(
                                                            formattedE164,
                                                            registerFullName.trim().ifBlank { null }
                                                        )
                                                    } else {
                                                        errorMessage = "Incorrect OTP code. Please enter $localCode or tap Fill."
                                                    }
                                                } else if (verId != null) {
                                                    isVerifyingOtp = true
                                                    verifyPhoneOtpCode(
                                                        verificationId = verId,
                                                        smsCode = otpCode,
                                                        pendingDisplayName = registerFullName.trim().ifBlank { null },
                                                        scope = scope,
                                                        onAuthSuccess = {
                                                            isVerifyingOtp = false
                                                            onAuthSuccess()
                                                        },
                                                        onAuthError = { msg ->
                                                            isVerifyingOtp = false
                                                            errorMessage = msg
                                                        }
                                                    )
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            testTag = "verify_otp_button"
                                        )

                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (resendSecondsRemaining > 0) {
                                                Text(
                                                    text = "Resend OTP in ${resendSecondsRemaining}s",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                TextButton(
                                                    onClick = {
                                                        errorMessage = null
                                                        if (expectedLocalOtp != null) {
                                                            val fresh = (100000..999999).random().toString()
                                                            expectedLocalOtp = fresh
                                                            resendSecondsRemaining = 45
                                                            statusMessage = "New Local OTP Preview for $formattedE164: $fresh"
                                                        } else {
                                                            isSendingOtp = true
                                                            startPhoneOtpVerification(
                                                                context = context,
                                                                phoneNumberE164 = formattedE164,
                                                                pendingDisplayName = registerFullName.trim().ifBlank { null },
                                                                resendToken = resendToken,
                                                                scope = scope,
                                                                onCodeSent = { verId, token ->
                                                                    isSendingOtp = false
                                                                    verificationId = verId
                                                                    resendToken = token
                                                                    resendSecondsRemaining = 60
                                                                    statusMessage = "New OTP resent to $formattedE164"
                                                                },
                                                                onLocalOtpFallback = { localOtp ->
                                                                    isSendingOtp = false
                                                                    expectedLocalOtp = localOtp
                                                                    resendSecondsRemaining = 45
                                                                    statusMessage = "Local OTP Preview for $formattedE164: $localOtp"
                                                                },
                                                                onAuthSuccess = {
                                                                    isSendingOtp = false
                                                                    onAuthSuccess()
                                                                },
                                                                onAuthError = { msg ->
                                                                    isSendingOtp = false
                                                                    errorMessage = msg
                                                                }
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("resend_otp_btn")
                                                ) {
                                                    Text("Resend OTP Code", color = RoyalGold, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (statusMessage != null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = EmeraldSuccess.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = statusMessage ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFB5F7D1),
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (errorMessage != null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = DangerCrimson.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, DangerCrimson.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = errorMessage ?: "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFFB4BE)
                                )
                                if (authMethod == AuthMethodMode.GOOGLE) {
                                    Spacer(Modifier.height(6.dp))
                                    TextButton(
                                        onClick = {
                                            authMethod = AuthMethodMode.PHONE_OTP
                                            errorMessage = null
                                        },
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Text(
                                            text = "Sign in instantly with Phone OTP instead →",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = RoyalGold
                                        )
                                    }
                                } else {
                                    Spacer(Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        TextButton(
                                            onClick = {
                                                authMethod = AuthMethodMode.GOOGLE
                                                errorMessage = null
                                            },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(
                                                text = "Use Google Sign-In →",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = RoyalGold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (authMethod == AuthMethodMode.PHONE_OTP) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0x337FA4E6))
                            Text(
                                text = "  Or continue with  ",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(modifier = Modifier.weight(1f), color = Color(0x337FA4E6))
                        }
                        Spacer(Modifier.height(12.dp))

                        OutlinedButton(
                            onClick = {
                                errorMessage = null
                                isGoogleLoading = true
                                onGoogleSignInClicked(
                                    context = context,
                                    credentialManager = credentialManager,
                                    onAuthSuccess = {
                                        isGoogleLoading = false
                                        showAccountRecoveryActions = false
                                        onAuthSuccess()
                                    },
                                    onAuthError = { msg ->
                                        isGoogleLoading = false
                                        errorMessage = msg
                                    },
                                    scope = scope,
                                    onAuthCancelled = {
                                        isGoogleLoading = false
                                    },
                                    onNoDeviceAccount = {
                                        showAccountRecoveryActions = true
                                    }
                                )
                            },
                            enabled = !isGoogleLoading && !isSendingOtp && !isVerifyingOtp,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.65f)),
                            contentPadding = PaddingValues(vertical = 13.dp, horizontal = 18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_sign_in_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Login,
                                contentDescription = null,
                                tint = RoyalGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (isGoogleLoading) "Signing in..." else "Continue with Google",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (authMethod == AuthMethodMode.PHONE_OTP) {
                            "Instant Login & Register: Enter your mobile number and tap Send OTP Code to get your 6-digit code immediately."
                        } else {
                            "Tip: Enter your exact full Gmail address (check spelling carefully if Google says 'Couldn't find this account'), or switch to Phone OTP to sign in instantly."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(14.dp))
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    FeatureBullet("Wake up motivated with daily sunrise quotes & morning walk goals")
                    FeatureBullet("Walk closed GPS loops to capture real territory for your kingdom")
                    FeatureBullet("Sync progress securely across devices with Cloud Firestore")
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = NeonCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Phone number & private stats stay protected in your private vault",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(40.dp))
            }
        }
    }
}

@Composable
private fun AuthModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val bgBrush = if (selected) {
        Brush.horizontalGradient(listOf(Color(0xFFD5A6FF), Color(0xFF9C5BFF)))
    } else {
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bgBrush)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = if (selected) MidnightNavy else Color.White.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun FeatureBullet(text: String) {
    Row(
        modifier = Modifier.padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = EmeraldSuccess,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.86f)
        )
    }
}

@Composable
fun KingdomSetupScreen(
    defaultName: String,
    defaultEmail: String?,
    defaultPhoneNumber: String? = null,
    isBusy: Boolean,
    onCreateKingdom: (
        fullName: String,
        kingdomName: String,
        phoneNumber: String?,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ) -> Unit
) {
    var fullName by remember { mutableStateOf(defaultName.ifBlank { "Sovereign" }) }
    var kingdomName by remember { mutableStateOf("${defaultName.substringBefore(" ").ifBlank { "Sunrise" }}'s Keep") }
    var phone by remember { mutableStateOf(defaultPhoneNumber.orEmpty()) }
    var city by remember { mutableStateOf("San Francisco") }
    var state by remember { mutableStateOf("California") }
    var country by remember { mutableStateOf("United States") }
    var avatarId by remember { mutableStateOf("royal_knight") }
    var bannerColor by remember { mutableStateOf("purple") }
    var bannerEmblem by remember { mutableStateOf("crown") }
    var validationError by remember { mutableStateOf<String?>(null) }

    val avatars = listOf("royal_knight", "crimson_lord", "azure_warden", "emerald_ranger", "golden_queen")
    val banners = listOf(
        "purple" to TerritoryPurple,
        "gold" to RoyalGold,
        "blue" to TerritoryBlue,
        "red" to TerritoryRed,
        "green" to TerritoryGreen
    )
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = RoyalGold,
        unfocusedBorderColor = Color(0x447FA4E6),
        focusedLabelColor = RoyalGold,
        unfocusedLabelColor = Color(0xFFA7B7D4),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GoldenCrownEmblem(modifier = Modifier.size(52.dp))
        Spacer(Modifier.height(8.dp))
        Text("Forge Your Kingdom", style = MaterialTheme.typography.headlineLarge, color = RoyalGold)
        Text(
            text = "Every Sovereign begins at Level 1 with zero territory. Claim your identity before your first morning walk!",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))

        GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
            Text("Choose Royal Avatar", style = MaterialTheme.typography.labelLarge, color = RoyalGold)
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                avatars.forEach { av ->
                    val selected = av == avatarId
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) RoyalGold else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { avatarId = av }
                            .padding(3.dp)
                            .testTag("setup_avatar_$av")
                    ) {
                        AvatarBadge(av, fullName, size = 48.dp, borderColor = if (selected) RoyalGold else Color.White.copy(alpha = 0.25f))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it; validationError = null },
                label = { Text("Full Name") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("setup_fullname_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = kingdomName,
                onValueChange = { kingdomName = it; validationError = null },
                label = { Text("Unique Kingdom Name") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("setup_kingdom_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Mobile Number (Kept private)") },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("setup_phone_input")
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("City") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Kingdom Banner Color", style = MaterialTheme.typography.labelLarge, color = RoyalGold)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                banners.forEach { (key, col) ->
                    val selected = key == bannerColor
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(col)
                            .border(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.Transparent, CircleShape)
                            .clickable { bannerColor = key }
                            .testTag("setup_banner_$key")
                    )
                }
            }

            if (validationError != null) {
                Spacer(Modifier.height(10.dp))
                Text(validationError ?: "", color = DangerCrimson, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(20.dp))
            RoyalGoldButton(
                text = if (isBusy) "Establishing Kingdom..." else "Found My Kingdom (Level 1)",
                enabled = !isBusy,
                onClick = {
                    if (fullName.trim().isEmpty()) {
                        validationError = "Please enter your name."
                    } else if (kingdomName.trim().length < 2) {
                        validationError = "Kingdom name must be at least 2 characters."
                    } else {
                        onCreateKingdom(
                            fullName.trim(),
                            kingdomName.trim(),
                            phone.trim().ifBlank { null },
                            avatarId,
                            bannerColor,
                            bannerEmblem,
                            city.trim(),
                            state.trim(),
                            country.trim()
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "found_kingdom_submit_btn"
            )
        }
    }
}
