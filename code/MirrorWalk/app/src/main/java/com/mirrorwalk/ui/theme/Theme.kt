package com.mirrorwalk.ui.theme

import android.os.Build
import android.view.Window
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsControllerCompat
import com.mirrorwalk.R

val NeonGreen = Color(0xFF39FF14)
val LightGreenText = Color(0xFF176B0E)
val PitchBlack = Color(0xFF000000)
val DarkSurface = Color(0xFF0A0A0A)
val DarkSurfaceRaised = Color(0xFF121212)
val LightBackground = Color(0xFFF7F8F5)
val LightSurface = Color.White
val LightMutedText = Color(0xFF3F4B3D)
val LocalMirrorWalkDarkTheme = staticCompositionLocalOf { false }

enum class ThemeMode(val displayName: String, val storedValue: String) {
    LIGHT("Light", "light"),
    DARK("Dark", "dark"),
    FOLLOW_SYSTEM("Follow system", "system");

    companion object {
        fun fromStoredValue(value: String?): ThemeMode = entries.firstOrNull { it.storedValue == value } ?: FOLLOW_SYSTEM
    }
}

val Manrope = FontFamily(
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold)
)

val SubtitleFont = FontFamily(
    Font(R.font.space_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.space_grotesk_bold, FontWeight.Bold)
)

val MirrorWalkBrandFont = SubtitleFont

private val LightColors = lightColorScheme(
    primary = NeonGreen,
    onPrimary = PitchBlack,
    primaryContainer = Color(0xFFDDF8D7),
    onPrimaryContainer = Color(0xFF133A0D),
    inversePrimary = LightGreenText,
    secondary = LightGreenText,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7FFE2),
    onSecondaryContainer = Color(0xFF15370F),
    tertiary = Color(0xFF4A7D16),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE7F4D5),
    onTertiaryContainer = Color(0xFF21380A),
    background = LightBackground,
    onBackground = Color(0xFF101510),
    surface = LightSurface,
    onSurface = Color(0xFF101510),
    surfaceVariant = Color(0xFFF0F3EE),
    onSurfaceVariant = LightMutedText,
    surfaceTint = LightGreenText,
    inverseSurface = Color(0xFF222820),
    inverseOnSurface = Color(0xFFF5F7F2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    outline = Color(0xFF707A6D),
    outlineVariant = Color(0xFFD6DED2),
    scrim = Color(0x99000000),
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE3E8E0),
    surfaceContainer = Color(0xFFF0F3EE),
    surfaceContainerHigh = Color(0xFFE9EEE7),
    surfaceContainerHighest = Color(0xFFE2E9DF),
    surfaceContainerLow = Color(0xFFF5F7F3),
    surfaceContainerLowest = Color.White
)

private val DarkColors = darkColorScheme(
    primary = NeonGreen,
    onPrimary = PitchBlack,
    primaryContainer = Color(0xFF183214),
    onPrimaryContainer = Color(0xFFD7FFD0),
    inversePrimary = LightGreenText,
    secondary = NeonGreen,
    onSecondary = PitchBlack,
    secondaryContainer = Color(0xFF1C3218),
    onSecondaryContainer = Color(0xFFD7FFD0),
    tertiary = Color(0xFFB8F2A5),
    onTertiary = Color(0xFF10200B),
    tertiaryContainer = Color(0xFF2E4825),
    onTertiaryContainer = Color(0xFFD9F7CE),
    background = PitchBlack,
    onBackground = Color(0xFFF5F5F5),
    surface = DarkSurface,
    onSurface = Color(0xFFF5F5F5),
    surfaceVariant = DarkSurfaceRaised,
    onSurfaceVariant = Color(0xFFC7CFC3),
    surfaceTint = NeonGreen,
    inverseSurface = Color(0xFFE2E8DE),
    inverseOnSurface = Color(0xFF171A15),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF7E8879),
    outlineVariant = Color(0xFF343A31),
    scrim = Color(0x99000000),
    surfaceBright = Color(0xFF282828),
    surfaceDim = PitchBlack,
    surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF171717),
    surfaceContainerHighest = Color(0xFF1F1F1F),
    surfaceContainerLow = Color(0xFF0D0D0D),
    surfaceContainerLowest = PitchBlack
)

private val MirrorShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

private val BaseTypography = androidx.compose.material3.Typography()
private fun TextStyle.inManrope(weight: FontWeight = FontWeight.SemiBold) = copy(fontFamily = Manrope, fontWeight = weight)
private fun TextStyle.inSpaceGrotesk() = copy(fontFamily = SubtitleFont, fontWeight = FontWeight.Bold)

