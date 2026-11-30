package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ExportHistoryEntity::class, MovieSegmentEntity::class],
    version = 2,
    exportSchema = false
)
@TypeConverters(SegmentStatusConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun exportHistoryDao(): ExportHistoryDao
    abstract fun movieSegmentDao(): MovieSegmentDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `movie_segments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `projectKey` TEXT NOT NULL,
                        `movieTitle` TEXT NOT NULL,
                        `partNumber` INTEGER NOT NULL,
                        `startSec` INTEGER NOT NULL,
                        `endSec` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `progressPercent` INTEGER NOT NULL,
                        `stageMessage` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_movie_segments_projectKey_partNumber` ON `movie_segments` (`projectKey`, `partNumber`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_movie_segments_projectKey_status` ON `movie_segments` (`projectKey`, `status`)"
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "hma_movie_recap.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
