package com.moneytracker.app.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudPromptRedactorTest {

    private fun redact(s: String) = CloudPromptRedactor.redact(s)

    @Test
    fun `axis upi alert keeps amount and payee but drops account, rrn and phone`() {
        val sms = """
            INR 1200.00 debited
            A/c no. XX6942
            26-09-26, 23:09:50
            UPI/P2M/626969941600/Raju Wines
            Not you? SMS BLOCKUPI Cust ID to 919951860002
            Axis Bank
        """.trimIndent()
        val out = redact(sms)

        assertTrue(out.contains("INR 1200.00 debited"))
        assertTrue(out.contains("Raju Wines"))
        assertTrue(out.contains("26-09-26"))
        assertFalse(out.contains("6942"))
        assertFalse(out.contains("626969941600"))
        assertFalse(out.contains("919951860002"))
    }

    @Test
    fun `available balance is removed but spent amount stays`() {
        val out = redact("Rs.450.00 spent on HDFC Bank Card ending 1234 at STARBUCKS. Avl bal Rs 45,200.00")

        assertTrue(out.contains("Rs.450.00 spent"))
        assertTrue(out.contains("STARBUCKS"))
        assertFalse(out.contains("45,200"))
        assertFalse(out.contains("1234"))
        assertTrue(out.contains("[balance]"))
    }

    @Test
    fun `masked card digits on their own are removed`() {
        assertEquals("Paid using HDFC Bank [account]", redact("Paid using HDFC Bank xxxx5678"))
        assertEquals("Card [account] debited", redact("Card **1234 debited"))
    }

    @Test
    fun `phone based upi ids and emails are removed but merchant upi ids stay`() {
        val out = redact("Sent Rs 500 to 9876543210@ybl. Receipt sent to rahul.s@gmail.com. Paid swiggy@icici")
        assertFalse(out.contains("9876543210"))
        assertFalse(out.contains("rahul.s@gmail.com"))
        assertTrue(out.contains("swiggy@icici"))
        assertTrue(out.contains("Rs 500"))
    }

    @Test
    fun `large amounts without separators are not treated as references`() {
        val out = redact("Rs 150000000 credited to your account")
        assertTrue(out.contains("150000000"))
    }

    @Test
    fun `plain merchant names are unchanged`() {
        assertEquals("Blue Tokai Coffee", redact("Blue Tokai Coffee"))
        assertEquals("", redact(""))
    }
}
