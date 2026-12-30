package de.gymos

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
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
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TodayLocaleDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun restCalendarAndSavedResultRoutesKeepStableWeekSemantics() {
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val db=Room.inMemoryDatabaseBuilder(context,GymDatabase::class.java).build()
        val day=LocalDate.of(2026,12,29)
        val zone=ZoneId.of("Europe/Berlin")
        val instant=day.atTime(12,0).atZone(zone).toInstant()
        val store=Store(db,context,Clock.fixed(instant,zone))
        val holder=ViewModelStore()
        try {
            val plan=WorkoutPlan("Synthetic plan",enabled=true)
            val planDay=WorkoutPlanDay(plan.id,"Synthetic Wednesday",3)
            val target=WorkoutPlanExercise(planDay.id,catalog.first().id,0,Target(count=1,seconds=0))
            val scheduled=planDay.slot(day.minusDays(1).toEpochDay())
            runBlocking {
                store.dao.insertExercise(catalog)
                store.dao.save(Profile(firstDay=day.minusDays(14).toEpochDay(),setup="done",showWeight=false))
                store.dao.save(NotificationSettings(extra=backupFormat.encodeToString(Options(quotes=false,memory=false))))
                store.dao.save(plan);store.dao.save(planDay);store.dao.save(target);store.dao.save(scheduled)
            }
            lateinit var vm:GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory=object:ViewModelProvider.Factory{
                    @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T=GymViewModel(store) as T
                }
                vm=ViewModelProvider(holder,factory)[GymViewModel::class.java]
            }
            var pilot by mutableStateOf<String?>("en")
            fun t(de:String,en:String)=if(BuildConfig.LOCALE_PILOT)en else de
            compose.setContent {
                val data by vm.data.collectAsState()
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f),LocalGymLocalePilot provides pilot) {
                    GymTheme(false){data?.let{GymScreen(it,vm){}}}
                }
            }
            compose.waitUntil(60_000){vm.data.value!=null}
            fun press(text:String)=compose.onNodeWithText(text).performScrollTo().assertIsDisplayed().performClick()
            fun weekDate(date:String,state:String)=compose.onNodeWithContentDescription(date,useUnmergedTree=true)
                .performScrollTo().assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription,state))
            compose.onNodeWithText(t("GEPLANTER RUHETAG","PLANNED REST DAY")).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(t("Dienstag, 29. Dezember","Tuesday, 29 December")).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(t("Nächste Einheit · Synthetic Wednesday","Next session · Synthetic Wednesday")).performScrollTo().assertExists()
            compose.onNodeWithText(t("Dein nächstes Training steht am 30.12.26 an.","Your next session is on 30/12/26.")).performScrollTo().assertExists()
            weekDate(t("Dienstag, 29. Dezember","Tuesday, 29 December"),t("Heute, Kein Training geplant","Today, No training planned"))
            weekDate(t("Mittwoch, 30. Dezember","Wednesday, 30 December"),t("Geplant","Planned"))
            press(t("Woche ansehen","View week"))
            compose.onNodeWithText("Trainingswoche").assertIsDisplayed()
            compose.onNodeWithContentDescription(t("Zurück","Back")).assertIsDisplayed().performClick()
            compose.onNodeWithText(t("GEPLANTER RUHETAG","PLANNED REST DAY")).performScrollTo().assertIsDisplayed()
            val result=WorkoutSession("Synthetic completed",start=instant.toEpochMilli()-360000L,end=instant.toEpochMilli(),active=null)
            val move=WorkoutSessionExercise(result.id,catalog.first().id,0,Target(count=1,seconds=0))
            val work=WorkoutSet(move.id,0,12.5,8,kind=WORK,confirmed=true)
            runBlocking{store.dao.save(result);store.dao.save(move);store.dao.save(work)}
            compose.waitUntil(10_000){vm.data.value?.sets?.any{it.id==work.id}==true}
            compose.onNodeWithText(t("ABGESCHLOSSEN","COMPLETED")).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(t("Einheit gespeichert","Session saved")).performScrollTo().assertIsDisplayed()
            weekDate(t("Dienstag, 29. Dezember","Tuesday, 29 December"),t("Heute, Abgeschlossen","Today, Completed"))
            press(t("Ergebnis ansehen","View result"))
            compose.onNodeWithText(t("‹  Heute","‹  Today")).assertIsDisplayed().performClick()
            compose.onNodeWithText(t("Einheit gespeichert","Session saved")).performScrollTo().assertIsDisplayed()
            val saved=runBlocking{store.dao.read()}
            assertEquals(plan,saved.plans.single{it.id==plan.id})
            assertEquals(planDay,saved.days.single{it.id==planDay.id})
            assertEquals(target,saved.targets.single{it.id==target.id})
            assertTrue(saved.schedule.contains(scheduled))
            assertEquals(result,saved.sessions.single{it.id==result.id})
            assertEquals(work,saved.sets.single{it.id==work.id})
            compose.runOnIdle{pilot=null}
            compose.onNodeWithText("Dienstag, 29. Dezember").performScrollTo().assertIsDisplayed()
            weekDate("Dienstag, 29. Dezember","Heute, Abgeschlossen")
            compose.onNodeWithText("Einheit gespeichert").performScrollTo().assertIsDisplayed()
        } finally{
            InstrumentationRegistry.getInstrumentation().runOnMainSync{holder.clear()}
            db.close()
        }
    }
}
