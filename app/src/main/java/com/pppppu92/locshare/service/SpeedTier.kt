package com.pppppu92.locshare.service

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

// 移動速度の段階と、それぞれの位置取得間隔・最大遅延
enum class SpeedTier(val intervalMillis: Long, val maxDelayMillis: Long) {
    STATIONARY(10 * 60_000L, 20 * 60_000L),
    WALKING(60_000L, 2 * 60_000L),
    CYCLING(30_000L, 60_000L),
    VEHICLE(15_000L, 15_000L);

    companion object {
        // 速度 (m/s) から段階を決める
        fun forSpeed(mps: Double): SpeedTier = when {
            mps < 0.5 -> STATIONARY
            mps < 2.2 -> WALKING
            mps < 7.0 -> CYCLING
            else -> VEHICLE
        }
    }
}

data class FixSample(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val elapsedRealtimeNanos: Long,
    // speedMps: 端末が信頼できる速度を返した場合のみ非 null (判定は呼び出し側)
    val speedMps: Float? = null,
)

data class TierState(
    val tier: SpeedTier = SpeedTier.WALKING,
    val smoothedMps: Double? = null,
    val lowerStreak: Int = 0,
    val lastFix: FixSample? = null,
)

// 新しい測位結果から次の段階状態を求める (上げるのは即時、下げるのは 3 回連続で判定されたとき)
fun nextTierState(state: TierState, fix: FixSample): TierState {
    // 精度が不正または悪すぎる測位は無視する
    if (fix.accuracyMeters <= 0f || fix.accuracyMeters > 100f) return state

    val raw: Double = if (fix.speedMps != null) {
        fix.speedMps.toDouble()
    } else {
        val last = state.lastFix ?: return state.copy(lastFix = fix)
        val dt = (fix.elapsedRealtimeNanos - last.elapsedRealtimeNanos) / 1e9
        // 間隔が短すぎる (または順序が逆の) 測位は無視する
        if (dt < 10.0) return state
        val dist = haversineMeters(last.latitude, last.longitude, fix.latitude, fix.longitude)
        // 測位誤差の分だけ移動距離を差し引き、ジッターによる誤検出を防ぐ
        val effective = max(0.0, dist - 0.5 * (last.accuracyMeters + fix.accuracyMeters))
        effective / dt
    }

    val smoothed = state.smoothedMps?.let { 0.6 * raw + 0.4 * it } ?: raw
    val target = SpeedTier.forSpeed(smoothed)

    var tier = state.tier
    var streak = state.lowerStreak
    when {
        target.ordinal > tier.ordinal -> {
            tier = target
            streak = 0
        }
        target.ordinal < tier.ordinal -> {
            streak += 1
            if (streak >= 3) {
                tier = target
                streak = 0
            }
        }
        else -> streak = 0
    }
    return TierState(tier = tier, smoothedMps = smoothed, lowerStreak = streak, lastFix = fix)
}

// 2 点間の距離 (メートル)
private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(sqrt(a))
}
