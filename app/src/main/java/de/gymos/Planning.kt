package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
internal fun TrainingDisclosure(title: String, detail: String? = null, expanded: Boolean, change: (Boolean) -> Unit) {
    val action = gymSharedText(if (expanded) R.string.shared_close else R.string.shared_open_action)
    val state = gymSharedText(if (expanded) R.string.shared_expanded else R.string.shared_collapsed)
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = action) { change(!expanded) }
            .heightIn(min = 56.dp)
            .semantics { stateDescription = state }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            detail?.let { Hint(it) }
        }
        Text(if (expanded) "−" else "+", color = Accent, fontSize = 24.sp)
    }
}

@Composable
fun Plans(stats: Analysis, vm: GymViewModel) {
    val data = stats.data
    var edit by remember { mutableStateOf<PlanDraft?>(null) }
    var catalogOpen by remember { mutableStateOf(false) }
    var cardioFromCatalog by rememberSaveable { mutableStateOf(false) }
    var generatorOpen by remember { mutableStateOf(false) }
    Title("Training")
    CardioQuickEntry(stats, vm)
    CardioHistoryEntry(stats, vm)
    data.plans.firstOrNull { it.enabled != false }?.let { Hint(it.name) }
    var manage by remember { mutableStateOf(false) }
    var prep by remember { mutableStateOf(false) }
    var moreDays by rememberSaveable { mutableStateOf(false) }
    var expandedPlan by rememberSaveable { mutableStateOf<String?>(null) }
    var sharing by remember { mutableStateOf<WorkoutPlan?>(null) }
    sharing?.let { plan ->
        Sheet("Plan teilen", { sharing = null }) {
            val json =
                transferJson.encodeToString(PlanFile.serializer(), data.edit(plan).file(data))
            Hint(plan.name + " · Nur Plan und Übungsnamen, ohne Verlauf, Notizen und Messwerte.")
            if (runCatching { parsePlan(json) }.isSuccess) JsonActions(json, vm)
            else Hint("Bitte Namen, doppelte Übungen und die Grenzen des Austauschformats prüfen.")
        }
    }
    val nextDay = stats.next?.second
    if (nextDay != null) {
        Panel {
            Label(weekdays[nextDay.weekday - 1] + " · Nächster Termin")
            Heading(nextDay.name, 26)
            val items = data.targetsOf(nextDay.id)
            Hint("${items.size} Übungen · ca. ${items.sumOf{it.goal.minutes()}} Min.")
            Primary("Training starten") { vm.runAction { start(nextDay) } }
            TextButton({ prep = true }) { Text("Check-in · Heute weniger Zeit?") }
        }
        if (prep) Preparation(stats, nextDay, vm) { prep = false }
        TextButton({ vm.runAction { start() } }, Modifier.fillMaxWidth()) { Text("Freies Training starten") }
    } else {
        Heading("Deine nächste Einheit", 26)
        Hint("Starte frei oder wähle einen Trainingsplan.")
        Primary("Freies Training starten") { vm.runAction { start() } }
    }
    val otherDays = data.activeDays.sortedBy { it.weekday }.filter { it != nextDay }
    if (otherDays.isNotEmpty()) {
        TrainingDisclosure("Weitere Trainings", "${otherDays.size} Trainingstage", moreDays) { moreDays = it }
        if (moreDays) otherDays.forEach { day ->
            Route(day.name, weekdays[day.weekday - 1] + " · " + data.targetsOf(day.id).size + " Übungen") {
                vm.runAction { start(day) }
            }
        }
    }
    Label("Organisieren")
    Route("Trainingspläne", "Bearbeiten und Vorlagen") { manage = true }
    Route("Übungsbibliothek") { catalogOpen = true }
    Route(gymSharedText(R.string.pg_title), gymSharedText(R.string.pg_entry)) { generatorOpen = true }
    Route("KI-Plan importieren", "Datei, Text oder Teilen") { vm.incoming.value = "" }
    if (manage)
        Sheet("Trainingspläne", { manage = false }) {
            data.plans.forEach { plan ->
                val days = data.days.filter { it.plan == plan.id }.sortedBy { it.weekday }
                val open = expandedPlan == plan.id
                Panel {
                    TrainingDisclosure(plan.name, "${days.size} Tage · " +
                        if (plan.enabled != false) "Im Wochenplan" else "Pausiert", open) {
                        expandedPlan = if (it) plan.id else null
                    }
                    if (open) {
                        Toggle("Im Wochenplan", plan.enabled != false) { on ->
                            vm.runAction { plan(data.edit(plan.copy(enabled = on))) }
                        }
                        Route("Bearbeiten") { edit = data.edit(plan) }
                        Route("Duplizieren") { edit = data.edit(plan).duplicate() }
                        Action("Plan exportieren") { sharing = plan }
                        days.forEach { day ->
                            Action(weekdays[day.weekday - 1] + " · " + day.name + " starten") {
                                vm.runAction { start(day) }
                            }
                        }
                        Confirm("Löschen", "Plan löschen? Deine Trainings bleiben erhalten.") {
                            vm.runAction { removePlan(plan) }
                        }
                    }
                }
            }
            Label("Neuer Plan")
            Heading("Vorlagen", 28)
            templates.forEach { (name, days) ->
                Route(
                    name,
                    if (name == "Individuell") "Eigener Split"
                    else days.joinToString(" · ") { it.first },
                ) {
                    edit = draft(name)
                }
            }
        }
    if (catalogOpen) Picker(data, vm, { catalogOpen = false }, openCardio = {
        catalogOpen = false
        cardioFromCatalog = true
    }, select = null)
    if (cardioFromCatalog) CardioEditor(stats, vm, close = { cardioFromCatalog = false })
    if (generatorOpen) PlanGeneratorSheet(data, vm) { generatorOpen = false }
    edit?.let { PlanEditor(it, data, vm) { edit = null } }
}

