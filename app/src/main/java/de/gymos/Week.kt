package de.gymos

import android.app.PendingIntent
import android.appwidget.*
import android.content.*
import android.provider.CalendarContract
import android.widget.RemoteViews
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

fun Int.timeLabel() = "%02d:%02d".format(java.util.Locale.ROOT, this / 60, this % 60)

fun Analysis.weekLines(large: Boolean) =
    (0L..6L).map { offset ->
        val date = week.plusDays(offset)
        val days = data.activeDays.filter { it.weekday == offset.toInt() + 1 }
        val done = history.filter { it.start.date(zone) == date }
        val status =
            when {
                large ->
                    (done.map { it.name + " ✓" } +
                            days
                                .filter { day -> done.none { it.day == day.id } }
                                .map { it.name + " " + it.minute?.timeLabel().orEmpty() })
                        .joinToString()
                        .ifEmpty { if (data.activeDays.isEmpty()) "–" else "frei" }
                done.isNotEmpty() -> "✓"
                days.isNotEmpty() -> "•"
                data.activeDays.isEmpty() -> "?"
                else -> "–"
            }
        weekdays[offset.toInt()].take(2) +
            " " +
            date.dayOfMonth +
            status.let { if (large) "   $it" else it }
    }

fun Context.widgets(s: Snapshot) {
    val m = AppWidgetManager.getInstance(this)
    val ids = m.getAppWidgetIds(ComponentName(this, WeekWidget::class.java))
    if (ids.isEmpty()) return
    val a = Analysis(s)
    fun click(action: String) =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
    val next =
        a.next?.let { (date, d) ->
            date.short().take(6) + " " + d.name + " " + d.minute?.timeLabel().orEmpty()
        } ?: "Freies Training"
    ids.forEach { id ->
        val options = m.getAppWidgetOptions(id)
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        val large = height >= 245
        val compact =
            height < 138 || options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) < 225
        val lines = a.weekLines(large)
        val week =
            when {
                large -> lines.joinToString("\n") + "\nIn Kalender ›\n"
                compact -> ""
                else -> lines.chunked(4).joinToString("\n") { it.joinToString("  ") } + "\n"
            }
        m.updateAppWidget(
            id,
            RemoteViews(packageName, R.layout.week).apply {
                if (s.light) {
                    setInt(R.id.container, "setBackgroundResource", R.drawable.widget_day)
                    setTextColor(R.id.goal, android.graphics.Color.rgb(38, 51, 23))
                    setTextColor(R.id.dates, android.graphics.Color.rgb(23, 33, 15))
                }
                setTextViewText(R.id.goal, "GYM.OS  ·  ${a.count} von ${s.weeklyOn(a.today)}")
                setTextViewText(R.id.dates, week + (s.live?.name ?: next))
                setTextViewText(
                    R.id.start,
                    if (s.live == null) "Training starten" else "Fortsetzen",
                )
                setOnClickPendingIntent(R.id.dates, click("gymos.calendar"))
                setOnClickPendingIntent(
                    R.id.start,
                    PendingIntent.getActivity(
                        this@widgets,
                        42,
                        Intent(this@widgets, MainActivity::class.java)
                            .setAction("gymos.start")
                            .putExtra("widget", openSession())
                            .addFlags(
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            ),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            },
        )
    }
}

class WeekWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (
            intent.action !in
                setOf(
                    AppWidgetManager.ACTION_APPWIDGET_UPDATE,
                    AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED,
                    Intent.ACTION_DATE_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                )
        )
            return
        val pending = goAsync()
        val app = context.applicationContext as GymApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.widgets(
                    app.database
                        .dao()
                        .read()
                        .copy(light = app.preferences.data.first()[lightKey] ?: false)
                )
            } finally {
                pending.finish()
            }
        }
    }
}

@Composable
fun TimeChoice(minute: Int?, onChange: (Int) -> Unit) {
    val c = LocalContext.current
    Action(minute?.timeLabel()?.plus(" Uhr · ändern") ?: "Startzeit wählen") {
        android.app
            .TimePickerDialog(
                c,
                { _, h, m -> onChange(60 * h + m) },
                (minute ?: 720) / 60,
                (minute ?: 720) % 60,
                true,
            )
            .show()
    }
}

@Composable
fun CalendarWeek(a: Analysis, vm: GymViewModel, close: () -> Unit) {
    val c = LocalContext.current
    Sheet("Trainingswoche", close) {
        Title(a.week.short().take(6) + " – " + a.week.plusDays(6).short())
        Panel { WeekStrip(a) }
        Label("Deine Termine")
        if (a.data.activeDays.isEmpty())
            Hint("Lege im Training einen Plan an oder aktiviere einen importierten Plan.")
        for (d in a.data.activeDays.sortedBy { it.weekday }) key(d.id) {
            val current = a.week.plusDays(d.weekday - 1L)
            var next by remember { mutableStateOf(current < a.today) }
            val date = if (next) current.plusWeeks(1) else current
            var minute by remember { mutableStateOf(d.minute) }
            var duration by remember {
                mutableStateOf(a.data.targetsOf(d.id).sumOf { it.goal.minutes() }.toString())
            }
            var open by remember { mutableStateOf(false) }
            val done = a.history.any { it.day == d.id && it.start.date(a.zone) == current }
            Route(
                weekdays[d.weekday - 1] + " · " + d.name,
                if (done) "Abgeschlossen" else d.minute?.timeLabel() ?: "Uhrzeit festlegen",
            ) {
                open = true
            }
            if (open)
                Drawer("Termin hinzufügen", { open = false }) {
                    Heading(d.name + " · " + date.short(), 21)
                    Hint("Prüfe vor dem Speichern im Kalender, ob der Termin bereits besteht.")
                    Toggle("Nächste Woche", next) { next = it }
                    TimeChoice(minute) { minute = it }
                    Field("Dauer in Minuten", duration, number = true) { duration = it }
                    val length = duration.toLongOrNull()
                    if (minute != null && length != null && length in 1..1440)
                        Action("Zum Kalender hinzufügen") {
                            val start =
                                date
                                    .atStartOfDay()
                                    .plusMinutes(minute!!.toLong())
                                    .atZone(ZoneId.systemDefault())
                            runCatching {
                                    c.startActivity(
                                        Intent(
                                                Intent.ACTION_INSERT,
                                                CalendarContract.Events.CONTENT_URI,
                                            )
                                            .putExtra(CalendarContract.Events.TITLE, d.name)
                                            .putExtra(
                                                CalendarContract.EXTRA_EVENT_BEGIN_TIME,
                                                start.toInstant().toEpochMilli(),
                                            )
                                            .putExtra(
                                                CalendarContract.EXTRA_EVENT_END_TIME,
                                                start.plusMinutes(length).toInstant().toEpochMilli(),
                                            )
                                    )
                                }
                                .onFailure { vm.message.value = "Keine Kalender-App verfügbar." }
                        }
                }
        }
        CalendarFile(a, vm)
    }
}
