package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.content.MorningWalkGoalPreset
import com.example.ui.content.MorningWalkMotivation
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalStepKingdomColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryPurple

@Composable
fun MorningMotivationCard(
    todaySteps: Long,
    streakDays: Long,
    onStartMorningWalk: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalStepKingdomColors.current
    var quoteIndex by remember { mutableIntStateOf(MorningWalkMotivation.defaultDailyQuoteIndex()) }
    var selectedGoalId by remember { mutableStateOf(MorningWalkMotivation.goalPresets[1].id) }

    val selectedGoal: MorningWalkGoalPreset = remember(selectedGoalId) {
        MorningWalkMotivation.goalPresets.firstOrNull { it.id == selectedGoalId }
            ?: MorningWalkMotivation.goalPresets[1]
    }
    val currentQuote = MorningWalkMotivation.quotes[quoteIndex % MorningWalkMotivation.quotes.size]

    val rawStepProgress = (todaySteps.toFloat() / selectedGoal.targetSteps.toFloat()).coerceIn(0f, 1f)
    val animatedStepProgress by animateFloatAsState(
        targetValue = rawStepProgress,
        animationSpec = tween(durationMillis = 500),
        label = "morning_step_progress"
    )
    val goalReached = rawStepProgress >= 1f

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("morning_motivation_component"),
        goldBorder = true,
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Brush.radialGradient(listOf(RoyalGold.copy(alpha = 0.35f), Color.Transparent)))
                        .border(1.dp, RoyalGold.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.WbSunny,
                        contentDescription = "Morning Motivation",
                        tint = RoyalGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("Morning Motivation", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text("${streakDays}-Day Walk Streak", style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                }
            }

            IconButton(
                onClick = { quoteIndex = (quoteIndex + 1) % MorningWalkMotivation.quotes.size },
                modifier = Modifier.testTag("next_morning_quote_btn")
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Next quote", tint = RoyalGold)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Clean Quote Card
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color(0x590B1A33),
            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_inspirational_quote_box")
        ) {
            AnimatedContent(
                targetState = currentQuote,
                transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(200)) },
                label = "morning_quote_fade"
            ) { quote ->
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.FormatQuote, contentDescription = null, tint = RoyalGold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(quote.tag, style = MaterialTheme.typography.labelSmall, color = RoyalGold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "“${quote.quote}”",
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                        color = Color.White
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "— ${quote.author}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Compact 3-tier Morning Walking Goal selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MorningWalkMotivation.goalPresets.forEach { preset ->
                val selected = preset.id == selectedGoal.id
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) TerritoryPurple.copy(alpha = 0.32f) else Color(0x400D1E38),
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) RoyalGold else ext.glassBorder
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { selectedGoalId = preset.id }
                        .testTag("morning_goal_preset_${preset.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) RoyalGold else Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = "%,d".format(preset.targetSteps),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Daily Goal",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
            Text(
                text = "%,d / %,d steps".format(todaySteps.coerceAtMost(selectedGoal.targetSteps), selectedGoal.targetSteps),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (goalReached) EmeraldSuccess else RoyalGold
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { animatedStepProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (goalReached) EmeraldSuccess else NeonCyan,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = MorningWalkMotivation.morningProgressMessage(todaySteps, selectedGoal.targetSteps),
            style = MaterialTheme.typography.labelSmall,
            color = if (goalReached) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
