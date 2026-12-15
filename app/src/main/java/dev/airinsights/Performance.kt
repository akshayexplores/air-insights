package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private val chartDate = DateTimeFormatter.ofPattern("d MMM")

internal data class ResponsePattern(
    val split: Double?,
    val lower: List<Int>,
    val higher: List<Int>,
) {
    val difference: Double?
        get() = if (lower.size >= 3 && higher.size >= 3) higher.average() - lower.average() else null
}

internal fun nextDayPattern(days: Map<LocalDate, Daily>, today: LocalDate): ResponsePattern {
    // Pair calendar neighbours explicitly. Skipping a missing day would match the wrong recovery.
    val pairs = (1L..27L).mapNotNull { ago ->
        val date = today.minusDays(ago)
        val load = days[date]?.load ?: return@mapNotNull null
        val strain = load.score ?: return@mapNotNull null
        val recovery = days[date.plusDays(1)]?.recovery ?: return@mapNotNull null
        if (load.samples >= comparisonMinutes) strain to recovery else null
    }.sortedBy { it.first }
    if (pairs.isEmpty()) return ResponsePattern(null, emptyList(), emptyList())
    val median = (pairs[(pairs.size - 1) / 2].first + pairs[pairs.size / 2].first) / 2
    val (lower, higher) = pairs.partition { it.first <= median }
    return ResponsePattern(median, lower.map { it.second }, higher.map { it.second })
}

internal data class StrainRange(val count: Int, val low: Double, val high: Double)

internal fun similarMornings(days: Map<LocalDate, Daily>, date: LocalDate): StrainRange? {
    val recovery = days[date]?.recovery ?: return null
    val scores = (1L..27L).mapNotNull { ago ->
        val past = days[date.minusDays(ago)] ?: return@mapNotNull null
        if (past.recovery == null || abs(past.recovery - recovery) > 10 || past.load.samples < comparisonMinutes) null
        else past.load.score
    }.sorted()
    if (scores.size < 6) return null
    // Use the nearest observations to each quartile, retaining repeat readings.
    val quarter = (scores.lastIndex * .25).roundToInt()
    return StrainRange(scores.size, scores[quarter], scores[scores.lastIndex - quarter])
}

internal data class TrainingVolume(val entries: List<Completed>) {
    val seconds = entries.sumOf { it.duration }
    val full = entries.count { it.complete }
    val bySport = entries.groupBy { it.session.sport }.mapValues { (_, records) -> records.sumOf { it.duration } }
    val effort = entries.groupingBy { it.effort }.eachCount()
    // Count work intervals earned by the timer, including manually logged sessions.
    val workSeconds = entries.sumOf { record ->
        record.session.minutes.indices.filter { i -> record.finished and (1 shl i) != 0 }
            .sumOf { i -> record.session.interval(i).second }
    }
}

internal fun trainingVolume(log: Map<LocalDate, Completed>, end: LocalDate, span: Int) =
    TrainingVolume((0 until span).mapNotNull { log[end.minusDays(it.toLong())] })

private fun elapsedLabel(seconds: Int) = when {
    seconds < 60 -> "${seconds}s"
    seconds % 60 != 0 -> "${seconds / 60}m ${seconds % 60}s"
    else -> minutesLabel(seconds / 60)
}

