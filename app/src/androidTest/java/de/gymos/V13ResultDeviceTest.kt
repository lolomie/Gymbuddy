package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.*
import kotlinx.serialization.encodeToString
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V13ResultDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun summaryAndDetailsRemainReachableAtLargeFont() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val holder = ViewModelStore()
        try {
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(Store(db, context)) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            val day = LocalDate.of(2026, 1, 7)
            val zone = ZoneOffset.UTC
            val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val exercise = Exercise("QA Bankdrücken", "Brust", "Langhantel", id = "qa-exercise")
            val session = WorkoutSession("QA Training", start, start + 600_000, active = null)
            val move = WorkoutSessionExercise(session.id, exercise.id, 0, Target())
            val otherExercise = Exercise("QA Zweite Übung", "Rücken", "Langhantel", id = "qa-other-exercise")
            val otherSession = WorkoutSession("QA Zweites Training", start + 3_600_000, start + 4_200_000, active = null)
            val otherMove = WorkoutSessionExercise(otherSession.id, otherExercise.id, 0, Target())
            val data = Snapshot(exercises = listOf(exercise, otherExercise), sessions = listOf(session, otherSession), moves = listOf(move, otherMove),
                sets = listOf(WorkoutSet(move.id, 0, 50.0, 8, rir = 2, confirmed = true),
                    WorkoutSet(move.id, 1, 20.0, 5, rir = 3, kind = WARM, confirmed = true),
                    WorkoutSet(move.id, 2, 70.0, 11, rir = 2, confirmed = false),
                    WorkoutSet(otherMove.id, 0, 50.0, 10, rir = 2, confirmed = true)),
                settings = listOf(NotificationSettings(extra = backupFormat.encodeToString(Options(quotes = false)))))
            val stats = Analysis(data, day, zone)
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f), LocalMotion provides false) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) { DayResult(stats, session, vm) }
                    }
                }
            }
            compose.onNodeWithText("900 kg").assertExists()
            compose.onNodeWithText("Diese Einheit · 400 kg · 1 Arbeitssatz · 8 Wdh.").assertExists()
            compose.onNodeWithText("Dein Trainingsfazit").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("1 bestätigter Arbeitssatz und 8 Wiederholungen gespeichert.").assertExists()
            compose.onNodeWithText("NÄCHSTE EINHEIT").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Prognose · QA Bankdrücken: Vollständige reguläre Arbeitssätze mit gleicher Last fehlen.").assertExists()
            compose.onNodeWithText("QA Bankdrücken").assertDoesNotExist()
            compose.onNodeWithText("Trainingsdetails ansehen").performScrollTo().performClick()
            compose.onNodeWithText("QA Bankdrücken").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("50 kg × 8 · RIR 2").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("20 kg × 5 · RIR 3").assertDoesNotExist()
            compose.onNodeWithText("70 kg × 11 · RIR 2").assertDoesNotExist()
            compose.onNodeWithText("QA Zweite Übung").assertDoesNotExist()
            compose.onNodeWithText("50 kg × 10 · RIR 2").assertDoesNotExist()
            compose.onNodeWithText("Details ausblenden").performScrollTo().performClick()
            compose.onNodeWithText("QA Bankdrücken").assertDoesNotExist()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
    @Test fun settingsDisclosureKeepsActionsReachable() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val holder = ViewModelStore()
        try {
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(Store(db, context)) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            compose.setContent {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    GymTheme(false) { Settings(Snapshot(), vm, exportBackup = {}, close = {}) }
                }
            }
            fun press(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsDisplayed().performClick()
            fun back() = compose.onNodeWithContentDescription("Zurück").assertIsDisplayed().performClick()
            compose.onNodeWithText("Alle Daten löschen").assertDoesNotExist()
            compose.onNodeWithText("Geräte-KI").assertDoesNotExist()
            press("Coach & Motivation")
            compose.onNodeWithText("Geräte-KI").performScrollTo().assertIsDisplayed()
            press("Motivation")
            compose.onNodeWithText("MOTIVATIONSSTIL").performScrollTo().assertIsDisplayed()
            back()
            compose.onNodeWithText("Geräte-KI").assertExists()
            back()
            compose.onNodeWithText("Geräte-KI").assertDoesNotExist()
            press("Darstellung")
            compose.onNodeWithText("Haptisches Feedback").performScrollTo().assertIsDisplayed()
            back()
            press("Datenschutz & Dateien")
            compose.onNodeWithText("JSON-Backup erstellen").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Backup wiederherstellen").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Alle Daten löschen").performScrollTo().assertIsDisplayed()
            back()
            compose.onNodeWithText("Alle Daten löschen").assertDoesNotExist()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }

}
