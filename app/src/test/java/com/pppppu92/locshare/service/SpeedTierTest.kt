package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedTierTest {

    @Test
    fun ignoresInaccurateFixOnlyWhileReliableOneIsRecent() {
        fun fix(seconds: Long, accuracy: Float) = FixSample(35.0, 139.0, accuracy, seconds * 1_000_000_000L)
        for (accuracy in listOf(0f, 101f)) {
            assertTrue(shouldIgnoreFix(0L, SpeedTier.WALKING, fix(119, accuracy)))
            // 送信間隔 (WALKING は 2 分) を過ぎたら、共有が止まらないよう使う
            assertFalse(shouldIgnoreFix(0L, SpeedTier.WALKING, fix(120, accuracy)))
            assertFalse(shouldIgnoreFix(null, SpeedTier.WALKING, fix(1, accuracy)))
        }
        assertFalse(shouldIgnoreFix(0L, SpeedTier.WALKING, fix(1, 100f)))
    }

    private val fiveMinNanos = 5L * 60 * 1_000_000_000

    @Test
    fun stationaryOnlyAfterThreeConsecutiveLowerEvaluations() {
        // 同じ地点で 5 分ごと、精度 50 m、ジッター約 20 m 以内
        val fixes = listOf(
            FixSample(35.0, 139.0, 50f, 0L),
            FixSample(35.0001, 139.0, 50f, fiveMinNanos),
            FixSample(35.0, 139.0001, 50f, 2 * fiveMinNanos),
            FixSample(35.0001, 139.0001, 50f, 3 * fiveMinNanos),
        )
        var state = TierState()
        val tiers = fixes.map { fix ->
            state = nextTierState(state, fix)
            state.tier
        }
        // 1 件目は速度算出なし、2〜4 件目で 3 回連続の下方判定
        assertEquals(
            listOf(SpeedTier.WALKING, SpeedTier.WALKING, SpeedTier.WALKING, SpeedTier.STATIONARY),
            tiers,
        )
    }

    @Test
    fun upshiftsToVehicleImmediately() {
        val state = TierState(tier = SpeedTier.WALKING)
        val next = nextTierState(state, FixSample(35.0, 139.0, 10f, 0L, speedMps = 15f))
        assertEquals(SpeedTier.VEHICLE, next.tier)
    }

    @Test
    fun leavesStationaryWhenWalkingWithPoorAccuracy() {
        // 静止中 (10 分間隔) に 1.4 m/s で歩き出す。精度 100 m でも差分から検出できること
        val state = TierState(
            tier = SpeedTier.STATIONARY,
            smoothedMps = 0.0,
            lastFix = FixSample(35.0, 139.0, 100f, 0L),
        )
        // 北へ約 840 m (緯度 0.00755 度)
        val next = nextTierState(state, FixSample(35.00755, 139.0, 100f, 2 * fiveMinNanos))
        assertEquals(SpeedTier.WALKING, next.tier)
    }

    @Test
    fun ignoresInaccurateFix() {
        val state = TierState(lastFix = FixSample(35.0, 139.0, 20f, 0L))
        val next = nextTierState(state, FixSample(36.0, 140.0, 500f, fiveMinNanos))
        assertEquals(state, next)
    }
}
