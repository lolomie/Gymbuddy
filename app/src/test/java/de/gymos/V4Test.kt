package de.gymos

import java.time.*
import org.junit.*
import org.junit.Assert.*

class V4Test {
    @Test
    fun expiredOrChanged() {
        val p = PauseState("first", 0, 10000)
        assertFalse(p.due(9999))
        assertTrue(p.due(10000))
        assertFalse(p.due(131000))
        assertFalse(p.copy(end = 40000).valid(p.generation, 10001))
        assertFalse(p.copy(id = "second").valid(p.generation, 1))
        assertNull(WorkoutSession("X").timer)
    }

    @Test
    fun week() {
        val plan = draft("Ganzkörper")
        val data = Snapshot(plans = listOf(plan.plan), days = plan.days.map { it.day })
        val a = Analysis(data, LocalDate.of(2026, 12, 27))
        assertTrue(a.weekLines(true).first().contains("21"))
        assertEquals(7, a.weekLines(false).size)
        assertTrue(data.copy(plans = listOf(plan.plan.copy(enabled = false))).activeDays.isEmpty())
    }

    @Test
    fun sharing() {
        val d = draft("Ganzkörper")
        val s = Snapshot(exercises = catalog)
        val raw = transferJson.encodeToString(PlanFile.serializer(), d.file(s))
        val p = parsePlan("```json\n$raw\n```")
        val copy =
            p.draftWith(
                p.days.flatMap { it.exercises }.associateWith { it.matches(catalog).single() }
            )
        assertEquals(false, copy.plan.enabled)
        assertNotEquals(d.plan.id, copy.plan.id)
        assertEquals(p, copy.file(s))
        for (broken in
            listOf(
                raw.dropLast(2),
                raw.replace("\"count\":3", "\"count\":31"),
                raw.replace("\"count\":3,", ""),
                raw.replace("\"step\":2.5", "\"step\":0.001"),
                raw.replaceFirst("{", "{\"name\":\"dup\","),
                s.backup(),
                "x".repeat(FILE_LIMIT + 1),
            )) {
            assertTrue(runCatching { parsePlan(broken) }.isFailure)
        }
        assertTrue(
            FileMove(name = "Test", gear = "Maschine", goal = Target()).matches(catalog).isEmpty()
        )
        val bench = catalog.first()
        assertEquals(
            2,
            FileMove(name = bench.name, gear = bench.gear, goal = Target())
                .matches(listOf(bench, bench.copy(id = uid())))
                .size,
        )
    }

    @Test
    fun totals() {
        val date = LocalDate.of(2026, 1, 5)
        val t = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val sessions =
            listOf(0L, 0L, 14L).map {
                WorkoutSession(
                    "A",
                    start = t + it * 86400000,
                    end = t + it * 86400000 + 10,
                    active = null,
                )
            }
        val moves = sessions.map { WorkoutSessionExercise(it.id, "test", 0, Target()) }
        val sets =
            moves.flatMap { m ->
                listOf(
                    WorkoutSet(m.id, 0, 110.0, 25, confirmed = true),
                    WorkoutSet(m.id, 1, 50.0, 3, kind = WARM, confirmed = true),
                    WorkoutSet(m.id, 2, 100.0, 3),
                )
            }
        val data =
            Snapshot(
                sessions = sessions,
                moves = moves,
                sets = sets,
                weeks = listOf(WeekGoal(date.toEpochDay(), 1)),
            )
        fun a(d: Snapshot) = Analysis(d, date.plusWeeks(2), ZoneOffset.UTC)
        assertEquals("5,5 t", a(data).volumeOn(date).tonnes())
        assertEquals(1 to 1, a(data).runWeeks())
        assertEquals(
            2 to 2,
            a(
                    data.copy(
                        settings =
                            listOf(
                                NotificationSettings(
                                    extra = """{"restWeeks":[${date.plusWeeks(1).toEpochDay()}]}"""
                                )
                            )
                    )
                )
                .runWeeks(),
        )
        assertEquals(2750.0, a(data.copy(sessions = sessions.drop(1))).volumeOn(date), 0.01)
    }

    @Test
    fun links() {
        assertTrue(safeLink("https://open.spotify.com/playlist/abc"))
        assertFalse(safeLink("javascript:alert(1)"))
        assertFalse(safeLink("https://name:secret@example.com"))
    }

    @Test
    fun distinctVariants() {
        assertTrue(catalog.size >= 1000)
        assertEquals(108, catalog.count { it.id.startsWith("base-") })
        assertEquals(catalog.size, catalog.distinctBy { it.label.normal() }.size)
        assertTrue(catalog.all { aliases(it.id).isNotEmpty() })
        for (gear in gearTypes.take(4)) {
            val ex =
                FileMove(name = "Shrugs", gear = gear, goal = Target()).matches(catalog).single()
            assertTrue(ex.matchesName("Schulterheben"))
        }
    }

    @Test
    fun challengeImport() {
        val raw =
            """{"format":"gymos.challenge","schemaVersion":1,"monday":"2026-01-05","workouts":3}"""
        assertEquals(3, challenge(raw).workouts)
        assertTrue(runCatching { challenge(raw.replace("01-05", "01-06")) }.isFailure)
        assertTrue(runCatching { parsePlan(raw) }.isFailure)
    }

    @Test
    fun v3WithoutColumns() {
        val s =
            Snapshot(
                settings = listOf(NotificationSettings()),
                sessions = listOf(WorkoutSession("Live")),
            )
        val raw =
            s.copy(version = 3)
                .backup()
                .replace(",\"timerId\":null,\"timerStart\":null", "")
                .replace(",\"extra\":null", "")
        assertEquals(s, decodeBackup(raw))
    }

    @Test
    fun calendarBerlin() {
        val week = LocalDate.of(2026, 1, 5)
        val d = WorkoutPlanDay("a", "Brust, Rücken; Beine\nÜbung", 1, minute = 1080)
        val items =
            listOf(Appointment(d, week.atTime(18, 0).atZone(ZoneId.of("Europe/Berlin")), 60))
        val ics = calendarFile(items, Instant.EPOCH)
        assertTrue(ics.contains("DTSTART:20260105T170000Z\r\nDTEND:20260105T180000Z"))
        assertTrue(ics.contains("Brust\\, Rücken\\; Beine\\nÜbung"))
        assertEquals(
            ics.lines().first { it.startsWith("UID") },
            calendarFile(items, Instant.now()).lines().first { it.startsWith("UID") },
        )
    }
}
