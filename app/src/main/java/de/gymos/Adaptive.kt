package de.gymos

import androidx.room.withTransaction
import java.time.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class Machine(
    val base: String,
    val name: String,
    val seat: String,
    val back: String,
    val grip: String,
    val step: Double,
    val note: String,
) {
    fun summary() =
        listOf(
                seat.takeIf { it.isNotBlank() }?.let { "Sitz $it" },
                back.takeIf { it.isNotBlank() }?.let { "Lehne $it" },
                grip,
                note,
            )
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString(" · ")
}

fun Snapshot.equipment(id: String, goal: Target): Pair<String, Target> {
    val o = options
    val selected = o.preferred[id] ?: id
    return selected to goal.copy(step = o.machines[selected]?.step ?: goal.step)
}

fun String.searchKey() =
    lowercase()
        .replace("ä", "a")
        .replace("ü", "u")
        .replace("ö", "o")
        .replace("ue", "u")
        .replace(Regex("[^a-z0-9]"), "")

fun String.near(query: String): Boolean {
    if (contains(query)) return true
    if (query.length < 5) return false
    return (query.indices).any { i -> contains(query.removeRange(i, i + 1)) } ||
        indices.any { i -> removeRange(i, i + 1).contains(query) }
}

val Exercise.family
    get() = name.substringBefore(" · ")
val techniques =
    mapOf(
        "Bankdrücken" to
            "Füße stabil aufstellen. Schulterblätter an der Bank halten und die Stange kontrolliert zur Brust führen.",
        "Latzug" to
            "Oberkörper ruhig halten. Die Ellbogen seitlich nach unten ziehen und kontrolliert zurückführen.",
        "Kniebeugen" to "Den ganzen Fuß belasten. Knie in Richtung der Fußspitzen führen.",
        "Kreuzheben" to "Stange nah am Körper führen. Hüfte und Knie gemeinsam strecken.",
        "Schulterheben" to
            "Schultern gerade anheben und langsam absenken. Vermeide Kreisbewegungen.",
    )
private val patterns =
    listOf(
            "Bankdrücken|Brustpresse|Liegestütze",
            "Schrägbankdrücken",
            "Klimmzüge|Chin-ups|Latzug",
            "Rudern sitzend|Rudern vorgebeugt|Rudern einarmig|T-Bar-Rudern|Rudern",
            "Schulterdrücken|Schulterpresse",
            "Kniebeugen|Frontkniebeugen|Goblet Squats|Hackenschmidt|Beinpresse",
            "Hip Thrust|Glute Bridge",
            "Beinbeuger liegend|Beinbeuger sitzend|Beinbeuger stehend|Beincurls",
            "Bizepscurls|Curls",
        )
        .map { it.split("|") }

fun Snapshot.alternatives(m: WorkoutSessionExercise): List<Exercise> {
    val ex = exercise(options.machines[m.exercise]?.base ?: m.exercise)
    val group = patterns.find { ex.family in it } ?: listOf(ex.family)
    val used = movesOf(m.session).map { options.machines[it.exercise]?.base ?: it.exercise }
    val recent =
        history.take(10).flatMap { movesOf(it.id) }.filterNot { it.skipped }.map { it.exercise }
    val o = options
    return exercises
        .filter {
            it.muscle == ex.muscle &&
                it.name in group &&
                it.id !in used &&
                it.id != ex.id &&
                it.id !in o.hidden &&
                (it.id.startsWith("base-") || it.name == "Schulterheben") &&
                (o.gears.isEmpty() || it.gear in o.gears)
        }
        .sortedWith(
            compareBy<Exercise> { recent.indexOf(it.id).takeIf { n -> n >= 0 } ?: 10000 }
                .thenByDescending { it.id in o.starred }
                .thenByDescending { it.gear == "Maschine" }
        )
        .distinctBy { it.label }
        .take(3)
}

