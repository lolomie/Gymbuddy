package de.gymos

import android.Manifest
import android.app.NotificationManager
import android.app.TimePickerDialog
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import java.util.Locale
import kotlinx.coroutines.*

@Composable
fun Toggle(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(
                value = on,
                role = androidx.compose.ui.semantics.Role.Switch,
                onValueChange = change,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(
            on,
            null,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = MaterialTheme.colorScheme.onPrimary),
        )
    }
}

@Composable
fun Steps(label: String, number: Int, limits: IntRange, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton({ change(number - 1) }, enabled = number > limits.first) {
            Text("−", fontSize = 22.sp, modifier = Modifier.semantics { contentDescription = "Verringern" })
        }
        Text(number.toString(), fontWeight = FontWeight.Bold)
        IconButton({ change(number + 1) }, enabled = number < limits.last) {
            Icon(Icons.Default.Add, "Erhöhen")
        }
    }
}

@Composable
fun Settings(data: Snapshot, vm: GymViewModel, exportBackup: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val prefs = data.notifications
    var notice by remember { mutableStateOf("") }
    var restoreData by remember { mutableStateOf<Snapshot?>(null) }
    fun save(config: NotificationSettings) {
        vm.runAction {
            dao.save(config)
            reminders(context, config.enabled)
            syncRest(context, db)
            if (!config.enabled)
                context
                    .getSystemService(NotificationManager::class.java)
                    .activeNotifications
                    .filter { it.notification.channelId == "training" }
                    .forEach {
                        context.getSystemService(NotificationManager::class.java).cancel(it.id)
                    }
        }
    }
    fun test() =
        context.postEvent(Event("test", "GYM.OS", "Test erfolgreich. Dein Training kann beginnen."))
    var testing by remember { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { allowed ->
            if (!allowed) notice = "Aktiviere Benachrichtigungen in den Android-Einstellungen."
            else if (testing) test() else save(prefs.copy(enabled = true))
        }
    fun request(forTest: Boolean) {
        testing = forTest
        if (
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else if (!context.allowed()) {
            notice = "Benachrichtigungen sind in Android blockiert."
        } else if (forTest) test() else save(prefs.copy(enabled = true))
    }
    val scope = rememberCoroutineScope()
    @Composable
    fun exportCsv(weightOnly: Boolean = false, cardioOnly: Boolean = false) {
        val launcher =
            rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri ->
                if (uri != null)
                    scope.launch {
                        notice =
                            try {
                                withContext(Dispatchers.IO) {
                                    requireNotNull(
                                            context.contentResolver.openOutputStream(uri, "wt")
                                        )
                                        .bufferedWriter()
                                        .use {
                                            it.write(
                                                when { cardioOnly -> data.cardioCsv(); weightOnly -> data.weightCsv(); else -> data.csv() }
                                            )
                                        }
                                }
                                "Datei gespeichert."
                            } catch (_: Exception) {
                                "Export fehlgeschlagen."
                            }
                    }
            }
        Route(when { cardioOnly -> "Cardio als CSV"; weightOnly -> "Gewicht als CSV"; else -> "Training als CSV" }) {
            launcher.launch(when { cardioOnly -> "gym-os-cardio.csv"; weightOnly -> "gym-os-gewicht.csv"; else -> "gym-os.csv" })
        }
    }
    val open =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    try {
                        restoreData =
                            withContext(Dispatchers.IO) {
                                requireNotNull(context.contentResolver.openInputStream(uri))
                                    .bufferedReader()
                                    .use { decodeBackup(it.readText()) }
                            }
                    } catch (_: Exception) {
                        notice = "Datei ist kein gültiges GYM.OS-Backup."
                    }
                }
        }
    var section by rememberSaveable { mutableStateOf("") }
    val choice by vm.coachChoice.collectAsState()
    val device = remember(context) { DeviceCoach.get(context) }
    val deviceState by device.state.collectAsState()
    val coachSummary = when (choice.source) {
        CoachSource.DEVICE -> if (deviceState.installed && deviceState.enabled) "Geräte-KI ausgewählt · lokal" else "Offline-Coach"
        CoachSource.CLOUD_BETA -> "Cloud-KI ausgewählt · Beta"
        CoachSource.CLOUD_OWNER -> "Cloud-KI ausgewählt · Entwicklertest"
        CoachSource.OFFLINE -> "Offline-Coach"
    }
    val conversationStatus by vm.cloudConversation.status.collectAsState()
    val savedAccentId by vm.appearanceAccentId.collectAsState()
    val selectedAccentId = effectiveAccentId(savedAccentId, BuildConfig.APPEARANCE_PREVIEW)
    val coachChildren = setOf("Geräte-KI", "Cloud-KI", "Persönlicher Entwicklertest", "Motivation", "Cloud-Gespräch")
    fun backSection() {
        if (section in coachChildren) section = "Coach & Motivation"
        else if (section == "Akzentfarben") section = "Darstellung"
        else if (section.isNotBlank()) section = "" else close()
    }
    var goals by remember { mutableStateOf(false) }
    var weight by remember { mutableStateOf(false) }
    if (goals) Goals(data, vm) { goals = false }
    if (weight) Weigh(data, vm) { weight = false }
    if (goals || weight) return
    Sheet(section.ifBlank { "Einstellungen" }, ::backSection) {
        if (section.isBlank()) {
            Route("Profil & Ziele", if (data.options.fitness) "Kraft & Fitness" else data.phase?.mode ?: "Freies Training") { section = "Profil & Ziele" }
            Route("Coach & Motivation", coachSummary) { section = "Coach & Motivation" }
            Route("Darstellung", if(data.options.systemTheme) "Systemdesign" else if(data.light) "Hell" else "Dunkel") { section = "Darstellung" }
            Route("Erinnerungen", if(prefs.enabled && context.allowed()) "Aktiv · bis zu ${prefs.limit} pro Tag" else "Aus oder Android blockiert") { section = "Erinnerungen" }
            Route("Satzpause", if (data.options.ongoing) "System-Countdown" else "Ohne System-Countdown") { section = "Satzpause" }
            Integrations(data, vm)
            Route("Datenschutz & Dateien", "Backup, Export und Reset") { section = "Datenschutz & Dateien" }
            Hint("GYM.OS 5.0 · Trainingsdaten lokal")
        } else when (section) {
            "Profil & Ziele" -> {
                        Route("Ziel verwalten", data.phase?.mode) { goals = true }
                        data.profile?.let { profile ->
                            Toggle("Gewicht anzeigen", profile.showWeight) { show ->
                                vm.runAction { dao.save(profile.copy(showWeight = show)) }
                            }
                            if (profile.showWeight) Route("Gewicht eintragen") { weight = true }
                        }
                    }
            "Darstellung" -> {
                        val styles = listOf("Dunkel", "Hell", "System")
                        styles.forEachIndexed { i, label ->
                            OptionRow(
                                label,
                                if (data.options.systemTheme) i == 2
                                else (i == 1) == data.light && i != 2,
                            ) {
                                vm.runAction {
                                    changeOptions { it.copy(systemTheme = i == 2) }
                                    if (i != 2) context.preferences.edit { it[lightKey] = i == 1 }
                                }
                            }
                        }
                        Route("Akzentfarben", if (BuildConfig.APPEARANCE_PREVIEW) accentPalette(selectedAccentId).label else "Designvorschau") { section = "Akzentfarben" }
                        Toggle("Haptisches Feedback", data.options.haptic) { on ->
                            vm.runAction { changeOptions { it.copy(haptic = on) } }
                        }

                        Toggle("Wochenserie", data.options.streak) { on ->
                            vm.runAction { changeOptions { it.copy(streak = on) } }
                        }
                        Toggle("Animationen", data.options.animation) { on ->
                            vm.runAction { changeOptions { it.copy(animation = on) } }
                        }
            }
            "Akzentfarben" -> AccentPalettePicker(selectedAccentId, BuildConfig.APPEARANCE_PREVIEW, vm::selectAccent)
            "Coach & Motivation" -> {
                Hint(coachSummary)
                Route("Geräte-KI", when {
                    !deviceState.runtimeAvailable -> "In diesem Build nicht enthalten"
                    !deviceState.supportedDevice -> "Gerät nicht unterstützt"
                    !deviceState.installed -> "Modell nicht installiert"
                    deviceState.enabled -> "Modell installiert · ausgewählt"
                    else -> "Modell installiert · aus"
                }) { section = "Geräte-KI" }
                if (onlineCoachConfigured) {
                    Route("Cloud-KI", "Optionale Beta · Freigabe und Datenschutz") { section = "Cloud-KI" }
                    Route("Persönlicher Entwicklertest", "Separater privater Gerätezugang") { section = "Persönlicher Entwicklertest" }
                } else Hint("Online-KI ist in diesem Build nicht eingerichtet.")
                if ((CONVERSATION_V2_AUTHORIZED && vm.cloudConversation.configured) || conversationStatus != CloudCoachBetaStatus.OFF)
                    Route("Cloud-Gespräch", "Separater Zugang · jede Frage ausdrücklich bestätigen") { section = "Cloud-Gespräch" }
                Route("Motivation", if(data.options.quotes) "${data.options.persona} · ${data.options.intensity}" else "Aus") { section = "Motivation" }
            }
            "Geräte-KI" -> DeviceCoachSettings(vm::selectDeviceCoach)
            "Cloud-Gespräch" -> CloudConversationSettings(vm.cloudConversation)
            "Cloud-KI" -> if (onlineCoachConfigured) CloudCoachBetaSettings(vm.cloudCoachBeta, choice.source == CoachSource.CLOUD_BETA, vm::setCloudCoachSelected)
            "Persönlicher Entwicklertest" -> if (onlineCoachConfigured) {
                val onlineCoach = choice.source == CoachSource.CLOUD_OWNER
                            val fingerprint by vm.coachFingerprint.collectAsState()
                            val busy by vm.coachAccessBusy.collectAsState()
                            Hint("Persönlicher Entwicklertest · CREW bleibt getrennt. Beim App-Start ist Cloud-KI aus.")
                            if (fingerprint == null) {
                                Button(onClick = vm::makeCoachAccess, enabled = !busy) {
                                    Text("Persönlichen Zugang erzeugen")
                                }
                            } else {
                                val code = checkNotNull(fingerprint)
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("GYM.OS Freischaltcode", code))
                                        notice = "Freischaltcode kopiert. Es ist nur der öffentliche Fingerabdruck, kein Zugangsschlüssel."
                                    },
                                    enabled = !busy,
                                ) { Text("Freischaltcode kopieren") }
                                Hint("Code einmalig dem Endpunktbesitzer zur Freigabe geben. Der geheime Schlüssel bleibt auf dem Gerät.")
                                ListItem(
                                    headlineContent = { Text("KI-Coach (Online-Test)") },
                                    supportingContent = { Text(if (busy) "Zugang wird geprüft" else if (onlineCoach) "Aktiv" else "Aus") },
                                    trailingContent = {
                                        Switch(checked = onlineCoach, onCheckedChange = vm::setOnlineCoach, enabled = !busy)
                                    },
                                )
                                Hint("Bei Bilanz und Satzvergleich werden ausgewählte Übungs- und Satzwerte gesendet. Keine Notizen, Namen oder Körpermesswerte.")
                                if (!busy) Confirm("Gerätezugang entfernen", "Den persönlichen Gerätezugang lokal löschen? Zur erneuten Nutzung ist ein neuer Freischaltcode nötig.", vm::removeCoachAccess)
                            }
            }
            "Motivation" -> {
                        Toggle("Motivation", data.options.quotes) { on ->
                            vm.runAction { changeOptions { it.copy(quotes = on) } }
                        }
                        if (data.options.quotes) {
                            Label("Motivationsstil")
                            WrappedChoices(personas, data.options.persona) { value ->
                                vm.runAction { changeOptions { it.copy(style = value) } }
                            }
                            VoiceControls(data, vm)
                        }
                    }
            "Erinnerungen" -> {
                        Toggle("Benachrichtigungen", prefs.enabled) {
                            if (it) request(false) else save(prefs.copy(enabled = false))
                        }
                        Hint(
                            if (prefs.enabled && context.allowed())
                                "Aktiv · bis zu ${prefs.limit} pro Tag"
                            else "Aus oder in Android blockiert"
                        )
                        var schedule by remember { mutableStateOf(false) }
                        Route(if (schedule) "Weniger anzeigen" else "Zeiten und Häufigkeit") {
                            schedule = !schedule
                        }
                        if (schedule) {
                            Action(
                                String.format(
                                    Locale.GERMANY,
                                    "Training um %02d:%02d Uhr",
                                    prefs.minute / 60,
                                    prefs.minute % 60,
                                )
                            ) {
                                TimePickerDialog(
                                        context,
                                        if (data.light) R.style.GymPickerLight
                                        else R.style.GymPickerDark,
                                        { _, h, m -> save(prefs.copy(minute = h * 60 + m)) },
                                        prefs.minute / 60,
                                        prefs.minute % 60,
                                        true,
                                    )
                                    .show()
                            }
                            Label("Ruhezeit · ${prefs.quietFrom} bis ${prefs.quietTo} Uhr")
                            for (start in listOf(true, false)) {
                                val hour = if (start) prefs.quietFrom else prefs.quietTo
                                Steps(if (start) "Beginn · Uhr" else "Ende · Uhr", hour, 0..23) { h
                                    ->
                                    save(
                                        if (start) prefs.copy(quietFrom = h)
                                        else prefs.copy(quietTo = h)
                                    )
                                }
                            }
                            Steps("Max. pro Tag", prefs.limit, 1..6) {
                                save(prefs.copy(limit = it))
                            }
                            Hint(
                                "Gleiche Zeiten deaktivieren die Ruhezeit. Pausensignale zählen separat. Android kann Meldungen verzögern."
                            )
                            Action("Testbenachrichtigung") { request(true) }
                        }
                    }
            "Satzpause" -> {
                        Toggle("Pausensignal mit Vibration", prefs.rest) {
                            save(prefs.copy(rest = it))
                        }
                        PauseSettings(data, vm)
                    }
            "Datenschutz & Dateien" -> {
                        Title("Deine Daten.")
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Hint(
                                "CSV und JSON sind unverschlüsselt. JSON enthält auch alle Messwerte und persönlichen Notizen."
                            )
                            exportCsv()
                            if (data.weights.isNotEmpty()) exportCsv(weightOnly = true)
                            if (data.cardio.isNotEmpty()) exportCsv(cardioOnly = true)
                            if (android.os.Build.VERSION.SDK_INT >= 29) {
                                Route(
                                    "JSON in Downloads speichern",
                                    "Im öffentlichen Download-Ordner",
                                ) {
                                    vm.exportBackup(null)
                                }
                            }
                            Route(
                                "JSON-Backup erstellen",
                                "Speicherort auswählen",
                                click = exportBackup,
                            )
                            Action("Backup wiederherstellen") { open.launch(arrayOf("*/*")) }
                        }
                        HorizontalDivider(color = Line)
                        Column {
                            Confirm(
                                "Alle Daten löschen",
                                "Alle Kraft- und Cardio-Einheiten, Ziele, Messwerte, Notizen und Einstellungen endgültig löschen?",
                            ) {
                                vm.runAction(close) {
                                    vm.resetAllCoachData()
                                    restore(Snapshot(exercises = catalog))
                                    context.preferences.edit { it.remove(accentKey) }
                                }
                            }
                        }
                    }
            else -> Unit
        }
    }
    if (notice.isNotEmpty()) Notice(notice) { notice = "" }
    restoreData?.let { backup ->
        Drawer("Backup wiederherstellen?", { restoreData = null }) {
            Text(
                "Das Backup enthält ${backup.history.size} Krafttrainings und ${backup.cardio.size} Cardio-Einheiten. Alle aktuellen Daten werden ersetzt." + if (data.cardio.isNotEmpty() && backup.cardio.isEmpty()) " Dieses Backup enthält kein Cardio; deine aktuellen Cardio-Einträge werden beim Ersetzen gelöscht." else ""
            )
            Text(
                "Diese Aktion lässt sich nicht rückgängig machen.",
                color = MaterialTheme.colorScheme.error,
            )
            Button(
                {
                    restoreData = null
                    vm.runAction(close) { restore(backup) }
                },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = rounded,
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) {
                Text("Daten ersetzen")
            }
            TextButton({ restoreData = null }, Modifier.fillMaxWidth()) { Text("Abbrechen") }
        }
    }
}

