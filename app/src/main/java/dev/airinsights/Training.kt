package dev.airinsights

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal enum class Move(val label: String, val cue: String) {
    MARCH("Easy march", "Stand tall and lift one knee at a time. Swing the opposite arm. Keep a pace that lets you talk."),
    REACH("Overhead reach", "Sweep both hands overhead as you breathe in. Lower them slowly. Keep your ribs down."),
    HINGE("Hip hinge", "Soften your knees. Send your hips back with your spine long, then squeeze your glutes to stand."),
    CALF("Heel raise", "Rise onto your toes, pause, then slowly lower both heels. Touch a wall for balance."),
    MINI("Shallow squat", "Feet hip-width apart. Bend your knees a little, hips back, then stand. Keep both heels down."),
    SQUAT("Air squat", "Sit your hips back and down, knees tracking your toes. Press through your whole foot to stand."),
    LUNGE("Reverse lunge", "Step back and lower your back knee toward the floor. Push through your front foot to stand. Alternate legs."),
    PAUSE_LUNGE("Paused reverse lunge", "Step back, lower for three counts and pause for two. Drive through the front foot. Alternate legs."),
    WALL("Wall push-up", "Hands at chest height on a solid wall. Bend your elbows close to your sides. Bring your chest toward the wall and press away."),
    KNEE("Knee push-up", "Hands just outside shoulders. Keep knees, hips and shoulders in line. Lower your chest, then press up."),
    PUSH("Push-up", "Brace from head to heels. Lower your chest with elbows angled back, then press the floor away."),
    PIKE("Pike push-up", "Lift your hips into an inverted V. Bend elbows and lower your head slightly forward between your hands. Press back up before your head touches down."),
    GLUTE("Glute bridge", "Lie on your back, feet planted near your hips. Lift hips until shoulders, hips and knees line up. Lower gently."),
    SINGLE("Single-leg bridge", "Extend one leg. Press the planted heel down and lift your hips evenly. Switch legs halfway through."),
    BACK("Prone back lift", "Lie face down with arms by your sides. Look down and lift your chest only a little, then lower. Keep your legs grounded."),
    SWIM("Alternating swimmer", "Lie face down. Reach one arm and the opposite leg slightly off the floor. Lower and alternate without arching your back."),
    DOG("Bird dog", "Start on hands and knees. Extend the opposite arm and leg, keeping hips level. Return, then alternate."),
    PLANK("Plank knee drive", "From a high plank, bring one knee toward your chest without bouncing. Step back and switch sides."),
    TAP("Shoulder tap", "From a high plank with feet apart, tap the opposite shoulder. Replace the hand, then switch. Keep your hips steady."),
    WALK("Brisk walk", "Walk tall with a relaxed arm swing. Keep your steps short and build speed gradually."),
    JOG("Easy jog", "Run gently on a flat, clear route. Relax your hands and shoulders. Keep a pace you can talk at."),
    STEADY("Steady run", "Settle into an even rhythm. Keep your feet landing underneath you. Ease off to a jog as needed."),
    QUICK("Quick steps", "Keep your stride short. Lift your cadence slightly without racing. Stay tall and land softly."),
    STRIDE("Smooth stride", "Build speed gradually, hold a relaxed pace, then ease down. Stay well below a sprint."),
    FLOAT("Recovery jog", "Slow down to a shuffle or a walk. Let your breathing settle before the next run."),
    TOUCH("Inside touches", "On level ground, tap the ball between the insides of your feet. Keep it close and glance up."),
    ROLL("Sole rolls", "Rest the sole lightly on the ball. Roll it sideways to your other foot and roll it back. Keep your weight on the standing leg."),
    DRIBBLE("Close dribble", "Carry the ball along a clear lane using soft touches with both feet. Turn slowly at each end."),
    WEAVE("Cone weave", "Place three markers two metres apart. Take small touches in a slalom around them. Walk first, then build speed."),
    PULL("Pull back", "Stop the ball under one sole. Draw it back, turn slowly and move away with the other foot. Alternate sides."),
    EIGHT("Figure eight", "Set two markers three metres apart. Guide the ball around both in a figure eight. Use both feet and keep your head up."),
    CUT("Inside cut", "Dribble forward, then use the inside of your foot to guide the ball diagonally across you. Follow it and alternate sides."),
}

