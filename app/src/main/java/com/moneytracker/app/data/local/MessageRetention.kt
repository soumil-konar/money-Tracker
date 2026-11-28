package com.moneytracker.app.data.local

import java.util.concurrent.TimeUnit

/**
 * How long the original SMS / email / notification text of a transaction is kept on this phone.
 * Only the text is removed; amount, merchant, category, account and date stay.
 */
enum class MessageRetention(val label: String, val days: Int?) {
    FOREVER("Forever", null),
    ONE_YEAR("1 year", 365),
    NINETY_DAYS("90 days", 90),
    ;

    /** Messages stored before this time are cleared, or null when nothing should be cleared. */
    fun cutoffMillis(nowMillis: Long): Long? =
        days?.let { nowMillis - TimeUnit.DAYS.toMillis(it.toLong()) }

    /** True when switching to [other] would delete text that is currently kept. */
    fun isShorterThan(other: MessageRetention): Boolean {
        val mine = days ?: Int.MAX_VALUE
        val theirs = other.days ?: Int.MAX_VALUE
        return mine < theirs
    }

    companion object {
        fun fromName(name: String?): MessageRetention =
            entries.firstOrNull { it.name == name } ?: FOREVER
    }
}
