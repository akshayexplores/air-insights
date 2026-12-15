package dev.airinsights

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Target(val label: String, val expected: Boolean?) {
    YES("Yes", true), NO("No", false), TRACK("Just track", null)
}

private enum class Actual(val label: String, val answer: Boolean?) {
    YES("Yes", true), NO("No", false), SKIP("Skip", null)
}

private enum class Feedback(val label: String, val tint: Color) {
    PENDING("", track), MET("On target", mint), DIFFERENT("Off target", amber),
    TRACKED("Logged", ice), SKIPPED("Skipped", muted)
}

private fun Target.feedback(actual: Actual?) = when {
    actual == null -> Feedback.PENDING
    actual == Actual.SKIP -> Feedback.SKIPPED
    expected == null -> Feedback.TRACKED
    expected == actual.answer -> Feedback.MET
    else -> Feedback.DIFFERENT
}

private data class Guide(val target: Target, val question: String)

private val guides = linkedMapOf(
    "Caffeine after 2 pm" to Guide(Target.NO, "Did you have caffeine after 2 pm, including coffee, tea or an energy drink?"),
    "Screens in bed" to Guide(Target.NO, "Did you look at a phone, tablet or TV in bed before trying to sleep?"),
    "Late meal" to Guide(Target.NO, "Did you eat a meal within two hours of bedtime?"),
    "Wind-down routine" to Guide(Target.YES, "Did you set aside time to unwind before bed, for example by reading or stretching?"),
    "Outdoor movement" to Guide(Target.YES, "Did you walk, run, cycle or do another activity outdoors?"),
    "Focus breaks" to Guide(Target.YES, "Did you deliberately pause between periods of focused work?"),
    "Alcohol" to Guide(Target.TRACK, "Did you have any drink containing alcohol?"),
    "Afternoon nap" to Guide(Target.TRACK, "Did you sleep for a while after noon and before your main sleep?"),
    "Heavy workload" to Guide(Target.TRACK, "Did work or study feel more demanding than on a typical day?"),
    "Evening training" to Guide(Target.TRACK, "Did you start a training session after 6 pm?"),
    "Meditation" to Guide(Target.YES, "Did you spend time on meditation, mindfulness or a guided breathing exercise?"),
    "Travel" to Guide(Target.TRACK, "Did you take a trip that changed your usual daily routine?"),
    "Feeling unwell" to Guide(Target.TRACK, "Did you feel unwell at any point during the day?"),
)
private val habits = guides.keys.toList()
private val initialHabits = habits.take(6).toSet()
private const val minimumMatches = 5

internal data class JournalGroups(val yes: List<Int>, val no: List<Int>) {
    val difference: Int? get() {
        if (minOf(yes.size, no.size) < minimumMatches) return null
        return (yes.average() - no.average()).roundToInt()
    }
}

internal data class JournalPatterns(val sleep: JournalGroups, val recovery: JournalGroups)

// Responses describe the preceding day, while nights are indexed by wake date.
// Today's entry has no matching outcome until tomorrow. Missing is never treated as "no".
internal fun journalPatterns(
    today: LocalDate, entries: Map<LocalDate, Boolean>, days: Map<LocalDate, Daily>,
): JournalPatterns {
    val matched = (1L..28L).mapNotNull { ago ->
        val date = today.minusDays(ago)
        val answer = entries[date] ?: return@mapNotNull null
        val morning = days[date.plusDays(1)] ?: return@mapNotNull null
        answer to morning
    }.groupBy({ it.first }, { it.second })
    fun groups(value: (Daily) -> Int?) = JournalGroups(
        matched[true].orEmpty().mapNotNull(value), matched[false].orEmpty().mapNotNull(value),
    )
    return JournalPatterns(groups { it.night?.asleep }, groups { it.recovery })
}

