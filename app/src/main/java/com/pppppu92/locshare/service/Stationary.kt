package com.pppppu92.locshare.service

import kotlin.math.max

// 同じ場所にとどまっているとみなす半径 (メートル) と時間 (ミリ秒)
// 5 分で 100 m 未満 (約 0.33 m/s) なので、STATIONARY の速度の上限 (0.5 m/s) より厳しい
const val STATIONARY_RADIUS_METERS = 100.0
const val STATIONARY_AFTER_MS = 5 * 60_000L

// 静止中に、静止地点から離れたとみなす半径 (メートル)
const val STATIONARY_EXIT_RADIUS_METERS = 150.0

// 基準点から離れたか判定する。測位誤差が大きいときは、誤差を超えて離れた場合だけ離れたとみなす
fun hasLeftAnchor(distanceMeters: Double, accuracyMeters: Double, radiusMeters: Double = STATIONARY_RADIUS_METERS): Boolean =
    distanceMeters > max(radiusMeters, accuracyMeters)

// 静止の判定の状態。anchor は、とどまっているかを判定する基準点
data class StationaryResult(val anchor: FixSample?, val state: TierState)

// 1 件の測位で速度段階を更新した後 (state) に、基準点からの距離で静止と移動開始を判定する
// previousTier は、この測位を反映する前の段階
fun applyStationary(
    anchor: FixSample?,
    previousTier: SpeedTier,
    state: TierState,
    fix: FixSample
): StationaryResult {
    // 精度が不正な測位は無視する
    if (fix.accuracyMeters <= 0f) return StationaryResult(anchor, state)
    if (anchor == null) return StationaryResult(fix, state)

    val wasStationary = previousTier == SpeedTier.STATIONARY
    val distance = haversineMeters(anchor.latitude, anchor.longitude, fix.latitude, fix.longitude)
    val radius = if (wasStationary) STATIONARY_EXIT_RADIUS_METERS else STATIONARY_RADIUS_METERS
    if (hasLeftAnchor(distance, fix.accuracyMeters.toDouble(), radius)) {
        // 長い測位間隔の平均では動き出しが薄まるため、静止地点を離れたら開始時と同じ段階から判定し直す
        val next = if (wasStationary && state.tier == SpeedTier.STATIONARY) TierState(lastFix = fix) else state
        return StationaryResult(fix, next)
    }

    val stayedMillis = (fix.elapsedRealtimeNanos - anchor.elapsedRealtimeNanos) / 1_000_000
    // 自転車以上の速さに上がった直後は、動き出したところかもしれないため次の測位まで判定を待つ
    val justSpedUp = state.tier.ordinal > previousTier.ordinal && state.tier >= SpeedTier.CYCLING
    if (state.tier != SpeedTier.STATIONARY && stayedMillis >= STATIONARY_AFTER_MS && !justSpedUp) {
        return StationaryResult(
            anchor,
            TierState(tier = SpeedTier.STATIONARY, smoothedMps = 0.0, lastFix = fix)
        )
    }
    return StationaryResult(anchor, state)
}
