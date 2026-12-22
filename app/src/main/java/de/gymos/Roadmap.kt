package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*

@Composable
fun Roadmap(a: Analysis, vm: GymViewModel, close: () -> Unit) {
    val d = a.data
    val o = d.options
    var vision by remember { mutableStateOf(o.vision) }
    var goals by remember { mutableStateOf(false) }
    Sheet("Zielpfad", close) {
        Title("Deine Vision.")
        Field("Was möchtest du erreichen?", vision) { vision = it.take(240) }
        Label("Aktuelle Etappe")
        val phase = d.phase
        Heading(
            if (o.fitness && phase != null) "Kraft & Fitness"
            else phase?.mode ?: "Kein aktives Ziel",
            24,
        )
        phase?.let { p ->
            Hint(
                "Rückblick am " +
                    (o.reviewDay?.takeIf { it >= p.since }?.calendar()
                            ?: p.since.calendar().plusWeeks(4))
                        .short()
            )
            p.focus?.let { id ->
                val name = d.exercise(id).name
                Heading(name)
                a.focusTip(id)?.let { t -> p.milestone(t.last, name)?.let { Text(it) } }
            }
        }
        Route("Profil & Ziele", "Etappe bearbeiten oder pausieren") { goals = true }
        Label("Nächster Schritt")
        Text(
            a.next?.let { it.second.name + " am " + it.first.short() }
                ?: "Wähle eine vertraute Übung für dein nächstes Training."
        )
        if (o.checkins.isNotEmpty()) {
            Label("Letzte Check-ins")
            a.history
                .mapNotNull { s ->
                    o.checkins[s.id]?.let {
                        s.start.date(a.zone).short() + " · " + s.name + " · " + it
                    }
                }
                .take(5)
                .forEach { Hint(it) }
        }
        Primary("Vision speichern") {
            vm.runAction(close) {
                changeOptions {
                    it.copy(vision = vision.trim(), reviewDay = a.today.plusWeeks(4).toEpochDay())
                }
            }
        }
    }
    if (goals) Goals(d, vm) { goals = false }
}

@Composable
fun NextWeek(a: Analysis, vm: GymViewModel) {
    var open by remember { mutableStateOf(false) }
    val tips = remember(a) { a.proposals() }
    val d = a.data
    val undo = d.options.undoKeys
    Route(
        "Nächste Woche",
        if (tips.isEmpty()) "Dein nächster Schritt" else "${tips.size} Vorschläge",
    ) {
        open = true
    }
    if (open)
        Sheet("Nächste Woche", { open = false }) {
            Title("Dein Plan.")
            WeekStrip(a)
            val keys = tips.map { it.key }.toSet()
            var selected by remember(keys) { mutableStateOf(keys) }
            if (
                undo.isNotEmpty() &&
                    d.decisions.filter { it.key in undo }.all { it.resultSession == null }
            ) {
                Action("Letzte Auswahl rückgängig machen") { vm.runAction { undoWeek(undo) } }
            }
            if (tips.isEmpty())
                Hint(
                    if (a.week.toEpochDay() in d.options.restWeeks) "Lass die Erholungswoche frei."
                    else
                        "Keine offene Steigerung. Halte beim nächsten geplanten Training die Reserve für jeden Arbeitssatz fest."
                )
            else {
                tips.forEach { t ->
                    Panel {
                        Toggle(d.exercise(t.exercise).label, t.key in selected) {
                            selected = if (it) selected + t.key else selected - t.key
                        }
                        Label("Bisher · " + t.last.session.start.date(a.zone).short())
                        Text(t.last.load!!.fmt() + " kg × " + t.last.reps.joinToString(" / "))
                        Label("Vorschlag")
                        Heading(t.kg!!.fmt() + " kg × " + t.reps.joinToString(" / "))
                        Hint(stringResource(t.reason.message))
                    }
                }
                Hint("Für die nächste passende Einheit. Dein Plan bleibt unverändert.")
                Primary("Auswahl übernehmen", selected.isNotEmpty()) {
                    vm.runAction { applyWeek(selected, false) }
                }
                Action("Alle ablehnen") { vm.runAction { applyWeek(keys, true) } }
            }
        }
}
