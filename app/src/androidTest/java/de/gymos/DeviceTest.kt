package de.gymos

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val context
        get() = ApplicationProvider.getApplicationContext<Context>()

    private val name = "test-${uid()}.db"

    private fun open() =
        Room.databaseBuilder(context, GymDatabase::class.java, name)
            .addMigrations(migration12, migration23, migration34, migration45, migration56)
            .build()

    @After
    fun cleanup() {
        context.deleteDatabase(name)
    }

    @Test
    @androidx.test.filters.SdkSuppress(minSdkVersion = 29)
    fun publishedDownloadsBackup() {
        val resolver = context.contentResolver
        val data = Snapshot(exercises = catalog)
        val file = data.saveBackup(resolver, null)
        try {
            assertTrue(file.name.endsWith(".json"))
            Thread.sleep(1500)
            val bytes = checkNotNull(resolver.openInputStream(file.uri)).use { it.readBytes() }
            assertEquals(file.size, bytes.size.toLong())
            assertEquals(data, decodeBackup(bytes.decodeToString()))
        } finally {
            resolver.delete(file.uri, null, null)
        }
    }

    @Test
    fun cardioPersistsAndRestoresWithoutChangingStrength() = runBlocking {
        val db = open()
        try {
            val store = Store(db, context)
            val d = java.time.LocalDate.now(store.clock).minusDays(2)
            val row = CardioSession(d.toEpochDay(), "walk", 19, 1100, 3, "Synthetic", id = "qa-cardio")
            val before = db.dao().read()
            store.saveCardio(row)
            assertEquals(listOf(row), db.dao().read().cardio)
            store.saveCardio(row.copy(minutes = 21, distanceMeters = null))
            val backup = db.dao().read()
            assertEquals(21, backup.cardio.single().minutes)
            assertNull(backup.cardio.single().distanceMeters)
            assertEquals(before.sets, backup.sets); assertEquals(before.sessions, backup.sessions)
            val restored = decodeBackup(backup.backup())
            db.dao().restore(restored)
            assertEquals(backup.cardio, db.dao().read().cardio)
            store.deleteCardio(row.id)
            assertTrue(db.dao().read().cardio.isEmpty())
            assertEquals(before.sets, db.dao().read().sets)
        } finally { db.close() }
    }

    @Test
    fun offlineLifecycleAndRestore() = runBlocking {
        var db = open()
        var store = Store(db, context)
        assertEquals(Snapshot(), decodeBackup(store.backupSnapshot().copy(light = false).backup()))
        store.state.first()
        val plan = draft("Ganzkörper")
        store.plan(plan)
        store.start(plan.days.first().day)
        val exported = store.backupSnapshot()
        val file = java.io.ByteArrayOutputStream()
        exported.writeBackup({ file }, { file.toByteArray().inputStream() })
        store.restore(decodeBackup(file.toString("UTF-8")))
        assertEquals(exported, store.backupSnapshot())
        val session = db.dao().read().live!!
        val first = db.dao().read().movesOf(session.id).first()
        val row = db.dao().read().setsOf(first.id).first().copy(kg = 60.0, reps = 10)
        store.confirm(row)
        store.confirm(row)
        db.close()
        db = open()
        store = Store(db, context)
        val restored = db.dao().read()
        assertEquals(session.id, restored.live!!.id)
        assertEquals(1, restored.sets.count { it.confirmed })
        store.finish()
        val done = db.dao().read()
        assertNull(done.live)
        assertEquals(600.0, Analysis(done).efforts.single().volume, 0.01)
        store.confirm(done.sets.single().copy(kg = 70.0))
        assertEquals(700.0, Analysis(db.dao().read()).efforts.single().volume, 0.01)
        store.start(plan.days.first().day)
        val follow = db.dao().read()
        val suggestion = follow.setsOf(follow.movesOf(follow.live!!.id).first().id).first()
        assertFalse(suggestion.confirmed)
        assertEquals(70.0, suggestion.kg, .001)
        db.dao().delete(plan.plan)
        assertEquals(700.0, Analysis(db.dao().read()).efforts.single().volume, 0.01)
        db.dao().restore(decodeBackup(done.backup()))
        assertEquals(done.sets, db.dao().sets())
        val broken = done.copy(sets = listOf(done.sets.first().copy(move = "missing")))
        assertTrue(runCatching { db.dao().restore(broken) }.isFailure)
        assertEquals(done.sets, db.dao().sets())
        db.close()
    }

    @Test
    fun swapKeepsConfirmedPerformance() = runBlocking {
        val db = open()
        try {
            val store = Store(db, context)
            store.state.first()
            val plan = draft("Ganzkörper")
            store.plan(plan)
            store.start(plan.days.single().day, readiness = "Normal")
            val initial = db.dao().read()
            val id = initial.live!!.id
            val move = initial.movesOf(id).first()
            val row = initial.setsOf(move.id).first()
            db.dao().save(row.copy(kg = 60.0))
            store.prepare(move, db.dao().read().setsOf(move.id))
            val prepared = db.dao().read().setsOf(move.id)
            assertEquals(2, prepared.count { it.kind == WARM })
            assertTrue(prepared.none { it.confirmed })
            store.confirm(prepared.first())
            store.confirm(prepared.first { it.kind == WORK })
            val before = db.dao().read()
            val alternative = before.alternatives(move).first()
            store.add(id, alternative.id, move)
            val after = db.dao().read()
            assertEquals(before.setsOf(move.id).filter { it.confirmed }, after.setsOf(move.id))
            val replacement = after.movesOf(id).single { it.exercise == alternative.id }
            assertEquals(2, after.setsOf(replacement.id).size)
            assertTrue(after.setsOf(replacement.id).all { it.kg == 0.0 && !it.confirmed })
            assertEquals(initial.targets, after.targets)
            assertEquals("Normal", after.options.checkins[id])
            store.finish()
            assertEquals(480.0, Analysis(db.dao().read()).efforts.single().volume, 0.01)
        } finally {
            db.close()
        }
    }

    @Test
    fun acceptedTrialSurvivesReopen() = runBlocking {
        var db = open()
        var store = Store(db, context)
        store.state.first()
        val plan = draft("Ganzkörper")
        val day = plan.days.single().day
        store.plan(plan)
        val id = plan.days.single().items.first().exercise
        repeat(2) {
            store.start(day)
            val state = db.dao().read()
            val first = state.movesOf(state.live!!.id).first()
            state.setsOf(first.id).forEach { store.confirm(it.copy(kg = 60.0, reps = 12, rir = 2)) }
            store.finish()
        }
        val tip = Analysis(db.dao().read()).tipFor(id, day.id)
        store.decide(tip, 62.5, listOf(8, 8, 8), false)
        store.start(day)
        db.close()
        db = open()
        store = Store(db, context)
        val live = store.state.first()
        val move = live.movesOf(live.live!!.id).first()
        val sets = live.setsOf(move.id)
        assertEquals(3, sets.size)
        assertTrue(sets.all { it.kg == 62.5 && it.reps == 8 && !it.confirmed })
        sets.forEachIndexed { i, row ->
            store.confirm(row.copy(reps = if (i == 2) 7 else 8, rir = 1))
        }
        assertNotNull(db.dao().read().live)
        store.finish()
        val result = db.dao().read()
        assertEquals(Outcome.PART, result.decisions.single().outcome(Analysis(result)))
        assertEquals(live.targets.toSet(), result.targets.toSet())
        db.close()
    }

    @Test
    fun localNotificationAndDeduplication() = runBlocking {
        val db = open()
        val key = "test-${uid()}"
        val event = Event(key, "GYM.OS", "Pausentest")
        val dao = db.dao()
        assertTrue(dao.claim(NotificationLog(key, "2026-01-01")) != -1L)
        assertEquals(-1L, dao.claim(NotificationLog(key, "2026-01-01")))
        if (context.allowed()) {
            context.postEvent(event)
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            try {
                withTimeout(30000) {
                    while (manager.activeNotifications.none { it.id == key.hashCode() }) delay(200)
                }
            } finally {
                manager.cancel(key.hashCode())
            }
        } else {
            assertTrue(android.os.Build.VERSION.SDK_INT >= 33)
        }
        db.close()
    }

    @Test
    fun versionTwoAndInterruptedRestore() = runBlocking {
        val old = open()
        val session = WorkoutSession("Alt", pause = System.currentTimeMillis() + 90000)
        old.dao().save(session)
        old.dao().save(UserGoal(4))
        old.dao().save(catalog.first().copy(note = "Test"))
        old.close()
        SQLiteDatabase.openDatabase(
                context.getDatabasePath(name).path,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
            .use { sql ->
                for (table in
                    listOf(
                        "Profile",
                        "WeekGoal",
                        "Schedule",
                        "Phase",
                        "Weighing",
                        "Decision",
                        "PlanUndo",
                        "CardioSession",
                    )) sql.execSQL("DROP TABLE $table")
                sql.execSQL("DROP TABLE room_master_table")
                legacyTables(sql)
                sql.execSQL(
                    "INSERT INTO WorkoutSession (id,name,start,note,pause,active) VALUES (?, ?, ?, '', ?, 1)",
                    arrayOf<Any>(session.id, session.name, session.start, session.pause),
                )
                sql.version = 2
            }
        val db = open()
        val store = Store(db, context)
        val data = store.state.first()
        assertEquals(session, data.live)
        assertEquals(4, data.weeklyOn(java.time.LocalDate.now()))
        assertEquals("Test", data.exercise(catalog.first().id).note)
        db.dao().save(data.profile!!.copy(pendingLight = true))
        val recovered = store.state.first()
        assertTrue(recovered.light)
        assertNull(recovered.profile?.pendingLight)
        store.restore(Snapshot(exercises = catalog))
        val clean = store.state.first()
        assertNull(clean.live)
        assertTrue(clean.weights.isEmpty())
        assertFalse(clean.light)
        db.close()
    }

    @Test
    fun planUndoSurvivesLegacyMigrationAndSettingsReset() = runBlocking {
        val exercise = catalog.first()
        val plan = WorkoutPlan("Testplan")
        val day = WorkoutPlanDay(plan.id, "Testtag", 1)
        val before = WorkoutPlanExercise(day.id, exercise.id, 0)
        val session = WorkoutSession("Laufende Einheit")
        val legacyUndo =
            backupFormat.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(WorkoutPlanExercise.serializer()),
                listOf(before),
            )
        val old = open()
        try {
            old.dao().save(exercise)
            old.dao().save(plan)
            old.dao().save(day)
            old.dao().save(before.reduced())
            old.dao().save(session)
            old.dao()
                .save(
                    NotificationSettings(
                        extra = """{"style":"Mentor","previousTargets":$legacyUndo}"""
                    )
                )
        } finally {
            old.close()
        }
        SQLiteDatabase.openDatabase(
                context.getDatabasePath(name).path,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
            .use { sql ->
                sql.execSQL("DROP TABLE PlanUndo")
                sql.execSQL("DROP TABLE CardioSession")
                sql.version = 4
            }
        val db = open()
        try {
            val dao = db.dao()
            val migrated = dao.read()
            assertEquals(listOf(before), migrated.planUndo)
            assertEquals(listOf(before.reduced()), migrated.targets)
            assertEquals(session, migrated.live)
            assertEquals("Mentor", migrated.options.style)
            assertFalse(migrated.notifications.extra!!.contains("previousTargets"))

            dao.clearNotificationSettings()
            val reset = dao.read()
            assertEquals(listOf(before), reset.planUndo)
            assertEquals(Options(), reset.options)
            dao.restore(decodeBackup(reset.backup()))
            assertEquals(reset, dao.read())
        } finally {
            db.close()
        }
    }

    private fun legacyTables(sql: SQLiteDatabase) {
        sql.execSQL("DROP TABLE WorkoutPlan")
        sql.execSQL(
            "CREATE TABLE IF NOT EXISTS `WorkoutPlan` (`name` TEXT NOT NULL, `id` TEXT NOT NULL, PRIMARY KEY(`id`))"
        )
        sql.execSQL("DROP TABLE WorkoutPlanDay")
        sql.execSQL(
            "CREATE TABLE IF NOT EXISTS `WorkoutPlanDay` (`plan` TEXT NOT NULL, `name` TEXT NOT NULL, `weekday` INTEGER NOT NULL, `id` TEXT NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`plan`) REFERENCES `WorkoutPlan`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        sql.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_WorkoutPlanDay_plan` ON `WorkoutPlanDay` (`plan`)"
        )
        sql.execSQL("DROP TABLE WorkoutSession")
        sql.execSQL(
            "CREATE TABLE IF NOT EXISTS `WorkoutSession` (`name` TEXT NOT NULL, `start` INTEGER NOT NULL, `end` INTEGER, `note` TEXT NOT NULL, `pause` INTEGER NOT NULL, `day` TEXT, `active` INTEGER, `id` TEXT NOT NULL, PRIMARY KEY(`id`))"
        )
        sql.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_WorkoutSession_active` ON `WorkoutSession` (`active`)"
        )
        sql.execSQL("DROP TABLE NotificationSettings")
        sql.execSQL(
            "CREATE TABLE IF NOT EXISTS `NotificationSettings` (`enabled` INTEGER NOT NULL, `minute` INTEGER NOT NULL, `quietFrom` INTEGER NOT NULL, `quietTo` INTEGER NOT NULL, `limit` INTEGER NOT NULL, `rest` INTEGER NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))"
        )
    }

    @Test
    fun isolatedPlanImport() = runBlocking {
        val db = open()
        try {
            val store = Store(db, context)
            store.state.first()
            val old = draft("Ganzkörper")
            store.plan(old)
            store.start(old.days.first().day)
            val before = db.dao().read()
            val p = old.file(before)
            val add =
                p.draftWith(
                    p.days
                        .flatMap { it.exercises }
                        .associateWith { it.matches(before.exercises).single() }
                )
            store.plan(add, importing = true)
            val after = db.dao().read()
            assertEquals(
                before,
                after.copy(
                    plans = after.plans.filterNot { it.id == add.plan.id },
                    days = after.days.filterNot { it.plan == add.plan.id },
                    targets = after.targets.filter { t -> before.days.any { it.id == t.day } },
                ),
            )
            val bad =
                add.duplicate().let {
                    it.copy(
                        plan = it.plan.copy(enabled = false),
                        days = it.days + DayDraft(WorkoutPlanDay(it.plan.id, "Bad", 1), emptyList()),
                    )
                }
            assertTrue(runCatching { store.plan(bad, importing = true) }.isFailure)
            assertEquals(after, db.dao().read())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationPreservesExercise() = runBlocking {
        val db = open()
        db.dao().save(catalog.first())
        db.close()
        SQLiteDatabase.openDatabase(
                context.getDatabasePath(name).path,
                null,
                SQLiteDatabase.OPEN_READWRITE,
            )
            .use { sql ->
                sql.execSQL(
                    "CREATE TABLE old_exercise (name TEXT NOT NULL, muscle TEXT NOT NULL, gear TEXT NOT NULL, id TEXT NOT NULL PRIMARY KEY)"
                )
                sql.execSQL("INSERT INTO old_exercise SELECT name, muscle, gear, id FROM Exercise")
                sql.execSQL("DROP TABLE Exercise")
                sql.execSQL("ALTER TABLE old_exercise RENAME TO Exercise")
                for (table in
                    listOf(
                        "Profile",
                        "WeekGoal",
                        "Schedule",
                        "Phase",
                        "Weighing",
                        "Decision",
                        "PlanUndo",
                        "CardioSession",
                    )) sql.execSQL("DROP TABLE $table")
                sql.execSQL("DROP TABLE room_master_table")
                legacyTables(sql)
                sql.version = 1
            }
        val migrated = open()
        assertEquals(catalog.first(), migrated.dao().exercises().single())
        migrated.close()
    }
}

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun fullCoachSentence() {
        val sentence =
            "Beim Bankdrücken fehlt dir im letzten Satz noch eine Wiederholung bis zu deinem Etappenziel."
        var bright by mutableStateOf(false)
        compose.setContent {
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, 2f)
            ) {
                GymTheme(bright) {
                    Column(
                        Modifier.width(320.dp)
                            .padding(horizontal = 16.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        CoachFace("Deine Etappe.", sentence)
                    }
                }
            }
        }
        for (light in listOf(false, true)) {
            compose.runOnIdle { bright = light }
            compose
                .onNodeWithText(sentence)
                .performScrollTo()
                .assertIsDisplayed()
                .performSemanticsAction(
                    androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult
                ) { get ->
                    val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    assertTrue(get(layouts))
                    val layout = layouts.single()
                    assertFalse(layout.hasVisualOverflow)
                    assertEquals(sentence.length, layout.getLineEnd(layout.lineCount - 1))
                    assertEquals(OnLimeSoft, layout.layoutInput.style.color)
                }
        }
    }

    @Test
    fun compactAndWideLayout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val vm = GymViewModel(Store(db, context))
        var width by mutableIntStateOf(320)
        var large by mutableStateOf(false)
        var light by mutableStateOf(false)
        compose.setContent {
            val state by vm.data.collectAsState()
            val density = androidx.compose.ui.platform.LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, if (large) 2f else 1f)
            ) {
                GymTheme(light) {
                    Box(Modifier.requiredWidth(width.dp)) { state?.let { GymScreen(it, vm) {} } }
                }
            }
        }
        compose.waitUntil(60000) { vm.data.value != null }
        compose.onNodeWithText("Erst mal frei trainieren").performScrollTo().performClick()
        compose.waitUntil(60000) { vm.data.value?.profile?.setup == "done" }
        for (bright in listOf(false, true)) for (big in listOf(false, true)) for (dp in
            listOf(320, 360, 412, 660)) {
            compose.runOnIdle {
                light = bright
                large = big
            }
            compose.runOnIdle { width = dp }
            compose.onNodeWithText("Trainingsplan wählen").assertExists()
            compose.onNodeWithText("Training").performClick()
            compose.onNodeWithText("Freies Training starten").assertExists()
            compose.onNodeWithText("Coach").performClick()
            compose.onNodeWithText("Zielpfad").assertExists()
            compose.onNodeWithText("Fortschritt").performClick()
            compose.onNodeWithText("Schließe ein Training", substring = true).assertExists()
            compose.onNodeWithText("Verlauf").performClick()
            compose.onNodeWithText("Hier beginnt dein Verlauf.").assertExists()
            compose.onNodeWithContentDescription("Montag,", substring = true)
                .assert(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.StateDescription))
                .performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Mo", useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("Heute").performClick()
        }
        compose.onNodeWithText("Freies Training starten").performScrollTo().performClick()
        compose.waitUntil(60000) { vm.data.value?.live != null }
        compose.onNodeWithText("+ Übung hinzufügen").assertExists()
    }
}
