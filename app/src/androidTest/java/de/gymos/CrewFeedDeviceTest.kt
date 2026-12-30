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
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrewFeedDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun privateFeedShowsRealFixtureAndFriendViewWithoutNetwork() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, GymDatabase::class.java).build()
        val store = Store(db, ctx)
        val holder = ViewModelStore()
        val calls = AtomicInteger()
        val now = Instant.now().epochSecond
        val vault = object : CrewSessionVault {
            override suspend fun load() = CrewStoredSession("A".repeat(43), System.currentTimeMillis() + 60_000L)
            override suspend fun save(session: CrewStoredSession) = Unit
            override suspend fun clear() = Unit
        }
        lateinit var vm: GymViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
            }
            vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
        }
        try {
            compose.setContent {
                val scope = rememberCoroutineScope()
                val fake = remember {
                    CrewClient(scope, vault = vault) { req ->
                        check(req.getString("op") == "feed")
                        calls.incrementAndGet()
                        JSONObject().put("usernameAccounts", true).put("mediaEnabled", false)
                            .put("id", "qa-owner").put("name", "QA Eigen")
                            .put("friends", JSONArray().put(JSONObject().put("id", "qa-friend").put("name", "QA Freund").put("username", "syntheticfriend").put("muted", 0)))
                            .put("posts", JSONArray().put(JSONObject().put("id", "qa-post").put("author", "qa-friend")
                                .put("name", "QA Freund").put("kind", "push").put("body", "QA Moment")
                                .put("created", now - 60L).put("expires", now + 3600L).put("feedback", JSONArray())))
                    }
                }
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                            CrewScreen(Analysis(Snapshot(), LocalDate.now(store.clock), store.clock.zone), vm, fake) {}
                        }
                    }
                }
            }
            compose.waitUntil(30_000) { compose.onAllNodesWithText("QA Moment").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("QA Moment").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Foto ansehen").assertDoesNotExist()
            compose.onNodeWithText("Freunde").performScrollTo().performClick()
            compose.onNodeWithText("Freunde finden").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("@syntheticfriend").performScrollTo().assertIsDisplayed()
            // Switching subareas does not query the server or import contacts.
            assertEquals(1, calls.get())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }

    @Test fun registrationAvailabilityAndLegacyCodeAreClearlySeparated() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, GymDatabase::class.java).build()
        val store = Store(db, ctx)
        val holder = ViewModelStore()
        val calls = AtomicInteger()
        val enabled = java.util.concurrent.atomic.AtomicBoolean(false)
        lateinit var vm: GymViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(store) as T
            }
            vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
        }
        try {
            compose.setContent {
                val scope = rememberCoroutineScope()
                val fake = remember {
                    CrewClient(scope) { req ->
                        check(req.getString("op") == "capabilities")
                        calls.incrementAndGet()
                        JSONObject().put("usernameAccounts", true).put("registrationEnabled", enabled.get()).put("mediaEnabled", false)
                    }
                }
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                            CrewScreen(Analysis(Snapshot(), LocalDate.now(store.clock), store.clock.zone), vm, fake) {}
                        }
                    }
                }
            }
            val closed = "Neue Konten sind derzeit pausiert. Bestehende Konten können sich anmelden."
            val open = "Konto erstellen: Benutzername, Anzeigename und Passwort. Du brauchst keinen Einladungscode."
            compose.waitUntil(30_000) { compose.onAllNodesWithText(closed).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Einmaliger Testzugangscode").assertDoesNotExist()
            compose.onNodeWithText("Konto erstellen").performScrollTo().performClick()
            compose.onNodeWithText("Kontoerstellung pausiert").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Registrierung erneut prüfen").assertExists()
            compose.onNodeWithText("Passwort").assertDoesNotExist()
            compose.onNodeWithText("Alter Testzugang (optional)").performScrollTo().performClick()
            compose.onNodeWithText("Einmaliger Testzugangscode").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Nur für Personen mit einem alten Testcode. Das ist keine Registrierung und schaltet die Kontoerstellung nicht frei.").assertExists()
            compose.onNodeWithText("Anmelden").performScrollTo().performClick()
            compose.onNodeWithText("Einmaliger Testzugangscode").assertDoesNotExist()
            compose.onNodeWithText("Konto erstellen").performScrollTo().performClick()
            enabled.set(true)
            compose.onNodeWithText("Registrierung erneut prüfen").performScrollTo().performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText(open).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("Benutzername").assertExists()
            compose.onNodeWithText("Anzeigename").assertExists()
            compose.onNodeWithText("Passwort").assertExists()
            compose.onNodeWithText("Einmaliger Testzugangscode").assertDoesNotExist()
            compose.onNodeWithText("Zugang wiederherstellen").performScrollTo().performClick()
            compose.onNodeWithText("Wiederherstellungscode").assertExists()
            assertEquals(2, calls.get())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
    @Test fun explicitRefreshShowsNewMomentAndFriendRequestWithoutPolling() {
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val db=Room.inMemoryDatabaseBuilder(ctx,GymDatabase::class.java).build()
        val store=Store(db,ctx)
        val holder=ViewModelStore()
        val calls=AtomicInteger()
        val accepts=AtomicInteger()
        val arriving=java.util.concurrent.atomic.AtomicBoolean(false)
        val accepted=java.util.concurrent.atomic.AtomicBoolean(false)
        val now=Instant.now().epochSecond
        val vault=object:CrewSessionVault {
            override suspend fun load()=CrewStoredSession("A".repeat(43),System.currentTimeMillis()+60_000L)
            override suspend fun save(session:CrewStoredSession)=Unit
            override suspend fun clear()=Unit
        }
        lateinit var vm:GymViewModel
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val factory=object:ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST") override fun <T:ViewModel> create(modelClass:Class<T>):T=GymViewModel(store) as T
            }
            vm=ViewModelProvider(holder,factory)[GymViewModel::class.java]
        }
        try {
            compose.setContent {
                val scope=rememberCoroutineScope()
                val fake=remember {
                    CrewClient(scope,vault=vault) { req ->
                        when(req.getString("op")) {
                            "friend_accept" -> {
                                check(req.getString("other")=="qa-pending")
                                accepts.incrementAndGet(); accepted.set(true)
                                JSONObject().put("ok",true)
                            }
                            "feed" -> {
                                calls.incrementAndGet()
                                val friend=JSONObject().put("id","qa-friend").put("name","QA Freund")
                                    .put("username","syntheticfriend").put("muted",0)
                                val pending=JSONObject().put("id","qa-pending").put("name","QA Anfrage")
                                    .put("username","syntheticpending").put("muted",0)
                                val friends=JSONArray().put(friend)
                                if(accepted.get()) friends.put(pending)
                                val incoming=JSONArray()
                                if(arriving.get()&&!accepted.get()) incoming.put(pending)
                                val posts=JSONArray()
                                if(arriving.get()) posts.put(JSONObject().put("id","qa-new").put("author","qa-friend")
                                    .put("name","QA Freund").put("kind","radar").put("body","QA neuer Moment")
                                    .put("created",now-60).put("expires",now+3600).put("feedback",JSONArray()))
                                JSONObject().put("usernameAccounts",true).put("mediaEnabled",false)
                                    .put("id","qa-owner").put("name","QA Eigen").put("friends",friends)
                                    .put("incomingRequests",incoming).put("outgoingRequests",JSONArray()).put("posts",posts)
                            }
                            else -> error("Unexpected synthetic request")
                        }
                    }
                }
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                    GymTheme(false) {
                        Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                            CrewScreen(Analysis(Snapshot(),LocalDate.now(store.clock),store.clock.zone),vm,fake) {}
                        }
                    }
                }
            }
            compose.waitUntil(30_000) { compose.onAllNodesWithText("Aktualisieren").fetchSemanticsNodes().isNotEmpty() }
            assertEquals(1,calls.get())
            arriving.set(true)
            compose.waitForIdle()
            compose.onNodeWithText("QA neuer Moment").assertDoesNotExist()
            compose.onNodeWithText("1 neue Freundschaftsanfrage").assertDoesNotExist()
            assertEquals(1,calls.get())
            compose.onNodeWithText("Aktualisieren").performScrollTo().performClick()
            compose.waitUntil(30_000) { compose.onAllNodesWithText("1 neue Freundschaftsanfrage").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("QA neuer Moment").performScrollTo().assertIsDisplayed()
            assertEquals(2,calls.get())
            compose.onNodeWithText("1 neue Freundschaftsanfrage").performScrollTo().performClick()
            compose.onNodeWithText("QA Anfrage").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Annehmen").performScrollTo().performClick()
            compose.waitUntil(30_000) { accepted.get() && calls.get()==3 }
            compose.onNodeWithText("Noch keine offenen Anfragen.").performScrollTo().assertExists()
            compose.onNodeWithText("@syntheticpending").performScrollTo().assertExists()
            assertEquals(1,accepts.get()); assertEquals(3,calls.get())
            compose.onNodeWithText("Feed").performScrollTo().performClick()
            compose.onNodeWithText("1 neue Freundschaftsanfrage").assertDoesNotExist()
            compose.onNodeWithText("QA neuer Moment").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Foto ansehen").assertDoesNotExist()
            assertEquals(3,calls.get())
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }
}
