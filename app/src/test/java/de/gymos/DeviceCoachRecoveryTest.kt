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
}
