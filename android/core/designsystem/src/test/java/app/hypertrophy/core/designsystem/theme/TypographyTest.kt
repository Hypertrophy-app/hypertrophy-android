package app.hypertrophy.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypographyTest {
    @Test
    fun allMaterialRolesUseBundledFonts() {
        with(PhoenixTypography) {
            listOf(
                displayLarge, displayMedium, headlineLarge, headlineMedium, headlineSmall,
                titleLarge, titleMedium, titleSmall, bodyLarge, bodyMedium, bodySmall,
                labelLarge, labelMedium, labelSmall,
            ).forEach { assertNotNull(it.fontFamily) }
        }
    }

    @Test
    fun numericStyleUsesTabularNumerals() {
        assertEquals("tnum", PhoenixMonoTextStyle.fontFeatureSettings)
        assertTrue(PhoenixMonoTextStyle.fontSize.value > 0f)
    }
}
