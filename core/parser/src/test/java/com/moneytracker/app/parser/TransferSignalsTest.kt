package com.moneytracker.app.parser

import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferSignalsTest {

    @Test
    fun `self keywords match and wallet phrases are top-ups, not self keywords`() {
        assertTrue(TransferSignals.hasSelfTransferKeyword("Rs 500 sent TO SELF via IMPS"))
        assertTrue(TransferSignals.hasSelfTransferKeyword("Funds transfer to own account done"))
        assertFalse(TransferSignals.hasSelfTransferKeyword("Rs 500 added to wallet"))
        assertTrue(TransferSignals.isWalletTopUp("Rs 500 added to wallet"))
        assertTrue(TransferSignals.isWalletTopUp("Paytm Wallet Top-Up of Rs 500"))
        assertFalse(TransferSignals.isWalletTopUp("Rs 500 paid to Swiggy"))
    }

    @Test
    fun `wallet provider picks amazon pay before paytm`() {
        assertEquals("Paytm Wallet", TransferSignals.walletProvider("Rs 500 added to your Paytm Wallet")?.accountName)
        assertEquals("Amazon Pay Wallet", TransferSignals.walletProvider("Amazon Pay balance via Paytm gateway")?.accountName)
        assertNull(TransferSignals.walletProvider("Rs 500 debited from A/c XX1234"))
    }

    @Test
    fun `refund reversal and failed are detected`() {
        assertTrue(TransferSignals.isRefundOrReversal("Refund of Rs 500 credited"))
        assertTrue(TransferSignals.isRefundOrReversal("Txn REVERSED to your account"))
        assertTrue(TransferSignals.isRefundOrReversal("UPI transaction failed"))
        assertFalse(TransferSignals.isRefundOrReversal("Rs 500 credited to A/c XX1234"))
    }

    @Test
    fun `masked last fours are collected and plain amounts are not`() {
        assertEquals(
            setOf("1234", "5678", "9012"),
            TransferSignals.maskedLastFours("debited from A/c XX1234 to A/c **5678 ref ..9012"),
        )
        assertTrue(TransferSignals.maskedLastFours("Rs 1234 paid").isEmpty())
    }

    @Test
    fun `channel and slow channel words`() {
        assertTrue(TransferSignals.hasChannelWord("Sent via IMPS"))
        assertFalse(TransferSignals.hasChannelWord("Paid at store"))
        assertTrue(TransferSignals.isSlowChannel("NEFT credit"))
        assertFalse(TransferSignals.isSlowChannel("UPI credit"))
    }

    @Test
    fun `peer payment category only for plain transfer debits`() {
        val debit = TransactionDirection.DEBIT
        val credit = TransactionDirection.CREDIT
        val text = "Rs 2000 sent via UPI to RAHUL"
        assertEquals(TransactionCategory.PAYMENTS_TO_PEOPLE, TransferSignals.peerPaymentCategory(TransactionCategory.TRANSFER, debit, false, text))
        assertEquals(TransactionCategory.TRANSFER, TransferSignals.peerPaymentCategory(TransactionCategory.TRANSFER, credit, false, text))
        assertEquals(TransactionCategory.TRANSFER, TransferSignals.peerPaymentCategory(TransactionCategory.TRANSFER, debit, true, text))
        assertEquals(TransactionCategory.TRANSFER, TransferSignals.peerPaymentCategory(TransactionCategory.TRANSFER, debit, false, "Rs 2000 transfer to self"))
        assertEquals(TransactionCategory.TRANSFER, TransferSignals.peerPaymentCategory(TransactionCategory.TRANSFER, debit, false, "Rs 500 wallet topup"))
        assertEquals(TransactionCategory.FOOD, TransferSignals.peerPaymentCategory(TransactionCategory.FOOD, debit, false, text))
    }

    @Test
    fun `top-up debit with bank evidence stays on the bank`() {
        val debit = TransactionDirection.DEBIT
        assertEquals(AccountKind.BANK, TransferSignals.topUpSourceKind(AccountKind.WALLET, debit, true, true))
        assertEquals(AccountKind.WALLET, TransferSignals.topUpSourceKind(AccountKind.WALLET, debit, true, false))
        assertEquals(AccountKind.WALLET, TransferSignals.topUpSourceKind(AccountKind.WALLET, TransactionDirection.CREDIT, true, true))
        assertEquals(AccountKind.WALLET, TransferSignals.topUpSourceKind(AccountKind.WALLET, debit, false, true))
        assertEquals(AccountKind.CARD, TransferSignals.topUpSourceKind(AccountKind.CARD, debit, true, true))
    }
}
