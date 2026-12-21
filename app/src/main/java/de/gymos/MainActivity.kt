package de.gymos

import android.app.Application
import android.content.Context
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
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
    @Inject lateinit var database: GymDatabase

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(Dispatchers.IO).launch {
            val data =
                try {
                    database.dao().read()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@launch
                }
            reminders(this@GymApp, data.notifications.enabled)
            scheduleRest(this@GymApp, data.live?.pause ?: 0)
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
            .addMigrations(migration12, migration23)
            .addCallback(
                object : androidx.room.RoomDatabase.Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.query("PRAGMA secure_delete=ON").use { it.moveToFirst() }
                    }
                }
            )
            .build()
}

@HiltViewModel
class GymViewModel @Inject constructor(val store: Store) : ViewModel() {
    val message = MutableStateFlow<String?>(null)
    val data =
        store.state
            .catch { message.value = "Datenbank konnte nicht geladen werden." }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun exportBackup(uri: android.net.Uri?) {
        viewModelScope.launch {
            message.value = try {
                val file = withContext(Dispatchers.IO) {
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
    private val vm: GymViewModel by viewModels()
    // Register before the UI loads so a recreated activity receives the picker result.
    private val backupFile = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { vm.exportBackup(it) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val data by vm.data.collectAsStateWithLifecycle()
            val light = data?.light == true
            SideEffect {
                val controller =
                    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = light
                controller.isAppearanceLightNavigationBars = light
            }
            val message by vm.message.collectAsStateWithLifecycle()
            GymTheme(data?.light == true) {
                data?.let { GymScreen(it, vm) { backupFile.launch(backupName()) } }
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
