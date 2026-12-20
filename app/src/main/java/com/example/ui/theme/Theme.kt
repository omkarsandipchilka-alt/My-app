package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.example.domain.ThemeMode

private val DarkColorScheme = darkColorScheme(
    primary = TealPrimary,
    onPrimary = OnTealPrimary,
    primaryContainer = TealContainer,
    onPrimaryContainer = OnTealContainer,
    secondary = SkySecondary,
    onSecondary = OnSkySecondary,
    secondaryContainer = SkyContainer,
    onSecondaryContainer = OnSkyContainer,
    tertiary = AmberTertiary,
    onTertiary = OnAmberTertiary,
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    background = ObsidianBackground,
    onBackground = TextPrimaryDark,
    surface = SlateSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    surfaceContainerLowest = ObsidianSurfaceLowest,
    surfaceContainerLow = SlateSurface,
    surfaceContainer = SlateSurfaceVariant,
    surfaceContainerHigh = GraphiteSurfaceHigh,
    surfaceContainerHighest = GraphiteSurfaceHighest,
    outline = HairlineOutline,
    outlineVariant = HairlineOutlineVariant,
    error = ErrorCoral,
    onError = OnErrorCoral,
    errorContainer = ErrorCoralContainer,
    onErrorContainer = OnErrorCoralContainer
)

private val LightColorScheme = lightColorScheme(
    primary = DeepTealPrimary,
    onPrimary = OnDeepTeal,
    primaryContainer = LightTealContainer,
    onPrimaryContainer = OnLightTealContainer,
    secondary = DeepSkySecondary,
    onSecondary = OnDeepSky,
    secondaryContainer = LightSkyContainer,
    onSecondaryContainer = OnLightSkyContainer,
    tertiary = DeepAmberTertiary,
    onTertiary = OnDeepAmber,
    tertiaryContainer = LightAmberContainer,
    onTertiaryContainer = OnLightAmberContainer,
    background = CeramicBackground,
    onBackground = TextPrimaryLight,
    surface = CeramicSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = CeramicSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    surfaceContainerLowest = CeramicSurface,
    surfaceContainerLow = CeramicBackground,
    surfaceContainer = CeramicSurfaceHigh,
    surfaceContainerHigh = CeramicSurfaceVariant,
    surfaceContainerHighest = CeramicSurfaceHighest,
    outline = CeramicOutline,
    outlineVariant = CeramicOutlineVariant,
    error = LightError,
    onError = OnLightError,
    errorContainer = LightErrorContainer,
    onErrorContainer = OnLightErrorContainer
)

val AkshuShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun AkshuTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val useDarkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDarkTheme) DarkColorScheme else LightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !useDarkTheme
                controller.isAppearanceLightNavigationBars = !useDarkTheme
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AkshuTypography,
        shapes = AkshuShapes,
        content = content
    )
}
