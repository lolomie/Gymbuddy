package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun CoachEvidenceList(ids: List<String>, openOriginal: (String) -> Unit) {
    val sources = CoachEvidenceRegistry.resolve(ids)
    var failed by remember { mutableStateOf(false) }
    Hint("Allgemeines Wissen mit redaktionell geprüften Quellen. KI-Formulierungen sind nicht einzeln geprüft.")
    if (sources.isEmpty()) Hint("Keine passende geprüfte Quelle in der Offline-Sammlung.")
    sources.forEach { source ->
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Heading(source.title, 18)
            Hint("${source.publisher} · ${source.publication}")
            Text(source.supports)
            Hint(source.limits)
            source.doi?.let { Hint("DOI: $it") }
            Hint("Geprüft: ${source.checkedDate}")
            TextButton(onClick = {
                val url = CoachEvidenceRegistry.originalUrl(source.id)
                failed = if (url == null) true else try { openOriginal(url); false } catch (_: Exception) { true }
            }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Originalquelle öffnen") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    if (failed) Hint("Quelle konnte nicht geöffnet werden. Prüfe Browser oder Verbindung.")
}
