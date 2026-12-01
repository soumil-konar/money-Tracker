package com.moneytracker.app.domain.usecase

import com.moneytracker.app.bank.BankDetector
import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import com.moneytracker.app.parser.TransactionReferenceExtractor
import com.moneytracker.app.parser.TransferSignals
import kotlin.math.abs

/**
 * Pure scoring rules that decide whether a debit and a credit on two of the user's own accounts are
 * one self-transfer. Refunds, reversals and same-amount coincidences are never paired.
 */
internal object TransferPairing {
    const val CONFIRM_POINTS = 80
    const val SUSPECT_POINTS = 50
    const val FAST_WINDOW_MS = 2 * 60 * 60 * 1000L
    const val SLOW_WINDOW_MS = 3 * 24 * 60 * 60 * 1000L
    const val REF_WINDOW_MS = 7 * 24 * 60 * 60 * 1000L

    private const val FIVE_MIN_MS = 5 * 60 * 1000L
    private const val THIRTY_MIN_MS = 30 * 60 * 1000L
    private const val EXTRA_CANDIDATE_PENALTY = 20

    private val commercialMerchants = listOf(
        "swiggy", "zomato", "uber", "ola", "amazon", "flipkart", "myntra",
        "netflix", "spotify", "google", "apple", "starbucks", "mcdonald",
        "blinkit", "zepto", "instamart", "bigbasket", "bbnow", "irctc",
        "makemytrip", "bookmyshow", "steam", "playstation", "epic games",
    )

    data class Decision(val candidate: TransactionEntity, val points: Int, val state: TransferState)

