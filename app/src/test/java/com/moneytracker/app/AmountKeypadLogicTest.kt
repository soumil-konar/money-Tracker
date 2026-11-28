package com.moneytracker.app

import com.moneytracker.app.ui.components.AmountKey
import com.moneytracker.app.ui.components.applyAmountKey
import com.moneytracker.app.ui.components.formatAmountForDisplay
import org.junit.Assert.assertEquals
import org.junit.Test

class AmountKeypadLogicTest {

    private fun type(vararg keys: AmountKey): String = keys.fold("") { acc, key -> applyAmountKey(acc, key) }
    private fun d(n: Int) = AmountKey.Digit(n)

    @Test
    fun `digits append and leading zero is replaced`() {
        assertEquals("450", type(d(4), d(5), d(0)))
        assertEquals("7", type(d(0), d(7)))
    }

    @Test
    fun `only one decimal point and two decimals`() {
        assertEquals("12.5", type(d(1), d(2), AmountKey.Decimal, d(5), AmountKey.Decimal))
        assertEquals("12.50", type(d(1), d(2), AmountKey.Decimal, d(5), d(0), d(9)))
        assertEquals("0.", type(AmountKey.Decimal))
    }

    @Test
    fun `integer part is capped at nine digits`() {
        val keys = Array<AmountKey>(12) { d(9) }
        assertEquals("999999999", type(*keys))
    }

    @Test
    fun `backspace and clear`() {
        assertEquals("45", applyAmountKey("450", AmountKey.Backspace))
        assertEquals("", applyAmountKey("450", AmountKey.Clear))
        assertEquals("", applyAmountKey("", AmountKey.Backspace))
    }

    @Test
    fun `existing amounts with commas are accepted`() {
        assertEquals("12005", applyAmountKey("1,200", d(5)))
    }

    @Test
    fun `display uses indian digit grouping`() {
        assertEquals("0", formatAmountForDisplay(""))
        assertEquals("450", formatAmountForDisplay("450"))
        assertEquals("1,200", formatAmountForDisplay("1200"))
        assertEquals("1,25,000.5", formatAmountForDisplay("125000.5"))
        assertEquals("12,34,56,789", formatAmountForDisplay("123456789"))
    }
}