internal enum class Sport(val label: String, val focus: String) {
    BODY("Calisthenics", "Full-body strength"),
    RUN("Running", "Running intervals"),
    BALL("Football", "Ball control");

    val options get() = when (this) {
        BODY -> Move.entries.takeWhile { it != Move.WALK }
        RUN -> Move.entries.filter { it in Move.WALK..Move.FLOAT }
        BALL -> Move.entries.filter { it >= Move.TOUCH }
    }

    fun drills(level: Level): List<Move> = when (this) {
        BODY -> level.moves
        RUN -> when (level) {
            Level.START -> listOf(Move.WALK, Move.JOG, Move.WALK, Move.JOG, Move.WALK)
            Level.BUILD -> listOf(Move.JOG, Move.WALK, Move.JOG, Move.FLOAT, Move.JOG)
            Level.MODERATE -> listOf(Move.JOG, Move.STEADY, Move.QUICK, Move.STEADY, Move.FLOAT)
            Level.STRONG -> listOf(Move.STEADY, Move.QUICK, Move.STEADY, Move.STRIDE, Move.FLOAT)
            Level.ADVANCED -> listOf(Move.STEADY, Move.STRIDE, Move.QUICK, Move.STRIDE, Move.STEADY)
        }
        BALL -> when (level) {
            Level.START -> listOf(Move.TOUCH, Move.ROLL, Move.TOUCH, Move.DRIBBLE, Move.ROLL)
            Level.BUILD -> listOf(Move.TOUCH, Move.ROLL, Move.DRIBBLE, Move.PULL, Move.DRIBBLE)
            Level.MODERATE -> listOf(Move.TOUCH, Move.ROLL, Move.DRIBBLE, Move.WEAVE, Move.PULL)
            Level.STRONG -> listOf(Move.TOUCH, Move.WEAVE, Move.CUT, Move.PULL, Move.EIGHT)
            Level.ADVANCED -> listOf(Move.WEAVE, Move.PULL, Move.CUT, Move.EIGHT, Move.CUT)
        }
    }
}

internal enum class Level(val label: String, val work: Int, val moves: List<Move>) {
    START("Beginner", 25, listOf(Move.MINI, Move.WALL, Move.GLUTE, Move.BACK, Move.DOG)),
    BUILD("Foundation", 30, listOf(Move.SQUAT, Move.KNEE, Move.GLUTE, Move.SWIM, Move.DOG)),
    MODERATE("Moderate", 35, listOf(Move.SQUAT, Move.PUSH, Move.GLUTE, Move.SWIM, Move.DOG)),
    STRONG("Intermediate", 40, listOf(Move.LUNGE, Move.PUSH, Move.SINGLE, Move.SWIM, Move.PLANK)),
    ADVANCED("Advanced", 45, listOf(Move.PAUSE_LUNGE, Move.PIKE, Move.SINGLE, Move.PUSH, Move.TAP)),
}

internal enum class Energy(val label: String) { LOW("Low"), OK("Steady"), HIGH("High") }
internal enum class Effort(val label: String) { EASY("Easy"), GOOD("Comfortable"), HARD("Too hard") }

