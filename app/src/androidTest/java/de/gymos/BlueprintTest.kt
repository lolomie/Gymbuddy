package de.gymos

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.*
import org.junit.*

class BlueprintTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun screens() {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val vm =
            GymViewModel(Store(Room.inMemoryDatabaseBuilder(c, GymDatabase::class.java).build(), c))
        val today = LocalDate.now()
        val profile = Profile(firstDay = today.minusWeeks(6).toEpochDay(), setup = "done")
        val p = WorkoutPlan("Oberkörper / Unterkörper")
        val day = WorkoutPlanDay(p.id, "Brust & Rücken", today.dayOfWeek.value)
        val ex = listOf("base-0-0", "base-1-3", "base-1-4", "base-0-7")
        val base = Snapshot(exercises = catalog, profiles = listOf(profile))
        val t = System.currentTimeMillis()
        val sessions =
            (1..4).map {
                WorkoutSession(
                    day.name,
                    start = t - it * 86400000L,
                    end = t - it * 86400000L + 3360000,
                    day = day.id,
                    active = null,
                )
            }
        val moves =
            sessions.flatMap { s ->
                ex.mapIndexed { i, id -> WorkoutSessionExercise(s.id, id, i, Target(high = 10)) }
            }
        val sets =
            moves.flatMap { m ->
                (0..2).map {
                    WorkoutSet(
                        m.id,
                        it,
                        60.0 - sessions.indexOfFirst { s -> s.id == m.session } * 2.5,
                        if (it == 2) 9 else 10,
                        rir = 2,
                        confirmed = true,
                    )
                }
            }
        val data =
            base.copy(
                plans = listOf(p),
                days = listOf(day),
                targets =
                    ex.mapIndexed { i, id ->
                        WorkoutPlanExercise(day.id, id, i, Target(high = 10))
                    },
                sessions = sessions,
                moves = moves,
                sets = sets,
            )
        val live = WorkoutSession(day.name, start = t - 1062000, day = day.id)
        val current = moves.take(4).map { it.copy(id = uid(), session = live.id) }
        val training =
            data.copy(
                sessions = sessions + live,
                moves = moves + current,
                sets =
                    sets +
                        current.flatMap { m ->
                            (0..2).map {
                                WorkoutSet(m.id, it, 60.0, 10, confirmed = m.pos == 0 && it < 2)
                            }
                        },
            )
        val args = InstrumentationRegistry.getArguments()
        val ids =
            args.getString("screens")?.split(",")
                ?: listOf(
                    "04",
                    "10",
                    "13",
                    "31",
                    "40",
                    "27",
                    "55",
                    "58",
                    "67",
                    "68",
                    "07",
                    "01",
                    "16",
                    "17",
                    "19",
                    "22",
                    "34",
                    "43",
                    "44",
                    "47",
                    "49",
                    "57",
                )
        var screen by mutableStateOf(ids.first())
        var light by mutableStateOf(false)
        compose.setContent {
            GymTheme(light) {
                key(screen, light) {
                    val state =
                        when (screen) {
                            "05" ->
                                data.copy(
                                    days =
                                        listOf(
                                            day.copy(weekday = today.plusDays(1).dayOfWeek.value)
                                        )
                                )
                            "12" ->
                                training.copy(
                                    sessions =
                                        sessions +
                                            live.copy(pause = System.currentTimeMillis() + 90000)
                                )
                            "28" ->
                                data.copy(
                                    sets =
                                        sets.map { row ->
                                            if (
                                                moves.any {
                                                    it.id == row.move &&
                                                        it.session == sessions[1].id
                                                }
                                            )
                                                row.copy(kg = 60.0, reps = 9)
                                            else row
                                        }
                                )
                            "20" -> {
                                val m = current.first()
                                val rows = training.setsOf(m.id).map { it.copy(confirmed = false) }
                                val warm = warmups(data.exercise(m.exercise), rows, m.goal.step)
                                training.copy(
                                    sets =
                                        training.sets.filterNot { it.move == m.id } +
                                            warm +
                                            rows.map { it.copy(pos = it.pos + warm.size) }
                                )
                            }
                            "74",
                            "06",
                            "11",
                            "25",
                            "26",
                            "75",
                            "10",
                            "13",
                            "18",
                            "19" -> training
                            "39",
                            "67",
                            "68" -> base
                            else -> data
                        }
                    GymScreen(state, vm) {}
                    val a = remember { Analysis(state) }
                    when (screen) {
                        "08" -> PlanEditor(data.edit(p), data, vm) {}
                        "09" -> TargetEditor(data.exercise(ex.first()), Target(), {}) {}
                        "14",
                        "15" -> PlaylistEditor(if (screen == "14") "" else "Kein Link", vm) {}
                        "32" ->
                            Sheet("Empfehlung", {}) {
                                TipBody(a, a.plannedTip() ?: a.focusTip()!!, vm)
                            }
                        "35" -> Evidence(a, sessions.first()) {}
                        "42" -> Sheet("Übungsentwicklung", {}) { Analytics(a, vm, {}) }
                        "45" -> Sheet("Verlauf", {}) { History(a, vm, {}, {}) }
                        "56" ->
                            ImportSheet(
                                data,
                                vm,
                                transferJson.encodeToString(
                                    PlanFile.serializer(),
                                    data.edit(p).file(data),
                                ),
                            ) {}
                        "59" -> Goals(data, vm) {}
                        "60",
                        "61",
                        "62",
                        "63",
                        "64",
                        "66" -> Settings(data, vm, {}, {})
                        "13" -> MusicHub(state, vm) {}
                        "16" -> Preparation(a, day, vm) {}
                        "17" -> Preparation(Analysis(training), null, vm) {}
                        "19" -> Equipment(training, current[1], vm) {}
                        "27",
                        "28",
                        "29",
                        "30",
                        "46",
                        "73" -> Sheet("Ergebnis", {}) { Workout(a, sessions.first(), vm, {}, completed = {}) }
                        "34" -> Roadmap(a, vm) {}

                        "43" -> MuscleMap(a) {}
                        "44" -> Sheet("Verlauf", {}) { History(a, vm, {}, {}) }
                        "41" ->
                            Weigh(
                                data.copy(
                                    weights =
                                        (0..20).map {
                                            Weighing(
                                                today.minusDays(it.toLong()).toEpochDay(),
                                                81000 + it * 100,
                                            )
                                        }
                                ),
                                vm,
                            ) {}
                        "47" -> Weigh(data, vm) {}
                        "50",
                        "49" -> CalendarWeek(a, vm) {}
                        "55" -> ImportSheet(data, vm, "") {}
                        "57" -> ImportSheet(data, vm, "{}") {}
                        "chat" -> Ask(a, vm, {}, {})
                        "memory" -> Memory(a, vm) {}
                        "month" -> MonthReview(a) {}
                        "58" -> Settings(data, vm, {}, {})
                        "01",
                        "02",
                        "03" -> GoalEditor(base, vm, true) {}
                        "21",
                        "23",
                        "24",
                        "22" -> Picker(data, vm, {}, select = null)
                    }
                }
            }
        }
        val ins = InstrumentationRegistry.getInstrumentation()
        for (bright in
            when (args.getString("design")) {
                "light" -> listOf(true)
                "dark" -> listOf(false)
                else -> listOf(false, true)
            }) for (id in ids) {
            compose.runOnIdle {
                screen = id
                light = bright
            }
            when (id) {
                "02",
                "03" -> {
                    compose.onNodeWithText("Weiter").performClick()
                    if (id == "03")
                        compose
                            .onNodeWithText("Planvorschlag ansehen")
                            .performScrollTo()
                            .performClick()
                }
                "18" -> compose.onNodeWithText("Gerät besetzt?").performScrollTo().performClick()
                "21" -> compose.onNodeWithText("Übung oder Gerät suchen").performTextInput("Bank")
                "23" -> {
                    compose.onNodeWithText("Bankdrücken").performClick()
                    compose.onAllNodesWithText("Bankdrücken")[0].performClick()
                }
                "24" -> compose.onNodeWithText("+ Eigene Übung").performClick()
                "48" -> {
                    compose.onNodeWithText("Training").performClick()
                    compose.onNodeWithText("Trainingspläne").performScrollTo().performClick()
                }
                "50" ->
                    compose
                        .onNodeWithText("In Kalender übernehmen")
                        .performScrollTo()
                        .performClick()
                "74" -> compose.onNodeWithText("$WORK ▾").performClick()
                "06" -> compose.onNodeWithText("Heute").performClick()
                "11" -> compose.onAllNodesWithText("60")[0].performClick()
                "25",
                "26",
                "75" -> {
                    compose.onNodeWithContentDescription("Trainingsoptionen").performClick()
                    if (id == "26")
                        compose
                            .onAllNodesWithText("Training abschließen")
                            .onLast()
                            .performScrollTo()
                            .performClick()
                    if (id == "75")
                        compose
                            .onNodeWithText("Training verwerfen")
                            .performScrollTo()
                            .performClick()
                }
                "29" -> {
                    compose.onNodeWithContentDescription("Tagesbilanz teilen").performClick()
                    compose.waitUntil(30000) {
                        compose.onAllNodesWithText("Bild teilen").fetchSemanticsNodes().isNotEmpty()
                    }
                }
                "33",
                "37",
                "38",
                "39",
                "76" -> {
                    compose.onNodeWithText("Coach").performClick()
                    mapOf(
                            "33" to "Persönlichen Impuls öffnen",
                            "37" to "Wochenrückblick",
                            "38" to "Nächste Woche",
                            "76" to "Konstanz & Ausblick",
                        )[id]
                        ?.let {
                            compose
                                .onAllNodesWithText(it, substring = true)
                                .onLast()
                                .performScrollTo()
                                .performClick()
                        }
                }
                "45" -> compose.onNodeWithText("Kalender").performClick()
                "30" -> compose.onNodeWithText("Fertig").performScrollTo()
                "73" -> {
                    compose
                        .onNodeWithText("Sätze ansehen und korrigieren")
                        .performScrollTo()
                        .performClick()
                    compose.onAllNodesWithText("60")[0].performScrollTo().performClick()
                }
                "46" ->
                    compose
                        .onNodeWithText("Sätze ansehen und korrigieren")
                        .performScrollTo()
                        .performClick()
                "60",
                "61",
                "62",
                "63",
                "64",
                "66" -> {
                    compose
                        .onNodeWithText(
                            mapOf(
                                    "60" to "Darstellung",
                                    "61" to "Erinnerungen",
                                    "62" to "Satzpause",
                                    "63" to "Meine Apps",
                                    "64" to "Datenschutz & Dateien",
                                    "66" to "Datenschutz & Dateien",
                                )
                                .getValue(id)
                        )
                        .performScrollTo()
                        .performClick()
                    if (id == "66")
                        compose
                            .onNodeWithText("Alle Daten löschen")
                            .performScrollTo()
                            .performClick()
                }
                "chat" -> {
                    compose.onNodeWithText("Wie lief mein Training?").performClick()
                    compose.waitUntil(30000) {
                        compose
                            .onAllNodesWithText("Grundlage ansehen")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    }
                }
                "31" -> compose.onNodeWithText("Coach").performClick()
                "40",
                "68" -> compose.onNodeWithText("Fortschritt").performClick()
                "07" -> compose.onNodeWithText("Training").performClick()
            }
            compose.waitForIdle()
            Thread.sleep(450)
            val img = ins.uiAutomation.takeScreenshot()
            val file =
                java.io.File(
                    c.filesDir,
                    "v5-" + id + (if (bright) "-light" else "-dark") + ".png",
                )
            file.outputStream().use {
                check(img.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            img.recycle()
        }
    }
}
