package de.gymos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.*

val Lime = Color(0xFFD8F872)
val OnLime = Color(0xFF17210F)
val OnLimeSoft = Color(0xFF263317)
val Ink = Color(0xFF101310)
val White = Color(0xFFF2F5EF)
val Muted
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Accent
    @Composable get() = MaterialTheme.colorScheme.primary
val Raised
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
val Line
    @Composable get() = MaterialTheme.colorScheme.outlineVariant
val grid = 8.dp
val gutter = grid * 2
val rounded = RoundedCornerShape(18.dp)
val coachShape = rounded
val weekdays = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")

@Composable
fun GymTheme(light: Boolean, accentId: String = "lime", content: @Composable () -> Unit) {
    val palette = accentPalette(accentId)
    val surface = if (light) Color.White else Color(0xFF1C221C)
    val raised = if (light) Color(0xFFE6EDDD) else Color(0xFF263025)
    val background = if (light) Color(0xFFF5F7F1) else Ink
    val fg = if (light) Color(0xFF162012) else White
    val muted = if (light) Color(0xFF4F5D4D) else Color(0xFFB5BFB4)
    val accent = if (light) palette.deepColor else palette.brightColor
    val line = if (light) Color(0xFFD3DCCE) else Color(0xFF354035)
    val colors =
        (if (light) lightColorScheme() else darkColorScheme()).copy(
            primary = accent,
            onPrimary = if (light) Color.White else palette.onBrightColor,
            primaryContainer = palette.brightColor,
            onPrimaryContainer = palette.onBrightColor,
            secondary = accent,
            onSecondary = if (light) Color.White else palette.onBrightColor,
            secondaryContainer = raised,
            onSecondaryContainer = fg,
            tertiary = accent,
            onTertiary = if (light) Color.White else palette.onBrightColor,
            surface = surface,
            onSurface = fg,
            background = background,
            onBackground = fg,
            surfaceVariant = raised,
            onSurfaceVariant = muted,
            outlineVariant = line,
            outline = if (light) Color(0xFF74816C) else Color(0xFF859380),
            surfaceTint = Color.Transparent,
            surfaceContainer = surface,
            surfaceContainerHigh = raised,
            surfaceContainerHighest = raised,
            surfaceContainerLow = surface,
            surfaceContainerLowest = background,
            surfaceBright = raised,
            surfaceDim = background,
        )
    val body =
        androidx.compose.ui.text.TextStyle(
            fontSize = 16.sp,
            lineHeight = 24.sp,
            letterSpacing = 0.sp,
        )
    CompositionLocalProvider(LocalGymAccent provides palette) {
        MaterialTheme(
            colorScheme = colors,
            typography =
                Typography(
                    bodyLarge = body,
                    bodyMedium = body.copy(fontSize = 15.sp, lineHeight = 22.sp),
                    labelLarge = body.copy(fontWeight = FontWeight.Bold),
                ),
            shapes =
                Shapes(
                    small = RoundedCornerShape(12.dp),
                    medium = RoundedCornerShape(16.dp),
                    large = rounded,
                    extraLarge = coachShape,
                ),
            content = content,
        )
    }
}

@Composable
fun Title(text: String) {
    val size = 32
    Text(
        text,
        fontSize = size.sp,
        lineHeight = (size + 4).sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-1.5).sp,
        modifier = Modifier.padding(end = 4.dp).semantics { heading() },
    )
}

@Composable
fun Track(value: Float) {
    val fraction by
        androidx.compose.animation.core.animateFloatAsState(
            value.coerceIn(0f, 1f),
            animationSpec =
                if (LocalMotion.current) androidx.compose.animation.core.spring()
                else androidx.compose.animation.core.snap(),
            label = "Fortschritt",
        )
    val color = Accent
    val base = Line
    Canvas(Modifier.fillMaxWidth().height(5.dp).progressSemantics(fraction)) {
        drawRoundRect(base, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height))
        drawRoundRect(
            color,
            size = size.copy(width = size.width * fraction),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height),
        )
    }
}

@Composable
fun Route(text: String, detail: String? = null, click: () -> Unit) {
    val glyph =
        when (text) {
            "Übungsbibliothek" -> Icons.Default.Search
            "KI-Plan importieren",
            "KI-Anleitung" -> Icons.Default.Add
            "Verlauf",
            "Wochenrückblick",
            "Woche ansehen" -> Icons.Default.DateRange
            "Zielpfad",
            "Nächste Woche" -> Icons.Default.Star
            "Profil & Ziele" -> Icons.Default.Person
            "Darstellung" -> Icons.Default.Settings
            "Erinnerungen" -> Icons.Default.Notifications
            "Satzpause" -> Icons.Default.Info
            "Meine Apps",
            "Muskelgruppen" -> Icons.Default.Favorite
            "Datenschutz & Dateien" -> Icons.Default.Lock
            "Trainingspläne",
            "Übungsentwicklung" -> Icons.AutoMirrored.Filled.List
            else -> null
        }
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = click)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Box(
                Modifier.size(38.dp).background(Raised, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(glyph, null, tint = Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(text, fontWeight = FontWeight.Bold)
            detail?.let { Hint(it) }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Accent)
    }
    HorizontalDivider(color = Line)
}

