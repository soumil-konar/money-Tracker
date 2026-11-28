package com.moneytracker.app

import com.moneytracker.app.ui.maskSecret
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SecretMaskTest {

    @Test
    fun `blank secret gives empty hint`() {
        assertEquals("", maskSecret(""))
        assertEquals("", maskSecret("   "))
    }

    @Test
    fun `long secret keeps only last four characters`() {
        val key = "AIzaSyD-1234567890abcdWXYZ"
        val hint = maskSecret(key)
        assertEquals("••••WXYZ", hint)
        assertFalse(hint.contains("AIza"))
    }

    @Test
    fun `short secret is fully masked`() {
        assertEquals("••••", maskSecret("abc12345"))
    }
}
