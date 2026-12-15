package dev.airinsights

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import java.time.LocalDate
import java.time.ZoneId
import java.time.Period
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import kotlinx.coroutines.CancellationException
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit

internal val sleepPermission = HealthPermission.getReadPermission(SleepSessionRecord::class)
internal val exercisePermission = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
internal val heartPermission = HealthPermission.getReadPermission(HeartRateRecord::class)
internal val hrvPermission = HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class)
internal val restingPermission = HealthPermission.getReadPermission(RestingHeartRateRecord::class)
internal val stepsPermission = HealthPermission.getReadPermission(StepsRecord::class)
internal val respiratoryPermission = HealthPermission.getReadPermission(RespiratoryRateRecord::class)
internal val corePermissions = linkedMapOf(stepsPermission to "Steps", respiratoryPermission to "Breathing",
    sleepPermission to "Sleep", exercisePermission to "Exercise", heartPermission to "Heart rate",
    hrvPermission to "HRV", restingPermission to "Resting pulse")

internal enum class Extra(val title: String, val unit: String, val permission: String) {
    OXYGEN("Oxygen saturation","%",HealthPermission.getReadPermission(OxygenSaturationRecord::class)),
    VO2("VO₂ max","mL/kg/min",HealthPermission.getReadPermission(Vo2MaxRecord::class)),
    TEMP("Body temperature","°C",HealthPermission.getReadPermission(BodyTemperatureRecord::class)),
    LEAN("Lean mass","kg",HealthPermission.getReadPermission(LeanBodyMassRecord::class)),
    BP("Blood pressure","mmHg",HealthPermission.getReadPermission(BloodPressureRecord::class)),
    DISTANCE("Distance","km",HealthPermission.getReadPermission(DistanceRecord::class))
}
internal val permissions = corePermissions.keys + Extra.entries.map { it.permission }
internal data class Observation(val time: Instant, val value: Double, val second: Double? = null)
internal data class PulseMinute(val epochMinute: Long, val bpm: Int)
internal fun Instant.day(): LocalDate = atZone(ZoneId.systemDefault()).toLocalDate()

internal data class Snapshot(
    val granted: Set<String> = emptySet(),
    val nights: Map<LocalDate, SleepSessionRecord> = emptyMap(),
    val workouts: List<ExerciseSessionRecord> = emptyList(),
    val resting: Map<LocalDate, Double> = emptyMap(),
    val hrv: Map<LocalDate, Double> = emptyMap(),
    val missing: List<String> = emptyList(),
    val breathing: Map<LocalDate, Double> = emptyMap(),
    val steps: Map<LocalDate, Long> = emptyMap(),
    val heartMinutes: Map<LocalDate, List<Int>> = emptyMap(),
    val timeline: List<PulseMinute> = emptyList(),
    val extra: Map<Extra, List<Observation>> = emptyMap(),
    val workoutMeters: Map<String, Double> = emptyMap(),
    val exerciseHeart: Map<String, List<HeartRateRecord.Sample>> = emptyMap(),
    val readAt: Instant? = null,
)

