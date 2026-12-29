package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.room.withTransaction
import java.time.*

@Composable
fun Label(value: String) {
    Text(
        value.uppercase(java.util.Locale.GERMAN),
        color = Accent,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        letterSpacing = 1.sp,
    )
}

internal val onboardingWeekdayNames = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
internal fun toggleAvailableDay(mask: Int, index: Int): Int =
    if (index in 0..6) mask xor (1 shl (index + 1)) else mask

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OnboardingWeekdays(mask: Int, change: (Int) -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        weekdays.forEachIndexed { index, short ->
            val selected = mask and (1 shl (index + 1)) != 0
            FilterChip(selected, { change(toggleAvailableDay(mask, index)) },
                label = { Text(short) },
                modifier = Modifier.sizeIn(minWidth = 52.dp, minHeight = 48.dp)
                    .semantics { contentDescription = onboardingWeekdayNames[index] })
        }
    }
}

@Composable
fun GoalEditor(data: Snapshot, vm: GymViewModel, first: Boolean, close: () -> Unit) {
    val now = LocalDate.now(vm.store.clock)
    val current = data.phase
    val base = data.profile ?: return
    var step by remember { mutableIntStateOf(0) }
    var mode by remember { mutableStateOf(current?.mode ?: BUILD) }
    var fitness by remember { mutableStateOf(data.options.fitness) }
    var profile by remember { mutableStateOf(base) }
    var weekly by remember { mutableIntStateOf(data.weeklyOn(now)) }
    var budget by remember { mutableStateOf(base.budget.takeIf { it > 0 }?.toString().orEmpty()) }
    var focus by remember { mutableStateOf(current?.focus) }
    var load by remember { mutableStateOf(current?.goalKg?.input().orEmpty()) }
    var count by remember { mutableIntStateOf(current?.count ?: 3) }
    var reps by remember { mutableIntStateOf(current?.reps ?: 10) }
    var target by remember { mutableStateOf(current?.targetGrams?.kgText().orEmpty()) }
    var weight by remember { mutableStateOf("") }
    var create by remember { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(!first && (current?.focus != null || current?.targetGrams != null)) }
    var planDetails by rememberSaveable { mutableStateOf(false) }
    var focusPicker by rememberSaveable { mutableStateOf(false) }
    var split by
        remember(profile.available, weekly) {
            mutableStateOf(profile.proposal(weekly)?.plan?.name ?: "Ganzkörper")
        }
    val proposal =
        remember(profile.available, weekly, split) {
            if (data.plans.isEmpty() && split != "Individuell")
                profile.proposal(weekly, split) ?: draft(split)
            else null
        }
    fun skip() {
        if (first) vm.runAction(close) { dao.save(base.copy(setup = "done")) } else close()
    }
    fun save(simple: Boolean) {
        vm.runAction(close) {
            db.withTransaction {
                changeOptions { it.copy(fitness = fitness) }
                dao.save(profile.copy(setup = "done", budget = budget.toIntOrNull() ?: 0))
                if (first) weekly(weekly, true)
                setPhase(
                    Phase(
                        since = now.toEpochDay(),
                        mode = mode,
                        focus = if (simple) current?.focus.takeUnless { first } else focus,
                        goalKg = if (simple) current?.goalKg.takeUnless { first } else if (focus == null) null else load.decimal(),
                        count = if (simple && !first) current?.count ?: count else count,
                        reps = if (simple && !first) current?.reps ?: reps else reps,
                        targetGrams = when {
                            mode != LOSE -> null
                            simple && !first -> current?.targetGrams
                            simple -> null
                            else -> grams(target)
                        },
                    )
                )
                if (!simple && create && proposal != null) plan(proposal)
                if (!simple && weight.isNotBlank())
                    measure(now.toEpochDay(), requireNotNull(grams(weight)), null)
            }
        }
    }
    Sheet(
        if (first) listOf("Dein Ziel", "Dein Alltag", "Plan erstellen", "Vorschau")[step]
        else "Ziel ändern",
        { if (step > 0) step-- else skip() },
    ) {
        if (first) Hint("Schritt ${step + 1} von 4 · jederzeit überspringbar")
        when (step) {
            0 -> {
                Spacer(Modifier.height(16.dp))
                Title("Wofür trainierst du?")
                Hint("Dein Coach richtet sich nach deinem Ziel. Du kannst es jederzeit ändern.")
                Spacer(Modifier.height(16.dp))
                listOf(BUILD, LOSE, "Kraft & Fitness").forEachIndexed { i, title ->
                    OptionRow(title, if (fitness) i == 2 else mode == title) {
                        fitness = i == 2
                        mode = if (fitness) BUILD else title
                    }
                }
                Spacer(Modifier.weight(1f))
                Primary("Weiter") { step = 1 }
                if (first) TextButton({ save(true) }, Modifier.fillMaxWidth()) { Text("Nur Ziel speichern") }
                TextButton({ skip() }, Modifier.fillMaxWidth()) {
                    Text(if (first) "Erst mal frei trainieren" else "Zurück")
                }
            }
            1 -> {
                Title("Wann passt es?")
                Hint("Verfügbare Tage · Mehrfachauswahl")
                OnboardingWeekdays(profile.available) { profile = profile.copy(available = it) }
                if (first) Steps("Einheiten pro Woche", weekly, 1..14) { weekly = it }
                else Hint("Wochenziel unter „Profil und Ziele“ ändern.")
                Field("Minuten pro Woche · optional", budget, number = true) { budget = it }
                if (profile.availableDays().size in 1 until weekly)
                    Hint("Weniger verfügbare Tage als Einheiten. Prüfe, ob dein Ziel passt.")
                Spacer(Modifier.weight(1f))
                Primary(
                    "Planvorschlag ansehen",
                    budget.isEmpty() || budget.toIntOrNull() in 1..9999,
                ) {
                    step++
                }
                Action("Zeitplanung überspringen") {
                    profile = base
                    weekly = data.weeklyOn(now)
                    budget = base.budget.takeIf { it > 0 }?.toString().orEmpty()
                    step++
                }
            }
            2 -> {
                Title("Dein Trainingssplit")
                if (data.plans.isEmpty()) {
                    Hint("Wähle die Vorlage für deinen Alltag.")
                    listOf("Ganzkörper", "Upper/Lower", "Push/Pull/Legs", "Individuell").forEach {
                        name ->
                        OptionRow(name, name == split) { split = name }
                    }
                    Spacer(Modifier.weight(1f))
                    Primary("Vorschau öffnen") {
                        create = proposal != null
                        step = 3
                    }
                } else {
                    Hint("Dein vorhandener Trainingsplan bleibt erhalten.")
                    Spacer(Modifier.weight(1f))
                    Primary("Etappe wählen") { step = 3 }
                }
                if (data.plans.isEmpty())
                    TextButton({
                        create = false
                        step = 3
                    }) {
                        Text("Ohne neuen Plan weiter")
                    }
            }
            else -> {
                Title("Dein Fokus")
                Label(if (fitness) "Kraft & Fitness" else mode)
                TrainingDisclosure("Ziel genauer einstellen", "Fokusübung und Gewicht · optional", details) { details = it }
                if (details) {
                    Route("Fokusübung · optional", focus?.let { data.exercise(it).label } ?: "Keine gewählt") { focusPicker = true }
                    if (focus != null) {
                        TextButton({ focus = null; load = "" }) { Text("Fokus entfernen") }
                        Field("Etappenziel in kg · optional", load, number = true) { load = it }
                        if (load.isNotBlank()) {
                            Steps("Sätze", count, 1..30) { count = it }
                            Steps("Wiederholungen", reps, 1..200) { reps = it }
                        }
                    }
                    if (first && data.weights.isEmpty())
                        Field("Körpergewicht heute · kg", weight, number = true) { weight = it }
                    if (mode == LOSE) Field("Zielgewicht in kg · optional", target, number = true) { target = it }
                }
                if (split == "Individuell" && data.plans.isEmpty()) {
                    Hint(
                        "Deinen eigenen Split erstellst du nach der Zielwahl unter Training → Trainingspläne → Individuell."
                    )
                }
                if (proposal != null) {
                    Panel {
                        Heading(proposal.plan.name)
                        proposal.days.forEach { entry ->
                            Text(
                                weekdays[entry.day.weekday - 1] +
                                    " · " +
                                    entry.day.name +
                                    " · ca. " +
                                    entry.minutes() +
                                    " Min."
                            )
                            if (planDetails) Hint(entry.items.joinToString { data.exercise(it.exercise).name })
                        }
                        TrainingDisclosure("Übungen im Vorschlag", null, planDetails) { planDetails = it }
                        Toggle("Plan anlegen", create) { create = it }
                    }
                } else
                    Hint(
                        if (data.plans.isNotEmpty()) "Dein vorhandener Plan hat Vorrang."
                        else "Du kannst frei trainieren."
                    )
                val valid =
                    (load.isEmpty() || focus == null || (load.decimal() ?: 0.0) in 0.01..3000.0) &&
                        (weight.isEmpty() || grams(weight) != null) &&
                        (mode != LOSE || target.isEmpty() || grams(target) != null)
                if (!valid) {
                    Hint("Bitte positive kg-Werte prüfen.")
                    if (!details) Action("Optionale Angaben prüfen") { details = true }
                }
                Primary("Ziel speichern", valid) { save(false) }
                if (create && proposal != null) Hint("Beim Überspringen wird kein neuer Plan angelegt.")
                Action("Optionale Angaben überspringen") { save(true) }
            }
        }
    }
    if (focusPicker) Picker(data, vm, { focusPicker = false }, readOnly = true) {
        focus = it.id
        focusPicker = false
    }
}

