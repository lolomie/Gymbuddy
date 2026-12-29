package de.gymos

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class LogicTest {
    private val date = LocalDate.of(2026, 5, 11)
    private val start = date.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val bench = catalog.first()
    private val session = WorkoutSession("Push", start, start + 3600000, active = null)
    private val move = WorkoutSessionExercise(session.id, bench.id, 0, Target())

    private fun row(kg: Double, reps: Int, pos: Int = 0) =
        WorkoutSet(move.id, pos, kg, reps, confirmed = true)

    private val plan = draft("Push/Pull/Legs")
    private val planned =
        Snapshot(
            catalog,
            listOf(plan.plan),
            plan.days.map { it.day },
            plan.days.flatMap { it.items },
            settings = listOf(NotificationSettings(enabled = true)),
        )
    private val data =
        planned.copy(
            sessions = listOf(session),
            moves = listOf(move),
            sets = listOf(row(60.0, 10), row(65.0, 8, 1), row(65.0, 8, 2)),
        )
    private val now = date.atTime(18, 30)

    @Test
    fun trainingPlanAndLibrary() {
        assertTrue(catalog.size >= 100)
        assertEquals(catalog.size, catalog.map { it.id }.distinct().size)
        assertEquals(muscles.toSet(), catalog.map { it.muscle }.toSet())
        assertEquals(listOf(1, 3, 5), plan.days.map { it.day.weekday })
        val copy = plan.duplicate()
        assertNotEquals(copy.plan.id, plan.plan.id)
        assertTrue(
            copy.days.all { day ->
                day.items.all {
                    it.day == day.day.id && catalog.contains(data.exercise(it.exercise))
                }
            }
        )
    }

    @Test
    fun volumeAndExclusions() {
        val rows =
            data.sets + row(20.0, 10).copy(kind = WARM) + row(200.0, 1).copy(confirmed = false)
        assertEquals(1640.0, rows.volume(), 0.001)
        assertEquals(1640.0, Analysis(data, date).volume(date), 0.001)
        assertEquals(
            0.0,
            Analysis(data.copy(sessions = listOf(session.copy(end = null))), date).volume(date),
            0.001,
        )
    }

    @Test
    fun onlyCompletedWorkCounts() {
        val warm = data.copy(sets = data.sets.map { it.copy(kind = WARM) })
        assertTrue(Analysis(warm).efforts.isEmpty())
        assertEquals(0.0, Analysis(warm).volume(date), 0.0)
        val active = data.copy(sessions = listOf(session.copy(end = null, active = 1)))
        assertEquals(1640.0, active.sets.volume(), .001)
        assertTrue(Analysis(active).efforts.isEmpty())
        assertTrue(
            Analysis(data.copy(sets = data.sets.map { it.copy(confirmed = false) }))
                .records
                .isEmpty()
        )
    }

    @Test
    fun epleyBoundaries() {
        assertEquals(100.0, row(100.0, 1).epley()!!, 0.001)
        assertEquals(80.0, row(60.0, 10).epley()!!, 0.001)
        assertNull(row(100.0, 13).epley())
    }

    @Test
    fun historyUpdatesRecords() {
        val second = session.copy(id = uid(), start = start + 5000)
        val next = move.copy(id = uid(), session = second.id)
        val more =
            data.copy(
                sessions = listOf(session, second),
                moves = listOf(move, next),
                sets =
                    data.sets +
                        row(65.0, 10).copy(move = next.id) +
                        row(85.0, 12, 1).copy(move = next.id),
            )
        assertEquals(4, Analysis(more).records.size)
        assertTrue(
            Analysis(more.copy(sets = data.sets + row(40.0, 1).copy(move = next.id)))
                .records
                .isEmpty()
        )
        assertTrue(
            Analysis(more.copy(moves = listOf(move, next.copy(exercise = catalog[1].id))))
                .records
                .isEmpty()
        )
        assertTrue(Analysis(Snapshot()).records.isEmpty())
    }

    @Test
    fun adviceRequiresEvidenceAndReserve() {
        fun attempt(load: Double, daysEarlier: Int = 0) =
            Attempt(session.copy(start = session.start - daysEarlier * 86400000L), Target(), List(3) { row(load, 12, it).copy(rir = 1) })
        fun result(vararg values: Double) =
            advise(values.mapIndexed { i, load -> attempt(load, values.lastIndex - i) }, bench, null)
        assertEquals(62.5, result(60.0, 60.0).kg!!, .001)
        assertEquals(Advice.STEP, result(10.0, 10.0).reason)
        assertEquals(Advice.BASE, result(60.0).reason)
        assertEquals(Advice.CHECK, result(70.0, 65.0, 60.0).reason)
        val last =
            attempt(60.0)
                .copy(
                    goal = Target(high = 10),
                    sets = listOf(10, 10, 9).mapIndexed { i, r -> row(60.0, r, i).copy(rir = 1) },
                )
        val previous = last.copy(session = last.session.copy(start = last.session.start - 86400000L))
        val tip = advise(listOf(previous, last), bench, null)
        assertNull(advise(listOf(last, last), bench, null).kg)
        assertNull(advise(listOf(previous.copy(sets = previous.sets.map { it.copy(kg = 55.0) }), last), bench, null).kg)
        assertEquals(listOf(10, 10, 10), tip.reps)
        for (r in listOf(0, null)) assertNull(
            advise(listOf(previous, last.copy(sets = last.sets.map { it.copy(rir = r) })), bench, null)
                .kg
        )
        assertNull(advise(listOf(previous, last.copy(sets = last.sets.drop(1))), bench, null).kg)
        val target = tip.decision(start).copy(load = 62.5, repetitions = "8,8,8")
        val trial = last.copy(sets = listOf(8, 8, 7).mapIndexed { i, r -> row(62.5, r, i) })
        assertEquals(Outcome.PART, evaluate(target, trial))
        assertEquals(Outcome.OTHER, evaluate(target, null))
        assertEquals(Outcome.OTHER, evaluate(target, last))
        assertEquals(
            Outcome.FULL,
            evaluate(target, trial.copy(sets = trial.sets.map { it.copy(reps = 8) })),
        )
    }

    @Test
    fun reminderTimeRestDaysAndDuplicates() {
        val event = events(planned, now).single()
        assertTrue(event.key.startsWith("plan"))
        assertTrue(events(planned, now.plusDays(1)).isEmpty())
        assertTrue(events(data, now).isEmpty())
        assertTrue(events(planned, now.plusHours(2)).single().key.startsWith("miss"))
        assertTrue(events(planned, now.withHour(23)).isEmpty())
        assertTrue(
            events(planned.copy(logs = listOf(NotificationLog(event.key, date.toString()))), now)
                .isEmpty()
        )
        assertTrue(events(planned.copy(settings = emptyList()), now).isEmpty())
        assertTrue(
            events(data.copy(goals = listOf(UserGoal(1))), now).single().key.startsWith("goal")
        )
        assertTrue(events(data, now.plusWeeks(1)).any { it.key.startsWith("report") })
    }

    @Test
    fun exportRoundTrip() {
        assertEquals(data, decodeBackup(data.backup()))
        assertTrue(data.csv().contains("Bankdrücken"))
        assertEquals(4, data.csv().trim().lines().size)
    }

    @Test
    fun weeklyBoundaryAndGoalLimit() {
        val sunday = date.minusDays(1)
        assertEquals(0, Analysis(data, sunday).count)
        assertEquals(1, Analysis(data, date).count)
        assertEquals(0, Analysis(data, date.plusWeeks(1)).count)
        val sent = NotificationLog("plan-$date", date.toString())
        val prefs = NotificationSettings(enabled = true, limit = 1)
        assertTrue(
            events(
                    data.copy(
                        goals = listOf(UserGoal(1)),
                        logs = listOf(sent),
                        settings = listOf(prefs),
                    ),
                    now,
                )
                .isEmpty()
        )
        assertTrue(
            events(planned.copy(sessions = listOf(session.copy(end = null, active = 1))), now)
                .isEmpty()
        )
    }

    @Test
    fun loadAndRepetitionBoundaries() {
        assertTrue(row(0.01, 1).valid())
        assertFalse(row(50.0, 0).valid())
        assertFalse(row(50.0, 8).copy(rir = 11).valid())
        assertTrue(row(50.0, 8).copy(rir = 0).valid())
        assertEquals(
            1200.0,
            listOf(row(60.0, 10).copy(kind = SUPER), row(60.0, 10).copy(kind = "Dropsatz"))
                .volume(),
            0.001,
        )
        assertEquals(0.0, listOf(row(60.0, 10).copy(kind = WARM)).volume(), 0.001)
    }

    @Test
    fun weightsAndPhaseGoals() {
        assertEquals(79700, grams("79,7"))
        assertEquals(79700, grams("79.7"))
        listOf("0", "-1", "1.0001", "NaN", "9999999", "").forEach { assertNull(grams(it)) }
        val day = date.toEpochDay()
        val snapshot =
            data.copy(
                weights = listOf(Weighing(day, 79700)),
                weeks = listOf(WeekGoal(day, 4), WeekGoal(day + 7, 2)),
            )
        assertTrue(snapshot.checkWeight(day, 79700, date))
        assertTrue(runCatching { snapshot.checkWeight(day + 1, 80000, date) }.isFailure)
        assertEquals(4, snapshot.goalAt(date))
        assertNull(snapshot.goalAt(date.minusDays(1)))
        assertEquals(2, snapshot.goalAt(date.plusWeeks(1)))
        assertEquals(
            listOf(0, 0, 1),
            Phase(since = day, mode = BUILD, goalKg = 60.0)
                .gaps(listOf(10, 10, 9).map { row(60.0, it) }),
        )
        assertEquals(snapshot, decodeBackup(snapshot.backup()))
    }

    @Test
    fun backupCompatibility() {
        val old =
            data.copy(
                goals = listOf(UserGoal(4)),
                sessions = listOf(session.copy(active = 1, end = null, pause = start + 1000)),
            )
        val tree =
            backupFormat.parseToJsonElement(old.copy(version = 2).backup())
                as kotlinx.serialization.json.JsonObject
        val v2 =
            kotlinx.serialization.json.JsonObject(
                tree.filterKeys {
                    it !in listOf("profiles", "phases", "weights", "weeks", "schedule", "decisions")
                }
            )
        assertEquals(old, decodeBackup(v2.toString()))
        assertTrue(runCatching { decodeBackup(old.copy(version = 5).backup()) }.isFailure)
        val day = date.toEpochDay()
        val full =
            data.copy(
                profiles = listOf(Profile(firstDay = day, setup = "done")),
                weights = listOf(Weighing(day, 79700)),
                weeks = listOf(WeekGoal(day, 4)),
                phases = listOf(Phase(since = day, mode = LOSE)),
                schedule = data.days.map { it.slot(day) },
            )
        assertEquals(full, decodeBackup(full.backup()))
        assertTrue(
            runCatching { decodeBackup(full.copy(weights = full.weights + full.weights).backup()) }
                .isFailure
        )
        assertTrue(
            runCatching { decodeBackup(full.copy(exercises = emptyList()).backup()) }.isFailure
        )
        assertEquals("Datum;kg\n$date;79,7", full.weightCsv())
    }

    @Test
    fun rejectInvalidData() {
        assertFalse(row(Double.NaN, 10).valid())
        assertFalse(row(-1.0, 2).valid())
        assertFalse(Target(low = 15, high = 8).valid())
        assertThrows(IllegalArgumentException::class.java) {
            decodeBackup(data.copy(sets = listOf(row(10.0, 0))).backup())
        }
        assertThrows(IllegalArgumentException::class.java) { decodeBackup("kaputt") }
        assertThrows(IllegalArgumentException::class.java) { decodeBackup("{}") }
    }

    @Test
    fun verifiedExportRoundTrip() {
        val history = data.copy(
            light = true,
            sets = data.sets.map { it.copy(kg = 62.75) },
            targets = data.targets.map { it.copy(goal = it.goal.copy(step = 1.25)) },
        )
        for (snapshot in listOf(Snapshot(), Snapshot(exercises = catalog), planned, history)) {
            val file = java.io.ByteArrayOutputStream()
            snapshot.writeBackup({ file }, { file.toByteArray().inputStream() })
            assertTrue(file.size() > 0)
            assertEquals(snapshot, decodeBackup(file.toString("UTF-8")))
        }
    }

    @Test
    fun incompletePlanCannotReplaceExistingData() {
        for (incomplete in listOf(planned.copy(days = emptyList(), targets = emptyList()),
                                  planned.copy(targets = emptyList()))) {
            assertThrows(IllegalArgumentException::class.java) { decodeBackup(incomplete.backup()) }
        }
    }

    @Test
    fun publishedFileMustRetainItsContentsAndSize() {
        val bytes = data.backup().toByteArray()
        val size = bytes.size.toLong()
        verifySize(size, size)
        for (reported in listOf(null, 0L, size - 1, size + 1)) {
            assertThrows(IllegalStateException::class.java) { verifySize(size, reported) }
        }
        val file = java.io.ByteArrayOutputStream()
        assertThrows(IllegalStateException::class.java) {
            data.writeBackup({ file }, { file.toByteArray().inputStream() }, { file.reset() })
        }
    }

    @Test
    fun failedStorageCannotReportSuccess() {
        val bytes = data.backup().toByteArray()
        for (readBack in listOf(byteArrayOf(), bytes.dropLast(1).toByteArray(), bytes + 0, bytes.reversedArray())) {
            assertTrue(runCatching {
                data.writeBackup({ java.io.ByteArrayOutputStream() }, { readBack.inputStream() })
            }.isFailure)
        }
        val broken = object : java.io.OutputStream() {
            override fun write(b: Int) { throw java.io.IOException("full") }
        }
        assertTrue(runCatching { data.writeBackup({ broken }, { bytes.inputStream() }) }.isFailure)
        assertTrue(runCatching { data.writeBackup({ null }, { null }) }.isFailure)
        assertTrue(runCatching { data.writeBackup({ java.io.ByteArrayOutputStream() }, { null }) }.isFailure)
        var opened = false
        assertTrue(runCatching {
            data.copy(exercises = emptyList()).writeBackup({ opened = true; null }, { null })
        }.isFailure)
        assertFalse(opened)
    }
}
