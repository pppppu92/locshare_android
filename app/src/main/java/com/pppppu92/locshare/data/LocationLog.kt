package com.pppppu92.locshare.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * アップロード前に位置情報の取得結果を一時的に保存するエンティティ
 *
 * @property timestamp エポックミリ秒
 */
@Entity(tableName = "location_logs")
data class LocationLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val latitude: Double,
    val longitude: Double,
    val accuracy: Float,
    val timestamp: Long
)
