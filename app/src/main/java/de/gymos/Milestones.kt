package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.*

val LocalMotion = staticCompositionLocalOf { true }

fun Analysis.volumeOn(date: LocalDate) = efforts.filter { it.day == date }.sumOf { it.volume }

fun Double.tonnes() = (this / 1000).fmt() + " t"

fun Analysis.runWeeks(): Pair<Int, Int> {
    val start = data.weeks.minOfOrNull { it.fromDay }?.calendar()?.monday() ?: return 0 to 0
    var best = 0
    var current = 0
    var date = start
    val counts = history.groupingBy { it.start.date(zone).monday() }.eachCount()
    while (!date.isAfter(week)) {
        val goal = data.goalAt(minOf(today, date.plusDays(6)))
        if (goal != null && (counts[date] ?: 0) >= goal) current++
        else if (
            date < week &&
                date.toEpochDay() !in data.options.restWeeks &&
                date >= data.weeks.minOf { it.fromDay }.calendar()
        )
            current = 0
        best = maxOf(current, best)
        date = date.plusWeeks(1)
    }
    return current to best
}

@Composable
fun Momentum(stats: Analysis, vm: GymViewModel) {

    val d = stats.data
    if (d.options.streak) {
        val (current, best) = remember(stats) { stats.runWeeks() }
        val paused = stats.week.toEpochDay() in d.options.restWeeks
        Panel {
            Label("Wochen mit erreichtem Ziel")
            if (best > 0) Heading("$current in Folge · Bestwert $best", 23)
            Toggle("Erholungswoche", paused) { on ->
                vm.runAction {
                    changeOptions {
                        val w = stats.week.toEpochDay()
                        it.copy(restWeeks = if (on) it.restWeeks + w else it.restWeeks - w)
                    }
                }
            }
        }
    }
}

data class Comparison(val image: Int, val title: String, val note: String)

fun comparison(kg: Double): Comparison? {
    if (!kg.isFinite() || kg <= 0) return null
    val (image, unit, names) =
        when {
            kg < 200 -> Triple(R.drawable.plate, 20, "Hantelscheibe" to "Hantelscheiben")
            kg < 1500 -> Triple(R.drawable.moto, 200, "Motorrad" to "Motorräder")
            kg < 10000 -> Triple(R.drawable.coupe, 1500, "Auto" to "Autos")
            kg >= 40000 -> Triple(R.drawable.freight, 40000, "Sattelzug" to "Sattelzüge")
            else -> Triple(R.drawable.jet, 10000, "Businessjet" to "Businessjets")
        }
    val ratio = kotlin.math.round(kg / unit * 10) / 10
    val title =
        when (ratio) {
            0.0 -> "Ein Teil des Gewichts einer Hantelscheibe"
            1.0 -> if (unit == 20) "Etwa eine Hantelscheibe" else "Etwa ein " + names.first
            else -> "Etwa " + ratio.fmt() + " " + names.second
        }
    return Comparison(
        image,
        title,
        "Richtwert je " + names.first + " · " + unit.toDouble().fmt() + " kg",
    )
}

