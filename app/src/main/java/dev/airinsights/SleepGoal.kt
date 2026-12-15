package dev.airinsights

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Oldest first. A missing night contributes neither a full deficit nor a credit.
internal fun sleepDebt(minutes: List<Int?>, goal: Int): Int? =
    minutes.takeLast(7).filterNotNull().takeIf { it.size >= 5 }
        ?.sumOf { goal - it }?.coerceAtLeast(0)

@Composable
internal fun SleepGoalEditor(goal: Int, save: (Int) -> Unit) {
    var draft by rememberSaveable(goal) { mutableStateOf<Int?>(null) }
    // Consume sideways drags so they cannot become a click when the user lifts their finger.
    Box(Modifier.pointerInput(Unit) {
        detectHorizontalDragGestures { change, _ -> change.consume() }
    }) {
        LinkRow("Sleep goal", minutesLabel(goal)) { draft = goal }
    }
    val value = draft ?: return
    AlertDialog(
        onDismissRequest = { draft = null },
        containerColor = panel,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 400.dp).fillMaxWidth(),
        title = { Editorial("Edit sleep goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    FilledTonalIconButton({ draft = value - 15 }, enabled = value > 360,
                        modifier = Modifier.semantics { contentDescription = "Subtract 15 minutes" }) {
                        Text("−",fontSize = 24.sp)
                    }
                    Text(minutesLabel(value),color = ivory,style = MaterialTheme.typography.headlineMedium)
                    FilledTonalIconButton({ draft = value + 15 }, enabled = value < 600) {
                        Icon(Icons.Default.Add,"Add 15 minutes")
                    }
                }
                Text("Saving recalculates past scores and sleep debt.", color = muted)
            }
        },
        confirmButton = {
            TextButton({ draft = null; save(value) }, enabled = value != goal) { Text("Save") }
        },
        dismissButton = { TextButton({ draft = null }) { Text("Cancel") } }
    )
}