@Composable
internal fun Journal(today: LocalDate, days: Map<LocalDate, Daily>) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("journal", Context.MODE_PRIVATE) }
    var active by remember { mutableStateOf(prefs.getStringSet("active", initialHabits).orEmpty().ifEmpty { initialHabits }) }
    var custom by remember { mutableStateOf(prefs.getStringSet("custom", emptySet()).orEmpty()) }
    val answers = remember {
        mutableStateMapOf<String, Actual>().apply {
            // Existing installations store Yes and No as booleans. Skip is distinct from a blank entry.
            prefs.all.forEach { (key, value) ->
                when (value) {
                    true -> put(key, Actual.YES)
                    false -> put(key, Actual.NO)
                    "skip" -> if (!key.startsWith("guide:")) put(key, Actual.SKIP)
                }
            }
        }
    }
    val targets = remember {
        mutableStateMapOf<String, Target>().apply {
            (habits + custom).forEach { title ->
                val name = prefs.getString("target:$title", null)
                Target.entries.firstOrNull { it.name == name }?.let { put(title, it) }
            }
        }
    }
    fun target(title: String) = targets[title] ?: guides[title]?.target ?: Target.TRACK
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    var ago by rememberSaveable(today) { mutableIntStateOf(0) }
    var edit by rememberSaveable { mutableStateOf(false) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    val date = today.minusDays(ago.toLong())
    val all = habits + custom.sorted()
    val chosen = all.filter { it in active }
    var inspecting by rememberSaveable { mutableStateOf(chosen.first()) }
    fun record(title: String, value: Actual?) {
        inspecting = title
        val key = "$date:$title"
        if (value == null) answers.remove(key) else answers[key] = value
        prefs.edit().apply {
            when (value) {
                null -> remove(key)
                Actual.SKIP -> putString(key, "skip")
                else -> putBoolean(key, value == Actual.YES)
            }
        }.apply()
    }
    val index = chosen.indexOf(inspecting).coerceAtLeast(0)
    val habit = chosen[index]
    val label = when (ago) {
        0 -> "Today"
        1 -> "Yesterday"
        else -> date.format(dayLabel)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton({ ago++ }, enabled = ago < 28) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier journal day")
        }
        TextButton({ ago = 0 }) { Text(label, style = MaterialTheme.typography.titleMedium) }
        IconButton({ ago-- }, enabled = ago > 0) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later journal day")
        }
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        val start = ((ago / 7) * 7).coerceAtMost(22)
        for (i in start + 6 downTo start) {
            val day = today.minusDays(i.toLong())
            val count = chosen.count { answers["$day:$it"]?.answer != null }
            Column(Modifier.weight(1f).clip(MaterialTheme.shapes.medium)
                .background(if (i == ago) panel else Color.Transparent)
                .semantics { contentDescription = "$day, $count logged" }
                .selectable(i == ago, role = Role.RadioButton) { ago = i }
                .padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.format(DateTimeFormatter.ofPattern("EEE")).take(2), color = muted,
                    style = MaterialTheme.typography.labelSmall)
                Text(day.dayOfMonth.toString(), color = if (i == ago) mint else ivory)
                Box(Modifier.size(6.dp).background(when (count) {
                    0 -> track
                    chosen.size -> mint
                    else -> ice
                }, CircleShape))
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Editorial("Daily habits", Modifier.weight(1f))
        TextButton({ edit = true }) { Text("Edit habits") }
    }
    val results = chosen.map { target(it).feedback(answers["$date:$it"]) }
    val skipped = results.count { it == Feedback.SKIPPED }
    val logged = chosen.size - skipped - results.count { it == Feedback.PENDING }
    val met = results.count { it == Feedback.MET }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
            Text("$logged / ${chosen.size} logged",color = ivory,style = MaterialTheme.typography.labelMedium)
            Text("$met on target",color = mint,style = MaterialTheme.typography.labelMedium)
            Text("$skipped skipped",color = muted,style = MaterialTheme.typography.labelMedium)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            results.forEach { result ->
                Box(Modifier.weight(1f).height(7.dp).background(result.tint, CircleShape))
            }
        }
    }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Habit and goal", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = muted)
            Actual.entries.forEach {
                Text(it.label, Modifier.width(48.dp), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
        chosen.forEachIndexed { i, title ->
            val actual = answers["$date:$title"]
            val result = results[i]
            val goal = target(title)
            HorizontalDivider(color = track)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 58.dp)
                    .clickable(role = Role.Button, onClickLabel = "View habit and change goal") { opened = title }
                    .padding(vertical = 7.dp, horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.bodyMedium, color = ivory)
                        val hint = if (goal == Target.TRACK) goal.label else "Goal ${goal.label}"
                        Text(if (actual == null) hint else "$hint  ·  ${result.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (actual == null) muted else result.tint)
                    }
                    Icon(Icons.Outlined.Info, null, Modifier.size(16.dp), tint = muted)
                }
                Row(Modifier.selectableGroup()) {
                    Actual.entries.forEach { option ->
                        val selected = actual == option
                        Box(Modifier.size(48.dp)
                            .semantics {
                                contentDescription = "$title, ${option.label}"
                                if (selected) stateDescription = result.label
                            }
                            .selectable(selected, role = Role.RadioButton) {
                                record(title, if (selected) null else option)
                            }, contentAlignment = Alignment.Center) {
                            val ink = if (selected) dark else muted
                            Box(Modifier.size(32.dp).background(if (selected) result.tint else track.copy(.55f), CircleShape),
                                contentAlignment = Alignment.Center) {
                                if (option == Actual.SKIP) Text("—", color = ink)
                                else Icon(if (option == Actual.YES) Icons.Default.Check else Icons.Default.Close,
                                    null, Modifier.size(18.dp), tint = ink)
                            }
                        }
                    }
                }
            }
        }
    }
    opened?.let { title ->
        HabitDetails(title, label, target(title), answers["$date:$title"],
            prefs.getString("guide:$title", null).orEmpty(), dismiss = { opened = null }) { goal, actual, guide ->
            targets[title] = goal
            prefs.edit().putString("target:$title",goal.name).apply {
                if (guide.isBlank()) remove("guide:$title") else putString("guide:$title",guide.trim())
            }.apply()
            record(title,actual)
            opened = null
        }
    }
    val entries = (1L..28L).mapNotNull { ago ->
        val day = today.minusDays(ago)
        answers["$day:$habit"]?.answer?.let { day to it }
    }.toMap()
    val comparison = journalPatterns(today, entries, days)
    Editorial("The next morning", help = Help("Habit comparisons", "Each day pairs with the following morning. Each comparison needs 5 Yes and 5 No days with readings. Other habits, training and illness can also affect results. Entries stay on this phone and never change your scores."))
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ inspecting = chosen[(index + chosen.size - 1) % chosen.size] }, enabled = chosen.size > 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous habit")
        }
        Text(habit, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        IconButton({ inspecting = chosen[(index + 1) % chosen.size] }, enabled = chosen.size > 1) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next habit")
        }
    }
    Text("${entries.size} / 28 days logged", color = muted, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().height(30.dp), horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        for (i in 28L downTo 1L) {
            val day = today.minusDays(i)
            val value = entries[day]
            val color = target(habit).feedback(answers["$day:$habit"]).tint
            Box(Modifier.weight(1f).height(when (value) { true -> 28.dp; false -> 16.dp; null -> 5.dp })
                .background(color, CircleShape).semantics {
                    contentDescription = "$day, " + when (value) { true -> "yes"; false -> "no"; null -> "unknown" }
                })
        }
    }
    JournalBars("Time asleep", comparison.sleep, sleep = true)
    JournalBars("Recovery", comparison.recovery, sleep = false)
    TextButton({ clearing = true }) { Text("Clear journal") }
    if (clearing) AlertDialog(onDismissRequest = { clearing = false },
        title = { Text("Clear your journal?") },
        text = { Text("This removes all journal entries, goals and custom habits from this phone.") },
        confirmButton = { TextButton({
            answers.clear()
            targets.clear()
            prefs.edit().clear().apply()
            custom = emptySet()
            active = initialHabits
            inspecting = habits.first()
            clearing = false
        }) { Text("Clear all") } },
        dismissButton = { TextButton({ clearing = false }) { Text("Cancel") } })
    if (edit) HabitPicker(all, active, { edit = false }) { selected, added ->
        active = selected
        custom = custom + added
        prefs.edit().putStringSet("active", active).putStringSet("custom", custom).apply()
        if (inspecting !in active) inspecting = active.first()
        edit = false
    }
}

