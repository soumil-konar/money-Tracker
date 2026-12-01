package com.moneytracker.app.domain.usecase

import com.moneytracker.app.data.model.AccountKind

/**
 * The user's own side of a message: the account money was sent from, or the account that
 * received it. The other party's account is never returned.
 */
internal object UnknownAccountRules {
    fun ownSide(kind: AccountKind, bankLastFour: String?, cardLastFour: String?): Pair<AccountKind, String>? = when (kind) {
        AccountKind.CARD -> normalize(cardLastFour)?.let { AccountKind.CARD to it }
        AccountKind.BANK, AccountKind.UPI -> normalize(bankLastFour)?.let { AccountKind.BANK to it }
        else -> null
    }

    private fun normalize(value: String?): String? =
        value?.filter(Char::isDigit)?.takeLast(4)?.takeIf { it.length == 4 }
}
