package de.gymos

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.room.withTransaction
import androidx.work.*
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

data class Event(val key: String, val title: String, val text: String)

fun NotificationSettings.quiet(hour: Int) =
    when {
        quietFrom == quietTo -> false
        quietFrom < quietTo -> hour in quietFrom until quietTo
        else -> hour >= quietFrom || hour < quietTo
    }

fun events(data: Snapshot, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): List<Event> {
    val prefs = data.notifications
    if (!prefs.enabled || prefs.quiet(now.hour)) return emptyList()
    val date = now.toLocalDate()
    val time = now.toLocalTime().toSecondOfDay() / 60
    val analysis = Analysis(data, date, zone)
    val today = data.history.filter { it.start.date(zone) == date }
    val scheduled = data.days.filter { it.weekday == date.dayOfWeek.value }
    val monday = date.monday()
    val candidates = buildList {
        if (today.isNotEmpty()) {
            if (analysis.count >= (data.goalAt(date) ?: data.weekly))
                add(
                    Event(
                        "goal-$monday",
                        "Wochenziel erreicht",
                        "${analysis.count} Einheiten diese Woche.",
                    )
                )
            val record = analysis.records.firstOrNull { it.effort.day == date }
            if (record != null)
                add(
                    Event(
                        "pr-$date",
                        "Neuer persönlicher Rekord",
                        "Deine neue Bestleistung findest du unter Fortschritt.",
                    )
                )
        } else if (scheduled.isNotEmpty() && data.live == null && time >= prefs.minute) {
            val names = scheduled.joinToString { it.name }
            if (time - prefs.minute < 120) add(Event("plan-$date", "Dein Training steht an", names))
            else
                add(
                    Event(
                        "miss-$date",
                        "Heute noch offen",
                        "$names · Trainiere, wenn es heute passt.",
                    )
                )
        }
        if (date == monday && time >= 9 * 60) {
            val last = monday.minusWeeks(1)
            val count = analysis.weekCount(last)
            if (count > 0)
                add(
                    Event(
                        "report-$last",
                        "Dein Wochenrückblick",
                        "$count Einheiten · ${analysis.volume(last).fmt()} kg Volumen",
                    )
                )
        }
    }
    val sent = data.logs.filter { it.date == date.toString() && !it.id.startsWith("rest-") }
    return candidates
        .filter { e -> data.logs.none { it.id == e.key } }
        .take((prefs.limit - sent.size).coerceAtLeast(0))
}

fun Context.allowed() =
    (Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED) &&
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()

fun Context.postEvent(event: Event) {
    if (!allowed()) return
    val manager = getSystemService(NotificationManager::class.java)
    val channel = if (event.key.startsWith("rest-")) "pause" else "training"
    manager.createNotificationChannel(
        NotificationChannel(
            channel,
            if (channel == "pause") "Satzpausen" else "Training",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
    )
    val open =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    manager.notify(
        event.key.hashCode(),
        Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.mark)
            .setVisibility(Notification.VISIBILITY_SECRET)
            .setContentTitle(event.title)
            .setContentText(event.text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build(),
    )
}

suspend fun checkEvents(
    context: Context,
    db: GymDatabase,
    clock: java.time.Clock = java.time.Clock.systemDefaultZone(),
) {
    if (!context.allowed()) return
    val now = LocalDateTime.now(clock)
    val pending =
        db.withTransaction {
            events(db.dao().read(), now, clock.zone).filter {
                db.dao().claim(NotificationLog(it.key, now.toLocalDate().toString())) != -1L
            }
        }
    pending.forEach { context.postEvent(it) }
}

class ReminderWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val db = (applicationContext as GymApp).database
        checkEvents(applicationContext, db)
        return Result.success()
    }
}

fun reminders(context: Context, enabled: Boolean) {
    val manager = WorkManager.getInstance(context)
    if (enabled)
        manager.enqueueUniquePeriodicWork(
            "reminders",
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES).build(),
        )
    else manager.cancelUniqueWork("reminders")
}

fun scheduleRest(context: Context, end: Long) {
    val alarm = context.getSystemService(AlarmManager::class.java)
    val action =
        PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, RestReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    alarm.cancel(action)
    if (end > System.currentTimeMillis())
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, action)
}

@Suppress("DEPRECATION")
suspend fun restDone(context: Context, db: GymDatabase) {
    val prefs =
        db.withTransaction {
            val state = db.dao().read()
            val session = state.live ?: return@withTransaction null
            val now = System.currentTimeMillis()
            if (session.pause == 0L || session.pause > now) return@withTransaction null
            db.dao().save(session.copy(pause = 0))
            val config = state.notifications
            if (!config.rest || now - session.pause > 120000 || config.quiet(LocalTime.now().hour))
                return@withTransaction null
            config
        } ?: return
    context
        .getSystemService(Vibrator::class.java)
        ?.vibrate(VibrationEffect.createOneShot(400, VibrationEffect.DEFAULT_AMPLITUDE))
    if (prefs.enabled)
        context.postEvent(Event("rest-end", "Satzpause beendet", "Bereit für den nächsten Satz?"))
}

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val token = goAsync()
        val app = context.applicationContext as GymApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                restDone(app, app.database)
            } finally {
                token.finish()
            }
        }
    }
}
