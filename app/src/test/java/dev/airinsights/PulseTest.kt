package dev.airinsights

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PulseTest {
    private val blank = Signal(null,null)

    @Test fun rangeUsesOnlyCompleteMinutes() {
        val sample = Snapshot(timeline = (0L..9L).map { PulseMinute(it, 75) })
        val range = sample.pulseRange(Instant.ofEpochSecond(31),Instant.ofEpochSecond(224))
        assertEquals(listOf(1L,2L), range.map { it.epochMinute })
        assertEquals(listOf(75f,75f,null,null),pulseBuckets(range,Instant.ofEpochSecond(60),Instant.ofEpochSecond(300),4))
    }

    @Test fun missingMeasurementsGiveLabelledFallbacks() {
        val stable = Signal(55.0,55.0)
        val fallback = readinessEstimate(blank,blank,stable,95)
        assertEquals(80, fallback.first)
        assertTrue(fallback.second!!.contains("overnight"))
        assertTrue(readinessEstimate(stable,blank,blank,90).second!!.contains("HRV"))
        assertNull(readinessEstimate(blank,blank,blank,100).first)
        assertNull(readinessEstimate(stable,stable,stable,null).first)
    }

    @Test fun incompleteDaysAreExcludedFromWeekComparison() {
        val today = LocalDate.of(2026,12,15)
        val steps = (0L..14L).associate { today.minusDays(it) to if (it == 0L) 20L else if (it <= 7L) 7000L else 8000L }
        val days = Snapshot(steps = steps).days(today,480)
        assertEquals(-1000.0,compareWeeks(days,today) { it.steps?.toDouble() }.change!!,0.0001)
        assertNull(compareWeeks(days,today) { it.hrv.value }.change)
    }
}
