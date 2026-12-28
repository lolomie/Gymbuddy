package de.gymos

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.room.withTransaction

@Composable
fun Preparation(stats: Analysis, day: WorkoutPlanDay?, vm: GymViewModel, close: () -> Unit) {
    val d = stats.data
    var energy by remember { mutableStateOf<String?>(null) }
    var discomfort by remember { mutableStateOf(false) }
    var short by remember { mutableStateOf(day == null) }
    var limit by remember { mutableStateOf("20 Min.") }
    val live = d.live
    Drawer(if (short) "Wie viel Zeit bleibt?" else "Wie fühlst du dich?", close) {
        if (!short) {
            listOf("Fit", "Normal", "Wenig Energie").forEach {
                OptionRow(it, it == energy) { energy = it }
            }
            Toggle("Ungewöhnliches Unwohlsein", discomfort) { discomfort = it }
            if (discomfort) {
                Hint(
                    "Gib dir Zeit zur Erholung. Bei Beschwerden lass das Training aus und hole dir bei Bedarf fachlichen Rat."
                )
                Primary("Heute ausruhen", action = close)
            } else {
                if (energy == "Wenig Energie")
                    Hint("Du kannst kürzer trainieren oder den Termin auslassen.")
                Primary("Wie geplant starten") {
                    vm.runAction(close) { start(day, readiness = energy) }
                }
                Action("Heute weniger Zeit?") { short = true }
                TextButton({ vm.runAction(close) { start(day) } }) { Text("Überspringen") }
            }
        } else {
            Choices(listOf("15 Min.", "20 Min.", "30 Min."), limit) { limit = it }
            val items =
                if (day != null) d.targetsOf(day.id)
                else
                    d.movesOf(requireNotNull(live).id)
                        .filterNot { it.skipped }
                        .mapNotNull { m ->
                            val n = d.setsOf(m.id).count { !it.confirmed }
                            if (n == 0) null
                            else
                                WorkoutPlanExercise(
                                    "",
                                    m.exercise,
                                    m.pos,
                                    m.goal.copy(count = n),
                                    id = m.id,
                                )
                        }
            val budget = limit.substringBefore(" ").toInt()
            if (d.options.quotes) Hint(stats.reading(category = 15).short)
            val keep =
                TimeSlot(day ?: WorkoutPlanDay("", "", 1), items, emptyList())
                    .short(d.phase?.focus, budget)
            val omit = items - keep.toSet()
            if (items.sumOf { it.goal.minutes() } <= budget)
                Hint("Nach Schätzung passt der ganze Ablauf in dieses Zeitfenster.")
            else if (keep.isEmpty())
                Hint("Keine vollständige Übung passt mit den vorgesehenen Pausen in diese Zeit.")
            else {
                Label("Ca. " + keep.sumOf { it.goal.minutes() } + " Min. · inklusive Pausen")
                keep.forEach {
                    Text(
                        d.exercise(it.exercise).name +
                            " · " +
                            it.goal.count +
                            if (it.goal.count == 1) " Satz" else " Sätze"
                    )
                }
                Hint(
                    "Offene Sätze entfallen bei " +
                        omit.joinToString { d.exercise(it.exercise).name }
                )
                Primary("Kurzversion übernehmen") {
                    vm.runAction(close) {
                        if (day != null)
                            start(day, selection = keep.map { it.id }, readiness = energy)
                        else
                            db.withTransaction {
                                val current = dao.read()
                                require(
                                    current.live == live &&
                                        current.movesOf(live!!.id) == d.movesOf(live.id)
                                )
                                omit.forEach { item ->
                                    val m = current.moves.single { it.id == item.id }
                                    val rows = current.setsOf(m.id)
                                    require(rows == d.setsOf(m.id))
                                    if (rows.any { it.confirmed })
                                        rows.filterNot { it.confirmed }.forEach { dao.delete(it) }
                                    else dao.save(m.copy(skipped = true))
                                }
                            }
                    }
                }
            }
            Action("Unverändert lassen", close)
        }
    }
}

@Composable
fun Equipment(d: Snapshot, m: WorkoutSessionExercise, vm: GymViewModel, close: () -> Unit) {
    val o = d.options
    val base = o.machines[m.exercise]?.base ?: m.exercise
    var edit by remember { mutableStateOf<String?>(null) }
    var machine by remember { mutableStateOf(Machine(base, "", "", "", "", m.goal.step, "")) }
    fun use(id: String, profile: Machine?) {
        vm.runAction(close) {
            db.withTransaction {
                val state = dao.read()
                require(state.live?.id == m.session && m in state.moves)
                if (profile != null) {
                    val ex = state.exercise(base)
                    dao.save(
                        ex.copy(
                            id = id,
                            name = ex.name + " · " + profile.name,
                            note = profile.summary(),
                        )
                    )
                }
                changeOptions {
                    it.copy(
                        machines =
                            if (profile == null) it.machines else it.machines + (id to profile),
                        preferred =
                            if (profile == null) it.preferred - base
                            else it.preferred + (base to id),
                    )
                }
                if (id != m.exercise) add(m.session, id, m)
                else dao.save(m.copy(goal = m.goal.copy(step = profile?.step ?: m.goal.step)))
            }
        }
    }
    Drawer("Geräteprofil", close) {
        if (d.setsOf(m.id).any { it.confirmed })
            Hint("Die Zuordnung bleibt nach dem ersten bestätigten Satz für diese Übung fest.")
        else {
            Route("Ohne Profil", d.exercise(base).label) { use(base, null) }
            o.machines
                .filterValues { it.base == base }
                .forEach { (id, p) ->
                    Route(p.name, p.summary()) { use(id, p) }
                    TextButton({
                        edit = id
                        machine = p
                    }) {
                        Text("Bearbeiten")
                    }
                }
            Field("Gerätename", machine.name) { machine = machine.copy(name = it) }
            Field("Sitzhöhe", machine.seat) { machine = machine.copy(seat = it) }
            Field("Lehne", machine.back) { machine = machine.copy(back = it) }
            Field("Griff", machine.grip) { machine = machine.copy(grip = it) }
            Field("Notiz", machine.note) { machine = machine.copy(note = it) }
            var step by remember(edit) { mutableStateOf(machine.step.input()) }
            Field("Schritt · kg", step, number = true) { step = it }
            val kg = step.decimal() ?: 0.0
            Primary(
                if (edit == null) "Neues Profil verwenden" else "Änderungen übernehmen",
                machine.name.isNotBlank() && kg in .01..100.0,
            ) {
                use(edit ?: uid(), machine.copy(step = kg))
            }
        }
    }
}