internal data class Session(
    val level: Level,
    val light: Boolean,
    val work: Int = level.work,
    val sport: Sport = Sport.BODY,
    val custom: List<Move> = sport.drills(level),
) : java.io.Serializable {
    val title get() = if (!light) sport.focus else when (sport) {
        Sport.BODY -> "Easy movement"
        Sport.RUN -> "Walk & jog"
        Sport.BALL -> "Gentle touches"
    }
    val circuit get() = if (!light) custom else when (sport) {
        Sport.BODY -> listOf(Move.MARCH, Move.REACH, Move.HINGE, Move.CALF, Move.MARCH)
        Sport.RUN -> listOf(Move.WALK, Move.FLOAT, Move.WALK, Move.FLOAT, Move.WALK)
        Sport.BALL -> listOf(Move.TOUCH, Move.ROLL, Move.TOUCH, Move.ROLL, Move.DRIBBLE)
    }
    val seconds get() = if (light) 30 else work
    val minutes get() = (if (sport == Sport.BODY) listOf(Move.MARCH, Move.REACH, Move.HINGE)
        else listOf(Move.MARCH, Move.WALK, if (light) Move.WALK else Move.JOG)) +
        List(3) { circuit }.flatten() + (if (sport == Sport.BODY) listOf(Move.MARCH, Move.REACH)
        else listOf(Move.WALK, Move.MARCH))

    fun interval(index: Int) = when (index) {
        in 0..2 -> "Warm-up" to 45
        in 3..17 -> "Round ${(index - 3) / 5 + 1} of 3" to seconds
        else -> "Cool-down" to 45
    }
}

internal data class Completed(
    val session: Session, val effort: Effort, val finished: Int = (1 shl 20) - 1,
    val duration: Int = 1200,
) {
    val complete get() = finished.countOneBits() == 20
    val progress get() = finished.countOneBits()
    fun encode() = listOf(session.level.name, session.light, effort.name, finished, duration,
        session.work, session.custom.joinToString(",") { it.name }, session.sport.name).joinToString("|")

    companion object {
        fun decode(raw: String): Completed? = runCatching {
            val parts = raw.split('|')
            val level = Level.valueOf(parts[0])
            val light = parts[1].toBooleanStrict()
            val effort = Effort.valueOf(parts[2])
            // v0.2 saved three fields and logged only complete sessions.
            if (parts.size == 3) return@runCatching Completed(Session(level, light), effort)
            val custom = parts[6].split(',').map(Move::valueOf)
            require(custom.size == 5)
            val plan = Session(level, light, parts[5].toInt().coerceIn(20, 45),
                parts.getOrNull(7)?.let(Sport::valueOf) ?: Sport.BODY, custom)
            Completed(plan, effort, parts[3].toInt(), parts[4].toInt())
        }.getOrNull()
    }
}

internal fun strengthDay(start: LocalDate, day: LocalDate): Boolean =
    day >= start && ChronoUnit.DAYS.between(start, day) % 7 in setOf(0L, 2L, 4L)

internal data class Signal(val value: Double?, val baseline: Double?) {
    val difference get() = if (value != null && baseline != null) value - baseline else null
}

internal fun signal(series: Map<LocalDate, Double>, today: LocalDate): Signal {
    fun valid(date: LocalDate) = series[date]?.takeIf { it.isFinite() && it > 0 }
    val previous = (1L..14L).mapNotNull { valid(today.minusDays(it)) }.sorted()
    val n = previous.size
    val median = if (n >= 5) (previous[(n - 1) / 2] + previous[n / 2]) / 2 else null
    return Signal(valid(today), median)
}

internal fun suggestion(
    scheduled: Boolean, energy: Energy?, sleep: Signal, resting: Signal, hrv: Signal,
): String? {
    if (!scheduled) return "Today is an easy day between training sessions."
    if (energy == Energy.LOW) return "You logged low energy. Try easy movement or rest."
    if ((sleep.difference ?: 0.0) <= -60) return "You slept at least an hour less than usual."
    if ((resting.difference ?: 0.0) >= 5 && hrv.value != null && hrv.baseline != null &&
        hrv.value < hrv.baseline * 0.8) return "Resting pulse is up and HRV is below your usual range."
    return null
}
