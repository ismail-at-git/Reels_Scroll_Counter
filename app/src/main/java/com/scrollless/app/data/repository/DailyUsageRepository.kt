package com.scrollless.app.data.repository

import com.scrollless.app.core.time.DateProvider
import com.scrollless.app.core.time.observeLocalDate
import com.scrollless.app.data.database.DailyUsageEntity
import com.scrollless.app.data.database.ScrollLessDatabase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

class DailyUsageRepository(
    private val database: ScrollLessDatabase,
    private val dates: DateProvider,
) {
    private val dao = database.usageDao()

    /** Today's count, re-subscribing to the correct day record when the local date changes. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeToday(): Flow<Int> =
        observeLocalDate(dates).flatMapLatest { day ->
            dao.observeCount(day.toString()).map { it ?: 0 }
        }

    fun observeHistory(): Flow<List<DailyUsageEntity>> = dao.observeAll()

    /**
     * Commits one confirmed presentation. The day is resolved at commit time, per the
     * commit-day allocation policy in docs/ARCHITECTURE.md.
     */
    suspend fun commitPresentation(commitId: String): Boolean {
        val now = dates.now()
        return dao.commitIncrement(
            commitId = commitId,
            dayKey = now.toLocalDate().toString(),
            committedAtEpochMs = now.toInstant().toEpochMilli(),
        )
    }
}
