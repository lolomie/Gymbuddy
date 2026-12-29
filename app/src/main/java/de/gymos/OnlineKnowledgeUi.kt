package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun OnlineKnowledgeSheet(client: OnlineKnowledgeClient, close: () -> Unit) {
    var topic by remember { mutableStateOf<OnlineKnowledgeTopic?>(null) }
    var question by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf<OnlineKnowledgeReply?>(null) }
    var generation by remember { mutableLongStateOf(0L) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    fun clearRequest() {
        generation += 1
        job?.cancel(); job = null; busy = false; reply = null
    }
    Sheet("Online-Wissenscoach", {
        clearRequest(); consent = false; close()
    }) {
        Label("Allgemeines Wissen · optional")
        Hint("Zehn feste Themen. Dein persönlicher Offline-Coach bleibt verfügbar.")
        OutlinedTextField(question, { raw ->
            clearRequest()
            question = raw.take(221) // 221 sentinel is rejected, never accepts a truncated long input
            topic = recognizeOnlineKnowledgeTopic(question)
            showSources = false
        }, Modifier.fillMaxWidth(), label = { Text("Frage oder Thema · bleibt lokal") },
            placeholder = { Text("Was bedeutet RIR?") }, maxLines = 3, shape = rounded)
        if (question.isNotBlank()) {
            val recognized = topic
            Hint(if (recognized != null) "Erkanntes Thema: ${recognized.editorial.label}. Online wird nur dieses allgemeine Thema erklärt, nicht dein genauer Fragetext."
                else "Nicht eindeutig erkannt. Diese Frage bleibt lokal. Für persönliche Fragen nutze den Offline-Coach.")
            TextButton(onClick = { clearRequest(); question = ""; topic = null; showSources = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Frage löschen") }
        }
        Box {
            Action((topic?.editorial?.label ?: "Thema auswählen") + " ▾") { choosing = true }
            DropdownMenu(choosing, { choosing = false }) {
                OnlineKnowledgeTopic.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(option.editorial.label) }, onClick = {
                        clearRequest(); question = ""; topic = option; showSources = false; choosing = false
                    }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        Hint("Als Frageinhalt wird nur die ausgewählte Themenkennung gesendet. Keine Trainingsdaten, persönlichen Angaben, freien Fragetexte oder CREW-Identität. Der Dienst verarbeitet technische Zugangsdaten und Verbindungsdaten.")
        Toggle("Online-Anfrage erlauben", consent) { accepted ->
            clearRequest(); consent = accepted
        }
        Primary("Online nachfragen", consent && topic != null && !busy) {
            val current = topic ?: return@Primary
            if (!consent || busy) return@Primary
            val request = ++generation
            reply = null; busy = true
            job = scope.launch {
                try {
                    val result = askOnlineKnowledge(client, current, consent = true)
                    if (generation == request && topic == current && consent) reply = result
                } finally { if (generation == request) busy = false }
            }
        }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton({ clearRequest() }) { Text("Abbrechen") }
        }
        when (val result = reply) {
            is OnlineKnowledgeReply.Explanation -> {
                HorizontalDivider()
                Label("Online-KI · nicht einzeln quellengeprüft")
                Text(result.text)
            }
            is OnlineKnowledgeReply.Failure -> Hint(when (result.reason) {
                OnlineKnowledgeFailure.LIMITED -> "Online-Kontingent erreicht. Offline-Wissen bleibt verfügbar."
                OnlineKnowledgeFailure.TIMEOUT -> "Online-Antwort dauert zu lange. Offline-Wissen bleibt verfügbar."
                OnlineKnowledgeFailure.DISABLED -> "Online-KI ist derzeit nicht freigeschaltet."
                else -> "Online-KI ist gerade nicht verfügbar. Offline-Wissen bleibt verfügbar."
            })
            null -> Unit
        }
        val selection = topic
        if (selection != null) {
            Label("Geprüftes Offline-Wissen")
            Text(selection.editorial.answer)
            TextButton({ showSources = !showSources }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (showSources) "Quellen schließen" else "Quellen ansehen · ${selection.editorial.sourceIds.size}")
            }
            if (showSources) CoachEvidenceList(selection.editorial.sourceIds, uriHandler::openUri)
        }
    }
}
