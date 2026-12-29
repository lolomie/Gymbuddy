package de.gymos

import java.time.*
import java.util.UUID

const val RULES = 1

enum class Advice {
    BASE,
    CHECK,
    HOLD,
    UNKNOWN,
    ONE,
    RAISE,
    STEP,
    MAINTAIN,
    UNSURE,
}

data class Attempt(val session: WorkoutSession, val goal: Target, val sets: List<WorkoutSet>) {
    val load
        get() = sets.firstOrNull()?.kg

    val reps
        get() = sets.map { it.reps }

    val complete
        get() =
            sets.size == goal.count && sets.all { it.working && it.kind == WORK && it.kg == load }

    val best
        get() = sets.mapNotNull { it.epley() }.maxOrNull()
}

fun Snapshot.attempt(session: WorkoutSession, exercise: String): Attempt? {
    val move =
        movesOf(session.id).singleOrNull { it.exercise == exercise && !it.skipped } ?: return null
    return Attempt(session, move.goal, setsOf(move.id).filter { it.working && it.kind == WORK })
}

fun Analysis.series(exercise: String, day: String?, before: Long = Long.MAX_VALUE): List<Attempt> {
    if (data.phase == null && data.phases.any { it.status == PAUSED }) return emptyList()
    val since = data.phase?.since ?: Long.MIN_VALUE
    return history
        .asReversed()
        .filter {
            it.start < before &&
                it.day == day &&
                it.start.date(zone).toEpochDay() >= since &&
                it.start.date(zone) <= today
        }
        .mapNotNull { data.attempt(it, exercise) }
}

data class Tip(
    val evidence: List<Attempt>,
    val exercise: String,
    val phase: String?,
    val reason: Advice,
    val kg: Double? = null,
    val reps: List<Int> = emptyList(),
) {
    val last
        get() = evidence.last()

    val key
        get() =
            UUID.nameUUIDFromBytes(
                    listOf(
                            RULES,
                            phase,
                            exercise,
                            evidence.map { listOf(it.session.id, it.session.day, it.goal, it.sets) },
                        )
                        .toString()
                        .toByteArray()
                )
                .toString()

    fun decision(time: Long, rejected: Boolean = false) =
        Decision(
            key,
            last.session.id,
            phase,
            exercise,
            last.session.day,
            kg ?: requireNotNull(last.load),
            reps.ifEmpty { last.reps }.joinToString(","),
            time,
            rejected,
        )
}

fun advise(
    series: List<Attempt>,
    exercise: Exercise,
    phase: Phase?,
    weightFalling: Boolean = false,
    zone: ZoneId = ZoneId.systemDefault(),
): Tip {
    val recent = series.takeLast(3)
    val last = recent.lastOrNull()
    fun tip(reason: Advice, kg: Double? = null, reps: List<Int> = emptyList()) =
        Tip(recent, exercise.id, phase?.id, reason, kg, reps)
    if (
        last == null ||
            recent.size < 2 ||
            !recent.takeLast(2).all { it.complete && it.goal == last.goal }
    )
        return tip(Advice.BASE)
    val goal = last.goal
    val load = requireNotNull(last.load)
    val falling =
        recent.size == 3 &&
            recent.all { it.complete && it.goal == goal && it.best != null } &&
            recent.zipWithNext().all { (a, b) -> requireNotNull(a.best) > requireNotNull(b.best) }
    val previous = recent[recent.lastIndex - 1]
    val lower = last.best?.let { current -> previous.best?.let { it > current } } == true
    if (
        falling ||
            (phase?.mode == LOSE && weightFalling && lower) ||
            last.reps.any { it < goal.low }
    )
        return tip(Advice.CHECK)
    if (last.sets.any { it.rir == 0 }) return tip(Advice.HOLD)
    if (last.sets.any { it.rir == null }) return tip(Advice.UNKNOWN)
    if (phase?.mode == LOSE) return tip(Advice.MAINTAIN)
    // Progression needs a repeatable reference, not two logs of the same workout day
    // or an incompletely established new load. Retain the conservative checks above.
    if (previous.session.start.date(zone) >= last.session.start.date(zone) ||
        previous.load != last.load
    ) return tip(Advice.BASE)
    val index = last.reps.indexOfLast { it < goal.high }
    if (index >= 0)
        return tip(Advice.ONE, load, last.reps.mapIndexed { i, r -> if (i == index) r + 1 else r })
    if (exercise.gear in listOf("Unterstützt", "Körpergewicht")) return tip(Advice.UNSURE)
    val next = load.toBigDecimal() + goal.step.toBigDecimal()
    if (goal.step > load * .1 || next.toDouble() > 3000.0) return tip(Advice.STEP)
    return tip(Advice.RAISE, next.toDouble(), List(goal.count) { goal.low })
}

