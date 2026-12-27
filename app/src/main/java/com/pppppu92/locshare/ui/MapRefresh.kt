package com.pppppu92.locshare.ui

import com.pppppu92.locshare.network.GasResult
import com.pppppu92.locshare.network.SharedLocation
import com.pppppu92.locshare.service.SpeedTier
import com.pppppu92.locshare.service.retryDelayMillis

/** 地図を表示している間の自動更新の間隔（ミリ秒） */
const val MAP_REFRESH_FAST_MS = 30_000L
const val MAP_REFRESH_MS = 60_000L

/** この時間より古い VEHICLE の行は、移動中とみなさない（ミリ秒） */
const val MAP_FAST_MAX_AGE_MS = 5 * 60_000L

/**
 * 次に地図を更新するまでの時間。乗り物で移動中の他のメンバーがいるときだけ短くする
 * 失敗が続くときは、送信の再試行と同じ規則で延ばす
 */
fun mapRefreshMillis(
    members: List<SharedLocation>,
    selfId: String,
    now: Long,
    failures: Int,
    lastResult: GasResult = GasResult.ERROR
): Long {
    if (failures > 0) return maxOf(MAP_REFRESH_MS, retryDelayMillis(failures, lastResult))
    val hasFastMember = members.any {
        it.id != selfId && it.tier == SpeedTier.VEHICLE.name && now - it.timestamp <= MAP_FAST_MAX_AGE_MS
    }
    return if (hasFastMember) MAP_REFRESH_FAST_MS else MAP_REFRESH_MS
}
