package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class SleepDot(
    val date: LocalDate, val start: Int, val wake: Int, val asleep: Int?,
    val awake: Int, val deep: Int?, val rem: Int?,
) {
    val combined get() = if (deep == null || rem == null) null else deep + rem
}

private fun sleepDot(record: SleepSessionRecord, date: LocalDate, night: Night): SleepDot {
    val zone = ZoneId.systemDefault()
    val start = record.startTime.atZone(zone).toLocalTime().toSecondOfDay() / 60
    val wake = record.endTime.atZone(zone).toLocalTime().toSecondOfDay() / 60
    // Generic "sleeping" segments can't be assigned to light, deep or REM.
    val usable = night.asleep != null && record.stages.none {
        it.stage == SleepSessionRecord.STAGE_TYPE_SLEEPING || it.stage == SleepSessionRecord.STAGE_TYPE_UNKNOWN
    }
    fun minutes(type: Int): Int? = if (!usable) null else
        (record.stages.filter { it.stage == type }.sumOf { Duration.between(it.startTime,it.endTime).seconds } / 60).toInt()
    return SleepDot(date, start, wake, night.asleep, night.awake,
        minutes(SleepSessionRecord.STAGE_TYPE_DEEP), minutes(SleepSessionRecord.STAGE_TYPE_REM))
}

private fun clockLabel(value: Int): String = LocalTime.ofSecondOfDay(Math.floorMod(value,1440) * 60L)
    .format(DateTimeFormatter.ofPattern("h:mm a"))

private fun shift(value: Int, origin: Int) = Math.floorMod(value - origin + 720, 1440) - 720

private fun List<Int>.median(): Int {
    val sorted = sorted()
    return (sorted[(size - 1) / 2] + sorted[size / 2]) / 2
}

// Unwrap around the clock time with the smallest total distance before taking a median.
internal fun medianClock(values: List<Int>): Int {
    val anchor = values.minBy { t -> values.sumOf { abs(shift(it, t)) } }
    return Math.floorMod(anchor + values.map { shift(it, anchor) }.median(), 1440)
}

internal data class BedtimePlan(val target: Int, val wake: Int, val allowance: Int)

internal fun bedtimePlan(nights: List<SleepDot>, goal: Int): BedtimePlan? {
    val scored = nights.filter { it.asleep != null }
    if (scored.size < 5) return null
    val wake = medianClock(scored.map { it.wake })
    if (scored.count { abs(shift(it.wake, wake)) <= 90 } * 3 < scored.size * 2) return null
    val awake = scored.map { it.awake }.median()
    return BedtimePlan(Math.floorMod(wake - goal - awake, 1440), wake, awake)
}

internal fun sleepBalance(nights: List<SleepDot>, goal: Int): Int? =
    nights.mapNotNull { it.asleep }.takeIf { it.size >= 5 }?.sumOf { it - goal }

private enum class Lens(val label: String) { HOURS("Timing"), STAGES("Deep + REM"), GOAL("Goal") }

