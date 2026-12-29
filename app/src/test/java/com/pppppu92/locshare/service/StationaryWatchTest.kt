package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Test

class StationaryWatchTest {

    private fun nanos(millis: Long) = millis * 1_000_000L

    @Test
    fun armedWaitsForTheSensor() {
        val armed = StationaryWatch()
        assertEquals(armed, armed.advance(nanos(24 * 60 * 60_000L)))
    }

    @Test
    fun probingEndsInCooldownBeforeRearming() {
        val probing = StationaryWatch(WatchPhase.PROBING, nanos(1_000))
        assertEquals(probing, probing.advance(nanos(1_000 + 4 * 60_000L)))

        val probeEnd = nanos(1_000 + PROBE_DURATION_MS)
        val cooldown = probing.advance(probeEnd)
        assertEquals(StationaryWatch(WatchPhase.COOLDOWN, probeEnd), cooldown)

        assertEquals(cooldown, cooldown.advance(probeEnd + nanos(4 * 60_000L)))
        assertEquals(WatchPhase.ARMED, cooldown.advance(probeEnd + nanos(PROBE_COOLDOWN_MS)).phase)
    }

    @Test
    fun toleratesSlightlyEarlyFixes() {
        val probing = StationaryWatch(WatchPhase.PROBING, 0L)
        assertEquals(probing, probing.advance(nanos(PROBE_DURATION_MS - PROBE_JITTER_MS - 1)))
        assertEquals(WatchPhase.COOLDOWN, probing.advance(nanos(PROBE_DURATION_MS - PROBE_JITTER_MS)).phase)
    }

    @Test
    fun shortensIntervalOnlyWhileStationary() {
        assertEquals(600_000L, requestIntervalMillis(SpeedTier.STATIONARY, WatchPhase.ARMED))
        assertEquals(60_000L, requestIntervalMillis(SpeedTier.STATIONARY, WatchPhase.PROBING))
        assertEquals(300_000L, requestIntervalMillis(SpeedTier.STATIONARY, WatchPhase.COOLDOWN))
        SpeedTier.entries.filter { it != SpeedTier.STATIONARY }.forEach { tier ->
            WatchPhase.entries.forEach { assertEquals(tier.intervalMillis, requestIntervalMillis(tier, it)) }
        }
    }

    // 探り測位は段階の間隔より早く届く。徒歩の速さでも、静止地点から 150 m 離れた測位で移動と判定する
    @Test
    fun walkingAwayIsDetectedByProbeFixes() {
        fun fix(meters: Double, seconds: Long) =
            FixSample(35.0 + meters / 111_195.0, 139.0, 20f, seconds * 1_000_000_000L)
        val anchor = fix(0.0, 0)
        var state = TierState(tier = SpeedTier.STATIONARY, smoothedMps = 0.0, lastFix = anchor)
        val tiers = (1L..3L).map { minute ->
            val fix = fix(72.0 * minute, 60 * minute)
            state = applyStationary(anchor, state.tier, earlyRaise(state, fix), fix).state
            state.tier
        }
        assertEquals(listOf(SpeedTier.STATIONARY, SpeedTier.STATIONARY, SpeedTier.WALKING), tiers)
    }
}
