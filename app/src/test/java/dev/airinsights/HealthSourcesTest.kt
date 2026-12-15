package dev.airinsights

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HealthSourcesTest {
    @Test fun densestWriterWinsRegardlessOfArrivalOrder() {
        val samples = listOf("app.z" to 61.0, "app.a" to 130.0, "app.z" to 65.0)
        for (order in listOf(samples,samples.reversed())) {
            val bucket = SourceMean()
            order.forEach { (app, bpm) -> bucket.add(app,bpm) }
            assertEquals(63.0, bucket.average, 0.0)
            bucket.add("app.a",132.0)
            assertEquals(131.0, bucket.average, 0.0)
        }
    }

    private fun event(start: Long, end: Long) = ExerciseSessionRecord(
        startTime = Instant.ofEpochSecond(start), startZoneOffset = null,
        endTime = Instant.ofEpochSecond(end), endZoneOffset = null,
        exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, metadata = Metadata.manualEntry()
    )

    @Test fun copiesFromDifferentWritersMayHaveDifferentStartTimes() {
        val original = event(0,1000)
        assertTrue(duplicateSession(original,event(100,1100),sameWriter = false))
        assertFalse(duplicateSession(original,event(101,1101),sameWriter = false))
        assertFalse(duplicateSession(original,event(100,1100),sameWriter = true))
        assertFalse(duplicateSession(original,event(200,400),sameWriter = false))
        assertFalse(duplicateSession(original,event(1000,1400),sameWriter = false))
    }

    @Test fun copiesPreferPulseCoverageAndOverlappingDurationsCountOnce() {
        val first = event(0,1800)
        val duplicate = event(0,1800)
        val sessions = listOf(event(1200,2400),event(2700,3000),first,duplicate,event(300,600))
        val result = sessions.uniqueWorkouts { if (it === duplicate) 60 else 0 }
        assertEquals(4, result.size)
        assertTrue(result.any { it === duplicate })
        assertFalse(result.any { it === first })
        assertEquals(2700L,result.workoutSeconds())
        assertEquals(2700L,result.asReversed().workoutSeconds())
    }
}
