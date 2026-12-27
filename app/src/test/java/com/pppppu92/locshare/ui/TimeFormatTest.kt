package com.pppppu92.locshare.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeFormatTest {
    private val m = 60_000L

    @Test(timeout = 5000)
    fun formatElapsedUsesLargestUnit() {
        assertEquals("たった今", formatElapsed(10 * m, 10 * m - 59_999))
        assertEquals("1分前", formatElapsed(10 * m, 9 * m))
        assertEquals("1時間前", formatElapsed(200 * m, 140 * m))
        assertEquals("1日前", formatElapsed(5000 * m, 3560 * m))
    }

    @Test(timeout = 5000)
    fun formatElapsedFutureTimestampIsJustNow() {
        assertEquals("たった今", formatElapsed(0, 5 * m))
    }

    @Test(timeout = 5000)
    fun isStaleOnlyAfterThreshold() {
        assertFalse(isStale(31 * m, 1 * m))
        assertTrue(isStale(31 * m + 1, 1 * m))
    }

    @Test(timeout = 5000)
    fun formatSpeedConvertsMpsToKmh() {
        assertNull(formatSpeed(null))
        assertEquals("時速0km", formatSpeed(0.0))
        assertEquals("時速36km", formatSpeed(10.0))
    }

    @Test(timeout = 5000)
    fun staleLabelDoesNotWarnStationaryMembers() {
        // 閾値を超えても静止中のメンバーは警告にしない
        assertEquals(StaleLabel("（静止中）", false), staleLabel(62 * m, 31 * m, "STATIONARY"))
        assertEquals(StaleLabel("（更新停止中）", true), staleLabel(62 * m, 31 * m, "WALKING"))
        assertEquals(StaleLabel("（更新停止中）", true), staleLabel(62 * m, 31 * m, null))
        assertNull(staleLabel(60 * m, 31 * m, "WALKING"))
    }
}
