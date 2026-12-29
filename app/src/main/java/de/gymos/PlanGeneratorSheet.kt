package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanGeneratorSheet(data: Snapshot, vm: GymViewModel, close: () -> Unit) {
    var goal by remember { mutableStateOf(GeneratedGoal.MUSCLE) }
    var experience by remember { mutableStateOf(GeneratedExperience.BEGINNER) }
    var days by remember { mutableStateOf(setOf(1, 3, 5)) }
    var minutes by remember { mutableIntStateOf(45) }
    var gear by remember { mutableStateOf(emptySet<GeneratedGear>()) }
    var pullupBar by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<GeneratedPlan.Ready?>(null) }
    var editor by remember { mutableStateOf<PlanDraft?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val goals = listOf("Muskelaufbau", "Kraft", "Allgemeine Fitness")
    val levels = listOf("Einstieg", "Erfahren", "Fortgeschritten")
    editor?.let { draft ->
        PlanEditor(draft, data, vm, importing = true, onSaved = close) { editor = null }
    }
    if (editor != null) return
    Sheet("Trainingsplan erstellen", {
        if (preview != null) preview = null
        else if (step > 0) { step--; error = null }
        else close()
    }) {
        val current = preview
        if (current != null) {
            Label("Vorschau · lokal erstellt")
            Heading(current.file.name, 24)
            Hint("Neuer Plan · zunächst inaktiv. Deine bisherigen Pläne bleiben unverändert.")
            current.file.days.forEachIndexed { index, day ->
                Heading(weekdays[day.weekday - 1] + " · " + day.name, 18)
                Hint("${day.exercises.size} Übungen · geschätzt ${current.estimatedMinutes[index]} Minuten")
                day.exercises.forEach { move ->
                    Text("${move.name} · ${move.goal.count} × ${move.goal.low}–${move.goal.high}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Hint(current.note)
            Primary("Plan bearbeiten und übernehmen") { editor = current.draft }
            TextButton({ preview = null }) { Text("Auswahl ändern") }
        } else {
            Label("Schritt ${step + 1} von 3")
            when (step) {
                0 -> {
                    Heading("Was ist dein Ziel?", 24)
                    WrappedChoices(goals, goals[goal.ordinal]) { goal = GeneratedGoal.entries[goals.indexOf(it)] }
                    Label("Deine Erfahrung")
                    WrappedChoices(levels, levels[experience.ordinal]) { experience = GeneratedExperience.entries[levels.indexOf(it)] }
                    Primary("Weiter") { step = 1 }
                }
                1 -> {
                    Heading("Wann und wie lange?", 24)
                    Hint("Wähle ein bis vier Trainingstage. Bei Ganzkörpertraining einen Erholungstag zwischen den Einheiten lassen.")
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val full = listOf("Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag", "Sonntag")
                        full.forEachIndexed { i, label ->
                            val n = i + 1
                            FilterChip(selected = n in days, onClick = { days = if (n in days) days - n else if (days.size < 4) days + n else days },
                                label = { Text(label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Label("Zeit je Training")
                    val availableMinutes = listOf(15, 20, 30, 45, 60, 75, 90, 120)
                    WrappedChoices(availableMinutes.map { "$it Min." }, "$minutes Min.") { selected ->
                        minutes = selected.substringBefore(" ").toInt()
                    }
                    Primary("Weiter", days.isNotEmpty()) { step = 2 }
                }
                else -> {
                    Heading("Welche Geräte hast du?", 24)
                    Hint("Wähle nur Ausrüstung, die du tatsächlich verwenden kannst.")
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GeneratedGear.entries.forEach { g ->
                            FilterChip(selected = g in gear, onClick = { gear = if (g in gear) gear - g else gear + g },
                                label = { Text(g.wire) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    if (GeneratedGear.BODYWEIGHT in gear) Toggle("Klimmzugstange verfügbar", pullupBar) { pullupBar = it }
                    error?.let { Hint(it) }
                    Primary("Planvorschlag erstellen", gear.isNotEmpty()) {
                        when (val result = generatePlan(PlanPreferences(goal, experience, days, minutes, gear, pullupBar), data.exercises)) {
                            is GeneratedPlan.Ready -> { preview = result; error = null }
                            is GeneratedPlan.Unavailable -> error = result.reason
                        }
                    }
                    Hint("Kein KI-Modell und kein Internet nötig. Der Plan wird aus geprüften Übungen erstellt.")
                }
            }
        }
    }
}
