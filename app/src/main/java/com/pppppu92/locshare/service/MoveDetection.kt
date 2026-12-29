package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.Place
import com.pppppu92.locshare.network.SharedLocation

/** メンバーが静止しているのが、登録された場所の半径内ならその場所 (複数あれば最も近いもの) を返す */
fun stayingPlace(member: SharedLocation, places: List<Place>): Place? {
    if (member.tier != STATIONARY) return null
    fun distance(place: Place) =
        haversineMeters(member.latitude, member.longitude, place.latitude, place.longitude)
    return places.filter { distance(it) <= it.radiusMeters }.minByOrNull { distance(it) }
}

/**
 * 前回の取得から、移動を始めたか、確認の合間に別の場所へ移動していたか、登録された場所に着いて静止したメンバーを返す
 * 自分自身と、前回の記録がないメンバーは対象外
 */
fun detectMoves(
    previous: Map<String, SharedLocation>,
    current: List<SharedLocation>,
    places: List<Place>,
    selfId: String
): List<SharedLocation> = current.filter {
    val before = previous[it.id]
    when {
        it.id == selfId || before?.tier == null || it.tier == null -> false
        before.tier == STATIONARY -> it.tier != STATIONARY || hasRelocated(before, it)
        else -> stayingPlace(it, places) != null
    }
}

// 静止したままに見えても、両方の測位誤差を超えて静止地点から離れていれば、移動していたとみなす
private fun hasRelocated(before: SharedLocation, after: SharedLocation): Boolean {
    // 精度が不明なら、測位の揺れと区別できないため判定しない
    if (before.accuracy <= 0.0 || after.accuracy <= 0.0) return false
    val distance = haversineMeters(before.latitude, before.longitude, after.latitude, after.longitude)
    return hasLeftAnchor(distance, before.accuracy + after.accuracy, STATIONARY_EXIT_RADIUS_METERS)
}

/** 通知の題名。出た場所と着いた場所が登録されていれば、その名前を入れる */
fun moveNotificationTitle(before: SharedLocation, member: SharedLocation, places: List<Place>): String {
    val from = stayingPlace(before, places)
    val to = stayingPlace(member, places)
    return "${member.name}さんが" + when {
        member.tier != STATIONARY -> if (from != null) "${from.name}から移動を始めました" else "移動を始めました"
        to != null && to != from -> "${to.name}に到着しました"
        else -> "移動しました"
    }
}

// アップロード時の tier と同じ表記 (SpeedTier の名前) を使う
private val STATIONARY = SpeedTier.STATIONARY.name