@Composable
fun Picker(
    data: Snapshot,
    vm: GymViewModel,
    close: () -> Unit,
    readOnly: Boolean = false,
    openCardio: (() -> Unit)? = null,
    select: ((Exercise) -> Unit)?,
) {
    var search by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf("Alle") }
    var selected by remember { mutableStateOf<Exercise?>(null) }
    var family by remember { mutableStateOf<String?>(null) }
    val index =
        remember(data.exercises) {
            data.exercises.associateWith {
                (it.label + " " + aliases(it.id).joinToString()).searchKey()
            }
        }
    val recent =
        remember(data.moves, data.sessions) {
            data.history.take(5).flatMap { data.movesOf(it.id) }.map { it.exercise }.toSet()
        }
    val favorites = data.options.starred
    var which by remember { mutableStateOf("Alle Übungen") }
    var transientGears by remember(data.options.gears, readOnly) { mutableStateOf(data.options.gears) }
    val selectedGears = if (readOnly) transientGears else data.options.gears
    Sheet("Übungen", close) {
        if (select == null && !readOnly && openCardio != null)
            Route(gymSharedText(R.string.cardio_catalog_entry), gymSharedText(R.string.cardio_catalog_detail), openCardio)
        Field("Übung oder Gerät suchen", search) {
            search = it
            family = null
        }
        WrappedChoices(listOf("Alle Übungen", "Favoriten", "Zuletzt"), which) { which = it }
        var filters by rememberSaveable { mutableStateOf(false) }
        TrainingDisclosure("Filter", (if (muscle == "Alle") "Alle Muskelgruppen" else muscle) +
            " · " + selectedGears.joinToString().ifEmpty { "Alle Geräte" }, filters) { filters = it }
        if (filters) WrappedChoices(listOf("Alle") + muscles, muscle) { muscle = it }
        if (!readOnly)
            Action("+ Eigene Übung") {
                selected = Exercise(search, muscles.first(), gearTypes.first())
            }
        var gear by remember { mutableStateOf(false) }
        if (filters) TextButton({ gear = !gear }) {
            Text("Ausstattung · " + selectedGears.joinToString().ifEmpty { "Alle" })
        }
        if (filters && gear)
            gearTypes.forEach { g ->
                Toggle(g, g in selectedGears) { on ->
                    if (readOnly) transientGears = if (on) transientGears + g else transientGears - g
                    else vm.runAction {
                        changeOptions { it.copy(gears = if (on) it.gears + g else it.gears - g) }
                    }
                }
            }
        val query = search.searchKey()
        val matches =
            data.exercises.filter {
                (muscle == "Alle" || it.muscle == muscle) &&
                    index.getValue(it).near(query) &&
                    (selectedGears.isEmpty() || it.gear in selectedGears) &&
                    when (which) {
                        "Favoriten" -> it.id in favorites
                        "Zuletzt" -> it.id in recent
                        else -> true
                    }
            }
        if (matches.isEmpty()) Hint("Keine passende Übung")
        val groups = matches.groupBy { it.family }
        if (family != null && groups[family] == null) LaunchedEffect(groups.keys) { family = null }
        if (family != null) {
            TextButton({ family = null }) { Text("‹  Alle Familien") }
            techniques[family]?.let { Hint(it) }
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            if (family == null)
                items(
                    groups.keys.sortedByDescending { name ->
                        groups.getValue(name).any { it.id in recent || it.id in favorites }
                    }
                ) { name ->
                    val variants = groups.getValue(name)
                    Route(name, variants.first().muscle + " · " + variants.size + " Varianten") {
                        family = name
                    }
                }
            else
                items(groups[family].orEmpty(), key = { it.id }) { ex ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f)
                                .clickable { if (select == null) selected = ex else select(ex) }
                                .heightIn(min = 48.dp).padding(vertical = 8.dp)
                        ) {
                            Heading(ex.name, 16)
                            Hint(ex.muscle + " · " + ex.gear)
                        }
                        if (!readOnly)
                            IconButton({
                                vm.runAction {
                                    changeOptions {
                                        it.copy(
                                            starred =
                                                if (ex.id in it.starred) it.starred - ex.id
                                                else it.starred + ex.id
                                        )
                                    }
                                }
                            }) {
                                Icon(
                                    Icons.Default.Star,
                                    "Favorit " + ex.name,
                                    tint = if (ex.id in favorites) Accent else Muted,
                                )
                            }
                        if (!readOnly)
                            IconButton({ selected = ex }) {
                                Icon(Icons.Default.Edit, "Notiz für " + ex.name)
                            }
                    }
                    HorizontalDivider(color = Muted.copy(alpha = .14f))
                }
        }
    }
    selected?.let { original ->
        var item by remember { mutableStateOf(original) }
        val new = data.exercises.none { it.id == item.id }
        Sheet(if (new) "Eigene Übung" else original.name, { selected = null }) {
            if (new) {
                Field("Übungsname", item.name) { item = item.copy(name = it) }
                Choices(muscles, item.muscle) { item = item.copy(muscle = it) }
                Choices(gearTypes, item.gear) { item = item.copy(gear = it) }
            }
            Label(item.muscle + " / " + item.gear)
            item.secondary()?.let { Hint("Beteiligt je nach Ausführung · " + it) }
            Hint(aliases(item.id).joinToString())
            Hint(item.loadHint)
            if (!new)
                Toggle("Als Ersatz ausschließen", item.id in data.options.hidden) { exclude ->
                    vm.runAction {
                        changeOptions {
                            it.copy(
                                hidden = if (exclude) it.hidden + item.id else it.hidden - item.id
                            )
                        }
                    }
                }
            Field("Persönliche Notiz", item.note) { item = item.copy(note = it) }
            Primary("Speichern", item.name.isNotBlank()) {
                vm.runAction({
                    selected = null
                    if (new) select?.invoke(item)
                }) {
                    dao.save(item)
                }
            }
        }
    }
}

