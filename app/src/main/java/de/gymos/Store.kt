package de.gymos

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

val Context.preferences by preferencesDataStore("appearance")
val lightKey = booleanPreferencesKey("light")
// Device-local appearance preference, independent of portable backup or Premium rights.
internal val accentKey = stringPreferencesKey("accentPaletteId")

data class DayDraft(val day: WorkoutPlanDay, val items: List<WorkoutPlanExercise>)

data class PlanDraft(val plan: WorkoutPlan, val days: List<DayDraft>) {
    fun duplicate(): PlanDraft {
        val copy = WorkoutPlan(plan.name + " (Kopie)")
        return PlanDraft(
            copy,
            days.map { draft ->
                val day = draft.day.copy(id = uid(), plan = copy.id)
                DayDraft(day, draft.items.map { it.copy(id = uid(), day = day.id) })
            },
        )
    }
}

fun draft(name: String): PlanDraft {
    val plan = WorkoutPlan(name)
    return PlanDraft(
        plan,
        templates.getValue(name).mapIndexed { i, (title, items) ->
            val day = WorkoutPlanDay(plan.id, title, i * 2 + 1)
            DayDraft(
                day,
                items.mapIndexed { pos, code -> WorkoutPlanExercise(day.id, "base-$code", pos) },
            )
        },
    )
}

fun Snapshot.edit(plan: WorkoutPlan) =
    PlanDraft(
        plan,
        days
            .filter { it.plan == plan.id }
            .sortedBy { it.weekday }
            .map { DayDraft(it, targetsOf(it.id)) },
    )

