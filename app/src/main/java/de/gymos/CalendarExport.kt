package de.gymos

import android.content.Intent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.UUID

data class Appointment(val day: WorkoutPlanDay, val start: ZonedDateTime, val minutes: Int)

fun Analysis.appointments(monday: LocalDate) =
    data.activeDays
        .sortedBy { it.weekday }
        .mapNotNull { d ->
            val time = d.minute ?: return@mapNotNull null
            val date = monday.plusDays(d.weekday - 1L)
            val local = date.atStartOfDay().plusMinutes(time.toLong())
            if (zone.rules.getValidOffsets(local).isEmpty()) return@mapNotNull null
            Appointment(d, local.atZone(zone), data.targetsOf(d.id).sumOf { it.goal.minutes() })
        }

fun calendarFile(list: List<Appointment>, stamp: Instant): String = buildString {
    val formatter =
        DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'", java.util.Locale.ROOT)
            .withZone(ZoneOffset.UTC)
    fun line(value: String) {
        var length = 0
        value.codePoints().forEach { cp ->
            val char = String(Character.toChars(cp))
            val size = char.toByteArray().size
            if (length + size > 75) {
                append("\r\n ")
                length = 1
            }
            append(char)
            length += size
        }
        append("\r\n")
    }
    line("BEGIN:VCALENDAR")
    line("VERSION:2.0")
    line("PRODID:-//GYM.OS//Training 4//DE")
    list.forEach { (d, start, minutes) ->
        val key = UUID.nameUUIDFromBytes((d.id + "@" + start.toLocalDate()).toByteArray())
        line("BEGIN:VEVENT")
        line("UID:$key@gymos.local")
        line("DTSTAMP:" + formatter.format(stamp))
        line("DTSTART:" + formatter.format(start))
        line("DTEND:" + formatter.format(start.plusMinutes(minutes.toLong())))
        line(
            "SUMMARY:" +
                d.name
                    .replace("\\", "\\\\")
                    .replace(",", "\\,")
                    .replace(";", "\\;")
                    .replace("\r", "")
                    .replace("\n", "\\n")
        )
        line("END:VEVENT")
    }
    line("END:VCALENDAR")
}

@Composable
fun CalendarFile(a: Analysis, vm: GymViewModel) {
    val c = LocalContext.current
    var show by remember { mutableStateOf(false) }
    if (a.data.activeDays.isEmpty()) return
    Primary("In Kalender übernehmen") { show = true }
    if (show)
        Sheet("Woche exportieren", { show = false }) {
            var next by remember { mutableStateOf(false) }
            Toggle("Nächste Woche", next) { next = it }
            val week = if (next) a.week.plusWeeks(1) else a.week
            val list = a.appointments(week)
            Hint(
                "Aus dem gespeicherten Plan · ${a.zone}. Termine ohne gültige Uhrzeit werden ausgelassen. Dauer geschätzt. Wiederholter Import kann Duplikate erzeugen."
            )
            list.forEach {
                Hint(
                    "${it.start.toLocalDate().short()} · ${it.start.toLocalTime()} · ${it.day.name} · ${it.minutes} min"
                )
            }
            if (list.isEmpty()) Hint("Lege im Planeditor zuerst eine Uhrzeit fest.")
            else
                Primary("Kalenderdatei teilen") {
                    runCatching {
                            val f =
                                File(
                                    File(c.cacheDir, "sharing").apply { mkdirs() },
                                    "Training-$week.ics",
                                )
                            f.writeText(calendarFile(list, Instant.now()))
                            val uri = FileProvider.getUriForFile(c, "de.gymos.files", f)
                            c.launchExternal(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("text/calendar")
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Kalender teilen",
                                ),
                                vm,
                            )
                        }
                        .onFailure {
                            vm.message.value = "Kalenderdatei konnte nicht erstellt werden."
                        }
                }
        }
}
