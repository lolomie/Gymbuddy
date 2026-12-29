package de.gymos

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable
import java.time.LocalDate

internal enum class CardioModality(val key: String, val label: String, val usesDistance: Boolean) {
    WALK("walk","Spazieren",true), RUN("run","Laufen",true), CYCLE("cycle","Radfahren",true),
    ELLIPTICAL("elliptical","Crosstrainer",true), ROW("row","Rudern",true), SWIM("swim","Schwimmen",true),
    STAIRS("stairs","Treppensteigen",false), OTHER("other","Sonstiges",false);
    companion object { fun fromKey(key:String)=entries.firstOrNull { it.key == key } }
}
@Serializable @Entity
data class CardioSession(
    val day: Long,
    val modality: String,
    val minutes: Int,
    val distanceMeters: Int? = null,
    val intensity: Int? = null,
    val note: String = "",
    @PrimaryKey val id: String = uid(),
) {
    fun valid(today: LocalDate = LocalDate.now()): Boolean {
        val type = CardioModality.fromKey(modality) ?: return false
        return day in 0..today.toEpochDay() && minutes in 1..1440 &&
            (distanceMeters == null || type.usesDistance && distanceMeters in 1..1_000_000) &&
            (intensity == null || intensity in 1..10) && note.length <= 500 &&
            note.none { it.isISOControl() && it !in listOf('\n','\t') } &&
            id.length in 1..100 && id.isNotBlank() && id.none { it.isISOControl() }
    }
}
/** Independent CSV; existing strength export retains its exact format. */
fun Snapshot.cardioCsv() = buildString {
    fun cell(value: Any?): String {
        val s = (value?.toString() ?: "").replace("\"", "\"\"")
        val safe = if (s.firstOrNull()?.isISOControl() == true || s.trimStart().firstOrNull() in listOf('=','+','-','@')) "'$s" else s
        return "\"$safe\""
    }
    appendLine("Datum;Art;Dauer_min;Distanz_m;Intensität_1_10;Notiz")
    cardio.sortedWith(compareByDescending<CardioSession> { it.day }.thenBy { it.id }).forEach { c ->
        appendLine(listOf(LocalDate.ofEpochDay(c.day),c.modality,c.minutes,c.distanceMeters,c.intensity,c.note).joinToString(";") { cell(it) })
    }
}
