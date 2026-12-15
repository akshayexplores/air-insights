package dev.airinsights

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class TrainingTest {
    private val start = LocalDate.of(2026, 12, 30)
    private val none = Signal(null, null)

    @Test fun calendarKeepsRestDaysAcrossMonthAndYear() {
        val days = (0L..27L).filter { strengthDay(start, start.plusDays(it)) }
        assertEquals(12, days.size)
        assertTrue(days.zipWithNext().all { (a, b) -> b - a >= 2 })
        assertFalse(strengthDay(start, start.minusDays(1)))
    }

    @Test fun allLevelsHaveTwentyMinutesAndRecoverableLogs() {
        Level.entries.forEach { level ->
            listOf(true, false).forEach { light ->
                val plan = Session(level, light)
                assertEquals(20, plan.minutes.size)
                assertEquals(plan.circuit, plan.minutes.subList(8, 13))
                assertTrue(plan.minutes.indices.all { plan.interval(it).second in 1..59 })
                val record = Completed(plan, Effort.GOOD)
                assertEquals(record, Completed.decode(record.encode()))
            }
        }
    }

    @Test fun onlyRecentMeasurementsEnterBaseline() {
        val readings = (1L..5L).associate { start.minusDays(it) to 450.0 } +
            mapOf(start.minusDays(15) to 90.0, start to 380.0)
        val sleep = signal(readings, start)
        assertEquals(Signal(380.0, 450.0), sleep)
        assertNull(signal(readings - start.minusDays(2), start).baseline)
        assertNotNull(suggestion(true, null, sleep, none, none))
        assertNull(suggestion(true, null, none, none, none))
        assertNotNull(suggestion(true, Energy.LOW, none, none, none))
        assertNotNull(suggestion(true, null, none, Signal(67.0, 60.0), Signal(30.0, 50.0)))
        assertNull(suggestion(true, null, none, Signal(67.0, 60.0), none))
    }
}