@Composable
fun PauseSettings(data: Snapshot, vm: GymViewModel) {
    val c = LocalContext.current
    val opts = data.options
    var tick by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose {}
    }
    val manager = c.getSystemService(NotificationManager::class.java)
    val channel =
        remember(data.notifications, tick) { c.restChannel(data.notifications.rest, opts.tone) }
    val permission = rememberLauncherForActivityResult(RequestPermission()) { tick++ }
    fun change(f: (Options) -> Options) {
        vm.runAction {
            changeOptions(f)
            syncRest(context, db)
        }
    }
    Toggle("Ton am Pausenende", opts.tone) { on -> change { it.copy(tone = on) } }
    Toggle("Countdown im System", opts.ongoing) { on -> change { it.copy(ongoing = on) } }
    var advanced by remember { mutableStateOf(false) }
    Route(if (advanced) "Weniger anzeigen" else "Signal und Android-Einstellungen") {
        advanced = !advanced
    }
    if (!advanced) return
    Action("Vibration testen") { vm.message.value = c.vibrateRest() }
    Hint(
        "Pausensignale sind unabhängig von Erinnerungen und deren Ruhezeiten. Lautlos und Nicht stören können sie unterdrücken."
    )
    fun settings(action: String, channelId: String? = null) {
        val intent =
            android.content
                .Intent(action)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)
        if (channelId != null)
            intent.putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channelId)
        if (action.contains("EXACT_ALARM")) intent.data = ("package:" + c.packageName).toUri()
        runCatching { c.startActivity(intent) }
            .onFailure { vm.message.value = "Öffne die App-Info in Android." }
    }
    if (!c.allowed())
        Action("Hintergrundsignal zulassen") {
            if (
                Build.VERSION.SDK_INT >= 33 &&
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        android.content.pm.PackageManager.PERMISSION_GRANTED
            )
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else settings(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
    val blocked = channel.importance == 0 || data.notifications.rest && !channel.shouldVibrate()
    Route(
        if (blocked) "Signal im Kanal blockiert" else "Android · Pausenkanal",
        "Vibration und Ton prüfen",
    ) {
        settings(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS, channel.id)
    }
    if (!c.exact())
        Route(
            "Präzise Alarme erlauben",
            "Ohne Zugriff kann das Signal im Hintergrund später kommen.",
        ) {
            settings("android.settings.REQUEST_SCHEDULE_EXACT_ALARM")
        }
    if (opts.ongoing)
        Route(
            "Systemanzeige",
            when {
                !c.allowed() || manager.getNotificationChannel("live-rest")?.importance == 0 ->
                    "Blockiert"
                Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications() ->
                    if (
                        manager.activeNotifications.any {
                            it.id == 7401 &&
                                it.notification.flags and
                                    android.app.Notification.FLAG_PROMOTED_ONGOING != 0
                        }
                    )
                        "Live Update aktiv"
                    else "Live Updates erlaubt · Anzeige abhängig vom Gerät"
                else -> "Standard-Countdown"
            },
        ) {
            settings(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
    Hint(
        "Bei Verzögerungen unter HyperOS in der App-Info Benachrichtigungen, Sperrbildschirm und Energiesparen prüfen."
    )
}
