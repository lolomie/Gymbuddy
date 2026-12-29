package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings component, independent of engine selection. No invitation is retained by rememberSaveable. */
@Composable
internal fun CloudCoachBetaSettings(
    access: CloudCoachBeta,
    selected: Boolean = false,
    onSelectedChange: (Boolean) -> Unit = {},
) {
    val status by access.status.collectAsState()
    val busy by access.busy.collectAsState()
    val scope = rememberCoroutineScope()
    var invitation by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Heading("Cloud-KI · Beta")
        Label(
            when {
                !access.configured -> "Nicht verfügbar"
                busy -> "Zugang wird geprüft"
                status == CloudCoachBetaStatus.ENABLED -> if (selected) "Aktiv" else "Freigegeben · aus"
                status == CloudCoachBetaStatus.VERIFICATION_REQUIRED -> "Prüfung ausstehend"
                status == CloudCoachBetaStatus.REVOCATION_PENDING -> "Deaktiviert · Widerruf offen"
                else -> "Aus"
            }
        )
        Hint("Optionale KI-Einordnung ohne Nutzerkonto. Beim App-Start bleibt Cloud-KI aus; dein Zugang bleibt freigegeben.")
        if (!access.configured) {
            Hint("Dieser Build hat keinen Cloud-Endpunkt.")
            return@Column
        }
        TextButton(
            onClick = { details = !details },
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text(if (details) "Datendetails schließen" else "Datennutzung ansehen") }
        if (details) {
            Hint(
                "Nur bei Bilanz und Satzvergleich: Anzahl Einheiten, Arbeitssätze, Wiederholungsänderung, Zeitraum und Stil. Kein Fragetext, Übungsname, Gewicht, Gesundheitswert oder Notiz."
            )
            Hint(
                "Unser Server erhält die Anfragen über HTTPS und nutzt Cloudflare Workers AI (Mistral). IP-Adresse und pseudonymer Gerätezugang sind für den Dienst erforderlich; die Inhalte werden nicht in GYM.OS-Verläufen gespeichert."
            )
            Hint(
                "Einladung erforderlich. Das Gratis-Kontingent wird geteilt. Bei Störungen, Limit oder Widerruf bleibt die Antwort lokal."
            )
        }
        when (status) {
            CloudCoachBetaStatus.ENABLED -> {
                Toggle("Cloud-KI verwenden", selected, onSelectedChange)
                Button(
                    onClick = {
                        notice = ""
                        onSelectedChange(false)
                        scope.launch {
                            if (!access.revoke()) notice = "Lokal aus. Bitte Widerruf online erneut versuchen."
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Cloud-KI widerrufen") }
            }
            CloudCoachBetaStatus.REVOCATION_PENDING -> {
                Hint("Es werden keine KI-Fragen mehr online gesendet. Der Serverwiderruf kann ohne Internet warten.")
                Primary("Widerruf erneut versuchen", enabled = !busy) {
                    notice = ""
                    scope.launch {
                        if (!access.revoke()) notice = "Noch nicht erreichbar. Deine Cloud-KI bleibt ausgeschaltet."
                    }
                }
            }
            CloudCoachBetaStatus.OFF, CloudCoachBetaStatus.VERIFICATION_REQUIRED -> {
                if (status == CloudCoachBetaStatus.VERIFICATION_REQUIRED) {
                    Hint("Der einmalige Einladungszugang ist noch nicht bestätigt.")
                    Primary("Zugang prüfen", enabled = !busy) {
                        notice = ""
                        scope.launch {
                            if (!access.verify()) notice = "Noch nicht freigegeben oder nicht erreichbar."
                            else notice = "Zugang bestätigt. Wähle Cloud-KI verwenden, wenn du online fragen möchtest."
                        }
                    }
                    TextButton(
                        onClick = {
                            notice = ""
                            scope.launch {
                                if (!access.revoke()) notice = "Lokal aus. Bitte Widerruf erneut versuchen."
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Anmeldung widerrufen") }
                }
                // Material terms are visible before consent, independent of optional details.
                Hint("Gesendet: Zeitraum, Zahl der Einheiten und Arbeitssätze, Wiederholungsänderung, Stil. Keine Freitexte, Gewichte oder Gesundheitswerte.")
                Hint("Cloudflare Workers AI (Mistral) ordnet die Zahlen ein. Der GYM.OS-Server sieht IP und pseudonymen Zugang. Freiwillig, jederzeit widerrufbar.")
                OutlinedTextField(
                    value = invitation,
                    onValueChange = { invitation = it.take(128) },
                    label = { Text("Einmaliger Einladungscode") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(
                        value = consent,
                        enabled = !busy,
                        role = Role.Checkbox,
                        onValueChange = { consent = it },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = consent, onCheckedChange = null, enabled = !busy)
                    Text("Ich erlaube die Cloud-KI.", Modifier.weight(1f).padding(start = 4.dp))
                }
                val ready = consent && CloudCoachBetaCredential.validInvite(invitation.trim()) && !busy
                val activate: () -> Unit = activate@{
                    if (!consent || busy || !CloudCoachBetaCredential.validInvite(invitation.trim()))
                        return@activate
                    val code = invitation.trim()
                    invitation = ""
                    consent = false
                    notice = ""
                    scope.launch {
                        if (!access.enroll(code, consentAccepted = true)) notice =
                            "Einladung nicht bestätigt. Bitte Zugang prüfen oder einen gültigen Code verwenden."
                        else notice = "Einladung bestätigt. Wähle Cloud-KI verwenden, wenn du online fragen möchtest."
                    }
                    Unit
                }
                if (status == CloudCoachBetaStatus.OFF)
                    Primary("Cloud-Zugang freischalten", enabled = ready, action = activate)
                else
                    OutlinedButton(
                        onClick = activate,
                        enabled = ready,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) { Text("Einladung erneut eingeben") }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!busy && notice.isNotBlank()) Hint(notice)
    }
}