private val MirrorTypography = androidx.compose.material3.Typography(
    displayLarge = BaseTypography.displayLarge.inSpaceGrotesk(),
    displayMedium = BaseTypography.displayMedium.inSpaceGrotesk(),
    displaySmall = BaseTypography.displaySmall.inSpaceGrotesk(),
    headlineLarge = BaseTypography.headlineLarge.inSpaceGrotesk(),
    headlineMedium = BaseTypography.headlineMedium.inSpaceGrotesk(),
    headlineSmall = BaseTypography.headlineSmall.inSpaceGrotesk(),
    titleLarge = BaseTypography.titleLarge.inManrope(FontWeight.Bold),
    titleMedium = BaseTypography.titleMedium.inManrope(FontWeight.Bold),
    titleSmall = BaseTypography.titleSmall.inManrope(FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge.inManrope(FontWeight.SemiBold),
    bodyMedium = BaseTypography.bodyMedium.inManrope(FontWeight.SemiBold),
    bodySmall = BaseTypography.bodySmall.inManrope(FontWeight.SemiBold),
    labelLarge = BaseTypography.labelLarge.inManrope(FontWeight.Bold),
    labelMedium = BaseTypography.labelMedium.inManrope(FontWeight.SemiBold),
    labelSmall = BaseTypography.labelSmall.inManrope(FontWeight.SemiBold)
)

@Composable
fun MirrorWalkTheme(
    mode: ThemeMode,
    systemDarkTheme: Boolean,
    window: Window? = null,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.FOLLOW_SYSTEM -> systemDarkTheme
    }
    val target = if (useDarkTheme) DarkColors else LightColors
    val animated = target.animatePaletteColors()

    SideEffect {
        window?.let { appWindow ->
            val systemBarColor = animated.background.toArgb()
            appWindow.statusBarColor = systemBarColor
            appWindow.navigationBarColor = systemBarColor
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) appWindow.navigationBarDividerColor = systemBarColor
            appWindow.decorView.setBackgroundColor(systemBarColor)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appWindow.isStatusBarContrastEnforced = false
                appWindow.isNavigationBarContrastEnforced = false
            }
            val lightSystemBars = animated.background.luminance() > 0.5f
            WindowInsetsControllerCompat(appWindow, appWindow.decorView).apply {
                isAppearanceLightStatusBars = lightSystemBars
                isAppearanceLightNavigationBars = lightSystemBars
            }
        }
    }

    CompositionLocalProvider(LocalMirrorWalkDarkTheme provides useDarkTheme) {
        MaterialTheme(colorScheme = animated, shapes = MirrorShapes, typography = MirrorTypography, content = content)
    }
}

@Composable
private fun ColorScheme.animatePaletteColors(): ColorScheme = copy(
    primary = animatedThemeColor(primary, "primary"),
    onPrimary = animatedThemeColor(onPrimary, "onPrimary"),
    primaryContainer = animatedThemeColor(primaryContainer, "primaryContainer"),
    onPrimaryContainer = animatedThemeColor(onPrimaryContainer, "onPrimaryContainer"),
    inversePrimary = animatedThemeColor(inversePrimary, "inversePrimary"),
    secondary = animatedThemeColor(secondary, "secondary"),
    onSecondary = animatedThemeColor(onSecondary, "onSecondary"),
    secondaryContainer = animatedThemeColor(secondaryContainer, "secondaryContainer"),
    onSecondaryContainer = animatedThemeColor(onSecondaryContainer, "onSecondaryContainer"),
    tertiary = animatedThemeColor(tertiary, "tertiary"),
    onTertiary = animatedThemeColor(onTertiary, "onTertiary"),
    tertiaryContainer = animatedThemeColor(tertiaryContainer, "tertiaryContainer"),
    onTertiaryContainer = animatedThemeColor(onTertiaryContainer, "onTertiaryContainer"),
    background = animatedThemeColor(background, "background"),
    onBackground = animatedThemeColor(onBackground, "onBackground"),
    surface = animatedThemeColor(surface, "surface"),
    onSurface = animatedThemeColor(onSurface, "onSurface"),
    surfaceVariant = animatedThemeColor(surfaceVariant, "surfaceVariant"),
    onSurfaceVariant = animatedThemeColor(onSurfaceVariant, "onSurfaceVariant"),
    surfaceTint = animatedThemeColor(surfaceTint, "surfaceTint"),
    inverseSurface = animatedThemeColor(inverseSurface, "inverseSurface"),
    inverseOnSurface = animatedThemeColor(inverseOnSurface, "inverseOnSurface"),
    error = animatedThemeColor(error, "error"),
    onError = animatedThemeColor(onError, "onError"),
    errorContainer = animatedThemeColor(errorContainer, "errorContainer"),
    onErrorContainer = animatedThemeColor(onErrorContainer, "onErrorContainer"),
    outline = animatedThemeColor(outline, "outline"),
    outlineVariant = animatedThemeColor(outlineVariant, "outlineVariant"),
    scrim = animatedThemeColor(scrim, "scrim"),
    surfaceBright = animatedThemeColor(surfaceBright, "surfaceBright"),
    surfaceDim = animatedThemeColor(surfaceDim, "surfaceDim"),
    surfaceContainer = animatedThemeColor(surfaceContainer, "surfaceContainer"),
    surfaceContainerHigh = animatedThemeColor(surfaceContainerHigh, "surfaceContainerHigh"),
    surfaceContainerHighest = animatedThemeColor(surfaceContainerHighest, "surfaceContainerHighest"),
    surfaceContainerLow = animatedThemeColor(surfaceContainerLow, "surfaceContainerLow"),
    surfaceContainerLowest = animatedThemeColor(surfaceContainerLowest, "surfaceContainerLowest")
)

@Composable
private fun animatedThemeColor(target: Color, label: String): Color =
    animateColorAsState(targetValue = target, animationSpec = tween(300), label = label).value