@Composable
private fun HabitDetails(
    title: String, date: String, initialGoal: Target, initialActual: Actual?, initialGuide: String,
    dismiss: () -> Unit, save: (Target, Actual?, String) -> Unit,
) {
    var goal by rememberSaveable(title) { mutableStateOf(initialGoal) }
    var actual by rememberSaveable(title) { mutableStateOf(initialActual) }
    var guide by rememberSaveable(title) { mutableStateOf(initialGuide) }
    val question = guides[title]?.question
    val feedback = goal.feedback(actual)
    AlertDialog(onDismissRequest = dismiss, containerColor = panel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 400.dp).fillMaxWidth(), title = { Editorial(title) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (question != null) Text(question, color = ivory)
            else {
                Text("Mark Yes if you did this habit. Set your own rule below.", color = ivory)
                OutlinedTextField(guide, { guide = it.take(140) }, Modifier.fillMaxWidth(), label = { Text("What counts as Yes") }, maxLines = 3)
            }
            Text("Daily goal", style = MaterialTheme.typography.titleSmall, color = mint)
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Target.entries.forEach { option ->
                    FilterChip(goal == option, { goal = option }, { Text(option.label) },
                        Modifier.semantics { contentDescription = "Goal, ${option.label}" })
                }
            }
            Text("Changing the goal updates all days. Your answers stay the same.",
                style = MaterialTheme.typography.bodySmall, color = muted)
            HorizontalDivider(color = track)
            Text("Actual  ·  $date", style = MaterialTheme.typography.titleSmall, color = ivory)
            Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Actual.entries.forEach { option ->
                    FilterChip(actual == option, { actual = if (actual == option) null else option }, { Text(option.label) },
                        Modifier.semantics { contentDescription = "Actual, ${option.label}" })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (actual == null) "Not logged" else feedback.label, modifier = Modifier.weight(1f),
                    color = if (actual == null) muted else feedback.tint)
                TextButton({ actual = null }, enabled = actual != null) { Text("Clear answer") }
            }
        }
    }, confirmButton = { TextButton({ save(goal,actual,guide) }) { Text("Save") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}

@Composable
private fun JournalBars(title: String, groups: JournalGroups, sleep: Boolean) {
    val gap = groups.difference
    val scale = if (gap == null) minimumMatches.toDouble() else if (sleep)
        maxOf(groups.yes.average(), groups.no.average(), 1.0) else 100.0
    MetricCard(title) {
        if (gap != null) {
            val amount = if (sleep) "${abs(gap)} min" else "${abs(gap)} pts"
            Editorial(when {
                gap == 0 -> "Same average"
                sleep && gap > 0 -> "$amount more after Yes"
                sleep -> "$amount less after Yes"
                gap > 0 -> "$amount higher after Yes"
                else -> "$amount lower after Yes"
            })
        }
        for ((name, sample, tint) in listOf(Triple("Yes", groups.yes, mint), Triple("No", groups.no, ice))) {
            val value = if (gap == null) sample.size.toDouble() else sample.average()
            Row {
                Text(name, Modifier.weight(1f), color = tint)
                if (gap == null) Text("${sample.size} / $minimumMatches matched", color = muted)
                else {
                    val mean = if (sleep) minutesLabel(value.roundToInt()) else "${value.roundToInt()} / 100"
                    Text("$mean  ·  ${sample.size} days")
                }
            }
            Box(Modifier.fillMaxWidth().height(7.dp).background(track, CircleShape)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((value / scale).toFloat().coerceIn(0f, 1f))
                    .background(tint, CircleShape))
            }
        }
    }
}

