package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.Place
import com.pppppu92.locshare.network.SharedLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MoveDetectionTest {

    private fun loc(id: String, tier: String?, meters: Double = 0.0, accuracy: Double = 20.0) =
        SharedLocation(id, id, 35.0 + meters / 111_195.0, 139.0, accuracy, 0L, tier)

    private fun detect(previous: List<SharedLocation>, vararg current: SharedLocation) =
        detectMoves(previous.associateBy { it.id }, current.toList(), places, "self").map { it.id }

    // 他のテストの位置 (0〜1000 m) と重ならないよう離しておく
    private fun place(name: String, meters: Double, radius: Double = 150.0) =
        Place(name, 35.0 + meters / 111_195.0, 139.0, radius)

    private val places = listOf(place("自宅", 5_000.0), place("学校", 8_000.0))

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
        assertEquals("aさんが移動を始めました", title(loc("a", "STATIONARY"), loc("a", "WALKING", meters = 200.0)))
        assertEquals("aさんが移動しました", title(loc("a", "STATIONARY"), loc("a", "STATIONARY", meters = 1000.0)))
    }

    private fun title(before: SharedLocation, now: SharedLocation) = moveNotificationTitle(before, now, places)

    @Test
    fun titleNamesRegisteredPlaces() {
        val home = loc("a", "STATIONARY", meters = 5_000.0)
        assertEquals("aさんが自宅から移動を始めました", title(home, loc("a", "WALKING", meters = 5_200.0)))
        assertEquals("aさんが学校に到着しました", title(home, loc("a", "STATIONARY", meters = 8_000.0)))
        assertEquals("aさんが自宅に到着しました", title(loc("a", "WALKING", meters = 5_000.0), home))
    }

    @Test
    fun reportsArrivalOnlyWhenStationaryInRegisteredPlace() {
        val moving = listOf(loc("a", "VEHICLE", meters = 4_000.0))
        assertEquals(listOf("a"), detect(moving, loc("a", "STATIONARY", meters = 5_100.0)))
        // 通過しただけ、または半径の外での静止は通知しない
        assertTrue(detect(moving, loc("a", "VEHICLE", meters = 5_000.0)).isEmpty())
        assertTrue(detect(moving, loc("a", "STATIONARY", meters = 5_200.0)).isEmpty())
        // 着いた後にとどまっていても、もう一度は通知しない
        assertTrue(detect(listOf(loc("a", "STATIONARY", meters = 5_000.0)), loc("a", "STATIONARY", meters = 5_100.0)).isEmpty())
        // 自分自身と、前回の記録がないメンバーは対象外
        assertTrue(
            detect(listOf(loc("self", "WALKING")), loc("self", "STATIONARY", meters = 5_000.0), loc("b", "STATIONARY", meters = 5_000.0))
                .isEmpty()
        )
    }

    @Test
    fun stayingPlacePicksNearestAndRequiresStationary() {
        val overlapping = listOf(place("駅", 200.0, radius = 500.0), place("自宅", 50.0))
        assertEquals("自宅", stayingPlace(loc("a", "STATIONARY"), overlapping)?.name)
        assertNull(stayingPlace(loc("a", "WALKING"), overlapping))
        assertNull(stayingPlace(loc("a", "STATIONARY"), emptyList()))
    }
}
