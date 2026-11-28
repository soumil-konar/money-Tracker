package com.moneytracker.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.ui.haptics.LocalAppHaptics

/** A key on the amount keypad. */
sealed class AmountKey {
    data class Digit(val value: Int) : AmountKey()
    data object Decimal : AmountKey()
    data object Backspace : AmountKey()
    data object Clear : AmountKey()
}

private const val MAX_INTEGER_DIGITS = 9 // up to ₹99,99,99,999
private const val MAX_DECIMAL_DIGITS = 2

/**
 * Applies one key press to the raw amount string (digits and at most one '.').
 * Keeps at most 9 integer digits and 2 decimals, and drops a redundant leading zero.
 */
fun applyAmountKey(current: String, key: AmountKey): String {
    val raw = current.replace(",", "")
    return when (key) {
        AmountKey.Clear -> ""
        AmountKey.Backspace -> raw.dropLast(1)
        AmountKey.Decimal -> when {
            '.' in raw -> raw
            raw.isEmpty() -> "0."
            else -> "$raw."
        }
        is AmountKey.Digit -> {
            val digit = key.value.coerceIn(0, 9)
            val dot = raw.indexOf('.')
            when {
                dot >= 0 && raw.length - dot - 1 >= MAX_DECIMAL_DIGITS -> raw
                dot < 0 && raw == "0" -> digit.toString()
                dot < 0 && raw.length >= MAX_INTEGER_DIGITS -> raw
                else -> raw + digit
            }
        }
    }
}

/** Formats the raw amount with Indian digit grouping for display: "125000.5" -> "1,25,000.5". */
fun formatAmountForDisplay(raw: String): String {
    val clean = raw.replace(",", "")
    if (clean.isEmpty()) return "0"
    val integerPart = clean.substringBefore('.').ifEmpty { "0" }
    val grouped = if (integerPart.length <= 3) {
        integerPart
    } else {
        val lastThree = integerPart.takeLast(3)
        val rest = integerPart.dropLast(3)
        rest.reversed().chunked(2).joinToString(",").reversed() + "," + lastThree
    }
    return if ('.' in clean) grouped + "." + clean.substringAfter('.') else grouped
}

/**
 * Large amount display with a tactile keypad: each press gives a light haptic tick and a small
 * spring "bump" on the number. Long-press backspace clears the amount.
 */
@Composable
fun AmountKeypad(
    amount: String,
    onAmountChange: (String) -> Unit,
    direction: TransactionDirection,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val bump = remember { Animatable(1f) }
    LaunchedEffect(amount) {
        bump.snapTo(1.06f)
        bump.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
    }

    fun press(key: AmountKey) {
        val next = applyAmountKey(amount, key)
        if (next != amount.replace(",", "")) {
            haptics.tick()
            onAmountChange(next)
        }
    }

    val display = formatAmountForDisplay(amount)
    val sign = if (direction == TransactionDirection.CREDIT) "+" else "−"

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "$sign ₹$display",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = if (amount.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = bump.value
                    scaleY = bump.value
                }
                .semantics {
                    contentDescription = "Amount: rupees $display"
                    liveRegion = LiveRegionMode.Polite
                },
        )

        val rows = listOf(
            listOf(AmountKey.Digit(1), AmountKey.Digit(2), AmountKey.Digit(3)),
            listOf(AmountKey.Digit(4), AmountKey.Digit(5), AmountKey.Digit(6)),
            listOf(AmountKey.Digit(7), AmountKey.Digit(8), AmountKey.Digit(9)),
            listOf(AmountKey.Decimal, AmountKey.Digit(0), AmountKey.Backspace),
        )
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { key ->
                    KeypadButton(
                        key = key,
                        onPress = { press(key) },
                        onLongPress = if (key == AmountKey.Backspace) {
                            { press(AmountKey.Clear) }
                        } else {
                            null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadButton(
    key: AmountKey,
    onPress: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val description = when (key) {
        is AmountKey.Digit -> key.value.toString()
        AmountKey.Decimal -> "Decimal point"
        AmountKey.Backspace -> "Delete. Long press to clear"
        AmountKey.Clear -> "Clear"
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onPress, onLongClick = onLongPress)
            .semantics {
                role = Role.Button
                contentDescription = description
            },
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 14.dp)) {
            when (key) {
                is AmountKey.Digit -> Text(key.value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                AmountKey.Decimal -> Text(".", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                AmountKey.Backspace, AmountKey.Clear -> Icon(Icons.AutoMirrored.Outlined.Backspace, contentDescription = null)
            }
        }
    }
}
