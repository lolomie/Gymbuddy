package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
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
class WorkoutSetLocaleDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun setCaptureAndHistoricalCorrectionKeepWireValuesAtLargeFont() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val store = Store(db, context)
        val holder = ViewModelStore()
        try {
            val exercise = catalog.first()
            val live = WorkoutSession("Synthetic live")
            val move = WorkoutSessionExercise(live.id, exercise.id, 0, Target(count=2, seconds=0))
            val first = WorkoutSet(move.id, 0, 50.0, 8, rir=2)
            val second = WorkoutSet(move.id, 1, 50.0, 8, rir=2)
            val past = WorkoutSession("Synthetic historical", start=live.start-86400000L, end=live.start-86040000L, active=null)
            val pastMove = WorkoutSessionExercise(past.id, exercise.id, 0, Target(count=1, seconds=0))
            val pastSet = WorkoutSet(pastMove.id, 0, 50.0, 8, rir=2, kind=WORK, confirmed=true)
            runBlocking {
                store.dao.insertExercise(catalog)
                store.dao.save(live); store.dao.save(move); store.dao.save(first); store.dao.save(second)
                store.dao.save(past); store.dao.save(pastMove); store.dao.save(pastSet)
            }
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
            }
            var historical by mutableStateOf(false)
            var pilot by mutableStateOf<String?>("en")
            fun t(de:String,en:String)=if(BuildConfig.LOCALE_PILOT) en else de
            compose.setContent {
                val data by vm.data.collectAsState()
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f), LocalGymLocalePilot provides pilot) {
                    GymTheme(false) {
                        key(historical) {
                            Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                                data?.let { d ->
                                    (if(historical) d.sessions.firstOrNull{ it.id==past.id } else d.live)?.let {
                                        Workout(Analysis(d),it,vm,{}){}
                                    }
                                }
                            }
                        }
                    }
                }
            }
            compose.waitUntil(60_000) { vm.data.value != null }
            val disclosure=t("Satzübersicht","Set overview")
            val closed=t("Geschlossen","Collapsed")
            compose.onNodeWithText(disclosure).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,closed))
            compose.onNodeWithContentDescription(t("Satz 1, 50 kg, 8 Wiederholungen, Arbeit, Reserve 2","Set 1, 50 kg, 8 repetitions, Work set, reserve 2")).assertDoesNotExist()
            compose.onNodeWithText(t("Satz bestätigen","Confirm set")).performScrollTo().assertIsEnabled().assertIsDisplayed()
            compose.onNodeWithText(t("Satz 1 · Vorschlag","Set 1 · Suggestion")).performScrollTo()
            compose.onNodeWithText(t("Arbeit ▾","Work set ▾")).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText(t("Supersatz","Superset")).performClick()
            compose.onNodeWithText(t("Direkt zur nächsten Übung wechseln. Die Pause entfällt.","Move straight to the next exercise. Skip the rest period.")).performScrollTo().assertExists()
            compose.onNodeWithContentDescription(t("Gewicht · kg","Weight · kg")).performScrollTo().performTextReplacement(t("62,5","62.5"))
            compose.onNodeWithText(t("Satz bestätigen","Confirm set")).performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10_000) { vm.data.value?.sets?.any { it.id==first.id && it.confirmed }==true }
            val savedLive=runBlocking{store.dao.read()}
            assertEquals(first.copy(kg=62.5,kind=SUPER,confirmed=true),savedLive.sets.single{it.id==first.id})
            assertEquals(second,savedLive.sets.single{it.id==second.id})
            assertEquals(pastSet,savedLive.sets.single{it.id==pastSet.id})
            assertEquals(0L,savedLive.live?.pause)
            compose.onNodeWithText(disclosure).performScrollTo().performClick()
            compose.onNodeWithContentDescription(t("Satz 1, 62,5 kg, 8 Wiederholungen, Supersatz, Reserve 2","Set 1, 62.5 kg, 8 repetitions, Superset, reserve 2"))
                .performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,t("Bestätigt","Confirmed")))
            compose.runOnIdle{historical=true}
            compose.onNodeWithText("Sätze ansehen und korrigieren").performScrollTo().performClick()
            val oldLabel=t("Satz 1, 50 kg, 8 Wiederholungen, Arbeit, Reserve 2","Set 1, 50 kg, 8 repetitions, Work set, reserve 2")
            compose.onNodeWithContentDescription(oldLabel).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText(t("Korrektur speichern","Save correction")).performScrollTo().assertIsEnabled()
            compose.onNodeWithContentDescription(t("Gewicht · kg","Weight · kg")).performScrollTo().performTextReplacement(t("63,25","63.25"))
            compose.onNodeWithText(t("Korrektur speichern","Save correction")).performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10_000){vm.data.value?.sets?.any{it.id==pastSet.id && it.kg==63.25}==true}
            val saved=runBlocking{store.dao.read()}
            assertEquals(pastSet.copy(kg=63.25),saved.sets.single{it.id==pastSet.id})
            assertEquals(past,saved.sessions.single{it.id==past.id})
            assertEquals(first.copy(kg=62.5,kind=SUPER,confirmed=true),saved.sets.single{it.id==first.id})
            assertEquals(second,saved.sets.single{it.id==second.id})
            compose.onNodeWithContentDescription(t("Satz 1, 63,25 kg, 8 Wiederholungen, Arbeit, Reserve 2","Set 1, 63.25 kg, 8 repetitions, Work set, reserve 2")).performScrollTo().assertIsDisplayed()
            compose.runOnIdle{pilot=null}
            compose.onNodeWithContentDescription("Satz 1, 63,25 kg, 8 Wiederholungen, Arbeit, Reserve 2").performScrollTo()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,"Bestätigt"))
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync{holder.clear()}
            db.close()
        }
    }
}
