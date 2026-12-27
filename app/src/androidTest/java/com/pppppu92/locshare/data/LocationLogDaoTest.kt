package com.pppppu92.locshare.data

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocationLogDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: LocationLogDao

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.locationLogDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun log(timestamp: Long) =
        LocationLog(latitude = 35.0, longitude = 139.0, accuracy = 10f, timestamp = timestamp)

    @Test(timeout = 5000)
    fun deleteOlderThan_keepsOnlyNewestRow() = runBlocking {
        dao.insert(log(1L))
        dao.insert(log(2L))
        val c = dao.insert(log(3L))

        dao.deleteOlderThan(c)

        val rows = dao.getAll()
        assertEquals(1, rows.size)
        assertEquals(c, rows[0].id)
    }

    @Test(timeout = 5000)
    fun deleteOlderThan_onEmptyTable_doesNotThrow() = runBlocking {
        dao.deleteOlderThan(1L)

        assertTrue(dao.getAll().isEmpty())
    }

    @Test(timeout = 5000)
    fun deleteOlderThan_oldestId_keepsAllRows() = runBlocking {
        val a = dao.insert(log(1L))
        dao.insert(log(2L))

        dao.deleteOlderThan(a)

        assertEquals(2, dao.getAll().size)
    }
}
