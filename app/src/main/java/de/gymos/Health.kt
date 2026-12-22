package de.gymos

import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.health.connect.client.*
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.*
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.*
import kotlinx.coroutines.*

class RationaleActivity : android.app.Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        android.app.AlertDialog.Builder(this)
            .setTitle("GYM.OS · Health Connect")
            .setMessage(
                "GYM.OS fasst freigegebene Messwerte lokal zusammen. Die Ansicht speichert keine Kopie. Nur auf deinen Wunsch werden Beginn und Ende abgeschlossener Krafttrainings in Health Connect geschrieben. Dort können freigegebene Apps darauf zugreifen. Zugriffe und Daten kannst du in Health Connect löschen."
            )
            .setPositiveButton("OK", null)
            .setOnDismissListener { finish() }
            .show()
    }
}

private val writeExercise = HealthPermission.getWritePermission(ExerciseSessionRecord::class)

@Composable
fun HealthPanel(vm: GymViewModel, session: WorkoutSession? = null) {
    val c = LocalContext.current
    val available = remember {
        runCatching { HealthConnectClient.getSdkStatus(c) == HealthConnectClient.SDK_AVAILABLE }
            .getOrDefault(false)
    }
    if (!available) {
        if (session == null)
            Hint("Health Connect nicht verfügbar · manuelle Eingaben bleiben möglich.")
        return
    }
    val client =
        remember { runCatching { HealthConnectClient.getOrCreate(c) }.getOrNull() } ?: return
    var granted by remember { mutableStateOf(emptySet<String>()) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val request =
        rememberLauncherForActivityResult(
            PermissionController.createRequestPermissionResultContract()
        ) {
            refresh++
        }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        refresh++
        onPauseOrDispose {}
    }
    LaunchedEffect(refresh) {
        granted =
            runCatching { client.permissionController.getGrantedPermissions() }
                .getOrDefault(emptySet())
    }
    if (session != null) {
        if (session.end == null || session.end <= session.start || writeExercise !in granted) return
        val id = "gymos-" + session.id
        fun transfer(remove: Boolean) {
            scope.launch {
                vm.message.value =
                    try {
                        if (remove)
                            client.deleteRecords(
                                ExerciseSessionRecord::class,
                                emptyList(),
                                listOf(id),
                            )
                        else {
                            val start = Instant.ofEpochMilli(session.start)
                            val end = Instant.ofEpochMilli(session.end)
                            val zone = ZoneId.systemDefault().rules
                            client.insertRecords(
                                listOf(
                                    ExerciseSessionRecord(
                                        startTime = start,
                                        endTime = end,
                                        startZoneOffset = zone.getOffset(start),
                                        endZoneOffset = zone.getOffset(end),
                                        exerciseType =
                                            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING,
                                        metadata =
                                            Metadata.manualEntry(id, System.currentTimeMillis()),
                                    )
                                )
                            )
                        }
                        if (remove) "Löschung in Health Connect angefordert."
                        else "Zeitraum an Health Connect übergeben."
                    } catch (_: Exception) {
                        "Health Connect nicht erreichbar. Freigabe prüfen."
                    }
            }
        }
        Action("Trainingszeit an Health Connect senden") { transfer(false) }
        Confirm("Aus Health Connect entfernen", "Nur die externe Kopie löschen?") { transfer(true) }
        Hint("Lokales Löschen entfernt die externe Kopie nicht.")
        return
    }
    var expand by remember { mutableStateOf(false) }
    AppEntry(
        "Health Connect",
        if (granted.isEmpty()) "Nicht verbunden" else "Verbunden",
        health = true,
    ) {
        expand = !expand
    }
    if (!expand) return
    Sheet("Health Connect", { expand = false }) {
        Title("Deine Daten")
        val choices =
            listOf(
                    WeightRecord::class to "Gewichtsverlauf",
                    StepsRecord::class to "Schritte",
                    SleepSessionRecord::class to "Schlaf",
                    NutritionRecord::class to "Ernährung",
                    ExerciseSessionRecord::class to "Aktivitäten",
                )
                .map { HealthPermission.getReadPermission(it.first) to it.second } +
                (writeExercise to "Trainingszeit aus dem Verlauf senden")
        var selected by remember(granted) { mutableStateOf(emptySet<String>()) }
        Hint(
            "Freigegebene Werte erscheinen unter Heute. Trainingszeiten sendest du einzeln im Verlauf."
        )
        for ((key, name) in choices) {
            if (key in granted) Hint("✓ $name")
            else
                Toggle(name, key in selected) {
                    selected = if (it) selected + key else selected - key
                }
        }
        if (selected.isNotEmpty()) Primary("Auswahl freigeben") { request.launch(selected) }
        if (granted.isNotEmpty())
            Confirm("Zugriff trennen", "Alle Health-Connect-Freigaben widerrufen?") {
                scope.launch {
                    runCatching { client.permissionController.revokeAllPermissions() }
                        .onFailure {
                            vm.message.value = "Bitte direkt in Health Connect widerrufen."
                        }
                    refresh++
                }
            }
    }
}

