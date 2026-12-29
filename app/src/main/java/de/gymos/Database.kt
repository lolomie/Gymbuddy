package de.gymos

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.*

@Database(
    entities =
        [
            Exercise::class,
            WorkoutPlan::class,
            WorkoutPlanDay::class,
            WorkoutPlanExercise::class,
            WorkoutSession::class,
            WorkoutSessionExercise::class,
            WorkoutSet::class,
            UserGoal::class,
            NotificationSettings::class,
            NotificationLog::class,
            Profile::class,
            Phase::class,
            WeekGoal::class,
            Weighing::class,
            Schedule::class,
            Decision::class,
            PlanUndo::class,
            CardioSession::class,
        ],
    version = 6,
    exportSchema = true,
)
abstract class GymDatabase : RoomDatabase() {
    abstract fun dao(): GymDao

    fun observe(): Flow<Snapshot> =
        invalidationTracker
            .createFlow(
                "Exercise",
                "WorkoutPlan",
                "WorkoutPlanDay",
                "WorkoutPlanExercise",
                "WorkoutSession",
                "WorkoutSessionExercise",
                "WorkoutSet",
                "UserGoal",
                "NotificationSettings",
                "NotificationLog",
                "Profile",
                "Phase",
                "WeekGoal",
                "Weighing",
                "Schedule",
                "Decision",
                "PlanUndo",
                "CardioSession",
            )
            .map { dao().read() }
}

val migration12 =
    object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE Exercise ADD COLUMN note TEXT NOT NULL DEFAULT ''")
        }
    }

val migration23 =
    object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE Profile (`id` INTEGER NOT NULL, `firstDay` INTEGER NOT NULL, `setup` TEXT NOT NULL, `available` INTEGER NOT NULL, `budget` INTEGER NOT NULL, `showWeight` INTEGER NOT NULL, `pendingLight` INTEGER, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE Phase (`id` TEXT NOT NULL, `since` INTEGER NOT NULL, `mode` TEXT NOT NULL, `focus` TEXT, `goalKg` REAL, `count` INTEGER NOT NULL, `reps` INTEGER NOT NULL, `targetGrams` INTEGER, `status` TEXT NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE WeekGoal (`fromDay` INTEGER NOT NULL, `amount` INTEGER NOT NULL, PRIMARY KEY(`fromDay`))"
            )
            db.execSQL(
                "CREATE TABLE Weighing (`day` INTEGER NOT NULL, `grams` INTEGER NOT NULL, PRIMARY KEY(`day`))"
            )
            db.execSQL(
                "CREATE TABLE Schedule (`id` TEXT NOT NULL, `dayId` TEXT NOT NULL, `name` TEXT NOT NULL, `weekday` INTEGER NOT NULL, `since` INTEGER NOT NULL, `until` INTEGER, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE Decision (`key` TEXT NOT NULL, `source` TEXT NOT NULL, `phase` TEXT, `exercise` TEXT NOT NULL, `day` TEXT, `load` REAL NOT NULL, `repetitions` TEXT NOT NULL, `created` INTEGER NOT NULL, `rejected` INTEGER NOT NULL, `resultSession` TEXT, PRIMARY KEY(`key`))"
            )
        }
    }

val migration34 = object : Migration(3,4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE WorkoutSession ADD COLUMN timerId TEXT")
        db.execSQL("ALTER TABLE WorkoutSession ADD COLUMN timerStart INTEGER")
        db.execSQL("ALTER TABLE NotificationSettings ADD COLUMN extra TEXT")
        db.execSQL("ALTER TABLE WorkoutPlan ADD COLUMN enabled INTEGER")
        db.execSQL("ALTER TABLE WorkoutPlanDay ADD COLUMN minute INTEGER")
    }
}

@Entity
data class PlanUndo(val targets: String, @PrimaryKey val id: Int = 1)

// Shared by the database upgrade and imports of old version-4 backups.
internal fun NotificationSettings.takeLegacyPlanUndo(): Pair<NotificationSettings, List<WorkoutPlanExercise>> {
    val json = extra?.let { backupFormat.parseToJsonElement(it).jsonObject } ?: return this to emptyList()
    val legacy = json["previousTargets"] ?: return this to emptyList()
    return copy(extra = JsonObject(json - "previousTargets").toString()) to
        backupFormat.decodeFromJsonElement<List<WorkoutPlanExercise>>(legacy)
}

val migration45 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE PlanUndo (`targets` TEXT NOT NULL, `id` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        val settings = db.query("SELECT extra FROM NotificationSettings WHERE id = 1").use {
            if (it.moveToFirst()) NotificationSettings(extra = it.getString(0)) else null
        }
        val (clean, legacy) = settings?.takeLegacyPlanUndo() ?: return
        if (legacy.isNotEmpty()) {
            db.execSQL("INSERT INTO PlanUndo (id, targets) VALUES (1, ?)", arrayOf(backupFormat.encodeToString(legacy)))
        }
        if (clean != settings) {
            db.execSQL("UPDATE NotificationSettings SET extra = ? WHERE id = 1", arrayOf(clean.extra))
        }
    }
}

