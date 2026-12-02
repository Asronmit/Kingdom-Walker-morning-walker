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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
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
import androidx.compose.ui.unit.dp
import com.example.data.model.ProgressionRules
import com.example.data.model.UserAchievement
import com.example.data.model.UserProfile
import com.example.data.model.WalkingSession
import com.example.ui.components.AvatarBadge
import com.example.ui.components.GlassCard
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DemoAmber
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
    demoModeActive: Boolean,
    onToggleDemoMode: (Boolean) -> Unit,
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
    var historyRange by remember { mutableIntStateOf(0) } // 0=Daily, 1=Weekly, 2=Monthly
    var showEditDialog by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker per Google Play Policy!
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Profile Hero Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box {
                        AvatarBadge(profile.avatarId, profile.fullName, size = 68.dp)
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
                            "Lv.${profile.level} ${profile.rankTitle} • ${profile.city}, ${profile.country}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showEditDialog = true }, modifier = Modifier.testTag("edit_profile_btn")) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit Profile", tint = RoyalGold)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ProfileMetric("Lifetime Steps", "%,d".format(profile.totalSteps))
                    ProfileMetric("Territory", ProgressionRules.formatArea(profile.totalAreaSqM))
                    ProfileMetric("Win Rate", "${profile.winRatePercent}%")
                }
            }
        }

        // Walking History Bar Chart (Daily / Weekly / Monthly)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Walking History", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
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
                Canvas(modifier = Modifier.fillMaxWidth().height(110.dp)) {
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
                    text = "${sessions.size} recorded walking sessions synced in Cloud Firestore",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Achievement Collection (All 8 Badges)
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "Achievements (${achievements.count { it.unlocked }}/${achievements.size})",
                    style = MaterialTheme.typography.titleLarge,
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
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        badge.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (badge.unlocked) RoyalGold else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(badge.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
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

        // Settings & Privacy Card
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text("Game, Privacy & Safety Settings", style = MaterialTheme.typography.titleMedium, color = RoyalGold)
                Spacer(Modifier.height(10.dp))
                SettingToggleRow(
                    title = "Demo Mode (Simulated GPS & Battles)",
                    subtitle = "Test territory loops & battles without physically walking",
                    checked = demoModeActive,
                    accent = DemoAmber,
                    testTag = "settings_demo_switch",
                    onCheckedChange = onToggleDemoMode
                )
                SettingToggleRow(
                    title = "Royal Dark Theme",
                    subtitle = "Switch between Dark Navy and Light Sovereign mode",
                    checked = profile.darkModeEnabled,
                    accent = TerritoryPurple,
                    testTag = "settings_theme_switch",
                    onCheckedChange = { onUpdateSettings(null, null, null, it) }
                )
                SettingToggleRow(
                    title = "Hide Sensitive Home Zone",
                    subtitle = "Masks exact home coordinates from public map views",
                    checked = profile.hideHomeZone,
                    accent = EmeraldSuccess,
                    testTag = "settings_privacy_switch",
                    onCheckedChange = { onUpdateSettings(it, null, null, null) }
                )
                SettingToggleRow(
                    title = "Pre-Walk Safety Warnings",
                    subtitle = "Show traffic & boundary safety reminder before capture",
                    checked = profile.safetyWarningsEnabled,
                    accent = NeonCyan,
                    testTag = "settings_safety_switch",
                    onCheckedChange = { onUpdateSettings(null, it, null, null) }
                )
                SettingToggleRow(
                    title = "Royal Notifications",
                    subtitle = "Alerts for territory attacks, battles, and quests",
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
                    Text("Help, Anti-Cheat & Safety Guide")
                }
                Button(
                    onClick = onSignOut,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("logout_btn"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Logout")
                }
                TextButton(
                    onClick = { showDeleteDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("delete_account_btn")
                ) {
                    Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = DangerCrimson)
                    Spacer(Modifier.width(6.dp))
                    Text("Delete Account & Kingdom Data", color = DangerCrimson)
                }
            }
        }
    }

    if (showEditDialog) {
        var name by remember { mutableStateOf(profile.fullName) }
        var kingdom by remember { mutableStateOf(profile.kingdomName) }
        var city by remember { mutableStateOf(profile.city) }
        var country by remember { mutableStateOf(profile.country) }
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Sovereign Profile", color = RoyalGold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true)
                    OutlinedTextField(value = kingdom, onValueChange = { kingdom = it }, label = { Text("Kingdom Name") }, singleLine = true)
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true)
                    OutlinedTextField(value = country, onValueChange = { country = it }, label = { Text("Country") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateProfile(name, kingdom, profile.avatarId, profile.bannerColor, profile.bannerEmblem, city, profile.state, country)
                        showEditDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy)
                ) { Text("Save") }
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
                    "• Walk closed loops of at least 200 steps, 100m distance, and 500 m² area to capture territory.\n\n• Crossing into a rival kingdom launches a 24-hour verified step battle. Highest verified steps win; ties stay with the defender.\n\n• Anti-cheat filters reject vehicle speeds (>15 km/h), GPS teleportation spikes, and self-intersecting routes.\n\n• Enable Demo Mode anytime to simulate walking loops and test battles safely.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { TextButton(onClick = { showHelpDialog = false }) { Text("Close", color = RoyalGold) } }
        )
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Account Data?", color = DangerCrimson) },
            text = { Text("This permanently deletes your Step Kingdom profile and public kingdom record from Cloud Firestore and signs you out.") },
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
