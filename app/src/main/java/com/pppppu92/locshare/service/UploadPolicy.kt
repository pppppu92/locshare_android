package com.pppppu92.locshare.service

// 位置情報のアップロード状態
data class UploadStatus(
    // 最後に成功したアップロードの時刻 (ミリ秒)。未成功なら 0
    val lastSuccessAt: Long = 0L,
    // 最後に試行した時刻 (ミリ秒)。未試行なら 0
    val lastAttemptAt: Long = 0L,
    // 連続で失敗した回数
    val consecutiveFailures: Int = 0,
)

// アップロード結果を状態に反映した次の状態を返す
fun UploadStatus.next(success: Boolean, now: Long): UploadStatus =
    if (success) {
        UploadStatus(now, now, 0)
    } else {
        copy(lastAttemptAt = now, consecutiveFailures = consecutiveFailures + 1)
    }

// 表示用のアップロード健全性
enum class UploadHealth { NEVER, OK, FAILING }

fun uploadHealth(status: UploadStatus): UploadHealth = when {
    status.consecutiveFailures > 0 -> UploadHealth.FAILING
    status.lastSuccessAt > 0L -> UploadHealth.OK
    else -> UploadHealth.NEVER
}

// 失敗時の再試行間隔の基準と上限 (ミリ秒)
const val RETRY_BASE_MS = 30_000L
const val RETRY_MAX_MS = 600_000L

// 連続失敗回数に応じた再試行までの待ち時間 (指数的に増やし、上限で頭打ち)
fun retryDelayMillis(failures: Int): Long =
    minOf(RETRY_MAX_MS, RETRY_BASE_MS shl (failures - 1).coerceIn(0, 20))

// 測位の届く時刻の揺れの許容幅 (ミリ秒)
// 測位間隔と送信間隔が同じ段階で、わずかに早く届いた測位の送信が次の測位まで遅れるのを防ぐ
const val UPLOAD_JITTER_MS = 2_000L

// 今アップロードすべきか判定する
// 時計が過去に戻った場合 (now が基準時刻より前) は即時にアップロードする
fun shouldUpload(status: UploadStatus, now: Long, tier: SpeedTier, force: Boolean): Boolean {
    if (force) return true
    return if (status.consecutiveFailures == 0) {
        // 一度も成功していなければ即時にアップロードする
        status.lastSuccessAt == 0L ||
            now < status.lastSuccessAt || now - status.lastSuccessAt >= tier.maxDelayMillis - UPLOAD_JITTER_MS
    } else {
        now < status.lastAttemptAt ||
            now - status.lastAttemptAt >= retryDelayMillis(status.consecutiveFailures)
    }
}