fun warmups(ex: Exercise, rows: List<WorkoutSet>, step: Double): List<WorkoutSet> {
    val row = rows.firstOrNull() ?: return emptyList()
    if (
        ex.gear in gearTypes.takeLast(2) ||
            rows.any { it.confirmed || it.kind != WORK } ||
            !row.valid() ||
            step !in .01..100.0
    )
        return emptyList()
    return listOf(.45, .7)
        .mapIndexedNotNull { i, f ->
            val load = kotlin.math.round(kotlin.math.floor(row.kg * f / step) * step * 100) / 100
            if (load < .01 || (ex.gear == "Langhantel" && load < 20)) null
            else WorkoutSet(row.move, i, load, if (i == 0) 8 else 4, kind = WARM)
        }
        .distinctBy { it.kg }
        .mapIndexed { i, r -> r.copy(pos = i) }
}

suspend fun Store.prepare(m: WorkoutSessionExercise, rows: List<WorkoutSet>) =
    db.withTransaction {
        val d = dao.read()
        require(d.live?.id == m.session && d.setsOf(m.id) == rows)
        val prep = warmups(d.exercise(m.exercise), rows, m.goal.step)
        require(prep.isNotEmpty())
        rows.asReversed().forEach { dao.save(it.copy(pos = it.pos + prep.size)) }
        prep.forEach { dao.save(it) }
    }

fun Analysis.comparisonFor(session: WorkoutSession): String? {
    val moves = data.movesOf(session.id)
    fun signature(s: WorkoutSession) =
        data.movesOf(s.id).map { Triple(it.exercise, it.goal, it.skipped) }
    for (m in moves.filterNot { it.skipped }) {
        val a = data.attempt(session, m.exercise)?.takeIf { it.complete } ?: continue
        val b =
            series(m.exercise, session.day, session.start).lastOrNull {
                it.complete &&
                    it.goal == a.goal &&
                    it.load == a.load &&
                    signature(it.session) == signature(session) &&
                    it.sets.map { r -> r.rir } == a.sets.map { r -> r.rir }
            } ?: continue
        return data.exercise(m.exercise).name +
            " · " +
            a.load!!.fmt() +
            " kg · " +
            a.reps.sum() +
            " statt " +
            b.reps.sum() +
            " Wdh. in " +
            a.goal.count +
            " Arbeitssätzen" +
            if (a.sets.any { it.rir == null }) " · Reserve unbekannt" else ""
    }
    return null
}

fun Analysis.proposals(): List<Tip> {
    if (
        data.live != null ||
            week.toEpochDay() in data.options.restWeeks ||
            count < data.weeklyOn(today) && today.dayOfWeek.value == 7 ||
            (data.profile?.budget?.let {
                it > 0 &&
                    data.activeDays.sumOf { d ->
                        data.targetsOf(d.id).sumOf { t -> t.goal.minutes() }
                    } > it
            } == true)
    )
        return emptyList()
    return data.activeDays
        .flatMap { day ->
            data.targetsOf(day.id).mapNotNull { item ->
                val (id, goal) = data.equipment(item.exercise, item.goal)
                val tip = tipFor(id, day.id)
                tip.takeIf {
                    it.kg != null &&
                        it.evidence.isNotEmpty() &&
                        it.last.goal == goal &&
                        it.last.session.start.date(zone) >= week.minusWeeks(1) &&
                        data.decisions.none { d -> d.key == tip.key } &&
                        data.options.checkins[it.last.session.id] != "Wenig Energie"
                }
            }
        }
        .sortedByDescending { it.exercise == data.phase?.focus }
        .take(3)
}

suspend fun Store.applyWeek(keys: Set<String>, reject: Boolean) =
    db.withTransaction {
        val s = dao.read()
        val tips =
            Analysis(s, LocalDate.now(clock), clock.zone).proposals().filter { it.key in keys }
        require(keys.isNotEmpty() && tips.size == keys.size)
        tips.forEach { decide(it, requireNotNull(it.kg), it.reps, reject) }
        changeOptions { it.copy(undoKeys = keys) }
    }

suspend fun Store.undoWeek(keys: Set<String>) =
    db.withTransaction {
        val s = dao.read()
        require(s.live == null && keys == s.options.undoKeys)
        val rows = s.decisions.filter { it.key in keys }
        require(rows.size == keys.size && rows.all { it.resultSession == null })
        rows.forEach { dao.delete(it) }
        changeOptions { it.copy(undoKeys = emptySet()) }
    }
