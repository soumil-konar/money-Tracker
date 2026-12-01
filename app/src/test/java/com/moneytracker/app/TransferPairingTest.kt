package com.moneytracker.app

import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import com.moneytracker.app.domain.usecase.TransferPairing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TransferPairingTest {

    private val hdfc = AccountEntity(id = 1, name = "HDFC", kind = AccountKind.BANK, institutionName = "HDFC Bank", lastFourDigits = "1234")
    private val sbi = AccountEntity(id = 2, name = "SBI", kind = AccountKind.BANK, institutionName = "SBI", lastFourDigits = "5678")
    private val accounts = mapOf(1L to hdfc, 2L to sbi)

    private val t0 = 1_700_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    private fun tx(
        id: Long,
        direction: TransactionDirection,
        accountId: Long?,
        body: String?,
        at: Long,
        merchant: String = "IMPS Transfer",
        amount: Double = 5000.0,
        kind: TransferKind = TransferKind.NONE,
        state: TransferState = TransferState.NONE,
    ) = TransactionEntity(
        id = id,
        amount = amount,
        direction = direction,
        occurredAtMillis = at,
        merchant = merchant,
        category = if (direction == TransactionDirection.DEBIT) TransactionCategory.PAYMENTS_TO_PEOPLE else TransactionCategory.TRANSFER,
        accountId = accountId,
        sourceSender = if (accountId == 2L) "AD-SBIINB" else "AD-HDFCBK",
        smsBody = body,
        confidence = 0.9,
        fingerprint = "fp$id",
        status = TransactionStatus.POSTED,
        countsTowardBudget = direction == TransactionDirection.DEBIT,
        transferKind = kind,
        transferState = state,
    )

    private val refDebitBody = "Rs 5000 debited from A/c XX1234 via IMPS. IMPS Ref No 412345678901"
    private val refCreditBody = "Rs 5000 credited to A/c XX5678 via IMPS. Ref No 412345678901"

    private fun refDebit(merchant: String = "IMPS Transfer") =
        tx(1, TransactionDirection.DEBIT, 1, refDebitBody, t0, merchant = merchant)

    @Test
    fun `equal reference one minute apart is confirmed`() {
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        val decision = TransferPairing.decide(refDebit(), accounts, listOf(credit))
        assertNotNull(decision)
        assertEquals(TransferState.CONFIRMED, decision!!.state)
        assertEquals(2L, decision.candidate.id)
    }

    @Test
    fun `late leg with equal reference three days later is confirmed`() {
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + 3 * day)
        val decision = TransferPairing.decide(credit, accounts, listOf(refDebit()))
        assertEquals(TransferState.CONFIRMED, decision?.state)
        assertEquals(1L, decision?.candidate?.id)
    }

    @Test
    fun `late NEFT leg naming the other account twenty hours later is suspected`() {
        val debit = tx(1, TransactionDirection.DEBIT, 1, "Rs 5000 debited from A/c XX1234 to A/c XX5678 via NEFT", t0)
        val credit = tx(2, TransactionDirection.CREDIT, 2, "Rs 5000 credited to A/c XX5678 by NEFT", t0 + 20 * hour)
        val decision = TransferPairing.decide(credit, accounts, listOf(debit))
        assertEquals(TransferState.SUSPECTED, decision?.state)
        assertEquals(50, decision?.points)
    }

    @Test
    fun `late UPI leg without reference outside two hours is not paired`() {
        val debit = tx(1, TransactionDirection.DEBIT, 1, "Rs 5000 debited from A/c XX1234 to A/c XX5678 via UPI", t0)
        val credit = tx(2, TransactionDirection.CREDIT, 2, "Rs 5000 credited to A/c XX5678 via UPI", t0 + 3 * hour)
        assertNull(TransferPairing.decide(credit, accounts, listOf(debit)))
    }

    @Test
    fun `refund on the same account is never paired`() {
        val debit = tx(1, TransactionDirection.DEBIT, 1, "Rs 500 debited from A/c XX1234 at Amazon", t0, merchant = "Amazon", amount = 500.0)
        val refund = tx(2, TransactionDirection.CREDIT, 1, "Refund of Rs 500 credited to A/c XX1234", t0 + day, merchant = "Amazon", amount = 500.0)
        assertNull(TransferPairing.decide(refund, accounts, listOf(debit)))
    }

    @Test
    fun `refund text on different accounts with equal reference is never paired`() {
        val refund = tx(2, TransactionDirection.CREDIT, 2, "Refund Rs 5000 credited to A/c XX5678. Ref No 412345678901", t0 + minute)
        assertNull(TransferPairing.decide(refDebit(), accounts, listOf(refund)))
        val reversal = tx(3, TransactionDirection.CREDIT, 2, "Rs 5000 reversed to A/c XX5678. Ref No 412345678901", t0 + minute)
        assertNull(TransferPairing.decide(refDebit(), accounts, listOf(reversal)))
    }

    @Test
    fun `same amount coincidence on two accounts is not paired`() {
        val debit = tx(1, TransactionDirection.DEBIT, 1, "Rs 500 debited from A/c XX1234 via UPI to RAHUL", t0, merchant = "RAHUL", amount = 500.0)
        val credit = tx(2, TransactionDirection.CREDIT, 2, "Rs 500 credited to A/c XX5678 via UPI from PRIYA", t0 + minute, merchant = "PRIYA", amount = 500.0)
        assertNull(TransferPairing.decide(debit, accounts, listOf(credit)))
        assertNull(TransferPairing.decide(credit, accounts, listOf(debit)))
    }

    @Test
    fun `card bill payment is never paired as a self transfer`() {
        val bill = tx(1, TransactionDirection.DEBIT, 1, refDebitBody, t0, kind = TransferKind.CARD_BILL)
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        assertNull(TransferPairing.decide(bill, accounts, listOf(credit)))
        assertNull(TransferPairing.decide(credit, accounts, listOf(bill)))
    }

    @Test
    fun `wallet top-up debit is never paired as a self transfer`() {
        val topUp = tx(1, TransactionDirection.DEBIT, 1, refDebitBody, t0, kind = TransferKind.WALLET_TOPUP)
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        assertNull(TransferPairing.decide(topUp, accounts, listOf(credit)))
        assertNull(TransferPairing.decide(credit, accounts, listOf(topUp)))
    }

    @Test
    fun `legacy candidate is ignored`() {
        val legacy = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute, state = TransferState.LEGACY)
        assertNull(TransferPairing.decide(refDebit(), accounts, listOf(legacy)))
    }

    @Test
    fun `candidate without evidence for its account is ignored`() {
        val noBody = tx(2, TransactionDirection.CREDIT, 2, null, t0 + minute)
        assertNull(TransferPairing.decide(refDebit(), accounts, listOf(noBody)))
        val otherAccount = tx(3, TransactionDirection.CREDIT, 2, "Rs 5000 credited to A/c XX9999 via IMPS. Ref No 412345678901", t0 + minute)
            .copy(sourceSender = "AD-HDFCBK")
        assertFalse(TransferPairing.accountEvidenced(otherAccount, sbi))
        assertNull(TransferPairing.decide(refDebit(), accounts, listOf(otherAccount)))
    }

    @Test
    fun `known merchant with equal reference is only suspected`() {
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        val decision = TransferPairing.decide(refDebit(merchant = "Swiggy"), accounts, listOf(credit))
        assertEquals(TransferState.SUSPECTED, decision?.state)
        assertEquals(60, decision?.points)
    }

    @Test
    fun `two viable credits pick the closer one with a penalty`() {
        val near = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        val far = tx(3, TransactionDirection.CREDIT, 2, refCreditBody, t0 + 10 * minute)
        val decision = TransferPairing.decide(refDebit(), accounts, listOf(far, near))
        assertEquals(2L, decision?.candidate?.id)
        assertEquals(80, decision?.points)
        assertEquals(TransferState.CONFIRMED, decision?.state)
    }

    @Test
    fun `linked and rejected set the transfer fields`() {
        val debit = refDebit()
        val credit = tx(2, TransactionDirection.CREDIT, 2, refCreditBody, t0 + minute)
        val (linkedDebit, linkedCredit) = TransferPairing.linked(debit, credit)
        listOf(linkedDebit, linkedCredit).forEach {
            assertEquals(TransactionCategory.TRANSFER, it.category)
            assertFalse(it.countsTowardBudget)
            assertEquals(1L, it.transferGroupId)
            assertEquals(TransferState.CONFIRMED, it.transferState)
            assertEquals(TransferKind.SELF, it.transferKind)
        }
        assertEquals(2L, linkedDebit.counterpartyAccountId)
        assertEquals(1L, linkedCredit.counterpartyAccountId)

        val restored = TransferPairing.rejected(linkedDebit, TransactionCategory.PAYMENTS_TO_PEOPLE, true)
        assertNull(restored.transferGroupId)
        assertNull(restored.counterpartyAccountId)
        assertEquals(TransferState.REJECTED, restored.transferState)
        assertEquals(TransferKind.NONE, restored.transferKind)
        assertEquals(TransactionCategory.PAYMENTS_TO_PEOPLE, restored.category)
        assertEquals(true, restored.countsTowardBudget)

        val (suspectedDebit, suspectedCredit) = TransferPairing.suspected(debit, credit)
        assertEquals(TransferState.SUSPECTED, suspectedDebit.transferState)
        assertEquals(1L, suspectedCredit.transferGroupId)
        assertEquals(debit.category, suspectedDebit.category)
    }
}
