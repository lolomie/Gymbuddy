package de.gymos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudCoachBetaDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun credentialAndConsentAreEncryptedInNoBackupAndRevocationPersists() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "test-" + UUID.randomUUID().toString()
        val storage = EncryptedCloudCoachBetaStorage(context, id)
        try {
            assertNull(storage.read())
            val key = CloudCoachBetaCredential.create()
            storage.save(CloudCoachBetaRecord(key, CloudCoachBetaStatus.VERIFICATION_REQUIRED))
            val ciphertext = File(context.noBackupFilesDir, "coach-cloud-beta-$id.v1")
            val binary = ciphertext.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse(binary.contains(key))
            assertFalse(binary.contains("coach-cloud-v1"))
            assertFalse(binary.contains("VERIFICATION_REQUIRED"))
            val reloaded = EncryptedCloudCoachBetaStorage(context, id)
            val record = checkNotNull(reloaded.read())
            assertEquals(key, record.token)
            assertEquals(CloudCoachBetaStatus.VERIFICATION_REQUIRED, record.status)
            storage.save(CloudCoachBetaRecord(key, CloudCoachBetaStatus.REVOCATION_PENDING))
            assertEquals(CloudCoachBetaStatus.REVOCATION_PENDING, reloaded.read()?.status)
            storage.clear()
            assertFalse(ciphertext.exists())
            assertNull(reloaded.read())
        } finally {
            storage.clear()
        }
    }

    private fun checkAccessibleOptIn(light: Boolean) {
        val calls = AtomicInteger()
        val selections = AtomicInteger()
        val gateway = object : CloudCoachBetaGateway {
            override val configured = true
            override suspend fun enroll(token: String, invite: String): Boolean {
                calls.incrementAndGet()
                return true
            }
            override suspend fun verify(token: String) = false
            override suspend fun ask(token: String, payload: CloudCoachBetaRequest): String? = null
            override suspend fun revoke(token: String) = true
        }
        val storage = object : CloudCoachBetaStorage {
            private var record: CloudCoachBetaRecord? = null
            override suspend fun read() = record
            override suspend fun save(record: CloudCoachBetaRecord) { this.record = record }
            override suspend fun clear() { record = null }
        }
        val oneUse = "gym_invite_" + Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32))
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                GymTheme(light = light) {
                    val beta = remember { CloudCoachBeta(storage, gateway) }
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        CloudCoachBetaSettings(beta, selected = false, onSelectedChange = { selections.incrementAndGet() })
                    }
                }
            }
        }
        compose.onNodeWithText("Cloud-KI · Beta").assertExists()
        compose.onNodeWithText("Cloud-Zugang freischalten").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Einmaliger Einladungscode").performScrollTo().performTextInput(oneUse)
        compose.onNodeWithText("Cloud-Zugang freischalten").performScrollTo().assertIsNotEnabled()
        assertEquals(0, calls.get())
        compose.onNodeWithText("Ich erlaube die Cloud-KI.").performScrollTo().performClick()
        compose.onNodeWithText("Cloud-Zugang freischalten").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(5_000) { calls.get() == 1 }
        compose.onNodeWithText("Cloud-KI widerrufen").performScrollTo().assertExists()
        assertEquals(0, selections.get()) // Enrollment grants access, never chooses a source.
        compose.onNodeWithText("Cloud-KI verwenden").performScrollTo().performClick()
        assertEquals(1, selections.get())
    }

    @Test fun highFontOptInInDarkTheme() = checkAccessibleOptIn(light = false)

    @Test fun highFontOptInInLightTheme() = checkAccessibleOptIn(light = true)
}