internal suspend fun HealthConnectClient.snapshot(widgetOnly: Boolean = false): Snapshot {
    val granted = permissionController.getGrantedPermissions()
    val now = Instant.now()
    val recent = now.minus(29, ChronoUnit.DAYS)
    val missing = mutableListOf<String>()
    suspend fun <T> read(permission: String, name: String, load: suspend () -> List<T>): List<T> {
        if (permission !in granted || (widgetOnly && permission !in setOf(sleepPermission,restingPermission,hrvPermission))) return emptyList()
        return try {
            load()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            missing.add(name)
            emptyList()
        }
    }
    val nights = read(sleepPermission, "sleep") { records<SleepSessionRecord>(recent, now) }
        .filter { it.endTime <= now }
        .groupBy { it.endTime.day() }
        .mapValues { (_, sessions) -> sessions.maxBy { Duration.between(it.startTime, it.endTime) } }
    val sessions = read(exercisePermission, "exercise") { records<ExerciseSessionRecord>(recent, now) }
        .filter { it.endTime <= now }
    val exerciseHeart = mutableMapOf<String, MutableList<HeartRateRecord.Sample>>()
    val heartMinutes = sortedMapOf<Long, SourceMean>()
    if (heartPermission in granted) {
        try {
            var token: String? = null
            do {
                val page = readRecords(ReadRecordsRequest(HeartRateRecord::class,
                    timeRangeFilter = TimeRangeFilter.between(recent, now),
                    pageToken = token))
                for (record in page.records) {
                    val origin = record.metadata.dataOrigin
                    val overlapping = sessions.filter { event ->
                        event.metadata.dataOrigin == origin && event.endTime >= record.startTime &&
                            event.startTime <= record.endTime
                    }
                    for (sample in record.samples) {
                        if (sample.time > now || sample.beatsPerMinute <= 0) continue
                        heartMinutes.getOrPut(sample.time.epochSecond / 60) { SourceMean() }
                            .add(origin.packageName, sample.beatsPerMinute.toDouble())
                        for (event in overlapping) {
                            if (sample.time >= event.startTime && sample.time < event.endTime) {
                                exerciseHeart.getOrPut(event.metadata.id) { mutableListOf() }.add(sample)
                            }
                        }
                    }
                }
                token = page.pageToken
            } while (token != null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            missing.add("heart rate")
            heartMinutes.clear()
            exerciseHeart.clear()
        }
    }
    val workouts = sessions.uniqueWorkouts { exerciseHeart[it.metadata.id]?.size ?: 0 }
    val steps = read(stepsPermission, "steps") {
        val date = now.day()
        aggregateGroupByPeriod(AggregateGroupByPeriodRequest(
            metrics = setOf(StepsRecord.COUNT_TOTAL),
            timeRangeFilter = TimeRangeFilter.between(date.minusDays(27).atStartOfDay(), date.plusDays(1).atStartOfDay()),
            timeRangeSlicer = Period.ofDays(1),
        )).mapNotNull { bucket -> bucket.result[StepsRecord.COUNT_TOTAL]?.let { bucket.startTime.toLocalDate() to it } }
    }.toMap()
    val breathing = read(respiratoryPermission, "breathing rate") { records<RespiratoryRateRecord>(recent, now) }
        .dailyMean({ it.time }) { it.rate }
    val resting = read(restingPermission, "resting heart rate") { records<RestingHeartRateRecord>(recent, now) }
        .dailyMean({ it.time }) { it.beatsPerMinute.toDouble() }
    val hrv = read(hrvPermission, "HRV") { records<HeartRateVariabilityRmssdRecord>(recent, now) }
        .dailyMean({ it.time }) { it.heartRateVariabilityMillis }
    suspend fun observations(extra: Extra, load: suspend () -> List<Observation>) =
        read(extra.permission, extra.title, load).distinct().sortedBy { it.time }
    val extras = mapOf(
        Extra.OXYGEN to observations(Extra.OXYGEN) { records<OxygenSaturationRecord>(recent, now).map { Observation(it.time,it.percentage.value) } },
        Extra.VO2 to observations(Extra.VO2) { records<Vo2MaxRecord>(recent, now).map { Observation(it.time,it.vo2MillilitersPerMinuteKilogram) } },
        Extra.TEMP to observations(Extra.TEMP) { records<BodyTemperatureRecord>(recent, now).map { Observation(it.time,it.temperature.inCelsius) } },
        Extra.LEAN to observations(Extra.LEAN) { records<LeanBodyMassRecord>(recent, now).map { Observation(it.time,it.mass.inKilograms) } },
        Extra.BP to observations(Extra.BP) { records<BloodPressureRecord>(recent, now).map {
            Observation(it.time,it.systolic.inMillimetersOfMercury,it.diastolic.inMillimetersOfMercury)
        } }
    )
    val distances = read(Extra.DISTANCE.permission, "distance") { records<DistanceRecord>(recent, now) }
    val workoutMeters = workouts.mapNotNull { workout ->
        val segments = distances.filter { it.startTime >= workout.startTime && it.endTime <= workout.endTime &&
            it.metadata.dataOrigin == workout.metadata.dataOrigin }.sortedBy { it.startTime }
        if (segments.isEmpty() || segments.zipWithNext().any { (a,b) -> a.endTime > b.startTime }) null
        else workout.metadata.id to segments.sumOf { it.distance.inMeters }
    }.toMap()
    return Snapshot(granted, nights, workouts, resting, hrv, missing, breathing, steps,
        heartMinutes.entries.groupBy({ Instant.ofEpochSecond(it.key * 60).day() }, { it.value.average.toInt() }),
        heartMinutes.map { PulseMinute(it.key,it.value.average.toInt()) }, extras, workoutMeters,
        exerciseHeart.mapValues { (_, points) -> points.distinctBy { it.time }.sortedBy { it.time } }, readAt = now)
}

// Keep one writer per time bucket without retaining every heart sample in memory.
internal class SourceMean {
    private class Accumulator(var total: Double = 0.0, var count: Int = 0)
    private val writers = mutableMapOf<String, Accumulator>()

    fun add(source: String, value: Double) {
        val bucket = writers.getOrPut(source) { Accumulator() }
        bucket.total += value
        bucket.count++
    }

    val average: Double get() {
        val winner = writers.maxWith(compareBy<Map.Entry<String, Accumulator>> { it.value.count }
            .thenByDescending { it.key }).value
        return winner.total / winner.count
    }
}

private fun <T : Record> List<T>.dailyMean(time: (T) -> Instant, value: (T) -> Double): Map<LocalDate, Double> {
    val days = mutableMapOf<LocalDate, SourceMean>()
    for (record in distinctBy { it.metadata.dataOrigin to time(it) }) {
        days.getOrPut(time(record).day()) { SourceMean() }.add(record.metadata.dataOrigin.packageName, value(record))
    }
    return days.mapValues { it.value.average }
}

// Near-identical imports from two apps often differ by a few seconds. Prefer the one
// with more source-matched pulse samples. Preserve partial overlaps as separate activities.
internal fun List<ExerciseSessionRecord>.uniqueWorkouts(
    sampleCount: (ExerciseSessionRecord) -> Int,
): List<ExerciseSessionRecord> {
    val retained = mutableListOf<ExerciseSessionRecord>()
    val ranked = sortedWith(compareByDescending<ExerciseSessionRecord> { sampleCount(it) }
        .thenByDescending { Duration.between(it.startTime, it.endTime) }.thenBy { it.metadata.id })
    for (event in ranked) {
        if (retained.none { prior -> duplicateSession(prior, event, prior.metadata.dataOrigin == event.metadata.dataOrigin) }) {
            retained.add(event)
        }
    }
    return retained.sortedByDescending { it.endTime }
}

internal fun duplicateSession(a: ExerciseSessionRecord, b: ExerciseSessionRecord, sameWriter: Boolean): Boolean {
    if (a.startTime == b.startTime && a.endTime == b.endTime) return true
    if (sameWriter) return false
    val overlap = Duration.between(maxOf(a.startTime,b.startTime), minOf(a.endTime,b.endTime))
    if (overlap.isNegative || overlap.isZero) return false
    val longer = maxOf(Duration.between(a.startTime,a.endTime), Duration.between(b.startTime,b.endTime))
    return overlap.multipliedBy(10) >= longer.multipliedBy(9)
}

// Count an overlapping interval only once in workout totals.
internal fun List<ExerciseSessionRecord>.workoutSeconds(): Long {
    var end = Instant.MIN
    var total = Duration.ZERO
    for (event in sortedBy { it.startTime }) {
        if (event.endTime <= end) continue
        total = total.plus(Duration.between(maxOf(end,event.startTime),event.endTime))
        end = event.endTime
    }
    return total.seconds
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
                pageToken = token,
            )
        )
        addAll(page.records)
        token = page.pageToken
    } while (token != null)
}
