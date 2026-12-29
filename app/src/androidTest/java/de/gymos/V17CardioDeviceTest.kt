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
class V17CardioDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun retrospectiveEntryAndEditKeepStrengthDataSeparate() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val day = LocalDate.now(store.clock)
            val start = day.minusDays(3).atStartOfDay(store.clock.zone).toInstant().toEpochMilli()
            val strength = WorkoutSession("QA synthetische Krafteinheit", start, start + 360_000, active = null)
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
            compose.setContent {
                val data by vm.data.collectAsState()
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) { GymTheme(false) { data?.let { GymScreen(it, vm) {} } } }
            }
            compose.waitUntil(60_000) { vm.data.value != null }
            fun press(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
            press("Cardio erfassen")
            compose.onNodeWithText("Cardio speichern").assertIsNotEnabled()
            press("Sportart auswählen ▾")
            compose.onNodeWithText(CardioModality.ROW.label).performClick()
            compose.onNodeWithText("Dauer · Minuten").performScrollTo().performTextInput("17")
            compose.onNodeWithText("Distanz · km (optional)").performScrollTo().performTextInput("1,234")
            press("Weitere Angaben")
            compose.onNodeWithText("Intensität · 1–10 (optional)").performScrollTo().performTextInput("4")
            press("Cardio speichern")
            compose.waitUntil(10_000) { vm.data.value?.cardio?.size == 1 }
            val saved = runBlocking { store.dao.read() }
            val row = saved.cardio.single()
            assertEquals(day.toEpochDay(), row.day); assertEquals(CardioModality.ROW.key, row.modality)
            assertEquals(17, row.minutes); assertEquals(1234, row.distanceMeters); assertEquals(4, row.intensity)
            assertEquals(listOf(strength), saved.sessions); assertEquals(listOf(work), saved.sets)
            val stats = Analysis(saved, day, store.clock.zone)
            assertEquals(112.5, stats.efforts.single().volume, 0.001); assertTrue(stats.records.isEmpty())
            compose.onNodeWithText("Heute · 17 Min. erfasst").assertExists()
            compose.onNodeWithText("Fortschritt").performClick()
            press("Cardio-Verlauf")
            compose.onNodeWithText("17 Min.").assertExists()
            press("Statistik nach Sportart")
            compose.onNodeWithText("1,234 km erfasst · 1 von 1 mit Distanz").assertExists()
            press("Statistik nach Sportart")
            press(CardioModality.ROW.label)
            press(CardioModality.ROW.label + " ▾")
            compose.onNodeWithText(CardioModality.STAIRS.label).performClick()
            compose.onNodeWithText("Distanz · km (optional)").assertDoesNotExist()
            press("Gestern auswählen")
            press("Änderungen speichern")
            compose.waitUntil(10_000) { vm.data.value?.cardio?.singleOrNull()?.modality == CardioModality.STAIRS.key }
            val edited = runBlocking { store.dao.read() }
            assertEquals(row.id, edited.cardio.single().id); assertNull(edited.cardio.single().distanceMeters)
            assertEquals(day.minusDays(1).toEpochDay(), edited.cardio.single().day)
            assertEquals(17, edited.cardio.single().minutes); assertEquals(listOf(work), edited.sets)
            assertEquals(listOf(strength), edited.sessions)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }

    @Test fun trainingAndStandaloneExerciseCatalogMakeCardioDiscoverable() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val day = LocalDate.now(store.clock)
            runBlocking {
                store.dao.insertExercise(catalog)
                store.dao.save(Profile(firstDay = day.minusDays(14).toEpochDay(), setup = "done", showWeight = false))
                store.dao.save(NotificationSettings(extra = backupFormat.encodeToString(Options(quotes = false))))
            }
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            compose.setContent {
                val data by vm.data.collectAsState()
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) { GymTheme(false) { data?.let { GymScreen(it, vm) {} } } }
            }
            compose.waitUntil(60_000) { vm.data.value != null }
            fun press(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
            compose.onNodeWithText("Training").performClick()
            compose.onNodeWithText("Cardio erfassen").assertIsDisplayed()
            compose.onNodeWithText("Cardio-Verlauf").assertExists()
            press("Übungsbibliothek")
            compose.onNodeWithText("Cardio / Ausdauer").assertIsDisplayed()
            press("Cardio / Ausdauer")
            compose.onNodeWithText("Dauer · Minuten").assertExists()
            press("Sportart auswählen ▾")
            compose.onNodeWithText(CardioModality.RUN.label).performClick()
            compose.onNodeWithText("Dauer · Minuten").performScrollTo().performTextInput("13")
            compose.onNodeWithText("Distanz · km (optional)").performScrollTo().performTextInput("2,345")
            press("Cardio speichern")
            compose.waitUntil(10_000) { vm.data.value?.cardio?.size == 1 }
            val saved = runBlocking { store.dao.read() }
            val row = saved.cardio.single()
            assertEquals(day.toEpochDay(), row.day); assertEquals(CardioModality.RUN.key, row.modality)
            assertEquals(13, row.minutes); assertEquals(2345, row.distanceMeters)
            assertTrue(saved.sessions.isEmpty()); assertTrue(saved.sets.isEmpty()); assertNull(saved.live)
            press("Cardio-Verlauf")
            compose.onNodeWithText("13 Min.").assertExists()
            compose.onNodeWithText(CardioModality.RUN.label).assertExists()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
