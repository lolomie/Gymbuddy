package de.gymos

import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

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
    @Test fun localizedPresentationKeepsSetWireAndDecimalParser() {
        assertEquals(listOf("Arbeit", "Warm-up", "Dropsatz", "Supersatz"), kinds)
        assertEquals(R.string.ws_work, workoutKindResource(WORK))
        assertEquals(R.string.ws_warm, workoutKindResource(WARM))
        assertEquals(R.string.ws_drop, workoutKindResource("Dropsatz"))
        assertEquals(R.string.ws_super, workoutKindResource(SUPER))
        assertNull(workoutKindResource("Unknown"))
        assertEquals("62,5", workoutSetInput(62.5, Locale.GERMANY))
        assertEquals("62.5", workoutSetInput(62.5, Locale.UK))
        assertEquals("", workoutSetInput(0.0, Locale.GERMANY))
        assertEquals("", workoutSetInput(0.0, Locale.UK))
        assertEquals(62.5, "62,5".decimal()!!, 0.0)
        assertEquals(62.5, "62.5".decimal()!!, 0.0)
        assertEquals("3000", workoutSetInput(3000.0, Locale.UK))
        assertEquals("0,01", workoutSetInput(0.01, Locale.GERMANY))
        assertEquals("0.01", workoutSetInput(0.01, Locale.UK))
        assertTrue(WorkoutSet("move", 0, 62.5, 8, rir=2, kind=SUPER).valid())
    }
}
