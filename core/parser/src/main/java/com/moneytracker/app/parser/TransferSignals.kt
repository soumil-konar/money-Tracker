package com.moneytracker.app.parser

import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection

/**
 * Text signals shared by the parser and transfer pairing: self-transfer phrases, wallet top-ups,
 * refunds and reversals, payment channels and masked account numbers.
 */
object TransferSignals {
    val selfTransferKeywords = listOf(
        "to self",
        "to own account",
        "from own account",
        "self transfer",
        "funds transfer to self",
        "transfer to own",
    )

    val walletTopUpPhrases = listOf(
        "wallet topup",
        "wallet top-up",
        "wallet top up",
        "added to wallet",
        "loaded to wallet",
        "added to your wallet",
        "add money to wallet",
        "added to paytm wallet",
        "added to your paytm wallet",
        "added to amazon pay balance",
        "amazon pay balance top",
    )

    private val refundWords = listOf("refund", "revers", "failed")
    private val channelWords = listOf("upi", "imps", "neft", "rtgs", "trf")
    private val slowChannelWords = listOf("neft", "rtgs", "cheque", "chq", "clearing")
    private val maskedLastFourRegex = Regex("""(?i)(?:[x*•]{2,}|\.{2,})[x*•.]*(\d{4})(?!\d)""")

    data class WalletProvider(val keyword: String, val accountName: String)

    private val walletProviders = listOf(
        WalletProvider("amazon pay", "Amazon Pay Wallet"),
        WalletProvider("paytm", "Paytm Wallet"),
        WalletProvider("mobikwik", "MobiKwik Wallet"),
        WalletProvider("freecharge", "Freecharge Wallet"),
        WalletProvider("phonepe", "PhonePe Wallet"),
    )

    fun hasSelfTransferKeyword(text: String): Boolean {
        val lower = text.lowercase()
        return selfTransferKeywords.any(lower::contains)
    }

    fun isWalletTopUp(text: String): Boolean {
        val lower = text.lowercase()
        return walletTopUpPhrases.any(lower::contains)
    }

    fun isRefundOrReversal(text: String): Boolean {
        val lower = text.lowercase()
        return refundWords.any(lower::contains)
    }

    fun hasChannelWord(text: String): Boolean {
        val lower = text.lowercase()
        return channelWords.any(lower::contains)
    }

    fun isSlowChannel(text: String): Boolean {
        val lower = text.lowercase()
        return slowChannelWords.any(lower::contains)
    }

    fun maskedLastFours(text: String): Set<String> {
        return maskedLastFourRegex.findAll(text).map { it.groupValues[1] }.toSet()
    }

    fun walletProvider(text: String): WalletProvider? {
        val lower = text.lowercase()
        return walletProviders.firstOrNull { lower.contains(it.keyword) }
    }

    /** A DEBIT that would be TRANSFER only because of channel words is a payment to another person. */
    fun peerPaymentCategory(
        category: TransactionCategory,
        direction: TransactionDirection?,
        isCardBillPayment: Boolean,
        text: String,
    ): TransactionCategory {
        return if (
            direction == TransactionDirection.DEBIT &&
            category == TransactionCategory.TRANSFER &&
            !isCardBillPayment &&
            !hasSelfTransferKeyword(text) &&
            !isWalletTopUp(text)
        ) {
            TransactionCategory.PAYMENTS_TO_PEOPLE
        } else {
            category
        }
    }

    /** The bank debit of a wallet top-up stays on the bank even though its text says "wallet". */
    fun topUpSourceKind(
        kind: AccountKind,
        direction: TransactionDirection?,
        isWalletTopUp: Boolean,
        hasBankEvidence: Boolean,
    ): AccountKind {
        return if (isWalletTopUp && direction == TransactionDirection.DEBIT && kind == AccountKind.WALLET && hasBankEvidence) {
            AccountKind.BANK
        } else {
            kind
        }
    }
}
