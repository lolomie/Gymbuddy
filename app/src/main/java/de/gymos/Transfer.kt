package de.gymos

import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.*

fun Context.shareText(text: String, vm: GymViewModel) =
    launchExternal(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
            "Teilen",
        ),
        vm,
    )

fun Context.sendJson(text: String, vm: GymViewModel) {
    runCatching {
            val dir = File(cacheDir, "sharing").apply { mkdirs() }
            dir.listFiles()
                ?.filter { System.currentTimeMillis() - it.lastModified() > 86400000 }
                ?.forEach { it.delete() }
            val file = File(dir, "GYM-OS-${uid()}.json").apply { writeText(text) }
            val uri = FileProvider.getUriForFile(this, "de.gymos.files", file)
            launchExternal(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND)
                        .setType("application/json")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    "JSON teilen",
                ),
                vm,
            )
        }
        .onFailure { vm.message.value = "Teilen fehlgeschlagen." }
}

@Composable
fun JsonActions(json: String, vm: GymViewModel) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val save =
        rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
            if (uri != null)
                scope.launch {
                    vm.message.value =
                        try {
                            withContext(Dispatchers.IO) {
                                checkNotNull(c.contentResolver.openOutputStream(uri, "wt")).use {
                                    it.write(json.toByteArray())
                                }
                                check(
                                    checkNotNull(c.contentResolver.openInputStream(uri))
                                        .readTransfer() == json
                                )
                            }
                            "Datei geprüft · ${json.toByteArray().size} Byte"
                        } catch (_: Exception) {
                            "Datei konnte nicht geprüft werden."
                        }
                }
        }
    Action("JSON speichern") { save.launch("GYM-OS-${System.currentTimeMillis()}.json") }
    Action("JSON teilen") { c.sendJson(json, vm) }
}