@Composable
internal fun SleepLab(data: Snapshot, days: Map<LocalDate, Daily>, date: LocalDate, goal: Int) {
    val series = remember(data.nights, days, date) {
        (27L downTo 0L).map { offset ->
            val day = date.minusDays(offset)
            val record = data.nights[day]
            val night = days[day]?.night
            if (record == null || night == null) null else sleepDot(record, day, night)
        }
    }
    val nights = series.filterNotNull()
    if (nights.isEmpty()) {
        Editorial("Waiting for a night", help = Help("Bedtime plan", planHelp))
        Text("Share sleep with Health Connect.", color = muted)
        return
    }
    val recent = series.takeLast(14).filterNotNull()
    val scored = recent.count { it.asleep != null }
    val plan = bedtimePlan(recent, goal)
    if (plan == null) {
        Editorial(if (scored < 5) "$scored of 5 nights" else "Wake times vary", help = Help("Bedtime plan", planHelp))
        if (scored < 5) LinearProgressIndicator(progress = { scored / 5f },
            modifier = Modifier.fillMaxWidth(), color = ice, trackColor = track)
    } else {
        BedtimeHorizon(plan,goal)
    }

    val wake = medianClock(nights.map { it.wake })
    val bed = medianClock(nights.map { it.start })
    val shifts = series.zipWithNext().map { (a,b) ->
        if (a == null || b == null) null else (abs(shift(b.start,a.start)) + abs(shift(b.wake,a.wake))) / 2
    }
    val paired = shifts.filterNotNull()
    val combined = nights.mapNotNull { it.combined }
    var lens by rememberSaveable(date) { mutableStateOf(Lens.HOURS) }
    var selected by rememberSaveable(date, series) { mutableIntStateOf(series.indexOfLast { it != null }) }

    MetricCard("28 days  ·  ${nights.size} recorded nights", Help("Reading your nights", "Slide across the chart to inspect a date. The top of each blue bar marks bedtime, the bottom marks wake-up. Only the longest session per wake date is included, in local time. Gaps mean missing data. Deep and REM are wearable estimates.\n\nTiming shift averages changes to bedtime and wake-up between consecutive nights. Smaller shifts mean a steadier schedule. Sleep balance adds time above and below your goal over the past 14 nights. Longer nights offset shorter ones.")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Lens.entries.forEach { item ->
                FilterChip(selected = lens == item, onClick = { lens = item }, label = {
                    Text(item.label, style = MaterialTheme.typography.labelMedium)
                })
            }
        }
        val label = when (lens) {
            Lens.HOURS -> "Usual  ${clockLabel(bed)} – ${clockLabel(wake)}"
            Lens.STAGES -> if (combined.isEmpty()) "No detailed stages" else
                "${minutesLabel(combined.average().roundToInt())} average · ${combined.size} nights"
            Lens.GOAL -> "${minutesLabel(goal)} nightly goal"
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
        NightBars(series, lens, goal, selected, wake) { selected = it }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val format = DateTimeFormatter.ofPattern("d MMM")
            Text(date.minusDays(27).format(format), color = muted, style = MaterialTheme.typography.labelSmall)
            Text(date.format(format), color = muted, style = MaterialTheme.typography.labelSmall)
        }
        val dot = series[selected]
        val readout = when {
            dot == null -> "No session"
            lens == Lens.HOURS -> "${clockLabel(dot.start)} – ${clockLabel(dot.wake)}"
            lens == Lens.STAGES && dot.combined != null -> "${minutesLabel(dot.deep!!)} deep · ${minutesLabel(dot.rem!!)} REM"
            lens == Lens.STAGES -> "Stages unavailable"
            dot.asleep == null -> "Sleep duration unavailable"
            dot.asleep == goal -> "Goal met"
            else -> minutesLabel(abs(dot.asleep-goal)) + if (dot.asleep < goal) " short" else " over"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ selected-- }, enabled = selected > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft,"Earlier night") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(date.minusDays((27-selected).toLong()).format(DateTimeFormatter.ofPattern("EEE, d MMM")), color = muted,
                    style = MaterialTheme.typography.labelMedium)
                Text(readout, style = MaterialTheme.typography.bodyMedium)
            }
            IconButton({ selected++ }, enabled = selected < 27) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,"Later night") }
        }
        if (lens != Lens.HOURS) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                val stages = lens == Lens.STAGES
                Text(if (stages) "●  Deep" else "●  Short", color = if (stages) purple else amber,
                    style = MaterialTheme.typography.labelMedium)
                Text(if (stages) "●  REM" else "●  Extra", color = if (stages) ice else mint,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    val balance = sleepBalance(recent, goal)
    if (paired.size >= 3 || balance != null) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (paired.size >= 3) Column(Modifier.weight(1f)) {
                Text("Timing shift", color = muted, style = MaterialTheme.typography.bodyMedium)
                Editorial(minutesLabel(paired.average().roundToInt()))
                Spark(shifts.map { it?.toFloat() }, ice, Modifier.fillMaxWidth().height(42.dp))
                Text("${paired.size} night pairs", style = MaterialTheme.typography.labelMedium, color = muted)
            }
            if (balance != null) Column(Modifier.weight(1f)) {
                Text("14-night balance", color = muted, style = MaterialTheme.typography.bodyMedium)
                Editorial(when {
                    balance == 0 -> "On target"
                    balance < 0 -> "−${minutesLabel(-balance)}"
                    else -> "+${minutesLabel(balance)}"
                })
                val gaps = series.takeLast(14).map { it?.asleep?.minus(goal) }
                val span = gaps.filterNotNull().maxOf { abs(it) }.coerceAtLeast(1)
                Canvas(Modifier.fillMaxWidth().height(42.dp).padding(vertical = 5.dp).semantics {
                    contentDescription = "Minutes from goal by night: " + gaps.joinToString { it?.toString() ?: "missing" }
                }) {
                    val step = size.width / gaps.size
                    drawLine(track,Offset(0f,center.y),Offset(size.width,center.y),1.dp.toPx())
                    gaps.forEachIndexed { i, v ->
                        if (v != null) {
                            val x = step * (i+.5f)
                            val y = center.y * (1f - v.toFloat()/span)
                            drawLine(if (v < 0) amber else mint,Offset(x,center.y),Offset(x,y),step*.45f,StrokeCap.Round)
                        }
                    }
                }
                Text("$scored / 14 nights", style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
    }
}

private const val planHelp = "A bedtime plan needs five scored nights in the last 14 days. Two thirds of wake times must be within 90 minutes of your usual wake time."

@Composable
private fun BedtimeHorizon(plan: BedtimePlan, goal: Int) {
    val total = goal + plan.allowance
    Box(Modifier.fillMaxWidth().height(78.dp),contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            val w = size.width
            val y = size.height * .77f
            val arc = Path().apply {
                moveTo(0f,y)
                cubicTo(w*.28f,-y*.19f,w*.72f,-y*.19f,w,y)
            }
            val gradient = Brush.horizontalGradient(listOf(purple,ice,amber))
            drawPath(arc,gradient,style = Stroke(1.5.dp.toPx()))
            arc.close()
            drawPath(arc,Brush.verticalGradient(listOf(ice.copy(.24f), Color.Transparent)))
            val sun = Offset(w,y)
            val r = 10.dp.toPx()
            val crescent = Path().apply {
                moveTo(-.15f*r,y-r)
                cubicTo(-1.7f*r,y-.6f*r,-.5f*r,y+1.8f*r,.9f*r,y+.48f*r)
                cubicTo(.15f*r,y+.78f*r,-.7f*r,y-.42f*r,-.15f*r,y-r)
            }
            drawPath(crescent,purple)
            drawCircle(amber,r*.7f,sun)
            repeat(8) { i ->
                val angle = Math.PI * i/4
                val dir = Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())
                drawLine(amber,sun+dir*r,sun+dir*r*1.28f,1.6.dp.toPx(),StrokeCap.Round)
            }
        }
        Text(minutesLabel(total), Modifier.padding(bottom = 13.dp), color = ivory, style = MaterialTheme.typography.titleLarge)
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
        listOf("Bedtime" to plan.target,"Wake up" to plan.wake).forEachIndexed { index, (title,time) ->
            if (index == 1) Explain(Help("Bedtime plan", "Your ${minutesLabel(goal)} sleep goal plus ${minutesLabel(plan.allowance)} usually awake sets the time to allow before your median wake time.\n\n$planHelp"))
            Column(Modifier.weight(1f), horizontalAlignment = if (index == 0) Alignment.Start else Alignment.End) {
                Text(clockLabel(time),fontSize = 24.sp,fontFamily = FontFamily.Serif,color = ivory)
                Text(title,style = MaterialTheme.typography.labelMedium,color = muted)
            }
        }
    }
}

