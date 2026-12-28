package de.gymos

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import androidx.core.net.toUri
import androidx.room.withTransaction
import androidx.work.*
import java.time.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock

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
    val scheduled = data.activeDays.filter { it.weekday == date.dayOfWeek.value }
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
        } else if (
            monday.toEpochDay() !in data.options.restWeeks &&
                scheduled.isNotEmpty() &&
                data.live == null &&
                time >= prefs.minute
        ) {
            val names = scheduled.joinToString { it.name }
            if (time - prefs.minute < 120)
                add(
                    Event(
                        "plan-$date",
                        "Dein Training steht an",
                        if (data.options.motivationAlerts)
                            names + " · " + analysis.reading(category = 1).short
                        else names,
                    )
                )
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
    if (manager.getNotificationChannel(channel) == null)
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

data class PauseState(val id: String, val start: Long, val end: Long) {
    val generation
        get() = "$id:$end"

    fun valid(key: String, now: Long) = key == generation && now < end

    fun due(now: Long) = now >= end && now - end <= 120000
}

val WorkoutSession.timer
    get() =
        if (pause <= 0L || end != null) null
        else PauseState(timerId ?: id, timerStart ?: start, pause)
private const val RUNNING = 7401
private const val FINISHED = 7402
private const val LIVE = "live-rest"
val pulse
    get() = longArrayOf(0, 320, 160, 480)

fun Context.exact() =
    Build.VERSION.SDK_INT < 31 ||
        getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

@Suppress("DEPRECATION")
fun Context.vibrateRest(): String {
    val v =
        if (Build.VERSION.SDK_INT >= 31)
            getSystemService(VibratorManager::class.java).defaultVibrator
        else getSystemService(Vibrator::class.java)
    if (
        checkSelfPermission(Manifest.permission.VIBRATE) != PackageManager.PERMISSION_GRANTED ||
            v?.hasVibrator() != true
    )
        return "Keine Vibration verfügbar"
    if (
        getSystemService(NotificationManager::class.java).currentInterruptionFilter !=
            NotificationManager.INTERRUPTION_FILTER_ALL ||
            getSystemService(android.media.AudioManager::class.java).ringerMode ==
                android.media.AudioManager.RINGER_MODE_SILENT
    )
        return "Lautlos oder Nicht stören aktiv"
    val audio =
        android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_NOTIFICATION)
            .build()
    v.vibrate(VibrationEffect.createWaveform(pulse, -1), audio)
    return "Impuls angefordert"
}

fun Context.restChannel(vibration: Boolean, tone: Boolean): NotificationChannel {
    val manager = getSystemService(NotificationManager::class.java)
    val id = "rest4-$vibration-$tone"
    manager.getNotificationChannel(id)?.let {
        return it
    }
    val name =
        listOfNotNull("Pause", if (vibration) "Vibration" else null, if (tone) "Ton" else null)
            .joinToString(" · ")
    manager.createNotificationChannel(
        NotificationChannel(id, name, NotificationManager.IMPORTANCE_DEFAULT).apply {
            if (vibration) vibrationPattern = pulse
            enableVibration(vibration)
            if (!tone) setSound(null, null)
        }
    )
    return manager.getNotificationChannel(id)
}

private fun Context.restAction(key: String, action: String = "alarm") =
    PendingIntent.getBroadcast(
        this,
        1,
        Intent(this, RestReceiver::class.java).setAction(action).apply {
            if (action != "alarm") data = ("gymos://rest/" + android.net.Uri.encode(key)).toUri()
            putExtra("key", key)
        },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

fun Context.openSession() =
    PendingIntent.getActivity(
        this,
        41,
        Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .setAction("gymos.resume"),
        PendingIntent.FLAG_IMMUTABLE,
    )

private val restLock = kotlinx.coroutines.sync.Mutex()

suspend fun syncRest(c: Context, db: GymDatabase, key: String? = null, action: String = "alarm") =
    restLock.withLock {
        val now = System.currentTimeMillis()
        val state =
            db.withTransaction {
                val s =
                    Snapshot(
                        settings = db.dao().settings(),
                        sessions = listOfNotNull(db.dao().liveSession()),
                    )
                val session = s.live ?: return@withTransaction s
                val p = session.timer ?: return@withTransaction s
                if (key != null && p.valid(key, now) && action in listOf("stop", "extend")) {
                    db.dao().save(session.copy(pause = if (action == "stop") 0 else p.end + 30000))
                    s.copy(sessions = listOfNotNull(db.dao().liveSession()))
                } else {
                    if (p.end <= now) db.dao().save(session.copy(pause = 0))
                    s
                }
            }
        val p = state.live?.timer
        val manager = c.getSystemService(NotificationManager::class.java)
        val alarm = c.getSystemService(AlarmManager::class.java)
        val pending = c.restAction(p?.generation.orEmpty())
        alarm.cancel(pending)
        // Cancel a pre-4.0 alarm whose pending intent had no action.
        PendingIntent.getBroadcast(
                c,
                1,
                Intent(c, RestReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            ?.let { alarm.cancel(it) }
        val options = state.options
        if (p == null || p.end <= now) {
            manager.cancel(RUNNING)
            if (p == null) {
                if (state.live == null || action == "stop") manager.cancel(FINISHED)
                return@withLock
            }
            if (!p.due(now)) return@withLock
            val vibrate = state.notifications.rest
            val direct = (c.applicationContext as GymApp).visible
            if (direct && vibrate) c.vibrateRest()
            if ((!direct && vibrate || options.tone) && c.allowed()) {
                val channel = c.restChannel(!direct && vibrate, options.tone)
                manager.notify(
                    FINISHED,
                    Notification.Builder(c, channel.id)
                        .setSmallIcon(R.drawable.mark)
                        .setContentTitle("Satzpause beendet")
                        .setContentIntent(c.openSession())
                        .setAutoCancel(true)
                        .build(),
                )
            }
            return@withLock
        }
        manager.cancel(FINISHED)
        try {
            if (c.exact()) alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.end, pending)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.end, pending)
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, p.end, pending)
        }
        if (!options.ongoing || !c.allowed()) {
            manager.cancel(RUNNING)
            return@withLock
        }
        if (manager.getNotificationChannel(LIVE) == null)
            manager.createNotificationChannel(
                NotificationChannel(LIVE, "Aktive Pause", NotificationManager.IMPORTANCE_LOW)
                    .apply {
                        setSound(null, null)
                        enableVibration(false)
                    }
            )
        val n =
            Notification.Builder(c, LIVE)
                .setSmallIcon(R.drawable.stopwatch)
                .setColor(0xFFD8F872.toInt())
                .setShowWhen(true)
                .setContentTitle("Satzpause")
                .setContentIntent(c.openSession())
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setWhen(p.end)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setTimeoutAfter((p.end - System.currentTimeMillis()).coerceAtLeast(1))
                .addAction(
                    Notification.Action.Builder(null, "+30 s", c.restAction(p.generation, "extend"))
                        .build()
                )
                .addAction(
                    Notification.Action.Builder(null, "Beenden", c.restAction(p.generation, "stop"))
                        .build()
                )
        if (Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications()) {
            n.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
            // Early API 36 builds require colorization, newer builds reject it.
            if (!n.build().hasPromotableCharacteristics()) n.setColorized(true)
        }
        manager.notify(RUNNING, n.build())
    }

class RestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val token = goAsync()
        val app = context.applicationContext as GymApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                syncRest(app, app.database, intent.getStringExtra("key"), intent.action ?: "alarm")
            } finally {
                token.finish()
            }
        }
    }
}
