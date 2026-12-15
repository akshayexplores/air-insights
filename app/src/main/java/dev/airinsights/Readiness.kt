package dev.airinsights

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToInt

internal const val readinessRoute = "READINESS"

internal data class ReadinessBreakdown(val recovery: Int?, val strain: Double?, val energy: Energy?) {
    val loadPoints = strain?.roundToInt()
    val energyPoints = energy?.let { if (it == Energy.LOW) 10 else 0 }
    val score = recovery?.let { (it - (loadPoints ?: 0) - (energyPoints ?: 0)).coerceIn(0,100) }
}

internal val readinessHelp = Help("Readiness estimate",
    "Recovery gives you a starting point from sleep and heart readings. Readiness is a local planning estimate for the rest of today." +
    "\n\nSubtract today’s recorded strain rounded to the nearest point (0–21). A Low energy check-in takes off 10 more points. Steady or High makes no change. The score stops at zero." +
    "\n\nMissing adjustments are skipped. Incomplete pulse coverage can overstate readiness. Without a recovery baseline the score stays blank. This is an app rule, not a clinical measurement.")

@Composable
internal fun ReadinessDetails(reading: ReadinessBreakdown, day: Daily, open: (Metric) -> Unit) {
    Readiness(reading.score, "Show recovery signals") { open(Metric.RECOVERY) }
    MetricCard("Today's calculation", readinessHelp) {
        LinkRow("Recovery",reading.recovery?.let { if (day.limitedRecovery) "$it · limited" else "$it / 100" } ?: "No score") { open(Metric.RECOVERY) }
        LinkRow("Strain",reading.loadPoints?.let { "−$it · ${day.load.samples} min" } ?: "No reading") { open(Metric.STRAIN) }
        Row {
            Text("Energy", Modifier.weight(1f))
            Text(reading.energy?.let { "${it.label}  ·  ${if (it == Energy.LOW) "−10" else "0"}" } ?: "No check-in", color = muted)
        }
        androidx.compose.material3.HorizontalDivider(color = track)
        val limited = day.limitedRecovery || day.load.sparse || reading.strain == null || reading.energy == null
        Text(when {
            reading.score == null -> "Waiting for recovery"
            limited -> "Limited estimate  ·  ${reading.score} / 100"
            else -> "Planning estimate  ·  ${reading.score} / 100"
        }, color = if (reading.score != null && limited) amber else ice)
        if (day.load.sparse && reading.score != null)
            Text("Under 12 h of pulse data · readiness may be high", color = muted, style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
    }
}

// Share the same circular scale with the launcher. The score stays live text in both views.
internal fun readinessArc(score: Int?): Bitmap {
    val image = Bitmap.createBitmap(900,220,Bitmap.Config.ARGB_8888)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        color = ivory.toArgb()
        setShadowLayer(9f,0f,2f,0x99000000.toInt())
    }
    val radius = 590f
    val cy = 638f
    fun arc(sweep: Float, width: Float, opacity: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        paint.alpha = opacity
        canvas.drawArc(450f-radius,cy-radius,450f+radius,cy+radius,228f,sweep,false,paint)
    }
    arc(84f,3f,145)
    if (score != null && score > 0) arc(84f * score.coerceAtMost(100)/100f,12f,255)
    paint.style = Paint.Style.FILL
    paint.alpha = 225
    paint.textSize = 28f
    paint.textAlign = Paint.Align.CENTER
    for (i in 0..4) {
        val angle = Math.toRadians((228 + 21*i).toDouble())
        val x = 450f + (radius+30)*cos(angle).toFloat()
        val y = cy + (radius+30)*sin(angle).toFloat()
        if (i == 0 || i == 4) canvas.drawText((25*i).toString(), x, y+8, paint)
        else canvas.drawCircle(x,y,4.5f,paint)
    }
    return image
}

@Composable
internal fun Readiness(score: Int?, action: String = "Show readiness calculation", open: () -> Unit) {
    val scale = remember(score) { readinessArc(score).asImageBitmap() }
    val shadow = Shadow(Color.Black.copy(.8f),Offset(0f,2f),12f)
    Column(Modifier.fillMaxWidth().clickable(onClick = open).clearAndSetSemantics {
        contentDescription = "Readiness " + (score?.let { "$it out of 100" } ?: "unavailable")
        onClick(action) { open(); true }
    },horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy((-16).dp)) {
        Image(scale,null,Modifier.widthIn(max = 310.dp).fillMaxWidth().aspectRatio(900f/220f))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(score?.toString() ?: "—",color = ivory,fontWeight = FontWeight.Light,
                style = TextStyle(fontSize = 55.sp,lineHeight = 62.sp,shadow = shadow))
            Text("READINESS",color = ivory,style = TextStyle(fontSize = 12.sp,lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,letterSpacing = 2.sp,shadow = shadow))
        }
    }
}