@Composable
fun Heading(text: String, size: Int = 20) {
    Text(
        text,
        fontSize = size.sp,
        lineHeight = (size + 5).sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.5).sp,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable fun Hint(text: String) = Text(text, color = Muted, fontSize = 14.sp, lineHeight = 19.sp)

@Composable
fun Panel(modifier: Modifier = Modifier, body: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = rounded, border = BorderStroke(1.dp, Line)) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(grid),
            content = body,
        )
    }
}

@Composable
fun Primary(text: String, enabled: Boolean = true, play: Boolean = false, action: () -> Unit) {
    Button(
        action,
        Modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
    ) {
        if (play) Icon(Icons.Default.PlayArrow, null, Modifier.padding(end = 6.dp))
        Text(
            text,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

@Composable
fun Action(text: String, action: () -> Unit) {
    OutlinedButton(
        action,
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Text(text, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Confirm(label: String, question: String, action: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton({ open = true }) { Text(label, color = MaterialTheme.colorScheme.error) }
    if (open)
        Drawer(label + "?", { open = false }) {
            Text(question)
            Button(
                {
                    open = false
                    action()
                },
                Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(14.dp),
                colors =
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
            ) {
                Text(label)
            }
            TextButton({ open = false }, Modifier.fillMaxWidth()) { Text(gymSharedText(R.string.shared_cancel)) }
        }
}

@Composable
fun Notice(text: String, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Label("GYM.OS") },
        text = { Text(text) },
        confirmButton = { TextButton(dismiss) { Text(gymSharedText(R.string.shared_ok)) } },
    )
}

@Composable
fun Field(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    number: Boolean = false,
    edit: (String) -> Unit,
) {
    OutlinedTextField(
        value,
        { if (!number || it.matches(Regex("[0-9]{0,4}([.,][0-9]{0,2})?"))) edit(it) },
        modifier.fillMaxWidth(),
        label = { Text(label) },
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            ),
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text),
        shape = RoundedCornerShape(12.dp),
    )
}

@Composable
private fun SingleChoice(label: String, selected: Boolean, change: () -> Unit) {
    FilterChip(
        selected,
        change,
        label = { Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
        leadingIcon = if (selected) {
            { Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onPrimary) }
        } else null,
        shape = RoundedCornerShape(14.dp),
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Accent,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

@Composable
fun Choices(items: List<String>, current: String, change: (String) -> Unit) {
    Row(
        Modifier.selectableGroup().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(grid),
    ) {
        items.forEach { label -> SingleChoice(label, current == label) { change(label) } }
    }
}

/** Keeps short lists and all their choices visible on narrow, large-font screens. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WrappedChoices(items: List<String>, current: String, change: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(grid),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { label -> SingleChoice(label, current == label) { change(label) } }
    }
}

/** Typed choices preserve the model ID when labels change with the pilot locale. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> WrappedValueChoices(items: List<T>, current: T, label: (T) -> String, change: (T) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(grid), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { value -> SingleChoice(label(value), value == current) { change(value) } }
    }
}

@Composable
fun Sheet(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.safeDrawingPadding()
                        .imePadding()
                        .widthIn(max = 660.dp)
                        .padding(horizontal = gutter)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(close) {
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                gymSharedText(R.string.shared_back),
                                Modifier.graphicsLayer { rotationZ = 180f },
                            )
                        }
                        Heading(title, 19)
                    }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        Column(
                            Modifier.fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = maxHeight)
                                .padding(vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = body,
                        )
                    }
                }
            }
        }
    }
}

/** CREW is a first-class tab without ever shifting the legacy local route numbers. */
internal enum class GymTab(val legacyPage: Int?, val label: String) {
    TODAY(0, "Heute"), TRAINING(1, "Training"), COACH(2, "Coach"), CREW(null, "CREW"), PROGRESS(3, "Fortschritt");
    companion object {
        fun fromLegacy(page: Int) = entries.firstOrNull { it.legacyPage == page } ?: TODAY
        fun available(crewConfigured: Boolean) = entries.filter { crewConfigured || it != CREW }
    }
}

@Composable
internal fun GymBottomTabs(tabs: List<GymTab>, activeTab: GymTab, canLeave: Boolean, select: (GymTab) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val rows = if (tabs.size == 5 && scale >= 1.5f && maxWidth < 500.dp) listOf(tabs.take(3), tabs.drop(3)) else listOf(tabs)
        Column(Modifier.fillMaxWidth()) {
            rows.forEach { rowTabs ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                rowTabs.forEach { tab ->
                    val active = tab == activeTab
                    val tint = if (active) Accent else Muted
                    Column(
                        Modifier.weight(if (tab == GymTab.PROGRESS) 1.2f else 1f)
                            .selectable(active, enabled = canLeave || tab == GymTab.CREW, role = Role.Tab) { select(tab) }
                            .heightIn(min = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier.size(52.dp, 32.dp)
                                .background(
                                    if (active) Raised else Color.Transparent,
                                    RoundedCornerShape(14.dp),
                                )
                                .border(
                                    if (active) 1.dp else 0.dp,
                                    if (active) Accent else Color.Transparent,
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            when (tab) {
                                GymTab.TODAY -> Icon(Icons.Default.Home, null, tint = tint)
                                GymTab.TRAINING ->
                                    Icon(
                                        painterResource(R.drawable.weight),
                                        null,
                                        tint = tint,
                                    )
                                GymTab.COACH ->
                                    Icon(
                                        painterResource(R.drawable.mark),
                                        null,
                                        tint = tint,
                                        modifier = Modifier.size(32.dp),
                                    )
                                GymTab.CREW -> Icon(painterResource(R.drawable.crew), null, tint = tint, modifier = Modifier.size(24.dp))
                                GymTab.PROGRESS ->
                                    Icon(
                                        painterResource(R.drawable.trend),
                                        null,
                                        tint = tint,
                                    )
                            }
                        }
                        Text(
                            gymTabText(tab),
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                            color = tint,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
fun GymScreen(data: Snapshot, vm: GymViewModel, exportBackup: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(if (data.live != null) 1 else 0) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val clock = vm.store.clock
    var today by remember { mutableStateOf(LocalDate.now(clock)) }
    LaunchedEffect(today) {
        val midnight = today.plusDays(1).atStartOfDay(clock.zone)
        kotlinx.coroutines.delay(
            Duration.between(clock.instant(), midnight.toInstant()).toMillis() + 100
        )
        today = LocalDate.now(clock)
    }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now(clock)
        onPauseOrDispose {}
    }
    val stats = remember(data, today) { Analysis(data, today, clock.zone) }
    val crewRequested by vm.showCrew.collectAsState()
    val crewEntryPending by vm.crewEntry.pending.collectAsState()
    CrewEntryConfirmation(crewEntryPending) { accept ->
        if (accept) settings = false
        vm.crewEntry.confirm(accept)
    }
    val crewSelected = crewRequested && BuildConfig.CREW_URL.isNotBlank()
    val activeTab = if (crewSelected) GymTab.CREW else GymTab.fromLegacy(page)
    val availableTabs = GymTab.available(BuildConfig.CREW_URL.isNotBlank())
    val crewCanLeave = if (crewSelected) {
        val clientState by vm.crew.state.collectAsState()
        val recovery by vm.crew.recoveryCode.collectAsState()
        !clientState.busy && recovery.isBlank()
    } else true
    fun leaveCrew(): Boolean {
        if (crewSelected && !vm.crew.closeView()) return false
        vm.crewEntry.leave()
        return true
    }
    var goals by rememberSaveable { mutableStateOf(false) }
    var history by rememberSaveable { mutableStateOf(false) }
    val historyState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var detailOrigin by rememberSaveable { mutableStateOf("history") }
    val go: (Int) -> Unit = { target ->
        if (leaveCrew()) {
            detail = null
            history = target == GymTab.PROGRESS.legacyPage
            page = GymTab.fromLegacy(target).legacyPage ?: 0
        }
    }
    fun selectTab(tab: GymTab) {
        if (tab == GymTab.CREW) {
            if (!crewSelected) {
                detail = null; history = false
                vm.crewEntry.openFromTab()
            }
        } else if (leaveCrew()) {
            detail = null; history = false
            page = tab.legacyPage ?: 0
        }
    }
    LaunchedEffect(crewSelected) { if (crewSelected) { detail = null; history = false } }
    LaunchedEffect(data.live?.id) { if (data.live != null && !crewSelected) go(1) }
    val destination by vm.destination.collectAsState()
    var calendar by rememberSaveable { mutableStateOf(false) }
    var weight by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(destination) {
        when (destination) {
            "gymos.calendar" -> {
                settings = false
                calendar = true
            }
            "gymos.weight" -> weight = true
            "gymos.resume" -> go(1)
            "gymos.start" -> {
                go(1)
                if (data.live == null) vm.runAction { start(stats.next?.second) }
            }
        }
        vm.destination.value = ""
    }
    if (calendar) CalendarWeek(stats, vm) { calendar = false }
    if (weight) Weigh(data, vm) { weight = false }
    BackHandler(crewSelected || page != 0 || detail != null) {
        when {
            crewSelected -> { if (crewCanLeave) leaveCrew() }
            detail != null -> if (detailOrigin == "today") go(0) else go(3)
            history -> history = false
            else -> go(0)
        }
    }
    val training = !crewSelected && page == 1 && data.live != null
    Scaffold(
        bottomBar = {
            if (detail == null || crewSelected)
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.navigationBarsPadding()) {
                        HorizontalDivider(color = Line)
                        if (data.live != null && (crewSelected || page !in 0..1)) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .background(Raised)
                                    .clickable(enabled = crewCanLeave) { go(1) }
                                    .padding(horizontal = 16.dp)
                                    .heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.PlayArrow, null, tint = Accent)
                                Text(
                                    gymSharedText(R.string.shared_resume_training),
                                    Modifier.weight(1f),
                                    color = Accent,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        GymBottomTabs(availableTabs, activeTab, crewCanLeave, ::selectTab)
                    }
                }
        }
    ) { insets ->
        Box(
            Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets).imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = gutter)) {
                if (!training && detail == null)
                    Row(
                        Modifier.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(R.drawable.mark),
                            null,
                            Modifier.size(36.dp),
                            tint = Accent,
                        )
                        Box(Modifier.weight(1f)) { Heading("GYM.OS", 19) }
                        IconButton({ settings = true }, enabled = crewCanLeave) {
                            Icon(painterResource(R.drawable.sliders), gymSharedText(R.string.shared_settings))
                        }
                    }
                if (!crewSelected && !training && page != 0) data.live?.let { Clock(it, vm, page == 1) { go(1) } }
                key(activeTab, detail, data.live?.id, history) {
                    val session =
                        if (page == 1) data.live else stats.history.find { it.id == detail }

                    Column(
                        Modifier.verticalScroll(rememberScrollState())
                            .padding(top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(if (training) 8.dp else 12.dp),
                    ) {
                        if (crewSelected) CrewScreen(stats, vm) { if (crewCanLeave) leaveCrew() }
                        else if (session != null)
                            Workout(stats, session, vm, go,
                                backFromDetail = { if (detailOrigin == "today") go(0) else go(3) },
                                detailBackLabel = if (detailOrigin == "today") gymSharedText(R.string.shared_today) else gymSharedText(R.string.shared_history),
                                doneFromDetail = { if (detailOrigin == "history") go(3) else go(0) }) {
                                go(3)
                                detailOrigin = "completion"
                                detail = session.id
                            }
                        else
                            when (page) {
                                0 ->
                                    Overview(stats, vm, go) {
                                        go(3)
                                        detailOrigin = "today"
                                        detail = it
                                    }
                                1 -> Plans(stats, vm)
                                2 -> Coach(stats, vm, go)
                                3 -> {
                                    if (!history) Title(gymSharedText(R.string.shared_progress))
                                    else TextButton({ history = false }) { Text(gymSharedText(R.string.shared_progress_back)) }
                                    if (history) historyState.SaveableStateProvider("history") {
                                        History(stats, vm, go) { detailOrigin = "history"; detail = it }
                                    } else Progress(stats, vm, go)
                                }
                            }
                    }
                }
            }
        }
    }
    if (data.profile?.setup == "new" && data.live == null) GoalEditor(data, vm, true) {}
    val incoming by vm.incoming.collectAsState()
    incoming?.let {
        ImportSheet(data, vm, it) {
            vm.incoming.value = null
            if (data.live == null && sharedPlaylist(it) == null) go(1)
        }
    }
    if (settings) Settings(data, vm, exportBackup) { settings = false }
    if (goals) Goals(data, vm) { goals = false }
}

@Composable
fun Records(stats: Analysis, records: List<Record>) {
    if (records.isEmpty()) Hint("Rekorde entstehen ab der zweiten vergleichbaren Einheit.")
    records.forEach { r ->
        Text(stats.data.exercise(r.effort.exercise).label + " · " + r.value, color = Accent)
        Hint(r.title + " · " + r.effort.day.short())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Drawer(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .imePadding()
                .padding(start = gutter, end = gutter),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Keep the close affordance reachable at 320dp / 200% font, even while the body scrolls.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Heading(title, 22) }
                IconButton(close) { Icon(Icons.Default.Close, gymSharedText(R.string.shared_close)) }
            }
            Column(
                Modifier.fillMaxWidth().weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = body,
            )
        }
    }
}
