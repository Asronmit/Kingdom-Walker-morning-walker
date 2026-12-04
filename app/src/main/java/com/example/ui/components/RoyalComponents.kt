package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MilitaryTech
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.R
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.draw.scale
import com.example.data.model.Battle
import com.example.data.model.ProgressionRules
import com.example.ui.theme.DangerCrimson
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalStepKingdomColors
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.RoyalGoldDeep
import com.example.ui.theme.TerritoryBlue
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import com.example.ui.theme.TerritoryRed
import com.example.ui.viewmodel.BattleOutcomeModal
import com.example.ui.viewmodel.CaptureCelebrationData
import com.example.ui.viewmodel.LevelUpModal
import com.example.ui.viewmodel.PendingBattlePrompt
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class AppTab(val label: String, val tag: String) {
    HOME("Home", "tab_home"),
    MAP("Map", "tab_map"),
    REWARDS("Rewards", "tab_rewards"),
    ARENA("Arena", "tab_arena"),
    PROFILE("Profile", "tab_profile")
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    goldBorder: Boolean = false,
    cornerRadius: Dp = 18.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalStepKingdomColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val borderColor = if (goldBorder) ext.goldAccent.copy(alpha = 0.55f) else ext.glassBorder

    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = ext.glassSurface,
        border = BorderStroke(1.dp, borderColor),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

@Composable
fun ElectricPurpleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "purple_button",
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true
) {
    val ext = LocalStepKingdomColors.current
    val shape = RoundedCornerShape(28.dp)
    val brush = Brush.horizontalGradient(listOf(ext.purpleStart, ext.purpleEnd))
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .height(54.dp)
            .testTag(testTag),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush = brush, shape = shape)
                .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
            contentAlignment = Alignment.Center
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 20.dp)
                ) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
fun RoyalGoldButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "gold_button",
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(28.dp)
    val brush = Brush.horizontalGradient(listOf(RoyalGold, RoyalGoldDeep))
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .height(52.dp)
            .testTag(testTag),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush = brush, shape = shape)
                .border(1.dp, Color.White.copy(alpha = 0.35f), shape),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = Color(0xFF1A1000),
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF1A1000)
                )
            }
        }
    }
}

@Composable
fun GoldenCrownEmblem(
    modifier: Modifier = Modifier.size(44.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.14f, h * 0.78f)
            lineTo(w * 0.08f, h * 0.30f)
            lineTo(w * 0.32f, h * 0.52f)
            lineTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.68f, h * 0.52f)
            lineTo(w * 0.92f, h * 0.30f)
            lineTo(w * 0.86f, h * 0.78f)
            close()
        }
        drawPath(
            path = path,
            brush = Brush.verticalGradient(listOf(Color(0xFFFFE58F), RoyalGold, RoyalGoldDeep))
        )
        drawPath(
            path = path,
            color = Color.White.copy(alpha = 0.5f),
            style = Stroke(width = w * 0.03f)
        )
        // Base band
        drawLine(
            color = Color(0xFF7A4B00),
            start = Offset(w * 0.15f, h * 0.84f),
            end = Offset(w * 0.85f, h * 0.84f),
            strokeWidth = h * 0.08f
        )
        // Jewels on tips
        drawCircle(RoyalGold, radius = w * 0.06f, center = Offset(w * 0.50f, h * 0.12f))
        drawCircle(NeonCyan, radius = w * 0.05f, center = Offset(w * 0.50f, h * 0.65f))
        drawCircle(DangerCrimson, radius = w * 0.04f, center = Offset(w * 0.30f, h * 0.67f))
        drawCircle(DangerCrimson, radius = w * 0.04f, center = Offset(w * 0.70f, h * 0.67f))
    }
}

@Composable
fun AvatarBadge(
    avatarId: String,
    name: String,
    size: Dp = 44.dp,
    borderColor: Color = RoyalGold
) {
    val isUri = avatarId.startsWith("content://") || avatarId.startsWith("http")
    val bgBrush = when (avatarId) {
        "crimson_lord" -> Brush.linearGradient(listOf(Color(0xFF991B1B), TerritoryRed))
        "azure_warden" -> Brush.linearGradient(listOf(Color(0xFF1E3A8A), TerritoryBlue))
        "emerald_ranger" -> Brush.linearGradient(listOf(Color(0xFF065F46), TerritoryGreen))
        "golden_queen" -> Brush.linearGradient(listOf(Color(0xFF92400E), RoyalGold))
        else -> Brush.linearGradient(listOf(Color(0xFF4C1D95), TerritoryPurple))
    }
    val icon = when (avatarId) {
        "crimson_lord" -> Icons.Filled.Shield
        "azure_warden" -> Icons.Filled.Explore
        "emerald_ranger" -> Icons.Filled.MilitaryTech
        "golden_queen" -> Icons.Filled.WorkspacePremium
        else -> Icons.Filled.Star
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bgBrush)
            .border(2.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (isUri) {
            AsyncImage(
                model = avatarId,
                contentDescription = "$name avatar",
                modifier = Modifier.fillMaxSize().clip(CircleShape),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = "$name avatar emblem",
                tint = Color.White,
                modifier = Modifier.size(size * 0.54f)
            )
        }
    }
}