@Composable
fun Goals(data: Snapshot, vm: GymViewModel, close: () -> Unit) {
    val today = LocalDate.now(vm.store.clock)
    val phase = data.phase
    var editor by remember { mutableStateOf(false) }
    var amount by remember(data.weeks) { mutableIntStateOf(data.weeklyOn(today)) }
    var instant by remember { mutableStateOf(false) }
    val stats = remember(data, today) { Analysis(data, today, vm.store.clock.zone) }
    Sheet("Profil und Ziele", close) {
        Title("Profil")
        data.profile?.let { p ->
            if (p.availableDays().isNotEmpty())
                Hint(
                    p.availableDays().joinToString(" · ") { weekdays[it - 1] } +
                        if (p.budget > 0) "  /  " + p.budget + " Min. pro Woche" else ""
                )
        }
        Label("Hauptziel")
        Heading(
            if (data.options.fitness && phase != null) "Kraft & Fitness"
            else phase?.mode ?: "Freies Training",
            28,
        )
        phase?.let { p ->
            Label("Seit " + p.since.calendar().short())
            p.focus?.let { id ->
                Heading(data.exercise(id).label)
                val latest =
                    stats.efforts.lastOrNull { it.exercise == id && it.day.toEpochDay() >= p.since }
                if (p.goalKg != null) {
                    Text("${p.count} × ${p.reps} bei ${p.goalKg.fmt()} kg")
                    if (latest == null) Hint("Noch keine Vergleichseinheit in dieser Phase.")
                    else {
                        val gaps = p.gaps(latest.work)
                        gaps.forEachIndexed { i, gap ->
                            Text(
                                "Satz ${i+1} · " +
                                    if (gap == 0) "erreicht"
                                    else "noch $gap Wdh. bei ${p.goalKg.fmt()} kg"
                            )
                            LinearProgressIndicator(
                                progress = { 1f - gap.toFloat() / p.reps },
                                Modifier.fillMaxWidth(),
                            )
                        }
                        if (gaps.all { it == 0 }) {
                            Primary("Nächsten Schritt wählen") { editor = true }
                            Action("Ziel halten") { close() }
                        }
                    }
                }
            }
            if (data.profile?.showWeight == true && p.targetGrams != null) {
                Text("Zielgewicht · ${p.targetGrams.kgText()} kg")
                data.weights
                    .maxByOrNull { it.day }
                    ?.let {
                        Hint(
                            "Abstand zum letzten Messwert · " +
                                kotlin.math.abs(it.grams - p.targetGrams).kgText() +
                                " kg"
                        )
                    }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf(PAUSED, DONE, ARCHIVED).forEach { status ->
                    TextButton({ vm.runAction { dao.save(p.copy(status = status)) } }) {
                        Text(
                            when (status) {
                                PAUSED -> "Pausieren"
                                DONE -> "Abschließen"
                                else -> "Archivieren"
                            }
                        )
                    }
                }
            }
        }
        Action(if (phase == null) "Ziel wählen" else "Ziel ändern") { editor = true }
        Panel {
            Heading("Diese Woche")
            Text("${stats.count} von ${data.weeklyOn(today)} Einheiten")
            stats.next?.let {
                Hint("Nächster Termin · " + it.first.short() + " · " + it.second.name)
            }
            data.weeks
                .filter { it.fromDay > today.toEpochDay() }
                .forEach {
                    Hint("Ab " + it.fromDay.calendar().short() + " · " + it.amount + " Einheiten")
                }
            Steps("Wochenziel", amount, 1..14) { amount = it }
            Toggle("Schon für diese Woche", instant) { instant = it }
            Action(if (instant) "Ab heute übernehmen" else "Ab nächstem Montag übernehmen") {
                vm.runAction { weekly(amount, instant) }
            }
        }
        data.phases
            .filter { it.status != ACTIVE }
            .sortedByDescending { it.since }
            .forEach { p ->
                Hint(p.mode + " · " + p.since.calendar().short() + " · " + p.status)
                if (p.status == PAUSED)
                    Action("Als neue Phase fortsetzen") {
                        vm.runAction {
                            setPhase(
                                p.copy(id = uid(), since = today.toEpochDay(), status = ACTIVE)
                            )
                        }
                    }
            }
    }
    if (editor) GoalEditor(data, vm, false) { editor = false }
}

