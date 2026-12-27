package com.pppppu92.locshare.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/**
 * 位置情報ログへのアクセスを提供する DAO
 */
@Dao
interface LocationLogDao {

    @Insert
    suspend fun insert(log: LocationLog): Long

    @Query("SELECT * FROM location_logs ORDER BY timestamp ASC")
    suspend fun getAll(): List<LocationLog>

    @Query("DELETE FROM location_logs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /**
     * 指定 ID より古い (ID が小さい) 位置情報ログを削除する
     */
    @Query("DELETE FROM location_logs WHERE id < :id")
    suspend fun deleteOlderThan(id: Long)
}
