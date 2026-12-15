package dev.airinsights

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate

// FRIEND, Kaminsky et al. (2015), Table 3, measured treadmill VO₂ max, 50th percentile.
// https://pmc.ncbi.nlm.nih.gov/articles/PMC4919021/
internal enum class Reference(val label: String, val medians: List<Double>) {
    MEN("Men", listOf(48.0,42.4,37.8,32.6,28.2,24.4)),
    WOMEN("Women", listOf(37.6,30.2,26.7,23.4,20.0,18.3));

    fun band(vo2: Double): String {
        if (vo2 > medians.first()) return "Above 20s median"
        if (vo2 < medians.last()) return "Below 70s median"
        // Use the older bracket at a midpoint. Never extrapolate a specific age.
        val decade = 20 + 10 * medians.zipWithNext().count { (a,b) -> vo2 <= (a+b)/2 + 1e-12 }
        return "$decade–${decade + 9}"
    }
}

private fun List<Double>.middle(): Double {
    val values = sorted()
    return (values[(size-1)/2] + values[size/2])/2
}

internal data class FitnessWindow(val days: Int, val vo2: Double?)

internal fun fitnessWindow(records: List<Observation>, today: LocalDate, now: Instant): FitnessWindow {
    val daily = records.filter { it.time <= now && it.value.isFinite() && it.value > 0 &&
        it.time.day() in today.minusDays(27)..today }
        .groupBy({ it.time.day() }, { it.value }).values.map { it.middle() }
    return FitnessWindow(daily.size, daily.takeIf { it.size >= 3 }?.middle())
}

@Composable
internal fun FitnessAge(data: Snapshot, today: LocalDate, access: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("age-comparison", 0)
    var age by remember { mutableIntStateOf(prefs.getInt("age",0)) }
    var group by remember { mutableStateOf(Reference.entries.find { it.name == prefs.getString("reference",null) }) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val window = fitnessWindow(data.extra[Extra.VO2].orEmpty(),today,data.readAt ?: Instant.now())
    val reference = group
    val value = window.vo2
    val configured = age in 20..79 && reference != null
    val ready = configured && value != null
    Horizon(ice)
    Editorial("Cardio fitness", help = Help("How fitness age works",
        "Your VO₂ max is compared with the closest decade median in the US FRIEND treadmill study (2015, table 3). The reference covers ages 20–79. Values outside the medians show the nearest limit.\n\nEach day has one vote. We take the median for each day and then the median across at least three days in the last 28. Your age is for comparison only. Update it on your birthday.\n\nWearable estimates can differ from lab measurements. Sleep, pulse and HRV are shown separately and never converted to years."))
    if (ready) {
        Stats("Actual age" to "$age", "Closest median" to reference.band(value))
    }
    Text("A fitness comparison, not biological age.",color = muted)
    MetricCard("VO₂ max") {
        if (value != null) {
            Text("%.1f mL/kg/min".format(value), style = MaterialTheme.typography.headlineSmall, color = ice)
            Text("${window.days} days recorded · Last 28 days", color = muted)
            if (configured) {
                val typical = reference.medians[age / 10 - 2]
                val scale = maxOf(typical, value)
                Proportion("You", "%.1f".format(value), (value/scale).toFloat(), ice)
                Proportion("Your ${age / 10}0s", "%.1f".format(typical), (typical/scale).toFloat(), muted)
                Text("FRIEND · ${reference.label} · US treadmill medians", color = muted)
            }
        } else {
            Proportion("Days", "${window.days} / 3", window.days / 3f, ice)
            Text("Needs VO₂ max on 3 days in the last 28. Some trackers don’t share it.",color = muted)
            LinkRow("Check data access", if (Extra.VO2.permission in data.granted) "Allowed" else "VO₂ max", access)
        }
    }
    LinkRow(if (configured) "Edit comparison" else "Set age & reference",
        if (configured) "$age · ${reference?.label}" else "") { editing = true }
    if (configured) {
        TextButton({
            prefs.edit().remove("age").remove("reference").apply()
            age = 0
            group = null
        }) { Text("Clear profile") }
    }
    if (editing) {
        var draft by rememberSaveable { mutableStateOf(if (configured) age.toString() else "") }
        var selected by rememberSaveable { mutableStateOf(reference) }
        val number = draft.toIntOrNull() ?: 0
        AlertDialog(onDismissRequest = { editing = false }, containerColor = panel,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 400.dp).fillMaxWidth(),
            title = { Text("Age & reference") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(draft, { draft = it.filter(Char::isDigit).take(3) },
                        label = { Text("Current age · 20–79") }, singleLine = true,
                        isError = draft.isNotEmpty() && number !in 20..79,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Text("Reference group",color = muted)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Reference.entries.forEach { ref ->
                            FilterChip(selected == ref, { selected = ref }, { Text(ref.label) })
                        }
                    }
                    Text("Saved on this phone. Update your age on your birthday.", color = muted)
                }
            },
            confirmButton = {
                TextButton({
                    prefs.edit().putInt("age",number).putString("reference",selected?.name).apply()
                    age = number
                    group = selected
                    editing = false
                },enabled = number in 20..79 && selected != null) { Text("Save") }
            }, dismissButton = { TextButton({ editing = false }) { Text("Cancel") } })
    }
    // Preserve access to a previously saved summary without using it in the new model.
    var legacy by remember { mutableStateOf(prefs.getString("summary",null)) }
    legacy?.let { entry ->
        val fields = entry.split('|')
        MetricCard("Archived lab comparison") {
            if (fields.size == 3) {
                Text("Saved ${fields[2]}",color = muted)
                Stats("Age at test" to fields[0], "PhenoAge" to (fields[1].toDoubleOrNull()?.let { "%.1f".format(it) } ?: "—"))
            }
            TextButton({ prefs.edit().remove("summary").apply(); legacy = null }) { Text("Delete saved comparison") }
        }
    }
}
