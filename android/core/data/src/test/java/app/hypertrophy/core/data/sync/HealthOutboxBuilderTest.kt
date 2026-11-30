package app.hypertrophy.core.data.sync

import app.hypertrophy.core.data.local.HealthSummaryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HealthOutboxBuilderTest {
    @Test
    fun repeatedImportsProduceOneDurableOutboxId() {
        val summary = summary(updatedAt = 1_000L)

        val first = HealthOutboxBuilder.summary(summary, createdAt = 1_000L)
        val second = HealthOutboxBuilder.summary(summary, createdAt = 9_000L)

        assertEquals(first.id, second.id)
        assertEquals(first.entityId, second.entityId)
    }

    @Test
    fun aNewRevisionProducesANewOutboxId() {
        val first = HealthOutboxBuilder.summary(summary(updatedAt = 1_000L), createdAt = 1_000L)
        val second = HealthOutboxBuilder.summary(summary(updatedAt = 2_000L), createdAt = 1_000L)

        assertNotEquals(first.id, second.id)
    }

    private fun summary(updatedAt: Long) = HealthSummaryEntity(
        userId = "user-1",
        dayEpoch = 20_000L,
        steps = 8_000L,
        distanceMeters = 5_400.0,
        activeCalories = 420.0,
        workoutMinutes = 45,
        updatedAt = updatedAt,
    )
}
