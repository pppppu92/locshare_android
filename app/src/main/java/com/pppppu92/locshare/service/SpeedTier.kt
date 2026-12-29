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

// 速度の判定に使える精度か (0 以下は精度が不明)
val FixSample.isReliable: Boolean
    get() = accuracyMeters > 0f && accuracyMeters <= 100f

// 精度のよい測位がその段階の送信間隔内に届いていれば、精度の悪い測位は使わない
// (それより長く届いていなければ、位置の共有が止まらないよう精度が悪くても使う)
fun shouldIgnoreFix(
    lastReliableNanos: Long?,
    tier: SpeedTier,
    fix: FixSample,
    ignoreMillis: Long = tier.maxDelayMillis
): Boolean =
    !fix.isReliable && lastReliableNanos != null &&
        (fix.elapsedRealtimeNanos - lastReliableNanos) / 1_000_000 < ignoreMillis

data class TierState(
    val tier: SpeedTier = SpeedTier.WALKING,
    val smoothedMps: Double? = null,
    val lowerStreak: Int = 0,
    val lastFix: FixSample? = null,
    // 段階の間隔より早く届いた測位から加速を判定するときの起点。null なら lastFix を使う
    val earlyFix: FixSample? = null,
)

// 早く届いた測位で加速を判定する最短の時間 (秒) と、誤差を除いた最小の移動距離 (メートル)
const val EARLY_RAISE_MIN_SECONDS = 60.0
const val EARLY_RAISE_MIN_METERS = 100.0

// 段階の間隔より早く届いた測位から、段階を上げるべきかだけを判定する (下げる判定はしない)
// 瞬間の速度は誤差で上がりやすいため使わず、60 秒以上の平均の速さで判定する
fun earlyRaise(state: TierState, fix: FixSample): TierState {
    if (!fix.isReliable) return state
    val base = state.earlyFix ?: state.lastFix ?: return state
    val dt = (fix.elapsedRealtimeNanos - base.elapsedRealtimeNanos) / 1e9
    if (dt < EARLY_RAISE_MIN_SECONDS) return state
    val effective = effectiveMeters(base, fix)
    val target = SpeedTier.forSpeed(effective / dt)
    if (effective >= EARLY_RAISE_MIN_METERS && target > state.tier) {
        return TierState(tier = target, smoothedMps = effective / dt, lastFix = fix)
    }
    // 止まっていた時間で平均が薄まらないよう、起点だけを進める
    return state.copy(earlyFix = fix)
}

// 測位誤差の分を差し引いた移動距離 (メートル)。ジッターによる誤検出を防ぐ
private fun effectiveMeters(a: FixSample, b: FixSample): Double {
    val dist = haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)
    return max(0.0, dist - 0.5 * (a.accuracyMeters + b.accuracyMeters))
}

// 新しい測位結果から次の段階状態を求める (上げるのは即時、下げるのは 3 回連続で判定されたとき)
fun nextTierState(state: TierState, fix: FixSample): TierState {
    // 精度が不正または悪すぎる測位は無視する
    if (!fix.isReliable) return state

    val raw: Double = if (fix.speedMps != null) {
        fix.speedMps.toDouble()
    } else {
        val last = state.lastFix ?: return state.copy(lastFix = fix)
        val dt = (fix.elapsedRealtimeNanos - last.elapsedRealtimeNanos) / 1e9
        // 間隔が短すぎる (または順序が逆の) 測位は無視する
        if (dt < 10.0) return state
        effectiveMeters(last, fix) / dt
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
internal fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * 6_371_000.0 * asin(sqrt(a))
}