@Singleton
class Store
@Inject
constructor(
    val db: GymDatabase,
    @ApplicationContext val context: Context,
    val clock: java.time.Clock = java.time.Clock.systemDefaultZone(),
) {
    val dao = db.dao()

    val state = flow {
        recoverPreferences()
        db.withTransaction {
            if (dao.profiles().isEmpty()) {
                val original = dao.read()
                val today = java.time.LocalDate.now(clock)
                val profile =
                    Profile(
                        firstDay = today.toEpochDay(),
                        setup =
                            if (
                                original.exercises.isEmpty() &&
                                    original.plans.isEmpty() &&
                                    original.sessions.isEmpty() &&
                                    original.goals.isEmpty() && original.cardio.isEmpty()
                            )
                                "new"
                            else "later",
                    )
                dao.save(profile)
                dao.save(WeekGoal(profile.firstDay, original.weekly))
                original.days.forEach { dao.save(it.slot(profile.firstDay)) }
            }
            val existing = dao.exercises().map { it.id }.toSet()
            dao.insertExercise(catalog.filterNot { it.id in existing })
        }
        emitAll(
            combine(db.observe(), context.preferences.data) { data, prefs ->
                val updated = data.copy(light = prefs[lightKey] ?: false)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { context.widgets(updated) }
                }
                updated
            }
        )
    }

    suspend fun saveCardio(session: CardioSession) = db.withTransaction {
        require(session.valid(LocalDate.now(clock)))
        dao.save(session)
    }

    suspend fun deleteCardio(id: String) = db.withTransaction {
        require(id.isNotBlank())
        dao.deleteCardio(id)
    }

    suspend fun plan(
        draft: PlanDraft,
        added: List<Exercise> = emptyList(),
        importing: Boolean = false,
    ) =
        db.withTransaction {
            require(draft.plan.name.isNotBlank() && draft.days.isNotEmpty())
            if (importing) {
                require(draft.plan.enabled == false && dao.plans().none { it.id == draft.plan.id })
                val ids = draft.days.flatMap { it.items }.map { it.exercise }.toSet()
                dao.insertExercise(added.filter { it.id in ids })
            }
            closeDays(draft.plan.id)
            dao.save(draft.plan)
            dao.clearDays(draft.plan.id)
            draft.days.forEach { (day, items) ->
                require(day.name.isNotBlank() && day.weekday in 1..7 && items.isNotEmpty())
                dao.save(day)
                if (draft.plan.enabled != false)
                    dao.save(day.slot(java.time.LocalDate.now(clock).toEpochDay()))
                items.forEachIndexed { index, item ->
                    require(item.goal.valid())
                    dao.save(item.copy(pos = index))
                }
            }
        }

    suspend fun start(
        day: WorkoutPlanDay? = null,
        copy: WorkoutSession? = null,
        selection: List<String>? = null,
        readiness: String? = null,
    ) =
        db.withTransaction {
            val data = dao.read()
            require(data.live == null)
            val session =
                WorkoutSession(
                    day?.name ?: copy?.name ?: "Freies Training",
                    day = day?.id,
                    start = clock.millis(),
                )
            dao.save(session)
            require(readiness == null || readiness in listOf("Fit", "Normal", "Wenig Energie"))
            if (readiness != null)
                changeOptions { it.copy(checkins = it.checkins + (session.id to readiness)) }
            if (copy != null) {
                data
                    .movesOf(copy.id)
                    .filterNot { it.skipped }
                    .forEach { old ->
                        val move = old.copy(id = uid(), session = session.id)
                        dao.save(move)
                        data
                            .setsOf(old.id)
                            .filter { it.confirmed }
                            .forEach {
                                dao.save(
                                    it.copy(
                                        move = move.id,
                                        id = uid(),
                                        confirmed = false,
                                        rir = null,
                                    )
                                )
                            }
                    }
            } else if (day != null) {
                val items = data.targetsOf(day.id)
                val chosen = selection?.map { id -> items.single { it.id == id } } ?: items
                chosen.forEach {
                    populate(
                        data,
                        data.equipment(it.exercise, it.goal).let { (id, g) ->
                            WorkoutSessionExercise(session.id, id, it.pos, g)
                        },
                        day.id,
                    )
                }
            }
        }

    private suspend fun populate(
        data: Snapshot,
        move: WorkoutSessionExercise,
        day: String? = null,
    ) {
        dao.save(move)
        val body =
            if (
                data.exercise(move.exercise).gear == "Körpergewicht" &&
                    data.profile?.showWeight == true
            )
                data.weights
                    .maxByOrNull { it.day }
                    ?.grams
                    ?.div(1000.0)
                    ?.takeIf { it in 0.01..3000.0 }
            else null
        val stats = Analysis(data, LocalDate.now(clock), clock.zone)
        val previous =
            stats.efforts
                .lastOrNull {
                    it.exercise == move.exercise &&
                        it.session.day == day &&
                        it.work.any { s -> s.kind == WORK }
                }
                ?.work
                .orEmpty()
                .filter { it.kind == WORK }
                .ifEmpty {
                    stats.efforts
                        .lastOrNull { it.exercise == move.exercise }
                        ?.work
                        .orEmpty()
                        .filter { it.kind == WORK }
                }
        val trial = stats.pending(day, move.exercise, move.goal)
        repeat(move.goal.count) { i ->
            val last = previous.getOrNull(i) ?: previous.lastOrNull()
            dao.save(
                WorkoutSet(
                    move.id,
                    i,
                    trial?.load ?: last?.kg ?: body ?: 0.0,
                    trial?.rows()?.getOrNull(i) ?: last?.reps ?: move.goal.low,
                )
            )
        }
    }

    suspend fun decide(tip: Tip, load: Double, reps: List<Int>, reject: Boolean) =
        db.withTransaction {
            val state = dao.read()
            val latest =
                Analysis(state, LocalDate.now(clock), clock.zone)
                    .tipFor(tip.exercise, tip.last.session.day)
            require(
                latest.key == tip.key &&
                    state.live == null &&
                    latest.kg != null &&
                    state.compatibleDay(tip.last.session.day, tip.exercise, tip.last.goal)
            )
            require(
                load in 0.01..3000.0 &&
                    reps.size == tip.last.goal.count &&
                    reps.all { it in 1..500 }
            )
            if (state.decisions.none { it.key == tip.key })
                dao.save(
                    tip.decision(clock.millis(), reject)
                        .copy(load = load, repetitions = reps.joinToString(","))
                )
        }

    suspend fun add(session: String, exercise: String, replace: WorkoutSessionExercise?) =
        db.withTransaction {
            val data = dao.read()
            require(data.live?.id == session)
            val old = replace?.let { data.setsOf(it.id) }.orEmpty()
            if (replace != null) require(replace.session == session && replace in data.moves)
            val split = old.any { it.confirmed }
            val goal = replace?.goal ?: Target()
            val adjusted =
                if (split) {
                    val rest = old.filterNot { it.confirmed }
                    require(rest.isNotEmpty())
                    rest.forEach { dao.delete(it) }
                    goal.copy(count = rest.count { it.kind == WORK }.coerceIn(1, 30))
                } else {
                    if (replace != null) dao.delete(replace)
                    goal
                }
            val pos =
                replace?.pos?.takeUnless { split }
                    ?: ((data.movesOf(session).maxOfOrNull { it.pos } ?: -1) + 1)
            val (id, g) = data.equipment(exercise, adjusted)
            populate(data, WorkoutSessionExercise(session, id, pos, g), data.live?.day)
        }

    suspend fun confirm(row: WorkoutSet) {
        val next =
            db.withTransaction {
                require(row.valid())
                val data = dao.read()
                val old = data.sets.single { it.id == row.id }
                val move = data.moves.single { it.id == old.move && !it.skipped }
                val session = data.sessions.single { it.id == move.session }
                require(row.move == old.move && row.pos == old.pos)
                if (old.confirmed && !row.confirmed) return@withTransaction null
                dao.save(row.copy(confirmed = true))
                if (session.end != null || old.confirmed) return@withTransaction null
                val until =
                    if (move.goal.seconds == 0 || row.kind == SUPER) 0L
                    else clock.millis() + move.goal.seconds * 1000L
                dao.save(session.copy(pause = until, timerId = uid(), timerStart = clock.millis()))
                data
                    .setsOf(move.id)
                    .filter { !it.confirmed && it.pos > row.pos && it.kg == 0.0 }
                    .forEach { dao.save(it.copy(kg = row.kg, reps = row.reps)) }
                until
            }
        if (next != null) syncRest(context, db)
    }

    suspend fun removeSession(session: WorkoutSession) =
        db.withTransaction {
            dao.delete(session)
            changeOptions { it.copy(checkins = it.checkins - session.id) }
        }

    suspend fun notes(id: String, text: String) =
        db.withTransaction {
            dao.sessions().find { it.id == id }?.let { dao.save(it.copy(note = text)) }
        }

    suspend fun finish() {
        db.withTransaction {
            val data = dao.read()
            val session = requireNotNull(data.live)
            val rows = data.movesOf(session.id).flatMap { data.setsOf(it.id) }
            require(rows.any { it.confirmed }) { "Bestätige zuerst einen Satz." }
            val stats = Analysis(data, LocalDate.now(clock), clock.zone)
            data.decisions
                .filter { decision ->
                    decision.day == session.day &&
                        decision.resultSession == null &&
                        !decision.rejected &&
                        stats.current(decision) &&
                        decision.created <= session.start &&
                        stats.tipFor(decision.exercise, decision.day).let { tip ->
                            tip.key == decision.key &&
                                data.compatibleDay(session.day, decision.exercise, tip.last.goal) &&
                                (data.movesOf(session.id).any {
                                    it.exercise == decision.exercise
                                } ||
                                    (session.day != null &&
                                        data.movesOf(session.id).any { move ->
                                            data.targetsOf(session.day).any {
                                                it.exercise == decision.exercise &&
                                                    it.pos == move.pos
                                            }
                                        }))
                        }
                }
                .forEach { dao.save(it.copy(resultSession = session.id)) }
            rows.filterNot { it.confirmed }.forEach { dao.delete(it) }
            dao.save(
                session.copy(end = maxOf(session.start, clock.millis()), active = null, pause = 0)
            )
        }
        syncRest(context, db)
        checkEvents(context, db, clock)
    }

    // Commit the recovery intent with the data. A process death before the
    // acknowledgement repeats only idempotent preference and scheduler writes.
    private suspend fun recoverPreferences() {
        val state = dao.read()
        val profile = state.profile ?: return
        val light = profile.pendingLight ?: return
        context.preferences.edit { it[lightKey] = light }
        context.getSystemService(android.app.NotificationManager::class.java).cancelAll()
        syncRest(context, db)
        reminders(context, state.notifications.enabled)
        dao.save(profile.copy(pendingLight = null))
    }

    suspend fun backupSnapshot(): Snapshot {
        val snapshot = dao.read()
        val light =
            snapshot.profile?.pendingLight ?: (context.preferences.data.first()[lightKey] ?: false)
        return snapshot.copy(
            light = light,
            profiles = snapshot.profiles.map { it.copy(pendingLight = null) },
        )
    }

    suspend fun restore(data: Snapshot) {
        data.validate(LocalDate.now(clock))
        val today = LocalDate.now(clock).toEpochDay()
        val initial =
            data.profile
                ?: Profile(
                    firstDay = today,
                    setup =
                        if (data.sessions.isEmpty() && data.plans.isEmpty() && data.goals.isEmpty() && data.cardio.isEmpty())
                            "new"
                        else "later",
                )
        val known = data.exercises.map { it.id }.toSet()
        val missing = catalog.filterNot { it.id in known }
        dao.restore(
            data.copy(
                exercises = data.exercises + missing,
                sessions =
                    data.sessions.map {
                        if (it.pause > 0) it.copy(pause = 0, timerId = null, timerStart = null)
                        else it
                    },
                profiles = listOf(initial.copy(pendingLight = data.light)),
                weeks = data.weeks.ifEmpty { listOf(WeekGoal(today, data.weekly)) },
                schedule = data.schedule.ifEmpty { data.activeDays.map { it.slot(today) } },
            )
        )
        recoverPreferences()
    }
}

