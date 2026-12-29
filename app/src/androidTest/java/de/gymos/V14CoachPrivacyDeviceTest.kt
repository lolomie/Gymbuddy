package de.gymos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class V14CoachPrivacyDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun v1AndV2CredentialNamespacesAreSeparate() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val nonce = UUID.randomUUID().toString()
        val idV1 = "qa-$nonce"
        val idV2 = "conversation-v2-qa-$nonce"
        val v1 = EncryptedCloudCoachBetaStorage(context, idV1)
        val v2 = EncryptedCloudCoachBetaStorage(context, idV2, CONVERSATION_V2)
        val fileV1 = File(context.noBackupFilesDir, "coach-cloud-beta-$idV1.v1")
        val fileV2 = File(context.noBackupFilesDir, "coach-cloud-beta-$idV2.v1")
        val aliasV1 = "gymos.coach.cloud.beta.aes.$idV1.v1"
        val aliasV2 = "gymos.coach.cloud.beta.aes.$idV2.v1"
        fun keyExists(alias: String) = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.containsAlias(alias)
        try {
            assertNull(v1.read()); assertNull(v2.read())
            val keyV1 = CloudCoachBetaCredential.create()
            val keyV2 = CloudCoachBetaCredential.create()
            assertTrue(keyV1 != keyV2)
            v1.save(CloudCoachBetaRecord(keyV1, CloudCoachBetaStatus.ENABLED))
            assertNull(v2.read())
            assertFalse(fileV2.exists())
            assertTrue(keyExists(aliasV1)); assertFalse(keyExists(aliasV2))
            v2.save(CloudCoachBetaRecord(keyV2, CloudCoachBetaStatus.VERIFICATION_REQUIRED))
            assertTrue(keyExists(aliasV2))
            val reloadedV1 = EncryptedCloudCoachBetaStorage(context, idV1)
            val reloadedV2 = EncryptedCloudCoachBetaStorage(context, idV2, CONVERSATION_V2)
            assertTrue(reloadedV1.read()?.token == keyV1)
            assertTrue(reloadedV2.read()?.token == keyV2)
            assertEquals(CloudCoachBetaStatus.ENABLED, reloadedV1.read()?.status)
            assertEquals(CloudCoachBetaStatus.VERIFICATION_REQUIRED, reloadedV2.read()?.status)
            val bytesV1 = fileV1.readBytes()
            val bytesV2 = fileV2.readBytes()
            for (bytes in listOf(bytesV1, bytesV2)) {
                val binary = bytes.toString(Charsets.ISO_8859_1)
                assertFalse(binary.contains(keyV1) || binary.contains(keyV2))
                assertFalse(binary.contains("coach-cloud-v1") || binary.contains(CONVERSATION_V2))
                assertFalse(binary.contains("VERIFICATION_REQUIRED"))
            }
            fileV2.writeBytes(bytesV1)
            assertNull(reloadedV2.read())
            fileV2.writeBytes(bytesV2)
            assertTrue(reloadedV2.read()?.token == keyV2)
            assertTrue(runCatching { EncryptedCloudCoachBetaStorage(context, idV1, CONVERSATION_V2) }.isFailure)
            assertTrue(runCatching { EncryptedCloudCoachBetaStorage(context, idV2) }.isFailure)
            v2.clear()
            assertNull(reloadedV2.read()); assertFalse(fileV2.exists()); assertFalse(keyExists(aliasV2))
            assertTrue(reloadedV1.read()?.token == keyV1); assertTrue(keyExists(aliasV1))
        } finally {
            try { v2.clear() } finally { v1.clear() }
        }
    }

    @Test fun closedConversationGateStillAllowsExplicitRevocation() {
        assertFalse(CONVERSATION_V2_AUTHORIZED)
        val enrollCalls = AtomicInteger()
        val verifyCalls = AtomicInteger()
        val askCalls = AtomicInteger()
        val revokeCalls = AtomicInteger()
        val syntheticToken = CloudCoachBetaCredential.create()
        val storage = object : CloudCoachBetaStorage {
            @Volatile var record: CloudCoachBetaRecord? = null
            override suspend fun read() = record
            override suspend fun save(record: CloudCoachBetaRecord) { this.record = record }
            override suspend fun clear() { record = null }
        }
        val gateway = object : CloudCoachBetaGateway {
            override val configured = true
            override suspend fun enroll(token: String, invite: String): Boolean { enrollCalls.incrementAndGet(); return false }
            override suspend fun verify(token: String): Boolean { verifyCalls.incrementAndGet(); return false }
            override suspend fun ask(token: String, payload: CloudCoachBetaRequest): String? { askCalls.incrementAndGet(); return null }
            override suspend fun askConversation(token: String, payload: ClaimedConversation): String? { askCalls.incrementAndGet(); return null }
            override suspend fun revoke(token: String): Boolean {
                check(token == syntheticToken)
                return revokeCalls.incrementAndGet() == 2
            }
        }
        val access = CloudCoachBeta(storage, gateway)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(false) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { CloudConversationSettings(access) }
                }
            }
        }
        compose.onNodeWithText("Cloud-Gespräch · Beta").assertExists()
        compose.onNodeWithText("DEAKTIVIERT").assertExists()
        compose.onNodeWithText("Dieser Zugang ist in diesem Build noch nicht freigegeben. Es werden keine KI-Fragen gesendet.").assertExists()
        compose.onNodeWithText("Einladung für Cloud-Gespräch v2").assertDoesNotExist()
        compose.onNodeWithText("Zugang freischalten").assertDoesNotExist()
        compose.onNodeWithText("Zugang widerrufen").assertDoesNotExist()
        assertEquals(0, revokeCalls.get())
        runBlocking {
            storage.save(CloudCoachBetaRecord(syntheticToken, CloudCoachBetaStatus.ENABLED))
            access.reload()
        }
        compose.onNodeWithText("Zugang widerrufen").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { revokeCalls.get() == 1 && !access.busy.value }
        assertEquals(CloudCoachBetaStatus.REVOCATION_PENDING, access.status.value)
        assertEquals(CloudCoachBetaStatus.REVOCATION_PENDING, storage.record?.status)
        compose.onNodeWithText("Lokal deaktiviert. Serverwiderruf steht noch aus.").assertExists()
        compose.onNodeWithText("DEAKTIVIERT").assertExists()
        val confirmed = checkNotNull(ConversationPreview("Wie trainiere ich regelmäßig?", "Mentor", null).confirm())
        assertNull(runBlocking { access.converse(confirmed) { true } })
        assertEquals(0, askCalls.get())
        compose.onNodeWithText("Zugang widerrufen").performScrollTo().assertIsEnabled().performClick()
        compose.waitUntil(10_000) { access.status.value == CloudCoachBetaStatus.OFF && !access.busy.value }
        assertNull(storage.record)
        compose.onNodeWithText("Zugang widerrufen").assertDoesNotExist()
        compose.onNodeWithText("Zugang freischalten").assertDoesNotExist()
        compose.onNodeWithText("Zugang widerrufen.").assertExists()
        assertEquals(2, revokeCalls.get())
        assertEquals(0, enrollCalls.get()); assertEquals(0, verifyCalls.get()); assertEquals(0, askCalls.get())
    }

    @Test fun standardOfflineBuildKeepsBaseAndLocksLite() {
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        assertFalse(DeviceCoachTiers.LITE_RELEASED)
        val baseSelections = AtomicInteger()
        val standardSelections = AtomicInteger()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val device = DeviceCoach.get(context)
        assertFalse(device.state.value.runtimeAvailable)
        assertFalse(device.state.value.enabled)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(false) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        DeviceCoachSettings { enabled ->
                            if (enabled) standardSelections.incrementAndGet() else baseSelections.incrementAndGet()
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Geräte-KI").assertExists()
        compose.onNodeWithText("Basis · ohne Modelldownload, Konto oder Internet. Der regelbasierte Offline-Coach bleibt immer verfügbar.").assertExists()
        compose.onNodeWithText("Lite · Experimentell · 143 MB · Deutsche Qualität und Gerätekompatibilität noch nicht bestätigt. Kein Download verfügbar.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Standard · Qwen3-0.6B").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("In diesem Build nicht enthalten. Der Offline-Coach funktioniert weiterhin.").assertExists()
        compose.onNodeWithText("Standard herunterladen").assertDoesNotExist()
        compose.onNodeWithText("Standard importieren").assertDoesNotExist()
        compose.onNodeWithText("Standard-KI verwenden").assertDoesNotExist()
        assertEquals(0, baseSelections.get()); assertEquals(0, standardSelections.get())
        compose.onNodeWithText("Basis-Coach verwenden").performScrollTo().assertIsEnabled().performClick()
        assertEquals(1, baseSelections.get()); assertEquals(0, standardSelections.get())
        assertFalse(device.state.value.enabled)
        assertFalse(device.state.value.busy)
    }
}
