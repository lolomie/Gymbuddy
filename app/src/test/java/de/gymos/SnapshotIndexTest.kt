package de.gymos

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SnapshotIndexTest {
    @Test fun lookupPreservesOriginalOrderingAndBackupBytes() {
        val first = catalog.first()
        val second = first.copy(name = "Synthetic duplicate")
        val s = WorkoutSession("Synthetic session", 1000L, 2000L, active = null, id = "qa-session")
        val one = WorkoutSessionExercise(s.id, first.id, 2, Target(), id = "qa-move1")
        val two = one.copy(pos = 0, id = "qa-move2")
        val three = one.copy(pos = 0, id = "qa-move3")
        val r1 = WorkoutSet(one.id, 1, 18.0, 3, confirmed = true, id = "qa-set1")
        val r2 = r1.copy(pos = 0, id = "qa-set2")
        val r3 = r1.copy(pos = 0, id = "qa-set3")
        val target = WorkoutPlanExercise("qa-day", first.id, 2, id = "qa-target1")
        val f = Snapshot(exercises = listOf(first, second), sessions = listOf(s),
            moves = listOf(one, two, three), sets = listOf(r1, r2, r3),
            targets = listOf(target, target.copy(pos = 0, id = "qa-target2")))
        val before = f.backup()
        assertEquals(first, f.exercise(first.id))
        assertEquals(listOf(two, three, one), f.movesOf(s.id))
        assertEquals(listOf(r2, r3, r1), f.setsOf(one.id))
        assertEquals(f.targets.filter { it.day == "qa-day" }.sortedBy { it.pos }, f.targetsOf("qa-day"))
        assertTrue(f.movesOf("missing").isEmpty())
        assertTrue(f.targetsOf("missing").isEmpty())
        assertThrows(NoSuchElementException::class.java) { f.exercise("missing") }
        assertEquals(listOf(s), f.history)
        assertNull(f.live)
        assertEquals(before, f.backup())
        assertEquals(second, f.copy(exercises = listOf(second)).exercise(first.id))
    }

    @Test fun analysisKeepsExactHistoricalWeeklyCalculations() {
        val base = V42Test()
        val a = base.analysis()
        val week = a.week
        assertEquals(a.history.count { it.start.date(a.zone).monday() == week }, a.weekCount(week))
        assertEquals(a.efforts.filter { it.day.monday() == week }.sumOf { it.volume }, a.volume(week), 0.000001)
        assertEquals(0, a.weekCount(week.plusDays(1)))
        assertEquals(0.0, a.volume(week.plusDays(1)), 0.000001)
        a.history.forEach { s -> assertEquals(a.efforts.filter { it.session == s }, a.effortRows(s)) }
        val backupBefore = base.snap.backup()
        a.records; a.efforts; base.snap.history; base.snap.setsOf("missing")
        assertEquals(backupBefore, base.snap.backup())
        assertEquals(base.snap, decodeBackup(backupBefore))
    }
}
