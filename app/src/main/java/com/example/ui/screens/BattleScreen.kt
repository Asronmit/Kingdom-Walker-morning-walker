package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.Battle
import com.example.data.model.Kingdom
import com.example.data.model.ProgressionRules
import com.example.data.model.UserProfile
import com.example.engine.DemoWorldProvider
import com.example.ui.components.AvatarBadge
import com.example.ui.components.DemoModeBadge
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GlassCard
import com.example.ui.components.RoyalGoldButton
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.DemoAmber
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryRed
import kotlinx.coroutines.delay

@Composable
fun BattleScreen(
    profile: UserProfile,
    currentUserId: String,
    battles: List<Battle>,
    rivalKingdoms: List<Kingdom>,
    demoModeActive: Boolean,
    onToggleDemoMode: (Boolean) -> Unit,
    onRespondToBattle: (String, Boolean) -> Unit,
    onChallengeKingdom: (Kingdom, Boolean) -> Unit,
    onAddDemoBattleSteps: (Battle, Long) -> Unit,
    onConcludeBattle: (Battle) -> Unit,
    onGoToMapToWalk: () -> Unit
) {
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val activeBattles = battles.filter { it.status == "ACTIVE" }
    val pendingBattles = battles.filter { it.status == "PENDING" }
    val pastBattles = battles.filter { it.status == "COMPLETED" || it.status == "DECLINED" }
    val rivalsToChallenge = remember(rivalKingdoms, currentUserId, demoModeActive) {
        val realRivals = rivalKingdoms.filter { it.ownerId != currentUserId }
        if (demoModeActive) realRivals + DemoWorldProvider.sampleDemoLeaderboardKingdoms()
        else realRivals
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Battle Arena", style = MaterialTheme.typography.headlineLarge, color = RoyalGold)
                    Text(
                        "24-Hour Verified Step Showdowns",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = RoyalGold.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.5f))
                ) {
                    Text(
                        text = "${profile.battlesWon}W - ${profile.battlesLost}L",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (demoModeActive) {
            item {
                DemoModeBadge(onDisable = { onToggleDemoMode(false) })
            }
        }

        // ACTIVE BATTLES (Matches prototype image #9!)
        if (activeBattles.isNotEmpty()) {
            items(activeBattles, key = { it.id }) { battle ->
                ActiveBattleArenaCard(
                    battle = battle,
                    currentUserId = currentUserId,
                    nowMillis = nowMillis,
                    onGoToMapToWalk = onGoToMapToWalk,
                    onAddDemoSteps = { onAddDemoBattleSteps(battle, 850L) },
                    onConcludeNow = { onConcludeBattle(battle) }
                )
            }
        } else {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(44.dp))
                        Spacer(Modifier.height(8.dp))
                        Text("No Active Territory Battles", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Overlap a rival territory on the map or issue a direct border challenge below to launch a 24-hour step battle.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(14.dp))
                        if (!demoModeActive && rivalsToChallenge.isEmpty()) {
                            ElectricPurpleButton(
                                text = "Enable Demo Mode for Test Battle",
                                icon = Icons.Filled.Science,
                                onClick = { onToggleDemoMode(true) },
                                modifier = Modifier.fillMaxWidth(),
                                testTag = "battle_enable_demo_btn"
                            )
                        }
                    }
                }
            }
        }

        // PENDING CHALLENGES
        if (pendingBattles.isNotEmpty()) {
            item {
                Text("Incoming Challenges", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            items(pendingBattles, key = { it.id }) { battle ->
                GlassCard(modifier = Modifier.fillMaxWidth(), goldBorder = true) {
                    Text(
                        text = "${battle.attackerKingdomName} challenges ${battle.defenderKingdomName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Text(
                        text = "Contested: ${ProgressionRules.formatArea(battle.contestedAreaSqM)} • 24h Step Showdown",
                        style = MaterialTheme.typography.bodySmall,
                        color = RoyalGold
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        RoyalGoldButton(
                            text = "Accept",
                            onClick = { onRespondToBattle(battle.id, true) },
                            modifier = Modifier.weight(1f),
                            testTag = "accept_pending_battle_${battle.id}"
                        )
                        OutlinedButton(
                            onClick = { onRespondToBattle(battle.id, false) },
                            modifier = Modifier.weight(1f).height(52.dp),
                            shape = RoundedCornerShape(28.dp)
                        ) {
                            Text("Decline", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // CHALLENGE RIVAL KINGDOMS
        if (rivalsToChallenge.isNotEmpty()) {
            item {
                Text("Challenge Rival Kingdoms", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            items(rivalsToChallenge.take(6), key = { it.id.ifBlank { it.ownerId } }) { rival ->
                val isDemoRival = rival.ownerId.startsWith("demo_")
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            AvatarBadge(rival.avatarId, rival.ownerDisplayName, size = 44.dp, borderColor = TerritoryRed)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(rival.kingdomName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(
                                    text = "${rival.ownerDisplayName} • Lv.${rival.level} • ${ProgressionRules.formatArea(rival.totalAreaSqM)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { onChallengeKingdom(rival, isDemoRival || demoModeActive) },
                            colors = ButtonDefaults.buttonColors(containerColor = DangerCrimson, contentColor = Color.White),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("challenge_rival_${rival.ownerId}")
                        ) {
                            Text("Raid", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }

        // BATTLE HISTORY
        if (pastBattles.isNotEmpty()) {
            item {
                Text("Battle History", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            }
            items(pastBattles, key = { it.id }) { battle ->
                val userWon = battle.winnerId == currentUserId
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${battle.attackerKingdomName} vs ${battle.defenderKingdomName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Steps: %,d vs %,d • %s".format(
                                    battle.attackerSteps,
                                    battle.defenderSteps,
                                    ProgressionRules.formatArea(battle.contestedAreaSqM)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (userWon) EmeraldSuccess.copy(alpha = 0.2f) else DangerCrimson.copy(alpha = 0.2f)
                        ) {
                            Text(
                                text = if (battle.status == "DECLINED") "DECLINED" else if (userWon) "VICTORY" else "DEFEAT",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (userWon) EmeraldSuccess else DangerCrimson,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveBattleArenaCard(
    battle: Battle,
    currentUserId: String,
    nowMillis: Long,
    onGoToMapToWalk: () -> Unit,
    onAddDemoSteps: () -> Unit,
    onConcludeNow: () -> Unit
) {
    val remainingSec = ((battle.endsAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    val totalSteps = (battle.attackerSteps + battle.defenderSteps).coerceAtLeast(1L)
    val attackerRatio = (battle.attackerSteps.toFloat() / totalSteps.toFloat()).coerceIn(0.08f, 0.92f)
    val attackerPct = ((battle.attackerSteps * 100.0) / totalSteps).toInt()
    val defenderPct = 100 - attackerPct

    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("active_battle_card_${battle.id}"),
        goldBorder = true,
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column {
            // Header + Countdown + Players + Split Progress Bar (matching prototype #9!)
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Timer, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${ProgressionRules.formatDuration(remainingSec)} Remaining",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold
                    )
                }
                if (battle.simulated) {
                    Text(
                        text = "DEMO MODE TEST BATTLE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = DemoAmber,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                    )
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.weight(1f)) {
                        AvatarBadge(battle.attackerAvatarId, battle.attackerName, size = 46.dp, borderColor = NeonCyan)
                        Spacer(Modifier.height(6.dp))
                        Text(battle.attackerName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                        Text("%,d Steps".format(battle.attackerSteps), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = NeonCyan)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("VS", style = MaterialTheme.typography.headlineMedium, color = RoyalGold)
                        Text(ProgressionRules.formatArea(battle.contestedAreaSqM), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                        AvatarBadge(battle.defenderAvatarId, battle.defenderName, size = 46.dp, borderColor = TerritoryRed)
                        Spacer(Modifier.height(6.dp))
                        Text(battle.defenderName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                        Text("%,d Steps".format(battle.defenderSteps), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = TerritoryRed)
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Split Blue vs Red Tug-of-War Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.1f))
                ) {
                    Box(
                        modifier = Modifier
                            .weight(attackerRatio)
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(Color(0xFF0284C7), NeonCyan)))
                    )
                    Box(
                        modifier = Modifier
                            .weight((1f - attackerRatio).coerceAtLeast(0.05f))
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(Color(0xFFF97316), TerritoryRed)))
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("$attackerPct%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = NeonCyan)
                    Text("$defenderPct%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = TerritoryRed)
                }
            }

            // Battlefield Banner Backdrop with "Keep Walking!" callout
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(165.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_battle_arena_1796186242966),
                    contentDescription = "Battlefield",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(0x3307111F), Color(0xE607111F))))
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.DirectionsWalk, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(28.dp))
                    Text("Keep Walking!", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "Increase your verified steps to claim victory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }

            // Battle Actions
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (battle.simulated) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onAddDemoSteps,
                            colors = ButtonDefaults.buttonColors(containerColor = DemoAmber, contentColor = MidnightNavy),
                            modifier = Modifier.weight(1f).testTag("battle_add_demo_steps_btn")
                        ) {
                            Text("+850 Demo Steps", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        Button(
                            onClick = onConcludeNow,
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = MidnightNavy),
                            modifier = Modifier.weight(1f).testTag("battle_conclude_demo_btn")
                        ) {
                            Icon(Icons.Filled.EmojiEvents, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Resolve Now", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                        }
                    }
                } else {
                    ElectricPurpleButton(
                        text = if (remainingSec == 0L) "Claim Battle Outcome" else "Walk Now to Add Steps",
                        onClick = { if (remainingSec == 0L) onConcludeNow() else onGoToMapToWalk() },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "battle_walk_or_claim_btn"
                    )
                }
            }
        }
    }
}
