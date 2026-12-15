package dev.airinsights

import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScoresTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val light = SleepSessionRecord.STAGE_TYPE_LIGHT
    private val deep = SleepSessionRecord.STAGE_TYPE_DEEP
    private val awake = SleepSessionRecord.STAGE_TYPE_AWAKE

    private fun record(vararg parts: Pair<Int?, Int>): SleepSessionRecord {
        val start = Instant.parse("2026-12-15T00:00:00Z")
        var cursor = start
        val stages = parts.mapNotNull { (stage, seconds) ->
            val from = cursor
            cursor = cursor.plusSeconds(seconds.toLong())
            stage?.let { SleepSessionRecord.Stage(from, cursor, it) }
        }
        return SleepSessionRecord(start, null, cursor, null, Metadata.manualEntry(), stages = stages)
    }

    @Test fun fragmentedSleepScoresLowerForEqualDurationAndEfficiency() {
        val solid = record(light to 3600, awake to 1200).summary()
        val broken = record(*List(11) { if (it % 2 == 0) light to 600 else awake to 240 }.toTypedArray()).summary()
        assertEquals(solid.asleep, broken.asleep)
        assertEquals(5, broken.interruptions)
        assertEquals(SleepComponents(1.0, 0.75, 1.0), solid.components(60))
        assertEquals(SleepComponents(1.0, 0.75, 0.5), broken.components(60))
        assertEquals(94, solid.components(60)?.score)
        assertEquals(86, broken.components(60)?.score)
        assertEquals(47, solid.components(120)?.score)
        assertEquals(94, solid.components(30)?.score)
    }

    @Test fun stageChangesPreserveContinuityButGapsDoNotCountAsAwake() {
        val staged = record(light to 600, deep to 600).summary()
        assertEquals(100, staged.components(20)?.score)
        val gap = record(light to 570, null to 60, deep to 570).summary()
        assertEquals(SleepComponents(1.0, 1.0, 0.475), gap.components(19))
        assertEquals(0, gap.interruptions)
        assertNull(record(light to 570, null to 61, deep to 570).summary().components(19))
        assertNull(record(awake to 600).summary().components(30))
        assertNull(record(null to 3600).summary().components(60))
        assertNull(staged.components(0))
    }

    @Test fun scoresRoundOnceAndUseUnroundedSleepTime() {
        val night = record(light to 1830).summary()
        assertEquals(51, night.components(60)?.score)
    }

    @Test fun dailyScoresAndWidgetUseTheSameInputs() {
        val previous = (1L..5L).associate { today.minusDays(it) to 60.0 }
        val source = Snapshot(nights = mapOf(today to record(light to 3600, awake to 1200)),
            resting = previous + (today to 60.0), hrv = previous + (today to 60.0),
            heartMinutes = mapOf(today to List(12) { 90 }))
        val day = source.days(today, 60).getValue(today)
        assertEquals(94, day.sleepScore)
        assertEquals(74, day.recovery)
        assertFalse(day.limitedRecovery)
        assertTrue(day.load.sparse)
        assertFalse(loadFor(List(720) { 90 }, 60.0).sparse)
        assertEquals("/100", Metric.SLEEP.unit)
        val widget = WidgetReading.from(day, Scene.TIDE, Instant.EPOCH, Energy.LOW)
        assertEquals(94, widget.sleep)
        assertEquals(74, widget.recovery)
        assertEquals(64, widget.readiness)
        val limited = source.copy(hrv = emptyMap()).days(today,60).getValue(today)
        assertTrue(limited.limitedRecovery)
        assertEquals(80, limited.recovery)
        val missing = source.copy(nights = emptyMap()).days(today,60).getValue(today)
        assertNull(missing.recovery)
        assertNull(WidgetReading.from(missing, Scene.TIDE, Instant.EPOCH, Energy.LOW).readiness)
    }

    @Test fun medianResistsOutliersAndIgnoresInvalidReadings() {
        val previous = listOf(59.0,60.0,58.0,61.0,155.0,0.0,Double.NaN).mapIndexed { i, value ->
            today.minusDays(i + 1L) to value
        }.toMap()
        assertEquals(Signal(null,60.0), signal(previous + (today to -1.0), today))
        assertEquals(60.5, signal(previous + (today.minusDays(8) to 62.0), today).baseline)
        assertNull(signal(previous - today.minusDays(1), today).baseline)
        assertNull(loadFor(List(10) { 90 }, Double.NaN).score)
        assertNull(loadFor(List(9) { 90 } + 0, 60.0).score)
    }
}
