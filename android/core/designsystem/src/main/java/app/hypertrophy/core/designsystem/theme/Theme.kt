package app.hypertrophy.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.hypertrophy.core.designsystem.theme.PhoenixTypography

@Composable
fun PhoenixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val phoenix = if (darkTheme) DarkPhoenixColors else LightPhoenixColors

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = phoenix.crimsonPrimary,
            onPrimary = phoenix.onCrimson,
            primaryContainer = phoenix.elevated,
            onPrimaryContainer = phoenix.textPrimary,
            secondary = phoenix.emberOrange,
            onSecondary = phoenix.onGold,
            secondaryContainer = phoenix.elevated,
            onSecondaryContainer = phoenix.textGold,
            tertiary = phoenix.solarGold,
            onTertiary = phoenix.onGold,
            tertiaryContainer = phoenix.elevated,
            onTertiaryContainer = phoenix.textGold,
            background = phoenix.canvas,
            onBackground = phoenix.textPrimary,
            surface = phoenix.surface,
            onSurface = phoenix.textPrimary,
            surfaceVariant = phoenix.elevated,
            onSurfaceVariant = phoenix.textSecondary,
            surfaceContainerLowest = phoenix.canvas,
            surfaceContainerLow = phoenix.surface,
            surfaceContainer = phoenix.surface,
            surfaceContainerHigh = phoenix.elevated,
            surfaceContainerHighest = phoenix.elevated,
            surfaceBright = phoenix.elevated,
            surfaceDim = phoenix.canvas,
            outline = phoenix.textSecondary,
            outlineVariant = phoenix.elevated,
            error = phoenix.formErrorCrimson,
            onError = phoenix.onCrimson,
            errorContainer = phoenix.crimsonPrimary,
            onErrorContainer = phoenix.onCrimson,
            inverseSurface = phoenix.textPrimary,
            inverseOnSurface = phoenix.canvas,
            scrim = phoenix.overlayShadow,
        )
    } else {
        lightColorScheme(
            primary = phoenix.crimsonPrimary,
            onPrimary = phoenix.onCrimson,
            primaryContainer = phoenix.surface,
            onPrimaryContainer = phoenix.textPrimary,
            secondary = phoenix.emberOrange,
            onSecondary = phoenix.onGold,
            secondaryContainer = phoenix.elevated,
            onSecondaryContainer = phoenix.textGold,
            tertiary = phoenix.solarGold,
            onTertiary = phoenix.onGold,
            tertiaryContainer = phoenix.elevated,
            onTertiaryContainer = phoenix.textGold,
            background = phoenix.canvas,
            onBackground = phoenix.textPrimary,
            surface = phoenix.surface,
            onSurface = phoenix.textPrimary,
            surfaceVariant = phoenix.elevated,
            onSurfaceVariant = phoenix.textSecondary,
            surfaceContainerLowest = phoenix.canvas,
            surfaceContainerLow = phoenix.surface,
            surfaceContainer = phoenix.surface,
            surfaceContainerHigh = phoenix.elevated,
            surfaceContainerHighest = phoenix.elevated,
            surfaceBright = phoenix.elevated,
            surfaceDim = phoenix.canvas,
            outline = phoenix.textSecondary,
            outlineVariant = phoenix.elevated,
            error = phoenix.formErrorCrimson,
            onError = phoenix.onCrimson,
            errorContainer = phoenix.crimsonPrimary,
            onErrorContainer = phoenix.onCrimson,
            inverseSurface = phoenix.textPrimary,
            inverseOnSurface = phoenix.canvas,
            scrim = phoenix.overlayShadow,
        )
    }

    CompositionLocalProvider(
        LocalPhoenixColors provides phoenix,
        LocalPhoenixTypography provides PhoenixTypography,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PhoenixTypography,
            content = content,
        )
    }
}

@Composable
fun HypertrophyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) = PhoenixTheme(darkTheme = darkTheme, content = content)
