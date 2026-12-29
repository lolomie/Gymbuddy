package de.gymos

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardioLocaleDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cardioEntryHistoryAndEditUsePilotLabelsButKeepWireValues() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val day = LocalDate.now(store.clock)
            val start = day.minusDays(3).atStartOfDay(store.clock.zone).toInstant().toEpochMilli()
            val strength = WorkoutSession("Synthetic strength fixture", start, start + 360_000, active = null)
            val move = WorkoutSessionExercise(strength.id, catalog.first().id, 0, Target(count = 1))
            val work = WorkoutSet(move.id, 0, 12.5, 9, rir = 2, confirmed = true)
            runBlocking {
                store.dao.insertExercise(catalog)
                store.dao.save(Profile(firstDay = day.minusDays(14).toEpochDay(), setup = "done", showWeight = false))
                store.dao.save(NotificationSettings(extra = backupFormat.encodeToString(Options(quotes = false))))
                store.dao.save(strength); store.dao.save(move); store.dao.save(work)
            }
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            val translated = BuildConfig.LOCALE_PILOT
            fun t(de: String, en: String) = if (translated) en else de
            compose.setContent {
                val data by vm.data.collectAsState()
                val density = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(density.density, 2f),
                    LocalGymLocalePilot provides "en",
                ) { GymTheme(false) { data?.let { GymScreen(it, vm) {} } } }
            }
            compose.waitUntil(60_000) { vm.data.value != null }
            val capture = t("Cardio erfassen", "Log cardio")
            // Today and Training share the same localized control. Navigation IDs unchanged.
            compose.onNodeWithText(capture).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Training").performClick()
            fun press(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
            compose.onNodeWithText(capture).performScrollTo().assertIsDisplayed()
            // v22 standalone library route must remain discoverable in both modes.
            press("Übungsbibliothek")
            press(t("Cardio / Ausdauer", "Cardio / endurance"))
            val save = t("Cardio speichern", "Save cardio")
            compose.onNodeWithText(save).performScrollTo().assertIsNotEnabled()
            press(t("Sportart auswählen ▾", "Choose activity ▾"))
            compose.onNodeWithText(t("Rudern", "Rowing")).performClick()
            compose.onNodeWithText(t("Dauer · Minuten", "Duration · minutes")).performScrollTo().performTextInput("17")
            compose.onNodeWithText(t("Distanz · km (optional)", "Distance · km (optional)")).performScrollTo().performTextInput(t("1,234", "1.234"))
            val more = t("Weitere Angaben", "More details")
            press(more)
            compose.onNodeWithText(more).assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription,t("Geöffnet","Expanded")))
            compose.onNodeWithText(t("Intensität · 1–10 (optional)", "Intensity · 1–10 (optional)")).performScrollTo().performTextInput("4")
            press(save)
            compose.waitUntil(10_000) { vm.data.value?.cardio?.size == 1 }
            val saved = runBlocking { store.dao.read() }
            val row = saved.cardio.single()
            assertEquals("row", row.modality); assertEquals(1234, row.distanceMeters); assertEquals(17, row.minutes)
            assertEquals(4, row.intensity); assertEquals(day.toEpochDay(), row.day)
            assertEquals(listOf(strength), saved.sessions); assertEquals(listOf(work), saved.sets)
            assertTrue(saved.cardioCsv().startsWith("Datum;Art;Dauer_min;Distanz_m;Intensität_1_10;Notiz"))
            assertTrue(saved.cardioCsv().contains(";\"row\";\"17\";\"1234\";\"4\";"))
            compose.onNodeWithText(t("Fortschritt", "Progress")).performClick()
            press(t("Cardio-Verlauf", "Cardio history"))
            press(t("Diese Woche", "This week"))
            press(t("Alle", "All"))
            compose.onNodeWithText(t("1 Cardio-Einheit · Krafttraining und Rekorde bleiben separat.", "1 cardio session · Strength training and records stay separate.")).assertExists()
            val stats = t("Statistik nach Sportart", "Statistics by activity")
            press(stats)
            compose.onNodeWithText(t("1,234 km erfasst · 1 von 1 mit Distanz", "1.234 km logged · 1 of 1 with distance")).assertExists()
            press(stats)
            press(t("Rudern", "Rowing"))
            // Display-format change does not rewrite the saved exact distance.
            compose.onNodeWithText(t("1,234", "1.234")).assertExists()
            press(t("Gestern auswählen", "Choose yesterday"))
            press(t("Änderungen speichern", "Save changes"))
            compose.waitUntil(10_000) { vm.data.value?.cardio?.singleOrNull()?.day == day.minusDays(1).toEpochDay() }
            val edited = runBlocking { store.dao.read() }
            assertEquals(row.id, edited.cardio.single().id); assertEquals(1234, edited.cardio.single().distanceMeters)
            assertEquals("row", edited.cardio.single().modality); assertEquals(listOf(work), edited.sets)
            assertEquals(listOf(strength), edited.sessions)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
