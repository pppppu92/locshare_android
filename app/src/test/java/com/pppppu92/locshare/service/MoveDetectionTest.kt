package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.SharedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveDetectionTest {

    private fun loc(id: String, tier: String?, meters: Double = 0.0, accuracy: Double = 20.0) =
        SharedLocation(id, id, 35.0 + meters / 111_195.0, 139.0, accuracy, 0L, tier)

    private fun detect(previous: List<SharedLocation>, vararg current: SharedLocation) =
        detectStartedMoving(previous.associateBy { it.id }, current.toList(), "self").map { it.id }

    @Test
    fun reportsOnlyOtherMembersThatLeftStationary() {
        val previous = listOf(loc("a", "STATIONARY"), loc("b", "WALKING"), loc("self", "STATIONARY"))
        assertEquals(
            listOf("a"),
            detect(previous, loc("a", "WALKING"), loc("b", "VEHICLE"), loc("self", "VEHICLE"), loc("c", "WALKING"))
        )
    }

    @Test
    fun ignoresNullTier() {
        assertTrue(detect(listOf(loc("a", "STATIONARY")), loc("a", null, meters = 1000.0)).isEmpty())
    }

    @Test
    fun reportsMembersThatMovedAndStoppedBetweenChecks() {
        val previous = listOf(loc("a", "STATIONARY"), loc("self", "STATIONARY"))
        assertEquals(
            listOf("a"),
            detect(previous, loc("a", "STATIONARY", meters = 160.0), loc("self", "STATIONARY", meters = 160.0))
        )
        // 移動中だと通知済みのメンバーが静止しても、もう一度は通知しない
        assertTrue(detect(listOf(loc("a", "WALKING")), loc("a", "STATIONARY", meters = 1000.0)).isEmpty())
    }

    @Test
    fun ignoresJitterOfStationaryMembers() {
        val previous = listOf(loc("a", "STATIONARY", accuracy = 100.0))
        assertTrue(detect(previous, loc("a", "STATIONARY", meters = 140.0)).isEmpty())
        // 両方の誤差の合計 (200 m) を超えるまでは揺れとみなす
        assertTrue(detect(previous, loc("a", "STATIONARY", meters = 190.0, accuracy = 100.0)).isEmpty())
        assertEquals(listOf("a"), detect(previous, loc("a", "STATIONARY", meters = 210.0, accuracy = 100.0)))
        // 精度が不明なら判定しない
        assertTrue(detect(previous, loc("a", "STATIONARY", meters = 1000.0, accuracy = 0.0)).isEmpty())
    }

    @Test
    fun titleTellsWhetherTheMemberIsStillMoving() {
        assertEquals("aさんが移動を始めました", moveNotificationTitle(loc("a", "WALKING")))
        assertEquals("aさんが移動しました", moveNotificationTitle(loc("a", "STATIONARY")))
    }
}
