package com.moneytracker.app.parser

/**
 * Pulls a bank/UPI transaction reference (UPI ref, RRN, UTR, IMPS id) out of an SMS or
 * notification body. Used to tell two genuine same-amount payments apart and to pair transfers.
 */
object TransactionReferenceExtractor {
    // The word boundary after the label stops "Reference" yielding "erence" and "refund" yielding a ref.
    // The optional "no" suffix sits before that boundary so "Refno", "RefNo:" and "Ref.No." still match.
    private val LABELLED_REF = Regex("""(?i)\b(?:upi\s*)?(?:ref(?:erence)?|rrn|utr)(?:\s*\.?\s*(?:no|num|number))?\b\.?[\s#:.\-]*([0-9a-z]{6,22})\b""")

    // Ledger formats such as UPI/P2A/103846333789/NAME or IMPS/412345678901/...
    private val SLASH_REF = Regex("""(?i)\b(?:upi|imps)/(?:[a-z0-9]{2,4}/)?([0-9]{6,22})(?![0-9a-z])""")

    fun extractReference(body: String?): String? {
        if (body.isNullOrBlank()) return null
        LABELLED_REF.findAll(body).map { it.groupValues[1] }
            .firstOrNull { ref -> ref.count(Char::isDigit) >= 6 }?.let { return it }
        return SLASH_REF.find(body)?.groupValues?.get(1)
    }
}
