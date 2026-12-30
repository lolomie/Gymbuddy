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
    @Inject lateinit var databaseProvider: Provider<GymDatabase>
    val database: GymDatabase get() = databaseProvider.get()

    override fun onCreate() {
        super.onCreate()
        // The optional native inference process must not open training data or schedule jobs.
        if (isLocalAiProcess(this)) return
        CoroutineScope(Dispatchers.IO).launch {
            val database = databaseProvider.get()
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
            .addMigrations(migration12, migration23, migration34, migration45, migration56)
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

internal enum class CoachSource { OFFLINE, DEVICE, CLOUD_BETA, CLOUD_OWNER }

/** Capture the revision at the user's question, not when a response happens to arrive. */
internal data class CoachChoice(val source: CoachSource, val revision: Long = 0)

internal fun CoachChoice.canSupplement(
    current: CoachChoice,
    paused: Boolean,
    deviceEnabled: Boolean,
    betaReady: Boolean,
    ownerReady: Boolean,
    resetting: Boolean,
): Boolean =
    this == current && !resetting && when (source) {
        CoachSource.OFFLINE -> false
        CoachSource.DEVICE -> deviceEnabled
        CoachSource.CLOUD_BETA -> !paused && !deviceEnabled && betaReady
        CoachSource.CLOUD_OWNER -> !paused && !deviceEnabled && ownerReady
    }

@HiltViewModel
class GymViewModel @Inject constructor(val store: Store) : ViewModel() {
    internal val crew by lazy { CrewClient(viewModelScope, vault = AndroidCrewSessionVault(store.context)) }
    internal val crewEntry = CrewEntryGate(BuildConfig.CREW_URL.isNotEmpty())
    internal val showCrew = crewEntry.selected
    val incoming = MutableStateFlow<String?>(null)
    val destination = MutableStateFlow("")
    val message = MutableStateFlow<String?>(null)
    val data =
        store.state
            .catch { message.value = "Datenbank konnte nicht geladen werden." }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    internal val appearanceAccentId = store.context.preferences.data
        .map { accentPalette(it[accentKey]).id }
        .catch { if (it is CancellationException) throw it; emit("lime") }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, "lime")

    internal fun selectAccent(id: String) {
        if (!canApplyAccent(id, BuildConfig.APPEARANCE_PREVIEW)) return
        runAction { context.preferences.edit { prefs ->
            if (id == "lime") prefs.remove(accentKey) else prefs[accentKey] = id
        } }
    }

    internal val cloudCoachBeta by lazy { CloudCoachBeta(store.context) }
    internal val cloudConversation by lazy {
        CloudCoachBeta(EncryptedCloudCoachBetaStorage(store.context, "conversation-v2", CONVERSATION_V2),
            CloudCoachBetaHttps(BuildConfig.COACH_URL, consentVersion = CONVERSATION_V2))
    }
    private val deviceCoach = DeviceCoach.get(store.context)
    internal val deviceCoachState = deviceCoach.state
    private val pauseNetworkCoach = MutableStateFlow(true)
    private val coachAccess = CoachOwnerAccess(store.context)
    val coachFingerprint = coachAccess.fingerprint
    val coachAccessBusy = MutableStateFlow(false)
    private val mutableCoachChoice = MutableStateFlow(
        CoachChoice(if (deviceCoach.state.value.enabled) CoachSource.DEVICE else CoachSource.OFFLINE)
    )
    internal val coachChoice = mutableCoachChoice.asStateFlow()
    @Volatile private var resettingCoach = false
    private var resetGeneration = 0L

    init {
        // Only reload local credentials. A fresh process always starts with the local
        // device or deterministic coach. Cloud authorization is remembered encrypted,
        // but the source is deliberately selected again; no background registration.
        if (onlineCoachConfigured) viewModelScope.launch {
            coachAccess.reload()
            cloudCoachBeta.reload()
        }
        // Local encrypted state only, including after a disabled/rollback build.
        viewModelScope.launch { cloudConversation.reload() }
        // A genuine worker failure disables native selection; no automatic retry or cloud switch.
        viewModelScope.launch {
            deviceCoach.state.collect { state ->
                if (!state.enabled && mutableCoachChoice.value.source == CoachSource.DEVICE) chooseSource(CoachSource.OFFLINE)
            }
        }
    }

    private fun chooseSource(source: CoachSource): CoachChoice {
        pauseNetworkCoach.value = source !in setOf(CoachSource.CLOUD_BETA, CoachSource.CLOUD_OWNER)
        val choice = CoachChoice(source, mutableCoachChoice.value.revision + 1)
        mutableCoachChoice.value = choice
        return choice
    }

    private suspend fun clearLegacyCloudSelections() {
        store.context.preferences.edit {
            it.remove(onlineCoachKey)
            it.remove(betaCoachSelectedKey)
            it.remove(booleanPreferencesKey("onlineCoach"))
        }
    }

    private fun clearLegacyCloudSelectionsAsync() {
        viewModelScope.launch {
            try {
                clearLegacyCloudSelections()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Source selection is session-local; old persisted flags are never read.
            }
        }
    }

    private fun canSupplement(choice: CoachChoice): Boolean =
        choice.canSupplement(
            mutableCoachChoice.value,
            pauseNetworkCoach.value,
            deviceCoach.state.value.enabled,
            onlineCoachConfigured && cloudCoachBeta.status.value == CloudCoachBetaStatus.ENABLED,
            onlineCoachConfigured && coachFingerprint.value != null,
            resettingCoach,
        )

    /** This gate is synchronous on the UI/ViewModel path, not a lagging combined preference flow. */
    private fun prepareCloudChoice(): Boolean {
        if (resettingCoach || !onlineCoachConfigured) return false
        if (deviceCoach.state.value.busy) {
            message.value = "Geräte-KI arbeitet noch. Beende die Aktion vor dem Cloud-Wechsel."
            return false
        }
        // Block and cancel any previous source before allowing an explicit cloud choice.
        chooseSource(CoachSource.OFFLINE)
        deviceCoach.setEnabled(false)
        if (deviceCoach.state.value.enabled) {
            message.value = "Geräte-KI konnte noch nicht deaktiviert werden."
            return false
        }
        return true
    }

    fun setCloudCoachSelected(enabled: Boolean) {
        if (!enabled) {
            if (mutableCoachChoice.value.source == CoachSource.CLOUD_BETA)
                chooseSource(CoachSource.OFFLINE)
            return
        }
        if (!onlineCoachConfigured || cloudCoachBeta.status.value != CloudCoachBetaStatus.ENABLED ||
            !prepareCloudChoice()) return
        chooseSource(CoachSource.CLOUD_BETA)
        clearLegacyCloudSelectionsAsync()
    }

    fun selectDeviceCoach(enabled: Boolean) {
        if (resettingCoach) return
        if (enabled && deviceCoach.state.value.busy) {
            message.value = "Geräte-KI arbeitet noch."
            return
        }
        // Switching to either local mode is an immediate, authoritative cloud opt-out.
        chooseSource(CoachSource.OFFLINE)
        deviceCoach.setEnabled(enabled)
        if (enabled && deviceCoach.state.value.enabled) chooseSource(CoachSource.DEVICE)
        clearLegacyCloudSelectionsAsync()
    }

    internal fun canSendConversation(choice: CoachChoice): Boolean =
        CONVERSATION_V2_AUTHORIZED && cloudConversation.configured && !resettingCoach &&
            mutableCoachChoice.value == choice && choice.source == CoachSource.OFFLINE &&
            !deviceCoach.state.value.enabled && cloudConversation.status.value == CloudCoachBetaStatus.ENABLED

    internal suspend fun sendConversation(choice: CoachChoice, confirmed: ConfirmedConversation): String? {
        if (!canSendConversation(choice)) return null
        return cloudConversation.converse(confirmed) { canSendConversation(choice) }
    }

    internal suspend fun resetAllCoachData() {
        // Disable first, even if a model import/generation or enrollment is in progress.
        resettingCoach = true
        resetGeneration++
        chooseSource(CoachSource.OFFLINE)
        deviceCoach.setEnabled(false)
        try {
            // Complete each independent deletion even if another local action failed.
            var pending = false
            try {
                clearLegacyCloudSelections()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = true
            }
            try {
                coachAccess.forget()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = true
            }
            try {
                if (!cloudCoachBeta.revoke()) pending = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = true
            }
            try {
                if (!cloudConversation.revoke()) pending = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = true
            }
            try {
                if (!deviceCoach.removeModel()) pending = true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                pending = true
            }
            if (pending) message.value =
                "Coach deaktiviert. Ausstehenden Cloud-Widerruf oder die lokale Modelllöschung bitte prüfen."
        } finally {
            chooseSource(CoachSource.OFFLINE)
            resettingCoach = false
        }
    }

    internal suspend fun explainCoach(choice: CoachChoice, answer: Answer, a: Analysis, question: Question): String? {
        if (!canSupplement(choice)) return null
        return try {
            val text = when (choice.source) {
                CoachSource.OFFLINE -> null
                CoachSource.DEVICE -> deviceCoach.explain(answer, a.data, question)
                CoachSource.CLOUD_BETA ->
                    cloudCoachBeta.explain(answer, a.data.options.persona) { canSupplement(choice) }
                CoachSource.CLOUD_OWNER -> {
                    val payload = answer.coachRequest(a.data) ?: return null
                    val token = coachAccess.token() ?: return null
                    // Keystore access suspended; recheck current choice just before HTTPS.
                    if (!canSupplement(choice)) return null
                    withTimeoutOrNull(5_000L) { CoachHttps(BuildConfig.COACH_URL, token).explain(payload) }
                }
            }
            text?.trim()?.takeIf { canSupplement(choice) && it.isNotBlank() && it.length <= 1_500 }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun makeCoachAccess() {
        if (!onlineCoachConfigured || coachAccessBusy.value || resettingCoach) return
        coachAccessBusy.value = true
        val generation = resetGeneration
        if (mutableCoachChoice.value.source == CoachSource.CLOUD_OWNER) chooseSource(CoachSource.OFFLINE)
        viewModelScope.launch {
            try {
                clearLegacyCloudSelections()
                if (resettingCoach || generation != resetGeneration) return@launch
                coachAccess.create()
                if (resettingCoach || generation != resetGeneration) coachAccess.forget()
                else message.value = "Persönlichen Freischaltcode kopieren und beim Besitzer des Endpunkts freigeben lassen."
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
        if (!enabled) {
            if (mutableCoachChoice.value.source == CoachSource.CLOUD_OWNER)
                chooseSource(CoachSource.OFFLINE)
            return
        }
        if (coachAccessBusy.value || !prepareCloudChoice()) return
        coachAccessBusy.value = true
        val attempt = mutableCoachChoice.value
        viewModelScope.launch {
            try {
                clearLegacyCloudSelections()
                val fingerprint = coachFingerprint.value
                val token = coachAccess.token()
                if (mutableCoachChoice.value != attempt || resettingCoach || deviceCoach.state.value.enabled)
                    return@launch
                val verified = token != null && CoachHttps(BuildConfig.COACH_URL, token).verifyOwner()
                if (mutableCoachChoice.value != attempt || resettingCoach || deviceCoach.state.value.enabled)
                    return@launch
                val ready = verified && fingerprint != null && fingerprint == coachFingerprint.value
                if (ready) chooseSource(CoachSource.CLOUD_OWNER)
                else message.value = "Persönlicher Testzugang noch nicht freigegeben oder nicht erreichbar. Lokal weiter."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (mutableCoachChoice.value == attempt)
                    message.value = "Persönlicher Testzugang nicht erreichbar. Lokal weiter."
            } finally {
                coachAccessBusy.value = false
            }
        }
    }

    internal suspend fun forgetCoachAccess() {
        clearLegacyCloudSelections()
        coachAccess.forget()
    }

    fun removeCoachAccess() {
        if (coachAccessBusy.value || resettingCoach) return
        if (mutableCoachChoice.value.source == CoachSource.CLOUD_OWNER) chooseSource(CoachSource.OFFLINE)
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
        // MainActivity is exported. A bare external action is not proof of a widget tap.
        // Consume it without constructing the authenticated CREW client until in-app consent.
        if (vm.crewEntry.requestFromIntent(action)) return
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
            val accentId by vm.appearanceAccentId.collectAsStateWithLifecycle()
            GymTheme(light, effectiveAccentId(accentId, BuildConfig.APPEARANCE_PREVIEW)) {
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
