package de.gymos

import java.time.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ScenarioTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val monday = LocalDate.of(2026, 3, 9)
    private val phase = Phase(since = monday.toEpochDay(), mode = LOSE)

    private fun attempts(sums: List<Int>) =
        sums.mapIndexed { i, sum ->
            val start = monday.plusWeeks(i.toLong()).atStartOfDay(zone).toInstant().toEpochMilli()
            Attempt(
                WorkoutSession("A", start, start + 60000, active = null),
                Target(high = 10),
                List(3) { j ->
                    WorkoutSet(
                        "m",
                        j,
                        60.0,
                        sum / 3 + if (j < sum % 3) 1 else 0,
                        1,
                        confirmed = true,
                    )
                },
            )
        }

    private val means =
        listOf(80400, 80200, 80000, 79800, 79600, 79400, 80100).mapIndexed { i, y ->
            WeekMean(monday.plusWeeks(i.toLong()), y.toDouble(), 3)
        }

    @Test
    fun thresholds() {
        val values = attempts(listOf(25, 26, 27, 28))
        assertEquals(RangeEstimate(28.0, 29.0), strengthForecast(values, zone))
        for (sums in
            listOf(
                listOf(25, 25, 29, 30),
                listOf(26, 27, 26, 27),
                listOf(23, 26, 27, 28),
            )) assertNull(strengthForecast(attempts(sums), zone))
        val week = monday.plusWeeks(4)
        assertEquals(79600.0, weightForecast(means, week, phase)!!.next, .001)
        assertNull(weightForecast(means.drop(1), week, phase))
        assertNull(weightForecast(means.map { it.copy(days = 2) }, week, phase))
        assertNull(weightForecast(means, week, phase.copy(since = phase.since + 1)))
        assertNull(
            weightForecast(
                means.mapIndexed { i, w -> w.copy(grams = 90000.0 - 1000 * i) },
                week,
                phase,
            )
        )
        val d = monday.plusWeeks(2)
        assertEquals(
            167,
            Duration.between(d.atStartOfDay(zone), d.plusWeeks(1).atStartOfDay(zone))
                .toHours()
                .toInt(),
        )
        assertEquals(d, d.plusDays(6).monday())
    }

    @Test
    fun rollingEvaluation() {
        val sums = listOf(25, 26, 27, 28, 29, 28, 27, 26, 25)
        val rows = attempts(sums)
        val force =
            (4 until rows.size).mapNotNull { i ->
                strengthForecast(rows.take(i), zone)?.let { it to sums[i].toDouble() }
            }
        val weight =
            (4 until means.size).mapNotNull { i ->
                weightForecast(means.take(i), means[i].monday, phase)?.let { it to means[i].grams }
            }
        fun report(cases: List<Pair<RangeEstimate, Double>>, n: Int) {
            val error = cases.map { (r, v) -> abs(r.next - v) }.average()
            val baseline = cases.map { (r, v) -> abs(r.last - v) }.average()
            val hits = cases.count { (r, v) -> v in min(r.last, r.next)..max(r.last, r.next) }
            println("synthetic: ${cases.size}/$n error=$error baseline=$baseline hits=$hits")
            assertTrue(cases.isNotEmpty())
        }
        report(force, sums.size - 4)
        report(weight, means.size - 4)
        assertEquals(3, force.size)
        assertEquals(3, weight.size)
    }

    @Test
    fun calendarAndAppointments() {
        val date = monday.plusWeeks(2)
        val slot = Schedule(dayId = "fixed", name = "A", weekday = 1, since = monday.toEpochDay())
        val s = attempts(listOf(24, 25)).last().session
        val snapshot =
            Snapshot(
                schedule = listOf(slot),
                profiles = listOf(Profile(firstDay = monday.toEpochDay(), setup = "done")),
                sessions = listOf(s),
                phases = listOf(phase),
            )
        val review = Analysis(snapshot, date, zone).review(date.minusWeeks(1))
        assertEquals(0, review.matched)
        assertEquals(1, review.sessions.size)
        assertEquals(slot, review.missed)
        assertNull(
            Analysis(snapshot.copy(sessions = listOf(s.copy(day = "fixed"))), date, zone)
                .review(date.minusWeeks(1))
                .missed
        )
    }

    private fun fixture(): Snapshot {
        val attempts = attempts(listOf(30, 30))
        val ex = catalog.first()
        val plan = WorkoutPlan("Plan")
        val day = WorkoutPlanDay(plan.id, "A", 1)
        val sessions = attempts.map { it.session.copy(day = day.id) }
        val moves = sessions.map { WorkoutSessionExercise(it.id, ex.id, 0, attempts.first().goal) }
        return Snapshot(
            exercises = listOf(ex),
            plans = listOf(plan),
            days = listOf(day),
            targets = listOf(WorkoutPlanExercise(day.id, ex.id, 0, attempts.first().goal)),
            sessions = sessions,
            moves = moves,
            sets =
                moves.flatMap { move ->
                    attempts.first().sets.map { it.copy(id = uid(), move = move.id) }
                },
        )
    }

    @Test
    fun decisionScopeAndCorrection() {
        val base = fixture()
        val target = base.targets.single()
        val now = monday.plusWeeks(2)
        val tip = Analysis(base, now, zone).tipFor(target.exercise, target.day)
        assertEquals(Advice.RAISE, tip.reason)
        assertEquals(listOf(8, 8, 8), tip.reps)
        val d = tip.decision(base.sessions.last().end!!)
        val saved = base.copy(decisions = listOf(d))
        fun pending(s: Snapshot) =
            Analysis(s, now, zone).pending(target.day, target.exercise, target.goal)
        assertEquals(d, pending(saved))
        assertNull(Analysis(saved, now, zone).pending("other", target.exercise, target.goal))
        assertNull(pending(saved.copy(decisions = listOf(d.copy(rejected = true)))))
        assertNull(pending(saved.copy(decisions = listOf(d.copy(resultSession = "finished")))))
        assertNull(pending(saved.copy(sets = saved.sets.map { it.copy(reps = 9) })))
        assertNull(pending(saved.copy(sessions = saved.sessions.dropLast(1))))
        assertNull(pending(saved.copy(targets = listOf(target.copy(goal = Target(high = 12))))))
        assertNull(pending(saved.copy(phases = listOf(phase))))
        assertEquals(d, pending(decodeBackup(saved.backup())))
    }

    @Test
    fun durationAndShortVariant() {
        val base = fixture()
        val sessions =
            base.sessions.mapIndexed { i, s -> s.copy(end = s.start + listOf(42L, 48L)[i] * 60000) }
        val now = monday.plusWeeks(3)
        val stats = Analysis(base.copy(sessions = sessions), now, zone)
        val slot = stats.timeSlots().single()
        assertEquals(listOf(48L, 42L), slot.minutes)
        assertEquals(
            listOf(42L),
            Analysis(stats.data.copy(sets = base.sets.dropLast(1)), now, zone)
                .timeSlots()
                .single()
                .minutes,
        )
        val week =
            listOf(45L, 39L, 47L).mapIndexed { i, mins ->
                val s = sessions.first()
                slot.copy(
                    day = slot.day.copy(weekday = i * 2 + 1),
                    samples = listOf(s.copy(end = s.start + mins * 60000)),
                )
            }
        assertEquals(131L, week.weekMinutes())
        assertEquals(109L, week.weekMinutes()!! - week.last().minutes.first() + 25)
        assertNull(week.availableCount(emptyList()))
        assertEquals(2, week.availableCount(listOf(1, 5)))
        assertNull((week + slot.copy(samples = emptyList())).weekMinutes())
        val items =
            List(5) { i -> base.targets.first().copy(id = uid(), exercise = "e$i", pos = i) }
        val short = slot.copy(items = items).short("e4")
        assertEquals("e4", short.first().exercise)
        assertTrue(short.sumOf { it.goal.minutes() } <= 25 && short.size < items.size)
    }

    @Test
    fun conservativeThresholds() {
        val values = attempts(listOf(25, 26, 27, 28))
        for (r in listOf(null, 0)) assertNull(
            strengthForecast(
                values.map { v -> v.copy(sets = v.sets.map { it.copy(rir = r) }) },
                zone,
            )
        )
        val sameDay = values.last().copy(session = values.last().session.copy(start = values[2].session.start + 1))
        assertNull(strengthForecast(values.dropLast(1) + sameDay, zone))
        val other = values.last().copy(sets = values.last().sets.map { it.copy(kg = 65.0) })
        assertNull(strengthForecast(values.dropLast(1) + other, zone))
        assertNull(
            strengthForecast(
                values.dropLast(1) +
                    other.copy(
                        sets = values.last().sets,
                        session = other.session.copy(start = other.session.start + 22L * 86400000),
                    ),
                zone,
            )
        )
        val rows = attempts(listOf(30, 30)).map { it.copy(goal = Target(high = 10, step = 6.0)) }
        assertEquals(Advice.RAISE, advise(rows, catalog.first(), null).reason)
        assertEquals(
            Advice.UNSURE,
            advise(rows, catalog.first().copy(gear = "Unterstützt"), null).reason,
        )
        assertEquals(
            Advice.CHECK,
            advise(
                    rows.take(1) +
                        other.copy(
                            sets = other.sets.map { it.copy(kg = 55.0) },
                            goal = rows.first().goal,
                        ),
                    catalog.first(),
                    phase,
                    true,
                )
                .reason,
        )
    }

    @Test
    fun migratedWeekAndPause() {
        val base = fixture()
        val now = monday.plusWeeks(1).plusDays(2)
        val active =
            base.copy(
                profiles = listOf(Profile(firstDay = now.toEpochDay(), setup = "later")),
                weeks = listOf(WeekGoal(now.toEpochDay(), 4)),
            )
        val stats = Analysis(active, now, zone)
        assertEquals(4, active.weeklyOn(now))
        val current = stats.review(now.monday())
        assertNull(current.goal)
        assertEquals(1, current.sessions.size)
        assertNull(current.planned)
        assertNull(stats.review(monday).goal)
        val paused = Analysis(active.copy(phases = listOf(phase.copy(status = PAUSED))), now, zone)
        assertTrue(paused.series(base.exercises.single().id, base.days.single().id).isEmpty())
        assertTrue(runCatching { decodeBackup(base.copy(sets = emptyList()).backup()) }.isFailure)
    }

    @Test
    fun personalMilestoneAndFollowUp() {
        val base = fixture()
        val exercise = base.exercises.single()
        val target =
            Phase(
                since = monday.toEpochDay(),
                mode = BUILD,
                focus = exercise.id,
                goalKg = 60.0,
                count = 3,
                reps = 10,
            )
        val move = base.moves.last()
        val state =
            base.copy(
                phases = listOf(target),
                sets =
                    base.sets.map {
                        if (it.move == move.id && it.pos == 2) it.copy(reps = 9) else it
                    },
            )
        val now = monday.plusWeeks(3)
        val tip = Analysis(state, now, zone).focusTip()!!
        assertEquals(
            "Beim Bankdrücken fehlt dir im letzten Satz noch eine Wiederholung bis zu deinem Etappenziel.",
            target.milestone(tip.last, exercise.name),
        )
        assertNull(target.copy(goalKg = 62.5).milestone(tip.last, exercise.name))
        val decision = tip.decision(state.sessions.last().end!!)
        val follow =
            state.sessions
                .last()
                .copy(id = uid(), start = decision.created + 10, end = decision.created + 999)
        val next = move.copy(id = uid(), session = follow.id)
        val saved =
            state.copy(
                decisions = listOf(decision.copy(resultSession = follow.id)),
                sessions = state.sessions + follow,
                moves = state.moves + next,
                sets =
                    state.sets +
                        state.setsOf(move.id).map { it.copy(id = uid(), move = next.id, reps = 10) },
            )
        val d = saved.decisions.single()
        fun result(s: Snapshot) = d.outcome(Analysis(s, now, zone))
        assertEquals(Outcome.FULL, result(decodeBackup(saved.backup())))
        assertEquals(Outcome.OTHER, result(saved.copy(sets = saved.sets.dropLast(1))))
        assertEquals(
            Outcome.OTHER,
            result(
                saved.copy(
                    sets = saved.sets.map { if (it.move == next.id) it.copy(kg = 62.5) else it }
                )
            ),
        )
        assertEquals(
            Outcome.OTHER,
            result(
                saved.copy(
                    sessions = saved.sessions.dropLast(1) + follow.copy(end = null, active = 1)
                )
            ),
        )
        assertNull(
            Analysis(state.copy(decisions = listOf(decision.copy(rejected = true))), now, zone)
                .focusTip()
        )
    }
}
