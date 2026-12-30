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
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineTrainingConclusionDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun conclusionChipShowsGroundedReviewAndEvidenceAtLargeFont() {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val context=ApplicationProvider.getApplicationContext<android.content.Context>()
        val db=Room.inMemoryDatabaseBuilder(context,GymDatabase::class.java).build()
        val holder=ViewModelStore()
        try {
            lateinit var vm:GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory=object:ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T=GymViewModel(Store(db,context)) as T
                }
                vm=ViewModelProvider(holder,factory)[GymViewModel::class.java];vm.selectDeviceCoach(false)
            }
            assertEquals(CoachSource.OFFLINE,vm.coachChoice.value.source)
            val ex=catalog.first();val zone=ZoneOffset.UTC;val day=LocalDate.of(2025,1,7)
            val sessions=(1..2).map{i->val t=day.minusDays(i.toLong()).atStartOfDay(zone).toInstant().toEpochMilli();WorkoutSession("Synthetic conclusion",t,t+60_000L,day="same",active=null,id="conclusion-ui-$i")}
            val moves=sessions.mapIndexed{i,s->WorkoutSessionExercise(s.id,ex.id,0,Target(count=3,low=8,high=12,seconds=0),id="conclusion-ui-move-$i")}
            val rows=moves.flatMapIndexed{i,m->(0..2).map{j->WorkoutSet(m.id,j,62.5,if(i==0)10 else 9,rir=2,confirmed=true,id="conclusion-ui-row-$i-$j")}}
            val data=Snapshot(exercises=listOf(ex),sessions=sessions,moves=moves,sets=rows,
                settings=listOf(NotificationSettings(extra=backupFormat.encodeToString(Options(quotes=false,memory=false)))))
            val stats=Analysis(data,day,zone)
            compose.setContent {
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) { GymTheme(false) { Ask(stats,vm,{}){} } }
            }
            compose.onNodeWithText("Wie lief mein Training?").assertExists()
            compose.onNodeWithText("Trainingsfazit meiner letzten Einheit").performScrollTo().assertIsDisplayed().performClick()
            val expected="1.875 kg Arbeitsvolumen · 3 Arbeitssätze · 30 Wiederholungen."
            compose.waitUntil(10_000){compose.onAllNodesWithText(expected,substring=true).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText(expected,substring=true).performScrollTo().assertExists()
            listOf("Was gut lief:","Darauf achten:","Nächste Einheit:","Prognose:","2 von 4 aufeinanderfolgenden").forEach { piece ->
                compose.onNodeWithText(piece,substring=true).assertExists()
            }
            compose.onNodeWithText("Geräte-KI wird geprüft und vorbereitet …").assertDoesNotExist()
            compose.onNodeWithText("Cloud-Frage vorbereiten").assertDoesNotExist()
            compose.onNodeWithText("Grundlage ansehen · 1").performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Grundlage").assertIsDisplayed()
            compose.onNodeWithText("Bestätigte Arbeitssätze · Gewicht × Wiederholungen. Aufwärmsätze sind ausgeschlossen.").performScrollTo().assertExists()
            compose.onNodeWithContentDescription("Zurück").assertIsDisplayed().performClick()
            compose.onNodeWithText(expected,substring=true).performScrollTo().assertExists()
            assertEquals(CoachSource.OFFLINE,vm.coachChoice.value.source)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
