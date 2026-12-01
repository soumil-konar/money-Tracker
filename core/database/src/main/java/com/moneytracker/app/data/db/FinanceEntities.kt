package com.moneytracker.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.CardType
import com.moneytracker.app.data.model.ScheduledTransactionKind
import com.moneytracker.app.data.model.SubscriptionState
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.model.TransferKind
import com.moneytracker.app.data.model.TransferState

@Entity(
    tableName = "transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["fingerprint"], unique = true),
        Index(value = ["occurredAtMillis"]),
        Index(value = ["status"]),
        Index(value = ["accountId"]),
        Index(value = ["accountId", "occurredAtMillis"]),
        Index(value = ["direction", "countsTowardBudget"]),
        Index(value = ["occurredAtMillis", "amount", "direction"]),
    ],
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Double,
    val direction: TransactionDirection,
    val occurredAtMillis: Long,
    val merchant: String,
    val category: TransactionCategory,
    val accountId: Long?,
    val sourceSender: String,
    val smsBody: String?,
    val confidence: Double,
    val fingerprint: String,
    val status: TransactionStatus,
    val note: String? = null,
    val countsTowardBudget: Boolean = true,
    val availableBalance: Double? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val transferGroupId: Long? = null,
    val transferState: TransferState = TransferState.NONE,
    val transferKind: TransferKind = TransferKind.NONE,
    val counterpartyAccountId: Long? = null,
)

val TransactionEntity.parseEngine: String
    get() = when {
        note?.contains("[Engine: GEMINI_NANO]") == true -> "GEMINI_NANO"
        note?.contains("[Engine: GEMINI_CLOUD]") == true -> "GEMINI_CLOUD"
        note?.contains("[Engine: DEGRADED_MANUAL]") == true -> "DEGRADED_MANUAL"
        note?.contains("[Engine: LOCAL_REGEX]") == true -> "LOCAL_REGEX"
        else -> "LOCAL_REGEX"
    }

val TransactionEntity.cleanNote: String?
    get() = note?.replace(Regex("""\s*\[Engine:\s*[A-Z_]+\]"""), "")?.trim()?.takeIf { it.isNotEmpty() }

@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class Fts5(
    val tokenizer: String = "trigram",
    val contentEntity: kotlin.reflect.KClass<*> = Any::class,
)

object FtsOptions {
    const val TOKENIZER_TRIGRAM = "trigram"
}

@Entity(tableName = "transactions_fts")
@Fts5(tokenizer = FtsOptions.TOKENIZER_TRIGRAM)
data class TransactionFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val docid: Long,
    val merchant: String,
    val note: String?,
    val smsBody: String?
)

@Entity(
    tableName = "transaction_embeddings",
    foreignKeys = [
        ForeignKey(
            entity = TransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["transactionId"], unique = true),
    ],
)
data class TransactionEmbeddingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val transactionId: Long,
    val documentText: String,
    val embeddingCsv: String,
    val updatedAtMillis: Long = System.currentTimeMillis(),
) {
    fun toFloatArray(): FloatArray {
        if (embeddingCsv.isBlank()) return FloatArray(0)
        val tokens = embeddingCsv.split(",")
        val result = FloatArray(tokens.size)
        for (i in tokens.indices) {
            result[i] = tokens[i].toFloatOrNull() ?: 0f
        }
        return result
    }

    companion object {
        fun fromFloatList(transactionId: Long, documentText: String, floats: List<Float>): TransactionEmbeddingEntity {
            return TransactionEmbeddingEntity(
                transactionId = transactionId,
                documentText = documentText,
                embeddingCsv = floats.joinToString(","),
            )
        }
    }
}

@Entity(
    tableName = "budgets",
    indices = [Index(value = ["monthKey", "category"], unique = true)],
)
data class BudgetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val monthKey: String,
    val category: TransactionCategory?,
    val amountLimit: Double,
)

@Entity(
    tableName = "subscriptions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["merchant"], unique = true)],
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val amount: Double,
    val billingCycleDays: Int,
    val nextDueAtMillis: Long,
    val accountId: Long?,
    val state: SubscriptionState,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "scheduled_transactions",
    foreignKeys = [
        ForeignKey(
            entity = AccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["fingerprint"], unique = true),
        Index(value = ["scheduledForMillis"]),
        Index(value = ["accountId"]),
    ],
)
data class ScheduledTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val merchant: String,
    val amount: Double,
    val scheduledForMillis: Long,
    val category: TransactionCategory,
    val accountId: Long?,
    val sourceSender: String,
    val smsBody: String?,
    val kind: ScheduledTransactionKind,
    val fingerprint: String,
    val isPaid: Boolean = false,
    val paidAtMillis: Long? = null,
    val matchedTransactionId: Long? = null,
    val requiresConfirmation: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

class FinanceTypeConverters {
    @TypeConverter
    fun fromAccountKind(value: AccountKind): String = value.name

    @TypeConverter
    fun toAccountKind(value: String): AccountKind = AccountKind.valueOf(value)

    @TypeConverter
    fun fromCardType(value: CardType?): String? = value?.name

    @TypeConverter
    fun toCardType(value: String?): CardType? = value?.let(CardType::valueOf)

    @TypeConverter
    fun fromTransactionDirection(value: TransactionDirection): String = value.name

    @TypeConverter
    fun toTransactionDirection(value: String): TransactionDirection = TransactionDirection.valueOf(value)

    @TypeConverter
    fun fromTransactionStatus(value: TransactionStatus): String = value.name

    @TypeConverter
    fun toTransactionStatus(value: String): TransactionStatus = TransactionStatus.valueOf(value)

    @TypeConverter
    fun fromTransferState(value: TransferState): String = value.name

    @TypeConverter
    fun toTransferState(value: String): TransferState = TransferState.valueOf(value)

    @TypeConverter
    fun fromTransferKind(value: TransferKind): String = value.name

    @TypeConverter
    fun toTransferKind(value: String): TransferKind = TransferKind.valueOf(value)

    @TypeConverter
    fun fromTransactionCategory(value: TransactionCategory?): String? = value?.name

    @TypeConverter
    fun toTransactionCategory(value: String?): TransactionCategory? = value?.let(TransactionCategory::valueOf)

    @TypeConverter
    fun fromSubscriptionState(value: SubscriptionState): String = value.name

    @TypeConverter
    fun toSubscriptionState(value: String): SubscriptionState = SubscriptionState.valueOf(value)

    @TypeConverter
    fun fromScheduledTransactionKind(value: ScheduledTransactionKind): String = value.name

    @TypeConverter
    fun toScheduledTransactionKind(value: String): ScheduledTransactionKind = ScheduledTransactionKind.valueOf(value)
}
