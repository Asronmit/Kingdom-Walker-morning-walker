package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Battle
import com.example.data.model.DailyChallenge
import com.example.data.model.GameNotification
import com.example.data.model.ProgressionRules
import com.example.data.model.Territory
import com.example.data.model.UserProfile
import com.example.ui.components.AvatarBadge
import com.example.ui.components.DemoModeBadge
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.components.MorningMotivationCard
import com.example.ui.content.MorningWalkMotivation
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DemoAmber
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalStepKingdomColors
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    profile: UserProfile,
    globalRank: Int,
    myTerritories: List<Territory>,
    activeBattles: List<Battle>,
    challenges: List<DailyChallenge>,
    notifications: List<GameNotification>,
    demoModeActive: Boolean,
    onToggleDemoMode: (Boolean) -> Unit,
    onStartCaptureClick: () -> Unit,
    onOpenMyKingdom: () -> Unit,
    onOpenBattles: () -> Unit,
    onClaimDailyReward: () -> Unit,
    onClaimChallenge: (DailyChallenge) -> Unit,
    onMarkNotificationRead: (String) -> Unit
) {
    var showNotificationsSheet by remember { mutableStateOf(false) }
    val unreadCount = notifications.count { !it.read }
    val todayEpoch = System.currentTimeMillis() / 86_400_000L
    val dailyClaimedToday = profile.lastDailyRewardEpochDay == todayEpoch
    val ext = LocalStepKingdomColors.current

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Top Header Bar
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
                            text = "${profile.kingdomName} • Lv.${profile.level} ${profile.rankTitle}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.goldAccent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (demoModeActive) DemoAmber.copy(alpha = 0.22f) else ext.glassSurface,
                        border = BorderStroke(1.dp, if (demoModeActive) DemoAmber else ext.glassBorder),
                        modifier = Modifier
                            .clickable { onToggleDemoMode(!demoModeActive) }
                            .testTag("home_demo_toggle_chip")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Science,
                                contentDescription = "Toggle Demo Mode",
                                tint = if (demoModeActive) DemoAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (demoModeActive) "Demo ON" else "Demo",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (demoModeActive) DemoAmber else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    Spacer(Modifier.width(6.dp))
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
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(DangerCrimson)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (demoModeActive) {
            item {
                DemoModeBadge(onDisable = { onToggleDemoMode(false) })
            }
        }

        // Hero Castle Banner Card matching prototype #4
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, ext.goldAccent.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_kingdom_banner_1796186239731),
                    contentDescription = "Kingdom Citadel Banner",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xE607111F), Color(0xAA07111F), Color(0x2207111F))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = MorningWalkMotivation.heroHeadlineForCurrentHour(),
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Global Rank #$globalRank • ${profile.streakDays}-Day Dawn Streak",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = RoyalGold
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ResourcePill(Icons.Filled.MonetizationOn, "${profile.coins}", RoyalGold)
                            ResourcePill(Icons.Filled.Shield, "${profile.shields}", NeonCyan)
                        }
                    }

                    // XP Bar
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Lv.${profile.level} ${profile.rankTitle}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                text = "${profile.xp} / ${profile.nextLevelXp} XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = RoyalGold
                            )
                        }
                        Spacer(Modifier.height(5.dp))
                        LinearProgressIndicator(
                            progress = { profile.currentLevelProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = RoyalGold,
                            trackColor = Color.White.copy(alpha = 0.22f)
                        )
                    }
                }
            }
        }

        // 3 Fitness Stat Cards (Steps Today, Distance, Calories) matching prototype #4
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatGlassTile(
                    icon = Icons.Filled.DirectionsWalk,
                    iconTint = Color(0xFFE07BFF),
                    value = "%,d".format(profile.todaySteps),
                    label = "Steps Today",
                    modifier = Modifier.weight(1f)
                )
                StatGlassTile(
                    icon = Icons.Filled.Route,
                    iconTint = NeonCyan,
                    value = ProgressionRules.formatDistance(profile.todayDistanceMeters),
                    label = "Distance",
                    modifier = Modifier.weight(1f)
                )
                StatGlassTile(
                    icon = Icons.Filled.LocalFireDepartment,
                    iconTint = RoyalGold,
                    value = "${profile.todayCalories}",
                    label = "Calories",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Walking Duration & Global Ranking compact strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Timer, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(ProgressionRules.formatDuration(profile.todayDurationSec), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("Walk Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                GlassCard(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("#$globalRank Global", style = MaterialTheme.typography.titleSmall, color = RoyalGold)
                            Text("${profile.territoryCount} Zones Held", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // My Kingdom Preview Card matching prototype #4
        item {
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_my_kingdom_card"),
                goldBorder = true,
                onClick = onOpenMyKingdom
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GoldenCrownEmblem(modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("My Kingdom", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = ProgressionRules.formatArea(profile.totalAreaSqM),
                            style = MaterialTheme.typography.headlineMedium,
                            color = ext.goldAccent
                        )
                        Text(
                            text = String.format(java.util.Locale.US, "%.4f km² • Tap to manage realm", profile.totalAreaSqM / 1_000_000.0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Mini Kingdom Map Preview Canvas
                    Box(
                        modifier = Modifier
                            .size(width = 112.dp, height = 78.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0A1D2E))
                            .border(1.dp, TerritoryGreen.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
                            val poly = Path().apply {
                                moveTo(size.width * 0.48f, size.height * 0.08f)
                                lineTo(size.width * 0.88f, size.height * 0.34f)
                                lineTo(size.width * 0.78f, size.height * 0.86f)
                                lineTo(size.width * 0.24f, size.height * 0.88f)
                                lineTo(size.width * 0.12f, size.height * 0.40f)
                                close()
                            }
                            drawPath(poly, color = if (myTerritories.isEmpty()) TerritoryGreen.copy(alpha = 0.25f) else TerritoryPurple.copy(alpha = 0.45f))
                            drawPath(poly, color = if (myTerritories.isEmpty()) TerritoryGreen else Color(0xFFE0B3FF), style = Stroke(width = 3f))
                        }
                        GoldenCrownEmblem(modifier = Modifier.size(20.dp))
                    }
                }
            }
        }

        // Prominent Animated Start Morning Walk Capture Button
        item {
            ElectricPurpleButton(
                text = "Start Morning Walk Capture",
                icon = Icons.Filled.Explore,
                onClick = onStartCaptureClick,
                modifier = Modifier.fillMaxWidth(),
                testTag = "home_start_capture_btn"
            )
        }

        // Morning Motivation Component (Daily Inspirational Quotes + Selectable Early Walking Goals)
        item {
            MorningMotivationCard(
                todaySteps = profile.todaySteps,
                todayDistanceMeters = profile.todayDistanceMeters,
                todayDurationSec = profile.todayDurationSec,
                streakDays = profile.streakDays,
                hasCapturedTerritory = myTerritories.isNotEmpty(),
                onStartMorningWalk = onStartCaptureClick
            )
        }

        // Active Battles Strip
        if (activeBattles.isNotEmpty()) {
            item {
                val battle = activeBattles.first()
                GlassCard(
                    modifier = Modifier.fillMaxWidth().testTag("home_active_battle_card"),
                    onClick = onOpenBattles
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("ACTIVE BATTLE (${activeBattles.size})", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = DangerCrimson)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${battle.attackerKingdomName} vs ${battle.defenderKingdomName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Contested: ${ProgressionRules.formatArea(battle.contestedAreaSqM)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = RoyalGold
                            )
                        }
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = DangerCrimson, modifier = Modifier.size(28.dp))
                    }
                }
            }
        }

        // 7-Day Daily Login Rewards
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("7-Day Royal Tribute", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                    Button(
                        onClick = onClaimDailyReward,
                        enabled = !dailyClaimedToday,
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp).testTag("claim_daily_reward_btn")
                    ) {
                        Text(
                            text = if (dailyClaimedToday) "Claimed" else "Claim Day ${((profile.lastDailyRewardDay % 7) + 1)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items((1..7).toList()) { day ->
                        val claimed = day <= profile.lastDailyRewardDay
                        val isNext = !dailyClaimedToday && day.toLong() == ((profile.lastDailyRewardDay % 7) + 1)
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                claimed -> EmeraldSuccess.copy(alpha = 0.2f)
                                isNext -> RoyalGold.copy(alpha = 0.22f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    claimed -> EmeraldSuccess
                                    isNext -> RoyalGold
                                    else -> ext.glassBorder
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("Day $day", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("+${day * 120} XP", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = if (claimed) EmeraldSuccess else RoyalGold)
                            }
                        }
                    }
                }
            }
        }

        // Daily Walking Challenges
        item {
            Text(
                text = "Daily & Weekly Quests",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        items(challenges, key = { it.id.ifBlank { it.title } }) { challenge ->
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = challenge.periodType,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (challenge.periodType == "WEEKLY") NeonCyan else RoyalGold
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "+${challenge.rewardXp} XP • +${challenge.rewardCoins} Gold",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldSuccess
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(challenge.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { challenge.progressFraction },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = if (challenge.readyToClaim || challenge.claimed) EmeraldSuccess else TerritoryPurple,
                            trackColor = Color.White.copy(alpha = 0.14f)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${challenge.currentValue} / ${challenge.targetValue}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = { onClaimChallenge(challenge) },
                        enabled = challenge.readyToClaim,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = RoyalGold,
                            contentColor = MidnightNavy,
                            disabledContainerColor = Color.White.copy(alpha = 0.10f)
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("claim_challenge_${challenge.id}")
                    ) {
                        Text(
                            text = when {
                                challenge.claimed -> "Done"
                                challenge.readyToClaim -> "Claim"
                                else -> "Active"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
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
                Text("Royal Dispatch & Alerts", style = MaterialTheme.typography.headlineMedium, color = RoyalGold)
                Spacer(Modifier.height(12.dp))
                if (notifications.isEmpty()) {
                    Text(
                        "No dispatches yet. Capture territories or battle rivals to receive royal alerts!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    notifications.take(12).forEach { notif ->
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

@Composable
private fun ResourcePill(icon: ImageVector, value: String, tint: Color) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0xB307111F),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text(value, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
        }
    }
}

@Composable
private fun StatGlassTile(
    icon: ImageVector,
    iconTint: Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