    /** The row's own message names its account: by last-4, or by the same bank. */
    fun accountEvidenced(tx: TransactionEntity, account: AccountEntity): Boolean {
        val body = tx.smsBody ?: return false
        val lastFour = account.lastFourDigits?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length == 4 }
        if (lastFour != null) {
            if (lastFour in TransferSignals.maskedLastFours(body)) return true
            if (BankDetector.extractBankAccountLastFour(body) == lastFour) return true
            if (BankDetector.extractCardLastFour(body) == lastFour) return true
        }
        val detected = BankDetector.normalizeToCanonicalBank(BankDetector.resolveBankInstitution(tx.sourceSender, body))
        return detected != null && detected == BankDetector.normalizeToCanonicalBank(account.institutionName)
    }

    fun isEligible(tx: TransactionEntity, account: AccountEntity?): Boolean {
        return account != null &&
            tx.amount > 0.0 &&
            tx.status == TransactionStatus.POSTED &&
            tx.transferState == TransferState.NONE &&
            tx.transferKind == TransferKind.NONE &&
            tx.transferGroupId == null &&
            accountEvidenced(tx, account)
    }

    fun windowMillis(a: TransactionEntity, b: TransactionEntity, refsEqual: Boolean): Long = when {
        refsEqual -> REF_WINDOW_MS
        TransferSignals.isSlowChannel(a.smsBody.orEmpty()) || TransferSignals.isSlowChannel(b.smsBody.orEmpty()) -> SLOW_WINDOW_MS
        else -> FAST_WINDOW_MS
    }

    private fun refsEqual(a: TransactionEntity, b: TransactionEntity): Boolean {
        val refA = TransactionReferenceExtractor.extractReference(a.smsBody) ?: return false
        val refB = TransactionReferenceExtractor.extractReference(b.smsBody) ?: return false
        return refA.equals(refB, ignoreCase = true)
    }

    private fun namesAccount(body: String, named: AccountEntity, own: AccountEntity): Boolean {
        val lastFour = named.lastFourDigits?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length == 4 } ?: return false
        if (lastFour == own.lastFourDigits?.filter(Char::isDigit)?.takeLast(4)) return false
        return lastFour in TransferSignals.maskedLastFours(body)
    }

    private fun isKnownMerchant(merchant: String): Boolean {
        val lower = merchant.lowercase()
        return commercialMerchants.any { lower.contains(it) }
    }

    /** Points for one pair, or null when either leg is a refund, reversal or failed payment. */
    fun points(
        target: TransactionEntity,
        targetAccount: AccountEntity,
        candidate: TransactionEntity,
        candidateAccount: AccountEntity,
    ): Int? {
        val targetBody = target.smsBody.orEmpty()
        val candidateBody = candidate.smsBody.orEmpty()
        if (TransferSignals.isRefundOrReversal(targetBody) || TransferSignals.isRefundOrReversal(candidateBody)) return null

        var points = 0
        if (refsEqual(target, candidate)) points += 80
        if (namesAccount(targetBody, candidateAccount, targetAccount) || namesAccount(candidateBody, targetAccount, candidateAccount)) {
            points += 40
        }
        if (TransferSignals.hasSelfTransferKeyword(targetBody) || TransferSignals.hasSelfTransferKeyword(candidateBody)) points += 30
        if (TransferSignals.hasChannelWord(targetBody) && TransferSignals.hasChannelWord(candidateBody)) points += 10
        val dt = abs(target.occurredAtMillis - candidate.occurredAtMillis)
        points += when {
            dt <= FIVE_MIN_MS -> 20
            dt <= THIRTY_MIN_MS -> 10
            else -> 0
        }
        if (isKnownMerchant(target.merchant) || isKnownMerchant(candidate.merchant)) points -= 50
        return points.coerceIn(0, 100)
    }

    private fun passesGate(
        target: TransactionEntity,
        targetAccount: AccountEntity,
        candidate: TransactionEntity,
        candidateAccount: AccountEntity?,
    ): Boolean {
        if (candidate.id == target.id) return false
        if (candidate.direction == target.direction) return false
        if (abs(candidate.amount - target.amount) >= 0.01) return false
        if (candidate.accountId == null || candidate.accountId == target.accountId) return false
        if (candidateAccount == null || candidateAccount.id == targetAccount.id) return false
        if (!isEligible(candidate, candidateAccount)) return false
        val window = windowMillis(target, candidate, refsEqual(target, candidate))
        return abs(candidate.occurredAtMillis - target.occurredAtMillis) <= window
    }

    fun decide(
        target: TransactionEntity,
        accountsById: Map<Long, AccountEntity>,
        nearby: List<TransactionEntity>,
    ): Decision? {
        val targetAccount = target.accountId?.let(accountsById::get)
        if (!isEligible(target, targetAccount)) return null
        targetAccount!!

        val viable = nearby.mapNotNull { candidate ->
            val candidateAccount = candidate.accountId?.let(accountsById::get)
            if (!passesGate(target, targetAccount, candidate, candidateAccount)) return@mapNotNull null
            points(target, targetAccount, candidate, candidateAccount!!)?.let { candidate to it }
        }
        if (viable.isEmpty()) return null

        val best = viable.sortedWith(
            compareByDescending<Pair<TransactionEntity, Int>> { it.second }
                .thenBy { abs(it.first.occurredAtMillis - target.occurredAtMillis) },
        ).first()
        val finalPoints = (best.second - EXTRA_CANDIDATE_PENALTY * (viable.size - 1)).coerceIn(0, 100)
        val state = when {
            finalPoints >= CONFIRM_POINTS -> TransferState.CONFIRMED
            finalPoints >= SUSPECT_POINTS -> TransferState.SUSPECTED
            else -> return null
        }
        return Decision(best.first, finalPoints, state)
    }

    fun debitAndCredit(a: TransactionEntity, b: TransactionEntity): Pair<TransactionEntity, TransactionEntity> =
        if (a.direction == TransactionDirection.DEBIT) a to b else b to a

    fun linked(
        debit: TransactionEntity,
        credit: TransactionEntity,
        kind: TransferKind = TransferKind.SELF,
    ): Pair<TransactionEntity, TransactionEntity> {
        val linkedDebit = debit.copy(
            category = TransactionCategory.TRANSFER,
            countsTowardBudget = false,
            transferGroupId = debit.id,
            transferState = TransferState.CONFIRMED,
            transferKind = kind,
            counterpartyAccountId = credit.accountId,
        )
        val linkedCredit = credit.copy(
            category = TransactionCategory.TRANSFER,
            countsTowardBudget = false,
            transferGroupId = debit.id,
            transferState = TransferState.CONFIRMED,
            transferKind = kind,
            counterpartyAccountId = debit.accountId,
        )
        return linkedDebit to linkedCredit
    }

    fun suspected(debit: TransactionEntity, credit: TransactionEntity): Pair<TransactionEntity, TransactionEntity> =
        debit.copy(transferGroupId = debit.id, transferState = TransferState.SUSPECTED) to
            credit.copy(transferGroupId = debit.id, transferState = TransferState.SUSPECTED)

    fun rejected(
        tx: TransactionEntity,
        restoreCategory: TransactionCategory? = null,
        restoreCounts: Boolean? = null,
    ): TransactionEntity = tx.copy(
        transferGroupId = null,
        transferState = TransferState.REJECTED,
        transferKind = TransferKind.NONE,
        counterpartyAccountId = null,
        category = restoreCategory ?: tx.category,
        countsTowardBudget = restoreCounts ?: tx.countsTowardBudget,
    )
}
