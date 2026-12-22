package de.gymos

import androidx.room.withTransaction
import java.math.BigDecimal
import java.time.*

const val ACTIVE = "Aktiv"
const val PAUSED = "Pausiert"
const val DONE = "Abgeschlossen"
const val ARCHIVED = "Archiviert"
const val BUILD = "Muskelaufbau"
const val LOSE = "Abnehmen"
val Snapshot.phase
    get() = phases.singleOrNull { it.status == ACTIVE }
val Snapshot.profile
    get() = profiles.singleOrNull()

fun Snapshot.goalAt(day: LocalDate) =
    weeks.filter { it.fromDay <= day.toEpochDay() }.maxByOrNull { it.fromDay }?.amount

fun Snapshot.weeklyOn(day: LocalDate) = goalAt(day) ?: weekly

fun WorkoutPlanDay.slot(start: Long) =
    Schedule(dayId = id, name = name, weekday = weekday, since = start)

fun Long.calendar(): LocalDate = LocalDate.ofEpochDay(this)

fun grams(raw: String): Int? {
    if (!Regex("[0-9]{1,7}([.,][0-9]{1,3})?").matches(raw.trim())) return null
    return runCatching {
            BigDecimal(raw.trim().replace(',', '.')).movePointRight(3).intValueExact()
        }
        .getOrNull()
        ?.takeIf { it > 0 }
}

fun Int.kgText() =
    BigDecimal.valueOf(toLong(), 3).stripTrailingZeros().toPlainString().replace('.', ',')

fun Snapshot.weightCsv() =
    "Datum;kg\n" +
        weights
            .sortedBy { it.day }
            .joinToString("\n") { "${it.day.calendar()};${it.grams.kgText()}" }

fun Snapshot.checkWeight(day: Long, value: Int, today: LocalDate): Boolean {
    require(day in 0..today.toEpochDay() && value > 0)
    val previous =
        weights.filter { it.day <= day }.maxByOrNull { it.day }
            ?: weights.minByOrNull { it.day }
            ?: return false
    return previous.day == day ||
        kotlin.math.abs(previous.grams.toDouble() - value) > previous.grams * .05
}

suspend fun Store.measure(day: Long, value: Int, old: Weighing?) =
    db.withTransaction {
        val state = dao.read()
        state.checkWeight(day, value, LocalDate.now(clock))
        require(state.weights.find { it.day == day } == old)
        dao.save(Weighing(day, value))
    }

suspend fun Store.closeDays(plan: String) {
    val ids = dao.days().filter { it.plan == plan }.map { it.id }
    val now = LocalDate.now(clock).toEpochDay()
    dao.schedule()
        .filter { it.dayId in ids && it.until == null }
        .forEach { dao.save(it.copy(until = now)) }
}

suspend fun Store.removePlan(plan: WorkoutPlan) =
    db.withTransaction {
        closeDays(plan.id)
        dao.delete(plan)
    }

suspend fun Store.weekly(value: Int, immediate: Boolean) =
    db.withTransaction {
        require(value in 1..14)
        val now = LocalDate.now(clock)
        val effective = if (immediate) now else now.monday().plusWeeks(1)
        dao.clearFuture(effective.toEpochDay())
        dao.save(WeekGoal(effective.toEpochDay(), value))
    }

suspend fun Store.setPhase(new: Phase) =
    db.withTransaction {
        dao.phases()
            .filter { it.status == ACTIVE || it.status == PAUSED }
            .forEach { dao.save(it.copy(status = ARCHIVED)) }
        dao.save(new)
    }

fun Profile.availableDays() = (1..7).filter { available and (1 shl it) != 0 }

fun Profile.proposal(amount: Int, split: String? = null): PlanDraft? {
    val selected = availableDays().take(amount)
    if (selected.isEmpty()) return null
    val base =
        draft(
            split
                ?: when (selected.size) {
                    1 -> "Ganzkörper"
                    2,
                    4 -> "Upper/Lower"
                    else -> "Push/Pull/Legs"
                }
        )
    return base.copy(
        days =
            selected.mapIndexed { i, d ->
                val item = base.days[i % base.days.size]
                val day = item.day.copy(id = uid(), weekday = d)
                DayDraft(day, item.items.map { it.copy(id = uid(), day = day.id) })
            }
    )
}

fun Target.minutes() = (count * 60 + (count - 1) * seconds + 120 + 59) / 60

fun DayDraft.minutes() = items.sumOf { it.goal.minutes() }

fun Phase.gaps(sets: List<WorkoutSet>): List<Int> {
    val actual = sets.filter { it.confirmed && it.kind == WORK }
    return List(count) { i ->
        (reps - (actual.getOrNull(i)?.takeIf { it.kg == goalKg }?.reps ?: 0)).coerceAtLeast(0)
    }
}
