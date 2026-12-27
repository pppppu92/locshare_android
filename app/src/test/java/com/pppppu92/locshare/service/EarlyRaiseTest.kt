package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Test

class EarlyRaiseTest {

    private fun fix(meters: Double, seconds: Long, accuracy: Float = 10f, speed: Float? = null) =
        FixSample(35.0 + meters / 111_195.0, 139.0, accuracy, seconds * 1_000_000_000L, speed)

    private val start = TierState(tier = SpeedTier.WALKING, smoothedMps = 1.0, lastFix = fix(0.0, 0))

    @Test
    fun ignoresShortIntervalAndMomentarySpeed() {
        assertEquals(start, earlyRaise(start, fix(500.0, 30, speed = 15f)))
        assertEquals(SpeedTier.WALKING, earlyRaise(start, fix(80.0, 60, speed = 15f)).tier)
    }

    @Test
    fun raisesByAverageSpeedOverAMinute() {
        assertEquals(SpeedTier.VEHICLE, earlyRaise(start, fix(900.0, 60)).tier)
    }

    @Test
    fun standingTimeDoesNotDiluteTheAverage() {
        val waited = earlyRaise(start, fix(20.0, 240))
        assertEquals(SpeedTier.WALKING, waited.tier)
        assertEquals(start.lastFix, waited.lastFix)
        assertEquals(SpeedTier.VEHICLE, earlyRaise(waited, fix(920.0, 300)).tier)
    }

    @Test
    fun ignoresJitterAndNeverLowers() {
        val still = TierState(tier = SpeedTier.STATIONARY, lastFix = fix(0.0, 0, accuracy = 65f))
        assertEquals(SpeedTier.STATIONARY, earlyRaise(still, fix(120.0, 60, accuracy = 65f)).tier)
        val vehicle = TierState(tier = SpeedTier.VEHICLE, lastFix = fix(0.0, 0))
        assertEquals(SpeedTier.VEHICLE, earlyRaise(vehicle, fix(0.0, 90)).tier)
    }
}
