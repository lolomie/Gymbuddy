package de.gymos

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.room.withTransaction

// Only change the chosen future set counts. Never rewrite a session or change a load.
internal fun Snapshot.reductions(): List<WorkoutPlanExercise> {
    val focus = phase?.focus
    return activeDays
        .sortedBy { it.weekday }
        .mapNotNull { day ->
            targetsOf(day.id).lastOrNull { it.exercise != focus && it.goal.count >= 3 }
        }
}

internal fun WorkoutPlanExercise.reduced() = copy(goal = goal.copy(count = goal.count - 1))

internal suspend fun Store.adjustPlan(
    shown: Snapshot,
    selection: List<WorkoutPlanExercise>,
    undo: Boolean,
) =
    db.withTransaction {
        val current = dao.read()
        require(
            current.live == null &&
                current.phase == shown.phase &&
                current.profile?.budget == shown.profile?.budget
        )
        require(
            current.activeDays.toSet() == shown.activeDays.toSet() &&
                current.targets.toSet() == shown.targets.toSet()
        )
        require(selection.isNotEmpty() && selection.distinctBy { it.id }.size == selection.size)
        if (undo) require(selection == current.options.previousTargets)
        else require(current.options.previousTargets.isEmpty())
        selection.forEach { item ->
            require(item.goal.valid() && item.goal.count >= 3)
            if (undo) require(item.reduced() in current.targets)
            else require(item in current.reductions())
            dao.save(if (undo) item else item.reduced())
        }
        changeOptions { it.copy(previousTargets = if (undo) emptyList() else selection) }
    }

@Composable
internal fun PlanReview(d: Snapshot, vm: GymViewModel, close: () -> Unit) {
    val before = d.options.previousTargets
    val choices = d.reductions()
    var selected by remember(choices) { mutableStateOf(emptySet<String>()) }
    Sheet("Plan anpassen", close) {
        Title("Mehr Zeit gewinnen")
        Hint(
            "Je Trainingstag kann ein Satz der letzten passenden Nebenübung entfallen. Die Fokusübung und die Pausen bleiben erhalten. Weniger Sätze bedeuten weniger Trainingsumfang."
        )
        if (d.live != null) {
            Hint("Beende zuerst dein Training.")
            return@Sheet
        }
        if (before.isNotEmpty()) {
            val valid =
                before.all { it.goal.valid() && it.goal.count >= 3 && it.reduced() in d.targets }
            if (valid) {
                before.forEach {
                    Text(
                        d.exercise(it.exercise).name +
                            " · ${it.goal.count-1} → ${it.goal.count} Sätze"
                    )
                }
                Primary("Letzte Anpassung zurücknehmen") {
                    vm.runAction(close) { adjustPlan(d, before, true) }
                }
            } else
                Hint(
                    "Der Plan wurde inzwischen geändert. Eine sichere Rücknahme ist nicht möglich."
                )
            Confirm("Rücknahme verwerfen", "Bisherige Änderung behalten und Rücknahme löschen?") {
                vm.runAction {
                    changeOptions {
                        if (it.previousTargets == before) it.copy(previousTargets = emptyList())
                        else it
                    }
                }
            }
            return@Sheet
        }
        if (choices.isEmpty()) {
            Hint("Kein aktiver Trainingstag mit geeigneter Nebenübung und mindestens drei Sätzen.")
            return@Sheet
        }
        val total = d.activeDays.sumOf { day -> d.targetsOf(day.id).sumOf { it.goal.minutes() } }
        val chosen = choices.filter { it.id in selected }
        val saved = chosen.sumOf { it.goal.minutes() - it.reduced().goal.minutes() }
        Heading("Ca. $total → ${total-saved} Min. pro Woche")
        d.profile?.budget?.takeIf { it > 0 }?.let { Hint("Dein Zeitbudget · $it Min.") }
        choices.forEach { item ->
            val day = d.days.first { it.id == item.day }
            Label(weekdays[day.weekday - 1] + " · " + day.name)
            Toggle(
                d.exercise(item.exercise).label +
                    " · ${item.goal.count} → ${item.goal.count-1} Sätze",
                item.id in selected,
            ) { enabled ->
                selected = if (enabled) selected + item.id else selected - item.id
            }
        }
        Primary("Für künftige Einheiten übernehmen", chosen.isNotEmpty()) {
            vm.runAction(close) { adjustPlan(d, chosen, false) }
        }
    }
}
