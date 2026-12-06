package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class AnimationProfile(val label: String, val description: String) {
    FULL("Full", "Fluid ambient lighting, spring physics, and continuous refractive motion"),
    BALANCED("Balanced", "Smooth transitions with gentle ambient glow for everyday efficiency"),
    REDUCED_MOTION("Reduced Motion", "Minimal motion and instant transitions for visual comfort"),
    BATTERY_SAVER("Battery Saver", "Static glass surfaces with zero background animation")
}

val LocalAnimationProfile = staticCompositionLocalOf { AnimationProfile.BALANCED }

val LtPdfShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private val LiquidDarkColorScheme = darkColorScheme(
    primary = CyanGlow,
    onPrimary = GlassMidnightDeep,
    primaryContainer = Color(0xFF0C3A52),
    onPrimaryContainer = CyanSoft,
    secondary = ElectricBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF172E59),
    onSecondaryContainer = Color(0xFFBFDBFE),
    tertiary = VioletAccent,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2B1F54),
    onTertiaryContainer = VioletSoft,
    background = GlassMidnightDeep,
    onBackground = TextPrimaryDark,
    surface = GlassMidnightBase,
    onSurface = TextPrimaryDark,
    surfaceVariant = GlassMidnightElevated,
    onSurfaceVariant = TextSecondaryDark,
    outline = GlassBorderHighlight,
    outlineVariant = GlassBorderSubtle,
    error = RoseDanger,
    onError = Color.White
)

private val LiquidLightColorScheme = lightColorScheme(
    primary = FrostPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF075985),
    secondary = FrostSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = FrostTertiary,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF4C1D95),
    background = FrostBgBase,
    onBackground = TextPrimaryLight,
    surface = FrostSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = FrostSurfaceElevated,
    onSurfaceVariant = TextSecondaryLight,
    outline = Color(0xFF93C5FD),
    outlineVariant = Color(0xFFCBD5E1),
    error = RoseDanger,
    onError = Color.White
)

@Composable
fun LtPdfTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    animationProfile: AnimationProfile = AnimationProfile.BALANCED,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> LiquidDarkColorScheme
        else -> LiquidLightColorScheme
    }

    CompositionLocalProvider(LocalAnimationProfile provides animationProfile) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LtPdfTypography,
            shapes = LtPdfShapes,
            content = content
        )
    }
}
