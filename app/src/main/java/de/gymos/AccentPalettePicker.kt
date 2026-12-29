package de.gymos

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Changes only an in-sheet sample until an explicit, permitted apply action. */
@Composable
internal fun AccentPalettePicker(selected: String, previewAllowed: Boolean, onApply: (String) -> Unit) {
    var draft by rememberSaveable(selected) { mutableStateOf(accentPalette(selected).id) }
    var lightSample by rememberSaveable { mutableStateOf(false) }
    Hint(if (previewAllowed) "Designvorschau · kostenfreier Test. Gilt nur auf diesem Gerät."
        else "Vorschau aller Farben. Standard-Lime ist aktiv; weitere Farben sind noch nicht freigegeben.")
    WrappedChoices(
        listOf("Dunkle Vorschau", "Helle Vorschau"),
        if (lightSample) "Helle Vorschau" else "Dunkle Vorschau",
    ) { lightSample = it == "Helle Vorschau" }
    GymTheme(lightSample, draft) {
        Surface(color = MaterialTheme.colorScheme.surface, shape = rounded) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("Beispiel")
                Heading("Deine nächste Einheit", 20)
                Surface(color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, shape = rounded) {
                    Text("Training starten · Vorschau", Modifier.padding(12.dp))
                }
            }
        }
    }
    Column(Modifier.fillMaxWidth().selectableGroup()) {
        accentPalettes.forEach { palette ->
            Row(
                Modifier.fillMaxWidth().selectable(draft == palette.id, role = Role.RadioButton) { draft = palette.id }
                    .heightIn(min = 56.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(24.dp).background(palette.brightColor, rounded))
                Box(Modifier.size(24.dp).background(palette.deepColor, rounded))
                Text(palette.label, Modifier.weight(1f))
                RadioButton(selected = draft == palette.id, onClick = null)
            }
        }
    }
    Primary("Akzent übernehmen", canApplyAccent(draft, previewAllowed) && draft != accentPalette(selected).id) {
        if (canApplyAccent(draft, previewAllowed)) onApply(draft)
    }
}
