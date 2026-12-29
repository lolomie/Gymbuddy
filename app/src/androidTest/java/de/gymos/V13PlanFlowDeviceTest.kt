package de.gymos

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V13PlanFlowDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun previewAndExplicitSaveKeepExistingPlan() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val oldPlan = WorkoutPlan("Vorhandener QA-Plan", id = "qa-existing-plan", enabled = true)
            val oldDay = WorkoutPlanDay(oldPlan.id, "QA Dienstag", 2, id = "qa-existing-day")
            val oldTarget = WorkoutPlanExercise(oldDay.id, catalog.first().id, 0, id = "qa-existing-target")
            val initial = runBlocking {
                store.dao.insertExercise(catalog)
                store.plan(PlanDraft(oldPlan, listOf(DayDraft(oldDay, listOf(oldTarget)))))
                store.dao.read()
            }
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            var open by mutableStateOf(true)
            compose.setContent {
                GymTheme(false) { if (open) PlanGeneratorSheet(initial, vm) { open = false } }
            }
            fun press(text: String) = compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()
            press("Weiter")
            press("Weiter")
            compose.onNodeWithText("Planvorschlag erstellen").assertIsNotEnabled()
            listOf("Maschine", "Kurzhanteln", "Körpergewicht").forEach { press(it) }
            press("Planvorschlag erstellen")
            compose.onNodeWithText("VORSCHAU · LOKAL ERSTELLT").assertExists()
            compose.onNodeWithText("Neuer Plan · zunächst inaktiv. Deine bisherigen Pläne bleiben unverändert.").assertExists()
            assertEquals(listOf(oldPlan), runBlocking { store.dao.plans() })
            press("Plan bearbeiten und übernehmen")
            compose.onNodeWithText("Plan bearbeiten").assertExists()
            assertEquals(listOf(oldPlan), runBlocking { store.dao.plans() })
            press("Plan hinzufügen")
            compose.waitUntil(timeoutMillis = 10_000) { !open }
            val result = runBlocking { store.dao.read() }
            assertEquals(2, result.plans.size)
            assertEquals(oldPlan, result.plans.single { it.id == oldPlan.id })
            assertEquals(oldDay, result.days.single { it.id == oldDay.id })
            assertEquals(oldTarget, result.targets.single { it.id == oldTarget.id })
            val created = result.plans.single { it.id != oldPlan.id }
            assertEquals(false, created.enabled)
            val createdDays = result.days.filter { it.plan == created.id }
            assertEquals(setOf(1, 3, 5), createdDays.map { it.weekday }.toSet())
            assertTrue(createdDays.all { day -> result.targetsOf(day.id).isNotEmpty() })
            assertTrue(result.schedule.none { slot -> createdDays.any { it.id == slot.dayId } })
            assertTrue(result.sessions.isEmpty())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
