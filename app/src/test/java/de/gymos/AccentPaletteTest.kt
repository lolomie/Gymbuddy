package de.gymos

import kotlin.math.pow
import org.junit.Assert.*
import org.junit.Test

class AccentPaletteTest {
    private fun luminance(rgb: Int): Double {
        fun channel(shift: Int): Double {
            val x = ((rgb shr shift) and 255) / 255.0
            return if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4)
        }
        return .2126 * channel(16) + .7152 * channel(8) + .0722 * channel(0)
    }
    private fun ratio(a: Int, b: Int): Double {
        val x = luminance(a); val y = luminance(b)
        return (maxOf(x, y) + .05) / (minOf(x, y) + .05)
    }
    @Test fun allTenPalettesHaveAccessibleSurfaceAndContainerPairs() {
        assertEquals(10, accentPalettes.size)
        assertEquals(10, accentPalettes.map { it.id }.distinct().size)
        for (p in accentPalettes) {
            for (bg in listOf(0x101310, 0x1C221C, 0x263025)) assertTrue(p.id + " dark", ratio(p.bright, bg) >= 4.5)
            for (bg in listOf(0xffffff, 0xF5F7F1, 0xE6EDDD)) assertTrue(p.id + " light", ratio(p.deep, bg) >= 4.5)
            assertTrue(p.id + " button", ratio(0xffffff, p.deep) >= 4.5)
            assertTrue(p.id + " hero", ratio(p.onBright, p.bright) >= 4.5)
            assertTrue(p.id + " hero secondary", ratio(p.softOnBright, p.bright) >= 4.5)
        }
        val lime = accentPalette("lime")
        assertEquals(0xD8F872, lime.bright)
        assertEquals(0x3B5C09, lime.deep)
        assertEquals(0x17210F, lime.onBright)
        assertEquals(0x263317, lime.softOnBright)
    }
    @Test fun disabledPreviewNeverActivatesPaidCandidateOrUnknownId() {
        assertEquals("lime", effectiveAccentId("pink", false))
        assertEquals("pink", effectiveAccentId("pink", true))
        assertEquals("lime", effectiveAccentId("bogus", true))
        assertEquals("lime", effectiveAccentId(null, true))
        assertFalse(canApplyAccent("pink", false))
        assertFalse(canApplyAccent("bogus", true))
        assertTrue(canApplyAccent("lime", false))
        assertFalse(Snapshot().backup().contains("accentPaletteId"))
    }
}
