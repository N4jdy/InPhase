package at.mci.inphase.health

import at.mci.inphase.health.HealthConnectManager.Companion.HrSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class RestingHrEstimateTest {

    private val start = Instant.parse("2026-12-28T23:00:00Z")

    /** One sample every [stepMinutes] minutes with the given values in order. */
    private fun series(app: String, stepMinutes: Long, vararg bpm: Long) =
        bpm.mapIndexed { i, v -> HrSample(app, start.plusSeconds(i * stepMinutes * 60), v) }

    @Test
    fun lowestTenMinuteBlockIsUsed() {
        // 2-minute samples: blocks of five; the third block averages 50
        val samples = series("watch", 2,
            60, 62, 61, 60, 62,
            55, 54, 56, 55, 55,
            50, 50, 51, 49, 50,
            58, 58, 58, 58, 58)
        val result = HealthConnectManager.lowestBlockAverage(samples)
        assertEquals("watch", result!!.first)
        assertEquals(50.0, result.second, 0.01)
    }

    @Test
    fun tooFewBlocksGivesNoEstimate() {
        // Only two 10-minute blocks
        assertNull(HealthConnectManager.lowestBlockAverage(series("watch", 2, 50, 50, 50, 50, 50, 52, 52)))
    }

    @Test
    fun singleSpikeSamplesDoNotCount() {
        // Sparse samples (one per block) are not enough for an average
        assertNull(HealthConnectManager.lowestBlockAverage(series("watch", 10, 40, 41, 42, 43, 44)))
    }

    @Test
    fun appsAreNotMixed() {
        val a = series("a", 2, 52, 52, 52, 52, 52, 53, 53, 53, 53, 53, 54, 54, 54, 54, 54)
        val b = series("b", 2, 48, 48, 48)  // too short on its own
        val result = HealthConnectManager.lowestBlockAverage(a + b)
        assertEquals("a", result!!.first)
        assertEquals(52.0, result.second, 0.01)
    }
}
