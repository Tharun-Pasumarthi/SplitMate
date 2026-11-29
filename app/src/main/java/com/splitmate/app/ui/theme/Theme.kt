package com.splitmate.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.splitmate.app.domain.model.ThemePreference

// Stitch "Design Concept Collection" Tokens
val StitchPrimary = Color(0xFF006947)
val StitchPrimaryBright = Color(0xFF149E69)
val StitchPrimaryContainer = Color(0xFF00855B)
val StitchPrimaryFixed = Color(0xFF86F8C2)
val StitchOnPrimaryFixed = Color(0xFF002113)
val StitchOnPrimaryContainer = Color(0xFFF5FFF6)

val StitchSecondary = Color(0xFF855300)
val StitchSecondaryContainer = Color(0xFFFEA619)
val StitchSecondaryFixed = Color(0xFFFFDDB8)
val StitchOnSecondaryContainer = Color(0xFF684000)

val StitchTertiary = Color(0xFF6B38D4)
val StitchTertiaryContainer = Color(0xFF8455EF)
val StitchTertiaryFixed = Color(0xFFE9DDFF)

val StitchBackgroundLight = Color(0xFFFDF9F0)
val StitchSurfaceLowLight = Color(0xFFF7F3EA)
val StitchSurfaceContainerLight = Color(0xFFF1EEE5)
val StitchSurfaceHighLight = Color(0xFFECE8DF)
val StitchCardLowestLight = Color(0xFFFFFFFF)
val StitchWarmBorderLight = Color(0xFFF2ECE1)
val StitchOnSurfaceLight = Color(0xFF1C1C17)
val StitchOnSurfaceVariantLight = Color(0xFF3D4A42)
val StitchOutlineLight = Color(0xFF6D7A72)

val StitchPrimaryDark = Color(0xFF69DBA8)
val StitchOnPrimaryDark = Color(0xFF003824)
val StitchPrimaryContainerDark = Color(0xFF005236)
val StitchBackgroundDark = Color(0xFF101512)
val StitchSurfaceDark = Color(0xFF171E1A)
val StitchSurfaceVariantDark = Color(0xFF222B26)
val StitchOutlineDark = Color(0xFF3F4C44)

// Category & Donut Chart Accents from Stitch
val ChartPersonalColor = Color(0xFF6366F1)
val ChartSplitColor = Color(0xFFE879F9)
val ChartPaidForSomeoneColor = Color(0xFFF59E0B)
val ChartSettledColor = Color(0xFF149E69)

val StatusPaidColor = Color(0xFF006947)
val StatusPaidContainer = Color(0xFFDCFCE7)
val StatusPartialColor = Color(0xFFB45309)
val StatusPartialContainer = Color(0xFFFEF3C7)
val StatusPendingColor = Color(0xFFBA1A1A)
val StatusPendingContainer = Color(0xFFFFDAD6)

val AvatarPastels = listOf(
    Color(0xFFFFE3CA),
    Color(0xFFFFE4D6),
    Color(0xFFE8DCFF),
    Color(0xFFCFEEFF),
    Color(0xFFDCFCE7),
    Color(0xFFFCE3C8)
)

private val LightColorScheme = lightColorScheme(
    primary = StitchPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD8F7E7),
    onPrimaryContainer = StitchOnPrimaryFixed,
    secondary = StitchSecondary,
    onSecondary = Color.White,
    secondaryContainer = StitchSecondaryFixed,
    onSecondaryContainer = StitchOnSecondaryContainer,
    tertiary = StitchTertiary,
    onTertiary = Color.White,
    tertiaryContainer = StitchTertiaryFixed,
    onTertiaryContainer = Color(0xFF23005C),
    background = StitchBackgroundLight,
    onBackground = StitchOnSurfaceLight,
    surface = StitchCardLowestLight,
    onSurface = StitchOnSurfaceLight,
    surfaceVariant = StitchSurfaceContainerLight,
    onSurfaceVariant = StitchOnSurfaceVariantLight,
    outline = StitchOutlineLight,
    outlineVariant = StitchWarmBorderLight,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF93000A)
)

private val DarkColorScheme = darkColorScheme(
    primary = StitchPrimaryDark,
    onPrimary = StitchOnPrimaryDark,
    primaryContainer = StitchPrimaryContainerDark,
    onPrimaryContainer = StitchPrimaryFixed,
    secondary = Color(0xFFFFB95F),
    onSecondary = Color(0xFF472A00),
    secondaryContainer = Color(0xFF653E00),
    onSecondaryContainer = StitchSecondaryFixed,
    tertiary = Color(0xFFD0BCFF),
    onTertiary = Color(0xFF3A0092),
    tertiaryContainer = Color(0xFF5516BE),
    onTertiaryContainer = StitchTertiaryFixed,
    background = StitchBackgroundDark,
    onBackground = Color(0xFFE4EAE5),
    surface = StitchSurfaceDark,
    onSurface = Color(0xFFE4EAE5),
    surfaceVariant = StitchSurfaceVariantDark,
    onSurfaceVariant = Color(0xFFBCCAC0),
    outline = StitchOutlineDark,
    outlineVariant = Color(0xFF2B3730),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val SplitMateTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun SplitMateTheme(
    themePreference: ThemePreference = ThemePreference.SYSTEM,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    MaterialTheme(
        colorScheme = if (useDark) DarkColorScheme else LightColorScheme,
        typography = SplitMateTypography,
        content = content
    )
}
