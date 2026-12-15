package dev.airinsights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.unit.sp
import java.time.ZoneId
import kotlin.math.abs
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private fun week(today: LocalDate) = (6L downTo 0L).map(today::minusDays)

@Composable
internal fun Trends(
    today: LocalDate, sessions: Map<LocalDate, Double>, sleep: Signal,
    pulse: Signal, variation: Signal, energyLog: Map<LocalDate, Energy>,
) {
    val days = week(today)
    val shorter = days.count { (signal(sessions, it).difference ?: 0.0) <= -60 }
    val energy = days.mapNotNull { energyLog[it] }
    val low = energy.count { it == Energy.LOW }
    MetricCard("Sleep · 7 days", Help("How to read this", "Bars show hours asleep in the longest session with at least 95% sleep and wake coverage. Short nights are at least an hour below your usual sleep. Low energy counts only days you checked in.")) {
        val recent = days.mapNotNull { sessions[it] }
        if (recent.isEmpty()) Text("No sleep data yet.",color = muted)
        else {
            Text("${durationLabel((recent.average() * 60).toLong())} average", style = MaterialTheme.typography.headlineSmall)
            Bars(days, sessions, purple) { "%.1f".format(it / 60) }
        }
        if (energy.isNotEmpty() || recent.isNotEmpty()) Stats(
            "Short nights" to if (recent.isEmpty()) "—" else "$shorter / ${recent.size}",
            "Low energy" to if (energy.isEmpty()) "—" else "$low / ${energy.size}")
    }
    MetricCard("Your baseline", Help("Training cues", "Usual is your median across five or more recorded days in the prior 14 days. Low energy, short sleep, high strain or low recovery can suggest an easier session. A rise of 5 bpm in resting pulse combined with HRV falling over 20% also triggers this suggestion. Missing readings skip that check.")) {
        Row(Modifier.fillMaxWidth()) {
            Text("Metric", Modifier.weight(1.3f), color = muted)
            Text("Today", Modifier.weight(1f), color = muted)
            Text("Usual", Modifier.weight(1f), color = muted)
        }
        Reading("Sleep", sleep) { durationLabel((it * 60).toLong()) }
        Reading("Resting HR", pulse) { "${it.roundToInt()} bpm" }
        Reading("HRV", variation) { "${it.roundToInt()} ms" }
    }
}

@Composable
private fun Reading(name: String, signal: Signal, format: (Double) -> String) {
    HorizontalDivider(color = track)
    Row(Modifier.fillMaxWidth()) {
        Text(name, Modifier.weight(1.3f))
        Text(signal.value?.let(format) ?: "—", Modifier.weight(1f), color = mint)
        Text(signal.baseline?.let(format) ?: "—", Modifier.weight(1f), color = muted)
    }
}