fun Snapshot.validate(today: LocalDate = LocalDate.now()) {
    val now = today.toEpochDay()
    require(days.all { it.minute == null || it.minute in 0..1439 })
    require(sessions.all { it.pause >= 0 })
    require(cardio.size <= 100_000 && cardio.distinctBy { it.id }.size == cardio.size && cardio.all { it.valid(today) })
    require(planUndo.distinctBy { it.id }.size == planUndo.size)
    require(planUndo.all { it.goal.valid() && it.goal.count >= 3 })
    val settings42 = options
    require(
        settings42.machines.all { (id, m) ->
            m.step in .01..100.0 &&
                exercises.any { it.id == id } &&
                exercises.any { it.id == m.base } &&
                m.name.isNotBlank()
        }
    )
    require(settings42.preferred.all { (base, id) -> settings42.machines[id]?.base == base })
    settings42.challenges.forEach { challenge(it) }
    require(profiles.size <= 1 && goals.size <= 1 && settings.size <= 1)
    require(
        profiles.all {
            it.id == 1 &&
                it.firstDay in 0..now &&
                it.setup in listOf("later", "done", "new") &&
                it.budget in 0..9999 &&
                it.available in 0..254
        }
    )
    require(weeks.all { it.fromDay in 0..now + 7 && it.amount in 1..14 })
    require(weights.all { it.day in 0..now && it.grams > 0 })
    require(
        schedule.all {
            it.since in 0..now &&
                (it.until == null || it.until in it.since..now) &&
                it.weekday in 1..7
        }
    )
    require(phases.count { it.status == ACTIVE } <= 1)
    require(
        phases.all { p ->
            p.since in 0..now &&
                p.mode in listOf(BUILD, LOSE) &&
                p.status in listOf(ACTIVE, PAUSED, DONE, ARCHIVED) &&
                p.count in 1..30 &&
                p.reps in 1..200 &&
                (p.focus == null || exercises.any { it.id == p.focus }) &&
                (p.goalKg == null || p.goalKg in .01..3000.0) &&
                (p.targetGrams == null || p.targetGrams > 0)
        }
    )
    require(
        decisions.all { d ->
            d.load in .01..3000.0 &&
                d.rows().size in 1..30 &&
                d.rows().all { it in 1..500 } &&
                exercises.any { it.id == d.exercise }
        }
    )
    val keys =
        listOf(
            exercises.map { it.id },
            plans.map { it.id },
            days.map { it.id },
            targets.map { it.id },
            sessions.map { it.id },
            moves.map { it.id },
            sets.map { it.id },
            logs.map { it.id },
            weights.map { it.day },
            weeks.map { it.fromDay },
            schedule.map { it.id },
            decisions.map { it.key },
            phases.map { it.id },
            moves.map { it.session to it.pos },
            targets.map { it.day to it.pos },
            sets.map { it.move to it.pos },
        )
    require(keys.all { it.size == it.toSet().size })
    val scheduledPlans = days.map { it.plan }.toSet()
    val populatedDays = targets.map { it.day }.toSet()
    require(plans.all { it.id in scheduledPlans })
    require(days.all { d -> d.id in populatedDays && plans.any { it.id == d.plan } })
    require(
        targets.all { t -> days.any { it.id == t.day } && exercises.any { it.id == t.exercise } }
    )
    val sessionById = sessions.associateBy { it.id }
    val moveById = moves.associateBy { it.id }
    val exercisesById = exercises.associateBy { it.id }
    val confirmedSessions =
        sets.filter { it.confirmed }.mapNotNull { moveById[it.move]?.session }.toSet()
    require(sessions.all { it.end == null || it.id in confirmedSessions })
    require(
        schedule
            .filter { it.until == null }
            .all { slot -> days.any { it.id == slot.dayId && it.weekday == slot.weekday } }
    )
    require(
        schedule.filter { it.until == null }.map { it.dayId }.let { it.size == it.toSet().size }
    )
    require(moves.all { it.session in sessionById && it.exercise in exercisesById })
    require(
        sets.all { row ->
            val move = moveById[row.move] ?: return@all false
            if (row.confirmed) !move.skipped else sessionById[move.session]?.end == null
        }
    )
    require(version == 4 && sessions.count { it.end == null } <= 1)
    require(
        sessions.all {
            it.name.isNotBlank() &&
                it.start > 0 &&
                if (it.end == null) it.active == 1 else it.active == null && it.end >= it.start
        }
    )
    require(exercises.all { it.name.isNotBlank() && it.gear in gearTypes && it.muscle in muscles })
    require(
        plans.all { it.name.isNotBlank() } &&
            days.all { it.weekday in 1..7 && it.name.isNotBlank() }
    )
    require(
        moves.all { it.goal.valid() && it.pos >= 0 } &&
            targets.all { it.goal.valid() && it.pos >= 0 }
    )
    require(
        sets.all {
            it.pos >= 0 &&
                (it.valid() || (!it.confirmed && it.kg == 0.0 && it.copy(kg = 1.0).valid()))
        }
    )
    require(goals.all { it.id == 1 && it.weekly in 1..14 })
    require(
        settings.all {
            it.id == 1 &&
                it.quietFrom in 0..23 &&
                it.quietTo in 0..23 &&
                it.limit in 1..6 &&
                it.minute in 0..1439
        }
    )
}

