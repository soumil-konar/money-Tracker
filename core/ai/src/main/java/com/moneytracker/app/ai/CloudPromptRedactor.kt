package com.moneytracker.app.ai

/**
 * Removes personal identifiers from message text before it is sent to cloud Gemini.
 *
 * Kept: transaction amount, direction words, merchant/payee names, dates. These are what the
 * cloud parser needs. Removed: account/card numbers, available balances, phone numbers,
 * long reference numbers, email addresses and phone-number-based UPI IDs. The on-device parser
 * still reads the original text, so account last-4 digits and balances are extracted locally.
 */
object CloudPromptRedactor {

    // "Avl bal Rs 45,200.00", "Available Balance: INR 1,234", "Bal ₹500", "balance is Rs.12.50"
    private val balance = Regex(
        """(?i)\b((?:avl\.?|avail(?:able)?\.?|clear|closing|total|curr(?:ent)?\.?)?\s*bal(?:ance)?\.?(?:\s+is)?\s*[:\-]?\s*(?:(?:rs\.?|inr|₹)\s*)?)[0-9][0-9,]*(?:\.[0-9]{1,2})?""",
    )

    // "A/c no. XX6942", "a/c *1234", "Card ending 1234", "card XX1234", "acct 123456789"
    private val accountReference = Regex(
        """(?i)\b(a/?c(?:count)?|acct|card)(\s*(?:no\.?|number|ending(?:\s+with)?|ending\s+in)?\s*[:\-]?\s*)[*xX•.\-]*\d{3,}""",
    )

    // Masked digits on their own: "XX6942", "xxxx1234", "**1234", "••1234"
    private val maskedDigits = Regex("""(?<![\w])[xX*•]{2,}\d{3,6}\b""")

    private val email = Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9\-]+(?:\.[A-Za-z0-9\-]+)+\b""")

    // UPI IDs whose handle part is a phone number, e.g. 9876543210@ybl. Merchant IDs stay.
    private val phoneUpiId = Regex("""\b\+?\d{10,12}@[A-Za-z][A-Za-z0-9]*\b""")

    // Indian mobile numbers: +91 98765 43210, 919951860002, 9876543210
    private val phone = Regex("""(?<![\d.,])(?:\+?91[\s\-]?)?[6-9]\d{4}[\s\-]?\d{5}(?![\d.,])""")

    // Remaining long digit runs (UPI RRNs, reference / customer IDs). Never preceded by a
    // currency marker, so large amounts written without commas are kept.
    private val longNumber = Regex("""(?<!(?:rs|inr|₹)\.?\s?)(?<![\d.,])\d{9,}(?![\d.,])""", RegexOption.IGNORE_CASE)

    fun redact(text: String): String {
        if (text.isBlank()) return text
        var out = text
        out = email.replace(out, "[email]")
        out = phoneUpiId.replace(out, "[upi-id]")
        out = balance.replace(out) { it.groupValues[1] + "[balance]" }
        out = accountReference.replace(out) { it.groupValues[1] + it.groupValues[2] + "[account]" }
        out = maskedDigits.replace(out, "[account]")
        out = phone.replace(out, "[phone]")
        out = longNumber.replace(out, "[ref]")
        return out
    }
}
