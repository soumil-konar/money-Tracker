package com.moneytracker.app.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.moneytracker.app.MainActivity
import com.moneytracker.app.R
import com.moneytracker.app.domain.usecase.TransferPrompt
import com.moneytracker.app.domain.usecase.TransferPromptText
import com.moneytracker.app.domain.usecase.TransferPrompter
import com.moneytracker.app.domain.usecase.UnknownAccountPrompt
import com.moneytracker.app.ui.navigation.AppDestination
import java.text.NumberFormat
import java.util.Locale

class AppNotificationManager(private val context: Context) : TransferPrompter {

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun createNotificationChannels() {
        val dailyInsights = NotificationChannel(
            CHANNEL_DAILY_INSIGHTS,
            "Daily Insights",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Daily recap of spending, transaction totals, and safe daily buffer."
        }

        val budgetAlerts = NotificationChannel(
            CHANNEL_BUDGET_ALERTS,
            "Budget & Bill Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Urgent notifications for approaching budget limits and upcoming bill due dates."
        }

        val transactions = NotificationChannel(
            CHANNEL_TRANSACTIONS,
            "Transaction Alerts",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Transactional activity and automated capture notices."
        }

        val transfers = NotificationChannel(
            CHANNEL_TRANSFERS,
            "Transfers and accounts",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Questions about transfers between your accounts and accounts not yet in the app."
        }

        notificationManager.createNotificationChannels(
            listOf(dailyInsights, budgetAlerts, transactions, transfers),
        )
    }

    override fun canPrompt(): Boolean = hasNotificationPermission()

    override fun showLinkedTransfer(prompt: TransferPrompt) {
        if (!hasNotificationPermission()) return
        val notificationId = NOTIFICATION_ID_TRANSFER_BASE + (prompt.debitId % 100_000).toInt()
        val undo = actionIntent(notificationId, 0, TransferActionReceiver.ACTION_UNDO) {
            putTransferIds(prompt)
            putExtra(TransferActionReceiver.EXTRA_DEBIT_CATEGORY, prompt.debitPreviousCategory)
            putExtra(TransferActionReceiver.EXTRA_DEBIT_COUNTS, prompt.debitPreviousCounts)
            putExtra(TransferActionReceiver.EXTRA_CREDIT_CATEGORY, prompt.creditPreviousCategory)
            putExtra(TransferActionReceiver.EXTRA_CREDIT_COUNTS, prompt.creditPreviousCounts)
        }
        notifyTransferPrompt(
            notificationId = notificationId,
            title = TransferPromptText.linkedTitle(),
            content = TransferPromptText.linkedText(prompt),
            actions = listOf("Undo" to undo),
        )
    }

    override fun askIsTransfer(prompt: TransferPrompt) {
        if (!hasNotificationPermission()) return
        val notificationId = NOTIFICATION_ID_TRANSFER_BASE + (prompt.debitId % 100_000).toInt()
        val yes = actionIntent(notificationId, 0, TransferActionReceiver.ACTION_CONFIRM) { putTransferIds(prompt) }
        val no = actionIntent(notificationId, 1, TransferActionReceiver.ACTION_REJECT) { putTransferIds(prompt) }
        notifyTransferPrompt(
            notificationId = notificationId,
            title = TransferPromptText.askTitle(),
            content = TransferPromptText.askText(prompt),
            actions = listOf("Yes" to yes, "No" to no),
        )
    }

    override fun askAddAccount(prompt: UnknownAccountPrompt) {
        if (!hasNotificationPermission()) return
        val notificationId = NOTIFICATION_ID_ACCOUNT_BASE + (prompt.transactionId % 100_000).toInt()
        val add = actionIntent(notificationId, 0, TransferActionReceiver.ACTION_ADD_ACCOUNT) {
            putExtra(TransferActionReceiver.EXTRA_TRANSACTION_ID, prompt.transactionId)
            putExtra(TransferActionReceiver.EXTRA_LAST_FOUR, prompt.lastFour)
            putExtra(TransferActionReceiver.EXTRA_ACCOUNT_KIND, prompt.kind.name)
            putExtra(TransferActionReceiver.EXTRA_INSTITUTION, prompt.institutionName)
        }
        val no = actionIntent(notificationId, 1, TransferActionReceiver.ACTION_DISMISS) {}
        notifyTransferPrompt(
            notificationId = notificationId,
            title = TransferPromptText.unknownTitle(),
            content = TransferPromptText.unknownText(prompt),
            actions = listOf("Add" to add, "No" to no),
        )
    }

    private fun Intent.putTransferIds(prompt: TransferPrompt) {
        putExtra(TransferActionReceiver.EXTRA_DEBIT_ID, prompt.debitId)
        putExtra(TransferActionReceiver.EXTRA_CREDIT_ID, prompt.creditId)
    }