val migration56 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE CardioSession (`day` INTEGER NOT NULL, `modality` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `distanceMeters` INTEGER, `intensity` INTEGER, `note` TEXT NOT NULL, `id` TEXT NOT NULL, PRIMARY KEY(`id`))")
    }
}

@Dao
abstract class GymDao {
    @Query("SELECT * FROM CardioSession ORDER BY day DESC, id ASC") abstract suspend fun cardio(): List<CardioSession>
    @Upsert abstract suspend fun save(row: CardioSession)
    @Insert abstract suspend fun insertCardio(rows: List<CardioSession>)
    @Query("DELETE FROM CardioSession WHERE id=:id") abstract suspend fun deleteCardio(id: String)
    @Query("DELETE FROM CardioSession") abstract suspend fun clearCardio()

    @Query("SELECT * FROM WorkoutSession WHERE active=1 LIMIT 1") abstract suspend fun liveSession(): WorkoutSession?
    @Query("SELECT * FROM Profile") abstract suspend fun profiles(): List<Profile>

    @Upsert abstract suspend fun save(row: Profile)

    @Insert abstract suspend fun insertProfile(rows: List<Profile>)

    @Query("DELETE FROM Profile") abstract suspend fun clearProfile()

    @Query("SELECT * FROM Phase") abstract suspend fun phases(): List<Phase>

    @Upsert abstract suspend fun save(row: Phase)

    @Insert abstract suspend fun insertPhase(rows: List<Phase>)

    @Query("DELETE FROM Phase") abstract suspend fun clearPhase()

    @Query("SELECT * FROM WeekGoal") abstract suspend fun weeks(): List<WeekGoal>

    @Upsert abstract suspend fun save(row: WeekGoal)

    @Insert abstract suspend fun insertWeekGoal(rows: List<WeekGoal>)

    @Query("DELETE FROM WeekGoal") abstract suspend fun clearWeekGoal()

    @Query("SELECT * FROM Weighing") abstract suspend fun weights(): List<Weighing>

    @Upsert abstract suspend fun save(row: Weighing)

    @Insert abstract suspend fun insertWeighing(rows: List<Weighing>)

    @Query("DELETE FROM Weighing") abstract suspend fun clearWeighing()

    @Query("SELECT * FROM Schedule") abstract suspend fun schedule(): List<Schedule>

    @Upsert abstract suspend fun save(row: Schedule)

    @Insert abstract suspend fun insertSchedule(rows: List<Schedule>)

    @Query("DELETE FROM Schedule") abstract suspend fun clearSchedule()

    @Query("SELECT * FROM Decision") abstract suspend fun decisions(): List<Decision>

    @Upsert abstract suspend fun save(row: Decision)

    @Insert abstract suspend fun insertDecision(rows: List<Decision>)

    @Query("DELETE FROM Decision") abstract suspend fun clearDecision()

    @Delete abstract suspend fun delete(row: Weighing)

    @Query("DELETE FROM WeekGoal WHERE fromDay >= :day") abstract suspend fun clearFuture(day: Long)

    @Query("SELECT * FROM Exercise") abstract suspend fun exercises(): List<Exercise>

    @Upsert abstract suspend fun save(row: Exercise)

    @Insert abstract suspend fun insertExercise(rows: List<Exercise>)

    @Query("SELECT * FROM WorkoutPlan") abstract suspend fun plans(): List<WorkoutPlan>

    @Upsert abstract suspend fun save(row: WorkoutPlan)

    @Insert abstract suspend fun insertWorkoutPlan(rows: List<WorkoutPlan>)

    @Query("SELECT * FROM WorkoutPlanDay") abstract suspend fun days(): List<WorkoutPlanDay>

    @Upsert abstract suspend fun save(row: WorkoutPlanDay)

    @Insert abstract suspend fun insertWorkoutPlanDay(rows: List<WorkoutPlanDay>)

    @Query("SELECT * FROM WorkoutPlanExercise")
    abstract suspend fun targets(): List<WorkoutPlanExercise>

    @Upsert abstract suspend fun save(row: WorkoutPlanExercise)

    @Insert abstract suspend fun insertWorkoutPlanExercise(rows: List<WorkoutPlanExercise>)

    @Query("SELECT * FROM WorkoutSession") abstract suspend fun sessions(): List<WorkoutSession>

    @Upsert abstract suspend fun save(row: WorkoutSession)

    @Insert abstract suspend fun insertWorkoutSession(rows: List<WorkoutSession>)

