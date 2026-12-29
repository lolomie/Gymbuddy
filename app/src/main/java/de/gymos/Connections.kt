package de.gymos

import android.content.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.core.net.toUri

fun Context.launchExternal(intent: Intent, vm: GymViewModel) {
    try {
        startActivity(intent)
    } catch (_: Exception) {
        vm.message.value = "Keine passende App verfügbar."
    }
}

fun safeLink(url: String) =
    runCatching {
            val uri = java.net.URI(url)
            uri.scheme == "https" &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo == null &&
                url.length <= 2048
        }
        .getOrDefault(false)

@Composable
fun LinkAction(label: String, url: String, vm: GymViewModel) {
    val c = LocalContext.current
    if (safeLink(url))
        Action(label) {
            c.launchExternal(
                Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE),
                vm,
            )
        }
}

private data class Shortcut(
    val name: String,
    val pkg: String,
    val site: String,
    val glyph: String,
    val color: Long,
)

private val apps =
    listOf(
        Shortcut("Spotify", "com.spotify.music", "https://open.spotify.com", "♫", 0xff62ee90),
        Shortcut(
            "YouTube Music",
            "com.google.android.apps.youtube.music",
            "https://music.youtube.com",
            "▶",
            0xffff8793,
        ),
        Shortcut(
            "Apple Music",
            "com.apple.android.music",
            "https://music.apple.com",
            "♪",
            0xffffa4ca,
        ),
        Shortcut(
            "MyFitnessPal",
            "com.myfitnesspal.android",
            "https://www.myfitnesspal.com",
            "M",
            0xff85c4ff,
        ),
    )

fun playlistService(text: String): String? {
    if (!safeLink(text)) return null
    val uri = java.net.URI(text)
    if (uri.port != -1) return null
    val path = uri.rawPath.trimEnd('/')
    return when (uri.host) {
        "open.spotify.com" ->
            if (path.matches(Regex("(/intl-[a-z]{2})?/playlist/[a-zA-Z0-9]{22}"))) "Spotify"
            else null
        "music.youtube.com",
        "www.youtube.com",
        "youtube.com" ->
            if (
                path == "/playlist" &&
                    uri.rawQuery
                        .orEmpty()
                        .split("&")
                        .filter { it.startsWith("list=") }
                        .singleOrNull()
                        ?.matches(Regex("list=[A-Za-z0-9_-]{10,100}")) == true
            )
                "YouTube Music"
            else null
        "music.apple.com" ->
            if (path.matches(Regex("(/[a-z]{2})?/playlist/([^/]+/)?(pl|p)[.\\-][A-Za-z0-9.-]{5,}")))
                "Apple Music"
            else null
        else -> null
    }
}

fun sharedPlaylist(raw: String): String? {
    if (raw.length > 4096 || raw.contains('{')) return null
    return raw.split(Regex("\\s+"))
        .map { it.trimEnd('.', ',', ')') }
        .firstOrNull { playlistService(it) != null }
}

@Composable
fun PlaylistEditor(initial: String, vm: GymViewModel, close: () -> Unit) {
    var link by remember(initial) { mutableStateOf(initial) }
    val service = playlistService(link)
    val context = LocalContext.current
    Sheet("Trainingsmusik", close) {
        Title("Deine Playlist")
        Hint(
            "Teile eine Playlist aus Spotify, YouTube Music oder Apple Music mit GYM.OS oder füge ihren Link ein."
        )
        OutlinedTextField(
            link,
            { link = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Playlist-Link") },
            isError = link.isNotEmpty() && service == null,
            supportingText = {
                if (link.isNotEmpty() && service == null)
                    Text("Bitte füge einen vollständigen Playlist-Link ein.")
            },
        )
        if (service != null)
            Panel {
                Heading("✓  $service erkannt", 16)
                Hint("Öffentlicher Link · keine Kontoverbindung")
            }
        Spacer(Modifier.weight(1f))
        val remove = initial.isNotEmpty() && link.isEmpty()
        Primary(
            if (remove) "Playlist entfernen" else "Playlist speichern",
            service != null || remove,
        ) {
            vm.runAction(close) {
                changeOptions { it.copy(music = link, service = service.orEmpty()) }
            }
        }
        val app = apps.firstOrNull { it.name == service } ?: apps.first()
        TextButton(
            {
                context.launchExternal(
                    context.packageManager.getLaunchIntentForPackage(app.pkg)
                        ?: Intent(Intent.ACTION_VIEW, app.site.toUri()),
                    vm,
                )
            },
            Modifier.fillMaxWidth(),
        ) {
            Text(app.name + " direkt öffnen")
        }
    }
}

@Composable
fun AppEntry(name: String, status: String, health: Boolean = false, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = open),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).background(Raised, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (apps.take(3).any { it.name == name })
                Icon(androidx.compose.ui.res.painterResource(R.drawable.music), null, tint = Accent)
            else
                Icon(
                    if (health) Icons.Default.Favorite else Icons.Default.DateRange,
                    null,
                    tint = Accent,
                )
        }
        Column(Modifier.weight(1f)) {
            Heading(name, 17)
            Hint(status)
        }
        Text(if (health) "Zugriff" else "Öffnen", color = Accent)
    }
    HorizontalDivider(color = Line)
}

