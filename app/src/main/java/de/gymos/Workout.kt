package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.round
import kotlinx.coroutines.delay

fun Long.elapsed(): String {
    val total = coerceAtLeast(0) / 1000
    return String.format(Locale.GERMANY, "%02d:%02d", total / 60, total % 60)
}

@Composable
fun Clock(session: WorkoutSession, vm: GymViewModel) {
    var now by remember { mutableLongStateOf(vm.store.clock.millis()) }
    LaunchedEffect(session.pause) {
        while (true) {
            now = vm.store.clock.millis()
            if (session.pause in 1..now) {
                vm.runAction { restDone(context, db) }
                break
            }
            delay(500)
        }
    }
    Row(
        Modifier.fillMaxWidth()
            .background(Raised, rounded)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("●  " + (now - session.start).elapsed(), color = Accent, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(16.dp))
        if (session.pause > now) {
            Text("Pause " + (session.pause - now + 999).elapsed())
            TextButton({ vm.runAction { pause(session.pause + 30000) } }) { Text("+30 s") }
            IconButton({ vm.runAction { pause() } }) { Icon(Icons.Default.Close, "Pause beenden") }
        }
    }
}

@Composable
fun Workout(
    stats: Analysis,
    session: WorkoutSession,
    vm: GymViewModel,
    go: (Int) -> Unit,
    completed: () -> Unit,
) {
    val data = stats.data
    val live = session.end == null
    val moves = data.movesOf(session.id)
    var add by remember { mutableStateOf(false) }
    var replace by remember { mutableStateOf<WorkoutSessionExercise?>(null) }
    var note by rememberSaveable { mutableStateOf(session.note) }
    if (!live) TextButton({ go(3) }) { Text("‹  Zurück zum Verlauf") }
    val rows = moves.flatMap { data.setsOf(it.id) }
    val open = moves.filter { m -> !m.skipped && data.setsOf(m.id).any { !it.confirmed } }
    var chosen by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    val active = moves.find { it.id == chosen } ?: open.firstOrNull() ?: moves.firstOrNull()
    val cache = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (live) {
        Label(session.name)
        if (active != null) {

            LaunchedEffect(active.id) { chosen = active.id }
            val names =
                moves.mapIndexed { i, m ->
                    (i + 1).toString() +
                        "  " +
                        data.exercise(m.exercise).name +
                        when {
                            m.skipped -> " –"
                            m !in open && data.setsOf(m.id).isNotEmpty() -> " ✓"
                            else -> ""
                        }
                }
            if (moves.size > 1)
                Choices(names, names[moves.indexOf(active)]) {
                    chosen = moves[names.indexOf(it)].id
                }
            val sets = data.setsOf(active.id)
            val confirmed = sets.count { it.confirmed }
            Text(
                "Übung " +
                    (moves.indexOf(active) + 1) +
                    " / " +
                    moves.size +
                    "    ·    " +
                    confirmed +
                    " / " +
                    sets.size +
                    " Sätze",
                fontWeight = FontWeight.Bold,
            )
            Track(confirmed.toFloat() / sets.size.coerceAtLeast(1))
        } else {
            Title("Los geht’s")
            Hint("Wähle deine erste Übung aus der Bibliothek.")
        }
    } else {
        Label(
            session.start.date(stats.zone).short() +
                "  /  " +
                (session.end!! - session.start).elapsed() +
                " Min."
        )
        Heading(session.name, 34)
        Heading(rows.volume().fmt() + " kg", 40)
        Hint(
            rows.count { it.confirmed }.toString() +
                " bestätigte Sätze · " +
                moves.count { !it.skipped } +
                " Übungen"
        )
        val records = stats.records.filter { it.effort.session.id == session.id }
        if (records.isNotEmpty()) {
            Label("Bestleistungen")
            Records(stats, records)
        }
    }
    (if (live) listOfNotNull(active) else moves).forEach { move ->
        cache.SaveableStateProvider(move.id) {
            val ex = data.exercise(move.exercise)
            val series =
                stats.efforts.filter { it.exercise == ex.id && it.session.start < session.start }
            val sets = data.setsOf(move.id)
            Panel {
                Heading(ex.name, if (live) 30 else 22)
                Hint(ex.gear + " · " + ex.loadHint)
                if (ex.note.isNotBlank()) Text(ex.note)
                if (move.skipped) {
                    Hint("Übersprungen")
                    if (live)
                        Action("Wieder aufnehmen") {
                            vm.runAction { dao.save(move.copy(skipped = false)) }
                        }
                } else {
                    if (live) {
                        stats.pending(session.day, move.exercise, move.goal)?.let {
                            Text(
                                "Vorgemerkt · " +
                                    it.load.fmt() +
                                    " kg · " +
                                    it.rows().joinToString(" / "),
                                color = Accent,
                            )
                        }
                        with(move.goal) {
                            Text(
                                "Ziel  $count × $low–$high  ·  ${seconds}s Pause",
                                color = Accent,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        series.lastOrNull()?.let { last ->
                            Hint("Zuletzt · " + last.work.joinToString { s -> s.performance })
                            Hint("Bestwert · " + series.maxOf { it.max }.fmt() + " kg")
                        }
                        if (stats.pending(session.day, move.exercise, move.goal) == null) {
                            val advice =
                                remember(stats, move.id) { stats.tipFor(ex.id, session.day) }
                            if (
                                advice.evidence.isNotEmpty() &&
                                    advice.last.goal == move.goal &&
                                    advice.reason in
                                        listOf(
                                            Advice.CHECK,
                                            Advice.HOLD,
                                            Advice.UNKNOWN,
                                            Advice.MAINTAIN,
                                        )
                            )
                                Text(
                                    "Coach · " +
                                        androidx.compose.ui.res.stringResource(
                                            advice.reason.message
                                        ),
                                    color = Accent,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp,
                                )
                        }
                    }
                    val current = sets.indexOfFirst { !it.confirmed }
                    sets.indices
                        .sortedBy { if (it == current) 0 else 1 }
                        .forEach { index ->
                            val row = sets[index]
                            key(row.id) {
                                SetEditor(
                                    index + 1,
                                    row,
                                    move.goal.step,
                                    vm,
                                    live,
                                    index == current,
                                )
                            }
                        }
                    if (live) {
                        if (move !in open && open.isNotEmpty())
                            Primary("Nächste Übung") { chosen = open.first().id }
                        Action("+ Satz") {
                            val last = sets.lastOrNull()
                            vm.runAction {
                                dao.save(
                                    WorkoutSet(
                                        move.id,
                                        (last?.pos ?: -1) + 1,
                                        last?.kg ?: 0.0,
                                        last?.reps ?: move.goal.low,
                                    )
                                )
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            if (sets.any { it.confirmed }) {
                                Confirm(
                                    "Austauschen",
                                    "Beim Austausch auch bestätigte Sätze dieser Übung entfernen?",
                                ) {
                                    replace = move
                                }
                            } else {
                                TextButton({ replace = move }) { Text("Austauschen") }
                                TextButton({
                                    vm.runAction { dao.save(move.copy(skipped = true)) }
                                }) {
                                    Text("Überspringen")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (live) {
        Action("+ Übung hinzufügen") { add = true }
        Field("Trainingsnotiz", note) { value ->
            note = value
            vm.runAction { notes(session.id, value) }
        }
        if (rows.any { it.confirmed }) {
            Label("Gesamte Einheit")
            Heading(rows.volume().fmt() + " kg", 32)
            Hint(
                rows.count { it.confirmed }.toString() +
                    " bestätigte Sätze · Nur bestätigte Sätze werden übernommen."
            )
        }
        Primary("Training abschließen", rows.any { it.confirmed }) {
            vm.runAction(completed) { finish() }
        }
        Confirm("Training verwerfen", "Alle Sätze dieser Einheit löschen?") {
            vm.runAction({ go(0) }) {
                dao.delete(session)
                scheduleRest(context, 0)
            }
        }
    } else {
        TrialResults(stats, session)
        ReportLink(stats, vm, session.start.date(stats.zone).monday())
        if (session.note.isNotBlank()) Text(session.note)
        if (data.live == null)
            Primary("Als neues Training duplizieren") {
                vm.runAction({ go(1) }) { start(copy = session) }
            }
        Confirm("Training löschen", "Gesamtes Training endgültig löschen?") {
            vm.runAction({ go(3) }) { dao.delete(session) }
        }
    }
    if (add || replace != null) {
        val old = replace
        Picker(
            data,
            vm,
            {
                add = false
                replace = null
            },
        ) { ex ->
            vm.runAction({
                add = false
                replace = null
            }) {
                this.add(session.id, ex.id, old)
                chosen =
                    dao.moves()
                        .filter { it.session == session.id && it.exercise == ex.id }
                        .maxByOrNull { it.pos }
                        ?.id
            }
        }
    }
}

@Composable
fun SetEditor(
    number: Int,
    row: WorkoutSet,
    step: Double,
    vm: GymViewModel,
    live: Boolean,
    current: Boolean,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun saved() {
        haptic.performHapticFeedback(
            androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
        )
    }
    var edit by rememberSaveable(row, current) { mutableStateOf(current) }
    var kg by rememberSaveable(row.kg) { mutableStateOf(row.kg.input()) }
    var reps by rememberSaveable(row.reps) { mutableStateOf(row.reps.toString()) }
    var rir by rememberSaveable(row.rir) { mutableStateOf(row.rir?.toString().orEmpty()) }
    var kind by rememberSaveable(row.kind) { mutableStateOf(row.kind) }
    var expanded by remember { mutableStateOf(false) }
    val candidate =
        row.copy(
            kg = kg.decimal() ?: 0.0,
            reps = reps.toIntOrNull() ?: 0,
            rir = if (rir.isBlank()) null else rir.toIntOrNull() ?: -1,
            kind = kind,
        )
    HorizontalDivider(color = Line)
    if (!edit) {
        Row(
            Modifier.fillMaxWidth().clickable { edit = true }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.confirmed) {
                var show by remember { mutableStateOf(false) }
                LaunchedEffect(row.id) { show = true }
                androidx.compose.animation.AnimatedVisibility(show) {
                    Icon(Icons.Default.Check, "Bestätigt", tint = Accent)
                }
            } else Text("○", color = Muted, fontSize = 24.sp)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    "$number  ·  " + if (row.kg == 0.0) "Gewicht eintragen" else row.performance,
                    fontWeight = FontWeight.Bold,
                )
                Hint(row.kind + (row.rir?.let { " · RIR $it" } ?: ""))
            }
            if (row.confirmed || !row.valid())
                Icon(Icons.Default.Edit, "Satz bearbeiten", tint = Muted)
            else
                FilledIconButton({ vm.runAction({ saved() }) { confirm(row) } }) {
                    Icon(Icons.Default.Check, "Satz $number bestätigen")
                }
        }
        return
    }
    Column(
        Modifier.fillMaxWidth().background(Raised, coachShape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Satz $number", Modifier.padding(end = 8.dp), fontWeight = FontWeight.Bold)
            Box {
                TextButton({ expanded = true }) { Text("$kind ▾") }
                DropdownMenu(expanded, { expanded = false }) {
                    kinds.forEach { option ->
                        DropdownMenuItem(
                            { Text(option) },
                            onClick = {
                                kind = option
                                expanded = false
                            },
                        )
                    }
                }
            }
        }

        if (kind == SUPER) Hint("Direkt zur nächsten Übung wechseln. Die Pause entfällt.")
        Label(if (row.confirmed) "Korrektur" else "Vorschlag · noch offen")
        @Composable
        fun Adjust(label: String, value: String, change: (String) -> Unit, adjust: (Int) -> Unit) {
            Text(label, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({ adjust(-1) }) { Text("−", fontSize = 24.sp) }
                androidx.compose.foundation.text.BasicTextField(
                    value,
                    { if (it.matches(Regex("[0-9]{0,4}([.,][0-9]{0,2})?"))) change(it) },
                    modifier =
                        Modifier.weight(1f)
                            .background(MaterialTheme.colorScheme.surface, rounded)
                            .heightIn(min = 48.dp)
                            .padding(vertical = 8.dp)
                            .semantics { contentDescription = label },
                    textStyle =
                        LocalTextStyle.current.copy(
                            fontWeight = FontWeight.Black,
                            fontSize = 28.sp,
                            lineHeight = 34.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
                    singleLine = true,
                    keyboardOptions =
                        androidx.compose.foundation.text.KeyboardOptions(
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                        ),
                )
                IconButton({ adjust(1) }) { Icon(Icons.Default.Add, "$label erhöhen") }
            }
        }
        Adjust("Gewicht · kg", kg, { kg = it }) { sign ->
            kg =
                (round(((kg.decimal() ?: 0.0) + step * sign).coerceIn(0.0, 3000.0) * 100) / 100)
                    .input()
        }
        Adjust("Wdh.", reps, { reps = it }) { sign ->
            reps = ((reps.toIntOrNull() ?: 0) + sign).coerceIn(1, 500).toString()
        }
        var reserve by rememberSaveable { mutableStateOf(rir.isNotBlank()) }
        TextButton({ reserve = !reserve }) {
            Text(
                if (reserve) "Reserve ausblenden"
                else "Reserve · " + rir.ifBlank { "optional" } + "  +"
            )
        }
        if (reserve) {
            Field("Reserve · optional", rir, number = true) { rir = it }
            Hint("Wie viele Wiederholungen wären noch möglich gewesen? 0 bis 10")
        }
        Primary("Satz $number bestätigen", candidate.valid()) {
            vm.runAction({
                saved()
                edit = false
            }) {
                confirm(candidate)
            }
        }
        if (live) Confirm("Satz entfernen", "Satz entfernen?") { vm.runAction { dao.delete(row) } }
    }
    if (!candidate.valid() && kg.isNotEmpty()) Hint("0,01–3000 kg · 1–500 Wdh. · RIR 0–10")
    if (row.confirmed)
        TextButton({
            edit = false
            kg = row.kg.input()
            reps = row.reps.toString()
            rir = row.rir?.toString().orEmpty()
            kind = row.kind
        }) {
            Text("Abbrechen")
        }
}