fun Decision.rows() = repetitions.split(",").map { it.toInt() }

enum class Outcome(val label: String) {
    FULL("Erreicht"),
    PART("Teilweise erreicht"),
    MISS("Nicht erreicht"),
    OTHER("Nicht vergleichbar"),
}

fun evaluate(decision: Decision, attempt: Attempt?): Outcome {
    val rows = decision.rows()
    if (
        attempt == null ||
            !attempt.complete ||
            attempt.load != decision.load ||
            attempt.sets.size != rows.size
    )
        return Outcome.OTHER
    val hits = attempt.reps.zip(rows).count { it.first >= it.second }
    return when (hits) {
        rows.size -> Outcome.FULL
        0 -> Outcome.MISS
        else -> Outcome.PART
    }
}

fun Analysis.tipFor(exercise: String, day: String?, before: Long = Long.MAX_VALUE): Tip {
    val end = if (before == Long.MAX_VALUE) today else before.date(zone)
    val phase = data.phase
    val falling =
        if (phase?.mode == LOSE && data.profile?.showWeight == true) {
            val monday = end.monday()
            val pair = data.means(monday).takeLast(2)
            pair.size == 2 &&
                pair.first().monday == monday.minusWeeks(2) &&
                pair.last().monday == monday.minusWeeks(1) &&
                pair.all { it.days >= 3 && it.monday.toEpochDay() >= phase.since } &&
                pair.last().grams < pair.first().grams
        } else false
    val recommendation =
        advise(series(exercise, day, before), data.exercise(exercise), phase, falling, zone)
    return if (
        recommendation.kg != null &&
            data.options.checkins[recommendation.last.session.id] == "Wenig Energie"
    )
        recommendation.copy(reason = Advice.MAINTAIN, kg = null, reps = emptyList())
    else recommendation
}

fun Snapshot.compatibleDay(day: String?, id: String, goal: Target) =
    day == null ||
        targetsOf(day)
            .singleOrNull { equipment(it.exercise, it.goal).first == id }
            ?.let { equipment(it.exercise, it.goal).second } == goal

fun Analysis.current(d: Decision): Boolean {
    if (d.phase != data.phase?.id || d.exercise !in data.exercises.map { it.id }) return false
    val origin = history.find { it.id == d.source } ?: return false
    val tip = tipFor(d.exercise, d.day, origin.start + 1)
    return tip.key == d.key && tip.kg != null && tip.last.session.id == d.source
}

fun Analysis.pending(day: String?, id: String, goal: Target): Decision? =
    data.decisions.firstOrNull {
        !it.rejected &&
            it.resultSession == null &&
            it.day == day &&
            it.exercise == id &&
            data.compatibleDay(day, id, goal) &&
            current(it) &&
            tipFor(id, day).let { t -> t.key == it.key && t.last.goal == goal }
    }

data class Review(
    val from: LocalDate,
    val until: LocalDate,
    val sessions: List<WorkoutSession>,
    val goal: Int?,
    val planned: List<Schedule>?,
    val matched: Int,
    val missed: Schedule?,
    val tip: Tip?,
)

