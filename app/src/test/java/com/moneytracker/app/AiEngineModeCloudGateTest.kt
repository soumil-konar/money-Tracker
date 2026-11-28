package com.moneytracker.app

import com.moneytracker.app.data.local.AiEngineMode
import com.moneytracker.app.data.local.AiPreferences
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Guards the privacy promise of On-Device Only mode: a saved API key must never reach a
 * cloud call site while that mode is active.
 */
class AiEngineModeCloudGateTest {

    private val savedKey = "AIza-test-key"

    @Test
    fun `on device only mode blanks the api key`() {
        assertEquals("", AiEngineMode.ON_DEVICE_ONLY.cloudKeyOrBlank(savedKey))
    }

    @Test
    fun `auto and cloud modes keep the api key`() {
        assertEquals(savedKey, AiEngineMode.AUTO_PIXEL_FIRST.cloudKeyOrBlank(savedKey))
        assertEquals(savedKey, AiEngineMode.CLOUD_ONLY.cloudKeyOrBlank(savedKey))
    }

    @Test
    fun `no cloud key without consent in any mode`() {
        AiEngineMode.entries.forEach { mode ->
            assertEquals("", AiPreferences.resolveCloudApiKey(mode, savedKey, isConsentGiven = false))
        }
    }

    @Test
    fun `consent allows cloud key only outside on device mode`() {
        assertEquals(savedKey, AiPreferences.resolveCloudApiKey(AiEngineMode.AUTO_PIXEL_FIRST, savedKey, true))
        assertEquals(savedKey, AiPreferences.resolveCloudApiKey(AiEngineMode.CLOUD_ONLY, savedKey, true))
        assertEquals("", AiPreferences.resolveCloudApiKey(AiEngineMode.ON_DEVICE_ONLY, savedKey, true))
    }

    @Test
    fun `blank key stays blank in every mode`() {
        AiEngineMode.entries.forEach { mode ->
            assertEquals("", mode.cloudKeyOrBlank(""))
        }
    }
}
