package com.pppppu92.locshare.service

// 静止中に、端末の動きのセンサーをきっかけに測位を一時的に増やす (探り測位) ときの間隔と長さ (ミリ秒)
const val PROBE_INTERVAL_MS = 60_000L
const val PROBE_DURATION_MS = 5 * 60_000L

// 離れていなかったとき、センサーを登録し直すまでの時間 (ミリ秒)
// 家の中で動いているだけで、測位が増え続けるのを防ぐ
const val PROBE_COOLDOWN_MS = 5 * 60_000L

// 測位の届く時刻の揺れの許容幅 (ミリ秒)。わずかに早く届いた測位で、切り替えが次の測位まで遅れるのを防ぐ
const val PROBE_JITTER_MS = 15_000L

// 探り測位の間、精度の悪い測位を無視する時間 (ミリ秒)
const val PROBE_IGNORE_MS = 2 * 60_000L

// ARMED: センサーの反応を待つ、PROBING: 短い間隔で測位して離れたか確かめる、COOLDOWN: センサーの再登録を待つ
enum class WatchPhase { ARMED, PROBING, COOLDOWN }

// 静止中の見張りの状態。sinceNanos は、今の状態に入った時刻 (elapsedRealtimeNanos)
data class StationaryWatch(val phase: WatchPhase = WatchPhase.ARMED, val sinceNanos: Long = 0L) {

    // 時間の経過による次の状態を返す。変わらなければ同じ状態を返す
    fun advance(nowNanos: Long): StationaryWatch {
        val elapsed = (nowNanos - sinceNanos) / 1_000_000 + PROBE_JITTER_MS
        return when {
            phase == WatchPhase.PROBING && elapsed >= PROBE_DURATION_MS -> StationaryWatch(WatchPhase.COOLDOWN, nowNanos)
            phase == WatchPhase.COOLDOWN && elapsed >= PROBE_COOLDOWN_MS -> StationaryWatch(WatchPhase.ARMED, nowNanos)
            else -> this
        }
    }
}

// 今の段階と見張りの状態に応じた測位間隔 (ミリ秒)
fun requestIntervalMillis(tier: SpeedTier, phase: WatchPhase): Long = when {
    tier != SpeedTier.STATIONARY -> tier.intervalMillis
    phase == WatchPhase.PROBING -> PROBE_INTERVAL_MS
    // 次の測位でセンサーを登録し直せるよう、待ち時間に合わせる
    phase == WatchPhase.COOLDOWN -> PROBE_COOLDOWN_MS
    else -> tier.intervalMillis
}
