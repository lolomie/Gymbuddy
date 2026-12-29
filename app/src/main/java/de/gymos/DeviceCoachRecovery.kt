package de.gymos

/** Persist only a bounded status, never a question, model output or training data. */
internal enum class DeviceCoachFailure(val message: String, val requiresRetry: Boolean = true) {
    INTERRUPTED("Die letzte Geräte-KI wurde unterbrochen. Der Basis-Coach bleibt aktiv. Das Modell ist weiterhin vorhanden."),
    SAFETY_UPDATE("Sicherheitsupdate: Geräte-KI bleibt zunächst ausgeschaltet. Du kannst sie bewusst erneut aktivieren."),
    BIND_FAILED("Der lokale Modellprozess konnte nicht gestartet werden. Basis-Coach aktiv."),
    WORKER_DIED("Der lokale Modellprozess wurde beendet. Basis-Coach aktiv; keine automatische Wiederholung."),
    WORKER_ERROR("Das Modell konnte keine Antwort erzeugen. Basis-Coach aktiv; bitte nur bewusst erneut versuchen."),
    PROTOCOL("Die Modellantwort konnte nicht gelesen werden. Basis-Coach aktiv."),
    BUSY("Der vorherige Modellprozess wird noch beendet. Basis-Coach aktiv."),
    REJECTED("Keine passende Modellantwort. Der Offline-Coach bleibt verfügbar.", false),
    TIMEOUT("Die Geräte-KI hat zu lange gebraucht. Basis-Coach aktiv; keine automatische Wiederholung."),
    STORAGE("Der Sicherheitsstatus konnte nicht gespeichert werden. Basis-Coach aktiv."),
    CANCELLED("Geräte-KI abgebrochen. Basis-Coach bleibt verfügbar.", false),
    RESOURCES("Zu wenig freie Ressourcen oder das Gerät ist zu warm. Der Offline-Coach bleibt verfügbar.", false),
}
internal data class DeviceCoachStartup(val enabled: Boolean, val failure: DeviceCoachFailure?)
internal fun deviceCoachStartup(previouslyEnabled: Boolean, pending: Boolean, updated: Boolean): DeviceCoachStartup = when {
    pending -> DeviceCoachStartup(false, DeviceCoachFailure.INTERRUPTED)
    updated && previouslyEnabled -> DeviceCoachStartup(false, DeviceCoachFailure.SAFETY_UPDATE)
    else -> DeviceCoachStartup(previouslyEnabled, null)
}
internal data class DeviceRequestResult(val answer: String? = null, val failure: DeviceCoachFailure? = null)
internal fun acceptedDeviceRequest(ok: Boolean, status: String?, answer: String?): DeviceRequestResult = when {
    ok && status == "answer" && !answer.isNullOrBlank() && answer.length <= 700 -> DeviceRequestResult(answer)
    ok -> DeviceRequestResult(failure = DeviceCoachFailure.PROTOCOL)
    else -> DeviceRequestResult(failure = when (status) {
        "runtime" -> DeviceCoachFailure.WORKER_ERROR
        "interrupted" -> DeviceCoachFailure.INTERRUPTED
        "timeout" -> DeviceCoachFailure.TIMEOUT
        "busy" -> DeviceCoachFailure.BUSY
        "resource" -> DeviceCoachFailure.RESOURCES
        "rejected" -> DeviceCoachFailure.REJECTED
        else -> DeviceCoachFailure.PROTOCOL
    })
}
