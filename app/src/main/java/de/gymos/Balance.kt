package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.*

data class Balance(
    val planned: Map<String, Int>,
    val actual: Map<String, Int>,
    val secondary: Map<String, Int>,
)

fun Analysis.balance(): Balance {
    val ex = data.exercises.associateBy { it.id }
    val plan =
        data.activeDays
            .flatMap { data.targetsOf(it.id) }
            .groupBy { ex.getValue(it.exercise).muscle }
            .mapValues { it.value.sumOf { r -> r.goal.count } }
    val work =
        efforts
            .filter { it.day.monday() == week }
            .flatMap { e ->
                e.work.map { ex.getValue(data.options.machines[e.exercise]?.base ?: e.exercise) }
            }
    return Balance(
        plan,
        work.groupingBy { it.muscle }.eachCount(),
        work
            .flatMap { e ->
                e.secondary().orEmpty().split(", ").distinct().filter {
                    it.isNotBlank() && it != e.muscle
                }
            }
            .groupingBy { it }
            .eachCount(),
    )
}

@Composable
fun MuscleMap(a: Analysis, close: () -> Unit) {
    val b = remember(a) { a.balance() }
    Sheet("Muskelgruppen", close) {
        Label("Diese Woche · Arbeitssätze")
        Panel {
            val accent = Accent
            val base = Line
            Canvas(Modifier.fillMaxWidth().height(202.dp)) {
                val u = size.height / 200f
                for (back in listOf(false, true)) {
                    val x = size.width * (if (back) .73f else .27f)
                    drawCircle(base, 11 * u, Offset(x, 14 * u))
                    for (side in listOf(-1, 1)) {
                        fun part(index: Int, vararg p: Int) {
                            val path = Path()
                            for (i in p.indices step 2) {
                                val dx = x + side * u * p[i]
                                val dy = u * p[i + 1]
                                if (i == 0) path.moveTo(dx, dy) else path.lineTo(dx, dy)
                            }
                            path.close()
                            drawPath(
                                path,
                                if ((b.actual[muscles.getOrNull(index)] ?: 0) > 0) accent else base,
                            )
                        }
                        part(-1, 0, 20, 6, 20, 9, 32, 0, 32)
                        part(2, 13, 31, 26, 34, 32, 44, 23, 48)
                        if (back) part(1, 1, 29, 20, 35, 21, 53, 13, 77, 1, 68)
                        else part(0, 1, 31, 15, 34, 21, 50, 12, 56, 1, 53)
                        part(if (back) -1 else 9, 1, 56, 16, 59, 12, 83, 1, 88)
                        part(if (back) 4 else 3, 24, 50, 32, 46, 35, 69, 28, 72)
                        part(-1, 28, 74, 35, 71, 41, 98, 36, 101)
                        part(if (back) 7 else -1, 1, 87, 14, 81, 20, 100, 2, 106)
                        part(if (back) 6 else 5, 2, 108, 20, 102, 18, 129, 14, 141, 7, 140)
                        part(if (back) 8 else -1, 7, 143, 15, 144, 18, 155, 14, 181, 9, 182)
                        part(-1, 9, 184, 15, 183, 19, 194, 8, 194)
                    }
                }
            }
            Hint("Vorderseite                         Rückseite")
        }
        Label("Bestätigt / geplant")
        val keys = muscles.filter { it in b.actual || it in b.planned }
        if (keys.isEmpty()) Hint("Noch keine geplanten oder bestätigten Sätze.")
        keys.forEach { key ->
            val count = b.actual[key] ?: 0
            val target = b.planned[key]
            Row {
                Text(key, Modifier.weight(1f))
                Text("$count / " + (target ?: "–"), color = Accent)
            }
            if (target != null) Track(count.toFloat() / target)
        }
        if (b.secondary.isNotEmpty()) {
            Label("Nebenbeteiligung · separat")
            Hint(b.secondary.entries.joinToString { "${it.key} ${it.value}" })
        }
    }
}
