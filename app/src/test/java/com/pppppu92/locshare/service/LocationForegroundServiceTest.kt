package com.pppppu92.locshare.service

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationForegroundServiceTest {

    @Test
    fun nullIntentResumesWhenMonitoringWasOn() {
        assertEquals(
            LocationForegroundService.ACTION_START,
            LocationForegroundService.resolveAction(null, wasMonitoring = true)
        )
    }

    @Test
    fun nullIntentStopsWhenMonitoringWasOff() {
        assertEquals(
            LocationForegroundService.ACTION_STOP,
            LocationForegroundService.resolveAction(null, wasMonitoring = false)
        )
    }

    @Test
    fun shouldCheckMembers_throttlesToMinInterval() {
        assertEquals(true, LocationForegroundService.shouldCheckMembers(0L, 1_000_000L))
        assertEquals(false, LocationForegroundService.shouldCheckMembers(1_000_000L, 1_100_000L))
        assertEquals(true, LocationForegroundService.shouldCheckMembers(1_000_000L, 1_120_000L))
        assertEquals(false, LocationForegroundService.shouldCheckMembers(1_000_000L, 1_120_000L, 540_000L))
        assertEquals(true, LocationForegroundService.shouldCheckMembers(1_000_000L, 1_540_000L, 540_000L))
        // 時計が過去に戻った場合は即時に確認する
        assertEquals(true, LocationForegroundService.shouldCheckMembers(1_000_000L, 999_999L))
    }
}
