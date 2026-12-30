package de.gymos

import java.time.ZoneId
import kotlin.math.abs

internal data class SessionProjection(val samples: Int, val load: Double, val last: Int, val low: Int, val high: Int)
internal enum class ProjectionBlock(val reason: String) {
    CONCERN("Bei möglichen Beschwerden wird keine Prognose angezeigt."),
    LOW_ENERGY("Bei wenig Energie wird keine Prognose angezeigt."),
    NON_COMPARABLE_GEAR("Bei dieser Übungsart ist ein Lastvergleich nicht zuverlässig."),
}
internal data class ProjectionAssessment(val projection: SessionProjection?, val reason: String?, val block: ProjectionBlock? = null)
internal fun sessionHasConcern(session: WorkoutSession): Boolean {
    val note = session.note.lowercase(java.util.Locale.ROOT)
    return listOf("schmerz","verletz","schwind","atemnot","brustdruck","übelkeit","fieber","krank","tut weh","pain").any(note::contains)
}
internal fun sessionProjectionBlock(session: WorkoutSession, lowEnergy: Boolean, gear: String): ProjectionBlock? = when {
    sessionHasConcern(session) -> ProjectionBlock.CONCERN
    lowEnergy -> ProjectionBlock.LOW_ENERGY
    gear in listOf("Körpergewicht", "Unterstützt") -> ProjectionBlock.NON_COMPARABLE_GEAR
    else -> null
}
internal fun SessionProjection.repetitionRange() = if (low == high) low.toString() else "$low–$high"
internal fun assessSessionProjection(series: List<Attempt>, zone: ZoneId): ProjectionAssessment {
    fun unavailable(reason: String) = ProjectionAssessment(null, reason)
    val rows = series.takeLast(4)
    val last = rows.lastOrNull() ?: return unavailable("Bestätigte reguläre Arbeitssätze fehlen.")
    val load = last.load ?: return unavailable("Bestätigte reguläre Arbeitssätze fehlen.")
    if (!load.isFinite() || load <= 0 || !last.goal.valid() || last.session.end == null || !last.complete)
        return unavailable("Vollständige reguläre Arbeitssätze mit gleicher Last fehlen.")
    if (last.sets.any { !it.valid() || (it.rir ?: 0) <= 0 })
        return unavailable("Für alle regulären Sätze muss eine positive Wiederholungsreserve erfasst sein.")
    if (last.reps.any { it !in last.goal.low..last.goal.high })
        return unavailable("Die letzte Einheit liegt außerhalb des vorgesehenen Wiederholungsbereichs.")
    if (last.reps.all { it >= last.goal.high })
        return unavailable("Der vorgesehene Wiederholungsbereich ist bereits vollständig erreicht.")
    fun matches(attempt: Attempt) = attempt.session.end != null && attempt.complete && attempt.load == load && attempt.goal == last.goal &&
        attempt.sets.all { it.valid() && (it.rir ?: 0) > 0 } && attempt.sets.map { it.rir } == last.sets.map { it.rir } &&
        attempt.reps.all { it in attempt.goal.low..attempt.goal.high }
    var count = 1
    var newer = last
    for (older in rows.dropLast(1).asReversed()) {
        if (!matches(older) || newer.session.start.date(zone).toEpochDay() - older.session.start.date(zone).toEpochDay() !in 1L..LimitsV1.maximumGap.toLong()) break
        count++
        newer = older
    }
    if (count < 4) return unavailable("$count von 4 aufeinanderfolgenden vergleichbaren Versuchen erfasst. Gleiche Last, Satzvorgabe und Reserve nötig.")
    val sums = rows.map { it.reps.sum() }
    val deltas = sums.zipWithNext { a,b -> b-a }
    if (deltas.any { abs(it) > LimitsV1.jump } || (deltas.any { it < 0 } && deltas.any { it > 0 }))
        return unavailable("Die Wiederholungszahlen schwanken zu stark für eine belastbare Orientierung.")
    // Observed envelope at unchanged load, not a medical assessment or guarantee.
    val baseline = sums.last()
    val low = (baseline + minOf(0,deltas.minOrNull() ?: 0)).coerceAtLeast(last.goal.count * last.goal.low)
    val high = (baseline + maxOf(0,deltas.maxOrNull() ?: 0)).coerceAtMost(last.goal.count * last.goal.high)
    return ProjectionAssessment(SessionProjection(rows.size, load, baseline, low, high), null)
}
internal fun sessionProjection(series: List<Attempt>, zone: ZoneId): SessionProjection? = assessSessionProjection(series, zone).projection
internal data class SessionExerciseReview(val exercise: Exercise, val work: List<WorkoutSet>, val prior: Attempt?, val current: Attempt?, val delta: Int?, val projection: SessionProjection?, val projectionReason: String? = null)
internal data class SessionReview(val positives: List<String>, val limitations: List<String>, val recommendation: String, val projection: String?, val exercises: List<SessionExerciseReview>, val volume: Double, val sets: Int, val reps: Int, val projectionReason: String? = null)
internal fun Analysis.reviewCompleted(session: WorkoutSession): SessionReview? {
    if (session.end == null || history.none { it.id == session.id }) return null
    val sessionEfforts = efforts.filter { it.session.id == session.id }
    val moves = data.movesOf(session.id)
    val rows = sessionEfforts.flatMap { it.work }
    val lowEnergy = data.options.checkins[session.id] == "Wenig Energie"
    // Local conservative text gate only; not a diagnosis and no note leaves device.
    val concern = sessionHasConcern(session)
    val review = sessionEfforts.map { e ->
        val current = data.attempt(session,e.exercise)
        // Same saved plan-day identity and exercise. Free sessions may compare only
        // same exact Target/regular load/RIR; do not compare across exercise variants.
        val attempts = history.asReversed().filter { it.start < session.start && it.day == session.day && it.start.date(zone) < session.start.date(zone) }.mapNotNull { data.attempt(it,e.exercise) }
        val prior = attempts.lastOrNull()?.takeIf { p -> current != null && p.complete && current.complete && p.goal == current.goal && p.load == current.load && p.sets.all { it.rir != null } && p.sets.map { it.rir } == current.sets.map { it.rir } && session.start.date(zone).toEpochDay()-p.session.start.date(zone).toEpochDay() in 1L..LimitsV1.maximumGap.toLong() }
        val delta = if (prior != null && current != null) current.reps.sum()-prior.reps.sum() else null
        val ex = data.exercise(e.exercise)
        val block = sessionProjectionBlock(session, lowEnergy, ex.gear)
        val assessment = when {
            block != null -> ProjectionAssessment(null, block.reason, block)
            current == null -> ProjectionAssessment(null, "Bestätigte reguläre Arbeitssätze fehlen.")
            else -> assessSessionProjection(attempts + current, zone)
        }
        SessionExerciseReview(ex, e.work, prior, current, delta, assessment.projection, assessment.reason)
    }
    val positives = buildList {
        if (rows.isNotEmpty()) {
            val count = rows.size; val reps = rows.sumOf { it.reps }
            add("$count ${if (count == 1) "bestätigter Arbeitssatz" else "bestätigte Arbeitssätze"} und $reps ${if (reps == 1) "Wiederholung" else "Wiederholungen"} gespeichert.")
        }
        review.filter { (it.delta ?: 0) > 0 }.maxByOrNull { it.delta ?: 0 }?.let { add("${it.exercise.name}: ${it.delta} Wiederholungen mehr bei gleicher Last, Satzvorgabe und Reserve.") }
        val record = records.firstOrNull { it.effort.session.id == session.id }
        if (record != null) add("Bestleistung: ${data.exercise(record.effort.exercise).name} · ${record.title} · ${record.value}.")
        if (isEmpty()) add("Einheit gespeichert; keine bestätigten Vergleichssätze vorhanden.")
    }.take(3)
    val limitations = buildList {
        if (concern) add("Deine Notiz enthält möglicherweise Beschwerden. Ich kann sie nicht medizinisch beurteilen.")
        if (lowEnergy) add("Du hast wenig Energie angegeben. Leistungssteigerungen werden nicht empfohlen.")
        val skipped = moves.count { it.skipped }; if (skipped > 0) add("$skipped Übungen wurden übersprungen; Gründe sind nicht ableitbar.")
        val incomplete = moves.count { !it.skipped && data.setsOf(it.id).count { row -> row.working && row.kind == WORK } < it.goal.count }; if (incomplete > 0) add("Bei $incomplete Übungen liegen weniger bestätigte reguläre Sätze vor als im Ziel vorgesehen.")
        val unknown = rows.count { it.rir == null }; if (unknown > 0) add("Bei $unknown Arbeitssätzen fehlt die Wiederholungsreserve.")
        review.filter { (it.delta ?: 0) < 0 }.minByOrNull { it.delta ?: 0 }?.let { add("${it.exercise.name}: ${-it.delta!!} Wiederholungen weniger bei gleicher Last und Reserve. Die Ursache ist unbekannt.") }
        if (review.none { it.prior != null }) add("Keine direkt vergleichbare frühere Einheit verfügbar.")
        if (isEmpty()) add("Keine auffällige Abweichung in den erfassten Vergleichsdaten.")
    }
    val candidate = review.firstOrNull { it.projection != null }
    val projection = candidate?.let { row -> row.projection?.let { p -> "${row.exercise.name}: bei ${p.load.fmt()} kg etwa ${if (p.low == p.high) p.low.toString() else "${p.low}–${p.high}"} Gesamtwiederholungen. ${p.samples} rechnerisch vergleichbare Versuche; Orientierung bei ähnlicher Tagesform, keine Garantie und keine Aufforderung zur Steigerung." } }
    val safer = review.firstOrNull { it.current?.sets?.any { r -> r.rir == 0 } == true || (it.delta ?: 0) < 0 }
    val next = when {
        concern -> "Bei Beschwerden nicht weitertrainieren. Lass erhebliche oder anhaltende Beschwerden fachlich abklären."
        lowEnergy -> "Nimm dir Erholung; wähle die nächste Belastung erst nach deiner Tagesform."
        safer != null -> "${safer.exercise.name}: prüfe die Ausführung und halte oder reduziere die Last nach Bedarf; keine Steigerung erzwingen."
        rows.any { it.rir == null } -> "Erfasse beim nächsten vergleichbaren Satz die Wiederholungsreserve, bevor du die Last erhöhst."
        candidate != null -> "${candidate.exercise.name}: wiederhole zunächst die gleiche Last mit kontrollierter Technik und dokumentiere die Reserve."
        else -> "Wiederhole eine vertraute Übung bei vergleichbarer Last und Satzvorgabe; dokumentiere Ausführung und Reserve."
    }
    val reason = when {
        projection != null -> null
        concern -> "Bei möglichen Beschwerden wird keine Prognose angezeigt."
        lowEnergy -> "Bei wenig Energie wird keine Prognose angezeigt."
        else -> (review.firstOrNull { it.exercise.gear !in listOf("Körpergewicht", "Unterstützt") } ?: review.firstOrNull())?.let {
            it.projectionReason?.let { reason -> "${it.exercise.name}: $reason" }
        } ?: "Bestätigte reguläre Arbeitssätze fehlen."
    }
    return SessionReview(positives,limitations,next,projection,review,rows.volume(),rows.size,rows.sumOf { it.reps },reason)
}
