package dev.airinsights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private fun p(x: Int, y: Int) = Offset(x.toFloat(), y.toFloat())
private data class Pose(
    val head: Offset, val shoulder: Offset, val hip: Offset,
    val knee: Offset, val ankle: Offset, val elbow: Offset, val hand: Offset,
    val farKnee: Offset = knee, val farAnkle: Offset = ankle,
    val farElbow: Offset = elbow, val farHand: Offset = hand,
)

private val standing = Pose(p(58,16),p(58,29),p(58,53),p(58,72),p(58,91),p(58,44),p(58,57))
private val plank = Pose(p(104,52),p(91,55),p(58,68),p(36,79),p(14,91),p(91,73),p(91,91))
private val tabletop = Pose(p(94,51),p(81,55),p(50,56),p(50,91),p(27,91),p(81,73),p(81,91))
private val bridge = Pose(p(17,86),p(30,91),p(63,91),p(81,70),p(95,91),p(44,92),p(58,92))
private val prone = Pose(p(104,86),p(91,90),p(59,91),p(36,91),p(13,91),p(77,90),p(63,90))
private val pushDown = Pose(p(105,77),p(92,79),p(58,83),p(36,87),p(14,91),p(76,72),p(91,91))

private fun poses(move: Move): Pair<Pose, Pose> = when (move) {
    Move.WALK -> standing to standing.copy(knee=p(72,69), ankle=p(78,90), farKnee=p(51,73), farAnkle=p(40,89),
        elbow=p(47,41), hand=p(37,49), farElbow=p(66,42), farHand=p(80,37))
    Move.JOG, Move.STEADY, Move.QUICK, Move.STRIDE, Move.FLOAT -> {
        val reach = when(move) { Move.STRIDE -> 88; Move.STEADY -> 82; else -> 75 }
        val run = Pose(p(69,15), p(64,28), p(56,52),p(reach,60),p(reach-4,80),
            p(48,39),p(60,48),p(48,72),p(31,60),p(72,43),p(84,33))
        run to run.copy(knee=p(60,72),ankle=p(57,91),farKnee=p(40,67),farAnkle=p(22,64),
            elbow=p(68,44),hand=p(82,38),farElbow=p(52,41),farHand=p(62,51))
    }
    Move.ROLL, Move.TOUCH, Move.PULL, Move.CUT, Move.EIGHT, Move.WEAVE, Move.DRIBBLE -> standing to standing
    Move.MARCH -> standing to standing.copy(knee=p(78,55), ankle=p(77,75),
        elbow=p(46,39), hand=p(39,50), farElbow=p(68,39), farHand=p(80,30))
    Move.REACH -> standing to standing.copy(head=p(62,22), shoulder=p(58,34), elbow=p(54,19), hand=p(53,5),
        farElbow=p(66,19), farHand=p(68,5))
    Move.HINGE -> standing to Pose(p(87,41),p(75,45),p(45,55),p(62,72),p(58,91),p(77,59),p(77,73))
    Move.CALF -> standing to Pose(p(58,10),p(58,23),p(58,47),p(58,66),p(58,85),p(58,38),p(58,51))
    Move.MINI -> standing to Pose(p(60,27),p(56,39),p(43,62),p(64,72),p(58,91),p(70,39),p(84,39))
    Move.SQUAT -> standing to Pose(p(62,36),p(54,46),p(35,71),p(64,71),p(58,91),p(69,46),p(84,46))
    Move.LUNGE, Move.PAUSE_LUNGE -> standing to Pose(p(60,35),p(58,47),p(56,68),p(79,68),p(79,91),
        p(68,59),p(75,48),p(43,89),p(22,91))
    Move.WALL -> Pose(p(73,19),p(69,30),p(58,55),p(50,73),p(42,91),p(84,30),p(100,30)) to
        Pose(p(91,30),p(84,40),p(67,60),p(54,76),p(42,91),p(91,49),p(100,30))
    Move.KNEE -> plank.copy(hip=p(65,73), knee=p(42,91), ankle=p(18,91), farKnee=p(42,91), farAnkle=p(18,91)) to
        pushDown.copy(knee=p(42,91),ankle=p(18,91),farKnee=p(42,91),farAnkle=p(18,91))
    Move.PUSH -> plank to pushDown
    Move.PIKE -> Pose(p(88,65),p(81,54),p(56,30),p(38,60),p(20,91),p(91,72),p(101,91)) to
        Pose(p(106,79),p(95,69),p(59,37),p(39,64),p(20,91),p(84,83),p(101,91))
    Move.GLUTE -> bridge to bridge.copy(hip=p(59,79))
    Move.SINGLE -> bridge.copy(farKnee=p(81,81),farAnkle=p(101,71)) to
        bridge.copy(hip=p(59,79),farKnee=p(80,69),farAnkle=p(101,59))
    Move.BACK -> prone to prone.copy(head=p(102,72),shoulder=p(90,77),elbow=p(75,81),hand=p(61,85))
    Move.SWIM -> {
        val reach = prone.copy(head=p(87,86),shoulder=p(77,90),hip=p(52,91),knee=p(33,91),ankle=p(13,91),
            elbow=p(94,91),hand=p(112,91),farElbow=p(94,91),farHand=p(112,91),
            farKnee=p(33,91),farAnkle=p(13,91))
        reach to reach.copy(elbow=p(94,81),hand=p(112,75),farKnee=p(33,84),farAnkle=p(13,77))
    }
    Move.DOG -> tabletop to tabletop.copy(elbow=p(96,55),hand=p(113,55),farKnee=p(29,56),farAnkle=p(7,56))
    Move.PLANK -> plank to plank.copy(knee=p(77,78),ankle=p(58,88))
    Move.TAP -> plank to plank.copy(elbow=p(74,67),hand=p(89,54))
}

