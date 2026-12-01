package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import kotlin.math.abs

/**
 * A bank-to-wallet top-up is a transfer: the bank debit moves money into a wallet account, and
 * later wallet payments count as spending from that wallet.
 */
internal object WalletTopUpRules {
    const val SYNTHETIC_SENDER = "INTERNAL_TRANSFER"
    const val WINDOW_MS = 2 * 60 * 60 * 1000L

    /** The closest unlinked wallet-app "added to wallet" credit for this bank debit. */
    fun findCreditLeg(debit: TransactionEntity, walletId: Long, nearby: List<TransactionEntity>): TransactionEntity? =
        nearby.filter {
            it.id != debit.id &&
                it.accountId == walletId &&
                it.direction == TransactionDirection.CREDIT &&
                it.transferKind == TransferKind.WALLET_TOPUP &&
                it.transferState == TransferState.NONE &&
                it.transferGroupId == null &&
                abs(it.amount - debit.amount) < 0.01 &&
                abs(it.occurredAtMillis - debit.occurredAtMillis) <= WINDOW_MS
        }.minByOrNull { abs(it.occurredAtMillis - debit.occurredAtMillis) }

    /** A wallet-app credit that the app already created from the bank debit. */
    fun isCoveredBySyntheticLeg(
        amount: Double,
        occurredAtMillis: Long,
        walletId: Long,
        nearby: List<TransactionEntity>,
    ): Boolean = nearby.any {
        it.accountId == walletId &&
            it.direction == TransactionDirection.CREDIT &&
            it.sourceSender == SYNTHETIC_SENDER &&
            it.transferKind == TransferKind.WALLET_TOPUP &&
            abs(it.amount - amount) < 0.01 &&
            abs(it.occurredAtMillis - occurredAtMillis) <= WINDOW_MS
    }

    fun syntheticCredit(debit: TransactionEntity, walletId: Long, walletName: String, bankName: String): TransactionEntity =
        TransactionEntity(
            amount = debit.amount,
            direction = TransactionDirection.CREDIT,
            occurredAtMillis = debit.occurredAtMillis,
            merchant = walletName,
            category = TransactionCategory.TRANSFER,
            accountId = walletId,
            sourceSender = SYNTHETIC_SENDER,
            smsBody = null,
            confidence = 1.0,
            fingerprint = "wallet_topup_${debit.id}",
            status = TransactionStatus.POSTED,
            note = "Wallet top-up from $bankName",
            countsTowardBudget = false,
            transferGroupId = debit.id,
            transferState = TransferState.CONFIRMED,
            transferKind = TransferKind.WALLET_TOPUP,
            counterpartyAccountId = debit.accountId,
        )

    fun linkedDebit(debit: TransactionEntity, walletId: Long): TransactionEntity = debit.copy(
        category = TransactionCategory.TRANSFER,
        countsTowardBudget = false,
        transferGroupId = debit.id,
        transferState = TransferState.CONFIRMED,
        transferKind = TransferKind.WALLET_TOPUP,
        counterpartyAccountId = walletId,
    )

    fun linkedCredit(credit: TransactionEntity, debit: TransactionEntity): TransactionEntity = credit.copy(
        category = TransactionCategory.TRANSFER,
        countsTowardBudget = false,
        transferGroupId = debit.id,
        transferState = TransferState.CONFIRMED,
        transferKind = TransferKind.WALLET_TOPUP,
        counterpartyAccountId = debit.accountId,
    )
}
