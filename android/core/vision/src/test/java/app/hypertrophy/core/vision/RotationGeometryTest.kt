package app.hypertrophy.core.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationGeometryTest {
    @Test
    fun rotationDegreesNormalizeToOneTurn() {
        assertEquals(0, FrameRotationGeometry.normalize(0))
        assertEquals(90, FrameRotationGeometry.normalize(90))
        assertEquals(270, FrameRotationGeometry.normalize(-90))
        assertEquals(90, FrameRotationGeometry.normalize(450))
        assertEquals(180, FrameRotationGeometry.normalize(-540))
    }

    @Test
    fun quarterTurnsSwapDimensionsAndTranslateExactly() {
        assertEquals(
            RotationGeometry(640, 480, 0f, 0f, 0),
            FrameRotationGeometry.calculate(640, 480, 0),
        )
        assertEquals(
            RotationGeometry(480, 640, 480f, 0f, 90),
            FrameRotationGeometry.calculate(640, 480, 90),
        )
        assertEquals(
            RotationGeometry(640, 480, 640f, 480f, 180),
            FrameRotationGeometry.calculate(640, 480, 180),
        )
        assertEquals(
            RotationGeometry(480, 640, 0f, 640f, 270),
            FrameRotationGeometry.calculate(640, 480, 270),
        )
    }

    @Test
    fun negativeAndOverflowTurnsUseNormalizedGeometry() {
        assertEquals(
            FrameRotationGeometry.calculate(640, 480, 90),
            FrameRotationGeometry.calculate(640, 480, -270),
        )
        assertEquals(
            FrameRotationGeometry.calculate(640, 480, 180),
            FrameRotationGeometry.calculate(640, 480, 540),
        )
    }

    @Test
    fun arbitraryAngleUsesTransformedCornerBounds() {
        val geometry = FrameRotationGeometry.calculate(10, 20, 45)

        assertTrue(geometry.outputWidth >= 20)
        assertTrue(geometry.outputHeight >= 20)
        assertTrue(geometry.translateX > 0f)
        assertEquals(45, geometry.degrees)
    }

    @Test
    fun emptyFrameHasZeroSizedGeometry() {
        assertEquals(
            RotationGeometry(0, 0, 0f, 0f, 90),
            FrameRotationGeometry.calculate(0, 0, 90),
        )
    }
}
