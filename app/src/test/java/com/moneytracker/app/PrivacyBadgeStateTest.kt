package com.moneytracker.app

import com.moneytracker.app.data.local.AiEngineMode
import com.moneytracker.app.ui.components.isCloudAiActive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyBadgeStateTest {

    @Test
    fun `badge shows cloud only when every condition holds`() {
        assertTrue(isCloudAiActive(AiEngineMode.AUTO_PIXEL_FIRST, isAiEnabled = true, hasKey = true, hasConsent = true))
        assertTrue(isCloudAiActive(AiEngineMode.CLOUD_ONLY, isAiEnabled = true, hasKey = true, hasConsent = true))
    }

    @Test
    fun `badge shows on-device when any condition is missing`() {
        assertFalse(isCloudAiActive(AiEngineMode.ON_DEVICE_ONLY, true, true, true))
        assertFalse(isCloudAiActive(AiEngineMode.AUTO_PIXEL_FIRST, false, true, true))
        assertFalse(isCloudAiActive(AiEngineMode.AUTO_PIXEL_FIRST, true, false, true))
        assertFalse(isCloudAiActive(AiEngineMode.CLOUD_ONLY, true, true, false))
    }
}
