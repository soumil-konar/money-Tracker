package com.moneytracker.app

import com.moneytracker.app.data.local.NotificationPreferences
import com.moneytracker.app.notification.NotificationSourcePolicy
import com.moneytracker.app.notification.NotificationSourcePolicy.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationSourcePolicyTest {

    @Test
    fun `chat apps are unlisted even when the message mentions money`() {
        assertEquals(Source.UNLISTED, NotificationSourcePolicy.classify("com.whatsapp", emptySet()))
        assertEquals(Source.UNLISTED, NotificationSourcePolicy.classify("org.telegram.messenger", emptySet()))
        assertTrue(NotificationSourcePolicy.looksLikeMoneyAlert("Rahul: sent ₹500 for dinner"))
    }

    @Test
    fun `known finance sources are classified`() {
        assertEquals(Source.GMAIL, NotificationSourcePolicy.classify(NotificationPreferences.PACKAGE_GMAIL, emptySet()))
        assertEquals(Source.PAYMENT_APP, NotificationSourcePolicy.classify(NotificationPreferences.PACKAGE_GPAY, emptySet()))
        assertEquals(Source.BANK_APP, NotificationSourcePolicy.classify("com.snapwork.hdfc", emptySet()))
        assertEquals(Source.SMS_APP, NotificationSourcePolicy.classify("com.google.android.apps.messaging", emptySet()))
    }

    @Test
    fun `user approved app is accepted`() {
        val allowed = setOf("com.federalbank.fedmobile")
        assertEquals(Source.USER_ALLOWED, NotificationSourcePolicy.classify("com.federalbank.fedmobile", allowed))
    }

    @Test
    fun `business sms senders pass`() {
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("AD-HDFCBK"))
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("VM-SBIUPI-S"))
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("JD-ICICIT"))
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("HDFCBK"))
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("HDFC Bank"))
        assertTrue(NotificationSourcePolicy.looksLikeBusinessSender("SBI Card"))
    }

    @Test
    fun `personal sms senders are rejected`() {
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("Mom"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("Rahul Sharma"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("+91 98765 43210"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("9876543210"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("Bobby"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender("Yesha"))
        assertFalse(NotificationSourcePolicy.looksLikeBusinessSender(""))
    }

    @Test
    fun `non money notifications are not suggested`() {
        assertFalse(NotificationSourcePolicy.looksLikeMoneyAlert("Rahul: see you at 8"))
        assertFalse(NotificationSourcePolicy.looksLikeMoneyAlert("Your order has shipped"))
    }

    @Test
    fun `money indicator accepts amounts with and without a separator`() {
        assertTrue(NotificationSourcePolicy.hasMoneyIndicator("Rs500 debited from A/c XX1234"))
        assertTrue(NotificationSourcePolicy.hasMoneyIndicator("INR500 credited"))
        assertTrue(NotificationSourcePolicy.hasMoneyIndicator("Rs.500"))
        assertTrue(NotificationSourcePolicy.hasMoneyIndicator("₹500"))
        assertTrue(NotificationSourcePolicy.hasMoneyIndicator("rs 500"))
        assertTrue(NotificationSourcePolicy.looksLikeMoneyAlert("Rs500 debited from A/c XX1234"))
    }

    @Test
    fun `money indicator rejects text without a currency`() {
        assertFalse(NotificationSourcePolicy.hasMoneyIndicator("Your order is ready"))
        assertFalse(NotificationSourcePolicy.hasMoneyIndicator("users500"))
    }
}