@Composable
fun StepKingdomBottomBar(
    selectedTab: AppTab,
    activeBattleCount: Int,
    onSelectTab: (AppTab) -> Unit
) {
    val ext = LocalStepKingdomColors.current
    Surface(
        color = if (ext.isDark) Color(0xF50A1628) else Color(0xF7FFFFFF),
        border = BorderStroke(1.dp, ext.glassBorder),
        shadowElevation = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppTab.entries.forEach { tab ->
                val selected = tab == selectedTab
                val icon = when (tab) {
                    AppTab.HOME -> if (selected) Icons.Filled.Home else Icons.Outlined.Home
                    AppTab.MAP -> if (selected) Icons.Filled.Map else Icons.Outlined.Map
                    AppTab.REWARDS -> if (selected) Icons.Filled.CardGiftcard else Icons.Outlined.CardGiftcard
                    AppTab.ARENA -> if (selected) Icons.Filled.EmojiEvents else Icons.Outlined.EmojiEvents
                    AppTab.PROFILE -> if (selected) Icons.Filled.Person else Icons.Outlined.Person
                }
                val itemColor = if (selected) {
                    if (ext.isDark) Color.White else ext.purpleStart
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (selected) Brush.verticalGradient(
                                listOf(ext.purpleStart.copy(alpha = 0.42f), ext.purpleEnd.copy(alpha = 0.22f))
                            ) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag(tab.tag),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (selected) RoyalGold else itemColor,
                            modifier = Modifier.size(23.dp)
                        )
                        if (tab == AppTab.ARENA && activeBattleCount > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(DangerCrimson)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = itemColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun TerritoryCapturedDialog(
    data: CaptureCelebrationData,
    onDismiss: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "confetti")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart),
        label = "spin"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE6050B16))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            // Animated radial gold rays & floating confetti
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height * 0.34f)
                val rayCount = 12
                for (i in 0 until rayCount) {
                    val angle = ((i * 360f / rayCount) + spin) * PI / 180.0
                    val end = Offset(
                        x = center.x + (size.width * 0.7f * cos(angle)).toFloat(),
                        y = center.y + (size.width * 0.7f * sin(angle)).toFloat()
                    )
                    drawLine(
                        color = RoyalGold.copy(alpha = 0.08f),
                        start = center,
                        end = end,
                        strokeWidth = 28f
                    )
                }
                val confettiColors = listOf(RoyalGold, TerritoryPurple, NeonCyan, EmeraldSuccess, DangerCrimson)
                for (c in 0 until 24) {
                    val x = ((c * 137 + spin * 1.4f) % size.width)
                    val y = ((c * 97 + spin * 2.1f) % size.height)
                    drawCircle(
                        color = confettiColors[c % confettiColors.size].copy(alpha = 0.75f),
                        radius = 6f + (c % 5),
                        center = Offset(x, y)
                    )
                }
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = true,
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    GoldenCrownEmblem(modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFF4C1D95), TerritoryPurple, Color(0xFF4C1D95))))
                            .border(1.5.dp, RoyalGold, RoundedCornerShape(14.dp))
                            .padding(horizontal = 24.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Territory Captured!",
                            style = MaterialTheme.typography.headlineMedium,
                            color = RoyalGold
                        )
                    }
                    Spacer(Modifier.height(14.dp))

                    // Glowing Captured Polygon Preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0A172B))
                            .border(1.dp, TerritoryPurple.copy(alpha = 0.6f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(18.dp)) {
                            val pts = data.territory.polygonPoints
                            if (pts.size >= 3) {
                                val minLat = pts.minOf { it.lat }
                                val maxLat = pts.maxOf { it.lat }
                                val minLng = pts.minOf { it.lng }
                                val maxLng = pts.maxOf { it.lng }
                                val spanLat = (maxLat - minLat).coerceAtLeast(1e-6)
                                val spanLng = (maxLng - minLng).coerceAtLeast(1e-6)
                                val path = Path()
                                pts.forEachIndexed { idx, p ->
                                    val x = ((p.lng - minLng) / spanLng * size.width).toFloat()
                                    val y = ((1.0 - (p.lat - minLat) / spanLat) * size.height).toFloat()
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                path.close()
                                drawPath(path, color = TerritoryPurple.copy(alpha = 0.42f))
                                drawPath(path, color = Color(0xFFE0B3FF), style = Stroke(width = 4f))
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    if (data.territory.ownerDisplayName.isNotBlank() || data.territory.kingdomName.isNotBlank()) {
                        CaptureStatRow(
                            "Kingdom & Sovereign",
                            "${data.territory.ownerDisplayName.ifBlank { "Sovereign" }} • ${data.territory.kingdomName}",
                            Color.White
                        )
                    }
                    CaptureStatRow("Area Captured", ProgressionRules.formatArea(data.territory.areaSqM), RoyalGold)
                    CaptureStatRow("Steps Saved", "%,d".format(data.territory.stepsUsed), Color.White)
                    CaptureStatRow("Distance Walked", ProgressionRules.formatDistance(data.territory.distanceMeters), NeonCyan)
                    CaptureStatRow("XP Earned", "+${data.xpEarned} XP", EmeraldSuccess)
                    CaptureStatRow("Updated Kingdom Size", ProgressionRules.formatArea(data.updatedTotalAreaSqM), RoyalGold)

                    Spacer(Modifier.height(18.dp))
                    RoyalGoldButton(
                        text = "Add to My Kingdom",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "dismiss_capture_celebration_btn"
                    )
                }
            }
        }
    }
}

