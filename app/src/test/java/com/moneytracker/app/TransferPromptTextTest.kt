package com.moneytracker.app

import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.domain.usecase.TransferPrompt
import com.moneytracker.app.domain.usecase.TransferPromptText
import com.moneytracker.app.domain.usecase.UnknownAccountPrompt
import com.moneytracker.app.domain.usecase.UnknownAccountRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferPromptTextTest {

    private val hdfc = AccountEntity(id = 1, name = "HDFC", kind = AccountKind.BANK, institutionName = "HDFC Bank", lastFourDigits = "1234")
    private val sbi = AccountEntity(id = 2, name = "SBI", kind = AccountKind.BANK, institutionName = "SBI", lastFourDigits = "5678")

    @Test
    fun `ask text names both accounts`() {
        val prompt = TransferPrompt(
            debitId = 1,
            creditId = 2,
            amount = 5000.0,
            fromLabel = TransferPromptText.accountLabel(hdfc),
            toLabel = TransferPromptText.accountLabel(sbi),
            debitPreviousCategory = "PAYMENTS_TO_PEOPLE",
            debitPreviousCounts = true,
            creditPreviousCategory = "TRANSFER",
            creditPreviousCounts = false,
        )
        val text = TransferPromptText.askText(prompt)
        assertTrue(text, text.contains("5,000 from HDFC ••1234 to SBI ••5678. Is this a transfer?"))
    }

    @Test
    fun `label of an account added from a prompt is its last four`() {
        val added = AccountEntity(id = 3, name = "••5678", kind = AccountKind.BANK, lastFourDigits = "5678")
        assertEquals("••5678", TransferPromptText.accountLabel(added))
        assertEquals("Cash", TransferPromptText.accountLabel(AccountEntity(id = 4, name = "Cash", kind = AccountKind.CASH)))
    }

    @Test
    fun `unknown account text says sent from or received in`() {
        val sent = UnknownAccountPrompt(1, 2000.0, TransactionDirection.DEBIT, "5678", AccountKind.BANK, null)
        val sentText = TransferPromptText.unknownText(sent)
        assertTrue(sentText, sentText.contains("sent from ••5678"))
        assertTrue(sentText, sentText.contains("not in the app"))

        val received = sent.copy(direction = TransactionDirection.CREDIT)
        assertTrue(TransferPromptText.unknownText(received).contains("received in ••5678"))
    }

    @Test
    fun `own side is the card or bank last four only`() {
        assertEquals(AccountKind.CARD to "4321", UnknownAccountRules.ownSide(AccountKind.CARD, "1234", "4321"))
        assertEquals(AccountKind.BANK to "1234", UnknownAccountRules.ownSide(AccountKind.BANK, "1234", null))
        assertEquals(AccountKind.BANK to "1234", UnknownAccountRules.ownSide(AccountKind.UPI, "1234", null))
        assertNull(UnknownAccountRules.ownSide(AccountKind.WALLET, "1234", null))
        assertNull(UnknownAccountRules.ownSide(AccountKind.BANK, "123", null))
        assertNull(UnknownAccountRules.ownSide(AccountKind.CARD, "1234", null))
    }
}
