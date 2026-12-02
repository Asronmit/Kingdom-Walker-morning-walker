package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.ElectricPurpleButton
import com.example.ui.components.GoldenCrownEmblem
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.TerritoryGreen
import com.example.ui.theme.TerritoryPurple
import kotlinx.coroutines.delay

@Composable
fun SplashScreen(onFinished: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(1750L)
        onFinished()
    }

    val infinite = rememberInfiniteTransition(label = "splash_particles")
    val drift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "drift"
    )

    Box(modifier = Modifier.fillMaxSize().background(MidnightNavy)) {
        Image(
            painter = painterResource(id = R.drawable.img_castle_splash_1796186238734),
            contentDescription = "Step Kingdom castle mountains",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xD907111F),
                            Color(0x5507111F),
                            Color(0x4407111F),
                            Color(0xE607111F)
                        )
                    )
                )
        )

        // Glowing animated particles
        Canvas(modifier = Modifier.fillMaxSize()) {
            for (i in 0 until 26) {
                val x = ((i * 73f + drift * 180f) % size.width)
                val y = size.height - ((i * 119f + drift * size.height) % size.height)
                val radius = 2.5f + (i % 4) * 1.3f
                drawCircle(
                    color = if (i % 2 == 0) RoyalGold.copy(alpha = 0.55f) else NeonCyan.copy(alpha = 0.45f),
                    radius = radius,
                    center = Offset(x, y)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 28.dp, vertical = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(24.dp))
                GoldenCrownEmblem(modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Step\nKingdom",
                    style = MaterialTheme.typography.displayLarge.copy(
                        brush = Brush.verticalGradient(listOf(Color(0xFFFFF2B2), RoyalGold, Color(0xFFD98A1B)))
                    ),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Walk • Capture • Conquer • Rule",
                    style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 1.4.sp()),
                    color = Color.White.copy(alpha = 0.92f),
                    textAlign = TextAlign.Center
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(5.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = RoyalGold,
                    trackColor = Color.White.copy(alpha = 0.2f)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Rise early • Preparing your morning realm...",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
        }
    }
}

private fun Double.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

private data class OnboardingPage(
    val title: String,
    val description: String,
    val badge: String
)

@Composable
fun OnboardingScreen(
    onComplete: () -> Unit
) {
    val pages = remember {
        listOf(
            OnboardingPage(
                title = "Own Your Morning,\nBuild Your Kingdom",
                description = "Step outside into the crisp morning air. Just 15 minutes of sunrise walking clears your mind, boosts all-day energy, and grows your royal empire.",
                badge = "STEP 1 OF 3 • MORNING WALK"
            ),
            OnboardingPage(
                title = "Turn Morning Loops\nInto Real Territory",
                description = "Walk around your neighborhood block or favorite park trail and return to your starting banner to claim real geographical area on the map.",
                badge = "STEP 2 OF 3 • CAPTURE"
            ),
            OnboardingPage(
                title = "Keep Your Dawn Streak\n& Conquer Rivals",
                description = "Stay motivated every morning with 3,000-step sunrise kickstarts, 7-day royal streaks, and thrilling 24-hour territory step battles.",
                badge = "STEP 3 OF 3 • CONQUER"
            )
        )
    }
    var pageIndex by remember { mutableIntStateOf(0) }
    val current = pages[pageIndex]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF0A192F), MidnightNavy, Color(0xFF050B14)))
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = current.badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RoyalGold
                )
                TextButton(
                    onClick = onComplete,
                    modifier = Modifier.testTag("onboarding_skip_btn")
                ) {
                    Text("Skip", color = Color.White.copy(alpha = 0.85f))
                }
            }

            // Visual Centerpiece
            Box(
                modifier = Modifier
                    .size(270.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .border(1.dp, RoyalGold.copy(alpha = 0.35f), RoundedCornerShape(32.dp)),
                contentAlignment = Alignment.Center
            ) {
                when (pageIndex) {
                    0 -> Image(
                        painter = painterResource(id = R.drawable.img_onboarding_map_1796186244195),
                        contentDescription = "Walk in the real world",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                    1 -> LoopCaptureIllustration()
                    else -> Image(
                        painter = painterResource(id = R.drawable.img_battle_arena_1796186242966),
                        contentDescription = "Battle rival kingdoms",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = current.title,
                    style = MaterialTheme.typography.displayMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = current.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                Spacer(Modifier.height(26.dp))

                // Page indicators
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pages.indices.forEach { idx ->
                        val active = idx == pageIndex
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(if (active) 26.dp else 8.dp)
                                .clip(CircleShape)
                                .background(if (active) RoyalGold else Color.White.copy(alpha = 0.25f))
                        )
                    }
                }
                Spacer(Modifier.height(26.dp))

                ElectricPurpleButton(
                    text = if (pageIndex < pages.lastIndex) "Next" else "Get Started",
                    icon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = {
                        if (pageIndex < pages.lastIndex) pageIndex++ else onComplete()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    testTag = if (pageIndex < pages.lastIndex) "onboarding_next_btn" else "onboarding_get_started_btn"
                )
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun LoopCaptureIllustration() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF153152), MidnightNavy))),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(32.dp)) {
            val pts = listOf(
                Offset(size.width * 0.50f, size.height * 0.12f),
                Offset(size.width * 0.86f, size.height * 0.36f),
                Offset(size.width * 0.78f, size.height * 0.80f),
                Offset(size.width * 0.28f, size.height * 0.86f),
                Offset(size.width * 0.14f, size.height * 0.44f)
            )
            val poly = Path().apply {
                pts.forEachIndexed { idx, offset ->
                    if (idx == 0) moveTo(offset.x, offset.y) else lineTo(offset.x, offset.y)
                }
                close()
            }
            drawPath(poly, color = TerritoryGreen.copy(alpha = 0.32f))
            drawPath(poly, color = NeonCyan, style = Stroke(width = 7f))
            pts.forEach { p ->
                drawCircle(Color.White, radius = 10f, center = p)
                drawCircle(TerritoryPurple, radius = 6f, center = p)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            GoldenCrownEmblem(modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                text = "CLOSED LOOP",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = RoyalGold
            )
        }
    }
}
