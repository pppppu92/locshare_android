package com.pppppu92.locshare.data

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun createLegacyDb(name: String, version: Int) {
        context.deleteDatabase(name)
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { db ->
            db.execSQL("CREATE TABLE `checkpoints` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `radius` REAL NOT NULL, `isEnabled` INTEGER NOT NULL)")
            db.execSQL("INSERT INTO checkpoints(name, latitude, longitude, radius, isEnabled) VALUES('home', 35.0, 139.0, 100, 1)")
            if (version >= 2) {
                db.execSQL("CREATE TABLE `location_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `accuracy` REAL NOT NULL, `timestamp` INTEGER NOT NULL)")
                db.execSQL("INSERT INTO location_logs(latitude, longitude, accuracy, timestamp) VALUES(35.1, 139.1, 20, 1700000000000)")
            }
            db.version = version
        }
    }

    private fun openMigrated(name: String): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()

    private fun hasTable(db: AppDatabase, table: String): Boolean =
        db.openHelper.readableDatabase
            .query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'")
            .use { it.count > 0 }

    @Test
    fun v2KeepsPendingLogsAndDropsCheckpoints() = runBlocking {
        createLegacyDb("migration-v2.db", 2)
        val db = openMigrated("migration-v2.db")
        val logs = db.locationLogDao().getAll()
        assertEquals(1, logs.size)
        assertEquals(1700000000000, logs[0].timestamp)
        assertFalse(hasTable(db, "checkpoints"))
        db.close()
    }

    @Test
    fun v1MigratesToV3() = runBlocking {
        createLegacyDb("migration-v1.db", 1)
        val db = openMigrated("migration-v1.db")
        assertEquals(0, db.locationLogDao().getAll().size)
        assertFalse(hasTable(db, "checkpoints"))
        db.close()
    }
}
