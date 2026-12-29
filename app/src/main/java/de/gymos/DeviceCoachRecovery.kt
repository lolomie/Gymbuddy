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
    RUNTIME_UNAVAILABLE("Diese Geräte-KI ist in diesem Build nicht verfügbar.", false),
    UNSUPPORTED_ARCH("Die Geräte-KI benötigt 64-Bit-ARM-Unterstützung.", false),
    LOW_RAM_DEVICE("Android stuft dieses Gerät als ressourcenarm ein. Basis-Coach bleibt verfügbar.", false),
    TOTAL_RAM("Der Arbeitsspeicher reicht für die Standard-KI nicht aus.", false),
    AVAILABLE_RAM("Zu wenig freier Arbeitsspeicher für die Standard-KI.", false),
    LOW_MEMORY("Android meldet gerade Speicherdruck. Basis-Coach bleibt verfügbar.", false),
    THERMAL_SEVERE("Das Gerät ist derzeit zu warm für die Standard-KI.", false),
    RESOURCE_UNKNOWN("Ressourcen konnten nicht sicher geprüft werden. Basis-Coach bleibt verfügbar.", false),
    MODEL_UNAVAILABLE("Das geprüfte Modell ist gerade nicht verfügbar.", false),
    CACHE_UNAVAILABLE("Der lokale Modellcache konnte nicht vorbereitet werden.", false),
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
        "low_ram_device" -> DeviceCoachFailure.LOW_RAM_DEVICE
        "low_memory" -> DeviceCoachFailure.LOW_MEMORY
        "available_ram" -> DeviceCoachFailure.AVAILABLE_RAM
        "thermal_severe" -> DeviceCoachFailure.THERMAL_SEVERE
        "resource_unknown" -> DeviceCoachFailure.RESOURCE_UNKNOWN
        "cache_unavailable" -> DeviceCoachFailure.CACHE_UNAVAILABLE
        "rejected" -> DeviceCoachFailure.REJECTED
        else -> DeviceCoachFailure.PROTOCOL
    })
}

/** Pure preflight: original conservative Standard thresholds; no model or network invoked. */
internal data class ResourceSnapshot(
    val runtime: Boolean, val arm64: Boolean, val lowRamDevice: Boolean?,
    val totalBytes: Long?, val availableBytes: Long?, val thresholdBytes: Long?,
    val lowMemory: Boolean?, val thermalStatus: Int?, val thermalApiAvailable: Boolean,
)
internal fun standardBlock(s: ResourceSnapshot, installed: Boolean, enabled: Boolean): DeviceCoachFailure? = when {
    !s.runtime -> DeviceCoachFailure.RUNTIME_UNAVAILABLE
    !s.arm64 -> DeviceCoachFailure.UNSUPPORTED_ARCH
    s.lowRamDevice == null || s.totalBytes == null || s.availableBytes == null || s.lowMemory == null ||
        s.totalBytes <= 0L || s.availableBytes < 0L -> DeviceCoachFailure.RESOURCE_UNKNOWN
    s.lowRamDevice -> DeviceCoachFailure.LOW_RAM_DEVICE
    s.totalBytes < DeviceCoachArtifact.MIN_TOTAL_RAM -> DeviceCoachFailure.TOTAL_RAM
    !installed -> DeviceCoachFailure.MODEL_UNAVAILABLE
    !enabled -> DeviceCoachFailure.CANCELLED
    s.lowMemory -> DeviceCoachFailure.LOW_MEMORY
    s.availableBytes < DeviceCoachArtifact.MIN_AVAILABLE_RAM -> DeviceCoachFailure.AVAILABLE_RAM
    s.thermalApiAvailable && (s.thermalStatus == null || s.thermalStatus !in 0..6) -> DeviceCoachFailure.RESOURCE_UNKNOWN
    s.thermalApiAvailable && (s.thermalStatus ?: 0) >= 3 -> DeviceCoachFailure.THERMAL_SEVERE
    else -> null
}
internal enum class DeviceAttemptPhase { APP_PREFLIGHT, BEFORE_IPC, WORKER_RESULT, SUCCESS }
internal fun ResourceSnapshot.technicalText(): String {
    fun mib(bytes: Long?) = bytes?.takeIf { it >= 0L }?.let { "${it / 1048576L} MiB" } ?: "unbekannt"
    val thermal = if (!thermalApiAvailable) "nicht verfügbar" else when (thermalStatus) {
        0 -> "normal"; 1 -> "leicht"; 2 -> "moderat"; 3 -> "stark"
        4 -> "kritisch"; 5 -> "Notfall"; 6 -> "Abschaltung"; else -> "unbekannt"
    }
    val pressure = when (lowMemory) { true -> "ja"; false -> "nein"; null -> "unbekannt" }
    return "Aktuell frei: ${mib(availableBytes)} von ${mib(totalBytes)}. Standard benötigt mindestens ${mib(DeviceCoachArtifact.MIN_AVAILABLE_RAM)} frei und ${mib(DeviceCoachArtifact.MIN_TOTAL_RAM)} gesamt. Android-Speicherdruck: $pressure. Android-Temperaturstatus: $thermal."
}
