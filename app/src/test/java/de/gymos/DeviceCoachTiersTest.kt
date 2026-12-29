package de.gymos

import org.junit.Assert.*
import org.junit.Test

class DeviceCoachTiersTest {
    @Test fun baselineNeverRequiresHardwareModelOrNetwork() {
        assertTrue(DeviceCoachTiers.support(DeviceCoachTier.RULES, false, false, true, 0))
        assertEquals(DeviceCoachTier.RULES, DeviceCoachTiers.activeTier(false, true, true))
        assertEquals(DeviceCoachTier.RULES, DeviceCoachTiers.activeTier(true, false, true))
        assertEquals(DeviceCoachTier.RULES, DeviceCoachTiers.activeTier(true, true, false))
        assertFalse(DeviceCoachTiers.canOfferDownload(DeviceCoachTier.RULES, true))
    }

    @Test fun liteMetadataIsPinnedButReleaseGateCannotBeOverriddenByDeviceState() {
        val lite = DeviceCoachTiers.lite
        assertEquals(142_819_328L, lite.bytes)
        assertEquals(64, lite.sha256.length)
        assertTrue(lite.pinnedUrl.contains(lite.revision))
        assertNotEquals(DeviceCoachTiers.standard.sha256, lite.sha256)
        assertNotEquals(DeviceCoachTiers.standard.storeName, lite.storeName)
        assertFalse(DeviceCoachTiers.LITE_RELEASED)
        assertFalse(DeviceCoachTiers.support(DeviceCoachTier.LITE, true, true, false, Long.MAX_VALUE))
        assertFalse(DeviceCoachTiers.canOfferDownload(DeviceCoachTier.LITE, true))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.LITE, true, true, true, false, Long.MAX_VALUE, false))
    }

    @Test fun standardRequiresSupportedMemoryVerifiedArtifactAndExplicitSelection() {
        val ram = DeviceCoachArtifact.MIN_TOTAL_RAM
        val available = DeviceCoachArtifact.MIN_AVAILABLE_RAM
        assertTrue(DeviceCoachTiers.support(DeviceCoachTier.STANDARD, true, true, false, ram))
        assertFalse(DeviceCoachTiers.support(DeviceCoachTier.STANDARD, false, true, false, ram))
        assertFalse(DeviceCoachTiers.support(DeviceCoachTier.STANDARD, true, false, false, ram))
        assertFalse(DeviceCoachTiers.support(DeviceCoachTier.STANDARD, true, true, true, ram))
        assertFalse(DeviceCoachTiers.support(DeviceCoachTier.STANDARD, true, true, false, ram-1))
        assertTrue(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, true, true, false, available, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, false, true, true, false, available, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, false, true, false, available, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, true, false, false, available, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, true, true, true, available, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, true, true, false, available-1, false))
        assertFalse(DeviceCoachTiers.canGenerate(DeviceCoachTier.STANDARD, true, true, true, false, available, true))
        assertEquals(DeviceCoachTier.STANDARD, DeviceCoachTiers.activeTier(true, true, true))
    }
}