@Composable
private fun HabitPicker(
    all: List<String>, active: Set<String>, cancel: () -> Unit, save: (Set<String>, Set<String>) -> Unit,
) {
    var selection by remember { mutableStateOf(active) }
    var additions by remember { mutableStateOf(emptySet<String>()) }
    var text by remember { mutableStateOf("") }
    val name = text.trim()
    val valid = name.isNotEmpty() && (all + additions).none { it.equals(name, ignoreCase = true) }
    AlertDialog(onDismissRequest = cancel,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 400.dp).fillMaxWidth(), title = { Text("Choose your habits") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text("Hidden habits keep their history.", color = muted)
            OutlinedTextField(text, { text = it.take(36) }, Modifier.fillMaxWidth(), label = { Text("Custom habit") }, singleLine = true)
            TextButton({
                additions = additions + name
                selection = selection + name
                text = ""
            }, enabled = valid) { Text("Add habit") }
            (additions + all).forEach { label ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable {
                    selection = if (label in selection) selection - label else selection + label
                }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(label in selection, onCheckedChange = null)
                    Text(label, Modifier.padding(start = 10.dp))
                }
            }
        }
    }, confirmButton = { TextButton({ save(selection, additions) }, enabled = selection.isNotEmpty()) { Text("Save") } },
        dismissButton = { TextButton(cancel) { Text("Cancel") } })
}
