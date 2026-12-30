package de.gymos

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

/** Widget/deep-link entry is explicit; nothing is loaded until confirmation. */
@Composable
internal fun CrewEntryConfirmation(pending: Boolean, decide: (Boolean) -> Unit) {
    if (pending) AlertDialog(
        onDismissRequest = { decide(false) },
        title = { Text("CREW öffnen?") },
        text = { Text("CREW lädt private Beiträge und prüft deinen Zugang online. Dein Training funktioniert auch ohne CREW.") },
        confirmButton = { TextButton(onClick = { decide(true) }) { Text("CREW öffnen") } },
        dismissButton = { TextButton(onClick = { decide(false) }) { Text("Offline bleiben") } },
    )
}
