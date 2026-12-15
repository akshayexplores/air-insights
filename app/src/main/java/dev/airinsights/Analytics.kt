package dev.airinsights

import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.LocalDate
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

internal data class SleepComponents(val goal: Double, val efficiency: Double, val continuity: Double) {
    val score get() = (goal * (60 + 25 * efficiency + 15 * continuity)).roundToInt().coerceIn(0, 100)
}

internal data class Night(
    val session: Int, val asleep: Int?, val awake: Int, val interruptions: Int,
    private val asleepMillis: Long? = null, private val awakeMillis: Long = 0,
    private val weightedMillis: Double = 0.0,
) {
    fun components(goal: Int): SleepComponents? {
        if (goal <= 0 || asleepMillis == null || asleepMillis <= 0) return null
        return SleepComponents(
            goal = minOf(1.0, asleepMillis / (60_000.0 * goal)),
            efficiency = asleepMillis.toDouble() / (asleepMillis + awakeMillis),
            continuity = minOf(1.0, weightedMillis / asleepMillis)
        )
    }
}

internal fun SleepSessionRecord.summary(): Night {
    val span = Duration.between(startTime, endTime).toMillis()
    var asleep = 0L
    var awake = 0L
    var interruptions = 0
    var stretch = 0L
    var weighted = 0.0
    fun finishStretch() {
        weighted += stretch * minOf(1.0, stretch / 1_200_000.0)
        stretch = 0
    }
    // Use the same nonoverlapping intervals as the timeline. A stage change is still sleep.
    for (run in runs()) {
        when (run.band) {
            SleepBand.GAP -> finishStretch()
            SleepBand.AWAKE -> {
                if (stretch > 0) interruptions++
                finishStretch()
                awake += run.millis
            }
            else -> {
                asleep += run.millis
                stretch += run.millis
            }
        }
    }
    finishStretch()
    val knownSleep = asleep.takeIf { span > 0 && it > 0 && it + awake >= span * 0.95 }
    fun minutes(ms: Long) = (ms / 60_000).toInt()
    return Night(minutes(span), knownSleep?.let(::minutes), minutes(awake), interruptions, knownSleep, awake, weighted)
}

internal const val comparisonMinutes = 720

internal data class Load(val score: Double?, val counts: List<Int>, val samples: Int) {
    val elevated get() = counts.sum()
    val sparse get() = score != null && samples < comparisonMinutes
}

// One contribution per recorded minute. The widths are deliberately independent of sample frequency.
internal fun loadFor(minutes: Collection<Int>, resting: Double?): Load {
    val valid = minutes.filter { it > 0 }
    val counts = IntArray(4)
    if (resting == null || !resting.isFinite() || resting <= 0 || valid.size < 10) return Load(null, counts.toList(), valid.size)
    for (pulse in valid) {
        val rise = pulse - resting
        val band = when {
            rise < 25 -> continue
            rise < 45 -> 0
            rise < 65 -> 1
            rise < 85 -> 2
            else -> 3
        }
        counts[band]++
    }
    val dose = counts[0] * 0.2 + counts[1] * 0.6 + counts[2] * 1.5 + counts[3] * 3.0
    return Load(21 * (1 - exp(-dose / 110)), counts.toList(), valid.size)
}

internal data class Daily(
    val date: LocalDate, val night: Night?, val sleepScore: Int?, val recovery: Int?,
    val hrv: Signal, val resting: Signal, val respiratory: Signal,
    val load: Load, val steps: Long?, val exerciseMinutes: Int?,
    val overnight: Signal = Signal(null,null), val recoverySource: String? = null,
    val loadReference: String? = null,
) {
    val limitedRecovery get() = recovery != null &&
        (hrv.difference == null || (resting.difference == null && overnight.difference == null))
}

