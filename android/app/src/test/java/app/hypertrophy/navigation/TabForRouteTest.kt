package app.hypertrophy.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class TabForRouteTest {
    @Test
    fun mapsTopLevelAndChildRoutesToTabs() {
        assertEquals("today", tabForRoute(null))
        assertEquals("today", tabForRoute("today"))
        assertEquals("today", tabForRoute("coach?workoutId=123"))
        assertEquals("workouts", tabForRoute("builder"))
        assertEquals("squad", tabForRoute("squad"))
        assertEquals("squad", tabForRoute("join/ABC123"))
        assertEquals("squad", tabForRoute("gamification/squad-1"))
        assertEquals("you", tabForRoute("profile"))
        assertEquals("you", tabForRoute("progress"))
    }
}
