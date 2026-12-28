package de.gymos

import android.Manifest
import android.app.*
import android.content.*
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.*
import java.time.ZoneId
import org.json.JSONObject

private val Context.settings
    get() = getSharedPreferences("private-crew", Context.MODE_PRIVATE)

internal fun Context.stopCrewPush() {
    settings.edit().clear().apply()
    getSystemService(NotificationManager::class.java).cancel(5870)
    if (FirebaseApp.getApps(this).isNotEmpty()) FirebaseMessaging.getInstance().deleteToken()
}

class CrewMessaging : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        if (settings.getBoolean("on", false)) settings.edit().putBoolean("renew", true).apply()
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (!settings.getBoolean("on", false) || message.data["event"] != "crew" || !allowed())
            return
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel("crew", "CREW", NotificationManager.IMPORTANCE_LOW)
        )
        val intent =
            PendingIntent.getActivity(
                this,
                5870,
                Intent(this, MainActivity::class.java).setAction("gymos.crew"),
                PendingIntent.FLAG_IMMUTABLE,
            )
        manager.notify(
            5870,
            Notification.Builder(this, "crew")
                .setSmallIcon(R.drawable.mark)
                .setContentTitle("GYM.OS")
                .setContentText("In deiner Inbox gibt es Neuigkeiten.")
                .setAutoCancel(true)
                .setContentIntent(intent)
                .build(),
        )
    }
}

@Composable
internal fun PushSettings(client: CrewClient) {
    val c = LocalContext.current
    var message by remember { mutableStateOf("") }
    var start by remember { mutableIntStateOf(c.settings.getInt("start", 21)) }
    var end by remember { mutableIntStateOf(c.settings.getInt("end", 7)) }
    val state by client.state.collectAsState()
    fun register() {
        if (!c.allowed()) {
            message = "Benachrichtigungen sind gesperrt."
            return
        }
        if (FirebaseApp.initializeApp(c) == null) {
            message = "FCM nicht eingerichtet."
            return
        }
        val original = state.page?.optString("id") ?: return
        FirebaseMessaging.getInstance().token.addOnCompleteListener { result ->
            if (!result.isSuccessful) {
                message = "Gerät konnte nicht registriert werden."
                return@addOnCompleteListener
            }
            if (client.state.value.page?.optString("id") != original) return@addOnCompleteListener
            client.run(
                "device",
                JSONObject()
                    .put("token", result.result)
                    .put("zone", ZoneId.systemDefault().id)
                    .put("start", start)
                    .put("end", end),
            ) {
                c.settings
                    .edit()
                    .putBoolean("on", true)
                    .putBoolean("renew", false)
                    .putInt("start", start)
                    .putInt("end", end)
                    .apply()
                message = "Registrierung gespeichert."
            }
        }
    }
    val request =
        rememberLauncherForActivityResult(RequestPermission()) {
            if (it) register() else message = "Keine Freigabe."
        }
    Hint(
        "Optional über Google FCM. Übertragen werden Gerätekennung und Zeitzone. Gleiche Stunden deaktivieren die Ruhezeit."
    )
    Steps("Ruhe ab", start, 0..23) { start = it }
    Steps("Ruhe bis", end, 0..23) { end = it }
    if (c.settings.getBoolean("renew", false)) Hint("Gerät erneut registrieren.")
    Action("Push aktivieren oder aktualisieren") {
        if (Build.VERSION.SDK_INT >= 33 && !c.allowed())
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        else register()
    }
    Action("Push deaktivieren") {
        c.stopCrewPush()
        client.run(
            "device",
            JSONObject().put("zone", ZoneId.systemDefault().id).put("start", start).put("end", end),
        ) {
            message = "Push deaktiviert."
        }
    }
    if (message.isNotEmpty()) Hint(message)
}
