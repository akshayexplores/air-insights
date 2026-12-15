package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.math.roundToInt

internal enum class SleepBand(val label: String, val ink: Color) {
    AWAKE("Awake", Color(0xFFFFA06E)), REM("REM", Color(0xFF76D6FF)),
    LIGHT("Light", Color(0xFF839AFF)), DEEP("Deep", Color(0xFF5372CB)),
    ASLEEP("Unstaged", mint), GAP("Missing", muted)
}

internal data class SleepRun(val start: Instant, val end: Instant, val band: SleepBand) {
    val millis get() = Duration.between(start, end).toMillis()
}

// Collapse adjacent samples without bridging a gap or counting an overlap twice.
internal fun SleepSessionRecord.runs(): List<SleepRun> {
    val result = mutableListOf<SleepRun>()
    var cursor = startTime
    fun add(end: Instant, band: SleepBand) {
        if (end <= cursor) return
        val previous = result.lastOrNull()
        if (previous?.band == band) result[result.lastIndex] = previous.copy(end = end)
        else result.add(SleepRun(cursor, end, band))
        cursor = end
    }
    for (part in stages.sortedBy { it.startTime }) {
        add(minOf(part.startTime, endTime), SleepBand.GAP)
        add(minOf(part.endTime, endTime), when (part.stage) {
            SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
            SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> SleepBand.AWAKE
            SleepSessionRecord.STAGE_TYPE_REM -> SleepBand.REM
            SleepSessionRecord.STAGE_TYPE_LIGHT -> SleepBand.LIGHT
            SleepSessionRecord.STAGE_TYPE_DEEP -> SleepBand.DEEP
            SleepSessionRecord.STAGE_TYPE_SLEEPING -> SleepBand.ASLEEP
            else -> SleepBand.GAP
        })
    }
    add(endTime, SleepBand.GAP)
    return result
}

internal fun List<SleepRun>.shares(): Map<SleepBand, Float> {
    val total = sumOf { it.millis }.coerceAtLeast(1)
    return groupBy { it.band }.mapValues { (_, parts) -> parts.sumOf { it.millis }.toFloat() / total }
}

internal fun stageHistory(nights: Map<LocalDate,SleepSessionRecord>, date: LocalDate): List<Map<SleepBand, Float>> =
    (1L..14L).mapNotNull { nights[date.minusDays(it)]?.runs()?.shares() }
        .filter { SleepBand.GAP !in it && SleepBand.ASLEEP !in it && it.keys.any { band -> band != SleepBand.AWAKE } }

