package com.moneytracker.app

import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import com.moneytracker.app.domain.usecase.WalletTopUpRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WalletTopUpRulesTest {

    private val t0 = 1_700_000_000_000L
    private val hour = 60 * 60_000L
    private val walletId = 9L

    private fun tx(
        id: Long,
        direction: TransactionDirection,
        accountId: Long,
        at: Long,
        sender: String = "PAYTM",
        kind: TransferKind = TransferKind.WALLET_TOPUP,
        groupId: Long? = null,
    ) = TransactionEntity(
        id = id,
        amount = 500.0,
        direction = direction,
        occurredAtMillis = at,
        merchant = "Paytm",
        category = TransactionCategory.TRANSFER,
        accountId = accountId,
        sourceSender = sender,
        smsBody = "Rs 500 added to your Paytm Wallet",
        confidence = 0.9,
        fingerprint = "fp$id",
        status = TransactionStatus.POSTED,
        countsTowardBudget = false,
        transferGroupId = groupId,
        transferKind = kind,
    )

    private val debit = tx(1, TransactionDirection.DEBIT, 1, t0, sender = "AD-HDFCBK", kind = TransferKind.NONE)

    @Test
    fun `finds the wallet credit inside two hours only`() {
        val near = tx(2, TransactionDirection.CREDIT, walletId, t0 + hour)
        assertEquals(2L, WalletTopUpRules.findCreditLeg(debit, walletId, listOf(near))?.id)
        val late = tx(3, TransactionDirection.CREDIT, walletId, t0 + 3 * hour)
        assertNull(WalletTopUpRules.findCreditLeg(debit, walletId, listOf(late)))
    }

    @Test
    fun `ignores a credit that is already linked`() {
        val linked = tx(2, TransactionDirection.CREDIT, walletId, t0 + 60_000L, groupId = 5)
        assertNull(WalletTopUpRules.findCreditLeg(debit, walletId, listOf(linked)))
    }

    @Test
    fun `only the synthetic leg covers a wallet-app credit`() {
        val synthetic = tx(2, TransactionDirection.CREDIT, walletId, t0, sender = WalletTopUpRules.SYNTHETIC_SENDER)
        val appCredit = tx(3, TransactionDirection.CREDIT, walletId, t0)
        assertTrue(WalletTopUpRules.isCoveredBySyntheticLeg(500.0, t0 + hour, walletId, listOf(synthetic)))
        assertFalse(WalletTopUpRules.isCoveredBySyntheticLeg(500.0, t0 + hour, walletId, listOf(appCredit)))
        assertFalse(WalletTopUpRules.isCoveredBySyntheticLeg(500.0, t0 + 3 * hour, walletId, listOf(synthetic)))
    }

    @Test
    fun `synthetic credit and linked debit fields`() {
        val credit = WalletTopUpRules.syntheticCredit(debit, walletId, "Paytm Wallet", "HDFC")
        assertEquals(TransactionDirection.CREDIT, credit.direction)
        assertEquals(walletId, credit.accountId)
        assertEquals("Paytm Wallet", credit.merchant)
        assertEquals(WalletTopUpRules.SYNTHETIC_SENDER, credit.sourceSender)
        assertEquals("wallet_topup_1", credit.fingerprint)
        assertEquals(TransactionCategory.TRANSFER, credit.category)
        assertFalse(credit.countsTowardBudget)
        assertEquals(1L, credit.transferGroupId)
        assertEquals(TransferState.CONFIRMED, credit.transferState)
        assertEquals(TransferKind.WALLET_TOPUP, credit.transferKind)
        assertEquals(1L, credit.counterpartyAccountId)
        assertEquals(500.0, credit.amount, 0.0)

        val linked = WalletTopUpRules.linkedDebit(debit, walletId)
        assertEquals(TransferKind.WALLET_TOPUP, linked.transferKind)
        assertEquals(walletId, linked.counterpartyAccountId)
        assertEquals(1L, linked.transferGroupId)
        assertFalse(linked.countsTowardBudget)
    }
}