private fun DrawScope.figure(pose: Pose, wall: Boolean) = with(pose) {
    fun line(a: Offset, b: Offset, color: Color, width: Float) =
        drawLine(color, a, b, width, StrokeCap.Round)
    line(p(4,95),p(116,95),track,1.5f)
    if (wall) line(p(103,9),p(103,95),muted,2f)
    fun limb(a: Offset, b: Offset, c: Offset, color: Color) {
        line(a,b,color,6f)
        line(b,c,color,5f)
        drawCircle(color,3f,b)
    }
    limb(hip,farKnee,farAnkle,purple)
    limb(shoulder,farElbow,farHand,purple)
    line(shoulder,head,muted,5f)
    drawCircle(Color(0xFFFFD3AC),6.5f,head)
    line(shoulder,hip,mint,11f)
    limb(hip,knee,ankle,mint)
    limb(shoulder,elbow,hand,Color(0xFFD7F7E8))
    if (ankle.y >= 84 && hip.y < 70 && ankle.x in 40f..85f) {
        line(ankle,Offset(ankle.x + 7,92f),mint,4f)
    }
}

@Composable
internal fun MoveIcon(move: Move) {
    if (move >= Move.TOUCH) {
        BallDrill(move, compact = true)
        return
    }
    Canvas(Modifier.size(44.dp,38.dp)) {
        val factor = size.width / 120f
        withTransform({ scale(factor,factor, Offset.Zero) }) {
            figure(poses(move).second, move == Move.WALL)
        }
    }
}

@Composable
internal fun Form(move: Move) {
    if (move >= Move.TOUCH) {
        BallDrill(move)
        Text(move.cue, style = MaterialTheme.typography.bodyMedium, color = muted)
        return
    }
    val pair = poses(move)
    Canvas(Modifier.fillMaxWidth().aspectRatio(2.45f).semantics {
        contentDescription = "${move.label}, starting and finishing positions. ${move.cue}"
    }) {
        val scale = size.width / 250f
        listOf(pair.first, pair.second).forEachIndexed { i, pose ->
            withTransform({
                translate(i * 130f * scale, 0f)
                scale(scale, scale, Offset.Zero)
            }) { figure(pose, move == Move.WALL) }
        }
        val tip = center + Offset(9.dp.toPx(),0f)
        drawLine(muted,center - Offset(9.dp.toPx(),0f),tip,1.5.dp.toPx(),StrokeCap.Round)
        for (sign in listOf(-1,1)) {
            drawLine(muted, tip,tip-Offset(5.dp.toPx(),sign * 5.dp.toPx()),1.5.dp.toPx(),StrokeCap.Round)
        }
    }
    Text(move.cue, style = MaterialTheme.typography.bodyMedium, color = muted)
}

@Composable
private fun BallDrill(move: Move, compact: Boolean = false) {
    val frame = if (compact) Modifier.size(44.dp, 19.dp)
        else Modifier.fillMaxWidth().aspectRatio(2.4f).semantics { contentDescription = move.label }
    Canvas(frame) {
        val scale = size.width / 240
        withTransform({ scale(scale, scale, Offset.Zero) }) {
            drawRoundRect(Color(0xFF163334), size = androidx.compose.ui.geometry.Size(240f, 100f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(9f))
            val route = when (move) {
                Move.WEAVE -> listOf(p(16,50),p(58,22),p(120,78),p(182,22),p(224,50))
                Move.EIGHT -> (0..42).map {
                    val t = it * Math.PI / 20
                    Offset(120f + 88f * kotlin.math.sin(t).toFloat(), 50f + 32f * kotlin.math.sin(2*t).toFloat())
                }
                Move.DRIBBLE -> (0..8).map { p(24 + it * 24, if (it % 2 == 0) 57 else 43) }
                Move.CUT -> listOf(p(25,78),p(87,78),p(145,23),p(213,23))
                Move.PULL -> listOf(p(56,76),p(156,76),p(122,57),p(48,21))
                else -> listOf(p(76,50),p(164,50))
            }
            if (move == Move.WEAVE || move == Move.EIGHT) {
                (if (move == Move.WEAVE) listOf(58,120,182) else listOf(65,175)).forEach {
                    drawCircle(amber,6f,p(it,50))
                }
            } else if (move == Move.TOUCH || move == Move.ROLL) {
                listOf(56,184).forEach { drawLine(ice,p(it,38),p(it,64),14f,StrokeCap.Round) }
                if (move == Move.ROLL) drawLine(mint,p(76,38),p(76,57),12f,StrokeCap.Round)
            }
            route.zipWithNext().forEach { (a,b) -> drawLine(mint,a,b,2f,StrokeCap.Round) }
            val tip = route.last()
            val dir = (tip - route[route.lastIndex - 1]).let { it / it.getDistance() }
            for (side in listOf(-1,1)) drawLine(mint,tip,tip-dir*8f + Offset(dir.y,-dir.x)*(5f*side),2f)
            drawCircle(ivory,7f,route.first())
            drawCircle(dark,3f,route.first())
        }
    }
    if (!compact && (move == Move.WEAVE || move == Move.EIGHT)) {
        Text("●  Markers", color = amber, style = MaterialTheme.typography.labelMedium)
    }
}
