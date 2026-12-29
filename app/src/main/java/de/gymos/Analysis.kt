package de.gymos

import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

fun Long.date(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(this).atZone(zone).toLocalDate()

fun LocalDate.monday(): LocalDate = minusDays(dayOfWeek.value - 1L)

fun LocalDate.short(): String = format(DateTimeFormatter.ofPattern("dd.MM.yy"))

fun Double.fmt() = String.format(Locale.GERMANY, "%,.2f", this).trimEnd('0').trimEnd(',')

fun WorkoutSet.valid() =
    kg in 0.01..3000.0 && reps in 1..500 && (rir == null || rir in 0..10) && kind in kinds

fun WorkoutSet.epley(): Double? =
    when (reps) {
        1 -> kg
        in 2..12 -> kg * (1 + reps / 30.0)
        else -> null
    }

val WorkoutSet.performance
    get() = "${kg.fmt()} kg × $reps"
val WorkoutSet.working
    get() = confirmed && kind != WARM

fun List<WorkoutSet>.volume() = filter { it.working }.sumOf { it.kg * it.reps }

data class Effort(
    val session: WorkoutSession,
    val exercise: String,
    val work: List<WorkoutSet>,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val max
        get() = work.maxOf { it.kg }

    val e1
        get() = work.mapNotNull { it.epley() }.maxOrNull()

    val volume
        get() = work.volume()

    val day
        get() = session.start.date(zone)
}

data class Record(val effort: Effort, val title: String, val value: String)

class Analysis(
    val data: Snapshot,
    val today: LocalDate = LocalDate.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val history = data.history
    private val byMove by lazy { data.sets.filter { it.working }.groupBy { it.move } }
    private val bySession by lazy { data.moves.filterNot { it.skipped }.groupBy { it.session } }
    val efforts: List<Effort> by lazy {
        history.asReversed().flatMap { session ->
            bySession[session.id]
                .orEmpty()
                .groupBy { it.exercise }
                .mapNotNull { (id, moves) ->
                    val work =
                        moves
                            .sortedBy { it.pos }
                            .flatMap { byMove[it.id].orEmpty().sortedBy { row -> row.pos } }
                    if (work.isEmpty()) null else Effort(session, id, work, zone)
                }
        }
    }
    private val effortsBySession by lazy { efforts.groupBy { it.session.id } }
    fun effortRows(session: WorkoutSession): List<Effort> =
        effortsBySession[session.id].orEmpty().filter { it.session == session }
    val week = today.monday()

    private val weekCounts by lazy { history.groupingBy { it.start.date(zone).monday() }.eachCount() }
    fun weekCount(from: LocalDate): Int = weekCounts[from] ?: 0

    private val weekVolumes by lazy { efforts.groupBy { it.day.monday() }.mapValues { (_, rows) -> rows.sumOf { it.volume } } }
    fun volume(from: LocalDate) = weekVolumes[from] ?: 0.0

    val count: Int = weekCount(week)
    val next =
        (0L..7L).firstNotNullOfOrNull { offset ->
            val date = today.plusDays(offset)
            data.activeDays
                .firstOrNull { d ->
                    d.weekday == date.dayOfWeek.value &&
                        history.none { it.start.date(zone) == date && it.day == d.id }
                }
                ?.let { date to it }
        }
    val records: List<Record> by lazy {
        buildList {
                efforts
                    .groupBy { it.exercise }
                    .values
                    .forEach { series ->
                        var weight = 0.0
                        var estimate = 0.0
                        var volume = 0.0
                        val reps = mutableMapOf<Double, Int>()
                        series.forEachIndexed { index, e ->
                            if (index > 0) {
                                if (e.max > weight)
                                    add(Record(e, "Maximalgewicht", e.max.fmt() + " kg"))
                                if (estimate > 0 && (e.e1 ?: 0.0) > estimate)
                                    add(Record(e, "1RM geschätzt", e.e1!!.fmt() + " kg"))
                                if (e.volume > volume)
                                    add(Record(e, "Volumen", e.volume.fmt() + " kg"))
                            }
                            weight = maxOf(weight, e.max)
                            estimate = maxOf(estimate, e.e1 ?: 0.0)
                            volume = maxOf(volume, e.volume)
                            e.work
                                .groupBy { it.kg }
                                .forEach { (kg, rows) ->
                                    val best = rows.maxBy { it.reps }
                                    val prior = reps[kg]
                                    if (prior != null && best.reps > prior)
                                        add(Record(e, "Wiederholungen", best.performance))
                                    reps[kg] = maxOf(prior ?: 0, best.reps)
                                }
                        }
                    }
            }
            .sortedByDescending { it.effort.session.start }
    }
}
