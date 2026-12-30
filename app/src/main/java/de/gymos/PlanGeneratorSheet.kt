package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.format.TextStyle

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
    var error by remember { mutableStateOf<GeneratedPlan.Unavailable?>(null) }
    val s = gymSharedStrings()
    val locale = gymSharedPresentationLocale()
    fun shortDay(n: Int) = if (locale.language == "en") DayOfWeek.of(n).getDisplayName(TextStyle.SHORT, locale) else weekdays[n-1]
    fun goalLabel(value: GeneratedGoal) = s.text(when(value) { GeneratedGoal.MUSCLE -> R.string.pg_muscle; GeneratedGoal.STRENGTH -> R.string.pg_strength; GeneratedGoal.GENERAL -> R.string.pg_general })
    fun experienceLabel(value: GeneratedExperience) = s.text(when(value) { GeneratedExperience.BEGINNER -> R.string.pg_beginner; GeneratedExperience.INTERMEDIATE -> R.string.pg_intermediate; GeneratedExperience.ADVANCED -> R.string.pg_advanced })
    fun gearLabel(value: GeneratedGear) = s.text(when(value) { GeneratedGear.BARBELL -> R.string.pg_barbell; GeneratedGear.DUMBBELL -> R.string.pg_dumbbell; GeneratedGear.MACHINE -> R.string.pg_machine; GeneratedGear.CABLE -> R.string.pg_cable; GeneratedGear.BODYWEIGHT -> R.string.pg_bodyweight; GeneratedGear.ASSISTED -> R.string.pg_assisted })
    fun roleLabel(value: PlanRole) = s.text(when(value) { PlanRole.KNEE -> R.string.pg_role_knee; PlanRole.HIP -> R.string.pg_role_hip; PlanRole.PUSH -> R.string.pg_role_push; PlanRole.PULL -> R.string.pg_role_pull; PlanRole.SHOULDER -> R.string.pg_role_shoulder; PlanRole.CORE -> R.string.pg_role_core; PlanRole.CALF -> R.string.pg_role_calf })
    fun errorLabel(value: GeneratedPlan.Unavailable) = when(value.code) {
        GeneratedPlanError.DAYS -> s.text(R.string.pg_error_days)
        GeneratedPlanError.MINUTES -> s.text(R.string.pg_error_minutes)
        GeneratedPlanError.GEAR -> s.text(R.string.pg_error_gear)
        GeneratedPlanError.REST -> s.text(R.string.pg_error_rest)
        GeneratedPlanError.MISSING_ROLE -> value.missingRole?.let { s.text(R.string.pg_error_role, roleLabel(it)) } ?: s.text(R.string.pg_error_invalid)
        GeneratedPlanError.TIME -> s.text(R.string.pg_error_time)
        GeneratedPlanError.INVALID -> s.text(R.string.pg_error_invalid)
    }
    editor?.let { draft -> PlanEditor(draft, data, vm, importing = true, onSaved = close) { editor = null } }
    if (editor != null) return
    Sheet(s.text(R.string.pg_title), {
        if (preview != null) preview = null
        else if (step > 0) { step--; error = null }
        else close()
    }) {
        val current = preview
        if (current != null) {
            Label(s.text(R.string.pg_preview))
            Heading(current.file.name, 24)
            Hint(s.text(R.string.pg_inactive))
            current.file.days.forEachIndexed { index, day ->
                Heading(s.text(R.string.pg_day,shortDay(day.weekday),day.name), 18)
                Hint(s.plural(R.plurals.pg_exercise_time,day.exercises.size,day.exercises.size,current.estimatedMinutes[index]))
                day.exercises.forEach { move ->
                    Text(s.text(R.string.pg_move,move.name ?: move.id.orEmpty(),move.goal.count,move.goal.low,move.goal.high), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Hint(if (locale.language == "en") s.text(R.string.pg_note) else current.note)
            if (locale.language == "en") Hint(s.text(R.string.pg_data_names))
            Primary(s.text(R.string.pg_edit_accept)) { editor = current.draft }
            TextButton({ preview = null }) { Text(s.text(R.string.pg_change)) }
        } else {
            Label(s.text(R.string.pg_step,step+1))
            when (step) {
                0 -> {
                    Heading(s.text(R.string.pg_goal), 24)
                    WrappedValueChoices(GeneratedGoal.entries, goal, ::goalLabel) { goal=it }
                    Label(s.text(R.string.pg_experience))
                    WrappedValueChoices(GeneratedExperience.entries, experience, ::experienceLabel) { experience=it }
                    Primary(s.text(R.string.pg_next)) { step = 1 }
                }
                1 -> {
                    Heading(s.text(R.string.pg_when), 24)
                    Hint(s.text(R.string.pg_days_hint))
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (1..7).forEach { n ->
                            FilterChip(selected = n in days, onClick = { days = if (n in days) days - n else if (days.size < 4) days + n else days },
                                label = { Text(DayOfWeek.of(n).getDisplayName(TextStyle.FULL, locale)) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    Label(s.text(R.string.pg_time))
                    val availableMinutes = listOf(15, 20, 30, 45, 60, 75, 90, 120)
                    WrappedValueChoices(availableMinutes, minutes, { s.text(R.string.pg_minutes_short,it) }) { minutes=it }
                    Primary(s.text(R.string.pg_next), days.isNotEmpty()) { step = 2 }
                }
                else -> {
                    Heading(s.text(R.string.pg_gear), 24)
                    Hint(s.text(R.string.pg_gear_hint))
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GeneratedGear.entries.forEach { g ->
                            FilterChip(selected = g in gear, onClick = { gear = if (g in gear) gear - g else gear + g },
                                label = { Text(gearLabel(g)) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                    if (GeneratedGear.BODYWEIGHT in gear) Toggle(s.text(R.string.pg_pullup), pullupBar) { pullupBar = it }
                    error?.let { Hint(errorLabel(it)) }
                    Primary(s.text(R.string.pg_generate), gear.isNotEmpty()) {
                        when (val result = generatePlan(PlanPreferences(goal, experience, days, minutes, gear, pullupBar), data.exercises)) {
                            is GeneratedPlan.Ready -> { preview = result; error = null }
                            is GeneratedPlan.Unavailable -> error = result
                        }
                    }
                    Hint(s.text(R.string.pg_local))
                }
            }
        }
    }
}
