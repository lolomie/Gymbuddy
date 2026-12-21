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
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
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
            colors = SwitchDefaults.colors(checkedTrackColor = Lime, checkedThumbColor = OnLime),
        )
    }
}

@Composable
fun Steps(label: String, number: Int, limits: IntRange, change: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        IconButton({ change(number - 1) }, enabled = number > limits.first) {
            Text("−", fontSize = 22.sp)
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
            if (!config.enabled)
                context.getSystemService(NotificationManager::class.java).cancelAll()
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
    fun exportCsv(weightOnly: Boolean = false) {
        val launcher =
            rememberLauncherForActivityResult(
                CreateDocument("text/csv")
            ) { uri ->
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
                                                if (weightOnly) data.weightCsv()
                                                else data.csv()
                                            )
                                        }
                                }
                                "Datei gespeichert."
                            } catch (_: Exception) {
                                "Export fehlgeschlagen."
                            }
                    }
            }
        Route(
            if (weightOnly) "Gewicht als CSV"
            else "Training als CSV"
        ) {
            launcher.launch(
                if (weightOnly) "gym-os-gewicht.csv" else "gym-os.csv"
            )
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
    var goals by remember { mutableStateOf(false) }
    var weight by remember { mutableStateOf(false) }
    if (goals) Goals(data, vm) { goals = false }
    if (weight) Weigh(data, vm) { weight = false }
    if (goals || weight) return
    Sheet("Einstellungen", close) {
        Title("System")
        Label("01   /   Persönlich")
        Panel {
            Route("Profil und Ziele", data.phase?.mode ?: "Freies Training") { goals = true }
            data.profile?.let { profile ->
                Toggle("Gewicht anzeigen", profile.showWeight) { show ->
                    vm.runAction { dao.save(profile.copy(showWeight = show)) }
                }
                if (profile.showWeight) Route("Gewicht eintragen") { weight = true }
            }
        }
        Column {
            Label("Darstellung")
            Toggle("Helles Design", data.light) { light ->
                vm.runAction { context.preferences.edit { it[lightKey] = light } }
            }
        }
        HorizontalDivider(color = Line)
        Label("02   /   Erinnerungen")
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Toggle("Benachrichtigungen", prefs.enabled) {
                if (it) request(false) else save(prefs.copy(enabled = false))
            }
            Hint(
                if (prefs.enabled && context.allowed()) "Aktiv · bis zu ${prefs.limit} pro Tag"
                else "Aus oder in Android blockiert"
            )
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
                        if (data.light) R.style.GymPickerLight else R.style.GymPickerDark,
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
                Steps(if (start) "Beginn · Uhr" else "Ende · Uhr", hour, 0..23) { h ->
                    save(if (start) prefs.copy(quietFrom = h) else prefs.copy(quietTo = h))
                }
            }
            Steps("Max. pro Tag", prefs.limit, 1..6) { save(prefs.copy(limit = it)) }
            Hint(
                "Gleiche Zeiten deaktivieren die Ruhezeit. Pausensignale zählen separat. Android kann Meldungen verzögern."
            )
            Action("Testbenachrichtigung") { request(true) }
        }
        Column {
            Label("Satzpause")
            Toggle("Pausensignal mit Vibration", prefs.rest) { save(prefs.copy(rest = it)) }
        }
        HorizontalDivider(color = Line)
        Label("03   /   Lokale Daten")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Hint(
                "CSV und JSON sind unverschlüsselt. JSON enthält auch alle Messwerte und persönlichen Notizen."
            )
            exportCsv()
            if (data.weights.isNotEmpty()) exportCsv(weightOnly = true)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                Route("JSON in Downloads speichern", "Im öffentlichen Download-Ordner") {
                    vm.exportBackup(null)
                }
            }
            Route("JSON-Backup erstellen", "Speicherort auswählen", click = exportBackup)
            Action("Backup wiederherstellen") { open.launch(arrayOf("*/*")) }
        }
        HorizontalDivider(color = Line)
        Column {
            Confirm(
                "Alle Daten löschen",
                "Alle Trainings, Ziele, Messwerte, Notizen und Einstellungen endgültig löschen?",
            ) {
                vm.runAction(close) { restore(Snapshot(exercises = catalog)) }
            }
        }
    }
    if (notice.isNotEmpty()) Notice(notice) { notice = "" }
    restoreData?.let { backup ->
        AlertDialog(
            onDismissRequest = { restoreData = null },
            title = { Heading("Lokale Daten ersetzen?") },
            text = {
                Text(
                    "Das Backup enthält ${backup.history.size} Trainings. Alle aktuellen Daten werden ersetzt."
                )
            },
            confirmButton = {
                TextButton({
                    restoreData = null
                    vm.runAction(close) { restore(backup) }
                }) {
                    Text("Ersetzen")
                }
            },
            dismissButton = { TextButton({ restoreData = null }) { Text("Abbrechen") } },
        )
    }
}
