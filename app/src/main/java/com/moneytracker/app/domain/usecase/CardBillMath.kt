package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

/**
 * A card bill payment is a transfer. When the bill is larger than the card spending the app
 * tracked since the previous bill payment, the difference is "Untracked card spending".
 */
internal object CardBillMath {
    const val COPY_WINDOW_MS = 900_000L
    const val SYNTHETIC_SENDER = "INTERNAL_CARD_BILL"

    fun untrackedAmount(
        bill: TransactionEntity,
        previousBill: TransactionEntity?,
        cardAccountId: Long,
        rows: List<TransactionEntity>,
    ): Double? {
        if (previousBill == null) return null
        if (abs(previousBill.amount - bill.amount) < 0.01 &&
            abs(previousBill.occurredAtMillis - bill.occurredAtMillis) <= COPY_WINDOW_MS
        ) {
            return null
        }
        val diff = BigDecimal.valueOf(bill.amount)
            .subtract(trackedSpend(bill, previousBill, cardAccountId, rows))
            .setScale(2, RoundingMode.HALF_UP)
        return if (diff >= BigDecimal("0.01")) diff.toDouble() else null
    }

    fun trackedSpend(
        bill: TransactionEntity,
        previousBill: TransactionEntity,
        cardAccountId: Long,
        rows: List<TransactionEntity>,
    ): BigDecimal = rows.asSequence()
        .filter {
            it.id != bill.id &&
                it.accountId == cardAccountId &&
                it.status == TransactionStatus.POSTED &&
                it.direction == TransactionDirection.DEBIT &&
                it.countsTowardBudget &&
                it.category != TransactionCategory.TRANSFER &&
                it.occurredAtMillis > previousBill.occurredAtMillis &&
                it.occurredAtMillis <= bill.occurredAtMillis
        }
        .fold(BigDecimal.ZERO) { sum, tx -> sum.add(BigDecimal.valueOf(tx.amount)) }

    fun untrackedRow(bill: TransactionEntity, cardAccountId: Long, amount: Double, tracked: Double): TransactionEntity =
        TransactionEntity(
            amount = amount,
            direction = TransactionDirection.DEBIT,
            occurredAtMillis = bill.occurredAtMillis,
            merchant = "Untracked card spending",
            category = TransactionCategory.UNTRACKED_CARD_SPENDING,
            accountId = cardAccountId,
            sourceSender = SYNTHETIC_SENDER,
            smsBody = null,
            confidence = 1.0,
            fingerprint = "untracked_card_${bill.id}",
            status = TransactionStatus.POSTED,
            note = "Card bill of ${"%.2f".format(bill.amount)} minus ${"%.2f".format(tracked)} of tracked card spending",
            countsTowardBudget = true,
        )
}
