package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.SharedLocation

/**
 * 前回 STATIONARY だったメンバーのうち、今回 STATIONARY 以外の段階になったメンバーを返す
 * 自分自身と、前回の記録がないメンバーは対象外
 */
fun detectStartedMoving(
    previousTiers: Map<String, String?>,
    current: List<SharedLocation>,
    selfId: String
): List<SharedLocation> = current.filter {
    it.id != selfId &&
        previousTiers[it.id] == STATIONARY &&
        it.tier != null && it.tier != STATIONARY
}

// アップロード時の tier と同じ表記 (SpeedTier の名前) を使う
private val STATIONARY = SpeedTier.STATIONARY.name
