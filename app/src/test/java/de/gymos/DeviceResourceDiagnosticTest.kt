package de.gymos

import org.junit.Assert.*
import org.junit.Test

class DeviceResourceDiagnosticTest {
    private val ready = ResourceSnapshot(true, true, false,
        DeviceCoachArtifact.MIN_TOTAL_RAM, DeviceCoachArtifact.MIN_AVAILABLE_RAM,
        256L * 1024L * 1024L, false, 2, true)

    @Test fun exactBoundariesPreserveConservativeGates() {
        assertNull(standardBlock(ready, true, true))
        assertEquals(DeviceCoachFailure.TOTAL_RAM, standardBlock(ready.copy(totalBytes = DeviceCoachArtifact.MIN_TOTAL_RAM - 1), true, true))
        assertEquals(DeviceCoachFailure.AVAILABLE_RAM, standardBlock(ready.copy(availableBytes = DeviceCoachArtifact.MIN_AVAILABLE_RAM - 1), true, true))
        assertEquals(DeviceCoachFailure.LOW_MEMORY, standardBlock(ready.copy(lowMemory = true, availableBytes = 8L * 1024 * 1024 * 1024), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(availableBytes = 8L * 1024 * 1024 * 1024), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(thresholdBytes = null), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(thresholdBytes = 0), true, true))
        assertEquals(DeviceCoachFailure.LOW_MEMORY, standardBlock(ready.copy(thresholdBytes = ready.availableBytes), true, true))
        assertEquals(DeviceCoachFailure.THERMAL_SEVERE, standardBlock(ready.copy(thermalStatus = 3), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(thermalStatus = null), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(thermalStatus = 99), true, true))
        assertNull(standardBlock(ready.copy(thermalStatus = null, thermalApiAvailable = false), true, true))
        assertEquals(DeviceCoachFailure.RESOURCE_UNKNOWN, standardBlock(ready.copy(availableBytes = null), true, true))
        assertEquals(DeviceCoachFailure.LOW_RAM_DEVICE, standardBlock(ready.copy(lowRamDevice = true), true, true))
        assertEquals(DeviceCoachFailure.UNSUPPORTED_ARCH, standardBlock(ready.copy(arm64 = false), true, true))
        assertEquals(DeviceCoachFailure.RUNTIME_UNAVAILABLE, standardBlock(ready.copy(runtime = false), true, true))
        assertEquals(DeviceCoachFailure.MODEL_UNAVAILABLE, standardBlock(ready, false, true))
        assertEquals(DeviceCoachFailure.CANCELLED, standardBlock(ready, true, false))
    }

    @Test fun technicalDisclosureIsBoundedAndUsesExplicitUnits() {
        val text = ready.technicalText()
        assertTrue(text.contains("3072 MiB"))
        assertTrue(text.contains("5120 MiB"))
        assertTrue(text.contains("moderat"))
        assertTrue(ready.copy(thermalStatus = null).technicalText().contains("unbekannt"))
        assertTrue(ready.copy(thermalStatus = null, thermalApiAvailable = false).technicalText().contains("nicht verfügbar"))
    }

    @Test fun resourceBlockBeforeOrDuringVerificationKeepsBoundedDiagnostic() {
        assertEquals("START", DeviceWorkerDiagnostic.parse("START|NONE|UNKNOWN|UNKNOWN|UNKNOWN|LT1S|0|0")?.phase)
        assertEquals("VERIFY", DeviceWorkerDiagnostic.parse("VERIFY|NONE|LT15S|UNKNOWN|UNKNOWN|LT15S|0|0")?.phase)
        assertEquals(DeviceCoachFailure.AVAILABLE_RAM, acceptedDeviceRequest(false, "available_ram", null).failure)
    }

    @Test fun workerErrorCodesRemainFiniteAndRecoverable() {
        val expected = mapOf(
            "low_ram_device" to DeviceCoachFailure.LOW_RAM_DEVICE,
            "total_ram" to DeviceCoachFailure.TOTAL_RAM,
            "low_memory" to DeviceCoachFailure.LOW_MEMORY,
            "available_ram" to DeviceCoachFailure.AVAILABLE_RAM,
            "thermal_severe" to DeviceCoachFailure.THERMAL_SEVERE,
            "resource_unknown" to DeviceCoachFailure.RESOURCE_UNKNOWN,
            "cache_unavailable" to DeviceCoachFailure.CACHE_UNAVAILABLE,
        )
        expected.forEach { (code, failure) ->
            val result = acceptedDeviceRequest(false, code, null)
            assertEquals(failure, result.failure)
            assertNull(result.answer)
            assertFalse(failure.requiresRetry)
        }
        assertEquals(DeviceCoachFailure.PROTOCOL, acceptedDeviceRequest(false, "not_valid", null).failure)
    }
}
