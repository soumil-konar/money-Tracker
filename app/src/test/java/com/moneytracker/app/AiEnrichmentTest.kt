package com.moneytracker.app

import com.moneytracker.app.ai.AiParsedTransaction
import com.moneytracker.app.ai.IngestionParseResult
import com.moneytracker.app.ai.MerchantSanitizer
import com.moneytracker.app.ai.OnDeviceAiEngine
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.domain.usecase.AiEnrichment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiEnrichmentTest {

    private val row = TransactionEntity(
        id = 7,
        amount = 500.0,
        direction = TransactionDirection.DEBIT,
        occurredAtMillis = 0,
        merchant = "Upi Payment",
        category = TransactionCategory.TRANSFER,
        accountId = 1,
        sourceSender = "AD-HDFCBK",
        smsBody = "Rs 500 debited from A/c XX1234 via UPI",
        confidence = 0.8,
        fingerprint = "f",
        status = TransactionStatus.POSTED,
        note = "Payment to Upi Payment [Engine: LOCAL_REGEX]",
        countsTowardBudget = false,
    )

    private val inserted = AiEnrichment.InsertedSnapshot(
        merchant = "Upi Payment",
        category = TransactionCategory.TRANSFER,
        parsedCountsTowardBudget = true,
    )

    private fun aiTx(
        isTransaction: Boolean = true,
        amount: Double? = 500.0,
        direction: TransactionDirection? = TransactionDirection.DEBIT,
        confidence: Double = 0.9,
        isCardBillPayment: Boolean = false,
        category: TransactionCategory = TransactionCategory.FOOD,
    ) = AiParsedTransaction(
        isTransaction = isTransaction,
        amount = amount,
        direction = direction,
        merchant = "SWIGGY",
        category = category,
        accountKind = AccountKind.BANK,
        institutionName = "HDFC Bank",
        accountLastFour = "1234",
        cardType = null,
        isUpi = true,
        isCardBillPayment = isCardBillPayment,
        placeDetail = "Swiggy order",
        confidence = confidence,
    )

    private fun result(
        tx: AiParsedTransaction? = aiTx(),
        engine: String = OnDeviceAiEngine.ENGINE_GEMINI_CLOUD,
    ) = IngestionParseResult(transaction = tx, engine = engine)

    @Test
    fun `slow AI times out inline and the AI job keeps running`() = runTest {
        val job = CompletableDeferred<String>()
        val value = AiEnrichment.awaitWithinBudget(job, AiEnrichment.INLINE_AI_BUDGET_MS)
        assertNull(value)
        assertEquals(4_000L, currentTime)
        assertTrue(job.isActive)
        job.complete("ai")
        assertEquals("ai", job.await())
    }

    @Test
    fun `completed AI answer is returned immediately`() = runTest {
        val job = CompletableDeferred("ai")
        assertEquals("ai", AiEnrichment.awaitWithinBudget(job, AiEnrichment.INLINE_AI_BUDGET_MS))
        assertEquals(0L, currentTime)
    }

    @Test
    fun `failed AI call returns null without throwing`() = runTest {
        val job = CompletableDeferred<String>()
        job.completeExceptionally(IllegalStateException("cloud down"))
        assertNull(AiEnrichment.awaitWithinBudget(job, AiEnrichment.INLINE_AI_BUDGET_MS))
    }

    @Test
    fun `late cloud answer enriches the regex row`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result())
        assertNotNull(updated)
        updated!!
        assertEquals(MerchantSanitizer.sanitizeMerchantName("SWIGGY"), updated.merchant)
        assertEquals(TransactionCategory.FOOD, updated.category)
        assertTrue(updated.note!!.endsWith("[Engine: GEMINI_CLOUD]"))
        assertEquals(TransactionStatus.POSTED, updated.status)
        assertEquals(inserted.parsedCountsTowardBudget, updated.countsTowardBudget)
        assertEquals(500.0, updated.amount, 0.0)
        assertEquals(TransactionDirection.DEBIT, updated.direction)
        assertEquals(row.accountId, updated.accountId)
        assertEquals(0.9, updated.confidence, 0.0)
    }

    @Test
    fun `late nano answer is applied too`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(engine = OnDeviceAiEngine.ENGINE_GEMINI_NANO))
        assertNotNull(updated)
        assertEquals(TransactionCategory.FOOD, updated!!.category)
        assertTrue(updated.note!!.endsWith("[Engine: GEMINI_NANO]"))
    }

    @Test
    fun `AI saying not a transaction moves the row to review`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(aiTx(isTransaction = false)))
        assertNotNull(updated)
        assertEquals(TransactionStatus.REVIEW, updated!!.status)
        assertEquals(500.0, updated.amount, 0.0)
        assertEquals(row.merchant, updated.merchant)
    }

    @Test
    fun `AI amount disagreement moves the row to review and keeps the regex amount`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(aiTx(amount = 5000.0)))
        assertNotNull(updated)
        assertEquals(TransactionStatus.REVIEW, updated!!.status)
        assertEquals(500.0, updated.amount, 0.0)
        assertEquals(row.merchant, updated.merchant)
    }

    @Test
    fun `low AI confidence moves the enriched row to review`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(aiTx(confidence = 0.6)))
        assertNotNull(updated)
        assertEquals(TransactionStatus.REVIEW, updated!!.status)
        assertEquals(TransactionCategory.FOOD, updated.category)
        assertFalse(updated.merchant == row.merchant)
    }

    @Test
    fun `card bill payment does not count toward budget`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(aiTx(isCardBillPayment = true)))
        assertNotNull(updated)
        assertFalse(updated!!.countsTowardBudget)
    }

    @Test
    fun `AI transfer for a plain debit becomes a payment to people that counts`() {
        val updated = AiEnrichment.enrichedRow(row, inserted, result(aiTx(category = TransactionCategory.TRANSFER)))
        assertNotNull(updated)
        assertEquals(TransactionCategory.PAYMENTS_TO_PEOPLE, updated!!.category)
        assertEquals(inserted.parsedCountsTowardBudget, updated.countsTowardBudget)
    }

    @Test
    fun `card bill or linked transfer row is left alone`() {
        assertNull(AiEnrichment.enrichedRow(row.copy(transferKind = TransferKind.CARD_BILL), inserted, result()))
        assertNull(AiEnrichment.enrichedRow(row.copy(transferGroupId = 7), inserted, result()))
    }

    @Test
    fun `row changed after insert is left alone`() {
        val insertedAsOther = inserted.copy(category = TransactionCategory.OTHER)
        assertNull(AiEnrichment.enrichedRow(row, insertedAsOther, result()))
    }

    @Test
    fun `regex engine or missing transaction gives no update`() {
        assertNull(AiEnrichment.enrichedRow(row, inserted, result(engine = OnDeviceAiEngine.ENGINE_LOCAL_REGEX)))
        assertNull(AiEnrichment.enrichedRow(row, inserted, result(tx = null)))
    }
}
