package de.gymos

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class LocaleFormatsTest {
    @Test fun plannedLanguagesRemainLockedUntilExplicitRelease() {
        assertEquals(setOf("de","en","sv","fr","es","nl","it","ja","ko","ar"),gymLanguageTags.keys)
        assertEquals(Locale.GERMANY,gymDisplayLocale("en",listOf(Locale.UK)))
        assertEquals(Locale.UK,gymDisplayLocale("en",listOf(Locale.GERMANY),setOf("de","en")))
        assertEquals(Locale.US,gymDisplayLocale("system",listOf(Locale.US),setOf("de","en")))
        assertEquals(Locale.GERMANY,gymDisplayLocale("zh",listOf(Locale.US),setOf("de","en")))
        assertEquals(Locale.GERMANY,gymDisplayLocale("system",listOf(Locale.US)))
    }
    @Test fun localizedInputIsStrictAndDoesNotMutateWireValues() {
        assertEquals(BigDecimal("62.5"),workoutDecimalInput("62,5",Locale.GERMANY))
        assertEquals(BigDecimal("62.5"),workoutDecimalInput("62.5",Locale.UK))
        val ar=Locale.forLanguageTag("ar")
        assertEquals(BigDecimal("62.5"),workoutDecimalInput("٦٢${DecimalFormatSymbols.getInstance(ar).decimalSeparator}٥",ar))
        listOf("1.000","+1","1e3","1\n2","1.2.3","1,2.3",".5","1."," 1","999999999").forEach { assertNull(workoutDecimalInput(it,Locale.GERMANY)) }
        assertNull(workoutDecimalInput("1,000",Locale.UK));assertNull(workoutDecimalText(Double.NaN,Locale.GERMANY))
        assertEquals("62,5",workoutDecimalText(62.5,Locale.GERMANY))
        val date=LocalDate.of(2026,1,7)
        for(tag in gymLanguageTags.values) assertTrue(workoutDateText(date,Locale.forLanguageTag(tag)).isNotBlank())
        assertEquals("2026-01-07",date.toString())
    }
}
