package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal data class Trend(val recent: List<Double>, val previous: List<Double>) {
    val change get() = if (recent.size >= 4 && previous.size >= 4) recent.average() - previous.average() else null
}

internal fun compareWeeks(days: Map<LocalDate, Daily>, today: LocalDate, value: (Daily) -> Double?): Trend {
    fun week(start: Long) = (start..start+6).mapNotNull { days[today.minusDays(it)]?.let(value) }
    // Exclude the open day so a half day of activity cannot look like a drop in training.
    return Trend(week(1), week(8))
}

@Composable
internal fun VitalTrends(days: Map<LocalDate, Daily>, today: LocalDate) {
    Editorial("Week over week", help = Help("Weekly averages","Each row shows the average and number of recorded days in each of the last two weeks, excluding today. At least four days in each week unlock a change. Elevated minutes are at least 25 bpm over your reference pulse on days with 12 hours of coverage. These observations cannot measure aging."))
    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("●  Prior",color = muted,style = MaterialTheme.typography.labelLarge)
        Text("●  Latest",color = ice,style = MaterialTheme.typography.labelLarge)
    }
    val rows = listOf<Pair<String, (Daily)->Double?>>(
        "Minutes asleep" to { it.night?.asleep?.toDouble() },
        "Steps" to { it.steps?.toDouble() },
        "Resting pulse · bpm" to { it.resting.value },
        "Overnight pulse · bpm" to { it.overnight.value },
        "HRV · ms" to { it.hrv.value },
        "Elevated pulse · min" to { if (it.load.score != null && it.load.samples >= comparisonMinutes) it.load.elevated.toDouble() else null }
    )
    for ((name, read) in rows) {
        val summary = compareWeeks(days,today,read)
        val max = maxOf(summary.recent.average().takeIf { it.isFinite() } ?: 0.0,
            summary.previous.average().takeIf { it.isFinite() } ?: 0.0,1.0)
        HorizontalDivider(color = track)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f))
            Text(summary.change?.let { "%+.1f".format(it) } ?: "—", color = ice)
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((index, readings) in listOf(summary.previous,summary.recent).withIndex()) {
                val average = readings.average()
                val color = if (index == 0) muted else ice
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val period = if (index == 0) "Prior week" else "Latest week"
                    LinearProgressIndicator(progress = { if (readings.isEmpty()) 0f else (average/max).toFloat() },
                        modifier = Modifier.weight(1f).height(7.dp).semantics { contentDescription = period },
                        trackColor = track,color = color)
                    Text(if (readings.isEmpty()) "   —" else "   ${average.roundToInt()}  ·  ${readings.size}d",
                        Modifier.width(106.dp),color = color,style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun ResetBreak() {
    var running by rememberSaveable { mutableStateOf(false) }
    var tick by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        val start = android.os.SystemClock.elapsedRealtime() - tick * 50L
        while (tick < 1200) {
            delay(50)
            tick = ((android.os.SystemClock.elapsedRealtime() - start)/50).toInt().coerceAtMost(1200)
        }
        running = false
    }
    val cycle = tick % 200
    val progress = if (cycle < 80) cycle / 80f else (200-cycle)/120f
    Editorial(if (tick == 1200) "One minute complete" else "A minute to reset")
    Box(Modifier.fillMaxWidth().height(255.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(242.dp)) {
            val radius = size.width * (.27f + .23f * progress)
            drawCircle(Brush.radialGradient(listOf(mint.copy(.03f), mint.copy(.26f)), radius = radius), radius)
            drawCircle(mint.copy(.58f),radius,style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
        }
        Text(if (!running) "${60-tick/20} sec" else if (cycle < 80) "Breathe in" else "Breathe out")
    }
    LinearProgressIndicator(progress = { tick/1200f },modifier = Modifier.fillMaxWidth(),color = mint,trackColor = track)
    Text("Keep a comfortable pace.", color = muted)
    Button({
        if (tick == 1200) tick = 0
        running = !running
    }, Modifier.fillMaxWidth()) { Text(if (running) "Pause" else if (tick in 1..1199) "Resume" else "Start one minute") }
}
