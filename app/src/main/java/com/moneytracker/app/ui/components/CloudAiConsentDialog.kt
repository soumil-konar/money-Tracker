package com.moneytracker.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * One-time consent before any message text is sent to Google's Gemini API.
 * Accept turns cloud AI on; "Keep on-device" switches to On-Device Only.
 * Dismissing (back / tap outside) decides nothing; cloud AI stays paused.
 */
@Composable
fun CloudAiConsentDialog(
    onAccept: () -> Unit,
    onKeepOnDevice: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CloudUpload, contentDescription = null) },
        title = { Text("Send messages to Google for AI?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "With cloud AI on, Money Tracker sends this to Google's Gemini API using your own API key:",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "• The text of bank, UPI and Gmail alerts it reads\n" +
                        "• Your questions to the spending assistant, with matching transactions (merchant, amount, date, category, notes)\n" +
                        "• This month's spending summary for insights",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Removed first: account and card numbers, available balances, phone numbers, email addresses, phone-number UPI IDs and reference numbers.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "On Google AI Studio's free tier, Google may use submitted content to improve its products, and people may review it. You can withdraw consent at any time in Settings > AI.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) { Text("Allow cloud AI") }
        },
        dismissButton = {
            TextButton(onClick = onKeepOnDevice) { Text("Keep on-device") }
        },
    )
}
