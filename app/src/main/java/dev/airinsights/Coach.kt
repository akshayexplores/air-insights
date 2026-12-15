package dev.airinsights

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay

@Composable
private fun PhaseStrip(current: Int? = null, finished: Int = 0) {
    val lengths = listOf(3, 5, 5, 5, 2)
    val shades = listOf(ice, mint, mint, mint, amber)
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().semantics {
            contentDescription = if (current == null) "3 minute warm-up, 3 rounds of 5 minutes, 2 minute cool-down"
                else "${finished.countOneBits()} of 20 moves complete"
        }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            lengths.forEachIndexed { phase, length ->
                val offset = lengths.take(phase).sum()
                Row(Modifier.weight(length.toFloat()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(length) { index ->
                        val minute = index + offset
                        val tint = when {
                            current == null -> shades[phase]
                            minute == current -> ivory
                            finished and (1 shl minute) != 0 -> shades[phase]
                            minute < current -> amber.copy(.32f)
                            else -> track
                        }
                        Box(Modifier.weight(1f).height(6.dp).background(tint, CircleShape))
                    }
                }
            }
        }
        if (current == null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Warm-up  3′", color = ice, style = MaterialTheme.typography.labelMedium)
            Text("3 × 5′", color = mint, style = MaterialTheme.typography.labelMedium)
            Text("Cool-down  2′", color = amber, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
internal fun SessionGuide(session: Session, onStart: () -> Unit, onLog: (Effort) -> Unit) {
    var log by remember(session) { mutableStateOf(false) }
    Editorial(session.title)
    PhaseStrip()
    if (session.sport == Sport.RUN) Text("Flat route · Walk between efforts.", color = ice)
    if (session.sport == Sport.BALL) Text("Football · Open space · 3 markers", color = amber)
    Button(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) { Text("Start 20 minutes") }
    Text("Rest if form slips. Stop if you feel pain.", color = muted, style = MaterialTheme.typography.bodySmall)
    Exercises(session)
    if (log) Feedback(onLog)
    else TextButton(onClick = { log = true }) { Text("Log a session I finished on my own") }
}

@Composable
internal fun Exercises(session: Session) {
    var expanded by rememberSaveable(session) { mutableStateOf(-1) }
    val moves = session.minutes
    val groups = listOf("Warm-up" to 0..2, "Circuit × 3" to 3..7, "Cool-down" to 18..19)
    for ((title, indices) in groups) {
        val seconds = session.interval(indices.first).second
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${seconds}s work", color = mint, style = MaterialTheme.typography.labelMedium)
            Text("   /   ${60 - seconds}s " + if (session.sport == Sport.RUN) "walk" else "rest",
                color = muted, style = MaterialTheme.typography.labelMedium)
        }
        Column {
            indices.forEach { i ->
                val move = moves[i]
                val open = expanded == i
                HorizontalDivider(color = track)
                Row(Modifier.fillMaxWidth().clickable { expanded = if (open) -1 else i }.heightIn(min = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    MoveIcon(move)
                    Text(move.label, Modifier.weight(1f), color = if (open) mint else ivory)
                    Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        if (open) "Hide form" else "Show form", tint = muted)
                }
                if (open) Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Form(move)
                }
            }
        }
    }
}

@Composable
internal fun Levels(sport: Sport, level: Level, log: Collection<Completed>, choose: (Level) -> Unit) {
    val count = log.count { it.session.sport == sport && it.complete && !it.session.light && it.session.level == level && it.effort != Effort.HARD }
    HorizontalDivider(color = track)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Progression", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        Explain(Help("Level guide", when {
            level == Level.ADVANCED -> "Keep your movements controlled. Choose an easier level if form slips."
            count >= 6 -> "Try the next level if every move feels controlled and pain-free. You can switch back anytime."
            else -> "Aim for 6 comfortable sessions at this level. Move up only when every rep feels controlled and pain-free."
        }))
    }
    Text("${level.label} · $count comfortable sessions", color = muted, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(6) { i ->
            Box(Modifier.weight(1f).height(6.dp).background(if (i < count) mint else track, CircleShape))
        }
    }
    Column {
        Level.entries.forEach { option ->
            val chosen = level == option
            Row(Modifier.fillMaxWidth().selectable(chosen) { choose(option) }.heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(Modifier.height(20.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(Level.entries.size) { i ->
                        val shade = if (i > option.ordinal) track else if (chosen) mint else muted
                        Box(Modifier.width(4.dp).height((6 + i * 3).dp).background(shade, CircleShape))
                    }
                }
                Text("${option.label} · ${option.work} sec", Modifier.weight(1f), color = if (chosen) mint else ivory)
                if (chosen) Icon(Icons.Default.Check, "Selected", tint = mint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun Feedback(finish: (Effort) -> Unit) {
    Text("How did the session feel?", style = MaterialTheme.typography.headlineSmall)
    Effort.entries.forEach { value ->
        OutlinedButton(onClick = { finish(value) }, modifier = Modifier.fillMaxWidth()) { Text(value.label) }
    }
}

private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
internal fun Player(session: Session, onExit: () -> Unit, finish: (Completed) -> Unit) {
    val moves = remember(session) { session.minutes }
    var elapsed by rememberSaveable { mutableLongStateOf(0L) }
    var actual by rememberSaveable { mutableLongStateOf(0L) }
    var finished by rememberSaveable { mutableIntStateOf(0) }
    var running by rememberSaveable { mutableStateOf(true) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(view) {
        val before = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = before }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { running = false }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = SystemClock.elapsedRealtime()
        while (running && elapsed < 1_200_000) {
            delay(100)
            if (!running) break
            val now = SystemClock.elapsedRealtime()
            val before = elapsed
            elapsed = (before + now - last).coerceAtMost(1_200_000)
            last = now
            actual += elapsed - before
            for (i in (before / 60000).toInt()..minOf(19, (elapsed / 60000).toInt())) {
                val endWork = 60000L * i + session.interval(i).second * 1000L
                if (before < endWork && elapsed >= endWork) finished = finished or (1 shl i)
            }
        }
        running = false
    }
    fun exit() {
        running = false
        confirm = true
    }
    BackHandler { exit() }
    val seconds = (elapsed / 1000).toInt()
    val index = seconds / 60
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (index == moves.size) {
            Editorial(if (finished.countOneBits() == 20) "Session complete" else "Session recap")
            PhaseStrip(20, finished)
            Text("${finished.countOneBits()} / 20 moves · ${clock((actual / 1000).toInt())} elapsed")
            if (finished != 0) {
                if (finished.countOneBits() < 20) Text("Partial · No streak credit", color = muted)
                Feedback { finish(Completed(session, it, finished, (actual / 1000).toInt())) }
            }
            TextButton(onExit) { Text("Leave without saving") }
        } else {
            val (phase, work) = session.interval(index)
            val rest = seconds % 60 >= work
            val remaining = (if (rest) 60 else work) - seconds % 60
            val next = moves.getOrNull(index + 1)
            val move = if (rest) next else moves[index]
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(phase, Modifier.weight(1f), color = muted)
                Text("${clock(1200 - seconds)} left", color = muted)
            }
            PhaseStrip(index, finished)
            val title = when {
                rest -> if (session.sport == Sport.RUN) "Walk" else "Rest"
                moves[index] == Move.SINGLE && seconds % 60 >= work / 2 -> "Switch legs"
                else -> moves[index].label
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Editorial(title) }
            val interval = if (rest) 60 - work else work
            val tint = if (rest) ice else mint
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ elapsed = (index - 1) * 60000L }, Modifier.weight(1f), enabled = index > 0) { Text("Previous") }
                Box(Modifier.weight(1.5f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                        val arc = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                        drawCircle(track, style = arc)
                        val progress = (remaining - (elapsed % 1000) / 1000f) / interval
                        drawArc(tint, -90f, 360f * progress, false, style = arc)
                    }
                    Text(clock(remaining), fontSize = 36.sp, color = ivory, fontWeight = FontWeight.Light)
                }
                TextButton({ elapsed = (index + 1) * 60000L }, Modifier.weight(1f)) {
                    Text(if (rest) "Skip rest" else "Skip exercise", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { running = !running }, Modifier.weight(1f)) { Text(if (running) "Pause" else "Resume") }
                OutlinedButton(onClick = { exit() }, Modifier.weight(1f)) { Text("End") }
            }
            if (rest && next != null) Text("Up next · ${next.label}")
            key(index, rest) {
                if (move != null) Form(move)
            }
            if (!rest && next != null) Text("Next · ${next.label}", color = muted)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("End session?") },
        text = {
            if (finished != 0) TextButton({ elapsed = 1_200_000L; confirm = false }) { Text("Review & log") }
            else Text("No full moves completed yet.")
        },
        confirmButton = { TextButton(onClick = onExit) { Text("Leave") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Stay") } })
}
