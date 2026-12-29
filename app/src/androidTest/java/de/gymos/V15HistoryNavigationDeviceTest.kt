package de.gymos

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import kotlinx.serialization.encodeToString
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V15HistoryNavigationDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun directFilterAndResultReturnPreserveHistorySelection() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val holder = ViewModelStore()
        try {
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(Store(db, context)) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            val day = LocalDate.now(vm.store.clock)
            val start = day.minusDays(1).atStartOfDay(vm.store.clock.zone).toInstant().toEpochMilli()
            val push = Exercise("QA Drücken", "Brust", "Langhantel", id="qa-push")
            val pull = Exercise("QA Ziehen", "Rücken", "Kurzhanteln", id="qa-pull")
            val a = WorkoutSession("QA Drucktraining", start, start+600_000, active=null)
            val b = WorkoutSession("QA Zugtraining", start+3_600_000, start+4_200_000, active=null)
            val ma = WorkoutSessionExercise(a.id,push.id,0,Target())
            val mb = WorkoutSessionExercise(b.id,pull.id,0,Target())
            val data = Snapshot(exercises=listOf(push,pull), sessions=listOf(a,b), moves=listOf(ma,mb),
                sets=listOf(WorkoutSet(ma.id,0,50.0,8,rir=2,confirmed=true), WorkoutSet(mb.id,0,20.0,10,rir=2,confirmed=true)),
                profiles=listOf(Profile(firstDay=day.minusDays(1).toEpochDay(),setup="done",showWeight=false)),
                settings=listOf(NotificationSettings(extra=backupFormat.encodeToString(Options(quotes=false)))))
            compose.setContent { GymTheme(false) { GymScreen(data,vm) {} } }
            compose.onNodeWithText("Fortschritt").performClick()
            compose.onNodeWithText("Verlauf").performScrollTo().performClick()
            compose.onNodeWithText("‹  Fortschritt").assertExists()
            compose.onNodeWithText("Alle Übungen ▾").performScrollTo().performClick()
            compose.onNodeWithText(push.label).performClick()
            compose.onNodeWithText("QA Drucktraining").performScrollTo().performClick()
            compose.onNodeWithText("Dein Trainingsfazit").assertExists()
            compose.onNodeWithText("‹  Verlauf").assertExists()
            compose.onNodeWithText("Sätze ansehen und korrigieren").performScrollTo().performClick()
            compose.onNodeWithText("‹  Ergebnis").performScrollTo().performClick()
            compose.onNodeWithText("Fertig").performScrollTo().performClick()
            compose.onNodeWithText(push.label + " ▾").assertExists()
            compose.onNodeWithText("QA Drucktraining").assertExists()
            compose.onNodeWithText("QA Zugtraining").assertDoesNotExist()
            compose.onNodeWithText(push.label + " ▾").performScrollTo().performClick()
            compose.onNodeWithText("Alle Übungen").performClick()
            compose.onNodeWithText("QA Zugtraining").assertExists()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
