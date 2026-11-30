package com.moneytracker.app.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.moneytracker.app.data.repo.FinanceRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class SmsReceiver : BroadcastReceiver(), KoinComponent {
    private val repository: FinanceRepository by inject()

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val pendingResult = goAsync()
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: emptyArray()
        val groupedMessages = messages.groupBy { it.originatingAddress.orEmpty() to it.timestampMillis }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val completed = withTimeoutOrNull(9000L) {
                    groupedMessages.forEach { (meta, parts) ->
                        val sender = meta.first
                        val timestamp = meta.second
                        val body = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                        repository.processIncomingSms(
                            sender = sender,
                            body = body,
                            receivedAtMillis = timestamp,
                        )
                    }
                }
                if (completed == null) {
                    Log.w("SmsReceiver", "SMS processing timed out")
                }
            } catch (t: Throwable) {
                Log.e("SmsReceiver", "Error processing incoming SMS", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
