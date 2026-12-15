package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class Help(val title: String, val body: String)

@Composable
internal fun Explain(help: Help, modifier: Modifier = Modifier) {
    var open by rememberSaveable(help.title) { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.size(48.dp)) {
        Icon(Icons.Outlined.Info, help.title, Modifier.size(20.dp), tint = muted)
    }
    if (open) AlertDialog(onDismissRequest = { open = false },
        containerColor = panel,
        title = { Editorial(help.title) },
        text = { Text(help.body, Modifier.verticalScroll(rememberScrollState()), color = ivory,
            style = MaterialTheme.typography.bodyLarge) },
        confirmButton = { TextButton({ open = false }) { Text("Close") } })
}

@Composable
internal fun Stats(vararg values: Pair<String, String>) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        values.forEachIndexed { i, (label, value) ->
            if (i > 0) VerticalDivider(Modifier.height(32.dp),color = track)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, fontSize = 21.sp, lineHeight = 27.sp, color = ivory, textAlign = TextAlign.Center)
                Text(label, style = MaterialTheme.typography.labelMedium, color = muted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun Proportion(label: String, text: String, fraction: Float, color: Color) {
    Row(Modifier.fillMaxWidth().heightIn(min = 24.dp),verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.widthIn(min = 68.dp,max = 104.dp),color = ivory, style = MaterialTheme.typography.bodyMedium)
        Box(Modifier.weight(1f).height(7.dp).background(track,CircleShape)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f,1f)).background(color,CircleShape))
        }
        Text(text,style = MaterialTheme.typography.bodyMedium,color = ivory)
    }
}

@Composable
internal fun ExploreGrid(open: (String) -> Unit) {
    val labels = listOf("Sleep patterns","Performance","Journal","Health monitor","Energy & sleep","Fitness age")
    val colors = listOf(ice, amber, purple, Color(0xFFFFB7A7), mint, Color(0xFFB2C7FF))
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(3) { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(2) { col ->
                    val i = row*2 + col
                    val ink = colors[i]
                    Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                        .background(Brush.linearGradient(listOf(ink.copy(.145f),panel)))
                        .clickable { open(labels[i]) }.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Canvas(Modifier.size(29.dp)) {
                            val u = size.width / 24
                            val stroke = Stroke(u*1.45f,cap = StrokeCap.Round, join = StrokeJoin.Round)
                            fun p(x: Int,y: Int) = Offset(x*u,y*u)
                            fun path(points: List<Offset>) = points.zipWithNext().forEach { (a,b) ->
                                drawLine(ink,a,b,stroke.width, StrokeCap.Round)
                            }
                            when(i) {
                                0 -> {
                                    val crescent = Path().apply {
                                        moveTo(10*u,2*u)
                                        cubicTo(-7*u,8*u,9*u,32*u,22*u,15*u)
                                        cubicTo(13*u,17*u,7*u,10*u,10*u,2*u)
                                        close()
                                    }
                                    drawPath(crescent,ink,style = stroke)
                                    drawCircle(ink,1.3f*u,p(18,6))
                                }
                                1 -> {
                                    path(listOf(p(2,19),p(10,11),p(14,15),p(22,5)))
                                    path(listOf(p(15,5),p(22,5),p(22,12)))
                                }
                                2 -> {
                                    drawRoundRect(ink,p(4,3),androidx.compose.ui.geometry.Size(16*u,18*u),
                                        androidx.compose.ui.geometry.CornerRadius(3*u),style = stroke)
                                    path(listOf(p(8,3),p(8,21)))
                                    path(listOf(p(12,9),p(16,9)))
                                }
                                3 -> path(listOf(p(1,12),p(6,12),p(9,3),p(14,21),p(17,10),p(19,12),p(23,12)))
                                4 -> path(listOf(p(14,2),p(4,14),p(11,14),p(10,22),p(20,10),p(13,10),p(14,2)))
                                else -> {
                                    drawCircle(ink,9*u,style=stroke)
                                    path(listOf(p(12,6),p(12,12),p(17,15)))
                                }
                            }
                        }
                        Text(labels[i], style = MaterialTheme.typography.titleSmall, color = ivory)
                    }
                }
            }
        }
    }
}
