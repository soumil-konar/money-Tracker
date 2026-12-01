package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionDirection

/** A linked or suspected transfer, with what each leg looked like before linking (for Undo). */
data class TransferPrompt(
    val debitId: Long,
    val creditId: Long,
    val amount: Double,
    val fromLabel: String,
    val toLabel: String,
    val debitPreviousCategory: String,
    val debitPreviousCounts: Boolean,
    val creditPreviousCategory: String,
    val creditPreviousCounts: Boolean,
)

/** The user's own side of a message names an account that is not in the app. */
data class UnknownAccountPrompt(
    val transactionId: Long,
    val amount: Double,
    val direction: TransactionDirection,
    val lastFour: String,
    val kind: AccountKind,
    val institutionName: String?,
)

/** Asks the user about transfers and unknown accounts. Implemented by notifications. */
interface TransferPrompter {
    fun canPrompt(): Boolean
    fun showLinkedTransfer(prompt: TransferPrompt)
    fun askIsTransfer(prompt: TransferPrompt)
    fun askAddAccount(prompt: UnknownAccountPrompt)
}

object NoOpTransferPrompter : TransferPrompter {
    override fun canPrompt(): Boolean = false
    override fun showLinkedTransfer(prompt: TransferPrompt) = Unit
    override fun askIsTransfer(prompt: TransferPrompt) = Unit
    override fun askAddAccount(prompt: UnknownAccountPrompt) = Unit
}
