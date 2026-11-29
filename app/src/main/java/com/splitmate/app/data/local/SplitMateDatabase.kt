package com.splitmate.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.splitmate.app.data.local.entity.ExpenseEntity
import com.splitmate.app.data.local.entity.ExpenseParticipantEntity
import com.splitmate.app.data.local.entity.ExpenseReminderStateEntity
import com.splitmate.app.data.local.entity.PaymentEntity
import com.splitmate.app.data.local.entity.PersonEntity
import com.splitmate.app.data.local.entity.ReminderEntity
import com.splitmate.app.data.local.entity.UserProfileEntity

@Database(
    entities = [
        ExpenseEntity::class,
        PersonEntity::class,
        ExpenseParticipantEntity::class,
        PaymentEntity::class,
        ReminderEntity::class,
        UserProfileEntity::class,
        ExpenseReminderStateEntity::class
    ],
    version = 4,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class SplitMateDatabase : RoomDatabase() {
    abstract fun splitMateDao(): SplitMateDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_profile` (
                        `id` INTEGER NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `upiId` TEXT NOT NULL,
                        `upiRequestsEnabled` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expense_reminder_state` (
                        `expenseId` INTEGER NOT NULL,
                        `lastNotifiedAt` INTEGER NOT NULL,
                        `notifiedCount` INTEGER NOT NULL,
                        PRIMARY KEY(`expenseId`),
                        FOREIGN KEY(`expenseId`) REFERENCES `expenses`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_expense_reminder_state_lastNotifiedAt` ON `expense_reminder_state` (`lastNotifiedAt`)"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `personalPaidByOther` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "ALTER TABLE `expenses` ADD COLUMN `paidByPersonId` INTEGER REFERENCES `people`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT"
                )
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `repaidAmountPaise` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `repaymentStatus` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_paidByPersonId` ON `expenses` (`paidByPersonId`)")
            }
        }
    }
}
