package de.gymos

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@HiltAndroidApp
class GymApp : Application() {
    @Volatile var visible = false
    @Inject lateinit var database: GymDatabase

    override fun onCreate() {
        super.onCreate()
        // The optional native inference process must not open training data or schedule jobs.
        if (isLocalAiProcess(this)) return
        CoroutineScope(Dispatchers.IO).launch {
            val data =
                try {
                    database.dao().read()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
            widgets(data)
            reminders(this@GymApp, data.notifications.enabled)
            syncRest(this@GymApp, database)
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object Storage {
    @Provides fun clock(): java.time.Clock = java.time.Clock.systemDefaultZone()

    @Provides
    @Singleton
    fun provide(@ApplicationContext context: Context): GymDatabase =
        Room.databaseBuilder(context, GymDatabase::class.java, "gym.db")
            .addMigrations(migration12, migration23, migration34, migration45)
            .addCallback(
                object : androidx.room.RoomDatabase.Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.query("PRAGMA secure_delete=ON").use { it.moveToFirst() }
                    }
                }
            )
            .build()
}

internal val onlineCoachKey = booleanPreferencesKey("onlineCoachOwnerV1")
private val betaCoachSelectedKey = booleanPreferencesKey("cloudCoachSelectedV1")

@HiltViewModel
class GymViewModel @Inject constructor(val store: Store) : ViewModel() {
    internal val crew by lazy { CrewClient(viewModelScope) }
    internal val showCrew = MutableStateFlow(false)
    val incoming = MutableStateFlow<String?>(null)
    val destination = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)
    val data =
        store.state
            .catch { message.value = "Datenbank konnte nicht geladen werden." }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    internal val cloudCoachBeta by lazy { CloudCoachBeta(store.context) }
    private val pauseNetworkCoach = MutableStateFlow(false)
    private val coachAccess = CoachOwnerAccess(store.context)
    val coachFingerprint = coachAccess.fingerprint
    val coachAccessBusy = MutableStateFlow(false)

    init {
        if (onlineCoachConfigured) viewModelScope.launch {
            coachAccess.reload()
            cloudCoachBeta.reload()
        }
    }

    val onlineCoachEnabled = combine(store.context.preferences.data, coachFingerprint, pauseNetworkCoach) { prefs, fingerprint, paused ->
        !paused && onlineCoachConfigured && fingerprint != null && prefs[onlineCoachKey] == true
    }.catch { if (it is java.io.IOException) emit(false) else throw it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val cloudCoachSelected = combine(store.context.preferences.data, cloudCoachBeta.status, pauseNetworkCoach) { prefs, status, paused ->
        !paused && onlineCoachConfigured && status == CloudCoachBetaStatus.ENABLED && prefs[betaCoachSelectedKey] == true
    }.catch { if (it is java.io.IOException) emit(false) else throw it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setCloudCoachSelected(enabled: Boolean) {
        viewModelScope.launch {
            store.context.preferences.edit { prefs ->
                prefs[betaCoachSelectedKey] = enabled && cloudCoachBeta.status.value == CloudCoachBetaStatus.ENABLED
                if (enabled) prefs[onlineCoachKey] = false
            }
        }
    }

    // Explicit local selection never silently restores a previously used network mode.
    fun pauseAllCloudCoaches() {
        pauseNetworkCoach.value = true
        viewModelScope.launch {
            try {
                store.context.preferences.edit {
                    it[betaCoachSelectedKey] = false
                    it[onlineCoachKey] = false
                }
                pauseNetworkCoach.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message.value = "Cloud-KI bleibt vorsichtshalber deaktiviert."
            }
        }
    }

    internal suspend fun resetAllCoachData() {
        pauseNetworkCoach.value = true
        store.context.preferences.edit { it.remove(betaCoachSelectedKey) }
        if (!cloudCoachBeta.revoke()) message.value = "Cloud-KI lokal aus; Serverwiderruf kann online wiederholt werden."
        forgetCoachAccess()
        DeviceCoach.get(store.context).removeModel()
        pauseNetworkCoach.value = false
    }

    internal fun personalCoachEngine() = configuredOnlineCoach(coachAccess)

    fun makeCoachAccess() {
        if (!onlineCoachConfigured || coachAccessBusy.value) return
        coachAccessBusy.value = true
        viewModelScope.launch {
            try {
                store.context.preferences.edit { it[onlineCoachKey] = false }
                coachAccess.create()
                message.value = "Persönlichen Freischaltcode kopieren und beim Besitzer des Endpunkts freigeben lassen."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message.value = "Kein sicherer Geräteschlüssel verfügbar. Der lokale Coach bleibt aktiv."
            } finally {
                coachAccessBusy.value = false
            }
        }
    }

    fun setOnlineCoach(enabled: Boolean) {
        if (coachAccessBusy.value) return
        coachAccessBusy.value = true
        viewModelScope.launch {
            try {
                if (!enabled) {
                    store.context.preferences.edit { it[onlineCoachKey] = false }
                    return@launch
                }
                val fingerprint = coachFingerprint.value
                val token = if (onlineCoachConfigured) coachAccess.token() else null
                val verified = token != null && CoachHttps(BuildConfig.COACH_URL, token).verifyOwner()
                val ready = verified && fingerprint != null && fingerprint == coachFingerprint.value
                store.context.preferences.edit {
                    it[onlineCoachKey] = ready
                    if (ready) it[betaCoachSelectedKey] = false
                }
                if (!ready) message.value = "Persönlicher Testzugang noch nicht freigegeben oder nicht erreichbar. Lokal weiter."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                store.context.preferences.edit { it[onlineCoachKey] = false }
                message.value = "Persönlicher Testzugang nicht erreichbar. Lokal weiter."
            } finally {
                coachAccessBusy.value = false
            }
        }
    }

    internal suspend fun forgetCoachAccess() {
        store.context.preferences.edit {
            it.remove(onlineCoachKey)
            it.remove(booleanPreferencesKey("onlineCoach"))
        }
        coachAccess.forget()
    }

    fun removeCoachAccess() {
        if (coachAccessBusy.value) return
        coachAccessBusy.value = true
        viewModelScope.launch {
            try {
                forgetCoachAccess()
                message.value = "Gerätezugang entfernt. Der lokale Coach bleibt aktiv."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message.value = "Gerätezugang konnte nicht vollständig entfernt werden."
            } finally {
                coachAccessBusy.value = false
            }
        }
    }

    fun exportBackup(uri: android.net.Uri?) {
        viewModelScope.launch {
            message.value =
                try {
                    val file =
                        withContext(Dispatchers.IO) {
                            store.backupSnapshot().saveBackup(store.context.contentResolver, uri)
                        }
                    val path = if (uri == null) "Downloads/" else ""
                    "JSON-Backup geprüft · ${file.size} Byte\n$path${file.name}"
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    "Backup konnte nicht geschrieben oder geprüft werden. Wähle einen anderen Speicherort."
                }
        }
    }

    fun runAction(success: () -> Unit = {}, block: suspend Store.() -> Unit) {
        viewModelScope.launch {
            try {
                store.block()
                success()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message.value =
                    if (e.message == "Bestätige zuerst einen Satz.") e.message
                    else "Aktion fehlgeschlagen. Prüfe Eingabe und Speicherplatz."
            }
        }
    }
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        (application as GymApp).visible = true
        lifecycleScope.launch(Dispatchers.IO) { syncRest(application, vm.store.db) }
    }

    override fun onPause() {
        (application as GymApp).visible = false
        super.onPause()
    }

    private val vm: GymViewModel by viewModels()
    // Register before the UI loads so a recreated activity receives the picker result.
    private val backupFile =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.CreateDocument(
                "application/json"
            )
        ) { uri ->
            uri?.let { vm.exportBackup(it) }
        }

    private fun route(intent: android.content.Intent) {
        val action = intent.action.orEmpty()
        if (action == "gymos.crew" && BuildConfig.CREW_URL.isNotEmpty()) {
            vm.showCrew.value = true
            return
        }
        if (action == android.content.Intent.ACTION_SEND) {
            val uri =
                androidx.core.content.IntentCompat.getParcelableExtra(
                    intent,
                    android.content.Intent.EXTRA_STREAM,
                    android.net.Uri::class.java,
                )
            lifecycleScope.launch {
                try {
                    vm.incoming.value =
                        if (
                            uri != null &&
                                uri.scheme == "content" &&
                                uri.authority != "de.gymos.files"
                        )
                            withContext(Dispatchers.IO) {
                                checkNotNull(contentResolver.openInputStream(uri)).readTransfer()
                            }
                        else
                            requireNotNull(intent.getStringExtra(android.content.Intent.EXTRA_TEXT))
                                .also { require(it.length <= FILE_LIMIT) }
                } catch (_: Exception) {
                    vm.message.value = "Datei nicht lesbar oder zu groß."
                }
            }
        }
        if (
            action == "gymos.start" &&
                runCatching {
                        androidx.core.content.IntentCompat.getParcelableExtra(
                            intent,
                            "widget",
                            android.app.PendingIntent::class.java,
                        )
                    }
                    .getOrNull() != openSession()
        )
            return
        vm.destination.value = action
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        route(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) route(intent)
        enableEdgeToEdge()
        val shortcuts = getSystemService(android.content.pm.ShortcutManager::class.java)
        if (!shortcuts.isRateLimitingActive)
            runCatching {
                shortcuts.dynamicShortcuts =
                    listOf(
                            "gymos.resume" to "Zum Training",
                            "gymos.weight" to "Gewicht erfassen",
                            "gymos.calendar" to "Wochenplan",
                        )
                        .map { (id, title) ->
                            android.content.pm.ShortcutInfo.Builder(this, id)
                                .setShortLabel(title)
                                .setIntent(
                                    android.content
                                        .Intent(this, MainActivity::class.java)
                                        .setAction(id)
                                )
                                .build()
                        }
            }
        setContent {
            val data by vm.data.collectAsStateWithLifecycle()
            val light =
                if (data?.options?.systemTheme == true)
                    !androidx.compose.foundation.isSystemInDarkTheme()
                else data?.light == true
            SideEffect {
                val controller =
                    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = light
                controller.isAppearanceLightNavigationBars = light
            }
            val message by vm.message.collectAsStateWithLifecycle()
            GymTheme(light) {
                data?.let {
                    CompositionLocalProvider(LocalMotion provides it.options.animation) {
                        GymScreen(it, vm) { backupFile.launch(backupName()) }
                    }
                }
                    ?: androidx.compose.material3.Surface(
                        androidx.compose.ui.Modifier.fillMaxSize()
                    ) {
                        androidx.compose.foundation.layout.Box(
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            Heading(message ?: "GYM.OS wird geladen …")
                        }
                    }
                if (message != null) Notice(message.orEmpty()) { vm.message.value = null }
            }
        }
    }
}
