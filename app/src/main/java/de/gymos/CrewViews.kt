package de.gymos

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.time.*
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun CrewAccess(a: Analysis, vm: GymViewModel) {
    val open by vm.showCrew.collectAsState()
    TextButton({ vm.showCrew.value = true }) { Text("CREW") }
    if (open) CrewPanel(a, vm) { vm.showCrew.value = false }
}

@Composable
private fun CrewPanel(a: Analysis, vm: GymViewModel, close: () -> Unit) {
    val client = vm.crew
    val state by client.state.collectAsState()
    val c = LocalContext.current
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<JSONObject?>(null) }
    var tab by remember { mutableStateOf("Momente") }
    var plan by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableLongStateOf(Instant.now().epochSecond) }
    DisposableEffect(Unit) { onDispose { client.clearPhoto() } }
    LaunchedEffect(Unit) { if (state.connected) client.run("feed") }
    LaunchedEffect(state.page, state.expires) {
        tick = Instant.now().epochSecond
        val deadlines =
            state.page?.list("posts").orEmpty().map { it.getLong("expires") } +
                state.expires +
                (state.page?.optJSONObject("week")?.optLong("until") ?: 0L)
        for (deadline in deadlines.filter { it > tick }.distinct().sorted()) {
            delay(((deadline - Instant.now().epochSecond) * 1000).coerceAtLeast(0))
            tick = Instant.now().epochSecond
            if (state.expires <= tick) client.clearPhoto()
        }
    }
    Sheet("CREW", close) {
        if (state.busy) LinearProgressIndicator()
        if (state.error.isNotEmpty()) Hint(state.error)
        if (!state.connected) {
            Title("Dein Kreis.")
            Hint(
                "Private Beta für Erwachsene. Nur ausgewählte Beiträge gehen an den Server. Keine automatische Übertragung deines Trainings. Fotos sind in der Online-Testversion standardmäßig nicht freigegeben."
            )
            Field("Anzeigename", name) { name = it.take(32) }
            Field("Einmaliger Zugangscode", code) { code = it.trim() }
            Primary("Mit CREW verbinden", !state.busy && code.isNotBlank() && name.isNotBlank()) {
                client.run("login", JSONObject().put("name", name).put("code", code)) {
                    code = ""
                    name = ""
                }
            }
            Action("Weiter offline", close)
            return@Sheet
        }
        Choices(listOf("Momente", "Freunde", "Inbox", "Profil"), tab) { tab = it }
        if (!state.mediaEnabled) Hint(CREW_MEDIA_UNAVAILABLE)
        val page = state.page
        val me = page?.optString("id")
        val posts = page?.list("posts").orEmpty().filter { it.getLong("expires") > tick }
        if (tab == "Profil") {
            Heading(page?.optString("name") ?: "Konto")
            PushSettings(client)
            Hint(
                "Einmalcode beim Betreiber anfordern, um dich erneut anzumelden. Die Sitzung bleibt nur im Arbeitsspeicher."
            )
            Action("Eigene Beiträge exportieren") {
                client.run("export") { c.sendJson(it.toString(), vm) }
            }
            Action("Abmelden") {
                client.run("logout") {
                    c.stopCrewPush()
                    close()
                }
            }
            Confirm(
                "CREW-Konto löschen",
                "Auch eigene Gruppen und geteilte Inhalte löschen? Deine lokalen Trainings bleiben erhalten.",
            ) {
                client.run("delete_account") {
                    c.stopCrewPush()
                    close()
                }
            }
            Action("Lokal trennen") {
                c.stopCrewPush()
                client.forget()
                close()
            }
        } else if (tab == "Freunde") {
            Primary("Einladung erstellen", !state.busy) { client.run("invite") }
            if (state.invitation.isNotBlank()) {
                Hint("Nur privat weitergeben. Einmalig 30 Minuten gültig.")
                Action("Code teilen") { c.shareText(state.invitation, vm) }
            }
            Field("Einladungscode", code) { code = it.trim() }
            if (code.isNotEmpty())
                Action("Einladung annehmen") {
                    client.run("accept", JSONObject().put("code", code)) { code = "" }
                }
            page?.list("friends")?.forEach { friend ->
                val id = friend.getString("id")
                val label = friend.getString("name")
                val muted = friend.getInt("muted") == 1
                val weeks = friend.optInt("weeks")
                Panel {
                    Heading(label)
                    if (weeks > 0) Hint("Gemeinsame Zielserie · $weeks Wochen (UTC)")
                    Action("Starke Leistung! 🔥") {
                        client.run(
                            "publish",
                            JSONObject()
                                .put("kind", "push")
                                .put("other", id)
                                .put("body", "Starke Leistung!"),
                        )
                    }
                    TextButton({
                        client.run(if (muted) "unmute" else "mute", JSONObject().put("other", id))
                    }) {
                        Text(if (muted) "Stumm aufheben" else "Stummschalten")
                    }
                    Confirm("Entfernen", "Freundschaft mit $label beenden?") {
                        client.run("remove", JSONObject().put("other", id))
                    }
                    Confirm("Blockieren", "$label blockieren?") {
                        client.run("block", JSONObject().put("other", id))
                    }
                }
            }
            Label("Private Gruppen")
            Field("Gruppenname", name) { name = it.take(36) }
            if (name.isNotBlank())
                Action("Gruppe erstellen") {
                    client.run("team", JSONObject().put("name", name)) { name = "" }
                }
            page?.list("teams")?.forEach { team ->
                val t = team.getString("id")
                Heading(team.getString("name"))
                Hint(team.list("members").joinToString { it.getString("name") })
                if (team.getString("owner") == me) {
                    Action("Gruppencode erstellen") {
                        client.run("invite", JSONObject().put("team", t))
                    }
                    team
                        .list("members")
                        .filter { it.getString("id") != me }
                        .forEach { m ->
                            val n = m.getString("name")
                            Confirm("$n entfernen", "Aus der Gruppe entfernen?") {
                                client.run(
                                    "kick",
                                    JSONObject().put("team", t).put("other", m.getString("id")),
                                )
                            }
                            Confirm("An $n übergeben", "Gruppenleitung übertragen?") {
                                client.run(
                                    "transfer",
                                    JSONObject().put("team", t).put("other", m.getString("id")),
                                )
                            }
                        }
                    Confirm("Gruppe auflösen", "Gruppe und ihre Beiträge löschen?") {
                        client.run("dissolve", JSONObject().put("team", t))
                    }
                } else
                    Confirm("Verlassen", "Gruppe verlassen?") {
                        client.run("leave", JSONObject().put("team", t))
                    }
            }
        } else {
            val friends = page?.list("friends").orEmpty()
            if (tab == "Momente") {
                if (friends.isEmpty()) Route("Freunde einladen") { tab = "Freunde" }
                else {
                    Label("Teilen mit")
                    friends.forEach { f ->
                        Route(f.getString("name")) {
                            target =
                                JSONObject()
                                    .put("name", f.getString("name"))
                                    .put("other", f.getString("id"))
                        }
                    }
                    page?.list("teams")?.forEach { t ->
                        val recipients =
                            t.list("members").filter { m ->
                                friends.any { it.getString("id") == m.getString("id") }
                            }
                        if (recipients.isNotEmpty())
                            Route(
                                t.getString("name"),
                                recipients.joinToString { it.getString("name") },
                            ) {
                                target =
                                    JSONObject()
                                        .put(
                                            "name",
                                            recipients.joinToString { it.getString("name") },
                                        )
                                        .put("team", t.getString("id"))
                                        .put(
                                            "audience",
                                            org.json.JSONArray(
                                                recipients.map { it.getString("id") }
                                            ),
                                        )
                            }
                    }
                }
                page?.optJSONObject("week")?.let { week ->
                    if (week.optInt("total") > 0 && tick < week.optLong("until")) {
                        Label("Wochenbilanz · UTC")
                        val active = week.getInt("total") - week.getInt("rest")
                        if (active > 0)
                            Heading("${week.getInt("done")} von $active Zielen erreicht")
                        if (active > 0) Hint("${active - week.getInt("done")} noch offen")
                        Hint("Letzte Freigabe je Freund · ${week.getInt("rest")} Erholungswochen")
                        Hint("Nur freiwillig geteilte Zielmeldungen, keine Auswertung privater Trainings.")
                    }
                }
            }
            val shown = posts.filter {
                (tab != "Inbox" || it.getString("author") != me) &&
                    (state.mediaEnabled || it.getString("kind") != "snap")
            }
            if (shown.isEmpty() && !state.busy) Hint("Keine aktuellen Beiträge.")
            shown.forEach { p ->
                val id = p.getString("id")
                val own = p.getString("author") == me
                val kind = p.getString("kind")
                val body = p.getString("body")
                fun act(op: String, value: String = "") {
                    client.run(op, JSONObject().put("post", id).put("body", value))
                }
                Panel {
                    Label(
                        p.getString("name") +
                            " · vor " +
                            ((tick - p.getLong("created")) / 60).coerceAtLeast(0) +
                            " Min."
                    )
                    if (kind == "snap" && state.mediaEnabled)
                        Action("Foto ansehen") { act("media") }
                    if (kind == "plan")
                        Route("Plan ansehen", JSONObject(body).getString("name")) { plan = body }
                    else if (body.isNotBlank()) Heading(body, 18)
                    if (kind in listOf("card", "pr")) Hint("Momentaufnahme beim Teilen")
                    p.list("feedback").forEach { r ->
                        val info =
                            listOf("reply", "reaction")
                                .filter { !r.isNull(it) }
                                .joinToString { r.getString(it) }
                        if (info.isNotBlank()) Hint(r.getString("name") + " · " + info)
                    }
                    if (own) Confirm("Löschen", "Beitrag für alle löschen?") { act("delete") }
                    else {
                        Row {
                            listOf("🔥", "💪").forEach { x ->
                                TextButton({ act("react", x) }) { Text(x) }
                            }
                            TextButton({ act("seen") }) {
                                Text(
                                    if (p.list("feedback").firstOrNull()?.optInt("seen") == 1)
                                        "Gelesen ✓"
                                    else "Gelesen"
                                )
                            }
                        }
                        val actions =
                            when (kind) {
                                "challenge" -> listOf("Dabei", "Pause", "Verlassen")
                                "date" -> listOf("Zusage", "Absage")
                                "plan" -> listOf("Abgelehnt")
                                else -> emptyList()
                            }
                        actions.forEach { x -> TextButton({ act("reply", x) }) { Text(x) } }
                        if (kind == "date") {
                            Hint("Öffnet einen Kalenderentwurf. Prüfe, ob der Termin bereits gespeichert ist.")
                            Action("Im Kalender öffnen") {
                                val start = OffsetDateTime.parse(body).toInstant().toEpochMilli()
                                c.launchExternal(
                                    Intent(
                                            Intent.ACTION_INSERT,
                                            android.provider.CalendarContract.Events.CONTENT_URI,
                                        )
                                        .putExtra("title", "Training")
                                        .putExtra("beginTime", start)
                                        .putExtra("endTime", start + 3600000),
                                    vm,
                                )
                            }
                        }
                        Confirm("Melden", "Beitrag zur Prüfung melden?") {
                            act("report", "Unangemessener Beitrag")
                        }
                    }
                }
            }
            if (posts.size == 12)
                Action("Ältere Beiträge") {
                    client.run("feed", JSONObject().put("before", posts.last().getLong("cursor")))
                }
        }
        if (!state.busy && tab != "Profil") Action("Aktualisieren") { client.run("feed") }
    }
    target?.let { audience -> Composer(a, audience, client, vm) { target = null } }
    plan?.let { raw -> ImportSheet(a.data, vm, raw) { plan = null } }
    state.picture
        ?.takeIf { state.mediaEnabled && tick < state.expires }
        ?.let { img ->
            Sheet("Gym-Moment", { client.clearPhoto() }) {
                Image(img.asImageBitmap(), "Geteiltes Foto", Modifier.fillMaxWidth())
            }
        }
}

