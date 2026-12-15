package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.roundToInt

internal val amber = Color(0xFFFFCA91)
internal val ice = Color(0xFF9DDCFF)
internal val ivory = Color(0xFFFFFAF0)

internal enum class Metric(val title: String, val color: Color, val unit: String, val get: (Daily) -> Number?) {
    RECOVERY("Recovery", mint, "/100", { it.recovery }),
    SLEEP("Sleep", ice, "/100", { it.sleepScore }),
    STRAIN("Strain", amber, "/21", { it.load.score }),
    PULSE("Resting pulse", Color(0xFFFFB7A7), "bpm", { it.resting.value }),
    HRV("HRV", purple, "ms", { it.hrv.value }),
    BREATH("Breathing", ice, "br/min", { it.respiratory.value }),
    STEPS("Steps", mint, "steps", { it.steps }),
    WORKOUT("Workouts", amber, "min", { it.exerciseMinutes });

    fun display(day: Daily): String {
        val n = get(day) ?: return "—"
        return when (this) {
            STRAIN, BREATH -> "%.1f".format(n.toDouble())
            STEPS -> "%,d".format(n.toLong())
            else -> n.toDouble().roundToInt().toString()
        }
    }
}

@Composable
internal fun Editorial(text: String, modifier: Modifier = Modifier, help: Help? = null) {
    if (help == null) {
        Text(text, modifier, fontFamily = FontFamily.Serif, fontSize = 29.sp, lineHeight = 36.sp,
            letterSpacing = (-0.6).sp, color = ivory)
    } else Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Editorial(text, Modifier.weight(1f))
        Explain(help)
    }
}

@Composable
internal fun Rings(day: Daily, open: (Metric) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Metric.entries.take(3).forEach { metric ->
            val score = metric.get(day)?.toFloat()
            val fraction = (score ?: 0f) / if (metric == Metric.STRAIN) 21f else 100f
            Column(Modifier.weight(1f).clickable { open(metric) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.widthIn(max = 89.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                        val stroke = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(Color.White.copy(.065f))
                        drawArc(Color.White.copy(.16f), 130f, 280f, false, style = stroke)
                        if (score != null) drawArc(metric.color, 130f, fraction * 280, false, style = stroke)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(18.dp)) {
                            val w = size.width
                            val ink = metric.color
                            val pen = Stroke(w * .085f, cap = StrokeCap.Round)
                            fun pt(x: Int,y: Int) = Offset(x*w/20, y*w/20)
                            when (metric) {
                                Metric.SLEEP -> {
                                    val moon = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(.42f*w,.06f*w)
                                        cubicTo(-.3f*w,.33f*w,.32f*w,1.38f*w,.93f*w,.69f*w)
                                        cubicTo(.54f*w,.77f*w,.28f*w,.4f*w,.42f*w,.06f*w)
                                    }
                                    drawPath(moon, ink, style = pen)
                                }
                                Metric.RECOVERY -> listOf(pt(1,11),pt(5,11),pt(8,4),pt(12,17),pt(15,9),pt(19,9))
                                    .zipWithNext().forEach { (a,b) -> drawLine(ink,a,b,pen.width,StrokeCap.Round) }
                                else -> repeat(2) { i ->
                                    drawLine(ink,pt(3,10+7*i),pt(10,3+7*i),pen.width,StrokeCap.Round)
                                    drawLine(ink,pt(10,3+7*i),pt(17,10+7*i),pen.width,StrokeCap.Round)
                                }
                            }
                        }
                        Text(metric.display(day), fontWeight = FontWeight.Normal, fontSize = 23.sp, color = ivory)
                    }
                }
                Text(metric.title, style = MaterialTheme.typography.labelLarge, color = ivory)
            }
        }
    }
}

@Composable
internal fun LinkRow(title: String, value: String = "", onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        Text(value, color = muted, style = MaterialTheme.typography.bodyMedium)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = muted)
    }
}