@Composable
fun PlanEditor(
    initial: PlanDraft,
    data: Snapshot,
    vm: GymViewModel,
    importing: Boolean = false,
    added: List<Exercise> = emptyList(),
    onSaved: () -> Unit = {},
    close: () -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    var adding by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<WorkoutPlanExercise?>(null) }
    var discard by remember { mutableStateOf(false) }
    fun update(day: DayDraft) {
        draft = draft.copy(days = draft.days.map { if (it.day.id == day.day.id) day else it })
    }
    var expanded by remember { mutableStateOf(initial.days.firstOrNull()?.day?.id) }
    Sheet("Plan bearbeiten", { if (draft != initial) discard = true else close() }) {
        Field("Planname", draft.plan.name) { draft = draft.copy(plan = draft.plan.copy(name = it)) }
        draft.days.forEach { entry ->
            val day = entry.day
            val items = entry.items
            key(day.id) {
                val editing = expanded == day.id
                Route(
                    weekdays[day.weekday - 1] + " · " + day.name,
                    items.size.toString() + " Übungen",
                ) {
                    expanded = if (editing) null else day.id
                }
                if (editing)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        var details by remember { mutableStateOf(items.isEmpty()) }
                        TextButton({ details = !details }) {
                            Text(if (details) "Details schließen" else "Tag und Uhrzeit bearbeiten")
                        }
                        if (details) {
                            Field("Trainingstag", day.name) {
                                update(entry.copy(day = day.copy(name = it)))
                            }
                            WrappedChoices(weekdays, weekdays[day.weekday - 1]) {
                                update(
                                    entry.copy(day = day.copy(weekday = weekdays.indexOf(it) + 1))
                                )
                            }
                            TimeChoice(day.minute) {
                                update(entry.copy(day = day.copy(minute = it)))
                            }
                            if (day.minute != null)
                                Action("Uhrzeit entfernen") {
                                    update(entry.copy(day = day.copy(minute = null)))
                                }
                        }
                        items.forEachIndexed { index, item ->
                            key(item.id) {
                                SortItem(
                                    data.exercise(item.exercise),
                                    item,
                                    { target = item },
                                    { delta ->
                                        val sorted = items.toMutableList()
                                        sorted.add(
                                            (index + delta).coerceIn(items.indices),
                                            sorted.removeAt(index),
                                        )
                                        update(entry.copy(items = sorted))
                                    },
                                )
                            }
                        }
                        Action("+ Übung hinzufügen") { adding = day.id }
                        Action("Trainingstag kopieren") {
                            val copy =
                                day.copy(
                                    id = uid(),
                                    name = day.name + " · Kopie",
                                    weekday = day.weekday % 7 + 1,
                                )
                            val added =
                                DayDraft(copy, items.map { it.copy(id = uid(), day = copy.id) })
                            draft = draft.copy(days = draft.days + added)
                        }
                        if (draft.days.size > 1)
                            Confirm("Tag entfernen", "Diesen Trainingstag entfernen?") {
                                draft = draft.copy(days = draft.days - entry)
                            }
                    }
            }
        }
        Action("+ Trainingstag") {
            val day = WorkoutPlanDay(draft.plan.id, "Training", draft.days.size % 7 + 1)
            expanded = day.id
            draft = draft.copy(days = draft.days + DayDraft(day, emptyList()))
        }
        val valid =
            draft.plan.name.isNotBlank() &&
                draft.days.all { it.day.name.isNotBlank() && it.items.isNotEmpty() }
        if (!valid) Hint("Gib jedem Tag einen Namen und mindestens eine Übung.")
        var saving by remember { mutableStateOf(false) }
        Spacer(Modifier.weight(1f))
        Primary(if (importing) "Plan hinzufügen" else "Plan speichern", valid && !saving) {
            saving = true
            vm.runAction({
                close()
                onSaved()
            }) {
                try {
                    plan(draft, if (importing) added else emptyList(), importing)
                } finally {
                    saving = false
                }
            }
        }
    }
    if (discard)
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Heading("Änderungen verwerfen?") },
            confirmButton = { TextButton(close) { Text("Verwerfen") } },
            dismissButton = { TextButton({ discard = false }) { Text("Zurück") } },
        )
    adding?.let { id ->
        Picker(data, vm, { adding = null }, readOnly = importing) { ex ->
            val entry = draft.days.first { it.day.id == id }
            update(
                entry.copy(items = entry.items + WorkoutPlanExercise(id, ex.id, entry.items.size))
            )
            adding = null
        }
    }
    target?.let { item ->
        TargetEditor(data.exercise(item.exercise), item.goal, { target = null }) { value ->
            val entry = draft.days.first { it.day.id == item.day }
            update(
                entry.copy(
                    items =
                        entry.items.mapNotNull {
                            if (it != item) it else value?.let { g -> item.copy(goal = g) }
                        }
                )
            )
            target = null
        }
    }
}

