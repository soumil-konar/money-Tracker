package com.moneytracker.app.ui.screen.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.local.MessageRetention
import com.moneytracker.app.ui.components.SectionCard
import com.moneytracker.app.ui.haptics.LocalAppHaptics

/**
 * Opt-in control for how long the original message text of each transaction stays on this
 * phone. Default is Forever. Choosing a shorter period asks for confirmation first, because the
 * removal is permanent.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageRetentionSection(
    retention: MessageRetention,
    onSelect: (MessageRetention) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    var pending by remember { mutableStateOf<MessageRetention?>(null) }

    SectionCard(
        title = "Original messages",
        subtitle = "How long to keep the SMS, email or notification text behind each transaction",
        modifier = modifier,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MessageRetention.entries.forEach { option ->
                    FilterChip(
                        selected = retention == option,
                        onClick = {
                            haptics.selection()
                            if (option.isShorterThan(retention)) pending = option else onSelect(option)
                        },
                        label = { Text(option.label) },
                    )
                }
            }
            Text(
                text = "Only the message text is removed. Amount, merchant, category, account and date stay. " +
                    "Without the text, older transactions show no proof of where they came from, and " +
                    "searching by message wording won't find them. Existing backups are not changed.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    pending?.let { choice ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Delete older message text?") },
            text = {
                Text(
                    "The original text of transactions saved more than ${choice.label} ago will be " +
                        "permanently deleted from this phone, and new ones will be removed after " +
                        "${choice.label}. This can't be undone. Items still waiting for review keep their text.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    haptics.warning()
                    onSelect(choice)
                    pending = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text("Keep everything") }
            },
        )
    }
}
