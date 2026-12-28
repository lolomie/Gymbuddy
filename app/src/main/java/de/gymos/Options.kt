package de.gymos

import androidx.room.withTransaction
import kotlinx.serialization.*

@Serializable
data class Options(
    val gears: Set<String> = emptySet(),
    val checkins: Map<String, String> = emptyMap(),
    val systemTheme: Boolean = false,
    val haptic: Boolean = true,
    val service: String = "",
    val vision: String = "",
    val reviewDay: Long? = null,
    val style: String = "Direkt",
    val previousTargets: List<WorkoutPlanExercise> = emptyList(),
    val intensity: String = "Normal",
    val memory: Boolean = true,
    val seen: Map<String, List<String>> = emptyMap(),
    val taste: Map<String, Int> = emptyMap(),
    val motivationAlerts: Boolean = false,
    val experience: String = "",
    val topic: String = "",
    val fitness: Boolean = false,
    val machines: Map<String, Machine> = emptyMap(),
    val preferred: Map<String, String> = emptyMap(),
    val undoKeys: Set<String> = emptySet(),
    val tone: Boolean = false,
    val ongoing: Boolean = false,
    val music: String = "",
    val foodLink: String = "",
    val nutrition: Boolean = false,
    val meals: Map<String, String> = emptyMap(),
    val streak: Boolean = true,
    val quotes: Boolean = true,
    val animation: Boolean = true,
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val starred: Set<String> = emptySet(),
    val restWeeks: Set<Long> = emptySet(),
    val challenges: List<String> = emptyList(),
)

val Snapshot.options
    get() = notifications.extra?.let { backupFormat.decodeFromString<Options>(it) } ?: Options()
val Snapshot.activeDays
    get() = days.filter { d -> plans.none { it.id == d.plan && it.enabled == false } }

suspend fun Store.changeOptions(edit: (Options) -> Options) {
    db.withTransaction {
        val s = dao.read()
        dao.save(s.notifications.copy(extra = backupFormat.encodeToString(edit(s.options))))
    }
}
