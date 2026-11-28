package com.moneytracker.app.ui

import com.moneytracker.app.data.db.TransactionRecord
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus

/**
 * One sentence TalkBack reads for a transaction row, so each amount is announced once and in
 * a useful order: "Swiggy, spent ₹349.00, Food, 12 Oct, 8:10 PM".
 */
fun TransactionRecord.spokenSummary(): String = buildList {
    add(merchant)
    add((if (direction == TransactionDirection.CREDIT) "received " else "spent ") + amount.asCurrency())
    add(category.label)
    add(occurredAtMillis.asDateTime())
    accountName?.takeIf { it.isNotBlank() }?.let { add(it) }
    if (status == TransactionStatus.REVIEW) add("needs a look")
    if (!countsTowardBudget) add("not counted in budget")
}.joinToString(", ")

/** Spoken summary for a budget gauge, e.g. "Spent ₹12,400 of ₹20,000 budget, ₹7,600 left". */
fun budgetSpokenSummary(spent: Double, budget: Double?): String {
    if (budget == null || budget <= 0.0) return "Spent ${spent.asCurrency()} this month, no budget set"
    val remaining = budget - spent
    val tail = if (remaining >= 0) "${remaining.asCurrency()} left" else "${(-remaining).asCurrency()} over budget"
    return "Spent ${spent.asCurrency()} of ${budget.asCurrency()} budget, $tail"
}