val backupFormat = Json { encodeDefaults = true }

fun Snapshot.backup() = backupFormat.encodeToString(this)

// Finish serialization and check the import path before opening the destination.
internal fun Snapshot.writeBackup(
    output: () -> java.io.OutputStream?,
    input: () -> java.io.InputStream?,
    afterClose: () -> Unit = {},
): Long {
    val json = backup()
    check(decodeBackup(json) == this)
    val bytes = json.toByteArray(Charsets.UTF_8)
    checkNotNull(output()).use { it.write(bytes) }
    afterClose()
    checkNotNull(input()).buffered().use { stream ->
        val buffer = ByteArray(8192)
        var offset = 0
        while (offset < bytes.size) {
            val count = stream.read(buffer)
            check(count > 0 && count <= bytes.size - offset)
            for (i in 0 until count) check(buffer[i] == bytes[offset + i])
            offset += count
        }
        check(stream.read() == -1)
    }
    return bytes.size.toLong()
}

fun decodeBackup(text: String): Snapshot {
    val tree = backupFormat.parseToJsonElement(text)
    require(tree is kotlinx.serialization.json.JsonObject)
    require(
        tree.keys.containsAll(
            listOf(
                "version",
                "sessions",
                "exercises",
                "moves",
                "sets",
                "days",
                "plans",
                "targets",
                "goals",
                "settings",
                "logs",
                "light",
            )
        )
    )
    val newFields = listOf("profiles", "phases", "weights", "weeks", "schedule", "decisions")
    val version = tree["version"].toString().toInt()
    require(version in 2..4)
    require(version == 4 || "cardio" !in tree)
    if (version >= 3) require(tree.keys.containsAll(newFields))
    else require(newFields.none { it in tree })
    val decoded = backupFormat.decodeFromJsonElement(Snapshot.serializer(), tree)
    require(decoded.profile?.pendingLight == null)
    // All exports encode defaults. Reject missing nested fields that would
    // otherwise silently regenerate IDs, timestamps or confirmation flags.
    require(
        backupFormat.parseToJsonElement(decoded.backup()).let { encoded ->
            encoded is kotlinx.serialization.json.JsonObject &&
                tree.all { (k, v) ->
                    val added =
                        when (k) {
                            "sessions" -> listOf("timerId", "timerStart")
                            "settings" -> listOf("extra")
                            "days" -> listOf("minute")
                            "plans" -> listOf("enabled")
                            else -> emptyList()
                        }
                    if (version < 4 && added.isNotEmpty())
                        JsonArray(
                            v.jsonArray.map { row ->
                                JsonObject(added.associateWith { JsonNull } + row.jsonObject)
                            }
                        ) == encoded[k]
                    else if (k == "cardio" && v == JsonArray(emptyList())) true
                    else encoded[k] == v
                }
        }
    )
    val settings = decoded.settings.map { it.takeLegacyPlanUndo() }
    val legacyUndo = settings.flatMap { it.second }
    require(decoded.planUndo.isEmpty() || legacyUndo.isEmpty() || decoded.planUndo == legacyUndo)
    return decoded.copy(
        version = 4,
        settings = settings.map { it.first },
        planUndo = decoded.planUndo.ifEmpty { legacyUndo },
    ).also { it.validate() }
}

fun Snapshot.csv() = buildString {
    appendLine("Datum;Training;Übung;Gerät;Satz;Typ;kg;Wdh;RIR")
    for (session in history) for (move in movesOf(session.id)) {
        val ex = exercise(move.exercise)
        for (row in setsOf(move.id).filter { it.confirmed }) {
            val cells =
                listOf(
                    session.start.date(),
                    session.name,
                    ex.name,
                    ex.gear,
                    row.pos + 1,
                    row.kind,
                    row.kg.toString().replace('.', ','),
                    row.reps,
                    row.rir ?: "",
                )
            appendLine(
                cells.joinToString(";") {
                    val value = it.toString().replace("\"", "\"\"")
                    val safe =
                        if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$value"
                        else value
                    "\"$safe\""
                }
            )
        }
    }
}
