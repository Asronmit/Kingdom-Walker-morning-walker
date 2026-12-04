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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.DailyChallenge
import com.example.data.model.PayoutRequest
import com.example.data.model.RewardClaim
import com.example.data.model.RewardRules
import com.example.data.model.RewardsFeatureConfig
import com.example.data.model.StepMilestone
import com.example.data.model.UserProfile
import com.example.monetization.RewardedAdUiState
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.RoyalGoldButton
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DeepSlateNavy
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import java.text.NumberFormat
import java.util.Locale

@Composable
fun RewardsScreen(
    profile: UserProfile,
    challenges: List<DailyChallenge>,
    rewardClaims: List<RewardClaim>,
    payoutRequests: List<PayoutRequest>,
    rewardsConfig: RewardsFeatureConfig = RewardsFeatureConfig(),
    rewardedAdState: RewardedAdUiState,
    isBusy: Boolean,
    onClaimDailyCheckIn: () -> Unit,
    onClaimStepMilestone: (StepMilestone) -> Unit,
    onClaimChallenge: (DailyChallenge) -> Unit,
    onWatchRewardedAd: () -> Unit,
    onTriggerActionAd: (String) -> Unit = {},
    onOpenProUpgrade: () -> Unit,
    onConvertCoinsToCash: (Long) -> Unit,
    onRequestPayout: (method: String, destination: String, amount: Double, onDone: () -> Unit) -> Unit
) {
    val numFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val todayEpoch = remember { System.currentTimeMillis() / 86_400_000L }
    val dailyCheckInAvailable = profile.lastDailyRewardEpochDay != todayEpoch
    val nextDay = ((profile.lastDailyRewardDay % 7L) + 1L).toInt()
    val nextDayCoins = RewardRules.dailyCheckInCoins(nextDay)
    val milestones = remember { RewardRules.dailyStepMilestones() }

    val adsWatchedToday = RewardRules.effectiveAdsWatchedToday(profile, todayEpoch)
    val adsRemainingToday = (RewardRules.MAX_DAILY_REWARDED_ADS - adsWatchedToday).coerceAtLeast(0)
    val effectiveTotalCoinsForGoal = profile.coins + RewardRules.inrToCoins(profile.cashBalance)
    val goalProgress = (effectiveTotalCoinsForGoal.toFloat() / RewardRules.TARGET_COINS_FOR_100_INR.toFloat()).coerceIn(0f, 1f)
    val liveWalletInr = RewardRules.totalWalletInr(profile)
    val totalEarnedInr = RewardRules.totalEarnedInr(profile)

    var showConvertDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rewards & Wallet",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "50,000 Steps = ₹100.00 • Withdraw from ₹10.00 (5,000 Steps / 1,000 Coins)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (profile.subscriptionActive) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = RoyalGold.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, RoyalGold)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Verified, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PRO", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = RoyalGold)
                        }
                    }
                }
            }
        }

        // 1. Clean Earnings Wallet Card + 1,000 Coin (₹10.00) Withdrawal Progress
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
                            text = "CASH WALLET",
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalGold
                        )
                        Text(
                            text = RewardRules.formatInr(liveWalletInr),
                            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White
                        )
                        Text(
                            text = if (profile.cashBalance > 0.0) {
                                "Converted Cash: ${RewardRules.formatInr(profile.cashBalance)} • Total earned: ${RewardRules.formatInr(totalEarnedInr)}"
                            } else {
                                "Total earned: ${RewardRules.formatInr(totalEarnedInr)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldSuccess
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = RoyalGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.45f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.MonetizationOn,
                                    contentDescription = null,
                                    tint = RoyalGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = numFormat.format(profile.coins),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = RoyalGold
                                )
                            }
                            Text(
                                text = "≈ ${RewardRules.formatInr(RewardRules.coinsToInr(profile.coins))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "₹100 Goal: 50,000 Steps / 10,000 Coins",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                    Text(
                        text = "${(goalProgress * 100f).toInt()}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (effectiveTotalCoinsForGoal >= RewardRules.MIN_WITHDRAWAL_COINS) EmeraldSuccess else RoyalGold
                    )
                }
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { goalProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (effectiveTotalCoinsForGoal >= RewardRules.MIN_WITHDRAWAL_COINS) EmeraldSuccess else RoyalGold,
                    trackColor = Color(0xFF1A2942)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "50,000 Steps = ₹100 • 5,000 Steps = 1,000 Coins = ₹10 • 500 Steps = ₹1",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(Modifier.height(14.dp))
                if (!rewardsConfig.realMoneyWithdrawalsEnabled && rewardsConfig.noticeMessage.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = RoyalGold.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .testTag("withdrawals_disabled_notice")
                    ) {
                        Text(
                            text = rewardsConfig.noticeMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFFFE59E),
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onTriggerActionAd("convert_button_click")
                            showConvertDialog = true
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("open_convert_coins_btn")
                    ) {
                        Icon(Icons.Filled.SwapHoriz, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Convert", color = NeonCyan, fontWeight = FontWeight.Bold)
                    }

                    RoyalGoldButton(
                        text = "Withdraw",
                        icon = Icons.Filled.AccountBalanceWallet,
                        enabled = !isBusy,
                        onClick = {
                            onTriggerActionAd("withdraw_button_click")
                            showWithdrawDialog = true
                        },
                        modifier = Modifier.weight(1f),
                        testTag = "open_withdraw_cash_btn"
                    )
                }
            }
        }

        // 2. Watch & Earn Ads Section (ONLY for Free Users; Completely hidden for Subscribed Pro Users)
        if (!profile.subscriptionActive) {
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("watch_and_earn_section_card"),
                    cornerRadius = 22.dp,
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(NeonCyan.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayCircleFilled,
                                    contentDescription = null,
                                    tint = NeonCyan,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = "Watch & Earn Coins",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "+${RewardRules.COINS_PER_REWARDED_AD} Coins per ad • Max ${RewardRules.MAX_DAILY_REWARDED_ADS} ads/day",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (adsRemainingToday > 0) EmeraldSuccess.copy(alpha = 0.16f) else Color(0xFF1F2D45),
                            border = BorderStroke(
                                1.dp,
                                if (adsRemainingToday > 0) EmeraldSuccess.copy(alpha = 0.55f) else Color(0x337FA4E6)
                            )
                        ) {
                            Text(
                                text = "$adsWatchedToday/${RewardRules.MAX_DAILY_REWARDED_ADS}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (adsRemainingToday > 0) EmeraldSuccess else Color(0xFF93A7C9),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    // 10-slot daily ad progress strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (slot in 1..RewardRules.MAX_DAILY_REWARDED_ADS) {
                            val done = slot <= adsWatchedToday
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (done) EmeraldSuccess else Color(0xFF1A2942))
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (adsRemainingToday > 0) "$adsRemainingToday ads remaining today" else "Daily limit reached — resets tomorrow",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${adsWatchedToday * RewardRules.COINS_PER_REWARDED_AD} / ${RewardRules.MAX_DAILY_REWARDED_ADS * RewardRules.COINS_PER_REWARDED_AD} Coins",
                            style = MaterialTheme.typography.labelSmall,
                            color = RoyalGold
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    ElectricPurpleButton(
                        text = when {
                            adsRemainingToday <= 0 -> "Daily Limit Reached (10/10)"
                            rewardedAdState.isLoading -> "Loading Rewarded Ad..."
                            else -> "Watch Ad (+${RewardRules.COINS_PER_REWARDED_AD} Coins)"
                        },
                        icon = Icons.Filled.PlayCircleFilled,
                        enabled = adsRemainingToday > 0 && !isBusy,
                        onClick = onWatchRewardedAd,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "watch_rewarded_ad_btn"
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(RoyalGold.copy(alpha = 0.08f))
                            .clickable(onClick = onOpenProUpgrade)
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                            .testTag("rewards_upgrade_pro_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Prefer no ads? Upgrade to Pro (Ad-Free)",
                                style = MaterialTheme.typography.labelMedium,
                                color = RoyalGold
                            )
                        }
                        Text("View", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    }
                }
            }
        } else {
            // Subscribed Pro Users see zero ads & zero Watch-Ad prompts
            item {
                GlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pro_ad_free_active_card"),
                    goldBorder = true,
                    cornerRadius = 18.dp,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.WorkspacePremium, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Step Kingdom Pro Active", style = MaterialTheme.typography.titleSmall, color = RoyalGold)
                            Text(
                                text = "All banner and video ads are turned off for your account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 3. Daily Check-In Streak (Sustainable Coin Rewards)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CardGiftcard, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Daily Check-In Bonus", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("Day $nextDay • +$nextDayCoins Coins", style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                        }
                    }
                    Button(
                        onClick = onClaimDailyCheckIn,
                        enabled = dailyCheckInAvailable && !isBusy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (dailyCheckInAvailable) RoyalGold else Color(0xFF1F2D45),
                            contentColor = if (dailyCheckInAvailable) MidnightNavy else Color(0xFF93A7C9)
                        ),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.testTag("rewards_daily_checkin_btn")
                    ) {
                        Text(
                            text = if (dailyCheckInAvailable) "Claim" else "Claimed",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (day in 1..7) {
                        val claimed = day <= profile.lastDailyRewardDay.toInt()
                        val isCurrent = day == nextDay && dailyCheckInAvailable
                        val dayCoins = RewardRules.dailyCheckInCoins(day)
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                claimed -> EmeraldSuccess.copy(alpha = 0.2f)
                                isCurrent -> RoyalGold.copy(alpha = 0.2f)
                                else -> Color(0xFF0C182D)
                            },
                            border = BorderStroke(
                                1.dp,
                                when {
                                    claimed -> EmeraldSuccess
                                    isCurrent -> RoyalGold
                                    else -> Color(0x337FA4E6)
                                }
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("D$day", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                Text(
                                    text = if (claimed) "✓" else "+$dayCoins",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (claimed) EmeraldSuccess else RoyalGold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Challenging Daily Step Milestones (5k / 10k / 15k / 25k)
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Daily Step Challenges", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        text = "${numFormat.format(profile.todaySteps)} steps",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = NeonCyan
                    )
                }
                Spacer(Modifier.height(12.dp))

                milestones.forEachIndexed { idx, milestone ->
                    val key = RewardRules.dailyMilestoneKey(todayEpoch, milestone.id)
                    val claimed = key in profile.claimedMilestoneKeys
                    val unlocked = profile.todaySteps >= milestone.targetSteps
                    val progress = (profile.todaySteps.toFloat() / milestone.targetSteps.toFloat()).coerceIn(0f, 1f)

                    if (idx > 0) Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0C182D),
                        border = BorderStroke(
                            1.dp,
                            when {
                                claimed -> EmeraldSuccess.copy(alpha = 0.45f)
                                unlocked -> RoyalGold.copy(alpha = 0.65f)
                                else -> Color(0x2A7FA4E6)
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (claimed) EmeraldSuccess.copy(alpha = 0.18f) else RoyalGold.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (claimed) Icons.Filled.CheckCircle else Icons.Filled.DirectionsWalk,
                                            contentDescription = null,
                                            tint = if (claimed) EmeraldSuccess else RoyalGold,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(milestone.title, style = MaterialTheme.typography.titleSmall, color = Color.White)
                                        Text(
                                            text = "${numFormat.format(milestone.targetSteps)} steps • +${milestone.coinsReward} Coins",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = RoyalGold
                                        )
                                    }
                                }

                                Button(
                                    onClick = { onClaimStepMilestone(milestone) },
                                    enabled = unlocked && !claimed && !isBusy,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (unlocked && !claimed) EmeraldSuccess else Color(0xFF1F2D45),
                                        contentColor = if (unlocked && !claimed) MidnightNavy else Color(0xFF93A7C9)
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.testTag("claim_milestone_${milestone.id}")
                                ) {
                                    Text(
                                        text = when {
                                            claimed -> "Done"
                                            unlocked -> "Claim"
                                            else -> "${(progress * 100).toInt()}%"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = if (claimed || unlocked) EmeraldSuccess else NeonCyan,
                                trackColor = Color(0xFF1A2942)
                            )
                        }
                    }
                }
            }
        }

        // 5. Bonus Quests
        if (challenges.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Text("Bonus Quests", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    challenges.take(4).forEachIndexed { idx, q ->
                        if (idx > 0) Spacer(Modifier.height(8.dp))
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
                                    text = q.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "+${q.rewardCoins} Coins • ${numFormat.format(q.currentValue)}/${numFormat.format(q.targetValue)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = RoyalGold
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (q.readyToClaim) {
                                Button(
                                    onClick = { onClaimChallenge(q) },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldSuccess, contentColor = MidnightNavy),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("rewards_claim_quest_${q.id}")
                                ) {
                                    Text("Claim", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = if (q.claimed) "Claimed" else "${(q.progressFraction * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (q.claimed) EmeraldSuccess else NeonCyan
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Payout Requests & Live UPI Withdrawal Status
        item {
            GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                Text("UPI Withdrawal Requests", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Spacer(Modifier.height(8.dp))
                if (payoutRequests.isEmpty()) {
                    Text(
                        text = "No withdrawal requests yet. Walk 5,000 steps (1,000 Coins = ₹10) up to 50,000 steps (10,000 Coins = ₹100), tap Withdraw, and enter your UPI ID.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    payoutRequests.take(10).forEachIndexed { idx, req ->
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
                                    text = "${RewardRules.formatInr(req.cashAmount)} • ${req.payoutMethod}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                                Text(
                                    text = "UPI ID: ${req.effectiveUpiId}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = NeonCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${numFormat.format(req.coinsRedeemed)} Coins redeemed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = statusColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.6f))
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

        if (rewardClaims.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Text("Recent Reward Claims", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    rewardClaims.take(6).forEachIndexed { idx, claim ->
                        if (idx > 0) Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = claim.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (claim.cashEarned > 0.0) "+${RewardRules.formatInr(claim.cashEarned)}" else "+${claim.coinsEarned} Coins",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (claim.cashEarned > 0.0) EmeraldSuccess else RoyalGold
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConvertDialog) {
        ConvertCoinsDialog(
            availableCoins = profile.coins,
            onDismiss = { showConvertDialog = false },
            onConfirm = { coins ->
                showConvertDialog = false
                onConvertCoinsToCash(coins)
            }
        )
    }

    if (showWithdrawDialog) {
        WithdrawCashDialog(
            cashBalance = profile.cashBalance,
            availableCoins = profile.coins,
            defaultUpiId = payoutRequests.firstOrNull()?.effectiveUpiId.orEmpty(),
            onDismiss = { showWithdrawDialog = false },
            onSubmit = { method, dest, amount ->
                onRequestPayout(method, dest, amount) {
                    showWithdrawDialog = false
                }
            }
        )
    }
}

@Composable
private fun ConvertCoinsDialog(
    availableCoins: Long,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit
) {
    val numFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val presets = listOf(1_000L, 2_000L, 5_000L, 10_000L)
    var selectedCoins by remember { mutableLongStateOf(RewardRules.MIN_COINS_TO_CONVERT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateNavy,
        title = { Text("Convert Step Coins", color = RoyalGold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Available: ${numFormat.format(availableCoins)} Coins (≈ ${RewardRules.formatInr(RewardRules.coinsToInr(availableCoins))})",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { amt ->
                        val active = selectedCoins == amt
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) RoyalGold.copy(alpha = 0.22f) else Color(0xFF0C182D),
                            border = BorderStroke(1.dp, if (active) RoyalGold else Color(0x337FA4E6)),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedCoins = amt }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("${amt / 1000}k c", style = MaterialTheme.typography.labelMedium, color = Color.White)
                                Text("₹${(amt / RewardRules.COINS_PER_INR)}", style = MaterialTheme.typography.labelSmall, color = EmeraldSuccess)
                                Text("${(RewardRules.coinsToSteps(amt) / 1000)}k st", style = MaterialTheme.typography.labelSmall, color = NeonCyan)
                            }
                        }
                    }
                }
                if (availableCoins < RewardRules.MIN_COINS_TO_CONVERT) {
                    val needed = RewardRules.MIN_COINS_TO_CONVERT - availableCoins
                    Text(
                        text = "Rate: 50,000 Steps = 10,000 Coins = ₹100. Min. conversion: 1,000 Coins (₹10 / 5,000 Steps). Earn ${numFormat.format(needed)} more coins.",
                        style = MaterialTheme.typography.bodySmall,
                        color = RoyalGold
                    )
                } else {
                    Text(
                        text = "You will receive ${RewardRules.formatInr(RewardRules.coinsToInr(selectedCoins))} in your Cash Wallet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = EmeraldSuccess
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedCoins) },
                enabled = availableCoins >= selectedCoins && selectedCoins >= RewardRules.MIN_COINS_TO_CONVERT,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                modifier = Modifier.testTag("confirm_convert_coins_btn")
            ) {
                Text("Convert Now", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
        }
    )
}

@Composable
internal fun WithdrawCashDialog(
    cashBalance: Double,
    availableCoins: Long,
    defaultUpiId: String = "",
    onDismiss: () -> Unit,
    onSubmit: (method: String, destination: String, amount: Double) -> Unit
) {
    val numFormat = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val totalAvailableInr = cashBalance + RewardRules.coinsToInr(availableCoins)
    val presetAmounts = listOf(10, 20, 50, 100)
    var destination by remember { mutableStateOf(defaultUpiId) }
    var amountText by remember {
        mutableStateOf(
            if (totalAvailableInr >= RewardRules.MIN_PAYOUT_INR) {
                String.format(Locale.US, "%.0f", totalAvailableInr.toInt().coerceAtLeast(10).toDouble())
            } else {
                "10"
            }
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = RoyalGold,
        unfocusedBorderColor = Color(0x447FA4E6),
        focusedLabelColor = RoyalGold,
        unfocusedLabelColor = Color(0xFFA7B7D4),
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DeepSlateNavy,
        title = { Text("Withdraw via UPI (50k Steps = ₹100)", color = RoyalGold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Available: ${RewardRules.formatInr(totalAvailableInr)} (${numFormat.format(availableCoins)} Coins) • 500 Steps = 100 Coins = ₹1 • Min. ₹10",
                    style = MaterialTheme.typography.bodySmall,
                    color = EmeraldSuccess
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presetAmounts.forEach { presetInr ->
                        val active = amountText == presetInr.toString()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) RoyalGold.copy(alpha = 0.22f) else Color(0xFF0C182D),
                            border = BorderStroke(1.dp, if (active) RoyalGold else Color(0x337FA4E6)),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    amountText = presetInr.toString()
                                    errorText = null
                                }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "₹$presetInr",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (active) RoyalGold else Color.White
                                )
                                Text(
                                    text = "${(RewardRules.inrToSteps(presetInr.toDouble()) / 1000)}k st",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = destination,
                    onValueChange = { destination = it; errorText = null },
                    label = { Text("Enter Your UPI ID") },
                    placeholder = { Text("yourname@upi or 9876543210@ybl") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("payout_destination_input")
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' }; errorText = null },
                    label = { Text("Withdrawal Amount (INR • Min ₹10)") },
                    leadingIcon = { Icon(Icons.Filled.CurrencyRupee, contentDescription = null, tint = RoyalGold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth().testTag("payout_amount_input")
                )
                Text(
                    text = "Your UPI ID is saved to the database so Admin can transfer your money and update your profile status to Withdrawal Successful.",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
                if (errorText != null) {
                    Text(errorText ?: "", style = MaterialTheme.typography.bodySmall, color = DangerCrimson)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = amountText.toDoubleOrNull() ?: 0.0
                    val cleanUpi = destination.trim()
                    when {
                        cleanUpi.length < 3 -> errorText = "Please enter your valid UPI ID (e.g. yourname@upi)."
                        amount < RewardRules.MIN_PAYOUT_INR -> errorText = "Minimum withdrawal is 1,000 Step Coins (₹10.00)."
                        amount > totalAvailableInr + 0.001 -> {
                            val totalCoins = availableCoins + RewardRules.inrToCoins(cashBalance)
                            val requiredCoins = RewardRules.inrToCoins(amount)
                            val needed = (requiredCoins - totalCoins).coerceAtLeast(1L)
                            errorText = "You need ${numFormat.format(needed)} more Step Coins to withdraw ₹${amount.toInt()}."
                        }
                        else -> onSubmit("UPI", cleanUpi, amount)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                modifier = Modifier.testTag("submit_payout_request_btn")
            ) {
                Text("Withdraw via UPI", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
        }
    )
}