@Composable
internal fun SleepWeek(dates: List<LocalDate>, days: Map<LocalDate, Daily>, select: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        dates.forEach { d ->
            val score = days[d]?.sleepScore
            val active = d == dates.last()
            Column(Modifier.weight(1f).clickable(enabled = d in days) { select(d) }
                .clearAndSetSemantics {
                    contentDescription = d.format(dateFormat) + (score?.let { ", sleep score $it out of 100" } ?: ", no score")
                    selected = active
                    if (d in days) onClick { select(d); true }
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(39.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(3.dp)) {
                        val pen = Stroke(2.7.dp.toPx(), cap = StrokeCap.Round)
                        drawArc(Color.White.copy(.12f),135f,270f,false,style = pen)
                        if (score != null) drawArc(if (active) ivory else ice,135f,2.7f * score,false,style = pen)
                        if (active) drawCircle(ivory,2.dp.toPx(),Offset(center.x,size.height-1.dp.toPx()))
                    }
                    Text(d.dayOfMonth.toString(), color = if (active) ivory else muted, fontSize = 13.sp)
                }
                Text(score?.toString() ?: "—", color = if (active) ivory else muted,
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private val stageGuide = Help("Reading sleep stages",
    "Follow the line from bedtime to wake-up. Tap or slide across it to see a continuous stretch. Awake includes time out of bed. Wakes count transitions from sleep to awake." +
    "\n\nREM means rapid eye movement sleep. Light and Deep are the other sleep stages reported here. Unstaged means sleep was recorded without a stage. Blank spaces mean the reading is missing." +
    "\n\nBars show each share of the whole session, including awake time. Stripes mark the middle half of your recorded shares over the previous 14 nights, once five nights have full staging. This is your own history, not a target.")

@Composable
internal fun SleepCard(data: Snapshot, date: LocalDate) = MetricCard("Sleep stages", stageGuide) {
    val record = data.nights[date]
    if (record == null) {
        Text(if (sleepPermission in data.granted) "No sleep shared for this date."
            else "Allow sleep access to see your last night.", color = muted)
        return@MetricCard
    }
    val summary = remember(record) { record.summary() }
    Stats("Asleep" to (summary.asleep?.let(::minutesLabel) ?: "—"),
        "Session" to minutesLabel(summary.session),
        "Wakes" to if (summary.asleep != null) summary.interruptions.toString() else "—")
    val runs = remember(record) { record.runs() }
    val shares = remember(runs) { runs.shares() }
    val history = remember(data.nights,date) { stageHistory(data.nights,date) }
    if (runs.none { it.band != SleepBand.GAP }) {
        Text("${timeFormat.format(record.startTime)} – ${timeFormat.format(record.endTime)}",color = ivory)
        Text("No stages shared.", color = muted)
        return@MetricCard
    }
    Hypnogram(record, runs, shares)
    HorizontalDivider(color = track)
    val compare = history.size >= 5 && SleepBand.ASLEEP !in shares && SleepBand.GAP !in shares
    for (band in SleepBand.entries) {
        val fraction = shares[band] ?: continue
        val values = if (compare) history.map { it[band] ?: 0f }.sorted() else emptyList()
        val seconds = runs.filter { it.band == band }.sumOf { it.millis } / 1000
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(band.label, Modifier.widthIn(min = 50.dp), color = ivory, style = MaterialTheme.typography.bodyMedium)
            Canvas(Modifier.weight(1f).height(12.dp)) {
                val radius = CornerRadius(size.height / 2)
                drawRoundRect(track, cornerRadius = radius)
                drawRoundRect(band.ink, size = Size(size.width*fraction,size.height),cornerRadius = radius)
                if (values.isNotEmpty()) {
                    fun quartile(p: Float): Float {
                        val i = values.lastIndex*p
                        val a = i.toInt()
                        return size.width * (values[a] + (values[a+1]-values[a])*(i-a))
                    }
                    val l = quartile(.25f)
                    val r = quartile(.75f)
                    if (r-l < 2.dp.toPx()) drawLine(ivory, Offset(l,0f),Offset(l,size.height), 1.5.dp.toPx())
                    else clipRect(l,0f,r,size.height) {
                        var x = l-size.height
                        while (x < r) {
                            drawLine(ivory,Offset(x,size.height),Offset(x+size.height,0f),1.dp.toPx())
                            x += 4.dp.toPx()
                        }
                    }
                }
            }
            val percent = (fraction * 100).roundToInt()
            Text(if (percent == 0) "<1%" else "$percent%", color = muted, style = MaterialTheme.typography.labelMedium)
            Text(if (seconds < 60) "<1 min" else minutesLabel((seconds / 60).toInt()),
                Modifier.widthIn(min = 64.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End,
                color = ivory, style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (compare) Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(14.dp,10.dp)) {
            repeat(3) { val x = it * 4.dp.toPx()
                drawLine(muted,Offset(x,size.height),Offset(x+6.dp.toPx(),0f),1.dp.toPx()) }
        }
        Text("Usual range · ${history.size} nights", color = muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun Hypnogram(record: SleepSessionRecord, runs: List<SleepRun>, shares: Map<SleepBand,Float>) {
    val rows = SleepBand.entries.filter { it != SleepBand.GAP &&
        (it in shares || (it != SleepBand.ASLEEP && shares.keys.any { key -> key in listOf(SleepBand.REM,SleepBand.LIGHT,SleepBand.DEEP) })) }
    var selected by remember(record) { mutableIntStateOf(-1) }
    fun fraction(t: Instant) = position(t,record.startTime,record.endTime)
    fun inspect(x: Float, width: Int) {
        val f = (x/width.coerceAtLeast(1)).coerceIn(0f,1f)
        selected = runs.indexOfFirst { f < fraction(it.end) }.let { if (it < 0) runs.lastIndex else it }
    }
    fun label(run: SleepRun) = "${run.band.label}  ·  ${timeFormat.format(run.start)} – ${timeFormat.format(run.end)}  ·  ${durationLabel(run.millis/1000)}"
    val step = with(androidx.compose.ui.platform.LocalDensity.current) { 20.sp.toDp().coerceAtLeast(38.dp) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Canvas(Modifier.fillMaxWidth().height(step * rows.size).semantics {
                contentDescription = "Sleep timeline"
                stateDescription = runs.getOrNull(selected)?.let(::label) ?: "Select a stage"
                customActions = listOf(
                    CustomAccessibilityAction("Next stage") { selected = (selected+1).coerceAtMost(runs.lastIndex); true },
                    CustomAccessibilityAction("Previous stage") { selected = (selected-1).coerceAtLeast(0); true })
            }.pointerInput(record) { detectTapGestures { inspect(it.x,size.width) } }
                .pointerInput(record) { detectHorizontalDragGestures { change, _ -> inspect(change.position.x,size.width) } }) {
                val pitch = size.height/rows.size
                val thick = 14.dp.toPx()
                fun y(band: SleepBand) = pitch*(rows.indexOf(band)+.5f)
                rows.forEach { drawLine(track.copy(.6f),Offset(0f,y(it)),Offset(size.width,y(it)),1f) }
                for (i in 0..4) {
                    val x = i*size.width/4
                    drawLine(muted.copy(.16f),Offset(x,0f),Offset(x,size.height),1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f,6f)))
                }
                runs.forEachIndexed { i, run ->
                    if (run.band == SleepBand.GAP) return@forEachIndexed
                    val left = fraction(run.start)*size.width
                    val right = fraction(run.end)*size.width
                    val middle = y(run.band)
                    val prior = runs.getOrNull(i-1)?.band
                    if (prior != null && prior != SleepBand.GAP) {
                        val a = Offset(left,y(prior))
                        val b = Offset(left,middle)
                        drawLine(Brush.linearGradient(listOf(prior.ink,run.band.ink),a,b),a,b,1.6.dp.toPx())
                    }
                    val w = (right-left).coerceAtLeast(1f)
                    val radius = CornerRadius(minOf(w/2,4.dp.toPx()))
                    drawRoundRect(run.band.ink,Offset(left,middle-thick/2),Size(w,thick),radius)
                }
                runs.getOrNull(selected)?.let { run ->
                    val x = (fraction(run.start)+fraction(run.end))*size.width/2
                    drawLine(ivory.copy(.8f),Offset(x,0f),Offset(x,size.height),1.dp.toPx())
                    if (run.band != SleepBand.GAP) {
                        val point = Offset(x,y(run.band))
                        drawCircle(dark,5.dp.toPx(),point)
                        drawCircle(ivory,3.5.dp.toPx(),point)
                    }
                }
            }
            val midpoint = record.startTime.plus(Duration.between(record.startTime,record.endTime).dividedBy(2))
            Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                for (t in listOf(record.startTime,midpoint,record.endTime))
                    Text(timeFormat.format(t),color = muted, style = MaterialTheme.typography.labelSmall)
            }
        }
        Column {
            rows.forEach { band ->
                Box(Modifier.height(step),contentAlignment = Alignment.CenterStart) {
                    Text(band.label, color = if (band in shares) ivory else muted,style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    val run = runs.getOrNull(selected)
    if (run != null) Text(label(run),color = ivory, style = MaterialTheme.typography.bodySmall)
}
