package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PayoutRequest
import com.example.data.model.ProgressionRules
import com.example.data.model.RewardRules
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.example.monetization.SubscriptionBillingState
import com.example.ui.components.AvatarBadge
import com.example.ui.components.GlassCard
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryPurple

@Composable
fun ProfileAndSettingsScreen(
    profile: UserProfile,
    sessions: List<WalkingSession>,
    achievements: List<UserAchievement>,
    payoutRequests: List<PayoutRequest> = emptyList(),
    billingState: SubscriptionBillingState,
    onRequestPayout: (method: String, destination: String, amount: Double, onDone: () -> Unit) -> Unit = { _, _, _, onDone -> onDone() },
    onSubscribeMonthly: () -> Unit,
    onSubscribeYearly: () -> Unit,
    onRestoreSubscription: () -> Unit,
    onUpdateProfile: (
        fullName: String,
        kingdomName: String,
        avatarId: String,
        bannerColor: String,
        bannerEmblem: String,
        city: String,
        state: String,
        country: String
    ) -> Unit,
    onUpdateSettings: (
        hideHomeZone: Boolean?,
        safetyWarningsEnabled: Boolean?,
        notificationsEnabled: Boolean?,
        darkModeEnabled: Boolean?
    ) -> Unit,
    onDeleteAccount: () -> Unit,
    onSignOut: () -> Unit
) {
    var historyRange by remember { mutableIntStateOf(0) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showProDialog by remember { mutableStateOf(false) }
    var showUpiWithdrawDialog by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker per Google Play Policy
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onUpdateProfile(
                profile.fullName,
                profile.kingdomName,
                uri.toString(),
                profile.bannerColor,
                profile.bannerEmblem,
                profile.city,
                profile.state,
                profile.country
            )
        }
    }

    val locationSubtitle = listOf(profile.city, profile.country).filter { it.isNotBlank() }.joinToString(", ")

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Profile Hero Card with all saved counts displayed
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        AvatarBadge(profile.avatarId, profile.fullName, size = 66.dp)
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = RoyalGold,
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(26.dp)
                                .clickable {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .testTag("pick_avatar_photo_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Filled.CameraAlt, contentDescription = "Change Avatar", tint = MidnightNavy, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(profile.fullName, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(profile.kingdomName, style = MaterialTheme.typography.titleSmall, color = RoyalGold)
                        Text(
                            text = buildString {
                                append("Lv.${profile.level} ${profile.rankTitle}")
                                if (locationSubtitle.isNotBlank()) append(" • $locationSubtitle")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("edit_profile_btn")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit Name & Territory", tint = RoyalGold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showEditDialog = true },
                    border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.65f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = RoyalGold.copy(alpha = 0.10f),
                        contentColor = RoyalGold
                    ),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_name_territory_btn")
                ) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Edit Name & Territory Name", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ProfileMetric("Today's Steps", "%,d".format(profile.todaySteps))
                    ProfileMetric("Lifetime Steps", "%,d".format(profile.totalSteps))
                    ProfileMetric("Area Covered", ProgressionRules.formatArea(profile.totalAreaSqM))
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ProfileMetric("Step Coins", "%,d".format(profile.coins))
                    ProfileMetric("Wallet Balance", RewardRules.formatInr(RewardRules.totalWalletInr(profile)))
                    ProfileMetric("Kingdom Zones", "${profile.territoryCount} Zones")
                }
            }
        }

        // UPI Withdrawals & Payout Status Card (Shows saved UPI ID & "Withdrawal Successful" when Admin sends money)
        item {
            val latestCompleted = payoutRequests.firstOrNull { it.isSuccessful }
            val latestUpi = payoutRequests.firstOrNull()?.effectiveUpiId.orEmpty()
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_upi_withdrawal_card"),
                goldBorder = latestCompleted != null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "UPI Withdrawal & Payout Status",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = RoyalGold
                        )
                        Text(
                            text = "50,000 Steps = ₹100 • 5,000 Steps = 1,000 Coins = ₹10 • Available: ${RewardRules.formatInr(RewardRules.totalWalletInr(profile))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSuccess
                        )
                        if (latestUpi.isNotBlank()) {
                            Text(
                                text = "Saved UPI ID: $latestUpi",
                                style = MaterialTheme.typography.labelSmall,
                                color = NeonCyan
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { showUpiWithdrawDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("profile_withdraw_upi_btn")
                    ) {
                        Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Withdraw", fontWeight = FontWeight.Bold)
                    }
                }

                if (latestCompleted != null) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmeraldSuccess.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, EmeraldSuccess),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldSuccess,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Withdrawal Successful",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = EmeraldSuccess
                                )
                                Text(
                                    text = "${RewardRules.formatInr(latestCompleted.cashAmount)} transferred to UPI ID: ${latestCompleted.effectiveUpiId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                if (payoutRequests.isEmpty()) {
                    Text(
                        text = "50,000 Steps = 10,000 Coins = ₹100.00 (500 Steps = ₹1.00). Withdraw starting at ₹10.00 (5,000 Steps / 1,000 Coins) via UPI — Admin will send your payout and update your status here to Withdrawal Successful.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    payoutRequests.take(6).forEachIndexed { idx, req ->
                        if (idx > 0) Spacer(Modifier.height(8.dp))
                        val statusColor = when {
                            req.isSuccessful -> EmeraldSuccess
                            req.isDeclined -> DangerCrimson
                            else -> RoyalGold
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0C182D))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${RewardRules.formatInr(req.cashAmount)} (${req.coinsRedeemed} Coins)",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "UPI ID: ${req.effectiveUpiId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = statusColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.65f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (req.isSuccessful) Icons.Filled.CheckCircle else Icons.Filled.Schedule,
                                        contentDescription = null,
                                        tint = statusColor,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = req.displayStatusLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = statusColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Membership & Ad-Free Pro Card
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_membership_card"),
                goldBorder = profile.subscriptionActive
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Filled.WorkspacePremium,
                            contentDescription = null,
                            tint = if (profile.subscriptionActive) RoyalGold else NeonCyan,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (profile.subscriptionActive) "Step Kingdom Pro (Ad-Free)" else "Free Plan (Ad-Supported)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (profile.subscriptionActive) RoyalGold else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (profile.subscriptionActive) {
                                    "All banner & video ads are disabled (${profile.subscriptionPlan.ifBlank { "active" }})"
                                } else {
                                    "Subscribe to Pro to remove all banner & video ads"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (!profile.subscriptionActive) {
                        Button(
                            onClick = { showProDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("profile_go_pro_btn")
                        ) {
                            Text("Go Pro", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldSuccess.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = EmeraldSuccess,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        // Walking History Bar Chart
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Walking Activity", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Daily", "Weekly", "Monthly").forEachIndexed { idx, label ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (historyRange == idx) TerritoryPurple else Color.Transparent,
                                border = BorderStroke(1.dp, if (historyRange == idx) RoyalGold else Color.White.copy(alpha = 0.2f)),
                                modifier = Modifier.clickable { historyRange = idx }
                            ) {
                                Text(label, style = MaterialTheme.typography.labelSmall, color = if (historyRange == idx) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                val barValues = remember(sessions, historyRange, profile.todaySteps) {
                    val raw = sessions.take(7).reversed().map { it.steps.toFloat() }
                    if (raw.isEmpty()) listOf(profile.todaySteps.toFloat().coerceAtLeast(100f))
                    else raw
                }
                val maxVal = (barValues.maxOrNull() ?: 1000f).coerceAtLeast(500f)
                Canvas(modifier = Modifier.fillMaxWidth().height(96.dp)) {
                    val barCount = barValues.size.coerceAtLeast(1)
                    val gap = 14f
                    val barW = ((size.width - gap * (barCount - 1)) / barCount).coerceIn(18f, 44f)
                    val totalW = barCount * barW + (barCount - 1) * gap
                    val startX = (size.width - totalW) / 2f
                    barValues.forEachIndexed { idx, v ->
                        val h = ((v / maxVal) * (size.height - 12f)).coerceAtLeast(10f)
                        val x = startX + idx * (barW + gap)
                        drawRoundRect(
                            brush = Brush.verticalGradient(listOf(NeonCyan, TerritoryPurple)),
                            topLeft = Offset(x, size.height - h),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${sessions.size} walking sessions synced in Cloud Firestore",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Achievements
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Achievements (${achievements.count { it.unlocked }}/${achievements.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                achievements.chunked(2).forEach { rowItems ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { badge ->
                            GlassCard(
                                modifier = Modifier.weight(1f),
                                goldBorder = badge.unlocked,
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (badge.unlocked) Icons.Filled.WorkspacePremium else Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = if (badge.unlocked) RoyalGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        badge.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (badge.unlocked) RoyalGold else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { badge.progressFraction },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    color = if (badge.unlocked) EmeraldSuccess else TerritoryPurple,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                            }
                        }
                        if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Clean Settings Card (No Demo Mode!)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Privacy & Settings", style = MaterialTheme.typography.titleMedium, color = RoyalGold)
                Spacer(Modifier.height(8.dp))
                SettingToggleRow(
                    title = "Dark Theme",
                    subtitle = "Switch between Dark Navy and Light mode",
                    checked = profile.darkModeEnabled,
                    accent = TerritoryPurple,
                    testTag = "settings_theme_switch",
                    onCheckedChange = { onUpdateSettings(null, null, null, it) }
                )
                SettingToggleRow(
                    title = "Hide Home Zone",
                    subtitle = "Masks exact home coordinates from public views",
                    checked = profile.hideHomeZone,
                    accent = EmeraldSuccess,
                    testTag = "settings_privacy_switch",
                    onCheckedChange = { onUpdateSettings(it, null, null, null) }
                )
                SettingToggleRow(
                    title = "Walk Safety Reminder",
                    subtitle = "Show safety check before GPS walk capture",
                    checked = profile.safetyWarningsEnabled,
                    accent = NeonCyan,
                    testTag = "settings_safety_switch",
                    onCheckedChange = { onUpdateSettings(null, it, null, null) }
                )
                SettingToggleRow(
                    title = "Notifications",
                    subtitle = "Alerts for rewards, payouts, and battles",
                    checked = profile.notificationsEnabled,
                    accent = RoyalGold,
                    testTag = "settings_notif_switch",
                    onCheckedChange = { onUpdateSettings(null, null, it, null) }
                )
            }
        }

        // Help, Logout & Delete Account
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { showHelpDialog = true },
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("help_support_btn"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Help, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("How Rewards & Capture Work")
                }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("logout_btn"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sign Out")
                }
                TextButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("delete_account_btn")
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = DangerCrimson)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Account Data", color = DangerCrimson)
                }
            }
        }
    }

    if (showEditDialog) {
        var name by remember(profile.fullName) { mutableStateOf(profile.fullName) }
        var kingdom by remember(profile.kingdomName) { mutableStateOf(profile.kingdomName) }
        var city by remember(profile.city) { mutableStateOf(profile.city) }
        var country by remember(profile.country) { mutableStateOf(profile.country) }
        var editError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Name & Territory", color = RoyalGold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Changes update your profile, kingdom, and map territory labels for all players.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; editError = null },
                        label = { Text("Your Full Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_full_name_input")
                    )
                    OutlinedTextField(
                        value = kingdom,
                        onValueChange = { kingdom = it; editError = null },
                        label = { Text("Kingdom / Territory Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_kingdom_name_input")
                    )
                    OutlinedTextField(
                        value = city,
                        onValueChange = { city = it },
                        label = { Text("City") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = country,
                        onValueChange = { country = it },
                        label = { Text("Country") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (editError != null) {
                        Text(
                            text = editError ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = DangerCrimson
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val trimmedKingdom = kingdom.trim()
                        when {
                            trimmedName.length < 2 -> editError = "Full name must be at least 2 characters."
                            trimmedKingdom.length < 2 -> editError = "Kingdom / Territory name must be at least 2 characters."
                            else -> {
                                onUpdateProfile(
                                    trimmedName,
                                    trimmedKingdom,
                                    profile.avatarId,
                                    profile.bannerColor,
                                    profile.bannerEmblem,
                                    city.trim(),
                                    profile.state,
                                    country.trim()
                                )
                                showEditDialog = false
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                    modifier = Modifier.testTag("save_profile_changes_btn")
                ) { Text("Save Changes", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showEditDialog = false }) { Text("Cancel") } }
        )
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Step Kingdom Guide", color = RoyalGold) },
            text = {
                Text(
                    "• Earning Rate: 50,000 Steps = 10,000 Step Coins = ₹100.00 (500 Steps = 100 Coins = ₹1.00 • 5,000 Steps = 1,000 Coins = ₹10.00).\n\n• Walk daily to claim bonus Step Milestones (5k, 10k, 25k, 50k steps), Daily Check-Ins, and Territory Captures.\n\n• Free users can also watch up to 10 rewarded ads per day (+15 Coins per ad).\n\n• Withdraw starting from ₹10.00 (1,000 Coins / 5,000 Steps) up to ₹100.00+ via UPI. Your UPI ID is saved to the database so Admin can transfer your payout and update your profile status to Withdrawal Successful.\n\n• Upgrade to Step Kingdom Pro to remove all banner and video ads completely.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { TextButton(onClick = { showHelpDialog = false }) { Text("Close", color = RoyalGold) } }
        )
    }

    if (showUpiWithdrawDialog) {
        WithdrawCashDialog(
            cashBalance = profile.cashBalance,
            availableCoins = profile.coins,
            defaultUpiId = payoutRequests.firstOrNull()?.effectiveUpiId.orEmpty(),
            onDismiss = { showUpiWithdrawDialog = false },
            onSubmit = { method, dest, amount ->
                onRequestPayout(method, dest, amount) {
                    showUpiWithdrawDialog = false
                }
            }
        )
    }

    if (showProDialog) {
        ProSubscriptionDialog(
            billingState = billingState,
            onDismiss = { showProDialog = false },
            onSubscribeMonthly = {
                showProDialog = false
                onSubscribeMonthly()
            },
            onSubscribeYearly = {
                showProDialog = false
                onSubscribeYearly()
            },
            onRestore = {
                showProDialog = false
                onRestoreSubscription()
            }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Account Data?", color = DangerCrimson) },
            text = { Text("This permanently deletes your profile and kingdom record from Cloud Firestore and signs you out.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteDialog = false
                        onDeleteAccount()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DangerCrimson, contentColor = Color.White)
                ) { Text("Delete Permanently") }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = RoyalGold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accent: Color,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = accent, checkedThumbColor = Color.White),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun ProSubscriptionDialog(
    billingState: SubscriptionBillingState,
    onDismiss: () -> Unit,
    onSubscribeMonthly: () -> Unit,
    onSubscribeYearly: () -> Unit,
    onRestore: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(8.dp))
                Text("Step Kingdom Pro", color = RoyalGold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enjoy a completely ad-free Step Kingdom experience. Subscribed Pro members never see banner ads or video ad prompts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF0C182D),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !billingState.isPurchasing, onClick = onSubscribeMonthly)
                        .testTag("pro_plan_monthly_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Monthly Pro", style = MaterialTheme.typography.titleSmall, color = Color.White)
                            Text("100% Ad-Free • Cancel anytime", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(billingState.monthlyPrice, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = NeonCyan)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RoyalGold.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, RoyalGold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !billingState.isPurchasing, onClick = onSubscribeYearly)
                        .testTag("pro_plan_yearly_card")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Yearly Pro (Best Value)", style = MaterialTheme.typography.titleSmall, color = RoyalGold)
                            Text("100% Ad-Free • Save 33%", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                        }
                        Text(billingState.yearlyPrice, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = RoyalGold)
                    }
                }
                TextButton(
                    onClick = onRestore,
                    modifier = Modifier.align(Alignment.CenterHorizontally).testTag("restore_purchases_btn")
                ) {
                    Text("Restore Google Play Purchases", color = NeonCyan)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close", color = Color.White) }
        }
    )
}