@Composable
internal fun Performance(
    data: Snapshot,
    days: Map<LocalDate, Daily>,
    today: LocalDate,
    log: Map<LocalDate, Completed>,
) {
    var span by rememberSaveable { mutableIntStateOf(14) }
    var ago by rememberSaveable(today, span) { mutableIntStateOf(0) }
    val dates = (span - 1 downTo 0).map { today.minusDays(it.toLong()) }
    val selected = today.minusDays(ago.toLong())
    val current = days[selected]
    val volume = trainingVolume(log, today, span)
    val prior = trainingVolume(log, today.minusDays(span.toLong()), span)
    val loads = dates.map { days[it]?.load?.score }
    val recoveries = dates.map { days[it]?.recovery }
    val workouts = data.workouts.filter { it.startTime.day() in dates }
    val workoutSeconds = workouts.workoutSeconds()
    val pattern = nextDayPattern(days, today)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(7, 14, 28).forEach { n ->
            FilterChip(span == n, { span = n }, { Text("$n days") })
        }
    }
    if (loads.any { it != null } || recoveries.any { it != null }) {
        val band = similarMornings(days, selected)
        val score = current?.load?.score
        val scored = dates.mapNotNull { days[it]?.load?.takeIf { load -> load.score != null } }
        val rangeHelp = if (band != null && score != null)
            " The blue band marks the middle half of daily strain across ${band.count} prior days within 10 recovery points. The orange dot marks your selected day. Use this range for context only." else ""
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Strain · bars", color = amber, style = MaterialTheme.typography.labelLarge)
                Text((current?.let(Metric.STRAIN::display) ?: "—") + " / 21", style = MaterialTheme.typography.headlineSmall)
            }
            Column(Modifier.weight(1f)) {
                Text("Recovery · line", color = mint, style = MaterialTheme.typography.labelLarge)
                Text((current?.let(Metric.RECOVERY::display) ?: "—") + " / 100", style = MaterialTheme.typography.headlineSmall)
            }
            Explain(Help("Reading the chart", "Tap a day to see its scores and recorded pulse time. Gaps may lower strain.$rangeHelp\n\nThe split bar shows minutes at least 25 bpm above your reference pulse. Orange is the share at least 65 bpm above it. Includes activity outside workouts across ${scored.size} scored days."))
        }
        val index = dates.lastIndex - ago
        val description = dates.mapIndexed { i, date ->
            "${date.format(chartDate)}, strain ${loads[i]?.let { "%.1f".format(it) } ?: "missing"}, recovery ${recoveries[i] ?: "missing"}"
        }.joinToString(". ")
        Canvas(Modifier.fillMaxWidth().height(155.dp).semantics { contentDescription = description }
            .pointerInput(span) {
                detectTapGestures { p ->
                    ago = dates.lastIndex - (p.x * span / size.width).toInt().coerceIn(0, dates.lastIndex)
                }
            }) {
            val step = size.width / span
            val base = size.height - 7.dp.toPx()
            val height = base - 7.dp.toPx()
            repeat(3) {
                val y = base - height * it / 2
                drawLine(ivory.copy(.11f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            var previous: Offset? = null
            dates.indices.forEach { i ->
                val x = (i + .5f) * step
                val chosen = i == index
                if (chosen) drawLine(ivory.copy(.36f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                loads[i]?.let { score ->
                    val w = minOf(step * .54f, 12.dp.toPx())
                    val top = (base - height * score.toFloat() / 21f + w / 2).coerceAtMost(base - w / 2)
                    drawLine(amber.copy(if (chosen) 1f else .52f), Offset(x, base - w/2), Offset(x,top), w, StrokeCap.Round)
                }
                val point = recoveries[i]?.let { Offset(x, base - height * it / 100f) }
                if (point != null) {
                    previous?.let { drawLine(mint, it, point, 1.6.dp.toPx()) }
                    drawCircle(mint, if (chosen) 4.dp.toPx() else 2.dp.toPx(), point)
                }
                previous = point
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(dates.first().format(chartDate), color = muted)
            Text(selected.format(dayLabel), color = ivory)
            Text("Today", color = muted)
        }
        val minutes = current?.load?.samples ?: 0
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            Text("Pulse coverage", Modifier.weight(1f), color = muted, style = MaterialTheme.typography.bodyMedium)
            Text(minutesLabel(minutes),style = MaterialTheme.typography.bodyMedium)
        }
        if (band != null && score != null) {
            Row {
                Text("Usual strain",Modifier.weight(1f),color = muted)
                Text("%.1f – %.1f".format(band.low,band.high),color = ice)
            }
            Canvas(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(24.dp)) {
                fun at(n: Double) = Offset(size.width * n.toFloat() / 21f, center.y)
                drawLine(track, at(0.0), at(21.0), 5.dp.toPx(), StrokeCap.Round)
                drawLine(ice, at(band.low), at(band.high), 6.dp.toPx(), StrokeCap.Round)
                drawCircle(ice, 3.dp.toPx(), at(band.low))
                drawCircle(amber, 7.dp.toPx(), at(score))
                drawCircle(dark, 3.dp.toPx(), at(score))
            }
        }
        if (scored.isNotEmpty()) {
            val raised = scored.sumOf { it.elevated }
            val vigorous = scored.sumOf { it.counts.drop(2).sum() }
            HorizontalDivider(color = track)
            Row {
                Column(Modifier.weight(1f)) {
                    SmallNote("Elevated · +25 bpm")
                    Text(minutesLabel(raised), style = MaterialTheme.typography.titleLarge, color = ice)
                }
                Column(Modifier.weight(1f)) {
                    SmallNote("Of which +65 bpm")
                    Text(minutesLabel(vigorous), style = MaterialTheme.typography.titleLarge, color = amber)
                }
            }
            LinearProgressIndicator(progress = { vigorous.toFloat() / raised.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().height(8.dp),color = amber,trackColor = if (raised > 0) ice else track)
        }
    } else {
        Text("Sync pulse and sleep to see your scores.", color = muted)
    }

    val difference = pattern.difference
    val cutoff = pattern.split?.let { " (%.1f)".format(it) }.orEmpty()
    MetricCard("Next-day recovery · 28 days", Help(if (difference == null) "Collecting pairs" else "How days compare",
            "Each day with at least 12 hours of pulse readings pairs with the following morning’s recovery. We compare the average recovery after days above your median strain$cutoff with days at or below it. Each group needs three mornings. Sleep, illness and other factors may explain the difference.")) {
        if (difference != null) {
            val delta = abs(difference).roundToInt()
            Editorial(when {
                delta == 0 -> "Similar recovery"
                difference < 0 -> "−$delta after higher strain"
                else -> "+$delta after higher strain"
            })
        }
        listOf("Lower strain" to pattern.lower, "Higher strain" to pattern.higher).forEach { (title, scores) ->
            val accent = if (scores === pattern.higher) amber else mint
            if (difference == null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
                    Canvas(Modifier.width(76.dp).height(20.dp)) {
                        repeat(3) { i ->
                            drawCircle(if (i < scores.size) accent else track,6.dp.toPx(),
                                Offset(size.width * (i+.5f)/3,center.y))
                        }
                    }
                    Text(if (scores.size < 3) "${scores.size} / 3" else "${scores.size} ✓",Modifier.padding(start = 8.dp),color = muted, style = MaterialTheme.typography.bodyMedium)
                }
            } else Proportion("$title · ${scores.size} days", "${scores.average().roundToInt()} / 100",
                scores.average().toFloat() / 100, accent)
        }
    }

    HorizontalDivider(color = track)
    Editorial("Practice · $span days", help = Help("Training time", "Practice totals include breaks and logged sessions. Work time counts completed movement intervals. Effort bars show the share of sessions for each rating. Health Connect workouts may overlap your practice log, so they stay separate."))
    if (volume.entries.isEmpty()) {
        SmallNote("No sessions logged")
    } else {
        Stats("Total" to elapsedLabel(volume.seconds),
            "Work" to elapsedLabel(volume.workSeconds),
            "Full / partial" to "${volume.full} / ${volume.entries.size-volume.full}")
        if (prior.entries.isNotEmpty()) SmallNote("Prior $span days · ${elapsedLabel(prior.seconds)}")
        volume.bySport.entries.sortedByDescending { it.value }.forEach { (sport, seconds) ->
            val accent = when (sport) {
                Sport.BODY -> ice
                Sport.RUN -> amber
                Sport.BALL -> mint
            }
            Proportion(sport.label, elapsedLabel(seconds), seconds.toFloat() / volume.seconds.coerceAtLeast(1), accent)
        }
        val colors = listOf(ice,mint,amber)
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Effort.entries.forEachIndexed { i,value ->
                val count = volume.effort[value] ?: 0
                Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallNote(value.label)
                    Text(count.toString(), style = MaterialTheme.typography.titleLarge, color = colors[i])
                    LinearProgressIndicator(progress = { count.toFloat()/volume.entries.size },
                        modifier = Modifier.fillMaxWidth().height(5.dp), color = colors[i],trackColor = track)
                }
            }
        }
        if ((volume.effort[Effort.HARD] ?: 0) >= 2) {
            Text("Try shorter intervals in Train → Customize.", color = amber)
        }
    }
    HorizontalDivider(color = track)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Health Connect",Modifier.weight(1f),style = MaterialTheme.typography.titleMedium)
        if (workouts.isNotEmpty()) Text(durationLabel(workoutSeconds),color = mint)
    }
    if (workouts.isEmpty()) {
        SmallNote("No shared workouts")
    } else {
        SmallNote("${workouts.size} workouts · $span days")
    }
    if (volume.entries.isNotEmpty() || workouts.isNotEmpty()) {
    }
}

@Composable
private fun SmallNote(value: String) {
    Text(value, color = muted, style = MaterialTheme.typography.bodySmall)
}
