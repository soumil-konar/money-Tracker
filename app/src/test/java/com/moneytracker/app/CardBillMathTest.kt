package com.moneytracker.app

import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.domain.usecase.CardBillMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CardBillMathTest {

    private val cardId = 5L
    private val day = 24 * 60 * 60_000L
    private val prevAt = 1_700_000_000_000L
    private val billAt = prevAt + 30 * day

    private fun bill(id: Long, amount: Double, at: Long) = TransactionEntity(
        id = id,
        amount = amount,
        direction = TransactionDirection.DEBIT,
        occurredAtMillis = at,
        merchant = "HDFC Credit Card",
        category = TransactionCategory.TRANSFER,
        accountId = 1,
        sourceSender = "AD-HDFCBK",
        smsBody = "Payment of Rs $amount towards credit card XX4321",
        confidence = 0.9,
        fingerprint = "bill$id",
        status = TransactionStatus.POSTED,
        countsTowardBudget = false,
        transferKind = TransferKind.CARD_BILL,
        counterpartyAccountId = cardId,
    )

    private fun spend(
        id: Long,
        amount: Double,
        at: Long,
        accountId: Long = cardId,
        category: TransactionCategory = TransactionCategory.FOOD,
        status: TransactionStatus = TransactionStatus.POSTED,
        direction: TransactionDirection = TransactionDirection.DEBIT,
        counts: Boolean = true,
    ) = TransactionEntity(
        id = id,
        amount = amount,
        direction = direction,
        occurredAtMillis = at,
        merchant = "Shop",
        category = category,
        accountId = accountId,
        sourceSender = "AD-HDFCBK",
        smsBody = "Spent Rs $amount on card XX4321",
        confidence = 0.9,
        fingerprint = "s$id",
        status = status,
        countsTowardBudget = counts,
    )

    private val previous = bill(1, 4000.0, prevAt)

    @Test
    fun `untracked spend is the bill minus tracked card spend`() {
        val rows = listOf(spend(10, 3000.0, prevAt + day), spend(11, 4000.0, prevAt + 2 * day))
        assertEquals(3000.0, CardBillMath.untrackedAmount(bill(2, 10000.0, billAt), previous, cardId, rows)!!, 0.0)
    }

    @Test
    fun `nothing untracked when tracked spend covers the bill`() {
        val rows = listOf(spend(10, 7000.0, prevAt + day))
        assertNull(CardBillMath.untrackedAmount(bill(2, 7000.0, billAt), previous, cardId, rows))
        assertNull(CardBillMath.untrackedAmount(bill(2, 6000.0, billAt), previous, cardId, rows))
    }

    @Test
    fun `small differences are kept to the paisa`() {
        val rows = listOf(spend(10, 100.0, prevAt + day))
        assertEquals(0.1, CardBillMath.untrackedAmount(bill(2, 100.10, billAt), previous, cardId, rows)!!, 1e-9)
    }

    @Test
    fun `no previous bill or a copy of the previous bill gives nothing`() {
        assertNull(CardBillMath.untrackedAmount(bill(2, 10000.0, billAt), null, cardId, emptyList()))
        val copy = bill(1, 10000.0, billAt - 60_000L)
        assertNull(CardBillMath.untrackedAmount(bill(2, 10000.0, billAt), copy, cardId, emptyList()))
    }

    @Test
    fun `period excludes the previous bill instant and includes the bill instant`() {
        val rows = listOf(spend(10, 1000.0, prevAt), spend(11, 2000.0, billAt))
        assertEquals(8000.0, CardBillMath.untrackedAmount(bill(2, 10000.0, billAt), previous, cardId, rows)!!, 0.0)
    }

    @Test
    fun `transfers review credits other accounts and uncounted rows are excluded`() {
        val at = prevAt + day
        val rows = listOf(
            spend(10, 1000.0, at, category = TransactionCategory.TRANSFER),
            spend(11, 1000.0, at, status = TransactionStatus.REVIEW),
            spend(12, 1000.0, at, direction = TransactionDirection.CREDIT),
            spend(13, 1000.0, at, accountId = 99),
            spend(14, 1000.0, at, counts = false),
        )
        assertEquals(10000.0, CardBillMath.untrackedAmount(bill(2, 10000.0, billAt), previous, cardId, rows)!!, 0.0)
    }

    @Test
    fun `untracked row counts as spending on the card`() {
        val row = CardBillMath.untrackedRow(bill(2, 10000.0, billAt), cardId, 3000.0, 7000.0)
        assertEquals(TransactionCategory.UNTRACKED_CARD_SPENDING, row.category)
        assertTrue(row.countsTowardBudget)
        assertEquals("untracked_card_2", row.fingerprint)
        assertEquals(cardId, row.accountId)
        assertEquals(TransactionDirection.DEBIT, row.direction)
        assertEquals(billAt, row.occurredAtMillis)
        assertEquals(3000.0, row.amount, 0.0)
    }
}
