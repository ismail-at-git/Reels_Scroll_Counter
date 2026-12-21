package com.scrollless.app.data.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses an in-memory database so real user history is never touched. */
@RunWith(AndroidJUnit4::class)
class UsageDaoTest {

    private lateinit var db: ScrollLessDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ScrollLessDatabase::class.java,
        ).build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun commit_creates_day_and_increments_once() = runBlocking {
        val dao = db.usageDao()
        assertTrue(dao.commitIncrement("c1", "2026-01-01", 1L))
        assertTrue(dao.commitIncrement("c2", "2026-01-01", 2L))
        assertEquals(2, dao.observeCount("2026-01-01").first())
    }

    @Test
    fun duplicate_commit_id_is_rejected_without_changing_count() = runBlocking {
        val dao = db.usageDao()
        assertTrue(dao.commitIncrement("same", "2026-01-01", 1L))
        assertFalse(dao.commitIncrement("same", "2026-01-01", 2L))
        assertEquals(1, dao.observeCount("2026-01-01").first())
    }

    @Test
    fun previous_days_are_retained_when_a_new_day_starts() = runBlocking {
        val dao = db.usageDao()
        dao.commitIncrement("d1", "2026-01-01", 1L)
        dao.commitIncrement("d2", "2026-01-02", 2L)
        assertEquals(1, dao.observeCount("2026-01-01").first())
        assertEquals(1, dao.observeCount("2026-01-02").first())
        assertEquals(2, dao.observeAll().first().size)
    }
}
