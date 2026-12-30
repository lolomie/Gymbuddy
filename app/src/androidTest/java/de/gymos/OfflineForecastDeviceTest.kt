package de.gymos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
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
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineForecastDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun offlineQuestionAndTrendShareConservativeForecastAtLargeFont() {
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
                vm=ViewModelProvider(holder,factory)[GymViewModel::class.java]
                vm.selectDeviceCoach(false)
            }
            assertEquals(CoachSource.OFFLINE,vm.coachChoice.value.source)
            val ex=catalog.first();val zone=ZoneOffset.UTC;val start=LocalDate.of(2025,1,6)
            val sessions=(0..3).map{i->val t=start.plusDays(i*2L).atStartOfDay(zone).toInstant().toEpochMilli();WorkoutSession("Synthetic",t,t+60_000L,day="same",active=null,id="forecast-ui-$i")}
            val moves=sessions.mapIndexed{i,s->WorkoutSessionExercise(s.id,ex.id,0,Target(count=3,low=8,high=12,seconds=0),id="forecast-ui-move-$i")}
            val rows=moves.flatMapIndexed{i,m->(0..2).map{j->WorkoutSet(m.id,j,50.0,if(j==0)8+i else 8,rir=2,confirmed=true,id="forecast-ui-row-$i-$j")}}
            val data=Snapshot(exercises=listOf(ex),sessions=sessions,moves=moves,sets=rows,
                settings=listOf(NotificationSettings(extra=backupFormat.encodeToString(Options(quotes=false,memory=false)))))
            val valid=Analysis(data,start.plusDays(6),zone)
            val blockedStats=Analysis(data.copy(sessions=sessions.dropLast(1)+sessions.last().copy(note="Knie schmerzt")),start.plusDays(6),zone)
            var blocked by mutableStateOf(false);var chart by mutableStateOf(false)
            compose.setContent {
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                    GymTheme(false) {
                        key(blocked,chart) {
                            val stats=if(blocked)blockedStats else valid
                            if(chart) Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) { ForceTrend(stats,ex.id) }
                            else Ask(stats,vm,{}){}
                        }
                    }
                }
            }
            val range="27–28 Gesamtwiederholungen"
            val refused="Bei möglichen Beschwerden wird keine Prognose angezeigt."
            fun send(expected:String) {
                compose.onNodeWithText("Deine Frage").performTextInput("Prognose Bankdrücken")
                compose.onNodeWithContentDescription("Frage senden").performClick()
                compose.waitUntil(10_000){compose.onAllNodesWithText(expected,substring=true).fetchSemanticsNodes().isNotEmpty()}
                // After IME reflow, wait for the fresh semantics tree; do not scroll a detached owner.
                compose.waitForIdle()
                compose.onNodeWithText(expected,substring=true).assertExists()
                compose.onNodeWithText("Geräte-KI wird geprüft und vorbereitet …").assertDoesNotExist()
                compose.onNodeWithText("Cloud-Frage vorbereiten").assertDoesNotExist()
            }
            send(range)
            compose.runOnIdle{chart=true}
            compose.onNodeWithText(range,substring=true).performScrollTo().assertExists()
            compose.onNodeWithText("Ausblick").assertExists()
            compose.runOnIdle{blocked=true}
            compose.onNodeWithText(refused).performScrollTo().assertExists()
            compose.onNodeWithText("Ausblick").assertDoesNotExist()
            compose.onNodeWithText(range,substring=true).assertDoesNotExist()
            compose.runOnIdle{chart=false}
            send(refused)
            compose.onNodeWithText(range,substring=true).assertDoesNotExist()
            compose.onNodeWithText("Knie schmerzt",substring=true).assertDoesNotExist()
            assertEquals(CoachSource.OFFLINE,vm.coachChoice.value.source)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync{holder.clear()}
            db.close()
        }
    }
}
