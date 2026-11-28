package com.moneytracker.app.ui

import com.moneytracker.app.data.db.TransactionEntity

/** A completed removal the user can reverse from the snackbar. */
data class UndoableAction(
    val message: String,
    val removed: TransactionEntity,
)
