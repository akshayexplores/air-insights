package dev.airinsights

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PerformanceTest {
    private val today = LocalDate.of(2026, 1, 3)
    private val template = Snapshot().days(today, 480).getValue(today)

    private fun day(ago: Long, strain: Double?, recovery: Int?, minutes: Int = 800): Daily =
        template.copy(date = today.minusDays(ago), recovery = recovery,
            load = Load(strain, List(4) { 0 }, minutes))

    @Test fun pairsNextCalendarDayAndExcludesTodayAsExposure() {
        val exposures = (1L..6L).map { ago ->
            day(ago, ago * 2.0, if (ago < 3) 80 else 60)
        }
        val data = (exposures + day(0, 21.0, 80)).associateBy { it.date }
        val result = nextDayPattern(data, today)
        assertEquals(7.0, result.split!!, 0.0)
        assertEquals(listOf(80,80,80), result.lower)
        assertEquals(listOf(60,60,60), result.higher)
        assertEquals(-20.0, result.difference!!, 0.0)
    }

    @Test fun gapsNeverBindToLaterRecoveryAndPartialDaysAreExcluded() {
        val data = listOf(day(0,null,63), day(1, 8.0, null,719), day(2, 15.0,77),
            day(4, 9.0,55), day(5, 11.0,72,720), day(27, 1.0,70), day(28, 5.0,30))
        val result = nextDayPattern(data.associateBy { it.date }, today)
        assertEquals(listOf(55), result.lower)
        assertTrue(result.higher.isEmpty())
        assertNull(result.difference)
    }

    @Test fun identicalScoresAreNotSplitIntoFakeGroups() {
        val values = (0L..9L).map { day(it, 12.0, 75) }.associateBy { it.date }
        val result = nextDayPattern(values, today)
        assertEquals(9, result.lower.size)
        assertTrue(result.higher.isEmpty())
        assertNull(result.difference)
    }

    @Test fun personalRangeUsesEarlierWellObservedDaysWithSimilarRecovery() {
        val values = (1L..6L).map { day(it, it.toDouble(), 60) } +
            listOf(day(0, 18.0, 70), day(7, 10.0, 59), day(8, 11.0, 80, 719), day(-1, 15.0, 70))
        val days = values.associateBy { it.date }
        assertEquals(StrainRange(6, 2.0, 5.0), similarMornings(days, today))
        assertNull(similarMornings(days - today.minusDays(1), today))
    }

    @Test fun timerVolumeCountsOnlyEarnedWorkAndKeepsSportAndEffort() {
        val football = Completed(Session(Level.MODERATE,false,sport = Sport.BALL), Effort.HARD,
            finished = (1 shl 3) or (1 shl 19), duration = 100)
        val run = Completed(Session(Level.START,true,sport = Sport.RUN), Effort.GOOD)
        val records = mapOf(today to football, today.minusDays(6) to run, today.minusDays(7) to run,
            today.plusDays(1) to football)
        val volume = trainingVolume(records, today, 7)
        assertEquals(1, volume.full)
        assertEquals(1300, volume.seconds)
        assertEquals(35 + 45 + 5 * 45 + 15 * 30, volume.workSeconds)
        assertEquals(mapOf(Sport.RUN to 1200, Sport.BALL to 100), volume.bySport)
        assertEquals(mapOf(Effort.HARD to 1, Effort.GOOD to 1), volume.effort)
        assertEquals(0, trainingVolume(emptyMap(), today, 14).seconds)
    }
}