    @Query("SELECT * FROM WorkoutSessionExercise")
    abstract suspend fun moves(): List<WorkoutSessionExercise>

    @Upsert abstract suspend fun save(row: WorkoutSessionExercise)

    @Insert abstract suspend fun insertWorkoutSessionExercise(rows: List<WorkoutSessionExercise>)

    @Query("SELECT * FROM WorkoutSet") abstract suspend fun sets(): List<WorkoutSet>

    @Upsert abstract suspend fun save(row: WorkoutSet)

    @Insert abstract suspend fun insertWorkoutSet(rows: List<WorkoutSet>)

    @Query("SELECT * FROM UserGoal") abstract suspend fun goals(): List<UserGoal>

    @Upsert abstract suspend fun save(row: UserGoal)

    @Insert abstract suspend fun insertUserGoal(rows: List<UserGoal>)

    @Query("SELECT * FROM NotificationSettings")
    abstract suspend fun settings(): List<NotificationSettings>

    @Upsert abstract suspend fun save(row: NotificationSettings)

    @Insert abstract suspend fun insertNotificationSettings(rows: List<NotificationSettings>)

    @Query("SELECT * FROM NotificationLog") abstract suspend fun logs(): List<NotificationLog>

    @Insert abstract suspend fun insertNotificationLog(rows: List<NotificationLog>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun claim(log: NotificationLog): Long

    @Delete abstract suspend fun delete(row: WorkoutSession)

    @Delete abstract suspend fun delete(row: WorkoutPlan)

    @Delete abstract suspend fun delete(row: WorkoutSessionExercise)

    @Delete abstract suspend fun delete(row: WorkoutSet)
    @Delete abstract suspend fun delete(row: Decision)

    @Query("DELETE FROM WorkoutPlanDay WHERE `plan` = :id")
    abstract suspend fun clearDays(id: String)

    @Query("DELETE FROM Exercise") abstract suspend fun clearExercise()

    @Query("DELETE FROM WorkoutPlan") abstract suspend fun clearWorkoutPlan()

    @Query("DELETE FROM WorkoutSession") abstract suspend fun clearWorkoutSession()

    @Query("DELETE FROM UserGoal") abstract suspend fun clearUserGoal()

    @Query("DELETE FROM NotificationSettings") abstract suspend fun clearNotificationSettings()

    @Query("DELETE FROM NotificationLog") abstract suspend fun clearNotificationLog()

    @Query("SELECT * FROM PlanUndo WHERE id = 1")
    abstract suspend fun planUndo(): PlanUndo?

    @Upsert abstract suspend fun save(row: PlanUndo)

    @Query("DELETE FROM PlanUndo")
    abstract suspend fun clearPlanUndo()

    open suspend fun savePlanUndo(targets: List<WorkoutPlanExercise>) {
        if (targets.isEmpty()) clearPlanUndo()
        else save(PlanUndo(backupFormat.encodeToString(targets)))
    }

    @Transaction
    open suspend fun read() =
        Snapshot(
            exercises = exercises(),
            plans = plans(),
            days = days(),
            targets = targets(),
            sessions = sessions(),
            moves = moves(),
            sets = sets(),
            goals = goals(),
            settings = settings(),
            logs = logs(),
            profiles = profiles(),
            phases = phases(),
            weeks = weeks(),
            weights = weights(),
            schedule = schedule(),
            decisions = decisions(),
            planUndo = planUndo()?.let { backupFormat.decodeFromString<List<WorkoutPlanExercise>>(it.targets) }.orEmpty(),
            cardio = cardio(),
        )

    @Transaction
    open suspend fun restore(data: Snapshot) {
        data.validate()
        clearWorkoutSession()
        clearWorkoutPlan()
        clearExercise()
        clearUserGoal()
        clearNotificationSettings()
        clearNotificationLog()
        clearProfile()
        clearPhase()
        clearWeekGoal()
        clearWeighing()
        clearSchedule()
        clearDecision()
        clearPlanUndo()
        clearCardio()

        insertCardio(data.cardio)
        insertProfile(data.profiles)
        insertPhase(data.phases)
        insertWeekGoal(data.weeks)
        insertWeighing(data.weights)
        insertSchedule(data.schedule)
        insertDecision(data.decisions)

        insertExercise(data.exercises)
        insertWorkoutPlan(data.plans)
        insertWorkoutPlanDay(data.days)
        insertWorkoutPlanExercise(data.targets)
        insertWorkoutSession(data.sessions)
        insertWorkoutSessionExercise(data.moves)
        insertWorkoutSet(data.sets)
        insertUserGoal(data.goals)
        insertNotificationSettings(data.settings)
        insertNotificationLog(data.logs)
        savePlanUndo(data.planUndo)
    }
}
