package de.gymos

import androidx.room.*
import java.util.UUID
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

fun uid() = UUID.randomUUID().toString()

const val WORK = "Arbeit"
const val WARM = "Warm-up"
const val SUPER = "Supersatz"
val kinds = listOf(WORK, WARM, "Dropsatz", SUPER)

@Serializable
data class Target(
    val count: Int = 3,
    val low: Int = 8,
    val high: Int = 12,
    val seconds: Int = 90,
    val step: Double = 2.5,
) {
    fun valid() =
        count in 1..30 && low in 1..high && high <= 200 && seconds in 0..1800 && step in 0.01..100.0
}

@Serializable
@Entity
data class Exercise(
    val name: String,
    val muscle: String,
    val gear: String,
    val note: String = "",
    @PrimaryKey val id: String = uid(),
)

@Serializable
@Entity
data class WorkoutPlan(
    val name: String,
    @PrimaryKey val id: String = uid(),
    val enabled: Boolean? = null,
)

@Serializable
@Entity(
    foreignKeys = [ForeignKey(WorkoutPlan::class, ["id"], ["plan"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("plan")],
)
data class WorkoutPlanDay(
    val plan: String,
    val name: String,
    val weekday: Int,
    @PrimaryKey val id: String = uid(),
    val minute: Int? = null,
)

@Serializable
@Entity(
    foreignKeys =
        [
            ForeignKey(WorkoutPlanDay::class, ["id"], ["day"], onDelete = ForeignKey.CASCADE),
            ForeignKey(Exercise::class, ["id"], ["exercise"], onDelete = ForeignKey.RESTRICT),
        ],
    indices = [Index("day"), Index("exercise"), Index(value = ["day", "pos"], unique = true)],
)
data class WorkoutPlanExercise(
    val day: String,
    val exercise: String,
    val pos: Int,
    @Embedded val goal: Target = Target(),
    @PrimaryKey val id: String = uid(),
)

@Serializable
@Entity(indices = [Index(value = ["active"], unique = true)])
data class WorkoutSession(
    val name: String,
    val start: Long = System.currentTimeMillis(),
    val end: Long? = null,
    val note: String = "",
    val pause: Long = 0,
    val day: String? = null,
    val active: Int? = 1,
    @PrimaryKey val id: String = uid(),
    val timerId: String? = null,
    val timerStart: Long? = null,
)

@Serializable
@Entity(
    foreignKeys =
        [
            ForeignKey(WorkoutSession::class, ["id"], ["session"], onDelete = ForeignKey.CASCADE),
            ForeignKey(Exercise::class, ["id"], ["exercise"], onDelete = ForeignKey.RESTRICT),
        ],
    indices =
        [Index("session"), Index("exercise"), Index(value = ["session", "pos"], unique = true)],
)
data class WorkoutSessionExercise(
    val session: String,
    val exercise: String,
    val pos: Int,
    @Embedded val goal: Target,
    val skipped: Boolean = false,
    @PrimaryKey val id: String = uid(),
)

@Serializable
@Entity(
    foreignKeys =
        [
            ForeignKey(
                WorkoutSessionExercise::class,
                ["id"],
                ["move"],
                onDelete = ForeignKey.CASCADE,
            )
        ],
    indices = [Index("move"), Index(value = ["move", "pos"], unique = true)],
)
data class WorkoutSet(
    val move: String,
    val pos: Int,
    val kg: Double,
    val reps: Int,
    val rir: Int? = null,
    val kind: String = WORK,
    val confirmed: Boolean = false,
    @PrimaryKey val id: String = uid(),
)

@Serializable @Entity data class UserGoal(val weekly: Int = 3, @PrimaryKey val id: Int = 1)

@Serializable
@Entity
data class NotificationSettings(
    val enabled: Boolean = false,
    val minute: Int = 1080,
    val quietFrom: Int = 22,
    val quietTo: Int = 7,
    val limit: Int = 2,
    val rest: Boolean = true,
    @PrimaryKey val id: Int = 1,
    val extra: String? = null,
)

@Serializable
@Entity
data class NotificationLog(
    @PrimaryKey val id: String,
    val date: String,
    val sent: Long = System.currentTimeMillis(),
)

@Serializable
@Entity
data class Profile(
    @PrimaryKey val id: Int = 1,
    val firstDay: Long,
    val setup: String,
    val available: Int = 0,
    val budget: Int = 0,
    val showWeight: Boolean = true,
    val pendingLight: Boolean? = null,
)

@Serializable
@Entity
data class Phase(
    @PrimaryKey val id: String = uid(),
    val since: Long,
    val mode: String,
    val focus: String? = null,
    val goalKg: Double? = null,
    val count: Int = 3,
    val reps: Int = 10,
    val targetGrams: Int? = null,
    val status: String = ACTIVE,
)

@Serializable @Entity data class WeekGoal(@PrimaryKey val fromDay: Long, val amount: Int)

@Serializable @Entity data class Weighing(@PrimaryKey val day: Long, val grams: Int)

@Serializable
@Entity
data class Schedule(
    @PrimaryKey val id: String = uid(),
    val dayId: String,
    val name: String,
    val weekday: Int,
    val since: Long,
    val until: Long? = null,
)

@Serializable
@Entity
data class Decision(
    @PrimaryKey val key: String,
    val source: String,
    val phase: String?,
    val exercise: String,
    val day: String?,
    val load: Double,
    val repetitions: String,
    val created: Long,
    val rejected: Boolean = false,
    val resultSession: String? = null,
)

@Serializable
data class Snapshot(
    val exercises: List<Exercise> = emptyList(),
    val plans: List<WorkoutPlan> = emptyList(),
    val days: List<WorkoutPlanDay> = emptyList(),
    val targets: List<WorkoutPlanExercise> = emptyList(),
    val sessions: List<WorkoutSession> = emptyList(),
    val moves: List<WorkoutSessionExercise> = emptyList(),
    val sets: List<WorkoutSet> = emptyList(),
    val goals: List<UserGoal> = emptyList(),
    val settings: List<NotificationSettings> = emptyList(),
    val logs: List<NotificationLog> = emptyList(),
    val profiles: List<Profile> = emptyList(),
    val phases: List<Phase> = emptyList(),
    val weeks: List<WeekGoal> = emptyList(),
    val weights: List<Weighing> = emptyList(),
    val schedule: List<Schedule> = emptyList(),
    val decisions: List<Decision> = emptyList(),
    val version: Int = 4,
    val light: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val planUndo: List<WorkoutPlanExercise> = emptyList(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val cardio: List<CardioSession> = emptyList(),
) {
    // Derived caches are per immutable snapshot, lazy, and outside the serialized constructor.
    private val indexedLive by lazy { sessions.singleOrNull { it.end == null } }
    private val indexedHistory by lazy { sessions.filter { it.end != null }.sortedByDescending { it.start } }
    private val exerciseById by lazy {
        buildMap<String, Exercise> { exercises.forEach { row -> if (!containsKey(row.id)) put(row.id, row) } }
    }
    private val movesBySession by lazy { moves.groupBy { it.session }.mapValues { (_, rows) -> rows.sortedBy { it.pos } } }
    private val setsByMove by lazy { sets.groupBy { it.move }.mapValues { (_, rows) -> rows.sortedBy { it.pos } } }
    private val targetsByDay by lazy { targets.groupBy { it.day }.mapValues { (_, rows) -> rows.sortedBy { it.pos } } }

    val live get() = indexedLive
    val history get() = indexedHistory

    val weekly
        get() = goals.firstOrNull()?.weekly ?: 3

    val notifications
        get() = settings.firstOrNull() ?: NotificationSettings()

    fun exercise(id: String) = exerciseById[id] ?: throw NoSuchElementException("Exercise not found")
    fun movesOf(id: String) = movesBySession[id].orEmpty()
    fun setsOf(id: String) = setsByMove[id].orEmpty()
    fun targetsOf(id: String) = targetsByDay[id].orEmpty()
}
