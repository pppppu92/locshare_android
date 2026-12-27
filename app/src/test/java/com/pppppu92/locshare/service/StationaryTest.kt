package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StationaryTest {

    private fun fix(meters: Double, seconds: Long, accuracy: Float = 10f) =
        FixSample(35.0 + meters / 111_195.0, 139.0, accuracy, seconds * 1_000_000_000L)

    private val anchor = fix(0.0, 0)
    private val walking = TierState(tier = SpeedTier.WALKING, smoothedMps = 1.0)
    private val stationary = TierState(tier = SpeedTier.STATIONARY, smoothedMps = 0.0)

    @Test
    fun leavesAnchorOnlyBeyondRadiusAndAccuracy() {
        assertFalse(hasLeftAnchor(100.0, 10.0))
        assertTrue(hasLeftAnchor(101.0, 10.0))
        assertFalse(hasLeftAnchor(400.0, 500.0))
    }

    @Test
    fun becomesStationaryAfterFiveMinutesInPlace() {
        assertEquals(walking, applyStationary(anchor, SpeedTier.WALKING, walking, fix(50.0, 299)).state)
        val result = applyStationary(anchor, SpeedTier.WALKING, walking, fix(50.0, 300))
        assertEquals(SpeedTier.STATIONARY, result.state.tier)
        assertEquals(0.0, result.state.smoothedMps!!, 0.0)
        assertEquals(anchor, result.anchor)
    }

    @Test
    fun movingAwayRestartsTheTimer() {
        val moved = fix(120.0, 299)
        val result = applyStationary(anchor, SpeedTier.WALKING, walking, moved)
        assertEquals(moved, result.anchor)
        assertEquals(walking, applyStationary(result.anchor, SpeedTier.WALKING, walking, fix(130.0, 400)).state)
    }

    @Test
    fun leavingStationarySpotRestartsFromWalking() {
        // 150 m までは揺れとみなし、超えたら平均の速さが遅くても移動の判定をやり直す
        assertEquals(stationary, applyStationary(anchor, SpeedTier.STATIONARY, stationary, fix(140.0, 600)).state)
        val moved = fix(200.0, 600)
        val result = applyStationary(anchor, SpeedTier.STATIONARY, stationary, moved)
        assertEquals(TierState(lastFix = moved), result.state)
        assertEquals(moved, result.anchor)
    }

    @Test
    fun keepsFasterTierRightAfterSpeedingUp() {
        val vehicle = TierState(tier = SpeedTier.VEHICLE, smoothedMps = 10.0)
        assertEquals(vehicle, applyStationary(anchor, SpeedTier.STATIONARY, vehicle, fix(60.0, 600)).state)
        // 次の測位でも同じ場所にいれば静止に戻す
        assertEquals(
            SpeedTier.STATIONARY,
            applyStationary(anchor, SpeedTier.VEHICLE, vehicle, fix(60.0, 615)).state.tier
        )
    }

    @Test
    fun ignoresInvalidAccuracy() {
        val result = applyStationary(anchor, SpeedTier.WALKING, walking, fix(500.0, 600, accuracy = 0f))
        assertEquals(StationaryResult(anchor, walking), result)
    }
}
