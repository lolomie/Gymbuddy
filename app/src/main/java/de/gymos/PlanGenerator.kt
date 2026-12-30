package de.gymos

import kotlinx.serialization.encodeToString

internal enum class GeneratedGoal { MUSCLE, STRENGTH, GENERAL }
internal enum class GeneratedExperience { BEGINNER, INTERMEDIATE, ADVANCED }
internal enum class GeneratedGear(val wire: String) {
    BARBELL("Langhantel"), DUMBBELL("Kurzhanteln"), MACHINE("Maschine"),
    CABLE("Kabelzug"), BODYWEIGHT("Körpergewicht"), ASSISTED("Unterstützt")
}
internal data class PlanPreferences(
    val goal: GeneratedGoal,
    val experience: GeneratedExperience,
    val weekdays: Set<Int>,
    val minutes: Int,
    val gear: Set<GeneratedGear>,
    val pullupBar: Boolean = false,
)
internal enum class GeneratedPlanError { DAYS, MINUTES, GEAR, REST, MISSING_ROLE, TIME, INVALID }
internal sealed interface GeneratedPlan {
    data class Ready(val file: PlanFile, val draft: PlanDraft, val estimatedMinutes: List<Int>, val note: String) : GeneratedPlan
    data class Unavailable(val reason: String, val code: GeneratedPlanError, val missingRole: PlanRole? = null) : GeneratedPlan
}

internal enum class PlanRole(val label: String, val ids: List<String>) {
    KNEE("Kniebeuge/Beinpresse", listOf("base-5-3", "base-5-2", "base-5-8", "base-5-0", "base-5-6")),
    HIP("Hüfte/Beinbeuger", listOf("base-7-2", "base-7-1", "base-7-0", "base-6-4", "base-6-3", "base-6-0", "base-6-1", "base-6-7", "base-7-6")),
    PUSH("Drücken", listOf("base-0-6", "base-0-3", "base-0-0", "base-0-9")),
    PULL("Ziehen", listOf("base-1-4", "base-1-10", "base-1-6", "base-1-5", "base-1-3", "base-1-1", "base-1-0")),
    SHOULDER("Schultern", listOf("base-2-2", "base-2-1", "base-2-0", "base-2-4")),
    CORE("Rumpf", listOf("base-9-0", "base-9-1", "base-9-2", "base-9-3")),
    CALF("Waden", listOf("base-8-0", "base-8-2", "base-8-3", "base-8-4"))
}

