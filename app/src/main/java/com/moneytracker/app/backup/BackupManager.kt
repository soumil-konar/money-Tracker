package com.moneytracker.app.backup

import android.os.Build
import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.db.BudgetEntity
import com.moneytracker.app.data.db.FinanceDatabase
import com.moneytracker.app.data.db.ScheduledTransactionEntity
import com.moneytracker.app.data.db.SubscriptionEntity
import com.moneytracker.app.data.db.TransactionEntity
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.CardType
import com.moneytracker.app.data.model.ScheduledTransactionKind
import com.moneytracker.app.data.model.SubscriptionState
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

sealed class BackupRestoreResult {
    data class Success(
        val accountsCount: Int,
        val transactionsCount: Int,
        val budgetsCount: Int,
        val subscriptionsCount: Int,
    ) : BackupRestoreResult()

    data class Error(val message: String) : BackupRestoreResult()
}

object BackupManager {

    private val MAGIC_BYTES = byteArrayOf('M'.code.toByte(), 'T'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())

    /** v1: magic | 1 | salt | iv | ciphertext, fixed 10,000 PBKDF2 iterations. Read-only. */
    private const val FORMAT_V1: Byte = 1

    /**
     * v2: magic | 2 | iterations (int32) | salt | iv | ciphertext. The whole header is bound to
     * the ciphertext as GCM associated data, so the iteration count can't be altered.
     */
    private const val FORMAT_V2: Byte = 2

    private const val SALT_SIZE_BYTES = 16
    private const val IV_SIZE_BYTES = 12
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_TAG_BYTES = GCM_TAG_LENGTH_BITS / 8
    private const val KEY_LENGTH_BITS = 256
    private const val LEGACY_V1_ITERATIONS = 10_000

    /** OWASP 2023 guidance for PBKDF2-HMAC-SHA256. */
    const val PBKDF2_ITERATIONS = 600_000

    // Bounds accepted when reading a v2 header (guards against tampered or absurd values).
    private const val MIN_V2_ITERATIONS = 100_000
    private const val MAX_V2_ITERATIONS = 10_000_000

    /** Minimum passphrase length for new backups. Older backups with shorter ones still restore. */
    const val MIN_PASSPHRASE_LENGTH = 10

    private fun deriveKey(passphrase: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val chars = passphrase.toCharArray()
        val keySpec = PBEKeySpec(chars, salt, iterations, KEY_LENGTH_BITS)
        try {
            val keyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return SecretKeySpec(keyFactory.generateSecret(keySpec).encoded, "AES")
        } finally {
            keySpec.clearPassword()
            chars.fill('\u0000')
        }
    }

    /**
     * Encrypts plaintext bytes (format v2) using AES-256-GCM and PBKDF2WithHmacSHA256.
     * CPU-heavy: call from a background dispatcher.
     */
    fun encryptData(plaintext: ByteArray, passphrase: String): ByteArray =
        encryptData(plaintext, passphrase, PBKDF2_ITERATIONS)

