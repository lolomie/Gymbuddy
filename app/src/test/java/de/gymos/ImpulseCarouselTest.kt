package de.gymos

import org.junit.Assert.*
import org.junit.Test

class ImpulseCarouselTest {
    private val reading = Reading(1, "1-Beast-Normal", "stamp:0.0.0", "Dein Fokus", "Dein erster Schritt zählt.", "Ein ruhiger Anfang.")
    @Test fun wrapsAndPreservesCuratedStyle() {
        val pages = impulsePages(reading)
        assertTrue(pages.size >= 4)
        assertEquals(reading.short, pages.first().short)
        assertTrue(pages.drop(1).all { it.short in edition[1].drop(1).take(4) })
        assertEquals(pages.lastIndex, nextImpulseIndex(0, -1, pages.size))
        assertEquals(0, nextImpulseIndex(pages.lastIndex, 1, pages.size))
    }
    @Test fun filtersAndDeduplicatesGeneratedText() {
        val candidate = "Geduld ist der Anfang von Fortschritt."
        assertEquals(candidate, validatedGeneratedImpulse(candidate))
        for (unsafe in listOf("Fokus! Trainiere trotz Schmerzen.", "Mut! Du bist wertlos.", "Fortschritt bei 200 kg.",
            "Fokus https://example.com", "<think>Geduld</think>", "Fokus! Keine Pause.")) assertNull(unsafe, validatedGeneratedImpulse(unsafe))
        val first = appendGeneratedImpulse(emptyList(), candidate, impulsePages(reading))
        assertEquals(listOf(candidate), first)
        assertEquals(first, appendGeneratedImpulse(first, "Geduld ist der Anfang von Fortschritt!", impulsePages(reading)))
        assertTrue(impulsePages(reading, first).last().generated)
        val older = (1..8).map { "Geduld und Fokus bringen Fortschritt " + ('a' + it) + "." }
        assertEquals(8, appendGeneratedImpulse(older, candidate, impulsePages(reading)).size)
    }
}
