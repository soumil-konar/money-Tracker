package com.moneytracker.app.domain.usecase

import com.moneytracker.app.ai.IngestionParseResult
import com.moneytracker.app.ai.MerchantSanitizer
import com.moneytracker.app.ai.OnDeviceAiEngine
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.parser.TransferSignals
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

/**
 * Rules for saving the regex result first and applying a slow AI answer afterwards.
 *
 * A live message waits at most [INLINE_AI_BUDGET_MS] for the AI. When the AI is slower, the regex
 * row is inserted and the same AI call is awaited in the background (at most [BACKGROUND_AI_CAP_MS]).
 * [enrichedRow] decides how that late answer changes the stored row.
 */
internal object AiEnrichment {

    const val INLINE_AI_BUDGET_MS = 4_000L
    const val BACKGROUND_AI_CAP_MS = 60_000L

    /** Values written at insert time, used to detect later edits, merges or transfer pairing. */
    data class InsertedSnapshot(
        val merchant: String,
        val category: TransactionCategory,
        val parsedCountsTowardBudget: Boolean,
    )

    /** Waits for [job] up to [budgetMillis]. Returns null on timeout or failure, and never cancels [job]. */
    suspend fun <T> awaitWithinBudget(job: Deferred<T>, budgetMillis: Long): T? = try {
        withTimeoutOrNull(budgetMillis) { job.await() }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        null
    }

    /**
     * Returns the updated row for a late AI [result], or null when nothing should change.
     * Amount, direction and account are never changed late. A disagreement moves a POSTED row to REVIEW.
     */
    fun enrichedRow(
        current: TransactionEntity,
        inserted: InsertedSnapshot,
        result: IngestionParseResult,
    ): TransactionEntity? {
        if (current.merchant != inserted.merchant || current.category != inserted.category) return null
        // Linked or suspected transfers, card bills and wallet top-ups keep what the transfer rules set.
        if (current.transferGroupId != null || current.transferKind != TransferKind.NONE) return null
        if (result.engine == OnDeviceAiEngine.ENGINE_LOCAL_REGEX ||
            result.engine == OnDeviceAiEngine.ENGINE_DEGRADED_MANUAL
        ) {
            return null
        }
        val tx = result.transaction ?: return null

        val toReview = if (current.status == TransactionStatus.POSTED) {
            current.copy(status = TransactionStatus.REVIEW)
        } else {
            null
        }
        if (!tx.isTransaction) return toReview

        val aiAmount = tx.amount ?: return null
        val aiDirection = tx.direction ?: return null
        if (abs(aiAmount - current.amount) >= 0.01 || aiDirection != current.direction) return toReview

        val merchant = tx.merchant?.takeIf { it.isNotBlank() }
            ?.let(MerchantSanitizer::sanitizeMerchantName)
            ?.takeIf { it.isNotBlank() }
            ?: current.merchant
        val category = TransferSignals.peerPaymentCategory(
            tx.category,
            current.direction,
            tx.isCardBillPayment,
            current.smsBody.orEmpty(),
        )
        val countsTowardBudget = if (tx.isCardBillPayment || category == TransactionCategory.TRANSFER) {
            false
        } else {
            inserted.parsedCountsTowardBudget
        }
        val baseNote = tx.detailedDescription?.takeIf { it.isNotBlank() } ?: tx.placeDetail ?: when (current.direction) {
            TransactionDirection.CREDIT -> "Payment from $merchant"
            TransactionDirection.DEBIT -> "Payment to $merchant"
        }
        val note = if (baseNote.contains("[Engine:")) baseNote else "$baseNote [Engine: ${result.engine}]"
        val status = if (tx.confidence >= 0.7) current.status else TransactionStatus.REVIEW

        return current.copy(
            merchant = merchant,
            category = category,
            countsTowardBudget = countsTowardBudget,
            note = note,
            confidence = tx.confidence,
            status = status,
        )
    }
}
