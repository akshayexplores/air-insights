package dev.airinsights

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException

private const val provider = "com.google.android.apps.healthdata"
private val mint = Color(0xFF9DE7C6)
private val dark = Color(0xFF101717)
private val panel = Color(0xFF1B2627)
private val track = Color(0xFF344446)
private val purple = Color(0xFFBDABFF)
private val muted = Color(0xFFB6C7C8)
private val timeFormat = DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault())
private val dateFormat = DateTimeFormatter.ofPattern("EEE, d MMM").withZone(ZoneId.systemDefault())

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    private val request = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { refresh++ }

    override fun onResume() {
        super.onResume()
        refresh++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = mint, onPrimary = dark, background = dark, surface = panel,
                onBackground = Color(0xFFF1F8F7), onSurface = Color(0xFFF1F8F7),
                onSurfaceVariant = muted,
            )) {
                val rationale = intent.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
                    intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE
                val status = HealthConnectClient.getSdkStatus(this, provider)
                var data by remember { mutableStateOf<Snapshot?>(null) }
                var error by remember { mutableStateOf(false) }
                var busy by remember { mutableStateOf(false) }
                LaunchedEffect(refresh, status) {
                    if (rationale || status != HealthConnectClient.SDK_AVAILABLE) return@LaunchedEffect
                    busy = true
                    error = false
                    try {
                        data = HealthConnectClient.getOrCreate(this@MainActivity, provider).snapshot()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        data = null
                        error = true
                    } finally {
                        busy = false
                    }
                }
                Scaffold { inset ->
                    Column(
                        Modifier.fillMaxSize().padding(inset).verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text("Air Insights", style = MaterialTheme.typography.headlineLarge)
                        when {
                            rationale -> Text("Air Insights reads sleep, exercise and heart-rate records from Health Connect and displays them on this phone. It does not upload or retain a copy of your records.")
                            status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                                Text("Install or update Health Connect to see your Fitbit data.")
                                Button(onClick = {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$provider")))
                                }) { Text("Open Health Connect listing") }
                            }
                            status != HealthConnectClient.SDK_AVAILABLE -> Text("Health Connect is unavailable on this device or profile.")
                            else -> {
                                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (error) Text("Health Connect couldn’t be read. Check your permissions and try again.")
                                val snapshot = data
                                if (snapshot != null && !snapshot.granted.containsAll(permissions)) {
                                    Button(onClick = { request.launch(permissions - snapshot.granted) }) {
                                        Text("Allow Health Connect access")
                                    }
                                }
                                if (snapshot != null) {
                                    SleepCard(snapshot.sleep, sleepPermission in snapshot.granted)
                                    WorkoutCard(snapshot)
                                }
                                OutlinedButton(enabled = !busy, onClick = { refresh++ }) { Text("Refresh") }
                                Text("Google Health · Latest records on this phone", color = muted,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class Stage(val label: String, val color: Color)

private fun stage(type: Int): Stage = when (type) {
    SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED,
    SleepSessionRecord.STAGE_TYPE_OUT_OF_BED -> Stage("Awake", Color(0xFFFFBF8B))
    SleepSessionRecord.STAGE_TYPE_LIGHT -> Stage("Light", Color(0xFF77CCFF))
    SleepSessionRecord.STAGE_TYPE_DEEP -> Stage("Deep", Color(0xFF9B9FFF))
    SleepSessionRecord.STAGE_TYPE_REM -> Stage("REM", purple)
    SleepSessionRecord.STAGE_TYPE_SLEEPING -> Stage("Asleep, stage unspecified", mint)
    else -> Stage("Unknown", Color(0xFF829395))
}

@Composable
private fun SleepCard(record: SleepSessionRecord?, allowed: Boolean) = MetricCard("Sleep") {
    if (record == null) {
        Text(if (allowed) "No recent sleep from Google Health. Sync your Fitbit and refresh."
        else "Allow sleep access to see your last night.")
        return@MetricCard
    }
    Text(dateFormat.format(record.endTime), color = muted)
    Text(elapsed(record.startTime, record.endTime), style = MaterialTheme.typography.headlineMedium)
    Text("Sleep session", color = muted)
    val stages = record.stages.sortedBy { it.startTime }
    if (stages.isEmpty()) {
        Text("Google Health shared the session without sleep stages.", color = muted)
    } else {
        val totals = stages.groupBy { stage(it.stage) }.mapValues { (_, parts) ->
            parts.sumOf { Duration.between(it.startTime, it.endTime).seconds }
        }
        val description = totals.entries.joinToString(", ") { "${it.key.label} ${durationLabel(it.value)}" }
        Canvas(Modifier.fillMaxWidth().height(42.dp).semantics {
            contentDescription = "Sleep stages: $description. Gray gaps represent times without stage data."
        }) {
            drawRect(track)
            stages.forEach {
                val left = position(it.startTime, record.startTime, record.endTime) * size.width
                val right = position(it.endTime, record.startTime, record.endTime) * size.width
                if (right > left) drawRect(stage(it.stage).color, Offset(left, 0f), Size(right - left, size.height))
            }
        }
        TimeLabels(record.startTime, record.endTime)
        totals.forEach { (stage, seconds) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(stage.label, color = stage.color)
                Text(durationLabel(seconds))
            }
        }
    }
    if (stages.isEmpty()) TimeLabels(record.startTime, record.endTime)
}

@Composable
private fun WorkoutCard(data: Snapshot) = MetricCard("Workout") {
    val record = data.exercise
    if (record == null) {
        Text(if (exercisePermission in data.granted)
            "No recent workout from Google Health. Sync a completed workout and refresh."
        else "Allow exercise access to see your latest workout.")
        return@MetricCard
    }
    Text(record.title?.takeIf { it.isNotBlank() } ?: exerciseLabel(record.exerciseType),
        style = MaterialTheme.typography.titleLarge)
    Text(dateFormat.format(record.startTime), color = muted)
    Text(elapsed(record.startTime, record.endTime), style = MaterialTheme.typography.headlineMedium)
    val samples = data.heart
    if (samples.isEmpty()) {
        Text(if (heartPermission in data.granted) "No heart-rate samples were shared for this workout."
        else "Allow heart-rate access to see the workout chart.", color = muted)
        TimeLabels(record.startTime, record.endTime)
        return@MetricCard
    }
    val min = samples.minOf { it.beatsPerMinute }
    val max = samples.maxOf { it.beatsPerMinute }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Heart rate", color = mint)
        Text("$min–$max bpm", color = muted)
    }
    HeartChart(samples, record, min, max)
    TimeLabels(record.startTime, record.endTime)
    Text("${samples.size} heart-rate samples", color = muted, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun HeartChart(samples: List<HeartRateRecord.Sample>, record: ExerciseSessionRecord, min: Long, max: Long) {
    Canvas(Modifier.fillMaxWidth().height(120.dp).semantics {
        contentDescription = "Workout heart-rate timeline. Minimum $min, maximum $max beats per minute."
    }) {
        repeat(3) { i ->
            val y = size.height * i / 2
            drawLine(track, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        val low = min - 5
        val range = max - low + 5
        fun point(sample: HeartRateRecord.Sample) = Offset(
            position(sample.time, record.startTime, record.endTime) * size.width,
            size.height * (1f - (sample.beatsPerMinute - low).toFloat() / range),
        )
        samples.zipWithNext().forEach { (a, b) ->
            if (Duration.between(a.time, b.time).seconds <= 60) {
                drawLine(mint, point(a), point(b), strokeWidth = 2.dp.toPx())
            }
        }
        samples.forEach { drawCircle(mint, radius = 1.5.dp.toPx(), center = point(it)) }
    }
}

@Composable
private fun MetricCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = panel)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = mint)
            content()
        }
    }
}

@Composable
private fun TimeLabels(start: Instant, end: Instant) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(timeFormat.format(start), color = muted)
        Text(timeFormat.format(end), color = muted)
    }
}

private fun position(time: Instant, start: Instant, end: Instant): Float =
    (Duration.between(start, time).toMillis().toFloat() /
        Duration.between(start, end).toMillis().coerceAtLeast(1)).coerceIn(0f, 1f)

private fun elapsed(start: Instant, end: Instant): String = durationLabel(Duration.between(start, end).seconds)

private fun durationLabel(seconds: Long): String {
    if (seconds < 60) return "<1 min"
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} hr ${minutes % 60} min"
}

private fun exerciseLabel(type: Int) = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"
    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
    else -> "Exercise session"
}
