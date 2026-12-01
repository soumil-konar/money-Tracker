package com.moneytracker.app.domain.usecase

import java.util.Locale

/**
 * Pure rules used by [IngestTransactionUseCase] when deciding whether an incoming message is a
 * copy of an existing transaction, and which account the merged row keeps.
 */
internal object DuplicateMatchRules {
    // DLT header such as AD-HDFCBK or JM-HDFCBK-S (same shape as NotificationSourcePolicy).
    private val dltHeader = Regex("""^[A-Z]{2}-([A-Z0-9]{3,9})(?:-[A-Z])?$""")

    fun senderKey(sender: String): String {
        val normalized = sender.trim().uppercase(Locale.ROOT)
        return dltHeader.matchEntire(normalized)?.groupValues?.get(1) ?: normalized
    }

    fun merchantsCompatible(a: String, b: String): Boolean =
        a.equals(b, true) || a.contains(b, true) || b.contains(a, true)

    /**
     * Same-day fallback: only a copy from a different source (Gmail, UPI app, bank app vs SMS)
     * may merge. Two messages from the same sender are two genuine payments.
     */
    fun isSameDayFallbackMatch(
        candidateMerchant: String,
        candidateSender: String,
        incomingMerchant: String,
        incomingSender: String,
    ): Boolean =
        merchantsCompatible(candidateMerchant, incomingMerchant) &&
            senderKey(candidateSender) != senderKey(incomingSender)

    /** A guessed incoming account (no last-4, no institution) never replaces an existing one. */
    fun mergedAccountId(
        existingAccountId: Long?,
        incomingAccountId: Long?,
        incomingAccountIsExplicit: Boolean,
    ): Long? {
        if (existingAccountId == null) return incomingAccountId
        if (incomingAccountId == null) return existingAccountId
        return if (incomingAccountIsExplicit) incomingAccountId else existingAccountId
    }

    enum class SweepDelete { INCOMING, EXISTING, NONE }

    /** The sweep never deletes a row that is linked as a transfer leg, so links never dangle. */
    fun sweepDelete(existingLinked: Boolean, incomingLinked: Boolean): SweepDelete = when {
        existingLinked && incomingLinked -> SweepDelete.NONE
        incomingLinked -> SweepDelete.EXISTING
        else -> SweepDelete.INCOMING
    }
}
