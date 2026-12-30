package de.gymos

import org.junit.Assert.*
import org.junit.Test

class DeviceCoachRecoveryTest {
    @Test fun interruptedOrUpdatedGenerationRequiresExplicitRetry() {
        assertEquals(DeviceCoachStartup(false,DeviceCoachFailure.INTERRUPTED),deviceCoachStartup(true,true,false))
        assertFalse(deviceCoachStartup(false,true,false).enabled)
        assertEquals(DeviceCoachStartup(false,DeviceCoachFailure.SAFETY_UPDATE),deviceCoachStartup(true,false,true))
        assertEquals(DeviceCoachStartup(true,null),deviceCoachStartup(true,false,false))
        assertEquals(DeviceCoachStartup(false,null),deviceCoachStartup(false,false,true))
        assertTrue(DeviceCoachFailure.WORKER_DIED.requiresRetry)
        assertTrue(DeviceCoachFailure.TIMEOUT.requiresRetry)
        assertFalse(DeviceCoachFailure.CANCELLED.requiresRetry)
        assertFalse(DeviceCoachFailure.RESOURCES.requiresRetry)
        assertFalse(DeviceCoachFailure.REJECTED.requiresRetry)
        assertEquals(DeviceCoachFailure.RESOURCES,acceptedDeviceRequest(false,"resource",null).failure)
        assertEquals(DeviceCoachFailure.TOTAL_RAM,acceptedDeviceRequest(false,"total_ram",null).failure)
        assertEquals(DeviceCoachFailure.LOW_MEMORY,acceptedDeviceRequest(false,"low_memory",null).failure)
        val blocked=acceptedDeviceRequest(false,"thermal_severe","partial synthetic text")
        assertNull(blocked.answer)
        assertEquals(DeviceCoachFailure.THERMAL_SEVERE,blocked.failure)
        assertFalse(blocked.failure!!.requiresRetry)
        assertEquals(DeviceCoachFailure.REJECTED,acceptedDeviceRequest(false,"rejected",null).failure)
    }
    @Test fun transportFailuresDifferFromValidButFilteredOutput() {
        assertEquals(DeviceCoachFailure.WORKER_ERROR,acceptedDeviceRequest(false,"runtime",null).failure)
        assertEquals(DeviceCoachFailure.PROTOCOL,acceptedDeviceRequest(true,"answer",null).failure)
        assertEquals(DeviceCoachFailure.PROTOCOL,acceptedDeviceRequest(true,"answer"," ").failure)
        assertEquals(DeviceCoachFailure.PROTOCOL,acceptedDeviceRequest(true,"answer","a".repeat(701)).failure)
        val valid=acceptedDeviceRequest(true,"answer","Bleib geduldig.")
        assertNull(valid.failure); assertEquals("Bleib geduldig.",valid.answer)
        val filtered=acceptedDeviceRequest(true,"answer","10 Wiederholungen")
        assertNull(filtered.failure);assertNull(acceptedDeviceCoachExplanation(filtered.answer))
    }
    @Test fun diagnosticsAreBoundedAndNeverIncludeArbitraryText() {
        val fixed="GENERATE|OUTPUT_LIMIT|LT1S|LT5S|LT15S|LT30S|1|1"
        val parsed=checkNotNull(DeviceWorkerDiagnostic.parse(fixed))
        assertEquals(fixed,parsed.encode())
        assertTrue(parsed.display().contains("OUTPUT_LIMIT"))
        assertTrue(parsed.display().contains("Denkkanal: ja"))
        for(bad in listOf(null,"",fixed+"|private",fixed.replace("GENERATE","private"),fixed.replace("LT1S","999999"),fixed.replace("OUTPUT_LIMIT","raw error"),fixed.replace("|1|1","|1|true"),"x".repeat(129))) {
            assertNull(DeviceWorkerDiagnostic.parse(bad))
        }
        val fallback=acceptedDeviceRequest(false,"rejected",null).copy(workerDiagnostic=parsed)
        assertEquals(DeviceCoachFailure.REJECTED,fallback.failure)
        assertFalse(fallback.failure!!.requiresRetry)
        assertNull(fallback.answer)
    }
}
