package de.gymos

import org.junit.Assert.*
import org.junit.Test

class WorkoutRowsTest {
    @Test fun compactAtSmallWidthOrLargeFont() {
        assertTrue(compactWorkoutRows(320f, 1f))
        assertTrue(compactWorkoutRows(412f, 2f))
        assertFalse(compactWorkoutRows(412f, 1f))
        val row = WorkoutSet("move", 0, 60.0, 10, rir = 2, kind = SUPER, confirmed = true)
        val label = workoutSetAccessibility(1, row)
        assertTrue(label.contains("Satz 1"))
        assertTrue(label.contains("60 kg"))
        assertTrue(label.contains("10 Wiederholungen"))
        assertTrue(label.contains("Supersatz"))
        assertTrue(label.contains("Reserve 2"))
    }
}
