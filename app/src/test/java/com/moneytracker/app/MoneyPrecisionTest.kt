package com.moneytracker.app

import com.moneytracker.app.ui.asCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * Guards the assumption in docs/adr/0001-keep-money-as-double.md: running balances kept as
 * Double never drift by half a paisa or more, so 2-decimal display always matches exact paise.
 */
class MoneyPrecisionTest {

    @Test
    fun `double running balance stays within half a paisa of exact paise`() {
        val random = Random(42)
        var balance = 0.0
        var exactPaise = 0L
        var maxDrift = 0.0

        repeat(100_000) {
            val paise = random.nextLong(1, 5_000_001) // ₹0.01 .. ₹50,000.00
            val sign = if (random.nextInt(3) == 0) 1 else -1
            balance += sign * (paise / 100.0)
            exactPaise += sign * paise
            maxDrift = maxOf(maxDrift, abs(balance - exactPaise / 100.0))
        }

        assertTrue("Max drift $maxDrift rupees is not below half a paisa", maxDrift < 0.005)
        assertEquals(
            java.math.BigDecimal.valueOf(exactPaise, 2).toDouble().asCurrency(),
            balance.asCurrency(),
        )
    }
}
