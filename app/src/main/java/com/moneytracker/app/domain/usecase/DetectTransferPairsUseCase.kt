package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.db.AccountDao
import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.db.TransactionDao
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import com.moneytracker.app.parser.TransactionReferenceExtractor

/**
 * Links the debit and credit of a self-transfer between two of the user's own accounts.
 * A sure pair is linked at once (with an Undo notification); a likely pair is asked about.
 * Rows from before the v14 update are LEGACY and never touched.
 */
class DetectTransferPairsUseCase(
    private val transactionDao: TransactionDao,
    private val accountDao: AccountDao,
    private val prompter: TransferPrompter = NoOpTransferPrompter,
) {

    suspend fun detectAndLinkTransferPair(targetTxId: Long): Boolean {
        val targetTx = transactionDao.getById(targetTxId) ?: return false
        val accounts = accountDao.getAccounts().associateBy { it.id }
        val t = targetTx.occurredAtMillis
        val nearby = transactionDao.getTransactionEntitiesBetween(
            t - TransferPairing.REF_WINDOW_MS,
            t + TransferPairing.REF_WINDOW_MS,
        )
        val decision = TransferPairing.decide(targetTx, accounts, nearby) ?: return false
        val (debit, credit) = TransferPairing.debitAndCredit(targetTx, decision.candidate)

        return when (decision.state) {
            TransferState.CONFIRMED -> {
                link(debit, credit, accounts)
                if (prompter.canPrompt()) prompter.showLinkedTransfer(prompt(debit, credit, accounts))
                true
            }
            TransferState.SUSPECTED -> {
                if (!prompter.canPrompt()) return false
                val (suspectedDebit, suspectedCredit) = TransferPairing.suspected(debit, credit)
                transactionDao.update(suspectedDebit)
                transactionDao.update(suspectedCredit)
                prompter.askIsTransfer(prompt(debit, credit, accounts))
                true
            }
            else -> false
        }
    }

    /** The user tapped Yes on a "Is this a transfer?" notification. */
    suspend fun confirmSuspected(debitId: Long, creditId: Long): Boolean {
        val debit = transactionDao.getById(debitId) ?: return false
        val credit = transactionDao.getById(creditId) ?: return false
        if (!isSuspectedLeg(debit, debitId) || !isSuspectedLeg(credit, debitId)) return false
        link(debit, credit, accountDao.getAccounts().associateBy { it.id })
        return true
    }

    /** The user tapped No: keep both legs as they were and never suggest this pair again. */
    suspend fun rejectSuspected(debitId: Long, creditId: Long) {
        listOf(debitId, creditId).forEach { id ->
            val tx = transactionDao.getById(id) ?: return@forEach
            if (isSuspectedLeg(tx, debitId)) transactionDao.update(TransferPairing.rejected(tx))
        }
    }

    /** The user tapped Undo on an automatic link: restore both legs and never link them again. */
    suspend fun undoLink(
        debitId: Long,
        creditId: Long,
        debitCategory: String,
        debitCounts: Boolean,
        creditCategory: String,
        creditCounts: Boolean,
    ): Boolean {
        val debit = transactionDao.getById(debitId) ?: return false
        val credit = transactionDao.getById(creditId) ?: return false
        if (!isLinkedSelfLeg(debit, debitId) || !isLinkedSelfLeg(credit, debitId)) return false
        transactionDao.update(restore(debit, debitCategory, debitCounts))
        transactionDao.update(restore(credit, creditCategory, creditCounts))
        return true
    }

    suspend fun reconcileTransferPairs(windowDays: Int = 14): Int {
        val since = System.currentTimeMillis() - windowDays * 24L * 60 * 60 * 1000
        val candidates = transactionDao.getRecentTransactions(since)
            .filter {
                it.accountId != null &&
                    it.status == TransactionStatus.POSTED &&
                    it.transferState == TransferState.NONE &&
                    it.transferKind == TransferKind.NONE
            }
            .sortedBy { it.occurredAtMillis }

        var pairedCount = 0
        for (tx in candidates) {
            if (detectAndLinkTransferPair(tx.id)) pairedCount++
        }
        return pairedCount
    }

    fun extractTransactionReference(body: String?): String? =
        TransactionReferenceExtractor.extractReference(body)

    private suspend fun link(debit: TransactionEntity, credit: TransactionEntity, accounts: Map<Long, AccountEntity>) {
        val debitAccountName = accounts[debit.accountId]?.name ?: "Account"
        val creditAccountName = accounts[credit.accountId]?.name ?: "Account"
        val (linkedDebit, linkedCredit) = TransferPairing.linked(debit, credit)
        transactionDao.update(linkedDebit.copy(note = linkedDebit.note ?: "$NOTE_PREFIX to $creditAccountName"))
        transactionDao.update(linkedCredit.copy(note = linkedCredit.note ?: "$NOTE_PREFIX from $debitAccountName"))
    }

    private fun restore(tx: TransactionEntity, category: String, counts: Boolean): TransactionEntity =
        TransferPairing.rejected(tx, TransactionCategory.valueOf(category), counts)
            .let { if (it.note?.startsWith(NOTE_PREFIX) == true) it.copy(note = null) else it }

    private fun prompt(debit: TransactionEntity, credit: TransactionEntity, accounts: Map<Long, AccountEntity>) =
        TransferPrompt(
            debitId = debit.id,
            creditId = credit.id,
            amount = debit.amount,
            fromLabel = accounts[debit.accountId]?.let(TransferPromptText::accountLabel) ?: "Account",
            toLabel = accounts[credit.accountId]?.let(TransferPromptText::accountLabel) ?: "Account",
            debitPreviousCategory = debit.category.name,
            debitPreviousCounts = debit.countsTowardBudget,
            creditPreviousCategory = credit.category.name,
            creditPreviousCounts = credit.countsTowardBudget,
        )

    private fun isSuspectedLeg(tx: TransactionEntity, debitId: Long) =
        tx.transferState == TransferState.SUSPECTED && tx.transferGroupId == debitId

    private fun isLinkedSelfLeg(tx: TransactionEntity, debitId: Long) =
        tx.transferState == TransferState.CONFIRMED && tx.transferKind == TransferKind.SELF && tx.transferGroupId == debitId

    private companion object {
        const val NOTE_PREFIX = "Internal transfer"
    }
}