@Composable
private fun CaptureStatRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = valueColor)
    }
}

@Composable
fun BattleChallengeDialog(
    prompt: PendingBattlePrompt,
    attackerName: String,
    attackerLevel: Long,
    attackerAvatarId: String,
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xE6050B16))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = true,
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(0.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_battle_arena_1796186242966),
                        contentDescription = "Battle Arena",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0x4407111F), MidnightNavy)))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Battle Challenge",
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AvatarBadge(attackerAvatarId, attackerName, size = 56.dp, borderColor = RoyalGold)
                                Spacer(Modifier.height(4.dp))
                                Text(attackerName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                                Text("Level $attackerLevel", style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                            }
                            Text(
                                text = "VS",
                                style = MaterialTheme.typography.displayMedium,
                                color = RoyalGold
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AvatarBadge(prompt.defenderAvatarId, prompt.defenderName, size = 56.dp, borderColor = TerritoryRed)
                                Spacer(Modifier.height(4.dp))
                                Text(prompt.defenderName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                                Text("Level ${prompt.defenderLevel}", style = MaterialTheme.typography.labelSmall, color = TerritoryRed)
                            }
                        }
                    }
                }

                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Challenge Rules", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Both you and ${prompt.defenderName} will be notified immediately. Your 24-hour battle starts as soon as ${prompt.defenderName} accepts!",
                        style = MaterialTheme.typography.bodySmall,
                        color = RoyalGold
                    )
                    Spacer(Modifier.height(10.dp))
                    CaptureStatRow("Contested Territory", ProgressionRules.formatArea(prompt.contestedAreaSqM), RoyalGold)
                    CaptureStatRow("Duration", "24 Hours", Color.White)
                    CaptureStatRow("Victory Rule", "Highest Verified Steps Wins", NeonCyan)
                    CaptureStatRow("Tie Breaker", "Defender Retains Territory", MaterialTheme.colorScheme.onSurfaceVariant)
                    CaptureStatRow("Reward", "Territory + 650 XP + 250 Gold", EmeraldSuccess)
                    Spacer(Modifier.height(18.dp))
                    RoyalGoldButton(
                        text = "Send Battle Challenge",
                        onClick = onAccept,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "accept_battle_challenge_btn"
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().testTag("decline_battle_challenge_btn")
                    ) {
                        Text("Maybe Later", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun IncomingBattleInviteDialog(
    battle: Battle,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onDismiss: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "incoming_battle_pulse")
    val pulseScale by infinite.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse_scale"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xEB050B16))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = true,
                cornerRadius = 24.dp,
                contentPadding = PaddingValues(0.dp)
            ) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_battle_arena_1796186242966),
                        contentDescription = "Incoming Battle Challenge",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(Color(0x5507111F), MidnightNavy)))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DangerCrimson.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, RoyalGold)
                        ) {
                            Text(
                                text = "⚔️ INCOMING BATTLE REQUEST",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = RoyalGold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
                        Text(
                            text = "${battle.attackerName} wants to battle with you!",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AvatarBadge(battle.attackerAvatarId, battle.attackerName, size = 56.dp, borderColor = TerritoryRed)
                                Spacer(Modifier.height(4.dp))
                                Text(battle.attackerName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                                Text(battle.attackerKingdomName, style = MaterialTheme.typography.labelSmall, color = TerritoryRed, maxLines = 1)
                            }
                            Text(
                                text = "VS",
                                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                                color = RoyalGold,
                                modifier = Modifier.scale(pulseScale)
                            )
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                AvatarBadge(battle.defenderAvatarId, battle.defenderName, size = 56.dp, borderColor = RoyalGold)
                                Spacer(Modifier.height(4.dp))
                                Text(battle.defenderName, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1)
                                Text(battle.defenderKingdomName, style = MaterialTheme.typography.labelSmall, color = RoyalGold, maxLines = 1)
                            }
                        }
                    }
                }

                Column(modifier = Modifier.padding(20.dp)) {
                    CaptureStatRow("Challenger Kingdom", battle.attackerKingdomName, TerritoryRed)
                    CaptureStatRow("Contested Area", ProgressionRules.formatArea(battle.contestedAreaSqM), RoyalGold)
                    CaptureStatRow("Battle Duration", "24 Hours", Color.White)
                    CaptureStatRow("Victory Reward", "Territory + 650 XP + 250 Coins", EmeraldSuccess)
                    Spacer(Modifier.height(18.dp))
                    RoyalGoldButton(
                        text = "Accept Battle",
                        onClick = onAccept,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "incoming_accept_battle_btn"
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDecline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("incoming_decline_battle_btn"),
                        shape = RoundedCornerShape(28.dp),
                        border = BorderStroke(1.dp, DangerCrimson)
                    ) {
                        Text(
                            text = "Decline Battle",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = DangerCrimson
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BattleStartedAnimationDialog(
    battle: Battle,
    currentUserId: String,
    onStartWalkingNow: () -> Unit,
    onViewBattleArena: () -> Unit
) {
    val infinite = rememberInfiniteTransition(label = "battle_start_fx")
    val spin by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart),
        label = "battle_spin"
    )
    val clashPulse by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.14f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "clash_pulse"
    )
    val shockwave by infinite.animateFloat(
        initialValue = 0.15f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "shockwave"
    )

    val isAttacker = battle.attackerId == currentUserId
    val yourName = if (isAttacker) battle.attackerName else battle.defenderName
    val yourKingdom = if (isAttacker) battle.attackerKingdomName else battle.defenderKingdomName
    val yourAvatar = if (isAttacker) battle.attackerAvatarId else battle.defenderAvatarId
    val rivalName = if (isAttacker) battle.defenderName else battle.attackerName
    val rivalKingdom = if (isAttacker) battle.defenderKingdomName else battle.attackerKingdomName
    val rivalAvatar = if (isAttacker) battle.defenderAvatarId else battle.attackerAvatarId

    Dialog(
        onDismissRequest = onViewBattleArena,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF2040914))
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            // High-energy animated battle clash rays, shockwave rings & fiery sparks
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height * 0.36f)
                val rayCount = 16
                for (i in 0 until rayCount) {
                    val angle = ((i * 360f / rayCount) + spin) * PI / 180.0
                    val end = Offset(
                        x = center.x + (size.width * 0.85f * cos(angle)).toFloat(),
                        y = center.y + (size.width * 0.85f * sin(angle)).toFloat()
                    )
                    drawLine(
                        color = if (i % 2 == 0) RoyalGold.copy(alpha = 0.11f) else DangerCrimson.copy(alpha = 0.09f),
                        start = center,
                        end = end,
                        strokeWidth = 26f
                    )
                }

                // Expanding shockwave rings
                drawCircle(
                    color = RoyalGold.copy(alpha = (1f - shockwave) * 0.45f),
                    radius = size.width * 0.48f * shockwave,
                    center = center,
                    style = Stroke(width = 6f)
                )
                drawCircle(
                    color = DangerCrimson.copy(alpha = (1f - shockwave) * 0.35f),
                    radius = size.width * 0.34f * shockwave,
                    center = center,
                    style = Stroke(width = 4f)
                )

                // Floating battle embers
                val emberColors = listOf(RoyalGold, DangerCrimson, NeonCyan, TerritoryPurple, EmeraldSuccess)
                for (c in 0 until 28) {
                    val x = ((c * 149 + spin * 1.8f) % size.width)
                    val y = ((c * 103 + spin * 2.6f) % size.height)
                    drawCircle(
                        color = emberColors[c % emberColors.size].copy(alpha = 0.82f),
                        radius = 5f + (c % 6),
                        center = Offset(x, y)
                    )
                }
            }

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                goldBorder = true,
                cornerRadius = 26.dp,
                contentPadding = PaddingValues(22.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Glowing Animated Clash Shield Header
                    Box(
                        modifier = Modifier
                            .scale(clashPulse)
                            .size(74.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(RoyalGold, DangerCrimson, TerritoryPurple)
                                )
                            )
                            .border(2.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Shield,
                            contentDescription = "Battle Started",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(DangerCrimson, TerritoryPurple, RoyalGoldDeep)
                                )
                            )
                            .border(1.5.dp, RoyalGold, RoundedCornerShape(16.dp))
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "⚔️ YOUR BATTLE IS STARTED! ⚔️",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "24-Hour Live Step Showdown Has Begun!",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(18.dp))

                    // Clashing Avatars Box
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF0A172B),
                        border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                AvatarBadge(yourAvatar, yourName, size = 62.dp, borderColor = NeonCyan)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "$yourName (You)",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = yourKingdom,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = NeonCyan,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .scale(clashPulse)
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(RoyalGold, DangerCrimson)))
                                    .border(2.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "VS",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                    color = MidnightNavy
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.weight(1f)
                            ) {
                                AvatarBadge(rivalAvatar, rivalName, size = 62.dp, borderColor = TerritoryRed)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = rivalName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = rivalKingdom,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TerritoryRed,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    CaptureStatRow("Contested Zone", ProgressionRules.formatArea(battle.contestedAreaSqM), RoyalGold)
                    CaptureStatRow("Countdown Timer", "24:00:00 Live", NeonCyan)
                    CaptureStatRow("Winner Prize", "+650 XP • +250 Coins • Territory", EmeraldSuccess)

                    Spacer(Modifier.height(20.dp))
                    RoyalGoldButton(
                        text = "Start Walking & Battle Now!",
                        onClick = onStartWalkingNow,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "battle_started_walk_now_btn"
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onViewBattleArena,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("battle_started_view_arena_btn")
                    ) {
                        Text(
                            text = "View Battle Arena",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = NeonCyan
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BattleOutcomeDialog(
    outcome: BattleOutcomeModal,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            goldBorder = outcome.victory,
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (outcome.victory) {
                    GoldenCrownEmblem(modifier = Modifier.size(60.dp))
                } else {
                    Icon(
                        imageVector = Icons.Filled.Shield,
                        contentDescription = "Battle Ended",
                        tint = DangerCrimson,
                        modifier = Modifier.size(56.dp)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (outcome.victory) "GLORIOUS VICTORY!" else "DEFEAT IN BATTLE",
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (outcome.victory) RoyalGold else DangerCrimson,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (outcome.victory)
                        "You outmarched ${outcome.opponentKingdomName} and conquered ${ProgressionRules.formatArea(outcome.contestedAreaSqM)}!"
                    else
                        "${outcome.opponentKingdomName} held the line. Rally your steps and strike again!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                CaptureStatRow("Your Battle Steps", "%,d".format(outcome.yourSteps), NeonCyan)
                CaptureStatRow("Opponent Steps", "%,d".format(outcome.opponentSteps), TerritoryRed)
                CaptureStatRow("XP Earned", "+${outcome.xpEarned} XP", EmeraldSuccess)
                Spacer(Modifier.height(18.dp))
                RoyalGoldButton(
                    text = "Continue",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "dismiss_battle_outcome_btn"
                )
            }
        }
    }
}

@Composable
fun LevelUpDialog(
    modal: LevelUpModal,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            goldBorder = true,
            cornerRadius = 24.dp,
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                GoldenCrownEmblem(modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text("LEVEL UP!", style = MaterialTheme.typography.headlineLarge, color = RoyalGold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Level ${modal.newLevel} • ${modal.newRankTitle}",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Your banners rise higher across the realm. Keep walking to expand your empire!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                RoyalGoldButton(
                    text = "Claim Royal Title",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    testTag = "dismiss_level_up_btn"
                )
            }
        }
    }
}
