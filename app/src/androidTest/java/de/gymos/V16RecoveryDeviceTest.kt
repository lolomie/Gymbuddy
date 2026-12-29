package de.gymos

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V16RecoveryDeviceTest {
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
            assertTrue(savedRevision > 1)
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
}