    private fun actionIntent(
        notificationId: Int,
        index: Int,
        actionName: String,
        fill: Intent.() -> Unit,
    ): PendingIntent {
        val intent = Intent(context, TransferActionReceiver::class.java)
            .setAction(actionName)
            .putExtra(TransferActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            .apply(fill)
        return PendingIntent.getBroadcast(
            context,
            notificationId * 8 + index,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyTransferPrompt(
        notificationId: Int,
        title: String,
        content: String,
        actions: List<Pair<String, PendingIntent>>,
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DESTINATION, AppDestination.Transactions.route)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(CHANNEL_TRANSFERS, "A transfer needs your answer", pendingIntent))
        actions.forEach { (label, action) -> builder.addAction(0, label, action) }
        notificationManager.notify(notificationId, builder.build())
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Redacted version shown on a secure lock screen: no amounts, merchants or categories.
     */
    private fun buildPublicVersion(
        channelId: String,
        text: String,
        pendingIntent: PendingIntent,
    ): android.app.Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

    fun showDailyRecap(spentToday: Double, txCount: Int, remainingBuffer: Double) {
        if (!hasNotificationPermission()) return

        val currencyFormatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        val spentFormatted = currencyFormatter.format(spentToday)
        val bufferFormatted = currencyFormatter.format(remainingBuffer)

        val title = "Daily Spending Recap"
        val content = "Spent $spentFormatted across $txCount transaction(s) today. Remaining buffer: $bufferFormatted."

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DESTINATION, AppDestination.Home.route)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_DAILY_RECAP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DAILY_INSIGHTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(CHANNEL_DAILY_INSIGHTS, "Your daily recap is ready", pendingIntent))
            .build()

        notificationManager.notify(NOTIFICATION_ID_DAILY_RECAP, notification)
    }

    fun showBudgetWarning(category: String, spent: Double, limit: Double, percent: Int) {
        if (!hasNotificationPermission()) return

        val currencyFormatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        val spentFormatted = currencyFormatter.format(spent)
        val limitFormatted = currencyFormatter.format(limit)

        val title = "Budget Alert: $category ($percent% used)"
        val content = "You've spent $spentFormatted of your $limitFormatted monthly limit for $category."

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DESTINATION, AppDestination.BudgetHistory.route)
            putExtra(EXTRA_CATEGORY, category)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_BUDGET_WARNING + category.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(CHANNEL_BUDGET_ALERTS, "A budget needs your attention", pendingIntent))
            .build()

        val notificationId = NOTIFICATION_ID_BUDGET_BASE + (category.hashCode() and 0x7FFF)
        notificationManager.notify(notificationId, notification)
    }

    fun showBillReminder(merchant: String, amount: Double, dueDateFormatted: String) {
        if (!hasNotificationPermission()) return

        val currencyFormatter = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        val amountFormatted = currencyFormatter.format(amount)

        val title = "Upcoming Bill: $merchant"
        val content = "Bill payment of $amountFormatted is due on $dueDateFormatted."

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DESTINATION, AppDestination.Transactions.route)
            putExtra(EXTRA_MERCHANT, merchant)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_BILL_REMINDER + merchant.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGET_ALERTS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(buildPublicVersion(CHANNEL_BUDGET_ALERTS, "You have an upcoming bill", pendingIntent))
            .build()

        val notificationId = NOTIFICATION_ID_BILL_BASE + (merchant.hashCode() and 0x7FFF)
        notificationManager.notify(notificationId, notification)
    }

    companion object {
        const val CHANNEL_DAILY_INSIGHTS = "channel_daily_insights"
        const val CHANNEL_BUDGET_ALERTS = "channel_budget_alerts"
        const val CHANNEL_TRANSACTIONS = "channel_transactions"
        const val CHANNEL_TRANSFERS = "channel_transfers"

        const val EXTRA_DESTINATION = "extra_nav_destination"
        const val EXTRA_CATEGORY = "extra_nav_category"
        const val EXTRA_MERCHANT = "extra_nav_merchant"

        const val NOTIFICATION_ID_DAILY_RECAP = 1001
        const val NOTIFICATION_ID_BUDGET_BASE = 2000
        const val NOTIFICATION_ID_BILL_BASE = 3000
        const val NOTIFICATION_ID_TRANSFER_BASE = 400_000
        const val NOTIFICATION_ID_ACCOUNT_BASE = 500_000

        private const val REQUEST_CODE_DAILY_RECAP = 101
        private const val REQUEST_CODE_BUDGET_WARNING = 201
        private const val REQUEST_CODE_BILL_REMINDER = 301
    }
}
