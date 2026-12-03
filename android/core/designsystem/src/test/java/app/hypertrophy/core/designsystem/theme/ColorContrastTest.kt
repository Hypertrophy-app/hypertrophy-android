package app.hypertrophy.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorContrastTest {
    @Test
    fun lightAccentTextIsReadableOnLightSurfaces() {
        val colors = LightPhoenixColors
        listOf(colors.canvas, colors.surface, colors.elevated).forEach { background ->
            assertTrue(contrast(colors.textEmber, background) >= 4.5f)
            assertTrue(contrast(colors.textFlare, background) >= 4.5f)
        }
    }

    @Test
    fun darkAccentTextIsReadableOnDarkSurfaces() {
        val colors = DarkPhoenixColors
        listOf(colors.canvas, colors.surface, colors.elevated).forEach { background ->
            assertTrue(contrast(colors.textEmber, background) >= 4.5f)
            assertTrue(contrast(colors.textFlare, background) >= 4.5f)
        }
    }

    private fun contrast(foreground: Color, background: Color): Float {
        val first = luminance(foreground)
        val second = luminance(background)
        return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
    }

    private fun luminance(color: Color): Float {
        val red = channel(color.red)
        val green = channel(color.green)
        val blue = channel(color.blue)
        return 0.2126f * red + 0.7152f * green + 0.0722f * blue
    }

    private fun channel(value: Float): Float = if (value <= 0.03928f) {
        value / 12.92f
    } else {
        Math.pow(((value + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    }
}