fun healthDuration(minutes: Long): String? =
    when {
        minutes <= 0 -> null
        minutes < 60 -> "$minutes min"
        else -> "${minutes/60} h ${minutes%60} min"
    }

private suspend fun HealthConnectClient.summary(day: LocalDate): List<String> {
    val granted = permissionController.getGrantedPermissions()
    val zone = ZoneId.systemDefault()
    val now = Instant.now()
    val start = day.atStartOfDay(zone).toInstant()
    if (now <= start) return emptyList()
    val range = TimeRangeFilter.between(start, now)
    val out = mutableListOf<String>()
    suspend fun read(
        type: kotlin.reflect.KClass<out androidx.health.connect.client.records.Record>,
        block: suspend () -> Unit,
    ) {
        if (HealthPermission.getReadPermission(type) in granted)
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                /* Other grants remain independent. */
            }
    }
    read(StepsRecord::class) {
        val metric = StepsRecord.COUNT_TOTAL
        aggregate(AggregateRequest(setOf(metric), range))[metric]?.let {
            out.add(it.toDouble().fmt() + " Schritte")
        }
    }
    read(SleepSessionRecord::class) {
        val metric = SleepSessionRecord.SLEEP_DURATION_TOTAL
        val night =
            TimeRangeFilter.between(
                day.minusDays(1).atTime(18, 0).atZone(zone).toInstant(),
                minOf(now, day.atTime(18, 0).atZone(zone).toInstant()),
            )
        aggregate(AggregateRequest(setOf(metric), night))[metric]
            ?.toMinutes()
            ?.let(::healthDuration)
            ?.let { out.add("Schlaf seit gestern Abend · $it") }
    }
    read(ExerciseSessionRecord::class) {
        val metric = ExerciseSessionRecord.EXERCISE_DURATION_TOTAL
        aggregate(AggregateRequest(setOf(metric), range))[metric]
            ?.toMinutes()
            ?.let(::healthDuration)
            ?.let { out.add("Training · $it") }
    }
    read(WeightRecord::class) {
        val week = TimeRangeFilter.between(day.minusDays(6).atStartOfDay(zone).toInstant(), now)
        val rows =
            readRecords(ReadRecordsRequest(WeightRecord::class, week, ascendingOrder = false))
                .records
        val latest = rows.firstOrNull() ?: return@read
        val daily =
            rows
                .filter { it.metadata.dataOrigin == latest.metadata.dataOrigin }
                .distinctBy { it.time.atZone(zone).toLocalDate() }
        val kg = latest.weight.inKilograms
        val diff = kg - daily.last().weight.inKilograms
        val delta =
            if (daily.size > 1)
                " · " +
                    (if (diff > 0) "+" else "") +
                    diff.fmt() +
                    " kg seit " +
                    daily.last().time.atZone(zone).toLocalDate().short()
            else ""
        out.add(kg.fmt() + " kg am " + latest.time.atZone(zone).toLocalDate().short() + delta)
    }
    read(NutritionRecord::class) {
        // Nutrition lacks priority-based deduplication. Use the latest contributing source alone.
        val origin =
            readRecords(ReadRecordsRequest(NutritionRecord::class, range, ascendingOrder = false))
                .records
                .firstOrNull { it.energy != null || it.protein != null }
                ?.metadata
                ?.dataOrigin ?: return@read
        val energy = NutritionRecord.ENERGY_TOTAL
        val protein = NutritionRecord.PROTEIN_TOTAL
        val totals = aggregate(AggregateRequest(setOf(energy, protein), range, setOf(origin)))
        val values =
            listOfNotNull(
                totals[energy]?.inKilocalories?.let { it.fmt() + " kcal" },
                totals[protein]?.inGrams?.let { it.fmt() + " g Protein" },
            )
        if (values.isNotEmpty()) out.add(values.joinToString(" · "))
    }
    return out
}

@Composable
fun HealthToday(day: LocalDate) {
    val c = LocalContext.current
    var rows by remember(day) { mutableStateOf(emptyList<String>()) }
    val scope = rememberCoroutineScope()
    androidx.lifecycle.compose.LifecycleResumeEffect(day) {
        val job =
            scope.launch {
                val values =
                    runCatching { HealthConnectClient.getOrCreate(c).summary(day) }
                        .getOrDefault(emptyList())
                if (isActive) rows = values
            }
        onPauseOrDispose {
            job.cancel()
            rows = emptyList()
        }
    }
    if (rows.isNotEmpty())
        Panel {
            Label("Health Connect")
            rows.forEach { androidx.compose.material3.Text(it) }
        }
}