fun Analysis.review(monday: LocalDate): Review {
    val until = minOf(monday.plusWeeks(1), today.plusDays(1))
    val first = data.profile?.firstDay?.calendar()
    val priorEntries =
        history.any {
            it.start.date(zone) >= monday && first != null && it.start.date(zone) < first
        } ||
            data.weights.any {
                it.day.calendar() >= monday && first != null && it.day.calendar() < first
            }
    val start = if (priorEntries) monday else maxOf(monday, first?.takeIf { it < until } ?: monday)
    val rows = history.filter { it.start.date(zone) >= start && it.start.date(zone) < until }
    val planned =
        if (data.profile?.firstDay?.let { it <= start.toEpochDay() } == true)
            data.schedule.filter {
                val day = monday.plusDays(it.weekday - 1L)
                day >= start &&
                    day < until &&
                    day.toEpochDay() >= it.since &&
                    day.toEpochDay() < (it.until ?: Long.MAX_VALUE)
            }
        else null
    fun met(slot: Schedule, week: LocalDate) =
        history.any {
            it.day == slot.dayId && it.start.date(zone) == week.plusDays(slot.weekday - 1L)
        }
    val previous = monday.minusWeeks(1)
    val missed =
        planned?.firstOrNull { slot ->
            until <= today &&
                start == monday &&
                slot.until == null &&
                slot.since <= previous.toEpochDay() &&
                data.phase?.since?.let { it <= previous.toEpochDay() } == true &&
                !met(slot, monday) &&
                !met(slot, previous)
        }
    val focus = data.phase?.focus
    val e = efforts.lastOrNull { it.session in rows && (focus == null || it.exercise == focus) }
    val tip =
        e?.let {
                tipFor(
                    it.exercise,
                    it.session.day,
                    until.atStartOfDay(zone).toInstant().toEpochMilli(),
                )
            }
            ?.takeIf { it.evidence.isNotEmpty() }
    return Review(
        start,
        until,
        rows,
        if (priorEntries) null else data.goalAt(until.minusDays(1)),
        planned,
        planned.orEmpty().count { met(it, monday) },
        missed,
        tip,
    )
}

fun Analysis.defaultReport(): LocalDate {
    val first = data.profile?.firstDay?.calendar() ?: today
    return if (
        first >= week &&
            history.none { it.start.date(zone) < week } &&
            data.weights.none { it.day.calendar() < week }
    )
        week
    else week.minusWeeks(1)
}

fun Analysis.focusTip(focus: String? = data.phase?.focus): Tip? {
    val e = efforts.lastOrNull { focus == null || it.exercise == focus } ?: return null
    val tip = tipFor(e.exercise, e.session.day)
    return tip.takeIf {
        it.evidence.isNotEmpty() &&
            data.compatibleDay(e.session.day, e.exercise, it.last.goal) &&
            data.decisions.none { d -> d.key == it.key && d.rejected }
    }
}

fun Phase.milestone(attempt: Attempt, name: String): String? {
    if (goalKg == null || !attempt.complete || attempt.load != goalKg || attempt.sets.size != count)
        return null
    val gaps = gaps(attempt.sets)
    return when {
        gaps.sum() == 0 -> "Etappenziel erreicht. Du hast alle Zielsätze beim $name geschafft."
        gaps.sum() == 1 && gaps.last() == 1 ->
            "Beim $name fehlt dir im letzten Satz noch eine Wiederholung bis zu deinem Etappenziel."
        else ->
            "Beim $name fehlen dir insgesamt noch " +
                gaps.sum() +
                " Wiederholungen bis zu deinem Etappenziel."
    }
}

fun Decision.outcome(stats: Analysis): Outcome {
    val session = stats.history.find { it.id == resultSession } ?: return Outcome.OTHER
    val prior = stats.history.find { it.id == source }?.let { stats.data.attempt(it, exercise) }
    val actual = stats.data.attempt(session, exercise)
    return if (stats.current(this) && prior?.goal == actual?.goal && day == session.day)
        evaluate(this, actual)
    else Outcome.OTHER
}
