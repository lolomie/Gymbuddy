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
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V15LiveWorkoutDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun primaryConfirmationBeforeOptionalRows() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val exercise = catalog.first()
            val session = WorkoutSession("QA-Live")
            val move = WorkoutSessionExercise(session.id, exercise.id, 0, Target(count=2, seconds=0))
            val first = WorkoutSet(move.id, 0, 50.0, 8, rir=2)
            val second = WorkoutSet(move.id, 1, 50.0, 8, rir=2)
            runBlocking {
                store.dao.insertExercise(catalog)
                store.dao.save(session); store.dao.save(move); store.dao.save(first); store.dao.save(second)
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
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                            data?.live?.let { Workout(Analysis(checkNotNull(data)), it, vm, {}) {} }
                        }
                    }
                }
            }
            compose.waitUntil(60_000) { vm.data.value != null }
            val disclosure = "Satzübersicht"
            compose.onNodeWithText(disclosure).assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Geschlossen"))
            compose.onNodeWithContentDescription(workoutSetAccessibility(1, first)).assertDoesNotExist()
            compose.onNodeWithText("Satz bestätigen").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10_000) { vm.data.value?.sets?.any { it.id==first.id && it.confirmed } == true }
            val saved = runBlocking { store.dao.read() }
            assertEquals(1, saved.sets.count { it.confirmed }); assertEquals(0L, saved.live?.pause)
            compose.onNodeWithText("Letzten Satz korrigieren").performScrollTo().performClick()
            compose.onNodeWithText("Korrektur speichern").performScrollTo().assertIsDisplayed()
            compose.onNodeWithContentDescription("Schließen").assertIsDisplayed().performClick()
            compose.onNodeWithText(disclosure).performScrollTo().performClick()
            compose.onNodeWithContentDescription(workoutSetAccessibility(1, first.copy(confirmed=true))).performScrollTo().assertIsDisplayed()
            compose.onNodeWithContentDescription(workoutSetAccessibility(2, second)).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("+ Satz").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Training abschließen").performScrollTo().assertIsDisplayed()
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
