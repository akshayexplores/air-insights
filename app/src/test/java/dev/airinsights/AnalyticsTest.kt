package dev.airinsights

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class AnalyticsTest {
    private val date = LocalDate.of(2026,12,15)
    private val steady = Signal(60.0,60.0)

    @Test fun readinessRequiresRecoveryAndOnlyUsesRecordedAdjustments() {
        assertNull(ReadinessBreakdown(null, 12.5, Energy.HIGH).score)
        assertEquals(79, ReadinessBreakdown(79, null, null).score)
        assertEquals(65, ReadinessBreakdown(79, 14.4, Energy.OK).score)
        assertEquals(55, ReadinessBreakdown(79, 14.4, Energy.LOW).score)
        assertEquals(0, ReadinessBreakdown(20, 17.9, Energy.LOW).score)
    }

    @Test fun recoveryNeedsAllThreeInputs() {
        assertEquals(76, recoveryScore(steady, steady, 100))
        assertNull(recoveryScore(steady, steady, null))
        assertNull(recoveryScore(Signal(50.0,null), steady, 100))
        assertTrue(recoveryScore(Signal(30.0,60.0), Signal(70.0,60.0), 65)!! < 40)
    }

    @Test fun strainUsesRecordedMinutesAndRequiresAReference() {
        assertNull(loadFor(List(9) { 155 }, 60.0).score)
        assertNull(loadFor(List(60) { 155 }, null).score)
        val load = loadFor(listOf(84,85,104,105,124,125,144,145,150,151),60.0)
        assertEquals(listOf(2,2,2,3),load.counts)
        assertEquals(9,load.elevated)
        assertTrue(loadFor(List(60) { 155 },60.0).score!! > loadFor(List(60) { 125 },60.0).score!!)
    }

    @Test fun sportsAndLegacyLogsRoundTrip() {
        for (sport in Sport.entries) for (level in Level.entries) for (light in listOf(true,false)) {
            val session = Session(level,light,sport=sport)
            assertEquals(20,session.minutes.size)
            assertTrue(session.circuit.all { it in sport.options })
            val partial = Completed(session, Effort.HARD, 17, 119)
            assertEquals(partial, Completed.decode(partial.encode()))
            assertFalse(partial.complete)
        }
        assertEquals(Sport.BODY,Completed.decode("BUILD|false|GOOD")!!.session.sport)
        assertNull(Completed.decode("corrupt"))
    }

    @Test fun skippedWorkDoesNotExtendStreak() {
        val entry = Completed(Session(Level.MODERATE,false), Effort.GOOD)
        val history = listOf(1L,2L,4L,5L,6L).associate { date.minusDays(it) to entry } +
            (date to entry.copy(finished=0b11111))
        assertEquals(Streak(2,3,5),streak(history,date))
        assertEquals(0,streak(history,date.plusDays(1)).current)
        assertEquals(3,streak(history+(date to entry),date).current)
    }

    @Test fun fitnessAgeUsesDayMediansAndRejectsMissingFutureAndStaleReadings() {
        val now = date.atTime(12,0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        fun reading(offset: Long, value: Double) = Observation(now.minusSeconds(offset * 86400),value)
        val few = listOf(reading(0,48.0),reading(0,36.0),reading(0,42.0),reading(1,45.0),
            reading(-1,42.0), reading(28,34.0),reading(4,0.0),reading(5,Double.NaN))
        assertEquals(FitnessWindow(2,null),fitnessWindow(few,date,now))
        assertEquals(FitnessWindow(3,42.0),fitnessWindow(few+reading(27,30.0),date,now))
    }

    @Test fun referenceBandsBoundOutliersAndTies() {
        assertEquals("30–39",Reference.MEN.band(42.0))
        assertEquals("40–49",Reference.WOMEN.band(26.7))
        assertEquals("30–39",Reference.MEN.band(45.2))
        assertEquals("Above 20s median",Reference.WOMEN.band(40.0))
        assertEquals("Below 70s median",Reference.MEN.band(20.0))
        assertEquals("70–79",Reference.WOMEN.band(18.3))
    }

    @Test fun sceneTracksSleepStrainRecoveryAndCheckIns() {
        val day = Snapshot().days(date,480).getValue(date).copy(recovery = 80, sleepScore = 90)
        assertEquals(Scene.RIDGE,focus(day,null,0,null,true).scene)
        assertEquals(Scene.TIDE,focus(day.copy(sleepScore=65),null,0,null,true).scene)
        assertEquals(Scene.CLOUDS,focus(day.copy(load=loadFor(List(90){160},60.0)),null,0,null,true).scene)
        assertEquals(Scene.FOREST,focus(day,Energy.LOW,1,null,true).scene)
    }
}