@Composable
fun DayResult(stats: Analysis, session: WorkoutSession, vm: GymViewModel) {
    val date = session.start.date(stats.zone)
    val total = stats.volumeOn(date)
    val rows = stats.efforts.filter { it.session.id == session.id }.flatMap { it.work }
    val multiple = stats.history.count { it.start.date(stats.zone) == date } > 1
    val review = remember(stats, session) { stats.reviewCompleted(session) }
    var showDetails by rememberSaveable(session.id) { mutableStateOf(false) }
    val motion = LocalMotion.current
    val entrance =
        remember(session.id) { androidx.compose.animation.core.Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(session.id) {
        entrance.animateTo(1f, androidx.compose.animation.core.tween(360))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Label(session.name + " · " + date.short()) }
            ProgressCard(stats, date, vm)
        }

        if (total > 0) {
            Text(
                total.fmt() + " kg",
                fontSize = 48.sp,
                lineHeight = 48.sp,
                fontWeight = FontWeight.Black,
                color = Accent,
            )
            Hint(
                (if (date == stats.today) "Heute" else date.short()) + " · kumuliertes Tagesvolumen"
            )
        } else Hint(date.short() + " · Kein messbares Arbeitsvolumen")
        review?.let { r ->
            Hint("Diese Einheit · ${r.volume.fmt()} kg · ${r.sets} ${if (r.sets == 1) "Arbeitssatz" else "Arbeitssätze"} · ${r.reps} Wdh.")
            HorizontalDivider(color = Line)
            Label("Coach · aus deinen Trainingsdaten")
            Heading("Dein Trainingsfazit", 24)
            r.positives.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            Label("Darauf achten")
            Text(r.limitations.first(), style = MaterialTheme.typography.bodyLarge)
            Label("Nächste Einheit")
            Text(r.recommendation, style = MaterialTheme.typography.bodyLarge)
            r.projection?.let { Hint(it) } ?: Hint("Noch keine belastbare Prognose bei vergleichbarer Last und Reserve.")
        }
        TextButton(onClick = { showDetails = !showDetails }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (showDetails) "Details ausblenden" else "Trainingsdetails ansehen")
        }
        if (showDetails) {
            comparison(total)?.let { ref ->
                Image(
                    painterResource(ref.image),
                    null,
                    Modifier.fillMaxWidth().aspectRatio(2.65f).clip(rounded).alpha(entrance.value),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
                Heading(ref.title, 26)
                Hint(ref.note)
            }
        HorizontalDivider(color = Line)
        if (multiple) Label("Diese Einheit · " + rows.volume().fmt() + " kg")
        val metrics =
            listOf(
                (((session.end ?: session.start) - session.start) / 60000).let {
                    if (it < 1) "< 1 min" else "$it min"
                } to "Dauer",
                rows.size.toString() to "Arbeitssätze",
                rows.sumOf { it.reps }.toString() to "Wdh.",
            )

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (
                maxWidth < 300.dp ||
                    androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
            )
                Column {
                    metrics.forEach { (n, l) ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(Modifier.weight(1f)) { Hint(l) }
                            Heading(n, 20)
                        }
                    }
                }
            else
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    metrics.forEach { (n, l) ->
                        Column(
                            Modifier.weight(1f)
                                .background(MaterialTheme.colorScheme.surface, rounded)
                                .padding(10.dp)
                        ) {
                            Heading(n, 19)
                            Text(l, fontSize = 12.sp, color = Muted)
                        }
                    }
                }
        }
        Hint(stats.comparisonFor(session) ?: "Noch keine direkt vergleichbare Einheit.")
            review?.let { r ->
                r.limitations.drop(1).forEach { Hint(it) }
                r.exercises.forEach { e ->
                    HorizontalDivider(color = Line)
                    Heading(e.exercise.name, 18)
                    e.work.forEach { set -> Text(set.performance + " · RIR " + (set.rir ?: "offen")) }
                    if (e.delta != null) Hint("Vergleich zur Einheit am ${e.prior?.session?.start?.date(stats.zone)?.short()}: ${if(e.delta>0) "+" else ""}${e.delta} Wdh. bei gleicher Last und Reserve.")
                    else Hint("Kein direkt vergleichbarer Satzverlauf.")
                    e.projection?.let { p -> Hint("Nächster Versuch bei ${p.load.fmt()} kg: ${if(p.low==p.high) p.low.toString() else "${p.low}–${p.high}"} Gesamtwiederholungen (Orientierung, ${p.samples} vergleichbare Versuche).") }
                }
            }
        }
        if (stats.data.options.quotes)
            Buddy {
                val r = keepReading(stats, vm, session)
                Label(r.headline)
                Text(r.short, fontSize = 16.sp, lineHeight = 22.sp)
                if (review == null) Hint(stats.finishNote(session))
                var showImpulse by remember(session.id) { mutableStateOf(false) }
                TextButton({ showImpulse = true }) { Text("Persönlichen Impuls lesen") }
                if (showImpulse)
                    Sheet("Persönlicher Impuls", { showImpulse = false }) {
                        Title(r.headline)
                        Text(r.long, fontSize = 18.sp, lineHeight = 28.sp)
                    }
            }
    }
}
