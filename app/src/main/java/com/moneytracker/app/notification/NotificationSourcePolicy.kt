package com.moneytracker.app.notification

import com.moneytracker.app.bank.BankDetector
import com.moneytracker.app.data.local.NotificationPreferences
import java.util.Locale

/**
 * Decides which apps' notifications may enter the ingestion pipeline.
 *
 * Only known payment apps, bank apps, Gmail, SMS apps (for business senders only) and apps the
 * user has explicitly allowed are processed. Everything else, such as WhatsApp or Telegram chats
 * that mention money, is dropped before any parsing or AI call.
 */
object NotificationSourcePolicy {

    enum class Source {
        GMAIL,
        PAYMENT_APP,
        BANK_APP,
        SMS_APP,
        USER_ALLOWED,
        UNLISTED,
    }

    /** Default SMS apps. Their notifications are accepted only when the sender looks like a business. */
    val SMS_APP_PACKAGES = setOf(
        "com.google.android.apps.messaging", // Google Messages
        "com.samsung.android.messaging", // Samsung Messages
        "com.android.mms", // AOSP / Xiaomi / many OEM SMS apps
        "com.android.messaging", // AOSP Messaging
        "com.oneplus.mms", // OnePlus Messages
        "com.truecaller", // Truecaller SMS
    )

    /** Indian DLT sender headers such as "AD-HDFCBK", "VM-SBIUPI-S" or a bare "HDFCBK". */
    private val dltHeaderWithPrefix = Regex("""^[A-Z]{2}-[A-Z0-9]{3,9}(?:-[A-Z])?$""")
    private val bareHeader = Regex("""^[A-Z0-9]{5,9}$""")

    private val moneyIndicators = listOf("₹", "rs.", "inr", "rs ")
    private val compactAmount = Regex("""\b(?:rs|inr)\d""")
    private val transactionVerbs = listOf(
        "debited", "credited", "spent", "paid", "withdrawn", "received", "deducted",
        "sent", "transferred", "successful", "purchase", "bill payment", "vpa",
    )

    fun classify(packageName: String, userAllowedPackages: Set<String>): Source = when {
        packageName == NotificationPreferences.PACKAGE_GMAIL -> Source.GMAIL
        packageName in NotificationPreferences.PAYMENT_APP_PACKAGES -> Source.PAYMENT_APP
        packageName in NotificationPreferences.BANK_APP_PACKAGES -> Source.BANK_APP
        packageName in SMS_APP_PACKAGES -> Source.SMS_APP
        packageName in userAllowedPackages -> Source.USER_ALLOWED
        else -> Source.UNLISTED
    }

    /**
     * True when an SMS-app notification title is a business sender (DLT header or a known bank),
     * not a personal contact name or phone number.
     */
    fun looksLikeBusinessSender(title: String): Boolean {
        val clean = title.trim()
        if (clean.isEmpty()) return false
        if (dltHeaderWithPrefix.matches(clean)) return true
        if (bareHeader.matches(clean) && clean.any { it.isLetter() }) return true
        // Verified-business names such as "HDFC Bank" or "SBI Card". Requiring "bank"/"card" keeps
        // contact names like "Bobby" or "Yesha" (which contain bank codes) from passing.
        val lower = clean.lowercase(Locale.ROOT)
        val namesBankOrCard = "bank" in lower || "card" in lower
        return namesBankOrCard && BankDetector.resolveBankInstitution(clean) != null
    }

    /** Cheap check used to suggest unlisted apps to the user. Never stores the text itself. */
    fun looksLikeMoneyAlert(text: String): Boolean {
        val lower = text.lowercase(Locale.getDefault())
        return hasMoneyIndicator(text) && transactionVerbs.any { it in lower }
    }

    /** True for "₹", "Rs.", "Rs ", "INR", and amounts glued to the currency such as "Rs500" or "INR500". */
    fun hasMoneyIndicator(text: String): Boolean {
        val lower = text.lowercase(Locale.getDefault())
        return moneyIndicators.any { it in lower } || compactAmount.containsMatchIn(lower)
    }
}
