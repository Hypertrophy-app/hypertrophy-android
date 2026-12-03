package app.hypertrophy.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Phoenix colour tokens, matching the Figma brand system:
 * Obsidian canvas, Carbon surfaces, Ember for action, Heat for intensity and
 * alerts, Flare for highlights, Chalk for type.
 */
@Immutable
data class PhoenixColors(
    val canvas: Color,
    val surface: Color,
    val elevated: Color,
    /** Hairline around cards and panels. */
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Primary action and active state. */
    val ember: Color,
    /** Intensity, error, and overload. */
    val heat: Color,
    /** Peak state and highlights. */
    val flare: Color,
    /** Readable foreground on ember fills in both themes. */
    val onEmber: Color,
    /** Readable foreground on flare fills in both themes. */
    val onFlare: Color,
    /** Readable ember foreground on canvas and surfaces. */
    val textEmber: Color,
    /** Readable flare foreground on canvas and surfaces. */
    val textFlare: Color,
    /** Scrim behind skeleton strokes drawn over the camera preview. */
    val overlayShadow: Color,
    val isDark: Boolean,
)

/** Obsidian, the dark theme. Brand default. */
val DarkPhoenixColors = PhoenixColors(
    canvas = Color(0xFF080808),
    surface = Color(0xFF141414),
    elevated = Color(0xFF1D1D1D),
    border = Color(0xFF2A2927),
    textPrimary = Color(0xFFF5F2ED),
    textSecondary = Color(0xFF8C898C),
    ember = Color(0xFFFF6A2B),
    heat = Color(0xFFF04438),
    flare = Color(0xFFFFC247),
    onEmber = Color(0xFF080808),
    onFlare = Color(0xFF080808),
    textEmber = Color(0xFFFF6A2B),
    textFlare = Color(0xFFFFC247),
    overlayShadow = Color(0x8A000000),
    isDark = true,
)

/** Chalk, the light theme. */
val LightPhoenixColors = PhoenixColors(
    canvas = Color(0xFFF7F5F2),
    surface = Color(0xFFFFFFFF),
    elevated = Color(0xFFEFEBE4),
    border = Color(0xFFDED8CE),
    textPrimary = Color(0xFF0E0E10),
    textSecondary = Color(0xFF5C5A55),
    ember = Color(0xFFFF6A2B),
    heat = Color(0xFFC72E24),
    flare = Color(0xFFFFC247),
    onEmber = Color(0xFF080808),
    onFlare = Color(0xFF080808),
    textEmber = Color(0xFFA34200),
    textFlare = Color(0xFF8A5A00),
    overlayShadow = Color(0x8A000000),
    isDark = false,
)

val LocalPhoenixColors = staticCompositionLocalOf { DarkPhoenixColors }
