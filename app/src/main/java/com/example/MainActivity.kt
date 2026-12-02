package com.example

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.model.UiState
import com.example.data.remote.LocalAccountStore
import com.example.data.remote.LocalPreferences
import com.example.data.remote.LocalStepKingdomBackend
import com.example.data.remote.StepKingdomRepository
import com.example.data.remote.authStateFlow
import com.example.data.remote.performSignOut
import com.example.ui.components.AppTab
import com.example.ui.components.BattleChallengeDialog
import com.example.ui.components.BattleOutcomeDialog
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.LevelUpDialog
import com.example.ui.components.StepKingdomBottomBar
import com.example.ui.components.TerritoryCapturedDialog
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BattleScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.KingdomSetupScreen
import com.example.ui.screens.LeaderboardScreen
import com.example.ui.screens.MapAndCaptureScreen
import com.example.ui.screens.MyKingdomScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.ProfileAndSettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StepKingdomTheme
import com.example.ui.viewmodel.StepKingdomViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
    val localAccountStore = remember(context) { LocalAccountStore(context.applicationContext) }
    val onboardingDone by localPrefs.onboardingCompleted.collectAsStateWithLifecycle(initialValue = false)

    var showSplash by remember { mutableStateOf(true) }
    val currentUser by Firebase.auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    val localSession by localAccountStore.activeSession
        .collectAsStateWithLifecycle(initialValue = null)

    var darkThemeOverride by remember { mutableStateOf(true) }

    StepKingdomTheme(darkTheme = darkThemeOverride) {
        when {
            showSplash -> {
                SplashScreen(onFinished = { showSplash = false })
            }
            !onboardingDone -> {
                OnboardingScreen(
                    onComplete = {
                        scope.launch { localPrefs.setOnboardingCompleted(true) }
                    }
                )
            }
            currentUser == null && localSession == null -> {
                AuthScreen(
                    onAuthSuccess = {},
                    onLocalPhoneVerified = { phoneE164, fullName ->
                        scope.launch {
                            localAccountStore.signInLocalPhone(phoneE164, fullName)
                        }
                    }
                )
            }
            currentUser != null -> {
                val user = currentUser!!
                key(user.uid) {
                    AuthenticatedStepKingdomApp(
                        currentUserId = user.uid,
                        defaultDisplayName = user.displayName ?: "Sovereign",
                        defaultEmail = user.email,
                        defaultPhoneNumber = user.phoneNumber,
                        useCloudFirestore = true,
                        localAccountStore = localAccountStore,
                        onDarkModeChanged = { darkThemeOverride = it }
                    )
                }
            }
            else -> {
                val session = localSession!!
                key(session.userId) {
                    AuthenticatedStepKingdomApp(
                        currentUserId = session.userId,
                        defaultDisplayName = session.displayName,
                        defaultEmail = null,
                        defaultPhoneNumber = session.phoneNumber,
                        useCloudFirestore = false,
                        localAccountStore = localAccountStore,
                        onDarkModeChanged = { darkThemeOverride = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedStepKingdomApp(
    currentUserId: String,
    defaultDisplayName: String,
    defaultEmail: String?,
    defaultPhoneNumber: String?,
    useCloudFirestore: Boolean,
    localAccountStore: LocalAccountStore,
    onDarkModeChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: StepKingdomViewModel = viewModel(
        key = "${currentUserId}_$useCloudFirestore",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                if (useCloudFirestore) {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    val db = FirebaseFirestore.getInstance(databaseId)
                    StepKingdomViewModel(StepKingdomRepository(db), currentUserId, null)
                } else {
                    StepKingdomViewModel(
                        repository = null,
                        currentUserId = currentUserId,
                        localBackend = LocalStepKingdomBackend(localAccountStore, currentUserId)
                    )
                }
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

    val tracking by viewModel.trackingState.collectAsStateWithLifecycle()
    val demoModeActive by viewModel.demoModeActive.collectAsStateWithLifecycle()
    val selectedDemoShape by viewModel.selectedDemoShape.collectAsStateWithLifecycle()
    val demoZones by viewModel.demoZones.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val captureCelebration by viewModel.captureCelebration.collectAsStateWithLifecycle()
    val pendingBattlePrompt by viewModel.pendingBattlePrompt.collectAsStateWithLifecycle()
    val battleOutcomeModal by viewModel.battleOutcomeModal.collectAsStateWithLifecycle()
    val levelUpModal by viewModel.levelUpModal.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableStateOf(AppTab.HOME) }
    var showMyKingdomScreen by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeSnackbar()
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
            Box(
                modifier = Modifier.fillMaxSize().background(MidnightNavy).padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Could not connect to your Kingdom", style = MaterialTheme.typography.titleLarge, color = RoyalGold)
                    Spacer(Modifier.height(8.dp))
                    Text(pState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { performSignOut(credentialManager, scope) }) {
                        Text("Sign Out & Retry")
                    }
                }
            }
        }

        is UiState.Success -> {
            val profile = pState.data
            if (profile == null) {
                KingdomSetupScreen(
                    defaultName = defaultDisplayName,
                    defaultEmail = defaultEmail,
                    defaultPhoneNumber = defaultPhoneNumber,
                    isBusy = isBusy,
                    onCreateKingdom = { fullName, kingdomName, phone, avatarId, bannerColor, bannerEmblem, city, state, country ->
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
            } else {
                LaunchedEffect(profile.darkModeEnabled) {
                    onDarkModeChanged(profile.darkModeEnabled)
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

                val activeBattleCount = battles.count { it.status == "ACTIVE" || it.status == "PENDING" }
                val globalRank = remember(kingdoms, currentUserId) {
                    val sorted = kingdoms.sortedByDescending { it.totalAreaSqM }
                    val idx = sorted.indexOfFirst { it.ownerId == currentUserId }
                    if (idx >= 0) idx + 1 else 1
                }

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!showMyKingdomScreen) {
                            StepKingdomBottomBar(
                                selectedTab = selectedTab,
                                activeBattleCount = activeBattleCount,
                                onSelectTab = { selectedTab = it }
                            )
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
                                demoZones = demoZones,
                                demoModeActive = demoModeActive,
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
                                    myTerritories = territories.filter { it.ownerId == currentUserId },
                                    activeBattles = battles.filter { it.status == "ACTIVE" },
                                    challenges = challenges,
                                    notifications = notifications,
                                    demoModeActive = demoModeActive,
                                    onToggleDemoMode = { viewModel.toggleDemoMode(it) },
                                    onStartCaptureClick = { selectedTab = AppTab.MAP },
                                    onOpenMyKingdom = { showMyKingdomScreen = true },
                                    onOpenBattles = { selectedTab = AppTab.BATTLE },
                                    onClaimDailyReward = { viewModel.claimDailyReward() },
                                    onClaimChallenge = { viewModel.claimChallenge(it) },
                                    onMarkNotificationRead = { viewModel.markNotificationRead(it) }
                                )

                                AppTab.MAP -> MapAndCaptureScreen(
                                    profile = profile,
                                    currentUserId = currentUserId,
                                    territories = territories,
                                    demoZones = demoZones,
                                    tracking = tracking,
                                    demoModeActive = demoModeActive,
                                    selectedDemoShape = selectedDemoShape,
                                    onToggleDemoMode = { viewModel.toggleDemoMode(it) },
                                    onSelectDemoShape = { viewModel.setDemoLoopShape(it) },
                                    onStartCapture = { useDemo -> viewModel.startCaptureSession(context, useDemo) },
                                    onPauseCapture = { viewModel.pauseCaptureSession(context) },
                                    onResumeCapture = { viewModel.resumeCaptureSession(context) },
                                    onStopCapture = { viewModel.stopAndEvaluateCapture(context) },
                                    onFastForwardDemo = { viewModel.fastForwardDemoLoop() }
                                )

                                AppTab.BATTLE -> BattleScreen(
                                    profile = profile,
                                    currentUserId = currentUserId,
                                    battles = battles,
                                    rivalKingdoms = kingdoms,
                                    demoModeActive = demoModeActive,
                                    onToggleDemoMode = { viewModel.toggleDemoMode(it) },
                                    onRespondToBattle = { id, accept -> viewModel.respondToBattle(id, accept) },
                                    onChallengeKingdom = { rival, sim -> viewModel.challengeKingdomToBattle(rival, sim) },
                                    onAddDemoBattleSteps = { battle, steps -> viewModel.addDemoBattleSteps(battle, steps) },
                                    onConcludeBattle = { battle -> viewModel.concludeBattleNow(battle) },
                                    onGoToMapToWalk = { selectedTab = AppTab.MAP }
                                )

                                AppTab.LEADERBOARD -> LeaderboardScreen(
                                    profile = profile,
                                    currentUserId = currentUserId,
                                    kingdoms = kingdoms,
                                    friendships = friendships,
                                    alliances = alliances,
                                    demoModeActive = demoModeActive,
                                    onSendFriendRequest = { viewModel.sendFriendRequest(it) },
                                    onRespondFriendRequest = { id, accept -> viewModel.respondToFriendRequest(id, accept) },
                                    onChallengeKingdom = { rival, sim -> viewModel.challengeKingdomToBattle(rival, sim) },
                                    onCreateAlliance = { n, t, d, e -> viewModel.createAlliance(n, t, d, e) },
                                    onJoinAlliance = { viewModel.joinAlliance(it) }
                                )

                                AppTab.PROFILE -> ProfileAndSettingsScreen(
                                    profile = profile,
                                    sessions = sessions,
                                    achievements = achievements,
                                    demoModeActive = demoModeActive,
                                    onToggleDemoMode = { viewModel.toggleDemoMode(it) },
                                    onUpdateProfile = { fn, kn, av, bc, be, ci, st, co ->
                                        viewModel.updateProfile(fn, kn, av, bc, be, ci, st, co)
                                    },
                                    onUpdateSettings = { hideHome, safety, notif, dark ->
                                        viewModel.updateSettings(hideHome, safety, notif, dark)
                                    },
                                    onDeleteAccount = {
                                        viewModel.deleteAccountData {
                                            scope.launch { localAccountStore.deleteLocalAccount() }
                                            performSignOut(credentialManager, scope)
                                        }
                                    },
                                    onSignOut = {
                                        scope.launch { localAccountStore.signOut() }
                                        performSignOut(credentialManager, scope)
                                    }
                                )
                            }
                        }
                    }
                }

                // Celebration & Challenge Modals
                captureCelebration?.let { data ->
                    TerritoryCapturedDialog(
                        data = data,
                        onDismiss = { viewModel.dismissCaptureCelebration() }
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
                            selectedTab = AppTab.BATTLE
                        },
                        onDismiss = { viewModel.dismissPendingBattlePrompt() }
                    )
                }

                battleOutcomeModal?.let { outcome ->
                    BattleOutcomeDialog(
                        outcome = outcome,
                        onDismiss = { viewModel.dismissBattleOutcomeModal() }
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
