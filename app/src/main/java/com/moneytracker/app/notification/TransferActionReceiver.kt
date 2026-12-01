package com.moneytracker.app.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.repo.FinanceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** Handles the Yes, No, Undo and Add buttons on transfer and unknown-account notifications without opening the app. */
class TransferActionReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: FinanceRepository by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in ACTIONS) return
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val completed = withTimeoutOrNull(9000L) { handle(action, intent) }
                if (completed == null) {
                    Log.w("TransferActionReceiver", "Transfer action timed out")
                }
            } catch (t: Throwable) {
                Log.e("TransferActionReceiver", "Error handling transfer action", t)
            } finally {
                if (notificationId != -1) NotificationManagerCompat.from(context).cancel(notificationId)
                pendingResult.finish()
            }
        }
    }

    private suspend fun handle(action: String, intent: Intent) {
        val debitId = intent.getLongExtra(EXTRA_DEBIT_ID, -1L)
        val creditId = intent.getLongExtra(EXTRA_CREDIT_ID, -1L)
        when (action) {
            ACTION_CONFIRM -> if (debitId > 0 && creditId > 0) repository.confirmTransfer(debitId, creditId)
            ACTION_REJECT -> if (debitId > 0 && creditId > 0) repository.rejectTransfer(debitId, creditId)
            ACTION_UNDO -> {
                val debitCategory = intent.getStringExtra(EXTRA_DEBIT_CATEGORY)
                val creditCategory = intent.getStringExtra(EXTRA_CREDIT_CATEGORY)
                if (debitId > 0 && creditId > 0 && debitCategory != null && creditCategory != null) {
                    repository.undoTransfer(
                        debitId = debitId,
                        creditId = creditId,
                        debitCategory = debitCategory,
                        debitCounts = intent.getBooleanExtra(EXTRA_DEBIT_COUNTS, true),
                        creditCategory = creditCategory,
                        creditCounts = intent.getBooleanExtra(EXTRA_CREDIT_COUNTS, false),
                    )
                }
            }
            ACTION_ADD_ACCOUNT -> {
                val transactionId = intent.getLongExtra(EXTRA_TRANSACTION_ID, -1L)
                val lastFour = intent.getStringExtra(EXTRA_LAST_FOUR)
                val kind = intent.getStringExtra(EXTRA_ACCOUNT_KIND)
                    ?.let { runCatching { AccountKind.valueOf(it) }.getOrNull() }
                if (transactionId > 0 && lastFour != null && kind != null) {
                    repository.addAccountFromPrompt(
                        transactionId = transactionId,
                        lastFour = lastFour,
                        kind = kind,
                        institutionName = intent.getStringExtra(EXTRA_INSTITUTION),
                    )
                }
            }
            // No on an unknown-account prompt: leave the transaction without an account; nothing is remembered.
            ACTION_DISMISS -> Unit
        }
    }

    companion object {
        const val ACTION_CONFIRM = "com.moneytracker.app.action.TRANSFER_CONFIRM"
        const val ACTION_REJECT = "com.moneytracker.app.action.TRANSFER_REJECT"
        const val ACTION_UNDO = "com.moneytracker.app.action.TRANSFER_UNDO"
        const val ACTION_ADD_ACCOUNT = "com.moneytracker.app.action.ACCOUNT_ADD"
        const val ACTION_DISMISS = "com.moneytracker.app.action.ACCOUNT_DISMISS"
        val ACTIONS = setOf(ACTION_CONFIRM, ACTION_REJECT, ACTION_UNDO, ACTION_ADD_ACCOUNT, ACTION_DISMISS)

        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_DEBIT_ID = "extra_debit_id"
        const val EXTRA_CREDIT_ID = "extra_credit_id"
        const val EXTRA_DEBIT_CATEGORY = "extra_debit_category"
        const val EXTRA_DEBIT_COUNTS = "extra_debit_counts"
        const val EXTRA_CREDIT_CATEGORY = "extra_credit_category"
        const val EXTRA_CREDIT_COUNTS = "extra_credit_counts"
        const val EXTRA_TRANSACTION_ID = "extra_transaction_id"
        const val EXTRA_LAST_FOUR = "extra_last_four"
        const val EXTRA_ACCOUNT_KIND = "extra_account_kind"
        const val EXTRA_INSTITUTION = "extra_institution"
    }
}
