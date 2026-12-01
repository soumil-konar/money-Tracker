package com.moneytracker.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.moneytracker.core.database.BuildConfig

@Database(
    entities = [
        AccountEntity::class,
        TransactionEntity::class,
        TransactionEmbeddingEntity::class,
        BudgetEntity::class,
        SubscriptionEntity::class,
        ScheduledTransactionEntity::class,
    ],
    version = 14,
    exportSchema = true,
)
@TypeConverters(FinanceTypeConverters::class)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun transactionDao(): TransactionDao
    abstract fun transactionEmbeddingDao(): TransactionEmbeddingDao
    abstract fun budgetDao(): BudgetDao
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun scheduledTransactionDao(): ScheduledTransactionDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_transactions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `merchant` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `scheduledForMillis` INTEGER NOT NULL,
                        `category` TEXT NOT NULL,
                        `accountId` INTEGER,
                        `sourceSender` TEXT NOT NULL,
                        `smsBody` TEXT,
                        `kind` TEXT NOT NULL,
                        `fingerprint` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`accountId`) REFERENCES `accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_scheduled_transactions_fingerprint` ON `scheduled_transactions` (`fingerprint`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_scheduled_transactions_scheduledForMillis` ON `scheduled_transactions` (`scheduledForMillis`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_scheduled_transactions_accountId` ON `scheduled_transactions` (`accountId`)",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `institutionName` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `cardType` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `lastFourDigits` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `isRupayCreditCard` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `transactions` ADD COLUMN `countsTowardBudget` INTEGER NOT NULL DEFAULT 1",
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts` USING FTS4(
                        `merchant`,
                        `note`,
                        `sourceSender`,
                        `smsBody`,
                        content=`transactions`
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `sourceSender`, `smsBody`)
                    SELECT `id`, `merchant`, `note`, `sourceSender`, `smsBody` FROM `transactions`
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `transaction_embeddings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transactionId` INTEGER NOT NULL,
                        `documentText` TEXT NOT NULL,
                        `embeddingCsv` TEXT NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL,
                        FOREIGN KEY(`transactionId`) REFERENCES `transactions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_transaction_embeddings_transactionId` ON `transaction_embeddings` (`transactionId`)",
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO `transactions_fts`(`docid`, `merchant`, `note`, `sourceSender`, `smsBody`)
                    SELECT `id`, `merchant`, `note`, `sourceSender`, `smsBody` FROM `transactions`
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS `transactions_ai` AFTER INSERT ON `transactions` BEGIN
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `sourceSender`, `smsBody`)
                        VALUES (new.`id`, new.`merchant`, new.`note`, new.`sourceSender`, new.`smsBody`);
                    END;
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS `transactions_ad` AFTER DELETE ON `transactions` BEGIN
                        DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                    END;
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TRIGGER IF NOT EXISTS `transactions_au` AFTER UPDATE ON `transactions` BEGIN
                        DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `sourceSender`, `smsBody`)
                        VALUES (new.`id`, new.`merchant`, new.`note`, new.`sourceSender`, new.`smsBody`);
                    END;
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `currentBalance` REAL NOT NULL DEFAULT 0.0",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `balanceUpdatedAtMillis` INTEGER",
                )
                db.execSQL(
                    "ALTER TABLE `transactions` ADD COLUMN `availableBalance` REAL",
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `balanceProofSnippet` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `balanceProofSource` TEXT",
                )
                db.execSQL(
                    "ALTER TABLE `accounts` ADD COLUMN `isBalanceVerified` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_accountId_occurredAtMillis` ON `transactions` (`accountId`, `occurredAtMillis`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_direction_countsTowardBudget` ON `transactions` (`direction`, `countsTowardBudget`)",
                )
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `scheduled_transactions` ADD COLUMN `isPaid` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `scheduled_transactions` ADD COLUMN `paidAtMillis` INTEGER")
                db.execSQL("ALTER TABLE `scheduled_transactions` ADD COLUMN `matchedTransactionId` INTEGER")
                db.execSQL("ALTER TABLE `scheduled_transactions` ADD COLUMN `requiresConfirmation` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_ai`")
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_ad`")
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_au`")
                db.execSQL("DROP TABLE IF EXISTS `transactions_fts`")

                val useFts5 = try {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts` USING fts5(
                            `merchant`, `note`, `smsBody`,
                            content=`transactions`,
                            content_rowid=`id`,
                            tokenize='trigram'
                        );
                        """.trimIndent(),
                    )
                    true
                } catch (_: Exception) {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts` USING fts4(
                            `merchant`, `note`, `smsBody`,
                            content=`transactions`,
                            tokenize=unicode61
                        )
                        """.trimIndent(),
                    )
                    false
                }

                if (useFts5) {
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ai AFTER INSERT ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ad AFTER DELETE ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`transactions_fts`, `rowid`, `merchant`, `note`, `smsBody`)
                            VALUES('delete', old.`id`, old.`merchant`, old.`note`, old.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_au AFTER UPDATE ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`transactions_fts`, `rowid`, `merchant`, `note`, `smsBody`)
                            VALUES('delete', old.`id`, old.`merchant`, old.`note`, old.`smsBody`);
                            INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                        SELECT `id`, `merchant`, `note`, `smsBody` FROM `transactions`;
                        """.trimIndent(),
                    )
                } else {
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ai AFTER INSERT ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ad AFTER DELETE ON `transactions` BEGIN
                            DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_au AFTER UPDATE ON `transactions` BEGIN
                            DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                            INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                        SELECT `id`, `merchant`, `note`, `smsBody` FROM `transactions`;
                        """.trimIndent(),
                    )
                }
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_transactions_occurredAtMillis_amount_direction` ON `transactions` (`occurredAtMillis`, `amount`, `direction`)",
                )
            }
        }

        internal val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Recreate FTS virtual table and triggers.
                // Room doesn't natively support FTS5, so this table is managed
                // entirely via raw SQL and excluded from @Database entities.
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_ai`")
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_ad`")
                db.execSQL("DROP TRIGGER IF EXISTS `transactions_au`")
                db.execSQL("DROP TABLE IF EXISTS `transactions_fts`")

                // Try FTS5 first, fall back to FTS4 if the module isn't available
                val useFts5 = try {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts` USING fts5(
                            `merchant`, `note`, `smsBody`,
                            content=`transactions`,
                            content_rowid=`id`,
                            tokenize='trigram'
                        );
                        """.trimIndent(),
                    )
                    true
                } catch (_: Exception) {
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS `transactions_fts` USING fts4(
                            `merchant`, `note`, `smsBody`,
                            content=`transactions`,
                            tokenize=unicode61
                        )
                        """.trimIndent(),
                    )
                    false
                }

                if (useFts5) {
                    // FTS5 triggers use the special 'delete' command
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ai AFTER INSERT ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ad AFTER DELETE ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`transactions_fts`, `rowid`, `merchant`, `note`, `smsBody`)
                            VALUES('delete', old.`id`, old.`merchant`, old.`note`, old.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_au AFTER UPDATE ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`transactions_fts`, `rowid`, `merchant`, `note`, `smsBody`)
                            VALUES('delete', old.`id`, old.`merchant`, old.`note`, old.`smsBody`);
                            INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO `transactions_fts`(`rowid`, `merchant`, `note`, `smsBody`)
                        SELECT `id`, `merchant`, `note`, `smsBody` FROM `transactions`;
                        """.trimIndent(),
                    )
                } else {
                    // FTS4 triggers use docid and simple delete
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ai AFTER INSERT ON `transactions` BEGIN
                            INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_ad AFTER DELETE ON `transactions` BEGIN
                            DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TRIGGER IF NOT EXISTS transactions_au AFTER UPDATE ON `transactions` BEGIN
                            DELETE FROM `transactions_fts` WHERE `docid` = old.`id`;
                            INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                            VALUES (new.`id`, new.`merchant`, new.`note`, new.`smsBody`);
                        END;
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO `transactions_fts`(`docid`, `merchant`, `note`, `smsBody`)
                        SELECT `id`, `merchant`, `note`, `smsBody` FROM `transactions`;
                        """.trimIndent(),
                    )
                }
            }
        }

        internal val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `transferGroupId` INTEGER")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `transferState` TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `transferKind` TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE `transactions` ADD COLUMN `counterpartyAccountId` INTEGER")
                // Rows that existed before v14 are never re-paired or reclassified.
                db.execSQL("UPDATE `transactions` SET `transferState` = 'LEGACY'")
            }
        }

        fun create(context: Context): FinanceDatabase {
            val builder = Room.databaseBuilder(
                context,
                FinanceDatabase::class.java,
                "money-tracker.db",
            ).addMigrations(
                MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5,
                MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9,
                MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13,
                MIGRATION_13_14,
            )
            if (BuildConfig.DEBUG) {
                builder.fallbackToDestructiveMigration()
            }
            return builder.build()
        }
    }
}