@Composable
fun Weigh(data: Snapshot, vm: GymViewModel, close: () -> Unit) {
    val today = LocalDate.now(vm.store.clock)
    var date by remember { mutableStateOf(today) }
    var input by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val old = data.weights.find { it.day == date.toEpochDay() }
    val value = grams(input)
    val context = LocalContext.current
    fun submit() {
        val new = requireNotNull(value)
        vm.runAction({
            ask = false
            input = ""
        }) {
            measure(date.toEpochDay(), new, old)
        }
    }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    Sheet("Gewicht erfassen", close) {
        Action(date.short()) {
            android.app
                .DatePickerDialog(
                    context,
                    if (data.light) R.style.GymPickerLight else R.style.GymPickerDark,
                    { _, y, m, d ->
                        date = LocalDate.of(y, m + 1, d)
                        input = ""
                    },
                    date.year,
                    date.monthValue - 1,
                    date.dayOfMonth,
                )
                .apply {
                    datePicker.maxDate = vm.store.clock.millis()
                    datePicker.minDate = 0
                }
                .show()
        }

        androidx.compose.material3.OutlinedTextField(
            input,
            { input = it },
            Modifier.fillMaxWidth().focusRequester(focus),
            singleLine = true,
            label = { Text("Körpergewicht · kg") },
            keyboardOptions =
                androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal
                ),
            textStyle =
                LocalTextStyle.current.copy(
                    fontSize = 40.sp,
                    lineHeight = 48.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                ),
        )
        if (input.isNotEmpty() && value == null)
            Hint("Positive kg mit Komma oder Punkt eingeben. Maximal drei Nachkommastellen.")
        if (old != null) Hint("Gespeichert · ${old.grams.kgText()} kg")
        Primary(
            if (old == null) "Gewicht speichern" else "Eintrag ersetzen",
            value != null && date <= today,
        ) {
            if (data.checkWeight(date.toEpochDay(), requireNotNull(value), today)) ask = true
            else submit()
        }
        WeightSummary(data, today)
        BodyTrend(data, today)
        data.weights
            .sortedByDescending { it.day }
            .forEach { row ->
                Panel {
                    Heading(row.day.calendar().short() + " · " + row.grams.kgText() + " kg")
                    TextButton({
                        date = row.day.calendar()
                        input = row.grams.kgText()
                        focus.requestFocus()
                    }) {
                        Text("Korrigieren")
                    }
                    Confirm("Löschen", "Messwert vom " + row.day.calendar().short() + " löschen?") {
                        vm.runAction { dao.delete(row) }
                    }
                }
            }
    }
    if (ask && value != null)
        AlertDialog(
            onDismissRequest = { ask = false },
            title = {
                Heading(if (old == null) "Größere Änderung prüfen" else "Eintrag ersetzen?")
            },
            text = {
                Text(
                    (old
                            ?: data.weights
                                .filter { it.day < date.toEpochDay() }
                                .maxByOrNull { it.day }
                            ?: data.weights.minByOrNull { it.day })
                        ?.grams
                        ?.kgText()
                        .orEmpty() + " kg → " + value.kgText() + " kg"
                )
            },
            confirmButton = { TextButton({ submit() }) { Text("Bestätigen") } },
            dismissButton = { TextButton({ ask = false }) { Text("Abbrechen") } },
        )
}

