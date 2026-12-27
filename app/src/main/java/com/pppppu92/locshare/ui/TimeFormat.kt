package com.pppppu92.locshare.ui

import com.pppppu92.locshare.service.SpeedTier
import kotlin.math.roundToInt

/** この時間（ミリ秒）以上位置が更新されていない人を「更新停止中」とみなす（30分） */
const val STALE_THRESHOLD_MS = 30 * 60_000L

/**
 * 現在時刻から見た経過時間を「○分前」「○時間前」「○日前」の形式で返す。
 * 1分未満（未来の時刻を含む）は「たった今」とする。
 */
fun formatElapsed(nowMillis: Long, thenMillis: Long): String {
    val d = nowMillis - thenMillis
    return when {
        d < 60_000L -> "たった今"
        d < 3_600_000L -> "${d / 60_000}分前"
        d < 86_400_000L -> "${d / 3_600_000}時間前"
        else -> "${d / 86_400_000}日前"
    }
}

/** 最後の更新から [thresholdMillis] を超えて経過していれば true（ちょうど閾値は含まない） */
fun isStale(nowMillis: Long, thenMillis: Long, thresholdMillis: Long = STALE_THRESHOLD_MS): Boolean =
    nowMillis - thenMillis > thresholdMillis

/**
 * 速度（m/s）を「時速○km」の表示にする（四捨五入）。
 * 速度が不明（null）・負の値・有限でない値の場合は null
 */
fun formatSpeed(mps: Double?): String? {
    if (mps == null || !mps.isFinite() || mps < 0) return null
    return "時速${(mps * 3.6).roundToInt()}km"
}

/** 一覧の経過時間に添える表示と、警告色にするか */
data class StaleLabel(val text: String, val warning: Boolean)

/**
 * 最後の更新から閾値を超えたメンバーに添える表示を返す。閾値以内なら null
 * 静止中 (STATIONARY) の iOS メンバーは定期の送信を止めるため、閾値を超えても「更新停止中」とはしない
 */
fun staleLabel(nowMillis: Long, thenMillis: Long, tier: String?): StaleLabel? {
    if (!isStale(nowMillis, thenMillis)) return null
    return if (tier == SpeedTier.STATIONARY.name) StaleLabel("（静止中）", false) else StaleLabel("（更新停止中）", true)
}
