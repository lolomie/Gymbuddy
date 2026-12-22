package de.gymos

import java.io.InputStream
import kotlinx.serialization.*
import kotlinx.serialization.json.*

const val PLAN_FORMAT = "gymos.training-plan"
const val FILE_LIMIT = 196608

@Serializable
data class PlanFile(
    val format: String,
    val schemaVersion: Int,
    val name: String,
    val days: List<FileDay>,
)

@Serializable
data class FileDay(
    val name: String,
    val weekday: Int,
    val minute: Int? = null,
    val exercises: List<FileMove>,
)

@Serializable
data class FileMove(
    val id: String? = null,
    val name: String? = null,
    val gear: String? = null,
    val goal: Target,
)

val transferJson = Json {
    explicitNulls = false
    encodeDefaults = true
}

fun String.normal() = trim().lowercase().replace(Regex("\\s+"), " ")

fun InputStream.readTransfer(): String = use {
    val result = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(result.size() + n <= FILE_LIMIT) { "Datei größer als 192 KiB." }
        result.write(buffer, 0, n)
    }
    result.toByteArray().decodeToString(throwOnInvalidSequence = true)
}

fun checkedJson(raw: String): JsonObject {
    require(raw.length <= FILE_LIMIT && raw.toByteArray().size <= FILE_LIMIT) { "Maximal 192 KiB." }
    val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
    val keys = mutableListOf<MutableSet<String>>()
    var i = 0
    while (i < text.length) {
        when (text[i]) {
            '{',
            '[' -> {
                require(keys.size < 12) { "Zu tief verschachtelt." }
                keys.add(mutableSetOf())
            }
            '}',
            ']' -> {
                require(keys.isNotEmpty()) { "Klammerfehler." }
                keys.removeAt(keys.lastIndex)
            }
            '"' -> {
                val start = i++
                while (i < text.length && text[i] != '"') {
                    if (text[i] == '\\') i++
                    i++
                }
                require(i < text.length) { "Text nicht geschlossen." }
                var j = i + 1
                while (j < text.length && text[j].isWhitespace()) j++
                if (text.getOrNull(j) == ':')
                    require(
                        keys
                            .lastOrNull()
                            ?.add(Json.decodeFromString(text.substring(start, i + 1))) == true
                    ) {
                        "Doppeltes Feld."
                    }
            }
        }
        i++
    }
    return Json.parseToJsonElement(text).jsonObject
}

fun parsePlan(raw: String): PlanFile {
    val root = checkedJson(raw)
    require(
        root["format"] == JsonPrimitive(PLAN_FORMAT) && root["schemaVersion"] == JsonPrimitive(1)
    ) {
        "Erwartet wird ein Einzelplan v1. Backups gehören in die Einstellungen."
    }
    fun JsonObject.checkFields(path: String, fields: String) {
        for (f in fields.split(" ")) require(this[f] != null && this[f] != JsonNull) {
            "$path.$f fehlt."
        }
        require(values.none { it == JsonNull }) { "$path enthält null." }
    }
    root.checkFields("Plan", "days name")
    root.getValue("days").jsonArray.forEachIndexed { i, d ->
        val path = "days[$i]"
        d.jsonObject.checkFields(path, "exercises name weekday")
        d.jsonObject.getValue("exercises").jsonArray.forEachIndexed { j, e ->
            val move = "$path.exercises[$j]"
            e.jsonObject.checkFields(move, "goal")
            e.jsonObject
                .getValue("goal")
                .jsonObject
                .checkFields("$move.goal", "count low high seconds step")
        }
    }
    val p = Json.decodeFromJsonElement<PlanFile>(root)
    fun sameTypes(actual: JsonElement, expected: JsonElement): Boolean =
        when {
            actual is JsonPrimitive && expected is JsonPrimitive ->
                actual.isString == expected.isString
            actual is JsonObject && expected is JsonObject ->
                actual.keys == expected.keys &&
                    actual.all { (k, v) -> sameTypes(v, expected.getValue(k)) }
            actual is JsonArray && expected is JsonArray ->
                actual.size == expected.size &&
                    actual.indices.all { sameTypes(actual[it], expected[it]) }
            else -> false
        }
    require(sameTypes(root, transferJson.encodeToJsonElement(p))) {
        "Zahlen ohne Anführungszeichen angeben."
    }
    fun valid(s: String?) =
        s != null && s.isNotBlank() && s.length <= 100 && s.none { it.isISOControl() }
    require(valid(p.name) && p.days.size in 1..14) { "Planname oder Anzahl der Tage ungültig." }
    val days = mutableSetOf<Pair<Int, String>>()
    p.days.forEachIndexed { i, d ->
        require(
            valid(d.name) &&
                d.weekday in 1..7 &&
                (d.minute == null || d.minute in 0..1439) &&
                d.exercises.size in 1..32 &&
                days.add(d.weekday to d.name.normal())
        ) {
            "days[$i] ungültig oder doppelt."
        }
        val moves = mutableSetOf<String>()
        d.exercises.forEachIndexed { j, m ->
            require(
                (m.id == null || valid(m.id)) &&
                    (m.name == null || valid(m.name)) &&
                    (m.gear == null || m.gear in gearTypes) &&
                    (m.id != null || m.name != null && m.gear != null) &&
                    m.goal.valid() &&
                    moves.add(m.id ?: m.name!!.normal() + "/" + m.gear)
            ) {
                "days[$i].exercises[$j] · Gerät, Übung oder Satzziel prüfen."
            }
        }
    }
    return p
}

fun FileMove.matches(list: List<Exercise>): List<Exercise> {
    val exact = list.find { it.id == id }
    if (exact != null)
        return listOf(exact).filter {
            (gear == null || it.gear == gear) && (name == null || it.matchesName(name))
        }
    return list.filter { it.gear == gear && name != null && it.matchesName(name) }
}

fun Exercise.matchesName(text: String) =
    name.normal() == text.normal() || aliases(id).any { it.normal() == text.normal() }

fun PlanDraft.file(data: Snapshot) =
    PlanFile(
        PLAN_FORMAT,
        1,
        plan.name,
        days
            .sortedBy { it.day.weekday }
            .map { d ->
                FileDay(
                    d.day.name,
                    d.day.weekday,
                    d.day.minute,
                    d.items.map { m ->
                        data.exercise(m.exercise).let { FileMove(it.id, it.name, it.gear, m.goal) }
                    },
                )
            },
    )

fun PlanFile.draftWith(mapping: Map<FileMove, Exercise>): PlanDraft {
    val plan = WorkoutPlan(name.trim(), enabled = false)
    return PlanDraft(
        plan,
        days.map { d ->
            val day = WorkoutPlanDay(plan.id, d.name.trim(), d.weekday, minute = d.minute)
            val items =
                d.exercises.mapIndexed { i, m ->
                    WorkoutPlanExercise(day.id, mapping.getValue(m).id, i, m.goal)
                }
            require(items.distinctBy { it.exercise }.size == items.size) {
                "Doppelte Übung in ${day.name}."
            }
            DayDraft(day, items)
        },
    )
}

fun PlanFile.signature() =
    copy(name = name.normal(), days = days.map { d -> d.copy(name = d.name.normal()) })
