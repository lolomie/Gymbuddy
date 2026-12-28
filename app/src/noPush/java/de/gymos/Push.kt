package de.gymos

import android.content.Context
import androidx.compose.runtime.Composable

@Composable
internal fun PushSettings(client: CrewClient) {
    Hint("Nachrichten erscheinen beim Öffnen in der Inbox. Geräte-Push ist in diesem Build aus.")
}

internal fun Context.stopCrewPush() = Unit
