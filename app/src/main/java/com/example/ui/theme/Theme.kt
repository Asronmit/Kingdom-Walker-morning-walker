package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class StepKingdomExtendedColors(
    val glassSurface: Color,
    val glassElevated: Color,
    val glassBorder: Color,
    val goldAccent: Color,
    val goldDeep: Color,
    val purpleStart: Color,
    val purpleEnd: Color,
    val neonRoute: Color,
    val territoryOwn: Color,
    val territoryRival: Color,
    val territoryAlly: Color,
    val territoryNeutral: Color,
    val territoryBonus: Color,
    val isDark: Boolean
)

val LocalStepKingdomColors = staticCompositionLocalOf {
    StepKingdomExtendedColors(
        glassSurface = GlassCardSurface,
        glassElevated = GlassCardElevated,
        glassBorder = GlassBorder,
        goldAccent = RoyalGold,
        goldDeep = RoyalGoldDeep,
        purpleStart = ElectricPurpleStart,
        purpleEnd = ElectricPurpleEnd,
        neonRoute = NeonCyan,
        territoryOwn = TerritoryPurple,
        territoryRival = TerritoryRed,
        territoryAlly = TerritoryBlue,
        territoryNeutral = TerritoryGreen,
        territoryBonus = TerritoryGold,
        isDark = true
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = ElectricPurpleStart,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D1659),
    onPrimaryContainer = Color(0xFFEBD9FF),
    secondary = RoyalGold,
    onSecondary = Color(0xFF1A1100),
    secondaryContainer = Color(0xFF3A2B0A),
    onSecondaryContainer = RoyalGold,
    tertiary = NeonCyan,
    onTertiary = Color(0xFF002030),
    background = MidnightNavy,
    onBackground = TextPrimaryDark,
    surface = DeepSlateNavy,
    onSurface = TextPrimaryDark,
    surfaceVariant = Color(0xFF172742),
    onSurfaceVariant = TextSecondaryDark,
    outline = GlassBorder,
    error = DangerCrimson,
    onError = Color.White
)

private val LightColorScheme = lightColorScheme(
    primary = RoyalPurpleLight,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF2E1065),
    secondary = RoyalGoldLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF3C7),
    onSecondaryContainer = Color(0xFF78350F),
    tertiary = Color(0xFF0284C7),
    onTertiary = Color.White,
    background = ParchmentLight,
    onBackground = TextPrimaryLight,
    surface = SurfaceLightCard,
    onSurface = TextPrimaryLight,
    surfaceVariant = SurfaceLightVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun StepKingdomTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) {
        StepKingdomExtendedColors(
            glassSurface = GlassCardSurface,
            glassElevated = GlassCardElevated,
            glassBorder = GlassBorder,
            goldAccent = RoyalGold,
            goldDeep = RoyalGoldDeep,
            purpleStart = ElectricPurpleStart,
            purpleEnd = ElectricPurpleEnd,
            neonRoute = NeonCyan,
            territoryOwn = TerritoryPurple,
            territoryRival = TerritoryRed,
            territoryAlly = TerritoryBlue,
            territoryNeutral = TerritoryGreen,
            territoryBonus = TerritoryGold,
            isDark = true
        )
    } else {
        StepKingdomExtendedColors(
            glassSurface = Color(0xF2FFFFFF),
            glassElevated = Color(0xFFF8FAFC),
            glassBorder = Color(0x4064748B),
            goldAccent = Color(0xFFD97706),
            goldDeep = Color(0xFFB45309),
            purpleStart = Color(0xFF6D28D9),
            purpleEnd = Color(0xFF9333EA),
            neonRoute = Color(0xFF0284C7),
            territoryOwn = TerritoryPurple,
            territoryRival = TerritoryRed,
            territoryAlly = TerritoryBlue,
            territoryNeutral = TerritoryGreen,
            territoryBonus = Color(0xFFD97706),
            isDark = false
        )
    }

    CompositionLocalProvider(LocalStepKingdomColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = AppShapes,
            content = content
        )
    }
}
