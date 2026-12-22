package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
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
fun Clock(session: WorkoutSession, vm: GymViewModel, training: Boolean, open: () -> Unit) {
    var now by remember { mutableLongStateOf(vm.store.clock.millis()) }
    LaunchedEffect(session.pause, training) {
        while (true) {
            now = vm.store.clock.millis()
            if (session.pause in 1..now) {
                vm.runAction { syncRest(context, db) }
                break
            }
            if (!training && session.pause == 0L) break
            delay(if (session.pause > now) (session.pause - now) % 1000 + 1 else 500)
        }
    }
    if (!training && session.pause <= now) return
    if (session.pause <= now) {
        Text((now - session.start).elapsed(), color = Muted, fontWeight = FontWeight.Bold)
    } else {
        Column(Modifier.fillMaxWidth().background(Raised, rounded).padding(12.dp)) {
            Label("Satzpause")
            Text(
                (session.pause - now + 999).elapsed(),
                fontSize = 40.sp,
                lineHeight = 44.sp,
                color = Accent,
                fontWeight = FontWeight.Black,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({
                    vm.runAction { syncRest(context, db, session.timer?.generation, "stop") }
                }) {
                    Text("Pause beenden")
                }
                TextButton({
                    vm.runAction { syncRest(context, db, session.timer?.generation, "extend") }
                }) {
                    Text("+30 s")
                }
            }
            if (!training) TextButton(open) { Text("Zur Einheit") }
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
    var showResult by rememberSaveable { mutableStateOf(!live) }
    if (!live)
        TextButton({ go(3) }) {
            Text(
                if (showResult) "‹  Ergebnis"
                else "‹  Training vom " + session.start.date(stats.zone).short()
            )
        }
    val rows = moves.flatMap { data.setsOf(it.id) }
    val open = moves.filter { m -> !m.skipped && data.setsOf(m.id).any { !it.confirmed } }
    var chosen by rememberSaveable(session.id) { mutableStateOf<String?>(null) }
    val active = moves.find { it.id == chosen } ?: open.firstOrNull() ?: moves.firstOrNull()
    val cache = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (live) {
        var menu by remember { mutableStateOf("") }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ go(0) }) { Text("‹", fontSize = 30.sp) }
            Box(Modifier.weight(1f)) { Heading(session.name, 18) }
            MusicButton(data, vm)
            IconButton({ menu = "Training" }) { Icon(Icons.Default.MoreVert, "Trainingsoptionen") }
        }
        when (menu) {
            "Zeit" -> Preparation(stats, null, vm) { menu = "" }
            "Profil" -> active?.let { Equipment(data, it, vm) { menu = "" } }
            "Wechsel" ->
                Drawer("Übung auswählen", { menu = "" }) {
                    moves.forEach { item ->
                        Route(
                            data.exercise(item.exercise).name,
                            if (item.skipped) "Übersprungen"
                            else if (item in open) "Offen" else "Abgeschlossen",
                        ) {
                            chosen = item.id
                            menu = ""
                        }
                    }
                }
            "Training" ->
                Drawer("Training", { menu = "" }) {
                    if (active != null) {
                        Route("Übung wechseln") { menu = "Wechsel" }
                        Route("Geräteprofil") { menu = "Profil" }
                        Route("Restzeit anpassen") { menu = "Zeit" }
                        if (data.setsOf(active.id).none { it.confirmed } && !active.skipped)
                            Route("Übung überspringen") {
                                vm.runAction({
                                    menu = ""
                                    chosen = null
                                }) {
                                    dao.save(active.copy(skipped = true))
                                }
                            }
                    }
                    Route("Übung hinzufügen") {
                        menu = ""
                        add = true
                    }
                    Field("Trainingsnotiz", note) {
                        note = it
                        vm.runAction { notes(session.id, note) }
                    }
                    Confirm("Training verwerfen", "Die gesamte laufende Einheit löschen?") {
                        vm.runAction({ go(0) }) {
                            removeSession(session)
                            syncRest(context, db)
                        }
                    }
                    if (rows.any { it.confirmed }) Primary("Training abschließen") { menu = "Ende" }
                }
            "Ende" ->
                Drawer("Training abschließen?", { menu = "" }) {
                    Heading(rows.volume().fmt() + " kg", 32)
                    Hint(
                        rows.count { it.confirmed }.toString() +
                            " bestätigte Sätze · Offene Sätze entfallen."
                    )
                    Field("Trainingsnotiz", note) {
                        note = it
                        vm.runAction { notes(session.id, note) }
                    }
                    Primary("Einheit speichern") {
                        vm.runAction(completed) {
                            notes(session.id, note)
                            finish()
                        }
                    }
                    Action("Weiter trainieren") { menu = "" }
                }
        }
        if (session.pause > 0L && (active == null || active.skipped)) Clock(session, vm, true) {}
        if (active != null) {
            LaunchedEffect(active.id) { chosen = active.id }
            val sets = data.setsOf(active.id)
            val confirmed = sets.count { it.confirmed }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ÜBUNG ${moves.indexOf(active)+1} / ${moves.size}",
                    Modifier.weight(1f),
                    color = Muted,
                    fontSize = 12.sp,
                )
                if (session.pause == 0L) Box { Clock(session, vm, true) { menu = "Wechsel" } }
            }
            Track(
                (moves.indexOf(active) + confirmed.toFloat() / sets.size.coerceAtLeast(1)) /
                    moves.size
            )
        } else {
            Title("Los geht’s")
            Hint("Wähle deine erste Übung aus der Bibliothek.")
        }
    } else {
        if (showResult) {
            DayResult(stats, session, vm)
            val records = stats.records.filter { it.effort.session.id == session.id }
            if (records.isNotEmpty()) {
                Label("Bestleistungen")
                Records(stats, records)
            }
            Primary("Fertig") { go(0) }
            Action("Sätze ansehen und korrigieren") { showResult = false }
            return
        } else {
            Title(session.name)
            Action("Ergebnis ansehen") { showResult = true }
        }
    }
    (if (live) listOfNotNull(active) else moves).forEach { move ->
        cache.SaveableStateProvider(move.id) {
            val ex = data.exercise(move.exercise)
            val series =
                stats.efforts.filter { it.exercise == ex.id && it.session.start < session.start }
            val sets = data.setsOf(move.id)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading(ex.name, if (live) 32 else 22)
                Hint(
                    ex.gear +
                        " · " +
                        move.goal.count +
                        " Arbeitssätze" +
                        if (ex.gear in listOf("Langhantel", "Maschine", "Kabelzug")) ""
                        else " · " + ex.loadHint
                )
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
                        series.lastOrNull()?.let { last ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surface, rounded)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Label("Letztes Training")
                                    Heading(
                                        if (last.work.all { it.kg == last.max })
                                            last.max.fmt() +
                                                " kg  ×  " +
                                                last.work.joinToString(" / ") { it.reps.toString() }
                                        else last.work.joinToString { it.performance },
                                        17,
                                    )
                                }
                                Hint("PR " + series.maxOf { it.max }.fmt() + " kg")
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                        listOf("Satz", "kg", "Wdh.", "Art", "").forEach {
                            Text(
                                it.uppercase(),
                                Modifier.weight(1f),
                                fontSize = 11.sp,
                                color = Muted,
                            )
                        }
                    }
                    val current = sets.indexOfFirst { !it.confirmed }
                    var editing by rememberSaveable { mutableStateOf<String?>(null) }
                    sets.indices.forEach { index ->
                        val row = sets[index]
                        key(row.id) {
                            val selected = index == current && live
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(
                                        if (selected) Raised else MaterialTheme.colorScheme.surface,
                                        rounded,
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) Accent else Color.Transparent,
                                        rounded,
                                    )
                                    .clickable { editing = row.id }
                                    .heightIn(min = 48.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(
                                        (index + 1).toString(),
                                        if (row.kg > 0) row.kg.fmt() else "–",
                                        row.reps.toString(),
                                        row.kind,
                                    )
                                    .forEach {
                                        Text(
                                            it,
                                            Modifier.weight(1f),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    if (row.confirmed)
                                        Icon(
                                            Icons.Default.Check,
                                            "Bestätigt",
                                            Modifier.background(
                                                    Lime,
                                                    androidx.compose.foundation.shape.CircleShape,
                                                )
                                                .padding(3.dp)
                                                .size(16.dp),
                                            tint = OnLime,
                                        )
                                    else Text("○", color = Muted)
                                }
                            }
                            if (editing == row.id)
                                Drawer(
                                    if (row.confirmed) "Satz korrigieren" else "Satz anpassen",
                                    { editing = null },
                                ) {
                                    SetEditor(
                                        index + 1,
                                        row,
                                        move.goal.step,
                                        vm,
                                        live,
                                        data.options.haptic,
                                        true,
                                    ) {
                                        editing = null
                                    }
                                }
                        }
                    }
                    if (live) {
                        if (session.pause > 0L) Clock(session, vm, true) {}
                        if (session.pause > 0L && current >= 0)
                            Primary("Weiter zum Satz") {
                                vm.runAction {
                                    syncRest(context, db, session.timer?.generation, "stop")
                                }
                            }
                        if (session.pause == 0L && current >= 0)
                            key(sets[current].id) {
                                SetEditor(
                                    current + 1,
                                    sets[current],
                                    move.goal.step,
                                    vm,
                                    live,
                                    data.options.haptic,
                                    false,
                                ) {}
                            }
                        if (move !in open && open.isNotEmpty())
                            Primary("Nächste Übung") { chosen = open.first().id }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton({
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
                            }) {
                                Text("+ Satz")
                            }
                            if (warmups(ex, sets, move.goal.step).isNotEmpty())
                                TextButton({ vm.runAction { prepare(move, sets) } }) {
                                    Text("Aufwärmen")
                                }
                        }
                        if (current >= 0) {
                            var swap by remember { mutableStateOf(false) }
                            TextButton({ swap = true }) { Text("Gerät besetzt?") }
                            if (swap)
                                Drawer("Übung ersetzen", { swap = false }) {
                                    var choice by remember { mutableStateOf<Exercise?>(null) }
                                    data.alternatives(move).forEach { candidate ->
                                        OptionRow(candidate.label, choice == candidate) {
                                            choice = candidate
                                        }
                                    }
                                    choice?.let { candidate ->
                                        Hint(
                                            "Nur offene Sätze · eigener Lastverlauf für " +
                                                candidate.label
                                        )
                                        Primary("Ersatz übernehmen") {
                                            vm.runAction({
                                                swap = false
                                                chosen = null
                                            }) {
                                                this.add(session.id, candidate.id, move)
                                            }
                                        }
                                    }
                                    Action("Bibliothek öffnen") {
                                        swap = false
                                        replace = move
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
    if (live) {
        if (moves.isEmpty()) Primary("+ Übung hinzufügen") { add = true }
        else TextButton({ add = true }) { Text("+ Übung hinzufügen") }
        if (rows.any { it.confirmed }) {
            var finishing by remember { mutableStateOf(false) }
            if (open.isEmpty()) Primary("Training abschließen") { finishing = true }
            else Action("Training abschließen") { finishing = true }
            if (finishing)
                Drawer("Einheit abschließen?", { finishing = false }) {
                    Heading(rows.volume().fmt() + " kg", 32)
                    Hint(
                        rows.count { it.confirmed }.toString() +
                            " bestätigte Sätze · Offene Sätze entfallen."
                    )
                    Field("Trainingsnotiz", note) { note = it }
                    Primary("Einheit speichern") {
                        vm.runAction(completed) {
                            notes(session.id, note)
                            finish()
                        }
                    }
                    Action("Weiter trainieren") { finishing = false }
                }
        }
    } else {
        TrialResults(stats, session)
        HealthPanel(vm, session)
        ReportLink(stats, vm, session.start.date(stats.zone).monday())
        if (session.note.isNotBlank()) Text(session.note)
        if (data.live == null)
            Primary("Als neues Training duplizieren") {
                vm.runAction({ go(1) }) { start(copy = session) }
            }
        Confirm("Training löschen", "Gesamtes Training endgültig löschen?") {
            vm.runAction({ go(3) }) { removeSession(session) }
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
    haptics: Boolean = true,
    detail: Boolean = false,
    close: () -> Unit = {},
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    fun saved() {
        if (haptics)
            haptic.performHapticFeedback(
                androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
            )
    }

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
    Column(
        Modifier.fillMaxWidth().background(Raised, coachShape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Satz $number" + if (row.confirmed) "" else " · Vorschlag",
                Modifier.padding(end = 8.dp),
                fontWeight = FontWeight.Bold,
            )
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

        @Composable
        fun RowScope.Adjust(
            label: String,
            value: String,
            change: (String) -> Unit,
            adjust: (Int) -> Unit,
        ) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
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
                                fontSize = 21.sp,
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
                Hint(label)
            }
        }
        @Composable
        fun Adjustments() {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked =
                    maxWidth < 320.dp ||
                        androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.1f ||
                        kg.length > 4

                val controls: @Composable RowScope.(Boolean) -> Unit = { weight ->
                    if (weight)
                        Adjust("Gewicht · kg", kg, { kg = it }) { sign ->
                            kg =
                                (round(
                                        ((kg.decimal() ?: 0.0) + step * sign).coerceIn(
                                            0.0,
                                            3000.0,
                                        ) * 100
                                    ) / 100)
                                    .input()
                        }
                    else
                        Adjust("Wdh.", reps, { reps = it }) { sign ->
                            reps = ((reps.toIntOrNull() ?: 0) + sign).coerceIn(1, 500).toString()
                        }
                }
                if (stacked) {
                    Row { controls(true) }
                    Row { controls(false) }
                } else
                    Row(Modifier.fillMaxWidth()) {
                        controls(true)
                        controls(false)
                    }
            }
        }
        Adjustments()
        var reserve by rememberSaveable { mutableStateOf(rir.isNotBlank()) }
        TextButton({ reserve = !reserve }) {
            Text(if (reserve) "RIR ausblenden" else "RIR · " + rir.ifBlank { "optional" } + "  +")
        }
        if (reserve) {
            Field("Reserve · optional", rir, number = true) { rir = it }
            Hint("Wie viele Wiederholungen wären noch möglich gewesen? 0 bis 10")
        }
        Primary(
            if (row.confirmed) "Korrektur speichern" else "Satz bestätigen",
            candidate.valid(),
        ) {
            vm.runAction({
                saved()
                close()
            }) {
                confirm(candidate)
            }
        }
        if (live && detail)
            Confirm("Satz entfernen", "Satz entfernen?") { vm.runAction { dao.delete(row) } }
    }
    if (!candidate.valid() && kg.isNotEmpty()) Hint("0,01–3000 kg · 1–500 Wdh. · RIR 0–10")
    if (row.confirmed)
        TextButton({
            close()
            kg = row.kg.input()
            reps = row.reps.toString()
            rir = row.rir?.toString().orEmpty()
            kind = row.kind
        }) {
            Text("Abbrechen")
        }
}