/** A local, conservative template selector. No network, free text or user history. */
internal fun generatePlan(prefs: PlanPreferences, available: List<Exercise> = catalog): GeneratedPlan {
    fun unavailable(code: GeneratedPlanError, reason: String, role: PlanRole? = null) = GeneratedPlan.Unavailable(reason,code,role)
    val weekdays = prefs.weekdays.sorted()
    if (weekdays.size !in 1..4 || weekdays.any { it !in 1..7 }) return unavailable(GeneratedPlanError.DAYS,"Bitte ein bis vier gültige Trainingstage auswählen.")
    if (prefs.minutes !in 15..120) return unavailable(GeneratedPlanError.MINUTES,"Bitte 15 bis 120 Minuten je Einheit auswählen.")
    if (prefs.gear.isEmpty()) return unavailable(GeneratedPlanError.GEAR,"Bitte verfügbare Ausrüstung auswählen.")
    if (weekdays.size in 2..3 && (weekdays.zipWithNext().any { (a,b) -> b-a < 2 } || weekdays.first()+7-weekdays.last() < 2))
        return unavailable(GeneratedPlanError.REST,"Für Ganzkörpertraining sollte zwischen zwei Einheiten mindestens ein freier Tag liegen. Wähle andere Tage.")
    val gear = prefs.gear.map { it.wire }.toSet()
    val public = catalog.associateBy { it.id }
    val actual = available.groupBy { it.id }
    fun exercise(role: PlanRole): Exercise? = role.ids.asSequence().mapNotNull { id ->
        val canonical = public[id] ?: return@mapNotNull null
        val found = actual[id]?.singleOrNull() ?: return@mapNotNull null
        if (found.name != canonical.name || found.gear != canonical.gear || found.muscle != canonical.muscle || found.gear !in gear) return@mapNotNull null
        if (id == "base-1-0" && (!prefs.pullupBar || prefs.experience == GeneratedExperience.BEGINNER)) return@mapNotNull null
        if (id == "base-9-3" && !prefs.pullupBar) return@mapNotNull null
        if (prefs.experience == GeneratedExperience.BEGINNER && id in setOf("base-5-0", "base-6-3", "base-6-4", "base-1-5", "base-7-0", "base-2-0")) return@mapNotNull null
        found
    }.firstOrNull()
    val split = weekdays.size == 4
    val preferredSets = if (prefs.experience == GeneratedExperience.BEGINNER || prefs.goal == GeneratedGoal.GENERAL) 2 else 3
    fun move(ex: Exercise, role: PlanRole, sets: Int): FileMove {
        val accessory = role in setOf(PlanRole.SHOULDER, PlanRole.CORE, PlanRole.CALF)
        val strength = prefs.goal == GeneratedGoal.STRENGTH && !accessory && prefs.experience != GeneratedExperience.BEGINNER
        val target = Target(count=sets, low=if(strength) 6 else if(accessory) 10 else 8, high=if(strength) 10 else if(accessory) 15 else 12, seconds=if(strength) 120 else if(accessory) 60 else 90, step=if(ex.gear=="Kurzhanteln" || ex.gear=="Körpergewicht") 1.0 else 2.5)
        return FileMove(id=ex.id, name=ex.name, gear=ex.gear, goal=target)
    }
    fun duration(moves: List<FileMove>) = 5 + moves.sumOf { it.goal.minutes() }
    val result = mutableListOf<FileDay>()
    for ((index, day) in weekdays.withIndex()) {
        val upper = split && index % 2 == 0
        val essential = when { !split -> listOf(PlanRole.KNEE, PlanRole.HIP, PlanRole.PUSH, PlanRole.PULL); upper -> listOf(PlanRole.PUSH, PlanRole.PULL); else -> listOf(PlanRole.KNEE, PlanRole.HIP) }
        val optional = when { !split -> listOf(PlanRole.SHOULDER, PlanRole.CORE, PlanRole.CALF); upper -> listOf(PlanRole.SHOULDER); else -> listOf(PlanRole.CALF, PlanRole.CORE) }
        val selected = essential.map { role -> role to (exercise(role) ?: return unavailable(GeneratedPlanError.MISSING_ROLE,"Für ${role.label} fehlt eine passende Übung mit der ausgewählten Ausrüstung. Bitte Ausrüstung oder Auswahl prüfen.",role)) }
        var moves = selected.map { (role, ex) -> move(ex,role,preferredSets) }
        if (duration(moves)>prefs.minutes) moves=selected.map { (role,ex)->move(ex,role,2) }
        if (duration(moves)>prefs.minutes && prefs.experience==GeneratedExperience.BEGINNER) moves=selected.map { (role,ex)->move(ex,role,1) }
        if (duration(moves)>prefs.minutes) return unavailable(GeneratedPlanError.TIME,"Die Zeit reicht für die grundlegenden Übungen mit Erholungspausen nicht aus. Bitte etwas mehr Zeit einplanen.")
        for (role in optional) {
            val ex = exercise(role) ?: continue
            if (moves.any { it.id==ex.id }) continue
            val candidate=moves+move(ex,role,if(prefs.experience==GeneratedExperience.BEGINNER) 1 else 2)
            if (duration(candidate)<=prefs.minutes) moves=candidate
        }
        val label=if(!split) "Ganzkörper" else if(upper) "Oberkörper" else "Unterkörper"
        result+=FileDay(label,day,exercises=moves)
    }
    val name=if(split) "Oberkörper / Unterkörper" else "Ganzkörper · ${weekdays.size} Tage"
    return try {
        val checked=parsePlan(transferJson.encodeToString(PlanFile(PLAN_FORMAT,1,name,result)))
        val mapping=checked.days.flatMap { it.exercises }.distinct().associateWith { it.matches(available).single() }
        val draft=checked.draftWith(mapping)
        check(draft.plan.enabled==false)
        GeneratedPlan.Ready(checked,draft,checked.days.map { duration(it.exercises) },"Lokal erstellt. Zeit ist geschätzt, inklusive Aufwärmen. Übungen, Tempo und Last selbst anpassen; bei Beschwerden nicht weitertrainieren.")
    } catch (_: Exception) { unavailable(GeneratedPlanError.INVALID,"Plan konnte nicht sicher geprüft werden. Bitte Auswahl ändern.") }
}
