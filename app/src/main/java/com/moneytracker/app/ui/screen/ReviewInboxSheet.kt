package com.moneytracker.app.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.db.TransactionRecord
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.ui.asCurrency
import com.moneytracker.app.ui.asDateTime
import com.moneytracker.app.ui.haptics.LocalAppHaptics

/** Home chip that opens the review inbox. Shown only when something needs a look. */
@Composable
fun ReviewInboxChip(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    AssistChip(
        onClick = {
            haptics.click()
            onClick()
        },
        label = { Text(if (count == 1) "1 transaction needs a look" else "$count transactions need a look") },
        leadingIcon = {
            Icon(Icons.Outlined.Inbox, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
        },
        modifier = modifier,
    )
}

/**
 * "Needs a look" inbox for auto-captured transactions the parser wasn't sure about.
 * Swipe right or tap Keep to add it to the ledger; swipe left or tap Dismiss to remove it
 * (the caller shows an Undo snackbar). Each card shows the original message as proof.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewInboxSheet(
    transactions: List<TransactionRecord>,
    onKeep: (TransactionRecord) -> Unit,
    onDismissTransaction: (TransactionRecord) -> Unit,
    onEdit: (TransactionRecord) -> Unit,
    onClose: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheetState,
    ) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = "Needs a look",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "These were captured automatically but weren't certain. Swipe right to keep, left to dismiss.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.size(12.dp))

            if (transactions.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "All caught up. Nothing needs a look.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(transactions, key = { it.id }) { tx ->
                        SwipeableReviewCard(
                            transaction = tx,
                            onKeep = { onKeep(tx) },
                            onDismiss = { onDismissTransaction(tx) },
                            onEdit = { onEdit(tx) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableReviewCard(
    transaction: TransactionRecord,
    onKeep: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
) {
    val haptics = LocalAppHaptics.current
    // confirmValueChange can fire more than once per swipe; act only on the first.
    var isHandled by remember(transaction.id) { mutableStateOf(false) }
    val keep = {
        if (!isHandled) {
            isHandled = true
            haptics.sweetImpact()
            onKeep()
        }
    }
    val dismiss = {
        if (!isHandled) {
            isHandled = true
            haptics.tick()
            onDismiss()
        }
    }
    val swipeState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> { keep(); true }
                SwipeToDismissBoxValue.EndToStart -> { dismiss(); true }
                SwipeToDismissBoxValue.Settled -> false
            }
        },
    )

    SwipeToDismissBox(
        state = swipeState,
        backgroundContent = {
            val isKeep = swipeState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        color = if (isKeep) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(20.dp),
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (isKeep) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Icon(
                    imageVector = if (isKeep) Icons.Outlined.Check else Icons.Outlined.Close,
                    contentDescription = null,
                    tint = if (isKeep) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
        modifier = Modifier.semantics {
            customActions = listOf(
                CustomAccessibilityAction("Keep") { keep(); true },
                CustomAccessibilityAction("Dismiss") { dismiss(); true },
                CustomAccessibilityAction("Edit") { onEdit(); true },
            )
        },
    ) {
        ReviewCard(transaction = transaction, onKeep = keep, onDismiss = dismiss, onEdit = onEdit)
    }
}

@Composable
private fun ReviewCard(
    transaction: TransactionRecord,
    onKeep: () -> Unit,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
) {
    val isCredit = transaction.direction == TransactionDirection.CREDIT
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = transaction.merchant,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            transaction.occurredAtMillis.asDateTime(),
                            transaction.accountName,
                            transaction.category.label,
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = (if (isCredit) "+" else "−") + transaction.amount.asCurrency(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isCredit) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                )
            }

            transaction.smsBody?.takeIf { it.isNotBlank() }?.let { body ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp)) {
                        Text(
                            text = "From ${transaction.sourceSender}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = body,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onEdit) { Text("Edit") }
                OutlinedButton(onClick = onDismiss) { Text("Dismiss") }
                FilledTonalButton(onClick = onKeep) { Text("Keep") }
            }
        }
    }
}