@Composable
fun SortItem(ex: Exercise, item: WorkoutPlanExercise, edit: () -> Unit, move: (Int) -> Unit) {
    var offset by remember { mutableFloatStateOf(0f) }
    val height = with(LocalDensity.current) { 82.dp.toPx() }
    val reorder by rememberUpdatedState(move)
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 72.dp)
            .offset { IntOffset(0, offset.roundToInt()) }
            .background(
                if (offset == 0f) MaterialTheme.colorScheme.surface else Accent.copy(alpha = .22f)
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp)
                .semantics {
                    customActions =
                        listOf(
                            CustomAccessibilityAction("Nach oben") {
                                move(-1)
                                true
                            },
                            CustomAccessibilityAction("Nach unten") {
                                move(1)
                                true
                            },
                        )
                }
                .pointerInput(item.id) {
                    detectDragGesturesAfterLongPress(
                        onDragEnd = {
                            reorder((offset / height).roundToInt())
                            offset = 0f
                        },
                        onDragCancel = { offset = 0f },
                    ) { change, distance ->
                        change.consume()
                        offset += distance.y
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Menu, "Sortieren")
        }
        Column(Modifier.weight(1f).clickable(onClick = edit)) {
            Text(ex.label, fontWeight = FontWeight.Bold)
            with(item.goal) { Hint("$count × $low–$high · ${seconds}s · +${step.fmt()} kg") }
        }
        IconButton(edit) { Icon(Icons.Default.Edit, "Ziel bearbeiten") }
    }
}

