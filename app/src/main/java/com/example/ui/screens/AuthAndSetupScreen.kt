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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import com.example.R
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.onGoogleSignInClicked
import com.example.data.remote.registerWithEmail
import com.example.data.remote.sendEmailPasswordReset
import com.example.data.remote.signInWithEmail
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

private enum class AuthMethodMode { EMAIL, PHONE_OTP }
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
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val localPrefs = remember(context) { com.example.data.remote.LocalPreferences(context.applicationContext) }

    var authMethod by remember { mutableStateOf(AuthMethodMode.EMAIL) }
    var authTab by remember { mutableStateOf(AuthTabMode.LOGIN) }
    var selectedCountry by remember { mutableStateOf(COUNTRY_DIAL_CODES.first()) }
    var countryDropdownOpen by remember { mutableStateOf(false) }

    var registerFullName by remember { mutableStateOf("") }
    var registerKingdomName by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var phoneDigits by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }

    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var resendSecondsRemaining by remember { mutableIntStateOf(0) }

    var isSendingOtp by remember { mutableStateOf(false) }
    var isVerifyingOtp by remember { mutableStateOf(false) }
    var isEmailLoading by remember { mutableStateOf(false) }
    var isGoogleLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var sha1MismatchValue by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val saved = runCatching { localPrefs.getSavedAuthSessionOnce() }.getOrNull()
        if (saved != null && saved.email.isNotBlank() && emailInput.isBlank()) {
            emailInput = saved.email
        }
        delay(150L)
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
        if (phoneDigits.trim().startsWith("+")) "+$cleaned" else "${selectedCountry.code}$cleaned"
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
                .imePadding()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Clean Hero Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(250.dp)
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
                                listOf(Color(0x8807111F), Color(0x3307111F), MidnightNavy)
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Step Kingdom",
                        style = MaterialTheme.typography.displayMedium.copy(
                            brush = Brush.verticalGradient(listOf(Color(0xFFFFF2B2), RoyalGold))
                        )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Walk • Capture Territory • Earn Rewards",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.88f)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top 2-tab Sign-In Method Switcher (Email | Phone)
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xFF0E1B31),
                    border = BorderStroke(1.dp, Color(0x447FA4E6)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        AuthModePill(
                            label = "Email",
                            selected = authMethod == AuthMethodMode.EMAIL,
                            onClick = {
                                authMethod = AuthMethodMode.EMAIL
                                errorMessage = null
                                statusMessage = null
                                sha1MismatchValue = null
                            },
                            modifier = Modifier.weight(1f),
                            testTag = "auth_tab_email"
                        )
                        AuthModePill(
                            label = "Phone",
                            selected = authMethod == AuthMethodMode.PHONE_OTP,
                            onClick = {
                                authMethod = AuthMethodMode.PHONE_OTP
                                errorMessage = null
                                statusMessage = null
                                sha1MismatchValue = null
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
                    contentPadding = PaddingValues(22.dp)
                ) {
                    if (authMethod == AuthMethodMode.EMAIL) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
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
                                    testTag = "email_tab_login"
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
                                    testTag = "email_tab_register"
                                )
                            }

                            if (authTab == AuthTabMode.REGISTER) {
                                OutlinedTextField(
                                    value = registerFullName,
                                    onValueChange = { registerFullName = it; errorMessage = null },
                                    label = { Text("Full Name") },
                                    placeholder = { Text("Enter your real name", color = Color(0x66A7B7D4)) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Person, contentDescription = null, tint = RoyalGold)
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    singleLine = true,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("email_register_name_input")
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = registerKingdomName,
                                    onValueChange = { registerKingdomName = it; errorMessage = null },
                                    label = { Text("Kingdom / Territory Name") },
                                    placeholder = { Text("e.g. Roshan Empire", color = Color(0x66A7B7D4)) },
                                    leadingIcon = {
                                        Icon(Icons.Filled.Flag, contentDescription = null, tint = RoyalGold)
                                    },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    singleLine = true,
                                    colors = fieldColors,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("email_register_kingdom_input")
                                )
                                Spacer(Modifier.height(10.dp))
                            }

                            fun submitEmailAuth() {
                                if (isEmailLoading) return
                                errorMessage = null
                                statusMessage = null
                                isEmailLoading = true
                                if (authTab == AuthTabMode.LOGIN) {
                                    signInWithEmail(
                                        context = context,
                                        email = emailInput,
                                        password = passwordInput,
                                        scope = scope,
                                        onAuthSuccess = {
                                            isEmailLoading = false
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            isEmailLoading = false
                                            errorMessage = msg
                                        }
                                    )
                                } else {
                                    registerWithEmail(
                                        context = context,
                                        fullName = registerFullName,
                                        kingdomName = registerKingdomName,
                                        email = emailInput,
                                        password = passwordInput,
                                        scope = scope,
                                        onAuthSuccess = {
                                            isEmailLoading = false
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            isEmailLoading = false
                                            errorMessage = msg
                                        }
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it; errorMessage = null },
                                label = { Text("Email Address") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Email, contentDescription = null, tint = NeonCyan)
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_email_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it; errorMessage = null },
                                label = { Text(if (authTab == AuthTabMode.REGISTER) "Password (min. 6 characters)" else "Password") },
                                leadingIcon = {
                                    Icon(Icons.Filled.Lock, contentDescription = null, tint = RoyalGold)
                                },
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            contentDescription = if (passwordVisible) "Hide password" else "Show password",
                                            tint = Color(0xFFA7B7D4)
                                        )
                                    }
                                },
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { submitEmailAuth() }),
                                singleLine = true,
                                colors = fieldColors,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_password_input")
                            )

                            if (authTab == AuthTabMode.LOGIN) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(
                                        onClick = {
                                            errorMessage = null
                                            statusMessage = null
                                            sendEmailPasswordReset(
                                                email = emailInput,
                                                scope = scope,
                                                onSent = { statusMessage = "Password reset link sent to ${emailInput.trim()}." },
                                                onError = { msg -> errorMessage = msg }
                                            )
                                        },
                                        modifier = Modifier.testTag("forgot_password_btn")
                                    ) {
                                        Text("Forgot password?", color = NeonCyan, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            } else {
                                Spacer(Modifier.height(14.dp))
                            }

                            ElectricPurpleButton(
                                text = when {
                                    isEmailLoading -> "Please wait..."
                                    authTab == AuthTabMode.LOGIN -> "Sign In with Email"
                                    else -> "Create Kingdom Account"
                                },
                                icon = Icons.Filled.Login,
                                loading = isEmailLoading,
                                enabled = !isEmailLoading && !isGoogleLoading,
                                onClick = { submitEmailAuth() },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "email_auth_submit_button"
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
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
                                targetState = verificationId != null,
                                label = "phone_otp_step"
                            ) { isOtpStep ->
                                if (!isOtpStep) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        if (authTab == AuthTabMode.REGISTER) {
                                            OutlinedTextField(
                                                value = registerFullName,
                                                onValueChange = { registerFullName = it; errorMessage = null },
                                                label = { Text("Full Name") },
                                                placeholder = { Text("Enter your real name", color = Color(0x66A7B7D4)) },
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
                                            OutlinedTextField(
                                                value = registerKingdomName,
                                                onValueChange = { registerKingdomName = it; errorMessage = null },
                                                label = { Text("Kingdom / Territory Name") },
                                                placeholder = { Text("e.g. Roshan Empire", color = Color(0x66A7B7D4)) },
                                                leadingIcon = {
                                                    Icon(Icons.Filled.Flag, contentDescription = null, tint = RoyalGold)
                                                },
                                                singleLine = true,
                                                colors = fieldColors,
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("phone_register_kingdom_input")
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
                                                    errorMessage = "Please enter your full name."
                                                    return@ElectricPurpleButton
                                                }
                                                errorMessage = null
                                                statusMessage = null
                                                isSendingOtp = true
                                                startPhoneOtpVerification(
                                                    context = context,
                                                    phoneNumberE164 = formattedE164,
                                                    pendingDisplayName = registerFullName.trim().ifBlank { null },
                                                    pendingKingdomName = registerKingdomName.trim().ifBlank { null },
                                                    scope = scope,
                                                    onCodeSent = { verId, token ->
                                                        isSendingOtp = false
                                                        verificationId = verId
                                                        resendToken = token
                                                        resendSecondsRemaining = 60
                                                        statusMessage = "6-digit SMS OTP sent to $formattedE164"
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
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Verify OTP",
                                                style = MaterialTheme.typography.headlineSmall,
                                                color = RoyalGold
                                            )
                                            TextButton(
                                                onClick = {
                                                    verificationId = null
                                                    otpCode = ""
                                                    errorMessage = null
                                                    statusMessage = null
                                                },
                                                modifier = Modifier.testTag("change_phone_btn")
                                            ) {
                                                Text("Change", color = NeonCyan)
                                            }
                                        }

                                        Spacer(Modifier.height(12.dp))
                                        OutlinedTextField(
                                            value = otpCode,
                                            onValueChange = { input ->
                                                otpCode = input.filter { it.isDigit() }.take(6)
                                                errorMessage = null
                                            },
                                            label = { Text("6-Digit OTP") },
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
                                            text = if (isVerifyingOtp) "Verifying..." else "Verify & Continue",
                                            enabled = !isVerifyingOtp && otpCode.length == 6,
                                            onClick = {
                                                errorMessage = null
                                                val verId = verificationId
                                                if (verId != null) {
                                                    isVerifyingOtp = true
                                                    verifyPhoneOtpCode(
                                                        context = context,
                                                        verificationId = verId,
                                                        smsCode = otpCode,
                                                        pendingDisplayName = registerFullName.trim().ifBlank { null },
                                                        pendingKingdomName = registerKingdomName.trim().ifBlank { null },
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
                                    }
                                }
                            }
                        }
                    }

                    // Google Account Register & Login directly inside the Register / Login page card
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(1.dp)
                                .background(Color(0x337FA4E6))
                        )
                        Text(
                            text = if (authTab == AuthTabMode.REGISTER) "OR REGISTER WITH GOOGLE" else "OR CONTINUE WITH GOOGLE",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFA7B7D4),
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(1.dp)
                                .background(Color(0x337FA4E6))
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    OutlinedButton(
                        onClick = {
                            errorMessage = null
                            statusMessage = null
                            sha1MismatchValue = null
                            isGoogleLoading = true
                            onGoogleSignInClicked(
                                context = context,
                                credentialManager = credentialManager,
                                onAuthSuccess = {
                                    isGoogleLoading = false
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
                                onSha1Mismatch = { sha1 ->
                                    sha1MismatchValue = sha1
                                }
                            )
                        },
                        enabled = !isGoogleLoading && !isEmailLoading && !isSendingOtp,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, RoyalGold.copy(alpha = 0.85f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = Color(0x26FFD700),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 16.dp),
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
                            text = when {
                                isGoogleLoading -> "Connecting Google Account..."
                                authTab == AuthTabMode.REGISTER -> "Register & Sign In with Google Account"
                                else -> "Sign In with Google Account"
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = RoyalGold
                        )
                    }

                    TextButton(
                        onClick = {
                            errorMessage = null
                            statusMessage = null
                            sha1MismatchValue = null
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
                                },
                                onSha1Mismatch = { sha1 ->
                                    sha1MismatchValue = sha1
                                }
                            )
                        },
                        enabled = !isGoogleLoading && !isEmailLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("google_browser_sign_in_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Use Google Account via Browser",
                            style = MaterialTheme.typography.labelMedium,
                            color = NeonCyan
                        )
                    }

                    if (statusMessage != null) {
                        Spacer(Modifier.height(12.dp))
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
                        Spacer(Modifier.height(12.dp))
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
                                val mismatchSha1 = sha1MismatchValue
                                if (mismatchSha1 != null) {
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                clipboard?.setPrimaryClip(ClipData.newPlainText("Firebase SHA-1", mismatchSha1))
                                                statusMessage = "SHA-1 copied! Paste it in Firebase Console → Project Settings → Android App."
                                            },
                                            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.7f)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("copy_sha1_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ContentCopy,
                                                contentDescription = "Copy SHA-1 fingerprint",
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy SHA-1", style = MaterialTheme.typography.labelMedium)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                authMethod = AuthMethodMode.EMAIL
                                                errorMessage = null
                                                statusMessage = null
                                                sha1MismatchValue = null
                                            },
                                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f)),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("switch_to_email_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Email,
                                                contentDescription = "Use Email Sign-In",
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Use Email", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                } else if (authMethod == AuthMethodMode.EMAIL && authTab == AuthTabMode.LOGIN &&
                                    errorMessage?.contains("Register", ignoreCase = true) == true
                                ) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            authTab = AuthTabMode.REGISTER
                                            errorMessage = null
                                            statusMessage = null
                                        },
                                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.7f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = RoyalGold),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("error_switch_to_register_btn")
                                    ) {
                                        Text("New here? Switch to Register", style = MaterialTheme.typography.labelMedium)
                                    }
                                } else if (authMethod == AuthMethodMode.EMAIL && authTab == AuthTabMode.REGISTER &&
                                    errorMessage?.contains("Login", ignoreCase = true) == true
                                ) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(
                                        onClick = {
                                            authTab = AuthTabMode.LOGIN
                                            errorMessage = null
                                            statusMessage = null
                                        },
                                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f)),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = NeonCyan),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("error_switch_to_login_btn")
                                    ) {
                                        Text("Already have an account? Switch to Login", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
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
                        text = "Secured with Firebase Auth & Cloud Firestore",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(36.dp))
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
fun KingdomSetupScreen(
    defaultName: String,
    defaultEmail: String?,
    defaultPhoneNumber: String? = null,
    isBusy: Boolean,
    errorMessage: String? = null,
    onSignOut: () -> Unit = {},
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
    val cleanedDefaultName = defaultName.trim().takeUnless {
        it.isBlank() || it.equals("Walker", ignoreCase = true) || it.equals("Royal Walker", ignoreCase = true)
    }.orEmpty()
    var fullName by remember { mutableStateOf(cleanedDefaultName) }
    var kingdomName by remember {
        mutableStateOf(
            if (cleanedDefaultName.isNotBlank()) "${cleanedDefaultName.substringBefore(" ")}'s Kingdom" else ""
        )
    }
    var city by remember { mutableStateOf("") }
    var country by remember { mutableStateOf("") }
    var avatarId by remember { mutableStateOf("royal_knight") }
    var bannerColor by remember { mutableStateOf("purple") }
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
        GoldenCrownEmblem(modifier = Modifier.size(50.dp))
        Spacer(Modifier.height(8.dp))
        Text("Create Your Kingdom", style = MaterialTheme.typography.headlineMedium, color = RoyalGold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Pick your avatar and name your kingdom to begin walking and earning rewards.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
            Text("Choose Avatar", style = MaterialTheme.typography.labelLarge, color = RoyalGold)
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
                label = { Text("Your Full Name") },
                placeholder = { Text("Enter your name", color = Color(0x66A7B7D4)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("setup_fullname_input")
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = kingdomName,
                onValueChange = { kingdomName = it; validationError = null },
                label = { Text("Kingdom / Territory Name") },
                placeholder = { Text("e.g. Roshan Empire", color = Color(0x66A7B7D4)) },
                singleLine = true,
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth().testTag("setup_kingdom_input")
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("City") },
                    placeholder = { Text("e.g. Gangtok") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = country,
                    onValueChange = { country = it },
                    label = { Text("Country") },
                    placeholder = { Text("e.g. India") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Banner Color", style = MaterialTheme.typography.labelLarge, color = RoyalGold)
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

            val displayError = validationError ?: errorMessage
            if (!displayError.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = DangerCrimson.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, DangerCrimson.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = displayError,
                        color = Color(0xFFFFB4BE),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
            RoyalGoldButton(
                text = if (isBusy) "Creating Kingdom..." else "Start My Journey",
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
                            defaultPhoneNumber?.trim()?.ifBlank { null },
                            avatarId,
                            bannerColor,
                            "crown",
                            city.trim(),
                            "",
                            country.trim()
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "found_kingdom_submit_btn"
            )
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onSignOut,
                modifier = Modifier.fillMaxWidth().testTag("setup_sign_out_btn")
            ) {
                Text("Sign Out & Switch Account", color = NeonCyan, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
