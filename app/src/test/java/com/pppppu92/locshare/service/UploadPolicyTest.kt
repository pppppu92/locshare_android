package com.pppppu92.locshare.service

import com.pppppu92.locshare.network.GasResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UploadPolicyTest {

    @Test(timeout = 5000)
    fun uploadsWhenNeverUploaded() {
        assertTrue(shouldUpload(UploadStatus(), 1_000L, SpeedTier.WALKING, force = false))
    }

    @Test(timeout = 5000)
    fun successfulUploadWaitsForTierMaxDelayWithJitterTolerance() {
        val status = UploadStatus().next(GasResult.OK, 1_000L)
        assertFalse(shouldUpload(status, 1_000L + 117_999L, SpeedTier.WALKING, force = false))
        assertTrue(shouldUpload(status, 1_000L + 118_000L, SpeedTier.WALKING, force = false))
    }

    @Test(timeout = 5000)
    fun forceOrClockGoingBackUploads() {
        assertTrue(shouldUpload(UploadStatus(1_000_000L, 1_000_000L, 0), 1_000_001L, SpeedTier.STATIONARY, force = true))
        assertTrue(shouldUpload(UploadStatus(5_000_000L, 5_000_000L, 0), 1_000L, SpeedTier.STATIONARY, force = false))
    }

    @Test(timeout = 5000)
    fun failureRetriesWithExponentialBackoff() {
        val status = UploadStatus(0L, 100_000L, 1)
        assertFalse(shouldUpload(status, 129_999L, SpeedTier.VEHICLE, force = false))
        assertTrue(shouldUpload(status, 130_000L, SpeedTier.VEHICLE, force = false))
        assertEquals(30_000L, retryDelayMillis(1))
        assertEquals(480_000L, retryDelayMillis(5))
        assertEquals(600_000L, retryDelayMillis(6))
        assertEquals(600_000L, retryDelayMillis(100))
    }

    @Test(timeout = 5000)
    fun nextTracksFailuresAndSuccess() {
        assertEquals(1, UploadStatus().next(GasResult.ERROR, 10L).consecutiveFailures)
        assertEquals(UploadStatus(20L, 20L, 0), UploadStatus().next(GasResult.ERROR, 10L).next(GasResult.OK, 20L))
    }

    @Test(timeout = 5000)
    fun healthReflectsStatus() {
        assertEquals(UploadHealth.NEVER, uploadHealth(UploadStatus()))
        assertEquals(UploadHealth.OK, uploadHealth(UploadStatus(20L, 20L, 0)))
        assertEquals(UploadHealth.FAILING, uploadHealth(UploadStatus(0L, 20L, 2)))
    }

    @Test(timeout = 5000)
    fun dailyQuotaWaitsForMaxDelayEvenWhenForced() {
        val status = UploadStatus().next(GasResult.QUOTA, 100_000L)
        assertFalse(shouldUpload(status, 699_999L, SpeedTier.VEHICLE, force = true))
        assertTrue(shouldUpload(status, 700_000L, SpeedTier.VEHICLE, force = false))
        // 回復したら通常の間隔に戻る
        assertEquals(UploadStatus(700_000L, 700_000L, 0), status.next(GasResult.OK, 700_000L))
    }

    @Test(timeout = 5000)
    fun busyUsesNormalBackoffAndAllowsForce() {
        val status = UploadStatus().next(GasResult.BUSY, 100_000L)
        assertFalse(shouldUpload(status, 129_999L, SpeedTier.VEHICLE, force = false))
        assertTrue(shouldUpload(status, 130_000L, SpeedTier.VEHICLE, force = false))
        assertTrue(shouldUpload(status, 100_001L, SpeedTier.VEHICLE, force = true))
    }
}
