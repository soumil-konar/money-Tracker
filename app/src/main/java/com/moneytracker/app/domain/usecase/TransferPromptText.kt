package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionDirection
import java.text.NumberFormat
import java.util.Locale

/** Notification texts for transfer and unknown-account prompts. */
internal object TransferPromptText {
    fun accountLabel(account: AccountEntity): String {
        val lastFour = account.lastFourDigits?.takeIf { it.isNotBlank() } ?: return account.name
        val institution = account.institutionName?.trim()?.removeSuffix(" Bank")?.takeIf { it.isNotBlank() }
        return if (institution != null) "$institution ••$lastFour" else "••$lastFour"
    }

    fun formatAmount(amount: Double): String {
        val format = NumberFormat.getCurrencyInstance(Locale("en", "IN"))
        if (amount % 1.0 == 0.0) {
            format.maximumFractionDigits = 0
            format.minimumFractionDigits = 0
        }
        return format.format(amount)
    }

    fun askTitle(): String = "Transfer between your accounts?"

    fun askText(p: TransferPrompt): String =
        "${formatAmount(p.amount)} from ${p.fromLabel} to ${p.toLabel}. Is this a transfer?"

    fun linkedTitle(): String = "Marked as a transfer"

    fun linkedText(p: TransferPrompt): String =
        "${formatAmount(p.amount)} from ${p.fromLabel} to ${p.toLabel} is now a transfer and is not counted as spending."

    fun unknownTitle(): String = "Account not in the app"

    fun unknownText(p: UnknownAccountPrompt): String {
        val amount = formatAmount(p.amount)
        val masked = "••${p.lastFour}"
        val what = when {
            p.direction == TransactionDirection.CREDIT -> "$amount was received in $masked"
            p.kind == AccountKind.CARD -> "$amount was spent on card $masked"
            else -> "$amount was sent from $masked"
        }
        return "$what, which is not in the app. Add it as $masked?"
    }
}
