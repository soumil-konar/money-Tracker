package com.moneytracker.app.notification

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import com.moneytracker.app.data.repo.FinanceRepository
import org.koin.android.ext.android.inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class TransactionNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repository: FinanceRepository by inject()
    private val ingestMutex = Mutex()
    private val recentEvents = RecentNotificationEvents()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn != null) handleNotification(sbn)
    }

    private fun handleNotification(sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return

        // Skip internal app notifications
        if (packageName == applicationContext.packageName) return

        val snapshot = sbn.toSnapshot() ?: return
        // MessagingStyle re-sends earlier unread messages on every post; handle each message once.
        val events = NotificationContentExtractor.extractEvents(snapshot).filter {
            recentEvents.markIfNew(NotificationContentExtractor.eventKey(packageName, it))
        }
        if (events.isEmpty()) return

        serviceScope.launch {
            ingestMutex.withLock {
                events.forEach { event ->
                    try {
                        val processed = withTimeoutOrNull(12_000L) {
                            repository.processIncomingNotification(
                                packageName = packageName,
                                title = event.title,
                                text = event.text,
                                subText = event.subText,
                                postTimeMillis = event.postTimeMillis,
                            )
                        }
                        if (processed == null) {
                            Log.w(TAG, "Notification processing timed out")
                        }
                    } catch (t: Throwable) {
                        Log.e(TAG, "Error processing incoming notification", t)
                    }
                }
            }
        }
    }

    private fun StatusBarNotification.toSnapshot(): NotificationSnapshot? {
        val notification = this.notification ?: return null
        val extras = notification.extras ?: return null
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty().trim()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty().trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.map { it.toString() }.orEmpty()
        val messages = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
                ?.messages.orEmpty()
                .map { NotificationMessage(it.person?.name?.toString(), it.text?.toString().orEmpty(), it.timestamp) }
        }.getOrDefault(emptyList())
        return NotificationSnapshot(
            title = title,
            text = text,
            bigText = bigText,
            subText = subText,
            textLines = textLines,
            messages = messages,
            isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0,
            postTimeMillis = if (postTime > 0) postTime else System.currentTimeMillis(),
        )
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.i(TAG, "Transaction Notification Listener Service connected successfully.")
        // Catch up on alerts posted while the listener was unbound.
        val active = try {
            activeNotifications
        } catch (t: Throwable) {
            Log.w(TAG, "Could not read active notifications", t)
            null
        }
        active?.forEach { handleNotification(it) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.i(TAG, "Transaction Notification Listener Service disconnected.")
        try {
            NotificationListenerService.requestRebind(ComponentName(this, TransactionNotificationListenerService::class.java))
        } catch (t: Throwable) {
            Log.w(TAG, "requestRebind failed", t)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
        Log.i(TAG, "Transaction Notification Listener Service destroyed, serviceScope cancelled.")
    }

    companion object {
        private const val TAG = "TxNotificationListener"
    }
}
