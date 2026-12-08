package dev.airinsights

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.metadata.DataOrigin
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

internal val sleepPermission = HealthPermission.getReadPermission(SleepSessionRecord::class)
internal val exercisePermission = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
internal val heartPermission = HealthPermission.getReadPermission(HeartRateRecord::class)
internal val permissions = setOf(sleepPermission, exercisePermission, heartPermission)
private val googleHealth = setOf(DataOrigin("com.fitbit.FitbitMobile"), DataOrigin("com.google.android.apps.fitness"))

internal data class Snapshot(
    val granted: Set<String> = emptySet(),
    val sleep: SleepSessionRecord? = null,
    val exercise: ExerciseSessionRecord? = null,
    val heart: List<HeartRateRecord.Sample> = emptyList(),
)

internal suspend fun HealthConnectClient.snapshot(): Snapshot {
    val granted = permissionController.getGrantedPermissions()
    val now = Instant.now()
    val recent = now.minus(29, ChronoUnit.DAYS)
    val sleep = if (sleepPermission in granted) {
        val sessions = records<SleepSessionRecord>(recent, now).filter { it.endTime <= now }
        val latest = sessions.maxOfOrNull { it.endTime }
        if (latest == null) null else sessions
            .filter { it.endTime >= latest.minus(18, ChronoUnit.HOURS) }
            .maxByOrNull { Duration.between(it.startTime, it.endTime) }
    } else null
    val exercise = if (exercisePermission in granted) {
        records<ExerciseSessionRecord>(recent, now)
            .filter { it.endTime <= now }
            .maxByOrNull { it.endTime }
    } else null
    val heart = if (exercise != null && heartPermission in granted) {
        records<HeartRateRecord>(maxOf(recent, exercise.startTime.minus(1, ChronoUnit.DAYS)), exercise.endTime.plusSeconds(1))
            .flatMap { it.samples }
            .filter { it.time >= exercise.startTime && it.time <= exercise.endTime }
            .groupBy { it.time }
            .toSortedMap()
            .values.map { samples -> samples.first() }
    } else emptyList()
    return Snapshot(granted, sleep, exercise, heart)
}

private suspend inline fun <reified T : Record> HealthConnectClient.records(
    start: Instant,
    end: Instant,
): List<T> = buildList {
    var token: String? = null
    do {
        val page = readRecords(
            ReadRecordsRequest(
                recordType = T::class,
                timeRangeFilter = TimeRangeFilter.between(start, end),
                dataOriginFilter = googleHealth,
                pageToken = token,
            )
        )
        addAll(page.records)
        token = page.pageToken
    } while (token != null)
}
