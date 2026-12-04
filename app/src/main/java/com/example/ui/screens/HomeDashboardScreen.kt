package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Battle
import com.example.data.model.GameNotification
import com.example.data.model.ProgressionRules
import com.example.data.model.RewardRules
import com.example.data.model.UserProfile
import com.example.ui.components.AvatarBadge
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.MorningMotivationCard
import com.example.ui.content.MorningWalkMotivation
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalStepKingdomColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    profile: UserProfile,
    globalRank: Int,
    activeBattles: List<Battle>,
    incomingPendingBattles: List<Battle> = emptyList(),
    notifications: List<GameNotification>,
    onStartCaptureClick: () -> Unit,
    onOpenRewards: () -> Unit,
    onWatchRewardedAd: () -> Unit = onOpenRewards,
    onOpenMyKingdom: () -> Unit,
    onOpenArena: () -> Unit,
    onRespondToBattle: (String, Boolean) -> Unit = { _, _ -> },
    onMarkNotificationRead: (String) -> Unit
) {
    var showNotificationsSheet by remember { mutableStateOf(false) }
    val unreadCount = notifications.count { !it.read }
    val todayEpoch = remember { System.currentTimeMillis() / 86_400_000L }
    val dailyCheckInReady = profile.lastDailyRewardEpochDay != todayEpoch
    val ext = LocalStepKingdomColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Clean Top Header (Avatar + Greeting + Bell)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    AvatarBadge(profile.avatarId, profile.fullName, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = MorningWalkMotivation.greetingForCurrentHour(profile.fullName.substringBefore(" ")),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("${profile.kingdomName} • Lv.${profile.level} • #$globalRank")
                                if (profile.subscriptionActive) append(" • PRO")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.goldAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { showNotificationsSheet = true },
                    modifier = Modifier.testTag("notifications_bell_btn")
                ) {
                    Box {
                        Icon(
                            imageVector = Icons.Filled.Notifications,
                            contentDescription = "Notifications",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                        if (unreadCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(DangerCrimson)
                            )
                        }
                    }
                }
            }
        }

        // 2. Clean Today's Walk Summary & Start CTA
        item {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = true,
                cornerRadius = 22.dp,
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "TODAY'S STEPS",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                        Text(
                            text = "%,d".format(profile.todaySteps),
                            style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.ExtraBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Lifetime: %,d steps (≈ %s)".format(
                                profile.totalSteps,
                                RewardRules.formatInr(RewardRules.stepsToInr(profile.totalSteps))
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalGold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Route, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(ProgressionRules.formatDistance(profile.todayDistanceMeters), style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("${profile.todayCalories} kcal", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Lv.${profile.level} ${profile.rankTitle}", style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                    Text("${profile.xp} / ${profile.nextLevelXp} XP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { profile.currentLevelProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = RoyalGold,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )

                Spacer(Modifier.height(16.dp))
                ElectricPurpleButton(
                    text = "Start Walk & Capture",
                    icon = Icons.Filled.Explore,
                    onClick = onStartCaptureClick,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "home_start_capture_btn"
                )
            }
        }

        // 3. Two Clean Quick-Access Cards: Rewards Wallet & My Kingdom
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_rewards_quick_card"),
                    goldBorder = dailyCheckInReady,
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onOpenRewards
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(22.dp))
                        if (dailyCheckInReady) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldSuccess.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = "Claim",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = EmeraldSuccess,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = RewardRules.formatInr(RewardRules.totalWalletInr(profile)),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "${"%,d".format(profile.coins)} Coins • 50k st = ₹100",
                        style = MaterialTheme.typography.labelSmall,
                        color = RoyalGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_my_kingdom_card"),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onOpenMyKingdom
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = ProgressionRules.formatArea(profile.totalAreaSqM),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${profile.territoryCount} Zones • Kingdom",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 3b. Watch & Earn Quick Shortcut (ONLY shown for Free users; hidden for Subscribed Pro users)
        if (!profile.subscriptionActive) {
            item {
                val watchedToday = RewardRules.effectiveAdsWatchedToday(profile, todayEpoch)
                val remaining = (RewardRules.MAX_DAILY_REWARDED_ADS - watchedToday).coerceAtLeast(0)
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_watch_earn_card"),
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp),
                    onClick = onWatchRewardedAd
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.PlayCircleFilled,
                                contentDescription = null,
                                tint = NeonCyan,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Watch & Earn Coins",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (remaining > 0) {
                                        "$remaining/${RewardRules.MAX_DAILY_REWARDED_ADS} ads left today • +${RewardRules.COINS_PER_REWARDED_AD} Coins each"
                                    } else {
                                        "10/10 daily ads completed • Come back tomorrow"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = NeonCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = "Watch",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = NeonCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3c. Incoming Battle Challenge Strip (shown whenever another user challenges you)
        if (incomingPendingBattles.isNotEmpty()) {
            item {
                val invite = incomingPendingBattles.first()
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("home_incoming_battle_card"),
                    goldBorder = true,
                    onClick = onOpenArena
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "⚔️ INCOMING BATTLE CHALLENGE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = RoyalGold
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${invite.attackerName} (${invite.attackerKingdomName}) wants to battle with you!",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Icon(Icons.Filled.Shield, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(24.dp))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = RoyalGold,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onRespondToBattle(invite.id, true) }
                                    .testTag("home_accept_battle_btn")
                            ) {
                                Text(
                                    text = "Accept Battle",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF1A1000),
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = DangerCrimson.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, DangerCrimson),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onRespondToBattle(invite.id, false) }
                                    .testTag("home_decline_battle_btn")
                            ) {
                                Text(
                                    text = "Decline",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = DangerCrimson,
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Active Battle Strip (only shown if there is an active battle)
        if (activeBattles.isNotEmpty()) {
            item {
                val battle = activeBattles.first()
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("home_active_battle_card"),
                    onClick = onOpenArena
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ACTIVE BATTLE", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DangerCrimson)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${battle.attackerKingdomName} vs ${battle.defenderKingdomName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = DangerCrimson, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        // 5. Streamlined Morning Motivation Component
        item {
            MorningMotivationCard(
                todaySteps = profile.todaySteps,
                streakDays = profile.streakDays,
                onStartMorningWalk = onStartCaptureClick
            )
        }

        item { Spacer(Modifier.height(12.dp)) }
    }

    if (showNotificationsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showNotificationsSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text("Notifications", style = MaterialTheme.typography.headlineSmall, color = RoyalGold)
                Spacer(Modifier.height(12.dp))
                if (notifications.isEmpty()) {
                    Text(
                        "You're all caught up!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    notifications.take(10).forEach { notif ->
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                            goldBorder = !notif.read,
                            onClick = { onMarkNotificationRead(notif.id) }
                        ) {
                            Text(notif.title, style = MaterialTheme.typography.titleSmall, color = if (notif.read) MaterialTheme.colorScheme.onSurface else RoyalGold)
                            Spacer(Modifier.height(3.dp))
                            Text(notif.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