@Composable
fun WeightSummary(data: Snapshot, today: LocalDate) {
    val latest = data.weights.maxByOrNull { it.day } ?: return
    val rows = data.weights.filter { it.day.calendar().monday() == today.monday() }
    Label("Körpergewicht")
    Heading(latest.grams.kgText() + " kg", 32)
    Hint("Letzte Messung · " + latest.day.calendar().short())
    if (rows.isNotEmpty())
        Text(
            "Ø diese Woche · " +
                java.lang.String.format(
                    java.util.Locale.GERMANY,
                    "%.1f",
                    rows.map { it.grams }.average() / 1000,
                ) +
                " kg · " +
                rows.size +
                " Messtage"
        )
}

@Composable
fun OptionRow(label: String, selected: Boolean, click: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) Raised else MaterialTheme.colorScheme.surface, rounded)
            .border(1.dp, if (selected) Accent else Line, rounded)
            .selectable(
                selected,
                role = androidx.compose.ui.semantics.Role.RadioButton,
                onClick = click,
            )
            .heightIn(min = 68.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Heading(label, 17)
            when (label) {
                BUILD -> Hint("Kraft und Leistung entwickeln")
                LOSE -> Hint("Gewichtstrend und Konstanz")
                "Kraft & Fitness" -> Hint("Persönliche Leistung verbessern")
                "Ganzkörper" -> Hint("Alle großen Muskelgruppen")
                "Upper/Lower" -> Hint("Ober- und Unterkörper")
                "Push/Pull/Legs" -> Hint("Drücken, Ziehen und Beine")
                "Individuell" -> Hint("Eigene Zusammenstellung")
            }
        }
    }
}
