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

@Composable internal fun CloudConversationSettings(access: CloudCoachBeta) {
    val status by access.status.collectAsState()
    val busy by access.busy.collectAsState()
    val scope = rememberCoroutineScope()
    var invite by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val available = CONVERSATION_V2_AUTHORIZED && access.configured
    fun revoke() { scope.launch { notice = if (access.revoke()) "Zugang widerrufen." else "Lokal deaktiviert. Serverwiderruf steht noch aus." } }
    Heading("Cloud-Gespräch · Beta")
    Label(when {
        !available -> "Deaktiviert"
        status == CloudCoachBetaStatus.ENABLED -> "Freigegeben · jede Frage einzeln bestätigen"
        status == CloudCoachBetaStatus.REVOCATION_PENDING -> "Deaktiviert · Widerruf offen"
        status == CloudCoachBetaStatus.VERIFICATION_REQUIRED -> "Prüfung ausstehend"
        else -> "Nicht freigegeben"
    })
    if (!available) {
        Hint("Dieser Zugang ist in diesem Build noch nicht freigegeben. Es werden keine KI-Fragen gesendet.")
        if (status != CloudCoachBetaStatus.OFF) Primary("Zugang widerrufen", !busy) { revoke() }
    } else {
        Hint("Freiwilliger, separater Cloud-Gesprächszugang. Bei jeder Frage siehst und bestätigst du den genauen Text, Stil und ggf. ausgewählte Zahlen.")
        Hint("Der GYM.OS-Server erhält IP und pseudonymen Gerätezugang. Cloudflare Workers AI erhält den Fragetext und die gewählten Zahlen, keine Berechtigungsdaten. Keine Namen, Gesundheitsdaten, Gewichte oder Notizen eingeben. Textprüfung erkennt nicht alle privaten Angaben. KI kann sich irren. Gratis-Kontingent wird geteilt. Widerruf jederzeit; bereits übermittelte Angaben lassen sich nicht zurückrufen.")
        when (status) {
            CloudCoachBetaStatus.ENABLED -> {
                Hint("Normale Fragen bleiben lokal. Wähle im Coach ausdrücklich Cloud-Frage vorbereiten, um die Daten einzeln zu bestätigen.")
                Primary("Zugang widerrufen", !busy) { revoke() }
            }
            CloudCoachBetaStatus.REVOCATION_PENDING -> Primary("Widerruf erneut versuchen", !busy) { revoke() }
            CloudCoachBetaStatus.OFF, CloudCoachBetaStatus.VERIFICATION_REQUIRED -> {
                if (status == CloudCoachBetaStatus.VERIFICATION_REQUIRED) {
                    Primary("Zugang prüfen", !busy) { scope.launch { notice = if (access.verify()) "Zugang bestätigt. Jede Frage einzeln bestätigen." else "Zugang noch nicht bestätigt." } }
                    TextButton({ revoke() }, enabled = !busy) { Text("Anmeldung widerrufen") }
                }
                OutlinedTextField(invite, { invite = it.take(128) }, label = { Text("Einladung für Cloud-Gespräch v2") }, singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = consent, enabled = !busy, role = Role.Checkbox, onValueChange = { consent = it }), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(consent, null, enabled = !busy)
                    Text("Ich stimme dem Cloud-Gespräch v2 zu.", Modifier.weight(1f).padding(start = 4.dp))
                }
                Primary("Zugang freischalten", consent && !busy && CloudCoachBetaCredential.validInvite(invite.trim())) {
                    if (!consent || busy) return@Primary
                    val code = invite.trim(); invite = ""; consent = false
                    scope.launch { notice = if (access.enroll(code,true)) "Zugang bestätigt. Jede Frage einzeln bestätigen." else "Einladung nicht bestätigt. Bitte Zugang prüfen." }
                }
            }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (notice.isNotBlank()) Hint(notice)
}
