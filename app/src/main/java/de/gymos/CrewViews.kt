package de.gymos

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.core.content.FileProvider
import java.io.File
import java.time.*
import kotlinx.coroutines.*
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CrewScreen(a: Analysis, vm: GymViewModel, client: CrewClient = vm.crew, close: () -> Unit) {
    val state by client.state.collectAsState()
    val c = LocalContext.current
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var recoveryInput by remember { mutableStateOf("") }
    val recoveryOutput by client.recoveryCode.collectAsState()
    var authMode by remember { mutableStateOf("Anmelden") }
    var advancedBeta by remember { mutableStateOf(false) }
    var searchUsername by remember { mutableStateOf("") }
    var discovered by remember { mutableStateOf<JSONObject?>(null) }
    var searchComplete by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<JSONObject?>(null) }
    var audienceOpen by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf("Feed") }
    var plan by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableLongStateOf(Instant.now().epochSecond) }
    DisposableEffect(Unit) { onDispose { client.clearPhoto() } }
    LaunchedEffect(Unit) { client.open(checkCapabilities = true) }
    LaunchedEffect(state.connected) {
        if (!state.connected) {
            audienceOpen = false
            target = null
        }
    }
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
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title("CREW")
        Hint("Dein privater Trainingskreis")
        if (state.busy) LinearProgressIndicator()
        if (state.error.isNotEmpty()) Hint(state.error)
        if (!state.connected) {
            Title("Gemeinsam stärker.")
            Hint("Dein privater Trainingskreis. CREW ist freiwillig. Dein Training bleibt auf dem Gerät; nur ausdrücklich ausgewählte Beiträge werden geteilt. Für Erwachsene.")
            if (state.busy) {
                Hint("CREW wird geprüft.")
            } else if (state.localSession) {
                Primary("Zugang erneut prüfen") { client.open(checkCapabilities = true) }
                Confirm("Lokal abmelden", "Nur den Gerätezugang entfernen? Die Server-Sitzung kann bis zu sieben Tage bestehen bleiben.") {
                    client.forget { c.stopCrewPush(); close() }
                }
            } else if (state.usernameAccounts) {
                Hint("Zum Schutz vor Missbrauch wird bei diesen Anfragen ein kurzlebiger, pseudonymer IP-Prüfwert gespeichert (läuft nach höchstens 30 Minuten ab; wird regelmäßig gelöscht). Dein Training bleibt lokal.")
                Hint(if (state.registrationEnabled) "Konto erstellen: Benutzername, Anzeigename und Passwort. Du brauchst keinen Einladungscode." else "Neue Konten sind derzeit pausiert. Bestehende Konten können sich anmelden.")
                WrappedChoices(listOf("Anmelden", "Konto erstellen", "Zugang wiederherstellen"), authMode) {
                    authMode = it; password = ""; recoveryInput = ""; advancedBeta = false; code = ""; name = ""
                }
                if (authMode == "Konto erstellen" && !state.registrationEnabled) {
                    Heading("Kontoerstellung pausiert", 18)
                    Hint("Sobald neue Konten wieder freigegeben sind, kannst du hier ohne Einladungscode starten.")
                    if (!state.busy) Action("Registrierung erneut prüfen") { client.open(checkCapabilities = true) }
                } else {
                    Field("Benutzername", username) { username = it.trim().lowercase(java.util.Locale.ROOT).take(24) }
                    if (authMode == "Konto erstellen") {
                        Field("Anzeigename", name) { name = it.take(32) }
                        Hint("3–24 Zeichen: a–z, Zahlen oder Unterstrich; beginnt mit einem Buchstaben. Der Benutzername ist eindeutig.")
                    }
                    if (authMode == "Zugang wiederherstellen") {
                        CrewSecretField("Wiederherstellungscode", recoveryInput) { recoveryInput = it.take(128) }
                    }
                    CrewSecretField(if (authMode == "Zugang wiederherstellen") "Neues Passwort" else "Passwort", password) { password = it.take(128) }
                    if (authMode != "Anmelden") Hint("Mindestens 14 Zeichen. Speichere den einmaligen Wiederherstellungscode sicher außerhalb von CREW; ohne ihn kann ein verlorenes Passwort nicht wiederhergestellt werden.")
                    val ready = validCrewUsername(username) && validCrewPassword(password) &&
                        (authMode != "Konto erstellen" || name.isNotBlank()) &&
                        (authMode != "Zugang wiederherstellen" || recoveryInput.isNotBlank())
                    Primary(authMode, ready && !state.busy) {
                        val op = when (authMode) { "Konto erstellen" -> "register"; "Zugang wiederherstellen" -> "recover_username"; else -> "login_username" }
                        val body = JSONObject().put("username", username).put("password", password)
                        if (op == "register") body.put("name", name.trim())
                        if (op == "recover_username") body.put("recoveryCode", recoveryInput.trim())
                        password = ""; recoveryInput = ""
                        client.run(op, body)
                    }
                }
            } else {
                Hint("Benutzerkonten sind derzeit noch nicht freigegeben. Dein Training bleibt wie gewohnt offline verfügbar.")
                Action("Verfügbarkeit erneut prüfen") { client.open(checkCapabilities = true) }
            }
            if (!state.busy && !state.localSession) {
                TextButton({
                    advancedBeta = !advancedBeta
                    code = ""; name = ""
                }) { Text(if (advancedBeta) "Alten Testzugang ausblenden" else "Alter Testzugang (optional)") }
                if (advancedBeta) {
                    Hint("Nur für Personen mit einem alten Testcode. Das ist keine Registrierung und schaltet die Kontoerstellung nicht frei.")
                    Field("Anzeigename", name) { name = it.take(32) }
                    CrewSecretField("Einmaliger Testzugangscode", code) { code = it.trim() }
                    Primary("Testzugang verwenden", code.isNotBlank() && name.isNotBlank()) {
                        val body = JSONObject().put("name", name).put("code", code)
                        code = ""; name = ""
                        client.run("login", body)
                    }
                }
            }
            Action("Weiter offline") { if (recoveryOutput.isBlank() && !state.busy) close() }
            return@Column
        }
        WrappedChoices(listOf("Feed", "Freunde", "Profil"), tab) { if (!state.busy && recoveryOutput.isBlank()) tab = it }
        val page = state.page
        if (page == null) {
            Hint("CREW konnte gerade nicht geladen werden. Dein Training läuft lokal weiter.")
            if (!state.busy) Primary("Erneut versuchen") { client.open(checkCapabilities = true) }
            return@Column
        }
        val me = page?.optString("id")
        val posts = page?.list("posts").orEmpty().filter { it.getLong("expires") > tick }
        if (tab != "Profil") {
            TextButton(onClick = {
                discovered = null; searchComplete = false
                audienceOpen = false; target = null
                client.open(checkCapabilities = true)
            }, enabled = !state.busy && recoveryOutput.isBlank()) { Text("Aktualisieren") }
        }
        if (tab == "Profil") {
            Heading(page?.optString("name") ?: "Konto")
            val handle = page?.optString("username").orEmpty().takeUnless { it == "null" }.orEmpty()
            if (handle.isNotBlank()) Hint("@$handle")
            else if (state.usernameAccounts) {
                Heading("Benutzername einrichten", 18)
                Field("Benutzername", username) { username = it.trim().lowercase(java.util.Locale.ROOT).take(24) }
                CrewSecretField("Passwort", password) { password = it.take(128) }
                Primary("Persönlichen Zugang sichern", validCrewUsername(username) && validCrewPassword(password) && !state.busy) {
                    val body = JSONObject().put("username", username).put("password", password)
                    password = ""
                    client.run("username_claim", body)
                }
            }
            PushSettings(client)
            Hint(
                if (state.sessionSaved) "Der sichere Zugang bleibt bis zu sieben Tage auf diesem Gerät. Nur beim Öffnen von CREW wird er geprüft; nach Ablauf meldest du dich erneut an."
                else "Der Zugang konnte nicht dauerhaft gespeichert werden. Nach dem Schließen musst du dich erneut anmelden."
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
            Confirm("Lokal abmelden", "Nur den Gerätezugang entfernen? Die Server-Sitzung kann bis zu sieben Tage bestehen bleiben.") {
                client.forget { c.stopCrewPush(); close() }
            }
        } else if (tab == "Freunde") {
            if (state.usernameAccounts) {
                Heading("Anfragen an dich", 18)
                val incoming = page?.list("incomingRequests").orEmpty()
                if (incoming.isEmpty()) Hint("Noch keine offenen Anfragen.")
                incoming.forEach { person ->
                    val id = person.getString("id")
                    Panel {
                        Heading(person.getString("name")); Hint("@${person.optString("username")}")
                        Primary("Annehmen", !state.busy) { client.run("friend_accept", JSONObject().put("other", id)) }
                        Action("Ablehnen") { client.run("friend_decline", JSONObject().put("other", id)) }
                        Confirm("Blockieren", "Dieses Profil blockieren?") { client.run("block", JSONObject().put("other", id)) }
                    }
                }
                Heading("Freunde finden", 22)
                Hint("Suche nach dem genauen Benutzernamen. Erst wenn die andere Person deine Anfrage akzeptiert, seid ihr verbunden.")
                Field("Benutzername", searchUsername) {
                    searchUsername = it.trim().lowercase(java.util.Locale.ROOT).take(24)
                    discovered = null; searchComplete = false
                }
                Primary("Suchen", validCrewUsername(searchUsername) && !state.busy) {
                    discovered = null; searchComplete = false
                    client.run("discover", JSONObject().put("username", searchUsername)) {
                        discovered = it.optJSONObject("person"); searchComplete = true
                    }
                }
                if (searchComplete && discovered == null) Hint("Kein verfügbares Profil gefunden.")
                discovered?.let { person ->
                    val id = person.getString("id")
                    val handle = person.getString("username")
                    Panel {
                        Heading(person.getString("name")); Hint("@$handle")
                        Primary("Freundschaftsanfrage senden", !state.busy) {
                            client.run("friend_request", JSONObject().put("username", handle)) { discovered = null; searchComplete = false; searchUsername = "" }
                        }
                        Confirm("Blockieren", "Dieses Profil blockieren?") { client.run("block", JSONObject().put("other", id)) { discovered = null; searchComplete = false } }
                    }
                }
                Heading("Gesendete Anfragen", 18)
                val outgoing = page?.list("outgoingRequests").orEmpty()
                if (outgoing.isEmpty()) Hint("Keine offenen gesendeten Anfragen.")
                outgoing.forEach { person ->
                    Panel {
                        Heading(person.getString("name")); Hint("@${person.optString("username")}")
                        Hint("Anfrage ausstehend")
                        Action("Zurückziehen") { client.run("friend_cancel", JSONObject().put("other", person.getString("id"))) }
                    }
                }
                Heading("Deine Freunde", 22)
            } else {
                Hint("Benutzernamen sind noch nicht freigeschaltet. Bestehende Beta-Freunde bleiben erhalten.")
                TextButton({ advancedBeta = !advancedBeta }) { Text("Beta-Einladungen") }
            }
            if (!state.usernameAccounts && advancedBeta) {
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
            }
            page?.list("friends")?.forEach { friend ->
                val id = friend.getString("id")
                val label = friend.getString("name")
                val muted = friend.getInt("muted") == 1
                val weeks = friend.optInt("weeks")
                Panel {
                    Heading(label)
                    friend.optString("username").takeUnless { it.isBlank() || it == "null" }?.let { Hint("@$it") }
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
                        Text(if (muted) "Benachrichtigungen aktivieren" else "Benachrichtigungen stumm")
                    }
                    Confirm("Entfernen", "Freundschaft mit $label beenden?") {
                        client.run("remove", JSONObject().put("other", id))
                    }
                    Confirm("Blockieren", "$label blockieren?") {
                        client.run("block", JSONObject().put("other", id))
                    }
                }
            }
            if (!state.usernameAccounts && advancedBeta) {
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
            }
        } else {
            val friends = page?.list("friends").orEmpty()
            if (tab == "Feed") {
                Heading("Momente", 24)
                val incomingCount = page.list("incomingRequests").size
                if (state.usernameAccounts && incomingCount > 0) {
                    TextButton(onClick = { tab = "Freunde" }, enabled = !state.busy && recoveryOutput.isBlank()) {
                        Text(if (incomingCount == 1) "1 neue Freundschaftsanfrage" else "$incomingCount neue Freundschaftsanfragen")
                    }
                }
                if (friends.isEmpty()) {
                    Panel {
                        Heading("Dein Feed wartet auf euch", 20)
                        Hint("Finde Freunde über ihren Benutzernamen. Sobald ihr verbunden seid, erscheinen hier ausdrücklich mit dir geteilte Momente.")
                        Primary("Freunde finden", !state.busy) { tab = "Freunde" }
                    }
                } else {
                    Hint("${friends.size} Freunde · private Momente")
                    Primary("Moment teilen", !state.busy) { audienceOpen = true }
                    TextButton({ tab = "Freunde" }) { Text("Freunde verwalten") }
                    Hint("Nur mit ausgewählten Freunden. ${if (!state.mediaEnabled) "Fotos sind noch nicht verfügbar." else ""}")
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
                state.mediaEnabled || it.getString("kind") != "snap"
            }
            if (shown.isEmpty() && !state.busy && (friends.isNotEmpty() || tab != "Feed")) Hint("Keine aktuellen Beiträge.")
            shown.forEach { p ->
                val id = p.getString("id")
                val own = p.getString("author") == me
                val kind = p.getString("kind")
                val body = p.getString("body")
                fun act(op: String, value: String = "") {
                    client.run(op, JSONObject().put("post", id).put("body", value))
                }
                Panel {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val author = p.getString("name")
                        Surface(shape = androidx.compose.foundation.shape.CircleShape, color = Raised) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                Text(author.trim().take(2).uppercase(java.util.Locale.ROOT), fontWeight = FontWeight.Bold, color = Accent)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Heading(author, 18)
                            Hint("Vor ${((tick - p.getLong("created")) / 60).coerceAtLeast(0)} Min. · ${crewMomentLabel(kind)}")
                        }
                    }
                    if (kind == "snap" && state.mediaEnabled) {
                        // Photo-first, but the bytes are retrieved only when the member taps.
                        Surface(color = Raised, shape = rounded) {
                            Column(Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(grid)) {
                                Heading("Foto-Moment", 20)
                                Hint("Privat geteilt · Öffnen lädt das Foto")
                                Action("Foto ansehen") { act("media") }
                            }
                        }
                    }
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
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("🔥" to "Stark", "💪" to "Weiter so").forEach { (emoji, label) ->
                                TextButton({ act("react", emoji) }, Modifier.heightIn(min = 48.dp)) {
                                    Text("$emoji $label")
                                }
                            }
                            TextButton({ act("seen") }, Modifier.heightIn(min = 48.dp)) {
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
                        if (actions.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            actions.forEach { x ->
                                TextButton({ act("reply", x) }, Modifier.heightIn(min = 48.dp)) { Text(x) }
                            }
                        }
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
                        var showMore by remember(id) { mutableStateOf(false) }
                        TextButton({ showMore = !showMore }) { Text(if (showMore) "Weniger" else "Weitere Optionen") }
                        if (showMore) Confirm("Melden", "Beitrag zur Prüfung melden?") {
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
        if (!state.busy && tab != "Profil") Action("Neueste Beiträge aktualisieren") { client.run("feed") }
    }
    if (recoveryOutput.isNotBlank()) {
        AlertDialog(onDismissRequest = {}, title = { Text("Wiederherstellungscode sichern") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Bewahre diesen einmaligen Code sicher auf. Ohne Passwort und Code kann dein Konto nicht wiederhergestellt werden.")
                androidx.compose.foundation.text.selection.SelectionContainer { Text(recoveryOutput, fontWeight = FontWeight.Bold) }
            }
        }, confirmButton = { TextButton({ client.acknowledgeRecovery() }) { Text("Sicher gespeichert") } })
    }
    if (audienceOpen && state.connected) {
        AudiencePicker(state.page, { audienceOpen = false }, allowGroups = !state.usernameAccounts) { audience ->
            target = audience
            audienceOpen = false
        }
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

internal fun crewMomentLabel(kind: String): String = when (kind) {
    "card", "pr" -> "Training"
    "push" -> "Motivation"
    "challenge" -> "Ziel"
    "plan" -> "Trainingsplan"
    "date" -> "Termin"
    "snap" -> "Foto"
    else -> "Moment"
}

@Composable
private fun AudiencePicker(page: JSONObject?, close: () -> Unit, allowGroups: Boolean = true, select: (JSONObject) -> Unit) {
    val friends = page?.list("friends").orEmpty()
    Sheet("Mit wem teilen?", close) {
        Heading("Dein privater Kreis", 25)
        Hint("Nur die gewählten Personen erhalten den Moment. Kein öffentlicher Beitrag.")
        if (friends.isEmpty()) Hint("Noch keine Freunde. Lade zuerst jemanden ein.")
        friends.forEach { friend ->
            Route(friend.getString("name"), "Direkt teilen") {
                select(JSONObject().put("name", friend.getString("name"))
                    .put("other", friend.getString("id")))
            }
        }
        if (allowGroups) page?.list("teams")?.forEach { team ->
            val recipients = team.list("members").filter { member ->
                friends.any { it.getString("id") == member.getString("id") }
            }
            if (recipients.isNotEmpty()) {
                Route(team.getString("name"), recipients.joinToString { it.getString("name") }) {
                    select(JSONObject().put("name", recipients.joinToString { it.getString("name") })
                        .put("team", team.getString("id"))
                        .put("audience", org.json.JSONArray(recipients.map { it.getString("id") })))
                }
            }
        }
    }
}

internal fun crewDefaultMoment(mediaEnabled: Boolean): String = if (mediaEnabled) "Foto" else "Ziel"

internal fun crewPhotoConsent(
    kind: String,
    mediaEnabled: Boolean,
    acknowledged: Boolean,
    imagePresent: Boolean,
): String? = if (kind == "Foto" && mediaEnabled && acknowledged && imagePresent) "crew-photo-v1" else null

internal fun crewMomentReady(
    kind: String,
    mediaEnabled: Boolean,
    photoAcknowledged: Boolean,
    imagePresent: Boolean,
    body: String,
    busy: Boolean,
): Boolean = !busy && if (kind == "Foto") {
    crewPhotoConsent(kind, mediaEnabled, photoAcknowledged, imagePresent) != null
} else {
    body.isNotBlank() && (body.length <= 300 || kind == "Plan")
}

private const val CREW_PHOTO_DISCLOSURE =
    "Nur ausgewählte Mitglieder, höchstens 24 h abrufbar. Die Serverlöschung kann bei einer Pause verzögert sein. Backups und Empfänger-Kopien können länger bestehen. Keine sensiblen Fotos. Fremde Personen nur mit Einwilligung."

@Composable
private fun Composer(a: Analysis, to: JSONObject, client: CrewClient, vm: GymViewModel, close: () -> Unit) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by client.state.collectAsState()
    var kind by remember { mutableStateOf(crewDefaultMoment(state.mediaEnabled)) }
    var photoAcknowledged by remember { mutableStateOf(false) }
    var image by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var selection by remember(kind) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var decoding by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var cardJob by remember { mutableStateOf<Job?>(null) }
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
            photoAcknowledged = false
            decoding = false
            temp.delete()
            if (kind == "Foto") kind = crewDefaultMoment(false)
        }
    }
    fun prepare(uri: Uri) {
        photoAcknowledged = false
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
        Panel {
            Label("Empfänger · privat")
            Heading(to.getString("name"), 20)
            Hint("Nur ausgewählte Personen erhalten diesen Moment.")
        }
        if (!state.mediaEnabled) Hint(CREW_MEDIA_UNAVAILABLE)
        WrappedChoices(modes.keys.toList(), kind) { next ->
            if (kind != next) photoAcknowledged = false
            kind = next
        }
        var body = selection
        when (kind) {
            "Foto" -> if (!state.mediaEnabled) {
                body = ""
            } else {
                Hint(CREW_PHOTO_DISCLOSURE)
                if (decoding) LinearProgressIndicator()
                if (image.isNotBlank()) {
                    val preview by produceState<Pair<Boolean, Bitmap?>>(false to null, image) {
                        value = false to null
                        val selectedImage = image
                        val decoded = withContext(Dispatchers.Default) { decodeCrewPreview(selectedImage, compact = true) }
                        ensureActive()
                        value = true to decoded
                        if (decoded == null && image == selectedImage) {
                            error = "Vorschau konnte nicht geladen werden. Wähle ein anderes Foto."
                            image = ""
                            photoAcknowledged = false
                        }
                    }
                    val bitmap = preview.second
                    if (bitmap != null) Image(bitmap.asImageBitmap(), "Vorschau", Modifier.fillMaxWidth().heightIn(max = 300.dp))
                    else Hint(if (preview.first) "Vorschau konnte nicht geladen werden. Wähle ein anderes Foto." else "Vorschau wird geprüft und vorbereitet.")
                }
                if (!decoding && !state.busy) {
                    Action(if (image.isBlank()) "Kamera öffnen" else "Neu aufnehmen") {
                        if (!client.state.value.mediaEnabled || client.state.value.busy) return@Action
                        photoAcknowledged = false
                        runCatching {
                                temp.parentFile!!.mkdirs()
                                camera.launch(FileProvider.getUriForFile(c, "de.gymos.files", temp))
                            }
                            .onFailure { error = "Keine Kamera verfügbar." }
                    }
                    Action("Aus Fotos wählen") {
                        if (!client.state.value.mediaEnabled || client.state.value.busy) return@Action
                        photoAcknowledged = false
                        pick.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    }
                }
                Field("Bildunterschrift", caption) { caption = it.take(140) }
                if (image.isNotBlank() && !decoding) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = photoAcknowledged,
                            role = Role.Checkbox,
                            onValueChange = { photoAcknowledged = it },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(photoAcknowledged, onCheckedChange = null)
                        Spacer(Modifier.width(grid))
                        Text("Hinweise gelesen und erforderliche Einwilligung eingeholt.",
                            Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    }
                }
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
                else WrappedChoices(choices, selection) { selection = it }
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
                WrappedChoices(listOf("Gemeinsames Wochenziel", "Zwei Wochen Routine"), selection) {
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
            OutlinedButton(enabled = cardJob?.isActive != true, onClick = {
                val selected = body
                cardJob = scope.launch {
                    try {
                        card = withContext(Dispatchers.Default) { renderCrewCard(selected) }
                        if (card == null) error = "Die Bildkarte ist zu lang. Wähle eine kürzere Zusammenfassung."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { error = "Bildkarte konnte nicht erstellt werden." }
                    finally { cardJob = null }
                }
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Externe Bildkarte ansehen") }
            card?.let { bitmap ->
                Panel {
                    Image(bitmap.asImageBitmap(), "Bildkarte mit ausgewählten Angaben",
                        Modifier.fillMaxWidth().heightIn(max = 360.dp))
                    Hint("Außerhalb von CREW teilen. Andere Apps können das Bild behalten; es gibt keine Ablauf- oder Rückholgarantie.")
                    OutlinedButton(
                        onClick = {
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
                        },
                        enabled = !sharing,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = rounded,
                    ) { Text("Bild extern teilen", fontWeight = FontWeight.SemiBold) }
                    Action("Vorschau schließen") { card = null }
                }
            }
        }
        if (error.isNotBlank() || state.error.isNotBlank()) Hint(error.ifBlank { state.error })
        val id = remember(kind, body, image) { uid() }
        if (kind != "Foto" && body.length > 300 && kind != "Plan") Hint("Wähle weniger Angaben.")
        Primary(
            "Moment privat teilen",
            crewMomentReady(kind, state.mediaEnabled, photoAcknowledged, image.isNotBlank(), body,
                state.busy || !state.connected || decoding || sharing),
        ) {
            val latest = client.state.value
            if (!crewMomentReady(kind, latest.mediaEnabled, photoAcknowledged, image.isNotBlank(), body,
                    latest.busy || !latest.connected || decoding || sharing)) return@Primary
            val mode = modes[kind] ?: return@Primary
            val req = JSONObject(to.toString()).put("kind", mode).put("request", id)
            req.remove("name")
            req.put("body", if (kind == "Plan") JSONObject(body) else body)
            if (kind == "Foto") {
                val consent = crewPhotoConsent(kind, latest.mediaEnabled, photoAcknowledged, image.isNotBlank())
                    ?: return@Primary
                req.put("image", image).put("mediaConsent", consent)
            }
            client.run("publish", req) { close() }
        }
    }
}

/** Local image rendering: no server access, recipient metadata or implicit fields. */
private fun renderCrewCard(selectedText: String): Bitmap? {
    if (selectedText.isBlank() || selectedText.length > 300) return null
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
    if (height > 1800) return null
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

@Composable
private fun CrewSecretField(label: String, value: String, edit: (String) -> Unit) {
    OutlinedTextField(value, edit, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
}
