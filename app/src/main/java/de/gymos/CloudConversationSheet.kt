package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

/** Separate explicit modal; normal local send can never reach the V2 gateway. */
@Composable internal fun CloudConversationSheet(vm: GymViewModel, a: Analysis, initial: String, captured: CoachChoice, close: () -> Unit) {
    var question by remember { mutableStateOf(initial.take(420)) }
    var style by remember { mutableStateOf(a.data.options.persona.takeIf { it in conversationStyles } ?: "Mentor") }
    var includeFacts by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<ConversationPreview?>(null) }
    var local by remember { mutableStateOf<Answer?>(null) }
    var answer by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var showLocal by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    val current by vm.coachChoice.collectAsState()
    val status by vm.cloudConversation.status.collectAsState()
    LaunchedEffect(current,status) {
        if (current != captured || status != CloudCoachBetaStatus.ENABLED || !vm.canSendConversation(captured)) {
            job?.cancel(); close()
        }
    }
    fun invalidate() { preview = null; answer = null; local = null; notice = ""; showLocal = false }
    Sheet("Cloud-Frage", { job?.cancel(); close() }) {
        Hint("Freiwillig. Nur die angezeigte Frage, Stil und ggf. ausgewählte Zahlen werden gesendet. Keine Identität, Gewichte, Gesundheitsdaten oder Notizen eingeben. Textprüfung erkennt nicht alle privaten Angaben. KI kann sich irren.")
        if (!sending && preview == null) {
            OutlinedTextField(question, { question = it.take(420); includeFacts = false; invalidate() }, modifier = Modifier.fillMaxWidth(), label = { Text("Frage für Cloud-KI") }, maxLines = 5)
            WrappedChoices(conversationStyles.toList(), style) { style = it; invalidate() }
            Primary("Vorschau prüfen", validConversationQuestion(question.trim()) && vm.canSendConversation(captured)) {
                val verified = LocalCoach.ask(a, Question(question.trim()))
                local = verified
                if (verified.painStop || verified.nutritionSourceIds.isNotEmpty()) {
                    notice = "Diese Frage bleibt lokal. Gesundheits- und Ernährungsfragen werden nicht an diesen Dienst gesendet."
                    return@Primary
                }
                preview = ConversationPreview(question.trim(), style, null)
            }
            if (question.isNotBlank() && !validConversationQuestion(question.trim())) Hint("Frage ist zu kurz, zu lang oder enthält Angaben, die nicht gesendet werden dürfen.")
        }
        preview?.let { p ->
            Text("Diese Frage wird gesendet", style = MaterialTheme.typography.titleMedium)
            Text(p.question)
            Hint("Stil: ${p.style}")
            val possible = local?.cloudCoachBetaRequest(p.style)?.facts
            if (possible != null && !sending && answer == null) Toggle("Trainingszahlen hinzufügen", includeFacts) {
                includeFacts = it; preview = ConversationPreview(p.question,p.style,if (it) possible else null)
            }
            p.facts?.let { f -> Hint("${f.sessions} Einheiten · ${f.workingSets} Arbeitssätze" + (f.repetitionsDelta?.let { " · Wiederholungsänderung $it" } ?: "") + if (f.truncated) " · begrenzter Ausschnitt" else "") } ?: Hint("Keine Trainingsdaten zusätzlich")
            if (!sending && answer == null) {
                Primary("Diese Angaben senden", p.valid() && vm.canSendConversation(captured)) {
                    if (sending) return@Primary
                    val permit = p.confirm() ?: return@Primary
                    sending = true; notice = ""
                    job = scope.launch {
                        try {
                            answer = vm.sendConversation(captured,permit)
                            if (answer == null) { preview = null; includeFacts = false; notice = "Keine Cloud-Antwort. Die Frage bleibt lokal auswertbar; keine automatische Wiederholung." }
                        } finally { sending = false }
                    }
                }
                TextButton({ includeFacts = false; invalidate() }) { Text("Angaben bearbeiten") }
            }
        }
        if (sending) {
            Hint("Cloud-KI antwortet …")
            TextButton({ job?.cancel(); preview = null; includeFacts = false; notice = "Abgebrochen. Bereits übertragene Angaben lassen sich nicht zurückrufen." }) { Text("Abbrechen") }
        }
        answer?.let {
            Label("Cloud-KI · Beta"); Text(it)
            if (local?.evidence?.isNotEmpty() == true) TextButton({ showLocal = !showLocal }) { Text(if (showLocal) "Lokale Analyse ausblenden" else "Lokale Analyse ansehen") }
            TextButton({ includeFacts = false; invalidate(); question = "" }) { Text("Neue Frage") }
        }
        if (!sending && (answer == null || showLocal)) local?.let { Label("Offline-Coach"); Text(it.text) }
        if (notice.isNotEmpty()) Hint(notice)
    }
}