@Composable
fun Integrations(data: Snapshot, vm: GymViewModel) {
    val c = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf(false) }
    val music = data.options.music
    Route("Meine Apps", "Musik, Kalender und Health Connect") { show = true }
    if (edit) {
        MusicHub(data, vm) { edit = false }
        return
    }
    if (!show) return
    Sheet("Meine Apps", { show = false }) {
        Label("Schnellzugriffe")
        var tick by remember { mutableIntStateOf(0) }
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            tick++
            onPauseOrDispose {}
        }
        for (app in apps.drop(3)) {
            val launch = remember(tick, app) { c.packageManager.getLaunchIntentForPackage(app.pkg) }
            val icon =
                remember(tick, app) {
                    runCatching {
                            c.packageManager
                                .getApplicationIcon(app.pkg)
                                .toBitmap(96, 96)
                                .asImageBitmap()
                        }
                        .getOrNull()
                }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable {
                    c.launchExternal(launch ?: Intent(Intent.ACTION_VIEW, app.site.toUri()), vm)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (icon != null) Image(icon, null, Modifier.size(40.dp))
                else
                    Box(
                        Modifier.size(40.dp).background(Color(app.color), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(app.glyph, color = Color.Black, fontSize = 20.sp)
                    }
                Column(Modifier.weight(1f)) {
                    Heading(app.name, 17)
                    Hint(if (launch == null) "Webzugriff" else "Installiert")
                }
                Text(if (launch == null) "Im Web" else "Öffnen", color = Accent)
            }
            HorizontalDivider(color = Line)
        }
        val calendar = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
        if (calendar.resolveActivity(c.packageManager) != null)
            AppEntry("Kalender", "Kalender-App öffnen") { c.launchExternal(calendar, vm) }
        else
            AppEntry("Kalender", "Trainingstermine exportieren") {
                show = false
                vm.destination.value = "gymos.calendar"
            }
        HealthPanel(vm)
        Route("Trainingsmusik", "Dienste und Playlist") { edit = true }
        Action("Widget hinzufügen") {
            val m = android.appwidget.AppWidgetManager.getInstance(c)
            if (
                !m.isRequestPinAppWidgetSupported ||
                    !m.requestPinAppWidget(ComponentName(c, WeekWidget::class.java), null, null)
            )
                vm.message.value = "Homescreen lange drücken und unter Widgets GYM.OS wählen."
        }
        if (data.options.meals.isNotEmpty())
            Confirm("Ernährungswerte löschen", "Alle bisherigen lokalen Ernährungswerte löschen?") {
                vm.runAction { changeOptions { it.copy(meals = emptyMap()) } }
            }
    }
}

@Composable
fun MusicButton(data: Snapshot, vm: GymViewModel) {
    var open by remember { mutableStateOf(false) }
    IconButton({ open = true }, Modifier.background(Color(0xff17210f), CircleShape)) {
        Icon(
            androidx.compose.ui.res.painterResource(R.drawable.music),
            "Trainingsmusik",
            tint = LocalGymAccent.current.brightColor,
        )
    }
    if (open) MusicHub(data, vm) { open = false }
}

@Composable
fun MusicHub(data: Snapshot, vm: GymViewModel, close: () -> Unit) {
    var edit by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val link = data.options.music
    val provider = playlistService(link)
    if (edit) {
        PlaylistEditor(link, vm) { edit = false }
        return
    }
    Drawer("Trainingsmusik", close) {
        val services =
            apps.take(3).sortedByDescending {
                it.name == data.options.service.ifBlank { provider.orEmpty() }
            }
        services.forEachIndexed { i, app ->
            val installed = context.packageManager.getLaunchIntentForPackage(app.pkg)
            val playlist = provider == app.name
            val launch: () -> Unit = {
                vm.runAction { changeOptions { it.copy(service = app.name) } }
                context.launchExternal(
                    if (playlist) Intent(Intent.ACTION_VIEW, link.toUri())
                    else installed ?: Intent(Intent.ACTION_VIEW, app.site.toUri()),
                    vm,
                )
                close()
            }
            val detail =
                if (playlist) "Playlist öffnen"
                else if (installed != null) "App öffnen" else "Im Browser öffnen"
            if (i == 0) {
                Surface(shape = rounded, color = Raised) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier.size(42.dp).background(Color(app.color), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(app.glyph, color = Color.Black, fontSize = 22.sp)
                            }
                            Column {
                                Heading(app.name, 18)
                                Hint(if (playlist) "Meine Trainingsplaylist" else detail)
                            }
                        }
                        Primary(
                            if (playlist) "Playlist öffnen" else app.name + " öffnen",
                            action = launch,
                        )
                    }
                }
            } else AppEntry(app.name, detail, open = launch)
        }
        Route(
            if (provider != null) "Playlist ändern" else "Playlist einrichten",
            "Link einfügen oder mit GYM.OS teilen",
        ) {
            edit = true
        }
    }
}