@Composable
private fun NightBars(series: List<SleepDot?>, lens: Lens, goal: Int, selected: Int, wake: Int, pick: (Int) -> Unit) {
    val nights = series.filterNotNull()
    fun endOf(night: SleepDot) = shift(night.wake,wake)
    fun startOf(night: SleepDot) = endOf(night) - Math.floorMod(night.wake-night.start,1440)
    val first = nights.minOf { startOf(it) }
    val last = nights.maxOf { endOf(it) }
    val amount = (nights.mapNotNull { it.combined }.maxOrNull() ?: 0).coerceAtLeast(1)
    val gap = nights.mapNotNull { it.asleep }.maxOfOrNull { abs(it - goal) }?.coerceAtLeast(1) ?: 1
    val chooseNight by rememberUpdatedState(pick)
    fun choose(x: Float, width: Int) = chooseNight((x * series.size / width.coerceAtLeast(1)).toInt().coerceIn(series.indices))
    Canvas(Modifier.fillMaxWidth().height(125.dp).padding(vertical = 6.dp)
        .semantics { contentDescription = "28 nights of ${lens.label}. Use the arrows below to explore dates." }
        .pointerInput(Unit) { detectTapGestures { choose(it.x, size.width) } }
        .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> choose(change.position.x, size.width) } }) {
        val h = size.height
        val col = size.width / series.size
        fun y(time: Int) = h * (time-first) / (last-first).coerceAtLeast(1)
        for (row in 0..4) {
            val line = row * h / 4
            drawLine(if (row == 2 && lens == Lens.GOAL) muted else track, Offset(0f,line),Offset(size.width,line),1.dp.toPx())
        }
        series.forEachIndexed { index, dot ->
            val x = col * (index + .5f)
            if (index == selected) {
                drawLine(ivory.copy(.45f),Offset(x,0f),Offset(x,h),1.dp.toPx())
                drawCircle(ivory,2.5.dp.toPx(),Offset(x,-4.dp.toPx()))
            }
            if (dot == null) return@forEachIndexed
            val alpha = if (index == selected) 1f else .78f
            fun bar(a: Float, b: Float, color: Color, rounded: Boolean = false) {
                if (a == b) return
                drawLine(color.copy(alpha),Offset(x,a),Offset(x,b),col*.60f,if (rounded) StrokeCap.Round else StrokeCap.Butt)
            }
            when (lens) {
                Lens.HOURS -> bar(y(startOf(dot)), y(endOf(dot)), ice, true)
                Lens.STAGES -> dot.combined?.let { total ->
                    val boundary = h * (1f - dot.deep!!.toFloat()/amount)
                    bar(h,boundary,purple)
                    bar(boundary,h * (1f - total.toFloat()/amount),ice)
                    if (total == 0) drawCircle(muted,2.dp.toPx(),Offset(x,h))
                }
                Lens.GOAL -> dot.asleep?.let { duration ->
                    val delta = duration - goal
                    if (delta == 0) drawCircle(mint,2.dp.toPx(),Offset(x,h/2))
                    else bar(h/2, h/2 * (1f - delta.toFloat()/gap), if (delta < 0) amber else mint)
                }
            }
        }
    }
}
