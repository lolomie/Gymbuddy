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
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

@Composable
fun Plans(stats: Analysis, vm: GymViewModel) {
    val data = stats.data
    var edit by remember { mutableStateOf<PlanDraft?>(null) }
    var catalogOpen by remember { mutableStateOf(false) }
    Title("Training")
    if (data.plans.isEmpty()) {
        Image(
            androidx.compose.ui.res.painterResource(R.drawable.training),
            null,
            modifier = Modifier.fillMaxWidth().aspectRatio(3f).clip(coachShape),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
    }
    stats.next?.second?.let { day ->
        Panel {
            Label(weekdays[day.weekday - 1] + " · Nächster Termin")
            Heading(day.name, 26)
            data.targetsOf(day.id).forEach { item ->
                Text(
                    data.exercise(item.exercise).name +
                        " · " +
                        item.goal.run { "$count × $low–$high" }
                )
            }
            Primary("Training starten") { vm.runAction { start(day) } }
            ShortVersion(TimeSlot(day, data.targetsOf(day.id), emptyList()), stats, vm, {})
        }
    }
    Primary("Freies Training starten", play = true) { vm.runAction { start() } }
    data.plans.forEach { plan ->
        Panel {
            Heading(plan.name)
            data.days
                .filter { it.plan == plan.id }
                .sortedBy { it.weekday }
                .forEach { day ->
                    Action(weekdays[day.weekday - 1] + " · " + day.name + " starten") {
                        vm.runAction { start(day) }
                    }
                }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton({ edit = data.edit(plan) }) { Text("Bearbeiten") }
                TextButton({ edit = data.edit(plan).duplicate() }) { Text("Duplizieren") }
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
            if (name == "Individuell") "Eigener Split" else days.joinToString(" · ") { it.first },
        ) {
            edit = draft(name)
        }
    }
    Action("Übungsbibliothek · ${data.exercises.size}") { catalogOpen = true }
    if (catalogOpen) Picker(data, vm, { catalogOpen = false }, null)
    edit?.let { PlanEditor(it, data, vm) { edit = null } }
}

@Composable
fun Picker(data: Snapshot, vm: GymViewModel, close: () -> Unit, select: ((Exercise) -> Unit)?) {
    var search by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf("Alle") }
    var selected by remember { mutableStateOf<Exercise?>(null) }
    Sheet("Übungen", close) {
        Title("Bibliothek")
        Field("Übung oder Gerät suchen", search) { search = it }
        Choices(listOf("Alle") + muscles, muscle) { muscle = it }
        Action("+ Eigene Übung") { selected = Exercise(search, muscles.first(), gearTypes.first()) }
        val matches =
            data.exercises.filter {
                (muscle == "Alle" || it.muscle == muscle) && it.label.contains(search, true)
            }
        if (matches.isEmpty()) Hint("Keine passende Übung")
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            items(matches.sortedBy { it.name }, key = { it.id }) { ex ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f)
                            .clickable { if (select == null) selected = ex else select(ex) }
                            .padding(vertical = 8.dp)
                    ) {
                        Heading(ex.name, 16)
                        Hint(ex.muscle + " · " + ex.gear)
                    }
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
            Hint(item.loadHint)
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
fun PlanEditor(initial: PlanDraft, data: Snapshot, vm: GymViewModel, close: () -> Unit) {
    var draft by remember { mutableStateOf(initial) }
    var adding by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<WorkoutPlanExercise?>(null) }
    var discard by remember { mutableStateOf(false) }
    fun update(day: DayDraft) {
        draft = draft.copy(days = draft.days.map { if (it.day.id == day.day.id) day else it })
    }
    Sheet("Trainingsplan", { if (draft != initial) discard = true else close() }) {
        Label("Planeditor · " + draft.days.size + " Tage")
        Field("Planname", draft.plan.name) { draft = draft.copy(plan = draft.plan.copy(name = it)) }
        draft.days.forEach { entry ->
            val day = entry.day
            val items = entry.items
            key(day.id) {
                Panel {
                    Field("Trainingstag", day.name) {
                        update(entry.copy(day = day.copy(name = it)))
                    }
                    Choices(weekdays, weekdays[day.weekday - 1]) {
                        update(entry.copy(day = day.copy(weekday = weekdays.indexOf(it) + 1)))
                    }
                    if (items.size > 1) Hint("Griff halten und ziehen zum Sortieren")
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
                        val added = DayDraft(copy, items.map { it.copy(id = uid(), day = copy.id) })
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
            draft = draft.copy(days = draft.days + DayDraft(day, emptyList()))
        }
        val valid =
            draft.plan.name.isNotBlank() &&
                draft.days.all { it.day.name.isNotBlank() && it.items.isNotEmpty() }
        if (!valid) Hint("Gib jedem Tag einen Namen und mindestens eine Übung.")
        Primary("Plan speichern", valid) { vm.runAction(close) { plan(draft) } }
    }
    if (discard)
        AlertDialog(
            onDismissRequest = { discard = false },
            title = { Heading("Änderungen verwerfen?") },
            confirmButton = { TextButton(close) { Text("Verwerfen") } },
            dismissButton = { TextButton({ discard = false }) { Text("Zurück") } },
        )
    adding?.let { id ->
        Picker(data, vm, { adding = null }) { ex ->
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
    Sheet(ex.name, close) {
        Label("Satzziel · " + ex.gear)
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
        Primary("Übernehmen", goal.valid()) { save(goal) }
        Confirm("Übung entfernen", "Übung aus dem Plan entfernen?") { save(null) }
    }
}