@Composable
internal fun VitalsList(day: Daily, days: Map<LocalDate, Daily>, open: (Metric) -> Unit) {
    Column {
        for (metric in Metric.entries) {
            val values = (13L downTo 0L).map { days[day.date.minusDays(it)]?.let(metric.get)?.toFloat() }
            HorizontalDivider(color = track)
            Row(Modifier.fillMaxWidth().clickable { open(metric) }.padding(vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(metric.title, color = muted, style = MaterialTheme.typography.bodyMedium)
                    Text(metric.display(day) + if (metric.get(day) != null) " ${metric.unit}" else "",
                        style = MaterialTheme.typography.titleLarge)
                }
                Spark(values, metric.color, Modifier.width(114.dp).height(36.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = muted)
            }
        }
    }
}

@Composable
internal fun Spark(points: List<Float?>, color: Color, modifier: Modifier) {
    val data = points.filterNotNull()
    val minimum = data.minOrNull() ?: return
    val span = ((data.maxOrNull() ?: minimum) - minimum).coerceAtLeast(1f)
    Canvas(modifier.padding(4.dp)) {
        var previous: Offset? = null
        points.forEachIndexed { index, sample ->
            val point = sample?.let { Offset(index * size.width / (points.size - 1),
                size.height * (.9f - .8f * (it - minimum) / span)) }
            if (point != null) {
                previous?.let { drawLine(color, it, point, 1.5.dp.toPx(), StrokeCap.Round) }
                drawCircle(color, 2.dp.toPx(), point)
            }
            previous = point
        }
    }
}

@Composable
internal fun MetricView(metric: Metric, day: Daily, days: Map<LocalDate, Daily>, data: Snapshot,
    goal: Int, setGoal: (Int) -> Unit, select: (LocalDate) -> Unit) {
    val date = day.date
    val dates = (6L downTo 0L).map(date::minusDays)
    val values = dates.map { d -> days[d]?.let(metric.get)?.toFloat() }
    val current = metric.get(day)
    if (metric == Metric.SLEEP) {
        SleepWeek(dates, days, select)
        val parts = day.night?.components(goal)
        if (parts != null) {
            Text("Sleep score   ${parts.score} / 100", color = ice, style = MaterialTheme.typography.titleLarge)
            fun percent(fraction: Double) = "${(100 * fraction).roundToInt()}%"
            Stats("Goal met" to percent(parts.goal), "Efficiency" to percent(parts.efficiency),
                "Continuity" to percent(parts.continuity))
        } else if (day.night != null) {
            Text("No score · needs sleep and 95% stage coverage", color = muted)
        }
    } else Text(if (current == null) "No reading" else "${metric.display(day)} ${metric.unit}",
        fontSize = 44.sp, color = metric.color, fontWeight = FontWeight.Light)
    if (values.any { it != null } && metric != Metric.WORKOUT && metric != Metric.SLEEP) {
        Spark(values, metric.color, Modifier.fillMaxWidth().height(100.dp))
        Row {
            dates.forEachIndexed { index, d ->
                Column(Modifier.weight(1f).clickable(enabled = d in days) { select(d) }.padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(d.dayOfMonth.toString(), color = if (d == date) metric.color else muted)
                    Text(values[index]?.let { if (it >= 1000) "%.1fk".format(it / 1000) else metric.display(days.getValue(d)) } ?: "—",
                        style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    when (metric) {
        Metric.RECOVERY -> {
            Editorial(when {
                day.sleepScore == null -> "Waiting for a sleep score"
                day.recovery == null && listOf(day.hrv, day.resting, day.overnight).all { it.value == null } ->
                    "Waiting for heart readings"
                day.recovery == null -> "Learning your baseline"
                day.recovery < 50 -> "Take an easier day"
                day.recovery < 75 -> "Keep a steady pace"
                else -> "A strong start"
            })
            MetricCard("Recovery signals") {
                Row {
                    Spacer(Modifier.weight(1f))
                    Text("Day",Modifier.width(64.dp),color = mint, style = MaterialTheme.typography.labelMedium)
                    Text("Usual",Modifier.width(56.dp),color = muted, style = MaterialTheme.typography.labelMedium)
                }
                for ((name, signal) in listOf("HRV · ms" to day.hrv, "Resting · bpm" to day.resting, "Night · bpm" to day.overnight)) {
                    val median = signal.baseline
                    val reading = signal.value
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name,Modifier.weight(1f),style = MaterialTheme.typography.bodyMedium)
                        Text(reading?.roundToInt()?.toString() ?: "—",Modifier.width(64.dp),color = mint)
                        Text(median?.roundToInt()?.toString() ?: "—",Modifier.width(56.dp),color = muted)
                    }
                    if (median != null && reading != null) {
                        val ceiling = maxOf(median,reading,1.0)*1.08
                        Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                            fun at(n: Double) = Offset((n/ceiling).toFloat()*size.width,center.y)
                            drawLine(track,at(0.0),at(ceiling),5.dp.toPx(),StrokeCap.Round)
                            drawLine(mint,at(0.0),at(reading),5.dp.toPx(),StrokeCap.Round)
                            val x = at(median).x
                            drawLine(ivory,Offset(x,0f),Offset(x,size.height),2.dp.toPx())
                        }
                    }
                }
                HorizontalDivider(color = track)
                Proportion("Sleep score",day.sleepScore?.let { "$it / 100" } ?: "—",(day.sleepScore ?: 0)/100f,ice)
            }
            if (day.limitedRecovery) Text(if (day.hrv.difference == null) "Limited · no HRV comparison"
                else "Limited · no pulse comparison", color = amber)
        }
        Metric.SLEEP -> {
            SleepCard(data, date)
            SleepPatterns(data, date, days, goal)
            SleepGoalEditor(goal, setGoal)
        }
        Metric.STRAIN -> {
            val load = day.load
            Stats("Elevated" to if (load.score == null) "—" else minutesLabel(load.elevated),
                "Pulse coverage" to "${load.samples} min")
            when {
                load.samples < 10 -> Text("Needs 10 minutes of pulse readings", color = muted)
                load.score == null -> Text("Waiting for a resting or overnight pulse", color = muted)
                load.sparse -> Text("Under 12 h recorded · strain may be low", color = amber)
            }
            if (load.score != null) {
                MetricCard("Above baseline · bpm") {
                    val limits = listOf("25–44", "45–64", "65–84", "85+")
                    load.counts.forEachIndexed { i, count ->
                        Proportion(limits[i],minutesLabel(count),count.toFloat()/load.elevated.coerceAtLeast(1),
                            listOf(ice,mint,amber,purple)[i])
                    }
                }
            }
        }
        Metric.WORKOUT -> {
            WeeklyWorkouts(data, date)
            val events = data.workouts.filter { it.startTime.day() == date }
            if (events.isEmpty()) Text("No workout shared for this day.")
            events.forEach { WorkoutCard(data, it) }
        }
        else -> {
            val previous = (1L..14L).mapNotNull { days[date.minusDays(it)]?.let(metric.get)?.toDouble() }
            if (previous.isNotEmpty()) {
                val mean = previous.average()
                val delta = current?.toDouble()?.minus(mean)
                Stats("Prior average" to "%.1f".format(mean),
                    "Change" to (delta?.let { "%+.1f".format(it) } ?: "—"),
                    "Days" to previous.size.toString())
            }
        }
    }
}


internal fun Metric.guide(day: Daily): Help = when (this) {
    Metric.RECOVERY -> Help("Recovery estimate",
        (day.recoverySource ?: "Scoring needs a sleep score plus a pulse or HRV reading with a baseline.") +
        "\n\nThe white marks show your median across at least five of the previous 14 days. HRV measures variation between beats. A higher HRV or a lower resting pulse relative to your baseline increases the estimate." +
        "\n\nWithout a resting pulse comparison, overnight pulse can substitute if at least 60 minutes and 60% of the session were recorded. A limited estimate uses fewer signals, so compare days with similar coverage.")
    Metric.SLEEP -> Help("Sleep score",
        "Tap a ring to see that night’s Air Insights score out of 100. We multiply your share of the sleep goal (up to 100%) by 60 points plus up to 25 for efficiency and 15 for continuity." +
        "\n\nEfficiency is the share of recorded time spent asleep. Each minute in a continuous stretch of 20 minutes or more earns full continuity credit. A 10-minute stretch earns half credit per minute. Waking or a gap ends a stretch. Switching sleep stages doesn’t." +
        "\n\nStages must cover at least 95% of the longest session ending on each date. Changing your goal recalculates earlier scores.")
    Metric.STRAIN -> Help("Strain estimate",
        "This 0–21 estimate reflects your heart’s workload across the day. It needs at least 10 recorded minutes and a reference pulse. The reference for this day is ${day.loadReference ?: "unavailable"}." +
        "\n\nThe bars group minutes by beats per minute above that reference. The bands begin at +25, +45, +65 and +85 bpm. Higher bands count more. As the score rises, each additional minute adds less." +
        "\n\nMissing readings can lower the score. Strength exercises can feel hard without raising your pulse much.")
    Metric.WORKOUT -> Help("Workout sources", "This chart shows workouts shared through Health Connect. A dash means no record was shared. Your in-app training sessions stay separate in Calendar.")
    else -> {
        val note = when (this) {
            Metric.HRV -> "HRV measures variation between successive heartbeats in milliseconds. Compare your readings with your own range."
            Metric.PULSE -> "The daily value averages resting heart rate readings for this date."
            Metric.BREATH -> "Breaths per minute, averaged across readings shared for the day."
            else -> "Steps aggregated by Health Connect for this date."
        }
        Help("About ${title.lowercase()}", "$note\n\nThe prior average includes recorded days in the preceding two weeks. A dash indicates a missing reading.")
    }
}