@Composable
private fun Composer(a: Analysis, to: JSONObject, client: CrewClient, vm: GymViewModel, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by client.state.collectAsState()
    var kind by remember { mutableStateOf(if (state.mediaEnabled) "Foto" else "Status") }
    var image by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var selection by remember(kind) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var decoding by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var photoJob by remember { mutableStateOf<Job?>(null) }
    val temp = remember { File(c.cacheDir, "sharing/${uid()}.jpg") }
    DisposableEffect(Unit) {
        onDispose {
            photoJob?.cancel()
            temp.delete()
        }
    }
    LaunchedEffect(state.mediaEnabled) {
        if (!state.mediaEnabled) {
            photoJob?.cancel()
            image = ""
            caption = ""
            decoding = false
            temp.delete()
            if (kind == "Foto") kind = "Status"
        }
    }
    fun prepare(uri: Uri) {
        // Activity result callbacks can run after a session or capability changed.
        if (!client.state.value.mediaEnabled) {
            temp.delete()
            image = ""
            return
        }
        image = ""
        error = ""
        decoding = true
        photoJob = scope.launch {
            try {
                val prepared = preparePhoto(c, uri)
                ensureActive()
                if (client.state.value.mediaEnabled) image = prepared
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Foto konnte nicht verarbeitet werden."
            } finally {
                decoding = false
                temp.delete()
            }
        }
    }
    val pick = rememberLauncherForActivityResult(PickVisualMedia()) { it?.let { u -> prepare(u) } }
    val camera =
        rememberLauncherForActivityResult(TakePicture()) { ok ->
            if (ok) prepare(Uri.fromFile(temp)) else temp.delete()
        }
    val modes =
        linkedMapOf(
            "Foto" to "snap",
            "Status" to "radar",
            "Karte" to "card",
            "Rekord" to "pr",
            "Ziel" to "week",
            "Mission" to "challenge",
            "Plan" to "plan",
            "Termin" to "date",
        ).filterKeys { state.mediaEnabled || it != "Foto" }
    Sheet("Gym-Moment", close) {
        Label("An " + to.getString("name"))
        if (!state.mediaEnabled) Hint(CREW_MEDIA_UNAVAILABLE)
        Choices(modes.keys.toList(), kind) { kind = it }
        var body = selection
        when (kind) {
            "Foto" -> if (!state.mediaEnabled) {
                body = ""
            } else {
                Hint(
                    "Keine fremden Personen ohne Zustimmung. Bis zu 24 Stunden sichtbar. Empfänger können Kopien erstellen."
                )
                if (decoding) LinearProgressIndicator()
                if (image.isNotBlank()) {
                    val bitmap =
                        remember(image) {
                            val b = Base64.decode(image, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(b, 0, b.size)
                        }
                    Image(
                        bitmap.asImageBitmap(),
                        "Vorschau",
                        Modifier.fillMaxWidth().heightIn(max = 300.dp),
                    )
                }
                if (!decoding && !state.busy) {
                    Action(if (image.isBlank()) "Kamera öffnen" else "Neu aufnehmen") {
                        if (!client.state.value.mediaEnabled || client.state.value.busy) return@Action
                        runCatching {
                                temp.parentFile!!.mkdirs()
                                camera.launch(FileProvider.getUriForFile(c, "de.gymos.files", temp))
                            }
                            .onFailure { error = "Keine Kamera verfügbar." }
                    }
                    Action("Aus Fotos wählen") {
                        if (!client.state.value.mediaEnabled || client.state.value.busy) return@Action
                        pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }
                }
                Field("Bildunterschrift", caption) { caption = it.take(140) }
                body = caption
            }
            "Status" -> {
                val choices = buildList {
                    if (a.data.live != null) add("Trainiere gerade")
                    if (a.history.any { it.start.date(a.zone) == a.today })
                        add("Training abgeschlossen")
                }
                if (choices.isEmpty())
                    Hint("Heute gibt es keine aktive oder abgeschlossene Einheit.")
                else Choices(choices, selection) { selection = it }
                Hint("Status für höchstens zwei Stunden.")
            }
            "Ziel" ->
                body =
                    when {
                        a.week.toEpochDay() in a.data.options.restWeeks -> "Erholungswoche"
                        a.count >= a.data.weeklyOn(a.today) -> "Wochenziel erreicht"
                        else -> "Noch offen"
                    }
            "Mission" ->
                Choices(listOf("Gemeinsames Wochenziel", "Zwei Wochen Routine"), selection) {
                    selection = it
                }
            "Termin" -> {
                Field("Ortszeit · JJJJ-MM-TT HH:MM", selection) { selection = it.take(16) }
                body =
                    runCatching {
                            val date = LocalDateTime.parse(selection.replace(' ', 'T'))
                            // Avoid silently shifting unavailable daylight-saving
                            // times or choosing one of two ambiguous offsets.
                            val offset = a.zone.rules.getValidOffsets(date).single()
                            val proposed = date.atOffset(offset)
                            val now = Instant.now()
                            require(proposed.toInstant() > now &&
                                proposed.toInstant() < now.plusSeconds(30 * 86400L))
                            proposed.toString()
                        }
                        .getOrDefault("")
                Hint("Innerhalb der nächsten 30 Tage · " + a.zone.id)
                if (selection.length == 16 && body.isBlank())
                    Hint("Bitte gültige, eindeutige Ortszeit in den nächsten 30 Tagen wählen.")
            }
            "Plan" -> {
                Hint("Prüfe Namen und Übungsvarianten vor der Freigabe.")
                a.data.plans.forEach { p ->
                    Route(p.name) {
                        selection =
                            transferJson.encodeToString(
                                PlanFile.serializer(),
                                a.data.edit(p).file(a.data),
                            )
                    }
                }
                if (a.data.plans.isEmpty()) Hint("Lege zuerst einen Plan an.")
            }
            "Karte" -> {
                val s = a.history.firstOrNull()
                if (s == null) Hint("Noch keine abgeschlossene Einheit.")
                else {
                    val rows = a.efforts.filter { it.session == s }
                    val values =
                        mapOf(
                            "Name" to s.name,
                            "Datum" to s.start.date(a.zone).short(),
                            "Dauer" to "${(s.end!!-s.start)/60000} min",
                            "Volumen" to "${rows.sumOf{it.volume}.fmt()} kg",
                            "Übungen" to rows.joinToString { a.data.exercise(it.exercise).name },
                        )
                    var fields by remember(s) { mutableStateOf(setOf("Volumen")) }
                    values.keys.forEach { key ->
                        Toggle(key, key in fields) {
                            fields = if (it) fields + key else fields - key
                        }
                    }
                    body = values.filterKeys { it in fields }.values.joinToString(" · ")
                }
            }
            "Rekord" -> {
                if (a.records.isEmpty()) Hint("Noch keine bestätigte Bestleistung.")
                a.records
                    .sortedByDescending { it.effort.session.start }
                    .take(8)
                    .forEach { r ->
                        val value =
                            a.data.exercise(r.effort.exercise).label +
                                " · " +
                                r.title +
                                " · " +
                                r.value
                        OptionRow(value, selection == value) { selection = value }
                    }
            }
        }
        if (body.isNotBlank())
            Panel {
                Label("Vorschau")
                Text(body)
            }
        if (kind == "Karte" && body.isNotBlank() && body.length <= 300) {
            // The preview and exported image contain only the fields explicitly
            // selected above. Never include CREW recipients or account data.
            var card by remember(body) { mutableStateOf<Bitmap?>(null) }
            Action("Externe Bildkarte ansehen") {
                card = renderCrewCard(body)
            }
            card?.let { bitmap ->
                Panel {
                    Image(bitmap.asImageBitmap(), "Bildkarte mit ausgewählten Angaben",
                        Modifier.fillMaxWidth().heightIn(max = 360.dp))
                    Hint("Außerhalb von CREW teilen. Andere Apps können das Bild behalten; es gibt keine Ablauf- oder Rückholgarantie.")
                    Primary("Bild extern teilen", !sharing) {
                        sharing = true
                        scope.launch {
                            try {
                                val uri = withContext(Dispatchers.IO) {
                                    val dir = File(c.cacheDir, "sharing").apply { mkdirs() }
                                    dir.listFiles()?.filter {
                                        it.name.startsWith("crew-card-") &&
                                            System.currentTimeMillis() - it.lastModified() > 86400000
                                    }?.forEach { it.delete() }
                                    val file = File(dir, "crew-card-${uid()}.png")
                                    try {
                                        file.outputStream().use {
                                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                                        }
                                        FileProvider.getUriForFile(c, "de.gymos.files", file)
                                    } catch (e: Exception) {
                                        file.delete()
                                        throw e
                                    }
                                }
                                c.launchExternal(Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).setType("image/png")
                                        .putExtra(Intent.EXTRA_STREAM, uri)
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Karte teilen"), vm)
                                card = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                error = "Bildkarte konnte nicht geteilt werden."
                            } finally {
                                sharing = false
                            }
                        }
                    }
                    Action("Vorschau schließen") { card = null }
                }
            }
        }
        if (error.isNotBlank() || state.error.isNotBlank()) Hint(error.ifBlank { state.error })
        val id = remember(kind, body, image) { uid() }
        if (kind != "Foto" && body.length > 300 && kind != "Plan") Hint("Wähle weniger Angaben.")
        Primary(
            "Bewusst senden",
            !state.busy &&
                !decoding &&
                (if (kind == "Foto") state.mediaEnabled && image.isNotBlank()
                else body.isNotBlank() && (body.length <= 300 || kind == "Plan")),
        ) {
            if (kind == "Foto" && !client.state.value.mediaEnabled) return@Primary
            val mode = modes[kind] ?: return@Primary
            val req = JSONObject(to.toString()).put("kind", mode).put("request", id)
            req.remove("name")
            req.put("body", if (kind == "Plan") JSONObject(body) else body)
            if (kind == "Foto") req.put("image", image)
            client.run("publish", req) { close() }
        }
    }
}

/** Local image rendering: no server access, recipient metadata or implicit fields. */
private fun renderCrewCard(selectedText: String): Bitmap {
    val width = 1080
    val accent = Color.rgb(216, 248, 114)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 58f
        typeface = Typeface.DEFAULT_BOLD
    }
    val layout = StaticLayout.Builder.obtain(selectedText, 0, selectedText.length, paint, 896)
        .setLineSpacing(16f, 1f)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
        .build()
    val height = maxOf(800, 360 + layout.height)
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(12, 16, 13))
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            typeface = Typeface.DEFAULT_BOLD
            textSize = 64f
        }
        canvas.drawText("GYM.OS  /  CREW", 72f, 125f, label)
        label.textSize = 34f
        canvas.drawText("MEIN TRAINING", 72f, 200f, label)
        label.color = Color.rgb(28, 37, 29)
        canvas.drawRoundRect(64f, 240f, 1016f, (height - 72).toFloat(), 32f, 32f, label)
        canvas.save()
        canvas.translate(92f, 280f)
        layout.draw(canvas)
        canvas.restore()
    }
}
