package dev.airinsights

import android.content.Intent
import android.net.Uri
import java.time.LocalDate
import kotlinx.coroutines.delay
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import android.appwidget.AppWidgetManager
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException

private const val provider = "com.google.android.apps.healthdata"
internal val mint = Color(0xFF85EBC6)
internal val dark = Color(0xFF0C1216)
internal val panel = Color(0xFF172126)
internal val track = Color(0xFF2C3A40)
internal val purple = Color(0xFFBDABFF)
internal val muted = Color(0xFFB6C7C8)
internal val timeFormat = DateTimeFormatter.ofPattern("h:mm a").withZone(ZoneId.systemDefault())
internal val dateFormat = DateTimeFormatter.ofPattern("EEE, d MMM").withZone(ZoneId.systemDefault())

class MainActivity : ComponentActivity() {
    private var refresh by mutableIntStateOf(0)
    private var widgetRoute by mutableStateOf<String?>(null)
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetRoute = if (intent.action == widgetAction) intent.getStringExtra(widgetRouteKey) else null
        refresh++
    }
    internal val request = registerForActivityResult(
        PermissionController.createRequestPermissionResultContract()
    ) { refresh++ }

    override fun onResume() {
        super.onResume()
        refresh++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.action == widgetAction) widgetRoute = intent.getStringExtra(widgetRouteKey)
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = mint, onPrimary = dark, background = dark, surface = panel,
                onBackground = Color(0xFFF1F8F7), onSurface = Color(0xFFF1F8F7),
                onSurfaceVariant = muted,
            )) {
                val rationale = intent.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
                    (android.os.Build.VERSION.SDK_INT >= 29 && intent.action == Intent.ACTION_VIEW_PERMISSION_USAGE)
                val status = remember(refresh) { HealthConnectClient.getSdkStatus(this, provider) }
                var data by remember { mutableStateOf<Snapshot?>(null) }
                var error by remember { mutableStateOf(false) }
                var busy by remember { mutableStateOf(false) }
                var backgroundAvailable by remember { mutableStateOf(false) }
                LaunchedEffect(refresh, status) {
                    if (rationale || status != HealthConnectClient.SDK_AVAILABLE) return@LaunchedEffect
                    busy = true
                    error = false
                    try {
                        val client = HealthConnectClient.getOrCreate(this@MainActivity, provider)
                        backgroundAvailable = runCatching { client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE }.getOrDefault(false)
                        data = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { client.snapshot() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        data = null
                        error = true
                    } finally {
                        busy = false
                    }
                }
                if (rationale) {
                    Text("Air Insights reads sleep, exercise, steps, breathing rate, heart rate, resting pulse and HRV. Optional readings include blood pressure, oxygen saturation, VO₂ max, body temperature, lean mass and workout distance. With background access, home-screen widgets update without opening the app. Logs and saved comparisons stay on this phone.",
                        Modifier.safeDrawingPadding().padding(24.dp), color = MaterialTheme.colorScheme.onBackground)
                    return@MaterialTheme
                }
                var today by remember { mutableStateOf(LocalDate.now()) }
                LaunchedEffect(refresh) {
                    while (true) {
                        if (today != LocalDate.now()) {
                            today = LocalDate.now()
                            refresh++
                        }
                        delay(30_000)
                    }
                }
                Dashboard(data ?: Snapshot(), today, busy, widgetRoute, { widgetRoute = null }) {
                    when {
                        status == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                            Text("Install or update Health Connect to see your shared readings.")
                            Button(onClick = {
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$provider")))
                            }) { Text("Open Health Connect listing") }
                        }
                        status != HealthConnectClient.SDK_AVAILABLE -> Text("Health Connect is unavailable on this device or profile.")
                        else -> {
                            if (error) Text("Couldn’t read Health Connect. Check permissions and refresh.")
                            val snapshot = data
                            if (snapshot != null && snapshot.missing.isNotEmpty()) {
                                Text("Couldn’t read ${snapshot.missing.joinToString()}. Try Refresh.")
                            }
                            if (snapshot != null && !snapshot.granted.containsAll(corePermissions.keys)) {

                                Button(onClick = { request.launch(corePermissions.keys - snapshot.granted) }) {
                                    Text("Allow Health Connect access")
                                }
                            }
                            if (snapshot != null && Extra.entries.any { it.permission !in snapshot.granted }) {

                                OutlinedButton({ request.launch(Extra.entries.map { it.permission }.toSet() - snapshot.granted) }) {
                                    Text("Choose extra readings")
                                }
                            }
                            WidgetControls(backgroundAvailable, snapshot?.granted?.contains(backgroundRead) == true) {
                                request.launch(setOf(backgroundRead))
                            }
                            Row {
                                OutlinedButton(enabled = !busy, onClick = { refresh++ }) { Text("Refresh") }
                                TextButton(onClick = {
                                    startActivity(Intent(HealthConnectClient.ACTION_HEALTH_CONNECT_SETTINGS))
                                }) { Text("Permissions") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutCard(data: Snapshot, record: ExerciseSessionRecord?) = MetricCard("Workout", Help("Workout details", "Elevated minutes are 25 bpm or more above reference. Session scores don’t add up to day strain. After uses complete minutes in the next three minutes. Continued movement affects the comparison.")) {
    if (record == null) {
        Text(if (exercisePermission in data.granted)
            "No recent workout in Health Connect. Sync a completed workout and refresh."
        else "Allow exercise access to see your latest workout.")
        return@MetricCard
    }
    Text(record.title?.takeIf { it.isNotBlank() } ?: exerciseLabel(record.exerciseType),
        style = MaterialTheme.typography.titleLarge)
    Text(elapsed(record.startTime, record.endTime), style = MaterialTheme.typography.headlineMedium)
    data.workoutMeters[record.metadata.id]?.takeIf { it > 0 }?.let {
        Text("%.2f km · recorded segments".format(it / 1000.0), color = ice)
    }
    val samples = data.exerciseHeart[record.metadata.id].orEmpty()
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
    val minutePulse = samples.groupBy { it.time.epochSecond / 60 }
        .values.map { group -> group.map { it.beatsPerMinute }.average().toInt() }
    val day = record.startTime.day()
    val pulse = signal(data.resting, day)
    val load = loadFor(minutePulse, pulse.baseline ?: pulse.value)
    if (load.score != null) {
        HorizontalDivider(color = track)
        Text("Workout strain   %.1f / 21".format(load.score), style = MaterialTheme.typography.titleLarge)
        Proportion("Elevated", "${load.elevated}/${load.samples} min", load.elevated.toFloat()/load.samples, amber)
    }
    val finish = samples.filter { it.time >= record.endTime.minusSeconds(60) }
    val after = data.pulseRange(record.endTime,record.endTime.plusSeconds(180))
    if (finish.isNotEmpty() && after.size >= 2) {
        val before = finish.map { it.beatsPerMinute }.average().toInt()
        val later = after.map { it.bpm }.average().toInt()
        Text("Final minute   $before bpm   →   After   $later bpm")

    }
    Text("Avg ${samples.map { it.beatsPerMinute }.average().toInt()} bpm · ${samples.size} readings", color = muted)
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
internal fun MetricCard(title: String, help: Help? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = panel)) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = if (help == null) 18.dp else 4.dp)
            .heightIn(min = 50.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = mint)
            if (help != null) Explain(help)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun TimeLabels(start: Instant, end: Instant) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(timeFormat.format(start), color = muted)
        Text(timeFormat.format(end), color = muted)
    }
}

internal fun position(time: Instant, start: Instant, end: Instant): Float =
    (Duration.between(start, time).toMillis().toFloat() /
        Duration.between(start, end).toMillis().coerceAtLeast(1)).coerceIn(0f, 1f)

private fun elapsed(start: Instant, end: Instant): String = durationLabel(Duration.between(start, end).seconds)

internal fun durationLabel(seconds: Long): String {
    if (seconds == 0L) return "0 min"
    if (seconds < 60) return "<1 min"
    val minutes = seconds / 60
    return if (minutes < 60) "$minutes min" else "${minutes / 60} hr ${minutes % 60} min"
}

internal fun exerciseLabel(type: Int) = when (type) {
    ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "Run"
    ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "Walk"
    ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "Cycling"
    ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "Strength training"
    ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "Hike"
    ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "Yoga"
    else -> "Exercise session"
}

@Composable
internal fun WidgetControls(available: Boolean, granted: Boolean, ask: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val manager = AppWidgetManager.getInstance(context)
    MetricCard("Home screen", Help("Widget privacy","Anyone who can see your home screen can see your scores. Air Insights stores recovery, sleep, strain, readiness, scene and refresh time on this phone. The time is when Air Insights read Health Connect. Your tracker may have synced earlier. Background refresh reads sleep and heart data for installed widgets. Android may delay updates.")) {
        if (manager.isRequestPinAppWidgetSupported) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetKind.entries.forEach { kind ->
                    OutlinedButton({
                        if (!manager.requestPinAppWidget(kind.provider(context),null,null)) {
                            android.widget.Toast.makeText(context,"Long-press your home screen and choose Widgets.",android.widget.Toast.LENGTH_LONG).show()
                        }
                    },Modifier.weight(1f),contentPadding = PaddingValues(horizontal = 4.dp)) { Text("+ ${kind.label}",style = MaterialTheme.typography.labelMedium) }
                }
            }
        } else Text("Long-press Home → Widgets → Air Insights",color = muted)
        val synced = ScoreWidgets.read(context)?.time
        if (synced != null) Text("Scores updated · ${timeFormat.format(synced)}", color = muted)
        if (available && !granted) Button(ask) { Text("Allow background refresh") }
        Text(if (available && granted) "Hourly refresh requested" else "Refreshes when you open Air Insights", color = muted)
    }
}