fun String.decimal() = replace(',', '.').toDoubleOrNull()

fun Double.input() =
    if (this == 0.0) ""
    else java.math.BigDecimal.valueOf(this).stripTrailingZeros().toPlainString().replace('.', ',')

@Composable
fun TargetEditor(ex: Exercise, initial: Target, close: () -> Unit, save: (Target?) -> Unit) {
    Sheet("Übungsziele", close) {
        Title(ex.name)
        Hint(ex.gear)
        var values by remember {
            mutableStateOf(
                with(initial) { listOf("$count", "$low", "$high", "$seconds", step.input()) }
            )
        }
        listOf("Sätze", "Wdh. von", "Wdh. bis", "Pause in Sekunden", "Schritt in kg")
            .forEachIndexed { index, name ->
                Field(name, values[index], number = true) {
                    values = values.toMutableList().apply { set(index, it) }
                }
            }
        val ints = values.map { it.toIntOrNull() ?: -1 }
        val goal = Target(ints[0], ints[1], ints[2], ints[3], values[4].decimal() ?: 0.0)
        if (!goal.valid()) Hint("1–30 Sätze, 1–200 Wdh., 0–1800 s, 0,01–100 kg")
        Spacer(Modifier.weight(1f))
        Primary("Übernehmen", goal.valid()) { save(goal) }
        Confirm("Übung entfernen", "Übung aus dem Plan entfernen?") { save(null) }
    }
}
