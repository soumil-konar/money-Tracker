package com.moneytracker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.db.TransactionRecord
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.ui.asDateTime
import com.moneytracker.app.ui.haptics.LocalAppHaptics

/** Where a transaction came from, inferred from its stored sender and message. */
internal enum class TransactionSource(val label: String, val icon: ImageVector) {
    SMS("Bank SMS", Icons.Outlined.Sms),
    EMAIL("Email alert", Icons.Outlined.Email),
    NOTIFICATION("App notification", Icons.Outlined.NotificationsActive),
    MANUAL("Added by you", Icons.Outlined.EditNote),
}

private val dltSender = Regex("""^[A-Z]{2}-[A-Z0-9]{3,9}(?:-[A-Z])?$""")
private val bareSender = Regex("""^[A-Z0-9]{5,9}$""")

internal fun inferTransactionSource(sender: String, body: String?): TransactionSource {
    if (body.isNullOrBlank()) return TransactionSource.MANUAL
    val clean = sender.trim()
    return when {
        dltSender.matches(clean) || (bareSender.matches(clean) && clean.any { it.isLetter() }) -> TransactionSource.SMS
        "@" in clean || clean.equals("Gmail", ignoreCase = true) -> TransactionSource.EMAIL
        else -> TransactionSource.NOTIFICATION
    }
}

/**
 * Proof-first transaction detail: what it was, and the exact message it came from.
 * Opens on tap from Home, Transactions and Budget history; Edit opens the existing editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailSheet(
    transaction: TransactionRecord,
    onEdit: () -> Unit,
    onApplyCategoryToMerchant: () -> Unit,
    onKeepReview: () -> Unit,
    onClose: () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val source = inferTransactionSource(transaction.sourceSender, transaction.smsBody)

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Brand avatar, merchant and signed amount, same look as the list row.
            TransactionItem(transaction = transaction)

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DetailRow("When", transaction.occurredAtMillis.asDateTime())
                    DetailRow("Category", transaction.category.label)
                    DetailRow("Account", transaction.accountName ?: "Not linked")
                    DetailRow(
                        "Status",
                        if (transaction.status == TransactionStatus.REVIEW) "Needs a look" else "In your ledger",
                    )
                    if (!transaction.countsTowardBudget) DetailRow("Budget", "Not counted")
                    transaction.note?.takeIf { it.isNotBlank() }?.let { DetailRow("Note", it) }
                }
            }

            // Source: the verbatim message is the proof behind the numbers above.
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = source.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = if (source == TransactionSource.MANUAL) source.label else "${source.label} • ${transaction.sourceSender}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    transaction.smsBody?.takeIf { it.isNotBlank() }?.let { body ->
                        SelectionContainer {
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (transaction.status == TransactionStatus.REVIEW) {
                Button(
                    onClick = {
                        haptics.sweetImpact()
                        onKeepReview()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Keep in ledger") }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        haptics.click()
                        onApplyCategoryToMerchant()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Use ${transaction.category.label} for all ${transaction.merchant}", maxLines = 2)
                }
                Button(
                    onClick = {
                        haptics.click()
                        onEdit()
                    },
                ) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("Edit")
                }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.35f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.65f),
        )
    }
}
