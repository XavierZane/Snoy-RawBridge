package com.rawbridge.app

import com.rawbridge.backend.config.ReceiverSettings
import com.rawbridge.backend.platform.UsbConnectionSnapshot
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraStartupTest {
    private val defaults = ReceiverSettings()
    private val ready = UsbConnectionSnapshot(
        isConnected = true, usbModeLabel = "MTP", hasPermission = true, isBrowsable = true, protocolReady = true,
    )

    @Test fun firstLaunchCanBrowseWithoutSavingSettings() {
        assertTrue(defaults.canBrowse(ready))
    }

    @Test fun unavailableOrWrongModeCameraDoesNotStart() {
        assertFalse(defaults.canBrowse(ready.copy(hasPermission = false)))
        assertFalse(defaults.canBrowse(ready.copy(protocolReady = false)))
        assertFalse(defaults.canBrowse(ready.copy(usbModeLabel = "Unknown")))
        assertFalse(defaults.canBrowse(ready.copy(isConnected = false)))
        assertFalse(defaults.copy(saveRoot = "").canBrowse(ready))
    }

    @Test fun connectionCheckRequiresAnEstablishedMtpSession() {
        assertTrue(buildConnectionResult(ready).success)
        for (invalid in listOf(ready.copy(usbModeLabel = "Unknown"), ready.copy(protocolReady = false))) {
            assertFalse(invalid.isReadyToBrowse)
            val result = buildConnectionResult(invalid)
            assertFalse(result.success)
            assertTrue(result.message.contains("MTP"))
        }
    }
}
