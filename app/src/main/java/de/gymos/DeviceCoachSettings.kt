package de.gymos

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun DeviceCoachSettings(onLocalPreferenceChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val device = remember(context) { DeviceCoach.get(context) }
    val state by device.state.collectAsState()
    val scope = rememberCoroutineScope()
    var importer by remember { mutableStateOf<Job?>(null) }
    var showInfo by remember { mutableStateOf(false) }
    var technicalStatus by remember { mutableStateOf<String?>(null) }
    var openError by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && importer?.isActive != true) {
            onLocalPreferenceChanged(false)
            importer = scope.launch { device.importModel(uri) }
        }
    }
    Panel {
        Heading("Geräte-KI")
        Hint("Basis · ohne Modelldownload, Konto oder Internet. Der regelbasierte Offline-Coach bleibt immer verfügbar.")
        TextButton(onClick = { onLocalPreferenceChanged(false) }) { Text("Basis-Coach verwenden") }
        Hint("Lite · ${DeviceCoachTiers.liteBlockReason}")
        Text("Standard · Qwen3-0.6B")
        when {
            !state.runtimeAvailable -> {
                Hint("Standard-KI ist in diesem Update nicht enthalten. Der Offline-Coach funktioniert weiterhin.")
                if (state.installed) {
                    Hint("Dein bereits importiertes Modell bleibt gespeichert.")
                    if (!state.busy) Confirm("Modell entfernen", "Nur das heruntergeladene KI-Modell und seinen Cache löschen? Deine Trainingsdaten bleiben erhalten.") {
                        onLocalPreferenceChanged(false)
                        scope.launch { device.removeModel() }
                    }
                }
            }
            !state.supportedDevice -> Hint("Dieses Gerät erfüllt die aktuellen Anforderungen nicht. Der Offline-Coach bleibt verfügbar.")
            else -> {
                Hint(if (state.installed) "Modell installiert · lokal, wenn Ressourcen ausreichen" else "Optional · einmalig 614 MB · danach offline")
                state.progress?.let { progress ->
                    Text("Modell wird geprüft · ${(progress * 100).toInt()} %")
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Action("Abbrechen") { importer?.cancel() }
                } ?: run {
                    if (state.installed) {
                        Toggle("Standard-KI verwenden", state.enabled) {
                            onLocalPreferenceChanged(it)
                        }
                        Hint("Aus = Basis-Coach. Standard verarbeitet lokal und wechselt bei Modell- oder Ressourcenfehlern zur Basis, niemals automatisch zur Cloud.")
                        if (!state.busy) Confirm("Modell entfernen", "Nur das heruntergeladene KI-Modell und seinen Cache löschen? Deine Trainingsdaten bleiben erhalten.") {
                            onLocalPreferenceChanged(false)
                            scope.launch { device.removeModel() }
                        }
                    } else {
                        Primary("Standard importieren", !state.busy && DeviceCoachTiers.canOfferDownload(DeviceCoachTier.STANDARD, state.supportedDevice)) { picker.launch(arrayOf("*/*")) }
                        TextButton(onClick = {
                            openError = runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DeviceCoachArtifact.URL)))
                            }.isFailure
                        }, enabled = DeviceCoachTiers.canOfferDownload(DeviceCoachTier.STANDARD, state.supportedDevice)) { Text("Standard herunterladen") }
                        if (openError) Hint("Kein Browser verfügbar. Importiere die geprüfte Modelldatei manuell.")
                    }
                }
                TextButton(onClick = { showInfo = !showInfo }) { Text(if (showInfo) "Weniger anzeigen" else "Datenschutz & Anforderungen") }
                if (showInfo) {
                    Hint("Qwen3-0.6B (Apache 2.0) verarbeitet ausgewählte Trainingsfakten auf deinem Gerät. Keine Namen, Notizen oder die Freitextfrage im Modell-Prompt. Keine Anmeldung nötig. Der optionale Download öffnet einen Browser; GYM.OS sendet keine Trainingsdaten dorthin. Empfohlen sind ein modernes 64-Bit-ARM-Gerät, mindestens 6 GB RAM und ausreichend freier Speicher. Keine medizinischen Diagnosen oder automatisch geänderten Trainingspläne.")
                }
            }
        }
        state.message?.let { Hint(it) }
        DeviceCoachDiagnosticStatus(state.busy, technicalStatus) { scope.launch { technicalStatus = device.technicalStatus() } }
    }
}

/** Status rendering is independent of model generation and only requests on explicit tap. */
@Composable
internal fun DeviceCoachDiagnosticStatus(busy: Boolean, technicalStatus: String?, onShow: () -> Unit) {
    if (!busy) TextButton(onClick = onShow) {
        Text(if (technicalStatus == null) "Technischen Status anzeigen" else "Technischen Status aktualisieren")
    }
    technicalStatus?.let { Hint(it); Hint("Nur lokal sichtbar. Keine Fragen, Trainingsdaten oder Protokollinhalte werden übertragen.") }
}