internal fun recoveryScore(hrv: Signal, pulse: Signal, sleepScore: Int?): Int? {
    val current = hrv.value ?: return null
    val usual = hrv.baseline ?: return null
    if (current <= 0 || usual <= 0 || sleepScore == null) return null
    val delta = pulse.difference ?: return null
    val hrvComponent = (65 + 100 * ln(current / usual)).coerceIn(0.0, 100.0)
    val pulseComponent = (65 - 4 * delta).coerceIn(0.0, 100.0)
    return (0.40 * hrvComponent + 0.30 * pulseComponent + 0.30 * sleepScore).roundToInt()
}

internal fun Snapshot.days(today: LocalDate, goal: Int): Map<LocalDate, Daily> {
    val sleepingPulse = nights.mapNotNull { (date,night) ->
        val values = pulseRange(night.startTime, night.endTime)
        val span = Duration.between(night.startTime,night.endTime).toMinutes()
        if (values.size >= 60 && values.size >= span * .60) date to values.map { it.bpm }.average() else null
    }.toMap()
    val exercise = workouts.groupBy { it.startTime.day() }
    return (0L..27L).associate { ago ->
        val date = today.minusDays(ago)
        val night = nights[date]?.summary()
        val sleepScore = night?.components(goal)?.score
        val variability = signal(hrv, date)
        val pulse = signal(resting, date)
        val minutes = exercise[date]?.workoutSeconds()?.div(60)?.toInt()
        val overnight = signal(sleepingPulse, date)
        val reference = pulse.baseline ?: pulse.value ?: overnight.baseline ?: overnight.value
        val label = when {
            pulse.baseline != null -> "usual resting pulse"
            pulse.value != null -> "daily resting pulse"
            overnight.baseline != null -> "usual overnight pulse"
            overnight.value != null -> "overnight pulse"
            else -> null
        }
        val (recovery, source) = readinessEstimate(variability, pulse, overnight, sleepScore)
        date to Daily(date, night, sleepScore, recovery,
            variability, pulse, signal(breathing, date),
            loadFor(heartMinutes[date].orEmpty(), reference), steps[date], minutes, overnight, source, label)
    }
}

internal data class Streak(val current: Int, val best: Int, val week: Int)

internal fun streak(history: Map<LocalDate, Completed>, through: LocalDate): Streak {
    val dates = history.filter { it.key <= through && it.value.complete }.keys.sorted()
    var run = 0
    var best = 0
    var previous: LocalDate? = null
    for (date in dates) {
        run = if (previous?.plusDays(1) == date) run + 1 else 1
        best = maxOf(best, run)
        previous = date
    }
    if (previous == null || previous < through.minusDays(1)) run = 0
    return Streak(run, best, dates.count { it >= through.minusDays(6) })
}

internal fun minutesLabel(minutes: Int): String =
    if (minutes < 60) "$minutes min" else "${minutes / 60}h ${minutes % 60}m"


internal fun Snapshot.pulseRange(start: java.time.Instant, end: java.time.Instant): List<PulseMinute> {
    fun index(minute: Long) = timeline.binarySearchBy(minute) { it.epochMinute }.let { if (it < 0) -it-1 else it }
    return timeline.subList(index((start.epochSecond+59)/60),index(end.epochSecond/60))
}

internal fun readinessEstimate(hrv: Signal, resting: Signal, overnight: Signal, sleep: Int?): Pair<Int?,String?> {
    if (sleep == null) return null to null
    val pulse = if (resting.difference != null) resting else overnight
    val name = if (resting.difference != null) "resting pulse" else "overnight pulse"
    recoveryScore(hrv,pulse,sleep)?.let { return it to "40% HRV · 30% $name · 30% sleep score" }
    val change = pulse.difference
    if (change != null) {
        val component = (65 - 4*change).coerceIn(0.0,100.0)
        return ((component + sleep)/2).roundToInt() to "Limited estimate · 50% $name · 50% sleep score"
    }
    val current = hrv.value ?: return null to null
    val usual = hrv.baseline ?: return null to null
    if (current <= 0 || usual <= 0) return null to null
    val component = (65 + 100 * ln(current / usual)).coerceIn(0.0,100.0)
    return ((component+sleep)/2).roundToInt() to "Limited estimate · 50% HRV · 50% sleep score"
}
