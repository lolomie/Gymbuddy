package de.gymos

import java.time.*
import kotlinx.serialization.encodeToString
import org.junit.*
import org.junit.Assert.*

class V42Test {
    val day = LocalDate.of(2026, 1, 7)
    val time = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val ex = catalog.first()
    val plan = WorkoutPlan("Kraft")
    val d = WorkoutPlanDay(plan.id, "Push", 3)
    val t = WorkoutPlanExercise(d.id, ex.id, 0)
    val sessions =
        (1..2).map {
            WorkoutSession(
                "Push",
                time - it * 86400000L,
                time - it * 86400000L + 1000,
                day = d.id,
                active = null,
            )
        }
    val moves = sessions.map { WorkoutSessionExercise(it.id, ex.id, 0, Target()) }
    val sets =
        moves.flatMap { m ->
            (0..2).map {
                WorkoutSet(
                    m.id,
                    it,
                    62.5,
                    if (m == moves.first()) 10 else 9,
                    rir = 2,
                    confirmed = true,
                )
            }
        }
    val snap = Snapshot(catalog, listOf(plan), listOf(d), listOf(t), sessions, moves, sets)

    fun analysis(s: Snapshot = snap) = Analysis(s, day, ZoneOffset.UTC)

    fun options(o: Options) =
        snap.copy(settings = listOf(NotificationSettings(extra = backupFormat.encodeToString(o))))

    @Test
    fun readiness() {
        val live = WorkoutSession("Live", time)
        val s =
            options(Options(checkins = mapOf(live.id to "Wenig Energie")))
                .copy(sessions = sessions + live)
        assertTrue(analysis(s).voice().brief.contains("kürzen"))
        assertFalse(
            analysis(snap.copy(sessions = sessions + live)).voice().brief.contains("kürzen")
        )
        assertEquals(snap.targets, decodeBackup(s.backup()).targets)
    }

    @Test
    fun time() {
        val slot = TimeSlot(d, listOf(t, t.copy(exercise = "focus", id = uid())), emptyList())
        assertEquals("focus", slot.short("focus", 8).single().exercise)
        assertTrue(slot.short(null, 1).isEmpty())
        assertTrue(slot.short(null, 30).isEmpty())
        assertEquals(90, slot.items.first().goal.seconds)
    }

    @Test
    fun swap() {
        val alt = snap.alternatives(moves.first())
        assertTrue(alt.size in 1..3)
        assertTrue(alt.all { it.id != ex.id && it.muscle == ex.muscle })
        assertTrue(
            options(Options(gears = setOf("Unterstützt"))).alternatives(moves.first()).isEmpty()
        )
        assertTrue(
            options(Options(hidden = alt.map { it.id }.toSet())).alternatives(moves.first()).none {
                it in alt
            }
        )
    }

    @Test
    fun machine() {
        val m = Machine(ex.id, "West", "4", "5", "eng", 1.25, "")
        val e = ex.copy(id = uid())
        val s =
            options(Options(machines = mapOf(e.id to m), preferred = mapOf(ex.id to e.id)))
                .copy(exercises = catalog + e)
        val copy = decodeBackup(s.backup())
        assertEquals(e.id to Target(step = 1.25), copy.equipment(ex.id, Target()))
        assertTrue(analysis(copy).series(e.id, d.id).isEmpty())
        assertEquals(ex.id, snap.equipment(ex.id, Target()).first)
        assertThrows(IllegalArgumentException::class.java) {
            options(Options(preferred = mapOf(ex.id to e.id))).validate()
        }
    }

    @Test
    fun prep() {
        val r = sets.first().copy(confirmed = false)
        val rows = warmups(ex, listOf(r), 2.5)
        assertEquals(2, rows.size)
        assertTrue(rows.all { it.kind == WARM && !it.confirmed && it.kg < r.kg })
        assertEquals(0.0, rows.map { it.copy(confirmed = true) }.volume(), 0.0)
        assertTrue(warmups(ex, listOf(r.copy(kg = 0.0)), 2.5).isEmpty())
        assertTrue(warmups(ex, listOf(sets.first()), 2.5).isEmpty())
        assertTrue(warmups(ex.copy(gear = "Unterstützt"), listOf(r), 2.5).isEmpty())
    }

    @Test
    fun search() {
        for ((label, query) in
            listOf(
                "Shrugs" to "shruggs",
                "Latzug" to "latzug",
                "Bankdrücken" to "bankdruecken",
                "Bench Press" to "benchpress",
            )) assertTrue(label.searchKey().near(query.searchKey()))
        assertFalse("latzug".near("bank"))
        assertEquals("Latzug", ex.copy(name = "Latzug · breit").family)
    }

    @Test
    fun comparison() {
        fun value(s: Snapshot) = analysis(s).comparisonFor(sessions.first())
        assertTrue(value(snap)!!.contains("30 statt 27"))
        assertNull(value(snap.copy(sets = sets.dropLast(1))))
        assertNull(
            value(snap.copy(moves = listOf(moves.first(), moves.last().copy(skipped = true))))
        )
        assertNull(
            value(
                snap.copy(
                    moves = listOf(moves.first(), moves.last().copy(goal = Target(high = 14)))
                )
            )
        )
        assertNull(
            value(
                snap.copy(moves = listOf(moves.first(), moves.last().copy(exercise = "different")))
            )
        )
        assertTrue(
            value(snap.copy(sets = sets.dropLast(1) + sets.last().copy(reps = 10)))!!.contains(
                "statt 28"
            )
        )
    }

    @Test
    fun muscles() {
        val b = analysis().balance()
        assertEquals(3, b.planned["Brust"])
        assertEquals(6, b.actual["Brust"])
        assertEquals(6, b.secondary["Trizeps"])
        assertTrue(analysis(Snapshot()).balance().actual.isEmpty())
        val free =
            snap.copy(days = emptyList(), sets = sets.dropLast(1) + sets.last().copy(kind = WARM))
        assertEquals(5, analysis(free).balance().actual["Brust"])
        assertTrue(analysis(free).balance().planned.isEmpty())
    }

    @Test
    fun vision() {
        val o =
            Options(
                vision = "Beweglich bleiben",
                reviewDay = day.plusWeeks(4).toEpochDay(),
                fitness = true,
            )
        val s = decodeBackup(options(o).backup())
        assertEquals(o, s.options)
        assertEquals(snap.history, s.history)
        assertEquals("", snap.options.vision)
        assertNull(snap.options.reviewDay)
    }

    @Test
    fun week() {
        val tip = analysis().proposals().single()
        assertEquals(listOf(10, 10, 11), tip.reps)
        assertTrue(
            analysis(snap.copy(decisions = listOf(tip.decision(time)))).proposals().isEmpty()
        )
        assertTrue(analysis(snap.copy(sets = sets.dropLast(1))).proposals().isEmpty())
        assertTrue(
            analysis(snap.copy(sessions = sessions + WorkoutSession("Frei"))).proposals().isEmpty()
        )
        assertTrue(
            analysis(options(Options(restWeeks = setOf(day.monday().toEpochDay()))))
                .proposals()
                .isEmpty()
        )
    }

    @Test
    fun editorial() {
        assertEquals(ex.id, analysis().plannedTip()?.exercise)
        assertNull(analysis(snap.copy(sets = emptyList())).plannedTip())
        assertEquals(12, voices.size)
        assertTrue(voices.all { it.size == 12 })
        assertEquals(144, voices.flatten().distinct().size)
        assertEquals(analysis().voice(), analysis().voice())
    }
}