    internal fun encryptData(plaintext: ByteArray, passphrase: String, iterations: Int): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_SIZE_BYTES).also { random.nextBytes(it) }

        val header = ByteBuffer.allocate(MAGIC_BYTES.size + 1 + Int.SIZE_BYTES + SALT_SIZE_BYTES + IV_SIZE_BYTES)
            .put(MAGIC_BYTES)
            .put(FORMAT_V2)
            .putInt(iterations)
            .put(salt)
            .put(iv)
            .array()

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(plaintext)

        return header + ciphertext
    }

    /**
     * Decrypts a backup in format v1 or v2. CPU-heavy: call from a background dispatcher.
     */
    fun decryptData(encryptedBytes: ByteArray, passphrase: String): ByteArray {
        val v1HeaderSize = MAGIC_BYTES.size + 1 + SALT_SIZE_BYTES + IV_SIZE_BYTES
        if (encryptedBytes.size < v1HeaderSize + GCM_TAG_BYTES) {
            throw IllegalArgumentException("Corrupt backup file: size too small.")
        }

        val buffer = ByteBuffer.wrap(encryptedBytes)
        val magic = ByteArray(MAGIC_BYTES.size)
        buffer.get(magic)
        if (!magic.contentEquals(MAGIC_BYTES)) {
            throw IllegalArgumentException("Invalid backup file: header magic mismatch.")
        }

        val version = buffer.get()
        val iterations = when (version) {
            FORMAT_V1 -> LEGACY_V1_ITERATIONS
            FORMAT_V2 -> {
                if (encryptedBytes.size < v1HeaderSize + Int.SIZE_BYTES + GCM_TAG_BYTES) {
                    throw IllegalArgumentException("Corrupt backup file: size too small.")
                }
                buffer.getInt().also {
                    if (it !in MIN_V2_ITERATIONS..MAX_V2_ITERATIONS) {
                        throw IllegalArgumentException("Corrupt backup file: invalid key derivation settings.")
                    }
                }
            }
            else -> throw IllegalArgumentException("Unsupported backup format version: $version.")
        }

        val salt = ByteArray(SALT_SIZE_BYTES).also { buffer.get(it) }
        val iv = ByteArray(IV_SIZE_BYTES).also { buffer.get(it) }
        val headerSize = buffer.position()
        val ciphertext = ByteArray(buffer.remaining()).also { buffer.get(it) }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
        if (version == FORMAT_V2) {
            cipher.updateAAD(encryptedBytes, 0, headerSize)
        }
        return cipher.doFinal(ciphertext)
    }

    /**
     * Serializes database tables into an encrypted backup payload.
     */
    suspend fun createEncryptedBackup(
        accountDao: com.moneytracker.app.data.db.AccountDao,
        transactionDao: com.moneytracker.app.data.db.TransactionDao,
        budgetDao: com.moneytracker.app.data.db.BudgetDao,
        subscriptionDao: com.moneytracker.app.data.db.SubscriptionDao,
        passphrase: String,
    ): ByteArray {
        val rootJson = JSONObject()

        val metaJson = JSONObject().apply {
            put("app", "MoneyTracker")
            put("schemaVersion", 1)
            put("exportTimestamp", System.currentTimeMillis())
            put("device", Build.MODEL ?: "Android")
        }
        rootJson.put("metadata", metaJson)

        // 1. Accounts
        val accounts = accountDao.getAccounts()
        val accountsArray = JSONArray()
        for (acc in accounts) {
            accountsArray.put(JSONObject().apply {
                put("id", acc.id)
                put("name", acc.name)
                put("kind", acc.kind.name)
                put("institutionName", acc.institutionName)
                put("cardType", acc.cardType?.name)
                put("lastFourDigits", acc.lastFourDigits)
                put("isRupayCreditCard", acc.isRupayCreditCard)
                put("isSystemGenerated", acc.isSystemGenerated)
                put("currentBalance", acc.currentBalance)
                put("balanceUpdatedAtMillis", acc.balanceUpdatedAtMillis)
                put("balanceProofSnippet", acc.balanceProofSnippet)
                put("balanceProofSource", acc.balanceProofSource)
                put("isBalanceVerified", acc.isBalanceVerified)
            })
        }
        rootJson.put("accounts", accountsArray)

        // 2. Transactions
        val transactions = transactionDao.getAllTransactions()
        val txsArray = JSONArray()
        for (tx in transactions) {
            txsArray.put(JSONObject().apply {
                put("id", tx.id)
                put("amount", tx.amount)
                put("direction", tx.direction.name)
                put("occurredAtMillis", tx.occurredAtMillis)
                put("merchant", tx.merchant)
                put("category", tx.category.name)
                put("accountId", tx.accountId)
                put("sourceSender", tx.sourceSender)
                put("smsBody", tx.smsBody)
                put("confidence", tx.confidence)
                put("fingerprint", tx.fingerprint)
                put("status", tx.status.name)
                put("note", tx.note)
                put("countsTowardBudget", tx.countsTowardBudget)
                put("availableBalance", tx.availableBalance)
                put("createdAtMillis", tx.createdAtMillis)
                put("transferGroupId", tx.transferGroupId)
                put("transferState", tx.transferState.name)
                put("transferKind", tx.transferKind.name)
                put("counterpartyAccountId", tx.counterpartyAccountId)
            })
        }
        rootJson.put("transactions", txsArray)

        // 3. Budgets
        val budgets = budgetDao.getAll()
        val budgetsArray = JSONArray()
        for (b in budgets) {
            budgetsArray.put(JSONObject().apply {
                put("id", b.id)
                put("monthKey", b.monthKey)
                put("category", b.category?.name)
                put("amountLimit", b.amountLimit)
            })
        }
        rootJson.put("budgets", budgetsArray)

        // 4. Subscriptions
        val subscriptions = subscriptionDao.getAll()
        val subsArray = JSONArray()
        for (s in subscriptions) {
            subsArray.put(JSONObject().apply {
                put("id", s.id)
                put("merchant", s.merchant)
                put("amount", s.amount)
                put("billingCycleDays", s.billingCycleDays)
                put("nextDueAtMillis", s.nextDueAtMillis)
                put("accountId", s.accountId)
                put("state", s.state.name)
            })
        }
        rootJson.put("subscriptions", subsArray)

        val plaintextBytes = rootJson.toString().toByteArray(Charsets.UTF_8)
        // Key derivation takes ~1s on purpose; keep it off the main thread.
        return withContext(Dispatchers.Default) { encryptData(plaintextBytes, passphrase) }
    }

    /**
     * Decrypts and restores records into the local database, preserving relational integrity.
     */
    suspend fun restoreEncryptedBackup(
        backupBytes: ByteArray,
        passphrase: String,
        accountDao: com.moneytracker.app.data.db.AccountDao,
        transactionDao: com.moneytracker.app.data.db.TransactionDao,
        budgetDao: com.moneytracker.app.data.db.BudgetDao,
        subscriptionDao: com.moneytracker.app.data.db.SubscriptionDao,
    ): BackupRestoreResult {
        val decryptedBytes = try {
            withContext(Dispatchers.Default) { decryptData(backupBytes, passphrase) }
        } catch (e: GeneralSecurityException) {
            return BackupRestoreResult.Error("Incorrect passphrase or corrupted backup payload.")
        } catch (e: Exception) {
            return BackupRestoreResult.Error(e.message ?: "Failed to decrypt backup.")
        }

        val json = try {
            JSONObject(String(decryptedBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            return BackupRestoreResult.Error("Invalid backup JSON payload.")
        }

        val accountIdMap = mutableMapOf<Long, Long>()
        var accountsRestored = 0
        var txsRestored = 0
        var budgetsRestored = 0
        var subsRestored = 0

        // 1. Restore Accounts
        val existingAccounts = accountDao.getAccounts()
        val accountsArray = json.optJSONArray("accounts") ?: JSONArray()
        for (i in 0 until accountsArray.length()) {
            val accJson = accountsArray.getJSONObject(i)
            val oldId = accJson.getLong("id")
            val name = accJson.getString("name")
            val kind = AccountKind.valueOf(accJson.getString("kind"))
            val lastFour = if (accJson.has("lastFourDigits") && !accJson.isNull("lastFourDigits")) accJson.getString("lastFourDigits") else null

            // Check if matching account already exists locally
            val matched = existingAccounts.firstOrNull {
                it.kind == kind && it.name.equals(name, ignoreCase = true) &&
                    (lastFour == null || it.lastFourDigits == lastFour)
            }

            if (matched != null) {
                accountIdMap[oldId] = matched.id
            } else {
                val newAccount = AccountEntity(
                    name = name,
                    kind = kind,
                    institutionName = if (accJson.has("institutionName") && !accJson.isNull("institutionName")) accJson.getString("institutionName") else null,
                    cardType = if (accJson.has("cardType") && !accJson.isNull("cardType")) CardType.valueOf(accJson.getString("cardType")) else null,
                    lastFourDigits = lastFour,
                    isRupayCreditCard = accJson.optBoolean("isRupayCreditCard", false),
                    isSystemGenerated = accJson.optBoolean("isSystemGenerated", false),
                    currentBalance = accJson.optDouble("currentBalance", 0.0),
                    balanceUpdatedAtMillis = if (accJson.has("balanceUpdatedAtMillis") && !accJson.isNull("balanceUpdatedAtMillis")) accJson.getLong("balanceUpdatedAtMillis") else null,
                    balanceProofSnippet = if (accJson.has("balanceProofSnippet") && !accJson.isNull("balanceProofSnippet")) accJson.getString("balanceProofSnippet") else null,
                    balanceProofSource = if (accJson.has("balanceProofSource") && !accJson.isNull("balanceProofSource")) accJson.getString("balanceProofSource") else null,
                    isBalanceVerified = accJson.optBoolean("isBalanceVerified", false),
                )
                val newId = accountDao.insert(newAccount)
                if (newId != -1L) {
                    accountIdMap[oldId] = newId
                    accountsRestored++
                }
            }
        }

        // 2. Restore Transactions
        val txsArray = json.optJSONArray("transactions") ?: JSONArray()
        for (i in 0 until txsArray.length()) {
            val txJson = txsArray.getJSONObject(i)
            val fingerprint = txJson.getString("fingerprint")
            if (transactionDao.fingerprintExists(fingerprint)) continue

            val oldAccountId = if (txJson.has("accountId") && !txJson.isNull("accountId")) txJson.getLong("accountId") else null
            val remappedAccountId = oldAccountId?.let { accountIdMap[it] ?: it }

            val tx = TransactionEntity(
                amount = txJson.getDouble("amount"),
                direction = TransactionDirection.valueOf(txJson.getString("direction")),
                occurredAtMillis = txJson.getLong("occurredAtMillis"),
                merchant = txJson.getString("merchant"),
                category = TransactionCategory.valueOf(txJson.getString("category")),
                accountId = remappedAccountId,
                sourceSender = txJson.getString("sourceSender"),
                smsBody = if (txJson.has("smsBody") && !txJson.isNull("smsBody")) txJson.getString("smsBody") else null,
                confidence = txJson.optDouble("confidence", 1.0),
                fingerprint = fingerprint,
                status = TransactionStatus.valueOf(txJson.getString("status")),
                note = if (txJson.has("note") && !txJson.isNull("note")) txJson.getString("note") else null,
                countsTowardBudget = txJson.optBoolean("countsTowardBudget", true),
                availableBalance = if (txJson.has("availableBalance") && !txJson.isNull("availableBalance")) txJson.getDouble("availableBalance") else null,
                createdAtMillis = txJson.optLong("createdAtMillis", System.currentTimeMillis()),
                // Restored rows are past rows and their ids change, so they are never re-paired.
                transferGroupId = null,
                transferState = TransferState.LEGACY,
                transferKind = runCatching { TransferKind.valueOf(txJson.optString("transferKind", "NONE")) }
                    .getOrDefault(TransferKind.NONE),
                counterpartyAccountId = if (txJson.has("counterpartyAccountId") && !txJson.isNull("counterpartyAccountId")) {
                    txJson.getLong("counterpartyAccountId").let { accountIdMap[it] ?: it }
                } else null,
            )
            val insertedId = transactionDao.insert(tx)
            if (insertedId != -1L) {
                txsRestored++
            }
        }

        // 3. Restore Budgets
        val budgetsArray = json.optJSONArray("budgets") ?: JSONArray()
        for (i in 0 until budgetsArray.length()) {
            val bJson = budgetsArray.getJSONObject(i)
            val category = if (bJson.has("category") && !bJson.isNull("category")) TransactionCategory.valueOf(bJson.getString("category")) else null
            val budget = BudgetEntity(
                monthKey = bJson.getString("monthKey"),
                category = category,
                amountLimit = if (bJson.has("amountLimit")) bJson.getDouble("amountLimit") else bJson.optDouble("amount", 0.0),
            )
            budgetDao.insert(budget)
            budgetsRestored++
        }

        // 4. Restore Subscriptions
        val subsArray = json.optJSONArray("subscriptions") ?: JSONArray()
        for (i in 0 until subsArray.length()) {
            val sJson = subsArray.getJSONObject(i)
            val merchant = sJson.getString("merchant")
            if (subscriptionDao.findByMerchant(merchant) != null) continue

            val oldAccountId = if (sJson.has("accountId") && !sJson.isNull("accountId")) sJson.getLong("accountId") else null
            val remappedAccountId = oldAccountId?.let { accountIdMap[it] ?: it }

            val sub = SubscriptionEntity(
                merchant = merchant,
                amount = sJson.getDouble("amount"),
                billingCycleDays = sJson.getInt("billingCycleDays"),
                nextDueAtMillis = sJson.getLong("nextDueAtMillis"),
                accountId = remappedAccountId,
                state = SubscriptionState.valueOf(sJson.getString("state")),
            )
            subscriptionDao.insert(sub)
            subsRestored++
        }

        return BackupRestoreResult.Success(
            accountsCount = accountsRestored,
            transactionsCount = txsRestored,
            budgetsCount = budgetsRestored,
            subscriptionsCount = subsRestored,
        )
    }
}
