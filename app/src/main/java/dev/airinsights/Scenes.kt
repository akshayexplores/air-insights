package dev.airinsights

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Scene(val image: Int, val accent: Color, val tint: Color) {
    RIDGE(R.drawable.ridge, Color(0xFFFFDFAB), Color(0xFF3D495F)),
    TIDE(R.drawable.tide, ice, Color(0xFF214757)),
    CLOUDS(R.drawable.ember, Color(0xFFFFB896), Color(0xFF603B34)),
    FOREST(R.drawable.mist, mint, Color(0xFF1C4945))
}

internal data class Focus(val scene: Scene, val category: String, val headline: String, val note: String)

internal fun focus(day: Daily, energy: Energy?, lowDays: Int, reason: String?, scheduled: Boolean): Focus {
    val score = day.recovery
    val load = day.load.score
    val sleep = day.sleepScore
    val base = when {
        energy == Energy.LOW -> Focus(Scene.FOREST, "Energy", "Make space for rest", "You checked in with low energy.")
        load != null && load >= 15 -> Focus(Scene.CLOUDS, "Strain", "Time to ease off", "Your heart load reached ${Metric.STRAIN.display(day)} of 21.")
        lowDays >= 3 -> Focus(Scene.FOREST, "Energy", "A slower rhythm", "$lowDays low-energy days in the last week.")
        sleep != null && sleep < 80 -> Focus(Scene.TIDE, "Sleep", "Take it gently", "Your sleep score is $sleep out of 100.")
        score != null && score < 50 -> Focus(Scene.FOREST, "Recovery", "A lighter day", "Your recovery estimate is $score out of 100.")
        reason != null && scheduled -> Focus(Scene.FOREST, "Recovery", "Find an easier pace", reason)
        score != null && score >= 75 -> Focus(Scene.RIDGE, "Recovery", "A strong start", "Recovery is high at $score out of 100.")
        score != null -> Focus(Scene.TIDE, "Recovery", "Keep a steady pace", "Recovery is moderate at $score out of 100.")
        sleep != null -> Focus(if (sleep >= 95) Scene.RIDGE else Scene.TIDE, "Sleep", "Last night’s rest", "Your sleep score is $sleep out of 100.")
        load != null -> Focus(Scene.TIDE, "Strain", "Your day so far", "Recorded heart load is ${Metric.STRAIN.display(day)} of 21.")
        else -> Focus(Scene.entries[day.date.dayOfYear % 4], "Daily outlook", "A fresh start", "Waiting for enough readings to score today.")
    }
    return base
}

@Composable
internal fun FocusHero(focus: Focus, showCategory: Boolean, open: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showCategory) Text(focus.category.uppercase(), color = focus.scene.accent, letterSpacing = 2.sp, style = MaterialTheme.typography.labelMedium)
        Text(focus.headline, fontFamily = FontFamily.Serif, fontSize = 34.sp, letterSpacing = (-1).sp, lineHeight = 39.sp,
            color = ivory, textAlign = TextAlign.Center)
        if (focus.category == "Daily outlook") Text("Waiting for readings", color = muted)
    }
}

@Composable
internal fun SportPicker(sport: Sport, choose: (Sport) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Sport.entries.forEach { item ->
            val active = item == sport
            val scene = when(item) { Sport.BODY -> Scene.RIDGE; Sport.RUN -> Scene.CLOUDS; Sport.BALL -> Scene.FOREST }
            val shape = RoundedCornerShape(20.dp)
            Box(Modifier.weight(1f).heightIn(min = 110.dp).clip(shape)
                .border(1.dp, if (active) scene.accent else Color.White.copy(.12f), shape)
                .semantics { selected = active }.clickable { choose(item) },
                contentAlignment = Alignment.Center) {
                Image(painterResource(scene.image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Box(Modifier.matchParentSize().background(dark.copy(if (active) .24f else .62f)))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Canvas(Modifier.size(34.dp)) {
                        val ink = if (active) scene.accent else ivory
                        val w = size.width
                        val line = Stroke(w*.05f, cap = StrokeCap.Round)
                        fun p(x: Int, y: Int) = Offset(x*w/100, y*w/100)
                        fun path(points: List<Offset>) {
                            points.toList().zipWithNext().forEach { (a,b) -> drawLine(ink,a,b,line.width,StrokeCap.Round) }
                        }
                        when (item) {
                            Sport.BODY -> {
                                path(listOf(p(6,16),p(94,16)))
                                path(listOf(p(20,16),p(26,46),p(50,53),p(74,46),p(80,16)))
                                drawCircle(ink,w*.1f,p(50,33),style = line)
                                path(listOf(p(50,53),p(50,73),p(66,91)))
                                path(listOf(p(50,73),p(34,91)))
                            }
                            Sport.RUN -> {
                                drawCircle(ink,w*.095f,p(68,16),style = line)
                                path(listOf(p(23,44),p(39,31),p(59,36),p(43,60),p(19,85)))
                                path(listOf(p(59,36),p(72,54),p(93,51)))
                                path(listOf(p(43,60),p(70,66),p(70,90)))
                            }
                            Sport.BALL -> {
                                drawCircle(ink,w*.43f,style = line)
                                val pent = listOf(p(50,31),p(69,45),p(62,66),p(38,66),p(31,45))
                                path(pent + pent.first())
                                pent.forEach { path(listOf(it, center + (it-center)*2.1f)) }
                            }
                        }
                    }
                    Text(item.label, color = ivory, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
internal fun Horizon(accent: Color) {
    Canvas(Modifier.fillMaxWidth().height(94.dp).clipToBounds()) {
        val radius = size.width * .85f
        val origin = Offset(size.width / 2, radius + 10.dp.toPx())
        drawCircle(Brush.radialGradient(
            .74f to Color.Transparent, .97f to accent.copy(.26f), 1f to accent.copy(.58f),
            center = origin, radius = radius), radius, origin)
        drawCircle(accent.copy(.4f), radius + 6.dp.toPx(), origin, style = Stroke(1.dp.toPx()))
    }
}

@Composable
internal fun DockSymbol(index: Int, ink: Color) {
    Canvas(Modifier.size(23.dp)) {
        val w = size.width
        val pen = Stroke(w * .065f, cap = StrokeCap.Round)
        fun point(x: Int, y: Int) = Offset(x*w/24, y*w/24)
        fun line(a: Offset, b: Offset) = drawLine(ink,a,b,pen.width,StrokeCap.Round)
        when (index) {
            0 -> {
                drawCircle(ink,w*.21f,style = pen)
                repeat(8) {
                    val t = it * Math.PI / 4
                    val v = Offset(kotlin.math.cos(t).toFloat(),kotlin.math.sin(t).toFloat())
                    line(center + v * (w*.34f),center + v * (w*.44f))
                }
            }
            1 -> {
                line(point(6,18),point(18,6))
                listOf(point(2,15) to point(9,22),point(15,2) to point(22,9),
                    point(5,12) to point(12,19),point(12,5) to point(19,12)).forEach { line(it.first,it.second) }
            }
            2 -> {
                drawRoundRect(ink,point(3,5),androidx.compose.ui.geometry.Size(w*.75f,w*.67f),
                    androidx.compose.ui.geometry.CornerRadius(w*.125f),style = pen)
                for (i in listOf(8,16)) line(point(i,2),point(i,7))
                line(point(3,10),point(21,10))
                drawCircle(ink,w*.06f,point(9,15))
            }
            else -> {
                listOf(10,16,21,12,6).forEachIndexed { i,h ->
                    line(point(4*i+4,12-h/2),point(4*i+4,12+h/2))
                }
            }
        }
    }
}
