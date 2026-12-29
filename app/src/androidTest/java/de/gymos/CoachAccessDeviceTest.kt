package de.gymos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoachAccessDeviceTest {
    @Test
    fun perInstallCredentialIsEncryptedPersistentAndRevocableLocally() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "test-" + UUID.randomUUID().toString()
        val access = CoachOwnerAccess(context, id)
        try {
            access.reload()
            assertNull(access.fingerprint.value)
            val fingerprint = access.create()
            val token = checkNotNull(access.token())
            assertEquals(fingerprint, OwnerCoachCredential.fingerprint(token))
            val ciphertext = File(context.noBackupFilesDir, "coach-owner-access-$id.v1").readBytes()
            assertFalse(ciphertext.toString(Charsets.ISO_8859_1).contains(token))
            assertEquals(fingerprint, access.create())
            val reloaded = CoachOwnerAccess(context, id)
            reloaded.reload()
            assertEquals(fingerprint, reloaded.fingerprint.value)
            assertEquals(token, reloaded.token())
            access.forget()
            assertNull(reloaded.token())
            assertNotEquals(fingerprint, access.create())
        } finally {
            access.forget()
        }
    }
}
