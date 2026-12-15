package dev.airinsights

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.*
import kotlin.math.roundToInt

internal fun pulseBuckets(points: List<PulseMinute>, start: Instant, end: Instant, bins: Int): List<Float?> {
    val span = Duration.between(start,end).seconds.coerceAtLeast(1)
    val groups = points.groupBy { (((it.epochMinute*60-start.epochSecond)*bins)/span).toInt() }
    return List(bins) { i -> groups[i]?.map { it.bpm }?.average()?.toFloat() }
}

@Composable
internal fun Signals(data: Snapshot, day: Daily) {
    val date = day.date
    val zone = ZoneId.systemDefault()
    val start = date.atStartOfDay(zone).toInstant()
    val end = date.plusDays(1).atStartOfDay(zone).toInstant()
    val samples = remember(data,date) { data.pulseRange(start,end) }
    val sleep = data.nights[date]
    val night = remember(data,date) { sleep?.let { data.pulseRange(it.startTime,it.endTime) }.orEmpty() }
    Editorial("Daily pulse", help = Help("Pulse charts",
        "The daily line shows 15-minute averages. High and low are minute averages. The night chart compares the first and last thirds of your sleep session in bpm. Movement, emotions and other factors can all raise pulse."))
    if (samples.isEmpty()) Text("No pulse readings", color = muted)
    else {
        val buckets = pulseBuckets(samples,start,end,96)
        Stats("Low · bpm" to samples.minOf { it.bpm }.toString(),
            "High · bpm" to samples.maxOf { it.bpm }.toString(), "Recorded" to minutesLabel(samples.size))
        Spark(buckets, amber, Modifier.fillMaxWidth().height(118.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("12 am","6 am","Noon","6 pm","12 am").forEach { Text(it,color = muted,style = MaterialTheme.typography.labelSmall) }
        }
    }
    if (night.isNotEmpty() && sleep != null) {
        MetricCard("Overnight pulse") {
            val buckets = pulseBuckets(night,sleep.startTime,sleep.endTime,36)
            val average = day.overnight.value
            if (average != null) Editorial("${average.roundToInt()} bpm")
            else Text("Partial · ${minutesLabel(night.size)}")
            Spark(buckets,ice,Modifier.fillMaxWidth().height(100.dp))
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                Text(timeFormat.format(sleep.startTime),color = muted)
                Text(timeFormat.format(sleep.endTime),color = muted)
            }
            val first = buckets.take(12).filterNotNull()
            val last = buckets.takeLast(12).filterNotNull()
            if (average != null && first.size >= 8 && last.size >= 8) {
                Stats("First third" to first.average().roundToInt().toString(),
                    "Last third" to last.average().roundToInt().toString(),
                    "vs usual" to (day.overnight.difference?.let { "%+.1f".format(it) } ?: "—"))
            } else day.overnight.difference?.let { Text("%+.1f bpm vs usual".format(it),color = ice) }
        }
    }
    val readings = data.extra.filterValues { it.isNotEmpty() }
    Editorial("Latest readings", help = Help("Reading sources","Latest shared through Health Connect in the last four weeks. A dash means no record. Trends show the last reading of each day through the latest measurement."))
    Extra.entries.filter { it != Extra.DISTANCE }.forEach { key ->
        val list = readings[key].orEmpty()
        val last = list.lastOrNull()
        val label = when {
            last == null -> if (key.permission in data.granted) "—" else "Access off"
            last.second != null -> "${last.value.roundToInt()}/${last.second.roundToInt()} ${key.unit}"
            else -> "%.1f ${key.unit}".format(last.value)
        }
        HorizontalDivider(color = track)
        Row {
            Text(key.title,Modifier.weight(1f))
            Text(label,color = if (last != null) ice else muted)
        }
        if (last != null) {
            Text(dateFormat.format(last.time) + "  ·  " + timeFormat.format(last.time),color = muted,style = MaterialTheme.typography.labelSmall)
            if (list.size > 1 && key != Extra.BP) {
                val grouped = list.groupBy { it.time.day() }
                val dates = (27L downTo 0L).map(last.time.day()::minusDays)
                Spark(dates.map { d -> grouped[d]?.lastOrNull()?.value?.toFloat() },mint,Modifier.fillMaxWidth().height(54.dp))
            }
        }
    }
}
