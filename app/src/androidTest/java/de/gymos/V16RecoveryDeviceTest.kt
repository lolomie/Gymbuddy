package de.gymos

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.*
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V16RecoveryDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun v23EnabledInstalledPreferencePausesWithoutDeletingLocalFiles() {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "qa-device-v23-recovery-" + UUID.randomUUID().toString()
        val prefs = base.getSharedPreferences(id, Context.MODE_PRIVATE)
        val directory = File(base.noBackupFilesDir,id)
        val isolated = object : ContextWrapper(base) {
            override fun getSharedPreferences(name:String?,mode:Int) = prefs
            override fun getNoBackupFilesDir():File = directory
        }
        val ctor = DeviceCoach::class.java.getDeclaredConstructor(Context::class.java).apply{isAccessible=true}
        val model = File(File(directory,DeviceCoachArtifact.DIRECTORY),DeviceCoachArtifact.STORE_NAME)
        val training = File(directory,"synthetic-training-marker.txt")
        fun assertRetained() {
            assertTrue(model.isFile);assertEquals(DeviceCoachArtifact.BYTES,model.length())
            java.io.RandomAccessFile(model,"r").use{ f ->
                assertEquals(0x47,f.readUnsignedByte())
                f.seek(DeviceCoachArtifact.BYTES-1);assertEquals(0x25,f.readUnsignedByte())
            }
            assertEquals("synthetic local training marker",training.readText())
            assertEquals(DeviceCoachArtifact.SHA256,prefs.getString("verified",null))
        }
        try {
            assertTrue(model.parentFile!!.mkdirs())
            // Sparse synthetic fixture: no model weights, no hashing/inference, no download.
            java.io.RandomAccessFile(model,"rw").use{f->f.setLength(DeviceCoachArtifact.BYTES);f.write(0x47);f.seek(DeviceCoachArtifact.BYTES-1);f.write(0x25)}
            training.writeText("synthetic local training marker")
            assertTrue(prefs.edit().putBoolean("enabled",true).putBoolean("generationPending",false)
                .putInt("recoveryRevision",2).putString("verified",DeviceCoachArtifact.SHA256).commit())
            val paused=ctor.newInstance(isolated)
            assertFalse(paused.state.value.runtimeAvailable);assertTrue(paused.state.value.installed)
            assertFalse(paused.state.value.enabled);assertFalse(paused.state.value.busy)
            assertEquals(DeviceCoachFailure.SAFETY_UPDATE.message,paused.state.value.message)
            assertEquals(3,prefs.getInt("recoveryRevision",0));assertFalse(prefs.getBoolean("enabled",true))
            assertFalse(prefs.getBoolean("generationPending",true));assertEquals(DeviceCoachFailure.SAFETY_UPDATE.name,prefs.getString("lastFailure",null))
            assertRetained()
            val second=ctor.newInstance(isolated)
            assertTrue(second.state.value.installed);assertFalse(second.state.value.enabled);assertFalse(second.state.value.runtimeAvailable)
            val snapshot=Snapshot();val q=Question("Was ist RIR?");val answer=LocalCoach.ask(Analysis(snapshot),q)
            assertEquals("Trainingswissen",answer.kind);assertTrue(answer.fitnessSourceIds.isNotEmpty())
            assertNotNull(answer.deviceCoachPrompt(snapshot,q))
            assertNull(runBlocking{second.explain(answer,snapshot,q)})
            assertEquals(answer,LocalCoach.ask(Analysis(snapshot),q));assertFalse(second.state.value.busy)
            assertRetained()
        } finally {
            prefs.edit().clear().commit();base.deleteSharedPreferences(id);directory.deleteRecursively()
        }
    }

    @Test fun interruptedStartupClearsPendingAndRequiresReselection() {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "qa-device-recovery-" + UUID.randomUUID().toString()
        val prefs = base.getSharedPreferences(id, Context.MODE_PRIVATE)
        val directory = File(base.noBackupFilesDir, id)
        val isolated = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
            override fun getNoBackupFilesDir(): File = directory
        }
        val ctor = DeviceCoach::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        fun fresh() = ctor.newInstance(isolated)
        try {
            assertTrue(prefs.edit().putBoolean("enabled", true).putBoolean("generationPending", true)
                .putInt("recoveryRevision", 1).putString("verified", "qa-metadata-only").commit())
            val recovered = fresh()
            assertFalse(recovered.state.value.enabled); assertFalse(recovered.state.value.busy)
            assertEquals(DeviceCoachFailure.INTERRUPTED.message, recovered.state.value.message)
            assertFalse(prefs.getBoolean("enabled", true)); assertFalse(prefs.getBoolean("generationPending", true))
            assertEquals(DeviceCoachFailure.INTERRUPTED.name, prefs.getString("lastFailure", null))
            assertEquals("qa-metadata-only", prefs.getString("verified", null))
            assertFalse(directory.exists())
            val savedRevision = prefs.getInt("recoveryRevision", 0)
            assertEquals(3,savedRevision)
            val second = fresh()
            assertFalse(second.state.value.enabled); assertFalse(second.state.value.busy)
            assertEquals(DeviceCoachFailure.INTERRUPTED.name, prefs.getString("lastFailure", null))
            assertTrue(prefs.edit().putBoolean("enabled", true).putBoolean("generationPending", false).putInt("recoveryRevision", savedRevision-1).commit())
            val upgraded = fresh()
            assertFalse(upgraded.state.value.enabled)
            assertEquals(DeviceCoachFailure.SAFETY_UPDATE.message, upgraded.state.value.message)
            assertFalse(prefs.getBoolean("enabled", true))
        } finally {
            prefs.edit().clear().commit()
            base.deleteSharedPreferences(id)
            directory.deleteRecursively()
        }
    }

    @Test fun offlineQuestionsRemainUsableAfterRejectedNativeSelection() {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
        val holder = ViewModelStore()
        try {
            lateinit var vm: GymViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val factory = object : ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(modelClass: Class<T>): T = GymViewModel(Store(db, context)) as T
                }
                vm = ViewModelProvider(holder, factory)[GymViewModel::class.java]
                vm.selectDeviceCoach(true)
            }
            assertEquals(CoachSource.OFFLINE, vm.coachChoice.value.source)
            assertFalse(vm.deviceCoachState.value.enabled)
            val stats = Analysis(Snapshot())
            val greeting = Question("hey")
            val local = LocalCoach.ask(stats, greeting)
            assertNull(local.deviceCoachPrompt(stats.data, greeting))
            val grounded = Question("Was ist RIR?")
            assertNotNull(LocalCoach.ask(stats, grounded).deviceCoachPrompt(stats.data, grounded))
            val staleNative = CoachChoice(CoachSource.DEVICE, vm.coachChoice.value.revision)
            assertNull(runBlocking { vm.explainCoach(staleNative, local, stats, greeting) })
            val failure = acceptedDeviceRequest(true, "answer", "")
            assertEquals(DeviceCoachFailure.PROTOCOL, failure.failure)
            compose.setContent { GymTheme(false) { Ask(stats, vm, {}) {} } }
            fun send(question: String, answer: String) {
                compose.onNodeWithText("Deine Frage").performTextInput(question)
                compose.onNodeWithContentDescription("Frage senden").performClick()
                compose.waitUntil(10_000) { compose.onAllNodesWithText(answer).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText(answer).assertExists()
                compose.onNodeWithText("Geräte-KI wird geprüft und vorbereitet …").assertDoesNotExist()
                compose.onNodeWithText("Cloud-Frage vorbereiten").assertDoesNotExist()
            }
            send("hey", "Hey! Was möchtest du über dein Training wissen?")
            send("Was ist RIR?", "RIR schätzt, wie viele technisch saubere Wiederholungen am Satzende noch möglich wären. Die Einschätzung ist subjektiv und wird mit Übung verlässlicher.")
            compose.onNodeWithText("Quellen ansehen · 1").assertExists()
            send("Mein Knie schmerzt.", "Erzwinge bei Beschwerden kein Training. Lass erhebliche oder anhaltende Beschwerden medizinisch abklären. Ich gebe keine Diagnosen oder Diätvorgaben.")
            assertEquals(CoachSource.OFFLINE, vm.coachChoice.value.source)
            assertFalse(vm.deviceCoachState.value.busy)
        } finally {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { holder.clear() }
            db.close()
        }
    }

    @Test fun fakeBinderFailureReturnsTypedResultAndUnbinds() = runBlocking {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "qa-device-ipc-" + UUID.randomUUID().toString()
        val prefs = base.getSharedPreferences(id, Context.MODE_PRIVATE)
        val directory = File(base.noBackupFilesDir, id)
        val mode = AtomicInteger(0)
        val binds = AtomicInteger()
        val unbinds = AtomicInteger()
        val isolated = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
            override fun getNoBackupFilesDir(): File = directory
            override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
                binds.incrementAndGet()
                val behavior = mode.get()
                if (behavior == 0) return false
                val name = ComponentName(base.packageName, "qa.synthetic.worker")
                val handler = Handler(Looper.getMainLooper())
                val worker = Messenger(Handler(Looper.getMainLooper()) { message ->
                    if (message.what != 100) false else {
                        if (behavior == 1) conn.onServiceDisconnected(name)
                        else message.replyTo.send(Message.obtain(null, 102).apply {
                            data = Bundle().apply {
                                if (behavior == 2) { putBoolean("ok", true); putString("status", "answer"); putString("answer", "") }
                                else {
                                    putBoolean("ok", false); putString("status", "rejected")
                                    putString("workerPhase", if (behavior == 3) "GENERATE" else "private fixture")
                                    putString("workerDetail", "OUTPUT_LIMIT")
                                    putString("verifyTime", "LT1S"); putString("initTime", "LT5S")
                                    putString("firstTextTime", "LT15S"); putString("totalTime", "LT30S")
                                    putBoolean("sawText", true); putBoolean("sawThought", false)
                                }
                            }
                        })
                        true
                    }
                })
                handler.post { conn.onServiceConnected(name, worker.binder) }
                return true
            }
            override fun unbindService(conn: ServiceConnection) { unbinds.incrementAndGet() }
        }
        val ctor = DeviceCoach::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        val method = DeviceCoach::class.java.getDeclaredMethod("request", String::class.java, Continuation::class.java).apply { isAccessible = true }
        try {
            val device = ctor.newInstance(isolated)
            suspend fun ipc(): DeviceRequestResult = withTimeout(5_000) {
                suspendCoroutineUninterceptedOrReturn<DeviceRequestResult> { continuation ->
                    method.invoke(device, "QA synthetic transport only", continuation)
                }
            }
            assertEquals(DeviceCoachFailure.BIND_FAILED, ipc().failure)
            assertEquals(0, unbinds.get())
            mode.set(1)
            assertEquals(DeviceCoachFailure.WORKER_DIED, ipc().failure)
            assertEquals(1, unbinds.get())
            mode.set(2)
            assertEquals(DeviceCoachFailure.PROTOCOL, ipc().failure)
            assertEquals(2, unbinds.get()); assertEquals(3, binds.get())
            mode.set(3)
            val capped=ipc(); assertEquals(DeviceCoachFailure.REJECTED,capped.failure)
            assertEquals("OUTPUT_LIMIT",capped.workerDiagnostic?.detail)
            assertNull(capped.answer)
            mode.set(4)
            val malformed=ipc(); assertEquals(DeviceCoachFailure.REJECTED,malformed.failure)
            assertNull(malformed.workerDiagnostic)
            assertEquals(4, unbinds.get()); assertEquals(5, binds.get())
            assertFalse(device.state.value.enabled); assertFalse(device.state.value.busy)
        } finally {
            prefs.edit().clear().commit(); base.deleteSharedPreferences(id); directory.deleteRecursively()
        }
    }

    @Test fun nutritionRoutingUsesAndroidCompatibleUnicodePatterns() {
        assertEquals(NutritionRoute.NOT_NUTRITION, NutritionKnowledge.route("hey"))
        assertEquals(NutritionRoute.NOT_NUTRITION, NutritionKnowledge.route("Wie kann ich meine Leistung messen?"))
        assertEquals(NutritionRoute.GENERAL_EDUCATION, NutritionKnowledge.route("Welche eiweißreichen Lebensmittel sind gut?"))
        assertEquals(NutritionRoute.GENERAL_EDUCATION, NutritionKnowledge.route("Welche Ernährung ist sinnvoll?"))
        assertEquals(NutritionRoute.OUTSIDE_SCOPE, NutritionKnowledge.route("Welche Lebensmittel bei Unverträglichkeit?"))
        assertEquals(NutritionRoute.OUTSIDE_SCOPE, NutritionKnowledge.route("Was soll ich essen? ١٢"))
        assertEquals(NutritionRoute.OUTSIDE_SCOPE, NutritionKnowledge.route("Ich heiße Änne, was soll ich essen?"))
        assertTrue(NutritionKnowledge.answer("Welche Eiweißquellen gibt es?")?.sourceIds?.isNotEmpty() == true)
    }
}