@Composable
fun ImportSheet(data: Snapshot, vm: GymViewModel, initial: String, close: () -> Unit) {
    val c = LocalContext.current
    var raw by remember(initial) { mutableStateOf(initial) }
    val playlist = remember(initial) { sharedPlaylist(initial) }
    if (playlist != null) {
        PlaylistEditor(playlist, vm, close)
        return
    }
    var file by remember { mutableStateOf<PlanFile?>(null) }
    var error by remember { mutableStateOf("") }
    var mapping by remember { mutableStateOf(mapOf<FileMove, Exercise>()) }
    var editor by remember { mutableStateOf<PlanDraft?>(null) }
    var choose by remember { mutableStateOf<FileMove?>(null) }
    val scope = rememberCoroutineScope()
    fun read(text: String) {
        raw = text
        file = null
        error = ""
        try {
            val p = parsePlan(text)
            mapping =
                p.days
                    .flatMap { it.exercises }
                    .distinct()
                    .mapNotNull { m -> m.matches(data.exercises).singleOrNull()?.let { m to it } }
                    .toMap()
            file = p
        } catch (e: Exception) {
            error = "JSON prüfen · " + e.message.orEmpty().substringBefore("JSON input").take(150)
        }
    }
    LaunchedEffect(initial) { if (initial.isNotEmpty()) read(initial) }
    val load =
        rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    try {
                        read(
                            withContext(Dispatchers.IO) {
                                checkNotNull(c.contentResolver.openInputStream(uri)).readTransfer()
                            }
                        )
                    } catch (_: Exception) {
                        error = "Datei nicht lesbar oder größer als 192 KiB."
                    }
                }
        }
    Sheet("KI-Planimport", close) {
        val plan = file
        if (plan == null) {
            var brief by remember {
                mutableStateOf(
                    listOfNotNull(
                            data.phase?.mode,
                            data.profile?.budget?.takeIf { it > 0 }?.let { "$it Minuten" },
                            data.profile
                                ?.availableDays()
                                ?.takeIf { it.isNotEmpty() }
                                ?.let { "Tage $it" },
                        )
                        .joinToString()
                )
            }
            Title(if (error.isBlank()) "Dein KI-Plan." else "Datei prüfen")
            var custom by remember { mutableStateOf(false) }
            var paste by remember { mutableStateOf(raw.isNotEmpty()) }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            Route("KI-Anleitung", "Wünsche anpassen") { custom = !custom }
            if (custom)
                Field("Ziel, Tage, Zeit, Geräte, Erfahrung und Wünsche", brief) {
                    brief = it.take(1000)
                }
            val schema = remember {
                c.resources.openRawResource(R.raw.plan_schema).bufferedReader().use {
                    it.readText()
                }
            }
            val prompt =
                "Erstelle einen Krafttrainingsplan für GYM.OS. Wünsche: $brief. Antworte nur mit gültigem JSON gemäß Schema. Deutsche Übungsnamen und gear verwenden, keine IDs erfinden. weekday 1 = Montag, minute optional ab Mitternacht. low ≤ high, step in kg. Keine doppelten Übungen pro Tag.\n$schema"
            Action("KI-Prompt kopieren") {
                c.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Training", prompt))
            }
            if (custom) Action("Prompt teilen") { c.shareText(prompt, vm) }
            Spacer(Modifier.weight(1f))
            Primary("JSON-Datei auswählen") { load.launch(arrayOf("*/*")) }
            if (!paste) Action("JSON-Text einfügen") { paste = true }
            if (paste)
                OutlinedTextField(
                    raw,
                    { if (it.length <= FILE_LIMIT) raw = it else error = "Datei zu groß." },
                    label = { Text("JSON einfügen") },
                    maxLines = 5,
                )
            if (paste) Action("Vorschau") { read(raw) }
        } else {
            Heading(plan.name)
            Hint(
                "Als inaktiven Plan hinzufügen. Die Wochenplanung bleibt bis zur Aktivierung unverändert."
            )
            for (d in plan.days) {
                Label(
                    weekdays[d.weekday - 1] + " · " + d.name + " " + d.minute?.timeLabel().orEmpty()
                )
                for (m in d.exercises) {
                    Route(
                        mapping[m]?.label
                            ?: "Zuordnen · " + (m.name ?: m.id) + " " + m.gear.orEmpty(),
                        m.goal.run { "$count × $low–$high · $seconds s · +${step.fmt()} kg" },
                    ) {
                        choose = m
                    }
                }
            }
            val ready = plan.days.all { d -> d.exercises.all { it in mapping } }
            val merged =
                data.copy(exercises = (data.exercises + mapping.values).distinctBy { it.id })
            val draft =
                remember(plan, mapping) { runCatching { plan.draftWith(mapping) }.getOrNull() }
            val same =
                draft?.let { new ->
                    data.plans.firstOrNull {
                        data.edit(it).file(data).signature() == new.file(merged).signature()
                    }
                }
            if (same != null) {
                Hint("Dieser Plan existiert bereits.")
                Action("Bestehenden Plan öffnen") { editor = data.edit(same) }
            } else if (data.plans.any { it.name.normal() == plan.name.normal() })
                Hint("Ein Plan hat denselben Namen. Du kannst den neuen Plan umbenennen.")
            if (!ready) Hint("Bitte offene Übungen zuordnen.")
            else if (draft == null) Hint("Eine Übung ist doppelt zugeordnet.")
            Primary(
                if (same == null) "Prüfen und anpassen" else "Als Kopie vorbereiten",
                draft != null,
            ) {
                editor = draft
            }
            Action("JSON bearbeiten") { file = null }
            editor?.let { draftToEdit ->
                PlanEditor(
                    draftToEdit,
                    merged,
                    vm,
                    importing = draftToEdit.plan.id != same?.id,
                    added =
                        mapping.values
                            .filter { e -> data.exercises.none { it.id == e.id } }
                            .distinctBy { it.id },
                    onSaved = close,
                ) {
                    editor = null
                }
            }
        }
        if (file != null && error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    }
    choose?.let { m ->
        var pick by remember { mutableStateOf(false) }
        var muscle by remember { mutableStateOf(muscles.first()) }
        Sheet("Übung zuordnen", { choose = null }) {
            Heading(m.name ?: m.id.orEmpty())
            Hint(m.gear.orEmpty())
            Action("Aus Bibliothek wählen") { pick = true }
            if (m.name != null && m.gear != null && m.matches(data.exercises).isEmpty()) {
                Choices(muscles, muscle) { muscle = it }
                Action("Als eigene Übung vormerken") {
                    val ex = Exercise(m.name, muscle, m.gear)
                    mapping =
                        mapping +
                            file!!
                                .days
                                .flatMap { it.exercises }
                                .filter { it.name == m.name && it.gear == m.gear }
                                .associateWith { ex }
                    choose = null
                }
            }
            if (pick)
                Picker(
                    data,
                    vm,
                    { pick = false },
                    true,
                    select = {
                        mapping = mapping + (m to it)
                        choose = null
                    },
                )
        }
    }
}
