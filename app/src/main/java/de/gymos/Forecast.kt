package de.gymos

import java.time.*
import kotlin.math.*

object LimitsV1 {
    const val weeks = 4
    const val minimumDays = 3
    const val maximumGap = 21
    const val jump = 2
    const val spreadGrams = 300
    const val relative = .01
}

data class RangeEstimate(val last: Double, val next: Double)

private fun List<Double>.changes() = zipWithNext { a, b -> b - a }

private fun List<Double>.mixed() = any { it > 0 } && any { it < 0 }

private fun representativeForecast(series: List<Attempt>, p: SessionProjection): RangeEstimate {
    val changes = series.takeLast(4).map { it.reps.sum().toDouble() }.changes()
    return RangeEstimate(p.last.toDouble(), (p.last + changes.sorted()[1].coerceIn(-1.0, 1.0)).coerceIn(p.low.toDouble(), p.high.toDouble()))
}
fun strengthForecast(series: List<Attempt>, zone: ZoneId): RangeEstimate? =
    sessionProjection(series, zone)?.let { representativeForecast(series, it) }
internal fun projectionWindow(series: List<Attempt>, latest: WorkoutSession, zone: ZoneId): List<Attempt> =
    series.filter { it.session.id == latest.id || it.session.start.date(zone) < latest.start.date(zone) }.takeLast(4)

internal fun Analysis.assessStrengthProjection(exercise: String, latest: WorkoutSession, series: List<Attempt>): ProjectionAssessment {
    val ex = data.exercises.singleOrNull { it.id == exercise } ?: return ProjectionAssessment(null, "Die Übungsdaten fehlen.")
    val block = sessionProjectionBlock(latest, data.options.checkins[latest.id] == "Wenig Energie", ex.gear)
    if (block != null) return ProjectionAssessment(null, block.reason, block)
    val rows = projectionWindow(series, latest, zone)
    if (rows.lastOrNull()?.session?.id != latest.id)
        return ProjectionAssessment(null, "Für die zuletzt erfasste Einheit fehlen vergleichbare reguläre Sätze.")
    return assessSessionProjection(rows, zone)
}
internal fun SessionProjection.representativePoint(series: List<Attempt>) = representativeForecast(series, this).next

data class WeekMean(val monday: LocalDate, val grams: Double, val days: Int)

fun Snapshot.means(before: LocalDate) =
    weights
        .filter { it.day.calendar() < before.monday() }
        .groupBy { it.day.calendar().monday() }
        .toSortedMap()
        .map { (date, items) -> WeekMean(date, items.map { it.grams }.average(), items.size) }

fun weightForecast(values: List<WeekMean>, monday: LocalDate, phase: Phase?): RangeEstimate? {
    val weeks = values.filter { it.monday < monday }.takeLast(LimitsV1.weeks)
    if (
        weeks.size != 4 ||
            phase == null ||
            phase.status != ACTIVE ||
            phase.since > weeks.first().monday.toEpochDay()
    )
        return null
    if (
        weeks.withIndex().any { (i, w) ->
            w.monday != monday.minusWeeks(4L - i) || w.days < LimitsV1.minimumDays
        }
    )
        return null
    val means = weeks.map { it.grams }
    if (phase.targetGrams != null && means.last() <= phase.targetGrams) return null
    val changes = means.changes()
    if (
        changes.mixed() ||
            changes.max() - changes.min() > LimitsV1.spreadGrams + 1e-8 ||
            changes.withIndex().any { (i, d) -> abs(d) > means[i] * LimitsV1.relative + 1e-8 }
    )
        return null
    return RangeEstimate(means.last(), means.last() + changes.sorted()[1])
}

data class TimeSlot(
    val day: WorkoutPlanDay,
    val items: List<WorkoutPlanExercise>,
    val samples: List<WorkoutSession>,
) {
    val minutes
        get() = samples.map { (it.end!! - it.start) / 60000 }

    val estimate
        get() = items.sumOf { it.goal.minutes() }

    fun short(focus: String?,budget:Int=25): List<WorkoutPlanExercise> {
        val sorted = items.sortedByDescending { it.exercise == focus }
        val chosen = mutableListOf<WorkoutPlanExercise>()
        var time = 0
        for (item in sorted) {
            if (time + item.goal.minutes() <= budget) {
                chosen.add(item)
                time += item.goal.minutes()
            }
        }
        return chosen.takeIf { it.size < items.size }.orEmpty()
    }
}

fun Analysis.timeSlots() =
    data.activeDays
        .sortedBy { it.weekday }
        .map { day ->
            val items = data.targetsOf(day.id)
            val durations =
                history
                    .filter {
                        it.day == day.id &&
                            it.end!! - it.start >= 60000 &&
                            it.end.date(zone) <= today
                    }
                    .filter { session ->
                        val moves = data.movesOf(session.id)
                        moves.size == items.size &&
                            moves.zip(items).all { (move, target) ->
                                move.exercise == target.exercise &&
                                    move.goal == target.goal &&
                                    !move.skipped &&
                                    data.setsOf(move.id).count { it.working && it.kind == WORK } ==
                                        target.goal.count
                            }
                    }
                    .take(2)
            TimeSlot(day, items, durations)
        }

fun List<TimeSlot>.weekMinutes(): Long? =
    if (isNotEmpty() && all { it.minutes.isNotEmpty() }) sumOf { it.minutes.first() } else null

fun List<TimeSlot>.availableCount(days: List<Int>): Int? =
    if (days.isEmpty()) null else count { it.day.weekday in days }
