package com.scrollless.app.data.database

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/** One row per local calendar day. dayKey is ISO yyyy-MM-dd in the device time zone at commit time. */
@Entity(tableName = "daily_usage")
data class DailyUsageEntity(
    @PrimaryKey val dayKey: String,
    val count: Int,
)

/** Idempotency record: a commit id can increment the count at most once. */
@Entity(tableName = "count_commits")
data class CountCommitEntity(
    @PrimaryKey val commitId: String,
    val dayKey: String,
    val committedAtEpochMs: Long,
)

@Dao
abstract class UsageDao {

    @Query("SELECT * FROM daily_usage ORDER BY dayKey DESC")
    abstract fun observeAll(): Flow<List<DailyUsageEntity>>

    @Query("SELECT count FROM daily_usage WHERE dayKey = :dayKey")
    abstract fun observeCount(dayKey: String): Flow<Int?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertCommit(commit: CountCommitEntity): Long

    @Query("INSERT OR IGNORE INTO daily_usage (dayKey, count) VALUES (:dayKey, 0)")
    abstract suspend fun ensureDay(dayKey: String)

    @Query("UPDATE daily_usage SET count = count + 1 WHERE dayKey = :dayKey")
    abstract suspend fun increment(dayKey: String)

    /**
     * Atomically records a commit and increments the day's count. Returns false (and changes nothing)
     * when [commitId] was already committed.
     */
    @Transaction
    open suspend fun commitIncrement(commitId: String, dayKey: String, committedAtEpochMs: Long): Boolean {
        val inserted = insertCommit(CountCommitEntity(commitId, dayKey, committedAtEpochMs))
        if (inserted == -1L) return false
        ensureDay(dayKey)
        increment(dayKey)
        return true
    }
}

@Database(
    entities = [DailyUsageEntity::class, CountCommitEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class ScrollLessDatabase : RoomDatabase() {
    abstract fun usageDao(): UsageDao

    companion object {
        /** No destructive migration is configured: history must never be dropped silently. */
        fun create(context: Context): ScrollLessDatabase =
            Room.databaseBuilder(context.applicationContext, ScrollLessDatabase::class.java, "scrollless.db")
                .build()
    }
}
