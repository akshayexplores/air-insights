package dev.airinsights

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal val dayLabel = DateTimeFormatter.ofPattern("EEE, d MMM")
private val pages = listOf("Today", "Train", "Calendar", "Insights")

@Composable
internal fun Dashboard(data: Snapshot, today: LocalDate, busy: Boolean,
    widgetRoute: String? = null, consumed: () -> Unit = {}, access: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("training", Context.MODE_PRIVATE) }
    val start = remember {
        prefs.getString("start", null)?.let(LocalDate::parse) ?: today.also {
            prefs.edit().putString("start", it.toString()).apply()
        }
    }
    val log = remember {
        mutableStateMapOf<LocalDate, Completed>().apply {
            prefs.all.forEach { (key, raw) ->
                if (key.startsWith("done:")) Completed.decode(raw.toString())?.let {
                    put(LocalDate.parse(key.removePrefix("done:")), it)
                }
            }
        }
    }
    var sport by remember { mutableStateOf(Sport.valueOf(prefs.getString("sport", "BODY")!!)) }
    val prefix = if (sport == Sport.BODY) "" else "${sport.name}:"
    var level by remember(sport) { mutableStateOf(Level.valueOf(prefs.getString(prefix + "level", "MODERATE")!!)) }
    var energy by remember(today) { mutableStateOf(prefs.getString("energy:$today", null)?.let(Energy::valueOf)) }
    val energyLog = remember(today, energy) {
        (0L..27L).mapNotNull {
            val date = today.minusDays(it)
            prefs.getString("energy:$date", null)?.let { value -> date to Energy.valueOf(value) }
        }.toMap()
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable(today) { mutableStateOf(today) }
    var detail by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable(today) { mutableStateOf(today) }
    var active by rememberSaveable { mutableStateOf<Session?>(null) }
    var startedOn by rememberSaveable { mutableStateOf(today) }
    var work by remember(sport) { mutableIntStateOf(prefs.getInt(prefix + "work", level.work)) }
    var custom by remember(sport) { mutableStateOf(prefs.getString(prefix + "moves", null)?.split(",")?.map(Move::valueOf) ?: sport.drills(level)) }
    var goal by remember { mutableIntStateOf(prefs.getInt("goal", 480)) }
    val days = remember(data, today, goal) { data.days(today, goal) }
    val now = days.getValue(today)
    val readiness = ReadinessBreakdown(now.recovery,now.load.score,energy)
    val sessions = remember(days) {
        days.mapNotNull { (date, day) -> day.night?.asleep?.let { date to it.toDouble() } }.toMap()
    }
    val sleep = signal(sessions, today)
    val lowDays = energyLog.count { (d, e) -> d >= today.minusDays(6) && e == Energy.LOW }
    var restDay by remember(today) { mutableStateOf(prefs.getString("restDay", null) == today.toString()) }
    val (reason, focus) = outlook(now, start, energy, lowDays, sleep, restDay)
    var easier by rememberSaveable(today, reason) { mutableStateOf(reason != null) }
    val planned = Session(level, easier, work, sport, custom)
    LaunchedEffect(data.readAt, today, goal, energy, restDay) {
        val time = data.readAt ?: return@LaunchedEffect
        if (time.day() == today) kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ScoreWidgets.publish(context.applicationContext, WidgetReading.from(now,focus.scene,time,energy))
        }
    }
    val done = log[today]
    val stats = streak(log, today)
    fun save(day: LocalDate, completed: Completed?) {
        if (completed == null) log.remove(day) else log[day] = completed
        prefs.edit().putString("done:$day", completed?.encode()).apply()
    }
    fun navigate(index: Int) {
        detail = ""
        if (index == 2) selected = today
        page = index
    }
    fun show(metric: Metric, day: LocalDate = today) {
        date = day
        detail = metric.name
    }
    LaunchedEffect(widgetRoute) {
        if (widgetRoute != null) {
            navigate(0)
            if (widgetRoute == readinessRoute) detail = "Readiness"
            Metric.entries.take(3).find { it.name == widgetRoute }?.let { show(it) }
            consumed()
        }
    }
    active?.let { session ->
        Surface(Modifier.fillMaxSize(), color = dark, contentColor = ivory) {
            Player(session, onExit = { active = null }) { entry ->
                save(startedOn, entry)
                active = null
                navigate(2)
                selected = startedOn
            }
        }
        return
    }
    BackHandler(detail.isNotEmpty() || page != 0) {
        if (detail.isNotEmpty()) detail = "" else navigate(0)
    }
    val metric = Metric.entries.find { it.name == detail }
    val home = page == 0 && detail.isEmpty()
    val hue = when {
        metric == Metric.SLEEP -> Color(0xFF24534E)
        metric == Metric.STRAIN || page == 1 && detail.isEmpty() -> Color(0xFF533D31)
        metric == Metric.HRV || detail == "Energy" -> Color(0xFF483561)
        detail == "Fitness age" -> Color(0xFF294B56)
        else -> focus.scene.tint
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(dark)) {
        val topSpace = (maxHeight * .032f).coerceIn(16.dp, 32.dp)
        val landscapeGap = (maxHeight * .245f - topSpace).coerceAtLeast(48.dp)
        val scroll = rememberSaveable(page, detail, saver = androidx.compose.foundation.ScrollState.Saver) {
            androidx.compose.foundation.ScrollState(0)
        }
        if (home) {
            androidx.compose.animation.Crossfade(focus.scene, animationSpec = androidx.compose.animation.core.tween(850), label = "Landscape") { scene ->
                Image(painterResource(scene.image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to dark.copy(.30f), .36f to Color.Transparent, .46f to dark.copy(.22f),
                .60f to dark.copy(.78f), .91f to dark.copy(.97f), 1f to dark)))
            Box(Modifier.fillMaxSize().background(dark.copy((scroll.value / 550f).coerceIn(0f, .77f))))
        } else Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to hue, .42f to dark, 1f to dark)))
        Scaffold(containerColor = Color.Transparent, contentColor = ivory, topBar = {
            Box(Modifier.fillMaxWidth().statusBarsPadding().padding(top = if (home) topSpace else 10.dp)
                .padding(horizontal = 20.dp).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                if (detail.isNotEmpty()) IconButton({ detail = "" }, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back")
                } else IconButton({ navigate(2) }, Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.Default.DateRange, "Open training calendar", Modifier.size(22.dp))
                }
                if (home) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("AIR INSIGHTS", letterSpacing = 3.sp, fontSize = 16.sp)
                    Text(today.format(dayLabel), style = MaterialTheme.typography.labelSmall, color = ivory.copy(.8f))
                }
                else Text(metric?.title ?: detail.ifEmpty { pages[page] }, style = MaterialTheme.typography.titleMedium)
                if (metric != null) Explain(metric.guide(days[date] ?: now), Modifier.align(Alignment.CenterEnd))
                if (detail.isEmpty()) IconButton({ detail = "Health Connect" }, Modifier.align(Alignment.CenterEnd)) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.Settings, "Health Connect settings", Modifier.size(21.dp))
                }
            }
        }, bottomBar = {
            if (detail.isEmpty()) Dock(page, ::navigate)
        }) { padding ->
            key(page, detail) {
                Column(Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(scroll)
                    .padding(horizontal = 20.dp).padding(top = if (home) 20.dp else 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when {
                        metric != null -> {
                            val reading = days[date] ?: now
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                IconButton({ date = date.minusDays(1) }, enabled = date.minusDays(1) in days) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day")
                                }
                                TextButton({ date = today }) { Text(if (date == today) "Today" else date.format(dayLabel)) }
                                IconButton({ date = date.plusDays(1) }, enabled = date < today) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day")
                                }
                            }
                            MetricView(metric, reading, days, data, goal, {
                                goal = it
                                prefs.edit().putInt("goal", goal).apply()
                            }) { date = it }
                            if (metric == Metric.SLEEP) LinkRow("Sleep patterns", "28 nights") { detail = "Sleep patterns" }
                            if (metric.get(reading) == null) LinkRow("Check data access") { detail = "Health Connect" }
                        }
                        detail == "Fitness age" -> {
                            FitnessAge(data, today) { detail = "Health Connect" }
                            VitalTrends(days,today)
                        }
                        detail == "Reset" -> ResetBreak()
                        detail == "Sleep patterns" -> SleepLab(data, days, date, goal)
                        detail == "Performance" -> Performance(data, days, today, log)
                        detail == "Journal" -> Journal(today, days)
                        detail == "Health monitor" -> {
                            Signals(data, now)
                            LinkRow("Data access") { detail = "Health Connect" }
                        }
                        detail == "Health Connect" -> {
                            Editorial("On this phone")
                            Text("Sync your tracker app with Health Connect, then refresh.", color = muted)
                            access()
                            (corePermissions + Extra.entries.associate { it.permission to it.title }).forEach { (permission, name) ->
                                Row {
                                    Text(name, Modifier.weight(1f))
                                    if (permission in data.granted) Icon(Icons.Default.Check,"Allowed", tint = mint)
                                    else Text("Off", color = muted)
                                }
                            }
                        }
                        detail == "Readiness" -> ReadinessDetails(readiness, now) { show(it) }
                        detail == "Daily outlook" -> {
                            Horizon(focus.scene.accent)
                            Editorial(focus.headline)
                            Text(focus.note)
                            if (reason != null && reason != focus.note) Text(reason, color = muted)
                            LinkRow("Training", planned.title) { navigate(1) }
                            VitalsList(now, days) { show(it) }
                        }
                        detail == "Energy" -> {
                            Editorial("Your weekly rhythm")
                            LinkRow("One-minute reset", "Breathing") { detail = "Reset" }
                            Trends(today, sessions, sleep, now.resting, now.hrv, energyLog)
                            EnergyPattern(sessions, energyLog)
                        }
                        detail == "Customize" -> Customize(planned, log.values) { changed ->
                            level = changed.level
                            work = changed.work
                            custom = changed.custom
                            prefs.edit().putString(prefix + "level", level.name).putInt(prefix + "work", work)
                                .putString(prefix + "moves", custom.joinToString(",") { it.name }).apply()
                        }
                        home -> {
                            Rings(now) { show(it) }
                            Box(Modifier.fillMaxWidth().heightIn(min = landscapeGap), contentAlignment = Alignment.Center) {
                                Readiness(readiness.score) { detail = "Readiness" }
                            }
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FocusHero(focus, showCategory = now.recovery == null) { detail = "Daily outlook" }
                                if (data.granted.isEmpty() && !busy) {
                                    OutlinedButton({ detail = "Health Connect" }) { Text("Connect health data") }
                                }
                                Button({
                                    when {
                                        restDay -> detail = "Reset"
                                        done?.complete == true -> navigate(2)
                                        else -> { startedOn = today; active = planned }
                                    }
                                },
                                    colors = ButtonDefaults.buttonColors(containerColor = focus.scene.accent)) {
                                    Text(if (restDay) "One-minute reset" else if (done?.complete == true) "Session complete" else "Start session")
                                }
                                Text("${stats.current} day streak", Modifier.clickable { navigate(2) }.padding(10.dp), color = muted)
                                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = track)
                                Text("Energy")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Energy.entries.forEach { option ->
                                        FilterChip(energy == option, {
                                            energy = if (option == energy) null else option
                                            prefs.edit().putString("energy:$today", energy?.name).apply()
                                        }, { Text(option.label) })
                                    }
                                }

                                Spacer(Modifier.height(14.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Rest for today",Modifier.weight(1f))
                                    Switch(restDay, {
                                        restDay = it
                                        prefs.edit().putString("restDay", if (it) today.toString() else null).apply()
                                    })
                                }
                                if (restDay) Text("Rest days don’t count toward streaks.", color = muted)
                                LinkRow("Journal", "Log habits") { detail = "Journal" }
                            }
                        }
                        page == 1 -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Editorial("Choose your sport", Modifier.weight(1f))
                                IconButton({ detail = "Customize" }) {
                                    Icon(painterResource(R.drawable.workout_settings), "Workout settings", tint = muted, modifier = Modifier.size(21.dp))
                                }
                            }
                            SportPicker(sport) {
                                sport = it
                                prefs.edit().putString("sport", it.name).apply()
                            }
                            if (done != null) CompletedCard(done) { save(today, null) }
                            if (done?.complete != true) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    FilterChip(!easier, { easier = false }, { Text(if (sport == Sport.BODY) "Strength" else "Practice") })
                                    FilterChip(easier, { easier = true }, { Text("Easy") })
                                    if (reason != null) {
                                        Spacer(Modifier.weight(1f))
                                        Explain(Help("Why easy today?", reason))
                                    }
                                }
                                if (done != null) Text("Logging another session replaces today's partial entry.", color = muted)
                                SessionGuide(planned, { startedOn = today; active = planned }) { save(today, Completed(planned, it)) }
                            }
                        }
                        page == 2 -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                                for ((label, value) in listOf("Streak" to stats.current, "Best" to stats.best, "Last 7 days" to stats.week)) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Editorial(value.toString())
                                        Text(label, color = muted, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                            CalendarGrid(start, today, selected, log, planned) { selected = it }
                            val entry = log[selected]
                            val plan = entry?.session ?: if (selected == today) planned else planned.copy(light = !strengthDay(start, selected))
                            Editorial(selected.format(dayLabel))
                            energyLog[selected]?.let { Text("Energy · ${it.label}", color = muted) }
                            when {
                                entry != null -> CompletedCard(entry) { save(selected, null) }
                                selected < start -> Text("Plan starts ${start.format(dayLabel)}.", color = muted)
                                selected < today -> key(selected) {
                                    var logging by remember { mutableStateOf(false) }
                                    Text("No log · ${plan.title}")
                                    if (logging) Feedback { save(selected, Completed(plan, it)) }
                                    else OutlinedButton({ logging = true }) { Text("Log completed plan · 20 min") }
                                }
                                selected == today -> Button({ navigate(1) }) { Text("View session") }
                                else -> Text("Planned · ${plan.title} · 20 min")
                            }
                            days[selected]?.let { day ->
                                Rings(day) { show(it, selected) }
                                LinkRow("Workouts", day.exerciseMinutes?.let { "$it min" } ?: "—") { show(Metric.WORKOUT, selected) }
                            }
                            if (selected >= start) Exercises(plan)
                        }
                        else -> {
                            Rhythm(today, days, energyLog) {
                                navigate(2)
                                selected = it
                            }
                            HorizontalDivider(color = track)
                            ExploreGrid {
                                date = today
                                detail = if (it == "Energy & sleep") "Energy" else it
                            }
                            data.workouts.firstOrNull { it.startTime.day() in days }?.let { latest ->
                                LinkRow("Latest workout", dateFormat.format(latest.startTime)) { show(Metric.WORKOUT, latest.startTime.day()) }
                            }
                            data.nights.keys.filter { it in days }.maxOrNull()?.let { latest ->
                                if (latest != today) LinkRow("Latest sleep", latest.format(dayLabel)) { show(Metric.SLEEP, latest) }
                            }
                            VitalsList(now, days) { show(it) }
                            LinkRow("Health Connect", "Permissions") { detail = "Health Connect" }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Dock(page: Int, select: (Int) -> Unit) {
    Surface(Modifier.navigationBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
        shape = RoundedCornerShape(44.dp), color = Color(0xEE252B31),
        border = androidx.compose.foundation.BorderStroke(1.dp, ivory.copy(.09f))) {
        Row(Modifier.fillMaxWidth().padding(6.dp)) {
            pages.forEachIndexed { i, title ->
                val color = if (page == i) ivory else Color(0xFFAFB7BE)
                Column(Modifier.weight(1f).clip(CircleShape).clickable { select(i) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    DockSymbol(i, color)
                    Text(title, fontSize = 12.sp, lineHeight = 18.sp, color = color)
                    Box(Modifier.width(16.dp).height(2.dp).background(if (page == i) mint else Color.Transparent))
                }
            }
        }
    }
}

@Composable
private fun Customize(plan: Session, log: Collection<Completed>, change: (Session) -> Unit) {
    Editorial(plan.sport.label, help = Help("Preset changes", "A preset replaces all five drills and the interval length. Changes save automatically. Easy days keep their own routine."))
    Stats("Work" to "${plan.work}s", "Rest" to "${60-plan.work}s")
    Slider(plan.work.toFloat(), { change(plan.copy(work = it.roundToInt())) }, valueRange = 20f..45f, steps = 4)
    var swap by rememberSaveable { mutableIntStateOf(-1) }
    Column {
        plan.custom.forEachIndexed { index, move ->
            LinkRow(move.label, "Swap") { swap = index }
        }
    }
    if (swap >= 0) AlertDialog(onDismissRequest = { swap = -1 }, title = { Text("Replace ${plan.custom[swap].label}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                plan.sport.options.filter { it != plan.custom[swap] }.forEach { move ->
                    TextButton({
                        change(plan.copy(custom = plan.custom.toMutableList().also { it[swap] = move }))
                        swap = -1
                    }) { Text(move.label) }
                }
            }
        }, confirmButton = { TextButton({ swap = -1 }) { Text("Cancel") } })
    Levels(plan.sport, plan.level, log) { change(Session(it, plan.light, sport = plan.sport)) }
}
@Composable
private fun CompletedCard(entry: Completed, undo: () -> Unit) {
    var confirm by remember(entry) { mutableStateOf(false) }
    MetricCard((if (entry.complete) "Completed" else "Partial") + " · ${entry.progress}/20 moves · ${entry.duration/60}m ${entry.duration%60}s") {
        Text("${entry.session.sport.label} · ${entry.session.title}", style = MaterialTheme.typography.titleLarge)
        Text("${if (entry.session.light) "Recovery" else entry.session.level.label} · ${entry.effort.label}")
        TextButton(onClick = { confirm = true }) { Text("Undo completion") }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Remove this session?") },
        confirmButton = { TextButton(onClick = { confirm = false; undo() }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}

@Composable
private fun CalendarGrid(
    start: LocalDate, today: LocalDate, selected: LocalDate, log: Map<LocalDate, Completed>,
    planned: Session, select: (LocalDate) -> Unit,
) {
    val month = YearMonth.from(selected)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(onClick = { select(month.minusMonths(1).atDay(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
        Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = { select(month.plusMonths(1).atDay(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
    }
    val offset = month.atDay(1).dayOfWeek.value - 1
    Column {
        Row {
            "MTWTFSS".forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Text(it.toString(), color = muted) } }
        }
        repeat((offset + month.lengthOfMonth() + 6) / 7) { row ->
            Row {
                repeat(7) { col ->
                    val number = row * 7 + col - offset + 1
                    if (number !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else {
                        val day = month.atDay(number)
                        val picked = day == selected
                        val light = if (day == today) planned.light else !strengthDay(start, day)
                        val state = when {
                            log[day]?.complete == true -> "Completed"
                            day in log -> "Partial"
                            day < today -> "No log"
                            light -> "Easy"
                            else -> "Practice"
                        }
                        Column(Modifier.weight(1f).height(44.dp).clip(MaterialTheme.shapes.medium)
                            .background(if (picked) track else Color.Transparent)
                            .semantics { contentDescription = "$day, $state" }.clickable { select(day) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(number.toString(), color = if (day == today) mint else MaterialTheme.colorScheme.onBackground,
                                fontWeight = if (picked || day == today) FontWeight.Bold else FontWeight.Normal)
                            if (log[day]?.complete == true) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = mint)
                            else Box(Modifier.padding(top = 4.dp).size(6.dp).background(
                                when { day in log -> amber; day < today -> track; light -> purple; else -> mint }, CircleShape))
                        }
                    }
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Practice", color = mint)
        Text("Easy", color = purple)
        Icon(Icons.Default.Check, "Done", Modifier.size(18.dp), tint = mint)
        Text("${log.count { (date, item) -> YearMonth.from(date) == month && item.complete }} done")
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { select(today) }) { Icon(Icons.Default.Refresh, "Jump to today") }
    }
}
