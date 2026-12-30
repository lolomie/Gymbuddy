package de.gymos

import androidx.compose.runtime.CompositionLocalProvider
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
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanGeneratorLocaleDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun localizedGeneratorRejectsUnsafeDaysAndPreservesSavedNames() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val db=Room.inMemoryDatabaseBuilder(context,GymDatabase::class.java).build()
        val store=Store(db,context)
        val holder=ViewModelStore()
        try {
            runBlocking { store.dao.insertExercise(catalog) }
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory=object: ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T: ViewModel> create(modelClass: Class<T>):T=GymViewModel(store) as T
                }
                vm=ViewModelProvider(holder,factory)[GymViewModel::class.java]
            }
            fun t(de:String,en:String)=if(BuildConfig.LOCALE_PILOT)en else de
            compose.setContent {
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f),LocalGymLocalePilot provides "en") {
                    GymTheme(false){PlanGeneratorSheet(Snapshot(exercises=catalog),vm){}}
                }
            }
            fun press(text:String)=compose.onNodeWithText(text).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText(t("Was ist dein Ziel?","What is your goal?")).performScrollTo().assertIsDisplayed()
            press(t("Kraft","Strength")); press(t("Erfahren","Intermediate")); press(t("Weiter","Next"))
            press(t("Mittwoch","Wednesday")); press(t("Freitag","Friday")); press(t("Dienstag","Tuesday")); press(t("Weiter","Next"))
            press(t("Maschine","Machine")); press(t("Kurzhanteln","Dumbbells")); press(t("Körpergewicht","Bodyweight")); press(t("Planvorschlag erstellen","Create plan suggestion"))
            compose.onNodeWithText(t("Für Ganzkörpertraining sollte zwischen zwei Einheiten mindestens ein freier Tag liegen. Wähle andere Tage.","For full-body training, leave at least one free day between sessions. Choose other days.")).performScrollTo().assertExists()
            compose.onNodeWithContentDescription(t("Zurück","Back")).performClick()
            press(t("Dienstag","Tuesday")); press(t("Mittwoch","Wednesday")); press(t("Freitag","Friday")); press(t("60 Min.","60 min")); press(t("Weiter","Next"))
            press(t("Planvorschlag erstellen","Create plan suggestion"))
            compose.onNodeWithText(t("Vorschau · lokal erstellt","Preview · created locally")).performScrollTo().assertExists()
            compose.onNodeWithText("Ganzkörper · 3 Tage").performScrollTo().assertExists()
            compose.onNodeWithText(t("Mo · Ganzkörper","Mon · Ganzkörper")).performScrollTo().assertExists()
            val note=t("Lokal erstellt. Zeit ist geschätzt, inklusive Aufwärmen. Übungen, Tempo und Last selbst anpassen; bei Beschwerden nicht weitertrainieren.","Created locally. Time is estimated, including warm-up. Adjust exercises, pace and load yourself; do not continue training if you have symptoms.")
            compose.onNodeWithText(note).performScrollTo().assertExists()
            if(BuildConfig.LOCALE_PILOT) compose.onNodeWithText("Plan and exercise names are saved data. The plan editor is not translated in this pilot.").performScrollTo().assertExists()
            compose.onNodeWithText(t("Plan bearbeiten und übernehmen","Edit and accept plan")).performScrollTo().assertIsDisplayed()
            val saved=runBlocking { store.dao.read() }; assertTrue(saved.plans.isEmpty()); assertTrue(saved.sessions.isEmpty())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync{holder.clear()};db.close()
        }
    }
}