@Composable
private fun Bars(days: List<LocalDate>, values: Map<LocalDate, Double>, color: Color, format: (Double) -> String) {
    val ceiling = days.maxOf { values[it] ?: 0.0 }.coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        days.forEach { day ->
            val value = values[day]
            val label = value?.let(format) ?: "—"
            Column(Modifier.weight(1f).semantics { contentDescription = "$day, $label" },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                Box(Modifier.height(78.dp).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (value != null) Box(Modifier.fillMaxWidth(.68f).fillMaxHeight((value / ceiling).toFloat())
                        .background(color, RoundedCornerShape(5.dp)))
                }
                Text(day.format(DateTimeFormatter.ofPattern("EE")).take(2), color = muted, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun WeeklyWorkouts(data: Snapshot, today: LocalDate) {
    if (data.workouts.isEmpty()) return
    val minutes = data.workouts.groupBy { it.startTime.day() }.mapValues { (_, events) ->
        events.workoutSeconds() / 60.0
    }
    val days = week(today)
    val total = days.sumOf { minutes[it] ?: 0.0 }.roundToInt()
    val previous = week(today.minusDays(7)).mapNotNull { minutes[it] }
    MetricCard("Health Connect · 7 days") {
        Text("$total min", style = MaterialTheme.typography.headlineSmall)
        Bars(days, minutes, mint) { it.roundToInt().toString() }
        if (previous.isNotEmpty()) Text("Prior 7 days · ${previous.sum().roundToInt()} min", color = muted)
    }
}

@Composable
internal fun EnergyPattern(sessions: Map<LocalDate, Double>, energy: Map<LocalDate, Energy>) {
    val low = sessions.filterKeys { energy[it] == Energy.LOW }.values
    val other = sessions.filterKeys { energy[it] == Energy.OK || energy[it] == Energy.HIGH }.values
    MetricCard("Sleep and energy · 28 days", Help("Matched nights",
        "Check in on Today. The comparison unlocks after three nights each for low energy and for steady or high energy.\n\n${low.size} nights matched low energy and ${other.size} matched steady or high. Each bar shows average sleep before those check-ins once both groups qualify. Other factors can affect energy.")) {
        if (low.size < 3 || other.size < 3) {
            Proportion("Low", "${low.size} / 3", low.size / 3f, purple)
            Proportion("Steady +", "${other.size} / 3", other.size / 3f, mint)
        } else {
            val ceiling = maxOf(low.average(), other.average(), 1.0)
            for ((label, group) in listOf("Low energy" to low, "Steady or high" to other)) {
                Proportion(label, minutesLabel(group.average().roundToInt()), (group.average()/ceiling).toFloat(), if (group === low) purple else mint)
            }
        }
    }
}

@Composable
internal fun Rhythm(today: LocalDate, days: Map<LocalDate, Daily>, energy: Map<LocalDate, Energy>, open: (LocalDate) -> Unit) {
    val dates = week(today)
    val low = dates.count { energy[it] == Energy.LOW }
    val lowSleep = dates.count { (days[it]?.sleepScore ?: 100) < 80 }
    val hard = dates.count { (days[it]?.load?.score ?: 0.0) >= 15 }
    val highlight = when {
        low >= 3 -> "$low low-energy days"
        lowSleep >= 2 -> "$lowSleep sleep scores below 80"
        hard >= 3 -> "$hard high-strain days"
        else -> "Your last seven days"
    }
    Editorial(highlight, help = Help("Weekly key", "Amber marks sleep scores below 80, recovery below 50, strain of 15 or more, or low energy. Tap a date for details. A wearable cannot diagnose burnout."))
    val rows = listOf("Sleep", "Recovery", "Strain", "Energy")
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.width(84.dp)) {
            rows.forEach {
                Box(Modifier.height(29.dp), contentAlignment = Alignment.CenterStart) {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = muted)
                }
            }
        }
        dates.forEach { date ->
            val day = days.getValue(date)
            val values = listOf(day.sleepScore?.let { it >= 80 }, day.recovery?.let { it >= 50 },
                day.load.score?.let { it < 15 }, energy[date]?.let { it != Energy.LOW })
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.small).clickable { open(date) }
                .background(if (date == today) ivory.copy(.08f) else Color.Transparent)
                .semantics { contentDescription = "$date, " + rows.zip(values).joinToString { (key, value) ->
                    key + when (value) { true -> " steady"; false -> " flagged"; null -> " missing" }
                } }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.dayOfMonth.toString(), color = if (date == today) ivory else muted, fontSize = 12.sp)
                values.forEach { value ->
                    Box(Modifier.height(29.dp), contentAlignment = Alignment.Center) {
                        if (value == null) Box(Modifier.size(5.dp).background(muted.copy(.42f), CircleShape))
                        else Box(Modifier.size(13.dp).background(if (value) mint else amber, CircleShape))
                    }
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("●  Steady", color = mint, style = MaterialTheme.typography.labelMedium)
        Text("●  Check in", color = amber, style = MaterialTheme.typography.labelMedium)
        Text("·  No data", color = muted, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
internal fun SleepPatterns(data: Snapshot, date: LocalDate, days: Map<LocalDate,Daily>, goal: Int) {
    val dates = week(date)
    val sleep = dates.map { days[it]?.night?.asleep }
    val debt = sleepDebt(sleep, goal)
    val count = sleep.count { it != null }
    val times = dates.mapNotNull { day ->
        data.nights[day]?.startTime?.atZone(ZoneId.systemDefault())?.toLocalTime()?.let {
            (it.hour * 60 + it.minute + 720) % 1440
        }
    }
    MetricCard("Sleep debt", Help("Sleep totals", "Over the last 7 nights, each minute above your goal offsets one minute below it. Debt stops at zero. This is a tracking estimate, not a prescription for extra sleep.\n\nAt least 5 scored nights are needed. Missing nights and naps are excluded. The 14-night balance in Sleep patterns also shows a surplus.\n\nBedtime shift measures the average distance from your median bedtime across ${times.size} sessions.")) {
        val shift = if (times.size >= 3) {
            val median = times.sorted()[times.size / 2]
            times.map { abs(it - median).let { span -> minOf(span,1440-span) } }.average().roundToInt()
        } else null
        Stats("Net shortfall" to (debt?.let(::minutesLabel) ?: "—"), "Bedtime shift" to (shift?.let(::minutesLabel) ?: "—"))
        val differences = sleep.map { it?.minus(goal) }
        val scale = differences.maxOf { abs(it ?: 0) }.coerceAtLeast(15)
        Row(Modifier.fillMaxWidth()) {
            dates.forEachIndexed { i, day ->
                val delta = differences[i]
                val reading = when {
                    delta == null -> "No data"
                    delta == 0 -> "Goal met"
                    delta > 0 -> "$delta min above"
                    else -> "${-delta} min below"
                }
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {
                    contentDescription = "$day, $reading"
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
                        Spacer(Modifier.fillMaxWidth().height(1.dp).background(track))
                        if (delta == null) Text("–",color = muted)
                        else if (delta == 0) Spacer(Modifier.size(6.dp).background(mint,CircleShape))
                        else {
                            val height = (26f * abs(delta) / scale).coerceAtLeast(3f).dp
                            Spacer(Modifier.offset(y = if (delta > 0) -height/2 else height/2)
                                .size(13.dp,height).background(if (delta > 0) mint else amber, CircleShape))
                        }
                    }
                    Text(day.dayOfMonth.toString(),style = MaterialTheme.typography.labelSmall,color = muted)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Above",color = mint,style = MaterialTheme.typography.labelMedium)
            Text("Below",color = amber,style = MaterialTheme.typography.labelMedium)
            Text(if (count < 5) "$count of 5 needed" else "$count / 7 nights",color = muted,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}
