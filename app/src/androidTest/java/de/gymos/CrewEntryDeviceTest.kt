package de.gymos

import android.content.Context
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
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrewEntryDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun bareStartupActionCannotLoadCrewUntilExplicitConfirmation() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,GymDatabase::class.java).build()
        val store=Store(db,ctx)
        val holder=ViewModelStore()
        val gate=CrewEntryGate(true)
        val requests=AtomicInteger()
        lateinit var vm:GymViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val factory=object:ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T=GymViewModel(store) as T
            }
            vm=ViewModelProvider(holder,factory)[GymViewModel::class.java]
        }
        try {
            gate.requestFromIntent("gymos.crew") // same gate entry used by MainActivity.route
            compose.setContent {
                val selected by gate.selected.collectAsState()
                val pending by gate.pending.collectAsState()
                val scope=rememberCoroutineScope()
                val fake=remember {
                    CrewClient(scope) { body ->
                        check(body.getString("op")=="capabilities")
                        requests.incrementAndGet()
                        JSONObject().put("usernameAccounts",true).put("registrationEnabled",false).put("mediaEnabled",false)
                    }
                }
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                            if(selected) CrewScreen(Analysis(Snapshot(),LocalDate.now(store.clock),store.clock.zone),vm,fake) { gate.leave() }
                            else GymBottomTabs(GymTab.available(true),GymTab.TODAY,true) { if(it==GymTab.CREW) gate.openFromTab() }
                            CrewEntryConfirmation(pending,gate::confirm)
                        }
                    }
                }
            }
            compose.onNodeWithText("CREW öffnen?").assertIsDisplayed()
            assertEquals(0,requests.get())
            compose.onNodeWithText("Offline bleiben").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("CREW öffnen?").assertDoesNotExist()
            assertEquals(0,requests.get())
            compose.runOnIdle { gate.requestFromIntent("gymos.crew") }
            compose.onNodeWithText("CREW öffnen").performClick()
            compose.waitUntil(30_000) { requests.get()==1 }
            compose.onNodeWithText("Neue Konten sind derzeit pausiert. Bestehende Konten können sich anmelden.").performScrollTo().assertExists()
            compose.runOnIdle { gate.leave() }
            compose.onNodeWithText("CREW").performScrollTo().performClick()
            compose.waitUntil(30_000) { requests.get()==2 }
            compose.onNodeWithText("CREW öffnen?").assertDoesNotExist()
            assertEquals(2,requests.get())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
