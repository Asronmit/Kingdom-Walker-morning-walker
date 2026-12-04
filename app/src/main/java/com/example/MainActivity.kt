package com.example

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.RewardRules
import com.example.data.model.UiState
import com.example.data.remote.AppCheckInitializer
import com.example.data.remote.LocalPreferences
import com.example.data.remote.StepKingdomRepository
import com.example.data.remote.attemptAutoSignIn
import com.example.data.remote.authStateFlow
import com.example.data.remote.performSignOut
import com.example.monetization.AdMobBannerSlot
import com.example.monetization.InterstitialAdController
import com.example.monetization.RewardedAdController
import com.example.monetization.SubscriptionBillingManager
import com.example.tracking.BattleNotificationHelper
import com.example.ui.components.AppTab
import com.example.ui.components.BattleChallengeDialog
import com.example.ui.components.BattleOutcomeDialog
import com.example.ui.components.BattleStartedAnimationDialog
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.IncomingBattleInviteDialog
import com.example.ui.components.LevelUpDialog
import com.example.ui.components.StepKingdomBottomBar
import com.example.ui.components.TerritoryCapturedDialog
import com.example.ui.screens.ArenaScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.KingdomSetupScreen
import com.example.ui.screens.MapAndCaptureScreen
import com.example.ui.screens.MyKingdomScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProSubscriptionDialog
import com.example.ui.screens.ProfileAndSettingsScreen
import com.example.ui.screens.RewardsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StepKingdomTheme
import com.example.ui.viewmodel.StepKingdomViewModel
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppCheckInitializer.install(this)
        setContent {
            StepKingdomRoot()
        }
    }
}

@Composable
fun StepKingdomRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val localPrefs = remember(context) { LocalPreferences(context.applicationContext) }
    val isFirebaseConfigured = remember(context) {
        FirebaseApp.getApps(context.applicationContext).isNotEmpty() ||
            runCatching { FirebaseApp.initializeApp(context.applicationContext) != null }.getOrDefault(false)
    }
    val hasExistingFirebaseUser = remember(isFirebaseConfigured) {
        isFirebaseConfigured && runCatching { Firebase.auth.currentUser != null }.getOrDefault(false)
    }
    val onboardingDone by localPrefs.onboardingCompleted.collectAsStateWithLifecycle(
        initialValue = hasExistingFirebaseUser
    )

    var showSplash by remember { mutableStateOf(!hasExistingFirebaseUser) }
    var darkThemeOverride by remember { mutableStateOf(true) }

    StepKingdomTheme(darkTheme = darkThemeOverride) {
        when {
            showSplash -> {
                SplashScreen(onFinished = { showSplash = false })
            }
            !onboardingDone && !hasExistingFirebaseUser && runCatching { Firebase.auth.currentUser == null }.getOrDefault(true) -> {
                OnboardingScreen(
                    onComplete = {
                        scope.launch { localPrefs.setOnboardingCompleted(true) }
                    }
                )
            }
            !isFirebaseConfigured -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MidnightNavy)
                        .padding(24.dp)
                        .testTag("firebase_setup_required_screen"),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GoldenCrownEmblem(modifier = Modifier.size(60.dp))
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "Firebase Setup Required",
                            style = MaterialTheme.typography.titleLarge,
                            color = RoyalGold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Upload your google-services.json for Firebase project kingdom-walker-dc2e9 (package com.aistudio.stepkingdom.rkvmqz) to app/google-services.json, or build your APK via GitHub Actions with secrets.GOOGLE_SERVICES_JSON.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            else -> {
                FirebaseAuthenticatedGate(
                    onDarkModeChanged = { darkThemeOverride = it }
                )
            }
        }
    }
}

