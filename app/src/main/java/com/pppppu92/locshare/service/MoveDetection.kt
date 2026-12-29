package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.SharedLocation

/**
 * 前回 STATIONARY だったメンバーのうち、移動を始めたか、確認の合間に別の場所へ移動していたメンバーを返す
 * 自分自身と、前回の記録がないメンバーは対象外
 */
fun detectStartedMoving(
    previous: Map<String, SharedLocation>,
    current: List<SharedLocation>,
    selfId: String
): List<SharedLocation> = current.filter {
    val before = previous[it.id]
    it.id != selfId && before?.tier == STATIONARY && it.tier != null &&
        (it.tier != STATIONARY || hasRelocated(before, it))
}

// 静止したままに見えても、両方の測位誤差を超えて静止地点から離れていれば、移動していたとみなす
private fun hasRelocated(before: SharedLocation, after: SharedLocation): Boolean {
    // 精度が不明なら、測位の揺れと区別できないため判定しない
    if (before.accuracy <= 0.0 || after.accuracy <= 0.0) return false
    val distance = haversineMeters(before.latitude, before.longitude, after.latitude, after.longitude)
    return hasLeftAnchor(distance, before.accuracy + after.accuracy, STATIONARY_EXIT_RADIUS_METERS)
}

/** 通知の題名。確認した時点で再び静止していれば、移動を終えたことが分かる文言にする */
fun moveNotificationTitle(member: SharedLocation): String =
    if (member.tier == STATIONARY) "${member.name}さんが移動しました" else "${member.name}さんが移動を始めました"

// アップロード時の tier と同じ表記 (SpeedTier の名前) を使う
private val STATIONARY = SpeedTier.STATIONARY.name
