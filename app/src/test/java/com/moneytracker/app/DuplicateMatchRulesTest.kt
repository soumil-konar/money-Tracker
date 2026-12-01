package com.moneytracker.app

import com.moneytracker.app.domain.usecase.DuplicateMatchRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuplicateMatchRulesTest {

    @Test
    fun `same bank under different DLT prefixes is not a same-day match`() {
        assertFalse(DuplicateMatchRules.isSameDayFallbackMatch("Tea Stall", "AD-HDFCBK", "Tea Stall", "JM-HDFCBK-S"))
    }

    @Test
    fun `identical sender with same merchant is not a same-day match`() {
        assertFalse(DuplicateMatchRules.isSameDayFallbackMatch("Tea Stall", "AD-HDFCBK", "Tea Stall", "AD-HDFCBK"))
    }

    @Test
    fun `cross-channel copy with compatible merchant is a same-day match`() {
        assertTrue(DuplicateMatchRules.isSameDayFallbackMatch("SWIGGY", "AD-HDFCBK", "Swiggy Bangalore", "Google Pay"))
        assertTrue(DuplicateMatchRules.isSameDayFallbackMatch("SWIGGY", "AD-HDFCBK", "Swiggy Bangalore", "HDFC Bank InstaAlerts"))
    }

    @Test
    fun `different merchants are never a same-day match`() {
        assertFalse(DuplicateMatchRules.isSameDayFallbackMatch("Zomato", "AD-HDFCBK", "Swiggy", "Google Pay"))
    }

    @Test
    fun `sender key strips DLT prefix and suffix`() {
        assertEquals("SBIUPI", DuplicateMatchRules.senderKey("vm-sbiupi-s"))
        assertEquals("GOOGLE PAY", DuplicateMatchRules.senderKey("Google Pay"))
    }

    @Test
    fun `guessed incoming account does not replace existing account`() {
        assertEquals(1L, DuplicateMatchRules.mergedAccountId(1L, 2L, incomingAccountIsExplicit = false))
    }

    @Test
    fun `explicit incoming account replaces existing account`() {
        assertEquals(2L, DuplicateMatchRules.mergedAccountId(1L, 2L, incomingAccountIsExplicit = true))
    }

    @Test
    fun `missing account on either side falls back to the other`() {
        assertEquals(2L, DuplicateMatchRules.mergedAccountId(null, 2L, incomingAccountIsExplicit = false))
        assertEquals(1L, DuplicateMatchRules.mergedAccountId(1L, null, incomingAccountIsExplicit = true))
        assertEquals(1L, DuplicateMatchRules.mergedAccountId(1L, 1L, incomingAccountIsExplicit = false))
    }

    @Test
    fun `sweep keeps both copies when both are transfer legs`() {
        assertEquals(DuplicateMatchRules.SweepDelete.NONE, DuplicateMatchRules.sweepDelete(existingLinked = true, incomingLinked = true))
    }

    @Test
    fun `sweep deletes the unlinked copy when only the incoming one is linked`() {
        assertEquals(DuplicateMatchRules.SweepDelete.EXISTING, DuplicateMatchRules.sweepDelete(existingLinked = false, incomingLinked = true))
    }

    @Test
    fun `sweep deletes the incoming copy otherwise`() {
        assertEquals(DuplicateMatchRules.SweepDelete.INCOMING, DuplicateMatchRules.sweepDelete(existingLinked = true, incomingLinked = false))
        assertEquals(DuplicateMatchRules.SweepDelete.INCOMING, DuplicateMatchRules.sweepDelete(existingLinked = false, incomingLinked = false))
    }
}