@Composable
private fun FirebaseAuthenticatedGate(
    onDarkModeChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    var autoRestoreChecked by remember { mutableStateOf(Firebase.auth.currentUser != null) }

    LaunchedEffect(currentUser) {
        if (currentUser != null) {
            autoRestoreChecked = true
        } else if (!autoRestoreChecked) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { autoRestoreChecked = true },
                onUnauthenticated = { autoRestoreChecked = true },
                scope = scope
            )
        }
    }

    if (currentUser == null) {
        if (!autoRestoreChecked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MidnightNavy),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GoldenCrownEmblem(modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator(color = RoyalGold)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Signing in to your Kingdom...",
                        color = RoyalGold,
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        } else {
            AuthScreen(onAuthSuccess = {})
        }
    } else {
        val user = currentUser!!
        key(user.uid) {
            AuthenticatedStepKingdomApp(
                currentUserId = user.uid,
                defaultDisplayName = user.displayName.orEmpty(),
                defaultEmail = user.email,
                defaultPhoneNumber = user.phoneNumber,
                onDarkModeChanged = onDarkModeChanged
            )
        }
    }
}

@Composable
private fun AuthenticatedStepKingdomApp(
    currentUserId: String,
    defaultDisplayName: String,
    defaultEmail: String?,
    defaultPhoneNumber: String?,
    onDarkModeChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StepKingdomViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val db = FirebaseFirestore.getInstance()
                StepKingdomViewModel(StepKingdomRepository(db), currentUserId)
            }
        }
    )

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val territoriesState by viewModel.territoriesState.collectAsStateWithLifecycle()
    val kingdomsState by viewModel.kingdomsState.collectAsStateWithLifecycle()
    val battlesState by viewModel.battlesState.collectAsStateWithLifecycle()
    val sessionsState by viewModel.sessionsState.collectAsStateWithLifecycle()
    val challengesState by viewModel.challengesState.collectAsStateWithLifecycle()
    val achievementsState by viewModel.achievementsState.collectAsStateWithLifecycle()
    val notificationsState by viewModel.notificationsState.collectAsStateWithLifecycle()
    val friendshipsState by viewModel.friendshipsState.collectAsStateWithLifecycle()
    val alliancesState by viewModel.alliancesState.collectAsStateWithLifecycle()
    val rewardClaimsState by viewModel.rewardClaimsState.collectAsStateWithLifecycle()
    val payoutRequestsState by viewModel.payoutRequestsState.collectAsStateWithLifecycle()
    val rewardsConfig by viewModel.rewardsConfigState.collectAsStateWithLifecycle()

    val tracking by viewModel.trackingState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val captureCelebration by viewModel.captureCelebration.collectAsStateWithLifecycle()
    val pendingBattlePrompt by viewModel.pendingBattlePrompt.collectAsStateWithLifecycle()
    val incomingBattleInvite by viewModel.incomingBattleInvite.collectAsStateWithLifecycle()
    val battleStartedModal by viewModel.battleStartedModal.collectAsStateWithLifecycle()
    val systemBattleAlert by viewModel.systemBattleAlert.collectAsStateWithLifecycle()
    val battleOutcomeModal by viewModel.battleOutcomeModal.collectAsStateWithLifecycle()
    val levelUpModal by viewModel.levelUpModal.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    val activity = remember(context) { context.findActivity() }
    val rewardedAdController = remember(context) { RewardedAdController(context.applicationContext) }
    val interstitialAdController = remember(context) { InterstitialAdController(context.applicationContext) }
    val rewardedAdState by rewardedAdController.state.collectAsStateWithLifecycle()
    val billingManager = remember(context, viewModel) {
        SubscriptionBillingManager(
            context = context.applicationContext,
            onPurchaseRequiresServerVerification = { productId, purchaseToken, plan ->
                viewModel.verifyPlaySubscription(productId, purchaseToken, plan)
            },
            onStatusMessage = { msg -> viewModel.showMessage(msg) }
        )
    }
    val billingState by billingManager.state.collectAsStateWithLifecycle()

    DisposableEffect(billingManager) {
        billingManager.startConnection()
        onDispose { billingManager.endConnection() }
    }

    var selectedTab by remember { mutableStateOf(AppTab.HOME) }
    var arenaInitialSubTab by remember { mutableIntStateOf(0) }
    var showMyKingdomScreen by remember { mutableStateOf(false) }
    var showProUpgradeDialog by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val hasActiveProfile = (profileState as? UiState.Success)?.data != null
    LaunchedEffect(snackbarMessage, hasActiveProfile) {
        val msg = snackbarMessage
        if (msg != null && hasActiveProfile) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
        }
    }
    LaunchedEffect(systemBattleAlert) {
        val alert = systemBattleAlert
        if (alert != null) {
            val (title, body) = alert
            BattleNotificationHelper.postBattleNotification(
                context = context,
                notificationId = (System.currentTimeMillis() % 100_000).toInt(),
                title = title,
                message = body
            )
            viewModel.consumeSystemBattleAlert()
        }
    }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize().background(MidnightNavy),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    GoldenCrownEmblem(modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(14.dp))
                    CircularProgressIndicator(color = RoyalGold)
                    Spacer(Modifier.height(10.dp))
                    Text("Loading your Kingdom...", color = RoyalGold, style = MaterialTheme.typography.titleSmall)
                }
            }
        }

        is UiState.Error -> {
            val isPermissionDenied = pState.message.contains("PERMISSION_DENIED", ignoreCase = true)
            Box(
                modifier = Modifier.fillMaxSize().background(MidnightNavy).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Could not connect to your Kingdom",
                        style = MaterialTheme.typography.titleLarge,
                        color = RoyalGold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = pState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (isPermissionDenied) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Publish this project's firestore.rules in Firebase Console → kingdom-walker-dc2e9 → Firestore Database → Rules, then retry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = RoyalGold.copy(alpha = 0.9f),
                            textAlign = TextAlign.Center
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { performSignOut(credentialManager, scope, context) }) {
                        Text("Sign Out & Retry")
                    }
                }
            }
        }

        is UiState.Success -> {
            val profile = pState.data
            var autoProvisionAttempted by remember(currentUserId) { mutableStateOf(false) }
            if (profile == null) {
                val pendingName = remember(currentUserId) { com.example.data.remote.PendingRegistrationData.fullName }
                val pendingKingdom = remember(currentUserId) { com.example.data.remote.PendingRegistrationData.kingdomName }
                LaunchedEffect(currentUserId, pendingName, pendingKingdom) {
                    if (!autoProvisionAttempted && !pendingName.isNullOrBlank()) {
                        autoProvisionAttempted = true
                        val resolvedName = pendingName.trim()
                        val resolvedKingdom = pendingKingdom?.trim().orEmpty()
                            .ifBlank { "${resolvedName.substringBefore(" ")}'s Kingdom" }
                        com.example.data.remote.PendingRegistrationData.clear()
                        viewModel.createProfileAndKingdom(
                            fullName = resolvedName,
                            kingdomName = resolvedKingdom,
                            email = defaultEmail,
                            phoneNumber = defaultPhoneNumber,
                            avatarId = "royal_knight",
                            bannerColor = "purple",
                            bannerEmblem = "crown",
                            city = "",
                            state = "",
                            country = "India"
                        )
                    }
                }
                if (isBusy || (!pendingName.isNullOrBlank() && !autoProvisionAttempted)) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(MidnightNavy),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            GoldenCrownEmblem(modifier = Modifier.size(54.dp))
                            Spacer(Modifier.height(14.dp))
                            CircularProgressIndicator(color = RoyalGold)
                            Spacer(Modifier.height(10.dp))
                            Text("Setting up your Kingdom...", color = RoyalGold, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                } else {
                    KingdomSetupScreen(
                        defaultName = defaultDisplayName,
                        defaultEmail = defaultEmail,
                        defaultPhoneNumber = defaultPhoneNumber,
                        isBusy = isBusy,
                        errorMessage = snackbarMessage,
                        onSignOut = { performSignOut(credentialManager, scope, context) },
                        onCreateKingdom = { fullName, kingdomName, phone, avatarId, bannerColor, bannerEmblem, city, state, country ->
                            com.example.data.remote.PendingRegistrationData.clear()
                            viewModel.createProfileAndKingdom(
                                fullName = fullName,
                                kingdomName = kingdomName,
                                email = defaultEmail,
                                phoneNumber = phone,
                                avatarId = avatarId,
                                bannerColor = bannerColor,
                                bannerEmblem = bannerEmblem,
                                city = city,
                                state = state,
                                country = country
                            )
                        }
                    )
                }
            } else {
                LaunchedEffect(profile.darkModeEnabled) {
                    onDarkModeChanged(profile.darkModeEnabled)
                }
                LaunchedEffect(profile.subscriptionActive, selectedTab, activity) {
                    if (selectedTab == AppTab.MAP || selectedTab == AppTab.ARENA) {
                        rewardedAdController.cancelPendingShow()
                    }
                    rewardedAdController.preloadIfNeeded(
                        isSubscribed = profile.subscriptionActive,
                        activity = activity
                    )
                    interstitialAdController.preloadIfNeeded(
                        isSubscribed = profile.subscriptionActive,
                        activity = activity
                    )
                }

                val territories = (territoriesState as? UiState.Success)?.data.orEmpty()
                val kingdoms = (kingdomsState as? UiState.Success)?.data.orEmpty()
                val battles = (battlesState as? UiState.Success)?.data.orEmpty()
                val sessions = (sessionsState as? UiState.Success)?.data.orEmpty()
                val challenges = (challengesState as? UiState.Success)?.data.orEmpty()
                val achievements = (achievementsState as? UiState.Success)?.data.orEmpty()
                val notifications = (notificationsState as? UiState.Success)?.data.orEmpty()
                val friendships = (friendshipsState as? UiState.Success)?.data.orEmpty()
                val alliances = (alliancesState as? UiState.Success)?.data.orEmpty()
                val rewardClaims = (rewardClaimsState as? UiState.Success)?.data.orEmpty()
                val payoutRequests = (payoutRequestsState as? UiState.Success)?.data.orEmpty()

                val activeBattleCount = battles.count { it.status == "ACTIVE" || it.status == "PENDING" }
                val globalRank = remember(kingdoms, currentUserId) {
                    val sorted = kingdoms.sortedByDescending { it.totalAreaSqM }
                    val idx = sorted.indexOfFirst { it.ownerId == currentUserId }
                    if (idx >= 0) idx + 1 else 1
                }

                val triggerWatchRewardedAd: () -> Unit = {
                    val todayEpoch = System.currentTimeMillis() / 86_400_000L
                    val remaining = RewardRules.MAX_DAILY_REWARDED_ADS -
                        RewardRules.effectiveAdsWatchedToday(profile, todayEpoch)
                    rewardedAdController.showRewardedAd(
                        activity = activity,
                        isSubscribed = profile.subscriptionActive,
                        remainingAdsToday = remaining,
                        onEarnedReward = { viewModel.recordRewardedAdEarned() },
                        onStatusMessage = { msg -> viewModel.showMessage(msg) }
                    )
                }

                val triggerButtonActionAd: (String) -> Unit = { actionTag ->
                    interstitialAdController.showIfAvailable(
                        activity = activity,
                        isSubscribed = profile.subscriptionActive,
                        transitionName = actionTag
                    )
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!showMyKingdomScreen) {
                            Column {
                                // Real AdMob Banner Ad ONLY for Free Users (hidden on Map & Battle Arena tabs and NEVER shown for Pro)
                                if (!profile.subscriptionActive && selectedTab != AppTab.MAP && selectedTab != AppTab.ARENA) {
                                    AdMobBannerSlot(isSubscribed = false)
                                }
                                StepKingdomBottomBar(
                                    selectedTab = selectedTab,
                                    activeBattleCount = activeBattleCount,
                                    onSelectTab = { selectedTab = it }
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .statusBarsPadding()
                    ) {
                        if (showMyKingdomScreen) {
                            MyKingdomScreen(
                                profile = profile,
                                currentUserId = currentUserId,
                                allTerritories = territories,
                                onBack = { showMyKingdomScreen = false },
                                onUpdateKingdomBranding = { newName, newColor, newEmblem ->
                                    viewModel.updateProfile(
                                        fullName = profile.fullName,
                                        kingdomName = newName,
                                        avatarId = profile.avatarId,
                                        bannerColor = newColor,
                                        bannerEmblem = newEmblem,
                                        city = profile.city,
                                        state = profile.state,
                                        country = profile.country
                                    )
                                }
                            )
                        } else {
                            when (selectedTab) {
                                AppTab.HOME -> HomeDashboardScreen(
                                    profile = profile,
                                    globalRank = globalRank,
                                    activeBattles = battles.filter { it.status == "ACTIVE" },
                                    incomingPendingBattles = battles.filter {
                                        it.status == "PENDING" && it.defenderId == currentUserId
                                    },
                                    notifications = notifications,
                                    onStartCaptureClick = { selectedTab = AppTab.MAP },
                                    onOpenRewards = { selectedTab = AppTab.REWARDS },
                                    onWatchRewardedAd = triggerWatchRewardedAd,
                                    onOpenMyKingdom = { showMyKingdomScreen = true },
                                    onOpenArena = {
                                        arenaInitialSubTab = 1
                                        selectedTab = AppTab.ARENA
                                    },
                                    onRespondToBattle = { id, accept -> viewModel.respondToBattle(id, accept) },
                                    onMarkNotificationRead = { viewModel.markNotificationRead(it) }
                                )

                                AppTab.MAP -> MapAndCaptureScreen(
                                    profile = profile,
                                    currentUserId = currentUserId,
                                    territories = territories,
                                    tracking = tracking,
                                    onStartCapture = { viewModel.startCaptureSession(context) },
                                    onPauseCapture = { viewModel.pauseCaptureSession(context) },
                                    onResumeCapture = { viewModel.resumeCaptureSession(context) },
                                    onStopCapture = { anchor -> viewModel.stopAndEvaluateCapture(context, anchor) }
                                )

                                AppTab.REWARDS -> RewardsScreen(
                                    profile = profile,
                                    challenges = challenges,
                                    rewardClaims = rewardClaims,
                                    payoutRequests = payoutRequests,
                                    rewardsConfig = rewardsConfig,
                                    rewardedAdState = rewardedAdState,
                                    isBusy = isBusy,
                                    onClaimDailyCheckIn = {
                                        viewModel.claimDailyReward()
                                        triggerButtonActionAd("daily_checkin_button_click")
                                    },
                                    onClaimStepMilestone = {
                                        viewModel.claimStepMilestone(it)
                                        triggerButtonActionAd("step_milestone_button_click")
                                    },
                                    onClaimChallenge = {
                                        viewModel.claimChallenge(it)
                                        triggerButtonActionAd("challenge_claim_button_click")
                                    },
                                    onWatchRewardedAd = triggerWatchRewardedAd,
                                    onTriggerActionAd = triggerButtonActionAd,
                                    onOpenProUpgrade = { showProUpgradeDialog = true },
                                    onConvertCoinsToCash = {
                                        viewModel.convertCoinsToCash(it)
                                        triggerButtonActionAd("convert_confirm_button_click")
                                    },
                                    onRequestPayout = { method, dest, amount, onDone ->
                                        viewModel.requestPayout(method, dest, amount) {
                                            onDone()
                                            triggerButtonActionAd("withdraw_submit_button_click")
                                        }
                                    }
                                )

                                AppTab.ARENA -> ArenaScreen(
                                    profile = profile,
                                    currentUserId = currentUserId,
                                    battles = battles,
                                    kingdoms = kingdoms,
                                    friendships = friendships,
                                    alliances = alliances,
                                    initialTab = arenaInitialSubTab,
                                    onRespondToBattle = { id, accept -> viewModel.respondToBattle(id, accept) },
                                    onChallengeKingdom = { rival -> viewModel.challengeKingdomToBattle(rival) },
                                    onConcludeBattle = { battle -> viewModel.concludeBattleNow(battle) },
                                    onGoToMapToWalk = { selectedTab = AppTab.MAP },
                                    onSendFriendRequest = { viewModel.sendFriendRequest(it) },
                                    onRespondFriendRequest = { id, accept -> viewModel.respondToFriendRequest(id, accept) },
                                    onCreateAlliance = { n, t, d, e -> viewModel.createAlliance(n, t, d, e) },
                                    onJoinAlliance = { viewModel.joinAlliance(it) }
                                )

                                AppTab.PROFILE -> ProfileAndSettingsScreen(
                                    profile = profile,
                                    sessions = sessions,
                                    achievements = achievements,
                                    payoutRequests = payoutRequests,
                                    billingState = billingState,
                                    onRequestPayout = { method, dest, amount, onDone ->
                                        viewModel.requestPayout(method, dest, amount) {
                                            onDone()
                                            triggerButtonActionAd("withdraw_submit_button_click")
                                        }
                                    },
                                    onSubscribeMonthly = { billingManager.launchSubscriptionPurchase(activity, yearly = false) },
                                    onSubscribeYearly = { billingManager.launchSubscriptionPurchase(activity, yearly = true) },
                                    onRestoreSubscription = { billingManager.queryActiveSubscriptions(silent = false) },
                                    onUpdateProfile = { fn, kn, av, bc, be, ci, st, co ->
                                        viewModel.updateProfile(fn, kn, av, bc, be, ci, st, co)
                                    },
                                    onUpdateSettings = { hideHome, safety, notif, dark ->
                                        viewModel.updateSettings(hideHome, safety, notif, dark)
                                    },
                                    onDeleteAccount = {
                                        viewModel.deleteAccountData {
                                            performSignOut(credentialManager, scope, context)
                                        }
                                    },
                                    onSignOut = {
                                        performSignOut(credentialManager, scope, context)
                                    }
                                )
                            }
                        }
                    }
                }

                if (showProUpgradeDialog) {
                    ProSubscriptionDialog(
                        billingState = billingState,
                        onDismiss = { showProUpgradeDialog = false },
                        onSubscribeMonthly = {
                            showProUpgradeDialog = false
                            billingManager.launchSubscriptionPurchase(activity, yearly = false)
                        },
                        onSubscribeYearly = {
                            showProUpgradeDialog = false
                            billingManager.launchSubscriptionPurchase(activity, yearly = true)
                        },
                        onRestore = {
                            showProUpgradeDialog = false
                            billingManager.queryActiveSubscriptions(silent = false)
                        }
                    )
                }

                // Modals (NO ads shown on Map territory capture or Battle dialogs)
                captureCelebration?.let { data ->
                    TerritoryCapturedDialog(
                        data = data,
                        onDismiss = {
                            viewModel.dismissCaptureCelebration()
                        }
                    )
                }

                pendingBattlePrompt?.let { prompt ->
                    BattleChallengeDialog(
                        prompt = prompt,
                        attackerName = profile.fullName.substringBefore(" "),
                        attackerLevel = profile.level,
                        attackerAvatarId = profile.avatarId,
                        onAccept = {
                            viewModel.launchPendingBattle()
                            arenaInitialSubTab = 1
                            selectedTab = AppTab.ARENA
                        },
                        onDismiss = { viewModel.dismissPendingBattlePrompt() }
                    )
                }

                incomingBattleInvite?.let { invite ->
                    IncomingBattleInviteDialog(
                        battle = invite,
                        onAccept = {
                            viewModel.respondToBattle(invite.id, true)
                        },
                        onDecline = {
                            viewModel.respondToBattle(invite.id, false)
                        },
                        onDismiss = {
                            viewModel.dismissIncomingBattleInvite()
                        }
                    )
                }

                battleStartedModal?.let { startedBattle ->
                    BattleStartedAnimationDialog(
                        battle = startedBattle,
                        currentUserId = currentUserId,
                        onStartWalkingNow = {
                            viewModel.dismissBattleStartedModal()
                            selectedTab = AppTab.MAP
                        },
                        onViewBattleArena = {
                            viewModel.dismissBattleStartedModal()
                            arenaInitialSubTab = 1
                            selectedTab = AppTab.ARENA
                        }
                    )
                }

                battleOutcomeModal?.let { outcome ->
                    BattleOutcomeDialog(
                        outcome = outcome,
                        onDismiss = {
                            viewModel.dismissBattleOutcomeModal()
                        }
                    )
                }

                levelUpModal?.let { lvl ->
                    LevelUpDialog(
                        modal = lvl,
                        onDismiss = { viewModel.dismissLevelUpModal() }
                    )
                }
            }
        }
    }
}
