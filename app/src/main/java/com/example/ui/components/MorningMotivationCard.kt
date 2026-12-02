package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ProgressionRules
import com.example.ui.content.MorningWalkGoalPreset
import com.example.ui.content.MorningWalkMotivation
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.LocalStepKingdomColors
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryPurple
import java.util.Locale

@Composable
fun MorningMotivationCard(
    todaySteps: Long,
    todayDistanceMeters: Double,
    todayDurationSec: Long,
    streakDays: Long,
    hasCapturedTerritory: Boolean,
    onStartMorningWalk: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalStepKingdomColors.current
    var quoteIndex by remember { mutableIntStateOf(MorningWalkMotivation.defaultDailyQuoteIndex()) }
    var selectedGoalId by remember { mutableStateOf(MorningWalkMotivation.goalPresets[1].id) }
    var completedRituals by remember { mutableStateOf(setOf<String>()) }

    val selectedGoal: MorningWalkGoalPreset = remember(selectedGoalId) {
        MorningWalkMotivation.goalPresets.firstOrNull { it.id == selectedGoalId }
            ?: MorningWalkMotivation.goalPresets[1]
    }
    val currentQuote = MorningWalkMotivation.quotes[quoteIndex % MorningWalkMotivation.quotes.size]

    val rawStepProgress = (todaySteps.toFloat() / selectedGoal.targetSteps.toFloat()).coerceIn(0f, 1f)
    val animatedStepProgress by animateFloatAsState(
        targetValue = rawStepProgress,
        animationSpec = tween(durationMillis = 550),
        label = "morning_step_progress"
    )
    val distanceProgress = (todayDistanceMeters / selectedGoal.targetDistanceMeters).toFloat().coerceIn(0f, 1f)
    val durationMinutes = todayDurationSec / 60L
    val durationProgress = (durationMinutes.toFloat() / selectedGoal.targetDurationMinutes.toFloat()).coerceIn(0f, 1f)
    val goalReached = rawStepProgress >= 1f

    val pulseTransition = rememberInfiniteTransition(label = "sunrise_pulse")
    val sunScale by pulseTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Reverse),
        label = "sun_scale"
    )

    val effectiveRitualCount = MorningWalkMotivation.rituals.count { ritual ->
        ritual.id in completedRituals || (ritual.id == "loop" && hasCapturedTerritory)
    }

    GlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("morning_motivation_component"),
        goldBorder = true,
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        // Header Row: Sunrise Icon, Title, Dawn Window Badge, Refresh Quote Action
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
                        .size(40.dp)
                        .scale(sunScale)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(RoyalGold.copy(alpha = 0.42f), Color(0x22FF8A00), Color.Transparent)
                            )
                        )
                        .border(1.dp, RoyalGold.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.WbSunny,
                        contentDescription = "Morning Motivation sunrise",
                        tint = RoyalGold,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Morning Motivation",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${MorningWalkMotivation.morningWindowBadge()} • ${streakDays}d Streak",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = RoyalGold.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.55f)),
                modifier = Modifier
                    .clickable { quoteIndex = (quoteIndex + 1) % MorningWalkMotivation.quotes.size }
                    .testTag("next_morning_quote_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Next inspirational quote",
                        tint = RoyalGold,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "New Quote",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = RoyalGold
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Daily Inspirational Quote Box with Animated Transition
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(0x660B1A33),
            border = BorderStroke(1.dp, RoyalGold.copy(alpha = 0.28f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("daily_inspirational_quote_box")
        ) {
            AnimatedContent(
                targetState = currentQuote,
                transitionSpec = { fadeIn(tween(280)) togetherWith fadeOut(tween(220)) },
                label = "morning_quote_fade"
            ) { quote ->
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.FormatQuote,
                                contentDescription = null,
                                tint = RoyalGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = quote.tag,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = RoyalGold
                            )
                        }
                        Text(
                            text = "Daily Inspiration",
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "“${quote.quote}”",
                        style = MaterialTheme.typography.titleSmall.copy(fontStyle = FontStyle.Italic),
                        color = Color.White
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = quote.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "— ${quote.author}",
                        style = MaterialTheme.typography.labelSmall,
                        color = RoyalGold.copy(alpha = 0.85f)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Selectable Morning Walking Goal Tiers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Early Walking Goal",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = NeonCyan
            )
            Text(
                text = "${(rawStepProgress * 100).toInt()}% Complete",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = if (goalReached) EmeraldSuccess else RoyalGold
            )
        }
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MorningWalkMotivation.goalPresets.forEach { preset ->
                val selected = preset.id == selectedGoal.id
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) TerritoryPurple.copy(alpha = 0.34f) else Color(0x440D1E38),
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
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (selected) RoyalGold else Color.White,
                            maxLines = 1
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "%,d steps".format(preset.targetSteps),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = preset.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = NeonCyan
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Main Steps Goal Progress Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedGoal.label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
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
                .height(9.dp)
                .clip(RoundedCornerShape(5.dp)),
            color = if (goalReached) EmeraldSuccess else NeonCyan,
            trackColor = Color.White.copy(alpha = 0.14f)
        )
        Spacer(Modifier.height(10.dp))

        // Mini Distance & Active Time Walking Goal Trackers
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MorningMiniGoalPill(
                icon = Icons.Filled.Route,
                label = "Distance",
                value = "${ProgressionRules.formatDistance(todayDistanceMeters)} / ${String.format(Locale.US, "%.1f km", selectedGoal.targetDistanceMeters / 1000.0)}",
                progress = distanceProgress,
                accent = NeonCyan,
                modifier = Modifier.weight(1f)
            )
            MorningMiniGoalPill(
                icon = Icons.Filled.Timer,
                label = "Active Time",
                value = "${durationMinutes}m / ${selectedGoal.targetDurationMinutes}m",
                progress = durationProgress,
                accent = RoyalGold,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = MorningWalkMotivation.morningProgressMessage(todaySteps, selectedGoal.targetSteps),
            style = MaterialTheme.typography.bodySmall,
            color = if (goalReached) EmeraldSuccess else Color(0xFFD2E1FA)
        )

        Spacer(Modifier.height(14.dp))

        // Morning Walk Ritual Checklist
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Morning Walk Ritual",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = RoyalGold
            )
            Text(
                text = if (effectiveRitualCount == MorningWalkMotivation.rituals.size) "Ready to Rule!" else "$effectiveRitualCount / ${MorningWalkMotivation.rituals.size} Done",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (effectiveRitualCount == MorningWalkMotivation.rituals.size) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(MorningWalkMotivation.rituals, key = { it.id }) { ritual ->
                val checked = ritual.id in completedRituals || (ritual.id == "loop" && hasCapturedTerritory)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (checked) EmeraldSuccess.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, if (checked) EmeraldSuccess else ext.glassBorder),
                    modifier = Modifier
                        .clickable {
                            completedRituals = if (ritual.id in completedRituals) {
                                completedRituals - ritual.id
                            } else {
                                completedRituals + ritual.id
                            }
                        }
                        .testTag("morning_ritual_${ritual.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (checked) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                            contentDescription = ritual.title,
                            tint = if (checked) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = ritual.title,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (checked) EmeraldSuccess else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = ritual.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Why Walk Early Benefits Strip
        Text(
            text = "Why Exercise Early",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(MorningWalkMotivation.benefits, key = { it.title }) { benefit ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0x55122645),
                    border = BorderStroke(1.dp, NeonCyan.copy(alpha = 0.3f)),
                    modifier = Modifier.width(168.dp)
                ) {
                    Column(modifier = Modifier.padding(11.dp)) {
                        Text(
                            text = benefit.metric,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = RoyalGold
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = benefit.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = benefit.detail,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (!goalReached) {
            Spacer(Modifier.height(14.dp))
            RoyalGoldButton(
                text = "Start ${selectedGoal.label} Walk",
                icon = Icons.Filled.DirectionsWalk,
                onClick = onStartMorningWalk,
                modifier = Modifier.fillMaxWidth(),
                testTag = "morning_motivation_start_walk_btn"
            )
        }
    }
}

@Composable
private fun MorningMiniGoalPill(
    icon: ImageVector,
    label: String,
    value: String,
    progress: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color(0x4D0A1930),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1
            )
            Spacer(Modifier.height(5.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = if (progress >= 1f) EmeraldSuccess else accent,
                trackColor = Color.White.copy(alpha = 0.14f)
            )
        }
    }
}
